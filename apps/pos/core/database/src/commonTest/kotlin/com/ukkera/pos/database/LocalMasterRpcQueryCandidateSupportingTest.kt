package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds

/** Self-authored, NOT independent. Production fence + genuine SDK scopes, inert
 * account/identity DATA and controlled principal-interval latches. These tests
 * do not perform native authentication, SQL, physical admission or disclosure.
 * Genuine query/native verification is covered separately by the TCP fixture.
 * Expectations were frozen before implementation; see the QRS v1.0.2 mapping. */
class LocalMasterRpcQueryCandidateSupportingTest {
    @Test fun unrelatedWritesPreserveCandidateButOldEpochAdmissionRemainsStrict() = runTest {
        fixture { f ->
            val epoch = assertNotNull(f.fence.captureSessionEpoch(f.owner))
            assertTrue(f.prepare())
            assertNull(f.fence.captureResourceSession(f.owner, f.session))
            f.fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.None)
            f.fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.Account(
                f.account(f.identity.copy(actorId = id(8)), SessionStatus.REVOKED), Revision(0)))
            f.fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.Policy(f.identity.scope, id(8)))
            assertFalse(f.fence.retainResourceApplicationSession(f.owner, epoch, f.session, f.identity))
            assertTrue(f.complete())
            assertTrue(assertNotNull(f.fence.captureResourceSession(f.owner, f.session)).stateCurrent())
        }
    }

    @Test fun stillActiveExactSessionSurvivesSameEmployeeAccountWrite() = runTest {
        fixture { f ->
            assertTrue(f.prepare())
            f.fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.Account(
                f.account(f.identity, SessionStatus.ACTIVE), Revision(0)))
            assertTrue(f.complete())
        }
    }

    @Test fun sessionRevocationWinningFreshReadIntervalDeniesCompletion() = cut {
        LocalMasterRpcSessionInvalidation.Account(it.account(it.identity, SessionStatus.REVOKED), Revision(0))
    }

    @Test fun employeeDisableWinningFreshReadIntervalDeniesCompletion() = cut {
        LocalMasterRpcSessionInvalidation.Account(it.account(it.identity, SessionStatus.REVOKED, enabled = false), Revision(0))
    }

    @Test fun credentialReplacementWinningFreshReadIntervalDeniesCompletion() = cut {
        LocalMasterRpcSessionInvalidation.Account(it.account(it.identity, SessionStatus.ACTIVE, credentialRevision = Revision(1)), Revision(0))
    }

    @Test fun admissionWithdrawalWinningFreshReadIntervalDeniesCompletion() = cut {
        LocalMasterRpcSessionInvalidation.Admission(LocalDeviceAdmission(it.identity.scope, it.identity.deviceId,
            it.identity.admissionRevision, false, null, null, emptySet()))
    }

    @Test fun admissionRevisionChangeWinningFreshReadIntervalDeniesCompletion() = cut {
        LocalMasterRpcSessionInvalidation.Admission(LocalDeviceAdmission(it.identity.scope, it.identity.deviceId,
            Revision(2), false, null, null, emptySet()))
    }

    @Test fun matchingPolicyWinningFreshReadIntervalDeniesCompletion() = cut {
        LocalMasterRpcSessionInvalidation.Policy(it.identity.scope, it.identity.actorId)
    }

    @Test fun unknownMutationWinningFreshReadIntervalDeniesCompletion() = cut {
        LocalMasterRpcSessionInvalidation.All
    }

    @Test fun candidateCannotAuthenticateRetargetOrCompleteWithoutPreparation() = runTest {
        fixture { f ->
            assertFalse(f.complete())
            assertTrue(f.prepare())
            assertNull(f.fence.captureResourceSession(f.owner, f.session))
            assertFalse(f.fence.existingIdentitySessionCurrent(f.owner, f.session, f.identity))
            for (other in listOf(f.identity.copy(actorId = id(8)), f.identity.copy(sessionId = id(9)),
                f.identity.copy(deviceId = id(10)), f.identity.copy(scope = f.identity.scope.copy(branchId = id(11))),
                f.identity.copy(generation = SessionGeneration(2)), f.identity.copy(admissionRevision = Revision(2)),
                f.identity.copy(purpose = AuthenticationPurpose.PRIVILEGED_APPROVAL))) {
                assertFalse(f.fence.prepareResourceApplicationSession(f.owner, f.session, other))
                assertFalse(f.fence.completeResourceApplicationSession(f.owner, f.session, other))
            }
            assertTrue(f.complete())
            assertFalse(f.complete()) // One-way admission, never a reusable fresh-read token.
            assertFalse(f.prepare())
        }
    }

    @Test fun sameDescriptorSdkObjectAndForeignRegistrationCannotAdoptCandidate() = runTest {
        fixture { f ->
            assertTrue(f.prepare())
            val twin = f.sdk()
            try {
                assertFalse(f.fence.completeResourceApplicationSession(f.owner, twin, f.identity))
                assertFalse(f.fence.prepareResourceApplicationSession(Any(), f.session, f.identity))
                assertFalse(f.fence.completeResourceApplicationSession(Any(), f.session, f.identity))
                assertTrue(f.complete())
            } finally { twin.revoke() }
        }
    }

    @Test fun identityOnlyScopeCannotBePromotedToCandidate() = runTest {
        fixture { f ->
            val epoch = assertNotNull(f.fence.captureSessionEpoch(f.owner))
            assertTrue(f.fence.retainApplicationSession(f.owner, epoch, f.session, f.identity))
            assertFalse(f.prepare()); assertFalse(f.complete())
            assertNull(f.fence.captureResourceSession(f.owner, f.session))
        }
    }

    @Test fun explicitRetirementAndSdkRevokeCannotRearmCandidate() = runTest {
        fixture { f ->
            assertTrue(f.prepare()); f.fence.deny()
            assertFalse(f.complete()); assertFalse(f.prepare())
            f.fence.awaitSessionRevocation()
            assertFalse(f.session.isActive)
            assertFalse(f.complete()); assertFalse(f.prepare())
        }
    }

    @Test fun completedResourceStillCutsBeforeMatchingPolicyWrite() = runTest {
        fixture { f ->
            assertTrue(f.prepare()); assertTrue(f.complete())
            val resource = assertNotNull(f.fence.captureResourceSession(f.owner, f.session))
            f.fence.beforeProtectedWrite(LocalMasterRpcSessionInvalidation.Policy(f.identity.scope, f.identity.actorId))
            assertFalse(resource.stateCurrent()); assertFalse(f.session.isActive)
            assertNull(f.fence.captureResourceSession(f.owner, f.session))
        }
    }

    @Test fun pendingCandidatesKeepExistingFiniteCensusLimit() = runTest {
        fixture { f ->
            val scopes = List(129) { f.sdk() }
            try {
                scopes.take(128).forEach { assertTrue(f.fence.prepareResourceApplicationSession(f.owner, it, f.identity)) }
                assertFalse(f.fence.prepareResourceApplicationSession(f.owner, scopes.last(), f.identity))
                assertFalse(f.fence.completeResourceApplicationSession(f.owner, scopes.last(), f.identity))
                assertNull(f.fence.captureResourceSession(f.owner, scopes.first()))
                assertTrue(f.fence.completeResourceApplicationSession(f.owner, scopes.first(), f.identity))
                f.fence.revokeApplicationSession(f.owner, scopes.first())
                assertTrue(f.fence.prepareResourceApplicationSession(f.owner, scopes.last(), f.identity))
            } finally { scopes.forEach { it.revoke() } }
        }
    }

    private fun cut(invalidation: (Fixture) -> LocalMasterRpcSessionInvalidation) = runTest {
        fixture { f ->
            val release = CompletableDeferred<Unit>()
            val pending = async(start = CoroutineStart.UNDISPATCHED) {
                assertTrue(f.prepare())
                release.await()
                f.complete()
            }
            f.fence.beforeProtectedWrite(invalidation(f))
            release.complete(Unit)
            assertFalse(pending.await()); assertFalse(f.session.isActive)
            assertFalse(f.prepare()); assertFalse(f.complete())
            assertNull(f.fence.captureResourceSession(f.owner, f.session))
        }
    }

    private class Fixture {
        val owner = Any()
        val fence = LocalMasterRpcSessionFence().also { it.bind(owner) }
        val identity = LocalMasterRpcSessionIdentity(BranchScope(id(1), id(2), id(3)), id(4), id(5), id(6),
            SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE)
        val session = sdk()
        fun sdk() = RpcApplicationSession(PeerFingerprint("p2f1-" + "a".repeat(52)),
            identity.actorId.value, identity.sessionId.value, 60.seconds)
        suspend fun prepare() = fence.prepareResourceApplicationSession(owner, session, identity)
        suspend fun complete() = fence.completeResourceApplicationSession(owner, session, identity)
        fun account(target: LocalMasterRpcSessionIdentity, status: SessionStatus, enabled: Boolean = true,
            credentialRevision: Revision = Revision(0)): ProtectedLocalAccount {
            val state = LocalAccountSessionState(target.scope, target.actorId, enabled, Revision(1), target.generation,
                listOf(LocalSessionRecord(target.sessionId, target.scope, target.actorId, target.deviceId,
                    target.generation, status, target.purpose)))
            val credential = PasswordHashRecord(CredentialBinding(target.scope, target.actorId, credentialRevision),
                PasswordHashParameters(iterations = 600_000), ProtectedPepperReference(id(12)), ByteArray(16), ByteArray(32))
            return ProtectedLocalAccount(state, credentialRevision, credential)
        }
    }

    private companion object {
        fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString().padStart(12, '0'))
        suspend fun fixture(work: suspend (Fixture) -> Unit) {
            val f = Fixture()
            try { work(f) } finally { f.session.revoke() }
        }
    }
}
