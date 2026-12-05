package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/**
 * Exact durable peripheral output-job / route / drawer-hardware refusal profile (#41, #202, #204).
 * Refused peripheral operations never mutate committed sales, kitchen orders, or cash custody.
 */
internal object RuntimeHistoricalPeripheralOutputRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.peripheral-output.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.peripheral-output.refused")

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
        return when (r.reasonCode) {
            "peripheral.route.configure" ->
                r.action == SecurityAction.DEVICE_ADMINISTRATION && r.verb == PermissionVerb.ADMINISTER && r.ownerId == null
            "peripheral.drawer.kick", "peripheral.drawer.event" ->
                r.action == SecurityAction.CASH_CONFIGURE && r.verb == PermissionVerb.PERFORM && r.ownerId == null
            "peripheral.job.enqueue", "peripheral.job.dispatch", "peripheral.job.ack",
            "peripheral.job.uncertain", "peripheral.job.pre_dispatch_fail",
            "peripheral.job.confirm_delivered", "peripheral.job.marked_reprint" ->
                r.action == SecurityAction.ORDER_EDIT && r.verb == PermissionVerb.PERFORM && r.ownerId != null
            else -> false
        }
    }
}
