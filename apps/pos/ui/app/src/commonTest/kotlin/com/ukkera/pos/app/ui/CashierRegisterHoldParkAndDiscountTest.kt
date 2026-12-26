package com.ukkera.pos.app.ui

import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class CashierRegisterHoldParkAndDiscountTest {
    private fun id(n: Int): DomainId =
        DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")

    private class FakeClock(private var epochMs: Long = 1_760_000_000_000L) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(epochMs).also { epochMs += 1_000L }
    }

    private class RecordingWorkflowGateway : LocalWorkflowGateway {
        val stagedIntents = mutableListOf<LocalCommandIntent>()
        private val orderIdsByOp = mutableMapOf<OperationId, DomainId>()
        private val actionsByOp = mutableMapOf<OperationId, LocalAction>()
        var currency: Currency = Currency.EGP
        var payableCanonical: String = "90.00"
        var beforeDiscountCanonical: String = "100.00"
        var discountCanonical: String = "10.00"
        var includeChannelOnReplace: Boolean = true
        var includeCancelFormOnOrders: Boolean = false
        var unresolvedActions: MutableSet<LocalAction> = mutableSetOf()
        var pendingActions: MutableSet<LocalAction> = mutableSetOf()
        var ackFailureActions: MutableSet<LocalAction> = mutableSetOf()
        var lookupRecordedAsApplied: Boolean = false

        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
            val targetOrderId = query.reference?.takeIf { it.kind == LocalRecordKind.ORDER }?.id
            if (targetOrderId != null) {
                if (query.workflow == LocalWorkflow.ORDERS && includeCancelFormOnOrders) {
                    val cancelForm = LocalActionForm(
                        action = LocalAction.ORDER_CANCEL,
                        version = 2,
                        title = LocalText("Cancel order", "إلغاء الطلب"),
                        fields = listOf(
                            LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(targetOrderId), readOnly = true),
                            LocalFormField.Scalar(LocalField.EXPECTED_REVISION, LocalText("Rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(0L), readOnly = true),
                        ),
                    )
                    return LocalReadResult.Available(
                        LocalWorkflowPage(
                            workflow = LocalWorkflow.ORDERS,
                            records = listOf(
                                LocalRecord(LocalRecordReference(LocalRecordKind.ORDER, targetOrderId, Revision(0)), LocalText("Order", "الطلب")),
                            ),
                            forms = listOf(cancelForm),
                        ),
                    )
                }
                val replaceFields = buildList<LocalFormField> {
                    add(LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(targetOrderId), readOnly = true))
                    add(LocalFormField.Scalar(LocalField.EXPECTED_REVISION, LocalText("Rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(0L), readOnly = true))
                    add(LocalFormField.Scalar(LocalField.EXPECTED_CATALOG_REVISION, LocalText("Cat rev", "كتالوج"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true))
                    add(LocalFormField.Scalar(LocalField.ACTIVITY, LocalText("Activity", "النشاط"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت"))), initialValue = LocalScalarValue.Choice("SUPERMARKET")))
                    if (includeChannelOnReplace) {
                        add(LocalFormField.Scalar(LocalField.CHANNEL, LocalText("Channel", "القناة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر"))), initialValue = LocalScalarValue.Choice("COUNTER")))
                    }
                    add(LocalFormField.Scalar(LocalField.MANUAL_DISCOUNT_MODE, LocalText("Discount mode", "نوع الخصم"), LocalInputKind.CHOICE, required = false, initialValue = LocalScalarValue.Choice("NONE")))
                    add(LocalFormField.Scalar(LocalField.MANUAL_DISCOUNT_VALUE, LocalText("Discount value", "قيمة الخصم"), LocalInputKind.DECIMAL, required = false))
                    add(LocalFormField.Scalar(LocalField.PROMO_CODE, LocalText("Promo", "عرض"), LocalInputKind.TEXT, required = false))
                }
                val replaceForm = LocalActionForm(
                    action = LocalAction.ORDER_REPLACE,
                    version = 2,
                    title = LocalText("Replace order", "تحديث الطلب"),
                    fields = replaceFields,
                )
                val atomicForm = LocalActionForm(
                    action = LocalAction.SALE_FINALIZE,
                    version = 3,
                    title = LocalText("Finalize", "إتمام"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(targetOrderId), readOnly = true),
                        LocalFormField.Scalar(LocalField.AMOUNT, LocalText("Amount", "المبلغ"), LocalInputKind.DECIMAL, initialValue = LocalScalarValue.Decimal(payableCanonical), readOnly = true),
                        LocalFormField.Scalar(LocalField.PAYMENT_METHOD, LocalText("Method", "الوسيلة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("CASH", LocalText("Cash", "نقدًا"))), initialValue = LocalScalarValue.Choice("CASH")),
                        LocalFormField.Scalar(LocalField.TENDERED_AMOUNT, LocalText("Tendered", "المستلم"), LocalInputKind.DECIMAL, initialValue = LocalScalarValue.Decimal(payableCanonical)),
                    ),
                )
                val curEn = currency.name
                val curAr = AppLanguage.ARABIC.currencyLabel(currency)
                return LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CHECKOUT,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.ORDER, targetOrderId, Revision(0)),
                                title = LocalText("Order", "الطلب"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Before discount", "قبل الخصم"), LocalText("$beforeDiscountCanonical $curEn", "$beforeDiscountCanonical $curAr")),
                                    LocalRecordValue(LocalText("Advertised discount", "الخصم المعلن"), LocalText("$discountCanonical $curEn", "$discountCanonical $curAr")),
                                    LocalRecordValue(LocalText("Exact payable", "المستحق الدقيق"), LocalText("$payableCanonical $curEn", "$payableCanonical $curAr")),
                                ),
                            ),
                        ),
                        forms = listOf(replaceForm, atomicForm),
                    ),
                )
            }
            return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CHECKOUT, emptyList(), emptyList()))
        }

        override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
            stagedIntents += intent
            actionsByOp[intent.operationId] = intent.action
            val orderId = (intent.values.firstOrNull { it.field == LocalField.ORDER_ID }?.value as? LocalScalarValue.Identifier)?.value
                ?: intent.reference?.id
                ?: DomainId.random()
            orderIdsByOp[intent.operationId] = orderId
            return LocalStageResult.Staged(
                LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name), submitAllowed = true),
            )
        }

        override suspend fun submit(operationId: OperationId): LocalOperationResult {
            val orderId = orderIdsByOp[operationId] ?: DomainId.random()
            val action = actionsByOp[operationId] ?: LocalAction.ORDER_CREATE
            if (unresolvedActions.remove(action)) {
                return LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            }
            if (pendingActions.remove(action)) {
                return LocalOperationResult.Pending(
                    LocalPendingOperation(operationId, action, LocalText(action.name, action.name), submitAllowed = false),
                )
            }
            val resultRef = if (action == LocalAction.SALE_FINALIZE) {
                LocalRecordReference(LocalRecordKind.SALE, DomainId.random(), Revision(0))
            } else {
                LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(0))
            }
            return LocalOperationResult.Recorded(
                operationId = operationId,
                decision = LocalRecordedDecision.APPLIED,
                message = LocalText("Committed", "تم الحفظ"),
                result = LocalRecord(resultRef, LocalText("Recorded", "مسجل")),
                originalAction = action,
            )
        }

        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
            val action = actionsByOp[operationId]
            if (action != null && action in ackFailureActions) {
                return LocalAcknowledgementResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            }
            return LocalAcknowledgementResult.Acknowledged(operationId)
        }

        override suspend fun lookup(operationId: OperationId): LocalOperationResult {
            if (lookupRecordedAsApplied) {
                val action = actionsByOp[operationId] ?: LocalAction.ORDER_CREATE
                val orderId = orderIdsByOp[operationId] ?: DomainId.random()
                val ref = if (action == LocalAction.SALE_FINALIZE) {
                    LocalRecordReference(LocalRecordKind.SALE, DomainId.random(), Revision(0))
                } else {
                    LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(0))
                }
                return LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Recovered", "تم الاسترداد"),
                    result = LocalRecord(ref, LocalText("Recorded", "مسجل")),
                    originalAction = action,
                )
            }
            return LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        override suspend fun pending(cursor: String?): LocalPendingResult =
            LocalPendingResult.Available(emptyList())
    }

    private fun skuRecord(
        index: Int,
        name: String,
        priceEgp: String = "50.00",
        serialTracked: Boolean = false,
        conversionText: String? = null,
        currency: Currency = Currency.EGP,
        precision: Int = 0,
    ): LocalRecord {
        val curEn = currency.name
        val curAr = AppLanguage.ARABIC.currencyLabel(currency)
        return LocalRecord(
            reference = LocalRecordReference(LocalRecordKind.SKU, id(index), Revision(1)),
            title = LocalText(name, name),
            status = LocalText("SKU-$index", "SKU-$index"),
            values = buildList {
                add(LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("$priceEgp $curEn", "$priceEgp $curAr")))
                add(LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText(precision.toString(), precision.toString())))
                if (serialTracked) {
                    add(LocalRecordValue(LocalText("SKU tracking", "تتبع الصنف"), LocalText("SERIAL", "SERIAL")))
                }
                if (conversionText != null) {
                    add(LocalRecordValue(LocalText("Pinned unit conversion", "تحويل الوحدة المثبت"), LocalText(conversionText, conversionText)))
                }
            },
        )
    }

    private fun createOrderForm(): LocalActionForm = LocalActionForm(
        action = LocalAction.ORDER_CREATE,
        version = 2,
        title = LocalText("Create order", "إنشاء طلب"),
        fields = listOf(
            LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random())),
            LocalFormField.Scalar(LocalField.EXPECTED_CATALOG_REVISION, LocalText("Catalog rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
            LocalFormField.Scalar(LocalField.ACTIVITY, LocalText("Activity", "النشاط"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت"))), initialValue = LocalScalarValue.Choice("SUPERMARKET")),
            LocalFormField.Scalar(LocalField.CHANNEL, LocalText("Channel", "القناة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر"))), initialValue = LocalScalarValue.Choice("COUNTER")),
        ),
    )

    private suspend fun signedInHarness(
        workflows: RecordingWorkflowGateway,
        scope: kotlinx.coroutines.CoroutineScope,
    ): Triple<UkkeraRuntime, LocalWorkflowController, LocalCashierRegisterController> {
        val display = SessionDisplayContext(
            actorId = id(901),
            companyId = id(902),
            branchId = id(903),
            actorName = "Cashier A",
            companyName = "Ukkera Retail",
            branchName = "Branch 1",
            allowedAreas = setOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER),
        )
        val session = object : BranchUiSession {
            override val display = display
            override val workflows: LocalWorkflowGateway = workflows
            override fun isCurrent(): Boolean = true
            override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun refresh(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() {}
        }
        val gateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                SignInResult.Authenticated(session)
        }
        val runtime = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        runtime.openSignIn(false, runtime.navigator.token())
        runtime.signIn("cashier", "pass1234".toCharArray(), runtime.navigator.token())
        runtime.navigate(NavigationAction.SelectArea(AppArea.CASHIER), runtime.navigator.token())
        val token = runtime.navigator.token()
        val workflowController = LocalWorkflowController(runtime, session, token, scope)
        workflowController.activate(LocalWorkflow.CHECKOUT)
        val registerController = LocalCashierRegisterController(runtime, workflowController, scope, FakeClock())
        return Triple(runtime, workflowController, registerController)
    }

    @Test
    fun holdParkPreservesOrderIsolationAndAutoParksActiveCartOnResume() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        val workflows = RecordingWorkflowGateway()
        val (runtime, _, controller) = signedInHarness(workflows, controllerScope)
        try {
            runCurrent()
            advanceUntilIdle()
            val form = createOrderForm()
            val activities = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت")))
            val channels = listOf(
                LocalChoice("COUNTER", LocalText("Counter", "كاونتر")),
                LocalChoice("TAKEAWAY", LocalText("Takeaway", "سفري")),
            )

            // Customer A builds cart + creates draft order #A
            controller.addSkuToCart(skuRecord(1, "Milk", "40.00"))
            controller.selectChannel("TAKEAWAY")
            controller.setManualDiscountMode(RegisterDiscountMode.PERCENT)
            controller.setManualDiscountInput("10")
            controller.setPromoCode("WELCOME10")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()

            val customerADraftOrder = controller.state.value.activeDraftOrder
            assertNotNull(
                customerADraftOrder,
                "Customer A should have an activeDraftOrder after quoting (phase=${controller.state.value.phase}, err=${controller.state.value.errorBanner}, staged=${workflows.stagedIntents.size}, scopeActive=${controllerScope.isActive}, inFlight=${controller.state.value.mutationInFlight})",
            )
            controller.returnToBuilding()

            // Park Customer A -> live activeDraftOrder MUST reset to null so Customer B cannot overwrite #A!
            controller.holdCurrentTicket("Customer A")
            val afterPark = controller.state.value
            assertTrue(afterPark.cart.isEmpty())
            assertNull(afterPark.activeDraftOrder, "Order isolation invariant: live activeDraftOrder must be null after parking")
            assertEquals(RegisterDiscountMode.NONE, afterPark.manualDiscountMode)
            assertEquals("", afterPark.manualDiscountInput)
            assertEquals("", afterPark.promoCode)
            assertEquals(1, afterPark.parkedTickets.size)
            val parkedA = afterPark.parkedTickets.single()
            assertEquals("Customer A", parkedA.label)
            assertEquals(customerADraftOrder, parkedA.activeDraftOrder)
            assertEquals("TAKEAWAY", parkedA.channel)
            assertEquals(RegisterDiscountMode.PERCENT, parkedA.manualDiscountMode)
            assertEquals("10", parkedA.manualDiscountInput)
            assertEquals("WELCOME10", parkedA.promoCode)

            // LeaveGuard MUST stay DIRTY when parkedTickets is non-empty even with empty live cart
            assertEquals(LeaveGuard.DIRTY, runtime.navigator.state.value.guard)

            // Customer B starts a new cart -> must issue ORDER_CREATE (new order), NEVER ORDER_REPLACE on Customer A's order
            controller.addSkuToCart(skuRecord(2, "Bread", "25.00"))
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertEquals(2, workflows.stagedIntents.size)
            assertEquals(LocalAction.ORDER_CREATE, workflows.stagedIntents[1].action)
            val customerBDraftOrder = controller.state.value.activeDraftOrder
            assertNotNull(customerBDraftOrder)
            assertTrue(customerBDraftOrder.orderId != customerADraftOrder.orderId)
            controller.returnToBuilding()

            // Resuming Customer A while Customer B's cart is non-empty MUST auto-park Customer B first!
            controller.resumeParkedTicket(parkedA.id)
            val afterResumeA = controller.state.value
            assertEquals(customerADraftOrder, afterResumeA.activeDraftOrder)
            assertEquals(listOf(id(1)), afterResumeA.cart.map { it.skuRef.id })
            assertEquals("TAKEAWAY", afterResumeA.selectedChannel)
            assertEquals(RegisterDiscountMode.PERCENT, afterResumeA.manualDiscountMode)
            assertEquals("10", afterResumeA.manualDiscountInput)
            assertEquals("WELCOME10", afterResumeA.promoCode)
            assertEquals(1, afterResumeA.parkedTickets.size)
            val autoParkedB = afterResumeA.parkedTickets.single()
            assertEquals(customerBDraftOrder, autoParkedB.activeDraftOrder)
            assertEquals(listOf(id(2)), autoParkedB.cart.map { it.skuRef.id })

            // Discarding auto-parked B and clearing live cart returns LeaveGuard to CLEAN
            controller.discardParkedTicket(autoParkedB.id)
            assertTrue(controller.state.value.parkedTickets.isEmpty())
            controller.clearCart()
            assertEquals(LeaveGuard.CLEAN, runtime.navigator.state.value.guard)
        } finally {
            controller.close()
            runtime.close()
            controllerScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun parkedTicketsEnforceMax16CapAndSurviveContinuation() = runTest {
        val workflows = RecordingWorkflowGateway()
        val (runtime, workflowController, controller) = signedInHarness(workflows, backgroundScope)

        repeat(MAX_PARKED_REGISTER_TICKETS) { idx ->
            controller.addSkuToCart(skuRecord(100 + idx, "Item $idx"))
            controller.holdCurrentTicket("Ticket ${idx + 1}")
        }
        assertEquals(MAX_PARKED_REGISTER_TICKETS, controller.state.value.parkedTickets.size)
        assertEquals(LeaveGuard.DIRTY, runtime.navigator.state.value.guard)

        // 17th ticket must be rejected cleanly without losing active cart
        controller.addSkuToCart(skuRecord(200, "Overflow Item"))
        controller.holdCurrentTicket("Overflow")
        assertEquals(MAX_PARKED_REGISTER_TICKETS, controller.state.value.parkedTickets.size)
        assertEquals(listOf(id(200)), controller.state.value.cart.map { it.skuRef.id })
        assertNotNull(controller.state.value.errorBanner)

        // Continuation preserves parkedTickets, manualDiscountMode, manualDiscountInput, promoCode
        controller.setManualDiscountMode(RegisterDiscountMode.FIXED)
        controller.setManualDiscountInput("15.50")
        controller.setPromoCode("VIP15")
        val continuation = controller.retireForAttachment()
        assertEquals(MAX_PARKED_REGISTER_TICKETS, continuation.parkedTickets.size)
        assertEquals(RegisterDiscountMode.FIXED, continuation.manualDiscountMode)
        assertEquals("15.50", continuation.manualDiscountInput)
        assertEquals("VIP15", continuation.promoCode)

        val restored = LocalCashierRegisterController(runtime, workflowController, backgroundScope, FakeClock(), continuation)
        assertEquals(MAX_PARKED_REGISTER_TICKETS, restored.state.value.parkedTickets.size)
        assertEquals(RegisterDiscountMode.FIXED, restored.state.value.manualDiscountMode)
        assertEquals("15.50", restored.state.value.manualDiscountInput)
        assertEquals("VIP15", restored.state.value.promoCode)

        restored.close()
        runtime.close()
    }

    @Test
    fun manualDiscountPromoSerialAndConversionForwardToOrderCreateAndReplace() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        val workflows = RecordingWorkflowGateway()
        val (runtime, _, controller) = signedInHarness(workflows, controllerScope)
        try {
            runCurrent()
            advanceUntilIdle()
            val form = createOrderForm()
            val activities = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت")))
            val channels = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر")))

            val serialId = id(777)
            val conversionId = id(888)
            controller.addSkuToCart(skuRecord(10, "Serialized Phone", "5000.00", serialTracked = true))
            controller.addSkuToCart(skuRecord(11, "Water Pack", "10.00", conversionText = "${conversionId.value}@1:12/1"))

            val serialItem = controller.state.value.cart.single { it.skuRef.id == id(10) }
            val packItem = controller.state.value.cart.single { it.skuRef.id == id(11) }

            // Serial item qty cannot be incremented above 1
            controller.updateItemQty(serialItem.lineKey, +1)
            assertEquals("1", controller.state.value.cart.single { it.lineKey == serialItem.lineKey }.quantity)

            controller.setItemSerialId(serialItem.lineKey, serialId.value)
            controller.selectItemConversion(packItem.lineKey, conversionId)

            // Invalid fixed discount is rejected before staging
            controller.setManualDiscountMode(RegisterDiscountMode.FIXED)
            controller.setManualDiscountInput("0")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertTrue(workflows.stagedIntents.isEmpty())
            assertNotNull(controller.state.value.errorBanner)

            // Invalid percentage > 100 is rejected before staging
            controller.setManualDiscountMode(RegisterDiscountMode.PERCENT)
            controller.setManualDiscountInput("101")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertTrue(workflows.stagedIntents.isEmpty())
            assertNotNull(controller.state.value.errorBanner)

            // Valid fixed discount + promo + serialId + conversionId forward cleanly into ORDER_CREATE
            controller.setManualDiscountMode(RegisterDiscountMode.FIXED)
            controller.setManualDiscountInput("25.50")
            controller.setPromoCode("SUMMER25")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()

            assertEquals(
                1,
                workflows.stagedIntents.size,
                "Expected ORDER_CREATE staged (phase=${controller.state.value.phase}, err=${controller.state.value.errorBanner}, scopeActive=${controllerScope.isActive}, inFlight=${controller.state.value.mutationInFlight})",
            )
            val createIntent = workflows.stagedIntents[0]
            assertEquals(LocalAction.ORDER_CREATE, createIntent.action)
            assertEquals(
                LocalScalarValue.Choice("FIXED_MINOR"),
                createIntent.values.single { it.field == LocalField.MANUAL_DISCOUNT_MODE }.value,
            )
            assertEquals(
                LocalScalarValue.Decimal("25.50"),
                createIntent.values.single { it.field == LocalField.MANUAL_DISCOUNT_VALUE }.value,
            )
            assertEquals(
                LocalScalarValue.Text("SUMMER25"),
                createIntent.values.single { it.field == LocalField.PROMO_CODE }.value,
            )
            val serialLine = createIntent.lines.single { line ->
                (line.values.single { it.field == LocalField.SKU_ID }.value as LocalScalarValue.Reference).value.id == id(10)
            }
            assertEquals(
                LocalScalarValue.Identifier(serialId),
                serialLine.values.single { it.field == LocalField.SERIAL_ID }.value,
            )
            val packLine = createIntent.lines.single { line ->
                (line.values.single { it.field == LocalField.SKU_ID }.value as LocalScalarValue.Reference).value.id == id(11)
            }
            assertEquals(
                LocalScalarValue.Identifier(conversionId),
                packLine.values.single { it.field == LocalField.CONVERSION_ID }.value,
            )

            // Changing discount mode from FIXED to PERCENT triggers ORDER_REPLACE with updated discount fields
            controller.returnToBuilding()
            controller.setManualDiscountMode(RegisterDiscountMode.PERCENT)
            controller.setManualDiscountInput("12.5")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()

            assertEquals(2, workflows.stagedIntents.size)
            val replaceIntent = workflows.stagedIntents[1]
            assertEquals(LocalAction.ORDER_REPLACE, replaceIntent.action)
            assertEquals(
                LocalScalarValue.Choice("PERCENT_BPS"),
                replaceIntent.values.single { it.field == LocalField.MANUAL_DISCOUNT_MODE }.value,
            )
            assertEquals(
                LocalScalarValue.Decimal("12.50"),
                replaceIntent.values.single { it.field == LocalField.MANUAL_DISCOUNT_VALUE }.value,
            )
        } finally {
            controller.close()
            runtime.close()
            controllerScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun multiUnitSerializedCartValidatesExplicitDistinctSerialsPreservesOnParkAndAggregatesQty() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        val workflows = RecordingWorkflowGateway()
        val (runtime, _, controller) = signedInHarness(workflows, controllerScope)
        try {
            runCurrent()
            advanceUntilIdle()
            val form = createOrderForm()
            val activities = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت")))
            val channels = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر")))

            val phoneSku = skuRecord(20, "Pro Phone", "15000.00", serialTracked = true)
            val weightSku = skuRecord(21, "Cheese", "120.00", precision = 2)

            // Adding serialized SKU twice appends 2 distinct rows (no coalescing)
            controller.addSkuToCart(phoneSku)
            controller.addSkuToCart(phoneSku)
            val firstLineKey = controller.state.value.cart[0].lineKey
            val secondLineKey = controller.state.value.cart[1].lineKey
            assertNotEquals(firstLineKey, secondLineKey)
            assertEquals(2, controller.state.value.cart.size)

            // addAnotherSerializedUnit clones a 3rd row with fresh lineKey & blank serial
            controller.addAnotherSerializedUnit(firstLineKey)
            assertEquals(3, controller.state.value.cart.size)
            val clonedKey = controller.state.value.cart[1].lineKey
            assertNotEquals(firstLineKey, clonedKey)
            assertNotEquals(secondLineKey, clonedKey)
            assertEquals("", controller.state.value.cart[1].serialId)

            // Remove the cloned 3rd unit, keep 2 units + 1 fractional weight row
            controller.removeItem(clonedKey)
            controller.addSkuToCart(weightSku, explicitQty = "1.25")
            assertEquals(3, controller.state.value.cart.size)

            // aggregateCartQtyBySkuId counts 2 serialized rows as "2" and preserves fractional "1.25"
            val qtyBySku = aggregateCartQtyBySkuId(controller.state.value.cart)
            assertEquals("2", qtyBySku[id(20)])
            assertEquals("1.25", qtyBySku[id(21)])

            // Blank serial rejected before staging
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertTrue(workflows.stagedIntents.isEmpty())
            assertNotNull(controller.state.value.errorBanner)

            // Invalid UUID serial rejected before staging
            controller.setItemSerialId(firstLineKey, "not-a-uuid")
            controller.setItemSerialId(secondLineKey, id(502).value)
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertTrue(workflows.stagedIntents.isEmpty())
            assertNotNull(controller.state.value.errorBanner)

            // Duplicate serial across 2 rows rejected before staging
            val serialA = id(501)
            val serialB = id(502)
            controller.setItemSerialId(firstLineKey, serialA.value)
            controller.setItemSerialId(secondLineKey, serialA.value)
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertTrue(workflows.stagedIntents.isEmpty())
            assertNotNull(controller.state.value.errorBanner)

            // Two distinct valid serials succeed and preserve lineKey as LocalInputLine.lineId
            controller.setItemSerialId(secondLineKey, serialB.value)

            // Hold/Park and resume preserves both serialized rows, lineKeys, and serialIds
            controller.holdCurrentTicket("Serial Customer")
            assertTrue(controller.state.value.cart.isEmpty())
            val parkedId = controller.state.value.parkedTickets.single().id
            controller.resumeParkedTicket(parkedId)
            assertEquals(3, controller.state.value.cart.size)
            assertEquals(serialA.value, controller.state.value.cart.single { it.lineKey == firstLineKey }.serialId)
            assertEquals(serialB.value, controller.state.value.cart.single { it.lineKey == secondLineKey }.serialId)

            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()

            assertEquals(1, workflows.stagedIntents.size)
            val intent = workflows.stagedIntents.single()
            assertEquals(LocalAction.ORDER_CREATE, intent.action)
            assertEquals(3, intent.lines.size)
            val line1 = intent.lines.single { it.lineId == firstLineKey }
            val line2 = intent.lines.single { it.lineId == secondLineKey }
            assertEquals(LocalScalarValue.Identifier(serialA), line1.values.single { it.field == LocalField.SERIAL_ID }.value)
            assertEquals(LocalScalarValue.Identifier(serialB), line2.values.single { it.field == LocalField.SERIAL_ID }.value)

            // resolveAuthoritativeReceiptLineAmounts matches ORDER_LINE records by LINE_ID / portionId first
            val cartSnapshot = controller.state.value.cart
            val reversedRecords = listOf(
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.ORDER_LINE, secondLineKey),
                    title = LocalText("Order portion", "جزء الطلب"),
                    values = listOf(
                        LocalRecordValue(LocalText("SKU", "الصنف المخزني"), LocalText(id(20).value, id(20).value)),
                        LocalRecordValue(LocalText("Original line ID", "معرف السطر الأصلي"), LocalText(secondLineKey.value, secondLineKey.value)),
                        LocalRecordValue(LocalText("Recorded payable", "المستحق المسجل"), LocalText("15000.00 EGP", "15000.00 ج.م")),
                    ),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.ORDER_LINE, firstLineKey),
                    title = LocalText("Order portion", "جزء الطلب"),
                    values = listOf(
                        LocalRecordValue(LocalText("SKU", "الصنف المخزني"), LocalText(id(20).value, id(20).value)),
                        LocalRecordValue(LocalText("Original line ID", "معرف السطر الأصلي"), LocalText(firstLineKey.value, firstLineKey.value)),
                        LocalRecordValue(LocalText("Recorded payable", "المستحق المسجل"), LocalText("14500.00 EGP", "14500.00 ج.م")),
                    ),
                ),
                LocalRecord(
                    reference = LocalRecordReference(LocalRecordKind.ORDER_LINE, cartSnapshot[2].lineKey),
                    title = LocalText("Order portion", "جزء الطلب"),
                    values = listOf(
                        LocalRecordValue(LocalText("SKU", "الصنف المخزني"), LocalText(id(21).value, id(21).value)),
                        LocalRecordValue(LocalText("Recorded payable", "المستحق المسجل"), LocalText("150.00 EGP", "150.00 ج.م")),
                    ),
                ),
            )
            val resolved = resolveAuthoritativeReceiptLineAmounts(cartSnapshot, reversedRecords)
            assertEquals(listOf("14500.00 EGP", "15000.00 EGP", "150.00 EGP"), resolved)
        } finally {
            controller.close()
            runtime.close()
            controllerScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun multiCurrencyThreeDecimalKwdAndTwoDecimalUsdMathAvoids10xCorruptionAndFormatsEndToEnd() = runTest {
        // 1. Decorated currency extraction
        assertEquals(Currency.KWD, extractCurrencyFromLocalText(LocalText("12.345 KWD (incl. tax)", "١٢٫٣٤٥ د.ك (شامل الضريبة)")))
        assertEquals(Currency.USD, extractCurrencyFromLocalText(LocalText("19.95 USD (promo)", "١٩٫٩٥ دولار")))
        assertEquals(Currency.OMR, extractCurrencyFromLocalText(LocalText("", "٥٫١٢٥ ر.ع (شامل)")))

        // 2. Unified strict excess-decimal rejection across 2-dec and 3-dec currencies
        assertEquals(12345L, parseMoneyMinor("12.345", Currency.KWD))
        assertEquals(12500L, parseMoneyMinor("12.5", Currency.KWD))
        assertEquals(12345L, parseMoneyMinor("١٢٫٣٤٥", Currency.KWD))
        assertEquals(1250375L, parseMoneyMinor("1,250.375", Currency.KWD))
        assertNull(parseMoneyMinor("12.3456", Currency.KWD))
        assertNull(parseMoneyMinor("12.345", Currency.EGP))
        assertNull(parseMoneyMinor("12.345", Currency.USD))
        assertNull(parseMoneyMinor("12,50", Currency.USD))
        assertNull(parseMoneyMinor("99999999999999999999", Currency.KWD))
        assertEquals(1234L, parseMoneyMinor("12.34", Currency.USD))

        // 3. ExactDecimal multiplication + single HALF_UP rounding (ZERO 10x corruption)
        val kwdPrice = LocalText("12.345 KWD (incl. tax)", "١٢٫٣٤٥ د.ك (شامل الضريبة)")
        val usdPrice = LocalText("10.50 USD", "١٠٫٥٠ دولار")
        assertEquals(12345L, computeExtendedLineMinorFromUnitPrice("1", kwdPrice, Currency.KWD))
        assertEquals(24690L, computeExtendedLineMinorFromUnitPrice("2", kwdPrice, Currency.KWD))
        // 2.5 * 12.345 = 30.8625 -> HALF_UP to 3 decimals = 30.863 (30863 fils)
        assertEquals(30863L, computeExtendedLineMinorFromUnitPrice("2.5", kwdPrice, Currency.KWD))
        assertEquals(3150L, computeExtendedLineMinorFromUnitPrice("3", usdPrice, Currency.USD))

        val kwdItem = RegisterCartItem(
            skuRef = LocalRecordReference(LocalRecordKind.SKU, id(301), Revision(1)),
            title = LocalText("Oud Perfume", "عطر عود"),
            code = "KWD-1",
            quantity = "2",
            quantityScale = 0,
            unitPrice = kwdPrice,
        )
        assertEquals(24690L, computeProvisionalBasketMinor(listOf(kwdItem), Currency.KWD))
        assertEquals(24690L, computeProvisionalBasketMinor(listOf(kwdItem)))

        // 4. Canonical & locale tender/amount formatting + quick-add scaling
        assertEquals("12.345", formatMoneyCanonical(12345L, Currency.KWD))
        assertEquals("12.34", formatMoneyCanonical(1234L, Currency.USD))
        assertEquals("12.34", formatEgpMinorCanonical(1234L))
        assertEquals("12.345", formatTenderInputForLocale(12345L, AppLanguage.ENGLISH, Currency.KWD))
        assertEquals("١٢٫٣٤٥", formatTenderInputForLocale(12345L, AppLanguage.ARABIC, Currency.KWD))
        assertEquals(10_000L, 10L * pow10(Currency.KWD.fractionDigits))
        assertEquals(1_000L, 10L * pow10(Currency.USD.fractionDigits))
        assertEquals(
            formatMoneyGrouped(Money(Currency.KWD, 12345L), AppLanguage.ARABIC) + " (بطاقة)",
            formatAmountForLocale("12.345 KWD (بطاقة)", AppLanguage.ARABIC),
        )
        assertEquals(
            formatMoneyGrouped(Money(Currency.USD, 125050L), AppLanguage.ENGLISH),
            formatAmountForLocale("1250.50 USD", AppLanguage.ENGLISH),
        )

        // 5. Arabic cardinal forms for parked ticket line counts (1, 2, 3..10, 11+)
        assertEquals("صنف واحد", parkedTicketLineCountLabel(1, AppLanguage.ARABIC))
        assertEquals("صنفان", parkedTicketLineCountLabel(2, AppLanguage.ARABIC))
        assertEquals("٥ أصناف", parkedTicketLineCountLabel(5, AppLanguage.ARABIC))
        assertEquals("١١ صنفًا", parkedTicketLineCountLabel(11, AppLanguage.ARABIC))
        assertEquals("1 line", parkedTicketLineCountLabel(1, AppLanguage.ENGLISH))
        assertEquals("2 lines", parkedTicketLineCountLabel(2, AppLanguage.ENGLISH))

        // 6. End-to-end 3-decimal KWD fixed discount + checkout + receipt summary
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        val workflows = RecordingWorkflowGateway().apply {
            currency = Currency.KWD
            beforeDiscountCanonical = "12.345"
            discountCanonical = "1.250"
            payableCanonical = "11.095"
        }
        val (runtime, _, controller) = signedInHarness(workflows, controllerScope)
        try {
            runCurrent()
            advanceUntilIdle()
            val form = createOrderForm()
            val activities = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت")))
            val channels = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر")))

            controller.addSkuToCart(skuRecord(31, "Kuwait Coffee", "12.345", currency = Currency.KWD))
            controller.setManualDiscountMode(RegisterDiscountMode.FIXED)
            // 4 decimals rejected for 3-decimal KWD
            controller.setManualDiscountInput("1.2555")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertTrue(workflows.stagedIntents.isEmpty())
            assertNotNull(controller.state.value.errorBanner)

            // Valid 3-decimal KWD fixed discount forwards as "1.250" and enters ConfirmPayment(KWD, 11095L)
            controller.setManualDiscountInput("1.250")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()

            val createIntent = workflows.stagedIntents.single()
            assertEquals(
                LocalScalarValue.Decimal("1.250"),
                createIntent.values.single { it.field == LocalField.MANUAL_DISCOUNT_VALUE }.value,
            )
            val confirm = assertIs<RegisterPhase.ConfirmPayment>(controller.state.value.phase)
            assertEquals(Currency.KWD, confirm.currency)
            assertEquals(11095L, confirm.payableMinor)

            // Commit cash checkout with 15.000 KWD tendered -> 3.905 KWD change, zero hardcoded EGP
            controller.commitAtomicCheckout(
                token = runtime.navigator.token(),
                confirm = confirm,
                methodCode = "CASH",
                tenderedMinor = 15000L,
                selectedTenderId = null,
                terminal = "",
                externalRef = "",
                language = AppLanguage.ENGLISH,
            )
            runCurrent()
            advanceUntilIdle()

            val finalizeIntent = workflows.stagedIntents.last()
            assertEquals(
                LocalScalarValue.Decimal("15.000"),
                finalizeIntent.values.single { it.field == LocalField.TENDERED_AMOUNT }.value,
            )
            val completed = assertIs<RegisterPhase.Completed>(controller.state.value.phase)
            assertEquals("11.095 KWD", completed.receipt.totalText)
            assertEquals("15.000 KWD", completed.receipt.paidText)
            assertEquals("3.905 KWD", completed.receipt.changeText)
            assertFalse(completed.receipt.totalText.contains("EGP"))
        } finally {
            controller.close()
            runtime.close()
            controllerScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun tryCancelDraftOrderUnresolvedPreservesNeedsRecoveryAndRecoversCleanly() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        val workflows = RecordingWorkflowGateway().apply {
            includeChannelOnReplace = false
            includeCancelFormOnOrders = true
        }
        val (runtime, _, controller) = signedInHarness(workflows, controllerScope)
        try {
            runCurrent()
            advanceUntilIdle()
            val form = createOrderForm()
            val activities = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت")))
            val channels = listOf(
                LocalChoice("COUNTER", LocalText("Counter", "كاونتر")),
                LocalChoice("TAKEAWAY", LocalText("Takeaway", "سفري")),
            )

            controller.addSkuToCart(skuRecord(40, "Tea", "20.00"))
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertNotNull(controller.state.value.activeDraftOrder)
            controller.returnToBuilding()

            // Switch channel -> ORDER_REPLACE lacks CHANNEL -> triggers tryCancelDraftOrder.
            // Unresolved ORDER_CANCEL MUST enter NeedsRecovery and NOT get overwritten with Building!
            workflows.unresolvedActions += LocalAction.ORDER_CANCEL
            controller.selectChannel("TAKEAWAY")
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()

            val recovery = assertIs<RegisterPhase.NeedsRecovery>(controller.state.value.phase)
            assertEquals(LocalAction.ORDER_CANCEL, recovery.action)

            // Recovering APPLIED ORDER_CANCEL clears activeDraftOrder and returns cleanly to Building
            workflows.lookupRecordedAsApplied = true
            var openedAdvanced = false
            controller.checkRecoveryOutcome(runtime.navigator.token(), recovery) { openedAdvanced = true }
            runCurrent()
            advanceUntilIdle()

            assertFalse(openedAdvanced)
            assertNull(controller.state.value.activeDraftOrder)
            assertIs<RegisterPhase.Building>(controller.state.value.phase)
        } finally {
            controller.close()
            runtime.close()
            controllerScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun draftDiscountSignatureAndCartSignatureSurviveRecoveryWithoutRedundantReplace() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        val workflows = RecordingWorkflowGateway()
        val (runtime, _, controller) = signedInHarness(workflows, controllerScope)
        try {
            runCurrent()
            advanceUntilIdle()
            val form = createOrderForm()
            val activities = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت")))
            val channels = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر")))

            controller.addSkuToCart(skuRecord(50, "Juice", "30.00"))
            controller.setManualDiscountMode(RegisterDiscountMode.FIXED)
            controller.setManualDiscountInput("5.00")
            controller.setPromoCode("SAVE5")

            workflows.unresolvedActions += LocalAction.ORDER_CREATE
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()

            val recovery = assertIs<RegisterPhase.NeedsRecovery>(controller.state.value.phase)
            assertEquals(LocalAction.ORDER_CREATE, recovery.action)
            assertEquals("FIXED_MINOR:5.00|promo=SAVE5", recovery.draftDiscountSignature)
            assertEquals(buildCartSignature(controller.state.value.cart), recovery.draftCartSignature)

            workflows.lookupRecordedAsApplied = true
            controller.checkRecoveryOutcome(runtime.navigator.token(), recovery) {}
            runCurrent()
            advanceUntilIdle()

            val draft = assertNotNull(controller.state.value.activeDraftOrder)
            assertEquals("FIXED_MINOR:5.00|promo=SAVE5", draft.discountSignature)
            assertEquals(buildCartSignature(controller.state.value.cart), draft.cartSignature)
            assertIs<RegisterPhase.ConfirmPayment>(controller.state.value.phase)

            // Returning to Building and re-quoting unchanged cart + discount reuses draft without ORDER_REPLACE
            controller.returnToBuilding()
            controller.startQuoteAndPay(runtime.navigator.token(), form, activities, channels, false, false, "CASH")
            runCurrent()
            advanceUntilIdle()
            assertEquals(1, workflows.stagedIntents.size)
            assertIs<RegisterPhase.ConfirmPayment>(controller.state.value.phase)
        } finally {
            controller.close()
            runtime.close()
            controllerScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun parkedTicketSequenceNeverCollidesAfterDiscardAndContinuationRestore() = runTest {
        val workflows = RecordingWorkflowGateway()
        val (runtime, workflowController, controller) = signedInHarness(workflows, backgroundScope)
        try {
            // Park 3 unnamed tickets -> sequence numbers 1, 2, 3
            controller.addSkuToCart(skuRecord(60, "Item 1"))
            controller.holdCurrentTicket()
            controller.addSkuToCart(skuRecord(61, "Item 2"))
            controller.holdCurrentTicket()
            controller.addSkuToCart(skuRecord(62, "Item 3"))
            controller.holdCurrentTicket()

            val parked = controller.state.value.parkedTickets
            assertEquals(listOf(1, 2, 3), parked.map { it.defaultSequenceNumber })

            // Discard #1 and #2, leaving only Ticket #3
            controller.discardParkedTicket(parked[0].id)
            controller.discardParkedTicket(parked[1].id)
            assertEquals(listOf(3), controller.state.value.parkedTickets.map { it.defaultSequenceNumber })

            // Simulate continuation restore even if nextParkedTicketSequence is defaulted (1)
            val retired = controller.retireForAttachment().copy(nextParkedTicketSequence = 1)
            val restored = LocalCashierRegisterController(runtime, workflowController, backgroundScope, FakeClock(), retired)
            try {
                restored.addSkuToCart(skuRecord(63, "Item 4"))
                restored.holdCurrentTicket()

                val seqs = restored.state.value.parkedTickets.map { it.defaultSequenceNumber }
                assertEquals(listOf(3, 4), seqs)
                assertEquals(seqs.distinct().size, seqs.size)
            } finally {
                restored.close()
            }
        } finally {
            runtime.close()
        }
    }
}
