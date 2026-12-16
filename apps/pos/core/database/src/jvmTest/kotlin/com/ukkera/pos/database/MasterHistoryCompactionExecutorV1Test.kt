package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.ukkera.pos.recovery.AvailableHistoryRange
import com.ukkera.pos.recovery.AvailableHistorySource
import com.ukkera.pos.recovery.CoordinatedLookupObservation
import com.ukkera.pos.recovery.CoverageAssessment
import com.ukkera.pos.recovery.EpochHistoryCoverage
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.HistoryCoverage
import com.ukkera.pos.recovery.HistoryTail
import com.ukkera.pos.recovery.JournalPosition
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryCheckpoint
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.recovery.RecoveryHoldReason
import com.ukkera.pos.recovery.RecoveryResourceHold
import com.ukkera.pos.recovery.RecoveryResourceSelector
import com.ukkera.pos.recovery.SequenceRange
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Verifies #693 Phase 2 / #303 Decision #6 checkpoint-/backup-gated Master history compaction:
 * - Enforces >= 90 days full hot operational retention, >= 4,096 trailing sequences, and >= 4 MiB
 *   trailing journal_envelope cursor-lag window (LAN-C11/C12/C16 preservation).
 * - Protects open/unsettled/held records indefinitely (openRecordSequenceFloor, protectedOperationIds,
 *   active holds/obligations).
 * - Fails closed when verified backup/archive proof is missing or rejected.
 * - Emits deterministic LZ4-compressed SHA-256-sealed archive segments with immutable operation-ID
 *   tombstones proving exact duplicate-after-compaction replay & identity-conflict refusal.
 * - Materializes a VACUUMed compacted hot Room v10 replica measurably reclaiming disk space while
 *   preserving live aggregates, branch_authority, and the full hot cursor-lag tail.
 */
class MasterHistoryCompactionExecutorV1Test {
    private fun evidenceRef(seed: Int, label: String): RecoveryEvidenceRef =
        RecoveryEvidenceRef(testId(seed), sha256(label.encodeToByteArray()).value)

    @Test
    fun policyRejectsSubMinimumRetentionOrCursorLagBounds() {
        assertFailsWith<IllegalArgumentException> {
            BranchOperationalCompactionPolicyV1(
                retentionProfile = LocalEvidenceRetentionProfileV1(
                    receiptRemedyWindowDays = 30,
                    accountingRecordWindowDays = 60,
                    legalClaimWindowDays = 89,
                    minimumHotIndexTailCount = 4_096L,
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            BranchOperationalCompactionPolicyV1(minimumCursorLagPositions = 4_095L)
        }
        assertFailsWith<IllegalArgumentException> {
            BranchOperationalCompactionPolicyV1(minimumCursorLagBytes = 4_194_303L)
        }
    }

    @Test
    fun archiveCompactionEnforcesDecision6WindowsBackupProofTombstonesAndReplicaVacuum() = runBlocking {
        val sourceFixture = StoreFixture()
        val targetFixture = StoreFixture()
        try {
            sourceFixture.seed()
            val scopeKey = TEST_SCOPE.storageKey()
            val authority = TEST_AUTHORITY
            val branchId = TEST_SCOPE.branchId
            val actorId = testId(31)
            val authId = testId(32)
            val cmdKey = CommandKey("qualification.sale.record", 1)

            // Seed 4,200 real hash-chained operations into Room v10:
            // - seq 1..100: committed 120 days ago, ~12 KiB repetitive envelopes each (~1.2 MiB cold bloat)
            // - seq 101..4200 (4,100 hot rows): committed 5 days ago, ~1.1 KiB envelopes each (~4.5 MiB hot tail > 4 MiB & > 4,096 positions)
            val oldTimestamp = "2026-08-10T10:00:00Z"
            val recentTimestamp = "2026-12-09T10:00:00Z"
            val now = UtcInstant.parseCanonical("2026-12-14T10:00:00Z")
            val coldPayloadTemplate = ("{\"sale\":\"COLD\",\"sku\":\"SKU-001\",\"qty\":1,\"net\":10000,\"tax\":1400}".repeat(200)).encodeToByteArray()
            val hotPayloadTemplate = ("{\"sale\":\"HOT\",\"sku\":\"SKU-002\",\"qty\":1,\"net\":10000,\"tax\":1400}".repeat(19)).encodeToByteArray()

            val opIdsBySeq = mutableMapOf<Long, OperationId>()
            val digestsBySeq = mutableMapOf<Long, PayloadDigest>()
            var prevHash = "0".repeat(64)

            sourceFixture.database.useWriterConnection { conn ->
                requireDurableWriter(conn)
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    for (seq in 1L..4_200L) {
                        val isCold = seq <= 100L
                        val opId = OperationId(testId(10_000 + seq.toInt()).value)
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
                        opIdsBySeq[seq] = opId
                        digestsBySeq[seq] = semDigest
                        prevHash = journalHash
                    }
                    usePrepared(
                        "UPDATE branch_authority SET revision = 2, sequence = 4200, journalHash = ? WHERE scope = ?",
                    ) { s ->
                        s.bindText(1, prevHash); s.bindText(2, scopeKey); s.step()
                    }
                    // Seed relational stock index row, hot outbox_intent, and protected security rows
                    // to verify materializeCompactedHotReplica preserves ALL non-pruned Room v10 state!
                    val posPayload = "{\"stock\":\"ok\"}".encodeToByteArray()
                    val posPayloadHash = sha256(posPayload).value
                    val posId = testId(801).value
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "stock.position"); s.bindText(3, posId)
                        s.bindLong(4, 1L); s.bindText(5, "stock.position/v2"); s.bindBlob(6, posPayload); s.bindText(7, posPayloadHash)
                        s.step()
                    }
                    usePrepared(
                        """
                        INSERT INTO stock_position_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                            skuId, warehouseId, ownership, ownerId, custody, lotId, serialId, expiryMillis, expiryOrder)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "stock.position"); s.bindText(3, posId)
                        s.bindLong(4, 1L); s.bindText(5, opIdsBySeq.getValue(4_200L).value); s.bindText(6, posPayloadHash)
                        s.bindText(7, testId(802).value); s.bindText(8, testId(803).value); s.bindLong(9, 1L)
                        s.bindText(10, ""); s.bindLong(11, 1L); s.bindText(12, ""); s.bindText(13, "")
                        s.bindNull(14); s.bindLong(15, Long.MAX_VALUE)
                        s.step()
                    }
                    // Seed a settled historical stock reservation + allocation (cold seq 10, exposure=0) that MUST be pruned,
                    // plus an OPEN stock reservation (cold seq 11, exposure=5) that MUST be preserved indefinitely!
                    val settledResId = testId(850).value
                    val openResId = testId(851).value
                    val settledAllocId = testId(852).value
                    val settledResPayload = "{\"reservation\":\"settled\",\"qty\":0}".encodeToByteArray()
                    val openResPayload = "{\"reservation\":\"open\",\"qty\":5}".encodeToByteArray()
                    val settledAllocPayload = "{\"allocation\":\"settled\"}".encodeToByteArray()
                    for ((kind, id, payload) in listOf(
                        Triple("local.stock.v2.reservation", settledResId, settledResPayload),
                        Triple("local.stock.v2.reservation", openResId, openResPayload),
                        Triple("local.stock.v2.allocation", settledAllocId, settledAllocPayload),
                    )) {
                        usePrepared(
                            "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                        ) { s ->
                            s.bindText(1, scopeKey); s.bindText(2, kind); s.bindText(3, id)
                            s.bindLong(4, 1L); s.bindText(5, "$kind/v2"); s.bindBlob(6, payload); s.bindText(7, sha256(payload).value)
                            s.step()
                        }
                    }
                    usePrepared(
                        "INSERT INTO unique_claim(scope, namespace, `key`, ownerId) VALUES(?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "stock.reservation"); s.bindText(3, settledResId); s.bindText(4, settledResId)
                        s.step()
                    }
                    usePrepared(
                        """
                        INSERT INTO stock_reservation_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                               orderId, collectionId, originalActorId, status, exposure, expiresAtMillis)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "local.stock.v2.reservation"); s.bindText(3, settledResId)
                        s.bindLong(4, 1L); s.bindText(5, opIdsBySeq.getValue(10L).value); s.bindText(6, sha256(settledResPayload).value)
                        s.bindText(7, testId(860).value); s.bindText(8, ""); s.bindText(9, actorId.value)
                        s.bindLong(10, 3L); s.bindLong(11, 3L); s.bindNull(12) // ISSUED + PAID (settled)
                        s.step()
                    }
                    usePrepared(
                        """
                        INSERT INTO stock_reservation_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                               orderId, collectionId, originalActorId, status, exposure, expiresAtMillis)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "local.stock.v2.reservation"); s.bindText(3, openResId)
                        s.bindLong(4, 1L); s.bindText(5, opIdsBySeq.getValue(11L).value); s.bindText(6, sha256(openResPayload).value)
                        s.bindText(7, testId(861).value); s.bindText(8, ""); s.bindText(9, actorId.value)
                        s.bindLong(10, 1L); s.bindLong(11, 1L); s.bindNull(12) // RESERVED + UNCOLLECTED (open)
                        s.step()
                    }
                    usePrepared(
                        """
                        INSERT INTO stock_allocation_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                              reservationId, allocationId, lineId, positionId, holdReason)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, "local.stock.v2.allocation"); s.bindText(3, settledAllocId)
                        s.bindLong(4, 1L); s.bindText(5, opIdsBySeq.getValue(10L).value); s.bindText(6, sha256(settledAllocPayload).value)
                        s.bindText(7, settledResId); s.bindText(8, settledAllocId); s.bindText(9, testId(862).value)
                        s.bindText(10, posId); s.bindLong(11, 0L)
                        s.step()
                    }
                    val outboxBody = "{\"deliver\":\"hot-intent\"}".encodeToByteArray()
                    // Store-owned SYNC_JOB ("journal.upload") rows exist for every committed op on real stores;
                    // verify seq 1 SYNC_JOB does NOT deadlock compaction when ignoreStoreSyncOutbox = true!
                    usePrepared(
                        "INSERT INTO outbox_intent(scope, operationId, ordinal, kind, body, bodyHash) VALUES(?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, opIdsBySeq.getValue(1L).value); s.bindLong(3, 0L)
                        s.bindText(4, SYNC_JOB); s.bindBlob(5, outboxBody); s.bindText(6, sha256(outboxBody).value)
                        s.step()
                    }
                    usePrepared(
                        "INSERT INTO outbox_intent(scope, operationId, ordinal, kind, body, bodyHash) VALUES(?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, opIdsBySeq.getValue(101L).value); s.bindLong(3, 0L)
                        s.bindText(4, "central.export"); s.bindBlob(5, outboxBody); s.bindText(6, sha256(outboxBody).value)
                        s.step()
                    }
                    val nonce = ByteArray(12) { 7 }
                    val ct = ByteArray(32) { 9 }
                    usePrepared(
                        "INSERT INTO protected_effective_policy(scope, actorId, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag) VALUES(?,?,?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, actorId.value); s.bindLong(3, 1L); s.bindLong(4, 1L)
                        s.bindText(5, "AES-GCM-256"); s.bindLong(6, 2L); s.bindText(7, testId(804).value)
                        s.bindBlob(8, nonce); s.bindBlob(9, ct)
                        s.step()
                    }
                    usePrepared(
                        "INSERT INTO protected_local_auth_configuration(scope, actorId, loginKey, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, actorId.value); s.bindText(3, "cashier.compaction")
                        s.bindLong(4, 1L); s.bindLong(5, 1L); s.bindText(6, "AES-GCM-256"); s.bindLong(7, 0L)
                        s.bindText(8, testId(804).value); s.bindBlob(9, nonce); s.bindBlob(10, ct)
                        s.step()
                    }
                    usePrepared(
                        "UPDATE protected_local_auth_configuration SET revision = 1 WHERE scope = ? AND actorId = ?",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, actorId.value); s.step()
                    }
                }
            }

            val txId = testId(500)
            val genesisEv = evidenceRef(501, "genesis")
            val localEv = evidenceRef(502, "local")
            val tailEv = evidenceRef(503, "tail")
            val lookupEv = evidenceRef(504, "lookup")
            val verifiedArchiveEv = evidenceRef(505, "verified-encrypted-backup")
            val unverifiedArchiveEv = evidenceRef(506, "unverified-backup")
            val verifiedSet = setOf(genesisEv, localEv, tailEv, lookupEv, verifiedArchiveEv)
            val verifier = RecoveryEvidenceVerifier { assertion ->
                if (assertion.branchId == branchId && assertion.evidence.isNotEmpty() && assertion.evidence.all { it in verifiedSet }) {
                    EvidenceVerification.VERIFIED
                } else {
                    EvidenceVerification.REFUSED
                }
            }
            val checkpoint = RecoveryCheckpoint(
                checkpointId = testId(507),
                position = JournalPosition(branchId, authority, JournalSequence(4_200L)),
                manifestSha256 = sha256("cp-4200".encodeToByteArray()).value,
            )
            val coverage = HistoryCoverage(
                branchId = branchId,
                epochs = listOf(
                    EpochHistoryCoverage(
                        authority = authority,
                        predecessorCheckpoint = null,
                        checkpoint = checkpoint,
                        availableRanges = listOf(
                            AvailableHistoryRange(SequenceRange(JournalSequence(1L), JournalSequence(4_200L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, localEv),
                        ),
                        knownGaps = emptyList(),
                        unavailableArchives = emptyList(),
                        tail = HistoryTail.LiveWriterHead(txId, tailEv),
                    ),
                ),
                genesisAndChainEvidence = genesisEv,
            )
            val observation = CoordinatedLookupObservation(branchId, OperationId(testId(508).value), txId, authority, checkpoint, lookupEv)
            val cleanAdmission = RecoveryAdmissionState.initiallyProvisioned(branchId)

            val executor = MasterHistoryCompactionExecutorV1(
                policy = BranchOperationalCompactionPolicyV1(),
                verifier = verifier,
            )

            // 1. Open-record protection: openRecordSequenceFloor = 41 restricts eligible range to 1..40,
            //    and positionProtectedFloor protects headSequence - minimumCursorLagPositions (4200 - 4096 = 104)!
            val openFloorEligibility = executor.computeEligibility(
                database = sourceFixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                now = now,
                openRecordSequenceFloor = 41L,
            )
            assertEquals(104L, openFloorEligibility.positionProtectedFloor)
            assertEquals(SequenceRange(JournalSequence(1L), JournalSequence(40L)), openFloorEligibility.eligibleRange)

            // 2. Protected operationId barrier: protecting seq 25 restricts eligible range to 1..24!
            val protectedOpEligibility = executor.computeEligibility(
                database = sourceFixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                now = now,
                protectedOperationIds = setOf(opIdsBySeq.getValue(25L)),
            )
            assertEquals(SequenceRange(JournalSequence(1L), JournalSequence(24L)), protectedOpEligibility.eligibleRange)

            // 3. Fail-closed without verified backup proof (null & unverified).
            val missingProof = assertIs<MasterPhysicalCompactionOutcomeV1.Refused>(
                executor.executeArchiveCompaction(
                    sourceFixture.database, TEST_SCOPE, authority, coverage, cleanAdmission, observation, now,
                    backupEvidenceFactory = { null },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED, missingProof.reason)

            val badProof = assertIs<MasterPhysicalCompactionOutcomeV1.Refused>(
                executor.executeArchiveCompaction(
                    sourceFixture.database, TEST_SCOPE, authority, coverage, cleanAdmission, observation, now,
                    backupEvidenceFactory = { unverifiedArchiveEv },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED, badProof.reason)

            // 4. Fail-closed while an active recovery hold is present!
            val holdId = testId(509)
            val heldAdmission = cleanAdmission.copy(
                revision = Revision(1),
                incidentId = holdId,
                sourceCheckpoint = checkpoint,
                holds = listOf(
                    RecoveryResourceHold(
                        holdId = holdId,
                        selectors = listOf(RecoveryResourceSelector.WholeBranch),
                        reason = RecoveryHoldReason.RESTORED_STATE_NOT_TRUSTWORTHY,
                        createdRevision = Revision(1),
                    ),
                ),
            )
            var heldFactoryCalls = 0
            val heldRefusal = assertIs<MasterPhysicalCompactionOutcomeV1.Refused>(
                executor.executeArchiveCompaction(
                    sourceFixture.database, TEST_SCOPE, authority, coverage, heldAdmission, observation, now,
                    backupEvidenceFactory = {
                        heldFactoryCalls++
                        verifiedArchiveEv
                    },
                ),
            )
            assertEquals(CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE, heldRefusal.reason)
            assertEquals(0, heldFactoryCalls, "backupEvidenceFactory must NEVER be invoked when active holds forbid compaction")

            // 5. Verified backup-gated compaction of the exact cold prefix (seq 1..100)!
            val compacted = assertIs<MasterPhysicalCompactionOutcomeV1.Compacted>(
                executor.executeArchiveCompaction(
                    sourceFixture.database, TEST_SCOPE, authority, coverage, cleanAdmission, observation, now,
                    backupEvidenceFactory = { segment ->
                        assertEquals(1L, segment.firstSequence)
                        assertEquals(100L, segment.lastSequence)
                        assertEquals(100, segment.tombstones.size)
                        verifiedArchiveEv
                    },
                ),
            )
            assertEquals(CoverageAssessment.VERIFIED_COMPLETE, compacted.coverageResult.coverageAssessment)
            assertEquals(SequenceRange(JournalSequence(1L), JournalSequence(100L)), compacted.archivedRange.range)
            assertEquals(AvailableHistorySource.VERIFIED_PROTECTED_ARCHIVE, compacted.archivedRange.source)

            // Verify LZ4 archive segment achieved substantial compression and round-trips bit-for-bit!
            val compressedByteLen = compacted.archiveSegment.compressedPayloadHex.length / 2
            assertTrue(
                compressedByteLen * 3 < compacted.archiveSegment.rawPayloadBytes,
                "Expected >3x LZ4 compression on archive segment (raw=${compacted.archiveSegment.rawPayloadBytes}, compressed=$compressedByteLen)",
            )
            val restoredJson = compacted.archiveSegment.verifyAndDecompress()
            assertTrue(restoredJson.contains(opIdsBySeq.getValue(1L).value))
            assertTrue(restoredJson.contains(opIdsBySeq.getValue(100L).value))

            // 6. Verify immutable tombstone duplicate-after-compaction detection!
            val seq42Op = opIdsBySeq.getValue(42L)
            val seq42Digest = digestsBySeq.getValue(42L)
            val exactReplay = assertIs<TombstoneMatchV1.ExactReplay>(
                compacted.tombstoneIndex.verifyDuplicate(seq42Op, actorId, cmdKey, seq42Digest),
            )
            assertEquals(42L, exactReplay.tombstone.sequence)

            assertIs<TombstoneMatchV1.IdentityConflict>(
                compacted.tombstoneIndex.verifyDuplicate(seq42Op, actorId, cmdKey, sha256("tampered-body".encodeToByteArray())),
            )
            assertIs<TombstoneMatchV1.IdentityConflict>(
                compacted.tombstoneIndex.verifyDuplicate(seq42Op, testId(999), cmdKey, seq42Digest),
            )
            assertIs<TombstoneMatchV1.NotCompacted>(
                compacted.tombstoneIndex.verifyDuplicate(opIdsBySeq.getValue(101L), actorId, cmdKey, digestsBySeq.getValue(101L)),
            )

            // 7. Materialize VACUUMed compacted hot replica and verify physical disk reduction & full hot tail retention!
            val summary = executor.materializeCompactedHotReplica(sourceFixture.database, targetFixture.database, compacted)
            assertEquals(4_100, summary.retainedHotOperations)
            assertEquals(4_100, summary.retainedHotJournals)
            assertEquals(100, summary.prunedOperations)
            assertTrue(summary.retainedAggregates >= 1)

            // Flush WAL into main database files before measuring physical on-disk size.
            sourceFixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() }
            }
            targetFixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() }
            }
            val sourceBytes = Files.size(sourceFixture.path)
            val targetBytes = Files.size(targetFixture.path)
            assertTrue(
                targetBytes < sourceBytes - 500_000L,
                "Expected VACUUMed compacted replica to reclaim >500 KiB on disk (source=$sourceBytes B, compacted=$targetBytes B)",
            )
            assertEquals(4_100L, targetFixture.count("operation_result"))
            assertEquals(4_100L, targetFixture.count("journal_envelope"))
            assertEquals(1L, targetFixture.count("outbox_intent"))
            suspend fun targetCount(table: String): Long = targetFixture.database.useReaderConnection { conn ->
                conn.usePrepared("SELECT COUNT(*) FROM `$table`") { s ->
                    assertTrue(s.step())
                    s.getLong(0)
                }
            }
            assertEquals(1L, targetCount("stock_position_index_v2"))
            assertEquals(1L, targetCount("stock_reservation_index_v2"), "Open reservation (exposure=5) must survive; settled (exposure=0) must be pruned")
            assertEquals(0L, targetCount("stock_allocation_index_v2"), "Settled historical stock allocation must be pruned")
            assertEquals(2, summary.prunedAggregates, "Settled historical reservation + allocation aggregates must be pruned")
            assertEquals(1, summary.prunedClaims, "Orphaned settled claim must be pruned")
            assertEquals(2, summary.prunedStockIndexRows, "Settled reservation + allocation index rows must be pruned")
            assertEquals(1L, targetCount("protected_effective_policy"))
            assertEquals(1L, targetCount("protected_local_auth_configuration"))
        } finally {
            sourceFixture.close()
            targetFixture.close()
        }
    }

    @Test
    fun settledOrderAndCollectionClassifierStrictlyChecksCanonicalStateFields() {
        val settledOrder = """{"kind":"ORDER","state":{"paidSaleId":"${testId(912).value}","collectionId":"${testId(913).value}"}}"""
        val openOrder = """{"kind":"ORDER","state":{"paidSaleId":null,"collectionId":null}}"""
        val adversarialOpenOrder = """{"kind":"ORDER","state":{"paidSaleId":null,"note":"{\"saleId\":\"fake\",\"status\":\"COMPLETED\"}"}}"""
        val settledCollection = """{"kind":"COLLECTION","state":{"saleId":"${testId(912).value}"}}"""
        val openCollection = """{"kind":"COLLECTION","state":{"saleId":null,"attempts":[{"status":"COMPLETED"}]}}"""

        assertTrue(MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson("sales.order", settledOrder))
        assertFalse(MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson("sales.order", openOrder))
        assertFalse(MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson("sales.order", adversarialOpenOrder))
        assertTrue(MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson("sales.collection", settledCollection))
        assertFalse(MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson("sales.collection", openCollection))
        assertFalse(MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson("sales.paid_sale", settledCollection))
        assertFalse(MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson("sales.order", "not-json"))
    }

    @Test
    fun compactionPrunesStreamedSettledOrderAndPreservesOpenOrder() = runBlocking {
        val sourceFixture = StoreFixture()
        val targetFixture = StoreFixture()
        try {
            sourceFixture.seed()
            val scopeKey = TEST_SCOPE.storageKey()
            val authority = TEST_AUTHORITY
            val branchId = TEST_SCOPE.branchId
            val actorId = testId(31)
            val authId = testId(32)
            val cmdKey = StockStreamingCommandsV2.COLLECTION
            val oldTimestamp = "2026-08-10T10:00:00Z"
            val recentTimestamp = "2026-12-09T10:00:00Z"
            val now = UtcInstant.parseCanonical("2026-12-14T10:00:00Z")
            val hotPayloadTemplate = ("{\"sale\":\"HOT\",\"sku\":\"SKU-002\",\"qty\":1,\"net\":10000,\"tax\":1400}".repeat(19)).encodeToByteArray()

            val settledOrderId = testId(910)
            val openOrderId = testId(911)
            val settledOrderJson = """{"kind":"ORDER","state":{"paidSaleId":"${testId(912).value}","collectionId":"${testId(913).value}"}}"""
            val openOrderJson = """{"kind":"ORDER","state":{"paidSaleId":null,"collectionId":null}}"""

            var prevHash = "0".repeat(64)
            sourceFixture.database.useWriterConnection { conn ->
                requireDurableWriter(conn)
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    for (seq in 1L..4_200L) {
                        val opId = OperationId(testId(20_000 + seq.toInt()).value)
                        val resultBytes = "{\"seq\":$seq,\"ok\":true}".encodeToByteArray()
                        val resultHash = sha256(resultBytes).value
                        val semDigest = sha256("streamed-sem:$seq".encodeToByteArray())
                        val committedAt = if (seq <= 100L) oldTimestamp else recentTimestamp
                        val isStreamedOrderWrite = seq == 10L || seq == 11L
                        val envelopeBytes = if (isStreamedOrderWrite) {
                            // Minimal length-prefixed header matching STREAMED_JOURNAL_ROOT_TAG_V2
                            val tag = "ukkera.journal/root/v2".encodeToByteArray()
                            val hdr = ByteArray(8 + tag.size)
                            hdr[3] = 1
                            hdr[7] = tag.size.toByte()
                            tag.copyInto(hdr, 8)
                            hdr
                        } else {
                            hotPayloadTemplate + ":seq=$seq".encodeToByteArray()
                        }
                        val journalHash = sha256(envelopeBytes).value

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
                            s.bindText(13, authId.value); s.bindLong(14, 1L); s.step()
                        }
                        usePrepared(
                            "INSERT INTO journal_envelope(scope, sequence, operationId, assignmentId, epoch, previousHash, hash, envelope) VALUES(?,?,?,?,?,?,?,?)",
                        ) { s ->
                            s.bindText(1, scopeKey); s.bindLong(2, seq); s.bindText(3, opId.value)
                            s.bindText(4, authority.assignmentId.value); s.bindLong(5, authority.epoch.value)
                            s.bindText(6, prevHash); s.bindText(7, journalHash); s.bindBlob(8, envelopeBytes); s.step()
                        }
                        if (isStreamedOrderWrite) {
                            val targetOrderId = if (seq == 10L) settledOrderId else openOrderId
                            val targetText = if (seq == 10L) settledOrderJson else openOrderJson
                            val targetBytes = targetText.encodeToByteArray()
                            val frameBytes = RetainedCommandFramesV2.encode(
                                RetainedCommandFrameV2.Write(
                                    RetainedAggregateWrite(
                                        AggregateKey("sales.order", targetOrderId), Revision(1), "sales.order/v1",
                                        StoredBytes(targetBytes), sha256(targetBytes),
                                    ),
                                ),
                            )
                            val chunk = ByteArray(4 + frameBytes.size)
                            chunk[0] = ((frameBytes.size ushr 24) and 0xFF).toByte()
                            chunk[1] = ((frameBytes.size ushr 16) and 0xFF).toByte()
                            chunk[2] = ((frameBytes.size ushr 8) and 0xFF).toByte()
                            chunk[3] = (frameBytes.size and 0xFF).toByte()
                            frameBytes.copyInto(chunk, 4)
                            val compressedChunk = StorageBlobCompressionV1.encodeIfSmaller(chunk)
                            usePrepared(
                                "INSERT INTO journal_fragment_v2(scope, operationId, ordinal, byteCount, payload, payloadHash) VALUES(?,?,?,?,?,?)",
                            ) { s ->
                                s.bindText(1, scopeKey); s.bindText(2, opId.value); s.bindLong(3, 0L)
                                s.bindLong(4, chunk.size.toLong()); s.bindBlob(5, compressedChunk)
                                s.bindText(6, sha256(chunk).value); s.step()
                            }
                        }
                        prevHash = journalHash
                    }
                    usePrepared("UPDATE branch_authority SET revision = 2, sequence = 4200, journalHash = ? WHERE scope = ?") { s ->
                        s.bindText(1, prevHash); s.bindText(2, scopeKey); s.step()
                    }
                    for ((orderId, text) in listOf(settledOrderId to settledOrderJson, openOrderId to openOrderJson)) {
                        val plain = text.encodeToByteArray()
                        val compressed = StorageBlobCompressionV1.encodeIfSmaller(plain)
                        usePrepared(
                            "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                        ) { s ->
                            s.bindText(1, scopeKey); s.bindText(2, "sales.order"); s.bindText(3, orderId.value)
                            s.bindLong(4, 1L); s.bindText(5, "sales.order/v1"); s.bindBlob(6, compressed); s.bindText(7, sha256(plain).value)
                            s.step()
                        }
                    }
                }
            }

            val txId = testId(600)
            val genesisEv = evidenceRef(601, "genesis")
            val localEv = evidenceRef(602, "local")
            val tailEv = evidenceRef(603, "tail")
            val lookupEv = evidenceRef(604, "lookup")
            val verifiedEv = evidenceRef(605, "verified")
            val verifier = RecoveryEvidenceVerifier { EvidenceVerification.VERIFIED }
            val checkpoint = RecoveryCheckpoint(
                checkpointId = testId(606),
                position = JournalPosition(branchId, authority, JournalSequence(4_200L)),
                manifestSha256 = sha256("cp-order-4200".encodeToByteArray()).value,
            )
            val coverage = HistoryCoverage(
                branchId = branchId,
                epochs = listOf(
                    EpochHistoryCoverage(
                        authority = authority,
                        predecessorCheckpoint = null,
                        checkpoint = checkpoint,
                        availableRanges = listOf(
                            AvailableHistoryRange(SequenceRange(JournalSequence(1L), JournalSequence(4_200L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, localEv),
                        ),
                        knownGaps = emptyList(),
                        unavailableArchives = emptyList(),
                        tail = HistoryTail.LiveWriterHead(txId, tailEv),
                    ),
                ),
                genesisAndChainEvidence = genesisEv,
            )
            val observation = CoordinatedLookupObservation(branchId, OperationId(testId(607).value), txId, authority, checkpoint, lookupEv)
            val cleanAdmission = RecoveryAdmissionState.initiallyProvisioned(branchId)
            val executor = MasterHistoryCompactionExecutorV1(BranchOperationalCompactionPolicyV1(), verifier)

            val compacted = assertIs<MasterPhysicalCompactionOutcomeV1.Compacted>(
                executor.executeArchiveCompaction(
                    sourceFixture.database, TEST_SCOPE, authority, coverage, cleanAdmission, observation, now,
                    backupEvidenceFactory = { verifiedEv },
                ),
            )
            val summary = executor.materializeCompactedHotReplica(sourceFixture.database, targetFixture.database, compacted)
            assertEquals(1, summary.prunedAggregates, "Settled streamed sales.order (non-null state.paidSaleId) must be pruned")
            val survivingOrderIds = targetFixture.database.useReaderConnection { conn ->
                conn.usePrepared("SELECT id FROM aggregate_state WHERE kind = 'sales.order'") { s ->
                    buildList { while (s.step()) add(s.getText(0)) }
                }
            }
            assertEquals(listOf(openOrderId.value), survivingOrderIds, "Open sales.order must survive compaction while settled sales.order is pruned")
        } finally {
            sourceFixture.close()
            targetFixture.close()
        }
    }
}
