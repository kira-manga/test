package com.ukkera.pos.security

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Platform
import com.sun.jna.Pointer
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Process-wide close-poisoning state mirroring [MacOriginalCloseState]. */
internal object LinuxOriginalCloseState {
    private val poisoned = AtomicBoolean(false)

    fun isPoisoned(): Boolean = poisoned.get()

    fun requireClean() {
        if (poisoned.get()) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        }
    }

    fun poison() {
        poisoned.set(true)
    }
}

/**
 * Narrow POSIX/Linux native custody surface for desktop Master and Client installations.
 * Uses real 64-bit Linux libc primitives (`statx`, `fstatfs`, `fgetxattr`, `clock_gettime(CLOCK_BOOTTIME)`,
 * `open` with `O_NOFOLLOW | O_CLOEXEC | O_DIRECTORY`, `fchmod`, `fsync`, `flock`, `renameat2`) and
 * `/proc/sys/kernel/random/boot_id`. Never follows symlinks, rejects POSIX extended ACLs and network /
 * read-only filesystems, and fails closed on non-64-bit-x86_64/aarch64 Linux hosts.
 */
internal object LinuxOriginalNative {
    const val DIRECTORY_MODE: Int = 448 // 0700
    const val FILE_MODE: Int = 384 // 0600

    private const val ENOENT = 2
    private const val EINTR = 4
    private const val EAGAIN = 11
    private const val EEXIST = 17
    private const val EINVAL = 22
    private const val ENOSYS = 38
    private const val ENODATA = 61
    private const val EOPNOTSUPP = 95

    private const val O_RDONLY = 0x00000000
    private const val O_RDWR = 0x00000002
    private const val O_CREAT = 0x00000040
    private const val O_EXCL = 0x00000080
    private const val O_NONBLOCK = 0x00000800
    private const val O_CLOEXEC = 0x00080000
    private const val LOCK_EX = 2
    private const val LOCK_NB = 4
    private const val SEEK_SET = 0

    // Linux asm-generic vs x86 open(2) flags differ for O_DIRECTORY and O_NOFOLLOW on ARM vs x86.
    private val O_DIRECTORY: Int get() = if (Platform.isARM()) 0x00004000 else 0x00010000
    private val O_NOFOLLOW: Int get() = if (Platform.isARM()) 0x00008000 else 0x00020000

    private const val AT_FDCWD = -100
    private const val AT_SYMLINK_NOFOLLOW = 0x100
    private const val AT_EMPTY_PATH = 0x1000
    private const val STATX_BASIC_STATS = 0x7ff
    private const val RENAME_NOREPLACE = 1
    private const val CLOCK_BOOTTIME = 7
    private const val ST_RDONLY = 0x0001L

    // struct statx offsets (kernel-guaranteed arch-independent ABI on 64-bit Linux x86_64 & aarch64)
    private const val STATX_SIZE = 256L
    private const val STATX_NLINK = 16L
    private const val STATX_UID = 20L
    private const val STATX_MODE = 28L
    private const val STATX_INO = 32L
    private const val STATX_FILE_SIZE = 40L
    private const val STATX_CTIME_SEC = 96L
    private const val STATX_CTIME_NSEC = 104L
    private const val STATX_MTIME_SEC = 112L
    private const val STATX_MTIME_NSEC = 120L
    private const val STATX_DEV_MAJOR = 136L
    private const val STATX_DEV_MINOR = 140L

    // struct statfs offsets (64-bit Linux x86_64 & aarch64)
    private const val STATFS_SIZE = 120L
    private const val STATFS_F_TYPE = 0L
    private const val STATFS_F_FSID = 56L
    private const val STATFS_F_FLAGS = 80L

    // Network/remote filesystem magics refused for local Master/Client custody.
    private val REMOTE_FS_MAGICS: Set<Long> = setOf(
        0x6969L, // NFS_SUPER_MAGIC
        0x517BL, // SMB_SUPER_MAGIC
        0xFF534D42L, // CIFS_SUPER_MAGIC
        0xFE534D42L, // SMB2_SUPER_MAGIC
        0x01021997L, // V9FS_MAGIC (9p)
        0x65735546L, // FUSE_SUPER_MAGIC (sshfs, rclone, etc.)
        0x564CL, // NCP_SUPER_MAGIC
        0x5346414FL, // AFS_FS_MAGIC
        0x00C36400L, // CEPH_SUPER_MAGIC
        0x6B414653L, // AFS_SUPER_MAGIC
        0x73757245L, // CODA_SUPER_MAGIC
    )

    private const val ACL_ACCESS_XATTR = "system.posix_acl_access"
    private const val ACL_DEFAULT_XATTR = "system.posix_acl_default"

    private interface LinuxLibC : Library {
        fun geteuid(): Int
        fun open(path: String, oflag: Int, mode: Int): Int
        fun close(fd: Int): Int
        fun fchmod(fd: Int, mode: Int): Int
        fun fsync(fd: Int): Int
        fun flock(fd: Int, operation: Int): Int
        fun read(fd: Int, buffer: Pointer, count: NativeLong): NativeLong
        fun pread(fd: Int, buffer: Pointer, count: NativeLong, offset: Long): NativeLong
        fun write(fd: Int, buffer: Pointer, count: NativeLong): NativeLong
        fun pwrite(fd: Int, buffer: Pointer, count: NativeLong, offset: Long): NativeLong
        fun lseek(fd: Int, offset: Long, whence: Int): Long
        fun mkdir(path: String, mode: Int): Int
        fun unlink(path: String): Int
        fun rmdir(path: String): Int
        fun rename(from: String, to: String): Int
        fun renameat2(olddirfd: Int, oldpath: String, newdirfd: Int, newpath: String, flags: Int): Int
        fun statx(dirfd: Int, pathname: String, flags: Int, mask: Int, statxbuf: Pointer): Int
        fun fstatfs(fd: Int, buf: Pointer): Int
        fun fgetxattr(fd: Int, name: String, value: Pointer?, size: NativeLong): NativeLong
        fun clock_gettime(clkId: Int, tp: Pointer): Int
    }

    private val library: LinuxLibC by lazy {
        Native.load(Platform.C_LIBRARY_NAME, LinuxLibC::class.java)
    }

    fun requireSupported() {
        if (!Platform.isLinux() || Native.POINTER_SIZE != 8 || (!Platform.isIntel() && !Platform.isARM())) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
        LinuxOriginalCloseState.requireClean()
    }

    fun effectiveUid(): Int {
        requireSupported()
        val uid = library.geteuid()
        if (uid < 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return uid
    }

    fun readBootId(): String {
        requireSupported()
        val path = Path.of("/proc/sys/kernel/random/boot_id")
        val value = try {
            Files.readString(path, Charsets.US_ASCII).trim().lowercase()
        } catch (_: Exception) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        }
        if (!SelfOwnedInstalledIdentityGrammarV2.canonicalUuid(value)) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        return value
    }

    fun readBoottimeNanos(): Long {
        requireSupported()
        Memory(16L).use { tp ->
            if (library.clock_gettime(CLOCK_BOOTTIME, tp) != 0) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            val sec = tp.getLong(0L)
            val nsec = tp.getLong(8L)
            if (sec < 0L || nsec !in 0L..999_999_999L) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            return try {
                Math.addExact(Math.multiplyExact(sec, 1_000_000_000L), nsec)
            } catch (_: ArithmeticException) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }
    }

    fun readMachineId(): String {
        requireSupported()
        val candidates = listOf(Path.of("/etc/machine-id"), Path.of("/var/lib/dbus/machine-id"))
        for (candidate in candidates) {
            val fd = retryEintr { library.open(candidate.toString(), O_RDONLY or O_NOFOLLOW or O_CLOEXEC, 0) }
            if (fd < 0) continue
            val raw = try {
                val stamp = observeFdRaw(fd)
                if (stamp.kind != DesktopEntryKind.FILE || stamp.size !in 16L..256L) null
                else readBoundedFromFd(fd, stamp.size.toInt())
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { closeFdRaw(fd) }
            }
            val text = raw?.decodeToString()?.trim()?.lowercase()
            if (!text.isNullOrEmpty() && text.length in 16..128 && text.all { it in '0'..'9' || it in 'a'..'f' || it == '-' }) {
                return text
            }
        }
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    }

    fun observe(path: Path): DesktopStamp? {
        requireSupported()
        return statxStamp(AT_FDCWD, path.toString(), AT_SYMLINK_NOFOLLOW, allowMissing = true)
    }

    /** True kernel statx(fd, "", AT_EMPTY_PATH) observation without relying on procfs. */
    fun observeFd(fd: Int): DesktopStamp {
        requireSupported()
        return observeFdRaw(fd)
    }

    private fun observeFdRaw(fd: Int): DesktopStamp =
        statxStamp(fd, "", AT_EMPTY_PATH, allowMissing = false)
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)

    private fun statxStamp(dirfd: Int, pathname: String, flags: Int, allowMissing: Boolean): DesktopStamp? {
        Memory(STATX_SIZE).use { buf ->
            val rc = library.statx(dirfd, pathname, flags, STATX_BASIC_STATS, buf)
            if (rc != 0) {
                val error = Native.getLastError()
                if (allowMissing && error == ENOENT) return null
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            val mode = buf.getShort(STATX_MODE).toInt() and 0xffff
            val fileType = mode and 0xf000
            val kind = when (fileType) {
                0x4000 -> DesktopEntryKind.DIRECTORY
                0x8000 -> DesktopEntryKind.FILE
                else -> DesktopEntryKind.OTHER
            }
            // Reject group/world bits (0o077) AND setuid/setgid/sticky special bits (0o7000).
            val ownerOnly = (mode and 0xE3F) == 0
            val major = buf.getInt(STATX_DEV_MAJOR).toLong() and 0xffffffffL
            val minor = buf.getInt(STATX_DEV_MINOR).toLong() and 0xffffffffL
            val dev = makeLinuxDev(major, minor)
            if (dev < 0L) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val ino = buf.getLong(STATX_INO)
            val uid = buf.getInt(STATX_UID)
            val nlink = buf.getInt(STATX_NLINK).toLong() and 0xffffffffL
            val size = buf.getLong(STATX_FILE_SIZE)
            val mtime = buf.getLong(STATX_MTIME_SEC) * 1_000_000_000L + (buf.getInt(STATX_MTIME_NSEC).toLong() and 0xffffffffL)
            val ctime = buf.getLong(STATX_CTIME_SEC) * 1_000_000_000L + (buf.getInt(STATX_CTIME_NSEC).toLong() and 0xffffffffL)
            return DesktopStamp(
                volume = dev.toString(),
                fileId = ino.toString(),
                owner = uid.toString(),
                kind = kind,
                ownerOnly = ownerOnly,
                links = nlink,
                size = size,
                modified = mtime,
                changed = ctime,
            )
        }
    }

    /** Standard glibc 64-bit `gnu_dev_makedev(major, minor)` encoding matching POSIX `st_dev`. */
    private fun makeLinuxDev(major: Long, minor: Long): Long =
        ((major and 0xfffff000L) shl 32) or
            ((major and 0x00000fffL) shl 8) or
            ((minor and 0xffffff00L) shl 12) or
            (minor and 0x000000ffL)

    private fun statxMajorMinorOfFd(fd: Int): Pair<Long, Long> {
        Memory(STATX_SIZE).use { buf ->
            if (library.statx(fd, "", AT_EMPTY_PATH, STATX_BASIC_STATS, buf) != 0) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            val major = buf.getInt(STATX_DEV_MAJOR).toLong() and 0xffffffffL
            val minor = buf.getInt(STATX_DEV_MINOR).toLong() and 0xffffffffL
            return major to minor
        }
    }

    /** Refuses any file or directory carrying Linux POSIX extended ACLs. */
    fun requireNoExtendedAcl(fd: Int) {
        requireSupported()
        for (attr in arrayOf(ACL_ACCESS_XATTR, ACL_DEFAULT_XATTR)) {
            val size = library.fgetxattr(fd, attr, null, NativeLong(0L)).toLong()
            if (size >= 0L) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            val error = Native.getLastError()
            if (error != ENODATA && error != EOPNOTSUPP && error != ENOSYS) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }
    }

    /** Verifies local writable filesystem via `fstatfs(2)` and returns `(f_type, fsid0, fsid1)`. */
    private fun inspectLocalWritableFs(fd: Int): Triple<Long, Int, Int> {
        Memory(STATFS_SIZE).use { buf ->
            if (library.fstatfs(fd, buf) != 0) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            val fType = buf.getLong(STATFS_F_TYPE)
            val fFlags = buf.getLong(STATFS_F_FLAGS)
            if ((fFlags and ST_RDONLY) != 0L) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            if (fType in REMOTE_FS_MAGICS) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
            }
            val fsid0 = buf.getInt(STATFS_F_FSID)
            val fsid1 = buf.getInt(STATFS_F_FSID + 4L)
            return Triple(fType, fsid0, fsid1)
        }
    }

    fun openDirectory(path: Path): LinuxOriginalFd {
        requireSupported()
        val fd = retryEintr { library.open(path.toString(), O_RDONLY or O_DIRECTORY or O_NOFOLLOW or O_CLOEXEC, 0) }
        if (fd < 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return LinuxOriginalFd(fd, path)
    }

    fun openReadFile(path: Path): LinuxOriginalFd {
        requireSupported()
        val fd = retryEintr { library.open(path.toString(), O_RDONLY or O_NONBLOCK or O_NOFOLLOW or O_CLOEXEC, 0) }
        if (fd < 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return LinuxOriginalFd(fd, path)
    }

    fun openReadWriteFile(path: Path): LinuxOriginalFd {
        requireSupported()
        val fd = retryEintr { library.open(path.toString(), O_RDWR or O_NONBLOCK or O_NOFOLLOW or O_CLOEXEC, 0) }
        if (fd < 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return LinuxOriginalFd(fd, path)
    }

    fun openOrCreateOwnerOnlyLockFile(path: Path): LinuxOriginalFd {
        requireSupported()
        val fd = retryEintr {
            library.open(path.toString(), O_RDWR or O_CREAT or O_NOFOLLOW or O_CLOEXEC, FILE_MODE)
        }
        if (fd < 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val handle = LinuxOriginalFd(fd, path)
        try {
            val stamp = observeFd(handle.fd)
            if (stamp.kind != DesktopEntryKind.FILE || stamp.owner != effectiveUid().toString() || stamp.links != 1L) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            if (!stamp.ownerOnly) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            requireNoExtendedAcl(handle.fd)
            return handle
        } catch (failure: Throwable) {
            runCatching { handle.close() }
            throw failure
        }
    }

    fun createExclusiveFile(path: Path): LinuxOriginalFd? {
        requireSupported()
        val fd = retryEintr {
            library.open(path.toString(), O_RDWR or O_CREAT or O_EXCL or O_NOFOLLOW or O_CLOEXEC, FILE_MODE)
        }
        if (fd >= 0) {
            try {
                fchmod(fd, FILE_MODE)
                return LinuxOriginalFd(fd, path)
            } catch (failure: Throwable) {
                runCatching { closeFdRaw(fd) }
                runCatching { library.unlink(path.toString()) }
                throw failure
            }
        }
        val error = Native.getLastError()
        if (error == EEXIST) return null
        selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    fun mkdir(path: Path): Boolean {
        requireSupported()
        if (library.mkdir(path.toString(), DIRECTORY_MODE) == 0) {
            val dir = openDirectory(path)
            try {
                fchmod(dir.fd, DIRECTORY_MODE)
            } finally {
                dir.close()
            }
            return true
        }
        val error = Native.getLastError()
        if (error == EEXIST) return false
        selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    /**
     * Ensures [path] exists as a symlink-free, local, owner-only (`0700`), ACL-free directory owned
     * by `geteuid()`. Missing ancestors are created component-by-component without following symlinks
     * (and hardened via `fchmod(fd, 0700)` only when freshly created). Any pre-existing custody
     * directory with symlinks, foreign ownership, widened permissions, special mode bits, or POSIX
     * extended ACLs fails closed (`STATE_UNCERTAIN`) instead of silently repairing permissions.
     */
    fun ensureOwnerOnlyDirectoryTree(path: Path) {
        requireSupported()
        val normalized = path.toAbsolutePath().normalize()
        val uid = effectiveUid().toString()

        // Walk from root down to normalized so no ancestor symlink can redirect creation or lookup.
        var current = normalized.root ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        for (i in 0 until normalized.nameCount) {
            current = current.resolve(normalized.getName(i))
            val existing = observe(current)
            if (existing == null) {
                // Only create missing components; set 0700 via fd on newly created directories.
                val created = mkdir(current)
                if (!created) {
                    // Concurrent creation: verify it is a real directory (not a symlink).
                    val raced = observe(current) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                    if (raced.kind != DesktopEntryKind.DIRECTORY) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                    }
                }
            } else if (existing.kind != DesktopEntryKind.DIRECTORY) {
                // Symlink or non-directory anywhere in the chain -> refuse!
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }

        // Verify the resolved real path equals normalized (zero symlink redirection in ancestors).
        val real = try {
            normalized.toRealPath()
        } catch (_: Exception) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        if (real != normalized) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }

        // Verify leaf directory via O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC descriptor (never auto-repair!).
        val dirFd = openDirectory(normalized)
        try {
            val stamp = observeFd(dirFd.fd)
            if (stamp.kind != DesktopEntryKind.DIRECTORY || stamp.owner != uid || !stamp.ownerOnly) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            requireNoExtendedAcl(dirFd.fd)
            inspectLocalWritableFs(dirFd.fd)
        } finally {
            dirFd.close()
        }
    }

    /** Verifies an already-existing directory is symlink-free, local, owner-only `0700`, and ACL-free. */
    fun verifyOwnerOnlyDirectory(path: Path): DesktopStamp {
        requireSupported()
        val normalized = path.toAbsolutePath().normalize()
        val real = try {
            normalized.toRealPath()
        } catch (_: Exception) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        if (real != normalized) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val uid = effectiveUid().toString()
        val dirFd = openDirectory(normalized)
        return try {
            val stamp = observeFd(dirFd.fd)
            if (stamp.kind != DesktopEntryKind.DIRECTORY || stamp.owner != uid || !stamp.ownerOnly) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            requireNoExtendedAcl(dirFd.fd)
            inspectLocalWritableFs(dirFd.fd)
            stamp
        } finally {
            dirFd.close()
        }
    }

    fun fchmod(fd: Int, mode: Int) {
        requireSupported()
        if (library.fchmod(fd, mode) != 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    fun fsync(fd: Int) {
        requireSupported()
        while (true) {
            if (library.fsync(fd) == 0) return
            if (Native.getLastError() != EINTR) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    fun syncDirectoryPath(path: Path) {
        val dir = openDirectory(path)
        try {
            fsync(dir.fd)
        } finally {
            dir.close()
        }
    }

    fun flockExclusive(fd: Int): Boolean {
        requireSupported()
        while (true) {
            if (library.flock(fd, LOCK_EX or LOCK_NB) == 0) return true
            val error = Native.getLastError()
            if (error == EAGAIN) return false
            if (error != EINTR) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    fun flockExclusiveBlocking(fd: Int) {
        requireSupported()
        while (true) {
            if (library.flock(fd, LOCK_EX) == 0) return
            if (Native.getLastError() != EINTR) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    fun rewind(fd: Int) {
        requireSupported()
        if (library.lseek(fd, 0L, SEEK_SET) != 0L) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    fun transfer(fd: Int, buffer: ByteArray, offset: Int, length: Int, position: Long, write: Boolean): Int {
        requireSupported()
        desktopKnown(offset >= 0 && length >= 0 && offset <= buffer.size - length)
        if (length == 0) return 0
        Memory(length.toLong()).use { memory ->
            try {
                if (write) memory.write(0, buffer, offset, length)
                while (true) {
                    val count = when {
                        write && position >= 0 -> library.pwrite(fd, memory, NativeLong(length.toLong()), position).toLong()
                        write -> library.write(fd, memory, NativeLong(length.toLong())).toLong()
                        position >= 0 -> library.pread(fd, memory, NativeLong(length.toLong()), position).toLong()
                        else -> library.read(fd, memory, NativeLong(length.toLong())).toLong()
                    }
                    if (count >= 0) {
                        val n = count.toInt()
                        if (!write && n > 0) memory.read(0, buffer, offset, n)
                        return n
                    }
                    if (Native.getLastError() != EINTR) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                }
            } finally {
                memory.clear()
            }
        }
    }

    fun unlink(path: Path) {
        requireSupported()
        if (library.unlink(path.toString()) != 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    fun rmdir(path: Path) {
        requireSupported()
        if (library.rmdir(path.toString()) != 0) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    fun rename(from: Path, to: Path) {
        requireSupported()
        if (library.rename(from.toString(), to.toString()) != 0) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    fun closeFd(fd: Int) {
        if (!Platform.isLinux()) selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        closeFdRaw(fd)
    }

    private fun closeFdRaw(fd: Int) {
        // On Linux, close(2) always releases the descriptor even if EINTR occurs; never retry close(2).
        if (library.close(fd) != 0) {
            LinuxOriginalCloseState.poison()
            selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        }
    }

    /**
     * Canonical lowercase RFC-4122 UUID of the local writable filesystem holding the open descriptor
     * [fd]. Rejects read-only and network filesystems via `fstatfs(2)`. Prefers the real block-device
     * UUID from `/dev/disk/by-uuid` matched by `(major, minor)` from `statx`, then stable `f_fsid`
     * + machine-id + fs-type when running on overlayfs/container/tmpfs mounts without `/dev/disk/by-uuid`.
     */
    fun volumeUuidOfFd(fd: Int): String {
        requireSupported()
        val (major, minor) = statxMajorMinorOfFd(fd)
        val (fType, fsid0, fsid1) = inspectLocalWritableFs(fd)
        resolveBlockDeviceUuid(major, minor)?.let { return it }
        val machineId = readMachineId()
        // Prefer stable kernel f_fsid when non-zero; fall back to mount target + fType (never volatile st_dev alone).
        val fsidTag = if (fsid0 != 0 || fsid1 != 0) "fsid:$fsid0:$fsid1" else "type:$fType:mount:${findMountPointForMajorMinor(major, minor).orEmpty()}"
        val seed = "ukkera.linux-volume-uuid/v2\u0000$machineId\u0000$fType\u0000$fsidTag"
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.encodeToByteArray())
        digest[6] = ((digest[6].toInt() and 0x0f) or 0x50).toByte()
        digest[8] = ((digest[8].toInt() and 0x3f) or 0x80).toByte()
        val buffer = ByteBuffer.wrap(digest)
        return UUID(buffer.long, buffer.long).toString().lowercase().also { digest.fill(0) }
    }

    fun volumeUuid(path: Path): String {
        requireSupported()
        val normalized = path.toAbsolutePath().normalize()
        val stamp = observe(normalized) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val fd = if (stamp.kind == DesktopEntryKind.DIRECTORY) openDirectory(normalized) else openReadFile(normalized)
        return try {
            volumeUuidOfFd(fd.fd)
        } finally {
            fd.close()
        }
    }

    private fun resolveBlockDeviceUuid(major: Long, minor: Long): String? {
        val byUuid = Path.of("/dev/disk/by-uuid")
        if (!Files.isDirectory(byUuid)) return null
        val mountSource = findMountSourceForMajorMinor(major, minor) ?: return null
        val realSource = runCatching { Path.of(mountSource).toRealPath() }.getOrNull() ?: return null
        return runCatching {
            Files.list(byUuid).use { stream ->
                stream.toList().firstOrNull { entry ->
                    val name = entry.fileName.toString().lowercase()
                    SelfOwnedInstalledIdentityGrammarV2.canonicalUuid(name) &&
                        runCatching { entry.toRealPath() == realSource }.getOrDefault(false)
                }?.fileName?.toString()?.lowercase()
            }
        }.getOrNull()
    }

    private fun unescapeMountinfoField(raw: String): String =
        raw.replace("\\040", " ")
            .replace("\\011", "\t")
            .replace("\\012", "\n")
            .replace("\\134", "\\")

    private fun findMountSourceForMajorMinor(major: Long, minor: Long): String? {
        val expected = "$major:$minor"
        return runCatching {
            Files.readAllLines(Path.of("/proc/self/mountinfo")).firstNotNullOfOrNull { line ->
                val parts = line.split(' ')
                if (parts.size < 10 || parts[2] != expected) return@firstNotNullOfOrNull null
                val sep = parts.indexOf("-")
                if (sep >= 0 && sep + 2 < parts.size) {
                    unescapeMountinfoField(parts[sep + 2]).takeIf { it.startsWith("/") }
                } else null
            }
        }.getOrNull()
    }

    private fun findMountPointForMajorMinor(major: Long, minor: Long): String? {
        val expected = "$major:$minor"
        return runCatching {
            Files.readAllLines(Path.of("/proc/self/mountinfo")).firstNotNullOfOrNull { line ->
                val parts = line.split(' ')
                if (parts.size >= 5 && parts[2] == expected) unescapeMountinfoField(parts[4]) else null
            }
        }.getOrNull()
    }

    fun writeAtomicOwnerOnlyFile(target: Path, bytes: ByteArray) {
        requireSupported()
        val parent = target.parent ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val temp = parent.resolve(".${target.fileName}.${JvmP256Primitives.newId().value}.tmp")
        val fd = createExclusiveFile(temp) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        try {
            writeAllToFd(fd.fd, bytes)
            fsync(fd.fd)
        } catch (failure: Throwable) {
            runCatching { fd.close() }
            runCatching { Files.deleteIfExists(temp) }
            throw failure
        }
        fd.close()
        try {
            rename(temp, target)
            syncDirectoryPath(parent)
        } catch (failure: Throwable) {
            runCatching { Files.deleteIfExists(temp) }
            throw failure
        }
    }

    /**
     * Atomically creates [target] with `0600` permissions if absent without EVER creating a
     * `st_nlink == 2` hard link: uses `renameat2(..., RENAME_NOREPLACE)` (kernel-atomic, `nlink == 1`),
     * falling back on `ENOSYS`/`EINVAL` filesystems to `O_CREAT | O_EXCL` write+fsync (caller must
     * hold the vault flock for cross-process exclusion).
     */
    fun createAtomicIfAbsentOwnerOnlyFile(target: Path, bytes: ByteArray): Boolean {
        requireSupported()
        val parent = target.parent ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val temp = parent.resolve(".${target.fileName}.${JvmP256Primitives.newId().value}.tmp")
        val fd = createExclusiveFile(temp) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        try {
            writeAllToFd(fd.fd, bytes)
            fsync(fd.fd)
        } catch (failure: Throwable) {
            runCatching { fd.close() }
            runCatching { Files.deleteIfExists(temp) }
            throw failure
        }
        fd.close()
        val rc = library.renameat2(AT_FDCWD, temp.toString(), AT_FDCWD, target.toString(), RENAME_NOREPLACE)
        if (rc == 0) {
            syncDirectoryPath(parent)
            return true
        }
        val err = Native.getLastError()
        runCatching { Files.deleteIfExists(temp) }
        if (err == EEXIST) return false
        if (err == ENOSYS || err == EINVAL || err == EOPNOTSUPP) {
            // Fallback for filesystems without RENAME_NOREPLACE: create target directly via O_CREAT|O_EXCL.
            val direct = createExclusiveFile(target) ?: return false
            try {
                writeAllToFd(direct.fd, bytes)
                fsync(direct.fd)
                direct.close()
                syncDirectoryPath(parent)
                return true
            } catch (failure: Throwable) {
                runCatching { direct.close() }
                runCatching { Files.deleteIfExists(target) }
                throw failure
            }
        }
        selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    /**
     * Symlink-free (`O_NOFOLLOW | O_CLOEXEC`), fstat-verified, ACL-free, bounded read of an
     * owner-only regular file. Eliminates TOCTOU between stat and read.
     */
    fun readOwnerOnlyRegularFileIfPresent(path: Path, maxBytes: Int): ByteArray? {
        requireSupported()
        require(maxBytes >= 0)
        val fd = retryEintr { library.open(path.toString(), O_RDONLY or O_NONBLOCK or O_NOFOLLOW or O_CLOEXEC, 0) }
        if (fd < 0) {
            val error = Native.getLastError()
            if (error == ENOENT) return null
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val handle = LinuxOriginalFd(fd, path)
        return try {
            val stamp = observeFd(handle.fd)
            if (stamp.kind != DesktopEntryKind.FILE ||
                stamp.owner != effectiveUid().toString() ||
                !stamp.ownerOnly ||
                stamp.links != 1L ||
                stamp.size !in 0L..maxBytes.toLong()
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            requireNoExtendedAcl(handle.fd)
            readBoundedFromFd(handle.fd, stamp.size.toInt())
        } finally {
            handle.close()
        }
    }

    fun verifyOwnerOnlyRegularFile(path: Path) {
        val fd = openReadFile(path)
        try {
            val stamp = observeFd(fd.fd)
            if (stamp.kind != DesktopEntryKind.FILE ||
                stamp.owner != effectiveUid().toString() ||
                !stamp.ownerOnly ||
                stamp.links != 1L
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            requireNoExtendedAcl(fd.fd)
        } finally {
            fd.close()
        }
    }

    private fun writeAllToFd(fd: Int, bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            val written = transfer(fd, bytes, offset, bytes.size - offset, -1L, write = true)
            desktopKnown(written > 0 && written <= bytes.size - offset)
            offset += written
        }
    }

    private fun readBoundedFromFd(fd: Int, expectedSize: Int): ByteArray {
        if (expectedSize == 0) return ByteArray(0)
        val out = ByteArray(expectedSize)
        var offset = 0
        while (offset < expectedSize) {
            val n = transfer(fd, out, offset, expectedSize - offset, -1L, write = false)
            if (n <= 0) {
                out.fill(0)
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            offset += n
        }
        // Verify EOF so a concurrently growing file cannot silently truncate.
        val probe = ByteArray(1)
        if (transfer(fd, probe, 0, 1, -1L, write = false) != 0) {
            out.fill(0)
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        return out
    }

    private inline fun retryEintr(call: () -> Int): Int {
        while (true) {
            val result = call()
            if (result >= 0 || Native.getLastError() != EINTR) return result
        }
    }
}

internal class LinuxOriginalFd(private val rawFd: Int, val path: Path) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    val fd: Int
        get() {
            LinuxOriginalCloseState.requireClean()
            if (closed.get()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            return rawFd
        }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            LinuxOriginalNative.closeFd(rawFd)
        }
    }

    override fun toString(): String = "LinuxOriginalFd([REDACTED])"
}

/**
 * Genuine Linux kernel boot-session observer backed by `/proc/sys/kernel/random/boot_id` and
 * `clock_gettime(CLOCK_BOOTTIME)` (monotonic, suspend-inclusive, synchronized, permanently retiring
 * on any failure or boot-session change with zero `System.nanoTime()` fallback).
 */
internal class LinuxOriginalBootSession private constructor(
    val identity: SelfOwnedNativeBootSessionV2.Linux,
    initialBoottimeNanos: Long,
) {
    private var lastBoottimeNanos: Long = initialBoottimeNanos
    private var retired: Boolean = false

    @Synchronized
    fun elapsedRealtimeNanos(): Long {
        if (retired) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        return try {
            val before = LinuxOriginalNative.readBootId()
            if (before != identity.bootSessionUuid) {
                retired = true
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            val now = LinuxOriginalNative.readBoottimeNanos()
            val after = LinuxOriginalNative.readBootId()
            if (after != identity.bootSessionUuid || now < lastBoottimeNanos) {
                retired = true
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            lastBoottimeNanos = now
            now
        } catch (failure: Throwable) {
            retired = true
            throw failure
        }
    }

    fun elapsedMillis(): Long = (elapsedRealtimeNanos() / 1_000_000L).coerceAtLeast(1L)

    override fun toString(): String = "LinuxOriginalBootSession([REDACTED])"

    companion object {
        fun observe(): LinuxOriginalBootSession {
            LinuxOriginalNative.requireSupported()
            val before = LinuxOriginalNative.readBootId()
            val now = LinuxOriginalNative.readBoottimeNanos()
            val after = LinuxOriginalNative.readBootId()
            if (before != after) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            return LinuxOriginalBootSession(
                identity = SelfOwnedNativeBootSessionV2.Linux(before),
                initialBoottimeNanos = now,
            )
        }
    }
}

/** Linux running-process identity verification (effective UID + fixed installation identifier). */
public object LinuxInstalledApplicationIdentity {
    public fun observeService(signingIdentifier: String): SelfOwnedInstalledIdentityResultV2<SelfOwnedLinuxServiceIdentityV2> {
        if (!Platform.isLinux() || Native.POINTER_SIZE != 8 || (!Platform.isIntel() && !Platform.isARM())) {
            return SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PLATFORM_MISMATCH)
        }
        if (!SelfOwnedInstalledIdentityGrammarV2.signingIdentifier(signingIdentifier)) {
            return SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_GRAMMAR)
        }
        val uid = runCatching { LinuxOriginalNative.effectiveUid() }.getOrElse {
            return SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        }
        return SelfOwnedInstalledIdentityResultV2.Data(SelfOwnedLinuxServiceIdentityV2(signingIdentifier, uid))
    }

    public fun observeUi(applicationIdentifier: String): SelfOwnedInstalledIdentityResultV2<SelfOwnedLinuxUiIdentityV2> {
        if (!Platform.isLinux() || Native.POINTER_SIZE != 8 || (!Platform.isIntel() && !Platform.isARM())) {
            return SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PLATFORM_MISMATCH)
        }
        if (!SelfOwnedInstalledIdentityGrammarV2.signingIdentifier(applicationIdentifier)) {
            return SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_GRAMMAR)
        }
        val uid = runCatching { LinuxOriginalNative.effectiveUid() }.getOrElse {
            return SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        }
        return SelfOwnedInstalledIdentityResultV2.Data(SelfOwnedLinuxUiIdentityV2(applicationIdentifier, uid))
    }

    public fun captureService(expected: SelfOwnedLinuxServiceIdentityV2): SelfOwnedInstalledIdentityResultV2<SelfOwnedLinuxServiceIdentityV2> {
        val observed = observeService(expected.signingIdentifier)
        return when (observed) {
            is SelfOwnedInstalledIdentityResultV2.Refused -> observed
            is SelfOwnedInstalledIdentityResultV2.Data -> if (observed.value == expected) observed else
                SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_IDENTITY_MISMATCH)
        }
    }

    public fun captureUi(expected: SelfOwnedLinuxUiIdentityV2): SelfOwnedInstalledIdentityResultV2<SelfOwnedLinuxUiIdentityV2> {
        val observed = observeUi(expected.signingIdentifier)
        return when (observed) {
            is SelfOwnedInstalledIdentityResultV2.Refused -> observed
            is SelfOwnedInstalledIdentityResultV2.Data -> if (observed.value == expected) observed else
                SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_IDENTITY_MISMATCH)
        }
    }
}
