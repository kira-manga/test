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
    ORDER_VALIDITY(CommandKey("local.purchasing.order.approve", 1), setOf("purchasing.approval_not_current"));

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
            }

    companion object {
        const val CAPTURED_CHANGES: Int = 5
        fun fromCommand(command: CommandKey): RuntimeHistoricalPurchasingPolicyRejectionProfile? =
            entries.singleOrNull { it.command == command }
    }
}
