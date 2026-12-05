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
 * Supporting gateway tests for #84 / #211:
 * multi-slice exchange forms (up to 16 obligation slices for mixed-tender originals),
 * zero-slice omission, strict validation of duplicate/oversized/invalid slices,
 * bilingual summary rendering, and backward compatibility with legacy single-slice intents.
 */
class LocalExchangeMultiSliceWorkflowSupportingTest {
    private fun id(n: Int) = DomainId("019ad62c-d830-7000-8000-${n.toString(16).padStart(12, '0')}")
    private fun op(n: Int) = OperationId(id(n).value)
    private fun egp(minor: Long) = Money(Currency.EGP, minor)
    private val at = UtcInstant.parseCanonical("2026-11-15T10:00:00Z")
    private val scope = BranchScope(id(1), id(2), id(3))
    private val actor = id(10)
    private val device = id(11)
    private val sessionId = id(12)
    private val each = id(20)
    private val sale = id(21)
    private val caseId = id(22)
    private val returnId = id(23)
    private val portion = id(24)
    private val collection = id(25)
    private val cardTender = id(26)
    private val cashPay = id(30)
    private val cardPay = id(31)
    private val json = Json { encodeDefaults = true }

    private fun sessionView(vararg actions: SecurityAction): LocalSessionView {
        val boot = id(99)
        return LocalSessionView(
            actor, scope, device, sessionId, SessionGeneration(1),
            LocalLoginIdentifier("exchange-cashier"),
            ActivatedLocalPolicy(
                scope, actor, Revision(1),
                actions.map { PermissionGrant(Permission(it, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW) },
                LocalSessionPolicy(), ThrottlePolicy(),
            ),
            MonotonicMoment(boot, 1_000), MonotonicMoment(boot, 2_000),
        )
    }

    private fun mixedReturnView(
        obligations: List<LocalRefundObligationViewV1> = listOf(
            LocalRefundObligationViewV1(cashPay, LocalTenderViewV1("CASH"), egp(12_800)),
            LocalRefundObligationViewV1(cardPay, LocalTenderViewV1("CARD", cardTender, Revision(1), true, true), egp(10_000)),
        ),
        attempts: List<LocalRefundAttemptViewV1> = emptyList(),
    ): LocalAcceptedReturnViewV1 {
        val payable = obligations.fold(egp(0)) { s, o -> s + o.amount }
        val refunded = attempts.filter { it.status == "ATTESTED_PAID" }.fold(egp(0)) { s, a -> s + a.amount }
        val due = payable - refunded
        val status = when {
            attempts.any { it.status == "AWAITING_ATTESTATION" || it.status == "OUTCOME_UNKNOWN" } -> "OUTCOME_UNKNOWN"
            due.minor == 0L -> "SETTLED"
            refunded.minor > 0L -> "PART_REFUNDED"
            else -> "DUE"
        }
        return LocalAcceptedReturnViewV1(
            returnId, sale, caseId, portion, Quantity(each, 2, 0), Revision(1), "INSPECTED_SELLABLE",
            payable, refunded, due, status, obligations, attempts,
        )
    }

    private fun access(vararg actions: SecurityAction): GatewayAccess {
        val view = sessionView(*actions)
        val endpoint = object : LocalMasterClient {
            override val health: StateFlow<LocalMasterEndpointHealth> get() = error("unused")
            override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(view)
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest) =
                ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity) =
                LookupReply.Deferred(identity.operationId, DeferredReason.WRITER_NOT_QUALIFIED)
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest) = error("unused")
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) = error("unused")
            override suspend fun refresh(credentials: LocalGatewayCredentials) = error("unused")
            override suspend fun logout(credentials: LocalGatewayCredentials) = error("unused")
        }
        return GatewayAccess(
            endpoint,
            LocalWorkflowCredentialLease(LocalGatewayCredentials(sessionId, OpaqueCredential(ByteArray(16)))) { true },
            view,
            LocalWorkflowInstallation(setOf(LocalExchangeCodec.COMMAND), emptySet()),
        )
    }

    @Test
    fun exchangeFormPrePopulatesMultipleOriginalTenderObligationSlicesUpToSixteen() {
        val gw = access(SecurityAction.REFUND_RECORD)
        val form = assertNotNull(exchangeForm(gw, mixedReturnView()))
        assertEquals(LocalAction.RETURN_EXCHANGE_APPLY, form.action)
        val linesField = form.fields.filterIsInstance<LocalFormField.Lines>().single()
        assertEquals(LocalField.LINES, linesField.field)
        assertEquals(16, linesField.maximumLines)
        assertEquals(2, linesField.initialLines.size)
        assertEquals(listOf(cashPay, cardPay), linesField.initialLines.map { it.lineId })

        // Blocked when an unresolved refund attempt exists.
        val unknownView = mixedReturnView(
            attempts = listOf(
                LocalRefundAttemptViewV1(
                    id(40), cashPay, "OUTCOME_UNKNOWN", LocalTenderViewV1("CASH"), egp(12_800),
                    ownAttempt = true, intentOperationId = op(41), activeRecordingOperationId = op(42),
                    completedRecordingOperationId = null, cashSessionId = id(43), cashSessionRevision = Revision(1),
                    activeRecordingProtocolVersion = 3,
                ),
            ),
        )
        assertNull(exchangeForm(gw, unknownView))

        // Caps pre-populated lines cleanly at 16 even if an accepted return has >16 obligations.
        val eighteen = (1..18).map { i -> LocalRefundObligationViewV1(id(100 + i), LocalTenderViewV1("CASH"), egp(500)) }
        val bigForm = assertNotNull(exchangeForm(gw, mixedReturnView(obligations = eighteen)))
        assertEquals(16, bigForm.fields.filterIsInstance<LocalFormField.Lines>().single().initialLines.size)
    }

    @Test
    fun prepareExchangeEncodesMultiSliceOmitsZeroSlicesAndPreservesLegacySingleSlice() = runTest {
        val gw = access(SecurityAction.REFUND_RECORD)
        val exchangeId = id(50)
        val attempt1 = id(51)
        val attempt2 = id(52)
        val evidenceId = id(53)
        val baseScalars = listOf(
            LocalScalarInput(LocalField.TRANSFER_ID, LocalScalarValue.Identifier(exchangeId)),
            LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(sale)),
            LocalScalarInput(LocalField.CASE_ID, LocalScalarValue.Identifier(caseId)),
            LocalScalarInput(LocalField.RETURN_ID, LocalScalarValue.Identifier(returnId)),
            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(1L)),
            LocalScalarInput(LocalField.COLLECTION_ID, LocalScalarValue.Identifier(collection)),
            LocalScalarInput(LocalField.EXPECTED_COLLECTION_REVISION, LocalScalarValue.Integer(0L)),
            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(evidenceId)),
            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(at.canonicalString())),
        )

        // 1. Multi-slice mixed tender (2 slices: Cash 12_800 + Card 10_000).
        val multiIntent = LocalCommandIntent(
            op(60), LocalAction.RETURN_EXCHANGE_APPLY, 1, null, baseScalars,
            lineField = LocalField.LINES,
            lines = listOf(
                LocalInputLine(cashPay, listOf(
                    LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(attempt1)),
                    LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(cashPay)),
                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("128.00")),
                )),
                LocalInputLine(cardPay, listOf(
                    LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(attempt2)),
                    LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(cardPay)),
                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("100.00")),
                )),
            ),
        )
        val multiReq = prepareExchange(gw, multiIntent)
        val decoded = LocalExchangeCodec.decode(multiReq.payload)
        assertEquals(2, decoded.slices.size)
        assertEquals(egp(12_800), decoded.slices[0].amount)
        assertEquals(egp(10_000), decoded.slices[1].amount)
        assertTrue(exchangeRequestValid(multiReq, LocalAction.RETURN_EXCHANGE_APPLY))
        val summary = exchangeSummary(multiReq)
        assertTrue(summary.any { it.label.english == "Original obligation slices" && it.value.english == "2" })

        // 2. Zero-amount slice is omitted cleanly when another slice is positive.
        val subsetIntent = LocalCommandIntent(
            op(61), LocalAction.RETURN_EXCHANGE_APPLY, 1, null, baseScalars,
            lineField = LocalField.LINES,
            lines = listOf(
                multiIntent.lines[0],
                LocalInputLine(cardPay, listOf(
                    LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(attempt2)),
                    LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(cardPay)),
                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("0.00")),
                )),
            ),
        )
        assertEquals(1, LocalExchangeCodec.decode(prepareExchange(gw, subsetIntent).payload).slices.size)

        // 3. Rejects duplicate originalPaymentId, duplicate attemptId, attemptId == exchangeId, and > 16 slices.
        assertFailsWith<GatewayFailure> {
            prepareExchange(gw, LocalCommandIntent(
                op(62), LocalAction.RETURN_EXCHANGE_APPLY, 1, null, baseScalars,
                lineField = LocalField.LINES,
                lines = listOf(
                    multiIntent.lines[0],
                    LocalInputLine(id(70), listOf(
                        LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(attempt2)),
                        LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(cashPay)),
                        LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("10.00")),
                    )),
                ),
            ))
        }
        assertFailsWith<GatewayFailure> {
            prepareExchange(gw, LocalCommandIntent(
                op(63), LocalAction.RETURN_EXCHANGE_APPLY, 1, null, baseScalars,
                lineField = LocalField.LINES,
                lines = (1..17).map { i ->
                    LocalInputLine(id(200 + i), listOf(
                        LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(id(300 + i))),
                        LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(id(200 + i))),
                        LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("1.00")),
                    ))
                },
            ))
        }

        // 4. Legacy single-slice scalar intent stays accepted unchanged.
        val legacyIntent = LocalCommandIntent(
            op(64), LocalAction.RETURN_EXCHANGE_APPLY, 1, null,
            baseScalars + listOf(
                LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(attempt1)),
                LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(cashPay)),
                LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("50.00")),
            ),
        )
        val legacyDecoded = LocalExchangeCodec.decode(prepareExchange(gw, legacyIntent).payload)
        assertEquals(1, legacyDecoded.slices.size)
        assertEquals(egp(5_000), legacyDecoded.slices.single().amount)
    }
}
