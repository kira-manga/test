package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadFailure
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.LocalBranchReportAmountV1
import com.ukkera.pos.sales.store.LocalBranchReportDeliveryV1
import com.ukkera.pos.sales.store.LocalBranchReportMetricV1
import com.ukkera.pos.sales.store.LocalBranchReportQueryV1
import com.ukkera.pos.sales.store.LocalBranchReportReadCodec
import com.ukkera.pos.sales.store.LocalBranchReportResultV1
import com.ukkera.pos.sales.store.LocalBranchReportRowV1
import com.ukkera.pos.sales.store.LocalBranchReportSectionV1
import com.ukkera.pos.sales.store.LocalBranchSummaryCodec
import com.ukkera.pos.sales.store.LocalBranchSummaryV1
import com.ukkera.pos.sales.store.LocalReturnCompletionStatusV1
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LocalExceptionsWorkflowTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = false }
    private val scope = BranchScope(
        DomainId("11000000-0000-4000-8000-000000000001"),
        DomainId("11000000-0000-4000-8000-000000000002"),
        DomainId("11000000-0000-4000-8000-000000000003"),
    )
    private val actorId = DomainId("11000000-0000-4000-8000-000000000004")
    private val deviceId = DomainId("11000000-0000-4000-8000-000000000005")
    private val sessionId = DomainId("11000000-0000-4000-8000-000000000006")
    private val connectionId = DomainId("11000000-0000-4000-8000-000000000007")
    private val cashSessionId = DomainId("22000000-0000-4000-8000-000000000001")
    private val collectionId = DomainId("22000000-0000-4000-8000-000000000002")
    private val orderId = DomainId("22000000-0000-4000-8000-000000000003")
    private val observedAt = UtcInstant.parseCanonical("2026-12-16T12:00:00Z")
    private val egpZero = Money(Currency.EGP, 0L)

    private fun buildAccess(
        isCurrent: () -> Boolean = { true },
        installedReads: Set<ReadKey> = setOf(
            LocalBranchSummaryCodec.QUERY,
            LocalBranchReportReadCodec.QUERY,
        ),
        reader: suspend (ReadRequest) -> ReadReply,
    ): GatewayAccess {
        val endpoint = object : LocalMasterClient {
            override val health = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
                error("Unused in exceptions read test")
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
                error("Unused in exceptions read test")
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply = reader(request)
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray,
                explicitDeviceMove: Boolean): LocalAuthenticationResult = error("Unused")
            override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult = error("Unused")
            override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult = error("Unused")
            override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = error("Unused")
        }
        val lease = LocalWorkflowCredentialLease(
            LocalGatewayCredentials(connectionId, OpaqueCredential("test-bearer-token-0001".encodeToByteArray())),
            isCurrent,
        )
        val view = LocalSessionView(
            actorId = actorId,
            scope = scope,
            deviceId = deviceId,
            sessionId = sessionId,
            generation = SessionGeneration(1),
            login = LocalLoginIdentifier("supervisor"),
            policy = ActivatedLocalPolicy(
                scope = scope,
                actorId = actorId,
                revision = Revision(1),
                grants = emptyList(),
                sessionPolicy = LocalSessionPolicy(maximumConcurrentSessions = 2),
                throttlePolicy = ThrottlePolicy(),
            ),
            accessExpiresAt = MonotonicMoment(deviceId, 1_000_000L),
            workExpiresAt = MonotonicMoment(deviceId, 2_000_000L),
        )
        val installation = LocalWorkflowInstallation(
            commands = emptySet(),
            reads = installedReads,
        )
        return GatewayAccess(endpoint, lease, view, installation)
    }

    private fun summaryBytes(): StoredBytes {
        val summary = LocalBranchSummaryV1(
            branchId = scope.branchId,
            currency = Currency.EGP,
            observedAt = observedAt,
            truncated = false,
            paidSaleCount = 4,
            paidSalesBeforeDiscount = Money(Currency.EGP, 50_000L),
            paidSalesAdvertisedDiscount = egpZero,
            paidSalesTotal = Money(Currency.EGP, 50_000L),
            paidSalesItemNet = Money(Currency.EGP, 43_860L),
            paidSalesItemTax = Money(Currency.EGP, 6_140L),
            paidSalesChargeNet = egpZero,
            paidSalesChargeTax = egpZero,
            acceptedReturnCount = 0,
            acceptedReturnAmount = egpZero,
            actualRefunds = egpZero,
            refundDue = Money(Currency.EGP, 2_500L),
            cashRefunds = egpZero,
            externalRefunds = egpZero,
            cashSessionCount = 2,
            openCashSessionCount = 1,
            closedCashSessionCount = 1,
            totalExpectedCash = Money(Currency.EGP, 25_000L),
            totalClosingVariance = Money(Currency.EGP, -1_500L),
            totalSafeDrops = egpZero,
            safeTransferCount = 1,
            pendingSafeTransferCount = 1,
            totalSafeTransferAmount = Money(Currency.EGP, 10_000L),
            containerDepositCount = 0,
            containerDepositCollected = egpZero,
            containerDepositRefunded = egpZero,
            containerDepositOutstanding = egpZero,
            collectionCount = 1,
            collectionsLockedPayable = Money(Currency.EGP, 12_000L),
            collectionsActualCollected = Money(Currency.EGP, 7_000L),
            collectionsRemainingPayable = Money(Currency.EGP, 5_000L),
            unresolvedCollectionAttempts = 1,
            wholePeriod = true,
        )
        return StoredBytes(json.encodeToString(LocalBranchSummaryV1.serializer(), summary).encodeToByteArray())
    }

    private fun reportReply(page: LocalBranchReportResultV1.Page): ReadReply.Data =
        ReadReply.Data(
            StoredBytes(json.encodeToString(LocalBranchReportResultV1.serializer(), page).encodeToByteArray()),
            Revision(9),
            observedAt,
        )

    private fun fullCashRow(): LocalBranchReportRowV1 = LocalBranchReportRowV1(
        id = cashSessionId,
        revision = Revision(3),
        status = "SUBMITTED_CLOSED",
        businessDate = BusinessDate.parseCanonical("2026-12-16"),
        pendingCount = 0,
        amounts = listOf(
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.OPENING_FLOAT, Money(Currency.EGP, 10_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.CASH_RECEIVED, Money(Currency.EGP, 15_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.CHANGE_GIVEN, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.CASH_REFUNDS, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.PAY_INS, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.PAY_OUTS, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.SAFE_DROPS, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.EXPECTED_CASH, Money(Currency.EGP, 25_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.RESERVED_CASH_OUT, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.EXTERNAL_COLLECTIONS, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.EXTERNAL_REFUNDS, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.CLOSING_EXPECTED, Money(Currency.EGP, 25_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.ACTUAL_COUNT, Money(Currency.EGP, 23_500L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.VARIANCE, Money(Currency.EGP, -1_500L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.RETAINED_FLOAT, Money(Currency.EGP, 10_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.ACTUAL_SAFE_DELIVERY, Money(Currency.EGP, 13_500L)),
        ),
    )

    private fun unresolvedCollectionRow(): LocalBranchReportRowV1 = LocalBranchReportRowV1(
        id = collectionId,
        revision = Revision(2),
        relatedDocumentId = orderId,
        status = "OUTCOME_UNKNOWN",
        pendingCount = 1,
        amounts = listOf(
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.LOCKED_PAYABLE, Money(Currency.EGP, 12_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.ACTUAL_COLLECTIONS, Money(Currency.EGP, 7_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.REMAINING_COLLECTION, Money(Currency.EGP, 5_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.CASH_COLLECTIONS, Money(Currency.EGP, 7_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.EXTERNAL_COLLECTIONS, egpZero),
        ),
    )

    @Test
    fun exceptionsWorkflowSurfacesVariancesAndUnresolvedCollectionsWithoutNotImplemented(): Unit = runBlocking {
        val access = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                LocalBranchReportReadCodec.QUERY -> {
                    val q = json.decodeFromString(LocalBranchReportQueryV1.serializer(), request.payload.bytes().decodeToString())
                    val rows = when (q.section) {
                        LocalBranchReportSectionV1.CASH_SESSIONS -> listOf(fullCashRow())
                        LocalBranchReportSectionV1.COLLECTIONS -> listOf(unresolvedCollectionRow())
                        else -> emptyList()
                    }
                    reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, rows, null, q.profile))
                }
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }

        val page = readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS))
        assertEquals(LocalWorkflow.EXCEPTIONS, page.workflow)
        assertTrue(page.records.all { it.reference.kind == LocalRecordKind.EXCEPTION })
        assertTrue(page.records.any { it.title.english == "Branch exceptions overview" })
        assertTrue(page.records.any { it.reference.id == cashSessionId && it.title.english == "Cash session exception" })
        assertTrue(page.records.any { it.reference.id == collectionId && it.title.english == "Unresolved retail collection" })
        assertNotNull(page.notice)

        // Category filter "cash" keeps overview + cash variance, omits unresolved retail collection
        val cashOnly = readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, search = "cash"))
        assertTrue(cashOnly.records.any { it.reference.id == cashSessionId })
        assertFalse(cashOnly.records.any { it.reference.id == collectionId })

        // Category filter "payments" keeps overview + unresolved collection, omits cash variance
        val paymentsOnly = readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, search = "payments"))
        assertTrue(paymentsOnly.records.any { it.reference.id == collectionId })
        assertFalse(paymentsOnly.records.any { it.reference.id == cashSessionId })
    }

    @Test
    fun partialDenialDisclosesRestrictedSourcesInsteadOfZero(): Unit = runBlocking {
        val access = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                else -> ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
            }
        }
        val page = readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS))
        assertEquals(1, page.records.size)
        val notice = assertNotNull(page.notice)
        assertTrue(notice.english.contains("Not authorized for:"))
        assertTrue(notice.english.contains("never treated as zero"))
    }

    @Test
    fun totalDenialFailsClosedWithDenied(): Unit = runBlocking {
        val access = buildAccess { ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED) }
        val failure = assertFailsWith<GatewayFailure> {
            readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS))
        }
        assertEquals(LocalServiceProblem.DENIED, failure.problem)
    }

    @Test
    fun endedSessionPropagatesImmediately(): Unit = runBlocking {
        var alive = true
        val access = buildAccess(isCurrent = { alive }) {
            alive = false
            ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
        }
        val failure = assertFailsWith<GatewayFailure> {
            readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS))
        }
        assertEquals(LocalServiceProblem.SESSION_ENDED, failure.problem)
    }

    @Test
    fun zeroInstalledSourcesFailsClosedWithNotImplemented(): Unit = runBlocking {
        val access = buildAccess(installedReads = emptySet()) { ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY) }
        val failure = assertFailsWith<GatewayFailure> {
            readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS))
        }
        assertEquals(LocalServiceProblem.NOT_IMPLEMENTED, failure.problem)
    }

    @Test
    fun storageUncertainFailsClosedImmediatelyWithoutDowngradingToUnavailable(): Unit = runBlocking {
        val access = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                else -> ReadReply.Unavailable(ReadFailure.STORAGE_UNCERTAIN)
            }
        }
        val failure = assertFailsWith<GatewayFailure> {
            readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS))
        }
        assertEquals(LocalServiceProblem.STORAGE_UNCERTAIN, failure.problem)
    }

    @Test
    fun paginationRejectsUnsortedAndNonAdvancingPages(): Unit = runBlocking {
        val rowA = LocalBranchReportRowV1(
            id = DomainId("33000000-0000-4000-8000-000000000002"),
            revision = Revision(1),
            status = "OUTCOME_UNKNOWN",
            pendingCount = 1,
            amounts = unresolvedCollectionRow().amounts,
        )
        val rowB = LocalBranchReportRowV1(
            id = DomainId("33000000-0000-4000-8000-000000000001"),
            revision = Revision(1),
            status = "OUTCOME_UNKNOWN",
            pendingCount = 1,
            amounts = unresolvedCollectionRow().amounts,
        )
        val unsortedAccess = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                LocalBranchReportReadCodec.QUERY -> {
                    val q = json.decodeFromString(LocalBranchReportQueryV1.serializer(), request.payload.bytes().decodeToString())
                    val rows = if (q.section == LocalBranchReportSectionV1.COLLECTIONS) listOf(rowA, rowB) else emptyList()
                    reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, rows, null, q.profile))
                }
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        val page = readLocalWorkflow(unsortedAccess, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, search = "payments"))
        assertFalse(page.records.any { it.reference.id == rowA.id || it.reference.id == rowB.id })
        assertTrue(assertNotNull(page.notice).english.contains("Temporarily unavailable:"))

        // Forged nextAfter that does not match the last row ID on the page must also be rejected
        val forgedNextAfterAccess = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                LocalBranchReportReadCodec.QUERY -> {
                    val q = json.decodeFromString(LocalBranchReportQueryV1.serializer(), request.payload.bytes().decodeToString())
                    if (q.section == LocalBranchReportSectionV1.COLLECTIONS) {
                        val forgedCursor = DomainId("33000000-0000-4000-8000-000000000099")
                        reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, listOf(rowB), forgedCursor, q.profile))
                    } else {
                        reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, emptyList(), null, q.profile))
                    }
                }
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        val forgedPage = readLocalWorkflow(forgedNextAfterAccess, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, search = "payments"))
        assertFalse(forgedPage.records.any { it.reference.id == rowB.id })
        assertTrue(assertNotNull(forgedPage.notice).english.contains("Temporarily unavailable:"))

        // Multi-page non-advancing cursor (page 2 row <= after cursor) must also be rejected
        val nonAdvancingAccess = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                LocalBranchReportReadCodec.QUERY -> {
                    val q = json.decodeFromString(LocalBranchReportQueryV1.serializer(), request.payload.bytes().decodeToString())
                    if (q.section == LocalBranchReportSectionV1.COLLECTIONS) {
                        if (q.after == null) {
                            reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, null, listOf(rowB), rowB.id, q.profile))
                        } else {
                            // Repeats rowB which is <= q.after (non-advancing)
                            reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, listOf(rowB), null, q.profile))
                        }
                    } else {
                        reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, emptyList(), null, q.profile))
                    }
                }
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        val nonAdvancingPage = readLocalWorkflow(nonAdvancingAccess, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, search = "payments"))
        assertFalse(nonAdvancingPage.records.any { it.reference.id == rowB.id })
        assertTrue(assertNotNull(nonAdvancingPage.notice).english.contains("Temporarily unavailable:"))
    }

    @Test
    fun acceptedReturnWithSettledRefundAndPendingStockDispositionIsSurfaced(): Unit = runBlocking {
        val pendingReturnId = DomainId("44000000-0000-4000-8000-000000000001")
        val completedReturnId = DomainId("44000000-0000-4000-8000-000000000003")
        val saleId = DomainId("44000000-0000-4000-8000-000000000002")
        val returnAmounts = listOf(
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.ACCEPTED_RETURN_AMOUNT, Money(Currency.EGP, 5_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.ACTUAL_REFUNDS, Money(Currency.EGP, 5_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.REFUND_DUE, egpZero),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.CASH_REFUNDS, Money(Currency.EGP, 5_000L)),
            LocalBranchReportAmountV1(LocalBranchReportMetricV1.EXTERNAL_REFUNDS, egpZero),
        )
        val settledButStockPending = LocalBranchReportRowV1(
            id = pendingReturnId,
            revision = Revision(4),
            relatedDocumentId = saleId,
            status = "SETTLED",
            pendingCount = 0,
            amounts = returnAmounts,
            stockDispositionStatus = "PENDING",
            completionStatus = LocalReturnCompletionStatusV1.REFUND_SETTLED_STOCK_PENDING.name,
        )
        val fullyCompletedReturn = LocalBranchReportRowV1(
            id = completedReturnId,
            revision = Revision(5),
            relatedDocumentId = saleId,
            status = "SETTLED",
            pendingCount = 0,
            amounts = returnAmounts,
            stockDispositionStatus = "POSTED",
            completionStatus = LocalReturnCompletionStatusV1.COMPLETE.name,
        )
        val access = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                LocalBranchReportReadCodec.QUERY -> {
                    val q = json.decodeFromString(LocalBranchReportQueryV1.serializer(), request.payload.bytes().decodeToString())
                    val rows = if (q.section == LocalBranchReportSectionV1.ACCEPTED_RETURNS) {
                        listOf(settledButStockPending, fullyCompletedReturn)
                    } else emptyList()
                    reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, rows, null, q.profile))
                }
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        val page = readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, search = "payments"))
        assertTrue(page.records.any { it.reference.id == pendingReturnId && it.title.english == "Open return refund / disposition" })
        assertFalse(
            page.records.any { it.reference.id == completedReturnId },
            "Fully COMPLETE accepted return must NOT be surfaced as an open exception",
        )
    }

    @Test
    fun freeTextSearchReferenceFilterAndCancellationPropagation(): Unit = runBlocking {
        val access = buildAccess { request ->
            when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                LocalBranchReportReadCodec.QUERY -> {
                    val q = json.decodeFromString(LocalBranchReportQueryV1.serializer(), request.payload.bytes().decodeToString())
                    val rows = when (q.section) {
                        LocalBranchReportSectionV1.CASH_SESSIONS -> listOf(fullCashRow())
                        LocalBranchReportSectionV1.COLLECTIONS -> listOf(unresolvedCollectionRow())
                        else -> emptyList()
                    }
                    reportReply(LocalBranchReportResultV1.Page(q.section, q.delivery, q.after, rows, null, q.profile))
                }
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
        }
        val byText = readLocalWorkflow(access, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, search = collectionId.value.takeLast(12)))
        assertEquals(listOf(collectionId), byText.records.map { it.reference.id })

        val byRef = readLocalWorkflow(
            access,
            LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS, reference = LocalRecordReference(LocalRecordKind.EXCEPTION, cashSessionId)),
        )
        assertEquals(listOf(cashSessionId), byRef.records.map { it.reference.id })

        val cancellingAccess = buildAccess { throw CancellationException("cancelled") }
        assertFailsWith<CancellationException> {
            readLocalWorkflow(cancellingAccess, LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS))
        }
    }

    @Test
    fun endpointGatewayWithReadViewsPreservesPartialDenialDisclosureWithoutSnapshotFailure(): Unit = runBlocking {
        val sessionView = buildAccess { error("unused") }.view
        var snapshotCalls = 0
        val endpoint = object : LocalMasterClient, LocalMasterChangesClient {
            override val health = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply = error("unused")
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply = error("unused")
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply = when (request.query) {
                LocalBranchSummaryCodec.QUERY -> ReadReply.Data(summaryBytes(), Revision(9), observedAt)
                else -> ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
            }
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray,
                explicitDeviceMove: Boolean): LocalAuthenticationResult = error("unused")
            override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult = error("unused")
            override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
                LocalSessionViewResult.Current(sessionView)
            override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = error("unused")
            override suspend fun snapshot(
                credentials: LocalGatewayCredentials,
                profile: LocalMasterRpcWorkflowProfile,
                selection: ReadRequest,
                expectedCut: LocalMasterChangeCursorV1?,
            ): LocalMasterChangesReplyV1 {
                snapshotCalls++
                error("EXCEPTIONS must bypass readViews snapshot batching")
            }
            override suspend fun pull(
                credentials: LocalGatewayCredentials,
                profile: LocalMasterRpcWorkflowProfile,
                selection: ReadRequest,
                cursor: LocalMasterChangeCursorV1,
            ): LocalMasterChangesReplyV1 {
                snapshotCalls++
                error("EXCEPTIONS must bypass readViews pull")
            }
        }
        val identity = LocalClientIdentity(scope, actorId, deviceId)
        val journal = object : LocalClientIntentJournal(identity) {
            override val readViews: LocalClientReadViewStore = object : LocalClientReadViewStore(identity) {
                private var stored: StoredClientReadViewBatchV1? = null
                override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = JournalRead.Value(stored)
                override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
                    stored = batch
                    return JournalWrite.DURABLE
                }
                override suspend fun close() {}
            }
            override suspend fun find(operationId: OperationId): JournalRead<StoredClientIntentV1?> = JournalRead.Value(null)
            override suspend fun pending(): JournalRead<List<StoredClientIntentV1>> = JournalRead.Value(emptyList())
            override suspend fun stage(intent: StoredClientIntentV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun markDispatched(operationId: OperationId): JournalWrite = JournalWrite.DURABLE
            override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun close() {}
        }
        val gateway = LocalEndpointWorkflowGateway(
            endpoint = endpoint,
            journal = journal,
            credentials = LocalWorkflowCredentialSource {
                LocalWorkflowCredentialLease(
                    LocalGatewayCredentials(connectionId, OpaqueCredential("test-bearer-token-0001".encodeToByteArray())),
                ) { true }
            },
            installed = LocalWorkflowInstallation.remoteBusiness(),
        )

        val result = assertIs<LocalReadResult.Available>(gateway.read(LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS)))
        assertEquals(0, snapshotCalls)
        assertEquals(1, result.page.records.size)
        val notice = assertNotNull(result.page.notice)
        assertTrue(notice.english.contains("Not authorized for:"))
        assertTrue(notice.english.contains("never treated as zero"))

        // readUpdates() must also bypass readViews snapshot/pull completely
        val updates = gateway.readUpdates(LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS)).toList()
        assertEquals(0, snapshotCalls)
        assertTrue(updates.isEmpty())
    }
}
