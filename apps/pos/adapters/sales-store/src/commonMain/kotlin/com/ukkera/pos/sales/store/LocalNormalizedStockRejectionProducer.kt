package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.CollectionBinding
import com.ukkera.pos.inventory.CollectionExposure
import com.ukkera.pos.inventory.store.LocalStockAllocationRequest
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.inventory.store.LocalStockReservationDemand
import com.ukkera.pos.inventory.store.requireNativeRetailInsufficiency
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.*
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Revision

/** Closed Replace/Begin refusal replay. No proposal spool survives rejection, so every
 * prior factual check is made against real native BEFORE sources. A familiar outer code
 * or an unexpected source/capacity failure cannot qualify a rejected transaction. */
internal suspend fun joinNormalizedStockRejectionHistory(command: RuntimeHistoricalCommand,
    stock: LocalStockRepository,
    quotes: HistoricalNormalizedCommerceSource,
    tenderPolicies: HistoricalSalesTenderPolicySourceV1 = UnavailableHistoricalSalesTenderPolicySourceV1): Boolean {
    if (command.command != StockStreamingCommandsV2.COLLECTION ||
        command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND) return false
    val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
    if (retained.committed || retained.nativeOriginalProvenance != null) return false
    val request = LocalCollectionStockCodecV2.decode(command.normalized)
    if (request is LocalCollectionStockRequestV2.CreateOrder) {
        check(LocalCollectionStockCodecV2.encode(request) == command.normalized && retained.scope == command.scope &&
            retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt &&
            retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty() &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val sources = OrderReassignmentRejectionSources(command)
        command.requireRequirement(salesAuthorizationRequirement(SecurityAction.ORDER_CREATE, command.scope,
            request.orderId, Revision(0), command.operationId, command.semanticDigest, "order.create", command.actorId, null))
        if (!sources.requireFreshStockActivation()) return false
        val expected = if (!historicalCustodianPresent(command, command.actorId)) {
            ProposedOutcome.Reject("sales.stock.unavailable",
                LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED)))
        } else {
            sources.work(command.actorId)
            val rule = when {
                !sources.acceptsNewWork(command.actorId) -> SalesRule.CLOSING_BLOCKED
                command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, request.orderId)) != null ||
                    command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_CONTEXT_KIND, request.orderId)) != null ||
                    command.claim(LocalSalesStoreProfile.unique("order", request.orderId)) != null -> SalesRule.DUPLICATE_SOURCE_ALLOCATION
                else -> return false
            }
            ProposedOutcome.Reject("sales.stock.rule_rejected",
                LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
        }
        command.requireNormalizedStockRejection(expected, setOf(orderResource(request.orderId), orderResource(command.actorId),
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)))
        return true
    }
    if (request is LocalCollectionStockRequestV2.Finalize) {
        check(LocalCollectionStockCodecV2.encode(request) == command.normalized && retained.scope == command.scope &&
            retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt &&
            retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty() &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val sources = OrderReassignmentRejectionSources(command)
        val selected = sources.source(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, request.orderId))
        val order = selected?.let { sources.orderValue(it.row) }
        val action = if (order?.quote?.payable?.minor == 0L) SecurityAction.COLLECTION_FINALIZE_ZERO else SecurityAction.COLLECTION_FINALIZE
        val owner = order?.ownerId ?: command.actorId
        command.requireRequirement(salesAuthorizationRequirement(action, command.scope, request.orderId,
            request.expectedOrderRevision, command.operationId, command.semanticDigest, "collection.finalize", owner, order?.quote?.payable))
        if (!sources.requireFreshStockActivation()) return false
        if (historicalCollectionPresent(command, request.collectionId)) return false
        val expected = ProposedOutcome.Reject("sales.stock.unavailable",
            LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED)))
        command.requireNormalizedStockRejection(expected, setOf(orderResource(request.orderId), orderResource(owner),
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)))
        return true
    }
    val id = when (request) {
        is LocalCollectionStockRequestV2.ReplaceUnlockedOrder -> request.orderId
        is LocalCollectionStockRequestV2.CancelOrder -> request.orderId
        is LocalCollectionStockRequestV2.OfferHandoff -> request.orderId
        is LocalCollectionStockRequestV2.CancelHandoff -> request.orderId
        is LocalCollectionStockRequestV2.AcceptHandoff -> request.orderId
        is LocalCollectionStockRequestV2.Begin -> request.orderId
        is LocalCollectionStockRequestV2.AtomicCounterCheckout -> request.orderId
        else -> return false
    }
    check(LocalCollectionStockCodecV2.encode(request) == command.normalized && retained.scope == command.scope &&
        retained.operationId == command.operationId && retained.command == command.command &&
        retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
        retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
        retained.normalized == command.normalized && retained.recordedAt == command.recordedAt &&
        retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty() &&
        semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
    val sources = OrderReassignmentRejectionSources(command)
    val selected = sources.source(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, id))
    if (selected == null) {
        if (historicalOrderPresent(command, id)) return false
        val (action, revision, reason) = when (request) {
            is LocalCollectionStockRequestV2.ReplaceUnlockedOrder -> Triple(SecurityAction.ORDER_EDIT, request.expectedOrderRevision, "order.replace")
            is LocalCollectionStockRequestV2.CancelOrder -> Triple(SecurityAction.ORDER_EDIT, request.expectedOrderRevision, "order.cancel")
            is LocalCollectionStockRequestV2.OfferHandoff -> Triple(SecurityAction.ORDER_HANDOFF, request.expectedOrderRevision, "order.handoff.offer")
            is LocalCollectionStockRequestV2.CancelHandoff -> Triple(SecurityAction.ORDER_HANDOFF, request.expectedOrderRevision, "order.handoff.cancel")
            is LocalCollectionStockRequestV2.AcceptHandoff -> Triple(SecurityAction.ORDER_HANDOFF, request.expectedOrderRevision, "order.handoff.accept")
            is LocalCollectionStockRequestV2.Begin -> Triple(SecurityAction.COLLECTION_BEGIN, request.expectedOrderRevision, "collection.begin")
            is LocalCollectionStockRequestV2.AtomicCounterCheckout -> Triple(SecurityAction.COLLECTION_FINALIZE, request.expectedOrderRevision, "collection.atomic_checkout")
            else -> return false
        }
        command.requireRequirement(salesAuthorizationRequirement(action, command.scope, id, revision,
            command.operationId, command.semanticDigest, reason, command.actorId, null))
        if (!sources.requireFreshStockActivation()) return false
        val expected = ProposedOutcome.Reject("sales.stock.unavailable",
            LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED)))
        command.requireNormalizedStockRejection(expected, setOf(orderResource(id), orderResource(command.actorId),
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)))
        return true
    }
    val order = sources.orderValue(selected.row)
    val (action, revision, reason) = when (request) {
        is LocalCollectionStockRequestV2.ReplaceUnlockedOrder -> Triple(SecurityAction.ORDER_EDIT, request.expectedOrderRevision, "order.replace")
        is LocalCollectionStockRequestV2.CancelOrder -> Triple(SecurityAction.ORDER_EDIT, request.expectedOrderRevision, "order.cancel")
        is LocalCollectionStockRequestV2.OfferHandoff -> Triple(SecurityAction.ORDER_HANDOFF, request.expectedOrderRevision, "order.handoff.offer")
        is LocalCollectionStockRequestV2.CancelHandoff -> Triple(SecurityAction.ORDER_HANDOFF, request.expectedOrderRevision, "order.handoff.cancel")
        is LocalCollectionStockRequestV2.AcceptHandoff -> Triple(SecurityAction.ORDER_HANDOFF, request.expectedOrderRevision, "order.handoff.accept")
        is LocalCollectionStockRequestV2.Begin -> Triple(SecurityAction.COLLECTION_BEGIN, request.expectedOrderRevision, "collection.begin")
        is LocalCollectionStockRequestV2.AtomicCounterCheckout -> Triple(
            if (order.quote.payable.minor == 0L) SecurityAction.COLLECTION_FINALIZE_ZERO else SecurityAction.COLLECTION_FINALIZE,
            request.expectedOrderRevision,
            "collection.atomic_checkout",
        )
        else -> return false
    }
    val owner = if (request is LocalCollectionStockRequestV2.AcceptHandoff) command.actorId else order.ownerId
    command.requireRequirement(salesAuthorizationRequirement(action, command.scope, id, revision, command.operationId,
        command.semanticDigest, reason, owner,
        if (request is LocalCollectionStockRequestV2.Begin || request is LocalCollectionStockRequestV2.AtomicCounterCheckout) order.quote.payable else null))
    if (!sources.requireFreshStockActivation()) return false
    val cut = sources.orderCut(selected, order)
    if (!order.stockRequirements.normalized) return false
    val expected = when (request) {
        is LocalCollectionStockRequestV2.ReplaceUnlockedOrder -> {
            if (!sources.acceptsNewWork(order.ownerId)) {
                ProposedOutcome.Reject("sales.stock.rule_rejected",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.CLOSING_BLOCKED)))
            } else {
                val quoted = quotes.quoteBefore(command, request.selection, id, order.quote.revision.next())
                check(quoted.stockRequirements.normalized && quoted.priceSourceProfile == LocalSalesPriceSourceProfile.LOCAL_RETAIL_COMPANY_BRANCH_V2)
                requireSelectedQuote(request.selection, quoted.quote, id, order.quote.revision.next(), true)
                val price = checkNotNull(preparePriceSources(command.scope, command.operationId, quoted))
                check(command.aggregateSource(price.change.key) == null)
                val returnPolicy = prepareReturnPolicyCapture(command.scope, command.operationId, quoted)
                returnPolicy?.let {
                    check(command.aggregateSource(it.change.key) == null)
                }
                // Replay the exact domain reducer on the verified BEFORE order so revision conflicts,
                // owner mismatches, locked orders (PAYABLE_LOCKED) and pending-handoff refusals all
                // qualify deterministically on cold restart without weakening any check.
                val rule = try {
                    Orders.replacedOrder(
                        command.actorId, cut.order.value, request.expectedOrderRevision,
                        quoted.quote, quoted.stockRequirements, price.reference, returnPolicy?.reference,
                    )
                    return false
                } catch (violation: SalesRuleViolation) {
                    violation.rule
                }
                ProposedOutcome.Reject("sales.stock.rule_rejected",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
            }
        }
        is LocalCollectionStockRequestV2.CancelOrder -> {
            val rule = try {
                Orders.cancelledOrder(command.actorId, command.operationId, cut.order.value, request.expectedOrderRevision)
                return false
            } catch (violation: SalesRuleViolation) {
                violation.rule
            }
            ProposedOutcome.Reject("sales.stock.rule_rejected",
                LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
        }
        is LocalCollectionStockRequestV2.OfferHandoff -> {
            if (!historicalCustodianPresent(command, request.recipientId)) {
                ProposedOutcome.Reject("sales.stock.unavailable",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED)))
            } else {
                sources.custodian(request.recipientId)
                sources.work(request.recipientId)
                val rule = if (command.claim(LocalSalesStoreProfile.unique("handoff_offer", request.handoffId)) != null) {
                    SalesRule.DUPLICATE_SOURCE_ALLOCATION
                } else {
                    try {
                        Orders.offeredHandoffOrder(
                            command.actorId, cut.order.value, request.expectedOrderRevision,
                            request.handoffId, request.recipientId, request.evidence.domain(command.actorId),
                        )
                        return false
                    } catch (violation: SalesRuleViolation) {
                        violation.rule
                    }
                }
                ProposedOutcome.Reject("sales.stock.rule_rejected",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
            }
        }
        is LocalCollectionStockRequestV2.CancelHandoff -> {
            val rule = if (command.claim(LocalSalesStoreProfile.unique("handoff_offer", request.handoffId)) != request.orderId) {
                SalesRule.HANDOFF_CONFLICT
            } else {
                try {
                    Orders.cancelledHandoffOrder(command.actorId, cut.order.value, request.expectedOrderRevision, request.handoffId)
                    return false
                } catch (violation: SalesRuleViolation) {
                    violation.rule
                }
            }
            ProposedOutcome.Reject("sales.stock.rule_rejected",
                LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
        }
        is LocalCollectionStockRequestV2.AcceptHandoff -> {
            if (!historicalCustodianPresent(command, command.actorId)) {
                ProposedOutcome.Reject("sales.stock.unavailable",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED)))
            } else {
                val recipient = sources.work(command.actorId)
                when {
                    !sources.acceptsNewWork(command.actorId) ->
                        ProposedOutcome.Reject("sales.stock.rule_rejected",
                            LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.CLOSING_BLOCKED)))
                    command.claim(LocalSalesStoreProfile.unique("handoff_offer", request.handoffId)) != request.orderId ->
                        ProposedOutcome.Reject("sales.stock.rule_rejected",
                            LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.HANDOFF_CONFLICT)))
                    command.claim(LocalSalesStoreProfile.unique("handoff_acceptance", request.handoffId)) != null ->
                        ProposedOutcome.Reject("sales.stock.rule_rejected",
                            LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.DUPLICATE_SOURCE_ALLOCATION)))
                    recipient.value.orderIds.size >= LocalSalesStoreProfile.MAX_OPEN_WORK ->
                        ProposedOutcome.Reject("sales.stock.capacity_required",
                            LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.CAPACITY_REQUIRED)))
                    else -> {
                        val rule = try {
                            Orders.acceptedHandoffOrder(
                                command.actorId, cut.order.value, request.expectedOrderRevision,
                                request.handoffId, request.evidence.domain(command.actorId),
                            )
                            return false
                        } catch (violation: SalesRuleViolation) {
                            violation.rule
                        }
                        ProposedOutcome.Reject("sales.stock.rule_rejected",
                            LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
                    }
                }
            }
        }
        is LocalCollectionStockRequestV2.Begin -> {
            if (!historicalCashSessionPresent(command, request.sessionId)) {
                ProposedOutcome.Reject("sales.stock.unavailable",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED)))
            } else {
                val session = sources.cashSession(request.sessionId)
                if (command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.COLLECTION_KIND, request.collectionId)) != null ||
                    command.claim(LocalSalesStoreProfile.unique("collection", request.collectionId)) != null) return false
                val lines = checkNotNull(order.stockRequirements.normalizedLines).map {
                    LocalStockAllocationRequest(it.portionId, it.skuId, it.warehouseId, it.quantity, it.serialId)
                }
                val definitions = quotes.reservationBefore(command, lines)
                val demand = LocalStockReservationDemand(request.reservationId, CollectionBinding(order.id, order.quote.revision,
                    request.collectionId, command.actorId, CollectionExposure.UNKNOWN), order.id, order.quote.revision.next(),
                    lines, request.reservationExpiresAt)
                if (requireNativeRetailInsufficiency(command, demand, definitions, stock)) {
                    ProposedOutcome.Reject("sales.stock.unavailable",
                        LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED)))
                } else {
                    val rule = when {
                        order.revision != request.expectedOrderRevision -> SalesRule.REVISION_CONFLICT
                        order.ownerId != command.actorId -> SalesRule.OWNER_REQUIRED
                        session.revision != request.expectedSessionRevision -> SalesRule.REVISION_CONFLICT
                        session.custodianId != command.actorId -> SalesRule.OWNER_REQUIRED
                        session.status != CashSessionStatus.OPEN -> SalesRule.INVALID_STATE
                        order.collectionId != null || order.paidSaleId != null -> SalesRule.PAYABLE_LOCKED
                        order.handoff != null -> SalesRule.HANDOFF_CONFLICT
                        else -> return false
                    }
                    ProposedOutcome.Reject("sales.stock.rule_rejected",
                        LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
                }
            }
        }
        is LocalCollectionStockRequestV2.CancelOrder -> {
            val rule = try {
                Orders.cancelledOrder(command.actorId, command.operationId, cut.order.value, request.expectedOrderRevision)
                return false
            } catch (violation: SalesRuleViolation) {
                violation.rule
            }
            ProposedOutcome.Reject("sales.stock.rule_rejected",
                LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(rule)))
        }
        is LocalCollectionStockRequestV2.AtomicCounterCheckout -> {
            if (!historicalCashSessionPresent(command, request.sessionId)) {
                ProposedOutcome.Reject("sales.stock.unavailable",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED)))
            } else {
            val session = sources.cashSession(request.sessionId)
            val preRule = when {
                order.revision != request.expectedOrderRevision || session.revision != request.expectedSessionRevision -> SalesRule.REVISION_CONFLICT
                order.ownerId != command.actorId || session.custodianId != command.actorId -> SalesRule.OWNER_REQUIRED
                order.quote.payable.minor > 0L && session.status != CashSessionStatus.OPEN -> SalesRule.INVALID_STATE
                order.cancelledByOperationId != null -> SalesRule.IMMUTABLE_RECORD
                order.collectionId != null || order.paidSaleId != null -> SalesRule.PAYABLE_LOCKED
                order.handoff != null -> SalesRule.HANDOFF_CONFLICT
                command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.COLLECTION_KIND, request.collectionId)) != null ||
                    command.claim(LocalSalesStoreProfile.unique("collection", request.collectionId)) != null ||
                    command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, request.saleId)) != null ||
                    command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ENTITLEMENT_KIND, request.saleId)) != null ||
                    command.claim(LocalSalesStoreProfile.unique("sale", request.saleId)) != null ||
                    command.claim(LocalSalesStoreProfile.unique("sale_order", request.orderId)) != null ||
                    command.claim(LocalSalesStoreProfile.unique("return_entitlement", request.saleId)) != null -> SalesRule.DUPLICATE_SOURCE_ALLOCATION
                request.payment == null && order.quote.payable.minor > 0L -> SalesRule.INSUFFICIENT_COVERAGE
                request.payment != null && order.quote.payable.minor == 0L -> SalesRule.INVALID_AMOUNT
                else -> {
                    val payment = request.payment
                    if (payment != null && (
                        command.claim(LocalSalesStoreProfile.unique("payment_attempt", payment.attemptId)) != null ||
                            command.claim(LocalSalesStoreProfile.unique("refund_attempt", payment.attemptId)) != null ||
                            command.claim(LocalSalesStoreProfile.unique("payment_record", payment.attemptId)) != null ||
                            command.claim(CashNonSaleStoreProfile.cashSourceClaim(payment.attemptId)) != null ||
                            command.aggregateSource(LocalSalesStoreProfile.key(LocalSalesStoreProfile.MOVEMENT_KIND, payment.attemptId)) != null
                        )
                    ) {
                        SalesRule.DUPLICATE_SOURCE_ALLOCATION
                    } else if (payment is LocalAtomicCounterPaymentV2.Cash) {
                        try {
                            NormalizedRetailHistory.atomicCounterCheckout(
                                order, session, command.actorId, command.operationId,
                                request.collectionId, request.reservationId, request.saleId, request.issueId,
                                AtomicCounterPayment(
                                    payment.attemptId,
                                    Tender.Cash,
                                    CollectionOutcome.CashReceived(payment.received, payment.change, payment.evidence.domain(command.actorId)),
                                    payment.payerReference,
                                ),
                            )
                            null
                        } catch (violation: SalesRuleViolation) {
                            violation.rule
                        }
                    } else if (payment is LocalAtomicCounterPaymentV2.External) {
                        val tenderRow = command.aggregateSource(LocalSalesTenderPolicyProfileV1.key(payment.tenderId))?.row
                        val snapshot = tenderRow?.let { tenderPolicies.decode(command.scope, it) }
                        when {
                            snapshot == null || snapshot.scope != command.scope || snapshot.tender.tenderId != payment.tenderId ->
                                SalesRule.TENDER_MISMATCH
                            snapshot.tender.policyRevision != payment.tenderPolicyRevision ->
                                SalesRule.REVISION_CONFLICT
                            else -> try {
                                NormalizedRetailHistory.atomicCounterCheckout(
                                    order, session, command.actorId, command.operationId,
                                    request.collectionId, request.reservationId, request.saleId, request.issueId,
                                    AtomicCounterPayment(
                                        payment.attemptId,
                                        snapshot.tender,
                                        CollectionOutcome.ExternalAttested(
                                            ExternalTenderEvidence(
                                                payment.evidence.domain(command.actorId),
                                                payment.terminal,
                                                payment.reference,
                                            ),
                                        ),
                                        payment.payerReference,
                                    ),
                                )
                                null
                            } catch (violation: SalesRuleViolation) {
                                violation.rule
                            }
                        }
                    } else {
                        try {
                            NormalizedRetailHistory.atomicCounterCheckout(
                                order, session, command.actorId, command.operationId,
                                request.collectionId, request.reservationId, request.saleId, request.issueId,
                                null,
                            )
                            null
                        } catch (violation: SalesRuleViolation) {
                            violation.rule
                        }
                    }
                }
            }
            if (preRule != null) {
                ProposedOutcome.Reject("sales.stock.rule_rejected",
                    LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(preRule)))
            } else {
                val lines = checkNotNull(order.stockRequirements.normalizedLines).map {
                    LocalStockAllocationRequest(it.portionId, it.skuId, it.warehouseId, it.quantity, it.serialId)
                }
                val definitions = quotes.reservationBefore(command, lines)
                val demand = LocalStockReservationDemand(request.reservationId, CollectionBinding(order.id, order.quote.revision,
                    request.collectionId, command.actorId, CollectionExposure.UNKNOWN), order.id, order.quote.revision.next(),
                    lines, request.reservationExpiresAt)
                if (requireNativeRetailInsufficiency(command, demand, definitions, stock)) {
                    ProposedOutcome.Reject("sales.stock.unavailable",
                        LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED)))
                } else {
                    return false
                }
            }
            }
        }
        else -> return false
    }
    command.requireNormalizedStockRejection(expected, setOf(orderResource(id), orderResource(owner),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)))
    return true
}

private suspend fun historicalSourcePresent(command: RuntimeHistoricalCommand, key: AggregateKey,
    sourceClaims: List<ClaimKey>, companionKeys: List<AggregateKey> = emptyList()): Boolean {
    if (command.aggregateSource(key) != null) return true
    check(sourceClaims.all { command.claim(it) == null } && companionKeys.all { command.aggregateSource(it) == null }) {
        "sales.source.incomplete"
    }
    return false
}

private suspend fun historicalCustodianPresent(command: RuntimeHistoricalCommand, id: com.ukkera.pos.types.DomainId): Boolean =
    historicalSourcePresent(command, LocalSalesStoreProfile.key(LocalSalesStoreProfile.CUSTODIAN_KIND, id),
        listOf(configuredClaim(LocalSalesStoreProfile.CUSTODIAN_KIND, id), LocalSalesStoreProfile.activeCustodian(id)),
        listOf(LocalSalesStoreProfile.key(LocalSalesStoreProfile.WORK_KIND, id)))

private suspend fun historicalOrderPresent(command: RuntimeHistoricalCommand, id: com.ukkera.pos.types.DomainId): Boolean {
    val key = LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, id)
    return historicalSourcePresent(command, key,
        listOf(LocalSalesStoreProfile.unique("order", id), LocalSalesStoreProfile.unique("sale_order", id)),
        listOf(LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_CONTEXT_KIND, id), commerceLinkKey(key)))
}

private suspend fun historicalCollectionPresent(command: RuntimeHistoricalCommand, id: com.ukkera.pos.types.DomainId): Boolean {
    val key = LocalSalesStoreProfile.key(LocalSalesStoreProfile.COLLECTION_KIND, id)
    return historicalSourcePresent(command, key,
        listOf(LocalSalesStoreProfile.unique("collection", id)),
        listOf(commerceLinkKey(key)))
}

private suspend fun historicalCashSessionPresent(command: RuntimeHistoricalCommand, id: com.ukkera.pos.types.DomainId): Boolean =
    historicalSourcePresent(command, CashNonSaleStoreProfile.sessionKey(id),
        listOf(LocalSalesStoreProfile.unique("cash_session", id), cashCountHistoryClaim(id)),
        listOf(LocalSalesStoreProfile.key(LocalSalesStoreProfile.CLOSING_COUNT_INDEX_KIND, id),
            LocalSalesStoreProfile.key(LocalSafeFloatCodec.SESSION_INDEX_KIND, id)))
