package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationController
import com.ukkera.pos.app.LocalAdministrationWorkspace
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.navigation.NavigationToken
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
import com.ukkera.pos.types.Revision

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
    val ws = state.roleTemplates
    val enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput
    var editingExisting by remember { mutableStateOf<BranchRoleTemplateV1?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var draftId by remember { mutableStateOf(DomainId.random()) }
    var draftName by remember { mutableStateOf("") }
    var draftSessions by remember { mutableStateOf("1") }
    var draftApprovalMs by remember { mutableStateOf("60000") }
    var draftGrants by remember { mutableStateOf<List<BranchRoleGrantTemplateV1>>(emptyList()) }
    var draftValidationError by remember { mutableStateOf<String?>(null) }

    // Inline grant-adder fields
    val localActions = remember { SecurityAction.entries.filter(BranchRolePolicyComposerV1::isLocalRealmAction) }
    var selectedAction by remember { mutableStateOf(SecurityAction.ORDER_CREATE) }
    var selectedVerb by remember { mutableStateOf(PermissionVerb.PERFORM) }
    var selectedEffect by remember { mutableStateOf(GrantEffect.ALLOW) }
    var selectedOwnerAccess by remember { mutableStateOf(OwnerAccess.OWN_ONLY) }
    var useNoCeiling by remember { mutableStateOf(false) }
    var maxAmountMinorText by remember { mutableStateOf("500000") }
    var maxPercentBpsText by remember { mutableStateOf("2500") }

    fun openEditorFrom(template: BranchRoleTemplateV1?, existing: Boolean) {
        editingExisting = if (existing) template else null
        draftId = template?.templateId ?: DomainId.random()
        draftName = template?.displayName.orEmpty()
        draftSessions = (template?.maximumConcurrentSessions ?: 1).toString()
        draftApprovalMs = (template?.approvalValidityMillis ?: 60_000L).toString()
        draftGrants = template?.grants.orEmpty()
        draftValidationError = null
        editorOpen = true
    }

    PosCard {
        CardHeading(
            title = roleText("Role templates", "قوالب الأدوار"),
            subtitle = roleText(
                "Set permissions and spending limits for each role.",
                "حدد صلاحيات كل دور وحدود الإنفاق.",
            ),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PosPrimaryButton(
                text = roleText("New custom template", "قالب مخصص جديد"),
                glyph = Glyph.PLUS,
                onClick = { openEditorFrom(null, existing = false) },
                enabled = enabled,
            )
            OutlinedButton(
                onClick = { openEditorFrom(BranchRoleTemplateDefaultsV1.cashierTemplate(DomainId.random()), existing = false) },
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) { Text(roleText("Start from Cashier", "بدء من قالب الكاشير")) }
            OutlinedButton(
                onClick = { openEditorFrom(BranchRoleTemplateDefaultsV1.branchManagerTemplate(DomainId.random()), existing = false) },
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) { Text(roleText("Start from Manager", "بدء من قالب المدير")) }
            OutlinedButton(
                onClick = { controller.refreshRoleTemplates(token, ws.includeArchived) },
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) { Text(roleText("Refresh templates", "تحديث القوالب")) }
            OutlinedButton(
                onClick = { controller.refreshRoleTemplates(token, !ws.includeArchived) },
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(
                    if (ws.includeArchived) roleText("Hide archived", "إخفاء المؤرشفة")
                    else roleText("Show archived", "عرض المؤرشفة"),
                )
            }
        }

        if (state.working) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        ws.problem?.let {
            Notice(
                localProblem(it),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        ws.rejectedCode?.let { code ->
            Notice(
                roleRejectionMessage(code),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        ws.lastSavedTemplateId?.let { savedId ->
            Notice(
                roleText(
                    "Saved role template ${savedId.value}.",
                    "تم حفظ قالب الدور ${BilingualRtlFormatting.isolateCode(savedId.value)}.",
                ),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (ws.loaded && ws.templates.isEmpty()) {
            PosEmptyState(
                glyph = Glyph.SHIELD,
                title = roleText("No role templates saved yet", "لا توجد قوالب أدوار محفوظة بعد"),
                subtitle = roleText(
                    "Start from Cashier or Manager starter templates, or create a custom template.",
                    "ابدأ بقالب الكاشير أو المدير الابتدائي أو أنشئ قالبًا مخصصًا.",
                ),
            )
        }

        ws.templates.forEach { template ->
            PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        template.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(
                            text = "${roleText("rev", "مراجعة")} ${BilingualRtlFormatting.isolateCode(template.revision.value.toString())}",
                            info = true,
                        )
                        if (template.archived) {
                            StatusPill(
                                text = roleText("Archived", "مؤرشف"),
                                caution = true,
                            )
                        }
                    }
                }
                Text(
                    roleText(
                        "${template.grants.size} grants · max sessions ${template.maximumConcurrentSessions} · approval ${template.approvalValidityMillis / 1000}s",
                        "${BilingualRtlFormatting.isolateCode(template.grants.size.toString())} صلاحية · أقصى جلسات ${BilingualRtlFormatting.isolateCode(template.maximumConcurrentSessions.toString())} · صلاحية الاعتماد ${BilingualRtlFormatting.isolateCode("${template.approvalValidityMillis / 1000}s")}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                if (!template.archived) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { openEditorFrom(template, existing = true) },
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) { Text(roleText("Edit template", "تعديل القالب")) }
                        OutlinedButton(
                            onClick = { controller.archiveRoleTemplate(token, template.templateId, template.revision) },
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) { Text(roleText("Archive", "أرشفة")) }
                    }
                }
            }
        }

        if (editorOpen) {
            PosCard(padding = PaddingValues(16.dp)) {
                CardHeading(
                    title = if (editingExisting != null) {
                        roleText("Edit role template", "تعديل قالب الدور")
                    } else {
                        roleText("New role template", "قالب دور جديد")
                    },
                )
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { if (it.length <= 128) draftName = it },
                    singleLine = true,
                    enabled = enabled,
                    label = { Text(roleText("Template name", "اسم القالب")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = draftSessions,
                        onValueChange = { if (it.length <= 2) draftSessions = it.filter(Char::isDigit) },
                        singleLine = true,
                        enabled = enabled,
                        label = { Text(roleText("Max sessions (1–16)", "أقصى جلسات (${BilingualRtlFormatting.isolateCode("1–16")})")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draftApprovalMs,
                        onValueChange = { if (it.length <= 6) draftApprovalMs = it.filter(Char::isDigit) },
                        singleLine = true,
                        enabled = enabled,
                        label = { Text(roleText("Approval validity (ms)", "صلاحية الاعتماد (مللي ثانية)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                HorizontalDivider(color = Outline)
                Text(
                    roleText("Add or replace permission grant", "إضافة أو استبدال صلاحية"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )

                // Group 1: Action
                PosCard(subtle = true, padding = PaddingValues(12.dp)) {
                    Text(roleText("Action", "الإجراء"), style = MaterialTheme.typography.labelMedium, color = Muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        localActions.forEach { action ->
                            PosChip(
                                selected = selectedAction == action,
                                enabled = enabled,
                                onClick = { selectedAction = action },
                                label = BilingualRtlFormatting.isolateCode(action.name),
                            )
                        }
                    }

                    HorizontalDivider(color = Outline)
                    Text(roleText("Verb, effect & ownership scope", "العملية والأثر ونطاق الملكية"), style = MaterialTheme.typography.labelMedium, color = Muted)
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
                        RoleCheckRow(
                            label = roleText(
                                "Explicit no monetary ceiling (EGP)",
                                "سقف مالي غير محدود صراحةً (${BilingualRtlFormatting.isolateCode("EGP")})",
                            ),
                            checked = useNoCeiling,
                            enabled = enabled,
                        ) { useNoCeiling = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (!useNoCeiling) {
                                OutlinedTextField(
                                    value = maxAmountMinorText,
                                    onValueChange = { if (it.length <= 12) maxAmountMinorText = it.filter(Char::isDigit) },
                                    singleLine = true,
                                    enabled = enabled,
                                    label = { Text(roleText("Max amount (minor EGP)", "أقصى مبلغ (قرش)")) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (limits == RequiredLimits.AMOUNT_AND_PERCENTAGE) {
                                OutlinedTextField(
                                    value = maxPercentBpsText,
                                    onValueChange = { if (it.length <= 5) maxPercentBpsText = it.filter(Char::isDigit) },
                                    singleLine = true,
                                    enabled = enabled,
                                    label = { Text(roleText("Max % (basis points, 0–10000)", "أقصى نسبة (نقطة أساس ${BilingualRtlFormatting.isolateCode("0–10000")})")) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            try {
                                val needsAmount = selectedEffect == GrantEffect.ALLOW && limits != RequiredLimits.NONE
                                val needsPct = selectedEffect == GrantEffect.ALLOW && limits == RequiredLimits.AMOUNT_AND_PERCENTAGE
                                val amountMinor = if (needsAmount && !useNoCeiling) maxAmountMinorText.toLongOrNull() else null
                                val pctBps = if (needsPct) maxPercentBpsText.toIntOrNull() else null
                                val grant = BranchRoleGrantTemplateV1(
                                    action = selectedAction,
                                    verb = selectedVerb,
                                    effect = selectedEffect,
                                    ownerAccess = selectedOwnerAccess,
                                    maximumAmountCurrency = if (amountMinor != null) Currency.EGP else null,
                                    maximumAmountMinor = amountMinor,
                                    noMonetaryCeilingCurrency = if (needsAmount && useNoCeiling) Currency.EGP else null,
                                    maximumPercentageBasisPoints = pctBps,
                                )
                                draftGrants = draftGrants.filterNot { it.action == grant.action && it.verb == grant.verb } + grant
                                draftValidationError = null
                            } catch (error: IllegalArgumentException) {
                                draftValidationError = error.message
                            }
                        },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) { Text(roleText("Add / update grant", "إضافة / تحديث الصلاحية")) }
                }

                Text(
                    roleText(
                        "Template grants (${draftGrants.size})",
                        "صلاحيات القالب (${BilingualRtlFormatting.isolateCode(draftGrants.size.toString())})",
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    draftGrants.forEach { grant ->
                        PosCard(subtle = true, padding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val ceilingLabel = when {
                                    grant.noMonetaryCeilingCurrency != null -> roleText(
                                        "NO_CEILING(${grant.noMonetaryCeilingCurrency})",
                                        "بدون سقف (${BilingualRtlFormatting.isolateCode(grant.noMonetaryCeilingCurrency.toString())})",
                                    )
                                    grant.maximumAmountMinor != null -> BilingualRtlFormatting.isolateCode(
                                        "${grant.maximumAmountMinor} ${grant.maximumAmountCurrency}",
                                    )
                                    else -> "—"
                                }
                                val pctLabel = grant.maximumPercentageBasisPoints?.let {
                                    " · ${BilingualRtlFormatting.isolateCode("${it}bps")}"
                                }.orEmpty()
                                Text(
                                    "${effectLabel(grant.effect)} ${BilingualRtlFormatting.isolateCode("${grant.action}/${grant.verb}")} (${ownerAccessLabel(grant.ownerAccess)}) · $ceilingLabel$pctLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = { draftGrants = draftGrants.filterNot { it.action == grant.action && it.verb == grant.verb } },
                                    enabled = enabled,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) { Text(roleText("Remove", "إزالة")) }
                            }
                        }
                    }
                }

                draftValidationError?.let {
                    Notice(
                        it,
                        caution = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }

                val invalidSessionsText = roleText(
                    "Max sessions must be between 1 and 16.",
                    "يجب أن يكون أقصى عدد جلسات بين ${BilingualRtlFormatting.isolateCode("1")} و${BilingualRtlFormatting.isolateCode("16")}.",
                )
                val invalidApprovalText = roleText(
                    "Approval validity must be between 1 and 600000 ms.",
                    "يجب أن تكون صلاحية الاعتماد بين ${BilingualRtlFormatting.isolateCode("1")} و${BilingualRtlFormatting.isolateCode("600000")} مللي ثانية.",
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = if (editingExisting != null) {
                            roleText("Save template update", "حفظ تحديث القالب")
                        } else {
                            roleText("Create role template", "إنشاء قالب الدور")
                        },
                        glyph = Glyph.CHECK,
                        onClick = {
                            try {
                                val existing = editingExisting
                                val nextRevision = existing?.revision?.next() ?: Revision(1)
                                val sessions = draftSessions.toIntOrNull()
                                    ?: throw IllegalArgumentException(invalidSessionsText)
                                val approvalMs = draftApprovalMs.toLongOrNull()
                                    ?: throw IllegalArgumentException(invalidApprovalText)
                                val template = BranchRoleTemplateV1(
                                    templateId = existing?.templateId ?: draftId,
                                    displayName = draftName.trim(),
                                    revision = nextRevision,
                                    grants = draftGrants,
                                    maximumConcurrentSessions = sessions,
                                    approvalValidityMillis = approvalMs,
                                    namedSelfApprovalActions = existing?.namedSelfApprovalActions.orEmpty(),
                                    archived = false,
                                )
                                draftValidationError = null
                                controller.saveRoleTemplate(token, template, expectedRevision = existing?.revision)
                                editorOpen = false
                            } catch (error: IllegalArgumentException) {
                                draftValidationError = error.message
                            }
                        },
                        enabled = enabled && draftName.isNotBlank(),
                    )
                    OutlinedButton(
                        onClick = { editorOpen = false; draftValidationError = null },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) { Text(roleText("Cancel", "إلغاء")) }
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
            roleText(
                "You cannot edit your own permissions (Master non-escalation protection).",
                "لا يمكنك تعديل صلاحياتك بنفسك (حماية عدم التصعيد على الجهاز الرئيسي).",
            ),
            info = true,
        )
        return
    }
    val ws = state.roleTemplates
    val customTemplates = remember(ws.templates) { ws.templates.filterNot { it.archived } }
    val starterCashier = remember { BranchRoleTemplateDefaultsV1.cashierTemplate(DomainId("00000000-0000-4000-8000-000000000001")) }
    val starterManager = remember { BranchRoleTemplateDefaultsV1.branchManagerTemplate(DomainId("00000000-0000-4000-8000-000000000002")) }
    val selectableTemplates = remember(customTemplates, starterCashier, starterManager) {
        if (customTemplates.isNotEmpty()) customTemplates else listOf(starterCashier, starterManager)
    }
    val enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput
    var selectedTemplateId by remember(detail.account.actorId, selectableTemplates) {
        mutableStateOf(selectableTemplates.firstOrNull()?.templateId)
    }
    val selectedTemplate = selectableTemplates.firstOrNull { it.templateId == selectedTemplateId }
        ?: selectableTemplates.firstOrNull()
    var revokedPermissions by remember(detail.account.actorId, selectedTemplateId) {
        mutableStateOf<Set<Permission>>(emptySet())
    }

    PosCard {
        CardHeading(
            title = roleText("Edit employee permissions", "تعديل صلاحيات الموظف"),
            subtitle = roleText(
                "Pick a role preset for @${detail.account.login.value} and toggle individual permissions. Policy version updates automatically.",
                "اختر دورًا جاهزًا للموظف ${BilingualRtlFormatting.isolateCode("@${detail.account.login.value}")} وعدّل الصلاحيات الفردية. يتحدّث إصدار السياسة تلقائيًا.",
            ),
        )
        if (ws.lastPolicyUpdateActorId == detail.account.actorId && ws.lastPolicyUpdateEventId != null) {
            Notice(
                roleText(
                    "Permissions saved for @${detail.account.login.value}.",
                    "تم حفظ الصلاحيات للموظف ${BilingualRtlFormatting.isolateCode("@${detail.account.login.value}")}.",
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
            )
        }
        ws.rejectedCode?.let { code ->
            Notice(
                text = roleRejectionMessage(code),
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }

        Text(
            roleText("Role preset", "الدور الجاهز"),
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
                        roleText("Included permissions", "الصلاحيات المضمنة"),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                    allowGrants.forEachIndexed { idx, grant ->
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
                roleText(
                    "${previewCount ?: 0} active permissions selected · max ${selectedTemplate.maximumConcurrentSessions} concurrent device(s)",
                    "${BilingualRtlFormatting.isolateCode((previewCount ?: 0).toString())} صلاحية نشطة · بحد أقصى ${BilingualRtlFormatting.isolateCode(selectedTemplate.maximumConcurrentSessions.toString())} جهاز متزامن",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )

            PosPrimaryButton(
                text = roleText("Save permissions", "حفظ الصلاحيات"),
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
        SecurityAction.CATALOG_READ -> roleText("View products & prices", "عرض المنتجات والأسعار")
        SecurityAction.CATALOG_ACTIVATE -> roleText("Publish catalog & prices", "نشر الكتالوج والأسعار")
        SecurityAction.ORDER_CREATE -> roleText("Create & ring up sales", "إنشاء الطلبات والبيع")
        SecurityAction.ORDER_READ -> roleText("View orders", "عرض الطلبات")
        SecurityAction.ORDER_EDIT -> roleText("Edit & modify orders", "تعديل الطلبات")
        SecurityAction.CASH_READ -> roleText("View cash drawer", "عرض درج النقدية")
        SecurityAction.CASH_OPEN -> roleText("Open cash drawer shift", "فتح وردية درج النقدية")
        SecurityAction.CASH_MOVE -> roleText("Record cash in / out", "تسجيل حركة النقد")
        SecurityAction.CASH_TRANSFER -> roleText("Transfer cash", "تحويل النقد")
        SecurityAction.CASH_RECEIVE -> roleText("Receive cash transfer", "استلام تحويل نقدي")
        SecurityAction.CASH_CLOSE -> roleText("Close cash drawer shift", "إغلاق وردية الدرج")
        SecurityAction.CASH_CONFIGURE -> roleText("Configure cash drawer rules", "إعداد قواعد الدرج")
        SecurityAction.TENDER_CONFIGURE -> roleText("Manage payment methods", "إدارة طرق الدفع")
        SecurityAction.COLLECTION_BEGIN -> roleText("Take customer payments", "تحصيل المدفوعات")
        SecurityAction.COLLECTION_ATTEST -> roleText("Confirm card / terminal payments", "تأكيد مدفوعات البطاقة")
        SecurityAction.COLLECTION_FINALIZE -> roleText("Finalize paid sales", "إتمام البيع المدفوع")
        SecurityAction.COLLECTION_FINALIZE_ZERO -> roleText("Complete zero-balance orders", "إتمام الطلبات المجانية")
        SecurityAction.OPERATION_RESULT_RECOVERY -> roleText("Recover interrupted sales", "استعادة العمليات المعلّقة")
        SecurityAction.INVENTORY_QUANTITY_READ -> roleText("View stock quantities", "عرض كميات المخزون")
        SecurityAction.INVENTORY_COST_READ -> roleText("View item cost prices", "عرض أسعار التكلفة")
        SecurityAction.INVENTORY_ADJUST -> roleText("Adjust stock counts", "تسوية وجرد المخزون")
        SecurityAction.OPENING_INVENTORY_APPROVE -> roleText("Approve opening stock", "اعتماد الرصيد الافتتاحي")
        SecurityAction.WAREHOUSE_CONFIGURE -> roleText("Manage stock locations", "إدارة المخازن")
        SecurityAction.PURCHASING_READ -> roleText("View purchase orders", "عرض المشتريات")
        SecurityAction.RETURN_CLAIM -> roleText("Request customer returns", "طلب مرتجعات العملاء")
        SecurityAction.RETURN_RECEIPT_LOOKUP -> roleText("Look up sales receipts", "البحث عن الإيصالات")
        SecurityAction.RETURN_ACCEPT -> roleText("Approve customer returns", "اعتماد المرتجعات")
        SecurityAction.REFUND_RECORD -> roleText("Issue customer refunds", "صرف المبالغ المستردة")
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION -> roleText("Manage branch employees", "إدارة موظفي الفرع")
        SecurityAction.DEVICE_ADMINISTRATION -> roleText("Manage branch devices", "إدارة أجهزة الفرع")
        SecurityAction.MASTER_LIFECYCLE -> roleText("Control Master service", "التحكم في الخادم الرئيسي")
        else -> action.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
    }
    return when (verb) {
        PermissionVerb.APPROVE -> "$base (${roleText("Approve", "اعتماد")})"
        PermissionVerb.ADMINISTER -> "$base (${roleText("Admin", "إدارة")})"
        PermissionVerb.EXPORT -> "$base (${roleText("Export", "تصدير")})"
        else -> base
    }
}

@Composable
private fun RoleCheckRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().touchTarget().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Switch(checked, onCheckedChange = null, enabled = enabled)
        Text(label, Modifier.weight(1f))
    }
}

@Composable
private fun roleText(english: String, arabic: String): String =
    LocalAppLanguage.current.text(LocalText(english, arabic))

@Composable
private fun verbLabel(verb: PermissionVerb): String = when (verb) {
    PermissionVerb.PERFORM -> roleText("Perform", "تنفيذ")
    PermissionVerb.REQUEST -> roleText("Request", "طلب")
    PermissionVerb.APPROVE -> roleText("Approve", "اعتماد")
    PermissionVerb.ADMINISTER -> roleText("Administer", "إدارة")
    PermissionVerb.EXPORT -> roleText("Export", "تصدير")
}

@Composable
private fun effectLabel(effect: GrantEffect): String = when (effect) {
    GrantEffect.ALLOW -> roleText("Allow", "سماح")
    GrantEffect.DENY -> roleText("Deny", "منع")
}

@Composable
private fun ownerAccessLabel(access: OwnerAccess): String = when (access) {
    OwnerAccess.OWN_ONLY -> roleText("Own only", "خاص فقط")
    OwnerAccess.ANY_OWNER -> roleText("Any owner", "الجميع")
}

@Composable
private fun roleRejectionMessage(code: String): String {
    val isolated = BilingualRtlFormatting.isolateCode(code)
    return when {
        code.contains("REVISION", ignoreCase = true) || code.contains("CONFLICT", ignoreCase = true) -> roleText(
            "Role template was modified elsewhere ($code). Refresh templates and retry.",
            "تم تعديل قالب الدور من جلسة أخرى ($isolated). حدّث القوالب وأعد المحاولة.",
        )
        code.contains("ESCALATION", ignoreCase = true) || code.contains("SELF", ignoreCase = true) -> roleText(
            "Policy change refused by Master non-escalation guard ($code).",
            "رفض الجهاز الرئيسي التعديل بموجب قاعدة عدم التصعيد ($isolated).",
        )
        else -> roleText(
            "Role template change rejected by Master ($code).",
            "رفض الجهاز الرئيسي تعديل قالب الدور ($isolated).",
        )
    }
}
