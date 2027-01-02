package com.ukkera.pos.app.files

import com.ukkera.pos.app.createRouteCheckpointLock

/**
 * Single-slot state machine shared by Android SAF document pickers (#448).
 *
 * Guarantees:
 * - Only one picker request may be active at a time (`tryReserve` returns false while occupied).
 * - A definitive synchronous no-handler refusal (`ActivityNotFoundException` before any Activity
 *   starts) releases that exact request so a subsequent import/export in the same process recovers.
 * - Any ambiguous failure keeps the exact request as an isolated tombstone so a retired Activity's
 *   late result can never satisfy a different request.
 */
public class LocalDocumentPickerSlot<T : Any> {
    private val lock = createRouteCheckpointLock()
    private var current: T? = null

    public fun current(): T? = lock.withLock { current }

    public fun tryReserve(request: T): Boolean = lock.withLock {
        if (current != null) return@withLock false
        current = request
        true
    }

    public fun releaseDefinitiveNoHandler(request: T): Boolean = lock.withLock {
        if (current !== request) return@withLock false
        current = null
        true
    }

    public fun releaseCompleted(request: T): Boolean = lock.withLock {
        if (current !== request) return@withLock false
        current = null
        true
    }
}
