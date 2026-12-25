package com.ukkera.pos.catalog

import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.Barcode
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant

/**
 * Explicit selected size/color variant matrix administration (#136 / LF-CAT-02).
 * Never generates a Cartesian product; operates strictly on explicitly selected valid combinations,
 * preserving independent SKU/stock identities and company/branch barcode namespace authority.
 */
public enum class VariantAdminRejectionCode {
    WRONG_COMPANY,
    PRODUCT_NOT_FOUND,
    PRODUCT_ARCHIVED,
    NO_VARIANT_AXES,
    EMPTY_SELECTION,
    DUPLICATE_SELECTED_COMBINATION,
    INVALID_VARIANT_COMBINATION,
    COMBINATION_NOT_ALLOWED_BY_MATRIX,
    ENGINEERING_BOUND_EXCEEDED,
    DUPLICATE_SKU_ID,
    DUPLICATE_SKU_KEY,
    IMMUTABLE_EXISTING_SKU_IDENTITY,
    UNKNOWN_BARCODE_NAMESPACE,
    INVALID_BARCODE_FORMAT,
    BARCODE_COLLISION,
    INVALID_PRICE_AMOUNT,
    UNKNOWN_TAX_CATEGORY,
    UNKNOWN_PRICE_CONTEXT,
    MISSING_TARGET_SKU,
    ARCHIVED_TARGET_SKU,
    LABEL_TEXT_INVALID,
}

public data class VariantAdminIssue(
    public val code: VariantAdminRejectionCode,
    public val combinationIndex: Int? = null,
    public val skuId: DomainId? = null,
    public val detail: String,
)

/** Explicit request for one selected size/color variant combination. */
public data class SelectedVariantRequest(
    public val skuId: DomainId,
    public val skuKey: Code,
    public val variantValues: List<VariantValue>,
    public val barcodeNamespaceId: DomainId? = null,
    public val barcode: Barcode? = null,
    public val unitPrice: UnitPrice? = null,
    public val labelNote: String? = null,
)

/** Inherited defaults applied to newly drafted variant SKUs (never mutating existing SKU identities). */
public data class VariantInheritedDefaults(
    public val baseUnitId: DomainId,
    public val quantityScale: Int,
    public val capabilities: SkuCapabilities,
    public val taxCategoryId: DomainId,
    public val taxInclusion: CatalogTaxInclusion,
    public val priceContext: CatalogVersionRef,
    public val defaultUnitPrice: UnitPrice,
) {
    init {
        require(quantityScale in 0..6)
        require(defaultUnitPrice.currency == Currency.EGP && defaultUnitPrice.amount >= ExactDecimal.parse("0"))
    }
}

public enum class VariantPreviewDisposition {
    NEW_VARIANT_SKU,
    EXISTING_ACTIVE_SKU,
    EXISTING_ARCHIVED_SKU,
}

public data class VariantPreviewRow(
    public val combinationKey: List<VariantValue>,
    public val skuId: DomainId,
    public val skuKey: Code,
    public val disposition: VariantPreviewDisposition,
    public val resolvedUnitPrice: UnitPrice,
    public val barcodeNamespaceId: DomainId?,
    public val barcode: Barcode?,
    public val draftedSku: CatalogSku?,
)

public data class VariantMatrixPreview(
    public val company: CompanyScope,
    public val productId: DomainId,
    public val productRevision: Revision,
    public val rows: List<VariantPreviewRow>,
    public val newCount: Int,
    public val existingActiveCount: Int,
    public val existingArchivedCount: Int,
    public val totalSelectedCount: Int,
)

public sealed interface VariantMatrixPreviewResult {
    public data class Ready(public val preview: VariantMatrixPreview) : VariantMatrixPreviewResult
    public data class Rejected(public val issues: List<VariantAdminIssue>) : VariantMatrixPreviewResult
}

/** Explicit clothing/retail printable label specification for a variant SKU. */
public data class VariantClothingLabel(
    public val company: CompanyScope,
    public val productId: DomainId,
    public val productName: Code,
    public val skuId: DomainId,
    public val skuKey: Code,
    public val variantSummary: String,
    public val variantValues: List<VariantValue>,
    public val barcodeNamespaceId: DomainId?,
    public val barcodeText: String?,
    public val displayUnitPrice: UnitPrice,
    public val taxInclusion: CatalogTaxInclusion,
)

/** Bulk price, barcode, and clothing-label administration request over explicit variant SKU IDs. */
public data class BulkVariantAdministrationRequest(
    public val company: CompanyScope,
    public val productId: DomainId,
    public val skuIds: List<DomainId>,
    public val bulkUnitPrice: UnitPrice? = null,
    public val priceContext: CatalogVersionRef? = null,
    public val taxCategoryId: DomainId? = null,
    public val taxInclusion: CatalogTaxInclusion = CatalogTaxInclusion.INCLUSIVE,
    public val effectiveFrom: UtcInstant? = null,
    public val barcodeAssignments: Map<DomainId, Pair<DomainId, Barcode>> = emptyMap(),
    public val generateClothingLabels: Boolean = true,
)

public data class BulkVariantPricePlan(
    public val skuId: DomainId,
    public val context: CatalogVersionRef,
    public val terms: CatalogPriceTerms,
    public val effectiveFrom: UtcInstant,
)

public data class BulkVariantBarcodePlan(
    public val skuId: DomainId,
    public val namespaceId: DomainId,
    public val value: Barcode,
    public val saleUnitId: DomainId,
)

public data class BulkVariantAdministrationPlan(
    public val company: CompanyScope,
    public val productId: DomainId,
    public val targetSkuIds: List<DomainId>,
    public val priceUpdates: List<BulkVariantPricePlan>,
    public val barcodeUpdates: List<BulkVariantBarcodePlan>,
    public val clothingLabels: List<VariantClothingLabel>,
)

public sealed interface BulkVariantAdministrationResult {
    public data class Planned(public val plan: BulkVariantAdministrationPlan) : BulkVariantAdministrationResult
    public data class Rejected(public val issues: List<VariantAdminIssue>) : BulkVariantAdministrationResult
}

public object CatalogVariantMatrixPlanner {
    /**
     * Previews explicitly selected size/color variant combinations against the validated company catalog.
     * Existing variant combinations retain their original SKU/stock identity; only absent combinations
     * draft new independent SKUs inheriting [defaults].
     */
    public fun previewSelection(
        catalog: ValidatedCompanyCatalog,
        company: CompanyScope,
        productId: DomainId,
        selections: List<SelectedVariantRequest>,
        defaults: VariantInheritedDefaults,
    ): VariantMatrixPreviewResult {
        val def = catalog.definition
        val idx = catalog.index
        val issues = mutableListOf<VariantAdminIssue>()
        if (company != def.scope) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.WRONG_COMPANY, detail = "Variant preview company does not match catalog scope")
            return VariantMatrixPreviewResult.Rejected(issues)
        }
        val product = idx.products[productId]
        if (product == null) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.PRODUCT_NOT_FOUND, detail = "Product $productId not found in validated catalog")
            return VariantMatrixPreviewResult.Rejected(issues)
        }
        if (product.status != CatalogStatus.ACTIVE) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.PRODUCT_ARCHIVED, detail = "Cannot administer variants on archived product $productId")
            return VariantMatrixPreviewResult.Rejected(issues)
        }
        if (product.variantAxes.isEmpty()) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.NO_VARIANT_AXES, detail = "Product $productId declares no variant axes")
            return VariantMatrixPreviewResult.Rejected(issues)
        }
        if (selections.isEmpty()) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.EMPTY_SELECTION, detail = "At least one explicit variant combination must be selected")
            return VariantMatrixPreviewResult.Rejected(issues)
        }
        if (selections.size > def.bounds.maxChildren) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.ENGINEERING_BOUND_EXCEEDED, detail = "Selected variants exceed bound ${def.bounds.maxChildren}")
            return VariantMatrixPreviewResult.Rejected(issues)
        }
        if (defaults.taxCategoryId !in idx.taxCategories) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.UNKNOWN_TAX_CATEGORY, detail = "Default tax category ${defaults.taxCategoryId} is not declared")
        }
        if (defaults.priceContext !in idx.contexts) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.UNKNOWN_PRICE_CONTEXT, detail = "Default price context ${defaults.priceContext} is not declared")
        }

        val existingProductSkus = def.skus.filter { it.productId == productId }
        val existingByCombo = buildMap<List<VariantValue>, CatalogSku> {
            for (sku in existingProductSkus) {
                val combo = canonicalCombo(sku.variantValues)
                val prev = get(combo)
                if (prev == null || (prev.status != CatalogStatus.ACTIVE && sku.status == CatalogStatus.ACTIVE)) {
                    put(combo, sku)
                }
            }
        }
        val allExistingSkuIds = idx.skus.keys
        val allExistingSkuKeys = def.skus.associateBy { it.key }
        val existingBarcodes = def.barcodes.map { it.namespaceId to it.value.normalizedKey }.toMutableSet()

        val seenCombos = mutableSetOf<List<VariantValue>>()
        val seenNewSkuIds = mutableSetOf<DomainId>()
        val seenNewSkuKeys = mutableSetOf<Code>()
        val rows = mutableListOf<VariantPreviewRow>()
        var newCount = 0
        var existingActiveCount = 0
        var existingArchivedCount = 0

        for ((index, req) in selections.withIndex()) {
            val canonical = canonicalCombo(req.variantValues)
            if (!seenCombos.add(canonical)) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.DUPLICATE_SELECTED_COMBINATION, index, req.skuId,
                    "Duplicate variant combination selected at row $index")
                continue
            }
            if (!matchesAxesOnly(product, req.variantValues)) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.INVALID_VARIANT_COMBINATION, index, req.skuId,
                    "Variant combination at row $index does not match product axes and declared values")
                continue
            }
            if (!product.allowsVariantSelection(req.variantValues)) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.COMBINATION_NOT_ALLOWED_BY_MATRIX, index, req.skuId,
                    "Variant combination at row $index is excluded by product allowedVariantCombinations")
                continue
            }
            val resolvedPrice = req.unitPrice ?: defaults.defaultUnitPrice
            if (resolvedPrice.currency != Currency.EGP || resolvedPrice.amount < ExactDecimal.parse("0")) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.INVALID_PRICE_AMOUNT, index, req.skuId,
                    "Variant unit price must be non-negative EGP")
                continue
            }
            if ((req.barcodeNamespaceId == null) != (req.barcode == null)) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.INVALID_BARCODE_FORMAT, index, req.skuId,
                    "Barcode namespace and value must both be provided or both omitted")
                continue
            }
            if (req.barcodeNamespaceId != null && req.barcode != null) {
                val ns = idx.namespaces[req.barcodeNamespaceId]
                if (ns == null) {
                    issues += VariantAdminIssue(VariantAdminRejectionCode.UNKNOWN_BARCODE_NAMESPACE, index, req.skuId,
                        "Unknown barcode namespace ${req.barcodeNamespaceId}")
                    continue
                }
                if (!matchesBarcodeFormat(ns.format, req.barcode.original)) {
                    issues += VariantAdminIssue(VariantAdminRejectionCode.INVALID_BARCODE_FORMAT, index, req.skuId,
                        "Barcode does not match namespace format ${ns.format}")
                    continue
                }
                val key = req.barcodeNamespaceId to req.barcode.normalizedKey
                val existingOwner = def.barcodes.singleOrNull { it.namespaceId == req.barcodeNamespaceId && it.value.normalizedKey == req.barcode.normalizedKey }
                val matchedExisting = existingByCombo[canonical]
                if (existingOwner != null && existingOwner.skuId != matchedExisting?.id) {
                    issues += VariantAdminIssue(VariantAdminRejectionCode.BARCODE_COLLISION, index, req.skuId,
                        "Barcode already bound to another SKU ${existingOwner.skuId}")
                    continue
                }
                if (existingOwner == null && !existingBarcodes.add(key)) {
                    issues += VariantAdminIssue(VariantAdminRejectionCode.BARCODE_COLLISION, index, req.skuId,
                        "Duplicate barcode in selected variant batch")
                    continue
                }
            }

            val existing = existingByCombo[canonical]
            if (existing != null) {
                if (req.skuId != existing.id || req.skuKey != existing.key) {
                    issues += VariantAdminIssue(VariantAdminRejectionCode.IMMUTABLE_EXISTING_SKU_IDENTITY, index, req.skuId,
                        "Existing variant combination is bound to SKU ${existing.id}/${existing.key.original} and cannot change identity")
                    continue
                }
                val disp = if (existing.status == CatalogStatus.ACTIVE) {
                    existingActiveCount++
                    VariantPreviewDisposition.EXISTING_ACTIVE_SKU
                } else {
                    existingArchivedCount++
                    VariantPreviewDisposition.EXISTING_ARCHIVED_SKU
                }
                rows += VariantPreviewRow(canonical, existing.id, existing.key, disp, resolvedPrice,
                    req.barcodeNamespaceId, req.barcode, draftedSku = null)
            } else {
                if (req.skuId in allExistingSkuIds || !seenNewSkuIds.add(req.skuId)) {
                    issues += VariantAdminIssue(VariantAdminRejectionCode.DUPLICATE_SKU_ID, index, req.skuId,
                        "SKU ID ${req.skuId} is already in use")
                    continue
                }
                if (req.skuKey in allExistingSkuKeys || !seenNewSkuKeys.add(req.skuKey)) {
                    issues += VariantAdminIssue(VariantAdminRejectionCode.DUPLICATE_SKU_KEY, index, req.skuId,
                        "SKU key ${req.skuKey.original} is already in use")
                    continue
                }
                val drafted = CatalogSku(
                    id = req.skuId,
                    revision = Revision(1),
                    productId = product.id,
                    key = req.skuKey,
                    baseUnitId = defaults.baseUnitId,
                    quantityScale = defaults.quantityScale,
                    capabilities = defaults.capabilities,
                    variantValues = canonical,
                    saleUnits = emptyList(),
                    status = CatalogStatus.ACTIVE,
                    bounds = def.bounds,
                )
                newCount++
                rows += VariantPreviewRow(canonical, drafted.id, drafted.key, VariantPreviewDisposition.NEW_VARIANT_SKU,
                    resolvedPrice, req.barcodeNamespaceId, req.barcode, draftedSku = drafted)
            }
        }
        return if (issues.isNotEmpty()) VariantMatrixPreviewResult.Rejected(issues)
        else VariantMatrixPreviewResult.Ready(
            VariantMatrixPreview(company, product.id, product.revision, rows, newCount, existingActiveCount, existingArchivedCount, rows.size),
        )
    }

    /**
     * Plans bulk price, barcode, and clothing-label administration for an explicit set of active
     * variant SKUs belonging to a single product, enforcing namespace/format/collision guards.
     */
    public fun planBulkAdministration(
        catalog: ValidatedCompanyCatalog,
        request: BulkVariantAdministrationRequest,
    ): BulkVariantAdministrationResult {
        val def = catalog.definition
        val idx = catalog.index
        val issues = mutableListOf<VariantAdminIssue>()
        if (request.company != def.scope) {
            return BulkVariantAdministrationResult.Rejected(listOf(
                VariantAdminIssue(VariantAdminRejectionCode.WRONG_COMPANY, detail = "Bulk administration company mismatch"),
            ))
        }
        val product = idx.products[request.productId]
            ?: return BulkVariantAdministrationResult.Rejected(listOf(
                VariantAdminIssue(VariantAdminRejectionCode.PRODUCT_NOT_FOUND, detail = "Product ${request.productId} not found"),
            ))
        if (product.status != CatalogStatus.ACTIVE) {
            return BulkVariantAdministrationResult.Rejected(listOf(
                VariantAdminIssue(VariantAdminRejectionCode.PRODUCT_ARCHIVED, detail = "Archived product ${request.productId} cannot receive bulk updates"),
            ))
        }
        if (request.skuIds.isEmpty()) {
            return BulkVariantAdministrationResult.Rejected(listOf(
                VariantAdminIssue(VariantAdminRejectionCode.EMPTY_SELECTION, detail = "Bulk variant update requires at least one SKU"),
            ))
        }
        val distinctSkus = request.skuIds.distinct()
        if (distinctSkus.size != request.skuIds.size) {
            issues += VariantAdminIssue(VariantAdminRejectionCode.DUPLICATE_SKU_ID, detail = "Duplicate SKU ID in bulk request")
        }
        val targetSkus = mutableListOf<CatalogSku>()
        for (skuId in distinctSkus) {
            val sku = idx.skus[skuId]
            if (sku == null || sku.productId != product.id) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.MISSING_TARGET_SKU, skuId = skuId,
                    detail = "SKU $skuId does not belong to product ${product.id}")
            } else if (sku.status != CatalogStatus.ACTIVE) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.ARCHIVED_TARGET_SKU, skuId = skuId,
                    detail = "Archived SKU $skuId cannot be updated in bulk administration")
            } else {
                targetSkus += sku
            }
        }
        val priceUpdates = mutableListOf<BulkVariantPricePlan>()
        if (request.bulkUnitPrice != null) {
            if (request.bulkUnitPrice.currency != Currency.EGP || request.bulkUnitPrice.amount < ExactDecimal.parse("0")) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.INVALID_PRICE_AMOUNT, detail = "Bulk price must be non-negative EGP")
            }
            val ctx = request.priceContext
            val taxCat = request.taxCategoryId
            val from = request.effectiveFrom
            if (ctx == null || ctx !in idx.contexts) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.UNKNOWN_PRICE_CONTEXT, detail = "Valid priceContext required for bulk price updates")
            }
            if (taxCat == null || taxCat !in idx.taxCategories) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.UNKNOWN_TAX_CATEGORY, detail = "Valid taxCategoryId required for bulk price updates")
            }
            if (from == null) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.INVALID_PRICE_AMOUNT, detail = "effectiveFrom required for bulk price updates")
            }
            if (ctx != null && taxCat != null && from != null && issues.isEmpty()) {
                val terms = CatalogPriceTerms(request.bulkUnitPrice, request.taxInclusion, taxCat)
                for (sku in targetSkus) {
                    priceUpdates += BulkVariantPricePlan(sku.id, ctx, terms, from)
                }
            }
        }

        val barcodeUpdates = mutableListOf<BulkVariantBarcodePlan>()
        val batchBarcodes = mutableSetOf<Pair<DomainId, String>>()
        for ((skuId, pair) in request.barcodeAssignments) {
            val sku = targetSkus.singleOrNull { it.id == skuId }
            if (sku == null) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.MISSING_TARGET_SKU, skuId = skuId,
                    detail = "Barcode assignment targets SKU $skuId not in selected active target set")
                continue
            }
            val (nsId, code) = pair
            val ns = idx.namespaces[nsId]
            if (ns == null) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.UNKNOWN_BARCODE_NAMESPACE, skuId = skuId,
                    detail = "Unknown barcode namespace $nsId")
                continue
            }
            if (!matchesBarcodeFormat(ns.format, code.original)) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.INVALID_BARCODE_FORMAT, skuId = skuId,
                    detail = "Barcode ${code.original} violates namespace format ${ns.format}")
                continue
            }
            val owner = def.barcodes.singleOrNull { it.namespaceId == nsId && it.value.normalizedKey == code.normalizedKey }
            if (owner != null && owner.skuId != skuId) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.BARCODE_COLLISION, skuId = skuId,
                    detail = "Barcode ${code.original} collides with SKU ${owner.skuId}")
                continue
            }
            if (!batchBarcodes.add(nsId to code.normalizedKey)) {
                issues += VariantAdminIssue(VariantAdminRejectionCode.BARCODE_COLLISION, skuId = skuId,
                    detail = "Duplicate barcode ${code.original} inside bulk assignment batch")
                continue
            }
            barcodeUpdates += BulkVariantBarcodePlan(skuId, nsId, code, sku.baseUnitId)
        }
        if (issues.isNotEmpty()) return BulkVariantAdministrationResult.Rejected(issues)

        val axisCodeById = product.variantAxes.associate { it.id to it.code.original }
        val labels = if (!request.generateClothingLabels) emptyList() else targetSkus.map { sku ->
            val assignedBarcode = request.barcodeAssignments[sku.id]
            val existingBarcode = def.barcodes.firstOrNull { it.skuId == sku.id && it.status == CatalogStatus.ACTIVE }
            val resolvedNs = assignedBarcode?.first ?: existingBarcode?.namespaceId
            val resolvedBarcodeText = assignedBarcode?.second?.original ?: existingBarcode?.value?.original
            val matchedPriceTerms = if (request.bulkUnitPrice != null) null else {
                idx.activePrices
                    .firstOrNull { it.context == def.policy.standardContext && it.target == CatalogPriceTarget.Sku(sku.id) }?.terms
                    ?: idx.activePrices
                        .firstOrNull { it.context == def.policy.standardContext && it.target == CatalogPriceTarget.Product(product.id) }?.terms
            }
            val resolvedPrice = request.bulkUnitPrice ?: matchedPriceTerms?.unitPrice ?: UnitPrice.parse(Currency.EGP, "0")
            val resolvedTaxInclusion = if (request.bulkUnitPrice != null) request.taxInclusion
                else matchedPriceTerms?.taxInclusion ?: request.taxInclusion
            val summary = canonicalCombo(sku.variantValues).joinToString(" / ") { v ->
                "${axisCodeById[v.axisId] ?: v.axisId.value}: ${v.value.original}"
            }
            VariantClothingLabel(
                company = request.company,
                productId = product.id,
                productName = product.name,
                skuId = sku.id,
                skuKey = sku.key,
                variantSummary = summary,
                variantValues = canonicalCombo(sku.variantValues),
                barcodeNamespaceId = resolvedNs,
                barcodeText = resolvedBarcodeText,
                displayUnitPrice = resolvedPrice,
                taxInclusion = resolvedTaxInclusion,
            )
        }
        return BulkVariantAdministrationResult.Planned(
            BulkVariantAdministrationPlan(request.company, product.id, targetSkus.map { it.id }, priceUpdates, barcodeUpdates, labels),
        )
    }

    private fun canonicalCombo(values: List<VariantValue>): List<VariantValue> =
        values.sortedBy { it.axisId.value }

    private fun matchesAxesOnly(product: CatalogProduct, values: List<VariantValue>): Boolean {
        if (values.map { it.axisId }.distinct().size != values.size) return false
        val selected = values.associate { it.axisId to it.value }
        return selected.keys == product.variantAxes.map { it.id }.toSet() &&
            product.variantAxes.all { selected[it.id] in it.values }
    }
}
