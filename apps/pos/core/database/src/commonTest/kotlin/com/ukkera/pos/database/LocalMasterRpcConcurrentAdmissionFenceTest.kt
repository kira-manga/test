package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest

/**
 * Unit tests for #882:
 * - Pure additive initial device admission (`Revision(0), admitted = true`) must NOT revoke an
 *   unrelated peer's in-flight `pendingExchangeOrigin` authentication exchange.
 * - Device-scoped `prepareAuthenticationExchangeSession` for an already-registered Client 1 must
 *   survive concurrent additive OR revision-bumped admissions for an unrelated Client 2.
 * - Security invariants remain strictly fail-closed: `All`, withdrawal (`admitted = false`), and
 *   revision bumps (`Revision(1+)`) on the SAME device (or on unidentified `pendingExchangeOrigin`)
 *   still immediately revoke the exchange session.
 */
class LocalMasterRpcConcurrentAdmissionFenceTest {

    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")

    private fun fp(ch: Char): PeerFingerprint = PeerFingerprint("p2f1-" + ch.toString().repeat(51) + "a")

    private fun admittedDevice(scope: BranchScope, deviceId: DomainId, revision: Revision, ch: Char): LocalDeviceAdmission =
        LocalDeviceAdmission(
            scope = scope,
            deviceId = deviceId,
            revision = revision,
            admitted = true,
            publicKeyIdentifier = null,
            publicFingerprint = fp(ch).value,
            capabilities = emptySet(),
        )

    private fun revokedDevice(scope: BranchScope, deviceId: DomainId, revision: Revision): LocalDeviceAdmission =
        LocalDeviceAdmission(
            scope = scope,
            deviceId = deviceId,
            revision = revision,
            admitted = false,
            publicKeyIdentifier = null,
            publicFingerprint = null,
            capabilities = emptySet(),
        )

    @Test
    fun unidentifiedPendingExchangeSurvivesAdditiveNewDeviceRevisionZeroAdmission() = runTest {
        val owner = Any()
        val fence = LocalMasterRpcSessionFence().also { it.bind(owner) }
        val origin = Any()
        val scope = BranchScope(id(1), id(2), id(3))
        val client1Device = LocalMasterRpcExchangeDeviceIdentity(scope, id(10), Revision(0))
        val session = RpcApplicationSession(fp('a'), "paired-device-self-registration", "status:1", 30.seconds)
        try {
            assertTrue(fence.prepareNativeAuthenticationExchange(owner, session, origin))
            // Unrelated Device 2 initial additive admission (Revision(0), admitted = true).
            val additiveDevice2 = LocalMasterRpcSessionInvalidation.Admission(
                admittedDevice(scope, id(20), Revision(0), 'd'),
            )
            fence.beforeProtectedWrite(additiveDevice2)
            assertTrue(session.isActive, "Additive Revision(0) admission for Device 2 must not kill Device 1's exchange")
            assertTrue(fence.completeNativeAuthenticationExchange(owner, session, origin, client1Device))
        } finally {
            session.revoke()
        }
    }

    @Test
    fun unidentifiedPendingExchangeStillFailsClosedOnWithdrawalAndRevisionBump() = runTest {
        val scope = BranchScope(id(1), id(2), id(3))
        val client1Device = LocalMasterRpcExchangeDeviceIdentity(scope, id(10), Revision(0))
        val cuts = listOf(
            LocalMasterRpcSessionInvalidation.All,
            LocalMasterRpcSessionInvalidation.Admission(
                revokedDevice(scope, id(20), Revision(1)),
            ),
            LocalMasterRpcSessionInvalidation.Admission(
                admittedDevice(scope, id(20), Revision(2), 'd'),
            ),
        )
        for (cut in cuts) {
            val owner = Any()
            val fence = LocalMasterRpcSessionFence().also { it.bind(owner) }
            val origin = Any()
            val session = RpcApplicationSession(fp('b'), "paired-device-self-registration", "status:2", 30.seconds)
            try {
                assertTrue(fence.prepareNativeAuthenticationExchange(owner, session, origin))
                fence.beforeProtectedWrite(cut)
                assertFalse(session.isActive, "Expected cut=$cut to revoke unidentified pendingExchangeOrigin")
                assertFalse(fence.completeNativeAuthenticationExchange(owner, session, origin, client1Device))
            } finally {
                session.revoke()
            }
        }
    }

    @Test
    fun deviceScopedPendingExchangeForClient1SurvivesAnyUnrelatedClient2AdmissionOrRevocation() = runTest {
        val owner = Any()
        val fence = LocalMasterRpcSessionFence().also { it.bind(owner) }
        val scope = BranchScope(id(1), id(2), id(3))
        val client1Device = LocalMasterRpcExchangeDeviceIdentity(scope, id(10), Revision(0))
        val session = RpcApplicationSession(fp('c'), "paired-device-self-registration", "status:3", 30.seconds)
        try {
            assertTrue(fence.prepareAuthenticationExchangeSession(owner, session, client1Device))
            // Unrelated Device 2 additive admission, revocation, AND reinstatement must NOT touch Client 1.
            fence.beforeProtectedWrite(
                LocalMasterRpcSessionInvalidation.Admission(
                    admittedDevice(scope, id(20), Revision(0), 'd'),
                ),
            )
            fence.beforeProtectedWrite(
                LocalMasterRpcSessionInvalidation.Admission(
                    revokedDevice(scope, id(20), Revision(1)),
                ),
            )
            fence.beforeProtectedWrite(
                LocalMasterRpcSessionInvalidation.Admission(
                    admittedDevice(scope, id(20), Revision(2), 'd'),
                ),
            )
            assertTrue(session.isActive, "Unrelated Device 2 changes must never revoke Client 1")
            assertTrue(fence.completeAuthenticationExchangeSession(owner, session, client1Device))

            // Revoking Client 1 itself MUST immediately cut Client 1's session.
            fence.beforeProtectedWrite(
                LocalMasterRpcSessionInvalidation.Admission(
                    revokedDevice(scope, id(10), Revision(1)),
                ),
            )
            assertFalse(session.isActive, "Revoking Client 1 must immediately revoke its active exchange session")
        } finally {
            session.revoke()
        }
    }
}
