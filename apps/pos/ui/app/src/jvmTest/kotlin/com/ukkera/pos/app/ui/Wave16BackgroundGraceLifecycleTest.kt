package com.ukkera.pos.app.ui

import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalPresentationHostCore
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionAttachmentKey
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionEndResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInFailure
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.types.BackgroundGracePreset
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.PosBackgroundGraceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave16BackgroundGraceLifecycleTest {

    private class FakeBranchSession(
        override val display: SessionDisplayContext,
        override val isRemoteMasterClient: Boolean = true,
    ) : BranchUiSession {
        override val attachmentKey: LocalSessionAttachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)
        override val attachmentUpdates = MutableStateFlow<LocalSessionAttachmentKey?>(attachmentKey)
        override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        var currentCalls = 0
        var logoutCalls = 0
        var closed = false
        var failCurrentUnavailable = false

        override fun isCurrent(): Boolean = !closed

        override suspend fun current(): LocalSessionCheckResult {
            currentCalls++
            if (failCurrentUnavailable) {
                return LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, attachmentKey)
            }
            return LocalSessionCheckResult.Current(display, attachmentKey)
        }

        override suspend fun mayRestore(route: AppRoute): Boolean = true

        override suspend fun logout(): LocalSessionEndResult {
            logoutCalls++
            return LocalSessionEndResult.REVOKED
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeGateway(private val session: BranchUiSession) : BranchUiGateway {
        override val configured: Boolean = true
        override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
            if (account == "cashier.one") SignInResult.Authenticated(session)
            else SignInResult.Rejected(SignInFailure.DENIED)
    }

    private class CountingCloseable : AutoCloseable {
        var closes = 0
        override fun close() {
            closes++
        }
    }

    private fun sampleDisplay(): SessionDisplayContext = SessionDisplayContext(
        actorId = DomainId.random(),
        companyId = DomainId.random(),
        branchId = DomainId.random(),
        actorName = "Cashier One",
        companyName = "Synthetic Store",
        branchName = "Main Branch",
        allowedAreas = setOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.STOCK),
    )

    private suspend fun signInToCashier(runtime: UkkeraRuntime) {
        runtime.openSignIn(company = false, token = runtime.navigator.token())
        runtime.signIn("cashier.one", "synthetic-secret".toCharArray(), runtime.navigator.token())
        assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)
    }

    @Test
    fun briefBackgroundWithinGracePreservesSessionScreenAndSkipsLogout() = runTest {
        val original = PosBackgroundGraceStore.current()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        PosBackgroundGraceStore.set(BackgroundGracePreset.FIFTEEN_MINUTES)
        val session = FakeBranchSession(sampleDisplay())
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = FakeGateway(session),
                platform = PlatformCapabilities(PlatformFamily.IOS),
            ),
        )
        val reportHost = CountingCloseable()
        val docHost = CountingCloseable()
        val reportBinding = CountingCloseable()
        val docBinding = CountingCloseable()
        val hostCore = LocalPresentationHostCore(runtime = runtime, reports = reportHost, documents = docHost)
        try {
            signInToCashier(runtime)
            runtime.navigate(NavigationAction.SelectArea(AppArea.ORDERS), runtime.navigator.token())
            assertEquals(AppRoute.Orders, runtime.navigator.state.value.activeEntry.route)

            hostCore.bind(
                owner = Any(),
                bindReports = { reportBinding },
                bindDocuments = { docBinding },
            )

            // Pause for 1 second (well within 15m grace window)
            hostCore.pauseForBackground(nowMonotonicMs = 10_000L)
            assertEquals(1, reportBinding.closes, "Transient report binding should close on background pause")
            assertEquals(1, docBinding.closes, "Transient document binding should close on background pause")
            assertTrue(runtime.backgroundPaused.value)
            assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)
            assertEquals(0, session.logoutCalls)
            assertFalse(session.closed)
            assertFalse(runtime.presentation.value.revocationPending)
            assertFalse(runtime.presentation.value.locallyLocked)

            // Resume after 1 second -> stays unlocked on the exact same screen
            val preserved = hostCore.resumeFromBackground(nowMonotonicMs = 11_000L)
            runCurrent()
            assertTrue(preserved)
            assertFalse(runtime.backgroundPaused.value)
            assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)
            assertEquals(AppRoute.Orders, runtime.navigator.state.value.activeEntry.route)
            assertEquals(0, session.logoutCalls)
            assertFalse(session.closed)
            assertFalse(runtime.presentation.value.revocationPending)
            assertFalse(runtime.presentation.value.locallyLocked)
        } finally {
            hostCore.close()
            PosBackgroundGraceStore.set(original)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun exceedingConfiguredGraceLocksSessionAndRepeatedPauseDoesNotExtendTimer() = runTest {
        val original = PosBackgroundGraceStore.current()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        PosBackgroundGraceStore.set(BackgroundGracePreset.FIVE_MINUTES)
        val session = FakeBranchSession(sampleDisplay())
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = FakeGateway(session),
                platform = PlatformCapabilities(PlatformFamily.ANDROID),
            ),
        )
        val hostCore = LocalPresentationHostCore<CountingCloseable, CountingCloseable>(
            runtime = runtime,
            reports = null,
            documents = null,
        )
        try {
            signInToCashier(runtime)
            // Initial pause at t = 1_000ms
            hostCore.pauseForBackground(nowMonotonicMs = 1_000L)
            // Duplicate pause at t = 250_000ms must NOT reset the grace origin
            hostCore.pauseForBackground(nowMonotonicMs = 250_000L)

            // Resume at t = 301_000ms (elapsed = 300_000ms == 5m) -> must lock!
            val preserved = hostCore.resumeFromBackground(nowMonotonicMs = 301_000L)
            runCurrent()
            assertFalse(preserved)
            assertFalse(runtime.backgroundPaused.value)
            assertEquals(SecurityRoot.BOOTSTRAP, runtime.navigator.state.value.root)
            assertTrue(runtime.presentation.value.locallyLocked)
            assertEquals(1, session.logoutCalls)
            assertTrue(session.closed)
        } finally {
            hostCore.close()
            PosBackgroundGraceStore.set(original)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun lockForBackgroundStillLocksImmediatelyRegardlessOfGraceSetting() = runTest {
        val original = PosBackgroundGraceStore.current()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        PosBackgroundGraceStore.set(BackgroundGracePreset.FOUR_HOURS)
        val session = FakeBranchSession(sampleDisplay())
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = FakeGateway(session),
                platform = PlatformCapabilities(PlatformFamily.IOS),
            ),
        )
        val hostCore = LocalPresentationHostCore<CountingCloseable, CountingCloseable>(
            runtime = runtime,
            reports = null,
            documents = null,
        )
        try {
            signInToCashier(runtime)
            hostCore.lockForBackground()
            runCurrent()
            assertEquals(SecurityRoot.BOOTSTRAP, runtime.navigator.state.value.root)
            assertTrue(runtime.presentation.value.locallyLocked)
            assertEquals(1, session.logoutCalls)
            assertTrue(session.closed)
        } finally {
            hostCore.close()
            PosBackgroundGraceStore.set(original)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun backgroundPauseSuspendsPeriodicSessionCheckSoSuspendedSocketsDoNotEvictUser() = runTest {
        val original = PosBackgroundGraceStore.current()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        PosBackgroundGraceStore.set(BackgroundGracePreset.FIFTEEN_MINUTES)
        val session = FakeBranchSession(sampleDisplay(), isRemoteMasterClient = true)
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = FakeGateway(session),
                platform = PlatformCapabilities(PlatformFamily.IOS),
            ),
        )
        try {
            signInToCashier(runtime)
            val monitorJob = launch { runtime.monitorAuthenticatedSession() }
            runCurrent()

            // Simulate backgrounding and OS suspending network sockets for 60 seconds
            runtime.pauseForBackground(nowMonotonicMs = 5_000L)
            session.failCurrentUnavailable = true
            advanceTimeBy(60_000L)
            runCurrent()

            // Must NOT have polled session.current() or kicked the user out!
            assertEquals(0, session.currentCalls)
            assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)
            assertFalse(runtime.presentation.value.locallyLocked)

            // Network recovers on foreground return within 15m grace
            session.failCurrentUnavailable = false
            val preserved = runtime.resumeFromBackground(nowMonotonicMs = 65_000L)
            assertTrue(preserved)
            advanceTimeBy(4_000L)
            runCurrent()
            assertTrue(session.currentCalls >= 1, "Expected periodic session check to resume after foreground return")
            assertEquals(SecurityRoot.BRANCH_WORKSPACE, runtime.navigator.state.value.root)
            monitorJob.cancel()
        } finally {
            runtime.close()
            PosBackgroundGraceStore.set(original)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun negativeClockDeltaFailsClosedAndReactiveSettingsStateTracksStore() = runTest {
        val original = PosBackgroundGraceStore.current()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val session = FakeBranchSession(sampleDisplay())
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = FakeGateway(session),
                platform = PlatformCapabilities(PlatformFamily.ANDROID),
            ),
        )
        try {
            BackgroundGracePreferenceState.select(BackgroundGracePreset.THIRTY_MINUTES)
            assertEquals(BackgroundGracePreset.THIRTY_MINUTES, BackgroundGracePreferenceState.preset.value)
            PosBackgroundGraceStore.set(BackgroundGracePreset.FOUR_HOURS)
            assertEquals(BackgroundGracePreset.FOUR_HOURS, BackgroundGracePreferenceState.preset.value)

            signInToCashier(runtime)
            runtime.pauseForBackground(nowMonotonicMs = 50_000L)
            val preserved = runtime.resumeFromBackground(nowMonotonicMs = 49_000L)
            runCurrent()
            assertFalse(preserved)
            assertEquals(SecurityRoot.BOOTSTRAP, runtime.navigator.state.value.root)
            assertEquals(1, session.logoutCalls)
        } finally {
            runtime.close()
            PosBackgroundGraceStore.set(original)
            Dispatchers.resetMain()
        }
    }
}
