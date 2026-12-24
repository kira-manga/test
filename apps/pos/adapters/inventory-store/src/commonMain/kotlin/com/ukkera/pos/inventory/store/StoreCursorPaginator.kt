package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.ClaimKeyEntry
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.types.DomainId

/** Thrown when a storage keyset page violates monotonicity, page size, or cursor-tail invariants. */
public class StoreCursorInvariantException(message: String) : IllegalStateException(message)

/**
 * Safe, monotonic cursor pagination helpers over [CommandReadView] keyset pages.
 *
 * Enforces strict ascending key order, cursor advancement, page-size bounds, and cursor-to-tail
 * consistency without unchecked `!!` assertions.
 */
public object StoreCursorPaginator {
    /**
     * Scans all aggregate keys of [kind] in strict ascending [DomainId.value] order.
     *
     * Calls [onKey] for every key; returning `false` stops scanning early and returns `false`.
     * Throws [StoreCursorInvariantException] if the view returns a malformed, out-of-order,
     * oversized, or non-advancing page.
     */
    public suspend fun scanAggregateKeys(
        view: CommandReadView,
        kind: String,
        pageSize: Int = 100,
        onKey: suspend (AggregateKey) -> Boolean,
    ): Boolean {
        require(pageSize in 1..100) { "pageSize must be in 1..100" }
        var after: DomainId? = null
        while (true) {
            val page = view.aggregateKeys(kind, after, pageSize)
            val previousCursor = after
            if (page.keys.size > pageSize ||
                page.keys.any { it.kind != kind || (previousCursor != null && it.id.value <= previousCursor.value) } ||
                !page.keys.zipWithNext().all { (a, b) -> a.id.value < b.id.value }
            ) {
                throw StoreCursorInvariantException("Malformed or non-monotonic aggregate key page for $kind")
            }
            for (key in page.keys) {
                if (!onKey(key)) return false
            }
            val next = page.nextAfter ?: return true
            if (page.keys.isEmpty() ||
                next != page.keys.last().id ||
                (previousCursor != null && next.value <= previousCursor.value)
            ) {
                throw StoreCursorInvariantException("Non-advancing aggregate key cursor for $kind")
            }
            after = next
        }
    }

    /**
     * Scans all claim key entries in [namespace] matching [prefix] in strict ascending key order.
     *
     * Calls [onEntry] for every entry; returning `false` stops scanning early and returns `false`.
     * Throws [StoreCursorInvariantException] if the view returns a malformed, out-of-order,
     * oversized, or non-advancing page.
     */
    public suspend fun scanClaimKeys(
        view: CommandReadView,
        namespace: String,
        prefix: String,
        pageSize: Int = 100,
        onEntry: suspend (ClaimKeyEntry) -> Boolean,
    ): Boolean {
        require(pageSize in 1..100) { "pageSize must be in 1..100" }
        var after: String? = null
        while (true) {
            val page = view.claimKeys(namespace, prefix, after, pageSize)
            val previousCursor = after
            if (page.entries.size > pageSize ||
                page.entries.any {
                    it.key.namespace != namespace ||
                        !it.key.key.startsWith(prefix) ||
                        (previousCursor != null && it.key.key <= previousCursor)
                } ||
                !page.entries.zipWithNext().all { (a, b) -> a.key.key < b.key.key }
            ) {
                throw StoreCursorInvariantException("Malformed or non-monotonic claim key page for $namespace/$prefix")
            }
            for (entry in page.entries) {
                if (!onEntry(entry)) return false
            }
            val next = page.nextAfter ?: return true
            if (page.entries.isEmpty() ||
                next != page.entries.last().key.key ||
                !next.startsWith(prefix) ||
                (previousCursor != null && next <= previousCursor)
            ) {
                throw StoreCursorInvariantException("Non-advancing claim key cursor for $namespace/$prefix")
            }
            after = next
        }
    }
}
