package com.ukkera.pos.security

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import com.ukkera.pos.android.files.AndroidNativeFiles
import java.io.File
import java.io.FileDescriptor

/**
 * Android POSIX wrapper for [SelfOwnedHistoryWorkspaceCore].
 * Preserves exact Android `Os`/FD/close-on-exec/0700/0600 custody semantics and SQLite cache tuning.
 */
internal class AndroidSelfOwnedHistoryWorkspace(
    source: AndroidSelfOwnedHistoryReadStorage,
    work: AndroidOwnedInstallationWork,
    environment: AndroidSelfOwnedEnvironment,
    original: OriginalNativeHistorySnapshot,
) : SelfOwnedHistoryWorkspaceCore(
    platform = AndroidSelfOwnedHistoryWorkspacePlatform(environment, work),
    source = source,
    work = work,
    original = original,
)

private class AndroidSelfOwnedHistoryWorkspacePlatform(
    private val environment: AndroidSelfOwnedEnvironment,
    private val work: AndroidOwnedInstallationWork,
) : SelfOwnedHistoryWorkspacePlatform {
    override val baseDirectory: String get() = environment.noBackupDirectory.path
    override val sqliteCacheSizeKib: Long get() = -16384L
    override val closeHandleBeforeRemove: Boolean get() = false

    override fun child(directory: String, name: String): String = File(directory, name).path

    override fun observeOrNull(path: String): SelfOwnedHistoryWorkspaceStamp? =
        lstatOrNull(path)?.let(::stamp)

    override fun requireParentDirectory(stamp: SelfOwnedHistoryWorkspaceStamp) {
        val value = stamp.android()
        known(OsConstants.S_ISDIR(value.mode) && value.mode and 2 == 0)
        known(value.uid == environment.uid)
    }

    override fun requireOwnedDirectory(
        stamp: SelfOwnedHistoryWorkspaceStamp,
        parent: SelfOwnedHistoryWorkspaceStamp,
    ) {
        val value = stamp.android()
        known(OsConstants.S_ISDIR(value.mode) && value.mode and 2 == 0)
        known(value.uid == environment.uid && value.mode and 4095 == DIRECTORY_MODE)
        known(value.device == parent.android().device)
    }

    override fun requireOwnedFile(
        stamp: SelfOwnedHistoryWorkspaceStamp,
        directory: SelfOwnedHistoryWorkspaceStamp,
    ) {
        val value = stamp.android()
        known(
            OsConstants.S_ISREG(value.mode) && value.uid == environment.uid &&
                value.mode and 4095 == FILE_MODE && value.links == 1L &&
                value.device == directory.android().device,
        )
    }

    override fun createDirectory(path: String) {
        Os.mkdir(path, DIRECTORY_MODE)
    }

    override fun openDirectory(
        path: String,
        expected: SelfOwnedHistoryWorkspaceStamp,
        register: (SelfOwnedHistoryWorkspaceHandle) -> Unit,
    ): SelfOwnedHistoryWorkspaceHandle {
        val descriptor = openDescriptor(
            path = path,
            flags = OsConstants.O_RDONLY or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW,
            mode = 0,
            register = register,
        )
        known(expected.sameDirectory(descriptor.stamp()) && expected.sameDirectory(stamp(Os.lstat(path))))
        return descriptor
    }

    override fun createFile(
        path: String,
        register: (SelfOwnedHistoryWorkspaceHandle) -> Unit,
    ): SelfOwnedHistoryWorkspaceHandle {
        val descriptor = openDescriptor(
            path = path,
            flags = OsConstants.O_RDWR or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW,
            mode = FILE_MODE,
            register = register,
        )
        Os.fchmod(descriptor.fd, FILE_MODE)
        return descriptor
    }

    override fun listNames(directory: String, maxNames: Int, active: Boolean): List<String> {
        if (active) return androidOwnedDirectoryNames(File(directory), maxNames, work)
        // Terminal owner cleanup is already watched but may be denied/closing. Do not require
        // active data admission or reopen a native source to enumerate its own fixed artifacts.
        val cursor = try { AndroidNativeFiles.openDirectory(directory) }
        catch (failure: AndroidNativeFiles.ClosureUncertainException) { work.nativeClosureUnknown(); throw failure }
        return try {
            val result = mutableListOf<String>()
            while (true) {
                val name = cursor.nextName() ?: break
                known(result.size < maxNames)
                result += name
            }
            result
        } finally {
            try { cursor.close() } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
        }
    }

    override fun remove(path: String) {
        Os.remove(path)
    }

    private fun openDescriptor(
        path: String,
        flags: Int,
        mode: Int,
        register: (SelfOwnedHistoryWorkspaceHandle) -> Unit,
    ): AndroidWorkspaceHandle {
        val descriptor = AndroidWorkspaceHandle(work).also(register)
        descriptor.native = androidOwnedOpenDescriptor(File(path), flags, mode, work)
        known(AndroidNativeFiles.closeOnExec(descriptor.fd))
        return descriptor
    }

    private class AndroidWorkspaceHandle(
        private val work: AndroidOwnedInstallationWork,
    ) : SelfOwnedHistoryWorkspaceHandle {
        var native: FileDescriptor? = null
        val fd: FileDescriptor get() = requireNotNull(native)
        private var closeStarted = false

        override fun stamp(): SelfOwnedHistoryWorkspaceStamp = stamp(Os.fstat(fd))

        override fun closeActual() {
            if (closeStarted) { work.nativeClosureUnknown(); uncertain() }
            closeStarted = true
            native?.let {
                try { AndroidNativeFiles.close(it); native = null }
                catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
            }
        }
    }

    private data class AndroidStamp(
        val device: Long,
        val inode: Long,
        val uid: Int,
        val gid: Int,
        val mode: Int,
        val links: Long,
    ) : SelfOwnedHistoryWorkspaceStamp {
        override fun sameIdentity(other: SelfOwnedHistoryWorkspaceStamp): Boolean =
            other is AndroidStamp && device == other.device && inode == other.inode && uid == other.uid &&
                gid == other.gid && mode == other.mode && links == other.links

        override fun sameDirectory(other: SelfOwnedHistoryWorkspaceStamp): Boolean =
            other is AndroidStamp && device == other.device && inode == other.inode && uid == other.uid &&
                gid == other.gid && mode == other.mode && OsConstants.S_ISDIR(other.mode)
    }

    private fun SelfOwnedHistoryWorkspaceStamp.android(): AndroidStamp =
        this as? AndroidStamp ?: uncertain()

    private fun lstatOrNull(path: String): StructStat? = try { Os.lstat(path) }
    catch (failure: ErrnoException) { if (failure.errno == OsConstants.ENOENT) null else throw failure }

    private fun known(value: Boolean) { if (!value) uncertain() }

    private companion object {
        const val DIRECTORY_MODE = 448 // 0700
        const val FILE_MODE = 384 // 0600

        fun stamp(value: StructStat): AndroidStamp =
            AndroidStamp(value.st_dev, value.st_ino, value.st_uid, value.st_gid, value.st_mode, value.st_nlink)

        fun uncertain(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }
}
