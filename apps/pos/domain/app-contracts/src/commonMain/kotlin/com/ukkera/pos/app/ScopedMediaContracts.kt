package com.ukkera.pos.app

import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/**
 * Scope key binding every cached UI media asset to one exact authenticated company/branch/actor
 * context (#40, #199). Media is never shared across actors, branches, or invalidated sessions.
 */
public data class ScopedMediaScope(
    public val companyId: DomainId,
    public val branchId: DomainId?,
    public val actorId: DomainId,
)

/** Optional UI thumbnail decoder bridge registered by `:ui:app` so contracts remain Compose-free. */
public object ScopedMediaThumbnailBridge {
    @Volatile
    public var decoder: ((ByteArray, String) -> Any?)? = null
}

/** Owned copy of a session-scoped UI media asset (#40, #199). Callers should wipe [bytes] when done. */
public class ScopedMediaAsset public constructor(
    public val mediaKey: String,
    public val mimeType: String,
    public val bytes: ByteArray,
    public val decodedThumbnailPayload: Any? = null,
) {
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

    public suspend fun loadFromGateway(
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
                val decoder = ScopedMediaThumbnailBridge.decoder
                if (decoder != null) {
                    val thumb = decoder(bytes, mimeType)
                    if (thumb == null) {
                        bytes.fill(0)
                        return null
                    }
                    thumb
                } else {
                    null
                }
            } else {
                null
            }
            return ScopedMediaAsset(mediaKey, mimeType, bytes, decodedThumbnailPayload = decodedThumbnail)
        }

        fun wipe() {
            owned?.fill(0)
            owned = null
        }
    }
}

/**
 * Route-only checkpoint persistence for cold-reopen restoration (#40, #199, RSC-052).
 * Stores ONLY an encoded checkpoint (route IDs/area and non-secret restore context);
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
