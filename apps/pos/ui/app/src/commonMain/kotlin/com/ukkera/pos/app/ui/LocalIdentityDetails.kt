package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.TenantScope
import com.ukkera.pos.app.resources.*

/** Shared read-only identity/policy presentation; it grants no authority or implicit defaults. */
@Composable
internal fun GrantDetails(
    index: Int,
    grant: PermissionGrant,
    limitsInitiallyExpanded: Boolean = false,
) {
    PosCard(padding = PaddingValues(16.dp)) {
        // Heading text is placed directly inside this header Row so its grandparent layout
        // is the PosCard Column containing all fields of this grant for rendered policy tests.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                posText(Res.string.pos_workflow_grant_en, Res.string.pos_workflow_grant_ar) + " " + (index + 1),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            StatusPill(
                text = grant.effect.name,
                error = grant.effect == GrantEffect.DENY,
            )
        }
        Text(
            readableEnumLabel(grant.permission.action.name) + " · " + readableEnumLabel(grant.permission.verb.name),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
        HorizontalDivider(color = Outline)
        ReviewField(posText(Res.string.pos_setup_action_code_en, Res.string.pos_setup_action_code_ar), grant.permission.action.name)
        ReviewField(posText(Res.string.pos_setup_verb_en, Res.string.pos_setup_verb_ar), grant.permission.verb.name)
        ReviewField(posText(Res.string.pos_setup_effect_en, Res.string.pos_setup_effect_ar), grant.effect.name)
        ExpandableDetailsSection(
            title = posText(Res.string.pos_workflow_tenant_scope_ids_en, Res.string.pos_workflow_tenant_scope_ids_ar),
            initiallyExpanded = false,
        ) {
            ScopeDetails(grant.scope)
        }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_workflow_scope_limits_en, Res.string.pos_workflow_scope_limits_ar),
            initiallyExpanded = limitsInitiallyExpanded,
        ) {
            ReviewField(posText(Res.string.pos_setup_owner_access_en, Res.string.pos_setup_owner_access_ar), grant.ownerAccess.name)
            ReviewField(
                posText(Res.string.pos_workflow_named_subject_en, Res.string.pos_workflow_named_subject_ar),
                grant.namedSubjectId?.value ?: posText(Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar),
            )
            val sortedTargetIds = remember(grant.targetIds) {
                grant.targetIds?.sortedBy { it.value }?.joinToString("\n") { it.value }
            }
            ReviewField(
                posText(Res.string.pos_workflow_exact_target_ids_en, Res.string.pos_workflow_exact_target_ids_ar),
                sortedTargetIds
                    ?: posText(Res.string.pos_workflow_unspecified_en, Res.string.pos_workflow_unspecified_ar),
            )
            LimitsDetails(grant.limits)
            val ceiling = grant.delegationCeiling
            if (ceiling == null) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        posText(Res.string.pos_workflow_delegation_ceiling_en, Res.string.pos_workflow_delegation_ceiling_ar),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                    Text(
                        posText(Res.string.pos_workflow_no_ceiling_record_supplied_en, Res.string.pos_workflow_no_ceiling_record_supplied_ar),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }
            } else {
                Text(
                    posText(Res.string.pos_workflow_delegation_ceiling_en, Res.string.pos_workflow_delegation_ceiling_ar),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                LimitsDetails(ceiling)
            }
        }
    }
}

private fun readableEnumLabel(raw: String): String =
    raw.split('_').joinToString(" ") { part ->
        part.lowercase().replaceFirstChar { it.uppercase() }
    }

@Composable
private fun LimitsDetails(limits: PermissionLimits) {
    ReviewField(
        posText(Res.string.pos_workflow_maximum_amount_minor_units_en, Res.string.pos_workflow_maximum_amount_minor_units_ar),
        limits.maximumAmount?.let { it.minor.toString() + " " + it.currency.name }
            ?: posText(Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar),
    )
    ReviewField(
        posText(Res.string.pos_workflow_maximum_amount_en, Res.string.pos_workflow_maximum_amount_ar),
        limits.maximumAmount?.let { it.currency.name + " " + identityFixedDecimal(it.minor, it.currency.fractionDigits) }
            ?: posText(Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar),
    )
    ReviewField(
        posText(Res.string.pos_workflow_maximum_percentage_basis_points_en, Res.string.pos_workflow_maximum_percentage_basis_points_ar),
        limits.maximumPercentageBasisPoints?.toString() ?: posText(Res.string.pos_workflow_unspecified_en, Res.string.pos_workflow_unspecified_ar),
    )
    ReviewField(
        posText(Res.string.pos_workflow_maximum_percentage_en, Res.string.pos_workflow_maximum_percentage_ar),
        limits.maximumPercentageBasisPoints?.let { identityFixedDecimal(it.toLong(), 2) + "%" }
            ?: posText(Res.string.pos_workflow_unspecified_en, Res.string.pos_workflow_unspecified_ar),
    )
    ReviewField(
        posText(Res.string.pos_workflow_explicit_no_monetary_ceiling_currenc_en, Res.string.pos_workflow_explicit_no_monetary_ceiling_currenc_ar),
        limits.noMonetaryCeiling?.currency?.name ?: posText(Res.string.pos_workflow_not_declared_en, Res.string.pos_workflow_not_declared_ar),
    )
}

/** Exact fixed-scale display; no floating point, rounding or policy-data conversion. */
private fun identityFixedDecimal(scaled: Long, scale: Int): String {
    val signed = scaled.toString()
    val digits = signed.removePrefix("-").padStart(scale + 1, '0')
    val sign = if (signed.startsWith('-')) "-" else ""
    return sign + if (scale == 0) digits else digits.dropLast(scale) + "." + digits.takeLast(scale)
}

@Composable
internal fun ScopeDetails(scope: TenantScope) {
    ReviewField(posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar), scope.organizationId.value)
    ReviewField(posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar), scope.companyId.value)
    ReviewField(
        posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar),
        if (scope is BranchScope) scope.branchId.value else posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar),
    )
}

@Composable
internal fun ReviewField(label: String, value: String, code: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
        if (code) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            }
        } else {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
    }
}

