package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.DesktopClientJournalStorage
import com.ukkera.pos.app.gateway.DesktopPairedDeviceClientCredentials
import com.ukkera.pos.app.gateway.DesktopPairedDeviceClientCredentialsResult
import com.ukkera.pos.app.gateway.LocalAuthenticatedClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalClientCredentialJournal
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.LocalRemoteRetailPhysicalBinding
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.rpc.DesktopOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingTargetDescriptor
import com.ukkera.pos.security.LocalDevicePairingTargetReference
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalOriginalPairingTargetResult
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.security.JvmSecureIdentityStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Desktop OS natives for the in-app Client: target custody, journal storage and the SDK identity store. */
public class DesktopClientSetupPlatform(
    internal val prepare: (LocalTrainingCompositionSlot?, BranchScope, Set<String>) -> DesktopClientTargetHandle,
    internal val openExisting: (LocalTrainingCompositionSlot?) -> DesktopClientTargetHandle,
    internal val journalStorage: () -> DesktopClientJournalStorage,
    internal val identityStore: () -> JvmSecureIdentityStore,
    internal val purgeUnlinked: (LocalTrainingCompositionSlot?) -> Boolean = { false },
    internal val inspectRoleState: (LocalTrainingCompositionSlot?) -> com.ukkera.pos.app.setup.LocalSetupExistingRoleState = {
        com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE
    },
    internal val resetRole: (LocalTrainingCompositionSlot?, Boolean) -> Boolean = { slot, allowActive ->
        if (!allowActive) purgeUnlinked(slot) else false
    },
)

/**
 * Desktop UI-process composition: the additional-device (Client) role only. The desktop Master is
 * the OS-supervised background service, never this UI process, so every Master/provisioner entry is
 * fail-closed UNAVAILABLE here. Pairing ceremony, setup intents, LAN policy and paired actor-intent
 * custody (allocation ledger, fresh Master Current, actor journals) are shared with Android.
 */
public class DesktopLocalSetupNativeServices(
    private val platform: DesktopClientSetupPlatform,
    private val publication: LocalClientPublication,
    private val trainingSlot: LocalTrainingCompositionSlot? = null,
) : LocalSetupNativeServices {
    override suspend fun observeLanNetworks(): List<com.ukkera.pos.app.setup.LocalSetupLanNetwork> =
        LocalSetupNativeLanNetworks.observe()

    override val compositionProfile: LocalCompositionSdkProfileV1 =
        trainingSlot?.let { LocalTrainingSdkProfileV1(it) } ?: LocalMasterSdkProfileV1
    @Volatile
    private var freshTargetTransfer: FreshDeviceTarget? = null

    override val clientArchivePruner: LocalClientArchivePruner = CompositeLocalClientArchivePruner {
        freshTargetTransfer?.activeClientArchivePruners().orEmpty()
    }

    override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult =
        LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult =
        SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult =
        LocalSetupMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
        error("The desktop UI process never owns Master installation records")
    override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? = null
    override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false
    override fun publishClient(owner: Any, client: LocalSetupClient): Unit = error("No Master client in the desktop UI process")
    override fun withdrawClient(owner: Any) { publication.withdraw(owner) }

    override suspend fun prepareFreshDeviceTarget(scope: BranchScope, capabilities: Set<String>): LocalSetupFreshDeviceTargetOpenResult =
        acquire { platform.prepare(trainingSlot, scope, capabilities) }

    override suspend fun openOriginalFreshDeviceTarget(): LocalSetupFreshDeviceTargetOpenResult =
        acquire { platform.openExisting(trainingSlot) }

    override suspend fun purgeUnlinkedFreshDeviceTarget(): Boolean {
        if (freshTargetTransfer != null) return false
        return withContext(Dispatchers.IO) { platform.purgeUnlinked(trainingSlot) }
    }

    override suspend fun inspectExistingLocalRoleState(): com.ukkera.pos.app.setup.LocalSetupExistingRoleState =
        withContext(Dispatchers.IO) { platform.inspectRoleState(trainingSlot) }

    override suspend fun resetLocalDeviceRole(allowActiveReset: Boolean): Boolean {
        if (freshTargetTransfer != null) return false
        return withContext(Dispatchers.IO) { platform.resetRole(trainingSlot, allowActiveReset) }
    }

    private suspend fun acquire(factory: () -> DesktopClientTargetHandle): LocalSetupFreshDeviceTargetOpenResult {
        check(freshTargetTransfer == null)
        val holder = FreshDeviceTarget()
        freshTargetTransfer = holder // Retained before native IO; an exception leaves custody unresolved.
        return try {
            holder.capture(withContext(Dispatchers.IO) { factory() })
            LocalSetupFreshDeviceTargetOpenResult.Opened(holder)
        } catch (failure: Throwable) {
            val reason = DesktopClientTargetHandle.refusalReason(failure) ?: throw failure // Unknown outcome stays retained.
            freshTargetTransfer = null // The native factory refused before creating an owner.
            LocalSetupFreshDeviceTargetOpenResult.Unresolved(reason, null, cleanPreOpenRefusal = true)
        }
    }

    override fun publishLanAuthentication(owner: Any, client: LocalSetupLanClient, authentication: LocalSetupLanAuthentication) {
        val actual = client as? SharedLocalSetupLanClient
        check(actual != null && freshTargetTransfer?.owns(actual) == true && actual.owns(authentication))
        publication.publish(owner, authentication.gateway, LocalClientRole.CLIENT, authentication::isCurrent, authentication::denyNewWork)
    }

    override fun retainLanClient(target: LocalSetupFreshDeviceTarget, scope: CoroutineScope,
        originalPairingActionId: DomainId, settings: LocalSetupLanSettings): LocalSetupLanClient {
        val actual = target as? FreshDeviceTarget
        check(actual != null && actual.owner === this && freshTargetTransfer === actual)
        return actual.retainLanClient(scope, originalPairingActionId, settings)
    }

    private inner class FreshDeviceTarget : LocalSetupFreshDeviceTarget {
        override val compositionProfile: LocalCompositionSdkProfileV1? get() = acquired?.compositionProfile
        val owner: DesktopLocalSetupNativeServices get() = this@DesktopLocalSetupNativeServices
        private val attachmentGate = Any()
        @Volatile private var acquired: DesktopClientTargetHandle? = null
        private var denied = false
        private var lanClient: SharedLocalSetupLanClient? = null
        val value: DesktopClientTargetHandle get() = checkNotNull(acquired)
        fun capture(value: DesktopClientTargetHandle) { acquired = value }
        fun owns(client: SharedLocalSetupLanClient): Boolean = synchronized(attachmentGate) { !denied && lanClient === client }
        fun activeClientArchivePruners(): List<LocalClientArchivePruner> = synchronized(attachmentGate) {
            if (denied) emptyList() else lanClient?.activeClientArchivePruners().orEmpty()
        }

        fun retainLanClient(
            scope: CoroutineScope,
            originalPairingActionId: DomainId,
            settings: LocalSetupLanSettings,
        ): SharedLocalSetupLanClient = synchronized(attachmentGate) {
            check(freshTargetTransfer === this)
            lanClient?.let { it.requireSelection(scope, originalPairingActionId, settings); return@synchronized it }
            check(!denied) { "Fresh target is retired" }
            val targetHandle = value
            lateinit var holder: SharedLocalSetupLanClient
            holder = SharedLocalSetupLanClient(
                retainedScope = scope,
                originalPairingActionId = originalPairingActionId,
                settings = settings,
                isSourceCurrent = { owns(holder) },
                acquireCredentials = { _, action, isCurrent, reportCustody, reportCredentials ->
                    val native = withContext(Dispatchers.IO) {
                        targetHandle.acquireCredentialJournalCustody(holder, originalPairingActionId, action)
                    }
                    reportCustody(object : SharedLanClientCustody {
                        override suspend fun close() = native.close()
                    })
                    check(isCurrent() && native.isCurrent())
                    val storage = withContext(Dispatchers.IO) { platform.journalStorage() }
                    val acquiredCreds = if (settings.workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY) {
                        DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                            holder, native, storage, checkNotNull(settings.actorIntentAction),
                        )
                    } else {
                        DesktopPairedDeviceClientCredentials.acquire(holder, native, storage)
                    }
                    check(acquiredCreds is DesktopPairedDeviceClientCredentialsResult.Opened) {
                        "Device credential journal is unavailable"
                    }
                    val creds = acquiredCreds.credentials
                    reportCredentials(object : SharedLanClientCredentials {
                        override val credentials: LocalClientCredentialJournal get() = creds.credentials
                        override fun isCurrent(): Boolean = creds.isCurrent()
                        override fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
                            creds.activeClientArchivePruners()
                        override fun actorIntentSource(rpc: LocalOriginalRpcClientOwner): LocalAuthenticatedClientIntentJournalSource? =
                            creds.actorIntentSource(rpc)
                        override suspend fun remotePhysicalBinding(
                            rpc: LocalOriginalRpcClientOwner,
                            endpoint: LocalRpcRemoteDirectoryClient,
                        ): LocalRemoteRetailPhysicalBinding? = creds.remotePhysicalBinding(rpc, endpoint)
                        override suspend fun close() = creds.close()
                    })
                    check(isCurrent() && creds.isCurrent())
                },
            )
            lanClient = holder // Transfer and ceremony fence precede the native constructor.
            try {
                holder.capture(
                    DesktopOriginalRpcClientOwner.retainRecoverableExisting(
                        scope, targetHandle, originalPairingActionId, settings.lan, platform.identityStore,
                    ),
                )
                holder
            } catch (failure: Throwable) {
                holder.retainFailure(failure)
                throw failure
            }
        }

        private suspend fun <T> run(action: (DesktopClientTargetHandle) -> T): LocalSetupFreshDeviceTargetResult<T> {
            val current = synchronized(attachmentGate) { if (denied || lanClient != null) null else acquired }
                ?: return LocalSetupFreshDeviceTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            return try { LocalSetupFreshDeviceTargetResult.Value(withContext(Dispatchers.IO) { action(current) }) }
            catch (failure: Throwable) {
                LocalSetupFreshDeviceTargetResult.Unavailable(DesktopClientTargetHandle.refusalReason(failure) ?: throw failure)
            }
        }
        private fun <T> data(result: LocalOriginalPairingTargetResult<T>): LocalSetupFreshDeviceTargetResult<T> = when (result) {
            is LocalOriginalPairingTargetResult.Value -> LocalSetupFreshDeviceTargetResult.Value(result.value)
            is LocalOriginalPairingTargetResult.Unavailable -> LocalSetupFreshDeviceTargetResult.Unavailable(result.reason)
        }

        override suspend fun original(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> = run { it.original() }
        override suspend fun recoverApprovedReference(originalPairingActionId: DomainId):
            LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> = run { it.recoverApprovedReference(originalPairingActionId) }
        override suspend fun descriptor(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetDescriptor> = run { it.descriptor() }
        override suspend fun acquireSdkIdentity(appId: AppId, deviceName: String): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> =
            run { it.acquireSdkIdentity(appId, deviceName) }
        override suspend fun recoverSdkIdentity(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> = run { it.recoverSdkIdentity() }
        override suspend fun respond(challenge: LocalDevicePairingChallenge): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            run { it.respond(challenge) }
        override suspend fun respondReadmission(challenge: LocalDevicePairingChallenge): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            run { it.respondReadmission(challenge) }
        override suspend fun recoverChallenge(originalPairingActionId: DomainId): LocalSetupFreshDeviceTargetResult<LocalDevicePairingChallenge> =
            run { it.recoverChallenge(originalPairingActionId) }
        override suspend fun recoverPossession(originalPairingActionId: DomainId): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            run { it.recoverPossession(originalPairingActionId) }
        override suspend fun importApprovedMaster(transfer: LocalDevicePairingMasterTransfer): LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> =
            run { it.importApprovedMaster(transfer) }
        override suspend fun recoverApprovedMaster(originalPairingActionId: DomainId): LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> {
            val current = synchronized(attachmentGate) { if (denied || lanClient != null) null else acquired }
                ?: return LocalSetupFreshDeviceTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            return data(withContext(Dispatchers.IO) { current.recoverApprovedMasterData(originalPairingActionId) })
        }
        override suspend fun beginAfterKnownUnsigned(retirement: LocalDevicePairingUnsignedRetirement): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            run { it.beginAfterKnownUnsigned(retirement) }
        override suspend fun recoverAfterKnownUnsigned(retirement: LocalDevicePairingUnsignedRetirement): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            run { it.recoverAfterKnownUnsigned(retirement) }
        override fun denyNewWork() {
            synchronized(attachmentGate) { denied = true; if (lanClient == null) acquired?.denyNewWork() }
        }
        override suspend fun close() {
            denyNewWork()
            val attachment = synchronized(attachmentGate) { lanClient }
            if (attachment == null) acquired?.close() else attachment.close()
            check(freshTargetTransfer === this)
            freshTargetTransfer = null
        }
    }
}
