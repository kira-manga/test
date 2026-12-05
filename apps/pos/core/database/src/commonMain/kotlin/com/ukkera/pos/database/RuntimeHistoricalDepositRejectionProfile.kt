package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/** Closed carrier only; the installed native program must independently prove the exact
 * original signed terms/BEFORE sources, first refusal, amount and all five nonbusiness
 * effects. This cannot authenticate a request, qualify absence or admit positive work. */
internal object RuntimeHistoricalDepositRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.deposit.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.deposit.refused")

    override fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
            header.changeCount == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES && accepts(value)

    override fun acceptsRejection(value: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean =
        code in rejectionCodes && accepts(value)

    override fun matchesAdditionalDeviceCandidate(header: RuntimeHistoryEventHeaderV2,
        value: RuntimeCommandAuthorizationEvidenceV1): Boolean = matches(header, value)

    private fun accepts(value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val r = value.requirement
        if (CommandKey(value.commandName, value.commandVersion) != command || value.actionApprovalId != null ||
            value.purposeTag != RuntimeWritePurposeV2.COMMAND_REJECT.tag ||
            value.capturedChanges != RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES ||
            value.authorization.principalKind != PrincipalKind.LOCAL_EMPLOYEE ||
            value.authorization.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
            r.scope != value.authorization.scope || r.operationId != value.operationId || r.payloadDigest != value.semanticDigest ||
            r.verb != PermissionVerb.PERFORM || r.ownerId == null || r.baseAmount != null) return false
        val positive = r.limitKind == "monetary" && r.amount?.minor?.let { it > 0 } == true
        return when (r.reasonCode) {
            // CASH_MOVE/REFUND_RECORD require an amount before evaluation. Missing
            // targets/overflow with no amount cannot create an authenticated original.
            "sales.deposit.no_terms" -> r.action == SecurityAction.CASH_MOVE && r.limitKind == "monetary" && r.amount?.minor == 0L
            "sales.deposit.collect" -> r.action == SecurityAction.CASH_MOVE && positive
            "sales.deposit.refund" -> r.action == SecurityAction.REFUND_RECORD && positive
            else -> false
        }
    }
}
