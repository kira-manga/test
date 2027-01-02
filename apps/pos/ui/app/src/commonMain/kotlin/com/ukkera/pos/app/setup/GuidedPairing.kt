package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.OnMint
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PrimaryEmerald
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage as Stage
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosInfoDetailsButton
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosTechnicalDetailEntry
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.sanitizeDisplayTitle
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.delay
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

internal const val MAX_BUSY_ADMISSION_LOOKUPS: Int = 6
private const val BUSY_ADMISSION_LOOKUP_DELAY_MILLIS: Long = 450L

/** Foreground intent only. Locking, disposal or resetting the journey drops all automatic steps. */
internal class PairingJourney {
    var master = false
    var invite by mutableStateOf<LocalLanPairingInviteV1?>(null)
    var input by mutableStateOf<LocalSetupFreshDeviceTargetInput?>(null)
    var action by mutableStateOf<DomainId?>(null)
    val inAdmission get() = action != null
    var approved = false
    var applied = false
    var observed by mutableStateOf(false)
    var stalled by mutableStateOf(false)
    var busyAdmissionLookups by mutableIntStateOf(0)
        private set
    /** Sticky 6-digit confirmation code retained across transient in-flight work frames so the badge never flickers. */
    var lastKnownMatchCode by mutableStateOf<String?>(null)
    private val dispatched = mutableSetOf<Pair<String, DomainId?>>()

    fun openMaster() {
        reset()
        master = true
    }

    fun reset() {
        dispatched.clear()
        master = false
        input = null
        invite = null
        action = null
        approved = false
        applied = false
        observed = false
        stalled = false
        busyAdmissionLookups = 0
        lastKnownMatchCode = null
    }

    internal fun canRetryBusyAdmissionLookup(view: LocalSetupView): Boolean {
        val review = view.deviceAdmission ?: return false
        return !view.locked &&
            view.problem == null &&
            view.phase == LocalSetupPhase.DEVICE_ADMISSION &&
            approved &&
            !applied &&
            review.originalActionId == action &&
            review.stage == LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED &&
            review.outcome == LocalSetupDeviceAdmissionOutcome.BUSY &&
            busyAdmissionLookups < MAX_BUSY_ADMISSION_LOOKUPS
    }

    private fun once(name: String, id: DomainId?, send: () -> Unit) {
        if (dispatched.add(name to id)) send()
    }

    suspend fun advance(
        controller: LocalSetupController,
        view: LocalSetupView,
        busyLookupDelayMillis: Long = BUSY_ADMISSION_LOOKUP_DELAY_MILLIS,
    ) {
        val lan = view.lan
        if (view.phase == LocalSetupPhase.DEVICE_ADMISSION) {
            val review = view.deviceAdmission ?: return
            if (review.originalActionId != action || !approved) return
            when (review.stage) {
                LocalSetupDeviceAdmissionStage.APPROVED -> once("admit", action) {
                    controller.admitApprovedDevice(review.reviewId)
                }
                // Read-only original outcome lookup only (never redispatch admitApprovedDevice).
                // When LAN Host is already listening, Room's admission invalidation triggers
                // RpcHostTrustReadWork on the same service slot immediately after commit.
                LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED -> if (canRetryBusyAdmissionLookup(view)) {
                    if (busyLookupDelayMillis > 0L) delay(busyLookupDelayMillis)
                    if (controller.state.value == view && canRetryBusyAdmissionLookup(view)) {
                        busyAdmissionLookups += 1
                        controller.lookupDeviceAdmission(review.reviewId)
                    }
                }
                LocalSetupDeviceAdmissionStage.APPLIED -> once("close", action) {
                    applied = true
                    controller.closeDeviceAdmissions()
                }
                else -> Unit
            }
            return
        }
        if (view.phase == LocalSetupPhase.INSTALLATION_RETAINED && applied) {
            once("reopen", action, controller::openFreshDevicePairing)
            return
        }
        if (lan.discoveryActive && input != null) {
            val candidate = lan.discoveredMasters.firstOrNull { it.matchesOriginalMaster } ?: return
            once("connect", null) { controller.connectDiscoveredLanClient(candidate.candidateId) }
            return
        }
        val selected = view.freshDevicePairing ?: return
        val courier = selected.lanCourier
        if (selected.readmission != null || courier.statusCaution) return
        val id = selected.reviewId
        if (master && selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER) {
            if (selected.stage == Stage.MASTER_IDENTITY_IMPORT && !courier.active) {
                if (invite != null) return // Lost courier. Never reuse an old QR or retry an interrupted action.
                if (lan.status != LocalSetupLanStatus.LISTENING) {
                    if (!lan.hostAvailable) { stalled = true; return }
                    val existingNet = lan.privateNetwork()
                    if (existingNet != null) {
                        once("host", id) { controller.startLanHost(existingNet.hostInput()) }
                    } else if (!observed) {
                        observed = true
                        controller.refreshLanNetworks()
                    } else {
                        stalled = true
                    }
                    return
                }
                val address = lan.endpoint?.address
                if (address == null || !address.isPrivateStoreAddress()) { stalled = true; return }
                once("courier", id) { controller.startLanPairingCourier(address) }
                return
            }
            if (!courier.active && selected.stage == Stage.RETAINED_ADMISSION_HANDOFF && !inAdmission &&
                selected.blockedRequestId == null) {
                once("new", id, controller::beginFreshDevicePairing)
                return
            }
            val current = courier.invite ?: return
            if (invite == null && selected.stage == Stage.MASTER_IDENTITY_IMPORT) invite = current
            if (invite != current) return
            when (selected.stage) {
                Stage.MASTER_IDENTITY_IMPORT -> if (courier.identityReceivedOnLan) once("receive", id) {
                    controller.receiveFreshDeviceIdentityFromLan(id)
                }
                Stage.MASTER_IDENTITY_REVIEW -> if (courier.identityReceivedOnLan) once("prepare", id) {
                    controller.prepareFreshDeviceChallenge(id)
                }
                Stage.MASTER_CHALLENGE_READY -> when {
                    !courier.challengePublishedOnLan -> once("publish", id) { controller.publishFreshDeviceChallengeToLan(id) }
                    courier.possessionReceivedOnLan -> once("proof", id) { controller.receiveFreshDevicePossessionFromLan(id) }
                }
                Stage.MASTER_POSSESSION_REVIEW -> if (courier.possessionReceivedOnLan) once("verify", id) {
                    controller.proveFreshDeviceTarget(id)
                }
                Stage.TARGET_PROVED -> once("handoff", id) {
                    action = selected.challenge?.originalActionId ?: return@once
                    controller.handoffFreshDeviceAdmission(id)
                }
                Stage.RETAINED_ADMISSION_HANDOFF -> if (applied && action == selected.challenge?.originalActionId &&
                    !courier.approvedMasterPublishedOnLan) once("approval", action) {
                    controller.publishApprovedPairingMasterToLan(id)
                }
                else -> Unit
            }
            return
        }
        val target = input ?: return
        if (courier.invite != invite || selected.role != LocalSetupFreshDevicePairingRole.FRESH_TARGET ||
            selected.responseCycle != 0 || selected.stage != Stage.TARGET_INPUT &&
            selected.targetInput?.matches(target) != true) return
        val exported = selected.document?.takeIf { it.outcome == LocalSetupPairingDocumentOutcome.EXPORTED }?.kind
        when (selected.stage) {
            Stage.TARGET_INPUT -> once("review", id) { controller.reviewFreshDeviceTarget(target) }
            Stage.TARGET_INPUT_REVIEW -> once("prepare", id) { controller.prepareFreshDeviceTarget(id) }
            Stage.TARGET_KEY_READY -> once("identity", id) { controller.acquireFreshDeviceSdkIdentity(id) }
            Stage.SDK_IDENTITY_READY -> if (exported == LocalSetupPairingDocumentKind.SDK_IDENTITY) {
                poll(controller, view) { controller.fetchFreshDeviceChallengeFromLan(id) }
            } else once("send", id) { controller.sendFreshDeviceIdentityOverLan(id) }
            Stage.TARGET_CHALLENGE_REVIEW -> once("respond", id) { controller.respondFreshDeviceChallenge(id) }
            Stage.TARGET_POSSESSION_READY -> if (exported == LocalSetupPairingDocumentKind.POSSESSION) {
                poll(controller, view) { controller.fetchApprovedPairingMasterFromLan(id) }
            } else once("send proof", id) { controller.sendFreshDevicePossessionOverLan(id) }
            Stage.TARGET_MASTER_REVIEW -> once("retain", id) { controller.verifyApprovedPairingMaster(id) }
            Stage.TARGET_MASTER_VERIFIED -> if (lan.clientAvailable && selected.verifiedMaster != null) {
                val activeInvite = invite ?: courier.invite
                val directRpcPort = activeInvite?.masterRpcPort ?: 0
                val directNet = activeInvite
                    ?.takeIf { directRpcPort in 1..65535 && LocalLanPairingInviteV1.isAllowedLanInviteHost(it.hostAddress) }
                    ?.let { lan.privateNetworkForHost(it.hostAddress) }
                val existingNet = directNet ?: lan.privateNetwork()
                if (existingNet != null) {
                    if (directNet != null) {
                        val endpointInvite = requireNotNull(activeInvite)
                        // Connect directly over mTLS to the Master's known LAN RPC endpoint on the
                        // matching subnet (full certificate pinning & cryptographic verification,
                        // eliminating 15-25s Android/Huawei mDNS discovery stalls).
                        once("connect_direct", id) {
                            controller.connectLanClient(
                                directNet.newClientInput(),
                                LocalSetupLanEndpoint(endpointInvite.hostAddress, directRpcPort),
                            )
                        }
                    } else {
                        once("discover", id) { controller.startLanDiscovery(existingNet.newClientInput()) }
                    }
                } else if (!observed) {
                    observed = true
                    controller.refreshLanNetworks()
                } else {
                    stalled = true
                }
            }
            else -> Unit
        }
    }

    // Only read-only network fetches may repeat. The Master courier server long-polls up to 6s
    // and wakes up in <5ms on publish, so a tight 50ms client cadence delivers instant transitions.
    private suspend fun poll(controller: LocalSetupController, expected: LocalSetupView, fetch: () -> Unit) {
        var waitMs = 50L
        while (controller.state.value == expected) {
            delay(waitMs)
            if (controller.state.value != expected) return
            fetch()
            waitMs = (waitMs + 100L).coerceAtMost(500L)
        }
    }
}

@Composable
internal fun GuidedPairing(controller: LocalSetupController, view: LocalSetupView, journey: PairingJourney,
    language: AppLanguage, change: (AppLanguage) -> Unit, modifier: Modifier, back: (() -> Unit)?,
    permission: Boolean, requestPermission: (() -> Unit)?,
    openRegister: (() -> Unit)?) {
    val selected = view.freshDevicePairing
    val courier = selected?.lanCourier
    val idle = view.work == null
    val connected = view.lan.status == LocalSetupLanStatus.CONNECTED && view.lan.authenticationAvailable
    val published = (journey.applied || journey.approved) && courier?.approvedMasterPublishedOnLan == true
    val expired = journey.master && journey.invite != null && courier != null && courier.invite != journey.invite
    val admissionBusyRetry = journey.canRetryBusyAdmissionLookup(view)
    val admissionInProgress = !idle && !view.locked && view.problem == null &&
        view.phase == LocalSetupPhase.DEVICE_ADMISSION && journey.approved &&
        view.deviceAdmission?.originalActionId == journey.action &&
        view.deviceAdmission?.stage in setOf(
            LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED,
            LocalSetupDeviceAdmissionStage.APPROVED,
            LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
        )
    val admissionNeedsRecovery = idle && !admissionBusyRetry && !admissionInProgress && view.deviceAdmission?.stage in setOf(
        LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED,
        LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
        LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE,
        LocalSetupDeviceAdmissionStage.TARGET_NOT_READY,
        LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT,
    )
    // Never flash "Continue an earlier pairing" while an active pairing step is in flight (`!idle`);
    // transient *_UNRESOLVED stages are normal while prepare/respond/verify/approve work executes.
    val needsRecovery = idle && (admissionNeedsRecovery || selected != null && (selected.readmission != null || selected.retirement != null ||
        selected.stage in setOf(Stage.ORIGINAL_UNAVAILABLE, Stage.TARGET_PREPARATION_UNRESOLVED,
            Stage.SDK_ACQUISITION_UNRESOLVED, Stage.TARGET_RESPONSE_UNRESOLVED, Stage.MASTER_PREPARATION_UNRESOLVED,
            Stage.MASTER_PROOF_UNRESOLVED, Stage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED,
            Stage.TARGET_CONTINUATION_UNRESOLVED, Stage.TARGET_MASTER_UNRESOLVED) ||
        !journey.master && journey.input == null && selected.stage != Stage.TARGET_INPUT ||
        journey.master && !selected.lanCourier.active && selected.stage != Stage.MASTER_IDENTITY_IMPORT &&
            (selected.stage != Stage.RETAINED_ADMISSION_HANDOFF || selected.blockedRequestId != null || journey.applied)))
    val ready = !expired && !needsRecovery && permission && idle && view.problem == null && !view.locked
    LaunchedEffect(controller, journey.master, needsRecovery, view.problem, selected?.stage, view.lan.status) {
        if (!journey.master && selected != null && view.lan.status == LocalSetupLanStatus.NOT_ATTACHED &&
            (needsRecovery || view.problem != null)
        ) {
            controller.refreshExistingLocalRoleState()
        }
    }
    LaunchedEffect(controller, view, permission, journey.input, expired, connected) {
        if (ready && !connected && !published && controller.state.value == view) journey.advance(controller, view)
    }
    LaunchedEffect(controller, view, journey.observed, ready) {
        if (ready && journey.observed && !published && !connected &&
            view.lan.status == LocalSetupLanStatus.NOT_ATTACHED &&
            selected?.stage in setOf(Stage.MASTER_IDENTITY_IMPORT, Stage.TARGET_MASTER_VERIFIED)) {
            delay(2500)
            if (controller.state.value == view) journey.advance(controller, view)
        }
    }
    var showRegisterAccount by remember(controller, connected) { mutableStateOf(false) }
    var showActiveRoleResetConfirm by remember(controller) { mutableStateOf<Pair<Boolean, Boolean>?>(null) } // (isMasterData, openClientAfter)
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            showActiveRoleResetConfirm?.let { (isMasterData, openClientAfter) ->
                AlertDialog(
                    onDismissRequest = { showActiveRoleResetConfirm = null },
                    title = { Text(posText(Res.string.pos_setup_reset_role_confirm_title_en, Res.string.pos_setup_reset_role_confirm_title_ar)) },
                    text = {
                        Text(
                            if (isMasterData) {
                                posText(Res.string.pos_setup_reset_role_confirm_body_master_en, Res.string.pos_setup_reset_role_confirm_body_master_ar)
                            } else {
                                posText(Res.string.pos_setup_reset_role_confirm_body_client_en, Res.string.pos_setup_reset_role_confirm_body_client_ar)
                            },
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showActiveRoleResetConfirm = null
                            journey.reset()
                            controller.resetLocalDeviceRole(allowActiveReset = true, openClientAfter = openClientAfter)
                        }) {
                            Text(posText(Res.string.pos_setup_reset_role_confirm_action_en, Res.string.pos_setup_reset_role_confirm_action_ar))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showActiveRoleResetConfirm = null }) {
                            Text(posText(Res.string.pos_setup_reset_role_cancel_en, Res.string.pos_setup_reset_role_cancel_ar))
                        }
                    },
                )
            }
            Surface(modifier.fillMaxSize().testTag(PosTestTags.PAIRING_SCREEN), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    val canCloseIdlePairing = idle && selected?.stage in setOf(Stage.MASTER_IDENTITY_IMPORT, Stage.TARGET_INPUT) &&
                        selected?.readmission == null && selected?.retirement == null
                    val guidedBack: (() -> Unit)? = when {
                        connected && showRegisterAccount -> ({ showRegisterAccount = false })
                        idle && (published || canCloseIdlePairing) &&
                            view.lan.role != LocalSetupLanRole.CLIENT &&
                            view.freshDevicePairing != null -> ({
                                journey.reset()
                                controller.closeFreshDevicePairing()
                            })
                        else -> back
                    }
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = change,
                        back = guidedBack,
                        title = if (journey.master) {
                            posText(Res.string.pos_setup_add_device_lan_en, Res.string.pos_setup_add_device_lan_ar)
                        } else {
                            posText(Res.string.pos_setup_register_device_en, Res.string.pos_setup_register_device_ar)
                        },
                        lockOnBack = guidedBack === back,
                    )
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val wide = maxWidth >= 840.dp
                        Column(Modifier.widthIn(max = if (wide && journey.master) 760.dp else 560.dp)
                            .fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            LocalSetupCompositionNotice(controller)
                            val showSoloModeRefusalBanner =
                                (view.clientRegistrationStatus == LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE &&
                                    !(connected && showRegisterAccount)) ||
                                (journey.master && view.branchOperatingMode == LocalBranchOperatingMode.SOLO)
                            if (showSoloModeRefusalBanner) {
                                Notice(
                                    text = posText(
                                        Res.string.pos_w18_onb_solo_refusal_body_en,
                                        Res.string.pos_w18_onb_solo_refusal_body_ar,
                                    ),
                                    caution = true,
                                    code = "POS-PAIR-010",
                                    screen = "guided.pairing",
                                )
                            }
                            val invite = journey.invite ?: courier?.invite
                            val approval = view.deviceAdmission
                            val liveMatchCode = courier?.matchCode
                            LaunchedEffect(liveMatchCode) {
                                if (!liveMatchCode.isNullOrBlank()) {
                                    journey.lastKnownMatchCode = liveMatchCode
                                }
                            }
                            val matchCode = liveMatchCode ?: journey.lastKnownMatchCode
                            when {
                                connected && showRegisterAccount -> ClientEmployeeRegisterCard(
                                    controller = controller,
                                    view = view,
                                    enabled = idle,
                                    onOpenSignIn = openRegister,
                                    onClose = { showRegisterAccount = false },
                                )
                                connected -> PosCard {
                                    SectionHeading(posText(Res.string.pos_setup_connected_en, Res.string.pos_setup_connected_ar))
                                    openRegister?.let {
                                        PosPrimaryButton(
                                            posText(Res.string.pos_setup_sign_in_as_employee_en, Res.string.pos_setup_sign_in_as_employee_ar),
                                            it,
                                            Modifier.fillMaxWidth(),
                                            idle,
                                        )
                                    }
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_setup_register_account_en, Res.string.pos_setup_register_account_ar),
                                        onClick = { showRegisterAccount = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = idle,
                                    )
                                    TextButton(
                                        onClick = { showActiveRoleResetConfirm = false to false },
                                        enabled = idle,
                                        modifier = Modifier.fillMaxWidth().touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_setup_reset_device_switch_role_en, Res.string.pos_setup_reset_device_switch_role_ar))
                                    }
                                }
                                published -> PosCard {
                                    SectionHeading(posText(Res.string.pos_setup_device_approved_en, Res.string.pos_setup_device_approved_ar),
                                        posText(Res.string.pos_setup_wait_for_the_new_device_to_connect_b_en, Res.string.pos_setup_wait_for_the_new_device_to_connect_b_ar))
                                    SetupAction(posText(Res.string.pos_setup_done_en, Res.string.pos_setup_done_ar), idle) {
                                        journey.reset()
                                        controller.closeFreshDevicePairing()
                                    }
                                }
                                expired || needsRecovery -> PosCard {
                                    val blockedByIncompleteMaster = !journey.master &&
                                        view.existingLocalRoleState == LocalSetupExistingRoleState.INCOMPLETE_MASTER
                                    val blockedByActiveMaster = !journey.master &&
                                        view.existingLocalRoleState == LocalSetupExistingRoleState.ACTIVE_MASTER
                                    when {
                                        blockedByIncompleteMaster -> {
                                            SectionHeading(
                                                posText(Res.string.pos_setup_incomplete_master_blocking_title_en, Res.string.pos_setup_incomplete_master_blocking_title_ar),
                                                posText(Res.string.pos_setup_incomplete_master_blocking_body_en, Res.string.pos_setup_incomplete_master_blocking_body_ar),
                                            )
                                            PosPrimaryButton(
                                                text = posText(Res.string.pos_setup_reset_incomplete_and_pair_en, Res.string.pos_setup_reset_incomplete_and_pair_ar),
                                                onClick = {
                                                    journey.reset()
                                                    controller.resetLocalDeviceRole(allowActiveReset = false, openClientAfter = true)
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                enabled = idle,
                                            )
                                        }
                                        blockedByActiveMaster -> {
                                            SectionHeading(
                                                posText(Res.string.pos_setup_active_master_blocking_title_en, Res.string.pos_setup_active_master_blocking_title_ar),
                                                posText(Res.string.pos_setup_active_master_blocking_body_en, Res.string.pos_setup_active_master_blocking_body_ar),
                                            )
                                            PosPrimaryButton(
                                                text = posText(Res.string.pos_setup_reset_master_to_client_btn_en, Res.string.pos_setup_reset_master_to_client_btn_ar),
                                                onClick = { showActiveRoleResetConfirm = true to true },
                                                modifier = Modifier.fillMaxWidth(),
                                                enabled = idle,
                                            )
                                        }
                                        else -> {
                                            SectionHeading(if (expired) posText(Res.string.pos_setup_session_expired_title_en, Res.string.pos_setup_session_expired_title_ar)
                                                else posText(Res.string.pos_setup_continue_an_earlier_pairing_en, Res.string.pos_setup_continue_an_earlier_pairing_ar))
                                            val canRetryUnlinkedClient = !journey.master &&
                                                view.lan.status == LocalSetupLanStatus.NOT_ATTACHED &&
                                                selected?.verifiedMaster == null &&
                                                view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED
                                            if (expired && selected.stage == Stage.MASTER_IDENTITY_IMPORT && !courier.active) {
                                                SetupAction(posText(Res.string.pos_setup_start_new_pairing_en, Res.string.pos_setup_start_new_pairing_ar), idle) { journey.openMaster() }
                                            } else {
                                                if (canRetryUnlinkedClient) {
                                                    PosPrimaryButton(
                                                        text = posText(Res.string.pos_setup_start_new_pairing_en, Res.string.pos_setup_start_new_pairing_ar),
                                                        onClick = {
                                                            journey.reset()
                                                            controller.resetUnlinkedFreshDeviceTarget()
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        enabled = idle,
                                                    )
                                                }
                                            }
                                            if (canCloseIdlePairing) {
                                                SetupAction(posText(Res.string.pos_setup_back_to_store_ready_en, Res.string.pos_setup_back_to_store_ready_ar), idle) {
                                                    journey.reset()
                                                    controller.closeFreshDevicePairing()
                                                }
                                            }
                                        }
                                    }
                                }
                                !permission && requestPermission != null ->
                                    SetupAction(posText(Res.string.pos_setup_allow_local_network_access_en, Res.string.pos_setup_allow_local_network_access_ar), idle, requestPermission)
                                selected?.stage == Stage.TARGET_INPUT && journey.input == null ->
                                    RegisterDeviceDiscoveryCard(controller, view, journey, idle && permission)
                                journey.master && invite != null -> {
                                    PosCard {
                                        val approvalVisibleStages = setOf(
                                            LocalSetupDeviceAdmissionStage.HEAD_REVIEW,
                                            LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED,
                                            LocalSetupDeviceAdmissionStage.APPROVED,
                                            LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
                                        )
                                        if (approval != null &&
                                            approval.stage in approvalVisibleStages &&
                                            approval.originalActionId == journey.action
                                        ) {
                                            val computedHeadMatchCode = approval.challengeDigest
                                                ?.takeIf { it.isNotBlank() }
                                                ?.let { digest ->
                                                    computePairingMatchCodeV1(
                                                        scope = invite.scope,
                                                        sessionTag = invite.pairingToken,
                                                        deviceId = approval.deviceId,
                                                        materialDigestHex = digest,
                                                    )
                                                }
                                            val acceptingNow = journey.approved || approval.stage != LocalSetupDeviceAdmissionStage.HEAD_REVIEW
                                            DeviceApproval(
                                                review = approval,
                                                matchCode = computedHeadMatchCode ?: matchCode ?: invite.shortVerificationCode,
                                                deviceName = courier?.incomingDeviceName,
                                                useOneClickCustody = view.quickOwnerCustodyAvailable,
                                                enabled = ready && !acceptingNow,
                                                approvingInProgress = acceptingNow,
                                                onOneClickAccept = {
                                                    journey.approved = true
                                                    controller.approveDeviceAdmissionWithCustody(approval.reviewId)
                                                },
                                                onLegacyApprove = { secret ->
                                                    journey.approved = true
                                                    controller.approveDeviceAdmission(approval.reviewId, secret)
                                                },
                                                onReject = {
                                                    journey.reset()
                                                    controller.closeDeviceAdmissions()
                                                },
                                            )
                                        } else {
                                            GuidedPairingInviteCard(
                                                identityReceivedOnLan = courier?.identityReceivedOnLan,
                                                matchCode = matchCode,
                                                manualHostPortHint = courier?.manualHostPortHint,
                                            )
                                            if (canCloseIdlePairing) {
                                                SetupAction(posText(Res.string.pos_setup_cancel_back_en, Res.string.pos_setup_cancel_back_ar), idle) {
                                                    journey.reset()
                                                    controller.closeFreshDevicePairing()
                                                }
                                            }
                                        }
                                    }
                                }
                                else -> PosCard {
                                    SectionHeading(when {
                                        journey.master -> posText(Res.string.pos_setup_preparing_lan_pairing_en, Res.string.pos_setup_preparing_lan_pairing_ar)
                                        selected?.stage == Stage.TARGET_POSSESSION_READY ->
                                            posText(Res.string.pos_setup_waiting_for_store_approval_en, Res.string.pos_setup_waiting_for_store_approval_ar)
                                        else -> posText(Res.string.pos_setup_connecting_to_store_en, Res.string.pos_setup_connecting_to_store_ar)
                                    })
                                    if (!journey.master && matchCode != null) {
                                        SixDigitConfirmationBadge(
                                            code = matchCode,
                                            subtitle = posText(Res.string.pos_setup_confirm_6digit_client_sub_en, Res.string.pos_setup_confirm_6digit_client_sub_ar),
                                        )
                                    }
                                    selected?.identity?.target?.admission?.deviceId?.let { devId ->
                                        val fallbackDevice = posText(Res.string.pos_w18_stp_new_pos_device_en, Res.string.pos_w18_stp_new_pos_device_ar)
                                        val displayDevice = sanitizeDisplayTitle(journey.input?.deviceName.orEmpty(), fallbackDevice)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = displayDevice,
                                                style = MaterialTheme.typography.titleSmall,
                                                modifier = Modifier.weight(1f),
                                            )
                                            PosInfoDetailsButton(
                                                title = posText(Res.string.pos_w18_stp_device_details_title_en, Res.string.pos_w18_stp_device_details_title_ar),
                                                subtitle = posText(Res.string.pos_w18_stp_device_details_sub_en, Res.string.pos_w18_stp_device_details_sub_ar),
                                                entries = listOf(
                                                    PosTechnicalDetailEntry(
                                                        label = posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar),
                                                        value = devId.value,
                                                    ),
                                                ),
                                                closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                                copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                                copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                            )
                                        }
                                    }
                                    if (journey.master && view.lan.status == LocalSetupLanStatus.UNAVAILABLE) {
                                        Text(
                                            posText(Res.string.pos_setup_local_network_is_unavailable_in_this_en, Res.string.pos_setup_local_network_is_unavailable_in_this_ar),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    if (canCloseIdlePairing) {
                                        SetupAction(posText(Res.string.pos_setup_cancel_back_en, Res.string.pos_setup_cancel_back_ar), idle) {
                                            journey.reset()
                                            controller.closeFreshDevicePairing()
                                        }
                                    }
                                }
                            }
                            view.problem?.let { Notice(problemText(it), caution = true, code = "POS-PAIR-003", screen = "guided.pairing") }
                            view.nativeProblem?.takeIf { it != view.problem }?.let { Notice(problemText(it), caution = true, code = "POS-PAIR-002", screen = "guided.pairing") }
                            if (journey.stalled || courier?.statusCaution == true || view.lan.status == LocalSetupLanStatus.UNAVAILABLE) {
                                Notice(posText(Res.string.pos_setup_check_your_network_or_continue_in_ad_en, Res.string.pos_setup_check_your_network_or_continue_in_ad_ar), caution = true, code = "POS-PAIR-001", screen = "guided.pairing")
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_admin_retry_en, Res.string.pos_admin_retry_ar),
                                    onClick = { journey.reset(); controller.refreshLanNetworks() },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = idle,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SixDigitConfirmationBadge(code: String, subtitle: String) {
    Surface(
        color = Mint,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = posText(Res.string.pos_setup_confirm_6digit_code_title_en, Res.string.pos_setup_confirm_6digit_code_title_ar),
                style = MaterialTheme.typography.labelLarge,
                color = OnMint,
            )
            Text(
                text = code,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = PrimaryEmerald,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = OnMint,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RegisterDeviceDiscoveryCard(
    controller: LocalSetupController,
    view: LocalSetupView,
    journey: PairingJourney,
    enabled: Boolean,
) {
    var selectedBeacon by remember { mutableStateOf<LocalLanPairingBeaconV1?>(null) }
    val defaultDeviceName = posText(Res.string.pos_setup_default_device_name_en, Res.string.pos_setup_default_device_name_ar)
    var deviceName by remember(defaultDeviceName) { mutableStateOf(defaultDeviceName) }
    var showManualFallback by remember { mutableStateOf(false) }
    var manualIp by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("") }
    val profile = controller.compositionProfile

    DisposableEffect(controller) {
        controller.startLanPairingDiscovery()
        onDispose { controller.stopLanPairingDiscovery() }
    }

    val masters = view.discoveredLanMasters
    LaunchedEffect(masters) {
        if (selectedBeacon == null && masters.size == 1) {
            selectedBeacon = masters.first()
        }
    }

    PosCard {
        SectionHeading(
            title = posText(Res.string.pos_setup_register_device_en, Res.string.pos_setup_register_device_ar),
            subtitle = posText(Res.string.pos_setup_register_device_sub_en, Res.string.pos_setup_register_device_sub_ar),
        )
        if (masters.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.padding(4.dp), strokeWidth = 2.5.dp, color = PrimaryEmerald)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = posText(Res.string.pos_setup_searching_masters_en, Res.string.pos_setup_searching_masters_ar),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = posText(Res.string.pos_setup_no_masters_found_yet_en, Res.string.pos_setup_no_masters_found_yet_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
        } else {
            Text(
                text = posText(Res.string.pos_setup_available_masters_en, Res.string.pos_setup_available_masters_ar),
                style = MaterialTheme.typography.labelLarge,
                color = Muted,
            )
            masters.forEach { beacon ->
                val isSelected = selectedBeacon?.key == beacon.key
                Surface(
                    color = if (isSelected) Mint else CanvasBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(beacon.branchName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = businessTypeLabel(beacon.businessType),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        }
                        if (isSelected) {
                            StatusPill(posText(Res.string.pos_w12_b1_selected_en, Res.string.pos_w12_b1_selected_ar))
                        } else {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_setup_connect_to_store_en, Res.string.pos_setup_connect_to_store_ar),
                                onClick = { selectedBeacon = beacon },
                                enabled = enabled,
                            )
                        }
                    }
                }
            }
        }

        if (selectedBeacon != null) {
            Spacer(Modifier.height(4.dp))
            SetupInput(
                value = deviceName,
                change = { deviceName = it },
                label = posText(Res.string.pos_setup_device_name_en, Res.string.pos_setup_device_name_ar),
                enabled = enabled,
                maximum = 255,
                error = if (deviceName.isNotEmpty() && (deviceName.isBlank() || deviceName.trim().encodeToByteArray().size > 255))
                    posText(Res.string.pos_setup_enter_a_short_device_name_en, Res.string.pos_setup_enter_a_short_device_name_ar) else null,
            )
            val chosen = selectedBeacon!!
            val targetInput = remember(chosen, deviceName, profile) {
                if (profile == null || deviceName.isBlank()) null else runCatching {
                    LocalSetupFreshDeviceTargetInput(chosen.scope, emptySet(), profile.appId(chosen.scope).value, deviceName.trim())
                }.getOrNull()
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_request_pairing_btn_en, Res.string.pos_setup_request_pairing_btn_ar),
                onClick = {
                    val req = targetInput ?: return@PosPrimaryButton
                    journey.input = req
                    journey.invite = chosen.toCourierInvite()
                    controller.selectDiscoveredLanMaster(chosen)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled && targetInput != null,
            )
        }

        HorizontalDivider(color = Outline)
        TextButton(
            onClick = { showManualFallback = !showManualFallback },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().touchTarget(),
        ) {
            Text(
                text = posText(Res.string.pos_setup_cant_see_master_fallback_en, Res.string.pos_setup_cant_see_master_fallback_ar),
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
            )
        }
        if (showManualFallback) {
            SetupInput(
                value = manualIp,
                change = { manualIp = it.trim() },
                label = posText(Res.string.pos_setup_manual_master_ip_en, Res.string.pos_setup_manual_master_ip_ar),
                enabled = enabled,
                maximum = 64,
            )
            SetupInput(
                value = manualPort,
                change = { next -> if (next.length <= 5 && next.all { it.isDigit() }) manualPort = next },
                label = posText(Res.string.pos_setup_manual_master_port_en, Res.string.pos_setup_manual_master_port_ar),
                enabled = enabled,
                maximum = 5,
                keyboardType = KeyboardType.Number,
            )
            view.manualProbeStatus?.let { Notice(LocalAppLanguage.current.text(it), info = true) }
            val parsedPort = manualPort.toIntOrNull()
            PosSecondaryButton(
                text = posText(Res.string.pos_setup_find_master_btn_en, Res.string.pos_setup_find_master_btn_ar),
                onClick = {
                    if (parsedPort != null) controller.probeManualLanMaster(manualIp, parsedPort)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled && manualIp.isNotBlank() && parsedPort != null && parsedPort in 1..65535,
            )
        }
    }
}

@Composable
private fun DeviceApproval(
    review: LocalSetupDeviceAdmissionView,
    matchCode: String,
    deviceName: String?,
    useOneClickCustody: Boolean,
    enabled: Boolean,
    approvingInProgress: Boolean = false,
    onOneClickAccept: () -> Unit,
    onLegacyApprove: (CharArray) -> Unit,
    onReject: () -> Unit,
) {
    val fallbackLabel = posText(Res.string.pos_w18_stp_new_pos_device_en, Res.string.pos_w18_stp_new_pos_device_ar)
    val label = sanitizeDisplayTitle(deviceName.orEmpty(), fallbackLabel)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionHeading(
            posText(Res.string.pos_setup_approve_device_en, Res.string.pos_setup_approve_device_ar, label),
            modifier = Modifier.weight(1f),
        )
        PosInfoDetailsButton(
            title = posText(Res.string.pos_w18_stp_device_details_title_en, Res.string.pos_w18_stp_device_details_title_ar),
            subtitle = posText(Res.string.pos_w18_stp_device_details_sub_en, Res.string.pos_w18_stp_device_details_sub_ar),
            entries = listOf(
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar),
                    value = review.deviceId.value,
                ),
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar),
                    value = review.originalRequestId.value,
                ),
                PosTechnicalDetailEntry(
                    label = posText(Res.string.pos_setup_native_target_key_id_en, Res.string.pos_setup_native_target_key_id_ar),
                    value = review.keyId.value,
                ),
            ),
            closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
            copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
            copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
        )
    }
    SixDigitConfirmationBadge(
        code = matchCode,
        subtitle = posText(Res.string.pos_setup_confirm_6digit_master_sub_en, Res.string.pos_setup_confirm_6digit_master_sub_ar),
    )
    if (approvingInProgress) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp, color = PrimaryEmerald)
            Text(
                text = posText(Res.string.pos_setup_checking_device_en, Res.string.pos_setup_checking_device_ar),
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
            )
        }
    } else if (useOneClickCustody) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_accept_device_btn_en, Res.string.pos_setup_accept_device_btn_ar),
                onClick = onOneClickAccept,
                modifier = Modifier.weight(1f),
                enabled = enabled,
            )
            PosSecondaryButton(
                text = posText(Res.string.pos_setup_reject_btn_en, Res.string.pos_setup_reject_btn_ar),
                onClick = onReject,
                modifier = Modifier.weight(1f),
                enabled = enabled,
            )
        }
    } else {
        var login by remember(review.reviewId) { mutableStateOf("") }
        var password by remember(review.reviewId) { mutableStateOf("") }
        DisposableEffect(review.reviewId, enabled) {
            onDispose { password = "" }
        }
        SetupInput(login, { login = it }, posText(Res.string.pos_setup_company_head_login_en, Res.string.pos_setup_company_head_login_ar), enabled, 64,
            if (login.isNotEmpty() && login != review.headLogin) posText(Res.string.pos_setup_check_the_login_en, Res.string.pos_setup_check_the_login_ar) else null)
        SetupSecret(password, { password = it }, posText(Res.string.pos_admin_company_head_password_en, Res.string.pos_admin_company_head_password_ar),
            enabled, error = passwordError(password))
        PosPrimaryButton(posText(Res.string.pos_setup_approve_connect_en, Res.string.pos_setup_approve_connect_ar), {
            val owned = password.toCharArray()
            password = ""
            try { onLegacyApprove(owned) } finally { owned.fill('\u0000') }
        }, Modifier.fillMaxWidth(), enabled && login == review.headLogin && password.length in 12..256)
    }
}

@Composable
internal fun GuidedPairingInviteCard(
    identityReceivedOnLan: Boolean?,
    matchCode: String?,
    manualHostPortHint: String?,
) {
    StatusPill(if (identityReceivedOnLan == false)
        posText(Res.string.pos_setup_lan_ready_status_en, Res.string.pos_setup_lan_ready_status_ar)
    else posText(Res.string.pos_setup_checking_device_en, Res.string.pos_setup_checking_device_ar))
    SectionHeading(
        title = posText(Res.string.pos_setup_master_broadcasting_title_en, Res.string.pos_setup_master_broadcasting_title_ar),
        subtitle = posText(Res.string.pos_setup_master_broadcasting_sub_en, Res.string.pos_setup_master_broadcasting_sub_ar),
    )
    matchCode?.let { code ->
        SixDigitConfirmationBadge(
            code = code,
            subtitle = posText(Res.string.pos_setup_confirm_6digit_master_sub_en, Res.string.pos_setup_confirm_6digit_master_sub_ar),
        )
    }
    manualHostPortHint?.let { hint ->
        Text(
            text = posText(
                Res.string.pos_setup_manual_address_help_en,
                Res.string.pos_setup_manual_address_help_ar,
                BilingualRtlFormatting.isolateCode(hint),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
}
