package com.ukkera.pos.app.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.GrantDetails
import com.ukkera.pos.app.ui.InputOutline
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.OnMint
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.SurfaceSubtle
import com.ukkera.pos.app.ui.SurfaceWhite
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.posFilterChipColors
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalApprovalPolicy
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.NoMonetaryCeiling
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.RequiredLimits
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision

/** Unsaved, explicit user selections. No automatic grants, account seed, token or native authority. */
@Composable
internal fun LocalSetupFirstAccountInputs(
    native: LocalSetupNativeView,
    headLogin: String,
    enabled: Boolean,
    prepare: (LocalSetupFirstAccountInput) -> Unit,
) {
    val scope = remember(native.installationId) { BranchScope(native.organizationId, native.companyId, native.branchId) }
    var epoch by remember(native.installationId) { mutableStateOf("0") }
    var invalidEpoch by remember(native.installationId) { mutableStateOf(false) }
    val arabic = LocalAppLanguage.current == AppLanguage.ARABIC

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeading(
                t("Create the first branch employee", "إنشاء حساب أول موظف بالفرع"),
                t(
                    "Set up the first branch employee login and select its exact branch permissions.",
                    "أنشئ معرّف دخول الموظف الأول لهذا الفرع وحدد صلاحياته بدقة.",
                ),
            )
            if (invalidEpoch) {
                Notice(
                    t("Enter the original nonnegative authority epoch.", "أدخل حقبة السلطة الأصلية غير السالبة."),
                    caution = true,
                )
            }
            LocalSetupAccountDefinitionInputs(
                scope = scope,
                actorId = native.firstActorId,
                admittedDeviceIds = setOf(native.deviceId),
                enabled = enabled,
                showStepHeader = true,
                technicalDetails = {
                    ExpandableDetailsSection(
                        title = if (arabic) "تفاصيل التثبيت التقنية" else "Technical installation details",
                        subtitle = if (arabic) "معرّف الفرع والشركة والجهاز وحقبة السلطة"
                        else "Branch ID, company ID, device ID, and authority epoch",
                        initiallyExpanded = false,
                    ) {
                        ReviewField(t("Original company head login", "معرّف رئيس الشركة الأصلي"), headLogin)
                        ReviewField(t("Branch ID", "معرّف الفرع"), native.branchId.value)
                        ReviewField(t("Company ID", "معرّف الشركة"), native.companyId.value)
                        ReviewField(t("First employee ID", "معرّف الموظف الأول"), native.firstActorId.value)
                        ReviewField(t("Only initially admitted device", "الجهاز الوحيد المقبول مبدئيًا"), native.deviceId.value)
                        SetupInput(
                            epoch,
                            { epoch = it; invalidEpoch = false },
                            t(
                                "Original authority epoch (not replacement authority)",
                                "حقبة السلطة الأصلية (ليست تصريح استبدال)",
                            ),
                            enabled,
                            19,
                        )
                    }
                },
            ) { account ->
                val authorityEpoch = try { Revision(epoch.toLong()) } catch (_: Exception) { invalidEpoch = true; null }
                if (authorityEpoch != null) prepare(LocalSetupFirstAccountInput(account, authorityEpoch))
            }
        }
    }
}

/** Shared complete employee definition editor. Selection data never grants native authority. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSetupAccountDefinitionInputs(
    scope: BranchScope,
    actorId: DomainId,
    admittedDeviceIds: Set<DomainId>,
    enabled: Boolean,
    showStepHeader: Boolean = false,
    technicalDetails: (@Composable () -> Unit)? = null,
    prepare: (LocalAccountProvisioning) -> Unit,
) {
    var login by remember(scope, actorId) { mutableStateOf("") }
    var sessions by remember(scope, actorId) { mutableStateOf("1") }
    var accessMinutes by remember(scope, actorId) { mutableStateOf("60") }
    var workHours by remember(scope, actorId) { mutableStateOf("8") }
    var showAdvancedTiming by remember(scope, actorId) { mutableStateOf(false) }
    var freeFailures by remember(scope, actorId) { mutableStateOf("3") }
    var initialDelaySeconds by remember(scope, actorId) { mutableStateOf("1") }
    var maximumDelayMinutes by remember(scope, actorId) { mutableStateOf("15") }
    var attemptTimeoutSeconds by remember(scope, actorId) { mutableStateOf("120") }
    var approvalEnabled by remember(scope, actorId) { mutableStateOf(false) }
    var approvalMinutes by remember(scope, actorId) { mutableStateOf("5") }
    var selfApprovals by remember(scope, actorId) { mutableStateOf("") }
    var grants by remember(scope, actorId) { mutableStateOf<List<PermissionGrant>>(emptyList()) }
    var consent by remember(scope, actorId) { mutableStateOf(false) }
    var invalid by remember(scope, actorId) { mutableStateOf(false) }

    val cardPadding = PaddingValues(16.dp)

    if (showStepHeader) {
        Notice(
            t(
                "No administrator permissions are preselected. Grants apply only to this branch and require separate company-head approval.",
                "لا توجد صلاحيات مدير محددة مسبقًا. تنطبق الصلاحيات على هذا الفرع فقط وتتطلب اعتماد رئيس الشركة.",
            ),
        )
    }

    PosCard(padding = cardPadding) {
        NumberedCardHeading(
            stepNumber = if (showStepHeader) 1 else null,
            title = t("Account", "الحساب"),
            subtitle = t(
                "Enter the exact branch login. Passwords are set on the final approval step.",
                "أدخل اسم الدخول الدقيق للفرع. تُحدد كلمات المرور في خطوة الاعتماد النهائي.",
            ),
            completed = login.isNotBlank(),
        )
        SetupInput(login, { login = it; consent = false }, t("Employee login", "اسم دخول الموظف"), enabled, 128)
    }

    PosCard(padding = cardPadding) {
        NumberedCardHeading(
            stepNumber = if (showStepHeader) 2 else null,
            title = t("Permissions", "صلاحيات الموظف"),
            subtitle = t(
                "Select starter permission sets or add individual grants. No privileges are preselected.",
                "اختر قوائم صلاحيات أولية أو أضف صلاحيات فردية. لا توجد صلاحيات محددة مسبقًا.",
            ),
            completed = grants.isNotEmpty(),
        )
        FirstAccountPermissionPresets(scope, actorId, grants, enabled) { additions ->
            grants = grants + additions.filter { addition -> grants.none { old -> old.permission == addition.permission } }
            consent = false
        }
        if (grants.isEmpty()) {
            Notice(
                t(
                    "No grants selected yet. Choose at least one preset above before review, or explicitly approve a no-access account.",
                    "لم تُحدَّد صلاحيات بعد. اختر قائمة واحدة على الأقل أعلاه قبل المراجعة، أو اعتمد صراحةً حسابًا بلا وصول.",
                ),
                caution = true,
            )
        }
        if (grants.isNotEmpty()) {
            HorizontalDivider(color = Outline)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                grants.forEachIndexed { index, grant ->
                    GrantDetails(index, grant)
                    OutlinedButton(
                        onClick = { grants = grants.filterIndexed { i, _ -> i != index }; consent = false },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(t("Remove grant", "إزالة الصلاحية") + " ${index + 1}")
                    }
                }
            }
        }
        ExpandableDetailsSection(
            title = t("Add an individual custom grant", "إضافة صلاحية فردية مخصصة"),
            subtitle = t(
                "Configure a single action, ownership scope, and custom limit",
                "تحديد إجراء واحد ونطاق ملكية وحد مخصص",
            ),
            initiallyExpanded = false,
        ) {
            LocalSetupGrantInput(scope, actorId, enabled && grants.size < 1024, humanFriendlyUnits = true) {
                grants = grants + it
                consent = false
            }
        }
    }

    PosCard(padding = cardPadding) {
        CardHeading(
            t("Local session and authentication policy", "سياسة الجلسة والتحقق المحلي"),
            t(
                "Defaults: 60 min access, 8 hr shift, 3 login attempts before lockout.",
                "الافتراضي: 60 دقيقة للوصول، وردية 8 ساعات، و3 محاولات دخول قبل التأخير.",
            ),
        )
        SetupInput(sessions, { sessions = it; consent = false }, t("Maximum concurrent sessions (1–16)", "أقصى جلسات متزامنة (1–16)"), enabled, 2)
        SetupInput(accessMinutes, { accessMinutes = it; consent = false }, t("Access session duration (minutes, e.g. 60)", "مدة جلسة الوصول (بالدقائق، مثل 60)"), enabled, 5)
        SetupInput(workHours, { workHours = it; consent = false }, t("Work shift duration (hours, e.g. 8; at least access duration)", "مدة وردية العمل (بالساعات، مثل 8؛ لا تقل عن مدة الوصول)"), enabled, 3)
        OutlinedButton(
            onClick = { showAdvancedTiming = !showAdvancedTiming },
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.touchTarget(),
        ) {
            Text(
                if (showAdvancedTiming) t("Hide advanced lockout & timeout timings", "إخفاء توقيتات القفل والمهل المتقدمة")
                else t("Customize lockout & timeout timings (advanced)", "تخصيص توقيتات القفل والمهل (متقدم)"),
            )
        }
        if (showAdvancedTiming) {
            SetupInput(freeFailures, { freeFailures = it; consent = false }, t("Free failed attempts before lockout (0–5)", "المحاولات الفاشلة قبل التأخير (0–5)"), enabled, 1)
            SetupInput(initialDelaySeconds, { initialDelaySeconds = it; consent = false }, t("Initial lockout delay (seconds, 1–60)", "التأخير الأولي بعد الفشل (بالثواني، 1–60)"), enabled, 3)
            SetupInput(maximumDelayMinutes, { maximumDelayMinutes = it; consent = false }, t("Maximum lockout delay (minutes, 1–1440)", "أقصى تأخير بعد الفشل (بالدقائق، 1–1440)"), enabled, 5)
            SetupInput(attemptTimeoutSeconds, { attemptTimeoutSeconds = it; consent = false }, t("Login attempt timeout (seconds, 1–300)", "مهلة محاولة الدخول (بالثواني، 1–300)"), enabled, 4)
        }
        Consent(t("Include an explicit manager-approval policy", "تضمين سياسة صريحة لموافقة المدير"), approvalEnabled, enabled) {
            approvalEnabled = it
            consent = false
        }
        if (approvalEnabled) {
            SetupInput(approvalMinutes, { approvalMinutes = it; consent = false }, t("Manager approval validity (minutes, 1–10)", "صلاحية موافقة المدير (بالدقائق، 1–10)"), enabled, 3)
            SetupLines(selfApprovals, { selfApprovals = it; consent = false }, t("Named self-approval action codes, one per line; empty means none", "رموز إجراءات الموافقة الذاتية، واحد في كل سطر؛ فارغ يعني لا شيء"), enabled, 8192)
        }
    }

    technicalDetails?.invoke()

    PosCard(padding = cardPadding) {
        if (showStepHeader) {
            NumberedCardHeading(
                stepNumber = 3,
                title = t("Review", "المراجعة"),
                subtitle = t(
                    "Confirm these exact selections before company-head approval.",
                    "أكد هذه الاختيارات بدقة قبل اعتماد رئيس الشركة.",
                ),
                completed = consent,
            )
        }
        if (invalid) {
            Notice(
                t(
                    "Check the complete login, durations, throttle and approval fields. The original native owner also checks every field before retaining anything.",
                    "تحقق من المعرف والمدد وحدود التأخير وحقول الموافقة كاملة. يفحص المالك الأصلي كل حقل أيضًا قبل حفظ أي شيء.",
                ),
                caution = true,
            )
        }
        Consent(
            t(
                "Review exactly these selections, with no hidden grants or additional admitted devices",
                "مراجعة هذه الاختيارات بدقة دون صلاحيات خفية أو أجهزة إضافية مقبولة",
            ),
            consent,
            enabled,
        ) { consent = it }
        PosPrimaryButton(
            text = t("Review the COMPLETE account definition", "مراجعة تعريف الحساب الكامل"),
            onClick = {
                val input = try {
                    val accessMs = positiveWhole(accessMinutes) * 60_000L
                    val workMs = positiveWhole(workHours) * 3_600_000L
                    val initialMs = positiveWhole(initialDelaySeconds) * 1_000L
                    val maxDelayMs = positiveWhole(maximumDelayMinutes) * 60_000L
                    val timeoutMs = positiveWhole(attemptTimeoutSeconds) * 1_000L
                    val approval = if (approvalEnabled) {
                        LocalApprovalPolicy(positiveWhole(approvalMinutes) * 60_000L, actionCodes(selfApprovals))
                    } else null
                    val policy = ActivatedLocalPolicy(
                        scope,
                        actorId,
                        Revision(0),
                        grants,
                        LocalSessionPolicy(sessions.trim().toInt()),
                        ThrottlePolicy(freeFailures.trim().toInt(), initialMs, maxDelayMs, timeoutMs),
                        approval,
                    )
                    LocalAccountProvisioning(
                        actorId,
                        LocalLoginIdentifier(login.trim()),
                        policy,
                        LocalTokenPolicy(accessMs, workMs),
                        admittedDeviceIds,
                    )
                } catch (_: Exception) {
                    invalid = true
                    null
                }
                if (input != null) {
                    invalid = false
                    consent = false
                    prepare(input)
                }
            },
            enabled = enabled && consent,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private data class FirstAccountPreset(
    val titleEn: String,
    val titleAr: String,
    val summaryEn: String,
    val summaryAr: String,
    val accessibleEn: String,
    val accessibleAr: String,
    val permissions: List<Permission>,
)

private val firstAccountPresets = listOf(
    FirstAccountPreset(
        titleEn = "Cashier",
        titleAr = "الكاشير",
        summaryEn = "Own sales, payments, and cash drawer.",
        summaryAr = "المبيعات والمدفوعات وصندوق النقد.",
        accessibleEn = "Cashier: own sales and drawer",
        accessibleAr = "الكاشير: مبيعاته ودرجه فقط",
        permissions = listOf(
            SecurityAction.CATALOG_READ, SecurityAction.ORDER_CREATE, SecurityAction.ORDER_READ, SecurityAction.ORDER_EDIT,
            SecurityAction.CASH_READ, SecurityAction.CASH_OPEN, SecurityAction.CASH_MOVE, SecurityAction.CASH_TRANSFER,
            SecurityAction.CASH_RECEIVE, SecurityAction.CASH_CLOSE, SecurityAction.COLLECTION_BEGIN,
            SecurityAction.COLLECTION_ATTEST, SecurityAction.COLLECTION_FINALIZE, SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.OPERATION_RESULT_RECOVERY,
        ).map { Permission(it, PermissionVerb.PERFORM) },
    ),
    FirstAccountPreset(
        titleEn = "Local setup",
        titleAr = "الإعداد المحلي",
        summaryEn = "Catalog, opening stock, locations, drawers, tenders.",
        summaryAr = "الكتالوج والمخزون الافتتاحي والمواقع والأدراج والدفع.",
        accessibleEn = "Local setup: catalog activation, opening-stock approval and cost access, locations, drawers and tenders",
        accessibleAr = "الإعداد المحلي: تفعيل الكتالوج واعتماد المخزون الافتتاحي وقراءة التكلفة والمواقع والأدراج ووسائل الدفع",
        permissions = listOf(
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
    FirstAccountPreset(
        titleEn = "Returns & refunds",
        titleAr = "المرتجعات والاستردادات",
        summaryEn = "Return claims, receipt lookup, and refunds.",
        summaryAr = "المرتجعات والبحث عن الإيصالات والاستردادات.",
        accessibleEn = "Returns & refunds (branch-configurable per employee)",
        accessibleAr = "المرتجعات والاستردادات (قابلة للتخصيص لكل موظف حسب الفرع)",
        permissions = listOf(
            Permission(SecurityAction.RETURN_CLAIM, PermissionVerb.PERFORM),
            Permission(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM),
            Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
            Permission(SecurityAction.REFUND_RECORD, PermissionVerb.PERFORM),
        ),
    ),
    FirstAccountPreset(
        titleEn = "Local administration",
        titleAr = "الإدارة المحلية",
        summaryEn = "Employees, role templates, and device admission.",
        summaryAr = "الموظفون وقوالب الصلاحيات وقبول الأجهزة.",
        accessibleEn = "Local administration: employees, role templates and device admission",
        accessibleAr = "الإدارة المحلية: الموظفون وقوالب الصلاحيات وقبول الأجهزة",
        permissions = listOf(
            Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
            Permission(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER),
            Permission(SecurityAction.MASTER_LIFECYCLE, PermissionVerb.ADMINISTER),
        ),
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirstAccountPermissionPresets(
    scope: BranchScope,
    actor: DomainId,
    grants: List<PermissionGrant>,
    enabled: Boolean,
    add: (List<PermissionGrant>) -> Unit,
) {
    var selected by remember(scope, actor) { mutableStateOf<FirstAccountPreset?>(null) }
    var amount by remember(scope, actor) { mutableStateOf("") }
    var noCeiling by remember(scope, actor) { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val twoColumns = maxWidth >= 520.dp
        if (twoColumns) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                firstAccountPresets.chunked(2).forEach { pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { preset ->
                            PresetChoiceCard(
                                preset = preset,
                                isSelected = selected === preset,
                                alreadyAdded = preset.permissions.all { p -> grants.any { it.permission == p } },
                                enabled = enabled,
                                onSelect = { selected = preset; amount = ""; noCeiling = false },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                firstAccountPresets.forEach { preset ->
                    PresetChoiceCard(
                        preset = preset,
                        isSelected = selected === preset,
                        alreadyAdded = preset.permissions.all { p -> grants.any { it.permission == p } },
                        enabled = enabled,
                        onSelect = { selected = preset; amount = ""; noCeiling = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    val choice = selected ?: return
    val missing = choice.permissions.filter { permission -> grants.none { it.permission == permission } }
    val monetary = missing.any { it.action.requiredLimits != RequiredLimits.NONE }
    val maximum = amount.trim().takeIf { it.isNotEmpty() }?.let { runCatching { parseEgpMajorToMinor(it) }.getOrNull() }
    val limitReady = !monetary || (noCeiling && amount.isEmpty()) || (!noCeiling && maximum != null)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SurfaceSubtle,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                t(choice.titleEn, choice.titleAr),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            choice.permissions.forEach { permission ->
                val existing = grants.any { it.permission == permission }
                Text(
                    "${permission.action.name} · ${permission.verb.name}" + if (existing) {
                        t(" — already listed; unchanged", " — موجودة بالفعل؛ دون تغيير")
                    } else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
            if (monetary) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("1000" to "1,000 EGP", "5000" to "5,000 EGP", "25000" to "25,000 EGP").forEach { (egp, label) ->
                        FilterChip(
                            selected = !noCeiling && amount == egp,
                            enabled = enabled,
                            onClick = { amount = egp; noCeiling = false },
                            colors = posFilterChipColors(),
                            label = { Text(label) },
                            modifier = Modifier.touchTarget(),
                        )
                    }
                    FilterChip(
                        selected = noCeiling,
                        enabled = enabled,
                        onClick = { amount = ""; noCeiling = true },
                        colors = posFilterChipColors(),
                        label = { Text(t("No ceiling", "بلا حد")) },
                        modifier = Modifier.touchTarget(),
                    )
                }
                SetupInput(
                    amount,
                    { amount = it; noCeiling = false },
                    t("Ceiling for EACH added monetary action in EGP (e.g. 5000)", "حد كل إجراء نقدي مضاف بالجنيه المصري (مثل 5000)"),
                    enabled && !noCeiling,
                    19,
                )
                Consent(
                    t(
                        "Explicitly no monetary ceiling for these added actions (EGP only)",
                        "دون حد نقدي صراحةً لهذه الإجراءات المضافة (بالجنيه المصري فقط)",
                    ),
                    noCeiling,
                    enabled,
                ) {
                    noCeiling = it
                    if (it) amount = ""
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (!enabled || selected !== choice || !limitReady || missing.isEmpty() || grants.size + missing.size > 1024) return@OutlinedButton
                        val currentMaximum = amount.trim().takeIf { it.isNotEmpty() }?.let { runCatching { parseEgpMajorToMinor(it) }.getOrNull() }
                        if (monetary && (if (noCeiling) amount.isNotEmpty() else currentMaximum == null)) return@OutlinedButton
                        val monetaryLimits = when {
                            !monetary -> PermissionLimits()
                            noCeiling -> PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP))
                            else -> PermissionLimits(maximumAmount = Money(Currency.EGP, checkNotNull(currentMaximum)))
                        }
                        val additions = missing.map { permission ->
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
                        add(additions)
                        selected = null
                        amount = ""
                        noCeiling = false
                    },
                    enabled = enabled && limitReady && missing.isNotEmpty() && grants.size + missing.size <= 1024,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).touchTarget(),
                ) {
                    val language = LocalAppLanguage.current
                    val countText = grantCountLabel(missing.size, language)
                    Text(t("Add $countText to the review", "إضافة $countText إلى المراجعة"))
                }
                OutlinedButton(
                    onClick = { selected = null; amount = ""; noCeiling = false },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(t("Cancel", "إلغاء"))
                }
            }
        }
    }
}

@Composable
private fun NumberedCardHeading(
    stepNumber: Int?,
    title: String,
    subtitle: String? = null,
    completed: Boolean = false,
) {
    if (stepNumber == null) {
        CardHeading(title, subtitle)
        return
    }
    val language = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            color = if (completed) PrimaryEmerald else Mint,
            shape = CircleShape,
            border = if (completed) null else BorderStroke(1.dp, Color(0xFFA7F3D0)),
            modifier = Modifier.padding(top = 2.dp).size(26.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (completed) {
                    PosIcon(Glyph.CHECK, tint = Color.White, modifier = Modifier.size(14.dp))
                } else {
                    Text(
                        language.digits(stepNumber.toString()),
                        style = MaterialTheme.typography.labelMedium,
                        color = OnMint,
                    )
                }
            }
        }
        CardHeading(title, subtitle, modifier = Modifier.weight(1f))
    }
}

private fun grantCountLabel(count: Int, language: AppLanguage): String =
    if (language == AppLanguage.ARABIC) {
        val digits = language.digits(count.toString())
        when {
            count == 1 -> "صلاحية واحدة"
            count == 2 -> "صلاحيتان"
            count % 100 in 3..10 -> "$digits صلاحيات"
            else -> "$digits صلاحية"
        }
    } else {
        if (count == 1) "1 grant" else "$count grants"
    }

@Composable
private fun PresetChoiceCard(
    preset: FirstAccountPreset,
    isSelected: Boolean,
    alreadyAdded: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    val accessible = t(preset.accessibleEn, preset.accessibleAr)
    val checked = isSelected || alreadyAdded
    val countLabel = if (alreadyAdded) {
        t("Added", "مُضافة")
    } else {
        grantCountLabel(preset.permissions.size, language)
    }
    Surface(
        modifier = modifier
            .heightIn(min = 104.dp)
            .touchTarget()
            .semantics { contentDescription = accessible }
            .clickable(enabled = enabled, role = Role.Button, onClick = onSelect),
        color = if (checked) Color(0xFFECFDF5) else SurfaceWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (checked) 1.5.dp else 1.dp,
            color = if (checked) PrimaryEmerald else Outline,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(20.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = if (checked) PrimaryEmerald else SurfaceWhite,
                    border = if (checked) null else BorderStroke(1.5.dp, InputOutline),
                ) {
                    if (checked) {
                        Box(contentAlignment = Alignment.Center) {
                            PosIcon(Glyph.CHECK, tint = Color.White, modifier = Modifier.size(13.dp))
                        }
                    }
                }
                Text(
                    t(preset.titleEn, preset.titleAr),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (checked) OnMint else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(countLabel, info = !checked)
            }
            Text(
                t(preset.summaryEn, preset.summaryAr),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun positiveWhole(text: String): Long {
    val trimmed = text.trim()
    require(trimmed.isNotEmpty() && trimmed.all { it in '0'..'9' })
    return trimmed.toLong().also { require(it > 0L) }
}

@Composable
internal fun LocalSetupGrantInput(
    scope: BranchScope,
    actor: DomainId,
    enabled: Boolean,
    humanFriendlyUnits: Boolean = false,
    add: (PermissionGrant) -> Unit,
) {
    var action by remember { mutableStateOf(SecurityAction.ORDER_CREATE) }
    var verb by remember { mutableStateOf(PermissionVerb.PERFORM) }
    var effect by remember { mutableStateOf(GrantEffect.ALLOW) }
    var ownerAccess by remember { mutableStateOf(OwnerAccess.OWN_ONLY) }
    var companyScope by remember { mutableStateOf(false) }
    var named by remember { mutableStateOf(true) }
    var targets by remember { mutableStateOf("") }
    var limits by remember { mutableStateOf(SetupLimitsDraft()) }
    var hasCeiling by remember { mutableStateOf(false) }
    var ceiling by remember { mutableStateOf(SetupLimitsDraft()) }
    var invalid by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeading(t("Add one complete grant", "إضافة صلاحية كاملة واحدة"))
        SetupEnumPicker(t("Action code", "رمز الإجراء"), action, firstAccountActions, enabled) { action = it }
        SetupEnumPicker(t("Verb", "نوع الإذن"), verb, PermissionVerb.entries, enabled) { verb = it }
        SetupEnumPicker(t("Effect", "الأثر"), effect, GrantEffect.entries, enabled) { effect = it }
        SetupEnumPicker(t("Owner access", "وصول المالك"), ownerAccess, OwnerAccess.entries, enabled) { ownerAccess = it }
        Consent(t("Company scope instead of only this branch (account remains branch-local)", "نطاق الشركة بدل هذا الفرع فقط (يبقى الحساب محليًا للفرع)"), companyScope, enabled) { companyScope = it }
        Consent(t("Explicitly name only this employee", "تسمية هذا الموظف وحده صراحة"), named, enabled) { named = it }
        SetupLines(targets, { targets = it }, t("Exact target UUIDs, one per line; empty means no target restriction", "معرّفات الأهداف الدقيقة، واحد في كل سطر؛ فارغ يعني عدم تقييد الأهداف"), enabled, 9472)
        LimitsInputs(limits, enabled, humanFriendlyUnits) { limits = it }
        Consent(t("Also impose a delegation ceiling", "فرض حد تفويض أيضًا"), hasCeiling, enabled) { hasCeiling = it }
        if (hasCeiling) LimitsInputs(ceiling, enabled, humanFriendlyUnits) { ceiling = it }
        if (invalid) Notice(t("Check the grant. An allowed monetary action needs an explicit amount or no-ceiling declaration; proportional actions also need a percentage ceiling. Target IDs must be distinct canonical UUIDs.",
            "تحقق من الصلاحية. يحتاج الإجراء النقدي المسموح مبلغًا صريحًا أو إعلان عدم وجود حد؛ وتحتاج الإجراءات النسبية حد نسبة أيضًا. يجب أن تكون معرّفات الأهداف UUID معيارية ومختلفة."), caution = true)
        OutlinedButton(onClick = {
            val grant = try {
                val completeLimits = limits.value(humanFriendlyUnits)
                val completeCeiling = if (hasCeiling) ceiling.value(humanFriendlyUnits) else null
                if (effect == GrantEffect.ALLOW) {
                    requireUsefulLimits(action, completeLimits)
                    completeCeiling?.let { requireUsefulLimits(action, it) }
                }
                PermissionGrant(Permission(action, verb), if (companyScope) scope.company() else scope, effect,
                    completeLimits, ownerAccess, if (named) actor else null, targetIds(targets), completeCeiling)
            } catch (_: Exception) { invalid = true; null }
            if (grant != null) { invalid = false; add(grant) }
        }, enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) {
            Text(t("Add this grant to the review", "إضافة هذه الصلاحية إلى المراجعة"))
        }
    }
}

private data class SetupLimitsDraft(val amount: String = "", val percentage: String = "", val unlimited: Boolean = false) {
    fun value(humanFriendlyUnits: Boolean): PermissionLimits {
        require(!unlimited || amount.isEmpty())
        val money = amount.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            val minor = if (humanFriendlyUnits) parseEgpMajorToMinor(raw) else raw.toLong()
            Money(Currency.EGP, minor)
        }
        val bps = percentage.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            if (humanFriendlyUnits) parsePercentToBasisPoints(raw) else raw.toInt()
        }
        return PermissionLimits(money, bps, if (unlimited) NoMonetaryCeiling(Currency.EGP) else null)
    }
}

internal fun parseEgpMajorToMinor(text: String): Long {
    val trimmed = text.trim()
    require(trimmed.isNotEmpty() && !trimmed.startsWith("-"))
    val minor = ExactDecimal.parse(trimmed, 2).toScaledLongExact(2)
    require(minor >= 0L)
    return minor
}

private fun parsePercentToBasisPoints(text: String): Int {
    val trimmed = text.trim()
    require(trimmed.isNotEmpty() && !trimmed.startsWith("-"))
    val bps = ExactDecimal.parse(trimmed, 2).toScaledLongExact(2)
    require(bps in 0L..10_000L)
    return bps.toInt()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LimitsInputs(
    value: SetupLimitsDraft,
    enabled: Boolean,
    humanFriendlyUnits: Boolean,
    change: (SetupLimitsDraft) -> Unit,
) {
    if (humanFriendlyUnits) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("1000" to "1,000 EGP", "5000" to "5,000 EGP", "25000" to "25,000 EGP").forEach { (egp, label) ->
                FilterChip(
                    selected = !value.unlimited && value.amount == egp,
                    enabled = enabled,
                    onClick = { change(value.copy(amount = egp, unlimited = false)) },
                    label = { Text(label) },
                    modifier = Modifier.touchTarget(),
                )
            }
            FilterChip(
                selected = value.unlimited,
                enabled = enabled,
                onClick = { change(value.copy(amount = "", unlimited = true)) },
                label = { Text(t("No ceiling", "بلا حد")) },
                modifier = Modifier.touchTarget(),
            )
        }
        SetupInput(value.amount, { change(value.copy(amount = it, unlimited = false)) }, t("Maximum amount in EGP (e.g. 5000 or 250.50)", "أقصى مبلغ بالجنيه المصري (مثل 5000 أو 250.50)"), enabled && !value.unlimited, 19)
        SetupInput(value.percentage, { change(value.copy(percentage = it)) }, t("Maximum percentage (0–100%, e.g. 15)", "أقصى نسبة مئوية (0–100%، مثل 15)"), enabled, 6)
        Consent(t("Explicitly no monetary ceiling, in EGP only (amount must be empty)", "عدم وجود حد نقدي صراحة بالجنيه فقط (يجب ترك المبلغ فارغًا)"), value.unlimited, enabled) {
            change(value.copy(unlimited = it, amount = if (it) "" else value.amount))
        }
    } else {
        SetupInput(value.amount, { change(value.copy(amount = it)) }, t("Maximum EGP amount in piastres (integer)", "أقصى مبلغ بالجنيه بوحدة القرش (عدد صحيح)"), enabled, 19)
        SetupInput(value.percentage, { change(value.copy(percentage = it)) }, t("Maximum percentage in basis points (0–10000)", "أقصى نسبة بنقاط الأساس (0–10000)"), enabled, 5)
        Consent(t("Explicitly no monetary ceiling, in EGP only (amount must be empty)", "عدم وجود حد نقدي صراحة بالجنيه فقط (يجب ترك المبلغ فارغًا)"), value.unlimited, enabled) {
            change(value.copy(unlimited = it))
        }
    }
}

private fun requireUsefulLimits(action: SecurityAction, limits: PermissionLimits) {
    if (action.requiredLimits != RequiredLimits.NONE)
        require(limits.maximumAmount != null || limits.noMonetaryCeiling != null)
    if (action.requiredLimits == RequiredLimits.AMOUNT_AND_PERCENTAGE) require(limits.maximumPercentageBasisPoints != null)
}

private fun targetIds(text: String): Set<DomainId>? {
    if (text.isEmpty()) return null
    val lines = text.split('\n')
    require(lines.size in 1..256 && lines.distinct().size == lines.size)
    return lines.map { require(firstAccountUuid.matches(it)); DomainId(it) }.toSet()
}

internal fun actionCodes(text: String): Set<SecurityAction> {
    if (text.isEmpty()) return emptySet()
    val actions = text.split('\n').map(SecurityAction::valueOf)
    require(actions.distinct().size == actions.size && actions.all { it in firstAccountActions })
    return actions.toSet()
}

@Composable
internal fun SetupLines(value: String, change: (String) -> Unit, label: String, enabled: Boolean, maximum: Int) {
    OutlinedTextField(value, { if (it.length <= maximum) change(it) }, label = { Text(label) },
        enabled = enabled, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun <T : Enum<T>> SetupEnumPicker(label: String, selected: T, options: List<T>, enabled: Boolean, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) {
            Text("$label: ${selected.name}")
        }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option.name) },
                onClick = { select(option); expanded = false }) }
        }
    }
}

/** Secret strings exist only in this visible Compose form, never saved state or the review DTO. */
@Composable
internal fun FirstAccountSubmission(review: LocalSetupDefinitionReview, enabled: Boolean,
    submit: (DomainId, CharArray, CharArray) -> Unit) {
    var head by remember(review.reviewId) { mutableStateOf("") }
    var password by remember(review.reviewId) { mutableStateOf("") }
    var confirmation by remember(review.reviewId) { mutableStateOf("") }
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { head = ""; password = ""; confirmation = ""; consent = false } }
    SectionHeading(t("Approve and install this exact definition", "اعتماد هذا التعريف بعينه وتثبيته"))
    Notice(t("Submission durably retains this original definition before approval/SQL. It cannot be edited into a different request after submission. Unknown results require inspection of the same original, not a new account or request ID.",
        "يحفظ الإرسال هذا التعريف الأصلي دائمًا قبل الاعتماد وقاعدة البيانات. لا يمكن تغييره إلى طلب مختلف بعد الإرسال. تتطلب النتائج غير المحسومة فحص الأصل نفسه، لا حسابًا أو معرّف طلب جديدًا."), caution = true)
    SetupSecret(head, { head = it; consent = false }, t("Existing company-head password", "كلمة مرور رئيس الشركة الحالية"), enabled)
    SetupSecret(password, { password = it; consent = false }, t("New first-employee password", "كلمة مرور جديدة للموظف الأول"), enabled)
    SetupSecret(confirmation, { confirmation = it; consent = false }, t("Confirm employee password", "تأكيد كلمة مرور الموظف"), enabled)
    Consent(t("I reviewed ALL grants, limits, durations, identities and device admission above; install only this complete definition",
        "راجعت جميع الصلاحيات والحدود والمدد والهويات وقبول الجهاز أعلاه؛ ثبّت هذا التعريف الكامل وحده"), consent, enabled) { consent = it }
    Button(onClick = {
        val ownedHead = head.toCharArray()
        var ownedPassword: CharArray? = null
        try {
            val employee = password.toCharArray().also { ownedPassword = it }
            head = ""; password = ""; confirmation = ""; consent = false
            submit(review.reviewId, ownedHead, employee)
        } finally { ownedHead.fill('\u0000'); ownedPassword?.fill('\u0000') }
    }, enabled = enabled && consent && head.length in 12..256 && password.length in 4..256 && password == confirmation,
        modifier = Modifier.fillMaxWidth().touchTarget()) {
        Text(t("Approve and install the original first account", "اعتماد الحساب الأول الأصلي وتثبيته"))
    }
    Notice(t("Successful installation is not POS readiness, device qualification, a login or permission to publish an incomplete runtime.",
        "نجاح التثبيت ليس جاهزية نقطة البيع أو تأهيل الجهاز أو تسجيل الدخول أو تصريحًا بنشر بيئة تشغيل ناقصة."))
}

private val firstAccountUuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
// Mirrors the existing local-human realm boundary; this list is only form selection, never authorization.
private val firstAccountActions = SecurityAction.entries.filterNot { it in setOf(
    SecurityAction.COMPANY_STRUCTURE, SecurityAction.COMPANY_PEOPLE, SecurityAction.COMPANY_CATALOG,
    SecurityAction.COMPANY_POLICY, SecurityAction.COMPANY_REPORT, SecurityAction.DEVICE_STATUS,
    SecurityAction.MASTER_COMMIT, SecurityAction.CENTRAL_INGESTION,
) }
