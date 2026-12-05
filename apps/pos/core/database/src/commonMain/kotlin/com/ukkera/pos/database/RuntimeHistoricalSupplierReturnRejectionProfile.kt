package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/** Exact supplier-return dispatch, claim-agreement, and replacement-receipt refusal profile (#22). */
internal object RuntimeHistoricalSupplierReturnRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = StockStreamingCommandsV2.SUPPLIER_RETURN
    override val rejectionCodes: Set<String> = setOf("purchasing.supplier_return.refused")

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
        val r = value.requirement
        val validAction = when (r.reasonCode) {
            "supplier.return.dispatch", "supplier.return.replacement" ->
                r.action == SecurityAction.INVENTORY_ADJUST && r.verb == PermissionVerb.PERFORM &&
                    r.limitKind == "none" && r.amount == null && r.baseAmount == null
            "supplier.return.claim_agree" ->
                r.action == SecurityAction.PURCHASING_APPROVE && r.verb == PermissionVerb.PERFORM &&
                    r.limitKind == "monetary" && r.amount != null && r.amount.minor >= 0L && r.baseAmount == null
            else -> false
        }
        return CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            r.scope == value.authorization.scope && r.operationId == value.operationId &&
            r.payloadDigest == value.semanticDigest && r.ownerId == null && validAction
    }
}
