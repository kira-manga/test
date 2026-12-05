package com.ukkera.pos.android

import android.content.Context
import com.ukkera.pos.app.PrivateRouteCheckpointStore
import com.ukkera.pos.app.navigation.AppNavigator
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

/**
 * Private Android no-backup route-only checkpoint store (#40, #199, RSC-052).
 * Uses [Context.getNoBackupFilesDir] so route checkpoints stay in app-private local storage,
 * never enter Android Auto Backup/cloud sync or unencrypted Activity Bundles, and fail closed.
 */
internal class AndroidPrivateRouteCheckpointStore(context: Context) : PrivateRouteCheckpointStore {
    private val gate = Any()
    private val directory = File(context.applicationContext.noBackupFilesDir, DIR_NAME)
    private val file = File(directory, FILE_NAME)
    private val tempFile = File(directory, "$FILE_NAME.tmp")

    override fun read(): String? = synchronized(gate) {
        try {
            if (!file.exists() || !file.isFile) return null
            val canonicalDir = directory.canonicalFile
            val canonicalFile = file.canonicalFile
            if (canonicalFile.parentFile != canonicalDir) return null
            val len = file.length()
            if (len <= 0L || len > MAX_BYTES) return null
            val bytes = file.readBytes()
            if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
            val text = String(bytes, StandardCharsets.UTF_8)
            if (text.length > AppNavigator.MAX_CHECKPOINT_CHARS) null else text
        } catch (_: Exception) {
            null
        }
    }

    override fun write(encoded: String): Unit = synchronized(gate) {
        if (encoded.isEmpty() || encoded.length > AppNavigator.MAX_CHECKPOINT_CHARS) {
            clearLocked()
            return
        }
        val bytes = encoded.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size > MAX_BYTES) {
            clearLocked()
            return
        }
        try {
            if (!directory.exists()) directory.mkdirs()
            if (!directory.isDirectory) return
            if (tempFile.exists()) tempFile.delete()
            FileOutputStream(tempFile).use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            tempFile.setReadable(false, false)
            tempFile.setReadable(true, true)
            tempFile.setWritable(false, false)
            tempFile.setWritable(true, true)
            if (!tempFile.renameTo(file)) {
                tempFile.delete()
            }
        } catch (_: Exception) {
            try { tempFile.delete() } catch (_: Exception) { /* Best-effort temp cleanup. */ }
        }
    }

    override fun clear(): Unit = synchronized(gate) { clearLocked() }

    private fun clearLocked() {
        try { if (file.exists()) file.delete() } catch (_: Exception) { /* Best-effort cleanup. */ }
        try { if (tempFile.exists()) tempFile.delete() } catch (_: Exception) { /* Best-effort cleanup. */ }
    }

    private companion object {
        const val DIR_NAME = "private-nav-v1"
        const val FILE_NAME = "route-checkpoint.v1.json"
        const val MAX_BYTES = AppNavigator.MAX_CHECKPOINT_CHARS * 4
    }
}
