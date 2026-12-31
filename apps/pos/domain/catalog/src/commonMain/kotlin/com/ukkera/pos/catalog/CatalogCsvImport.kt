package com.ukkera.pos.catalog

import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Barcode
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant

/**
 * Retry-safe CSV catalog import preview and idempotent application (#137 / LF-CAT-08).
 *
 * Enforces:
 * - Explicit column mapping & leading-zero preservation for barcodes and SKU keys.
 * - Complete row validation against the validated company catalog + intra-batch collision guards.
 * - Preservation of unaffected existing records; never downgrades a tracked SKU into an untracked service.
 * - Persistent import identity (`importId` + `importContentDigest` + `operationId`) so crash/network
 *   retries return the exact committed result without duplicate SKUs, and reusing `importId` with
 *   different CSV bytes fails closed (`CONFLICTING_IMPORT_IDENTITY`).
 */
public data class CatalogCsvColumnMapping(
    public val skuIdColumn: String = "sku_id",
    public val productIdColumn: String = "product_id",
    public val skuKeyColumn: String = "sku_key",
    public val productNameColumn: String = "product_name",
    public val baseUnitCodeColumn: String = "base_unit",
    public val quantityScaleColumn: String = "quantity_scale",
    public val trackingColumn: String = "tracking",
    public val fulfillmentColumn: String = "fulfillment",
    public val unitPriceColumn: String = "unit_price_egp",
    public val barcodeNamespaceCodeColumn: String = "barcode_namespace",
    public val barcodeColumn: String = "barcode",
    public val measuredColumn: String = "measured",
    public val requiresExpiryColumn: String = "requires_expiry",
)

public enum class CatalogCsvRowIssueCode {
    MALFORMED_CSV_ROW,
    MISSING_REQUIRED_FIELD,
    INVALID_UUID,
    INVALID_CODE,
    UNKNOWN_UNIT_CODE,
    INVALID_SCALE,
    INVALID_TRACKING,
    INVALID_FULFILLMENT,
    TRACKED_TO_UNTRACKED_SERVICE_FORBIDDEN,
    INVALID_PRICE,
    UNKNOWN_BARCODE_NAMESPACE,
    INVALID_BARCODE_FORMAT,
    DUPLICATE_SKU_ID_IN_BATCH,
    DUPLICATE_SKU_KEY,
    BARCODE_COLLISION,
    PRODUCT_IDENTITY_CONFLICT,
    ARCHIVED_PRODUCT_TARGET,
    ENGINEERING_BOUND_EXCEEDED,
    INVALID_BOOLEAN,
    BASE_UNIT_CHANGE_FORBIDDEN,
}

public data class CatalogCsvRowIssue(
    public val rowNumber: Int,
    public val code: CatalogCsvRowIssueCode,
    public val column: String? = null,
    public val detail: String,
)

public data class CatalogCsvParsedRow(
    public val rowNumber: Int,
    public val skuId: DomainId,
    public val productId: DomainId,
    public val skuKey: Code,
    public val productName: Code,
    public val baseUnitId: DomainId,
    public val quantityScale: Int,
    public val tracking: StockTracking,
    public val fulfillment: FulfillmentKind,
    public val measured: Boolean,
    public val requiresExpiry: Boolean,
    public val unitPrice: UnitPrice,
    public val barcodeNamespaceId: DomainId?,
    public val barcode: Barcode?,
    public val updatesExistingSku: Boolean,
)

public data class CatalogCsvImportPreview(
    public val importId: DomainId,
    public val company: CompanyScope,
    public val baseCatalogRevision: Revision,
    public val contentDigest: PayloadDigest,
    public val totalRows: Int,
    public val acceptedRows: List<CatalogCsvParsedRow>,
    public val issues: List<CatalogCsvRowIssue>,
    public val unaffectedExistingSkuCount: Int,
) {
    public val valid: Boolean get() = issues.isEmpty() && acceptedRows.isNotEmpty()
}

public enum class CatalogCsvImportApplyFailure {
    WRONG_COMPANY,
    STALE_CATALOG_REVISION,
    PREVIEW_HAS_ISSUES,
    EMPTY_IMPORT,
    CONFLICTING_IMPORT_IDENTITY,
    MISSING_TAX_CATEGORY,
}

/** Durable checkpoint persisted atomically with the catalog activation so retries are idempotent. */
public data class CatalogCsvImportCheckpoint(
    public val importId: DomainId,
    public val operationId: OperationId,
    public val company: CompanyScope,
    public val contentDigest: PayloadDigest,
    public val baseCatalogRevision: Revision,
    public val resultingCatalogRevision: Revision,
    public val appliedSkuIds: List<DomainId>,
    public val unaffectedExistingSkuCount: Int,
    public val committedAt: UtcInstant,
    public val createdSkuIds: List<DomainId> = emptyList(),
    public val updatedSkuIds: List<DomainId> = emptyList(),
)

public sealed interface CatalogCsvImportApplyResult {
    public data class Applied(
        public val checkpoint: CatalogCsvImportCheckpoint,
        public val createdSkuIds: List<DomainId>,
        public val updatedSkuIds: List<DomainId>,
        public val resultingSkus: List<CatalogSku>,
        public val resultingBarcodes: List<CatalogBarcodeBinding>,
        public val idempotentReplay: Boolean,
        public val resultingProducts: List<CatalogProduct> = emptyList(),
        public val resultingPrices: List<CompanyPriceRule> = emptyList(),
    ) : CatalogCsvImportApplyResult

    public data class Rejected(
        public val reason: CatalogCsvImportApplyFailure,
        public val detail: String,
    ) : CatalogCsvImportApplyResult
}

public object CatalogCsvImporter {
    private class CsvParseException(
        val rowNumber: Int,
        message: String,
    ) : IllegalArgumentException(message)

    private fun parseCsvBoolean(raw: String): Boolean? = when (raw) {
        "", "false", "0", "no" -> false
        "true", "1", "yes" -> true
        else -> null
    }

    private fun buildImportedCapabilities(
        existing: CatalogSku?,
        tracking: StockTracking,
        fulfillment: FulfillmentKind,
        measured: Boolean,
        requiresExpiry: Boolean,
    ): SkuCapabilities = SkuCapabilities(
        canPurchase = existing?.capabilities?.canPurchase ?: (fulfillment != FulfillmentKind.SERVICE),
        canSell = existing?.capabilities?.canSell ?: true,
        canProduce = existing?.capabilities?.canProduce ?: false,
        tracking = tracking,
        measured = measured,
        requiresExpiry = requiresExpiry,
        ingredient = existing?.capabilities?.ingredient ?: false,
        fulfillment = fulfillment,
        composition = existing?.capabilities?.composition,
        serviceCharging = if (fulfillment == FulfillmentKind.SERVICE)
            (existing?.capabilities?.serviceCharging ?: ServiceCharging.FIXED) else null,
        container = existing?.capabilities?.container,
    )

    /**
     * Parses RFC-4180 CSV text without altering leading zeros or stripping significant internal characters.
     * Throws [IllegalArgumentException] on unterminated quotes at EOF, mid-field unescaped quotes,
     * or trailing characters after a closing quote.
     */
    public fun parseCsvTable(csvText: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var rowNumber = 1
        var inQuotes = false
        var fieldStart = true
        var afterClosingQuote = false
        var i = 0
        val n = csvText.length
        while (i < n) {
            val ch = csvText[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < n && csvText[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                        afterClosingQuote = true
                    }
                } else {
                    field.append(ch)
                }
            } else if (afterClosingQuote) {
                when (ch) {
                    ',' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        fieldStart = true
                        afterClosingQuote = false
                    }
                    '\r' -> {
                        if (i + 1 < n && csvText[i + 1] == '\n') i++
                        currentRow += field.toString()
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows += currentRow.toList()
                            rowNumber++
                        }
                        currentRow.clear()
                        fieldStart = true
                        afterClosingQuote = false
                    }
                    '\n' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows += currentRow.toList()
                            rowNumber++
                        }
                        currentRow.clear()
                        fieldStart = true
                        afterClosingQuote = false
                    }
                    else -> throw CsvParseException(
                        rowNumber,
                        "Unexpected character '$ch' after closing quote in CSV row $rowNumber",
                    )
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (!fieldStart) {
                            throw CsvParseException(
                                rowNumber,
                                "Unescaped quote inside unquoted field in CSV row $rowNumber",
                            )
                        }
                        inQuotes = true
                        fieldStart = false
                    }
                    ',' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        fieldStart = true
                    }
                    '\r' -> {
                        if (i + 1 < n && csvText[i + 1] == '\n') i++
                        currentRow += field.toString()
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows += currentRow.toList()
                            rowNumber++
                        }
                        currentRow.clear()
                        fieldStart = true
                    }
                    '\n' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows += currentRow.toList()
                            rowNumber++
                        }
                        currentRow.clear()
                        fieldStart = true
                    }
                    else -> {
                        field.append(ch)
                        fieldStart = false
                    }
                }
            }
            i++
        }
        if (inQuotes) {
            throw CsvParseException(
                rowNumber,
                "Unterminated quoted field at end of CSV in row $rowNumber",
            )
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            if (currentRow.any { it.isNotEmpty() }) rows += currentRow.toList()
        }
        return rows
    }

    /**
     * Validates a CSV catalog payload against [catalog] without mutating any state.
     * Computes a canonical SHA-256 [CatalogCsvImportPreview.contentDigest] bound to [company],
     * [mapping], and exact raw CSV bytes so retries are cryptographically tied to the reviewed preview.
     */
    public fun preview(
        importId: DomainId,
        catalog: ValidatedCompanyCatalog,
        csvText: String,
        mapping: CatalogCsvColumnMapping = CatalogCsvColumnMapping(),
    ): CatalogCsvImportPreview {
        val def = catalog.definition
        val idx = catalog.index
        val digestInput = buildString {
            fun appendField(value: String) {
                append(value.length).append(':').append(value).append('\n')
            }
            appendField(def.scope.organizationId.value)
            appendField(def.scope.companyId.value)
            appendField(mapping.skuIdColumn)
            appendField(mapping.productIdColumn)
            appendField(mapping.skuKeyColumn)
            appendField(mapping.productNameColumn)
            appendField(mapping.baseUnitCodeColumn)
            appendField(mapping.quantityScaleColumn)
            appendField(mapping.trackingColumn)
            appendField(mapping.fulfillmentColumn)
            appendField(mapping.unitPriceColumn)
            appendField(mapping.barcodeNamespaceCodeColumn)
            appendField(mapping.barcodeColumn)
            appendField(mapping.measuredColumn)
            appendField(mapping.requiresExpiryColumn)
            appendField(csvText)
        }
        val contentDigest = sha256(digestInput.encodeToByteArray())
        val table = try {
            parseCsvTable(csvText)
        } catch (e: CsvParseException) {
            return CatalogCsvImportPreview(
                importId, def.scope, def.revision, contentDigest, 0, emptyList(),
                listOf(
                    CatalogCsvRowIssue(
                        rowNumber = e.rowNumber,
                        code = CatalogCsvRowIssueCode.MALFORMED_CSV_ROW,
                        detail = e.message ?: "Malformed CSV syntax",
                    ),
                ),
                def.skus.size,
            )
        }
        if (table.size < 2) {
            return CatalogCsvImportPreview(
                importId, def.scope, def.revision, contentDigest, 0, emptyList(),
                listOf(CatalogCsvRowIssue(1, CatalogCsvRowIssueCode.MALFORMED_CSV_ROW, detail = "CSV must contain a header row and at least one data row")),
                def.skus.size,
            )
        }
        val headers = table.first().map { it.trim() }
        val headerIndex = LinkedHashMap<String, Int>(headers.size * 2)
        val duplicateHeaderIssues = mutableListOf<CatalogCsvRowIssue>()
        for ((i, h) in headers.withIndex()) {
            if (headerIndex.put(h, i) != null) {
                duplicateHeaderIssues += CatalogCsvRowIssue(
                    rowNumber = 1,
                    code = CatalogCsvRowIssueCode.MALFORMED_CSV_ROW,
                    column = h.ifEmpty { null },
                    detail = "Duplicate CSV column header '$h'",
                )
            }
        }
        if (duplicateHeaderIssues.isNotEmpty()) {
            return CatalogCsvImportPreview(
                importId, def.scope, def.revision, contentDigest, table.size - 1, emptyList(),
                duplicateHeaderIssues,
                def.skus.size,
            )
        }
        val dataRows = table.drop(1)
        if (dataRows.size > def.bounds.maxEntities) {
            return CatalogCsvImportPreview(
                importId, def.scope, def.revision, contentDigest, dataRows.size, emptyList(),
                listOf(CatalogCsvRowIssue(1, CatalogCsvRowIssueCode.ENGINEERING_BOUND_EXCEEDED, detail = "CSV rows exceed catalog bound ${def.bounds.maxEntities}")),
                def.skus.size,
            )
        }

        val unitByCode = def.units.associateBy { it.code.original }
        val namespaceByCode = def.barcodeNamespaces.associateBy { it.code.original }
        val existingSkuKeyOwner = def.skus.associate { it.key.original to it.id }
        val existingBarcodeByKey = def.barcodes.associateBy { it.namespaceId to it.value.normalizedKey }

        val seenSkuIds = mutableSetOf<DomainId>()
        val seenSkuKeys = mutableMapOf<String, DomainId>()
        val seenBarcodes = mutableMapOf<Pair<DomainId, String>, DomainId>()
        val accepted = mutableListOf<CatalogCsvParsedRow>()
        val issues = mutableListOf<CatalogCsvRowIssue>()

        fun cell(row: List<String>, colName: String): String? {
            val col = headerIndex[colName] ?: return null
            return row.getOrNull(col)
        }

        for ((offset, rawRow) in dataRows.withIndex()) {
            val rowNum = offset + 2
            if (rawRow.size != headers.size) {
                issues += CatalogCsvRowIssue(rowNum, CatalogCsvRowIssueCode.MALFORMED_CSV_ROW,
                    detail = "Expected ${headers.size} columns, found ${rawRow.size}")
                continue
            }
            val skuIdRaw = cell(rawRow, mapping.skuIdColumn)?.trim().orEmpty()
            val productIdRaw = cell(rawRow, mapping.productIdColumn)?.trim().orEmpty()
            val skuKeyRaw = cell(rawRow, mapping.skuKeyColumn).orEmpty() // preserve exact leading zeros!
            val productNameRaw = cell(rawRow, mapping.productNameColumn)?.trim().orEmpty()
            val unitCodeRaw = cell(rawRow, mapping.baseUnitCodeColumn)?.trim().orEmpty()
            val scaleRaw = cell(rawRow, mapping.quantityScaleColumn)?.trim().orEmpty()
            val trackingRaw = cell(rawRow, mapping.trackingColumn)?.trim()?.uppercase().orEmpty()
            val fulfillmentRaw = cell(rawRow, mapping.fulfillmentColumn)?.trim()?.uppercase().orEmpty()
            val priceRaw = cell(rawRow, mapping.unitPriceColumn)?.trim().orEmpty()
            val nsCodeRaw = cell(rawRow, mapping.barcodeNamespaceCodeColumn)?.trim().orEmpty()
            val barcodeRaw = cell(rawRow, mapping.barcodeColumn).orEmpty() // preserve leading zeros!
            val measuredRaw = cell(rawRow, mapping.measuredColumn)?.trim()?.lowercase().orEmpty()
            val expiryRaw = cell(rawRow, mapping.requiresExpiryColumn)?.trim()?.lowercase().orEmpty()

            var rowInvalid = false
            fun fail(code: CatalogCsvRowIssueCode, col: String, msg: String) {
                issues += CatalogCsvRowIssue(rowNum, code, col, msg)
                rowInvalid = true
            }

            val skuId = try { DomainId(skuIdRaw) } catch (_: Exception) {
                fail(CatalogCsvRowIssueCode.INVALID_UUID, mapping.skuIdColumn, "Invalid SKU UUID '$skuIdRaw'"); null
            }
            val productId = try { DomainId(productIdRaw) } catch (_: Exception) {
                fail(CatalogCsvRowIssueCode.INVALID_UUID, mapping.productIdColumn, "Invalid product UUID '$productIdRaw'"); null
            }
            val skuKey = try { Code.exact(skuKeyRaw) } catch (_: Exception) {
                fail(CatalogCsvRowIssueCode.INVALID_CODE, mapping.skuKeyColumn, "Invalid SKU key '$skuKeyRaw'"); null
            }
            val productName = try { Code.exact(productNameRaw) } catch (_: Exception) {
                fail(CatalogCsvRowIssueCode.INVALID_CODE, mapping.productNameColumn, "Invalid product name '$productNameRaw'"); null
            }
            val unit = unitByCode[unitCodeRaw]
            if (unit == null) fail(CatalogCsvRowIssueCode.UNKNOWN_UNIT_CODE, mapping.baseUnitCodeColumn, "Unknown unit code '$unitCodeRaw'")
            val scale = scaleRaw.toIntOrNull()
            if (scale == null || scale !in 0..6 || (unit != null && scale > unit.maximumScale)) {
                fail(CatalogCsvRowIssueCode.INVALID_SCALE, mapping.quantityScaleColumn, "Invalid scale '$scaleRaw'")
            }
            val tracking = StockTracking.entries.firstOrNull { it.name == trackingRaw }
            if (tracking == null) fail(CatalogCsvRowIssueCode.INVALID_TRACKING, mapping.trackingColumn, "Invalid tracking '$trackingRaw'")
            val fulfillment = if (fulfillmentRaw.isEmpty()) FulfillmentKind.RETAIL
                else FulfillmentKind.entries.firstOrNull { it.name == fulfillmentRaw }
            if (fulfillment == null) fail(CatalogCsvRowIssueCode.INVALID_FULFILLMENT, mapping.fulfillmentColumn, "Invalid fulfillment '$fulfillmentRaw'")
            val unitPrice = try {
                val p = UnitPrice.parse(Currency.EGP, priceRaw)
                if (p.amount < ExactDecimal.parse("0")) error("negative")
                p
            } catch (_: Exception) {
                fail(CatalogCsvRowIssueCode.INVALID_PRICE, mapping.unitPriceColumn, "Invalid EGP price '$priceRaw'"); null
            }

            val measured = parseCsvBoolean(measuredRaw)
            if (measured == null) {
                fail(
                    CatalogCsvRowIssueCode.INVALID_BOOLEAN,
                    mapping.measuredColumn,
                    "Invalid boolean '$measuredRaw' (expected true/false, 1/0, yes/no, or blank)",
                )
            }
            val requiresExpiry = parseCsvBoolean(expiryRaw)
            if (requiresExpiry == null) {
                fail(
                    CatalogCsvRowIssueCode.INVALID_BOOLEAN,
                    mapping.requiresExpiryColumn,
                    "Invalid boolean '$expiryRaw' (expected true/false, 1/0, yes/no, or blank)",
                )
            }

            var nsId: DomainId? = null
            var parsedBarcode: Barcode? = null
            if (nsCodeRaw.isNotEmpty() || barcodeRaw.isNotEmpty()) {
                val ns = namespaceByCode[nsCodeRaw]
                if (ns == null) {
                    fail(CatalogCsvRowIssueCode.UNKNOWN_BARCODE_NAMESPACE, mapping.barcodeNamespaceCodeColumn, "Unknown barcode namespace '$nsCodeRaw'")
                } else {
                    nsId = ns.id
                    if (!matchesBarcodeFormat(ns.format, barcodeRaw)) {
                        fail(CatalogCsvRowIssueCode.INVALID_BARCODE_FORMAT, mapping.barcodeColumn, "Barcode '$barcodeRaw' fails ${ns.format} validation")
                    } else {
                        parsedBarcode = try { Barcode.exact(barcodeRaw) } catch (_: Exception) {
                            fail(CatalogCsvRowIssueCode.INVALID_BARCODE_FORMAT, mapping.barcodeColumn, "Barcode '$barcodeRaw' invalid"); null
                        }
                    }
                }
            }
            if (rowInvalid || skuId == null || productId == null || skuKey == null || productName == null ||
                unit == null || scale == null || tracking == null || fulfillment == null || unitPrice == null ||
                measured == null || requiresExpiry == null) continue

            if (tracking == StockTracking.SERIAL && (scale > 0 || measured || unit.dimension != UnitDimension.COUNT)) {
                fail(
                    CatalogCsvRowIssueCode.INVALID_TRACKING,
                    mapping.trackingColumn,
                    "SERIAL-tracked SKU $skuId must use a COUNT unit with quantityScale == 0 and measured == false",
                )
            }
            if (fulfillment == FulfillmentKind.SERVICE && (tracking != StockTracking.NONE || measured || requiresExpiry)) {
                fail(
                    CatalogCsvRowIssueCode.INVALID_FULFILLMENT,
                    mapping.fulfillmentColumn,
                    "SERVICE SKU $skuId must use tracking=NONE, measured=false, requiresExpiry=false",
                )
            }

            if (!seenSkuIds.add(skuId)) {
                fail(CatalogCsvRowIssueCode.DUPLICATE_SKU_ID_IN_BATCH, mapping.skuIdColumn, "Duplicate SKU ID $skuId in CSV batch")
            }
            val existingSku = idx.skus[skuId]
            val existingProduct = idx.products[productId]
            if (existingSku != null) {
                if (existingSku.productId != productId) {
                    fail(CatalogCsvRowIssueCode.PRODUCT_IDENTITY_CONFLICT, mapping.productIdColumn, "Existing SKU $skuId belongs to product ${existingSku.productId}")
                }
                if (existingSku.baseUnitId != unit.id) {
                    fail(
                        CatalogCsvRowIssueCode.BASE_UNIT_CHANGE_FORBIDDEN,
                        mapping.baseUnitCodeColumn,
                        "Existing SKU $skuId cannot change base unit from ${existingSku.baseUnitId} to ${unit.id} via CSV import",
                    )
                }
                if (existingSku.status != CatalogStatus.ACTIVE) {
                    fail(CatalogCsvRowIssueCode.ARCHIVED_PRODUCT_TARGET, mapping.skuIdColumn, "Cannot update archived SKU $skuId via CSV import")
                }
                if (existingProduct != null && existingProduct.status != CatalogStatus.ACTIVE) {
                    fail(CatalogCsvRowIssueCode.ARCHIVED_PRODUCT_TARGET, mapping.productIdColumn, "Cannot update SKU under archived product $productId")
                }
                // Requirement: a tracked sold-out SKU must NEVER become an untracked service.
                if (existingSku.capabilities.tracking != StockTracking.NONE &&
                    (tracking == StockTracking.NONE || fulfillment == FulfillmentKind.SERVICE)) {
                    fail(CatalogCsvRowIssueCode.TRACKED_TO_UNTRACKED_SERVICE_FORBIDDEN, mapping.trackingColumn,
                        "Tracked SKU $skuId cannot be downgraded to untracked/service via CSV import")
                }
            } else {
                if (existingProduct != null && existingProduct.status != CatalogStatus.ACTIVE) {
                    fail(CatalogCsvRowIssueCode.ARCHIVED_PRODUCT_TARGET, mapping.productIdColumn, "Cannot import SKU under archived product $productId")
                }
            }
            if (!rowInvalid) {
                val candidateCaps = buildImportedCapabilities(existingSku, tracking, fulfillment, measured, requiresExpiry)
                val candidateSku = CatalogSku(
                    id = skuId,
                    revision = existingSku?.revision?.next() ?: Revision(1),
                    productId = productId,
                    key = skuKey,
                    baseUnitId = unit.id,
                    quantityScale = scale,
                    capabilities = candidateCaps,
                    variantValues = existingSku?.variantValues.orEmpty(),
                    saleUnits = existingSku?.saleUnits.orEmpty(),
                    status = CatalogStatus.ACTIVE,
                    bounds = def.bounds,
                )
                val capDiagnostics = CatalogDiagnostics(def.bounds)
                validateCapabilities(idx, candidateSku, capDiagnostics)
                for (capIssue in capDiagnostics.issues) {
                    val lower = capIssue.detail.lowercase()
                    val isTrackingOrScale = "expiry" in lower || "serial" in lower || "precision" in lower ||
                        "measured" in lower || "lot" in lower || "ingredient" in lower
                    val issueCode = if (isTrackingOrScale) CatalogCsvRowIssueCode.INVALID_TRACKING
                        else CatalogCsvRowIssueCode.INVALID_FULFILLMENT
                    val issueCol = if (isTrackingOrScale) mapping.trackingColumn else mapping.fulfillmentColumn
                    fail(issueCode, issueCol, capIssue.detail)
                }
            }
            val existingKeyOwner = existingSkuKeyOwner[skuKey.original]
            if (existingKeyOwner != null && existingKeyOwner != skuId) {
                fail(CatalogCsvRowIssueCode.DUPLICATE_SKU_KEY, mapping.skuKeyColumn, "SKU key '${skuKey.original}' already belongs to $existingKeyOwner")
            }
            val batchKeyOwner = seenSkuKeys[skuKey.original]
            if (batchKeyOwner == null) seenSkuKeys[skuKey.original] = skuId
            if (batchKeyOwner != null && batchKeyOwner != skuId) {
                fail(CatalogCsvRowIssueCode.DUPLICATE_SKU_KEY, mapping.skuKeyColumn, "SKU key '${skuKey.original}' duplicated in CSV batch")
            }
            if (nsId != null && parsedBarcode != null) {
                val bKey = nsId to parsedBarcode.normalizedKey
                val existingBinding = existingBarcodeByKey[bKey]
                if (existingBinding != null && existingBinding.skuId != skuId) {
                    fail(CatalogCsvRowIssueCode.BARCODE_COLLISION, mapping.barcodeColumn, "Barcode '${parsedBarcode.original}' collides with existing SKU ${existingBinding.skuId}")
                } else if (existingBinding != null && existingBinding.status != CatalogStatus.ACTIVE) {
                    fail(CatalogCsvRowIssueCode.BARCODE_COLLISION, mapping.barcodeColumn, "Barcode '${parsedBarcode.original}' is archived and cannot be rebound as active")
                }
                val batchOwner = seenBarcodes[bKey]
                if (batchOwner == null) seenBarcodes[bKey] = skuId
                if (batchOwner != null && batchOwner != skuId) {
                    fail(CatalogCsvRowIssueCode.BARCODE_COLLISION, mapping.barcodeColumn, "Barcode '${parsedBarcode.original}' duplicated in CSV batch")
                }
            }
            if (!rowInvalid) {
                accepted += CatalogCsvParsedRow(
                    rowNumber = rowNum,
                    skuId = skuId,
                    productId = productId,
                    skuKey = skuKey,
                    productName = productName,
                    baseUnitId = unit.id,
                    quantityScale = scale,
                    tracking = tracking,
                    fulfillment = fulfillment,
                    measured = measured,
                    requiresExpiry = requiresExpiry,
                    unitPrice = unitPrice,
                    barcodeNamespaceId = nsId,
                    barcode = parsedBarcode,
                    updatesExistingSku = existingSku != null,
                )
            }
        }
        val touchedExisting = accepted.count { it.updatesExistingSku }
        val unaffected = (def.skus.size - touchedExisting).coerceAtLeast(0)
        return CatalogCsvImportPreview(importId, def.scope, def.revision, contentDigest, dataRows.size, accepted, issues, unaffected)
    }

    /**
     * Applies a validated [preview] idempotently with persistent [importId] + [contentDigest] tracking.
     * - If [existingCheckpoint] matches `importId`, `contentDigest`, AND `company`: returns the exact
     *   idempotent replay without creating duplicate SKUs or advancing revisions.
     * - If [existingCheckpoint] has a DIFFERENT `importId`, `contentDigest`, or `company`: rejects with
     *   [CatalogCsvImportApplyFailure.CONFLICTING_IMPORT_IDENTITY].
     * - All untouched existing SKUs and barcodes in [catalog] are preserved verbatim.
     */
    public fun apply(
        catalog: ValidatedCompanyCatalog,
        preview: CatalogCsvImportPreview,
        operationId: OperationId,
        at: UtcInstant,
        existingCheckpoint: CatalogCsvImportCheckpoint? = null,
        priceRuleIdAllocator: (rowNumber: Int, skuId: DomainId) -> DomainId = { _, skuId -> skuId },
        defaultTaxCategoryId: DomainId? = null,
        defaultTaxInclusion: CatalogTaxInclusion = CatalogTaxInclusion.INCLUSIVE,
        barcodeIdAllocator: (rowNumber: Int, skuId: DomainId) -> DomainId,
    ): CatalogCsvImportApplyResult {
        val def = catalog.definition
        if (preview.company != def.scope) {
            return CatalogCsvImportApplyResult.Rejected(CatalogCsvImportApplyFailure.WRONG_COMPANY, "Import preview belongs to another company")
        }
        if (existingCheckpoint != null) {
            if (existingCheckpoint.importId != preview.importId ||
                existingCheckpoint.contentDigest != preview.contentDigest ||
                existingCheckpoint.company != preview.company
            ) {
                val detail = if (existingCheckpoint.importId != preview.importId) {
                    "Existing checkpoint import ID ${existingCheckpoint.importId} does not match preview import ID ${preview.importId}"
                } else {
                    "Import ID ${preview.importId} was already committed with a different CSV payload digest"
                }
                return CatalogCsvImportApplyResult.Rejected(
                    CatalogCsvImportApplyFailure.CONFLICTING_IMPORT_IDENTITY,
                    detail,
                )
            }
            val replayCreatedIds = when {
                existingCheckpoint.createdSkuIds.isNotEmpty() || existingCheckpoint.updatedSkuIds.isNotEmpty() ->
                    existingCheckpoint.createdSkuIds
                existingCheckpoint.appliedSkuIds.isNotEmpty() -> {
                    val appliedSet = existingCheckpoint.appliedSkuIds.toSet()
                    preview.acceptedRows.filter { !it.updatesExistingSku && it.skuId in appliedSet }.map { it.skuId }
                }
                else -> emptyList()
            }
            val replayUpdatedIds = when {
                existingCheckpoint.createdSkuIds.isNotEmpty() || existingCheckpoint.updatedSkuIds.isNotEmpty() ->
                    existingCheckpoint.updatedSkuIds
                existingCheckpoint.appliedSkuIds.isNotEmpty() -> {
                    val appliedSet = existingCheckpoint.appliedSkuIds.toSet()
                    preview.acceptedRows.filter { it.updatesExistingSku && it.skuId in appliedSet }.map { it.skuId }
                }
                else -> emptyList()
            }
            return CatalogCsvImportApplyResult.Applied(
                checkpoint = existingCheckpoint,
                createdSkuIds = replayCreatedIds,
                updatedSkuIds = replayUpdatedIds,
                resultingSkus = def.skus,
                resultingBarcodes = def.barcodes,
                idempotentReplay = true,
                resultingProducts = def.products,
                resultingPrices = def.priceRules,
            )
        }
        if (preview.baseCatalogRevision != def.revision) {
            return CatalogCsvImportApplyResult.Rejected(
                CatalogCsvImportApplyFailure.STALE_CATALOG_REVISION,
                "Catalog revision moved from ${preview.baseCatalogRevision.value} to ${def.revision.value}; re-preview required",
            )
        }
        if (preview.issues.isNotEmpty()) {
            return CatalogCsvImportApplyResult.Rejected(
                CatalogCsvImportApplyFailure.PREVIEW_HAS_ISSUES,
                "Cannot apply CSV import with ${preview.issues.size} validation issue(s)",
            )
        }
        if (preview.acceptedRows.isEmpty()) {
            return CatalogCsvImportApplyResult.Rejected(CatalogCsvImportApplyFailure.EMPTY_IMPORT, "No accepted rows to import")
        }

        val resolvedTaxCategoryId = defaultTaxCategoryId ?: def.taxCategories.firstOrNull()?.id
        if (resolvedTaxCategoryId == null || resolvedTaxCategoryId !in catalog.index.taxCategories) {
            return CatalogCsvImportApplyResult.Rejected(
                CatalogCsvImportApplyFailure.MISSING_TAX_CATEGORY,
                "Cannot apply CSV import prices without a valid company tax category",
            )
        }

        val productsById = def.products.associateBy { it.id }.toMutableMap()
        val skusById = def.skus.associateBy { it.id }.toMutableMap()
        val barcodes = def.barcodes.toMutableList()
        val prices = def.priceRules.toMutableList()
        val createdIds = mutableListOf<DomainId>()
        val updatedIds = mutableListOf<DomainId>()

        for (row in preview.acceptedRows) {
            if (productsById[row.productId] == null) {
                productsById[row.productId] = CatalogProduct(
                    id = row.productId,
                    revision = Revision(1),
                    name = row.productName,
                    status = CatalogStatus.ACTIVE,
                    bounds = def.bounds,
                )
            }
            val existing = skusById[row.skuId]
            if (existing != null && existing.baseUnitId != row.baseUnitId) {
                return CatalogCsvImportApplyResult.Rejected(
                    CatalogCsvImportApplyFailure.PREVIEW_HAS_ISSUES,
                    "Existing SKU ${row.skuId} cannot change base unit from ${existing.baseUnitId} to ${row.baseUnitId} via CSV import",
                )
            }
            val caps = buildImportedCapabilities(existing, row.tracking, row.fulfillment, row.measured, row.requiresExpiry)
            if (existing != null) {
                skusById[row.skuId] = CatalogSku(
                    id = existing.id,
                    revision = existing.revision.next(),
                    productId = existing.productId,
                    key = row.skuKey,
                    baseUnitId = row.baseUnitId,
                    quantityScale = row.quantityScale,
                    capabilities = caps,
                    variantValues = existing.variantValues,
                    saleUnits = existing.saleUnits,
                    status = existing.status,
                    bounds = def.bounds,
                )
                updatedIds += row.skuId
            } else {
                skusById[row.skuId] = CatalogSku(
                    id = row.skuId,
                    revision = Revision(1),
                    productId = row.productId,
                    key = row.skuKey,
                    baseUnitId = row.baseUnitId,
                    quantityScale = row.quantityScale,
                    capabilities = caps,
                    variantValues = emptyList(),
                    saleUnits = emptyList(),
                    status = CatalogStatus.ACTIVE,
                    bounds = def.bounds,
                )
                createdIds += row.skuId
            }
            val latestStandardPrice = prices
                .filter {
                    it.context == def.policy.standardContext &&
                        it.target == CatalogPriceTarget.Sku(row.skuId) &&
                        it.channel == null &&
                        it.quantityRange.minimum.scaled == 0L &&
                        it.quantityRange.maximumExclusive == null
                }
                .maxByOrNull { it.revision.value }
            if (latestStandardPrice != null) {
                prices += latestStandardPrice.copy(
                    revision = latestStandardPrice.revision.next(),
                    quantityRange = CatalogPriceQuantityRange(Quantity(row.baseUnitId, 0L, row.quantityScale)),
                    period = CatalogEffectivePeriod(at),
                    terms = latestStandardPrice.terms.copy(unitPrice = row.unitPrice),
                )
            } else {
                prices += CompanyPriceRule(
                    id = priceRuleIdAllocator(row.rowNumber, row.skuId),
                    revision = Revision(1),
                    context = def.policy.standardContext,
                    target = CatalogPriceTarget.Sku(row.skuId),
                    priority = 100,
                    channel = null,
                    quantityRange = CatalogPriceQuantityRange(Quantity(row.baseUnitId, 0L, row.quantityScale)),
                    period = CatalogEffectivePeriod(at),
                    terms = CatalogPriceTerms(row.unitPrice, defaultTaxInclusion, resolvedTaxCategoryId),
                )
            }
            if (row.barcodeNamespaceId != null && row.barcode != null &&
                skusById[row.skuId]?.status == CatalogStatus.ACTIVE &&
                productsById[row.productId]?.status == CatalogStatus.ACTIVE
            ) {
                val existingBindingIndex = barcodes.indexOfFirst {
                    it.namespaceId == row.barcodeNamespaceId && it.value.normalizedKey == row.barcode.normalizedKey
                }
                if (existingBindingIndex < 0) {
                    barcodes += CatalogBarcodeBinding(
                        id = barcodeIdAllocator(row.rowNumber, row.skuId),
                        revision = Revision(1),
                        namespaceId = row.barcodeNamespaceId,
                        value = row.barcode,
                        skuId = row.skuId,
                        saleUnitId = row.baseUnitId,
                        status = CatalogStatus.ACTIVE,
                    )
                }
            }
        }
        val nextRevision = def.revision.next()
        val checkpoint = CatalogCsvImportCheckpoint(
            importId = preview.importId,
            operationId = operationId,
            company = def.scope,
            contentDigest = preview.contentDigest,
            baseCatalogRevision = def.revision,
            resultingCatalogRevision = nextRevision,
            appliedSkuIds = createdIds + updatedIds,
            unaffectedExistingSkuCount = preview.unaffectedExistingSkuCount,
            committedAt = at,
            createdSkuIds = createdIds,
            updatedSkuIds = updatedIds,
        )
        return CatalogCsvImportApplyResult.Applied(
            checkpoint = checkpoint,
            createdSkuIds = createdIds,
            updatedSkuIds = updatedIds,
            resultingSkus = skusById.values.toList(),
            resultingBarcodes = barcodes.toList(),
            idempotentReplay = false,
            resultingProducts = productsById.values.toList(),
            resultingPrices = prices.toList(),
        )
    }
}
