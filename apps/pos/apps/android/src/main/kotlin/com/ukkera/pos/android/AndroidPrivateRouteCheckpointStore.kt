package com.ukkera.pos.android

import android.content.Context
import com.ukkera.pos.app.PrivateRouteCheckpointCodec
import com.ukkera.pos.app.PrivateRouteCheckpointStore
import java.io.File
import java.io.FileOutputStream

/**
 * Private Android no-backup route-only checkpoint store (#40, #199, RSC-052).
 * Uses [Context.getNoBackupFilesDir] so route checkpoints stay in app-private local storage,
 * never enter Android Auto Backup/cloud sync or unencrypted Activity Bundles, and fail closed.
 */
internal class AndroidPrivateRouteCheckpointStore(context: Context) : PrivateRouteCheckpointStore {
    override val preferAsyncWrite: Boolean get() = true
    private val gate = Any()
    private val directory = File(context.applicationContext.noBackupFilesDir, PrivateRouteCheckpointCodec.DIR_NAME)
    private val file = File(directory, PrivateRouteCheckpointCodec.FILE_NAME)
    private val tempFile = File(directory, "${PrivateRouteCheckpointCodec.FILE_NAME}.tmp")

    override fun read(): String? = synchronized(gate) {
        try {
            if (!file.exists() || !file.isFile) return null
            val canonicalDir = directory.canonicalFile
            val canonicalFile = file.canonicalFile
            if (canonicalFile.parentFile != canonicalDir) return null
            val len = file.length()
            if (len <= 0L || len > PrivateRouteCheckpointCodec.MAX_BYTES) return null
            PrivateRouteCheckpointCodec.decodeValidatedText(file.readBytes())
        } catch (_: Exception) {
            null
        }
    }

    override fun write(encoded: String): Unit = synchronized(gate) {
        val bytes = PrivateRouteCheckpointCodec.encodeValidatedBytes(encoded)
        if (bytes == null) {
            clearLocked()
            return
        }
        try {
            if (!directory.exists()) directory.mkdirs()
            if (!directory.isDirectory) return
            if (tempFile.exists()) tempFile.delete()
            // Route checkpoints are non-authoritative navigation hints; atomic rename preserves
            // integrity without stalling the UI thread on synchronous fsync.
            FileOutputStream(tempFile).use { stream ->
                stream.write(bytes)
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
}
