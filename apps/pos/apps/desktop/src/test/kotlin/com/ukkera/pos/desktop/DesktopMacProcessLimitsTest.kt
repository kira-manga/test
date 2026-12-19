package com.ukkera.pos.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopMacProcessLimitsTest {
    @Test
    fun raisesDarwinDefault256SoftLimitTo4096WhenHardIsInfinity() {
        assertEquals(
            4096L,
            DesktopMacProcessLimits.computeTargetSoftLimit(
                currentSoft = 256L,
                currentHard = Long.MAX_VALUE, // Darwin RLIM_INFINITY (0x7fffffffffffffff)
            ),
        )
        assertEquals(
            4096L,
            DesktopMacProcessLimits.computeTargetSoftLimit(
                currentSoft = 256L,
                currentHard = -1L, // Unsigned 64-bit RLIM_INFINITY sentinel
            ),
        )
    }

    @Test
    fun clampsRaisedSoftLimitToHardLimitWithoutAttemptingPrivilegeEscalation() {
        assertEquals(
            1024L,
            DesktopMacProcessLimits.computeTargetSoftLimit(
                currentSoft = 256L,
                currentHard = 1024L,
            ),
        )
        assertNull(
            DesktopMacProcessLimits.computeTargetSoftLimit(
                currentSoft = 256L,
                currentHard = 256L,
            ),
        )
    }

    @Test
    fun returnsNullWhenSoftLimitAlreadyMeetsOrExceedsTarget() {
        assertNull(DesktopMacProcessLimits.computeTargetSoftLimit(4096L, 8192L))
        assertNull(DesktopMacProcessLimits.computeTargetSoftLimit(10_240L, Long.MAX_VALUE))
        assertNull(DesktopMacProcessLimits.computeTargetSoftLimit(Long.MAX_VALUE, Long.MAX_VALUE))
        assertNull(DesktopMacProcessLimits.computeTargetSoftLimit(-1L, -1L))
    }

    @Test
    fun rejectsOutOfBoundsDesiredMinimum() {
        assertFailsWith<IllegalArgumentException> {
            DesktopMacProcessLimits.computeTargetSoftLimit(256L, Long.MAX_VALUE, desiredMinimum = 0L)
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopMacProcessLimits.computeTargetSoftLimit(
                256L,
                Long.MAX_VALUE,
                desiredMinimum = DesktopMacProcessLimits.DARWIN_OPEN_MAX + 1L,
            )
        }
    }

    @Test
    fun raiseOpenFileLimitIsNoOpOutsideMacOs() {
        var called = false
        val syscall = object : DesktopMacProcessLimits.LimitSyscall {
            override fun getOpenFileLimits(): Pair<Long, Long>? {
                called = true
                return 256L to Long.MAX_VALUE
            }
            override fun setOpenFileLimits(soft: Long, hard: Long): Boolean {
                called = true
                return true
            }
        }
        assertNull(DesktopMacProcessLimits.raiseOpenFileLimit(isMac = false, syscall = syscall))
        assertTrue(!called)
    }

    @Test
    fun raiseOpenFileLimitPreservesHardLimitAndHandlesSyscallFailureCleanly() {
        val observedSets = mutableListOf<Pair<Long, Long>>()
        val okSyscall = object : DesktopMacProcessLimits.LimitSyscall {
            override fun getOpenFileLimits(): Pair<Long, Long> = 256L to 8192L
            override fun setOpenFileLimits(soft: Long, hard: Long): Boolean {
                observedSets += soft to hard
                return true
            }
        }
        assertEquals(4096L, DesktopMacProcessLimits.raiseOpenFileLimit(isMac = true, syscall = okSyscall))
        assertEquals(listOf(4096L to 8192L), observedSets)

        val failSetSyscall = object : DesktopMacProcessLimits.LimitSyscall {
            override fun getOpenFileLimits(): Pair<Long, Long> = 256L to 8192L
            override fun setOpenFileLimits(soft: Long, hard: Long): Boolean = false
        }
        assertNull(DesktopMacProcessLimits.raiseOpenFileLimit(isMac = true, syscall = failSetSyscall))

        val failGetSyscall = object : DesktopMacProcessLimits.LimitSyscall {
            override fun getOpenFileLimits(): Pair<Long, Long>? = null
            override fun setOpenFileLimits(soft: Long, hard: Long): Boolean = error("must not be called")
        }
        assertNull(DesktopMacProcessLimits.raiseOpenFileLimit(isMac = true, syscall = failGetSyscall))
    }

    @Test
    fun darwinRlimitStructLayoutMatchesTwo64BitRlimTFields() {
        val rlimit = DesktopMacProcessLimits.Rlimit()
        assertEquals(16, rlimit.size())
        assertEquals(8, DesktopMacProcessLimits.DARWIN_RLIMIT_NOFILE)
    }
}
