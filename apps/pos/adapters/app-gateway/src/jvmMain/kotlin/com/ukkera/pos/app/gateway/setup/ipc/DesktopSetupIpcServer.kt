package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.gateway.setup.LocalSetupPairingDocumentExportResult
import com.ukkera.pos.app.gateway.setup.LocalSetupPairingDocumentImportResult
import com.ukkera.pos.app.gateway.setup.LocalSetupPairingDocuments
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.rpc.LocalSetupPolicyTransferV1
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.io.Closeable
import java.io.DataOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pairing-document bridge for the service-hosted coordinator: file choice/writing happens in the
 * connected UI process; only bounded bytes cross. No connected UI means UNAVAILABLE, never a default.
 */
public class DesktopSetupIpcDocuments : LocalSetupPairingDocuments {
    private val ids = AtomicLong()
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<IpcMessage>>()
    @Volatile private var peer: ((IpcMessage) -> Unit)? = null

    internal fun attach(send: (IpcMessage) -> Unit) { peer = send }
    internal fun detach() {
        peer = null
        pending.values.forEach { it.complete(IpcMessage.DocumentExported(-1, "UNAVAILABLE")) }
        pending.clear()
    }
    internal fun complete(id: Long, reply: IpcMessage) { pending.remove(id)?.complete(reply) }

    private suspend fun request(build: (Long) -> IpcMessage): IpcMessage? {
        val send = peer ?: return null
        val id = ids.incrementAndGet()
        val reply = CompletableDeferred<IpcMessage>().also { pending[id] = it }
        try {
            send(build(id))
            return withTimeoutOrNull(DOCUMENT_TIMEOUT_MILLIS) { reply.await() }
        } catch (_: IOException) {
            return null
        } finally { pending.remove(id) }
    }

    override suspend fun importDocument(kind: LocalSetupPairingDocumentKind, isCurrent: () -> Boolean): LocalSetupPairingDocumentImportResult {
        val reply = request { IpcMessage.DocumentImport(it, kind.name) } as? IpcMessage.DocumentImported
            ?: return LocalSetupPairingDocumentImportResult.Unavailable()
        if (!isCurrent()) return LocalSetupPairingDocumentImportResult.Unavailable()
        return when (reply.outcome) {
            "COMPLETED" -> {
                val bytes = DesktopSetupIpcWire.bytes(reply.bytes) ?: return LocalSetupPairingDocumentImportResult.Unavailable()
                try {
                    if (bytes.size !in 1..kind.maximumBytes) LocalSetupPairingDocumentImportResult.Unavailable()
                    else LocalSetupPairingDocumentImportResult.Completed(kind, bytes)
                } finally { bytes.fill(0) }
            }
            "CANCELLED" -> LocalSetupPairingDocumentImportResult.Cancelled
            else -> LocalSetupPairingDocumentImportResult.Unavailable()
        }
    }

    override suspend fun exportDocument(kind: LocalSetupPairingDocumentKind, bytes: ByteArray,
        isCurrent: () -> Boolean): LocalSetupPairingDocumentExportResult {
        require(bytes.size in 1..kind.maximumBytes)
        val text = requireNotNull(DesktopSetupIpcWire.text(bytes))
        val reply = request { IpcMessage.DocumentExport(it, kind.name, text) } as? IpcMessage.DocumentExported
            ?: return LocalSetupPairingDocumentExportResult.Unavailable()
        return when (reply.outcome) {
            "COMPLETED" -> LocalSetupPairingDocumentExportResult.Completed
            "CANCELLED" -> LocalSetupPairingDocumentExportResult.Cancelled
            else -> LocalSetupPairingDocumentExportResult.Unavailable()
        }
    }

    private companion object { const val DOCUMENT_TIMEOUT_MILLIS = 10L * 60_000L }
}

/**
 * Service side of the setup console. Serves one UI peer at a time over an OS-restricted endpoint and
 * forwards its intents to the service-owned coordinator. The peer is presentation only: all
 * authority stays in the coordinator's native owners and the named head/installer secrets.
 * Fresh-target (Client-role) intents are refused here; the service is never a LAN Client.
 */
public class DesktopSetupIpcServer(
    private val controller: LocalSetupController,
    private val documents: DesktopSetupIpcDocuments,
    private val scope: CoroutineScope,
    private val employeeGateway: com.ukkera.pos.app.BranchUiGateway? = null,
    private val onUnexpectedSessionFailure: (Throwable) -> Unit = {},
    private val requireSignedInManagerForCustody: Boolean = false,
) : Closeable {
    @Volatile private var endpoint: DesktopSetupIpcEndpoint? = null
    private val retainedConnections = LinkedHashSet<DesktopSetupIpcConnection>()
    @Volatile private var closing: Boolean = false
    private var job: Job? = null

    internal fun activeServerChildCountForTesting(): Int = synchronized(this) { job?.children?.count() ?: 0 }

    @Synchronized public fun serve(listener: DesktopSetupIpcEndpoint) {
        check(endpoint == null && retainedConnections.isEmpty() && job == null && !closing)
        endpoint = listener
        job = scope.launch(Dispatchers.IO) {
            var acceptFailureStreak = 0
            while (isActive && !closing) {
                val connection = runCatching {
                    runInterruptible {
                        listener.accept().also { accepted ->
                            // Register ownership immediately inside runInterruptible before any
                            // cancellation check on return can unwind and drop an accepted handle.
                            synchronized(this@DesktopSetupIpcServer) {
                                retainedConnections.add(accepted)
                            }
                        }
                    }
                }.getOrElse { failure ->
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    if (closing || endpoint == null) return@launch
                    acceptFailureStreak = (acceptFailureStreak + 1).coerceAtMost(8)
                    val backoffMs = (50L shl (acceptFailureStreak - 1)).coerceAtMost(2_000L)
                    PosDiag.warn(
                        component = "desktop.ipc.server",
                        event = "accept_failed_backoff",
                        fields = mapOf("streak" to acceptFailureStreak.toString(), "backoffMs" to backoffMs.toString()),
                        error = failure,
                    )
                    delay(backoffMs)
                    continue
                }
                acceptFailureStreak = 0
                val alreadyClosed = synchronized(this@DesktopSetupIpcServer) {
                    closing || endpoint == null
                }
                if (alreadyClosed) {
                    try {
                        connection.close()
                        synchronized(this@DesktopSetupIpcServer) { retainedConnections.remove(connection) }
                    } catch (_: Throwable) {
                        // Retain ownership in retainedConnections so closeAndJoin()/stop() observes
                        // the failure and a subsequent stop retry can finish closing the peer handle.
                    }
                    return@launch
                }
                var sessionFailure: Throwable? = null
                try {
                    session(connection)
                } catch (failure: Throwable) {
                    sessionFailure = failure
                }
                var closeFailure: Throwable? = null
                try {
                    connection.close()
                    synchronized(this@DesktopSetupIpcServer) { retainedConnections.remove(connection) }
                } catch (failure: Throwable) {
                    closeFailure = failure
                }
                when (val failure = sessionFailure) {
                    is kotlinx.coroutines.CancellationException -> {
                        if (closeFailure != null) failure.addSuppressed(closeFailure)
                        throw failure
                    }
                    is IOException -> {
                        // Normal peer disconnect / EOF / broken pipe is contained to this connection;
                        // still surface any unexpected non-IOException failure from connection.close().
                        when (val cf = closeFailure) {
                            is kotlinx.coroutines.CancellationException -> throw cf
                            is IOException, null -> Unit
                            is Exception -> onUnexpectedSessionFailure(cf)
                            else -> throw cf
                        }
                    }
                    is Exception -> {
                        if (closeFailure != null) failure.addSuppressed(closeFailure)
                        PosDiag.warn("desktop.ipc.server", "session_exception", error = failure)
                        onUnexpectedSessionFailure(failure)
                    }
                    null -> when (val cf = closeFailure) {
                        is kotlinx.coroutines.CancellationException -> throw cf
                        is IOException, null -> {
                            // Peer close I/O failure stays retained in retainedConnections for shutdown retry.
                        }
                        is Exception -> onUnexpectedSessionFailure(cf)
                        else -> throw cf
                    }
                    else -> {
                        if (closeFailure != null) failure.addSuppressed(closeFailure)
                        throw failure
                    }
                }
            }
        }
    }

    private suspend fun session(connection: DesktopSetupIpcConnection) = kotlinx.coroutines.coroutineScope {
        val output = connection.dataOutput()
        val input = connection.dataInput()
        val send: (IpcMessage) -> Unit = { message -> DesktopSetupIpcWire.write(output, DesktopSetupIpcWire.Frame(message)) }
        val employeeChangesOptIn = java.util.concurrent.atomic.AtomicBoolean(false)
        val branchChanges = Channel<Pair<String, Long>>(Channel.CONFLATED)
        val employee = DesktopMasterEmployeeService(
            gateway = employeeGateway,
            scope = this,
            onBranchChange = { sessionId, seq ->
                if (employeeChangesOptIn.get()) {
                    branchChanges.trySend(sessionId to seq)
                }
            },
        )
        val lanDiscoveryExtension = java.util.concurrent.atomic.AtomicBoolean(false)
        val profile = controller.compositionProfile
        send(IpcMessage.Hello((profile as? LocalTrainingSdkProfileV1)?.slot?.name, master = profile != null,
            employeeProtocol = if (employeeGateway != null) 1 else null))
        documents.attach(send)
        val views = launch(Dispatchers.IO) {
            try {
                controller.state.collect {
                    send(IpcMessage.View(IpcView.of(it)))
                    if (lanDiscoveryExtension.get()) send(IpcMessage.LanDiscoveryV2(IpcLanDiscoveryV2.of(it.lan)))
                }
            } catch (io: IOException) {
                PosDiag.info(
                    component = "desktop.ipc.server",
                    event = "view_stream_peer_disconnected",
                    fields = mapOf("reason" to (io::class.simpleName ?: "IOException")),
                )
                // Bind peer disconnect during view writes strictly to this IPC connection.
                runCatching { connection.close() }
            }
        }
        val employeeChangePushes = launch(Dispatchers.IO) {
            try {
                for ((sessionId, seq) in branchChanges) {
                    if (employeeChangesOptIn.get()) {
                        send(IpcMessage.EmployeeBranchChange(sessionId, seq))
                    }
                }
            } catch (io: IOException) {
                PosDiag.info(
                    component = "desktop.ipc.server",
                    event = "employee_change_stream_peer_disconnected",
                    fields = mapOf("reason" to (io::class.simpleName ?: "IOException")),
                )
                runCatching { connection.close() }
            }
        }
        try {
            while (true) {
                val frame = runInterruptible { DesktopSetupIpcWire.read(input) }
                try {
                    when (val message = frame.message) {
                        is IpcMessage.EmployeeRequest -> send(employee.request(message, frame))
                        is IpcMessage.Command -> try {
                            if (message.method == "observeLanDiscoveryV2") {
                                require(message.secretCount == 0 && frame.secrets.isEmpty())
                                lanDiscoveryExtension.set(true)
                                send(IpcMessage.LanDiscoveryV2(IpcLanDiscoveryV2.of(controller.state.value.lan)))
                            } else if (message.method == "observeEmployeeChangesV1") {
                                require(message.secretCount == 0 && frame.secrets.isEmpty())
                                employeeChangesOptIn.set(true)
                                employee.currentBranchChangeSnapshot()?.let { (sessionId, seq) ->
                                    branchChanges.trySend(sessionId to seq)
                                }
                            } else dispatch(message, frame, employee)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (io: IOException) {
                            throw io
                        } catch (unexpected: Exception) {
                            PosDiag.warn(
                                component = "desktop.ipc.server",
                                event = "command_dispatch_exception",
                                fields = mapOf("method" to message.method),
                                error = unexpected,
                            )
                            onUnexpectedSessionFailure(unexpected)
                        }
                        is IpcMessage.DocumentImported -> documents.complete(message.id, message)
                        is IpcMessage.DocumentExported -> documents.complete(message.id, message)
                        else -> return@coroutineScope // A UI peer never sends service messages.
                    }
                } finally { frame.clear() }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { connection.close() }
                employee.close()
                branchChanges.close()
                runCatching { employee.retireConnection() }
                documents.detach()
                employeeChangePushes.cancelAndJoin()
                views.cancelAndJoin()
                // Disconnection locks presentation only; owned native work continues in the service.
                runCatching { controller.lockPresentation() }
            }
        }
    }

    private suspend fun dispatch(
        c: IpcMessage.Command,
        frame: DesktopSetupIpcWire.Frame,
        employee: DesktopMasterEmployeeService,
    ) {
        require(c.secretCount == frame.secrets.size)
        fun id() = DomainId(requireNotNull(c.id))
        fun secret(i: Int) = frame.secret(i).copyOf() // The controller owns and clears its transfer copy.
        val custodyRequiredArea = CUSTODY_REQUIRED_AREA[c.method]
        if (custodyRequiredArea != null && employeeGateway != null) {
            val authorized = if (c.secretCount == 1 && !c.text.isNullOrBlank()) {
                employee.authenticateManagerCredentials(c.text, secret(0), custodyRequiredArea)
            } else {
                employee.verifyCustodyAuthority(
                    requiredArea = custodyRequiredArea,
                    requireSignedIn = requireSignedInManagerForCustody,
                )
            }
            if (!authorized) {
                PosDiag.warn(
                    component = "desktop.ipc.server",
                    event = "custody_action_denied",
                    fields = mapOf("method" to c.method, "requiredArea" to custodyRequiredArea.name),
                )
                return
            }
        }
        val s = controller
        when (c.method) {
            in NO_ARGUMENT -> noArgument(c.method)
            in ID_ARGUMENT -> idArgument(c.method, id())
            "prepareNewLocalCompany" -> requireNotNull(c.newCompany).let {
                s.prepareNewLocalCompany(LocalSetupNewCompanyInput(it.companyName, it.installerName, it.installerLogin,
                    it.headName, it.headLogin, SelfOwnedKeyProtectionV1.valueOf(it.protection)))
            }
            "completeNewLocalCompany" -> s.completeNewLocalCompany(id(), secret(0), secret(1))
            "createStoreWithSingleOwner" -> s.createStoreWithSingleOwner(requireNotNull(c.quickBranch).value(), secret(0))
            "approvePendingEmployeeRegistration" -> s.approvePendingEmployeeRegistration(
                id(),
                c.actions.orEmpty().map { com.ukkera.pos.security.SecurityAction.valueOf(it) }.toSet(),
            )
            "submitClientEmployeeRegistration" -> s.submitClientEmployeeRegistration(
                displayName = requireNotNull(c.text),
                login = requireNotNull(c.text2),
                password = secret(0),
                requestedRole = com.ukkera.pos.app.setup.LocalEmployeeRolePreset.valueOf(requireNotNull(c.kind)),
                requestedActions = c.actions.orEmpty().map { com.ukkera.pos.security.SecurityAction.valueOf(it) }.toSet(),
                sourceDeviceName = c.payload.orEmpty(),
            )
            "prepareOriginalBranch" -> s.prepareOriginalBranch(requireNotNull(c.text))
            "issueOriginalBranch" -> s.issueOriginalBranch(id(), secret(0))
            "prepareFirstAccount" -> s.prepareFirstAccount(LocalSetupFirstAccountInput(
                LocalSetupPolicyTransferV1.decodeAccount(requireNotNull(c.payload)), Revision(requireNotNull(c.number))))
            "installFirstAccount" -> s.installFirstAccount(id(), secret(0), secret(1))
            "prepareEmployeeEnrollment" -> s.prepareEmployeeEnrollment(LocalSetupPolicyTransferV1.decodeAccount(requireNotNull(c.payload)))
            "approveEmployeeEnrollment" -> s.approveEmployeeEnrollment(id(), secret(0))
            "enrollApprovedEmployee" -> s.enrollApprovedEmployee(id(), secret(0))
            "openEmployeePoliciesFor" -> s.openEmployeePolicies(requireNotNull(c.policyTarget).value())
            "prepareEmployeePolicy" -> s.prepareEmployeePolicy(id(), LocalSetupPolicyTransferV1.decodePolicy(requireNotNull(c.payload)))
            "approveEmployeePolicy" -> s.approveEmployeePolicy(id(), secret(0))
            "beginDeviceReadmission" -> s.beginDeviceReadmission(id(),
                com.ukkera.pos.security.LocalDeviceReadmissionModeV1.valueOf(requireNotNull(c.kind)))
            "approveDeviceAdmission" -> s.approveDeviceAdmission(id(), secret(0))
            "exportFreshDeviceDocument" -> s.exportFreshDeviceDocument(id(), LocalSetupPairingDocumentKind.valueOf(requireNotNull(c.kind)))
            "startLanPairingCourier" -> s.startLanPairingCourier(requireNotNull(c.text))
            "startLanHost" -> s.startLanHost(requireNotNull(c.lan).value())
            "startLanHostV2" -> {
                require(c.number == 0L || c.number == 1L)
                s.startLanHost(requireNotNull(c.lan).value(advertiseHost = c.number == 1L))
            }
            "authenticateAndStopLocalMaster" -> s.authenticateAndStopLocalMaster(requireNotNull(c.text), secret(0))
            "authenticateAndResumeLocalMaster" -> s.authenticateAndResumeLocalMaster(requireNotNull(c.text), secret(0))
            "resetLocalDeviceRole" -> s.resetLocalDeviceRole(
                allowActiveReset = c.number == 1L,
                openClientAfter = c.text == "client",
            )
            "setBranchOperatingMode" -> s.setBranchOperatingMode(
                LocalBranchOperatingMode.valueOf(requireNotNull(c.kind)),
            )
            "completeOwnerOnboarding" -> s.completeOwnerOnboarding(
                c.kind?.let { LocalBranchOperatingMode.valueOf(it) },
            )
            else -> Unit // Unknown or Client-role intent: refused without effect.
        }
    }

    private fun noArgument(method: String) {
        val s = controller
        when (method) {
            "chooseNewLocalCompany" -> s.chooseNewLocalCompany()
            "inspectOriginalCompany" -> s.inspectOriginalCompany()
            "resumeOriginalCompany" -> s.resumeOriginalCompany()
            "inspectOriginalInstallation" -> s.inspectOriginalInstallation()
            "prepareOriginalNativeTarget" -> s.prepareOriginalNativeTarget()
            "openOriginalFirstAccount" -> s.openOriginalFirstAccount()
            "resumeOriginalInstallationAcknowledgement" -> s.resumeOriginalInstallationAcknowledgement()
            "enrollOriginalLocalClient" -> s.enrollOriginalLocalClient()
            "continueOriginalLocalClientEnrollment" -> s.continueOriginalLocalClientEnrollment()
            "reconnectOriginalLocalClient" -> s.reconnectOriginalLocalClient()
            "recoverOriginalLocalClientWrites" -> s.recoverOriginalLocalClientWrites()
            "openEmployeeEnrollment" -> s.openEmployeeEnrollment()
            "closeEmployeeEnrollment" -> s.closeEmployeeEnrollment()
            "beginEmployeeEnrollment" -> s.beginEmployeeEnrollment()
            "openEmployeePolicies" -> s.openEmployeePolicies()
            "closeEmployeePolicies" -> s.closeEmployeePolicies()
            "beginEmployeePolicy" -> s.beginEmployeePolicy()
            "openDeviceAdmissions" -> s.openDeviceAdmissions()
            "closeDeviceAdmissions" -> s.closeDeviceAdmissions()
            "openFreshDevicePairing" -> s.openFreshDevicePairing()
            "beginFreshDevicePairing" -> s.beginFreshDevicePairing()
            "closeFreshDevicePairing" -> s.closeFreshDevicePairing()
            "stopLanPairingCourier" -> s.stopLanPairingCourier()
            "reopenOperationalMasterForLanHost" -> s.reopenOperationalMasterForLanHost()
            "refreshLanAttachment" -> s.refreshLanAttachment()
            "refreshLanNetworks" -> s.refreshLanNetworks()
            "closeLanAttachment" -> s.closeLanAttachment()
            "refreshOriginalStatus" -> s.refreshOriginalStatus()
            "lockPresentation" -> s.lockPresentation()
            "resumePresentation" -> s.resumePresentation()
            "refreshMasterBackups" -> s.refreshMasterBackups()
            "createMasterBackup" -> s.createMasterBackup()
            "refreshStorageMaintenance" -> s.refreshStorageMaintenance()
            "runStorageCompactionNow" -> s.runStorageCompactionNow()
            "pruneClientArchiveNow" -> s.pruneClientArchiveNow()
            "refreshPendingEmployeeRegistrations" -> s.refreshPendingEmployeeRegistrations()
            "clearClientEmployeeRegistration" -> s.clearClientEmployeeRegistration()
            "refreshExistingLocalRoleState" -> s.refreshExistingLocalRoleState()
        }
    }

    private fun idArgument(method: String, id: DomainId) {
        val s = controller
        when (method) {
            "approveDeviceAdmissionWithCustody" -> s.approveDeviceAdmissionWithCustody(id)
            "approveEmployeeEnrollmentWithCustody" -> s.approveEmployeeEnrollmentWithCustody(id)
            "approveEmployeePolicyWithCustody" -> s.approveEmployeePolicyWithCustody(id)
            "rejectPendingEmployeeRegistration" -> s.rejectPendingEmployeeRegistration(id)
            "inspectEmployeeEnrollment" -> s.inspectEmployeeEnrollment(id)
            "enrollEmployeeIntentJournal" -> s.enrollEmployeeIntentJournal(id)
            "reopenEmployeeIntentJournal" -> s.reopenEmployeeIntentJournal(id)
            "recoverEmployeeIntentJournalWrites" -> s.recoverEmployeeIntentJournalWrites(id)
            "finishEmployeeEnrollment" -> s.finishEmployeeEnrollment(id)
            "inspectEmployeePolicy" -> s.inspectEmployeePolicy(id)
            "activateApprovedEmployeePolicy" -> s.activateApprovedEmployeePolicy(id)
            "lookupEmployeePolicy" -> s.lookupEmployeePolicy(id)
            "finishEmployeePolicy" -> s.finishEmployeePolicy(id)
            "inspectDeviceAdmission" -> s.inspectDeviceAdmission(id)
            "admitApprovedDevice" -> s.admitApprovedDevice(id)
            "lookupDeviceAdmission" -> s.lookupDeviceAdmission(id)
            "inspectFreshDevicePairing" -> s.inspectFreshDevicePairing(id)
            "importFreshDeviceIdentity" -> s.importFreshDeviceIdentity(id)
            "prepareFreshDeviceChallenge" -> s.prepareFreshDeviceChallenge(id)
            "importFreshDevicePossession" -> s.importFreshDevicePossession(id)
            "proveFreshDeviceTarget" -> s.proveFreshDeviceTarget(id)
            "reviewUnsignedDevicePairingRetirement" -> s.reviewUnsignedDevicePairingRetirement(id)
            "retireUnsignedDevicePairing" -> s.retireUnsignedDevicePairing(id)
            "recoverFreshDevicePairing" -> s.recoverFreshDevicePairing(id)
            "handoffFreshDeviceAdmission" -> s.handoffFreshDeviceAdmission(id)
            "receiveFreshDeviceIdentityFromLan" -> s.receiveFreshDeviceIdentityFromLan(id)
            "publishFreshDeviceChallengeToLan" -> s.publishFreshDeviceChallengeToLan(id)
            "receiveFreshDevicePossessionFromLan" -> s.receiveFreshDevicePossessionFromLan(id)
            "publishApprovedPairingMasterToLan" -> s.publishApprovedPairingMasterToLan(id)
            "verifyMasterBackup" -> s.verifyMasterBackup(id)
            "restoreMasterBackup" -> s.restoreMasterBackup(id)
        }
    }

    override fun close() {
        val (listener, connections, serverJob) = synchronized(this) {
            closing = true
            Triple(endpoint, retainedConnections.toList(), job)
        }
        serverJob?.cancel()
        if (listener != null && runCatching { listener.close() }.isSuccess) {
            synchronized(this) { if (endpoint === listener) endpoint = null }
        }
        for (connection in connections) {
            if (runCatching { connection.close() }.isSuccess) {
                synchronized(this) { retainedConnections.remove(connection) }
            }
        }
        if (serverJob != null && serverJob.isCompleted) {
            synchronized(this) { if (job === serverJob) job = null }
        }
    }

    /** Closes listener and every retained session pipe/socket (including any peer accepted while
     * shutdown was already in progress), awaits full worker teardown, and propagates any listener
     * or connection close failure so service stop never reports Confirmed on failure. Ownership of
     * listener, retained peer connections, and worker job is kept until each step succeeds, so
     * retrying [closeAndJoin] after a timeout or transient error completes cleanup. */
    public suspend fun closeAndJoin() {
        val (listener, initialConnections, serverJob) = synchronized(this) {
            closing = true
            Triple(endpoint, retainedConnections.toList(), job)
        }
        serverJob?.cancel()
        val closeErrors = mutableListOf<Throwable>()
        var initialListenerCloseFailed = false
        if (listener != null) {
            try {
                // Wake any blocked accept() before joining the worker; keep `endpoint` retained
                // until after worker join so any handle rejected/retained inside listener.accept()
                // during shutdown is also closed and checked below.
                runInterruptible(Dispatchers.IO) { listener.close() }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                initialListenerCloseFailed = true
                closeErrors += failure
            }
        }
        suspend fun closeRetainedConnections(targets: List<DesktopSetupIpcConnection>) {
            for (connection in targets) {
                try {
                    runInterruptible(Dispatchers.IO) { connection.close() }
                    synchronized(this) { retainedConnections.remove(connection) }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    closeErrors += failure
                }
            }
        }
        closeRetainedConnections(initialConnections)
        if (serverJob != null) {
            serverJob.join()
            synchronized(this) { if (job === serverJob) job = null }
        }
        // Re-close listener after worker join so any handle rejected or left unclosed inside
        // listener.accept() while shutdown raced is closed or propagated before clearing endpoint.
        val remainingListener = synchronized(this) { endpoint }
        if (remainingListener != null) {
            try {
                runInterruptible(Dispatchers.IO) { remainingListener.close() }
                if (!initialListenerCloseFailed) {
                    synchronized(this) { if (endpoint === remainingListener) endpoint = null }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                closeErrors += failure
            }
        }
        // Re-check after worker join so any connection accepted while shutdown was already
        // starting (and whose worker-side close failed) is closed or propagated here.
        val remaining = synchronized(this) { retainedConnections.toList() }
        closeRetainedConnections(remaining)
        if (closeErrors.isNotEmpty()) {
            val summary = IOException(
                "Desktop setup IPC shutdown close failed (${closeErrors.size})",
                closeErrors.first(),
            )
            closeErrors.drop(1).forEach(summary::addSuppressed)
            throw summary
        }
    }

    internal companion object {
        /** Master-role intents only. Fresh-target/LAN-Client intents belong to the UI's own coordinator. */
        val NO_ARGUMENT: Set<String> = setOf("chooseNewLocalCompany", "inspectOriginalCompany", "resumeOriginalCompany",
            "inspectOriginalInstallation", "prepareOriginalNativeTarget", "openOriginalFirstAccount",
            "resumeOriginalInstallationAcknowledgement", "enrollOriginalLocalClient", "continueOriginalLocalClientEnrollment",
            "reconnectOriginalLocalClient", "recoverOriginalLocalClientWrites", "openEmployeeEnrollment", "closeEmployeeEnrollment", "beginEmployeeEnrollment",
            "openEmployeePolicies", "closeEmployeePolicies", "beginEmployeePolicy", "openDeviceAdmissions", "closeDeviceAdmissions",
            "openFreshDevicePairing", "beginFreshDevicePairing", "closeFreshDevicePairing", "stopLanPairingCourier",
            "reopenOperationalMasterForLanHost", "refreshLanAttachment",
            "closeLanAttachment", "refreshLanNetworks", "refreshOriginalStatus", "lockPresentation", "resumePresentation",
            "refreshMasterBackups", "createMasterBackup", "refreshStorageMaintenance", "runStorageCompactionNow",
            "pruneClientArchiveNow", "refreshPendingEmployeeRegistrations", "clearClientEmployeeRegistration",
            "refreshExistingLocalRoleState")
        val ID_ARGUMENT: Set<String> = setOf("inspectEmployeeEnrollment", "enrollEmployeeIntentJournal", "reopenEmployeeIntentJournal",
            "recoverEmployeeIntentJournalWrites", "finishEmployeeEnrollment", "inspectEmployeePolicy", "activateApprovedEmployeePolicy",
            "lookupEmployeePolicy", "finishEmployeePolicy", "inspectDeviceAdmission", "admitApprovedDevice", "lookupDeviceAdmission",
            "approveDeviceAdmissionWithCustody", "approveEmployeeEnrollmentWithCustody",
            "approveEmployeePolicyWithCustody", "rejectPendingEmployeeRegistration",
            "inspectFreshDevicePairing", "importFreshDeviceIdentity", "prepareFreshDeviceChallenge", "importFreshDevicePossession",
            "proveFreshDeviceTarget", "reviewUnsignedDevicePairingRetirement", "retireUnsignedDevicePairing",
            "recoverFreshDevicePairing", "handoffFreshDeviceAdmission", "receiveFreshDeviceIdentityFromLan",
            "publishFreshDeviceChallengeToLan", "receiveFreshDevicePossessionFromLan", "publishApprovedPairingMasterToLan",
            "verifyMasterBackup", "restoreMasterBackup")
        private val CUSTODY_REQUIRED_AREA: Map<String, AppArea> = mapOf(
            "approveDeviceAdmissionWithCustody" to AppArea.DEVICES,
            "approveEmployeeEnrollmentWithCustody" to AppArea.PEOPLE,
            "approveEmployeePolicyWithCustody" to AppArea.PEOPLE,
            "approvePendingEmployeeRegistration" to AppArea.PEOPLE,
            "rejectPendingEmployeeRegistration" to AppArea.PEOPLE,
            "setBranchOperatingMode" to AppArea.SETUP,
            "completeOwnerOnboarding" to AppArea.SETUP,
        )
    }
}

internal fun DataOutputStream.send(message: IpcMessage, secrets: List<CharArray> = emptyList()) =
    DesktopSetupIpcWire.write(this, DesktopSetupIpcWire.Frame(message, secrets))
