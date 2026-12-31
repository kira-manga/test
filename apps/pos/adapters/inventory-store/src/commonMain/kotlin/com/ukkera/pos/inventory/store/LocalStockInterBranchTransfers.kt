package com.ukkera.pos.inventory.store

import com.ukkera.pos.catalog.StockTracking
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.Serializable

/**
 * Trusted process-composition authority for cross-branch stock transfers on an installed Master.
 * Both [localMaster] and [companyRoot] MUST come from this Master's own verified native custody,
 * never from a request payload or peer announcement.
 */
public interface LocalStockInterBranchAuthority {
    public val localMaster: InterBranchTransferMaster
    public val companyRoot: OriginalCompanyRootIdentityV1
    public fun verifyRouteAuthorization(signed: SignedInterBranchRouteAuthorizationV1): Boolean
    public fun verifyCommitSignature(writerPublicKeyHex: String, message: ByteArray, signatureHex: String): Boolean
}

public class NativeLocalStockInterBranchAuthority(
    override val localMaster: InterBranchTransferMaster,
    override val companyRoot: OriginalCompanyRootIdentityV1,
) : LocalStockInterBranchAuthority {
    override fun verifyRouteAuthorization(signed: SignedInterBranchRouteAuthorizationV1): Boolean =
        InterBranchTransferSignatureVerifierV1.verifyRouteAuthorization(
            signed, companyRoot.copyRootPublicKeyBytes(), companyRoot.rootId, companyRoot.rootDocumentDigest,
        )

    override fun verifyCommitSignature(writerPublicKeyHex: String, message: ByteArray, signatureHex: String): Boolean =
        InterBranchTransferSignatureVerifierV1.verifyCommitSignature(writerPublicKeyHex, message, signatureHex)
}

public enum class LocalInterBranchTransferRole { SOURCE, DESTINATION }

public enum class LocalInterBranchResultKind {
    ROUTE_ACTIVATED,
    DISPATCHED,
    RECEIVED,
    RECEIPT_RECORDED,
    SHORTAGE_SETTLED,
}

public data class LocalInterBranchResultV1(
    public val kind: LocalInterBranchResultKind,
    public val documentId: DomainId,
    public val revision: Revision,
)

@Serializable
public data class LocalInterBranchRouteActivationRequest(
    public val signedRoute: SignedInterBranchRouteAuthorizationV1,
    public val reasonCode: String,
) {
    init {
        localStockReason(reasonCode)
    }
}

public data class LocalInterBranchDispatchRequest(
    public val transferId: DomainId,
    public val routeAuthorizationId: DomainId,
    public val sourceEventId: DomainId,
    public val source: LocalStockPositionRef,
    public val destinationWarehouseId: DomainId,
    public val expectedItemRevision: Revision,
    public val quantity: Quantity,
    public val reasonCode: String,
) {
    init {
        localStockCheck(transferId != routeAuthorizationId && transferId != sourceEventId &&
            expectedItemRevision.value >= 1L && quantity.scaled > 0L)
        localStockReason(reasonCode)
    }
}

public data class LocalInterBranchReceiveRequest(
    public val dispatchEvidence: InterBranchTransferEvidenceV1,
    public val destinationEventId: DomainId,
    public val expectedRevision: Revision,
    public val expectedItemRevision: Revision?,
    public val acceptedQuantity: Quantity,
    public val finalReceipt: Boolean,
    public val reasonCode: String,
) {
    init {
        localStockCheck(expectedRevision.value >= 0L && (expectedItemRevision == null || expectedItemRevision.value >= 1L) &&
            acceptedQuantity.scaled >= 0L && (acceptedQuantity.scaled > 0L || finalReceipt))
        localStockReason(reasonCode)
    }
}

public data class LocalInterBranchReceiptObservationRequest(
    public val receiptEvidence: InterBranchTransferEvidenceV1,
    public val expectedRevision: Revision,
    public val reasonCode: String,
) {
    init {
        localStockCheck(expectedRevision.value >= 0L)
        localStockReason(reasonCode)
    }
}

public data class LocalInterBranchShortageSettlementRequest(
    public val transferId: DomainId,
    public val finalReceiptOperationId: OperationId,
    public val lossEvidenceId: DomainId,
    public val reasonCode: String,
) {
    init {
        localStockCheck(transferId != lossEvidenceId)
        localStockReason(reasonCode)
    }
}

public data class LocalInterBranchRouteViewV1(
    public val signedRoute: SignedInterBranchRouteAuthorizationV1,
    public val activatedBy: DomainId,
    public val activatedAt: UtcInstant,
    public val storageRevision: Revision,
)

/**
 * Verified current inter-branch transfer view read from this Master's committed store.
 * The commit envelopes ([dispatchCommit], [latestReceiptCommit], [shortageCommit]) carry the
 * actual committed journal sequence and journal digest so the Master can sign canonical export
 * evidence with its native target key after commit.
 */
public data class LocalInterBranchTransferViewV1(
    public val role: LocalInterBranchTransferRole,
    public val routeAuthorizationId: DomainId,
    public val dispatch: InterBranchTransferDispatch,
    public val latestReceipt: InterBranchTransferReceipt?,
    public val recordedLoss: InterBranchShortageLoss?,
    public val accepted: Quantity,
    public val acceptedValue: Money,
    public val inTransit: Quantity,
    public val inTransitValue: Money,
    public val storageRevision: Revision,
    public val dispatchCommit: InterBranchTransferCommitV1?,
    public val latestReceiptCommit: InterBranchTransferCommitV1?,
    public val shortageCommit: InterBranchTransferCommitV1?,
)

internal const val STOCK_INTER_BRANCH_EFFECT_V2: String = "local.stock.v2.inter-branch"

@Serializable
internal data class StockInterBranchRouteDocumentWire(
    val format: Int,
    val signedRoute: SignedInterBranchRouteAuthorizationV1,
    val activatedBy: DomainId,
    val activatedAt: UtcInstant,
    val reasonCode: String,
)

@Serializable
internal data class StockInterBranchResultWire(
    val format: Int,
    val action: Int,
    val id: DomainId,
    val revision: Revision,
)

@Serializable
internal data class StockInterBranchDispatchRequestWire(
    val transferId: DomainId,
    val routeAuthorizationId: DomainId,
    val sourceEventId: DomainId,
    val source: StockPositionRefWire,
    val destinationWarehouseId: DomainId,
    val expectedItemRevision: Revision,
    val quantity: Quantity,
    val reasonCode: String,
) {
    fun restore(): LocalInterBranchDispatchRequest = LocalInterBranchDispatchRequest(
        transferId, routeAuthorizationId, sourceEventId, source.restore(),
        destinationWarehouseId, expectedItemRevision, quantity, reasonCode,
    )

    companion object {
        fun from(value: LocalInterBranchDispatchRequest): StockInterBranchDispatchRequestWire =
            StockInterBranchDispatchRequestWire(
                value.transferId, value.routeAuthorizationId, value.sourceEventId,
                StockPositionRefWire.from(value.source), value.destinationWarehouseId,
                value.expectedItemRevision, value.quantity, value.reasonCode,
            )
    }
}

@Serializable
internal data class StockInterBranchReceiveRequestWire(
    val dispatchEvidence: InterBranchTransferEvidenceV1,
    val destinationEventId: DomainId,
    val expectedRevision: Revision,
    val expectedItemRevision: Revision?,
    val acceptedQuantity: Quantity,
    val finalReceipt: Boolean,
    val reasonCode: String,
) {
    fun restore(): LocalInterBranchReceiveRequest = LocalInterBranchReceiveRequest(
        dispatchEvidence, destinationEventId, expectedRevision, expectedItemRevision,
        acceptedQuantity, finalReceipt, reasonCode,
    )

    companion object {
        fun from(value: LocalInterBranchReceiveRequest): StockInterBranchReceiveRequestWire =
            StockInterBranchReceiveRequestWire(
                value.dispatchEvidence, value.destinationEventId, value.expectedRevision,
                value.expectedItemRevision, value.acceptedQuantity, value.finalReceipt, value.reasonCode,
            )
    }
}

@Serializable
internal data class StockInterBranchReceiptObservationWire(
    val receiptEvidence: InterBranchTransferEvidenceV1,
    val expectedRevision: Revision,
    val reasonCode: String,
) {
    fun restore(): LocalInterBranchReceiptObservationRequest =
        LocalInterBranchReceiptObservationRequest(receiptEvidence, expectedRevision, reasonCode)

    companion object {
        fun from(value: LocalInterBranchReceiptObservationRequest): StockInterBranchReceiptObservationWire =
            StockInterBranchReceiptObservationWire(value.receiptEvidence, value.expectedRevision, value.reasonCode)
    }
}

@Serializable
internal data class StockInterBranchShortageSettlementWire(
    val transferId: DomainId,
    val finalReceiptOperationId: OperationId,
    val lossEvidenceId: DomainId,
    val reasonCode: String,
) {
    fun restore(): LocalInterBranchShortageSettlementRequest =
        LocalInterBranchShortageSettlementRequest(transferId, finalReceiptOperationId, lossEvidenceId, reasonCode)

    companion object {
        fun from(value: LocalInterBranchShortageSettlementRequest): StockInterBranchShortageSettlementWire =
            StockInterBranchShortageSettlementWire(value.transferId, value.finalReceiptOperationId, value.lossEvidenceId, value.reasonCode)
    }
}

@Serializable
internal data class StockInterBranchRequestV2Wire(
    val action: Int,
    val operationId: OperationId,
    val routeActivation: LocalInterBranchRouteActivationRequest? = null,
    val dispatch: StockInterBranchDispatchRequestWire? = null,
    val receive: StockInterBranchReceiveRequestWire? = null,
    val receiptObservation: StockInterBranchReceiptObservationWire? = null,
    val shortageSettlement: StockInterBranchShortageSettlementWire? = null,
) {
    fun restore(): LocalStockRelationalCommand = when (action) {
        11 -> {
            localStockCheck(routeActivation != null && dispatch == null && receive == null && receiptObservation == null && shortageSettlement == null)
            LocalStockRelationalCommand.ActivateInterBranchRoute(operationId, checkNotNull(routeActivation))
        }
        12 -> {
            localStockCheck(routeActivation == null && dispatch != null && receive == null && receiptObservation == null && shortageSettlement == null)
            LocalStockRelationalCommand.DispatchInterBranch(operationId, checkNotNull(dispatch).restore())
        }
        13 -> {
            localStockCheck(routeActivation == null && dispatch == null && receive != null && receiptObservation == null && shortageSettlement == null)
            LocalStockRelationalCommand.ReceiveInterBranch(operationId, checkNotNull(receive).restore())
        }
        14 -> {
            localStockCheck(routeActivation == null && dispatch == null && receive == null && receiptObservation != null && shortageSettlement == null)
            LocalStockRelationalCommand.RecordInterBranchReceipt(operationId, checkNotNull(receiptObservation).restore())
        }
        15 -> {
            localStockCheck(routeActivation == null && dispatch == null && receive == null && receiptObservation == null && shortageSettlement != null)
            LocalStockRelationalCommand.SettleInterBranchShortage(operationId, checkNotNull(shortageSettlement).restore())
        }
        else -> inconsistentStock()
    }
}

private fun LocalInterBranchRouteMasterV1.toDomainMaster(): InterBranchTransferMaster =
    InterBranchTransferMaster(organizationId, companyId, branchId, assignmentId, authorityEpoch)

private fun LocalInterBranchRouteAuthorizationV1.toDomainRoute(): InterBranchTransferRoute =
    InterBranchTransferRoute(source.toDomainMaster(), destination.toDomainMaster())

private fun interBranchRouteTrust(
    routeAuth: LocalInterBranchRouteAuthorizationV1,
    interBranch: LocalStockInterBranchAuthority,
): InterBranchTransferSignatureTrust = InterBranchTransferSignatureTrust { authId, route, writer, message, signature ->
    if (authId != routeAuth.routeAuthorizationId || route != routeAuth.toDomainRoute()) return@InterBranchTransferSignatureTrust false
    val keyHex = when (writer) {
        routeAuth.source.toDomainMaster() -> routeAuth.source.targetPublicKeyHex
        routeAuth.destination.toDomainMaster() -> routeAuth.destination.targetPublicKeyHex
        else -> return@InterBranchTransferSignatureTrust false
    }
    interBranch.verifyCommitSignature(keyHex, message, signature)
}

@Serializable
internal data class StockInterBranchTransferDocumentV2Wire(
    val format: Int,
    val role: String,
    val routeAuthorizationId: DomainId,
    val dispatch: InterBranchTransferDispatch,
    val receipts: List<InterBranchTransferReceipt>,
    val recordedLoss: InterBranchShortageLoss?,
    val dispatchEventId: DomainId?,
    val dispatchCommitOperationId: OperationId?,
    val latestReceiptCommitOperationId: OperationId?,
    val shortageCommitOperationId: OperationId?,
    val updatedBy: DomainId,
    val updatedAt: UtcInstant,
    val reasonCode: String,
) {
    fun restoreRole(): LocalInterBranchTransferRole = when (role) {
        "SOURCE" -> LocalInterBranchTransferRole.SOURCE
        "DESTINATION" -> LocalInterBranchTransferRole.DESTINATION
        else -> inconsistentStock()
    }

    fun restoreState(): InterBranchTransferState {
        localStockCheck(format == 1 && receipts.size <= 64)
        var state = InterBranchTransferState.fromDispatch(dispatch)
        for (receipt in receipts) {
            state = state.applyReceipt(dispatch.route.destination, receipt)
        }
        if (recordedLoss != null) {
            state = state.applyLoss(dispatch.route.source, recordedLoss)
        }
        return state
    }
}

private fun interBranchResult(action: Int, id: DomainId, revision: Revision): StoredBytes =
    stockEncode(StockInterBranchResultWire(1, action, id, revision), StockInterBranchResultWire.serializer())

internal fun decodeInterBranchResult(request: LocalStockRelationalCommand, result: StoredBytes): LocalInterBranchResultV1 {
    val wire = stockDecode(result, StockInterBranchResultWire.serializer())
    localStockCheck(wire.format == 1)
    val expectedAction = when (request) {
        is LocalStockRelationalCommand.ActivateInterBranchRoute -> 11
        is LocalStockRelationalCommand.DispatchInterBranch -> 12
        is LocalStockRelationalCommand.ReceiveInterBranch -> 13
        is LocalStockRelationalCommand.RecordInterBranchReceipt -> 14
        is LocalStockRelationalCommand.SettleInterBranchShortage -> 15
        else -> inconsistentStock()
    }
    localStockCheck(wire.action == expectedAction)
    val kind = when (wire.action) {
        11 -> LocalInterBranchResultKind.ROUTE_ACTIVATED
        12 -> LocalInterBranchResultKind.DISPATCHED
        13 -> LocalInterBranchResultKind.RECEIVED
        14 -> LocalInterBranchResultKind.RECEIPT_RECORDED
        15 -> LocalInterBranchResultKind.SHORTAGE_SETTLED
        else -> inconsistentStock()
    }
    return LocalInterBranchResultV1(kind, wire.id, wire.revision)
}

private suspend fun loadVerifiedRoute(
    read: StockReceiptAccess,
    interBranch: LocalStockInterBranchAuthority,
    routeAuthorizationId: DomainId,
): LocalInterBranchRouteAuthorizationV1 {
    val key = AggregateKey(LocalStockStoreProfile.INTER_BRANCH_ROUTE_DOCUMENT, routeAuthorizationId)
    val row = read.document(key) ?: throw LocalStockRejected(LocalStockFailure.AUTHORITY_UNAVAILABLE)
    localStockCheck(read.claim(LocalStockStoreProfile.documentClaim(routeAuthorizationId)) == routeAuthorizationId)
    val doc = stockBody(stockRecord(row, read.scope).body, StockInterBranchRouteDocumentWire.serializer())
    localStockCheck(doc.format == 1 && doc.signedRoute.authorization.routeAuthorizationId == routeAuthorizationId)
    localStockCheck(interBranch.verifyRouteAuthorization(doc.signedRoute), LocalStockFailure.AUTHORITY_UNAVAILABLE)
    val auth = doc.signedRoute.authorization
    val local = interBranch.localMaster
    localStockCheck(
        local.organizationId == read.scope.organizationId &&
            local.companyId == read.scope.companyId &&
            local.branchId == read.scope.branchId &&
            (auth.source.toDomainMaster() == local || auth.destination.toDomainMaster() == local),
        LocalStockFailure.WRONG_SCOPE,
    )
    return auth
}

private suspend fun activateInterBranchRoutePlan(
    command: LocalStockRelationalCommand.ActivateInterBranchRoute,
    read: StockReceiptAccess,
    interBranch: LocalStockInterBranchAuthority,
): StockReceiptPlan {
    localStockCheck(command.operationId == read.operationId)
    val activation = read.normal(LocalStockRelationalProfileV2.activationKey(read.scope.branchId)) ?: unavailableProducer()
    localStockCheck(activation.body is StockRelationalBody.Activation && stockActivationShape(activation.body))
    val signed = command.request.signedRoute
    val auth = signed.authorization
    localStockCheck(interBranch.verifyRouteAuthorization(signed), LocalStockFailure.AUTHORITY_UNAVAILABLE)
    val local = interBranch.localMaster
    localStockCheck(
        local.organizationId == read.scope.organizationId &&
            local.companyId == read.scope.companyId &&
            local.branchId == read.scope.branchId &&
            (auth.source.toDomainMaster() == local || auth.destination.toDomainMaster() == local),
        LocalStockFailure.WRONG_SCOPE,
    )
    val documentKey = AggregateKey(LocalStockStoreProfile.INTER_BRANCH_ROUTE_DOCUMENT, auth.routeAuthorizationId)
    localStockCheck(
        read.document(documentKey) == null &&
            read.claim(LocalStockStoreProfile.documentClaim(auth.routeAuthorizationId)) == null,
        LocalStockFailure.SOURCE_ALREADY_USED,
    )
    if (read.enforcesBulkOpeningReceiptReservation(auth.routeAuthorizationId)) {
        localStockCheck(
            read.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(auth.routeAuthorizationId)) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
    }
    val doc = StockInterBranchRouteDocumentWire(1, signed, read.actorId, read.now, command.request.reasonCode)
    val resources = setOf(RecoveryResourceKey(RecoveryResourceKind.STOCK, auth.routeAuthorizationId))
    return StockReceiptPlan(
        records = emptyMap(),
        documents = listOf(ReceiptDocumentDraft(documentKey, null, stockBody(doc, StockInterBranchRouteDocumentWire.serializer()))),
        claims = mapOf(LocalStockStoreProfile.documentClaim(auth.routeAuthorizationId) to auth.routeAuthorizationId),
        companionResources = resources,
        result = interBranchResult(11, auth.routeAuthorizationId, Revision(1)),
        deadline = null,
    )
}

private suspend fun dispatchInterBranchPlan(
    command: LocalStockRelationalCommand.DispatchInterBranch,
    read: StockReceiptAccess,
    interBranch: LocalStockInterBranchAuthority,
    sourceWarehouse: LocalStockWarehouseAuthority,
): StockReceiptPlan {
    localStockCheck(command.operationId == read.operationId)
    val input = command.request
    val activation = read.normal(LocalStockRelationalProfileV2.activationKey(read.scope.branchId)) ?: unavailableProducer()
    localStockCheck(activation.body is StockRelationalBody.Activation && stockActivationShape(activation.body))
    val routeAuth = loadVerifiedRoute(read, interBranch, input.routeAuthorizationId)
    val route = routeAuth.toDomainRoute()
    localStockCheck(route.source == interBranch.localMaster, LocalStockFailure.WRONG_SCOPE)
    val sourceKey = input.source.inScope(read.scope)
    localStockCheck(
        sourceKey.pool.ownership == StockOwnership.CompanyOwned && sourceKey.custody == StockCustody.RELEASED,
        LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE,
    )
    localStockCheck(
        sourceWarehouse.scope == read.scope && sourceWarehouse.warehouseId == sourceKey.pool.warehouseId && sourceWarehouse.active &&
            sourceWarehouse.sources.size in 1..16 && sourceWarehouse.sources.map { it.key }.distinct().size == sourceWarehouse.sources.size,
        LocalStockFailure.WAREHOUSE_UNAVAILABLE,
    )
    for (stamp in sourceWarehouse.sources) read.current(stamp)
    val documentKey = AggregateKey(LocalStockStoreProfile.INTER_BRANCH_TRANSFER_DOCUMENT, input.transferId)
    localStockCheck(
        read.document(documentKey) == null &&
            read.claim(LocalStockStoreProfile.documentClaim(input.transferId)) == null &&
            read.claim(LocalStockStoreProfile.sourceClaim(input.sourceEventId)) == null,
        LocalStockFailure.SOURCE_ALREADY_USED,
    )
    if (read.enforcesBulkOpeningReceiptReservation(input.transferId)) {
        localStockCheck(
            read.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(input.transferId)) == null,
            LocalStockFailure.SOURCE_ALREADY_USED,
        )
    }
    val item = read.normal(LocalStockRelationalProfileV2.itemKey(sourceKey.pool.skuId)) ?: missingStock()
    val metadata = item.body as? StockRelationalBody.Item ?: inconsistentStock()
    localStockCheck(
        item.generation == input.expectedItemRevision &&
            read.claim(LocalStockStoreProfile.itemClaim(sourceKey.pool.skuId)) == sourceKey.pool.skuId,
        LocalStockFailure.STALE_REVISION,
    )
    localStockCheck(
        input.quantity.unitId == metadata.unitId && input.quantity.scale == metadata.scale && input.quantity.scaled > 0L,
        LocalStockFailure.INVALID_UNIT,
    )
    localStockCheck(metadata.serialized == (sourceKey.serialId != null), LocalStockFailure.INVALID_SERIAL)
    val source = (read.normal(LocalStockRelationalProfileV2.positionKey(sourceKey))?.body as? StockRelationalBody.Position)?.value
        ?: missingStock()
    var claimed = stockZeroQuantity(source.onHand)
    read.range(StockQueryV2.PositionMembers(LocalStockRelationalProfileV2.positionKey(sourceKey).id)) { row ->
        when (val body = row.body) {
            is StockRelationalBody.Allocation -> {
                val allocation = body.value
                localStockCheck(allocation.allocation.position == sourceKey)
                val reservation = (read.normal(LocalStockRelationalProfileV2.reservationKey(allocation.reservationId))?.body
                    as? StockRelationalBody.Reservation) ?: inconsistentStock()
                localStockCheck(
                    read.claim(LocalStockStoreProfile.reservationClaim(reservation.value.id)) == reservation.value.id &&
                        read.claim(LocalStockStoreProfile.allocationClaim(allocation.allocation.allocationId)) == reservation.value.id &&
                        allocation.allocation.allocationId == LocalStockRelationalProfileV2.allocationId(
                            reservation.allocationSetId, reservation.allocationSetRevision, allocation.allocation.lineId, sourceKey,
                        ),
                )
                if (reservation.value.retainsStockClaim) claimed += allocation.allocation.quantity
            }
            is StockRelationalBody.Hold -> localStockCheck(body.value.hold.position == sourceKey)
            else -> inconsistentStock()
        }
    }
    if (sourceKey.serialId != null || sourceKey.lotId != null) {
        var serialPositions = 0L
        read.range(StockQueryV2.SkuPositions(sourceKey.pool.skuId)) { row ->
            val position = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
            if (sourceKey.lotId != null && position.key.lotId == sourceKey.lotId) {
                localStockCheck(
                    position.expiresAtEpochMillis == source.expiresAtEpochMillis &&
                        position.safety != StockSafety.RECALLED && position.safety != StockSafety.EXPIRED,
                    LocalStockFailure.UNSAFE_STOCK,
                )
            }
            if (sourceKey.serialId != null && position.key.serialId == sourceKey.serialId && position.onHand.scaled > 0L) {
                localStockCheck(position.key == sourceKey && position.onHand == stockSerialUnit(input.quantity), LocalStockFailure.INVALID_SERIAL)
                serialPositions = stockCheckedAdd(serialPositions, 1)
            }
        }
        if (sourceKey.serialId != null) {
            localStockCheck(serialPositions == 1L && source.serialRegistrationId != null && input.quantity == source.onHand, LocalStockFailure.INVALID_SERIAL)
        }
    }
    val sourcePool = (read.normal(LocalStockRelationalProfileV2.poolKey(sourceKey.pool))?.body as? StockRelationalBody.Pool)?.value
        ?: inconsistentStock()
    requireReceiptPoolBefore(read, sourceKey.pool, sourcePool, input.quantity)
    val posting = mapInventoryDomainFailure {
        InterBranchTransferPosting.dispatch(
            route = route,
            source = interBranch.localMaster,
            transferId = input.transferId,
            operationId = read.operationId,
            destinationWarehouseId = input.destinationWarehouseId,
            selected = InventoryPositionAvailability(source, claimed),
            pool = sourcePool,
            expectedPoolRevision = sourcePool.revision,
            quantity = input.quantity,
            now = read.now,
        )
    }
    val value = posting.dispatch.carryingValue
    val outEvent = StockRelationalBody.ValueEvent(
        sourceKey.pool, input.sourceEventId, posting.valuation.after.lastEventOrdinal,
        StockValueEventKind.INTER_BRANCH_OUT, sourcePool, posting.valuation.after,
        -input.quantity, -value, -value, 1, null,
    )
    val outId = stockKey(outEvent).id
    val records = linkedMapOf<AggregateKey, StockRelationalBody>()
    for (body in listOf(
        metadata,
        StockRelationalBody.Position(posting.sourcePositionAfter),
        StockRelationalBody.Pool(posting.valuation.after),
        outEvent,
        StockRelationalBody.ValueSlice(sourceKey.pool, input.sourceEventId, outId, outEvent.ordinal, null, input.transferId, input.quantity, value),
    )) {
        val key = stockKey(body)
        localStockCheck(records.put(key, body) == null)
        if (body is StockRelationalBody.ValueEvent || body is StockRelationalBody.ValueSlice) {
            localStockCheck(read.normal(key) == null, LocalStockFailure.SOURCE_ALREADY_USED)
        }
    }
    val doc = StockInterBranchTransferDocumentV2Wire(
        format = 1,
        role = "SOURCE",
        routeAuthorizationId = input.routeAuthorizationId,
        dispatch = posting.dispatch,
        receipts = emptyList(),
        recordedLoss = null,
        dispatchEventId = input.sourceEventId,
        dispatchCommitOperationId = read.operationId,
        latestReceiptCommitOperationId = null,
        shortageCommitOperationId = null,
        updatedBy = read.actorId,
        updatedAt = read.now,
        reasonCode = input.reasonCode,
    )
    val resources = setOf(RecoveryResourceKey(RecoveryResourceKind.STOCK, input.transferId)) + sourceResources(sourceWarehouse.sources)
    return StockReceiptPlan(
        records = records,
        documents = listOf(ReceiptDocumentDraft(documentKey, null, stockBody(doc, StockInterBranchTransferDocumentV2Wire.serializer()))),
        claims = mapOf(
            LocalStockStoreProfile.documentClaim(input.transferId) to input.transferId,
            LocalStockStoreProfile.sourceClaim(input.sourceEventId) to input.transferId,
        ),
        companionResources = resources,
        result = interBranchResult(12, input.transferId, Revision(0)),
        deadline = source.expiresAtEpochMillis?.let { UtcInstant(kotlin.time.Instant.fromEpochMilliseconds(it)) },
    )
}

private suspend fun receiveInterBranchPlan(
    command: LocalStockRelationalCommand.ReceiveInterBranch,
    read: StockReceiptAccess,
    interBranch: LocalStockInterBranchAuthority,
    destinationWarehouse: LocalStockWarehouseAuthority,
    verifySkuPositionsRange: Boolean = true,
): StockReceiptPlan {
    localStockCheck(command.operationId == read.operationId)
    val input = command.request
    val activation = read.normal(LocalStockRelationalProfileV2.activationKey(read.scope.branchId)) ?: unavailableProducer()
    localStockCheck(activation.body is StockRelationalBody.Activation && stockActivationShape(activation.body))
    val evidence = input.dispatchEvidence
    val routeAuth = loadVerifiedRoute(read, interBranch, evidence.commit.routeAuthorizationId)
    val route = routeAuth.toDomainRoute()
    localStockCheck(route.destination == interBranch.localMaster, LocalStockFailure.WRONG_SCOPE)
    val verified = VerifiedInterBranchTransferCommit.verify(
        evidence = evidence,
        expectedAuthorizationId = routeAuth.routeAuthorizationId,
        expectedRoute = route,
        trust = interBranchRouteTrust(routeAuth, interBranch),
    ) ?: throw LocalStockRejected(LocalStockFailure.AUTHORITY_UNAVAILABLE)
    val dispatched = verified.commit.fact as? InterBranchTransferFactV1.Dispatched
        ?: throw LocalStockRejected(LocalStockFailure.MALFORMED)
    val dispatch = dispatched.dispatch
    localStockCheck(
        destinationWarehouse.scope == read.scope && destinationWarehouse.warehouseId == dispatch.destinationWarehouseId && destinationWarehouse.active &&
            destinationWarehouse.sources.size in 1..16 && destinationWarehouse.sources.map { it.key }.distinct().size == destinationWarehouse.sources.size,
        LocalStockFailure.WAREHOUSE_UNAVAILABLE,
    )
    for (stamp in destinationWarehouse.sources) read.current(stamp)
    val documentKey = AggregateKey(LocalStockStoreProfile.INTER_BRANCH_TRANSFER_DOCUMENT, dispatch.transferId)
    val beforeDocRow = read.document(documentKey)
    val priorDoc = beforeDocRow?.let { stockBody(stockRecord(it, read.scope).body, StockInterBranchTransferDocumentV2Wire.serializer()) }
    val stateBefore = if (priorDoc == null) {
        localStockCheck(
            input.expectedRevision == Revision(0) &&
                read.claim(LocalStockStoreProfile.documentClaim(dispatch.transferId)) == null,
            LocalStockFailure.STALE_REVISION,
        )
        if (read.enforcesBulkOpeningReceiptReservation(dispatch.transferId)) {
            localStockCheck(
                read.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(dispatch.transferId)) == null,
                LocalStockFailure.SOURCE_ALREADY_USED,
            )
        }
        InterBranchTransferState.fromDispatch(dispatch)
    } else {
        localStockCheck(
            priorDoc.restoreRole() == LocalInterBranchTransferRole.DESTINATION &&
                priorDoc.routeAuthorizationId == routeAuth.routeAuthorizationId &&
                priorDoc.dispatch == dispatch &&
                read.claim(LocalStockStoreProfile.documentClaim(dispatch.transferId)) == dispatch.transferId,
            LocalStockFailure.STORAGE_INCONSISTENT,
        )
        priorDoc.restoreState()
    }
    localStockCheck(stateBefore.revision == input.expectedRevision, LocalStockFailure.STALE_REVISION)
    localStockCheck(stateBefore.latestReceipt?.finalReceipt != true, LocalStockFailure.SOURCE_ALREADY_USED)
    val proposedReceipt = mapInventoryDomainFailure {
        stateBefore.receipt(interBranch.localMaster, input.expectedRevision, read.operationId, input.acceptedQuantity, input.finalReceipt)
    }
    val poolKey = StockPoolKey(InventoryScope(read.scope.companyId, read.scope.branchId), dispatch.skuId, dispatch.destinationWarehouseId)
    val positionKey = StockPositionKey(poolKey, dispatch.lotId, StockCustody.RELEASED, dispatch.serialId)
    val records = linkedMapOf<AggregateKey, StockRelationalBody>()
    val claims = linkedMapOf<ClaimKey, DomainId>()
    if (priorDoc == null) {
        claims[LocalStockStoreProfile.documentClaim(dispatch.transferId)] = dispatch.transferId
    }
    var deadline: UtcInstant? = null
    if (proposedReceipt.accepted.scaled > 0L) {
        localStockCheck(read.claim(LocalStockStoreProfile.sourceClaim(input.destinationEventId)) == null, LocalStockFailure.SOURCE_ALREADY_USED)
        val itemKey = LocalStockRelationalProfileV2.itemKey(dispatch.skuId)
        val existingItem = read.normal(itemKey)
        val metadata = if (existingItem == null) {
            localStockCheck(
                input.expectedItemRevision == null &&
                    read.claim(LocalStockStoreProfile.itemClaim(dispatch.skuId)) == null,
                LocalStockFailure.STALE_REVISION,
            )
            claims[LocalStockStoreProfile.itemClaim(dispatch.skuId)] = dispatch.skuId
            StockRelationalBody.Item(dispatch.skuId, dispatch.quantity.unitId, dispatch.quantity.scale, dispatch.serialId != null)
        } else {
            val stored = existingItem.body as? StockRelationalBody.Item ?: inconsistentStock()
            localStockCheck(
                existingItem.generation == input.expectedItemRevision &&
                    read.claim(LocalStockStoreProfile.itemClaim(dispatch.skuId)) == dispatch.skuId &&
                    stored.unitId == dispatch.quantity.unitId && stored.scale == dispatch.quantity.scale &&
                    stored.serialized == (dispatch.serialId != null),
                LocalStockFailure.STALE_REVISION,
            )
            stored
        }
        val currentPosition = (read.normal(LocalStockRelationalProfileV2.positionKey(positionKey))?.body as? StockRelationalBody.Position)?.value
        if (verifySkuPositionsRange && (dispatch.serialId != null || dispatch.lotId != null)) {
            val expectedExpiresAt = dispatch.expiresAt?.value?.toEpochMilliseconds()
            read.range(StockQueryV2.SkuPositions(dispatch.skuId)) { row ->
                val position = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                if (dispatch.lotId != null && position.key.lotId == dispatch.lotId) {
                    localStockCheck(
                        position.expiresAtEpochMillis == expectedExpiresAt &&
                            position.safety != StockSafety.RECALLED && position.safety != StockSafety.EXPIRED,
                        LocalStockFailure.UNSAFE_STOCK,
                    )
                }
                if (dispatch.serialId != null && position.key.serialId == dispatch.serialId && position.onHand.scaled > 0L) {
                    throw LocalStockRejected(LocalStockFailure.INVALID_SERIAL)
                }
            }
        }
        val currentPool = (read.normal(LocalStockRelationalProfileV2.poolKey(poolKey))?.body as? StockRelationalBody.Pool)?.value
        requireReceiptPoolBefore(read, poolKey, currentPool, proposedReceipt.accepted)
        val posting = mapInventoryDomainFailure {
            InterBranchTransferPosting.receive(stateBefore, interBranch.localMaster, proposedReceipt, currentPosition, currentPool, read.now)
        }
        val posAfter = checkNotNull(posting.destinationPositionAfter)
        val valuationAfter = checkNotNull(posting.valuation)
        val beforePool = currentPool ?: InventoryPoolProjection(
            poolKey, Revision(1), stockZeroQuantity(proposedReceipt.accepted), dispatch.carryingValue.copy(minor = 0), 0,
        )
        val inEvent = StockRelationalBody.ValueEvent(
            poolKey, input.destinationEventId, valuationAfter.after.lastEventOrdinal,
            StockValueEventKind.INTER_BRANCH_IN, beforePool, valuationAfter.after,
            proposedReceipt.accepted, proposedReceipt.acceptedValue, proposedReceipt.acceptedValue, 1, null,
        )
        val inId = stockKey(inEvent).id
        for (body in listOf(
            metadata,
            StockRelationalBody.Position(posAfter),
            StockRelationalBody.Pool(valuationAfter.after),
            inEvent,
            StockRelationalBody.ValueSlice(
                poolKey, input.destinationEventId, inId, inEvent.ordinal, null,
                dispatch.transferId, proposedReceipt.accepted, proposedReceipt.acceptedValue,
            ),
        )) {
            val key = stockKey(body)
            localStockCheck(records.put(key, body) == null)
            if (body is StockRelationalBody.ValueEvent || body is StockRelationalBody.ValueSlice) {
                localStockCheck(read.normal(key) == null, LocalStockFailure.SOURCE_ALREADY_USED)
            }
        }
        claims[LocalStockStoreProfile.sourceClaim(input.destinationEventId)] = dispatch.transferId
        deadline = dispatch.expiresAt
    } else {
        mapInventoryDomainFailure { stateBefore.applyReceipt(interBranch.localMaster, proposedReceipt) }
    }
    val updatedDoc = StockInterBranchTransferDocumentV2Wire(
        format = 1,
        role = "DESTINATION",
        routeAuthorizationId = routeAuth.routeAuthorizationId,
        dispatch = dispatch,
        receipts = (priorDoc?.receipts.orEmpty()) + proposedReceipt,
        recordedLoss = null,
        dispatchEventId = null,
        dispatchCommitOperationId = null,
        latestReceiptCommitOperationId = read.operationId,
        shortageCommitOperationId = null,
        updatedBy = read.actorId,
        updatedAt = read.now,
        reasonCode = input.reasonCode,
    )
    val resources = setOf(RecoveryResourceKey(RecoveryResourceKind.STOCK, dispatch.transferId)) +
        sourceResources(destinationWarehouse.sources)
    return StockReceiptPlan(
        records = records,
        documents = listOf(ReceiptDocumentDraft(documentKey, beforeDocRow, stockBody(updatedDoc, StockInterBranchTransferDocumentV2Wire.serializer()))),
        claims = claims,
        companionResources = resources,
        result = interBranchResult(13, dispatch.transferId, proposedReceipt.revision),
        deadline = deadline,
    )
}

private suspend fun recordInterBranchReceiptPlan(
    command: LocalStockRelationalCommand.RecordInterBranchReceipt,
    read: StockReceiptAccess,
    interBranch: LocalStockInterBranchAuthority,
): StockReceiptPlan {
    localStockCheck(command.operationId == read.operationId)
    val input = command.request
    val activation = read.normal(LocalStockRelationalProfileV2.activationKey(read.scope.branchId)) ?: unavailableProducer()
    localStockCheck(activation.body is StockRelationalBody.Activation && stockActivationShape(activation.body))
    val evidence = input.receiptEvidence
    val routeAuth = loadVerifiedRoute(read, interBranch, evidence.commit.routeAuthorizationId)
    val route = routeAuth.toDomainRoute()
    localStockCheck(route.source == interBranch.localMaster, LocalStockFailure.WRONG_SCOPE)
    val verified = VerifiedInterBranchTransferCommit.verify(
        evidence = evidence,
        expectedAuthorizationId = routeAuth.routeAuthorizationId,
        expectedRoute = route,
        trust = interBranchRouteTrust(routeAuth, interBranch),
    ) ?: throw LocalStockRejected(LocalStockFailure.AUTHORITY_UNAVAILABLE)
    val received = verified.commit.fact as? InterBranchTransferFactV1.Received
        ?: throw LocalStockRejected(LocalStockFailure.MALFORMED)
    val dispatch = received.dispatch
    val receipt = received.receipt
    val documentKey = AggregateKey(LocalStockStoreProfile.INTER_BRANCH_TRANSFER_DOCUMENT, dispatch.transferId)
    val beforeDocRow = read.document(documentKey) ?: missingStock()
    localStockCheck(read.claim(LocalStockStoreProfile.documentClaim(dispatch.transferId)) == dispatch.transferId)
    val priorDoc = stockBody(stockRecord(beforeDocRow, read.scope).body, StockInterBranchTransferDocumentV2Wire.serializer())
    localStockCheck(
        priorDoc.restoreRole() == LocalInterBranchTransferRole.SOURCE &&
            priorDoc.routeAuthorizationId == routeAuth.routeAuthorizationId &&
            priorDoc.dispatch == dispatch &&
            priorDoc.recordedLoss == null,
        LocalStockFailure.STORAGE_INCONSISTENT,
    )
    val stateBefore = priorDoc.restoreState()
    localStockCheck(stateBefore.revision == input.expectedRevision, LocalStockFailure.STALE_REVISION)
    val stateAfter = mapInventoryDomainFailure { stateBefore.applyReceipt(route.destination, receipt) }
    val receiptSourceKey = localStockId("inter-branch-receipt", "${dispatch.transferId.value}/${receipt.operationId.value}")
    localStockCheck(read.claim(LocalStockStoreProfile.sourceClaim(receiptSourceKey)) == null, LocalStockFailure.SOURCE_ALREADY_USED)
    val updatedDoc = priorDoc.copy(
        receipts = priorDoc.receipts + receipt,
        updatedBy = read.actorId,
        updatedAt = read.now,
        reasonCode = input.reasonCode,
    )
    val resources = setOf(RecoveryResourceKey(RecoveryResourceKind.STOCK, dispatch.transferId))
    return StockReceiptPlan(
        records = emptyMap(),
        documents = listOf(ReceiptDocumentDraft(documentKey, beforeDocRow, stockBody(updatedDoc, StockInterBranchTransferDocumentV2Wire.serializer()))),
        claims = mapOf(LocalStockStoreProfile.sourceClaim(receiptSourceKey) to dispatch.transferId),
        companionResources = resources,
        result = interBranchResult(14, dispatch.transferId, stateAfter.revision),
        deadline = null,
    )
}

private suspend fun settleInterBranchShortagePlan(
    command: LocalStockRelationalCommand.SettleInterBranchShortage,
    read: StockReceiptAccess,
    interBranch: LocalStockInterBranchAuthority,
): StockReceiptPlan {
    localStockCheck(command.operationId == read.operationId)
    val input = command.request
    val activation = read.normal(LocalStockRelationalProfileV2.activationKey(read.scope.branchId)) ?: unavailableProducer()
    localStockCheck(activation.body is StockRelationalBody.Activation && stockActivationShape(activation.body))
    val documentKey = AggregateKey(LocalStockStoreProfile.INTER_BRANCH_TRANSFER_DOCUMENT, input.transferId)
    val beforeDocRow = read.document(documentKey) ?: missingStock()
    localStockCheck(read.claim(LocalStockStoreProfile.documentClaim(input.transferId)) == input.transferId)
    val priorDoc = stockBody(stockRecord(beforeDocRow, read.scope).body, StockInterBranchTransferDocumentV2Wire.serializer())
    localStockCheck(priorDoc.restoreRole() == LocalInterBranchTransferRole.SOURCE, LocalStockFailure.WRONG_SCOPE)
    val routeAuth = loadVerifiedRoute(read, interBranch, priorDoc.routeAuthorizationId)
    localStockCheck(routeAuth.toDomainRoute().source == interBranch.localMaster, LocalStockFailure.WRONG_SCOPE)
    localStockCheck(read.claim(LocalStockStoreProfile.sourceClaim(input.lossEvidenceId)) == null, LocalStockFailure.SOURCE_ALREADY_USED)
    val stateBefore = priorDoc.restoreState()
    val stateAfter = mapInventoryDomainFailure {
        stateBefore.confirmLoss(
            source = interBranch.localMaster,
            finalReceiptOperationId = input.finalReceiptOperationId,
            operationId = read.operationId,
            lossEvidenceId = input.lossEvidenceId,
            reasonCode = input.reasonCode,
        )
    }
    val updatedDoc = priorDoc.copy(
        recordedLoss = checkNotNull(stateAfter.recordedLoss),
        shortageCommitOperationId = read.operationId,
        updatedBy = read.actorId,
        updatedAt = read.now,
        reasonCode = input.reasonCode,
    )
    val resources = setOf(RecoveryResourceKey(RecoveryResourceKind.STOCK, input.transferId))
    return StockReceiptPlan(
        records = emptyMap(),
        documents = listOf(ReceiptDocumentDraft(documentKey, beforeDocRow, stockBody(updatedDoc, StockInterBranchTransferDocumentV2Wire.serializer()))),
        claims = mapOf(LocalStockStoreProfile.sourceClaim(input.lossEvidenceId) to input.transferId),
        companionResources = resources,
        result = interBranchResult(15, input.transferId, stateAfter.revision),
        deadline = null,
    )
}

private inline fun <T> mapInventoryDomainFailure(block: () -> T): T = try {
    block()
} catch (rejected: InventoryRejection) {
    val mapped = when (rejected.failure) {
        InventoryFailure.WRONG_SCOPE -> LocalStockFailure.WRONG_SCOPE
        InventoryFailure.STALE_REVISION -> LocalStockFailure.STALE_REVISION
        InventoryFailure.INSUFFICIENT_STOCK -> LocalStockFailure.INSUFFICIENT_STOCK
        InventoryFailure.UNSAFE_STOCK -> LocalStockFailure.UNSAFE_STOCK
        InventoryFailure.INVALID_QUANTITY, InventoryFailure.NEGATIVE_VALUE -> LocalStockFailure.INVALID_QUANTITY
        InventoryFailure.UNIT_OR_SCALE_MISMATCH -> LocalStockFailure.INVALID_UNIT
        InventoryFailure.DUPLICATE_SOURCE -> LocalStockFailure.SOURCE_ALREADY_USED
        InventoryFailure.INVALID_STATE, InventoryFailure.INVALID_ORIGINAL_ALLOCATION -> LocalStockFailure.STORAGE_INCONSISTENT
        else -> LocalStockFailure.MALFORMED
    }
    throw LocalStockRejected(mapped)
}

private fun interBranchEffectId(request: LocalStockRelationalCommand): DomainId = when (request) {
    is LocalStockRelationalCommand.ActivateInterBranchRoute -> request.request.signedRoute.authorization.routeAuthorizationId
    is LocalStockRelationalCommand.DispatchInterBranch -> request.request.transferId
    is LocalStockRelationalCommand.ReceiveInterBranch -> request.request.dispatchEvidence.commit.fact.dispatch.transferId
    is LocalStockRelationalCommand.RecordInterBranchReceipt -> request.request.receiptEvidence.commit.fact.dispatch.transferId
    is LocalStockRelationalCommand.SettleInterBranchShortage -> request.request.transferId
    else -> inconsistentStock()
}

internal suspend fun executeInterBranchStock(
    repository: LocalStockRepository,
    authority: LocalStockAuthorityReader,
    view: CommandReadView,
    context: CommandContext,
    sink: StreamedCommandSink,
    now: UtcInstant,
    request: LocalStockRelationalCommand,
): StreamedMutationDecision {
    val read = repository.receivingRelationalRead(view, context, sink)
    return try {
        read.withCompletedProducerProof {
            val interBranch = repository.interBranchAuthority()
            val access = CurrentReceiptAccess(repository, read, context, now)
            val plan = when (request) {
                is LocalStockRelationalCommand.ActivateInterBranchRoute ->
                    activateInterBranchRoutePlan(request, access, interBranch)
                is LocalStockRelationalCommand.DispatchInterBranch -> {
                    val installed = repository.receivingAuthority(authority)
                    val sourceWarehouse = installed.warehouse(view, request.request.source.warehouseId)
                        ?: throw LocalStockRejected(LocalStockFailure.WAREHOUSE_UNAVAILABLE)
                    dispatchInterBranchPlan(request, access, interBranch, sourceWarehouse)
                }
                is LocalStockRelationalCommand.ReceiveInterBranch -> {
                    val installed = repository.receivingAuthority(authority)
                    val dispatch = request.request.dispatchEvidence.commit.fact.dispatch
                    val warehouse = installed.warehouse(view, dispatch.destinationWarehouseId)
                        ?: throw LocalStockRejected(LocalStockFailure.WAREHOUSE_UNAVAILABLE)
                    receiveInterBranchPlan(request, access, interBranch, warehouse)
                }
                is LocalStockRelationalCommand.RecordInterBranchReceipt ->
                    recordInterBranchReceiptPlan(request, access, interBranch)
                is LocalStockRelationalCommand.SettleInterBranchShortage ->
                    settleInterBranchShortagePlan(request, access, interBranch)
                else -> inconsistentStock()
            }
            val work = StockPostingBuilder(read, context, sink)
            for (body in plan.records.values) work.put(body)
            for ((key, owner) in plan.claims) work.acquire(key, owner)
            for (document in plan.documents) {
                sink.change(
                    AggregateChange(
                        document.key,
                        document.before?.revision,
                        stockSchema(document.key.kind, document.body),
                        stockRecord(context.scope, document.key, document.before?.revision, StockProducerWire.from(context), document.body, document.before),
                    ),
                )
            }
            sink.effect(StreamedEffectV2(STOCK_INTER_BRANCH_EFFECT_V2, interBranchEffectId(request), LocalStockRelationalCommandsV2.encode(request)))
            for (resource in plan.companionResources) sink.resource(resource)
            work.finish(plan.result, plan.deadline)
        }
    } catch (rejected: LocalStockRejected) {
        if (rejected.failure in stockUncertainFailures) throw rejected
        val mapped = rejectStock(interBranchEffectId(request), rejected.failure)
        StreamedMutationDecision.Reject(mapped.code, mapped.result)
    }
}

internal suspend fun requireInterBranchStockProducer(
    original: RetainedStreamedCommand,
    stock: LocalStockRelationalInspection,
    authority: LocalStockRelationalAuthorityReader,
    interBranch: LocalStockInterBranchAuthority,
    request: LocalStockRelationalCommand,
) {
    localStockCheck(
        original.identity.producer.command == LocalStockRelationalProfileV2.COMMAND &&
            original.normalized == LocalStockRelationalCommandsV2.encode(request),
    )
    suspend fun planWith(access: StockReceiptAccess): StockReceiptPlan = when (request) {
        is LocalStockRelationalCommand.ActivateInterBranchRoute ->
            activateInterBranchRoutePlan(request, access, interBranch)
        is LocalStockRelationalCommand.DispatchInterBranch ->
            dispatchInterBranchPlan(request, access, interBranch, authority.retainedWarehouse(original, request.request.source.warehouseId))
        is LocalStockRelationalCommand.ReceiveInterBranch -> {
            val dispatch = request.request.dispatchEvidence.commit.fact.dispatch
            var hasSkuRange = false
            original.frames { frame ->
                val range = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.StockRange
                if (range?.query == StockQueryV2.SkuPositions(dispatch.skuId)) hasSkuRange = true
            }
            receiveInterBranchPlan(
                request,
                access,
                interBranch,
                authority.retainedWarehouse(original, dispatch.destinationWarehouseId),
                verifySkuPositionsRange = hasSkuRange,
            )
        }
        is LocalStockRelationalCommand.RecordInterBranchReceipt ->
            recordInterBranchReceiptPlan(request, access, interBranch)
        is LocalStockRelationalCommand.SettleInterBranchShortage ->
            settleInterBranchShortagePlan(request, access, interBranch)
        else -> inconsistentStock()
    }
    val observedSources = HashSet<StreamedSourceObservationV2>()
    val plan = planWith(RetainedReceiptAccess(stock) { observedSources += it })
    requireScalarStockPlan(original, stock, plan, STOCK_INTER_BRANCH_EFFECT_V2, interBranchEffectId(request))
    original.frames { frame ->
        val actual = (frame as? RetainedCommandFrameV2.Source)?.value ?: return@frames
        localStockCheck(actual in observedSources)
    }
    stock.requireResources(plan.companionResources)
}

internal fun isInterBranchStockCommand(request: LocalStockRelationalCommand): Boolean = when (request) {
    is LocalStockRelationalCommand.ActivateInterBranchRoute,
    is LocalStockRelationalCommand.DispatchInterBranch,
    is LocalStockRelationalCommand.ReceiveInterBranch,
    is LocalStockRelationalCommand.RecordInterBranchReceipt,
    is LocalStockRelationalCommand.SettleInterBranchShortage -> true
    else -> false
}

internal class HistoricalInterBranchReceiptAccess(
    private val command: RuntimeHistoricalCommand,
) : StockReceiptAccess {
    override val scope: BranchScope get() = command.scope
    override val operationId: OperationId get() = command.operationId
    override val actorId: DomainId get() = command.actorId
    override val now: UtcInstant get() = command.recordedAt

    private fun verifyOriginal(source: RuntimeHistoricalAggregateSource, expected: StreamedProducerIdentityV2) {
        val original = when (val retained = source.original) {
            is RetainedOriginalV2.Streamed -> retained.evidence.identity.producer
            is RetainedOriginalV2.Legacy -> with(retained.evidence) {
                StreamedProducerIdentityV2(operationId, this.command, originalActorId, semanticDigest)
            }
        }
        localStockCheck(original == expected, LocalStockFailure.STORAGE_INCONSISTENT)
    }

    override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? {
        val source = command.aggregateSource(key) ?: return null
        val record = LocalStockRelationalCodecV2.decode(command.scope, source.row)
        verifyOriginal(source, record.producer)
        return record
    }

    override suspend fun document(key: AggregateKey): StoredAggregate? {
        localStockCheck(key.kind in stockDocumentKinds)
        val source = command.aggregateSource(key) ?: return null
        val envelope = stockRecord(source.row, command.scope)
        val producer = envelope.producer
        verifyOriginal(
            source,
            StreamedProducerIdentityV2(producer.operationId, producer.commandKey(), producer.actorId, PayloadDigest(producer.digest)),
        )
        return source.row
    }

    override suspend fun claim(key: ClaimKey): DomainId? = command.claim(key)

    override suspend fun current(stamp: LocalStockSourceStamp) {
        val source = command.aggregateSource(stamp.key) ?: throw LocalStockRejected(LocalStockFailure.PRODUCER_UNAVAILABLE)
        localStockCheck(
            source.row.revision == stamp.storageRevision && source.row.digest == stamp.digest,
            LocalStockFailure.PRODUCER_UNAVAILABLE,
        )
    }

    override suspend fun absent(key: AggregateKey) {
        localStockCheck(key.kind !in StockRelationalKindsV2.all && command.aggregateSource(key) == null, LocalStockFailure.PRODUCER_UNAVAILABLE)
    }

    override suspend fun arrivalV2NegativeProfile(): Boolean = true

    override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
        when (query) {
            is StockQueryV2.Positions,
            is StockQueryV2.PositionMembers,
            is StockQueryV2.ReservingPositionMembers,
            is StockQueryV2.ReservationMembers -> {
                command.forEachRetailStockBefore(query) { index, source ->
                    val record = LocalStockRelationalCodecV2.decode(command.scope, source.row)
                    verifyOriginal(source, record.producer)
                    localStockCheck(stockIndexOf(command.scope, record) == index, LocalStockFailure.STORAGE_INCONSISTENT)
                    consume(record)
                }
            }
            is StockQueryV2.SkuPositions -> {
                command.forEachSourcedAggregate(StockRelationalKindsV2.POSITION) { row ->
                    val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                    val pos = (record.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
                    if (pos.key.pool.skuId == query.skuId) consume(record)
                }
            }
            is StockQueryV2.PoolValues -> {
                val rows = mutableListOf<Pair<StockIndexRecordV2.Value, StockRelationalRecordV2>>()
                for (kind in listOf(
                    StockRelationalKindsV2.ISSUE_SLICE,
                    StockRelationalKindsV2.VALUE_EVENT,
                    StockRelationalKindsV2.VALUE_SLICE,
                    StockRelationalKindsV2.VALUE_TARGET,
                    StockRelationalKindsV2.TRANSFER_EDGE,
                )) {
                    command.forEachSourcedAggregate(kind) { row ->
                        val record = LocalStockRelationalCodecV2.decode(command.scope, row)
                        val idx = stockIndexOf(command.scope, record) as? StockIndexRecordV2.Value ?: inconsistentStock()
                        if (idx.poolId == query.poolId) rows += idx to record
                    }
                }
                rows.sortWith(
                    compareBy<Pair<StockIndexRecordV2.Value, StockRelationalRecordV2>>(
                        { it.first.eventOrdinal },
                        { it.first.identity.key.kind },
                        { it.first.identity.key.id.value },
                    ),
                )
                for ((_, record) in rows) consume(record)
            }
            else -> unavailableProducer()
        }
    }
}

internal suspend fun joinInterBranchRejection(
    command: RuntimeHistoricalCommand,
    stock: LocalStockRepository,
    request: LocalStockRelationalCommand,
): Boolean {
    if (!isInterBranchStockCommand(request)) return false
    val interBranch = stock.interBranchAuthority()
    val access = HistoricalInterBranchReceiptAccess(command)
    val expected = try {
        when (request) {
            is LocalStockRelationalCommand.ActivateInterBranchRoute ->
                activateInterBranchRoutePlan(request, access, interBranch)
            is LocalStockRelationalCommand.DispatchInterBranch -> {
                val installed = stock.receivingAuthority()
                val sourceWarehouse = installed.historicalWarehouse(command, request.request.source.warehouseId)
                    ?: throw LocalStockRejected(LocalStockFailure.WAREHOUSE_UNAVAILABLE)
                dispatchInterBranchPlan(request, access, interBranch, sourceWarehouse)
            }
            is LocalStockRelationalCommand.ReceiveInterBranch -> {
                val installed = stock.receivingAuthority()
                val dispatch = request.request.dispatchEvidence.commit.fact.dispatch
                val warehouse = installed.historicalWarehouse(command, dispatch.destinationWarehouseId)
                    ?: throw LocalStockRejected(LocalStockFailure.WAREHOUSE_UNAVAILABLE)
                receiveInterBranchPlan(request, access, interBranch, warehouse)
            }
            is LocalStockRelationalCommand.RecordInterBranchReceipt ->
                recordInterBranchReceiptPlan(request, access, interBranch)
            is LocalStockRelationalCommand.SettleInterBranchShortage ->
                settleInterBranchShortagePlan(request, access, interBranch)
            else -> return false
        }
        return false
    } catch (rejected: LocalStockRejected) {
        if (rejected.failure in stockUncertainFailures) throw rejected
        val bindingId = interBranchEffectId(request)
        val canonical = rejectStock(bindingId, rejected.failure)
        val legacyRaw = StoredBytes(rejected.failure.name.encodeToByteArray())
        val retainedResult = (command.original as? RetainedOriginalV2.Legacy)?.evidence?.result
        if (retainedResult == legacyRaw) {
            ProposedOutcome.Reject(canonical.code, legacyRaw)
        } else {
            canonical
        }
    }
    val binding = stockAdministrationBinding(request, command.operationId, command.semanticDigest)
    command.requireNormalizedStockRejection(
        expected,
        setOf(
            RecoveryResourceKey(RecoveryResourceKind.STOCK, binding.documentId),
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId),
        ),
    )
    return true
}

internal suspend fun retainedInterBranchStockDeadline(
    stock: LocalStockRelationalInspection,
    authority: LocalStockRelationalAuthorityReader,
    interBranch: LocalStockInterBranchAuthority,
    request: LocalStockRelationalCommand,
): UtcInstant? = when (request) {
    is LocalStockRelationalCommand.ActivateInterBranchRoute,
    is LocalStockRelationalCommand.RecordInterBranchReceipt,
    is LocalStockRelationalCommand.SettleInterBranchShortage -> null
    is LocalStockRelationalCommand.DispatchInterBranch ->
        dispatchInterBranchPlan(
            request,
            RetainedReceiptAccess(stock),
            interBranch,
            authority.retainedWarehouse(stock.original, request.request.source.warehouseId),
        ).deadline
    is LocalStockRelationalCommand.ReceiveInterBranch -> {
        val dispatch = request.request.dispatchEvidence.commit.fact.dispatch
        var hasSkuRange = false
        stock.original.frames { frame ->
            val range = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.StockRange
            if (range?.query == StockQueryV2.SkuPositions(dispatch.skuId)) hasSkuRange = true
        }
        receiveInterBranchPlan(
            request,
            RetainedReceiptAccess(stock),
            interBranch,
            authority.retainedWarehouse(stock.original, dispatch.destinationWarehouseId),
            verifySkuPositionsRange = hasSkuRange,
        ).deadline
    }
    else -> inconsistentStock()
}

@Serializable
internal data class StockInterBranchDocumentQueryV2(val id: DomainId)

@Serializable
internal data class StockInterBranchRouteReadWireV2(
    val version: Int,
    val route: StockInterBranchRouteReadValueWireV2?,
)

@Serializable
internal data class StockInterBranchRouteReadValueWireV2(
    val signedRoute: SignedInterBranchRouteAuthorizationV1,
    val activatedBy: DomainId,
    val activatedAt: UtcInstant,
    val storageRevision: Revision,
)

@Serializable
internal data class StockInterBranchTransferReadWireV2(
    val version: Int,
    val transfer: StockInterBranchTransferReadValueWireV2?,
)

@Serializable
internal data class StockInterBranchTransferReadValueWireV2(
    val role: String,
    val routeAuthorizationId: DomainId,
    val dispatch: InterBranchTransferDispatch,
    val latestReceipt: InterBranchTransferReceipt?,
    val recordedLoss: InterBranchShortageLoss?,
    val accepted: Quantity,
    val acceptedValue: Money,
    val inTransit: Quantity,
    val inTransitValue: Money,
    val storageRevision: Revision,
    val dispatchCommit: InterBranchTransferCommitV1?,
    val latestReceiptCommit: InterBranchTransferCommitV1?,
    val shortageCommit: InterBranchTransferCommitV1?,
)

internal class StockInterBranchRouteRead(private val repository: LocalStockRepository) : MasterReadHandler {
    override val key: ReadKey = LocalStockRelationalQueriesV2.INTER_BRANCH_ROUTE
    override fun normalize(input: StoredBytes): StoredBytes =
        stockEncode(stockDecode(input, StockInterBranchDocumentQueryV2.serializer(), 256), StockInterBranchDocumentQueryV2.serializer(), 256)
    override fun supportsRpcWorkflow(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
    ): Boolean = profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS && normalize(normalized) == normalized

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        localStockCheck(context.key == key && view.scope == context.scope &&
            queryDigest(context.scope, context.actorId, key, normalized) == context.semanticDigest)
        val query = stockDecode(normalized, StockInterBranchDocumentQueryV2.serializer(), 256)
        val read = repository.observeRelational(view)
        return read.withCompletedProducerProof {
            val row = stockDocument(repository, read.view, LocalStockStoreProfile.INTER_BRANCH_ROUTE_DOCUMENT, query.id, StockInterBranchRouteDocumentWire.serializer())
            val output = row?.let {
                StockInterBranchRouteReadValueWireV2(it.value.signedRoute, it.value.activatedBy, it.value.activatedAt, it.row.revision)
            }
            val req = AuthorizationRequirement(
                Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
                context.scope,
                ActionBinding(query.id, row?.row?.revision ?: Revision(0), context.semanticDigest, reasonCode = "stock.read"),
            )
            object : PreparedRead() {
                override val requirements: List<AuthorizationRequirement> = localStockFrozen(listOf(req))
                override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                    localStockCheck(authorizations.size == 1 && authorizations[0].principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                        authorizations[0].isBoundTo(req, context.actorId), LocalStockFailure.STORAGE_INCONSISTENT)
                    return stockEncode(StockInterBranchRouteReadWireV2(1, output), StockInterBranchRouteReadWireV2.serializer())
                }
            }
        }
    }
}

internal class StockInterBranchTransferRead(private val repository: LocalStockRepository) : MasterReadHandler {
    override val key: ReadKey = LocalStockRelationalQueriesV2.INTER_BRANCH_TRANSFER
    override fun normalize(input: StoredBytes): StoredBytes =
        stockEncode(stockDecode(input, StockInterBranchDocumentQueryV2.serializer(), 256), StockInterBranchDocumentQueryV2.serializer(), 256)
    override fun supportsRpcWorkflow(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
    ): Boolean = profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS && normalize(normalized) == normalized

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        localStockCheck(context.key == key && view.scope == context.scope &&
            queryDigest(context.scope, context.actorId, key, normalized) == context.semanticDigest)
        val query = stockDecode(normalized, StockInterBranchDocumentQueryV2.serializer(), 256)
        val read = repository.observeRelational(view)
        return read.withCompletedProducerProof {
            val row = stockDocument(repository, read.view, LocalStockStoreProfile.INTER_BRANCH_TRANSFER_DOCUMENT, query.id, StockInterBranchTransferDocumentV2Wire.serializer())
            val output = row?.let { rec ->
                val doc = rec.value
                val state = doc.restoreState()
                val dispatchCommit = doc.dispatchCommitOperationId?.let { opId ->
                    val orig = read.original(opId)
                    InterBranchTransferCommitV1(
                        routeAuthorizationId = doc.routeAuthorizationId,
                        journalSequence = orig.identity.sequence,
                        journalDigest = orig.journalHash,
                        originalActorId = orig.identity.producer.originalActorId,
                        fact = InterBranchTransferFactV1.Dispatched(state.dispatch),
                    )
                }
                val receiptCommit = doc.latestReceiptCommitOperationId?.let { opId ->
                    val receipt = checkNotNull(state.latestReceipt)
                    val orig = read.original(opId)
                    InterBranchTransferCommitV1(
                        routeAuthorizationId = doc.routeAuthorizationId,
                        journalSequence = orig.identity.sequence,
                        journalDigest = orig.journalHash,
                        originalActorId = orig.identity.producer.originalActorId,
                        fact = InterBranchTransferFactV1.Received(state.dispatch, receipt),
                    )
                }
                val shortageCommit = doc.shortageCommitOperationId?.let { opId ->
                    val loss = checkNotNull(state.recordedLoss)
                    val orig = read.original(opId)
                    InterBranchTransferCommitV1(
                        routeAuthorizationId = doc.routeAuthorizationId,
                        journalSequence = orig.identity.sequence,
                        journalDigest = orig.journalHash,
                        originalActorId = orig.identity.producer.originalActorId,
                        fact = InterBranchTransferFactV1.ShortageSettled(state.dispatch, loss),
                    )
                }
                StockInterBranchTransferReadValueWireV2(
                    role = doc.role,
                    routeAuthorizationId = doc.routeAuthorizationId,
                    dispatch = state.dispatch,
                    latestReceipt = state.latestReceipt,
                    recordedLoss = state.recordedLoss,
                    accepted = state.accepted,
                    acceptedValue = state.acceptedValue,
                    inTransit = state.inTransit,
                    inTransitValue = state.inTransitValue,
                    storageRevision = rec.row.revision,
                    dispatchCommit = dispatchCommit,
                    latestReceiptCommit = receiptCommit,
                    shortageCommit = shortageCommit,
                )
            }
            val rev = row?.row?.revision ?: Revision(0)
            val reqs = listOf(SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.INVENTORY_COST_READ).map { action ->
                AuthorizationRequirement(
                    Permission(action, PermissionVerb.PERFORM),
                    context.scope,
                    ActionBinding(query.id, rev, context.semanticDigest, reasonCode = "stock.read"),
                )
            }
            object : PreparedRead() {
                override val requirements: List<AuthorizationRequirement> = localStockFrozen(reqs)
                override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                    localStockCheck(
                        authorizations.size == reqs.size &&
                            authorizations.zip(reqs).all { (a, r) -> a.principalKind == PrincipalKind.LOCAL_EMPLOYEE && a.isBoundTo(r, context.actorId) },
                        LocalStockFailure.STORAGE_INCONSISTENT,
                    )
                    return stockEncode(StockInterBranchTransferReadWireV2(1, output), StockInterBranchTransferReadWireV2.serializer())
                }
            }
        }
    }
}
