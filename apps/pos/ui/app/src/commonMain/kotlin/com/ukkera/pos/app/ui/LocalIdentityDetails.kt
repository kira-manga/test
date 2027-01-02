package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.TenantScope

/** Shared read-only identity/policy presentation; it grants no authority or implicit defaults. */
@Composable
internal fun GrantDetails(
    index: Int,
    grant: PermissionGrant,
    limitsInitiallyExpanded: Boolean = false,
    humanLabels: Boolean = true,
) {
    if (humanLabels) {
        HumanReadableGrantDetails(index = index, grant = grant)
        return
    }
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
                text = humanGrantEffectLabel(grant.effect),
                error = grant.effect == GrantEffect.DENY,
            )
        }
        Text(
            humanSecurityActionLabel(grant.permission.action, grant.permission.verb),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HumanReadableGrantDetails(index: Int, grant: PermissionGrant) {
    val language = LocalAppLanguage.current
    val actionTitle = humanSecurityActionLabel(grant.permission.action, grant.permission.verb)
    val grantIndexLabel = posText(Res.string.pos_workflow_grant_en, Res.string.pos_workflow_grant_ar) +
        " " + language.digits((index + 1).toString())
    val scopeText = if (grant.scope is BranchScope) {
        posText(Res.string.pos_w19_shared_grant_branch_scope_en, Res.string.pos_w19_shared_grant_branch_scope_ar)
    } else {
        posText(Res.string.pos_w19_shared_grant_company_scope_en, Res.string.pos_w19_shared_grant_company_scope_ar)
    }
    val effectText = humanGrantEffectLabel(grant.effect)
    val ownerText = humanOwnerAccessLabel(grant.ownerAccess)
    val limitText = when {
        grant.limits.noMonetaryCeiling != null -> posText(
            Res.string.pos_w18_adm_grant_no_limit_en,
            Res.string.pos_w18_adm_grant_no_limit_ar,
        )
        grant.limits.maximumAmount != null -> posText(
            Res.string.pos_w18_adm_grant_up_to_amount_en,
            Res.string.pos_w18_adm_grant_up_to_amount_ar,
            formatMoneyGrouped(grant.limits.maximumAmount!!, language),
        )
        else -> null
    }
    val percentText = grant.limits.maximumPercentageBasisPoints?.let { bps ->
        posText(
            Res.string.pos_w18_adm_grant_up_to_percent_en,
            Res.string.pos_w18_adm_grant_up_to_percent_ar,
            language.digits(basisPointsToPercent(bps)),
        )
    }
    val targetCountText = grant.targetIds?.let { ids ->
        if (ids.size == 1) {
            posText(Res.string.pos_w18_adm_grant_targets_one_en, Res.string.pos_w18_adm_grant_targets_one_ar)
        } else {
            posText(
                Res.string.pos_w18_adm_grant_targets_count_en,
                Res.string.pos_w18_adm_grant_targets_count_ar,
                language.digits(ids.size.toString()),
            )
        }
    }

    val sortedTargetIds = remember(grant.targetIds) {
        grant.targetIds?.sortedBy { it.value }?.joinToString("\n") { it.value }
    }
    val technicalEntries = buildList {
        add(
            PosTechnicalDetailEntry(
                label = posText(Res.string.pos_setup_action_code_en, Res.string.pos_setup_action_code_ar),
                value = grant.permission.action.name,
            ),
        )
        add(
            PosTechnicalDetailEntry(
                label = posText(Res.string.pos_setup_verb_en, Res.string.pos_setup_verb_ar),
                value = grant.permission.verb.name,
            ),
        )
        add(
            PosTechnicalDetailEntry(
                label = posText(Res.string.pos_setup_effect_en, Res.string.pos_setup_effect_ar),
                value = grant.effect.name,
            ),
        )
        add(
            PosTechnicalDetailEntry(
                label = posText(Res.string.pos_setup_owner_access_en, Res.string.pos_setup_owner_access_ar),
                value = grant.ownerAccess.name,
            ),
        )
        add(
            PosTechnicalDetailEntry(
                label = posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar),
                value = grant.scope.organizationId.value,
            ),
        )
        add(
            PosTechnicalDetailEntry(
                label = posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar),
                value = grant.scope.companyId.value,
            ),
        )
        (grant.scope as? BranchScope)?.let { branch ->
            add(
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar),
                    value = branch.branchId.value,
                ),
            )
        }
        grant.namedSubjectId?.let { subject ->
            add(
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_workflow_named_subject_en, Res.string.pos_workflow_named_subject_ar),
                    value = subject.value,
                ),
            )
        }
        if (!sortedTargetIds.isNullOrBlank()) {
            add(
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_workflow_exact_target_ids_en, Res.string.pos_workflow_exact_target_ids_ar),
                    value = sortedTargetIds,
                ),
            )
        }
        grant.limits.maximumAmount?.let { amount ->
            add(
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_workflow_maximum_amount_en, Res.string.pos_workflow_maximum_amount_ar),
                    value = "${amount.currency.name} ${identityFixedDecimal(amount.minor, amount.currency.fractionDigits)}",
                ),
            )
        }
        grant.limits.maximumPercentageBasisPoints?.let { bps ->
            add(
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_workflow_maximum_percentage_en, Res.string.pos_workflow_maximum_percentage_ar),
                    value = "${identityFixedDecimal(bps.toLong(), 2)}%",
                ),
            )
        }
        grant.limits.noMonetaryCeiling?.let { noCeiling ->
            add(
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_workflow_explicit_no_monetary_ceiling_currenc_en, Res.string.pos_workflow_explicit_no_monetary_ceiling_currenc_ar),
                    value = noCeiling.currency.name,
                ),
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "$grantIndexLabel · $actionTitle",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusPill(
                    text = effectText,
                    error = grant.effect == GrantEffect.DENY,
                )
                StatusPill(
                    text = ownerText,
                    info = true,
                )
                StatusPill(
                    text = scopeText,
                    info = true,
                )
                limitText?.let { StatusPill(text = it, info = true) }
                percentText?.let { StatusPill(text = it, info = true) }
                targetCountText?.let { StatusPill(text = it, caution = true) }
            }
        }
        PosInfoDetailsButton(
            title = posText(Res.string.pos_w18_adm_grant_details_title_en, Res.string.pos_w18_adm_grant_details_title_ar),
            subtitle = actionTitle,
            entries = technicalEntries,
            closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
            copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
            copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
            extraContent = grant.delegationCeiling?.let { ceiling ->
                {
                    Text(
                        posText(Res.string.pos_workflow_delegation_ceiling_en, Res.string.pos_workflow_delegation_ceiling_ar),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    LimitsDetails(ceiling)
                }
            },
        )
    }
}

@Composable
internal fun humanSecurityActionLabel(action: SecurityAction, verb: PermissionVerb): String {
    val base = when (action) {
        SecurityAction.CATALOG_READ -> posText(Res.string.pos_admin_view_products_prices_en, Res.string.pos_admin_view_products_prices_ar)
        SecurityAction.CATALOG_ACTIVATE -> posText(Res.string.pos_admin_publish_catalog_prices_en, Res.string.pos_admin_publish_catalog_prices_ar)
        SecurityAction.CATALOG_AUDIT_READ -> posText(Res.string.pos_w18_act_catalog_history_en, Res.string.pos_w18_act_catalog_history_ar)
        SecurityAction.ORDER_CREATE -> posText(Res.string.pos_admin_create_ring_up_sales_en, Res.string.pos_admin_create_ring_up_sales_ar)
        SecurityAction.ORDER_READ -> posText(Res.string.pos_setup_view_orders_en, Res.string.pos_setup_view_orders_ar)
        SecurityAction.ORDER_EDIT -> posText(Res.string.pos_admin_edit_modify_orders_en, Res.string.pos_admin_edit_modify_orders_ar)
        SecurityAction.ORDER_HANDOFF -> posText(Res.string.pos_w18_act_order_handoff_en, Res.string.pos_w18_act_order_handoff_ar)
        SecurityAction.ORDER_REASSIGN -> posText(Res.string.pos_w18_act_order_reassign_en, Res.string.pos_w18_act_order_reassign_ar)
        SecurityAction.DISCOUNT -> posText(Res.string.pos_w18_act_discount_en, Res.string.pos_w18_act_discount_ar)
        SecurityAction.PRICE_OVERRIDE -> posText(Res.string.pos_w18_act_price_override_en, Res.string.pos_w18_act_price_override_ar)
        SecurityAction.BRANCH_PRICE_EDIT -> posText(Res.string.pos_w18_act_branch_price_edit_en, Res.string.pos_w18_act_branch_price_edit_ar)
        SecurityAction.CASH_READ -> posText(Res.string.pos_admin_view_cash_drawer_en, Res.string.pos_admin_view_cash_drawer_ar)
        SecurityAction.CASH_OPEN -> posText(Res.string.pos_admin_open_cash_drawer_shift_en, Res.string.pos_admin_open_cash_drawer_shift_ar)
        SecurityAction.CASH_MOVE -> posText(Res.string.pos_admin_record_cash_in_out_en, Res.string.pos_admin_record_cash_in_out_ar)
        SecurityAction.CASH_TRANSFER -> posText(Res.string.pos_setup_transfer_cash_en, Res.string.pos_setup_transfer_cash_ar)
        SecurityAction.CASH_RECEIVE -> posText(Res.string.pos_admin_receive_cash_transfer_en, Res.string.pos_admin_receive_cash_transfer_ar)
        SecurityAction.CASH_CLOSE -> posText(Res.string.pos_admin_close_cash_drawer_shift_en, Res.string.pos_admin_close_cash_drawer_shift_ar)
        SecurityAction.CASH_REVIEW -> posText(Res.string.pos_w18_act_cash_review_en, Res.string.pos_w18_act_cash_review_ar)
        SecurityAction.CASH_CONFIGURE -> posText(Res.string.pos_admin_configure_cash_drawer_rules_en, Res.string.pos_admin_configure_cash_drawer_rules_ar)
        SecurityAction.TENDER_CONFIGURE -> posText(Res.string.pos_setup_manage_payment_methods_en, Res.string.pos_setup_manage_payment_methods_ar)
        SecurityAction.COLLECTION_BEGIN -> posText(Res.string.pos_admin_take_customer_payments_en, Res.string.pos_admin_take_customer_payments_ar)
        SecurityAction.COLLECTION_ATTEST -> posText(Res.string.pos_admin_confirm_card_terminal_payments_en, Res.string.pos_admin_confirm_card_terminal_payments_ar)
        SecurityAction.COLLECTION_RESOLVE -> posText(Res.string.pos_w18_act_collection_resolve_en, Res.string.pos_w18_act_collection_resolve_ar)
        SecurityAction.COLLECTION_FINALIZE -> posText(Res.string.pos_admin_finalize_paid_sales_en, Res.string.pos_admin_finalize_paid_sales_ar)
        SecurityAction.COLLECTION_FINALIZE_ZERO -> posText(Res.string.pos_admin_complete_zero_balance_orders_en, Res.string.pos_admin_complete_zero_balance_orders_ar)
        SecurityAction.OPERATION_RESULT_RECOVERY -> posText(Res.string.pos_admin_recover_interrupted_sales_en, Res.string.pos_admin_recover_interrupted_sales_ar)
        SecurityAction.INVENTORY_QUANTITY_READ -> posText(Res.string.pos_admin_view_stock_quantities_en, Res.string.pos_admin_view_stock_quantities_ar)
        SecurityAction.INVENTORY_COST_READ -> posText(Res.string.pos_admin_view_item_cost_prices_en, Res.string.pos_admin_view_item_cost_prices_ar)
        SecurityAction.INVENTORY_ADJUST -> posText(Res.string.pos_admin_adjust_stock_counts_en, Res.string.pos_admin_adjust_stock_counts_ar)
        SecurityAction.OPENING_INVENTORY_APPROVE -> posText(Res.string.pos_setup_approve_opening_stock_en, Res.string.pos_setup_approve_opening_stock_ar)
        SecurityAction.WAREHOUSE_CONFIGURE -> posText(Res.string.pos_admin_manage_stock_locations_en, Res.string.pos_admin_manage_stock_locations_ar)
        SecurityAction.SUPPLIER_ADMINISTRATION -> posText(Res.string.pos_w18_act_supplier_admin_en, Res.string.pos_w18_act_supplier_admin_ar)
        SecurityAction.PURCHASING_READ -> posText(Res.string.pos_admin_view_purchase_orders_en, Res.string.pos_admin_view_purchase_orders_ar)
        SecurityAction.PURCHASING_APPROVE -> posText(Res.string.pos_w18_act_purchasing_approve_en, Res.string.pos_w18_act_purchasing_approve_ar)
        SecurityAction.RETURN_CLAIM -> posText(Res.string.pos_admin_request_customer_returns_en, Res.string.pos_admin_request_customer_returns_ar)
        SecurityAction.RETURN_RECEIPT_LOOKUP -> posText(Res.string.pos_admin_look_up_sales_receipts_en, Res.string.pos_admin_look_up_sales_receipts_ar)
        SecurityAction.RETURN_ACCEPT -> posText(Res.string.pos_admin_approve_customer_returns_en, Res.string.pos_admin_approve_customer_returns_ar)
        SecurityAction.REFUND_RECORD -> posText(Res.string.pos_admin_issue_customer_refunds_en, Res.string.pos_admin_issue_customer_refunds_ar)
        SecurityAction.REFUND_RESOLVE -> posText(Res.string.pos_w18_act_refund_resolve_en, Res.string.pos_w18_act_refund_resolve_ar)
        SecurityAction.KITCHEN_TASK -> posText(Res.string.pos_w18_act_kitchen_task_en, Res.string.pos_w18_act_kitchen_task_ar)
        SecurityAction.DELIVERY_ASSIGNMENT -> posText(Res.string.pos_w18_act_delivery_assignment_en, Res.string.pos_w18_act_delivery_assignment_ar)
        SecurityAction.BRANCH_REPORT -> posText(Res.string.pos_w18_act_branch_report_en, Res.string.pos_w18_act_branch_report_ar)
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION -> posText(Res.string.pos_admin_manage_branch_employees_en, Res.string.pos_admin_manage_branch_employees_ar)
        SecurityAction.DEVICE_ADMINISTRATION -> posText(Res.string.pos_admin_manage_branch_devices_en, Res.string.pos_admin_manage_branch_devices_ar)
        SecurityAction.MASTER_LIFECYCLE -> posText(Res.string.pos_admin_control_master_service_en, Res.string.pos_admin_control_master_service_ar)
        SecurityAction.RECOVERY_COPY -> posText(Res.string.pos_w18_act_recovery_copy_en, Res.string.pos_w18_act_recovery_copy_ar)
        SecurityAction.RECOVERY_ACTIVATION -> posText(Res.string.pos_w18_act_recovery_activation_en, Res.string.pos_w18_act_recovery_activation_ar)
        SecurityAction.RECOVERY_RECONCILIATION -> posText(Res.string.pos_w18_act_recovery_reconciliation_en, Res.string.pos_w18_act_recovery_reconciliation_ar)
        SecurityAction.SUPPLIER_CASH_SETTLE -> posText(Res.string.pos_w18_act_supplier_cash_settle_en, Res.string.pos_w18_act_supplier_cash_settle_ar)
        SecurityAction.SUPPLIER_CASH_RESOLVE -> posText(Res.string.pos_w18_act_supplier_cash_resolve_en, Res.string.pos_w18_act_supplier_cash_resolve_ar)
        SecurityAction.BRANCH_ACTIVITY_ACTIVATE -> posText(Res.string.pos_w18_act_branch_activity_activate_en, Res.string.pos_w18_act_branch_activity_activate_ar)
        SecurityAction.FLOOR_CONFIGURE -> posText(Res.string.pos_w18_act_floor_configure_en, Res.string.pos_w18_act_floor_configure_ar)
        SecurityAction.FLOOR_READ -> posText(Res.string.pos_w18_act_floor_read_en, Res.string.pos_w18_act_floor_read_ar)
        SecurityAction.CUSTOMER_RECEIPT_RECORD -> posText(Res.string.pos_w18_act_customer_receipt_record_en, Res.string.pos_w18_act_customer_receipt_record_ar)
        SecurityAction.PURCHASING_DOCUMENT_CAPTURE -> posText(Res.string.pos_w18_act_purchasing_doc_capture_en, Res.string.pos_w18_act_purchasing_doc_capture_ar)
        SecurityAction.PURCHASING_DOCUMENT_ATTACH -> posText(Res.string.pos_w18_act_purchasing_doc_attach_en, Res.string.pos_w18_act_purchasing_doc_attach_ar)
        SecurityAction.PURCHASING_DOCUMENT_READ -> posText(Res.string.pos_w18_act_purchasing_doc_read_en, Res.string.pos_w18_act_purchasing_doc_read_ar)
        SecurityAction.PAYMENT_CLASSIFICATION_CORRECT -> posText(Res.string.pos_w18_act_payment_classification_en, Res.string.pos_w18_act_payment_classification_ar)
        SecurityAction.PURCHASING_INVOICE_CAPTURE -> posText(Res.string.pos_w18_act_purchasing_invoice_capture_en, Res.string.pos_w18_act_purchasing_invoice_capture_ar)
        SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE -> posText(Res.string.pos_w18_act_purchasing_invoice_match_en, Res.string.pos_w18_act_purchasing_invoice_match_ar)
        SecurityAction.SETUP_RESULT_DELIVERY_ACKNOWLEDGE -> posText(Res.string.pos_w18_act_setup_delivery_ack_en, Res.string.pos_w18_act_setup_delivery_ack_ar)
        SecurityAction.SETUP_RESULT_READ -> posText(Res.string.pos_w18_act_setup_result_read_en, Res.string.pos_w18_act_setup_result_read_ar)
        SecurityAction.SETUP_BUSINESS_GO_LIVE -> posText(Res.string.pos_w18_act_setup_go_live_en, Res.string.pos_w18_act_setup_go_live_ar)
        SecurityAction.SETUP_CONFIGURATION_SETTLE -> posText(Res.string.pos_w18_act_setup_config_settle_en, Res.string.pos_w18_act_setup_config_settle_ar)
        SecurityAction.SETUP_CATALOG_IMPORT_SETTLE -> posText(Res.string.pos_w18_act_setup_catalog_import_en, Res.string.pos_w18_act_setup_catalog_import_ar)
        SecurityAction.SETUP_OPENING_SETTLE -> posText(Res.string.pos_w18_act_setup_opening_settle_en, Res.string.pos_w18_act_setup_opening_settle_ar)
        SecurityAction.SETUP_CHECKPOINTS_READ -> posText(Res.string.pos_w18_act_setup_checkpoints_read_en, Res.string.pos_w18_act_setup_checkpoints_read_ar)
        SecurityAction.COMPANY_STRUCTURE -> posText(Res.string.pos_w18_act_company_structure_en, Res.string.pos_w18_act_company_structure_ar)
        SecurityAction.COMPANY_PEOPLE -> posText(Res.string.pos_w18_act_company_people_en, Res.string.pos_w18_act_company_people_ar)
        SecurityAction.COMPANY_CATALOG -> posText(Res.string.pos_w18_act_company_catalog_en, Res.string.pos_w18_act_company_catalog_ar)
        SecurityAction.COMPANY_POLICY -> posText(Res.string.pos_w18_act_company_policy_en, Res.string.pos_w18_act_company_policy_ar)
        SecurityAction.COMPANY_REPORT -> posText(Res.string.pos_w18_act_company_report_en, Res.string.pos_w18_act_company_report_ar)
        SecurityAction.DEVICE_STATUS -> posText(Res.string.pos_w18_act_device_status_en, Res.string.pos_w18_act_device_status_ar)
        SecurityAction.MASTER_COMMIT -> posText(Res.string.pos_w18_act_master_commit_en, Res.string.pos_w18_act_master_commit_ar)
        SecurityAction.CENTRAL_INGESTION -> posText(Res.string.pos_w18_act_central_ingestion_en, Res.string.pos_w18_act_central_ingestion_ar)
    }
    return when (verb) {
        PermissionVerb.APPROVE -> "$base (${posText(Res.string.pos_admin_approve_en, Res.string.pos_admin_approve_ar)})"
        PermissionVerb.ADMINISTER -> "$base (${posText(Res.string.pos_admin_admin_en, Res.string.pos_admin_admin_ar)})"
        PermissionVerb.EXPORT -> "$base (${posText(Res.string.pos_admin_export_en, Res.string.pos_admin_export_ar)})"
        PermissionVerb.REQUEST -> "$base (${posText(Res.string.pos_admin_request_en, Res.string.pos_admin_request_ar)})"
        PermissionVerb.PERFORM -> base
    }
}

@Composable
internal fun humanGrantEffectLabel(effect: GrantEffect): String = when (effect) {
    GrantEffect.ALLOW -> posText(Res.string.pos_admin_allow_en, Res.string.pos_admin_allow_ar)
    GrantEffect.DENY -> posText(Res.string.pos_admin_deny_en, Res.string.pos_admin_deny_ar)
}

@Composable
internal fun humanOwnerAccessLabel(access: OwnerAccess): String = when (access) {
    OwnerAccess.OWN_ONLY -> posText(Res.string.pos_admin_own_only_en, Res.string.pos_admin_own_only_ar)
    OwnerAccess.ANY_OWNER -> posText(Res.string.pos_admin_any_owner_en, Res.string.pos_admin_any_owner_ar)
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
private fun identityFixedDecimal(scaled: Long, scale: Int): String = formatFixedDecimal(scaled, scale)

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
