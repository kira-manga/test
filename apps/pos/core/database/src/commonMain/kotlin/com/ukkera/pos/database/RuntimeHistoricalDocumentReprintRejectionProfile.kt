package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/** Exact document-reprint refusal only. The installed producer proves the canonical first refusal
 * from genuine native BEFORE originals; no sale, refund, cash, or stock state can be touched. */
internal object RuntimeHistoricalDocumentReprintRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.document-reprint.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.document-reprint.refused")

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
            (requirement.ownerId == null || requirement.reasonCode == "document.reprint.outcome") &&
            requirement.action == SecurityAction.RETURN_RECEIPT_LOOKUP && requirement.verb == PermissionVerb.PERFORM &&
            requirement.reasonCode in setOf("document.reprint.begin", "document.reprint.outcome") &&
            requirement.limitKind == "none" && requirement.amount == null && requirement.baseAmount == null
    }
}
