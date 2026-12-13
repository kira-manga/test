package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.ExchangeOffsetSlice
import com.ukkera.pos.sales.Exchanges
import com.ukkera.pos.sales.SalesSnapshotLinks
import com.ukkera.pos.sales.SalesRuleViolation
import com.ukkera.pos.sales.salesAuthorizationRequirement
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Money

/** Whole positive exchange calculation on the actual original BEFORE. Observed
 * collection bytes, a stored exchange shape or equal totals cannot supply a return
 * obligation. Every earlier writer is already whole-joined by the owning program. */
public class LocalExchangeHistoryProducer : RuntimeHistoryBusinessProducer {
    override val commands: Set<CommandKey> = setOf(LocalExchangeCodec.COMMAND)

    override suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val original = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command !in commands || command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            original.nativeOriginalProvenance != null) return false
        if (original.committed) requireOriginal(NativeBusinessOriginalProgram(command))
        else requireRefusalOriginal(command)
        return true
    }

    /** Refusals have no committed read-observation writes. Qualify the actual native
     * BEFORE/dependencies and every earlier whole writer; never fabricate observations
     * or invoke the positive original's observation-completion API for this lane. */
    private suspend fun requireRefusalOriginal(native: RuntimeHistoricalCommand) {
        val source = NativeBusinessOriginalProgram(native)
        val command = object : BusinessOriginalProgram by source {
            override suspend fun aggregate(key: AggregateKey): StoredAggregate? = source.aggregateSource(key)?.row
        }
        val original = command.evidence
        check(!original.committed && original.nativeOriginalProvenance == null && original.jobs.isEmpty() &&
            original.scope == native.scope && original.operationId == native.operationId &&
            original.originalActorId == native.actorId && original.command == native.command &&
            original.authenticationId == native.authenticationId && original.policyRevision == native.policyRevision &&
            original.semanticDigest == native.semanticDigest && original.recordedAt == native.recordedAt &&
            original.normalized == native.normalized && LocalExchangeCodec.normalize(native.normalized) == native.normalized &&
            semanticDigest(native.scope, native.actorId, native.command, native.normalized) == native.semanticDigest)
        val request = LocalExchangeCodec.decode(command.normalized)
        val facts = object : BusinessFactRead by command {
            override suspend fun aggregate(key: AggregateKey): StoredAggregate? = command.aggregateSource(key)?.row
        }
        // The same return-before-collection preparation order as live execution.
        val returned = retailHistoryReturnSource(command, request.saleId, request.claimId, request.returnId)
        val row = LocalSalesStorage.required(facts, LocalSalesStoreProfile.key(LocalSalesStoreProfile.COLLECTION_KIND, request.collectionId))
        check(normalizedCollection(row, command.scope).stockRequirements.normalized)
        val ids = request.slices.map { it.attemptId }
        var duplicate = command.claim(LocalExchangeCodec.claim(request.exchangeId)) != null ||
            facts.aggregate(LocalExchangeCodec.key(request.exchangeId)) != null
        for (id in ids) if (financialSourceAllocated(facts, id) ||
            command.claim(LocalSalesStoreProfile.unique("payment_record", id)) != null ||
            command.claim(LocalSalesStoreProfile.unique("refund_record", id)) != null) duplicate = true
        val cut = readOriginalNormalizedCollectionBefore(command, request.collectionId)
        val collection = cut.collection.value
        val order = cut.order.order.value
        val session = cut.cash.session.value
        // A live failure here has no monetary requirement and cannot pass REFUND_RECORD's
        // required-amount authorization. It cannot supply a recorded refusal original.
        check(session.status == CashSessionStatus.OPEN && session.custodianId == command.actorId &&
            collection.collectorId == command.actorId && order.ownerId == collection.collectorId &&
            collection.saleId == null && order.paidSaleId == null && order.handoff == null &&
            order.collectionId == collection.id && order.revision == collection.lockedOrderRevision)
        val link = LocalSalesStorage.required(facts, commerceLinkKey(cut.collection.stored.key), commerceLinkSchema())
        val amount = request.slices.fold(Money(collection.quote.payable.currency, 0)) { sum, slice ->
            check(slice.amount.currency == sum.currency && slice.amount.minor <= Long.MAX_VALUE - sum.minor)
            Money(sum.currency, sum.minor + slice.amount.minor)
        }
        command.requireRequirement(salesAuthorizationRequirement(SecurityAction.REFUND_RECORD, command.scope,
            returned.accepted.value.id, request.expectedReturnRevision, command.operationId, command.semanticDigest,
            "exchange.offset.apply", collection.collectorId, amount))
        val expected = if (duplicate) exchangeRefused(LocalExchangeRefusalV1.DUPLICATE) else try {
            val after = Exchanges.originalOffsetValue(returned.accepted.value, request.expectedReturnRevision, collection,
                request.expectedCollectionRevision, request.exchangeId,
                request.slices.map { ExchangeOffsetSlice(it.attemptId, it.originalPaymentId, it.amount) },
                request.evidence.domain(command.actorId), command.operationId, command.actorId)
            check(after.record.amount == amount)
            SalesSnapshotLinks.requireAcceptedReturn(after.acceptedReturn, returned.original.original.entitlement.value,
                returned.original.claim.value)
            SalesSnapshotLinks.requireCollection(after.collection, order, session)
            // Reuse only exact scalar encoding for typed capacity refusal. This declares
            // no read evidence, positive effects completion or mutable/accepted outcome.
            exchangeScalarOutcome(command.scope, command.operationId, command.actorId, command.semanticDigest,
                request, returned, cut, link, after.acceptedReturn, after.collection, after.record, command.recordedAt)
            null
        } catch (failure: SalesRuleViolation) { salesRejected(failure.rule) }
          catch (_: LocalSalesCapacityExceeded) { salesUnavailable(LocalSalesUnavailable.CAPACITY_REQUIRED) }
          catch (_: LocalSalesWireCapacityExceeded) { salesUnavailable(LocalSalesUnavailable.CAPACITY_REQUIRED) }
        val resources = setOf(entitlementResource(returned.accepted.value.id), entitlementResource(returned.original.claim.value.id),
            entitlementResource(returned.original.original.entitlement.value.saleId), orderResource(returned.work.value.id),
            entitlementResource(request.exchangeId)) + ids.map(::entitlementResource) + collectionResources(cut) +
            returned.original.caseRecoveryResources + RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)
        native.requireExchangeRejection(checkNotNull(expected) { "Original exchange refusal cause not established" }, resources)
    }

    public suspend fun requireOriginal(command: BusinessOriginalProgram) {
        val original = command.evidence
        check(command.command in commands && original.committed && original.code == "committed" &&
            original.nativeOriginalProvenance == null && original.jobs.isEmpty() &&
            LocalExchangeCodec.normalize(command.normalized) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val request = LocalExchangeCodec.decode(command.normalized)
        val collection = readOriginalNormalizedCollectionBefore(command, request.collectionId)
        val returned = retailRefundHistorySources(command, request.saleId, request.claimId, request.returnId,
            collection.collection.value.cashSessionId).returned
        val ids = request.slices.map { it.attemptId }
        check(command.claim(LocalExchangeCodec.claim(request.exchangeId)) == null &&
            command.aggregate(LocalExchangeCodec.key(request.exchangeId)) == null)
        for (id in ids) check(!financialSourceAllocated(command, id) &&
            command.claim(LocalSalesStoreProfile.unique("payment_record", id)) == null &&
            command.claim(LocalSalesStoreProfile.unique("refund_record", id)) == null)

        val current = collection.collection.value
        val order = collection.order.order.value
        val session = collection.cash.session.value
        check(session.status == CashSessionStatus.OPEN && session.custodianId == command.actorId &&
            current.collectorId == command.actorId && order.ownerId == current.collectorId &&
            current.saleId == null && order.paidSaleId == null && order.handoff == null &&
            order.collectionId == current.id && order.revision == current.lockedOrderRevision)
        val link = LocalSalesStorage.required(command, commerceLinkKey(collection.collection.stored.key), commerceLinkSchema())
        val observed = checkNotNull(command.requireLegacyReadEvidence()) { "Original exchange collection reads required" }
        NormalizedPaymentSources(observed).also { it.collection(current, order, session); it.finish(stock = false) }
        val readEvidence = StockReadEvidenceV1.proposedChanges(command.scope,
            StreamedProducerIdentityV2(command.operationId, command.command, command.actorId, command.semanticDigest),
            observed.sources, compressed = observed.usesCompressedFormat)
        val amount = request.slices.fold(Money(current.quote.payable.currency, 0L)) { sum, slice ->
            check(slice.amount.currency == sum.currency && slice.amount.minor <= Long.MAX_VALUE - sum.minor)
            Money(sum.currency, sum.minor + slice.amount.minor)
        }
        command.requireRequirement(salesAuthorizationRequirement(SecurityAction.REFUND_RECORD, command.scope,
            returned.accepted.value.id, request.expectedReturnRevision, command.operationId, command.semanticDigest,
            "exchange.offset.apply", current.collectorId, amount))
        val after = Exchanges.originalOffsetValue(returned.accepted.value, request.expectedReturnRevision, current,
            request.expectedCollectionRevision, request.exchangeId,
            request.slices.map { ExchangeOffsetSlice(it.attemptId, it.originalPaymentId, it.amount) },
            request.evidence.domain(command.actorId), command.operationId, command.actorId)
        check(after.record.amount == amount)
        SalesSnapshotLinks.requireAcceptedReturn(after.acceptedReturn, returned.original.original.entitlement.value,
            returned.original.claim.value)
        SalesSnapshotLinks.requireCollection(after.collection, order, session)
        val resources = setOf(entitlementResource(returned.accepted.value.id), entitlementResource(returned.original.claim.value.id),
            entitlementResource(returned.original.original.entitlement.value.saleId), orderResource(returned.work.value.id),
            entitlementResource(request.exchangeId)) + ids.map(::entitlementResource) + collectionResources(collection) +
            returned.original.caseRecoveryResources + RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)
        command.requireLegacyEffects(exchangeOutcome(command.scope, command.operationId, command.actorId, command.semanticDigest,
            request, returned, collection, link, after.acceptedReturn, after.collection, after.record, readEvidence, command.recordedAt), resources)
    }
}
