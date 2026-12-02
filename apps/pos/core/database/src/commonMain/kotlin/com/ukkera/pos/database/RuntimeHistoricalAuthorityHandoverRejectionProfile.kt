package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/**
 * Exact durable authority handover, exclusive-writer fencing, and old-device return
 * reconciliation refusal profile (#37, #193, #194, #195).
 */
internal object RuntimeHistoricalAuthorityHandoverRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.authority-handover.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.authority-handover.refused")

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
        val r = value.requirement
        if (CommandKey(value.commandName, value.commandVersion) != command || value.actionApprovalId != null) return false
        if (value.authorization.principalKind != PrincipalKind.LOCAL_EMPLOYEE ||
            value.authorization.authenticationPurpose != AuthenticationPurpose.INTERACTIVE) return false
        if (r.scope != value.authorization.scope || r.operationId != value.operationId ||
            r.payloadDigest != value.semanticDigest) return false
        if (r.limitKind != "none" || r.amount != null || r.baseAmount != null) return false
        if (r.action != SecurityAction.DEVICE_ADMINISTRATION || r.verb != PermissionVerb.ADMINISTER || r.ownerId != null) return false
        return r.reasonCode in setOf(
            "authority.provision",
            "authority.provision_restored",
            "authority.delegate.set",
            "authority.evidence.attest",
            "authority.handover.prepare",
            "authority.handover.drain",
            "authority.handover.seal",
            "authority.handover.activate",
            "authority.handover.complete",
            "authority.handover.abort",
            "authority.emergency.issue",
            "authority.emergency.activate",
            "authority.return.register",
            "authority.return.resolve",
        )
    }
}
