package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationController
import com.ukkera.pos.app.LocalAdministrationWorkspace
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.BranchRoleGrantTemplateV1
import com.ukkera.pos.security.BranchRolePolicyComposerV1
import com.ukkera.pos.security.BranchRoleTemplateDefaultsV1
import com.ukkera.pos.security.BranchRoleTemplateV1
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountAdministrationDetail
import com.ukkera.pos.security.LocalAdministrationView
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.RequiredLimits
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import com.ukkera.pos.app.resources.*

private val LOCAL_ROLE_ACTIONS = SecurityAction.entries.filter(BranchRolePolicyComposerV1::isLocalRealmAction)
private val TARGET_BOUND_ROLE_ACTIONS = setOf(
    SecurityAction.KITCHEN_TASK,
    SecurityAction.RECOVERY_ACTIVATION,
    SecurityAction.RECOVERY_RECONCILIATION,
)

/**
 * Branch-Manager-customizable role templates section (#730 / #715).
 *
 * Roles are editable permission templates only — never static authority boundaries. Every template
 * save/archive is authorized on the Master via `LOCAL_ACCOUNT_ADMINISTRATION / ADMINISTER`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalRoleTemplatesSection(
    controller: LocalAdministrationController,
    state: LocalAdministrationWorkspace,
    token: NavigationToken,
) {
    val language = LocalAppLanguage.current
    val branchCurrency = controller.branchCurrency
    val ws = state.roleTemplates
    val enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput
    var editingExisting by remember { mutableStateOf<BranchRoleTemplateV1?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var draftId by remember { mutableStateOf(DomainId.random()) }
    var draftName by remember { mutableStateOf("") }
    var draftSessions by remember { mutableIntStateOf(1) }
    var draftApprovalMs by remember { mutableLongStateOf(60_000L) }
    var draftGrants by remember { mutableStateOf<List<BranchRoleGrantTemplateV1>>(emptyList()) }
    var draftValidationError by remember { mutableStateOf<String?>(null) }
    var lastSavedTemplateName by remember { mutableStateOf<String?>(null) }
    var pendingSaveTemplateId by remember { mutableStateOf<DomainId?>(null) }

    LaunchedEffect(ws.lastSavedTemplateId, state.working, ws.problem, ws.rejectedCode) {
        val awaiting = pendingSaveTemplateId
        if (awaiting != null && !state.working) {
            if (ws.lastSavedTemplateId == awaiting && ws.problem == null && ws.rejectedCode == null) {
                editorOpen = false
                pendingSaveTemplateId = null
            } else if (ws.problem != null || ws.rejectedCode != null) {
                // Keep editor open so the manager does not lose edits on rejection/offline.
                pendingSaveTemplateId = null
            }
        }
    }

    // Inline grant-adder fields
    var selectedAction by remember { mutableStateOf(SecurityAction.ORDER_CREATE) }
    var selectedVerb by remember { mutableStateOf(PermissionVerb.PERFORM) }
    var selectedEffect by remember { mutableStateOf(GrantEffect.ALLOW) }
    var selectedOwnerAccess by remember { mutableStateOf(OwnerAccess.OWN_ONLY) }
    var selectedCurrency by remember(branchCurrency) { mutableStateOf(branchCurrency) }
    var useNoCeiling by remember { mutableStateOf(false) }
    var maxAmountMajorText by remember(branchCurrency) {
        mutableStateOf(minorUnitsToMajor(500_000L, branchCurrency.fractionDigits))
    }
    var maxPercentText by remember { mutableStateOf(basisPointsToPercent(2500)) }
    var targetIdsText by remember { mutableStateOf("") }

    fun openEditorFrom(template: BranchRoleTemplateV1?, existing: Boolean) {
        editingExisting = if (existing) template else null
        draftId = template?.templateId ?: DomainId.random()
        draftName = template?.displayName.orEmpty()
        draftSessions = (template?.maximumConcurrentSessions ?: 1).coerceIn(1, 16)
        draftApprovalMs = template?.approvalValidityMillis ?: 60_000L
        draftGrants = template?.grants.orEmpty()
        val resolvedCurrency = template?.grants
            ?.firstNotNullOfOrNull { it.maximumAmountCurrency ?: it.noMonetaryCeilingCurrency }
            ?: branchCurrency
        selectedCurrency = resolvedCurrency
        maxAmountMajorText = minorUnitsToMajor(500_000L, resolvedCurrency.fractionDigits)
        targetIdsText = ""
        draftValidationError = null
        pendingSaveTemplateId = null
        editorOpen = true
    }

    PosCard {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PosPrimaryButton(
                text = posText(Res.string.pos_admin_new_custom_template_en, Res.string.pos_admin_new_custom_template_ar),
                glyph = Glyph.PLUS,
                onClick = { openEditorFrom(null, existing = false) },
                enabled = enabled,
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_start_from_cashier_en, Res.string.pos_admin_start_from_cashier_ar),
                onClick = { openEditorFrom(BranchRoleTemplateDefaultsV1.cashierTemplate(DomainId.random(), currency = selectedCurrency), existing = false) },
                enabled = enabled,
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_start_from_manager_en, Res.string.pos_admin_start_from_manager_ar),
                onClick = { openEditorFrom(BranchRoleTemplateDefaultsV1.branchManagerTemplate(DomainId.random(), currency = selectedCurrency), existing = false) },
                enabled = enabled,
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_refresh_templates_en, Res.string.pos_admin_refresh_templates_ar),
                onClick = { controller.refreshRoleTemplates(token, ws.includeArchived) },
                enabled = enabled,
                glyph = Glyph.REFRESH,
            )
            PosSecondaryButton(
                text = if (ws.includeArchived) posText(Res.string.pos_admin_hide_archived_en, Res.string.pos_admin_hide_archived_ar)
                else posText(Res.string.pos_admin_show_archived_en, Res.string.pos_admin_show_archived_ar),
                onClick = { controller.refreshRoleTemplates(token, !ws.includeArchived) },
                enabled = enabled,
            )
        }

        PosFixedProgressSlot(visible = state.working)
        ws.problem?.let {
            Notice(
                localProblem(it),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-ADM-023", screen = "role.template.editor.section")
        }
        ws.rejectedCode?.let { code ->
            Notice(
                roleRejectionMessage(code),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-ADM-022", screen = "role.template.editor.section")
        }
        ws.lastSavedTemplateId?.let { savedId ->
            val savedName = ws.templates.firstOrNull { it.templateId == savedId }?.displayName
                ?: lastSavedTemplateName
                ?: posText(Res.string.pos_admin_role_templates_en, Res.string.pos_admin_role_templates_ar)
            Notice(
                posText(
                    Res.string.pos_w12_b6_adm_saved_template_named_en,
                    Res.string.pos_w12_b6_adm_saved_template_named_ar,
                    savedName,
                ),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (ws.loaded && ws.templates.isEmpty()) {
            PosEmptyState(
                glyph = Glyph.SHIELD,
                title = posText(Res.string.pos_admin_no_role_templates_saved_yet_en, Res.string.pos_admin_no_role_templates_saved_yet_ar),
                subtitle = posText(Res.string.pos_admin_start_from_cashier_or_manager_starte_en, Res.string.pos_admin_start_from_cashier_or_manager_starte_ar),
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 680.dp) 2 else 1
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ws.templates.chunked(columns).forEach { rowTemplates ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowTemplates.forEach { template ->
                            key(template.templateId.value) {
                                PosCard(
                                    modifier = Modifier.weight(1f),
                                    subtle = true,
                                    padding = PaddingValues(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PosIcon(
                                            glyph = Glyph.SHIELD,
                                            tint = LocalUkkeraTokens.current.brand.action,
                                            size = 18.dp,
                                        )
                                        Text(
                                            template.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (template.archived) {
                                            StatusPill(
                                                text = posText(Res.string.pos_admin_archived_en, Res.string.pos_admin_archived_ar),
                                                caution = true,
                                            )
                                        }
                                    }
                                    Text(
                                        posText(
                                            Res.string.pos_admin_grants_max_sessions_approval_s_en,
                                            Res.string.pos_admin_grants_max_sessions_approval_s_ar,
                                            template.grants.size,
                                            template.maximumConcurrentSessions,
                                            template.approvalValidityMillis / 1000,
                                            BilingualRtlFormatting.isolateCode(template.grants.size.toString()),
                                            BilingualRtlFormatting.isolateCode(template.maximumConcurrentSessions.toString()),
                                            BilingualRtlFormatting.isolateCode((template.approvalValidityMillis / 1000).toString()),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                    ExpandableDetailsSection(
                                        title = posText(
                                            Res.string.pos_w17_adm_role_grants_details_en,
                                            Res.string.pos_w17_adm_role_grants_details_ar,
                                            language.digits(template.grants.size.toString()),
                                        ),
                                        subtitle = posText(
                                            Res.string.pos_w17_adm_role_grants_details_sub_en,
                                            Res.string.pos_w17_adm_role_grants_details_sub_ar,
                                        ),
                                        initiallyExpanded = false,
                                    ) {
                                        template.grants.forEach { grant ->
                                            val permLabel = humanRolePermissionLabel(grant.action, grant.verb)
                                            Text(
                                                text = "${effectLabel(grant.effect)} · $permLabel (${ownerAccessLabel(grant.ownerAccess)})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextPrimary,
                                            )
                                        }
                                    }
                                    if (!template.archived) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            PosSecondaryButton(
                                                text = posText(Res.string.pos_admin_edit_template_en, Res.string.pos_admin_edit_template_ar),
                                                onClick = { openEditorFrom(template, existing = true) },
                                                enabled = enabled,
                                                glyph = Glyph.EDIT,
                                            )
                                            PosSecondaryButton(
                                                text = posText(Res.string.pos_admin_archive_en, Res.string.pos_admin_archive_ar),
                                                onClick = { controller.archiveRoleTemplate(token, template.templateId, template.revision) },
                                                enabled = enabled,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (columns == 2 && rowTemplates.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (editorOpen) {
            PosCard(padding = PaddingValues(16.dp)) {
                CardHeading(
                    title = if (editingExisting != null) {
                        posText(Res.string.pos_admin_edit_role_template_en, Res.string.pos_admin_edit_role_template_ar)
                    } else {
                        posText(Res.string.pos_admin_new_role_template_en, Res.string.pos_admin_new_role_template_ar)
                    },
                )
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { if (it.length <= 128) draftName = it },
                    singleLine = true,
                    enabled = enabled,
                    label = { Text(posText(Res.string.pos_admin_template_name_en, Res.string.pos_admin_template_name_ar)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                PosQuantityStepper(
                    value = draftSessions,
                    onValueChange = { draftSessions = it },
                    label = posText(Res.string.pos_w12_b6_adm_max_sessions_label_en, Res.string.pos_w12_b6_adm_max_sessions_label_ar),
                    min = 1,
                    max = 16,
                    quickPresets = listOf(1, 2, 4, 8),
                    enabled = enabled,
                )
                PosDurationPickerField(
                    millis = draftApprovalMs,
                    onValueChange = { if (it != null) draftApprovalMs = it },
                    label = posText(Res.string.pos_w12_b6_adm_approval_validity_label_en, Res.string.pos_w12_b6_adm_approval_validity_label_ar),
                    presetsMillis = listOf(30_000L, 60_000L, 120_000L, 300_000L, 900_000L),
                    enabled = enabled,
                )

                HorizontalDivider(color = Outline)
                Text(
                    posText(Res.string.pos_admin_add_or_replace_permission_grant_en, Res.string.pos_admin_add_or_replace_permission_grant_ar),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )

                // Group 1: Action
                PosCard(subtle = true, padding = PaddingValues(12.dp)) {
                    Text(posText(Res.string.pos_admin_action_en, Res.string.pos_admin_action_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LOCAL_ROLE_ACTIONS.forEach { action ->
                            PosChip(
                                selected = selectedAction == action,
                                enabled = enabled,
                                onClick = { selectedAction = action },
                                label = humanRolePermissionLabel(action, PermissionVerb.PERFORM),
                            )
                        }
                    }

                    HorizontalDivider(color = Outline)
                    Text(posText(Res.string.pos_admin_verb_effect_ownership_scope_en, Res.string.pos_admin_verb_effect_ownership_scope_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PermissionVerb.entries.forEach { verb ->
                            PosChip(
                                selected = selectedVerb == verb,
                                enabled = enabled,
                                onClick = { selectedVerb = verb },
                                label = verbLabel(verb),
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GrantEffect.entries.forEach { effect ->
                            PosChip(
                                selected = selectedEffect == effect,
                                enabled = enabled,
                                onClick = { selectedEffect = effect },
                                label = effectLabel(effect),
                            )
                        }
                        OwnerAccess.entries.forEach { access ->
                            PosChip(
                                selected = selectedOwnerAccess == access,
                                enabled = enabled,
                                onClick = { selectedOwnerAccess = access },
                                label = ownerAccessLabel(access),
                            )
                        }
                    }

                    val limits = selectedAction.requiredLimits
                    if (selectedEffect == GrantEffect.ALLOW && limits != RequiredLimits.NONE) {
                        HorizontalDivider(color = Outline)
                        val currencyOptions = remember(language) { currencyDropdownOptions(language) }
                        PosDropdownField(
                            selected = selectedCurrency,
                            options = currencyOptions,
                            onSelect = { nextCurrency ->
                                val prevMinor = majorToMinorUnits(maxAmountMajorText, selectedCurrency.fractionDigits)
                                selectedCurrency = nextCurrency
                                if (prevMinor != null) {
                                    maxAmountMajorText = minorUnitsToMajor(prevMinor, nextCurrency.fractionDigits)
                                }
                            },
                            label = posText(Res.string.pos_r2_currency_store_currency_en, Res.string.pos_r2_currency_store_currency_ar),
                            enabled = enabled,
                        )
                        val roleNoCeilingLabel = if (selectedCurrency == Currency.EGP) {
                            posText(Res.string.pos_admin_explicit_no_monetary_ceiling_egp_en, Res.string.pos_admin_explicit_no_monetary_ceiling_egp_ar)
                        } else {
                            posText(Res.string.pos_r2_currency_role_no_ceiling_en, Res.string.pos_r2_currency_role_no_ceiling_ar, language.currencyLabel(selectedCurrency))
                        }
                        RoleCheckRow(
                            label = roleNoCeilingLabel,
                            checked = useNoCeiling,
                            enabled = enabled,
                        ) { useNoCeiling = it }
                        if (!useNoCeiling) {
                            PosMoneyField(
                                value = maxAmountMajorText,
                                onValueChange = { maxAmountMajorText = it },
                                label = posText(Res.string.pos_w12_b6_adm_max_amount_label_en, Res.string.pos_w12_b6_adm_max_amount_label_ar),
                                currency = selectedCurrency,
                                enabled = enabled,
                            )
                        }
                        if (limits == RequiredLimits.AMOUNT_AND_PERCENTAGE) {
                            PosPercentField(
                                value = maxPercentText,
                                onValueChange = { maxPercentText = it },
                                label = posText(Res.string.pos_w12_b6_adm_max_percent_label_en, Res.string.pos_w12_b6_adm_max_percent_label_ar),
                                enabled = enabled,
                            )
                        }
                    }

                    val requiresTargetIds = selectedEffect == GrantEffect.ALLOW && selectedAction in TARGET_BOUND_ROLE_ACTIONS
                    if (requiresTargetIds) {
                        HorizontalDivider(color = Outline)
                        OutlinedTextField(
                            value = targetIdsText,
                            onValueChange = { if (it.length <= 2_500) targetIdsText = it },
                            enabled = enabled,
                            minLines = 2,
                            maxLines = 4,
                            label = {
                                Text(
                                    posText(
                                        Res.string.pos_admin_target_ids_required_label_en,
                                        Res.string.pos_admin_target_ids_required_label_ar,
                                    ),
                                )
                            },
                            supportingText = {
                                Text(
                                    posText(
                                        Res.string.pos_admin_target_ids_required_hint_en,
                                        Res.string.pos_admin_target_ids_required_hint_ar,
                                    ),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            try {
                                val needsAmount = selectedEffect == GrantEffect.ALLOW && limits != RequiredLimits.NONE
                                val needsPct = selectedEffect == GrantEffect.ALLOW && limits == RequiredLimits.AMOUNT_AND_PERCENTAGE
                                val amountMinor = if (needsAmount && !useNoCeiling) {
                                    majorToMinorUnits(maxAmountMajorText, selectedCurrency.fractionDigits)
                                } else {
                                    null
                                }
                                val pctBps = if (needsPct) percentToBasisPoints(maxPercentText) else null
                                val parsedTargetIds: Set<DomainId>? = if (requiresTargetIds) {
                                    val rawTokens = targetIdsText
                                        .split(',', '\n', '\r', ';', ' ')
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                    require(rawTokens.size in 1..64) { "Target-bound action requires 1..64 valid UUIDs" }
                                    rawTokens.map(::DomainId).toSet()
                                } else {
                                    null
                                }
                                val grant = BranchRoleGrantTemplateV1(
                                    action = selectedAction,
                                    verb = selectedVerb,
                                    effect = selectedEffect,
                                    ownerAccess = selectedOwnerAccess,
                                    maximumAmountCurrency = if (amountMinor != null) selectedCurrency else null,
                                    maximumAmountMinor = amountMinor,
                                    noMonetaryCeilingCurrency = if (needsAmount && useNoCeiling) selectedCurrency else null,
                                    maximumPercentageBasisPoints = pctBps,
                                    targetIds = parsedTargetIds,
                                )
                                draftGrants = draftGrants.filterNot { it.action == grant.action && it.verb == grant.verb } + grant
                                targetIdsText = ""
                                draftValidationError = null
                            } catch (error: IllegalArgumentException) {
                                PosDiag.warn(
                                    component = "RoleTemplateEditor",
                                    event = "invalid_grant",
                                    message = error.message ?: "Invalid grant configuration",
                                    error = error,
                                )
                                draftValidationError = posResolvedText(
                                    language,
                                    Res.string.pos_admin_invalid_grant_configuration_en,
                                    Res.string.pos_admin_invalid_grant_configuration_ar,
                                )
                            }
                        },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) { Text(posText(Res.string.pos_admin_add_update_grant_en, Res.string.pos_admin_add_update_grant_ar)) }
                }

                ExpandableDetailsSection(
                    title = posText(
                        Res.string.pos_w17_adm_role_grants_details_en,
                        Res.string.pos_w17_adm_role_grants_details_ar,
                        language.digits(draftGrants.size.toString()),
                    ),
                    subtitle = posText(
                        Res.string.pos_w17_adm_role_grants_details_sub_en,
                        Res.string.pos_w17_adm_role_grants_details_sub_ar,
                    ),
                    initiallyExpanded = false,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        draftGrants.forEach { grant ->
                            key(grant.action, grant.verb) {
                                PosCard(subtle = true, padding = PaddingValues(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val ceilingLabel = when {
                                            grant.noMonetaryCeilingCurrency != null -> posText(Res.string.pos_admin_no_ceiling_en, Res.string.pos_admin_no_ceiling_ar, grant.noMonetaryCeilingCurrency, BilingualRtlFormatting.isolateCode(grant.noMonetaryCeilingCurrency.toString()))
                                            grant.maximumAmountMinor != null && grant.maximumAmountCurrency != null ->
                                                formatMoneyGrouped(Money(grant.maximumAmountCurrency!!, grant.maximumAmountMinor!!), language)
                                            else -> "—"
                                        }
                                        val pctLabel = grant.maximumPercentageBasisPoints?.let {
                                            " · ${BilingualRtlFormatting.isolateCode("${basisPointsToPercent(it)}%")}"
                                        }.orEmpty()
                                        val permLabel = humanRolePermissionLabel(grant.action, grant.verb)
                                        Text(
                                            "${effectLabel(grant.effect)} · $permLabel (${ownerAccessLabel(grant.ownerAccess)}) · $ceilingLabel$pctLabel",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_setup_remove_en, Res.string.pos_setup_remove_ar),
                                            onClick = { draftGrants = draftGrants.filterNot { it.action == grant.action && it.verb == grant.verb } },
                                            enabled = enabled,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                draftValidationError?.let {
                    Notice(
                        it,
                        caution = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-ADM-021", screen = "role.template.editor.section")
                }

                val invalidSessionsText = posText(Res.string.pos_admin_max_sessions_must_be_between_1_and_1_en, Res.string.pos_admin_max_sessions_must_be_between_1_and_1_ar)
                val invalidApprovalText = posText(Res.string.pos_admin_approval_validity_must_be_between_1_en, Res.string.pos_admin_approval_validity_must_be_between_1_ar)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = if (editingExisting != null) {
                            posText(Res.string.pos_admin_save_template_update_en, Res.string.pos_admin_save_template_update_ar)
                        } else {
                            posText(Res.string.pos_admin_create_role_template_en, Res.string.pos_admin_create_role_template_ar)
                        },
                        glyph = Glyph.CHECK,
                        onClick = {
                            val existing = editingExisting
                            val nextRevision = existing?.revision?.next() ?: Revision(1)
                            val sessions = draftSessions
                            if (sessions !in 1..16) {
                                draftValidationError = invalidSessionsText
                                return@PosPrimaryButton
                            }
                            val approvalMs = draftApprovalMs
                            if (approvalMs <= 0L) {
                                draftValidationError = invalidApprovalText
                                return@PosPrimaryButton
                            }
                            try {
                                val trimmedName = draftName.trim()
                                val template = BranchRoleTemplateV1(
                                    templateId = existing?.templateId ?: draftId,
                                    displayName = trimmedName,
                                    revision = nextRevision,
                                    grants = draftGrants,
                                    maximumConcurrentSessions = sessions,
                                    approvalValidityMillis = approvalMs,
                                    namedSelfApprovalActions = existing?.namedSelfApprovalActions.orEmpty(),
                                    archived = false,
                                )
                                draftValidationError = null
                                lastSavedTemplateName = trimmedName
                                pendingSaveTemplateId = template.templateId
                                controller.saveRoleTemplate(token, template, expectedRevision = existing?.revision)
                            } catch (error: IllegalArgumentException) {
                                PosDiag.warn(
                                    component = "RoleTemplateEditor",
                                    event = "invalid_role_template",
                                    message = error.message ?: "Invalid role template configuration",
                                    error = error,
                                )
                                draftValidationError = posResolvedText(
                                    language,
                                    Res.string.pos_admin_invalid_role_template_configuration_en,
                                    Res.string.pos_admin_invalid_role_template_configuration_ar,
                                )
                            }
                        },
                        enabled = enabled && draftName.isNotBlank(),
                    )
                    OutlinedButton(
                        onClick = { editorOpen = false; draftValidationError = null; pendingSaveTemplateId = null },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) { Text(posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar)) }
                }
            }
        }
    }
}

/**
 * Live Branch-Manager Employee Policy Editor (#730 / #728).
 *
 * Composes an employee's next [com.ukkera.pos.security.ActivatedLocalPolicy] from any active
 * [BranchRoleTemplateV1] (with optional per-employee permission revocations) and applies it live
 * through `RoomLocalAdministrationService.updateEmployeePolicy` on the Master, where strict
 * non-escalation (`BranchEmployeePolicyUpdateReviewV1`) is enforced atomically.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalLiveEmployeePolicyEditorCard(
    controller: LocalAdministrationController,
    state: LocalAdministrationWorkspace,
    view: LocalAdministrationView,
    detail: LocalAccountAdministrationDetail,
    token: NavigationToken,
) {
    if (detail.account.actorId == controller.operatorId) {
        Notice(
            posText(Res.string.pos_admin_you_cannot_edit_your_own_permissions_en, Res.string.pos_admin_you_cannot_edit_your_own_permissions_ar),
            info = true,
        )
        return
    }
    val language = LocalAppLanguage.current
    val branchCurrency = controller.branchCurrency
    val ws = state.roleTemplates
    val customTemplates = remember(ws.templates) { ws.templates.filterNot { it.archived } }
    val starterCashier = remember(branchCurrency) {
        BranchRoleTemplateDefaultsV1.cashierTemplate(
            DomainId("00000000-0000-4000-8000-000000000001"),
            currency = branchCurrency,
        )
    }
    val starterManager = remember(branchCurrency) {
        BranchRoleTemplateDefaultsV1.branchManagerTemplate(
            DomainId("00000000-0000-4000-8000-000000000002"),
            currency = branchCurrency,
        )
    }
    val selectableTemplates = remember(customTemplates, starterCashier, starterManager) {
        if (customTemplates.isNotEmpty()) customTemplates else listOf(starterCashier, starterManager)
    }
    val enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput
    var selectedTemplateId by remember(detail.account.actorId) {
        mutableStateOf(selectableTemplates.firstOrNull()?.templateId)
    }
    LaunchedEffect(selectableTemplates) {
        if (selectedTemplateId == null || selectableTemplates.none { it.templateId == selectedTemplateId }) {
            selectedTemplateId = selectableTemplates.firstOrNull()?.templateId
        }
    }
    val selectedTemplate = selectableTemplates.firstOrNull { it.templateId == selectedTemplateId }
        ?: selectableTemplates.firstOrNull()
    var revokedPermissions by remember(detail.account.actorId, selectedTemplateId) {
        mutableStateOf<Set<Permission>>(emptySet())
    }

    PosCard {
        CardHeading(
            title = posText(Res.string.pos_setup_edit_employee_permissions_en, Res.string.pos_setup_edit_employee_permissions_ar),
            subtitle = posText(Res.string.pos_admin_pick_a_role_preset_for_and_toggle_in_en, Res.string.pos_admin_pick_a_role_preset_for_and_toggle_in_ar, detail.account.login.value, BilingualRtlFormatting.isolateCode("@${detail.account.login.value}")),
        )
        if (ws.lastPolicyUpdateActorId == detail.account.actorId && ws.lastPolicyUpdateEventId != null) {
            Notice(
                posText(Res.string.pos_admin_permissions_saved_for_en, Res.string.pos_admin_permissions_saved_for_ar, detail.account.login.value, BilingualRtlFormatting.isolateCode("@${detail.account.login.value}")),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        ws.problem?.let { problem ->
            Notice(
                text = localProblem(problem),
                error = problem == LocalServiceProblem.DENIED || problem == LocalServiceProblem.INVALID_INPUT,
                caution = problem != LocalServiceProblem.DENIED && problem != LocalServiceProblem.INVALID_INPUT,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-ADM-020", screen = "role.template.editor.section")
        }
        ws.rejectedCode?.let { code ->
            Notice(
                text = roleRejectionMessage(code),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-ADM-019", screen = "role.template.editor.section")
        }

        Text(
            posText(Res.string.pos_admin_role_preset_en, Res.string.pos_admin_role_preset_ar),
            style = MaterialTheme.typography.labelMedium,
            color = Muted,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            selectableTemplates.forEach { template ->
                PosChip(
                    selected = template.templateId == selectedTemplate?.templateId,
                    enabled = enabled,
                    onClick = { selectedTemplateId = template.templateId },
                    label = template.displayName,
                )
            }
        }

        if (selectedTemplate != null) {
            val allowGrants = remember(selectedTemplate) { selectedTemplate.grants.filter { it.effect == GrantEffect.ALLOW } }
            if (allowGrants.isNotEmpty()) {
                PosCard(subtle = true, padding = PaddingValues(12.dp)) {
                    Text(
                        posText(Res.string.pos_admin_included_permissions_en, Res.string.pos_admin_included_permissions_ar),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                    allowGrants.forEachIndexed { idx, grant ->
                        key(grant.action, grant.verb) {
                            if (idx > 0) HorizontalDivider(color = Outline)
                            val perm = Permission(grant.action, grant.verb)
                            val allowed = perm !in revokedPermissions
                            RoleCheckRow(
                                label = humanRolePermissionLabel(grant.action, grant.verb),
                                checked = allowed,
                                enabled = enabled,
                                onChange = { next ->
                                    revokedPermissions = if (next) revokedPermissions - perm else revokedPermissions + perm
                                },
                            )
                        }
                    }
                }
            }

            val canIncrementRevision = detail.policy.revision.value < Long.MAX_VALUE
            val previewCount = remember(selectedTemplate, revokedPermissions, detail.policy.revision) {
                if (!canIncrementRevision) null else runCatching {
                    BranchRolePolicyComposerV1.composeNextPolicy(
                        scope = view.scope,
                        actorId = detail.account.actorId,
                        previousPolicyRevision = detail.policy.revision,
                        roleTemplate = selectedTemplate,
                        revokedPermissions = revokedPermissions,
                        throttlePolicy = detail.policy.throttlePolicy,
                        employeeCreationConfiguration = detail.policy.employeeCreationConfiguration,
                    ).grants.size
                }.getOrNull()
            }
            Text(
                posText(Res.string.pos_admin_active_permissions_selected_max_conc_en, Res.string.pos_admin_active_permissions_selected_max_conc_ar, previewCount ?: 0, selectedTemplate.maximumConcurrentSessions, BilingualRtlFormatting.isolateCode((previewCount ?: 0).toString()), BilingualRtlFormatting.isolateCode(selectedTemplate.maximumConcurrentSessions.toString())),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )

            PosPrimaryButton(
                text = posText(Res.string.pos_admin_save_permissions_en, Res.string.pos_admin_save_permissions_ar),
                glyph = Glyph.CHECK,
                onClick = {
                    controller.applyRoleTemplateToSelectedEmployee(
                        token = token,
                        displayed = view,
                        template = selectedTemplate,
                        revokedPermissions = revokedPermissions,
                    )
                },
                enabled = enabled && canIncrementRevision && previewCount != null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun humanRolePermissionLabel(action: SecurityAction, verb: PermissionVerb): String {
    val base = when (action) {
        SecurityAction.CATALOG_READ -> posText(Res.string.pos_admin_view_products_prices_en, Res.string.pos_admin_view_products_prices_ar)
        SecurityAction.CATALOG_ACTIVATE -> posText(Res.string.pos_admin_publish_catalog_prices_en, Res.string.pos_admin_publish_catalog_prices_ar)
        SecurityAction.ORDER_CREATE -> posText(Res.string.pos_admin_create_ring_up_sales_en, Res.string.pos_admin_create_ring_up_sales_ar)
        SecurityAction.ORDER_READ -> posText(Res.string.pos_setup_view_orders_en, Res.string.pos_setup_view_orders_ar)
        SecurityAction.ORDER_EDIT -> posText(Res.string.pos_admin_edit_modify_orders_en, Res.string.pos_admin_edit_modify_orders_ar)
        SecurityAction.CASH_READ -> posText(Res.string.pos_admin_view_cash_drawer_en, Res.string.pos_admin_view_cash_drawer_ar)
        SecurityAction.CASH_OPEN -> posText(Res.string.pos_admin_open_cash_drawer_shift_en, Res.string.pos_admin_open_cash_drawer_shift_ar)
        SecurityAction.CASH_MOVE -> posText(Res.string.pos_admin_record_cash_in_out_en, Res.string.pos_admin_record_cash_in_out_ar)
        SecurityAction.CASH_TRANSFER -> posText(Res.string.pos_setup_transfer_cash_en, Res.string.pos_setup_transfer_cash_ar)
        SecurityAction.CASH_RECEIVE -> posText(Res.string.pos_admin_receive_cash_transfer_en, Res.string.pos_admin_receive_cash_transfer_ar)
        SecurityAction.CASH_CLOSE -> posText(Res.string.pos_admin_close_cash_drawer_shift_en, Res.string.pos_admin_close_cash_drawer_shift_ar)
        SecurityAction.CASH_CONFIGURE -> posText(Res.string.pos_admin_configure_cash_drawer_rules_en, Res.string.pos_admin_configure_cash_drawer_rules_ar)
        SecurityAction.TENDER_CONFIGURE -> posText(Res.string.pos_setup_manage_payment_methods_en, Res.string.pos_setup_manage_payment_methods_ar)
        SecurityAction.COLLECTION_BEGIN -> posText(Res.string.pos_admin_take_customer_payments_en, Res.string.pos_admin_take_customer_payments_ar)
        SecurityAction.COLLECTION_ATTEST -> posText(Res.string.pos_admin_confirm_card_terminal_payments_en, Res.string.pos_admin_confirm_card_terminal_payments_ar)
        SecurityAction.COLLECTION_FINALIZE -> posText(Res.string.pos_admin_finalize_paid_sales_en, Res.string.pos_admin_finalize_paid_sales_ar)
        SecurityAction.COLLECTION_FINALIZE_ZERO -> posText(Res.string.pos_admin_complete_zero_balance_orders_en, Res.string.pos_admin_complete_zero_balance_orders_ar)
        SecurityAction.OPERATION_RESULT_RECOVERY -> posText(Res.string.pos_admin_recover_interrupted_sales_en, Res.string.pos_admin_recover_interrupted_sales_ar)
        SecurityAction.INVENTORY_QUANTITY_READ -> posText(Res.string.pos_admin_view_stock_quantities_en, Res.string.pos_admin_view_stock_quantities_ar)
        SecurityAction.INVENTORY_COST_READ -> posText(Res.string.pos_admin_view_item_cost_prices_en, Res.string.pos_admin_view_item_cost_prices_ar)
        SecurityAction.INVENTORY_ADJUST -> posText(Res.string.pos_admin_adjust_stock_counts_en, Res.string.pos_admin_adjust_stock_counts_ar)
        SecurityAction.OPENING_INVENTORY_APPROVE -> posText(Res.string.pos_setup_approve_opening_stock_en, Res.string.pos_setup_approve_opening_stock_ar)
        SecurityAction.WAREHOUSE_CONFIGURE -> posText(Res.string.pos_admin_manage_stock_locations_en, Res.string.pos_admin_manage_stock_locations_ar)
        SecurityAction.PURCHASING_READ -> posText(Res.string.pos_admin_view_purchase_orders_en, Res.string.pos_admin_view_purchase_orders_ar)
        SecurityAction.RETURN_CLAIM -> posText(Res.string.pos_admin_request_customer_returns_en, Res.string.pos_admin_request_customer_returns_ar)
        SecurityAction.RETURN_RECEIPT_LOOKUP -> posText(Res.string.pos_admin_look_up_sales_receipts_en, Res.string.pos_admin_look_up_sales_receipts_ar)
        SecurityAction.RETURN_ACCEPT -> posText(Res.string.pos_admin_approve_customer_returns_en, Res.string.pos_admin_approve_customer_returns_ar)
        SecurityAction.REFUND_RECORD -> posText(Res.string.pos_admin_issue_customer_refunds_en, Res.string.pos_admin_issue_customer_refunds_ar)
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION -> posText(Res.string.pos_admin_manage_branch_employees_en, Res.string.pos_admin_manage_branch_employees_ar)
        SecurityAction.DEVICE_ADMINISTRATION -> posText(Res.string.pos_admin_manage_branch_devices_en, Res.string.pos_admin_manage_branch_devices_ar)
        SecurityAction.MASTER_LIFECYCLE -> posText(Res.string.pos_admin_control_master_service_en, Res.string.pos_admin_control_master_service_ar)
        else -> action.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
    }
    return when (verb) {
        PermissionVerb.APPROVE -> "$base (${posText(Res.string.pos_admin_approve_en, Res.string.pos_admin_approve_ar)})"
        PermissionVerb.ADMINISTER -> "$base (${posText(Res.string.pos_admin_admin_en, Res.string.pos_admin_admin_ar)})"
        PermissionVerb.EXPORT -> "$base (${posText(Res.string.pos_admin_export_en, Res.string.pos_admin_export_ar)})"
        else -> base
    }
}

@Composable
private fun RoleCheckRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).touchTarget().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Switch(checked, onCheckedChange = null, enabled = enabled)
        Text(label, Modifier.weight(1f))
    }
}


@Composable
private fun verbLabel(verb: PermissionVerb): String = when (verb) {
    PermissionVerb.PERFORM -> posText(Res.string.pos_admin_perform_en, Res.string.pos_admin_perform_ar)
    PermissionVerb.REQUEST -> posText(Res.string.pos_admin_request_en, Res.string.pos_admin_request_ar)
    PermissionVerb.APPROVE -> posText(Res.string.pos_admin_approve_en, Res.string.pos_admin_approve_ar)
    PermissionVerb.ADMINISTER -> posText(Res.string.pos_admin_administer_en, Res.string.pos_admin_administer_ar)
    PermissionVerb.EXPORT -> posText(Res.string.pos_admin_export_en, Res.string.pos_admin_export_ar)
}

@Composable
private fun effectLabel(effect: GrantEffect): String = when (effect) {
    GrantEffect.ALLOW -> posText(Res.string.pos_admin_allow_en, Res.string.pos_admin_allow_ar)
    GrantEffect.DENY -> posText(Res.string.pos_admin_deny_en, Res.string.pos_admin_deny_ar)
}

@Composable
private fun ownerAccessLabel(access: OwnerAccess): String = when (access) {
    OwnerAccess.OWN_ONLY -> posText(Res.string.pos_admin_own_only_en, Res.string.pos_admin_own_only_ar)
    OwnerAccess.ANY_OWNER -> posText(Res.string.pos_admin_any_owner_en, Res.string.pos_admin_any_owner_ar)
}

@Composable
private fun roleRejectionMessage(code: String): String {
    val isolated = BilingualRtlFormatting.isolateCode(code)
    return when {
        code.contains("REVISION", ignoreCase = true) || code.contains("CONFLICT", ignoreCase = true) -> posText(Res.string.pos_admin_role_template_was_modified_elsewhere_en, Res.string.pos_admin_role_template_was_modified_elsewhere_ar, code, isolated)
        code.contains("ESCALATION", ignoreCase = true) || code.contains("SELF", ignoreCase = true) -> posText(Res.string.pos_admin_policy_change_refused_by_master_non_en, Res.string.pos_admin_policy_change_refused_by_master_non_ar, code, isolated)
        else -> posText(Res.string.pos_admin_role_template_change_rejected_by_mas_en, Res.string.pos_admin_role_template_change_rejected_by_mas_ar, code, isolated)
    }
}
