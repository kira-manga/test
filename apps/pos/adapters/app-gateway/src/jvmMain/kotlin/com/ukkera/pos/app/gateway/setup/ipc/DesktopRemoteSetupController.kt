package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.gateway.setup.LocalSetupPairingDocumentExportResult
import com.ukkera.pos.app.gateway.setup.LocalSetupPairingDocumentImportResult
import com.ukkera.pos.app.gateway.setup.LocalSetupPairingDocuments
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.rpc.LocalSetupPolicyTransferV1
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.types.DomainId
import java.io.Closeable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/**
 * UI-process setup controller for a desktop Master that runs as the OS service. Presentation only:
 * views come from the service coordinator, intents go back to it. Secret buffers are copied into
 * one outgoing frame and the caller's arrays are cleared immediately, as the contract requires.
 * A lost connection leaves a locked view; nothing here grants or caches authority.
 */
public class DesktopRemoteSetupController private constructor(
    private val connection: DesktopSetupIpcConnection,
    override val compositionProfile: LocalCompositionSdkProfileV1?,
    private val documents: LocalSetupPairingDocuments?,
    private val scope: CoroutineScope,
    public val employeeConsoleSupported: Boolean,
    private val maxPendingFrames: Int = DEFAULT_MAX_PENDING_FRAMES,
    private val maxPendingBytes: Long = DEFAULT_MAX_PENDING_BYTES,
) : LocalSetupController, Closeable {
    private data class QueuedFrame(val frame: DesktopSetupIpcWire.Frame, val bytes: Long)

    private val output = connection.dataOutput()
    private val input = connection.dataInput()
    private val view = MutableStateFlow(LocalSetupView(locked = true))
    private val live = MutableStateFlow(true)
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedFrame>()
    private var pendingBytes: Long = 0L
    private val wakeup = Channel<Unit>(Channel.CONFLATED)
    private val documentJob = SupervisorJob(scope.coroutineContext[Job])
    private val documentScope = CoroutineScope(scope.coroutineContext.minusKey(Job) + documentJob)
    @Volatile private var writerJob: Job? = null
    @Volatile private var readerJob: Job? = null
    private var lanDiscovery = IpcLanDiscoveryV2()
    override val state: StateFlow<LocalSetupView> = view.asStateFlow()
    /** False once the service connection ended; the screen should offer reconnecting. */
    public val connected: StateFlow<Boolean> = live.asStateFlow()
    /** Existing Master employee UI ports over this same authenticated, connection-owned stream. */
    public val employeeGateway: DesktopMasterEmployeeGateway = DesktopMasterEmployeeGateway(scope,
        { live.value && employeeConsoleSupported }, { frame -> enqueue(frame, disconnectOnSaturation = true) }, ::disconnect)

    private fun enqueue(frame: DesktopSetupIpcWire.Frame, disconnectOnSaturation: Boolean): Boolean {
        val method = when (val m = frame.message) {
            is IpcMessage.Command -> m.method
            is IpcMessage.EmployeeRequest -> m.method
            else -> m::class.simpleName.orEmpty()
        }
        val size = runCatching { DesktopSetupIpcWire.estimateBytes(frame) }.getOrElse { failure ->
            PosDiag.warn("desktop.ipc.client", "frame_size_estimate_failed", fields = mapOf("method" to method), error = failure)
            frame.clear()
            if (disconnectOnSaturation) disconnect()
            return false
        }
        var saturated = false
        val accepted = synchronized(queueLock) {
            if (!live.value) {
                false
            } else if (pendingQueue.size >= maxPendingFrames ||
                (pendingQueue.isNotEmpty() && pendingBytes + size > maxPendingBytes) ||
                size > maxPendingBytes
            ) {
                saturated = true
                false
            } else {
                pendingQueue.addLast(QueuedFrame(frame, size))
                pendingBytes += size
                true
            }
        }
        if (!accepted) {
            PosDiag.warn(
                component = "desktop.ipc.client",
                event = if (saturated) "ipc_queue_saturated" else "ipc_enqueue_dropped_closed",
                fields = mapOf("method" to method, "frameBytes" to size.toString()),
            )
            frame.clear()
            if (saturated && disconnectOnSaturation) disconnect()
            return false
        }
        wakeup.trySend(Unit)
        return true
    }

    private fun clearPendingQueue() {
        val abandoned = synchronized(queueLock) {
            val copy = pendingQueue.toList()
            pendingQueue.clear()
            pendingBytes = 0L
            copy
        }
        abandoned.forEach { it.frame.clear() }
    }

    internal fun pendingFrameCountForTesting(): Int = synchronized(queueLock) { pendingQueue.size }
    internal fun pendingByteCountForTesting(): Long = synchronized(queueLock) { pendingBytes }

    private fun start() {
        // Old services safely ignore these additive v1 commands; old clients receive no new messages.
        enqueue(DesktopSetupIpcWire.Frame(IpcMessage.Command("observeLanDiscoveryV2")), disconnectOnSaturation = true)
        enqueue(DesktopSetupIpcWire.Frame(IpcMessage.Command("observeEmployeeChangesV1")), disconnectOnSaturation = true)
        writerJob = scope.launch(Dispatchers.IO) {
            try {
                while (live.value) {
                    val next = synchronized(queueLock) {
                        if (pendingQueue.isEmpty()) null
                        else pendingQueue.removeFirst().also { pendingBytes -= it.bytes }
                    }
                    if (next == null) {
                        if (wakeup.receiveCatching().isClosed) break
                        continue
                    }
                    try {
                        if (live.value) runInterruptible { DesktopSetupIpcWire.write(output, next.frame) }
                    } catch (cancelled: CancellationException) {
                        disconnect()
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn("desktop.ipc.client", "writer_failed", error = failure)
                        disconnect()
                        break
                    } finally {
                        next.frame.clear()
                    }
                }
            } finally {
                clearPendingQueue()
            }
        }
        readerJob = scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val frame = runInterruptible { DesktopSetupIpcWire.read(input) }
                    frame.clear() // The service never sends secrets.
                    when (val message = frame.message) {
                        is IpcMessage.EmployeeReply -> employeeGateway.reply(message)
                        is IpcMessage.EmployeeBranchChange -> employeeGateway.onBranchChange(message.session, message.sequence)
                        is IpcMessage.View -> {
                            val actual = message.view.value()
                            if (actual.locked) lanDiscovery = IpcLanDiscoveryV2()
                            view.value = actual.copy(lan = lanDiscovery.applyTo(actual.lan))
                        }
                        is IpcMessage.LanDiscoveryV2 -> {
                            lanDiscovery = if (view.value.locked) IpcLanDiscoveryV2() else message.lan
                            view.value = view.value.copy(lan = lanDiscovery.applyTo(view.value.lan))
                        }
                        is IpcMessage.DocumentImport -> documentScope.launch { importDocument(message) }
                        is IpcMessage.DocumentExport -> documentScope.launch { exportDocument(message) }
                        else -> Unit
                    }
                }
            } catch (cancelled: CancellationException) {
                disconnect()
                throw cancelled
            } catch (failure: Throwable) {
                if (live.value) {
                    PosDiag.warn("desktop.ipc.client", "reader_disconnected", error = failure)
                }
                disconnect()
            }
        }
    }

    private suspend fun importDocument(request: IpcMessage.DocumentImport) {
        val reply = runCatching {
            val kind = LocalSetupPairingDocumentKind.valueOf(request.kind)
            when (val result = documents?.importDocument(kind) { live.value }) {
                is LocalSetupPairingDocumentImportResult.Completed -> {
                    val bytes = result.copyBytes()
                    try { IpcMessage.DocumentImported(request.id, "COMPLETED", DesktopSetupIpcWire.text(bytes)) } finally { bytes.fill(0) }
                }
                LocalSetupPairingDocumentImportResult.Cancelled -> IpcMessage.DocumentImported(request.id, "CANCELLED")
                else -> IpcMessage.DocumentImported(request.id, "UNAVAILABLE")
            }
        }.getOrElse { failure ->
            if (failure is CancellationException) throw failure
            PosDiag.warn(
                component = "desktop.ipc.client",
                event = "document_import_failed",
                fields = mapOf("kind" to request.kind),
                error = failure,
            )
            IpcMessage.DocumentImported(request.id, "UNAVAILABLE")
        }
        enqueue(DesktopSetupIpcWire.Frame(reply), disconnectOnSaturation = true)
    }

    private suspend fun exportDocument(request: IpcMessage.DocumentExport) {
        val outcome = runCatching {
            val kind = LocalSetupPairingDocumentKind.valueOf(request.kind)
            val bytes = DesktopSetupIpcWire.bytes(request.bytes)
            try {
                if (bytes == null || bytes.size !in 1..kind.maximumBytes) "UNAVAILABLE"
                else when (documents?.exportDocument(kind, bytes) { live.value }) {
                    LocalSetupPairingDocumentExportResult.Completed -> "COMPLETED"
                    LocalSetupPairingDocumentExportResult.Cancelled -> "CANCELLED"
                    else -> "UNAVAILABLE"
                }
            } finally { bytes?.fill(0) }
        }.getOrElse { failure ->
            if (failure is CancellationException) throw failure
            PosDiag.warn(
                component = "desktop.ipc.client",
                event = "document_export_failed",
                fields = mapOf("kind" to request.kind),
                error = failure,
            )
            "UNAVAILABLE"
        }
        enqueue(DesktopSetupIpcWire.Frame(IpcMessage.DocumentExported(request.id, outcome)), disconnectOnSaturation = true)
    }

    private fun disconnect() {
        if (!live.compareAndSet(true, false)) return
        employeeGateway.disconnect()
        view.value = LocalSetupView(locked = true)
        clearPendingQueue()
        wakeup.close()
        documentJob.cancel()
        runCatching { connection.close() }
        writerJob?.cancel()
        readerJob?.cancel()
    }

    override fun close(): Unit = disconnect()

    private fun send(command: IpcMessage.Command, vararg secrets: CharArray) {
        val copies = secrets.map { it.copyOf() }
        secrets.forEach { it.fill('\u0000') }
        val frame = DesktopSetupIpcWire.Frame(command.copy(secretCount = copies.size), copies)
        if (!enqueue(frame, disconnectOnSaturation = true)) {
            PosDiag.warn("desktop.ipc.client", "command_send_rejected", fields = mapOf("method" to command.method))
        }
    }
    private fun call(method: String) = send(IpcMessage.Command(method))
    private fun call(method: String, id: DomainId) = send(IpcMessage.Command(method, id = id.value))

    override fun chooseNewLocalCompany(): Unit = call("chooseNewLocalCompany")
    override fun inspectOriginalCompany(): Unit = call("inspectOriginalCompany")
    override fun resumeOriginalCompany(): Unit = call("resumeOriginalCompany")
    override fun inspectOriginalInstallation(): Unit = call("inspectOriginalInstallation")
    override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput): Unit = send(IpcMessage.Command("prepareNewLocalCompany",
        newCompany = IpcNewCompany(input.companyName, input.installerName, input.installerLogin, input.headName, input.headLogin,
            input.protection.name)))
    override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray): Unit =
        send(IpcMessage.Command("completeNewLocalCompany", id = reviewId.value), installerSecret, headSecret)
    override fun createStoreWithSingleOwner(
        input: com.ukkera.pos.app.setup.LocalSetupQuickBranchInput,
        ownerPassword: CharArray,
    ): Unit = send(IpcMessage.Command("createStoreWithSingleOwner", quickBranch = IpcQuickBranch.of(input)), ownerPassword)
    override fun approveDeviceAdmissionWithCustody(reviewId: DomainId): Unit =
        call("approveDeviceAdmissionWithCustody", reviewId)
    override fun refreshPendingEmployeeRegistrations(): Unit =
        call("refreshPendingEmployeeRegistrations")
    override fun clearClientEmployeeRegistration(): Unit =
        call("clearClientEmployeeRegistration")
    override fun setBranchOperatingMode(mode: LocalBranchOperatingMode): Unit =
        send(IpcMessage.Command("setBranchOperatingMode", kind = mode.name))
    override fun completeOwnerOnboarding(mode: LocalBranchOperatingMode?): Unit =
        send(IpcMessage.Command("completeOwnerOnboarding", kind = mode?.name))
    override fun refreshExistingLocalRoleState(): Unit =
        call("refreshExistingLocalRoleState")
    override fun resetLocalDeviceRole(allowActiveReset: Boolean, openClientAfter: Boolean): Unit =
        send(
            IpcMessage.Command(
                method = "resetLocalDeviceRole",
                number = if (allowActiveReset) 1L else 0L,
                text = if (openClientAfter) "client" else "choose",
            ),
        )
    override fun approvePendingEmployeeRegistration(
        requestId: DomainId,
        approvedActions: Set<com.ukkera.pos.security.SecurityAction>,
    ): Unit = send(IpcMessage.Command("approvePendingEmployeeRegistration", id = requestId.value, actions = approvedActions.map { it.name }.sorted()))
    override fun rejectPendingEmployeeRegistration(requestId: DomainId): Unit =
        call("rejectPendingEmployeeRegistration", requestId)
    override fun submitClientEmployeeRegistration(
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: com.ukkera.pos.app.setup.LocalEmployeeRolePreset,
        requestedActions: Set<com.ukkera.pos.security.SecurityAction>,
        sourceDeviceName: String,
    ): Unit = send(
        IpcMessage.Command(
            method = "submitClientEmployeeRegistration",
            text = displayName,
            text2 = login,
            kind = requestedRole.name,
            payload = sourceDeviceName,
            actions = requestedActions.map { it.name }.sorted(),
        ),
        password,
    )
    override fun prepareOriginalBranch(branchName: String): Unit = send(IpcMessage.Command("prepareOriginalBranch", text = branchName))
    override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray): Unit =
        send(IpcMessage.Command("issueOriginalBranch", id = reviewId.value), installerSecret)
    override fun prepareOriginalNativeTarget(): Unit = call("prepareOriginalNativeTarget")
    override fun openOriginalFirstAccount(): Unit = call("openOriginalFirstAccount")
    override fun prepareFirstAccount(input: LocalSetupFirstAccountInput): Unit = send(IpcMessage.Command("prepareFirstAccount",
        payload = LocalSetupPolicyTransferV1.encodeAccount(input.account), number = input.authorityEpoch.value))
    override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray): Unit =
        send(IpcMessage.Command("installFirstAccount", id = reviewId.value), headSecret, employeePassword)
    override fun resumeOriginalInstallationAcknowledgement(): Unit = call("resumeOriginalInstallationAcknowledgement")
    override fun enrollOriginalLocalClient(): Unit = call("enrollOriginalLocalClient")
    override fun continueOriginalLocalClientEnrollment(): Unit = call("continueOriginalLocalClientEnrollment")
    override fun reconnectOriginalLocalClient(): Unit = call("reconnectOriginalLocalClient")
    override fun recoverOriginalLocalClientWrites(): Unit = call("recoverOriginalLocalClientWrites")
    override fun openEmployeeEnrollment(): Unit = call("openEmployeeEnrollment")
    override fun closeEmployeeEnrollment(): Unit = call("closeEmployeeEnrollment")
    override fun beginEmployeeEnrollment(): Unit = call("beginEmployeeEnrollment")
    override fun inspectEmployeeEnrollment(originalRequestId: DomainId): Unit = call("inspectEmployeeEnrollment", originalRequestId)
    override fun prepareEmployeeEnrollment(account: LocalAccountProvisioning): Unit =
        send(IpcMessage.Command("prepareEmployeeEnrollment", payload = LocalSetupPolicyTransferV1.encodeAccount(account)))
    override fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray): Unit =
        send(IpcMessage.Command("approveEmployeeEnrollment", id = reviewId.value), headSecret)
    override fun approveEmployeeEnrollmentWithCustody(reviewId: DomainId): Unit =
        call("approveEmployeeEnrollmentWithCustody", reviewId)
    override fun enrollApprovedEmployee(reviewId: DomainId, employeePassword: CharArray): Unit =
        send(IpcMessage.Command("enrollApprovedEmployee", id = reviewId.value), employeePassword)
    override fun enrollEmployeeIntentJournal(reviewId: DomainId): Unit = call("enrollEmployeeIntentJournal", reviewId)
    override fun reopenEmployeeIntentJournal(reviewId: DomainId): Unit = call("reopenEmployeeIntentJournal", reviewId)
    override fun recoverEmployeeIntentJournalWrites(reviewId: DomainId): Unit = call("recoverEmployeeIntentJournalWrites", reviewId)
    override fun finishEmployeeEnrollment(reviewId: DomainId): Unit = call("finishEmployeeEnrollment", reviewId)
    override fun openEmployeePolicies(): Unit = call("openEmployeePolicies")
    override fun openEmployeePolicies(target: LocalSetupEmployeePolicyTarget): Unit =
        send(IpcMessage.Command("openEmployeePoliciesFor", policyTarget = IpcPolicyTarget.of(target)))
    override fun closeEmployeePolicies(): Unit = call("closeEmployeePolicies")
    override fun beginEmployeePolicy(): Unit = call("beginEmployeePolicy")
    override fun inspectEmployeePolicy(originalRequestId: DomainId): Unit = call("inspectEmployeePolicy", originalRequestId)
    override fun prepareEmployeePolicy(reviewId: DomainId, nextPolicy: ActivatedLocalPolicy): Unit = send(IpcMessage.Command(
        "prepareEmployeePolicy", id = reviewId.value, payload = LocalSetupPolicyTransferV1.encodePolicy(nextPolicy)))
    override fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray): Unit =
        send(IpcMessage.Command("approveEmployeePolicy", id = reviewId.value), headSecret)
    override fun approveEmployeePolicyWithCustody(reviewId: DomainId): Unit =
        call("approveEmployeePolicyWithCustody", reviewId)
    override fun activateApprovedEmployeePolicy(reviewId: DomainId): Unit = call("activateApprovedEmployeePolicy", reviewId)
    override fun lookupEmployeePolicy(reviewId: DomainId): Unit = call("lookupEmployeePolicy", reviewId)
    override fun finishEmployeePolicy(reviewId: DomainId): Unit = call("finishEmployeePolicy", reviewId)
    override fun openDeviceAdmissions(): Unit = call("openDeviceAdmissions")
    override fun beginDeviceReadmission(deviceId: DomainId, mode: com.ukkera.pos.security.LocalDeviceReadmissionModeV1): Unit =
        send(IpcMessage.Command("beginDeviceReadmission", id = deviceId.value, kind = mode.name))
    override fun inspectDeviceAdmission(originalActionId: DomainId): Unit = call("inspectDeviceAdmission", originalActionId)
    override fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray): Unit =
        send(IpcMessage.Command("approveDeviceAdmission", id = reviewId.value), headSecret)
    override fun admitApprovedDevice(reviewId: DomainId): Unit = call("admitApprovedDevice", reviewId)
    override fun lookupDeviceAdmission(reviewId: DomainId): Unit = call("lookupDeviceAdmission", reviewId)
    override fun closeDeviceAdmissions(): Unit = call("closeDeviceAdmissions")
    override fun openFreshDevicePairing(): Unit = call("openFreshDevicePairing")
    override fun beginFreshDevicePairing(): Unit = call("beginFreshDevicePairing")
    override fun inspectFreshDevicePairing(originalRequestId: DomainId): Unit = call("inspectFreshDevicePairing", originalRequestId)
    override fun importFreshDeviceIdentity(reviewId: DomainId): Unit = call("importFreshDeviceIdentity", reviewId)
    override fun prepareFreshDeviceChallenge(reviewId: DomainId): Unit = call("prepareFreshDeviceChallenge", reviewId)
    override fun importFreshDevicePossession(reviewId: DomainId): Unit = call("importFreshDevicePossession", reviewId)
    override fun proveFreshDeviceTarget(reviewId: DomainId): Unit = call("proveFreshDeviceTarget", reviewId)
    override fun reviewUnsignedDevicePairingRetirement(reviewId: DomainId): Unit = call("reviewUnsignedDevicePairingRetirement", reviewId)
    override fun retireUnsignedDevicePairing(reviewId: DomainId): Unit = call("retireUnsignedDevicePairing", reviewId)
    override fun exportFreshDeviceDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind): Unit =
        send(IpcMessage.Command("exportFreshDeviceDocument", id = reviewId.value, kind = kind.name))
    override fun recoverFreshDevicePairing(reviewId: DomainId): Unit = call("recoverFreshDevicePairing", reviewId)
    override fun handoffFreshDeviceAdmission(reviewId: DomainId): Unit = call("handoffFreshDeviceAdmission", reviewId)
    override fun closeFreshDevicePairing(): Unit = call("closeFreshDevicePairing")
    override fun startLanPairingCourier(bindAddress: String): Unit =
        send(IpcMessage.Command("startLanPairingCourier", text = bindAddress))
    override fun stopLanPairingCourier(): Unit = call("stopLanPairingCourier")
    override fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId): Unit =
        call("receiveFreshDeviceIdentityFromLan", reviewId)
    override fun publishFreshDeviceChallengeToLan(reviewId: DomainId): Unit =
        call("publishFreshDeviceChallengeToLan", reviewId)
    override fun receiveFreshDevicePossessionFromLan(reviewId: DomainId): Unit =
        call("receiveFreshDevicePossessionFromLan", reviewId)
    override fun publishApprovedPairingMasterToLan(reviewId: DomainId): Unit =
        call("publishApprovedPairingMasterToLan", reviewId)
    override fun startLanHost(input: LocalSetupLanInput): Unit = send(IpcMessage.Command(
        if (input.advertiseHost) "startLanHostV2" else "startLanHost", lan = IpcLanInput.of(input),
        number = if (input.advertiseHost) 1L else null))
    override fun reopenOperationalMasterForLanHost(): Unit = call("reopenOperationalMasterForLanHost")
    override fun refreshLanNetworks(): Unit = call("refreshLanNetworks")
    override fun refreshLanAttachment(): Unit = call("refreshLanAttachment")
    override fun closeLanAttachment(): Unit = call("closeLanAttachment")
    override fun refreshOriginalStatus(): Unit = call("refreshOriginalStatus")
    override fun refreshMasterBackups(): Unit = call("refreshMasterBackups")
    override fun createMasterBackup(): Unit = call("createMasterBackup")
    override fun verifyMasterBackup(backupId: DomainId): Unit = call("verifyMasterBackup", backupId)
    override fun restoreMasterBackup(backupId: DomainId): Unit = call("restoreMasterBackup", backupId)
    override fun refreshStorageMaintenance(): Unit = call("refreshStorageMaintenance")
    override fun runStorageCompactionNow(): Unit = call("runStorageCompactionNow")
    override fun pruneClientArchiveNow(): Unit = call("pruneClientArchiveNow")
    override fun authenticateAndStopLocalMaster(login: String, password: CharArray): Unit =
        send(IpcMessage.Command("authenticateAndStopLocalMaster", text = login), password)
    override fun authenticateAndResumeLocalMaster(login: String, password: CharArray): Unit =
        send(IpcMessage.Command("authenticateAndResumeLocalMaster", text = login), password)
    override fun lockPresentation(): Unit = call("lockPresentation")
    override fun resumePresentation(): Unit = call("resumePresentation")

    public companion object {
        internal const val DEFAULT_MAX_PENDING_FRAMES: Int = 64
        internal const val DEFAULT_MAX_PENDING_BYTES: Long = 4L * 1024 * 1024

        /** Reads the service hello before returning; any malformed peer is closed. */
        public fun connect(connection: DesktopSetupIpcConnection, documents: LocalSetupPairingDocuments?,
            scope: CoroutineScope): DesktopRemoteSetupController = connect(connection, documents, scope, expected = null)

        /** The installed Master console binds its explicit mode selection before opening the controller. */
        public fun connectMaster(connection: DesktopSetupIpcConnection, documents: LocalSetupPairingDocuments?,
            scope: CoroutineScope, expected: LocalCompositionSdkProfileV1): DesktopRemoteSetupController =
            connect(connection, documents, scope, expected)

        internal fun connectForTesting(
            connection: DesktopSetupIpcConnection,
            documents: LocalSetupPairingDocuments?,
            scope: CoroutineScope,
            maxPendingFrames: Int = DEFAULT_MAX_PENDING_FRAMES,
            maxPendingBytes: Long = DEFAULT_MAX_PENDING_BYTES,
        ): DesktopRemoteSetupController = connect(
            connection = connection,
            documents = documents,
            scope = scope,
            expected = null,
            maxPendingFrames = maxPendingFrames,
            maxPendingBytes = maxPendingBytes,
        )

        private fun connect(
            connection: DesktopSetupIpcConnection,
            documents: LocalSetupPairingDocuments?,
            scope: CoroutineScope,
            expected: LocalCompositionSdkProfileV1?,
            maxPendingFrames: Int = DEFAULT_MAX_PENDING_FRAMES,
            maxPendingBytes: Long = DEFAULT_MAX_PENDING_BYTES,
        ): DesktopRemoteSetupController {
            try {
                val frame = DesktopSetupIpcWire.read(connection.dataInputOnce())
                frame.clear()
                val hello = frame.message as? IpcMessage.Hello ?: error("Unexpected setup service greeting")
                val profile = when {
                    hello.trainingSlot != null -> LocalTrainingSdkProfileV1(LocalTrainingCompositionSlot.valueOf(hello.trainingSlot))
                    hello.master -> LocalMasterSdkProfileV1
                    else -> null
                }
                check(expected == null || hello.master && profile == expected) { "Unexpected Master setup profile" }
                return DesktopRemoteSetupController(
                    connection = connection,
                    compositionProfile = profile,
                    documents = documents,
                    scope = scope,
                    employeeConsoleSupported = hello.employeeProtocol == 1,
                    maxPendingFrames = maxPendingFrames,
                    maxPendingBytes = maxPendingBytes,
                ).also { it.start() }
            } catch (failure: Throwable) { connection.close(); throw failure }
        }
    }
}

/** Unbuffered single read so no bytes after the greeting are swallowed by a discarded buffer. */
private fun DesktopSetupIpcConnection.dataInputOnce() = java.io.DataInputStream(input)
