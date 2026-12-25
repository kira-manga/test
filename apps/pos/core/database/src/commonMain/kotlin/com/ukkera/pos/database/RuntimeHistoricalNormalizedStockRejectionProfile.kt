package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/** Candidate DATA only. The installed producer must still decode the exact subtype and
 * prove the exact first refusal from the complete native BEFORE cut. This is separate
 * from the manager reassignment profile and never admits a positive stock mutation. */
internal enum class RuntimeHistoricalNormalizedStockRejectionProfile(val command: CommandKey, val rejectionCodes: Set<String>) {
    COLLECTION(
        StockStreamingCommandsV2.COLLECTION,
        setOf("sales.stock.rule_rejected", "sales.stock.unavailable", "sales.stock.capacity_required"),
    ),
    OPENING(
        StockStreamingCommandsV2.STOCK,
        setOf(
            "stock-migration-required",
            "stock.source_already_used",
            "stock.authority_unavailable",
            "stock.wrong_scope",
            "stock.stale_revision",
            "stock.storage_inconsistent",
            "stock.stock_missing",
            "stock.item_unavailable",
            "stock.warehouse_unavailable",
            "stock.basis_unavailable",
            "stock.basis_expired",
            "stock.allowance_exceeded",
            "stock.insufficient_stock",
            "stock.unsafe_stock",
            "stock.invalid_quantity",
            "stock.invalid_unit",
            "stock.invalid_lot",
            "stock.invalid_serial",
            "stock.serial_workflow_required",
            "stock.serial_registration_required",
            "stock.inspection_required",
            "stock.count_requires_recount",
            "stock.count_surplus_requires_approval",
            "stock.original_receipt_required",
            "stock.unsupported_value_lineage",
            "stock.bound_exceeded",
            "stock.malformed",
            "stock.opening_already_established",
        ),
    );

    companion object {
        const val CAPTURED_CHANGES = 5
        fun fromCommand(key: CommandKey): RuntimeHistoricalNormalizedStockRejectionProfile? = entries.singleOrNull { it.command == key }
    }

    fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val requirement = value.requirement
        if (header.purpose != RuntimeWritePurposeV2.COMMAND_REJECT || header.changeCount != CAPTURED_CHANGES ||
            value.purposeTag != RuntimeWritePurposeV2.COMMAND_REJECT.tag || value.capturedChanges != CAPTURED_CHANGES ||
            CommandKey(value.commandName, value.commandVersion) != command || value.actionApprovalId != null ||
            value.authorization.principalKind != PrincipalKind.LOCAL_EMPLOYEE ||
            value.authorization.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
            requirement.scope != value.authorization.scope ||
            requirement.operationId != value.operationId || requirement.payloadDigest != value.semanticDigest ||
            requirement.documentRevision.value < 0 || requirement.baseAmount != null) return false
        if (this == OPENING) return ((requirement.action == SecurityAction.INVENTORY_ADJUST &&
            (requirement.verb == PermissionVerb.PERFORM || requirement.verb == PermissionVerb.APPROVE ||
                requirement.verb == PermissionVerb.ADMINISTER)) ||
            (requirement.action == SecurityAction.WAREHOUSE_CONFIGURE && requirement.verb == PermissionVerb.ADMINISTER)) &&
            requirement.ownerId == null && requirement.limitKind == "none" && requirement.amount == null
        if (requirement.verb != PermissionVerb.PERFORM) return false
        return when (requirement.action) {
            SecurityAction.ORDER_CREATE -> requirement.ownerId == null && requirement.reasonCode == "order.create" &&
                requirement.limitKind == "none" && requirement.amount == null
            SecurityAction.ORDER_EDIT -> requirement.ownerId != null && requirement.reasonCode == "order.replace" &&
                requirement.limitKind == "none" && requirement.amount == null
            SecurityAction.ORDER_HANDOFF -> requirement.ownerId != null &&
                requirement.reasonCode in setOf("order.handoff.offer", "order.handoff.cancel", "order.handoff.accept") &&
                requirement.limitKind == "none" && requirement.amount == null
            SecurityAction.COLLECTION_BEGIN -> requirement.ownerId != null && requirement.reasonCode == "collection.begin" &&
                requirement.limitKind == "monetary" && requirement.amount?.minor?.let { it >= 0 } == true
            SecurityAction.COLLECTION_FINALIZE -> requirement.ownerId != null && requirement.reasonCode == "collection.atomic_checkout" &&
                requirement.limitKind == "monetary" && requirement.amount?.minor?.let { it > 0 } == true
            SecurityAction.COLLECTION_FINALIZE_ZERO -> requirement.ownerId != null && requirement.reasonCode == "collection.atomic_checkout" &&
                requirement.limitKind == "monetary" && requirement.amount?.minor == 0L
            else -> false
        }
    }
}
