package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppNavigator
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.security.InteractiveSessionFence
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import com.ukkera.pos.security.SessionFenceTicket
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scope key binding every cached UI media asset to one exact authenticated company/branch/actor
 * context (#40, #199). Media is never shared across actors, branches, or invalidated sessions.
 */
public data class ScopedMediaScope(
    public val companyId: DomainId,
    public val branchId: DomainId?,
    public val actorId: DomainId,
)

/** Owned copy of a session-scoped UI media asset (#40, #199). Callers should wipe [bytes] when done. */
public class ScopedMediaAsset internal constructor(
    public val mediaKey: String,
    public val mimeType: String,
    public val bytes: ByteArray,
    internal val decodedThumbnail: DecodedScopedMediaThumbnail?,
) {
    public constructor(
        mediaKey: String,
        mimeType: String,
        bytes: ByteArray,
    ) : this(mediaKey, mimeType, bytes, null)
    public fun wipe() {
        bytes.fill(0)
    }

    override fun toString(): String = "ScopedMediaAsset(mediaKey=$mediaKey, mimeType=$mimeType, bytes=[REDACTED:${bytes.size}])"
}

/** Authorized production media loader invoked only under an active authenticated session fence (#40, #199). */
public fun interface ScopedMediaLoader {
    public suspend fun load(scope: ScopedMediaScope, mediaKey: String): ScopedMediaAsset?
}

public const val PURCHASING_DOCUMENT_MEDIA_KEY_PREFIX: String = "purchasing-document:"

public fun purchasingDocumentMediaKey(documentId: DomainId): String =
    "$PURCHASING_DOCUMENT_MEDIA_KEY_PREFIX${documentId.value}"

public fun parsePurchasingDocumentMediaKey(mediaKey: String): DomainId? {
    if (!mediaKey.startsWith(PURCHASING_DOCUMENT_MEDIA_KEY_PREFIX)) return null
    val raw = mediaKey.removePrefix(PURCHASING_DOCUMENT_MEDIA_KEY_PREFIX)
    return try { DomainId(raw) } catch (_: IllegalArgumentException) { null }
}

/**
 * Concrete production [ScopedMediaLoader] wired across Desktop, Android, and iOS app composition (#40, #199).
 * Fetches authorized purchasing-document media bytes from the live authenticated [LocalWorkflowGateway]
 * through a bounded in-memory [LocalPurchasingDocumentFiles] capture, verifies the media signature,
 * and wipes all intermediate buffers on completion, cancellation, or session change.
 */
public class PurchasingDocumentScopedMediaLoader : ScopedMediaLoader {
    override suspend fun load(scope: ScopedMediaScope, mediaKey: String): ScopedMediaAsset? = null

    internal suspend fun loadFromGateway(
        gateway: LocalWorkflowGateway,
        scope: ScopedMediaScope,
        mediaKey: String,
        isCurrent: () -> Boolean,
    ): ScopedMediaAsset? {
        if (!isCurrent()) return null
        val documentId = parsePurchasingDocumentMediaKey(mediaKey) ?: return null
        val capture = InMemoryScopedMediaCaptureFiles(isCurrent)
        return try {
            val result = gateway.downloadPurchasingDocument(documentId, capture, isCurrent)
            if (result !is LocalPurchasingDocumentDownloadResult.Saved || result.documentId != documentId || !isCurrent()) {
                return null
            }
            withContext(Dispatchers.Default) { capture.detachAsset(mediaKey) }
        } finally {
            capture.wipe()
        }
    }

    private class InMemoryScopedMediaCaptureFiles(
        private val isSessionCurrent: () -> Boolean,
    ) : LocalPurchasingDocumentFiles {
        override val bound: Boolean = true
        private var destination: InMemoryScopedMediaDestination? = null

        override suspend fun importOriginal(isCurrent: () -> Boolean): LocalPurchasingDocumentFileSelection =
            LocalPurchasingDocumentFileSelection.Unavailable(LocalPurchasingDocumentFileProblem.NOT_BOUND)

        override suspend fun chooseDestination(
            originalFileName: String,
            media: PurchasingEvidenceMediaV1,
            isCurrent: () -> Boolean,
        ): LocalPurchasingDocumentFileDestinationSelection {
            if (!isSessionCurrent() || !isCurrent()) {
                return LocalPurchasingDocumentFileDestinationSelection.Unavailable(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED)
            }
            if (destination != null) {
                return LocalPurchasingDocumentFileDestinationSelection.Unavailable(LocalPurchasingDocumentFileProblem.BUSY)
            }
            val created = InMemoryScopedMediaDestination(media, isSessionCurrent)
            destination = created
            return LocalPurchasingDocumentFileDestinationSelection.Chosen(created)
        }

        fun detachAsset(mediaKey: String): ScopedMediaAsset? = destination?.detachAsset(mediaKey)

        fun wipe() {
            destination?.wipe()
            destination = null
        }
    }

    private class InMemoryScopedMediaDestination(
        private val media: PurchasingEvidenceMediaV1,
        private val isSessionCurrent: () -> Boolean,
    ) : LocalPurchasingDocumentFileDestination {
        private var owned: ByteArray? = null
        private var closed: Boolean = false
        private var aborted: Boolean = false

        override suspend fun write(bytes: ByteArray, isCurrent: () -> Boolean): LocalPurchasingDocumentFileIoResult {
            if (closed || aborted || owned != null) {
                return LocalPurchasingDocumentFileIoResult.Unavailable(LocalPurchasingDocumentFileProblem.ALREADY_USED)
            }
            if (!isSessionCurrent() || !isCurrent()) {
                return LocalPurchasingDocumentFileIoResult.Unavailable(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED)
            }
            if (bytes.isEmpty()) {
                return LocalPurchasingDocumentFileIoResult.Unavailable(LocalPurchasingDocumentFileProblem.EMPTY_FILE)
            }
            if (bytes.size > MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES) {
                return LocalPurchasingDocumentFileIoResult.Unavailable(LocalPurchasingDocumentFileProblem.TOO_LARGE)
            }
            val copy = bytes.copyOf()
            if (!localPurchasingDocumentMediaMatches(media, copy)) {
                copy.fill(0)
                return LocalPurchasingDocumentFileIoResult.Unavailable(LocalPurchasingDocumentFileProblem.UNSUPPORTED_MEDIA)
            }
            owned = copy
            return LocalPurchasingDocumentFileIoResult.Succeeded
        }

        override suspend fun close(): LocalPurchasingDocumentFileIoResult {
            if (aborted) return LocalPurchasingDocumentFileIoResult.Unavailable(LocalPurchasingDocumentFileProblem.ALREADY_USED)
            if (!isSessionCurrent() || owned == null) {
                wipe()
                return LocalPurchasingDocumentFileIoResult.Unavailable(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED)
            }
            closed = true
            return LocalPurchasingDocumentFileIoResult.Succeeded
        }

        override suspend fun abort(): LocalPurchasingDocumentFileIoResult {
            aborted = true
            wipe()
            return LocalPurchasingDocumentFileIoResult.Succeeded
        }

        fun detachAsset(mediaKey: String): ScopedMediaAsset? {
            if (!closed || aborted) return null
            val bytes = owned ?: return null
            owned = null
            val mimeType = when (media) {
                PurchasingEvidenceMediaV1.JPEG -> "image/jpeg"
                PurchasingEvidenceMediaV1.PNG -> "image/png"
                PurchasingEvidenceMediaV1.PDF -> "application/pdf"
            }
            val decodedThumbnail = if (mimeType.startsWith("image/")) {
                val thumb = decodeBoundedScopedMediaThumbnail(bytes, mimeType)
                if (thumb == null) {
                    bytes.fill(0)
                    return null
                }
                thumb
            } else {
                null
            }
            return ScopedMediaAsset(mediaKey, mimeType, bytes, decodedThumbnail = decodedThumbnail)
        }

        fun wipe() {
            owned?.fill(0)
            owned = null
        }
    }
}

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

    private var activeScope: ScopedMediaScope? = null
    private val entries = LinkedHashMap<String, ScopedMediaEntry>()
    private var totalBytes: Int = 0
    private var wipedByteCountTotal: Long = 0L

    public val entryCount: Int get() = entries.size
    public val usedBytes: Int get() = totalBytes
    public val wipedBytesTotal: Long get() = wipedByteCountTotal

    /** Rebinds cache ownership to [scope], wiping all prior entries if scope changed. */
    public fun bind(scope: ScopedMediaScope): SessionFenceTicket {
        if (activeScope != scope) {
            wipeAllLocked()
            fence.invalidate()
            activeScope = scope
        }
        return fence.capture()
    }

    public fun put(
        ticket: SessionFenceTicket,
        scope: ScopedMediaScope,
        mediaKey: String,
        mimeType: String,
        payload: ByteArray,
    ): Boolean {
        if (!fence.isCurrent(ticket) || activeScope != scope) return false
        if (mediaKey.isBlank() || mediaKey.length > 256) return false
        if (mimeType !in ALLOWED_MIME_TYPES) return false
        if (payload.isEmpty() || payload.size > maxEntryBytes) return false

        removeEntry(mediaKey)
        while (entries.isNotEmpty() && (entries.size >= maxEntries || totalBytes + payload.size > maxBytes)) {
            val eldestKey = entries.keys.first()
            removeEntry(eldestKey)
        }
        val copy = payload.copyOf()
        entries[mediaKey] = ScopedMediaEntry(mediaKey, scope, mimeType, copy)
        totalBytes += copy.size
        return true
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
    ): ScopedMediaAsset? {
        if (!fence.isCurrent(ticket) || activeScope != scope) return null
        val entry = entries.remove(mediaKey) ?: return null
        if (entry.scope != scope) {
            entry.bytes.fill(0)
            totalBytes -= entry.bytes.size
            wipedByteCountTotal += entry.bytes.size
            return null
        }
        // Re-insert at tail for LRU ordering.
        entries[mediaKey] = entry
        return ScopedMediaAsset(entry.key, entry.mimeType, entry.bytes.copyOf())
    }

    /** Negative cleanup hook: wipes every cached buffer and invalidates the session fence. */
    internal fun evictAllOnSessionEnd(cleanup: LocalSessionCleanup) {
        cleanup.attempt {
            fence.invalidate()
            activeScope = null
            wipeAllLocked()
        }
    }

    public fun clearAndInvalidate() {
        fence.invalidate()
        activeScope = null
        wipeAllLocked()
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
 * Route-only checkpoint persistence for cold-reopen restoration (#40, #199, RSC-052).
 * Stores ONLY an encoded [AppNavigator.checkpoint] (route IDs/area and non-secret restore context);
 * never credentials, tokens, policy grants, drafts, or protected business payloads.
 * Loaded checkpoints are quarantined prior to authentication and cannot render protected screens
 * until fresh authentication and live Master revalidation succeed.
 */
public interface PrivateRouteCheckpointStore {
    /** Whether routine navigation-change checkpoint writes should offload off the UI main thread. */
    public val preferAsyncWrite: Boolean get() = false

    /** Returns the previously saved encoded checkpoint if present and readable, or null. */
    public fun read(): String?

    /** Persists a bounded, clean route-only checkpoint. */
    public fun write(encoded: String)

    /** Removes any stored checkpoint (e.g., sign-out, dirty/guarded state, or rejection). */
    public fun clear()
}

/** Default no-op store for tests and non-persisted training compositions. */
public object NoOpPrivateRouteCheckpointStore : PrivateRouteCheckpointStore {
    override fun read(): String? = null
    override fun write(encoded: String) = Unit
    override fun clear() = Unit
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
