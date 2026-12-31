package com.ukkera.pos.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import java.util.Properties
import java.util.UUID

internal actual fun posDiagPlatformName(): String = "ANDROID"

internal actual fun posDiagEmitLocal(level: PosDiagLevel, event: PosDiagEvent) {
    val line = posDiagFormatLocalBody(event)
    when (level) {
        PosDiagLevel.TRACE -> Log.v("UkkeraPOS", line)
        PosDiagLevel.DEBUG -> Log.d("UkkeraPOS", line)
        PosDiagLevel.INFO -> Log.i("UkkeraPOS", line)
        PosDiagLevel.WARN -> Log.w("UkkeraPOS", line)
        PosDiagLevel.ERROR, PosDiagLevel.FATAL -> Log.e("UkkeraPOS", line)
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
