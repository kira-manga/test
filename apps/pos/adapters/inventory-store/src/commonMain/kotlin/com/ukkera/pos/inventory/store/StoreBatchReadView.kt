package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.StockRelationalAccess
import com.ukkera.pos.database.StockRelationalReadView
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.types.DomainId

/**
 * Shared read-only point-cache & batch prefetcher for [CommandReadView] across inventory,
 * sales, and catalog store readers. Eliminates N+1 aggregate/claim point queries without
 * altering read semantics or bypassing [StockRelationalReadView] access.
 */
public interface LocalReadBatchPrefetcher {
    public suspend fun prefetchAggregates(kind: String, ids: Collection<DomainId>)
    public suspend fun prefetchClaims(namespace: String, keys: Collection<String>)
    public suspend fun prefetchClaimKeys(keys: Collection<ClaimKey>) {
        if (keys.isEmpty()) return
        for ((namespace, group) in keys.groupBy({ it.namespace }, { it.key })) {
            prefetchClaims(namespace, group)
        }
    }
    public fun cachedAggregate(key: AggregateKey): StoredAggregate?
    public fun cachedClaim(key: ClaimKey): DomainId?
    public fun clearBatch()
}

public const val STORE_DEFAULT_BATCH_SIZE: Int = 100

/** Wraps [delegate] in a batch-prefetching [CommandReadView] preserving [StockRelationalReadView]. */
public fun storeBatchReadView(
    delegate: CommandReadView,
    batchSize: Int = STORE_DEFAULT_BATCH_SIZE,
): CommandReadView = when (delegate) {
    is LocalReadBatchPrefetcher -> delegate
    is StockRelationalReadView -> StockRelationalBatchReadView(delegate, BatchPointCache(delegate, batchSize))
    else -> PlainBatchReadView(delegate, BatchPointCache(delegate, batchSize))
}

private class BatchPointCache(
    private val delegate: CommandReadView,
    private val batchSize: Int,
) : LocalReadBatchPrefetcher {
    private val aggregateCache = HashMap<AggregateKey, StoredAggregate?>()
    private val claimCache = HashMap<ClaimKey, DomainId?>()

    init {
        require(batchSize > 0)
    }

    suspend fun aggregate(key: AggregateKey): StoredAggregate? {
        if (aggregateCache.containsKey(key)) return aggregateCache[key]
        val row = delegate.aggregate(key)
        aggregateCache[key] = row
        return row
    }

    suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> {
        if (ids.isEmpty()) return emptyMap()
        val uniqueIds = ids.distinct()
        val missing = uniqueIds.filter { !aggregateCache.containsKey(AggregateKey(kind, it)) }
        for (chunk in missing.chunked(batchSize)) {
            val fetched = delegate.aggregates(kind, chunk)
            for (id in chunk) {
                aggregateCache[AggregateKey(kind, id)] = fetched[id]
            }
        }
        val out = LinkedHashMap<DomainId, StoredAggregate>(uniqueIds.size)
        for (id in uniqueIds) {
            aggregateCache[AggregateKey(kind, id)]?.let { out[id] = it }
        }
        return out
    }

    suspend fun claim(key: ClaimKey): DomainId? {
        if (claimCache.containsKey(key)) return claimCache[key]
        val owner = delegate.claim(key)
        claimCache[key] = owner
        return owner
    }

    suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> {
        if (keys.isEmpty()) return emptyMap()
        val uniqueKeys = keys.distinct()
        val missing = uniqueKeys.filter { !claimCache.containsKey(ClaimKey(namespace, it)) }
        for (chunk in missing.chunked(batchSize)) {
            val fetched = delegate.claims(namespace, chunk)
            for (k in chunk) {
                claimCache[ClaimKey(namespace, k)] = fetched[k]
            }
        }
        val out = LinkedHashMap<String, DomainId>(uniqueKeys.size)
        for (k in uniqueKeys) {
            claimCache[ClaimKey(namespace, k)]?.let { out[k] = it }
        }
        return out
    }

    override suspend fun prefetchAggregates(kind: String, ids: Collection<DomainId>) {
        if (ids.isEmpty()) return
        aggregates(kind, ids.toList())
    }

    override suspend fun prefetchClaims(namespace: String, keys: Collection<String>) {
        if (keys.isEmpty()) return
        claims(namespace, keys.toList())
    }

    override fun cachedAggregate(key: AggregateKey): StoredAggregate? = aggregateCache[key]
    override fun cachedClaim(key: ClaimKey): DomainId? = claimCache[key]
    override fun clearBatch() {
        aggregateCache.clear()
        claimCache.clear()
    }
}

private class PlainBatchReadView(
    private val delegate: CommandReadView,
    private val cache: BatchPointCache,
) : CommandReadView by delegate, LocalReadBatchPrefetcher by cache {
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = cache.aggregate(key)
    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = cache.aggregates(kind, ids)
    override suspend fun claim(key: ClaimKey): DomainId? = cache.claim(key)
    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = cache.claims(namespace, keys)
}

private class StockRelationalBatchReadView(
    private val delegate: StockRelationalReadView,
    private val cache: BatchPointCache,
) : StockRelationalReadView, CommandReadView by delegate, LocalReadBatchPrefetcher by cache {
    override suspend fun stockRelationalAccess(): StockRelationalAccess = delegate.stockRelationalAccess()
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = cache.aggregate(key)
    override suspend fun aggregates(kind: String, ids: List<DomainId>): Map<DomainId, StoredAggregate> = cache.aggregates(kind, ids)
    override suspend fun claim(key: ClaimKey): DomainId? = cache.claim(key)
    override suspend fun claims(namespace: String, keys: List<String>): Map<String, DomainId> = cache.claims(namespace, keys)
}
