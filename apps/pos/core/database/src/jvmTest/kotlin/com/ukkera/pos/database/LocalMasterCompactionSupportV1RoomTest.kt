package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Real Room v10 integration tests for [LocalMasterCompactionSupportV1] (#730 / Decision #6):
 * - Decompresses LZ4 (`UKZ4`) `aggregate_state.payload` blobs before checking settled status.
 * - Detects open/unsettled `sales.order` rows and refuses compaction with `OPEN_CUSTODY_OR_REMEDY_ACTIVE`.
 * - Enforces backup coverage (`installationId` + `createdAtEpochMillis >= eligibleNewestCommittedAtMillis`).
 * - Refuses compaction without a durable [LocalCompactedArchiveSinkV1] and persists sealed segments.
 * - Advances `alreadyArchivedThroughSequence` so repeated runs report `NothingEligible`.
 */
class LocalMasterCompactionSupportV1RoomTest {

    @Test
    fun realRoomV10HandlesLz4SettledAggregatesBackupCoverageAndDurableArchiveWatermark() = runBlocking {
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

            // Create LZ4-compressed settled sales.order and sales.collection payloads (repetitive so encodeIfSmaller compresses them with UKZ4 header).
            val settledOrderJson = """{"kind":"ORDER","state":{"paidSaleId":"${testId(912).value}","collectionId":"${testId(913).value}"},"note":"${"settled-order-padding-".repeat(20)}"}"""
            val settledOrderCompressed = StorageBlobCompressionV1.encodeIfSmaller(settledOrderJson.encodeToByteArray(), 64)
            assertTrue(settledOrderCompressed.size < settledOrderJson.length, "Expected settled order payload to be LZ4-compressed")

            val settledCollectionJson = """{"kind":"COLLECTION","state":{"saleId":"${testId(912).value}"},"note":"${"settled-collection-padding-".repeat(20)}"}"""
            val settledCollectionCompressed = StorageBlobCompressionV1.encodeIfSmaller(settledCollectionJson.encodeToByteArray(), 64)
            assertTrue(settledCollectionCompressed.size < settledCollectionJson.length, "Expected settled collection payload to be LZ4-compressed")

            val openOrderJson = """{"kind":"ORDER","state":{"paidSaleId":null,"collectionId":null},"note":"${"open-order-padding-".repeat(20)}"}"""
            val openOrderCompressed = StorageBlobCompressionV1.encodeIfSmaller(openOrderJson.encodeToByteArray(), 64)

            var prevHash = "0".repeat(64)
            fixture.database.useWriterConnection { conn ->
                requireDurableWriter(conn)
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    for (seq in 1L..4_200L) {
                        val isCold = seq <= 100L
                        val opId = OperationId(testId(20_000 + seq.toInt()).value)
                        val resultBytes = "{\"seq\":$seq,\"ok\":true}".encodeToByteArray()
                        val resultHash = sha256(resultBytes).value
                        val semDigest = sha256("sem:$seq".encodeToByteArray())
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
                    // Insert LZ4-compressed settled sales.order and sales.collection rows.
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.order"); s.bindText(3, testId(901).value)
                        s.bindLong(4, 1L); s.bindText(5, "sales.order/v1")
                        s.bindBlob(6, settledOrderCompressed); s.bindText(7, sha256(settledOrderJson.encodeToByteArray()).value)
                        s.step()
                    }
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.collection"); s.bindText(3, testId(902).value)
                        s.bindLong(4, 1L); s.bindText(5, "sales.collection/v1")
                        s.bindBlob(6, settledCollectionCompressed); s.bindText(7, sha256(settledCollectionJson.encodeToByteArray()).value)
                        s.step()
                    }
                }
            }

            // 1. Inspect status: LZ4-compressed settled orders/collections MUST NOT be falsely counted as open!
            val status = LocalMasterCompactionSupportV1.inspectStatus(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
            )
            assertEquals(0, status.openOrderOrCollectionCount)
            assertFalse(status.hasOpenOperationalRecords)
            assertTrue(status.hasEligiblePrefix)
            assertEquals(1L, status.eligibleFirstSequence)
            assertEquals(100L, status.eligibleLastSequence)
            assertEquals(100L, status.eligibleOperationCount)
            assertEquals(oldMillis, status.eligibleNewestCommittedAtMillis)
            assertEquals(installationId, status.installationId)

            val proofRef = RecoveryEvidenceRef(testId(701), sha256("verified-backup-proof".encodeToByteArray()).value)
            val acceptVerifier = RecoveryEvidenceVerifier { assertion ->
                if (assertion.evidence.all { it == proofRef }) EvidenceVerification.VERIFIED else EvidenceVerification.REFUSED
            }

            // 2. Stale backup (created BEFORE newest eligible op) -> refused BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE.
            val staleBackupOutcome = LocalMasterCompactionSupportV1.executeBackupGated(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
                backupCoverage = LocalVerifiedBackupCoverageV1(
                    proof = proofRef,
                    installationId = installationId,
                    createdAtEpochMillis = oldMillis - 1_000L,
                ),
                verifier = acceptVerifier,
                archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
            )
            val staleRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(staleBackupOutcome)
            assertEquals(LocalMasterCompactionSupportV1.BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE, staleRefused.reason)

            // 3. Cross-installation backup -> refused BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE.
            val wrongInstOutcome = LocalMasterCompactionSupportV1.executeBackupGated(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
                backupCoverage = LocalVerifiedBackupCoverageV1(
                    proof = proofRef,
                    installationId = DomainId.random(),
                    createdAtEpochMillis = oldMillis + 60_000L,
                ),
                verifier = acceptVerifier,
                archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
            )
            val wrongInstRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(wrongInstOutcome)
            assertEquals(LocalMasterCompactionSupportV1.BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE, wrongInstRefused.reason)

            // 4. Covering backup WITHOUT durable archive sink -> refused ARCHIVE_STORAGE_UNAVAILABLE.
            val coveringBackup = LocalVerifiedBackupCoverageV1(
                proof = proofRef,
                installationId = installationId,
                createdAtEpochMillis = oldMillis + 60_000L,
            )
            val noSinkOutcome = LocalMasterCompactionSupportV1.executeBackupGated(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
                backupCoverage = coveringBackup,
                verifier = acceptVerifier,
                archiveSegmentSink = null,
            )
            val noSinkRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(noSinkOutcome)
            assertEquals(LocalMasterCompactionSupportV1.ARCHIVE_STORAGE_UNAVAILABLE, noSinkRefused.reason)

            // 5. Covering backup + durable archive sink -> Compacted & segment verifies cleanly!
            var persistedSegment: CompactedArchiveSegmentV1? = null
            val compactedOutcome = LocalMasterCompactionSupportV1.executeBackupGated(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
                backupCoverage = coveringBackup,
                verifier = acceptVerifier,
                archiveSegmentSink = LocalCompactedArchiveSinkV1 { inst, seg ->
                    assertEquals(installationId, inst)
                    seg.verifyAndDecompress()
                    persistedSegment = seg
                    true
                },
            )
            val compacted = assertIs<LocalMasterCompactionOutcomeV1.Compacted>(compactedOutcome)
            assertEquals(1L, compacted.archivedFirstSequence)
            assertEquals(100L, compacted.archivedLastSequence)
            assertEquals(100L, compacted.compactedOperationCount)
            assertEquals(100L, compacted.status.alreadyArchivedThroughSequence)
            val segment = assertNotNull(persistedSegment)
            assertEquals(100, segment.tombstones.size)
            assertTrue(segment.verifyAndDecompress().isNotEmpty())

            // 6. Repeat with alreadyArchivedThroughSequence = 100L -> NothingEligible (never re-compacts same range).
            val secondRun = LocalMasterCompactionSupportV1.executeBackupGated(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
                backupCoverage = coveringBackup,
                verifier = acceptVerifier,
                archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> error("must not persist duplicate range") },
                alreadyArchivedThroughSequence = 100L,
            )
            val nothingEligible = assertIs<LocalMasterCompactionOutcomeV1.NothingEligible>(secondRun)
            assertFalse(nothingEligible.status.hasEligiblePrefix)

            // 7. Insert an open LZ4-compressed sales.order -> detected as open & refused OPEN_CUSTODY_OR_REMEDY_ACTIVE.
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "sales.order"); s.bindText(3, testId(903).value)
                        s.bindLong(4, 1L); s.bindText(5, "sales.order/v1")
                        s.bindBlob(6, openOrderCompressed); s.bindText(7, sha256(openOrderJson.encodeToByteArray()).value)
                        s.step()
                    }
                }
            }
            val openStatus = LocalMasterCompactionSupportV1.inspectStatus(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
            )
            assertEquals(1, openStatus.openOrderOrCollectionCount)
            assertTrue(openStatus.hasOpenOperationalRecords)
            val openRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(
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
            assertEquals(CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name, openRefused.reason)
        } finally {
            fixture.close()
        }
    }
}
