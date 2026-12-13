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
import com.ukkera.pos.recovery.RecoveryHoldReason
import com.ukkera.pos.recovery.RecoveryResourceHold
import com.ukkera.pos.recovery.RecoveryResourceSelector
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
    public fun deterministicBlockCodecEdgeCasesRleVarlenDistanceAndHostileInputs() {
        // Overlapping RLE matches: offset=1, offset=2, offset=3 across >270 bytes (varlen matchLen >= 270).
        val rle1 = ByteArray(10_000) { 0x41 }
        val rle2 = ByteArray(4_000) { if (it % 2 == 0) 0x41 else 0x42 }
        val rle3 = ByteArray(4_000) { (0x41 + (it % 3)).toByte() }
        for (sample in listOf(rle1, rle2, rle3)) {
            val packed = DeterministicBlockCodecV1.compress(sample)
            assertTrue(packed.size * 10 < sample.size, "Expected strong RLE compression")
            assertContentEquals(sample, DeterministicBlockCodecV1.decompress(packed, sample.size, 65_536))
        }

        // Varlen literal run >= 270 bytes (high-entropy unmatchable bytes).
        var seed = 0x123456789ABCDEF0L
        fun nextByte(): Byte {
            seed = seed xor (seed shl 13)
            seed = seed xor (seed ushr 7)
            seed = seed xor (seed shl 17)
            return (seed and 0xFFL).toByte()
        }
        val highEntropy = ByteArray(600) { nextByte() }
        val highEntropyPacked = DeterministicBlockCodecV1.compress(highEntropy)
        assertContentEquals(highEntropy, DeterministicBlockCodecV1.decompress(highEntropyPacked, highEntropy.size, 65_536))

        // MAX_DISTANCE boundary: 65_535 matchable vs 65_536 out-of-window.
        val marker = "BOUNDARY_MATCH_WINDOW_1234567890".encodeToByteArray()
        val at65535 = ByteArray(65_535 + marker.size + 16) { nextByte() }
        marker.copyInto(at65535, 0)
        marker.copyInto(at65535, 65_535)
        val packed65535 = DeterministicBlockCodecV1.compress(at65535)
        assertContentEquals(at65535, DeterministicBlockCodecV1.decompress(packed65535, at65535.size, 131_072))

        val at65536 = ByteArray(65_536 + marker.size + 16) { nextByte() }
        marker.copyInto(at65536, 0)
        marker.copyInto(at65536, 65_536)
        val packed65536 = DeterministicBlockCodecV1.compress(at65536)
        assertContentEquals(at65536, DeterministicBlockCodecV1.decompress(packed65536, at65536.size, 131_072))

        // Deterministic pseudo-random fuzz across varied sizes and repetition mixes.
        for (size in listOf(13, 17, 31, 128, 300, 1024, 4096)) {
            val mixed = ByteArray(size) { idx ->
                if ((idx / 16) % 2 == 0) (idx % 7).toByte() else nextByte()
            }
            val c1 = DeterministicBlockCodecV1.compress(mixed)
            val c2 = DeterministicBlockCodecV1.compress(mixed)
            assertContentEquals(c1, c2)
            assertContentEquals(mixed, DeterministicBlockCodecV1.decompress(c1, mixed.size, 65_536))
        }

        // Hostile/malformed inputs must fail closed.
        assertFails { DeterministicBlockCodecV1.decompress(ByteArray(0), -1, 65_536) }
        assertFails { DeterministicBlockCodecV1.decompress(ByteArray(0), 0, -1) }
        assertFails { DeterministicBlockCodecV1.decompress(byteArrayOf(0x00), 0, 65_536) }
        // offset == 0
        assertFails { DeterministicBlockCodecV1.decompress(byteArrayOf(0x10, 0x41, 0x00, 0x00), 5, 65_536) }
        // offset > outPos
        assertFails { DeterministicBlockCodecV1.decompress(byteArrayOf(0x10, 0x41, 0x02, 0x00), 5, 65_536) }
        // 0xFF-chain zip-bomb exceeding expectedLength / maxOutputBytes
        val zipBomb = byteArrayOf(0x1F, 0x41, 0x01, 0x00) + ByteArray(64) { 0xFF.toByte() } + byteArrayOf(0x00)
        assertFails { DeterministicBlockCodecV1.decompress(zipBomb, 64, 64) }
        // Trailing 0x00 byte after a match that already reached expectedLength (D2 regression guard).
        assertFails { DeterministicBlockCodecV1.decompress(byteArrayOf(0x10, 0x41, 0x01, 0x00, 0x00), 5, 65_536) }
        // Trailing zero-literal token at end of block with litLen == 0.
        assertFails { DeterministicBlockCodecV1.decompress(byteArrayOf(0x00), 1, 65_536) }
    }

    @Test
    public fun stockReadEvidenceCanonicalRoundTripIncompressibleMultiChunkAndNonCanonicalRejection() {
        // 1. Byte-for-byte encode(decode(bytes)) == bytes for both raw and compressed formats.
        val compressibleSources = (1..10).map { idx ->
            val payloadBytes = """{"schemaVersion":1,"scope":"${scope.storageKey()}","sku":"${id(600 + idx).value}","qty":100}"""
                .encodeToByteArray()
            StreamedSourceObservationV2.Current(
                key = AggregateKey("local.stock.v2.position", id(600 + idx)),
                generation = Revision(idx.toLong()),
                schema = "local.stock.v2.position/v1",
                payload = StoredBytes(payloadBytes),
                payloadHash = sha256(payloadBytes),
            )
        }
        val rawEncoded = StockReadEvidenceV1.proposedChanges(scope, producer, compressibleSources, compressed = false)
        val rawDecoded = assertNotNull(StockReadEvidenceV1.decodeChanges(scope, producer, rawEncoded))
        assertFalse(rawDecoded.usesCompressedFormat)
        val rawReencoded = StockReadEvidenceV1.proposedChanges(scope, producer, rawDecoded.sources, compressed = rawDecoded.usesCompressedFormat)
        assertEquals(rawEncoded.map { it.payload }, rawReencoded.map { it.payload })

        val compEncoded = StockReadEvidenceV1.proposedChanges(scope, producer, compressibleSources, compressed = true)
        val compDecoded = assertNotNull(StockReadEvidenceV1.decodeChanges(scope, producer, compEncoded))
        assertTrue(compDecoded.usesCompressedFormat)
        val compReencoded = StockReadEvidenceV1.proposedChanges(scope, producer, compDecoded.sources, compressed = compDecoded.usesCompressedFormat)
        assertEquals(compEncoded.map { it.payload }, compReencoded.map { it.payload })

        // 2. Incompressible payload automatically falls back to raw v1 format.
        var rng = 0x55AA55AA12345678L
        fun rndByte(): Byte {
            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 7)
            rng = rng xor (rng shl 17)
            return (rng and 0xFFL).toByte()
        }
        val incompressibleBytes = ByteArray(128) { rndByte() }
        val incompressibleSource = listOf(
            StreamedSourceObservationV2.Current(
                key = AggregateKey("x", DomainId("9f3c7a12-4e8b-4d61-a2f5-8c1e7b3d9a40")),
                generation = Revision(1),
                schema = "s",
                payload = StoredBytes(incompressibleBytes),
                payloadHash = sha256(incompressibleBytes),
            ),
        )
        val fallbackChanges = StockReadEvidenceV1.proposedChanges(scope, producer, incompressibleSource, compressed = true)
        val fallbackDecoded = assertNotNull(StockReadEvidenceV1.decodeChanges(scope, producer, fallbackChanges))
        assertFalse(fallbackDecoded.usesCompressedFormat, "Incompressible single-row payload must fall back to raw v1")
        assertEquals(incompressibleSource, fallbackDecoded.sources)

        // 3. Multi-chunk (> 60,000 B compressed) v1+lz4 round-trip and mixed-format chunk rejection.
        val multiChunkSources = (1..24).map { idx ->
            // Each row has ~3,200 high-entropy bytes + 1,000 repetitive bytes -> ~78 KB compressed (2 chunks) vs ~100 KB raw.
            val highEntropyPart = ByteArray(3_200) { rndByte() }
            val repPart = ByteArray(1_000) { 0x5A }
            val payloadBytes = highEntropyPart + repPart
            StreamedSourceObservationV2.Current(
                key = AggregateKey("local.stock.v2.position", id(800 + idx)),
                generation = Revision(idx.toLong()),
                schema = "local.stock.v2.position/v1",
                payload = StoredBytes(payloadBytes),
                payloadHash = sha256(payloadBytes),
            )
        }
        val multiComp = StockReadEvidenceV1.proposedChanges(scope, producer, multiChunkSources, compressed = true)
        assertTrue(multiComp.size >= 2, "Expected >=2 compressed chunks, got ${multiComp.size}")
        val multiDecoded = assertNotNull(StockReadEvidenceV1.decodeChanges(scope, producer, multiComp))
        assertTrue(multiDecoded.usesCompressedFormat)
        assertEquals(multiChunkSources.size, multiDecoded.sources.size)
        val multiRaw = StockReadEvidenceV1.proposedChanges(scope, producer, multiChunkSources, compressed = false)
        // Mixing a raw chunk with a compressed chunk must fail closed.
        assertFails { StockReadEvidenceV1.decodeChanges(scope, producer, listOf(multiComp[0], multiRaw[1])) }

        // 4. Non-canonical v1+lz4 frame (valid hashes & valid LZ4 decompression, but not canonical compress output) must fail closed (D1).
        val repPayload = ByteArray(400) { 0x41 }
        val repSource = listOf(
            StreamedSourceObservationV2.Current(
                key = AggregateKey("local.stock.v2.position", id(900)),
                generation = Revision(1),
                schema = "local.stock.v2.position/v1",
                payload = StoredBytes(repPayload),
                payloadHash = sha256(repPayload),
            ),
        )
        val canonicalComp = StockReadEvidenceV1.proposedChanges(scope, producer, repSource, compressed = true)
        val canonicalRaw = StockReadEvidenceV1.proposedChanges(scope, producer, repSource, compressed = false)
        // Extract exact raw stream bytes from raw chunk.
        val rawStream = StockFrameReaderV2(canonicalRaw.single().payload.copyBytes(), MAX_STORED_BYTES).run {
            text(48); scope(); producer(); int(); int(); int(); digest(); bytes(60_000)
        }
        // Build a valid but NON-canonical LZ4 block: locate the 400-byte 'A' run, emit prefix+1 as literals,
        // emit a suboptimal 300-byte match at offset=1 (instead of the full 399-byte match), then remaining bytes as literals.
        val canonicalPacked = DeterministicBlockCodecV1.compress(rawStream)
        val runStart = (0..rawStream.size - 400).first { start ->
            (0 until 400).all { rawStream[start + it] == 0x41.toByte() }
        }
        val prefixLen = runStart + 1 // literal run ends with first 'A' of the 400-byte run
        val matchBytes = 300 // suboptimal compared to full 399-byte match
        val suffixStart = prefixLen + matchBytes
        val suffixLen = rawStream.size - suffixStart
        assertTrue(prefixLen >= 15 && suffixLen >= 15)
        val nonCanonical = buildList<Byte> {
            // Token 1: litLen=prefixLen (>=15), matchLen-4 = matchBytes-4 (>=15)
            add(0xFF.toByte())
            var remLit = prefixLen - 15
            while (remLit >= 255) { add(0xFF.toByte()); remLit -= 255 }
            add(remLit.toByte())
            for (i in 0 until prefixLen) add(rawStream[i])
            // offset = 1 (little-endian)
            add(0x01); add(0x00)
            var remMatch = (matchBytes - 4) - 15
            while (remMatch >= 255) { add(0xFF.toByte()); remMatch -= 255 }
            add(remMatch.toByte())
            // Final literal sequence: suffixLen (>=15), match nibble = 0
            add(0xF0.toByte())
            var remSuf = suffixLen - 15
            while (remSuf >= 255) { add(0xFF.toByte()); remSuf -= 255 }
            add(remSuf.toByte())
            for (i in suffixStart until rawStream.size) add(rawStream[i])
        }.toByteArray()
        assertTrue(nonCanonical.size < rawStream.size)
        assertFalse(nonCanonical.contentEquals(canonicalPacked))
        assertContentEquals(rawStream, DeterministicBlockCodecV1.decompress(nonCanonical, rawStream.size, StockReadEvidenceV1.MAX_BYTES))
        val nonCanonicalChunkBytes = StockFrameWriterV2(MAX_STORED_BYTES).run {
            text("ukkera.stock/payment-read/v1+lz4", 48); scope(scope); producer(producer)
            int(0); int(1); int(rawStream.size); digest(sha256(rawStream))
            int(nonCanonical.size); digest(sha256(nonCanonical)); bytes(nonCanonical, 60_000); finish()
        }
        val nonCanonicalChange = AggregateChange(
            canonicalComp.single().key,
            null,
            StockReadEvidenceV1.SCHEMA,
            StoredBytes(nonCanonicalChunkBytes),
        )
        assertFails("Non-canonical v1+lz4 payload must fail closed") {
            StockReadEvidenceV1.decodeChanges(scope, producer, listOf(nonCanonicalChange))
        }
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

    @Test
    public fun compactionPlannerFailsClosedOnInvalidCoverageRefusalsMultiEpochAndNearLongMax() {
        val branchId = scope.branchId
        val authority1 = AuthorityIdentity(id(201), id(202), Revision(1))
        val authority2 = AuthorityIdentity(id(203), id(204), Revision(2))
        val cp1 = RecoveryCheckpoint(
            checkpointId = id(205),
            position = JournalPosition(branchId, authority1, JournalSequence(50_000L)),
            manifestSha256 = sha256("cp1".encodeToByteArray()).value,
        )
        val cp2 = RecoveryCheckpoint(
            checkpointId = id(206),
            position = JournalPosition(branchId, authority2, JournalSequence(80_000L)),
            manifestSha256 = sha256("cp2".encodeToByteArray()).value,
        )
        val txId = id(207)
        val genesisEv = evidenceRef(210, "genesis")
        val local1Ev = evidenceRef(211, "local-1")
        val local2Ev = evidenceRef(212, "local-2")
        val sealed1Ev = evidenceRef(213, "sealed-1")
        val tail2Ev = evidenceRef(214, "tail-2")
        val lookupEv = evidenceRef(215, "lookup")
        val archiveEv = evidenceRef(216, "archive-verified")
        val unverifiedEv = evidenceRef(217, "archive-unverified")
        val verifiedSet = setOf(genesisEv, local1Ev, local2Ev, sealed1Ev, tail2Ev, lookupEv, archiveEv)
        val verifier = RecoveryEvidenceVerifier { assertion ->
            if (assertion.branchId == branchId && assertion.evidence.isNotEmpty() && assertion.evidence.all { it in verifiedSet }) {
                EvidenceVerification.VERIFIED
            } else {
                EvidenceVerification.REFUSED
            }
        }
        val profile = LocalEvidenceRetentionProfileV1(
            receiptRemedyWindowDays = 30,
            accountingRecordWindowDays = 90,
            legalClaimWindowDays = 90,
            minimumHotIndexTailCount = 5_000L,
        )
        val planner = MasterHistoryCompactionPlannerV1(profile, verifier, segmentSize = 20_000L)
        val now = UtcInstant.parseCanonical("2026-12-13T12:00:00Z")
        val oldCommittedAt = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
        val admission = RecoveryAdmissionState.initiallyProvisioned(branchId)

        // 1. Fail closed when HistoryTail.Unknown or mismatched observation branchId (D4).
        val unknownTailCoverage = HistoryCoverage(
            branchId = branchId,
            epochs = listOf(
                EpochHistoryCoverage(
                    authority = authority1,
                    predecessorCheckpoint = null,
                    checkpoint = cp1,
                    availableRanges = listOf(
                        AvailableHistoryRange(SequenceRange(JournalSequence(1L), JournalSequence(50_000L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, local1Ev),
                    ),
                    knownGaps = emptyList(),
                    unavailableArchives = emptyList(),
                    tail = HistoryTail.Unknown,
                ),
            ),
            genesisAndChainEvidence = genesisEv,
        )
        val validObs1 = CoordinatedLookupObservation(branchId, OperationId(id(220).value), txId, authority1, cp1, lookupEv)
        val candidate1 = CompactionCandidateSegmentV1(authority1, SequenceRange(JournalSequence(1L), JournalSequence(20_000L)), oldCommittedAt, false, false, archiveEv)
        val failedUnknown = planner.executeCompaction(unknownTailCoverage, admission, listOf(candidate1), validObs1, now)
        assertEquals(CoverageAssessment.HISTORY_INCOMPLETE, failedUnknown.coverageAssessment)
        assertTrue(failedUnknown.compactedRanges.isEmpty())
        assertEquals(unknownTailCoverage, failedUnknown.updatedCoverage)

        val validCoverage = unknownTailCoverage.copy(
            epochs = listOf(unknownTailCoverage.epochs.single().copy(tail = HistoryTail.LiveWriterHead(txId, tail2Ev))),
        )
        val wrongBranchObs = CoordinatedLookupObservation(id(299), OperationId(id(221).value), txId, authority1, cp1, lookupEv)
        val failedWrongObs = planner.executeCompaction(validCoverage, admission, listOf(candidate1), wrongBranchObs, now)
        assertEquals(CoverageAssessment.INVALID_CHAIN_OR_SCOPE, failedWrongObs.coverageAssessment)
        assertTrue(failedWrongObs.compactedRanges.isEmpty())
        assertEquals(validCoverage, failedWrongObs.updatedCoverage)

        // 2. Refusal reasons: ARCHIVE_PROOF_REQUIRED (null & unverified), OPEN_CUSTODY_OR_REMEDY_ACTIVE,
        //    PROTECTED_HOT_TAIL_RANGE, HELD_OR_OBLIGATED_RANGE, WRONG_BRANCH.
        val refusalCandidates = listOf(
            candidate1.copy(protectedArchiveEvidence = null),
            candidate1.copy(protectedArchiveEvidence = unverifiedEv),
            candidate1.copy(coversOpenCustodyOrShift = true),
            candidate1.copy(referencedByActiveRemedyOrClaim = true),
            candidate1.copy(range = SequenceRange(JournalSequence(40_001L), JournalSequence(50_000L))),
        )
        val refusalResult = planner.executeCompaction(validCoverage, admission, refusalCandidates, validObs1, now)
        assertTrue(refusalResult.compactedRanges.isEmpty())
        assertEquals(
            listOf(
                CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED,
                CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED,
                CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE,
                CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE,
                CompactionRefusalReasonV1.PROTECTED_HOT_TAIL_RANGE,
            ),
            refusalResult.skippedRefusals,
        )
        assertEquals(CoverageAssessment.VERIFIED_COMPLETE, refusalResult.coverageAssessment)

        val holdId = id(230)
        val heldAdmission = admission.copy(
            revision = Revision(1),
            incidentId = holdId,
            sourceCheckpoint = cp1,
            holds = listOf(
                RecoveryResourceHold(holdId, listOf(RecoveryResourceSelector.WholeBranch), RecoveryHoldReason.RESTORED_STATE_NOT_TRUSTWORTHY, Revision(1)),
            ),
        )
        val heldResult = planner.executeCompaction(validCoverage, heldAdmission, listOf(candidate1), validObs1, now)
        assertTrue(heldResult.compactedRanges.isEmpty())
        assertEquals(listOf(CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE), heldResult.skippedRefusals)

        val wrongBranchAdmission = RecoveryAdmissionState.initiallyProvisioned(id(298))
        val wrongBranchResult = planner.executeCompaction(validCoverage, wrongBranchAdmission, listOf(candidate1), validObs1, now)
        assertTrue(wrongBranchResult.compactedRanges.isEmpty())
        assertEquals(listOf(CompactionRefusalReasonV1.WRONG_BRANCH), wrongBranchResult.skippedRefusals)

        // 3. headSeq <= minimumHotIndexTailCount yields empty plan.
        val smallCp = cp1.copy(position = JournalPosition(branchId, authority1, JournalSequence(5_000L)))
        val smallCoverage = validCoverage.copy(
            epochs = listOf(
                validCoverage.epochs.single().copy(
                    checkpoint = smallCp,
                    availableRanges = listOf(
                        AvailableHistoryRange(SequenceRange(JournalSequence(1L), JournalSequence(5_000L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, local1Ev),
                    ),
                ),
            ),
        )
        assertTrue(planner.planEligibleHotTailSegments(smallCoverage).isEmpty())

        // 4. Multi-epoch coverage with unsorted availableRanges plans in sorted order.
        val multiEpochCoverage = HistoryCoverage(
            branchId = branchId,
            epochs = listOf(
                EpochHistoryCoverage(
                    authority = authority1,
                    predecessorCheckpoint = null,
                    checkpoint = cp1,
                    availableRanges = listOf(
                        AvailableHistoryRange(SequenceRange(JournalSequence(25_001L), JournalSequence(50_000L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, local1Ev),
                        AvailableHistoryRange(SequenceRange(JournalSequence(1L), JournalSequence(25_000L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, local1Ev),
                    ),
                    knownGaps = emptyList(),
                    unavailableArchives = emptyList(),
                    tail = HistoryTail.SealedFinalCut(sealed1Ev),
                ),
                EpochHistoryCoverage(
                    authority = authority2,
                    predecessorCheckpoint = cp1,
                    checkpoint = cp2,
                    availableRanges = listOf(
                        AvailableHistoryRange(SequenceRange(JournalSequence(50_001L), JournalSequence(80_000L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, local2Ev),
                    ),
                    knownGaps = emptyList(),
                    unavailableArchives = emptyList(),
                    tail = HistoryTail.LiveWriterHead(txId, tail2Ev),
                ),
            ),
            genesisAndChainEvidence = genesisEv,
        )
        val multiPlans = planner.planEligibleHotTailSegments(multiEpochCoverage)
        assertTrue(multiPlans.any { it.authority == authority1 } && multiPlans.any { it.authority == authority2 })
        assertEquals(1L, multiPlans.first { it.authority == authority1 }.range.first.value)

        // 5. Near-Long.MAX_VALUE sequence numbers do not overflow Long (D5).
        val nearMaxHead = Long.MAX_VALUE
        val nearMaxFirst = Long.MAX_VALUE - 12_000L
        val nearMaxCp = cp1.copy(position = JournalPosition(branchId, authority1, JournalSequence(nearMaxHead)))
        val nearMaxCoverage = validCoverage.copy(
            epochs = listOf(
                validCoverage.epochs.single().copy(
                    checkpoint = nearMaxCp,
                    availableRanges = listOf(
                        AvailableHistoryRange(SequenceRange(JournalSequence(nearMaxFirst), JournalSequence(nearMaxHead)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, local1Ev),
                    ),
                ),
            ),
        )
        val nearMaxPlans = MasterHistoryCompactionPlannerV1(profile, verifier, segmentSize = 10_000L).planEligibleHotTailSegments(nearMaxCoverage)
        assertEquals(1, nearMaxPlans.size)
        assertEquals(nearMaxFirst, nearMaxPlans.single().range.first.value)
        assertEquals(nearMaxHead - 5_000L, nearMaxPlans.single().range.last.value)

        // 6. Small segmentSize across large range is safely capped below MAX_RECOVERY_ITEMS (4096) without throwing (D5).
        val tinyPlanner = MasterHistoryCompactionPlannerV1(profile, verifier, segmentSize = 1L)
        val cappedPlans = tinyPlanner.planEligibleHotTailSegments(validCoverage)
        assertTrue(cappedPlans.size <= 4094, "Expected plan size capped safely below 4096, got ${cappedPlans.size}")
    }
}
