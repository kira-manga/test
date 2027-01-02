package com.ukkera.pos.app.ui

import com.ukkera.pos.app.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class Wave15CashCustodianAndQuickShiftTest {

    private fun sampleOpenForm(
        drawers: List<LocalReferenceChoice>,
        currency: Currency = Currency.EGP,
    ): LocalActionForm = LocalActionForm(
        action = LocalAction.CASH_OPEN,
        version = 1,
        title = LocalText("Open cash shift", "فتح وردية نقدية"),
        fields = listOf(
            LocalFormField.Scalar(LocalField.SESSION_ID, LocalText("Session ID", "معرف الجلسة"), LocalInputKind.IDENTIFIER),
            LocalFormField.Scalar(
                LocalField.DRAWER_ID,
                LocalText("Drawer", "الدرج"),
                LocalInputKind.REFERENCE,
                references = drawers,
            ),
            LocalFormField.Scalar(
                LocalField.EXPECTED_CUSTODIAN_REVISION,
                LocalText("Custodian revision", "مراجعة العهدة"),
                LocalInputKind.INTEGER,
                initialValue = LocalScalarValue.Integer(0L),
                readOnly = true,
            ),
            LocalFormField.Scalar(LocalField.BUSINESS_DATE, LocalText("Date", "التاريخ"), LocalInputKind.DATE),
            LocalFormField.Scalar(LocalField.SOURCE_ID, LocalText("Source ID", "معرف المصدر"), LocalInputKind.IDENTIFIER),
            LocalFormField.Scalar(
                LocalField.OPENING_FLOAT,
                LocalText("Opening float", "النقدية الافتتاحية"),
                LocalInputKind.DECIMAL,
                help = LocalText("Amount in ${currency.name}", "المبلغ بعملة ${currency.name}"),
            ),
            LocalFormField.Scalar(LocalField.EVIDENCE_ID, LocalText("Evidence ID", "معرف الإثبات"), LocalInputKind.IDENTIFIER),
            LocalFormField.Scalar(LocalField.OCCURRED_AT, LocalText("Occurred at", "وقت التنفيذ"), LocalInputKind.TEXT),
        ),
    )

    private fun configureForm(action: LocalAction): LocalActionForm = LocalActionForm(
        action = action,
        version = 1,
        title = LocalText(action.name, action.name),
        fields = emptyList(),
    )

    @Test
    fun classifyCashShiftReadinessCoversAllFiveStatesAndCurrencies() {
        val actorId = DomainId.random()
        val drawerId = DomainId.random()
        val sessionId = DomainId.random()
        val drawerChoice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.DRAWER, drawerId, Revision(0)),
            label = LocalText("Main Counter", "Main Counter"),
        )

        // 1. OpenSession
        val openPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(1)), LocalText("Your cash", "عهدتك")),
                LocalRecord(LocalRecordReference(LocalRecordKind.CASH_SESSION, sessionId, Revision(0)), LocalText("Shift", "وردية"), LocalText("OPEN", "OPEN")),
            ),
            forms = emptyList(),
        )
        val openState = assertIs<CashShiftReadiness.OpenSession>(classifyCashShiftReadiness(openPage, Currency.EGP))
        assertEquals(sessionId, openState.sessionId)
        assertEquals("OPEN", openState.status)

        // 2. ReadyToOpen with KWD (3 decimal currency)
        val readyPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(0)), LocalText("Your cash", "عهدتك")),
                LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, drawerId, Revision(0)), LocalText("Main Counter", "Main Counter")),
            ),
            forms = listOf(sampleOpenForm(listOf(drawerChoice), Currency.KWD)),
        )
        val readyState = assertIs<CashShiftReadiness.ReadyToOpen>(classifyCashShiftReadiness(readyPage, Currency.EGP))
        assertEquals(Currency.KWD, readyState.currency)
        assertEquals(drawerId, readyState.defaultDrawer.reference.id)
        assertEquals("0.000", formatMoneyCanonical(0L, readyState.currency))

        // 3. NeedsCustodianSetup (admin vs regular cashier)
        val unconfiguredAdminPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, revision = null), LocalText("Not set up", "غير مهيأة")),
            ),
            forms = listOf(configureForm(LocalAction.CUSTODIAN_CONFIGURE), configureForm(LocalAction.DRAWER_CONFIGURE)),
        )
        val needsCustodianAdmin = assertIs<CashShiftReadiness.NeedsCustodianSetup>(
            classifyCashShiftReadiness(unconfiguredAdminPage, Currency.SAR),
        )
        assertTrue(needsCustodianAdmin.canConfigure)

        val unconfiguredCashierPage = unconfiguredAdminPage.copy(forms = emptyList())
        val needsCustodianCashier = assertIs<CashShiftReadiness.NeedsCustodianSetup>(
            classifyCashShiftReadiness(unconfiguredCashierPage, Currency.SAR),
        )
        assertEquals(false, needsCustodianCashier.canConfigure)

        // 4. NeedsDrawerSetup
        val noDrawersPage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(0)), LocalText("Your cash", "عهدتك")),
            ),
            forms = listOf(configureForm(LocalAction.DRAWER_CONFIGURE)),
        )
        val needsDrawer = assertIs<CashShiftReadiness.NeedsDrawerSetup>(
            classifyCashShiftReadiness(noDrawersPage, Currency.EGP),
        )
        assertTrue(needsDrawer.canConfigure)

        // 5. Unavailable
        val emptyPage = LocalWorkflowPage(LocalWorkflow.CASH, emptyList(), emptyList())
        assertIs<CashShiftReadiness.Unavailable>(classifyCashShiftReadiness(emptyPage, Currency.EGP))
    }

    @Test
    fun ensureCashCustodianConfiguredUiHandlesAlreadyConfiguredAndZeroPendingOps(): Unit = runBlocking {
        val actorId = DomainId.random()
        val existingDrawerId = DomainId.random()
        val pendingOps = mutableSetOf<OperationId>()
        val stagedActions = mutableListOf<LocalAction>()
        val acknowledgedOps = mutableListOf<OperationId>()

        val fakeGateway = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CASH,
                        records = listOf(
                            LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(0)), LocalText("Your cash", "عهدتك")),
                            LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, existingDrawerId, Revision(0)), LocalText("Main Counter", "Main Counter")),
                        ),
                        forms = listOf(configureForm(LocalAction.CUSTODIAN_CONFIGURE), configureForm(LocalAction.DRAWER_CONFIGURE)),
                    ),
                )

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedActions += intent.action
                pendingOps += intent.operationId
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.REJECTED,
                    message = LocalText("Recorded cash rejection: DUPLICATE_SOURCE_ALLOCATION", "رفض نقدي مسجل: DUPLICATE_SOURCE_ALLOCATION"),
                    result = null,
                    replayed = false,
                )

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                pendingOps.remove(operationId)
                acknowledgedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(emptyList(), null)

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        val outcome = ensureCashCustodianConfiguredUi(
            workflows = fakeGateway,
            actorId = actorId,
            ensureDefaultDrawer = true,
        )
        assertEquals(UiCashCustodianStatus.ALREADY_CONFIGURED, outcome.custodianStatus)
        assertEquals(UiCashCustodianStatus.ALREADY_CONFIGURED, outcome.drawerStatus)
        assertEquals(emptyList(), stagedActions, "Wave 18 P0-4 pre-check must skip CUSTODIAN_CONFIGURE when actorId is already configured on page")
        assertTrue(acknowledgedOps.isEmpty(), "No operation should be staged or acknowledged when pre-check confirms ready")
        assertTrue(pendingOps.isEmpty(), "Zero pending operations must remain")
    }

    @Test
    fun ensureCashCustodianConfiguredUiFallsBackGracefullyOnDuplicateSourceAllocation(): Unit = runBlocking {
        val actorId = DomainId.random()
        val existingDrawerId = DomainId.random()
        val pendingOps = mutableSetOf<OperationId>()
        val stagedActions = mutableListOf<LocalAction>()
        val acknowledgedOps = mutableListOf<OperationId>()

        val fakeGateway = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CASH,
                        records = listOf(
                            // actorId is intentionally NOT present in page.records so pre-check cannot skip stage
                            LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, existingDrawerId, Revision(0)), LocalText("Main Counter", "Main Counter")),
                        ),
                        forms = listOf(configureForm(LocalAction.CUSTODIAN_CONFIGURE), configureForm(LocalAction.DRAWER_CONFIGURE)),
                    ),
                )

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedActions += intent.action
                pendingOps += intent.operationId
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.REJECTED,
                    message = LocalText("Recorded cash rejection: DUPLICATE_SOURCE_ALLOCATION", "رفض نقدي مسجل: DUPLICATE_SOURCE_ALLOCATION"),
                    result = null,
                    replayed = false,
                )

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                pendingOps.remove(operationId)
                acknowledgedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(emptyList(), null)

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        val outcome = ensureCashCustodianConfiguredUi(
            workflows = fakeGateway,
            actorId = actorId,
            ensureDefaultDrawer = true,
        )
        assertEquals(UiCashCustodianStatus.ALREADY_CONFIGURED, outcome.custodianStatus)
        assertEquals(UiCashCustodianStatus.ALREADY_CONFIGURED, outcome.drawerStatus)
        assertEquals(listOf(LocalAction.CUSTODIAN_CONFIGURE), stagedActions)
        assertEquals(1, acknowledgedOps.size)
        assertTrue(pendingOps.isEmpty(), "Zero pending operations must remain after DUPLICATE_SOURCE_ALLOCATION fallback")
    }

    @Test
    fun classifyCashShiftReadinessReturnsAllDrawersInUseAndForceCreateDrawerCreatesCounter2(): Unit = runBlocking {
        val actorId = DomainId.random()
        val existingDrawerId = DomainId.random()
        val allInUsePage = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, actorId, Revision(0)), LocalText("Your cash", "عهدتك")),
                LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, existingDrawerId, Revision(0)), LocalText("Main Counter", "الكاشير الرئيسي")),
            ),
            forms = listOf(
                sampleOpenForm(drawers = emptyList(), currency = Currency.EGP),
                configureForm(LocalAction.CUSTODIAN_CONFIGURE),
                configureForm(LocalAction.DRAWER_CONFIGURE),
            ),
        )

        val readiness = assertIs<CashShiftReadiness.AllDrawersInUse>(
            classifyCashShiftReadiness(allInUsePage, Currency.EGP),
        )
        assertTrue(readiness.canConfigure)
        assertEquals(1, readiness.existingDrawerCount)
        assertEquals("Counter 2", readiness.suggestedDrawerLabel)

        val pendingOps = mutableSetOf<OperationId>()
        val stagedIntents = mutableListOf<LocalCommandIntent>()
        val acknowledgedOps = mutableListOf<OperationId>()
        val fakeGateway = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(allInUsePage)

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedIntents += intent
                pendingOps += intent.operationId
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText(intent.action.name, intent.action.name)),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Drawer configured", "تم إعداد الدرج"),
                    result = null,
                    replayed = false,
                )

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                pendingOps.remove(operationId)
                acknowledgedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(emptyList(), null)

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        val outcome = ensureCashCustodianConfiguredUi(
            workflows = fakeGateway,
            actorId = actorId,
            ensureDefaultDrawer = true,
            defaultDrawerLabel = readiness.suggestedDrawerLabel,
            forceCreateDrawer = true,
        )
        assertEquals(UiCashCustodianStatus.ALREADY_CONFIGURED, outcome.custodianStatus)
        assertEquals(UiCashCustodianStatus.CONFIGURED, outcome.drawerStatus)
        assertEquals(listOf(LocalAction.DRAWER_CONFIGURE), stagedIntents.map { it.action })
        val drawerLabel = assertIs<LocalScalarValue.Text>(
            stagedIntents.single().values.first { it.field == LocalField.LABEL }.value,
        )
        assertEquals("Counter 2", drawerLabel.value)
        assertEquals(1, acknowledgedOps.size)
        assertTrue(pendingOps.isEmpty(), "Zero pending operations must remain after creating Counter 2")
    }

    @Test
    fun ensureCashCustodianConfiguredUiSkipsCleanlyWhenDenied(): Unit = runBlocking {
        val actorId = DomainId.random()
        val deniedGateway = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Unavailable(LocalServiceProblem.DENIED)
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                error("stage must not be called when read is DENIED")
            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                error("submit must not be called when read is DENIED")
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                error("ack must not be called")
            override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(emptyList(), null)
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.DENIED)
        }

        val outcome = ensureCashCustodianConfiguredUi(deniedGateway, actorId, ensureDefaultDrawer = true)
        assertEquals(UiCashCustodianStatus.UNAUTHORIZED, outcome.custodianStatus)
        assertEquals(UiCashCustodianStatus.UNAUTHORIZED, outcome.drawerStatus)
    }

    @Test
    fun executeQuickOpenCashShiftAutoFillsDateTimestampIdsAndAcknowledges(): Unit = runBlocking {
        val drawerId = DomainId.random()
        val drawerChoice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.DRAWER, drawerId, Revision(0)),
            label = LocalText("Main Counter", "Main Counter"),
        )
        val openForm = sampleOpenForm(listOf(drawerChoice), Currency.SAR)
        var capturedIntent: LocalCommandIntent? = null
        val pendingOps = mutableSetOf<OperationId>()

        val fakeGateway = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                capturedIntent = intent
                pendingOps += intent.operationId
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText("Open", "فتح")),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Opened", "تم الفتح"),
                    result = null,
                    replayed = false,
                )

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                pendingOps.remove(operationId)
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }

            override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(emptyList(), null)
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        val result = executeQuickOpenCashShift(
            workflows = fakeGateway,
            openForm = openForm,
            drawer = drawerChoice,
            openingFloatMinor = 0L,
            currency = Currency.SAR,
        )
        assertIs<QuickOpenCashShiftResult.Opened>(result)
        assertTrue(pendingOps.isEmpty(), "Quick open shift must acknowledge cleanly")
        val intent = capturedIntent ?: error("Expected staged CASH_OPEN intent")
        assertEquals(LocalAction.CASH_OPEN, intent.action)
        val byField = intent.values.associateBy { it.field }
        val dateVal = assertIs<LocalScalarValue.Date>(byField[LocalField.BUSINESS_DATE]?.value)
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(dateVal.iso))
        val floatVal = assertIs<LocalScalarValue.Decimal>(byField[LocalField.OPENING_FLOAT]?.value)
        assertEquals("0.00", floatVal.canonical)
        assertIs<LocalScalarValue.Text>(byField[LocalField.OCCURRED_AT]?.value)
        assertIs<LocalScalarValue.Identifier>(byField[LocalField.SESSION_ID]?.value)
        assertIs<LocalScalarValue.Identifier>(byField[LocalField.SOURCE_ID]?.value)
        assertIs<LocalScalarValue.Identifier>(byField[LocalField.EVIDENCE_ID]?.value)
    }

    @Test
    fun classifyOrderRejectionReasonMapsSourceRequiredToCashHandlingRequired() {
        assertEquals(
            PosRegisterErrorReason.ORDER_CASH_HANDLING_REQUIRED,
            classifyOrderRejectionReason(
                LocalText(
                    "Cash handling is not set up for your account yet. Ask a Manager or Owner to enable Cash Handling in Staff & Devices.",
                    "لم يتم إعداد التعامل النقدي لحسابك بعد.",
                ),
                PosRegisterErrorReason.ORDER_CREATE_REJECTED,
            ),
        )
        assertEquals(
            PosRegisterErrorReason.ORDER_CASH_HANDLING_REQUIRED,
            classifyOrderRejectionReason(
                LocalText("Recorded refusal; required capability is unavailable: SOURCE_REQUIRED", "رفض مسجل"),
                PosRegisterErrorReason.ORDER_CREATE_REJECTED,
            ),
        )
    }
}
