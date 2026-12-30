package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.LocalAdministrationBusy
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalSetupCompositionMode
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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
) {
    val runtimePresentation by runtime.presentation.collectAsState()
    val controller = model.localAdministration(runtime, token, runtimePresentation.localAttachment)
    if (controller == null) { LiveUnavailableScreen(area); return }
    val state by controller.state.collectAsState()
    val active = runtime.navigator.isActiveEntry(token)
    val directory = if (area == AppArea.PEOPLE) LocalAdministrationDirectory.ACCOUNTS else LocalAdministrationDirectory.DEVICES
    DisposableEffect(controller, active, directory) {
        if (active) controller.activate(directory)
        onDispose { controller.deactivate() }
    }
    val latestToken by rememberUpdatedState(token)
    val latestState by rememberUpdatedState(state)
    LaunchedEffect(controller, active, directory) {
        if (!active) return@LaunchedEffect
        while (currentCoroutineContext().isActive) {
            delay(10_000)
            val s = latestState
            val safeToAutoRefresh = !s.working &&
                !s.passwordEntryOpen &&
                !s.creationOwnsInput &&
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
    if (!active) return
    if (!controller.displayCurrent(token)) { LiveUnavailableScreen(area); return }
    val view = state.view
    val detail = view?.accountDetail
    val grants = remember(detail) { detail?.policy?.grants.orEmpty() }
    var showGrants by remember(view?.snapshot) { mutableStateOf(false) }
    var showIdlePending by remember(directory) { mutableStateOf(false) }
    var showIdleIdLookup by remember(directory) { mutableStateOf(false) }
    val expandPending = state.displayedOriginal != null ||
        state.pendingProblem != null ||
        state.operationProblem != null ||
        state.originalDetailsRestricted
    val forceIdLookupOpen = state.invalidTarget || state.targetInput.isNotEmpty()

    // One thing at a time: an open employee, device or new-employee form replaces the directory,
    // and every Back returns to the directory instead of leaving the workspace.
    val detailOpen = state.query.targetId != null
    val creating = state.creation.target != null && state.creation.original == null
    var discardCreation by remember(controller, state.creation.target) { mutableStateOf(false) }
    val creationClosable = creating && !state.working && !state.creation.passwordEntryOpen
    val detailClosable = detailOpen && !state.passwordEntryOpen && !state.creationOwnsInput
    WorkspaceBackHandler(runtime, enabled = active && (creationClosable || detailClosable)) {
        if (creationClosable) discardCreation = true else controller.refresh(token, firstPage = true)
    }

    BoxWithConstraints(Modifier.fillMaxSize().testTag(PosTestTags.ADMIN_SCREEN), contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth < 600.dp
        PosContentTransition(targetState = view == null && !creating && state.original == null &&
            state.busy in setOf(LocalAdministrationBusy.READING, LocalAdministrationBusy.RECOVERING)) { loading ->
            if (loading) {
                PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
                return@PosContentTransition
            }
            LazyColumn(
                modifier = Modifier.widthIn(max = 1040.dp).fillMaxSize().padding(if (compact) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionHeading(
                            title = if (directory == LocalAdministrationDirectory.ACCOUNTS) {
                                posText(Res.string.pos_admin_branch_employees_en, Res.string.pos_admin_branch_employees_ar)
                            } else {
                                posText(Res.string.pos_admin_branch_devices_en, Res.string.pos_admin_branch_devices_ar)
                            },
                            subtitle = if (directory == LocalAdministrationDirectory.ACCOUNTS) {
                                posText(Res.string.pos_admin_select_an_employee_to_manage_access_en, Res.string.pos_admin_select_an_employee_to_manage_access_ar)
                            } else {
                                posText(Res.string.pos_admin_configure_station_peripherals_and_ma_en, Res.string.pos_admin_configure_station_peripherals_and_ma_ar)
                            },
                        )
                        val remoteMasterOnlyDirectory = isRemoteMasterOnlyDirectoryUnavailable(
                            remoteMasterClient = runtimePresentation.remoteMasterClient,
                            readProblem = state.readProblem,
                            employeeCreationConfigured = controller.employeeCreationConfigured,
                            creationLoaded = state.creation.loaded,
                            creationProblem = state.creation.problem,
                            pendingLoaded = state.pendingLoaded,
                            pendingProblem = state.pendingProblem,
                        )
                        LiveSyncStatusPill(
                            readProblem = if (remoteMasterOnlyDirectory) null else state.readProblem,
                            sessionProblem = runtimePresentation.sessionProblem,
                            working = state.working,
                            onlineText = posText(Res.string.pos_admin_auto_syncing_en, Res.string.pos_admin_auto_syncing_ar),
                            wasOffline = state.reconnectingFromOffline,
                        )
                    }
                }

                if (detailOpen) item(key = "back-to-directory") {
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

                item { PosFixedProgressSlot(visible = state.working) }
                if (state.working && state.busy != LocalAdministrationBusy.READING) item {
                    PosCard(subtle = true) {
                        Column(
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                when (state.busy) {
                                    LocalAdministrationBusy.PREPARING -> posText(Res.string.pos_admin_saving_the_exact_request_before_conf_en, Res.string.pos_admin_saving_the_exact_request_before_conf_ar)
                                    LocalAdministrationBusy.SUBMITTING -> posText(Res.string.pos_admin_submitting_the_original_request_en, Res.string.pos_admin_submitting_the_original_request_ar)
                                    LocalAdministrationBusy.CANCELLING -> posText(Res.string.pos_admin_resolving_or_fencing_the_original_re_en, Res.string.pos_admin_resolving_or_fencing_the_original_re_ar)
                                    LocalAdministrationBusy.ACKNOWLEDGING -> posText(Res.string.pos_admin_acknowledging_only_the_terminal_clie_en, Res.string.pos_admin_acknowledging_only_the_terminal_clie_ar)
                                    LocalAdministrationBusy.RECOVERING -> posText(Res.string.pos_admin_recovering_the_original_protected_re_en, Res.string.pos_admin_recovering_the_original_protected_re_ar)
                                    else -> if (runtimePresentation.remoteMasterClient) copy(Copy.SYNCING_REMOTE_MASTER)
                                    else posText(Res.string.pos_admin_reading_the_current_local_master_en, Res.string.pos_admin_reading_the_current_local_master_ar)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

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
                                OutlinedButton(
                                    onClick = { controller.refresh(token) },
                                    enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget().testTag(PosTestTags.ADMIN_REFRESH_BUTTON),
                                ) {
                                    Text(posText(Res.string.pos_admin_retry_en, Res.string.pos_admin_retry_ar))
                                }
                            }
                        }
                    }
                }
                if (state.restartRequired) item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Notice(
                            posText(Res.string.pos_admin_the_directory_or_your_authorization_en, Res.string.pos_admin_the_directory_or_your_authorization_ar),
                            caution = true, code = "POS-ADM-008", screen = "administration.screen")
                        OutlinedButton(
                            onClick = { controller.refresh(token) },
                            enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(posText(Res.string.pos_admin_retry_en, Res.string.pos_admin_retry_ar))
                        }
                    }
                }

                if (route == AppRoute.Devices && !detailOpen) item {
                    PosDestinationRow(posText(Res.string.pos_workflow_devices_tab_hardware_en, Res.string.pos_workflow_devices_tab_hardware_ar)) {
                        runtime.navigate(NavigationAction.Push(AppRoute.StationHardware), token)
                    }
                }
                if (route == AppRoute.People && !detailOpen && !creating && controller.roleTemplatesConfigured) item {
                    PosDestinationRow(posText(Res.string.pos_workflow_people_tab_roles_en, Res.string.pos_workflow_people_tab_roles_ar)) {
                        runtime.navigate(NavigationAction.Push(AppRoute.RoleTemplates), token)
                    }
                }

                // --- PRIMARY WORK FIRST (ABOVE THE FOLD) ---
                if (directory == LocalAdministrationDirectory.DEVICES && route == AppRoute.StationHardware) {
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

                val creationHasActiveWork = state.creation.displayed != null ||
                    state.creation.original != null ||
                    state.creation.problem != null ||
                    state.creation.observation != null

                val showStaffSection = directory == LocalAdministrationDirectory.ACCOUNTS && route == AppRoute.People
                val showDevicesListSection = directory == LocalAdministrationDirectory.DEVICES && route == AppRoute.Devices

                if (showStaffSection && controller.employeeCreationConfigured && (!detailOpen || creationHasActiveWork || creating)) {
                    item(key = "employee-creation-primary") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            LocalEmployeeCreationInputs(controller, state, token)
                            if (creationHasActiveWork) {
                                LocalEmployeeCreationRecoveryCard(controller, state, token)
                            }
                        }
                    }
                }

                // Directory entries (Employees or Devices) — shown immediately above the fold!
                if (view != null && !creating && (showStaffSection || showDevicesListSection)) {
                    if (view.accounts.isEmpty() && view.devices.isEmpty()) {
                        item {
                            PosEmptyState(
                                glyph = if (directory == LocalAdministrationDirectory.ACCOUNTS) Glyph.PERSON else Glyph.PRINTER,
                                title = posText(Res.string.pos_admin_no_entries_in_this_authorized_page_en, Res.string.pos_admin_no_entries_in_this_authorized_page_ar),
                                subtitle = posText(Res.string.pos_admin_use_directory_first_page_or_exact_uu_en, Res.string.pos_admin_use_directory_first_page_or_exact_uu_ar),
                            )
                        }
                    }

                    items(
                        view.accounts,
                        key = { "account/${it.actorId.value}" },
                        contentType = { if (state.query.targetId == null) "account-row" else "account-detail" },
                    ) { account ->
                        if (state.query.targetId == null) {
                            AccountDirectoryRow(
                                account = account,
                                enabled = !state.working,
                                onOpen = { controller.select(account.actorId, view, token) },
                            )
                        } else {
                            PosCard {
                                AccountDetailHeader(account)
                            }
                        }
                    }

                    items(
                        view.devices,
                        key = { "device/${it.deviceId.value}" },
                        contentType = { "device-card" },
                    ) { device ->
                        PosCard {
                            DeviceSummary(device, selected = state.query.targetId != null)
                            if (state.query.targetId == null) {
                                OutlinedButton(
                                    onClick = { controller.select(device.deviceId, view, token) },
                                    enabled = !state.working,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_admin_open_device_en, Res.string.pos_admin_open_device_ar))
                                }
                            } else if (device.admitted) {
                                OutlinedButton(
                                    onClick = { controller.prepare(LocalAdministrationAction.REVOKE_DEVICE, view, token) },
                                    enabled = state.canPrepare,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_admin_prepare_device_revocation_en, Res.string.pos_admin_prepare_device_revocation_ar))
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
                                OutlinedButton(
                                    onClick = { controller.refresh(token, firstPage = true) },
                                    enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_admin_directory_first_page_en, Res.string.pos_admin_directory_first_page_ar))
                                }
                                if (view.next != null) {
                                    OutlinedButton(
                                        onClick = { controller.refresh(token, nextPage = true) },
                                        enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_admin_next_page_in_this_snapshot_en, Res.string.pos_admin_next_page_in_this_snapshot_ar))
                                    }
                                }
                            }
                        }
                    }

                    // Selected Employee Details & Actions — Live Permission Editor FIRST!
                    if (detail != null) {
                        if (area == AppArea.PEOPLE && controller.roleTemplatesConfigured) {
                            item { LocalLiveEmployeePolicyEditorCard(controller, state, view, detail, token) }
                        }

                        item {
                            PosCard {
                                CardHeading(
                                    title = posText(Res.string.pos_admin_account_actions_en, Res.string.pos_admin_account_actions_ar),
                                    subtitle = posText(Res.string.pos_admin_reset_password_or_enable_disable_thi_en, Res.string.pos_admin_reset_password_or_enable_disable_thi_ar),
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { controller.prepare(LocalAdministrationAction.RESET_CREDENTIAL, view, token) },
                                        enabled = state.canPrepare && detail.account.enabled,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(
                                            if (detail.account.credentialPresent) {
                                                posText(Res.string.pos_admin_reset_password_en, Res.string.pos_admin_reset_password_ar)
                                            } else {
                                                posText(Res.string.pos_admin_set_password_en, Res.string.pos_admin_set_password_ar)
                                            },
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { controller.prepare(LocalAdministrationAction.ACTIVATE_ACCOUNT, view, token) },
                                        enabled = state.canPrepare && !detail.account.enabled && !detail.account.credentialPresent &&
                                            detail.account.actorId != controller.operatorId && detail.account.activeSessionCount == 0,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_admin_activate_account_en, Res.string.pos_admin_activate_account_ar))
                                    }
                                    OutlinedButton(
                                        onClick = { controller.prepare(LocalAdministrationAction.REACTIVATE_ACCOUNT, view, token) },
                                        enabled = state.canPrepare && !detail.account.enabled && detail.account.credentialPresent &&
                                            detail.account.actorId != controller.operatorId && detail.account.activeSessionCount == 0,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_admin_reactivate_account_en, Res.string.pos_admin_reactivate_account_ar))
                                    }
                                    OutlinedButton(
                                        onClick = { controller.prepare(LocalAdministrationAction.DISABLE_ACCOUNT, view, token) },
                                        enabled = state.canPrepare && detail.account.enabled,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_admin_disable_account_en, Res.string.pos_admin_disable_account_ar))
                                    }
                                }
                                if (area == AppArea.PEOPLE && onEmployeePolicyRequest != null) {
                                    HorizontalDivider(color = Outline)
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_admin_advanced_company_head_policy_review_en, Res.string.pos_admin_advanced_company_head_policy_review_ar),
                                        glyph = Glyph.SHIELD,
                                        onClick = {
                                            controller.employeePolicyTarget(view, token)?.let { target ->
                                                runtime.lock(token) // Retire private presentation before handing over only selection DATA.
                                                onEmployeePolicyRequest(target)
                                            }
                                        },
                                        enabled = state.canPrepare && !state.passwordEntryOpen,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        item {
                            PosCard {
                                CardHeading(
                                    title = posText(Res.string.pos_admin_activated_policy_read_only_en, Res.string.pos_admin_activated_policy_read_only_ar),
                                    subtitle = posText(Res.string.pos_admin_revision_grants_en, Res.string.pos_admin_revision_grants_ar, detail.policy.revision.value, grants.size, BilingualRtlFormatting.isolateCode(detail.policy.revision.value.toString()), BilingualRtlFormatting.isolateCode(grants.size.toString())),
                                )
                                ExpandableDetailsSection(
                                    title = posText(Res.string.pos_admin_policy_identifiers_configuration_en, Res.string.pos_admin_policy_identifiers_configuration_ar),
                                    initiallyExpanded = false,
                                ) {
                                    ScopeDetails(detail.policy.scope)
                                    ReviewField(posText(Res.string.pos_admin_policy_employee_id_en, Res.string.pos_admin_policy_employee_id_ar), detail.policy.actorId.value)
                                    ReviewField(posText(Res.string.pos_admin_activated_policy_revision_en, Res.string.pos_admin_activated_policy_revision_ar), detail.policy.revision.value.toString())
                                    ReviewField(posText(Res.string.pos_admin_complete_grant_count_en, Res.string.pos_admin_complete_grant_count_ar), grants.size.toString())
                                    PolicyConfigurationDetails(detail.policy, detail.tokenPolicy)
                                }
                                AdministrationCheck(
                                    posText(Res.string.pos_admin_show_every_activated_grant_and_its_e_en, Res.string.pos_admin_show_every_activated_grant_and_its_e_ar),
                                    showGrants,
                                    enabled = !state.working,
                                ) { showGrants = it }
                                if (showGrants && grants.isEmpty()) {
                                    Notice(posText(Res.string.pos_admin_no_activated_grants_en, Res.string.pos_admin_no_activated_grants_ar))
                                }
                            }
                        }

                        if (showGrants) {
                            itemsIndexed(
                                grants,
                                key = { index, _ -> "grant/$index" },
                                contentType = { _, _ -> "grant" },
                            ) { index, grant ->
                                GrantDetails(index, grant)
                            }
                        }

                        item {
                            PosCard {
                                CardHeading(
                                    title = posText(Res.string.pos_admin_retained_sessions_en, Res.string.pos_admin_retained_sessions_ar),
                                    subtitle = posText(Res.string.pos_admin_active_is_a_retained_registry_status_en, Res.string.pos_admin_active_is_a_retained_registry_status_ar),
                                )
                                if (detail.retainedSessions.isEmpty()) {
                                    Text(
                                        posText(Res.string.pos_admin_no_sessions_retained_in_this_account_en, Res.string.pos_admin_no_sessions_retained_in_this_account_ar),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                }
                            }
                        }
                        items(
                            detail.retainedSessions,
                            key = { "session/${it.sessionId.value}" },
                            contentType = { "retained-session" },
                        ) { session ->
                            RetainedSession(session, view, state, controller, token)
                        }

                        item {
                            ExpandableDetailsSection(
                                title = posText(Res.string.pos_admin_directory_scope_snapshot_metadata_en, Res.string.pos_admin_directory_scope_snapshot_metadata_ar),
                                subtitle = posText(Res.string.pos_admin_organization_company_branch_scope_sn_en, Res.string.pos_admin_organization_company_branch_scope_sn_ar),
                                initiallyExpanded = false,
                            ) {
                                ScopeDetails(view.scope)
                                ReviewField(posText(Res.string.pos_admin_snapshot_identity_en, Res.string.pos_admin_snapshot_identity_ar), view.snapshot.value)
                                Text(
                                    posText(Res.string.pos_admin_one_bounded_page_is_shown_advancing_en, Res.string.pos_admin_one_bounded_page_is_shown_advancing_ar),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                            }
                        }
                    }
                }

                // --- DEDICATED ROLE TEMPLATES TAB ---
                if (directory == LocalAdministrationDirectory.ACCOUNTS && controller.roleTemplatesConfigured && route == AppRoute.RoleTemplates) {
                    item(key = "staff-roles") {
                        LocalRoleTemplatesSection(controller, state, token)
                    }
                }

                if (showStaffSection && controller.employeeCreationConfigured && !creationHasActiveWork) {
                    item(key = "employee-creation-recovery-idle") {
                        ExpandableDetailsSection(
                            title = posText(Res.string.pos_admin_employee_creation_recovery_en, Res.string.pos_admin_employee_creation_recovery_ar),
                            subtitle = posText(Res.string.pos_admin_no_saved_employee_creation_request_i_en, Res.string.pos_admin_no_saved_employee_creation_request_i_ar),
                            initiallyExpanded = false,
                        ) {
                            LocalEmployeeCreationRecoveryCard(controller, state, token)
                        }
                    }
                }

                // --- PROGRESSIVE DISCLOSURE: PENDING REQUEST & ADVANCED LOOKUP BY ID ---
                if (expandPending || showIdlePending) {
                    item(key = "admin-pending-panel") {
                        ExpandableDetailsSection(
                            title = posText(Res.string.pos_admin_pending_administration_requests_en, Res.string.pos_admin_pending_administration_requests_ar),
                            subtitle = if (expandPending) {
                                posText(Res.string.pos_admin_active_or_unresolved_request_require_en, Res.string.pos_admin_active_or_unresolved_request_require_ar)
                            } else {
                                posText(Res.string.pos_admin_no_pending_request_inspect_or_recove_en, Res.string.pos_admin_no_pending_request_inspect_or_recove_ar)
                            },
                            initiallyExpanded = true,
                        ) {
                            AdministrationPendingContent(state, controller, token)
                        }
                    }
                }

                if (forceIdLookupOpen || showIdleIdLookup) {
                    item(key = "admin-id-lookup-panel") {
                        ExpandableDetailsSection(
                            title = posText(Res.string.pos_admin_find_by_reference_en, Res.string.pos_admin_find_by_reference_ar),
                            subtitle = posText(Res.string.pos_admin_look_up_a_specific_employee_or_devic_en, Res.string.pos_admin_look_up_a_specific_employee_or_devic_ar),
                            initiallyExpanded = true,
                        ) {
                            if (view != null && !detailOpen && !state.passwordEntryOpen && !state.creationOwnsInput) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    view.accounts.forEach { account ->
                                        PosChip(
                                            selected = false, enabled = !state.working,
                                            label = account.login.value,
                                            onClick = { controller.select(account.actorId, view, token) },
                                        )
                                    }
                                    view.devices.forEach { device ->
                                        PosChip(
                                            selected = false, enabled = !state.working,
                                            label = posText(Res.string.pos_admin_device_en, Res.string.pos_admin_device_ar) +
                                                " · " + device.deviceId.value.takeLast(8),
                                            onClick = { controller.select(device.deviceId, view, token) },
                                        )
                                    }
                                }
                            }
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
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_admin_open_exact_target_en, Res.string.pos_admin_open_exact_target_ar),
                                    glyph = Glyph.SEARCH,
                                    onClick = { controller.selectExactTarget(token) },
                                    enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput && state.targetInput.isNotEmpty(),
                                )
                                OutlinedButton(
                                    onClick = { controller.refresh(token, firstPage = true) },
                                    enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_admin_directory_first_page_en, Res.string.pos_admin_directory_first_page_ar))
                                }
                                if (view?.next != null) {
                                    OutlinedButton(
                                        onClick = { controller.refresh(token, nextPage = true) },
                                        enabled = !state.working && !state.passwordEntryOpen && !state.creationOwnsInput,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_admin_next_page_in_this_snapshot_en, Res.string.pos_admin_next_page_in_this_snapshot_ar))
                                    }
                                }
                            }
                            if (view != null && detail == null) {
                                HorizontalDivider(color = Outline)
                                ScopeDetails(view.scope)
                                ReviewField(posText(Res.string.pos_admin_snapshot_identity_en, Res.string.pos_admin_snapshot_identity_ar), view.snapshot.value)
                            }
                        }
                    }
                }

                if (!expandPending || !forceIdLookupOpen) {
                    item(key = "admin-idle-utility-links") {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (!forceIdLookupOpen) {
                                TextButton(
                                    onClick = { showIdleIdLookup = !showIdleIdLookup },
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    PosIcon(
                                        if (showIdleIdLookup) Glyph.CHEVRON_DOWN else Glyph.SEARCH,
                                        tint = Muted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        " " + posText(Res.string.pos_admin_find_by_reference_en, Res.string.pos_admin_find_by_reference_ar),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Muted,
                                    )
                                }
                            }
                            if (!expandPending) {
                                TextButton(
                                    onClick = { showIdlePending = !showIdlePending },
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    PosIcon(
                                        if (showIdlePending) Glyph.CHEVRON_DOWN else Glyph.INFO,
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
    if (state.passwordEntryOpen && state.canSubmit) {
        state.original?.let { original ->
            AdministrationPassword(
                original,
                dismiss = { controller.closePasswordEntry(token) },
                submit = { controller.submit(token, it) },
            )
        }
    }
    LocalEmployeeCreationPassword(controller, state, token)
    if (discardCreation) DiscardFormDialog(
        onConfirm = { discardCreation = false; controller.discardCreationInputs(token) },
        onDismiss = { discardCreation = false },
    )
}
