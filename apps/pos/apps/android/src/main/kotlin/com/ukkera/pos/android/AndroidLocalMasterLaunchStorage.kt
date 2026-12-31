package com.ukkera.pos.android

import android.app.Application
import android.system.Os
import android.util.AtomicFile
import com.ukkera.pos.app.gateway.setup.LocalLaunchStorageNamespace
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchStorage
import java.io.File

/** Android private-file/atomic-write adapter. No record codec, role or restart decisions. */
internal class AndroidLocalMasterLaunchStorage(
    application: Application,
    directoryName: String = "ukkera.local-master-launch.v1",
    private val maximumBytes: Int = LocalMasterLaunchRecord.MAXIMUM_BYTES,
) : LocalMasterLaunchStorage {
    init { require(maximumBytes in 1..com.ukkera.pos.app.gateway.setup.LocalLanLaunchRecord.MAXIMUM_BYTES) }
    private val store = AndroidPrivateFileStoreHelper(application, directoryName, maximumBytes)

    @Synchronized
    override fun read(): ByteArray? {
        val root = store.directory(create = false) ?: return null
        if (!LocalLaunchStorageNamespace.requireSettled(names(root))) return null
        // Do not use AtomicFile.openRead: it may roll an interrupted stop back to an older value.
        return store.readBytes(root, FILE)
    }

    @Synchronized
    override fun replaceAndForce(bytes: ByteArray) {
        require(bytes.size in 1..maximumBytes)
        val root = checkNotNull(store.directory(create = true))
        val names = names(root)
        // AtomicFile.startWrite may truncate .new or restore .bak. Refuse both before it
        // can mutate any pending bytes; explicit STOP is not permission to guess recovery.
        LocalLaunchStorageNamespace.requireSettled(names)
        names.forEach { store.regular(File(root, it)) }
        val atomic = AtomicFile(File(root, FILE))
        val output = atomic.startWrite()
        try {
            Os.fchmod(output.fd, 384)
            output.write(bytes)
            output.fd.sync()
            atomic.finishWrite(output)
            store.forceDirectory(root, verifyIdentity = false)
        } catch (failure: Throwable) {
            // Keep the partial marker. Neither rollback nor silence is durable stop completion.
            try { output.close() } catch (_: Exception) { /* original failure wins */ }
            throw failure
        }
    }

    private fun names(root: File): Set<String> {
        val listed = store.listDirectoryNames(root, maxEntries = LocalLaunchStorageNamespace.MAXIMUM_FILES)
        val unique = listed.toSet()
        require(unique.size == listed.size)
        return unique
    }

    private companion object {
        const val FILE = LocalLaunchStorageNamespace.FILE_NAME
    }
}
