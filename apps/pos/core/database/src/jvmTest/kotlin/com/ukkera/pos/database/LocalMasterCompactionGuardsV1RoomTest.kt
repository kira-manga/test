package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking

class LocalMasterCompactionGuardsV1RoomTest {

    @Test
    fun refusesCompactionOnOpenCashShiftOpenFoodOrderOrActiveReturnClaim() = runBlocking {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val scopeKey = TEST_SCOPE.storageKey()
            val authority = TEST_AUTHORITY
            val installationId = testId(501)
            val actorId = testId(31)
            val authId = testId(32)
            val cmdKey = CommandKey("qualification.sale.record", 1)

            val oldTimestamp = "2026-08-10T10:00:00Z"
            val oldMillis = UtcInstant.parseCanonical(oldTimestamp).value.toEpochMilliseconds()
            val recentTimestamp = "2026-12-09T10:00:00Z"
            val now = UtcInstant.parseCanonical("2026-12-14T10:00:00Z")

            val coldPayloadTemplate = ("{\"sale\":\"COLD\",\"sku\":\"SKU-001\",\"qty\":1,\"net\":10000,\"tax\":1400}".repeat(200)).encodeToByteArray()
            val hotPayloadTemplate = ("{\"sale\":\"HOT\",\"sku\":\"SKU-002\",\"qty\":1,\"net\":10000,\"tax\":1400}".repeat(19)).encodeToByteArray()

            var prevHash = "0".repeat(64)
            fixture.database.useWriterConnection { conn ->
                requireDurableWriter(conn)
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    for (seq in 1L..4_200L) {
                        val isCold = seq <= 100L
                        val opId = OperationId(testId(30_000 + seq.toInt()).value)
                        val resultBytes = "{\"seq\":$seq,\"ok\":true}".encodeToByteArray()
                        val resultHash = sha256(resultBytes).value
                        val semDigest = sha256("guard-sem:$seq".encodeToByteArray())
                        val envelopeBytes = (if (isCold) coldPayloadTemplate else hotPayloadTemplate) + ":seq=$seq".encodeToByteArray()
                        val journalHash = sha256(envelopeBytes).value
                        val committedAt = if (isCold) oldTimestamp else recentTimestamp

                        usePrepared(
                            """
                            INSERT INTO operation_result(scope, operationId, actorId, command, commandVersion, digest, outcome, result, resultHash,
                                                         sequence, epoch, committedAt, authenticationId, policyRevision)
                            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                            """.trimIndent(),
                        ) { s ->
                            s.bindText(1, scopeKey); s.bindText(2, opId.value); s.bindText(3, actorId.value)
                            s.bindText(4, cmdKey.name); s.bindLong(5, cmdKey.version.toLong()); s.bindText(6, semDigest.value)
                            s.bindText(7, "committed"); s.bindBlob(8, resultBytes); s.bindText(9, resultHash)
                            s.bindLong(10, seq); s.bindLong(11, authority.epoch.value); s.bindText(12, committedAt)
                            s.bindText(13, authId.value); s.bindLong(14, 1L)
                            s.step()
                        }
                        usePrepared(
                            "INSERT INTO journal_envelope(scope, sequence, operationId, assignmentId, epoch, previousHash, hash, envelope) VALUES(?,?,?,?,?,?,?,?)",
                        ) { s ->
                            s.bindText(1, scopeKey); s.bindLong(2, seq); s.bindText(3, opId.value)
                            s.bindText(4, authority.assignmentId.value); s.bindLong(5, authority.epoch.value)
                            s.bindText(6, prevHash); s.bindText(7, journalHash); s.bindBlob(8, envelopeBytes)
                            s.step()
                        }
                        prevHash = journalHash
                    }
                    usePrepared("UPDATE branch_authority SET revision = 2, sequence = 4200, journalHash = ? WHERE scope = ?") { s ->
                        s.bindText(1, prevHash); s.bindText(2, scopeKey); s.step()
                    }
                }
            }

            val coveringBackup = LocalVerifiedBackupCoverageV1(
                proof = RecoveryEvidenceRef(testId(601), sha256("backup-guard-test".encodeToByteArray()).value),
                installationId = installationId,
                createdAtEpochMillis = oldMillis + 60_000L,
            )
            val acceptVerifier = RecoveryEvidenceVerifier { EvidenceVerification.VERIFIED }

            // 1. Active cash drawer custody claim -> must refuse compaction.
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared(
                        "INSERT INTO unique_claim(scope, namespace, key, ownerId) VALUES(?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.cash.active_drawer")
                        s.bindText(3, testId(910).value); s.bindText(4, testId(911).value)
                        s.step()
                    }
                }
            }
            val cashRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(
                LocalMasterCompactionSupportV1.executeBackupGated(
                    database = fixture.database,
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coveringBackup,
                    verifier = acceptVerifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name, cashRefused.reason)

            // 2. Clear active drawer claim; insert open production FoodEnvelopeV1 -> must refuse compaction.
            val foodOrderId = testId(920).value
            val foodCloseOpId = testId(921).value
            val foodCollectionId = testId(922).value
            val openFoodJson = """{"kind":"sales.food.order","id":"$foodOrderId","body":{"type":"ORDER","handoff":null}}"""
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared("DELETE FROM unique_claim WHERE scope = ? AND namespace = 'sales.cash.active_drawer'") { s ->
                        s.bindText(1, scopeKey); s.step()
                    }
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.food.order"); s.bindText(3, foodOrderId)
                        s.bindLong(4, 1L); s.bindText(5, "sales.food.order/v1")
                        s.bindBlob(6, openFoodJson.encodeToByteArray()); s.bindText(7, sha256(openFoodJson.encodeToByteArray()).value)
                        s.step()
                    }
                }
            }
            val foodRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(
                LocalMasterCompactionSupportV1.executeBackupGated(
                    database = fixture.database,
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coveringBackup,
                    verifier = acceptVerifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name, foodRefused.reason)

            // 3. Close FoodEnvelopeV1 (closedByOperationId present, handoff null); insert PENDING sales.return.case -> must refuse compaction.
            val closedFoodJson = """{"kind":"sales.food.order","id":"$foodOrderId","body":{"type":"ORDER","handoff":null,"financialCollectionId":"$foodCollectionId","closedByOperationId":"$foodCloseOpId"}}"""
            val returnCaseId = testId(925).value
            val acceptedReturnId = testId(931).value
            val paymentId = testId(932).value
            val pendingCaseJson = """{"caseId":"$returnCaseId","stage":"PENDING","acceptedReturnId":null}"""
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared("UPDATE aggregate_state SET revision = 2, payload = ?, payloadHash = ? WHERE scope = ? AND kind = 'sales.food.order' AND id = ?") { s ->
                        s.bindBlob(1, closedFoodJson.encodeToByteArray()); s.bindText(2, sha256(closedFoodJson.encodeToByteArray()).value)
                        s.bindText(3, scopeKey); s.bindText(4, foodOrderId)
                        s.step()
                    }
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.return.case"); s.bindText(3, returnCaseId)
                        s.bindLong(4, 1L); s.bindText(5, "sales.return.case/v1")
                        s.bindBlob(6, pendingCaseJson.encodeToByteArray()); s.bindText(7, sha256(pendingCaseJson.encodeToByteArray()).value)
                        s.step()
                    }
                }
            }
            val caseRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(
                LocalMasterCompactionSupportV1.executeBackupGated(
                    database = fixture.database,
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coveringBackup,
                    verifier = acceptVerifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name, caseRefused.reason)

            // 4. Advance case to ACCEPTED_DISPOSITION_PENDING, insert unaccepted StoredReturnClaim -> must refuse compaction.
            val acceptedCaseJson = """{"caseId":"$returnCaseId","stage":"ACCEPTED_DISPOSITION_PENDING","acceptedReturnId":"$acceptedReturnId"}"""
            val returnClaimId = testId(930).value
            val openReturnClaimJson = """{"kind":"sales.return.claim","state":{"acceptedReturnId":null}}"""
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared("UPDATE aggregate_state SET revision = 2, payload = ?, payloadHash = ? WHERE scope = ? AND kind = 'sales.return.case' AND id = ?") { s ->
                        s.bindBlob(1, acceptedCaseJson.encodeToByteArray()); s.bindText(2, sha256(acceptedCaseJson.encodeToByteArray()).value)
                        s.bindText(3, scopeKey); s.bindText(4, returnCaseId)
                        s.step()
                    }
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.return.claim"); s.bindText(3, returnClaimId)
                        s.bindLong(4, 1L); s.bindText(5, "sales.return.claim/v1")
                        s.bindBlob(6, openReturnClaimJson.encodeToByteArray()); s.bindText(7, sha256(openReturnClaimJson.encodeToByteArray()).value)
                        s.step()
                    }
                }
            }
            val returnRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(
                LocalMasterCompactionSupportV1.executeBackupGated(
                    database = fixture.database,
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coveringBackup,
                    verifier = acceptVerifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name, returnRefused.reason)

            // 5. Accept claim, insert StoredAcceptedReturn with unpaid/OUTCOME_UNKNOWN attempt -> must refuse compaction.
            val acceptedReturnClaimJson = """{"kind":"sales.return.claim","state":{"acceptedReturnId":"$acceptedReturnId"}}"""
            val unsettledAcceptedReturnJson = """{"kind":"sales.return.accepted","state":{"tenderObligations":[{"originalPaymentId":"$paymentId","amount":{"currency":"EGP","minor":"5000"}}],"attempts":[{"originalPaymentId":"$paymentId","amount":{"currency":"EGP","minor":"5000"},"status":"OUTCOME_UNKNOWN"}]}}"""
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared("UPDATE aggregate_state SET revision = 2, payload = ?, payloadHash = ? WHERE scope = ? AND kind = 'sales.return.claim' AND id = ?") { s ->
                        s.bindBlob(1, acceptedReturnClaimJson.encodeToByteArray()); s.bindText(2, sha256(acceptedReturnClaimJson.encodeToByteArray()).value)
                        s.bindText(3, scopeKey); s.bindText(4, returnClaimId)
                        s.step()
                    }
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.return.accepted"); s.bindText(3, acceptedReturnId)
                        s.bindLong(4, 1L); s.bindText(5, "sales.return.accepted/v1")
                        s.bindBlob(6, unsettledAcceptedReturnJson.encodeToByteArray()); s.bindText(7, sha256(unsettledAcceptedReturnJson.encodeToByteArray()).value)
                        s.step()
                    }
                }
            }
            val acceptedReturnRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(
                LocalMasterCompactionSupportV1.executeBackupGated(
                    database = fixture.database,
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coveringBackup,
                    verifier = acceptVerifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name, acceptedReturnRefused.reason)

            // 6. Settle StoredAcceptedReturn with ATTESTED_PAID covering tenderObligations -> compaction succeeds cleanly!
            val settledAcceptedReturnJson = """{"kind":"sales.return.accepted","state":{"tenderObligations":[{"originalPaymentId":"$paymentId","amount":{"currency":"EGP","minor":"5000"}}],"attempts":[{"originalPaymentId":"$paymentId","amount":{"currency":"EGP","minor":"5000"},"status":"ATTESTED_PAID"}]}}"""
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared("UPDATE aggregate_state SET revision = 2, payload = ?, payloadHash = ? WHERE scope = ? AND kind = 'sales.return.accepted' AND id = ?") { s ->
                        s.bindBlob(1, settledAcceptedReturnJson.encodeToByteArray()); s.bindText(2, sha256(settledAcceptedReturnJson.encodeToByteArray()).value)
                        s.bindText(3, scopeKey); s.bindText(4, acceptedReturnId)
                        s.step()
                    }
                }
            }
            val compacted = assertIs<LocalMasterCompactionOutcomeV1.Compacted>(
                LocalMasterCompactionSupportV1.executeBackupGated(
                    database = fixture.database,
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coveringBackup,
                    verifier = acceptVerifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
                ),
            )
            assertEquals(1L, compacted.archivedFirstSequence)
            assertEquals(100L, compacted.archivedLastSequence)
        } finally {
            fixture.close()
        }
    }
}
