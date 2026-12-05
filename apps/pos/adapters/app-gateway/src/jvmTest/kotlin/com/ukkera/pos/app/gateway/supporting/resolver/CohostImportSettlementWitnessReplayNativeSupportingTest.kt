package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored native supporting check for the held opaque cohost RETAIL_PAYMENT_V3
 * IMPORT_SETTLED witness. Exercises the real desktop self-owned native installation, Room driver,
 * cohost physical catalogues/journals, failed first witness delivery, cold reopen zero-write
 * COMMITTED ALREADY_PRESENT replay, UNKNOWN exclusion, and default opt-in-off behavior.
 */
class CohostImportSettlementWitnessReplayNativeSupportingTest {
    private class FaultingWitnessDesktopGate(
        host: SelfOwnedMasterHostOwner,
        storage: DesktopClientJournalStorage,
        custody: DesktopMasterClientJournalCustody,
        optIn: Boolean,
        failFirstDelivery: Boolean,
    ) : DesktopOriginalPhysicalJournalExecutionGate(host, storage, custody, optIn) {
        private val failNext = AtomicBoolean(failFirstDelivery)
        val observed = CopyOnWriteArrayList<NativeOriginalImportSettlementWitness>()

        override suspend fun observeImportSettlementWitness(witness: NativeOriginalImportSettlementWitness) {
            observed += witness
            if (failNext.compareAndSet(true, false)) {
                throw IllegalStateException("synthetic.witness.delivery_lost")
            }
            super.observeImportSettlementWitness(witness)
        }
    }

    private class Harness {
        val base: Path = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            ".cohost-import-witness-replay-test-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        private val os = LinuxTestOs(base, N.binding(N.macIdentity)) { System.err.println("Witness native fixture $it") }
        private val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        private val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        var service: AndroidSelfOwnedMasterService? = null
            private set
        var gate: FaultingWitnessDesktopGate? = null
            private set
        private var runtime: DesktopLocalBranchRuntime? = null
        private var enrolled = false
        private lateinit var tokens: LocalSessionTokens
        private lateinit var client: LocalMasterClient
        private var connection: DomainId? = null
        lateinit var coordinates: SelfOwnedAllocationCoordinatesV1
            private set
        lateinit var publications: LocalCompanyBusinessPublications
            private set
        val scope: BranchScope get() = coordinates.scope
        val actor: DomainId get() = coordinates.firstActorId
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

        suspend fun install(optIn: Boolean, failFirstDelivery: Boolean) {
            val founding = LocalCompanyFoundingFactsV1(SelfOwnedCompanyFactsV1("Synthetic Witness", "Synthetic Person",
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
            val actions = setOf(
                SecurityAction.OPERATION_RESULT_RECOVERY, SecurityAction.INVENTORY_ADJUST, SecurityAction.CATALOG_ACTIVATE,
                SecurityAction.CATALOG_READ, SecurityAction.WAREHOUSE_CONFIGURE, SecurityAction.OPENING_INVENTORY_APPROVE,
                SecurityAction.CASH_CONFIGURE, SecurityAction.CASH_OPEN, SecurityAction.CASH_MOVE, SecurityAction.CASH_READ,
                SecurityAction.ORDER_CREATE, SecurityAction.COLLECTION_BEGIN, SecurityAction.COLLECTION_FINALIZE,
                SecurityAction.ORDER_EDIT, SecurityAction.ORDER_READ, SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.INVENTORY_COST_READ, SecurityAction.COLLECTION_ATTEST,
            )
            val grants = actions.flatMap { action -> listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
                PermissionGrant(Permission(action, verb), scope, GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, actor)
            } }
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
            openOperational(optIn, failFirstDelivery)
        }

        suspend fun openOperational(optIn: Boolean, failFirstDelivery: Boolean) {
            val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                reopened.context.readOriginalBusinessPublications()).value
            val signatures = NativeCompanyPublicationSignatureVerifier(publications.trust)
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val custody = checkNotNull(storage.masterService)
            val physical = FaultingWitnessDesktopGate(factory.owner, storage, custody, optIn, failFirstDelivery)
            gate = physical
            val registry = LocalBranchCommerceRegistry(signatures, LocalCatalogReturnPolicySource(signatures),
                UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = physical, nativePublications = publications)
            val opened = factory.fromOriginalContext(reopened.context, registry.commands, registry.reads, physical,
                registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer)
            val operational = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(opened, "Operational open: $opened")
            service = operational.service
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, operational.service.mode.value)
            client = checkNotNull(operational.service.client)
            connection = checkNotNull(operational.service.localConnectionId)
            runtime = checkNotNull(DesktopLocalBranchRuntime.connectOriginal(factory.owner, operational.service,
                if (enrolled) LocalOriginalClientJournalAction.REOPEN_EXISTING else LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT, storage))
            enrolled = true
            login()
        }

        suspend fun reopen(optIn: Boolean, failFirstDelivery: Boolean = false) {
            runtime?.close(); runtime = null
            assertTrue(checkNotNull(service).quiesceAndClose())
            service = null
            gate = null
            os.nextBoot()
            openOperational(optIn, failFirstDelivery)
        }

        private suspend fun login() {
            if (::tokens.isInitialized) tokens.destroy()
            tokens = assertIs<LocalAuthenticationResult.Authenticated>(client.signIn(checkNotNull(connection),
                LocalLoginIdentifier("owner.one"), "synthetic-owner-pass-2026".toCharArray(), ::tokens.isInitialized)).tokens
        }

        suspend fun uiOwner(): BranchUiSession = assertIs<SignInResult.Authenticated<*>>(
            checkNotNull(runtime).branchGateway.signIn("owner.one", "synthetic-owner-pass-2026".toCharArray(), false)).session as BranchUiSession

        suspend fun execute(request: MutationRequest): MutationReply = client.execute(credentials, request)
        suspend fun data(request: ReadRequest): StoredBytes = assertIs<ReadReply.Data>(client.read(credentials, request), request.query.toString()).payload

        private fun databasePath(): String {
            checkNotNull(service)
            val paths = Files.walk(base).use { files -> files.filter { it.fileName.toString() == "master.db" }.toList() }
            assertEquals(1, paths.size)
            return paths.single().toRealPath().toString()
        }

        private fun sqlite(script: String, vararg arguments: String): List<String> {
            val prelude = """
                import sqlite3, sys, urllib.parse
                db = sqlite3.connect('file:' + urllib.parse.quote(sys.argv[1], safe='/') + '?mode=ro', uri=True)
                db.execute('PRAGMA query_only=ON')
            """.trimIndent()
            val process = ProcessBuilder(listOf("python3", "-c", prelude + "\n" + script, databasePath()) + arguments)
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(0, process.waitFor(), "Read-only native query failed: $output")
            return output.lineSequence().filter { it.isNotBlank() }.toList()
        }

        fun operationCounts(operation: OperationId): Map<String, Long> = sqlite("""
            for table in ['operation_result', 'journal_envelope', 'audit_event', 'outbox_intent']:
                print(table + '=' + str(db.execute('SELECT COUNT(*) FROM ' + table + ' WHERE operationId=?', (sys.argv[2],)).fetchone()[0]))
        """.trimIndent(), operation.value).associate { it.substringBefore('=') to it.substringAfter('=').toLong() }

        fun totalOperationsCount(): Long = sqlite("print(db.execute('SELECT COUNT(*) FROM operation_result').fetchone()[0])").single().toLong()

        suspend fun close() {
            if (::tokens.isInitialized) tokens.destroy()
            runtime?.close(); runtime = null
            assertTrue(service?.quiesceAndClose() != false, "Native retirement must complete before cleanup")
            service = null
            gate = null
        }
    }

    @Test
    fun failedFirstWitnessDeliveryReplaysThroughZeroWriteCommittedAlreadyPresentWithoutSecondFinancialEffect(): Unit = runBlocking {
        val harness = Harness()
        val lifetime = LocalRetailPhysicalLifetime()
        val unit = DomainId.random()
        val sku = DomainId.random()
        val portion = DomainId.random()
        val warehouse = DomainId.random()
        val drawer = DomainId.random()
        val cash = DomainId.random()
        val order = DomainId.random()
        val collection = DomainId.random()
        val sale = DomainId.random()
        try {
            harness.install(optIn = true, failFirstDelivery = true)
            configureSingleSkuBranch(harness, unit, sku, warehouse, drawer, cash)
            val (recording, clientAllocationId, masterAllocationId) = captureCashPayment(
                harness, lifetime, unit, sku, portion, cash, order, collection, LocalRetailObservation.CashReceived(
                    LocalRetailEvidence(DomainId.random(), now()), money(1_200), money(0)))

            val gate1 = checkNotNull(harness.gate)
            // First delivery saw the genuine FRESH_IMPORT witness and threw before acceptance.
            withTimeout(30_000) {
                while (gate1.observed.isEmpty()) delay(50)
            }
            val firstFresh = gate1.observed.first()
            assertEquals(NativeOriginalSettlementStage.IMPORT_SETTLED, firstFresh.stage)
            assertEquals(NativeOriginalSettlementPath.FRESH_IMPORT, firstFresh.path)
            assertEquals(recording, firstFresh.stableIdentity.recordingOperationId)
            assertEquals(masterAllocationId, firstFresh.stableIdentity.masterSource.allocationId)
            assertEquals(clientAllocationId, firstFresh.stableIdentity.clientSource.allocationId)
            // Failed witness delivery must NEVER treat a missing witness as persisted success or poison the writer.
            assertNull(gate1.heldImportSettlementWitness(clientAllocationId))
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, checkNotNull(harness.service).mode.value)
            assertEquals(setOf(1L), harness.operationCounts(recording).values.toSet())
            val operationsBeforeReopen = harness.totalOperationsCount()
            val cashBeforeApply = LocalCashReadCodec.decode(harness.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash))))
            assertEquals(money(10_000), assertIs<LocalCashReadResultV1.Session>(cashBeforeApply).session.expectedCash)

            // Cold reopen drops in-memory scheduling and replays the retained physical original
            // through the real zero-write COMMITTED ALREADY_PRESENT path.
            harness.reopen(optIn = true, failFirstDelivery = false)
            val gate2 = checkNotNull(harness.gate)
            var replayedFound: NativeOriginalImportSettlementWitness? = null
            withTimeout(60_000) {
                while (replayedFound == null) {
                    replayedFound = gate2.heldImportSettlementWitness(clientAllocationId)
                    if (replayedFound == null) delay(100)
                }
            }
            val replayed: NativeOriginalImportSettlementWitness = assertNotNull(replayedFound)
            assertEquals(NativeOriginalSettlementStage.IMPORT_SETTLED, replayed.stage)
            assertEquals(NativeOriginalSettlementPath.SAME_CUT_ALREADY_PRESENT, replayed.path)
            assertEquals(firstFresh.stableIdentity, replayed.stableIdentity)
            assertEquals(firstFresh.stableIdentity.stableIdentityDigest, replayed.stableIdentity.stableIdentityDigest)
            assertEquals(harness.actor, replayed.stableIdentity.foundingActorId)
            assertEquals(harness.coordinates.installationId, replayed.stableIdentity.installationId)
            assertEquals(harness.coordinates.deviceId, replayed.stableIdentity.authorityDeviceId)
            // Replay must NOT create a second financial effect or second operation/journal row.
            assertEquals(setOf(1L), harness.operationCounts(recording).values.toSet())
            assertEquals(operationsBeforeReopen, harness.totalOperationsCount())
            val cashAfterReplayBeforeApply = LocalCashReadCodec.decode(harness.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash))))
            assertEquals(money(10_000), assertIs<LocalCashReadResultV1.Session>(cashAfterReplayBeforeApply).session.expectedCash)

            // Shadow durable discovery index persisted the positive IMPORT_SETTLED entry; a second cold
            // reopen recovers it ONLY after provider-issued live settled-ancestry/event verification
            // at the exact same current owner lifetime.
            val persistedBeforeSecondReopen = assertNotNull(gate2.persistedImportSettled(clientAllocationId))
            assertEquals(firstFresh.stableIdentity, persistedBeforeSecondReopen.identity)
            assertEquals(firstFresh.stableIdentity.stableIdentityDigest, persistedBeforeSecondReopen.stableIdentityDigest)
            val startupRoot = assertNotNull(gate2.shadowDiscoveryRoot())
            harness.reopen(optIn = true, failFirstDelivery = false)
            val gate3 = checkNotNull(harness.gate)
            val original3 = checkNotNull(harness.service).originalLocalClient()
            val loaded3 = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(gate3.shadowDiscoveryIndexLoad())
            val proof3 = assertNotNull(gate3.shadowDiscoveryAncestryProof())
            assertTrue(proof3.belongsToCurrentOwner(original3))
            assertEquals(startupRoot.anchorObservedHead, proof3.verifiedAnchorHead)
            assertEquals(startupRoot.anchorObservedStateRootDigest, proof3.verifiedAnchorStateRootDigest)
            assertEquals(listOf(firstFresh.stableIdentity.stableIdentityDigest), proof3.verifiedIdentityDigests)
            val currentAnchor = assertNotNull(loaded3.root.anchorObservedHead)
            if (currentAnchor == proof3.verifiedAnchorHead) {
                assertEquals(proof3.verifiedAnchorStateRootDigest, loaded3.root.anchorObservedStateRootDigest)
            } else {
                // Startup replay can observe the same original after sign-in advances the native head.
                assertTrue(currentAnchor.historySequence > proof3.verifiedAnchorHead.historySequence)
                assertTrue(gate3.observed.any {
                    it.path == NativeOriginalSettlementPath.SAME_CUT_ALREADY_PRESENT &&
                        it.stableIdentity == firstFresh.stableIdentity && it.observedCutHead == currentAnchor &&
                        it.observedCutStateRootDigest == loaded3.root.anchorObservedStateRootDigest
                })
            }
            assertTrue(loaded3.root.activeEntries.isEmpty())
            val recoveredAfterColdReopen = assertNotNull(gate3.persistedImportSettled(clientAllocationId))
            assertEquals(firstFresh.stableIdentity, recoveredAfterColdReopen.identity)
            assertEquals(firstFresh.stableIdentity.stableIdentityDigest, recoveredAfterColdReopen.stableIdentityDigest)
            val anchorHeadBeforeAdvance = assertNotNull(loaded3.root.anchorObservedHead)
            val anchorRootBeforeAdvance = assertNotNull(loaded3.root.anchorObservedStateRootDigest)

            // IMPORT_SETTLED is strictly distinct from terminal finance: ApplyObservation + Finalize still succeed once.
            val session = harness.uiOwner()
            try {
                val applyPrepared = assertIs<LocalRetailPhysicalReply.Prepared>(
                    session.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recording, LocalRetailObservationPhase.ORIGINAL)))
                val applyId = assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(applyPrepared.value)).value.operationId
                val applied = assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(applyId)).value
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.state)
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyId))
            } finally { session.close() }

            val current = assertIs<LocalCollectionReadResultV1.Collection>(LocalCollectionReadCodec.decode(
                harness.data(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(collection))))).value
            val reservation = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(LocalCollectionReadCodec.decode(
                harness.data(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(collection)))))
            committed(harness.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Finalize(
                order, current.orderRevision, collection, current.collectionRevision, reservation.revision, sale, DomainId.random()))))
            val cashAfterFinalize = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(
                harness.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash))))).session
            assertEquals(money(11_200), cashAfterFinalize.expectedCash)
            assertEquals(setOf(1L), harness.operationCounts(recording).values.toSet())

            // Third cold reopen AFTER ApplyObservation + Finalize (live settled head advanced strictly
            // beyond anchorObservedHead): genuine ancestry proof via eventKey + originalKey + journalOperationKey
            // succeeds on the advanced head, AND previous owner's proof no longer belongs to the new lifetime.
            harness.reopen(optIn = true, failFirstDelivery = false)
            val gate4 = checkNotNull(harness.gate)
            val original4 = checkNotNull(harness.service).originalLocalClient()
            assertFalse(proof3.belongsToCurrentOwner(original3))
            assertFalse(proof3.belongsToCurrentOwner(original4))
            val loaded4 = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(gate4.shadowDiscoveryIndexLoad())
            val proof4 = assertNotNull(gate4.shadowDiscoveryAncestryProof())
            assertTrue(proof4.belongsToCurrentOwner(original4))
            assertNotEquals(proof3.serviceIncarnationId, proof4.serviceIncarnationId)
            assertTrue(proof4.liveSettledHead.historySequence > anchorHeadBeforeAdvance.historySequence)
            val recoveredAfterAdvance = assertNotNull(gate4.persistedImportSettled(clientAllocationId))
            assertEquals(firstFresh.stableIdentity, recoveredAfterAdvance.identity)

            // Bounded genuine negative selections where ALL selected event, parent, and journal
            // hashes are UNCHANGED, mutating individual immutable capsule/provenance/body fields:
            val baseId = firstFresh.stableIdentity
            val immutableMutations = listOf(
                baseId.copy(clientSource = baseId.clientSource.copy(allocationId = DomainId.random())),
                baseId.copy(masterSource = baseId.masterSource.copy(allocationId = DomainId.random())),
                baseId.copy(masterSource = baseId.masterSource.copy(headerDigest = sha256("forged-master-header".encodeToByteArray()))),
                baseId.copy(clientSource = baseId.clientSource.copy(nativeIdentityDigest = sha256("forged-client-native".encodeToByteArray()))),
                baseId.copy(originalBodyDigest = sha256("forged-body-digest".encodeToByteArray())),
                baseId.copy(certificateDigest = sha256("forged-cert-digest".encodeToByteArray())),
                baseId.copy(requirementDigest = sha256("forged-req-digest".encodeToByteArray())),
                baseId.copy(originalSemanticDigest = sha256("forged-sem-digest".encodeToByteArray())),
                baseId.copy(intentOperationId = OperationId.random()),
            )
            for (mutated in immutableMutations) {
                val mutatedQuery = NativeOriginalSettledAncestryQuery(
                    scope = harness.scope,
                    installationId = harness.coordinates.installationId,
                    installationGenesisDigest = original4.receipt.genesis,
                    authorityAssignmentId = harness.coordinates.assignmentId,
                    authorityDeviceId = harness.coordinates.deviceId,
                    authorityEpoch = original4.receipt.core.authorityEpoch,
                    foundingActorId = harness.actor,
                    anchorObservedHead = anchorHeadBeforeAdvance,
                    anchorObservedStateRootDigest = anchorRootBeforeAdvance,
                    settledIdentities = listOf(mutated),
                )
                assertEquals(
                    NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN,
                    assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                        original4.verifySettledOriginalAncestry(mutatedQuery)).reason,
                )
            }
            // Mutated foundingActorId (all event/parent/journal hashes unchanged) MUST also be refused.
            val wrongActor = DomainId.random()
            val wrongActorQuery = NativeOriginalSettledAncestryQuery(
                scope = harness.scope,
                installationId = harness.coordinates.installationId,
                installationGenesisDigest = original4.receipt.genesis,
                authorityAssignmentId = harness.coordinates.assignmentId,
                authorityDeviceId = harness.coordinates.deviceId,
                authorityEpoch = original4.receipt.core.authorityEpoch,
                foundingActorId = wrongActor,
                anchorObservedHead = anchorHeadBeforeAdvance,
                anchorObservedStateRootDigest = anchorRootBeforeAdvance,
                settledIdentities = listOf(baseId.copy(foundingActorId = wrongActor)),
            )
            assertEquals(
                NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH,
                assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                    original4.verifySettledOriginalAncestry(wrongActorQuery)).reason,
            )

            // Genuine negative selections on the advanced live head (liveSeq > anchorSeq):
            // 1. Wrong advanced-head ancestor digest at anchorSeq < liveSeq MUST be refused.
            val wrongAncestorDigestQuery = NativeOriginalSettledAncestryQuery(
                scope = harness.scope,
                installationId = harness.coordinates.installationId,
                installationGenesisDigest = original4.receipt.genesis,
                authorityAssignmentId = harness.coordinates.assignmentId,
                authorityDeviceId = harness.coordinates.deviceId,
                authorityEpoch = original4.receipt.core.authorityEpoch,
                foundingActorId = harness.actor,
                anchorObservedHead = anchorHeadBeforeAdvance.copy(
                    historyDigest = sha256("forged-ancestor-head-digest".encodeToByteArray())),
                anchorObservedStateRootDigest = anchorRootBeforeAdvance,
                settledIdentities = listOf(firstFresh.stableIdentity),
            )
            assertEquals(
                NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH,
                assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                    original4.verifySettledOriginalAncestry(wrongAncestorDigestQuery)).reason,
            )
            // 2. Wrong anchor checkpoint state root at anchorSeq < liveSeq MUST be refused.
            val wrongAnchorStateRootQuery = NativeOriginalSettledAncestryQuery(
                scope = harness.scope,
                installationId = harness.coordinates.installationId,
                installationGenesisDigest = original4.receipt.genesis,
                authorityAssignmentId = harness.coordinates.assignmentId,
                authorityDeviceId = harness.coordinates.deviceId,
                authorityEpoch = original4.receipt.core.authorityEpoch,
                foundingActorId = harness.actor,
                anchorObservedHead = anchorHeadBeforeAdvance,
                anchorObservedStateRootDigest = sha256("forged-ancestor-state-root".encodeToByteArray()),
                settledIdentities = listOf(firstFresh.stableIdentity),
            )
            assertEquals(
                NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH,
                assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                    original4.verifySettledOriginalAncestry(wrongAnchorStateRootQuery)).reason,
            )
            // 3. Valid anchor at anchorSeq < liveSeq paired with forged settledEventDigest MUST be refused.
            val wrongSettledEventQuery = NativeOriginalSettledAncestryQuery(
                scope = harness.scope,
                installationId = harness.coordinates.installationId,
                installationGenesisDigest = original4.receipt.genesis,
                authorityAssignmentId = harness.coordinates.assignmentId,
                authorityDeviceId = harness.coordinates.deviceId,
                authorityEpoch = original4.receipt.core.authorityEpoch,
                foundingActorId = harness.actor,
                anchorObservedHead = anchorHeadBeforeAdvance,
                anchorObservedStateRootDigest = anchorRootBeforeAdvance,
                settledIdentities = listOf(firstFresh.stableIdentity.copy(
                    settledEventDigest = sha256("forged-settled-event-digest".encodeToByteArray()))),
            )
            assertEquals(
                NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN,
                assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                    original4.verifySettledOriginalAncestry(wrongSettledEventQuery)).reason,
            )
            // 4. An anchor ahead of the live head must be refused.
            // Reopen can advance the live head while draining retained originals.
            assertTrue(proof4.liveSettledHead.historySequence < SelfOwnedNativeHistoryWireV2.MAX_EVENTS)
            val rolledBackQuery = NativeOriginalSettledAncestryQuery(
                scope = harness.scope,
                installationId = harness.coordinates.installationId,
                installationGenesisDigest = original4.receipt.genesis,
                authorityAssignmentId = harness.coordinates.assignmentId,
                authorityDeviceId = harness.coordinates.deviceId,
                authorityEpoch = original4.receipt.core.authorityEpoch,
                foundingActorId = harness.actor,
                anchorObservedHead = proof4.liveSettledHead.copy(
                    historySequence = SelfOwnedNativeHistoryWireV2.MAX_EVENTS),
                anchorObservedStateRootDigest = proof4.liveStateRootDigest,
                settledIdentities = listOf(firstFresh.stableIdentity),
            )
            assertEquals(
                NativeOriginalSettledAncestryVerification.Reason.HISTORY_CUT_ROLLBACK,
                assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                    original4.verifySettledOriginalAncestry(rolledBackQuery)).reason,
            )
        } finally {
            lifetime.deny()
            harness.close()
        }
    }

    @Test
    fun unknownOriginalAndDefaultOptInOffProduceNoImportSettlementWitness(): Unit = runBlocking {
        val harness = Harness()
        val lifetime = LocalRetailPhysicalLifetime()
        val unit = DomainId.random()
        val sku = DomainId.random()
        val portion = DomainId.random()
        val warehouse = DomainId.random()
        val drawer = DomainId.random()
        val cash = DomainId.random()
        try {
            // 1. Opt-in enabled + UNKNOWN original -> must NOT emit any witness.
            harness.install(optIn = true, failFirstDelivery = false)
            configureSingleSkuBranch(harness, unit, sku, warehouse, drawer, cash)
            val (_, unknownClientAllocationId, _) = captureCashPayment(
                harness, lifetime, unit, sku, portion, cash, DomainId.random(), DomainId.random(),
                LocalRetailObservation.Unknown(LocalRetailEvidence(DomainId.random(), now())))
            val optInGate = checkNotNull(harness.gate)
            assertNull(optInGate.heldImportSettlementWitness(unknownClientAllocationId))
            assertNull(optInGate.persistedImportSettled(unknownClientAllocationId))
            assertTrue(assertNotNull(optInGate.shadowDiscoveryRoot()).activeEntries.any {
                it.clientAllocationId == unknownClientAllocationId
            })
            assertTrue(optInGate.observed.isEmpty())

            // 2. Default opt-in OFF + KNOWN original -> must perform zero witness staging/delivery.
            harness.reopen(optIn = false, failFirstDelivery = false)
            val (_, knownClientAllocationId, _) = captureCashPayment(
                harness, lifetime, unit, sku, portion, cash, DomainId.random(), DomainId.random(),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(DomainId.random(), now()), money(1_200), money(0)))
            val defaultGate = checkNotNull(harness.gate)
            assertFalse(defaultGate.retailImportSettlementWitnessOptIn)
            assertNull(defaultGate.heldImportSettlementWitness(knownClientAllocationId))
            assertTrue(defaultGate.observed.isEmpty())
        } finally {
            lifetime.deny()
            harness.close()
        }
    }

    private suspend fun configureSingleSkuBranch(
        h: Harness,
        unit: DomainId,
        sku: DomainId,
        warehouse: DomainId,
        drawer: DomainId,
        cash: DomainId,
    ) {
        val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
        val allowance = DomainId.random()
        committed(h.execute(LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), DomainId.random(),
            "synthetic.import-witness.opening")))
        suspend fun configure(request: LocalConfigurationRequestV1) = committed(h.execute(MutationRequest(
            OperationId.random(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))
        val company = CompanyScope(h.scope.organizationId, h.scope.companyId)
        val publication = LocalPublishedSkuV1(company, DomainId.random(), sku, DomainId.random(), Revision(1), Revision(1),
            LocalNamesV1("SYNTHETIC-W", "صنف شاهد"), "SYNTHETIC-W", emptyList(), unit, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(LocalPriceV1(DomainId.random(), Revision(1), null, 0, Quantity(unit, 1, 0), effectiveFrom = effectiveFrom,
                unitPrice = UnitPrice.parse(Currency.EGP, "12"), inclusion = TaxInclusion.EXCLUSIVE,
                tax = TaxSnapshot(DomainId.random(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")))),
            unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)))
        val proposal = CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            publication.publicationId, sku, LocalConfigurationCodec.canonicalPublication(publication))
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(h.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            h.publications.review(prepared.originalActionId)).value
        val approved = h.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray())
        val signed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(approved).value.readNativeCompanySku()
        configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null,
            LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic warehouse", "مخزن"), true)))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(DomainId.random(),
            LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))
        val basis = DomainId.random()
        configure(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(
            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(
                LocalApprovedStockLineV1(allowance, sku, warehouse, Quantity(unit, 10, 0), money(5_000), false),
            ))))
        committed(h.execute(LocalStockRelationalCommandsV2.opening(OperationId.random(), LocalGoodsReceiptRequest(
            DomainId.random(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
            listOf(LocalGoodsReceiptLine(DomainId.random(), allowance, DomainId.random(), sku, warehouse,
                Quantity(unit, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000))),
            "synthetic.import-witness.opening"))))
        for (cashCommand in listOf(
            LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic witness drawer", Currency.EGP),
            LocalCashRequestV1.ConfigureCustodian(h.actor),
            LocalCashRequestV1.Open(cash, drawer, Revision(0), Revision(0),
                BusinessDate.parseCanonical("2026-08-01"), DomainId.random(), money(10_000),
                LocalCashEvidenceV1(DomainId.random(), now())),
        )) {
            committed(h.execute(LocalSalesCommands.cash(OperationId.random(), cashCommand)))
        }
    }

    private suspend fun captureCashPayment(
        h: Harness,
        lifetime: LocalRetailPhysicalLifetime,
        unit: DomainId,
        sku: DomainId,
        portion: DomainId,
        cash: DomainId,
        order: DomainId,
        collection: DomainId,
        observation: LocalRetailObservation,
    ): Triple<OperationId, DomainId, DomainId> {
        val catalog = LocalConfigurationCodec.decodePage(h.data(ReadRequest(LocalConfigurationProfile.QUERY,
            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))))
        val selection = LocalOrderSelectionV1(LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP,
            checkNotNull(catalog.catalogRevision), listOf(LocalOrderLineV1(DomainId.random(), portion, sku, Quantity(unit, 1, 0))))
        committed(h.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.CreateOrder(order, selection))))
        val cashRevision = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(
            h.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash))))).session.revision
        committed(h.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Begin(
            order, Revision(0), cash, cashRevision, collection, DomainId.random()))))
        val session = h.uiOwner()
        val recording: OperationId
        try {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(collection)))
            val start = assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared.value)).value.operationId
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(start, lifetime)).value
            recording = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(observation))
            withTimeout(90_000) {
                while (true) {
                    val progress = session.retailPhysical.recover(recording)
                    if (progress is LocalRetailPhysicalReply.Progress && progress.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(start))
        } finally { session.close() }

        val fact = assertIs<LocalFinancialReadResultV3.Fact>(LocalFinancialReadCodecV3.decode(h.data(
            LocalFinancialReadCodecV3.request(LocalFinancialQueryV3.Fact(recording, LocalJournalFactPhaseV3.ORIGINAL)))))
        val target = fact.summary.target
        val attempt = assertIs<LocalFinancialReadResultV3.AttemptRecording>(LocalFinancialReadCodecV3.decode(h.data(
            LocalFinancialReadCodecV3.request(LocalFinancialQueryV3.AttemptRecording(
                target.kind, target.documentId, target.sessionId, target.attemptId, target.intentOperationId)))))
        return Triple(recording, attempt.clientAllocationId, attempt.masterAllocationId)
    }

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, if (reply is MutationReply.Deferred) reply.reason.name else null).also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun now() = UtcInstant(Clock.System.now())
    private fun money(minor: Long) = Money(Currency.EGP, minor)
}
