package com.ukkera.pos.database

import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency

/** Closed purchasing refusals. The installed producer still derives the first refusal from the exact native BEFORE cut. */
internal enum class RuntimeHistoricalPurchasingPolicyRejectionProfile(
    val command: CommandKey,
    val rejectionCodes: Set<String>,
) {
    ACTIVATION(CommandKey("local.purchasing.policy.activate", 1),
        setOf("purchasing.policy.stale_revision", "purchasing.policy.publication_already_used")),
    ORDER_VALIDITY(CommandKey("local.purchasing.order.approve", 1), setOf("purchasing.approval_not_current")),
    NON_CASH_RECORD(
        CommandKey("local.purchasing.non-cash.record", 1),
        setOf(
            "purchasing.supplier_required",
            "purchasing.recognized_payable_required",
            "purchasing.stale_revision",
            "purchasing.identity_already_used",
            "purchasing.capacity_required",
            "purchasing.capacity_unavailable",
            "purchasing.non_cash.supplier_mismatch",
            "purchasing.non_cash.missing_allocation_id",
            "purchasing.non_cash.wrong_scope",
            "purchasing.non_cash.invoice_not_found_or_supplier_mismatch",
            "purchasing.non_cash.unresolved_charges_block_settlement",
            "purchasing.non_cash.unmatched_goods_block_settlement",
            "purchasing.non_cash.invalid_amount_or_currency",
            "purchasing.non_cash.missing_documentary_reference",
            "purchasing.non_cash.over_settlement_forbidden",
            "purchasing.non_cash.missing_excess_advance_id",
            "purchasing.non_cash.conflicting_retry_digest",
            "purchasing.non_cash.conflicting_settlement_id",
            "purchasing.non_cash.conflicting_advance_id",
        ),
    ),
    NON_CASH_RESOLVE(
        CommandKey("local.purchasing.non-cash.resolve", 1),
        setOf(
            "purchasing.supplier_required",
            "purchasing.recognized_payable_required",
            "purchasing.stale_revision",
            "purchasing.identity_already_used",
            "purchasing.capacity_required",
            "purchasing.capacity_unavailable",
            "purchasing.non_cash.supplier_mismatch",
            "purchasing.non_cash.invoice_mismatch",
            "purchasing.non_cash.advance_reserve_mismatch",
            "purchasing.non_cash.settlement_not_found_or_already_final",
            "purchasing.non_cash.conflicting_retry_digest",
            "purchasing.non_cash.conflicting_advance_id",
        ),
    );

    fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT && header.changeCount == CAPTURED_CHANGES &&
            value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag && value.capturedChanges == CAPTURED_CHANGES &&
            CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.requirement.baseAmount == null && value.requirement.ownerId == null &&
            when (this) {
                ACTIVATION -> value.requirement.action == SecurityAction.CATALOG_ACTIVATE &&
                    value.requirement.verb == PermissionVerb.ADMINISTER &&
                    value.requirement.reasonCode == "purchasing.policy.activate" &&
                    value.requirement.limitKind == "none" && value.requirement.amount == null
                ORDER_VALIDITY -> value.requirement.action == SecurityAction.PURCHASING_APPROVE &&
                    value.requirement.verb == PermissionVerb.PERFORM && value.requirement.documentRevision.value == 0L &&
                    value.requirement.scope == value.authorization.scope && value.requirement.operationId == value.operationId &&
                    value.requirement.payloadDigest == value.semanticDigest && value.requirement.limitKind == "monetary" &&
                    value.requirement.amount?.let { it.currency == Currency.EGP && it.minor >= 0L } == true
                NON_CASH_RECORD, NON_CASH_RESOLVE -> value.requirement.action == SecurityAction.PURCHASING_APPROVE &&
                    value.requirement.verb == PermissionVerb.PERFORM && value.requirement.documentRevision.value >= 1L &&
                    value.requirement.scope == value.authorization.scope && value.requirement.operationId == value.operationId &&
                    value.requirement.payloadDigest == value.semanticDigest && value.requirement.limitKind == "monetary" &&
                    value.requirement.amount?.let { it.currency == Currency.EGP && it.minor > 0L } == true
            }

    companion object {
        const val CAPTURED_CHANGES: Int = 5
        fun fromCommand(command: CommandKey): RuntimeHistoricalPurchasingPolicyRejectionProfile? =
            entries.singleOrNull { it.command == command }
    }
}
