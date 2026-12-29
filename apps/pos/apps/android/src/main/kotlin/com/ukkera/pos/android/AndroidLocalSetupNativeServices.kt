package com.ukkera.pos.android

import android.app.Application
import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.gateway.AndroidPairedDeviceClientCredentials
import com.ukkera.pos.app.gateway.AndroidPairedDeviceClientCredentialsResult
import com.ukkera.pos.app.gateway.LocalAuthenticationOnlyConnection
import com.ukkera.pos.app.gateway.LocalRemoteBusinessClientConnection
import com.ukkera.pos.app.gateway.LocalDirectoryClientConnection
import com.ukkera.pos.app.gateway.localPairedClientConnection
import com.ukkera.pos.app.gateway.setup.masterRpcProfile
import com.ukkera.pos.app.gateway.LocalBranchDisplayLabels
import com.ukkera.pos.app.gateway.LocalEndpointBranchGateway
import com.ukkera.pos.app.gateway.setup.LocalSetupLanAuthentication
import com.ukkera.pos.security.PairedDeviceCredentialJournalCustody
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.gateway.AndroidLocalBranchRuntime
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.gateway.setup.LocalRemoteSelfRegistrationPollOutcome
import com.ukkera.pos.app.gateway.setup.LocalSetupClient
import com.ukkera.pos.app.gateway.setup.LocalSetupEmployeeConnection
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTarget
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTargetOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupFreshDeviceTargetResult
import com.ukkera.pos.app.gateway.setup.LocalSetupLanClient
import com.ukkera.pos.app.gateway.setup.LocalSetupLanHost
import com.ukkera.pos.app.gateway.setup.LocalSetupLanSettings
import com.ukkera.pos.app.gateway.setup.LocalSetupMaster
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupLifecycleMaster
import com.ukkera.pos.app.gateway.setup.LocalSetupLifecycleOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.JcaLocalSetupMasterBackups
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterBackups
import com.ukkera.pos.app.gateway.setup.autoApproveCredentialsProvider
import com.ukkera.pos.recovery.store.AndroidKeystoreMasterBackupKeys
import com.ukkera.pos.app.gateway.setup.validateEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.database.AndroidLocalEmployeeEnrollmentConnection
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.database.AndroidOriginalInstallationReceiptOwner
import com.ukkera.pos.database.AndroidSelfOwnedMasterOpenResult
import com.ukkera.pos.database.AndroidSelfOwnedMasterService
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalOriginalInstallationSetup
import com.ukkera.pos.rpc.AndroidOriginalRpcClientOwner
import com.ukkera.pos.rpc.AndroidOriginalRpcHostOwner
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import com.ukkera.pos.security.AndroidSelfOwnedEnrollmentSource
import com.ukkera.pos.security.AndroidSelfOwnedInstallationOwner
import com.ukkera.pos.security.AndroidDevicePairingTarget
import com.ukkera.pos.security.AndroidDevicePairingTargetOpenResult
import com.ukkera.pos.security.AndroidDevicePairingTargetResult
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeeEnrollmentAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeeEnrollmentDefinition
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalEmployeePolicyActivationAction
import com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeePolicyActivationReference
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.security.LocalDevicePairingTargetDescriptor
import com.ukkera.pos.security.LocalDevicePairingTargetReference
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeReadResult
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Concrete native composition, never caller-supplied authority. Every wrapper retains its exact
 * native owner and delegates to the existing checked factories. Preallocated transfer holders
 * are retained before acquisition; positive returns are captured before checks or allocations.
 * Unconfirmed acquisition/close therefore cannot release the coordinator's process slot.
 */
internal class AndroidLocalSetupNativeServices(
    private val application: Application,
    private val trainingSlot: LocalTrainingCompositionSlot? = null,
    private val headCustody: com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustody? = null,
) : LocalSetupNativeServices {
    override suspend fun observeLanNetworks(): List<com.ukkera.pos.app.setup.LocalSetupLanNetwork> =
        com.ukkera.pos.app.gateway.setup.LocalSetupNativeLanNetworks.observe()

    override val compositionProfile: com.ukkera.pos.security.LocalCompositionSdkProfileV1 =
        trainingSlot?.let { com.ukkera.pos.security.LocalTrainingSdkProfileV1(it) }
            ?: com.ukkera.pos.security.LocalMasterSdkProfileV1
    private val publication: LocalClientPublication
        get() = if (trainingSlot == null) (application as PosApplication).localClient
        else (application as PosApplication).trainingLocalClient
    private var masterTransfer: Master? = null
    private val backupGate = Any()
    private var backups: LocalSetupMasterBackups? = null

    /**
     * Encrypted full-state archives in app-private no-backup storage (never OS cloud backup),
     * sealed by a non-exportable Android Keystore key per composition. Training slots are separate.
     */
    override val masterBackups: LocalSetupMasterBackups? get() = synchronized(backupGate) {
        backups ?: runCatching {
            val suffix = trainingSlot?.let { "." + it.name.lowercase().replace('_', '-') } ?: ""
            val root = java.io.File(application.noBackupFilesDir, "ukkera.master-backups$suffix.v1")
            val keys = AndroidKeystoreMasterBackupKeys.custody("ukkera.master-backup$suffix.v1", createIfAbsent = true)
                ?: error("Recovery key unavailable")
            JcaLocalSetupMasterBackups(keys, java.io.File(root, "archives"), java.io.File(root, "capture"), java.io.File(root, "restore"))
        }.getOrNull()?.also { backups = it }
    }
    private var lifecycleTransfer: Lifecycle? = null
    @Volatile
    private var clientTransfer: Client? = null
    @Volatile
    private var freshTargetTransfer: FreshDeviceTarget? = null

    override val clientArchivePruner: com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner =
        com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner {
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

    override suspend fun inspectExistingLocalRoleState(): com.ukkera.pos.app.setup.LocalSetupExistingRoleState =
        withContext(Dispatchers.IO) {
            AndroidLocalRoleResetSupport.inspectExistingRoleState(application, trainingSlot, headCustody)
        }

    override suspend fun resetLocalDeviceRole(allowActiveReset: Boolean): Boolean {
        if (masterTransfer != null || lifecycleTransfer != null || clientTransfer != null || freshTargetTransfer != null) {
            return false
        }
        return withContext(Dispatchers.IO) {
            val ok = AndroidLocalRoleResetSupport.resetLocalDeviceRole(application, trainingSlot, headCustody, allowActiveReset)
            if (ok) {
                synchronized(backupGate) { backups = null }
            }
            ok
        }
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
        val holder = Master()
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
        val holder = Lifecycle()
        val opened = LocalSetupLifecycleOpenResult.Opened(holder)
        lifecycleTransfer = holder // Retain the transfer slot before native custody can move.
        return try {
            when (val native = AndroidSelfOwnedMasterService.forOriginalInstallation(application, context)) {
                is AndroidSelfOwnedMasterOpenResult.Opened -> {
                    holder.capture(native.service)
                    opened
                }
                is AndroidSelfOwnedMasterOpenResult.Unresolved -> LocalSetupLifecycleOpenResult.Unresolved(native.reason)
            }
        } catch (failure: Throwable) {
            // The factory may have transferred custody before throwing. Never release the
            // process slot or infer a target-only close; the exact holder remains retained.
            throw failure
        }
    }

    override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? {
        val actual = master as? Master
        check(actual != null && masterTransfer === actual && actual.owner === this && clientTransfer == null)
        val holder = Client()
        clientTransfer = holder
        val acquired = AndroidLocalBranchRuntime.connectOriginal(
            application,
            actual.value,
            action,
            trainingComposition = trainingSlot != null,
            companyAutoApproveCredentials = headCustody?.autoApproveCredentialsProvider(),
        )
        if (acquired == null) {
            clientTransfer = null // The real factory's null path already awaited its journal closes.
            return null
        }
        holder.capture(acquired)
        return holder
    }

    override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean =
        connection is EmployeeConnection && connection.owner === this && connection.value.belongsTo(application)

    override fun publishClient(owner: Any, client: LocalSetupClient) {
        val actual = client as? Client
        check(actual != null && actual.owner === this && clientTransfer === actual)
        val runtime = actual.value
        publication.publish(owner, runtime.branchGateway, LocalClientRole.MASTER,
            runtime::isCurrent, runtime::denyNewWork)
    }

    override fun withdrawClient(owner: Any) { publication.withdraw(owner) }

    override fun publishLanAuthentication(owner: Any, client: LocalSetupLanClient,
        authentication: LocalSetupLanAuthentication) {
        val actual = client as? LanClient
        check(actual != null && freshTargetTransfer?.owns(actual) == true && actual.owns(authentication))
        publication.publish(owner, authentication.gateway, LocalClientRole.CLIENT,
            authentication::isCurrent, authentication::denyNewWork)
    }

    override fun retainLanHost(master: LocalSetupMaster, scope: CoroutineScope,
        settings: LocalSetupLanSettings): LocalSetupLanHost = retainLanHost(master, scope, settings, null)

    override fun retainLanHost(master: LocalSetupMaster, scope: CoroutineScope,
        settings: LocalSetupLanSettings,
        selfRegistrationHandler: com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler?): LocalSetupLanHost {
        AndroidLocalNetworkPermission.requireGranted(application)
        val actual = master as? Master
        check(actual != null && actual.owner === this && masterTransfer === actual)
        return actual.retainLanHost(scope, settings, selfRegistrationHandler)
    }

    override fun retainLanClient(target: LocalSetupFreshDeviceTarget, scope: CoroutineScope,
        originalPairingActionId: DomainId, settings: LocalSetupLanSettings): LocalSetupLanClient {
        AndroidLocalNetworkPermission.requireGranted(application)
        val actual = target as? FreshDeviceTarget
        check(actual != null && actual.owner === this && freshTargetTransfer === actual)
        return actual.retainLanClient(scope, originalPairingActionId, settings)
    }

    private inner class FreshDeviceTarget : LocalSetupFreshDeviceTarget {
        override val compositionProfile: com.ukkera.pos.security.LocalCompositionSdkProfileV1?
            get() = acquired?.compositionProfile
        val owner: AndroidLocalSetupNativeServices get() = this@AndroidLocalSetupNativeServices
        private val attachmentGate = Any()
        @Volatile private var acquired: AndroidDevicePairingTarget? = null
        private var denied = false
        private var lanClient: LanClient? = null
        val value: AndroidDevicePairingTarget get() = checkNotNull(acquired)
        fun capture(value: AndroidDevicePairingTarget) { acquired = value }
        fun owns(client: LanClient): Boolean = synchronized(attachmentGate) { !denied && lanClient === client }
        fun activeClientArchivePruners(): List<com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner> =
            synchronized(attachmentGate) {
                if (denied) emptyList() else lanClient?.activeClientArchivePruners().orEmpty()
            }

        fun retainLanClient(scope: CoroutineScope, originalPairingActionId: DomainId,
            settings: LocalSetupLanSettings): LanClient = synchronized(attachmentGate) {
            check(freshTargetTransfer === this)
            lanClient?.let {
                it.requireSelection(scope, originalPairingActionId, settings)
                return@synchronized it
            }
            check(!denied) { "Fresh target is retired" }
            val holder = LanClient(scope, originalPairingActionId, settings, this, value)
            lanClient = holder // Transfer and ceremony fence precede the native constructor.
            try {
                holder.capture(AndroidOriginalRpcClientOwner.retainRecoverableExisting(application, scope,
                    value, originalPairingActionId, settings.lan))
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

    private inner class Master : LocalSetupMaster {
        val owner: AndroidLocalSetupNativeServices get() = this@AndroidLocalSetupNativeServices
        private val attachmentGate = Any()
        @Volatile private var acquired: AndroidSelfOwnedMasterService? = null
        private var denied = false
        private var lanHost: LanHost? = null
        val value: AndroidSelfOwnedMasterService get() = checkNotNull(acquired)
        fun capture(value: AndroidSelfOwnedMasterService) { acquired = value }

        fun retainLanHost(
            scope: CoroutineScope,
            settings: LocalSetupLanSettings,
            selfRegistrationHandler: com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler? = null,
        ): LanHost = synchronized(attachmentGate) {
            check(masterTransfer === this)
            lanHost?.let {
                it.requireSelection(scope, settings)
                return@synchronized it
            }
            check(!denied) { "Original Master is retired" }
            val holder = LanHost(application, value, scope, settings, selfRegistrationHandler)
            lanHost = holder // Exact holder precedes suspended original reads and RPC construction.
            holder
        }

        override suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult =
            value.readOwnedOriginalNativeBinding()
        override val mode: StateFlow<LocalMasterLifecycleMode> get() = value.mode
        override suspend fun permitsFirstClientEnrollment(): Boolean = value.originalLocalClient().permitsFirstEnrollment()
        override suspend fun prepareOriginalDefinition(account: LocalAccountProvisioning, authorityEpoch: Revision): LocalBranchInstallationSnapshotV2 =
            value.prepareOriginalDefinition(account, authorityEpoch)
        override suspend fun installOriginal(definition: LocalBranchInstallationDefinitionV2, headLogin: String,
            headSecret: CharArray, employeePassword: CharArray): LocalMasterInstallationOutcome =
            value.installOriginal(definition, headLogin, headSecret, employeePassword)
        override suspend fun resumeOriginalAcknowledgement(): LocalMasterInstallationOutcome = value.resumeOriginalAcknowledgement()
        override suspend fun authenticateAndApplyLifecycle(login: LocalLoginIdentifier, password: CharArray,
            request: LocalMasterLifecycleRequest): LocalMasterLifecycleResult =
            value.authenticateAndApplyLifecycle(login, password, request)
        override suspend fun readOriginalSetup(): LocalOriginalInstallationSetup = value.readOriginalSetup()
        override suspend fun captureFullStateSnapshot(destinationPath: String): com.ukkera.pos.database.LocalMasterStateCapture? =
            value.captureFullStateSnapshot(destinationPath)
        override suspend fun inspectCompactionStatus(
            now: com.ukkera.pos.types.UtcInstant,
            alreadyArchivedThroughSequence: Long?,
            policy: com.ukkera.pos.database.BranchOperationalCompactionPolicyV1,
        ): com.ukkera.pos.database.LocalMasterCompactionStatusV1? =
            value.inspectCompactionStatus(now, alreadyArchivedThroughSequence, policy)
        override suspend fun executeBackupGatedCompaction(
            now: com.ukkera.pos.types.UtcInstant,
            backupCoverage: com.ukkera.pos.database.LocalVerifiedBackupCoverageV1?,
            verifier: com.ukkera.pos.recovery.RecoveryEvidenceVerifier,
            archiveSegmentSink: com.ukkera.pos.database.LocalCompactedArchiveSinkV1?,
            alreadyArchivedThroughSequence: Long?,
            policy: com.ukkera.pos.database.BranchOperationalCompactionPolicyV1,
        ): com.ukkera.pos.database.LocalMasterCompactionOutcomeV1 =
            value.executeBackupGatedCompaction(
                now = now,
                backupCoverage = backupCoverage,
                verifier = verifier,
                archiveSegmentSink = archiveSegmentSink,
                alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                policy = policy,
            )
        override fun denyNewWork() {
            synchronized(attachmentGate) {
                denied = true
                value.denyNewWork()
            }
        }
        override suspend fun quiesceAndClose(): Boolean {
            denyNewWork()
            // Service teardown also owns this Host. Its app transfer must be known closed
            // before a native-only close can release custody after a lost constructor.
            synchronized(attachmentGate) { lanHost }?.close()
            val closed = value.quiesceAndClose()
            if (closed) { check(masterTransfer === this); masterTransfer = null }
            return closed
        }
    }

    private inner class Lifecycle : LocalSetupLifecycleMaster {
        @Volatile private var acquired: AndroidSelfOwnedMasterService? = null
        private var denied = false
        private val value: AndroidSelfOwnedMasterService get() = checkNotNull(acquired)
        fun capture(value: AndroidSelfOwnedMasterService) { acquired = value }

        override val mode: StateFlow<LocalMasterLifecycleMode> get() = value.mode

        override suspend fun authenticateAndApplyLifecycle(login: LocalLoginIdentifier, password: CharArray,
            request: LocalMasterLifecycleRequest): LocalMasterLifecycleResult {
            check(!denied && lifecycleTransfer === this) { "Installed lifecycle owner is retired" }
            return if (request.action == com.ukkera.pos.security.LocalMasterLifecycleAction.STOP)
                value.authenticateAndRecoverLifecycleStop(login, password, request)
            else value.authenticateAndApplyLifecycle(login, password, request)
        }

        override fun denyNewWork() {
            denied = true
            acquired?.denyNewWork()
        }

        override suspend fun quiesceAndClose(): Boolean {
            denyNewWork()
            val closed = value.quiesceAndClose()
            if (closed) { check(lifecycleTransfer === this); lifecycleTransfer = null }
            return closed
        }
    }

    private class LanHost(
        private val application: Application,
        private val retainedMaster: AndroidSelfOwnedMasterService,
        private val retainedScope: CoroutineScope,
        private val settings: LocalSetupLanSettings,
        private val selfRegistrationHandler: com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler? = null,
    ) : LocalSetupLanHost {
        private val gate = Mutex()
        private val captured = CompletableDeferred<AndroidOriginalRpcHostOwner>()
        private var acquisition: Deferred<Unit>? = null
        private var constructorEntered = false
        private var closing: CompletableDeferred<Unit>? = null

        fun requireSelection(scope: CoroutineScope, selection: LocalSetupLanSettings) {
            check(retainedScope === scope && settings.sameSelection(selection)) { "Original Host attachment differs" }
        }

        private fun requireAvailable() {
            check(closing == null && retainedScope.coroutineContext[Job]?.isActive == true) {
                "Original Host attachment is retired"
            }
        }

        private suspend fun acquireOwner(): AndroidOriginalRpcHostOwner {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                requireAvailable()
                acquisition ?: retainedScope.async(start = CoroutineStart.LAZY) {
                    gate.withLock { requireAvailable() }
                    AndroidLocalNetworkPermission.requireGranted(application)
                    val original = retainedMaster.originalLocalClient()
                    gate.withLock {
                        requireAvailable()
                        constructorEntered = true
                        try {
                            val actual = AndroidOriginalRpcHostOwner.retainExisting(application, retainedScope,
                                original, settings.lan, settings.advertiseHost, selfRegistrationHandler)
                            check(captured.complete(actual)) // Direct retention before any suspension.
                        } catch (failure: Throwable) {
                            captured.completeExceptionally(failure)
                            throw failure
                        }
                    }
                }.also { acquisition = it }
            }
            pending.start() // Never launch while the synchronous Master attachment monitor is held.
            pending.await()
            val owner = captured.await()
            currentCoroutineContext().ensureActive()
            gate.withLock { requireAvailable() }
            return owner
        }

        override suspend fun start(): LocalSetupLanEndpoint {
            AndroidLocalNetworkPermission.requireGranted(application)
            val owner = acquireOwner()
            AndroidLocalNetworkPermission.requireGranted(application)
            owner.start()
            val endpoint = owner.endpoint()
            currentCoroutineContext().ensureActive()
            gate.withLock { requireAvailable() }
            return LocalSetupLanEndpoint(endpoint.address, endpoint.port)
        }

        override suspend fun syncTrustNow() {
            currentCoroutineContext().ensureActive()
            val ready = gate.withLock { closing == null && constructorEntered && captured.isCompleted }
            if (ready) captured.await().syncTrustNow()
        }

        override suspend fun endpoint(): LocalSetupLanEndpoint {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                requireAvailable()
                checkNotNull(acquisition) { "Original Host attachment has not been started" }
            }
            pending.await()
            val owner = captured.await()
            currentCoroutineContext().ensureActive()
            gate.withLock { requireAvailable() }
            val endpoint = owner.endpoint()
            currentCoroutineContext().ensureActive()
            gate.withLock { requireAvailable() }
            return LocalSetupLanEndpoint(endpoint.address, endpoint.port)
        }

        override suspend fun close(): Unit = withContext(NonCancellable) {
            val selected = gate.withLock {
                closing?.let { it to false } ?: CompletableDeferred<Unit>().let {
                    closing = it // Terminal even if Start has never admitted an acquisition.
                    it to true
                }
            }
            val outcome = selected.first
            if (!selected.second) {
                outcome.await()
                return@withContext
            }
            try {
                gate.withLock { acquisition }?.join()
                // A cancelled acquisition can still have returned/captured an actual owner.
                // Lost construction remains unknown, never a native-only Master close.
                if (gate.withLock { constructorEntered }) captured.await().close()
                outcome.complete(Unit)
            } catch (failure: Throwable) {
                outcome.completeExceptionally(failure)
                throw failure
            }
        }
    }

    private inner class LanClient(
        private val retainedScope: CoroutineScope,
        private val originalPairingActionId: DomainId,
        private val settings: LocalSetupLanSettings,
        private val source: FreshDeviceTarget,
        private val target: AndroidDevicePairingTarget,
    ) : LocalSetupLanClient {
        private val captured = CompletableDeferred<AndroidOriginalRpcClientOwner>()
        private val gate = Mutex()
        private val denied = AtomicBoolean(false)
        private val ownedJob = SupervisorJob()
        private val owned = CoroutineScope(retainedScope.coroutineContext.minusKey(Job) + ownedJob)
        private var preparing: Deferred<AndroidOriginalRpcClientOwner>? = null
        private var discovering: Deferred<Unit>? = null
        private var selectedCandidateId: DomainId? = null
        private var connecting: Deferred<Unit>? = null
        private var selectedEndpoint: LocalSetupLanEndpoint? = null
        private var closing: Deferred<Unit>? = null
        private var recovering: Deferred<Unit>? = null
        private var activeSettings: LocalSetupLanSettings = settings
        private var networkReselectionRequired: Boolean = false
        private val transportChanging = AtomicBoolean(false)
        private var custody: PairedDeviceCredentialJournalCustody? = null
        @Volatile private var credentials: AndroidPairedDeviceClientCredentials? = null
        fun activeClientArchivePruners(): List<com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner> =
            credentials?.activeClientArchivePruners().orEmpty()
        private val authentication = AtomicReference<LanAuthentication?>(null)
        private val retired = CompletableDeferred<Unit>()
        private val denialFailure = AtomicReference<Throwable?>(null)

        init {
            retainedScope.launch(start = CoroutineStart.UNDISPATCHED) {
                try { retired.await() }
                finally { withContext(NonCancellable) { try { close() } catch (_: Exception) { /* Owner remains retained. */ } } }
            }
        }

        fun capture(value: AndroidOriginalRpcClientOwner) { check(captured.complete(value)) }
        fun retainFailure(failure: Throwable) { captured.completeExceptionally(failure) }
        fun requireSelection(scope: CoroutineScope, actionId: DomainId, selection: LocalSetupLanSettings) {
            check(retainedScope === scope && originalPairingActionId == actionId && activeSettings.sameSelection(selection)) {
                "Original Client attachment differs"
            }
        }
        fun owns(value: LocalSetupLanAuthentication): Boolean = authentication.get() === value && value.isCurrent()
        private fun current(): Boolean = !denied.get() && source.owns(this) &&
            retainedScope.coroutineContext[Job]?.isActive == true
        private fun workCurrent(): Boolean = current() && !transportChanging.get()

        override val discoveredMasters: kotlinx.coroutines.flow.Flow<List<com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster>> =
            kotlinx.coroutines.flow.flow {
                captured.await().discoveredMasters.collect { entries ->
                    emit(if (current()) entries.map { entry ->
                        com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster(entry.candidateId, entry.displayName,
                            entry.fingerprint, entry.matchesOriginalMaster)
                    } else emptyList())
                }
            }

        private suspend fun prepareOwned(): AndroidOriginalRpcClientOwner {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(current()) { "Original Client attachment is retired" }
                preparing ?: owned.async(start = CoroutineStart.LAZY) {
                    val rpc = captured.await()
                    settings.credentialAction?.let { action ->
                        check(current())
                        val native = target.acquireCredentialJournalCustody(originalPairingActionId, action)
                        check(native is AndroidDevicePairingTargetResult.Value) { "Native credential custody is unavailable" }
                        custody = native.value // Retain actual custody before further IO or checking currentness.
                        check(current() && native.value.isCurrent())
                        val acquired = if (settings.workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY)
                            AndroidPairedDeviceClientCredentials.acquireForActorIntents(application, native.value,
                                checkNotNull(settings.actorIntentAction))
                        else AndroidPairedDeviceClientCredentials.acquire(application, native.value)
                        check(acquired is AndroidPairedDeviceClientCredentialsResult.Opened) { "Device credential journal is unavailable" }
                        credentials = acquired.credentials // Retain before the raw target can transfer/close.
                        check(current() && acquired.credentials.isCurrent())
                    }
                    check(current())
                    rpc
                }.also { preparing = it; it.start() }
            }
            val rpc = pending.await()
            currentCoroutineContext().ensureActive()
            check(current())
            return rpc
        }

        override suspend fun startDiscovery() {
            AndroidLocalNetworkPermission.requireGranted(application)
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(workCurrent() && recovering?.isCompleted != false && selectedEndpoint == null && selectedCandidateId == null) {
                    "Original Client discovery is unavailable"
                }
                discovering ?: owned.async(start = CoroutineStart.LAZY) {
                    val rpc = prepareOwned()
                    AndroidLocalNetworkPermission.requireGranted(application)
                    rpc.startDiscovery()
                    check(current())
                }.also { recovering = null; discovering = it; it.start() }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
            gate.withLock { check(workCurrent() && discovering === pending) { "Original discovery generation is retired" } }
        }

        override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
            AndroidLocalNetworkPermission.requireGranted(application)
            connectSelected(endpoint, null)
        }

        override suspend fun connectDiscovered(candidateId: DomainId) {
            AndroidLocalNetworkPermission.requireGranted(application)
            connectSelected(null, candidateId)
        }

        private suspend fun connectSelected(endpoint: LocalSetupLanEndpoint?, candidateId: DomainId?) {
            currentCoroutineContext().ensureActive()
            check((endpoint == null) != (candidateId == null))
            val totalStartNs = System.nanoTime()
            var createdHere = false
            var prepareOwnedMs = 0L
            var rpcConnectMs = 0L
            var publishAuthMs = 0L
            var branchInfoMs = 0L
            val pending = gate.withLock {
                check(workCurrent() && recovering?.isCompleted != false) { "Original Client attachment is retired" }
                endpoint?.let { activeSettings.validateEndpoint(it) }
                if (connecting != null) check(selectedEndpoint == endpoint && selectedCandidateId == candidateId) {
                    "Selected Master differs"
                }
                connecting ?: run {
                    createdHere = true
                    owned.async(start = CoroutineStart.LAZY) {
                        val prepStartNs = System.nanoTime()
                        val rpc = prepareOwned()
                        prepareOwnedMs = (System.nanoTime() - prepStartNs) / 1_000_000L
                        AndroidLocalNetworkPermission.requireGranted(application)
                        val connectStartNs = System.nanoTime()
                        if (endpoint != null) connectEndpointWithRecovery(rpc, activeSettings.validateEndpoint(endpoint))
                        else rpc.connectDiscovered(checkNotNull(candidateId))
                        rpcConnectMs = (System.nanoTime() - connectStartNs) / 1_000_000L
                        val publishStartNs = System.nanoTime()
                        branchInfoMs = publishAuthentication(rpc)
                        publishAuthMs = (System.nanoTime() - publishStartNs) / 1_000_000L
                    }.also {
                        selectedEndpoint = endpoint
                        selectedCandidateId = candidateId
                        recovering = null
                        connecting = it
                        it.start()
                    }
                }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
            gate.withLock { check(workCurrent() && connecting === pending) { "Original Client generation is retired" } }
            if (!createdHere) {
                val rpc = captured.await()
                // Reobserve the same physical session when adopting an existing connecting deferred;
                // never acquire another owner or journal.
                if (endpoint != null) rpc.connect(activeSettings.validateEndpoint(endpoint))
                else rpc.connectDiscovered(checkNotNull(candidateId))
            }
            authentication.get()?.let { check(it.isCurrent()) }
            val totalMs = (System.nanoTime() - totalStartNs) / 1_000_000L
            PosDiag.info(
                component = "setup.lan_client",
                event = "connect_selected_timing",
                latencyMs = totalMs,
                fields = mapOf(
                    "prepareOwnedMs" to prepareOwnedMs,
                    "rpcConnectMs" to rpcConnectMs,
                    "publishAuthMs" to publishAuthMs,
                    "branchInfoMs" to branchInfoMs,
                    "totalMs" to totalMs,
                    "createdHere" to createdHere,
                ),
            )
        }

        private suspend fun connectEndpointWithRecovery(
            rpc: AndroidOriginalRpcClientOwner,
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
                        component = "setup.lan_client",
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

        private suspend fun publishAuthentication(rpc: AndroidOriginalRpcClientOwner): Long {
            check(workCurrent())
            var branchInfoMs = 0L
            val journal = credentials
            if (journal != null) {
                val approved = checkNotNull(rpc.approvedMaster.value)
                check(journal.credentials.owner.scope == approved.scope &&
                    journal.credentials.owner.deviceId == approved.targetDeviceId && journal.isCurrent())
                val branchInfoStartNs = System.nanoTime()
                val branchInfo = try {
                    kotlinx.coroutines.withTimeoutOrNull(2_000L) {
                        rpc.fetchSelfRegistrationBranchInfo()
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
                branchInfoMs = (System.nanoTime() - branchInfoStartNs) / 1_000_000L
                val labels = LocalBranchDisplayLabels(
                    approved.scope,
                    branchInfo?.companyName?.takeIf { it.isNotBlank() } ?: ("Company " + approved.scope.companyId.value),
                    branchInfo?.branchName?.takeIf { it.isNotBlank() } ?: ("Branch " + approved.scope.branchId.value),
                    branchCurrency = branchInfo?.currencyCode?.let { code ->
                        com.ukkera.pos.types.Currency.entries.firstOrNull { it.name == code }
                    } ?: com.ukkera.pos.types.Currency.EGP,
                )
                val attachment = if (settings.workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY) {
                    val profile = checkNotNull(settings.workflow.masterRpcProfile()) { "Business workflow selection is absent" }
                    val endpoint = rpc.directoryClient(profile)
                    val intents = checkNotNull(journal.actorIntentSource(rpc)) { "Actor intent custody is unavailable" }
                    check(endpoint.isCurrent() && journal.isCurrent() && current())
                    // Same retained original Client; the Master authorizes every business call.
                    val creation = rpc.employeeCreationClient(endpoint)
                    check(creation.isCurrent() && endpoint.isCurrent() && current())
                    val connection = localPairedClientConnection(endpoint, endpoint.connectionId,
                        journal.credentials.owner, labels, profile,
                        acquirePhysicalBinding = { journal.remotePhysicalBinding(rpc, endpoint) }
                    ) { workCurrent() && journal.isCurrent() && endpoint.isCurrent() }
                    val gateway = when (connection) {
                        is LocalRemoteBusinessClientConnection -> LocalEndpointBranchGateway.remoteBusiness(
                            MutableStateFlow(connection), journal.credentials, intents, creation)
                        is LocalDirectoryClientConnection -> LocalEndpointBranchGateway.directoryWithEmployeeCreation(
                            MutableStateFlow(connection), journal.credentials, intents, profile, creation)
                        else -> error("Business workflow attachment is absent")
                    }
                    LanAuthentication(gateway, journal, endpoint::isCurrent)
                } else {
                    val service = rpc.authenticationService()
                    check(service.isCurrent())
                    val connection = localPairedClientConnection(service, service.connectionId,
                        journal.credentials.owner, labels, profile = null
                    ) { workCurrent() && journal.isCurrent() && service.isCurrent() } as LocalAuthenticationOnlyConnection
                    val gateway = LocalEndpointBranchGateway.authenticationOnly(MutableStateFlow(connection), journal.credentials)
                    LanAuthentication(gateway, journal, service::isCurrent)
                }
                authentication.set(attachment) // Retain before checks/delivery; close owns the gateway.
                check(attachment.isCurrent())
            }
            return branchInfoMs
        }

        override suspend fun recoverTransport(): Unit = recoverTransport(null)

        override suspend fun retireTransportForReselection() {
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(current() && closing == null) { "Original Client attachment is retired" }
                if (networkReselectionRequired && recovering == null) return
                recovering ?: run {
                    check(preparing?.isCompleted == true && preparing?.isCancelled == false &&
                        (discovering != null || connecting != null)) { "Original native preparation is unconfirmed" }
                    val oldDiscovery = discovering
                    val oldConnection = connecting
                    transportChanging.set(true)
                    try { authentication.get()?.denyNewWork() }
                    catch (failure: Throwable) { denialFailure.compareAndSet(null, failure) }
                    owned.async(start = CoroutineStart.LAZY) {
                        oldDiscovery?.join()
                        oldConnection?.join()
                        authentication.get()?.let { old -> old.denyNewWork(); old.actualGateway.closeAndAwait() }
                        denialFailure.get()?.let { throw it }
                        val rpc = checkNotNull(preparing).await()
                        rpc.retireTransportForReselection()
                        gate.withLock {
                            check(current() && closing == null && credentials?.isCurrent() != false) {
                                "Recovered native Client attachment is retired"
                            }
                            authentication.set(null)
                            discovering = null
                            connecting = null
                            selectedEndpoint = null
                            selectedCandidateId = null
                            networkReselectionRequired = true
                            recovering = null
                        }
                    }.also { recovering = it; it.start() }
                }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
        }

        override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) {
            AndroidLocalNetworkPermission.requireGranted(application)
            currentCoroutineContext().ensureActive()
            val pending = gate.withLock {
                check(current() && closing == null) { "Original Client attachment is retired" }
                if (replacement != null) {
                    require(activeSettings.sameCustodyAndWorkflow(replacement)) {
                        "Network reselection cannot change workflow or credential custody"
                    }
                }
                recovering ?: run {
                    check(preparing?.isCompleted == true && preparing?.isCancelled == false &&
                        (networkReselectionRequired || discovering != null || connecting != null)) {
                        "Original native preparation is unconfirmed"
                    }
                    val oldDiscovery = discovering
                    val oldConnection = connecting
                    transportChanging.set(true) // Deny every old connection closure before draining it.
                    try { authentication.get()?.denyNewWork() }
                    catch (failure: Throwable) { denialFailure.compareAndSet(null, failure) }
                    owned.async(start = CoroutineStart.LAZY) {
                        var rpcRecoverEntered = false
                        var rpc: AndroidOriginalRpcClientOwner? = null
                        try {
                            oldDiscovery?.join()
                            oldConnection?.join()
                            authentication.get()?.let { old -> old.denyNewWork(); old.actualGateway.closeAndAwait() }
                            denialFailure.get()?.let { throw it }
                            val owner = checkNotNull(preparing).await()
                            rpc = owner
                            AndroidLocalNetworkPermission.requireGranted(application)
                            rpcRecoverEntered = true
                            try {
                                owner.recoverTransport(replacement?.lan)
                            } catch (networkUnavailable: com.ukkera.pos.rpc.LocalRpcClientRecoveryNetworkUnavailable) {
                                gate.withLock {
                                    if (current() && closing == null) {
                                        authentication.set(null)
                                        discovering = null
                                        connecting = null
                                        selectedEndpoint = null
                                        selectedCandidateId = null
                                        networkReselectionRequired = true
                                        recovering = null
                                    }
                                }
                                throw com.ukkera.pos.app.gateway.setup.LocalSetupLanClientNetworkUnavailable(cause = networkUnavailable)
                            }
                            gate.withLock {
                                check(current() && closing == null && credentials?.isCurrent() != false) {
                                    "Recovered native Client attachment is retired"
                                }
                                if (replacement != null) activeSettings = replacement
                                networkReselectionRequired = false
                                authentication.set(null)
                                discovering = null
                                connecting = null
                                selectedEndpoint = null
                                selectedCandidateId = null
                                transportChanging.set(false)
                            }
                        } catch (networkUnavailable: com.ukkera.pos.app.gateway.setup.LocalSetupLanClientNetworkUnavailable) {
                            throw networkUnavailable
                        } catch (failure: Throwable) {
                            val closureConfirmed = denialFailure.get() == null && (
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
                    }.also { recovering = it; it.start() }
                }
            }
            pending.await()
            currentCoroutineContext().ensureActive()
            gate.withLock { check(workCurrent() && recovering === pending) { "Native Client recovery is retired" } }
        }

        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        override fun transportConnectedNow(): Boolean {
            if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return false
            return try { captured.getCompleted().transportConnectedNow() } catch (_: Exception) { false }
        }

        override suspend fun authentication(): LocalSetupLanAuthentication? {
            currentCoroutineContext().ensureActive()
            check(workCurrent())
            return authentication.get()?.takeIf { it.isCurrent() }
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
            private val journal: AndroidPairedDeviceClientCredentials,
            private val rpcCurrent: () -> Boolean,
        ) : LocalSetupLanAuthentication {
            private val locallyDenied = AtomicBoolean(false)
            override val gateway: BranchUiGateway get() = actualGateway
            override fun isCurrent(): Boolean = !locallyDenied.get() && workCurrent() &&
                authentication.get() === this && journal.isCurrent() && rpcCurrent() && actualGateway.configured
            override fun denyNewWork() { locallyDenied.set(true); actualGateway.close() }
        }

        override suspend fun close(): Unit = withContext(NonCancellable) {
            denied.set(true) // Synchronous denial precedes owned work drain and all actual close.
            try { authentication.get()?.denyNewWork() }
            catch (failure: Throwable) { denialFailure.compareAndSet(null, failure) }
            val pending = gate.withLock {
                closing ?: owned.async(start = CoroutineStart.LAZY) {
                    var failure: Throwable? = null
                    suspend fun attempt(action: suspend () -> Unit) {
                        try { action() } catch (caught: Throwable) {
                            if (failure == null) failure = caught else if (failure !== caught) failure!!.addSuppressed(caught)
                        }
                    }
                    attempt { gate.withLock { recovering }?.join() }
                    // Retain all acquired owners even if denial or connection preparation failed.
                    attempt { gate.withLock { preparing }?.join() }
                    attempt { gate.withLock { discovering }?.join() }
                    attempt { gate.withLock { connecting }?.join() }
                    // Drain accepted credential/application work before closing the actual file owner.
                    attempt { authentication.get()?.actualGateway?.closeAndAwait() }
                    attempt { captured.await().close() }
                    attempt { credentials?.close() }
                    attempt { custody?.close() }
                    denialFailure.get()?.let { caught ->
                        if (failure == null) failure = caught
                        else if (failure !== caught) failure!!.addSuppressed(caught)
                    }
                    failure?.let { throw it }
                    retired.complete(Unit)
                    Unit
                }.also { closing = it; it.start() }
            }
            pending.await()
            ownedJob.cancelAndJoin()
        }
    }

    private inner class Client : LocalSetupClient {
        val owner: AndroidLocalSetupNativeServices get() = this@AndroidLocalSetupNativeServices
        @Volatile private var acquired: AndroidLocalBranchRuntime? = null
        val value: AndroidLocalBranchRuntime get() = checkNotNull(acquired)
        fun acquiredOrNull(): AndroidLocalBranchRuntime? = acquired
        fun capture(value: AndroidLocalBranchRuntime) { acquired = value }
        override fun isCurrent(): Boolean = value.isCurrent()
        override fun denyNewWork(): Unit = value.denyNewWork()
        override fun localBranchGateway(): BranchUiGateway? = acquiredOrNull()?.branchGateway
        override suspend fun close() {
            value.close()
            check(clientTransfer === this)
            clientTransfer = null
        }
        override suspend fun prepareEmployeeEnrollment(requestId: DomainId, definition: LocalAccountProvisioning): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
            value.prepareEmployeeEnrollment(requestId, definition)
        override suspend fun approveEmployeeEnrollment(action: LocalEmployeeEnrollmentAction, headLogin: String, headSecret: CharArray):
            LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> = wrap(value.approveEmployeeEnrollment(action, headLogin, headSecret))
        override suspend fun recoverEmployeeEnrollmentApproval(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> =
            wrap(value.recoverEmployeeEnrollmentApproval(originalActionId))
        override suspend fun recoverEmployeeEnrollmentConnection(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> =
            wrap(value.recoverEmployeeEnrollmentConnection(originalActionId))
        override suspend fun reviewEmployeeEnrollment(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
            value.reviewEmployeeEnrollment(originalActionId)
        override suspend fun retainedEmployeeEnrollments(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
            value.retainedEmployeeEnrollments()
        override suspend fun currentAdmittedDeviceIds(): Set<DomainId>? =
            value.currentAdmittedDeviceIds()
        override suspend fun isEmployeeLoginTaken(login: LocalLoginIdentifier): Boolean? =
            value.isEmployeeLoginTaken(login)
        override suspend fun prepareEmployeePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy):
            LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> = value.prepareEmployeePolicy(requestId, nextPolicy)
        override suspend fun approveEmployeePolicy(action: LocalEmployeePolicyActivationAction, headLogin: String,
            headSecret: CharArray): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
            try { return value.approveEmployeePolicy(action, headLogin, headSecret) }
            finally { headSecret.fill('\u0000') }
        }
        override suspend fun reviewEmployeePolicy(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
            value.reviewEmployeePolicy(originalActionId)
        override suspend fun recoverEmployeePolicyApproval(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
            value.recoverEmployeePolicyApproval(originalActionId)
        override suspend fun recoverEmployeePolicyConnection(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
            value.recoverEmployeePolicyConnection(originalActionId)
        override suspend fun retainedEmployeePolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
            value.retainedEmployeePolicies()
        override suspend fun activateEmployeePolicy(approval: LocalEmployeePolicyActivationAuthorityReceipt,
            nextPolicy: ActivatedLocalPolicy): LocalCredentialAdministrationResult = value.activateEmployeePolicy(approval, nextPolicy)
        override suspend fun lookupEmployeePolicy(approval: LocalEmployeePolicyActivationAuthorityReceipt,
            nextPolicy: ActivatedLocalPolicy): LocalProvisioningStatus = value.lookupEmployeePolicy(approval, nextPolicy)
        override suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
            value.retainedDevicePairings()
        override suspend fun prepareDeviceReadmissionData(requestId: DomainId, retiredDeviceId: DomainId,
            identity: LocalDevicePairingSdkIdentityV2, mode: com.ukkera.pos.security.LocalDeviceReadmissionModeV1):
            LocalCompanyAuthorityResult<com.ukkera.pos.security.LocalDeviceReadmissionDefinitionV1> =
            value.prepareDeviceReadmissionData(requestId, retiredDeviceId, identity, mode)
        override suspend fun prepareDeviceReadmission(requested: com.ukkera.pos.security.LocalDeviceReadmissionDefinitionV1):
            LocalCompanyAuthorityResult<LocalDevicePairingAction> = value.prepareDeviceReadmission(requested)
        override suspend fun prepareSdkBoundDevicePairing(requestId: DomainId, sdkIdentity: LocalDevicePairingSdkIdentityV2):
            LocalCompanyAuthorityResult<LocalDevicePairingAction> = value.prepareSdkBoundDevicePairing(requestId, sdkIdentity)
        override suspend fun proveDevicePairingTarget(action: LocalDevicePairingAction,
            possession: LocalDevicePairingPossession): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
            value.proveDevicePairingTarget(action, possession)
        override suspend fun reviewDevicePairing(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
            value.reviewDevicePairing(originalActionId)
        override suspend fun approveDevicePairing(action: LocalDevicePairingAction, headLogin: String,
            headSecret: CharArray): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
            try { return value.approveDevicePairing(action, headLogin, headSecret) }
            finally { headSecret.fill('\u0000') }
        }
        override suspend fun recoverDevicePairingApproval(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
            value.recoverDevicePairingApproval(originalActionId)
        override suspend fun retireKnownUnsignedDevicePairing(originalActionId: DomainId):
            LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
            value.retireKnownUnsignedDevicePairing(originalActionId)
        override suspend fun recoverUnsignedDevicePairingRetirement(originalActionId: DomainId):
            LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
            value.recoverUnsignedDevicePairingRetirement(originalActionId)
        override suspend fun admitOriginalDevice(approval: LocalDevicePairingApproval): LocalCredentialAdministrationResult =
            value.admitOriginalDevice(approval)
        override suspend fun lookupOriginalDeviceAdmission(originalActionId: DomainId): LocalProvisioningStatus =
            value.lookupOriginalDeviceAdmission(originalActionId)
        override suspend fun enrollApprovedEmployee(originalRequestId: DomainId, password: CharArray): LocalEnrollmentResult =
            value.enrollApprovedEmployee(originalRequestId, password)
        override suspend fun lookupEmployeeEnrollment(originalRequestId: DomainId): LocalEnrollmentResult = value.lookupEmployeeEnrollment(originalRequestId)
        override suspend fun acquireEmployeeIntentJournal(originalRequestId: DomainId, action: NativeEmployeeClientJournalAction): Boolean =
            value.acquireEmployeeIntentJournal(originalRequestId, action)
        private fun wrap(result: LocalCompanyAuthorityResult<AndroidLocalEmployeeEnrollmentConnection>): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> =
            when (result) {
                is LocalCompanyAuthorityResult.Value -> LocalCompanyAuthorityResult.Value(EmployeeConnection(result.value))
                is LocalCompanyAuthorityResult.Unavailable -> result
            }
    }

    private inner class EmployeeConnection(val value: AndroidLocalEmployeeEnrollmentConnection) : LocalSetupEmployeeConnection {
        val owner: AndroidLocalSetupNativeServices get() = this@AndroidLocalSetupNativeServices
        override val requested: LocalEmployeeEnrollmentDefinition get() = value.requested
        override val approval: LocalEmployeeEnrollmentAuthorityReceipt get() = value.approval
        override val originalRequestId: DomainId get() = value.originalRequestId
        override val originalActionId: DomainId get() = value.originalActionId
        override val actorId: DomainId get() = value.actorId
    }
}
