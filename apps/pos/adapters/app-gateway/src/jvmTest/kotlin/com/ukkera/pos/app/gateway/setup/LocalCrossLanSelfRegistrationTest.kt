package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationSubmitRequest
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationSubmitRequestSerializer
import com.ukkera.pos.types.DomainId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalCrossLanSelfRegistrationTest {

    @Test
    fun submitRequestSerializerRoundTripsAndWipesWirePasswordBuffer() {
        val secret = "SuperSecret#99".toCharArray()
        val reqId = DomainId.random().value
        val request = LocalRpcSelfRegistrationSubmitRequest(
            requestId = reqId,
            displayName = "Cashier Sara",
            login = "sara1",
            password = secret,
            requestedRole = "CASHIER",
            requestedActions = listOf("POS_SALE_CREATE", "POS_ORDER_READ"),
            sourceDeviceName = "Front Counter iPad",
        )
        assertTrue(request.validateShape())
        assertTrue(request.toString().contains("REDACTED"))
        assertFalse(request.toString().contains("SuperSecret"))

        val encoded = Json.encodeToString(LocalRpcSelfRegistrationSubmitRequestSerializer, request)
        // Serialization MUST stay idempotent for retries (F-03); explicit destroy() scrubs the buffer.
        val encodedRetry = Json.encodeToString(LocalRpcSelfRegistrationSubmitRequestSerializer, request)
        assertEquals(encoded, encodedRetry)
        request.destroy()
        assertTrue(secret.all { it == '\u0000' })
        assertNull(request.copyPassword())
        assertFalse(request.validateShape())

        val decoded = Json.decodeFromString(LocalRpcSelfRegistrationSubmitRequestSerializer, encoded)
        try {
            assertTrue(decoded.validateShape())
            assertEquals(reqId, decoded.requestId)
            assertEquals("Cashier Sara", decoded.displayName)
            assertEquals("sara1", decoded.login)
            assertEquals("CASHIER", decoded.requestedRole)
            assertEquals(listOf("POS_SALE_CREATE", "POS_ORDER_READ"), decoded.requestedActions)
            assertEquals("Front Counter iPad", decoded.sourceDeviceName)
            val pwCopy = assertNotNull(decoded.copyPassword())
            assertEquals("SuperSecret#99", pwCopy.concatToString())
            pwCopy.fill('\u0000')
        } finally {
            decoded.destroy()
        }
        assertNull(decoded.copyPassword())
    }

    @Test
    fun headCustodyAutoApproveCredentialsProviderSuppliesFreshCopiesAndClears() {
        val custody = InMemoryLocalMasterHeadCustody()
        val provider = custody.autoApproveCredentialsProvider()
        assertNull(provider())

        val original = "InternalKey1234567890abcdef".toCharArray()
        custody.saveHeadCustody(
            headLogin = "owner",
            headSecret = original,
            profile = LocalMasterQuickBranchProfile(
                branchName = "Downtown Cafe",
                businessType = LocalBusinessType.CAFE,
                currencyCode = "EGP",
                taxRatePercent = "14",
                ownerLogin = "owner",
                ownerDisplayName = "Branch Owner",
            ),
        )

        val pair1 = assertNotNull(provider())
        assertEquals("owner", pair1.first)
        assertEquals("InternalKey1234567890abcdef", pair1.second.concatToString())
        // Wiping the caller's copy MUST NOT wipe the stored custody secret.
        pair1.second.fill('\u0000')

        val pair2 = assertNotNull(provider())
        assertEquals("InternalKey1234567890abcdef", pair2.second.concatToString())
        pair2.second.fill('\u0000')

        custody.clear()
        assertNull(provider())
    }
}
