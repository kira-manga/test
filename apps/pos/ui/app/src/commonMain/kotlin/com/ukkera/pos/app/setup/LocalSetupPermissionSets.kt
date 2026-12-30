package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.GrantDetails
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.NoMonetaryCeiling
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.RequiredLimits
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Presets only edit the requested branch grants. The Master validates the submitted definition. */
@Composable
internal fun LocalSetupPermissionSets(
    scope: BranchScope,
    actor: DomainId,
    grants: List<PermissionGrant>,
    enabled: Boolean,
    currency: Currency = Currency.EGP,
    add: (List<PermissionGrant>) -> Unit,
) = FirstAccountPermissionPresets(scope, actor, grants, enabled, currency, add)

/** Starter permission sets available during first-account setup and employee policy authoring. */
internal enum class StarterPermissionSet(val permissions: List<Permission>) {
    CASHIER(
        listOf(
            SecurityAction.CATALOG_READ, SecurityAction.ORDER_CREATE, SecurityAction.ORDER_READ, SecurityAction.ORDER_EDIT,
            SecurityAction.CASH_READ, SecurityAction.CASH_OPEN, SecurityAction.CASH_MOVE, SecurityAction.CASH_TRANSFER,
            SecurityAction.CASH_RECEIVE, SecurityAction.CASH_CLOSE, SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_ATTEST, SecurityAction.COLLECTION_FINALIZE, SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.OPERATION_RESULT_RECOVERY,
        ).map { Permission(it, PermissionVerb.PERFORM) },
    ),
    INVENTORY(
        listOf(
            Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
            Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
            Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM),
            Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
            Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
            Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER),
            Permission(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER),
            Permission(SecurityAction.CASH_CONFIGURE, PermissionVerb.PERFORM),
            Permission(SecurityAction.TENDER_CONFIGURE, PermissionVerb.ADMINISTER),
            Permission(SecurityAction.OPENING_INVENTORY_APPROVE, PermissionVerb.ADMINISTER),
        ),
    ),
    RETURNS_REFUNDS(
        listOf(
            Permission(SecurityAction.RETURN_CLAIM, PermissionVerb.PERFORM),
            Permission(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM),
            Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
            Permission(SecurityAction.REFUND_RECORD, PermissionVerb.PERFORM),
        ),
    ),
    MANAGER(
        listOf(
            Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
            Permission(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER),
            Permission(SecurityAction.MASTER_LIFECYCLE, PermissionVerb.ADMINISTER),
        ),
    ),
}

/** Builds starter permission grants for [permissions] using [currency] (defaulting to [Currency.EGP]). */
internal fun buildStarterPermissionGrants(
    scope: BranchScope,
    actor: DomainId,
    permissions: List<Permission>,
    maximumMinor: Long? = null,
    noCeiling: Boolean = false,
    currency: Currency = Currency.EGP,
): List<PermissionGrant> {
    val monetary = permissions.any { it.action.requiredLimits != RequiredLimits.NONE }
    val monetaryLimits = when {
        !monetary -> PermissionLimits()
        noCeiling -> {
            require(maximumMinor == null) { "No-ceiling limit cannot specify a maximum amount" }
            PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(currency))
        }
        else -> {
            val minor = requireNotNull(maximumMinor) { "Monetary permission requires a limit or explicit no-ceiling" }
            PermissionLimits(maximumAmount = Money(currency, minor))
        }
    }
    return permissions.map { permission ->
        check(permission.action.requiredLimits != RequiredLimits.AMOUNT_AND_PERCENTAGE)
        PermissionGrant(
            permission,
            scope,
            GrantEffect.ALLOW,
            if (permission.action.requiredLimits == RequiredLimits.NONE) PermissionLimits() else monetaryLimits,
            OwnerAccess.OWN_ONLY,
            namedSubjectId = actor,
        )
    }
}

/** Convenience builder for one [StarterPermissionSet] parameterized by [currency]. */
internal fun buildStarterPermissionSetGrants(
    preset: StarterPermissionSet,
    scope: BranchScope,
    actor: DomainId,
    maximumMinor: Long? = null,
    noCeiling: Boolean = false,
    currency: Currency = Currency.EGP,
): List<PermissionGrant> = buildStarterPermissionGrants(
    scope = scope,
    actor = actor,
    permissions = preset.permissions,
    maximumMinor = maximumMinor,
    noCeiling = noCeiling,
    currency = currency,
)

@Composable
internal fun GrantSwitches(actor: DomainId, grants: List<PermissionGrant>, enabled: Boolean, update: (List<PermissionGrant>) -> Unit) {
    // Preserve exact row order so toggling a switch off never shifts another switch under the user's cursor,
    // while keying strictly on full PermissionGrant identity so distinct ALLOW/DENY or scoped grants are preserved.
    var ordered by remember(actor) { mutableStateOf<List<PermissionGrant>>(emptyList()) }
    val active = remember(grants) { grants.distinct() }
    val activeSet = remember(active) { active.toSet() }
    val merged = remember(ordered, active) {
        val orderedSet = ordered.toSet()
        ordered + active.filter { it !in orderedSet }
    }
    LaunchedEffect(actor, active) {
        if (merged != ordered) ordered = merged
    }
    merged.forEach { grant ->
        key(grant) {
            val checked = grant in activeSet
            val canChange = enabled && (checked || grants.size < 1024)
            Row(
                Modifier
                    .fillMaxWidth()
                    .touchTarget()
                    .clip(RoundedCornerShape(10.dp))
                    .toggleable(checked, canChange, Role.Switch) { value ->
                        if (value) {
                            update((grants + grant).distinct())
                        } else {
                            update(grants.filterNot { it == grant })
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val effect = if (grant.effect == GrantEffect.DENY) posText(Res.string.pos_setup_deny_en, Res.string.pos_setup_deny_ar) else ""
                Text(effect + permissionLabel(grant.permission.action), Modifier.weight(1f))
                Switch(checked, onCheckedChange = null, enabled = canChange)
            }
        }
    }
    if (grants.isNotEmpty()) ExpandableDetailsSection(posText(Res.string.pos_setup_permission_limits_and_scope_en, Res.string.pos_setup_permission_limits_and_scope_ar)) {
        grants.forEachIndexed { index, grant -> GrantDetails(index, grant) }
    }
}

@Composable
internal fun permissionLabel(action: SecurityAction): String = when (action) {
    SecurityAction.CATALOG_READ -> posText(Res.string.pos_setup_view_products_en, Res.string.pos_setup_view_products_ar)
    SecurityAction.ORDER_CREATE -> posText(Res.string.pos_setup_create_orders_en, Res.string.pos_setup_create_orders_ar)
    SecurityAction.ORDER_READ -> posText(Res.string.pos_setup_view_orders_en, Res.string.pos_setup_view_orders_ar)
    SecurityAction.ORDER_EDIT -> posText(Res.string.pos_setup_edit_orders_en, Res.string.pos_setup_edit_orders_ar)
    SecurityAction.CASH_READ -> posText(Res.string.pos_setup_view_drawer_en, Res.string.pos_setup_view_drawer_ar)
    SecurityAction.CASH_OPEN -> posText(Res.string.pos_setup_open_drawer_en, Res.string.pos_setup_open_drawer_ar)
    SecurityAction.CASH_MOVE -> posText(Res.string.pos_setup_move_cash_en, Res.string.pos_setup_move_cash_ar)
    SecurityAction.CASH_TRANSFER -> posText(Res.string.pos_setup_transfer_cash_en, Res.string.pos_setup_transfer_cash_ar)
    SecurityAction.CASH_RECEIVE -> posText(Res.string.pos_setup_receive_cash_en, Res.string.pos_setup_receive_cash_ar)
    SecurityAction.CASH_CLOSE -> posText(Res.string.pos_setup_close_drawer_en, Res.string.pos_setup_close_drawer_ar)
    SecurityAction.COLLECTION_BEGIN -> posText(Res.string.pos_setup_take_payments_en, Res.string.pos_setup_take_payments_ar)
    SecurityAction.COLLECTION_ATTEST -> posText(Res.string.pos_register_confirm_payment_en, Res.string.pos_register_confirm_payment_ar)
    SecurityAction.COLLECTION_FINALIZE -> posText(Res.string.pos_setup_complete_payment_en, Res.string.pos_setup_complete_payment_ar)
    SecurityAction.COLLECTION_FINALIZE_ZERO -> posText(Res.string.pos_setup_complete_zero_balance_en, Res.string.pos_setup_complete_zero_balance_ar)
    SecurityAction.OPERATION_RESULT_RECOVERY -> posText(Res.string.pos_setup_recover_results_en, Res.string.pos_setup_recover_results_ar)
    SecurityAction.INVENTORY_QUANTITY_READ -> posText(Res.string.pos_setup_view_quantities_en, Res.string.pos_setup_view_quantities_ar)
    SecurityAction.PURCHASING_READ -> posText(Res.string.pos_setup_view_purchases_en, Res.string.pos_setup_view_purchases_ar)
    SecurityAction.INVENTORY_COST_READ -> posText(Res.string.pos_setup_view_costs_en, Res.string.pos_setup_view_costs_ar)
    SecurityAction.INVENTORY_ADJUST -> posText(Res.string.pos_setup_adjust_stock_en, Res.string.pos_setup_adjust_stock_ar)
    SecurityAction.CATALOG_ACTIVATE -> posText(Res.string.pos_setup_activate_catalog_en, Res.string.pos_setup_activate_catalog_ar)
    SecurityAction.WAREHOUSE_CONFIGURE -> posText(Res.string.pos_setup_manage_warehouses_en, Res.string.pos_setup_manage_warehouses_ar)
    SecurityAction.CASH_CONFIGURE -> posText(Res.string.pos_setup_configure_cash_en, Res.string.pos_setup_configure_cash_ar)
    SecurityAction.TENDER_CONFIGURE -> posText(Res.string.pos_setup_manage_payment_methods_en, Res.string.pos_setup_manage_payment_methods_ar)
    SecurityAction.OPENING_INVENTORY_APPROVE -> posText(Res.string.pos_setup_approve_opening_stock_en, Res.string.pos_setup_approve_opening_stock_ar)
    SecurityAction.RETURN_CLAIM -> posText(Res.string.pos_setup_request_returns_en, Res.string.pos_setup_request_returns_ar)
    SecurityAction.RETURN_RECEIPT_LOOKUP -> posText(Res.string.pos_setup_find_receipts_en, Res.string.pos_setup_find_receipts_ar)
    SecurityAction.RETURN_ACCEPT -> posText(Res.string.pos_setup_accept_returns_en, Res.string.pos_setup_accept_returns_ar)
    SecurityAction.REFUND_RECORD -> posText(Res.string.pos_setup_record_refunds_en, Res.string.pos_setup_record_refunds_ar)
    SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION -> posText(Res.string.pos_setup_manage_employees_en, Res.string.pos_setup_manage_employees_ar)
    SecurityAction.DEVICE_ADMINISTRATION -> posText(Res.string.pos_setup_manage_devices_bab64a_en, Res.string.pos_setup_manage_devices_bab64a_ar)
    SecurityAction.MASTER_LIFECYCLE -> posText(Res.string.pos_setup_stop_or_resume_master_en, Res.string.pos_setup_stop_or_resume_master_ar)
    else -> action.name
}
