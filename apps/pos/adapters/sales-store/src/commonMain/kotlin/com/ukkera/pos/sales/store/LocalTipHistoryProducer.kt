package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.salesAuthorizationRequirement
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision

/** Exact voluntary-tip native history producer over genuine BEFORE sources. */
public class LocalTipHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalTipCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val original = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command !in commands || command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            original.nativeOriginalProvenance != null) return false
        check(original.scope == command.scope && original.operationId == command.operationId && original.command == command.command &&
            original.originalActorId == command.actorId && original.semanticDigest == command.semanticDigest &&
            original.authenticationId == command.authenticationId && original.policyRevision == command.policyRevision &&
            original.recordedAt == command.recordedAt && original.normalized == command.normalized &&
            LocalTipCodec.normalize(command.normalized) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val local = LocalSalesScope.from(command.scope)
        val source = NativeBusinessOriginalProgram(command)
        val facts = object : BusinessFactRead by source {
            override suspend fun aggregate(key: AggregateKey): StoredAggregate? = source.aggregateSource(key)?.row
        }
        val cash = LocalCashHistoryRead(command)
        val request = LocalTipCodec.decode(command.normalized) as LocalTipRequestV1.Record
        val resources: Set<RecoveryResourceKey>
        val expected: ProposedOutcome
        if (facts.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, request.saleId)) == null ||
            !localSalesSourcePresent(facts, CashNonSaleStoreProfile.sessionKey(request.sessionId),
                listOf(LocalSalesStoreProfile.unique("cash_session", request.sessionId)))) {
            resources = setOf(cashResource(request.sessionId), entitlementResource(request.saleId))
            command.requireRequirement(salesAuthorizationRequirement(SecurityAction.CASH_MOVE, command.scope,
                request.sessionId, request.expectedSessionRevision, command.operationId, command.semanticDigest,
                "sales.tip.unavailable", command.actorId, null))
            expected = tipRefused(LocalTipRefusalV1.NOT_AVAILABLE)
        } else {
            val cut = cash.cash(request.sessionId)
            val sale = retailHistorySaleSource(source, request.saleId)
            val paid = sale.sale.value
            val session = cut.session.value
            val index = tipSaleIndex(facts, paid.id)
            val duplicate = command.claim(LocalTipCodec.claim(request.tipId)) != null ||
                facts.aggregate(LocalTipCodec.key(request.tipId)) != null
            resources = cashResources(cut) + setOf(entitlementResource(paid.id), entitlementResource(request.tipId))
            command.requireRequirement(salesAuthorizationRequirement(SecurityAction.CASH_MOVE, command.scope,
                session.id, request.expectedSessionRevision, command.operationId, command.semanticDigest,
                "sales.tip.record", session.custodianId, request.amount))
            expected = when {
                duplicate -> tipRefused(LocalTipRefusalV1.DUPLICATE)
                session.revision != request.expectedSessionRevision -> tipRefused(LocalTipRefusalV1.STALE)
                session.custodianId != command.actorId -> tipRefused(LocalTipRefusalV1.NOT_CUSTODIAN)
                session.status != CashSessionStatus.OPEN -> tipRefused(LocalTipRefusalV1.SESSION_NOT_OPEN)
                session.expectedCash.currency != request.amount.currency || paid.quote.currency != request.amount.currency ->
                    tipRefused(LocalTipRefusalV1.CURRENCY_MISMATCH)
                (index?.value?.tipIds?.size ?: 0) >= LocalTipCodec.MAX_PER_SALE -> tipRefused(LocalTipRefusalV1.CAPACITY_REQUIRED)
                else -> {
                    val tip = LocalTipViewV1(
                        request.tipId, paid.id, session.id, command.actorId,
                        request.tenderKind, request.custodyAccount, request.amount,
                        LocalCashActorEvidenceV1(request.evidence.evidenceId, command.actorId, request.evidence.occurredAt),
                        request.reference, command.operationId, command.recordedAt,
                    )
                    val nextIndex = TipSaleIndexV1(local, paid.id, index?.value?.tipIds.orEmpty() + tip.tipId)
                    ProposedOutcome.Apply(
                        LocalTipCodec.result(LocalTipResultV1.Recorded(tip)),
                        listOf(
                            rootWrite(LocalTipCodec.KIND, tip.tipId, TipRecordV1(local, tip), TipRecordV1.serializer(), null),
                            rootWrite(LocalTipCodec.SALE_INDEX_KIND, paid.id, nextIndex, TipSaleIndexV1.serializer(), index?.stored),
                        ),
                        listOf(ClaimChange.Acquire(LocalTipCodec.claim(tip.tipId), paid.id)),
                    )
                }
            }
        }
        val allResources = resources + RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)
        if (!original.committed) {
            val refused = expected as? ProposedOutcome.Reject ?: return false
            command.requireTipRejection(refused, allResources)
        } else {
            val applied = expected as? ProposedOutcome.Apply ?: return false
            check(original.code == "committed")
            command.requireLegacyEffects(applied, allResources)
        }
        return true
    }
}
