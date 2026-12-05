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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*
import kotlin.time.Clock

/**
 * Held internal opt-in supporting checks on a real owned Desktop installation exercising:
 * 1. Genuine durable active tracking (`ALLOCATED_PRE_START -> PENDING_IMPORT -> IMPORT_SETTLED`),
 *    filling 1 complete physical generation (128 paid sales) + rollover sale #129 into generation 1
 *    to trigger automatic archive-before-root sealing of closed generation 0 (`archive-g000000-v2.enc`
 *    + `bucket-b000-s01-v2.enc` + monotonic parity pin);
 * 2. Cold reopen under held `authoritativeArchiveReopenOptIn = true` proving generation 0 stays
 *    lazily deferred on both master and client catalogues while full 128-slot directory census
 *    passes, O(1) Tier-2 archive point-lookup recovers exact gen-0 identities, and a new reopened
 *    paid sale #130 (plus ApplyObservation + Finalize) succeeds cleanly;
 * 3. After-seal on-demand point rehydration of archived gen-0 slot 0 via `redeliverRetainedOriginal`
 *    without deleting any original physical evidence file or producing duplicate financial rows;
 * 4. Deterministic unindexed-writer drift (opt-in-off sale #131) causing immediate fail-closed
 *    `CATALOGUE_WATERMARK_MISMATCH` fallback and full generation materialization on reopen;
 * 5. Sticky `UNKNOWN_UNRESOLVED` preservation across authoritative archive reopen (never suppressed).
 */
class CohostSealedArchiveReopenNativeSupportingTest {
    private class AuthoritativeTestDesktopGate(
        host: SelfOwnedMasterHostOwner,
        storage: DesktopClientJournalStorage,
        custody: DesktopMasterClientJournalCustody,
        witnessOptIn: Boolean,
        authoritativeReopenOptIn: Boolean,
    ) : DesktopOriginalPhysicalJournalExecutionGate(
        host, storage, custody, witnessOptIn, authoritativeReopenOptIn,
    )

    private class Harness {
        val base: Path = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            ".cohost-sealed-archive-reopen-test-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        private val os = LinuxTestOs(base, N.binding(N.macIdentity)) { System.err.println("Archive reopen fixture $it") }
        private val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        private val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        var service: AndroidSelfOwnedMasterService? = null
            private set
        var gate: AuthoritativeTestDesktopGate? = null
            private set
        private var runtime: DesktopLocalBranchRuntime? = null
        private var enrolled = false
        private lateinit var tokens: LocalSessionTokens
        private var tokenIssuedAt = 0L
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

        suspend fun install(
            witnessOptIn: Boolean,
            authoritativeReopenOptIn: Boolean,
            enableReturns: Boolean = false,
        ) {
            val founding = LocalCompanyFoundingFactsV1(SelfOwnedCompanyFactsV1("Synthetic Archive", "Synthetic Person",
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
            ) + if (enableReturns) setOf(
                SecurityAction.CUSTOMER_RECEIPT_RECORD, SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT,
                SecurityAction.RETURN_RECEIPT_LOOKUP, SecurityAction.REFUND_RECORD,
            ) else emptySet()
            val grants = actions.flatMap { action -> listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
                PermissionGrant(Permission(action, verb), scope, GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000), OwnerAccess.OWN_ONLY, actor)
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
            openOperational(witnessOptIn, authoritativeReopenOptIn)
        }

        suspend fun openOperational(witnessOptIn: Boolean, authoritativeReopenOptIn: Boolean) {
            val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                reopened.context.readOriginalBusinessPublications()).value
            val signatures = NativeCompanyPublicationSignatureVerifier(publications.trust)
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val custody = checkNotNull(storage.masterService)
            val physical = AuthoritativeTestDesktopGate(factory.owner, storage, custody, witnessOptIn, authoritativeReopenOptIn)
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

        suspend fun reopen(witnessOptIn: Boolean, authoritativeReopenOptIn: Boolean) {
            runtime?.close(); runtime = null
            assertTrue(checkNotNull(service).quiesceAndClose())
            service = null
            gate = null
            os.nextBoot()
            openOperational(witnessOptIn, authoritativeReopenOptIn)
        }

        private suspend fun login() {
            if (::tokens.isInitialized) tokens.destroy()
            tokens = assertIs<LocalAuthenticationResult.Authenticated>(client.signIn(checkNotNull(connection),
                LocalLoginIdentifier("owner.one"), "synthetic-owner-pass-2026".toCharArray(), ::tokens.isInitialized)).tokens
            tokenIssuedAt = System.nanoTime()
        }

        suspend fun renewDirectSessionBeforeSale() {
            // The independent fixture client has a 30-minute access token. The UI session
            // manages its own credentials and must stay live across the real checkout.
            if (System.nanoTime() - tokenIssuedAt < 20L * 60 * 1_000_000_000) return
            val previous = tokens
            tokens = assertIs<LocalAuthenticationResult.Authenticated>(
                client.refresh(LocalGatewayCredentials(checkNotNull(connection), previous.refresh)),
                "Refresh the direct fixture client before the next checkout",
            ).tokens
            previous.destroy()
            tokenIssuedAt = System.nanoTime()
        }

        suspend fun uiOwner(): BranchUiSession = assertIs<SignInResult.Authenticated<*>>(
            checkNotNull(runtime).branchGateway.signIn("owner.one", "synthetic-owner-pass-2026".toCharArray(), false)).session as BranchUiSession

        suspend fun execute(request: MutationRequest): MutationReply = client.execute(credentials, request)
        suspend fun data(request: ReadRequest): StoredBytes = assertIs<ReadReply.Data>(client.read(credentials, request), request.query.toString()).payload

        fun countOriginalJournalFiles(): Int = Files.walk(base).use { paths ->
            paths.filter { path ->
                if (!Files.isRegularFile(path)) return@filter false
                val name = path.fileName.toString()
                name == "physical.journal-first-v1.enc" ||
                    (name.startsWith("physical.journal-first-v1.g") && name.endsWith(".enc"))
            }.count().toInt()
        }

        fun findFilesNamed(filename: String): List<Path> = Files.walk(base).use { paths ->
            paths.filter { Files.isRegularFile(it) && it.fileName.toString() == filename }.toList()
        }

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
    fun sealedGenerationReopenPaidSalePointRehydrationAndDriftFallback(): Unit = runBlocking {
        val harness = Harness()
        val lifetime = LocalRetailPhysicalLifetime()
        val unit = DomainId.random()
        val sku = DomainId.random()
        val portion = DomainId.random()
        val warehouse = DomainId.random()
        val drawer = DomainId.random()
        val cash = DomainId.random()
        try {
            harness.install(witnessOptIn = true, authoritativeReopenOptIn = true)
            configureSingleSkuBranch(harness, unit, sku, warehouse, drawer, cash, openingQuantity = 300L)

            val gate1 = checkNotNull(harness.gate)
            var firstGen0Sale: Triple<OperationId, DomainId, DomainId>? = null
            var lastGen0Sale: Triple<OperationId, DomainId, DomainId>? = null
            var rolloverGen1Sale: Triple<OperationId, DomainId, DomainId>? = null

            // Fill generation 0 (128 completed paid sales) + rollover sale #129 into generation 1
            // using one UI session. Finalizing each sale keeps open-work count <= 1 and exercises
            // full real retail checkout end-to-end across a closed generation boundary.
            var batchSession = harness.uiOwner()
            var batchIssuedAt = System.nanoTime()
            try {
                for (index in 0 until 129) {
                    if (System.nanoTime() - batchIssuedAt >= 20L * 60 * 1_000_000_000) {
                        assertEquals(LocalSessionEndResult.REVOKED, batchSession.logout())
                        batchSession.close()
                        batchSession = harness.uiOwner()
                        batchIssuedAt = System.nanoTime()
                    }
                    val saleLifetime = LocalRetailPhysicalLifetime()
                    val captured = try {
                        completePaidSaleWithSession(harness, batchSession, saleLifetime, unit, sku, portion, cash)
                    } finally { saleLifetime.deny() }
                    if (index == 0) firstGen0Sale = captured
                    if (index == 127) lastGen0Sale = captured
                    if (index == 128) rolloverGen1Sale = captured
                    // Wait for each sale's positive IMPORT_SETTLED persistence (or gen-0 seal on rollover).
                    withTimeout(60_000) {
                        while (true) {
                            val root = gate1.shadowDiscoveryRoot()
                            val settledInRecent = gate1.persistedImportSettled(captured.second) != null
                            val sealedGen0 = index < 128 && root?.isGenerationSealed(0) == true
                            if (settledInRecent || sealedGen0) break
                            delay(25)
                        }
                    }
                }
            } finally {
                batchSession.close()
            }

            val gen0First = checkNotNull(firstGen0Sale)
            val gen0Last = checkNotNull(lastGen0Sale)
            val gen1First = checkNotNull(rolloverGen1Sale)

            // Wait until automatic archive-before-root seal of closed generation 0 completes.
            withTimeout(30_000) {
                while (gate1.shadowDiscoveryRoot()?.isGenerationSealed(0) != true) delay(25)
            }
            val rootAfterSeal = assertNotNull(gate1.shadowDiscoveryRoot())
            assertTrue(rootAfterSeal.isGenerationSealed(0))
            assertNotNull(rootAfterSeal.sealedAllocationRoot)
            assertEquals(0, rootAfterSeal.sealedSettledGenerationWatermark)
            assertTrue(0 in rootAfterSeal.sealedBucketDigests)
            assertEquals(129L, rootAfterSeal.totalSettledCount)
            assertEquals(1, rootAfterSeal.recentSettled.size)
            assertEquals(gen1First.second, rootAfterSeal.recentSettled.single().identity.clientSource.allocationId)
            assertTrue(rootAfterSeal.activeEntries.isEmpty())
            assertEquals(1, harness.findFilesNamed(LocalPhysicalJournalFormatV2.archiveSegmentFilename(0)).size)
            assertEquals(1, harness.findFilesNamed(LocalPhysicalJournalFormatV2.bucketManifestFilename(0, 1)).size)
            assertEquals(2 * 129, harness.countOriginalJournalFiles())

            // Cold reopen #1 with held internal authoritativeArchiveReopenOptIn = true:
            // Both catalogues MUST defer closed sealed gen 0 while passing full 128-slot directory census.
            harness.reopen(witnessOptIn = true, authoritativeReopenOptIn = true)
            val gate2 = checkNotNull(harness.gate)
            val original2 = checkNotNull(harness.service).originalLocalClient()
            val loaded2 = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(gate2.shadowDiscoveryIndexLoad())
            val proof2 = assertNotNull(gate2.shadowDiscoveryAncestryProof())
            assertTrue(proof2.belongsToCurrentOwner(original2))
            assertTrue(loaded2.root.isGenerationSealed(0))
            assertEquals(0, loaded2.root.sealedSettledGenerationWatermark)
            assertTrue(loaded2.root.activeEntries.isEmpty())
            assertTrue(gate2.masterCatalogueHasDeferredGenerations())
            assertTrue(gate2.clientCatalogueHasDeferredGenerations())
            assertEquals(2 * 129, harness.countOriginalJournalFiles())

            // O(1) Tier-2 archive point-lookup recovers exact gen-0 identities.
            val archivedFirst = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
                gate2.lookupArchivedSettled(0, gen0First.second))
            assertEquals(gen0First.first, archivedFirst.entry.identity.recordingOperationId)
            assertEquals(gen0First.third, archivedFirst.entry.identity.masterSource.allocationId)
            val archivedLast = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
                gate2.lookupArchivedSettled(0, gen0Last.second))
            assertEquals(gen0Last.first, archivedLast.entry.identity.recordingOperationId)

            // Actual reopened paid-sale transaction #130 + ApplyObservation + Finalize after authoritative reopen.
            val order130 = DomainId.random()
            val collection130 = DomainId.random()
            val sale130 = DomainId.random()
            val session130 = harness.uiOwner()
            val sale130Captured: Triple<OperationId, DomainId, DomainId>
            try {
                sale130Captured = captureCashPaymentWithSession(
                    harness, session130, lifetime, unit, sku, portion, cash, order130, collection130,
                    LocalRetailObservation.CashReceived(LocalRetailEvidence(DomainId.random(), now()), money(1_200), money(0)),
                )
                withTimeout(60_000) {
                    while (gate2.persistedImportSettled(sale130Captured.second) == null) delay(25)
                }
                val applyPrepared = assertIs<LocalRetailPhysicalReply.Prepared>(
                    session130.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(sale130Captured.first, LocalRetailObservationPhase.ORIGINAL)))
                val applyId = assertIs<LocalRetailPhysicalReply.Staged>(session130.retailPhysical.stage(applyPrepared.value)).value.operationId
                val applied = assertIs<LocalRetailPhysicalReply.Progress>(session130.retailPhysical.continueSql(applyId)).value
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.state)
                assertIs<LocalAcknowledgementResult.Acknowledged>(session130.workflows.acknowledgeRecorded(applyId))
            } finally {
                session130.close()
            }
            val current130 = assertIs<LocalCollectionReadResultV1.Collection>(LocalCollectionReadCodec.decode(
                harness.data(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(collection130))))).value
            val reservation130 = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(LocalCollectionReadCodec.decode(
                harness.data(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(collection130)))))
            committed(harness.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Finalize(
                order130, current130.orderRevision, collection130, current130.collectionRevision, reservation130.revision, sale130, DomainId.random()))))
            val cashAfter130 = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(
                harness.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash))))).session
            assertEquals(money(10_000L + 130L * 1_200L), cashAfter130.expectedCash)
            assertEquals(setOf(1L), harness.operationCounts(sale130Captured.first).values.toSet())
            val rootAfter130 = assertNotNull(gate2.shadowDiscoveryRoot())
            assertEquals(130L, rootAfter130.totalSettledCount)
            assertEquals(2, rootAfter130.recentSettled.size)
            assertTrue(rootAfter130.isGenerationSealed(0))
            assertEquals(rootAfterSeal.sealedAllocationRoot, rootAfter130.sealedAllocationRoot)
            assertTrue(gate2.masterCatalogueHasDeferredGenerations())
            assertTrue(gate2.clientCatalogueHasDeferredGenerations())

            // After-seal point rehydration of archived gen-0 slot 0: materializes gen 0 on demand from
            // the real AEAD catalogue, returns exact original bytes, and creates zero duplicate rows.
            val opsBeforeRedeliver = harness.totalOperationsCount()
            val gen0CountsBefore = harness.operationCounts(gen0First.first)
            val redelivered = assertIs<LocalPhysicalDelivery.MasterRawRetained>(
                gate2.redeliverRetainedOriginal(gen0First.second))
            assertEquals(gen0First.first, redelivered.retention.originalOperationId)
            assertEquals(archivedFirst.entry.identity.originalBodyDigest, redelivered.retention.originalDigest)
            assertEquals(gen0CountsBefore, harness.operationCounts(gen0First.first))
            assertEquals(opsBeforeRedeliver, harness.totalOperationsCount())
            assertEquals(2 * 130, harness.countOriginalJournalFiles())

            // Deterministic unindexed-writer drift: opt-in-off sale #131 advances master+client tip
            // entries digests outside the pinned root -> next authoritative reopen MUST fail closed
            // with CATALOGUE_WATERMARK_MISMATCH and materialize all deferred generations cleanly.
            harness.reopen(witnessOptIn = false, authoritativeReopenOptIn = false)
            val session131 = harness.uiOwner()
            val sale131Captured: Triple<OperationId, DomainId, DomainId>
            try {
                sale131Captured = captureCashPaymentWithSession(
                    harness, session131, lifetime, unit, sku, portion, cash,
                    DomainId.random(), DomainId.random(),
                    LocalRetailObservation.CashReceived(LocalRetailEvidence(DomainId.random(), now()), money(1_200), money(0)),
                )
            } finally {
                session131.close()
            }
            assertEquals(setOf(1L), harness.operationCounts(sale131Captured.first).values.toSet())

            harness.reopen(witnessOptIn = true, authoritativeReopenOptIn = true)
            val gate4 = checkNotNull(harness.gate)
            val driftedLoad = assertIs<LocalPhysicalDiscoveryIndexLoad.Unmatched>(gate4.shadowDiscoveryIndexLoad())
            assertEquals(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH, driftedLoad.reason)
            assertFalse(gate4.masterCatalogueHasDeferredGenerations())
            assertFalse(gate4.clientCatalogueHasDeferredGenerations())
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, checkNotNull(harness.service).mode.value)
            assertEquals(2 * 131, harness.countOriginalJournalFiles())
        } finally {
            lifetime.deny()
            harness.close()
        }
    }

    @Test
    fun unknownOriginalRemainsActiveAndUnomittedAcrossAuthoritativeReopen(): Unit = runBlocking {
        val harness = Harness()
        val lifetime = LocalRetailPhysicalLifetime()
        val unit = DomainId.random()
        val sku = DomainId.random()
        val portion = DomainId.random()
        val warehouse = DomainId.random()
        val drawer = DomainId.random()
        val cash = DomainId.random()
        try {
            harness.install(witnessOptIn = true, authoritativeReopenOptIn = true)
            configureSingleSkuBranch(harness, unit, sku, warehouse, drawer, cash, openingQuantity = 20L)

            val session = harness.uiOwner()
            val unknownSale: Triple<OperationId, DomainId, DomainId>
            val knownSale: Triple<OperationId, DomainId, DomainId>
            try {
                unknownSale = captureCashPaymentWithSession(
                    harness, session, lifetime, unit, sku, portion, cash,
                    DomainId.random(), DomainId.random(),
                    LocalRetailObservation.Unknown(LocalRetailEvidence(DomainId.random(), now())),
                )
                knownSale = captureCashPaymentWithSession(
                    harness, session, lifetime, unit, sku, portion, cash,
                    DomainId.random(), DomainId.random(),
                    LocalRetailObservation.CashReceived(LocalRetailEvidence(DomainId.random(), now()), money(1_200), money(0)),
                )
            } finally {
                session.close()
            }

            val gate1 = checkNotNull(harness.gate)
            withTimeout(60_000) {
                while (gate1.persistedImportSettled(knownSale.second) == null) delay(25)
            }
            val root1 = assertNotNull(gate1.shadowDiscoveryRoot())
            val unknownActive1 = assertNotNull(root1.activeEntries.singleOrNull { it.clientAllocationId == unknownSale.second })
            assertEquals(LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED, unknownActive1.state)
            assertNull(gate1.persistedImportSettled(unknownSale.second))

            harness.reopen(witnessOptIn = true, authoritativeReopenOptIn = true)
            val gate2 = checkNotNull(harness.gate)
            val loaded2 = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(gate2.shadowDiscoveryIndexLoad())
            val unknownActive2 = assertNotNull(loaded2.root.activeEntries.singleOrNull { it.clientAllocationId == unknownSale.second })
            assertEquals(LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED, unknownActive2.state)
            assertNull(gate2.persistedImportSettled(unknownSale.second))
            assertNotNull(gate2.persistedImportSettled(knownSale.second))
            assertEquals(4, harness.countOriginalJournalFiles())
        } finally {
            lifetime.deny()
            harness.close()
        }
    }

    /** NON-INDEPENDENT. The checks use actual native originals and an independently queried ledger. */
    @Test
    fun foundingKnownRefundSettlesExactlyOnceAndReopensFromThePinnedIndex(): Unit = runBlocking {
        val h = Harness()
        val lifetime = LocalRetailPhysicalLifetime()
        val unit = DomainId.random()
        val sku = DomainId.random()
        val portion = DomainId.random()
        val cash = DomainId.random()
        val sale = DomainId.random()
        val case = DomainId.random()
        val returned = DomainId.random()
        val quantity = Quantity(unit, 1, 0)

        suspend fun accepted(): LocalAcceptedReturnViewV1 = assertIs<LocalReturnReadResultV1.AcceptedReturns>(
            LocalReturnReadCodec.decode(h.data(LocalReturnReadCodec.request(
                LocalReturnQueryV1.Accepted(sale, case, returned))))).returns.single()
        suspend fun stage(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request)).value
            return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
        }

        try {
            h.install(witnessOptIn = true, authoritativeReopenOptIn = true, enableReturns = true)
            configureSingleSkuBranch(h, unit, sku, DomainId.random(), DomainId.random(), cash,
                openingQuantity = 20L, enableReturns = true)
            val session = h.uiOwner()
            val (recording, allocation, apply) = try {
                completePaidSaleWithSession(h, session, lifetime, unit, sku, portion, cash, sale)
                committed(h.execute(LocalRetailCustomerReceiptCodec.command(OperationId.random(),
                    LocalRetailCustomerReceiptRequestV1(sale, Revision(0), now(), "Africa/Cairo",
                        LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                        listOf(LocalRetailCustomerReceiptPortionV1(portion, quantity))))))
                fun evidence(at: UtcInstant = now()) = LocalCashEvidenceV1(DomainId.random(), at)
                suspend fun write(request: LocalReturnCaseRequestV1): OperationId {
                    val operation = OperationId.random()
                    committed(h.execute(LocalReturnCaseCommandCodecV1.command(operation, request)))
                    return operation
                }
                val claimedAt = now()
                write(LocalReturnCaseRequestV1.Record(case, LocalReturnCaseFactsV1(
                    LocalReturnClaimFactsV1(sale, portion, quantity, null, claimedAt, "synthetic.refund.archive", evidence(claimedAt)),
                    "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND)))
                write(LocalReturnCaseRequestV1.AppendReceiptEvidence(case, Revision(0),
                    LocalReturnCaseReceiptBindingV1(sale, portion, quantity, evidence())))
                val inspected = now()
                val qualified = write(LocalReturnCaseRequestV1.Qualify(case, Revision(1), Revision(0),
                    ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED,
                        evidence(inspected), inspected.canonicalString())))
                write(LocalReturnCaseRequestV1.Accept(case, Revision(2), qualified, Revision(0), Revision(0), returned,
                    LocalReturnDispositionV1.INSPECTED_SELLABLE, evidence()))
                val due = accepted()
                assertEquals(money(1_200), due.due)
                val start = stage(session, LocalRetailPhysicalRequest.Refund(sale, case, returned,
                    due.obligations.single().originalPaymentId))
                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(start, lifetime)).value
                assertEquals(money(1_200), instruction.display.amount)
                val original = instruction.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(
                    LocalRetailObservation.CashPaid(LocalRetailEvidence(DomainId.random(), now()))))
                withTimeout(90_000) {
                    while (true) {
                        val progress = session.retailPhysical.recover(original)
                        if (progress is LocalRetailPhysicalReply.Progress &&
                            progress.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                        delay(50)
                    }
                }
                val fact = assertIs<LocalFinancialReadResultV3.Fact>(LocalFinancialReadCodecV3.decode(h.data(
                    LocalFinancialReadCodecV3.request(LocalFinancialQueryV3.Fact(original, LocalJournalFactPhaseV3.ORIGINAL)))))
                val target = fact.summary.target
                val attempt = assertIs<LocalFinancialReadResultV3.AttemptRecording>(LocalFinancialReadCodecV3.decode(h.data(
                    LocalFinancialReadCodecV3.request(LocalFinancialQueryV3.AttemptRecording(
                        target.kind, target.documentId, target.sessionId, target.attemptId, target.intentOperationId)))))
                val application = stage(session, LocalRetailPhysicalRequest.Apply(original, LocalRetailObservationPhase.ORIGINAL))
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED,
                    assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(application)).value.state)
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(start))
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(application))
                Triple(original, attempt.clientAllocationId, application)
            } finally { session.close() }

            val beforeReopen = checkNotNull(h.gate)
            withTimeout(60_000) {
                while (beforeReopen.persistedImportSettled(allocation) == null) delay(25)
            }
            val retained = checkNotNull(beforeReopen.persistedImportSettled(allocation)).identity
            assertEquals(NativeOriginalDomain.RETAIL_REFUND_V3, retained.domain)
            assertEquals(recording, retained.recordingOperationId)
            assertEquals(money(0), accepted().due)
            assertEquals(money(1_200), accepted().refunded)

            h.reopen(witnessOptIn = true, authoritativeReopenOptIn = true)
            val reopened = checkNotNull(h.gate)
            val root = assertNotNull(reopened.shadowDiscoveryRoot())
            assertEquals(2L, root.totalSettledCount)
            assertTrue(root.activeEntries.none { it.clientAllocationId == allocation })
            assertEquals(retained, reopened.persistedImportSettled(allocation)?.identity)
            val priorOperations = h.totalOperationsCount()
            val delivered = assertIs<LocalPhysicalDelivery.MasterRawRetained>(reopened.redeliverRetainedOriginal(allocation))
            assertEquals(recording, delivered.retention.originalOperationId)
            assertEquals(retained.originalBodyDigest, delivered.retention.originalDigest)
            assertEquals(priorOperations, h.totalOperationsCount())
            for (operation in listOf(recording, apply)) {
                val counts = h.operationCounts(operation)
                assertEquals(4, counts.size)
                assertTrue(counts.values.all { it == 1L })
            }
            assertEquals(money(0), accepted().due)
            assertEquals(money(1_200), accepted().refunded)
            assertEquals(4, h.countOriginalJournalFiles())
        } finally {
            lifetime.deny()
            h.close()
        }
    }

    @Test
    fun enrollingAnotherAccountPreservesFoundingPaymentAndRefundSettlementAndRootedStartAncestry(): Unit = runBlocking {
        val h = Harness()
        val lifetime = LocalRetailPhysicalLifetime()
        val unit = DomainId.random()
        val sku = DomainId.random()
        val portion = DomainId.random()
        val cash = DomainId.random()
        val sale = DomainId.random()
        val case = DomainId.random()
        val returned = DomainId.random()
        val quantity = Quantity(unit, 1, 0)

        suspend fun accepted(): LocalAcceptedReturnViewV1 = assertIs<LocalReturnReadResultV1.AcceptedReturns>(
            LocalReturnReadCodec.decode(h.data(LocalReturnReadCodec.request(
                LocalReturnQueryV1.Accepted(sale, case, returned))))).returns.single()
        suspend fun stage(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
            val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request)).value
            return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared)).value.operationId
        }

        try {
            h.install(witnessOptIn = true, authoritativeReopenOptIn = true, enableReturns = true)
            configureSingleSkuBranch(h, unit, sku, DomainId.random(), DomainId.random(), cash,
                openingQuantity = 20L, enableReturns = true)

            // Enroll a second native account (ACCOUNT count becomes 2) without opening employee-origin
            // or administrator admission; founding KNOWN payment & refund settlement must stay active.
            val secondActor = DomainId.random()
            val secondGrants = setOf(SecurityAction.OPERATION_RESULT_RECOVERY).map { action ->
                PermissionGrant(Permission(action, PermissionVerb.PERFORM), h.scope, GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000), OwnerAccess.OWN_ONLY, secondActor)
            }
            val secondDefinition = LocalAccountProvisioning(secondActor, LocalLoginIdentifier("employee.two"),
                ActivatedLocalPolicy(h.scope, secondActor, Revision(0), secondGrants, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), setOf(h.coordinates.deviceId))
            val original = checkNotNull(h.service).originalLocalClient()
            val enrollRequest = DomainId.random()
            val prepared = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
                original.prepareEmployeeEnrollment(enrollRequest, secondDefinition, true)).value
            val approved = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                original.approveEmployeeEnrollment(prepared, "head.one", "synthetic-head-pass-2026".toCharArray())).value
            assertIs<LocalCredentialAdministrationResult.Applied>(approved.provisionAccount(
                enrollRequest, secondDefinition, "synthetic-employee-pass-2026".toCharArray()))
            val consumedEmployees = assertIs<LocalCompanyAuthorityResult.Value<List<OriginalPhysicalEmployeeEnrollment>>>(
                original.originalConsumedPhysicalEmployees()).value
            assertEquals(1, consumedEmployees.size)
            assertEquals(secondActor, consumedEmployees.single().actorId)

            val session = h.uiOwner()
            val (paymentAllocation, refundAllocation, refundRecording) = try {
                val payment = completePaidSaleWithSession(h, session, lifetime, unit, sku, portion, cash, sale)
                committed(h.execute(LocalRetailCustomerReceiptCodec.command(OperationId.random(),
                    LocalRetailCustomerReceiptRequestV1(sale, Revision(0), now(), "Africa/Cairo",
                        LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                        listOf(LocalRetailCustomerReceiptPortionV1(portion, quantity))))))
                fun evidence(at: UtcInstant = now()) = LocalCashEvidenceV1(DomainId.random(), at)
                suspend fun write(request: LocalReturnCaseRequestV1): OperationId {
                    val operation = OperationId.random()
                    committed(h.execute(LocalReturnCaseCommandCodecV1.command(operation, request)))
                    return operation
                }
                val claimedAt = now()
                write(LocalReturnCaseRequestV1.Record(case, LocalReturnCaseFactsV1(
                    LocalReturnClaimFactsV1(sale, portion, quantity, null, claimedAt, "synthetic.slice2a.refund", evidence(claimedAt)),
                    "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND)))
                write(LocalReturnCaseRequestV1.AppendReceiptEvidence(case, Revision(0),
                    LocalReturnCaseReceiptBindingV1(sale, portion, quantity, evidence())))
                val inspected = now()
                val qualified = write(LocalReturnCaseRequestV1.Qualify(case, Revision(1), Revision(0),
                    ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED,
                        evidence(inspected), inspected.canonicalString())))
                write(LocalReturnCaseRequestV1.Accept(case, Revision(2), qualified, Revision(0), Revision(0), returned,
                    LocalReturnDispositionV1.INSPECTED_SELLABLE, evidence()))
                val due = accepted()
                val start = stage(session, LocalRetailPhysicalRequest.Refund(sale, case, returned,
                    due.obligations.single().originalPaymentId))
                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(start, lifetime)).value
                val refundOriginal = instruction.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(
                    LocalRetailObservation.CashPaid(LocalRetailEvidence(DomainId.random(), now()))))
                withTimeout(90_000) {
                    while (true) {
                        val progress = session.retailPhysical.recover(refundOriginal)
                        if (progress is LocalRetailPhysicalReply.Progress &&
                            progress.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                        delay(50)
                    }
                }
                val fact = assertIs<LocalFinancialReadResultV3.Fact>(LocalFinancialReadCodecV3.decode(h.data(
                    LocalFinancialReadCodecV3.request(LocalFinancialQueryV3.Fact(refundOriginal, LocalJournalFactPhaseV3.ORIGINAL)))))
                val target = fact.summary.target
                val attempt = assertIs<LocalFinancialReadResultV3.AttemptRecording>(LocalFinancialReadCodecV3.decode(h.data(
                    LocalFinancialReadCodecV3.request(LocalFinancialQueryV3.AttemptRecording(
                        target.kind, target.documentId, target.sessionId, target.attemptId, target.intentOperationId)))))
                val application = stage(session, LocalRetailPhysicalRequest.Apply(refundOriginal, LocalRetailObservationPhase.ORIGINAL))
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED,
                    assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(application)).value.state)
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(start))
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(application))
                Triple(payment.second, attempt.clientAllocationId, refundOriginal)
            } finally { session.close() }

            val beforeReopen = checkNotNull(h.gate)
            withTimeout(60_000) {
                while (beforeReopen.persistedImportSettled(paymentAllocation) == null ||
                    beforeReopen.persistedImportSettled(refundAllocation) == null) delay(25)
            }
            val settledPayment = checkNotNull(beforeReopen.persistedImportSettled(paymentAllocation)).identity
            val settledRefund = checkNotNull(beforeReopen.persistedImportSettled(refundAllocation)).identity
            assertEquals(NativeOriginalDomain.RETAIL_PAYMENT_V3, settledPayment.domain)
            assertEquals(NativeOriginalDomain.RETAIL_REFUND_V3, settledRefund.domain)
            assertEquals(refundRecording, settledRefund.recordingOperationId)

            h.reopen(witnessOptIn = true, authoritativeReopenOptIn = true)
            val reopened = checkNotNull(h.gate)
            val reopenedOriginal = checkNotNull(h.service).originalLocalClient()
            val loaded = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(reopened.shadowDiscoveryIndexLoad())
            assertEquals(2L, loaded.root.totalSettledCount)
            assertTrue(loaded.root.activeEntries.isEmpty())
            assertEquals(settledPayment, reopened.persistedImportSettled(paymentAllocation)?.identity)
            assertEquals(settledRefund, reopened.persistedImportSettled(refundAllocation)?.identity)

            // Forged historical Start intentOperationId MUST be refused by rooted Start verification.
            val anchorHead = assertNotNull(loaded.root.anchorObservedHead)
            val anchorRoot = assertNotNull(loaded.root.anchorObservedStateRootDigest)
            val forgedStartQuery = NativeOriginalSettledAncestryQuery(
                scope = h.scope,
                installationId = h.coordinates.installationId,
                installationGenesisDigest = reopenedOriginal.receipt.genesis,
                authorityAssignmentId = h.coordinates.assignmentId,
                authorityDeviceId = h.coordinates.deviceId,
                authorityEpoch = reopenedOriginal.receipt.core.authorityEpoch,
                foundingActorId = h.actor,
                anchorObservedHead = anchorHead,
                anchorObservedStateRootDigest = anchorRoot,
                settledIdentities = listOf(settledRefund.copy(intentOperationId = OperationId.random())),
            )
            assertEquals(
                NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN,
                assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                    reopenedOriginal.verifySettledOriginalAncestry(forgedStartQuery)).reason,
            )
            // Cross-assignment query MUST be refused.
            val crossAssignment = DomainId.random()
            val crossAssignmentQuery = NativeOriginalSettledAncestryQuery(
                scope = h.scope,
                installationId = h.coordinates.installationId,
                installationGenesisDigest = reopenedOriginal.receipt.genesis,
                authorityAssignmentId = crossAssignment,
                authorityDeviceId = h.coordinates.deviceId,
                authorityEpoch = reopenedOriginal.receipt.core.authorityEpoch,
                foundingActorId = h.actor,
                anchorObservedHead = anchorHead,
                anchorObservedStateRootDigest = anchorRoot,
                settledIdentities = listOf(settledRefund.copy(authorityAssignmentId = crossAssignment)),
            )
            assertEquals(
                NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH,
                assertIs<NativeOriginalSettledAncestryVerification.Refused>(
                    reopenedOriginal.verifySettledOriginalAncestry(crossAssignmentQuery)).reason,
            )
        } finally {
            lifetime.deny()
            h.close()
        }
    }

    private suspend fun publish(h: Harness, proposal: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(h.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            h.publications.review(prepared.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(h.publications.approve(
            reviewed, "head.one", "synthetic-head-pass-2026".toCharArray())).value
    }

    private suspend fun configureSingleSkuBranch(
        h: Harness,
        unit: DomainId,
        sku: DomainId,
        warehouse: DomainId,
        drawer: DomainId,
        cash: DomainId,
        openingQuantity: Long,
        enableReturns: Boolean = false,
    ) {
        val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
        val allowance = DomainId.random()
        committed(h.execute(LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), DomainId.random(),
            "synthetic.sealed-archive.opening")))
        suspend fun configure(request: LocalConfigurationRequestV1) = committed(h.execute(MutationRequest(
            OperationId.random(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))
        val company = CompanyScope(h.scope.organizationId, h.scope.companyId)
        val publication = LocalPublishedSkuV1(company, DomainId.random(), sku, DomainId.random(), Revision(1), Revision(1),
            LocalNamesV1("SYNTHETIC-A", "صنف أرشيف"), "SYNTHETIC-A", emptyList(), unit, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(LocalPriceV1(DomainId.random(), Revision(1), null, 0, Quantity(unit, 1, 0), effectiveFrom = effectiveFrom,
                unitPrice = UnitPrice.parse(Currency.EGP, "12"), inclusion = TaxInclusion.EXCLUSIVE,
                tax = TaxSnapshot(DomainId.random(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")))),
            unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            returnPromise = if (enableReturns) LocalRetailReturnPromiseV1(DomainId.random(), Revision(1), "SYNTHETIC",
                "Synthetic return promise", "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14) else null)
        val proposal = CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            publication.publicationId, sku, LocalConfigurationCodec.canonicalPublication(publication))
        configure(LocalConfigurationRequestV1.InstallCompanySku(publish(h, proposal).readNativeCompanySku()))
        if (enableReturns) {
            val rights = LocalPublishedReturnRightsPolicy(company, DomainId.random(), DomainId.random(), Revision(1), "EG",
                "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-08-01", listOf(
                    LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND,
                        LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
                "Synthetic continuing rights", "حقوق اختبار")
            val signedRights = publish(h, rights.toNativeCompanyReturnRightsProposal()).readNativeCompanyReturnRightsPolicy()
            committed(h.execute(LocalReturnRightsActivationCodecV1.activate(OperationId.random(),
                LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(signedRights)))))
        }
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null,
            LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic warehouse", "مخزن"), true)))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(DomainId.random(),
            LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))
        val basis = DomainId.random()
        configure(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(
            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(
                LocalApprovedStockLineV1(allowance, sku, warehouse, Quantity(unit, openingQuantity, 0), money(5_000), false),
            ))))
        committed(h.execute(LocalStockRelationalCommandsV2.opening(OperationId.random(), LocalGoodsReceiptRequest(
            DomainId.random(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
            listOf(LocalGoodsReceiptLine(DomainId.random(), allowance, DomainId.random(), sku, warehouse,
                Quantity(unit, openingQuantity, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000))),
            "synthetic.sealed-archive.opening"))))
        for (cashCommand in listOf(
            LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic archive drawer", Currency.EGP),
            LocalCashRequestV1.ConfigureCustodian(h.actor),
            LocalCashRequestV1.Open(cash, drawer, Revision(0), Revision(0),
                BusinessDate.parseCanonical("2026-08-01"), DomainId.random(), money(10_000),
                LocalCashEvidenceV1(DomainId.random(), now())),
        )) {
            committed(h.execute(LocalSalesCommands.cash(OperationId.random(), cashCommand)))
        }
    }

    private suspend fun completePaidSaleWithSession(
        h: Harness,
        session: BranchUiSession,
        lifetime: LocalRetailPhysicalLifetime,
        unit: DomainId,
        sku: DomainId,
        portion: DomainId,
        cash: DomainId,
        sale: DomainId = DomainId.random(),
    ): Triple<OperationId, DomainId, DomainId> {
        val order = DomainId.random()
        val collection = DomainId.random()
        val captured = captureCashPaymentWithSession(
            h, session, lifetime, unit, sku, portion, cash, order, collection,
            LocalRetailObservation.CashReceived(LocalRetailEvidence(DomainId.random(), now()), money(1_200), money(0)),
        )
        val applyPrepared = assertIs<LocalRetailPhysicalReply.Prepared>(
            session.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(captured.first, LocalRetailObservationPhase.ORIGINAL)))
        val applyId = assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(applyPrepared.value)).value.operationId
        val applied = assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(applyId)).value
        assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.state)
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyId))
        val current = assertIs<LocalCollectionReadResultV1.Collection>(LocalCollectionReadCodec.decode(
            h.data(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(collection))))).value
        val reservation = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(LocalCollectionReadCodec.decode(
            h.data(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(collection)))))
        committed(h.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Finalize(
            order, current.orderRevision, collection, current.collectionRevision, reservation.revision, sale, DomainId.random()))))
        return captured
    }

    private suspend fun captureCashPaymentWithSession(
        h: Harness,
        session: BranchUiSession,
        lifetime: LocalRetailPhysicalLifetime,
        unit: DomainId,
        sku: DomainId,
        portion: DomainId,
        cash: DomainId,
        order: DomainId,
        collection: DomainId,
        observation: LocalRetailObservation,
    ): Triple<OperationId, DomainId, DomainId> {
        h.renewDirectSessionBeforeSale()
        val catalog = LocalConfigurationCodec.decodePage(h.data(ReadRequest(LocalConfigurationProfile.QUERY,
            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))))
        val selection = LocalOrderSelectionV1(LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP,
            checkNotNull(catalog.catalogRevision), listOf(LocalOrderLineV1(DomainId.random(), portion, sku, Quantity(unit, 1, 0))))
        committed(h.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.CreateOrder(order, selection))))
        val cashRevision = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(
            h.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash))))).session.revision
        committed(h.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Begin(
            order, Revision(0), cash, cashRevision, collection, DomainId.random()))))

        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(collection)))
        val start = assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared.value)).value.operationId
        val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(start, lifetime)).value
        val recording = instruction.display.recordingOperationId
        assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(observation))
        withTimeout(90_000) {
            while (true) {
                val progress = session.retailPhysical.recover(recording)
                if (progress is LocalRetailPhysicalReply.Progress && progress.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                delay(50)
            }
        }
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(start))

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
