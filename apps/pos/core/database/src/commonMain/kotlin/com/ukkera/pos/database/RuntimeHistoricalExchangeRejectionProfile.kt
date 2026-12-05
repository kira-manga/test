package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/** Candidate DATA only for the exact amount-bound exchange proposal. The native
 * program must derive duplicate/domain/capacity precedence from whole original
 * BEFORE sources and close the actual result/resources/five nonbusiness mutations. */
internal object RuntimeHistoricalExchangeRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.exchange.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.exchange.refused", "sales.domain_rejected", "sales.profile_unavailable")

    override fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
            header.changeCount == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && accepts(value)

    override fun acceptsRejection(value: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean =
        code in rejectionCodes && accepts(value)

    override fun matchesAdditionalDeviceCandidate(header: RuntimeHistoryEventHeaderV2,
        value: RuntimeCommandAuthorizationEvidenceV1): Boolean = matches(header, value)

    private fun accepts(value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val r = value.requirement
        return CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            r.scope == value.authorization.scope && r.operationId == value.operationId && r.payloadDigest == value.semanticDigest &&
            r.action == SecurityAction.REFUND_RECORD && r.verb == PermissionVerb.PERFORM &&
            r.reasonCode == "exchange.offset.apply" && r.ownerId != null && r.baseAmount == null &&
            r.limitKind == "monetary" && r.amount?.minor?.let { it > 0 } == true
    }
}
