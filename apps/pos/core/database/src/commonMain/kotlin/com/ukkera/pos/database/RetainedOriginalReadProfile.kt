package com.ukkera.pos.database

import com.ukkera.pos.types.OperationId

internal enum class RetainedStreamReadKind {
    ORIGINAL_DECODE, PAIR_CHECK, OWNER_REOPEN, FRAME_READ, PRODUCER_CHECK, BATCH_CLOSE,
}

/** Fixed diagnostic sites. These counters never qualify a source or provide authority. */
public enum class RetainedOriginalReadSite {
    SOURCE_FRAMES_HIT, SOURCE_FRAMES_MISS, DIRECT_SOURCE_BATCH, DIRECT_PRODUCER_READ,
    REPLAY_INSTALLED, REPLAY_RELEASED, REPLAY_EVICTED, REPLAY_UNAVAILABLE_SCAN,
    REPLAY_SIZE_REFUSED, REPLAY_BUDGET_REFUSED, COMMERCE_KEY_SCAN,
    PAYMENT_TRAVERSAL, PAYMENT_NODE, PAYMENT_LEGACY_COLLECTION_LINK, PAYMENT_RECORDED_STOCK_CUT,
}

/** Fixed opt-in counters scoped to one actual owning read. No IDs are disclosed. */
internal class RetainedOriginalReadProfile {
    private class Reads {
        var total = 0L
            private set
        private val distinct = mutableSetOf<OperationId>()
        private var capped = false
        fun record(id: OperationId) {
            total++
            if (!capped && id !in distinct) {
                if (distinct.size < 4096) distinct += id else capped = true
            }
        }
        val unique: String get() = if (capped) "capped" else distinct.size.toString()
    }

    private val pairs = Reads()
    private val streams = Reads()
    private val streamsByKind = LongArray(RetainedStreamReadKind.entries.size)
    private val readsBySite = LongArray(RetainedOriginalReadSite.entries.size)
    private val queuedStockProducers = LinkedHashMap<Pair<CommandKey, CommandKey>, Long>()
    private var unclassifiedStockProducers = 0L
    private var parsedHits = 0L
    private var ownerHits = 0L
    private var decodes = 0L
    private var fragments = 0L
    private var fragmentBytes = 0L

    fun pair(id: OperationId) { pairs.record(id) }
    fun stream(id: OperationId, kind: RetainedStreamReadKind) {
        streams.record(id)
        streamsByKind[kind.ordinal]++
    }
    fun parsedHit() { parsedHits++ }
    fun ownerHit() { ownerHits++ }
    fun decode() { decodes++ }
    fun fragment(size: Int) { fragments++; fragmentBytes += size }
    fun site(site: RetainedOriginalReadSite, count: Int = 1) {
        readsBySite[site.ordinal] += count.toLong()
    }

    fun queuedStockProducer(owner: CommandKey, predecessor: CommandKey) {
        val key = owner to predecessor
        val count = queuedStockProducers[key]
        if (count != null || queuedStockProducers.size < 64) queuedStockProducers[key] = (count ?: 0L) + 1L
        else unclassifiedStockProducers++
    }

    fun report() {
        if (pairs.total == 0L && streams.total == 0L) return
        try {
            reportRetainedOriginalReadProfile(
                "POS_RETAINED_IO pairs=${pairs.total} unique_pairs=${pairs.unique} streams=${streams.total} " +
                    "unique_streams=${streams.unique} parsed_hits=$parsedHits owner_hits=$ownerHits " +
                    "decodes=$decodes fragments=$fragments fragment_bytes=$fragmentBytes " +
                    RetainedStreamReadKind.entries.joinToString(" ") { kind ->
                        "${kind.name.lowercase()}=${streamsByKind[kind.ordinal]}"
                    },
            )
            for ((commands, count) in queuedStockProducers) {
                val (owner, predecessor) = commands
                reportRetainedOriginalReadProfile(
                    "POS_STOCK_PRODUCER_QUEUE owner=${owner.name}.v${owner.version} " +
                        "predecessor=${predecessor.name}.v${predecessor.version} count=$count")
            }
            if (unclassifiedStockProducers != 0L)
                reportRetainedOriginalReadProfile("POS_STOCK_PRODUCER_QUEUE unclassified=$unclassifiedStockProducers")
            if (readsBySite.any { it != 0L }) {
                reportRetainedOriginalReadProfile(RetainedOriginalReadSite.entries.joinToString(" ", prefix = "POS_RETAINED_SITES ") { site ->
                    "${site.name.lowercase()}=${readsBySite[site.ordinal]}"
                })
            }
        } catch (_: Throwable) { /* Reporting cannot change the native result or cleanup. */ }
    }
}
