package com.ukkera.pos.ios

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosPairingQrScannerTest {
    @Test
    fun sessionDeliversValidPairingInviteOnceAndRejectsDuplicates() {
        val invite = LocalLanPairingInviteV1(
            scope = BranchScope(
                organizationId = DomainId("11111111-1111-4111-8111-111111111111"),
                companyId = DomainId("22222222-2222-4222-8222-222222222222"),
                branchId = DomainId("33333333-3333-4333-8333-333333333333"),
            ),
            hostAddress = "10.0.0.15",
            hostPort = 51234,
            pairingToken = "fedcba9876543210fedcba9876543210",
        )
        val received = mutableListOf<String>()
        val session = IosPairingQrScanSession()
        session.begin { received += it }
        assertTrue(session.isActive)

        assertFalse(session.tryDeliver("   "))
        assertTrue(session.isActive)

        val uri = invite.toQrUri()
        assertTrue(session.tryDeliver("  $uri  "))
        assertFalse(session.isActive)
        assertFalse(session.tryDeliver(uri))
        assertEquals(1, received.size)
        assertEquals(invite, LocalLanPairingInviteV1.parse(received.single()))
        assertEquals(invite, LocalLanPairingInviteV1.parse(invite.toCopyableCode()))
    }

    @Test
    fun cancelledSessionNeverDeliversStaleCallback() {
        var called = false
        val session = IosPairingQrScanSession()
        session.begin { called = true }
        session.cancel()
        assertFalse(session.isActive)
        assertFalse(session.tryDeliver("UKK1-stale"))
        assertFalse(called)
    }
}
