package com.ukkera.pos.app.files

import kotlin.concurrent.Volatile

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
    @Volatile private var current: T? = null

    public fun current(): T? = current

    public fun tryReserve(request: T): Boolean {
        if (current != null) return false
        current = request
        return true
    }

    public fun releaseDefinitiveNoHandler(request: T): Boolean {
        if (current !== request) return false
        current = null
        return true
    }

    public fun releaseCompleted(request: T): Boolean {
        if (current !== request) return false
        current = null
        return true
    }
}
