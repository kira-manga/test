package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/** Closed memory-only selectors for the existing five nonbusiness mutation proof.
 * The original enum and every matcher body remain intact. A distinct command family can
 * reuse actual original authentication/capture without becoming an old enum variant or
 * widening any of its frozen profiles. A candidate is never a source/effect proof. */
internal sealed interface RuntimeHistoricalConfigurationRejectionSelector {
    val command: CommandKey
    val rejectionCodes: Set<String>
    fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean
    fun acceptsRejection(value: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean
    fun matchesAdditionalDeviceCandidate(header: RuntimeHistoryEventHeaderV2,
        value: RuntimeCommandAuthorizationEvidenceV1): Boolean

    companion object {
        fun fromCommand(command: CommandKey): RuntimeHistoricalConfigurationRejectionSelector? =
            RuntimeHistoricalConfigurationRejectionProfile.fromCommand(command)
                ?: RuntimeHistoricalSafeFloatRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalCashCloseNoteRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalDepositRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalTipRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalExchangeRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalFiscalDocumentRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalDestinationQueueRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalDocumentReprintRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalFulfillmentRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalSuppliedUnpaidRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalOperationalAlertRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalKitchenRoutingRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalFloorTableOpsRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalProductionBatchRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalConfigurableKitRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalPeripheralOutputRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalAuthorityHandoverRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalPurchaseRequisitionRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalSupplierReturnRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalBulkOpeningBatchRejectionProfile.takeIf { it.command == command }
                ?: RuntimeHistoricalRoleTemplateRejectionProfile.takeIf { it.command == command }
    }
}

/** Exact cash close-note refusal only. The installed producer proves the exact first refusal
 * from whole native BEFORE sources; no session, note or head mutation can enter. */
internal object RuntimeHistoricalCashCloseNoteRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.cash.close-note.write", 1)
    override val rejectionCodes: Set<String> = setOf("cash.close.note.refused")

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
            requirement.payloadDigest == value.semanticDigest && requirement.ownerId == null &&
            requirement.action == SecurityAction.CASH_REVIEW && requirement.verb == PermissionVerb.PERFORM &&
            requirement.reasonCode == "cash.close.note" && requirement.limitKind == "none" &&
            requirement.amount == null && requirement.baseAmount == null
    }
}

/** Only canonical Issue/Receive/Recall requirement carriers. The installed producer must
 * derive the exact first refusal from whole native BEFORE sources and close every result,
 * resource and mutation. Positive commands, native originals and approvals cannot enter. */
internal object RuntimeHistoricalSafeFloatRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = CommandKey("sales.cash.safe-float.write", 1)
    override val rejectionCodes: Set<String> = setOf("cash.safe.float.refused")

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
        if (CommandKey(value.commandName, value.commandVersion) != command || value.actionApprovalId != null ||
            value.authorization.principalKind != PrincipalKind.LOCAL_EMPLOYEE ||
            value.authorization.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
            requirement.scope != value.authorization.scope || requirement.operationId != value.operationId ||
            requirement.payloadDigest != value.semanticDigest || requirement.ownerId == null ||
            requirement.verb != PermissionVerb.PERFORM || requirement.baseAmount != null) return false
        val money = requirement.limitKind == "monetary" && requirement.amount?.minor?.let { it > 0 } == true
        return when (requirement.reasonCode) {
            "cash.safe.float.issue", "cash.safe.float.recall" -> requirement.action == SecurityAction.CASH_TRANSFER && money
            "cash.safe.float.receive" -> requirement.action == SecurityAction.CASH_RECEIVE && money
            "cash.safe.float.unavailable" -> requirement.action in setOf(SecurityAction.CASH_TRANSFER, SecurityAction.CASH_RECEIVE) &&
                requirement.limitKind == "none" && requirement.amount == null
            else -> false
        }
    }
}
