package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.sales.store.TransactionSalesStockQuoteSource
import com.ukkera.pos.sales.store.LocalCommerceOriginalSources
import com.ukkera.pos.sales.store.LocalCommerceOriginalRead
import com.ukkera.pos.sales.store.HistoricalNormalizedCommerceSource
import com.ukkera.pos.sales.store.nativeCommerceBeforeSources
import com.ukkera.pos.sales.store.LocalCommerceOriginalRow
import com.ukkera.pos.sales.store.LocalSalesPriceSourceV2
import com.ukkera.pos.sales.RetailStockDemandV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.pricing.StoredPricingSnapshotCodec
import kotlinx.serialization.KSerializer
import com.ukkera.pos.inventory.store.LocalStockAllocationRequest
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockReadCut
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.inventory.store.LocalStockStoreProfile
import com.ukkera.pos.pricing.AdjustmentStage
import com.ukkera.pos.pricing.DiscountLimits
import com.ukkera.pos.pricing.DiscountValue
import com.ukkera.pos.pricing.EligibleDiscountPortion
import com.ukkera.pos.pricing.OperationalPricingEngine
import com.ukkera.pos.pricing.PriceAdjustment
import com.ukkera.pos.pricing.PricingCharge
import com.ukkera.pos.pricing.PricingFailure
import com.ukkera.pos.pricing.PricingRejectedException
import com.ukkera.pos.pricing.PricingRequest
import com.ukkera.pos.pricing.PricingSnapshot
import com.ukkera.pos.pricing.PromotionContext
import com.ukkera.pos.pricing.PromotionFailure
import com.ukkera.pos.pricing.PromotionPortionFacts
import com.ukkera.pos.pricing.PromotionProfiles
import com.ukkera.pos.pricing.PromotionRejectedException
import com.ukkera.pos.pricing.PromotionResolution
import com.ukkera.pos.pricing.PromotionSelectionRequest
import com.ukkera.pos.pricing.PromotionSelector
import com.ukkera.pos.pricing.ResolvedPriceLine
import com.ukkera.pos.pricing.StackingPermission
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.ExactRational
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.RetailStockRequirements
import com.ukkera.pos.sales.store.LocalOrderSelectionV1
import com.ukkera.pos.sales.store.LocalSalesQuoteUnavailable
import com.ukkera.pos.sales.store.LocalSalesQuoteUnavailableReason
import com.ukkera.pos.sales.store.LocalSalesQuotedOrder
import com.ukkera.pos.sales.store.LocalSalesPriceSourceProfile
import com.ukkera.pos.sales.store.PreparedSalesQuote
import com.ukkera.pos.sales.store.TransactionSalesQuoteSource
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LimitUse
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant

/**
 * Real selected-catalog/warehouse/stock integration for base-unit retail. Every definition and
 * complete selected stock dependency is read in the command's writer, never from the UI cache.
 * This deliberately does not impersonate recipe, pack-conversion, promotion, service or kit
 * execution. Those selectors remain unavailable until their distinct source proofs are wired.
 * The activity label alone neither enables nor disables ordinary stocked retail merchandise.
 */
public class LocalCatalogSalesQuoteSource(
    private val signatures: CompanyPublicationSignatureVerifier,
    private val stock: LocalStockRepository,
) : TransactionSalesQuoteSource, TransactionSalesStockQuoteSource, com.ukkera.pos.sales.store.LegacySalesOriginalQuoteSource {
    override suspend fun observeReservationAuthority(view: CommandReadView, lines: List<LocalStockAllocationRequest>): Set<RecoveryResourceKey> =
        observeCommerceReservationAuthority(view, lines, signatures)
    override suspend fun requireOriginalReservationAuthority(sources: LocalCommerceOriginalSources,
        line: com.ukkera.pos.inventory.store.LocalStockDemandLine): Set<RecoveryResourceKey> =
        originalCommerceReservationAuthority(sources, line, signatures)
    override suspend fun current(view: CommandReadView, selection: LocalOrderSelectionV1): PreparedSalesQuote? =
        selectedRetailCurrent(view, selection, signatures, stock, false)
    override suspend fun quoteBefore(read: BusinessFactRead, selection: LocalOrderSelectionV1): PreparedSalesQuote? =
        selectedRetailCurrent(read, selection, signatures, stock, false)
    override suspend fun currentNormalized(view: CommandReadView, selection: LocalOrderSelectionV1): PreparedSalesQuote? =
        selectedRetailCurrent(view, selection, signatures, stock, true)
    override suspend fun requireOriginalNormalized(sources: LocalCommerceOriginalSources,
        selection: LocalOrderSelectionV1, actual: LocalSalesQuotedOrder): Set<RecoveryResourceKey> =
        requireOriginalRetailQuote(sources, selection, actual, signatures)
}

/**
 * New-only catalogue source has no repository construction cycle. It reads the actual signed
 * catalogue/price closure and returns normal domain logical demand; it does not allocate stock
 * or implement a rejecting legacy inventory provider. Construct this before the SAME immutable
 * LocalStockRepository's composite verifiers, then give both to the actual handlers/readers.
 */
public class LocalCatalogNormalizedSalesQuoteSource(private val signatures: CompanyPublicationSignatureVerifier,
    nativePublications: com.ukkera.pos.security.LocalCompanyBusinessPublications? = null,
    private val historicalConfiguration: LocalConfigurationRepository = LocalConfigurationRepository(signatures, nativePublications),
) : TransactionSalesStockQuoteSource, HistoricalNormalizedCommerceSource {
    override suspend fun quoteBefore(command: com.ukkera.pos.database.RuntimeHistoricalCommand, selection: LocalOrderSelectionV1,
        quoteId: DomainId, quoteRevision: Revision): LocalSalesQuotedOrder =
        originalRetailQuote(nativeCommerceBeforeSources(command), selection, quoteId, quoteRevision, signatures, null).first

    override suspend fun reservationBefore(command: com.ukkera.pos.database.RuntimeHistoricalCommand,
        lines: List<LocalStockAllocationRequest>): List<com.ukkera.pos.inventory.store.LocalStockHistoricalAllocationDefinition> {
        check(lines.size in 1..256)
        return lines.map { line ->
            // Reuse the installed historical stock authority: the real native BEFORE
            // SKU, its fully joined activation/publication and warehouse. This is the
            // same original-only contract used by receiving and purchasing replay.
            // A rejection has no command-specific native publication observation;
            // neither a missing observation nor today's unit ledger is its source.
            val item = checkNotNull(historicalConfiguration.historicalStockItem(command, line.skuId))
            val warehouse = checkNotNull(historicalConfiguration.historicalStockWarehouse(command, line.warehouseId))
            check(item.scope == command.scope && item.skuId == line.skuId && item.active &&
                item.tracking in setOf(com.ukkera.pos.catalog.StockTracking.QUANTITY,
                    com.ukkera.pos.catalog.StockTracking.LOT, com.ukkera.pos.catalog.StockTracking.SERIAL) &&
                item.baseUnitId == line.baseQuantity.unitId && item.quantityScale == line.baseQuantity.scale &&
                line.baseQuantity.scaled > 0 && warehouse.scope == command.scope &&
                warehouse.warehouseId == line.warehouseId && warehouse.active)
            com.ukkera.pos.inventory.store.LocalStockHistoricalAllocationDefinition(line.skuId, line.warehouseId,
                item.baseUnitId, item.quantityScale,
                item.tracking == com.ukkera.pos.catalog.StockTracking.LOT, item.requiresExpiry)
        }
    }
    override suspend fun currentNormalized(view: CommandReadView, selection: LocalOrderSelectionV1): PreparedSalesQuote? =
        selectedRetailCurrent(view, selection, signatures, null, true)
    override suspend fun requireOriginalNormalized(sources: LocalCommerceOriginalSources, selection: LocalOrderSelectionV1,
        actual: LocalSalesQuotedOrder): Set<RecoveryResourceKey> = requireOriginalRetailQuote(sources, selection, actual, signatures)
    override suspend fun observeReservationAuthority(view: CommandReadView, lines: List<LocalStockAllocationRequest>): Set<RecoveryResourceKey> =
        observeCommerceReservationAuthority(view, lines, signatures)
    override suspend fun requireOriginalReservationAuthority(sources: LocalCommerceOriginalSources,
        line: com.ukkera.pos.inventory.store.LocalStockDemandLine): Set<RecoveryResourceKey> =
        originalCommerceReservationAuthority(sources, line, signatures)
}

private suspend fun selectedRetailCurrent(view: BusinessFactRead, selection: LocalOrderSelectionV1,
    signatures: CompanyPublicationSignatureVerifier, stock: LocalStockRepository?, normalized: Boolean): PreparedSalesQuote? {
        fun rejectQuote(guard: String, extra: Map<String, String> = emptyMap()): PreparedSalesQuote? {
            PosDiag.warn(
                component = "sales.quote",
                event = "selected_retail_quote_rejected",
                fields = buildMap {
                    put("guard", guard)
                    put("activity", selection.activity.name)
                    put("channel", selection.channel.name)
                    put("currency", selection.currency.name)
                    put("normalized", normalized.toString())
                    put("lineCount", selection.lines.size.toString())
                    putAll(extra)
                },
            )
            return null
        }
        val maxLines = if (normalized) 256 else LocalStockStoreProfile.MAX_LINES_PER_COMMAND
        if (selection.serviceContextId != null) return rejectQuote("service_context_present")
        if (selection.lines.isEmpty()) return rejectQuote("empty_lines")
        if (selection.lines.size > maxLines) return rejectQuote("too_many_lines")
        if (selection.lines.map { it.portionId }.distinct().size != selection.lines.size) return rejectQuote("duplicate_portion_id")
        if (selection.charges.any { it is LocalOrderChargeSelectionV1.Fixed && it.amount.currency != selection.currency }) {
            return rejectQuote("fixed_charge_currency_mismatch")
        }
        if (!validateManualDiscountSelection(selection)) return rejectQuote("invalid_manual_discount")
        val cursor = view.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, view.scope.branchId))
            ?.let { decodeRecord(view.scope, it) } ?: return rejectQuote("catalog_cursor_missing")
        check(cursor.body is ConfigurationBody.CatalogCursor)
        if (cursor.revision != selection.expectedCatalogRevision) {
            return rejectQuote(
                "catalog_revision_mismatch",
                mapOf(
                    "cursorRevision" to cursor.revision.value.toString(),
                    "expectedRevision" to selection.expectedCatalogRevision.value.toString(),
                ),
            )
        }
        val routeId = view.claim(salesRouteClaim(selection.activity, selection.channel))
            ?: return rejectQuote("sales_route_missing")
        val routeRecord = view.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.SALES_ROUTE, routeId))
            ?.let { decodeRecord(view.scope, it) } ?: error("Selected warehouse route lost its source")
        val route = (routeRecord.body as? ConfigurationBody.SalesRoute)?.value ?: error("Invalid warehouse route")
        check(route.activity == selection.activity && route.channel == selection.channel)
        if (!route.active) return rejectQuote("sales_route_inactive")
        val warehouseRecord = view.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, route.warehouseId))
            ?.let { decodeRecord(view.scope, it) } ?: error("Warehouse route lost its warehouse")
        val warehouse = (warehouseRecord.body as? ConfigurationBody.Warehouse)?.value ?: error("Invalid warehouse")
        if (!warehouse.active) return rejectQuote("warehouse_inactive")
        val selectedRecords = linkedMapOf<DomainId, ConfigurationRecord>()
        val definitions = linkedMapOf<DomainId, LocalPublishedSkuV1>()
        val resolvedBaseQuantities = ArrayList<Quantity>(selection.lines.size)
        val seenSerials = mutableSetOf<DomainId>()
        // The SKU is the concrete item selector; a variant must identify that same SKU. It is
        // not an ignored modifier or a way to select another product's stock under this price.
        for (line in selection.lines) {
            if (line.quantity.scaled <= 0) return rejectQuote("non_positive_quantity")
            if (line.modifierIds.isNotEmpty()) return rejectQuote("modifiers_unsupported")
            if (line.variantId != null && line.variantId != line.itemId) return rejectQuote("variant_mismatch")
            val serialId = line.serialId
            if (serialId != null && !seenSerials.add(serialId)) return rejectQuote("duplicate_serial_id")
            val sku = definitions[line.itemId] ?: run {
                val row = view.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, line.itemId))
                    ?: return rejectQuote("sku_missing")
                val record = decodeRecord(view.scope, row)
                val signed = (record.body as? ConfigurationBody.Sku)?.value ?: error("Invalid catalog item")
                check(signatures.verify(signed.definition.company, signed.signingKeyId,
                    LocalConfigurationCodec.canonicalPublication(signed.definition), signed.signatureHex))
                selectedRecords[line.itemId] = record
                definitions[line.itemId] = signed.definition
                signed.definition
            }
            if (!sku.active) return rejectQuote("sku_inactive")
            if (!sku.canSell) return rejectQuote("sku_not_sellable")
            if (sku.fulfillment != LocalFulfillmentV1.RETAIL) {
                return rejectQuote("sku_not_retail", mapOf("fulfillment" to sku.fulfillment.name))
            }
            if (sku.tracking !in setOf(LocalTrackingV1.QUANTITY, LocalTrackingV1.LOT, LocalTrackingV1.SERIAL)) {
                return rejectQuote("sku_tracking_unsupported", mapOf("tracking" to sku.tracking.name))
            }
            val baseQuantity = resolveLineBaseQuantity(line, sku)
                ?: return rejectQuote(
                    "line_base_quantity_invalid",
                    mapOf(
                        "lineScale" to line.quantity.scale.toString(),
                        "skuScale" to sku.quantityScale.toString(),
                        "unitMatch" to (line.quantity.unitId == sku.baseUnitId).toString(),
                        "hasConversion" to (line.conversionId != null).toString(),
                        "tracking" to sku.tracking.name,
                    ),
                )
            resolvedBaseQuantities += baseQuantity
        }
        if (!normalized && definitions.size > LocalStockStoreProfile.MAX_ITEMS_PER_COMMAND) {
            return rejectQuote("legacy_max_items_exceeded")
        }
        val hasPromise = definitions.values.any { it.returnPromise != null }
        val requiresOriginalCapture = hasPromise || definitions.values.any { it.containerDeposit != null }
        if (!normalized && requiresOriginalCapture) {
            // Preparation precedes authorization on the legacy handler. Retain only the
            // already-verified current sources; the ordinary refusal belongs in evaluation.
            // Do not read publication/history/price/stock closures for a refused legacy quote.
            val resources = buildSet {
                listOf(cursor, routeRecord, warehouseRecord).plus(selectedRecords.values).forEach { record ->
                    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, record.id))
                    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, record.authorizedBy))
                    (record.body as? ConfigurationBody.Sku)?.value?.let { signed ->
                        addAll(companySourceResources(record, signed.definition.prices))
                    }
                }
                add(RecoveryResourceKey(RecoveryResourceKind.STOCK, route.warehouseId))
                definitions.values.forEach { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it.skuId)) }
            }
            return LegacyRetailReturnPromiseRefusal(view.scope, resources)
        }
        // NEW presence-selected capture only. Mixed baskets bind every original signed SKU,
        // including explicit signed absence; the all-no-promise read/effect path is unchanged.
        val captured = if (hasPromise) selectedRecords.values.map { prepareRetailReturnPublication(view, it, signatures) } else emptyList()
        val returnPolicyCapture = if (!hasPromise) null else LocalSalesReturnPolicyCaptureInputV2(
            selection.lines.map { line -> LocalSalesReturnPortionCaptureV2(line.lineId, line.portionId,
                definitions.getValue(line.itemId).publicationId) }.sortedBy { it.portionId.value },
            captured.map { it.publication }.sortedBy { it.publicationId.value })
        // Bound the complete captured price closure, not merely the eventual selected rules.
        // All candidate contexts can affect priority/effective-time selection. Do not partially
        // load them and silently choose a different price when this retail profile is exceeded.
        if (!normalized && definitions.values.sumOf { it.prices.size } > MAX_CAPTURED_PRICE_CONTEXTS) {
            return rejectQuote("legacy_max_price_contexts_exceeded")
        }
        val pricing = linkedMapOf<DomainId, PreparedLocalSkuPricing>()
        for ((id, sku) in definitions) pricing[id] = prepareLocalSkuPricing(view, sku, signatures)
        val activePromotions = readActivePromotionCatalog(view, signatures)
        val cut = if (normalized) null else try {
            checkNotNull(stock).observe(view, definitions.keys.toList())
        } catch (failure: LocalStockRejected) {
            // A selected closure can exceed an engineering budget without corrupting Room.
            // No partial stock cut, invented zero balance or alternate fixture is returned.
            if (failure.failure == LocalStockFailure.BOUND_EXCEEDED) {
                return rejectQuote("legacy_stock_bound_exceeded")
            }
            throw failure
        }
        if (cut != null && cut.items.any { it.storageRevision == null }) {
            return rejectQuote("legacy_stock_uninitialized")
        }
        val resources = cut?.let { checkNotNull(stock).resources(it) }.orEmpty() + activePromotions?.resources.orEmpty() + buildSet {
            pricing.values.forEach { addAll(it.resources) }
            captured.forEach { addAll(it.resources) }
            listOf(cursor, routeRecord, warehouseRecord).plus(selectedRecords.values).forEach {
                add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it.id))
                add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it.authorizedBy))
                (it.body as? ConfigurationBody.Sku)?.value?.let { signed ->
                    addAll(companySourceResources(it, signed.definition.prices))
                }
            }
            add(RecoveryResourceKey(RecoveryResourceKind.STOCK, route.warehouseId))
            definitions.values.forEach { sku ->
                add(RecoveryResourceKey(RecoveryResourceKind.STOCK, sku.skuId))
                add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, sku.productId))
                add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, sku.publicationId))
                sku.prices.forEach { price ->
                    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, price.ruleId))
                    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, price.tax.policyId))
                }
            }
        }
        // Canonical handler decoding already owns these immutable scalars. Copy the collection;
        // the returned quote retains no CommandReadView or client collection/backing storage.
        val lines = selection.lines.mapIndexed { idx, line ->
            Triple(line.copy(modifierIds = line.modifierIds.toList()), resolvedBaseQuantities[idx], pricing.getValue(line.itemId))
        }
        val categoryIdsBySku = definitions.mapValues { (_, sku) -> sku.productDefinition?.categoryIds.orEmpty().toSet() }
        val charges = selection.charges.map { it.toDomain() }
        return SelectedRetailQuote(view.scope, selection.channel.name, selection.currency, lines, categoryIdsBySku,
            route.warehouseId, cut, stock, resources, normalized, returnPolicyCapture, charges,
            selection.manualDiscountKind, selection.manualDiscountValue,
            selection.enteredPromoCodes.toList(), activePromotions?.record?.publication?.definition)
}

internal fun validateManualDiscountSelection(selection: LocalOrderSelectionV1): Boolean {
    val kind = selection.manualDiscountKind
    val value = selection.manualDiscountValue
    if ((kind == null) != (value == null)) return false
    if (kind != null && value != null) {
        when (kind) {
            LocalOrderManualDiscountKindV1.FIXED_MINOR -> if (value <= 0L) return false
            LocalOrderManualDiscountKindV1.PERCENT_BPS -> if (value !in 1L..10_000L) return false
        }
    }
    return true
}

internal fun manualDiscountBpsToPercentageRate(bps: Long): PercentageRate {
    require(bps in 1L..10_000L) { "Manual discount basis points out of range: $bps" }
    val whole = bps / 100L
    val frac = (bps % 100L).toString().padStart(2, '0')
    return PercentageRate.parse("$whole.$frac")
}

internal fun buildManualDiscountAdjustment(
    quoteId: DomainId,
    quoteRevision: Revision,
    currency: Currency,
    kind: LocalOrderManualDiscountKindV1?,
    value: Long?,
    portionIds: List<DomainId>,
    stacking: StackingPermission = StackingPermission.EXCLUSIVE,
): Pair<List<PriceAdjustment>, DiscountLimits> {
    if (kind == null || value == null) {
        return emptyList<PriceAdjustment>() to DiscountLimits.none(currency)
    }
    val limits = DiscountLimits(Money(currency, Long.MAX_VALUE), PercentageRate.parse("100"))
    val discountValue = when (kind) {
        LocalOrderManualDiscountKindV1.FIXED_MINOR -> {
            require(value > 0L) { "Fixed manual discount must be positive" }
            DiscountValue.FixedPayable(Money(currency, value))
        }
        LocalOrderManualDiscountKindV1.PERCENT_BPS -> DiscountValue.Percentage(manualDiscountBpsToPercentageRate(value))
    }
    val adjustmentId = pricingIdentity(
        "local.manual-discount/v1",
        listOf(quoteId.value, quoteRevision.value.toString()),
    )
    val adjustment = PriceAdjustment(
        adjustmentId = adjustmentId,
        ruleRevision = Revision(1),
        stage = AdjustmentStage.ORDER_OR_MANUAL_DISCOUNT,
        value = discountValue,
        eligiblePortions = portionIds.map { EligibleDiscountPortion(it) },
        limits = limits,
        stacking = stacking,
    )
    return listOf(adjustment) to limits
}

internal fun evaluateRetailPricingSnapshot(
    quoteId: DomainId,
    quoteRevision: Revision,
    currency: Currency,
    channel: String,
    at: UtcInstant,
    resolvedLines: List<ResolvedPriceLine>,
    portionFacts: List<PromotionPortionFacts>,
    charges: List<PricingCharge>,
    manualDiscountKind: LocalOrderManualDiscountKindV1?,
    manualDiscountValue: Long?,
    enteredPromoCodes: List<Code>,
    activeCatalog: LocalPromotionCatalogV1?,
): PricingSnapshot {
    val effectiveCatalog = activeCatalog?.takeIf {
        it.currency == currency &&
            at >= it.effectiveFrom &&
            (it.effectiveUntil == null || at < it.effectiveUntil) &&
            it.rules.isNotEmpty()
    }
    if (effectiveCatalog == null) {
        if (enteredPromoCodes.isNotEmpty()) {
            PosDiag.warn(
                component = "sales.quote",
                event = "selected_retail_quote_rejected",
                fields = mapOf("guard" to "promo_code_no_active_catalog", "channel" to channel, "currency" to currency.name),
            )
            throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR)
        }
        val (adjustments, basketLimits) = buildManualDiscountAdjustment(
            quoteId = quoteId,
            quoteRevision = quoteRevision,
            currency = currency,
            kind = manualDiscountKind,
            value = manualDiscountValue,
            portionIds = resolvedLines.map { it.portionId },
        )
        val linesWithLimits = resolvedLines.map { it.copy(discountLimits = basketLimits) }
        return try {
            OperationalPricingEngine.calculate(
                PricingRequest(
                    snapshotId = quoteId,
                    revision = quoteRevision,
                    currency = currency,
                    lines = linesWithLimits,
                    charges = charges,
                    adjustments = adjustments,
                    discountLimits = basketLimits,
                ),
            )
        } catch (failure: PricingRejectedException) {
            PosDiag.warn(
                component = "sales.quote",
                event = "selected_retail_quote_rejected",
                fields = mapOf(
                    "guard" to "pricing_engine_rejected",
                    "pricingFailure" to failure.failure.name,
                    "channel" to channel,
                    "currency" to currency.name,
                ),
            )
            throw LocalSalesQuoteUnavailable(
                if (failure.failure == PricingFailure.ARITHMETIC_OR_POSTING_LIMIT)
                    LocalSalesQuoteUnavailableReason.CAPACITY_REQUIRED
                else LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR,
            )
        }
    }
    val raisedLimits = DiscountLimits(Money(currency, Long.MAX_VALUE), PercentageRate.parse("100"))
    val linesWithLimits = resolvedLines.map { it.copy(discountLimits = raisedLimits) }
    val manualStacking = if (effectiveCatalog.manualStackingGroupIds.isNotEmpty()) {
        StackingPermission.EXPLICITLY_ALLOWED
    } else {
        StackingPermission.EXCLUSIVE
    }
    val (manualDiscounts, _) = buildManualDiscountAdjustment(
        quoteId = quoteId,
        quoteRevision = quoteRevision,
        currency = currency,
        kind = manualDiscountKind,
        value = manualDiscountValue,
        portionIds = resolvedLines.map { it.portionId },
        stacking = manualStacking,
    )
    val applicationIds = effectiveCatalog.rules.associate { rule ->
        rule.ruleId to pricingIdentity(
            "local.promotion.application/v1",
            listOf(quoteId.value, quoteRevision.value.toString(), effectiveCatalog.publicationId.value, rule.ruleId.value),
        )
    }
    val baseRequest = PricingRequest(
        snapshotId = quoteId,
        revision = quoteRevision,
        currency = currency,
        lines = linesWithLimits,
        charges = charges,
        adjustments = emptyList(),
        discountLimits = raisedLimits,
        promotionResolution = PromotionResolution.NONE,
    )
    val promoQuote = try {
        PromotionSelector.quote(
            PromotionSelectionRequest(
                pricing = baseRequest,
                portions = portionFacts,
                context = PromotionContext(
                    channel = Code.exact(channel),
                    effectiveAt = at,
                    enteredCodes = enteredPromoCodes.toSet(),
                ),
                groups = effectiveCatalog.domainGroups(),
                rules = effectiveCatalog.domainRules(),
                applicationIds = applicationIds,
                manualDiscounts = manualDiscounts,
                calculationGrants = effectiveCatalog.domainCalculationGrants(),
                profile = PromotionProfiles.GROUP_ORDERED_GREEDY_V1,
            ),
        )
    } catch (failure: PromotionRejectedException) {
        PosDiag.warn(
            component = "sales.quote",
            event = "selected_retail_quote_rejected",
            fields = mapOf(
                "guard" to "promotion_selector_rejected",
                "promotionFailure" to failure.failure.name,
                "channel" to channel,
                "currency" to currency.name,
            ),
        )
        val reason = when (failure.failure) {
            PromotionFailure.RESOURCE_LIMIT, PromotionFailure.ARITHMETIC_LIMIT ->
                LocalSalesQuoteUnavailableReason.CAPACITY_REQUIRED
            else -> LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR
        }
        throw LocalSalesQuoteUnavailable(reason)
    } catch (failure: PricingRejectedException) {
        PosDiag.warn(
            component = "sales.quote",
            event = "selected_retail_quote_rejected",
            fields = mapOf(
                "guard" to "promotion_pricing_rejected",
                "pricingFailure" to failure.failure.name,
                "channel" to channel,
                "currency" to currency.name,
            ),
        )
        throw LocalSalesQuoteUnavailable(
            if (failure.failure == PricingFailure.ARITHMETIC_OR_POSTING_LIMIT)
                LocalSalesQuoteUnavailableReason.CAPACITY_REQUIRED
            else LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR,
        )
    }
    if (enteredPromoCodes.isNotEmpty()) {
        val appliedCodes = promoQuote.selected.mapNotNull { it.rule.eligibility.requiredCode }.toSet()
        if (enteredPromoCodes.any { it !in appliedCodes }) {
            PosDiag.warn(
                component = "sales.quote",
                event = "selected_retail_quote_rejected",
                fields = mapOf("guard" to "promo_code_not_applied", "channel" to channel, "currency" to currency.name),
            )
            throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR)
        }
    }
    return promoQuote.pricing
}

internal fun resolveLineBaseQuantity(line: LocalOrderLineV1, sku: LocalPublishedSkuV1): Quantity? {
    if (line.quantity.scaled <= 0L) return null
    if ((line.conversionId == null) != (line.conversionRevision == null)) return null
    if (sku.tracking == LocalTrackingV1.SERIAL) {
        if (line.conversionId != null) return null
        if (line.quantity.unitId != sku.baseUnitId || line.quantity.scale != 0 || line.quantity.scaled != 1L) return null
        return line.quantity
    }
    if (line.serialId != null) return null
    val convId = line.conversionId
    val convRev = line.conversionRevision
    if (convId == null || convRev == null) {
        if (line.quantity.unitId != sku.baseUnitId || line.quantity.scale != sku.quantityScale) return null
        return line.quantity
    }
    val conversion = sku.conversions.singleOrNull {
        it.id == convId && it.revision == convRev &&
            it.sourceUnitId == line.quantity.unitId && it.targetUnitId == sku.baseUnitId
    } ?: return null
    val exactBaseFraction = line.quantity.toFraction() * conversion.rate.toFraction()
    val exactBaseScaled = try {
        exactBaseFraction.toScaledLongExact(sku.quantityScale)
    } catch (_: ArithmeticException) {
        return null
    }
    if (exactBaseScaled <= 0L) return null
    return Quantity(sku.baseUnitId, exactBaseScaled, sku.quantityScale)
}

private const val MAX_CAPTURED_PRICE_CONTEXTS: Int = 128

/** No view, mutable selection, catalogue row or stock cut survives this prepared refusal. */
private class LegacyRetailReturnPromiseRefusal(
    override val scope: BranchScope,
    resources: Set<RecoveryResourceKey>,
) : PreparedSalesQuote {
    override val recoveryResources: Set<RecoveryResourceKey> = resources.toSet()
    override fun quote(quoteId: DomainId, quoteRevision: Revision, at: UtcInstant): LocalSalesQuotedOrder {
        PosDiag.warn(
            component = "sales.quote",
            event = "selected_retail_quote_rejected",
            fields = mapOf("guard" to "legacy_return_promise_requires_normalized_quote"),
        )
        throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.RETURN_PROMISE_REQUIRES_NORMALIZED_QUOTE)
    }
}

private val EXACT_ZERO: ExactRational = ExactRational.ratio(0L, 1L)
private val EXACT_ONE: ExactRational = ExactRational.ratio(1L, 1L)

private class SelectedRetailQuote(
    override val scope: BranchScope,
    private val channel: String,
    private val currency: Currency,
    private val lines: List<Triple<com.ukkera.pos.sales.store.LocalOrderLineV1, Quantity, PreparedLocalSkuPricing>>,
    private val categoryIdsBySku: Map<DomainId, Set<DomainId>>,
    private val warehouseId: DomainId,
    private val cut: LocalStockReadCut?,
    private val stock: LocalStockRepository?,
    override val recoveryResources: Set<RecoveryResourceKey>,
    private val normalized: Boolean,
    private val returnPolicyCapture: LocalSalesReturnPolicyCaptureInputV2?,
    private val charges: List<PricingCharge> = emptyList(),
    private val manualDiscountKind: LocalOrderManualDiscountKindV1? = null,
    private val manualDiscountValue: Long? = null,
    private val enteredPromoCodes: List<Code> = emptyList(),
    private val activePromotions: LocalPromotionCatalogV1? = null,
) : PreparedSalesQuote {
    override fun manualDiscountLimitUse(): LimitUse.Proportional? {
        val kind = manualDiscountKind ?: return null
        val value = manualDiscountValue ?: return null
        if (value <= 0L) return null
        return try {
            var minTotalGross = EXACT_ZERO
            var maxTotalGross = EXACT_ZERO
            for ((line, baseQuantity, pricing) in lines) {
                val eligiblePrices = pricing.sku.prices.filter { price ->
                    (price.channel == null || price.channel == channel) &&
                        price.minimumQuantity.unitId == baseQuantity.unitId &&
                        price.minimumQuantity.scale == baseQuantity.scale &&
                        baseQuantity >= price.minimumQuantity &&
                        (price.maximumQuantityExclusive == null || baseQuantity < price.maximumQuantityExclusive)
                }
                if (eligiblePrices.isEmpty()) return null
                val pctChargeFactor = charges.filterIsInstance<PricingCharge.Percentage>()
                    .filter { line.portionId in it.eligiblePortionIds }
                    .fold(EXACT_ZERO) { acc, charge ->
                        acc + charge.rate.toFraction() * (EXACT_ONE + charge.tax.rate.toFraction())
                    }
                var lineMin: ExactRational? = null
                var lineMax: ExactRational? = null
                for (price in eligiblePrices) {
                    val unitCandidates = listOfNotNull(
                        price.unitPrice,
                        pricing.context(price.ruleId, price.effectiveFrom).branch?.unitPrice,
                    ).filter { it.currency == currency }
                    val taxRate = price.tax.rate.toFraction()
                    val factor = EXACT_ONE + taxRate + pctChargeFactor
                    for (unitPrice in unitCandidates) {
                        val entered = baseQuantity.toFraction() * unitPrice.toFraction()
                        val net = when (price.inclusion) {
                            TaxInclusion.EXCLUSIVE -> entered
                            TaxInclusion.INCLUSIVE -> entered / (EXACT_ONE + taxRate)
                        }
                        val gross = net * factor
                        if (lineMin == null || gross < lineMin) lineMin = gross
                        if (lineMax == null || gross > lineMax) lineMax = gross
                    }
                }
                if (lineMin == null || lineMax == null) return null
                minTotalGross += lineMin
                maxTotalGross += lineMax
            }
            val minTotalMinor = minTotalGross.roundHalfUp(currency.fractionDigits)
            val maxTotalMinor = maxTotalGross.roundHalfUp(currency.fractionDigits)
            if (minTotalMinor <= 0L || maxTotalMinor <= 0L) return null
            when (kind) {
                LocalOrderManualDiscountKindV1.FIXED_MINOR ->
                    LimitUse.Proportional(Money(currency, value), Money(currency, minTotalMinor))
                LocalOrderManualDiscountKindV1.PERCENT_BPS -> {
                    if (value !in 1L..10_000L) return null
                    val discountMinor = (maxTotalGross * ExactRational.ratio(value, 10_000L))
                        .roundHalfUp(currency.fractionDigits)
                    LimitUse.Proportional(Money(currency, discountMinor), Money(currency, maxTotalMinor))
                }
            }
        } catch (_: ArithmeticException) {
            null
        }
    }

    override fun quote(quoteId: DomainId, quoteRevision: Revision, at: UtcInstant): LocalSalesQuotedOrder {
        val selected = lines.map { (line, baseQuantity, pricing) ->
            val resolvedPrice = pricing.resolve(channel, baseQuantity, at)
            if (resolvedPrice.effectiveUnitPrice.currency != currency) {
                PosDiag.warn(
                    component = "sales.quote",
                    event = "selected_retail_quote_rejected",
                    fields = mapOf(
                        "guard" to "price_currency_mismatch",
                        "channel" to channel,
                        "expectedCurrency" to currency.name,
                        "priceCurrency" to resolvedPrice.effectiveUnitPrice.currency.name,
                    ),
                )
                throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR)
            }
            Triple(line, baseQuantity, resolvedPrice)
        }
        val resolved = selected.map { (line, baseQuantity, price) ->
            // priceRevision remains the company domain. The separately retained companion
            // identifies the exact policy/branch source without rewriting legacy snapshots.
            ResolvedPriceLine(line.lineId, line.portionId, price.company.revision, baseQuantity,
                price.effectiveUnitPrice, price.company.inclusion, price.company.tax)
        }
        val portionFacts = selected.map { (line, baseQuantity, _) ->
            PromotionPortionFacts(
                portionId = line.portionId,
                skuId = line.itemId,
                categoryIds = categoryIdsBySku[line.itemId].orEmpty(),
                availableQuantityForQuote = baseQuantity,
            )
        }
        val priced = evaluateRetailPricingSnapshot(
            quoteId = quoteId,
            quoteRevision = quoteRevision,
            currency = currency,
            channel = channel,
            at = at,
            resolvedLines = resolved,
            portionFacts = portionFacts,
            charges = charges,
            manualDiscountKind = manualDiscountKind,
            manualDiscountValue = manualDiscountValue,
            enteredPromoCodes = enteredPromoCodes,
            activeCatalog = activePromotions,
        )
        // The pricing engine orders its lines by portion ID. Use that order for the
        // paired stock demand while leaving the original submitted selection intact.
        if (normalized) return LocalSalesQuotedOrder(priced, RetailStockRequirements.normalized(
            lines.map { (line, baseQuantity, _) -> RetailStockDemandV2(line.portionId, line.itemId, warehouseId, baseQuantity, line.serialId) }
                .sortedBy { it.portionId.value }
        ), LocalSalesPriceSourceProfile.LOCAL_RETAIL_COMPANY_BRANCH_V2,
            selected.map { (line, _, price) -> price.provenance(line.lineId, line.portionId) }, returnPolicyCapture)
        val allocations = try {
            checkNotNull(stock).allocate(checkNotNull(cut), quoteId, quoteRevision, lines.map { (line, baseQuantity, _) ->
                LocalStockAllocationRequest(line.portionId, line.itemId, warehouseId, baseQuantity, line.serialId)
            }, at)
        } catch (failure: LocalStockRejected) {
            PosDiag.warn(
                component = "sales.quote",
                event = "selected_retail_quote_rejected",
                fields = mapOf(
                    "guard" to "legacy_stock_allocate_rejected",
                    "stockFailure" to failure.failure.name,
                    "channel" to channel,
                    "currency" to currency.name,
                ),
            )
            when (failure.failure) {
                LocalStockFailure.INSUFFICIENT_STOCK -> throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.INSUFFICIENT_STOCK)
                LocalStockFailure.BOUND_EXCEEDED -> throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.CAPACITY_REQUIRED)
                else -> throw failure
            }
        }
        return LocalSalesQuotedOrder(priced, RetailStockRequirements(allocations),
            LocalSalesPriceSourceProfile.LOCAL_RETAIL_COMPANY_BRANCH_V2,
            selected.map { (line, _, price) -> price.provenance(line.lineId, line.portionId) })
    }
}

/** Same priority-first pre-ID ranking as catalog's SKU-specific subset; ties never hide conflict. */
internal fun selectedRetailPrice(prices: List<LocalPriceV1>, channel: String, quantity: Quantity, at: UtcInstant): LocalPriceV1 {
    val eligible = prices.filter { price ->
        (price.channel == null || price.channel == channel) && price.minimumQuantity.unitId == quantity.unitId &&
            price.minimumQuantity.scale == quantity.scale && quantity >= price.minimumQuantity &&
            (price.maximumQuantityExclusive == null || quantity < price.maximumQuantityExclusive) &&
            at >= price.effectiveFrom && (price.effectiveUntil == null || at < price.effectiveUntil)
    }.sortedWith(compareByDescending<LocalPriceV1> { it.priority }
        .thenByDescending { it.channel != null }.thenByDescending { it.minimumQuantity }.thenBy { it.ruleId.value })
    val selected = eligible.firstOrNull() ?: run {
        PosDiag.warn(
            component = "sales.quote",
            event = "selected_retail_quote_rejected",
            fields = mapOf(
                "guard" to "no_effective_price",
                "channel" to channel,
                "priceCount" to prices.size.toString(),
                "channelMatches" to prices.count { it.channel == null || it.channel == channel }.toString(),
                "unitMatches" to prices.count { it.minimumQuantity.unitId == quantity.unitId }.toString(),
                "scaleMatches" to prices.count { it.minimumQuantity.scale == quantity.scale }.toString(),
                "qtyMatches" to prices.count {
                    it.minimumQuantity.unitId == quantity.unitId &&
                        it.minimumQuantity.scale == quantity.scale &&
                        quantity >= it.minimumQuantity &&
                        (it.maximumQuantityExclusive == null || quantity < it.maximumQuantityExclusive)
                }.toString(),
                "effectiveWindowMatches" to prices.count {
                    at >= it.effectiveFrom && (it.effectiveUntil == null || at < it.effectiveUntil)
                }.toString(),
            ),
        )
        throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.NO_EFFECTIVE_PRICE)
    }
    if (eligible.any { it.priority == selected.priority && (it.channel != null) == (selected.channel != null) &&
            it.minimumQuantity == selected.minimumQuantity &&
            (it.unitPrice != selected.unitPrice || it.inclusion != selected.inclusion || it.tax != selected.tax) }) {
        PosDiag.warn(
            component = "sales.quote",
            event = "selected_retail_quote_rejected",
            fields = mapOf(
                "guard" to "ambiguous_price",
                "channel" to channel,
                "eligibleCount" to eligible.size.toString(),
            ),
        )
        throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.AMBIGUOUS_PRICE)
    }
    return selected
}

/** Literal catalogue decoding, never a fabricated current view or a grant reconstructed from history. */
private class OriginalRetailCatalogue(private val source: LocalCommerceOriginalRead,
    private val signatures: CompanyPublicationSignatureVerifier) {
    val resources: MutableSet<RecoveryResourceKey> = mutableSetOf()
    suspend fun configuration(kind: String, id: DomainId): ConfigurationRecord? {
        val row = source.aggregate(LocalConfigurationProfile.key(kind, id)) ?: return null
        check(row.schema == LocalConfigurationProfile.schema(kind))
        val value = decodeValue(row.payload, ConfigurationRecord.serializer())
        check(value.scope == source.scope && value.id == id && value.kind == kind && value.revision.next() == row.generation &&
            encodeValue(value, ConfigurationRecord.serializer()) == row.payload)
        val bodyId = when (val body = value.body) {
            is ConfigurationBody.Sku -> {
                check(body.value.definition.company == source.scope.company())
                if (!signatures.verify(body.value.definition.company, body.value.signingKeyId,
                        LocalConfigurationCodec.canonicalPublication(body.value.definition), body.value.signatureHex))
                    throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.ORIGINAL_PUBLICATION_UNAVAILABLE)
                check(kind == LocalConfigurationProfile.SKU || kind == LocalConfigurationProfile.PUBLICATION)
                if (kind == LocalConfigurationProfile.SKU) body.value.definition.skuId else body.value.definition.publicationId
            }
            is ConfigurationBody.Warehouse -> { check(kind == LocalConfigurationProfile.WAREHOUSE); body.value.id }
            is ConfigurationBody.SalesRoute -> { check(kind == LocalConfigurationProfile.SALES_ROUTE); body.value.id }
            is ConfigurationBody.CatalogCursor -> { check(kind == LocalConfigurationProfile.CATALOG_CURSOR); source.scope.branchId }
            else -> error("sales.stock.unrequested_catalogue_source")
        }
        check(bodyId == id)
        return value
    }
    suspend fun <T> pricing(kind: String, id: DomainId, serializer: KSerializer<T>): Pair<LocalCommerceOriginalRow, T>? {
        val row = source.aggregate(LocalPricingProfile.key(kind, id)) ?: return null
        check(row.schema == LocalPricingProfile.schema(kind))
        val value = decodeValue(row.payload, serializer)
        check(encodeValue(value, serializer) == row.payload)
        return row to value
    }
    suspend fun event(skuId: DomainId, id: DomainId): Pair<LocalCommerceOriginalRow, PriceHistoryEventV1> {
        val row = checkNotNull(pricing(LocalPricingProfile.HISTORY_EVENT, id, PriceHistoryEventV1.serializer()))
        val value = row.second
        check(row.first.generation == Revision(1) && value.scope == source.scope && value.skuId == skuId && value.eventId == id &&
            (value.operationId.value == id.value ||
                (value.kind == PriceHistoryEventKind.COMPANY_PUBLICATION && value.companyPublicationId == id)) &&
            value.number.value >= 1 && (value.priorEventId == null) == (value.priorEventDigest == null) &&
            (value.number == Revision(1)) == (value.priorEventId == null))
        when (value.kind) {
            PriceHistoryEventKind.COMPANY_PUBLICATION, PriceHistoryEventKind.INDEXED_COMPANY_PUBLICATION ->
                check(value.companyPublicationId != null && value.policyPublicationId == null && value.branchChange == null)
            PriceHistoryEventKind.POLICY_ACTIVATION -> check(value.companyPublicationId == null && value.policyPublicationId != null && value.branchChange == null)
            PriceHistoryEventKind.BRANCH_CHANGE -> check(value.companyPublicationId == null && value.policyPublicationId == null && value.branchChange != null)
        }
        return row
    }
    suspend fun returnPublication(sku: LocalPublishedSkuV1): PreparedRetailReturnPublication {
        val published = checkNotNull(configuration(LocalConfigurationProfile.PUBLICATION, sku.publicationId))
        val row = checkNotNull(source.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, sku.publicationId)))
        check(row.generation == Revision(1) && published.revision == Revision(0) && published.signedSku().definition == sku)
        val head = checkNotNull(pricing(LocalPricingProfile.HISTORY_HEAD, sku.skuId, PriceHistoryHeadV1.serializer()))
        check(head.second.scope == source.scope && head.second.skuId == sku.skuId && head.second.count == head.first.generation)
        val dependencies = mutableSetOf(priceResource(sku.skuId), priceResource(head.second.eventId))
        var id = head.second.eventId; var digest = head.second.eventDigest; var number = head.second.count
        var visited = 0
        while (true) {
            check(visited++ < MAX_RETURN_PROMISE_HISTORY_STEPS) { "sales.return.original_publication_history_capacity" }
            val event = event(sku.skuId, id)
            check(event.first.digest == digest && event.second.number == number)
            dependencies += priceResource(id)
            if (event.second.kind == PriceHistoryEventKind.COMPANY_PUBLICATION && event.second.companyPublicationId == sku.publicationId) {
                val producer = (source.original(event.second.operationId) as? RetainedOriginalV2.Legacy)?.evidence
                    ?: error("sales.return.original_publication_producer_missing")
                requireRetailPublicationProducer(producer, source.scope, row.key, row.generation, row.schema, row.payload, row.digest,
                    event.first.payload, event.first.digest)
                val reference = LocalReturnCaseSourceReferenceV1(row.key.kind, row.key.id, row.schema, row.generation, row.digest,
                    producer.operationId, producer.originalActorId, producer.command.name, producer.command.version)
                val descriptor = returnPromiseDescriptor(sku.returnPromise)
                val publication = LocalSalesReturnPublicationV2(sku.skuId, sku.skuRevision, published.signedSku().signingKeyId, reference,
                    if (descriptor == null) LocalSalesReturnPromiseStateV2.SIGNED_ABSENT else LocalSalesReturnPromiseStateV2.SIGNED_PRESENT, descriptor)
                return PreparedRetailReturnPublication(publication, dependencies + companySourceResources(published, emptyList()) +
                    returnPolicyPublicationResources(publication))
            }
            id = checkNotNull(event.second.priorEventId) { "sales.return.original_installation_unavailable" }
            digest = checkNotNull(event.second.priorEventDigest)
            number = Revision(number.value - 1)
        }
    }
    suspend fun skuPrices(sku: LocalPublishedSkuV1): Map<DomainId, OriginalPriceContext> {
        val index = pricing(LocalPricingProfile.HISTORY_INDEX, source.scope.branchId, PriceHistoryIndexV1.serializer())?.second
        if (index != null) check(index.scope == source.scope && (index.capturedCursorRevision == null) == (index.capturedCursorDigest == null) &&
            (index.state == PriceHistoryIndexState.COMPLETE || index.afterPublicationId != null || index.indexedPublications == Revision(0)))
        resources += setOf(priceResource(source.scope.branchId), priceResource(sku.skuId), priceResource(sku.publicationId))
        val result = linkedMapOf<DomainId, OriginalPriceContext>()
        for (company in sku.prices) {
            val rule = company.ruleId
            val contextId = priceContextId(source.scope.company(), sku.skuId, rule)
            resources += setOf(priceResource(contextId), priceResource(rule))
            val waterRow = pricing(LocalPricingProfile.COMPANY_HIGH_WATER, contextId, PriceHighWaterV1.serializer())
            val water = waterRow?.second
            if (water != null) {
                check(water.scope == source.scope && water.skuId == sku.skuId && water.ruleId == rule && water.price.ruleId == rule)
                val published = checkNotNull(configuration(LocalConfigurationProfile.PUBLICATION, water.publicationId))
                val definition = published.signedSku().definition
                check(definition.skuId == sku.skuId && definition.prices.single { it.ruleId == rule } == water.price)
                resources += companySourceResources(published, listOf(water.price)) + priceResource(contextId)
            }
            if (index?.state == PriceHistoryIndexState.COMPLETE) check(water?.price == company)
            val policyRow = pricing(LocalPricingProfile.POLICY_CURRENT, contextId, PricePolicyActivationV1.serializer())
            val activation = policyRow?.second
            var policy: PricePolicyPublicationV1? = null
            if (activation != null) {
                check(activation.scope == source.scope && activation.skuId == sku.skuId && activation.ruleId == rule)
                val publication = checkNotNull(pricing(LocalPricingProfile.POLICY_PUBLICATION, activation.publicationId, PricePolicyPublicationV1.serializer()))
                policy = publication.second
                val signed = policy.signed; val definition = signed.definition
                check(publication.first.generation == Revision(1) && policy.scope == source.scope && definition.company == source.scope.company() &&
                    definition.publicationId == activation.publicationId && definition.skuId == sku.skuId && definition.ruleId == rule &&
                    signatures.verify(definition.company, signed.signingKeyId, LocalPricingCodec.canonicalPolicy(definition), signed.signatureHex) &&
                    activation.definitionDigest == sha256(LocalPricingCodec.canonicalPolicy(definition)) &&
                    definition.authorizationReferenceQuantity.unitId == sku.baseUnitId && definition.authorizationReferenceQuantity.scale == sku.quantityScale)
                val history = event(sku.skuId, activation.eventId).second
                check(history.kind == PriceHistoryEventKind.POLICY_ACTIVATION && history.policyPublicationId == activation.publicationId &&
                    history.actorId == activation.activatedBy && history.recordedAt == activation.activatedAt)
                resources += setOf(priceResource(contextId), priceResource(activation.eventId), priceResource(activation.activatedBy),
                    priceResource(definition.entryId), priceResource(definition.publicationId), priceResource(policy.receivedBy), priceResource(signed.signingKeyId))
            }
            val branchRow = pricing(LocalPricingProfile.OVERRIDE_CURRENT, contextId, BranchPriceHeadV1.serializer())
            val head = branchRow?.second
            var change: PriceBranchChangeV1? = null
            if (head != null) {
                check(index?.state == PriceHistoryIndexState.COMPLETE && head.scope == source.scope && head.skuId == sku.skuId &&
                    head.ruleId == rule && head.revision == checkNotNull(branchRow).first.generation)
                val history = event(sku.skuId, head.eventId)
                check(history.first.digest == head.eventDigest && history.second.kind == PriceHistoryEventKind.BRANCH_CHANGE)
                change = checkNotNull(history.second.branchChange)
                check(change.ruleId == rule && change.overrideRevision == head.revision && change.authorizationReferenceQuantity.scaled > 0 &&
                    change.authorizationBase.currency == company.unitPrice.currency && change.authorizationBase.minor > 0 &&
                    change.authorizationDeviation.currency == company.unitPrice.currency && change.authorizationDeviation.minor >= 0 &&
                    (change.unitPrice == null || change.unitPrice.currency == company.unitPrice.currency && change.unitPrice.amount >= com.ukkera.pos.types.ExactDecimal.parse("0")) &&
                    (change.effectiveUntil == null || change.effectiveUntil > change.effectiveFrom) && history.second.actionApprovalId == null)
                resources += setOf(priceResource(contextId), priceResource(head.eventId), priceResource(history.second.actorId),
                    priceResource(change.companyPublicationId), priceResource(change.policyEntryId), priceResource(change.policyPublicationId))
            }
            result[rule] = OriginalPriceContext(activation, policy, head, change)
        }
        return result
    }
}
private data class OriginalPriceContext(val activation: PricePolicyActivationV1?, val policy: PricePolicyPublicationV1?,
    val head: BranchPriceHeadV1?, val branch: PriceBranchChangeV1?) {
    fun applied(company: LocalPriceV1, at: UtcInstant): Boolean {
        val definition = policy?.signed?.definition
        return branch?.unitPrice != null && activation != null && definition != null && definition.branchOverridesEnabled &&
            branch.companyPriceRevision == company.revision && branch.companyPriceDigest == localPriceDigest(company) &&
            at >= company.effectiveFrom && (company.effectiveUntil == null || at < company.effectiveUntil) &&
            branch.policyEntryId == definition.entryId && branch.policyEntryRevision == definition.revision &&
            branch.policyEntryDigest == activation.definitionDigest && at >= definition.effectiveFrom &&
            (definition.effectiveUntil == null || at < definition.effectiveUntil) && at >= branch.effectiveFrom &&
            (branch.effectiveUntil == null || at < branch.effectiveUntil)
    }
}

private suspend fun requireOriginalRetailQuote(source: LocalCommerceOriginalSources, selection: LocalOrderSelectionV1,
    actual: LocalSalesQuotedOrder, signatures: CompanyPublicationSignatureVerifier): Set<RecoveryResourceKey> {
    check(actual.stockRequirements.normalized)
    return originalRetailQuote(source, selection, actual.quote.snapshotId, actual.quote.revision, signatures, actual).second
}

/** Same complete catalogue/price/promise program for retained equality and native BEFORE
 * reconstruction. The latter has no retained proposal spool and never substitutes today's rows. */
internal suspend fun originalRetailQuote(source: LocalCommerceOriginalRead, selection: LocalOrderSelectionV1,
    quoteId: DomainId, quoteRevision: Revision, signatures: CompanyPublicationSignatureVerifier,
    actual: LocalSalesQuotedOrder?): Pair<LocalSalesQuotedOrder, Set<RecoveryResourceKey>> {
    check(selection.lines.size in 1..256 && selection.lines.map { it.portionId }.distinct().size == selection.lines.size &&
        selection.serviceContextId == null &&
        selection.charges.all { it !is LocalOrderChargeSelectionV1.Fixed || it.amount.currency == selection.currency } &&
        validateManualDiscountSelection(selection))
    val catalogue = OriginalRetailCatalogue(source, signatures)
    val cursor = checkNotNull(catalogue.configuration(LocalConfigurationProfile.CATALOG_CURSOR, source.scope.branchId))
    check(cursor.body is ConfigurationBody.CatalogCursor && cursor.revision == selection.expectedCatalogRevision)
    val routeId = checkNotNull(source.claim(salesRouteClaim(selection.activity, selection.channel)))
    val routeRecord = checkNotNull(catalogue.configuration(LocalConfigurationProfile.SALES_ROUTE, routeId))
    val route = (routeRecord.body as ConfigurationBody.SalesRoute).value
    check(route.active && route.activity == selection.activity && route.channel == selection.channel)
    val warehouseRecord = checkNotNull(catalogue.configuration(LocalConfigurationProfile.WAREHOUSE, route.warehouseId))
    check((warehouseRecord.body as ConfigurationBody.Warehouse).value.active)
    val definitions = linkedMapOf<DomainId, LocalPublishedSkuV1>()
    val contexts = linkedMapOf<DomainId, Map<DomainId, OriginalPriceContext>>()
    val resources = catalogue.resources
    for (record in listOf(cursor, routeRecord, warehouseRecord)) resources += setOf(priceResource(record.id), priceResource(record.authorizedBy))
    resources += RecoveryResourceKey(RecoveryResourceKind.STOCK, route.warehouseId)
    val activePromotions = readOriginalActivePromotionCatalog(source, signatures)
    resources += activePromotions?.resources.orEmpty()
    val resolved = mutableListOf<ResolvedPriceLine>()
    val portionFacts = mutableListOf<PromotionPortionFacts>()
    val provenance = mutableListOf<LocalSalesPriceSourceV2>()
    val demands = mutableListOf<RetailStockDemandV2>()
    val seenSerials = mutableSetOf<DomainId>()
    for (line in selection.lines) {
        check(line.quantity.scaled > 0 && line.modifierIds.isEmpty() && (line.variantId == null || line.variantId == line.itemId))
        val serialId = line.serialId
        if (serialId != null) check(seenSerials.add(serialId))
        val sku = definitions[line.itemId] ?: run {
            val record = checkNotNull(catalogue.configuration(LocalConfigurationProfile.SKU, line.itemId))
            val value = record.signedSku().definition
            resources += companySourceResources(record, value.prices)
            resources += RecoveryResourceKey(RecoveryResourceKind.STOCK, value.skuId)
            definitions[line.itemId] = value
            contexts[line.itemId] = catalogue.skuPrices(value)
            value
        }
        check(sku.active && sku.canSell && sku.fulfillment == LocalFulfillmentV1.RETAIL &&
            sku.tracking in setOf(LocalTrackingV1.QUANTITY, LocalTrackingV1.LOT, LocalTrackingV1.SERIAL))
        val baseQuantity = checkNotNull(resolveLineBaseQuantity(line, sku))
        val company = selectedRetailPrice(sku.prices, selection.channel.name, baseQuantity, source.recordedAt)
        val context = contexts.getValue(sku.skuId).getValue(company.ruleId)
        val applied = context.applied(company, source.recordedAt)
        val effective = if (applied) checkNotNull(context.branch?.unitPrice) else company.unitPrice
        check(effective.currency == selection.currency)
        val definition = context.policy?.signed?.definition
        resolved += ResolvedPriceLine(line.lineId, line.portionId, company.revision, baseQuantity, effective, company.inclusion, company.tax)
        portionFacts += PromotionPortionFacts(
            portionId = line.portionId,
            skuId = line.itemId,
            categoryIds = sku.productDefinition?.categoryIds.orEmpty().toSet(),
            availableQuantityForQuote = baseQuantity,
        )
        provenance += LocalSalesPriceSourceV2(source.scope, line.lineId, line.portionId, sku.skuId, sku.publicationId, company.ruleId,
            company.revision, localPriceDigest(company), company.unitPrice, effective, definition?.entryId, definition?.revision,
            definition?.publicationId, context.activation?.definitionDigest, if (applied) context.head?.eventId else null,
            if (applied) context.head?.revision else null)
        demands += RetailStockDemandV2(line.portionId, line.itemId, route.warehouseId, baseQuantity, line.serialId)
    }
    val expectedCapture = if (definitions.values.none { it.returnPromise != null }) null else {
        val captured = definitions.values.map { catalogue.returnPublication(it) }
        captured.forEach { resources += it.resources }
        LocalSalesReturnPolicyCaptureInputV2(selection.lines.map { line ->
            LocalSalesReturnPortionCaptureV2(line.lineId, line.portionId, definitions.getValue(line.itemId).publicationId)
        }.sortedBy { it.portionId.value }, captured.map { it.publication }.sortedBy { it.publicationId.value })
    }
    if (actual != null) check(actual.returnPolicyCapture == expectedCapture) { "sales.return.original_quote_capture_mismatch" }
    val quote = evaluateRetailPricingSnapshot(
        quoteId = quoteId,
        quoteRevision = quoteRevision,
        currency = selection.currency,
        channel = selection.channel.name,
        at = source.recordedAt,
        resolvedLines = resolved,
        portionFacts = portionFacts,
        charges = selection.charges.map { it.toDomain() },
        manualDiscountKind = selection.manualDiscountKind,
        manualDiscountValue = selection.manualDiscountValue,
        enteredPromoCodes = selection.enteredPromoCodes,
        activeCatalog = activePromotions?.record?.publication?.definition,
    )
    val quoted = LocalSalesQuotedOrder(quote, RetailStockRequirements.normalized(
        demands.sortedBy { it.portionId.value }
    ), LocalSalesPriceSourceProfile.LOCAL_RETAIL_COMPANY_BRANCH_V2, provenance, expectedCapture)
    if (actual != null) check(StoredPricingSnapshotCodec.encode(quote) == StoredPricingSnapshotCodec.encode(actual.quote) &&
        actual.priceSourceProfile == LocalSalesPriceSourceProfile.LOCAL_RETAIL_COMPANY_BRANCH_V2 &&
        actual.priceSources.sortedBy { it.portionId.value } == provenance.sortedBy { it.portionId.value } &&
        actual.stockRequirements.normalizedLines == quoted.stockRequirements.normalizedLines)
    return quoted to resources.toSet()
}

/**
 * Actual food side of the same normalized-commerce profile. Existing recipe/pricing current
 * readers remain the implementation; original verification consumes literal rows/real original
 * handles rather than pretending a historical body is a current CommandReadView or grant.
 */
public class LocalCatalogFoodStockSource(private val signatures: CompanyPublicationSignatureVerifier) :
    TransactionFoodStockSource, TransactionFoodRecipeQuotationVerificationSourceV1, TransactionFoodRecipeRoutingVerificationSource {
    private val activityAuthority = LocalCatalogFoodActivityAuthority(signatures)
    override suspend fun prepareActivity(view: CommandReadView, activity: LocalSalesActivity): PreparedFoodActivityAdmission =
        activityAuthority.prepare(view, activity)
    override suspend fun requireOriginalActivity(sources: LocalCommerceOriginalSources,
        activity: LocalSalesActivity): Set<RecoveryResourceKey> = activityAuthority.requireOriginal(sources, activity)
    override suspend fun observeReservationAuthority(view: CommandReadView, lines: List<LocalStockAllocationRequest>): Set<RecoveryResourceKey> =
        observeCommerceReservationAuthority(view, lines, signatures)
    override suspend fun requireOriginalReservationAuthority(sources: LocalCommerceOriginalSources,
        line: com.ukkera.pos.inventory.store.LocalStockDemandLine): Set<RecoveryResourceKey> =
        originalCommerceReservationAuthority(sources, line, signatures)
    private val current = LocalCatalogFoodSource(signatures)
    override suspend fun prepareSelectionPreview(view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
        catalogRevision: Revision, portions: List<LocalFoodPortionSelectionV1>): PreparedFoodSelectionPreviewV1? =
        current.prepareSelectionPreview(view, activity, service, catalogRevision, portions)
    override suspend fun prepareRouting(view: CommandReadView,
        quotation: LocalFoodRecipeQuotationV1): PreparedFoodRecipeRouting? =
        current.prepareRouting(view, quotation)
    override suspend fun requireOriginalRouting(sources: LocalCommerceOriginalSources,
        quotation: LocalFoodRecipeQuotationV1, snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> =
        originalFoodRouting(sources, signatures, quotation, snapshot)
    override suspend fun prepareQuotation(view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
        catalogRevision: Revision, portions: List<LocalFoodPortionSelectionV1>): PreparedFoodRecipeQuotationBatchV1? {
        val observed = FoodCatalogueResourceRead(view)
        val prepared = current.prepareQuotation(observed, activity, service, catalogRevision, portions) ?: return null
        return object : PreparedFoodRecipeQuotationBatchV1 {
            override val scope: BranchScope = prepared.scope
            override val recoveryResources: Set<RecoveryResourceKey> = prepared.recoveryResources + observed.resources
            override fun quote(batchId: DomainId, observedAt: UtcInstant): LocalFoodRecipeQuotationBatchV1 =
                prepared.quote(batchId, observedAt)
        }
    }
    override suspend fun requireHistoricalQuotation(view: CommandReadView, quotation: LocalFoodRecipeQuotationV1) {
        val observed = FoodCatalogueResourceRead(view)
        current.requireHistoricalQuotation(observed, quotation)
        (view as? LocalCommerceResourceCollector)?.observeRecoveryResources(observed.resources)
    }
    override suspend fun requireOriginalHistoricalQuotation(sources: LocalCommerceOriginalSources,
        quotation: LocalFoodRecipeQuotationV1): Set<RecoveryResourceKey> =
        originalFoodQuotationHistorical(sources, signatures, quotation)
    override suspend fun requireOriginalQuotation(sources: LocalCommerceOriginalSources, activity: LocalSalesActivity,
        service: LocalFoodServiceV1, catalogRevision: Revision, selections: List<LocalFoodPortionSelectionV1>,
        quoted: LocalFoodRecipeQuotationBatchV1): Set<RecoveryResourceKey> =
        originalFoodQuotation(sources, signatures, activity, service, catalogRevision, selections, quoted)
    override suspend fun prepareKitchenExecution(view: CommandReadView, activity: LocalSalesActivity,
        service: LocalFoodServiceV1, snapshots: List<LocalFoodRecipeSnapshotV1>): PreparedMutationAdmissionRestriction? =
        current.prepareKitchenExecution(view, activity, service, snapshots)
    override suspend fun prepare(view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
        catalogRevision: Revision, portions: List<LocalFoodPortionSelectionV1>): PreparedFoodRecipeBatchV1? {
        val observed = FoodCatalogueResourceRead(view)
        val prepared = current.prepare(observed, activity, service, catalogRevision, portions) ?: return null
        return object : PreparedFoodRecipeBatchV1 {
            override val scope: BranchScope = prepared.scope
            override val recoveryResources: Set<RecoveryResourceKey> = prepared.recoveryResources + observed.resources
            override fun quote(batchId: DomainId, at: UtcInstant): LocalFoodQuotedBatchV1 = prepared.quote(batchId, at)
        }
    }
    override suspend fun currentForSend(view: CommandReadView, snapshot: LocalFoodRecipeSnapshotV1): Boolean {
        val observed = FoodCatalogueResourceRead(view)
        val current = current.currentForSend(observed, snapshot)
        if (current) (view as? LocalCommerceResourceCollector)?.observeRecoveryResources(observed.resources)
        return current
    }
    override suspend fun requireHistorical(view: CommandReadView, snapshot: LocalFoodRecipeSnapshotV1) {
        val observed = FoodCatalogueResourceRead(view)
        current.requireHistorical(observed, snapshot)
        (view as? LocalCommerceResourceCollector)?.observeRecoveryResources(observed.resources)
    }
    override suspend fun requireOriginalHistorical(sources: LocalCommerceOriginalSources,
        snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> = OriginalFoodCatalogue(sources, signatures).let {
        it.historical(snapshot); it.resources.toSet()
    }
    override suspend fun requireOriginalCurrentForSend(sources: LocalCommerceOriginalSources,
        snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> = OriginalFoodCatalogue(sources, signatures).let {
        it.current(snapshot); it.resources.toSet()
    }
    override suspend fun requireOriginalQuote(sources: LocalCommerceOriginalSources, activity: LocalSalesActivity,
        service: LocalFoodServiceV1, catalogRevision: Revision, selections: List<LocalFoodPortionSelectionV1>,
        quoted: LocalFoodQuotedBatchV1): Set<RecoveryResourceKey> = originalFoodQuote(sources, signatures, activity, service, catalogRevision, selections, quoted)
    override fun requireLegacyRecipe(snapshot: LocalFoodRecipeSnapshotV1, scope: BranchScope): Unit = requireSignedFoodSnapshot(snapshot, scope, signatures)
}

private val foodConfigurationKinds: Set<String> = setOf(LocalFoodConfigurationProfileV1.RECIPE,
    LocalFoodConfigurationProfileV1.PUBLICATION, LocalFoodConfigurationProfileV1.ROUTE, LocalFoodConfigurationProfileV1.STATION,
    LocalFoodConfigurationProfileV1.VERSION)
private fun foodCatalogueLiteralResources(key: AggregateKey, payload: StoredBytes): Set<RecoveryResourceKey> = when {
    key.kind in foodConfigurationKinds -> {
        val value = decodeValue(payload, FoodConfigurationRecordV1.serializer())
        foodConfigurationResources(value) + foodConfigResource(key.id) +
            listOfNotNull((value.request as? LocalFoodConfigurationRequestV1.InstallRecipe)?.recipe?.signingKeyId?.let(::foodConfigResource))
    }
    key.kind in setOf(LocalConfigurationProfile.SKU, LocalConfigurationProfile.PUBLICATION, LocalConfigurationProfile.WAREHOUSE,
        LocalConfigurationProfile.CATALOG_CURSOR) -> {
        val value = decodeValue(payload, ConfigurationRecord.serializer())
        if (value.body is ConfigurationBody.Sku) companySourceResources(value, emptyList())
        else setOf(foodConfigResource(key.id), foodConfigResource(value.authorizedBy))
    }
    else -> emptySet() // Actual pricing helper supplies its separately typed full dependencies.
}
/** This is a forwarding decorator of the ACTUAL loan, not an original-view adapter. */
internal class FoodCatalogueResourceRead(private val borrowed: CommandReadView) : CommandReadView {
    val resources: MutableSet<RecoveryResourceKey> = mutableSetOf()
    override val scope: BranchScope get() = borrowed.scope
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = borrowed.aggregate(key).also { row ->
        if (row != null) resources += foodCatalogueLiteralResources(key, row.payload)
    }
    override suspend fun claim(key: ClaimKey): DomainId? = borrowed.claim(key)
    override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = borrowed.retainedCommand(operationId)
    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage = borrowed.aggregateKeys(kind, after, limit)
    override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage = borrowed.claimKeys(namespace, prefix, after, limit)
}
private class OriginalFoodCatalogue(val source: LocalCommerceOriginalSources,
    private val signatures: CompanyPublicationSignatureVerifier) {
    val common = OriginalRetailCatalogue(source, signatures)
    val resources: MutableSet<RecoveryResourceKey> = mutableSetOf()
    suspend fun configuration(kind: String, id: DomainId): ConfigurationRecord {
        val value = checkNotNull(common.configuration(kind, id))
        val row = checkNotNull(source.aggregate(AggregateKey(kind, id)))
        resources += foodCatalogueLiteralResources(row.key, row.payload)
        return value
    }
    suspend fun food(kind: String, id: DomainId): Pair<LocalCommerceOriginalRow, FoodConfigurationRecordV1> {
        check(kind in foodConfigurationKinds)
        val row = checkNotNull(source.aggregate(LocalFoodConfigurationProfileV1.key(kind, id)))
        check(row.schema == LocalFoodConfigurationProfileV1.schema(kind))
        val record = decodeValue(row.payload, FoodConfigurationRecordV1.serializer())
        check(record.scope == source.scope && encodeValue(record, FoodConfigurationRecordV1.serializer()) == row.payload)
        if (kind == LocalFoodConfigurationProfileV1.VERSION) check(row.generation == Revision(1) && id.value == record.operationId.value)
        else if (kind == LocalFoodConfigurationProfileV1.PUBLICATION) check(row.generation == Revision(1) &&
            (record.request as? LocalFoodConfigurationRequestV1.InstallRecipe)?.recipe?.definition?.publicationId == id)
        else check(record.id == id && record.kind == kind && record.revision == row.generation)
        val original = (source.original(record.operationId) as? RetainedOriginalV2.Legacy)?.evidence
            ?: error("food.stock.catalog_original_missing")
        requireFoodConfigurationProducer(original, signatures)
        check(original.scope == source.scope && original.aggregateWrites.single { it.key == row.key }.let {
            it.storageGeneration == row.generation && it.schema == row.schema && it.payload == row.payload && it.payloadDigest == row.digest
        })
        when (val request = record.request) {
            is LocalFoodConfigurationRequestV1.InstallRecipe -> check(source.claim(ClaimKey(LocalFoodConfigurationProfileV1.CLAIM,
                "publication/${request.recipe.definition.publicationId.value}")) == request.recipe.definition.recipeId)
            is LocalFoodConfigurationRequestV1.Route -> check(source.claim(foodRouteClaim(request.route.recipeId, request.route.activity, request.route.channel)) == request.route.id)
            is LocalFoodConfigurationRequestV1.Station -> Unit
        }
        resources += foodCatalogueLiteralResources(row.key, row.payload)
        return row to record
    }
    suspend fun historicalQuotation(quotation: LocalFoodRecipeQuotationV1) {
        val signed = requireSignedFoodQuotation(quotation, source.scope, signatures)
        val skus = linkedMapOf<DomainId, LocalPublishedSkuV1>()
        val skuReferences = linkedMapOf<DomainId, LocalFoodSourceReferenceV1>()
        var recipeReference: LocalFoodSourceReferenceV1? = null
        for (reference in quotation.sources) {
            when (reference.kind) {
                LocalFoodConfigurationProfileV1.PUBLICATION -> {
                    val (row, record) = food(reference.kind, reference.id)
                    val publication = (record.request as? LocalFoodConfigurationRequestV1.InstallRecipe)?.recipe
                        ?: error("food.quotation.original_recipe_history_kind")
                    val actual = LocalFoodSourceReferenceV1(row.key.kind, row.key.id, row.generation, row.digest,
                        record.actorId, publication.signingKeyId, record.operationId)
                    check(recipeReference == null && reference == actual && publication == signed)
                    recipeReference = actual
                }
                LocalConfigurationProfile.PUBLICATION -> {
                    val record = configuration(reference.kind, reference.id)
                    val row = checkNotNull(source.aggregate(AggregateKey(reference.kind, reference.id)))
                    val publication = record.signedSku()
                    val actual = LocalFoodSourceReferenceV1(row.key.kind, row.key.id, row.generation, row.digest,
                        record.authorizedBy, publication.signingKeyId)
                    check(row.generation == Revision(1) && reference == actual)
                    check(skus.put(publication.definition.skuId, publication.definition) == null)
                    skuReferences[publication.definition.skuId] = actual
                }
                else -> error("food.quotation.original_history_kind")
            }
        }
        val recipe = signed.definition
        val choice = recipe.choices.single { it.id == quotation.choiceId }
        val ids = (listOf(recipe.outputSkuId, choice.pricingSkuId) + choice.ingredients.map { it.skuId }).distinct()
        check(skus.keys == ids.toSet() && validFoodDefinition(recipe.copy(choices = listOf(choice)), skus))
        requireFoodQuotationProjection(quotation, foodRecipeQuotation(quotation.portionId, quotation.activity,
            quotation.channel, signed, choice, listOf(checkNotNull(recipeReference)) + ids.map { skuReferences.getValue(it) }))
    }
    suspend fun historical(snapshot: LocalFoodRecipeSnapshotV1) {
        requireSignedFoodSnapshot(snapshot, source.scope, signatures)
        val configurations = mutableListOf<FoodConfigurationRecordV1>()
        val skus = linkedMapOf<DomainId, LocalPublishedSkuV1>()
        for (reference in snapshot.sources) {
            val key = AggregateKey(reference.kind, reference.id)
            when (reference.kind) {
                LocalFoodConfigurationProfileV1.PUBLICATION, LocalFoodConfigurationProfileV1.VERSION -> {
                    val (row, record) = food(reference.kind, reference.id)
                    check(row.generation == reference.revision && row.digest == reference.digest && record.operationId == reference.operationId &&
                        record.actorId == reference.authorizedBy &&
                        (record.request as? LocalFoodConfigurationRequestV1.InstallRecipe)?.recipe?.signingKeyId == reference.signingKeyId)
                    check(if (reference.kind == LocalFoodConfigurationProfileV1.PUBLICATION)
                        reference.id == snapshot.publicationId && record.request is LocalFoodConfigurationRequestV1.InstallRecipe
                    else record.request is LocalFoodConfigurationRequestV1.Route || record.request is LocalFoodConfigurationRequestV1.Station)
                    configurations += record
                }
                LocalConfigurationProfile.PUBLICATION -> {
                    val record = configuration(reference.kind, reference.id)
                    val row = checkNotNull(source.aggregate(key))
                    check(row.generation == reference.revision && row.digest == reference.digest && reference.operationId == null &&
                        record.authorizedBy == reference.authorizedBy && record.signedSku().signingKeyId == reference.signingKeyId)
                    val sku = record.signedSku().definition
                    check(skus.put(sku.skuId, sku) == null)
                }
                else -> error("food.stock.original_catalog_kind")
            }
        }
        val recipe = (configurations.single { it.request is LocalFoodConfigurationRequestV1.InstallRecipe }.request as LocalFoodConfigurationRequestV1.InstallRecipe).recipe
        check(LocalFoodConfigurationCodecV1.signedPublication(recipe) == snapshot.signedPublication)
        val choice = recipe.definition.choices.single { it.id == snapshot.choiceId }
        check(skus.keys == (listOf(snapshot.outputSkuId, snapshot.pricingSkuId) + snapshot.ingredients.map { it.skuId }).toSet() &&
            validFoodDefinition(recipe.definition.copy(choices = listOf(choice)), skus))
        val routeRecord = configurations.single { it.request is LocalFoodConfigurationRequestV1.Route }
        val route = (routeRecord.request as LocalFoodConfigurationRequestV1.Route).route
        check(routeRecord.operationId.value == snapshot.routeVersionId.value && route.active && route.recipeId == snapshot.recipeId &&
            route.recipeRevision == snapshot.recipeRevision && route.warehouseId == snapshot.warehouseId &&
            route.activity == snapshot.activity && route.channel == snapshot.channel)
        val stations = configurations.filter { it.request is LocalFoodConfigurationRequestV1.Station }
        check(stations.size == snapshot.routes.size)
        for (station in snapshot.routes) {
            check(route.targets.single { it.routeKey == station.routeKey }.stationId == station.stationId)
            val record = stations.single { it.id == station.stationId }
            val definition = (record.request as LocalFoodConfigurationRequestV1.Station).station
            check(record.revision == station.stationRevision && definition.mode == station.mode && definition.active)
        }
    }
    suspend fun current(snapshot: LocalFoodRecipeSnapshotV1) {
        historical(snapshot)
        val recipe = (food(LocalFoodConfigurationProfileV1.RECIPE, snapshot.recipeId).second.request as LocalFoodConfigurationRequestV1.InstallRecipe).recipe.definition
        check(recipe.active && recipe.revision == snapshot.recipeRevision && recipe.publicationId == snapshot.publicationId)
        for (reference in snapshot.sources.filter { it.kind == LocalFoodConfigurationProfileV1.VERSION }) {
            val version = food(reference.kind, reference.id).second
            val latest = food(version.kind, version.id).second
            check(latest.operationId == version.operationId)
            when (val request = latest.request) {
                is LocalFoodConfigurationRequestV1.Route -> check(request.route.active)
                is LocalFoodConfigurationRequestV1.Station -> check(request.station.active)
                else -> error("food.stock.current_version_kind")
            }
        }
        for ((skuId, revision) in listOf(snapshot.outputSkuId to snapshot.outputSkuRevision) + snapshot.ingredients.map { it.skuId to it.skuRevision }) {
            val sku = configuration(LocalConfigurationProfile.SKU, skuId).signedSku().definition
            check(sku.active && sku.skuRevision == revision)
        }
        check((configuration(LocalConfigurationProfile.WAREHOUSE, snapshot.warehouseId).body as ConfigurationBody.Warehouse).value.active)
    }
}

/** Exact correspondence and applicability on one literal original cut, without execution authority. */
internal suspend fun originalFoodRouting(source: LocalCommerceOriginalSources,
    signatures: CompanyPublicationSignatureVerifier, quotation: LocalFoodRecipeQuotationV1,
    snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> {
    val checked = FoodRecipeRouting.requireOriginalFacts(quotation, snapshot)
    val catalogue = OriginalFoodCatalogue(source, signatures)
    catalogue.historicalQuotation(quotation)
    catalogue.current(checked)
    return foodRoutingResourceSet(catalogue.resources + foodRoutingSnapshotResources(checked))
}

/** Retain the complete alias union without exposing a mutable set or its iterator. */
private fun foodRoutingResourceSet(resources: Set<RecoveryResourceKey>): Set<RecoveryResourceKey> =
    object : AbstractSet<RecoveryResourceKey>() {
        private val entries = resources.toList()
        override val size: Int get() = entries.size
        override fun iterator(): Iterator<RecoveryResourceKey> = object : Iterator<RecoveryResourceKey> {
            private var index = 0
            override fun hasNext(): Boolean = index < entries.size
            override fun next(): RecoveryResourceKey {
                if (!hasNext()) throw NoSuchElementException()
                return entries[index++]
            }
        }
    }

internal suspend fun originalFoodQuotationHistorical(source: LocalCommerceOriginalSources,
    signatures: CompanyPublicationSignatureVerifier, quotation: LocalFoodRecipeQuotationV1): Set<RecoveryResourceKey> =
    OriginalFoodCatalogue(source, signatures).let { catalogue ->
        catalogue.historicalQuotation(quotation)
        catalogue.resources.toSet()
    }

/** Literal original capture only: no routed snapshot/current-view adapter or saved-operation authority. */
internal suspend fun originalFoodQuotation(source: LocalCommerceOriginalSources, signatures: CompanyPublicationSignatureVerifier,
    activity: LocalSalesActivity, service: LocalFoodServiceV1, catalogRevision: Revision,
    selections: List<LocalFoodPortionSelectionV1>, quoted: LocalFoodRecipeQuotationBatchV1): Set<RecoveryResourceKey> {
    check(activity in setOf(LocalSalesActivity.RESTAURANT, LocalSalesActivity.CAFE) &&
        selections.size in 1..LocalFoodProfileV1.MAX_PORTIONS_PER_COMMAND)
    // Keep the literal selection order/notes/line identity, without retaining caller-owned lists
    // across any suspended original read. Invalid original selections remain failures.
    val selected = selections.map { it.copy(modifierIds = it.modifierIds.toList()) }
    val orderedIds = selected.map { it.portionId }.sortedBy { it.value }
    check(selected.map { it.portionId }.distinct().size == selected.size &&
        quoted.quotations.map { it.portionId } == orderedIds)
    val quotationByPortion = quoted.quotations.associateBy { it.portionId }
    val groupQuantities = LocalFoodSelectionGroups.group(selected).associate { it.lineId to it.totalQuantity }
    val catalogue = OriginalFoodCatalogue(source, signatures)
    val cursor = catalogue.configuration(LocalConfigurationProfile.CATALOG_CURSOR, source.scope.branchId)
    check(cursor.revision == catalogRevision && cursor.body is ConfigurationBody.CatalogCursor)
    val resources = catalogue.resources
    val resolved = mutableListOf<ResolvedPriceLine>()
    val provenance = mutableListOf<LocalSalesPriceSourceV2>()
    var contexts = 0
    for (selection in selected) {
        val quotation = quotationByPortion.getValue(selection.portionId)
        catalogue.historicalQuotation(quotation)
        check(quotation.activity == activity && quotation.channel == service.channel && selection.itemId == quotation.outputSkuId &&
            selection.recipeId == quotation.recipeId && selection.expectedRecipeRevision == quotation.recipeRevision &&
            selection.choiceId == quotation.choiceId && selection.modifierIds.toSet() == quotation.modifierIds.toSet() &&
            selection.quantity == quotation.portionQuantity)
        val currentRecipe = catalogue.food(LocalFoodConfigurationProfileV1.RECIPE, selection.recipeId).second
        val (publicationRow, publication) = catalogue.food(LocalFoodConfigurationProfileV1.PUBLICATION, quotation.publicationId)
        check(currentRecipe == publication)
        val signed = (publication.request as LocalFoodConfigurationRequestV1.InstallRecipe).recipe
        val recipe = signed.definition
        val choice = recipe.choices.single { it.id == selection.choiceId }
        val references = mutableListOf(LocalFoodSourceReferenceV1(publicationRow.key.kind, publicationRow.key.id,
            publicationRow.generation, publicationRow.digest, publication.actorId, signed.signingKeyId, publication.operationId))
        val definitions = linkedMapOf<DomainId, LocalPublishedSkuV1>()
        val ids = (listOf(recipe.outputSkuId, choice.pricingSkuId) + choice.ingredients.map { it.skuId }).distinct()
        for (id in ids) {
            val current = catalogue.configuration(LocalConfigurationProfile.SKU, id)
            val definition = current.signedSku().definition
            val published = catalogue.configuration(LocalConfigurationProfile.PUBLICATION, definition.publicationId)
            check(published.signedSku() == current.signedSku())
            val row = checkNotNull(source.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, definition.publicationId)))
            check(row.generation == Revision(1))
            references += LocalFoodSourceReferenceV1(row.key.kind, row.key.id, row.generation, row.digest,
                published.authorizedBy, published.signedSku().signingKeyId)
            definitions[id] = definition
            resources += companySourceResources(current, if (id == choice.pricingSkuId) definition.prices else emptyList()) +
                RecoveryResourceKey(RecoveryResourceKind.STOCK, id)
        }
        check(validFoodDefinition(recipe.copy(choices = listOf(choice)), definitions))
        requireFoodQuotationProjection(quotation, foodRecipeQuotation(selection.portionId, activity, service.channel, signed, choice, references))
        val sku = definitions.getValue(choice.pricingSkuId)
        contexts += sku.prices.size
        check(contexts <= 128) // The unchanged capture price scope, not ingredient allocation count.
        val prices = catalogue.common.skuPrices(sku)
        resources += catalogue.common.resources
        val company = selectedRetailPrice(sku.prices, service.channel.name,
            groupQuantities.getValue(selection.commercialLineId), source.recordedAt)
        val price = prices.getValue(company.ruleId)
        val applied = price.applied(company, source.recordedAt)
        val effective = if (applied) checkNotNull(price.branch?.unitPrice) else company.unitPrice
        val policy = price.policy?.signed?.definition
        resolved += ResolvedPriceLine(selection.commercialLineId, selection.portionId, company.revision,
            selection.quantity, effective, company.inclusion, company.tax)
        provenance += LocalSalesPriceSourceV2(source.scope, selection.commercialLineId, selection.portionId, sku.skuId, sku.publicationId,
            company.ruleId, company.revision, localPriceDigest(company), company.unitPrice, effective, policy?.entryId, policy?.revision,
            policy?.publicationId, price.activation?.definitionDigest, if (applied) price.head?.eventId else null,
            if (applied) price.head?.revision else null)
        resources += foodConfigResource(signed.signingKeyId)
    }
    val quoteCurrency = resolved.firstOrNull()?.unitPrice?.currency ?: quoted.quote.currency
    val expected = OperationalPricingEngine.calculate(PricingRequest(quoted.quote.snapshotId, Revision(0), quoteCurrency, resolved))
    check(StoredPricingSnapshotCodec.encode(expected) == StoredPricingSnapshotCodec.encode(quoted.quote) &&
        quoted.priceSources == provenance.sortedBy { it.portionId.value })
    return resources.toSet()
}

private suspend fun originalFoodQuote(source: LocalCommerceOriginalSources, signatures: CompanyPublicationSignatureVerifier,
    activity: LocalSalesActivity, service: LocalFoodServiceV1, catalogRevision: Revision,
    selections: List<LocalFoodPortionSelectionV1>, quoted: LocalFoodQuotedBatchV1): Set<RecoveryResourceKey> {
    check(activity in setOf(LocalSalesActivity.RESTAURANT, LocalSalesActivity.CAFE) && selections.size in 1..LocalFoodProfileV1.MAX_PORTIONS_PER_COMMAND &&
        selections.map { it.portionId }.distinct().size == selections.size && quoted.snapshots.map { it.portionId } == selections.map { it.portionId })
    val groupQuantities = LocalFoodSelectionGroups.group(selections).associate { it.lineId to it.totalQuantity }
    val catalogue = OriginalFoodCatalogue(source, signatures)
    val cursor = catalogue.configuration(LocalConfigurationProfile.CATALOG_CURSOR, source.scope.branchId)
    check(cursor.revision == catalogRevision && cursor.body is ConfigurationBody.CatalogCursor)
    val resources = catalogue.resources
    val resolved = mutableListOf<ResolvedPriceLine>(); val provenance = mutableListOf<LocalSalesPriceSourceV2>()
    var contexts = 0
    for ((selection, snapshot) in selections.zip(quoted.snapshots)) {
        catalogue.current(snapshot)
        check(snapshot.activity == activity && snapshot.channel == service.channel && selection.itemId == snapshot.outputSkuId &&
            selection.recipeId == snapshot.recipeId && selection.expectedRecipeRevision == snapshot.recipeRevision && selection.choiceId == snapshot.choiceId &&
            selection.modifierIds.toSet() == snapshot.modifierIds.toSet() && selection.quantity == snapshot.portionQuantity)
        val currentRecipe = catalogue.food(LocalFoodConfigurationProfileV1.RECIPE, snapshot.recipeId).second
        val publication = catalogue.food(LocalFoodConfigurationProfileV1.PUBLICATION, snapshot.publicationId).second
        check(currentRecipe == publication)
        val routeId = checkNotNull(source.claim(foodRouteClaim(snapshot.recipeId, activity, service.channel)))
        val route = catalogue.food(LocalFoodConfigurationProfileV1.ROUTE, routeId).second
        check(route.operationId.value == snapshot.routeVersionId.value)
        resources += foodConfigurationResources(currentRecipe) + foodConfigurationResources(route)
        resources += RecoveryResourceKey(RecoveryResourceKind.STOCK, snapshot.warehouseId)
        val choice = (publication.request as LocalFoodConfigurationRequestV1.InstallRecipe).recipe.definition.choices.single { it.id == snapshot.choiceId }
        val definitions = linkedMapOf<DomainId, LocalPublishedSkuV1>()
        val references = linkedMapOf<AggregateKey, LocalFoodSourceReferenceV1>()
        fun reference(row: LocalCommerceOriginalRow, by: DomainId, signingKey: DomainId? = null, operation: OperationId? = null) {
            references[row.key] = LocalFoodSourceReferenceV1(row.key.kind, row.key.id, row.generation, row.digest, by, signingKey, operation)
        }
        val signedRecipe = (publication.request as LocalFoodConfigurationRequestV1.InstallRecipe).recipe
        reference(checkNotNull(source.aggregate(LocalFoodConfigurationProfileV1.key(LocalFoodConfigurationProfileV1.PUBLICATION, snapshot.publicationId))),
            publication.actorId, signedRecipe.signingKeyId, publication.operationId)
        val (routeVersionRow, routeVersion) = catalogue.food(LocalFoodConfigurationProfileV1.VERSION, DomainId(route.operationId.value))
        reference(routeVersionRow, routeVersion.actorId, operation = routeVersion.operationId)
        val selectedRoute = (route.request as LocalFoodConfigurationRequestV1.Route).route
        val stations = choice.routeKeys.map { routeKey ->
            val target = selectedRoute.targets.single { it.routeKey == routeKey }
            val (stationRow, stationRecord) = catalogue.food(LocalFoodConfigurationProfileV1.STATION, target.stationId)
            val station = (stationRecord.request as LocalFoodConfigurationRequestV1.Station).station
            check(station.active)
            val (versionRow, versionRecord) = catalogue.food(LocalFoodConfigurationProfileV1.VERSION, DomainId(stationRecord.operationId.value))
            reference(versionRow, versionRecord.actorId, operation = versionRecord.operationId)
            LocalFoodStationRouteV1(routeKey, station.id, stationRow.generation, station.mode)
        }
        check(stations.map { it.stationId }.distinct().size == stations.size)
        for (id in (listOf(snapshot.outputSkuId, snapshot.pricingSkuId) + snapshot.ingredients.map { it.skuId }).distinct()) {
            val current = catalogue.configuration(LocalConfigurationProfile.SKU, id)
            val definition = current.signedSku().definition
            val published = catalogue.configuration(LocalConfigurationProfile.PUBLICATION, definition.publicationId)
            check(published.signedSku() == current.signedSku())
            reference(checkNotNull(source.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, definition.publicationId))),
                published.authorizedBy, published.signedSku().signingKeyId)
            definitions[id] = definition
            resources += companySourceResources(current, if (id == snapshot.pricingSkuId) definition.prices else emptyList()) +
                RecoveryResourceKey(RecoveryResourceKind.STOCK, id)
        }
        val recipe = (publication.request as LocalFoodConfigurationRequestV1.InstallRecipe).recipe.definition
        check(validFoodDefinition(recipe.copy(choices = listOf(choice)), definitions))
        val expectedSnapshot = LocalFoodRecipeSnapshotV1(
            LocalFoodProfileV1.recipeSnapshotId(selection.portionId, recipe.publicationId, routeVersionRow.key.id),
            selection.portionId, routeVersionRow.key.id, activity, service.channel,
            recipe.recipeId, recipe.revision, recipe.publicationId, recipe.outputSkuId, recipe.outputSkuRevision,
            choice.id, choice.modifierIds.toList(), listOf(choice.names.english, choice.names.arabic).filter { it.isNotBlank() }.joinToString(" / "),
            recipe.yieldQuantity, recipe.portionQuantity, choice.pricingSkuId,
            choice.ingredients.map { component -> LocalFoodIngredientV1(component.componentId, component.skuId, component.skuRevision,
                component.quantityPerYield, Quantity(component.quantityPerYield.unitId,
                    (component.quantityPerYield.toFraction() * recipe.portionQuantity.toFraction() / recipe.yieldQuantity.toFraction())
                        .toScaledLongExact(component.quantityPerYield.scale), component.quantityPerYield.scale)) },
            selectedRoute.warehouseId, stations, LocalFoodConfigurationCodecV1.signedPublication(signedRecipe), references.values.toList())
        check(snapshot == expectedSnapshot) { "food.stock.original_recipe_projection_mismatch" }
        val sku = definitions.getValue(snapshot.pricingSkuId)
        contexts += sku.prices.size; check(contexts <= 128) // Existing per-command food price scope, not physical allocation count.
        val prices = catalogue.common.skuPrices(sku)
        resources += catalogue.common.resources
        val company = selectedRetailPrice(sku.prices, service.channel.name,
            groupQuantities.getValue(selection.commercialLineId), source.recordedAt)
        val price = prices.getValue(company.ruleId)
        val applied = price.applied(company, source.recordedAt)
        val effective = if (applied) checkNotNull(price.branch?.unitPrice) else company.unitPrice
        val policy = price.policy?.signed?.definition
        resolved += ResolvedPriceLine(selection.commercialLineId, selection.portionId, company.revision, selection.quantity, effective, company.inclusion, company.tax)
        provenance += LocalSalesPriceSourceV2(source.scope, selection.commercialLineId, selection.portionId, sku.skuId, sku.publicationId, company.ruleId,
            company.revision, localPriceDigest(company), company.unitPrice, effective, policy?.entryId, policy?.revision, policy?.publicationId,
            price.activation?.definitionDigest, if (applied) price.head?.eventId else null, if (applied) price.head?.revision else null)
        resources += foodConfigResource((publication.request as LocalFoodConfigurationRequestV1.InstallRecipe).recipe.signingKeyId)
        resources += RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, snapshot.snapshotId)
    }
    val quoteCurrency = resolved.firstOrNull()?.unitPrice?.currency ?: quoted.quote.currency
    val expected = OperationalPricingEngine.calculate(PricingRequest(quoted.quote.snapshotId, Revision(0), quoteCurrency, resolved))
    check(StoredPricingSnapshotCodec.encode(expected) == StoredPricingSnapshotCodec.encode(quoted.quote) &&
        quoted.priceSources == provenance.sortedBy { it.portionId.value })
    return resources.toSet()
}

/** Present-only stock authority, independently decoded on current and original sides. */
private suspend fun observeCommerceReservationAuthority(view: CommandReadView,
    lines: List<LocalStockAllocationRequest>, signatures: CompanyPublicationSignatureVerifier): Set<RecoveryResourceKey> {
    val resources = mutableSetOf<RecoveryResourceKey>()
    for (line in lines) {
        val itemRow = checkNotNull(view.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, line.skuId)))
        val warehouseRow = checkNotNull(view.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, line.warehouseId)))
        val item = decodeRecord(view.scope, itemRow); val warehouse = decodeRecord(view.scope, warehouseRow)
        val signed = item.signedSku(); val sku = signed.definition
        check(signatures.verify(sku.company, signed.signingKeyId, LocalConfigurationCodec.canonicalPublication(sku), signed.signatureHex))
        requireCommerceReservationDefinition(sku, warehouse, line)
        resources += commerceReservationAuthorityResources(item, warehouse)
    }
    return resources
}
private suspend fun originalCommerceReservationAuthority(source: LocalCommerceOriginalSources,
    line: com.ukkera.pos.inventory.store.LocalStockDemandLine,
    signatures: CompanyPublicationSignatureVerifier): Set<RecoveryResourceKey> {
    val catalogue = OriginalRetailCatalogue(source, signatures)
    val item = checkNotNull(catalogue.configuration(LocalConfigurationProfile.SKU, line.request.skuId))
    val warehouse = checkNotNull(catalogue.configuration(LocalConfigurationProfile.WAREHOUSE, line.request.warehouseId))
    val sku = item.signedSku().definition
    requireCommerceReservationDefinition(sku, warehouse, line.request)
    check(line.catalogRevision == sku.catalogRevision && line.skuRevision == sku.skuRevision)
    return commerceReservationAuthorityResources(item, warehouse)
}
private fun requireCommerceReservationDefinition(sku: LocalPublishedSkuV1, warehouse: ConfigurationRecord,
    line: LocalStockAllocationRequest) {
    check(sku.skuId == line.skuId && sku.active &&
        sku.tracking in setOf(LocalTrackingV1.QUANTITY, LocalTrackingV1.LOT, LocalTrackingV1.SERIAL) &&
        sku.baseUnitId == line.baseQuantity.unitId && sku.quantityScale == line.baseQuantity.scale && line.baseQuantity.scaled > 0 &&
        (warehouse.body as ConfigurationBody.Warehouse).value.let { it.id == line.warehouseId && it.active })
}
private fun commerceReservationAuthorityResources(item: ConfigurationRecord, warehouse: ConfigurationRecord): Set<RecoveryResourceKey> =
    companySourceResources(item, emptyList()) + setOf(foodConfigResource(warehouse.id), foodConfigResource(warehouse.authorizedBy),
        RecoveryResourceKey(RecoveryResourceKind.STOCK, item.id), RecoveryResourceKey(RecoveryResourceKind.STOCK, warehouse.id))
