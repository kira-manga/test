package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/**
 * Focused unit tests for R6-P1-4 (supplier return double-recovery & status regression prevention)
 * and R6-P0-1 (multi-currency supplier returns).
 */
class Wave13SupplierReturnDoubleRecoveryTest {
    private fun id(suffix: String): DomainId =
        DomainId("019ad920-a130-7000-8000-${suffix.padStart(12, '0')}")

    private val scope = BranchScope(id("1"), id("2"), id("3"))
    private val actorId = id("10")
    private val unitEach = id("20")
    private val at = UtcInstant.parseCanonical("2026-12-30T12:00:00Z")

    private fun qty(count: Long): Quantity = Quantity(unitEach, count, 0)

    private fun fakeProductionAccess(
        companions: Map<AggregateKey, LocalStockCompanionRow>,
        claims: Map<ClaimKey, DomainId>,
    ): LocalStockProductionAccess {
        val opId = OperationId(id("99").value)
        val inner = object : ProductionStockAccess {
            override val scope: BranchScope get() = this@Wave13SupplierReturnDoubleRecoveryTest.scope
            override val operationId: OperationId get() = opId
            override val actorId: DomainId get() = this@Wave13SupplierReturnDoubleRecoveryTest.actorId
            override val now: UtcInstant get() = at
            override val producer: StockProducerWire
                get() = StockProducerWire(opId, LocalSupplierReturnCodec.COMMAND.name, LocalSupplierReturnCodec.COMMAND.version, actorId, "0".repeat(64))
            override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? =
                if (key == LocalStockRelationalProfileV2.activationKey(scope.branchId)) {
                    StockRelationalRecordV2(
                        key = key,
                        generation = Revision(1),
                        schema = StockRelationalKindsV2.ACTIVATION,
                        payload = StoredBytes(byteArrayOf(0)),
                        digest = PayloadDigest("0".repeat(64)),
                        producer = StreamedProducerIdentityV2(
                            operationId = opId,
                            command = LocalSupplierReturnCodec.COMMAND,
                            originalActorId = actorId,
                            semanticDigest = PayloadDigest("0".repeat(64)),
                        ),
                        previous = null,
                        body = StockRelationalBody.Activation(
                            migrationId = id("98"),
                            legacyAggregateCount = 0L,
                            normalizedAggregateCount = 2L,
                            legacyCommitment = PayloadDigest("0".repeat(64)),
                            sourceProfile = STOCK_FRESH_PROFILE_V2,
                            targetProfile = "local.stock.relational/v2",
                        ),
                    )
                } else null
            override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) = Unit
            override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
            override suspend fun document(key: AggregateKey): StoredAggregate? = null
            override suspend fun current(stamp: LocalStockSourceStamp) = Unit
            override suspend fun absent(key: AggregateKey) = Unit
            override suspend fun arrivalV2NegativeProfile(): Boolean = false
            override suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow? = companions[key]
        }
        return LocalStockProductionAccess(inner)
    }

    @Test
    fun recordClaimAgreementRefusesCreditOrRefundAfterReplacementAndPreservesReplacedStatus() = runTest {
        val returnId = id("100")
        val existingReturn = LocalSupplierReturnV1(
            supplierReturnId = returnId,
            revision = Revision(2),
            supplierId = id("101"),
            originalReceiptId = id("102"),
            originalReceiptLineId = id("103"),
            skuId = id("104"),
            warehouseId = id("105"),
            custodyBasis = LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
            dispatchedQuantity = qty(5),
            originalReceiptTotalValue = Money(Currency.KWD, 50_000L),
            dispatchedCarryingValue = Money(Currency.KWD, 50_000L),
            claimedAmount = Money(Currency.KWD, 50_000L),
            claimOutcome = null,
            agreedCreditAmount = null,
            purchaseCostVarianceMinor = null,
            status = LocalSupplierReturnStatusV1.REPLACED,
            dispatchedByActorId = actorId,
            dispatchedAt = at,
            dispatchReason = "Defective batch",
            replacements = listOf(
                LocalSupplierReturnReplacementReceiptV1(
                    replacementReceiptId = id("106"),
                    warehouseId = id("105"),
                    quantity = qty(5),
                    terms = LocalSupplierReplacementTermsV1.FREE_REPLACEMENT,
                    replacementCost = Money(Currency.KWD, 0L),
                    disposition = LocalSupplierReplacementDispositionV1.RELEASED,
                    recordedByActorId = actorId,
                    recordedAt = at,
                    note = "Full replacement delivered",
                ),
            ),
            replacementReceivedQuantity = qty(5),
        )
        val recordBytes = LocalSupplierReturnCodec.encodeRecord(SupplierReturnStoredRecordV1(scope, existingReturn))
        val returnKey = LocalSupplierReturnCodec.key(returnId)
        val companions = mapOf(
            returnKey to LocalStockCompanionRow(
                key = returnKey,
                revision = Revision(2),
                schema = LocalSupplierReturnCodec.SCHEMA,
                payload = recordBytes,
                digest = sha256(recordBytes.copyBytes()),
            ),
        )
        val claims = mapOf(LocalSupplierReturnCodec.idClaim(returnId) to returnId)

        // 1. AGREED_CREDIT, AGREED_REFUND, and REJECTED_BY_SUPPLIER must all be REFUSED once replacements exist (no double recovery!)
        for ((outcome, amount) in listOf(
            LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT to Money(Currency.KWD, 50_000L),
            LocalSupplierReturnClaimOutcomeV1.AGREED_REFUND to Money(Currency.KWD, 50_000L),
            LocalSupplierReturnClaimOutcomeV1.REJECTED_BY_SUPPLIER to Money(Currency.KWD, 0L),
        )) {
            val res = planSupplierReturn(
                access = fakeProductionAccess(companions, claims),
                request = LocalSupplierReturnRequestV1.RecordClaimAgreement(
                    supplierReturnId = returnId,
                    expectedRevision = Revision(2),
                    claimOutcome = outcome,
                    agreedCreditAmount = amount,
                    note = "Attempted post-replacement claim",
                ),
            )
            val rejected = assertIs<LocalStockProductionPlanOutcome.Reject>(res, "Expected refusal for $outcome after replacement")
            assertEquals(
                LocalSupplierReturnRefusalV1.CLAIM_ALREADY_RESOLVED,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(rejected.result)).reason,
            )
        }

        // 2. REPLACEMENT_EXPECTED after replacement succeeds in KWD and preserves REPLACED status (no regression to CLAIM_AGREED)
        val allowed = planSupplierReturn(
            access = fakeProductionAccess(companions, claims),
            request = LocalSupplierReturnRequestV1.RecordClaimAgreement(
                supplierReturnId = returnId,
                expectedRevision = Revision(2),
                claimOutcome = LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED,
                agreedCreditAmount = Money(Currency.KWD, 0L),
                note = "Formalizing replacement agreement",
            ),
        )
        val applied = assertIs<LocalStockProductionPlanOutcome.Apply>(allowed)
        val updated = assertIs<LocalSupplierReturnResultV1.Recorded>(
            LocalSupplierReturnCodec.decodeResult(applied.companion.result),
        ).supplierReturn
        assertEquals(LocalSupplierReturnStatusV1.REPLACED, updated.status)
        assertEquals(LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED, updated.claimOutcome)
        assertEquals(Money(Currency.KWD, 0L), updated.agreedCreditAmount)

        // 3. Mismatched currency in RecordClaimAgreement is refused cleanly
        val wrongCurrency = planSupplierReturn(
            access = fakeProductionAccess(companions, claims),
            request = LocalSupplierReturnRequestV1.RecordClaimAgreement(
                supplierReturnId = returnId,
                expectedRevision = Revision(2),
                claimOutcome = LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED,
                agreedCreditAmount = Money(Currency.USD, 0L),
                note = "Wrong currency",
            ),
        )
        val rejectedCurrency = assertIs<LocalStockProductionPlanOutcome.Reject>(wrongCurrency)
        assertEquals(
            LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH,
            assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(rejectedCurrency.result)).reason,
        )
    }
}
