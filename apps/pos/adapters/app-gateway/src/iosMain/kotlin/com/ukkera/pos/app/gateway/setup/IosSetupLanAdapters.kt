package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.LocalAuthenticatedClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalClientCredentialJournal
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcFactoryOwner
import com.ukkera.pos.security.IosFreshDevicePairingSdkFacts
import com.ukkera.pos.security.IosFreshDevicePairingTarget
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
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.rpc.ios
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import platform.Foundation.NSRecursiveLock

@OptIn(ExperimentalForeignApi::class)
internal suspend fun captureIosRpcClientIdentity(
    appId: AppId,
    deviceName: String,
): IosFreshDevicePairingSdkFacts {
    val observed = IosLocalSetupNativeLanNetworks.observe().firstOrNull()
        ?: throw IllegalStateException("No active local LAN network interface available for Client identity capture")
    val lan = OrganizationLan(listOf(observed.subnet), observed.interfaceName, observed.localAddress, 0)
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
    private var lanClient: SharedLocalSetupLanClient? = null
    val value: IosFreshDevicePairingTarget get() = checkNotNull(acquired)

    fun capture(target: IosFreshDevicePairingTarget) {
        acquired = target
    }

    fun owns(client: SharedLocalSetupLanClient): Boolean = attachmentLock.withIosLock { !denied && lanClient === client }

    fun activeClientArchivePruners(): List<LocalClientArchivePruner> = attachmentLock.withIosLock {
        if (denied) emptyList() else lanClient?.activeClientArchivePruners().orEmpty()
    }

    fun retainLanClient(
        scope: CoroutineScope,
        originalPairingActionId: DomainId,
        settings: LocalSetupLanSettings,
    ): SharedLocalSetupLanClient = attachmentLock.withIosLock {
        check(isActiveSlot(this))
        lanClient?.let { it.requireSelection(scope, originalPairingActionId, settings); return@withIosLock it }
        check(!denied) { "iOS fresh-device target is retired" }
        val targetHandle = value
        lateinit var holder: SharedLocalSetupLanClient
        holder = SharedLocalSetupLanClient(
            retainedScope = scope,
            originalPairingActionId = originalPairingActionId,
            settings = settings,
            isSourceCurrent = { owns(holder) },
            diagComponent = "ios.setup.lan_client",
            gatewayDispatcher = Dispatchers.IO,
            fallbackDisplayLabels = { approved ->
                approved.masterSdkOriginal.exactDeviceName to approved.masterSdkOriginal.exactDeviceName
            },
            acquireCredentials = { rpc, action, isCurrent, reportCustody, reportCredentials ->
                // Acquire independent journal custody BEFORE rpc.acquire()/connect() closes target.
                val approved = when (val res = withContext(Dispatchers.IO) { targetHandle.recoverApprovedMasterData(originalPairingActionId) }) {
                    is LocalOriginalPairingTargetResult.Value -> res.value
                    is LocalOriginalPairingTargetResult.Unavailable ->
                        error("Approved Master readback unavailable for iOS Client journals (${res.reason})")
                }
                val allowCreate = action == LocalPairedDeviceCredentialJournalAction.ENROLL
                val custody = withContext(Dispatchers.IO) {
                    targetHandle.openPairedClientJournalCustody(originalPairingActionId, allowCreate)
                }
                reportCustody(object : SharedLanClientCustody {
                    override suspend fun close() = custody.close()
                })
                check(isCurrent())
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
                var actorSource: IosPairedDeviceActorIntentSource? = null
                try {
                    if (settings.workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY) {
                        val intentAction = checkNotNull(settings.actorIntentAction) {
                            "Missing actor intent disposition for iOS business workflow"
                        }
                        actorSource = IosPairedDeviceActorIntentSource(
                            composition = composition,
                            expectedScope = approved.scope,
                            expectedDeviceId = approved.targetDeviceId,
                            custody = custody,
                            access = access,
                            rpc = rpc,
                            actorIntentAction = intentAction,
                            isSimulatorFixture = isSimulatorFixture,
                            parentCurrent = isCurrent,
                        )
                    }
                } catch (failure: Throwable) {
                    withContext(NonCancellable) {
                        runCatching { actorSource?.close() }
                        runCatching { openedCred.close() }
                    }
                    throw failure
                }
                val bundle = object : SharedLanClientCredentials {
                    override val credentials: LocalClientCredentialJournal get() = openedCred
                    override fun isCurrent(): Boolean = actorSource?.isCurrent() != false
                    override fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
                        actorSource?.activeClientArchivePruners().orEmpty()
                    override fun actorIntentSource(rpc: LocalOriginalRpcClientOwner): LocalAuthenticatedClientIntentJournalSource? =
                        actorSource
                    override suspend fun close() {
                        var firstFailure: Throwable? = null
                        try {
                            actorSource?.close()
                        } catch (caught: Throwable) {
                            firstFailure = caught
                        }
                        try {
                            openedCred.close()
                        } catch (caught: Throwable) {
                            if (firstFailure == null) firstFailure = caught
                            else if (firstFailure !== caught) firstFailure.addSuppressed(caught)
                        }
                        firstFailure?.let { throw it }
                    }
                }
                reportCredentials(bundle)
                check(isCurrent() && bundle.isCurrent())
            },
        )
        lanClient = holder
        try {
            holder.capture(
                LocalOriginalRpcClientOwner.retainRecoverableExisting(
                    applicationScope = scope,
                    target = targetHandle,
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
