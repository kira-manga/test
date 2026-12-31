package com.ukkera.pos.android

import android.app.Application
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.ukkera.pos.app.gateway.setup.LocalSetupIntentStorage
import java.io.File

/** Native private-file adapter only; intent interpretation/order/encoding live in commonMain. */
internal class AndroidSetupIntentStorage(
    application: Application,
    private val role: AndroidSetupIntentRole = AndroidSetupIntentRole.EMPLOYEE,
    namespaceSuffix: String = "",
) : LocalSetupIntentStorage {
    private val store = AndroidPrivateFileStoreHelper(
        application = application,
        directoryName = role.directoryName + namespaceSuffix,
        maximumBytes = role.maximumBytes,
    )

    @Synchronized
    override fun names(): List<String>? = store.directory(create = false)?.let { root ->
        val names = store.listDirectoryNames(root, maxEntries = role.maximumFiles)
        store.checkDirectory(root)
        names
    }

    @Synchronized
    override fun read(name: String): ByteArray {
        requireName(name)
        return store.readBytes(checkNotNull(store.directory(create = false)), name, precheckLstat = false)
    }

    @Synchronized
    override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) {
        requireName(name)
        require(bytes.size in 1..role.maximumBytes)
        writeBytesExclusive(checkNotNull(store.directory(create = true)), name, bytes, allowExactExisting)
    }

    @Synchronized
    override fun verify() {
        store.checkDirectory(checkNotNull(store.directory(create = false)))
    }

    @Synchronized
    override fun clearAllUnlinked(): Boolean {
        if (role != AndroidSetupIntentRole.FRESH_DEVICE_TARGET || store.closureUncertain) return false
        return runCatching {
            val root = store.directory(create = false) ?: return@runCatching true
            val existing = store.listDirectoryNames(root)
            for (name in existing) {
                val child = File(root, name)
                val stat = Os.lstat(child.path)
                if (!OsConstants.S_ISREG(stat.st_mode)) return@runCatching false
                Os.remove(child.path)
            }
            store.forceDirectory(root)
            true
        }.getOrDefault(false)
    }

    private fun requireName(name: String) {
        require(
            name.length in 1..96 &&
                name.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' } &&
                name != "." && name != "..",
        )
    }

    private fun writeBytesExclusive(root: File, name: String, bytes: ByteArray, allowExactExisting: Boolean) {
        store.checkDirectory(root)
        try {
            val path = File(root, name).path
            val descriptor = try {
                store.openDescriptor(
                    path,
                    OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW,
                    384, // 0600.
                )
            } catch (existing: ErrnoException) {
                if (existing.errno != OsConstants.EEXIST || !allowExactExisting) throw existing
                val existingBytes = store.readBytes(root, name, precheckLstat = false)
                try { require(existingBytes.contentEquals(bytes)) } finally { existingBytes.fill(0) }
                return
            }
            try {
                val stat = Os.fstat(descriptor)
                require(
                    OsConstants.S_ISREG(stat.st_mode) && stat.st_uid == Process.myUid() &&
                        (stat.st_mode and 511) == 384 && stat.st_nlink == 1L && stat.st_size == 0L,
                )
                AndroidPrivateFileStoreHelper.writeAllWithEintrRetry(descriptor, bytes)
                Os.fsync(descriptor)
            } finally { store.closeDescriptor(descriptor) }
            store.forceDirectory(root)
            val retained = store.readBytes(root, name, precheckLstat = false)
            try { require(retained.contentEquals(bytes)) } finally { retained.fill(0) }
            store.checkDirectory(root)
        } finally { store.checkDirectory(root) }
    }
}
