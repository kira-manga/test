package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.*
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

/** Exact deposit original program over genuine native BEFORE sources. Signed original
 * terms and whole earlier writers are mandatory; current catalog/shape/equal cash cannot
 * replace them. Arithmetic yields inert values and never reconstructs authority. */
public class LocalDepositHistoryProducer(private val terms: HistoricalDepositTermsSource) : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalDepositCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val original = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command !in commands || command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            original.nativeOriginalProvenance != null) return false
        check(original.scope == command.scope && original.operationId == command.operationId && original.command == command.command &&
            original.originalActorId == command.actorId && original.semanticDigest == command.semanticDigest &&
            original.authenticationId == command.authenticationId && original.policyRevision == command.policyRevision &&
            original.recordedAt == command.recordedAt && original.normalized == command.normalized &&
            LocalDepositCodec.normalize(command.normalized) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val program = Program(command, terms)
        val expected = when (val request = LocalDepositCodec.decode(command.normalized)) {
            is LocalDepositRequestV1.Collect -> program.collect(request)
            is LocalDepositRequestV1.Refund -> program.refund(request)
        }
        val resources = program.resources + RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)
        if (!original.committed) {
            val refused = expected as? ProposedOutcome.Reject ?: return false
            command.requireDepositRejection(refused, resources)
        } else {
            val applied = expected as? ProposedOutcome.Apply ?: return false
            check(original.code == "committed")
            command.requireLegacyEffects(applied, resources)
        }
        return true
    }

    private class Program(private val command: RuntimeHistoricalCommand, private val terms: HistoricalDepositTermsSource) {
        private val local = LocalSalesScope.from(command.scope)
        private val source = NativeBusinessOriginalProgram(command)
        private val facts = object : BusinessFactRead by source {
            override suspend fun aggregate(key: AggregateKey): StoredAggregate? = source.aggregateSource(key)?.row
        }
        private val cash = LocalCashHistoryRead(command)
        var resources: Set<RecoveryResourceKey> = emptySet()
            private set

        private suspend fun requirement(action: SecurityAction, target: DomainId, revision: Revision,
            owner: DomainId, reason: String, amount: Money? = null) {
            command.requireRequirement(salesAuthorizationRequirement(action, command.scope, target, revision,
                command.operationId, command.semanticDigest, reason, owner, amount))
        }

        private suspend fun unavailable(action: SecurityAction, target: DomainId, revision: Revision): ProposedOutcome {
            resources = setOf(entitlementResource(target), cashResource(target))
            requirement(action, target, revision, command.actorId, "sales.deposit.unavailable")
            return refused(LocalDepositRefusalV1.NOT_AVAILABLE)
        }

        suspend fun collect(request: LocalDepositRequestV1.Collect): ProposedOutcome {
            if (facts.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, request.saleId)) == null ||
                !localSalesSourcePresent(facts, CashNonSaleStoreProfile.sessionKey(request.sessionId),
                    listOf(LocalSalesStoreProfile.unique("cash_session", request.sessionId))))
                return unavailable(SecurityAction.CASH_MOVE, request.sessionId, request.expectedSessionRevision)
            val cut = cash.cash(request.sessionId)
            val sale = retailHistorySaleSource(source, request.saleId)
            if (sale.priceSources?.value?.normalizedStock != true)
                return unavailable(SecurityAction.CASH_MOVE, request.sessionId, request.expectedSessionRevision)
            val paid = sale.sale.value
            val line = paid.quote.lines.singleOrNull { it.portionId == request.portionId }
            val price = checkNotNull(sale.priceSources).value.sources.singleOrNull { it.portionId == request.portionId }
            if (line == null || price == null || line.quantity.scale != 0 || line.quantity.scaled <= 0)
                return unavailable(SecurityAction.CASH_MOVE, request.sessionId, request.expectedSessionRevision)
            // Unqualified source failures propagate: they never mean signed absence or
            // a recorded refusal. The installed live path defers them without recording.
            val prepared = terms.originalTerms(source, paid, price)
            if (prepared == null) {
                resources = cashResources(cut)
                requirement(SecurityAction.CASH_MOVE, request.sessionId, request.expectedSessionRevision,
                    cut.session.value.custodianId, "sales.deposit.no_terms", Money(cut.session.value.expectedCash.currency, 0))
                return refused(LocalDepositRefusalV1.NO_DEPOSIT_TERMS)
            }
            check(prepared.terms.skuId == price.skuId && prepared.terms.publicationId == price.companyPublicationId)
            val index = saleIndex(facts, request.saleId)
            val duplicate = command.claim(LocalDepositCodec.claim(request.depositId)) != null ||
                command.claim(LocalDepositCodec.portionClaim(request.portionId)) != null ||
                facts.aggregate(LocalDepositCodec.key(request.depositId)) != null || financialSourceAllocated(facts, request.depositId)
            val amount = amount(prepared.terms.amountPerContainer, request.containers)
            val session = cut.session.value
            resources = cashResources(cut) + setOf(entitlementResource(paid.id), entitlementResource(request.depositId)) + prepared.recoveryResources
            requirement(SecurityAction.CASH_MOVE, session.id, request.expectedSessionRevision, session.custodianId,
                "sales.deposit.collect", amount)
            return when {
                duplicate -> refused(LocalDepositRefusalV1.DUPLICATE)
                amount == null || request.containers > line.quantity.scaled -> refused(LocalDepositRefusalV1.CONTAINERS_EXCEEDED)
                session.revision != request.expectedSessionRevision -> refused(LocalDepositRefusalV1.STALE)
                session.custodianId != command.actorId -> refused(LocalDepositRefusalV1.NOT_CUSTODIAN)
                session.status != CashSessionStatus.OPEN -> refused(LocalDepositRefusalV1.SESSION_NOT_OPEN)
                session.expectedCash.currency != amount.currency -> refused(LocalDepositRefusalV1.CURRENCY_MISMATCH)
                index?.value?.depositIds.orEmpty().size >= LocalDepositCodec.MAX_PER_SALE -> refused(LocalDepositRefusalV1.CAPACITY_REQUIRED)
                else -> domainOutcome {
                    val after = Deposits.originalCollectValue(DepositSaleSource(paid.scope, paid.id, request.portionId,
                        line.quantity.scaled, prepared.terms), session, request.expectedSessionRevision, request.depositId,
                        request.containers, request.evidence.domain(command.actorId), command.actorId)
                    val value = LocalDepositViewV1(after.deposit.id, after.deposit.revision, paid.id, request.portionId,
                        prepared.terms.skuId, prepared.terms.publicationId, prepared.terms.amountPerContainer,
                        prepared.terms.liabilityMappingId, prepared.terms.taxCategoryId, after.deposit.containers, 0,
                        after.deposit.collectorId, session.id, request.evidence.local(command.actorId), command.operationId,
                        command.recordedAt)
                    val nextIndex = DepositSaleIndexV1(local, paid.id, index?.value?.depositIds.orEmpty() + value.id)
                    ProposedOutcome.Apply(LocalDepositCodec.result(LocalDepositResultV1.Recorded(value, after.session.revision)),
                        listOf(rootWrite(LocalDepositCodec.KIND, value.id, DepositRecordV1(local, value), DepositRecordV1.serializer(), null),
                            rootWrite(LocalDepositCodec.SALE_INDEX_KIND, paid.id, nextIndex, DepositSaleIndexV1.serializer(), index?.stored),
                            cashWrite(after.session, cut.session.stored), movement(value.id, session.id, CashMovementKind.DEPOSIT_COLLECTED,
                                amount, request.evidence)),
                        listOf(ClaimChange.Acquire(LocalDepositCodec.claim(value.id), paid.id),
                            ClaimChange.Acquire(LocalDepositCodec.portionClaim(request.portionId), value.id),
                            ClaimChange.Acquire(CashNonSaleStoreProfile.cashSourceClaim(value.id), session.id)))
                }
            }
        }

        suspend fun refund(request: LocalDepositRequestV1.Refund): ProposedOutcome {
            if (!localSalesSourcePresent(facts, LocalDepositCodec.key(request.depositId), listOf(LocalDepositCodec.claim(request.depositId))) ||
                !localSalesSourcePresent(facts, CashNonSaleStoreProfile.sessionKey(request.sessionId),
                    listOf(LocalSalesStoreProfile.unique("cash_session", request.sessionId))))
                return unavailable(SecurityAction.REFUND_RECORD, request.depositId, request.expectedDepositRevision)
            val stored = storedDeposit(facts, request.depositId)
            val deposit = stored.value
            val cut = cash.cash(request.sessionId)
            val session = cut.session.value
            val duplicate = command.claim(LocalDepositCodec.refundClaim(request.refundId)) != null || financialSourceAllocated(facts, request.refundId)
            val amount = amount(deposit.amountPerContainer, request.containers)
            resources = cashResources(cut) + setOf(entitlementResource(deposit.saleId), entitlementResource(deposit.id), entitlementResource(request.refundId))
            requirement(SecurityAction.REFUND_RECORD, deposit.id, request.expectedDepositRevision, command.actorId, "sales.deposit.refund", amount)
            return when {
                duplicate -> refused(LocalDepositRefusalV1.DUPLICATE)
                amount == null || request.containers > deposit.containers - deposit.returned -> refused(LocalDepositRefusalV1.CONTAINERS_EXCEEDED)
                deposit.revision != request.expectedDepositRevision || session.revision != request.expectedSessionRevision -> refused(LocalDepositRefusalV1.STALE)
                session.custodianId != command.actorId -> refused(LocalDepositRefusalV1.NOT_CUSTODIAN)
                session.status != CashSessionStatus.OPEN -> refused(LocalDepositRefusalV1.SESSION_NOT_OPEN)
                session.expectedCash.currency != amount.currency -> refused(LocalDepositRefusalV1.CURRENCY_MISMATCH)
                deposit.refunds.size >= LocalDepositCodec.MAX_REFUNDS -> refused(LocalDepositRefusalV1.CAPACITY_REQUIRED)
                else -> domainOutcome {
                    val after = Deposits.originalRefundValue(deposit.domain(local), request.expectedDepositRevision,
                        session, request.expectedSessionRevision, request.refundId, request.containers,
                        request.evidence.domain(command.actorId), command.actorId)
                    val next = deposit.copy(revision = after.deposit.revision, returned = after.deposit.returned,
                        refunds = deposit.refunds + LocalDepositRefundV1(request.refundId, command.operationId, session.id,
                            request.containers, amount, request.evidence.local(command.actorId), command.recordedAt))
                    ProposedOutcome.Apply(LocalDepositCodec.result(LocalDepositResultV1.Recorded(next, after.session.revision)),
                        listOf(rootWrite(LocalDepositCodec.KIND, next.id, DepositRecordV1(local, next), DepositRecordV1.serializer(), stored.stored),
                            cashWrite(after.session, cut.session.stored), movement(request.refundId, session.id,
                                CashMovementKind.DEPOSIT_REFUNDED, -amount, request.evidence)),
                        listOf(ClaimChange.Acquire(LocalDepositCodec.refundClaim(request.refundId), deposit.id),
                            ClaimChange.Acquire(CashNonSaleStoreProfile.cashSourceClaim(request.refundId), session.id)))
                }
            }
        }

        private fun movement(id: DomainId, session: DomainId, kind: CashMovementKind, delta: Money,
            evidence: LocalCashEvidenceV1): AggregateChange = rootWrite(LocalSalesStoreProfile.MOVEMENT_KIND, id,
            LocalCashMovementFact(local, id, command.operationId, command.actorId, session, kind.name, delta,
                Money(delta.currency, 0), Money(delta.currency, 0), evidence, null, command.recordedAt), LocalCashMovementFact.serializer(), null)
    }

    private companion object {
        fun amount(per: Money, count: Long): Money? = if (per.minor > Long.MAX_VALUE / count) null else Money(per.currency, per.minor * count)
        fun LocalCashEvidenceV1.local(actor: DomainId) = LocalCashActorEvidenceV1(evidenceId, actor, occurredAt)
        fun refused(reason: LocalDepositRefusalV1): ProposedOutcome.Reject = ProposedOutcome.Reject("sales.deposit.refused",
            LocalDepositCodec.result(LocalDepositResultV1.Refused(reason)))
        inline fun domainOutcome(block: () -> ProposedOutcome): ProposedOutcome = try { block() }
            catch (failure: SalesRuleViolation) { refused(depositRuleRefusal(failure.rule)) }
    }
}
