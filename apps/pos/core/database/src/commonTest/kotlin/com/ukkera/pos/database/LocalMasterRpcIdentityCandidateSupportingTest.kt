package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds

class LocalMasterRpcIdentityCandidateSupportingTest {
    private val scope = BranchScope(id(1), id(2), id(3))
    private val identity = LocalMasterRpcSessionIdentity(
        scope, id(4), id(5), id(6),
        SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE,
    )

    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-" + n.toString().padStart(12, '0'))

    private fun sdkSession(value: LocalMasterRpcSessionIdentity = identity): RpcApplicationSession =
        RpcApplicationSession(
            PeerFingerprint("p2f1-" + "a".repeat(52)),
            value.actorId.value,
            value.sessionId.value,
            60.seconds,
        )

    private fun account(
        target: LocalMasterRpcSessionIdentity,
        status: SessionStatus,
        enabled: Boolean = true,
        credentialRevision: Revision = Revision(0),
    ): ProtectedLocalAccount {
        val state = LocalAccountSessionState(
            target.scope, target.actorId, enabled, Revision(1), target.generation,
            listOf(
                LocalSessionRecord(
                    target.sessionId, target.scope, target.actorId, target.deviceId,
                    target.generation, status, target.purpose,
                ),
            ),
        )
        val credential = PasswordHashRecord(
            CredentialBinding(target.scope, target.actorId, credentialRevision),
            PasswordHashParameters(iterations = 600_000),
            ProtectedPepperReference(id(12)),
            ByteArray(16),
            ByteArray(32),
        )
        return ProtectedLocalAccount(state, credentialRevision, credential)
    }

    @Test
    fun unrelatedWritesPreserveIdentityCandidateWhileOldEpochRemainsStrict() = runTest {
        val owner = Any()
        val fence = LocalMasterRpcSessionFence().also { it.bind(owner) }
        val session = sdkSession()
        try {
            val epoch = assertNotNull(fence.captureSessionEpoch(owner))
            assertTrue(fence.prepareIdentityApplicationSession(owner, session, identity))
            assertFalse(fence.existingIdentitySessionCurrent(owner, session, identity))
            assertNull(fence.captureResourceSession(owner, session))

            // Unrelated employee sign-in/logout or policy write advances epoch without cutting identity candidate.
            fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.None)
            fence.beforeProtectedWrite(
                LocalMasterRpcSessionInvalidation.Account(
                    account(identity.copy(actorId = id(9), sessionId = id(10)), SessionStatus.ACTIVE),
                    Revision(0),
                ),
            )
            fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.Policy(scope, id(9)))

            assertFalse(fence.retainApplicationSession(owner, epoch, session, identity))
            assertFalse(fence.completeResourceApplicationSession(owner, session, identity))
            assertTrue(fence.completeIdentityApplicationSession(owner, session, identity))
            assertTrue(fence.existingIdentitySessionCurrent(owner, session, identity))
            assertNull(fence.captureResourceSession(owner, session))
        } finally {
            session.revoke()
        }
    }

    @Test
    fun relevantRevocationCutsStagedIdentityCandidateFailClosed() = runTest {
        val invalidations = listOf(
            LocalMasterRpcSessionInvalidation.Account(account(identity, SessionStatus.REVOKED), Revision(0)),
            LocalMasterRpcSessionInvalidation.Account(account(identity, SessionStatus.REVOKED, enabled = false), Revision(0)),
            LocalMasterRpcSessionInvalidation.Account(
                account(identity, SessionStatus.ACTIVE, credentialRevision = Revision(1)),
                Revision(0),
            ),
            LocalMasterRpcSessionInvalidation.Admission(
                LocalDeviceAdmission(scope, identity.deviceId, identity.admissionRevision, false, null, null, emptySet()),
            ),
            LocalMasterRpcSessionInvalidation.All,
        )
        for (invalidation in invalidations) {
            val owner = Any()
            val fence = LocalMasterRpcSessionFence().also { it.bind(owner) }
            val session = sdkSession()
            try {
                assertTrue(fence.prepareIdentityApplicationSession(owner, session, identity))
                fence.beforeProtectedWrite(invalidation)
                assertFalse(session.isActive)
                assertFalse(fence.completeIdentityApplicationSession(owner, session, identity))
                assertFalse(fence.existingIdentitySessionCurrent(owner, session, identity))
            } finally {
                session.revoke()
            }
        }
    }
}
