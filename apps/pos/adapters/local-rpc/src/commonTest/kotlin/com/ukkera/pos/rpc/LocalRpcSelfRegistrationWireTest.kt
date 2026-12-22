package com.ukkera.pos.rpc

import kotlin.test.Test
import kotlin.test.assertEquals

class LocalRpcSelfRegistrationWireTest {
    @Test
    fun allSelfRegistrationProcedureNamesAreValidP2pKitIdentifiers() {
        assertEquals("pos.registration.branch-info", selfRegistrationBranchInfoProcedure.name)
        assertEquals("pos.registration.submit", selfRegistrationSubmitProcedure.name)
        assertEquals("pos.registration.status", selfRegistrationStatusProcedure.name)
    }
}
