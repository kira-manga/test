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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.TenantScope

/** Shared read-only identity/policy presentation; it grants no authority or implicit defaults. */
@Composable
internal fun GrantDetails(index: Int, grant: PermissionGrant) {
    PosCard(padding = PaddingValues(16.dp)) {
        // Heading text is placed directly inside this header Row so its grandparent layout
        // is the PosCard Column containing all fields of this grant for rendered policy tests.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                identityText("Grant", "الصلاحية") + " " + (index + 1),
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
        ReviewField(identityText("Action code", "رمز الإجراء"), grant.permission.action.name)
        ReviewField(identityText("Verb", "نوع الإذن"), grant.permission.verb.name)
        ReviewField(identityText("Effect", "الأثر"), grant.effect.name)
        ExpandableDetailsSection(
            title = identityText("Tenant scope IDs", "معرّفات النطاق"),
            initiallyExpanded = false,
        ) {
            ScopeDetails(grant.scope)
        }
        ExpandableDetailsSection(
            title = identityText("Scope & limits", "النطاق والحدود"),
            initiallyExpanded = true,
        ) {
            ReviewField(identityText("Owner access", "وصول المالك"), grant.ownerAccess.name)
            ReviewField(
                identityText("Named subject", "الشخص المسمّى"),
                grant.namedSubjectId?.value ?: identityText("Unspecified", "غير محدد"),
            )
            ReviewField(
                identityText("Exact target IDs", "معرّفات الأهداف الدقيقة"),
                grant.targetIds?.sortedBy { it.value }?.joinToString("\n") { it.value }
                    ?: identityText("Unspecified", "غير محددة"),
            )
            LimitsDetails(grant.limits)
            val ceiling = grant.delegationCeiling
            if (ceiling == null) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        identityText("Delegation ceiling", "حدود التفويض"),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                    Text(
                        identityText("No ceiling record supplied", "لم يُقدّم سجل حدود"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }
            } else {
                Text(
                    identityText("Delegation ceiling", "حدود التفويض"),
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
        identityText("Maximum amount (minor units)", "أقصى مبلغ بوحداته الصغرى"),
        limits.maximumAmount?.let { it.minor.toString() + " " + it.currency.name }
            ?: identityText("Unspecified", "غير محدد"),
    )
    ReviewField(
        identityText("Maximum amount", "أقصى مبلغ"),
        limits.maximumAmount?.let { it.currency.name + " " + identityFixedDecimal(it.minor, it.currency.fractionDigits) }
            ?: identityText("Unspecified", "غير محدد"),
    )
    ReviewField(
        identityText("Maximum percentage (basis points)", "أقصى نسبة بنقاط الأساس"),
        limits.maximumPercentageBasisPoints?.toString() ?: identityText("Unspecified", "غير محددة"),
    )
    ReviewField(
        identityText("Maximum percentage", "أقصى نسبة"),
        limits.maximumPercentageBasisPoints?.let { identityFixedDecimal(it.toLong(), 2) + "%" }
            ?: identityText("Unspecified", "غير محددة"),
    )
    ReviewField(
        identityText("Explicit no monetary ceiling (currency)", "عدم وجود حد نقدي صريح مع العملة"),
        limits.noMonetaryCeiling?.currency?.name ?: identityText("Not declared", "غير معلن"),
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
    ReviewField(identityText("Organization scope", "نطاق المؤسسة"), scope.organizationId.value)
    ReviewField(identityText("Company scope", "نطاق الشركة"), scope.companyId.value)
    ReviewField(
        identityText("Branch scope", "نطاق الفرع"),
        if (scope is BranchScope) scope.branchId.value else identityText("Company scope", "نطاق الشركة"),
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

@Composable
private fun identityText(english: String, arabic: String): String =
    LocalAppLanguage.current.text(LocalText(english, arabic))
