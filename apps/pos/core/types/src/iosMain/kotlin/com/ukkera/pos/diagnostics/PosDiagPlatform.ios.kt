package com.ukkera.pos.diagnostics

import kotlin.concurrent.AtomicInt
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSLock
import platform.Foundation.NSLog
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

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

internal actual fun posDiagNowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

internal actual fun posDiagPlatformName(): String = "IOS"

internal actual fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent) {
    if (level == PosDiagLevel.TRACE || level == PosDiagLevel.DEBUG) return
    val lat = event.latencyMs?.let { " ${it}ms" }.orEmpty()
    val corr = if (event.correlationId.isNotEmpty()) " corr=${event.correlationId}" else ""
    val err = if (event.error.isNotEmpty()) " err=${event.error}" else ""
    val fields = if (event.fields.isNotEmpty()) " ${event.fields}" else ""
    val formatted = "[UkkeraPOS][${event.level}][${event.component}.${event.event}]$lat$corr ${event.message}$fields$err"
    // Pass zero C varargs to NSLog (bridged directly as NSString*) and escape '%' to avoid
    // Kotlin/Native ARM64 C-vararg char*-vs-NSString* mismatch under "%@" and format injection.
    NSLog(formatted.replace("%", "%%"))
}

private val iosDiagQueue = dispatch_queue_create("com.ukkera.pos.diagnostics", null)

@OptIn(ExperimentalForeignApi::class)
internal actual fun posDiagPostBatch(endpoint: String, token: String, payloadJson: ByteArray): Int {
    if (payloadJson.isEmpty()) return -1
    val url = NSURL.URLWithString(endpoint) ?: return -1
    val request = NSMutableURLRequest.requestWithURL(url).apply {
        setHTTPMethod("POST")
        setTimeoutInterval(8.0)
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
    val deadline = dispatch_time(DISPATCH_TIME_NOW, 10_000L * NSEC_PER_MSEC.toLong())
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

internal actual fun posDiagRunAsync(task: () -> Unit) {
    dispatch_async(iosDiagQueue) {
        runCatching(task)
    }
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
    val model = runCatching {
        NSProcessInfo.processInfo.operatingSystemVersionString
    }.getOrDefault("ios")
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .take(40)
    return PosDiagConfig(
        endpoint = endpoint,
        ingestToken = token,
        deviceId = "ios-$model",
        appVersion = version,
        platform = "IOS",
    )
}
