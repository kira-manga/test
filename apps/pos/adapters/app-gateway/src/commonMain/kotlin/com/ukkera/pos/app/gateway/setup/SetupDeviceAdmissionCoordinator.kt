package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionOutcome
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissions
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentOutcome
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingProfileV1
import com.ukkera.pos.security.LocalDevicePairingProfileV2
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.types.DomainId
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

/**
 * Owns device admission inspection, Company Head approval, protected device admission commit,
 * orchestrated single-flow LAN device acceptance, inventory tracking, and blocking rules for
 * [LocalSetupCoordinator].
 */
internal class SetupDeviceAdmissionCoordinator(private val host: SetupCoordinatorHost) {

    internal class DeviceAdmissionInventory(
        val records: List<LocalDeviceAdmissionIntents.Record>,
        val originals: List<LocalDevicePairingReference>,
    )

    fun runOrchestratedLanDeviceAccept(
        reviewId: DomainId,
        secret: CharArray,
        managerAuthGate: SetupManagerAuthGate? = null,
    ) {
        // Orchestrated single-flow Master Accept for active LAN pairing: runs every genuine native
        // step and durable journal marker in exact order (approve -> admit -> lookup -> publish to
        // LAN courier) in ONE operation without 5 UI/IPC round-trips or 450ms BUSY lookup stalls.
        var handedToOperation = false
        try {
            host.start(LocalSetupWork.APPROVING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
                val target = requireDeviceAdmissionTarget()
                val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.deviceAdmissionOriginal)
                val selected = requireNotNull(host.view.deviceAdmission)
                requireOriginal(
                    selected.reviewId == reviewId && selected.originalActionId == original.actionId &&
                        selected.stage == LocalSetupDeviceAdmissionStage.HEAD_REVIEW && selected.requested === original.requested &&
                        !original.headAttemptEntered && !original.admissionAttemptEntered,
                )
                require(secret.size in 12..256)
                val head = secret.copyOf()
                try {
                    setupOperation(clear = { head.fill('\u0000'); managerAuthGate?.clear() }) {
                        if (managerAuthGate != null && !managerAuthGate.verify()) return@setupOperation
                        val totalMark = TimeSource.Monotonic.markNow()
                    // 1. Genuine Company Head consent & root endorsement.
                    val approveMark = TimeSource.Monotonic.markNow()
                    val inventory = deviceAdmissionInventory(target, client) ?: return@setupOperation
                    requireDeviceAdmissionEffectInventory(target, original, inventory)
                    val reference = inventory.originals.single { it.originalActionId == original.actionId }
                    requireOriginal(reference.phase == LocalDevicePairingPhase.TARGET_PROVED)
                    if (!readDeviceAdmissionAction(target, client, original, reference)) return@setupOperation
                    val record = requireNotNull(original.record)
                    requireOriginal(
                        !record.headAttempted && record.authorityDigest == null &&
                            !record.admissionAttempted && record.terminal == null,
                    )
                    if (!deviceAdmissionOwnerCurrent(target, client)) return@setupOperation
                    original.headAttemptEntered = true
                    original.retainRecord(requireDeviceAdmissionJournal().markHeadAttempt(record.identity))
                    presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED)
                    val currentAction = requireNotNull(original.action)
                    val approval = when (
                        val res = try {
                            client.approveDevicePairing(currentAction, currentAction.challenge.headLogin, head)
                        } finally { head.fill('\u0000') }
                    ) {
                        is LocalCompanyAuthorityResult.Value -> {
                            original.retainApproval(res.value)
                            original.phase = LocalDevicePairingPhase.APPROVED
                            original.retainRecord(requireDeviceAdmissionJournal().retainApproval(record.identity, res.value))
                            res.value
                        }
                        is LocalCompanyAuthorityResult.Unavailable -> {
                            if (deviceAdmissionOwnerCurrent(target, client)) deviceAdmissionAuthorityFailure(res, original)
                            return@setupOperation
                        }
                    }
                    val approveMs = approveMark.elapsedNow().inWholeMilliseconds
                    if (!deviceAdmissionOwnerCurrent(target, client)) return@setupOperation

                    // 2. Genuine Room protected device admission commit.
                    val admitMark = TimeSource.Monotonic.markNow()
                    original.admissionAttemptEntered = true
                    original.retainRecord(requireDeviceAdmissionJournal().markAdmissionAttempt(record.identity))
                    presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED)
                    when (val admitRes = client.admitOriginalDevice(approval)) {
                        is LocalCredentialAdministrationResult.Applied -> {
                            requireOriginal(admitRes.eventId == original.requestId)
                        }
                        else -> {
                            if (deviceAdmissionOwnerCurrent(target, client)) {
                                presentDeviceAdmission(
                                    original,
                                    LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
                                    when (admitRes) {
                                        LocalCredentialAdministrationResult.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                                        LocalCredentialAdministrationResult.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                                        LocalCredentialAdministrationResult.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                                        LocalCredentialAdministrationResult.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                                        is LocalCredentialAdministrationResult.Applied -> error("setup.device-original-result-required")
                                    },
                                )
                            }
                            return@setupOperation
                        }
                    }
                    val admitMs = admitMark.elapsedNow().inWholeMilliseconds
                    if (!deviceAdmissionOwnerCurrent(target, client)) return@setupOperation

                    // 3. Genuine native/protected outcome lookup (tight 50ms retry if RpcHostTrustReadWork momentarily holds slot).
                    val lookupMark = TimeSource.Monotonic.markNow()
                    var status = client.lookupOriginalDeviceAdmission(original.actionId)
                    var retry = 0
                    while (status == LocalProvisioningStatus.Busy && retry < 40 && deviceAdmissionOwnerCurrent(target, client)) {
                        delay(50L)
                        status = client.lookupOriginalDeviceAdmission(original.actionId)
                        retry++
                    }
                    if (!deviceAdmissionOwnerCurrent(target, client)) return@setupOperation
                    val appliedEventId = when (status) {
                        is LocalProvisioningStatus.Applied -> {
                            requireOriginal(status.eventId == original.requestId)
                            original.retainRecord(requireDeviceAdmissionJournal().retainApplied(record.identity, status.eventId))
                            original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.APPLIED
                            target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                            status.eventId
                        }
                        LocalProvisioningStatus.NotRecorded -> {
                            original.retainRecord(requireDeviceAdmissionJournal().retainKnownNoEffect(record.identity))
                            original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.KNOWN_NO_EFFECT
                            target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                            presentDeviceAdmission(
                                original,
                                LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT,
                                LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT,
                            )
                            return@setupOperation
                        }
                        else -> {
                            presentDeviceAdmission(
                                original,
                                LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
                                when (status) {
                                    LocalProvisioningStatus.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                                    LocalProvisioningStatus.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                                    LocalProvisioningStatus.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                                    LocalProvisioningStatus.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                                    is LocalProvisioningStatus.Applied, LocalProvisioningStatus.NotRecorded ->
                                        error("setup.device-original-lookup-required")
                                },
                            )
                            return@setupOperation
                        }
                    }
                    val lookupMs = lookupMark.elapsedNow().inWholeMilliseconds

                    // 4. Synchronously reload the live LAN Host's serving trust table BEFORE waking the
                    // Client's courier long-poll, so its immediate Noise handshake succeeds on attempt 1.
                    host.lanAttachmentCoordinator.syncLanHostTrustIfRunning()

                    val publishMark = TimeSource.Monotonic.markNow()
                    val courierState = withSetupLock(host.gate) { host.lanPairing.currentCourierStateLocked() }
                    val freshOriginal = target.freshPairingOriginal
                    if (courierState != null && freshOriginal != null &&
                        freshOriginal.action?.originalActionId == original.actionId
                    ) {
                        val transferBytes = LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes()
                        try {
                            requireOriginal(transferBytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
                            courierState.publishApprovedMaster(transferBytes)
                            freshOriginal.document = LocalSetupPairingDocumentView(
                                LocalSetupPairingDocumentKind.APPROVED_MASTER,
                                LocalSetupPairingDocumentOutcome.EXPORTED,
                                transferBytes.size,
                            )
                            target.deviceAdmissionOriginal = null
                            withSetupLock(host.gate) {
                                host.lanPairing.setPairingStatusLocked(
                                    LocalText(
                                        "Device approved & published over LAN (${transferBytes.size} bytes).",
                                        "تم اعتماد الجهاز ونشره عبر الشبكة المحلية (${transferBytes.size} بايت).",
                                    ),
                                    caution = false,
                                )
                            }
                            host.change {
                                it.copy(
                                    phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                                    deviceAdmissions = null,
                                    deviceAdmission = null,
                                    freshDevicePairing = freshOriginal.projection(LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF),
                                    problem = null,
                                )
                            }
                        } finally {
                            transferBytes.fill(0)
                        }
                    } else {
                        presentDeviceAdmission(
                            original,
                            LocalSetupDeviceAdmissionStage.APPLIED,
                            LocalSetupDeviceAdmissionOutcome.APPLIED,
                            appliedEventId,
                        )
                    }
                    val publishMs = publishMark.elapsedNow().inWholeMilliseconds
                    PosDiag.info(
                        component = "setup.pairing",
                        event = "master_accept_complete",
                        fields = mapOf(
                            "approveMs" to approveMs.toString(),
                            "admitMs" to admitMs.toString(),
                            "lookupMs" to lookupMs.toString(),
                            "lookupRetries" to retry.toString(),
                            "publishMs" to publishMs.toString(),
                            "totalMs" to totalMark.elapsedNow().inWholeMilliseconds.toString(),
                        ),
                    )
                }.also { handedToOperation = true }
            } catch (failure: Throwable) {
                head.fill('\u0000')
                throw failure
            }
            }
        } finally {
            secret.fill('\u0000')
            if (!handedToOperation) managerAuthGate?.clear()
        }
    }

    fun openDeviceAdmissions() {
        host.start(LocalSetupWork.READING_DEVICE_ADMISSION, SetupCoordinatorConstants.DEVICE_ADMISSION_OPEN_PHASES) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            setupOperation {
                host.change { it.copy(phase = LocalSetupPhase.DEVICE_ADMISSION, problem = null) }
                if (host.deviceAdmissionIntents == null) {
                    host.change {
                        it.copy(
                            deviceAdmissions = null,
                            deviceAdmission = null,
                            problem = LocalSetupProblem.NATIVE_UNAVAILABLE,
                        )
                    }
                    return@setupOperation
                }
                val inventory = deviceAdmissionInventory(target, client) ?: return@setupOperation
                val blockedId = blockedDeviceAdmission(target, inventory)
                val selectedId = blockedId ?: target.deviceAdmissionOriginal?.actionId
                host.change {
                    it.copy(
                        deviceAdmissions = LocalSetupDeviceAdmissions(inventory.originals, blockedId),
                        deviceAdmission = target.deviceAdmissionOriginal?.projection(
                            deviceAdmissionUnresolvedStage(target.deviceAdmissionOriginal),
                        ),
                        problem = null,
                    )
                }
                if (selectedId != null) inspectDeviceAdmissionOriginal(target, client, selectedId, inventory)
            }
        }
    }

    fun inspectDeviceAdmission(originalActionId: DomainId) {
        host.start(LocalSetupWork.READING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            setupOperation { inspectDeviceAdmissionOriginal(target, client, originalActionId) }
        }
    }

    fun approveDeviceAdmission(
        reviewId: DomainId,
        headSecret: CharArray,
        managerAuthGate: SetupManagerAuthGate? = null,
    ) {
        var handedToOperation = false
        try {
            host.start(LocalSetupWork.APPROVING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
                val target = requireDeviceAdmissionTarget()
                val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.deviceAdmissionOriginal)
                val selected = requireNotNull(host.view.deviceAdmission)
                requireOriginal(
                    selected.reviewId == reviewId && selected.originalActionId == original.actionId &&
                        selected.stage == LocalSetupDeviceAdmissionStage.HEAD_REVIEW && selected.requested === original.requested &&
                        !original.headAttemptEntered && !original.admissionAttemptEntered,
                )
                require(headSecret.size in 12..256)
                val head = headSecret.copyOf()
                try {
                    setupOperation(clear = { head.fill('\u0000'); managerAuthGate?.clear() }) {
                        if (managerAuthGate != null && !managerAuthGate.verify()) return@setupOperation
                        val inventory = deviceAdmissionInventory(target, client) ?: return@setupOperation
                        requireDeviceAdmissionEffectInventory(target, original, inventory)
                        val reference = inventory.originals.single { it.originalActionId == original.actionId }
                        requireOriginal(reference.phase == LocalDevicePairingPhase.TARGET_PROVED)
                        if (!readDeviceAdmissionAction(target, client, original, reference)) return@setupOperation
                        val record = requireNotNull(original.record)
                        requireOriginal(
                            !record.headAttempted && record.authorityDigest == null &&
                                !record.admissionAttempted && record.terminal == null,
                        )
                        if (!deviceAdmissionOwnerCurrent(target, client)) return@setupOperation
                        original.headAttemptEntered = true
                        original.retainRecord(requireDeviceAdmissionJournal().markHeadAttempt(record.identity))
                        // Both force and exact native review precede the uncertain ceremony.
                        presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED)
                        val current = requireNotNull(original.action)
                        val result = try { client.approveDevicePairing(current, current.challenge.headLogin, head) }
                        finally { head.fill('\u0000') }
                        when (result) {
                            is LocalCompanyAuthorityResult.Value -> {
                                original.retainApproval(result.value)
                                original.phase = LocalDevicePairingPhase.APPROVED
                                original.retainRecord(requireDeviceAdmissionJournal().retainApproval(record.identity, result.value))
                                if (deviceAdmissionOwnerCurrent(target, client)) {
                                    presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVED)
                                }
                            }
                            is LocalCompanyAuthorityResult.Unavailable -> if (deviceAdmissionOwnerCurrent(target, client)) {
                                deviceAdmissionAuthorityFailure(result, original)
                            }
                        }
                    }.also { handedToOperation = true }
                } catch (failure: Throwable) { head.fill('\u0000'); throw failure }
            }
        } finally {
            headSecret.fill('\u0000')
            if (!handedToOperation) managerAuthGate?.clear()
        }
    }

    fun admitApprovedDevice(reviewId: DomainId) {
        host.start(LocalSetupWork.ADMITTING_DEVICE, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.deviceAdmissionOriginal)
            val selected = requireNotNull(host.view.deviceAdmission)
            val approval = requireNotNull(original.approval)
            requireOriginal(
                selected.reviewId == reviewId && selected.originalActionId == original.actionId &&
                    selected.stage == LocalSetupDeviceAdmissionStage.APPROVED && selected.requested === original.requested &&
                    !original.admissionAttemptEntered && original.record?.authorityDigest == approval.authorityDigest.value &&
                    original.record?.terminal == null,
            )
            setupOperation {
                val inventory = deviceAdmissionInventory(target, client) ?: return@setupOperation
                requireDeviceAdmissionEffectInventory(target, original, inventory)
                val reference = inventory.originals.single { it.originalActionId == original.actionId }
                requireOriginal(reference.phase == LocalDevicePairingPhase.APPROVED)
                if (!readDeviceAdmissionAction(target, client, original, reference)) return@setupOperation
                val record = requireNotNull(original.record)
                requireOriginal(!record.admissionAttempted && record.terminal == null && record.authorityDigest == approval.authorityDigest.value)
                val current = when (val read = client.recoverDevicePairingApproval(original.actionId)) {
                    is LocalCompanyAuthorityResult.Value -> read.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (deviceAdmissionOwnerCurrent(target, client)) deviceAdmissionAuthorityFailure(read, original)
                        return@setupOperation
                    }
                }
                original.retainApproval(current)
                requireOriginal(current.authorityDigest == approval.authorityDigest)
                original.retainRecord(requireDeviceAdmissionJournal().retainApproval(record.identity, current))
                if (!deviceAdmissionOwnerCurrent(target, client)) return@setupOperation
                original.admissionAttemptEntered = true
                original.retainRecord(requireDeviceAdmissionJournal().markAdmissionAttempt(record.identity))
                // Never reset this marker after refusal, Busy, timeout, lost delivery or restart.
                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED)
                when (val result = client.admitOriginalDevice(current)) {
                    is LocalCredentialAdministrationResult.Applied -> {
                        requireOriginal(result.eventId == original.requestId)
                        // The dispatch reply cannot substitute for original native/protected
                        // outcome lookup. Keep the attempt unresolved until that read settles it.
                        if (deviceAdmissionOwnerCurrent(target, client)) {
                            lookupDeviceAdmissionOutcome(target, client, original)
                        }
                    }
                    else -> if (deviceAdmissionOwnerCurrent(target, client)) {
                        presentDeviceAdmission(
                            original,
                            LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
                            when (result) {
                                LocalCredentialAdministrationResult.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                                LocalCredentialAdministrationResult.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                                LocalCredentialAdministrationResult.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                                LocalCredentialAdministrationResult.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                                is LocalCredentialAdministrationResult.Applied -> error("setup.device-original-result-required")
                            },
                        )
                    }
                }
            }
        }
    }

    fun lookupDeviceAdmission(reviewId: DomainId) {
        host.start(LocalSetupWork.LOOKING_UP_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.deviceAdmissionOriginal)
            requireOriginal(host.view.deviceAdmission?.let { it.reviewId == reviewId && it.originalActionId == original.actionId } == true)
            setupOperation {
                val retained = original.record
                if (retained != null && (original.admissionAttemptEntered || retained.terminal != null)) {
                    original.retainRecord(requireDeviceAdmissionJournal().original(retained.identity))
                    // Original outcome lookup is independent from a currently unavailable
                    // pairing-list/review delivery. Native alone joins its complete history.
                    lookupDeviceAdmissionOutcome(target, client, original)
                } else inspectDeviceAdmissionOriginal(target, client, original.actionId, inspectOutcome = true)
            }
        }
    }

    fun closeDeviceAdmissions() {
        val handledOutOfPhase = withSetupLock(host.gate) {
            if (host.retiring || host.view.phase == LocalSetupPhase.CLOSED || host.view.locked) {
                return@withSetupLock true
            }
            if (host.view.phase != LocalSetupPhase.DEVICE_ADMISSION) {
                if (host.view.phase == LocalSetupPhase.INSTALLATION_RETAINED) {
                    host.lanPairing.stopLanPairingCourierLocked()
                    if (host.view.problem != null || host.view.deviceAdmissions != null || host.view.deviceAdmission != null) {
                        host.view = host.view.copy(
                            deviceAdmissions = null,
                            deviceAdmission = null,
                            problem = null,
                        )
                        host.publishLocked()
                    }
                }
                true
            } else {
                false
            }
        }
        if (handledOutOfPhase) return
        host.start(LocalSetupWork.READING_DEVICE_ADMISSION, setOf(LocalSetupPhase.DEVICE_ADMISSION)) {
            val target = requireDeviceAdmissionTarget()
            val client = requireNotNull(target.localClient)
            setupOperation {
                if (host.deviceAdmissionIntents != null) {
                    val inventory = deviceAdmissionInventory(target, client) ?: return@setupOperation
                    requireOriginal(blockedDeviceAdmission(target, inventory) == null)
                    val original = target.deviceAdmissionOriginal
                    if (original != null && (original.admissionAttemptEntered || original.record?.terminal != null)) {
                        inspectDeviceAdmissionOriginal(target, client, original.actionId, inventory)
                        requireOriginal(
                            host.view.deviceAdmission?.stage in setOf(
                                LocalSetupDeviceAdmissionStage.APPLIED,
                                LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT,
                            ),
                        )
                    }
                }
                if (!deviceAdmissionOwnerCurrent(target, client)) return@setupOperation
                val preservePairingCourier = target.freshPairingOriginal?.action?.originalActionId?.let { pairingActionId ->
                    pairingActionId == target.deviceAdmissionOriginal?.actionId
                } == true
                if (!preservePairingCourier) {
                    withSetupLock(host.gate) { host.lanPairing.stopLanPairingCourierLocked() }
                }
                target.deviceAdmissionOriginal = null
                host.change {
                    it.copy(
                        phase = LocalSetupPhase.INSTALLATION_RETAINED,
                        deviceAdmissions = null,
                        deviceAdmission = null,
                        problem = null,
                    )
                }
            }
        }
    }

    fun requireDeviceAdmissionTarget(): Target = host.ownership.requireTarget().also { target ->
        requireOriginal(deviceAdmissionOwnerCurrent(target, target.localClient))
    }

    fun deviceAdmissionOwnerCurrent(target: Target, client: LocalSetupClient?): Boolean = withSetupLock(host.gate) {
        val current = !host.retiring && host.native === target && target.localClient === client && client?.isCurrent() == true &&
            host.view.localClientConnected && target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL
        if (!current && !host.retiring && host.native === target) {
            host.view = host.view.copy(
                locked = true,
                localClientConnected = false,
                localClientConnectionAvailable = false,
                problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                deviceAdmission = host.view.deviceAdmission?.copy(
                    reviewId = DomainId.random(),
                    stage = deviceAdmissionUnresolvedStage(target.deviceAdmissionOriginal),
                    outcome = null,
                    eventId = null,
                ),
            )
            host.publishLocked()
        }
        current
    }

    private fun requireDeviceAdmissionJournal(): LocalDeviceAdmissionIntents = checkNotNull(host.deviceAdmissionIntents)

    fun deviceAdmissionContext(target: Target): LocalDeviceAdmissionIntents.Context {
        val coordinates = target.context.materialAtOpen.coordinates
        return LocalDeviceAdmissionIntents.Context(coordinates.installationId, coordinates.scope, coordinates.deviceId)
    }

    suspend fun deviceAdmissionInventory(target: Target, client: LocalSetupClient): DeviceAdmissionInventory? {
        if (!deviceAdmissionOwnerCurrent(target, client)) return null
        val records = requireDeviceAdmissionJournal().records(deviceAdmissionContext(target))
        val read = client.retainedDevicePairings()
        if (!deviceAdmissionOwnerCurrent(target, client)) return null
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> {
                val originals = read.value
                requireOriginal(
                    originals.size <= LocalDevicePairingProfileV1.MAXIMUM_ACTIONS &&
                        originals.map { it.originalActionId }.distinct().size == originals.size &&
                        originals.map { it.originalRequestId }.distinct().size == originals.size,
                )
                records.forEach { record ->
                    originals.singleOrNull { it.originalActionId == record.identity.actionId }?.let { reference ->
                        requireOriginal(
                            reference.originalRequestId == record.identity.requestId &&
                                reference.deviceId == record.identity.deviceId && reference.keyId == record.identity.keyId,
                        )
                    }
                }
                DeviceAdmissionInventory(records, originals)
            }
            is LocalCompanyAuthorityResult.Unavailable -> {
                val pending = records.singleOrNull { it.unresolvedAttempt }
                    ?: records.firstOrNull { it.terminal != null && it.identity.actionId !in target.confirmedDeviceAdmissionTerminals }
                val original = target.deviceAdmissionOriginal ?: pending?.let { LocalSetupDeviceAdmissionOriginal(it) }
                if (original != null) {
                    records.singleOrNull { it.identity.actionId == original.actionId }?.let { original.retainRecord(it) }
                    target.deviceAdmissionOriginal = original
                    host.change { it.copy(deviceAdmissions = LocalSetupDeviceAdmissions(unresolvedActionId = original.actionId)) }
                }
                deviceAdmissionAuthorityFailure(read, original)
                null
            }
        }
    }

    /** Unknown originals and missing retained history cannot be replaced by another selection. */
    fun blockedDeviceAdmission(target: Target, inventory: DeviceAdmissionInventory): DomainId? {
        val blocked = inventory.records.filter { it.unresolvedAttempt }.map { it.identity.actionId } +
            listOfNotNull(target.deviceAdmissionOriginal?.takeIf { it.unresolvedAttempt }?.actionId) +
            inventory.originals.filter { it.phase in SetupCoordinatorConstants.UNRESOLVED_DEVICE_PAIRING_PHASES }.map { it.originalActionId } +
            inventory.records.filter { record -> inventory.originals.none { it.originalActionId == record.identity.actionId } }
                .map { it.identity.actionId }
        requireOriginal(blocked.distinct().size <= 1)
        // Several previously settled originals may be retained after a restart.
        // Revalidate them one at a time; saved terminal labels alone cannot
        // unblock selection or effectful work on a different original.
        return blocked.firstOrNull() ?: inventory.records.firstOrNull {
            it.terminal != null && it.identity.actionId !in target.confirmedDeviceAdmissionTerminals
        }?.identity?.actionId
    }

    private fun requireDeviceAdmissionEffectInventory(
        target: Target,
        original: LocalSetupDeviceAdmissionOriginal,
        inventory: DeviceAdmissionInventory,
    ) {
        requireOriginal(
            blockedDeviceAdmission(target, inventory)?.let { it == original.actionId } != false &&
                inventory.records.all { record -> inventory.originals.any { it.originalActionId == record.identity.actionId } } &&
                inventory.originals.none { it.phase in SetupCoordinatorConstants.UNRESOLVED_DEVICE_PAIRING_PHASES },
        )
        inventory.records.singleOrNull { it.identity.actionId == original.actionId }?.let { original.retainRecord(it) }
    }

    suspend fun inspectDeviceAdmissionOriginal(
        target: Target,
        client: LocalSetupClient,
        actionId: DomainId,
        suppliedInventory: DeviceAdmissionInventory? = null,
        inspectOutcome: Boolean = false,
    ) {
        val inventory = suppliedInventory ?: deviceAdmissionInventory(target, client) ?: return
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        val blockedId = blockedDeviceAdmission(target, inventory)
        requireOriginal(blockedId == null || blockedId == actionId)
        val reference = inventory.originals.singleOrNull { it.originalActionId == actionId }
        val record = inventory.records.singleOrNull { it.identity.actionId == actionId }
        val retained = target.deviceAdmissionOriginal
        requireOriginal(retained?.let { !it.unresolvedAttempt || it.actionId == actionId } != false)
        val original = retained?.takeIf { it.actionId == actionId }
            ?: reference?.let { LocalSetupDeviceAdmissionOriginal(it) }
            ?: record?.let { LocalSetupDeviceAdmissionOriginal(it) }
            ?: throw SetupOriginalRequired()
        target.deviceAdmissionOriginal = original
        record?.let { original.retainRecord(it) }
        host.change {
            it.copy(
                deviceAdmissions = LocalSetupDeviceAdmissions(inventory.originals, blockedId),
                deviceAdmission = original.projection(deviceAdmissionUnresolvedStage(original)),
                problem = null,
            )
        }
        if (reference == null) {
            original.phase = null
            presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE, LocalSetupDeviceAdmissionOutcome.UNAVAILABLE)
            if (original.admissionAttemptEntered || original.record?.terminal != null) {
                lookupDeviceAdmissionOutcome(target, client, original)
            }
            return // Intent identity does not reconstruct a missing native original.
        }
        val reviewed = readDeviceAdmissionAction(target, client, original, reference)
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        if (original.admissionAttemptEntered || original.record?.terminal != null) {
            // Even failed review/recovery cannot re-arm a submitted original or replace lookup.
            if (original.record != null) lookupDeviceAdmissionOutcome(target, client, original)
            return
        }
        if (!reviewed) return
        when (original.phase) {
            LocalDevicePairingPhase.TARGET_PROVED -> presentDeviceAdmission(
                original,
                if (original.headAttemptEntered) LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED
                else LocalSetupDeviceAdmissionStage.HEAD_REVIEW,
            )
            LocalDevicePairingPhase.APPROVED -> {
                val read = client.recoverDevicePairingApproval(actionId)
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> {
                        original.retainApproval(read.value)
                        original.retainRecord(requireDeviceAdmissionJournal().retainApproval(requireNotNull(original.record).identity, read.value))
                        if (deviceAdmissionOwnerCurrent(target, client)) {
                            presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVED)
                            if (inspectOutcome) lookupDeviceAdmissionOutcome(target, client, original)
                        }
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (deviceAdmissionOwnerCurrent(target, client)) {
                        deviceAdmissionAuthorityFailure(read, original)
                    }
                }
            }
            LocalDevicePairingPhase.HEAD_CONSENT_INTENT, LocalDevicePairingPhase.SIGNING_INTENT ->
                presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED, LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN)
            else -> presentDeviceAdmission(
                original,
                if (original.headAttemptEntered) LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED
                else LocalSetupDeviceAdmissionStage.TARGET_NOT_READY,
            )
        }
    }

    private suspend fun readDeviceAdmissionAction(
        target: Target,
        client: LocalSetupClient,
        original: LocalSetupDeviceAdmissionOriginal,
        reference: LocalDevicePairingReference,
    ): Boolean {
        val read = client.reviewDevicePairing(reference.originalActionId)
        if (!deviceAdmissionOwnerCurrent(target, client)) return false
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> {
                original.retainReference(reference)
                original.retainAction(read.value)
                requireOriginal(read.value.phase == reference.phase)
                if (!isSdkBoundDeviceAdmissionOriginal(target, read.value)) {
                    presentDeviceAdmission(original, LocalSetupDeviceAdmissionStage.TARGET_NOT_READY)
                    false // A legacy/missing association never gains V2 effect eligibility.
                } else {
                    original.retainRecord(
                        if (read.value.requested.readmission == null) {
                            requireDeviceAdmissionJournal().retainOriginal(deviceAdmissionContext(target), read.value)
                        } else {
                            requireDeviceAdmissionJournal().retainReadmissionOriginal(deviceAdmissionContext(target), read.value)
                        },
                    )
                    deviceAdmissionOwnerCurrent(target, client)
                }
            }
            is LocalCompanyAuthorityResult.Unavailable -> { deviceAdmissionAuthorityFailure(read, original); false }
        }
    }

    fun isSdkBoundDeviceAdmissionOriginal(target: Target, action: LocalDevicePairingAction): Boolean {
        val requested = action.requested
        val coordinates = target.context.materialAtOpen.coordinates
        return requested.sdkIdentity != null &&
            (
                if (requested.readmission == null) requested.purpose == LocalDevicePairingProfileV2.PURPOSE &&
                    requested.admission.revision.value == 0L
                else isExplicitSetupReadmissionDefinition(requested)
                ) &&
            requested.request.scope == coordinates.scope && requested.admission.scope == coordinates.scope &&
            requested.admission.admitted &&
            requested.admission.deviceId != coordinates.deviceId && action.challenge.cohostDeviceId == coordinates.deviceId
    }

    private suspend fun lookupDeviceAdmissionOutcome(
        target: Target,
        client: LocalSetupClient,
        original: LocalSetupDeviceAdmissionOriginal,
    ) {
        val record = requireNotNull(original.record)
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        original.confirmedTerminal = null
        target.confirmedDeviceAdmissionTerminals.remove(original.actionId)
        val unresolvedStage = if (!original.admissionAttemptEntered && record.terminal == null &&
            original.phase == LocalDevicePairingPhase.APPROVED && original.approval != null) {
            LocalSetupDeviceAdmissionStage.APPROVED
        } else {
            LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED
        }
        presentDeviceAdmission(original, unresolvedStage)
        val result = client.lookupOriginalDeviceAdmission(original.actionId)
        if (!deviceAdmissionOwnerCurrent(target, client)) return
        when (result) {
            is LocalProvisioningStatus.Applied -> {
                requireOriginal(result.eventId == original.requestId)
                original.retainRecord(requireDeviceAdmissionJournal().retainApplied(record.identity, result.eventId))
                original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.APPLIED
                target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                presentDeviceAdmission(
                    original,
                    LocalSetupDeviceAdmissionStage.APPLIED,
                    LocalSetupDeviceAdmissionOutcome.APPLIED,
                    result.eventId,
                )
            }
            LocalProvisioningStatus.NotRecorded -> {
                // Only this actual native/protected settled result proves known no effect.
                original.retainRecord(requireDeviceAdmissionJournal().retainKnownNoEffect(record.identity))
                original.confirmedTerminal = LocalDeviceAdmissionIntents.Terminal.KNOWN_NO_EFFECT
                target.confirmedDeviceAdmissionTerminals.add(original.actionId)
                presentDeviceAdmission(
                    original,
                    LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT,
                    LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT,
                )
            }
            else -> presentDeviceAdmission(
                original,
                unresolvedStage,
                when (result) {
                    LocalProvisioningStatus.Denied -> LocalSetupDeviceAdmissionOutcome.DENIED
                    LocalProvisioningStatus.Unavailable -> LocalSetupDeviceAdmissionOutcome.UNAVAILABLE
                    LocalProvisioningStatus.StorageUncertain -> LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN
                    LocalProvisioningStatus.Busy -> LocalSetupDeviceAdmissionOutcome.BUSY
                    is LocalProvisioningStatus.Applied, LocalProvisioningStatus.NotRecorded ->
                        error("setup.device-original-lookup-required")
                },
            )
        }
    }

    fun deviceAdmissionUnresolvedStage(original: LocalSetupDeviceAdmissionOriginal?): LocalSetupDeviceAdmissionStage = when {
        original?.admissionAttemptEntered == true || original?.record?.terminal != null ->
            LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED
        original?.headAttemptEntered == true || original?.phase in SetupCoordinatorConstants.UNRESOLVED_DEVICE_PAIRING_PHASES ->
            LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED
        else -> LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE
    }

    private fun presentDeviceAdmission(
        original: LocalSetupDeviceAdmissionOriginal,
        stage: LocalSetupDeviceAdmissionStage,
        outcome: LocalSetupDeviceAdmissionOutcome? = null,
        eventId: DomainId? = null,
    ) = host.change {
        it.copy(
            phase = LocalSetupPhase.DEVICE_ADMISSION,
            deviceAdmissions = deviceAdmissionList(it.deviceAdmissions, original),
            deviceAdmission = original.projection(stage, outcome, eventId),
            problem = null,
        )
    }

    fun deviceAdmissionList(
        list: LocalSetupDeviceAdmissions?,
        original: LocalSetupDeviceAdmissionOriginal,
    ): LocalSetupDeviceAdmissions? = list?.copy(
        unresolvedActionId = if (original.unresolvedAttempt ||
            original.phase in SetupCoordinatorConstants.UNRESOLVED_DEVICE_PAIRING_PHASES ||
            list.originals.none { it.originalActionId == original.actionId }) {
            original.actionId
        } else {
            list.unresolvedActionId?.takeIf { it != original.actionId }
        },
    )

    private fun deviceAdmissionAuthorityFailure(
        result: LocalCompanyAuthorityResult.Unavailable,
        original: LocalSetupDeviceAdmissionOriginal?,
    ) = host.change {
        it.copy(
            phase = LocalSetupPhase.DEVICE_ADMISSION,
            problem = authorityProblem(result),
            deviceAdmissions = original?.let { selected -> deviceAdmissionList(it.deviceAdmissions, selected) } ?: it.deviceAdmissions,
            deviceAdmission = original?.projection(deviceAdmissionUnresolvedStage(original), LocalSetupDeviceAdmissionOutcome.UNAVAILABLE),
        )
    }
}
