package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.GrantDetails
import com.ukkera.pos.app.ui.KpiMetricTile
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosActionCardGroup
import com.ukkera.pos.app.ui.PosActionRow
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosTopAppBar
import com.ukkera.pos.app.ui.PosTopBarPillButton
import com.ukkera.pos.app.ui.PosWizardStepper
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Instant

/**
 * Real setup commands and honest bounded progress. No training/demo completion, automatic
 * employee login or receipt-as-readiness shortcut. Password text is transient Compose
 * input only: never rememberSaveable, a route, state flow, saved-state handle or a log.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun LocalSetupScreen(
    controller: LocalSetupController,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    compositionMode: LocalSetupCompositionMode = LocalSetupCompositionMode.LIVE,
    lanPermissionGranted: Boolean = true,
    onRequestLanPermission: (() -> Unit)? = null,
    employeePolicyTarget: LocalSetupEmployeePolicyTarget? = null,
    onEmployeePolicyTargetCleared: (() -> Unit)? = null,
    onScanPairingQr: (((String) -> Unit) -> Unit)? = null,
    clientOnlyMode: Boolean = false,
    masterOnlyMode: Boolean = false,
    onOpenRegister: (() -> Unit)? = null,
    onOpenMasterAdmin: (() -> Unit)? = null,
    onPairCounterRegister: (() -> Unit)? = null,
    onOpenPeoplePermissions: (() -> Unit)? = null,
) {
    val view by controller.state.collectAsState()
    val safeModifier = modifier.safeDrawingPadding()
    DisposableEffect(controller) { onDispose { controller.lockPresentation() } }
    val guide = remember(controller, view.locked) { StoreSetupGuide() }
    val interrupted = view.work == null && (view.lifecycleStopPending || view.lifecycleStopped ||
        guide.next == null && (
            view.phase in setOf(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, LocalSetupPhase.ORIGINAL_TARGET_RETAINED) ||
            view.phase == LocalSetupPhase.INSTALLATION_RETAINED && !view.localClientConnected
        ) ||
        view.phase in setOf(LocalSetupPhase.ORIGINAL_UNRESOLVED, LocalSetupPhase.ORIGINAL_COMPANY_PENDING,
            LocalSetupPhase.INSTALLATION_ACK_PENDING, LocalSetupPhase.ORIGINAL_RECEIPT_FOUND) ||
        view.problem in setOf(LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE, LocalSetupProblem.STATE_UNCERTAIN,
            LocalSetupProblem.CLOSE_UNCONFIRMED, LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE))
    var manual by remember(controller, view.locked) { mutableStateOf(false) }
    var advanced by remember(controller, view.locked, interrupted) { mutableStateOf(interrupted) }
    val pairing = remember(controller, view.locked) { PairingJourney() }
    val editable = !view.locked && view.work == null && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED
    var enterClient by remember(controller) { mutableStateOf(clientOnlyMode) }
    LaunchedEffect(controller, view, manual, interrupted, lanPermissionGranted, enterClient) {
        if (controller.state.value != view) return@LaunchedEffect
        if (interrupted || manual) guide.stop()
        if (!editable) return@LaunchedEffect
        if (enterClient && !advanced) {
            enterClient = false
            if (view.phase == LocalSetupPhase.CHOOSE_ROUTE && view.problem == null && controller.compositionProfile != null) {
                pairing.reset()
                controller.chooseFreshDeviceTarget()
                return@LaunchedEffect
            }
        }
        if (!manual && !interrupted) guide.advance(controller, view, lanPermissionGranted)
    }
    // StateFlow may coalesce a quick refresh with identical results, including no adapters.
    LaunchedEffect(guide, guide.next, view, lanPermissionGranted) {
        if (guide.next == StoreStep.HOST && editable && lanPermissionGranted) {
            kotlinx.coroutines.delay(2500)
            if (guide.next == StoreStep.HOST && controller.state.value == view) guide.advance(controller, view, true)
        }
    }
    if (!view.locked) {
        when {
            view.phase == LocalSetupPhase.EMPLOYEE_ENROLLMENT -> {
                LocalSetupEmployeeEnrollmentScreen(controller, view, language, onLanguageChange, safeModifier, onBack)
                return
            }
            view.phase == LocalSetupPhase.EMPLOYEE_POLICY -> {
                LocalSetupEmployeePolicyScreen(controller, view, language, onLanguageChange, safeModifier, onBack,
                    employeePolicyTarget, onEmployeePolicyTargetCleared)
                return
            }
            view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING && view.retainedReadmission != null -> {
                LocalSetupRetainedReadmissionScreen(controller, view, language, onLanguageChange, safeModifier)
                return
            }
            pairing.inAdmission || view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING -> {
                GuidedPairing(controller, view, pairing, language, onLanguageChange, safeModifier, onBack,
                    lanPermissionGranted, onRequestLanPermission, onScanPairingQr, onOpenRegister)
                return
            }
            view.phase == LocalSetupPhase.DEVICE_ADMISSION -> {
                LocalSetupDeviceAdmissionScreen(controller, view, language, onLanguageChange, safeModifier, onBack)
                return
            }
        }
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(safeModifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = onLanguageChange,
                        back = onBack,
                        locked = view.locked,
                        title = if (compositionMode == LocalSetupCompositionMode.TRAINING) {
                            t("Demo Store Setup", "إعداد المتجر التجريبي")
                        } else if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected) {
                            view.native?.branchName ?: t("Store Hub", "لوحة المتجر")
                        } else {
                            t("Store Setup", "إعداد المتجر")
                        },
                        statusPill = if (compositionMode == LocalSetupCompositionMode.TRAINING) {
                            { StatusPill(t("Demo mode", "وضع تجريبي"), caution = true) }
                        } else if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected) {
                            { StatusPill(t("Ready", "جاهز")) }
                        } else null,
                    )
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        val scroll = rememberScrollState()
                        LaunchedEffect(view.phase) { scroll.scrollTo(0) }
                        Column(
                            Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                        if (view.locked) {
                            PosCard {
                                SectionHeading(
                                    t("Setup paused", "تم إيقاف الإعداد مؤقتًا"),
                                    t("Resume to continue where you left off.", "استأنف للمتابعة من حيث توقفت."),
                                )
                                PosPrimaryButton(t("Resume setup", "متابعة الإعداد"), controller::resumePresentation,
                                    Modifier.fillMaxWidth(), enabled = view.work == null && view.phase !in
                                        setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED))
                            }
                            return@Column
                        }
                        if (!clientOnlyMode && view.phase != LocalSetupPhase.INSTALLATION_RETAINED && !interrupted) {
                            PosWizardStepper(
                                steps = listOf(t("Company", "الشركة"), t("Branch", "الفرع"), t("Employee", "الموظف"),
                                    t("Network", "الشبكة"), t("Ready", "جاهز")),
                                currentStepIndex = setupWizardStepIndex(view),
                            )
                        }
                        val progressing = !manual && guide.next != null && !interrupted
                        if ((progressing && (lanPermissionGranted || !view.localClientConnected)) || view.work != null) {
                            PosCard {
                                CircularProgressIndicator(Modifier.size(26.dp))
                                if (!progressing) view.work?.let { Text(workText(it)) }
                                else SectionHeading(t("Setting up your store…", "جارٍ إعداد متجرك…"),
                                    when (guide.next) {
                                        StoreStep.TARGET, StoreStep.ACCOUNT -> t("Creating secure keys", "إنشاء مفاتيح الحماية")
                                        StoreStep.NETWORK, StoreStep.HOST -> t("Starting the local network", "تشغيل الشبكة المحلية")
                                        else -> t("Preparing the database", "تجهيز قاعدة البيانات")
                                    })
                            }
                        }
                        if (!progressing) {
                            val lanAutoStartNotice = view.phase == LocalSetupPhase.INSTALLATION_RETAINED &&
                                view.localClientConnected &&
                                view.lan.status == LocalSetupLanStatus.UNAVAILABLE &&
                                view.problem == LocalSetupProblem.NATIVE_UNAVAILABLE
                            if (lanAutoStartNotice) {
                                Notice(
                                    if (onOpenRegister != null) {
                                        t(
                                            "Local network didn't start automatically. You can open Counter Checkout now, or pair devices offline (.bin).",
                                            "لم تعمل الشبكة المحلية تلقائيًا. يمكنك فتح شاشة الكاشير الآن، أو ربط الأجهزة دون اتصال بملفات ‎.bin.",
                                        )
                                    } else {
                                        t(
                                            "Local network didn't start automatically. You can open Master Admin now, or pair a Counter Register below.",
                                            "لم تعمل الشبكة المحلية تلقائيًا. يمكنك فتح إدارة الخادم الآن، أو ربط جهاز كاشير أدناه.",
                                        )
                                    },
                                    caution = true,
                                )
                            } else {
                                view.problem?.let { Notice(problemText(it), caution = true) }
                            }
                            view.nativeProblem?.takeIf { it != view.problem }?.let { Notice(problemText(it), caution = true) }
                        }
                        if (guide.offline) Notice(t("Connect to Wi-Fi or Ethernet to add devices.",
                            "اتصل بشبكة واي فاي أو بشبكة سلكية لإضافة أجهزة."), caution = true)
                        if (!lanPermissionGranted && onRequestLanPermission != null &&
                            view.phase == LocalSetupPhase.INSTALLATION_RETAINED) {
                            SetupAction(t("Allow local network access", "السماح بالوصول إلى الشبكة المحلية"),
                                editable, onRequestLanPermission)
                        }
                        if (!progressing || !lanPermissionGranted && view.localClientConnected) when (view.phase) {
                            LocalSetupPhase.CHOOSE_ROUTE -> PosCard {
                                if (!clientOnlyMode) PosPrimaryButton(t("Create a company", "إنشاء شركة"),
                                    controller::chooseNewLocalCompany, Modifier.fillMaxWidth(), editable && !interrupted)
                                if (!masterOnlyMode && controller.compositionProfile != null) {
                                    SetupAction(t("Pair with a store", "الربط بمتجر"), editable && !interrupted) {
                                        pairing.reset()
                                        controller.chooseFreshDeviceTarget()
                                    }
                                }
                            }
                            LocalSetupPhase.NEW_COMPANY_DETAILS -> PosCard {
                                CompanyInputs(editable, controller::prepareNewLocalCompany)
                            }
                            LocalSetupPhase.COMPANY_REVIEW -> view.companyReview?.let {
                                PosCard { CompanyReview(it, editable, controller::completeNewLocalCompany) }
                            }
                            LocalSetupPhase.COMPANY_RETAINED -> view.company?.let {
                                PosCard {
                                    SectionHeading(it.companyName)
                                    BranchInputs(editable, controller::prepareOriginalBranch)
                                }
                            }
                            LocalSetupPhase.BRANCH_REVIEW -> view.branchReview?.let {
                                PosCard {
                                    BranchReview(it, view.company?.installerLogin.orEmpty(), editable) { id, password ->
                                        if (!manual) guide.next = StoreStep.TARGET
                                        controller.issueOriginalBranch(id, password)
                                    }
                                }
                            }
                            LocalSetupPhase.FIRST_ACCOUNT_DETAILS -> view.native?.let {
                                LocalSetupFirstAccountInputs(it, view.firstAccountHeadLogin.orEmpty(), editable,
                                    controller::prepareFirstAccount)
                            }
                            LocalSetupPhase.FIRST_ACCOUNT_REVIEW -> view.definitionReview?.let { review ->
                                val account = review.snapshot.definition.firstAccount
                                PosCard {
                                    SectionHeading(account.login.value, review.headLogin)
                                    ExpandableDetailsSection(t("Review permissions and devices", "مراجعة الصلاحيات والأجهزة")) {
                                        LocalSetupAccountIdentityReview(account)
                                        account.policy.grants.forEachIndexed { index, grant -> GrantDetails(index, grant) }
                                        LocalSetupAccountConfigurationReview(account)
                                        ScopeDetails(review.snapshot.definition.masterAdmission.scope)
                                    }
                                    FirstAccountSubmission(review, editable) { id, head, password ->
                                        if (!manual) guide.next = StoreStep.ENROLL
                                        controller.installFirstAccount(id, head, password)
                                    }
                                }
                            }
                            LocalSetupPhase.INSTALLATION_RETAINED -> if (view.localClientConnected) {
                                LocalSetupEmployeePolicySelection(employeePolicyTarget, editable, controller, onEmployeePolicyTargetCleared)
                                PosCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SectionHeading(
                                            t("Store Ready", "المتجر جاهز"),
                                            view.native?.branchName,
                                            modifier = Modifier.weight(1f),
                                        )
                                        val lanListening = view.lan.status == LocalSetupLanStatus.LISTENING
                                        StatusPill(
                                            text = when {
                                                lanListening -> t("LAN Active", "الشبكة نشطة")
                                                onOpenRegister != null -> t("Checkout Ready", "الكاشير جاهز")
                                                else -> t("Master Ready", "الخادم جاهز")
                                            },
                                            info = !lanListening,
                                        )
                                    }
                                    if (onOpenRegister != null) {
                                        PosPrimaryButton(
                                            text = t("Open Counter Checkout", "فتح شاشة الكاشير"),
                                            onClick = onOpenRegister,
                                            glyph = Glyph.BAG,
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = editable,
                                        )
                                    }
                                    if (onOpenMasterAdmin != null) {
                                        if (onOpenRegister == null) {
                                            PosPrimaryButton(
                                                text = t("Open Master Admin", "فتح إدارة الخادم الرئيسي"),
                                                onClick = onOpenMasterAdmin,
                                                glyph = Glyph.SHIELD,
                                                modifier = Modifier.fillMaxWidth(),
                                                enabled = editable,
                                            )
                                        } else {
                                            PosSecondaryButton(
                                                text = t("Open Master Admin", "فتح إدارة الخادم الرئيسي"),
                                                onClick = onOpenMasterAdmin,
                                                glyph = Glyph.SHIELD,
                                                modifier = Modifier.fillMaxWidth(),
                                                enabled = editable,
                                            )
                                        }
                                    }
                                    if (onOpenRegister == null && onPairCounterRegister != null) {
                                        Notice(
                                            t(
                                                "This PC is running the Master Admin service. To ring up counter sales on this PC too, pair it as a Counter Register below.",
                                                "يعمل هذا الحاسوب كخدمة إدارة الخادم الرئيسي. لتنفيذ عمليات البيع والكاشير على هذا الحاسوب أيضًا، اربطه كنقطة بيع كاشير أدناه.",
                                            ),
                                            info = true,
                                        )
                                    }
                                }
                                PosActionCardGroup(headerTitle = t("Manage Store", "إدارة المتجر")) {
                                    if (onOpenRegister == null && onPairCounterRegister != null) {
                                        PosActionRow(
                                            title = t("Pair this PC as a Counter Register", "ربط هذا الحاسوب كنقطة بيع كاشير"),
                                            subtitle = t(
                                                "Enable Sell, Orders, and Cash Drawer directly on this PC.",
                                                "فعّل شاشة الكاشير والطلبات ودرج النقدية مباشرةً على هذا الحاسوب.",
                                            ),
                                            glyph = Glyph.BAG,
                                            accent = true,
                                            enabled = editable,
                                            onClick = onPairCounterRegister,
                                        )
                                        HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    }
                                    PosActionRow(
                                        title = t("Add Device (QR)", "إضافة جهاز برمز QR"),
                                        subtitle = t(
                                            "Pair a phone, tablet, or second register over branch Wi-Fi/LAN.",
                                            "اربط هاتفًا أو جهازًا لوحيًا أو نقطة بيع ثانية عبر الشبكة المحلية.",
                                        ),
                                        glyph = Glyph.PRINTER,
                                        accent = true,
                                        enabled = editable,
                                        onClick = {
                                            pairing.openMaster()
                                            controller.openFreshDevicePairing()
                                        },
                                    )
                                    HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    PosActionRow(
                                        title = t("+ Add Employee", "+ إضافة موظف"),
                                        subtitle = t(
                                            "Create a cashier or manager login for this branch.",
                                            "أنشئ حساب كاشير أو مدير لهذا الفرع.",
                                        ),
                                        glyph = Glyph.PERSON,
                                        enabled = editable,
                                        onClick = controller::openEmployeeEnrollment,
                                    )
                                    HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    PosActionRow(
                                        title = t("Edit permissions", "تعديل الصلاحيات"),
                                        subtitle = t(
                                            "Pick an employee from the staff list and adjust access.",
                                            "اختر موظفًا من قائمة الموظفين وعدّل صلاحياته.",
                                        ),
                                        glyph = Glyph.SHIELD,
                                        enabled = editable,
                                        onClick = onOpenPeoplePermissions ?: controller::openEmployeePolicies,
                                    )
                                    HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    PosActionRow(
                                        title = t("Manage devices", "إدارة الأجهزة"),
                                        subtitle = t(
                                            "Review pending pairing requests and admitted stations.",
                                            "راجع طلبات الربط المعلقة والأجهزة المقبولة.",
                                        ),
                                        glyph = Glyph.SETTINGS,
                                        enabled = editable,
                                        onClick = controller::openDeviceAdmissions,
                                    )
                                }
                            }
                            LocalSetupPhase.CLOSING -> Text(t("Closing…", "جارٍ الإغلاق…"))
                            LocalSetupPhase.CLOSED -> Text(t("Setup closed", "أُغلق الإعداد"))
                            else -> Unit
                        }
                        if (view.phase !in setOf(LocalSetupPhase.CLOSED, LocalSetupPhase.CLOSING)) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TextButton(
                                    onClick = {
                                        advanced = !advanced
                                        manual = advanced
                                        if (advanced) guide.stop()
                                    },
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(
                                        t("Advanced & Recovery", "خيارات متقدمة واستعادة") + if (advanced) " −" else " +",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Muted,
                                    )
                                }
                            }
                            if (advanced) {
                                if (onOpenPeoplePermissions != null && view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected) {
                                    SetupAction(
                                        t("Company-head policy ceremony (Advanced)", "تعديل سياسة بموافقة رئيس الشركة (متقدم)"),
                                        editable,
                                        controller::openEmployeePolicies,
                                    )
                                }
                                RecoveryActions(controller, view, editable, clientOnlyMode, masterOnlyMode)
                                if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED || view.lan.role != null) {
                                    ExpandableDetailsSection(t("Advanced network settings", "إعدادات الشبكة المتقدمة")) {
                                        LocalSetupLanSection(controller, view, lanPermissionGranted, onRequestLanPermission)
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

@Composable
internal fun SetupAction(label: String, enabled: Boolean, action: () -> Unit) {
    PosSecondaryButton(text = label, onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun SetupToolbar(
    controller: LocalSetupController,
    language: AppLanguage,
    change: (AppLanguage) -> Unit,
    back: (() -> Unit)?,
    locked: Boolean = false,
    title: String? = null,
    statusPill: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 600.dp
        PosTopAppBar(
            title = if (compact && back != null) "" else (title ?: t("Store Setup", "إعداد المتجر")),
            showBrandMark = back == null,
            compact = compact,
            statusPill = if (compact && back != null) null else statusPill,
            navigationIcon = back?.let { goBack ->
                {
                    PosTopBarPillButton(
                        text = t("Device choices", "خيارات الجهاز"),
                        glyph = Glyph.BACK,
                        onClick = { controller.lockPresentation(); goBack() },
                    )
                }
            },
            actions = {
                if (!locked) {
                    PosTopBarPillButton(
                        text = t("Lock setup", "قفل الإعداد"),
                        glyph = if (compact) null else Glyph.LOCK,
                        onClick = controller::lockPresentation,
                    )
                }
                PosTopBarPillButton(
                    text = if (language == AppLanguage.ARABIC) "English" else "العربية",
                    onClick = { change(language.toggle()) },
                )
            },
        )
    }
}

@Composable
private fun RecoveryActions(controller: LocalSetupController, view: LocalSetupView, enabled: Boolean,
    clientOnly: Boolean, masterOnly: Boolean) {
    when (view.phase) {
        LocalSetupPhase.CHOOSE_ROUTE -> {
            if (!clientOnly) {
                SetupAction(t("Resume company setup", "متابعة إعداد الشركة"), enabled, controller::inspectOriginalCompany)
                SetupAction(t("Inspect installation", "فحص التثبيت"), enabled, controller::inspectOriginalInstallation)
                SetupAction(t("Continue first account", "متابعة إعداد الحساب الأول"), enabled, controller::openOriginalFirstAccount)
            }
            if (!masterOnly && controller.compositionProfile != null) {
                SetupAction(t("Restore device pairing", "استعادة ربط الجهاز"), enabled, controller::inspectOriginalFreshDeviceTarget)
            }
        }
        LocalSetupPhase.ORIGINAL_COMPANY_PENDING ->
            SetupAction(t("Resume company setup", "متابعة إعداد الشركة"), enabled, controller::resumeOriginalCompany)
        LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED ->
            SetupAction(t("Prepare device", "تجهيز الجهاز"), enabled, controller::prepareOriginalNativeTarget)
        LocalSetupPhase.ORIGINAL_TARGET_RETAINED, LocalSetupPhase.ORIGINAL_RECEIPT_FOUND ->
            SetupAction(t("Continue first account", "متابعة إعداد الحساب الأول"), enabled, controller::openOriginalFirstAccount)
        LocalSetupPhase.INSTALLATION_ACK_PENDING ->
            SetupAction(t("Confirm installation", "تأكيد التثبيت"), enabled, controller::resumeOriginalInstallationAcknowledgement)
        LocalSetupPhase.INSTALLATION_RETAINED -> {
            if (view.firstClientEnrollmentAvailable) SetupAction(t("Enroll register", "تسجيل نقطة البيع"),
                enabled, controller::enrollOriginalLocalClient)
            if (view.firstClientEnrollmentContinuationAvailable) SetupAction(t("Continue enrollment", "متابعة التسجيل"),
                enabled, controller::continueOriginalLocalClientEnrollment)
            if (view.localClientConnectionAvailable && !view.localClientConnected) {
                SetupAction(t("Reopen existing journals", "فتح السجلات الموجودة"), enabled, controller::reconnectOriginalLocalClient)
                SetupAction(t("Recover interrupted write", "استعادة كتابة منقطعة"), enabled, controller::recoverOriginalLocalClientWrites)
            }
            if (view.localClientConnected) {
                MasterBackupSection(view, controller, enabled, restore = false)
                StorageMaintenanceSection(view, controller, enabled)
                LifecycleAuthorityForm(t("Stop Master", "إيقاف الجهاز الرئيسي"), controller::authenticateAndStopLocalMaster, enabled)
            }
        }
        else -> Unit
    }
    if (view.phase !in setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.NEW_COMPANY_DETAILS)) {
        SetupAction(t("Check original installation again", "إعادة فحص التثبيت الأصلي"), enabled, controller::refreshOriginalStatus)
    }
    if (view.lifecycleStopPending) LifecycleAuthorityForm(t("Recover stop request", "استعادة طلب الإيقاف"),
        controller::authenticateAndStopLocalMaster, enabled)
    if (view.lifecycleStopped) {
        LifecycleAuthorityForm(t("Resume Master", "استئناف تشغيل الجهاز الرئيسي"), controller::authenticateAndResumeLocalMaster, enabled)
        MasterBackupSection(view, controller, enabled, restore = true)
    }
}

private fun setupWizardStepIndex(view: LocalSetupView): Int = when (view.phase) {
    LocalSetupPhase.CHOOSE_ROUTE,
    LocalSetupPhase.NEW_COMPANY_DETAILS,
    LocalSetupPhase.COMPANY_REVIEW,
    LocalSetupPhase.ORIGINAL_COMPANY_PENDING -> 0
    LocalSetupPhase.COMPANY_RETAINED,
    LocalSetupPhase.BRANCH_REVIEW,
    LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED,
    LocalSetupPhase.ORIGINAL_TARGET_RETAINED,
    LocalSetupPhase.ORIGINAL_RECEIPT_FOUND -> 1
    LocalSetupPhase.FIRST_ACCOUNT_DETAILS,
    LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
    LocalSetupPhase.INSTALLATION_ACK_PENDING -> 2
    LocalSetupPhase.EMPLOYEE_ENROLLMENT,
    LocalSetupPhase.EMPLOYEE_POLICY,
    LocalSetupPhase.DEVICE_ADMISSION,
    LocalSetupPhase.FRESH_DEVICE_PAIRING -> 3
    LocalSetupPhase.INSTALLATION_RETAINED -> if (view.localClientConnected) 4 else 3
    LocalSetupPhase.ORIGINAL_UNRESOLVED,
    LocalSetupPhase.CLOSING,
    LocalSetupPhase.CLOSED -> 0
}

@Composable
private fun CompanyInputs(enabled: Boolean, prepare: (LocalSetupNewCompanyInput) -> Unit) {
    var company by remember { mutableStateOf("") }
    var installerName by remember { mutableStateOf("") }
    var installerLogin by remember { mutableStateOf("") }
    var headName by remember { mutableStateOf("") }
    var headLogin by remember { mutableStateOf("") }
    var protection by remember { mutableStateOf(SelfOwnedKeyProtectionV1.OS_ISOLATED) }
    var submitted by remember { mutableStateOf(false) }
    val companyError = nameError(company, submitted)
    val installerError = nameError(installerName, submitted)
    val headError = nameError(headName, submitted) ?: if (headName.trim().encodeToByteArray().size > 256)
        t("Use a shorter name", "استخدم اسمًا أقصر") else null
    val installerLoginError = loginError(installerLogin, submitted)
    val headLoginError = loginError(headLogin, submitted) ?: if (headLogin.isNotEmpty() && headLogin == installerLogin)
        t("Must be different from installer login", "يجب أن يختلف عن معرّف مسؤول التثبيت") else null
    SectionHeading(t("Your company", "شركتك"))
    SetupInput(company, { company = it }, t("Company name", "اسم الشركة"), enabled, 160, companyError)
    SetupInput(installerName, { installerName = it }, t("Installer name", "اسم مسؤول التثبيت"), enabled, 160, installerError)
    SetupInput(installerLogin, { installerLogin = it }, t("Installer login", "معرّف مسؤول التثبيت"), enabled, 64, installerLoginError)
    SetupInput(headName, { headName = it }, t("Company head name", "اسم رئيس الشركة"), enabled, 128, headError)
    SetupInput(headLogin, { headLogin = it }, t("Company head login", "معرّف رئيس الشركة"), enabled, 64, headLoginError)
    val options = supportedKeyProtection()
    if (options.size > 1) ExpandableDetailsSection(t("Key protection", "حماية المفاتيح")) {
        Column(Modifier.selectableGroup()) {
            options.forEach { choice ->
                Row(Modifier.fillMaxWidth().touchTarget().selectable(selected = protection == choice,
                    enabled = enabled, role = Role.RadioButton, onClick = { protection = choice }),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = protection == choice, onClick = null, enabled = enabled)
                    Text(protectionText(choice))
                }
            }
        }
    }
    PosPrimaryButton(t("Continue", "متابعة"), {
        submitted = true
        if (listOf(company, installerName, headName, installerLogin, headLogin).none { it.isBlank() } &&
            listOf(companyError, installerError, headError, installerLoginError, headLoginError).all { it == null }) {
            prepare(LocalSetupNewCompanyInput(company.trim(), installerName.trim(), installerLogin,
                headName.trim(), headLogin, protection))
        }
    }, Modifier.fillMaxWidth(), enabled)
}

@Composable
private fun nameError(value: String, required: Boolean): String? = when {
    value.isBlank() && (required || value.isNotEmpty()) -> t("Enter a name", "أدخل الاسم")
    value.trim().any { it.code < 32 || it.code == 127 } -> t("Remove control characters", "احذف أحرف التحكم")
    else -> null
}

@Composable
private fun loginError(value: String, required: Boolean): String? =
    if ((required || value.isNotEmpty()) && !Regex("[a-z][a-z0-9._-]{2,63}").matches(value))
        t("Use 3–64 characters (a–z, 0–9, . _ -), starting with a letter",
            "استخدم من ٣ إلى ٦٤ حرفًا أو رقمًا (a–z، 0–9، . _ -) وابدأ بحرف صغير")
    else null

@Composable
internal fun passwordError(value: String, min: Int = 12): String? =
    if (value.isNotEmpty() && value.length < min) t("At least $min characters", "الحد الأدنى $min أحرف") else null

@Composable
private fun CompanyReview(
    review: LocalSetupCompanyReview,
    enabled: Boolean,
    complete: (DomainId, CharArray, CharArray) -> Unit,
) {
    var installerSecret by remember(review.reviewId) { mutableStateOf("") }
    var headSecret by remember(review.reviewId) { mutableStateOf("") }
    var confirmed by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId) { onDispose { installerSecret = ""; headSecret = ""; confirmed = false } }
    SectionHeading(review.companyName)
    Text(t("Installer", "مسؤول التثبيت") + " · ${review.installerName} (${review.installerLogin})")
    Text(t("Company head", "رئيس الشركة") + " · ${review.headName} (${review.headLogin})")
    ExpandableDetailsSection(t("Company details", "بيانات الشركة")) {
        ReviewField(t("Organization", "المؤسسة"), review.organizationId.value)
        ReviewField(t("Company ID", "معرّف الشركة"), review.companyId.value)
        ReviewField(t("Root fingerprint", "بصمة أصل الشركة"), review.rootFingerprint)
        ReviewField(t("Head authority", "سلطة الرئيس"), review.headAuthorityId.value)
        ReviewField(t("Head enrollment", "تسجيل الرئيس"), review.headEnrollmentId.value)
        Text(protectionText(review.protection))
        review.purposes.sortedBy { it.name }.forEach {
            Text(when (it) {
                LocalCompanyHeadPurposeV1.POLICY_PUBLISH -> t("Head purpose: publish local policy", "غرض الرئيس: نشر السياسة المحلية")
                LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE ->
                    t("Head purpose: approve the complete original installation", "غرض الرئيس: اعتماد التثبيت الأصلي الكامل")
            })
        }
    }
    val samePassword = installerSecret.isNotEmpty() && installerSecret == headSecret
    fun submit() {
        if (!enabled || !confirmed || samePassword || installerSecret.length !in 12..256 || headSecret.length !in 12..256) return
        val installer = installerSecret.toCharArray()
        val head = try { headSecret.toCharArray() }
        catch (failure: Throwable) { installer.fill('\u0000'); throw failure }
        installerSecret = ""; headSecret = ""; confirmed = false
        try { complete(review.reviewId, installer, head) }
        finally { installer.fill('\u0000'); head.fill('\u0000') }
    }
    SetupSecret(installerSecret, { installerSecret = it; confirmed = false },
        t("Installer password", "كلمة مرور مسؤول التثبيت"), enabled, error = passwordError(installerSecret))
    SetupSecret(headSecret, { headSecret = it; confirmed = false },
        t("Company head password", "كلمة مرور رئيس الشركة"), enabled, ::submit,
        if (samePassword) t("Must differ from installer password", "يجب أن تختلف عن كلمة مرور مسؤول التثبيت")
        else passwordError(headSecret))
    Consent(t("The company head can approve installation and publish policies.",
        "يحق لرئيس الشركة اعتماد التثبيت ونشر السياسات."), confirmed, enabled) { confirmed = it }
    PosPrimaryButton(t("Create company", "إنشاء الشركة"), ::submit, Modifier.fillMaxWidth(),
        enabled && confirmed && !samePassword && installerSecret.length >= 12 && headSecret.length >= 12)
}

@Composable
private fun BranchInputs(enabled: Boolean, prepare: (String) -> Unit) {
    var branch by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { branch = "" } }
    val error = nameError(branch, false)
    SetupInput(branch, { branch = it }, t("Branch name", "اسم الفرع"), enabled, 160, error)
    PosPrimaryButton(t("Continue", "متابعة"), { prepare(branch.trim()) }, Modifier.fillMaxWidth(),
        enabled && branch.isNotBlank() && error == null)
}

@Composable
private fun BranchDetails(review: LocalSetupBranchReview) {
    SectionHeading(t("Original branch allocation", "تخصيص الفرع الأصلي"))
    ReviewField(t("Branch name", "اسم الفرع"), review.branchName, code = false)
    ReviewField(t("Root fingerprint", "بصمة أصل الشركة"), review.rootFingerprint)
    ReviewField(t("Organization", "المؤسسة"), review.organizationId.value)
    ReviewField(t("Company", "الشركة"), review.companyId.value)
    ReviewField(t("Branch", "الفرع"), review.branchId.value)
    ReviewField(t("Allocation", "التخصيص"), review.allocationId.value)
    ReviewField(t("Installation", "التثبيت"), review.installationId.value)
    ReviewField(t("Device", "الجهاز"), review.deviceId.value)
    ReviewField(t("First employee ID", "معرّف الموظف الأول"), review.firstActorId.value)
    Text(protectionText(review.protection))
}

@Composable
private fun BranchReview(review: LocalSetupBranchReview, installerLogin: String, enabled: Boolean,
    issue: (DomainId, CharArray) -> Unit) {
    var secret by remember(review.reviewId) { mutableStateOf("") }
    var confirmed by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId) { onDispose { secret = ""; confirmed = false } }
    SectionHeading(review.branchName)
    ExpandableDetailsSection(t("Branch details", "بيانات الفرع")) { BranchDetails(review) }
    ReviewField(t("Installer login", "معرّف مسؤول التثبيت"), installerLogin)
    fun submit() {
        if (!enabled || !confirmed || secret.length !in 12..256) return
        val owned = secret.toCharArray()
        secret = ""; confirmed = false
        try { issue(review.reviewId, owned) }
        finally { owned.fill('\u0000') }
    }
    SetupSecret(secret, { secret = it; confirmed = false }, t("Installer password", "كلمة مرور مسؤول التثبيت"),
        enabled, ::submit, passwordError(secret))
    Consent(t("Set up this device for this branch", "إعداد هذا الجهاز لهذا الفرع"), confirmed, enabled) { confirmed = it }
    PosPrimaryButton(t("Set up branch", "إعداد الفرع"), ::submit, Modifier.fillMaxWidth(),
        enabled && confirmed && secret.length >= 12)
}

/**
 * Complete typed D7 DATA review. Only a real controller binding offers separate password
 * submission; an unbound review remains read-only. No checkbox/digest manufactures approval.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun LocalSetupDefinitionReviewScreen(
    review: LocalSetupDefinitionReview,
    language: AppLanguage,
    modifier: Modifier = Modifier,
    enabled: Boolean = false,
    onSubmit: ((DomainId, CharArray, CharArray) -> Unit)? = null,
    onLock: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onLanguageChange: ((AppLanguage) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    val definition = review.snapshot.definition
    val account = definition.firstAccount
    val policy = account.policy
    val admission = definition.masterAdmission
    val coordinates = definition.allocation.coordinates
    val human = definition.human
    val grants = policy.grants
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        modifier.widthIn(max = 820.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                FlowRow(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    onBack?.let { back ->
                                        OutlinedButton(
                                            onClick = back,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.touchTarget(),
                                        ) {
                                            Text(t("Device choices", "خيارات الجهاز"))
                                        }
                                    }
                                    onLock?.let { lock ->
                                        OutlinedButton(
                                            onClick = lock,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.touchTarget(),
                                        ) {
                                            Text(t("Lock setup", "قفل الإعداد"))
                                        }
                                    }
                                    onLanguageChange?.let { change ->
                                        OutlinedButton(
                                            onClick = { change(language.toggle()) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.touchTarget(),
                                        ) {
                                            Text(if (language == AppLanguage.ENGLISH) "العربية" else "English")
                                        }
                                    }
                                }
                                SectionHeading(
                                    t("Review the COMPLETE original installation", "مراجعة التثبيت الأصلي الكامل"),
                                    t(
                                        "All grants, limits, configuration and device admission are shown. No hidden administrator preset.",
                                        "تظهر جميع الصلاحيات والحدود والإعدادات وقبول الجهاز. لا يوجد إعداد مدير مخفي.",
                                    ),
                                )
                                PosCard {
                                    CardHeading(t("Installation & authority summary", "ملخص التثبيت والسلطة"))
                                    ScopeDetails(coordinates.scope)
                                    ReviewField(t("Original request", "الطلب الأصلي"), definition.originalRequestId.value)
                                    ReviewField(t("Authority epoch", "حقبة السلطة"), definition.authorityEpoch.value.toString())
                                    ExpandableDetailsSection(
                                        title = t("Cryptographic keys & allocation digests", "المفاتيح التشفيرية وبصمات التخصيص"),
                                    ) {
                                        ReviewField(t("Definition digest", "بصمة التعريف"), review.snapshot.definitionDigest.value)
                                        ReviewField(t("Allocation digest", "بصمة التخصيص"), review.snapshot.allocationDigest.value)
                                        ReviewField(t("Original target key digest", "بصمة مفتاح الهدف الأصلي"), review.snapshot.originalTargetKeyDigest.value)
                                        ReviewField(t("Allocation", "التخصيص"), coordinates.allocationId.value)
                                        ReviewField(t("Installation", "التثبيت"), coordinates.installationId.value)
                                        ReviewField(t("Assignment", "التعيين"), coordinates.assignmentId.value)
                                        ReviewField(t("Device", "الجهاز"), coordinates.deviceId.value)
                                        ReviewField(t("Storage instance", "نسخة التخزين"), coordinates.storageInstanceId.value)
                                        ReviewField(t("Storage key ID", "معرّف مفتاح التخزين"), coordinates.storageKeyId.value)
                                        ReviewField(t("Pepper key ID", "معرّف مفتاح حماية كلمة المرور"), coordinates.pepperKeyId.value)
                                        ReviewField(t("Target signing key ID", "معرّف مفتاح توقيع الهدف"), coordinates.targetSigningKeyId.value)
                                        ReviewField(t("Native allocation binding", "الربط الأصلي للتخصيص"), definition.allocation.originalNativeBindingDigest.value)
                                        ReviewField(t("P1 root document digest", "بصمة وثيقة أصل P1"), definition.allocation.p1RootDocumentDigest.value)
                                        ReviewField(t("P1 delegation digest", "بصمة تفويض P1"), definition.allocation.p1DelegationDigest.value)
                                        ReviewField(t("P1 preparation digest", "بصمة تحضير P1"), definition.allocation.p1PreparationDigest.value)
                                        ReviewField(t("Target public key", "المفتاح العام للهدف"), publicHex(definition.allocation.copyTargetPublicKey()))
                                        ReviewField(t("Root ID", "معرّف الأصل"), human.rootId.value)
                                        ReviewField(t("Root key ID", "معرّف مفتاح الأصل"), human.rootKeyId.value)
                                        ReviewField(t("Human root digest", "بصمة أصل السلطة البشرية"), human.rootDocumentDigest.value)
                                        ReviewField(t("Founding action", "إجراء التأسيس"), human.foundingActionId.value)
                                        ReviewField(t("Founding body digest", "بصمة مضمون التأسيس"), human.foundingBodyDigest.value)
                                        ReviewField(t("Head authority", "سلطة الرئيس"), human.headAuthorityId.value)
                                        ReviewField(t("Head enrollment", "تسجيل الرئيس"), human.headEnrollmentId.value)
                                        ReviewField(t("Head installation key ID", "معرّف مفتاح اعتماد التثبيت للرئيس"), human.headInstallationKeyId.value)
                                        ReviewField(
                                            t("Head installation public key", "المفتاح العام لاعتماد التثبيت للرئيس"),
                                            publicHex(human.copyHeadInstallationPublicKey()),
                                        )
                                    }
                                }
                                PosCard {
                                    CardHeading(t("Separate first employee", "الموظف الأول المنفصل"))
                                    ReviewField(t("Independent company head login", "معرّف رئيس الشركة المستقل"), review.headLogin)
                                    LocalSetupAccountIdentityReview(account)
                                }
                            }
                        }
                        itemsIndexed(grants) { index, grant -> GrantDetails(index, grant) }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                PosCard {
                                    LocalSetupAccountConfigurationReview(account)
                                }
                                PosCard {
                                    CardHeading(t("Complete master-device admission", "قبول الجهاز الرئيسي بالكامل"))
                                    ScopeDetails(admission.scope)
                                    ReviewField(t("Device", "الجهاز"), admission.deviceId.value)
                                    ReviewField(t("Admission revision", "مراجعة القبول"), admission.revision.value.toString())
                                    ReviewField(
                                        t("Requested admission", "القبول المطلوب"),
                                        if (admission.admitted) t("Yes", "نعم") else t("No", "لا"),
                                        code = false,
                                    )
                                    ReviewField(t("Public key identifier", "معرّف المفتاح العام"), admission.publicKeyIdentifier ?: t("Absent", "غير موجود"))
                                    ReviewField(t("Public fingerprint", "البصمة العامة"), admission.publicFingerprint ?: t("Absent", "غير موجودة"))
                                    ReviewField(
                                        t("Declared capability codes", "رموز القدرات المعلنة"),
                                        admission.capabilities.sorted().joinToString("\n").ifEmpty { t("None", "لا شيء") },
                                    )
                                    Notice(
                                        t(
                                            "Capability descriptions and public fingerprints are not current transport or master admission.",
                                            "أوصاف القدرات والبصمات العامة ليست قبولًا حاليًا للاتصال أو الجهاز الرئيسي.",
                                        ),
                                    )
                                    if (onSubmit == null) {
                                        Notice(
                                            t(
                                                "Read-only installation data; no native submission is bound to this screen.",
                                                "بيانات تثبيت للقراءة فقط؛ لا يوجد إرسال أصلي مرتبط بهذه الشاشة.",
                                            ),
                                        )
                                    } else {
                                        FirstAccountSubmission(review, enabled, onSubmit)
                                    }
                                    onRefresh?.let { refresh ->
                                        OutlinedButton(
                                            onClick = refresh,
                                            enabled = enabled,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) {
                                            Text(t("Discard an unsubmitted draft / reread the retained original", "تجاهل مسودة غير مرسلة / إعادة قراءة الأصل المحفوظ"))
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

@Composable
internal fun SetupInput(value: String, change: (String) -> Unit, label: String, enabled: Boolean, maximum: Int, error: String? = null) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= maximum) change(it) },
        label = { Text(label) },
        isError = error != null,
        supportingText = if (error == null) null else ({ Text(error) }),
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
    )
}

@Composable
internal fun SetupSecret(value: String, change: (String) -> Unit, label: String, enabled: Boolean,
    submit: (() -> Unit)? = null, error: String? = null) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 256) change(it) },
        label = { Text(label) },
        isError = error != null,
        supportingText = if (error == null) null else ({ Text(error) }),
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = if (submit == null) ImeAction.Next else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }, onDone = { submit?.invoke() }),
    )
}

@Composable
internal fun Consent(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().touchTarget().toggleable(value = checked, enabled = enabled,
        role = Role.Checkbox, onValueChange = change), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, modifier = Modifier.padding(top = 12.dp))
    }
}

private fun publicHex(bytes: ByteArray): String = try {
    val alphabet = "0123456789abcdef"
    buildString(bytes.size * 2) { bytes.forEach { val n = it.toInt() and 255; append(alphabet[n ushr 4]); append(alphabet[n and 15]) } }
} finally { bytes.fill(0) }

@Composable
internal fun t(english: String, arabic: String): String =
    if (LocalAppLanguage.current == AppLanguage.ARABIC) arabic else english

@Composable
private fun protectionText(value: SelfOwnedKeyProtectionV1): String = when (value) {
    SelfOwnedKeyProtectionV1.OS_ISOLATED -> LocalAppLanguage.current.text(localPlatformOsIsolatedCustodyLabel())
    SelfOwnedKeyProtectionV1.SECURE_HARDWARE -> t("Secure hardware required", "عتاد آمن مطلوب")
    SelfOwnedKeyProtectionV1.STRONGBOX -> t("StrongBox required", "StrongBox مطلوب")
}

@Composable
internal fun workText(work: LocalSetupWork): String = when (work) {
    LocalSetupWork.OPENING_LOCAL_AUTHORITY -> t("Opening the local authority owner…", "فتح مالك السلطة المحلية…")
    LocalSetupWork.PREPARING_COMPANY -> t("Retaining the original company action…", "حفظ إجراء الشركة الأصلي…")
    LocalSetupWork.RETAINING_COMPANY -> t("Retaining independent installer/head credentials…", "حفظ بيانات دخول مستقلة للمثبت والرئيس…")
    LocalSetupWork.READING_ORIGINAL_COMPANY -> t("Reading only the original local company…", "قراءة الشركة المحلية الأصلية فقط…")
    LocalSetupWork.RESUMING_ORIGINAL_COMPANY -> t("Continuing only the original company key intents…", "متابعة نوايا مفاتيح الشركة الأصلية فقط…")
    LocalSetupWork.INSPECTING_LOCAL_AUTHORITY -> t("Reading retained company state…", "قراءة حالة الشركة المحفوظة…")
    LocalSetupWork.PREPARING_BRANCH -> t("Reserving the original branch IDs…", "حجز معرّفات الفرع الأصلية…")
    LocalSetupWork.RETAINING_PREPARATION -> t("Retaining original native preparation…", "حفظ التحضير الأصلي للبيئة الأصلية…")
    LocalSetupWork.PREPARING_ORIGINAL_TARGET -> t("Preparing only the original native target…", "تحضير الهدف الأصلي فقط…")
    LocalSetupWork.READING_ORIGINAL_RECEIPT -> t("Reading the original history and receipt…", "قراءة السجل والإيصال الأصليين…")
    LocalSetupWork.CLOSING_NATIVE_OWNER -> t("Waiting for actual native close…", "بانتظار الإغلاق الفعلي…")
    LocalSetupWork.OPENING_ORIGINAL_INSTALLATION -> t("Opening only the original installation owner…", "فتح مالك التثبيت الأصلي فقط…")
    LocalSetupWork.REVIEWING_FIRST_ACCOUNT -> t("Checking the complete first-account definition…", "فحص تعريف الحساب الأول الكامل…")
    LocalSetupWork.INSTALLING_FIRST_ACCOUNT -> t("Awaiting original approval, durable installation and acknowledgement…", "بانتظار الاعتماد الأصلي والتثبيت الدائم والإقرار…")
    LocalSetupWork.ACKNOWLEDGING_ORIGINAL_INSTALLATION -> t("Completing only the original company acknowledgement…", "إكمال إقرار الشركة الأصلي فقط…")
    LocalSetupWork.CONNECTING_ORIGINAL_LOCAL_CLIENT -> t("Opening protected original client journals…", "فتح سجلات العميل الأصلي المحمية…")
    LocalSetupWork.READING_EMPLOYEE_ENROLLMENT -> t("Reading the exact retained employee original…", "قراءة الأصل المحفوظ للموظف بعينه…")
    LocalSetupWork.RETAINING_EMPLOYEE_ENROLLMENT -> t("Retaining the employee's original request identity…", "حفظ هوية طلب الموظف الأصلي…")
    LocalSetupWork.REVIEWING_EMPLOYEE_ENROLLMENT -> t("Retaining the complete employee definition for review…", "حفظ تعريف الموظف الكامل للمراجعة…")
    LocalSetupWork.APPROVING_EMPLOYEE_ENROLLMENT -> t("Awaiting approval of this exact employee definition…", "بانتظار اعتماد تعريف الموظف هذا بعينه…")
    LocalSetupWork.ENROLLING_EMPLOYEE_ACCOUNT -> t("Awaiting the original account result…", "بانتظار نتيجة الحساب الأصلي…")
    LocalSetupWork.CONNECTING_EMPLOYEE_INTENT_JOURNAL -> t("Opening this employee's private work journal…", "فتح سجل عمل الموظف الخاص…")
    LocalSetupWork.READING_EMPLOYEE_POLICY -> t("Reading retained original employee policies…", "قراءة سياسات الموظفين الأصلية المحفوظة…")
    LocalSetupWork.PREPARING_EMPLOYEE_POLICY -> t("Preparing this complete original policy for review…", "تحضير هذه السياسة الأصلية كاملةً للمراجعة…")
    LocalSetupWork.APPROVING_EMPLOYEE_POLICY -> t("Awaiting named-head approval of this exact original policy…", "بانتظار اعتماد الرئيس المسمّى لهذه السياسة الأصلية بعينها…")
    LocalSetupWork.ACTIVATING_EMPLOYEE_POLICY -> t("Awaiting the original complete-policy activation…", "بانتظار تفعيل السياسة الكاملة الأصلي…")
    LocalSetupWork.LOOKING_UP_EMPLOYEE_POLICY -> t("Looking up only the original policy outcome…", "الاستعلام عن نتيجة السياسة الأصلية فقط…")
    LocalSetupWork.READING_DEVICE_ADMISSION -> t("Reading retained original native device actions…", "قراءة إجراءات الأجهزة الأصلية المحفوظة…")
    LocalSetupWork.APPROVING_DEVICE_ADMISSION -> t("Awaiting named-head approval of this exact device original…", "بانتظار اعتماد الرئيس المسمّى لأصل الجهاز هذا بعينه…")
    LocalSetupWork.ADMITTING_DEVICE -> t("Awaiting this original device admission and native settlement…", "بانتظار قبول هذا الجهاز الأصلي وتسويته الأصلية…")
    LocalSetupWork.LOOKING_UP_DEVICE_ADMISSION -> t("Looking up only this original device outcome…", "الاستعلام عن نتيجة هذا الجهاز الأصلي فقط…")
    LocalSetupWork.READING_FRESH_DEVICE_PAIRING -> t("Reading the exact original pairing context…", "قراءة سياق الاقتران الأصلي الدقيق…")
    LocalSetupWork.PREPARING_FRESH_DEVICE_TARGET -> t("Retaining intent and preparing the new physical target…", "حفظ النية وتحضير الهدف الفعلي الجديد…")
    LocalSetupWork.ACQUIRING_FRESH_DEVICE_SDK -> t("Acquiring this target's original SDK identity…", "الحصول على هوية SDK الأصلية لهذا الهدف…")
    LocalSetupWork.PREPARING_FRESH_DEVICE_CHALLENGE -> t("Preparing the exact original Master challenge…", "تحضير تحدي الجهاز الرئيسي الأصلي الدقيق…")
    LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE -> t("Producing only the original target possession response…", "إنتاج استجابة حيازة المفتاح الأصلية للهدف فقط…")
    LocalSetupWork.PROVING_FRESH_DEVICE_TARGET -> t("Asking the original Master to verify this target proof…", "طلب التحقق من إثبات هذا الهدف من الجهاز الرئيسي الأصلي…")
    LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT -> t("Reading the complete pairing document for review…", "قراءة مستند الاقتران الكامل للمراجعة…")
    LocalSetupWork.RETIRING_UNSIGNED_DEVICE_PAIRING -> t("Retiring the exact known-unsigned pairing…", "إنهاء الاقتران المعروف دون توقيع بعينه…")
    LocalSetupWork.CONTINUING_UNSIGNED_DEVICE_PAIRING -> t("Allocating the next original target response…", "تخصيص استجابة الهدف الأصلية التالية…")
    LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT -> t("Exporting the exact retained original document…", "تصدير المستند الأصلي المحفوظ بعينه…")
    LocalSetupWork.VERIFYING_APPROVED_PAIRING_MASTER -> t("Verifying the selected original Master and retaining its exact approval…", "التحقق من الجهاز الرئيسي الأصلي المختار وحفظ اعتماده الدقيق…")
    LocalSetupWork.STARTING_LAN_HOST -> t("Starting the retained Master's explicit LAN Host…", "بدء مضيف الشبكة المحلية الصريح للجهاز الرئيسي المحفوظ…")
    LocalSetupWork.CONNECTING_LAN_CLIENT -> t("Transferring this original target and connecting the selected LAN Client…", "نقل هذا الهدف الأصلي ووصل عميل الشبكة المحلية المختار…")
    LocalSetupWork.READING_LAN_ATTACHMENT -> t("Reobserving only this retained LAN attachment…", "رصد اتصال الشبكة المحلية المحفوظ هذا فقط مجددًا…")
    LocalSetupWork.CLOSING_LAN_ATTACHMENT -> t("Waiting for this LAN attachment's actual close…", "بانتظار الإغلاق الفعلي لاتصال الشبكة المحلية هذا…")
    LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_STOP -> t("Authenticating current authority for the intentional local-master stop…", "جارٍ التحقق من السلطة الحالية لإيقاف الجهاز الرئيسي المحلي صراحةً…")
    LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_RESUME -> t("Authenticating current authority, then reopening only the same original installation…", "جارٍ التحقق من السلطة الحالية ثم إعادة فتح التثبيت الأصلي نفسه فقط…")
    LocalSetupWork.READING_MASTER_BACKUPS -> t("Reading and authenticating the retained encrypted backups…", "جارٍ قراءة النسخ الاحتياطية المشفرة المحفوظة والتحقق منها…")
    LocalSetupWork.CREATING_MASTER_BACKUP -> t("Capturing a consistent encrypted Master backup…", "جارٍ التقاط نسخة احتياطية مشفرة ومتسقة للجهاز الرئيسي…")
    LocalSetupWork.VERIFYING_MASTER_BACKUP -> t("Verifying the selected encrypted backup end to end…", "جارٍ التحقق الكامل من النسخة الاحتياطية المشفرة المحددة…")
    LocalSetupWork.RESTORING_MASTER_BACKUP -> t("Restoring the selected backup into a separate held candidate…", "جارٍ استعادة النسخة المحددة إلى مرشح منفصل معلّق…")
    LocalSetupWork.READING_STORAGE_MAINTENANCE -> t("Inspecting 90-day storage retention and compaction eligibility…", "جارٍ فحص الاحتفاظ لـ 90 يومًا وأهلية ضغط التخزين…")
    LocalSetupWork.RUNNING_STORAGE_COMPACTION -> t("Running backup-gated 90-day Master history compaction…", "جارٍ تشغيل ضغط السجل المرتبط بالنسخ الاحتياطي لمدة 90 يومًا…")
    LocalSetupWork.PRUNING_CLIENT_ARCHIVE -> t("Pruning sealed client archive segments older than 90 days…", "جارٍ تقليم مقاطع أرشيف العميل المختومة الأقدم من 90 يومًا…")
}

/**
 * Encrypted full-state Master backups. Create runs only through the operational Master; restore is
 * offered only while explicitly STOPPED and the Master itself re-checks the authenticated STOP
 * binding. A restore yields a separate HELD candidate, never live state or writer admission.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MasterBackupSection(view: LocalSetupView, controller: LocalSetupController, enabled: Boolean, restore: Boolean) {
    PosCard {
        CardHeading(
            t("Encrypted Master backups", "النسخ الاحتياطية المشفرة للجهاز الرئيسي"),
            if (restore) {
                t(
                    "Restore a verified archive into a separate held candidate without changing live state.",
                    "استعد أرشيفًا موثّقًا إلى مرشح منفصل معلّق دون تغيير الحالة الحية.",
                )
            } else {
                t(
                    "Encrypted full-state backups sealed by this station's protected recovery key.",
                    "نسخ احتياطية مشفرة كاملة مختومة بمفتاح الاسترداد المحمي لهذا الجهاز.",
                )
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = controller::refreshMasterBackups,
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(t("Read backups", "قراءة النسخ"))
            }
            if (!restore) {
                Button(
                    onClick = controller::createMasterBackup,
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(t("Back up now", "نسخ احتياطي الآن"))
                }
            }
        }
        val backups = view.masterBackups
        if (backups != null) {
            backups.chainIntact?.let { intact ->
                Notice(
                    if (intact) t("Backup chain authenticated.", "سلسلة النسخ موثّقة.")
                    else t("Backup chain is NOT intact. Keep every archive; do not delete or replace files.", "سلسلة النسخ غير سليمة. احتفظ بكل الأرشيفات؛ لا تحذف الملفات أو تستبدلها."),
                    caution = !intact,
                )
            }
            backups.outcome?.let { outcome ->
                val text = when (outcome) {
                    LocalSetupMasterBackupOutcome.CREATED -> t("Backup created.", "أُنشئت النسخة الاحتياطية.")
                    LocalSetupMasterBackupOutcome.NOT_DUE -> t("No backup was due.", "لم تحن نسخة احتياطية.")
                    LocalSetupMasterBackupOutcome.CREATE_FAILED -> t("Backup was not created.", "لم تُنشأ النسخة الاحتياطية.")
                    LocalSetupMasterBackupOutcome.VERIFIED -> t("Backup verified.", "تم التحقق من النسخة.")
                    LocalSetupMasterBackupOutcome.VERIFY_REFUSED -> t("Backup verification refused.", "رُفض التحقق من النسخة.")
                    LocalSetupMasterBackupOutcome.RESTORE_HELD -> t("Restored into a separate HELD candidate. Nothing live changed.", "استُعيدت إلى مرشح منفصل معلّق. لم يتغير شيء حي.")
                    LocalSetupMasterBackupOutcome.RESTORE_REFUSED -> t("Restore refused.", "رُفضت الاستعادة.")
                    LocalSetupMasterBackupOutcome.RESTORE_QUARANTINED -> t("Restore candidate quarantined.", "عُزل مرشح الاستعادة.")
                }
                val failed = outcome in setOf(
                    LocalSetupMasterBackupOutcome.CREATE_FAILED,
                    LocalSetupMasterBackupOutcome.VERIFY_REFUSED,
                    LocalSetupMasterBackupOutcome.RESTORE_REFUSED,
                    LocalSetupMasterBackupOutcome.RESTORE_QUARANTINED,
                )
                Notice(text + (backups.reason?.let { " ($it)" } ?: ""), caution = failed)
            }
            if (backups.entries.isEmpty()) Notice(t("No retained backups.", "لا توجد نسخ محفوظة."))
            backups.entries.sortedByDescending { it.sequence }.forEach { entry ->
                val formattedTimestamp = BilingualRtlFormatting.isolateCode(
                    runCatching { UtcInstant(Instant.fromEpochMilliseconds(entry.createdAtEpochMillis)).canonicalString() }
                        .getOrElse { entry.createdAtEpochMillis.toString() },
                )
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "#${entry.sequence} · $formattedTimestamp · " +
                            (if (entry.scheduled) t("scheduled", "مجدولة") else t("on demand", "عند الطلب")) +
                            " · ${entry.snapshotBytes} B",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { controller.verifyMasterBackup(entry.backupId) },
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) { Text(t("Verify", "تحقق")) }
                        if (restore) {
                            Button(
                                onClick = { controller.restoreMasterBackup(entry.backupId) },
                                enabled = enabled,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(t("Restore to held candidate", "استعادة إلى مرشح معلّق")) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 90-day storage compaction & client archive maintenance UI (#730 / Decision #6).
 * Strictly enforces >= 90 days retention, >= 4,096 positions, >= 4 MiB trailing window,
 * verified encrypted backup proof, and protection of active holds & open operational records.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageMaintenanceSection(view: LocalSetupView, controller: LocalSetupController, enabled: Boolean) {
    val language = LocalAppLanguage.current
    val maintenance = view.storageMaintenance
    val retentionDays = maintenance?.retentionDays ?: 90
    val pruneSupported = maintenance?.clientArchivePruneSupported != false
    val pruneEnabled = enabled && pruneSupported
    val needsAttention = maintenance != null && (
        maintenance.hasActiveHolds ||
            maintenance.backupChainIntact == false ||
            maintenance.outcome in setOf(LocalSetupMaintenanceOutcome.REFUSED, LocalSetupMaintenanceOutcome.UNAVAILABLE)
        )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // --- 1. Routine Storage Maintenance ---
        PosCard(padding = PaddingValues(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    t("Storage & compaction maintenance", "صيانة التخزين وضغط السجل"),
                    t(
                        "Protects recent branch history and open records before safely compacting archived history.",
                        "يحمي سجل الفرع الحديث والسجلات المفتوحة قبل ضغط السجل المؤرشف بأمان.",
                    ),
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (needsAttention) t("Needs attention", "يتطلب انتباهًا") else t("Healthy", "سليم"),
                    caution = needsAttention,
                )
            }

            if (maintenance != null) {
                val eligibleSizeText = formatStorageBytes(maintenance.eligibleRawBytes, language)
                val protectedTailText = formatStorageBytes(maintenance.minimumCursorLagBytes, language)
                val statusCaption = if (maintenance.eligibleRawBytes > 0L) {
                    t("$eligibleSizeText ready to compact", "$eligibleSizeText جاهز للضغط")
                } else {
                    t("Backup-verified compaction", "ضغط موثّق بالنسخ الاحتياطي")
                }
                val openValue = if (language == AppLanguage.ARABIC) {
                    BilingualRtlFormatting.isolateCode(maintenance.openOperationalRecordCount.toString())
                } else {
                    maintenance.openOperationalRecordCount.toString()
                }
                val openCaption = openRecordsCaption(maintenance.openOperationalRecordCount)

                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 520.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KpiMetricTile(
                                label = t("Status", "الحالة"),
                                value = if (needsAttention) t("Needs attention", "يتطلب انتباهًا") else t("Healthy", "سليم"),
                                caption = statusCaption,
                                accent = !needsAttention,
                                modifier = Modifier.weight(1f),
                            )
                            KpiMetricTile(
                                label = t("Protected history", "السجل المحمي"),
                                value = t(
                                    "${maintenance.retentionDays} days",
                                    "${BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString())} يومًا",
                                ),
                                caption = t("Min $protectedTailText tail kept", "الحد الأدنى $protectedTailText محفوظ"),
                                modifier = Modifier.weight(1f),
                            )
                            KpiMetricTile(
                                label = t("Open records", "السجلات المفتوحة"),
                                value = openValue,
                                caption = openCaption,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiMetricTile(
                                label = t("Status", "الحالة"),
                                value = if (needsAttention) t("Needs attention", "يتطلب انتباهًا") else t("Healthy", "سليم"),
                                caption = statusCaption,
                                accent = !needsAttention,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            KpiMetricTile(
                                label = t("Protected history", "السجل المحمي"),
                                value = t(
                                    "${maintenance.retentionDays} days",
                                    "${BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString())} يومًا",
                                ),
                                caption = t("Min $protectedTailText tail kept", "الحد الأدنى $protectedTailText محفوظ"),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            KpiMetricTile(
                                label = t("Open records", "السجلات المفتوحة"),
                                value = openValue,
                                caption = openCaption,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = controller::refreshStorageMaintenance,
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(t("Check storage status", "فحص حالة التخزين"))
                }
                PosPrimaryButton(
                    text = t("Run safe compaction", "تشغيل الضغط الآمن"),
                    onClick = controller::runStorageCompactionNow,
                    enabled = enabled,
                )
            }

            if (maintenance != null) {
                if (maintenance.hasActiveHolds) {
                    val holdsWord = t("yes", "نعم")
                    Notice(
                        t(
                            "Protection active: active holds=$holdsWord, open operational records=${maintenance.openOperationalRecordCount}.",
                            "الحماية نشطة: تعليقات نشطة=$holdsWord، سجلات تشغيلية مفتوحة=${BilingualRtlFormatting.isolateCode(maintenance.openOperationalRecordCount.toString())}.",
                        ),
                        caution = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                maintenance.outcome?.let { outcome ->
                    val label = when (outcome) {
                        LocalSetupMaintenanceOutcome.INSPECTED -> t("Storage status refreshed.", "تم تحديث حالة التخزين.")
                        LocalSetupMaintenanceOutcome.COMPACTED -> t(
                            "Sealed and saved archive for ${maintenance.compactedOperations ?: 0} historical operations after verifying encrypted backup coverage.",
                            "تم ختم وحفظ أرشيف لـ ${BilingualRtlFormatting.isolateCode((maintenance.compactedOperations ?: 0).toString())} عملية تاريخية بعد التحقق من تغطية النسخة الاحتياطية المشفرة.",
                        )
                        LocalSetupMaintenanceOutcome.NOTHING_ELIGIBLE -> t(
                            "No historical operations older than ${maintenance.retentionDays} days are eligible yet.",
                            "لا توجد عمليات تاريخية أقدم من ${BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString())} يومًا مؤهلة للضغط بعد.",
                        )
                        LocalSetupMaintenanceOutcome.REFUSED -> t(
                            "Compaction refused by safety guard.",
                            "رُفض الضغط بواسطة حارس الأمان.",
                        )
                        LocalSetupMaintenanceOutcome.BUSY -> t(
                            "Master is currently busy; maintenance was deferred without interrupting checkout.",
                            "الجهاز الرئيسي مشغول حاليًا؛ أُجّلت الصيانة دون تعطيل البيع.",
                        )
                        LocalSetupMaintenanceOutcome.UNAVAILABLE -> t(
                            "Storage maintenance is unavailable for the current Master state.",
                            "صيانة التخزين غير متاحة لحالة الجهاز الرئيسي الحالية.",
                        )
                        LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_PRUNED -> t(
                            "Pruned ${maintenance.prunedClientSegments ?: 0} sealed client archive segments (${formatStorageBytes(maintenance.reclaimedClientBytes ?: 0L, language)} reclaimed).",
                            "تم تقليم ${BilingualRtlFormatting.isolateCode((maintenance.prunedClientSegments ?: 0).toString())} مقاطع أرشيف عميل مختومة (استُعيد ${formatStorageBytes(maintenance.reclaimedClientBytes ?: 0L, language)}).",
                        )
                        LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_NOTHING_ELIGIBLE -> t(
                            "No sealed client archive segments older than ${maintenance.retentionDays} days are eligible.",
                            "لا توجد مقاطع أرشيف عميل مختومة أقدم من ${BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString())} يومًا مؤهلة للتقليم.",
                        )
                    }
                    val caution = outcome in setOf(LocalSetupMaintenanceOutcome.REFUSED, LocalSetupMaintenanceOutcome.UNAVAILABLE)
                    val reasonSuffix = maintenance.reason?.takeIf { it.isNotBlank() }?.let {
                        " (${BilingualRtlFormatting.isolateCode(it)})"
                    }.orEmpty()
                    Notice(
                        label + reasonSuffix,
                        caution = caution,
                        modifier = Modifier.semantics {
                            liveRegion = if (caution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                        },
                    )
                }

                ExpandableDetailsSection(
                    title = t("Technical storage details", "تفاصيل التخزين التقنية"),
                    subtitle = t(
                        "Journal head, protected floor, WAL checkpoint, and raw counters",
                        "رأس السجل والحد المحمي ونقطة فحص ${BilingualRtlFormatting.isolateCode("WAL")} والعدادات التقنية",
                    ),
                    initiallyExpanded = false,
                ) {
                    val lagMiB = maintenance.minimumCursorLagBytes / (1024 * 1024)
                    Text(
                        t(
                            "Policy floor: ${maintenance.retentionDays} days · ${maintenance.minimumCursorLagPositions} positions · $lagMiB MiB trailing WAL window",
                            "الحد الأدنى للسياسة: ${BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString())} يومًا · ${BilingualRtlFormatting.isolateCode(maintenance.minimumCursorLagPositions.toString())} موضعًا · ${BilingualRtlFormatting.isolateCode("$lagMiB MiB")} من ذيل ${BilingualRtlFormatting.isolateCode("WAL")}",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                    maintenance.headSequence?.let { head ->
                        val floor = maintenance.effectiveProtectedFloor ?: 1L
                        val eligibleFmt = formatStorageBytes(maintenance.eligibleRawBytes, language)
                        Text(
                            t(
                                "Journal head: #$head · protected floor: #$floor · eligible ops: ${maintenance.eligibleOperationCount} ($eligibleFmt / ${maintenance.eligibleRawBytes} B)",
                                "رأس السجل: ${BilingualRtlFormatting.isolateCode("#$head")} · الحد المحمي: ${BilingualRtlFormatting.isolateCode("#$floor")} · العمليات المؤهلة: ${BilingualRtlFormatting.isolateCode(maintenance.eligibleOperationCount.toString())} ($eligibleFmt)",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                    Text(
                        t(
                            "Active holds: ${if (maintenance.hasActiveHolds) "yes" else "no"} · Open operational records: ${maintenance.openOperationalRecordCount}",
                            "تعليقات نشطة: ${if (maintenance.hasActiveHolds) "نعم" else "لا"} · سجلات تشغيلية مفتوحة: ${BilingualRtlFormatting.isolateCode(maintenance.openOperationalRecordCount.toString())}",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
        }

        // --- 2. Separate Archive Cleanup Card ---
        PosCard(padding = PaddingValues(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    t("Archive cleanup", "تنظيف الأرشيف"),
                    t(
                        "Reclaim local disk space by removing sealed client archive copies older than $retentionDays days.",
                        "توفير المساحة المحلية عبر إزالة نسخ أرشيف العميل المختومة الأقدم من ${BilingualRtlFormatting.isolateCode(retentionDays.toString())} يومًا.",
                    ),
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = t("Local cache only", "ذاكرة محلية فقط"),
                    caution = true,
                )
            }
            Notice(
                t(
                    "Only sealed local client archive segments older than $retentionDays days are removed. Master branch records, verified backups, and open operational records are never deleted.",
                    "تُزال فقط مقاطع أرشيف العميل المحلي المختومة الأقدم من ${BilingualRtlFormatting.isolateCode(retentionDays.toString())} يومًا. لا تُحذف سجلات الخادم الرئيسي أو النسخ الاحتياطية الموثّقة أو السجلات المفتوحة.",
                ),
                caution = true,
            )
            OutlinedButton(
                onClick = controller::pruneClientArchiveNow,
                enabled = pruneEnabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(
                    t(
                        "Remove archive copies older than $retentionDays days",
                        "حذف نسخ الأرشيف المحلية الأقدم من ${BilingualRtlFormatting.isolateCode(retentionDays.toString())} يومًا",
                    ),
                )
            }
            if (!pruneSupported) {
                Text(
                    t(
                        "Client archive pruning is unavailable on this station because no local client archive pruner is attached.",
                        "تقليم أرشيف العميل غير متاح على هذه المحطة لعدم وجود أرشيف عميل محلي مرتبط بها.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }
    }
}

private fun formatStorageBytes(bytes: Long, language: AppLanguage): String {
    val safe = bytes.coerceAtLeast(0L)
    val raw = when {
        safe >= 1_073_741_824L -> {
            val tenths = (safe * 10L + 536_870_912L) / 1_073_741_824L
            "${tenths / 10}.${tenths % 10} GB"
        }
        safe >= 1_048_576L -> {
            val tenths = (safe * 10L + 524_288L) / 1_048_576L
            "${tenths / 10}.${tenths % 10} MB"
        }
        safe >= 1_024L -> {
            val tenths = (safe * 10L + 512L) / 1_024L
            "${tenths / 10}.${tenths % 10} KB"
        }
        else -> "$safe B"
    }
    return if (language == AppLanguage.ARABIC) BilingualRtlFormatting.isolateCode(raw) else raw
}

@Composable
private fun openRecordsCaption(count: Int): String = when (count) {
    0 -> t("No open records", "لا توجد سجلات مفتوحة")
    1 -> t("1 open record protected", "سجل واحد مفتوح محمي")
    2 -> t("2 open records protected", "سجلان مفتوحان محميان")
    else -> t(
        "$count open records protected",
        "${BilingualRtlFormatting.isolateCode(count.toString())} سجلات مفتوحة محمية",
    )
}

@Composable
private fun LifecycleAuthorityForm(
    title: String,
    submit: (String, CharArray) -> Unit,
    enabled: Boolean,
) {
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { login = ""; password = "" } }
    PosCard {
        CardHeading(title)
        Notice(
            t(
                "This action requires the employee's current local login, password and an explicitly granted MASTER_LIFECYCLE administration permission. A UI lock, setup button or cached role is not authority, and a refused action changes no launch state.",
                "يتطلب هذا الإجراء تسجيل دخول الموظف المحلي الحالي وكلمة مروره وصلاحية MASTER_LIFECYCLE الإدارية الممنوحة صراحةً. قفل الواجهة أو زر الإعداد أو الدور المحفوظ ليس سلطة، والإجراء المرفوض لا يغير حالة التشغيل.",
            ),
            caution = true,
        )
        SetupInput(login, { login = it }, t("Current employee login", "معرّف الموظف الحالي"), enabled, 128)
        SetupSecret(password, { password = it }, t("Current employee password", "كلمة مرور الموظف الحالية"), enabled)
        PosPrimaryButton(
            text = t("Authenticate and continue", "التحقق والمتابعة"),
            onClick = {
                if (enabled && login.isNotBlank() && password.length >= 4) {
                    val selected = login
                    val owned = password.toCharArray()
                    login = ""; password = ""
                    submit(selected, owned)
                }
            },
            enabled = enabled && login.isNotBlank() && password.length >= 4,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun problemText(problem: LocalSetupProblem): String = when (problem) {
    LocalSetupProblem.BUSY -> t("Original work is still owned or busy; no duplicate was started.", "العمل الأصلي لا يزال مملوكًا أو مشغولًا؛ لم يبدأ عمل مكرر.")
    LocalSetupProblem.INVALID_INPUT -> t("Check the exact input. Invalid or missing values are refused; entered text is not silently normalized.", "تحقق من المدخلات الدقيقة. تُرفض القيم المفقودة أو غير الصحيحة؛ ولا يُعدّل النص المدخل تلقائيًا.")
    LocalSetupProblem.AUTHENTICATION_REFUSED -> t("Local human authentication was refused.", "رُفض التحقق من هوية الشخص محليًا.")
    LocalSetupProblem.THROTTLED -> t("The protected local authentication delay remains in force.", "لا يزال تأخير التحقق المحلي المحمي ساريًا.")
    LocalSetupProblem.UNSUPPORTED_PLATFORM -> t("This native engineering profile is unsupported on this device.", "هذا الملف الهندسي الأصلي غير مدعوم على الجهاز.")
    LocalSetupProblem.INVALID_APPLICATION -> t("Installed application or native custody could not be confirmed.", "تعذر تأكيد التطبيق المثبت أو حيازة البيئة الأصلية.")
    LocalSetupProblem.USER_LOCKED -> t("Unlock the device's operating-system user first.", "افتح قفل مستخدم نظام التشغيل أولًا.")
    LocalSetupProblem.CAPACITY_EXHAUSTED -> t("Required durable capacity is unavailable. No reduced definition was substituted.", "السعة الدائمة المطلوبة غير متاحة. لم يُستبدل التعريف بتعريف ناقص.")
    LocalSetupProblem.ORIGINAL_ACTION_REQUIRED -> t("The exact retained original action is required; do not create a replacement.", "يلزم الإجراء الأصلي المحفوظ بعينه؛ لا تنشئ بديلًا.")
    LocalSetupProblem.ISSUANCE_WITHDRAWN -> t("New issuance was disabled. Existing evidence is preserved.", "عُطّل الإصدار الجديد. الأدلة الموجودة محفوظة.")
    LocalSetupProblem.STATE_UNCERTAIN -> t("Original state is uncertain; do not delete, reset or recreate it.", "الحالة الأصلية غير مؤكدة؛ لا تحذفها أو تصفّرها أو تعيد إنشاءها.")
    LocalSetupProblem.NATIVE_UNAVAILABLE -> t("The native owner is unavailable. No successful installation is claimed.", "المالك الأصلي غير متاح. لا يُدّعى نجاح التثبيت.")
    LocalSetupProblem.CLOSE_UNCONFIRMED -> t("Actual native close is unconfirmed; replacement ownership remains blocked.", "الإغلاق الفعلي غير مؤكد؛ تظل الملكية البديلة محجوبة.")
    LocalSetupProblem.HEAD_ENROLLMENT_REQUIRED -> t("The original independent head enrollment is required.", "يلزم تسجيل الرئيس المستقل الأصلي.")
    LocalSetupProblem.ORIGINAL_TARGET_OWNER_REQUIRED -> t("This step requires the genuine original target owner, not a separate provisioner.", "تتطلب الخطوة المالك الفعلي للهدف الأصلي، وليس مثبتًا منفصلًا.")
    LocalSetupProblem.FULL_INSTALLATION_HELD -> t("Full original installation and operational admission remain held.", "التثبيت الأصلي الكامل والقبول التشغيلي معلّقان.")
    LocalSetupProblem.RUNTIME_PUBLICATION_HELD -> t("The installation is retained, but no usable local client is currently published. Complete the explicit journal connection if available; held native history cannot be bypassed.",
        "التثبيت محفوظ، لكن لا يوجد عميل محلي متاح حاليًا. أكمل اتصال السجلات الصريح إن كان متاحًا؛ ولا يمكن تجاوز تعليق السجل الأصلي.")
    LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE -> t("Client enrollment or existing journal verification did not complete. No empty replacement was created. Keep the original files and keys; interrupted or inconsistent state requires reconciliation.",
        "لم يكتمل تسجيل العميل أو التحقق من السجلات الموجودة. لم يُنشأ بديل فارغ. احتفظ بالملفات والمفاتيح الأصلية؛ فالحالة المنقطعة أو غير المتسقة تحتاج إلى تسوية.")
    LocalSetupProblem.ORIGINAL_KEY_PREPARATION_REQUIRED -> t("The original native key preparation must be continued explicitly; no replacement keys or IDs are allowed.", "يجب متابعة تحضير المفاتيح الأصلي صراحةً؛ ولا يُسمح بمفاتيح أو معرّفات بديلة.")
    LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED -> t("The local master was explicitly stopped. Reopen the original installation deliberately; no new master or employee session was started.",
        "أُوقف الجهاز الرئيسي المحلي صراحةً. أعد فتح التثبيت الأصلي بإجراء واضح؛ لم يبدأ جهاز رئيسي جديد أو جلسة موظف.")
    LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE -> t("The saved startup or stop intent could not be verified. Keep the original storage and use explicit original-state recovery; no automatic repair was attempted.",
        "تعذر التحقق من نية التشغيل أو الإيقاف المحفوظة. احتفظ بالتخزين الأصلي واستخدم استرداد الحالة الأصلية صراحةً؛ لم تُجرَ محاولة إصلاح تلقائي.")
    LocalSetupProblem.STOP_BINDING_UNSUPPORTED -> t("This STOP record predates exact original-coordinate binding. It cannot be resumed as if it belonged to the currently visible original. Preserve storage and use explicit original recovery; no replacement binding or grant was invented.",
        "سجل الإيقاف هذا أقدم من ربط إحداثيات الأصل الدقيقة. لا يمكن استئنافه كأنه يخص الأصل الظاهر حاليًا. احتفظ بالتخزين واستخدم استرداد الأصل صراحةً؛ لم يُنشأ ربط أو تصريح بديل.")
}

/** Dedicated setup routes retain the same conspicuous synthetic composition label. */
@Composable
internal fun LocalSetupCompositionNotice(controller: LocalSetupController) {
    if (controller.compositionProfile !is com.ukkera.pos.security.LocalTrainingSdkProfileV1) return
    StatusPill(t("Demo mode · Separate store", "وضع تجريبي · متجر منفصل"), caution = true)
}
