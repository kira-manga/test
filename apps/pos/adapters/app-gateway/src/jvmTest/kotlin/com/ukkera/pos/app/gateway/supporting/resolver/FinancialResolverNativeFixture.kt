package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.database.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.SignInResult
import java.nio.file.Path

import com.ukkera.pos.catalog.store.CompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.LocalCatalogReturnPolicySource
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.LocalPurchasingReceivingAuthority
import com.ukkera.pos.catalog.store.LocalStockRelationalAuthority
import com.ukkera.pos.catalog.store.LocalSupplierReturnCompositeVerifier
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.inventory.CollectionBinding
import com.ukkera.pos.inventory.CollectionExposure
import com.ukkera.pos.inventory.store.LocalStockAllocationRequest
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockHandlers
import com.ukkera.pos.inventory.store.LocalStockHistoryProducer
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.inventory.store.LocalStockRelationalCompositeVerifier
import com.ukkera.pos.inventory.store.LocalStockRelationalInspection
import com.ukkera.pos.inventory.store.LocalStockRelationalProfileV2
import com.ukkera.pos.inventory.store.LocalStockRelationalSerialAuthority
import com.ukkera.pos.inventory.store.LocalStockRelationalServices
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.inventory.store.LocalStockReservationDemand
import com.ukkera.pos.inventory.store.LocalStockSerialRegistration
import com.ukkera.pos.inventory.store.LocalStockStoreProfile
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored, NOT independent. Production provisioner/head approval/Room/current policy and
 * actual cohost native journal composition; derived from the existing native LAN supporting
 * fixture. Two distinct genuinely enrolled actors, explicit scoped supervisor ANY_OWNER grants.
 * Linux software OS support only; not a TCP/distributed Client-root or platform qualification.
 * Bound to blueprint section5.3 and frozen LAN-A07/D04/D06; no original expectations changed.
 */
internal class FinancialResolverNativeFixture(private val supportingReads: List<MasterReadHandler> = emptyList(),
    private val extraOwnerActions: Set<SecurityAction> = emptySet(),
    private val extraOwnerGrants: (BranchScope, DomainId) -> List<PermissionGrant> = { _, _ -> emptyList() },
    private val extraSupervisorActions: Set<SecurityAction> = emptySet(),
    private val extraSupervisorGrants: (BranchScope, DomainId) -> List<PermissionGrant> = { _, _ -> emptyList() },
    private val supportingReadFactory: (LocalBranchCommerceRegistry) -> List<MasterReadHandler> = { emptyList() },
    private val denyOwnerResultRecovery: Boolean = false,
    private val ownerReportExport: Boolean = false,
) {
    val base = Files.createTempDirectory(Path.of(System.getProperty("user.home")), ".financial-resolver-native-test-",
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    private val os = LinuxTestOs(base, N.binding(N.macIdentity)) { System.err.println("Desktop native fixture $it") }
    private val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
    private val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
    private var service: AndroidSelfOwnedMasterService? = null
    private var customComposed: RoomSelfOwnedMasterComposition? = null
    private var customOwner: RoomRuntimeHistoryOwner? = null
    private var runtime: DesktopLocalBranchRuntime? = null
    private var enrolled = false
    private val supervisor = DomainId.random()
    private var supervisorRequest: DomainId? = null
    private var supervisorAction: DomainId? = null
    private val extraSupervisorTokens = mutableListOf<LocalSessionTokens>()
    private lateinit var tokens: LocalSessionTokens
    private lateinit var client: LocalMasterClient
    private var connection: DomainId? = null
    lateinit var coordinates: SelfOwnedAllocationCoordinatesV1
        private set
    val scope: BranchScope get() = coordinates.scope
    val actor: DomainId get() = coordinates.firstActorId
    val supervisorActor: DomainId get() = supervisor
    val credentials: LocalGatewayCredentials get() = LocalGatewayCredentials(checkNotNull(connection), tokens.access)

    private fun <T> provisioner(block: (SelfOwnedDesktopProvisionerV2) -> T): T {
        val platform = DesktopSelfOwnedOriginalPlatform(os)
        val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
        try {
            val environment = platform.captureEnvironment(work, profile, preparation = true)
            val registry = platform.provisionerRegistry(environment, work)
            registry.openNative()
            try {
                return block(SelfOwnedDesktopProvisionerV2(environment, registry as SelfOwnedProvisionerRegistryStoreV2,
                    platform.provisionerKeys(environment, registry, work), work))
            } finally { registry.closeNative() }
        } finally { runBlocking { withTimeout(30_000L) { work.requestClose { }.await() } } }
    }

    lateinit var publications: LocalCompanyBusinessPublications
        private set
    lateinit var purchasingPolicies: LocalCompanyPurchasingPolicies
        private set

    suspend fun install(
        signatures: CompanyPublicationSignatureVerifier? = null,
        overrideCommands: ((LocalBranchCommerceRegistry) -> List<MasterCommandHandler>)? = null,
    ) {
        val founding = LocalCompanyFoundingFactsV1(SelfOwnedCompanyFactsV1("Synthetic Deposits", "Synthetic Person",
            "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED), "Synthetic Head", "head.one",
            LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE, LocalCompanyHeadPurposeV1.entries.toSet())
        val company = provisioner { p -> p.completeNewCompanyAndHead(p.prepareNewCompanyAndHead(founding),
            "synthetic-installer-pass".toCharArray(), "synthetic-head-pass-2026".toCharArray()) }
        provisioner { p -> p.issueOriginalPreparation(p.prepareOriginalBranch("Synthetic Branch", company.rootFingerprint),
            "installer.one", "synthetic-installer-pass".toCharArray()) }
        val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
        coordinates = prepared.context.materialAtOpen.coordinates
        prepared.context.close()
        val context = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile)).context
        val installing = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(context)).service
        service = installing
        val actions = setOf(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.OPERATION_RESULT_RECOVERY, SecurityAction.INVENTORY_ADJUST, SecurityAction.CATALOG_ACTIVATE,
            SecurityAction.WAREHOUSE_CONFIGURE, SecurityAction.OPENING_INVENTORY_APPROVE, SecurityAction.CASH_CONFIGURE,
            SecurityAction.CASH_OPEN, SecurityAction.CASH_MOVE, SecurityAction.CASH_READ, SecurityAction.ORDER_CREATE,
            SecurityAction.COLLECTION_BEGIN, SecurityAction.COLLECTION_FINALIZE, SecurityAction.COLLECTION_FINALIZE_ZERO,
            SecurityAction.REFUND_RECORD, SecurityAction.RETURN_RECEIPT_LOOKUP, SecurityAction.ORDER_EDIT,
            SecurityAction.ORDER_READ, SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.INVENTORY_COST_READ,
            SecurityAction.CASH_CLOSE, SecurityAction.COLLECTION_ATTEST, SecurityAction.SUPPLIER_ADMINISTRATION,
            SecurityAction.PURCHASING_READ, SecurityAction.SUPPLIER_CASH_SETTLE) + extraOwnerActions
        val recoveryDenials = if (denyOwnerResultRecovery) listOf(PermissionGrant(
            Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM),
            scope, GrantEffect.DENY, PermissionLimits(), OwnerAccess.OWN_ONLY, actor))
            else emptyList()
        val reportExportGrant = if (ownerReportExport) listOf(PermissionGrant(
            Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.EXPORT),
            scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, actor))
            else emptyList()
        val grants = actions.flatMap { action -> listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
            PermissionGrant(Permission(action, verb), scope, GrantEffect.ALLOW,
                PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, actor)
        } } + extraOwnerGrants(scope, actor) + recoveryDenials + reportExportGrant
        val account = LocalAccountProvisioning(actor, LocalLoginIdentifier("owner.one"),
            ActivatedLocalPolicy(scope, actor, Revision(0), grants, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), setOf(coordinates.deviceId))
        val definition = installing.prepareOriginalDefinition(account, Revision(1))
        var installed = installing.installOriginal(definition.definition, "head.one", "synthetic-head-pass-2026".toCharArray(),
            "synthetic-owner-pass-2026".toCharArray())
        if (installed == LocalMasterInstallationOutcome.AcknowledgementPending) installed = installing.resumeOriginalAcknowledgement()
        assertIs<LocalMasterInstallationOutcome.Installed>(installed)
        assertTrue(installing.quiesceAndClose())
        service = null
        openOperational(signatures, overrideCommands)
    }

    private suspend fun openOperational(
        signatures: CompanyPublicationSignatureVerifier?,
        overrideCommands: ((LocalBranchCommerceRegistry) -> List<MasterCommandHandler>)? = null,
        publicationCompletenessAvailable: Boolean = true,
    ) {
        System.err.println("Desktop native fixture operational open entered")
        val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
        publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            reopened.context.readOriginalBusinessPublications()).value
        purchasingPolicies = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPurchasingPolicies>>(
            reopened.context.readOriginalPurchasingPolicies()).value
        val signatureSource = signatures ?: NativeCompanyPublicationSignatureVerifier(publications.trust)
        val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
        val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
        val registry = LocalBranchCommerceRegistry(signatureSource, LocalCatalogReturnPolicySource(signatureSource),
            UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = physical, purchasingPolicyTrust = purchasingPolicies.trust,
            nativePublications = if (publicationCompletenessAvailable) publications else null)
        val commands = overrideCommands?.invoke(registry) ?: registry.commands
        val opened = factory.fromOriginalContext(reopened.context, commands,
            registry.reads + supportingReads + supportingReadFactory(registry), physical,
            registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer)
        val operational = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(opened, "Operational open: $opened")
        service = operational.service
        assertEquals(LocalMasterLifecycleMode.OPERATIONAL, operational.service.mode.value, "Whole original history must qualify operational startup")
        client = checkNotNull(operational.service.client)
        connection = checkNotNull(operational.service.localConnectionId)
        assertSame(publications, operational.service.originalLocalClient().originalBusinessPublications())
        runtime = checkNotNull(DesktopLocalBranchRuntime.connectOriginal(factory.owner, operational.service,
            if (enrolled) LocalOriginalClientJournalAction.REOPEN_EXISTING else LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT, storage))
        supervisorAction?.let { action ->
            assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                checkNotNull(runtime).recoverEmployeeEnrollmentConnection(action))
            assertTrue(checkNotNull(runtime).acquireEmployeeIntentJournal(checkNotNull(supervisorRequest),
                NativeEmployeeClientJournalAction.REOPEN_EXISTING))
        }
        enrolled = true
        login()
        System.err.println("Resolver native fixture operational open completed")
    }

    private suspend fun closeCustomOperational() {
        val composed = customComposed
        val owner = customOwner
        customComposed = null
        customOwner = null
        if (composed != null) composed.close()
        else owner?.close()
    }

    suspend fun reopen() {
        System.err.println("Desktop native fixture cold reopen entered")
        runtime?.close(); runtime = null
        closeCustomOperational()
        service?.let { assertTrue(it.quiesceAndClose()) }
        service = null
        os.nextBoot()
        openOperational(null)
    }

    /** Reopens with unmodified production handlers and asserts cold history qualification refuses operational startup. */
    suspend fun reopenExpectingUnresolved(): LocalMasterLifecycleMode {
        System.err.println("Desktop native fixture cold reopen (expecting unresolved) entered")
        runtime?.close(); runtime = null
        closeCustomOperational()
        service?.let { assertTrue(it.quiesceAndClose()) }
        service = null
        os.nextBoot()
        val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
        publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            reopened.context.readOriginalBusinessPublications()).value
        purchasingPolicies = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPurchasingPolicies>>(
            reopened.context.readOriginalPurchasingPolicies()).value
        val signatureSource = NativeCompanyPublicationSignatureVerifier(publications.trust)
        val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
        val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
        val registry = LocalBranchCommerceRegistry(
            signatureSource, LocalCatalogReturnPolicySource(signatureSource),
            UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = physical, purchasingPolicyTrust = purchasingPolicies.trust, nativePublications = publications,
        )
        val opened = factory.fromOriginalContext(
            reopened.context, registry.commands,
            registry.reads + supportingReads + supportingReadFactory(registry), physical,
            registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer,
        )
        val result = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(opened, "Expected opened service in UNRESOLVED mode, got: $opened")
        service = result.service
        assertEquals(LocalMasterLifecycleMode.UNRESOLVED, result.service.mode.value, "Unsupported historical refusal must be rejected on cold reopen")
        assertNull(result.service.client, "Unresolved master must not expose an operational client")
        return result.service.mode.value
    }

    /**
     * Reopens with previously verified signing keys retained while publication completeness is
     * unavailable (as occurs when a retained `SIGNING_INTENT` leaves `currentCompletedSnapshot()`
     * absent), causing `LocalCatalogUnitAuthority.current` -> `item(view, skuId)` to return `null`
     * for SKUs carrying `unitDefinitions`.
     */
    suspend fun reopenWithPublicationCompletenessUnavailable() {
        System.err.println("Desktop native fixture cold reopen (publication completeness unavailable) entered")
        runtime?.close(); runtime = null
        closeCustomOperational()
        service?.let { assertTrue(it.quiesceAndClose()) }
        service = null
        os.nextBoot()
        openOperational(null, publicationCompletenessAvailable = false)
    }

    /**
     * Test-only cold reopen that keeps all unmodified production handlers, verifiers, and history
     * producers intact while binding a controlled [clock] and an optional [onAfterPropose] hook
     * that fires after `propose(...)` returns and before `AtomicMasterStore` runs its final
     * `mustCommitBefore` deadline check.
     */
    suspend fun reopenWithControlledClock(
        clock: MasterClock,
        onAfterPropose: ((CommandKey) -> Unit)? = null,
    ) {
        runtime?.close(); runtime = null
        closeCustomOperational()
        service?.let { assertTrue(it.quiesceAndClose()) }
        service = null
        os.nextBoot()
        val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
        publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            reopened.context.readOriginalBusinessPublications()).value
        purchasingPolicies = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPurchasingPolicies>>(
            reopened.context.readOriginalPurchasingPolicies()).value
        val signatureSource = NativeCompanyPublicationSignatureVerifier(publications.trust)
        val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
        val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
        val registry = LocalBranchCommerceRegistry(
            signatureSource, LocalCatalogReturnPolicySource(signatureSource),
            UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = physical, purchasingPolicyTrust = purchasingPolicies.trust, nativePublications = publications,
        )
        val effectiveCommands = if (onAfterPropose == null) {
            registry.commands
        } else {
            registry.commands.map { delegate ->
                val streaming = delegate as? MasterStreamingCommandHandler ?: return@map delegate
                object : MasterStreamingCommandHandler {
                    override val key: CommandKey = streaming.key
                    override val writableKinds: Set<String> = streaming.writableKinds
                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                    override suspend fun prepare(
                        normalized: StoredBytes,
                        view: CommandReadView,
                        context: CommandContext,
                    ): PreparedStreamingMutation {
                        val inner = streaming.prepare(normalized, view, context)
                        return object : PreparedStreamingMutation() {
                            override val requirement: AuthorizationRequirement = inner.requirement
                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                            override fun supportsRecordedRejection(rejection: StreamedMutationDecision.Reject): Boolean =
                                inner.supportsRecordedRejection(rejection)
                            override suspend fun propose(
                                authorization: AuthorizedAction,
                                recordedAt: UtcInstant,
                                sink: StreamedCommandSink,
                            ): StreamedMutationDecision {
                                val decision = inner.propose(authorization, recordedAt, sink)
                                onAfterPropose(streaming.key)
                                return decision
                            }
                        }
                    }
                }
            }
        }
        val custody = assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
            DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(reopened.context),
        ).custody
        val admission = custody.runRoomWork(block = {
            custody.recoverOriginalRollbackPager()
            val session = custody.openOriginalReadOnly()
            var closeStarted = false
            try {
                val selected = RuntimeHistoryScanner.scanOriginal(
                    session,
                    registry.historyProducer,
                    registry.stockProjection,
                    receiptMembershipFactory = null,
                )
                assertTrue(selected.holds.isEmpty(), "Unexpected startup holds: ${selected.holds}")
                RuntimeHistoryStartup.requireSettledCheckpoint(session)
                closeStarted = true
                val closed = withContext(NonCancellable) { session.closeOriginalRead() }
                val after = custody.reobserveAfterActualClose(closed)
                val admitted = RoomOriginalHistoryAdmission.afterClosedScan(selected, after)
                custody.admitOriginalRoomAfterClosedRead(after, null)
                admitted
            } catch (failure: Throwable) {
                if (!closeStarted) withContext(NonCancellable) { session.closeOriginalRead() }
                throw failure
            }
        }, discard = { custody.denyDataUse() })
        val openedOwner = AndroidRuntimeHistoryStartup.openAdmitted(factory.owner.platform, custody, admission)
        customOwner = openedOwner
        val actualPeer = custody.originalLocalPeer()
        val composed = RoomSelfOwnedMasterComposition(openedOwner, custody.runtimeSecurity, actualPeer)
        customComposed = composed
        val endpoint = composed.openOperational(
            effectiveCommands,
            registry.reads + supportingReads + supportingReadFactory(registry),
            clock,
            LocalMasterRetirement { composed.deny() },
            Dispatchers.IO,
            Dispatchers.Default,
            UnavailablePhysicalRecordingExecutionGate,
            registry.nativeOriginalImports,
            stockProjection = registry.stockProjection,
            historyProducer = registry.historyProducer,
        )
        client = endpoint
        connection = actualPeer.connectionId
        login()
    }

    var captureProbeStockRejection: Boolean = false
    var lastProbeStockFailure: LocalStockFailure? = null

    /**
     * Test-only cold reopen that keeps all production handlers/verifiers intact while optionally
     * capturing [LocalStockRejected] on `LocalStockRelationalProfileV2.COMMAND` when
     * [captureProbeStockRejection] is enabled, so negative receiving assertions can verify exact
     * [LocalStockFailure] codes without triggering native owner halt (exit 70).
     */
    suspend fun reopenWithStockRejectionProbe() {
        runtime?.close(); runtime = null
        closeCustomOperational()
        service?.let { assertTrue(it.quiesceAndClose()) }
        service = null
        os.nextBoot()
        openOperational(
            signatures = null,
            overrideCommands = { registry ->
                registry.commands.map { delegate ->
                    val streaming = delegate as? MasterStreamingCommandHandler ?: return@map delegate
                    if (streaming.key != LocalStockRelationalProfileV2.COMMAND) return@map delegate
                    object : MasterStreamingCommandHandler {
                        override val key: CommandKey = streaming.key
                        override val writableKinds: Set<String> = streaming.writableKinds
                        override val claimNamespaces: Set<String> = streaming.claimNamespaces
                        override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                        override suspend fun prepare(
                            normalized: StoredBytes,
                            view: CommandReadView,
                            context: CommandContext,
                        ): PreparedStreamingMutation {
                            val inner = streaming.prepare(normalized, view, context)
                            return object : PreparedStreamingMutation() {
                                override val requirement: AuthorizationRequirement = inner.requirement
                                override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                override suspend fun propose(
                                    authorization: AuthorizedAction,
                                    recordedAt: UtcInstant,
                                    sink: StreamedCommandSink,
                                ): StreamedMutationDecision = try {
                                    inner.propose(authorization, recordedAt, sink).also { decision ->
                                        if (captureProbeStockRejection && decision is StreamedMutationDecision.Reject) {
                                            lastProbeStockFailure = runCatching {
                                                com.ukkera.pos.inventory.store.LocalStockCommands.decodeResult(decision.result).failure
                                            }.getOrNull()
                                        }
                                    }
                                } catch (failure: LocalStockRejected) {
                                    if (!captureProbeStockRejection) throw failure
                                    lastProbeStockFailure = failure.failure
                                    StreamedMutationDecision.Reject("test.probe.stock_rejected", StoredBytes(failure.failure.name.encodeToByteArray()))
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    /**
     * Test-only cold reopen that enables receiving one synthetic `RELEASED` serial ([serialId] on
     * [skuId] with [serialCode]) and executing the real [LocalStockRepository.streamRelational]
     * `reserveRetail` scan + [LocalStockRepository.requireHistoricalRelationalProducer] cold
     * verification against the real Room store without altering production serial-registration
     * wiring in [LocalBranchCommerceRegistry].
     */
    suspend fun reopenWithTestSerialReservationProbe(
        serialId: DomainId,
        skuId: DomainId,
        serialCode: String,
        registrationId: DomainId,
        issuerId: DomainId,
        provenanceId: DomainId,
    ) {
        runtime?.close(); runtime = null
        closeCustomOperational()
        service?.let { assertTrue(it.quiesceAndClose()) }
        service = null
        os.nextBoot()
        val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
        publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            reopened.context.readOriginalBusinessPublications()).value
        purchasingPolicies = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPurchasingPolicies>>(
            reopened.context.readOriginalPurchasingPolicies()).value
        val signatureSource = NativeCompanyPublicationSignatureVerifier(publications.trust)
        val registry = LocalBranchCommerceRegistry(
            signatureSource, LocalCatalogReturnPolicySource(signatureSource),
            UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = UnavailableRetailJournalParticipantsSource,
            purchasingPolicyTrust = purchasingPolicies.trust, nativePublications = publications,
        )
        val validFrom = UtcInstant(kotlin.time.Instant.parse("2026-01-01T00:00:00Z"))
        val testSerialAuthority = object : LocalStockRelationalSerialAuthority {
            override suspend fun current(view: CommandReadView, serialId: DomainId): LocalStockSerialRegistration? {
                if (serialId != serialIdParam) return null
                val item = registry.configuration.item(view, skuId) ?: return null
                return LocalStockSerialRegistration(
                    view.scope, serialId, skuId, serialCode, registrationId, Revision(1),
                    issuerId, provenanceId, validFrom, null, item.sources,
                )
            }
            override suspend fun retained(original: RetainedStreamedCommand, serialId: DomainId): LocalStockSerialRegistration? {
                if (serialId != serialIdParam) return null
                val item = registry.configuration.retainedStockItem(original, skuId)
                return LocalStockSerialRegistration(
                    original.identity.scope, serialId, skuId, serialCode, registrationId, Revision(1),
                    issuerId, provenanceId, validFrom, null, item.sources,
                )
            }
            private val serialIdParam = serialId
        }
        val probePurchasing = LocalPurchasingReceivingAuthority(registry.configuration)
        val probeStockAuthority = LocalStockRelationalAuthority(
            registry.configuration,
            probePurchasing,
            testSerialAuthority,
        )
        val probeVerifier = object : LocalStockRelationalCompositeVerifier {
            override val commands: Set<CommandKey> = setOf(LocalStockRelationalProfileV2.COLLECTION_COMMAND)
            override suspend fun requireComplete(original: RetainedStreamedCommand, stock: LocalStockRelationalInspection) {
                stock.requireResources(setOf(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, original.identity.producer.originalActorId)))
            }
            override suspend fun requireOriginalSource(original: RetainedOriginalV2, observation: StreamedSourceObservationV2.Aggregate) {
                error("test probe does not own non-stock original sources")
            }
        }
        val probeStock = LocalStockRepository(
            purchaseOrderReader = probePurchasing,
            relationalCompositeVerifiers = listOf(probeVerifier, LocalSupplierReturnCompositeVerifier(registry.configuration)),
            relationalAuthority = probeStockAuthority,
        )
        val probeStockHistory = LocalStockHistoryProducer(probeStock)
        val effectiveHistoryProducer = object : RuntimeHistoryBusinessProducer {
            override val commands: Set<CommandKey> = registry.historyProducer.commands
            override val retailCustomerReceiptEventClassifier: RuntimeRetailCustomerReceiptEventClassifier? =
                registry.historyProducer.retailCustomerReceiptEventClassifier
            override fun actionApprovalBusinessAttribution(command: CommandKey): ActionApprovalBusinessAttributionSupport =
                registry.historyProducer.actionApprovalBusinessAttribution(command)
            override suspend fun joinCurrentFood(state: RuntimeHistoricalFoodCurrentState): Boolean =
                registry.historyProducer.joinCurrentFood(state)
            override suspend fun join(command: RuntimeHistoricalCommand): Boolean {
                if (command.command == LocalStockRelationalProfileV2.COMMAND) {
                    return probeStockHistory.join(command)
                }
                if (command.command == LocalStockRelationalProfileV2.COLLECTION_COMMAND &&
                    command.normalized.bytes().decodeToString().startsWith("test.serial.reserve|")) {
                    val parts = command.normalized.bytes().decodeToString().split('|')
                    val reservationId = DomainId(parts[1])
                    command.requireRequirement(
                        com.ukkera.pos.sales.salesAuthorizationRequirement(
                            SecurityAction.COLLECTION_BEGIN,
                            command.scope,
                            reservationId,
                            Revision(0),
                            command.operationId,
                            command.semanticDigest,
                            "test.serial.reserve",
                            command.actorId,
                            Money(Currency.EGP, 1_000),
                        ),
                    )
                    probeStock.requireHistoricalRelationalProducer(command)
                    return true
                }
                return registry.historyProducer.join(command)
            }
        }
        val probeStockServices = LocalStockRelationalServices(probeStock, probeStockAuthority)
        val probeStockReads = (LocalStockHandlers(probeStock, probeStockAuthority).reads + probeStockServices.reads).distinctBy { it.key }
        val probeStockReadKeys = probeStockReads.map { it.key }.toSet()
        val effectiveReads = registry.reads.filterNot { it.key in probeStockReadKeys } +
            probeStockReads + supportingReads + supportingReadFactory(registry)
        val probeStockCommands = probeStockServices.commands.map { delegate ->
            val streaming = delegate as? MasterStreamingCommandHandler ?: return@map delegate
            if (streaming.key != LocalStockRelationalProfileV2.COMMAND) return@map delegate
            object : MasterStreamingCommandHandler {
                override val key: CommandKey = streaming.key
                override val writableKinds: Set<String> = streaming.writableKinds
                override val claimNamespaces: Set<String> = streaming.claimNamespaces
                override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                override suspend fun prepare(
                    normalized: StoredBytes,
                    view: CommandReadView,
                    context: CommandContext,
                ): PreparedStreamingMutation {
                    val inner = streaming.prepare(normalized, view, context)
                    return object : PreparedStreamingMutation() {
                        override val requirement: AuthorizationRequirement = inner.requirement
                        override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                        override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                        override suspend fun propose(
                            authorization: AuthorizedAction,
                            recordedAt: UtcInstant,
                            sink: StreamedCommandSink,
                        ): StreamedMutationDecision = try {
                            inner.propose(authorization, recordedAt, sink).also { decision ->
                                if (captureProbeStockRejection && decision is StreamedMutationDecision.Reject) {
                                    lastProbeStockFailure = runCatching {
                                        com.ukkera.pos.inventory.store.LocalStockCommands.decodeResult(decision.result).failure
                                    }.getOrNull()
                                }
                            }
                        } catch (failure: LocalStockRejected) {
                            if (!captureProbeStockRejection) throw failure
                            lastProbeStockFailure = failure.failure
                            StreamedMutationDecision.Reject("test.probe.stock_rejected", StoredBytes(failure.failure.name.encodeToByteArray()))
                        }
                    }
                }
            }
        }
        val probeStockCommandKeys = probeStockCommands.map { it.key }.toSet()
        val effectiveCommands = registry.commands.filterNot {
            it.key in probeStockCommandKeys || it.key == LocalStockRelationalProfileV2.COLLECTION_COMMAND
        } + probeStockCommands + object : MasterStreamingCommandHandler {
            override val key: CommandKey = LocalStockRelationalProfileV2.COLLECTION_COMMAND
            override val writableKinds: Set<String> = StockRelationalKindsV2.all
            override val claimNamespaces: Set<String> =
                setOf(LocalStockStoreProfile.RESERVATION_CLAIM, LocalStockStoreProfile.ALLOCATION_CLAIM)
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(
                normalized: StoredBytes,
                view: CommandReadView,
                context: CommandContext,
            ): PreparedStreamingMutation {
                val parts = normalized.bytes().decodeToString().split('|')
                check(parts.size == 9 && parts[0] == "test.serial.reserve")
                val reservationId = DomainId(parts[1])
                val orderId = DomainId(parts[2])
                val collectionId = DomainId(parts[3])
                val lineId = DomainId(parts[4])
                val demandSkuId = DomainId(parts[5])
                val warehouseId = DomainId(parts[6])
                val unitId = DomainId(parts[7])
                val scaled = parts[8].toLong()
                val binding = ActionBinding(reservationId, Revision(0), context.semanticDigest, context.operationId, "test.serial.reserve")
                return object : PreparedStreamingMutation() {
                    override val requirement = com.ukkera.pos.sales.salesAuthorizationRequirement(
                        SecurityAction.COLLECTION_BEGIN,
                        context.scope,
                        reservationId,
                        Revision(0),
                        context.operationId,
                        context.semanticDigest,
                        "test.serial.reserve",
                        context.originalActorId,
                        Money(Currency.EGP, 1_000),
                    )
                    override val affectedResources: Set<RecoveryResourceKey> =
                        setOf(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId))
                    override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> =
                        setOf(RecoveryResourceKind.STOCK, RecoveryResourceKind.AUTHORIZATION)
                    override suspend fun propose(
                        authorization: AuthorizedAction,
                        recordedAt: UtcInstant,
                        sink: StreamedCommandSink,
                    ): StreamedMutationDecision {
                        val demand = LocalStockReservationDemand(
                            reservationId,
                            CollectionBinding(orderId, Revision(1), collectionId, context.originalActorId, CollectionExposure.UNKNOWN),
                            orderId,
                            Revision(2),
                            listOf(LocalStockAllocationRequest(lineId, demandSkuId, warehouseId, Quantity(unitId, scaled, 0))),
                            null,
                        )
                        val tx = probeStock.streamRelational(view, context, sink, probeStockAuthority, recordedAt)
                        tx.reserveRetail(demand)
                        return tx.finish(StoredBytes("reserved".encodeToByteArray()))
                    }
                }
            }
        }
        val custody = assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
            DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(reopened.context),
        ).custody
        val admission = custody.runRoomWork(block = {
            custody.recoverOriginalRollbackPager()
            val session = custody.openOriginalReadOnly()
            var closeStarted = false
            try {
                val selected = RuntimeHistoryScanner.scanOriginal(
                    session,
                    effectiveHistoryProducer,
                    registry.stockProjection,
                    receiptMembershipFactory = null,
                )
                assertTrue(selected.holds.isEmpty(), "Unexpected startup holds: ${selected.holds}")
                RuntimeHistoryStartup.requireSettledCheckpoint(session)
                closeStarted = true
                val closed = withContext(NonCancellable) { session.closeOriginalRead() }
                val after = custody.reobserveAfterActualClose(closed)
                val admitted = RoomOriginalHistoryAdmission.afterClosedScan(selected, after)
                custody.admitOriginalRoomAfterClosedRead(after, null)
                admitted
            } catch (failure: Throwable) {
                if (!closeStarted) withContext(NonCancellable) { session.closeOriginalRead() }
                throw failure
            }
        }, discard = { custody.denyDataUse() })
        val openedOwner = AndroidRuntimeHistoryStartup.openAdmitted(factory.owner.platform, custody, admission)
        customOwner = openedOwner
        val actualPeer = custody.originalLocalPeer()
        val composed = RoomSelfOwnedMasterComposition(openedOwner, custody.runtimeSecurity, actualPeer)
        customComposed = composed
        val endpoint = composed.openOperational(
            effectiveCommands,
            effectiveReads,
            MasterClock { UtcInstant(Clock.System.now()) },
            LocalMasterRetirement { composed.deny() },
            Dispatchers.IO,
            Dispatchers.Default,
            UnavailablePhysicalRecordingExecutionGate,
            registry.nativeOriginalImports,
            stockProjection = registry.stockProjection,
            historyProducer = effectiveHistoryProducer,
        )
        client = endpoint
        connection = actualPeer.connectionId
        login()
    }

    fun testSerialReservationCommand(
        operationId: OperationId,
        reservationId: DomainId,
        orderId: DomainId,
        collectionId: DomainId,
        lineId: DomainId,
        skuId: DomainId,
        warehouseId: DomainId,
        unitId: DomainId,
        scaled: Long = 1L,
    ): MutationRequest = MutationRequest(
        operationId,
        LocalStockRelationalProfileV2.COLLECTION_COMMAND,
        StoredBytes(
            "test.serial.reserve|${reservationId.value}|${orderId.value}|${collectionId.value}|${lineId.value}|${skuId.value}|${warehouseId.value}|${unitId.value}|$scaled"
                .encodeToByteArray(),
        ),
    )

    suspend fun login() {
        if (::tokens.isInitialized) tokens.destroy()
        tokens = assertIs<LocalAuthenticationResult.Authenticated>(client.signIn(checkNotNull(connection), LocalLoginIdentifier("owner.one"),
            "synthetic-owner-pass-2026".toCharArray(), ::tokens.isInitialized)).tokens
    }
    suspend fun uiOwner(): BranchUiSession = assertIs<SignInResult.Authenticated<*>>(
        checkNotNull(runtime).branchGateway.signIn("owner.one", "synthetic-owner-pass-2026".toCharArray(), false)).session as BranchUiSession

    suspend fun enrollSupervisor() {
        val grants = setOf(SecurityAction.COLLECTION_RESOLVE, SecurityAction.REFUND_RESOLVE, SecurityAction.SUPPLIER_CASH_RESOLVE,
            SecurityAction.OPERATION_RESULT_RECOVERY).plus(extraSupervisorActions).map { action -> PermissionGrant(Permission(action, PermissionVerb.PERFORM),
                scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                if (action == SecurityAction.OPERATION_RESULT_RECOVERY) OwnerAccess.OWN_ONLY else OwnerAccess.ANY_OWNER, supervisor) } +
            extraSupervisorGrants(scope, supervisor)
        val definition = LocalAccountProvisioning(supervisor, LocalLoginIdentifier("supervisor.two"),
            ActivatedLocalPolicy(scope, supervisor, Revision(0), grants, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), setOf(coordinates.deviceId))
        val original = checkNotNull(service).originalLocalClient()
        val request = DomainId.random()
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
            original.prepareEmployeeEnrollment(request, definition, true)).value
        supervisorRequest = request; supervisorAction = prepared.originalActionId
        val approval = original.approveEmployeeEnrollment(prepared, "head.one", "synthetic-head-pass-2026".toCharArray())
        val approved = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
            approval, "Original supervisor approval: $approval; request=$request; action=${prepared.originalActionId}").value
        assertIs<LocalCredentialAdministrationResult.Applied>(approved.provisionAccount(request, definition,
            "synthetic-supervisor-pass-2026".toCharArray()))
        assertTrue(checkNotNull(runtime).acquireEmployeeIntentJournal(request, NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE))
    }
    suspend fun uiSupervisor(): BranchUiSession {
        val signed = checkNotNull(runtime).branchGateway.signIn("supervisor.two", "synthetic-supervisor-pass-2026".toCharArray(), true)
        return assertIs<SignInResult.Authenticated<*>>(signed, "Current supervisor sign-in: $signed").session as BranchUiSession
    }
    suspend fun supervisorCredentials(explicitDeviceMove: Boolean = false): LocalGatewayCredentials {
        val result = assertIs<LocalAuthenticationResult.Authenticated>(client.signIn(checkNotNull(connection),
            LocalLoginIdentifier("supervisor.two"), "synthetic-supervisor-pass-2026".toCharArray(), explicitDeviceMove))
        extraSupervisorTokens += result.tokens
        return LocalGatewayCredentials(checkNotNull(connection), result.tokens.access)
    }

    suspend fun execute(request: MutationRequest): MutationReply = client.execute(credentials, request)
    /** Genuine protected endpoint with actual separately issued supervisor credentials.
     * This supplies no authority and bypasses no Master check. UI same-body dedup remains intact. */
    suspend fun executeAs(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
        client.execute(credentials, request)
    suspend fun lookupAs(credentials: LocalGatewayCredentials, identity: com.ukkera.pos.recovery.OperationIdentity): LookupReply =
        client.lookup(credentials, identity)
    suspend fun submitStagedCollection(request: MutationRequest,
        identity: com.ukkera.pos.recovery.OperationIdentity): MutationReply {
        val endpoint = assertIs<LocalMasterEndpoint>(client)
        assertTrue(endpoint.supportsStagedCollectionSubmission())
        return endpoint.submitStagedCollection(credentials, request, identity)
    }
    /** SELF-AUTHORED bounded source-port support only. This invokes the actual protected
     * endpoint's LAN retained authorization worker, with actual employee credentials and
     * the same genuine native database. It does not simulate transport/admission or grant
     * an RPC resource, and cannot qualify an additional device or TCP execution. */
    suspend fun authorizeLanOriginalAs(credentials: LocalGatewayCredentials,
        identity: com.ukkera.pos.recovery.OperationIdentity): LocalMasterRpcAccessResult =
        (client as? LocalMasterEndpoint ?: error("Actual protected endpoint required"))
            .authorizeRpcBusiness(credentials, LocalMasterRpcBusinessAccess.Lookup(identity,
                LocalMasterRpcWorkflowProfile.LAN_BUSINESS), requireRecovery = true)

    suspend fun authorizeRpcBusinessAs(
        credentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess,
        requireRecovery: Boolean = false,
    ): LocalMasterRpcAccessResult =
        (client as? LocalMasterEndpoint ?: error("Actual protected endpoint required"))
            .authorizeRpcBusiness(credentials, access, requireRecovery = requireRecovery)

    /** Query-only identity discovery for an already known exact operation, not a source
     * proposal, financial oracle, write, alternative operation or authority. Native proof
     * independently binds this immutable digest/body in the actual retained provider. */
    fun originalIdentity(operation: OperationId, expectedCommand: CommandKey): com.ukkera.pos.recovery.OperationIdentity {
        val values = sqlite("""
            rows = db.execute('SELECT actorId,digest,command,commandVersion FROM operation_result WHERE scope=? AND operationId=?', sys.argv[2:]).fetchall()
            assert len(rows) == 1
            for value in rows[0]: print(value)
        """.trimIndent(), scope.storageKey(), operation.value)
        check(values.size == 4 && values[2] == expectedCommand.name && values[3] == expectedCommand.version.toString())
        return com.ukkera.pos.recovery.OperationIdentity(scope.branchId, operation, DomainId(values[0]), 1, values[1])
    }

    suspend fun read(request: ReadRequest): ReadReply = client.read(credentials, request)
    suspend fun readAs(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply = client.read(credentials, request)
    suspend fun logoutAs(credentials: LocalGatewayCredentials): LocalSignOutResult = client.logout(credentials)

    /** Only this fixture's genuine, uniquely located database; never an application connection. */
    private fun databasePath(): String {
        checkNotNull(service)
        val paths = Files.walk(base).use { files -> files.filter { it.fileName.toString() == "master.db" }.toList() }
        assertEquals(1, paths.size)
        val path = paths.single().toRealPath()
        check(path.startsWith(base.toRealPath()))
        return path.toString()
    }

    /** Fresh external query-only connection. No application read/grant or source is supplied. */
    private fun sqlite(script: String, vararg arguments: String): List<String> {
        val prelude = """
            import sqlite3, sys, urllib.parse
            db = sqlite3.connect('file:' + urllib.parse.quote(sys.argv[1], safe='/') + '?mode=ro', uri=True)
            db.execute('PRAGMA query_only=ON')
        """.trimIndent()
        val process = ProcessBuilder(listOf("python3", "-c", prelude + "\n" + script, databasePath()) + arguments)
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor(), "Read-only native evidence query failed: $output")
        return output.lineSequence().filter { it.isNotBlank() }.toList()
    }

    fun operationCounts(operation: OperationId): Map<String, Long> = sqlite("""
        for table in ['operation_result', 'journal_envelope', 'audit_event', 'outbox_intent']:
            print(table + '=' + str(db.execute('SELECT COUNT(*) FROM ' + table + ' WHERE operationId=?', (sys.argv[2],)).fetchone()[0]))
    """.trimIndent(), operation.value).associate { it.substringBefore('=') to it.substringAfter('=').toLong() }

    fun expectedCash(sessionId: DomainId): Money {
        val rows = sqlite("""
            rows = db.execute('SELECT revision,payload,payloadHash FROM aggregate_state WHERE scope=? AND kind=? AND id=?', sys.argv[2:]).fetchall()
            assert len(rows) == 1
            print(rows[0][0]); print(bytes(rows[0][1]).hex()); print(rows[0][2])
        """.trimIndent(), scope.storageKey(), CashNonSaleStoreProfile.SESSION_KIND, sessionId.value)
        check(rows.size == 3)
        val generation = Revision(rows[0].toLong())
        val raw = rows[1].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val bytes = com.ukkera.pos.security.StorageBlobCodecV1.decode(raw, 65_536)
        check(sha256(bytes).value == rows[2])
        return com.ukkera.pos.sales.SalesSnapshotCodec.decodeCashSession(bytes.decodeToString(), com.ukkera.pos.sales.SalesSnapshotBinding(
            com.ukkera.pos.sales.SalesSnapshotKind.CASH_SESSION, scope, sessionId, SalesStorageRevision.toDomain(generation))).expectedCash
    }

    suspend fun close() {
        if (::tokens.isInitialized) tokens.destroy()
        extraSupervisorTokens.forEach { it.destroy() }
        runtime?.close(); runtime = null
        closeCustomOperational()
        assertTrue(service?.quiesceAndClose() != false, "Native retirement must complete before cleanup")
        service = null
        println("Resolver native originals retained at $base")
    }
}
