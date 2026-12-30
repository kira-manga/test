package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalApprovalPolicy
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.LocalEmployeeCreationAuthenticationProfileV1
import com.ukkera.pos.app.resources.*

/** Read-only scalar policy DATA shared by current employee discovery, enrollment and replacement. */
@Composable
internal fun PolicyConfigurationDetails(
    policy: ActivatedLocalPolicy,
    tokenPolicy: LocalTokenPolicy? = null,
    humanFriendlyDurations: Boolean = true,
) {
    SectionHeading(posText(Res.string.pos_admin_complete_local_configuration_en, Res.string.pos_admin_complete_local_configuration_ar))
    AuthenticationConfigurationDetails(
        policy.sessionPolicy,
        policy.throttlePolicy,
        policy.approvalPolicy,
        tokenPolicy,
        humanFriendlyDurations = humanFriendlyDurations,
    )
    val catalogue = policy.employeeCreationConfiguration
    if (catalogue == null) {
        ReviewField(posText(Res.string.pos_admin_delegated_employee_creation_en, Res.string.pos_admin_delegated_employee_creation_ar),
            posText(Res.string.pos_admin_no_authentication_configurations_del_en, Res.string.pos_admin_no_authentication_configurations_del_ar), code = false)
    } else {
        val profiles = remember(catalogue) { catalogue.copyProfiles() }
        SectionHeading(posText(Res.string.pos_admin_delegated_employee_authentication_co_en, Res.string.pos_admin_delegated_employee_authentication_co_ar))
        profiles.forEachIndexed { index, profile ->
            CreationAuthenticationProfileDetails(index, profile, humanFriendlyDurations = humanFriendlyDurations)
        }
    }
}

@Composable
internal fun CreationAuthenticationProfileDetails(
    index: Int,
    profile: LocalEmployeeCreationAuthenticationProfileV1,
    humanFriendlyDurations: Boolean = true,
) {
    SectionHeading(posText(Res.string.pos_admin_creation_configuration_en, Res.string.pos_admin_creation_configuration_ar, index + 1))
    ReviewField(posText(Res.string.pos_admin_recipient_en, Res.string.pos_admin_recipient_ar), profile.namedRecipientId?.value ?:
        posText(Res.string.pos_admin_any_recipient_permitted_by_the_separ_en, Res.string.pos_admin_any_recipient_permitted_by_the_separ_ar))
    AuthenticationConfigurationDetails(
        profile.sessionPolicy,
        profile.throttlePolicy,
        profile.approvalPolicy,
        profile.tokenPolicy,
        humanFriendlyDurations = humanFriendlyDurations,
    )
}

@Composable
private fun AuthenticationConfigurationDetails(
    sessionPolicy: LocalSessionPolicy,
    throttlePolicy: ThrottlePolicy,
    approval: LocalApprovalPolicy?,
    tokenPolicy: LocalTokenPolicy?,
    humanFriendlyDurations: Boolean = true,
) {
    val language = LocalAppLanguage.current
    fun formatMillis(millis: Long): String =
        if (humanFriendlyDurations) formatDurationHuman(millis, language) else millis.toString()

    ReviewField(posText(Res.string.pos_admin_concurrent_sessions_en, Res.string.pos_admin_concurrent_sessions_ar), sessionPolicy.maximumConcurrentSessions.toString())
    tokenPolicy?.let {
        ReviewField(posText(Res.string.pos_admin_access_lifetime_ms_en, Res.string.pos_admin_access_lifetime_ms_ar), formatMillis(it.accessLifetimeMillis), code = !humanFriendlyDurations)
        ReviewField(posText(Res.string.pos_admin_work_lifetime_ms_en, Res.string.pos_admin_work_lifetime_ms_ar), formatMillis(it.workLifetimeMillis), code = !humanFriendlyDurations)
    }
    ReviewField(posText(Res.string.pos_admin_free_authentication_failures_en, Res.string.pos_admin_free_authentication_failures_ar), throttlePolicy.freeFailures.toString())
    ReviewField(posText(Res.string.pos_admin_initial_delay_ms_en, Res.string.pos_admin_initial_delay_ms_ar), formatMillis(throttlePolicy.initialDelayMillis), code = !humanFriendlyDurations)
    ReviewField(posText(Res.string.pos_admin_maximum_delay_ms_en, Res.string.pos_admin_maximum_delay_ms_ar), formatMillis(throttlePolicy.maximumDelayMillis), code = !humanFriendlyDurations)
    ReviewField(posText(Res.string.pos_admin_attempt_timeout_ms_en, Res.string.pos_admin_attempt_timeout_ms_ar), formatMillis(throttlePolicy.attemptTimeoutMillis), code = !humanFriendlyDurations)
    if (approval == null) ReviewField(posText(Res.string.pos_setup_manager_approval_policy_en, Res.string.pos_setup_manager_approval_policy_ar), posText(Res.string.pos_admin_absent_a50ad9_en, Res.string.pos_admin_absent_a50ad9_ar), code = false)
    else {
        val sortedSelfApprovalActions = remember(approval.namedSelfApprovalActions) {
            approval.namedSelfApprovalActions.sortedBy { it.name }.joinToString("\n") { it.name }
        }
        ReviewField(posText(Res.string.pos_admin_approval_validity_ms_en, Res.string.pos_admin_approval_validity_ms_ar), formatMillis(approval.validForMillis), code = !humanFriendlyDurations)
        ReviewField(posText(Res.string.pos_admin_named_self_approval_actions_en, Res.string.pos_admin_named_self_approval_actions_ar),
            sortedSelfApprovalActions.ifEmpty { posText(Res.string.pos_admin_none_en, Res.string.pos_admin_none_ar) })
    }
}

