package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.gateway.peripherals.createIosPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
import com.ukkera.pos.catalog.store.CompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.LocalCatalogReturnPolicySource
import com.ukkera.pos.database.IosSelfOwnedMasterRoom
import com.ukkera.pos.database.LocalMasterEndpoint
import com.ukkera.pos.database.LocalMasterRetirement
import com.ukkera.pos.database.MasterClock
import com.ukkera.pos.database.MasterCommandHandler
import com.ukkera.pos.database.MasterReadHandler
import com.ukkera.pos.database.MasterRuntimeVerifier
import com.ukkera.pos.database.PhysicalRecordingExecutionGate
import com.ukkera.pos.database.StockCanonicalProjectionV2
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSLock

/**
 * Genuine iPhone/iPad co-hosted Master + Client composition (E3-032 / #252, #442).
 *
 * Binds one real owned [IosSelfOwnedMasterRoom] (current schema Room database), one shared
 * [LocalBranchCommerceRegistry], one Keychain-backed [IosKeychainSdkIdentityStore], one
 * Keychain+CryptoKit [IosEncryptedClientCredentialJournal], and actor-scoped
 * [IosEncryptedClientIntentJournal] instances into [LocalEndpointBranchGateway] and
 * [AppDependencies]. Never synthesizes accounts, sessions, grants, or placeholder services.
 *
 * Retirement ([close]) is serialized with [attachActorIntentJournal], stops endpoint ingress
 * ([LocalMasterEndpoint.stopAccepting]), awaits client gateway & Master worker quiescence
 * ([LocalEndpointBranchGateway.closeAndAwait] + [LocalMasterEndpoint.awaitQuiescence]) BEFORE
 * closing journals and [masterRoom], shares the exact outcome across concurrent [close] callers,
 * and retains unclosed children in an uncertain state until resolved (#442).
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
    private val lifecycleMutex: Mutex,
    private val stateLock: NSLock,
    private val activeGuard: () -> Boolean,
    private val markPhase: (RetirementPhase) -> Unit,
    private val readPhase: () -> RetirementPhase,
    private val readPhaseLocked: () -> RetirementPhase,
    public val compositionMode: LocalSetupCompositionMode,
    internal val isSimulatorFixture: Boolean,
    private val closeActorJournalStep: suspend (IosEncryptedClientIntentJournal) -> Unit = { it.close() },
    private val closeCredentialJournalStep: suspend (IosEncryptedClientCredentialJournal) -> Unit = { it.close() },
    private val closeMasterRoomStep: (IosSelfOwnedMasterRoom) -> Unit = { it.close() },
) {
    private enum class RetirementPhase { ACTIVE, RETIRING, RETIRED, UNCERTAIN }

    private var inFlightRetirement: CompletableDeferred<Result<Unit>>? = null
    private var gatewayClosed: Boolean = false
    private var endpointQuiesced: Boolean = false
    private var credentialJournalClosed: Boolean = false
    private var masterRoomClosed: Boolean = false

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
        peripherals = if (compositionMode == LocalSetupCompositionMode.LIVE) {
            createIosPeripheralHardwareGateway()
        } else {
            UnavailableLocalPeripheralHardware
        },
    )

    /**
     * Registers an already-enrolled or explicitly reopened actor intent journal for this device
     * and branch scope. Serialized under [lifecycleMutex] with [close] so late attachments cannot
     * race retirement; fails closed on mismatched owner or production/fixture boundary (#442, #462).
     */
    public suspend fun attachActorIntentJournal(journal: IosEncryptedClientIntentJournal) {
        check(journal.isSimulatorFixture == isSimulatorFixture) {
            "Refusing actor intent journal with mismatched production/fixture custody boundary"
        }
        require(journal.owner.scope == scope && journal.owner.deviceId == deviceId) {
            "Actor intent journal owner does not match iOS branch runtime"
        }
        lifecycleMutex.withLock {
            check(activeGuard()) { "iOS local Master runtime is retiring or closed (phase=${readPhase()})" }
            check(journal.owner.actorId !in actorJournals) {
                "Actor intent journal already attached for ${journal.owner.actorId.value}"
            }
            actorJournals[journal.owner.actorId] = journal
        }
    }

    /** Number of actor intent journals currently retained by this runtime (for lifecycle verification). */
    internal suspend fun retainedActorJournalCount(): Int = lifecycleMutex.withLock { actorJournals.size }

    /** Hash-chain-preserving >90-day client archive pruner across all retained actor journals (#730). */
    public fun asClientArchivePruner(): com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner =
        com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner { cutoff, minimumRetainedSegments ->
            val snapshot = lifecycleMutex.withLock {
                if (readPhase() != RetirementPhase.ACTIVE) {
                    return@LocalClientArchivePruner com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Unavailable
                }
                actorJournals.values.mapNotNull { it.clientArchivePrunerOrNull() }
            }
            com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner { snapshot }
                .pruneOlderThan(cutoff, minimumRetainedSegments)
        }

    /**
     * Retires client access, stops Master endpoint ingress, awaits worker quiescence, closes all
     * retained actor journals and the credential journal, and finally closes the owned Room database.
     *
     * Concurrent callers observe the exact same outcome. Any failure or cancellation retains
     * unclosed children and reports uncertainty on subsequent calls until resolved (#442).
     */
    public suspend fun close() {
        val waiter: CompletableDeferred<Result<Unit>>?
        val ownedDeferred: CompletableDeferred<Result<Unit>>?
        lifecycleMutex.withLock {
            when (readPhase()) {
                RetirementPhase.RETIRED -> return
                RetirementPhase.RETIRING -> {
                    waiter = checkNotNull(inFlightRetirement)
                    ownedDeferred = null
                }
                RetirementPhase.ACTIVE, RetirementPhase.UNCERTAIN -> {
                    val created = CompletableDeferred<Result<Unit>>()
                    stateLock.lock()
                    try {
                        markPhase(RetirementPhase.RETIRING)
                        connectionFlow.value = null
                    } finally {
                        stateLock.unlock()
                    }
                    inFlightRetirement = created
                    waiter = null
                    ownedDeferred = created
                }
            }
        }
        if (waiter != null) {
            waiter.await().getOrThrow()
            return
        }

        val deferred = checkNotNull(ownedDeferred)
        var firstError: Throwable? = null
        fun recordError(error: Throwable) {
            val existing = firstError
            if (existing == null) firstError = error
            else if (existing !== error) existing.addSuppressed(error)
        }

        try {
            // Stop Master endpoint ingress immediately (synchronous) before any suspension point.
            if (!endpointQuiesced) {
                try {
                    endpoint.stopAccepting()
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            if (!gatewayClosed) {
                try {
                    branchGateway.closeAndAwait()
                    gatewayClosed = true
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            // Drain all Master endpoint workers BEFORE closing journals or Room (#442).
            if (!endpointQuiesced) {
                try {
                    endpoint.awaitQuiescence()
                    endpointQuiesced = true
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            // Close each retained actor journal; remove from registry ONLY after its close confirms.
            val remainingActors = lifecycleMutex.withLock {
                actorJournals.entries.map { it.key to it.value }
            }
            for ((actorId, journal) in remainingActors) {
                try {
                    closeActorJournalStep(journal)
                    lifecycleMutex.withLock { actorJournals.remove(actorId) }
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            if (!credentialJournalClosed) {
                try {
                    closeCredentialJournalStep(credentialJournal)
                    credentialJournalClosed = true
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            // Never close Room unless endpoint workers have genuinely reached quiescence (#442).
            if (endpointQuiesced && !masterRoomClosed) {
                try {
                    closeMasterRoomStep(masterRoom)
                    masterRoomClosed = true
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }
        } catch (unexpected: Throwable) {
            recordError(unexpected)
            throw unexpected
        } finally {
            withContext(NonCancellable) {
                val finalError = firstError
                lifecycleMutex.withLock {
                    val fullyRetired = finalError == null &&
                        gatewayClosed &&
                        endpointQuiesced &&
                        credentialJournalClosed &&
                        masterRoomClosed &&
                        actorJournals.isEmpty()
                    stateLock.lock()
                    try {
                        markPhase(if (fullyRetired) RetirementPhase.RETIRED else RetirementPhase.UNCERTAIN)
                    } finally {
                        stateLock.unlock()
                    }
                    inFlightRetirement = null
                    val outcome = if (fullyRetired) {
                        Result.success(Unit)
                    } else {
                        Result.failure(
                            finalError ?: IllegalStateException("iOS local Master runtime retirement is unconfirmed"),
                        )
                    }
                    deferred.complete(outcome)
                }
            }
        }
        firstError?.let { throw it }
    }

    override fun toString(): String = "IosLocalMasterBranchRuntime([REDACTED])"

    public companion object {
        /**
         * Composes one genuine iPhone/iPad Master + co-hosted Client runtime from owned native
         * Room v10, Keychain storage/pepper keys, and encrypted client journals. Refuses any
         * simulator-fixture database or journal on the production entry point (#462).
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
            check(!credentialJournal.isSimulatorFixture) {
                "Refusing simulator-fixture iOS credential journal in production composition"
            }
            return composeInternal(
                scope = scope,
                serviceIncarnationId = serviceIncarnationId,
                masterRoom = masterRoom,
                sdkIdentity = sdkIdentity,
                credentialJournal = credentialJournal,
                signatures = signatures,
                labels = labels,
                localPeer = localPeer,
                purchasingPolicyTrust = purchasingPolicyTrust,
                nativePublications = nativePublications,
                compositionMode = compositionMode,
                dispatcher = dispatcher,
                isSimulatorFixture = false,
                endpointFactory = { handlers, readHandlers, stockProjection ->
                    // Production composeMasterEndpoint refuses any simulator-fixture Room inside :core:database (#462).
                    masterRoom.composeMasterEndpoint(
                        scope = scope,
                        authority = authority,
                        storageKey = storageKey,
                        storageKeyReference = storageKeyReference,
                        pepperKey = pepperKey,
                        pepperReference = pepperReference,
                        handlers = handlers,
                        readHandlers = readHandlers,
                        environment = environment,
                        peers = peers,
                        runtime = runtimeVerifier,
                        clock = clock,
                        retirement = retirement,
                        physicalRecordingGate = physicalRecordingGate,
                        stockProjection = stockProjection,
                        dispatcher = dispatcher,
                    )
                },
            )
        }

        /** Simulator-test-only composition helper; never part of production admission (#462). */
        internal fun composeForSimulatorFixture(
            scope: BranchScope,
            serviceIncarnationId: DomainId,
            masterRoom: IosSelfOwnedMasterRoom,
            sdkIdentity: IosKeychainSdkIdentityStore,
            credentialJournal: IosEncryptedClientCredentialJournal,
            signatures: CompanyPublicationSignatureVerifier,
            labels: LocalBranchDisplayLabels,
            localPeer: LocalAuthenticatedPeer,
            purchasingPolicyTrust: NativePurchasingPolicyTrust? = null,
            nativePublications: LocalCompanyBusinessPublications? = null,
            compositionMode: LocalSetupCompositionMode = LocalSetupCompositionMode.LIVE,
            dispatcher: CoroutineDispatcher = Dispatchers.IO,
            closeActorJournalStep: suspend (IosEncryptedClientIntentJournal) -> Unit = { it.close() },
            closeCredentialJournalStep: suspend (IosEncryptedClientCredentialJournal) -> Unit = { it.close() },
            closeMasterRoomStep: (IosSelfOwnedMasterRoom) -> Unit = { it.close() },
            endpointFactory: (
                handlers: List<MasterCommandHandler>,
                readHandlers: List<MasterReadHandler>,
                stockProjection: StockCanonicalProjectionV2?,
            ) -> LocalMasterEndpoint,
        ): IosLocalMasterBranchRuntime {
            check(credentialJournal.isSimulatorFixture) {
                "Simulator-fixture Master composition requires simulator-fixture journal"
            }
            return composeInternal(
                scope = scope,
                serviceIncarnationId = serviceIncarnationId,
                masterRoom = masterRoom,
                sdkIdentity = sdkIdentity,
                credentialJournal = credentialJournal,
                signatures = signatures,
                labels = labels,
                localPeer = localPeer,
                purchasingPolicyTrust = purchasingPolicyTrust,
                nativePublications = nativePublications,
                compositionMode = compositionMode,
                dispatcher = dispatcher,
                isSimulatorFixture = true,
                closeActorJournalStep = closeActorJournalStep,
                closeCredentialJournalStep = closeCredentialJournalStep,
                closeMasterRoomStep = closeMasterRoomStep,
                endpointFactory = endpointFactory,
            )
        }

        private fun composeInternal(
            scope: BranchScope,
            serviceIncarnationId: DomainId,
            masterRoom: IosSelfOwnedMasterRoom,
            sdkIdentity: IosKeychainSdkIdentityStore,
            credentialJournal: IosEncryptedClientCredentialJournal,
            signatures: CompanyPublicationSignatureVerifier,
            labels: LocalBranchDisplayLabels,
            localPeer: LocalAuthenticatedPeer,
            purchasingPolicyTrust: NativePurchasingPolicyTrust?,
            nativePublications: LocalCompanyBusinessPublications?,
            compositionMode: LocalSetupCompositionMode,
            dispatcher: CoroutineDispatcher,
            isSimulatorFixture: Boolean,
            closeActorJournalStep: suspend (IosEncryptedClientIntentJournal) -> Unit = { it.close() },
            closeCredentialJournalStep: suspend (IosEncryptedClientCredentialJournal) -> Unit = { it.close() },
            closeMasterRoomStep: (IosSelfOwnedMasterRoom) -> Unit = { it.close() },
            endpointFactory: (
                handlers: List<MasterCommandHandler>,
                readHandlers: List<MasterReadHandler>,
                stockProjection: StockCanonicalProjectionV2?,
            ) -> LocalMasterEndpoint,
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
            val endpoint = endpointFactory(registry.commands, registry.reads, registry.stockProjection)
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
            val lifecycleMutex = Mutex()
            val stateLock = NSLock()
            var phase = RetirementPhase.ACTIVE
            fun readPhase(): RetirementPhase {
                stateLock.lock()
                return try { phase } finally { stateLock.unlock() }
            }
            val intentSource = LocalClientIntentJournalSource { owner ->
                if (owner.scope != scope || owner.deviceId != localPeer.deviceId) null
                else lifecycleMutex.withLock {
                    if (readPhase() != RetirementPhase.ACTIVE) null else actorJournals[owner.actorId]
                }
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
                lifecycleMutex = lifecycleMutex,
                stateLock = stateLock,
                activeGuard = { readPhase() == RetirementPhase.ACTIVE },
                markPhase = { next -> phase = next },
                readPhase = { readPhase() },
                readPhaseLocked = { phase },
                compositionMode = compositionMode,
                isSimulatorFixture = isSimulatorFixture,
                closeActorJournalStep = closeActorJournalStep,
                closeCredentialJournalStep = closeCredentialJournalStep,
                closeMasterRoomStep = closeMasterRoomStep,
            )
        }
    }
}

/**
 * Genuine iPhone/iPad Client-only LAN composition (E3-033 / #253, #442).
 *
 * Keeps Client-only installations completely separated from Master database/service custody:
 * holds ONLY the device's [IosSelfOwnedOriginalNamespace] (for encrypted client journals),
 * [IosKeychainSdkIdentityStore] (P2pKit peer identity in iOS Data Protection Keychain),
 * [IosEncryptedClientCredentialJournal], and actor-scoped [IosEncryptedClientIntentJournal]
 * instances, wired to a live [StateFlow] of authenticated Master connections.
 * Never opens a Master Room database or grants local authority.
 *
 * Serializes [attachActorIntentJournal], [updateConnection], and [close], shares concurrent
 * [close] outcomes, and retains ownership of unclosed children on failed/cancelled retirement
 * until resolved (#442).
 */
public class IosLocalClientBranchRuntime private constructor(
    public val scope: BranchScope,
    public val deviceId: DomainId,
    private val ownedClientNamespace: IosSelfOwnedOriginalNamespace?,
    private val closeClientNamespace: () -> Unit,
    public val sdkIdentity: IosKeychainSdkIdentityStore,
    public val credentialJournal: IosEncryptedClientCredentialJournal,
    private val connectionFlow: MutableStateFlow<LocalMasterClientConnection?>,
    public val branchGateway: LocalEndpointBranchGateway,
    private val actorJournals: MutableMap<DomainId, IosEncryptedClientIntentJournal>,
    private val lifecycleMutex: Mutex,
    private val stateLock: NSLock,
    private val activeGuard: () -> Boolean,
    private val markPhase: (RetirementPhase) -> Unit,
    private val readPhase: () -> RetirementPhase,
    private val readPhaseLocked: () -> RetirementPhase,
    public val compositionMode: LocalSetupCompositionMode,
    internal val isSimulatorFixture: Boolean,
    private val closeActorJournalStep: suspend (IosEncryptedClientIntentJournal) -> Unit = { it.close() },
    private val closeCredentialJournalStep: suspend (IosEncryptedClientCredentialJournal) -> Unit = { it.close() },
) {
    private enum class RetirementPhase { ACTIVE, RETIRING, RETIRED, UNCERTAIN }

    private var inFlightRetirement: CompletableDeferred<Result<Unit>>? = null
    private var gatewayClosed: Boolean = false
    private var credentialJournalClosed: Boolean = false
    private var namespaceClosed: Boolean = false

    /** Production OS-verified namespace owned by this Client runtime; fails closed for simulator fixtures. */
    public val clientNamespace: IosSelfOwnedOriginalNamespace
        get() = checkNotNull(ownedClientNamespace) {
            "Simulator-fixture iOS Client runtime does not own a production IosSelfOwnedOriginalNamespace"
        }

    /** Publishes or withdraws the currently authenticated LAN Master connection. */
    public fun updateConnection(connection: LocalMasterClientConnection?) {
        if (connection != null) {
            require(connection.identity.scope == scope && connection.identity.deviceId == deviceId) {
                "Remote Master connection does not match iOS Client device identity"
            }
        }
        stateLock.lock()
        try {
            val currentPhase = readPhaseLocked()
            check(currentPhase == RetirementPhase.ACTIVE) {
                "iOS Client runtime is retiring or closed (phase=$currentPhase)"
            }
            connectionFlow.value = connection
        } finally {
            stateLock.unlock()
        }
    }

    /**
     * Registers an already-enrolled or explicitly reopened actor intent journal for this Client.
     * Serialized under [lifecycleMutex] with [close]; fails closed on mismatched owner or
     * production/fixture boundary (#442, #462).
     */
    public suspend fun attachActorIntentJournal(journal: IosEncryptedClientIntentJournal) {
        check(journal.isSimulatorFixture == isSimulatorFixture) {
            "Refusing actor intent journal with mismatched production/fixture custody boundary"
        }
        require(journal.owner.scope == scope && journal.owner.deviceId == deviceId) {
            "Actor intent journal owner does not match iOS Client runtime"
        }
        lifecycleMutex.withLock {
            check(activeGuard()) { "iOS Client runtime is retiring or closed (phase=${readPhase()})" }
            check(journal.owner.actorId !in actorJournals) {
                "Actor intent journal already attached for ${journal.owner.actorId.value}"
            }
            actorJournals[journal.owner.actorId] = journal
        }
    }

    /** Number of actor intent journals currently retained by this runtime (for lifecycle verification). */
    internal suspend fun retainedActorJournalCount(): Int = lifecycleMutex.withLock { actorJournals.size }

    /** Hash-chain-preserving >90-day client archive pruner across all retained actor journals (#730). */
    public fun asClientArchivePruner(): com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner =
        com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner { cutoff, minimumRetainedSegments ->
            val snapshot = lifecycleMutex.withLock {
                if (readPhase() != RetirementPhase.ACTIVE) {
                    return@LocalClientArchivePruner com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Unavailable
                }
                actorJournals.values.mapNotNull { it.clientArchivePrunerOrNull() }
            }
            com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner { snapshot }
                .pruneOlderThan(cutoff, minimumRetainedSegments)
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
        peripherals = if (compositionMode == LocalSetupCompositionMode.LIVE) {
            createIosPeripheralHardwareGateway()
        } else {
            UnavailableLocalPeripheralHardware
        },
    )

    /**
     * Withdraws the remote Master connection, drains client gateway work, closes retained actor
     * and credential journals, and closes the private namespace. Concurrent callers observe the
     * exact same outcome; failed/cancelled cleanup retains ownership until resolved (#442).
     */
    public suspend fun close() {
        val waiter: CompletableDeferred<Result<Unit>>?
        val ownedDeferred: CompletableDeferred<Result<Unit>>?
        lifecycleMutex.withLock {
            when (readPhase()) {
                RetirementPhase.RETIRED -> return
                RetirementPhase.RETIRING -> {
                    waiter = checkNotNull(inFlightRetirement)
                    ownedDeferred = null
                }
                RetirementPhase.ACTIVE, RetirementPhase.UNCERTAIN -> {
                    val created = CompletableDeferred<Result<Unit>>()
                    stateLock.lock()
                    try {
                        markPhase(RetirementPhase.RETIRING)
                        connectionFlow.value = null
                    } finally {
                        stateLock.unlock()
                    }
                    inFlightRetirement = created
                    waiter = null
                    ownedDeferred = created
                }
            }
        }
        if (waiter != null) {
            waiter.await().getOrThrow()
            return
        }

        val deferred = checkNotNull(ownedDeferred)
        var firstError: Throwable? = null
        fun recordError(error: Throwable) {
            val existing = firstError
            if (existing == null) firstError = error
            else if (existing !== error) existing.addSuppressed(error)
        }

        try {
            if (!gatewayClosed) {
                try {
                    branchGateway.closeAndAwait()
                    gatewayClosed = true
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            val remainingActors = lifecycleMutex.withLock {
                actorJournals.entries.map { it.key to it.value }
            }
            for ((actorId, journal) in remainingActors) {
                try {
                    closeActorJournalStep(journal)
                    lifecycleMutex.withLock { actorJournals.remove(actorId) }
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            if (!credentialJournalClosed) {
                try {
                    closeCredentialJournalStep(credentialJournal)
                    credentialJournalClosed = true
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }

            if (!namespaceClosed) {
                try {
                    closeClientNamespace()
                    namespaceClosed = true
                } catch (cancelled: CancellationException) {
                    recordError(cancelled)
                    throw cancelled
                } catch (t: Throwable) {
                    recordError(t)
                }
            }
        } catch (unexpected: Throwable) {
            recordError(unexpected)
            throw unexpected
        } finally {
            withContext(NonCancellable) {
                val finalError = firstError
                lifecycleMutex.withLock {
                    val fullyRetired = finalError == null &&
                        gatewayClosed &&
                        credentialJournalClosed &&
                        namespaceClosed &&
                        actorJournals.isEmpty()
                    stateLock.lock()
                    try {
                        markPhase(if (fullyRetired) RetirementPhase.RETIRED else RetirementPhase.UNCERTAIN)
                    } finally {
                        stateLock.unlock()
                    }
                    inFlightRetirement = null
                    val outcome = if (fullyRetired) {
                        Result.success(Unit)
                    } else {
                        Result.failure(
                            finalError ?: IllegalStateException("iOS Client runtime retirement is unconfirmed"),
                        )
                    }
                    deferred.complete(outcome)
                }
            }
        }
        firstError?.let { throw it }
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
            check(!credentialJournal.isSimulatorFixture) {
                "Refusing simulator-fixture iOS credential journal in production Client composition"
            }
            clientNamespace.assertContinuity()
            return composeInternal(
                scope = scope,
                deviceId = deviceId,
                ownedClientNamespace = clientNamespace,
                closeClientNamespace = clientNamespace::close,
                sdkIdentity = sdkIdentity,
                credentialJournal = credentialJournal,
                initialConnection = initialConnection,
                compositionMode = compositionMode,
                dispatcher = dispatcher,
                isSimulatorFixture = false,
            )
        }

        /** Simulator-test-only Client composition helper; never part of production admission (#462). */
        internal fun composeForSimulatorFixture(
            scope: BranchScope,
            deviceId: DomainId,
            assertNamespaceContinuity: () -> Unit,
            closeClientNamespace: () -> Unit,
            sdkIdentity: IosKeychainSdkIdentityStore,
            credentialJournal: IosEncryptedClientCredentialJournal,
            initialConnection: LocalMasterClientConnection? = null,
            compositionMode: LocalSetupCompositionMode = LocalSetupCompositionMode.LIVE,
            dispatcher: CoroutineDispatcher = Dispatchers.IO,
            closeActorJournalStep: suspend (IosEncryptedClientIntentJournal) -> Unit = { it.close() },
            closeCredentialJournalStep: suspend (IosEncryptedClientCredentialJournal) -> Unit = { it.close() },
        ): IosLocalClientBranchRuntime {
            check(credentialJournal.isSimulatorFixture) {
                "Simulator-fixture Client composition requires a simulator-fixture credential journal"
            }
            assertNamespaceContinuity()
            return composeInternal(
                scope = scope,
                deviceId = deviceId,
                ownedClientNamespace = null,
                closeClientNamespace = closeClientNamespace,
                sdkIdentity = sdkIdentity,
                credentialJournal = credentialJournal,
                initialConnection = initialConnection,
                compositionMode = compositionMode,
                dispatcher = dispatcher,
                isSimulatorFixture = true,
                closeActorJournalStep = closeActorJournalStep,
                closeCredentialJournalStep = closeCredentialJournalStep,
            )
        }

        private fun composeInternal(
            scope: BranchScope,
            deviceId: DomainId,
            ownedClientNamespace: IosSelfOwnedOriginalNamespace?,
            closeClientNamespace: () -> Unit,
            sdkIdentity: IosKeychainSdkIdentityStore,
            credentialJournal: IosEncryptedClientCredentialJournal,
            initialConnection: LocalMasterClientConnection?,
            compositionMode: LocalSetupCompositionMode,
            dispatcher: CoroutineDispatcher,
            isSimulatorFixture: Boolean,
            closeActorJournalStep: suspend (IosEncryptedClientIntentJournal) -> Unit = { it.close() },
            closeCredentialJournalStep: suspend (IosEncryptedClientCredentialJournal) -> Unit = { it.close() },
        ): IosLocalClientBranchRuntime {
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
            val lifecycleMutex = Mutex()
            val stateLock = NSLock()
            var phase = RetirementPhase.ACTIVE
            fun readPhase(): RetirementPhase {
                stateLock.lock()
                return try { phase } finally { stateLock.unlock() }
            }
            val intentSource = LocalClientIntentJournalSource { owner ->
                if (owner.scope != scope || owner.deviceId != deviceId) null
                else lifecycleMutex.withLock {
                    if (readPhase() != RetirementPhase.ACTIVE) null else actorJournals[owner.actorId]
                }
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
                ownedClientNamespace = ownedClientNamespace,
                closeClientNamespace = closeClientNamespace,
                sdkIdentity = sdkIdentity,
                credentialJournal = credentialJournal,
                connectionFlow = connectionFlow,
                branchGateway = branchGateway,
                actorJournals = actorJournals,
                lifecycleMutex = lifecycleMutex,
                stateLock = stateLock,
                activeGuard = { readPhase() == RetirementPhase.ACTIVE },
                markPhase = { next -> phase = next },
                readPhase = { readPhase() },
                readPhaseLocked = { phase },
                compositionMode = compositionMode,
                isSimulatorFixture = isSimulatorFixture,
                closeActorJournalStep = closeActorJournalStep,
                closeCredentialJournalStep = closeCredentialJournalStep,
            )
        }
    }
}
