package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppNavigator
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.types.DomainId
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Self-authored supporting verification for #199 / #40 / RSC-052:
 * Exercises the real production [DesktopAppHost] + [DesktopPrivateRouteCheckpointStore] +
 * [UkkeraRuntime] cold-reopen pipeline without injecting checkpoints via test APIs.
 * Installed Android/iOS/desktop UI binary execution remains separately tracked in #63/#61.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PrivateNavigationColdReopenSupportingTest {
    private val companyId = DomainId("11111111-1111-4111-8111-111111111111")
    private val branchId = DomainId("22222222-2222-4222-8222-222222222222")
    private val employeeA = DomainId("33333333-3333-4333-8333-333333333333")
    private val employeeB = DomainId("44444444-4444-4444-8444-444444444444")
    private val orderId = DomainId("55555555-5555-4555-8555-555555555555")

    private fun displayFor(actorId: DomainId, name: String): SessionDisplayContext = SessionDisplayContext(
        actorId = actorId,
        companyId = companyId,
        branchId = branchId,
        actorName = name,
        companyName = "Synthetic Co",
        branchName = "Main Branch",
        allowedAreas = setOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.STOCK),
    )

    private class ControlledSession(
        override val display: SessionDisplayContext,
        private val allowedRoutes: Set<AppRoute>,
        private val holdOnRoute: AppRoute? = null,
    ) : BranchUiSession {
        val validationCalls = mutableListOf<AppRoute>()
        val heldReached = CompletableDeferred<AppRoute>()
        val releaseHeld = CompletableDeferred<Boolean>()
        override val attachmentKey: LocalSessionAttachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)

        override fun isCurrent(): Boolean = true
        override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display, attachmentKey)
        override suspend fun mayRestore(route: AppRoute): Boolean {
            validationCalls += route
            if (route == holdOnRoute) {
                heldReached.complete(route)
                return releaseHeld.await()
            }
            return route in allowedRoutes
        }
        override suspend fun logout(): LocalSessionEndResult = LocalSessionEndResult.REVOKED
        override fun close() = Unit
    }

    private class ControlledGateway(private val sessionForAccount: (String) -> BranchUiSession?) : BranchUiGateway {
        override val configured: Boolean = true
        var signInCalls = 0
        override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> {
            signInCalls++
            val session = sessionForAccount(account) ?: return SignInResult.Rejected(SignInFailure.DENIED)
            return SignInResult.Authenticated(session)
        }
    }

    private fun newRuntime(
        dir: Path,
        gateway: BranchUiGateway,
        mode: LocalSetupCompositionMode = LocalSetupCompositionMode.LIVE,
    ): UkkeraRuntime = UkkeraRuntime(
        AppDependencies(
            branchGateway = gateway,
            platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            compositionMode = mode,
            routeCheckpointStore = DesktopPrivateRouteCheckpointStore(dir),
        ),
    )

    private suspend fun signIn(runtime: UkkeraRuntime, account: String) {
        runtime.openSignIn(company = false, token = runtime.navigator.token())
        runtime.signIn(account, "synthetic-pass-199".toCharArray(), runtime.navigator.token())
    }

    @Test
    fun cleanDetailRouteSurvivesProcessRecreationWithQuarantineAndLiveMasterRevalidation() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dir = Files.createTempDirectory("pos-199-cold-reopen-")
        var first: UkkeraRuntime? = null
        var second: UkkeraRuntime? = null
        try {
            val allowed = setOf<AppRoute>(AppRoute.Cashier, AppRoute.Orders, AppRoute.Order(orderId), AppRoute.Stock)
            val session1 = ControlledSession(displayFor(employeeA, "Emp A"), allowed)
            first = newRuntime(dir, ControlledGateway { if (it == "emp_a") session1 else null })
            signIn(first, "emp_a")
            assertTrue(first.privateNavigation.isProtectedFrameAllowed)

            // Navigate to clean permitted detail route: Orders -> Order(orderId).
            first.navigate(NavigationAction.SelectArea(AppArea.ORDERS), first.navigator.token())
            first.navigate(NavigationAction.Push(AppRoute.Order(orderId)), first.navigator.token())
            assertEquals(AppRoute.Order(orderId), first.navigator.state.value.activeEntry.route)

            // Close runtime #1 (simulates clean process exit / recreation).
            first.close()
            first = null

            // Inspect persisted checkpoint on disk: minimal route-only JSON, private permissions, no password.
            val file = dir.resolve("route-checkpoint.v1.json")
            assertTrue(Files.exists(file), "Persisted route checkpoint must exist on disk")
            val raw = Files.readString(file)
            assertFalse(raw.contains("synthetic-pass-199"), "Checkpoint must never store credentials")
            assertTrue(raw.contains(orderId.value), "Checkpoint must record the clean detail route ID")
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
            }

            // Cold reopen: brand-new UkkeraRuntime reads & quarantines from disk automatically.
            val session2 = ControlledSession(displayFor(employeeA, "Emp A"), allowed)
            val gateway2 = ControlledGateway { if (it == "emp_a") session2 else null }
            second = newRuntime(dir, gateway2)

            // RSC-052-A01: Cold start renders BOOTSTRAP only, zero protected frames, zero auth bypass.
            assertEquals(SecurityRoot.BOOTSTRAP, second.navigator.state.value.root)
            assertNull(second.presentation.value.display)
            assertFalse(second.privateNavigation.isProtectedFrameAllowed)
            assertEquals(0, gateway2.signInCalls)
            assertTrue(session2.validationCalls.isEmpty())

            // Fresh authentication + live Master route revalidation restores the authorized route.
            signIn(second, "emp_a")
            assertTrue(second.restoreAuthenticatedRoutes(), "Same authorized employee must restore clean detail route")
            assertEquals(AppArea.ORDERS, second.navigator.state.value.selectedArea)
            assertEquals(AppRoute.Order(orderId), second.navigator.state.value.activeEntry.route)
            assertTrue(AppRoute.Order(orderId) in session2.validationCalls, "Master mayRestore must validate restored route")
        } finally {
            try { first?.close() } finally {
                try { second?.close() } finally {
                    dir.toFile().deleteRecursively()
                    Dispatchers.resetMain()
                }
            }
        }
    }

    @Test
    fun changedEmployeeMissingEntityInterruptedValidationDirtyDraftAndSignOutFailClosed() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dir = Files.createTempDirectory("pos-199-negatives-")
        val runtimes = mutableListOf<UkkeraRuntime>()
        try {
            val allowedA = setOf<AppRoute>(AppRoute.Cashier, AppRoute.Orders, AppRoute.Order(orderId), AppRoute.Stock)
            fun seedCleanCheckpoint() = run {
                val s = ControlledSession(displayFor(employeeA, "Emp A"), allowedA)
                val r = newRuntime(dir, ControlledGateway { s }).also { runtimes += it }
                r to s
            }

            // 1. Changed employee rejects Employee A's checkpoint with 0 mayRestore calls and clears disk.
            val (r1, _) = seedCleanCheckpoint()
            signIn(r1, "emp_a")
            r1.navigate(NavigationAction.SelectArea(AppArea.ORDERS), r1.navigator.token())
            r1.navigate(NavigationAction.Push(AppRoute.Order(orderId)), r1.navigator.token())
            r1.close()

            val sessionB = ControlledSession(displayFor(employeeB, "Emp B"), allowedA)
            val r2 = newRuntime(dir, ControlledGateway { sessionB }).also { runtimes += it }
            signIn(r2, "emp_b")
            assertFalse(r2.restoreAuthenticatedRoutes(), "Different employee must never restore Employee A's checkpoint")
            assertTrue(sessionB.validationCalls.isEmpty(), "Wrong owner must never call mayRestore")
            assertFalse(Files.exists(dir.resolve("route-checkpoint.v1.json")), "Rejected checkpoint must be cleared from disk")
            r2.close()

            // 2. Missing/unauthorized entity denies restoration, keeps safe workspace root, and clears disk.
            val (r3, _) = seedCleanCheckpoint()
            signIn(r3, "emp_a")
            r3.navigate(NavigationAction.SelectArea(AppArea.ORDERS), r3.navigator.token())
            r3.navigate(NavigationAction.Push(AppRoute.Order(orderId)), r3.navigator.token())
            r3.close()

            val deniedSession = ControlledSession(displayFor(employeeA, "Emp A"), setOf(AppRoute.Cashier, AppRoute.Orders, AppRoute.Stock))
            val r4 = newRuntime(dir, ControlledGateway { deniedSession }).also { runtimes += it }
            signIn(r4, "emp_a")
            assertFalse(r4.restoreAuthenticatedRoutes(), "Missing/unauthorized detail route must not restore")
            assertEquals(AppArea.CASHIER, r4.navigator.state.value.selectedArea)
            assertFalse(Files.exists(dir.resolve("route-checkpoint.v1.json")), "Denied checkpoint must be cleared from disk")
            r4.close()

            // 3. Interrupted validation cancels cleanly, clears disk, and cannot be replayed.
            val (r5, _) = seedCleanCheckpoint()
            signIn(r5, "emp_a")
            r5.navigate(NavigationAction.SelectArea(AppArea.ORDERS), r5.navigator.token())
            r5.navigate(NavigationAction.Push(AppRoute.Order(orderId)), r5.navigator.token())
            r5.close()

            val heldSession = ControlledSession(displayFor(employeeA, "Emp A"), allowedA, holdOnRoute = AppRoute.Order(orderId))
            val r6 = newRuntime(dir, ControlledGateway { heldSession }).also { runtimes += it }
            signIn(r6, "emp_a")
            val job = async(start = CoroutineStart.UNDISPATCHED) { r6.restoreAuthenticatedRoutes() }
            runCurrent()
            assertEquals(AppRoute.Order(orderId), heldSession.heldReached.await())
            job.cancel()
            assertFailsWith<CancellationException> { job.await() }
            assertEquals(AppArea.CASHIER, r6.navigator.state.value.selectedArea)
            assertFalse(Files.exists(dir.resolve("route-checkpoint.v1.json")), "Cancelled validation must clear persisted checkpoint")
            assertFalse(r6.restoreAuthenticatedRoutes(), "Consumed/interrupted checkpoint cannot be replayed")
            r6.close()

            // 4. Dirty draft immediately clears persisted checkpoint so cold reopen has nothing to restore.
            val (r7, _) = seedCleanCheckpoint()
            signIn(r7, "emp_a")
            r7.navigate(NavigationAction.SelectArea(AppArea.ORDERS), r7.navigator.token())
            r7.navigate(NavigationAction.Push(AppRoute.Order(orderId)), r7.navigator.token())
            assertTrue(Files.exists(dir.resolve("route-checkpoint.v1.json")))
            r7.navigator.setRootDraft(true)
            assertFalse(Files.exists(dir.resolve("route-checkpoint.v1.json")), "Entering a dirty draft must clear persisted checkpoint")
            r7.close()

            // 5. Production scoped media request populates cache, serves cache hit, refuses signed-out
            //    or racing sessions, and explicit sign-out clears persisted checkpoint and wipes media bytes.
            val loaderCalls = java.util.concurrent.atomic.AtomicInteger(0)
            val payload = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
            val mediaGate = CompletableDeferred<Unit>()
            val mediaReached = CompletableDeferred<Unit>()
            var blockLoader = false
            val mediaLoader = ScopedMediaLoader { _, key ->
                loaderCalls.incrementAndGet()
                if (blockLoader) {
                    mediaReached.complete(Unit)
                    mediaGate.await()
                }
                ScopedMediaAsset(key, "image/png", payload.copyOf())
            }
            val r8 = UkkeraRuntime(
                AppDependencies(
                    branchGateway = ControlledGateway { ControlledSession(displayFor(employeeA, "Emp A"), allowedA) },
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                    routeCheckpointStore = DesktopPrivateRouteCheckpointStore(dir),
                    mediaLoader = mediaLoader,
                ),
            ).also { runtimes += it }
            // Unauthenticated request must refuse without calling the loader.
            assertNull(r8.loadScopedMedia("thumb-1"), "Signed-out runtime must refuse media load")
            assertEquals(0, loaderCalls.get(), "Signed-out media request must not invoke loader")

            signIn(r8, "emp_a")
            r8.navigate(NavigationAction.SelectArea(AppArea.ORDERS), r8.navigator.token())
            r8.navigate(NavigationAction.Push(AppRoute.Order(orderId)), r8.navigator.token())

            val firstLoaded = assertNotNull(r8.loadScopedMedia("thumb-1"), "Authenticated media request must succeed")
            assertEquals("image/png", firstLoaded.mimeType)
            assertContentEquals(payload, firstLoaded.bytes)
            assertEquals(1, loaderCalls.get(), "Initial media request must invoke loader once")
            assertEquals(1, r8.mediaCache.entryCount)
            firstLoaded.wipe()

            // Second request through the production entry point hits the session-scoped cache without re-invoking loader.
            val cachedLoaded = assertNotNull(r8.loadScopedMedia("thumb-1"), "Cached media request must hit cache")
            assertContentEquals(payload, cachedLoaded.bytes)
            assertEquals(1, loaderCalls.get(), "Second media request must be served from cache")
            cachedLoaded.wipe()
            assertTrue(Files.exists(dir.resolve("route-checkpoint.v1.json")))

            // Concurrent sign-out during an in-flight media fetch must wipe and refuse to cache or disclose bytes.
            blockLoader = true
            val inFlight = async(start = CoroutineStart.UNDISPATCHED) { r8.loadScopedMedia("thumb-race") }
            runCurrent()
            mediaReached.await()
            r8.signOut()
            mediaGate.complete(Unit)
            assertNull(inFlight.await(), "Media load racing with sign-out must not disclose bytes")
            assertNull(r8.peekScopedMedia("thumb-1"), "Signed-out peek must return null")
            assertNull(r8.peekScopedMedia("thumb-race"), "Racing media must not enter cache after sign-out")
            assertFalse(Files.exists(dir.resolve("route-checkpoint.v1.json")), "Explicit sign-out must clear persisted checkpoint")
            assertEquals(0, r8.mediaCache.entryCount, "Sign-out must evict scoped media cache")
            assertEquals(0, r8.mediaCache.usedBytes, "Sign-out must zero used media bytes")
            assertTrue(r8.mediaCache.wipedBytesTotal >= payload.size, "Sign-out must wipe evicted media bytes")
            r8.close()

            // 6. Corrupt / oversized checkpoint on disk fails closed and is purged on cold start.
            Files.writeString(dir.resolve("route-checkpoint.v1.json"), "{not-valid-json")
            val r9 = newRuntime(dir, ControlledGateway { null }).also { runtimes += it }
            assertEquals(SecurityRoot.BOOTSTRAP, r9.navigator.state.value.root)
            assertFalse(Files.exists(dir.resolve("route-checkpoint.v1.json")), "Corrupt checkpoint must be purged")
            r9.close()
        } finally {
            runtimes.forEach { runCatching { it.close() } }
            dir.toFile().deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun desktopStoreRejectsOversizedAndSymlinkCheckpoints() {
        val dir = Files.createTempDirectory("pos-199-store-")
        val outside = Files.createTempFile("pos-199-outside-", ".json")
        try {
            val store = DesktopPrivateRouteCheckpointStore(dir)
            val oversized = "x".repeat(AppNavigator.MAX_CHECKPOINT_CHARS + 1)
            store.write(oversized)
            assertNull(store.read(), "Oversized checkpoint must not be written or read")

            Files.writeString(outside, "{\"version\":1}")
            val link = dir.resolve("route-checkpoint.v1.json")
            Files.createSymbolicLink(link, outside)
            assertNull(store.read(), "Symlinked checkpoint must be refused")

            store.write("{\"valid\":true}")
            assertEquals("{\"version\":1}", Files.readString(outside), "Write must never follow a symlink target")
        } finally {
            dir.toFile().deleteRecursively()
            Files.deleteIfExists(outside)
        }
    }
}
