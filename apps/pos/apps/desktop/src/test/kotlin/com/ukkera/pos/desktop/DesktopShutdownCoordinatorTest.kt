package com.ukkera.pos.desktop

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopShutdownCoordinatorTest {
    @Test
    fun normalExitBeforeJvmShutdownSkipsTriggerAndFallbackButRunsEdtFenceAndFlushes() {
        val coordinator = DesktopShutdownCoordinator()
        val fakeEdt = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "fake-edt-normal").apply { isDaemon = true }
        }
        try {
            val triggerCount = AtomicInteger(0)
            val edtTasks = AtomicInteger(0)
            val fallbackDisposed = AtomicBoolean(false)
            val flushed = AtomicBoolean(false)

            coordinator.onShellReady { triggerCount.incrementAndGet() }
            coordinator.markShellExited()

            coordinator.onJvmShutdown(
                timeoutMillis = 500L,
                edtFenceMillis = 500L,
                postToEdt = { task ->
                    edtTasks.incrementAndGet()
                    fakeEdt.execute(task)
                },
                disposeFallbackWindows = { fallbackDisposed.set(true) },
                flushDiagnostics = { flushed.set(true) },
            )

            assertEquals(0, triggerCount.get(), "Already-exited shell must not re-invoke exit trigger")
            assertFalse(fallbackDisposed.get(), "Already-exited shell must not invoke fallback disposal")
            assertEquals(1, edtTasks.get(), "Final EDT drain fence must still execute once")
            assertTrue(flushed.get(), "Diagnostics must be flushed on JVM shutdown")
            assertTrue(coordinator.isJvmShutdownInProgress())
        } finally {
            fakeEdt.shutdownNow()
        }
    }

    @Test
    fun sigtermWhileShellReadyPostsExitTriggerToEdtRunsFenceThenFlushes() {
        val coordinator = DesktopShutdownCoordinator()
        val fakeEdt = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "fake-edt-sigterm").apply { isDaemon = true }
        }
        try {
            val events = CopyOnWriteArrayList<String>()
            val fallbackDisposed = AtomicBoolean(false)

            coordinator.onShellReady {
                events.add("trigger:${Thread.currentThread().name}")
                coordinator.markShellExited()
            }

            coordinator.onJvmShutdown(
                timeoutMillis = 2_000L,
                edtFenceMillis = 500L,
                postToEdt = { task ->
                    fakeEdt.execute {
                        events.add("edt_task:${Thread.currentThread().name}")
                        task.run()
                    }
                },
                disposeFallbackWindows = { fallbackDisposed.set(true) },
                flushDiagnostics = { events.add("flush") },
            )

            assertFalse(fallbackDisposed.get(), "Clean shell exit before timeout must not invoke fallback disposal")
            assertEquals(
                listOf(
                    "edt_task:fake-edt-sigterm",
                    "trigger:fake-edt-sigterm",
                    "edt_task:fake-edt-sigterm",
                    "flush",
                ),
                events.toList(),
                "Shutdown must post trigger on EDT, drain final EDT fence, then flush diagnostics",
            )
        } finally {
            fakeEdt.shutdownNow()
        }
    }

    @Test
    fun sigtermBeforeShellReadyInvokesTriggerOnceImmediatelyWhenShellRegisters() {
        val coordinator = DesktopShutdownCoordinator()
        val fakeEdt = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "fake-edt-early").apply { isDaemon = true }
        }
        val shutdownDone = CountDownLatch(1)
        try {
            val firstTriggerCalls = AtomicInteger(0)
            val secondTriggerCalls = AtomicInteger(0)
            val fallbackDisposed = AtomicBoolean(false)
            val flushed = AtomicBoolean(false)

            val hookThread = Thread({
                try {
                    coordinator.onJvmShutdown(
                        timeoutMillis = 2_000L,
                        edtFenceMillis = 500L,
                        postToEdt = fakeEdt::execute,
                        disposeFallbackWindows = { fallbackDisposed.set(true) },
                        flushDiagnostics = { flushed.set(true) },
                    )
                } finally {
                    shutdownDone.countDown()
                }
            }, "test-sigterm-hook")
            hookThread.start()

            val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            while (!coordinator.isJvmShutdownInProgress() && System.nanoTime() < deadlineNanos) {
                Thread.sleep(5L)
            }
            assertTrue(coordinator.isJvmShutdownInProgress(), "Shutdown hook must set shutdown flag before waiting")

            coordinator.onShellReady {
                firstTriggerCalls.incrementAndGet()
                coordinator.markShellExited()
            }
            coordinator.onShellReady {
                secondTriggerCalls.incrementAndGet()
            }

            assertTrue(shutdownDone.await(3, TimeUnit.SECONDS), "Shutdown hook must unblock once shell exits")
            assertEquals(1, firstTriggerCalls.get(), "Registered trigger must execute immediately once")
            assertEquals(0, secondTriggerCalls.get(), "Subsequent registration after trigger/exit must not re-fire")
            assertFalse(fallbackDisposed.get(), "Prompt shell exit must not invoke fallback disposal")
            assertTrue(flushed.get(), "Diagnostics must be flushed")
        } finally {
            fakeEdt.shutdownNow()
        }
    }

    @Test
    fun sigtermTimeoutTriggersFallbackWindowDisposalBeforeFinalFenceAndFlush() {
        val coordinator = DesktopShutdownCoordinator()
        val fakeEdt = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "fake-edt-timeout").apply { isDaemon = true }
        }
        try {
            val events = CopyOnWriteArrayList<String>()
            val triggerCount = AtomicInteger(0)

            coordinator.onShellReady {
                triggerCount.incrementAndGet()
                events.add("trigger_hung")
                // Intentionally never calls markShellExited() to exercise timeout fallback.
            }

            coordinator.onJvmShutdown(
                timeoutMillis = 60L,
                edtFenceMillis = 500L,
                postToEdt = { task ->
                    fakeEdt.execute {
                        task.run()
                        events.add("edt_completed")
                    }
                },
                disposeFallbackWindows = { events.add("fallback_dispose") },
                flushDiagnostics = { events.add("flush") },
            )

            assertEquals(1, triggerCount.get(), "Exit trigger must still be invoked once before timing out")
            val fallbackIdx = events.indexOf("fallback_dispose")
            val lastEdtIdx = events.lastIndexOf("edt_completed")
            val flushIdx = events.indexOf("flush")
            assertTrue(fallbackIdx >= 0, "Fallback window disposal must execute on timeout")
            assertTrue(lastEdtIdx > fallbackIdx, "Final EDT drain fence must complete after fallback disposal")
            assertTrue(flushIdx > lastEdtIdx, "Diagnostics flush must execute after final EDT fence")
        } finally {
            fakeEdt.shutdownNow()
        }
    }

    @Test
    fun isJvmShutdownInProgressRemainsFalseUntilJvmShutdownHookStarts() {
        val coordinator = DesktopShutdownCoordinator()
        assertFalse(coordinator.isJvmShutdownInProgress())

        coordinator.onShellReady { coordinator.markShellExited() }
        assertFalse(coordinator.isJvmShutdownInProgress())

        coordinator.markShellExited()
        assertFalse(coordinator.isJvmShutdownInProgress())

        val observedInsideFlush = AtomicBoolean(false)
        coordinator.onJvmShutdown(
            timeoutMillis = 100L,
            edtFenceMillis = 0L,
            postToEdt = { it.run() },
            disposeFallbackWindows = {},
            flushDiagnostics = { observedInsideFlush.set(coordinator.isJvmShutdownInProgress()) },
        )

        assertTrue(observedInsideFlush.get(), "Flag must be true while shutdown hook is executing")
        assertTrue(coordinator.isJvmShutdownInProgress(), "Flag must stay true after shutdown hook finishes")
    }
}
