package com.ukkera.pos.app.ui

import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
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
        var payableCanonical: String = "90.00"
        var beforeDiscountCanonical: String = "100.00"
        var discountCanonical: String = "10.00"

        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
            val targetOrderId = query.reference?.takeIf { it.kind == LocalRecordKind.ORDER }?.id
            if (targetOrderId != null) {
                val replaceForm = LocalActionForm(
                    action = LocalAction.ORDER_REPLACE,
                    version = 2,
                    title = LocalText("Replace order", "تحديث الطلب"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(targetOrderId), readOnly = true),
                        LocalFormField.Scalar(LocalField.EXPECTED_REVISION, LocalText("Rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(0L), readOnly = true),
                        LocalFormField.Scalar(LocalField.EXPECTED_CATALOG_REVISION, LocalText("Cat rev", "كتالوج"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
                        LocalFormField.Scalar(LocalField.ACTIVITY, LocalText("Activity", "النشاط"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("SUPERMARKET", LocalText("Supermarket", "سوبرماركت"))), initialValue = LocalScalarValue.Choice("SUPERMARKET")),
                        LocalFormField.Scalar(LocalField.CHANNEL, LocalText("Channel", "القناة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("COUNTER", LocalText("Counter", "كاونتر"))), initialValue = LocalScalarValue.Choice("COUNTER")),
                        LocalFormField.Scalar(LocalField.MANUAL_DISCOUNT_MODE, LocalText("Discount mode", "نوع الخصم"), LocalInputKind.CHOICE, required = false, initialValue = LocalScalarValue.Choice("NONE")),
                        LocalFormField.Scalar(LocalField.MANUAL_DISCOUNT_VALUE, LocalText("Discount value", "قيمة الخصم"), LocalInputKind.DECIMAL, required = false),
                        LocalFormField.Scalar(LocalField.PROMO_CODE, LocalText("Promo", "عرض"), LocalInputKind.TEXT, required = false),
                    ),
                )
                val atomicForm = LocalActionForm(
                    action = LocalAction.SALE_FINALIZE,
                    version = 3,
                    title = LocalText("Finalize", "إتمام"),
                    fields = listOf(
                        LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(targetOrderId), readOnly = true),
                        LocalFormField.Scalar(LocalField.AMOUNT, LocalText("Amount", "المبلغ"), LocalInputKind.DECIMAL, initialValue = LocalScalarValue.Decimal(payableCanonical), readOnly = true),
                        LocalFormField.Scalar(LocalField.PAYMENT_METHOD, LocalText("Method", "الوسيلة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("CASH", LocalText("Cash", "نقدًا"))), initialValue = LocalScalarValue.Choice("CASH")),
                    ),
                )
                return LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CHECKOUT,
                        records = listOf(
                            LocalRecord(
                                reference = LocalRecordReference(LocalRecordKind.ORDER, targetOrderId, Revision(0)),
                                title = LocalText("Order", "الطلب"),
                                values = listOf(
                                    LocalRecordValue(LocalText("Before discount", "قبل الخصم"), LocalText("$beforeDiscountCanonical EGP", "$beforeDiscountCanonical ج.م")),
                                    LocalRecordValue(LocalText("Advertised discount", "الخصم المعلن"), LocalText("$discountCanonical EGP", "$discountCanonical ج.م")),
                                    LocalRecordValue(LocalText("Exact payable", "المستحق الدقيق"), LocalText("$payableCanonical EGP", "$payableCanonical ج.م")),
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
            return LocalOperationResult.Recorded(
                operationId = operationId,
                decision = LocalRecordedDecision.APPLIED,
                message = LocalText("Committed", "تم الحفظ"),
                result = LocalRecord(LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(0)), LocalText("Order", "الطلب")),
                originalAction = action,
            )
        }

        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
            LocalAcknowledgementResult.Acknowledged(operationId)

        override suspend fun lookup(operationId: OperationId): LocalOperationResult =
            LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)

        override suspend fun pending(cursor: String?): LocalPendingResult =
            LocalPendingResult.Available(emptyList())
    }

    private fun skuRecord(
        index: Int,
        name: String,
        priceEgp: String = "50.00",
        serialTracked: Boolean = false,
        conversionText: String? = null,
    ): LocalRecord = LocalRecord(
        reference = LocalRecordReference(LocalRecordKind.SKU, id(index), Revision(1)),
        title = LocalText(name, name),
        status = LocalText("SKU-$index", "SKU-$index"),
        values = buildList {
            add(LocalRecordValue(LocalText("Selling price", "سعر البيع"), LocalText("$priceEgp EGP", "$priceEgp ج.م")))
            add(LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText("0", "0")))
            if (serialTracked) {
                add(LocalRecordValue(LocalText("SKU tracking", "تتبع الصنف"), LocalText("SERIAL", "SERIAL")))
            }
            if (conversionText != null) {
                add(LocalRecordValue(LocalText("Pinned unit conversion", "تحويل الوحدة المثبت"), LocalText(conversionText, conversionText)))
            }
        },
    )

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

            // Serial item qty cannot be incremented above 1
            controller.updateItemQty(id(10), +1)
            assertEquals("1", controller.state.value.cart.first { it.skuRef.id == id(10) }.quantity)

            controller.setItemSerialId(id(10), serialId.value)
            controller.selectItemConversion(id(11), conversionId)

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
}
