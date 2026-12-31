package com.ukkera.pos.security

import android.os.Process
import android.os.SystemClock
import android.system.ErrnoException
import android.util.Log

/** Android process facts for the shared owner work: same behavior as the original inline calls. */
internal object AndroidSelfOwnedProcess : SelfOwnedProcessPlatform {
    override fun pid(): Int = Process.myPid()
    override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.AndroidUid(Process.myUid())
    override fun elapsedMillis(): Long = SystemClock.elapsedRealtime()
    override fun elapsedRealtimeNanos(): Long = SystemClock.elapsedRealtimeNanos()
    override fun passwordKeyFactory(): javax.crypto.SecretKeyFactory = AndroidNativePasswordKeyDerivation.secretKeyFactory()
    override fun terminate(pid: Int) {
        try { Process.killProcess(pid) } catch (_: Throwable) { /* lease remains held */ }
        try { Process.sendSignal(pid, 9) } catch (_: Throwable) { /* no replacement is admitted */ }
    }
    override fun info(message: String) {
        if (java.lang.Boolean.getBoolean("ukkera.lan.verifierDiagnostics")) {
            Log.i("UkkeraNativeOwner", message)
        }
    }
    override fun warn(message: String) {
        try { Log.w("UkkeraNativeOwner", message) } catch (_: Throwable) {}
        try { com.ukkera.pos.diagnostics.PosDiag.warn("native.owner", "warning", message = message) } catch (_: Throwable) {}
    }
    override fun fatalSync(message: String) {
        try { Log.e("UkkeraNativeOwner", message) } catch (_: Throwable) {}
        try { com.ukkera.pos.diagnostics.PosDiag.fatal("native.owner", "fatal", message = message) } catch (_: Throwable) {}
    }
    override fun recordExclusionBeforeTerminate(message: String): Boolean {
        try {
            Log.e("UkkeraNativeOwner", message)
        } catch (_: Throwable) {
            /* Best-effort synchronous diagnostic before SIGKILL. */
        }
        try {
            com.ukkera.pos.diagnostics.PosDiag.fatal("native.owner", "process_exclusion", message = message)
        } catch (_: Throwable) {
            /* Best-effort synchronous diagnostic before SIGKILL. */
        }
        return true
    }
    override fun errno(failure: Throwable): Int? = (failure as? ErrnoException)?.errno
}
