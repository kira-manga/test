package com.ukkera.pos.app.gateway.independent.sessionzeroaccessv1

import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionLifecycle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * Executable, unchanged LZA-C02 v1.0.0 exact-session-ID assertion slice. Controlled renewal data
 * supplies the frozen same ID, current employee/device/branch, revision 10 and empty grants.
 * It proves no real token rotation or durable Master lineage. Exact lifecycle request-ID,
 * F-PENDING/effect, installed controls and genuine M01 assertions remain unbound/NOT_RUN.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionGatewayFrozenZeroAccessRenewalSliceTest {
    @Test
    fun lzaC02_successfulZeroAccessRenewalRetainsExactFrozenSessionIdAndNoIndependentSignIn() = runTest {
        val freeze = FrozenLocalSessionZeroAccessV1.load()
        val oracle = freeze.case("LZA-C02")
        val fixture = ZeroAccessGatewayFixture.create(freeze, StandardTestDispatcher(testScheduler))
        var waiting: Deferred<LocalSessionCheckResult>? = null
        try {
            val session = fixture.attachZeroAccessInput()
            val original = fixture.observeJournals().sessions.single()
            val reply = fixture.client.holdSameSessionRenewal(freeze.zeroPolicy())
            val refreshWait = async { session.refresh() }.also { waiting = it }
            reply.captured.await()
            reply.release()
            val renewed = assertIs<LocalSessionCheckResult.Current>(refreshWait.await(),
                oracle.message("status", "successful current same-session zero-access renewal remains valid"))
            assertTrue(renewed.display.allowedAreas.isEmpty(),
                oracle.message("operationalGrants", "renewal adds no operational entry"))
            assertTrue(session.isCurrent(), oracle.message("forcedLoginFailure", "renewal does not force login failure"))
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value,
                oracle.message("status", "zero-access renewal leaves the local lifecycle active"))
            val after = fixture.observeJournals().sessions.single()
            assertEquals(oracle.text("sessionId"), after.sessionId.value,
                oracle.message("sessionId", "the renewed client row has the exact authored frozen session ID"))
            assertEquals(original.sessionId, after.sessionId,
                oracle.message("sessionId", "successful renewal retains exact same-ID equality"))
            assertEquals(original.clientLocalId, after.clientLocalId,
                oracle.message("newIndependentSessions", "the same original client session row is retained"))
            assertEquals(freeze.employeeIdentity(), after.identity,
                oracle.message("status", "the original employee/branch/device tuple is unchanged"))
            assertIs<LocalSessionCheckResult.Current>(session.current(),
                oracle.message("controls", "one explicit session-status action remains current"))
            runCurrent()
            assertEquals(oracle.int("newIndependentSessions"), fixture.client.signInCalls.get() - 1,
                oracle.message("newIndependentSessions", "renewal dispatches no independent new sign-in"))
            assertEquals(oracle.int("automaticBusinessSubmissions"), fixture.client.protectedCalls.size,
                oracle.message("automaticBusinessSubmissions", "renewal/status dispatch no automatic business work"))
            fixture.retireAndReopenJournals()
            assertEquals(listOf(after), fixture.observeJournals().sessions,
                oracle.message("sessionId", "fresh encrypted readers retain the exact renewed client session metadata"))
        } finally { waiting?.cancel(); fixture.close() }
    }
}
