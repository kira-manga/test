package com.ukkera.pos.desktop

import com.ukkera.pos.diagnostics.PosDiag
import java.awt.EventQueue
import java.awt.Window
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Coordinates graceful Compose/Skiko window teardown when the JVM receives SIGTERM/SIGINT so
 * Skiko/Skia C++ static destructors never race an active AWT/SkiaLayer render or dispose pass
 * (#872). Avoids `sun.misc.Signal` (`jdk.unsupported` is omitted by jpackage).
 */
internal class DesktopShutdownCoordinator {
    private val jvmShutdownInProgress = AtomicBoolean(false)
    private val exitTriggered = AtomicBoolean(false)
    private val shellExited = CountDownLatch(1)
    private val exitTrigger = AtomicReference<(() -> Unit)?>(null)

    fun isJvmShutdownInProgress(): Boolean = jvmShutdownInProgress.get()

    fun onShellReady(trigger: () -> Unit) {
        if (shellExited.count == 0L) return
        exitTrigger.set(trigger)
        if (jvmShutdownInProgress.get()) {
            val claimed = exitTrigger.getAndSet(null)
            if (claimed != null && exitTriggered.compareAndSet(false, true)) {
                runCatching { claimed() }
            }
        }
    }

    fun markShellExited() {
        exitTrigger.set(null)
        shellExited.countDown()
    }

    fun onJvmShutdown(
        timeoutMillis: Long = DEFAULT_SHELL_EXIT_TIMEOUT_MILLIS,
        edtFenceMillis: Long = DEFAULT_EDT_FENCE_MILLIS,
        postToEdt: (Runnable) -> Unit = EventQueue::invokeLater,
        disposeFallbackWindows: () -> Unit = { disposeAllAwtWindowsOnEdt(postToEdt, DEFAULT_FALLBACK_DISPOSE_MILLIS) },
        flushDiagnostics: () -> Unit = { runCatching { PosDiag.flushBlockingForTest() } },
    ) {
        jvmShutdownInProgress.set(true)
        try {
            if (shellExited.count > 0L) {
                val claimed = exitTrigger.getAndSet(null)
                if (claimed != null && exitTriggered.compareAndSet(false, true)) {
                    runCatching {
                        postToEdt(Runnable { runCatching { claimed() } })
                    }
                }
                val exited = try {
                    shellExited.await(timeoutMillis, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    shellExited.count == 0L
                }
                if (!exited) {
                    runCatching { disposeFallbackWindows() }
                }
            }
            drainEdtFence(postToEdt, edtFenceMillis)
        } finally {
            runCatching { flushDiagnostics() }
        }
    }

    private fun disposeAllAwtWindowsOnEdt(
        postToEdt: (Runnable) -> Unit,
        timeoutMillis: Long,
    ) {
        val disposed = CountDownLatch(1)
        val posted = runCatching {
            postToEdt(Runnable {
                try {
                    for (window in Window.getWindows()) {
                        runCatching {
                            window.isVisible = false
                            window.dispose()
                        }
                    }
                } finally {
                    disposed.countDown()
                }
            })
        }.isSuccess
        if (posted) {
            try {
                disposed.await(timeoutMillis, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                // Bounded fallback best-effort; continue to EDT fence and diagnostic flush.
            }
        }
    }

    private fun drainEdtFence(
        postToEdt: (Runnable) -> Unit,
        edtFenceMillis: Long,
    ) {
        if (edtFenceMillis <= 0L) return
        val fence = CountDownLatch(1)
        val posted = runCatching {
            postToEdt(Runnable { fence.countDown() })
        }.isSuccess
        if (posted) {
            try {
                fence.await(edtFenceMillis, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                // Bounded drain best-effort.
            }
        }
    }

    internal companion object {
        const val DEFAULT_SHELL_EXIT_TIMEOUT_MILLIS: Long = 5_000L
        const val DEFAULT_EDT_FENCE_MILLIS: Long = 500L
        const val DEFAULT_FALLBACK_DISPOSE_MILLIS: Long = 500L
    }
}
