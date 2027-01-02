package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction

/**
 * 7 store-oriented categories for grouping all [SecurityAction]s across Employee Details,
 * Add Employee, Live Employee Permission Editor, and Role Template Editor.
 */
internal enum class PermissionCategory(val glyph: Glyph) {
    SALES_CHECKOUT(Glyph.BAG),
    CASH_SHIFTS(Glyph.WALLET),
    CATALOG_PRICING(Glyph.GRID),
    INVENTORY_PURCHASING(Glyph.BOX),
    RETURNS_REFUNDS(Glyph.REFRESH),
    KITCHEN_DINING(Glyph.ORDER),
    REPORTS_STAFF_SETTINGS(Glyph.SHIELD),
}

/**
 * Exhaustive mapping of every [SecurityAction] into one of the 7 store [PermissionCategory] buckets.
 * Deliberately omits `else` so any future [SecurityAction] triggers a compile-time error until categorized.
 */
internal fun permissionCategoryFor(action: SecurityAction): PermissionCategory = when (action) {
    SecurityAction.ORDER_CREATE,
    SecurityAction.ORDER_READ,
    SecurityAction.ORDER_EDIT,
    SecurityAction.ORDER_HANDOFF,
    SecurityAction.ORDER_REASSIGN,
    SecurityAction.DISCOUNT,
    SecurityAction.PRICE_OVERRIDE,
    SecurityAction.COLLECTION_BEGIN,
    SecurityAction.COLLECTION_ATTEST,
    SecurityAction.COLLECTION_RESOLVE,
    SecurityAction.COLLECTION_FINALIZE,
    SecurityAction.COLLECTION_FINALIZE_ZERO,
    SecurityAction.CUSTOMER_RECEIPT_RECORD,
    SecurityAction.PAYMENT_CLASSIFICATION_CORRECT,
    SecurityAction.OPERATION_RESULT_RECOVERY,
    SecurityAction.DELIVERY_ASSIGNMENT,
    -> PermissionCategory.SALES_CHECKOUT

    SecurityAction.CASH_READ,
    SecurityAction.CASH_OPEN,
    SecurityAction.CASH_MOVE,
    SecurityAction.CASH_TRANSFER,
    SecurityAction.CASH_RECEIVE,
    SecurityAction.CASH_CLOSE,
    SecurityAction.CASH_REVIEW,
    SecurityAction.CASH_CONFIGURE,
    SecurityAction.TENDER_CONFIGURE,
    SecurityAction.SUPPLIER_CASH_SETTLE,
    SecurityAction.SUPPLIER_CASH_RESOLVE,
    -> PermissionCategory.CASH_SHIFTS

    SecurityAction.CATALOG_READ,
    SecurityAction.CATALOG_ACTIVATE,
    SecurityAction.CATALOG_AUDIT_READ,
    SecurityAction.BRANCH_PRICE_EDIT,
    SecurityAction.BRANCH_ACTIVITY_ACTIVATE,
    SecurityAction.COMPANY_CATALOG,
    -> PermissionCategory.CATALOG_PRICING

    SecurityAction.INVENTORY_QUANTITY_READ,
    SecurityAction.INVENTORY_COST_READ,
    SecurityAction.INVENTORY_ADJUST,
    SecurityAction.OPENING_INVENTORY_APPROVE,
    SecurityAction.WAREHOUSE_CONFIGURE,
    SecurityAction.SUPPLIER_ADMINISTRATION,
    SecurityAction.PURCHASING_READ,
    SecurityAction.PURCHASING_APPROVE,
    SecurityAction.PURCHASING_DOCUMENT_CAPTURE,
    SecurityAction.PURCHASING_DOCUMENT_ATTACH,
    SecurityAction.PURCHASING_DOCUMENT_READ,
    SecurityAction.PURCHASING_INVOICE_CAPTURE,
    SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE,
    -> PermissionCategory.INVENTORY_PURCHASING

    SecurityAction.RETURN_CLAIM,
    SecurityAction.RETURN_ACCEPT,
    SecurityAction.RETURN_RECEIPT_LOOKUP,
    SecurityAction.REFUND_RECORD,
    SecurityAction.REFUND_RESOLVE,
    -> PermissionCategory.RETURNS_REFUNDS

    SecurityAction.KITCHEN_TASK,
    SecurityAction.FLOOR_CONFIGURE,
    SecurityAction.FLOOR_READ,
    -> PermissionCategory.KITCHEN_DINING

    SecurityAction.BRANCH_REPORT,
    SecurityAction.COMPANY_REPORT,
    SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
    SecurityAction.DEVICE_ADMINISTRATION,
    SecurityAction.DEVICE_STATUS,
    SecurityAction.MASTER_LIFECYCLE,
    SecurityAction.MASTER_COMMIT,
    SecurityAction.CENTRAL_INGESTION,
    SecurityAction.RECOVERY_COPY,
    SecurityAction.RECOVERY_ACTIVATION,
    SecurityAction.RECOVERY_RECONCILIATION,
    SecurityAction.COMPANY_STRUCTURE,
    SecurityAction.COMPANY_PEOPLE,
    SecurityAction.COMPANY_POLICY,
    SecurityAction.SETUP_RESULT_DELIVERY_ACKNOWLEDGE,
    SecurityAction.SETUP_RESULT_READ,
    SecurityAction.SETUP_BUSINESS_GO_LIVE,
    SecurityAction.SETUP_CONFIGURATION_SETTLE,
    SecurityAction.SETUP_CATALOG_IMPORT_SETTLE,
    SecurityAction.SETUP_OPENING_SETTLE,
    SecurityAction.SETUP_CHECKPOINTS_READ,
    -> PermissionCategory.REPORTS_STAFF_SETTINGS
}

/** Groups arbitrary items into non-empty [PermissionCategory] buckets in canonical display order. */
internal fun <T> groupItemsByPermissionCategory(
    items: List<T>,
    actionOf: (T) -> SecurityAction,
): List<Pair<PermissionCategory, List<T>>> {
    if (items.isEmpty()) return emptyList()
    val grouped = items.groupBy { permissionCategoryFor(actionOf(it)) }
    return PermissionCategory.entries.mapNotNull { category ->
        grouped[category]?.takeIf { it.isNotEmpty() }?.let { category to it }
    }
}

@Composable
internal fun permissionCategoryLabel(category: PermissionCategory): String = when (category) {
    PermissionCategory.SALES_CHECKOUT -> posText(
        Res.string.pos_w19_perm_cat_sales_en,
        Res.string.pos_w19_perm_cat_sales_ar,
    )
    PermissionCategory.CASH_SHIFTS -> posText(
        Res.string.pos_w19_adm_perm_cat_cash_drawer_en,
        Res.string.pos_w19_adm_perm_cat_cash_drawer_ar,
    )
    PermissionCategory.CATALOG_PRICING -> posText(
        Res.string.pos_w19_adm_perm_cat_catalog_pricing_en,
        Res.string.pos_w19_adm_perm_cat_catalog_pricing_ar,
    )
    PermissionCategory.INVENTORY_PURCHASING -> posText(
        Res.string.pos_w19_adm_perm_cat_inventory_purchasing_en,
        Res.string.pos_w19_adm_perm_cat_inventory_purchasing_ar,
    )
    PermissionCategory.RETURNS_REFUNDS -> posText(
        Res.string.pos_w19_adm_perm_cat_returns_refunds_en,
        Res.string.pos_w19_adm_perm_cat_returns_refunds_ar,
    )
    PermissionCategory.KITCHEN_DINING -> posText(
        Res.string.pos_w19_adm_perm_cat_kitchen_dining_en,
        Res.string.pos_w19_adm_perm_cat_kitchen_dining_ar,
    )
    PermissionCategory.REPORTS_STAFF_SETTINGS -> posText(
        Res.string.pos_w19_adm_perm_cat_reports_staff_settings_en,
        Res.string.pos_w19_adm_perm_cat_reports_staff_settings_ar,
    )
}

/**
 * Presentation-only localization for built-in starter role template display names while keeping
 * template IDs and custom store-entered names untouched.
 */
internal fun localizedRoleTemplateDisplayName(
    rawDisplayName: String,
    language: AppLanguage,
    fallback: String = "",
): String {
    val trimmed = rawDisplayName.trim()
    return when {
        trimmed.equals("Cashier", ignoreCase = true) -> posResolvedText(
            language,
            Res.string.pos_w19_adm_role_cashier_en,
            Res.string.pos_w19_adm_role_cashier_ar,
        )
        trimmed.equals("Cashier (Direct Returns)", ignoreCase = true) -> posResolvedText(
            language,
            Res.string.pos_w19_adm_role_cashier_direct_returns_en,
            Res.string.pos_w19_adm_role_cashier_direct_returns_ar,
        )
        trimmed.equals("Branch Manager", ignoreCase = true) -> posResolvedText(
            language,
            Res.string.pos_w19_adm_role_branch_manager_en,
            Res.string.pos_w19_adm_role_branch_manager_ar,
        )
        else -> sanitizeDisplayTitle(trimmed, fallback.ifBlank { trimmed })
    }
}

internal data class PermissionToggleItem<T>(
    val id: Any,
    val action: SecurityAction,
    val verb: PermissionVerb,
    val checked: Boolean,
    val enabled: Boolean = true,
    val badge: String? = null,
    val payload: T,
)

/**
 * Read-only categorized summary of an employee's activated [PermissionGrant]s.
 * Replaces 40-item vertical dumps with collapsible category cards, localized active-count pills
 * (`"٥ / ٧"` / `"5 / 7"`), and a responsive 2-column grid of human-readable permission tiles on wide screens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupedPermissionsSummary(
    grants: List<PermissionGrant>,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val groups = remember(grants) {
        groupItemsByPermissionCategory(grants) { it.permission.action }
    }
    var expandedCategories by remember(grants) {
        val defaultOpen = if (groups.size <= 2) {
            groups.map { it.first }.toSet()
        } else {
            groups.take(1).map { it.first }.toSet()
        }
        mutableStateOf(defaultOpen)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        groups.forEach { (category, categoryGrants) ->
            key(category) {
                val expanded = category in expandedCategories
                val activeCount = categoryGrants.count { it.effect == GrantEffect.ALLOW }
                val totalCount = categoryGrants.size
                val countPillText = posText(
                    Res.string.pos_w19_adm_perm_count_of_en,
                    Res.string.pos_w19_adm_perm_count_of_ar,
                    language.digits(activeCount.toString()),
                    language.digits(totalCount.toString()),
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radius.lg),
                    color = tokens.surface.sunken,
                    border = BorderStroke(1.dp, tokens.border.subtle),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(tokens.radius.md))
                                .clickable {
                                    expandedCategories = if (expanded) {
                                        expandedCategories - category
                                    } else {
                                        expandedCategories + category
                                    }
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                modifier = Modifier.size(32.dp),
                                shape = CircleShape,
                                color = tokens.brand.container,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    PosIcon(
                                        glyph = category.glyph,
                                        tint = tokens.brand.action,
                                        size = 16.dp,
                                    )
                                }
                            }
                            Text(
                                text = permissionCategoryLabel(category),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(text = countPillText, info = true)
                            PosIcon(
                                glyph = Glyph.CHEVRON_DOWN,
                                tint = Muted,
                                size = 18.dp,
                                modifier = Modifier.rotate(if (expanded) 180f else 0f),
                            )
                        }

                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(),
                            exit = shrinkVertically(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HorizontalDivider(color = tokens.border.subtle)
                                PosResponsiveGrid(
                                    items = categoryGrants,
                                    minItemWidth = 280.dp,
                                    minColumns = 1,
                                    maxColumns = 2,
                                    horizontalSpacing = 8.dp,
                                    verticalSpacing = 8.dp,
                                ) { grant ->
                                    CompactPermissionSummaryTile(grant = grant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactPermissionSummaryTile(grant: PermissionGrant) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val actionTitle = humanSecurityActionLabel(grant.permission.action, grant.permission.verb)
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
    val actionCodeLabel = posText(Res.string.pos_setup_action_code_en, Res.string.pos_setup_action_code_ar)
    val verbLabel = posText(Res.string.pos_setup_verb_en, Res.string.pos_setup_verb_ar)
    val effectLabel = posText(Res.string.pos_setup_effect_en, Res.string.pos_setup_effect_ar)
    val ownerLabel = posText(Res.string.pos_setup_owner_access_en, Res.string.pos_setup_owner_access_ar)
    val orgScopeLabel = posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar)
    val compScopeLabel = posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar)
    val branchScopeLabel = posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar)
    val subjectLabel = posText(Res.string.pos_workflow_named_subject_en, Res.string.pos_workflow_named_subject_ar)
    val targetsLabel = posText(Res.string.pos_workflow_exact_target_ids_en, Res.string.pos_workflow_exact_target_ids_ar)
    val technicalEntries = remember(
        grant,
        sortedTargetIds,
        actionCodeLabel,
        verbLabel,
        effectLabel,
        ownerLabel,
        orgScopeLabel,
        compScopeLabel,
        branchScopeLabel,
        subjectLabel,
        targetsLabel,
    ) {
        buildList {
            add(PosTechnicalDetailEntry(actionCodeLabel, grant.permission.action.name))
            add(PosTechnicalDetailEntry(verbLabel, grant.permission.verb.name))
            add(PosTechnicalDetailEntry(effectLabel, grant.effect.name))
            add(PosTechnicalDetailEntry(ownerLabel, grant.ownerAccess.name))
            add(PosTechnicalDetailEntry(orgScopeLabel, grant.scope.organizationId.value))
            add(PosTechnicalDetailEntry(compScopeLabel, grant.scope.companyId.value))
            (grant.scope as? BranchScope)?.let { branch ->
                add(PosTechnicalDetailEntry(branchScopeLabel, branch.branchId.value))
            }
            grant.namedSubjectId?.let { subject ->
                add(PosTechnicalDetailEntry(subjectLabel, subject.value))
            }
            if (!sortedTargetIds.isNullOrBlank()) {
                add(PosTechnicalDetailEntry(targetsLabel, sortedTargetIds))
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.radius.md),
        color = tokens.surface.card,
        border = BorderStroke(1.dp, tokens.border.subtle),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = actionTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (grant.effect == GrantEffect.DENY) {
                        StatusPill(text = effectText, error = true)
                    }
                    StatusPill(text = ownerText, info = true)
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
            )
        }
    }
}

/**
 * Interactive categorized permission switch grid.
 * Renders collapsible category cards with active/total count pills, per-category All/None quick
 * toggles, optional live search bar, and a responsive 2-column switch grid on `>= 680.dp`.
 */
@Composable
internal fun <T> GroupedPermissionsToggleGrid(
    items: List<PermissionToggleItem<T>>,
    enabled: Boolean,
    onToggle: (T, Boolean) -> Unit,
    onToggleCategory: ((List<T>, Boolean) -> Unit)? = null,
    showSearch: Boolean = false,
    initiallyExpandAll: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    var searchQuery by remember { mutableStateOf("") }

    // Resolve localized human labels once per item so search works cleanly in both English & Arabic.
    val labeledItems = items.map { item ->
        item to humanSecurityActionLabel(item.action, item.verb)
    }
    val trimmedQuery = searchQuery.trim()
    val filtered = remember(labeledItems, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            labeledItems
        } else {
            labeledItems.filter { (_, label) -> label.contains(trimmedQuery, ignoreCase = true) }
        }
    }
    val groups = remember(filtered) {
        groupItemsByPermissionCategory(filtered) { it.first.action }
    }
    var expandedCategories by remember(initiallyExpandAll) {
        val initial = if (initiallyExpandAll || groups.size <= 2) {
            groups.map { it.first }.toSet()
        } else {
            groups.take(1).map { it.first }.toSet()
        }
        mutableStateOf(initial)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { if (it.length <= 64) searchQuery = it },
                singleLine = true,
                enabled = enabled,
                placeholder = {
                    Text(
                        posText(
                            Res.string.pos_w19_adm_perm_search_placeholder_en,
                            Res.string.pos_w19_adm_perm_search_placeholder_ar,
                        ),
                    )
                },
                leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted, size = 18.dp) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.touchTarget(),
                        ) {
                            PosIcon(
                                Glyph.CLOSE,
                                description = posText(Res.string.pos_w12_b6_adm_clear_search_en, Res.string.pos_w12_b6_adm_clear_search_ar),
                                tint = Muted,
                                size = 18.dp,
                            )
                        }
                    }
                } else {
                    null
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (groups.isEmpty() && trimmedQuery.isNotEmpty()) {
            Text(
                text = posText(
                    Res.string.pos_w19_adm_perm_no_matches_en,
                    Res.string.pos_w19_adm_perm_no_matches_ar,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }

        groups.forEach { (category, categoryEntries) ->
            key(category) {
                val expanded = trimmedQuery.isNotEmpty() || category in expandedCategories
                val activeCount = categoryEntries.count { it.first.checked }
                val totalCount = categoryEntries.size
                val allChecked = activeCount == totalCount && totalCount > 0
                val countPillText = posText(
                    Res.string.pos_w19_adm_perm_count_of_en,
                    Res.string.pos_w19_adm_perm_count_of_ar,
                    language.digits(activeCount.toString()),
                    language.digits(totalCount.toString()),
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radius.lg),
                    color = tokens.surface.sunken,
                    border = BorderStroke(1.dp, tokens.border.subtle),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(tokens.radius.md))
                                    .clickable {
                                        expandedCategories = if (category in expandedCategories) {
                                            expandedCategories - category
                                        } else {
                                            expandedCategories + category
                                        }
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    modifier = Modifier.size(30.dp),
                                    shape = CircleShape,
                                    color = if (activeCount > 0) tokens.brand.container else tokens.surface.card,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        PosIcon(
                                            glyph = category.glyph,
                                            tint = if (activeCount > 0) tokens.brand.action else Muted,
                                            size = 15.dp,
                                        )
                                    }
                                }
                                Text(
                                    text = permissionCategoryLabel(category),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusPill(text = countPillText, info = activeCount > 0)
                            }
                            if (onToggleCategory != null) {
                                TextButton(
                                    onClick = {
                                        onToggleCategory(categoryEntries.map { it.first.payload }, !allChecked)
                                    },
                                    enabled = enabled,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = if (allChecked) {
                                            posText(Res.string.pos_w19_perm_clear_all_en, Res.string.pos_w19_perm_clear_all_ar)
                                        } else {
                                            posText(Res.string.pos_w19_perm_select_all_en, Res.string.pos_w19_perm_select_all_ar)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    expandedCategories = if (category in expandedCategories) {
                                        expandedCategories - category
                                    } else {
                                        expandedCategories + category
                                    }
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                PosIcon(
                                    glyph = Glyph.CHEVRON_DOWN,
                                    tint = Muted,
                                    size = 18.dp,
                                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(),
                            exit = shrinkVertically(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HorizontalDivider(color = tokens.border.subtle)
                                PosResponsiveGrid(
                                    items = categoryEntries,
                                    minItemWidth = 310.dp,
                                    minColumns = 1,
                                    maxColumns = 2,
                                    horizontalSpacing = 8.dp,
                                    verticalSpacing = 8.dp,
                                ) { (item, label) ->
                                    val rowEnabled = enabled && item.enabled
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(tokens.radius.md),
                                        color = tokens.surface.card,
                                        border = BorderStroke(
                                            1.dp,
                                            if (item.checked) tokens.brand.containerBorder else tokens.border.subtle,
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(tokens.radius.md))
                                                .touchTarget()
                                                .toggleable(
                                                    value = item.checked,
                                                    enabled = rowEnabled,
                                                    role = Role.Switch,
                                                    onValueChange = { next -> onToggle(item.payload, next) },
                                                )
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Switch(
                                                checked = item.checked,
                                                onCheckedChange = null,
                                                enabled = rowEnabled,
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = TextPrimary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                item.badge?.let { badge ->
                                                    Text(
                                                        text = badge,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Muted,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Categorized action selector with live search used inside the Role Template Editor modal,
 * replacing the flat 50-chip wall with 7 clean collapsible categories and [PosChipGroup]s.
 */
@Composable
internal fun GroupedActionChipPicker(
    actions: List<SecurityAction>,
    selectedAction: SecurityAction,
    enabled: Boolean,
    onSelect: (SecurityAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    var searchQuery by remember { mutableStateOf("") }
    var expandedCategories by remember(selectedAction) {
        mutableStateOf(setOf(permissionCategoryFor(selectedAction)))
    }

    val labeledActions = actions.map { action ->
        action to humanSecurityActionLabel(action, PermissionVerb.PERFORM)
    }
    val trimmedQuery = searchQuery.trim()
    val filtered = remember(labeledActions, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            labeledActions
        } else {
            labeledActions.filter { (_, label) -> label.contains(trimmedQuery, ignoreCase = true) }
        }
    }
    val groups = remember(filtered) {
        groupItemsByPermissionCategory(filtered) { it.first }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { if (it.length <= 64) searchQuery = it },
            singleLine = true,
            enabled = enabled,
            placeholder = {
                Text(
                    posText(
                        Res.string.pos_w19_adm_perm_search_placeholder_en,
                        Res.string.pos_w19_adm_perm_search_placeholder_ar,
                    ),
                )
            },
            leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted, size = 18.dp) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(
                            Glyph.CLOSE,
                            description = posText(Res.string.pos_w12_b6_adm_clear_search_en, Res.string.pos_w12_b6_adm_clear_search_ar),
                            tint = Muted,
                            size = 18.dp,
                        )
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        if (groups.isEmpty() && trimmedQuery.isNotEmpty()) {
            Text(
                text = posText(
                    Res.string.pos_w19_adm_perm_no_matches_en,
                    Res.string.pos_w19_adm_perm_no_matches_ar,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }

        groups.forEach { (category, entries) ->
            key(category) {
                val containsSelected = entries.any { it.first == selectedAction }
                val expanded = trimmedQuery.isNotEmpty() || category in expandedCategories
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radius.lg),
                    color = tokens.surface.sunken,
                    border = BorderStroke(
                        1.dp,
                        if (containsSelected) tokens.brand.containerBorder else tokens.border.subtle,
                    ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(tokens.radius.md))
                                .clickable {
                                    expandedCategories = if (category in expandedCategories) {
                                        expandedCategories - category
                                    } else {
                                        expandedCategories + category
                                    }
                                }
                                .padding(vertical = 2.dp, horizontal = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PosIcon(
                                glyph = category.glyph,
                                tint = if (containsSelected) tokens.brand.action else Muted,
                                size = 16.dp,
                            )
                            Text(
                                text = permissionCategoryLabel(category),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = language.digits(entries.size.toString()),
                                info = containsSelected,
                            )
                            PosIcon(
                                glyph = Glyph.CHEVRON_DOWN,
                                tint = Muted,
                                size = 18.dp,
                                modifier = Modifier.rotate(if (expanded) 180f else 0f),
                            )
                        }
                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(),
                            exit = shrinkVertically(),
                        ) {
                            PosChipGroup(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                                entries.forEach { (action, label) ->
                                    PosChip(
                                        selected = selectedAction == action,
                                        enabled = enabled,
                                        onClick = { onSelect(action) },
                                        label = label,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
