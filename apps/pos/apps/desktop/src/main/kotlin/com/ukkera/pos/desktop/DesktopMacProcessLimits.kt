package com.ukkera.pos.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Structure

/**
 * Raises the macOS per-process soft open-file descriptor limit (`RLIMIT_NOFILE`) above Darwin's
 * 256-FD LaunchAgent/LaunchServices default so the Master service and paired Client can retain
 * all physical journal directory descriptors (128+ catalogue slots plus Room, Keychain, IPC and
 * JVM JAR handles) without exhausting `EMFILE`.
 *
 * Raising `rlim_cur` within `rlim_max` is a standard unprivileged POSIX operation, never alters
 * `rlim_max`, never weakens security/authority boundaries, and is a no-op outside macOS.
 */
internal object DesktopMacProcessLimits {
    internal const val DARWIN_RLIMIT_NOFILE: Int = 8
    internal const val TARGET_SOFT_OPEN_FILES: Long = 4096L
    internal const val DARWIN_OPEN_MAX: Long = 10_240L

    @Structure.FieldOrder("rlim_cur", "rlim_max")
    internal open class Rlimit : Structure() {
        @JvmField var rlim_cur: Long = 0L
        @JvmField var rlim_max: Long = 0L
    }

    internal interface LimitSyscall {
        fun getOpenFileLimits(): Pair<Long, Long>?
        fun setOpenFileLimits(soft: Long, hard: Long): Boolean
    }

    private interface DarwinLibC : Library {
        fun getrlimit(resource: Int, rlp: Rlimit): Int
        fun setrlimit(resource: Int, rlp: Rlimit): Int
    }

    private object DarwinLimitSyscall : LimitSyscall {
        private val libc: DarwinLibC by lazy { Native.load("System", DarwinLibC::class.java) }

        override fun getOpenFileLimits(): Pair<Long, Long>? {
            val current = Rlimit()
            if (libc.getrlimit(DARWIN_RLIMIT_NOFILE, current) != 0) return null
            return current.rlim_cur to current.rlim_max
        }

        override fun setOpenFileLimits(soft: Long, hard: Long): Boolean {
            val updated = Rlimit().apply {
                rlim_cur = soft
                rlim_max = hard
            }
            return libc.setrlimit(DARWIN_RLIMIT_NOFILE, updated) == 0
        }
    }

    /**
     * Computes the desired new `rlim_cur`, or `null` if the current soft limit is already at least
     * [desiredMinimum] or cannot be raised within [currentHard]. Handles unsigned `rlim_t` values
     * (including `RLIM_INFINITY` as `Long.MAX_VALUE` or negative 64-bit unsigned sentinels).
     */
    internal fun computeTargetSoftLimit(
        currentSoft: Long,
        currentHard: Long,
        desiredMinimum: Long = TARGET_SOFT_OPEN_FILES,
    ): Long? {
        require(desiredMinimum in 1L..DARWIN_OPEN_MAX) { "Desired soft limit out of Darwin bounds" }
        val soft = currentSoft.toULong()
        val hard = currentHard.toULong()
        val desired = desiredMinimum.toULong()
        if (soft >= desired) return null
        val capped = minOf(desired, hard, DARWIN_OPEN_MAX.toULong())
        if (capped <= soft) return null
        return capped.toLong()
    }

    internal fun raiseOpenFileLimit(
        isMac: Boolean,
        syscall: LimitSyscall,
        desiredMinimum: Long = TARGET_SOFT_OPEN_FILES,
    ): Long? {
        if (!isMac) return null
        val (soft, hard) = syscall.getOpenFileLimits() ?: return null
        val target = computeTargetSoftLimit(soft, hard, desiredMinimum) ?: return null
        return if (syscall.setOpenFileLimits(target, hard)) target else null
    }

    /** Best-effort startup call on macOS; never crashes startup on restricted environments. */
    fun raiseOpenFileLimitIfNeeded(): Long? =
        runCatching { raiseOpenFileLimit(Platform.isMac(), DarwinLimitSyscall) }.getOrNull()
}
