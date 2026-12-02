package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.*
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*

/** Exact safe-float original program. Inputs are the active native BEFORE cut and already
 * joined source originals, never current rows, a reconstructed command or a stored balance.
 * The core separately proves captured original authority and every literal native effect. */
public class LocalSafeFloatHistoryProducer : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalSafeFloatCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val original = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command !in commands || command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            original.nativeOriginalProvenance != null) return false
        check(original.scope == command.scope && original.operationId == command.operationId &&
            original.command == command.command && original.originalActorId == command.actorId &&
            original.semanticDigest == command.semanticDigest && original.authenticationId == command.authenticationId &&
            original.policyRevision == command.policyRevision && original.recordedAt == command.recordedAt &&
            original.normalized == command.normalized && LocalSafeFloatCodec.normalize(command.normalized) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val program = Program(command)
        val expected = when (val request = LocalSafeFloatCodec.decode(command.normalized)) {
            is LocalSafeFloatRequestV1.Issue -> program.issue(request)
            is LocalSafeFloatRequestV1.Receive -> program.receive(request)
            is LocalSafeFloatRequestV1.Recall -> program.recall(request)
        }
        val resources = program.resources + RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId)
        if (!original.committed) {
            val refused = expected as? ProposedOutcome.Reject ?: return false
            command.requireSafeFloatRejection(refused, resources)
            return true
        }
        val applied = expected as? ProposedOutcome.Apply ?: return false
        check(original.code == "committed")
        command.requireLegacyEffects(applied, resources)
        return true
    }

    private class Program(private val command: RuntimeHistoricalCommand) {
        private val local = LocalSalesScope.from(command.scope)
        private val cash = LocalCashHistoryRead(command)
        private val facts = object : BusinessFactRead by RuntimeHistoricalBusinessRead(command) {
            override suspend fun aggregate(key: AggregateKey): StoredAggregate? = command.aggregateSource(key)?.row
        }
        var resources: Set<RecoveryResourceKey> = emptySet()
            private set

        private suspend fun requirement(action: SecurityAction, target: DomainId, revision: Revision,
            owner: DomainId, reason: String, amount: Money? = null) {
            command.requireRequirement(salesAuthorizationRequirement(action, command.scope, target, revision,
                command.operationId, command.semanticDigest, reason, owner, amount))
        }

        private suspend fun unavailable(action: SecurityAction, target: DomainId, revision: Revision): ProposedOutcome {
            resources = setOf(cashResource(target))
            requirement(action, target, revision, command.actorId, "cash.safe.float.unavailable")
            return refused(LocalSafeFloatRefusalV1.NOT_AVAILABLE)
        }

        suspend fun issue(request: LocalSafeFloatRequestV1.Issue): ProposedOutcome {
            if (!localSalesSourcePresent(facts, LocalSalesStoreProfile.key(LocalSalesStoreProfile.SAFE_KIND, request.safeId),
                    listOf(configuredClaim(LocalSalesStoreProfile.SAFE_KIND, request.safeId)), listOf(ledgerKey(request.safeId))) ||
                !localSalesSourcePresent(facts, CashNonSaleStoreProfile.sessionKey(request.sessionId),
                    listOf(LocalSalesStoreProfile.unique("cash_session", request.sessionId)), listOf(indexKey(request.sessionId))))
                return unavailable(SecurityAction.CASH_TRANSFER, request.safeId, request.expectedLedgerRevision)
            val safe = cash.safe(request.safeId).value
            val cut = cash.cash(request.sessionId)
            val stored = ledger(safe)
            val index = index(request.sessionId)
            val duplicate = command.claim(floatClaim(request.floatId)) != null || facts.aggregate(floatKey(request.floatId)) != null ||
                financialSourceAllocated(facts, request.floatId)
            val before = stored?.value?.domain() ?: SafeFloatLedger(command.scope, safe.id, Revision(0),
                Money(safe.received.currency, 0), Money(safe.received.currency, 0))
            resources = cashResources(cut) + setOf(cashResource(safe.id), cashResource(safe.custodianId), cashResource(request.floatId))
            requirement(SecurityAction.CASH_TRANSFER, safe.id, request.expectedLedgerRevision, safe.custodianId,
                "cash.safe.float.issue", request.amount)
            return when {
                duplicate -> refused(LocalSafeFloatRefusalV1.DUPLICATE)
                safe.custodianId != command.actorId -> refused(LocalSafeFloatRefusalV1.NOT_CUSTODIAN)
                cut.session.value.custodianId == command.actorId -> refused(LocalSafeFloatRefusalV1.SAME_CUSTODIAN)
                safe.revision != request.expectedSafeRevision || before.revision != request.expectedLedgerRevision -> refused(LocalSafeFloatRefusalV1.STALE)
                safe.received.currency != request.amount.currency || cut.session.value.expectedCash.currency != request.amount.currency ->
                    refused(LocalSafeFloatRefusalV1.CURRENCY_MISMATCH)
                cut.session.value.status != CashSessionStatus.OPEN -> refused(LocalSafeFloatRefusalV1.SESSION_NOT_OPEN)
                stored?.value?.awaiting.orEmpty().size >= LocalSafeFloatCodec.MAX_OPEN ||
                    index?.value?.floatIds.orEmpty().size >= LocalSafeFloatCodec.MAX_OPEN -> refused(LocalSafeFloatRefusalV1.CAPACITY_REQUIRED)
                else -> domainOutcome(false) {
                    val after = SafeFloats.originalIssueValue(safe.readSet(), safe.received, before, request.expectedLedgerRevision,
                        cut.session.value, request.floatId, request.amount, request.evidence.domain(command.actorId), command.actorId)
                    safeFloatIssueOutcome(after.float, after.ledger, stored, index, command.scope, command.operationId, command.recordedAt)
                }
            }
        }

        suspend fun receive(request: LocalSafeFloatRequestV1.Receive): ProposedOutcome {
            if (!localSalesSourcePresent(facts, floatKey(request.floatId), listOf(floatClaim(request.floatId))))
                return unavailable(SecurityAction.CASH_RECEIVE, request.floatId, request.expectedFloatRevision)
            val float = float(request.floatId)
            val cut = cash.cash(float.value.sessionId)
            val safe = cash.safe(float.value.safeId).value
            val stored = checkNotNull(ledger(safe))
            check(float.value.status != LocalSafeFloatStatusV1.AWAITING_RECEIPT || float.value.id in stored.value.awaiting)
            resources = cashResources(cut) + setOf(cashResource(safe.id), cashResource(float.value.id))
            requirement(SecurityAction.CASH_RECEIVE, float.value.id, request.expectedFloatRevision,
                float.value.receivingCustodianId, "cash.safe.float.receive", float.value.amount)
            return when {
                float.value.revision != request.expectedFloatRevision || cut.session.value.revision != request.expectedSessionRevision ->
                    refused(LocalSafeFloatRefusalV1.STALE)
                float.value.status != LocalSafeFloatStatusV1.AWAITING_RECEIPT -> refused(LocalSafeFloatRefusalV1.ALREADY_SETTLED)
                request.counted.currency != float.value.amount.currency -> refused(LocalSafeFloatRefusalV1.CURRENCY_MISMATCH)
                else -> domainOutcome(true) {
                    val counted = CountedCash(request.counted, request.evidence.domain(command.actorId))
                    val after = SafeFloats.originalReceiveValue(float.value.domain(local), request.expectedFloatRevision,
                        cut.session.value, request.expectedSessionRevision, counted, command.actorId)
                    val value = after.float.view(float.value.issueOperationId, float.value.issuedAt)
                    val ledger = stored.value.copy(awaiting = stored.value.awaiting - float.value.id)
                    check(after.session.custodianId == command.actorId && counted.evidence.actorId == command.actorId)
                    val movement = LocalCashMovementFact(local, value.id, command.operationId, command.actorId,
                        after.session.id, CashMovementKind.SAFE_FLOAT_RECEIPT.name, value.amount,
                        Money(value.amount.currency, 0), Money(value.amount.currency, 0), request.evidence,
                        null, command.recordedAt)
                    ProposedOutcome.Apply(LocalSafeFloatCodec.result(LocalSafeFloatResultV1.Recorded(value, null, after.session.revision)),
                        listOf(rootWrite(LocalSafeFloatCodec.FLOAT_KIND, value.id, SafeFloatRecordV1(local, value),
                            SafeFloatRecordV1.serializer(), float.stored),
                            rootWrite(LocalSafeFloatCodec.LEDGER_KIND, ledger.safeId, ledger, SafeFloatLedgerRecordV1.serializer(), stored.stored),
                            cashWrite(after.session, cut.session.stored),
                            rootWrite(LocalSalesStoreProfile.MOVEMENT_KIND, value.id, movement,
                                LocalCashMovementFact.serializer(), null)), emptyList())
                }
            }
        }

        suspend fun recall(request: LocalSafeFloatRequestV1.Recall): ProposedOutcome {
            if (!localSalesSourcePresent(facts, floatKey(request.floatId), listOf(floatClaim(request.floatId))))
                return unavailable(SecurityAction.CASH_TRANSFER, request.floatId, request.expectedFloatRevision)
            val float = float(request.floatId)
            val safe = cash.safe(float.value.safeId).value
            val stored = checkNotNull(ledger(safe))
            resources = setOf(cashResource(safe.id), cashResource(float.value.sessionId), cashResource(float.value.id))
            requirement(SecurityAction.CASH_TRANSFER, float.value.id, request.expectedFloatRevision,
                float.value.safeCustodianId, "cash.safe.float.recall", float.value.amount)
            return when {
                float.value.revision != request.expectedFloatRevision || stored.value.revision != request.expectedLedgerRevision ->
                    refused(LocalSafeFloatRefusalV1.STALE)
                float.value.status != LocalSafeFloatStatusV1.AWAITING_RECEIPT -> refused(LocalSafeFloatRefusalV1.ALREADY_SETTLED)
                else -> domainOutcome(false) {
                    val after = SafeFloats.originalRecallValue(float.value.domain(local), request.expectedFloatRevision,
                        stored.value.domain(), request.expectedLedgerRevision, request.evidence.domain(command.actorId), request.reason, command.actorId)
                    val value = after.float.view(float.value.issueOperationId, float.value.issuedAt)
                    val ledger = stored.value.copy(revision = after.ledger.revision, recalled = after.ledger.recalled,
                        awaiting = stored.value.awaiting - float.value.id)
                    ProposedOutcome.Apply(LocalSafeFloatCodec.result(LocalSafeFloatResultV1.Recorded(value, after.ledger.revision, null)),
                        listOf(rootWrite(LocalSafeFloatCodec.FLOAT_KIND, value.id, SafeFloatRecordV1(local, value),
                            SafeFloatRecordV1.serializer(), float.stored),
                            rootWrite(LocalSafeFloatCodec.LEDGER_KIND, ledger.safeId, ledger, SafeFloatLedgerRecordV1.serializer(), stored.stored)), emptyList())
                }
            }
        }

        private suspend fun ledger(safe: LocalSafeState): LocalSalesRow<SafeFloatLedgerRecordV1>? {
            val row = facts.aggregate(ledgerKey(safe.id)) ?: return null
            check(row.schema == LocalSalesStoreProfile.schema(LocalSafeFloatCodec.LEDGER_KIND))
            val value = decodeLocalSalesSource(row.payload, SafeFloatLedgerRecordV1.serializer())
            check(value.scope.value() == command.scope && value.safeId == safe.id && value.revision.value > 0 &&
                value.issued.currency == safe.received.currency && value.awaiting.size <= LocalSafeFloatCodec.MAX_OPEN &&
                value.awaiting.distinct().size == value.awaiting.size)
            validateLocalSalesSource { value.domain() }
            return LocalSalesRow(row, value)
        }

        private suspend fun index(id: DomainId): LocalSalesRow<SafeFloatSessionIndexV1>? {
            val row = facts.aggregate(indexKey(id)) ?: return null
            check(row.schema == LocalSalesStoreProfile.schema(LocalSafeFloatCodec.SESSION_INDEX_KIND))
            val value = decodeLocalSalesSource(row.payload, SafeFloatSessionIndexV1.serializer())
            check(value.scope.value() == command.scope && value.sessionId == id && value.floatIds.size <= LocalSafeFloatCodec.MAX_OPEN &&
                value.floatIds.distinct().size == value.floatIds.size)
            return LocalSalesRow(row, value)
        }

        private suspend fun float(id: DomainId): LocalSalesRow<LocalSafeFloatViewV1> {
            val row = checkNotNull(facts.aggregate(floatKey(id)))
            check(row.schema == LocalSalesStoreProfile.schema(LocalSafeFloatCodec.FLOAT_KIND))
            val value = decodeLocalSalesSource(row.payload, SafeFloatRecordV1.serializer())
            check(value.scope.value() == command.scope && value.view.id == id && value.view.revision == row.domainRevision() &&
                command.claim(floatClaim(id)) == value.view.safeId)
            validateLocalSalesSource { value.view.domain(value.scope) }
            return LocalSalesRow(row, value.view)
        }
    }

    private companion object {
        fun floatClaim(id: DomainId) = LocalSalesStoreProfile.unique("safe_float", id)
        fun floatKey(id: DomainId) = LocalSalesStoreProfile.key(LocalSafeFloatCodec.FLOAT_KIND, id)
        fun ledgerKey(id: DomainId) = LocalSalesStoreProfile.key(LocalSafeFloatCodec.LEDGER_KIND, id)
        fun indexKey(id: DomainId) = LocalSalesStoreProfile.key(LocalSafeFloatCodec.SESSION_INDEX_KIND, id)
        fun refused(reason: LocalSafeFloatRefusalV1): ProposedOutcome = ProposedOutcome.Reject("cash.safe.float.refused",
            LocalSafeFloatCodec.result(LocalSafeFloatResultV1.Refused(reason)))
        inline fun domainOutcome(receiving: Boolean, block: () -> ProposedOutcome): ProposedOutcome = try { block() }
            catch (failure: SalesRuleViolation) { refused(safeFloatRuleRefusal(failure.rule, receiving)) }
    }
}
