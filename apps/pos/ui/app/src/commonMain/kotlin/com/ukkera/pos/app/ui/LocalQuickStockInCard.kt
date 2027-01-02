package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalInputLine
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalPurchasingUiQuery
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalReferenceChoice
import com.ukkera.pos.app.LocalReferenceQuery
import com.ukkera.pos.app.LocalReferenceResult
import com.ukkera.pos.app.LocalReferenceSource
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.normalizeLocalNumber
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private val QUICK_STOCK_DECIMAL_REGEX = Regex("""^(\d+)(?:\.(\d+))?$""")

/**
 * Normalizes a stock-in quantity entered in Western (`0-9`) or Arabic-Indic (`٠-٩`, `۰-۹`)
 * digits, enforcing strict positivity and matching the item's decimal precision [scale].
 */
internal fun normalizeQuickStockQuantity(raw: String, scale: Int): String? {
    val trimmed = normalizeLocalNumber(raw).trim()
    if (trimmed.isEmpty()) return null
    val match = QUICK_STOCK_DECIMAL_REGEX.matchEntire(trimmed) ?: return null
    val whole = match.groupValues[1].trimStart('0').ifEmpty { "0" }
    val frac = match.groupValues[2]
    if (frac.length > scale) return null
    val paddedFrac = frac.padEnd(scale, '0')
    if (whole == "0" && paddedFrac.all { it == '0' }) return null
    return if (scale == 0) whole else "$whole.$paddedFrac"
}

/**
 * Normalizes an optional unit cost in the active branch currency (supports Western and Arabic-Indic
 * digits, 0..6 decimal places). Blank defaults to zero with [fractionDigits]; invalid values return `null`.
 */
internal fun normalizeQuickStockUnitCost(raw: String, fractionDigits: Int = 2): String? {
    require(fractionDigits in 0..6) { "fractionDigits must be in 0..6" }
    val zero = if (fractionDigits == 0) "0" else "0.${"0".repeat(fractionDigits)}"
    val trimmed = normalizeLocalNumber(raw).trim()
    if (trimmed.isEmpty()) return zero
    val match = QUICK_STOCK_DECIMAL_REGEX.matchEntire(trimmed) ?: return null
    val whole = match.groupValues[1].trimStart('0').ifEmpty { "0" }
    val frac = match.groupValues[2]
    if (frac.length > fractionDigits) return null
    if (fractionDigits == 0) return whole
    val paddedFrac = frac.padEnd(fractionDigits, '0')
    return "$whole.$paddedFrac"
}

/**
 * Computes exact total owned value (`quantity * unitCost`) rounded half-up to [fractionDigits]
 * decimal places using integer scaled arithmetic (zero floating-point error).
 */
internal fun computeQuickStockTotalValue(
    normalizedQty: String,
    normalizedUnitCost: String,
    fractionDigits: Int = 2,
): String {
    require(fractionDigits in 0..6) { "fractionDigits must be in 0..6" }
    val zero = if (fractionDigits == 0) "0" else "0.${"0".repeat(fractionDigits)}"
    var currencyScale = 1L
    repeat(fractionDigits) { currencyScale *= 10L }
    val costParts = normalizedUnitCost.split('.')
    val costWhole = costParts[0].toLongOrNull() ?: return zero
    val costFrac = if (fractionDigits == 0) 0L else {
        costParts.getOrNull(1)?.padEnd(fractionDigits, '0')?.take(fractionDigits)?.toLongOrNull() ?: 0L
    }
    if (costWhole > (Long.MAX_VALUE - costFrac) / currencyScale) return zero
    val costMinor = costWhole * currencyScale + costFrac
    if (costMinor <= 0L) return zero
    val qtyParts = normalizedQty.split('.')
    val qtyScale = qtyParts.getOrNull(1)?.length ?: 0
    var scaleFactor = 1L
    repeat(qtyScale) { scaleFactor *= 10L }
    val qtyWhole = qtyParts[0].toLongOrNull() ?: return zero
    val qtyFrac = qtyParts.getOrNull(1)?.toLongOrNull() ?: 0L
    if (qtyWhole > (Long.MAX_VALUE - qtyFrac) / scaleFactor) return zero
    val qtyScaled = qtyWhole * scaleFactor + qtyFrac
    if (qtyScaled > (Long.MAX_VALUE - scaleFactor / 2L) / costMinor) return zero
    val product = (qtyScaled * costMinor + scaleFactor / 2L) / scaleFactor
    return formatFixedDecimal(product, fractionDigits)
}

/**
 * Converts an optional operator note into a valid stock reason code (`a-z`, `0-9`, `.`, `_`, `-`,
 * max 96 chars) as required by the Master inventory contract, defaulting to `"quick_stock_in"`.
 */
internal fun sanitizeQuickStockReason(rawNote: String): String {
    val cleaned = buildString {
        var lastSep = false
        for (ch in rawNote.trim().lowercase()) {
            when {
                ch in 'a'..'z' || ch in '0'..'9' || ch in "._-" -> {
                    append(ch)
                    lastSep = false
                }
                ch.isWhitespace() && isNotEmpty() && !lastSep -> {
                    append('_')
                    lastSep = true
                }
            }
            if (length >= 96) break
        }
    }.trim('_', '.', '-')
    return cleaned.ifEmpty { "quick_stock_in" }
}

/**
 * Picks the default active warehouse: prefers `"Main Store"` (or Arabic equivalent), falling back
 * to the first active warehouse in the authorized list.
 */
internal fun selectDefaultQuickStockWarehouse(warehouses: List<LocalRecord>): LocalRecord? {
    val active = warehouses.filter {
        it.reference.kind == LocalRecordKind.WAREHOUSE &&
            !it.status?.english.equals("Inactive", ignoreCase = true)
    }
    if (active.isEmpty()) return null
    return active.firstOrNull { record ->
        record.title.english.trim().equals("Main Store", ignoreCase = true) ||
            record.title.arabic.trim() == "المخزن الرئيسي"
    } ?: active.first()
}

internal fun extractSkuCodeFromRecord(record: LocalRecord): String? =
    record.values.firstOrNull {
        it.label.english.equals("Code", ignoreCase = true) || it.label.arabic == "الرمز"
    }?.value?.english?.trim()?.takeIf { it.isNotEmpty() }

internal fun extractSkuQuantityScale(skuDetailPage: com.ukkera.pos.app.LocalWorkflowPage): Int {
    val fromPriceControls = skuDetailPage.priceControls?.quantityScale
    if (fromPriceControls != null) return fromPriceControls
    val scaleRow = skuDetailPage.records.firstOrNull()?.values?.firstOrNull {
        it.label.english.contains("precision", ignoreCase = true) ||
            it.label.english.contains("scale", ignoreCase = true)
    }
    return scaleRow?.value?.english?.trim()?.toIntOrNull()?.coerceIn(0, 6) ?: 0
}

internal data class QuickStockSkuMetadata(
    val quantityScale: Int = 0,
    val trackingCode: String = "QUANTITY",
    val requiresExpiry: Boolean = false,
    val canPurchase: Boolean = true,
)

internal fun extractQuickStockSkuMetadata(skuDetailPage: com.ukkera.pos.app.LocalWorkflowPage): QuickStockSkuMetadata {
    val controls = skuDetailPage.priceControls
    val values = skuDetailPage.records.firstOrNull()?.values.orEmpty()
    val tracking = controls?.trackingCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        ?: values.firstOrNull { it.label.english.contains("tracking", ignoreCase = true) }?.value?.english?.trim()?.let { raw ->
            when {
                raw.contains("SERIAL", ignoreCase = true) -> "SERIAL"
                raw.contains("LOT", ignoreCase = true) || raw.contains("BATCH", ignoreCase = true) -> "LOT"
                else -> "QUANTITY"
            }
        } ?: "QUANTITY"
    val requiresExpiry = controls?.requiresExpiry
        ?: values.firstOrNull { it.label.english.contains("expiry", ignoreCase = true) }?.value?.english?.trim()
            ?.let { it.equals("yes", ignoreCase = true) || it.equals("true", ignoreCase = true) }
        ?: false
    val canPurchase = controls?.canPurchase
        ?: values.firstOrNull { it.label.english.contains("purchas", ignoreCase = true) }?.value?.english?.trim()
            ?.let { !it.equals("no", ignoreCase = true) && !it.equals("false", ignoreCase = true) }
        ?: true
    return QuickStockSkuMetadata(
        quantityScale = extractSkuQuantityScale(skuDetailPage),
        trackingCode = tracking,
        requiresExpiry = requiresExpiry,
        canPurchase = canPurchase,
    )
}

internal sealed interface QuickStockInOutcome {
    data class Posted(val quantity: String, val path: QuickStockInPath) : QuickStockInOutcome
    data class Rejected(val message: LocalText) : QuickStockInOutcome
    data class ValidationBlocked(val code: String, val message: LocalText) : QuickStockInOutcome
    data class Problem(val problem: LocalServiceProblem) : QuickStockInOutcome
    data object SupplierRequired : QuickStockInOutcome
    data object PendingRecovery : QuickStockInOutcome
}

internal enum class QuickStockInPath {
    OPENING,
    RECEIPT_POST,
}

internal val DEFAULT_INLINE_SUPPLIER_EN: String
    get() = posResolvedText(
        AppLanguage.ENGLISH,
        Res.string.pos_w19_cat_default_supplier_en,
        Res.string.pos_w19_cat_default_supplier_ar,
    )
internal val DEFAULT_INLINE_SUPPLIER_AR: String
    get() = posResolvedText(
        AppLanguage.ARABIC,
        Res.string.pos_w19_cat_default_supplier_en,
        Res.string.pos_w19_cat_default_supplier_ar,
    )

internal sealed interface QuickSupplierCreateOutcome {
    data class Created(val supplierRef: LocalRecordReference, val name: LocalText) : QuickSupplierCreateOutcome
    data class Rejected(val message: LocalText) : QuickSupplierCreateOutcome
    data class Problem(val problem: LocalServiceProblem) : QuickSupplierCreateOutcome
    data object PendingRecovery : QuickSupplierCreateOutcome
}

/**
 * Runs the genuine Master-enforced `SUPPLIER_CREATE` (`Stage -> Submit -> Acknowledge`) pipeline
 * so both Quick Stock In (when no active supplier exists yet) and Purchasing's 1-click "+ Add
 * supplier" modal create an active supplier without dumping the user into manual staging forms.
 */
internal suspend fun createLocalSupplierInline(
    workflows: LocalWorkflowGateway,
    englishName: String,
    arabicName: String,
    supplierReference: String? = null,
    preferredFormVersion: Int = 1,
    supplierId: DomainId = DomainId.random(),
): QuickSupplierCreateOutcome {
    val cleanEn = englishName.trim()
    val cleanAr = arabicName.trim()
    if (cleanEn.isEmpty() && cleanAr.isEmpty()) {
        return QuickSupplierCreateOutcome.Problem(LocalServiceProblem.INVALID_INPUT)
    }
    val resolvedEn = cleanEn.ifEmpty { cleanAr }
    val resolvedAr = cleanAr.ifEmpty { cleanEn }
    val cleanRef = supplierReference?.trim()?.takeIf { it.isNotEmpty() }

    fun buildIntent(formVersion: Int): LocalCommandIntent {
        val baseValues = buildList {
            add(LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Identifier(supplierId)))
            add(LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(true)))
            add(LocalScalarInput(LocalField.NAME_ENGLISH, LocalScalarValue.Text(resolvedEn)))
            add(LocalScalarInput(LocalField.NAME_ARABIC, LocalScalarValue.Text(resolvedAr)))
            add(LocalScalarInput(LocalField.ACTIVE, LocalScalarValue.Flag(true)))
            if (formVersion == 2 && cleanRef != null) {
                add(LocalScalarInput(LocalField.SUPPLIER_REFERENCE, LocalScalarValue.Text(cleanRef)))
            }
        }
        return LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.SUPPLIER_CREATE,
            formVersion = formVersion,
            reference = null,
            values = baseValues,
        )
    }

    var activeVersion = if (preferredFormVersion == 2) 2 else 1
    var staged = workflows.stage(buildIntent(activeVersion))
    if (activeVersion == 2 && staged is LocalStageResult.NotStaged && staged.problem == LocalServiceProblem.NOT_IMPLEMENTED) {
        activeVersion = 1
        staged = workflows.stage(buildIntent(1))
    }
    currentCoroutineContext().ensureActive()
    return when (staged) {
        is LocalStageResult.Staged -> {
            val submitted = workflows.submit(staged.operation.operationId)
            currentCoroutineContext().ensureActive()
            when (submitted) {
                is LocalOperationResult.Recorded -> {
                    when (val ack = workflows.acknowledgeRecorded(submitted.operationId)) {
                        is LocalAcknowledgementResult.Acknowledged -> {
                            if (submitted.decision == LocalRecordedDecision.APPLIED) {
                                val resolvedRef = resolveActiveSuppliers(workflows)
                                    .firstOrNull { it.reference.id == supplierId }?.reference
                                    ?: LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId, Revision(0))
                                QuickSupplierCreateOutcome.Created(resolvedRef, LocalText(resolvedEn, resolvedAr))
                            } else {
                                QuickSupplierCreateOutcome.Rejected(submitted.message)
                            }
                        }
                        is LocalAcknowledgementResult.Unresolved -> {
                            com.ukkera.pos.diagnostics.PosDiag.warn(
                                component = "purchasing.quick_supplier",
                                event = "ack_unresolved",
                                fields = mapOf("problem" to ack.problem.name),
                            )
                            QuickSupplierCreateOutcome.PendingRecovery
                        }
                    }
                }
                is LocalOperationResult.Pending,
                is LocalOperationResult.Unresolved,
                -> QuickSupplierCreateOutcome.PendingRecovery
            }
        }
        is LocalStageResult.NotStaged -> QuickSupplierCreateOutcome.Problem(staged.problem)
        is LocalStageResult.Uncertain -> QuickSupplierCreateOutcome.PendingRecovery
    }
}

/**
 * Executes the genuine Master-enforced Quick Stock In pipeline (`RECEIVING_APPROVE ->
 * STOCK_OPENING` for first-time items, or `RECEIVING_APPROVE(LOCAL_PURCHASE) -> RECEIPT_POST`
 * for items that already have stock storage). Never fabricates stock or bypasses RBAC.
 */
internal suspend fun executeQuickStockIn(
    workflows: LocalWorkflowGateway,
    skuId: DomainId,
    warehouseRef: LocalRecordReference,
    rawQuantity: String,
    normalizedUnitCost: String,
    reasonCode: String,
    now: UtcInstant = UtcInstant(Clock.System.now() - 1.minutes),
    supplierRefOverride: LocalRecordReference? = null,
    currencyFractionDigits: Int = 2,
    lotCode: String? = null,
    expiryDateIso: String? = null,
): QuickStockInOutcome {
    suspend fun stageSubmitAndAck(
        stageLabel: String,
        intent: LocalCommandIntent,
    ): Pair<LocalOperationResult.Recorded?, QuickStockInOutcome?> {
        when (val staged = workflows.stage(intent)) {
            is LocalStageResult.Staged -> {
                val submitted = workflows.submit(staged.operation.operationId)
                currentCoroutineContext().ensureActive()
                return when (submitted) {
                    is LocalOperationResult.Recorded -> {
                        when (val ack = workflows.acknowledgeRecorded(submitted.operationId)) {
                            is LocalAcknowledgementResult.Acknowledged -> submitted to null
                            is LocalAcknowledgementResult.Unresolved -> {
                                com.ukkera.pos.diagnostics.PosDiag.warn(
                                    component = "stock.quick_in",
                                    event = "ack_unresolved",
                                    fields = mapOf(
                                        "stage" to stageLabel,
                                        "problem" to ack.problem.name,
                                        "code" to PosUiNoticeCodes.STK_PENDING_RECOVERY,
                                    ),
                                )
                                null to QuickStockInOutcome.PendingRecovery
                            }
                        }
                    }
                    is LocalOperationResult.Pending,
                    is LocalOperationResult.Unresolved,
                    -> {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "stock.quick_in",
                            event = "submit_pending_recovery",
                            fields = mapOf("stage" to stageLabel, "code" to PosUiNoticeCodes.STK_PENDING_RECOVERY),
                        )
                        null to QuickStockInOutcome.PendingRecovery
                    }
                }
            }
            is LocalStageResult.NotStaged -> {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "stock.quick_in",
                    event = "stage_rejected",
                    fields = mapOf(
                        "stage" to stageLabel,
                        "problem" to staged.problem.name,
                        "code" to PosUiNoticeCodes.STK_SERVICE_PROBLEM,
                    ),
                )
                return null to QuickStockInOutcome.Problem(staged.problem)
            }
            is LocalStageResult.Uncertain -> {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "stock.quick_in",
                    event = "stage_uncertain",
                    fields = mapOf("stage" to stageLabel, "code" to PosUiNoticeCodes.STK_PENDING_RECOVERY),
                )
                return null to QuickStockInOutcome.PendingRecovery
            }
        }
    }

    // 1. Read authoritative SKU reference, precision, tracking, expiry & purchasing flags from Catalog.
    val skuRead = workflows.read(
        LocalWorkflowQuery(LocalWorkflow.CATALOG, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)),
    )
    currentCoroutineContext().ensureActive()
    val skuPage = when (skuRead) {
        is LocalReadResult.Available -> skuRead.page
        is LocalReadResult.Unavailable -> return QuickStockInOutcome.Problem(skuRead.problem)
    }
    val skuRef = skuPage.records.firstOrNull {
        it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId
    }?.reference ?: return QuickStockInOutcome.Problem(LocalServiceProblem.UNAVAILABLE)
    val meta = extractQuickStockSkuMetadata(skuPage)

    // Fail-fast upfront BEFORE committing any RECEIVING_APPROVE if SKU tracking is SERIAL.
    if (meta.trackingCode == "SERIAL") {
        return QuickStockInOutcome.ValidationBlocked(
            PosUiNoticeCodes.STK_ACTION_BLOCKED,
            posLocalText(
                Res.string.pos_w19_cat_stock_serial_unsupported_en,
                Res.string.pos_w19_cat_stock_serial_unsupported_ar,
            ),
        )
    }

    val normalizedQty = normalizeQuickStockQuantity(rawQuantity, meta.quantityScale)
        ?: return QuickStockInOutcome.ValidationBlocked(
            PosUiNoticeCodes.STK_INVALID_QUANTITY,
            posLocalText(
                Res.string.pos_workflow_quick_stock_in_invalid_qty_en,
                Res.string.pos_workflow_quick_stock_in_invalid_qty_ar,
            ),
        )
    val totalOwnedValue = computeQuickStockTotalValue(normalizedQty, normalizedUnitCost, currencyFractionDigits)

    // Validate LOT & EXPIRY upfront BEFORE committing any RECEIVING_APPROVE!
    val needsLot = meta.trackingCode == "LOT" || meta.requiresExpiry
    val resolvedLotId = if (needsLot) {
        resolveQuickStockLotId(skuId, lotCode)
            ?: return QuickStockInOutcome.ValidationBlocked(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_stock_lot_required_en,
                    Res.string.pos_w19_stock_lot_required_ar,
                ),
            )
    } else {
        null
    }
    val resolvedExpiryAt = if (meta.requiresExpiry) {
        val parsed = expiryDateIsoToEndOfDayUtc(expiryDateIso)
            ?: return QuickStockInOutcome.ValidationBlocked(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_stock_expiry_required_en,
                    Res.string.pos_w19_stock_expiry_required_ar,
                ),
            )
        if (parsed <= now) {
            return QuickStockInOutcome.ValidationBlocked(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_cat_expiry_future_required_en,
                    Res.string.pos_w19_cat_expiry_future_required_ar,
                ),
            )
        }
        parsed
    } else if (needsLot && !expiryDateIso.isNullOrBlank()) {
        val parsed = expiryDateIsoToEndOfDayUtc(expiryDateIso)
            ?: return QuickStockInOutcome.ValidationBlocked(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_stock_expiry_required_en,
                    Res.string.pos_w19_stock_expiry_required_ar,
                ),
            )
        if (parsed <= now) {
            return QuickStockInOutcome.ValidationBlocked(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_cat_expiry_future_required_en,
                    Res.string.pos_w19_cat_expiry_future_required_ar,
                ),
            )
        }
        parsed
    } else {
        null
    }

    // 2. Check whether this SKU already has stock storage on the Master.
    val existingStockRead = workflows.read(
        LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)),
    )
    currentCoroutineContext().ensureActive()
    val hasExistingStock = when (existingStockRead) {
        is LocalReadResult.Available -> existingStockRead.page.records.isNotEmpty()
        is LocalReadResult.Unavailable -> return QuickStockInOutcome.Problem(existingStockRead.problem)
    }

    // Fail-fast upfront BEFORE committing RECEIVING_APPROVE if Path B is selected for a non-purchasable SKU.
    if (hasExistingStock && !meta.canPurchase) {
        return QuickStockInOutcome.ValidationBlocked(
            PosUiNoticeCodes.STK_ACTION_BLOCKED,
            posLocalText(
                Res.string.pos_w19_cat_stock_not_purchasable_en,
                Res.string.pos_w19_cat_stock_not_purchasable_ar,
            ),
        )
    }

    val basisId = DomainId.random()
    val approveLine = LocalInputLine(
        lineId = DomainId.random(),
        values = listOf(
            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(warehouseRef)),
            LocalScalarInput(LocalField.MAXIMUM_QUANTITY, LocalScalarValue.Decimal(normalizedQty)),
            LocalScalarInput(LocalField.MAXIMUM_OWNED_VALUE, LocalScalarValue.Decimal(totalOwnedValue)),
            LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
        ),
    )

    if (!hasExistingStock) {
        // Path A: First-time opening stock (no supplier required).
        val (approved, approveError) = stageSubmitAndAck(
            "receiving_approve_opening",
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.RECEIVING_APPROVE,
                formVersion = 1,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.MODE, LocalScalarValue.Choice("OPENING")),
                    LocalScalarInput(LocalField.VALID_FROM, LocalScalarValue.Text(now.canonicalString())),
                ),
                lineField = LocalField.LINES,
                lines = listOf(approveLine),
            ),
        )
        if (approveError != null) return approveError
        if (approved == null || approved.decision != LocalRecordedDecision.APPLIED) {
            return QuickStockInOutcome.Rejected(
                approved?.message ?: posLocalText(
                    Res.string.pos_workflow_quick_stock_in_blocked_en,
                    Res.string.pos_workflow_quick_stock_in_blocked_ar,
                ),
            )
        }

        val openingRead = workflows.read(
            LocalWorkflowQuery(
                LocalWorkflow.INVENTORY,
                inventory = LocalInventorySection.OPENING,
                reference = LocalRecordReference(LocalRecordKind.SKU, skuId, parentId = basisId),
            ),
        )
        currentCoroutineContext().ensureActive()
        val openingPage = when (openingRead) {
            is LocalReadResult.Available -> openingRead.page
            is LocalReadResult.Unavailable -> return QuickStockInOutcome.Problem(openingRead.problem)
        }
        val openingForm = openingPage.forms.firstOrNull { it.action == LocalAction.STOCK_OPENING }
            ?: return QuickStockInOutcome.Problem(LocalServiceProblem.UNAVAILABLE)
        val allocationTemplate = openingForm.openingAllocations?.rows?.firstOrNull()?.initialLine
            ?: openingForm.fields.filterIsInstance<LocalFormField.Lines>().firstOrNull()?.initialLines?.firstOrNull()
            ?: return QuickStockInOutcome.Problem(LocalServiceProblem.UNAVAILABLE)
        val basisRev = openingForm.fields.filterIsInstance<LocalFormField.Scalar>()
            .firstOrNull { it.field == LocalField.EXPECTED_BASIS_REVISION }?.initialValue as? LocalScalarValue.Integer
            ?: return QuickStockInOutcome.Problem(LocalServiceProblem.UNAVAILABLE)
        val openingLineValues = allocationTemplate.values
            .filterNot {
                it.field in setOf(
                    LocalField.NEW_ITEM,
                    LocalField.QUANTITY,
                    LocalField.DISPOSITION,
                    LocalField.ORIGINAL_OWNED_VALUE,
                    LocalField.LOT_ID,
                    LocalField.EXPIRY_AT,
                )
            } + buildList {
            add(LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(true)))
            add(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(normalizedQty)))
            add(LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice("RELEASED")))
            add(LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal(totalOwnedValue)))
            if (resolvedLotId != null) {
                add(LocalScalarInput(LocalField.LOT_ID, LocalScalarValue.Identifier(resolvedLotId)))
            }
            if (resolvedExpiryAt != null) {
                add(LocalScalarInput(LocalField.EXPIRY_AT, LocalScalarValue.Text(resolvedExpiryAt.canonicalString())))
            }
        }
        val (posted, postError) = stageSubmitAndAck(
            "stock_opening",
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.STOCK_OPENING,
                formVersion = openingForm.version,
                reference = LocalRecordReference(LocalRecordKind.SKU, skuId, parentId = basisId),
                values = listOf(
                    LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.EXPECTED_BASIS_REVISION, basisRev),
                    LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(reasonCode)),
                ),
                lineField = LocalField.LINES,
                lines = listOf(LocalInputLine(DomainId.random(), openingLineValues)),
            ),
        )
        if (postError != null) return postError
        return if (posted != null && posted.decision == LocalRecordedDecision.APPLIED) {
            QuickStockInOutcome.Posted(normalizedQty, QuickStockInPath.OPENING)
        } else {
            QuickStockInOutcome.Rejected(
                posted?.message ?: posLocalText(
                    Res.string.pos_workflow_quick_stock_in_blocked_en,
                    Res.string.pos_workflow_quick_stock_in_blocked_ar,
                ),
            )
        }
    }

    // Path B: Item already has stock storage -> receive additional stock via LOCAL_PURCHASE + RECEIPT_POST.
    // If the store has no active supplier yet (e.g. created before Wave 14), create the default
    // local supplier inline via SUPPLIER_CREATE so repeat stock-ins never dead-end on POS-STK-006.
    val supplierRef = supplierRefOverride
        ?: resolveFirstActiveSupplier(workflows)
        ?: when (
            val created = createLocalSupplierInline(
                workflows = workflows,
                englishName = DEFAULT_INLINE_SUPPLIER_EN,
                arabicName = DEFAULT_INLINE_SUPPLIER_AR,
                preferredFormVersion = 1,
            )
        ) {
            is QuickSupplierCreateOutcome.Created -> {
                com.ukkera.pos.diagnostics.PosDiag.info(
                    component = "stock.quick_in",
                    event = "inline_default_supplier_created",
                )
                created.supplierRef
            }
            is QuickSupplierCreateOutcome.PendingRecovery -> return QuickStockInOutcome.PendingRecovery
            is QuickSupplierCreateOutcome.Problem -> {
                return if (created.problem == LocalServiceProblem.DENIED ||
                    created.problem == LocalServiceProblem.NOT_IMPLEMENTED
                ) {
                    QuickStockInOutcome.SupplierRequired
                } else {
                    QuickStockInOutcome.Problem(created.problem)
                }
            }
            is QuickSupplierCreateOutcome.Rejected -> return QuickStockInOutcome.SupplierRequired
        }
    val (approved, approveError) = stageSubmitAndAck(
        "receiving_approve_purchase",
        LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.RECEIVING_APPROVE,
            formVersion = 1,
            reference = null,
            values = listOf(
                LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                LocalScalarInput(LocalField.MODE, LocalScalarValue.Choice("LOCAL_PURCHASE")),
                LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Reference(supplierRef)),
                LocalScalarInput(LocalField.VALID_FROM, LocalScalarValue.Text(now.canonicalString())),
            ),
            lineField = LocalField.LINES,
            lines = listOf(approveLine),
        ),
    )
    if (approveError != null) return approveError
    if (approved == null || approved.decision != LocalRecordedDecision.APPLIED) {
        return QuickStockInOutcome.Rejected(
            approved?.message ?: posLocalText(
                Res.string.pos_workflow_quick_stock_in_blocked_en,
                Res.string.pos_workflow_quick_stock_in_blocked_ar,
            ),
        )
    }

    val receiveRead = workflows.read(
        LocalWorkflowQuery(
            LocalWorkflow.RECEIVING,
            reference = LocalRecordReference(LocalRecordKind.RECEIVING_BASIS, basisId),
        ),
    )
    currentCoroutineContext().ensureActive()
    val receivePage = when (receiveRead) {
        is LocalReadResult.Available -> receiveRead.page
        is LocalReadResult.Unavailable -> return QuickStockInOutcome.Problem(receiveRead.problem)
    }
    val receiveForm = receivePage.forms.firstOrNull { it.action == LocalAction.RECEIPT_POST }
        ?: return QuickStockInOutcome.Problem(LocalServiceProblem.UNAVAILABLE)
    val initialLine = receiveForm.fields.filterIsInstance<LocalFormField.Lines>()
        .firstOrNull()?.initialLines?.firstOrNull()
        ?: return QuickStockInOutcome.Problem(LocalServiceProblem.UNAVAILABLE)
    val basisRev = receiveForm.fields.filterIsInstance<LocalFormField.Scalar>()
        .firstOrNull { it.field == LocalField.EXPECTED_BASIS_REVISION }?.initialValue as? LocalScalarValue.Integer
        ?: return QuickStockInOutcome.Problem(LocalServiceProblem.UNAVAILABLE)
    val hasItemRevision = initialLine.values.any { it.field == LocalField.EXPECTED_ITEM_STORAGE_REVISION }
    val receiveLineValues = initialLine.values
        .filterNot {
            it.field in setOf(
                LocalField.NEW_ITEM,
                LocalField.QUANTITY,
                LocalField.DISPOSITION,
                LocalField.ORIGINAL_OWNED_VALUE,
                LocalField.LOT_ID,
                LocalField.EXPIRY_AT,
            )
        } + buildList {
        add(LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(!hasItemRevision)))
        add(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(normalizedQty)))
        add(LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice("RELEASED")))
        add(LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal(totalOwnedValue)))
        if (resolvedLotId != null) {
            add(LocalScalarInput(LocalField.LOT_ID, LocalScalarValue.Identifier(resolvedLotId)))
        }
        if (resolvedExpiryAt != null) {
            add(LocalScalarInput(LocalField.EXPIRY_AT, LocalScalarValue.Text(resolvedExpiryAt.canonicalString())))
        }
    }
    val (posted, postError) = stageSubmitAndAck(
        "receipt_post",
        LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.RECEIPT_POST,
            formVersion = receiveForm.version,
            reference = LocalRecordReference(LocalRecordKind.RECEIVING_BASIS, basisId),
            values = listOf(
                LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(DomainId.random())),
                LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                LocalScalarInput(LocalField.EXPECTED_BASIS_REVISION, basisRev),
                LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(reasonCode)),
            ),
            lineField = LocalField.LINES,
            lines = listOf(LocalInputLine(DomainId.random(), receiveLineValues)),
        ),
    )
    if (postError != null) return postError
    return if (posted != null && posted.decision == LocalRecordedDecision.APPLIED) {
        QuickStockInOutcome.Posted(normalizedQty, QuickStockInPath.RECEIPT_POST)
    } else {
        QuickStockInOutcome.Rejected(
            posted?.message ?: posLocalText(
                Res.string.pos_workflow_quick_stock_in_blocked_en,
                Res.string.pos_workflow_quick_stock_in_blocked_ar,
            ),
        )
    }
}

private suspend fun resolveActiveSuppliers(workflows: LocalWorkflowGateway): List<LocalReferenceChoice> {
    val refs = runCatching {
        workflows.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.SUPPLIER)))
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    if (refs is LocalReferenceResult.Available && refs.page.choices.isNotEmpty()) {
        return refs.page.choices.filter { it.reference.kind == LocalRecordKind.SUPPLIER }
    }
    val read = runCatching {
        workflows.read(
            LocalWorkflowQuery(
                LocalWorkflow.PURCHASING,
                purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.SUPPLIERS),
            ),
        )
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    return (read as? LocalReadResult.Available)?.page?.records.orEmpty()
        .filter {
            it.reference.kind == LocalRecordKind.SUPPLIER &&
                !it.status?.english.equals("Inactive", ignoreCase = true)
        }
        .map { LocalReferenceChoice(it.reference, it.title) }
}

private suspend fun resolveFirstActiveSupplier(workflows: LocalWorkflowGateway): LocalRecordReference? =
    resolveActiveSuppliers(workflows).firstOrNull()?.reference

@Composable
internal fun LocalStockQuickActionBar(
    enabled: Boolean,
    onOpenQuickStockIn: () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosIcon(
                glyph = Glyph.TRUCK,
                tint = tokens.text.secondary,
                size = 18.dp,
            )
            Text(
                text = posText(
                    Res.string.pos_workflow_quick_stock_in_card_title_en,
                    Res.string.pos_workflow_quick_stock_in_card_title_ar,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PosPrimaryButton(
            text = posText(
                Res.string.pos_workflow_quick_stock_in_open_btn_en,
                Res.string.pos_workflow_quick_stock_in_open_btn_ar,
            ),
            onClick = onOpenQuickStockIn,
            enabled = enabled,
            glyph = Glyph.PLUS,
            modifier = Modifier.testTag(PosTestTags.QUICK_STOCK_IN_OPEN_BUTTON),
        )
    }
}

private data class QuickStockNotice(
    val code: String,
    val message: LocalText? = null,
    val serviceProblem: LocalServiceProblem? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalQuickStockInCard(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    parentReady: Boolean,
    mayStartNew: Boolean,
    onStockPosted: () -> Unit,
    onPendingRecovery: () -> Unit,
    onClose: () -> Unit,
    showHeader: Boolean = true,
    onStockPostedDetail: ((LocalText) -> Unit)? = null,
    workHost: PublicationCardWorkHost? = null,
    guardChanged: ((draft: Boolean, working: Boolean) -> Unit)? = null,
) {
    val session = runtime.localSessionFor(token) ?: return
    val presentation by runtime.presentation.collectAsState()
    val attachmentKey = presentation.localAttachment
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(scope) { PublicationCardWorkHost(scope) }
    val cardWorkKey = "quick-stock-in"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestGuard by rememberUpdatedState(guardChanged)

    var loadingSources by remember(session, attachmentKey) { mutableStateOf(true) }
    var loadingMoreProducts by remember(session, attachmentKey) { mutableStateOf(false) }
    var catalogNextCursor by remember(session, attachmentKey) { mutableStateOf<String?>(null) }
    var catalogLoadProblem by remember(session, attachmentKey) { mutableStateOf<LocalServiceProblem?>(null) }
    var products by remember(session, attachmentKey) { mutableStateOf<List<LocalRecord>>(emptyList()) }
    var searchedProducts by remember(session, attachmentKey) { mutableStateOf<List<LocalRecord>?>(null) }
    var searchingCatalog by remember(session, attachmentKey) { mutableStateOf(false) }
    var warehouses by remember(session, attachmentKey) { mutableStateOf<List<LocalRecord>>(emptyList()) }
    var suppliers by remember(session, attachmentKey) { mutableStateOf<List<LocalReferenceChoice>>(emptyList()) }

    var productSearch by remember(session, attachmentKey) { mutableStateOf("") }
    var selectedProduct by remember(session, attachmentKey) { mutableStateOf<LocalRecord?>(null) }
    var selectedProductHasExistingStock by remember(session, attachmentKey) { mutableStateOf(false) }
    var selectedProductMeta by remember(session, attachmentKey) { mutableStateOf<QuickStockSkuMetadata?>(null) }
    var loadingProductMeta by remember(session, attachmentKey) { mutableStateOf(false) }
    var selectedWarehouse by remember(session, attachmentKey) { mutableStateOf<LocalRecord?>(null) }
    var selectedSupplier by remember(session, attachmentKey) { mutableStateOf<LocalReferenceChoice?>(null) }
    var quantityInput by remember(session, attachmentKey) { mutableStateOf("") }
    var unitCostInput by remember(session, attachmentKey) { mutableStateOf("") }
    var lotCodeInput by remember(session, attachmentKey) { mutableStateOf("") }
    var expiryDateIso by remember(session, attachmentKey) { mutableStateOf<String?>(null) }
    var noteInput by remember(session, attachmentKey) { mutableStateOf("") }
    var showOptionalDetails by remember(session, attachmentKey) { mutableStateOf(false) }

    var localSaving by remember(session, attachmentKey) { mutableStateOf(false) }
    val saving = localSaving || hostWorking
    var disposed by remember(session, attachmentKey) { mutableStateOf(false) }
    var successBanner by remember(session, attachmentKey) { mutableStateOf<LocalText?>(null) }
    var lastPreservedNote by remember(session, attachmentKey) { mutableStateOf<String?>(null) }
    var errorNotice by remember(session, attachmentKey) { mutableStateOf<QuickStockNotice?>(null) }

    val hasUnsavedInput = quantityInput.isNotBlank() || unitCostInput.isNotBlank() ||
        noteInput.isNotBlank() || expiryDateIso != null
    val latestHasUnsavedInput by rememberUpdatedState(hasUnsavedInput)

    LaunchedEffect(session, attachmentKey, hasUnsavedInput, saving) {
        latestGuard?.invoke(hasUnsavedInput, saving)
    }
    DisposableEffect(session, attachmentKey) {
        disposed = false
        onDispose {
            disposed = true
            if (workHost != null) {
                latestGuard?.invoke(false, effectiveWorkHost.isWorkingNow(cardWorkKey))
            } else {
                effectiveWorkHost.cancel(cardWorkKey)
                latestGuard?.invoke(false, false)
            }
        }
    }

    LaunchedEffect(session, attachmentKey) {
        loadingSources = true
        catalogLoadProblem = null
        val loadedProducts = mutableListOf<LocalRecord>()
        var cursor: String? = null
        var pages = 0
        while (pages < 4) {
            val read = runCatching {
                session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG, cursor = cursor))
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            when (read) {
                is LocalReadResult.Available -> {
                    loadedProducts += read.page.records.filter {
                        it.reference.kind == LocalRecordKind.SKU &&
                            !it.status?.english.equals("Inactive", ignoreCase = true)
                    }
                    cursor = read.page.nextCursor
                    if (cursor == null) break
                }
                is LocalReadResult.Unavailable -> {
                    if (loadedProducts.isEmpty()) catalogLoadProblem = read.problem
                    break
                }
                null -> {
                    if (loadedProducts.isEmpty()) catalogLoadProblem = LocalServiceProblem.UNAVAILABLE
                    break
                }
            }
            pages++
        }
        catalogNextCursor = cursor
        products = loadedProducts.distinctBy { it.reference.id }
        if (selectedProduct == null || products.none { it.reference.id == selectedProduct?.reference?.id }) {
            selectedProduct = products.firstOrNull()
        }

        val whRead = runCatching {
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP))
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val setupWarehouses = (whRead as? LocalReadResult.Available)?.page?.records.orEmpty()
            .filter {
                it.reference.kind == LocalRecordKind.WAREHOUSE &&
                    !it.status?.english.equals("Inactive", ignoreCase = true)
            }
        val activeWarehouses = if (setupWarehouses.isNotEmpty()) {
            setupWarehouses
        } else {
            val whRefs = runCatching {
                session.workflows.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.WAREHOUSE)))
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            (whRefs as? LocalReferenceResult.Available)?.page?.choices.orEmpty()
                .filter { it.reference.kind == LocalRecordKind.WAREHOUSE }
                .map { choice ->
                    LocalRecord(
                        reference = choice.reference,
                        title = choice.label,
                        status = null,
                    )
                }
        }
        warehouses = activeWarehouses
        if (selectedWarehouse == null || activeWarehouses.none { it.reference.id == selectedWarehouse?.reference?.id }) {
            selectedWarehouse = selectDefaultQuickStockWarehouse(activeWarehouses)
        }

        val activeSuppliers = resolveActiveSuppliers(session.workflows)
        suppliers = activeSuppliers
        if (selectedSupplier == null || activeSuppliers.none { it.reference.id == selectedSupplier?.reference?.id }) {
            selectedSupplier = activeSuppliers.firstOrNull()
        }
        loadingSources = false
    }

    // Detect authoritative SKU metadata (tracking, expiry, canPurchase) and existing stock storage
    // immediately on product selection, clearing stale state from the previous SKU first.
    LaunchedEffect(session, attachmentKey, selectedProduct?.reference?.id) {
        selectedProductHasExistingStock = false
        selectedProductMeta = null
        lotCodeInput = ""
        expiryDateIso = null
        val skuId = selectedProduct?.reference?.id ?: run {
            loadingProductMeta = false
            return@LaunchedEffect
        }
        loadingProductMeta = true
        try {
            val detailRead = runCatching {
                session.workflows.read(
                    LocalWorkflowQuery(LocalWorkflow.CATALOG, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)),
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            val meta = (detailRead as? LocalReadResult.Available)?.page?.let(::extractQuickStockSkuMetadata)
            selectedProductMeta = meta
            if (meta != null && (meta.trackingCode == "LOT" || meta.requiresExpiry)) {
                lotCodeInput = suggestDefaultLotCode()
            }
            val stockRead = runCatching {
                session.workflows.read(
                    LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)),
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            selectedProductHasExistingStock = (stockRead as? LocalReadResult.Available)?.page?.records?.isNotEmpty() == true
        } finally {
            loadingProductMeta = false
        }
    }

    // Server-backed search when typing in the picker so stores with >100 SKUs can find any product.
    LaunchedEffect(session, attachmentKey, productSearch, catalogNextCursor) {
        val trimmed = productSearch.trim()
        if (trimmed.isEmpty() || catalogNextCursor == null) {
            searchedProducts = null
            searchingCatalog = false
            return@LaunchedEffect
        }
        delay(250)
        searchingCatalog = true
        val read = runCatching {
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG, search = trimmed))
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        searchedProducts = (read as? LocalReadResult.Available)?.page?.records?.filter {
            it.reference.kind == LocalRecordKind.SKU &&
                !it.status?.english.equals("Inactive", ignoreCase = true)
        }
        searchingCatalog = false
    }

    fun loadMoreCatalogProducts() {
        val next = catalogNextCursor ?: return
        if (loadingMoreProducts || loadingSources) return
        loadingMoreProducts = true
        scope.launch {
            try {
                val read = runCatching {
                    session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG, cursor = next))
                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                if (read is LocalReadResult.Available) {
                    val more = read.page.records.filter {
                        it.reference.kind == LocalRecordKind.SKU &&
                            !it.status?.english.equals("Inactive", ignoreCase = true)
                    }
                    products = (products + more).distinctBy { it.reference.id }
                    catalogNextCursor = read.page.nextCursor
                }
            } finally {
                loadingMoreProducts = false
            }
        }
    }

    val displayedProducts = remember(products, searchedProducts, productSearch) {
        val needle = productSearch.trim().lowercase()
        val localMatches = if (needle.isEmpty()) products else products.filter { record ->
            record.title.english.lowercase().contains(needle) ||
                record.title.arabic.lowercase().contains(needle) ||
                (extractSkuCodeFromRecord(record)?.lowercase()?.contains(needle) == true)
        }
        val remote = searchedProducts
        if (remote == null) localMatches else (localMatches + remote).distinctBy { it.reference.id }
    }

    val fallbackProduct = posText(
        Res.string.pos_w18_sp_fallback_product_en,
        Res.string.pos_w18_sp_fallback_product_ar,
    )
    val fallbackSupplier = posText(
        Res.string.pos_w18_sp_fallback_supplier_en,
        Res.string.pos_w18_sp_fallback_supplier_ar,
    )
    val fallbackWarehouse = posText(
        Res.string.pos_w18_sp_fallback_warehouse_en,
        Res.string.pos_w18_sp_fallback_warehouse_ar,
    )

    val productPickerOptions = remember(displayedProducts, language, fallbackProduct) {
        displayedProducts.map { record ->
            val skuCode = extractSkuCodeFromRecord(record)?.takeUnless(::containsRawTechnicalId)
            val title = sanitizeDisplayTitle(language.text(record.title), fallbackProduct)
            val fullTitle = isolateIdentifiersInRtl(if (skuCode != null) "$title · $skuCode" else title, language)
            PosPickerOption(
                id = record.reference.id.value,
                value = record,
                title = fullTitle,
                badge = skuCode?.let { isolateIdentifiersInRtl(it, language) },
            )
        }
    }

    val selectedProductOption = remember(selectedProduct, language, fallbackProduct) {
        selectedProduct?.let { record ->
            val skuCode = extractSkuCodeFromRecord(record)?.takeUnless(::containsRawTechnicalId)
            val title = sanitizeDisplayTitle(language.text(record.title), fallbackProduct)
            val fullTitle = isolateIdentifiersInRtl(if (skuCode != null) "$title · $skuCode" else title, language)
            PosPickerOption(
                id = record.reference.id.value,
                value = record,
                title = fullTitle,
                badge = skuCode?.let { isolateIdentifiersInRtl(it, language) },
            )
        }
    }

    val branchCurrency = session.display.branchCurrency
    val ready = parentReady && !saving && !loadingSources
    val isSerialSku = selectedProductMeta?.trackingCode == "SERIAL"
    val isNotPurchasablePathB = selectedProductHasExistingStock && selectedProductMeta?.canPurchase == false
    val needsLotInput = selectedProductMeta?.let { it.trackingCode == "LOT" || it.requiresExpiry } == true
    val requiresExpiryInput = selectedProductMeta?.requiresExpiry == true

    fun submitQuickStockIn() {
        if (saving || !ready || loadingProductMeta) return
        if (!mayStartNew) {
            errorNotice = QuickStockNotice(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_workflow_quick_stock_in_blocked_en,
                    Res.string.pos_workflow_quick_stock_in_blocked_ar,
                ),
            )
            return
        }
        val product = selectedProduct ?: return
        val warehouse = selectedWarehouse
        if (warehouse == null) {
            errorNotice = QuickStockNotice(
                PosUiNoticeCodes.STK_NO_WAREHOUSE,
                posLocalText(
                    Res.string.pos_workflow_quick_stock_in_no_warehouse_en,
                    Res.string.pos_workflow_quick_stock_in_no_warehouse_ar,
                ),
            )
            return
        }
        if (isSerialSku) {
            errorNotice = QuickStockNotice(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_cat_stock_serial_unsupported_en,
                    Res.string.pos_w19_cat_stock_serial_unsupported_ar,
                ),
            )
            return
        }
        if (isNotPurchasablePathB) {
            errorNotice = QuickStockNotice(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_cat_stock_not_purchasable_en,
                    Res.string.pos_w19_cat_stock_not_purchasable_ar,
                ),
            )
            return
        }
        val effectiveScale = selectedProductMeta?.quantityScale ?: 6
        if (normalizeQuickStockQuantity(quantityInput, effectiveScale) == null) {
            errorNotice = QuickStockNotice(
                PosUiNoticeCodes.STK_INVALID_QUANTITY,
                posLocalText(
                    Res.string.pos_workflow_quick_stock_in_invalid_qty_en,
                    Res.string.pos_workflow_quick_stock_in_invalid_qty_ar,
                ),
            )
            return
        }
        val normalizedCost = normalizeQuickStockUnitCost(unitCostInput, branchCurrency.fractionDigits)
        if (normalizedCost == null) {
            errorNotice = QuickStockNotice(
                PosUiNoticeCodes.STK_INVALID_UNIT_COST,
                posLocalText(
                    Res.string.pos_workflow_quick_stock_in_invalid_cost_en,
                    Res.string.pos_workflow_quick_stock_in_invalid_cost_ar,
                ),
            )
            return
        }
        if (needsLotInput && lotCodeInput.isBlank()) {
            errorNotice = QuickStockNotice(
                PosUiNoticeCodes.STK_ACTION_BLOCKED,
                posLocalText(
                    Res.string.pos_w19_stock_lot_required_en,
                    Res.string.pos_w19_stock_lot_required_ar,
                ),
            )
            return
        }
        if (requiresExpiryInput) {
            val parsedExpiry = expiryDateIsoToEndOfDayUtc(expiryDateIso)
            if (parsedExpiry == null) {
                errorNotice = QuickStockNotice(
                    PosUiNoticeCodes.STK_ACTION_BLOCKED,
                    posLocalText(
                        Res.string.pos_w19_stock_expiry_required_en,
                        Res.string.pos_w19_stock_expiry_required_ar,
                    ),
                )
                return
            }
            if (parsedExpiry <= UtcInstant(Clock.System.now())) {
                errorNotice = QuickStockNotice(
                    PosUiNoticeCodes.STK_ACTION_BLOCKED,
                    posLocalText(
                        Res.string.pos_w19_cat_expiry_future_required_en,
                        Res.string.pos_w19_cat_expiry_future_required_ar,
                    ),
                )
                return
            }
        }
        val capturedQty = quantityInput
        val capturedLot = lotCodeInput.takeIf { needsLotInput }
        val capturedExpiry = expiryDateIso.takeIf { needsLotInput }
        val capturedSupplierRef = selectedSupplier?.reference
        val trimmedNote = noteInput.trim()
        val reason = sanitizeQuickStockReason(trimmedNote)
        localSaving = true
        errorNotice = null
        successBanner = null
        lastPreservedNote = null
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            onFinally = {
                localSaving = false
                latestGuard?.invoke(if (disposed) false else latestHasUnsavedInput, false)
            },
        ) {
            try {
                when (
                    val outcome = executeQuickStockIn(
                        workflows = session.workflows,
                        skuId = product.reference.id,
                        warehouseRef = warehouse.reference,
                        rawQuantity = capturedQty,
                        normalizedUnitCost = normalizedCost,
                        reasonCode = reason,
                        supplierRefOverride = capturedSupplierRef,
                        currencyFractionDigits = branchCurrency.fractionDigits,
                        lotCode = capturedLot,
                        expiryDateIso = capturedExpiry,
                    )
                ) {
                    is QuickStockInOutcome.Posted -> {
                        val preservedNote = trimmedNote.takeIf { it.isNotEmpty() }
                        quantityInput = ""
                        unitCostInput = ""
                        noteInput = ""
                        expiryDateIso = null
                        if (needsLotInput) {
                            lotCodeInput = suggestDefaultLotCode()
                        }
                        lastPreservedNote = preservedNote
                        val cleanProductEn = sanitizeDisplayTitle(
                            product.title.english,
                            posResolvedText(
                                AppLanguage.ENGLISH,
                                Res.string.pos_w18_sp_fallback_product_en,
                                Res.string.pos_w18_sp_fallback_product_ar,
                            ),
                        )
                        val cleanProductAr = sanitizeDisplayTitle(
                            product.title.arabic.ifBlank { product.title.english },
                            posResolvedText(
                                AppLanguage.ARABIC,
                                Res.string.pos_w18_sp_fallback_product_en,
                                Res.string.pos_w18_sp_fallback_product_ar,
                            ),
                        )
                        val cleanWarehouseEn = sanitizeDisplayTitle(
                            warehouse.title.english,
                            posResolvedText(
                                AppLanguage.ENGLISH,
                                Res.string.pos_w18_sp_fallback_warehouse_en,
                                Res.string.pos_w18_sp_fallback_warehouse_ar,
                            ),
                        )
                        val cleanWarehouseAr = sanitizeDisplayTitle(
                            warehouse.title.arabic.ifBlank { warehouse.title.english },
                            posResolvedText(
                                AppLanguage.ARABIC,
                                Res.string.pos_w18_sp_fallback_warehouse_en,
                                Res.string.pos_w18_sp_fallback_warehouse_ar,
                            ),
                        )
                        val postedMessage = LocalText(
                            english = posResolvedText(
                                AppLanguage.ENGLISH,
                                Res.string.pos_workflow_quick_stock_in_success_en,
                                Res.string.pos_workflow_quick_stock_in_success_ar,
                                outcome.quantity,
                                cleanProductEn,
                                cleanWarehouseEn,
                            ),
                            arabic = posResolvedText(
                                AppLanguage.ARABIC,
                                Res.string.pos_workflow_quick_stock_in_success_en,
                                Res.string.pos_workflow_quick_stock_in_success_ar,
                                AppLanguage.ARABIC.digits(outcome.quantity),
                                cleanProductAr,
                                cleanWarehouseAr,
                            ),
                        )
                        successBanner = postedMessage
                        runtime.notifyPendingChanged()
                        onStockPostedDetail?.invoke(postedMessage)
                        onStockPosted()
                    }
                    is QuickStockInOutcome.Rejected -> {
                        errorNotice = QuickStockNotice(PosUiNoticeCodes.STK_SUBMIT_REJECTED, outcome.message)
                    }
                    is QuickStockInOutcome.ValidationBlocked -> {
                        errorNotice = QuickStockNotice(outcome.code, outcome.message)
                    }
                    is QuickStockInOutcome.Problem -> {
                        if (outcome.problem == LocalServiceProblem.SESSION_ENDED) {
                            runtime.localSessionEnded(session)
                        }
                        errorNotice = QuickStockNotice(
                            code = PosUiNoticeCodes.STK_SERVICE_PROBLEM,
                            serviceProblem = outcome.problem,
                        )
                    }
                    QuickStockInOutcome.SupplierRequired -> {
                        errorNotice = QuickStockNotice(
                            PosUiNoticeCodes.STK_SUPPLIER_REQUIRED,
                            posLocalText(
                                Res.string.pos_workflow_quick_stock_in_supplier_required_en,
                                Res.string.pos_workflow_quick_stock_in_supplier_required_ar,
                            ),
                        )
                    }
                    QuickStockInOutcome.PendingRecovery -> {
                        errorNotice = QuickStockNotice(
                            PosUiNoticeCodes.STK_PENDING_RECOVERY,
                            posLocalText(
                                Res.string.pos_workflow_quick_stock_in_pending_recovery_en,
                                Res.string.pos_workflow_quick_stock_in_pending_recovery_ar,
                            ),
                        )
                        runtime.notifyPendingChanged()
                        onPendingRecovery()
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("stock.quick_in", "unexpected_exception", error = failure)
                errorNotice = QuickStockNotice(
                    PosUiNoticeCodes.STK_SERVICE_PROBLEM,
                    posLocalText(
                        Res.string.pos_workflow_quick_stock_in_blocked_en,
                        Res.string.pos_workflow_quick_stock_in_blocked_ar,
                    ),
                )
            }
        }
        if (launched == null) {
            localSaving = false
            latestGuard?.invoke(if (disposed) false else latestHasUnsavedInput, false)
        }
    }

    val cardBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (showHeader) Modifier.padding(18.dp) else Modifier.padding(vertical = 4.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showHeader) {
                Wave17IconHeader(
                    glyph = Glyph.TRUCK,
                    title = posText(
                        Res.string.pos_workflow_quick_stock_in_card_title_en,
                        Res.string.pos_workflow_quick_stock_in_card_title_ar,
                    ),
                    subtitle = posText(
                        Res.string.pos_workflow_quick_stock_in_card_subtitle_en,
                        Res.string.pos_workflow_quick_stock_in_card_subtitle_ar,
                    ),
                )
            }

            PosFixedProgressSlot(visible = loadingSources || saving)
            if (loadingSources) {
                Text(
                    posText(
                        Res.string.pos_workflow_quick_stock_in_loading_products_en,
                        Res.string.pos_workflow_quick_stock_in_loading_products_ar,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            } else if (saving) {
                Text(
                    posText(
                        Res.string.pos_workflow_quick_stock_in_saving_en,
                        Res.string.pos_workflow_quick_stock_in_saving_ar,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            successBanner?.let { banner ->
                val text = language.text(banner)
                val fullText = lastPreservedNote?.let { note ->
                    text + " — " + posText(
                        Res.string.pos_w12_b4_quick_stock_in_note_kept_en,
                        Res.string.pos_w12_b4_quick_stock_in_note_kept_ar,
                        note,
                    )
                } ?: text
                Notice(
                    fullText,
                    info = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            catalogLoadProblem?.let { problem ->
                Notice(
                    posText(
                        Res.string.pos_workflow_quick_stock_in_catalog_load_failed_en,
                        Res.string.pos_workflow_quick_stock_in_catalog_load_failed_ar,
                        localProblem(problem),
                    ),
                    caution = true,
                    code = "POS-STK-009",
                    screen = "stock.quick_in",
                )
            }

            val showNoWarehouseBanner = (!loadingSources && warehouses.isEmpty()) ||
                errorNotice?.code == PosUiNoticeCodes.STK_NO_WAREHOUSE
            if (showNoWarehouseBanner) {
                Notice(
                    posText(
                        Res.string.pos_workflow_quick_stock_in_no_warehouse_en,
                        Res.string.pos_workflow_quick_stock_in_no_warehouse_ar,
                    ),
                    caution = true,
                    code = "POS-STK-001",
                    screen = "stock.quick_in",
                )
            }

            errorNotice?.takeIf { it.code != PosUiNoticeCodes.STK_NO_WAREHOUSE }?.let { err ->
                val msg = err.serviceProblem?.let { problem ->
                    localReadProblemCopy(problem, session.isRemoteMasterClient)?.let { copy(it) }
                        ?: localProblem(problem)
                } ?: err.message?.let(language::text).orEmpty()
                val liveMod = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                when (err.code) {
                    PosUiNoticeCodes.STK_INVALID_QUANTITY ->
                        Notice(msg, caution = true, code = "POS-STK-002", screen = "stock.quick_in", modifier = liveMod)
                    PosUiNoticeCodes.STK_INVALID_UNIT_COST ->
                        Notice(msg, caution = true, code = "POS-STK-003", screen = "stock.quick_in", modifier = liveMod)
                    PosUiNoticeCodes.STK_SERVICE_PROBLEM ->
                        Notice(msg, caution = true, code = "POS-STK-004", screen = "stock.quick_in", modifier = liveMod)
                    PosUiNoticeCodes.STK_SUBMIT_REJECTED ->
                        Notice(msg, caution = true, code = "POS-STK-005", screen = "stock.quick_in", modifier = liveMod)
                    PosUiNoticeCodes.STK_SUPPLIER_REQUIRED ->
                        Notice(msg, caution = true, code = "POS-STK-006", screen = "stock.quick_in", modifier = liveMod)
                    PosUiNoticeCodes.STK_PENDING_RECOVERY ->
                        Notice(msg, caution = true, code = "POS-STK-007", screen = "stock.quick_in", modifier = liveMod)
                    else ->
                        Notice(msg, caution = true, code = "POS-STK-008", screen = "stock.quick_in", modifier = liveMod)
                }
            }

            // 1. Product Picker (+ Supplier Picker side-by-side when restocking an already-stocked item)
            val showSupplierPicker = selectedProductHasExistingStock && suppliers.isNotEmpty()
            val supplierOptions = remember(suppliers, language, fallbackSupplier) {
                suppliers.map { choice ->
                    PosPickerOption(
                        id = choice.reference.id.value,
                        value = choice,
                        title = sanitizeDisplayTitle(language.text(choice.label), fallbackSupplier),
                    )
                }
            }
            val selectedSupplierOption = remember(selectedSupplier, language, fallbackSupplier) {
                selectedSupplier?.let { choice ->
                    PosPickerOption(
                        id = choice.reference.id.value,
                        value = choice,
                        title = sanitizeDisplayTitle(language.text(choice.label), fallbackSupplier),
                    )
                }
            }
            val productPickerField: @Composable () -> Unit = {
                PosSearchablePickerField(
                    selected = selectedProductOption,
                    options = productPickerOptions,
                    onSelect = { picked ->
                        selectedProduct = picked?.value
                        errorNotice = null
                    },
                    label = posText(
                        Res.string.pos_workflow_quick_stock_in_select_product_en,
                        Res.string.pos_workflow_quick_stock_in_select_product_ar,
                    ),
                    placeholder = posText(
                        Res.string.pos_workflow_quick_stock_in_search_product_en,
                        Res.string.pos_workflow_quick_stock_in_search_product_ar,
                    ),
                    enabled = ready,
                    query = productSearch,
                    onQueryChange = { if (it.length <= 96) productSearch = it },
                    loading = loadingSources || searchingCatalog,
                    hasMore = catalogNextCursor != null,
                    loadingMore = loadingMoreProducts,
                    onLoadMore = ::loadMoreCatalogProducts,
                    testTag = PosTestTags.QUICK_STOCK_IN_SEARCH_INPUT,
                )
            }
            if (showSupplierPicker) {
                Wave17ResponsivePair(
                    first = productPickerField,
                    second = {
                        PosSearchablePickerField(
                            selected = selectedSupplierOption,
                            options = supplierOptions,
                            onSelect = { picked ->
                                selectedSupplier = picked?.value
                                errorNotice = null
                            },
                            label = posText(
                                Res.string.pos_w12_b4_quick_stock_in_supplier_en,
                                Res.string.pos_w12_b4_quick_stock_in_supplier_ar,
                            ),
                            placeholder = posText(
                                Res.string.pos_w12_b4_quick_stock_in_supplier_placeholder_en,
                                Res.string.pos_w12_b4_quick_stock_in_supplier_placeholder_ar,
                            ),
                            enabled = ready,
                        )
                    },
                )
            } else {
                productPickerField()
            }
            if (!loadingSources && products.isEmpty()) {
                Text(
                    posText(
                        Res.string.pos_workflow_quick_stock_in_no_products_en,
                        Res.string.pos_workflow_quick_stock_in_no_products_ar,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }

            // 2. Warehouse Picker (auto-defaults to Main Store / first active warehouse)
            if (warehouses.isNotEmpty()) {
                Text(
                    posText(
                        Res.string.pos_workflow_quick_stock_in_warehouse_en,
                        Res.string.pos_workflow_quick_stock_in_warehouse_ar,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    warehouses.forEach { wh ->
                        PosChip(
                            selected = selectedWarehouse?.reference?.id == wh.reference.id,
                            enabled = ready,
                            onClick = {
                                selectedWarehouse = wh
                                errorNotice = null
                            },
                            label = sanitizeDisplayTitle(language.text(wh.title), fallbackWarehouse),
                        )
                    }
                }
            }

            // 3. Quantity + Optional Unit Cost side-by-side on wide screens (>= 640.dp)
            Wave17ResponsivePair(
                first = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quantityInput,
                            onValueChange = { if (it.length <= 24) { quantityInput = it; errorNotice = null } },
                            enabled = ready,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = {
                                Text(
                                    posText(
                                        Res.string.pos_workflow_quick_stock_in_quantity_en,
                                        Res.string.pos_workflow_quick_stock_in_quantity_ar,
                                    ),
                                )
                            },
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth().testTag(PosTestTags.QUICK_STOCK_IN_QTY_INPUT),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("10", "50", "100").forEach { preset ->
                                PosChip(
                                    selected = normalizeLocalNumber(quantityInput).trim() == preset,
                                    enabled = ready,
                                    onClick = {
                                        quantityInput = preset
                                        errorNotice = null
                                    },
                                    label = language.digits(preset),
                                )
                            }
                        }
                    }
                },
                second = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosMoneyField(
                            value = unitCostInput,
                            onValueChange = { if (it.length <= 24) { unitCostInput = it; errorNotice = null } },
                            label = posText(
                                Res.string.pos_r2_currency_unit_cost_en,
                                Res.string.pos_r2_currency_unit_cost_ar,
                                language.currencyLabel(branchCurrency),
                            ),
                            currency = branchCurrency,
                            enabled = ready,
                        )
                        val previewQty = remember(quantityInput) { normalizeQuickStockQuantity(quantityInput, 6) }
                        val previewCost = remember(unitCostInput, branchCurrency) {
                            if (unitCostInput.isBlank()) null
                            else normalizeQuickStockUnitCost(unitCostInput, branchCurrency.fractionDigits)
                        }
                        if (previewQty != null && previewCost != null) {
                            val totalStr = computeQuickStockTotalValue(previewQty, previewCost, branchCurrency.fractionDigits)
                            val totalMinor = majorToMinorUnits(totalStr, branchCurrency.fractionDigits)
                            if (totalMinor != null && totalMinor > 0L) {
                                StatusPill(
                                    text = posText(
                                        Res.string.pos_w17_cp_estimated_total_en,
                                        Res.string.pos_w17_cp_estimated_total_ar,
                                        formatMoneyGrouped(Money(branchCurrency, totalMinor), language),
                                    ),
                                    info = true,
                                )
                            }
                        }
                    }
                },
            )

            // 3b. Inline upfront prompt for SERIAL-tracked or non-purchasable restock SKUs
            if (isSerialSku) {
                Notice(
                    posText(
                        Res.string.pos_w19_cat_stock_serial_unsupported_en,
                        Res.string.pos_w19_cat_stock_serial_unsupported_ar,
                    ),
                    caution = true,
                    code = "POS-STK-013",
                    screen = "stock.quick_in",
                )
            } else if (isNotPurchasablePathB) {
                Notice(
                    posText(
                        Res.string.pos_w19_cat_stock_not_purchasable_en,
                        Res.string.pos_w19_cat_stock_not_purchasable_ar,
                    ),
                    caution = true,
                    code = "POS-STK-014",
                    screen = "stock.quick_in",
                )
            }

            // 3c. Lot / Batch Code + Expiry Date (when SKU is LOT-tracked or requiresExpiry)
            if (needsLotInput && !isSerialSku && !isNotPurchasablePathB) {
                Text(
                    if (requiresExpiryInput) {
                        posText(
                            Res.string.pos_w19_cat_stock_lot_section_required_en,
                            Res.string.pos_w19_cat_stock_lot_section_required_ar,
                        )
                    } else {
                        posText(
                            Res.string.pos_w19_cat_stock_lot_only_required_en,
                            Res.string.pos_w19_cat_stock_lot_only_required_ar,
                        )
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
                if (requiresExpiryInput) {
                    Wave17ResponsivePair(
                        first = {
                            OutlinedTextField(
                                value = lotCodeInput,
                                onValueChange = { if (it.length <= 64) { lotCodeInput = it; errorNotice = null } },
                                enabled = ready,
                                singleLine = true,
                                label = {
                                    Text(
                                        posText(
                                            Res.string.pos_w19_stock_lot_number_en,
                                            Res.string.pos_w19_stock_lot_number_ar,
                                        ),
                                    )
                                },
                                placeholder = {
                                    Text(
                                        posText(
                                            Res.string.pos_w19_stock_lot_number_hint_en,
                                            Res.string.pos_w19_stock_lot_number_hint_ar,
                                        ),
                                        color = LocalUkkeraTokens.current.text.muted,
                                    )
                                },
                                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        second = {
                            PosDatePickerField(
                                valueIso = expiryDateIso,
                                onValueChange = { expiryDateIso = it; errorNotice = null },
                                label = posText(
                                    Res.string.pos_w19_stock_expiry_date_en,
                                    Res.string.pos_w19_stock_expiry_date_ar,
                                ),
                                placeholder = posText(
                                    Res.string.pos_w19_stock_expiry_placeholder_en,
                                    Res.string.pos_w19_stock_expiry_placeholder_ar,
                                ),
                                enabled = ready,
                                clearable = true,
                            )
                        },
                    )
                } else {
                    OutlinedTextField(
                        value = lotCodeInput,
                        onValueChange = { if (it.length <= 64) { lotCodeInput = it; errorNotice = null } },
                        enabled = ready,
                        singleLine = true,
                        label = {
                            Text(
                                posText(
                                    Res.string.pos_w19_stock_lot_number_en,
                                    Res.string.pos_w19_stock_lot_number_ar,
                                ),
                            )
                        },
                        placeholder = {
                            Text(
                                posText(
                                    Res.string.pos_w19_stock_lot_number_hint_en,
                                    Res.string.pos_w19_stock_lot_number_hint_ar,
                                ),
                                color = LocalUkkeraTokens.current.text.muted,
                            )
                        },
                        shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 4. Optional Delivery / Reason Note (compact collapsible section)
            PosChip(
                selected = showOptionalDetails,
                enabled = ready,
                onClick = { showOptionalDetails = !showOptionalDetails },
                label = posText(
                    Res.string.pos_workflow_quick_stock_in_more_options_en,
                    Res.string.pos_workflow_quick_stock_in_more_options_ar,
                ),
                leadingGlyph = if (showOptionalDetails) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
            )
            AnimatedVisibility(visible = showOptionalDetails) {
                val hasArabicNote = noteInput.any { it in '\u0600'..'\u06FF' }
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { if (it.length <= 96) noteInput = it },
                    enabled = ready,
                    singleLine = true,
                    label = {
                        Text(
                            posText(
                                Res.string.pos_workflow_quick_stock_in_note_en,
                                Res.string.pos_workflow_quick_stock_in_note_ar,
                            ),
                        )
                    },
                    placeholder = {
                        Text(
                            posText(
                                Res.string.pos_w17_cp_quick_add_note_placeholder_en,
                                Res.string.pos_w17_cp_quick_add_note_placeholder_ar,
                            ),
                            color = LocalUkkeraTokens.current.text.muted,
                        )
                    },
                    supportingText = if (hasArabicNote) ({
                        Text(
                            posText(
                                Res.string.pos_w12_b4_quick_stock_in_arabic_note_hint_en,
                                Res.string.pos_w12_b4_quick_stock_in_arabic_note_hint_ar,
                            ),
                        )
                    }) else null,
                    shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 5. Actions
            val canSubmit = ready &&
                !loadingProductMeta &&
                mayStartNew &&
                selectedProduct != null &&
                selectedWarehouse != null &&
                quantityInput.isNotBlank() &&
                !isSerialSku &&
                !isNotPurchasablePathB &&
                (!needsLotInput || lotCodeInput.isNotBlank()) &&
                (!requiresExpiryInput || !expiryDateIso.isNullOrBlank())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PosPrimaryButton(
                    text = posText(
                        Res.string.pos_workflow_quick_stock_in_submit_btn_en,
                        Res.string.pos_workflow_quick_stock_in_submit_btn_ar,
                    ),
                    glyph = Glyph.CHECK,
                    onClick = ::submitQuickStockIn,
                    enabled = canSubmit,
                    modifier = Modifier.testTag(PosTestTags.QUICK_STOCK_IN_SUBMIT_BUTTON),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                    onClick = onClose,
                    enabled = !saving,
                )
            }
        }
    }

    if (showHeader) {
        Surface(
            modifier = Modifier.testTag(PosTestTags.QUICK_STOCK_IN_CARD),
            shape = RoundedCornerShape(16.dp),
            color = SurfaceWhite,
            border = BorderStroke(1.dp, Outline),
            shadowElevation = 1.dp,
        ) {
            cardBody()
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth().testTag(PosTestTags.QUICK_STOCK_IN_CARD)) {
            cardBody()
        }
    }
}

@Composable
internal fun LocalPurchasingAddSupplierBar(
    enabled: Boolean,
    onOpenAddSupplier: () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosIcon(
                glyph = Glyph.PERSON,
                tint = tokens.text.secondary,
                size = 18.dp,
            )
            Text(
                text = posText(
                    Res.string.pos_w14_purchasing_add_supplier_card_title_en,
                    Res.string.pos_w14_purchasing_add_supplier_card_title_ar,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PosPrimaryButton(
            text = posText(
                Res.string.pos_w14_purchasing_add_supplier_btn_en,
                Res.string.pos_w14_purchasing_add_supplier_btn_ar,
            ),
            onClick = onOpenAddSupplier,
            enabled = enabled,
            glyph = Glyph.PLUS,
            modifier = Modifier.testTag("purchasing-quick-add-supplier-btn"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalQuickAddSupplierForm(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    preferredFormVersion: Int,
    onSupplierCreated: (LocalText) -> Unit,
    onPendingRecovery: () -> Unit,
    onClose: () -> Unit,
    parentReady: Boolean = true,
    mayStartNew: Boolean = true,
    workHost: PublicationCardWorkHost? = null,
    guardChanged: ((draft: Boolean, working: Boolean) -> Unit)? = null,
) {
    val session = runtime.localSessionFor(token) ?: return
    val presentation by runtime.presentation.collectAsState()
    val attachmentKey = presentation.localAttachment
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(scope) { PublicationCardWorkHost(scope) }
    val cardWorkKey = "quick-add-supplier"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestGuard by rememberUpdatedState(guardChanged)

    var englishName by remember(session, attachmentKey) { mutableStateOf("") }
    var arabicName by remember(session, attachmentKey) { mutableStateOf("") }
    var contactNote by remember(session, attachmentKey) { mutableStateOf("") }
    var localSaving by remember(session, attachmentKey) { mutableStateOf(false) }
    val saving = localSaving || hostWorking
    var disposed by remember(session, attachmentKey) { mutableStateOf(false) }
    var errorMessage by remember(session, attachmentKey) { mutableStateOf<LocalText?>(null) }
    var errorProblem by remember(session, attachmentKey) { mutableStateOf<LocalServiceProblem?>(null) }
    var pendingNotice by remember(session, attachmentKey) { mutableStateOf(false) }

    val hasUnsavedInput = englishName.isNotBlank() || arabicName.isNotBlank() || contactNote.isNotBlank()
    val latestHasUnsavedInput by rememberUpdatedState(hasUnsavedInput)
    val ready = parentReady && !saving

    LaunchedEffect(session, attachmentKey, hasUnsavedInput, saving) {
        latestGuard?.invoke(hasUnsavedInput, saving)
    }
    DisposableEffect(session, attachmentKey) {
        disposed = false
        onDispose {
            disposed = true
            if (workHost != null) {
                latestGuard?.invoke(false, effectiveWorkHost.isWorkingNow(cardWorkKey))
            } else {
                effectiveWorkHost.cancel(cardWorkKey)
                latestGuard?.invoke(false, false)
            }
        }
    }

    fun submitSupplier() {
        if (saving || !parentReady || !mayStartNew) return
        if (englishName.isBlank() && arabicName.isBlank()) {
            errorMessage = posLocalText(
                Res.string.pos_w14_purchasing_supplier_name_required_en,
                Res.string.pos_w14_purchasing_supplier_name_required_ar,
            )
            errorProblem = null
            return
        }
        val capturedEn = englishName
        val capturedAr = arabicName
        val capturedNote = contactNote
        localSaving = true
        errorMessage = null
        errorProblem = null
        pendingNotice = false
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            onFinally = {
                localSaving = false
                latestGuard?.invoke(if (disposed) false else latestHasUnsavedInput, false)
            },
        ) {
            try {
                when (
                    val outcome = createLocalSupplierInline(
                        workflows = session.workflows,
                        englishName = capturedEn,
                        arabicName = capturedAr,
                        supplierReference = capturedNote,
                        preferredFormVersion = preferredFormVersion,
                    )
                ) {
                    is QuickSupplierCreateOutcome.Created -> {
                        englishName = ""
                        arabicName = ""
                        contactNote = ""
                        runtime.notifyPendingChanged()
                        val cleanName = LocalText(
                            english = sanitizeDisplayTitle(
                                outcome.name.english,
                                posResolvedText(
                                    AppLanguage.ENGLISH,
                                    Res.string.pos_w18_sp_fallback_supplier_en,
                                    Res.string.pos_w18_sp_fallback_supplier_ar,
                                ),
                            ),
                            arabic = sanitizeDisplayTitle(
                                outcome.name.arabic.ifBlank { outcome.name.english },
                                posResolvedText(
                                    AppLanguage.ARABIC,
                                    Res.string.pos_w18_sp_fallback_supplier_en,
                                    Res.string.pos_w18_sp_fallback_supplier_ar,
                                ),
                            ),
                        )
                        onSupplierCreated(cleanName)
                    }
                    is QuickSupplierCreateOutcome.Rejected -> {
                        errorMessage = outcome.message
                    }
                    is QuickSupplierCreateOutcome.Problem -> {
                        if (outcome.problem == LocalServiceProblem.SESSION_ENDED) {
                            runtime.localSessionEnded(session)
                        }
                        errorProblem = outcome.problem
                    }
                    QuickSupplierCreateOutcome.PendingRecovery -> {
                        pendingNotice = true
                        runtime.notifyPendingChanged()
                        onPendingRecovery()
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("purchasing.quick_supplier", "unexpected_exception", error = failure)
                errorMessage = posLocalText(
                    Res.string.pos_w14_purchasing_supplier_failed_en,
                    Res.string.pos_w14_purchasing_supplier_failed_ar,
                )
            }
        }
        if (launched == null) {
            localSaving = false
            latestGuard?.invoke(if (disposed) false else latestHasUnsavedInput, false)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PosFixedProgressSlot(visible = saving)
        if (saving) {
            Text(
                posText(
                    Res.string.pos_w14_purchasing_supplier_saving_en,
                    Res.string.pos_w14_purchasing_supplier_saving_ar,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (pendingNotice) {
            Notice(
                posText(
                    Res.string.pos_w14_purchasing_supplier_pending_en,
                    Res.string.pos_w14_purchasing_supplier_pending_ar,
                ),
                caution = true,
                code = "POS-STK-010",
                screen = "purchasing.quick_supplier",
            )
        }
        errorProblem?.let { problem ->
            Notice(
                localReadProblemCopy(problem, session.isRemoteMasterClient)?.let { copy(it) } ?: localProblem(problem),
                caution = true,
                code = "POS-STK-011",
                screen = "purchasing.quick_supplier",
            )
        }
        errorMessage?.let { msg ->
            Notice(
                language.text(msg),
                caution = true,
                code = "POS-STK-012",
                screen = "purchasing.quick_supplier",
            )
        }
        Wave17ResponsivePair(
            first = {
                OutlinedTextField(
                    value = englishName,
                    onValueChange = { if (it.length <= 160) { englishName = it; errorMessage = null; errorProblem = null } },
                    enabled = ready,
                    singleLine = true,
                    label = {
                        Text(
                            posText(
                                Res.string.pos_w14_purchasing_supplier_name_en_label_en,
                                Res.string.pos_w14_purchasing_supplier_name_en_label_ar,
                            ),
                        )
                    },
                    shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                    modifier = Modifier.fillMaxWidth().testTag("quick-supplier-name-en-input"),
                )
            },
            second = {
                OutlinedTextField(
                    value = arabicName,
                    onValueChange = { if (it.length <= 160) { arabicName = it; errorMessage = null; errorProblem = null } },
                    enabled = ready,
                    singleLine = true,
                    label = {
                        Text(
                            posText(
                                Res.string.pos_w14_purchasing_supplier_name_ar_label_en,
                                Res.string.pos_w14_purchasing_supplier_name_ar_label_ar,
                            ),
                        )
                    },
                    shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                    modifier = Modifier.fillMaxWidth().testTag("quick-supplier-name-ar-input"),
                )
            },
        )
        OutlinedTextField(
            value = contactNote,
            onValueChange = { if (it.length <= 256) contactNote = it },
            enabled = ready,
            singleLine = true,
            label = {
                Text(
                    posText(
                        Res.string.pos_w14_purchasing_supplier_contact_label_en,
                        Res.string.pos_w14_purchasing_supplier_contact_label_ar,
                    ),
                )
            },
            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
            modifier = Modifier.fillMaxWidth().testTag("quick-supplier-contact-input"),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PosPrimaryButton(
                text = posText(
                    Res.string.pos_w14_purchasing_supplier_save_btn_en,
                    Res.string.pos_w14_purchasing_supplier_save_btn_ar,
                ),
                glyph = Glyph.CHECK,
                onClick = ::submitSupplier,
                enabled = ready && mayStartNew && (englishName.isNotBlank() || arabicName.isNotBlank()),
                modifier = Modifier.testTag("quick-supplier-save-btn"),
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                onClick = onClose,
                enabled = !saving,
            )
        }
    }
}
