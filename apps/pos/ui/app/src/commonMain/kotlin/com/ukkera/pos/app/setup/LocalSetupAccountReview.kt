package com.ukkera.pos.app.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ukkera.pos.app.ui.PolicyConfigurationDetails
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** The same complete policy data presentation is used for first and later employees. */
@Composable
internal fun LocalSetupAccountIdentityReview(account: LocalAccountProvisioning) {
    val policy = account.policy
    ReviewField(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), account.actorId.value)
    ReviewField(posText(Res.string.pos_setup_employee_login_en, Res.string.pos_setup_employee_login_ar), account.login.value)
    val admittedDevicesText = remember(account.admittedDeviceIds) {
        account.admittedDeviceIds.sortedBy { it.value }.joinToString("\n") { it.value }
    }
    ReviewField(posText(Res.string.pos_setup_admitted_employee_devices_en, Res.string.pos_setup_admitted_employee_devices_ar), admittedDevicesText)
    ReviewField(posText(Res.string.pos_setup_policy_actor_en, Res.string.pos_setup_policy_actor_ar), policy.actorId.value)
    ReviewField(posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar), policy.revision.value.toString())
    ScopeDetails(policy.scope)
    ReviewField(posText(Res.string.pos_admin_complete_grant_count_en, Res.string.pos_admin_complete_grant_count_ar), policy.grants.size.toString())
}

@Composable
internal fun LocalSetupAccountConfigurationReview(account: LocalAccountProvisioning) {
    LocalSetupPolicyConfigurationReview(account.policy, account.tokenPolicy)
}

/** Complete scalar policy review shared by account enrollment and policy replacement. */
@Composable
internal fun LocalSetupPolicyConfigurationReview(
    policy: ActivatedLocalPolicy,
    tokenPolicy: LocalTokenPolicy? = null,
    humanFriendlyDurations: Boolean = true,
) {
    PolicyConfigurationDetails(policy, tokenPolicy, humanFriendlyDurations = humanFriendlyDurations)
}
