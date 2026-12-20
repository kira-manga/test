@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ukkera.pos.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/**
 * App-private iOS route-only checkpoint store (#40, #199, RSC-052).
 * Persists minimal route checkpoints under Application Support with backup exclusion and
 * iOS file protection, never credentials, tokens, policy grants, or dirty drafts.
 */
public class IosPrivateRouteCheckpointStore : PrivateRouteCheckpointStore {
    override val preferAsyncWrite: Boolean get() = true
    private val lock = NSRecursiveLock()

    private fun directoryPath(): String? {
        val base = NSSearchPathForDirectoriesInDomains(
            NSApplicationSupportDirectory,
            NSUserDomainMask,
            true,
        ).firstOrNull() as? String ?: return null
        return "$base/ukkera-pos/${PrivateRouteCheckpointCodec.DIR_NAME}"
    }

    private fun filePath(): String? = directoryPath()?.let { "$it/${PrivateRouteCheckpointCodec.FILE_NAME}" }

    override fun read(): String? {
        lock.lock()
        try {
            val path = filePath() ?: return null
            val fm = NSFileManager.defaultManager
            if (!fm.fileExistsAtPath(path)) return null
            val data = NSData.dataWithContentsOfFile(path) ?: return null
            val size = data.length.toInt()
            if (size <= 0 || size > PrivateRouteCheckpointCodec.MAX_BYTES) return null
            val bytes = ByteArray(size)
            bytes.usePinned { pinned ->
                memcpy(pinned.addressOf(0), data.bytes, data.length)
            }
            return PrivateRouteCheckpointCodec.decodeValidatedText(bytes)
        } catch (_: Exception) {
            return null
        } finally {
            lock.unlock()
        }
    }

    override fun write(encoded: String) {
        lock.lock()
        try {
            val bytes = PrivateRouteCheckpointCodec.encodeValidatedBytes(encoded)
            if (bytes == null) {
                clearLocked()
                return
            }
            val dir = directoryPath() ?: return
            val path = "$dir/${PrivateRouteCheckpointCodec.FILE_NAME}"
            val fm = NSFileManager.defaultManager
            if (!fm.fileExistsAtPath(dir)) {
                fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
                NSURL.fileURLWithPath(dir).setResourceValue(
                    NSNumber(bool = true),
                    forKey = NSURLIsExcludedFromBackupKey,
                    error = null,
                )
            }
            val data = bytes.usePinned { pinned ->
                NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
            }
            val options = NSDataWritingAtomic or NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
            if (data.writeToFile(path, options = options, error = null)) {
                NSURL.fileURLWithPath(path).setResourceValue(
                    NSNumber(bool = true),
                    forKey = NSURLIsExcludedFromBackupKey,
                    error = null,
                )
            }
        } catch (_: Exception) {
            // Checkpoint storage failure never grants access or breaks an active workspace.
        } finally {
            lock.unlock()
        }
    }

    override fun clear() {
        lock.lock()
        try { clearLocked() } finally { lock.unlock() }
    }

    private fun clearLocked() {
        val path = filePath() ?: return
        val fm = NSFileManager.defaultManager
        if (fm.fileExistsAtPath(path)) {
            fm.removeItemAtPath(path, error = null)
        }
    }
}
