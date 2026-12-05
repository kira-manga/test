package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money

/** Exact purchase-requisition / reorder-proposal refusal only. The installed producer proves the
 * canonical first refusal from genuine native BEFORE originals; no PO, stock, debt, or payment
 * state can be touched. */
internal object RuntimeHistoricalPurchaseRequisitionRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("local.purchasing.requisition.write", 1)
    override val rejectionCodes: Set<String> = setOf("purchasing.requisition.refused")

    override fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
            header.changeCount == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES &&
            value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && matchesCommand(value)

    override fun acceptsRejection(value: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean =
        code in rejectionCodes && value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && matchesCommand(value)

    override fun matchesAdditionalDeviceCandidate(
        header: RuntimeHistoryEventHeaderV2,
        value: RuntimeCommandAuthorizationEvidenceV1,
    ): Boolean = matches(header, value)

    private fun matchesCommand(value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val requirement = value.requirement
        val validPair = when (requirement.reasonCode) {
            "purchasing.requisition.submit" -> requirement.verb == PermissionVerb.REQUEST
            "purchasing.requisition.review" -> requirement.verb == PermissionVerb.PERFORM
            "purchasing.requisition.planning_rule" -> requirement.verb == PermissionVerb.PERFORM
            else -> false
        }
        return CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            requirement.scope == value.authorization.scope && requirement.operationId == value.operationId &&
            requirement.payloadDigest == value.semanticDigest && requirement.ownerId == null &&
            requirement.action == SecurityAction.PURCHASING_APPROVE && validPair &&
            requirement.limitKind == "monetary" && requirement.amount == Money(Currency.EGP, 0) &&
            requirement.baseAmount == null
    }
}
