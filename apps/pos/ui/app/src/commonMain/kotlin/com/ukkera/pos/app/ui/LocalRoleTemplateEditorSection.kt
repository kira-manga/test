package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.ukkera.pos.app.resources.*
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
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.RequiredLimits
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision

private val LOCAL_ROLE_ACTIONS = SecurityAction.entries.filter(BranchRolePolicyComposerV1::isLocalRealmAction)
private val TARGET_BOUND_ROLE_ACTIONS = setOf(
    SecurityAction.KITCHEN_TASK,
    SecurityAction.RECOVERY_ACTIVATION,
    SecurityAction.RECOVERY_RECONCILIATION,
)

internal data class LivePolicyPermissionDiff(
    val added: Set<Permission>,
    val removed: Set<Permission>,
) {
    val hasChanges: Boolean get() = added.isNotEmpty() || removed.isNotEmpty()
}

/**
 * Updates an existing `(action, verb)` grant in place so editing never jumps it to the bottom
 * of the list, or appends it when not yet present.
 */
internal fun upsertDraftGrantInPlace(
    existing: List<BranchRoleGrantTemplateV1>,
    grant: BranchRoleGrantTemplateV1,
): List<BranchRoleGrantTemplateV1> {
    val idx = existing.indexOfFirst { it.action == grant.action && it.verb == grant.verb }
    return if (idx >= 0) {
        existing.toMutableList().apply { this[idx] = grant }
    } else {
        existing + grant
    }
}

/**
 * Synthesizes a non-archived [BranchRoleTemplateV1] faithfully mirroring an employee's ACTUAL
 * activated [LocalAccountAdministrationDetail.policy], preserving all local-realm grants, limits,
 * targets, session concurrency, and approval configuration.
 */
internal fun buildCurrentPermissionsTemplate(
    detail: LocalAccountAdministrationDetail,
    displayName: String = "Current permissions",
): BranchRoleTemplateV1 {
    val policy = detail.policy
    // Deduplicate by (action, verb) with explicit DENY taking precedence, matching AuthorizationEvaluator.
    val byPermission = LinkedHashMap<Permission, BranchRoleGrantTemplateV1>()
    policy.grants.forEach { grant ->
        val action = grant.permission.action
        if (!BranchRolePolicyComposerV1.isLocalRealmAction(action)) return@forEach
        val key = grant.permission
        val existing = byPermission[key]
        if (existing != null && existing.effect == GrantEffect.DENY && grant.effect == GrantEffect.ALLOW) {
            return@forEach
        }
        val cappedTargets = grant.targetIds?.takeIf { it.size in 1..64 }
        val converted = runCatching {
            BranchRoleGrantTemplateV1(
                action = action,
                verb = grant.permission.verb,
                effect = grant.effect,
                ownerAccess = grant.ownerAccess,
                maximumAmountCurrency = grant.limits.maximumAmount?.currency,
                maximumAmountMinor = grant.limits.maximumAmount?.minor,
                noMonetaryCeilingCurrency = grant.limits.noMonetaryCeiling?.currency,
                maximumPercentageBasisPoints = grant.limits.maximumPercentageBasisPoints,
                targetIds = cappedTargets,
            )
        }.getOrNull()
        if (converted != null) {
            byPermission[key] = converted
        }
    }
    val localSelfApprovals = policy.approvalPolicy?.namedSelfApprovalActions
        .orEmpty()
        .filter(BranchRolePolicyComposerV1::isLocalRealmAction)
        .toSet()
    return BranchRoleTemplateV1(
        templateId = detail.account.actorId,
        displayName = displayName.trim().ifBlank { "Current permissions" }.take(128),
        revision = Revision(1),
        grants = byPermission.values.toList(),
        maximumConcurrentSessions = policy.sessionPolicy.maximumConcurrentSessions.coerceIn(1, 16),
        approvalValidityMillis = (policy.approvalPolicy?.validForMillis ?: 60_000L).coerceIn(1L, 600_000L),
        namedSelfApprovalActions = localSelfApprovals,
        archived = false,
    )
}

/**
 * Finds an active template whose exact `(action, verb, effect)` permission set matches the
 * employee's current local-realm grants, or returns `null` so the editor opens in
 * `"Current permissions"` mode instead of silently pre-selecting Cashier.
 */
internal fun findExactMatchingRoleTemplate(
    detail: LocalAccountAdministrationDetail,
    templates: List<BranchRoleTemplateV1>,
): BranchRoleTemplateV1? {
    val currentSet = detail.policy.grants
        .filter { BranchRolePolicyComposerV1.isLocalRealmAction(it.permission.action) }
        .map { Triple(it.permission.action, it.permission.verb, it.effect) }
        .toSet()
    if (currentSet.isEmpty()) return null
    return templates.firstOrNull { template ->
        !template.archived &&
            template.grants.map { Triple(it.action, it.verb, it.effect) }.toSet() == currentSet
    }
}

/** Computes Added and Removed ALLOW permissions when comparing [activeTemplate] (minus [revokedPermissions]) against [currentGrants]. */
internal fun computeLivePolicyPermissionDiff(
    currentGrants: List<PermissionGrant>,
    activeTemplate: BranchRoleTemplateV1,
    revokedPermissions: Set<Permission>,
): LivePolicyPermissionDiff {
    val currentDenies = currentGrants.filter { it.effect == GrantEffect.DENY }.map { it.permission }.toSet()
    val currentAllows = currentGrants
        .filter { it.effect == GrantEffect.ALLOW && it.permission !in currentDenies }
        .map { it.permission }
        .toSet()
    val nextDenies = activeTemplate.grants.filter { it.effect == GrantEffect.DENY }.map { Permission(it.action, it.verb) }.toSet()
    val nextAllows = activeTemplate.grants
        .filter { it.effect == GrantEffect.ALLOW }
        .map { Permission(it.action, it.verb) }
        .filter { it !in nextDenies && it !in revokedPermissions }
        .toSet()
    return LivePolicyPermissionDiff(
        added = nextAllows - currentAllows,
        removed = currentAllows - nextAllows,
    )
}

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
    val tokens = LocalUkkeraTokens.current
    val branchCurrency = controller.branchCurrency
    val ws = state.roleTemplates
    val enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput
    var editingExisting by remember { mutableStateOf<BranchRoleTemplateV1?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var archiveCandidate by remember { mutableStateOf<BranchRoleTemplateV1?>(null) }
    var draftId by remember { mutableStateOf(DomainId.random()) }
    var draftName by remember { mutableStateOf("") }
    var draftSessions by remember { mutableIntStateOf(1) }
    var draftApprovalMs by remember { mutableLongStateOf(60_000L) }
    var draftGrants by remember { mutableStateOf<List<BranchRoleGrantTemplateV1>>(emptyList()) }
    var draftValidationError by remember { mutableStateOf<String?>(null) }
    var lastSavedTemplateName by remember { mutableStateOf<String?>(null) }
    var pendingSaveTemplateId by remember { mutableStateOf<DomainId?>(null) }

    LaunchedEffect(ws.problem) {
        if (ws.problem == LocalServiceProblem.DENIED) {
            editorOpen = false
            archiveCandidate = null
            pendingSaveTemplateId = null
        }
    }

    LaunchedEffect(ws.rejectedCode) {
        val code = ws.rejectedCode
        if (code != null) {
            PosDiag.warn(
                component = "RoleTemplateEditor",
                event = "master_rejected",
                message = code,
            )
        }
    }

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

    // Grant-adder fields inside the editor modal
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
    var selectedTargetIds by remember { mutableStateOf<Set<DomainId>>(emptySet()) }
    var customTargetLabels by remember { mutableStateOf<Map<DomainId, String>>(emptyMap()) }
    var manualTargetModalOpen by remember { mutableStateOf(false) }
    var manualTargetIdInput by remember { mutableStateOf("") }
    var manualTargetLabelInput by remember { mutableStateOf("") }
    var manualTargetError by remember { mutableStateOf<String?>(null) }

    val fallbackTemplateName = posText(Res.string.pos_w18_role_template_fallback_name_en, Res.string.pos_w18_role_template_fallback_name_ar)
    val staffFallback = posText(Res.string.pos_w17_adm_staff_member_fallback_en, Res.string.pos_w17_adm_staff_member_fallback_ar)
    val staffBadge = posText(Res.string.pos_w18_role_target_staff_badge_en, Res.string.pos_w18_role_target_staff_badge_ar)
    val registerBadge = posText(Res.string.pos_w18_role_target_register_badge_en, Res.string.pos_w18_role_target_register_badge_ar)
    val customBadge = posText(Res.string.pos_w18_role_target_custom_badge_en, Res.string.pos_w18_role_target_custom_badge_ar)
    val admittedLabel = posText(Res.string.pos_admin_admitted_en, Res.string.pos_admin_admitted_ar)
    val revokedLabel = posText(Res.string.pos_admin_revoked_not_admitted_en, Res.string.pos_admin_revoked_not_admitted_ar)

    val availableTargetOptions = remember(
        state.view?.accounts,
        state.view?.devices,
        customTargetLabels,
        language,
        staffFallback,
        staffBadge,
        registerBadge,
        customBadge,
        admittedLabel,
        revokedLabel,
    ) {
        buildList<PosPickerOption<DomainId>> {
            val seen = mutableSetOf<String>()
            state.view?.accounts.orEmpty().forEach { account ->
                if (seen.add(account.actorId.value)) {
                    add(
                        PosPickerOption(
                            id = account.actorId.value,
                            value = account.actorId,
                            title = sanitizeDisplayTitle(account.login.value, staffFallback),
                            subtitle = "@${account.login.value}",
                            badge = staffBadge,
                        ),
                    )
                }
            }
            state.view?.devices.orEmpty().forEachIndexed { idx, device ->
                if (seen.add(device.deviceId.value)) {
                    val regName = posResolvedText(
                        language,
                        Res.string.pos_w17_adm_device_numbered_clean_en,
                        Res.string.pos_w17_adm_device_numbered_clean_ar,
                        language.digits((idx + 1).toString()),
                    )
                    add(
                        PosPickerOption(
                            id = device.deviceId.value,
                            value = device.deviceId,
                            title = regName,
                            subtitle = if (device.admitted) admittedLabel else revokedLabel,
                            badge = registerBadge,
                        ),
                    )
                }
            }
            customTargetLabels.forEach { (id, label) ->
                if (seen.add(id.value)) {
                    add(
                        PosPickerOption(
                            id = id.value,
                            value = id,
                            title = label,
                            badge = customBadge,
                        ),
                    )
                }
            }
        }
    }

    fun openEditorFrom(template: BranchRoleTemplateV1?, existing: Boolean) {
        editingExisting = if (existing) template else null
        draftId = template?.templateId ?: DomainId.random()
        draftName = if (template == null) {
            ""
        } else if (existing) {
            template.displayName
        } else {
            localizedRoleTemplateDisplayName(template.displayName, language, fallbackTemplateName)
        }
        draftSessions = (template?.maximumConcurrentSessions ?: 1).coerceIn(1, 16)
        draftApprovalMs = template?.approvalValidityMillis ?: 60_000L
        draftGrants = template?.grants.orEmpty()
        val resolvedCurrency = template?.grants
            ?.firstNotNullOfOrNull { it.maximumAmountCurrency ?: it.noMonetaryCeilingCurrency }
            ?: branchCurrency
        selectedCurrency = resolvedCurrency
        maxAmountMajorText = minorUnitsToMajor(500_000L, resolvedCurrency.fractionDigits)
        selectedTargetIds = emptySet()
        draftValidationError = null
        pendingSaveTemplateId = null
        editorOpen = true
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                text = if (ws.includeArchived) {
                    posText(Res.string.pos_admin_hide_archived_en, Res.string.pos_admin_hide_archived_ar)
                } else {
                    posText(Res.string.pos_admin_show_archived_en, Res.string.pos_admin_show_archived_ar)
                },
                onClick = { controller.refreshRoleTemplates(token, !ws.includeArchived) },
                enabled = enabled,
            )
        }

        PosFixedProgressSlot(visible = state.working)
        ws.problem?.let {
            Notice(
                localProblem(it),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                code = "POS-ADM-023",
                screen = "role.template.editor.section",
            )
        }
        ws.rejectedCode?.let { code ->
            Notice(
                roleRejectionMessage(code),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                code = "POS-ADM-022",
                screen = "role.template.editor.section",
            )
        }
        ws.lastSavedTemplateId?.let { savedId ->
            val rawSavedName = ws.templates.firstOrNull { it.templateId == savedId }?.displayName
                ?: lastSavedTemplateName
                ?: fallbackTemplateName
            val savedName = localizedRoleTemplateDisplayName(rawSavedName, language, fallbackTemplateName)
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
                                val cleanTitle = localizedRoleTemplateDisplayName(
                                    template.displayName,
                                    language,
                                    fallbackTemplateName,
                                )
                                val targetBoundLabels = template.grants
                                    .filter { !it.targetIds.isNullOrEmpty() }
                                    .map { grant ->
                                        humanSecurityActionLabel(grant.action, grant.verb) to
                                            grant.targetIds!!.sortedBy { it.value }.joinToString("\n") { it.value }
                                    }
                                val templateDetailEntries = buildList {
                                    add(
                                        PosTechnicalDetailEntry(
                                            posText(Res.string.pos_w18_role_template_id_label_en, Res.string.pos_w18_role_template_id_label_ar),
                                            template.templateId.value,
                                        ),
                                    )
                                    add(
                                        PosTechnicalDetailEntry(
                                            posText(Res.string.pos_w18_role_template_rev_label_en, Res.string.pos_w18_role_template_rev_label_ar),
                                            language.digits(template.revision.value.toString()),
                                            monospace = false,
                                        ),
                                    )
                                    add(
                                        PosTechnicalDetailEntry(
                                            posText(Res.string.pos_w12_b6_adm_max_sessions_label_en, Res.string.pos_w12_b6_adm_max_sessions_label_ar),
                                            language.digits(template.maximumConcurrentSessions.toString()),
                                            monospace = false,
                                        ),
                                    )
                                    add(
                                        PosTechnicalDetailEntry(
                                            posText(Res.string.pos_w12_b6_adm_approval_validity_label_en, Res.string.pos_w12_b6_adm_approval_validity_label_ar),
                                            formatDurationHuman(template.approvalValidityMillis, language),
                                            monospace = false,
                                        ),
                                    )
                                    targetBoundLabels.forEach { (permLabel, targetList) ->
                                        add(PosTechnicalDetailEntry(permLabel, targetList))
                                    }
                                }

                                PosCard(
                                    modifier = Modifier.weight(1f),
                                    padding = PaddingValues(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PosIcon(
                                            glyph = Glyph.SHIELD,
                                            tint = tokens.brand.action,
                                            size = 18.dp,
                                        )
                                        Text(
                                            cleanTitle,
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
                                        PosInfoDetailsButton(
                                            title = posText(Res.string.pos_w18_role_template_info_title_en, Res.string.pos_w18_role_template_info_title_ar),
                                            subtitle = cleanTitle,
                                            entries = templateDetailEntries,
                                            closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                                            copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                                            copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
                                            extraContent = if (template.grants.isNotEmpty()) {
                                                {
                                                    Text(
                                                        posText(
                                                            Res.string.pos_w17_adm_role_grants_details_en,
                                                            Res.string.pos_w17_adm_role_grants_details_ar,
                                                            language.digits(template.grants.size.toString()),
                                                        ),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = TextPrimary,
                                                    )
                                                    template.grants.forEach { grant ->
                                                        val permLabel = humanSecurityActionLabel(grant.action, grant.verb)
                                                        Text(
                                                            text = "${humanGrantEffectLabel(grant.effect)} · $permLabel (${humanOwnerAccessLabel(grant.ownerAccess)})",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = TextPrimary,
                                                        )
                                                    }
                                                }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                    Text(
                                        posText(
                                            Res.string.pos_w19_adm_role_summary_stats_en,
                                            Res.string.pos_w19_adm_role_summary_stats_ar,
                                            language.digits(template.grants.size.toString()),
                                            language.digits(template.maximumConcurrentSessions.toString()),
                                            formatDurationHuman(template.approvalValidityMillis, language),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                    if (template.grants.isNotEmpty()) {
                                        val previewGrants = template.grants.take(4)
                                        val remainingCount = template.grants.size - previewGrants.size
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            previewGrants.forEach { grant ->
                                                StatusPill(
                                                    text = humanSecurityActionLabel(grant.action, grant.verb),
                                                    info = grant.effect == GrantEffect.ALLOW,
                                                    error = grant.effect == GrantEffect.DENY,
                                                )
                                            }
                                            if (remainingCount > 0) {
                                                StatusPill(
                                                    text = posText(
                                                        Res.string.pos_w18_role_more_permissions_en,
                                                        Res.string.pos_w18_role_more_permissions_ar,
                                                        language.digits(remainingCount.toString()),
                                                    ),
                                                    info = true,
                                                )
                                            }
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
                                                onClick = { archiveCandidate = template },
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
    }

    // Archive Role Template Confirmation Modal
    val confirmingArchive = archiveCandidate
    if (confirmingArchive != null) {
        val archiveTitle = localizedRoleTemplateDisplayName(confirmingArchive.displayName, language, fallbackTemplateName)
        PosModalSheet(
            visible = true,
            onDismissRequest = { archiveCandidate = null },
            title = posText(Res.string.pos_w19_adm_archive_confirm_title_en, Res.string.pos_w19_adm_archive_confirm_title_ar),
            subtitle = archiveTitle,
            footer = {
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                    onClick = { archiveCandidate = null },
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_admin_archive_en, Res.string.pos_admin_archive_ar),
                    glyph = Glyph.CHECK,
                    enabled = enabled,
                    onClick = {
                        archiveCandidate = null
                        controller.archiveRoleTemplate(token, confirmingArchive.templateId, confirmingArchive.revision)
                    },
                )
            },
        ) {
            Text(
                text = posText(
                    Res.string.pos_w19_adm_archive_confirm_body_en,
                    Res.string.pos_w19_adm_archive_confirm_body_ar,
                    archiveTitle,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
        }
    }

    // Clean Role Template Create/Edit Modal Sheet (never appends a 420-line form below the template grid!)
    if (editorOpen) {
        val invalidSessionsText = posText(Res.string.pos_admin_max_sessions_must_be_between_1_and_1_en, Res.string.pos_admin_max_sessions_must_be_between_1_and_1_ar)
        val invalidApprovalText = posText(Res.string.pos_admin_approval_validity_must_be_between_1_en, Res.string.pos_admin_approval_validity_must_be_between_1_ar)
        val editorTitle = if (editingExisting != null) {
            posText(Res.string.pos_admin_edit_role_template_en, Res.string.pos_admin_edit_role_template_ar)
        } else {
            posText(Res.string.pos_admin_new_role_template_en, Res.string.pos_admin_new_role_template_ar)
        }

        PosModalSheet(
            visible = true,
            onDismissRequest = {
                if (enabled) {
                    editorOpen = false
                    draftValidationError = null
                    pendingSaveTemplateId = null
                }
            },
            title = editorTitle,
            maxDialogWidth = 760.dp,
            footer = {
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                    onClick = {
                        editorOpen = false
                        draftValidationError = null
                        pendingSaveTemplateId = null
                    },
                    enabled = enabled,
                )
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
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(posText(Res.string.pos_admin_action_en, Res.string.pos_admin_action_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                    GroupedActionChipPicker(
                        actions = LOCAL_ROLE_ACTIONS,
                        selectedAction = selectedAction,
                        enabled = enabled,
                        onSelect = { selectedAction = it },
                    )

                    HorizontalDivider(color = Outline)
                    Text(posText(Res.string.pos_admin_verb_effect_ownership_scope_en, Res.string.pos_admin_verb_effect_ownership_scope_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                    PosChipGroup(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                        PermissionVerb.entries.forEach { verb ->
                            PosChip(
                                selected = selectedVerb == verb,
                                enabled = enabled,
                                onClick = { selectedVerb = verb },
                                label = verbLabel(verb),
                            )
                        }
                    }
                    PosChipGroup(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                        GrantEffect.entries.forEach { effect ->
                            PosChip(
                                selected = selectedEffect == effect,
                                enabled = enabled,
                                onClick = { selectedEffect = effect },
                                label = humanGrantEffectLabel(effect),
                            )
                        }
                        OwnerAccess.entries.forEach { access ->
                            PosChip(
                                selected = selectedOwnerAccess == access,
                                enabled = enabled,
                                onClick = { selectedOwnerAccess = access },
                                label = humanOwnerAccessLabel(access),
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
                        PosSearchablePickerField(
                            selected = null,
                            options = availableTargetOptions.filterNot { it.value in selectedTargetIds },
                            onSelect = { picked ->
                                if (picked != null && selectedTargetIds.size < 64) {
                                    selectedTargetIds = selectedTargetIds + picked.value
                                    draftValidationError = null
                                }
                            },
                            label = posText(Res.string.pos_w18_role_target_picker_label_en, Res.string.pos_w18_role_target_picker_label_ar),
                            placeholder = posText(Res.string.pos_w18_role_target_picker_placeholder_en, Res.string.pos_w18_role_target_picker_placeholder_ar),
                            supportingText = posText(Res.string.pos_w18_role_target_picker_hint_en, Res.string.pos_w18_role_target_picker_hint_ar),
                            enabled = enabled && selectedTargetIds.size < 64,
                        )
                        if (selectedTargetIds.isNotEmpty()) {
                            val labelById = remember(availableTargetOptions, customTargetLabels) {
                                buildMap {
                                    availableTargetOptions.forEach { put(it.value, it.title) }
                                    putAll(customTargetLabels)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                selectedTargetIds.forEachIndexed { idx, id ->
                                    val friendly = labelById[id] ?: posText(
                                        Res.string.pos_w18_role_target_custom_name_en,
                                        Res.string.pos_w18_role_target_custom_name_ar,
                                        language.digits((idx + 1).toString()),
                                    )
                                    PosChip(
                                        selected = true,
                                        enabled = enabled,
                                        onClick = { selectedTargetIds = selectedTargetIds - id },
                                        label = "$friendly ×",
                                    )
                                }
                            }
                        }
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w18_role_target_manual_btn_en, Res.string.pos_w18_role_target_manual_btn_ar),
                            glyph = Glyph.EDIT,
                            enabled = enabled && selectedTargetIds.size < 64,
                            onClick = {
                                manualTargetIdInput = ""
                                manualTargetLabelInput = ""
                                manualTargetError = null
                                manualTargetModalOpen = true
                            },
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
                                    require(selectedTargetIds.size in 1..64) { "Target-bound action requires 1..64 targets" }
                                    selectedTargetIds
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
                                draftGrants = upsertDraftGrantInPlace(draftGrants, grant)
                                selectedTargetIds = emptySet()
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

                if (draftGrants.isNotEmpty()) {
                    HorizontalDivider(color = Outline)
                    Text(
                        posText(
                            Res.string.pos_w17_adm_role_grants_details_en,
                            Res.string.pos_w17_adm_role_grants_details_ar,
                            language.digits(draftGrants.size.toString()),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    val groupedDraftGrants = remember(draftGrants) {
                        groupItemsByPermissionCategory(draftGrants) { it.action }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        groupedDraftGrants.forEach { (category, categoryGrants) ->
                            key(category) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(tokens.radius.lg),
                                    color = tokens.surface.sunken,
                                    border = BorderStroke(1.dp, tokens.border.subtle),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            PosIcon(glyph = category.glyph, tint = tokens.brand.action, size = 16.dp)
                                            Text(
                                                text = permissionCategoryLabel(category),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = TextPrimary,
                                                modifier = Modifier.weight(1f),
                                            )
                                            StatusPill(text = language.digits(categoryGrants.size.toString()), info = true)
                                        }
                                        PosResponsiveGrid(
                                            items = categoryGrants,
                                            minItemWidth = 300.dp,
                                            minColumns = 1,
                                            maxColumns = 2,
                                            horizontalSpacing = 8.dp,
                                            verticalSpacing = 8.dp,
                                        ) { grant ->
                                            val ceilingLabel = when {
                                                grant.noMonetaryCeilingCurrency != null -> posText(
                                                    Res.string.pos_w19_adm_no_ceiling_currency_en,
                                                    Res.string.pos_w19_adm_no_ceiling_currency_ar,
                                                    language.currencyLabel(grant.noMonetaryCeilingCurrency!!),
                                                )
                                                grant.maximumAmountMinor != null && grant.maximumAmountCurrency != null ->
                                                    formatMoneyGrouped(Money(grant.maximumAmountCurrency!!, grant.maximumAmountMinor!!), language)
                                                else -> null
                                            }
                                            val pctLabel = grant.maximumPercentageBasisPoints?.let { bps ->
                                                posText(
                                                    Res.string.pos_w18_adm_grant_up_to_percent_en,
                                                    Res.string.pos_w18_adm_grant_up_to_percent_ar,
                                                    language.digits(basisPointsToPercent(bps)),
                                                )
                                            }
                                            val targetsLabel = grant.targetIds?.let { ids ->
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
                                            val permLabel = humanSecurityActionLabel(grant.action, grant.verb)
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
                                                            text = permLabel,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = TextPrimary,
                                                        )
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        ) {
                                                            StatusPill(
                                                                text = humanGrantEffectLabel(grant.effect),
                                                                error = grant.effect == GrantEffect.DENY,
                                                            )
                                                            StatusPill(text = humanOwnerAccessLabel(grant.ownerAccess), info = true)
                                                            ceilingLabel?.let { StatusPill(text = it, info = true) }
                                                            pctLabel?.let { StatusPill(text = it, info = true) }
                                                            targetsLabel?.let { StatusPill(text = it, caution = true) }
                                                        }
                                                    }
                                                    val targetIds = grant.targetIds
                                                    if (!targetIds.isNullOrEmpty()) {
                                                        PosInfoDetailsButton(
                                                            title = posText(Res.string.pos_w18_adm_grant_details_title_en, Res.string.pos_w18_adm_grant_details_title_ar),
                                                            subtitle = permLabel,
                                                            entries = listOf(
                                                                PosTechnicalDetailEntry(
                                                                    posText(Res.string.pos_workflow_exact_target_ids_en, Res.string.pos_workflow_exact_target_ids_ar),
                                                                    targetIds.sortedBy { it.value }.joinToString("\n") { it.value },
                                                                ),
                                                            ),
                                                            closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                                                            copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                                                            copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            draftGrants = draftGrants.filterNot {
                                                                it.action == grant.action && it.verb == grant.verb
                                                            }
                                                        },
                                                        enabled = enabled,
                                                        modifier = Modifier.touchTarget(),
                                                    ) {
                                                        PosIcon(
                                                            glyph = Glyph.TRASH,
                                                            description = posText(Res.string.pos_w19_adm_remove_grant_en, Res.string.pos_w19_adm_remove_grant_ar),
                                                            tint = Muted,
                                                            size = 18.dp,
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

                draftValidationError?.let {
                    Notice(
                        it,
                        caution = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        code = "POS-ADM-021",
                        screen = "role.template.editor.section",
                    )
                }
            }
        }
    }

    // Secondary modal for optional manual target reference ID entry
    if (manualTargetModalOpen) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { manualTargetModalOpen = false },
            title = posText(Res.string.pos_w18_role_target_manual_title_en, Res.string.pos_w18_role_target_manual_title_ar),
            subtitle = posText(Res.string.pos_w18_role_target_manual_sub_en, Res.string.pos_w18_role_target_manual_sub_ar),
            footer = {
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                    onClick = { manualTargetModalOpen = false },
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_w18_role_target_manual_add_en, Res.string.pos_w18_role_target_manual_add_ar),
                    glyph = Glyph.CHECK,
                    enabled = manualTargetIdInput.isNotBlank(),
                    onClick = {
                        val trimmedId = manualTargetIdInput.trim()
                        val parsed = runCatching { DomainId(trimmedId) }.getOrNull()
                        if (parsed == null) {
                            manualTargetError = posResolvedText(
                                language,
                                Res.string.pos_w18_role_target_manual_invalid_en,
                                Res.string.pos_w18_role_target_manual_invalid_ar,
                            )
                        } else {
                            val defaultFriendly = posResolvedText(
                                language,
                                Res.string.pos_w18_role_target_custom_name_en,
                                Res.string.pos_w18_role_target_custom_name_ar,
                                language.digits((customTargetLabels.size + 1).toString()),
                            )
                            val friendlyLabel = sanitizeDisplayTitle(manualTargetLabelInput.trim(), defaultFriendly)
                            customTargetLabels = customTargetLabels + (parsed to friendlyLabel)
                            if (selectedTargetIds.size < 64) {
                                selectedTargetIds = selectedTargetIds + parsed
                            }
                            manualTargetError = null
                            manualTargetModalOpen = false
                        }
                    },
                )
            },
        ) {
            OutlinedTextField(
                value = manualTargetIdInput,
                onValueChange = { if (it.length <= 64) { manualTargetIdInput = it; manualTargetError = null } },
                singleLine = true,
                label = { Text(posText(Res.string.pos_w18_role_target_manual_field_en, Res.string.pos_w18_role_target_manual_field_ar)) },
                isError = manualTargetError != null,
                supportingText = manualTargetError?.let { err -> { Text(err) } },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = manualTargetLabelInput,
                onValueChange = { if (it.length <= 64) manualTargetLabelInput = it },
                singleLine = true,
                label = { Text(posText(Res.string.pos_w18_role_target_manual_label_field_en, Res.string.pos_w18_role_target_manual_label_field_ar)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Live Branch-Manager Employee Policy Editor (#730 / #728).
 *
 * Always initializes from the employee's ACTUAL [detail.policy.grants] (either matching an
 * existing template exactly or starting in `"Current permissions"` mode) — never silently
 * overwriting a Branch Manager or custom employee with Cashier. Displays an explicit Added/Removed
 * diff preview before applying through `RoomLocalAdministrationService.updateEmployeePolicy` on
 * the Master, where strict non-escalation is enforced atomically.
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
    val fallbackTemplateName = posText(Res.string.pos_w18_role_template_fallback_name_en, Res.string.pos_w18_role_template_fallback_name_ar)
    val currentPermissionsLabel = posText(Res.string.pos_w19_adm_current_permissions_en, Res.string.pos_w19_adm_current_permissions_ar)
    val enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput

    val currentTemplate = remember(detail.account.actorId, detail.policy.revision, currentPermissionsLabel) {
        buildCurrentPermissionsTemplate(detail, currentPermissionsLabel)
    }
    val exactMatchingTemplate = remember(detail.account.actorId, detail.policy.revision, selectableTemplates) {
        findExactMatchingRoleTemplate(detail, selectableTemplates)
    }

    // `null` = "Current permissions" mode (preserves employee's exact current grants).
    var selectedTemplateId by remember(detail.account.actorId, detail.policy.revision) {
        mutableStateOf<DomainId?>(exactMatchingTemplate?.templateId)
    }
    LaunchedEffect(selectableTemplates) {
        if (selectedTemplateId != null && selectableTemplates.none { it.templateId == selectedTemplateId }) {
            selectedTemplateId = null
        }
    }
    LaunchedEffect(ws.rejectedCode) {
        val code = ws.rejectedCode
        if (code != null) {
            PosDiag.warn(
                component = "LiveEmployeePolicyEditor",
                event = "master_rejected",
                message = code,
            )
        }
    }

    val selectedPreset = selectableTemplates.firstOrNull { it.templateId == selectedTemplateId }
    val activeTemplate = selectedPreset ?: currentTemplate
    var revokedPermissions by remember(detail.account.actorId, detail.policy.revision, selectedTemplateId) {
        mutableStateOf<Set<Permission>>(emptySet())
    }

    val diff = remember(detail.policy.grants, activeTemplate, revokedPermissions) {
        computeLivePolicyPermissionDiff(detail.policy.grants, activeTemplate, revokedPermissions)
    }

    PosCard {
        CardHeading(
            title = posText(Res.string.pos_setup_edit_employee_permissions_en, Res.string.pos_setup_edit_employee_permissions_ar),
            subtitle = posText(
                Res.string.pos_admin_pick_a_role_preset_for_and_toggle_in_en,
                Res.string.pos_admin_pick_a_role_preset_for_and_toggle_in_ar,
                detail.account.login.value,
                BilingualRtlFormatting.isolateCode("@${detail.account.login.value}"),
            ),
        )
        if (ws.lastPolicyUpdateActorId == detail.account.actorId && ws.lastPolicyUpdateEventId != null) {
            Notice(
                posText(
                    Res.string.pos_admin_permissions_saved_for_en,
                    Res.string.pos_admin_permissions_saved_for_ar,
                    detail.account.login.value,
                    BilingualRtlFormatting.isolateCode("@${detail.account.login.value}"),
                ),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        ws.problem?.let { problem ->
            Notice(
                text = localProblem(problem),
                error = problem == LocalServiceProblem.DENIED || problem == LocalServiceProblem.INVALID_INPUT,
                caution = problem != LocalServiceProblem.DENIED && problem != LocalServiceProblem.INVALID_INPUT,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                code = "POS-ADM-020",
                screen = "role.template.editor.section",
            )
        }
        ws.rejectedCode?.let { code ->
            Notice(
                text = roleRejectionMessage(code),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                code = "POS-ADM-019",
                screen = "role.template.editor.section",
            )
        }

        Text(
            posText(Res.string.pos_w19_adm_apply_role_preset_en, Res.string.pos_w19_adm_apply_role_preset_ar),
            style = MaterialTheme.typography.labelMedium,
            color = Muted,
        )
        PosChipGroup(horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
            PosChip(
                selected = selectedPreset == null,
                enabled = enabled,
                onClick = { selectedTemplateId = null },
                label = currentPermissionsLabel,
            )
            selectableTemplates.forEach { template ->
                PosChip(
                    selected = template.templateId == selectedPreset?.templateId,
                    enabled = enabled,
                    onClick = { selectedTemplateId = template.templateId },
                    label = localizedRoleTemplateDisplayName(template.displayName, language, fallbackTemplateName),
                )
            }
        }

        if (diff.hasChanges) {
            Notice(
                text = posText(
                    Res.string.pos_w19_adm_preset_diff_summary_en,
                    Res.string.pos_w19_adm_preset_diff_summary_ar,
                    language.digits(diff.added.size.toString()),
                    language.digits(diff.removed.size.toString()),
                ),
                info = true,
            )
        } else {
            StatusPill(
                text = posText(Res.string.pos_w19_adm_preset_no_changes_en, Res.string.pos_w19_adm_preset_no_changes_ar),
                info = true,
            )
        }

        val allowGrants = remember(activeTemplate) { activeTemplate.grants.filter { it.effect == GrantEffect.ALLOW } }
        if (allowGrants.isNotEmpty()) {
            HorizontalDivider(color = Outline)
            val toggleItems = remember(allowGrants, revokedPermissions) {
                allowGrants.map { grant ->
                    val perm = Permission(grant.action, grant.verb)
                    PermissionToggleItem(
                        id = perm,
                        action = grant.action,
                        verb = grant.verb,
                        checked = perm !in revokedPermissions,
                        payload = perm,
                    )
                }
            }
            GroupedPermissionsToggleGrid(
                items = toggleItems,
                enabled = enabled,
                onToggle = { perm, allowed ->
                    revokedPermissions = if (allowed) revokedPermissions - perm else revokedPermissions + perm
                },
                onToggleCategory = { categoryPerms, allowAll ->
                    revokedPermissions = if (allowAll) {
                        revokedPermissions - categoryPerms.toSet()
                    } else {
                        revokedPermissions + categoryPerms
                    }
                },
                showSearch = allowGrants.size > 10,
            )
            HorizontalDivider(color = Outline)
        }

        val canIncrementRevision = detail.policy.revision.value < Long.MAX_VALUE
        val previewCount = remember(activeTemplate, revokedPermissions, detail.policy.revision) {
            if (!canIncrementRevision) null else runCatching {
                BranchRolePolicyComposerV1.composeNextPolicy(
                    scope = view.scope,
                    actorId = detail.account.actorId,
                    previousPolicyRevision = detail.policy.revision,
                    roleTemplate = activeTemplate,
                    revokedPermissions = revokedPermissions,
                    throttlePolicy = detail.policy.throttlePolicy,
                    employeeCreationConfiguration = detail.policy.employeeCreationConfiguration,
                ).grants.size
            }.getOrNull()
        }
        Text(
            posText(
                Res.string.pos_admin_active_permissions_selected_max_conc_en,
                Res.string.pos_admin_active_permissions_selected_max_conc_ar,
                language.digits((previewCount ?: 0).toString()),
                language.digits(activeTemplate.maximumConcurrentSessions.toString()),
                language.digits((previewCount ?: 0).toString()),
                language.digits(activeTemplate.maximumConcurrentSessions.toString()),
            ),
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
                    template = activeTemplate,
                    revokedPermissions = revokedPermissions,
                )
            },
            enabled = enabled && canIncrementRevision && previewCount != null,
            modifier = Modifier.fillMaxWidth(),
        )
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
private fun roleRejectionMessage(code: String): String = when {
    code.contains("REVISION", ignoreCase = true) || code.contains("CONFLICT", ignoreCase = true) ->
        posText(Res.string.pos_w19_adm_role_err_revision_en, Res.string.pos_w19_adm_role_err_revision_ar)
    code.contains("ESCALATION", ignoreCase = true) || code.contains("SELF", ignoreCase = true) ->
        posText(Res.string.pos_w19_adm_role_err_escalation_en, Res.string.pos_w19_adm_role_err_escalation_ar)
    else ->
        posText(Res.string.pos_w19_adm_role_err_generic_en, Res.string.pos_w19_adm_role_err_generic_ar)
}
