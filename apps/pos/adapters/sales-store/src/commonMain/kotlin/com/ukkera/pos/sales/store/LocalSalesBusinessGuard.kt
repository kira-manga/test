package com.ukkera.pos.sales.store

import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.StreamedMutationDecision
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.inventory.InventoryFailure
import com.ukkera.pos.inventory.InventoryRejection
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.security.SecurityAction

/**
 * Shared business-exception classification for `adapters/sales-store` handlers.
 *
 * Genuine storage corruption ([LocalStockFailure.STORAGE_INCONSISTENT]) MUST be rethrown
 * to the kernel uncertainty boundary. Every business/domain/inventory/capacity refusal is
 * translated cleanly into a typed rejection without halting Master.
 */
internal fun LocalStockFailure.isStorageCorruption(): Boolean =
    this == LocalStockFailure.STORAGE_INCONSISTENT

internal fun LocalStockFailure.isBusinessFailure(): Boolean = !isStorageCorruption()

internal fun LocalSalesQuoteUnavailableReason.toSalesUnavailable(): LocalSalesUnavailable = when (this) {
    LocalSalesQuoteUnavailableReason.NO_EFFECTIVE_PRICE -> LocalSalesUnavailable.PRICE_REQUIRED
    LocalSalesQuoteUnavailableReason.AMBIGUOUS_PRICE -> LocalSalesUnavailable.PRICE_CONFLICT
    LocalSalesQuoteUnavailableReason.INSUFFICIENT_STOCK -> LocalSalesUnavailable.STOCK_REQUIRED
    LocalSalesQuoteUnavailableReason.CAPACITY_REQUIRED -> LocalSalesUnavailable.CAPACITY_REQUIRED
    LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR -> LocalSalesUnavailable.UNSUPPORTED_ACTIVITY
    LocalSalesQuoteUnavailableReason.RETURN_PROMISE_REQUIRES_NORMALIZED_QUOTE -> LocalSalesUnavailable.UNSUPPORTED_ACTIVITY
    LocalSalesQuoteUnavailableReason.ORIGINAL_PUBLICATION_UNAVAILABLE -> LocalSalesUnavailable.SOURCE_REQUIRED
}

internal fun LocalStockRejected.toSalesOutcome(
    mapRule: (SalesRule) -> ProposedOutcome.Reject = ::salesRejected,
    mapUnavailable: (LocalSalesUnavailable) -> ProposedOutcome.Reject = ::salesUnavailable,
): ProposedOutcome.Reject = when (failure) {
    LocalStockFailure.STORAGE_INCONSISTENT -> throw this
    LocalStockFailure.BOUND_EXCEEDED -> mapUnavailable(LocalSalesUnavailable.CAPACITY_REQUIRED)
    LocalStockFailure.SOURCE_ALREADY_USED -> mapRule(SalesRule.DUPLICATE_SOURCE_ALLOCATION)
    LocalStockFailure.STALE_REVISION -> mapRule(SalesRule.REVISION_CONFLICT)
    LocalStockFailure.WRONG_SCOPE -> mapRule(SalesRule.WRONG_BRANCH)
    else -> mapUnavailable(LocalSalesUnavailable.STOCK_REQUIRED)
}

internal fun InventoryRejection.toSalesOutcome(
    mapRule: (SalesRule) -> ProposedOutcome.Reject = ::salesRejected,
    mapUnavailable: (LocalSalesUnavailable) -> ProposedOutcome.Reject = ::salesUnavailable,
): ProposedOutcome.Reject = when (failure) {
    InventoryFailure.BOUND_EXCEEDED -> mapUnavailable(LocalSalesUnavailable.CAPACITY_REQUIRED)
    InventoryFailure.DUPLICATE_SOURCE -> mapRule(SalesRule.DUPLICATE_SOURCE_ALLOCATION)
    InventoryFailure.STALE_REVISION -> mapRule(SalesRule.REVISION_CONFLICT)
    InventoryFailure.WRONG_SCOPE -> mapRule(SalesRule.WRONG_BRANCH)
    else -> mapUnavailable(LocalSalesUnavailable.STOCK_REQUIRED)
}

internal fun LocalStockRejected.toCommerceDecision(action: SecurityAction): StreamedMutationDecision.Reject {
    if (failure.isStorageCorruption()) throw this
    val (code, payload) = when (failure) {
        LocalStockFailure.BOUND_EXCEEDED ->
            "sales.stock.capacity_required" to LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.CAPACITY_REQUIRED))
        LocalStockFailure.SOURCE_ALREADY_USED ->
            "sales.stock.rule_rejected" to LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.DUPLICATE_SOURCE_ALLOCATION))
        LocalStockFailure.STALE_REVISION ->
            "sales.stock.rule_rejected" to LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT))
        LocalStockFailure.WRONG_SCOPE ->
            "sales.stock.rule_rejected" to LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.WRONG_BRANCH))
        else ->
            "sales.stock.unavailable" to LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED))
    }
    PosDiag.warn(
        component = "sales.collection",
        event = "commerce_command_rejected",
        fields = mapOf(
            "action" to action.name,
            "code" to code,
            "reason" to failure.name,
        ),
    )
    return commerceReject(code, payload)
}

internal fun InventoryRejection.toCommerceDecision(action: SecurityAction): StreamedMutationDecision.Reject {
    val (code, payload) = when (failure) {
        InventoryFailure.BOUND_EXCEEDED ->
            "sales.stock.capacity_required" to LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.CAPACITY_REQUIRED))
        InventoryFailure.DUPLICATE_SOURCE ->
            "sales.stock.rule_rejected" to LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.DUPLICATE_SOURCE_ALLOCATION))
        InventoryFailure.STALE_REVISION ->
            "sales.stock.rule_rejected" to LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT))
        InventoryFailure.WRONG_SCOPE ->
            "sales.stock.rule_rejected" to LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.WRONG_BRANCH))
        else ->
            "sales.stock.unavailable" to LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED))
    }
    PosDiag.warn(
        component = "sales.collection",
        event = "commerce_command_rejected",
        fields = mapOf(
            "action" to action.name,
            "code" to code,
            "reason" to failure.name,
        ),
    )
    return commerceReject(code, payload)
}

internal fun LocalStockRejected.toFoodCode(
    capacityCode: String,
    shortageCode: String,
    unavailableCode: String,
    duplicateCode: String = unavailableCode,
    staleCode: String = unavailableCode,
): String = when (failure) {
    LocalStockFailure.STORAGE_INCONSISTENT -> throw this
    LocalStockFailure.BOUND_EXCEEDED -> capacityCode
    LocalStockFailure.INSUFFICIENT_STOCK -> shortageCode
    LocalStockFailure.SOURCE_ALREADY_USED -> duplicateCode
    LocalStockFailure.STALE_REVISION -> staleCode
    else -> unavailableCode
}

internal fun InventoryRejection.toFoodCode(
    capacityCode: String,
    unavailableCode: String,
    duplicateCode: String = unavailableCode,
    staleCode: String = unavailableCode,
): String = when (failure) {
    InventoryFailure.BOUND_EXCEEDED -> capacityCode
    InventoryFailure.DUPLICATE_SOURCE -> duplicateCode
    InventoryFailure.STALE_REVISION -> staleCode
    else -> unavailableCode
}

internal fun LocalStockRejected.toReturnStockReason(): String = when (failure) {
    LocalStockFailure.STORAGE_INCONSISTENT -> throw this
    LocalStockFailure.STALE_REVISION -> "STOCK_REVISION_CHANGED"
    LocalStockFailure.SOURCE_ALREADY_USED -> "DUPLICATE_SOURCE"
    LocalStockFailure.INVALID_UNIT -> "ORIGINAL_UNIT_REQUIRED"
    LocalStockFailure.INVALID_QUANTITY,
    LocalStockFailure.INVALID_LOT,
    LocalStockFailure.INVALID_SERIAL -> "INVALID_SELECTION"
    LocalStockFailure.INSPECTION_REQUIRED -> "INSPECTION_CUSTODY_REQUIRED"
    LocalStockFailure.SERIAL_WORKFLOW_REQUIRED,
    LocalStockFailure.SERIAL_REGISTRATION_REQUIRED -> "DISPOSITION_NOT_SUPPORTED"
    else -> "STOCK_UNAVAILABLE"
}

internal fun InventoryRejection.toReturnStockReason(): String = when (failure) {
    InventoryFailure.STALE_REVISION -> "STOCK_REVISION_CHANGED"
    InventoryFailure.DUPLICATE_SOURCE -> "DUPLICATE_SOURCE"
    InventoryFailure.UNIT_OR_SCALE_MISMATCH -> "ORIGINAL_UNIT_REQUIRED"
    InventoryFailure.INVALID_QUANTITY -> "INVALID_SELECTION"
    else -> "STOCK_UNAVAILABLE"
}
