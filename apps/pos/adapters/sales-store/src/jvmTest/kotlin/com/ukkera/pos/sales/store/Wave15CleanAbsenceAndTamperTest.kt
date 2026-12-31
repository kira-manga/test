package com.ukkera.pos.sales.store

import androidx.room3.Room
import androidx.sqlite.SQLiteDriver
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Instant

/**
 * Wave 15 Track W1 verification:
 * 1. Cleanly absent business preconditions (unconfigured custodian, missing drawer, missing order,
 *    missing cash session, missing return intake/claim/case) return clean typed business refusals
 *    and NEVER escape into STORAGE_UNCERTAIN / Runtime.halt(70).
 * 2. Tampered partial rows (deleted aggregate with surviving unique claim or companion row) STILL
 *    fail closed with IllegalStateException("sales.source.incomplete") / DeferredReason.STORAGE_UNCERTAIN.
 * 3. LocalCollectionStockRpcAccess accepts both STOCK_REQUIRED and SOURCE_REQUIRED for
 *    "sales.stock.unavailable".
 */
class Wave15CleanAbsenceAndTamperTest {
    private fun id(n: Int): DomainId =
        DomainId("019ad915-a150-7000-8000-${n.toString().padStart(12, '0')}")

    private val scope = BranchScope(id(1), id(2), id(3))
    private val authority = AuthorityIdentity(id(4), id(5), Revision(1))
    private val actorId = id(10)
    private val unitId = id(20)
    private val itemId = id(21)
    private val at = UtcInstant(Instant.parse("2026-12-31T12:00:00Z"))

    private fun sqliteDriver(): SQLiteDriver =
        Class.forName("androidx.sqlite.driver.bundled.BundledSQLiteDriver")
            .getDeclaredConstructor().newInstance() as SQLiteDriver

    private suspend fun openDatabase(): Pair<MasterRoomDatabase, Path> {
        val dir = Files.createTempDirectory("wave15-sales-test-")
        val db = buildDurableRoom(
            Room.databaseBuilder<MasterRoomDatabase>(
                name = dir.resolve("master.db").toString(),
                factory = MasterRoomConstructor::initialize,
            ),
            sqliteDriver(),
        )
        val scopeKey = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}"
        val recoveryJson = RoomBranchInstallationStorage.recoveryJson(scope)
        db.facts().insertBranch(
            BranchRow(
                scope = scopeKey,
                assignmentId = authority.assignmentId.value,
                deviceId = authority.deviceId.value,
                epoch = authority.epoch.value,
                revision = 0L,
                sequence = 0L,
                journalHash = "0".repeat(64),
                writable = true,
                recoveryJson = recoveryJson,
            ),
        )
        return db to dir
    }

    private fun closeDatabase(db: MasterRoomDatabase, dir: Path) {
        db.close()
        dir.toFile().deleteRecursively()
    }

    private suspend fun principal(): LocalEmployeePrincipal {
        val identity = VerifiedLocalIdentity(
            actorId, scope, id(901), id(902), SessionGeneration(1), Revision(2), AuthenticationPurpose.INTERACTIVE,
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity = identity
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        return checkNotNull(
            TrustedPrincipalFactory(verifier).authenticateLocal(
                LocalGatewayCredentials(id(903), OpaqueCredential(ByteArray(32) { 5 })),
            ),
        )
    }

    private fun allowAllAuth(): TransactionAuthorizationSource = TransactionAuthorizationSource { rawPrincipal, _ ->
        val p = rawPrincipal as LocalEmployeePrincipal
        AuthorizationSnapshot(
            p.actorId, p.kind, scope, p.sessionId, p.sessionGeneration,
            p.deviceId, p.admissionRevision, Revision(3), true, true, true, AuthenticationPurpose.INTERACTIVE,
            SecurityAction.entries.map { action ->
                val limits = when (action.requiredLimits) {
                    RequiredLimits.NONE -> PermissionLimits()
                    RequiredLimits.AMOUNT -> PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP))
                    RequiredLimits.AMOUNT_AND_PERCENTAGE -> PermissionLimits(
                        maximumAmount = Money(Currency.EGP, 1_000_000),
                        maximumPercentageBasisPoints = 10_000,
                    )
                }
                PermissionGrant(
                    Permission(action, PermissionVerb.PERFORM),
                    scope,
                    GrantEffect.ALLOW,
                    limits,
                    OwnerAccess.ANY_OWNER,
                )
            },
        )
    }

    private val verifiedRuntime = object : MasterRuntimeVerifier {
        override suspend fun writer(observation: BranchObservation): RuntimeVerification = RuntimeVerification.VERIFIED
        override suspend fun absentOperation(observation: BranchObservation, identity: OperationIdentity): RuntimeVerification =
            RuntimeVerification.VERIFIED
    }

    private val stubQuotes = object : TransactionSalesStockQuoteSource {
        override suspend fun currentNormalized(view: CommandReadView, selection: LocalOrderSelectionV1): PreparedSalesQuote? = null
        override suspend fun requireOriginalNormalized(
            sources: LocalCommerceOriginalSources, selection: LocalOrderSelectionV1, actual: LocalSalesQuotedOrder,
        ): Set<RecoveryResourceKey> = emptySet()
        override suspend fun observeReservationAuthority(
            view: CommandReadView, lines: List<LocalStockAllocationRequest>,
        ): Set<RecoveryResourceKey> = emptySet()
        override suspend fun requireOriginalReservationAuthority(
            sources: LocalCommerceOriginalSources, line: LocalStockDemandLine,
        ): Set<RecoveryResourceKey> = emptySet()
    }

    private val stubFoodSource = object : TransactionFoodStockSource {
        override suspend fun prepareActivity(view: CommandReadView, activity: LocalSalesActivity): PreparedFoodActivityAdmission =
            PreparedFoodActivityAdmission(sourceEnabled = true, recoveryResources = emptySet())
        override suspend fun requireOriginalActivity(sources: LocalCommerceOriginalSources, activity: LocalSalesActivity): Set<RecoveryResourceKey> =
            emptySet()
        override suspend fun requireOriginalHistorical(sources: LocalCommerceOriginalSources, snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> =
            emptySet()
        override suspend fun requireOriginalCurrentForSend(sources: LocalCommerceOriginalSources, snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey> =
            emptySet()
        override suspend fun requireOriginalQuote(
            sources: LocalCommerceOriginalSources, activity: LocalSalesActivity, service: LocalFoodServiceV1,
            catalogRevision: Revision, selections: List<LocalFoodPortionSelectionV1>, quoted: LocalFoodQuotedBatchV1,
        ): Set<RecoveryResourceKey> = emptySet()
        override fun requireLegacyRecipe(snapshot: LocalFoodRecipeSnapshotV1, scope: BranchScope) = Unit
        override suspend fun prepareSelectionPreview(
            view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
            catalogRevision: Revision, portions: List<LocalFoodPortionSelectionV1>,
        ): PreparedFoodSelectionPreviewV1? = null
        override suspend fun prepare(
            view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
            catalogRevision: Revision, portions: List<LocalFoodPortionSelectionV1>,
        ): PreparedFoodRecipeBatchV1? = null
        override suspend fun currentForSend(view: CommandReadView, snapshot: LocalFoodRecipeSnapshotV1): Boolean = true
        override suspend fun requireHistorical(view: CommandReadView, snapshot: LocalFoodRecipeSnapshotV1) = Unit
        override suspend fun prepareKitchenExecution(
            view: CommandReadView, activity: LocalSalesActivity, service: LocalFoodServiceV1,
            snapshots: List<LocalFoodRecipeSnapshotV1>,
        ): PreparedMutationAdmissionRestriction? = null
        override suspend fun observeReservationAuthority(
            view: CommandReadView, lines: List<LocalStockAllocationRequest>,
        ): Set<RecoveryResourceKey> = emptySet()
        override suspend fun requireOriginalReservationAuthority(
            sources: LocalCommerceOriginalSources, line: LocalStockDemandLine,
        ): Set<RecoveryResourceKey> = emptySet()
    }

    private suspend fun buildStore(db: MasterRoomDatabase): Pair<AtomicMasterStore, LocalEmployeePrincipal> {
        val stock = LocalStockRepository()
        val stockAdmin = LocalStockRelationalServices(stock, UnavailableLocalStockAuthority).commands
        val handlers: List<MasterCommandHandler> = stockAdmin + listOf(
            LocalCashHandler(),
            LocalOrderHandler { _, _ -> null },
            LocalCollectionStockHandler(stock, UnavailableLocalStockAuthority, stubQuotes),
            LocalFoodStockHandler(stock, UnavailableLocalStockAuthority, stubFoodSource),
            LocalReturnHandler(
                policySource = TransactionSalesReturnPolicySource { _, _ -> null },
                recordingCapacity = TransactionSalesRecordingCapacity { _, _ -> null },
            ),
            LocalReturnCaseHandler(),
            LocalReturnStockHandler(stock, UnavailableLocalStockAuthority),
            LocalJournalCollectionHandler(
                stock = stock,
                tenderSource = TransactionSalesTenderSource { _, _, _ -> null },
            ),
            LocalJournalReturnHandler(stock = stock),
            LocalRetailSupervisorHandler(stock = stock),
        )
        val store = AtomicMasterStore(
            database = db,
            scope = scope,
            authority = authority,
            handlers = handlers,
            authorizationSource = allowAllAuth(),
            runtimeVerifier = verifiedRuntime,
            clock = MasterClock { at },
            stockProjection = LocalStockRelationalCodecV2,
        )
        val p = principal()
        // Initialize fresh normalized stock so streaming stock/commerce handlers can run.
        val initOp = OperationId(id(9001).value)
        val initReply = store.execute(p, LocalStockRelationalCommandsV2.initializeFresh(initOp, id(9002), "init.fresh"))
        assertIs<MutationReply.Recorded>(initReply, "initializeFresh returned $initReply")
        assertTrue(initReply.committed, "initializeFresh should commit")
        return store to p
    }

    private fun sampleSelection(): LocalOrderSelectionV1 = LocalOrderSelectionV1(
        activity = LocalSalesActivity.SUPERMARKET,
        channel = LocalSalesChannel.COUNTER,
        currency = Currency.EGP,
        expectedCatalogRevision = Revision(1),
        lines = listOf(LocalOrderLineV1(id(301), id(302), itemId, Quantity(unitId, 1, 0))),
    )

    @Test
    fun cleanAbsenceReturnsTypedBusinessRefusalsAndNeverStorageUncertain() = runTest {
        val (db, dir) = openDatabase()
        try {
            val (store, p) = buildStore(db)

            // 1. LocalCollectionStockHandler: CreateOrder with unconfigured custodian -> sales.stock.unavailable / SOURCE_REQUIRED
            val createOrderReq = MutationRequest(
                OperationId(id(101).value),
                StockStreamingCommandsV2.COLLECTION,
                LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CreateOrder(id(201), sampleSelection())),
            )
            val createOrderReply = assertIs<MutationReply.Recorded>(store.execute(p, createOrderReq))
            assertFalse(createOrderReply.committed)
            assertEquals("sales.stock.unavailable", createOrderReply.code)
            assertEquals(
                LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED),
                LocalSalesResultCodec.decode(createOrderReply.result),
            )

            // 2. LocalCollectionStockHandler: AtomicCounterCheckout with missing order -> Deferred(AUTHORIZATION_DENIED) (no amount to bind), NEVER STORAGE_UNCERTAIN
            val atomicReq = MutationRequest(
                OperationId(id(102).value),
                StockStreamingCommandsV2.COLLECTION,
                LocalCollectionStockCodecV2.encode(
                    LocalCollectionStockRequestV2.AtomicCounterCheckout(
                        orderId = id(202),
                        expectedOrderRevision = Revision(0),
                        sessionId = id(203),
                        expectedSessionRevision = Revision(0),
                        collectionId = id(204),
                        reservationId = id(205),
                        saleId = id(206),
                        issueId = id(207),
                    ),
                ),
            )
            val atomicReply = assertIs<MutationReply.Deferred>(store.execute(p, atomicReq))
            assertNotEquals(DeferredReason.STORAGE_UNCERTAIN, atomicReply.reason)

            // 2b. LocalCollectionStockHandler: CancelOrder with missing order -> sales.stock.unavailable / SOURCE_REQUIRED
            val cancelMissingOrderReq = MutationRequest(
                OperationId(id(112).value),
                StockStreamingCommandsV2.COLLECTION,
                LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CancelOrder(id(202), Revision(0))),
            )
            val cancelMissingOrderReply = assertIs<MutationReply.Recorded>(store.execute(p, cancelMissingOrderReq))
            assertFalse(cancelMissingOrderReply.committed)
            assertEquals("sales.stock.unavailable", cancelMissingOrderReply.code)
            assertEquals(
                LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED),
                LocalSalesResultCodec.decode(cancelMissingOrderReply.result),
            )

            // 3. LocalOrderHandler: Create with unconfigured custodian -> sales.profile_unavailable / SOURCE_REQUIRED
            val legacyOrderReq = MutationRequest(
                OperationId(id(103).value),
                LocalSalesStoreProfile.ORDER_COMMAND,
                LocalOrderCommandCodec.encode(LocalOrderRequestV1.Create(id(208), sampleSelection())),
            )
            val legacyOrderReply = assertIs<MutationReply.Recorded>(store.execute(p, legacyOrderReq))
            assertFalse(legacyOrderReply.committed)
            assertEquals("sales.profile_unavailable", legacyOrderReply.code)
            assertEquals(
                LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED),
                LocalSalesResultCodec.decode(legacyOrderReply.result),
            )

            // 4. LocalFoodStockHandler: ActivityProtected draft with unconfigured custodian -> Deferred(CURRENT_SOURCE_UNAVAILABLE), NOT STORAGE_UNCERTAIN
            val foodDraftReq = MutationRequest(
                OperationId(id(104).value),
                StockStreamingCommandsV2.FOOD,
                LocalFoodStockCodecV2.encode(
                    LocalFoodStockRequestV2.ActivityProtected(
                        LocalFoodDraftCreateV1(id(209), LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "T-1")),
                    ),
                ),
            )
            val foodDraftReply = assertIs<MutationReply.Deferred>(store.execute(p, foodDraftReq))
            assertEquals(DeferredReason.CURRENT_SOURCE_UNAVAILABLE, foodDraftReply.reason)

            // 5. LocalCashHandler.open with configured custodian but missing drawer -> sales.profile_unavailable / SOURCE_REQUIRED
            val configCustodianReq = MutationRequest(
                OperationId(id(105).value),
                LocalSalesStoreProfile.CASH_COMMAND,
                LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureCustodian(actorId)),
            )
            val configReply = assertIs<MutationReply.Recorded>(store.execute(p, configCustodianReq))
            assertTrue(configReply.committed)

            val openMissingDrawerReq = MutationRequest(
                OperationId(id(106).value),
                LocalSalesStoreProfile.CASH_COMMAND,
                LocalCashCommandCodec.encode(
                    LocalCashRequestV1.Open(
                        sessionId = id(210),
                        drawerId = id(211),
                        expectedDrawerRevision = Revision(0),
                        expectedCustodianRevision = Revision(0),
                        businessDate = BusinessDate.parseCanonical("2026-12-31"),
                        openingSourceId = id(212),
                        opening = Money(Currency.EGP, 10_000),
                        evidence = LocalCashEvidenceV1(id(213), at),
                    ),
                ),
            )
            val openReply = assertIs<MutationReply.Recorded>(store.execute(p, openMissingDrawerReq))
            assertFalse(openReply.committed)
            assertEquals("sales.profile_unavailable", openReply.code)
            assertEquals(
                LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED),
                LocalSalesResultCodec.decode(openReply.result),
            )

            // 6. LocalReturnHandler: BindClaim with missing intake -> sales.profile_unavailable / SOURCE_REQUIRED
            val bindReturnReq = MutationRequest(
                OperationId(id(107).value),
                LocalSalesStoreProfile.RETURN_COMMAND,
                LocalReturnCommandCodec.encode(LocalReturnRequestV1.BindClaim(id(214), Revision(0), Revision(0))),
            )
            val bindReturnReply = assertIs<MutationReply.Recorded>(store.execute(p, bindReturnReq))
            assertFalse(bindReturnReply.committed)
            assertEquals("sales.profile_unavailable", bindReturnReply.code)
            assertEquals(
                LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED),
                LocalSalesResultCodec.decode(bindReturnReply.result),
            )

            // 7. LocalReturnCaseHandler: Qualify with missing case -> sales.return_case.refused / SOURCE_REQUIRED
            val qualifyCaseReq = MutationRequest(
                OperationId(id(108).value),
                LocalReturnCaseProfileV1.COMMAND,
                LocalReturnCaseCommandCodecV1.encode(LocalReturnCaseRequestV1.Qualify(id(215), Revision(0))),
            )
            val qualifyCaseReply = assertIs<MutationReply.Recorded>(store.execute(p, qualifyCaseReq))
            assertFalse(qualifyCaseReply.committed)
            assertEquals("sales.return_case.refused", qualifyCaseReply.code)
            assertEquals(
                LocalReturnCaseResultV1.Refused("SOURCE_REQUIRED"),
                LocalReturnCaseCommandCodecV1.decodeResult(qualifyCaseReply.result),
            )

            // 8. LocalRetailSupervisorHandler: Review with missing original fact -> sales.journal.not_available
            val reviewReq = MutationRequest(
                OperationId(id(109).value),
                LocalRetailSupervisorCodecV1.COMMAND,
                LocalRetailSupervisorCodecV1.encode(LocalRetailSupervisorRequestV1.Review(OperationId(id(216).value))),
            )
            val reviewReply = assertIs<MutationReply.Recorded>(store.execute(p, reviewReq))
            assertFalse(reviewReply.committed)
            assertEquals("sales.journal.not_available", reviewReply.code)
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun tamperedPartialRowWithSurvivingClaimStillFailsClosedAsStorageUncertain() = runTest {
        val (db, dir) = openDatabase()
        try {
            val (store, p) = buildStore(db)
            val scopeKey = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}"

            // Tamper 1: orphan configuredClaim for actorId without CUSTODIAN_KIND aggregate row -> STORAGE_UNCERTAIN
            val custodianClaim = configuredClaim(LocalSalesStoreProfile.CUSTODIAN_KIND, actorId)
            db.facts().insertClaim(ClaimRow(scopeKey, custodianClaim.namespace, custodianClaim.key, actorId.value))

            val createOrderReq = MutationRequest(
                OperationId(id(501).value),
                StockStreamingCommandsV2.COLLECTION,
                LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CreateOrder(id(601), sampleSelection())),
            )
            val tamperCustodianReply = assertIs<MutationReply.Deferred>(store.execute(p, createOrderReq))
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, tamperCustodianReply.reason)

            // Tamper 2: orphan unique("order", orderId) claim without ORDER_KIND aggregate row -> STORAGE_UNCERTAIN
            val tamperedOrderId = id(602)
            val orderClaim = LocalSalesStoreProfile.unique("order", tamperedOrderId)
            db.facts().insertClaim(ClaimRow(scopeKey, orderClaim.namespace, orderClaim.key, tamperedOrderId.value))

            val cancelTamperedOrderReq = MutationRequest(
                OperationId(id(502).value),
                StockStreamingCommandsV2.COLLECTION,
                LocalCollectionStockCodecV2.encode(LocalCollectionStockRequestV2.CancelOrder(tamperedOrderId, Revision(0))),
            )
            val tamperOrderReply = assertIs<MutationReply.Deferred>(store.execute(p, cancelTamperedOrderReq))
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, tamperOrderReply.reason)

            // Tamper 3: orphan return-case claim without CASE row -> STORAGE_UNCERTAIN
            val tamperedCaseId = id(603)
            val caseClaim = LocalReturnCaseProfileV1.source("case", tamperedCaseId)
            db.facts().insertClaim(ClaimRow(scopeKey, caseClaim.namespace, caseClaim.key, actorId.value))

            val qualifyTamperedCaseReq = MutationRequest(
                OperationId(id(503).value),
                LocalReturnCaseProfileV1.COMMAND,
                LocalReturnCaseCommandCodecV1.encode(LocalReturnCaseRequestV1.Qualify(tamperedCaseId, Revision(0))),
            )
            val tamperCaseReply = assertIs<MutationReply.Deferred>(store.execute(p, qualifyTamperedCaseReq))
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, tamperCaseReply.reason)
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun collectionStockRpcAccessAcceptsSourceRequiredUnavailableRefusal() = runTest {
        val stock = LocalStockRepository()
        val req = LocalCollectionStockRequestV2.CreateOrder(id(701), sampleSelection())
        val normalized = LocalCollectionStockCodecV2.encode(req)
        val opId = OperationId(id(702).value)
        val digest = semanticDigest(scope, actorId, StockStreamingCommandsV2.COLLECTION, normalized)
        val context = CommandContext(scope, actorId, opId, StockStreamingCommandsV2.COLLECTION, digest)

        for (reason in listOf(LocalSalesUnavailable.STOCK_REQUIRED, LocalSalesUnavailable.SOURCE_REQUIRED)) {
            val encodedResult = LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(reason))
            val evidence = RetainedCommandEvidence(
                scope = scope,
                operationId = opId,
                originalActorId = actorId,
                command = StockStreamingCommandsV2.COLLECTION,
                assignmentId = authority.assignmentId,
                authorityEpoch = authority.epoch,
                sequence = JournalSequence(1),
                recordedAt = at,
                authenticationId = id(703),
                policyRevision = Revision(1),
                semanticDigest = digest,
                code = "sales.stock.unavailable",
                normalized = normalized,
                result = encodedResult,
                resultHash = sha256(encodedResult.copyBytes()),
                previousJournalHash = sha256("prev".encodeToByteArray()),
                journalHash = sha256("curr".encodeToByteArray()),
                aggregateWrites = emptyList(),
                claimChanges = emptyList(),
                jobs = emptyList(),
            )
            val emptyView = object : CommandReadView {
                override val scope: BranchScope get() = this@Wave15CleanAbsenceAndTamperTest.scope
                override suspend fun aggregate(key: AggregateKey): StoredAggregate? = null
                override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage =
                    AggregateKeyPage(emptyList(), null)
                override suspend fun claim(key: ClaimKey): DomainId? = null
                override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage =
                    ClaimKeyPage(emptyList(), null)
                override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = null
            }
            val requirements = localCollectionStockRpcOriginalRequirements(
                stock, normalized, RetainedOriginalV2.Legacy(evidence), emptyView, context,
            )
            assertNotNull(requirements, "Expected RPC access to accept sales.stock.unavailable with $reason")
            assertEquals(1, requirements.size)
        }
    }
}
