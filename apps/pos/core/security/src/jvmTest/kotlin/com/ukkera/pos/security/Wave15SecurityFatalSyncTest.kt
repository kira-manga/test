package com.ukkera.pos.security

import javax.crypto.SecretKeyFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Wave15SecurityFatalSyncTest {
    @Test
    fun desktopProcessExclusionRoutesThroughFatalSyncInsteadOfAsyncWarn() {
        val warnMessages = mutableListOf<String>()
        val fatalMessages = mutableListOf<String>()
        val os = object : DesktopOriginalOs {
            override val platform: SelfOwnedNativePlatformV2 get() = SelfOwnedNativePlatformV2.LINUX
            override val files: DesktopFiles get() = error("unused")
            override val custody: DesktopKeyCustody get() = error("unused")
            override val keySecurity: SelfOwnedNativeSecurityV1 get() = SelfOwnedNativeSecurityV1.SOFTWARE
            override val supportedProtections: Set<SelfOwnedKeyProtectionV1> = emptySet()
            override fun observeInstalledTarget(): SelfOwnedNativeInstalledTargetBindingV1 = error("unused")
            override fun observeBootSession(): SelfOwnedNativeBootSessionV2 = error("unused")
            override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.LinuxUid(1000)
            override fun elapsedMillis(): Long = 100L
            override fun elapsedRealtimeNanos(): Long = 100_000_000L
            override fun openSdkIdentityStore(profile: SelfOwnedNativeProfileV1) = error("unused")
            override fun warn(message: String) { warnMessages += message }
            override fun fatalSync(message: String) { fatalMessages += message }
        }

        val process = DesktopSelfOwnedProcess(os)
        assertTrue(process.recordExclusionBeforeTerminate("Native process exclusion requested: reason=TEST"))
        assertEquals(emptyList(), warnMessages, "recordExclusionBeforeTerminate must use fatalSync, not async warn")
        assertEquals(listOf("Native process exclusion requested: reason=TEST"), fatalMessages)

        process.fatalSync("Owned Room custody fault: type=IllegalStateException")
        assertEquals(2, fatalMessages.size)
        assertEquals(emptyList(), warnMessages)
    }

    @Test
    fun roomCustodyFaultAndNonClosureExclusionsUseFatalSyncAndCaptureStaticOrigin() {
        val events = mutableListOf<String>()
        val platform = object : SelfOwnedProcessPlatform {
            override fun pid(): Int = 4242
            override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.LinuxUid(1000)
            override fun elapsedMillis(): Long = 500L
            override fun elapsedRealtimeNanos(): Long = 500_000_000L
            override fun passwordKeyFactory(): SecretKeyFactory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            override fun terminate(pid: Int) { events += "terminate:$pid" }
            override fun info(message: String) { events += "info:$message" }
            override fun warn(message: String) { events += "warn:$message" }
            override fun fatalSync(message: String) { events += "fatalSync:$message" }
            override fun recordExclusionBeforeTerminate(message: String): Boolean {
                events += "exclusionSync:$message"
                return true
            }
        }

        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)

        // B2: AndroidOwnedRoomCoroutines.fault emits via fatalSync BEFORE nativeClosureUnknown -> terminate.
        val lease1 = checkNotNull(AndroidProvisionerProcessLease.acquire(profile))
        try {
            val work1 = AndroidOwnedInstallationWork(lease1, platform)
            val secretErr = IllegalStateException("SECRET_ROOM_MESSAGE_DO_NOT_LOG")
            work1.roomCoroutines.fault(secretErr)
            val faultIdx = events.indexOfFirst { it.startsWith("fatalSync:Owned Room custody fault:") }
            val exclusionIdx = events.indexOfFirst { it.startsWith("exclusionSync:Native process exclusion requested: reason=NATIVE_CLOSURE_UNKNOWN") }
            val terminateIdx = events.indexOf("terminate:4242")
            assertTrue(faultIdx >= 0, "Expected fatalSync custody fault message, got $events")
            assertTrue(exclusionIdx > faultIdx, "Expected exclusion after fatalSync fault, got $events")
            assertTrue(terminateIdx > exclusionIdx, "Expected terminate after exclusion flush, got $events")
            assertFalse(events[faultIdx].contains("SECRET_ROOM_MESSAGE_DO_NOT_LOG"))
            assertTrue(events[faultIdx].contains("com.ukkera.pos.security."))
        } finally {
            lease1.releaseUnusedBeforeNativeOpen()
        }

        // B5: Non-NATIVE_CLOSURE_UNKNOWN exclusion reasons ALSO capture static com.ukkera.pos.* origin frames.
        events.clear()
        val lease2 = checkNotNull(AndroidProvisionerProcessLease.acquire(profile))
        try {
            val work2 = AndroidOwnedInstallationWork(lease2, platform)
            assertFailsWith<SelfOwnedFailureV1> {
                work2.requireWatchedRoom(Any())
            }
            val watchedMsg = events.firstOrNull {
                it.startsWith("exclusionSync:Native process exclusion requested: reason=WATCHED_ROOM_GUARD_REFUSED")
            }
            assertTrue(watchedMsg != null, "Expected WATCHED_ROOM_GUARD_REFUSED exclusion message, got $events")
            assertFalse(watchedMsg.contains("origin=unobserved"), "Expected static origin frames, got $watchedMsg")
            assertTrue(
                watchedMsg.contains("com.ukkera.pos.security.AndroidOwnedInstallationWork.requireWatchedRoom"),
                "Expected static origin frame in $watchedMsg",
            )
        } finally {
            lease2.releaseUnusedBeforeNativeOpen()
        }
    }
}
