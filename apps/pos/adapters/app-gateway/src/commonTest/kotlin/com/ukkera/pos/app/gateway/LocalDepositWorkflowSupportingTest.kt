package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.*

/**
 * Self-authored supporting tests for #83 / #207 / #209 / #210:
 * container-deposit cashier forms, eligibility gating, refusal rendering, EN/AR labels,
 * and CONTAINER_DEPOSITS branch-report validation & CSV separation from PAID_SALES.
 */
class LocalDepositWorkflowSupportingTest {
    private fun id(n: Int) = DomainId("019ad62c-d830-7000-8000-${n.toString(16).padStart(12, '0')}")
    private val scope = BranchScope(id(1), id(2), id(3))
    private val actor = id(10)
    private val device = id(11)
    private val session = id(12)
    private val cashSession = id(13)
    private val sale = id(20)
    private val portion = id(21)
    private val sku = id(22)
    private val publication = id(23)
    private val liabilityMapping = id(24)
    private val taxCategory = id(25)
    private val depositId = id(30)
    private val refundId = id(31)
    private val evidenceId = id(32)
    private val at = UtcInstant.parseCanonical("2026-11-15T10:00:00Z")
    private val json = Json { encodeDefaults = true }

    private fun egp(minor: Long) = Money(Currency.EGP, minor)

    private fun sampleDeposit(containers: Long = 3L, returned: Long = 1L, revision: Long = 1L): LocalDepositViewV1 =
        LocalDepositViewV1(
            id = depositId,
            revision = Revision(revision),
            saleId = sale,
            portionId = portion,
            skuId = sku,
            publicationId = publication,
            amountPerContainer = egp(500),
            liabilityMappingId = liabilityMapping,
            taxCategoryId = taxCategory,
            containers = containers,
            returned = returned,
            collectorId = actor,
            sessionId = cashSession,
            collect = LocalCashActorEvidenceV1(evidenceId, actor, at),
            collectOperationId = OperationId(id(40).value),
            collectedAt = at,
        )

    private fun sessionView(vararg actions: SecurityAction): LocalSessionView {
        val boot = id(99)
        return LocalSessionView(
            actor, scope, device, session, SessionGeneration(1),
            LocalLoginIdentifier("synthetic-deposit-cashier"),
            ActivatedLocalPolicy(
                scope, actor, Revision(1),
                actions.map { PermissionGrant(Permission(it, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW) },
                LocalSessionPolicy(), ThrottlePolicy(),
            ),
            MonotonicMoment(boot, 1_000), MonotonicMoment(boot, 2_000),
        )
    }

    private fun endpointFor(view: LocalSessionView, readHandler: (ReadRequest) -> ReadReply): LocalMasterClient =
        object : LocalMasterClient {
            override val health: StateFlow<LocalMasterEndpointHealth> get() = error("unused")
            override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(view)
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest) = readHandler(request)
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity) =
                LookupReply.Deferred(identity.operationId, DeferredReason.WRITER_NOT_QUALIFIED)
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest) =
                error("execute not called in this test")
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray,
                explicitDeviceMove: Boolean) = error("unused")
            override suspend fun refresh(credentials: LocalGatewayCredentials) = error("unused")
            override suspend fun logout(credentials: LocalGatewayCredentials) = error("unused")
        }

    private fun journal(): LocalClientIntentJournal = object : LocalClientIntentJournal(LocalClientIdentity(scope, actor, device)) {
        private val entries = linkedMapOf<OperationId, StoredClientIntentV1>()
        override suspend fun find(operationId: OperationId) = JournalRead.Value(entries[operationId])
        override suspend fun pending() = JournalRead.Value(entries.values.filterNot { it.acknowledged })
        override suspend fun stage(intent: StoredClientIntentV1): JournalWrite {
            intent.validate(owner)
            entries[intent.operationId] = intent
            return JournalWrite.DURABLE
        }
        override suspend fun markDispatched(operationId: OperationId) = JournalWrite.DURABLE
        override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun close() = Unit
    }

    private fun gateway(
        view: LocalSessionView,
        commands: Set<CommandKey> = setOf(LocalDepositCodec.COMMAND),
        reads: Set<ReadKey> = setOf(LocalReturnCaseReadCodecV1.QUERY, LocalDepositCodec.QUERY, LocalBranchReportReadCodec.QUERY),
        readHandler: (ReadRequest) -> ReadReply,
    ): LocalEndpointWorkflowGateway = LocalEndpointWorkflowGateway(
        endpointFor(view, readHandler),
        journal(),
        LocalWorkflowCredentialSource {
            LocalWorkflowCredentialLease(LocalGatewayCredentials(session, OpaqueCredential(ByteArray(16)))) { true }
        },
        LocalWorkflowInstallation(commands, reads),
    )

    private fun receiptBytes(): StoredBytes {
        val unit = id(50)
        val result: LocalReturnCaseReadResultV1 = LocalReturnCaseReadResultV1.Receipt(
            sale, Revision(0), listOf(LocalReturnReceiptLineV1(portion, Quantity(unit, 3, 0), Quantity(unit, 3, 0), egp(3_000))), null,
        )
        return StoredBytes(json.encodeToString(LocalReturnCaseReadResultV1.serializer(), result).encodeToByteArray())
    }

    private fun depositPageBytes(page: LocalDepositPageV1): StoredBytes =
        StoredBytes(json.encodeToString(LocalDepositPageV1.serializer(), page).encodeToByteArray())

    @Test
    fun collectAndReturnFormsAppearOnlyWhenCommandInstalledAuthorizedAndEligible(): Unit = runTest {
        val heldDeposit = sampleDeposit(containers = 3L, returned = 1L)
        val fullyReturnedDeposit = sampleDeposit(containers = 3L, returned = 3L, revision = 2L)

        // 1. Authorized cashier with command installed sees DEPOSIT_COLLECT on receipt page and DEPOSIT_RETURN on held deposit
        val authorizedGateway = gateway(
            sessionView(SecurityAction.RETURN_RECEIPT_LOOKUP, SecurityAction.CASH_MOVE, SecurityAction.REFUND_RECORD),
        ) { req ->
            when (req.query) {
                LocalReturnCaseReadCodecV1.QUERY -> ReadReply.Data(receiptBytes(), Revision(5), at)
                LocalDepositCodec.QUERY -> {
                    val page = if (req.payload.copyBytes().decodeToString().contains("\"SALE\""))
                        LocalDepositPageV1.Sale(sale, listOf(heldDeposit), null)
                    else LocalDepositPageV1.Deposit(heldDeposit)
                    ReadReply.Data(depositPageBytes(page), Revision(5), at)
                }
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        val receiptPage = assertIs<LocalReadResult.Available>(
            authorizedGateway.read(LocalWorkflowQuery(LocalWorkflow.RETURNS, reference = LocalRecordReference(LocalRecordKind.SALE, sale))),
        ).page
        val collectForm = receiptPage.forms.singleOrNull { it.action == LocalAction.DEPOSIT_COLLECT }
        assertNotNull(collectForm)
        assertEquals(LocalScalarValue.Identifier(sale), collectForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.SALE_ID }.initialValue)
        assertTrue(receiptPage.records.any { it.reference.kind == LocalRecordKind.DEPOSIT && it.reference.id == depositId && it.selectable })

        val depositPage = assertIs<LocalReadResult.Available>(
            authorizedGateway.read(LocalWorkflowQuery(LocalWorkflow.RETURNS, reference = LocalRecordReference(LocalRecordKind.DEPOSIT, depositId))),
        ).page
        val returnForm = depositPage.forms.singleOrNull { it.action == LocalAction.DEPOSIT_RETURN }
        assertNotNull(returnForm)
        assertEquals(LocalScalarValue.Identifier(depositId), returnForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.DEPOSIT_ID }.initialValue)
        assertEquals(LocalScalarValue.Integer(2L), returnForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.CONTAINERS }.initialValue)

        // 2. Actor without CASH_MOVE / REFUND_RECORD gets no collect/return forms
        val readOnlyGateway = gateway(sessionView(SecurityAction.RETURN_RECEIPT_LOOKUP)) { req ->
            when (req.query) {
                LocalReturnCaseReadCodecV1.QUERY -> ReadReply.Data(receiptBytes(), Revision(5), at)
                LocalDepositCodec.QUERY -> ReadReply.Data(depositPageBytes(LocalDepositPageV1.Deposit(heldDeposit)), Revision(5), at)
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        val readOnlyReceipt = assertIs<LocalReadResult.Available>(
            readOnlyGateway.read(LocalWorkflowQuery(LocalWorkflow.RETURNS, reference = LocalRecordReference(LocalRecordKind.SALE, sale))),
        ).page
        assertTrue(readOnlyReceipt.forms.none { it.action == LocalAction.DEPOSIT_COLLECT })
        val readOnlyDeposit = assertIs<LocalReadResult.Available>(
            readOnlyGateway.read(LocalWorkflowQuery(LocalWorkflow.RETURNS, reference = LocalRecordReference(LocalRecordKind.DEPOSIT, depositId))),
        ).page
        assertTrue(readOnlyDeposit.forms.none { it.action == LocalAction.DEPOSIT_RETURN })

        // 3. Command not installed -> no collect/return forms even with permissions
        val uninstalledGateway = gateway(
            sessionView(SecurityAction.RETURN_RECEIPT_LOOKUP, SecurityAction.CASH_MOVE, SecurityAction.REFUND_RECORD),
            commands = emptySet(),
        ) { req ->
            when (req.query) {
                LocalReturnCaseReadCodecV1.QUERY -> ReadReply.Data(receiptBytes(), Revision(5), at)
                LocalDepositCodec.QUERY -> ReadReply.Data(depositPageBytes(LocalDepositPageV1.Deposit(heldDeposit)), Revision(5), at)
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        assertTrue(assertIs<LocalReadResult.Available>(
            uninstalledGateway.read(LocalWorkflowQuery(LocalWorkflow.RETURNS, reference = LocalRecordReference(LocalRecordKind.DEPOSIT, depositId))),
        ).page.forms.isEmpty())

        // 4. Fully returned deposit (remaining == 0) -> no DEPOSIT_RETURN form
        val exhaustedGateway = gateway(
            sessionView(SecurityAction.RETURN_RECEIPT_LOOKUP, SecurityAction.REFUND_RECORD),
        ) {
            ReadReply.Data(depositPageBytes(LocalDepositPageV1.Deposit(fullyReturnedDeposit)), Revision(6), at)
        }
        assertTrue(assertIs<LocalReadResult.Available>(
            exhaustedGateway.read(LocalWorkflowQuery(LocalWorkflow.RETURNS, reference = LocalRecordReference(LocalRecordKind.DEPOSIT, depositId))),
        ).page.forms.isEmpty())
    }

    @Test
    fun stageValidatesAndEncodesCollectAndReturnRequestsAndLabelsAreBilingual(): Unit = runTest {
        val gw = gateway(sessionView(SecurityAction.CASH_MOVE, SecurityAction.REFUND_RECORD)) {
            ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
        }
        val collectOp = OperationId(id(60).value)
        val collectIntent = LocalCommandIntent(collectOp, LocalAction.DEPOSIT_COLLECT, 1, null, listOf(
            LocalScalarInput(LocalField.DEPOSIT_ID, LocalScalarValue.Identifier(depositId)),
            LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(sale)),
            LocalScalarInput(LocalField.PORTION_ID, LocalScalarValue.Identifier(portion)),
            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashSession)),
            LocalScalarInput(LocalField.EXPECTED_SESSION_REVISION, LocalScalarValue.Integer(0L)),
            LocalScalarInput(LocalField.CONTAINERS, LocalScalarValue.Integer(3L)),
            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(evidenceId)),
            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(at.canonicalString())),
        ))
        val stagedCollect = assertIs<LocalStageResult.Staged>(gw.stage(collectIntent))
        assertEquals(LocalAction.DEPOSIT_COLLECT, stagedCollect.operation.action)
        assertTrue(stagedCollect.operation.label.english.isNotBlank() && stagedCollect.operation.label.arabic.isNotBlank())
        assertTrue(stagedCollect.operation.summary.isNotEmpty())

        val invalidContainers = LocalCommandIntent(OperationId(id(61).value), LocalAction.DEPOSIT_COLLECT, 1, null,
            collectIntent.values.map { if (it.field == LocalField.CONTAINERS) LocalScalarInput(LocalField.CONTAINERS, LocalScalarValue.Integer(0L)) else it })
        val freshGw1 = gateway(sessionView(SecurityAction.CASH_MOVE, SecurityAction.REFUND_RECORD)) {
            ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
        }
        val notStaged = assertIs<LocalStageResult.NotStaged>(freshGw1.stage(invalidContainers))
        assertEquals(LocalServiceProblem.INVALID_INPUT, notStaged.problem)
        assertEquals(LocalField.CONTAINERS, notStaged.field)

        val refundOp = OperationId(id(62).value)
        val refundIntent = LocalCommandIntent(refundOp, LocalAction.DEPOSIT_RETURN, 1, null, listOf(
            LocalScalarInput(LocalField.DEPOSIT_ID, LocalScalarValue.Identifier(depositId)),
            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0L)),
            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashSession)),
            LocalScalarInput(LocalField.EXPECTED_SESSION_REVISION, LocalScalarValue.Integer(1L)),
            LocalScalarInput(LocalField.RETURN_ID, LocalScalarValue.Identifier(refundId)),
            LocalScalarInput(LocalField.CONTAINERS, LocalScalarValue.Integer(2L)),
            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(evidenceId)),
            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(at.canonicalString())),
        ))
        val freshGw2 = gateway(sessionView(SecurityAction.CASH_MOVE, SecurityAction.REFUND_RECORD)) {
            ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
        }
        val stagedRefund = assertIs<LocalStageResult.Staged>(freshGw2.stage(refundIntent))
        assertEquals(LocalAction.DEPOSIT_RETURN, stagedRefund.operation.action)
        assertTrue(stagedRefund.operation.label.english.isNotBlank() && stagedRefund.operation.label.arabic.isNotBlank())

        // Bilingual action & field labels
        for (action in listOf(LocalAction.DEPOSIT_COLLECT, LocalAction.DEPOSIT_RETURN)) {
            val label = actionLabel(action)
            assertTrue(label.english.isNotBlank() && label.arabic.isNotBlank() && !label.english.startsWith("Unsupported"))
        }
        for (field in listOf(LocalField.DEPOSIT_ID, LocalField.CONTAINERS)) {
            val label = fieldLabel(field)
            assertTrue(label.english.isNotBlank() && label.arabic.isNotBlank() && !label.english.startsWith("Field:"))
        }
    }

    @Test
    fun allDepositRefusalsAndAppliedResultsRenderWithEnglishAndArabicMessages() {
        val collectReq = LocalDepositRequestV1.Collect(depositId, sale, portion, cashSession, Revision(0), 3L, LocalCashEvidenceV1(evidenceId, at))
        val op = OperationId(id(70).value)
        val payload = LocalDepositCodec.encode(collectReq)
        val digest = semanticDigest(scope, actor, LocalDepositCodec.COMMAND, payload)
        val entry = StoredClientIntentV1(
            owner = LocalClientIdentity(scope, actor, device),
            operationId = op,
            action = LocalAction.DEPOSIT_COLLECT.name,
            formVersion = 1,
            inputDigest = digest,
            commandName = LocalDepositCodec.COMMAND.name,
            commandVersion = LocalDepositCodec.COMMAND.version,
            payloadHex = payload.copyBytes().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') },
            semanticSha256 = digest,
            label = JournalTextV1("Collect", "تحصيل"),
            summary = emptyList(),
            phase = LocalPendingPhase.STAGED.name,
        )

        // Applied collect
        val recordedResult = LocalDepositResultV1.Recorded(sampleDeposit(containers = 3L, returned = 0L, revision = 0L), Revision(1))
        val appliedBytes = StoredBytes(json.encodeToString(LocalDepositResultV1.serializer(), recordedResult).encodeToByteArray())
        val appliedReply = MutationReply.Recorded(op, actor, true, "committed", appliedBytes, Revision(1), JournalSequence(1), at, false)
        val renderedApplied = renderRecorded(entry, appliedReply)
        assertEquals(LocalRecordedDecision.APPLIED, renderedApplied.decision)
        assertTrue(renderedApplied.message.english.contains("15.00 EGP"))
        assertTrue(renderedApplied.message.arabic.isNotBlank())
        assertEquals(LocalRecordKind.DEPOSIT, renderedApplied.result?.reference?.kind)

        // Every refusal reason renders distinctly in EN and AR
        for (reason in LocalDepositRefusalV1.entries) {
            val refusedBytes = StoredBytes(json.encodeToString(LocalDepositResultV1.serializer(), LocalDepositResultV1.Refused(reason)).encodeToByteArray())
            val refusedReply = MutationReply.Recorded(op, actor, false, "sales.deposit.refused", refusedBytes, Revision(1), JournalSequence(2), at, false)
            val rendered = renderRecorded(entry, refusedReply)
            assertEquals(LocalRecordedDecision.REJECTED, rendered.decision)
            assertTrue(rendered.message.english.contains("Refused:"), "Missing English refusal for $reason")
            assertTrue(rendered.message.arabic.contains("رُفض:"), "Missing Arabic refusal for $reason")
        }
    }

    @Test
    fun containerDepositsReportSectionValidatesAndSeparatesLiabilityFromSales(): Unit = runTest {
        val heldRow = LocalBranchReportRowV1(
            id = depositId,
            revision = Revision(0),
            relatedDocumentId = sale,
            cashSessionId = cashSession,
            status = "HELD",
            pendingCount = 3,
            amounts = listOf(
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_COLLECTED, egp(1_500)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_REFUNDED, egp(0)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_OUTSTANDING, egp(1_500)),
            ),
        )
        val partialRow = heldRow.copy(
            revision = Revision(1),
            status = "PARTIALLY_RETURNED",
            pendingCount = 2,
            amounts = listOf(
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_COLLECTED, egp(1_500)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_REFUNDED, egp(500)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_OUTSTANDING, egp(1_000)),
            ),
        )
        val returnedRow = heldRow.copy(
            revision = Revision(2),
            status = "FULLY_RETURNED",
            pendingCount = 0,
            amounts = listOf(
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_COLLECTED, egp(1_500)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_REFUNDED, egp(1_500)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_OUTSTANDING, egp(0)),
            ),
        )

        validateBranchReportRows(LocalBranchReportSectionV1.CONTAINER_DEPOSITS, listOf(heldRow, partialRow, returnedRow), at)

        // Deposit metrics cannot appear in PAID_SALES and sales metrics cannot appear in CONTAINER_DEPOSITS
        assertFailsWith<GatewayFailure> {
            validateBranchReportRows(LocalBranchReportSectionV1.PAID_SALES, listOf(heldRow.copy(status = "PAID_DOCUMENT")), at)
        }
        assertFailsWith<GatewayFailure> {
            validateBranchReportRows(
                LocalBranchReportSectionV1.CONTAINER_DEPOSITS,
                listOf(heldRow.copy(amounts = listOf(LocalBranchReportAmountV1(LocalBranchReportMetricV1.PAID_DOCUMENT_TOTAL, egp(1_500))))),
                at,
            )
        }
        // Broken arithmetic rejected
        assertFailsWith<GatewayFailure> {
            validateBranchReportRows(
                LocalBranchReportSectionV1.CONTAINER_DEPOSITS,
                listOf(partialRow.copy(amounts = listOf(
                    LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_COLLECTED, egp(1_500)),
                    LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_REFUNDED, egp(500)),
                    LocalBranchReportAmountV1(LocalBranchReportMetricV1.DEPOSIT_OUTSTANDING, egp(999)),
                ))),
                at,
            )
        }

        // Gateway read maps CONTAINER_DEPOSITS with bilingual labels
        val pageV1: LocalBranchReportResultV1 = LocalBranchReportResultV1.Page(
            LocalBranchReportSectionV1.CONTAINER_DEPOSITS, LocalBranchReportDeliveryV1.VIEW, null, listOf(partialRow), null,
        )
        val gw = gateway(sessionView(SecurityAction.BRANCH_REPORT)) {
            ReadReply.Data(StoredBytes(json.encodeToString(LocalBranchReportResultV1.serializer(), pageV1).encodeToByteArray()), Revision(9), at)
        }
        val rendered = assertIs<LocalReadResult.Available>(
            gw.read(LocalWorkflowQuery(LocalWorkflow.REPORTS, branchReport = LocalBranchReportQuery(LocalBranchReportSection.CONTAINER_DEPOSITS))),
        ).page.branchReport
        assertNotNull(rendered)
        assertEquals(LocalBranchReportSection.CONTAINER_DEPOSITS, rendered.section)
        val doc = rendered.documents.single()
        assertEquals(2, doc.pendingCount)
        assertEquals(3, doc.amounts.size)
        assertTrue(doc.status.english.isNotBlank() && doc.status.arabic.isNotBlank())
        assertTrue(doc.amounts.all { it.label.english.isNotBlank() && it.label.arabic.isNotBlank() })

        // Export CSV encodes CONTAINER_DEPOSITS cleanly under current-local-documents-page/v1
        val exportPage = LocalBranchReportResultV1.Page(
            LocalBranchReportSectionV1.CONTAINER_DEPOSITS, LocalBranchReportDeliveryV1.EXPORT, null, listOf(partialRow), null,
        )
        val csv = LocalBranchReportCsv.encodePage(exportPage, Revision(9), at).decodeToString()
        assertTrue("CONTAINER_DEPOSITS" in csv)
        assertTrue("DEPOSIT_COLLECTED" in csv && "DEPOSIT_REFUNDED" in csv && "DEPOSIT_OUTSTANDING" in csv)
    }
}
