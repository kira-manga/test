package com.ukkera.pos.app.files

import com.ukkera.pos.app.LocalPurchasingDocumentFileDestination
import com.ukkera.pos.app.LocalPurchasingDocumentFileIoResult
import com.ukkera.pos.app.LocalPurchasingDocumentFileProblem
import com.ukkera.pos.app.MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES
import com.ukkera.pos.app.localPurchasingDocumentMediaMatches
import com.ukkera.pos.app.validLocalPurchasingDocumentFileName
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class LocalPurchasingDocumentFailure(
    val problem: LocalPurchasingDocumentFileProblem,
) : Exception(problem.name)

internal fun purchasingDocumentFailure(problem: LocalPurchasingDocumentFileProblem): Nothing =
    throw LocalPurchasingDocumentFailure(problem)

internal fun purchasingDocumentUnavailable(
    problem: LocalPurchasingDocumentFileProblem,
): LocalPurchasingDocumentFileIoResult = LocalPurchasingDocumentFileIoResult.Unavailable(problem)

internal fun safePurchasingDocumentCurrent(current: () -> Boolean): Boolean =
    try { current() } catch (_: Exception) { false }

internal fun mimeForPurchasingDocumentMedia(media: PurchasingEvidenceMediaV1): String = when (media) {
    PurchasingEvidenceMediaV1.JPEG -> "image/jpeg"
    PurchasingEvidenceMediaV1.PNG -> "image/png"
    PurchasingEvidenceMediaV1.PDF -> "application/pdf"
}

internal fun purchasingDocumentMediaForMime(mime: String?): PurchasingEvidenceMediaV1? = when (mime) {
    "image/jpeg" -> PurchasingEvidenceMediaV1.JPEG
    "image/png" -> PurchasingEvidenceMediaV1.PNG
    "application/pdf" -> PurchasingEvidenceMediaV1.PDF
    else -> null
}

internal fun purchasingDocumentMediaForExtension(fileName: String): PurchasingEvidenceMediaV1? =
    when (fileName.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> PurchasingEvidenceMediaV1.JPEG
        "png" -> PurchasingEvidenceMediaV1.PNG
        "pdf" -> PurchasingEvidenceMediaV1.PDF
        else -> null
    }

/** Strict single-segment filename validation across Desktop, Android, and iOS. */
internal fun validStrictPurchasingDocumentFileName(value: String): Boolean =
    validLocalPurchasingDocumentFileName(value) &&
        value != "." &&
        value != ".." &&
        '/' !in value &&
        '\\' !in value

internal fun validatePurchasingDocumentSize(size: Long): LocalPurchasingDocumentFileProblem? = when {
    size <= 0L -> LocalPurchasingDocumentFileProblem.EMPTY_FILE
    size > MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES.toLong() -> LocalPurchasingDocumentFileProblem.TOO_LARGE
    else -> null
}

/**
 * Shared mutex-serialized, copy-and-zeroize destination state machine for purchasing document
 * export across Desktop, Android, and iOS. Subclasses implement only genuine OS file operations.
 */
internal abstract class LocalPurchasingDocumentDestinationBase(
    protected val media: PurchasingEvidenceMediaV1,
    private val ioDispatcher: CoroutineDispatcher,
) : LocalPurchasingDocumentFileDestination {
    private val mutex = Mutex()
    private var expected: ByteArray? = null
    private var attempted = false
    private var finalized = false
    private var abortResult: LocalPurchasingDocumentFileIoResult? = null
    protected var writeCurrent: (() -> Boolean)? = null
        private set

    protected open suspend fun preWriteAdmission(
        bytes: ByteArray,
        isCurrent: () -> Boolean,
    ): LocalPurchasingDocumentFileProblem? = null

    protected abstract suspend fun writeNativeLocked(original: ByteArray, isCurrent: () -> Boolean)

    protected abstract suspend fun closeAndVerifyNativeLocked(expected: ByteArray)

    /**
     * Releases any native file handle/scope and deletes any partially created output.
     * Returns true iff native cleanup is fully confirmed.
     */
    protected abstract fun abortNativeLocked(): Boolean

    protected abstract fun mapNativeProblem(failure: Exception): LocalPurchasingDocumentFileProblem

    protected open fun onFinalizedLocked() {}

    protected open fun onAbortSettledLocked(confirmed: Boolean) {}

    override suspend fun write(
        bytes: ByteArray,
        isCurrent: () -> Boolean,
    ): LocalPurchasingDocumentFileIoResult {
        val sizeProblem = validatePurchasingDocumentSize(bytes.size.toLong())
        var owned: ByteArray? = if (sizeProblem == null) bytes.copyOf() else null
        return try {
            var earlyProblem = sizeProblem
            if (earlyProblem == null) {
                earlyProblem = try {
                    preWriteAdmission(checkNotNull(owned), isCurrent)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    mapNativeProblem(failure)
                }
            }
            withContext(ioDispatcher) {
                mutex.withLock {
                    if (attempted || finalized || abortResult != null) {
                        return@withLock purchasingDocumentUnavailable(LocalPurchasingDocumentFileProblem.ALREADY_USED)
                    }
                    attempted = true
                    writeCurrent = isCurrent
                    try {
                        if (earlyProblem != null) purchasingDocumentFailure(earlyProblem)
                        val original = checkNotNull(owned)
                        if (!localPurchasingDocumentMediaMatches(media, original)) {
                            purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.UNSUPPORTED_MEDIA)
                        }
                        writeNativeLocked(original, isCurrent)
                        expected = original
                        owned = null
                        LocalPurchasingDocumentFileIoResult.Succeeded
                    } catch (failure: Exception) {
                        failureAfterCleanupLocked(failure)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            abort()
            throw cancelled
        } catch (failure: Exception) {
            purchasingDocumentUnavailable(mapNativeProblem(failure))
        } finally {
            owned?.fill(0)
        }
    }

    override suspend fun close(): LocalPurchasingDocumentFileIoResult = try {
        withContext(ioDispatcher) {
            mutex.withLock {
                val original = expected
                if (finalized || abortResult != null || original == null) {
                    return@withLock purchasingDocumentUnavailable(LocalPurchasingDocumentFileProblem.ALREADY_USED)
                }
                try {
                    closeAndVerifyNativeLocked(original)
                    original.fill(0)
                    expected = null
                    writeCurrent = null
                    finalized = true
                    onFinalizedLocked()
                    LocalPurchasingDocumentFileIoResult.Succeeded
                } catch (failure: Exception) {
                    failureAfterCleanupLocked(failure)
                }
            }
        }
    } catch (cancelled: CancellationException) {
        abort()
        throw cancelled
    }

    override suspend fun abort(): LocalPurchasingDocumentFileIoResult =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                if (finalized) {
                    purchasingDocumentUnavailable(LocalPurchasingDocumentFileProblem.ALREADY_USED)
                } else {
                    abortResult?.takeIf { it == LocalPurchasingDocumentFileIoResult.Succeeded }
                        ?: performAbortLocked()
                }
            }
        }

    private fun failureAfterCleanupLocked(failure: Exception): LocalPurchasingDocumentFileIoResult {
        val cleanup = try {
            performAbortLocked()
        } catch (_: Exception) {
            onAbortSettledLocked(confirmed = false)
            purchasingDocumentUnavailable(LocalPurchasingDocumentFileProblem.CLEANUP_FAILED)
        }
        if (failure is CancellationException) throw failure
        return (cleanup as? LocalPurchasingDocumentFileIoResult.Unavailable)
            ?: purchasingDocumentUnavailable(mapNativeProblem(failure))
    }

    private fun performAbortLocked(): LocalPurchasingDocumentFileIoResult {
        expected?.fill(0)
        expected = null
        writeCurrent = null
        val confirmed = abortNativeLocked()
        onAbortSettledLocked(confirmed)
        return (
            if (confirmed) LocalPurchasingDocumentFileIoResult.Succeeded
            else purchasingDocumentUnavailable(LocalPurchasingDocumentFileProblem.CLEANUP_FAILED)
            ).also { abortResult = it }
    }
}
