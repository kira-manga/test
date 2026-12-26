package com.ukkera.pos.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

    @Test
    fun developerIdRequirementSupportsCustomSigningAndTeamIdentifiersAndRejectsInjection() {
        val customSigningId = "com.ukkera.pos.commercial.desktop"
        val customTeamId = "9X4K2M8P1Q"
        val expected = MacInstalledApplicationIdentity.buildDeveloperIdRequirement(customSigningId, customTeamId)
        assertEquals(
            "identifier \"com.ukkera.pos.commercial.desktop\" and anchor apple generic and " +
                "certificate leaf[subject.OU] = \"9X4K2M8P1Q\"",
            expected,
        )

        // SecRequirementCopyString commonly normalizes parentheses and unquoted OU tokens.
        val compiledNormalized =
            "(identifier \"com.ukkera.pos.commercial.desktop\" and anchor apple generic) and " +
                "certificate leaf[subject.OU] = 9X4K2M8P1Q"
        assertTrue(MacInstalledApplicationIdentity.matchesCompiledRequirement(expected, compiledNormalized))
        assertTrue(MacInstalledApplicationIdentity.matchesCompiledRequirement(expected, expected))

        // Tampered Team ID, signing ID, anchor, or trailing syntax must fail closed.
        assertFalse(
            MacInstalledApplicationIdentity.matchesCompiledRequirement(
                expected,
                "identifier \"com.ukkera.pos.commercial.desktop\" and anchor apple generic and " +
                    "certificate leaf[subject.OU] = \"OTHER12345\"",
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesCompiledRequirement(
                expected,
                "identifier \"com.ukkera.pos.other\" and anchor apple generic and " +
                    "certificate leaf[subject.OU] = \"9X4K2M8P1Q\"",
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesCompiledRequirement(
                expected,
                "identifier \"com.ukkera.pos.commercial.desktop\" and certificate leaf[subject.OU] = \"9X4K2M8P1Q\"",
            ),
        )
        assertFalse(
            MacInstalledApplicationIdentity.matchesCompiledRequirement(
                expected,
                "$expected; extra",
            ),
        )

        // Malformed or injected signing/team identifiers fail closed before SecRequirementCreateWithString.
        assertFailsWith<IllegalArgumentException> {
            MacInstalledApplicationIdentity.buildDeveloperIdRequirement("bad\"id", customTeamId)
        }
        assertFailsWith<IllegalArgumentException> {
            MacInstalledApplicationIdentity.buildDeveloperIdRequirement("bad\\id", customTeamId)
        }
        assertFailsWith<IllegalArgumentException> {
            MacInstalledApplicationIdentity.buildDeveloperIdRequirement("", customTeamId)
        }
        assertFailsWith<IllegalArgumentException> {
            MacInstalledApplicationIdentity.buildDeveloperIdRequirement(customSigningId, "lowercase1")
        }
        assertFailsWith<IllegalArgumentException> {
            MacInstalledApplicationIdentity.buildDeveloperIdRequirement(customSigningId, "SHORT")
        }
    }

    @Test
    fun developerIdP12IdentityParsingAndV2ContractsValidateTeamAndSigningTuple() {
        assertEquals(
            "9X4K2M8P1Q",
            MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier(
                "Developer ID Application: Ukkera Commercial Ltd (9X4K2M8P1Q)",
            ),
        )
        assertEquals(
            "ABCDE12345",
            MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier(
                "Developer ID Application: Ukkera (Egypt) LLC (ABCDE12345)",
            ),
        )
        // Non-Developer-ID, ad-hoc, malformed, lowercase, or control-char identities are refused.
        assertNull(MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier("Apple Development: Ukkera (9X4K2M8P1Q)"))
        assertNull(MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier("Mac Developer: Ukkera (9X4K2M8P1Q)"))
        assertNull(MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier("-"))
        assertNull(MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier("Developer ID Application: (9X4K2M8P1Q)"))
        assertNull(MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier("Developer ID Application: Ukkera (badteam)"))
        assertNull(MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier("Developer ID Application: Ukkera (9x4k2m8p1q)"))
        assertNull(MacInstalledApplicationIdentity.parseDeveloperIdTeamIdentifier("Developer ID Application: Ukkera\n(9X4K2M8P1Q)"))

        val digest = "a".repeat(64)
        val ui = SelfOwnedMacUiIdentityV2("com.ukkera.pos.commercial.desktop", "9X4K2M8P1Q", digest)
        val service = SelfOwnedMacServiceIdentityV2("com.ukkera.pos.commercial.desktop", "9X4K2M8P1Q", digest)
        assertEquals("com.ukkera.pos.commercial.desktop", ui.signingIdentifier)
        assertEquals("9X4K2M8P1Q", ui.teamIdentifier)
        assertEquals("com.ukkera.pos.commercial.desktop", service.signingIdentifier)
        assertEquals("9X4K2M8P1Q", service.teamIdentifier)
    }
}
