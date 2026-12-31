package com.ukkera.pos.security

/**
 * OS process facts and diagnostics for the shared native owner work/watchdog. Android supplies
 * Process/SystemClock/Log; desktop supplies ProcessHandle and its own boot-including monotonic clock.
 * Every value is an observation; nothing here grants authority.
 */
internal interface SelfOwnedProcessPlatform {
    fun pid(): Int
    /** Actual OS principal of this process (Android UID, Windows user SID or macOS uid). */
    fun principal(): SelfOwnedProcessPrincipal
    /** Same-boot monotonic milliseconds, including suspended time where the OS supports it. */
    fun elapsedMillis(): Long
    /** OS monotonic nanoseconds that keep counting across sleep (Android elapsedRealtimeNanos). */
    fun elapsedRealtimeNanos(): Long
    /** Fresh caller-owned UTF-8 PBKDF2-HMAC-SHA256 factory. */
    fun passwordKeyFactory(): javax.crypto.SecretKeyFactory
    /** Best-effort self-termination of the exact current process; never another PID. */
    fun terminate(pid: Int)
    fun info(message: String)
    fun warn(message: String)
    /**
     * Synchronous fatal diagnostic flush for custody/Room faults that precede process exclusion
     * (`Runtime.getRuntime().halt(70)` / `SIGKILL`). Must never block on async queues or throw.
     */
    fun fatalSync(message: String) = warn(message)
    /**
     * Optional synchronous pre-halt diagnostic flush for platforms whose [terminate] calls
     * `Runtime.getRuntime().halt(70)` / `SIGKILL` immediately (where an asynchronous coroutine warn
     * would always lose the race). Must never block or throw; returns true when already emitted.
     */
    fun recordExclusionBeforeTerminate(message: String): Boolean = false
    /** Native errno of a platform exception, when it carries one. */
    fun errno(failure: Throwable): Int? = null
}

/** Exact owner of a retained original Room close (the native installation lifetime). */
internal interface SelfOwnedOriginalRoomCloseOwner {
    fun requireOriginalRoomCloseOwner(driver: Any)
}
