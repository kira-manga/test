@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppNavigator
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
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUTF8StringEncoding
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
    private val lock = NSRecursiveLock()

    private fun directoryPath(): String? {
        val base = NSSearchPathForDirectoriesInDomains(
            NSApplicationSupportDirectory,
            NSUserDomainMask,
            true,
        ).firstOrNull() as? String ?: return null
        return "$base/ukkera-pos/private-nav-v1"
    }

    private fun filePath(): String? = directoryPath()?.let { "$it/route-checkpoint.v1.json" }

    override fun read(): String? {
        lock.lock()
        try {
            val path = filePath() ?: return null
            val fm = NSFileManager.defaultManager
            if (!fm.fileExistsAtPath(path)) return null
            val data = NSData.dataWithContentsOfFile(path) ?: return null
            val size = data.length.toInt()
            if (size <= 0 || size > MAX_BYTES) return null
            val bytes = ByteArray(size)
            bytes.usePinned { pinned ->
                memcpy(pinned.addressOf(0), data.bytes, data.length)
            }
            val text = bytes.decodeToString()
            return if (text.length > AppNavigator.MAX_CHECKPOINT_CHARS) null else text
        } catch (_: Exception) {
            return null
        } finally {
            lock.unlock()
        }
    }

    override fun write(encoded: String) {
        lock.lock()
        try {
            if (encoded.isEmpty() || encoded.length > AppNavigator.MAX_CHECKPOINT_CHARS) {
                clearLocked()
                return
            }
            val bytes = encoded.encodeToByteArray()
            if (bytes.size > MAX_BYTES) {
                clearLocked()
                return
            }
            val dir = directoryPath() ?: return
            val path = "$dir/route-checkpoint.v1.json"
            val fm = NSFileManager.defaultManager
            if (!fm.fileExistsAtPath(dir)) {
                fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
                NSURL.fileURLWithPath(dir).setResourceValue(
                    NSNumber(bool = true),
                    forKey = NSURLIsExcludedFromBackupKey,
                    error = null,
                )
            }
            val nsText = NSString.create(string = encoded)
            val data = nsText.dataUsingEncoding(NSUTF8StringEncoding) ?: return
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

    private companion object {
        const val MAX_BYTES = AppNavigator.MAX_CHECKPOINT_CHARS * 4
    }
}
