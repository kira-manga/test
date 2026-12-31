@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.ukkera.pos.app

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.setup.parseMajorAmountToMinor
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosDateRangePreset
import com.ukkera.pos.app.ui.PosMultiSearchablePickerField
import com.ukkera.pos.app.ui.PosPickerOption
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PricePolicyEditor
import com.ukkera.pos.app.ui.ReturnRightsEditor
import com.ukkera.pos.app.ui.ReturnRightsRuleEditor
import com.ukkera.pos.app.ui.computeQuickStockTotalValue
import com.ukkera.pos.app.ui.extractRegisterCategories
import com.ukkera.pos.app.ui.normalizeAsciiDigits
import com.ukkera.pos.app.ui.normalizeQuickStockUnitCost
import com.ukkera.pos.app.ui.utcBoundsToPosDateRange
import com.ukkera.pos.app.ui.visibleReportSectionsForGroup
import com.ukkera.pos.security.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalCoroutinesApi::class)
class Wave13UiFixesAndRegressionTest {

    @Test
    fun parseRetailMoneySupportsTwoAndThreeDecimalCurrenciesAndArabicDigits() {
        // 3-decimal Gulf/Levant currencies (KWD, BHD, OMR, JOD)
        for (currency in listOf(Currency.KWD, Currency.BHD, Currency.OMR, Currency.JOD)) {
            assertEquals(Money(currency, 12_345L), parseRetailMoney("12.345", currency))
            assertEquals(Money(currency, 12_500L), parseRetailMoney("12.5", currency))
            assertEquals(Money(currency, 5_000L), parseRetailMoney("5", currency))
            assertEquals(Money(currency, 12_345L), parseRetailMoney("١٢٫٣٤٥", currency))
            assertNull(parseRetailMoney("12.3456", currency))
            assertEquals("12.345", retailAmount(Money(currency, 12_345L)))
        }

        // 2-decimal currencies (EGP, USD, SAR, AED)
        for (currency in listOf(Currency.EGP, Currency.USD, Currency.SAR, Currency.AED)) {
            assertEquals(Money(currency, 1_250L), parseRetailMoney("12.50", currency))
            assertEquals(Money(currency, 1_250L), parseRetailMoney("١٢٫٥", currency))
            assertNull(parseRetailMoney("12.345", currency))
            assertEquals("12.50", retailAmount(Money(currency, 1_250L)))
        }
    }

    @Test
    fun executeDirectAdminActionHandlesNotPreparedWithoutThrowing() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val orgId = DomainId("86000000-0000-4000-8000-000000000001")
        val companyId = DomainId("86000000-0000-4000-8000-000000000002")
        val branchId = DomainId("86000000-0000-4000-8000-000000000003")
        val scope = BranchScope(orgId, companyId, branchId)
        val operatorId = DomainId("86000000-0000-4000-8000-000000000010")
        val targetId = DomainId("86000000-0000-4000-8000-000000000020")
        val digest = PayloadDigest("3".repeat(64))

        val adminGateway = object : LocalAdministrationUiGateway {
            override val configured: Boolean = true
            private val targetPolicy = ActivatedLocalPolicy(
                scope = scope,
                actorId = targetId,
                revision = Revision(1),
                grants = emptyList(),
                sessionPolicy = LocalSessionPolicy(1),
                throttlePolicy = ThrottlePolicy(),
                approvalPolicy = null,
            )

            override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult {
                val summary = LocalAccountSummary(
                    actorId = targetId,
                    login = LocalLoginIdentifier("cashier.one"),
                    enabled = true,
                    credentialPresent = true,
                    accountRevision = Revision(2),
                    credentialRevision = Revision(1),
                    policyRevision = targetPolicy.revision,
                    configurationRevision = Revision(1),
                    activeSessionCount = 0,
                )
                val detail = if (query.targetId == targetId) {
                    LocalAccountAdministrationDetail(
                        account = summary,
                        policy = targetPolicy,
                        tokenPolicy = LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                        sessions = emptyList(),
                    )
                } else null
                return LocalAdministrationReadResult.Available(
                    LocalAdministrationView(
                        scope = scope,
                        directory = query.directory,
                        snapshot = digest,
                        accounts = listOf(summary),
                        devices = emptyList(),
                        accountDetail = detail,
                        next = null,
                    ),
                )
            }

            override suspend fun pending(): LocalAdministrationPendingResult =
                LocalAdministrationPendingResult.Available(null)

            override suspend fun prepare(command: LocalAdministrationCommand): LocalAdministrationResult =
                LocalAdministrationResult.NotPrepared(LocalServiceProblem.INVALID_INPUT)

            override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult {
                newPassword?.fill('\u0000')
                error("submit must not be called after NotPrepared")
            }

            override suspend fun lookup(requestId: DomainId): LocalAdministrationResult =
                LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)

            override suspend fun cancel(requestId: DomainId): LocalAdministrationResult =
                LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE)

            override suspend fun acknowledge(requestId: DomainId): Boolean = true
        }

        val display = SessionDisplayContext(
            actorId = operatorId,
            companyId = companyId,
            branchId = branchId,
            actorName = "Manager",
            companyName = "Branch Co",
            branchName = "Main",
            allowedAreas = setOf(AppArea.PEOPLE, AppArea.DEVICES),
            branchCurrency = Currency.KWD,
        )
        val session = object : BranchUiSession {
            private var active = true
            override val display: SessionDisplayContext = display
            override val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            override val administration: LocalAdministrationUiGateway = adminGateway
            override fun isCurrent(): Boolean = active
            override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = false
            override fun close() { active = false }
        }
        val runtime = UkkeraRuntime(
            AppDependencies(
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                        SignInResult.Authenticated(session)
                },
            ),
        )
        try {
            runtime.openSignIn(false, runtime.navigator.token())
            runtime.signIn("manager", "synthetic".toCharArray(), runtime.navigator.token())
            runCurrent()
            val token = runtime.navigator.token()
            val root = runtime.rootScope
            val entryId = runtime.navigator.state.value.activeEntry.id
            val provider = ViewModelProvider.create(
                root.viewModelStore,
                factory = viewModelFactory { initializer { root.koinScope.get<EntryViewModel> { parametersOf(entryId) } } },
            )
            val entry = provider["entry-$entryId", EntryViewModel::class]
            val controller = assertNotNull(entry.localAdministration(runtime, token))
            controller.activate(LocalAdministrationDirectory.ACCOUNTS)
            runCurrent()

            controller.changeTarget(targetId.value, runtime.navigator.token())
            controller.selectExactTarget(runtime.navigator.token())
            runCurrent()
            val displayed = assertNotNull(controller.state.value.view)
            assertNotNull(displayed.accountDetail)

            controller.executeDirectAdminAction(
                action = LocalAdministrationAction.DISABLE_ACCOUNT,
                displayed = displayed,
                token = runtime.navigator.token(),
            )
            runCurrent()

            val after = controller.state.value
            assertNull(after.original, "NotPrepared must clear original command instead of stranding it")
            assertFalse(after.preparationUncertain, "NotPrepared must clear preparationUncertain")
            assertEquals(LocalServiceProblem.INVALID_INPUT, after.operationProblem)
        } finally {
            runtime.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun multiSearchablePickerRevertsDraftOnCancelAndPreservesSummaryAcrossFilterChanges() = runDesktopComposeUiTest {
        val allOptions = listOf(
            PosPickerOption(id = "a", value = "a", title = "Espresso"),
            PosPickerOption(id = "b", value = "b", title = "Croissant"),
            PosPickerOption(id = "c", value = "c", title = "Orange Juice"),
        )
        var committed by mutableStateOf(setOf("a"))
        var searchQuery by mutableStateOf("")

        setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    val filtered = remember(searchQuery) {
                        if (searchQuery.isBlank()) allOptions
                        else allOptions.filter { it.title.contains(searchQuery, ignoreCase = true) }
                    }
                    Column {
                        PosMultiSearchablePickerField(
                            selectedIds = committed,
                            options = filtered,
                            onSelectionChange = { committed = it },
                            label = "Items",
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            testTag = "multi-picker",
                        )
                    }
                }
            }
        }

        // Initial summary shows Espresso
        onNodeWithText("Espresso").assertIsDisplayed()

        // Filter out Espresso remotely — summary must NOT blank out because label was cached
        runOnIdle { searchQuery = "Croissant" }
        waitForIdle()
        onNodeWithText("Espresso").assertIsDisplayed()

        // Open sheet, toggle Croissant, then tap Cancel -> parent committed set MUST stay {"a"}
        runOnIdle { searchQuery = "" }
        waitForIdle()
        onNodeWithTag("multi-picker").performClick()
        waitForIdle()
        onNodeWithText("Croissant").performClick()
        waitForIdle()
        onNodeWithText("Cancel").performClick()
        waitForIdle()
        assertEquals(setOf("a"), committed)

        // Re-open sheet, toggle Croissant, tap Done -> parent committed set updates to {"a", "b"}
        onNodeWithTag("multi-picker").performClick()
        waitForIdle()
        onNodeWithText("Croissant").performClick()
        waitForIdle()
        onNodeWithText("Done (2)").performClick()
        waitForIdle()
        assertEquals(setOf("a", "b"), committed)
    }

    @Test
    fun arabicIndicDigitsAcceptedAcrossFormsAndMultiCurrencyStockIn() {
        assertEquals("9100", normalizeAsciiDigits("٩١٠٠"))
        assertEquals(12_345L, parseMajorAmountToMinor("١٢٫٣٤٥", Currency.KWD))
        assertEquals(25_000L, parseMajorAmountToMinor("٢٥٠", Currency.EGP))

        // ReturnRightsEditor accepts Arabic-Indic revision & day windows
        val rrDraft = ReturnRightsEditor(
            policy = DomainId.random().value,
            revision = "٢",
            source = "https://example.com/returns",
            accessDate = "2026-04-01",
            english = "Rights notice",
            arabic = "إشعار الحقوق",
            rules = listOf(ReturnRightsRuleEditor(category = "APPAREL", window = "١٤", resolution = "٧")),
        ).toDraft()
        assertEquals(Revision(2), rrDraft.companyRevision)
        assertEquals(14, rrDraft.rules.single().receiptWindowDays)
        assertEquals(7, rrDraft.rules.single().coveredResolutionDays)

        // PricePolicyEditor accepts Arabic-Indic revision, scale, and quantity
        val ppDraft = PricePolicyEditor(
            entryId = DomainId.random().value,
            revision = "٣",
            skuId = DomainId.random().value,
            ruleId = DomainId.random().value,
            referenceUnitId = DomainId.random().value,
            referenceScale = "٢",
            referenceQuantity = "١٠٫٥٠",
            effectiveFrom = "2026-04-01T00:00:00Z",
        ).toDraft()
        assertEquals(Revision(3), ppDraft.revision)
        assertEquals(2, ppDraft.authorizationReferenceQuantity.scale)

        // QuickStockIn supports 3-decimal currencies (KWD) and Arabic-Indic unit costs
        assertEquals("1.250", normalizeQuickStockUnitCost("١٫٢٥", fractionDigits = 3))
        assertEquals("12.500", computeQuickStockTotalValue("10", "1.250", fractionDigits = 3))
        assertEquals("100", normalizeQuickStockUnitCost("١٠٠", fractionDigits = 0))
    }

    @Test
    fun nonFoodBusinessTypeHidesFoodReportSectionsAndPreventsMintTShirtCoffeeMisclassification() {
        // Non-food store hides Food/Kitchen report sections
        val salesSections = listOf(
            LocalBranchReportSection.PAID_SALES,
            LocalBranchReportSection.COLLECTIONS,
            LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS,
            LocalBranchReportSection.FOOD_PAID_SALES,
            LocalBranchReportSection.FOOD_COLLECTIONS,
        )
        val filteredSales = visibleReportSectionsForGroup(salesSections, showFoodSections = false)
        assertFalse(LocalBranchReportSection.FOOD_PAID_SALES in filteredSales)
        assertFalse(LocalBranchReportSection.FOOD_COLLECTIONS in filteredSales)
        assertTrue(LocalBranchReportSection.PAID_SALES in filteredSales)

        val returnsSections = listOf(
            LocalBranchReportSection.ACCEPTED_RETURNS,
            LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS,
            LocalBranchReportSection.PAYMENT_CORRECTIONS,
            LocalBranchReportSection.CONTAINER_DEPOSITS,
        )
        val filteredReturns = visibleReportSectionsForGroup(returnsSections, showFoodSections = false)
        assertFalse(LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS in filteredReturns)
        assertFalse(LocalBranchReportSection.CONTAINER_DEPOSITS in filteredReturns)
        assertTrue(LocalBranchReportSection.ACCEPTED_RETURNS in filteredReturns)

        // Mint T-Shirt and Orange Hoodie must NEVER classify as Coffee or Drinks
        val mintShirt = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.SKU, DomainId.random()),
            title = LocalText("Mint T-Shirt", "تي شيرت نعناعي"),
        )
        val orangeHoodie = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.SKU, DomainId.random()),
            title = LocalText("Orange Hoodie", "هودي برتقالي"),
        )
        val blackJeans = LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.SKU, DomainId.random()),
            title = LocalText("Black Jeans", "جينز أسود"),
        )
        val clothingOnNonFood = extractRegisterCategories(
            listOf(mintShirt, orangeHoodie, blackJeans),
            AppLanguage.ENGLISH,
            foodEnabled = false,
        )
        assertTrue(clothingOnNonFood.categories.isEmpty(), "Non-food store must not synthesize Café categories")

        val clothingOnFoodStore = extractRegisterCategories(
            listOf(mintShirt, orangeHoodie, blackJeans),
            AppLanguage.ENGLISH,
            foodEnabled = true,
        )
        assertTrue(
            clothingOnFoodStore.categories.isEmpty(),
            "Mint T-Shirt and Orange Hoodie must not match Coffee/Drinks heuristics, got: ${clothingOnFoodStore.categories}",
        )

        // Report date preset matching preserves TODAY / LAST_7_DAYS / LAST_30_DAYS chip highlight
        val nowMillis = 1_784_126_100_000L // 2026-07-15T14:35:00Z
        val todayRange = utcBoundsToPosDateRange(
            from = UtcInstant.parseCanonical("2026-07-15T00:00:00Z"),
            through = UtcInstant.parseCanonical("2026-07-16T00:00:00Z"),
            nowEpochMillis = nowMillis,
        )
        assertEquals(PosDateRangePreset.TODAY, todayRange.preset)

        val last7Range = utcBoundsToPosDateRange(
            from = UtcInstant.parseCanonical("2026-07-09T00:00:00Z"),
            through = UtcInstant.parseCanonical("2026-07-16T00:00:00Z"),
            nowEpochMillis = nowMillis,
        )
        assertEquals(PosDateRangePreset.LAST_7_DAYS, last7Range.preset)
    }
}
