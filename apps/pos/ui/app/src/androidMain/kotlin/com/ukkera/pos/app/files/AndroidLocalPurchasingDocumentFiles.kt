package com.ukkera.pos.app.files

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.ukkera.pos.app.LocalNativePurchasingDocumentFiles
import com.ukkera.pos.app.LocalPurchasingDocumentFileDestination
import com.ukkera.pos.app.LocalPurchasingDocumentFileDestinationSelection
import com.ukkera.pos.app.LocalPurchasingDocumentFileIoResult
import com.ukkera.pos.app.LocalPurchasingDocumentFileProblem
import com.ukkera.pos.app.LocalPurchasingDocumentFileSelection
import com.ukkera.pos.app.LocalPurchasingDocumentNativeCleanup
import com.ukkera.pos.app.MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES
import com.ukkera.pos.app.localPurchasingDocumentMediaMatches
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** API24+ Storage Access Framework. No persisted URI grant, private file cache or media rewrite. */
class AndroidLocalPurchasingDocumentFiles(context: Context) : LocalNativePurchasingDocumentFiles {
    private val application = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val host = AtomicReference<Host?>(null)
    // A cancelled OS request stays outstanding until its actual result; a new request cannot
    // mistake a late result (including an Activity recreation result) for a new user's choice.
    private val pending = LocalDocumentPickerSlot<Request>()

    private class Host(val activity: Activity, val launch: (Intent) -> Unit, val invalidated: () -> Unit) {
        val alive = AtomicBoolean(true)
        val resumed = AtomicBoolean(false)
        var screenOff: BroadcastReceiver? = null
    }
    private class Request(val host: Host, val output: Boolean, val current: () -> Boolean,
        val continuation: CancellableContinuation<NativeChoice>,
        val cleanupLease: LocalPurchasingDocumentNativeCleanup.Lease) {
        val cleanupStarted = AtomicBoolean(false)
        val resultHandled = AtomicBoolean(false)
        val cleanupMutex = Mutex()
        var cleanupConfirmed = false
        var launched = false
        var outstanding = true
        var result: NativeChoice? = null
    }
    private sealed interface NativeChoice {
        class File(val uri: Uri) : NativeChoice
        data object Cancelled : NativeChoice
        class Unavailable(val problem: LocalPurchasingDocumentFileProblem) : NativeChoice
    }

    /** Only the registered native Activity-result owner supplies launch and result callbacks. */
    fun bind(activity: Activity, launch: (Intent) -> Unit, onInvalidated: () -> Unit): Binding {
        check(Looper.myLooper() == Looper.getMainLooper() && activity.applicationContext === application)
        val captured = Host(activity, launch, onInvalidated)
        host.getAndSet(captured)?.let { end(it) }
        captured.screenOff = AndroidSafPickerSupport.registerScreenOffReceiver(application) {
            // Cancel any in-flight SAF picker fail-closed; only notify session invalidation
            // when a SAF picker request was actually active (routine screen-off / backgrounding
            // is governed by UkkeraRuntime's background grace window).
            end(captured, notifyInvalidated = hasPendingRequestFor(captured))
        }
        return Binding(
            resume = {
                if (captured.alive.get() && AndroidSafPickerSupport.isDeviceUnlocked(application)) {
                    captured.resumed.set(true)
                    pending.current()?.takeIf { it.host === captured }?.let { deliver(it) }
                } else {
                    end(captured, notifyInvalidated = hasPendingRequestFor(captured))
                }
            },
            pause = { captured.resumed.set(false) },
            pickerStop = {
                val request = pending.current()
                captured.resumed.set(false)
                captured.alive.get() && host.get() === captured && request != null && request.host === captured &&
                    request.launched && request.outstanding && request.continuation.isActive &&
                    safePurchasingDocumentCurrent(request.current) &&
                    AndroidSafPickerSupport.isDeviceUnlocked(application) &&
                    !activity.isFinishing && !activity.isDestroyed && !activity.isChangingConfigurations
            },
            detachBackground = { end(captured, notifyInvalidated = false) },
            retire = { end(captured, notifyInvalidated = true) },
            alive = { captured.alive.get() && host.get() === captured },
        )
    }

    class Binding internal constructor(
        private val resume: () -> Unit,
        private val pause: () -> Unit,
        private val pickerStop: () -> Boolean,
        private val detachBackground: () -> Unit,
        private val retire: () -> Unit,
        private val alive: () -> Boolean = { true },
    ) : AutoCloseable {
        val isAlive: Boolean get() = alive()
        fun onResume() = resume()
        fun onPause() = pause()
        fun stopForPicker(): Boolean = pickerStop()
        /**
         * Detaches this Activity's SAF host on routine backgrounding (`onUserLeaveHint` / `onStop`)
         * and cancels any in-flight SAF picker continuation fail-closed (`ACCESS_CHANGED`) without
         * invoking `onInvalidated` (so `UkkeraRuntime.pauseForBackground` remains the sole owner
         * of the background grace window). Stale SAF picker results can never be accepted after detach.
         */
        fun detachForBackground() = detachBackground()
        fun onUserLeaving() = retire()
        override fun close() = retire()
    }

    /** Called by the same real registered launcher, including rejected late/recreated results. */
    fun onActivityResult(activity: Activity, resultCode: Int, data: Intent?) {
        check(Looper.myLooper() == Looper.getMainLooper())
        val request = pending.current() ?: return
        request.outstanding = false
        request.result = when {
            resultCode == Activity.RESULT_CANCELED -> NativeChoice.Cancelled
            resultCode != Activity.RESULT_OK || data?.data == null -> NativeChoice.Unavailable(LocalPurchasingDocumentFileProblem.IO_FAILED)
            else -> NativeChoice.File(checkNotNull(data.data))
        }
        if (request.host.activity !== activity) end(request.host)
        deliver(request)
    }

    override val bound: Boolean get() = !nativeCleanup.hasUnconfirmed && Build.VERSION.SDK_INT >= 24 && host.get()?.let(::hostCurrent) == true

    override val nativeCleanup = LocalPurchasingDocumentNativeCleanup()

    override suspend fun importOriginal(isCurrent: () -> Boolean): LocalPurchasingDocumentFileSelection =
        nativeCleanup.during(this) { importNativeOriginal(isCurrent) }

    private suspend fun importNativeOriginal(isCurrent: () -> Boolean): LocalPurchasingDocumentFileSelection {
        if (nativeCleanup.hasUnconfirmed) return LocalPurchasingDocumentFileSelection.Unavailable(LocalPurchasingDocumentFileProblem.CLEANUP_FAILED)
        val captured = host.get() ?: return LocalPurchasingDocumentFileSelection.Unavailable(LocalPurchasingDocumentFileProblem.NOT_BOUND)
        val choice = choose(captured, output = false, isCurrent, Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png", "application/pdf"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
        when (choice) {
            NativeChoice.Cancelled -> return LocalPurchasingDocumentFileSelection.Cancelled
            is NativeChoice.Unavailable -> return LocalPurchasingDocumentFileSelection.Unavailable(choice.problem)
            is NativeChoice.File -> Unit
        }
        var selected: LocalPurchasingDocumentFileSelection.Selected? = null
        return try {
            withContext(Dispatchers.IO) {
                val check = { requireCurrent(captured, isCurrent) }
                check(); requireDocumentUri(choice.uri)
                check()
                val media = purchasingDocumentMediaForMime(application.contentResolver.getType(choice.uri))
                    ?: purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.UNSUPPORTED_MEDIA)
                check()
                var name: String? = null
                var advertised: Long? = null
                application.contentResolver.query(choice.uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null, null, null)?.let { cursor -> useNativeRead(cursor, ::retainCleanupFailure) { cursor ->
                    check()
                    if (!cursor.moveToFirst() || cursor.count != 1) purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.IO_FAILED)
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) advertised = cursor.getLong(sizeIndex).takeIf { it >= 0 }
                } } ?: purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.IO_FAILED)
                val originalName = name?.takeIf(::validStrictPurchasingDocumentFileName)
                    ?: purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.INVALID_FILE_NAME)
                if (advertised != null && checkNotNull(advertised) > MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES)
                    purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.TOO_LARGE)
                check()
                val descriptor = application.contentResolver.openFileDescriptor(choice.uri, "r")
                    ?: purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.IO_FAILED)
                var bytes: ByteArray? = null
                try {
                    val stream = try { ParcelFileDescriptor.AutoCloseInputStream(descriptor) }
                    catch (failure: Exception) {
                        try { descriptor.close() } catch (_: Exception) { retainCleanupFailure(descriptor) }
                        throw failure
                    }
                    useNativeRead(stream, ::retainCleanupFailure) { stream ->
                        bytes = readBoundedDocument(stream, check)
                    }
                    val original = checkNotNull(bytes)
                    check()
                    if (advertised != null && advertised != original.size.toLong()) purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.IO_FAILED)
                    if (!localPurchasingDocumentMediaMatches(media, original)) purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.UNSUPPORTED_MEDIA)
                    LocalPurchasingDocumentFileSelection.Selected(original, originalName, media).also { selected = it }
                } finally { bytes?.fill(0) }
            }.also {
                if (!hostCurrent(captured) || !safePurchasingDocumentCurrent(isCurrent)) {
                    selected?.destroy()
                    purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED)
                }
            }
        } catch (cancelled: CancellationException) { selected?.destroy(); throw cancelled }
        catch (failure: Exception) { selected?.destroy(); LocalPurchasingDocumentFileSelection.Unavailable(androidDocumentProblem(failure)) }
    }

    override suspend fun chooseDestination(originalFileName: String, media: PurchasingEvidenceMediaV1,
        isCurrent: () -> Boolean): LocalPurchasingDocumentFileDestinationSelection =
        nativeCleanup.during(this) { chooseNativeDestination(originalFileName, media, isCurrent) }

    private suspend fun chooseNativeDestination(originalFileName: String, media: PurchasingEvidenceMediaV1,
        isCurrent: () -> Boolean): LocalPurchasingDocumentFileDestinationSelection {
        if (!validStrictPurchasingDocumentFileName(originalFileName)) return LocalPurchasingDocumentFileDestinationSelection.Unavailable(LocalPurchasingDocumentFileProblem.INVALID_FILE_NAME)
        if (nativeCleanup.hasUnconfirmed) return LocalPurchasingDocumentFileDestinationSelection.Unavailable(LocalPurchasingDocumentFileProblem.CLEANUP_FAILED)
        val captured = host.get() ?: return LocalPurchasingDocumentFileDestinationSelection.Unavailable(LocalPurchasingDocumentFileProblem.NOT_BOUND)
        val choice = choose(captured, output = true, isCurrent, Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(mimeForPurchasingDocumentMedia(media)).putExtra(Intent.EXTRA_TITLE, originalFileName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
        return when (choice) {
            NativeChoice.Cancelled -> LocalPurchasingDocumentFileDestinationSelection.Cancelled
            is NativeChoice.Unavailable -> LocalPurchasingDocumentFileDestinationSelection.Unavailable(choice.problem)
            is NativeChoice.File -> {
                val destination = AndroidPurchasingDocumentDestination(application, choice.uri, media,
                    onCleanupFailure = ::retainCleanupFailure, onCleanupResolved = nativeCleanup::resolved) {
                    if (nativeCleanup.hasUnconfirmed) purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.CLEANUP_FAILED)
                    requireCurrent(captured, isCurrent)
                }
                try {
                    if (nativeCleanup.hasUnconfirmed) purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.CLEANUP_FAILED)
                    requireCurrent(captured, isCurrent); requireDocumentUri(choice.uri)
                    LocalPurchasingDocumentFileDestinationSelection.Chosen(destination)
                } catch (cancelled: CancellationException) {
                    withContext(NonCancellable) { destination.abort() }
                    throw cancelled
                } catch (failure: Exception) {
                    val aborted = destination.abort()
                    LocalPurchasingDocumentFileDestinationSelection.Unavailable(
                        (aborted as? LocalPurchasingDocumentFileIoResult.Unavailable)?.problem ?: androidDocumentProblem(failure))
                }
            }
        }
    }

    private suspend fun choose(captured: Host, output: Boolean, current: () -> Boolean, intent: Intent): NativeChoice {
        lateinit var request: Request
        val result = suspendCancellableCoroutine { continuation ->
            request = Request(captured, output, current, continuation, nativeCleanup.retain(this))
            continuation.invokeOnCancellation { main.post {
                if (!request.outstanding) {
                    pending.releaseCompleted(request)
                    discardOutput(request, request.result)
                }
                // A launched Activity result remains owned even though this wait ended.
            } }
            val posted = main.post {
                val refusal = when {
                    !continuation.isActive -> LocalPurchasingDocumentFileProblem.ACCESS_CHANGED
                    !hostCurrent(captured) -> LocalPurchasingDocumentFileProblem.NOT_BOUND
                    !safePurchasingDocumentCurrent(current) -> LocalPurchasingDocumentFileProblem.ACCESS_CHANGED
                    !pending.tryReserve(request) -> LocalPurchasingDocumentFileProblem.BUSY
                    else -> null
                }
                if (refusal != null) {
                    request.cleanupLease.completed() // No OS request was launched.
                    if (continuation.isActive) continuation.resume(NativeChoice.Unavailable(refusal))
                } else try {
                    request.launched = true
                    captured.launch(intent)
                } catch (failure: android.content.ActivityNotFoundException) {
                    // Definitive synchronous no-handler refusal before any Activity started:
                    // no result can arrive, so release the request slot and cleanup lease.
                    request.launched = false
                    request.outstanding = false
                    pending.releaseDefinitiveNoHandler(request)
                    request.cleanupLease.completed()
                    if (continuation.isActive) continuation.resume(NativeChoice.Unavailable(androidDocumentProblem(failure)))
                } catch (failure: Exception) {
                    // A throwing launch is not proof that a partially launched request ended.
                    // Retain the exact request, including a possible late Activity result.
                    retainCleanupFailure(request)
                    if (continuation.isActive) continuation.resume(NativeChoice.Unavailable(androidDocumentProblem(failure)))
                }
            }
            if (!posted) {
                request.cleanupLease.completed() // Rejected before any native launch.
                if (continuation.isActive) continuation.resume(NativeChoice.Unavailable(LocalPurchasingDocumentFileProblem.NOT_BOUND))
            }
        }
        // Result delivery was claimed. The encompassing native-call lease bridges into
        // source I/O or the returned destination; abandoned delivery settles separately.
        nativeCleanup.resolved(request)
        request.cleanupLease.completed()
        return result
    }

    private fun deliver(request: Request) {
        val result = request.result ?: return
        val live = request.host.alive.get() && host.get() === request.host && safePurchasingDocumentCurrent(request.current)
        if (live && request.continuation.isActive && !request.host.resumed.get()) return
        if (!request.resultHandled.compareAndSet(false, true)) return
        pending.releaseCompleted(request)
        if (!live || !request.continuation.isActive || !hostCurrent(request.host)) {
            if (request.output && result is NativeChoice.File && request.continuation.isActive) {
                discardOutput(request, result) { confirmed ->
                    if (request.continuation.isActive) request.continuation.resume(NativeChoice.Unavailable(
                        if (confirmed) LocalPurchasingDocumentFileProblem.ACCESS_CHANGED else LocalPurchasingDocumentFileProblem.CLEANUP_FAILED))
                }
            } else {
                discardOutput(request, result)
                if (request.continuation.isActive) request.continuation.resume(NativeChoice.Unavailable(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED))
            }
            return
        }
        request.continuation.resume(result, onCancellation = { _, abandoned, _ -> discardOutput(request, abandoned) })
    }

    private fun hasPendingRequestFor(captured: Host): Boolean =
        pending.current()?.let { it.host === captured && (it.launched || it.outstanding || it.continuation.isActive) } == true

    private fun end(captured: Host, notifyInvalidated: Boolean = true) {
        if (!captured.alive.compareAndSet(true, false)) return
        captured.resumed.set(false)
        host.compareAndSet(captured, null)
        AndroidSafPickerSupport.unregisterScreenOffReceiver(application, captured.screenOff)
        captured.screenOff = null
        pending.current()?.takeIf { it.host === captured }?.let { request ->
            if (!request.outstanding) deliver(request)
            else if (request.continuation.isActive) request.continuation.resume(NativeChoice.Unavailable(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED))
        }
        if (notifyInvalidated) captured.invalidated()
    }

    private fun discardOutput(request: Request, choice: NativeChoice?, onComplete: ((Boolean) -> Unit)? = null) {
        if (!request.output || choice !is NativeChoice.File) {
            nativeCleanup.resolved(request)
            request.cleanupLease.completed()
            onComplete?.invoke(true)
            return
        }
        if (!request.cleanupStarted.compareAndSet(false, true)) { onComplete?.invoke(false); return }
        cleanup.launch {
            val confirmed = cleanDiscardedOutput(request, choice.uri)
            request.cleanupLease.completed()
            if (onComplete != null) main.post { onComplete(confirmed) }
        }
    }

    /** Exact abandoned output only. Never retries a consumed descriptor or reads data. */
    private suspend fun cleanDiscardedOutput(request: Request, uri: Uri): Boolean =
        withContext(NonCancellable + Dispatchers.IO) {
            request.cleanupMutex.withLock {
                if (request.cleanupConfirmed) return@withLock true
                val confirmed = try { deleteDocument(application, uri) } catch (_: Exception) { false }
                if (confirmed) {
                    request.cleanupConfirmed = true
                    nativeCleanup.resolved(request)
                } else nativeCleanup.unconfirmed(request) { cleanDiscardedOutput(request, uri) }
                confirmed
            }
        }

    private fun retainCleanupFailure(holder: Any) {
        when (holder) {
            is LocalPurchasingDocumentFileDestination -> nativeCleanup.unconfirmed(holder) { holder.abort() }
            else -> nativeCleanup.unconfirmed(holder)
        }
    }

    private fun hostCurrent(captured: Host): Boolean = Build.VERSION.SDK_INT >= 24 && host.get() === captured &&
        captured.alive.get() && captured.resumed.get() && !captured.activity.isFinishing &&
        !captured.activity.isDestroyed && AndroidSafPickerSupport.isDeviceUnlocked(application)

    private fun requireCurrent(captured: Host, current: () -> Boolean) {
        if (!hostCurrent(captured) || !safePurchasingDocumentCurrent(current)) {
            purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED)
        }
    }

    private fun requireDocumentUri(uri: Uri) {
        if (!AndroidSafPickerSupport.isDocumentUri(application, uri)) {
            purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.PERMISSION_DENIED)
        }
    }
}

private class AndroidPurchasingDocumentDestination(
    private val context: Context,
    private val uri: Uri,
    media: PurchasingEvidenceMediaV1,
    private val onCleanupFailure: (Any) -> Unit,
    private val onCleanupResolved: (Any) -> Unit,
    private val ownerCurrent: () -> Unit,
) : LocalPurchasingDocumentDestinationBase(media, Dispatchers.IO) {
    private var output: ParcelFileDescriptor.AutoCloseOutputStream? = null
    private var deleted = false
    private var closeUnproved = false

    override suspend fun preWriteAdmission(
        bytes: ByteArray,
        isCurrent: () -> Boolean,
    ): LocalPurchasingDocumentFileProblem? {
        ownerCurrent()
        return if (safePurchasingDocumentCurrent(isCurrent)) null
        else LocalPurchasingDocumentFileProblem.ACCESS_CHANGED
    }

    override suspend fun writeNativeLocked(original: ByteArray, isCurrent: () -> Boolean) {
        requireCurrent()
        val descriptor = context.contentResolver.openFileDescriptor(uri, "rwt")
            ?: purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.IO_FAILED)
        output = try {
            ParcelFileDescriptor.AutoCloseOutputStream(descriptor)
        } catch (failure: Exception) {
            try { descriptor.close() } catch (_: Exception) { onCleanupFailure(descriptor) }
            throw failure
        }
        var offset = 0
        while (offset < original.size) {
            currentCoroutineContext().ensureActive()
            requireCurrent()
            val count = minOf(8192, original.size - offset)
            checkNotNull(output).write(original, offset, count)
            offset += count
        }
        requireCurrent()
    }

    override suspend fun closeAndVerifyNativeLocked(expected: ByteArray) {
        requireCurrent()
        checkNotNull(output).flush()
        try {
            checkNotNull(output).close()
            output = null
        } catch (_: Exception) {
            closeUnproved = true
            purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.CLOSE_FAILED)
        }
        requireCurrent()
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.IO_FAILED)
        var actual: ByteArray? = null
        try {
            val stream = try {
                ParcelFileDescriptor.AutoCloseInputStream(descriptor)
            } catch (failure: Exception) {
                try { descriptor.close() } catch (_: Exception) { onCleanupFailure(descriptor) }
                throw failure
            }
            useNativeRead(stream, onCleanupFailure) { readStream ->
                actual = readBoundedDocument(readStream, ::requireCurrent)
            }
            requireCurrent()
            if (!checkNotNull(actual).contentEquals(expected)) {
                purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.OUTPUT_MISMATCH)
            }
        } finally {
            actual?.fill(0)
        }
    }

    private fun requireCurrent() {
        ownerCurrent()
        if (writeCurrent?.let(::safePurchasingDocumentCurrent) != true) {
            purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.ACCESS_CHANGED)
        }
    }

    /** Cleanup is allowed after session loss; this does not read/release any protected bytes. */
    override fun abortNativeLocked(): Boolean {
        var closed = !closeUnproved
        if (!closeUnproved) {
            try {
                output?.close()
                output = null
            } catch (_: Exception) {
                closeUnproved = true
                closed = false
            }
        }
        if (!deleted) deleted = deleteDocument(context, uri)
        return deleted && closed
    }

    override fun onAbortSettledLocked(confirmed: Boolean) {
        if (confirmed) onCleanupResolved(this) else onCleanupFailure(this)
    }

    override fun mapNativeProblem(failure: Exception): LocalPurchasingDocumentFileProblem =
        androidDocumentProblem(failure)

    override fun toString(): String = "AndroidPurchasingDocumentDestination([REDACTED])"
}

private suspend fun readBoundedDocument(stream: InputStream, checkCurrent: () -> Unit): ByteArray =
    AndroidSafPickerSupport.readBoundedStream(
        stream = stream,
        maximumBytes = MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES,
        checkCurrent = checkCurrent,
        onEmpty = { purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.EMPTY_FILE) },
        onTooLarge = { purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.TOO_LARGE) },
        onIoFailure = { purchasingDocumentFailure(LocalPurchasingDocumentFileProblem.IO_FAILED) },
    )

private fun deleteDocument(context: Context, uri: Uri): Boolean = try {
    AndroidSafPickerSupport.isDocumentUri(context, uri) && DocumentsContract.deleteDocument(context.contentResolver, uri)
} catch (_: Exception) { false }

private fun androidDocumentProblem(failure: Exception): LocalPurchasingDocumentFileProblem = when (failure) {
    is LocalPurchasingDocumentFailure -> failure.problem
    is SecurityException -> LocalPurchasingDocumentFileProblem.PERMISSION_DENIED
    else -> LocalPurchasingDocumentFileProblem.IO_FAILED
}

private inline fun <T : AutoCloseable, R> useNativeRead(
    value: T, crossinline unprovedClose: (Any) -> Unit, action: (T) -> R,
): R {
    val close = AutoCloseable {
        try { value.close() } catch (failure: Exception) {
            unprovedClose(value)
            throw failure
        }
    }
    return close.use { action(value) }
}
