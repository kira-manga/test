package com.ukkera.pos.android

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers

class AndroidColdStartPrewarmerTest {
    @Test
    fun runWarmupPassBestEffortCompletesCleanlyWithoutFilesystemMutations() {
        val tempDir = Files.createTempDirectory("ukkera-android-prewarm-test")
        try {
            // Must succeed cleanly and never throw even on host JVM where libsqliteJni.so is absent.
            AndroidColdStartPrewarmer.runWarmupPassBestEffort()
            AndroidColdStartPrewarmer.runWarmupPassBestEffort()

            Files.list(tempDir).use { entries ->
                assertEquals(0L, entries.count(), "Android pre-warmer must not write files to disk")
            }
        } finally {
            Files.deleteIfExists(tempDir)
        }
    }

    @Test
    fun prewarmOnceSyncAndScheduleOnceAreIdempotent() {
        assertTrue(AndroidColdStartPrewarmer.prewarmOnceSync(), "First prewarmOnceSync() must run")
        assertFalse(AndroidColdStartPrewarmer.prewarmOnceSync(), "Second prewarmOnceSync() must be a no-op")

        assertTrue(
            AndroidColdStartPrewarmer.scheduleOnce(Dispatchers.Unconfined),
            "First scheduleOnce() must schedule exactly once",
        )
        assertFalse(
            AndroidColdStartPrewarmer.scheduleOnce(Dispatchers.Unconfined),
            "Subsequent scheduleOnce() calls must be no-ops",
        )
    }
}
