package com.ukkera.pos.database

import com.ukkera.pos.recovery.AuthorityIdentity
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
import com.ukkera.pos.recovery.SequenceRange
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

public class StockReadEvidenceCompressionAndCompactionTest {
    private fun id(n: Int): DomainId {
        val hex = n.toString(16).padStart(12, '0')
        return DomainId("00000000-0000-4000-8000-$hex")
    }

    private fun evidenceRef(seed: Int, label: String): RecoveryEvidenceRef =
        RecoveryEvidenceRef(id(seed), sha256(label.encodeToByteArray()).value)

    private val scope: BranchScope = BranchScope(id(1), id(2), id(3))
    private val producer: StreamedProducerIdentityV2 = StreamedProducerIdentityV2(
        operationId = OperationId(id(10).value),
        command = CommandKey("sales.collection.write", 1),
        originalActorId = id(11),
        semanticDigest = sha256("semantic-test".encodeToByteArray()),
    )

    @Test
    public fun deterministicBlockCodecRoundTripsAndRejectsMalformedInputs() {
        for (size in listOf(0, 1, 5, 11, 12, 64)) {
            val raw = ByteArray(size) { (it * 31 + 7).toByte() }
            val packed = DeterministicBlockCodecV1.compress(raw)
            val unpacked = DeterministicBlockCodecV1.decompress(packed, raw.size, 65_536)
            assertContentEquals(raw, unpacked)
        }

        val repetitive = buildString {
            repeat(60) { idx ->
                append("""{"scope":"${scope.storageKey()}","skuId":"${id(100 + (idx % 3)).value}","warehouseId":"${id(200).value}","quantity":100,"revision":$idx}""")
            }
        }.encodeToByteArray()
        val packed = DeterministicBlockCodecV1.compress(repetitive)
        val packedAgain = DeterministicBlockCodecV1.compress(repetitive)
        assertContentEquals(packed, packedAgain, "Compression must be bit-for-bit deterministic")
        assertTrue(packed.size * 3 < repetitive.size, "Expected >3x compression, got ${packed.size} vs ${repetitive.size}")
        assertContentEquals(repetitive, DeterministicBlockCodecV1.decompress(packed, repetitive.size, 65_536))

        assertFails { DeterministicBlockCodecV1.decompress(packed, repetitive.size + 1, 65_536) }
        assertFails { DeterministicBlockCodecV1.decompress(packed, repetitive.size - 1, 65_536) }
        assertFails { DeterministicBlockCodecV1.decompress(packed, repetitive.size, repetitive.size - 1) }
        assertFails { DeterministicBlockCodecV1.decompress(packed.copyOf(packed.size - 1), repetitive.size, 65_536) }
        assertFails { DeterministicBlockCodecV1.decompress(packed + byteArrayOf(0), repetitive.size, 65_536) }
        assertFails { DeterministicBlockCodecV1.decompress(byteArrayOf(0x0F, 0x00, 0x00), 4, 65_536) }
    }

    @Test
    public fun stockReadEvidenceCompressesSubstantiallyAndMaintainsLegacyRawCompatibility() {
        val sources = (1..25).map { idx ->
            val payloadBytes = """{"schemaVersion":1,"scope":"${scope.storageKey()}","itemId":"${id(500 + idx).value}","warehouseId":"${id(200).value}","status":"ACTIVE","available":1000,"reserved":0}"""
                .encodeToByteArray()
            StreamedSourceObservationV2.Current(
                key = AggregateKey("local.stock.v2.position", id(500 + idx)),
                generation = Revision(idx.toLong()),
                schema = "local.stock.v2.position/v1",
                payload = StoredBytes(payloadBytes),
                payloadHash = sha256(payloadBytes),
            )
        }

        val rawChanges = StockReadEvidenceV1.proposedChanges(scope, producer, sources, compressed = false)
        val compressedChanges = StockReadEvidenceV1.proposedChanges(scope, producer, sources, compressed = true)

        val rawTotalBytes = rawChanges.sumOf { it.payload.size }
        val compressedTotalBytes = compressedChanges.sumOf { it.payload.size }
        assertTrue(
            compressedTotalBytes * 2 < rawTotalBytes,
            "Expected >50% reduction in StockReadEvidenceV1, got compressed=$compressedTotalBytes raw=$rawTotalBytes",
        )

        val rawRetained = rawChanges.map {
            RetainedAggregateWrite(it.key, Revision(1), it.schema, it.payload, sha256(it.payload.copyBytes()))
        }
        val compressedRetained = compressedChanges.map {
            RetainedAggregateWrite(it.key, Revision(1), it.schema, it.payload, sha256(it.payload.copyBytes()))
        }
        assertFalse(StockReadEvidenceV1.usesCompressedFormat(rawRetained))
        assertTrue(StockReadEvidenceV1.usesCompressedFormat(compressedRetained))

        val decodedRaw = assertNotNull(StockReadEvidenceV1.decodeChanges(scope, producer, rawChanges))
        val decodedCompressed = assertNotNull(StockReadEvidenceV1.decodeChanges(scope, producer, compressedChanges))
        assertEquals(decodedRaw.sources, decodedCompressed.sources)

        val firstCompressed = compressedChanges.first()
        val tamperedBytes = firstCompressed.payload.copyBytes()
        tamperedBytes[tamperedBytes.lastIndex - 3] = (tamperedBytes[tamperedBytes.lastIndex - 3].toInt() xor 0xFF).toByte()
        val tamperedChange = AggregateChange(firstCompressed.key, firstCompressed.expectedRevision, firstCompressed.schema, StoredBytes(tamperedBytes))
        assertFails { StockReadEvidenceV1.decodeChanges(scope, producer, listOf(tamperedChange) + compressedChanges.drop(1)) }
    }

    @Test
    public fun checkpointAnchoredCompactionPlannerScalesAcross100kSequencesWithVerifiedCompleteCoverage() {
        val branchId = scope.branchId
        val authority = AuthorityIdentity(id(20), id(21), Revision(1))
        val headSeq = 125_000L
        val checkpoint = RecoveryCheckpoint(
            checkpointId = id(22),
            position = JournalPosition(branchId, authority, JournalSequence(headSeq)),
            manifestSha256 = sha256("head-$headSeq".encodeToByteArray()).value,
        )
        val txId = id(23)
        val genesisEv = evidenceRef(30, "genesis-chain")
        val localEv = evidenceRef(31, "local-index-1-125000")
        val tailEv = evidenceRef(32, "live-writer-head")
        val lookupEv = evidenceRef(33, "coordinated-lookup")
        val archiveEvs = (0 until 6).map { idx -> evidenceRef(40 + idx, "verified-archive-$idx") }
        val verifiedSet = buildSet {
            add(genesisEv); add(localEv); add(tailEv); add(lookupEv)
            addAll(archiveEvs)
        }
        val verifier = RecoveryEvidenceVerifier { assertion ->
            if (assertion.branchId == branchId && assertion.evidence.isNotEmpty() && assertion.evidence.all { it in verifiedSet }) {
                EvidenceVerification.VERIFIED
            } else {
                EvidenceVerification.REFUSED
            }
        }
        val coverage = HistoryCoverage(
            branchId = branchId,
            epochs = listOf(
                EpochHistoryCoverage(
                    authority = authority,
                    predecessorCheckpoint = null,
                    checkpoint = checkpoint,
                    availableRanges = listOf(
                        AvailableHistoryRange(
                            range = SequenceRange(JournalSequence(1L), JournalSequence(headSeq)),
                            source = AvailableHistorySource.VERIFIED_LOCAL_INDEX,
                            evidence = localEv,
                        ),
                    ),
                    knownGaps = emptyList(),
                    unavailableArchives = emptyList(),
                    tail = HistoryTail.LiveWriterHead(txId, tailEv),
                ),
            ),
            genesisAndChainEvidence = genesisEv,
        )
        val admission = RecoveryAdmissionState.initiallyProvisioned(branchId)
        val profile = LocalEvidenceRetentionProfileV1(
            receiptRemedyWindowDays = 30,
            accountingRecordWindowDays = 90,
            legalClaimWindowDays = 90,
            minimumHotIndexTailCount = 5_000L,
        )
        val planner = MasterHistoryCompactionPlannerV1(profile, verifier, segmentSize = 20_000L)
        val plans = planner.planEligibleHotTailSegments(coverage)
        assertEquals(6, plans.size)
        assertEquals(1L, plans.first().range.first.value)
        assertEquals(120_000L, plans.last().range.last.value)

        val now = UtcInstant.parseCanonical("2026-12-13T12:00:00Z")
        val oldCommittedAt = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
        val recentCommittedAt = UtcInstant.parseCanonical("2026-12-01T00:00:00Z")
        val candidates = plans.mapIndexed { idx, plan ->
            CompactionCandidateSegmentV1(
                authority = plan.authority,
                range = plan.range,
                newestCommittedAt = if (idx < 5) oldCommittedAt else recentCommittedAt,
                coversOpenCustodyOrShift = false,
                referencedByActiveRemedyOrClaim = false,
                protectedArchiveEvidence = archiveEvs[idx],
            )
        }
        val observation = CoordinatedLookupObservation(
            branchId = branchId,
            operationId = OperationId(id(99).value),
            transactionId = txId,
            currentAuthority = authority,
            visibleCheckpoint = checkpoint,
            evidence = lookupEv,
        )
        val result = planner.executeCompaction(coverage, admission, candidates, observation, now)
        assertEquals(5, result.compactedRanges.size)
        assertEquals(listOf(CompactionRefusalReasonV1.WITHIN_RETENTION_WINDOW), result.skippedRefusals)
        assertEquals(CoverageAssessment.VERIFIED_COMPLETE, result.coverageAssessment)

        val finalRanges = result.updatedCoverage.epochs.single().availableRanges
        assertEquals(6, finalRanges.size)
        assertEquals(5, finalRanges.count { it.source == AvailableHistorySource.VERIFIED_PROTECTED_ARCHIVE })
        val hotRange = finalRanges.last()
        assertEquals(AvailableHistorySource.VERIFIED_LOCAL_INDEX, hotRange.source)
        assertEquals(100_001L, hotRange.range.first.value)
        assertEquals(125_000L, hotRange.range.last.value)
    }
}
