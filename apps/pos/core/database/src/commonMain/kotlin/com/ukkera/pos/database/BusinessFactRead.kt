package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId

/** Read-only business DATA used by shared effect calculations. This has no current
 * principal, authentication, native action, writable loan or command preparation port.
 * Implementations must preserve their actual current/original cut and source ownership;
 * implementing this interface alone never qualifies a source or grants an action. */
public interface BusinessFactRead {
    public val scope: BranchScope
    public suspend fun aggregate(key: AggregateKey): StoredAggregate?
    public suspend fun claim(key: ClaimKey): DomainId?
    public suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence?
    public suspend fun aggregateKeys(kind: String, after: DomainId? = null, limit: Int = 50): AggregateKeyPage
    public suspend fun claimKeys(namespace: String, prefix: String, after: String? = null, limit: Int = 50): ClaimKeyPage

    /** Bounded batched aggregate point reads with identical validation/trace semantics to [aggregate]. */
    public suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
        requireProtocolName(kind)
        require(ids.size <= MAX_CURRENT_POINT_BATCH) { "Aggregate batch exceeds supported bounds" }
        val result = LinkedHashMap<DomainId, StoredAggregate>(ids.size)
        for (id in ids) {
            if (id !in result) aggregate(AggregateKey(kind, id))?.let { result[id] = it }
        }
        return result
    }

    /** Bounded batched claim point reads with identical validation/trace semantics to [claim]. */
    public suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
        requireProtocolName(namespace)
        require(keys.size <= MAX_CURRENT_POINT_BATCH) { "Claim batch exceeds supported bounds" }
        val result = LinkedHashMap<String, DomainId>(keys.size)
        for (key in keys) {
            if (key !in result) claim(ClaimKey(namespace, key))?.let { result[key] = it }
        }
        return result
    }
}

/**
 * Caches sorted key lists per `(kind)` and `(namespace, prefix)` for a single immutable
 * [RuntimeHistoricalCommand] BEFORE-cut, replacing repeated `O(N log N)` full scans per page
 * with `O(log N + limit)` binary-search cursor pagination while re-verifying [RuntimeHistoricalCommand.ensureActive]
 * on every call.
 */
internal class RuntimeHistoricalKeyPaginationCache(private val command: RuntimeHistoricalCommand) {
    private val aggregateKeysByKind = HashMap<String, List<AggregateKey>>()
    private val claimKeysByPrefix = HashMap<Pair<String, String>, List<ClaimKey>>()

    suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
        require(limit in 1..100)
        requireProtocolName(kind)
        command.ensureActive()
        val sorted = aggregateKeysByKind.getOrPut(kind) {
            command.aggregates(kind).map { it.key }.sortedBy { it.id.value }
        }
        command.ensureActive()
        val start = if (after == null) 0 else upperBoundAggregate(sorted, after.value)
        val end = minOf(sorted.size, start + limit)
        val page = if (start < end) sorted.subList(start, end).toList() else emptyList()
        val hasMore = start + limit < sorted.size
        return AggregateKeyPage(page, if (hasMore) page.last().id else null)
    }

    suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage {
        require(limit in 1..100)
        command.ensureActive()
        val cacheKey = namespace to prefix
        val sorted = claimKeysByPrefix.getOrPut(cacheKey) {
            command.claimKeys(namespace, prefix).sortedBy { it.key }
        }
        command.ensureActive()
        val start = if (after == null) 0 else upperBoundClaim(sorted, after)
        val end = minOf(sorted.size, start + limit)
        val pageKeys = if (start < end) sorted.subList(start, end) else emptyList()
        val entries = pageKeys.map { ClaimKeyEntry(it, checkNotNull(command.claim(it))) }
        val hasMore = start + limit < sorted.size
        return ClaimKeyPage(entries, if (hasMore) entries.last().key.key else null)
    }

    private fun upperBoundAggregate(sorted: List<AggregateKey>, afterValue: String): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].id.value <= afterValue) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun upperBoundClaim(sorted: List<ClaimKey>, afterValue: String): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].key <= afterValue) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

/** The real native owner's complete BEFORE cut for an effect calculation. Unlike a
 * CommandReadView this cannot be passed to a live handler or provide current/native ports.
 * Every present value is selected by the active core command's already joined ancestry. */
public class RuntimeHistoricalBusinessRead(private val command: RuntimeHistoricalCommand) : BusinessFactRead {
    private val pagination = RuntimeHistoricalKeyPaginationCache(command)
    override val scope: BranchScope get() = command.scope
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = command.aggregate(key)
    override suspend fun claim(key: ClaimKey): DomainId? = command.claim(key)
    override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? =
        (command.earlierOriginal(operationId) as? RetainedOriginalV2.Legacy)?.evidence

    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage =
        pagination.aggregateKeys(kind, after, limit)

    override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage =
        pagination.claimKeys(namespace, prefix, after, limit)
}
