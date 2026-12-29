package com.ukkera.pos.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidMasterHostingWakeLockOwnerTest {

    private class FakeLockHandle(
        private val throwOnRelease: Boolean = false,
    ) : MasterHostingLockHandle {
        override var isHeld: Boolean = false
        var acquireCalls: Int = 0
        var releaseCalls: Int = 0

        override fun acquire() {
            acquireCalls++
            isHeld = true
        }

        override fun release() {
            releaseCalls++
            isHeld = false
            if (throwOnRelease) error("simulated OEM power-manager release error")
        }
    }

    @Test
    fun acquireAndReleaseAreIdempotentAndManageBothCpuAndWifiLocks() {
        val cpu = FakeLockHandle()
        val wifi = FakeLockHandle()
        val owner = AndroidMasterHostingWakeLockOwner(
            createCpuLock = { cpu },
            createWifiLock = { wifi },
        )

        assertFalse(owner.isActive)
        owner.acquire()
        assertTrue(owner.isActive)
        assertTrue(cpu.isHeld)
        assertTrue(wifi.isHeld)
        assertEquals(1, cpu.acquireCalls)
        assertEquals(1, wifi.acquireCalls)

        // Repeated acquire while active is a safe no-op.
        owner.acquire()
        assertEquals(1, cpu.acquireCalls)
        assertEquals(1, wifi.acquireCalls)

        // Release frees both locks and marks owner inactive.
        owner.release()
        assertFalse(owner.isActive)
        assertFalse(cpu.isHeld)
        assertFalse(wifi.isHeld)
        assertEquals(1, cpu.releaseCalls)
        assertEquals(1, wifi.releaseCalls)

        // Repeated release is idempotent and does not double-release.
        owner.release()
        assertEquals(1, cpu.releaseCalls)
        assertEquals(1, wifi.releaseCalls)
    }

    @Test
    fun releaseAlwaysReleasesWifiLockEvenWhenCpuLockThrows() {
        val cpu = FakeLockHandle(throwOnRelease = true)
        val wifi = FakeLockHandle()
        val owner = AndroidMasterHostingWakeLockOwner(
            createCpuLock = { cpu },
            createWifiLock = { wifi },
        )

        owner.acquire()
        assertTrue(cpu.isHeld)
        assertTrue(wifi.isHeld)

        owner.release()
        assertFalse(owner.isActive)
        assertFalse(cpu.isHeld)
        assertFalse(wifi.isHeld)
        assertEquals(1, cpu.releaseCalls)
        assertEquals(1, wifi.releaseCalls)
    }
}
