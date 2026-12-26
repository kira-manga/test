package com.ukkera.pos.sales.store

import com.ukkera.pos.database.CommandContext
import com.ukkera.pos.database.PreparedMutationAdmissionRestriction
import com.ukkera.pos.inventory.CollectionBinding
import com.ukkera.pos.inventory.CollectionExposure
import com.ukkera.pos.inventory.InventoryAllocationRecord
import com.ukkera.pos.inventory.InventoryIssueSlice
import com.ukkera.pos.inventory.InventoryReservationHeader
import com.ukkera.pos.inventory.InventoryScope
import com.ukkera.pos.inventory.ReservationStatus
import com.ukkera.pos.inventory.StockAllocation
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.StockOwnership
import com.ukkera.pos.inventory.StockPoolKey
import com.ukkera.pos.inventory.StockPositionKey
import com.ukkera.pos.inventory.ValueIssuePurpose
import com.ukkera.pos.inventory.store.LocalStockAllocationRequest
import com.ukkera.pos.inventory.store.LocalStockIssueHeader
import kotlinx.coroutines.test.runTest
import com.ukkera.pos.pricing.AdjustmentStage
import com.ukkera.pos.pricing.DiscountLimits
import com.ukkera.pos.pricing.DiscountValue
import com.ukkera.pos.pricing.EligibleDiscountPortion
import com.ukkera.pos.pricing.OperationalPricingEngine
import com.ukkera.pos.pricing.PriceAdjustment
import com.ukkera.pos.pricing.PricingFailure
import com.ukkera.pos.pricing.PricingRejectedException
import com.ukkera.pos.pricing.PricingRequest
import com.ukkera.pos.pricing.ResolvedPriceLine
import com.ukkera.pos.pricing.StackingPermission
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.RetailStockDemandV2
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LimitUse
import com.ukkera.pos.security.OwnerConstraint
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitConversionRate
import com.ukkera.pos.types.UnitPrice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalOrderR2DiscountSerialPackTest {
    private fun id(n: Int): DomainId =
        DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")

    private val eachUnit = id(10)
    private val cartonUnit = id(11)
    private val skuId = id(20)
    private val warehouseId = id(30)
    private val orderId = id(40)
    private val lineId = id(50)
    private val portionId = id(51)

    @Test
    fun legacyDefaultSelectionOmitsAdditiveR2FieldsFromWireJson() {
        val selection = LocalOrderSelectionV1(
            activity = LocalSalesActivity.SUPERMARKET,
            channel = LocalSalesChannel.COUNTER,
            currency = Currency.EGP,
            expectedCatalogRevision = Revision(1),
            lines = listOf(LocalOrderLineV1(lineId, portionId, skuId, Quantity(eachUnit, 2, 0))),
        )
        val encodedV1 = LocalOrderCommandCodec.encode(LocalOrderRequestV1.Create(orderId, selection))
        val jsonV1 = encodedV1.copyBytes().decodeToString()
        assertFalse(jsonV1.contains("manualDiscountKind"))
        assertFalse(jsonV1.contains("manualDiscountValue"))
        assertFalse(jsonV1.contains("enteredPromoCodes"))
        assertFalse(jsonV1.contains("serialId"))
        assertFalse(jsonV1.contains("conversionId"))
        assertFalse(jsonV1.contains("conversionRevision"))
        assertEquals(LocalOrderRequestV1.Create(orderId, selection), LocalOrderCommandCodec.decode(encodedV1))

        val encodedV2 = LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CreateOrder(orderId, selection))
        val jsonV2 = encodedV2.copyBytes().decodeToString()
        assertFalse(jsonV2.contains("manualDiscountKind"))
        assertFalse(jsonV2.contains("serialId"))
        assertFalse(jsonV2.contains("conversionId"))
        assertEquals(LocalCollectionStockRequestV2.CreateOrder(orderId, selection), LocalCollectionStockCodecV2.decode(encodedV2))
    }

    @Test
    fun selectionWithManualDiscountPromoSerialAndPackRoundTripsCanonically() {
        val serialId = id(60)
        val conversionId = id(61)
        val selection = LocalOrderSelectionV1(
            activity = LocalSalesActivity.SUPERMARKET,
            channel = LocalSalesChannel.COUNTER,
            currency = Currency.EGP,
            expectedCatalogRevision = Revision(3),
            lines = listOf(
                LocalOrderLineV1(
                    lineId = id(52),
                    portionId = id(53),
                    itemId = id(21),
                    quantity = Quantity(eachUnit, 1, 0),
                    serialId = serialId,
                ),
                LocalOrderLineV1(
                    lineId = id(54),
                    portionId = id(55),
                    itemId = id(22),
                    quantity = Quantity(cartonUnit, 2, 0),
                    conversionId = conversionId,
                    conversionRevision = Revision(2),
                ),
            ),
            manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS,
            manualDiscountValue = 1_250L,
            enteredPromoCodes = listOf(Code.exact("VIP12")),
        )
        val bytes = LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CreateOrder(orderId, selection))
        val decoded = LocalCollectionStockCodecV2.decode(bytes) as LocalCollectionStockRequestV2.CreateOrder
        assertEquals(selection, decoded.selection)
        assertEquals(LocalOrderManualDiscountKindV1.PERCENT_BPS, decoded.selection.manualDiscountKind)
        assertEquals(1_250L, decoded.selection.manualDiscountValue)
        assertEquals(listOf(Code.exact("VIP12")), decoded.selection.enteredPromoCodes)
        assertEquals(serialId, decoded.selection.lines[0].serialId)
        assertEquals(conversionId, decoded.selection.lines[1].conversionId)
        assertEquals(Revision(2), decoded.selection.lines[1].conversionRevision)
        assertEquals(bytes, LocalCollectionStockCodecV2.normalize(bytes))
    }

    @Test
    fun codecRejectsOutOfBoundsDiscountSerialAndConversionSelectors() {
        fun encodeSelection(selection: LocalOrderSelectionV1) {
            LocalOrderCommandCodec.encode(LocalOrderRequestV1.Create(orderId, selection))
        }
        val baseLine = LocalOrderLineV1(lineId, portionId, skuId, Quantity(eachUnit, 1, 0))
        val base = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1), listOf(baseLine),
        )

        // Manual discount kind/value mismatch and invalid ranges
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR, manualDiscountValue = null))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(manualDiscountKind = null, manualDiscountValue = 500L))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR, manualDiscountValue = 0L))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR, manualDiscountValue = -100L))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS, manualDiscountValue = 0L))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS, manualDiscountValue = 10_001L))
        }

        // Promo code count / duplicate limits
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(enteredPromoCodes = (1..9).map { Code.exact("P$it") }))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(enteredPromoCodes = listOf(Code.exact("DUP"), Code.exact("DUP"))))
        }

        // SERIAL quantity must be exact 1 at scale 0, no conversion, and unique across lines
        val serial = id(70)
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(lines = listOf(baseLine.copy(quantity = Quantity(eachUnit, 2, 0), serialId = serial))))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(lines = listOf(baseLine.copy(quantity = Quantity(eachUnit, 100, 2), serialId = serial))))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(
                base.copy(
                    lines = listOf(
                        baseLine.copy(serialId = serial),
                        baseLine.copy(lineId = id(58), portionId = id(59), serialId = serial),
                    ),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(
                base.copy(
                    lines = listOf(
                        baseLine.copy(serialId = serial, conversionId = id(71), conversionRevision = Revision(1)),
                    ),
                ),
            )
        }

        // Conversion ID and Revision must appear together
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(lines = listOf(baseLine.copy(conversionId = id(71), conversionRevision = null))))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeSelection(base.copy(lines = listOf(baseLine.copy(conversionId = null, conversionRevision = Revision(1)))))
        }
    }

    @Test
    fun manualDiscountCalculationThroughOperationalPricingEngineNeverAllowsNegativePayable() {
        val limits = DiscountLimits(Money(Currency.EGP, Long.MAX_VALUE), PercentageRate.parse("100"))
        val tax = TaxSnapshot(id(80), Revision(1), "VAT14", PercentageRate.parse("14"))
        val pricedLine = ResolvedPriceLine(
            lineId = lineId,
            portionId = portionId,
            priceRevision = Revision(1),
            quantity = Quantity(eachUnit, 2, 0),
            unitPrice = UnitPrice.parse(Currency.EGP, "50.00"),
            inclusion = TaxInclusion.INCLUSIVE,
            tax = tax,
            discountLimits = limits,
        )

        // Fixed minor discount: 100.00 EGP - 15.00 EGP = 85.00 EGP
        val fixedQuote = OperationalPricingEngine.calculate(
            PricingRequest(
                snapshotId = orderId,
                revision = Revision(0),
                currency = Currency.EGP,
                lines = listOf(pricedLine),
                adjustments = listOf(
                    PriceAdjustment(
                        adjustmentId = id(90),
                        ruleRevision = Revision(1),
                        stage = AdjustmentStage.ORDER_OR_MANUAL_DISCOUNT,
                        value = DiscountValue.FixedPayable(Money(Currency.EGP, 1_500L)),
                        eligiblePortions = listOf(EligibleDiscountPortion(portionId)),
                        limits = limits,
                        stacking = StackingPermission.EXCLUSIVE,
                    ),
                ),
                discountLimits = limits,
            ),
        )
        assertEquals(Money(Currency.EGP, 10_000L), fixedQuote.beforeDiscountPayable)
        assertEquals(Money(Currency.EGP, 1_500L), fixedQuote.advertisedDiscount)
        assertEquals(Money(Currency.EGP, 8_500L), fixedQuote.payable)

        // Percentage basis points (1250 bps = 12.50%): 100.00 EGP -> 12.50 EGP discount, 87.50 EGP payable
        val percentQuote = OperationalPricingEngine.calculate(
            PricingRequest(
                snapshotId = orderId,
                revision = Revision(1),
                currency = Currency.EGP,
                lines = listOf(pricedLine),
                adjustments = listOf(
                    PriceAdjustment(
                        adjustmentId = id(91),
                        ruleRevision = Revision(1),
                        stage = AdjustmentStage.ORDER_OR_MANUAL_DISCOUNT,
                        value = DiscountValue.Percentage(PercentageRate.parse("12.50")),
                        eligiblePortions = listOf(EligibleDiscountPortion(portionId)),
                        limits = limits,
                        stacking = StackingPermission.EXCLUSIVE,
                    ),
                ),
                discountLimits = limits,
            ),
        )
        assertEquals(Money(Currency.EGP, 10_000L), percentQuote.beforeDiscountPayable)
        assertEquals(Money(Currency.EGP, 1_250L), percentQuote.advertisedDiscount)
        assertEquals(Money(Currency.EGP, 8_750L), percentQuote.payable)

        // Fixed discount exceeding payable MUST fail closed (never allow negative payable!)
        val rejected = assertFailsWith<PricingRejectedException> {
            OperationalPricingEngine.calculate(
                PricingRequest(
                    snapshotId = orderId,
                    revision = Revision(2),
                    currency = Currency.EGP,
                    lines = listOf(pricedLine),
                    adjustments = listOf(
                        PriceAdjustment(
                            adjustmentId = id(92),
                            ruleRevision = Revision(1),
                            stage = AdjustmentStage.ORDER_OR_MANUAL_DISCOUNT,
                            value = DiscountValue.FixedPayable(Money(Currency.EGP, 10_001L)),
                            eligiblePortions = listOf(EligibleDiscountPortion(portionId)),
                            limits = limits,
                            stacking = StackingPermission.EXCLUSIVE,
                        ),
                    ),
                    discountLimits = limits,
                ),
            )
        }
        assertEquals(PricingFailure.DISCOUNT_LIMIT_EXCEEDED, rejected.failure)
    }

    @Test
    fun packUnitConversionExactMathAndSerialStockDemandCarriers() {
        // Exact conversion: 2 cartons * (12/1) = 24 base units at scale 0
        val packQty = Quantity(cartonUnit, 2, 0)
        val rate12 = UnitConversionRate.ratio(12, 1)
        val exactBase = (packQty.toFraction() * rate12.toFraction()).toScaledLongExact(0)
        assertEquals(24L, exactBase)

        // Fractional pack conversion: 1.5 cartons * (12/1) = 18 exact base units at scale 0
        val halfPackQty = Quantity.parse(cartonUnit, "1.5", 1)
        assertEquals(18L, (halfPackQty.toFraction() * rate12.toFraction()).toScaledLongExact(0))

        // Non-exact conversion (1 pack * 1/3 at scale 0) MUST reject without silent rounding
        val nonExactRate = UnitConversionRate.ratio(1, 3)
        assertFailsWith<ArithmeticException> {
            (Quantity(cartonUnit, 1, 0).toFraction() * nonExactRate.toFraction()).toScaledLongExact(0)
        }

        // RetailStockDemandV2 and LocalStockAllocationRequest preserve optional serialId cleanly
        val serial = id(99)
        val defaultDemand = RetailStockDemandV2(portionId, skuId, warehouseId, Quantity(eachUnit, 1, 0))
        assertNull(defaultDemand.serialId)
        val serialDemand = RetailStockDemandV2(portionId, skuId, warehouseId, Quantity(eachUnit, 1, 0), serial)
        assertEquals(serial, serialDemand.serialId)

        val defaultAllocReq = LocalStockAllocationRequest(portionId, skuId, warehouseId, Quantity(eachUnit, 1, 0))
        assertNull(defaultAllocReq.serialId)
        val serialAllocReq = LocalStockAllocationRequest(portionId, skuId, warehouseId, Quantity(eachUnit, 1, 0), serial)
        assertEquals(serial, serialAllocReq.serialId)

        // requireSelectedQuote accepts converted pack-unit line when base-unit quote matches (lineId, portionId)
        val packLine = LocalOrderLineV1(
            lineId = lineId,
            portionId = portionId,
            itemId = skuId,
            quantity = packQty,
            conversionId = id(65),
            conversionRevision = Revision(1),
        )
        val packSelection = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1), listOf(packLine),
        )
        val tax = TaxSnapshot(id(81), Revision(1), "ZERO", PercentageRate.parse("0"))
        val packQuote = OperationalPricingEngine.calculate(
            PricingRequest(
                snapshotId = orderId,
                revision = Revision(0),
                currency = Currency.EGP,
                lines = listOf(
                    ResolvedPriceLine(
                        lineId = lineId,
                        portionId = portionId,
                        priceRevision = Revision(1),
                        quantity = Quantity(eachUnit, exactBase, 0),
                        unitPrice = UnitPrice.parse(Currency.EGP, "5.00"),
                        inclusion = TaxInclusion.INCLUSIVE,
                        tax = tax,
                    ),
                ),
            ),
        )
        requireSelectedQuote(packSelection, packQuote, orderId, Revision(0), normalized = true)
        assertTrue(packQuote.payable == Money(Currency.EGP, 12_000L))
    }

    @Test
    fun manualDiscountRequiresMasterDiscountPermissionAndProportionalCeilings() {
        val actorId = id(91)
        val scope = BranchScope(id(92), id(93), id(94))
        val context = CommandContext(
            scope = scope,
            originalActorId = actorId,
            operationId = OperationId("00000000-0000-4000-8000-000000000095"),
            key = LocalSalesStoreProfile.ORDER_COMMAND,
            semanticDigest = sha256("discount-auth-test".encodeToByteArray()),
        )
        val line = LocalOrderLineV1(lineId, portionId, skuId, Quantity(eachUnit, 2, 0))
        val plainSelection = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1), listOf(line),
        )
        val plainAdmission = manualDiscountAdmission(plainSelection, null, context, orderId, Revision(0), actorId, "order.create.discount")
        assertTrue(plainAdmission.requirements.isEmpty())
        assertEquals(null, plainAdmission.admissionRestriction)

        val discountedSelection = plainSelection.copy(
            manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS,
            manualDiscountValue = 1_500L,
        )
        val limit = LimitUse.Proportional(Money(Currency.EGP, 1_500L), Money(Currency.EGP, 10_000L))
        val discountedAdmission = manualDiscountAdmission(discountedSelection, limit, context, orderId, Revision(0), actorId, "order.create.discount")
        assertEquals(null, discountedAdmission.admissionRestriction)
        val discountReq = discountedAdmission.requirements.single()
        assertEquals(SecurityAction.DISCOUNT, discountReq.permission.action)
        assertEquals(PermissionVerb.PERFORM, discountReq.permission.verb)
        assertEquals(limit, discountReq.limitUse)
        assertEquals(OwnerConstraint.OwnerPrivate(actorId), discountReq.owner)

        // Missing quote limit MUST fail closed via PreparedMutationAdmissionRestriction.SOURCE_UNAVAILABLE
        // (never fabricate Long.MAX_VALUE / Long.MAX_VALUE and never throw out of prepare()).
        val unavailable = manualDiscountAdmission(discountedSelection, null, context, orderId, Revision(0), actorId, "order.create.discount")
        assertTrue(unavailable.requirements.isEmpty())
        assertEquals(PreparedMutationAdmissionRestriction.SOURCE_UNAVAILABLE, unavailable.admissionRestriction)
    }

    @Test
    fun serialRetailAllocationsAndIssueSlicesAcceptMatchingSerialAndRejectMismatch() = runTest {
        val companyId = id(101)
        val branchId = id(102)
        val actorId = id(103)
        val reservationId = id(104)
        val issueId = id(105)
        val serialId = id(106)
        val wrongSerialId = id(107)
        val allocId = id(108)
        val collectionId = id(109)

        val pool = StockPoolKey(InventoryScope(companyId, branchId), skuId, warehouseId, StockOwnership.CompanyOwned)
        val demand = RetailStockDemandV2(portionId, skuId, warehouseId, Quantity(eachUnit, 1, 0), serialId = serialId)
        val binding = CollectionBinding(orderId, Revision(0), collectionId, actorId, CollectionExposure.UNKNOWN)
        val header = InventoryReservationHeader(
            id = reservationId,
            binding = binding,
            revision = Revision(1),
            status = ReservationStatus.RESERVED,
            expiresAtEpochMillis = null,
            allocationCount = 1L,
            holdCount = 0L,
            issueId = null,
        )
        val matchingPos = StockPositionKey(pool, lotId = null, custody = StockCustody.RELEASED, serialId = serialId)
        val matchingAlloc = StockAllocation(allocId, portionId, matchingPos, Quantity(eachUnit, 1, 0))
        val matchingRecord = InventoryAllocationRecord(reservationId, matchingAlloc)

        // Matching serial passes RetailAllocationCheck (used by live Finalize, Begin, AtomicCounterCheckout & replay).
        val checkOk = RetailAllocationCheck(listOf(demand), reservationId)
        checkOk.observe(matchingRecord)
        checkOk.finish(header)

        // Null or wrong serial fails closed in RetailAllocationCheck.
        val nullSerialPos = StockPositionKey(pool, lotId = null, custody = StockCustody.RELEASED, serialId = null)
        assertFailsWith<IllegalStateException> {
            RetailAllocationCheck(listOf(demand), reservationId)
                .observe(InventoryAllocationRecord(reservationId, StockAllocation(allocId, portionId, nullSerialPos, Quantity(eachUnit, 1, 0))))
        }
        val wrongSerialPos = StockPositionKey(pool, lotId = null, custody = StockCustody.RELEASED, serialId = wrongSerialId)
        assertFailsWith<IllegalStateException> {
            RetailAllocationCheck(listOf(demand), reservationId)
                .observe(InventoryAllocationRecord(reservationId, StockAllocation(allocId, portionId, wrongSerialPos, Quantity(eachUnit, 1, 0))))
        }

        // Matching serial passes requireRetailIssueSlices (used by Finalize & AtomicCounterCheckout producer replay).
        val issueHeader = LocalStockIssueHeader(
            id = issueId,
            reservationId = reservationId,
            binding = binding,
            purpose = ValueIssuePurpose.RETAIL,
            revision = Revision(1),
            allocationCount = 1L,
            originalValue = Money(Currency.EGP, 5_000L),
            recipeSnapshotId = null,
            requiredStationIds = emptyList(),
            startedStationIds = emptyList(),
            disposition = null,
        )
        requireRetailIssueSlices(listOf(demand), issueHeader) { consume ->
            consume(InventoryIssueSlice(issueId, matchingAlloc, Money(Currency.EGP, 5_000L), Quantity(eachUnit, 0, 0)))
        }

        // Mismatched serial fails closed in requireRetailIssueSlices.
        assertFailsWith<IllegalStateException> {
            requireRetailIssueSlices(listOf(demand), issueHeader) { consume ->
                consume(
                    InventoryIssueSlice(
                        issueId,
                        StockAllocation(allocId, portionId, wrongSerialPos, Quantity(eachUnit, 1, 0)),
                        Money(Currency.EGP, 5_000L),
                        Quantity(eachUnit, 0, 0),
                    ),
                )
            }
        }
    }
}
