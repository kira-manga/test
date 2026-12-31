package com.ukkera.pos.android

import android.app.Application
import android.os.Process
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStorage
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import java.io.File

/**
 * Additive private lifecycle-intent namespace, separate from the launch record. It never reads
 * or rewrites old launch bytes. Partial/foreign files remain unresolved rather than Absent.
 */
internal class AndroidLocalMasterLifecycleIntentStorage(
    application: Application,
    namespace: AndroidLifecyclePrivateNamespace = AndroidLifecyclePrivateNamespace.INTENT,
) : LocalMasterLifecycleIntentStorage {
    private val store = AndroidPrivateFileStoreHelper(application, namespace.directoryName, MAXIMUM_BYTES)

    @Synchronized
    override fun read(): ByteArray? {
        val root = store.directory(create = false) ?: return null
        val names = names(root)
        if (names.isEmpty()) return null
        check(names == setOf(FILE)) { "Lifecycle intent write remains unresolved" }
        return store.readBytes(root, FILE)
    }

    @Synchronized
    override fun readInterruptedWrite(): ByteArray? {
        val root = store.directory(create = false) ?: return null
        val names = names(root)
        return when {
            names.isEmpty() || names == setOf(FILE) -> null
            names == setOf(NEW) -> store.readBytes(root, NEW)
            else -> error("Lifecycle intent interrupted write is not recoverable")
        }
    }

    @Synchronized
    override fun commitRecovered(bytes: ByteArray) {
        require(bytes.size in 1..MAXIMUM_BYTES)
        val root = checkNotNull(store.directory(create = false))
        check(names(root) == setOf(NEW)) { "Lifecycle intent interrupted write is not recoverable" }
        val interrupted = store.readBytes(root, NEW)
        try { check(interrupted.contentEquals(bytes)) { "Lifecycle intent interrupted bytes differ" } }
        finally { interrupted.fill(0) }
        val source = File(root, NEW)
        val target = File(root, FILE)
        check(!target.exists()) { "Lifecycle intent target already exists" }
        // Force the complete .new bytes before the directory rename becomes visible.
        val descriptor = store.openDescriptor(source.path, OsConstants.O_RDWR or OsConstants.O_NOFOLLOW, 0)
        try {
            val stat = Os.fstat(descriptor)
            require(
                OsConstants.S_ISREG(stat.st_mode) && stat.st_uid == Process.myUid() &&
                    stat.st_nlink == 1L && (stat.st_mode and 511) == 384 && stat.st_size == bytes.size.toLong(),
            )
            Os.fsync(descriptor)
        } finally { store.closeDescriptor(descriptor) }
        check(source.renameTo(target)) { "Lifecycle intent recovery rename failed" }
        store.forceDirectory(root)
        check(names(root) == setOf(FILE)) { "Lifecycle intent recovery remains unresolved" }
        val retained = store.readBytes(root, FILE)
        try { check(retained.contentEquals(bytes)) { "Lifecycle intent recovery readback differs" } }
        finally { retained.fill(0) }
    }

    @Synchronized
    override fun replaceAndForce(bytes: ByteArray) {
        require(bytes.size in 1..MAXIMUM_BYTES)
        val root = checkNotNull(store.directory(create = true))
        val names = names(root)
        check(names.all { it in FILES }) { "Lifecycle intent write remains unresolved" }
        check(names.isEmpty() || names == setOf(FILE)) { "Lifecycle intent write remains unresolved" }
        if (names == setOf(FILE)) {
            val existing = store.readBytes(root, FILE)
            try { check(existing.contentEquals(bytes)) { "A different lifecycle intent is already retained" } }
            finally { existing.fill(0) }
            store.forceDirectory(root)
            return
        }
        val atomic = AtomicFile(File(root, FILE))
        val output = atomic.startWrite()
        try {
            Os.fchmod(output.fd, 384)
            output.write(bytes)
            output.fd.sync()
            atomic.finishWrite(output)
            store.forceDirectory(root)
        } catch (failure: Throwable) {
            try { output.close() } catch (_: Exception) { /* original failure wins */ }
            throw failure
        }
        val retained = store.readBytes(root, FILE)
        try { check(retained.contentEquals(bytes)) { "Lifecycle intent readback differs" } }
        finally { retained.fill(0) }
    }

    @Synchronized
    override fun clearAndForce() {
        val root = store.directory(create = false) ?: return
        val names = names(root)
        check(names.all { it in FILES }) { "Lifecycle intent retirement remains unresolved" }
        check(names.none { it != FILE }) { "Lifecycle intent write remains unresolved" }
        if (FILE in names) {
            val file = File(root, FILE)
            if (file.exists() && !file.delete()) error("Lifecycle intent retirement remains unresolved")
        }
        store.forceDirectory(root)
        check(names(root).isEmpty()) { "Lifecycle intent retirement remains unresolved" }
    }

    private fun names(root: File): Set<String> {
        val listed = store.listDirectoryNames(root, maxEntries = FILES.size, allowedNames = FILES)
        val unique = listed.toSet()
        require(unique.size == listed.size)
        return unique
    }

    private companion object {
        const val FILE = "intent"
        const val NEW = "$FILE.new"
        const val MAXIMUM_BYTES = LocalMasterLifecycleIntentStore.MAXIMUM_BYTES
        val FILES = setOf(FILE, NEW, "$FILE.bak")
    }
}
