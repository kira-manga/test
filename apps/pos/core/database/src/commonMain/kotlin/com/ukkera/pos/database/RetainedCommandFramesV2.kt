package com.ukkera.pos.database

import androidx.sqlite.SQLiteStatement
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CompanyBusinessPublicationOutput
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant

/** Literal direct-source identity, never proof of current authority or complete history. */
public data class StreamedProducerIdentityV2(
    public val operationId: OperationId,
    public val command: CommandKey,
    public val originalActorId: DomainId,
    public val semanticDigest: PayloadDigest,
)

public sealed interface StreamedSourceObservationV2 {
    public data class Aggregate(
        public val key: AggregateKey,
        public val generation: Revision,
        public val schema: String,
        public val payload: StoredBytes,
        public val payloadHash: PayloadDigest,
        public val producer: StreamedProducerIdentityV2,
    ) : StreamedSourceObservationV2 {
        init {
            requireProtocolName(schema)
            stockSqlRequireV2(generation.value >= 1 && sha256(payload.copyBytes()) == payloadHash)
        }
    }
    /** Literal current nonstock authority input. Its typed authority reader, not this DTO,
     * establishes catalog/policy publication; it does not fabricate a stock original producer. */
    public data class Current(
        public val key: AggregateKey,
        public val generation: Revision,
        public val schema: String,
        public val payload: StoredBytes,
        public val payloadHash: PayloadDigest,
    ) : StreamedSourceObservationV2 {
        init { requireProtocolName(schema); stockSqlRequireV2(generation.value >= 1 && sha256(payload.copyBytes()) == payloadHash) }
    }
    /** Literal nonstock aggregate absence rechecked on the actual loan before any writes.
     * A typed consumer must account for the absent key and its authority/fallback rule. This
     * does not stand in for the owner's complete physical census, nor mean missing stock is empty. */
    public data class CurrentAbsent(public val key: AggregateKey) : StreamedSourceObservationV2 {
        init { stockSqlRequireV2(key.kind !in StockRelationalKindsV2.all) }
    }
    /** Only a never-stocked item coordinate, not empty stock or absent physical custody.
     * The typed consumer requires the genuine activation and null permanent item claim;
     * owner verification separately rechecks the actual complete native item absence. */
    public data class StockItemAbsent(public val key: AggregateKey) : StreamedSourceObservationV2 {
        init { stockSqlRequireV2(key.kind == StockRelationalKindsV2.ITEM) }
    }
    /** Owner-observed complete fixed SQL range. Every member is literal below; a hash alone is NOT coverage. */
    public data class StockRange(public val query: StockQueryV2, public val count: Long,
        public val commitment: PayloadDigest) : StreamedSourceObservationV2 {
        init { stockSqlRequireV2(count >= 0) }
    }
    public data class StockMember(public val query: StockQueryV2, public val ordinal: Long,
        public val record: StockIndexRecordV2) : StreamedSourceObservationV2 {
        init { stockSqlRequireV2(ordinal >= 0) }
    }
    /** Whole branch estate, originated only by the actual owner's unfiltered typed census.
     * This is literal negative membership, not a caller-owned migration/absence certificate. */
    public data class EstateMember(public val ordinal: Long, public val record: StockEstateRecordV2) : StreamedSourceObservationV2 {
        init { stockSqlRequireV2(ordinal >= 0) }
    }
    public data class EstateEnd(public val count: Long, public val commitment: PayloadDigest) : StreamedSourceObservationV2 {
        init { stockSqlRequireV2(count >= 0) }
    }
    /** Null is the observed actual claim absence in this loan, not a reusable absence proof. */
    public data class Claim(public val key: ClaimKey, public val ownerId: DomainId?) : StreamedSourceObservationV2
}

public data class StreamedEffectV2(public val kind: String, public val id: DomainId, public val payload: StoredBytes) {
    init { requireProtocolName(kind) }
}

/** Explicit ordered tags; increasing global counts are Longs, not an arbitrary sale-size cap. */
public enum class StreamedSectionV2(public val tag: Int) {
    NORMALIZED(1), RESULT(2), WRITES(3), CLAIMS(4), JOBS(5), SOURCES(6), EFFECTS(7), RESOURCES(8);
    internal companion object {
        fun fromTag(tag: Int): StreamedSectionV2 = entries.singleOrNull { it.tag == tag } ?: stockSqlUnavailableV2()
    }
}

public sealed interface RetainedCommandFrameV2 {
    public val section: StreamedSectionV2
    public data class Normalized(public val body: StoredBytes) : RetainedCommandFrameV2 { override val section: StreamedSectionV2 = StreamedSectionV2.NORMALIZED }
    public data class Result(public val body: StoredBytes) : RetainedCommandFrameV2 { override val section: StreamedSectionV2 = StreamedSectionV2.RESULT }
    public data class Write(public val value: RetainedAggregateWrite) : RetainedCommandFrameV2 { override val section: StreamedSectionV2 = StreamedSectionV2.WRITES }
    public data class Claim(public val value: RetainedClaimChange) : RetainedCommandFrameV2 { override val section: StreamedSectionV2 = StreamedSectionV2.CLAIMS }
    public data class Job(public val ordinal: Long, public val value: RetainedJobIntent) : RetainedCommandFrameV2 {
        override val section: StreamedSectionV2 = StreamedSectionV2.JOBS
        init { stockSqlRequireV2(ordinal >= 1) }
    }
    public data class Source(public val value: StreamedSourceObservationV2) : RetainedCommandFrameV2 { override val section: StreamedSectionV2 = StreamedSectionV2.SOURCES }
    public data class Effect(public val value: StreamedEffectV2) : RetainedCommandFrameV2 { override val section: StreamedSectionV2 = StreamedSectionV2.EFFECTS }
    public data class Resource(public val value: RecoveryResourceKey) : RetainedCommandFrameV2 { override val section: StreamedSectionV2 = StreamedSectionV2.RESOURCES }
}

public data class StreamedSectionSummaryV2(public val count: Long, public val bytes: Long, public val commitment: PayloadDigest) {
    init { stockSqlRequireV2(count >= 0 && bytes >= 0) }
}

public data class RetainedCommandIdentityV2(
    public val scope: BranchScope,
    public val producer: StreamedProducerIdentityV2,
    public val assignmentId: DomainId,
    public val authorityEpoch: Revision,
    public val sequence: JournalSequence,
    public val recordedAt: UtcInstant,
    public val authenticationId: DomainId,
    public val policyRevision: Revision,
    public val resultHash: PayloadDigest,
    public val previousJournalHash: PayloadDigest,
) {
    init { stockSqlRequireV2(sequence.value >= 1); requireEvidenceV1Time(recordedAt) }
}

public sealed interface RetainedOriginalV2 {
    public class Legacy internal constructor(public val evidence: RetainedCommandEvidence) : RetainedOriginalV2
    public class Streamed internal constructor(public val evidence: RetainedStreamedCommand) : RetainedOriginalV2
}

/** Core-owned original readers only. The ordinary reader retains its actual StockSqlLoan;
 * startup retains complete native-selected immutable frames and its active historical cut.
 * Neither route accepts a supplied current CommandReadView or a caller-selected SQL callback. */
internal interface RetainedStreamedCommandReader {
    fun observeReadSite(site: RetainedOriginalReadSite) = Unit
    fun observeQueuedStockProducer(owner: CommandKey, predecessor: CommandKey) = Unit
    suspend fun requireCurrent(evidence: RetainedStreamedCommand)
    suspend fun requireCurrentInLiteralBatch(evidence: RetainedStreamedCommand) = requireCurrent(evidence)
    suspend fun frames(evidence: RetainedStreamedCommand, consume: suspend (RetainedCommandFrameV2) -> Unit)
    suspend fun requireSameLiteralStream(evidence: RetainedStreamedCommand) = frames(evidence) { }
    suspend fun requireSameLiteralStreamInBatch(evidence: RetainedStreamedCommand) {
        requireCurrent(evidence)
        requireSameLiteralStream(evidence)
    }
    suspend fun read(owner: RetainedStreamedCommand, operationId: OperationId): RetainedOriginalV2?
    suspend fun readObservingFrames(owner: RetainedStreamedCommand, operationId: OperationId,
        observe: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? = read(owner, operationId)
    suspend fun readSelectingVerifiedFrames(owner: RetainedStreamedCommand, operationId: OperationId,
        select: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? = read(owner, operationId)
    suspend fun completedNativeBusinessPublicationsBefore(evidence: RetainedStreamedCommand): List<CompanyBusinessPublicationOutput>
    suspend fun hasJoinedEarlierProducer(owner: RetainedStreamedCommand, earlier: RetainedStreamedCommand,
        verifier: RuntimeHistoricalStreamedProducer): Boolean = false
}

/**
 * Owner-bound, already structurally read to EOF. It is still NOT a typed business-producer pass.
 * Each revisit traverses every frame again to EOF; a favorable early matching write cannot
 * bypass later claims, originals, malformed sections, extra fragments, or failed cancellation.
 */
public class RetainedStreamedCommand internal constructor(
    private val reader: RetainedStreamedCommandReader,
    internal val root: JournalRootV2,
    public val journalHash: PayloadDigest,
    public val normalized: StoredBytes,
    public val result: StoredBytes,
) {
    public val identity: RetainedCommandIdentityV2 get() = root.identity
    /** Records an opt-in diagnostic counter on this reader. */
    public fun observeReadSite(site: RetainedOriginalReadSite): Unit = reader.observeReadSite(site)
    /** Opt-in counts only. Reporting an edge does not qualify its source. */
    public fun observeQueuedStockProducer(predecessor: RetainedStreamedCommand): Unit =
        reader.observeQueuedStockProducer(identity.producer.command, predecessor.identity.producer.command)
    /** Return this exact live streamed original wrapped as [RetainedOriginalV2] without re-reading storage. */
    public fun asRetainedOriginal(): RetainedOriginalV2 = RetainedOriginalV2.Streamed(this)

    /** The owning reader's exact currentness check only: active owning loan/session and the
     * byte-identical stored root envelope (whose commitment binds every fragment). It reads
     * no frame and is NOT a fragment/EOF traversal or producer pass. A caller replaying frames
     * observed by an earlier COMPLETE [frames] traversal of this same instance must still run
     * [requireSameLiteralStream] before it accepts or hands out its verification. */
    public suspend fun requireCurrent() { reader.requireCurrent(this) }

    /** Check this exact live loan for a selection from previously verified frames.
     * A normal literal batch closes the physical root and every fragment before
     * return. Outside that batch the ordinary root check still runs immediately. */
    public suspend fun requireCurrentInLiteralBatch() { reader.requireCurrentInLiteralBatch(this) }
    public suspend fun frames(consume: suspend (RetainedCommandFrameV2) -> Unit) {
        reader.requireCurrent(this)
        reader.frames(this, consume)
    }
    /** Re-establish every literal fragment of this already canonically verified
     * original on its same active loan. This provides only byte-identity evidence,
     * never new authority, a fresh typed producer or a proof for a different root. */
    public suspend fun requireSameLiteralStream() {
        reader.requireCurrent(this)
        reader.requireSameLiteralStream(this)
    }

    /** Require the same physical checks before the owning literal batch returns.
     * Only an exact original already checked in that batch can share its closing
     * traversal. Other readers and unestablished originals check immediately. */
    public suspend fun requireSameLiteralStreamInBatch() { reader.requireSameLiteralStreamInBatch(this) }

    /** Same actual active loan, complete v1 pair or v2 stream. Structural facts, NOT a producer pass. */
    public suspend fun original(operationId: OperationId): RetainedOriginalV2? {
        reader.requireCurrent(this)
        return reader.read(this, operationId)
    }
    /** Observe structural DATA during a supported reader's normal lookup. Values seen
     * before normal return are provisional; they cannot substitute for lookup completion,
     * canonical validation, lineage or typed verification. Readers that cannot fuse traversal
     * call no observer and leave the caller's separate verification path available. */
    public suspend fun originalObservingFrames(operationId: OperationId,
        observe: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? {
        reader.requireCurrent(this)
        return reader.readObservingFrames(this, operationId, observe)
    }

    /** Select literal DATA after the reader has verified the entire original and its result.
     * Large streams and readers without bounded selection return the original without
     * invoking the callback. The caller must then use its ordinary complete traversal.
     * A literal selection is not typed producer qualification or authority. */
    public suspend fun originalSelectingVerifiedFrames(operationId: OperationId,
        select: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? {
        reader.requireCurrent(this)
        return reader.readSelectingVerifiedFrames(this, operationId, select)
    }

    /** Within this active native history scan, the same installed verifier may have
     * already completed the exact earlier original. The caller still selects and
     * authenticates its actual frames and literal source links. Ordinary SQL has
     * no completed native scan proof for this query. */
    public suspend fun hasJoinedEarlierProducer(earlier: RetainedStreamedCommand,
        verifier: RuntimeHistoricalStreamedProducer): Boolean = reader.hasJoinedEarlierProducer(this, earlier, verifier)

    /** Original serial-qualification time only, never the current clock or recordedAt.
     * The retained v2 format carries no qualified serial-time observation. An active
     * reader cannot reconstruct it from audit time, an interval or a stored result. */
    public suspend fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? {
        reader.requireCurrent(this)
        return null
    }
    /** Exact native completed-output membership observed by THIS original command.
     * Only an active native-history reader can bind its actual original event/cut.
     * Ordinary retained SQL has no such source and throws unavailable; neither today's
     * native ledger nor absent literal frames supplies an empty historical membership. */
    public suspend fun completedNativeBusinessPublicationsBefore(): List<CompanyBusinessPublicationOutput> {
        reader.requireCurrent(this)
        val publications = reader.completedNativeBusinessPublicationsBefore(this)
        reader.requireCurrent(this)
        return publications
    }
    /** One ACTUAL retained observation, projected by core after complete loan-bound traversal.
     * A supplied DTO cannot mint StoredAggregate or impersonate a historical CommandReadView.
     * Null means no literal row observation here, not authoritative current stock absence. */
    public suspend fun sourceRow(key: AggregateKey): StoredAggregate? {
        var found: StoredAggregate? = null
        var absent = false
        frames { frame -> when (val value = (frame as? RetainedCommandFrameV2.Source)?.value) {
            is StreamedSourceObservationV2.Aggregate -> if (value.key == key) {
                stockSqlRequireV2(found == null && !absent)
                found = StoredAggregate(key, value.generation, value.schema, value.payload, value.payloadHash)
            }
            is StreamedSourceObservationV2.Current -> if (value.key == key) {
                stockSqlRequireV2(found == null && !absent)
                found = StoredAggregate(key, value.generation, value.schema, value.payload, value.payloadHash)
            }
            is StreamedSourceObservationV2.StockItemAbsent -> if (value.key == key) { stockSqlRequireV2(found == null && !absent); absent = true }
            is StreamedSourceObservationV2.CurrentAbsent -> if (value.key == key) { stockSqlRequireV2(found == null && !absent); absent = true }
            else -> Unit
        } }
        return found
    }

    /** Literal after-write row from THIS original, never the current mutable aggregate. */
    public suspend fun writeRow(key: AggregateKey): StoredAggregate? {
        var found: StoredAggregate? = null
        frames { frame ->
            val value = (frame as? RetainedCommandFrameV2.Write)?.value
            if (value?.key == key) {
                stockSqlRequireV2(found == null)
                found = StoredAggregate(key, value.storageGeneration, value.schema, value.payload, value.payloadDigest)
            }
        }
        return found
    }

    /** Match up to four exact keys during one complete original traversal. An absent
     * key is omitted only after the same native fragment, identity and EOF checks. */
    public suspend fun writeRows(vararg keys: AggregateKey): Map<AggregateKey, StoredAggregate> {
        val requested = keys.toSet()
        stockSqlRequireV2(keys.size in 1..4 && requested.size == keys.size)
        val found = linkedMapOf<AggregateKey, StoredAggregate>()
        frames { frame ->
            val write = (frame as? RetainedCommandFrameV2.Write)?.value ?: return@frames
            if (write.key in requested) {
                stockSqlRequireV2(write.key !in found)
                found[write.key] = StoredAggregate(write.key, write.storageGeneration, write.schema, write.payload, write.payloadDigest)
            }
        }
        return found
    }

    /** Literal pre-write estate captured by the owner. Every original reference is joined
     * to the ACTUAL full retained v1 pair or v2 stream again, never trusted from its hash alone. */
    public suspend fun stockEstate(consume: suspend (StockEstateRecordV2) -> Unit): StreamedSourceObservationV2.EstateEnd {
        val chain = StockEstateChainV2()
        var terminal: StreamedSourceObservationV2.EstateEnd? = null
        frames { frame -> when (val value = (frame as? RetainedCommandFrameV2.Source)?.value) {
            is StreamedSourceObservationV2.EstateMember -> {
                stockSqlRequireV2(value.ordinal == chain.count)
                val row = value.record
                if (row is StockEstateRecordV2.Original) {
                    val actual = original(row.operationId) ?: stockSqlUnavailableV2()
                    stockSqlRequireV2(stockEstateOriginalV2(actual) == row && row.operationId != identity.producer.operationId)
                }
                chain.append(row); consume(row)
            }
            is StreamedSourceObservationV2.EstateEnd -> { stockSqlRequireV2(terminal == null); terminal = value }
            else -> Unit
        } }
        val expected = terminal ?: stockSqlUnavailableV2()
        stockSqlRequireV2(chain.finish() == expected)
        return expected
    }

    /** Replays the COMPLETE literal owner-observed range, not a requested favorable row. */
    public suspend fun stockRange(query: StockQueryV2, consume: suspend (StockIndexRecordV2) -> Unit) {
        var terminal: StreamedSourceObservationV2.StockRange? = null
        val chain = StockRangeChainV2(query)
        frames { frame ->
            val value = (frame as? RetainedCommandFrameV2.Source)?.value
            when {
                value is StreamedSourceObservationV2.StockRange && value.query == query -> {
                    stockSqlRequireV2(terminal == null); terminal = value
                }
                value is StreamedSourceObservationV2.StockMember && value.query == query -> {
                    stockSqlRequireV2(value.ordinal == chain.count)
                    chain.append(value.record); consume(value.record)
                }
            }
        }
        stockSqlRequireV2(terminal != null && chain.finish() == terminal)
    }
    public suspend fun sectionSummary(section: StreamedSectionV2): StreamedSectionSummaryV2 {
        val commitment = StockSectionChainV2(section)
        frames { if (it.section == section) commitment.append(RetainedCommandFramesV2.encode(it)) }
        return commitment.finish()
    }

    /** Calculate two independent, domain-separated section commitments from one complete original. */
    public suspend fun sectionSummaries(first: StreamedSectionV2,
        second: StreamedSectionV2): Pair<StreamedSectionSummaryV2, StreamedSectionSummaryV2> {
        require(first != second)
        val firstCommitment = StockSectionChainV2(first)
        val secondCommitment = StockSectionChainV2(second)
        frames { frame ->
            when (frame.section) {
                first -> firstCommitment.append(RetainedCommandFramesV2.encode(frame))
                second -> secondCommitment.append(RetainedCommandFramesV2.encode(frame))
                else -> Unit
            }
        }
        return firstCommitment.finish() to secondCommitment.finish()
    }
}

/** Same owned connection, metadata before BOTH root/result BLOBs and before EACH fragment BLOB. */
public class RetainedOriginalReader internal constructor(
    private val loan: StockSqlLoan,
    private val settledState: () -> RuntimeHistoryCheckoutState? = { null },
) {
    private data class ParsedOriginal(val original: RetainedStreamedCommand, val bytes: Int)
    private data class ParsedLegacy(val original: RetainedCommandEvidence, val bytes: Int)
    internal class ParsedFrames internal constructor(internal val values: List<RetainedCommandFrameV2>,
        internal val ends: LongArray, internal val fragmentHashes: List<PayloadDigest>, internal val bytes: Int)

    /** An optimization for this exact live Master. Stores only canonical data,
     * never a loan, a reader handle, typed producer success or authority. */
    internal class OwnerFrameMemo(
        private val maxFramesBytes: Int = OWNER_FRAMES_BYTES,
    ) {
        internal class Entry(val envelope: StoredBytes, val journalHash: String,
            val normalized: StoredBytes, val result: StoredBytes, val frames: ParsedFrames) {
            val bytes: Int = 320 + envelope.size + normalized.size + result.size + journalHash.length * 2 + frames.bytes
        }
        internal class LegacyEntry(val original: RetainedCommandEvidence, val bytes: Int)
        private val lock = LocalAuthorizationObservationLock()
        // Scan-resistant segmented LRU (75% protected, 25% probationary): repeated
        // hot producers promote to protected so cyclic scans larger than capacity do
        // not evict the entire working set into a 0%-hit thrash.
        private val protectedEntries = linkedMapOf<OperationId, Entry>()
        private var protectedBytes = 0
        private val probationaryEntries = linkedMapOf<OperationId, Entry>()
        private var probationaryBytes = 0
        private val protectedLimit: Int = if (maxFramesBytes <= 0) 0 else ((maxFramesBytes.toLong() * 3L) / 4L).toInt()
        private val legacyEntries = linkedMapOf<Pair<BranchScope, OperationId>, LegacyEntry>()
        private var legacyBytes = 0
        private var closed = false

        internal fun matching(id: OperationId, row: JournalRow): Entry? {
            lock.lock()
            try {
                if (closed) return null
                protectedEntries[id]?.let { entry ->
                    if (entry.journalHash != row.hash || !entry.envelope.bytes().contentEquals(row.envelope)) return null
                    protectedEntries.remove(id)
                    protectedEntries[id] = entry
                    return entry
                }
                val entry = probationaryEntries[id] ?: return null
                if (entry.journalHash != row.hash || !entry.envelope.bytes().contentEquals(row.envelope)) return null
                if (entry.bytes <= protectedLimit) {
                    probationaryEntries.remove(id)
                    probationaryBytes -= entry.bytes
                    while (protectedEntries.isNotEmpty() && entry.bytes > protectedLimit - protectedBytes) {
                        val demotedKey = protectedEntries.keys.first()
                        val demoted = checkNotNull(protectedEntries.remove(demotedKey))
                        protectedBytes -= demoted.bytes
                        probationaryEntries[demotedKey] = demoted
                        probationaryBytes += demoted.bytes
                    }
                    protectedEntries[id] = entry
                    protectedBytes += entry.bytes
                    evictFor(0)
                } else {
                    probationaryEntries.remove(id)
                    probationaryEntries[id] = entry
                }
                return entry
            } finally { lock.unlock() }
        }
        internal fun remember(id: OperationId, entry: Entry) {
            lock.lock()
            try {
                if (closed || entry.bytes <= 0 || entry.bytes > maxFramesBytes) return
                if (id in protectedEntries) {
                    protectedBytes -= checkNotNull(protectedEntries.remove(id)).bytes
                    if (entry.bytes <= protectedLimit) {
                        while (protectedEntries.isNotEmpty() && entry.bytes > protectedLimit - protectedBytes) {
                            val demotedKey = protectedEntries.keys.first()
                            val demoted = checkNotNull(protectedEntries.remove(demotedKey))
                            protectedBytes -= demoted.bytes
                            probationaryEntries[demotedKey] = demoted
                            probationaryBytes += demoted.bytes
                        }
                        evictFor(entry.bytes)
                        protectedEntries[id] = entry
                        protectedBytes += entry.bytes
                        return
                    }
                } else {
                    probationaryEntries.remove(id)?.let { probationaryBytes -= it.bytes }
                }
                evictFor(entry.bytes)
                probationaryEntries[id] = entry
                probationaryBytes += entry.bytes
            } finally { lock.unlock() }
        }
        private fun evictFor(neededBytes: Int) {
            while (probationaryEntries.isNotEmpty() && neededBytes > maxFramesBytes - (probationaryBytes + protectedBytes)) {
                probationaryBytes -= checkNotNull(probationaryEntries.remove(probationaryEntries.keys.first())).bytes
            }
            while (protectedEntries.isNotEmpty() && neededBytes > maxFramesBytes - (probationaryBytes + protectedBytes)) {
                protectedBytes -= checkNotNull(protectedEntries.remove(protectedEntries.keys.first())).bytes
            }
        }
        internal fun matchingLegacy(scope: BranchScope, id: OperationId): RetainedCommandEvidence? {
            lock.lock()
            try {
                if (closed) return null
                val key = scope to id
                val entry = legacyEntries.remove(key) ?: return null
                legacyEntries[key] = entry
                return entry.original
            } finally { lock.unlock() }
        }
        internal fun rememberLegacy(scope: BranchScope, id: OperationId, original: RetainedCommandEvidence, entryBytes: Long) {
            if (entryBytes <= 0L || entryBytes > OWNER_LEGACY_BYTES) return
            val sized = entryBytes.toInt()
            lock.lock()
            try {
                if (closed) return
                val key = scope to id
                legacyEntries.remove(key)?.let { legacyBytes -= it.bytes }
                while (sized > OWNER_LEGACY_BYTES - legacyBytes) {
                    legacyBytes -= checkNotNull(legacyEntries.remove(legacyEntries.keys.first())).bytes
                }
                legacyEntries[key] = LegacyEntry(original, sized)
                legacyBytes += sized
            } finally { lock.unlock() }
        }
        internal fun close() {
            lock.lock()
            try {
                closed = true
                protectedEntries.clear()
                protectedBytes = 0
                probationaryEntries.clear()
                probationaryBytes = 0
                legacyEntries.clear()
                legacyBytes = 0
            } finally { lock.unlock() }
        }

        private companion object {
            const val OWNER_FRAMES_BYTES = 96 * 1_024 * 1_024
            const val OWNER_LEGACY_BYTES = 32 * 1_024 * 1_024
        }
    }

    // Retain only closed canonical parses on this exact active SQL loan. Fresh row
    // shapes and root/result binding still run for every selection.
    private class LiteralRoot(val root: JournalRootV2, val journalHash: PayloadDigest) {
        var reused: Boolean = false
        var reusedPairResult: StoredBytes? = null
    }
    private class LiteralLegacy(val original: RetainedCommandEvidence) {
        var reused: Boolean = false
    }
    private var literalBatch: MutableMap<OperationId, LiteralRoot>? = null
    private var literalBatchBytes = 0
    private var literalLegacyBatch: MutableMap<OperationId, LiteralLegacy>? = null
    private var literalLegacyBatchBytes = 0

    /**
     * A completed original in this unchanged IMMEDIATE transaction can share
     * repeated fragment traversal until this protected proof returns. Every
     * reused root and all its actual fragment bytes close again before return.
     * Reuse is byte-verified first and never outlives the original writer loan.
     */
    public suspend fun <T> withLiteralRevalidationBatch(use: suspend () -> T): T {
        loan.requireBody()
        if (literalBatch != null) return use()
        val roots = linkedMapOf<OperationId, LiteralRoot>()
        val legacyEntries = linkedMapOf<OperationId, LiteralLegacy>()
        literalBatch = roots
        literalLegacyBatch = legacyEntries
        try {
            val value = try {
                use()
            } catch (failure: Throwable) {
                if (failure is kotlin.coroutines.cancellation.CancellationException || loan.isPoisoned) throw failure
                // A domain rejection may later become a durable no-effect
                // result. Failed literal evidence must take precedence.
                try { revalidateLiteralRoots(roots.values, legacyEntries.values) }
                catch (invalid: Throwable) {
                    if (invalid !== failure) invalid.addSuppressed(failure)
                    throw invalid
                }
                throw failure
            }
            revalidateLiteralRoots(roots.values, legacyEntries.values)
            return value
        } finally {
            literalBatch = null
            literalBatchBytes = 0
            roots.clear()
            literalLegacyBatch = null
            literalLegacyBatchBytes = 0
            legacyEntries.clear()
        }
    }
    private suspend fun revalidateLiteralRoots(roots: Collection<LiteralRoot>, legacyEntries: Collection<LiteralLegacy>) = poisonOnFailure {
        for (group in roots.filter { it.reusedPairResult != null }.chunked(LITERAL_REVALIDATION_GROUP)) {
            if (group.size == 1) {
                val original = group.single()
                val pair = readEntry(original.root.identity.producer.operationId) ?: stockSqlUnavailableV2()
                requireLiteralPair(original, pair)
            } else requireLiteralPairs(group)
        }
        for (group in roots.filter { it.reused }.chunked(LITERAL_REVALIDATION_GROUP)) {
            if (group.size == 1) {
                val original = group.single()
                requireCurrentRoot(original.root, original.journalHash)
                scanFragments(original.root, RetainedStreamReadKind.BATCH_CLOSE, {}, {})
            } else requireLiteralGroup(group)
        }
        for (group in legacyEntries.filter { it.reused }.chunked(LITERAL_REVALIDATION_GROUP)) {
            if (group.size == 1) {
                val entry = group.single()
                val pair = readEntry(entry.original.operationId) ?: stockSqlUnavailableV2()
                try { requireLiteralLegacyPair(entry.original, pair) }
                finally { pair.operation.result.fill(0); pair.journal.envelope.fill(0) }
            } else requireLiteralLegacyPairs(group)
        }
    }

    private fun requireLiteralLegacyPair(original: RetainedCommandEvidence, pair: RetainedEntry) {
        stockSqlRequireV2(!pair.isRoot && matchesLegacyPair(original, pair.operation, pair.journal))
    }

    /** Independently re-check all reused legacy original pairs against SQLite before batch exit.
     * Every column, result byte, full SHA-256 envelope hash, settled-state binding and EOF are verified. */
    private suspend fun requireLiteralLegacyPairs(group: List<LiteralLegacy>) {
        val expected = group.associateBy { it.original.operationId.value }.toMutableMap()
        stockSqlRequireV2(expected.size == group.size)
        val requested = group.indices.joinToString(",") { "(?${it + 2})" }
        val verifiedMeta = ArrayList<Triple<OperationId, OperationRow, JournalRow>>(group.size)
        loan.sql("WITH wanted(operationId) AS (VALUES $requested) SELECT " +
            pairColumns("wanted.operationId", MAX_RETAINED_ENVELOPE_BYTES) + ",wanted.operationId FROM wanted " +
            "LEFT JOIN (SELECT CASE WHEN ${operationStorage()} THEN length(result) ELSE -1 END AS bytes,* " +
            "FROM main.operation_result WHERE scope=?1) o ON o.operationId=wanted.operationId " +
            "LEFT JOIN (SELECT CASE WHEN ${journalStorage()} THEN length(envelope) ELSE -1 END AS bytes,* " +
            "FROM main.journal_envelope WHERE scope=?1) j ON j.operationId=wanted.operationId") { row ->
            row.bindText(1, loan.scope.storageKey())
            expected.keys.forEachIndexed { index, id -> row.bindText(index + 2, id) }
            repeat(group.size) {
                loan.requireBody()
                stockSqlRequireV2(row.step())
                val entry = expected.remove(row.getText(26)) ?: stockSqlUnavailableV2()
                val pair = readEntryRow(row, MAX_RETAINED_ENVELOPE_BYTES) ?: stockSqlUnavailableV2()
                try {
                    requireLiteralLegacyPair(entry.original, pair)
                    verifiedMeta += Triple(
                        entry.original.operationId,
                        pair.operation.copy(result = ByteArray(0)),
                        pair.journal.copy(envelope = ByteArray(0)),
                    )
                } finally {
                    pair.operation.result.fill(0)
                    pair.journal.envelope.fill(0)
                }
            }
            stockSqlRequireV2(expected.isEmpty() && !row.step())
        }
        // Check settled-state point proofs only AFTER closing the SQLite statement above
        // (matching `readEntry`), because `requireRetainedOriginal` opens its own state-node query.
        val settled = settledState()
        if (settled != null) {
            for ((operationId, opMeta, journalMeta) in verifiedMeta) {
                settled.requireRetainedOriginal(operationId, opMeta, journalMeta)
            }
        }
    }

    private fun requireLiteralPair(original: LiteralRoot, pair: RetainedEntry) {
        val (operation, journal, isRoot) = pair
        val result = checkNotNull(original.reusedPairResult)
        stockSqlRequireV2(isRoot && journal.hash == original.journalHash.value &&
            original.root.encodedEquals(journal.envelope) &&
            operation.result.contentEquals(result.bytes()))
        requirePair(original.root, operation, journal)
    }

    /** Independently check all previously used actual pairs before publication.
     * Group the fixed exact selectors under the same active writer and custody;
     * every row's shape, bytes, result, journal hash and EOF are still verified. */
    private suspend fun requireLiteralPairs(group: List<LiteralRoot>) {
        val expected = group.associateBy { it.root.identity.producer.operationId.value }.toMutableMap()
        stockSqlRequireV2(expected.size == group.size)
        val requested = group.indices.joinToString(",") { "(?${it + 2})" }
        loan.sql("WITH wanted(operationId) AS (VALUES $requested) SELECT " +
            pairColumns("wanted.operationId", STOCK_JOURNAL_ROOT_BYTES_V2) + ",wanted.operationId FROM wanted " +
            "LEFT JOIN (SELECT CASE WHEN ${operationStorage()} THEN length(result) ELSE -1 END AS bytes,* " +
            "FROM main.operation_result WHERE scope=?1) o ON o.operationId=wanted.operationId " +
            "LEFT JOIN (SELECT CASE WHEN ${journalStorage()} THEN length(envelope) ELSE -1 END AS bytes,* " +
            "FROM main.journal_envelope WHERE scope=?1) j ON j.operationId=wanted.operationId") { row ->
            row.bindText(1, loan.scope.storageKey())
            expected.keys.forEachIndexed { index, id -> row.bindText(index + 2, id) }
            // Cover each requested ID exactly once. Sorting complete payloads is unnecessary.
            repeat(group.size) {
                loan.requireBody()
                stockSqlRequireV2(row.step())
                val original = expected.remove(row.getText(26)) ?: stockSqlUnavailableV2()
                val pair = readEntryRow(row, STOCK_JOURNAL_ROOT_BYTES_V2) ?: stockSqlUnavailableV2()
                try { requireLiteralPair(original, pair) }
                finally { pair.operation.result.fill(0); pair.journal.envelope.fill(0) }
            }
            stockSqlRequireV2(expected.isEmpty() && !row.step())
        }
    }

    /** Close several already decoded roots on the same native writer loan. These
     * guarded statements release no frames or callbacks. Each actual payload is
     * processed, checked and cleared before the next row is delivered. */
    private suspend fun requireLiteralGroup(group: List<LiteralRoot>) {
        val ordered = group.sortedBy { it.root.identity.producer.operationId.value }
        val placeholders = List(ordered.size) { "?" }.joinToString(",")
        val selection = "scope=? AND operationId IN ($placeholders)"
        fun bind(statement: SQLiteStatement) {
            statement.bindText(1, loan.scope.storageKey())
            for ((index, original) in ordered.withIndex()) {
                stockSqlRequireV2(original.root.identity.scope == loan.scope)
                statement.bindText(index + 2, original.root.identity.producer.operationId.value)
            }
        }
        loan.sql("SELECT operationId,CASE WHEN ${journalStorage()} AND length(envelope)<=$STOCK_JOURNAL_ROOT_BYTES_V2 " +
            "THEN 1 ELSE 0 END,hash,envelope FROM main.journal_envelope WHERE $selection ORDER BY operationId") { row ->
            bind(row)
            for (original in ordered) {
                loan.requireBody()
                val root = original.root
                stockSqlRequireV2(row.step() && row.getText(0) == root.identity.producer.operationId.value &&
                    row.getLong(1) == 1L && PayloadDigest(row.getText(2)) == original.journalHash)
                val envelope = row.getBlob(3)
                try { stockSqlRequireV2(root.encodedEquals(envelope)) }
                finally { envelope.fill(0) }
            }
            stockSqlRequireV2(!row.step())
        }
        loan.sql("SELECT operationId,ordinal,byteCount,CASE WHEN ${fragmentStorage()} THEN 1 ELSE 0 END,payloadHash,payload " +
            "FROM main.journal_fragment_v2 WHERE $selection ORDER BY operationId,ordinal") { row ->
            bind(row)
            for (original in ordered) {
                val root = original.root
                readProfile?.stream(root.identity.producer.operationId, RetainedStreamReadKind.BATCH_CLOSE)
                val chain = StockFragmentChainV2()
                var ordinal = 0L
                while (ordinal < root.fragmentCount) {
                    loan.requireBody()
                    stockSqlRequireV2(row.step() && row.getText(0) == root.identity.producer.operationId.value &&
                        row.getLong(1) == ordinal && row.getLong(3) == 1L)
                    val hash = PayloadDigest(row.getText(4))
                    val expectedByteCount = row.getLong(2)
                    val stored = row.getBlob(5)
                    val bytes = try {
                        StorageBlobCompressionV1.decode(
                            stored,
                            STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                            expectedLength = expectedByteCount.toInt(),
                        )
                    } catch (failure: Throwable) {
                        stored.fill(0)
                        throw failure
                    }
                    if (bytes !== stored) stored.fill(0)
                    try {
                        stockSqlRequireV2(bytes.size.toLong() == expectedByteCount &&
                            (ordinal == root.fragmentCount - 1L || bytes.size == STOCK_JOURNAL_FRAGMENT_BYTES_V2))
                        readProfile?.fragment(bytes.size)
                        chain.append(ordinal, bytes, hash)
                    } finally { bytes.fill(0) }
                    ordinal = stockCheckedAddV2(ordinal, 1)
                }
                val actual = chain.finish()
                stockSqlRequireV2(actual.count == root.fragmentCount && actual.bytes == root.streamBytes &&
                    actual.commitment == root.commitment)
            }
            stockSqlRequireV2(!row.step())
        }
    }

    private val parsed = linkedMapOf<OperationId, ParsedOriginal>()
    private val readProfile = if (retainedOriginalReadProfileEnabled()) RetainedOriginalReadProfile() else null

    internal fun reportReadProfile() { readProfile?.report() }

    private var parsedBytes = 0
    private val parsedLegacy = linkedMapOf<OperationId, ParsedLegacy>()
    private var parsedLegacyBytes = 0
    private val parsedFrames = linkedMapOf<OperationId, ParsedFrames>()
    private var parsedFrameBytes = 0
    private var replayingFrames = false

    private val commandReader = object : RetainedStreamedCommandReader {
        override fun observeReadSite(site: RetainedOriginalReadSite) { readProfile?.site(site) }
        override fun observeQueuedStockProducer(owner: CommandKey, predecessor: CommandKey) {
            readProfile?.queuedStockProducer(owner, predecessor)
        }
        override suspend fun requireCurrent(evidence: RetainedStreamedCommand) = this@RetainedOriginalReader.requireCurrent(evidence)
        override suspend fun requireCurrentInLiteralBatch(evidence: RetainedStreamedCommand) =
            this@RetainedOriginalReader.requireCurrentInLiteralBatch(evidence)
        override suspend fun frames(evidence: RetainedStreamedCommand, consume: suspend (RetainedCommandFrameV2) -> Unit) =
            this@RetainedOriginalReader.replayFrames(evidence, consume)
        // This private reader only issues an original after its full canonical
        // decoder, exact result/operation equality, sections and EOF succeeded.
        // Recompute the fragment chain from ALL current bytes, in order.
        override suspend fun requireSameLiteralStream(evidence: RetainedStreamedCommand) =
            this@RetainedOriginalReader.poisonOnFailure {
                scanFragments(evidence.root, RetainedStreamReadKind.PRODUCER_CHECK, {}, {})
            }
        override suspend fun requireSameLiteralStreamInBatch(evidence: RetainedStreamedCommand) =
            this@RetainedOriginalReader.poisonOnFailure {
                loan.requireBody()
                if (!markLiteralReuse(evidence)) {
                    requireCurrentRoot(evidence.root, evidence.journalHash)
                    scanFragments(evidence.root, RetainedStreamReadKind.PRODUCER_CHECK, {}, {})
                }
            }
        override suspend fun read(owner: RetainedStreamedCommand, operationId: OperationId): RetainedOriginalV2? =
            this@RetainedOriginalReader.read(operationId)
        override suspend fun readObservingFrames(owner: RetainedStreamedCommand, operationId: OperationId,
            observe: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? =
            this@RetainedOriginalReader.poisonOnFailure { readChecked(operationId, observe) }
        override suspend fun readSelectingVerifiedFrames(owner: RetainedStreamedCommand, operationId: OperationId,
            select: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? =
            this@RetainedOriginalReader.readSelectingVerifiedFrames(operationId, select)
        override suspend fun completedNativeBusinessPublicationsBefore(evidence: RetainedStreamedCommand): List<CompanyBusinessPublicationOutput> {
            this@RetainedOriginalReader.requireCurrent(evidence)
            // This loan has retained SQL only, not the original native selected observation.
            // Keep the failure sticky if a producer catches it and attempts another write.
            loan.poison()
            stockSqlUnavailableV2()
        }
    }
    /** Complete key union from BOTH retained tables plus fragments, after an unfiltered typed
     * metadata pass over ALL three. Journal-only/result-only/fragment-only rows cannot disappear. */
    internal suspend fun estate(consume: suspend (StockEstateRecordV2) -> Unit) {
        loan.requireBody()
        for (table in listOf("operation_result", "journal_envelope", "journal_fragment_v2")) {
            var after: Long? = null
            while (true) {
                val shape = when (table) {
                    "operation_result" -> operationStorage() + " AND length(result)<=$MAX_STORED_BYTES"
                    "journal_envelope" -> journalStorage() + " AND length(envelope)<=$MAX_RETAINED_ENVELOPE_BYTES"
                    else -> fragmentStorage()
                }
                val columns = when (table) {
                    "operation_result" -> "actorId,command,commandVersion,digest,outcome,resultHash,sequence,epoch,committedAt,authenticationId,policyRevision"
                    "journal_envelope" -> "assignmentId,sequence,epoch,previousHash,hash"
                    else -> "ordinal,byteCount,payloadHash"
                }
                val ids = loan.sql("SELECT rowid,CASE WHEN $shape THEN 1 ELSE 0 END,scope,operationId,$columns FROM main.$table" +
                    (if (after == null) "" else " WHERE rowid>?") + " ORDER BY rowid LIMIT $STOCK_SQL_PAGE_V2") { s ->
                    after?.let { s.bindLong(1, it) }
                    val page = mutableListOf<Long>()
                    while (s.step()) {
                        stockSqlRequireV2(page.size < STOCK_SQL_PAGE_V2 && s.getLong(1) == 1L)
                        stockScopeStorageKeyV2(s.getText(2)); OperationId(s.getText(3))
                        when (table) {
                            "operation_result" -> {
                                DomainId(s.getText(4)); CommandKey(s.getText(5), s.getLong(6).toInt()); PayloadDigest(s.getText(7))
                                requireProtocolName(s.getText(8)); PayloadDigest(s.getText(9)); JournalSequence(s.getLong(10)); Revision(s.getLong(11))
                                val instant = UtcInstant(kotlin.time.Instant.parse(s.getText(12)))
                                requireEvidenceV1Time(instant); stockSqlRequireV2(instant.toString() == s.getText(12))
                                DomainId(s.getText(13)); Revision(s.getLong(14))
                            }
                            "journal_envelope" -> {
                                DomainId(s.getText(4)); JournalSequence(s.getLong(5)); Revision(s.getLong(6))
                                PayloadDigest(s.getText(7)); PayloadDigest(s.getText(8))
                            }
                            else -> PayloadDigest(s.getText(6))
                        }
                        page += s.getLong(0)
                    }
                    page
                }
                for (id in ids) { stockSqlRequireV2(after == null || id > checkNotNull(after)); after = id }
                if (ids.size < STOCK_SQL_PAGE_V2) break
            }
        }
        var after: OperationId? = null
        while (true) {
            val ids = loan.sql("SELECT operationId FROM (SELECT operationId FROM main.operation_result WHERE scope=? UNION " +
                "SELECT operationId FROM main.journal_envelope WHERE scope=? UNION SELECT operationId FROM main.journal_fragment_v2 WHERE scope=?)" +
                (if (after == null) "" else " WHERE operationId>?") + " ORDER BY operationId LIMIT $STOCK_SQL_PAGE_V2") { s ->
                repeat(3) { s.bindText(it + 1, loan.scope.storageKey()) }; after?.let { s.bindText(4, it.value) }
                val page = mutableListOf<OperationId>()
                while (s.step()) { stockSqlRequireV2(page.size < STOCK_SQL_PAGE_V2); page += OperationId(s.getText(0)) }
                page
            }
            for (id in ids) {
                stockSqlRequireV2(after == null || checkNotNull(after).value < id.value); after = id
                consume(stockEstateOriginalV2(read(id) ?: stockSqlUnavailableV2()))
            }
            if (ids.size < STOCK_SQL_PAGE_V2) break
        }
        loan.requireBody()
    }

    private fun fragmentStorage(): String = listOf(stockTextStorageV2("scope", 110, 110), stockTextStorageV2("operationId", 36, 36),
        "typeof(ordinal)='integer' AND ordinal>=0", "typeof(byteCount)='integer' AND byteCount BETWEEN 1 AND $STOCK_JOURNAL_FRAGMENT_BYTES_V2",
        "typeof(payload)='blob' AND length(payload) BETWEEN 1 AND byteCount", stockTextStorageV2("payloadHash", 64, 64)).joinToString(" AND ") { "($it)" }

    public suspend fun read(operationId: OperationId): RetainedOriginalV2? = poisonOnFailure {
        readChecked(operationId)
    }

    /** Opt-in attribution from an already borrowed reader. Records no data or proof. */
    public fun observeReadSite(site: RetainedOriginalReadSite, count: Int = 1) {
        readProfile?.site(site, count)
    }

    /** Profile the actual reads inside an existing historical payment proof. */
    public suspend fun <T> observeHistoricalPaymentProof(block: suspend () -> T): T {
        val trace = loan.physicalTrace ?: return block()
        return trace.observeHistoricalPaymentProof(block)
    }

    /** Select literal frames only after this actual loan completes its authenticated read.
     * For a stream outside the memory envelope there is no callback; the original remains
     * available for a full traversal. This never qualifies the typed business producer. */
    public suspend fun readSelectingVerifiedFrames(operationId: OperationId,
        select: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? = poisonOnFailure {
        readChecked(operationId, select = select)
    }

    private suspend fun readChecked(operationId: OperationId,
        observe: ((RetainedCommandFrameV2) -> Unit)? = null,
        select: ((RetainedCommandFrameV2) -> Unit)? = null): RetainedOriginalV2? {
        val trace = loan.physicalTrace
        trace?.requireRecording()
        val actual = readCheckedOrdinary(operationId, observe, select)
        if (trace != null) {
            if (actual == null) trace.add(PhysicalReadDependency.Retained(operationId))
            else trace.addPresentRetained(operationId)
        }
        return actual
    }

    private suspend fun readCheckedOrdinary(operationId: OperationId,
        observe: ((RetainedCommandFrameV2) -> Unit)?,
        select: ((RetainedCommandFrameV2) -> Unit)?): RetainedOriginalV2? {
        loan.requireBody()
        readProfile?.pair(operationId)
        val memo = if (observe == null) parsed[operationId] else null
        val selected = if (select != null) parsedFrames[operationId] else null
        val reusable = memo?.takeIf { select == null || selected != null }
        if (reusable != null && markLiteralPairReuse(reusable.original)) {
            readProfile?.parsedHit()
            return reuseParsed(operationId, reusable, selected, select)
        }
        if (observe == null) {
            val legacyReused = literalLegacyBatch?.get(operationId)
            if (legacyReused != null) {
                readProfile?.parsedHit()
                legacyReused.reused = true
                return RetainedOriginalV2.Legacy(legacyReused.original)
            }
        }
        val established = literalBatch?.get(operationId)
        val entry = readEntry(operationId)
        if (entry == null) {
            stockSqlRequireV2(established == null && literalLegacyBatch?.containsKey(operationId) != true)
            return null
        }
        val (operation, journal, isRoot) = entry
        if (!isRoot) {
            stockSqlRequireV2(established == null)
            val decoded = readLegacyPair(operationId, operation, journal)
            if (observe == null && decoded.nativeOriginalProvenance == null) rememberLiteralLegacy(decoded, journal.envelope.size)
            return RetainedOriginalV2.Legacy(decoded)
        }
        stockSqlRequireV2(literalLegacyBatch?.containsKey(operationId) != true)
        if (reusable != null &&
            reusable.original.root.encodedEquals(journal.envelope)) {
            readProfile?.parsedHit()
            val previous = reusable.original
            requirePair(previous.root, operation, journal)
            stockSqlRequireV2(previous.journalHash.value == journal.hash &&
                previous.result.bytes().contentEquals(operation.result))
            val batch = literalBatch
            val prior = batch?.get(operationId)
            if (prior != null) {
                stockSqlRequireV2(prior.journalHash == previous.journalHash &&
                    (prior.root === previous.root || prior.root.encodedEquals(journal.envelope)))
                prior.reused = true
            } else {
                scanFragments(previous.root, RetainedStreamReadKind.PAIR_CHECK, {}, {})
                rememberLiteralRoot(previous, journal.envelope.size)
            }
            return reuseParsed(operationId, reusable, selected, select)
        }
        val root = if (established == null) {
            RetainedCommandFramesV2.decodeRoot(journal.envelope)
        } else {
            // The small parse memo can evict this original while the active
            // literal batch still owns its root. Match the actual stored bytes
            // and reuse that root so later proof checks join the same close.
            stockSqlRequireV2(established.journalHash.value == journal.hash &&
                established.root.encodedEquals(journal.envelope))
            established.root
        }
        requirePair(root, operation, journal)
        if (observe == null && !replayingFrames) {
            val memo = loan.owner.retainedOriginalFrames?.matching(operationId, journal)
            if (memo != null) {
                readProfile?.ownerHit()
                stockSqlRequireV2(memo.result.bytes().contentEquals(operation.result))
                if (established != null) {
                    // Rejoin all actual fragments on exit.
                    established.reused = true
                } else {
                    // A prior loan's canonical frames alone prove nothing about
                    // current storage. Read and check every current fragment.
                    var fragment = 0
                    scanFragments(root, RetainedStreamReadKind.OWNER_REOPEN, {}, finish = {
                        stockSqlRequireV2(fragment == memo.frames.fragmentHashes.size)
                    }, inspectFragment = { hash ->
                        stockSqlRequireV2(fragment < memo.frames.fragmentHashes.size &&
                            memo.frames.fragmentHashes[fragment++] == hash)
                    })
                }
                val original = RetainedStreamedCommand(commandReader, root, PayloadDigest(journal.hash),
                    memo.normalized, memo.result)
                rememberParsed(operationId, original, journal.envelope.size)
                if (operationId in parsed) rememberFrames(operationId, memo.frames)
                if (select != null) selectFrames(memo.frames.values, select)
                rememberLiteralRoot(original, journal.envelope.size)
                return RetainedOriginalV2.Streamed(original)
            }
        }
        var normalized: StoredBytes? = null
        var result: StoredBytes? = null
        val frameBudget = if (observe == null && loan.owner.retainedOriginalFrames != null) OWNER_SINGLE_FRAME_MEMO_BYTES else PARSED_FRAMES_BYTES
        val frameBytes = if (replayingFrames) null else frameMemoBytes(root, frameBudget)
        val frames = frameBytes?.let { mutableListOf<RetainedCommandFrameV2>() }
        val expectedFrames = if (frames == null) 0 else root.counts.sum().toInt()
        val ends = frames?.let { LongArray(expectedFrames) }
        val fragmentHashes = frames?.let { mutableListOf<PayloadDigest>() }
        var frameEnd = 0L
        scanDecoded(root, RetainedStreamReadKind.ORIGINAL_DECODE,
            fragmentHashes?.let { hashes -> { hash -> hashes.add(hash); Unit } }) { frame, encodedBytes ->
            if (frames != null) {
                stockSqlRequireV2(frames.size < expectedFrames)
                frameEnd = stockCheckedAddV2(frameEnd, 4L + encodedBytes)
                checkNotNull(ends)[frames.size] = frameEnd
                frames.add(frame)
            }
            when (frame) {
                is RetainedCommandFrameV2.Normalized -> normalized = frame.body
                is RetainedCommandFrameV2.Result -> result = frame.body
                else -> Unit
            }
            observe?.invoke(frame)
        }
        stockSqlRequireV2(checkNotNull(result).copyBytes().contentEquals(operation.result) &&
            semanticDigest(loan.scope, root.identity.producer.originalActorId, root.identity.producer.command,
                checkNotNull(normalized)) == root.identity.producer.semanticDigest)
        val original = RetainedStreamedCommand(commandReader, root, PayloadDigest(journal.hash),
            checkNotNull(normalized), checkNotNull(result))
        rememberParsed(operationId, original, journal.envelope.size)
        if (frames != null) {
            checkNotNull(frameBytes)
            val hashes = checkNotNull(fragmentHashes)
            stockSqlRequireV2(frameEnd == root.streamBytes && frames.size == expectedFrames &&
                hashes.size.toLong() == root.fragmentCount)
            val parsedFrames = ParsedFrames(frames, checkNotNull(ends), hashes, frameBytes)
            if (operationId in parsed) rememberFrames(operationId, parsedFrames)
            if (select != null) selectFrames(frames, select)
            if (observe == null) loan.owner.retainedOriginalFrames?.remember(operationId,
                OwnerFrameMemo.Entry(StoredBytes(journal.envelope), journal.hash, original.normalized, original.result, parsedFrames))
        }
        if (observe == null) rememberLiteralRoot(original, journal.envelope.size)
        return RetainedOriginalV2.Streamed(original)
    }

    /** Only this exact SQL writer batch may postpone another read of an
     * already checked pair. Its final check reads both actual rows and closes
     * every fragment before a result or a recordable refusal can leave. */
    private fun markLiteralPairReuse(original: RetainedStreamedCommand): Boolean {
        val current = literalBatch?.get(original.identity.producer.operationId) ?: return false
        if (current.root !== original.root) return false
        stockSqlRequireV2(current.journalHash == original.journalHash)
        if (current.reusedPairResult == null) {
            val charge = original.result.size
            if (charge > LITERAL_BATCH_BYTES - literalBatchBytes) return false
            current.reusedPairResult = original.result
            literalBatchBytes += charge
        }
        current.reused = true
        return true
    }

    private suspend fun reuseParsed(operationId: OperationId, memo: ParsedOriginal, selected: ParsedFrames?,
        select: ((RetainedCommandFrameV2) -> Unit)?): RetainedOriginalV2.Streamed {
        parsed.remove(operationId)
        parsed[operationId] = memo
        if (select != null && selected != null) {
            parsedFrames.remove(operationId)
            parsedFrames[operationId] = selected
            selectFrames(selected.values, select)
        }
        return RetainedOriginalV2.Streamed(memo.original)
    }

    /** Current paired SQL rows are already checked and closed. Reuse only the
     * ordinary immutable parse, after matching the actual envelope hash, result
     * bytes and every operation/journal column back to the decoded original.
     * A changed pair takes the original full decoder and original refusal path. */
    private fun readLegacyPair(id: OperationId, operation: OperationRow, journal: JournalRow): RetainedCommandEvidence {
        val previous = parsedLegacy[id]
        if (previous != null && matchesLegacyPair(previous.original, operation, journal)) {
            parsedLegacy.remove(id)
            parsedLegacy[id] = previous
            return previous.original
        }
        val ownerCached = loan.owner.retainedOriginalFrames?.matchingLegacy(loan.scope, id)
        if (ownerCached != null && matchesLegacyPair(ownerCached, operation, journal)) {
            rememberLegacy(id, ownerCached, journal.envelope.size)
            return ownerCached
        }
        val decoded = decodeRetainedCommand(loan.scope, id, operation, journal) ?: stockSqlUnavailableV2()
        if (decoded.nativeOriginalProvenance == null) {
            rememberLegacy(id, decoded, journal.envelope.size)
            val effects = decoded.aggregateWrites.size + decoded.claimChanges.size + decoded.jobs.size
            val ownerBytes = PARSED_ORIGINAL_ENTRY_BYTES + 2L * journal.envelope.size + effects * 320L
            loan.owner.retainedOriginalFrames?.rememberLegacy(loan.scope, id, decoded, ownerBytes)
        }
        return decoded
    }

    private fun matchesLegacyPair(original: RetainedCommandEvidence, operation: OperationRow, journal: JournalRow): Boolean {
        val scope = original.scope.storageKey()
        return original.scope == loan.scope && operation.scope == scope && journal.scope == scope &&
            operation.operationId == original.operationId.value && journal.operationId == original.operationId.value &&
            operation.actorId == original.originalActorId.value && operation.command == original.command.name &&
            operation.commandVersion == original.command.version && operation.digest == original.semanticDigest.value &&
            operation.outcome == original.code && operation.sequence == original.sequence.value &&
            journal.sequence == original.sequence.value && operation.epoch == original.authorityEpoch.value &&
            journal.epoch == original.authorityEpoch.value && operation.committedAt == original.recordedAt.toString() &&
            operation.authenticationId == original.storedAuthenticationId.value && operation.policyRevision == original.storedPolicyRevision.value &&
            operation.resultHash == original.resultHash.value && operation.result.contentEquals(original.result.bytes()) &&
            journal.assignmentId == original.assignmentId.value && journal.previousHash == original.previousJournalHash.value &&
            journal.hash == original.journalHash.value && sha256(journal.envelope) == original.journalHash
    }

    private fun rememberLegacy(id: OperationId, original: RetainedCommandEvidence, envelopeBytes: Int) {
        discardLegacy(id)
        val effects = original.aggregateWrites.size + original.claimChanges.size + original.jobs.size
        val bytes = PARSED_ORIGINAL_ENTRY_BYTES + 2L * envelopeBytes + effects * 320L
        if (bytes > PARSED_ORIGINAL_BYTES - parsedBytes) return
        while (bytes > PARSED_ORIGINAL_BYTES - parsedBytes - parsedLegacyBytes) discardLegacy(parsedLegacy.keys.first())
        parsedLegacy[id] = ParsedLegacy(original, bytes.toInt())
        parsedLegacyBytes += bytes.toInt()
    }

    private fun discardLegacy(id: OperationId) {
        parsedLegacy.remove(id)?.let { parsedLegacyBytes -= it.bytes }
    }

    // The first successful read already closed this exact literal stream.
    // Mark it eligible for the existing final batch check on a later reuse.
    private fun rememberLiteralRoot(original: RetainedStreamedCommand, envelopeBytes: Int) {
        val roots = literalBatch ?: return
        val id = original.identity.producer.operationId
        if (id in roots) return
        stockSqlRequireV2(envelopeBytes in 1..STOCK_JOURNAL_ROOT_BYTES_V2)
        // Charge the verified canonical root and heap overhead. Keep the
        // previous maximum envelope at 128 largest permitted roots. A root
        // beyond this byte bound still takes the complete immediate read.
        val charge = 2 * envelopeBytes + PARSED_ORIGINAL_ENTRY_BYTES
        if (charge > LITERAL_BATCH_BYTES - literalBatchBytes) return
        roots[id] = LiteralRoot(original.root, original.journalHash)
        literalBatchBytes += charge
    }

    private fun rememberLiteralLegacy(original: RetainedCommandEvidence, envelopeBytes: Int) {
        val entries = literalLegacyBatch ?: return
        val id = original.operationId
        if (id in entries) return
        val effects = original.aggregateWrites.size + original.claimChanges.size + original.jobs.size
        val charge = PARSED_ORIGINAL_ENTRY_BYTES + 2L * envelopeBytes + effects * 320L
        if (charge <= 0L || charge > LITERAL_LEGACY_BATCH_BYTES - literalLegacyBatchBytes) return
        entries[id] = LiteralLegacy(original)
        literalLegacyBatchBytes += charge.toInt()
    }

    private suspend fun selectFrames(frames: List<RetainedCommandFrameV2>,
        select: (RetainedCommandFrameV2) -> Unit) {
        for (frame in frames) select(frame)
        loan.requireBody()
    }

    /** The root has nonnegative bounded counts here; only a normally closed
     * canonical scan can publish any frames. Over budget, keep just the header. */
    private fun frameMemoBytes(root: JournalRootV2, maxBytes: Int = PARSED_FRAMES_BYTES): Int? {
        if (root.streamBytes > maxBytes || root.fragmentCount > maxBytes / 96 ||
            root.counts.any { it > maxBytes / PARSED_FRAME_ENTRY_BYTES }) return null
        val bytes = root.streamBytes * 2 + root.counts.sum() * PARSED_FRAME_ENTRY_BYTES + root.fragmentCount * 96
        return bytes.toInt().takeIf { it <= maxBytes }
    }

    private fun rememberFrames(id: OperationId, frames: ParsedFrames) {
        if (frames.bytes <= 0 || frames.bytes > PARSED_FRAMES_BYTES) return
        while (frames.bytes > PARSED_FRAMES_BYTES - parsedFrameBytes) {
            discardFrames(parsedFrames.keys.first())
        }
        parsedFrames[id] = frames
        parsedFrameBytes += frames.bytes
    }

    private fun discardFrames(id: OperationId) {
        parsedFrames.remove(id)?.let { parsedFrameBytes -= it.bytes }
    }

    private fun rememberParsed(id: OperationId, original: RetainedStreamedCommand, rootBytes: Int) {
        // Charge the actual retained bodies independently and reserve space
        // for the root identity and linked-map machinery. The byte budget
        // already bounds the entry count, including for very small bodies.
        val bytes = PARSED_ORIGINAL_ENTRY_BYTES + rootBytes + original.normalized.size + original.result.size
        discardFrames(id)
        parsed.remove(id)?.let { parsedBytes -= it.bytes }
        if (bytes > PARSED_ORIGINAL_BYTES) return
        while (parsedLegacy.isNotEmpty() && bytes > PARSED_ORIGINAL_BYTES - parsedBytes - parsedLegacyBytes) {
            discardLegacy(parsedLegacy.keys.first())
        }
        while (bytes > PARSED_ORIGINAL_BYTES - parsedBytes) {
            val oldest = parsed.entries.first()
            parsedBytes -= oldest.value.bytes
            parsed.remove(oldest.key)
            discardFrames(oldest.key)
        }
        parsed[id] = ParsedOriginal(original, bytes)
        parsedBytes += bytes
    }

    private companion object {
        const val PARSED_ORIGINAL_ENTRY_BYTES = 512
        const val PARSED_FRAME_ENTRY_BYTES = 512
        const val PARSED_ORIGINAL_BYTES = 4 * 1_024 * 1_024
        const val PARSED_FRAMES_BYTES = 8 * 1_024 * 1_024
        const val OWNER_SINGLE_FRAME_MEMO_BYTES = 4 * 1_024 * 1_024
        const val LITERAL_BATCH_BYTES = 512 * (2 * STOCK_JOURNAL_ROOT_BYTES_V2 + PARSED_ORIGINAL_ENTRY_BYTES)
        const val LITERAL_LEGACY_BATCH_BYTES = 16 * 1_024 * 1_024
        const val LITERAL_REVALIDATION_GROUP = 64
    }

    internal suspend fun requireCurrent(evidence: RetainedStreamedCommand): Unit = poisonOnFailure {
        requireCurrentRoot(evidence.root, evidence.journalHash)
    }

    private suspend fun requireCurrentInLiteralBatch(evidence: RetainedStreamedCommand) = poisonOnFailure {
        loan.requireBody()
        if (!markLiteralReuse(evidence)) requireCurrentRoot(evidence.root, evidence.journalHash)
    }

    private fun markLiteralReuse(evidence: RetainedStreamedCommand): Boolean {
        val current = literalBatch?.get(evidence.identity.producer.operationId) ?: return false
        if (current.root !== evidence.root) return false
        stockSqlRequireV2(current.journalHash == evidence.journalHash)
        current.reused = true
        return true
    }

    private suspend fun requireCurrentRoot(root: JournalRootV2, journalHash: PayloadDigest) {
        loan.requireBody()
        stockSqlRequireV2(root.identity.scope == loan.scope)
        val id = root.identity.producer.operationId
        loan.sql("SELECT CASE WHEN ${journalStorage()} AND length(envelope)<=$STOCK_JOURNAL_ROOT_BYTES_V2 " +
            "THEN 1 ELSE 0 END,hash,envelope FROM main.journal_envelope WHERE scope=? AND operationId=?") { row ->
            bindOperation(row, id)
            stockSqlRequireV2(row.step() && row.getLong(0) == 1L)
            stockSqlRequireV2(PayloadDigest(row.getText(1)) == journalHash &&
                root.encodedEquals(row.getBlob(2)) && !row.step())
        }
    }

    /** A caller catching malformed history must not continue a different write on this loan.
     * This covers decoding/cross-row checks after SQL, not just statement/fragment failures. */
    private suspend fun <T> poisonOnFailure(block: suspend () -> T): T = try {
        block()
    } catch (failure: Throwable) {
        loan.poison()
        throw failure
    }

    /** An established literal batch may replay its own canonical parse. All
     * actual roots and fragments still close before the batch can return.
     * Unbatched callbacks receive frames only after their fragments are read. */
    private suspend fun replayFrames(evidence: RetainedStreamedCommand,
        consume: suspend (RetainedCommandFrameV2) -> Unit) {
        val id = evidence.identity.producer.operationId
        val remembered = parsedFrames[id]?.takeIf { parsed[id]?.original === evidence }
        val reuse = remembered != null && literalBatch != null && poisonOnFailure {
            loan.requireBody()
            markLiteralReuse(evidence)
        }
        if (remembered == null || (replayingFrames && !reuse)) {
            scan(evidence.root, consume)
            return
        }
        // Prevent nested callbacks from growing the memo while a replay
        // holds its frames. An already established nested replay is safe.
        val nested = replayingFrames
        replayingFrames = true
        try {
            poisonOnFailure {
                if (reuse) {
                    for (frame in remembered.values) {
                        loan.requireBody()
                        consume(frame)
                    }
                    loan.requireBody()
                    return@poisonOnFailure
                }
                var fragment = 0
                var frame = 0
                var readBytes = 0L
                scanFragments(evidence.root, RetainedStreamReadKind.FRAME_READ, consume = { payload ->
                    readBytes = stockCheckedAddV2(readBytes, payload.size.toLong())
                    while (frame < remembered.values.size && remembered.ends[frame] <= readBytes) {
                        loan.requireBody()
                        consume(remembered.values[frame++])
                    }
                }, finish = {
                    stockSqlRequireV2(frame == remembered.values.size && fragment == remembered.fragmentHashes.size &&
                        readBytes == evidence.root.streamBytes)
                }, inspectFragment = { hash ->
                    stockSqlRequireV2(fragment < remembered.fragmentHashes.size && remembered.fragmentHashes[fragment++] == hash)
                })
            }
        } finally { replayingFrames = nested }
    }

    internal suspend fun scan(root: JournalRootV2, consume: suspend (RetainedCommandFrameV2) -> Unit) =
        scanDecoded(root, RetainedStreamReadKind.FRAME_READ, null) { frame, _ -> consume(frame) }

    private suspend fun scanDecoded(root: JournalRootV2, kind: RetainedStreamReadKind, inspectFragment: ((PayloadDigest) -> Unit)?,
        consume: suspend (RetainedCommandFrameV2, Int) -> Unit) = poisonOnFailure {
        readProfile?.decode()
        val order = StockFrameOrderV2()
        val parser = StockFrameStreamDecoderV2 { bytes ->
            val frame = RetainedCommandFramesV2.decode(bytes)
            stockSqlRequireV2(RetainedCommandFramesV2.encode(frame).contentEquals(bytes))
            order.append(frame, bytes.size)
            if (frame is RetainedCommandFrameV2.Result) stockSqlRequireV2(sha256(frame.body.copyBytes()) == root.identity.resultHash)
            consume(frame, bytes.size)
        }
        try {
            scanFragments(root, kind, parser::append, finish = {
                parser.finish()
                order.finish(root.counts, root.sectionBytes)
            }, inspectFragment = inspectFragment)
        } finally { parser.clear() }
    }

    private suspend fun scanFragments(root: JournalRootV2, kind: RetainedStreamReadKind, consume: suspend (ByteArray) -> Unit,
        finish: () -> Unit, inspectFragment: ((PayloadDigest) -> Unit)? = null) {
        loan.requireBody()
        readProfile?.stream(root.identity.producer.operationId, kind)
        val chain = StockFragmentChainV2()
        var expected = 0L
        var after: Long? = null
        var previousBytes: Int? = null
        while (true) {
            val page = fragmentPage(root.identity.producer.operationId, after)
            try {
                for ((ordinal, payload, hash) in page) {
                    loan.requireBody()
                    stockSqlRequireV2(ordinal == expected && expected < root.fragmentCount &&
                        (previousBytes == null || previousBytes == STOCK_JOURNAL_FRAGMENT_BYTES_V2))
                    readProfile?.fragment(payload.size)
                    chain.append(expected, payload, hash)
                    inspectFragment?.invoke(hash)
                    consume(payload)
                    expected = stockCheckedAddV2(expected, 1)
                    after = ordinal
                    previousBytes = payload.size
                }
            } finally {
                for (fragment in page) fragment.payload.fill(0)
            }
            if (page.size < FRAGMENTS_PER_READ) break
        }
        finish()
        val actual = chain.finish()
        stockSqlRequireV2(expected == root.fragmentCount && actual.count == root.fragmentCount &&
            actual.bytes == root.streamBytes && actual.commitment == root.commitment)
        loan.requireBody()
    }

    private data class Fragment(val ordinal: Long, val payload: ByteArray, val hash: PayloadDigest)

    /** A bounded read of the actual rows. Close the statement before invoking any frame
     * consumer because a consumer may re-enter this same protected loan. */
    private suspend fun fragmentPage(operationId: OperationId, after: Long?): List<Fragment> {
        val rows = ArrayList<Fragment>(FRAGMENTS_PER_READ)
        try {
            loan.sql("SELECT ordinal,byteCount,CASE WHEN ${fragmentStorage()} THEN 1 ELSE 0 END,payloadHash,payload " +
                "FROM main.journal_fragment_v2 WHERE scope=? AND operationId=?" + (if (after != null) " AND ordinal>?" else "") +
                " ORDER BY ordinal LIMIT $FRAGMENTS_PER_READ") { statement ->
                bindOperation(statement, operationId)
                after?.let { statement.bindLong(3, it) }
                while (statement.step()) {
                    stockSqlRequireV2(rows.size < FRAGMENTS_PER_READ && statement.getLong(2) == 1L)
                    val ordinal = statement.getLong(0)
                    val bytes = statement.getLong(1)
                    val hash = PayloadDigest(statement.getText(3))
                    val stored = statement.getBlob(4)
                    val payload = try {
                        StorageBlobCompressionV1.decode(
                            stored,
                            STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                            expectedLength = bytes.toInt(),
                        )
                    } catch (failure: Throwable) {
                        stored.fill(0)
                        throw failure
                    }
                    if (payload !== stored) stored.fill(0)
                    rows += Fragment(ordinal, payload, hash)
                    stockSqlRequireV2(payload.size.toLong() == bytes)
                }
            }
            return rows
        } catch (failure: Throwable) {
            for (fragment in rows) fragment.payload.fill(0)
            throw failure
        }
    }

    private data class RetainedEntry(val operation: OperationRow, val journal: JournalRow, val isRoot: Boolean)

    /** One guarded native selection of the exact operation/journal pair. Both
     * storage checks, sizes and the bounded root discriminator are inspected
     * before obtaining either full BLOB. Absence and fragment-only or one-sided
     * originals remain distinct and the statement still has to close at EOF. */
    private suspend fun readEntry(id: OperationId): RetainedEntry? = loan.sql(
        "SELECT " + pairColumns("?2") + " FROM (SELECT 1) LEFT JOIN (SELECT CASE WHEN ${operationStorage()} THEN length(result) ELSE -1 END AS bytes,* " +
            "FROM main.operation_result WHERE scope=?1 AND operationId=?2) o ON 1=1 " +
            "LEFT JOIN (SELECT CASE WHEN ${journalStorage()} THEN length(envelope) ELSE -1 END AS bytes,* " +
            "FROM main.journal_envelope WHERE scope=?1 AND operationId=?2) j ON 1=1",
    ) { row ->
        bindOperation(row, id)
        stockSqlRequireV2(row.step())
        val entry = readEntryRow(row)
        stockSqlRequireV2(!row.step())
        entry
    }.also { entry -> settledState()?.requireRetainedOriginal(id, entry?.operation, entry?.journal) }

    private fun pairColumns(operationSelector: String, maximumEnvelopeBytes: Int = MAX_RETAINED_ENVELOPE_BYTES): String =
        "o.bytes,j.bytes,EXISTS(SELECT 1 FROM main.journal_fragment_v2 WHERE scope=?1 AND operationId=$operationSelector)," +
            "CASE WHEN j.bytes BETWEEN 0 AND $maximumEnvelopeBytes THEN substr(j.envelope,1,32) END," +
            "o.scope,o.operationId,o.actorId,o.command,o.commandVersion,o.digest,o.outcome," +
            "CASE WHEN o.bytes BETWEEN 0 AND $MAX_STORED_BYTES THEN o.result END,o.resultHash," +
            "o.sequence,o.epoch,o.committedAt,o.authenticationId,o.policyRevision," +
            "j.scope,j.sequence,j.operationId,j.assignmentId,j.epoch,j.previousHash,j.hash," +
            "CASE WHEN j.bytes BETWEEN 0 AND $maximumEnvelopeBytes THEN j.envelope END"

    private fun readEntryRow(row: SQLiteStatement, maximumEnvelopeBytes: Int = MAX_RETAINED_ENVELOPE_BYTES): RetainedEntry? {
        val operationBytes = if (row.isNull(0)) null else row.getLong(0)
        val journalBytes = if (row.isNull(1)) null else row.getLong(1)
        val hasFragments = row.getLong(2) == 1L
        if (operationBytes == null && journalBytes == null) {
            stockSqlRequireV2(!hasFragments)
            return null
        }
        stockSqlRequireV2(operationBytes != null && operationBytes in 0L..MAX_STORED_BYTES.toLong() &&
            journalBytes != null && journalBytes in 0L..maximumEnvelopeBytes.toLong())
        // SQLite substr on an empty BLOB can be NULL. It has no v2 discriminator.
        val length = checkNotNull(journalBytes)
        val isRoot = if (length == 0L) false else {
            val prefix = row.getBlob(3)
            try {
                stockSqlRequireV2(prefix.size.toLong() == minOf(length, 32L))
                RetainedCommandFramesV2.isRoot(prefix)
            } finally { prefix.fill(0) }
        }
        stockSqlRequireV2(isRoot == hasFragments && (!isRoot || length <= STOCK_JOURNAL_ROOT_BYTES_V2))
        val operation = OperationRow(row.getText(4), row.getText(5), row.getText(6), row.getText(7), row.getLong(8).toInt(),
            row.getText(9), row.getText(10), row.getBlob(11), row.getText(12), row.getLong(13), row.getLong(14), row.getText(15),
            row.getText(16), row.getLong(17))
        val journal = JournalRow(row.getText(18), row.getLong(19), row.getText(20), row.getText(21), row.getLong(22),
            row.getText(23), row.getText(24), row.getBlob(25))
        stockSqlRequireV2(operation.result.size.toLong() == operationBytes && journal.envelope.size.toLong() == length)
        return RetainedEntry(operation, journal, isRoot)
    }

    private fun requirePair(root: JournalRootV2, operation: OperationRow, journal: JournalRow) {
        val i = root.identity; val p = i.producer
        stockSqlRequireV2(i.scope == loan.scope && operation.scope == loan.scope.storageKey() && journal.scope == operation.scope &&
            operation.operationId == p.operationId.value && journal.operationId == operation.operationId && operation.actorId == p.originalActorId.value &&
            operation.command == p.command.name && operation.commandVersion == p.command.version && operation.digest == p.semanticDigest.value &&
            operation.outcome == "committed" && operation.resultHash == i.resultHash.value && sha256(operation.result) == i.resultHash &&
            operation.sequence == i.sequence.value && journal.sequence == operation.sequence && operation.epoch == i.authorityEpoch.value && journal.epoch == operation.epoch &&
            operation.committedAt == i.recordedAt.toString() && operation.authenticationId == i.authenticationId.value && operation.policyRevision == i.policyRevision.value &&
            journal.assignmentId == i.assignmentId.value && journal.previousHash == i.previousJournalHash.value && sha256(journal.envelope).value == journal.hash)
    }

    private fun operationStorage(): String = listOf(stockTextStorageV2("scope", 110, 110), stockTextStorageV2("operationId", 36, 36),
        stockTextStorageV2("actorId", 36, 36), stockTextStorageV2("command", 1, 96), "typeof(commandVersion)='integer' AND commandVersion BETWEEN 1 AND 1000",
        stockTextStorageV2("digest", 64, 64), stockTextStorageV2("outcome", 1, 96), "typeof(result)='blob'", stockTextStorageV2("resultHash", 64, 64),
        "typeof(sequence)='integer' AND sequence>=1", "typeof(epoch)='integer' AND epoch>=0", stockTextStorageV2("committedAt", 20, 30),
        stockTextStorageV2("authenticationId", 36, 36), "typeof(policyRevision)='integer' AND policyRevision>=0").joinToString(" AND ") { "($it)" }
    private fun journalStorage(): String = listOf(stockTextStorageV2("scope", 110, 110), stockTextStorageV2("operationId", 36, 36),
        stockTextStorageV2("assignmentId", 36, 36), "typeof(sequence)='integer' AND sequence>=1", "typeof(epoch)='integer' AND epoch>=0",
        stockTextStorageV2("previousHash", 64, 64), stockTextStorageV2("hash", 64, 64), "typeof(envelope)='blob'").joinToString(" AND ") { "($it)" }
    private fun bindOperation(statement: SQLiteStatement, id: OperationId) { statement.bindText(1, loan.scope.storageKey()); statement.bindText(2, id.value) }
}

// Eight maximum-size fragments retain less than 400 KiB per active scan.
private const val FRAGMENTS_PER_READ = 8

internal const val STOCK_JOURNAL_FRAGMENT_BYTES_V2: Int = 49_152
internal const val STOCK_JOURNAL_ROOT_BYTES_V2: Int = 4_096
// One StoredBytes plus fixed, bounded identity framing. Never an entire operation.
internal const val STOCK_FRAME_BYTES_V2: Int = 67_584

internal class JournalRootV2(
    val identity: RetainedCommandIdentityV2,
    val fragmentCount: Long,
    val streamBytes: Long,
    val commitment: PayloadDigest,
    counts: LongArray,
    sectionBytes: LongArray,
) {
    val counts: LongArray = counts.copyOf()
    val sectionBytes: LongArray = sectionBytes.copyOf()
    init {
        stockSqlRequireV2(identity.producer.command in StockStreamingCommandsV2.all && fragmentCount > 0 && streamBytes > 0 && counts.size == 8 && sectionBytes.size == 8 &&
            counts.all { it >= 0 } && sectionBytes.all { it >= 0 } && counts[0] == 1L && counts[1] == 1L &&
            stockCheckedAddV2(counts[2], counts[3]) > 0)
        val expected = streamBytes / STOCK_JOURNAL_FRAGMENT_BYTES_V2 + if (streamBytes % STOCK_JOURNAL_FRAGMENT_BYTES_V2 == 0L) 0L else 1L
        stockSqlRequireV2(fragmentCount == expected)
        stockSqlRequireV2(sectionBytes.fold(0L, ::stockCheckedAddV2) == streamBytes)
    }

    internal val encodedBytes: ByteArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        RetainedCommandFramesV2.encodeRootUncached(this)
    }

    internal fun encodedEquals(bytes: ByteArray): Boolean = encodedBytes.contentEquals(bytes)
}

internal object RetainedCommandFramesV2 {
    private const val ROOT: String = "ukkera.journal/root/v2"
    private val ROOT_BYTES: ByteArray = ROOT.encodeToByteArray()
    private const val FRAME: String = "ukkera.journal/frame/v2"

    fun isRoot(bytes: ByteArray): Boolean {
        val len = ROOT_BYTES.size
        if (bytes.size < len + 4) return false
        if (bytes[0] != 0.toByte() || bytes[1] != 0.toByte() || bytes[2] != 0.toByte() || bytes[3].toInt() != len) {
            return false
        }
        for (i in 0 until len) {
            if (bytes[4 + i] != ROOT_BYTES[i]) return false
        }
        return true
    }

    fun encodeRoot(root: JournalRootV2): ByteArray = root.encodedBytes.copyOf()

    internal fun encodeRootUncached(root: JournalRootV2): ByteArray = StockFrameWriterV2(STOCK_JOURNAL_ROOT_BYTES_V2).run {
        text(ROOT, 32); scope(root.identity.scope); producer(root.identity.producer); id(root.identity.assignmentId)
        long(root.identity.authorityEpoch.value); long(root.identity.sequence.value); text(root.identity.recordedAt.toString(), 30)
        id(root.identity.authenticationId); long(root.identity.policyRevision.value); digest(root.identity.resultHash); digest(root.identity.previousJournalHash)
        long(root.fragmentCount); long(root.streamBytes); digest(root.commitment)
        repeat(8) { long(root.counts[it]); long(root.sectionBytes[it]) }
        finish()
    }

    fun decodeRoot(bytes: ByteArray): JournalRootV2 = StockFrameReaderV2(bytes, STOCK_JOURNAL_ROOT_BYTES_V2).run {
        stockSqlRequireV2(text(32) == ROOT)
        val identity = RetainedCommandIdentityV2(scope(), producer(), id(), Revision(long()), JournalSequence(long()),
            UtcInstant.parseCanonical(text(30)), id(), Revision(long()), digest(), digest())
        val count = long(); val length = long(); val commitment = digest(); val counts = LongArray(8); val sizes = LongArray(8)
        repeat(8) { counts[it] = long(); sizes[it] = long() }
        end(); JournalRootV2(identity, count, length, commitment, counts, sizes).also { stockSqlRequireV2(it.encodedEquals(bytes)) }
    }

    fun encode(frame: RetainedCommandFrameV2): ByteArray = StockFrameWriterV2(STOCK_FRAME_BYTES_V2).run {
        text(FRAME, 32); int(frame.section.tag)
        when (frame) {
            is RetainedCommandFrameV2.Normalized -> stored(frame.body)
            is RetainedCommandFrameV2.Result -> stored(frame.body)
            is RetainedCommandFrameV2.Write -> with(frame.value) { key(key); long(storageGeneration.value); text(schema, 96); stored(payload); digest(payloadDigest) }
            is RetainedCommandFrameV2.Claim -> with(frame.value) { int(if (action == RetainedClaimAction.ACQUIRE) 1 else 2); claim(key); id(ownerId) }
            is RetainedCommandFrameV2.Job -> { long(frame.ordinal); text(frame.value.kind, 96); stored(frame.value.body) }
            is RetainedCommandFrameV2.Source -> when (val value = frame.value) {
                is StreamedSourceObservationV2.Aggregate -> { int(1); key(value.key); long(value.generation.value); text(value.schema, 96)
                    stored(value.payload); digest(value.payloadHash); producer(value.producer) }
                is StreamedSourceObservationV2.Claim -> { int(2); claim(value.key); optionalId(value.ownerId) }
                is StreamedSourceObservationV2.Current -> { int(3); key(value.key); long(value.generation.value); text(value.schema, 96)
                    stored(value.payload); digest(value.payloadHash) }
                is StreamedSourceObservationV2.StockRange -> { int(4); query(value.query); long(value.count); digest(value.commitment) }
                is StreamedSourceObservationV2.StockMember -> { int(5); query(value.query); long(value.ordinal); index(value.record) }
                is StreamedSourceObservationV2.CurrentAbsent -> { int(6); key(value.key) }
                is StreamedSourceObservationV2.StockItemAbsent -> { int(9); key(value.key) }
                is StreamedSourceObservationV2.EstateMember -> { int(7); long(value.ordinal); estate(value.record) }
                is StreamedSourceObservationV2.EstateEnd -> { int(8); long(value.count); digest(value.commitment) }
            }
            is RetainedCommandFrameV2.Effect -> { text(frame.value.kind, 96); id(frame.value.id); stored(frame.value.payload) }
            is RetainedCommandFrameV2.Resource -> { int(stockResourceTagV2(frame.value.kind)); id(frame.value.resourceId) }
        }
        finish()
    }

    fun decode(bytes: ByteArray): RetainedCommandFrameV2 = StockFrameReaderV2(bytes, STOCK_FRAME_BYTES_V2).run {
        stockSqlRequireV2(text(32) == FRAME)
        val result: RetainedCommandFrameV2 = when (StreamedSectionV2.fromTag(int())) {
            StreamedSectionV2.NORMALIZED -> RetainedCommandFrameV2.Normalized(stored())
            StreamedSectionV2.RESULT -> RetainedCommandFrameV2.Result(stored())
            StreamedSectionV2.WRITES -> {
                val key = key(); val generation = Revision(long()); val schema = text(96).also(::requireProtocolName); val payload = stored(); val digest = digest()
                stockSqlRequireV2(generation.value >= 1 && sha256(payload.copyBytes()) == digest)
                RetainedCommandFrameV2.Write(RetainedAggregateWrite(key, generation, schema, payload, digest))
            }
            StreamedSectionV2.CLAIMS -> RetainedCommandFrameV2.Claim(RetainedClaimChange(when (int()) {
                1 -> RetainedClaimAction.ACQUIRE; 2 -> RetainedClaimAction.RELEASE; else -> stockSqlUnavailableV2()
            }, claim(), id()))
            StreamedSectionV2.JOBS -> {
                val ordinal = long(); val kind = text(96).also(::requireProtocolName); stockSqlRequireV2(kind != SYNC_JOB)
                RetainedCommandFrameV2.Job(ordinal, RetainedJobIntent(kind, stored()))
            }
            StreamedSectionV2.SOURCES -> RetainedCommandFrameV2.Source(when (int()) {
                1 -> StreamedSourceObservationV2.Aggregate(key(), Revision(long()), text(96), stored(), digest(), producer())
                2 -> StreamedSourceObservationV2.Claim(claim(), optionalId())
                3 -> StreamedSourceObservationV2.Current(key(), Revision(long()), text(96), stored(), digest())
                4 -> StreamedSourceObservationV2.StockRange(query(), long(), digest())
                5 -> StreamedSourceObservationV2.StockMember(query(), long(), index())
                6 -> StreamedSourceObservationV2.CurrentAbsent(key())
                7 -> StreamedSourceObservationV2.EstateMember(long(), estate())
                8 -> StreamedSourceObservationV2.EstateEnd(long(), digest())
                9 -> StreamedSourceObservationV2.StockItemAbsent(key())
                else -> stockSqlUnavailableV2()
            })
            StreamedSectionV2.EFFECTS -> RetainedCommandFrameV2.Effect(StreamedEffectV2(text(96), id(), stored()))
            StreamedSectionV2.RESOURCES -> RetainedCommandFrameV2.Resource(RecoveryResourceKey(stockResourceKindV2(int()), id()))
        }
        end(); result
    }

    fun key(frame: RetainedCommandFrameV2): Pair<String, String> = when (frame) {
        is RetainedCommandFrameV2.Normalized, is RetainedCommandFrameV2.Result -> "" to ""
        is RetainedCommandFrameV2.Write -> frame.value.key.kind to frame.value.key.id.value
        is RetainedCommandFrameV2.Claim -> frame.value.key.namespace to frame.value.key.key
        is RetainedCommandFrameV2.Job -> frame.ordinal.toString().padStart(19, '0') to ""
        is RetainedCommandFrameV2.Source -> when (val source = frame.value) {
            is StreamedSourceObservationV2.Aggregate -> "aggregate.${source.key.kind}" to source.key.id.value
            is StreamedSourceObservationV2.Claim -> "claim.${source.key.namespace}" to source.key.key
            is StreamedSourceObservationV2.Current -> "current.${source.key.kind}" to source.key.id.value
            is StreamedSourceObservationV2.CurrentAbsent -> "absent.${source.key.kind}" to source.key.id.value
            is StreamedSourceObservationV2.StockItemAbsent -> "stock.item-absent" to source.key.id.value
            is StreamedSourceObservationV2.EstateMember -> "estate.member" to source.ordinal.toString().padStart(19, '0')
            is StreamedSourceObservationV2.EstateEnd -> "estate.end" to ""
            is StreamedSourceObservationV2.StockRange -> "stock.range" to stockQueryIdV2(source.query).value
            is StreamedSourceObservationV2.StockMember -> "stock.member.${stockQueryIdV2(source.query).value}" to source.ordinal.toString().padStart(19, '0')
        }
        is RetainedCommandFrameV2.Effect -> frame.value.kind to frame.value.id.value
        is RetainedCommandFrameV2.Resource -> stockResourceTagV2(frame.value.kind).toString().padStart(2, '0') to frame.value.resourceId.value
    }
}

/** Bounded chained commitments. These are NOT SHA256(concatenated unbounded operation). */
internal class StockSectionChainV2(private val section: StreamedSectionV2) {
    private var state = sha256("ukkera.journal/section-chain/v2/${section.tag}".encodeToByteArray())
    private var count = 0L
    private var bytes = 0L
    private var finished = false
    fun append(record: ByteArray) {
        stockSqlRequireV2(!finished && record.size <= STOCK_FRAME_BYTES_V2)
        val out = StockFrameWriterV2(256)
        out.text("ukkera.journal/section-link/v2", 48); out.int(section.tag); out.digest(state); out.long(count); out.int(record.size); out.digest(sha256(record))
        state = sha256(out.finish()); count = stockCheckedAddV2(count, 1); bytes = stockCheckedAddV2(bytes, record.size.toLong() + 4)
    }
    fun finish(): StreamedSectionSummaryV2 {
        stockSqlRequireV2(!finished); finished = true
        val out = StockFrameWriterV2(256)
        out.text("ukkera.journal/section-finish/v2", 48); out.int(section.tag); out.digest(state); out.long(count); out.long(bytes)
        return StreamedSectionSummaryV2(count, bytes, sha256(out.finish()))
    }
}

internal class StockFragmentChainV2 {
    private var state = sha256("ukkera.journal/fragment-chain/v2".encodeToByteArray())
    private var count = 0L
    private var bytes = 0L
    fun append(ordinal: Long, payload: ByteArray, expectedHash: PayloadDigest? = null) {
        stockSqlRequireV2(ordinal == count && payload.size in 1..STOCK_JOURNAL_FRAGMENT_BYTES_V2)
        val actualHash = sha256(payload)
        stockSqlRequireV2(expectedHash == null || actualHash == expectedHash)
        val out = StockFrameWriterV2(256)
        out.text("ukkera.journal/fragment-link/v2", 48); out.digest(state); out.long(ordinal); out.int(payload.size); out.digest(actualHash)
        state = sha256(out.finish()); count = stockCheckedAddV2(count, 1); bytes = stockCheckedAddV2(bytes, payload.size.toLong())
    }
    fun finish(): StreamedSectionSummaryV2 {
        val out = StockFrameWriterV2(256)
        out.text("ukkera.journal/fragment-finish/v2", 48); out.digest(state); out.long(count); out.long(bytes)
        return StreamedSectionSummaryV2(count, bytes, sha256(out.finish()))
    }
}

internal class StockFrameOrderV2 {
    private var section = 0
    private var previous: Pair<String, String>? = null
    val counts: LongArray = LongArray(8)
    val bytes: LongArray = LongArray(8)
    fun append(frame: RetainedCommandFrameV2, size: Int) {
        val tag = frame.section.tag
        stockSqlRequireV2(tag >= section)
        if (tag != section) previous = null
        val key = RetainedCommandFramesV2.key(frame)
        previous?.let { stockSqlRequireV2(it.first < key.first || it.first == key.first && it.second < key.second) }
        section = tag; previous = key
        counts[tag - 1] = stockCheckedAddV2(counts[tag - 1], 1)
        bytes[tag - 1] = stockCheckedAddV2(bytes[tag - 1], size.toLong() + 4)
        if (frame is RetainedCommandFrameV2.Job) stockSqlRequireV2(frame.ordinal == counts[4] && frame.ordinal <= MAX_JOBS)
    }
    fun finish(expectedCounts: LongArray, expectedBytes: LongArray) {
        stockSqlRequireV2(counts.contentEquals(expectedCounts) && bytes.contentEquals(expectedBytes) && counts[0] == 1L && counts[1] == 1L)
    }
}

/** Record length can cross fragments; at most one bounded frame + one fragment is retained. */
internal class StockFrameStreamDecoderV2(private val consume: suspend (ByteArray) -> Unit) {
    private val length = ByteArray(4)
    private var lengthAt = 0
    private var record: ByteArray? = null
    private var recordAt = 0
    private var cleared = false
    suspend fun append(fragment: ByteArray) {
        stockSqlRequireV2(!cleared)
        var at = 0
        while (at < fragment.size) {
            if (record == null) {
                while (at < fragment.size && lengthAt < 4) length[lengthAt++] = fragment[at++]
                if (lengthAt < 4) continue
                var size = 0L
                for (byte in length) size = (size shl 8) or (byte.toLong() and 255)
                stockSqlRequireV2(size in 1L..STOCK_FRAME_BYTES_V2.toLong())
                record = ByteArray(size.toInt()); recordAt = 0
            }
            val current = checkNotNull(record)
            val count = minOf(current.size - recordAt, fragment.size - at)
            fragment.copyInto(current, recordAt, at, at + count); recordAt += count; at += count
            if (recordAt == current.size) {
                record = null; lengthAt = 0; recordAt = 0
                // Completed frame is borrowed only during consume; decoded StoredBytes copy it.
                try { consume(current) } finally { current.fill(0) }
            }
        }
    }
    fun finish() { stockSqlRequireV2(!cleared && record == null && recordAt == 0 && lengthAt == 0) }
    /** Mandatory borrower finally, including malformed input, callback failure and cancellation. */
    fun clear() {
        record?.fill(0); record = null; recordAt = 0
        length.fill(0); lengthAt = 0; cleared = true
    }
}

internal class StockFrameWriterV2(private val maximum: Int) {
    private var bytes = ByteArray(minOf(maximum, 256))
    private var at = 0
    private fun need(count: Int) {
        stockSqlRequireV2(count >= 0 && count <= maximum - at)
        if (at + count > bytes.size) bytes = bytes.copyOf(maxOf(at + count, minOf(maximum, bytes.size * 2)))
    }
    fun int(value: Int) {
        need(4)
        bytes[at++] = (value ushr 24).toByte()
        bytes[at++] = (value ushr 16).toByte()
        bytes[at++] = (value ushr 8).toByte()
        bytes[at++] = value.toByte()
    }
    fun long(value: Long) {
        need(8)
        bytes[at++] = (value ushr 56).toByte()
        bytes[at++] = (value ushr 48).toByte()
        bytes[at++] = (value ushr 40).toByte()
        bytes[at++] = (value ushr 32).toByte()
        bytes[at++] = (value ushr 24).toByte()
        bytes[at++] = (value ushr 16).toByte()
        bytes[at++] = (value ushr 8).toByte()
        bytes[at++] = value.toByte()
    }
    fun bytes(value: ByteArray, maximum: Int) { stockSqlRequireV2(value.size <= maximum); need(4 + value.size); int(value.size); value.copyInto(bytes, at); at += value.size }
    fun text(value: String, maximum: Int) {
        // ASCII is already canonical UTF-8. Keep strict conversion for every
        // non-ASCII code unit, including malformed surrogate sequences.
        val len = value.length
        var ascii = true
        for (index in 0 until len) {
            val code = value[index].code
            stockSqlRequireV2(code != 0)
            if (code > 0x7f) { ascii = false; break }
        }
        if (ascii) {
            stockSqlRequireV2(len <= maximum)
            need(4 + len)
            int(len)
            for (index in 0 until len) bytes[at++] = value[index].code.toByte()
            return
        }
        stockSqlRequireV2('\u0000' !in value)
        bytes(value.encodeToByteArray(throwOnInvalidSequence = true), maximum)
    }
    fun id(value: DomainId) { text(value.value, 36) }
    fun optionalId(value: DomainId?) { text(value?.value.orEmpty(), 36) }
    fun digest(value: PayloadDigest) { text(value.value, 64) }
    fun stored(value: StoredBytes) { bytes(value.copyBytes(), MAX_STORED_BYTES) }
    fun scope(value: BranchScope) { id(value.organizationId); id(value.companyId); id(value.branchId) }
    fun key(value: AggregateKey) { text(value.kind, 96); id(value.id) }
    fun claim(value: ClaimKey) { text(value.namespace, 96); text(value.key, 256) }
    fun producer(value: StreamedProducerIdentityV2) { text(value.operationId.value, 36); text(value.command.name, 96); int(value.command.version); id(value.originalActorId); digest(value.semanticDigest) }
    fun estate(value: StockEstateRecordV2) {
        when (value) {
            is StockEstateRecordV2.Aggregate -> { int(1); key(value.key); long(value.generation.value); text(value.schema, 96); stored(value.payload); digest(value.payloadHash) }
            is StockEstateRecordV2.Claim -> { int(2); claim(value.key); id(value.ownerId) }
            is StockEstateRecordV2.Original -> { int(3); text(value.operationId.value, 36); int(value.format); digest(value.journalHash) }
        }
    }
    fun query(value: StockQueryV2) {
        when (value) {
            StockQueryV2.AllPositions -> int(11)
            StockQueryV2.AllReservations -> int(12)
            is StockQueryV2.SkuPositions -> { int(13); id(value.skuId) }
            is StockQueryV2.Positions -> { int(1); id(value.skuId); id(value.warehouseId) }
            is StockQueryV2.LotPositions -> { int(2); id(value.skuId); id(value.lotId) }
            is StockQueryV2.PositionMembers -> { int(3); id(value.positionId) }
            is StockQueryV2.ReservingPositionMembers -> { int(14); id(value.positionId) }
            is StockQueryV2.ReservationMembers -> { int(4); id(value.reservationId) }
            is StockQueryV2.OrderReservations -> { int(5); id(value.orderId) }
            is StockQueryV2.CollectionReservations -> { int(6); id(value.collectionId) }
            is StockQueryV2.PoolValues -> { int(7); id(value.poolId) }
            is StockQueryV2.SourceValues -> { int(8); id(value.sourceId) }
            is StockQueryV2.IssueValues -> { int(9); id(value.issueId) }
            is StockQueryV2.LinkedValues -> { int(10); id(value.linkedPoolId) }
        }
    }
    fun index(value: StockIndexRecordV2) {
        with(value.identity) { key(key); long(generation.value); text(producerOperationId.value, 36); digest(payloadHash) }
        when (value) {
            is StockIndexRecordV2.Position -> { int(1); id(value.skuId); id(value.warehouseId); int(value.ownership); optionalId(value.ownerId)
                int(value.custody); optionalId(value.lotId); optionalId(value.serialId); long(value.expiryMillis ?: -1) }
            is StockIndexRecordV2.Allocation -> { int(2); id(value.reservationId); optionalId(value.allocationId); optionalId(value.lineId)
                optionalId(value.positionId); int(value.holdReason) }
            is StockIndexRecordV2.Reservation -> { int(3); id(value.orderId); id(value.collectionId); id(value.originalActorId)
                int(value.status); int(value.exposure); long(value.expiresAtMillis ?: -1) }
            is StockIndexRecordV2.Value -> { int(4); id(value.poolId); id(value.sourceId); optionalId(value.parentEventId)
                optionalId(value.issueId); optionalId(value.allocationId); optionalId(value.linkedPoolId); long(value.eventOrdinal) }
        }
    }
    fun finish(): ByteArray = bytes.copyOf(at)
}

internal class StockFrameReaderV2(private val bytes: ByteArray, maximum: Int) {
    private var at = 0
    init { stockSqlRequireV2(bytes.size <= maximum) }
    private fun need(count: Int) { stockSqlRequireV2(count >= 0 && count <= bytes.size - at) }
    fun int(): Int { need(4); var value = 0; repeat(4) { value = (value shl 8) or (bytes[at++].toInt() and 255) }; return value }
    fun long(): Long { need(8); var value = 0L; repeat(8) { value = (value shl 8) or (bytes[at++].toLong() and 255) }; return value }
    fun bytes(maximum: Int): ByteArray { val size = int(); stockSqlRequireV2(size in 0..maximum); need(size); return bytes.copyOfRange(at, at + size).also { at += size } }
    fun text(maximum: Int): String {
        val size = int(); stockSqlRequireV2(size in 0..maximum); need(size)
        val start = at
        // Every nonnegative byte is a complete canonical ASCII scalar. Any
        // high-bit byte still goes through the existing strict UTF-8 decoder.
        var ascii = true
        for (index in 0 until size) {
            val b = bytes[start + index].toInt()
            stockSqlRequireV2(b != 0)
            if (b < 0) { ascii = false; break }
        }
        at += size
        if (ascii) return CharArray(size) { bytes[start + it].toInt().toChar() }.concatToString()
        val text = bytes.decodeToString(start, start + size, throwOnInvalidSequence = true)
        stockSqlRequireV2('\u0000' !in text)
        return text
    }
    fun id(): DomainId = DomainId(text(36))
    fun optionalId(): DomainId? = text(36).let { if (it.isEmpty()) null else DomainId(it) }
    fun digest(): PayloadDigest = PayloadDigest(text(64))
    fun stored(): StoredBytes = StoredBytes(bytes(MAX_STORED_BYTES))
    fun scope(): BranchScope = BranchScope(id(), id(), id())
    fun key(): AggregateKey = AggregateKey(text(96), id())
    fun claim(): ClaimKey = ClaimKey(text(96), text(256))
    fun producer(): StreamedProducerIdentityV2 = StreamedProducerIdentityV2(OperationId(text(36)), CommandKey(text(96), int()), id(), digest())
    fun estate(): StockEstateRecordV2 = when (int()) {
        1 -> StockEstateRecordV2.Aggregate(key(), Revision(long()), text(96), stored(), digest())
        2 -> StockEstateRecordV2.Claim(claim(), id())
        3 -> StockEstateRecordV2.Original(OperationId(text(36)), int(), digest())
        else -> stockSqlUnavailableV2()
    }
    fun query(): StockQueryV2 = when (int()) {
        1 -> StockQueryV2.Positions(id(), id()); 2 -> StockQueryV2.LotPositions(id(), id())
        3 -> StockQueryV2.PositionMembers(id()); 4 -> StockQueryV2.ReservationMembers(id())
        5 -> StockQueryV2.OrderReservations(id()); 6 -> StockQueryV2.CollectionReservations(id())
        7 -> StockQueryV2.PoolValues(id()); 8 -> StockQueryV2.SourceValues(id())
        9 -> StockQueryV2.IssueValues(id()); 10 -> StockQueryV2.LinkedValues(id())
        11 -> StockQueryV2.AllPositions; 12 -> StockQueryV2.AllReservations; 13 -> StockQueryV2.SkuPositions(id())
        14 -> StockQueryV2.ReservingPositionMembers(id())
        else -> stockSqlUnavailableV2()
    }
    private fun optionalTime(): Long? { val value = long(); stockSqlRequireV2(value >= -1); return value.takeIf { it >= 0 } }
    fun index(): StockIndexRecordV2 {
        val identity = StockIndexIdentityV2(key(), Revision(long()), OperationId(text(36)), digest())
        return when (int()) {
            1 -> StockIndexRecordV2.Position(identity, id(), id(), int(), optionalId(), int(), optionalId(), optionalId(), optionalTime())
            2 -> StockIndexRecordV2.Allocation(identity, id(), optionalId(), optionalId(), optionalId(), int())
            3 -> StockIndexRecordV2.Reservation(identity, id(), id(), id(), int(), int(), optionalTime())
            4 -> StockIndexRecordV2.Value(identity, id(), id(), optionalId(), optionalId(), optionalId(), optionalId(), long())
            else -> stockSqlUnavailableV2()
        }
    }
    fun end() { stockSqlRequireV2(at == bytes.size) }
}

internal fun stockResourceTagV2(kind: RecoveryResourceKind): Int = when (kind) {
    RecoveryResourceKind.STOCK -> 1; RecoveryResourceKind.REFUND_ENTITLEMENT -> 2; RecoveryResourceKind.DEPOSIT_ENTITLEMENT -> 3
    RecoveryResourceKind.EXCHANGE_OFFSET -> 4; RecoveryResourceKind.CASH_CUSTODY -> 5; RecoveryResourceKind.PO_ALLOWANCE -> 6
    RecoveryResourceKind.SUPPLIER_SETTLEMENT -> 7; RecoveryResourceKind.KITCHEN_CUSTODY -> 8; RecoveryResourceKind.ORDER_CUSTODY -> 9
    RecoveryResourceKind.PURCHASE_CUSTODY -> 10; RecoveryResourceKind.AUTHORIZATION -> 11
}
internal fun stockResourceKindV2(tag: Int): RecoveryResourceKind = when (tag) {
    1 -> RecoveryResourceKind.STOCK; 2 -> RecoveryResourceKind.REFUND_ENTITLEMENT; 3 -> RecoveryResourceKind.DEPOSIT_ENTITLEMENT
    4 -> RecoveryResourceKind.EXCHANGE_OFFSET; 5 -> RecoveryResourceKind.CASH_CUSTODY; 6 -> RecoveryResourceKind.PO_ALLOWANCE
    7 -> RecoveryResourceKind.SUPPLIER_SETTLEMENT; 8 -> RecoveryResourceKind.KITCHEN_CUSTODY; 9 -> RecoveryResourceKind.ORDER_CUSTODY
    10 -> RecoveryResourceKind.PURCHASE_CUSTODY; 11 -> RecoveryResourceKind.AUTHORIZATION; else -> stockSqlUnavailableV2()
}

internal fun stockQueryIdV2(query: StockQueryV2): PayloadDigest =
    sha256(StockFrameWriterV2(256).run { text("ukkera.stock/query/v2", 32); query(query); finish() })

/** Domain-separated per-member literal range commitment; always recomputed by reading all members. */
internal class StockRangeChainV2(private val query: StockQueryV2) {
    private var state = stockQueryIdV2(query)
    var count: Long = 0
        private set
    fun append(row: StockIndexRecordV2) {
        val bytes = StockFrameWriterV2(2048).run { index(row); finish() }
        state = sha256(StockFrameWriterV2(256).run {
            text("ukkera.stock/range-link/v2", 32); digest(state); long(count); digest(sha256(bytes)); finish()
        })
        count = stockCheckedAddV2(count, 1)
    }
    fun finish(): StreamedSourceObservationV2.StockRange = StreamedSourceObservationV2.StockRange(query, count,
        sha256(StockFrameWriterV2(256).run { text("ukkera.stock/range-end/v2", 32); digest(state); long(count); finish() }))
}

internal fun stockEstateOriginalV2(original: RetainedOriginalV2): StockEstateRecordV2.Original = when (original) {
    is RetainedOriginalV2.Legacy -> StockEstateRecordV2.Original(original.evidence.operationId, 1, original.evidence.journalHash)
    is RetainedOriginalV2.Streamed -> StockEstateRecordV2.Original(original.evidence.identity.producer.operationId, 2, original.evidence.journalHash)
}

internal class StockEstateChainV2 {
    private var state = sha256("ukkera.stock/estate/v2".encodeToByteArray())
    private var rank = 0
    var count: Long = 0
        private set
    fun append(row: StockEstateRecordV2) {
        val next = when (row) { is StockEstateRecordV2.Aggregate -> 1; is StockEstateRecordV2.Claim -> 2; is StockEstateRecordV2.Original -> 3 }
        stockSqlRequireV2(next >= rank); rank = next
        val bytes = StockFrameWriterV2(STOCK_FRAME_BYTES_V2).run { estate(row); finish() }
        state = sha256(StockFrameWriterV2(256).run {
            text("ukkera.stock/estate-link/v2", 32); digest(state); long(count); digest(sha256(bytes)); finish()
        })
        count = stockCheckedAddV2(count, 1)
    }
    fun finish(): StreamedSourceObservationV2.EstateEnd = StreamedSourceObservationV2.EstateEnd(count,
        sha256(StockFrameWriterV2(256).run { text("ukkera.stock/estate-end/v2", 32); digest(state); long(count); finish() }))
}
