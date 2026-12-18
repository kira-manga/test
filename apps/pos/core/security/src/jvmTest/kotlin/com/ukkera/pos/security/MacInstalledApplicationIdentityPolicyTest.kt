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
}
