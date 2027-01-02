package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppNavigator
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.security.InteractiveSessionFence
import com.ukkera.pos.security.SessionFenceTicket

internal val ScopedMediaAsset.decodedThumbnail: DecodedScopedMediaThumbnail?
    get() = decodedThumbnailPayload as? DecodedScopedMediaThumbnail

private data class ScopedMediaEntry(
    val key: String,
    val scope: ScopedMediaScope,
    val mimeType: String,
    val bytes: ByteArray,
)

/**
 * Bounded, session-fenced in-memory media cache for UI thumbnails/documents (#40, #199).
 *
 * - Every put/get requires a CURRENT [SessionFenceTicket] matching the active [ScopedMediaScope].
 * - Exceeding [maxEntries] or [maxBytes] evicts LRU entries and wipes evicted buffers in place.
 * - Switching actors/scopes or calling [evictAllOnSessionEnd] immediately wipes every byte array
 *   so logout, lock, timeout, or permission loss never retains another employee's media.
 */
public class ScopedSessionMediaCache(
    private val fence: InteractiveSessionFence,
    public val maxEntries: Int = 64,
    public val maxBytes: Int = 8 * 1024 * 1024,
    public val maxEntryBytes: Int = 2 * 1024 * 1024,
) {
    init {
        require(maxEntries in 1..1_024)
        require(maxBytes >= 1 && maxEntryBytes in 1..maxBytes)
    }

    private val lock = createRouteCheckpointLock()
    private var activeScope: ScopedMediaScope? = null
    private val entries = LinkedHashMap<String, ScopedMediaEntry>()
    private var totalBytes: Int = 0
    private var wipedByteCountTotal: Long = 0L

    public val entryCount: Int get() = lock.withLock { entries.size }
    public val usedBytes: Int get() = lock.withLock { totalBytes }
    public val wipedBytesTotal: Long get() = lock.withLock { wipedByteCountTotal }

    /** Rebinds cache ownership to [scope], wiping all prior entries if scope changed. */
    public fun bind(scope: ScopedMediaScope): SessionFenceTicket = lock.withLock {
        if (activeScope != scope) {
            wipeAllLocked()
            fence.invalidate()
            activeScope = scope
        }
        fence.capture()
    }

    public fun put(
        ticket: SessionFenceTicket,
        scope: ScopedMediaScope,
        mediaKey: String,
        mimeType: String,
        payload: ByteArray,
    ): Boolean = lock.withLock {
        if (!fence.isCurrent(ticket) || activeScope != scope) return@withLock false
        if (mediaKey.isBlank() || mediaKey.length > 256) return@withLock false
        if (mimeType !in ALLOWED_MIME_TYPES) return@withLock false
        if (payload.isEmpty() || payload.size > maxEntryBytes) return@withLock false

        removeEntry(mediaKey)
        while (entries.isNotEmpty() && (entries.size >= maxEntries || totalBytes + payload.size > maxBytes)) {
            val eldestKey = entries.keys.first()
            removeEntry(eldestKey)
        }
        val copy = payload.copyOf()
        entries[mediaKey] = ScopedMediaEntry(mediaKey, scope, mimeType, copy)
        totalBytes += copy.size
        true
    }

    public fun get(
        ticket: SessionFenceTicket,
        scope: ScopedMediaScope,
        mediaKey: String,
    ): ByteArray? = getAsset(ticket, scope, mediaKey)?.bytes

    public fun getAsset(
        ticket: SessionFenceTicket,
        scope: ScopedMediaScope,
        mediaKey: String,
    ): ScopedMediaAsset? = lock.withLock {
        if (!fence.isCurrent(ticket) || activeScope != scope) return@withLock null
        val entry = entries.remove(mediaKey) ?: return@withLock null
        if (entry.scope != scope) {
            entry.bytes.fill(0)
            totalBytes -= entry.bytes.size
            wipedByteCountTotal += entry.bytes.size
            return@withLock null
        }
        // Re-insert at tail for LRU ordering.
        entries[mediaKey] = entry
        ScopedMediaAsset(entry.key, entry.mimeType, entry.bytes.copyOf())
    }

    /** Negative cleanup hook: wipes every cached buffer and invalidates the session fence. */
    internal fun evictAllOnSessionEnd(cleanup: LocalSessionCleanup) {
        cleanup.attempt {
            lock.withLock {
                fence.invalidate()
                activeScope = null
                wipeAllLocked()
            }
        }
    }

    public fun clearAndInvalidate() {
        lock.withLock {
            fence.invalidate()
            activeScope = null
            wipeAllLocked()
        }
    }

    private fun removeEntry(key: String) {
        val removed = entries.remove(key) ?: return
        totalBytes -= removed.bytes.size
        wipedByteCountTotal += removed.bytes.size
        removed.bytes.fill(0)
    }

    private fun wipeAllLocked() {
        for (entry in entries.values) {
            wipedByteCountTotal += entry.bytes.size
            entry.bytes.fill(0)
        }
        entries.clear()
        totalBytes = 0
    }

    private companion object {
        val ALLOWED_MIME_TYPES = setOf("image/png", "image/jpeg", "image/webp", "application/pdf")
    }
}

/**
 * Coordinates private route restoration and scoped media lifecycle under one session owner (#40, #199).
 * Protected frames are NEVER rendered during unauthenticated/quarantined/blocked states, and live
 * per-route authorization must re-approve every restored route after authentication.
 */
public class PrivateNavigationSessionCoordinator(
    private val navigator: AppNavigator,
    private val mediaCache: ScopedSessionMediaCache,
) {
    /** True only when an authenticated workspace is active and no blocking leave guard hides it. */
    public val isProtectedFrameAllowed: Boolean
        get() {
            val s = navigator.state.value
            return s.attached && s.isWorkspace && s.selectedArea != AppArea.SESSION
        }

    /** Captures a route-only checkpoint only when clean inside an active non-session workspace. */
    public fun capturePrivateCheckpoint(): String? {
        val s = navigator.state.value
        if (!s.isWorkspace || s.selectedArea == AppArea.SESSION || s.guard != LeaveGuard.CLEAN ||
            s.rootHasDraft || s.confirmation != null || navigator.hasNonCleanGuard()) {
            return null
        }
        return navigator.checkpoint()
    }

    /** Quarantines an encoded checkpoint prior to authentication; renders zero protected frames. */
    public fun quarantineBeforeAuthentication(encoded: String): Boolean {
        if (navigator.state.value.isWorkspace) return false
        return navigator.quarantineRestore(encoded)
    }

    /**
     * Binds scoped media to the newly authenticated actor and restores quarantined routes ONLY
     * if every route passes live [authorize] and no active draft/guard exists.
     */
    public suspend fun restoreAfterAuthentication(
        scope: ScopedMediaScope,
        authorize: suspend (AppRoute) -> Boolean,
    ): Pair<SessionFenceTicket, Boolean> {
        val ticket = mediaCache.bind(scope)
        val restored = navigator.restoreAfterAuthentication(authorize)
        return ticket to restored
    }

    /** Atomic session teardown: invalidates fence, zeroes media cache, and clears quarantined state. */
    internal fun endSession(cleanup: LocalSessionCleanup) {
        mediaCache.evictAllOnSessionEnd(cleanup)
        cleanup.attempt {
            navigator.quarantineRestore("")
        }
    }
}
