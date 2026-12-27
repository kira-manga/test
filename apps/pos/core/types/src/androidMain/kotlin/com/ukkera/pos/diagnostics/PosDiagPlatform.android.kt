package com.ukkera.pos.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

internal actual class PosDiagLock {
    private val monitor = Any()
    actual fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}

internal actual fun posDiagNowMillis(): Long = System.currentTimeMillis()

internal actual fun posDiagPlatformName(): String = "ANDROID"

internal actual fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent) {
    val lat = event.latencyMs?.let { " ${it}ms" }.orEmpty()
    val corr = if (event.correlationId.isNotEmpty()) " corr=${event.correlationId}" else ""
    val err = if (event.error.isNotEmpty()) " err=${event.error}" else ""
    val fields = if (event.fields.isNotEmpty()) " ${event.fields}" else ""
    val line = "[${event.component}.${event.event}]$lat$corr ${event.message}$fields$err"
    when (level) {
        PosDiagLevel.TRACE -> Log.v("UkkeraPOS", line)
        PosDiagLevel.DEBUG -> Log.d("UkkeraPOS", line)
        PosDiagLevel.INFO -> Log.i("UkkeraPOS", line)
        PosDiagLevel.WARN -> Log.w("UkkeraPOS", line)
        PosDiagLevel.ERROR, PosDiagLevel.FATAL -> Log.e("UkkeraPOS", line)
    }
}

internal actual fun posDiagPostBatch(endpoint: String, token: String, payloadJson: ByteArray): Int {
    val gzipped = ByteArrayOutputStream(payloadJson.size.coerceAtMost(32_768)).use { baos ->
        GZIPOutputStream(baos).use { gz -> gz.write(payloadJson) }
        baos.toByteArray()
    }
    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 5_000
        readTimeout = 8_000
        useCaches = false
        setRequestProperty("User-Agent", "UkkeraPOS-Diag/1.0")
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Content-Encoding", "gzip")
        setRequestProperty("X-Ukkera-Log-Token", token)
        setFixedLengthStreamingMode(gzipped.size)
    }
    return try {
        conn.outputStream.use { it.write(gzipped) }
        val code = conn.responseCode
        val contentType = conn.contentType
        val proxyErr = conn.getHeaderField("X-Oblien-Error-Status")
            ?: conn.getHeaderField("x-oblien-error-status")
        val body = if (code in 200..299) {
            runCatching {
                conn.inputStream?.use { input ->
                    val buf = ByteArray(1024)
                    var total = 0
                    while (total < buf.size) {
                        val n = input.read(buf, total, buf.size - total)
                        if (n <= 0) break
                        total += n
                    }
                    String(buf, 0, total, Charsets.UTF_8)
                }.orEmpty()
            }.getOrDefault("")
        } else {
            runCatching { conn.errorStream?.close() }
            ""
        }
        PosDiagDeliveryValidator.validate(code, contentType, proxyErr, body)
    } finally {
        conn.disconnect()
    }
}

private val androidDiagExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
    Thread(r, "ukkera-pos-diag").apply { isDaemon = true }
}

internal actual fun posDiagSchedulePeriodic(intervalMillis: Long, task: () -> Unit) {
    val period = intervalMillis.coerceAtLeast(1_000L)
    androidDiagExecutor.scheduleWithFixedDelay(
        { runCatching(task) },
        period,
        period,
        TimeUnit.MILLISECONDS,
    )
}

internal actual fun posDiagRunAsync(task: () -> Unit) {
    runCatching { androidDiagExecutor.execute { runCatching(task) } }
}

internal actual fun posDiagLoadDefaultConfig(): PosDiagConfig {
    val model = runCatching { "${Build.MANUFACTURER}-${Build.MODEL}-api${Build.VERSION.SDK_INT}" }
        .getOrDefault("android")
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .take(40)
    return PosDiagConfig(
        endpoint = PosDiagConfig.DEFAULT_ENDPOINT,
        ingestToken = "",
        deviceId = "android-$model",
        platform = "ANDROID",
    )
}

/** Loads optional build-time `assets/ukkera-pos-diag.properties` and configures [PosDiag] on Android. */
public object PosDiagAndroidBootstrap {
    public fun initialize(context: Context, appVersion: String? = null) {
        val props = Properties()
        runCatching {
            context.assets.open("ukkera-pos-diag.properties").use { props.load(it) }
        }
        val endpoint = props.getProperty("endpoint")?.takeIf { it.isNotBlank() } ?: PosDiagConfig.DEFAULT_ENDPOINT
        val token = props.getProperty("token")?.takeIf { it.isNotBlank() } ?: ""
        val resolvedVersion = appVersion?.takeIf { it.isNotBlank() } ?: runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.1.0-android"
        val installSuffix = runCatching {
            val prefs = context.getSharedPreferences("ukkera_pos_diag_meta", Context.MODE_PRIVATE)
            prefs.getString("install_id", null)?.takeIf { it.isNotBlank() } ?: run {
                val created = java.util.UUID.randomUUID().toString().take(8)
                prefs.edit().putString("install_id", created).apply()
                created
            }
        }.getOrNull()
        val model = "${Build.MANUFACTURER}-${Build.MODEL}-api${Build.VERSION.SDK_INT}"
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(32)
        val deviceId = if (installSuffix != null) "android-$model-$installSuffix" else "android-$model"
        PosDiag.configure(
            endpoint = endpoint,
            ingestToken = token,
            deviceId = deviceId,
            appVersion = resolvedVersion,
            platform = "ANDROID",
        )
    }
}
