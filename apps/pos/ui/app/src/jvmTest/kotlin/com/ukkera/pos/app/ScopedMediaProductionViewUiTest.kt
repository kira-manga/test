package com.ukkera.pos.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * End-to-end rendered Compose UI + DesktopAppHost composition verification for #199 and #40:
 * - Uses default production DesktopAppHost + AppDependencies (no test mediaLoader override),
 *   verifying concrete PurchasingDocumentScopedMediaLoader is wired into app composition.
 * - Exercises LocalPurchasingDocumentCard's "Preview captured media" action with a genuine
 *   decodable 640x480 PNG fixture, proving a bounded 512x384 thumbnail is decoded and rendered.
 * - Verifies initial fetch, session-scoped cache hit, immediate thumbnail & buffer eviction on
 *   lock and sign-out, cross-actor isolation/denial, and fail-closed rejection of a truncated PNG.
 */
class ScopedMediaProductionViewUiTest {
    @get:Rule val compose = createComposeRule()

    private var host: DesktopAppHost? = null
    private val signInScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val companyId = DomainId("11111111-1111-4111-8111-111111111111")
    private val branchId = DomainId("22222222-2222-4222-8222-222222222222")
    private val actorA = DomainId("33333333-3333-4333-8333-333333333333")
    private val actorB = DomainId("44444444-4444-4444-8444-444444444444")
    private val documentId = DomainId("55555555-5555-4555-8555-555555555555")
    private val pngPayload: ByteArray = createValidPng(width = 640, height = 480)
    private val truncatedPngPrefix: ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a,
        0x00, 0x00, 0x00, 0x0d, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
    )

    private fun createValidPng(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = Color(0x1E, 0x4E, 0x79)
            graphics.fillRect(0, 0, width, height)
            graphics.color = Color(0xF5, 0xF5, 0xF5)
            graphics.fillRect(32, 32, width - 64, height - 64)
        } finally {
            graphics.dispose()
        }
        val out = ByteArrayOutputStream()
        assertTrue(ImageIO.write(image, "png", out), "Valid synthetic PNG fixture must encode")
        return out.toByteArray()
    }

    @After
    fun tearDown() {
        signInScope.cancel()
        val active = host ?: return
        host = null
        SwingUtilities.invokeAndWait { active.close() }
    }

    private fun displayFor(actor: DomainId, name: String): SessionDisplayContext = SessionDisplayContext(
        actorId = actor,
        companyId = companyId,
        branchId = branchId,
        actorName = name,
        companyName = "Synthetic Co",
        branchName = "Synthetic Branch",
        allowedAreas = setOf(AppArea.PURCHASING),
    )

    private inner class ScopedMediaWorkflowGateway(
        private val allowMedia: Boolean,
        private val downloadCalls: AtomicInteger,
        private val payload: ByteArray,
    ) : LocalWorkflowGateway {
        private val docReference = LocalRecordReference(LocalRecordKind.PURCHASING_DOCUMENT, documentId)
        private val docRecord = LocalRecord(
            reference = docReference,
            title = LocalText("Captured Supplier Receipt #101", "إيصال المورد المحفوظ #101"),
            selectable = true,
        )

        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = LocalReadResult.Available(
            LocalWorkflowPage(
                workflow = query.workflow,
                records = listOf(docRecord),
                forms = emptyList(),
            ),
        )

        override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(emptyList())
        override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
            LocalStageResult.NotStaged(LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun submit(operationId: OperationId): LocalOperationResult =
            LocalOperationResult.Unresolved(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun lookup(operationId: OperationId): LocalOperationResult =
            LocalOperationResult.Unresolved(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        override suspend fun purchasingDocumentSources(): LocalPurchasingDocumentSourcesResult =
            LocalPurchasingDocumentSourcesResult.Available(emptyList())

        override suspend fun downloadPurchasingDocument(
            documentId: DomainId,
            files: LocalPurchasingDocumentFiles,
            isCurrent: () -> Boolean,
        ): LocalPurchasingDocumentDownloadResult {
            downloadCalls.incrementAndGet()
            if (!allowMedia || documentId != this@ScopedMediaProductionViewUiTest.documentId) {
                return LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.DENIED)
            }
            if (!isCurrent()) {
                return LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.SESSION_ENDED)
            }
            val chosen = files.chooseDestination("receipt-101.png", PurchasingEvidenceMediaV1.PNG, isCurrent)
            if (chosen !is LocalPurchasingDocumentFileDestinationSelection.Chosen) {
                return LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.UNAVAILABLE)
            }
            val written = chosen.destination.write(payload.copyOf(), isCurrent)
            if (written !is LocalPurchasingDocumentFileIoResult.Succeeded) {
                chosen.destination.abort()
                return LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.UNAVAILABLE)
            }
            val closed = chosen.destination.close()
            if (closed !is LocalPurchasingDocumentFileIoResult.Succeeded) {
                chosen.destination.abort()
                return LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.UNAVAILABLE)
            }
            return LocalPurchasingDocumentDownloadResult.Saved(documentId)
        }
    }

    private inner class ScopedMediaBranchSession(
        override val display: SessionDisplayContext,
        override val workflows: LocalWorkflowGateway,
    ) : BranchUiSession {
        @Volatile private var active = true
        private val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        private val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(DomainId.random(), 1L))
        override val lifecycle: StateFlow<LocalSessionLifecycle> = lifecycleFlow.asStateFlow()
        override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> = attachmentFlow.asStateFlow()
        override fun isCurrent(): Boolean = active && lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
        override suspend fun current(): LocalSessionCheckResult =
            if (isCurrent()) LocalSessionCheckResult.Current(display) else LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED)
        override suspend fun mayRestore(route: AppRoute): Boolean = true
        fun triggerLock() {
            active = false
            lifecycleFlow.value = LocalSessionLifecycle.LOCKED
            attachmentFlow.value = null
        }
        override suspend fun logout(): LocalSessionEndResult {
            triggerLock()
            return LocalSessionEndResult.REVOKED
        }
        override fun close() {
            triggerLock()
        }
    }

    private fun scrollToMatcher(matcher: androidx.compose.ui.test.SemanticsMatcher, label: String) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (System.nanoTime() < deadline) {
            compose.waitForIdle()
            if (compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) {
                runCatching { compose.onAllNodes(matcher).onFirst().performScrollTo() }
                compose.waitForIdle()
                return
            }
            val scrollables = compose.onAllNodes(hasScrollAction())
            val count = scrollables.fetchSemanticsNodes().size
            for (i in 0 until count) {
                runCatching { scrollables[i].performScrollToNode(matcher) }
                compose.waitForIdle()
                if (compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) {
                    runCatching { compose.onAllNodes(matcher).onFirst().performScrollTo() }
                    compose.waitForIdle()
                    return
                }
            }
            Thread.sleep(50)
        }
        error("Timed out waiting for semantics node: $label")
    }

    private fun scrollToText(text: String) = scrollToMatcher(hasText(text, substring = true), "text='$text'")

    private fun openDocumentsSection() {
        scrollToText("Suppliers")
        if (compose.onAllNodesWithText("Original supplier documents").fetchSemanticsNodes().isEmpty()) {
            val invoicesTab = compose.onAllNodes(hasText("Invoices & Docs", substring = true) and hasClickAction())
            if (invoicesTab.fetchSemanticsNodes().isNotEmpty()) {
                invoicesTab.onFirst().performScrollTo().performClick()
                compose.waitForIdle()
            }
            if (compose.onAllNodesWithText("Original supplier documents").fetchSemanticsNodes().isEmpty()) {
                val moreToggle = compose.onAllNodes(hasText("More", substring = true) and hasClickAction())
                if (moreToggle.fetchSemanticsNodes().isNotEmpty()) {
                    moreToggle.onFirst().performScrollTo().performClick()
                    compose.waitForIdle()
                }
            }
        }
        scrollToText("Original supplier documents")
        compose.onNodeWithText("Original supplier documents").performClick()
        compose.waitForIdle()
    }

    private fun clickText(text: String) {
        scrollToText(text)
        val clickable = compose.onAllNodes(hasText(text, substring = true) and hasClickAction())
        if (clickable.fetchSemanticsNodes().isNotEmpty()) {
            clickable.onFirst().performScrollTo().performClick()
        } else {
            compose.onAllNodesWithText(text, substring = true).onFirst().performClick()
        }
        compose.waitForIdle()
    }

    private fun assertTextDisplayed(text: String) {
        scrollToText(text)
        compose.onAllNodesWithText(text, substring = true).onFirst().assertIsDisplayed()
    }

    private fun assertThumbnailDisplayed(description: String) {
        scrollToMatcher(hasContentDescription(description), "contentDescription='$description'")
        compose.onNodeWithContentDescription(description).assertIsDisplayed()
    }

    @Test
    fun desktopAppHostRendersBoundedThumbnailAndEvictsOnLockAndSignOut() {
        val dir = Files.createTempDirectory("pos-199-view-")
        val downloadCalls = AtomicInteger(0)
        val latestSessionA = AtomicReference<ScopedMediaBranchSession?>()
        try {
            val gateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(
                    account: String,
                    secret: CharArray,
                ): SignInResult<BranchUiSession> {
                    secret.fill('\u0000')
                    return when (account) {
                        "emp_a" -> SignInResult.Authenticated(
                            ScopedMediaBranchSession(
                                display = displayFor(actorA, "Emp A"),
                                workflows = ScopedMediaWorkflowGateway(
                                    allowMedia = true,
                                    downloadCalls = downloadCalls,
                                    payload = pngPayload,
                                ),
                            ).also { latestSessionA.set(it) },
                        )
                        "emp_b" -> SignInResult.Authenticated(
                            ScopedMediaBranchSession(
                                display = displayFor(actorB, "Emp B"),
                                workflows = ScopedMediaWorkflowGateway(
                                    allowMedia = false,
                                    downloadCalls = downloadCalls,
                                    payload = pngPayload,
                                ),
                            ),
                        )
                        else -> SignInResult.Rejected(SignInFailure.DENIED)
                    }
                }
            }

            // Default production AppDependencies (NO custom mediaLoader override!) through DesktopAppHost.
            val deps = AppDependencies(
                branchGateway = gateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                routeCheckpointStore = DesktopPrivateRouteCheckpointStore(dir),
            )
            assertIs<PurchasingDocumentScopedMediaLoader>(
                deps.mediaLoader,
                "AppDependencies.mediaLoader must default to concrete production PurchasingDocumentScopedMediaLoader",
            )
            lateinit var createdHost: DesktopAppHost
            SwingUtilities.invokeAndWait { createdHost = DesktopAppHost(deps) }
            host = createdHost
            val runtime = createdHost.runtime
            val expectedThumbDesc = "Scoped session media thumbnail (512x384)"

            compose.setContent { UkkeraApp(runtime) }

            // 1. Authenticate Actor A via production sign-in flow and open Original supplier documents.
            compose.runOnUiThread {
                runtime.openSignIn(company = false, runtime.navigator.token())
                runtime.launchSignIn(signInScope, "emp_a", "synthetic-pass".toCharArray(), runtime.navigator.token())
            }
            compose.waitUntil(5_000) { runtime.presentation.value.display?.actorId == actorA }
            compose.waitForIdle()
            openDocumentsSection()
            clickText("Captured Supplier Receipt #101")

            // 2. Click "Preview captured media": fetches real 640x480 PNG via concrete production loader,
            //    caches it in ScopedSessionMediaCache, and renders the bounded 512x384 thumbnail Image.
            clickText("Preview captured media")
            assertThumbnailDisplayed(expectedThumbDesc)
            assertTextDisplayed("Scoped session media preview")
            assertTextDisplayed("Verified media: image/png · ${com.ukkera.pos.app.ui.formatStorageBytes(pngPayload.size.toLong(), com.ukkera.pos.app.ui.AppLanguage.ENGLISH)}")
            assertTextDisplayed("Fetched from branch and cached for this session; cleared automatically on sign-out or lock.")
            compose.runOnIdle {
                assertEquals(1, downloadCalls.get(), "Initial preview must invoke production gateway download once")
                assertEquals(1, runtime.mediaCache.entryCount, "Preview must populate session-scoped media cache")
                assertEquals(pngPayload.size, runtime.mediaCache.usedBytes)
            }

            // 3. Close preview and reopen: hits ScopedSessionMediaCache without re-fetching and renders thumbnail again.
            clickText("Close media preview")
            compose.onNodeWithContentDescription(expectedThumbDesc).assertDoesNotExist()
            clickText("Preview captured media")
            assertThumbnailDisplayed(expectedThumbDesc)
            assertTextDisplayed("Loaded from session-scoped cache; cleared automatically on sign-out or lock.")
            compose.runOnIdle {
                assertEquals(1, downloadCalls.get(), "Second preview in same session must hit ScopedSessionMediaCache")
            }

            // 4. Lock Actor A's session: thumbnail disappears immediately and session-scoped cache is evicted.
            val firstSession = assertNotNull(latestSessionA.get())
            compose.runOnUiThread { firstSession.triggerLock() }
            compose.waitUntil(5_000) { runtime.mediaCache.entryCount == 0 && runtime.mediaCache.usedBytes == 0 }
            compose.waitForIdle()
            compose.onNodeWithContentDescription(expectedThumbDesc).assertDoesNotExist()
            compose.onNodeWithText("Scoped session media preview").assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(runtime.mediaCache.wipedBytesTotal >= pngPayload.size, "Lock must wipe evicted media buffers")
                assertNull(runtime.peekScopedMedia(purchasingDocumentMediaKey(documentId)))
            }

            // 5. Re-authenticate Actor A, display thumbnail again, then explicitly sign out: thumbnail & cache clear.
            compose.runOnUiThread {
                runtime.openSignIn(company = false, runtime.navigator.token())
                runtime.launchSignIn(signInScope, "emp_a", "synthetic-pass".toCharArray(), runtime.navigator.token())
            }
            compose.waitUntil(5_000) { runtime.presentation.value.display?.actorId == actorA }
            compose.waitForIdle()
            openDocumentsSection()
            clickText("Captured Supplier Receipt #101")
            clickText("Preview captured media")
            assertThumbnailDisplayed(expectedThumbDesc)
            compose.runOnIdle {
                assertEquals(2, downloadCalls.get(), "Fresh session after lock must re-fetch from branch")
                assertEquals(1, runtime.mediaCache.entryCount)
            }

            compose.runOnUiThread { runtime.signOut() }
            compose.waitUntil(5_000) { runtime.presentation.value.display == null }
            compose.waitForIdle()
            compose.onNodeWithContentDescription(expectedThumbDesc).assertDoesNotExist()
            compose.onNodeWithText("Scoped session media preview").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(0, runtime.mediaCache.entryCount, "Sign-out must evict cached media entries")
                assertEquals(0, runtime.mediaCache.usedBytes, "Sign-out must zero used media bytes")
                assertTrue(runtime.mediaCache.wipedBytesTotal >= pngPayload.size * 2, "Sign-out must wipe evicted buffers")
                assertNull(runtime.peekScopedMedia(purchasingDocumentMediaKey(documentId)))
            }

            // 6. Authenticate unauthorized Actor B: cannot peek Actor A's media, preview fails closed, no thumbnail shown.
            compose.runOnUiThread {
                runtime.openSignIn(company = false, runtime.navigator.token())
                runtime.launchSignIn(signInScope, "emp_b", "synthetic-pass".toCharArray(), runtime.navigator.token())
            }
            compose.waitUntil(5_000) { runtime.presentation.value.display?.actorId == actorB }
            compose.waitForIdle()
            compose.runOnIdle {
                assertNull(
                    runtime.peekScopedMedia(purchasingDocumentMediaKey(documentId)),
                    "Actor B must never observe Actor A's cached media",
                )
            }
            openDocumentsSection()
            clickText("Captured Supplier Receipt #101")
            clickText("Preview captured media")
            assertTextDisplayed("Scoped media preview is unavailable under current session access.")
            compose.onNodeWithContentDescription(expectedThumbDesc).assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(3, downloadCalls.get(), "Unauthorized Actor B must hit gateway denial, never Actor A cache")
                assertEquals(0, runtime.mediaCache.entryCount, "Denied preview must never populate cache")
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun truncatedPngPrefixFailsClosedWithoutRenderingThumbnailOrCaching() {
        val dir = Files.createTempDirectory("pos-199-truncated-")
        val downloadCalls = AtomicInteger(0)
        try {
            val gateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(
                    account: String,
                    secret: CharArray,
                ): SignInResult<BranchUiSession> {
                    secret.fill('\u0000')
                    return if (account == "emp_a") {
                        SignInResult.Authenticated(
                            ScopedMediaBranchSession(
                                display = displayFor(actorA, "Emp A"),
                                workflows = ScopedMediaWorkflowGateway(
                                    allowMedia = true,
                                    downloadCalls = downloadCalls,
                                    payload = truncatedPngPrefix,
                                ),
                            ),
                        )
                    } else {
                        SignInResult.Rejected(SignInFailure.DENIED)
                    }
                }
            }
            val deps = AppDependencies(
                branchGateway = gateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                routeCheckpointStore = DesktopPrivateRouteCheckpointStore(dir),
            )
            lateinit var createdHost: DesktopAppHost
            SwingUtilities.invokeAndWait { createdHost = DesktopAppHost(deps) }
            host = createdHost
            val runtime = createdHost.runtime
            compose.setContent { UkkeraApp(runtime) }

            compose.runOnUiThread {
                runtime.openSignIn(company = false, runtime.navigator.token())
                runtime.launchSignIn(signInScope, "emp_a", "synthetic-pass".toCharArray(), runtime.navigator.token())
            }
            compose.waitUntil(5_000) { runtime.presentation.value.display?.actorId == actorA }
            compose.waitForIdle()
            openDocumentsSection()
            clickText("Captured Supplier Receipt #101")
            clickText("Preview captured media")

            assertTextDisplayed("Scoped media preview is unavailable under current session access.")
            compose.onNodeWithText("Scoped session media preview").assertDoesNotExist()
            compose.onAllNodes(hasContentDescription("Scoped session media thumbnail", substring = true))
                .fetchSemanticsNodes()
                .let { nodes -> assertEquals(0, nodes.size, "Truncated PNG prefix must never render a thumbnail") }
            compose.runOnIdle {
                assertEquals(1, downloadCalls.get())
                assertEquals(0, runtime.mediaCache.entryCount, "Non-decodable image bytes must never populate media cache")
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
