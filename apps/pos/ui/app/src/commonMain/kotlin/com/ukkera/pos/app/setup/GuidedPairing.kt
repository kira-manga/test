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
                        Text(if (language == AppLanguage.ARABIC) "العودة إلى الربط الموجّه" else "Return to guided pairing")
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
                        title = if (journey.master) t("Pair New Device", "ربط جهاز جديد") else t("Pair This Device", "ربط هذا الجهاز"),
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
                                SectionHeading(t("Connected ✓", "تم الاتصال ✓"))
                                openRegister?.let { PosPrimaryButton(t("Sign in as Employee", "دخول الموظف"), it,
                                    Modifier.fillMaxWidth(), idle) }
                            }
                            published -> PosCard {
                                SectionHeading(t("Device approved ✓", "تم اعتماد الجهاز ✓"),
                                    t("Wait for the new device to connect before closing.", "انتظر اتصال الجهاز الجديد قبل الإغلاق."))
                                SetupAction(t("Done", "تم"), idle) {
                                    journey.reset()
                                    controller.closeFreshDevicePairing()
                                }
                            }
                            expired || needsRecovery -> PosCard {
                                SectionHeading(if (expired) t("QR code expired", "انتهت صلاحية الرمز")
                                    else t("Continue an earlier pairing", "متابعة ربط سابق"))
                                if (expired && selected?.stage == Stage.MASTER_IDENTITY_IMPORT && courier?.active == false) {
                                    SetupAction(t("New QR code", "رمز جديد"), idle) { journey.openMaster() }
                                } else Text(t("Open advanced pairing to review this device.",
                                    "افتح خيارات الربط المتقدمة لمراجعة هذا الجهاز."))
                                if (canCloseIdlePairing) {
                                    SetupAction(t("Back to Store Ready", "العودة إلى المتجر"), idle) {
                                        journey.reset()
                                        controller.closeFreshDevicePairing()
                                    }
                                }
                            }
                            !permission && requestPermission != null ->
                                SetupAction(t("Allow local network access", "السماح بالشبكة المحلية"), idle, requestPermission)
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
                                                t("Waiting for device to scan…", "بانتظار مسح الرمز…")
                                            else t("Checking device…", "جارٍ التحقق من الجهاز…"))
                                            Text(invite.shortVerificationCode, style = MaterialTheme.typography.headlineSmall)
                                            if (canCloseIdlePairing) {
                                                SetupAction(t("Cancel & Back", "إلغاء والعودة"), idle) {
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
                                    journey.master -> t("Preparing QR code…", "جارٍ تجهيز رمز QR…")
                                    selected?.stage == Stage.TARGET_POSSESSION_READY ->
                                        t("Waiting for store approval…", "بانتظار موافقة المتجر…")
                                    else -> t("Connecting to store…", "جارٍ الاتصال بالمتجر…")
                                }, invite?.shortVerificationCode)
                                selected?.identity?.target?.admission?.deviceId?.value?.takeLast(8)?.let { id ->
                                    Text(t("Device $id", "الجهاز $id"))
                                }
                                if (journey.master && view.lan.status == LocalSetupLanStatus.UNAVAILABLE) {
                                    Text(
                                        t(
                                            "Local network is unavailable in this session. Reopen setup or use Offline (.bin) Pairing.",
                                            "الشبكة المحلية غير متاحة في هذه الجلسة. أعد فتح الإعداد أو استخدم الربط بملفات ‎.bin.",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (canCloseIdlePairing) {
                                    SetupAction(t("Cancel & Back", "إلغاء والعودة"), idle) {
                                        journey.reset()
                                        controller.closeFreshDevicePairing()
                                    }
                                }
                            }
                        }
                        view.problem?.let { Notice(problemText(it), caution = true) }
                        if (journey.stalled || courier?.statusCaution == true || view.lan.status == LocalSetupLanStatus.UNAVAILABLE) {
                            Notice(t("Check your network or continue in advanced pairing.",
                                "تحقق من الشبكة أو تابع من خيارات الربط المتقدمة."), caution = true)
                        }
                        if (!published && !connected) TextButton(enabled = idle, onClick = {
                            journey.manual = true
                            journey.action = null
                        }, modifier = Modifier.touchTarget()) {
                            Text(t("Advanced / Offline (.bin) Pairing", "خيارات متقدمة / الربط بملفات ‎.bin"))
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
        SectionHeading(t("Pair this device", "ربط هذا الجهاز"), invite?.shortVerificationCode)
        scan?.let {
            SetupAction(t("Scan Master QR", "مسح رمز الجهاز الرئيسي"), enabled) { it { raw -> code = raw.take(512) } }
        }
        SetupInput(code, { code = it }, t("Paste UKK1-… code", "ألصق رمز UKK1-…"), enabled, 512,
            if (code.isNotEmpty() && invite == null) t("Check the pairing code", "تحقق من رمز الربط") else null)
        SetupInput(name, { name = it }, t("Device name", "اسم الجهاز"), enabled, 255,
            if (name.isNotEmpty() && (name.isBlank() || name.trim().encodeToByteArray().size > 255))
                t("Enter a short device name", "أدخل اسمًا قصيرًا للجهاز") else null)
        Text(t("Connect and set up employee sign-in and sales on this device.",
            "الاتصال وإعداد دخول الموظفين والمبيعات على هذا الجهاز."), style = MaterialTheme.typography.bodySmall)
        PosPrimaryButton(t("Connect to Store", "الاتصال بالمتجر"), {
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
    SectionHeading(t("Approve device $device", "اعتماد الجهاز $device"), invite.shortVerificationCode)
    SetupInput(login, { login = it }, t("Company head login", "معرّف رئيس الشركة"), enabled, 64,
        if (login.isNotEmpty() && login != review.headLogin) t("Check the login", "تحقق من المعرّف") else null)
    SetupSecret(password, { password = it }, t("Company head password", "كلمة مرور رئيس الشركة"),
        enabled, error = passwordError(password))
    PosPrimaryButton(t("Approve & Connect", "اعتماد وربط"), {
        val owned = password.toCharArray()
        password = ""
        try { approve(owned) } finally { owned.fill('\u0000') }
    }, Modifier.fillMaxWidth(), enabled && login == review.headLogin && password.length in 12..256)
}
