package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LocalLanPairingExchangeTest {
    private val scope = BranchScope(
        DomainId("11000000-0000-4000-8000-000000000001"),
        DomainId("22000000-0000-4000-8000-000000000002"),
        DomainId("33000000-0000-4000-8000-000000000003"),
    )

    @Test
    fun directLanCourierExchangesAllFourPairingDocumentsAndRejectsWrongToken(): Unit = runBlocking {
        val token = "0123456789abcdef0123456789abcdef"
        var notifications = 0
        val courierState = LanPairingCourierState(token) { notifications++ }
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = startLanPairingServer("127.0.0.1", courierState, serverScope)
        try {
            val invite = LocalLanPairingInviteV1(scope, server.boundAddress, server.boundPort, token)
            val wrongInvite = invite.copy(pairingToken = "fedcba9876543210fedcba9876543210")

            // Wrong token rejected
            val bad = executeLanPairingClientRequest(wrongInvite, LanPairingVerb.GET_CHALLENGE)
            assertIs<LanPairingClientResult.Failed>(bad)

            // Pending before challenge published
            assertEquals(LanPairingClientResult.Pending, executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE))

            // 1. Client uploads identity (I)
            val idPayload = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
            assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.PUT_IDENTITY, idPayload))
            assertTrue(courierState.hasIdentity())
            assertContentEquals(idPayload, courierState.copyIdentity())

            // 2. Master publishes challenge (C), client fetches it
            val challengePayload = byteArrayOf(9, 10, 11, 12, 13)
            courierState.publishChallenge(challengePayload)
            val fetchedC = assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE))
            assertContentEquals(challengePayload, fetchedC.bytes)

            // 3. Client uploads possession (P)
            val posPayload = byteArrayOf(42, 43, 44, 45)
            assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.PUT_POSSESSION, posPayload))
            assertTrue(courierState.hasPossession())
            assertContentEquals(posPayload, courierState.copyPossession())

            // 4. Master publishes approved root (A), client fetches it
            assertEquals(LanPairingClientResult.Pending, executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED))
            val approvedPayload = byteArrayOf(99, 98, 97, 96, 95)
            courierState.publishApprovedMaster(approvedPayload)
            val fetchedA = assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED))
            assertContentEquals(approvedPayload, fetchedA.bytes)
            assertTrue(notifications >= 4)
        } finally {
            server.close()
            courierState.clearSecrets()
            serverScope.cancel()
        }
    }

    @Test
    fun rejectsPublicIpBindAddress() {
        val courierState = LanPairingCourierState("0123456789abcdef0123456789abcdef") {}
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            assertFailsWith<IllegalArgumentException> {
                startLanPairingServer("8.8.8.8", courierState, serverScope)
            }
        } finally {
            serverScope.cancel()
        }
    }
}
