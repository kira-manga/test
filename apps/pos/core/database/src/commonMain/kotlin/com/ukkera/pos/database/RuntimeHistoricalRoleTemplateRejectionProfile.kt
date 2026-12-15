package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction

/**
 * Exact Branch-Manager role-template refusal profile (#730).
 * Admits deterministic optimistic-concurrency / revision-mismatch refusals for
 * [LocalBranchRoleTemplateProfileV1.WRITE_COMMAND] during cold Master reopen without touching
 * any unrelated security or business state.
 */
internal object RuntimeHistoricalRoleTemplateRejectionProfile : RuntimeHistoricalConfigurationRejectionSelector {
    override val command: CommandKey = LocalBranchRoleTemplateProfileV1.WRITE_COMMAND
    override val rejectionCodes: Set<String> = setOf(
        "role_template.revision_conflict",
        "role_template.initial_revision_invalid",
        "role_template.next_revision_mismatch",
    )

    override fun matches(header: RuntimeHistoryEventHeaderV2, value: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
            header.changeCount == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES &&
            value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES &&
            matchesCommand(value)

    override fun acceptsRejection(value: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean =
        code in rejectionCodes &&
            value.purposeTag == RuntimeWritePurposeV2.COMMAND_REJECT.tag &&
            value.capturedChanges == RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES &&
            matchesCommand(value)

    override fun matchesAdditionalDeviceCandidate(
        header: RuntimeHistoryEventHeaderV2,
        value: RuntimeCommandAuthorizationEvidenceV1,
    ): Boolean = matches(header, value)

    private fun matchesCommand(value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val requirement = value.requirement
        return CommandKey(value.commandName, value.commandVersion) == command &&
            value.actionApprovalId == null &&
            value.authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
            value.authorization.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
            requirement.scope == value.authorization.scope &&
            requirement.operationId == value.operationId &&
            requirement.payloadDigest == value.semanticDigest &&
            requirement.ownerId == null &&
            requirement.action == SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION &&
            requirement.verb == PermissionVerb.ADMINISTER &&
            requirement.reasonCode in setOf("security.role_template.upsert", "security.role_template.archive") &&
            requirement.limitKind == "none" &&
            requirement.amount == null &&
            requirement.baseAmount == null
    }
}
