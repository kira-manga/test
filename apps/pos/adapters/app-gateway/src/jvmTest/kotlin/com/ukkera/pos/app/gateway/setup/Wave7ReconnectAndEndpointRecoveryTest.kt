package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.SignInFailure
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wave 7 Reactive SignInScreen Availability (`LocalClientPublication.configuredFlow`) Test.
 * Verifies that withdrawing and republishing LAN authentication during background auto-reconnect
 * immediately updates `configuredFlow` without requiring the user to navigate away from SignInScreen.
 */
class Wave7ReconnectAndEndpointRecoveryTest {

    @Test
    fun localClientPublicationConfiguredFlowReactsImmediatelyAcrossDisconnectAndReconnect() {
        val publication = LocalClientPublication()
        val dummyGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Rejected(SignInFailure.UNAVAILABLE)
            }
        }
        val owner1 = Any()
        val owner2 = Any()

        assertFalse(publication.configured)
        assertFalse(publication.configuredFlow.value)

        publication.publish(owner1, dummyGateway, LocalClientRole.CLIENT, isCurrent = { true }, denyNewWork = {})
        assertTrue(publication.configured)
        assertTrue(publication.configuredFlow.value)

        // Simulate LAN disconnect withdrawing authentication.
        publication.withdraw(owner1)
        assertFalse(publication.configured)
        assertFalse(publication.configuredFlow.value)

        // Simulate direct_recover_connected republishing authentication.
        publication.publish(owner2, dummyGateway, LocalClientRole.CLIENT, isCurrent = { true }, denyNewWork = {})
        assertTrue(publication.configured)
        assertTrue(publication.configuredFlow.value)

        // Simulate stale owner isCurrent() becoming false without explicit withdraw.
        var owner3Current = true
        val owner3 = Any()
        publication.withdraw(owner2)
        publication.publish(owner3, dummyGateway, LocalClientRole.CLIENT, isCurrent = { owner3Current }, denyNewWork = {})
        assertTrue(publication.configuredFlow.value)
        owner3Current = false
        assertFalse(publication.configured)
        assertFalse(publication.configuredFlow.value)
    }
}
