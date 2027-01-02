package com.ukkera.pos.app.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.GrantDetails
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalUkkeraTokens
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosActionCardGroup
import com.ukkera.pos.app.ui.PosActionRow
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosInfoDetailsButton
import com.ukkera.pos.app.ui.PosModalSheet
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTechnicalDetailEntry
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosWizardStepper
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.sanitizeDisplayTitle
import com.ukkera.pos.app.ui.spotlightAnchor
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

private val SETUP_HUB_CASH_CUSTODY_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.CASH_OPEN,
    SecurityAction.CASH_READ,
    SecurityAction.ORDER_CREATE,
    SecurityAction.CASH_CONFIGURE,
)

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
    clientOnlyMode: Boolean = false,
    masterOnlyMode: Boolean = false,
    onOpenRegister: (() -> Unit)? = null,
    onOpenMasterAdmin: (() -> Unit)? = null,
    onPairCounterRegister: (() -> Unit)? = null,
    onOpenPeoplePermissions: (() -> Unit)? = null,
    autoStartMasterPairing: Boolean = false,
) {
    val view by controller.state.collectAsState()
    DisposableEffect(controller) { onDispose { controller.lockPresentation() } }
    // When returning to Setup after a prior screen disposal (which locks presentation to redact
    // sensitive fields off-screen), automatically resume presentation instead of trapping the user
    // on an intermediate "Setup paused / Resume setup" screen. Explicit in-session Lock actions
    // (after the screen has already been unlocked in this composition) continue to stay locked.
    var unlockedInComposition by remember(controller) { mutableStateOf(!view.locked) }
    LaunchedEffect(view.locked) {
        if (!view.locked) unlockedInComposition = true
    }
    val autoResumingOnEntry = view.locked && !unlockedInComposition &&
        view.phase !in setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)
    LaunchedEffect(controller, autoResumingOnEntry, view.work) {
        if (autoResumingOnEntry && view.work == null) {
            controller.resumePresentation()
        }
    }
    val guide = remember(controller, view.locked) { StoreSetupGuide() }
    val quickStoreProgress = quickStoreProgressUi(view.quickStoreProgressStep)
    val interrupted = quickStoreProgress == null && view.work == null && (view.lifecycleStopPending || view.lifecycleStopped ||
        guide.next == null && (
            view.phase in setOf(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, LocalSetupPhase.ORIGINAL_TARGET_RETAINED) ||
            view.phase == LocalSetupPhase.INSTALLATION_RETAINED && !view.localClientConnected
        ) ||
        view.phase in setOf(LocalSetupPhase.ORIGINAL_UNRESOLVED, LocalSetupPhase.ORIGINAL_COMPANY_PENDING,
            LocalSetupPhase.INSTALLATION_ACK_PENDING, LocalSetupPhase.ORIGINAL_RECEIPT_FOUND) ||
        view.problem in setOf(LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE, LocalSetupProblem.STATE_UNCERTAIN,
            LocalSetupProblem.CLOSE_UNCONFIRMED, LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE))
    var selectedBranchCurrency by remember(controller) { mutableStateOf(view.branchCurrency ?: Currency.EGP) }
    LaunchedEffect(view.branchCurrency) {
        view.branchCurrency?.let { selectedBranchCurrency = it }
    }
    val activeBranchCurrency = view.branchCurrency ?: selectedBranchCurrency
    val pairing = remember(controller, view.locked) { PairingJourney() }
    val editable = !view.locked && view.work == null && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED
    var enterClient by remember(controller, clientOnlyMode) { mutableStateOf(clientOnlyMode) }
    var enterMasterPairing by remember(controller, autoStartMasterPairing) { mutableStateOf(autoStartMasterPairing) }
    LaunchedEffect(controller, view, interrupted, lanPermissionGranted, enterClient, enterMasterPairing) {
        if (controller.state.value != view) return@LaunchedEffect
        if (interrupted) guide.stop()
        if (!editable) return@LaunchedEffect
        if (enterClient) {
            enterClient = false
            if (view.phase == LocalSetupPhase.CHOOSE_ROUTE && view.problem == null && controller.compositionProfile != null) {
                pairing.reset()
                controller.chooseFreshDeviceTarget()
                return@LaunchedEffect
            }
        }
        if (enterMasterPairing) {
            enterMasterPairing = false
            if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected && view.problem == null) {
                pairing.openMaster()
                controller.openFreshDevicePairing()
                return@LaunchedEffect
            }
        }
        if (!interrupted) guide.advance(controller, view, lanPermissionGranted)
    }
    // StateFlow may coalesce a quick refresh with identical results, including no adapters.
    LaunchedEffect(guide, guide.next, view, lanPermissionGranted) {
        if (guide.next == StoreStep.HOST && editable && lanPermissionGranted) {
            kotlinx.coroutines.delay(2500)
            if (guide.next == StoreStep.HOST && controller.state.value == view) guide.advance(controller, view, true)
        }
    }
    var showMasterRoleResetConfirm by remember(controller) { mutableStateOf(false) }
    var supportToolsModalOpen by remember(controller) { mutableStateOf(false) }
    var autoBeginEmployeeEnrollment by remember(controller) { mutableStateOf(false) }
    var setupHubApprovedCashRequests by remember(controller) { mutableStateOf<Set<DomainId>>(emptySet()) }
    var showCustodianAwaitingOwnerBanner by remember(controller) { mutableStateOf(false) }
    LaunchedEffect(view.locked, view.problem, view.phase) {
        if (view.locked || view.problem != null ||
            (view.phase != LocalSetupPhase.EMPLOYEE_ENROLLMENT && view.phase != LocalSetupPhase.INSTALLATION_RETAINED)
        ) {
            autoBeginEmployeeEnrollment = false
        }
    }
    LaunchedEffect(view.pendingEmployeeRegistrations, setupHubApprovedCashRequests) {
        if (setupHubApprovedCashRequests.isNotEmpty()) {
            val approvedIds = view.pendingEmployeeRegistrations
                .filter { it.status == LocalSelfRegistrationStatus.APPROVED }
                .map { it.requestId }
                .toSet()
            val completedCash = setupHubApprovedCashRequests.intersect(approvedIds)
            if (completedCash.isNotEmpty()) {
                showCustodianAwaitingOwnerBanner = true
                setupHubApprovedCashRequests = setupHubApprovedCashRequests - completedCash
            }
        }
    }
    LaunchedEffect(controller, view.phase, view.locked, interrupted) {
        if (!view.locked && (interrupted || view.phase in setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.INSTALLATION_RETAINED))) {
            controller.refreshExistingLocalRoleState()
        }
    }
    var highWaterWizardStep by remember(controller, view.locked) { mutableIntStateOf(0) }
    val destination = when {
        view.locked -> SetupDestination.Locked
        view.phase == LocalSetupPhase.EMPLOYEE_ENROLLMENT -> SetupDestination.EmployeeEnrollment
        view.phase == LocalSetupPhase.EMPLOYEE_POLICY -> SetupDestination.EmployeePolicy
        view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING && view.retainedReadmission != null -> SetupDestination.Readmission
        pairing.inAdmission -> SetupDestination.PairingApproval
        view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING -> when {
            pairing.stalled -> SetupDestination.PairingRecovery
            pairing.lastKnownMatchCode != null -> SetupDestination.PairingConfirmation
            pairing.invite != null -> SetupDestination.PairingInvite
            else -> SetupDestination.PairingDiscovery
        }
        view.phase == LocalSetupPhase.DEVICE_ADMISSION -> SetupDestination.Admission
        interrupted -> SetupDestination.SetupRecovery
        view.phase == LocalSetupPhase.CHOOSE_ROUTE -> SetupDestination.QuickStoreSetup
        else -> when (setupWizardStepIndex(view)) {
            0 -> SetupDestination.Company
            1 -> SetupDestination.Branch
            2 -> SetupDestination.FirstAccount
            3 -> SetupDestination.Connection
            else -> SetupDestination.StoreReady
        }
    }
    SetupNavigation(destination, onBack = { onBack?.invoke() }) {
    if (!view.locked) {
        when {
            view.phase == LocalSetupPhase.EMPLOYEE_ENROLLMENT -> {
                LocalSetupEmployeeEnrollmentScreen(
                    controller = controller,
                    view = view,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    modifier = modifier,
                    onBack = onBack,
                    currency = activeBranchCurrency,
                    autoBeginNew = autoBeginEmployeeEnrollment,
                    onAutoBeginConsumed = { autoBeginEmployeeEnrollment = false },
                )
                return@SetupNavigation
            }
            view.phase == LocalSetupPhase.EMPLOYEE_POLICY -> {
                LocalSetupEmployeePolicyScreen(controller, view, language, onLanguageChange, modifier, onBack,
                    employeePolicyTarget, onEmployeePolicyTargetCleared, currency = activeBranchCurrency)
                return@SetupNavigation
            }
            view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING && view.retainedReadmission != null -> {
                LocalSetupRetainedReadmissionScreen(controller, view, language, onLanguageChange, modifier, onBack)
                return@SetupNavigation
            }
            pairing.inAdmission || view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING -> {
                GuidedPairing(controller, view, pairing, language, onLanguageChange, modifier, onBack,
                    lanPermissionGranted, onRequestLanPermission, onOpenRegister)
                return@SetupNavigation
            }
            view.phase == LocalSetupPhase.DEVICE_ADMISSION -> {
                LocalSetupDeviceAdmissionScreen(controller, view, language, onLanguageChange, modifier, onBack)
                return@SetupNavigation
            }
        }
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            if (showMasterRoleResetConfirm) {
                AlertDialog(
                    onDismissRequest = { showMasterRoleResetConfirm = false },
                    title = { Text(posText(Res.string.pos_setup_reset_role_confirm_title_en, Res.string.pos_setup_reset_role_confirm_title_ar)) },
                    text = {
                        Text(
                            if (view.existingLocalRoleState == LocalSetupExistingRoleState.LINKED_CLIENT ||
                                view.existingLocalRoleState == LocalSetupExistingRoleState.INCOMPLETE_CLIENT
                            ) {
                                posText(Res.string.pos_setup_reset_role_confirm_body_client_en, Res.string.pos_setup_reset_role_confirm_body_client_ar)
                            } else {
                                posText(Res.string.pos_setup_reset_role_confirm_body_master_en, Res.string.pos_setup_reset_role_confirm_body_master_ar)
                            },
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            logSetupUiAction(view.phase, "reset_device_role_confirm")
                            showMasterRoleResetConfirm = false
                            pairing.reset()
                            controller.resetLocalDeviceRole(allowActiveReset = true, openClientAfter = false)
                        }) {
                            Text(posText(Res.string.pos_setup_reset_role_confirm_action_en, Res.string.pos_setup_reset_role_confirm_action_ar))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showMasterRoleResetConfirm = false }) {
                            Text(posText(Res.string.pos_setup_reset_role_cancel_en, Res.string.pos_setup_reset_role_cancel_ar))
                        }
                    },
                )
            }
            Surface(modifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = onLanguageChange,
                        back = onBack,
                        locked = view.locked,
                        title = if (compositionMode == LocalSetupCompositionMode.TRAINING) {
                            posText(Res.string.pos_setup_demo_store_setup_en, Res.string.pos_setup_demo_store_setup_ar)
                        } else if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected) {
                            val storeHubFallback = posText(Res.string.pos_setup_store_hub_en, Res.string.pos_setup_store_hub_ar)
                            sanitizeDisplayTitle(view.native?.branchName.orEmpty(), storeHubFallback)
                        } else {
                            posText(Res.string.pos_setup_store_setup_en, Res.string.pos_setup_store_setup_ar)
                        },
                        statusPill = if (compositionMode == LocalSetupCompositionMode.TRAINING) {
                            { StatusPill(posText(Res.string.pos_setup_demo_mode_en, Res.string.pos_setup_demo_mode_ar), caution = true) }
                        } else if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected) {
                            { StatusPill(posText(Res.string.pos_food_ready_en, Res.string.pos_food_ready_ar)) }
                        } else null,
                        onLock = if (view.phase in setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.NEW_COMPANY_DETAILS)) {
                            null
                        } else {
                            controller::lockPresentation
                        },
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                        val scroll = rememberScrollState()
                        LaunchedEffect(view.phase) { scroll.scrollTo(0) }
                        Column(
                            Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                        if (view.locked) {
                            if (autoResumingOnEntry) {
                                Box(
                                    Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                                }
                            } else {
                                PosCard {
                                    SectionHeading(
                                        posText(Res.string.pos_setup_setup_paused_en, Res.string.pos_setup_setup_paused_ar),
                                        posText(Res.string.pos_setup_resume_to_continue_where_you_left_of_en, Res.string.pos_setup_resume_to_continue_where_you_left_of_ar),
                                    )
                                    PosPrimaryButton(posText(Res.string.pos_setup_resume_setup_en, Res.string.pos_setup_resume_setup_ar), controller::resumePresentation,
                                        Modifier.fillMaxWidth(), enabled = view.work == null && view.phase !in
                                            setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED))
                                }
                            }
                            return@Column
                        }
                        val progressing = guide.next != null && !interrupted
                        val rawWizardStep = setupWizardStepIndex(view)
                        val activeWizardProgress = progressing || view.work != null || view.quickStoreProgressStep != null
                        val displayedWizardStep = when {
                            interrupted -> highWaterWizardStep
                            view.phase == LocalSetupPhase.CHOOSE_ROUTE && !activeWizardProgress -> 0
                            view.phase == LocalSetupPhase.NEW_COMPANY_DETAILS && !activeWizardProgress -> 0
                            activeWizardProgress -> maxOf(highWaterWizardStep, rawWizardStep)
                            else -> rawWizardStep
                        }
                        LaunchedEffect(displayedWizardStep) {
                            if (displayedWizardStep != highWaterWizardStep) {
                                highWaterWizardStep = displayedWizardStep
                            }
                        }
                        if (quickStoreProgress != null) {
                            QuickStoreProgressCard(progress = quickStoreProgress)
                        }
                        val showWizardStepper = !clientOnlyMode && !interrupted &&
                            quickStoreProgress == null &&
                            view.phase !in setOf(
                                LocalSetupPhase.CHOOSE_ROUTE,
                                LocalSetupPhase.NEW_COMPANY_DETAILS,
                                LocalSetupPhase.INSTALLATION_RETAINED,
                            )
                        if (showWizardStepper) {
                            PosWizardStepper(
                                steps = listOf(posText(Res.string.pos_setup_company_en, Res.string.pos_setup_company_ar), posText(Res.string.pos_setup_branch_en, Res.string.pos_setup_branch_ar), posText(Res.string.pos_setup_employee_en, Res.string.pos_setup_employee_ar),
                                    posText(Res.string.pos_setup_network_en, Res.string.pos_setup_network_ar), posText(Res.string.pos_food_ready_en, Res.string.pos_food_ready_ar)),
                                currentStepIndex = displayedWizardStep,
                            )
                        }
                        if (quickStoreProgress == null && ((progressing && (lanPermissionGranted || !view.localClientConnected)) || view.work != null)) {
                            PosCard {
                                CircularProgressIndicator(Modifier.size(26.dp))
                                if (!progressing) view.work?.let { Text(workText(it)) }
                                else SectionHeading(posText(Res.string.pos_setup_setting_up_your_store_en, Res.string.pos_setup_setting_up_your_store_ar),
                                    when (guide.next) {
                                        StoreStep.TARGET, StoreStep.ACCOUNT -> posText(Res.string.pos_setup_creating_secure_keys_en, Res.string.pos_setup_creating_secure_keys_ar)
                                        StoreStep.NETWORK, StoreStep.HOST -> posText(Res.string.pos_setup_starting_the_local_network_en, Res.string.pos_setup_starting_the_local_network_ar)
                                        else -> posText(Res.string.pos_setup_preparing_the_database_en, Res.string.pos_setup_preparing_the_database_ar)
                                    })
                            }
                        }
                        if (!progressing && quickStoreProgress == null) {
                            val incompleteRole = view.existingLocalRoleState == LocalSetupExistingRoleState.INCOMPLETE_MASTER ||
                                view.existingLocalRoleState == LocalSetupExistingRoleState.INCOMPLETE_CLIENT
                            if (interrupted && incompleteRole) {
                                PosCard {
                                    SectionHeading(
                                        if (view.existingLocalRoleState == LocalSetupExistingRoleState.INCOMPLETE_MASTER) {
                                            posText(Res.string.pos_setup_incomplete_master_blocking_title_en, Res.string.pos_setup_incomplete_master_blocking_title_ar)
                                        } else {
                                            posText(Res.string.pos_setup_reset_device_switch_role_en, Res.string.pos_setup_reset_device_switch_role_ar)
                                        },
                                        posText(Res.string.pos_setup_incomplete_setup_banner_en, Res.string.pos_setup_incomplete_setup_banner_ar),
                                    )
                                    PosPrimaryButton(
                                        text = posText(Res.string.pos_setup_reset_incomplete_btn_en, Res.string.pos_setup_reset_incomplete_btn_ar),
                                        onClick = {
                                            logSetupUiAction(view.phase, "reset_incomplete_role")
                                            pairing.reset()
                                            controller.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = false)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = isSetupResetEnabled(view),
                                    )
                                }
                            } else if (view.phase == LocalSetupPhase.ORIGINAL_UNRESOLVED && view.work == null) {
                                PosCard {
                                    SectionHeading(
                                        posText(Res.string.pos_w14_setup_unresolved_title_en, Res.string.pos_w14_setup_unresolved_title_ar),
                                        posText(Res.string.pos_w14_setup_unresolved_body_en, Res.string.pos_w14_setup_unresolved_body_ar),
                                    )
                                    PosPrimaryButton(
                                        text = posText(Res.string.pos_w14_setup_reset_back_to_start_en, Res.string.pos_w14_setup_reset_back_to_start_ar),
                                        onClick = {
                                            logSetupUiAction(view.phase, "reset_back_to_start")
                                            if (view.existingLocalRoleState == LocalSetupExistingRoleState.ACTIVE_MASTER ||
                                                view.existingLocalRoleState == LocalSetupExistingRoleState.LINKED_CLIENT
                                            ) {
                                                showMasterRoleResetConfirm = true
                                            } else {
                                                pairing.reset()
                                                controller.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = false)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = isSetupResetEnabled(view),
                                    )
                                }
                            }
                            val lanAutoStartNotice = view.phase == LocalSetupPhase.INSTALLATION_RETAINED &&
                                view.localClientConnected &&
                                view.lan.status == LocalSetupLanStatus.UNAVAILABLE &&
                                view.problem == LocalSetupProblem.NATIVE_UNAVAILABLE
                            if (lanAutoStartNotice) {
                                Notice(
                                    if (onOpenRegister != null) {
                                        posText(Res.string.pos_setup_local_network_didn_t_start_automatic_en, Res.string.pos_setup_local_network_didn_t_start_automatic_ar)
                                    } else {
                                        posText(Res.string.pos_setup_local_network_didn_t_start_automatic_80e3cf_en, Res.string.pos_setup_local_network_didn_t_start_automatic_80e3cf_ar)
                                    },
                                    caution = true, code = "POS-SET-040", screen = "setup.screen")
                            } else {
                                view.problem?.let { Notice(problemText(it), caution = true, code = "POS-SET-039", screen = "setup.screen") }
                            }
                            view.nativeProblem?.takeIf { it != view.problem }?.let { Notice(problemText(it), caution = true, code = "POS-SET-038", screen = "setup.screen") }
                        }
                        if (guide.offline) Notice(posText(Res.string.pos_setup_connect_to_wi_fi_or_ethernet_to_add_en, Res.string.pos_setup_connect_to_wi_fi_or_ethernet_to_add_ar), info = true)
                        if (!lanPermissionGranted && onRequestLanPermission != null &&
                            view.phase == LocalSetupPhase.INSTALLATION_RETAINED) {
                            SetupAction(posText(Res.string.pos_setup_allow_local_network_access_ea8d65_en, Res.string.pos_setup_allow_local_network_access_ea8d65_ar),
                                editable, onRequestLanPermission)
                        }
                        if (!progressing || !lanPermissionGranted && view.localClientConnected) when (view.phase) {
                            LocalSetupPhase.CHOOSE_ROUTE -> PosCard {
                                if (view.existingLocalRoleState == LocalSetupExistingRoleState.INCOMPLETE_MASTER ||
                                    view.existingLocalRoleState == LocalSetupExistingRoleState.INCOMPLETE_CLIENT
                                ) {
                                    Notice(
                                        posText(Res.string.pos_setup_incomplete_setup_banner_en, Res.string.pos_setup_incomplete_setup_banner_ar),
                                        info = true)
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_setup_reset_incomplete_btn_en, Res.string.pos_setup_reset_incomplete_btn_ar),
                                        onClick = {
                                            logSetupUiAction(view.phase, "reset_incomplete_role")
                                            pairing.reset()
                                            controller.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = false)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = isSetupResetEnabled(view),
                                    )
                                }
                                if (!clientOnlyMode) PosPrimaryButton(posText(Res.string.pos_setup_create_store_btn_en, Res.string.pos_setup_create_store_btn_ar),
                                    {
                                        logSetupUiAction(view.phase, "choose_create_store")
                                        controller.chooseNewLocalCompany()
                                    }, Modifier.fillMaxWidth().testTag(PosTestTags.SETUP_CREATE_STORE_BUTTON).spotlightAnchor(TrainingAnchorIds.SETUP_CREATE_STORE), editable && !interrupted)
                                if (!masterOnlyMode && controller.compositionProfile != null) {
                                    SetupAction(posText(Res.string.pos_setup_register_device_en, Res.string.pos_setup_register_device_ar), editable && !interrupted) {
                                        logSetupUiAction(view.phase, "choose_register_device")
                                        pairing.reset()
                                        controller.chooseFreshDeviceTarget()
                                    }
                                }
                            }
                            LocalSetupPhase.NEW_COMPANY_DETAILS -> PosCard(
                                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETUP_CREATE_STORE),
                            ) {
                                CreateYourStoreCard(editable, initialCurrency = activeBranchCurrency) { input, password ->
                                    logSetupUiAction(view.phase, "quick_store_submit")
                                    selectedBranchCurrency = Currency.entries.firstOrNull { it.name == input.currencyCode } ?: Currency.EGP
                                    if (!interrupted) guide.next = StoreStep.ENROLL
                                    controller.createStoreWithSingleOwner(input, password)
                                }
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
                                        if (!interrupted) guide.next = StoreStep.TARGET
                                        controller.issueOriginalBranch(id, password)
                                    }
                                }
                            }
                            LocalSetupPhase.FIRST_ACCOUNT_DETAILS -> view.native?.let {
                                LocalSetupFirstAccountInputs(
                                    native = it,
                                    headLogin = view.firstAccountHeadLogin.orEmpty(),
                                    enabled = editable,
                                    prepare = controller::prepareFirstAccount,
                                    currency = activeBranchCurrency,
                                )
                            }
                            LocalSetupPhase.FIRST_ACCOUNT_REVIEW -> view.definitionReview?.let { review ->
                                val account = review.snapshot.definition.firstAccount
                                PosCard {
                                    if (view.quickOwnerCustodyAvailable) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            SectionHeading(account.login.value, review.headLogin, modifier = Modifier.weight(1f))
                                            PosInfoDetailsButton(
                                                title = posText(Res.string.pos_w18_stp_first_account_details_title_en, Res.string.pos_w18_stp_first_account_details_title_ar),
                                                subtitle = posText(Res.string.pos_w18_stp_first_account_details_sub_en, Res.string.pos_w18_stp_first_account_details_sub_ar),
                                                entries = emptyList(),
                                                closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                                copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                                copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                                extraContent = {
                                                    LocalSetupAccountIdentityReview(account)
                                                    LocalSetupAccountConfigurationReview(account)
                                                    ScopeDetails(review.snapshot.definition.masterAdmission.scope)
                                                },
                                            )
                                        }
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            account.policy.grants.forEachIndexed { index, grant ->
                                                if (index > 0) HorizontalDivider(color = Outline)
                                                GrantDetails(index, grant, humanLabels = true)
                                            }
                                        }
                                    } else {
                                        SectionHeading(account.login.value, review.headLogin)
                                        ExpandableDetailsSection(
                                            title = posText(Res.string.pos_setup_review_permissions_and_devices_en, Res.string.pos_setup_review_permissions_and_devices_ar),
                                            initiallyExpanded = true,
                                        ) {
                                            LocalSetupAccountIdentityReview(account)
                                            account.policy.grants.forEachIndexed { index, grant ->
                                                GrantDetails(index, grant, humanLabels = false)
                                            }
                                            LocalSetupAccountConfigurationReview(account)
                                            ScopeDetails(review.snapshot.definition.masterAdmission.scope)
                                        }
                                    }
                                    FirstAccountSubmission(review, editable) { id, head, password ->
                                        if (!interrupted) guide.next = StoreStep.ENROLL
                                        controller.installFirstAccount(id, head, password)
                                    }
                                }
                            }
                            LocalSetupPhase.INSTALLATION_RETAINED -> if (view.localClientConnected) {
                                LocalSetupEmployeePolicySelection(employeePolicyTarget, editable, controller, onEmployeePolicyTargetCleared)
                                PosCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val cleanBranchSubtitle = view.native?.branchName
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let {
                                                sanitizeDisplayTitle(
                                                    it,
                                                    posText(Res.string.pos_w18_stp_store_fallback_en, Res.string.pos_w18_stp_store_fallback_ar),
                                                )
                                            }
                                        SectionHeading(
                                            posText(Res.string.pos_setup_store_ready_en, Res.string.pos_setup_store_ready_ar),
                                            cleanBranchSubtitle,
                                            modifier = Modifier.weight(1f),
                                        )
                                        val lanListening = view.lan.status == LocalSetupLanStatus.LISTENING
                                        StatusPill(
                                            text = when {
                                                lanListening -> posText(Res.string.pos_setup_lan_active_en, Res.string.pos_setup_lan_active_ar)
                                                onOpenRegister != null -> posText(Res.string.pos_setup_checkout_ready_en, Res.string.pos_setup_checkout_ready_ar)
                                                else -> posText(Res.string.pos_setup_master_ready_en, Res.string.pos_setup_master_ready_ar)
                                            },
                                            info = !lanListening,
                                            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETUP_STORE_STATUS),
                                        )
                                        view.native?.let { native ->
                                            PosInfoDetailsButton(
                                                title = posText(Res.string.pos_w18_stp_store_details_title_en, Res.string.pos_w18_stp_store_details_title_ar),
                                                subtitle = posText(Res.string.pos_w18_stp_store_details_sub_en, Res.string.pos_w18_stp_store_details_sub_ar),
                                                entries = listOf(
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_setup_branch_en, Res.string.pos_setup_branch_ar), native.branchId.value),
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_setup_installation_en, Res.string.pos_setup_installation_ar), native.installationId.value),
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar), native.deviceId.value),
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar), native.companyId.value),
                                                    PosTechnicalDetailEntry(posText(Res.string.pos_w18_stp_target_fingerprint_en, Res.string.pos_w18_stp_target_fingerprint_ar), native.targetFingerprint),
                                                ),
                                                closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                                copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                                copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                            )
                                        }
                                    }
                                    if (onOpenRegister != null) {
                                        PosPrimaryButton(
                                            text = posText(Res.string.pos_setup_open_counter_checkout_en, Res.string.pos_setup_open_counter_checkout_ar),
                                            onClick = {
                                                logSetupUiAction(view.phase, "open_counter_checkout")
                                                onOpenRegister()
                                            },
                                            glyph = Glyph.BAG,
                                            modifier = Modifier.fillMaxWidth().testTag(PosTestTags.SETUP_OPEN_REGISTER_BUTTON).spotlightAnchor(TrainingAnchorIds.SETUP_OPEN_REGISTER),
                                            enabled = editable,
                                        )
                                    }
                                    if (onOpenMasterAdmin != null) {
                                        if (onOpenRegister == null) {
                                            PosPrimaryButton(
                                                text = posText(Res.string.pos_setup_open_master_admin_en, Res.string.pos_setup_open_master_admin_ar),
                                                onClick = {
                                                    logSetupUiAction(view.phase, "open_master_admin")
                                                    onOpenMasterAdmin()
                                                },
                                                glyph = Glyph.SHIELD,
                                                modifier = Modifier.fillMaxWidth().testTag(PosTestTags.SETUP_OPEN_MASTER_ADMIN_BUTTON),
                                                enabled = editable,
                                            )
                                        } else {
                                            PosSecondaryButton(
                                                text = posText(Res.string.pos_setup_open_master_admin_en, Res.string.pos_setup_open_master_admin_ar),
                                                onClick = {
                                                    logSetupUiAction(view.phase, "open_master_admin")
                                                    onOpenMasterAdmin()
                                                },
                                                glyph = Glyph.SHIELD,
                                                modifier = Modifier.fillMaxWidth().testTag(PosTestTags.SETUP_OPEN_MASTER_ADMIN_BUTTON),
                                                enabled = editable,
                                            )
                                        }
                                    }
                                    if (onOpenRegister == null && onPairCounterRegister != null) {
                                        Notice(
                                            posText(Res.string.pos_setup_this_pc_is_running_the_master_admin_en, Res.string.pos_setup_this_pc_is_running_the_master_admin_ar),
                                            info = true,
                                        )
                                    }
                                }
                                MasterPendingEmployeeApprovalsCard(
                                    pending = view.pendingEmployeeRegistrations,
                                    enabled = editable,
                                    onApprove = { reqId, actions ->
                                        if (actions.any { it in SETUP_HUB_CASH_CUSTODY_ACTIONS }) {
                                            setupHubApprovedCashRequests = setupHubApprovedCashRequests + reqId
                                        }
                                        controller.approvePendingEmployeeRegistration(reqId, actions)
                                    },
                                    onReject = { reqId -> controller.rejectPendingEmployeeRegistration(reqId) },
                                )
                                if (showCustodianAwaitingOwnerBanner) {
                                    Notice(
                                        posText(
                                            Res.string.pos_w17_stp_custodian_awaiting_owner_en,
                                            Res.string.pos_w17_stp_custodian_awaiting_owner_ar,
                                        ),
                                        info = true,
                                    )
                                }
                                PosActionCardGroup(headerTitle = posText(Res.string.pos_setup_manage_store_en, Res.string.pos_setup_manage_store_ar)) {
                                    if (onOpenRegister == null && onPairCounterRegister != null) {
                                        PosActionRow(
                                            title = posText(Res.string.pos_setup_pair_this_pc_as_a_counter_register_en, Res.string.pos_setup_pair_this_pc_as_a_counter_register_ar),
                                            subtitle = posText(Res.string.pos_setup_enable_sell_orders_and_cash_drawer_d_en, Res.string.pos_setup_enable_sell_orders_and_cash_drawer_d_ar),
                                            glyph = Glyph.BAG,
                                            accent = true,
                                            enabled = editable,
                                            onClick = {
                                                logSetupUiAction(view.phase, "pair_counter_register")
                                                onPairCounterRegister()
                                            },
                                        )
                                        HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    }
                                    PosActionRow(
                                        title = posText(Res.string.pos_setup_add_device_lan_en, Res.string.pos_setup_add_device_lan_ar),
                                        subtitle = posText(Res.string.pos_setup_add_device_lan_sub_en, Res.string.pos_setup_add_device_lan_sub_ar),
                                        glyph = Glyph.DEVICES,
                                        accent = true,
                                        enabled = editable,
                                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETUP_ADD_DEVICE),
                                        onClick = {
                                            logSetupUiAction(view.phase, "pair_device_lan")
                                            pairing.openMaster()
                                            controller.openFreshDevicePairing()
                                        },
                                    )
                                    HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    PosActionRow(
                                        title = posText(Res.string.pos_setup_add_employee_b39b51_en, Res.string.pos_setup_add_employee_b39b51_ar),
                                        subtitle = posText(Res.string.pos_setup_create_a_cashier_or_manager_login_fo_en, Res.string.pos_setup_create_a_cashier_or_manager_login_fo_ar),
                                        glyph = Glyph.PERSON,
                                        enabled = editable,
                                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETUP_ADD_EMPLOYEE),
                                        onClick = {
                                            autoBeginEmployeeEnrollment = true
                                            logSetupUiAction(view.phase, "open_employee_enrollment")
                                            controller.openEmployeeEnrollment()
                                        },
                                    )
                                    HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    PosActionRow(
                                        title = posText(Res.string.pos_setup_edit_permissions_en, Res.string.pos_setup_edit_permissions_ar),
                                        subtitle = posText(Res.string.pos_setup_pick_an_employee_from_the_staff_list_en, Res.string.pos_setup_pick_an_employee_from_the_staff_list_ar),
                                        glyph = Glyph.SHIELD,
                                        enabled = editable,
                                        onClick = {
                                            logSetupUiAction(view.phase, "open_employee_permissions")
                                            (onOpenPeoplePermissions ?: controller::openEmployeePolicies)()
                                        },
                                    )
                                    HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
                                    PosActionRow(
                                        title = posText(Res.string.pos_setup_manage_devices_bab64a_en, Res.string.pos_setup_manage_devices_bab64a_ar),
                                        subtitle = posText(Res.string.pos_setup_review_pending_pairing_requests_and_en, Res.string.pos_setup_review_pending_pairing_requests_and_ar),
                                        glyph = Glyph.SETTINGS,
                                        enabled = editable,
                                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETUP_MANAGE_DEVICES),
                                        onClick = {
                                            logSetupUiAction(view.phase, "open_device_admissions")
                                            controller.openDeviceAdmissions()
                                        },
                                    )
                                }
                            }
                            LocalSetupPhase.CLOSING -> Text(posText(Res.string.pos_setup_closing_6f29d6_en, Res.string.pos_setup_closing_6f29d6_ar))
                            LocalSetupPhase.CLOSED -> Text(posText(Res.string.pos_setup_setup_closed_en, Res.string.pos_setup_setup_closed_ar))
                            else -> Unit
                        }
                        if (view.phase !in setOf(LocalSetupPhase.CLOSED, LocalSetupPhase.CLOSING)) {
                            if (interrupted) {
                                PosCard {
                                    SectionHeading(
                                        posText(Res.string.pos_w12_b1_support_recovery_tools_en, Res.string.pos_w12_b1_support_recovery_tools_ar),
                                        posText(Res.string.pos_w12_b1_support_recovery_tools_sub_en, Res.string.pos_w12_b1_support_recovery_tools_sub_ar),
                                    )
                                    if (onOpenPeoplePermissions != null && view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected) {
                                        SetupAction(
                                            posText(Res.string.pos_setup_company_head_policy_ceremony_advance_en, Res.string.pos_setup_company_head_policy_ceremony_advance_ar),
                                            editable,
                                            controller::openEmployeePolicies,
                                        )
                                    }
                                    RecoveryActions(
                                        controller = controller,
                                        view = view,
                                        enabled = editable,
                                        clientOnly = clientOnlyMode,
                                        masterOnly = masterOnlyMode,
                                        onRequestResetRole = { showMasterRoleResetConfirm = true },
                                    )
                                }
                            } else {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w12_b1_support_recovery_tools_en, Res.string.pos_w12_b1_support_recovery_tools_ar),
                                    glyph = Glyph.SETTINGS,
                                    onClick = { supportToolsModalOpen = true },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (supportToolsModalOpen) {
                                    PosModalSheet(
                                        visible = true,
                                        onDismissRequest = { supportToolsModalOpen = false },
                                        title = posText(Res.string.pos_w12_b1_support_recovery_tools_en, Res.string.pos_w12_b1_support_recovery_tools_ar),
                                        subtitle = posText(Res.string.pos_w12_b1_support_recovery_tools_sub_en, Res.string.pos_w12_b1_support_recovery_tools_sub_ar),
                                        footer = {
                                            PosSecondaryButton(
                                                text = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                                onClick = { supportToolsModalOpen = false },
                                            )
                                        },
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            if (onOpenPeoplePermissions != null && view.phase == LocalSetupPhase.INSTALLATION_RETAINED && view.localClientConnected) {
                                                SetupAction(
                                                    posText(Res.string.pos_setup_company_head_policy_ceremony_advance_en, Res.string.pos_setup_company_head_policy_ceremony_advance_ar),
                                                    editable,
                                                    {
                                                        supportToolsModalOpen = false
                                                        controller.openEmployeePolicies()
                                                    },
                                                )
                                            }
                                            RecoveryActions(
                                                controller = controller,
                                                view = view,
                                                enabled = editable,
                                                clientOnly = clientOnlyMode,
                                                masterOnly = masterOnlyMode,
                                                onRequestResetRole = {
                                                    supportToolsModalOpen = false
                                                    showMasterRoleResetConfirm = true
                                                },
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

@Composable
internal fun QuickStoreProgressCard(
    progress: QuickStoreProgressUi,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val steps = listOf(
        posText(Res.string.pos_w14_quick_store_step_1_en, Res.string.pos_w14_quick_store_step_1_ar),
        posText(Res.string.pos_w14_quick_store_step_2_en, Res.string.pos_w14_quick_store_step_2_ar),
        posText(Res.string.pos_w14_quick_store_step_3_en, Res.string.pos_w14_quick_store_step_3_ar),
        posText(Res.string.pos_w14_quick_store_step_4_en, Res.string.pos_w14_quick_store_step_4_ar),
        posText(Res.string.pos_w14_quick_store_step_5_en, Res.string.pos_w14_quick_store_step_5_ar),
    )
    PosCard(modifier = modifier.testTag("quick-store-progress-card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionHeading(
                posText(Res.string.pos_w14_quick_store_progress_title_en, Res.string.pos_w14_quick_store_progress_title_ar),
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                text = language.digits(
                    posText(
                        Res.string.pos_w14_quick_store_step_counter_en,
                        Res.string.pos_w14_quick_store_step_counter_ar,
                        progress.stepNumber,
                        progress.totalSteps,
                    ),
                ),
                info = true,
            )
        }
        LinearProgressIndicator(
            progress = { progress.progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = tokens.brand.action,
            trackColor = tokens.surface.sunken,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            steps.forEachIndexed { idx, label ->
                val done = idx < progress.activeStepIndex
                val active = idx == progress.activeStepIndex
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .background(
                                color = when {
                                    done -> tokens.status.success.action
                                    active -> tokens.brand.container
                                    else -> tokens.surface.sunken
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            done -> PosIcon(Glyph.CHECK, tint = tokens.brand.actionOn, modifier = Modifier.size(13.dp))
                            active -> CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = tokens.brand.action,
                            )
                            else -> Text(
                                text = language.digits((idx + 1).toString()),
                                style = MaterialTheme.typography.labelSmall,
                                color = Muted,
                            )
                        }
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            done || active -> tokens.text.primary
                            else -> Muted
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
