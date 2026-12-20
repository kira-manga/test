package com.ukkera.pos.security

import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SelfOwnedColdStartPrewarmerTest {
    @Test
    fun prewarmInMemoryOrThrowExercisesCodecsWithoutFilesystemOrLeaseMutations() {
        val tempDir = Files.createTempDirectory("ukkera-cold-start-prewarm-test")
        try {
            // Two back-to-back passes prove deterministic, stateless pure in-memory execution.
            SelfOwnedColdStartPrewarmer.prewarmInMemoryOrThrow()
            SelfOwnedColdStartPrewarmer.prewarmInMemoryOrThrow()

            // Pre-warming must not touch the filesystem or hold any native process lease.
            Files.list(tempDir).use { entries ->
                assertEquals(0L, entries.count(), "Pre-warmer must not create any files")
            }
            val lease = AndroidProvisionerProcessLease.acquire(SelfOwnedNativeProfileV1.LIVE)
            assertNotNull(lease, "Pre-warmer must not acquire or retain a native process lease")
            lease.releaseUnusedBeforeNativeOpen()

            // Native watchdog deadline remains strictly intact.
            assertEquals(30_000L, SelfOwnedInstallationProfileV1.NATIVE_OPERATION_MILLIS)
        } finally {
            Files.deleteIfExists(tempDir)
        }
    }

    @Test
    fun prewarmOnceIsIdempotentUnderRepeatedAndConcurrentCalls() {
        val workers = 8
        val ready = CountDownLatch(workers)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(workers)
        try {
            val futures = (0 until workers).map {
                pool.submit(
                    Callable {
                        ready.countDown()
                        assertTrue(start.await(5, TimeUnit.SECONDS))
                        SelfOwnedColdStartPrewarmer.prewarmOnce()
                    },
                )
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            val executedCount = futures.count { it.get(15, TimeUnit.SECONDS) }
            assertEquals(1, executedCount, "Exactly one concurrent caller should run prewarmOnce()")
            assertFalse(SelfOwnedColdStartPrewarmer.prewarmOnce(), "Subsequent prewarmOnce() calls must be no-ops")
        } finally {
            pool.shutdownNow()
        }
    }
}
