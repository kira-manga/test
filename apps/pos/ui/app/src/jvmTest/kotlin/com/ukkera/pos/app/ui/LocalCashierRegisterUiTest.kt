package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.peripherals.*
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalCashierRegisterUiTest {
    @get:Rule val compose = createComposeRule()
    private var runtime: UkkeraRuntime? = null

    @After fun closeRuntime() {
        runtime?.let { app -> compose.runOnUiThread { app.close() } }
    }

    private class RecordingPeripherals : LocalPeripheralHardwareGateway {
        private val _config = MutableStateFlow(
            LocalPeripheralStationConfig(
                printerEnabled = true,
                printerHost = "192.168.1.90",
                drawerEnabled = true,
            ),
        )
        override val config: StateFlow<LocalPeripheralStationConfig> = _config.asStateFlow()
        override val capabilities = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.DESKTOP,
            supportsTcpEscPos = true,
            supportsUsbEscPos = false,
            supportsBluetoothEscPos = false,
            supportsSerialScanner = false,
            supportsSerialScale = false,
            transportNotes = LocalText("Test", "اختبار"),
        )
        val printed = mutableListOf<LocalReceiptPrintDocument>()
        override fun updateConfig(config: LocalPeripheralStationConfig) = Result.success(Unit).also { _config.value = config }
        override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult {
            printed += document
            return LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.90:9100", 300)
        }
        override suspend fun kickCashDrawer(purpose: String) = LocalPeripheralActionResult.Acknowledged("TCP", 5)
        override suspend fun readLiveScaleWeight(kilogramUnitId: DomainId, requirePositiveSaleWeight: Boolean) =
            LocalLiveScaleReadResult.Unavailable("unused")
        override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()
        override fun parseSerialScaleFrame(frameBytes: ByteArray, kilogramUnitId: DomainId, requirePositiveSaleWeight: Boolean): ScaleDecodeResultV1 =
            error("unused")
    }

    private class RegisterWorkflowGateway(
        var payableCanonical: String = "85.00",
        var includePaymentFields: Boolean = true,
        var unresolvedFirstOrderCreate: Boolean = false,
    ) : LocalWorkflowGateway {
        val skuId = DomainId("00000000-0000-4000-8000-000000000801")
        val orderId = DomainId("00000000-0000-4000-8000-000000000802")
        val saleId = DomainId("00000000-0000-4000-8000-000000000803")
        val sessionId = DomainId("00000000-0000-4000-8000-000000000804")
        val stagedIntents = mutableListOf<LocalCommandIntent>()
        val stagedActions = mutableListOf<LocalAction>()
        val submittedOps = mutableListOf<OperationId>()
        val ackedOps = mutableListOf<OperationId>()
        private val stagedByOp = mutableMapOf<OperationId, LocalCommandIntent>()
        private var unresolvedTriggered = false

        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
            if (query.workflow == LocalWorkflow.CHECKOUT && query.reference?.kind == LocalRecordKind.ORDER) {
                val fields = mutableListOf<LocalFormField>(
                    LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(orderId), readOnly = true),
                    LocalFormField.Scalar(LocalField.EXPECTED_ORDER_REVISION, LocalText("Rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
                    LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session", "الجلسة"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(sessionId), readOnly = true),
                    LocalFormField.Scalar(LocalField.EXPECTED_SESSION_REVISION, LocalText("Session rev", "مراجعة الجلسة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
                    LocalFormField.Scalar(LocalField.AMOUNT, LocalText("Total", "الإجمالي"), LocalInputKind.DECIMAL, initialValue = LocalScalarValue.Decimal(payableCanonical), readOnly = true),
                    LocalFormField.Scalar(LocalField.COLLECTION_ID, LocalText("Collection", "التحصيل"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                    LocalFormField.Scalar(LocalField.RESERVATION_ID, LocalText("Res", "الحجز"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                    LocalFormField.Scalar(LocalField.SALE_ID, LocalText("Sale", "البيع"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(saleId), readOnly = true),
                    LocalFormField.Scalar(LocalField.STOCK_ISSUE_ID, LocalText("Issue", "الصرف"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true),
                )
                if (includePaymentFields) {
                    fields += LocalFormField.Scalar(LocalField.PAYMENT_ID, LocalText("Pay", "الدفع"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true)
                    fields += LocalFormField.Scalar(LocalField.PAYMENT_METHOD, LocalText("Method", "الوسيلة"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("CASH", LocalText("Cash", "نقدًا"))), initialValue = LocalScalarValue.Choice("CASH"))
                    fields += LocalFormField.Scalar(LocalField.TENDERED_AMOUNT, LocalText("Tendered", "المدفوع"), LocalInputKind.DECIMAL, initialValue = LocalScalarValue.Decimal(payableCanonical))
                    fields += LocalFormField.Scalar(LocalField.EVIDENCE_ID, LocalText("Evidence", "الإثبات"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(DomainId.random()), readOnly = true)
                    fields += LocalFormField.Scalar(LocalField.OCCURRED_AT, LocalText("At", "الوقت"), LocalInputKind.TEXT)
                }
                val atomicForm = LocalActionForm(
                    action = LocalAction.SALE_FINALIZE,
                    version = 3,
                    title = LocalText("Atomic counter checkout", "إتمام البيع"),
                    fields = fields,
                )
                return LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CHECKOUT,
                        records = listOf(
                            LocalRecord(LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(1)), LocalText("Order", "الطلب")),
                            LocalRecord(
                                LocalRecordReference(LocalRecordKind.ORDER_LINE, DomainId.random()),
                                LocalText("Espresso", "إسبريسو"),
                                values = listOf(LocalRecordValue(LocalText("Recorded payable", "المستحق المسجل"), LocalText("$payableCanonical EGP", "$payableCanonical ج.م"))),
                                selectable = false,
                            ),
                        ),
                        forms = listOf(atomicForm),
                    ),
                )
            }
            val skuRecord = LocalRecord(
                reference = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1)),
                title = LocalText("Espresso", "إسبريسو"),
                status = LocalText("6221000000014", "6221000000014"),
                values = listOf(LocalRecordValue(LocalText("Quantity precision", "دقة الكمية"), LocalText("0", "0"))),
            )
            val createForm = LocalActionForm(
                action = LocalAction.ORDER_CREATE,
                version = 2,
                title = LocalText("Create order", "إنشاء طلب"),
                fields = listOf(
                    LocalFormField.Scalar(LocalField.ORDER_ID, LocalText("Order", "الطلب"), LocalInputKind.IDENTIFIER, initialValue = LocalScalarValue.Identifier(orderId)),
                    LocalFormField.Scalar(LocalField.EXPECTED_CATALOG_REVISION, LocalText("Catalog rev", "مراجعة"), LocalInputKind.INTEGER, initialValue = LocalScalarValue.Integer(1L), readOnly = true),
                    LocalFormField.Scalar(LocalField.ACTIVITY, LocalText("Activity", "النشاط"), LocalInputKind.CHOICE, choices = listOf(LocalChoice("RETAIL", LocalText("Retail", "تجزئة"))), initialValue = LocalScalarValue.Choice("RETAIL")),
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
            return LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CHECKOUT, listOf(skuRecord), listOf(createForm)))
        }

        override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
            stagedIntents += intent
            stagedActions += intent.action
            stagedByOp[intent.operationId] = intent
            return LocalStageResult.Staged(
                LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name), submitAllowed = true),
            )
        }

        override suspend fun submit(operationId: OperationId): LocalOperationResult {
            submittedOps += operationId
            val action = stagedByOp[operationId]?.action ?: stagedActions.last()
            if (action == LocalAction.ORDER_CREATE && unresolvedFirstOrderCreate && !unresolvedTriggered) {
                unresolvedTriggered = true
                return LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            }
            val ref = if (action == LocalAction.ORDER_CREATE || action == LocalAction.ORDER_REPLACE) {
                LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(1))
            } else {
                LocalRecordReference(LocalRecordKind.SALE, saleId, Revision(1))
            }
            return LocalOperationResult.Recorded(
                operationId = operationId,
                decision = LocalRecordedDecision.APPLIED,
                message = LocalText("Committed", "تم الحفظ"),
                result = LocalRecord(ref, LocalText("Recorded", "مسجل")),
                originalAction = action,
            )
        }

        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
            ackedOps += operationId
            return LocalAcknowledgementResult.Acknowledged(operationId)
        }

        override suspend fun lookup(operationId: OperationId): LocalOperationResult {
            val intent = stagedByOp[operationId]
            if (intent != null && intent.action == LocalAction.ORDER_CREATE) {
                return LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Order recorded", "تم تسجيل الطلب"),
                    result = LocalRecord(LocalRecordReference(LocalRecordKind.ORDER, orderId, Revision(1)), LocalText("Order", "الطلب")),
                    originalAction = LocalAction.ORDER_CREATE,
                )
            }
            return LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        override suspend fun pending(cursor: String?) = LocalPendingResult.Available(emptyList())
    }

    @Test
    fun fastLiveTouchRegisterCompletesAtomicCashSalePrintsReceiptKicksDrawerAndReprints() {
        val peripherals = RecordingPeripherals()
        val workflows = RegisterWorkflowGateway()
        val displayContext = SessionDisplayContext(
            actorId = DomainId("00000000-0000-4000-8000-000000000901"),
            companyId = DomainId("00000000-0000-4000-8000-000000000902"),
            branchId = DomainId("00000000-0000-4000-8000-000000000903"),
            actorName = "Mona",
            companyName = "Ukkera Retail",
            branchName = "Cairo Branch",
            allowedAreas = setOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER),
        )
        val session = object : BranchUiSession {
            override val display = displayContext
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
        val app = UkkeraRuntime(
            AppDependencies(
                branchGateway = gateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                peripherals = peripherals,
            ),
        ).also { runtime = it }
        app.openSignIn(false, app.navigator.token())

        compose.setContent {
            Box(Modifier.size(1200.dp, 820.dp)) {
                UkkeraApp(app)
            }
        }
        compose.onNodeWithText(runBlocking { getString(Copy.ACCOUNT.en) }).performTextInput("mona")
        compose.onNodeWithText(runBlocking { getString(Copy.PASSWORD.en) }).performTextInput("pass1234")
        compose.onNodeWithText(runBlocking { getString(Copy.SIGN_IN.en) }).performClick()
        compose.waitForIdle()

        // 1. Live Fast Register displays directly with product tile
        compose.onNodeWithText("Cashier register").assertIsDisplayed()
        compose.onNodeWithText("Espresso").assertIsDisplayed()

        // 2. Tap product tile -> adds to ticket -> tap Pay Cash
        compose.onNodeWithText("Espresso").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pay Cash").performClick()
        compose.waitForIdle()

        // 3. Payment confirmation dialog shows Master's exact authoritative 85.00 EGP total
        compose.onNodeWithText("Confirm payment").assertIsDisplayed()
        // Dismiss & re-pay reuses active draft order instead of minting duplicate ORDER_CREATE
        compose.onNodeWithText(runBlocking { getString(Copy.CLOSE.en) }).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pay Cash").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Confirm payment").assertIsDisplayed()
        // +50 adds 50 EGP to 85.00 -> 135.00
        compose.onNodeWithText("+50").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Complete sale").performClick()
        compose.waitForIdle()

        // 4. Atomic sale committed, receipt printed + drawer kicked, and Reprint works without drawer kick
        compose.waitUntil(timeoutMillis = 5_000) { peripherals.printed.size == 1 }
        compose.onNodeWithText("Sale completed").assertIsDisplayed()
        assertEquals(listOf(LocalAction.ORDER_CREATE, LocalAction.SALE_FINALIZE), workflows.stagedActions)
        val createIntent = workflows.stagedIntents[0]
        assertEquals(1, createIntent.lines.size)
        val finalizeIntent = workflows.stagedIntents[1]
        assertEquals(3, finalizeIntent.formVersion)
        assertEquals(
            LocalScalarValue.Choice("CASH"),
            finalizeIntent.values.firstOrNull { it.field == LocalField.PAYMENT_METHOD }?.value,
        )
        assertEquals(
            LocalScalarValue.Decimal("135.00"),
            finalizeIntent.values.firstOrNull { it.field == LocalField.TENDERED_AMOUNT }?.value,
        )
        assertEquals(2, workflows.ackedOps.size)
        assertTrue(peripherals.printed[0].kickDrawerOnPrint)
        assertFalse(peripherals.printed[0].isReprint)

        compose.onNodeWithText("Reprint receipt").performClick()
        compose.waitUntil(timeoutMillis = 5_000) { peripherals.printed.size == 2 }
        assertTrue(peripherals.printed[1].isReprint)
        assertEquals(1, peripherals.printed[1].reprintSequence)
        assertFalse(peripherals.printed[1].kickDrawerOnPrint)
    }

    @Test
    fun orderCreateRecoveryEntersPaymentReviewNeverCompletedAndZeroPayableSuppressesDrawerKick() {
        val peripherals = RecordingPeripherals()
        val workflows = RegisterWorkflowGateway(
            payableCanonical = "0.00",
            includePaymentFields = false,
            unresolvedFirstOrderCreate = true,
        )
        val displayContext = SessionDisplayContext(
            actorId = DomainId("00000000-0000-4000-8000-000000000901"),
            companyId = DomainId("00000000-0000-4000-8000-000000000902"),
            branchId = DomainId("00000000-0000-4000-8000-000000000903"),
            actorName = "Mona",
            companyName = "Ukkera Retail",
            branchName = "Cairo Branch",
            allowedAreas = setOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER),
        )
        val session = object : BranchUiSession {
            override val display = displayContext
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
        val app = UkkeraRuntime(
            AppDependencies(
                branchGateway = gateway,
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                peripherals = peripherals,
            ),
        ).also { runtime = it }
        app.openSignIn(false, app.navigator.token())

        compose.setContent {
            Box(Modifier.size(1200.dp, 820.dp)) {
                UkkeraApp(app)
            }
        }
        compose.onNodeWithText(runBlocking { getString(Copy.ACCOUNT.en) }).performTextInput("mona")
        compose.onNodeWithText(runBlocking { getString(Copy.PASSWORD.en) }).performTextInput("pass1234")
        compose.onNodeWithText(runBlocking { getString(Copy.SIGN_IN.en) }).performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Espresso").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pay Cash").performClick()
        compose.waitForIdle()

        // 1. Unresolved ORDER_CREATE enters NeedsRecovery, NEVER Completed
        compose.onNodeWithText("Verify operation outcome").assertIsDisplayed()
        compose.onNodeWithText("Check outcome").performClick()
        compose.waitForIdle()

        // 2. Recovering ORDER_CREATE enters Confirm payment (NOT Sale completed!)
        compose.onNodeWithText("Confirm payment").assertIsDisplayed()
        compose.onNodeWithText("Complete sale").performClick()
        compose.waitForIdle()

        // 3. Zero-payable sale completes without payment fields or cash-drawer kick
        compose.waitUntil(timeoutMillis = 5_000) { peripherals.printed.size == 1 }
        compose.onNodeWithText("Sale completed").assertIsDisplayed()
        val finalizeIntent = workflows.stagedIntents.last()
        assertEquals(LocalAction.SALE_FINALIZE, finalizeIntent.action)
        assertTrue(finalizeIntent.values.none { it.field == LocalField.PAYMENT_METHOD })
        assertFalse(peripherals.printed[0].kickDrawerOnPrint)
        assertEquals(null, peripherals.printed[0].paidText)
    }

    @Test
    fun exactDecimalHelpersPreserveFractionsNormalizeArabicDigitsAndGuardOverflow() {
        // Fractional quantities preserved even when catalog list reports scale = 0
        assertEquals("0.75", addCanonicalDecimals("0.5", "0.25", scale = 0))
        assertEquals("1.5", stepCanonicalDecimal("0.5", +1, scale = 0))
        assertEquals(null, stepCanonicalDecimal("0.5", -1, scale = 0))
        // Arabic-Indic digit normalization
        assertEquals(15050L, parseEgpMinor("١٥٠.٥٠"))
        assertEquals("2.5", parseCanonicalPositiveDecimal("٢.٥"))
        assertEquals("1.75", addCanonicalDecimals("١.٥", "٠.٢٥", scale = 0))
        // Overflow safety (never wraps negative)
        assertEquals(null, parseEgpMinor("99999999999999999999"))
    }
}
