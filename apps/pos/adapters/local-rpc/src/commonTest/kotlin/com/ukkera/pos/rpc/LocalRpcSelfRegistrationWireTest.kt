package com.ukkera.pos.rpc

import com.ukkera.pos.types.DomainId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalRpcSelfRegistrationWireTest {
    @Test
    fun allSelfRegistrationProcedureNamesAreValidP2pKitIdentifiers() {
        assertEquals("pos.registration.branch-info", selfRegistrationBranchInfoProcedure.name)
        assertEquals("pos.registration.submit", selfRegistrationSubmitProcedure.name)
        assertEquals("pos.registration.status", selfRegistrationStatusProcedure.name)
    }

    @Test
    fun submitRequestSupportsIdempotentReserializationAndScrubsOnDestroy() {
        val rawPassword = "CashierPass123!".toCharArray()
        val req = LocalRpcSelfRegistrationSubmitRequest(
            requestId = DomainId.random().value,
            displayName = "Ali Cashier",
            login = "cashier1",
            password = rawPassword,
            requestedRole = "CASHIER",
            requestedActions = listOf("POS_SALE_CREATE"),
            sourceDeviceName = "Huawei Phone",
        )
        assertTrue(req.validateShape())
        val encoded1 = Json.encodeToString(LocalRpcSelfRegistrationSubmitRequestSerializer, req)
        val encoded2 = Json.encodeToString(LocalRpcSelfRegistrationSubmitRequestSerializer, req)
        assertEquals(encoded1, encoded2)
        val decoded = Json.decodeFromString(LocalRpcSelfRegistrationSubmitRequestSerializer, encoded1)
        try {
            assertEquals("cashier1", decoded.login)
            assertEquals("CASHIER", decoded.requestedRole)
            val copy = decoded.copyPassword()
            assertNotNull(copy)
            assertEquals("CashierPass123!", copy.concatToString())
            copy.fill('\u0000')
        } finally {
            decoded.destroy()
        }
        assertNull(decoded.copyPassword())
        assertFalse(decoded.validateShape())

        req.destroy()
        assertNull(req.copyPassword())
        assertFalse(req.validateShape())
        assertTrue(rawPassword.all { it == '\u0000' })
    }
}
