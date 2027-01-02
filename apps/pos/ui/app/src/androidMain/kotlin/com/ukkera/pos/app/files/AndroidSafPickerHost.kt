package com.ukkera.pos.app.files

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Shared Storage Access Framework (SAF) host utilities used by both
 * [AndroidLocalPurchasingDocumentFiles] and `AndroidLocalSetupPairingDocuments`.
 */
public object AndroidSafPickerSupport {
    public fun registerScreenOffReceiver(
        application: Context,
        onScreenOff: () -> Unit,
    ): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) onScreenOff()
            }
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) {
            application.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            application.registerReceiver(receiver, filter)
        }
        return receiver
    }

    public fun unregisterScreenOffReceiver(application: Context, receiver: BroadcastReceiver?) {
        if (receiver == null) return
        try {
            application.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // Already detached.
        }
    }

    public fun isDeviceUnlocked(application: Context): Boolean =
        (application.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive == true &&
            (application.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceLocked == false

    public fun isDocumentUri(application: Context, uri: Uri): Boolean =
        uri.scheme == "content" && DocumentsContract.isDocumentUri(application, uri)

    public suspend fun readBoundedStream(
        stream: InputStream,
        maximumBytes: Int,
        checkCurrent: () -> Unit,
        onEmpty: () -> Nothing,
        onTooLarge: () -> Nothing,
        onIoFailure: () -> Nothing,
    ): ByteArray = withContext(Dispatchers.IO) {
        val cap = maximumBytes + 1
        var buffer = ByteArray(minOf(8192, cap).coerceAtLeast(1))
        val chunk = ByteArray(minOf(8192, cap).coerceAtLeast(1))
        try {
            var length = 0
            while (length < cap) {
                currentCoroutineContext().ensureActive()
                checkCurrent()
                val count = stream.read(chunk, 0, minOf(chunk.size, cap - length))
                if (count == -1) break
                if (count <= 0) onIoFailure()
                val required = length + count
                if (required > buffer.size) {
                    val nextCapacity = minOf(cap, maxOf(required, buffer.size * 2))
                    val grown = ByteArray(nextCapacity)
                    buffer.copyInto(grown, endIndex = length)
                    buffer.fill(0)
                    buffer = grown
                }
                chunk.copyInto(buffer, destinationOffset = length, endIndex = count)
                length = required
            }
            checkCurrent()
            if (length == 0) onEmpty()
            if (length > maximumBytes) onTooLarge()
            buffer.copyOf(length)
        } finally {
            chunk.fill(0)
            buffer.fill(0)
        }
    }

    public fun safeCurrent(current: () -> Boolean): Boolean =
        try { current() } catch (_: Exception) { false }
}
