package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/**
 * Exact finished-production batch refusal only (#28, #164).
 * Uses unrestricted INVENTORY_ADJUST (ownerId == null).
 */
internal object RuntimeHistoricalProductionBatchRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.production-batch.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.production-batch.refused")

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
        return CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            r.scope == value.authorization.scope && r.operationId == value.operationId &&
            r.payloadDigest == value.semanticDigest && r.ownerId == null &&
            r.action == SecurityAction.INVENTORY_ADJUST && r.verb == PermissionVerb.PERFORM &&
            r.reasonCode in setOf(
                "production.batch.send",
                "production.batch.post_yield",
                "production.batch.record_waste",
                "production.batch.record_assembled_sale",
            ) &&
            r.limitKind == "none" && r.amount == null && r.baseAmount == null
    }
}

/**
 * Exact recipe/kit graph & mixed-fulfillment kit refusal only (#28, #163, #165).
 * Uses unrestricted CATALOG_ACTIVATE / ORDER_CREATE (both ownerId == null).
 */
internal object RuntimeHistoricalConfigurableKitRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.configurable-kit.write", 1)
    override val rejectionCodes: Set<String> = setOf("sales.configurable-kit.refused")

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
        val validAction = when (r.reasonCode) {
            "kit.definition.publish" -> r.action == SecurityAction.CATALOG_ACTIVATE && r.verb == PermissionVerb.ADMINISTER
            "kit.order.allocate", "kit.order.advance_child", "kit.order.record_payment" ->
                r.action == SecurityAction.ORDER_CREATE && r.verb == PermissionVerb.PERFORM
            else -> false
        }
        return CommandKey(value.commandName, value.commandVersion) == command && value.actionApprovalId == null &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            r.scope == value.authorization.scope && r.operationId == value.operationId &&
            r.payloadDigest == value.semanticDigest && r.ownerId == null &&
            validAction && r.limitKind == "none" && r.amount == null && r.baseAmount == null
    }
}
