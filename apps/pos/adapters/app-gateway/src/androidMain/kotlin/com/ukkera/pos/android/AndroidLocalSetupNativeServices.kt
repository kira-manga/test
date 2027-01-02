package com.ukkera.pos.android

import android.app.Application
import com.ukkera.pos.app.gateway.AndroidLocalBranchRuntime
import com.ukkera.pos.app.gateway.AndroidPairedDeviceClientCredentials
import com.ukkera.pos.app.gateway.AndroidPairedDeviceClientCredentialsResult
import com.ukkera.pos.app.gateway.LocalAuthenticatedClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalClientCredentialJournal
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.LocalRemoteRetailPhysicalBinding
import com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner
import com.ukkera.pos.app.gateway.setup.JcaLocalSetupMasterBackups
import com.ukkera.pos.app.gateway.setup.JcaSetupClientAdapter
import com.ukkera.pos.app.gateway.setup.JcaSetupEmployeeConnectionAdapter
import com.ukkera.pos.app.gateway.setup.JcaSetupLanHostAdapter
import com.ukkera.pos.app.gateway.setup.JcaSetupLifecycleAdapter
import com.ukkera.pos.app.gateway.setup.JcaSetupMasterAdapter
import com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner
import com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalSetupClient
import com.ukkera.pos.app.gateway.setup.LocalSetupEmployeeConnection
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTarget
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTargetOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTargetResult
import com.ukkera.pos.app.gateway.setup.LocalSetupLanAuthentication
import com.ukkera.pos.app.gateway.setup.LocalSetupLanClient
import com.ukkera.pos.app.gateway.setup.LocalSetupLanHost
import com.ukkera.pos.app.gateway.setup.LocalSetupLanSettings
import com.ukkera.pos.app.gateway.setup.LocalSetupLifecycleOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupMaster
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterBackups
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeLanNetworks
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.SharedLanClientCredentials
import com.ukkera.pos.app.gateway.setup.SharedLanClientCustody
import com.ukkera.pos.app.gateway.setup.SharedLocalSetupLanClient
import com.ukkera.pos.app.gateway.setup.autoApproveCredentialsProvider
import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.database.AndroidOriginalInstallationReceiptOwner
import com.ukkera.pos.database.AndroidSelfOwnedMasterOpenResult
import com.ukkera.pos.database.AndroidSelfOwnedMasterService
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.store.AndroidKeystoreMasterBackupKeys
import com.ukkera.pos.rpc.AndroidOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler
import com.ukkera.pos.security.AndroidDevicePairingTarget
import com.ukkera.pos.security.AndroidDevicePairingTargetOpenResult
import com.ukkera.pos.security.AndroidDevicePairingTargetResult
import com.ukkera.pos.security.AndroidSelfOwnedEnrollmentSource
import com.ukkera.pos.security.AndroidSelfOwnedInstallationOwner
import com.ukkera.pos.security.BranchScope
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
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.android
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Concrete native composition, never caller-supplied authority. Every wrapper retains its exact
 * native owner and delegates to the existing checked factories. Preallocated transfer holders
 * are retained before acquisition; positive returns are captured before checks or allocations.
 * Unconfirmed acquisition/close therefore cannot release the coordinator's process slot.
 */
public class AndroidLocalSetupNativeServices(
    private val application: Application,
    private val publication: LocalClientPublication,
    private val trainingSlot: LocalTrainingCompositionSlot? = null,
    private val headCustody: LocalMasterHeadCustody? = null,
) : LocalSetupNativeServices {
    override suspend fun observeLanNetworks(): List<LocalSetupLanNetwork> =
        LocalSetupNativeLanNetworks.observe()

    override val compositionProfile: LocalCompositionSdkProfileV1 =
        trainingSlot?.let { LocalTrainingSdkProfileV1(it) } ?: LocalMasterSdkProfileV1
    @Volatile private var masterTransfer: JcaSetupMasterAdapter? = null
    private val backupGate = Any()
    private var backups: LocalSetupMasterBackups? = null

    /**
     * Encrypted full-state archives in app-private no-backup storage (never OS cloud backup),
     * sealed by a non-exportable Android Keystore key per composition. Training slots are separate.
     */
    override val masterBackups: LocalSetupMasterBackups? get() = synchronized(backupGate) {
        backups ?: runCatching {
            val suffix = trainingSlot?.let { "." + it.name.lowercase().replace('_', '-') } ?: ""
            val root = File(application.noBackupFilesDir, "ukkera.master-backups$suffix.v1")
            val keys = AndroidKeystoreMasterBackupKeys.custody("ukkera.master-backup$suffix.v1", createIfAbsent = true)
                ?: error("Recovery key unavailable")
            JcaLocalSetupMasterBackups(keys, File(root, "archives"), File(root, "capture"), File(root, "restore"))
        }.getOrNull()?.also { backups = it }
    }
    @Volatile private var lifecycleTransfer: JcaSetupLifecycleAdapter? = null
    @Volatile private var clientTransfer: JcaSetupClientAdapter<AndroidLocalBranchRuntime>? = null
    @Volatile private var freshTargetTransfer: FreshDeviceTarget? = null

    override val clientArchivePruner: LocalClientArchivePruner = CompositeLocalClientArchivePruner {
        buildList {
            clientTransfer?.acquiredOrNull()?.activeClientArchivePruners()?.let(::addAll)
            freshTargetTransfer?.activeClientArchivePruners()?.let(::addAll)
        }
    }

    override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult {
        val slot = trainingSlot
        return if (slot == null) {
            if (originalOnly) AndroidSelfOwnedEnrollmentSource.openOriginal(application)
            else AndroidSelfOwnedEnrollmentSource.open(application)
        } else if (originalOnly) AndroidSelfOwnedEnrollmentSource.openTrainingOriginal(application, slot)
        else AndroidSelfOwnedEnrollmentSource.openTraining(application, slot)
    }

    override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult {
        val slot = trainingSlot
        return if (slot == null) {
            if (preparation) AndroidSelfOwnedInstallationOwner.prepareOriginal(application)
            else AndroidSelfOwnedInstallationOwner.openOriginal(application)
        } else if (preparation) AndroidSelfOwnedInstallationOwner.prepareTraining(application, slot)
        else AndroidSelfOwnedInstallationOwner.openTraining(application, slot)
    }

    override suspend fun prepareFreshDeviceTarget(scope: BranchScope, capabilities: Set<String>):
        LocalSetupFreshDeviceTargetOpenResult = acquireFreshDeviceTarget {
        val slot = trainingSlot
        if (slot == null) AndroidDevicePairingTarget.prepareNew(application, scope, capabilities)
        else AndroidDevicePairingTarget.prepareNewForTraining(application, scope, slot, capabilities)
    }

    override suspend fun openOriginalFreshDeviceTarget(): LocalSetupFreshDeviceTargetOpenResult =
        acquireFreshDeviceTarget {
            val slot = trainingSlot
            if (slot == null) AndroidDevicePairingTarget.openExisting(application)
            else AndroidDevicePairingTarget.openExistingForTraining(application, slot)
        }

    override suspend fun purgeUnlinkedFreshDeviceTarget(): Boolean {
        if (freshTargetTransfer != null) return false
        return AndroidDevicePairingTarget.purgeUnlinked(application, trainingSlot)
    }

    override suspend fun inspectExistingLocalRoleState(): LocalSetupExistingRoleState =
        withContext(Dispatchers.IO) {
            AndroidLocalRoleResetSupport.inspectExistingRoleState(application, trainingSlot, headCustody)
        }

    override suspend fun resetLocalDeviceRole(allowActiveReset: Boolean): Boolean = withContext(Dispatchers.IO) {
        synchronized(backupGate) {
            if (masterTransfer != null || lifecycleTransfer != null || clientTransfer != null || freshTargetTransfer != null) {
                return@withContext false
            }
        }
        val ok = AndroidLocalRoleResetSupport.resetLocalDeviceRole(application, trainingSlot, headCustody, allowActiveReset)
        if (ok) {
            synchronized(backupGate) { backups = null }
        }
        ok
    }

    private suspend fun acquireFreshDeviceTarget(factory: suspend () -> AndroidDevicePairingTargetOpenResult):
        LocalSetupFreshDeviceTargetOpenResult {
        check(freshTargetTransfer == null)
        val holder = FreshDeviceTarget()
        val opened = LocalSetupFreshDeviceTargetOpenResult.Opened(holder)
        freshTargetTransfer = holder // Partial acquisition remains retained before native IO.
        return when (val native = factory()) {
            is AndroidDevicePairingTargetOpenResult.Opened -> {
                holder.capture(native.target) // Exact owner retained before mapping/publication.
                opened
            }
            is AndroidDevicePairingTargetOpenResult.Unresolved -> {
                PosDiag.warn(
                    component = "android.setup.native",
                    event = "fresh_target_acquire_refused",
                    fields = mapOf(
                        "reason" to native.reason.name,
                        "cleanClosed" to native.cleanClosed.toString(),
                    ),
                )
                if (native.cleanClosed) {
                    freshTargetTransfer = null
                }
                LocalSetupFreshDeviceTargetOpenResult.Unresolved(
                    reason = native.reason,
                    original = native.original,
                    cleanPreOpenRefusal = native.cleanClosed,
                )
            }
        }
    }

    override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult {
        check(masterTransfer == null)
        val holder = JcaSetupMasterAdapter(
            owner = this,
            isActiveSlot = { masterTransfer === it },
            clearActiveSlot = { masterTransfer = null },
            createLanHost = { master, scope, settings, selfRegistrationHandler, isRemoteSignInAllowed ->
                JcaSetupLanHostAdapter(
                    retainedMaster = master,
                    retainedScope = scope,
                    settings = settings,
                    requireNetworkAccess = { AndroidLocalNetworkPermission.requireGranted(application) },
                    retainHostOwner = { original ->
                        AndroidOriginalRpcHostOwner.retainExisting(
                            application = application,
                            applicationScope = scope,
                            original = original,
                            lan = settings.lan,
                            advertise = settings.advertiseHost,
                            selfRegistrationHandler = selfRegistrationHandler,
                            isRemoteSignInAllowed = isRemoteSignInAllowed,
                            preferredListenPort = if (settings.lan.listenPort == 0) {
                                com.ukkera.pos.rpc.derivePreferredMasterLanPort(context.materialAtOpen.coordinates.scope)
                            } else null,
                        )
                    },
                    startOwner = { it.start() },
                    endpointOf = { it.endpoint() },
                    syncTrustOf = { it.syncTrustNow() },
                    closeOwner = { it.close() },
                )
            },
        )
        val opened = LocalSetupMasterOpenResult.Opened(holder)
        masterTransfer = holder // Retain BEFORE the actual factory can transfer native custody.
        return when (val native = AndroidLocalBranchRuntime.openOriginalMaster(
            application, context, trainingComposition = trainingSlot != null,
        )) {
            is AndroidSelfOwnedMasterOpenResult.Opened -> {
                holder.capture(native.service)
                opened // No new wrapper or publication between capture and common retention.
            }
            is AndroidSelfOwnedMasterOpenResult.Unresolved -> LocalSetupMasterOpenResult.Unresolved(native.reason)
        }
    }

    override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
        AndroidOriginalInstallationReceiptOwner.attachOriginal(context)

    override suspend fun openInstalledLifecycle(context: SelfOwnedLocalSecurityContext): LocalSetupLifecycleOpenResult {
        check(lifecycleTransfer == null)
        val holder = JcaSetupLifecycleAdapter(
            isActiveSlot = { lifecycleTransfer === it },
            clearActiveSlot = { lifecycleTransfer = null },
        )
        val opened = LocalSetupLifecycleOpenResult.Opened(holder)
        lifecycleTransfer = holder // Retain the transfer slot before native custody can move.
        return when (val native = AndroidSelfOwnedMasterService.forOriginalInstallation(application, context)) {
            is AndroidSelfOwnedMasterOpenResult.Opened -> {
                holder.capture(native.service)
                opened
            }
            is AndroidSelfOwnedMasterOpenResult.Unresolved -> LocalSetupLifecycleOpenResult.Unresolved(native.reason)
        }
    }

    override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? {
        val actual = master as? JcaSetupMasterAdapter
        check(actual != null && masterTransfer === actual && actual.owner === this && clientTransfer == null)
        val holder = JcaSetupClientAdapter<AndroidLocalBranchRuntime>(
            owner = this,
            isActiveSlot = { clientTransfer === it },
            clearActiveSlot = { clientTransfer = null },
        )
        clientTransfer = holder
        val resolvedCurrency = headCustody?.readBranchProfile()?.currencyCode
            ?.let { code -> com.ukkera.pos.types.Currency.entries.firstOrNull { it.name == code } }
            ?: com.ukkera.pos.types.Currency.EGP
        val acquired = AndroidLocalBranchRuntime.connectOriginal(
            application,
            actual.value,
            action,
            trainingComposition = trainingSlot != null,
            companyAutoApproveCredentials = headCustody?.autoApproveCredentialsProvider(),
            branchCurrency = resolvedCurrency,
        )
        if (acquired == null) {
            clientTransfer = null // The real factory's null path already awaited its journal closes.
            return null
        }
        holder.capture(acquired)
        return holder
    }

    override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean =
        connection is JcaSetupEmployeeConnectionAdapter &&
            connection.owner === this &&
            connection.value.belongsTo(application)

    override fun publishClient(owner: Any, client: LocalSetupClient) {
        val actual = client as? JcaSetupClientAdapter<*>
        check(actual != null && actual.owner === this && clientTransfer === actual)
        val runtime = actual.value
        publication.publish(owner, runtime.branchGateway, LocalClientRole.MASTER, runtime::isCurrent, runtime::denyNewWork)
    }

    override fun withdrawClient(owner: Any) { publication.withdraw(owner) }

    override fun publishLanAuthentication(
        owner: Any,
        client: LocalSetupLanClient,
        authentication: LocalSetupLanAuthentication,
    ) {
        val actual = client as? SharedLocalSetupLanClient
        check(actual != null && freshTargetTransfer?.owns(actual) == true && actual.owns(authentication))
        publication.publish(owner, authentication.gateway, LocalClientRole.CLIENT, authentication::isCurrent, authentication::denyNewWork)
    }

    override fun retainLanHost(master: LocalSetupMaster, scope: CoroutineScope,
        settings: LocalSetupLanSettings): LocalSetupLanHost = retainLanHost(master, scope, settings, null)

    override fun retainLanHost(
        master: LocalSetupMaster,
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
        selfRegistrationHandler: LocalRpcSelfRegistrationHandler?,
    ): LocalSetupLanHost = retainLanHost(master, scope, settings, selfRegistrationHandler) { true }

    override fun retainLanHost(
        master: LocalSetupMaster,
        scope: CoroutineScope,
        settings: LocalSetupLanSettings,
        selfRegistrationHandler: LocalRpcSelfRegistrationHandler?,
        isRemoteSignInAllowed: () -> Boolean,
    ): LocalSetupLanHost {
        AndroidLocalNetworkPermission.requireGranted(application)
        val actual = master as? JcaSetupMasterAdapter
        check(actual != null && actual.owner === this && masterTransfer === actual)
        return actual.retainLanHost(scope, settings, selfRegistrationHandler, isRemoteSignInAllowed)
    }

    override fun retainLanClient(
        target: LocalSetupFreshDeviceTarget,
        scope: CoroutineScope,
        originalPairingActionId: DomainId,
        settings: LocalSetupLanSettings,
    ): LocalSetupLanClient {
        AndroidLocalNetworkPermission.requireGranted(application)
        val actual = target as? FreshDeviceTarget
        check(actual != null && actual.owner === this && freshTargetTransfer === actual)
        return actual.retainLanClient(scope, originalPairingActionId, settings)
    }

    private inner class FreshDeviceTarget : LocalSetupFreshDeviceTarget {
        override val compositionProfile: LocalCompositionSdkProfileV1?
            get() = acquired?.compositionProfile
        val owner: AndroidLocalSetupNativeServices get() = this@AndroidLocalSetupNativeServices
        private val attachmentGate = Any()
        @Volatile private var acquired: AndroidDevicePairingTarget? = null
        private var denied = false
        private var lanClient: SharedLocalSetupLanClient? = null
        val value: AndroidDevicePairingTarget get() = checkNotNull(acquired)
        fun capture(value: AndroidDevicePairingTarget) { acquired = value }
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
            lanClient?.let {
                it.requireSelection(scope, originalPairingActionId, settings)
                return@synchronized it
            }
            check(!denied) { "Fresh target is retired" }
            val targetHandle = value
            lateinit var holder: SharedLocalSetupLanClient
            holder = SharedLocalSetupLanClient(
                retainedScope = scope,
                originalPairingActionId = originalPairingActionId,
                settings = settings,
                isSourceCurrent = { owns(holder) },
                requireNetworkAccess = { AndroidLocalNetworkPermission.requireGranted(application) },
                acquireCredentials = { _, action, isCurrent, reportCustody, reportCredentials ->
                    val native = targetHandle.acquireCredentialJournalCustody(originalPairingActionId, action)
                    check(native is AndroidDevicePairingTargetResult.Value) { "Native credential custody is unavailable" }
                    val nativeCustody = native.value
                    reportCustody(object : SharedLanClientCustody {
                        override suspend fun close() = nativeCustody.close()
                    })
                    check(isCurrent() && nativeCustody.isCurrent())
                    val acquiredCreds = if (settings.workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY) {
                        AndroidPairedDeviceClientCredentials.acquireForActorIntents(
                            application, nativeCustody, checkNotNull(settings.actorIntentAction),
                        )
                    } else {
                        AndroidPairedDeviceClientCredentials.acquire(application, nativeCustody)
                    }
                    check(acquiredCreds is AndroidPairedDeviceClientCredentialsResult.Opened) {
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
                    LocalOriginalRpcClientOwner.retainRecoverableExisting(
                        applicationScope = scope,
                        target = targetHandle,
                        originalPairingActionId = originalPairingActionId,
                        lan = settings.lan,
                        platform = { RpcPlatform.android(application) },
                        requireNetwork = { AndroidLocalNetworkPermission.requireGranted(application) },
                    ),
                )
                holder
            } catch (failure: Throwable) {
                holder.retainFailure(failure)
                throw failure // Never restore native-only custody after attempted transfer.
            }
        }

        private suspend fun <T> run(action: suspend (AndroidDevicePairingTarget) -> AndroidDevicePairingTargetResult<T>):
            LocalSetupFreshDeviceTargetResult<T> {
            val current = synchronized(attachmentGate) {
                if (denied || lanClient != null) null else acquired
            } ?: return LocalSetupFreshDeviceTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            return wrapTarget(action(current))
        }

        override suspend fun original(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            run { it.original() }
        override suspend fun recoverApprovedReference(originalPairingActionId: DomainId):
            LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> = run { it.recoverApprovedReference(originalPairingActionId) }
        override suspend fun descriptor(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetDescriptor> =
            run { it.descriptor() }
        override suspend fun acquireSdkIdentity(appId: AppId, deviceName: String):
            LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> =
            run { it.acquireSdkIdentity(appId, deviceName) }
        override suspend fun recoverSdkIdentity(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> =
            run { it.recoverSdkIdentity() }
        override suspend fun respond(challenge: LocalDevicePairingChallenge): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            run { it.respond(challenge) }
        override suspend fun respondReadmission(challenge: LocalDevicePairingChallenge): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            run { it.respondReadmission(challenge) }
        override suspend fun recoverChallenge(originalPairingActionId: DomainId): LocalSetupFreshDeviceTargetResult<LocalDevicePairingChallenge> =
            run { it.recoverChallenge(originalPairingActionId) }
        override suspend fun recoverPossession(originalPairingActionId: DomainId): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
            run { it.recoverPossession(originalPairingActionId) }
        override suspend fun importApprovedMaster(transfer: LocalDevicePairingMasterTransfer):
            LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> = run { target ->
            val certificate = transfer.copyAuthorityCertificate()
            try {
                val root = transfer.copyRootAnnouncement()
                try { target.importApprovedMaster(certificate, root) } finally { root.fill(0) }
            } finally { certificate.fill(0) }
        }
        override suspend fun recoverApprovedMaster(originalPairingActionId: DomainId):
            LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> = run { it.recoverApprovedMaster(originalPairingActionId) }
        override suspend fun beginAfterKnownUnsigned(retirement: LocalDevicePairingUnsignedRetirement):
            LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            run { it.beginAfterKnownUnsigned(retirement) }
        override suspend fun recoverAfterKnownUnsigned(retirement: LocalDevicePairingUnsignedRetirement):
            LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
            run { it.recoverAfterKnownUnsigned(retirement) }
        override fun denyNewWork() {
            synchronized(attachmentGate) {
                denied = true
                // The RPC source alone fences its native target after both original readbacks.
                if (lanClient == null) acquired?.denyNewWork()
            }
        }
        override suspend fun close() {
            denyNewWork()
            val attachment = synchronized(attachmentGate) { lanClient }
            if (attachment == null) value.close() else attachment.close()
            // Both source and RPC factory cleanup must return before setup custody is released.
            check(freshTargetTransfer === this)
            freshTargetTransfer = null
        }
    }

    private fun <T> wrapTarget(result: AndroidDevicePairingTargetResult<T>): LocalSetupFreshDeviceTargetResult<T> =
        when (result) {
            is AndroidDevicePairingTargetResult.Value -> LocalSetupFreshDeviceTargetResult.Value(result.value)
            is AndroidDevicePairingTargetResult.Unavailable -> LocalSetupFreshDeviceTargetResult.Unavailable(result.reason)
        }
}
