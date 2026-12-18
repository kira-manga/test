package com.ukkera.pos.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MacInstalledApplicationIdentityPolicyTest {
    @Test
    fun appleCodeSigningConstantsMatchCsCommonAndCodesignHeaders() {
        assertEquals(0x4, MacInstalledApplicationIdentity.K_SEC_CS_DO_NOT_VALIDATE_RESOURCES)
        assertEquals(0, MacInstalledApplicationIdentity.CS_OPS_STATUS)
        assertEquals(5, MacInstalledApplicationIdentity.CS_OPS_CDHASH)
        assertEquals(20, MacInstalledApplicationIdentity.CS_CDHASH_LEN)
        assertEquals(0x1, MacInstalledApplicationIdentity.CS_VALID)
    }

    @Test
    fun dynamicCodeSigningValidityRequiresZeroReturnAndCsValidBit() {
        assertTrue(MacInstalledApplicationIdentity.isDynamicCodeSigningValid(0, 0x00000001))
        assertTrue(MacInstalledApplicationIdentity.isDynamicCodeSigningValid(0, 0x00010201)) // CS_VALID | CS_KILL | CS_RUNTIME
        assertFalse(MacInstalledApplicationIdentity.isDynamicCodeSigningValid(0, 0x00000000))
        assertFalse(MacInstalledApplicationIdentity.isDynamicCodeSigningValid(0, 0x00010200)) // missing CS_VALID
        assertFalse(MacInstalledApplicationIdentity.isDynamicCodeSigningValid(-1, 0x00000001))
        assertFalse(MacInstalledApplicationIdentity.isDynamicCodeSigningValid(1, 0x00000001))
    }

    @Test
    fun cdHashValidationRequiresZeroReturnExactLengthAndNonZeroDigest() {
        val valid = ByteArray(20) { (it + 1).toByte() }
        assertTrue(MacInstalledApplicationIdentity.isValidCdHash(0, valid))
        assertFalse(MacInstalledApplicationIdentity.isValidCdHash(-1, valid))
        assertFalse(MacInstalledApplicationIdentity.isValidCdHash(0, ByteArray(20))) // all zeros
        assertFalse(MacInstalledApplicationIdentity.isValidCdHash(0, ByteArray(19) { 1 }))
        assertFalse(MacInstalledApplicationIdentity.isValidCdHash(0, ByteArray(21) { 1 }))
    }

    @Test
    fun verifiedContinuityRequiresExactPidCsValidMatchingCdHashAndSameLauncher() {
        val expectedHash = ByteArray(20) { (it + 3).toByte() }
        val sameHash = expectedHash.copyOf()
        val otherHash = expectedHash.copyOf().also { it[19] = (it[19].toInt() xor 0xFF).toByte() }

        assertTrue(
            MacInstalledApplicationIdentity.matchesVerifiedContinuity(
                expectedPid = 4242,
                actualPid = 4242,
                csopsStatusRc = 0,
                csStatusFlags = 0x00010201,
                csopsCdHashRc = 0,
                expectedCdHash = expectedHash,
                actualCdHash = sameHash,
                sameLauncherFile = true,
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesVerifiedContinuity(
                expectedPid = 4242,
                actualPid = 4243,
                csopsStatusRc = 0,
                csStatusFlags = 0x00010201,
                csopsCdHashRc = 0,
                expectedCdHash = expectedHash,
                actualCdHash = sameHash,
                sameLauncherFile = true,
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesVerifiedContinuity(
                expectedPid = 4242,
                actualPid = 4242,
                csopsStatusRc = 0,
                csStatusFlags = 0x00010200, // CS_VALID cleared
                csopsCdHashRc = 0,
                expectedCdHash = expectedHash,
                actualCdHash = sameHash,
                sameLauncherFile = true,
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesVerifiedContinuity(
                expectedPid = 4242,
                actualPid = 4242,
                csopsStatusRc = 0,
                csStatusFlags = 0x00010201,
                csopsCdHashRc = -1,
                expectedCdHash = expectedHash,
                actualCdHash = sameHash,
                sameLauncherFile = true,
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesVerifiedContinuity(
                expectedPid = 4242,
                actualPid = 4242,
                csopsStatusRc = 0,
                csStatusFlags = 0x00010201,
                csopsCdHashRc = 0,
                expectedCdHash = expectedHash,
                actualCdHash = otherHash,
                sameLauncherFile = true,
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesVerifiedContinuity(
                expectedPid = 4242,
                actualPid = 4242,
                csopsStatusRc = 0,
                csStatusFlags = 0x00010201,
                csopsCdHashRc = 0,
                expectedCdHash = expectedHash,
                actualCdHash = sameHash,
                sameLauncherFile = false,
            ),
        )
    }
}
