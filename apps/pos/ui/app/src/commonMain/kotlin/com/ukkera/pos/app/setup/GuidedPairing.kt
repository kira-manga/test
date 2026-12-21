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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage as Stage
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.delay
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

internal const val MAX_BUSY_ADMISSION_LOOKUPS: Int = 6
private const val BUSY_ADMISSION_LOOKUP_DELAY_MILLIS: Long = 450L

/** Foreground intent only. Locking, disposal or choosing manual controls drops all automatic steps. */
internal class PairingJourney {
    var manual by mutableStateOf(false)
    var master = false
    var invite by mutableStateOf<LocalLanPairingInviteV1?>(null)
    var input by mutableStateOf<LocalSetupFreshDeviceTargetInput?>(null)
    var action by mutableStateOf<DomainId?>(null)
    val inAdmission get() = action != null
    var approved = false
    var applied = false
    var observed by mutableStateOf(false)
    var stalled by mutableStateOf(false)
    var busyAdmissionLookups by mutableStateOf(0)
        private set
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
        manual = false
        approved = false
        applied = false
        observed = false
        stalled = false
        busyAdmissionLookups = 0
    }

    internal fun canRetryBusyAdmissionLookup(view: LocalSetupView): Boolean {
        val review = view.deviceAdmission ?: return false
        return !manual &&
            !view.locked &&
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
                    if (!manual && controller.state.value == view && canRetryBusyAdmissionLookup(view)) {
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
                    if (!observed) {
                        observed = true
                        controller.refreshLanNetworks()
                    } else {
                        val network = lan.privateNetwork()
                        if (network == null) stalled = true
                        else once("host", id) { controller.startLanHost(network.hostInput()) }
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
                if (!observed) {
                    observed = true
                    controller.refreshLanNetworks()
                } else {
                    val network = lan.privateNetwork()
                    if (network == null) stalled = true
                    else once("discover", id) { controller.startLanDiscovery(network.newClientInput()) }
                }
            }
            else -> Unit
        }
    }

    // Only read-only network fetches may repeat. Pending replies can leave the published view unchanged.
    private suspend fun poll(controller: LocalSetupController, expected: LocalSetupView, fetch: () -> Unit) {
        while (!manual) {
            delay(1500)
            if (manual || controller.state.value != expected) return
            fetch()
        }
    }
}

@Composable
internal fun GuidedPairing(controller: LocalSetupController, view: LocalSetupView, journey: PairingJourney,
    language: AppLanguage, change: (AppLanguage) -> Unit, modifier: Modifier, back: (() -> Unit)?,
    permission: Boolean, requestPermission: (() -> Unit)?, scan: (((String) -> Unit) -> Unit)?,
    openRegister: (() -> Unit)?) {
    val selected = view.freshDevicePairing
    val courier = selected?.lanCourier
    val idle = view.work == null
    val connected = view.lan.status == LocalSetupLanStatus.CONNECTED && view.lan.authenticationAvailable
    val published = journey.applied && courier?.approvedMasterPublishedOnLan == true
    val expired = journey.master && journey.invite != null && courier != null && courier.invite != journey.invite
    val admissionBusyRetry = journey.canRetryBusyAdmissionLookup(view)
    val admissionInProgress = !idle && !view.locked && view.problem == null &&
        view.phase == LocalSetupPhase.DEVICE_ADMISSION && journey.approved &&
        view.deviceAdmission?.originalActionId == journey.action &&
        view.deviceAdmission?.stage in setOf(
            LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED,
            LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
        )
    val admissionNeedsRecovery = !admissionBusyRetry && !admissionInProgress && view.deviceAdmission?.stage in setOf(
        LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED,
        LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
        LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE,
        LocalSetupDeviceAdmissionStage.TARGET_NOT_READY,
        LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT,
    )
    val needsRecovery = admissionNeedsRecovery || selected != null && (selected.readmission != null || selected.retirement != null ||
        selected.stage in setOf(Stage.ORIGINAL_UNAVAILABLE, Stage.TARGET_PREPARATION_UNRESOLVED,
            Stage.SDK_ACQUISITION_UNRESOLVED, Stage.TARGET_RESPONSE_UNRESOLVED, Stage.MASTER_PREPARATION_UNRESOLVED,
            Stage.MASTER_PROOF_UNRESOLVED, Stage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED,
            Stage.TARGET_CONTINUATION_UNRESOLVED, Stage.TARGET_MASTER_UNRESOLVED) ||
        !journey.master && journey.input == null && selected.stage != Stage.TARGET_INPUT ||
        journey.master && !selected.lanCourier.active && selected.stage != Stage.MASTER_IDENTITY_IMPORT &&
            (selected.stage != Stage.RETAINED_ADMISSION_HANDOFF || selected.blockedRequestId != null || journey.applied))
    val ready = !expired && !needsRecovery && permission && idle && view.problem == null && !view.locked
    LaunchedEffect(controller, view, permission, journey.manual, journey.input, expired) {
        if (ready && !journey.manual && !published && controller.state.value == view) journey.advance(controller, view)
    }
    LaunchedEffect(controller, view, journey.observed, journey.manual, ready) {
        if (ready && journey.observed && !journey.manual && !published && !connected &&
            view.lan.status == LocalSetupLanStatus.NOT_ATTACHED &&
            selected?.stage in setOf(Stage.MASTER_IDENTITY_IMPORT, Stage.TARGET_MASTER_VERIFIED)) {
            delay(2500)
            if (controller.state.value == view && !journey.manual) journey.advance(controller, view)
        }
    }
    if (journey.manual) {
        if (view.phase == LocalSetupPhase.DEVICE_ADMISSION) {
            LocalSetupDeviceAdmissionScreen(controller, view, language, change, modifier, back)
        } else {
            Column(modifier.fillMaxSize()) {
                if (idle && selected?.stage in setOf(Stage.TARGET_INPUT, Stage.MASTER_IDENTITY_IMPORT) &&
                    selected?.readmission == null && journey.input == null) {
                    TextButton(onClick = {
                        if (selected?.stage == Stage.MASTER_IDENTITY_IMPORT) journey.openMaster() else journey.reset()
                    }, modifier = Modifier.fillMaxWidth().touchTarget()) {
                        Text(posText(Res.string.pos_setup_return_to_guided_pairing_en, Res.string.pos_setup_return_to_guided_pairing_ar))
                    }
                }
                LocalSetupFreshDevicePairingScreen(controller, view, language, change, Modifier.weight(1f), back,
                    permission, requestPermission, scan)
            }
        }
        return
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(modifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = change,
                        back = back,
                        title = if (journey.master) posText(Res.string.pos_setup_pair_new_device_en, Res.string.pos_setup_pair_new_device_ar) else posText(Res.string.pos_setup_pair_this_device_en, Res.string.pos_setup_pair_this_device_ar),
                    )
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val wide = maxWidth >= 840.dp
                        val qrSize = if (wide) 300.dp else (maxHeight * 0.35f).coerceIn(152.dp, 280.dp)
                        val canCloseIdlePairing = idle && selected?.stage in setOf(Stage.MASTER_IDENTITY_IMPORT, Stage.TARGET_INPUT) &&
                            selected?.readmission == null && selected?.retirement == null
                        Column(Modifier.widthIn(max = if (wide && journey.master) 960.dp else 560.dp)
                            .fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            LocalSetupCompositionNotice(controller)
                        val invite = journey.invite ?: courier?.invite
                        val approval = view.deviceAdmission
                        when {
                            connected -> PosCard {
                                SectionHeading(posText(Res.string.pos_setup_connected_en, Res.string.pos_setup_connected_ar))
                                openRegister?.let { PosPrimaryButton(posText(Res.string.pos_setup_sign_in_as_employee_en, Res.string.pos_setup_sign_in_as_employee_ar), it,
                                    Modifier.fillMaxWidth(), idle) }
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
                                SectionHeading(if (expired) posText(Res.string.pos_setup_qr_code_expired_en, Res.string.pos_setup_qr_code_expired_ar)
                                    else posText(Res.string.pos_setup_continue_an_earlier_pairing_en, Res.string.pos_setup_continue_an_earlier_pairing_ar))
                                if (expired && selected?.stage == Stage.MASTER_IDENTITY_IMPORT && courier?.active == false) {
                                    SetupAction(posText(Res.string.pos_setup_new_qr_code_en, Res.string.pos_setup_new_qr_code_ar), idle) { journey.openMaster() }
                                } else Text(posText(Res.string.pos_setup_open_advanced_pairing_to_review_this_en, Res.string.pos_setup_open_advanced_pairing_to_review_this_ar))
                                if (canCloseIdlePairing) {
                                    SetupAction(posText(Res.string.pos_setup_back_to_store_ready_en, Res.string.pos_setup_back_to_store_ready_ar), idle) {
                                        journey.reset()
                                        controller.closeFreshDevicePairing()
                                    }
                                }
                            }
                            !permission && requestPermission != null ->
                                SetupAction(posText(Res.string.pos_setup_allow_local_network_access_en, Res.string.pos_setup_allow_local_network_access_ar), idle, requestPermission)
                            selected?.stage == Stage.TARGET_INPUT && journey.input == null ->
                                ConnectDevice(controller, journey, idle && permission, scan)
                            journey.master && invite != null -> {
                                val status: @Composable () -> Unit = {
                                    PosCard {
                                        if (approval?.stage == LocalSetupDeviceAdmissionStage.HEAD_REVIEW &&
                                            approval.originalActionId == journey.action) {
                                            DeviceApproval(approval, invite, ready && !journey.approved) { secret ->
                                                journey.approved = true
                                                controller.approveDeviceAdmission(approval.reviewId, secret)
                                            }
                                        } else {
                                            StatusPill(if (courier?.identityReceivedOnLan == false)
                                                posText(Res.string.pos_setup_waiting_for_device_to_scan_en, Res.string.pos_setup_waiting_for_device_to_scan_ar)
                                            else posText(Res.string.pos_setup_checking_device_en, Res.string.pos_setup_checking_device_ar))
                                            Text(invite.shortVerificationCode, style = MaterialTheme.typography.headlineSmall)
                                            if (canCloseIdlePairing) {
                                                SetupAction(posText(Res.string.pos_setup_cancel_back_en, Res.string.pos_setup_cancel_back_ar), idle) {
                                                    journey.reset()
                                                    controller.closeFreshDevicePairing()
                                                }
                                            }
                                        }
                                    }
                                }
                                if (wide) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        QrCodeCard(invite, qrSize, Modifier.weight(1f))
                                        Column(Modifier.weight(1f)) { status() }
                                    }
                                } else {
                                    if (approval == null && !journey.inAdmission) QrCodeCard(invite, qrSize)
                                    status()
                                }
                            }
                            else -> PosCard {
                                SectionHeading(when {
                                    journey.master -> posText(Res.string.pos_setup_preparing_qr_code_en, Res.string.pos_setup_preparing_qr_code_ar)
                                    selected?.stage == Stage.TARGET_POSSESSION_READY ->
                                        posText(Res.string.pos_setup_waiting_for_store_approval_en, Res.string.pos_setup_waiting_for_store_approval_ar)
                                    else -> posText(Res.string.pos_setup_connecting_to_store_en, Res.string.pos_setup_connecting_to_store_ar)
                                }, invite?.shortVerificationCode)
                                selected?.identity?.target?.admission?.deviceId?.value?.takeLast(8)?.let { id ->
                                    Text(posText(Res.string.pos_setup_device_en, Res.string.pos_setup_device_ar, id))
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
                        view.problem?.let { Notice(problemText(it), caution = true) }
                        if (journey.stalled || courier?.statusCaution == true || view.lan.status == LocalSetupLanStatus.UNAVAILABLE) {
                            Notice(posText(Res.string.pos_setup_check_your_network_or_continue_in_ad_en, Res.string.pos_setup_check_your_network_or_continue_in_ad_ar), caution = true)
                        }
                        if (!published && !connected) TextButton(enabled = idle, onClick = {
                            journey.manual = true
                            journey.action = null
                        }, modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_setup_advanced_offline_bin_pairing_en, Res.string.pos_setup_advanced_offline_bin_pairing_ar))
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectDevice(controller: LocalSetupController, journey: PairingJourney, enabled: Boolean,
    scan: (((String) -> Unit) -> Unit)?) {
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    val invite = remember(code) { LocalLanPairingInviteV1.parse(code) }
    val profile = controller.compositionProfile
    val input = remember(invite, name, profile) {
        if (invite == null || profile == null) null else runCatching {
            LocalSetupFreshDeviceTargetInput(invite.scope, emptySet(), profile.appId(invite.scope).value, name.trim())
        }.getOrNull()
    }
    PosCard {
        SectionHeading(posText(Res.string.pos_setup_pair_this_device_4c4b33_en, Res.string.pos_setup_pair_this_device_4c4b33_ar), invite?.shortVerificationCode)
        scan?.let {
            SetupAction(posText(Res.string.pos_setup_scan_master_qr_en, Res.string.pos_setup_scan_master_qr_ar), enabled) { it { raw -> code = raw.take(512) } }
        }
        SetupInput(code, { code = it }, posText(Res.string.pos_setup_paste_ukk1_code_en, Res.string.pos_setup_paste_ukk1_code_ar), enabled, 512,
            if (code.isNotEmpty() && invite == null) posText(Res.string.pos_setup_check_the_pairing_code_en, Res.string.pos_setup_check_the_pairing_code_ar) else null)
        SetupInput(name, { name = it }, posText(Res.string.pos_setup_device_name_en, Res.string.pos_setup_device_name_ar), enabled, 255,
            if (name.isNotEmpty() && (name.isBlank() || name.trim().encodeToByteArray().size > 255))
                posText(Res.string.pos_setup_enter_a_short_device_name_en, Res.string.pos_setup_enter_a_short_device_name_ar) else null)
        Text(posText(Res.string.pos_setup_connect_and_set_up_employee_sign_in_en, Res.string.pos_setup_connect_and_set_up_employee_sign_in_ar), style = MaterialTheme.typography.bodySmall)
        PosPrimaryButton(posText(Res.string.pos_setup_connect_to_store_en, Res.string.pos_setup_connect_to_store_ar), {
            journey.input = input
            journey.invite = invite
            controller.acceptLanPairingInvite(code)
        }, Modifier.fillMaxWidth(), enabled && input != null && name.isNotBlank())
    }
}

@Composable
private fun DeviceApproval(review: LocalSetupDeviceAdmissionView, invite: LocalLanPairingInviteV1,
    enabled: Boolean, approve: (CharArray) -> Unit) {
    var login by remember(review.reviewId) { mutableStateOf("") }
    var password by remember(review.reviewId) { mutableStateOf("") }
    DisposableEffect(review.reviewId, enabled) {
        onDispose { password = "" }
    }
    val device = review.deviceId.value.takeLast(8)
    SectionHeading(posText(Res.string.pos_setup_approve_device_en, Res.string.pos_setup_approve_device_ar, device), invite.shortVerificationCode)
    SetupInput(login, { login = it }, posText(Res.string.pos_setup_company_head_login_en, Res.string.pos_setup_company_head_login_ar), enabled, 64,
        if (login.isNotEmpty() && login != review.headLogin) posText(Res.string.pos_setup_check_the_login_en, Res.string.pos_setup_check_the_login_ar) else null)
    SetupSecret(password, { password = it }, posText(Res.string.pos_admin_company_head_password_en, Res.string.pos_admin_company_head_password_ar),
        enabled, error = passwordError(password))
    PosPrimaryButton(posText(Res.string.pos_setup_approve_connect_en, Res.string.pos_setup_approve_connect_ar), {
        val owned = password.toCharArray()
        password = ""
        try { approve(owned) } finally { owned.fill('\u0000') }
    }, Modifier.fillMaxWidth(), enabled && login == review.headLogin && password.length in 12..256)
}
