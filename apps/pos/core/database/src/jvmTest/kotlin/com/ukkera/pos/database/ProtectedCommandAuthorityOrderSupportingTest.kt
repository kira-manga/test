package com.ukkera.pos.database

import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalSessions
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SessionTransition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Self-authored schedules from protected-command-authority-order-supporting-v1.0.1.json. */
class ProtectedCommandAuthorityOrderSupportingTest {
    private enum class Cut { EMPLOYEE, SESSION, DEVICE, POLICY }

    @Test fun employeeDisableBothWriterOrders() = orders(Cut.EMPLOYEE)
    @Test fun sessionRevokeBothWriterOrders() = orders(Cut.SESSION)
    @Test fun deviceWithdrawalBothWriterOrders() = orders(Cut.DEVICE)
    @Test fun policyReductionBothWriterOrders() = orders(Cut.POLICY)

    private fun orders(cut: Cut) = runTest {
        for (commitFirst in listOf(true, false)) withCurrentFixture { fixture ->
            coroutineScope {
                val principal = localAuthorizationPrincipal()
                val request = fixture.request()
                val initialAggregates = fixture.snapshot().getValue("aggregate_state").size
                val held = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val securityEntered = CompletableDeferred<Unit>()
                val store = fixture.kernel(StoreFaultProbe { cutPoint ->
                    if (commitFirst && cutPoint == StoreFaultPoint.BEFORE_COMMIT) {
                        check(held.complete(Unit))
                        release.await()
                    }
                })
                suspend fun withdraw() = fixture.protectedStore.transaction { transaction ->
                    check(securityEntered.complete(Unit))
                    applyCut(fixture, transaction, cut)
                    if (!commitFirst) {
                        check(held.complete(Unit))
                        release.await()
                    }
                }

                val reply = if (commitFirst) {
                    val command = async(Dispatchers.Default) { store.execute(principal, request) }
                    held.await()
                    val revocation = async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) { withdraw() }
                    try {
                        assertFalse(securityEntered.isCompleted, "$cut security writer overtook staged business work")
                    } finally { release.complete(Unit) }
                    command.await().also { revocation.await() }
                } else {
                    val revocation = async(Dispatchers.Default) { withdraw() }
                    held.await()
                    val command = async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                        store.execute(principal, request)
                    }
                    try {
                        assertFalse(command.isCompleted, "$cut command overtook the protected security writer")
                    } finally { release.complete(Unit) }
                    revocation.await()
                    command.await()
                }
                val expected = if (commitFirst) 1 else 0
                if (commitFirst) {
                    val recorded = assertIs<MutationReply.Recorded>(reply)
                    assertTrue(recorded.committed)
                    assertEquals(request.operationId, recorded.operationId)
                    assertEquals(TEST_ACTOR, recorded.originalActorId)
                    assertEquals("1", recorded.result.copyBytes().decodeToString())
                } else assertLocalAuthDenied(reply)
                if (commitFirst || cut != Cut.POLICY) assertEquals(expected, fixture.handler.prepareCount)

                val durable = fixture.snapshot()
                assertEquals(initialAggregates + expected, durable.getValue("aggregate_state").size)
                for (table in listOf("operation_result", "journal_envelope", "audit_event", "unique_claim"))
                    assertEquals(expected, durable.getValue(table).size, "$cut/$table")
                assertEquals(2 * expected, durable.getValue("outbox_intent").size)
                assertLocalAuthDenied(store.lookup(principal, fixture.identity(request)))
                assertLocalAuthDenied(store.execute(principal, request))
                assertLocalAuthDenied(store.execute(principal, fixture.request(9999)))
                assertEquals(durable, fixture.snapshot())
                println("$cut ${if (commitFirst) "COMMIT_FIRST" else "REVOKE_FIRST"} verified")
            }
        }
    }

    private suspend fun applyCut(fixture: LocalAuthorizationStoreFixture, transaction: RoomLocalSecurityTransaction, cut: Cut) {
        when (cut) {
            Cut.EMPLOYEE, Cut.SESSION -> {
                val before = assertNotNull(transaction.readAccount(TEST_SCOPE, TEST_ACTOR))
                val transition = if (cut == Cut.EMPLOYEE) LocalSessions.disable(before)
                    else LocalSessions.revoke(before, testId(9110))
                assertTrue(transaction.replaceAccount(before.revision, assertIs<SessionTransition.Applied>(transition).state))
            }
            Cut.DEVICE -> assertTrue(transaction.revokeAdmission(TEST_SCOPE, TEST_AUTHORITY.deviceId))
            Cut.POLICY -> {
                val before = assertNotNull(transaction.readPolicy(TEST_SCOPE, TEST_ACTOR))
                val next = fixture.policy(before.revision.next().value,
                    grants = listOf(allowLocal(SecurityAction.OPERATION_RESULT_RECOVERY, GrantEffect.DENY)))
                assertTrue(transaction.replacePolicy(before.revision, next))
            }
        }
    }
}
