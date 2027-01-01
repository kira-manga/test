package com.ukkera.pos.sales.store

import androidx.room3.Room
import androidx.sqlite.SQLiteDriver
import com.ukkera.pos.database.*
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlin.test.*
import kotlin.time.Instant

/**
 * Wave 17 Track W17-2 store-level verification:
 * 1. `sales.cash.close.list.read` v1 RBAC enforcement (`CASH_REVIEW` required),
 *    `OPEN`/`CLOSING` exclusion, non-self-review filter, `SUBMITTED_CLOSED` before `REVIEWED`,
 *    `includeReviewed = false`, and `after`/`limit` pagination.
 * 2. `AtomicMasterStore.pullBatch` single-transaction multi-selector pull (`Unchanged` -> `Snapshot`).
 * 3. `LocalCashHandler` emits `PosDiag.warn("sales.cash", "cash_command_rejected", ...)` on rejection.
 */
class Wave17CashCloseListAndPullBatchStoreTest {
    private fun id(n: Int): DomainId =
        DomainId("019ad915-b170-7000-8000-${n.toString().padStart(12, '0')}")

    private val scope = BranchScope(id(1), id(2), id(3))
    private val authority = AuthorityIdentity(id(4), id(5), Revision(1))
    private val managerId = id(10)
    private val cashierAId = id(11)
    private val cashierBId = id(12)
    private val at = UtcInstant(Instant.parse("2026-12-31T12:00:00Z"))
    private val json = Json { ignoreUnknownKeys = true }

    private fun sqliteDriver(): SQLiteDriver =
        Class.forName("androidx.sqlite.driver.bundled.BundledSQLiteDriver")
            .getDeclaredConstructor().newInstance() as SQLiteDriver

    private suspend fun openDatabase(): Pair<MasterRoomDatabase, Path> {
        val dir = Files.createTempDirectory("wave17-sales-store-test-")
        val db = buildDurableRoom(
            Room.databaseBuilder<MasterRoomDatabase>(
                name = dir.resolve("master.db").toString(),
                factory = MasterRoomConstructor::initialize,
            ),
            sqliteDriver(),
        )
        val scopeKey = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}"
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
                recoveryJson = RoomBranchInstallationStorage.recoveryJson(scope),
            ),
        )
        return db to dir
    }

    private suspend fun principalFor(actor: DomainId): LocalEmployeePrincipal {
        val identity = VerifiedLocalIdentity(
            actor, scope, id(900 + actor.value.hashCode().and(0x3f)), id(950),
            SessionGeneration(1), Revision(2), AuthenticationPurpose.INTERACTIVE,
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity = identity
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        return checkNotNull(
            TrustedPrincipalFactory(verifier).authenticateLocal(
                LocalGatewayCredentials(id(999), OpaqueCredential(ByteArray(32) { 7 })),
            ),
        )
    }

    private fun authSource(grantsByActor: Map<DomainId, Set<SecurityAction>>): TransactionAuthorizationSource =
        TransactionAuthorizationSource { rawPrincipal, _ ->
            val p = rawPrincipal as LocalEmployeePrincipal
            val actions = grantsByActor[p.actorId] ?: emptySet()
            AuthorizationSnapshot(
                p.actorId, p.kind, scope, p.sessionId, p.sessionGeneration,
                p.deviceId, p.admissionRevision, Revision(3), true, true, true, AuthenticationPurpose.INTERACTIVE,
                actions.map { action ->
                    val limits = when (action.requiredLimits) {
                        RequiredLimits.NONE -> PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP))
                        RequiredLimits.AMOUNT -> PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(Currency.EGP))
                        RequiredLimits.AMOUNT_AND_PERCENTAGE -> PermissionLimits(Money(Currency.EGP, 10_000_000L), 10_000)
                    }
                    PermissionGrant(
                        Permission(action, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW,
                        limits, if (action.ownerPrivate) OwnerAccess.OWN_ONLY else OwnerAccess.ANY_OWNER,
                    )
                },
            )
        }

    private fun newStore(db: MasterRoomDatabase, auth: TransactionAuthorizationSource): AtomicMasterStore {
        return AtomicMasterStore(
            database = db,
            scope = scope,
            authority = authority,
            handlers = listOf(LocalCashHandler()),
            readHandlers = listOf(LocalCashReadHandler(), LocalCashCloseReadHandler(), LocalCashCloseListReadHandler()),
            authorizationSource = auth,
            runtimeVerifier = object : MasterRuntimeVerifier {
                override suspend fun writer(observation: BranchObservation): RuntimeVerification = RuntimeVerification.VERIFIED
                override suspend fun absentOperation(observation: BranchObservation, identity: OperationIdentity): RuntimeVerification =
                    RuntimeVerification.VERIFIED
            },
            clock = MasterClock { at },
        )
    }

    private suspend fun execCash(store: AtomicMasterStore, actor: LocalEmployeePrincipal, req: LocalCashRequestV1): LocalSalesResultV1 {
        val raw = store.execute(actor, LocalSalesCommands.cash(OperationId.random(), req))
        val reply = raw as? MutationReply.Recorded
            ?: fail("Expected Recorded for $req, got $raw (reason=${(raw as? MutationReply.Deferred)?.reason})")
        return LocalSalesResultCodec.decode(reply.result)
    }

    @Test
    fun cashCloseListReadEnforcesRbacFiltersOpenClosingAndSelfAndSortsSubmittedBeforeReviewed() = runTest {
        val (db, dir) = openDatabase()
        try {
            val allCashActions = setOf(
                SecurityAction.CASH_CONFIGURE,
                SecurityAction.CASH_OPEN,
                SecurityAction.CASH_CLOSE,
                SecurityAction.CASH_READ,
                SecurityAction.CASH_REVIEW,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            )
            val cashierActions = setOf(
                SecurityAction.CASH_OPEN,
                SecurityAction.CASH_CLOSE,
                SecurityAction.CASH_READ,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            )
            val store = newStore(
                db,
                authSource(
                    mapOf(
                        managerId to allCashActions,
                        cashierAId to cashierActions,
                        cashierBId to cashierActions,
                    ),
                ),
            )
            val manager = principalFor(managerId)
            val cashierA = principalFor(cashierAId)
            val cashierB = principalFor(cashierBId)

            val drawer1 = id(101)
            val drawer2 = id(102)
            val drawer3 = id(103)
            val drawer4 = id(104)
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(drawer1, "Front Counter", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(drawer2, "Express Lane", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(drawer3, "Back Desk", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(drawer4, "VIP Desk", Currency.EGP)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureCustodian(managerId)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureCustodian(cashierAId)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureCustodian(cashierBId)))

            val zero = Money(Currency.EGP, 0L)
            fun ev() = LocalCashEvidenceV1(DomainId.random(), at)

            // 1. Manager's own closed shift (must be excluded by non-self-review rule!)
            val managerClosed = id(201)
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.Open(managerClosed, drawer1, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 4, 18)), DomainId.random(), zero, ev())))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.BeginClosing(managerClosed, Revision(0), Revision(0))))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.SubmitClose(managerClosed, Revision(1), zero, ev(), zero)))

            // 2. Cashier A closed shift #1 (older date, reviewed by Manager -> REVIEWED)
            val cashierAReviewed = id(202)
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierA, LocalCashRequestV1.Open(cashierAReviewed, drawer2, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 4, 19)), DomainId.random(), zero, ev())))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierA, LocalCashRequestV1.BeginClosing(cashierAReviewed, Revision(0), Revision(0))))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierA, LocalCashRequestV1.SubmitClose(cashierAReviewed, Revision(1), zero, ev(), zero)))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.Review(cashierAReviewed, Revision(2), ev(), "Checked")))

            // 3. Cashier A closed shift #2 (unreviewed SUBMITTED_CLOSED, newer date)
            val cashierASubmitted = id(203)
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierA, LocalCashRequestV1.Open(cashierASubmitted, drawer2, Revision(2), Revision(2), BusinessDate(LocalDate(2026, 4, 20)), DomainId.random(), zero, ev())))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierA, LocalCashRequestV1.BeginClosing(cashierASubmitted, Revision(0), Revision(0))))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierA, LocalCashRequestV1.SubmitClose(cashierASubmitted, Revision(1), zero, ev(), zero)))

            // 4. Cashier B CLOSING shift (must NEVER appear!)
            val cashierBClosing = id(204)
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierB, LocalCashRequestV1.Open(cashierBClosing, drawer3, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 4, 20)), DomainId.random(), zero, ev())))
            assertIs<LocalSalesResultV1.Applied>(execCash(store, cashierB, LocalCashRequestV1.BeginClosing(cashierBClosing, Revision(0), Revision(0))))

            // 5. Manager OPEN shift on drawer4 (must NEVER appear!)
            val managerOpen = id(205)
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.Open(managerOpen, drawer4, Revision(0), Revision(2), BusinessDate(LocalDate(2026, 4, 20)), DomainId.random(), zero, ev())))

            // RBAC: Cashier A lacks CASH_REVIEW -> AUTHORIZATION_DENIED!
            val deniedReply = assertIs<ReadReply.Unavailable>(
                store.read(cashierA, LocalCashCloseListReadCodec.request()),
            )
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, deniedReply.reason)

            // Manager with CASH_REVIEW sees ONLY Cashier A's SUBMITTED_CLOSED first, then REVIEWED!
            val managerReply = assertIs<ReadReply.Data>(
                store.read(manager, LocalCashCloseListReadCodec.request(LocalCashCloseListQueryV1(includeReviewed = true))),
            )
            val list = LocalCashCloseListReadCodec.decode(managerReply.payload)
            assertEquals(2, list.items.size, "Must exclude OPEN, CLOSING, and manager's own closed shift")
            assertEquals(cashierASubmitted, list.items[0].sessionId)
            assertEquals("SUBMITTED_CLOSED", list.items[0].status)
            assertFalse(list.items[0].reviewed)
            assertEquals("Express Lane", list.items[0].drawerLabel)
            assertEquals(cashierAReviewed, list.items[1].sessionId)
            assertEquals("REVIEWED", list.items[1].status)
            assertTrue(list.items[1].reviewed)
            assertEquals(managerId, list.items[1].reviewerId)
            assertNull(list.nextAfter)

            // includeReviewed = false returns ONLY unreviewed SUBMITTED_CLOSED shifts
            val unreviewedOnly = LocalCashCloseListReadCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(manager, LocalCashCloseListReadCodec.request(LocalCashCloseListQueryV1(includeReviewed = false))),
                ).payload,
            )
            assertEquals(listOf(cashierASubmitted), unreviewedOnly.items.map { it.sessionId })

            // Pagination (limit = 1 -> nextAfter -> page 2)
            val page1 = LocalCashCloseListReadCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(manager, LocalCashCloseListReadCodec.request(LocalCashCloseListQueryV1(limit = 1))),
                ).payload,
            )
            assertEquals(listOf(cashierASubmitted), page1.items.map { it.sessionId })
            assertEquals(cashierASubmitted, page1.nextAfter)
            val page2 = LocalCashCloseListReadCodec.decode(
                assertIs<ReadReply.Data>(
                    store.read(manager, LocalCashCloseListReadCodec.request(LocalCashCloseListQueryV1(after = page1.nextAfter, limit = 1))),
                ).payload,
            )
            assertEquals(listOf(cashierAReviewed), page2.items.map { it.sessionId })
            assertNull(page2.nextAfter)

            // Single-transaction pullBatch: unchanged when no writes, Snapshot when drawer added!
            val reqs = listOf(
                LocalCashReadCodec.request(LocalCashQueryV1.OwnCash),
                LocalCashReadCodec.request(LocalCashQueryV1.Drawers()),
                LocalCashCloseListReadCodec.request(),
            )
            val initialSnap = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(
                store.snapshotBatch(manager, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, reqs),
            )
            assertEquals(3, initialSnap.snapshots.size)
            val pullItems = reqs.zip(initialSnap.snapshots).map { (r, s) -> LocalMasterChangesPullItemV1(r, s.cursor) }

            val unchangedPull = assertIs<LocalMasterChangesPullBatchReplyV1.Results>(
                store.pullBatch(manager, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, pullItems),
            )
            assertEquals(3, unchangedPull.replies.size)
            assertTrue(unchangedPull.replies.all { it is LocalMasterChangesReplyV1.Unchanged })

            // Configure a 5th drawer -> pullBatch sees updated Drawers snapshot while OwnCash & CloseList stay unchanged or advance cleanly
            assertIs<LocalSalesResultV1.Applied>(execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(id(105), "Patio", Currency.EGP)))
            val changedPull = assertIs<LocalMasterChangesPullBatchReplyV1.Results>(
                store.pullBatch(manager, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, pullItems),
            )
            assertEquals(3, changedPull.replies.size)
            assertTrue(changedPull.replies.any { it is LocalMasterChangesReplyV1.Snapshot }, "Modified store must yield Snapshot in pullBatch")

            // Cash diagnostics: duplicate drawer configure emits PosDiag.warn("sales.cash", "cash_command_rejected")
            val shipped = java.util.Collections.synchronizedList(mutableListOf<PosDiagBatchEnvelope>())
            PosDiag.resetForTest(
                testConfig = PosDiagConfig(
                    endpoint = "https://example.invalid/pos-logs/v1/ingest",
                    ingestToken = "test-token",
                    deviceId = "test-dev",
                    sessionId = "sess-w17",
                    appVersion = "test-1.0",
                    platform = "JVM",
                    localConsoleEnabled = false,
                    remoteShippingEnabled = true,
                ),
                testTransport = PosDiagTransport { _, _, bytes ->
                    shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                    202
                },
            )
            val rejected = assertIs<LocalSalesResultV1.Rejected>(
                execCash(store, manager, LocalCashRequestV1.ConfigureDrawer(drawer1, "Duplicate", Currency.EGP)),
            )
            assertEquals(SalesRule.DUPLICATE_SOURCE_ALLOCATION, rejected.rule)
            PosDiag.flushBlockingForTest()
            val cashWarns = synchronized(shipped) { shipped.flatMap { it.events } }
                .filter { it.component == "sales.cash" && it.event == "cash_command_rejected" }
            assertTrue(cashWarns.isNotEmpty(), "Expected PosDiag.warn(sales.cash, cash_command_rejected) on rejection")
            assertEquals("DUPLICATE_SOURCE_ALLOCATION", cashWarns.last().fields["reason"])
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }
}
