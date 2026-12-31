package com.ukkera.pos.inventory.store

import androidx.room3.Room
import androidx.sqlite.SQLiteDriver
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.StockCustody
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
 * Wave 15 Track W1 verification for StockAdminHandler.propose():
 * 1. Ordinary business LocalStockRejected (e.g. WAREHOUSE_UNAVAILABLE, STOCK_MISSING) is
 *    converted into a clean recorded rejection (StreamedMutationDecision.Reject) and NEVER
 *    escalates to STORAGE_UNCERTAIN.
 * 2. Structural/tamper failures in stockUncertainFailures (e.g. STORAGE_INCONSISTENT,
 *    PRODUCER_UNAVAILABLE) are STILL rethrown fail-closed (DeferredReason.STORAGE_UNCERTAIN).
 */
class Wave15StockAdminProposeRejectionTest {
    private fun id(n: Int): DomainId =
        DomainId("019ad916-a160-7000-8000-${n.toString().padStart(12, '0')}")

    private val scope = BranchScope(id(1), id(2), id(3))
    private val authorityIdentity = AuthorityIdentity(id(4), id(5), Revision(1))
    private val actorId = id(10)
    private val skuId = id(20)
    private val unitId = id(21)
    private val warehouseA = id(22)
    private val warehouseB = id(23)
    private val at = UtcInstant(Instant.parse("2026-12-31T12:00:00Z"))

    private fun sqliteDriver(): SQLiteDriver =
        Class.forName("androidx.sqlite.driver.bundled.BundledSQLiteDriver")
            .getDeclaredConstructor().newInstance() as SQLiteDriver

    private suspend fun openDatabase(): Pair<MasterRoomDatabase, Path> {
        val dir = Files.createTempDirectory("wave15-stock-test-")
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
                assignmentId = authorityIdentity.assignmentId.value,
                deviceId = authorityIdentity.deviceId.value,
                epoch = authorityIdentity.epoch.value,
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
                LocalGatewayCredentials(id(903), OpaqueCredential(ByteArray(32) { 9 })),
            ),
        )
    }

    private fun relationalAuthority(
        warehouseLookup: suspend (CommandReadView, DomainId) -> LocalStockWarehouseAuthority? = { _, _ -> null },
    ): LocalStockRelationalAuthorityReader = object : LocalStockRelationalAuthorityReader {
        override suspend fun item(view: CommandReadView, skuId: DomainId): LocalStockItemAuthority? = null
        override suspend fun warehouse(view: CommandReadView, warehouseId: DomainId): LocalStockWarehouseAuthority? =
            warehouseLookup(view, warehouseId)
        override suspend fun receivingBasis(view: CommandReadView, basisId: DomainId): LocalStockReceivingBasis? = null
        override suspend fun openingBasis(view: CommandReadView, basisId: DomainId): LocalStockReceivingBasis? = null
        override suspend fun currentPurchaseOrder(view: CommandReadView, orderId: DomainId): LocalStockApprovedPurchaseOrderV1? = null
        override suspend fun retainedItem(original: RetainedStreamedCommand, skuId: DomainId): LocalStockItemAuthority = error("unused")
        override suspend fun retainedWarehouse(original: RetainedStreamedCommand, warehouseId: DomainId): LocalStockWarehouseAuthority = error("unused")
        override suspend fun retainedBasis(original: RetainedStreamedCommand, basisId: DomainId): LocalStockReceivingBasis = error("unused")
        override suspend fun retainedSerialRegistration(original: RetainedStreamedCommand, serialId: DomainId): LocalStockSerialRegistration? = null
        override suspend fun retainedCountSurplus(original: RetainedStreamedCommand, basisId: DomainId): LocalCountSurplusBasis = error("unused")
        override suspend fun retainedPurchaseOrder(original: RetainedStreamedCommand, orderId: DomainId): LocalStockApprovedPurchaseOrderV1 = error("unused")
        override fun receivingClaims(
            basis: LocalStockReceivingBasis, purchase: LocalStockApprovedPurchaseOrderV1?,
        ): List<StreamedSourceObservationV2.Claim> = emptyList()
    }

    private suspend fun buildStore(
        db: MasterRoomDatabase,
        stockAuthority: LocalStockRelationalAuthorityReader,
    ): Pair<AtomicMasterStore, LocalEmployeePrincipal> {
        val stock = LocalStockRepository(relationalAuthority = stockAuthority)
        val services = LocalStockRelationalServices(stock, stockAuthority)
        val store = AtomicMasterStore(
            database = db,
            scope = scope,
            authority = authorityIdentity,
            handlers = services.commands,
            authorizationSource = TransactionAuthorizationSource { rawPrincipal, _ ->
                val p = rawPrincipal as LocalEmployeePrincipal
                AuthorizationSnapshot(
                    p.actorId, p.kind, scope, p.sessionId, p.sessionGeneration,
                    p.deviceId, p.admissionRevision, Revision(3), true, true, true, AuthenticationPurpose.INTERACTIVE,
                    SecurityAction.entries.map { action ->
                        PermissionGrant(
                            Permission(action, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.ANY_OWNER,
                        )
                    },
                )
            },
            runtimeVerifier = object : MasterRuntimeVerifier {
                override suspend fun writer(observation: BranchObservation): RuntimeVerification = RuntimeVerification.VERIFIED
                override suspend fun absentOperation(observation: BranchObservation, identity: OperationIdentity): RuntimeVerification =
                    RuntimeVerification.VERIFIED
            },
            clock = MasterClock { at },
            stockProjection = LocalStockRelationalCodecV2,
        )
        val p = principal()
        val initReply = store.execute(
            p,
            LocalStockRelationalCommandsV2.initializeFresh(OperationId(id(9001).value), id(9002), "init.fresh"),
        )
        assertIs<MutationReply.Recorded>(initReply, "initializeFresh returned $initReply")
        assertTrue(initReply.committed)
        return store to p
    }

    @Test
    fun businessLocalStockRejectedConvertsToCleanRecordedRejection() = runTest {
        val (db, dir) = openDatabase()
        try {
            // Authority returns null for warehouses -> transferStock throws LocalStockRejected(WAREHOUSE_UNAVAILABLE).
            val (store, p) = buildStore(db, relationalAuthority())

            val transferId = id(301)
            val transferReq = LocalStockRelationalCommandsV2.transfer(
                OperationId(id(300).value),
                LocalWarehouseTransferRequest(
                    transferId = transferId,
                    sourceEventId = id(302),
                    destinationEventId = id(303),
                    source = LocalStockPositionRef(skuId, warehouseA, null, StockCustody.RELEASED),
                    destinationWarehouseId = warehouseB,
                    expectedItemRevision = Revision(1),
                    quantity = Quantity(unitId, 1, 0),
                    reasonCode = "stock.transfer.test",
                ),
            )
            val transferReply = assertIs<MutationReply.Recorded>(store.execute(p, transferReq))
            assertFalse(transferReply.committed)
            assertEquals("stock.warehouse_unavailable", transferReply.code)
            val decodedTransfer = LocalStockCommandCodec.decodeResult(transferReply.result)
            assertEquals(LocalStockResultKind.REJECTED, decodedTransfer.kind)
            assertEquals(transferId, decodedTransfer.documentId)
            assertEquals(LocalStockFailure.WAREHOUSE_UNAVAILABLE, decodedTransfer.failure)

            // Recall on missing SKU -> throws LocalStockRejected(STOCK_MISSING) -> clean recorded rejection.
            val lotId = id(311)
            val recallReq = LocalStockRelationalCommandsV2.recall(
                OperationId(id(310).value),
                LocalLotRecallRequest(skuId, lotId, Revision(1), "stock.recall.test"),
            )
            val recallReply = assertIs<MutationReply.Recorded>(store.execute(p, recallReq))
            assertFalse(recallReply.committed)
            assertEquals("stock.stock_missing", recallReply.code)
            val decodedRecall = LocalStockCommandCodec.decodeResult(recallReply.result)
            assertEquals(LocalStockResultKind.REJECTED, decodedRecall.kind)
            assertEquals(lotId, decodedRecall.documentId)
            assertEquals(LocalStockFailure.STOCK_MISSING, decodedRecall.failure)
        } finally {
            closeDatabase(db, dir)
        }
    }

    @Test
    fun uncertainStockFailureRemainsFailClosedAsStorageUncertain() = runTest {
        val (db, dir) = openDatabase()
        try {
            // Authority throws STORAGE_INCONSISTENT (in stockUncertainFailures) -> MUST remain fail-closed.
            val (store, p) = buildStore(db, relationalAuthority { _, _ ->
                throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
            })

            val transferReq = LocalStockRelationalCommandsV2.transfer(
                OperationId(id(400).value),
                LocalWarehouseTransferRequest(
                    transferId = id(401),
                    sourceEventId = id(402),
                    destinationEventId = id(403),
                    source = LocalStockPositionRef(skuId, warehouseA, null, StockCustody.RELEASED),
                    destinationWarehouseId = warehouseB,
                    expectedItemRevision = Revision(1),
                    quantity = Quantity(unitId, 1, 0),
                    reasonCode = "stock.transfer.inconsistent",
                ),
            )
            val reply = assertIs<MutationReply.Deferred>(store.execute(p, transferReq))
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, reply.reason)
        } finally {
            closeDatabase(db, dir)
        }
    }
}
