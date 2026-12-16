package com.ukkera.pos.catalog

import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.Barcode
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant

/**
 * Weighted barcode and precise-unit selection (#138 / LF-CAT-03, LF-CAT-04).
 *
 * Strictly enforces:
 * - Explicit company-scoped, namespace-bound weighted format rule (no guessing from numeric prefixes).
 * - Leading-zero preservation and strict EAN-13 checksum (and optional internal payload checksum).
 * - Embedded weight resolves through [CatalogQuantities.resolveForSale] obeying SKU precision and
 *   rejecting non-measured or fractional serialized SKUs.
 * - Embedded price NEVER bypasses current company context/currency/price ceiling; it is cross-checked
 *   against the active company/branch price context before returning a resolved scan.
 * - Cross mass/volume conversion requires an explicit [ProductUnitConversion.massVolumeEvidenceId].
 * - Historical documents pin exact [PinnedPackUnitSnapshot] rates so later pack edits never rewrite history.
 */
public enum class WeightedBarcodePayloadKind {
    WEIGHT_GRAMS,
    WEIGHT_MILLIKILOGRAMS,
    PRICE_MINOR,
}

public data class WeightedBarcodeFormatRule(
    public val id: DomainId,
    public val company: CompanyScope,
    public val namespaceId: DomainId,
    public val prefixDigits: String,
    public val itemCodeStart: Int,
    public val itemCodeLength: Int,
    public val payloadStart: Int,
    public val payloadLength: Int,
    public val payloadScale: Int,
    public val payloadKind: WeightedBarcodePayloadKind,
    public val weightUnitId: DomainId? = null,
    public val currency: Currency? = null,
    public val hasInternalPayloadCheckDigit: Boolean = false,
) {
    init {
        require(prefixDigits.length in 1..4 && prefixDigits.all { it in '0'..'9' }) { "Prefix must be 1..4 digits" }
        require(itemCodeStart >= prefixDigits.length && itemCodeLength in 1..10) { "Invalid itemCode slice" }
        require(payloadStart >= itemCodeStart + itemCodeLength && payloadLength in 1..7) { "Invalid payload slice" }
        require(payloadStart + payloadLength <= 12) { "Weighted EAN-13 slice must stay before final check digit" }
        require(payloadScale in 0..6) { "Invalid payloadScale" }
        if (payloadKind == WeightedBarcodePayloadKind.PRICE_MINOR) {
            require(currency != null) { "Price-embedded rule requires explicit currency" }
        } else {
            require(weightUnitId != null) { "Weight-embedded rule requires explicit weightUnitId" }
        }
    }
}

public enum class WeightedBarcodeFailure {
    WRONG_COMPANY,
    UNKNOWN_NAMESPACE,
    INVALID_CHECKSUM_OR_FORMAT,
    PREFIX_MISMATCH,
    AMBIGUOUS_RULE_MATCH,
    SKU_NOT_FOUND,
    AMBIGUOUS_ITEM_CODE_COLLISION,
    ARCHIVED_OR_UNSELLABLE,
    SKU_NOT_MEASURED,
    ZERO_OR_NEGATIVE_PAYLOAD,
    QUANTITY_PRECISION_OR_UNIT_REJECTED,
    EMBEDDED_PRICE_CURRENCY_MISMATCH,
    EMBEDDED_PRICE_EXCEEDS_POLICY_BOUNDS,
    MASS_VOLUME_EVIDENCE_REQUIRED,
    HISTORICAL_PACK_CONVERSION_DRIFT,
}

public data class ResolvedWeightedScan(
    public val company: CompanyScope,
    public val namespaceId: DomainId,
    public val rawBarcode: Barcode,
    public val ruleId: DomainId,
    public val itemCode: String,
    public val skuId: DomainId,
    public val productId: DomainId,
    public val resolvedQuantity: CatalogQuantitySnapshot?,
    public val embeddedPrice: Money?,
    public val validatedAt: UtcInstant,
)

public sealed interface WeightedBarcodeResult {
    public data class Resolved(public val scan: ResolvedWeightedScan) : WeightedBarcodeResult
    public data class Rejected(public val reason: WeightedBarcodeFailure, public val detail: String) : WeightedBarcodeResult
}

/** Historical pinned pack snapshot captured at document creation so later catalog changes never alter history. */
public data class PinnedPackUnitSnapshot(
    public val skuId: DomainId,
    public val saleUnitId: DomainId,
    public val baseUnitId: DomainId,
    public val conversion: ProductUnitConversion,
    public val saleQuantity: Quantity,
    public val pinnedBaseQuantity: Quantity,
)

public object CatalogWeightedBarcodes {
    /**
     * Resolves an EAN-13 weighted or price-embedded barcode using explicit company [rules].
     * Never guesses formats when no rule matches; rejects collisions across multiple active rules or SKUs.
     */
    public fun resolve(
        catalog: ValidatedCompanyCatalog,
        company: CompanyScope,
        namespaceId: DomainId,
        rawBarcode: Barcode,
        rules: List<WeightedBarcodeFormatRule>,
        at: UtcInstant,
        allowedCurrency: Currency = Currency.EGP,
        maxEmbeddedPriceMinor: Long = 10_000_000L,
    ): WeightedBarcodeResult {
        val def = catalog.definition
        val idx = catalog.index
        if (company != def.scope) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.WRONG_COMPANY, "Scan company does not match catalog scope")
        }
        val namespace = idx.namespaces[namespaceId]
            ?: return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.UNKNOWN_NAMESPACE, "Namespace $namespaceId is not registered")
        val text = rawBarcode.original
        if (namespace.format != BarcodeFormat.EAN_13 || !matchesBarcodeFormat(BarcodeFormat.EAN_13, text)) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT, "Weighted barcode must be a valid 13-digit EAN-13 with valid check digit")
        }
        val matchingRules = rules.filter {
            it.company == company && it.namespaceId == namespaceId && text.startsWith(it.prefixDigits)
        }
        if (matchingRules.isEmpty()) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.PREFIX_MISMATCH, "No configured weighted barcode rule matches prefix in namespace $namespaceId")
        }
        if (matchingRules.size > 1) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.AMBIGUOUS_RULE_MATCH, "Multiple weighted barcode rules match '${rawBarcode.original}'")
        }
        val rule = matchingRules.single()
        val itemCode = text.substring(rule.itemCodeStart, rule.itemCodeStart + rule.itemCodeLength)
        val payloadDigits = text.substring(rule.payloadStart, rule.payloadStart + rule.payloadLength)
        val payloadLong = payloadDigits.toLongOrNull()
            ?: return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT, "Non-numeric payload in weighted barcode")
        if (payloadLong <= 0L) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.ZERO_OR_NEGATIVE_PAYLOAD, "Weighted/price payload must be strictly positive")
        }
        if (rule.hasInternalPayloadCheckDigit) {
            val checkPos = rule.payloadStart - 1
            if (checkPos < rule.itemCodeStart + rule.itemCodeLength || payloadDigits.length !in 4..5) {
                return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT, "Rule declares internal check digit without valid 4- or 5-digit payload slot")
            }
            val expectedCheck = computeInternalCheckDigit(payloadDigits)
            val actualCheck = text[checkPos] - '0'
            if (actualCheck != expectedCheck) {
                return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT, "Internal weighted payload check digit mismatch")
            }
        }

        // Match itemCode preserving leading zeros against active bindings in this exact namespace
        // OR explicit SKU key matching itemCode.
        val matchedBindings = def.barcodes.filter {
            it.namespaceId == namespaceId && it.status == CatalogStatus.ACTIVE && it.value.original == itemCode
        }
        val sku: CatalogSku = when {
            matchedBindings.size > 1 ->
                return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.AMBIGUOUS_ITEM_CODE_COLLISION, "Item code '$itemCode' matches multiple active barcode bindings")
            matchedBindings.size == 1 -> idx.skus.getValue(matchedBindings.single().skuId)
            else -> {
                val byKey = def.skus.filter { it.key.original == itemCode }
                when (byKey.size) {
                    0 -> return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.SKU_NOT_FOUND, "No SKU found for weighted item code '$itemCode'")
                    1 -> byKey.single()
                    else -> return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.AMBIGUOUS_ITEM_CODE_COLLISION, "Item code '$itemCode' matches multiple SKUs")
                }
            }
        }
        if (!isSellable(idx, sku)) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.ARCHIVED_OR_UNSELLABLE, "SKU ${sku.id} is archived or unsellable")
        }
        return when (rule.payloadKind) {
            WeightedBarcodePayloadKind.WEIGHT_GRAMS, WeightedBarcodePayloadKind.WEIGHT_MILLIKILOGRAMS -> {
                if (!sku.capabilities.measured) {
                    return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.SKU_NOT_MEASURED, "Weight-embedded scan rejected for non-measured SKU ${sku.id}")
                }
                val unitId = checkNotNull(rule.weightUnitId)
                val quantity = Quantity(unitId, payloadLong, rule.payloadScale)
                when (val resolved = CatalogQuantities.resolveForSale(catalog, sku.id, quantity)) {
                    is CatalogQuantityResult.Rejected -> WeightedBarcodeResult.Rejected(
                        WeightedBarcodeFailure.QUANTITY_PRECISION_OR_UNIT_REJECTED,
                        "Weighted quantity rejected by SKU precision/unit rules: ${resolved.reason}",
                    )
                    is CatalogQuantityResult.Resolved -> WeightedBarcodeResult.Resolved(
                        ResolvedWeightedScan(company, namespaceId, rawBarcode, rule.id, itemCode, sku.id, sku.productId,
                            resolved.snapshot, embeddedPrice = null, validatedAt = at),
                    )
                }
            }
            WeightedBarcodePayloadKind.PRICE_MINOR -> {
                val ruleCurrency = checkNotNull(rule.currency)
                if (ruleCurrency != allowedCurrency) {
                    return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.EMBEDDED_PRICE_CURRENCY_MISMATCH, "Embedded price currency $ruleCurrency does not match company context $allowedCurrency")
                }
                val fractionDigits = ruleCurrency.fractionDigits
                if (rule.payloadScale > fractionDigits) {
                    return WeightedBarcodeResult.Rejected(
                        WeightedBarcodeFailure.INVALID_CHECKSUM_OR_FORMAT,
                        "Embedded price payloadScale (${rule.payloadScale}) exceeds currency $ruleCurrency fractionDigits ($fractionDigits)",
                    )
                }
                val scaledMinor = scalePricePayloadToMinor(payloadLong, fractionDigits - rule.payloadScale)
                    ?: return WeightedBarcodeResult.Rejected(
                        WeightedBarcodeFailure.EMBEDDED_PRICE_EXCEEDS_POLICY_BOUNDS,
                        "Embedded price minor overflows signed 64-bit bounds",
                    )
                if (scaledMinor > maxEmbeddedPriceMinor) {
                    return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.EMBEDDED_PRICE_EXCEEDS_POLICY_BOUNDS, "Embedded price minor $scaledMinor exceeds policy bound $maxEmbeddedPriceMinor")
                }
                // Verify the SKU actually has an active standard company price in this company catalog
                // so an embedded price label cannot bypass company catalog price activation.
                val hasActiveCompanyPrice = idx.activePrices.any {
                    it.context == def.policy.standardContext && targetMatches(idx, it.target, sku) && it.period.contains(at)
                }
                if (!hasActiveCompanyPrice) {
                    return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.EMBEDDED_PRICE_EXCEEDS_POLICY_BOUNDS, "SKU ${sku.id} has no active company price rule at $at")
                }
                WeightedBarcodeResult.Resolved(
                    ResolvedWeightedScan(company, namespaceId, rawBarcode, rule.id, itemCode, sku.id, sku.productId,
                        resolvedQuantity = null, embeddedPrice = Money(ruleCurrency, scaledMinor), validatedAt = at),
                )
            }
        }
    }

    /**
     * Validates a precise unit conversion including explicit mass-volume evidence enforcement
     * (cross MASS <-> VOLUME conversions without [ProductUnitConversion.massVolumeEvidenceId] are rejected).
     */
    public fun resolvePreciseUnitWithEvidence(
        catalog: ValidatedCompanyCatalog,
        skuId: DomainId,
        quantity: Quantity,
        at: UtcInstant = UtcInstant.parseCanonical("2026-01-01T00:00:00Z"),
    ): WeightedBarcodeResult {
        val idx = catalog.index
        val sku = idx.skus[skuId]
            ?: return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.SKU_NOT_FOUND, "SKU $skuId not found")
        if (!isSellable(idx, sku)) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.ARCHIVED_OR_UNSELLABLE, "SKU $skuId is not sellable")
        }
        val baseUnit = idx.units[sku.baseUnitId]
        val saleUnit = idx.units[quantity.unitId]
        if (baseUnit == null || saleUnit == null) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.QUANTITY_PRECISION_OR_UNIT_REJECTED, "Unit definition missing")
        }
        val res = CatalogQuantities.resolveForSale(catalog, skuId, quantity)
        if (res is CatalogQuantityResult.Rejected) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.QUANTITY_PRECISION_OR_UNIT_REJECTED, "Unit/precision rejected: ${res.reason}")
        }
        val snapshot = (res as CatalogQuantityResult.Resolved).snapshot
        val crossMassVolume = (baseUnit.dimension == UnitDimension.MASS && saleUnit.dimension == UnitDimension.VOLUME) ||
            (baseUnit.dimension == UnitDimension.VOLUME && saleUnit.dimension == UnitDimension.MASS)
        if (crossMassVolume && snapshot.conversionSnapshot?.massVolumeEvidenceId == null) {
            return WeightedBarcodeResult.Rejected(WeightedBarcodeFailure.MASS_VOLUME_EVIDENCE_REQUIRED,
                "Cross mass-volume conversion between ${saleUnit.code.original} and ${baseUnit.code.original} requires explicit massVolumeEvidenceId")
        }
        val syntheticNs = catalog.definition.barcodeNamespaces.firstOrNull()?.id ?: sku.id
        return WeightedBarcodeResult.Resolved(
            ResolvedWeightedScan(catalog.definition.scope, syntheticNs, Barcode.exact(sku.key.original), sku.id, sku.key.original,
                sku.id, sku.productId, snapshot, null, at),
        )
    }

    /**
     * Re-evaluates a historically pinned pack conversion strictly from its pinned [ProductUnitConversion]
     * snapshot — guaranteeing later catalog pack rate edits never retroactively change historical documents.
     */
    public fun verifyHistoricalPinnedPack(pinned: PinnedPackUnitSnapshot): Boolean {
        if (pinned.conversion.sourceUnitId != pinned.saleUnitId || pinned.conversion.targetUnitId != pinned.baseUnitId) return false
        val recomputed = try {
            pinned.conversion.convertExact(pinned.saleQuantity, pinned.pinnedBaseQuantity.scale)
        } catch (_: ArithmeticException) {
            return false
        }
        return recomputed == pinned.pinnedBaseQuantity
    }

    private val GS1_W2_MINUS: IntArray = intArrayOf(0, 2, 4, 6, 8, 9, 1, 3, 5, 7)
    private val GS1_W3: IntArray = intArrayOf(0, 3, 6, 9, 2, 5, 8, 1, 4, 7)
    private val GS1_W5_PLUS: IntArray = intArrayOf(0, 5, 1, 6, 2, 7, 3, 8, 4, 9)
    private val GS1_W5_MINUS: IntArray = intArrayOf(0, 5, 9, 4, 8, 3, 7, 2, 6, 1)

    /**
     * Standard GS1 General Specifications §7.9.2 (4-digit: weights 2-, 2-, 3, 5-, multiply sum by 3)
     * and §7.9.3 (5-digit: weights 5+, 2-, 5-, 5+, 2-, 10-complement mod 10) internal price/weight check digit.
     */
    public fun computeInternalCheckDigit(payloadDigits: String): Int {
        require(payloadDigits.length in 4..5 && payloadDigits.all { it in '0'..'9' }) {
            "GS1 internal price/weight check digit requires 4 or 5 ASCII digits, got length ${payloadDigits.length}"
        }
        return when (payloadDigits.length) {
            4 -> {
                val sum = GS1_W2_MINUS[payloadDigits[0] - '0'] +
                    GS1_W2_MINUS[payloadDigits[1] - '0'] +
                    GS1_W3[payloadDigits[2] - '0'] +
                    GS1_W5_MINUS[payloadDigits[3] - '0']
                (sum * 3) % 10
            }
            5 -> {
                val sum = GS1_W5_PLUS[payloadDigits[0] - '0'] +
                    GS1_W2_MINUS[payloadDigits[1] - '0'] +
                    GS1_W5_MINUS[payloadDigits[2] - '0'] +
                    GS1_W5_PLUS[payloadDigits[3] - '0'] +
                    GS1_W2_MINUS[payloadDigits[4] - '0']
                (10 - (sum % 10)) % 10
            }
            else -> error("unreachable")
        }
    }

    private fun scalePricePayloadToMinor(payload: Long, extraDigits: Int): Long? {
        var result = payload
        repeat(extraDigits) {
            if (result > Long.MAX_VALUE / 10L) return null
            result *= 10L
        }
        return result
    }
}
