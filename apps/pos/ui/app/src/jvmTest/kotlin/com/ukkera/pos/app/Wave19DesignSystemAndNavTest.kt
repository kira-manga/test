package com.ukkera.pos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.HumanizedStatus
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalTopBarOverrideRegistry
import com.ukkera.pos.app.ui.PosChip
import com.ukkera.pos.app.ui.PosChipGroup
import com.ukkera.pos.app.ui.PosListCard
import com.ukkera.pos.app.ui.PosMasterDetailLayout
import com.ukkera.pos.app.ui.PosProblemRegistry
import com.ukkera.pos.app.ui.PosResponsiveGrid
import com.ukkera.pos.app.ui.PosTechnicalDetailEntry
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosTopBarOverrideRegistry
import com.ukkera.pos.app.ui.PosUiNoticeCodes
import com.ukkera.pos.app.ui.foodChannelText
import com.ukkera.pos.app.ui.foodCollectionStatusText
import com.ukkera.pos.app.ui.foodMoney
import com.ukkera.pos.app.ui.formatStoreDate
import com.ukkera.pos.app.ui.formatStoreDateTime
import com.ukkera.pos.app.ui.formatStoreInclusiveDateRange
import com.ukkera.pos.app.ui.formatStoreTime
import com.ukkera.pos.app.ui.localizedBusinessActivityLabel
import com.ukkera.pos.app.ui.localizedRecoveryStatusLabel
import com.ukkera.pos.app.ui.localizedTenderLabel
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Wave19DesignSystemAndNavTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun allPosUiNoticeCodesPassPosProblemRegistryWithoutCrashing() {
        val constants = PosUiNoticeCodes::class.java.declaredFields
            .filter { it.type == String::class.java && java.lang.reflect.Modifier.isPublic(it.modifiers) && java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .mapNotNull { it.get(null) as? String }
        assertTrue(constants.size >= 40, "Expected >= 40 notice codes in PosUiNoticeCodes, found ${constants.size}")
        for (code in constants) {
            assertTrue(
                PosProblemRegistry.valid(code, "wave19.test"),
                "PosProblemRegistry rejected PosUiNoticeCodes constant '$code' (would crash Notice composition!)",
            )
        }
    }

    @Test
    fun posListCardSanitizesTitleIsolatesInfoTapAndUsesArabicDefaults() {
        val language = mutableStateOf(AppLanguage.ARABIC)
        var cardClicks = 0
        val uuid = "550e8400-e29b-41d4-a716-446655440000"

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides language.value,
                LocalLayoutDirection provides language.value.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(480.dp, 400.dp)) {
                        PosListCard(
                            title = "طلب #1042 ($uuid)",
                            subtitle = "كاشير المساء",
                            leadingGlyph = Glyph.ORDER,
                            metadataChips = listOf("نقدًا", "مكتمل"),
                            trailingMetric = "\u2066١٥٠٫٠٠\u2069\u00A0ج.م",
                            status = HumanizedStatus(label = "مكتمل"),
                            infoDetailsEntries = listOf(
                                PosTechnicalDetailEntry(label = "معرف الطلب", value = uuid),
                            ),
                            infoDetailsTestTag = "card-info-btn",
                            testTag = "sample-list-card",
                            onClick = { cardClicks += 1 },
                        )
                    }
                }
            }
        }

        // UUID must be stripped from visible title, while #1042 is preserved with RTL isolation
        compose.onNode(hasText("طلب \u2066#1042\u2069")).assertIsDisplayed()
        compose.onNode(hasText(uuid, substring = true)).assertDoesNotExist()

        // Tapping the isolated info button opens technical details with Arabic default Close/Copy WITHOUT clicking the card
        compose.onNodeWithTag("card-info-btn").performClick()
        compose.onNodeWithText("إغلاق").assertIsDisplayed()
        compose.onNodeWithText("نسخ").assertIsDisplayed()
        assertEquals(0, cardClicks)

        // Close dialog, then tap the card body
        compose.onNodeWithText("إغلاق").performClick()
        compose.onNodeWithTag("sample-list-card").performClick()
        assertEquals(1, cardClicks)
    }

    @Test
    fun masterDetailLayoutRegistersCompactTopBarOverrideAndHidesInlineBackBar() {
        val registry = PosTopBarOverrideRegistry()
        var hasDetail by mutableStateOf(true)
        var backCalls = 0

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalTopBarOverrideRegistry provides registry,
            ) {
                PosTheme {
                    Box(Modifier.size(420.dp, 640.dp)) {
                        PosMasterDetailLayout(
                            hasDetail = hasDetail,
                            listPane = { Text("LIST_PANE") },
                            detailPane = { Text("DETAIL_PANE") },
                            detailTitle = "Order #1042",
                            parentTitle = "Orders",
                            backLabel = "Inline Back Fallback",
                            onBack = {
                                backCalls += 1
                                hasDetail = false
                            },
                        )
                    }
                }
            }
        }

        compose.onNodeWithText("DETAIL_PANE").assertIsDisplayed()
        // Inline fallback back button must NOT render when LocalTopBarOverrideRegistry is present
        compose.onNodeWithText("Inline Back Fallback").assertDoesNotExist()

        val active = registry.activeOverride
        assertNotNull(active, "Expected PosMasterDetailLayout to register PosTopBarOverride on compact viewport")
        assertEquals("Order #1042", active.title)
        assertEquals("Orders", active.parentTitle)

        compose.runOnIdle { active.onNavigateUp() }
        compose.waitForIdle()

        assertEquals(1, backCalls)
        assertFalse(hasDetail)
        assertNull(registry.activeOverride, "Expected override to unregister after returning to list")
        compose.onNodeWithText("LIST_PANE").assertIsDisplayed()
    }

    @Test
    fun responsiveGridAndChipGroupRenderCleanly() {
        compose.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                PosTheme {
                    Column(Modifier.size(640.dp, 400.dp)) {
                        PosChipGroup(title = "Filters") {
                            PosChip(selected = true, onClick = {}, label = "All")
                            PosChip(selected = false, onClick = {}, label = "Low stock")
                        }
                        PosResponsiveGrid(
                            items = listOf("Alpha", "Beta", "Gamma"),
                            minItemWidth = 260.dp,
                        ) { label ->
                            Text(label)
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("Filters").assertIsDisplayed()
        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Beta").assertIsDisplayed()
        compose.onNodeWithText("Gamma").assertIsDisplayed()
    }

    @Test
    fun localeFormattingFoodCopyAndDesktopCheckpointAsyncWriteWork() {
        val instant = UtcInstant.parseCanonical("2026-04-15T12:30:00Z")
        assertEquals("15 Apr 2026, 02:30 PM", formatStoreDateTime(instant, AppLanguage.ENGLISH, utcOffsetMinutes = 120))
        assertEquals("١٥ أبريل ٢٠٢٦", formatStoreDate(instant, AppLanguage.ARABIC, utcOffsetMinutes = 120))
        assertEquals("02:30 PM", formatStoreTime(instant, AppLanguage.ENGLISH, utcOffsetMinutes = 120))
        assertEquals(
            "١٥ أبريل ٢٠٢٦",
            formatStoreInclusiveDateRange(
                UtcInstant.parseCanonical("2026-04-15T00:00:00Z"),
                UtcInstant.parseCanonical("2026-04-16T00:00:00Z"),
                AppLanguage.ARABIC,
            ),
        )

        // Unknown labels never leak raw English/snake_case in Arabic
        val unknownTenderAr = localizedTenderLabel("CUSTOM_TENDER_X", AppLanguage.ARABIC)
        val unknownStatusAr = localizedRecoveryStatusLabel("MYSTERY_STATE_9", AppLanguage.ARABIC)
        val unknownActivityAr = localizedBusinessActivityLabel("UNKNOWN_VERTICAL", AppLanguage.ARABIC)
        assertFalse(unknownTenderAr.contains("CUSTOM"), "Unexpected raw English fallback: $unknownTenderAr")
        assertFalse(unknownStatusAr.contains("MYSTERY"), "Unexpected raw English fallback: $unknownStatusAr")
        assertFalse(unknownActivityAr.contains("UNKNOWN"), "Unexpected raw English fallback: $unknownActivityAr")

        // Food copy money & fallbacks localize cleanly (with grouped Arabic digits + balanced isolates)
        val moneyArEgp = AppLanguage.ARABIC.foodMoney(Money(Currency.EGP, 125_050L))
        assertTrue(moneyArEgp.contains("١٬٢٥٠٫٥٠"), "Expected grouped Arabic digits in foodMoney: $moneyArEgp")
        assertTrue(BilingualRtlFormatting.hasBalancedIsolates(moneyArEgp))
        val moneyArUsd = AppLanguage.ARABIC.foodMoney(Money(Currency.USD, 125_050L))
        assertTrue(moneyArUsd.contains("دولار"), "Expected localized Arabic currency label in foodMoney: $moneyArUsd")
        assertTrue(BilingualRtlFormatting.hasBalancedIsolates(moneyArUsd))
        val unknownChannelAr = foodChannelText("UNKNOWN_CHANNEL").arabic
        assertFalse(unknownChannelAr.contains("UNKNOWN"), "Unexpected raw channel fallback: $unknownChannelAr")
        val unknownCollectionAr = foodCollectionStatusText("UNEXPECTED_COLL").arabic
        assertFalse(unknownCollectionAr.contains("UNEXPECTED"), "Unexpected raw collection status fallback: $unknownCollectionAr")

        // Desktop route checkpoint store prefers async writes so navigation never blocks UI thread
        assertTrue(DesktopPrivateRouteCheckpointStore().preferAsyncWrite)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun activeWorkflowRefreshesImmediatelyWhenBranchDataVersionBumps() = runTest {
        var readCalls = 0
        val skuId = DomainId("76000000-0000-4000-8000-000000000099")
        val gateway = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                readCalls += 1
                val label = "Version $readCalls"
                return LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = query.workflow,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(readCalls.toLong())),
                                title = LocalText(label, "إصدار $readCalls"),
                                status = LocalText("IN_STOCK", "متوفر"),
                            ),
                        ),
                        forms = emptyList(),
                    ),
                )
            }

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                LocalStageResult.NotStaged(LocalServiceProblem.NOT_IMPLEMENTED)

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.NOT_IMPLEMENTED)

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(emptyList())

            override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult {
                throw IllegalStateException("Simulated transient gateway error")
            }
        }
        val actorId = DomainId("76000000-0000-4000-8000-000000000010")
        val companyId = DomainId("76000000-0000-4000-8000-000000000002")
        val branchId = DomainId("76000000-0000-4000-8000-000000000003")
        val session = object : BranchUiSession {
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val display = SessionDisplayContext(
                actorId, companyId, branchId, "Owner", "Test Co", "Main Branch",
                setOf(AppArea.CATALOG, AppArea.STOCK),
            )
            override val workflows: LocalWorkflowGateway = gateway
            override fun isCurrent(): Boolean = true
            override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() {}
        }
        val branchGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                SignInResult.Authenticated(session)
        }
        val runtime = UkkeraRuntime(
            AppDependencies(
                branchGateway = branchGateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        )
        try {
            runtime.attachHost()
            runtime.openSignIn(company = false, runtime.navigator.token())
            runtime.signIn("owner", "Ukkera#2026".toCharArray(), runtime.navigator.token())
            runCurrent()

            runtime.selectPrimaryArea(AppArea.STOCK, runtime.navigator.token())
            runCurrent()
            val stockToken = runtime.navigator.token()
            val controller = LocalWorkflowController(runtime, session, stockToken, backgroundScope)
            controller.activate(LocalWorkflow.INVENTORY, destination = AppRoute.Stock)
            runCurrent()

            assertEquals(1, readCalls, "Expected initial active-screen read")
            assertEquals("Version 1", controller.state.value.page?.records?.singleOrNull()?.title?.english)

            // Active visible tab must immediately refresh in-place when branchDataVersion bumps
            runtime.notifyBranchDataMutated()
            runCurrent()

            assertEquals(2, readCalls, "Active visible workflow must refresh immediately on branchDataVersion bump")
            assertEquals("Version 2", controller.state.value.page?.records?.singleOrNull()?.title?.english)

            // receivingChoices catches transient exceptions safely
            controller.deactivate()
            controller.activate(LocalWorkflow.RECEIVING)
            runCurrent()
            val choices = controller.receivingChoices(LocalRecordKind.SUPPLIER, null, null, runtime.navigator.token())
            assertEquals(LocalServiceProblem.UNAVAILABLE, choices.problem)

            controller.close()
        } finally {
            runtime.close()
        }
    }
}
