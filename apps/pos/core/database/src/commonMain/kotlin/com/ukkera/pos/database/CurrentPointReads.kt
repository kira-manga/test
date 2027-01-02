package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Bounded point reads on the caller's existing transaction. Metadata is selected by key only:
 * malformed storage must not look absent, and SQLite coercions must not manufacture valid rows.
 * These checks provide neither authorization nor origin, current-frontier or absence authority.
 */
internal suspend fun readCurrentAggregate(
    dao: MasterDao,
    scope: BranchScope,
    key: AggregateKey,
    checkActive: () -> Unit,
): StoredAggregate? {
    val scopeKey = scope.storageKey()
    val metadata = currentPointQuery(checkActive) {
        dao.currentAggregateMetadata(scopeKey, key.kind, key.id.value)
    } ?: return null
    if (!metadata.storageValid || metadata.byteCount !in 0L..MAX_STORED_BYTES.toLong()) {
        currentPointUnavailable()
    }
    val row = currentPointQuery(checkActive) {
        dao.aggregate(scopeKey, key.kind, key.id.value)
    } ?: currentPointUnavailable()
    return validateCurrentPoint {
        check(row.scope == scopeKey && row.kind == key.kind && row.id == key.id.value)
        check(row.revision >= 1)
        requireProtocolName(row.schema)
        check(row.payload.size.toLong() == metadata.byteCount)
        // Hash and return the same bounded private copy, not a subsequently mutable DAO array.
        val decoded = StorageBlobCompressionV1.decode(row.payload, MAX_STORED_BYTES)
        val payload = StoredBytes(decoded)
        val digest = PayloadDigest(row.payloadHash)
        check(sha256(payload.bytes()) == digest)
        StoredAggregate(key, Revision(row.revision), row.schema, payload, digest)
    }
}

internal suspend fun readCurrentClaim(
    dao: MasterDao,
    scope: BranchScope,
    key: ClaimKey,
    checkActive: () -> Unit,
): DomainId? {
    val scopeKey = scope.storageKey()
    val valid = currentPointQuery(checkActive) {
        dao.currentClaimStorageValid(scopeKey, key.namespace, key.key)
    } ?: return null
    if (!valid) currentPointUnavailable()
    val row = currentPointQuery(checkActive) {
        dao.claim(scopeKey, key.namespace, key.key)
    } ?: currentPointUnavailable()
    return validateCurrentPoint {
        check(row.scope == scopeKey && row.namespace == key.namespace && row.key == key.key)
        DomainId(row.ownerId)
    }
}

internal const val MAX_CURRENT_POINT_BATCH: Int = 100

internal suspend fun readCurrentAggregates(
    dao: MasterDao,
    scope: BranchScope,
    kind: String,
    ids: List<DomainId>,
    checkActive: () -> Unit,
): Map<DomainId, StoredAggregate> {
    requireProtocolName(kind)
    require(ids.size <= MAX_CURRENT_POINT_BATCH) { "Aggregate batch exceeds supported bounds" }
    if (ids.isEmpty()) return emptyMap()
    val uniqueIds = ids.distinct()
    val requested = uniqueIds.mapTo(LinkedHashSet(uniqueIds.size)) { it.value }
    val idValues = uniqueIds.map { it.value }
    val scopeKey = scope.storageKey()
    val metadata = currentPointQuery(checkActive) {
        dao.currentAggregatesMetadata(scopeKey, kind, idValues)
    }
    val metadataById = validateCurrentPoint {
        check(metadata.size <= uniqueIds.size)
        val map = LinkedHashMap<String, CurrentAggregateMetadataWithId>(metadata.size)
        for (entry in metadata) {
            val id = entry.boundedId
            check(id != null && id in requested && entry.storageValid &&
                entry.byteCount in 0L..MAX_STORED_BYTES.toLong() && map.put(id, entry) == null)
        }
        map
    }
    if (metadataById.isEmpty()) return emptyMap()
    val rows = currentPointQuery(checkActive) {
        dao.aggregates(scopeKey, kind, metadataById.keys.toList())
    }
    return validateCurrentPoint {
        check(rows.size == metadataById.size)
        val out = LinkedHashMap<DomainId, StoredAggregate>(rows.size)
        for (row in rows) {
            val meta = checkNotNull(metadataById[row.id])
            check(row.scope == scopeKey && row.kind == kind && row.revision >= 1)
            requireProtocolName(row.schema)
            check(row.payload.size.toLong() == meta.byteCount)
            val decoded = StorageBlobCompressionV1.decode(row.payload, MAX_STORED_BYTES)
            val payload = StoredBytes(decoded)
            val digest = PayloadDigest(row.payloadHash)
            check(sha256(payload.bytes()) == digest)
            val id = DomainId(row.id)
            val aggregate = StoredAggregate(AggregateKey(kind, id), Revision(row.revision), row.schema, payload, digest)
            check(out.put(id, aggregate) == null)
        }
        check(out.size == metadataById.size)
        out
    }
}

internal suspend fun readCurrentClaims(
    dao: MasterDao,
    scope: BranchScope,
    namespace: String,
    keys: List<String>,
    checkActive: () -> Unit,
): Map<String, DomainId> {
    requireProtocolName(namespace)
    require(keys.size <= MAX_CURRENT_POINT_BATCH) { "Claim batch exceeds supported bounds" }
    if (keys.isEmpty()) return emptyMap()
    val uniqueKeys = keys.distinct()
    for (k in uniqueKeys) ClaimKey(namespace, k)
    val requested = uniqueKeys.toHashSet()
    val scopeKey = scope.storageKey()
    val rows = currentPointQuery(checkActive) {
        dao.currentClaims(scopeKey, namespace, uniqueKeys)
    }
    return validateCurrentPoint {
        check(rows.size <= uniqueKeys.size)
        val out = LinkedHashMap<String, DomainId>(rows.size)
        for (row in rows) {
            val key = row.boundedKey
            val owner = row.boundedOwnerId
            check(key != null && key in requested && owner != null)
            check(out.put(key, DomainId(owner)) == null)
        }
        out
    }
}

private suspend fun <T> currentPointQuery(checkActive: () -> Unit, read: suspend () -> T): T {
    currentCoroutineContext().ensureActive()
    checkActive()
    val value = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        currentPointUnavailable()
    }
    currentCoroutineContext().ensureActive()
    checkActive()
    return value
}

private inline fun <T> validateCurrentPoint(validate: () -> T): T = try {
    validate()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    currentPointUnavailable()
}

/** Typed marker for tampered/corrupt current SQLite point/storage state; never treated as a clean business error. */
internal class CurrentPointIntegrityViolation(message: String) : IllegalStateException(message)

/** Returns true when [cause] (or any cause in its chain) represents database/history storage integrity corruption. */
internal fun isStorageIntegrityFailure(cause: Throwable?): Boolean {
    var current = cause
    var depth = 0
    while (current != null && depth < 16) {
        if (current is RuntimeHistoryFormatRejectedV2 || current is CurrentPointIntegrityViolation) return true
        val next = current.cause
        if (next === current) break
        current = next
        depth++
    }
    return false
}

/** Never attach an SQL/parser exception, its message, or a private row as the cause. */
private fun currentPointUnavailable(): Nothing = throw CurrentPointIntegrityViolation("Current stored state unavailable")
