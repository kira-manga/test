package com.ukkera.pos.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.TimeZone
import java.util.UUID

internal actual fun posDiagPlatformName(): String = "ANDROID"

/**
 * Small thread-safe bounded rolling file sink for synchronous pre-`SIGKILL` fatal diagnostics
 * under `filesDir/pos-diag/pos-diag-fatal.log` (max 256 KB with 1-file rotation and `fd.sync()`).
 * Safe no-op when [configure] has not been called yet (e.g. host unit tests).
 */
internal object PosDiagAndroidFatalFileSink {
    private const val MAX_FILE_BYTES: Long = 256L * 1024L
    private const val FILE_NAME: String = "pos-diag-fatal.log"
    private val writeLock = Any()
    private val utcFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    @Volatile
    private var logDir: File? = null

    fun configure(directory: File) {
        logDir = directory
    }

    fun appendLineSync(tsMs: Long, line: String) {
        val dir = logDir ?: return
        synchronized(writeLock) {
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val target = File(dir, FILE_NAME)
            var truncateTarget = false
            if (target.exists() && target.length() >= MAX_FILE_BYTES) {
                val rotated = File(dir, "$FILE_NAME.1")
                if (rotated.exists()) {
                    rotated.delete()
                }
                val moved = runCatching { target.renameTo(rotated) }.getOrDefault(false)
                if (!moved && target.length() >= MAX_FILE_BYTES * 2L) {
                    truncateTarget = true
                }
            }
            val ts = utcFormat.format(Date(tsMs))
            val record = "$ts $line"
            FileOutputStream(target, !truncateTarget).use { fos ->
                fos.write(record.toByteArray(StandardCharsets.UTF_8))
                fos.write('\n'.code)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
        }
    }
}

internal actual fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent) {
    val line = posDiagFormatLocalBody(event)
    when (level) {
        PosDiagLevel.TRACE -> Log.v("UkkeraPOS", line)
        PosDiagLevel.DEBUG -> Log.d("UkkeraPOS", line)
        PosDiagLevel.INFO -> Log.i("UkkeraPOS", line)
        PosDiagLevel.WARN -> Log.w("UkkeraPOS", line)
        PosDiagLevel.ERROR -> Log.e("UkkeraPOS", line)
        PosDiagLevel.FATAL -> {
            runCatching { Log.e("UkkeraPOS", line) }
            runCatching {
                PosDiagAndroidFatalFileSink.appendLineSync(event.tsMs, posDiagFormatLocalLine(event))
            }
        }
    }
}

internal actual fun posDiagLoadDefaultConfig(): PosDiagConfig {
    val rawModel = runCatching { "${Build.MANUFACTURER}-${Build.MODEL}-api${Build.VERSION.SDK_INT}" }
        .getOrDefault("android")
    val model = sanitizeDeviceToken(rawModel, maxLen = 40)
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
        runCatching {
            PosDiagAndroidFatalFileSink.configure(File(context.filesDir, "pos-diag"))
        }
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
                val created = UUID.randomUUID().toString().take(8)
                prefs.edit().putString("install_id", created).apply()
                created
            }
        }.getOrNull()
        val model = sanitizeDeviceToken("${Build.MANUFACTURER}-${Build.MODEL}-api${Build.VERSION.SDK_INT}", maxLen = 32)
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
