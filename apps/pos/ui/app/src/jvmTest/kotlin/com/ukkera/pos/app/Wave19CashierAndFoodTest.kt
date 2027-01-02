package com.ukkera.pos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.ui.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave19CashierAndFoodTest {
    @get:Rule val compose = createComposeRule()
    private var runtime: UkkeraRuntime? = null

    @After
    fun tearDown() {
        PosNoticeTelemetry.onNoticeDisplayed = null
        runtime?.let { app ->
            try {
                compose.runOnUiThread { app.close() }
            } catch (_: Exception) {
                app.close()
            }
        }
        runtime = null
    }

    private fun testDisplay(
        companyId: DomainId = DomainId("00000000-0000-4000-8000-000000009001"),
        branchId: DomainId = DomainId("00000000-0000-4000-8000-000000009002"),
        actorId: DomainId = DomainId("00000000-0000-4000-8000-000000009003"),
    ) = SessionDisplayContext(
        actorId = actorId,
        companyId = companyId,
        branchId = branchId,
        actorName = "Mona",
        companyName = "Ukkera Store",
        branchName = "Maadi Branch",
        allowedAreas = setOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK),
    )

    private fun testSession(
        workflows: LocalWorkflowGateway,
        display: SessionDisplayContext = testDisplay(),
    ): BranchUiSession = object : BranchUiSession {
        override val display = display
        override val workflows: LocalWorkflowGateway = workflows
        override fun isCurrent(): Boolean = true
        override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
        override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
        override suspend fun mayRestore(route: AppRoute): Boolean = true
        override fun close() {}
    }

    private fun testOrderCreateForm(): LocalActionForm = LocalActionForm(
        action = LocalAction.ORDER_CREATE,
        version = 2,
        title = LocalText("Create order", "إنشاء طلب"),
        fields = listOf(
            LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random())),
            LocalFormField.Scalar(LocalField.EXPECTED_CATALOG_REVISION, LocalText("Rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
            LocalFormField.Scalar(LocalField.ACTIVITY, LocalText("Activity", "النشاط"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبر ماركت"))), initialValue = LocalScalarValue.Choice("SUPERMARKET")),
            LocalFormField.Scalar(LocalField.CHANNEL, LocalText("Channel", "القناة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر"))), initialValue = LocalScalarValue.Choice("COUNTER")),
            LocalFormField.Lines(
                LocalField.LINES,
                LocalText("Lines", "الأسطر"),
                listOf(
                    LocalFormField.Scalar(LocalField.SKU_ID, LocalText("SKU", "الصنف"), LocalInputKind.REFERENCE),
                    LocalFormField.Scalar(LocalField.QUANTITY, LocalText("Qty", "الكمية"), LocalInputKind.DECIMAL),
                ),
            ),
        ),
    )

    private fun testSkuRecord(
        id: DomainId = DomainId.random(),
        titleEn: String = "Turkish Coffee",
        titleAr: String = "قهوة تركي",
        code: String = "COF-001",
        stockQty: String? = null,
    ): LocalRecord = LocalRecord(
        reference = LocalRecordReference(LocalRecordKind.SKU, id, Revision(1)),
        title = LocalText(titleEn, titleAr),
        status = LocalText(code, code),
        values = buildList {
            add(LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("45.00 EGP", "45.00 ج.م")))
            add(LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText("0", "0")))
            if (stockQty != null) {
                add(LocalRecordValue(LocalText("On hand", "الموجود فعليًا"), LocalText(stockQty, stockQty)))
            }
        },
    )

    @Test
    fun preStageOperationIdSurvivesMidFlightRetirementAndStageExceptionAndGuardsReturnToBuilding() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val stageStarted = CompletableDeferred<OperationId>()
            val stageGate = CompletableDeferred<Unit>()
            var throwOnStage = false
            val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
                override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                    if (throwOnStage) throw RuntimeException("Simulated partial write failure during stage")
                    stageStarted.complete(intent.operationId)
                    stageGate.await()
                    return LocalStageResult.Staged(
                        LocalPendingOperation(intent.operationId, intent.action, LocalText("Staged", "محفوظ"), submitAllowed = true),
                    )
                }
            }
            val session = testSession(workflows)
            val app = UkkeraRuntime(
                AppDependencies(
                    branchGateway = object : BranchUiGateway {
                        override val configured = true
                        override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                    },
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                ),
            ).also { runtime = it }
            app.openSignIn(false, app.navigator.token())
            app.signIn("mona", "pass1234".toCharArray(), app.navigator.token())
            advanceUntilIdle()

            val token = app.navigator.token()
            val wfController = LocalWorkflowController(app, session, token, this)
            val regController = LocalCashierRegisterController(app, wfController, this)
            val sku = testSkuRecord()
            regController.addSkuToCart(sku)
            val cartBefore = regController.state.value.cart
            assertEquals(1, cartBefore.size)

            // 1. Launch ORDER_CREATE and pause mid-stage(); verify guards block returnToBuilding / cart mutations.
            regController.startQuoteAndPay(
                token = token,
                orderCreateForm = testOrderCreateForm(),
                activityChoices = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبر ماركت"))),
                channelChoices = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر"))),
                workflowRecoveryRequired = false,
                workflowWorking = false,
                initialMethod = "CASH",
            )
            testScheduler.runCurrent()
            val inFlightOpId = stageStarted.await()
            assertTrue(regController.state.value.mutationInFlight)
            assertIs<RegisterPhase.Quoting>(regController.state.value.phase)

            // Attempt returnToBuilding, clearCart, addSkuToCart, removeItem while mutationInFlight: ALL must be ignored!
            regController.returnToBuilding()
            regController.clearCart()
            regController.addSkuToCart(testSkuRecord(titleEn = "Tea", titleAr = "شاي"))
            regController.removeItem(cartBefore.first().lineKey)
            assertIs<RegisterPhase.Quoting>(regController.state.value.phase)
            assertEquals(1, regController.state.value.cart.size)

            // Retiring mid-stage MUST preserve the pre-recorded operationId in NeedsRecovery!
            val continuation = regController.retireForAttachment()
            val preserved = assertNotNull(continuation.pendingRecovery, "Mid-flight stage retirement must preserve NeedsRecovery")
            assertEquals(inFlightOpId, preserved.operationId)
            assertEquals(LocalAction.ORDER_CREATE, preserved.action)

            // 2. Post-partial-write stage() exception MUST enter NeedsRecovery with the exact intent.operationId!
            throwOnStage = true
            val regController2 = LocalCashierRegisterController(app, wfController, this)
            regController2.addSkuToCart(sku)
            regController2.startQuoteAndPay(
                token = token,
                orderCreateForm = testOrderCreateForm(),
                activityChoices = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبر ماركت"))),
                channelChoices = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر"))),
                workflowRecoveryRequired = false,
                workflowWorking = false,
                initialMethod = "CASH",
            )
            advanceUntilIdle()
            val recoveryPhase = assertIs<RegisterPhase.NeedsRecovery>(
                regController2.state.value.phase,
                "stage() exception must route to NeedsRecovery to prevent duplicate order/charge",
            )
            assertEquals(LocalAction.ORDER_CREATE, recoveryPhase.action)
            // returnToBuilding() must remain blocked during NeedsRecovery!
            regController2.returnToBuilding()
            assertIs<RegisterPhase.NeedsRecovery>(regController2.state.value.phase)
            regController2.close()
            wfController.close()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun structuredRejectionCodeAndFullCartStockDiagnosticIdentifiesSixthOffendingSku() = runTest {
        // Structured rejectionCode takes precedence over generic non-English/localized prose
        val reason = classifyOrderRejectionReason(
            message = LocalText("Operation refused by master rule", "تم رفض العملية"),
            defaultReason = PosRegisterErrorReason.ORDER_CREATE_REJECTED,
            rejectionCode = "STOCK_REQUIRED",
        )
        assertEquals(PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK, reason)

        // Build 6 cart items where items 1..5 have plenty of stock (10) and item 6 has only 1 on hand while requesting 3
        val cartItems = (1..6).map { idx ->
            val id = DomainId.random()
            RegisterCartItem(
                skuRef = LocalRecordReference(LocalRecordKind.SKU, id, Revision(1)),
                title = LocalText("Item $idx", "صنف $idx"),
                code = "SKU-$idx",
                quantity = if (idx == 6) "3" else "1",
                quantityScale = 0,
            )
        }
        val sixthId = cartItems[5].skuRef.id
        val gw = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                val ref = query.reference
                if (query.workflow == LocalWorkflow.INVENTORY && ref?.kind == LocalRecordKind.SKU) {
                    val qty = if (ref.id == sixthId) "1" else "10"
                    val stockCut = LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.STOCK_CUT, DomainId.random(), parentId = ref.id),
                        title = LocalText("Exact stock position", "موضع مخزون محدد"),
                        values = listOf(LocalRecordValue(LocalText("Available", "المتاح"), LocalText(qty, qty))),
                    )
                    return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.INVENTORY, listOf(stockCut), emptyList()))
                }
                return LocalReadResult.Unavailable(LocalServiceProblem.DENIED)
            }
        }
        val (diagnosedReason, diagnosedMsg) = diagnoseStockOrRouteRejection(
            workflows = gw,
            activityCode = "SUPERMARKET",
            channelCode = "COUNTER",
            cartSkuIds = cartItems.map { it.skuRef.id },
            baseReason = PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK,
            originalMessage = LocalText("Refused", "مرفوض"),
            canReadSetup = false,
            canReadInventory = true,
            cartItems = cartItems,
        )
        assertEquals(PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK, diagnosedReason)
        assertTrue(diagnosedMsg.english.contains("Item 6"), "Must inspect all SKUs beyond take(4): ${diagnosedMsg.english}")
        assertTrue(diagnosedMsg.english.contains("1"), "Must include remaining qty: ${diagnosedMsg.english}")
        assertTrue(diagnosedMsg.arabic.contains("صنف 6"), "Arabic must include offending SKU name: ${diagnosedMsg.arabic}")
    }

    @Test
    fun cashierRegisterSuppressesPosCsh05BannerAndHeaderButtonDuringInitialSignInLoad() {
        val telemetryCodes = mutableListOf<String>()
        PosNoticeTelemetry.onNoticeDisplayed = { code, _, _, _ -> if (code != null) telemetryCodes += code }

        val session = testSession(UnavailableLocalWorkflows)
        val app = UkkeraRuntime(
            AppDependencies(
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                },
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        ).also { runtime = it }

        val token = app.navigator.token()
        val wfController = LocalWorkflowController(app, session, token, kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined))
        val regController = LocalCashierRegisterController(app, wfController, kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined))

        // Initial sign-in loading state: pendingLoaded=false -> recoveryRequired=true, pending=[], pendingProblem=null, working=true
        val uiState = mutableStateOf(
            LocalWorkspaceState(
                workflow = LocalWorkflow.CHECKOUT,
                pendingLoaded = false,
                pending = emptyList(),
                pendingProblem = null,
                busy = LocalWorkBusy.READING,
            ),
        )

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(1100.dp, 760.dp)) {
                        LocalCashierRegisterScreen(
                            runtime = app,
                            controller = wfController,
                            registerController = regController,
                            state = uiState.value,
                            token = token,
                            onOpenAdvanced = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        // During initial sign-in load, NO "Resolve now" button and NO POS-CSH-05 telemetry flash!
        assertEquals(0, compose.onAllNodesWithText("Resolve now").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Checking saved operations", substring = true).fetchSemanticsNodes().size)
        assertFalse(telemetryCodes.contains(PosUiNoticeCodes.CSH_PENDING_BANNER), "Must not fire POS-CSH-05 during initial load")

        // When an actual pending item exists, Resolve now + POS-CSH-05 DO surface!
        compose.runOnIdle {
            uiState.value = uiState.value.copy(
                pendingLoaded = true,
                busy = LocalWorkBusy.NONE,
                pending = listOf(
                    LocalPendingOperation(OperationId.random(), LocalAction.SALE_FINALIZE, LocalText("Sale", "بيع"), submitAllowed = true),
                ),
            )
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Resolve now").fetchSemanticsNodes().isNotEmpty())
        assertTrue(telemetryCodes.contains(PosUiNoticeCodes.CSH_PENDING_BANNER))

        regController.close()
        wfController.close()
    }

    @Test
    fun floorMapSessionHolderClearsOnSessionChangeAndOpensModalOnLargeFloor() {
        val floorSession = FoodUiSessionStateHolder()
        val floor = LocalFoodUiFloor(
            id = DomainId("00000000-0000-4000-8000-000000007001"),
            storageRevision = Revision(1),
            names = LocalText("Main Hall", "الصالة الرئيسية"),
            layoutOrder = 1,
            active = true,
        )
        val tables = (1..20).map { idx ->
            LocalFoodUiTable(
                id = DomainId("00000000-0000-4000-8000-0000000071%02d".format(idx)),
                floorId = floor.id,
                storageRevision = Revision(1),
                names = LocalText("Table $idx", "طاولة $idx"),
                layoutOrder = idx,
                active = true,
            )
        }
        val tablesBody = LocalFoodUiBody.Tables(floor, tables)
        floorSession.syncFloors("co1:br1:act1", listOf(floor))
        floorSession.openTableModal("co1:br1:act1", tablesBody, tables[0].id)
        assertEquals(tables[0].id, floorSession.floorState.value.modalTableId)
        assertEquals(1, floorSession.floorState.value.knownFloors.size)

        // Switching branch/actor MUST clear stale floor cache and modal state!
        floorSession.ensureSessionScope("co1:br2:act2")
        assertNull(floorSession.floorState.value.modalTableId)
        assertTrue(floorSession.floorState.value.knownFloors.isEmpty())
        assertNull(floorSession.floorState.value.cachedTables)

        // Now verify tapping a table on a large 36-table floor ALWAYS opens the hoisted PosModalSheet!
        val activeBody = mutableStateOf<LocalFoodUiBody>(tablesBody)
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(1000.dp, 620.dp)) {
                        LazyColumn(Modifier.fillMaxSize()) {
                            localFoodFloorContent(
                                body = activeBody.value,
                                foodTableAssignmentsOnly = false,
                                browse = true,
                                assignment = null,
                                floorSession = floorSession,
                                sessionScopeKey = "co1:br2:act2",
                                onSelectFood = { q ->
                                    if (q is LocalFoodUiQuery.TableDefinition) {
                                        val selected = tables.first { it.id == q.tableId }
                                        activeBody.value = LocalFoodUiBody.Table(floor, selected, null)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Table 1").performClick()
        compose.waitForIdle()
        // The modal content ("No active floor seating recorded...") must be visible even on a 36-table floor!
        compose.onNodeWithText("No active floor seating recorded", substring = true).assertIsDisplayed()
    }

    @Test
    fun foodTimestampsAndIncomingOffersUseLocalizedStoreDateTimeWithZeroRawIso() {
        val instant = UtcInstant(Instant.parse("2026-05-12T14:30:00Z"))
        val observedAr = formatFoodObservedTime(instant, AppLanguage.ARABIC)
        assertFalse(observedAr.contains("T"), "Must not leak ISO 'T': $observedAr")
        assertFalse(observedAr.contains("Z"), "Must not leak ISO 'Z': $observedAr")
        assertTrue(observedAr.any { it in '\u0660'..'\u0669' }, "Arabic time must use Arabic-Indic digits: $observedAr")

        val display = testDisplay()
        val check = LocalFoodUiCheck(
            orderId = DomainId("00000000-0000-4000-8000-000000008001"),
            orderStorageRevision = Revision(1),
            ownerId = DomainId("00000000-0000-4000-8000-000000008002"),
            activity = "RESTAURANT",
            handoffId = DomainId("00000000-0000-4000-8000-000000008003"),
            recipientId = display.actorId,
            collectionId = null,
            service = LocalFoodUiService(channel = "DINE_IN", reference = "Table 7", seatNote = ""),
            portionCount = 2,
            workClosed = false,
        )
        val offer = LocalFoodUiIncomingOffer(check = check, offeredAt = instant, financial = null)
        val session = testSession(UnavailableLocalWorkflows, display)
        val app = UkkeraRuntime(
            AppDependencies(
                branchGateway = object : BranchUiGateway {
                    override val configured = true
                    override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                },
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            ),
        ).also { runtime = it }
        val token = app.navigator.token()
        val wfController = LocalWorkflowController(app, session, token, kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined))
        val foodPage = LocalFoodUiPage(
            query = LocalFoodUiQuery.Incoming(),
            companyId = display.companyId,
            branchId = requireNotNull(display.branchId),
            actorId = display.actorId,
            branchRevision = Revision(5),
            observedAt = instant,
            body = LocalFoodUiBody.Incoming(offers = listOf(offer), cursorExpired = false),
            next = null,
        )
        val wsState = LocalWorkspaceState(
            workflow = LocalWorkflow.FOOD,
            foodQuery = LocalFoodUiQuery.Incoming(),
            page = LocalWorkflowPage(LocalWorkflow.FOOD, emptyList(), emptyList(), food = foodPage),
            pendingLoaded = true,
        )

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ARABIC,
                LocalLayoutDirection provides AppLanguage.ARABIC.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(900.dp, 600.dp)) {
                        LazyColumn(Modifier.fillMaxSize()) {
                            localFoodContent(wsState, wfController, token)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // Raw ISO string must NEVER appear on screen!
        assertEquals(0, compose.onAllNodesWithText("2026-05-12T14:30:00Z", substring = true).fetchSemanticsNodes().size)
        // Localized Arabic date/time must appear!
        val expectedTime = formatStoreDateTime(instant, AppLanguage.ARABIC)
        compose.onNodeWithText(expectedTime, substring = true).assertIsDisplayed()
        wfController.close()
    }

    @Test
    fun arabicCategoryExtractionAvoidsRawLatinCodePrefixesAndProductTileShowsZeroStockBadge() {
        val skus = listOf(
            testSkuRecord(titleEn = "", titleAr = "قهوة تركي", code = "COF-001", stockQty = "0"),
            testSkuRecord(titleEn = "", titleAr = "كرواسون بالزبدة", code = "BAK-002", stockQty = "5"),
        )
        val arIndex = extractRegisterCategories(skus, AppLanguage.ARABIC, foodEnabled = true)
        assertFalse("COF" in arIndex.categories, "Must not leak raw Latin COF prefix in Arabic: ${arIndex.categories}")
        assertFalse("BAK" in arIndex.categories, "Must not leak raw Latin BAK prefix in Arabic: ${arIndex.categories}")
        assertTrue(arIndex.categories.size >= 2, "Arabic SKUs should be grouped cleanly: ${arIndex.categories}")
        assertEquals(ExactDecimal.parse("0"), extractSkuOnHandStock(skus[0]))

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    RegisterProductTile(
                        sku = testSkuRecord(titleEn = "Zero Stock Latte", titleAr = "لاتيه", stockQty = "0"),
                        quantityInCart = null,
                        enabled = true,
                        onAdd = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Out of stock").assertIsDisplayed()
    }
}
