package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAdministrationController
import com.ukkera.pos.app.LocalAdministrationWorkspace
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

    RoleEditorCard {
        SectionHeading(
            roleText("Role templates", "قوالب الأدوار"),
            roleText(
                "Create and customize reusable store role templates with explicit permissions and monetary ceilings. The Master enforces every change.",
                "أنشئ قوالب أدوار قابلة للتخصيص للفرع بصلاحيات وسقوف مالية صريحة. يتحقق الجهاز الرئيسي من كل تغيير.",
            ),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.refreshRoleTemplates(token, ws.includeArchived) },
                enabled = enabled,
                modifier = Modifier.touchTarget(),
            ) { Text(roleText("Refresh templates", "تحديث القوالب")) }
            OutlinedButton(
                onClick = { controller.refreshRoleTemplates(token, !ws.includeArchived) },
                enabled = enabled,
                modifier = Modifier.touchTarget(),
            ) {
                Text(
                    if (ws.includeArchived) roleText("Hide archived", "إخفاء المؤرشفة")
                    else roleText("Show archived", "عرض المؤرشفة"),
                )
            }
            Button(
                onClick = { openEditorFrom(null, existing = false) },
                enabled = enabled,
                modifier = Modifier.touchTarget(),
            ) { Text(roleText("New custom template", "قالب مخصص جديد")) }
            OutlinedButton(
                onClick = { openEditorFrom(BranchRoleTemplateDefaultsV1.cashierTemplate(DomainId.random()), existing = false) },
                enabled = enabled,
                modifier = Modifier.touchTarget(),
            ) { Text(roleText("Start from Cashier", "بدء من قالب الكاشير")) }
            OutlinedButton(
                onClick = { openEditorFrom(BranchRoleTemplateDefaultsV1.branchManagerTemplate(DomainId.random()), existing = false) },
                enabled = enabled,
                modifier = Modifier.touchTarget(),
            ) { Text(roleText("Start from Manager", "بدء من قالب المدير")) }
        }

        ws.problem?.let { Notice(localProblem(it), caution = true) }
        ws.rejectedCode?.let { code ->
            Notice(roleText("Role template change rejected by Master: $code", "رفض الجهاز الرئيسي تعديل قالب الدور: $code"), caution = true)
        }
        ws.lastSavedTemplateId?.let { savedId ->
            Notice(roleText("Saved role template ${savedId.value}.", "تم حفظ قالب الدور ${savedId.value}."))
        }

        if (ws.loaded && ws.templates.isEmpty()) {
            Notice(roleText("No role templates saved in this branch yet. Start from a starter or create a custom template.", "لا توجد قوالب أدوار محفوظة في هذا الفرع بعد. ابدأ بقالب ابتدائي أو أنشئ قالبًا مخصصًا."))
        }

        ws.templates.forEach { template ->
            RoleEditorCard {
                Text(
                    "${template.displayName} (rev ${template.revision.value})" +
                        if (template.archived) roleText(" · Archived", " · مؤرشف") else "",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    roleText(
                        "${template.grants.size} grants · max sessions ${template.maximumConcurrentSessions} · approval ${template.approvalValidityMillis / 1000}s",
                        "${template.grants.size} صلاحية · أقصى جلسات ${template.maximumConcurrentSessions} · صلاحية الاعتماد ${template.approvalValidityMillis / 1000}ث",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!template.archived) {
                        OutlinedButton(
                            onClick = { openEditorFrom(template, existing = true) },
                            enabled = enabled,
                            modifier = Modifier.touchTarget(),
                        ) { Text(roleText("Edit template", "تعديل القالب")) }
                        OutlinedButton(
                            onClick = { controller.archiveRoleTemplate(token, template.templateId, template.revision) },
                            enabled = enabled,
                            modifier = Modifier.touchTarget(),
                        ) { Text(roleText("Archive", "أرشفة")) }
                    }
                }
            }
        }

        if (editorOpen) {
            RoleEditorCard {
                SectionHeading(
                    if (editingExisting != null) roleText("Edit role template", "تعديل قالب الدور")
                    else roleText("New role template", "قالب دور جديد"),
                )
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { if (it.length <= 128) draftName = it },
                    singleLine = true,
                    enabled = enabled,
                    label = { Text(roleText("Template name", "اسم القالب")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = draftSessions,
                        onValueChange = { if (it.length <= 2) draftSessions = it.filter(Char::isDigit) },
                        singleLine = true,
                        enabled = enabled,
                        label = { Text(roleText("Max sessions (1–16)", "أقصى جلسات (1–16)")) },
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

                Text(roleText("Add or replace permission grant", "إضافة أو استبدال صلاحية"), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    localActions.forEach { action ->
                        FilterChip(
                            selected = selectedAction == action,
                            onClick = { selectedAction = action },
                            label = { Text(action.name) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PermissionVerb.entries.forEach { verb ->
                        FilterChip(
                            selected = selectedVerb == verb,
                            onClick = { selectedVerb = verb },
                            label = { Text(verb.name) },
                        )
                    }
                    GrantEffect.entries.forEach { effect ->
                        FilterChip(
                            selected = selectedEffect == effect,
                            onClick = { selectedEffect = effect },
                            label = { Text(effect.name) },
                        )
                    }
                    OwnerAccess.entries.forEach { access ->
                        FilterChip(
                            selected = selectedOwnerAccess == access,
                            onClick = { selectedOwnerAccess = access },
                            label = { Text(access.name) },
                        )
                    }
                }

                val limits = selectedAction.requiredLimits
                if (selectedEffect == GrantEffect.ALLOW && limits != RequiredLimits.NONE) {
                    RoleCheckRow(
                        label = roleText("Explicit no monetary ceiling (EGP)", "سقف مالي غير محدود صراحةً (EGP)"),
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
                                label = { Text(roleText("Max % (basis points, 0–10000)", "أقصى نسبة (نقطة أساس 0–10000)")) },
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
                    modifier = Modifier.touchTarget(),
                ) { Text(roleText("Add / update grant", "إضافة / تحديث الصلاحية")) }

                Text(
                    roleText("Template grants (${draftGrants.size})", "صلاحيات القالب (${draftGrants.size})"),
                    style = MaterialTheme.typography.titleSmall,
                )
                draftGrants.forEach { grant ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val ceilingLabel = when {
                            grant.noMonetaryCeilingCurrency != null -> "NO_CEILING(${grant.noMonetaryCeilingCurrency})"
                            grant.maximumAmountMinor != null -> "${grant.maximumAmountMinor} ${grant.maximumAmountCurrency}"
                            else -> "—"
                        }
                        val pctLabel = grant.maximumPercentageBasisPoints?.let { " · ${it}bps" }.orEmpty()
                        Text(
                            "${grant.effect} ${grant.action}/${grant.verb} (${grant.ownerAccess}) · $ceilingLabel$pctLabel",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { draftGrants = draftGrants.filterNot { it.action == grant.action && it.verb == grant.verb } },
                            enabled = enabled,
                        ) { Text(roleText("Remove", "إزالة")) }
                    }
                }

                draftValidationError?.let { Notice(it, caution = true) }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            try {
                                val existing = editingExisting
                                val nextRevision = existing?.revision?.next() ?: Revision(1)
                                val sessions = draftSessions.toIntOrNull()
                                    ?: throw IllegalArgumentException("Max sessions must be 1..16")
                                val approvalMs = draftApprovalMs.toLongOrNull()
                                    ?: throw IllegalArgumentException("Approval validity must be 1..600000 ms")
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
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(
                            if (editingExisting != null) roleText("Save template update", "حفظ تحديث القالب")
                            else roleText("Create role template", "إنشاء قالب الدور"),
                        )
                    }
                    OutlinedButton(
                        onClick = { editorOpen = false; draftValidationError = null },
                        enabled = enabled,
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
                "Self-escalation is forbidden: you cannot edit your own activated policy.",
                "يُمنع رفع الصلاحيات الذاتي: لا يمكنك تعديل سياستك المفعّلة.",
            ),
            caution = true,
        )
        return
    }
    val ws = state.roleTemplates
    val activeTemplates = remember(ws.templates) { ws.templates.filterNot { it.archived } }
    val enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput
    var selectedTemplateId by remember(detail.account.actorId, activeTemplates) {
        mutableStateOf(activeTemplates.firstOrNull()?.templateId)
    }
    val selectedTemplate = activeTemplates.firstOrNull { it.templateId == selectedTemplateId }
    var revokedPermissions by remember(detail.account.actorId, selectedTemplateId) {
        mutableStateOf<Set<Permission>>(emptySet())
    }

    RoleEditorCard {
        SectionHeading(
            roleText("Live employee policy editor", "محرر سياسة الموظف المباشر"),
            roleText(
                "Apply an active store role template live to ${detail.account.login.value} (current rev ${detail.policy.revision.value}). Master non-escalation rules always apply.",
                "طبّق قالب دور نشط مباشرةً على ${detail.account.login.value} (المراجعة الحالية ${detail.policy.revision.value}). تسري قواعد عدم التصعيد على الجهاز الرئيسي دائمًا.",
            ),
        )
        if (ws.lastPolicyUpdateActorId == detail.account.actorId && ws.lastPolicyUpdateEventId != null) {
            Notice(
                roleText(
                    "Policy updated live to revision ${ws.lastPolicyUpdateRevision?.value} (event ${ws.lastPolicyUpdateEventId.value}).",
                    "تم تحديث السياسة مباشرةً إلى المراجعة ${ws.lastPolicyUpdateRevision?.value} (حدث ${ws.lastPolicyUpdateEventId.value}).",
                ),
            )
        }
        if (activeTemplates.isEmpty()) {
            Notice(
                roleText(
                    "Create an active role template above before applying a policy live.",
                    "أنشئ قالب دور نشط أعلاه قبل تطبيق السياسة مباشرةً.",
                ),
            )
            return@RoleEditorCard
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            activeTemplates.forEach { template ->
                FilterChip(
                    selected = template.templateId == selectedTemplateId,
                    onClick = { selectedTemplateId = template.templateId },
                    label = { Text("${template.displayName} (rev ${template.revision.value})") },
                )
            }
        }

        if (selectedTemplate != null) {
            val allowGrants = remember(selectedTemplate) { selectedTemplate.grants.filter { it.effect == GrantEffect.ALLOW } }
            if (allowGrants.isNotEmpty()) {
                Text(
                    roleText("Optional per-employee permission removals:", "استثناءات اختيارية لهذا الموظف:"),
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    allowGrants.forEach { grant ->
                        val perm = Permission(grant.action, grant.verb)
                        val isRevoked = perm in revokedPermissions
                        FilterChip(
                            selected = !isRevoked,
                            onClick = {
                                revokedPermissions = if (isRevoked) revokedPermissions - perm else revokedPermissions + perm
                            },
                            label = { Text("${grant.action.name}/${grant.verb.name}") },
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
            val nextRevDisplay = if (canIncrementRevision) detail.policy.revision.next().value.toString() else "MAX"
            Text(
                roleText(
                    "Next policy revision: $nextRevDisplay · effective grants: ${previewCount ?: 0} · max sessions: ${selectedTemplate.maximumConcurrentSessions}",
                    "مراجعة السياسة التالية: $nextRevDisplay · الصلاحيات الفعلية: ${previewCount ?: 0} · أقصى جلسات: ${selectedTemplate.maximumConcurrentSessions}",
                ),
                style = MaterialTheme.typography.bodySmall,
            )

            Button(
                onClick = {
                    controller.applyRoleTemplateToSelectedEmployee(
                        token = token,
                        displayed = view,
                        template = selectedTemplate,
                        revokedPermissions = revokedPermissions,
                    )
                },
                enabled = enabled && canIncrementRevision && previewCount != null,
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(roleText("Apply role template live", "تطبيق قالب الدور مباشرةً"))
            }
        }
    }
}

@Composable
private fun RoleEditorCard(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun RoleCheckRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().touchTarget().toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Text(label, Modifier.weight(1f))
    }
}

@Composable
private fun roleText(english: String, arabic: String): String =
    LocalAppLanguage.current.text(LocalText(english, arabic))
