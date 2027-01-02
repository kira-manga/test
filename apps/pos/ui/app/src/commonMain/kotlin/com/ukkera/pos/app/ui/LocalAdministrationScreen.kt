package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.CashHandlingEnableNotice
import com.ukkera.pos.app.EmployeeCashCustodianState
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.LocalAdministrationBusy
import com.ukkera.pos.app.LocalEmployeeCreationObservation
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.setup.GuidedPairing
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionScreen
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.MasterPendingEmployeeApprovalsCard
import com.ukkera.pos.app.setup.PairingJourney
import com.ukkera.pos.app.setup.problemText
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.SessionStatus
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private enum class StaffDevicesTab { STAFF, ROLE_TEMPLATES, DEVICES, HARDWARE }
private enum class InWorkspaceDeviceModal { PAIR_LAN, PENDING_ADMISSIONS }

private data class DirectAdminConfirmRequest(
    val action: LocalAdministrationAction,
    val targetLabel: String,
    val sessionId: DomainId? = null,
)

/**
 * On a remote LAN client, the full employee/device directory is Master-only: directory reads
 * return UNAVAILABLE / NOT_CONFIGURED even while the LAN link and employee-creation lane are
 * healthy. Avoid showing a false "Disconnected from Master [POS-NET-02]" banner in that state.
 */
internal fun isRemoteMasterOnlyDirectoryUnavailable(
    remoteMasterClient: Boolean,
    readProblem: LocalServiceProblem?,
    employeeCreationConfigured: Boolean,
    creationLoaded: Boolean,
    creationProblem: LocalServiceProblem?,
    pendingLoaded: Boolean,
    pendingProblem: LocalServiceProblem?,
): Boolean {
    if (!remoteMasterClient || readProblem == null) return false
    if (readProblem == LocalServiceProblem.NOT_CONFIGURED || readProblem == LocalServiceProblem.NOT_IMPLEMENTED) {
        return true
    }
    if (readProblem != LocalServiceProblem.UNAVAILABLE) return false
    return pendingLoaded &&
        pendingProblem == null &&
        (!employeeCreationConfigured || (creationLoaded && creationProblem == null))
}

internal fun shouldShowAdministrationInitialSkeleton(
    state: com.ukkera.pos.app.LocalAdministrationWorkspace,
    creating: Boolean,
    showHardwareSection: Boolean,
    showRolesSection: Boolean,
): Boolean {
    if (state.view != null || creating || state.original != null || showHardwareSection || showRolesSection) {
        return false
    }
    if (state.readProblem != null || state.restartRequired) return false
    return state.busy in setOf(
        LocalAdministrationBusy.NONE,
        LocalAdministrationBusy.READING,
        LocalAdministrationBusy.RECOVERING,
    )
}

/** Real protected administration, deliberately separate from the generic business-command UI. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalAdministrationScreen(
    runtime: UkkeraRuntime,
    area: AppArea,
    model: EntryViewModel,
    token: NavigationToken,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)? = null,
    route: AppRoute = if (area == AppArea.PEOPLE) AppRoute.People else AppRoute.Devices,
    localSetupController: LocalSetupController? = null,
) {
    val runtimePresentation by runtime.presentation.collectAsState()
    val active = runtime.navigator.isActiveEntry(token)
    val controller = model.localAdministration(runtime, token, runtimePresentation.localAttachment)
    if (controller == null) {
        if (active) {
            PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
        }
        return
    }
    val state by controller.state.collectAsState()
    val directory = if (area == AppArea.PEOPLE) LocalAdministrationDirectory.ACCOUNTS else LocalAdministrationDirectory.DEVICES
    DisposableEffect(controller, active, directory) {
        if (active) controller.activate(directory)
        onDispose { controller.deactivate() }
    }
    val latestToken by rememberUpdatedState(token)
    val latestState by rememberUpdatedState(state)
    val needsDirectoryPolling = route != AppRoute.StationHardware && route != AppRoute.RoleTemplates
    if (!active) return
    if (!controller.displayCurrent(token)) {
        if (runtimePresentation.sessionProblem == null && runtimePresentation.localAttachment != null) {
            PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
        } else {
            LiveUnavailableScreen(area)
        }
        return
    }
    val view = state.view
    val detail = view?.accountDetail
    val grants = remember(detail) { detail?.policy?.grants.orEmpty() }
    var pendingModalOpen by remember(directory) { mutableStateOf(false) }
    var idLookupModalOpen by remember(directory) { mutableStateOf(false) }
    var directorySearch by remember(directory) { mutableStateOf("") }
    var sessionsModalOpen by remember(controller, state.query.targetId) { mutableStateOf(false) }
    val detailOpen = state.query.targetId != null
    val trimmedDirectorySearch = directorySearch.trim()
    val filteredAccounts = remember(view?.accounts, detailOpen, trimmedDirectorySearch) {
        val accounts = view?.accounts.orEmpty()
        if (detailOpen || trimmedDirectorySearch.isEmpty()) {
            accounts
        } else {
            accounts.filter {
                it.login.value.contains(trimmedDirectorySearch, ignoreCase = true) ||
                    it.actorId.value.contains(trimmedDirectorySearch, ignoreCase = true)
            }
        }
    }
    val filteredDevices = remember(view?.devices, detailOpen, trimmedDirectorySearch) {
        val devices = view?.devices.orEmpty()
        if (detailOpen || trimmedDirectorySearch.isEmpty()) {
            devices
        } else {
            devices.filter {
                it.deviceId.value.contains(trimmedDirectorySearch, ignoreCase = true) ||
                    (it.publicKeyIdentifier?.contains(trimmedDirectorySearch, ignoreCase = true) == true)
            }
        }
    }
    var confirmRequest by remember(controller, state.query.targetId) {
        mutableStateOf<DirectAdminConfirmRequest?>(null)
    }
    val latestConfirmOpen by rememberUpdatedState(confirmRequest != null)
    DisposableEffect(controller, confirmRequest != null) {
        controller.updateDirectConfirmOpen(confirmRequest != null)
        onDispose { controller.updateDirectConfirmOpen(false) }
    }

    LaunchedEffect(controller, active, directory, needsDirectoryPolling) {
        if (!active || !needsDirectoryPolling) return@LaunchedEffect
        while (currentCoroutineContext().isActive) {
            delay(10_000)
            val s = latestState
            val safeToAutoRefresh = !s.working &&
                !s.passwordEntryOpen &&
                !s.creationOwnsInput &&
                !latestConfirmOpen &&
                s.readProblem == null &&
                !s.restartRequired &&
                s.query.targetId == null &&
                s.query.cursor == null &&
                s.targetInput.isEmpty() &&
                s.original == null
            if (safeToAutoRefresh) {
                controller.refresh(latestToken, silent = true)
            }
        }
    }

    LaunchedEffect(state.invalidTarget) {
        if (state.invalidTarget) idLookupModalOpen = true
    }
    LaunchedEffect(state.query.targetId) {
        if (state.query.targetId != null) idLookupModalOpen = false
    }
    LaunchedEffect(state.creation.observation) {
        if (state.creation.observation == LocalEmployeeCreationObservation.TERMINAL_ACKNOWLEDGED) {
            directorySearch = ""
        }
    }

    val showStaffSection = directory == LocalAdministrationDirectory.ACCOUNTS && route == AppRoute.People
    val showRolesSection = directory == LocalAdministrationDirectory.ACCOUNTS && route == AppRoute.RoleTemplates
    val showDevicesListSection = directory == LocalAdministrationDirectory.DEVICES && route == AppRoute.Devices
    val showHardwareSection = directory == LocalAdministrationDirectory.DEVICES && route == AppRoute.StationHardware
    val supportsDirectoryUtilities = showStaffSection || showDevicesListSection

    // P0-3 In-Workspace Master Setup hooks (People pending approvals & Devices LAN pairing/admissions)
    val inWorkspaceSetup = if (!runtimePresentation.remoteMasterClient) localSetupController else null
    val setupView = inWorkspaceSetup?.state?.collectAsState()?.value
    val inWorkspacePairingJourney = remember(inWorkspaceSetup) { PairingJourney() }
    var deviceModal by remember(inWorkspaceSetup) { mutableStateOf<InWorkspaceDeviceModal?>(null) }
    var trackedPendingApprovals by remember(inWorkspaceSetup) { mutableStateOf<Set<DomainId>>(emptySet()) }

    LaunchedEffect(inWorkspaceSetup, active, setupView?.locked, setupView?.phase, setupView?.work) {
        val ctrl = inWorkspaceSetup ?: return@LaunchedEffect
        val sv = setupView ?: return@LaunchedEffect
        if (active && sv.locked && sv.work == null && sv.phase !in setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)) {
            ctrl.resumePresentation()
        }
    }
    LaunchedEffect(inWorkspaceSetup, active, showStaffSection, setupView?.locked) {
        val ctrl = inWorkspaceSetup ?: return@LaunchedEffect
        if (active && showStaffSection && setupView?.locked == false) {
            ctrl.refreshPendingEmployeeRegistrations()
        }
    }
    LaunchedEffect(setupView?.pendingEmployeeRegistrations) {
        val regs = setupView?.pendingEmployeeRegistrations.orEmpty()
        val nowApproved = regs.filter { it.status == LocalSelfRegistrationStatus.APPROVED }.map { it.requestId }.toSet()
        val completedTracked = trackedPendingApprovals.intersect(nowApproved)
        if (completedTracked.isNotEmpty()) {
            trackedPendingApprovals = trackedPendingApprovals - completedTracked
            controller.refresh(latestToken, firstPage = true, silent = true)
        }
    }

    LaunchedEffect(setupView?.branchOperatingMode) {
        if (setupView?.branchOperatingMode == LocalBranchOperatingMode.SOLO &&
            deviceModal == InWorkspaceDeviceModal.PAIR_LAN
        ) {
            inWorkspacePairingJourney.reset()
            if (setupView.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING) {
                inWorkspaceSetup?.closeFreshDevicePairing()
            }
            deviceModal = null
        }
    }

    val expandPending = supportsDirectoryUtilities && (
        state.displayedOriginal != null ||
            state.pendingProblem != null ||
            state.operationProblem != null ||
            state.originalDetailsRestricted
        )

    // One thing at a time: an open employee, device or new-employee form replaces the directory,
    // and every Back returns to the directory instead of leaving the workspace.
    val creating = state.creation.target != null && state.creation.original == null
    val standaloneSubView = supportsDirectoryUtilities && (detailOpen || creating)
    var discardCreation by remember(controller, state.creation.target) { mutableStateOf(false) }
    val creationClosable = creating && !state.working && !state.creation.passwordEntryOpen
    val detailClosable = detailOpen && !state.passwordEntryOpen && !state.creationOwnsInput
    WorkspaceBackHandler(runtime, enabled = active && (creationClosable || detailClosable)) {
        if (creationClosable) discardCreation = true else controller.refresh(token, firstPage = true)
    }

    val topBarRegistry = LocalTopBarOverrideRegistry.current
    val staffFallback = posText(Res.string.pos_w17_adm_staff_member_fallback_en, Res.string.pos_w17_adm_staff_member_fallback_ar)
    val subViewTitle = when {
        creating -> posText(Res.string.pos_w19_adm_add_employee_title_en, Res.string.pos_w19_adm_add_employee_title_ar)
        showStaffSection -> detail?.account?.login?.value?.let { sanitizeDisplayTitle(it, staffFallback) }
            ?: posText(Res.string.pos_w19_adm_employee_detail_title_en, Res.string.pos_w19_adm_employee_detail_title_ar)
        else -> posText(Res.string.pos_w19_adm_device_detail_title_en, Res.string.pos_w19_adm_device_detail_title_ar)
    }
    val subViewParentTitle = if (showStaffSection) {
        posText(Res.string.pos_admin_branch_employees_en, Res.string.pos_admin_branch_employees_ar)
    } else {
        posText(Res.string.pos_admin_branch_devices_en, Res.string.pos_admin_branch_devices_ar)
    }
    RegisterPosTopBarOverride(
        active = active && standaloneSubView,
        title = subViewTitle,
        parentTitle = subViewParentTitle,
        onNavigateUp = {
            if (creationClosable) {
                discardCreation = true
            } else if (detailClosable) {
                controller.refresh(token, firstPage = true)
            }
        },
    )

    val allowedAreas = runtimePresentation.display?.allowedAreas.orEmpty()
    val hasPeopleArea = AppArea.PEOPLE in allowedAreas || area == AppArea.PEOPLE
    val hasDevicesArea = AppArea.DEVICES in allowedAreas || area == AppArea.DEVICES
    val availableTabs = remember(hasPeopleArea, hasDevicesArea, controller.roleTemplatesConfigured, route) {
        buildList {
            if (hasPeopleArea) add(StaffDevicesTab.STAFF)
            if (hasPeopleArea && (controller.roleTemplatesConfigured || route == AppRoute.RoleTemplates)) {
                add(StaffDevicesTab.ROLE_TEMPLATES)
            }
            if (hasDevicesArea) add(StaffDevicesTab.DEVICES)
            if (hasDevicesArea || route == AppRoute.StationHardware) add(StaffDevicesTab.HARDWARE)
        }
    }
    val currentTab = when (route) {
        AppRoute.RoleTemplates -> StaffDevicesTab.ROLE_TEMPLATES
        AppRoute.Devices -> StaffDevicesTab.DEVICES
        AppRoute.StationHardware -> StaffDevicesTab.HARDWARE
        else -> StaffDevicesTab.STAFF
    }

    BoxWithConstraints(Modifier.fillMaxSize().testTag(PosTestTags.ADMIN_SCREEN), contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth < 600.dp
        val wideGrid = maxWidth >= 720.dp
        PosContentTransition(
            targetState = shouldShowAdministrationInitialSkeleton(
                state = state,
                creating = creating,
                showHardwareSection = showHardwareSection,
                showRolesSection = showRolesSection,
            ),
        ) { loading ->
            if (loading) {
                PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
                return@PosContentTransition
            }
            LazyColumn(
                modifier = Modifier.widthIn(max = 1040.dp).fillMaxSize().padding(if (compact) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Flat 4-peer-tab navigation: Staff | Roles | Devices | Hardware (no nested Level-2 segments!)
                if (availableTabs.size > 1 && !detailOpen && !creating) {
                    item(key = "staff-devices-tab-bar") {
                        val tabItems = availableTabs.map { tab ->
                            when (tab) {
                                StaffDevicesTab.STAFF -> PosTabItem(
                                    id = "staff",
                                    label = posText(Res.string.pos_w12_b6_adm_tab_staff_en, Res.string.pos_w12_b6_adm_tab_staff_ar),
                                    glyph = Glyph.PERSON,
                                )
                                StaffDevicesTab.ROLE_TEMPLATES -> PosTabItem(
                                    id = "roles",
                                    label = posText(Res.string.pos_w12_b6_adm_tab_roles_en, Res.string.pos_w12_b6_adm_tab_roles_ar),
                                    glyph = Glyph.SHIELD,
                                )
                                StaffDevicesTab.DEVICES -> PosTabItem(
                                    id = "devices",
                                    label = posText(Res.string.pos_w12_b6_adm_tab_devices_en, Res.string.pos_w12_b6_adm_tab_devices_ar),
                                    glyph = Glyph.DEVICES,
                                )
                                StaffDevicesTab.HARDWARE -> PosTabItem(
                                    id = "hardware",
                                    label = posText(Res.string.pos_w18_adm_tab_hardware_en, Res.string.pos_w18_adm_tab_hardware_ar),
                                    glyph = Glyph.PRINTER,
                                )
                            }
                        }
                        val selectedIdx = availableTabs.indexOf(currentTab).coerceAtLeast(0)
                        PosTabBar(
                            tabs = tabItems,
                            selectedIndex = selectedIdx,
                            onSelect = { idx ->
                                when (availableTabs[idx]) {
                                    StaffDevicesTab.STAFF -> runtime.selectPrimaryArea(AppArea.PEOPLE, token)
                                    StaffDevicesTab.ROLE_TEMPLATES -> runtime.openDestination(AppRoute.RoleTemplates, token)
                                    StaffDevicesTab.DEVICES -> runtime.selectPrimaryArea(AppArea.DEVICES, token)
                                    StaffDevicesTab.HARDWARE -> runtime.openDestination(AppRoute.StationHardware, token)
                                }
                            },
                            scrollable = compact,
                            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PEOPLE_ROLES_TAB),
                        )
                    }
                }

                // Exact route-matched section header — hidden when Employee Detail, Device Detail, or Add Employee is open
                if (!standaloneSubView) {
                    item(key = "section-header") {
                        val headerTitle = when (route) {
                            AppRoute.RoleTemplates -> posText(Res.string.pos_admin_role_templates_en, Res.string.pos_admin_role_templates_ar)
                            AppRoute.StationHardware -> posText(Res.string.pos_w12_b6_adm_header_hardware_title_en, Res.string.pos_w12_b6_adm_header_hardware_title_ar)
                            AppRoute.Devices -> posText(Res.string.pos_admin_branch_devices_en, Res.string.pos_admin_branch_devices_ar)
                            else -> posText(Res.string.pos_admin_branch_employees_en, Res.string.pos_admin_branch_employees_ar)
                        }
                        val headerSubtitle = when (route) {
                            AppRoute.RoleTemplates -> posText(Res.string.pos_admin_set_permissions_and_spending_limits_en, Res.string.pos_admin_set_permissions_and_spending_limits_ar)
                            AppRoute.StationHardware -> posText(Res.string.pos_w12_b6_adm_header_hardware_subtitle_en, Res.string.pos_w12_b6_adm_header_hardware_subtitle_ar)
                            AppRoute.Devices -> posText(Res.string.pos_w12_b6_adm_header_devices_subtitle_en, Res.string.pos_w12_b6_adm_header_devices_subtitle_ar)
                            else -> posText(Res.string.pos_admin_select_an_employee_to_manage_access_en, Res.string.pos_admin_select_an_employee_to_manage_access_ar)
                        }
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { mod ->
                                    if (showStaffSection) mod.spotlightAnchor(TrainingAnchorIds.PEOPLE_STAFF_TAB) else mod
                                },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            SectionHeading(title = headerTitle, subtitle = headerSubtitle)
                            if (supportsDirectoryUtilities) {
                                val remoteMasterOnlyDirectory = isRemoteMasterOnlyDirectoryUnavailable(
                                    remoteMasterClient = runtimePresentation.remoteMasterClient,
                                    readProblem = state.readProblem,
                                    employeeCreationConfigured = controller.employeeCreationConfigured,
                                    creationLoaded = state.creation.loaded,
                                    creationProblem = state.creation.problem,
                                    pendingLoaded = state.pendingLoaded,
                                    pendingProblem = state.pendingProblem,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LiveSyncStatusPill(
                                        readProblem = if (remoteMasterOnlyDirectory) null else state.readProblem,
                                        sessionProblem = runtimePresentation.sessionProblem,
                                        working = state.working || (view == null && state.readProblem == null),
                                        onlineText = posText(Res.string.pos_admin_auto_syncing_en, Res.string.pos_admin_auto_syncing_ar),
                                        wasOffline = state.reconnectingFromOffline,
                                    )
                                    IconButton(
                                        onClick = { idLookupModalOpen = true },
                                        enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                        modifier = Modifier.touchTarget().testTag("admin-id-lookup-trigger"),
                                    ) {
                                        PosIcon(
                                            glyph = Glyph.SEARCH,
                                            description = posText(Res.string.pos_w12_b6_adm_find_by_id_short_en, Res.string.pos_w12_b6_adm_find_by_id_short_ar),
                                            tint = Muted,
                                            size = 18.dp,
                                        )
                                    }
                                    if (view != null) {
                                        val orgLabel = posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar)
                                        val compLabel = posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar)
                                        val branchLabel = posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar)
                                        val snapLabel = posText(Res.string.pos_admin_snapshot_identity_en, Res.string.pos_admin_snapshot_identity_ar)
                                        val scopeAndSnapshotEntries = remember(view.scope, view.snapshot, orgLabel, compLabel, branchLabel, snapLabel) {
                                            buildList {
                                                add(PosTechnicalDetailEntry(orgLabel, view.scope.organizationId.value))
                                                add(PosTechnicalDetailEntry(compLabel, view.scope.companyId.value))
                                                (view.scope as? BranchScope)?.let { branch ->
                                                    add(PosTechnicalDetailEntry(branchLabel, branch.branchId.value))
                                                }
                                                add(PosTechnicalDetailEntry(snapLabel, view.snapshot.value))
                                            }
                                        }
                                        PosInfoDetailsButton(
                                            title = posText(Res.string.pos_w18_adm_directory_info_title_en, Res.string.pos_w18_adm_directory_info_title_ar),
                                            subtitle = posText(Res.string.pos_w18_adm_directory_info_sub_en, Res.string.pos_w18_adm_directory_info_sub_ar),
                                            entries = scopeAndSnapshotEntries,
                                            closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                                            copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                                            copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Standalone fallback Back button ONLY when mounted outside UkkeraApp shell (topBarRegistry == null).
                if (detailOpen && supportsDirectoryUtilities && topBarRegistry == null) item(key = "back-to-directory") {
                    PosSecondaryButton(
                        text = if (directory == LocalAdministrationDirectory.ACCOUNTS) {
                            posText(Res.string.pos_admin_back_to_employees_en, Res.string.pos_admin_back_to_employees_ar)
                        } else {
                            posText(Res.string.pos_admin_back_to_devices_en, Res.string.pos_admin_back_to_devices_ar)
                        },
                        glyph = Glyph.BACK,
                        onClick = { controller.refresh(token, firstPage = true) },
                        enabled = !state.working && detailClosable,
                    )
                }

                val setupProblem = setupView?.problem
                if (supportsDirectoryUtilities && !detailOpen && !creating && inWorkspaceSetup != null && setupProblem != null) {
                    item(key = "in-workspace-setup-problem") {
                        Notice(
                            problemText(setupProblem),
                            caution = true,
                            code = "POS-ADM-032",
                            screen = "administration.screen",
                        )
                    }
                }

                if (!showHardwareSection) {
                    item { PosFixedProgressSlot(visible = state.working) }
                    if (state.working && state.busy != LocalAdministrationBusy.READING) item {
                        PosCard(subtle = true) {
                            Column(
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    when (state.busy) {
                                        LocalAdministrationBusy.PREPARING -> posText(Res.string.pos_w17_adm_saving_changes_en, Res.string.pos_w17_adm_saving_changes_ar)
                                        LocalAdministrationBusy.SUBMITTING -> posText(Res.string.pos_w17_adm_sending_request_en, Res.string.pos_w17_adm_sending_request_ar)
                                        LocalAdministrationBusy.CANCELLING -> posText(Res.string.pos_w17_adm_cancelling_request_en, Res.string.pos_w17_adm_cancelling_request_ar)
                                        LocalAdministrationBusy.ACKNOWLEDGING -> posText(Res.string.pos_w17_adm_finishing_update_en, Res.string.pos_w17_adm_finishing_update_ar)
                                        LocalAdministrationBusy.RECOVERING -> posText(Res.string.pos_w17_adm_checking_status_en, Res.string.pos_w17_adm_checking_status_ar)
                                        else -> if (runtimePresentation.remoteMasterClient) copy(Copy.SYNCING_REMOTE_MASTER)
                                        else posText(Res.string.pos_w17_adm_loading_branch_en, Res.string.pos_w17_adm_loading_branch_ar)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }

                if (supportsDirectoryUtilities && state.lastDirectSuccess != null) {
                    item(key = "direct-action-success") {
                        Notice(
                            posText(Res.string.pos_w12_b6_adm_action_done_en, Res.string.pos_w12_b6_adm_action_done_ar),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }

                if (supportsDirectoryUtilities) {
                    state.readProblem?.let { problem ->
                        val remoteMasterOnlyDirectory = isRemoteMasterOnlyDirectoryUnavailable(
                            remoteMasterClient = runtimePresentation.remoteMasterClient,
                            readProblem = problem,
                            employeeCreationConfigured = controller.employeeCreationConfigured,
                            creationLoaded = state.creation.loaded,
                            creationProblem = state.creation.problem,
                            pendingLoaded = state.pendingLoaded,
                            pendingProblem = state.pendingProblem,
                        )
                        if (remoteMasterOnlyDirectory) {
                            item(key = "remote-master-only-directory-info") {
                                Notice(
                                    posText(
                                        Res.string.pos_admin_remote_master_only_directory_en,
                                        Res.string.pos_admin_remote_master_only_directory_ar,
                                    ),
                                    info = true,
                                )
                            }
                        } else {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Notice(localReadProblem(problem, runtimePresentation.remoteMasterClient), caution = true, code = "POS-ADM-009", screen = "administration.screen")
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_admin_retry_en, Res.string.pos_admin_retry_ar),
                                        onClick = { controller.refresh(token) },
                                        enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                        glyph = Glyph.REFRESH,
                                        modifier = Modifier.testTag(PosTestTags.ADMIN_REFRESH_BUTTON),
                                    )
                                }
                            }
                        }
                    }
                    if (state.restartRequired) item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Notice(
                                posText(Res.string.pos_admin_the_directory_or_your_authorization_en, Res.string.pos_admin_the_directory_or_your_authorization_ar),
                                caution = true, code = "POS-ADM-008", screen = "administration.screen",
                            )
                            PosSecondaryButton(
                                text = posText(Res.string.pos_admin_retry_en, Res.string.pos_admin_retry_ar),
                                onClick = { controller.refresh(token) },
                                enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                glyph = Glyph.REFRESH,
                            )
                        }
                    }
                }

                // --- STATION HARDWARE ROUTE ---
                if (showHardwareSection) {
                    item(key = "station-background-grace-settings") {
                        LocalBackgroundGraceSettingsCard()
                    }
                    val trainingSurface = runtimePresentation.training ||
                        runtime.dependencies.compositionMode == LocalSetupCompositionMode.TRAINING
                    item(key = "station-peripherals-settings") {
                        if (trainingSurface) {
                            Notice(
                                posText(
                                    Res.string.pos_admin_training_peripherals_disabled_en,
                                    Res.string.pos_admin_training_peripherals_disabled_ar,
                                ),
                                info = true,
                                screen = "admin.devices.hardware",
                            )
                        } else {
                            LocalPeripheralsSettingsSection(
                                gateway = runtime.dependencies.peripherals,
                                branchName = runtimePresentation.display?.branchName,
                                actorName = runtimePresentation.display?.actorName,
                                onUnsavedChangesChanged = controller::updatePeripheralsDirtyGuard,
                            )
                        }
                    }
                }

                // --- DEDICATED ROLE TEMPLATES TAB ---
                if (showRolesSection && controller.roleTemplatesConfigured) {
                    item(key = "staff-roles") {
                        LocalRoleTemplatesSection(controller, state, token)
                    }
                }

                // --- P0-3 IN-WORKSPACE PENDING EMPLOYEE APPROVALS (MASTER ONLY) ---
                if (showStaffSection && !detailOpen && !creating && inWorkspaceSetup != null && setupView != null) {
                    val activePendingRegs = setupView.pendingEmployeeRegistrations.filter {
                        it.status == LocalSelfRegistrationStatus.PENDING
                    }
                    if (activePendingRegs.isNotEmpty()) {
                        item(key = "in-workspace-pending-employee-approvals") {
                            MasterPendingEmployeeApprovalsCard(
                                pending = setupView.pendingEmployeeRegistrations,
                                enabled = !setupView.locked && setupView.work == null,
                                onApprove = { reqId, actions ->
                                    trackedPendingApprovals = trackedPendingApprovals + reqId
                                    inWorkspaceSetup.approvePendingEmployeeRegistration(reqId, actions)
                                },
                                onReject = { reqId ->
                                    inWorkspaceSetup.rejectPendingEmployeeRegistration(reqId)
                                },
                            )
                        }
                    }
                }

                // --- P0-3 IN-WORKSPACE PAIR NEW DEVICE & PENDING ADMISSIONS (MASTER ONLY) ---
                if (showDevicesListSection && !detailOpen && !runtimePresentation.remoteMasterClient && inWorkspaceSetup != null && setupView != null) {
                    if (setupView.branchOperatingMode == LocalBranchOperatingMode.SOLO) {
                        item(key = "in-workspace-devices-solo-mode-card") {
                            PosCard(
                                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DEVICES_SOLO_MODE_SWITCH),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PosIcon(
                                        glyph = Glyph.DEVICES,
                                        tint = LocalUkkeraTokens.current.status.warning.main,
                                        size = 22.dp,
                                    )
                                    CardHeading(
                                        title = posText(
                                            Res.string.pos_w18_onb_devices_solo_title_en,
                                            Res.string.pos_w18_onb_devices_solo_title_ar,
                                        ),
                                        subtitle = posText(
                                            Res.string.pos_w18_onb_devices_solo_sub_en,
                                            Res.string.pos_w18_onb_devices_solo_sub_ar,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatusPill(
                                        text = posText(
                                            Res.string.pos_w18_onb_devices_solo_pill_en,
                                            Res.string.pos_w18_onb_devices_solo_pill_ar,
                                        ),
                                        info = true,
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PosPrimaryButton(
                                        text = posText(
                                            Res.string.pos_w18_onb_switch_team_btn_en,
                                            Res.string.pos_w18_onb_switch_team_btn_ar,
                                        ),
                                        glyph = Glyph.DEVICES,
                                        enabled = setupView.work == null,
                                        onClick = {
                                            inWorkspaceSetup.setBranchOperatingMode(LocalBranchOperatingMode.TEAM)
                                        },
                                    )
                                    if (AppArea.SETUP in allowedAreas) {
                                        PosSecondaryButton(
                                            text = posText(
                                                Res.string.pos_w18_onb_open_settings_store_mode_btn_en,
                                                Res.string.pos_w18_onb_open_settings_store_mode_btn_ar,
                                            ),
                                            glyph = Glyph.SETTINGS,
                                            onClick = {
                                                runtime.selectPrimaryArea(AppArea.SETUP, token)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "in-workspace-device-pairing-card") {
                            val waitingCount = setupView.deviceAdmissions?.originals?.size ?: 0
                            val language = LocalAppLanguage.current
                            PosCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PosIcon(
                                        glyph = Glyph.DEVICES,
                                        tint = LocalUkkeraTokens.current.brand.action,
                                        size = 22.dp,
                                    )
                                    CardHeading(
                                        title = posText(Res.string.pos_w17_adm_pair_card_title_en, Res.string.pos_w17_adm_pair_card_title_ar),
                                        subtitle = posText(Res.string.pos_w17_adm_pair_card_sub_en, Res.string.pos_w17_adm_pair_card_sub_ar),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (waitingCount > 0) {
                                        StatusPill(
                                            text = posText(
                                                Res.string.pos_w17_adm_pending_devices_badge_en,
                                                Res.string.pos_w17_adm_pending_devices_badge_ar,
                                                language.digits(waitingCount.toString()),
                                            ),
                                            caution = true,
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PosPrimaryButton(
                                        text = posText(Res.string.pos_w17_adm_pair_new_lan_btn_en, Res.string.pos_w17_adm_pair_new_lan_btn_ar),
                                        glyph = Glyph.DEVICES,
                                        enabled = !setupView.locked && setupView.work == null,
                                        onClick = {
                                            inWorkspacePairingJourney.openMaster()
                                            inWorkspaceSetup.openFreshDevicePairing()
                                            deviceModal = InWorkspaceDeviceModal.PAIR_LAN
                                        },
                                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DEVICES_PAIR_NEW),
                                    )
                                    PosSecondaryButton(
                                        text = if (waitingCount > 0) {
                                            "${posText(Res.string.pos_w17_adm_pending_devices_btn_en, Res.string.pos_w17_adm_pending_devices_btn_ar)} (${language.digits(waitingCount.toString())})"
                                        } else {
                                            posText(Res.string.pos_w17_adm_pending_devices_btn_en, Res.string.pos_w17_adm_pending_devices_btn_ar)
                                        },
                                        glyph = Glyph.SHIELD,
                                        enabled = !setupView.locked && setupView.work == null,
                                        onClick = {
                                            inWorkspaceSetup.openDeviceAdmissions()
                                            deviceModal = InWorkspaceDeviceModal.PENDING_ADMISSIONS
                                        },
                                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETUP_MANAGE_DEVICES),
                                    )
                                }
                            }
                        }
                    }
                }

                // --- 1-STEP ADD STAFF & RECOVERY (ONLY ON INTERRUPTED/FAILED) ---
                val creationNeedsRecovery = state.creation.displayed != null ||
                    state.creation.original != null ||
                    state.creation.problem != null ||
                    (state.creation.observation != null &&
                        state.creation.observation != LocalEmployeeCreationObservation.TERMINAL_ACKNOWLEDGED)

                if (showStaffSection && controller.employeeCreationConfigured && (!detailOpen || creationNeedsRecovery || creating)) {
                    item(key = "employee-creation-primary") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (state.creation.observation == LocalEmployeeCreationObservation.TERMINAL_ACKNOWLEDGED && !creationNeedsRecovery) {
                                Notice(
                                    posText(Res.string.pos_w12_b6_adm_employee_created_en, Res.string.pos_w12_b6_adm_employee_created_ar),
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                            LocalEmployeeCreationInputs(controller, state, token)
                            if (creationNeedsRecovery) {
                                LocalEmployeeCreationRecoveryCard(controller, state, token)
                            }
                        }
                    }
                }

                // --- LIVE NAME/LOGIN SEARCH BAR ON STAFF & DEVICES DIRECTORIES ---
                if (view != null && !creating && !detailOpen && supportsDirectoryUtilities &&
                    (view.accounts.isNotEmpty() || view.devices.isNotEmpty())
                ) {
                    item(key = "directory-live-search") {
                        OutlinedTextField(
                            value = directorySearch,
                            onValueChange = { if (it.length <= 128) directorySearch = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    if (showStaffSection) {
                                        posText(Res.string.pos_w12_b6_adm_search_staff_placeholder_en, Res.string.pos_w12_b6_adm_search_staff_placeholder_ar)
                                    } else {
                                        posText(Res.string.pos_w12_b6_adm_search_devices_placeholder_en, Res.string.pos_w12_b6_adm_search_devices_placeholder_ar)
                                    },
                                )
                            },
                            leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted, size = 18.dp) },
                            trailingIcon = if (directorySearch.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { directorySearch = "" },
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
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // --- DIRECTORY ENTRIES (STAFF OR PAIRED DEVICES) ---
                if (view != null && !creating && supportsDirectoryUtilities) {
                    val q = trimmedDirectorySearch

                    if (view.accounts.isEmpty() && view.devices.isEmpty()) {
                        item {
                            PosEmptyState(
                                glyph = if (directory == LocalAdministrationDirectory.ACCOUNTS) Glyph.PERSON else Glyph.DEVICES,
                                title = posText(Res.string.pos_admin_no_entries_in_this_authorized_page_en, Res.string.pos_admin_no_entries_in_this_authorized_page_ar),
                                subtitle = posText(Res.string.pos_admin_use_directory_first_page_or_exact_uu_en, Res.string.pos_admin_use_directory_first_page_or_exact_uu_ar),
                            )
                        }
                    } else if (filteredAccounts.isEmpty() && filteredDevices.isEmpty() && q.isNotEmpty()) {
                        item(key = "directory-search-empty") {
                            PosEmptyState(
                                glyph = Glyph.SEARCH,
                                title = posText(Res.string.pos_w12_b6_adm_no_search_matches_en, Res.string.pos_w12_b6_adm_no_search_matches_ar),
                                actionLabel = posText(Res.string.pos_w12_b6_adm_clear_search_en, Res.string.pos_w12_b6_adm_clear_search_ar),
                                onAction = { directorySearch = "" },
                            )
                        }
                    }

                    if (state.query.targetId == null) {
                        val accountRows = filteredAccounts.chunked(if (wideGrid) 2 else 1)
                        items(
                            accountRows,
                            key = { row -> "account-row/${row.joinToString(",") { it.actorId.value }}" },
                            contentType = { "account-row-grid" },
                        ) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                row.forEach { account ->
                                    AccountDirectoryRow(
                                        account = account,
                                        enabled = !state.working,
                                        onOpen = { controller.select(account.actorId, view, token) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (wideGrid && row.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else if (detail == null) {
                        items(
                            filteredAccounts,
                            key = { "account/${it.actorId.value}" },
                            contentType = { "account-detail" },
                        ) { account ->
                            PosCard {
                                AccountDetailHeader(account)
                            }
                        }
                    }

                    if (state.query.targetId == null) {
                        val indexedDevices = filteredDevices.mapIndexed { index, device -> index to device }
                        val deviceRows = indexedDevices.chunked(if (wideGrid) 2 else 1)
                        items(
                            deviceRows,
                            key = { row -> "device-row/${row.joinToString(",") { it.second.deviceId.value }}" },
                            contentType = { "device-card-grid" },
                        ) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                row.forEach { (idx, device) ->
                                    val language = LocalAppLanguage.current
                                    val tokens = LocalUkkeraTokens.current
                                    val friendlyTitle = posText(
                                        Res.string.pos_w17_adm_device_numbered_clean_en,
                                        Res.string.pos_w17_adm_device_numbered_clean_ar,
                                        language.digits((idx + 1).toString()),
                                    )
                                    val devIdLabel = posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar)
                                    val revLabel = posText(Res.string.pos_admin_admission_revision_en, Res.string.pos_admin_admission_revision_ar)
                                    val deviceInfoEntries = remember(device, language, devIdLabel, revLabel) {
                                        listOf(
                                            PosTechnicalDetailEntry(devIdLabel, device.deviceId.value),
                                            PosTechnicalDetailEntry(revLabel, language.digits(device.revision.value.toString()), monospace = false),
                                        )
                                    }
                                    PosListCard(
                                        title = friendlyTitle,
                                        onClick = { controller.select(device.deviceId, view, token) },
                                        enabled = !state.working,
                                        showChevron = true,
                                        leadingContent = {
                                            Surface(
                                                modifier = Modifier.size(40.dp),
                                                shape = CircleShape,
                                                color = if (device.admitted) tokens.brand.container else tokens.surface.sunken,
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    PosIcon(
                                                        glyph = Glyph.DEVICES,
                                                        tint = if (device.admitted) tokens.brand.action else tokens.text.secondary,
                                                        size = 20.dp,
                                                    )
                                                }
                                            }
                                        },
                                        statusPill = {
                                            StatusPill(
                                                text = if (device.admitted) {
                                                    posText(Res.string.pos_admin_admitted_en, Res.string.pos_admin_admitted_ar)
                                                } else {
                                                    posText(Res.string.pos_admin_revoked_not_admitted_en, Res.string.pos_admin_revoked_not_admitted_ar)
                                                },
                                                caution = !device.admitted,
                                            )
                                        },
                                        infoDetailsTitle = posText(Res.string.pos_w18_adm_device_info_title_en, Res.string.pos_w18_adm_device_info_title_ar),
                                        infoDetailsSubtitle = friendlyTitle,
                                        infoDetailsEntries = deviceInfoEntries,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (wideGrid && row.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            filteredDevices,
                            key = { _, d -> "device/${d.deviceId.value}" },
                            contentType = { _, _ -> "device-card" },
                        ) { _, device ->
                            val deviceLabel = posText(
                                Res.string.pos_w17_adm_device_default_name_en,
                                Res.string.pos_w17_adm_device_default_name_ar,
                            )
                            val orgLabel = posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar)
                            val compLabel = posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar)
                            val branchLabel = posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar)
                            val snapLabel = posText(Res.string.pos_admin_snapshot_identity_en, Res.string.pos_admin_snapshot_identity_ar)
                            val scopeEntries = remember(view.scope, view.snapshot, orgLabel, compLabel, branchLabel, snapLabel) {
                                buildList {
                                    add(PosTechnicalDetailEntry(orgLabel, view.scope.organizationId.value))
                                    add(PosTechnicalDetailEntry(compLabel, view.scope.companyId.value))
                                    (view.scope as? BranchScope)?.let { branch ->
                                        add(PosTechnicalDetailEntry(branchLabel, branch.branchId.value))
                                    }
                                    add(PosTechnicalDetailEntry(snapLabel, view.snapshot.value))
                                }
                            }
                            PosCard {
                                DeviceSummary(
                                    device = device,
                                    selected = true,
                                    index = null,
                                    extraDetailEntries = scopeEntries,
                                )
                                if (device.admitted) {
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_w12_b6_adm_remove_device_en, Res.string.pos_w12_b6_adm_remove_device_ar),
                                        onClick = {
                                            confirmRequest = DirectAdminConfirmRequest(
                                                action = LocalAdministrationAction.REVOKE_DEVICE,
                                                targetLabel = deviceLabel,
                                            )
                                        },
                                        enabled = state.canPrepare,
                                        glyph = Glyph.TRASH,
                                    )
                                }
                            }
                        }
                    }

                    if (!detailOpen && (view.next != null || state.query.cursor != null)) {
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_admin_directory_first_page_en, Res.string.pos_admin_directory_first_page_ar),
                                    onClick = { controller.refresh(token, firstPage = true) },
                                    enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                )
                                if (view.next != null) {
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_admin_next_page_in_this_snapshot_en, Res.string.pos_admin_next_page_in_this_snapshot_ar),
                                        onClick = { controller.refresh(token, nextPage = true) },
                                        enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                    )
                                }
                            }
                        }
                    }

                    // --- SIMPLIFIED 2-SECTION EMPLOYEE DETAIL VIEW ---
                    if (detail != null) {
                        val targetLogin = detail.account.login.value
                        val activeSessionsCount = detail.retainedSessions.count { it.status == SessionStatus.ACTIVE }

                        // Section 1: Unified Top Header Card (Name, Login, Status Pill, Quick Actions, Info Details, Overflow)
                        item(key = "employee-detail-header-card") {
                            val language = LocalAppLanguage.current
                            var overflowOpen by remember(detail.account.actorId) { mutableStateOf(false) }
                            val orgLabel = posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar)
                            val compLabel = posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar)
                            val branchLabel = posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar)
                            val snapLabel = posText(Res.string.pos_admin_snapshot_identity_en, Res.string.pos_admin_snapshot_identity_ar)
                            val sessLabel = posText(Res.string.pos_admin_session_en, Res.string.pos_admin_session_ar)
                            val activeStatusText = posText(Res.string.pos_w18_adm_session_active_en, Res.string.pos_w18_adm_session_active_ar)
                            val revokedStatusText = posText(Res.string.pos_admin_revoked_en, Res.string.pos_admin_revoked_ar)
                            val directoryAndSessionEntries = remember(
                                view.scope,
                                view.snapshot,
                                detail.retainedSessions,
                                language,
                                orgLabel,
                                compLabel,
                                branchLabel,
                                snapLabel,
                                sessLabel,
                                activeStatusText,
                                revokedStatusText,
                            ) {
                                buildList {
                                    add(PosTechnicalDetailEntry(orgLabel, view.scope.organizationId.value))
                                    add(PosTechnicalDetailEntry(compLabel, view.scope.companyId.value))
                                    (view.scope as? BranchScope)?.let { branch ->
                                        add(PosTechnicalDetailEntry(branchLabel, branch.branchId.value))
                                    }
                                    add(PosTechnicalDetailEntry(snapLabel, view.snapshot.value))
                                    detail.retainedSessions.forEachIndexed { idx, session ->
                                        val sessionStatusLabel = when (session.status) {
                                            SessionStatus.ACTIVE -> activeStatusText
                                            SessionStatus.REVOKED -> revokedStatusText
                                        }
                                        add(
                                            PosTechnicalDetailEntry(
                                                "$sessLabel ${language.digits((idx + 1).toString())}",
                                                "${session.sessionId.value} ($sessionStatusLabel)",
                                            ),
                                        )
                                    }
                                }
                            }

                            PosCard {
                                AccountDetailHeader(
                                    account = detail.account,
                                    extraDetailEntries = directoryAndSessionEntries,
                                    extraDetailContent = {
                                        PolicyConfigurationDetails(detail.policy, detail.tokenPolicy)
                                    },
                                    trailingActions = if (area == AppArea.PEOPLE && onEmployeePolicyRequest != null) {
                                        {
                                            Box {
                                                IconButton(
                                                    onClick = { overflowOpen = true },
                                                    enabled = state.canPrepare && !state.passwordEntryOpen,
                                                    modifier = Modifier.touchTarget(),
                                                ) {
                                                    PosIcon(
                                                        glyph = Glyph.MENU,
                                                        description = posText(Res.string.pos_w18_adm_more_actions_en, Res.string.pos_w18_adm_more_actions_ar),
                                                        tint = Muted,
                                                        size = 18.dp,
                                                    )
                                                }
                                                DropdownMenu(
                                                    expanded = overflowOpen,
                                                    onDismissRequest = { overflowOpen = false },
                                                ) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                posText(
                                                                    Res.string.pos_admin_advanced_company_head_policy_review_en,
                                                                    Res.string.pos_admin_advanced_company_head_policy_review_ar,
                                                                ),
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            PosIcon(glyph = Glyph.SHIELD, tint = Muted, size = 18.dp)
                                                        },
                                                        enabled = state.canPrepare && !state.passwordEntryOpen,
                                                        onClick = {
                                                            overflowOpen = false
                                                            controller.employeePolicyTarget(view, token)?.let { target ->
                                                                runtime.lock(token) // Retire private presentation before handing over only selection DATA.
                                                                onEmployeePolicyRequest(target)
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                )

                                HorizontalDivider(color = Outline)

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PosSecondaryButton(
                                        text = if (detail.account.credentialPresent) {
                                            posText(Res.string.pos_admin_reset_password_en, Res.string.pos_admin_reset_password_ar)
                                        } else {
                                            posText(Res.string.pos_admin_set_password_en, Res.string.pos_admin_set_password_ar)
                                        },
                                        onClick = {
                                            confirmRequest = DirectAdminConfirmRequest(
                                                action = LocalAdministrationAction.RESET_CREDENTIAL,
                                                targetLabel = targetLogin,
                                            )
                                        },
                                        enabled = state.canPrepare && detail.account.enabled,
                                        glyph = Glyph.LOCK,
                                    )
                                    if (detail.account.enabled) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_w18_adm_disable_short_en, Res.string.pos_w18_adm_disable_short_ar),
                                            onClick = {
                                                confirmRequest = DirectAdminConfirmRequest(
                                                    action = LocalAdministrationAction.DISABLE_ACCOUNT,
                                                    targetLabel = targetLogin,
                                                )
                                            },
                                            enabled = state.canPrepare,
                                        )
                                    } else if (!detail.account.credentialPresent) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_admin_activate_account_en, Res.string.pos_admin_activate_account_ar),
                                            onClick = {
                                                confirmRequest = DirectAdminConfirmRequest(
                                                    action = LocalAdministrationAction.ACTIVATE_ACCOUNT,
                                                    targetLabel = targetLogin,
                                                )
                                            },
                                            enabled = state.canPrepare && detail.account.actorId != controller.operatorId &&
                                                detail.account.activeSessionCount == 0,
                                        )
                                    } else {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_admin_reactivate_account_en, Res.string.pos_admin_reactivate_account_ar),
                                            onClick = {
                                                confirmRequest = DirectAdminConfirmRequest(
                                                    action = LocalAdministrationAction.REACTIVATE_ACCOUNT,
                                                    targetLabel = targetLogin,
                                                )
                                            },
                                            enabled = state.canPrepare && detail.account.actorId != controller.operatorId &&
                                                detail.account.activeSessionCount == 0,
                                        )
                                    }
                                    PosSecondaryButton(
                                        text = if (detail.retainedSessions.isNotEmpty()) {
                                            posText(
                                                Res.string.pos_w18_adm_sessions_btn_count_en,
                                                Res.string.pos_w18_adm_sessions_btn_count_ar,
                                                language.digits(
                                                    (if (activeSessionsCount > 0) activeSessionsCount else detail.retainedSessions.size).toString(),
                                                ),
                                            )
                                        } else {
                                            posText(Res.string.pos_w18_adm_sessions_btn_en, Res.string.pos_w18_adm_sessions_btn_ar)
                                        },
                                        onClick = { sessionsModalOpen = true },
                                        enabled = !state.working,
                                        glyph = Glyph.DEVICES,
                                    )
                                    if (area == AppArea.PEOPLE && controller.canConfigureCashHandling) {
                                        val custodianState = if (state.cashCustodianActorId == detail.account.actorId) {
                                            state.cashCustodianState
                                        } else {
                                            EmployeeCashCustodianState.UNKNOWN
                                        }
                                        when (custodianState) {
                                            EmployeeCashCustodianState.ENABLED -> {
                                                StatusPill(
                                                    text = posText(
                                                        Res.string.pos_w20_admin_cash_handling_enabled_badge_en,
                                                        Res.string.pos_w20_admin_cash_handling_enabled_badge_ar,
                                                    ),
                                                    modifier = Modifier.testTag("admin-cash-handling-enabled-badge"),
                                                )
                                            }
                                            EmployeeCashCustodianState.LOADING -> {
                                                PosSecondaryButton(
                                                    text = posText(
                                                        Res.string.pos_w20_admin_cash_handling_checking_en,
                                                        Res.string.pos_w20_admin_cash_handling_checking_ar,
                                                    ),
                                                    onClick = {},
                                                    enabled = false,
                                                    glyph = Glyph.WALLET,
                                                    modifier = Modifier.testTag("admin-enable-cash-handling-button"),
                                                )
                                            }
                                            EmployeeCashCustodianState.DISABLED, EmployeeCashCustodianState.UNKNOWN -> {
                                                PosSecondaryButton(
                                                    text = posText(
                                                        Res.string.pos_w15_admin_enable_cash_handling_en,
                                                        Res.string.pos_w15_admin_enable_cash_handling_ar,
                                                    ),
                                                    onClick = { controller.enableCashHandling(view, token) },
                                                    enabled = state.canPrepare && detail.account.enabled,
                                                    glyph = Glyph.WALLET,
                                                    modifier = Modifier.testTag("admin-enable-cash-handling-button"),
                                                )
                                            }
                                        }
                                    }
                                }

                                state.cashHandlingNotice?.let { cashNotice ->
                                    when (cashNotice) {
                                        CashHandlingEnableNotice.ENABLED -> Notice(
                                            posText(
                                                Res.string.pos_w15_admin_cash_handling_enabled_en,
                                                Res.string.pos_w15_admin_cash_handling_enabled_ar,
                                            ),
                                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        )
                                        CashHandlingEnableNotice.ALREADY_ENABLED -> Notice(
                                            posText(
                                                Res.string.pos_w15_admin_cash_handling_already_enabled_en,
                                                Res.string.pos_w15_admin_cash_handling_already_enabled_ar,
                                            ),
                                            info = true,
                                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        )
                                        CashHandlingEnableNotice.UNAUTHORIZED -> Notice(
                                            posText(
                                                Res.string.pos_w15_admin_cash_handling_unauthorized_en,
                                                Res.string.pos_w15_admin_cash_handling_unauthorized_ar,
                                            ),
                                            caution = true,
                                            code = "POS-ADM-030",
                                            screen = "administration.screen",
                                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        )
                                        CashHandlingEnableNotice.FAILED -> Notice(
                                            posText(
                                                Res.string.pos_w15_admin_cash_handling_failed_en,
                                                Res.string.pos_w15_admin_cash_handling_failed_ar,
                                            ),
                                            caution = true,
                                            code = "POS-ADM-031",
                                            screen = "administration.screen",
                                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        )
                                    }
                                }
                            }
                        }

                        // Section 2: Clean Role & Permissions (Live Role Preset Editor + Categorized Grouped Permissions Summary)
                        item(key = "employee-detail-role-permissions") {
                            val language = LocalAppLanguage.current
                            val policyEmpLabel = posText(Res.string.pos_admin_policy_employee_id_en, Res.string.pos_admin_policy_employee_id_ar)
                            val policyRevLabel = posText(Res.string.pos_admin_activated_policy_revision_en, Res.string.pos_admin_activated_policy_revision_ar)
                            val grantCountLabel = posText(Res.string.pos_admin_complete_grant_count_en, Res.string.pos_admin_complete_grant_count_ar)
                            val orgLabel = posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar)
                            val compLabel = posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar)
                            val branchLabel = posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar)
                            val policyDetailEntries = remember(
                                detail.policy,
                                grants.size,
                                language,
                                policyEmpLabel,
                                policyRevLabel,
                                grantCountLabel,
                                orgLabel,
                                compLabel,
                                branchLabel,
                            ) {
                                buildList {
                                    add(PosTechnicalDetailEntry(policyEmpLabel, detail.policy.actorId.value))
                                    add(PosTechnicalDetailEntry(policyRevLabel, language.digits(detail.policy.revision.value.toString()), monospace = false))
                                    add(PosTechnicalDetailEntry(grantCountLabel, language.digits(grants.size.toString()), monospace = false))
                                    add(PosTechnicalDetailEntry(orgLabel, detail.policy.scope.organizationId.value))
                                    add(PosTechnicalDetailEntry(compLabel, detail.policy.scope.companyId.value))
                                    (detail.policy.scope as? BranchScope)?.let { branch ->
                                        add(PosTechnicalDetailEntry(branchLabel, branch.branchId.value))
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                if (area == AppArea.PEOPLE && controller.roleTemplatesConfigured) {
                                    LocalLiveEmployeePolicyEditorCard(controller, state, view, detail, token)
                                }

                                PosCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CardHeading(
                                            title = posText(Res.string.pos_w18_adm_permissions_title_en, Res.string.pos_w18_adm_permissions_title_ar),
                                            subtitle = if (grants.size == 1) {
                                                posText(Res.string.pos_w18_adm_permissions_count_one_en, Res.string.pos_w18_adm_permissions_count_one_ar)
                                            } else {
                                                posText(
                                                    Res.string.pos_w18_adm_permissions_count_en,
                                                    Res.string.pos_w18_adm_permissions_count_ar,
                                                    language.digits(grants.size.toString()),
                                                )
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        PosInfoDetailsButton(
                                            title = posText(Res.string.pos_w18_adm_policy_info_title_en, Res.string.pos_w18_adm_policy_info_title_ar),
                                            entries = policyDetailEntries,
                                            closeLabel = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                                            copyLabel = posText(Res.string.pos_w18_adm_copy_en, Res.string.pos_w18_adm_copy_ar),
                                            copiedLabel = posText(Res.string.pos_w18_adm_copied_en, Res.string.pos_w18_adm_copied_ar),
                                            extraContent = {
                                                PolicyConfigurationDetails(detail.policy, detail.tokenPolicy)
                                            },
                                        )
                                    }

                                    if (grants.isEmpty()) {
                                        Notice(posText(Res.string.pos_admin_no_activated_grants_en, Res.string.pos_admin_no_activated_grants_ar))
                                    } else {
                                        GroupedPermissionsSummary(grants = grants)
                                    }
                                }
                            }
                        }
                    }
                }

                // --- PROGRESSIVE DISCLOSURE: PENDING REQUEST CARD (ONLY WHEN ACTIVE) & QUIET UTILITY MODAL TRIGGER ---
                if (supportsDirectoryUtilities) {
                    if (expandPending) {
                        item(key = "admin-pending-panel") {
                            PosCard {
                                CardHeading(
                                    title = posText(Res.string.pos_admin_pending_administration_requests_en, Res.string.pos_admin_pending_administration_requests_ar),
                                    subtitle = posText(Res.string.pos_admin_active_or_unresolved_request_require_en, Res.string.pos_admin_active_or_unresolved_request_require_ar),
                                )
                                AdministrationPendingContent(state, controller, token)
                            }
                        }
                    } else {
                        item(key = "admin-idle-utility-links") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = { pendingModalOpen = true },
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    PosIcon(
                                        Glyph.INFO,
                                        tint = Muted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        " " + posText(Res.string.pos_admin_pending_requests_short_en, Res.string.pos_admin_pending_requests_short_ar),
                                        style = MaterialTheme.typography.labelMedium,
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

    // 1-Step Find by Reference ID Modal (triggered from quiet header search button)
    if (idLookupModalOpen && supportsDirectoryUtilities) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { idLookupModalOpen = false },
            title = posText(Res.string.pos_w12_b6_adm_find_by_id_short_en, Res.string.pos_w12_b6_adm_find_by_id_short_ar),
            subtitle = posText(Res.string.pos_admin_look_up_a_specific_employee_or_devic_en, Res.string.pos_admin_look_up_a_specific_employee_or_devic_ar),
            footer = {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                    onClick = { idLookupModalOpen = false },
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_admin_open_exact_target_en, Res.string.pos_admin_open_exact_target_ar),
                    glyph = Glyph.SEARCH,
                    onClick = { controller.selectExactTarget(token) },
                    enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput && state.targetInput.isNotEmpty(),
                )
            },
        ) {
            OutlinedTextField(
                state.targetInput,
                { controller.changeTarget(it, token) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                label = { Text(posText(Res.string.pos_admin_employee_or_device_reference_en, Res.string.pos_admin_employee_or_device_reference_ar)) },
                enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                modifier = Modifier.fillMaxWidth(),
                isError = state.invalidTarget,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { controller.selectExactTarget(token) }),
            )
            if (state.invalidTarget) {
                Text(
                    posText(Res.string.pos_admin_check_reference_try_again_en, Res.string.pos_admin_check_reference_try_again_ar),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Text(
                posText(Res.string.pos_admin_a_target_specific_grant_may_allow_th_en, Res.string.pos_admin_a_target_specific_grant_may_allow_th_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            if (view?.next != null || state.query.cursor != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_admin_directory_first_page_en, Res.string.pos_admin_directory_first_page_ar),
                        onClick = {
                            idLookupModalOpen = false
                            controller.refresh(token, firstPage = true)
                        },
                        enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                    )
                    if (view?.next != null) {
                        PosSecondaryButton(
                            text = posText(Res.string.pos_admin_next_page_in_this_snapshot_en, Res.string.pos_admin_next_page_in_this_snapshot_ar),
                            onClick = {
                                idLookupModalOpen = false
                                controller.refresh(token, nextPage = true)
                            },
                            enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                        )
                    }
                }
            }
        }
    }

    // 1-Step Pending Administration Requests Recovery Modal (when idle)
    if (pendingModalOpen && supportsDirectoryUtilities && !expandPending) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { pendingModalOpen = false },
            title = posText(Res.string.pos_admin_pending_administration_requests_en, Res.string.pos_admin_pending_administration_requests_ar),
            subtitle = posText(Res.string.pos_admin_no_pending_request_inspect_or_recove_en, Res.string.pos_admin_no_pending_request_inspect_or_recove_ar),
            footer = {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                    onClick = { pendingModalOpen = false },
                )
            },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AdministrationPendingContent(state, controller, token)
            }
        }
    }

    // Employee Active Sessions Sheet (1-tap from Top Header Card)
    if (sessionsModalOpen && detail != null && view != null) {
        val targetLogin = detail.account.login.value
        PosModalSheet(
            visible = true,
            onDismissRequest = { sessionsModalOpen = false },
            title = posText(Res.string.pos_w18_adm_sessions_sheet_title_en, Res.string.pos_w18_adm_sessions_sheet_title_ar),
            subtitle = posText(Res.string.pos_w17_adm_retained_sessions_sub_en, Res.string.pos_w17_adm_retained_sessions_sub_ar),
            footer = {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w18_adm_close_en, Res.string.pos_w18_adm_close_ar),
                    onClick = { sessionsModalOpen = false },
                )
            },
        ) {
            if (detail.retainedSessions.isEmpty()) {
                Text(
                    posText(Res.string.pos_admin_no_sessions_retained_in_this_account_en, Res.string.pos_admin_no_sessions_retained_in_this_account_ar),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    detail.retainedSessions.forEach { session ->
                        RetainedSession(
                            session = session,
                            view = view,
                            state = state,
                            controller = controller,
                            token = token,
                            onRevokeSession = { sessionId ->
                                sessionsModalOpen = false
                                confirmRequest = DirectAdminConfirmRequest(
                                    action = LocalAdministrationAction.REVOKE_SESSION,
                                    targetLabel = targetLogin,
                                    sessionId = sessionId,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    // In-Workspace Pairing & Device Approvals Modal (keeps Owner signed in!)
    val activeModal = deviceModal
    if (activeModal != null && inWorkspaceSetup != null && setupView != null) {
        val currentLanguage = LocalAppLanguage.current
        val dismissDeviceModal: () -> Unit = {
            if (setupView.work == null) {
                when (activeModal) {
                    InWorkspaceDeviceModal.PAIR_LAN -> {
                        inWorkspacePairingJourney.reset()
                        if (setupView.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING) {
                            inWorkspaceSetup.closeFreshDevicePairing()
                        }
                    }
                    InWorkspaceDeviceModal.PENDING_ADMISSIONS -> {
                        if (setupView.phase == LocalSetupPhase.DEVICE_ADMISSION) {
                            inWorkspaceSetup.closeDeviceAdmissions()
                        }
                    }
                }
                deviceModal = null
                controller.refresh(token, firstPage = true, silent = true)
            }
        }
        PosModalSheet(
            visible = true,
            onDismissRequest = dismissDeviceModal,
            title = if (activeModal == InWorkspaceDeviceModal.PAIR_LAN) {
                posText(Res.string.pos_w17_adm_pair_sheet_title_en, Res.string.pos_w17_adm_pair_sheet_title_ar)
            } else {
                posText(Res.string.pos_w17_adm_admissions_sheet_title_en, Res.string.pos_w17_adm_admissions_sheet_title_ar)
            },
            subtitle = if (activeModal == InWorkspaceDeviceModal.PAIR_LAN) {
                posText(Res.string.pos_w17_adm_pair_sheet_sub_en, Res.string.pos_w17_adm_pair_sheet_sub_ar)
            } else {
                posText(Res.string.pos_w17_adm_admissions_sheet_sub_en, Res.string.pos_w17_adm_admissions_sheet_sub_ar)
            },
            maxDialogWidth = 760.dp,
        ) {
            Box(Modifier.fillMaxWidth().height(540.dp)) {
                if (activeModal == InWorkspaceDeviceModal.PAIR_LAN) {
                    GuidedPairing(
                        controller = inWorkspaceSetup,
                        view = setupView,
                        journey = inWorkspacePairingJourney,
                        language = currentLanguage,
                        change = runtime::changeLanguage,
                        modifier = Modifier.fillMaxSize(),
                        back = dismissDeviceModal,
                        permission = true,
                        requestPermission = null,
                        openRegister = null,
                        embeddedInSheet = true,
                    )
                } else {
                    LocalSetupDeviceAdmissionScreen(
                        controller = inWorkspaceSetup,
                        view = setupView,
                        language = currentLanguage,
                        onLanguageChange = runtime::changeLanguage,
                        modifier = Modifier.fillMaxSize(),
                        onBack = dismissDeviceModal,
                        embeddedInSheet = true,
                    )
                }
            }
        }
    }

    // 1-Click Direct Admin Confirmation Modal
    val activeConfirm = confirmRequest
    if (activeConfirm != null && view != null && state.canPrepare) {
        DirectAdminConfirmModal(
            request = activeConfirm,
            onDismiss = { confirmRequest = null },
            onConfirm = { password ->
                confirmRequest = null
                controller.executeDirectAdminAction(
                    action = activeConfirm.action,
                    displayed = view,
                    token = token,
                    sessionId = activeConfirm.sessionId,
                    password = password,
                )
            },
        )
    }

    // Recovery password modal for any pre-prepared password request (passes resolved username!)
    if (state.passwordEntryOpen && state.canSubmit) {
        state.original?.let { original ->
            val fallbackStaffLabel = posText(Res.string.pos_w17_adm_staff_member_fallback_en, Res.string.pos_w17_adm_staff_member_fallback_ar)
            val resolvedTargetName = remember(state.view, original.targetId, fallbackStaffLabel) {
                state.view?.accountDetail?.account?.takeIf { it.actorId == original.targetId }?.login?.value
                    ?: state.view?.accounts?.firstOrNull { it.actorId == original.targetId }?.login?.value
                    ?: fallbackStaffLabel
            }
            AdministrationPassword(
                command = original,
                dismiss = { controller.closePasswordEntry(token) },
                submit = { controller.submit(token, it) },
                targetDisplayName = resolvedTargetName,
            )
        }
    }
    LocalEmployeeCreationPassword(controller, state, token)
    if (discardCreation) DiscardFormDialog(
        onConfirm = { discardCreation = false; controller.discardCreationInputs(token) },
        onDismiss = { discardCreation = false },
    )
}

@Composable
private fun DirectAdminConfirmModal(
    request: DirectAdminConfirmRequest,
    onDismiss: () -> Unit,
    onConfirm: (CharArray?) -> Unit,
) {
    val requiresPassword = request.action.requiresNewPassword
    var password by remember(request) { mutableStateOf("") }
    var confirmation by remember(request) { mutableStateOf("") }
    val valid = !requiresPassword || (password.length in 4..1024 && password == confirmation)
    fun clear() {
        password = ""
        confirmation = ""
    }
    DisposableEffect(request) { onDispose { clear() } }

    val bodyText = when (request.action) {
        LocalAdministrationAction.DISABLE_ACCOUNT -> posText(
            Res.string.pos_w12_b6_adm_confirm_disable_body_en,
            Res.string.pos_w12_b6_adm_confirm_disable_body_ar,
            request.targetLabel,
        )
        LocalAdministrationAction.ACTIVATE_ACCOUNT -> posText(
            Res.string.pos_w12_b6_adm_confirm_activate_body_en,
            Res.string.pos_w12_b6_adm_confirm_activate_body_ar,
            request.targetLabel,
        )
        LocalAdministrationAction.REACTIVATE_ACCOUNT -> posText(
            Res.string.pos_w12_b6_adm_confirm_reactivate_body_en,
            Res.string.pos_w12_b6_adm_confirm_reactivate_body_ar,
            request.targetLabel,
        )
        LocalAdministrationAction.RESET_CREDENTIAL -> posText(
            Res.string.pos_w12_b6_adm_confirm_reset_pw_body_en,
            Res.string.pos_w12_b6_adm_confirm_reset_pw_body_ar,
            request.targetLabel,
        )
        LocalAdministrationAction.REVOKE_SESSION -> posText(
            Res.string.pos_w12_b6_adm_confirm_revoke_session_body_en,
            Res.string.pos_w12_b6_adm_confirm_revoke_session_body_ar,
            request.targetLabel,
        )
        LocalAdministrationAction.REVOKE_DEVICE -> posText(
            Res.string.pos_w12_b6_adm_confirm_revoke_device_body_en,
            Res.string.pos_w12_b6_adm_confirm_revoke_device_body_ar,
            request.targetLabel,
        )
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = { clear(); onDismiss() },
        title = posText(Res.string.pos_w12_b6_adm_confirm_action_title_en, Res.string.pos_w12_b6_adm_confirm_action_title_ar),
        subtitle = request.targetLabel,
        footer = {
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                onClick = { clear(); onDismiss() },
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_w12_b6_adm_confirm_cta_en, Res.string.pos_w12_b6_adm_confirm_cta_ar),
                glyph = Glyph.CHECK,
                enabled = valid,
                onClick = {
                    if (!valid) return@PosPrimaryButton
                    if (requiresPassword) {
                        val chars = password.toCharArray()
                        clear()
                        try {
                            onConfirm(chars)
                        } finally {
                            chars.fill('\u0000')
                        }
                    } else {
                        clear()
                        onConfirm(null)
                    }
                },
            )
        },
    ) {
        Text(bodyText, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        if (requiresPassword) {
            PosPasswordField(
                value = password,
                onValueChange = { if (it.length <= 1024) password = it },
                label = posText(Res.string.pos_admin_new_password_4_1024_characters_en, Res.string.pos_admin_new_password_4_1024_characters_ar),
            )
            PosPasswordField(
                value = confirmation,
                onValueChange = { if (it.length <= 1024) confirmation = it },
                label = posText(Res.string.pos_admin_repeat_new_password_en, Res.string.pos_admin_repeat_new_password_ar),
                errorText = if (confirmation.isNotEmpty() && password != confirmation) {
                    posText(Res.string.pos_admin_passwords_do_not_match_en, Res.string.pos_admin_passwords_do_not_match_ar)
                } else {
                    null
                },
            )
        }
    }
}
