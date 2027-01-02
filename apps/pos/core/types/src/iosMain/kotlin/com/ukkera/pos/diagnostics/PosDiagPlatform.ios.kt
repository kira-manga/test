package com.ukkera.pos.diagnostics

import kotlin.concurrent.AtomicInt
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSLock
import platform.Foundation.NSLog
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.Foundation.stringWithContentsOfFile
import platform.darwin.DISPATCH_QUEUE_PRIORITY_HIGH
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time
import platform.posix.EINTR
import platform.posix.O_APPEND
import platform.posix.O_CREAT
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.mkdir
import platform.posix.open
import platform.posix.rename
import platform.posix.stat
import platform.posix.unlink
import platform.posix.usleep
import platform.posix.write

internal actual class PosDiagLock {
    private val lock = NSLock()
    actual fun <T> withLock(block: () -> T): T {
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }
}

internal actual fun posDiagPlatformName(): String = "IOS"

@OptIn(ExperimentalForeignApi::class)
internal object PosDiagIosFatalFileSink {
    private const val MAX_FILE_BYTES: Long = 256L * 1024L
    private const val FILE_NAME: String = "pos-diag-fatal.log"
    private val writeLock = NSLock()

    private fun resolveDir(): String? {
        val appSupport = (NSSearchPathForDirectoriesInDomains(
            NSApplicationSupportDirectory,
            NSUserDomainMask,
            true,
        ).firstOrNull() as? String)?.takeIf { it.isNotBlank() }
        val base = appSupport ?: NSTemporaryDirectory().takeIf { it.isNotBlank() } ?: return null
        val trimmed = base.trimEnd('/')
        mkdir(trimmed, 0x1C0u) // 0700
        val dir = "$trimmed/pos-diag"
        mkdir(dir, 0x1C0u) // 0700
        return dir
    }

    fun appendLineSync(tsMs: Long, line: String) {
        val dir = resolveDir() ?: return
        val target = "$dir/$FILE_NAME"
        val rotated = "$dir/$FILE_NAME.1"
        writeLock.lock()
        try {
            memScoped {
                val st = alloc<stat>()
                if (stat(target, st.ptr) == 0 && st.st_size >= MAX_FILE_BYTES) {
                    unlink(rotated)
                    rename(target, rotated)
                }
            }
            val fd = open(target, O_WRONLY or O_CREAT or O_APPEND, 0x180) // 0600
            if (fd < 0) return
            try {
                val bytes = "$tsMs $line\n".encodeToByteArray()
                bytes.usePinned { pinned ->
                    var offset = 0
                    while (offset < bytes.size) {
                        val written = write(fd, pinned.addressOf(offset), (bytes.size - offset).convert())
                        if (written < 0) {
                            if (errno == EINTR) continue
                            break
                        }
                        if (written == 0L) break
                        offset += written.toInt()
                    }
                }
                fsync(fd)
            } finally {
                close(fd)
            }
        } finally {
            writeLock.unlock()
        }
    }
}

internal actual fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent) {
    if (level == PosDiagLevel.TRACE || level == PosDiagLevel.DEBUG) return
    val formatted = posDiagFormatLocalLine(event)
    // Unconditionally emits synchronously via NSLog (including FATAL).
    // Pass zero C varargs to NSLog (bridged directly as NSString*) and escape '%' to avoid
    // Kotlin/Native ARM64 C-vararg char*-vs-NSString* mismatch under "%@" and format injection.
    NSLog(formatted.replace("%", "%%"))
    if (level == PosDiagLevel.FATAL) {
        runCatching { PosDiagIosFatalFileSink.appendLineSync(event.tsMs, formatted) }
    }
}

private val iosDiagQueue = dispatch_queue_create("com.ukkera.pos.diagnostics", null)

@OptIn(ExperimentalForeignApi::class)
internal actual fun posDiagPostBatch(
    endpoint: String,
    token: String,
    payloadJson: ByteArray,
    timeoutMillis: Long,
): Int {
    if (payloadJson.isEmpty()) return -1
    val boundedMs = timeoutMillis.coerceIn(100L, 30_000L)
    val url = NSURL.URLWithString(endpoint) ?: return -1
    val request = NSMutableURLRequest.requestWithURL(url).apply {
        setHTTPMethod("POST")
        setTimeoutInterval(boundedMs.toDouble() / 1000.0)
        setValue("UkkeraPOS-Diag/1.0", forHTTPHeaderField = "User-Agent")
        setValue("application/json; charset=utf-8", forHTTPHeaderField = "Content-Type")
        setValue(token, forHTTPHeaderField = "X-Ukkera-Log-Token")
        val body: NSData = payloadJson.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = payloadJson.size.toULong())
        }
        setHTTPBody(body)
    }
    val sem = dispatch_semaphore_create(0L) ?: return -1
    val statusCode = AtomicInt(-1)
    val task = NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
        if (error == null && response is NSHTTPURLResponse) {
            val code = response.statusCode.toInt()
            var contentType: String? = null
            var proxyErr: String? = null
            val headers = response.allHeaderFields
            for ((rawKey, rawVal) in headers) {
                val key = rawKey?.toString()?.lowercase() ?: continue
                val value = rawVal?.toString()
                if (key == "content-type") contentType = value
                if (key == "x-oblien-error-status") proxyErr = value
            }
            val bodyText = if (code in 200..299 && data != null) {
                runCatching {
                    NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()?.take(1024)
                }.getOrNull()
            } else {
                null
            }
            statusCode.value = PosDiagDeliveryValidator.validate(code, contentType, proxyErr, bodyText)
        }
        dispatch_semaphore_signal(sem)
    }
    task.resume()
    val deadline = dispatch_time(DISPATCH_TIME_NOW, (boundedMs + 250L) * NSEC_PER_MSEC.toLong())
    val timedOut = dispatch_semaphore_wait(sem, deadline) != 0L
    if (timedOut) {
        task.cancel()
    }
    return statusCode.value
}

private fun scheduleNextIosTick(intervalMillis: Long, task: () -> Unit) {
    val delayNs = intervalMillis.coerceAtLeast(1_000L) * NSEC_PER_MSEC.toLong()
    val whenTime = dispatch_time(DISPATCH_TIME_NOW, delayNs)
    dispatch_after(whenTime, iosDiagQueue) {
        runCatching(task)
        scheduleNextIosTick(intervalMillis, task)
    }
}

internal actual fun posDiagSchedulePeriodic(intervalMillis: Long, task: () -> Unit) {
    scheduleNextIosTick(intervalMillis, task)
}

internal actual fun posDiagRunAsync(task: () -> Unit): Boolean {
    dispatch_async(iosDiagQueue) {
        runCatching(task)
    }
    return true
}

internal actual fun posDiagRunBoundedSync(timeoutMillis: Long, task: () -> Int): Int {
    val boundedMs = timeoutMillis.coerceIn(50L, 15_000L)
    val sem = dispatch_semaphore_create(0L) ?: return runCatching(task).getOrDefault(-1)
    val result = AtomicInt(-408)
    dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH.toLong(), 0u)) {
        result.value = runCatching(task).getOrDefault(-1)
        dispatch_semaphore_signal(sem)
    }
    val deadline = dispatch_time(DISPATCH_TIME_NOW, boundedMs * NSEC_PER_MSEC.toLong())
    val timedOut = dispatch_semaphore_wait(sem, deadline) != 0L
    return if (timedOut) -408 else result.value
}

internal actual fun posDiagSleepBriefMillis(millis: Long) {
    usleep((millis.coerceIn(1L, 50L) * 1_000L).toUInt())
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun posDiagLoadDefaultConfig(): PosDiagConfig {
    val bundle = NSBundle.mainBundle
    val props = HashMap<String, String>()
    runCatching {
        val path = bundle.pathForResource("ukkera-pos-diag", ofType = "properties")
        if (path != null) {
            val content = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
            content?.lineSequence()?.forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isNotEmpty() && !line.startsWith("#")) {
                    val eq = line.indexOf('=')
                    if (eq > 0) {
                        props[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
                    }
                }
            }
        }
    }
    val env = NSProcessInfo.processInfo.environment
    val endpoint = (env["UKKERA_POS_DIAG_ENDPOINT"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: props["endpoint"]?.takeIf { it.isNotEmpty() }
        ?: (bundle.objectForInfoDictionaryKey("UkkeraPosDiagEndpoint") as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: PosDiagConfig.DEFAULT_ENDPOINT
    val token = (env["UKKERA_POS_DIAG_TOKEN"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: props["token"]?.takeIf { it.isNotEmpty() }
        ?: (bundle.objectForInfoDictionaryKey("UkkeraPosDiagToken") as? String)?.trim().orEmpty()
    val version = (bundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
        ?.trim()?.takeIf { it.isNotEmpty() }
        ?: "0.1.0-ios"
    val model = sanitizeDeviceToken(
        runCatching { NSProcessInfo.processInfo.operatingSystemVersionString }.getOrDefault("ios"),
        maxLen = 40,
    )
    return PosDiagConfig(
        endpoint = endpoint,
        ingestToken = token,
        deviceId = "ios-$model",
        appVersion = version,
        platform = "IOS",
    )
}
