package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/** Exact fulfillment/COD refusal only; never touches cashier drawer cash or creates a second sale. */
internal object RuntimeHistoricalFulfillmentRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.fulfillment-cod.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.fulfillment-cod.refused")

    override fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
            header.changeCount == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES &&
            value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && matchesCommand(value)

    override fun acceptsRejection(value: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean =
        code in rejectionCodes && value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && matchesCommand(value)

    override fun matchesAdditionalDeviceCandidate(header: RuntimeHistoryEventHeaderV2,
        value: RuntimeCommandAuthorizationEvidenceV1): Boolean = matches(header, value)

    private fun matchesCommand(value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val requirement = value.requirement
        return CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            requirement.scope == value.authorization.scope && requirement.operationId == value.operationId &&
            requirement.payloadDigest == value.semanticDigest && requirement.ownerId != null &&
            requirement.action == SecurityAction.DELIVERY_ASSIGNMENT && requirement.verb == PermissionVerb.PERFORM &&
            requirement.reasonCode in setOf(
                "fulfillment.create", "fulfillment.dispatch", "fulfillment.complete",
                "fulfillment.fail", "fulfillment.cod.collect", "fulfillment.cod.remit",
            ) &&
            requirement.limitKind == "none" && requirement.amount == null && requirement.baseAmount == null
    }
}

/** Exact supplied-unpaid incident refusal only; never mutates employee shortage or reissues stock. */
internal object RuntimeHistoricalSuppliedUnpaidRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.supplied-unpaid.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.supplied-unpaid.refused")

    override fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
            header.changeCount == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES &&
            value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && matchesCommand(value)

    override fun acceptsRejection(value: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean =
        code in rejectionCodes && value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && matchesCommand(value)

    override fun matchesAdditionalDeviceCandidate(header: RuntimeHistoryEventHeaderV2,
        value: RuntimeCommandAuthorizationEvidenceV1): Boolean = matches(header, value)

    private fun matchesCommand(value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val requirement = value.requirement
        return CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            requirement.scope == value.authorization.scope && requirement.operationId == value.operationId &&
            requirement.payloadDigest == value.semanticDigest &&
            (requirement.ownerId == null || requirement.reasonCode in setOf("unpaid.incident.record", "unpaid.incident.collect")) &&
            requirement.action in setOf(
                SecurityAction.CASH_REVIEW,
                SecurityAction.BRANCH_REPORT,
                SecurityAction.ORDER_EDIT,
                SecurityAction.CASH_MOVE,
            ) &&
            requirement.verb == PermissionVerb.PERFORM &&
            requirement.reasonCode in setOf("unpaid.incident.record", "unpaid.incident.collect", "unpaid.incident.writeoff") &&
            ((requirement.limitKind == "none" && requirement.amount == null) ||
                (requirement.reasonCode == "unpaid.incident.collect" && requirement.limitKind == "monetary" && requirement.amount != null)) &&
            requirement.baseAmount == null
    }
}
