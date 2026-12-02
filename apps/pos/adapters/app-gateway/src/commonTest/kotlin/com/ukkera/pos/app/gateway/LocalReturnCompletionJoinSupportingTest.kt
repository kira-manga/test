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
 * Supporting gateway & validation tests for #85 (#214 / #215):
 * verifies joined stock-disposition + original-tender refund completion states,
 * strict rejection of mismatched completion/stock claims, and backward compatibility
 * for legacy payloads without joined completion metadata.
 */
class LocalReturnCompletionJoinSupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun op(n: Int) = OperationId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun egp(minor: Long) = Money(Currency.EGP, minor)
    private val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
    private val each = id(1)
    private val sale = id(2)
    private val caseId = id(3)
    private val returnId = id(4)
    private val portion = id(5)
    private val paymentId = id(6)
    private val attemptId = id(7)
    private val cashSession = id(8)
    private val actor = id(9)
    private val scope = BranchScope(id(10), id(11), id(12))

    private fun qty(n: Long) = Quantity(each, n, 0)

    private fun acceptedView(
        refundedMinor: Long,
        attemptStatus: String?,
        stockStatus: LocalReturnStockStatusV1?,
        stockPosted: Long?,
        stockRemaining: Long?,
        completion: LocalReturnCompletionStatusV1?,
    ): LocalAcceptedReturnViewV1 {
        val total = 10_000L
        val due = total - refundedMinor
        val status = when {
            attemptStatus == "AWAITING_ATTESTATION" || attemptStatus == "OUTCOME_UNKNOWN" -> "OUTCOME_UNKNOWN"
            due == 0L -> "SETTLED"
            refundedMinor > 0L -> "PART_REFUNDED"
            else -> "DUE"
        }
        val attempts = if (attemptStatus == null) emptyList() else listOf(
            LocalRefundAttemptViewV1(
                attemptId = attemptId,
                originalPaymentId = paymentId,
                status = attemptStatus,
                tender = LocalTenderViewV1("CASH"),
                amount = egp(if (attemptStatus == "ATTESTED_PAID") refundedMinor else due),
                ownAttempt = true,
                intentOperationId = op(20),
                activeRecordingOperationId = if (attemptStatus == "AWAITING_ATTESTATION" || attemptStatus == "OUTCOME_UNKNOWN") op(21) else null,
                completedRecordingOperationId = if (attemptStatus == "ATTESTED_PAID") op(22) else null,
                cashSessionId = cashSession,
                cashSessionRevision = Revision(1),
                activeRecordingProtocolVersion = if (attemptStatus == "AWAITING_ATTESTATION" || attemptStatus == "OUTCOME_UNKNOWN") 3 else null,
            ),
        )
        return LocalAcceptedReturnViewV1(
            returnId = returnId,
            saleId = sale,
            claimId = caseId,
            portionId = portion,
            quantity = qty(2),
            revision = Revision(1),
            requestedDisposition = "INSPECTED_SELLABLE",
            originalPayable = egp(total),
            refunded = egp(refundedMinor),
            due = egp(due),
            status = status,
            obligations = listOf(LocalRefundObligationViewV1(paymentId, LocalTenderViewV1("CASH"), egp(total))),
            attempts = attempts,
            stockDispositionStatus = stockStatus,
            stockPostedQuantity = stockPosted?.let(::qty),
            stockRemainingQuantity = stockRemaining?.let(::qty),
            completionStatus = completion,
        )
    }

    @Test
    fun requireAcceptedRefundValidatesAllFourJoinedCompletionStatesAndRejectsMismatches() {
        // Legacy payload with omitted optional fields remains valid.
        requireAcceptedRefund(acceptedView(0, null, null, null, null, null))

        // Valid joined states.
        requireAcceptedRefund(acceptedView(0, null, LocalReturnStockStatusV1.PENDING, 0, 2, LocalReturnCompletionStatusV1.PENDING_STOCK_AND_REFUND))
        requireAcceptedRefund(acceptedView(0, null, LocalReturnStockStatusV1.POSTED, 2, 0, LocalReturnCompletionStatusV1.STOCK_POSTED_REFUND_PENDING))
        requireAcceptedRefund(acceptedView(10_000, "ATTESTED_PAID", LocalReturnStockStatusV1.PENDING, 0, 2, LocalReturnCompletionStatusV1.REFUND_SETTLED_STOCK_PENDING))
        requireAcceptedRefund(acceptedView(10_000, "ATTESTED_PAID", LocalReturnStockStatusV1.PARTIALLY_POSTED, 1, 1, LocalReturnCompletionStatusV1.REFUND_SETTLED_STOCK_PENDING))
        requireAcceptedRefund(acceptedView(10_000, "ATTESTED_PAID", LocalReturnStockStatusV1.POSTED, 2, 0, LocalReturnCompletionStatusV1.COMPLETE))
        // Unknown refund attempt + posted stock must NOT be COMPLETE.
        requireAcceptedRefund(acceptedView(0, "OUTCOME_UNKNOWN", LocalReturnStockStatusV1.POSTED, 2, 0, LocalReturnCompletionStatusV1.STOCK_POSTED_REFUND_PENDING))

        // Forged COMPLETE while stock is pending or partially posted must fail.
        assertFailsWith<IllegalArgumentException> {
            requireAcceptedRefund(acceptedView(10_000, "ATTESTED_PAID", LocalReturnStockStatusV1.PENDING, 0, 2, LocalReturnCompletionStatusV1.COMPLETE))
        }
        assertFailsWith<IllegalArgumentException> {
            requireAcceptedRefund(acceptedView(10_000, "ATTESTED_PAID", LocalReturnStockStatusV1.PARTIALLY_POSTED, 1, 1, LocalReturnCompletionStatusV1.COMPLETE))
        }
        // Forged COMPLETE while refund is due or unknown must fail.
        assertFailsWith<IllegalArgumentException> {
            requireAcceptedRefund(acceptedView(0, null, LocalReturnStockStatusV1.POSTED, 2, 0, LocalReturnCompletionStatusV1.COMPLETE))
        }
        assertFailsWith<IllegalArgumentException> {
            requireAcceptedRefund(acceptedView(0, "OUTCOME_UNKNOWN", LocalReturnStockStatusV1.POSTED, 2, 0, LocalReturnCompletionStatusV1.COMPLETE))
        }
        // Non-conserving stock quantities must fail.
        assertFailsWith<IllegalArgumentException> {
            requireAcceptedRefund(acceptedView(10_000, "ATTESTED_PAID", LocalReturnStockStatusV1.POSTED, 1, 0, LocalReturnCompletionStatusV1.COMPLETE))
        }
    }

    @Test
    fun branchReportRowValidationEnforcesJoinedReturnCompletionConsistency() {
        fun returnRow(
            status: String,
            refunded: Long,
            due: Long,
            pendingCount: Int,
            stockStatus: String?,
            completion: String?,
        ) = LocalBranchReportRowV1(
            id = returnId,
            revision = Revision(1),
            relatedDocumentId = sale,
            status = status,
            pendingCount = pendingCount,
            amounts = listOf(
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.ACCEPTED_RETURN_AMOUNT, egp(10_000)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.ACTUAL_REFUNDS, egp(refunded)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.REFUND_DUE, egp(due)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.CASH_REFUNDS, egp(refunded)),
                LocalBranchReportAmountV1(LocalBranchReportMetricV1.EXTERNAL_REFUNDS, egp(0)),
            ),
            stockDispositionStatus = stockStatus,
            completionStatus = completion,
        )

        // Legacy row without completion fields stays accepted.
        validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("DUE", 0, 10_000, 0, null, null)), at)
        // Valid joined rows.
        validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("DUE", 0, 10_000, 0, "POSTED", "STOCK_POSTED_REFUND_PENDING")), at)
        validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("SETTLED", 10_000, 0, 0, "PENDING", "REFUND_SETTLED_STOCK_PENDING")), at)
        validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("SETTLED", 10_000, 0, 0, "POSTED", "COMPLETE")), at)
        validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("OUTCOME_UNKNOWN", 0, 10_000, 1, "POSTED", "STOCK_POSTED_REFUND_PENDING")), at)

        // Mismatched completion claims are rejected.
        assertFailsWith<GatewayFailure> {
            validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("SETTLED", 10_000, 0, 0, "PENDING", "COMPLETE")), at)
        }
        assertFailsWith<GatewayFailure> {
            validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("DUE", 0, 10_000, 0, "POSTED", "COMPLETE")), at)
        }
        assertFailsWith<GatewayFailure> {
            validateBranchReportRows(LocalBranchReportSectionV1.ACCEPTED_RETURNS, listOf(returnRow("OUTCOME_UNKNOWN", 0, 10_000, 1, "POSTED", "COMPLETE")), at)
        }
    }

    @Test
    fun returnCaseFinanceRendersBilingualStockAndCompletionStatus() = runTest {
        val summary = LocalReturnCaseSummaryV1(
            caseId = caseId,
            revision = Revision(3),
            stage = LocalReturnCaseStageV1.ACCEPTED_DISPOSITION_PENDING,
            recordedAt = at,
            saleId = sale,
            portionId = portion,
            decisionOperationId = op(15),
            ordinaryAssessment = LocalReturnOrdinaryAssessmentV1.ELIGIBLE,
            route = "ORDINARY_REFUND",
            remedyDueAt = at,
            acceptedReturnId = returnId,
        )
        val receiptEventId = id(32)
        val decision = LocalReturnCaseDecisionViewV1(
            operationId = op(15),
            outcome = LocalReturnOrdinaryAssessmentV1.ELIGIBLE,
            reasonCode = "return.ordinary.within_window",
            route = "ORDINARY_REFUND",
            policyId = id(33),
            policyRevision = Revision(1),
            salePromiseCaptureId = id(34),
            applicableRightsIds = listOf(id(35)),
            customerReceiptIds = listOf(receiptEventId),
            customerReceivedAt = at,
            receiptTimeZoneId = "Africa/Cairo",
            remedyDueAt = at,
            ordinaryTiming = LocalReturnOrdinaryTimingV1.observe(
                categoryCode = "SYNTHETIC",
                originalCommercialDays = 14,
                applicableReceiptWindowDays = 14,
                receiptEventId = receiptEventId,
                receivedAt = at,
                receiptTimeZoneId = "Africa/Cairo",
                submissionOperationId = op(14),
                submittedAt = at,
            ),
            ordinaryInspection = LocalReturnOrdinaryInspectionV1(
                condition = LocalReturnInspectionConditionV1.UNCHANGED,
                evidence = LocalCashEvidenceV1(id(36), at),
                reportedOccurredAt = at.canonicalString(),
            ),
        )
        val caseView = LocalReturnCaseViewV1(
            summary = summary,
            originalOperationId = op(14),
            facts = LocalReturnCaseFactsV1(
                LocalReturnClaimFactsV1(sale, portion, qty(2), null, at, "synthetic.return", LocalCashEvidenceV1(id(30), at)),
                "UNCHANGED",
                LocalReturnRequestedRemedyV1.REFUND,
                "Africa/Cairo",
                LocalReturnClaimReasonV1.CHANGE_OF_MIND,
            ),
            binding = LocalReturnCaseReceiptBindingV1(sale, portion, qty(2), LocalCashEvidenceV1(id(31), at)),
            qualifiedClaimRevision = Revision(1),
            decision = decision,
            eventCount = 4,
        )
        val completeView = acceptedView(10_000, "ATTESTED_PAID", LocalReturnStockStatusV1.POSTED, 2, 0, LocalReturnCompletionStatusV1.COMPLETE)
        val boot = id(99)
        val device = id(40)
        val sessionId = id(41)
        val json = Json { encodeDefaults = true }
        val sessionView = LocalSessionView(
            actor, scope, device, sessionId, SessionGeneration(1),
            LocalLoginIdentifier("cashier.one"),
            ActivatedLocalPolicy(
                scope, actor, Revision(1),
                listOf(SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_RECEIPT_LOOKUP, SecurityAction.REFUND_RECORD)
                    .map { PermissionGrant(Permission(it, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW) },
                LocalSessionPolicy(), ThrottlePolicy(),
            ),
            MonotonicMoment(boot, 1_000), MonotonicMoment(boot, 2_000),
        )
        val endpoint = object : LocalMasterClient {
            override val health: StateFlow<LocalMasterEndpointHealth> get() = error("unused")
            override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(sessionView)
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply = when (request.query) {
                LocalReturnCaseReadCodecV1.QUERY -> ReadReply.Data(
                    StoredBytes(json.encodeToString(LocalReturnCaseReadResultV1.serializer(), LocalReturnCaseReadResultV1.Case(caseView)).encodeToByteArray()),
                    Revision(10),
                    at,
                )
                LocalReturnReadCodec.QUERY -> ReadReply.Data(
                    StoredBytes(json.encodeToString(LocalReturnReadResultV1.serializer(), LocalReturnReadResultV1.AcceptedReturns(listOf(completeView), null)).encodeToByteArray()),
                    Revision(10),
                    at,
                )
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity) =
                LookupReply.Deferred(identity.operationId, DeferredReason.WRITER_NOT_QUALIFIED)
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest) = error("unused")
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) = error("unused")
            override suspend fun refresh(credentials: LocalGatewayCredentials) = error("unused")
            override suspend fun logout(credentials: LocalGatewayCredentials) = error("unused")
        }
        val access = GatewayAccess(
            endpoint = endpoint,
            lease = LocalWorkflowCredentialLease(LocalGatewayCredentials(sessionId, OpaqueCredential(ByteArray(16)))) { true },
            view = sessionView,
            installed = LocalWorkflowInstallation(emptySet(), setOf(LocalReturnCaseReadCodecV1.QUERY, LocalReturnReadCodec.QUERY)),
        )
        val page = returnCaseFinance(access, LocalWorkflowQuery(LocalWorkflow.RETURNS, reference = LocalRecordReference(LocalRecordKind.RETURN_FINANCE, returnId, parentId = caseId)), caseId, returnId)
        val finance = page.records.single { it.reference.kind == LocalRecordKind.RETURN_FINANCE }
        val labels = finance.values.associate { it.label.english to it.value }
        assertEquals("Stock disposition fully posted", labels["Inspected stock disposition status"]?.english)
        assertEquals("Complete — inspected stock disposition posted and refund settled", labels["Return completion status (stock + refund)"]?.english)
        assertTrue(labels["Return completion status (stock + refund)"]!!.arabic.contains("مكتمل"))
    }
}
