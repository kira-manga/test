package com.ukkera.pos.security

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import java.io.File
import java.io.FileDescriptor

/**
 * Android POSIX wrapper for [SelfOwnedReceiptMembershipCore].
 * Preserves exact Android `Os.pread`/`Os.pwrite`/FD/close-on-exec/0700/0600 custody semantics.
 */
internal class AndroidSelfOwnedReceiptMembershipData(
    owner: AndroidSelfOwnedInstallationLifetime,
    work: AndroidOwnedInstallationWork,
    environment: AndroidSelfOwnedEnvironment,
    readIdentity: Any?,
) : SelfOwnedReceiptMembershipCore(
    platform = AndroidSelfOwnedReceiptMembershipPlatform(environment, work),
    owner = owner,
    work = work,
    readIdentity = readIdentity,
)

private class AndroidSelfOwnedReceiptMembershipPlatform(
    private val environment: AndroidSelfOwnedEnvironment,
    private val work: AndroidOwnedInstallationWork,
) : SelfOwnedReceiptMembershipPlatform {
    override val baseDirectory: String get() = environment.noBackupDirectory.path

    override fun child(directory: String, name: String): String = File(directory, name).path

    override fun observeOrNull(path: String): SelfOwnedReceiptMembershipStamp? =
        lstatOrNull(path)?.let(::stamp)

    override fun requireParentDirectory(stamp: SelfOwnedReceiptMembershipStamp) {
        val value = stamp.android()
        known(OsConstants.S_ISDIR(value.mode) && value.mode and 2 == 0)
        known(value.uid == environment.uid)
    }

    override fun requireOwnedDirectory(
        stamp: SelfOwnedReceiptMembershipStamp,
        parent: SelfOwnedReceiptMembershipStamp,
    ) {
        val value = stamp.android()
        known(OsConstants.S_ISDIR(value.mode) && value.mode and 2 == 0)
        known(value.uid == environment.uid && value.mode and 4095 == DIRECTORY_MODE)
        known(value.device == parent.android().device)
    }

    override fun requireOwnedFile(
        stamp: SelfOwnedReceiptMembershipStamp,
        directory: SelfOwnedReceiptMembershipStamp,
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
        expected: SelfOwnedReceiptMembershipStamp,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle {
        // O_DIRECTORY is not a public Android field; authenticate the actual directory fd.
        val descriptor = openDescriptor(
            path = path,
            flags = OsConstants.O_RDONLY or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW,
            mode = 0,
            register = register,
        )
        known(
            AndroidNativeFilePorts.current().closeOnExec(descriptor.fd) &&
                expected.sameDirectory(descriptor.stamp()) &&
                expected.sameDirectory(stamp(Os.lstat(path))),
        )
        return descriptor
    }

    override fun createFile(
        path: String,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle = openDescriptor(
        path = path,
        flags = OsConstants.O_RDWR or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW,
        mode = FILE_MODE,
        register = register,
    )

    override fun afterFileCreated(handle: SelfOwnedReceiptMembershipHandle) {
        Os.fchmod(handle.android().fd, FILE_MODE)
    }

    override fun openExistingFile(
        path: String,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle = openDescriptor(
        path = path,
        flags = OsConstants.O_RDWR or OsConstants.O_NOFOLLOW,
        mode = 0,
        register = register,
    )

    override fun verifyOpenHandles(
        parent: SelfOwnedReceiptMembershipHandle,
        directory: SelfOwnedReceiptMembershipHandle,
        file: SelfOwnedReceiptMembershipHandle,
    ) {
        known(
            AndroidNativeFilePorts.current().closeOnExec(parent.android().fd) &&
                AndroidNativeFilePorts.current().closeOnExec(directory.android().fd) &&
                AndroidNativeFilePorts.current().closeOnExec(file.android().fd),
        )
    }

    override fun listNames(directory: String, maxNames: Int, active: Boolean): List<String> {
        if (active) return androidOwnedDirectoryNames(File(directory), maxNames, work)
        val cursor = try { AndroidNativeFilePorts.current().openDirectory(directory) }
        catch (failure: AndroidNativeFileClosureUncertainException) { work.nativeClosureUnknown(); throw failure }
        return try {
            val result = mutableListOf<String>()
            while (true) {
                val name = cursor.nextName() ?: break
                known(result.size < maxNames)
                result += name
            }
            result
        } finally {
            try { cursor.close() }
            catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
        }
    }

    override fun remove(path: String) {
        Os.remove(path)
    }

    private fun openDescriptor(
        path: String,
        flags: Int,
        mode: Int,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): AndroidReceiptHandle {
        val descriptor = AndroidReceiptHandle(work).also(register)
        descriptor.native = androidOwnedOpenDescriptor(File(path), flags, mode, work)
        return descriptor
    }

    private class AndroidReceiptHandle(
        private val work: AndroidOwnedInstallationWork,
    ) : SelfOwnedReceiptMembershipHandle {
        var native: FileDescriptor? = null
        val fd: FileDescriptor get() = requireNotNull(native)
        private var closeStarted = false

        override fun stamp(): SelfOwnedReceiptMembershipStamp = stamp(Os.fstat(fd))

        override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int =
            try { Os.pread(fd, buffer, offset, length, position) }
            catch (failure: ErrnoException) {
                if (failure.errno == OsConstants.EINTR) SelfOwnedReceiptMembershipHandle.INTERRUPTED else throw failure
            }

        override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int =
            try { Os.pwrite(fd, bytes, offset, length, position) }
            catch (failure: ErrnoException) {
                if (failure.errno == OsConstants.EINTR) SelfOwnedReceiptMembershipHandle.INTERRUPTED else throw failure
            }

        override fun closeActual() {
            if (closeStarted) {
                work.nativeClosureUnknown()
                selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            }
            closeStarted = true
            native?.let {
                try { AndroidNativeFilePorts.current().close(it); native = null }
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
        override val byteSize: Long,
    ) : SelfOwnedReceiptMembershipStamp {
        override fun sameIdentity(other: SelfOwnedReceiptMembershipStamp): Boolean =
            other is AndroidStamp && device == other.device && inode == other.inode &&
                uid == other.uid && gid == other.gid && mode == other.mode && links == other.links

        override fun sameDirectory(other: SelfOwnedReceiptMembershipStamp): Boolean =
            other is AndroidStamp && device == other.device && inode == other.inode &&
                uid == other.uid && gid == other.gid && mode == other.mode && OsConstants.S_ISDIR(other.mode)
    }

    private fun SelfOwnedReceiptMembershipStamp.android(): AndroidStamp =
        this as? AndroidStamp ?: uncertain()

    private fun SelfOwnedReceiptMembershipHandle.android(): AndroidReceiptHandle =
        this as? AndroidReceiptHandle ?: uncertain()

    private fun lstatOrNull(path: String): StructStat? = try { Os.lstat(path) }
    catch (failure: ErrnoException) { if (failure.errno == OsConstants.ENOENT) null else throw failure }

    private fun known(value: Boolean) { if (!value) uncertain() }

    private companion object {
        const val DIRECTORY_MODE = 448 // 0700
        const val FILE_MODE = 384 // 0600

        fun stamp(value: StructStat): AndroidStamp = AndroidStamp(
            value.st_dev, value.st_ino, value.st_uid, value.st_gid, value.st_mode, value.st_nlink, value.st_size,
        )

        fun uncertain(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }
}
