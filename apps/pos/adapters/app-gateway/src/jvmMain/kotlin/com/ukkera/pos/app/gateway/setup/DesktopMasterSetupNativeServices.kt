package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.DesktopClientJournalStorage
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.DesktopLocalBranchRuntime
import com.ukkera.pos.app.gateway.DesktopOriginalPhysicalJournalExecutionGate
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.LocalCatalogReturnPolicySource
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.UnavailableCompanyPublicationSignatureVerifier
import com.ukkera.pos.database.AndroidSelfOwnedMasterOpenResult
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.UnavailablePhysicalRecordingExecutionGate
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler
import com.ukkera.pos.rpc.derivePreferredMasterLanPort
import com.ukkera.pos.sales.store.UnavailableRetailJournalParticipantsSource
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.readOriginalBusinessPublications
import com.ukkera.pos.security.readOriginalPurchasingPolicies
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.security.JvmSecureIdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Genuine Windows/macOS Master-service natives. [openProvisioner] and [openTarget] are the desktop
 * original owners observed from the running service process; [factory] is the one desktop host
 * identity; [identityStore] is the service's SDK identity store for the LAN host.
 */
public class DesktopMasterSetupPlatform(
    internal val openProvisioner: suspend (originalOnly: Boolean) -> LocalProvisionerOpenResult,
    internal val openTarget: suspend (preparation: Boolean) -> SelfOwnedNativeOpenResult,
    internal val factory: DesktopSelfOwnedMasterServiceFactory,
    internal val identityStore: () -> JvmSecureIdentityStore,
    /** The service's own same-device cohost journal custody (see [DesktopClientJournalStorages.masterService]).
     * Absent custody keeps the same-device Client and every admin ceremony unavailable. */
    internal val clientJournals: (() -> DesktopClientJournalStorage)? = null,
    /** The service's own encrypted Master backup custody; absent keeps backup/restore unavailable. */
    internal val masterBackups: (() -> LocalSetupMasterBackups)? = null,
    /** Optional >90-day client archive pruner when a paired LAN client archive store is attached. */
    internal val clientArchivePruner: (() -> LocalClientArchivePruner?)? = null,
    /** Non-authoritative local on-disk role inspection for Master <-> Client switching (#884). */
    internal val inspectRoleState: () -> com.ukkera.pos.app.setup.LocalSetupExistingRoleState = {
        com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE
    },
    /** Explicit slot-isolated local Master reset after all native handles are closed (#884). */
    internal val resetRole: (allowActiveReset: Boolean) -> Boolean = { false },
)

/**
 * Desktop Master SERVICE composition: provisioner, original target, Master installation and
 * operation, receipt, lifecycle, the original LAN host and the same-device original (cohost) Client
 * that the shared coordinator's admin ceremonies use, over the same shared owners as Android.
 */
public class DesktopMasterSetupNativeServices(
    private val platform: DesktopMasterSetupPlatform,
    private val trainingSlot: LocalTrainingCompositionSlot? = null,
    private val headCustody: LocalMasterHeadCustody? = null,
) : LocalSetupNativeServices {
    override suspend fun observeLanNetworks(): List<com.ukkera.pos.app.setup.LocalSetupLanNetwork> =
        LocalSetupNativeLanNetworks.observe()

    override suspend fun inspectExistingLocalRoleState(): com.ukkera.pos.app.setup.LocalSetupExistingRoleState =
        withContext(Dispatchers.IO) { platform.inspectRoleState() }

    override suspend fun resetLocalDeviceRole(allowActiveReset: Boolean): Boolean = withContext(Dispatchers.IO) {
        synchronized(backupGate) {
            if (masterTransfer != null || lifecycleTransfer != null || clientTransfer != null) return@withContext false
        }
        val ok = platform.resetRole(allowActiveReset)
        if (ok) {
            runCatching { headCustody?.clear() }
            synchronized(backupGate) {
                backups = null
                serviceStorage = null
            }
        }
        ok
    }

    override val compositionProfile: LocalCompositionSdkProfileV1 =
        trainingSlot?.let { LocalTrainingSdkProfileV1(it) } ?: LocalMasterSdkProfileV1
    @Volatile private var masterTransfer: JcaSetupMasterAdapter? = null
    @Volatile private var lifecycleTransfer: JcaSetupLifecycleAdapter? = null
    @Volatile private var clientTransfer: JcaSetupClientAdapter<DesktopLocalBranchRuntime>? = null
    /** The ONE service journal storage whose custody the installed physical gate uses. */
    private var serviceStorage: DesktopClientJournalStorage? = null
    /** Service-local publication of the cohost gateway; presentation only, never authority. */
    public val localClient: LocalClientPublication = LocalClientPublication()
    private val backupGate = Any()
    private var backups: LocalSetupMasterBackups? = null
    /** Opened once on first use; a failed custody observation is not cached as success. */
    override val masterBackups: LocalSetupMasterBackups? get() = synchronized(backupGate) {
        backups ?: platform.masterBackups?.let { open -> runCatching(open).getOrNull() }?.also { backups = it }
    }
    override val clientArchivePruner: LocalClientArchivePruner = CompositeLocalClientArchivePruner {
        buildList {
            clientTransfer?.acquiredOrNull()?.activeClientArchivePruners()?.let(::addAll)
            platform.clientArchivePruner?.let { open -> runCatching(open).getOrNull() }?.let(::add)
        }
    }

    override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult = platform.openProvisioner(originalOnly)
    override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult = platform.openTarget(preparation)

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
                    retainHostOwner = { original ->
                        DesktopOriginalRpcHostOwner.retainExisting(
                            host = platform.factory.owner,
                            applicationScope = scope,
                            original = original,
                            lan = settings.lan,
                            advertise = settings.advertiseHost,
                            selfRegistrationHandler = selfRegistrationHandler,
                            identityStore = platform.identityStore,
                            isRemoteSignInAllowed = isRemoteSignInAllowed,
                            preferredListenPort = if (settings.lan.listenPort == 0) {
                                derivePreferredMasterLanPort(context.materialAtOpen.coordinates.scope)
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
        val publications = when (val read = context.readOriginalBusinessPublications()) {
            is LocalCompanyAuthorityResult.Value -> read.value
            is LocalCompanyAuthorityResult.Unavailable -> null
        }
        val signatures = publications?.let { NativeCompanyPublicationSignatureVerifier(it.trust) }
            ?: UnavailableCompanyPublicationSignatureVerifier
        val purchasingPolicyTrust = when (val read = context.readOriginalPurchasingPolicies()) {
            is LocalCompanyAuthorityResult.Value -> read.value.trust
            is LocalCompanyAuthorityResult.Unavailable -> null
        }
        // The service's own custody, observed once before activation; the cohost Client reuses it.
        // Missing/unavailable custody keeps physical recording (and the cohost Client) unavailable.
        val storage = try { platform.clientJournals?.invoke() } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        serviceStorage = storage
        val physical = storage?.let {
            DesktopOriginalPhysicalJournalExecutionGate.create(
                platform.factory.owner,
                it,
                retailImportSettlementWitnessOptIn = true,
                authoritativeArchiveReopenOptIn = true,
            )
        }
        val commerce = LocalBranchCommerceRegistry(
            signatures,
            LocalCatalogReturnPolicySource(signatures),
            UnavailableSalesRecordingCapacity,
            UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = physical ?: UnavailableRetailJournalParticipantsSource,
            purchasingPolicyTrust = purchasingPolicyTrust,
            nativePublications = publications,
        )
        return when (val native = platform.factory.fromOriginalContext(
            context,
            commerce.commands,
            commerce.reads,
            physical ?: UnavailablePhysicalRecordingExecutionGate,
            commerce.nativeOriginalImports,
            commerce.stockProjection,
            commerce.historyProducer,
        )) {
            is AndroidSelfOwnedMasterOpenResult.Opened -> { holder.capture(native.service); opened }
            is AndroidSelfOwnedMasterOpenResult.Unresolved -> {
                PosDiag.warn(
                    component = "desktop.setup.native",
                    event = "open_master_unresolved",
                    fields = mapOf("reason" to native.reason.name),
                )
                LocalSetupMasterOpenResult.Unresolved(native.reason)
            }
        }
    }

    override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
        platform.factory.attachOriginalReceipt(context)

    override suspend fun openInstalledLifecycle(context: SelfOwnedLocalSecurityContext): LocalSetupLifecycleOpenResult {
        check(lifecycleTransfer == null)
        val holder = JcaSetupLifecycleAdapter(
            isActiveSlot = { lifecycleTransfer === it },
            clearActiveSlot = { lifecycleTransfer = null },
        )
        val opened = LocalSetupLifecycleOpenResult.Opened(holder)
        lifecycleTransfer = holder // The factory may transfer custody before throwing; the holder stays retained.
        return when (val native = platform.factory.forOriginalInstallation(context)) {
            is AndroidSelfOwnedMasterOpenResult.Opened -> { holder.capture(native.service); opened }
            is AndroidSelfOwnedMasterOpenResult.Unresolved -> {
                PosDiag.warn(
                    component = "desktop.setup.native",
                    event = "open_lifecycle_unresolved",
                    fields = mapOf("reason" to native.reason.name),
                )
                LocalSetupLifecycleOpenResult.Unresolved(native.reason)
            }
        }
    }

    override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? {
        val actual = master as? JcaSetupMasterAdapter
        check(actual != null && masterTransfer === actual && actual.owner === this && clientTransfer == null)
        // The SAME storage the installed physical gate holds; otherwise the explicit custody owner.
        val storage = serviceStorage ?: platform.clientJournals?.invoke() ?: return null // Explicitly unavailable custody.
        val holder = JcaSetupClientAdapter<DesktopLocalBranchRuntime>(
            owner = this,
            isActiveSlot = { clientTransfer === it },
            clearActiveSlot = { clientTransfer = null },
        )
        clientTransfer = holder
        val resolvedCurrency = headCustody?.readBranchProfile()?.currencyCode
            ?.let { code -> com.ukkera.pos.types.Currency.entries.firstOrNull { it.name == code } }
            ?: com.ukkera.pos.types.Currency.EGP
        val acquired = DesktopLocalBranchRuntime.connectOriginal(
            platform.factory.owner,
            actual.value,
            action,
            storage,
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
            connection.value.belongsTo(platform.factory.owner)

    override fun publishClient(owner: Any, client: LocalSetupClient) {
        val actual = client as? JcaSetupClientAdapter<*>
        check(actual != null && actual.owner === this && clientTransfer === actual)
        val runtime = actual.value
        localClient.publish(owner, runtime.branchGateway, LocalClientRole.MASTER, runtime::isCurrent, runtime::denyNewWork)
    }

    override fun withdrawClient(owner: Any) { localClient.withdraw(owner) }
    override fun publishLanAuthentication(owner: Any, client: LocalSetupLanClient, authentication: LocalSetupLanAuthentication): Unit =
        error("The desktop Master service is never a LAN Client")
    override fun retainLanClient(target: LocalSetupFreshDeviceTarget, scope: CoroutineScope, originalPairingActionId: DomainId,
        settings: LocalSetupLanSettings): LocalSetupLanClient = error("The desktop Master service is never a LAN Client")

    override fun retainLanHost(master: LocalSetupMaster, scope: CoroutineScope, settings: LocalSetupLanSettings): LocalSetupLanHost =
        retainLanHost(master, scope, settings, null)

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
        val actual = master as? JcaSetupMasterAdapter
        check(actual != null && actual.owner === this && masterTransfer === actual)
        return actual.retainLanHost(scope, settings, selfRegistrationHandler, isRemoteSignInAllowed)
    }
}
