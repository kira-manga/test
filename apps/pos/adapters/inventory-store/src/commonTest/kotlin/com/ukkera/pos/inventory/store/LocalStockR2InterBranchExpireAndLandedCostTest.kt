@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandContext
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.LocalMasterLanBusinessRpcKeysV1
import com.ukkera.pos.database.LocalMasterRpcRetainedResultAccessProvider
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.StockQueryV2
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.database.StreamedProducerIdentityV2
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.inventory.CollectionBinding
import com.ukkera.pos.inventory.CollectionExposure
import com.ukkera.pos.inventory.InterBranchTransferDispatch
import com.ukkera.pos.inventory.InterBranchTransferMaster
import com.ukkera.pos.inventory.InterBranchTransferReceipt
import com.ukkera.pos.inventory.InterBranchTransferRoute
import com.ukkera.pos.inventory.InventoryIssueSlice
import com.ukkera.pos.inventory.InventoryPoolProjection
import com.ukkera.pos.inventory.InventoryScope
import com.ukkera.pos.inventory.InventoryValuationProjection
import com.ukkera.pos.inventory.StockAllocation
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.StockOwnership
import com.ukkera.pos.inventory.StockPoolKey
import com.ukkera.pos.inventory.StockPosition
import com.ukkera.pos.inventory.StockPositionKey
import com.ukkera.pos.inventory.ValueIssuePurpose
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalInterBranchRouteAuthorizationV1
import com.ukkera.pos.security.LocalInterBranchRouteMasterV1
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SignedInterBranchRouteAuthorizationV1
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies #859 Inventory R2 wiring and execution:
 * - [LocalStockRelationalCommandsV2.decodeResult] for [LocalStockRelationalCommand.Expire].
 * - [LocalMasterLanBusinessRpcKeysV1] and [LocalStockRelationalServices] LAN_BUSINESS admission for
 *   inter-branch reads/commands, expiry sweep, and landed-cost correction.
 * - [LocalStockRelationalCommand.AdjustReceiptCost] (action 16) wire round-trip, landed-cost
 *   recomputation via `InventoryPlanner.adjustReceiptCost`, `CORRECTION` + `ValueTarget` persistence,
 *   cumulative amendment, replay verification via [requireReceiptPoolBefore], and fail-closed refusals.
 */
class LocalStockR2InterBranchExpireAndLandedCostTest {
    private val orgId = DomainId("10000000-0000-4000-8000-000000000000")
    private val companyId = DomainId("10000000-0000-4000-8000-000000000001")
    private val branchId = DomainId("10000000-0000-4000-8000-000000000002")
    private val otherBranchId = DomainId("10000000-0000-4000-8000-000000000099")
    private val scope = BranchScope(orgId, companyId, branchId)
    private val skuId = DomainId("10000000-0000-4000-8000-000000000003")
    private val warehouseId = DomainId("10000000-0000-4000-8000-000000000004")
    private val destWarehouseId = DomainId("10000000-0000-4000-8000-000000000014")
    private val unitId = DomainId("10000000-0000-4000-8000-000000000005")
    private val actorId = DomainId("10000000-0000-4000-8000-000000000006")
    private val now = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
    private val pool = StockPoolKey(InventoryScope(companyId, branchId), skuId, warehouseId, StockOwnership.CompanyOwned)
    private val positionKey = StockPositionKey(pool, lotId = null, custody = StockCustody.RELEASED, serialId = null)

    private fun qty(n: Long) = Quantity(unitId, n, 0)
    private fun egp(minor: Long) = Money(Currency.EGP, minor)
    private fun digest(tag: String): PayloadDigest = sha256(tag.encodeToByteArray())
    private fun producer(opTag: String, command: CommandKey): StreamedProducerIdentityV2 =
        StreamedProducerIdentityV2(OperationId(opTag), command, actorId, digest("sem-$opTag"))

    private fun relationalRecord(
        key: AggregateKey,
        generation: Revision,
        producer: StreamedProducerIdentityV2,
        previous: StockPreviousWire?,
        body: StockRelationalBody,
        digestTag: String = "${key.kind}:${key.id.value}:${generation.value}",
    ): StockRelationalRecordV2 = StockRelationalRecordV2(
        key = key,
        generation = generation,
        schema = "stock.v2.test",
        payload = StoredBytes(digestTag.encodeToByteArray()),
        digest = digest(digestTag),
        producer = producer,
        previous = previous,
        body = body,
    )

    private val unusedAuthority = object : LocalStockAuthorityReader {
        override suspend fun item(view: CommandReadView, skuId: DomainId): LocalStockItemAuthority? = null
        override suspend fun warehouse(view: CommandReadView, warehouseId: DomainId): LocalStockWarehouseAuthority? = null
        override suspend fun receivingBasis(view: CommandReadView, basisId: DomainId): LocalStockReceivingBasis? = null
        override suspend fun openingBasis(view: CommandReadView, basisId: DomainId): LocalStockReceivingBasis? = null
    }

    @Test
    fun expireCommandEncodesDecodesAndDecodesResultCleanly() {
        val opId = OperationId("40000000-0000-4000-8000-000000000001")
        val sweepId = DomainId("40000000-0000-4000-8000-000000000002")
        val mutation = LocalStockRelationalCommandsV2.expire(opId, sweepId, "stock.expire.sweep")
        assertEquals(LocalStockRelationalProfileV2.COMMAND, mutation.command)
        val decoded = assertIs<LocalStockRelationalCommand.Expire>(LocalStockRelationalCommandsV2.decode(mutation.payload))
        assertEquals(sweepId, decoded.sweepId)
        assertEquals("stock.expire.sweep", decoded.reasonCode)

        val wireResult = stockEncode(StockAdminResultV2Wire(2, sweepId, 2), StockAdminResultV2Wire.serializer())
        val result = LocalStockRelationalCommandsV2.decodeResult(mutation.payload, wireResult)
        assertEquals(LocalStockResultKind.EXPIRED, result.kind)
        assertEquals(sweepId, result.documentId)
        assertEquals(emptyList(), result.items)
        assertNull(result.failure)

        val wrongAction = stockEncode(StockAdminResultV2Wire(2, sweepId, 1), StockAdminResultV2Wire.serializer())
        assertFailsWith<LocalStockRejected> { LocalStockRelationalCommandsV2.decodeResult(mutation.payload, wrongAction) }

        val wrongId = stockEncode(
            StockAdminResultV2Wire(2, DomainId("40000000-0000-4000-8000-000000000099"), 2),
            StockAdminResultV2Wire.serializer(),
        )
        assertFailsWith<LocalStockRejected> { LocalStockRelationalCommandsV2.decodeResult(mutation.payload, wrongId) }
    }

    @Test
    fun lanBusinessAccessAdmitsInterBranchExpireAndLandedCostCommandsAndReads() {
        assertTrue(LocalMasterLanBusinessRpcKeysV1.accepts(LocalStockRelationalQueriesV2.INTER_BRANCH_ROUTE))
        assertTrue(LocalMasterLanBusinessRpcKeysV1.accepts(LocalStockRelationalQueriesV2.INTER_BRANCH_TRANSFER))
        assertTrue(LocalMasterLanBusinessRpcKeysV1.accepts(LocalStockRelationalProfileV2.COMMAND))

        val services = LocalStockRelationalServices(LocalStockRepository(), unusedAuthority)
        val routeRead = services.reads.single { it.key == LocalStockRelationalQueriesV2.INTER_BRANCH_ROUTE }
        val transferRead = services.reads.single { it.key == LocalStockRelationalQueriesV2.INTER_BRANCH_TRANSFER }
        val adminHandler = services.commands.single { it.key == LocalStockRelationalProfileV2.COMMAND }

        val routeId = DomainId("50000000-0000-4000-8000-000000000001")
        val transferId = DomainId("50000000-0000-4000-8000-000000000002")
        val routeQuery = LocalStockRelationalQueriesV2.interBranchRoute(routeId).payload
        val transferQuery = LocalStockRelationalQueriesV2.interBranchTransfer(transferId).payload
        assertTrue(routeRead.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, routeQuery))
        assertFalse(routeRead.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, routeQuery))
        assertTrue(transferRead.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, transferQuery))
        assertFalse(transferRead.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, transferQuery))

        val hexKeyA = "04" + "a".repeat(128)
        val hexKeyB = "04" + "b".repeat(128)
        val hexSig = "c".repeat(128)
        val srcMaster = InterBranchTransferMaster(orgId, companyId, branchId, DomainId("50000000-0000-4000-8000-000000000011"), Revision(1))
        val dstMaster = InterBranchTransferMaster(orgId, companyId, otherBranchId, DomainId("50000000-0000-4000-8000-000000000012"), Revision(1))
        val signedRoute = SignedInterBranchRouteAuthorizationV1(
            authorization = LocalInterBranchRouteAuthorizationV1(
                routeAuthorizationId = routeId,
                rootId = DomainId("50000000-0000-4000-8000-000000000010"),
                rootDocumentDigest = digest("root-doc"),
                source = LocalInterBranchRouteMasterV1(orgId, companyId, branchId, srcMaster.assignmentId, Revision(1), hexKeyA),
                destination = LocalInterBranchRouteMasterV1(orgId, companyId, otherBranchId, dstMaster.assignmentId, Revision(1), hexKeyB),
            ),
            rootSignatureHex = hexSig,
        )
        val dispatchOp = OperationId("50000000-0000-4000-8000-000000000020")
        val receiptOp = OperationId("50000000-0000-4000-8000-000000000021")
        val dispatchFact = InterBranchTransferDispatch(
            transferId = transferId,
            operationId = dispatchOp,
            route = InterBranchTransferRoute(srcMaster, dstMaster),
            sourceWarehouseId = warehouseId,
            destinationWarehouseId = destWarehouseId,
            skuId = skuId,
            lotId = null,
            serialId = null,
            serialRegistrationId = null,
            expiresAt = null,
            quantity = qty(5),
            carryingValue = egp(500),
        )
        val dispatchEvidence = InterBranchTransferEvidenceV1(
            commit = InterBranchTransferCommitV1(
                routeAuthorizationId = routeId,
                journalSequence = JournalSequence(1),
                journalDigest = digest("dispatch-journal"),
                originalActorId = actorId,
                fact = InterBranchTransferFactV1.Dispatched(dispatchFact),
            ),
            signature = hexSig,
        )
        val receiptEvidence = InterBranchTransferEvidenceV1(
            commit = InterBranchTransferCommitV1(
                routeAuthorizationId = routeId,
                journalSequence = JournalSequence(2),
                journalDigest = digest("receipt-journal"),
                originalActorId = actorId,
                fact = InterBranchTransferFactV1.Received(
                    dispatch = dispatchFact,
                    receipt = InterBranchTransferReceipt(
                        transferId = transferId,
                        dispatchOperationId = dispatchOp,
                        operationId = receiptOp,
                        previousOperationId = dispatchOp,
                        revision = Revision(1),
                        accepted = qty(4),
                        acceptedValue = egp(400),
                        totalAccepted = qty(4),
                        totalAcceptedValue = egp(400),
                        finalReceipt = true,
                    ),
                ),
            ),
            signature = hexSig,
        )

        val activateReq = LocalStockRelationalCommandsV2.activateInterBranchRoute(
            OperationId("50000000-0000-4000-8000-000000000031"),
            LocalInterBranchRouteActivationRequest(signedRoute, "stock.inter_branch.route"),
        )
        val dispatchReq = LocalStockRelationalCommandsV2.dispatchInterBranch(
            dispatchOp,
            LocalInterBranchDispatchRequest(
                transferId = transferId,
                routeAuthorizationId = routeId,
                sourceEventId = DomainId("50000000-0000-4000-8000-000000000041"),
                source = LocalStockPositionRef(skuId, warehouseId, null, StockCustody.RELEASED),
                destinationWarehouseId = destWarehouseId,
                expectedItemRevision = Revision(1),
                quantity = qty(5),
                reasonCode = "stock.inter_branch.dispatch",
            ),
        )
        val receiveReq = LocalStockRelationalCommandsV2.receiveInterBranch(
            receiptOp,
            LocalInterBranchReceiveRequest(
                dispatchEvidence = dispatchEvidence,
                destinationEventId = DomainId("50000000-0000-4000-8000-000000000042"),
                expectedRevision = Revision(0),
                expectedItemRevision = Revision(1),
                acceptedQuantity = qty(4),
                finalReceipt = true,
                reasonCode = "stock.inter_branch.receive",
            ),
        )
        val recordReceiptReq = LocalStockRelationalCommandsV2.recordInterBranchReceipt(
            OperationId("50000000-0000-4000-8000-000000000034"),
            LocalInterBranchReceiptObservationRequest(receiptEvidence, Revision(1), "stock.inter_branch.receipt"),
        )
        val settleShortageReq = LocalStockRelationalCommandsV2.settleInterBranchShortage(
            OperationId("50000000-0000-4000-8000-000000000035"),
            LocalInterBranchShortageSettlementRequest(
                transferId = transferId,
                finalReceiptOperationId = receiptOp,
                lossEvidenceId = DomainId("50000000-0000-4000-8000-000000000043"),
                reasonCode = "stock.inter_branch.shortage",
            ),
        )
        val expireReq = LocalStockRelationalCommandsV2.expire(
            OperationId("50000000-0000-4000-8000-000000000036"),
            DomainId("50000000-0000-4000-8000-000000000044"),
            "stock.expire.sweep",
        )
        val adjustCostOp = OperationId("50000000-0000-4000-8000-000000000037")
        val adjustCostReq = LocalStockRelationalCommandsV2.adjustReceiptCost(
            adjustCostOp,
            LocalReceiptCostAdjustmentRequest(
                adjustmentId = DomainId("50000000-0000-4000-8000-000000000045"),
                skuId = skuId,
                warehouseId = warehouseId,
                expectedItemRevision = Revision(2),
                expectedPoolRevision = Revision(3),
                sourceId = DomainId("50000000-0000-4000-8000-000000000046"),
                receiptId = DomainId("50000000-0000-4000-8000-000000000047"),
                targetDelta = egp(200),
                reasonCode = "stock.landed_cost.freight",
            ),
        )

        val lanMutations = listOf(activateReq, dispatchReq, receiveReq, recordReceiptReq, settleShortageReq, expireReq, adjustCostReq)
        for (mutation in lanMutations) {
            assertTrue(
                adminHandler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, mutation.payload),
                "Expected LAN_BUSINESS admission for ${LocalStockRelationalCommandsV2.decode(mutation.payload)}",
            )
            assertFalse(
                adminHandler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, mutation.payload),
                "Expected STOCK_TRANSFERS refusal for ${LocalStockRelationalCommandsV2.decode(mutation.payload)}",
            )
        }

        val retainedProvider = assertIs<LocalMasterRpcRetainedResultAccessProvider>(adminHandler)
        val adjustCtx = CommandContext(
            scope = scope,
            originalActorId = actorId,
            operationId = adjustCostOp,
            key = LocalStockRelationalProfileV2.COMMAND,
            semanticDigest = semanticDigest(scope, actorId, LocalStockRelationalProfileV2.COMMAND, adjustCostReq.payload),
        )
        val requirements = retainedProvider.rpcRetainedResultRequirements(
            LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
            adjustCostReq.payload,
            adjustCtx,
        )
        assertEquals(
            setOf(SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.INVENTORY_COST_READ),
            requirements.map { it.permission.action }.toSet(),
        )
    }

    @Test
    fun adjustReceiptCostUpdatesCarryingValuePersistsCorrectionAndPassesReplayVerification() = runTest {
        val state = buildReceivedAndPartiallyIssuedPool()
        val chargeSourceId = DomainId("60000000-0000-4000-8000-000000000001")
        val adjustment1Id = DomainId("60000000-0000-4000-8000-000000000002")
        val op1 = OperationId("60000000-0000-4000-8000-000000000003")

        val req1 = LocalReceiptCostAdjustmentRequest(
            adjustmentId = adjustment1Id,
            skuId = skuId,
            warehouseId = warehouseId,
            expectedItemRevision = Revision(2),
            expectedPoolRevision = state.currentPool.revision, // Revision(3)
            sourceId = chargeSourceId,
            receiptId = state.receiptSourceId,
            targetDelta = egp(200),
            reasonCode = "stock.landed_cost.freight",
        )
        val encoded1 = LocalStockRelationalCommandsV2.adjustReceiptCost(op1, req1)
        assertTrue(encoded1.payload.copyBytes().decodeToString().startsWith("{\"action\":16,"))
        val decoded1 = assertIs<LocalStockRelationalCommand.AdjustReceiptCost>(LocalStockRelationalCommandsV2.decode(encoded1.payload))
        assertEquals(req1, decoded1.request)

        val plan1 = adjustReceiptCostPlan(decoded1, state.access(op1))

        val decodedResult1 = LocalStockCommandCodec.decodeResult(plan1.result)
        assertEquals(LocalStockResultKind.COST_ADJUSTED, decodedResult1.kind)
        assertEquals(adjustment1Id, decodedResult1.documentId)
        assertEquals(listOf(LocalStockItemVersion(skuId, Revision(3))), decodedResult1.items)

        // Pool: 10 received @ 1000, 4 issued @ 400 (6 remaining @ 600).
        // +200 landed cost -> 6/10 held = +120 (carrying value 600 -> 720), 4/10 consumed = +80.
        val updatedPool1 = assertIs<StockRelationalBody.Pool>(plan1.records.getValue(LocalStockRelationalProfileV2.poolKey(pool))).value
        assertEquals(Revision(4), updatedPool1.revision)
        assertEquals(qty(6), updatedPool1.onHand)
        assertEquals(egp(720), updatedPool1.carryingValue)
        assertEquals(3L, updatedPool1.lastEventOrdinal)

        val corrEventKey1 = stockValueEventKey(pool, adjustment1Id)
        val corrEvent1 = assertIs<StockRelationalBody.ValueEvent>(plan1.records.getValue(corrEventKey1))
        assertEquals(StockValueEventKind.CORRECTION, corrEvent1.event)
        assertEquals(3L, corrEvent1.ordinal)
        assertEquals(qty(0), corrEvent1.quantityDelta)
        assertEquals(egp(200), corrEvent1.originalValueDelta)
        assertEquals(egp(120), corrEvent1.carryingValueDelta)
        assertEquals(0L, corrEvent1.sliceCount)
        assertEquals(null, corrEvent1.issueId)

        val targetBody1 = assertIs<StockRelationalBody.ValueTarget>(
            plan1.records.values.single { it is StockRelationalBody.ValueTarget },
        )
        assertEquals(chargeSourceId, targetBody1.sourceId)
        assertEquals(state.receiveEventKey.id, targetBody1.originalEventId)
        assertEquals(egp(1000), targetBody1.originalValue)
        assertEquals(egp(1200), targetBody1.targetValue)

        val corrDoc1 = stockBody(plan1.documents.single().body, StockCostCorrectionWire.serializer())
        assertEquals(egp(200), corrDoc1.netDelta)
        assertEquals(egp(120), corrDoc1.heldDelta)
        assertEquals(egp(80), corrDoc1.consumedDelta)

        // Apply plan1 to in-memory relational state and confirm replay verification passes.
        state.applyPlan(op1, plan1)
        requireReceiptPoolBefore(state.access(OperationId("60000000-0000-4000-8000-000000000090")), pool, state.currentPool, qty(0))

        // Second cumulative amendment on the same charge source cancels delta back to 0 (720 -> 600).
        val adjustment2Id = DomainId("60000000-0000-4000-8000-000000000012")
        val op2 = OperationId("60000000-0000-4000-8000-000000000013")
        val req2 = LocalReceiptCostAdjustmentRequest(
            adjustmentId = adjustment2Id,
            skuId = skuId,
            warehouseId = warehouseId,
            expectedItemRevision = Revision(3),
            expectedPoolRevision = state.currentPool.revision, // Revision(4)
            sourceId = chargeSourceId,
            receiptId = state.receiptSourceId,
            targetDelta = egp(0),
            reasonCode = "stock.landed_cost.reversal",
        )
        val plan2 = adjustReceiptCostPlan(LocalStockRelationalCommand.AdjustReceiptCost(op2, req2), state.access(op2))

        val updatedPool2 = assertIs<StockRelationalBody.Pool>(plan2.records.getValue(LocalStockRelationalProfileV2.poolKey(pool))).value
        assertEquals(Revision(5), updatedPool2.revision)
        assertEquals(qty(6), updatedPool2.onHand)
        assertEquals(egp(600), updatedPool2.carryingValue)
        assertEquals(4L, updatedPool2.lastEventOrdinal)

        val corrDoc2 = stockBody(plan2.documents.single().body, StockCostCorrectionWire.serializer())
        assertEquals(egp(-200), corrDoc2.netDelta)
        assertEquals(egp(-120), corrDoc2.heldDelta)
        assertEquals(egp(-80), corrDoc2.consumedDelta)

        state.applyPlan(op2, plan2)
        requireReceiptPoolBefore(state.access(OperationId("60000000-0000-4000-8000-000000000091")), pool, state.currentPool, qty(0))
    }

    @Test
    fun adjustReceiptCostRejectsNegativeTotalAcquisitionAndSourceRebinding() = runTest {
        val state = buildReceivedAndPartiallyIssuedPool()
        val chargeSourceId = DomainId("70000000-0000-4000-8000-000000000001")

        // Negative total receipt acquisition (1000 + (-1001) < 0) must be rejected.
        val negOp = OperationId("70000000-0000-4000-8000-000000000002")
        val negReq = LocalReceiptCostAdjustmentRequest(
            adjustmentId = DomainId("70000000-0000-4000-8000-000000000003"),
            skuId = skuId,
            warehouseId = warehouseId,
            expectedItemRevision = Revision(2),
            expectedPoolRevision = state.currentPool.revision,
            sourceId = chargeSourceId,
            receiptId = state.receiptSourceId,
            targetDelta = egp(-1001),
            reasonCode = "stock.landed_cost.over_credit",
        )
        val negFailure = assertFailsWith<LocalStockRejected> {
            adjustReceiptCostPlan(LocalStockRelationalCommand.AdjustReceiptCost(negOp, negReq), state.access(negOp))
        }
        assertEquals(LocalStockFailure.INVALID_QUANTITY, negFailure.failure)

        // Apply valid +100 correction first, then attempt to rebind the same chargeSourceId to a non-matching receiptId.
        val okOp = OperationId("70000000-0000-4000-8000-000000000004")
        val okReq = LocalReceiptCostAdjustmentRequest(
            adjustmentId = DomainId("70000000-0000-4000-8000-000000000005"),
            skuId = skuId,
            warehouseId = warehouseId,
            expectedItemRevision = Revision(2),
            expectedPoolRevision = state.currentPool.revision,
            sourceId = chargeSourceId,
            receiptId = state.receiptSourceId,
            targetDelta = egp(100),
            reasonCode = "stock.landed_cost.freight",
        )
        state.applyPlan(okOp, adjustReceiptCostPlan(LocalStockRelationalCommand.AdjustReceiptCost(okOp, okReq), state.access(okOp)))

        val rebindOp = OperationId("70000000-0000-4000-8000-000000000006")
        val rebindReq = LocalReceiptCostAdjustmentRequest(
            adjustmentId = DomainId("70000000-0000-4000-8000-000000000007"),
            skuId = skuId,
            warehouseId = warehouseId,
            expectedItemRevision = Revision(3),
            expectedPoolRevision = state.currentPool.revision,
            sourceId = chargeSourceId,
            receiptId = DomainId("70000000-0000-4000-8000-000000000099"),
            targetDelta = egp(50),
            reasonCode = "stock.landed_cost.rebind",
        )
        val rebindFailure = assertFailsWith<LocalStockRejected> {
            adjustReceiptCostPlan(LocalStockRelationalCommand.AdjustReceiptCost(rebindOp, rebindReq), state.access(rebindOp))
        }
        assertEquals(LocalStockFailure.ORIGINAL_RECEIPT_REQUIRED, rebindFailure.failure)
    }

    @Test
    fun adjustReceiptCostReconstructsInterBranchProductionAndSupplierReturnLineage() = runTest {
        val normals = linkedMapOf<AggregateKey, StockRelationalRecordV2>()
        val documents = linkedMapOf<AggregateKey, StoredAggregate>()
        val claims = linkedMapOf<ClaimKey, DomainId>()
        val poolValues = mutableListOf<StockRelationalRecordV2>()
        val issueValues = linkedMapOf<DomainId, MutableList<StockRelationalRecordV2>>()

        fun putNormal(r: StockRelationalRecordV2): StockRelationalRecordV2 {
            normals[r.key] = r
            return r
        }

        val actProd = producer("80000000-0000-4000-8000-000000000000", LocalStockRelationalProfileV2.COMMAND)
        putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.activationKey(branchId),
                Revision(1),
                actProd,
                null,
                StockRelationalBody.Activation(
                    migrationId = DomainId("80000000-0000-4000-8000-000000000001"),
                    legacyAggregateCount = 0L,
                    normalizedAggregateCount = 2L,
                    legacyCommitment = digest("empty-legacy-lineage"),
                    sourceProfile = STOCK_FRESH_PROFILE_V2,
                    targetProfile = "local.stock.relational/v2",
                ),
            ),
        )
        claims[LocalStockStoreProfile.itemClaim(skuId)] = skuId
        putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.itemKey(skuId),
                Revision(2),
                actProd,
                StockPreviousWire(OperationId("80000000-0000-4000-8000-000000000090"), Revision(1), digest("item-v1-lineage").value),
                StockRelationalBody.Item(skuId, unitId, scale = 0, serialized = false),
            ),
        )

        var cur = InventoryPoolProjection(pool, Revision(1), qty(0), egp(0), 0)
        var stepNum = 10

        fun addIn(kind: StockValueEventKind, quantity: Long, valueMinor: Long): Pair<DomainId, AggregateKey> {
            val sourceId = DomainId("80000000-0000-4000-8000-${(stepNum++).toString().padStart(12, '0')}")
            val allocId = DomainId("80000000-0000-4000-8000-${(stepNum++).toString().padStart(12, '0')}")
            val prod = producer("80000000-0000-4000-8000-${(stepNum++).toString().padStart(12, '0')}", LocalStockRelationalProfileV2.COMMAND)
            val delta = InventoryValuationProjection.receive(cur, qty(quantity), egp(valueMinor))
            val eventKey = stockValueEventKey(pool, sourceId)
            val eventRow = putNormal(
                relationalRecord(
                    eventKey, Revision(1), prod, null,
                    StockRelationalBody.ValueEvent(
                        pool, sourceId, delta.after.lastEventOrdinal, kind,
                        cur, delta.after, delta.quantity, egp(valueMinor), delta.value, 1L, null,
                    ),
                ),
            )
            val sliceRow = putNormal(
                relationalRecord(
                    stockValueSliceKey(eventKey.id, allocId), Revision(1), prod, null,
                    StockRelationalBody.ValueSlice(pool, sourceId, eventKey.id, delta.after.lastEventOrdinal, null, allocId, qty(quantity), egp(valueMinor)),
                ),
            )
            poolValues += eventRow
            poolValues += sliceRow
            cur = delta.after
            return sourceId to eventKey
        }

        fun addOut(kind: StockValueEventKind, quantity: Long) {
            val sourceId = DomainId("80000000-0000-4000-8000-${(stepNum++).toString().padStart(12, '0')}")
            val allocId = DomainId("80000000-0000-4000-8000-${(stepNum++).toString().padStart(12, '0')}")
            val prod = producer("80000000-0000-4000-8000-${(stepNum++).toString().padStart(12, '0')}", LocalStockRelationalProfileV2.COMMAND)
            val delta = InventoryValuationProjection.issue(cur, qty(quantity))
            val issuedCost = -delta.value
            val eventKey = stockValueEventKey(pool, sourceId)
            val eventRow = putNormal(
                relationalRecord(
                    eventKey, Revision(1), prod, null,
                    StockRelationalBody.ValueEvent(
                        pool, sourceId, delta.after.lastEventOrdinal, kind,
                        cur, delta.after, delta.quantity, -issuedCost, delta.value, 1L, null,
                    ),
                ),
            )
            val sliceRow = putNormal(
                relationalRecord(
                    stockValueSliceKey(eventKey.id, allocId), Revision(1), prod, null,
                    StockRelationalBody.ValueSlice(pool, sourceId, eventKey.id, delta.after.lastEventOrdinal, null, allocId, qty(quantity), issuedCost),
                ),
            )
            poolValues += eventRow
            poolValues += sliceRow
            cur = delta.after
        }

        // Exercise ALL 7 previously unmapped StockValueEventKind lineages alongside RECEIVE:
        val (receiptSourceId, receiveEventKey) = addIn(StockValueEventKind.RECEIVE, 10L, 1_000L)         // onHand=10, value=1000
        addIn(StockValueEventKind.INTER_BRANCH_IN, 2L, 200L)                                             // onHand=12, value=1200
        addOut(StockValueEventKind.INTER_BRANCH_OUT, 2L)                                                 // onHand=10, value=1000
        addIn(StockValueEventKind.PRODUCTION_YIELD, 4L, 400L)                                            // onHand=14, value=1400
        addOut(StockValueEventKind.PRODUCTION_ISSUE, 2L)                                                 // onHand=12, value=1200
        addOut(StockValueEventKind.PRODUCTION_SALE, 2L)                                                  // onHand=10, value=1000
        addOut(StockValueEventKind.SUPPLIER_RETURN_OUT, 2L)                                              // onHand=8,  value=800
        addIn(StockValueEventKind.SUPPLIER_RETURN_REPLACEMENT, 2L, 200L)                                 // onHand=10, value=1000

        val lastProd = producer("80000000-0000-4000-8000-000000000999", LocalStockRelationalProfileV2.COMMAND)
        putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.poolKey(pool), cur.revision, lastProd, null,
                StockRelationalBody.Pool(cur),
            ),
        )
        val positionRow = putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.positionKey(positionKey), Revision(2), lastProd, null,
                StockRelationalBody.Position(StockPosition(positionKey, qty(10))),
            ),
        )
        val state = PoolCostState(
            receiptSourceId = receiptSourceId,
            receiveEventKey = receiveEventKey,
            currentPool = cur,
            normals = normals,
            documents = documents,
            claims = claims,
            poolValues = poolValues,
            issueValues = issueValues,
            positionRow = positionRow,
        )

        val adjOp = OperationId("80000000-0000-4000-8000-000000000801")
        val adjReq = LocalReceiptCostAdjustmentRequest(
            adjustmentId = DomainId("80000000-0000-4000-8000-000000000802"),
            skuId = skuId,
            warehouseId = warehouseId,
            expectedItemRevision = Revision(2),
            expectedPoolRevision = cur.revision,
            sourceId = DomainId("80000000-0000-4000-8000-000000000803"),
            receiptId = receiptSourceId,
            targetDelta = egp(240),
            reasonCode = "stock.landed_cost.mixed_lineage",
        )
        val plan = adjustReceiptCostPlan(LocalStockRelationalCommand.AdjustReceiptCost(adjOp, adjReq), state.access(adjOp))
        val corrDoc = stockBody(plan.documents.single().body, StockCostCorrectionWire.serializer())
        // Value conservation: heldDelta + consumedDelta == netDelta (240 minor).
        assertEquals(egp(240), corrDoc.netDelta)
        assertEquals(240L, corrDoc.heldDelta.minor + corrDoc.consumedDelta.minor)
        assertTrue(corrDoc.heldDelta.minor > 0L)
        assertTrue(corrDoc.consumedDelta.minor > 0L)
        val updatedPool = assertIs<StockRelationalBody.Pool>(plan.records.getValue(LocalStockRelationalProfileV2.poolKey(pool))).value
        assertEquals(qty(10), updatedPool.onHand)
        assertEquals(egp(1_000L + corrDoc.heldDelta.minor), updatedPool.carryingValue)

        state.applyPlan(adjOp, plan)
        requireReceiptPoolBefore(state.access(OperationId("80000000-0000-4000-8000-000000000804")), pool, state.currentPool, qty(0))
    }

    private inner class PoolCostState(
        val receiptSourceId: DomainId,
        val receiveEventKey: AggregateKey,
        var currentPool: InventoryPoolProjection,
        val normals: MutableMap<AggregateKey, StockRelationalRecordV2>,
        val documents: MutableMap<AggregateKey, StoredAggregate>,
        val claims: MutableMap<ClaimKey, DomainId>,
        val poolValues: MutableList<StockRelationalRecordV2>,
        val issueValues: MutableMap<DomainId, MutableList<StockRelationalRecordV2>>,
        val positionRow: StockRelationalRecordV2,
    ) {
        fun access(opId: OperationId): StockReceiptAccess = object : StockReceiptAccess {
            override val scope: BranchScope get() = this@LocalStockR2InterBranchExpireAndLandedCostTest.scope
            override val operationId: OperationId get() = opId
            override val actorId: DomainId get() = this@LocalStockR2InterBranchExpireAndLandedCostTest.actorId
            override val now: UtcInstant get() = this@LocalStockR2InterBranchExpireAndLandedCostTest.now
            override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? = normals[key]
            override suspend fun document(key: AggregateKey): StoredAggregate? = documents[key]
            override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
            override suspend fun current(stamp: LocalStockSourceStamp) = Unit
            override suspend fun absent(key: AggregateKey) = Unit
            override suspend fun arrivalV2NegativeProfile(): Boolean = false
            override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
                when (query) {
                    is StockQueryV2.SkuPositions, is StockQueryV2.Positions -> consume(positionRow)
                    is StockQueryV2.PoolValues -> for (row in poolValues) consume(row)
                    is StockQueryV2.IssueValues -> for (row in issueValues[query.issueId].orEmpty()) consume(row)
                    else -> error("Unexpected query: $query")
                }
            }
        }

        fun applyPlan(opId: OperationId, plan: StockReceiptPlan) {
            val prod = producer(opId.value, LocalStockRelationalProfileV2.COMMAND)
            for ((key, body) in plan.records) {
                val existing = normals[key]
                val nextGen = (existing?.generation ?: Revision(0)).next()
                val prev = existing?.let { StockPreviousWire(it.producer.operationId, it.generation, it.digest.value) }
                val row = relationalRecord(key, nextGen, prod, prev, body)
                normals[key] = row
                when (body) {
                    is StockRelationalBody.Pool -> currentPool = body.value
                    is StockRelationalBody.ValueEvent -> poolValues += row
                    is StockRelationalBody.ValueTarget -> {
                        poolValues.removeAll { it.key == key }
                        poolValues += row
                    }
                    else -> Unit
                }
            }
            for ((claimKey, owner) in plan.claims) {
                claims[claimKey] = owner
            }
            val wireProd = StockProducerWire(
                operationId = opId,
                command = LocalStockRelationalProfileV2.COMMAND.name,
                version = LocalStockRelationalProfileV2.COMMAND.version,
                actorId = actorId,
                digest = digest("sem-${opId.value}").value,
            )
            for (doc in plan.documents) {
                val payload = stockRecord(scope, doc.key, null, wireProd, doc.body)
                documents[doc.key] = StoredAggregate(
                    key = doc.key,
                    revision = Revision(1),
                    schema = stockSchema(doc.key.kind, doc.body),
                    payload = payload,
                    digest = sha256(payload.copyBytes()),
                )
            }
        }
    }

    private fun buildReceivedAndPartiallyIssuedPool(): PoolCostState {
        val normals = linkedMapOf<AggregateKey, StockRelationalRecordV2>()
        val documents = linkedMapOf<AggregateKey, StoredAggregate>()
        val claims = linkedMapOf<ClaimKey, DomainId>()
        val poolValues = mutableListOf<StockRelationalRecordV2>()
        val issueValues = linkedMapOf<DomainId, MutableList<StockRelationalRecordV2>>()

        fun putNormal(r: StockRelationalRecordV2): StockRelationalRecordV2 {
            normals[r.key] = r
            return r
        }

        val actProd = producer("20000000-0000-4000-8000-000000000000", LocalStockRelationalProfileV2.COMMAND)
        putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.activationKey(branchId),
                Revision(1),
                actProd,
                null,
                StockRelationalBody.Activation(
                    migrationId = DomainId("20000000-0000-4000-8000-000000000001"),
                    legacyAggregateCount = 0L,
                    normalizedAggregateCount = 2L,
                    legacyCommitment = digest("empty-legacy"),
                    sourceProfile = STOCK_FRESH_PROFILE_V2,
                    targetProfile = "local.stock.relational/v2",
                ),
            ),
        )
        claims[LocalStockStoreProfile.itemClaim(skuId)] = skuId
        putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.itemKey(skuId),
                Revision(2),
                actProd,
                StockPreviousWire(OperationId("20000000-0000-4000-8000-000000000090"), Revision(1), digest("item-v1").value),
                StockRelationalBody.Item(skuId, unitId, scale = 0, serialized = false),
            ),
        )

        // Event 1: RECEIVE 10 units @ 1000 minor
        val seed = InventoryPoolProjection(pool, Revision(1), qty(0), egp(0), 0)
        val recvSource = DomainId("20000000-0000-4000-8000-000000000010")
        val recvAlloc = DomainId("20000000-0000-4000-8000-000000000011")
        val recvProd = producer("20000000-0000-4000-8000-000000000012", LocalStockRelationalProfileV2.COMMAND)
        val recvDelta = InventoryValuationProjection.receive(seed, qty(10), egp(1000))
        val recvEventKey = stockValueEventKey(pool, recvSource)
        val recvEvent = putNormal(
            relationalRecord(
                recvEventKey,
                Revision(1),
                recvProd,
                null,
                StockRelationalBody.ValueEvent(
                    pool, recvSource, 1L, StockValueEventKind.RECEIVE,
                    seed, recvDelta.after, recvDelta.quantity, egp(1000), recvDelta.value, 1L, null,
                ),
            ),
        )
        val recvSlice = putNormal(
            relationalRecord(
                stockValueSliceKey(recvEventKey.id, recvAlloc),
                Revision(1),
                recvProd,
                null,
                StockRelationalBody.ValueSlice(pool, recvSource, recvEventKey.id, 1L, null, recvAlloc, qty(10), egp(1000)),
            ),
        )

        // Event 2: RETAIL ISSUE 4 units @ 400 minor -> 6 units @ 600 minor remaining
        val issueId = DomainId("20000000-0000-4000-8000-000000000020")
        val issueAlloc = DomainId("20000000-0000-4000-8000-000000000021")
        val issueProd = producer("20000000-0000-4000-8000-000000000022", LocalStockRelationalProfileV2.COLLECTION_COMMAND)
        claims[LocalStockStoreProfile.sourceClaim(issueId)] = issueId
        val binding = CollectionBinding(
            DomainId("20000000-0000-4000-8000-000000000023"),
            Revision(1),
            DomainId("20000000-0000-4000-8000-000000000024"),
            actorId,
            CollectionExposure.PAID,
        )
        putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.issueKey(issueId),
                Revision(1),
                issueProd,
                null,
                StockRelationalBody.Issue(
                    LocalStockIssueHeader(
                        issueId,
                        DomainId("20000000-0000-4000-8000-000000000025"),
                        binding,
                        ValueIssuePurpose.RETAIL,
                        Revision(1),
                        1L,
                        egp(400),
                        null,
                        emptyList(),
                        emptyList(),
                        null,
                    ),
                ),
            ),
        )
        val issueSliceRow = putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.issueSliceKey(issueId, issueAlloc),
                Revision(1),
                issueProd,
                null,
                StockRelationalBody.IssueSlice(
                    InventoryIssueSlice(
                        issueId,
                        StockAllocation(issueAlloc, DomainId("20000000-0000-4000-8000-000000000026"), positionKey, qty(4)),
                        egp(400),
                        qty(0),
                    ),
                ),
            ),
        )
        val issueDelta = InventoryValuationProjection.issue(recvDelta.after, qty(4))
        val issueEventKey = stockValueEventKey(pool, issueId)
        val issueEventRow = putNormal(
            relationalRecord(
                issueEventKey,
                Revision(1),
                issueProd,
                null,
                StockRelationalBody.ValueEvent(
                    pool, issueId, 2L, StockValueEventKind.ISSUE,
                    recvDelta.after, issueDelta.after, issueDelta.quantity, egp(-400), issueDelta.value, 1L, issueId,
                ),
            ),
        )
        val issueValueSliceRow = putNormal(
            relationalRecord(
                stockValueSliceKey(issueEventKey.id, issueAlloc),
                Revision(1),
                issueProd,
                null,
                StockRelationalBody.ValueSlice(pool, issueId, issueEventKey.id, 2L, issueId, issueAlloc, qty(4), egp(400)),
            ),
        )
        issueValues[issueId] = mutableListOf(issueSliceRow, issueEventRow, issueValueSliceRow)

        poolValues += issueSliceRow
        poolValues += recvEvent
        poolValues += recvSlice
        poolValues += issueEventRow
        poolValues += issueValueSliceRow

        val currentPool = issueDelta.after
        putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.poolKey(pool),
                currentPool.revision,
                issueProd,
                StockPreviousWire(recvProd.operationId, recvDelta.after.revision, digest("pool-prev").value),
                StockRelationalBody.Pool(currentPool),
            ),
        )
        val positionRow = putNormal(
            relationalRecord(
                LocalStockRelationalProfileV2.positionKey(positionKey),
                Revision(2),
                issueProd,
                StockPreviousWire(recvProd.operationId, Revision(1), digest("pos-prev").value),
                StockRelationalBody.Position(StockPosition(positionKey, qty(6))),
            ),
        )
        return PoolCostState(
            receiptSourceId = recvSource,
            receiveEventKey = recvEventKey,
            currentPool = currentPool,
            normals = normals,
            documents = documents,
            claims = claims,
            poolValues = poolValues,
            issueValues = issueValues,
            positionRow = positionRow,
        )
    }
}
