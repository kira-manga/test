package com.ukkera.pos.security

import com.sun.jna.Platform
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Direct unit tests for Linux POSIX `statx` / `DesktopFiles.databaseIdentity()` / `CLOCK_BOOTTIME` / wire IDs. */
class LinuxNativeCustodyTest {

    @Test
    fun linuxNativePlatformWireIdLeavesWireId3UnassignedAndMapsWireId4ToLinux() {
        assertNull(SelfOwnedNativePlatformV2.fromWireId(3))
        assertEquals(SelfOwnedNativePlatformV2.LINUX, SelfOwnedNativePlatformV2.fromWireId(4))
    }

    @Test
    fun linuxMasterFilesDatabaseIdentityAndMatchesDatabaseWorkWithDecimalDevT() {
        assumeTrue("Linux host required", Platform.isLinux())
        val tempDir = Files.createTempDirectory(
            "ukkera-linux-db-id-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        try {
            val dbFile = tempDir.resolve("master.db")
            val files = LinuxMasterFiles(tempDir.toString())
            val handle = files.createFile(dbFile.toString())
            try {
                val payload = "sqlite-test".encodeToByteArray()
                assertEquals(payload.size, handle.write(payload, 0, payload.size))
                handle.sync()
                val stamp = handle.stamp()
                // DesktopStamp.volume MUST be a valid non-negative decimal dev_t matching NativeHistoryDatabaseIdentityV2.
                val devId = stamp.volume.toLong()
                assertTrue(devId >= 0L, "Expected non-negative decimal dev_t, got ${stamp.volume}")
                val namespaceDigest = sha256("linux-ns-digest".encodeToByteArray())
                val roomIdentity = "23be03e7b60a5aa0d98e14a54b23cf65"
                val identity = files.databaseIdentity(stamp, namespaceDigest, roomIdentity)
                assertTrue(files.matchesDatabase(stamp, identity))
                assertTrue(SelfOwnedInstalledIdentityGrammarV2.canonicalUuid(files.volumeUuid(handle)))
            } finally {
                handle.close()
            }
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun linuxOriginalBootSessionIsMonotonicAndUsesBoottime() {
        assumeTrue("Linux host required", Platform.isLinux())
        val boot = LinuxOriginalBootSession.observe()
        assertTrue(SelfOwnedInstalledIdentityGrammarV2.canonicalUuid(boot.identity.bootSessionUuid))
        val t1 = boot.elapsedRealtimeNanos()
        val t2 = boot.elapsedRealtimeNanos()
        assertTrue(t1 > 0L && t2 >= t1)
        assertTrue(boot.elapsedMillis() >= 1L)
    }
}
