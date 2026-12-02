package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.catalog.store.CompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.LocalCatalogReturnPolicySource
import com.ukkera.pos.database.IosSelfOwnedMasterRoom
import com.ukkera.pos.database.LocalMasterEndpoint
import com.ukkera.pos.database.LocalMasterRetirement
import com.ukkera.pos.database.MasterClock
import com.ukkera.pos.database.MasterRuntimeVerifier
import com.ukkera.pos.database.PhysicalRecordingExecutionGate
import com.ukkera.pos.database.UnavailablePhysicalRecordingExecutionGate
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosKeychainSdkIdentityStore
import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalAuthenticatedPeerSource
import com.ukkera.pos.security.LocalAuthenticationEnvironment
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.NativePurchasingPolicyTrust
import com.ukkera.pos.security.ProtectedPepperReference
import com.ukkera.pos.security.ProtectedStorageKeyReference
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Genuine iPhone/iPad co-hosted Master + Client composition (E3-032 / #252).
 *
 * Binds one real owned [IosSelfOwnedMasterRoom] (current schema v10 Room database), one shared
 * [LocalBranchCommerceRegistry], one Keychain-backed [IosKeychainSdkIdentityStore], one
 * Keychain+CryptoKit [IosEncryptedClientCredentialJournal], and actor-scoped
 * [IosEncryptedClientIntentJournal] instances into [LocalEndpointBranchGateway] and
 * [AppDependencies]. Never synthesizes accounts, sessions, grants, or placeholder services.
 */
public class IosLocalMasterBranchRuntime private constructor(
    public val scope: BranchScope,
    public val deviceId: DomainId,
    public val masterRoom: IosSelfOwnedMasterRoom,
    public val endpoint: LocalMasterEndpoint,
    public val sdkIdentity: IosKeychainSdkIdentityStore,
    public val credentialJournal: IosEncryptedClientCredentialJournal,
    private val connectionFlow: MutableStateFlow<LocalMasterClientConnection?>,
    public val branchGateway: LocalEndpointBranchGateway,
    private val actorJournals: MutableMap<DomainId, IosEncryptedClientIntentJournal>,
    private val actorJournalsMutex: Mutex,
    public val compositionMode: LocalSetupCompositionMode,
) {
    private var closed: Boolean = false

    /**
     * Composes real [AppDependencies] for [com.ukkera.pos.app.IosAppHost]. Platform file
     * adapters are preserved or bound by [com.ukkera.pos.app.IosAppHost] on the main thread;
     * central services remain disabled until separate explicit owner authorization.
     */
    public fun appDependencies(
        liveBranchHostingQualified: Boolean = false,
        physicalPeripheralsQualified: Boolean = false,
    ): AppDependencies = AppDependencies(
        branchGateway = branchGateway,
        platform = PlatformCapabilities(
            family = PlatformFamily.IOS,
            liveBranchHostingQualified = liveBranchHostingQualified,
            physicalPeripheralsQualified = physicalPeripheralsQualified,
        ),
        centralServicesEnabled = false,
        compositionMode = compositionMode,
    )

    /**
     * Registers an already-enrolled or explicitly reopened actor intent journal for this device
     * and branch scope. Fails closed if the journal owner does not match this runtime.
     */
    public suspend fun attachActorIntentJournal(journal: IosEncryptedClientIntentJournal) {
        check(!closed) { "iOS local Master runtime is closed" }
        require(journal.owner.scope == scope && journal.owner.deviceId == deviceId) {
            "Actor intent journal owner does not match iOS branch runtime"
        }
        actorJournalsMutex.withLock {
            check(journal.owner.actorId !in actorJournals) {
                "Actor intent journal already attached for ${journal.owner.actorId.value}"
            }
            actorJournals[journal.owner.actorId] = journal
        }
    }

    /**
     * Retires client access, closes all attached actor journals and the credential journal,
     * withdraws the active Master connection, and closes the owned Room v10 database.
     */
    public suspend fun close() {
        if (closed) return
        closed = true
        connectionFlow.value = null
        var firstError: Throwable? = null
        fun step(block: () -> Unit) {
            try { block() } catch (t: Throwable) {
                if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
            }
        }
        try { branchGateway.close() } catch (t: Throwable) {
            if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
        }
        val journals = actorJournalsMutex.withLock {
            actorJournals.values.toList().also { actorJournals.clear() }
        }
        for (journal in journals) {
            try { journal.close() } catch (t: Throwable) {
                if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
            }
        }
        try { credentialJournal.close() } catch (t: Throwable) {
            if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
        }
        step { masterRoom.close() }
        if (firstError != null) throw firstError!!
    }

    override fun toString(): String = "IosLocalMasterBranchRuntime([REDACTED])"

    public companion object {
        /**
         * Composes one genuine iPhone/iPad Master + co-hosted Client runtime from owned native
         * Room v10, Keychain storage/pepper keys, and encrypted client journals.
         */
        public fun compose(
            scope: BranchScope,
            authority: AuthorityIdentity,
            serviceIncarnationId: DomainId,
            masterRoom: IosSelfOwnedMasterRoom,
            storageKey: IosSelfOwnedStorageKey,
            storageKeyReference: ProtectedStorageKeyReference,
            pepperKey: IosSelfOwnedStorageKey,
            pepperReference: ProtectedPepperReference,
            sdkIdentity: IosKeychainSdkIdentityStore,
            credentialJournal: IosEncryptedClientCredentialJournal,
            signatures: CompanyPublicationSignatureVerifier,
            labels: LocalBranchDisplayLabels,
            localPeer: LocalAuthenticatedPeer,
            peers: LocalAuthenticatedPeerSource,
            environment: LocalAuthenticationEnvironment,
            runtimeVerifier: MasterRuntimeVerifier,
            clock: MasterClock,
            retirement: LocalMasterRetirement,
            purchasingPolicyTrust: NativePurchasingPolicyTrust? = null,
            nativePublications: LocalCompanyBusinessPublications? = null,
            physicalRecordingGate: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
            compositionMode: LocalSetupCompositionMode = LocalSetupCompositionMode.LIVE,
            dispatcher: CoroutineDispatcher = Dispatchers.IO,
        ): IosLocalMasterBranchRuntime {
            masterRoom.assertActive()
            require(labels.scope == scope && localPeer.scope == scope &&
                credentialJournal.owner.scope == scope && credentialJournal.owner.deviceId == localPeer.deviceId) {
                "iOS Master composition scope/device mismatch"
            }
            val registry = LocalBranchCommerceRegistry(
                signatures = signatures,
                returnPolicy = LocalCatalogReturnPolicySource(signatures),
                recordingCapacity = UnavailableSalesRecordingCapacity,
                physicalRecordingCapacity = UnavailableSalesPhysicalRecordingCapacityV2,
                purchasingPolicyTrust = purchasingPolicyTrust,
                nativePublications = nativePublications,
            )
            val endpoint = masterRoom.composeMasterEndpoint(
                scope = scope,
                authority = authority,
                storageKey = storageKey,
                storageKeyReference = storageKeyReference,
                pepperKey = pepperKey,
                pepperReference = pepperReference,
                handlers = registry.commands,
                readHandlers = registry.reads,
                environment = environment,
                peers = peers,
                runtime = runtimeVerifier,
                clock = clock,
                retirement = retirement,
                physicalRecordingGate = physicalRecordingGate,
                stockProjection = registry.stockProjection,
                dispatcher = dispatcher,
            )
            val installed = LocalWorkflowInstallation(
                commands = registry.commands.map { it.key }.toSet(),
                reads = registry.reads.map { it.key }.toSet(),
            )
            val connection = LocalMasterClientConnection(
                endpoint = endpoint,
                peer = localPeer,
                serviceIncarnationId = serviceIncarnationId,
                installed = installed,
                labels = labels,
                retailPhysicalBinding = null,
                administrationClient = endpoint,
                companyPublications = nativePublications,
                currentLifetime = { runCatching { masterRoom.assertActive(); true }.getOrDefault(false) },
            )
            val connectionFlow = MutableStateFlow<LocalMasterClientConnection?>(connection)
            val actorJournals = mutableMapOf<DomainId, IosEncryptedClientIntentJournal>()
            val actorJournalsMutex = Mutex()
            val intentSource = LocalClientIntentJournalSource { owner ->
                if (owner.scope != scope || owner.deviceId != localPeer.deviceId) null
                else actorJournalsMutex.withLock { actorJournals[owner.actorId] }
            }
            val branchGateway = LocalEndpointBranchGateway(
                connections = connectionFlow.asStateFlow(),
                credentials = credentialJournal,
                intents = intentSource,
                dispatcher = dispatcher,
            )
            return IosLocalMasterBranchRuntime(
                scope = scope,
                deviceId = localPeer.deviceId,
                masterRoom = masterRoom,
                endpoint = endpoint,
                sdkIdentity = sdkIdentity,
                credentialJournal = credentialJournal,
                connectionFlow = connectionFlow,
                branchGateway = branchGateway,
                actorJournals = actorJournals,
                actorJournalsMutex = actorJournalsMutex,
                compositionMode = compositionMode,
            )
        }
    }
}

/**
 * Genuine iPhone/iPad Client-only LAN composition (E3-033 / #253).
 *
 * Keeps Client-only installations completely separated from Master database/service custody:
 * holds ONLY the device's [IosSelfOwnedOriginalNamespace] (for encrypted client journals),
 * [IosKeychainSdkIdentityStore] (P2pKit peer identity in iOS Data Protection Keychain),
 * [IosEncryptedClientCredentialJournal], and actor-scoped [IosEncryptedClientIntentJournal]
 * instances, wired to a live [StateFlow] of authenticated Master connections.
 * Never opens a Master Room database or grants local authority.
 */
public class IosLocalClientBranchRuntime private constructor(
    public val scope: BranchScope,
    public val deviceId: DomainId,
    public val clientNamespace: IosSelfOwnedOriginalNamespace,
    public val sdkIdentity: IosKeychainSdkIdentityStore,
    public val credentialJournal: IosEncryptedClientCredentialJournal,
    private val connectionFlow: MutableStateFlow<LocalMasterClientConnection?>,
    public val branchGateway: LocalEndpointBranchGateway,
    private val actorJournals: MutableMap<DomainId, IosEncryptedClientIntentJournal>,
    private val actorJournalsMutex: Mutex,
    public val compositionMode: LocalSetupCompositionMode,
) {
    private var closed: Boolean = false

    /** Publishes or withdraws the currently authenticated LAN Master connection. */
    public fun updateConnection(connection: LocalMasterClientConnection?) {
        check(!closed) { "iOS Client runtime is closed" }
        if (connection != null) {
            require(connection.identity.scope == scope && connection.identity.deviceId == deviceId) {
                "Remote Master connection does not match iOS Client device identity"
            }
        }
        connectionFlow.value = connection
    }

    /** Registers an already-enrolled or explicitly reopened actor intent journal for this Client. */
    public suspend fun attachActorIntentJournal(journal: IosEncryptedClientIntentJournal) {
        check(!closed) { "iOS Client runtime is closed" }
        require(journal.owner.scope == scope && journal.owner.deviceId == deviceId) {
            "Actor intent journal owner does not match iOS Client runtime"
        }
        actorJournalsMutex.withLock {
            check(journal.owner.actorId !in actorJournals) {
                "Actor intent journal already attached for ${journal.owner.actorId.value}"
            }
            actorJournals[journal.owner.actorId] = journal
        }
    }

    /**
     * Composes real Client-only [AppDependencies] for [com.ukkera.pos.app.IosAppHost] with
     * `liveBranchHostingQualified = false` and `centralServicesEnabled = false`.
     */
    public fun appDependencies(physicalPeripheralsQualified: Boolean = false): AppDependencies = AppDependencies(
        branchGateway = branchGateway,
        platform = PlatformCapabilities(
            family = PlatformFamily.IOS,
            liveBranchHostingQualified = false,
            physicalPeripheralsQualified = physicalPeripheralsQualified,
        ),
        centralServicesEnabled = false,
        compositionMode = compositionMode,
    )

    /** Withdraws the remote Master connection and closes client journals and private namespace. */
    public suspend fun close() {
        if (closed) return
        closed = true
        connectionFlow.value = null
        var firstError: Throwable? = null
        try { branchGateway.close() } catch (t: Throwable) {
            if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
        }
        val journals = actorJournalsMutex.withLock {
            actorJournals.values.toList().also { actorJournals.clear() }
        }
        for (journal in journals) {
            try { journal.close() } catch (t: Throwable) {
                if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
            }
        }
        try { credentialJournal.close() } catch (t: Throwable) {
            if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
        }
        try { clientNamespace.close() } catch (t: Throwable) {
            if (firstError == null) firstError = t else firstError!!.addSuppressed(t)
        }
        if (firstError != null) throw firstError!!
    }

    override fun toString(): String = "IosLocalClientBranchRuntime([REDACTED])"

    public companion object {
        /** Composes one genuine Client-only iPhone/iPad runtime with zero Master Room custody. */
        public fun compose(
            scope: BranchScope,
            deviceId: DomainId,
            clientNamespace: IosSelfOwnedOriginalNamespace,
            sdkIdentity: IosKeychainSdkIdentityStore,
            credentialJournal: IosEncryptedClientCredentialJournal,
            initialConnection: LocalMasterClientConnection? = null,
            compositionMode: LocalSetupCompositionMode = LocalSetupCompositionMode.LIVE,
            dispatcher: CoroutineDispatcher = Dispatchers.IO,
        ): IosLocalClientBranchRuntime {
            clientNamespace.assertContinuity()
            require(credentialJournal.owner.scope == scope && credentialJournal.owner.deviceId == deviceId) {
                "iOS Client credential journal owner mismatch"
            }
            if (initialConnection != null) {
                require(initialConnection.identity.scope == scope && initialConnection.identity.deviceId == deviceId) {
                    "Initial Master connection does not match iOS Client device identity"
                }
            }
            val connectionFlow = MutableStateFlow(initialConnection)
            val actorJournals = mutableMapOf<DomainId, IosEncryptedClientIntentJournal>()
            val actorJournalsMutex = Mutex()
            val intentSource = LocalClientIntentJournalSource { owner ->
                if (owner.scope != scope || owner.deviceId != deviceId) null
                else actorJournalsMutex.withLock { actorJournals[owner.actorId] }
            }
            val branchGateway = LocalEndpointBranchGateway(
                connections = connectionFlow.asStateFlow(),
                credentials = credentialJournal,
                intents = intentSource,
                dispatcher = dispatcher,
            )
            return IosLocalClientBranchRuntime(
                scope = scope,
                deviceId = deviceId,
                clientNamespace = clientNamespace,
                sdkIdentity = sdkIdentity,
                credentialJournal = credentialJournal,
                connectionFlow = connectionFlow,
                branchGateway = branchGateway,
                actorJournals = actorJournals,
                actorJournalsMutex = actorJournalsMutex,
                compositionMode = compositionMode,
            )
        }
    }
}
