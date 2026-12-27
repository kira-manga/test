package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.LocalAuthenticationOnlyConnection
import com.ukkera.pos.app.gateway.LocalBranchDisplayLabels
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalDirectoryClientConnection
import com.ukkera.pos.app.gateway.LocalEndpointBranchGateway
import com.ukkera.pos.app.gateway.LocalRemoteBusinessClientConnection
import com.ukkera.pos.app.gateway.localPairedClientConnection
import com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcClientRecoveryNetworkUnavailable
import com.ukkera.pos.rpc.LocalRpcFactoryOwner
import com.ukkera.pos.security.IosFreshDevicePairingSdkFacts
import com.ukkera.pos.security.IosFreshDevicePairingTarget
import com.ukkera.pos.security.IosPairedClientJournalCustody
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingTargetDescriptor
import com.ukkera.pos.security.LocalDevicePairingTargetReference
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalOriginalPairingTargetResult
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.iosProfileKeyId
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.rpc.ios
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSRecursiveLock

@OptIn(ExperimentalForeignApi::class)
internal suspend fun captureIosRpcClientIdentity(
    appId: AppId,
    deviceName: String,
): IosFreshDevicePairingSdkFacts {
    val observed = IosLocalSetupNativeLanNetworks.observe().firstOrNull()
    val lan = observed?.let {
        OrganizationLan(listOf(it.subnet), it.interfaceName, it.localAddress, 0)
    } ?: OrganizationLan(listOf("192.168.10.0/24"), "en0", "192.168.10.10", 0)
    val captureJob = SupervisorJob()
    val captureScope = CoroutineScope(captureJob + Dispatchers.IO)
    val rejectAllTrustStore = object : RpcTrustStore {
        override suspend fun load(appId: AppId, purpose: RpcTrustPurpose): Set<PeerFingerprint> = emptySet()
        override suspend fun replace(appId: AppId, purpose: RpcTrustPurpose, fingerprints: Set<PeerFingerprint>) {
            require(fingerprints.isEmpty()) { "Identity capture cannot mutate trust store" }
        }
    }
    val factory = LocalRpcFactoryOwner.captureClient(
        platform = RpcPlatform.ios(),
        applicationScope = captureScope,
        appId = appId,
        exactDeviceName = deviceName,
        lan = lan,
        trustStore = rejectAllTrustStore,
    )
    var capturedFacts: IosFreshDevicePairingSdkFacts? = null
    var primaryFailure: Throwable? = null
    try {
        val identity = factory.acquire()
        capturedFacts = IosFreshDevicePairingSdkFacts(
            appId = identity.appId,
            peerId = identity.peerId,
            fingerprint = identity.fingerprint,
            pairingQr = identity.pairingQr,
            exactDeviceName = identity.deviceName,
        )
    } catch (failure: Throwable) {
        primaryFailure = failure
        throw failure
    } finally {
        withContext(NonCancellable) {
            var closeFailure: Throwable? = null
            try {
                factory.close()
            } catch (caught: Throwable) {
                closeFailure = caught
            } finally {
                captureJob.cancelAndJoin()
            }
            if (closeFailure != null) {
                val primary = primaryFailure
                if (primary == null) {
                    throw closeFailure
                } else if (primary !== closeFailure) {
                    primary.addSuppressed(closeFailure)
                }
            }
        }
    }
    return checkNotNull(capturedFacts)
}

@OptIn(ExperimentalForeignApi::class)
internal class IosSetupFreshDeviceTargetAdapter(
    val owner: IosLocalSetupNativeServices,
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val isSimulatorFixture: Boolean,
    private val isActiveSlot: (IosSetupFreshDeviceTargetAdapter) -> Boolean,
    private val clearActiveSlot: (IosSetupFreshDeviceTargetAdapter) -> Unit,
) : LocalSetupFreshDeviceTarget {
    override val compositionProfile: LocalCompositionSdkProfileV1? get() = acquired?.compositionProfile
    private val attachmentLock = NSRecursiveLock()
    @kotlin.concurrent.Volatile
    private var acquired: IosFreshDevicePairingTarget? = null
    private var denied = false
    private var lanClient: IosSetupLanClientAdapter? = null
    val value: IosFreshDevicePairingTarget get() = checkNotNull(acquired)

    fun capture(target: IosFreshDevicePairingTarget) {
        acquired = target
    }

    fun owns(client: IosSetupLanClientAdapter): Boolean = attachmentLock.withIosLock { !denied && lanClient === client }

    fun activeClientArchivePruners(): List<LocalClientArchivePruner> = attachmentLock.withIosLock {
        if (denied) emptyList() else lanClient?.activeClientArchivePruners().orEmpty()
    }

    fun retainLanClient(
        scope: CoroutineScope,
        originalPairingActionId: DomainId,
        settings: LocalSetupLanSettings,
    ): IosSetupLanClientAdapter = attachmentLock.withIosLock {
        check(isActiveSlot(this))
        lanClient?.let { it.requireSelection(scope, originalPairingActionId, settings); return@withIosLock it }
        check(!denied) { "iOS fresh-device target is retired" }
        val holder = IosSetupLanClientAdapter(
            retainedScope = scope,
            originalPairingActionId = originalPairingActionId,
            settings = settings,
            source = this,
            target = value,
            composition = composition,
            isSimulatorFixture = isSimulatorFixture,
        )
        lanClient = holder
        try {
            holder.capture(
                LocalOriginalRpcClientOwner.retainRecoverableExisting(
                    applicationScope = scope,
                    target = value,
                    originalPairingActionId = originalPairingActionId,
                    lan = settings.lan,
                    platform = { RpcPlatform.ios() },
                    requireNetwork = {},
                ),
            )
            holder
        } catch (failure: Throwable) {
            holder.retainFailure(failure)
            throw failure
        }
    }

    private suspend fun <T> runTarget(
        action: suspend (IosFreshDevicePairingTarget) -> T,
    ): LocalSetupFreshDeviceTargetResult<T> {
        val current = attachmentLock.withIosLock { if (denied || lanClient != null) null else acquired }
            ?: return LocalSetupFreshDeviceTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        return try {
            LocalSetupFreshDeviceTargetResult.Value(withContext(Dispatchers.IO) { action(current) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            val reason = IosFreshDevicePairingTarget.knownRefusalReason(failure) ?: throw failure
            LocalSetupFreshDeviceTargetResult.Unavailable(reason)
        }
    }

    private fun <T> fromTargetResult(result: LocalOriginalPairingTargetResult<T>): LocalSetupFreshDeviceTargetResult<T> =
        when (result) {
            is LocalOriginalPairingTargetResult.Value -> LocalSetupFreshDeviceTargetResult.Value(result.value)
            is LocalOriginalPairingTargetResult.Unavailable -> LocalSetupFreshDeviceTargetResult.Unavailable(result.reason)
        }

    override suspend fun original(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
        runTarget { it.original() }

    override suspend fun recoverApprovedReference(
        originalPairingActionId: DomainId,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
        runTarget { it.recoverApprovedReference(originalPairingActionId) }

    override suspend fun descriptor(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetDescriptor> =
        runTarget { it.descriptor() }

    override suspend fun acquireSdkIdentity(
        appId: AppId,
        deviceName: String,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> = runTarget { target ->
        target.acquireSdkIdentity(appId, deviceName) { exactAppId, exactDeviceName ->
            captureIosRpcClientIdentity(exactAppId, exactDeviceName)
        }
    }

    override suspend fun recoverSdkIdentity(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> =
        runTarget { it.recoverSdkIdentity() }

    override suspend fun respond(
        challenge: LocalDevicePairingChallenge,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
        runTarget { it.respond(challenge) }

    override suspend fun respondReadmission(
        challenge: LocalDevicePairingChallenge,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
        runTarget { it.respondReadmission(challenge) }

    override suspend fun recoverChallenge(
        originalPairingActionId: DomainId,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingChallenge> =
        runTarget { it.recoverChallenge(originalPairingActionId) }

    override suspend fun recoverPossession(
        originalPairingActionId: DomainId,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
        runTarget { it.recoverPossession(originalPairingActionId) }

    override suspend fun importApprovedMaster(
        transfer: LocalDevicePairingMasterTransfer,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> =
        runTarget { it.importApprovedMaster(transfer) }

    override suspend fun recoverApprovedMaster(
        originalPairingActionId: DomainId,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> {
        val current = attachmentLock.withIosLock { if (denied || lanClient != null) null else acquired }
            ?: return LocalSetupFreshDeviceTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        return fromTargetResult(withContext(Dispatchers.IO) { current.recoverApprovedMasterData(originalPairingActionId) })
    }

    override suspend fun beginAfterKnownUnsigned(
        retirement: LocalDevicePairingUnsignedRetirement,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
        runTarget { it.beginAfterKnownUnsigned(retirement) }

    override suspend fun recoverAfterKnownUnsigned(
        retirement: LocalDevicePairingUnsignedRetirement,
    ): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
        runTarget { it.recoverAfterKnownUnsigned(retirement) }

    override fun denyNewWork() {
        attachmentLock.withIosLock {
            denied = true
            if (lanClient == null) acquired?.denyNewWork()
        }
    }

    override suspend fun close() {
        denyNewWork()
        val attachment = attachmentLock.withIosLock { lanClient }
        if (attachment == null) {
            acquired?.close()
        } else {
            attachment.close()
        }
        check(isActiveSlot(this))
        clearActiveSlot(this)
    }
}

@OptIn(ExperimentalForeignApi::class)
internal class IosSetupLanClientAdapter(
    private val retainedScope: CoroutineScope,
    private val originalPairingActionId: DomainId,
    private val settings: LocalSetupLanSettings,
    private val source: IosSetupFreshDeviceTargetAdapter,
    private val target: IosFreshDevicePairingTarget,
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val isSimulatorFixture: Boolean,
) : LocalSetupLanClient {
    private val captured = CompletableDeferred<LocalOriginalRpcClientOwner>()
    private val gate = Mutex()
    private val stateLock = NSRecursiveLock()
    @kotlin.concurrent.Volatile
    private var denied = false
    private val ownedJob = SupervisorJob()
    private val owned = CoroutineScope(retainedScope.coroutineContext.minusKey(Job) + ownedJob)
    private var preparing: Deferred<LocalOriginalRpcClientOwner>? = null
    private var discovering: Deferred<Unit>? = null
    private var selectedCandidateId: DomainId? = null
    private var connecting: Deferred<Unit>? = null
    private var selectedEndpoint: LocalSetupLanEndpoint? = null
    private var closing: Deferred<Unit>? = null
    private var recovering: Deferred<Unit>? = null
    @kotlin.concurrent.Volatile
    private var activeSettings: LocalSetupLanSettings = settings
    private var networkReselectionRequired: Boolean = false
    @kotlin.concurrent.Volatile
    private var transportChanging: Boolean = false
    @kotlin.concurrent.Volatile
    private var journalCustody: IosPairedClientJournalCustody? = null
    @kotlin.concurrent.Volatile
    private var credentialJournal: IosEncryptedClientCredentialJournal? = null
    @kotlin.concurrent.Volatile
    private var actorIntentSource: IosPairedDeviceActorIntentSource? = null
    @kotlin.concurrent.Volatile
    private var authentication: LanAuthentication? = null
    private val retired = CompletableDeferred<Unit>()
    private var denialFailure: Throwable? = null

    init {
        retainedScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                retired.await()
            } finally {
                withContext(NonCancellable) {
                    try {
                        close()
                    } catch (_: Exception) {
                        /* Owner remains retained. */
                    }
                }
            }
        }
    }

    fun capture(value: LocalOriginalRpcClientOwner) {
        check(captured.complete(value))
    }

    fun retainFailure(failure: Throwable) {
        captured.completeExceptionally(failure)
    }

    fun requireSelection(scope: CoroutineScope, actionId: DomainId, selection: LocalSetupLanSettings) {
        check(retainedScope === scope && originalPairingActionId == actionId && activeSettings.sameSelection(selection)) {
            "Original iOS Client attachment differs"
        }
    }

    fun owns(value: LocalSetupLanAuthentication): Boolean = stateLock.withIosLock {
        authentication === value && value.isCurrent()
    }

    fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
        actorIntentSource?.activeClientArchivePruners().orEmpty()

    private fun current(): Boolean =
        !denied && source.owns(this) && retainedScope.coroutineContext[Job]?.isActive == true

    private fun workCurrent(): Boolean = current() && !transportChanging

    private fun recordDenialFailure(failure: Throwable) {
        stateLock.withIosLock {
            if (denialFailure == null) denialFailure = failure
        }
    }

    override val discoveredMasters: Flow<List<LocalSetupLanDiscoveredMaster>> = flow {
        captured.await().discoveredMasters.collect { entries ->
            emit(
                if (current()) {
                    entries.map { entry ->
                        LocalSetupLanDiscoveredMaster(
                            candidateId = entry.candidateId,
                            displayName = entry.displayName,
                            fingerprint = entry.fingerprint,
                            matchesOriginalMaster = entry.matchesOriginalMaster,
                        )
                    }
                } else {
                    emptyList()
                },
            )
        }
    }

    private suspend fun prepareOwned(): LocalOriginalRpcClientOwner {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(current()) { "Original iOS Client attachment is retired" }
            preparing ?: owned.async(start = CoroutineStart.LAZY) {
                val rpc = captured.await()
                settings.credentialAction?.let { action ->
                    check(current())
                    // Acquire independent journal custody BEFORE rpc.acquire()/connect() closes target.
                    val approved = when (val res = withContext(Dispatchers.IO) { target.recoverApprovedMasterData(originalPairingActionId) }) {
                        is LocalOriginalPairingTargetResult.Value -> res.value
                        is LocalOriginalPairingTargetResult.Unavailable ->
                            error("Approved Master readback unavailable for iOS Client journals (${res.reason})")
                    }
                    val allowCreate = action == LocalPairedDeviceCredentialJournalAction.ENROLL
                    val custody = withContext(Dispatchers.IO) {
                        target.openPairedClientJournalCustody(originalPairingActionId, allowCreate)
                    }
                    journalCustody = custody
                    check(current())
                    val access = custody.asJournalAccess()
                    val deviceOwner = LocalClientDeviceIdentity(approved.scope, approved.targetDeviceId)
                    val credJournalId = iosProfileKeyId(composition, "paired-cred-${approved.targetDeviceId.value}")
                    val openedCred = withContext(Dispatchers.IO) {
                        if (allowCreate) {
                            IosEncryptedClientCredentialJournal.createNewFromAccess(
                                owner = deviceOwner,
                                namespace = access,
                                storageKey = custody.storageKey,
                                journalId = credJournalId,
                                isSimulatorFixture = isSimulatorFixture,
                            )
                        } else {
                            IosEncryptedClientCredentialJournal.openExistingFromAccess(
                                owner = deviceOwner,
                                namespace = access,
                                storageKey = custody.storageKey,
                                journalId = credJournalId,
                                isSimulatorFixture = isSimulatorFixture,
                            )
                        }
                    }
                    credentialJournal = openedCred
                    if (settings.workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY) {
                        val intentAction = checkNotNull(settings.actorIntentAction) {
                            "Missing actor intent disposition for iOS business workflow"
                        }
                        actorIntentSource = IosPairedDeviceActorIntentSource(
                            composition = composition,
                            expectedScope = approved.scope,
                            expectedDeviceId = approved.targetDeviceId,
                            custody = custody,
                            access = access,
                            rpc = rpc,
                            actorIntentAction = intentAction,
                            isSimulatorFixture = isSimulatorFixture,
                            parentCurrent = ::current,
                        )
                    }
                }
                check(current())
                rpc
            }.also {
                preparing = it
                it.start()
            }
        }
        val rpc = pending.await()
        currentCoroutineContext().ensureActive()
        check(current())
        return rpc
    }

    override suspend fun startDiscovery() {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(workCurrent() && recovering?.isCompleted != false && selectedEndpoint == null && selectedCandidateId == null) {
                "Original iOS Client discovery is unavailable"
            }
            discovering ?: owned.async(start = CoroutineStart.LAZY) {
                val rpc = prepareOwned()
                rpc.startDiscovery()
                check(current())
            }.also {
                recovering = null
                discovering = it
                it.start()
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock {
            check(workCurrent() && discovering === pending) { "Original iOS discovery generation is retired" }
        }
    }

    override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
        connectSelected(endpoint, null)
    }

    override suspend fun connectDiscovered(candidateId: DomainId) {
        connectSelected(null, candidateId)
    }

    private suspend fun connectSelected(endpoint: LocalSetupLanEndpoint?, candidateId: DomainId?) {
        currentCoroutineContext().ensureActive()
        check((endpoint == null) != (candidateId == null))
        val pending = gate.withLock {
            check(workCurrent() && recovering?.isCompleted != false) { "Original iOS Client attachment is retired" }
            endpoint?.let { activeSettings.validateEndpoint(it) }
            if (connecting != null) {
                check(selectedEndpoint == endpoint && selectedCandidateId == candidateId) {
                    "Selected Master differs"
                }
            }
            connecting ?: owned.async(start = CoroutineStart.LAZY) {
                val rpc = prepareOwned()
                if (endpoint != null) connectEndpointWithRecovery(rpc, activeSettings.validateEndpoint(endpoint))
                else connectDiscoveredWithRecovery(rpc, checkNotNull(candidateId))
                publishAuthentication(rpc)
            }.also {
                selectedEndpoint = endpoint
                selectedCandidateId = candidateId
                recovering = null
                connecting = it
                it.start()
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock {
            check(workCurrent() && connecting === pending) { "Original iOS Client generation is retired" }
        }
        val rpc = captured.await()
        if (endpoint != null) rpc.connect(activeSettings.validateEndpoint(endpoint))
        else rpc.connectDiscovered(checkNotNull(candidateId))
        authentication?.let { check(it.isCurrent()) }
    }

    private suspend fun connectEndpointWithRecovery(
        rpc: LocalOriginalRpcClientOwner,
        endpoint: RpcEndpoint,
    ) {
        var attempt = 0
        var waitMs = 250L
        while (true) {
            if (attempt > 0) rpc.recoverTransport()
            try {
                rpc.connect(endpoint)
                return
            } catch (failure: RpcFailure) {
                val isNegotiationRace = failure.kind == RpcFailureKind.NotConnected &&
                    failure.phase == RpcFailurePhase.Negotiation &&
                    failure.executionEvidence == RpcExecutionEvidence.NotSent
                if (!isNegotiationRace || ++attempt >= 6) throw failure
                PosDiag.warn(
                    component = "ios.setup.lan_client",
                    event = "connect_negotiation_retry",
                    fields = mapOf(
                        "address" to endpoint.address,
                        "port" to endpoint.port.toString(),
                        "attempt" to attempt.toString(),
                        "nextDelayMs" to waitMs.toString(),
                    ),
                    error = failure,
                )
                delay(waitMs)
                waitMs = minOf(2_000L, waitMs * 2L)
            }
        }
    }

    private suspend fun connectDiscoveredWithRecovery(
        rpc: LocalOriginalRpcClientOwner,
        candidateId: DomainId,
    ) {
        var attempt = 0
        var waitMs = 250L
        while (true) {
            try {
                rpc.connectDiscovered(candidateId)
                return
            } catch (failure: RpcFailure) {
                val isNegotiationRace = failure.kind == RpcFailureKind.NotConnected &&
                    failure.phase == RpcFailurePhase.Negotiation &&
                    failure.executionEvidence == RpcExecutionEvidence.NotSent
                if (!isNegotiationRace || ++attempt >= 6) throw failure
                PosDiag.warn(
                    component = "ios.setup.lan_client",
                    event = "connect_discovered_negotiation_retry",
                    fields = mapOf(
                        "candidateId" to candidateId.value,
                        "attempt" to attempt.toString(),
                        "nextDelayMs" to waitMs.toString(),
                    ),
                    error = failure,
                )
                delay(waitMs)
                waitMs = minOf(2_000L, waitMs * 2L)
            }
        }
    }

    private suspend fun publishAuthentication(rpc: LocalOriginalRpcClientOwner) {
        check(workCurrent())
        val journal = credentialJournal
        if (journal != null) {
            val approved = checkNotNull(rpc.approvedMaster.value)
            check(journal.owner.scope == approved.scope && journal.owner.deviceId == approved.targetDeviceId)
            val branchInfo = runCatching { rpc.fetchSelfRegistrationBranchInfo() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            val labels = LocalBranchDisplayLabels(
                scope = approved.scope,
                companyName = branchInfo?.companyName?.takeIf { it.isNotBlank() }
                    ?: approved.masterSdkOriginal.exactDeviceName,
                branchName = branchInfo?.branchName?.takeIf { it.isNotBlank() }
                    ?: approved.masterSdkOriginal.exactDeviceName,
                branchCurrency = branchInfo?.currencyCode?.let { code ->
                    com.ukkera.pos.types.Currency.entries.firstOrNull { it.name == code }
                } ?: com.ukkera.pos.types.Currency.EGP,
            )
            val profile = settings.workflow.masterRpcProfile()
            val attachment = if (profile != null) {
                val endpoint = rpc.directoryClient(profile)
                val intents = checkNotNull(actorIntentSource) { "iOS actor intent custody is unavailable" }
                check(endpoint.isCurrent() && intents.isCurrent() && current())
                val creation = rpc.employeeCreationClient(endpoint)
                check(creation.isCurrent() && endpoint.isCurrent() && current())
                val connection = localPairedClientConnection(
                    authentication = endpoint,
                    connectionId = endpoint.connectionId,
                    identity = journal.owner,
                    labels = labels,
                    profile = profile,
                ) { workCurrent() && intents.isCurrent() && endpoint.isCurrent() }
                val gateway = when (connection) {
                    is LocalRemoteBusinessClientConnection -> LocalEndpointBranchGateway.remoteBusiness(
                        connections = MutableStateFlow(connection),
                        credentials = journal,
                        intents = intents,
                        creation = creation,
                        dispatcher = Dispatchers.IO,
                    )
                    is LocalDirectoryClientConnection -> LocalEndpointBranchGateway.directoryWithEmployeeCreation(
                        connections = MutableStateFlow(connection),
                        credentials = journal,
                        intents = intents,
                        profile = profile,
                        creation = creation,
                        dispatcher = Dispatchers.IO,
                    )
                    else -> error("iOS business workflow attachment is absent")
                }
                LanAuthentication(gateway, endpoint::isCurrent)
            } else {
                val service = rpc.authenticationService()
                check(service.isCurrent())
                val connection = localPairedClientConnection(
                    authentication = service,
                    connectionId = service.connectionId,
                    identity = journal.owner,
                    labels = labels,
                    profile = null,
                ) { workCurrent() && service.isCurrent() } as LocalAuthenticationOnlyConnection
                val gateway = LocalEndpointBranchGateway.authenticationOnly(
                    connections = MutableStateFlow(connection),
                    credentials = journal,
                    dispatcher = Dispatchers.IO,
                )
                LanAuthentication(gateway, service::isCurrent)
            }
            stateLock.withIosLock { authentication = attachment }
            check(attachment.isCurrent())
        }
    }

    override suspend fun recoverTransport(): Unit = recoverTransport(null)

    override suspend fun retireTransportForReselection() {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(current() && closing == null) { "Original iOS Client attachment is retired" }
            if (networkReselectionRequired && recovering == null) return
            recovering ?: run {
                check(
                    preparing?.isCompleted == true &&
                        preparing?.isCancelled == false &&
                        (discovering != null || connecting != null),
                ) { "Original iOS native preparation is unconfirmed" }
                val oldDiscovery = discovering
                val oldConnection = connecting
                transportChanging = true
                try {
                    authentication?.denyNewWork()
                } catch (failure: Throwable) {
                    recordDenialFailure(failure)
                }
                owned.async(start = CoroutineStart.LAZY) {
                    oldDiscovery?.join()
                    oldConnection?.join()
                    authentication?.let { old ->
                        old.denyNewWork()
                        old.actualGateway.closeAndAwait()
                    }
                    stateLock.withIosLock { denialFailure }?.let { throw it }
                    val rpc = checkNotNull(preparing).await()
                    rpc.retireTransportForReselection()
                    gate.withLock {
                        check(current() && closing == null && actorIntentSource?.isCurrent() != false) {
                            "Recovered iOS native Client attachment is retired"
                        }
                        stateLock.withIosLock { authentication = null }
                        discovering = null
                        connecting = null
                        selectedEndpoint = null
                        selectedCandidateId = null
                        networkReselectionRequired = true
                        recovering = null
                    }
                }.also {
                    recovering = it
                    it.start()
                }
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
    }

    override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(current() && closing == null) { "Original iOS Client attachment is retired" }
            if (replacement != null) {
                require(activeSettings.sameCustodyAndWorkflow(replacement)) {
                    "Network reselection cannot change workflow or credential custody"
                }
            }
            recovering ?: run {
                check(
                    preparing?.isCompleted == true &&
                        preparing?.isCancelled == false &&
                        (networkReselectionRequired || discovering != null || connecting != null),
                ) { "Original iOS native preparation is unconfirmed" }
                val oldDiscovery = discovering
                val oldConnection = connecting
                transportChanging = true
                try {
                    authentication?.denyNewWork()
                } catch (failure: Throwable) {
                    recordDenialFailure(failure)
                }
                owned.async(start = CoroutineStart.LAZY) {
                    var rpcRecoverEntered = false
                    var rpc: LocalOriginalRpcClientOwner? = null
                    try {
                        oldDiscovery?.join()
                        oldConnection?.join()
                        authentication?.let { old ->
                            old.denyNewWork()
                            old.actualGateway.closeAndAwait()
                        }
                        stateLock.withIosLock { denialFailure }?.let { throw it }
                        val owner = checkNotNull(preparing).await()
                        rpc = owner
                        rpcRecoverEntered = true
                        try {
                            owner.recoverTransport(replacement?.lan)
                        } catch (networkUnavailable: LocalRpcClientRecoveryNetworkUnavailable) {
                            gate.withLock {
                                if (current() && closing == null) {
                                    stateLock.withIosLock { authentication = null }
                                    discovering = null
                                    connecting = null
                                    selectedEndpoint = null
                                    selectedCandidateId = null
                                    networkReselectionRequired = true
                                    recovering = null
                                }
                            }
                            throw LocalSetupLanClientNetworkUnavailable(cause = networkUnavailable)
                        }
                        gate.withLock {
                            check(current() && closing == null && actorIntentSource?.isCurrent() != false) {
                                "Recovered iOS native Client attachment is retired"
                            }
                            if (replacement != null) activeSettings = replacement
                            networkReselectionRequired = false
                            stateLock.withIosLock { authentication = null }
                            discovering = null
                            connecting = null
                            selectedEndpoint = null
                            selectedCandidateId = null
                            transportChanging = false
                        }
                    } catch (networkUnavailable: LocalSetupLanClientNetworkUnavailable) {
                        throw networkUnavailable
                    } catch (failure: Throwable) {
                        val closureConfirmed = stateLock.withIosLock { denialFailure } == null && (
                            !rpcRecoverEntered ||
                                networkReselectionRequired ||
                                rpc?.phase?.value == com.ukkera.pos.rpc.LocalRpcFactoryPhase.CLOSED
                            )
                        if (closureConfirmed) {
                            gate.withLock {
                                if (current() && closing == null) {
                                    recovering = null
                                }
                            }
                        }
                        throw failure
                    }
                }.also {
                    recovering = it
                    it.start()
                }
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock {
            check(workCurrent() && recovering === pending) { "Native iOS Client recovery is retired" }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun transportConnectedNow(): Boolean {
        if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return false
        return try {
            captured.getCompleted().transportConnectedNow()
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun authentication(): LocalSetupLanAuthentication? {
        currentCoroutineContext().ensureActive()
        check(workCurrent())
        return stateLock.withIosLock { authentication }?.takeIf { it.isCurrent() }
    }

    override suspend fun fetchSelfRegistrationBranchInfo(): com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1? {
        currentCoroutineContext().ensureActive()
        if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return null
        val res = captured.await().fetchSelfRegistrationBranchInfo() ?: return null
        val bType = runCatching { com.ukkera.pos.app.setup.LocalBusinessType.valueOf(res.businessType) }.getOrNull()
            ?: return null
        return com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1(
            branchName = res.branchName,
            companyName = res.companyName,
            businessType = bType,
            currencyCode = res.currencyCode,
        )
    }

    override suspend fun submitRemoteEmployeeRegistration(
        requestId: DomainId,
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: com.ukkera.pos.app.setup.LocalEmployeeRolePreset,
        requestedActions: Set<com.ukkera.pos.security.SecurityAction>,
        sourceDeviceName: String,
    ): com.ukkera.pos.app.setup.LocalSelfRegistrationStatus? {
        return try {
            currentCoroutineContext().ensureActive()
            if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return null
            val res = captured.await().submitSelfRegistration(
                requestId = requestId,
                displayName = displayName,
                login = login,
                password = password,
                requestedRole = requestedRole.name,
                requestedActions = requestedActions.map { it.name }.sorted(),
                sourceDeviceName = sourceDeviceName,
            ) ?: return null
            runCatching { com.ukkera.pos.app.setup.LocalSelfRegistrationStatus.valueOf(res.status) }.getOrNull()
        } finally {
            password.fill('\u0000')
        }
    }

    override suspend fun queryRemoteEmployeeRegistrationStatus(
        requestId: DomainId,
    ): com.ukkera.pos.app.setup.LocalSelfRegistrationStatus? =
        (queryRemoteEmployeeRegistrationStatusOutcome(requestId) as? LocalRemoteSelfRegistrationPollOutcome.Status)?.status

    override suspend fun queryRemoteEmployeeRegistrationStatusOutcome(
        requestId: DomainId,
    ): LocalRemoteSelfRegistrationPollOutcome {
        currentCoroutineContext().ensureActive()
        if (!workCurrent() || !captured.isCompleted || captured.isCancelled) {
            return LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable
        }
        return when (val outcome = captured.await().querySelfRegistrationStatusOutcome(requestId)) {
            is com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusOutcome.Status -> {
                val parsed = runCatching {
                    com.ukkera.pos.app.setup.LocalSelfRegistrationStatus.valueOf(outcome.response.status)
                }.getOrNull()
                if (parsed != null) LocalRemoteSelfRegistrationPollOutcome.Status(parsed)
                else LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable
            }
            com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusOutcome.NotFound ->
                LocalRemoteSelfRegistrationPollOutcome.NotFound
            com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusOutcome.TransientUnavailable ->
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable
        }
    }

    private inner class LanAuthentication(
        val actualGateway: LocalEndpointBranchGateway,
        private val rpcCurrent: () -> Boolean,
    ) : LocalSetupLanAuthentication {
        @kotlin.concurrent.Volatile
        private var locallyDenied = false

        override val gateway: BranchUiGateway get() = actualGateway

        override fun isCurrent(): Boolean =
            !locallyDenied && workCurrent() && stateLock.withIosLock { authentication === this } &&
                actorIntentSource?.isCurrent() != false && rpcCurrent() && actualGateway.configured

        override fun denyNewWork() {
            locallyDenied = true
            actualGateway.close()
        }
    }

    override suspend fun close(): Unit = withContext(NonCancellable) {
        denied = true
        try {
            authentication?.denyNewWork()
        } catch (failure: Throwable) {
            recordDenialFailure(failure)
        }
        val pending = gate.withLock {
            closing ?: owned.async(start = CoroutineStart.LAZY) {
                var failure: Throwable? = null
                suspend fun attempt(action: suspend () -> Unit) {
                    try {
                        action()
                    } catch (caught: Throwable) {
                        if (failure == null) failure = caught else if (failure !== caught) failure!!.addSuppressed(caught)
                    }
                }
                attempt { gate.withLock { recovering }?.join() }
                attempt { gate.withLock { preparing }?.join() }
                attempt { gate.withLock { discovering }?.join() }
                attempt { gate.withLock { connecting }?.join() }
                attempt { authentication?.actualGateway?.closeAndAwait() }
                attempt { captured.await().close() }
                attempt { actorIntentSource?.close() }
                attempt { credentialJournal?.close() }
                attempt { journalCustody?.close() }
                stateLock.withIosLock { denialFailure }?.let { caught ->
                    if (failure == null) failure = caught else if (failure !== caught) failure!!.addSuppressed(caught)
                }
                failure?.let { throw it }
                retired.complete(Unit)
                Unit
            }.also {
                closing = it
                it.start()
            }
        }
        pending.await()
        ownedJob.cancelAndJoin()
    }
}
