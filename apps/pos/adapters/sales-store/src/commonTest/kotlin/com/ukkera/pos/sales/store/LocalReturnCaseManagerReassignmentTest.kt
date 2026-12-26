@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.AggregateKeyPage
import com.ukkera.pos.database.BusinessOriginalAggregate
import com.ukkera.pos.database.BusinessOriginalProgram
import com.ukkera.pos.database.ClaimChange
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.ClaimKeyEntry
import com.ukkera.pos.database.ClaimKeyPage
import com.ukkera.pos.database.CommandContext
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.security.CompanyBusinessPublicationOutput
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.ReadContext
import com.ukkera.pos.database.RetainedAggregateWrite
import com.ukkera.pos.database.RetainedClaimAction
import com.ukkera.pos.database.RetainedClaimChange
import com.ukkera.pos.database.RetainedCommandEvidence
import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.RuntimeHistoricalLocalHandoffRecipient
import com.ukkera.pos.database.StockReadObservations
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.AuthorizationEvaluator
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies #859 Manager Read & Reassignment for Stuck Return Cases:
 * - Cross-owner [LocalReturnCaseQueryV1.ManagerCase] and [LocalReturnCaseQueryV1.ManagerEvents]
 *   authorized via [SecurityAction.ORDER_REASSIGN] while keeping non-manager reads owner-scoped.
 * - Atomic [LocalReturnCaseRequestV1.Reassign] moving [LocalReturnCaseWorkEntryV1] from previous owner
 *   to eligible recipient, appending immutable [LocalReturnCaseActionV1.REASSIGNED] event, preserving
 *   original facts & intake timestamp, and passing [LocalReturnCaseHistoryProducer] replay verification.
 * - Fail-closed rejection when [LocalReturnCaseHandler.prepare] lacks a live transaction handoff view.
 */
class LocalReturnCaseManagerReassignmentTest {
    private val fx = CashStoreFixture()
    private val employeeA = fx.owner
    private val employeeB = fx.other
    private val manager = cashId(6)
    private val unitId = cashId(7)
    private val t0 = fx.now
    private val t1 = UtcInstant.parseCanonical("2026-10-23T12:05:00Z")
    private val t2 = UtcInstant.parseCanonical("2026-10-23T12:10:00Z")

    private fun sampleFacts(saleId: DomainId? = null): LocalReturnCaseFactsV1 = LocalReturnCaseFactsV1(
        asserted = LocalReturnClaimFactsV1(
            saleId = saleId,
            portionId = null,
            quantity = null,
            assertedReceivedAt = null,
            claimedAt = fx.occurred,
            reason = "customer.requested_return",
            evidence = LocalCashEvidenceV1(fx.nextId(), fx.occurred),
        ),
        condition = "unopened.box",
        requestedRemedy = LocalReturnRequestedRemedyV1.REFUND,
        claimTimeZoneId = "UTC",
        claimedReason = LocalReturnClaimReasonV1.CHANGE_OF_MIND,
    )

    @Test
    fun managerReadsCaseAndEventsCrossOwnerWhileOrdinaryReadStaysOwnerScoped() = runTest {
        val store = InMemoryReturnCaseStore(fx.scope)
        val caseId = fx.nextId()
        val saleId = fx.nextId()
        val portionId = fx.nextId()
        val facts = sampleFacts(saleId)

        // Employee A records a pending case and appends receipt evidence.
        val recordOp = fx.nextOperation()
        val recordReq = LocalReturnCaseRequestV1.Record(caseId, facts)
        val recordIdentity = identity(employeeA, recordOp, recordReq)
        val recordOutcome = assertIs<ProposedOutcome.Apply>(
            returnCaseRecordProduction(recordIdentity, recordReq, null, emptySet(), duplicate = false).propose(t0),
        )
        store.commit(employeeA, recordOp, recordReq, recordOutcome, t0)

        val appendOp = fx.nextOperation()
        val binding = LocalReturnCaseReceiptBindingV1(
            saleId = saleId,
            portionId = portionId,
            quantity = Quantity(unitId, 1, 0),
            evidence = LocalCashEvidenceV1(fx.nextId(), t1),
        )
        val appendReq = LocalReturnCaseRequestV1.AppendReceiptEvidence(caseId, Revision(0), binding)
        val appendCut = readReturnCase(store, caseId)
        val appendOutcome = assertIs<ProposedOutcome.Apply>(
            returnCaseAppendProduction(identity(employeeA, appendOp, appendReq), appendReq, appendCut).propose(t1),
        )
        store.commit(employeeA, appendOp, appendReq, appendOutcome, t1)

        val readHandler = LocalReturnCaseReadHandler()

        // Non-owner Employee B receives NotAvailable on ordinary Case and Events reads.
        val otherCaseResult = runRead(readHandler, store, employeeB, LocalReturnCaseQueryV1.Case(caseId))
        assertEquals(LocalReturnCaseReadResultV1.NotAvailable, otherCaseResult.second)
        val otherEventsResult = runRead(readHandler, store, employeeB, LocalReturnCaseQueryV1.Events(caseId))
        assertEquals(LocalReturnCaseReadResultV1.NotAvailable, otherEventsResult.second)

        // Owner Employee A reads Case with ownerId omitted (null) to preserve wire compatibility.
        val (ownerReqs, ownerCase) = runRead(readHandler, store, employeeA, LocalReturnCaseQueryV1.Case(caseId))
        assertEquals(listOf(SecurityAction.RETURN_CLAIM), ownerReqs.map { it.permission.action })
        val ownerCaseView = assertIs<LocalReturnCaseReadResultV1.Case>(ownerCase).value
        assertEquals(caseId, ownerCaseView.summary.caseId)
        assertNull(ownerCaseView.ownerId)

        // Manager M reads ManagerCase and ManagerEvents cross-owner under ORDER_REASSIGN authority.
        val (mgrCaseReqs, mgrCaseRes) = runRead(readHandler, store, manager, LocalReturnCaseQueryV1.ManagerCase(caseId))
        assertEquals(listOf(SecurityAction.ORDER_REASSIGN), mgrCaseReqs.map { it.permission.action })
        val mgrCaseView = assertIs<LocalReturnCaseReadResultV1.Case>(mgrCaseRes).value
        assertEquals(caseId, mgrCaseView.summary.caseId)
        assertEquals(employeeA, mgrCaseView.ownerId)
        assertEquals(facts, mgrCaseView.facts)
        assertEquals(binding, mgrCaseView.binding)
        assertEquals(2, mgrCaseView.eventCount)

        val (mgrEventsReqs, mgrEventsRes) = runRead(readHandler, store, manager, LocalReturnCaseQueryV1.ManagerEvents(caseId))
        assertEquals(listOf(SecurityAction.ORDER_REASSIGN), mgrEventsReqs.map { it.permission.action })
        val mgrEvents = assertIs<LocalReturnCaseReadResultV1.Events>(mgrEventsRes)
        assertEquals(Revision(1), mgrEvents.caseRevision)
        assertEquals(
            listOf(LocalReturnCaseActionV1.RECORDED, LocalReturnCaseActionV1.EVIDENCE_APPENDED),
            mgrEvents.events.map { it.action },
        )
    }

    @Test
    fun reassignAtomicallyMovesWorkIndexAppendsImmutableEventAndVerifiesReplay() = runTest {
        val store = InMemoryReturnCaseStore(fx.scope)
        val caseId = fx.nextId()
        val originalFacts = sampleFacts()

        val recordOp = fx.nextOperation()
        val recordReq = LocalReturnCaseRequestV1.Record(caseId, originalFacts)
        val recordOutcome = assertIs<ProposedOutcome.Apply>(
            returnCaseRecordProduction(identity(employeeA, recordOp, recordReq), recordReq, null, emptySet(), duplicate = false).propose(t0),
        )
        store.commit(employeeA, recordOp, recordReq, recordOutcome, t0)

        val cutBefore = readReturnCase(store, caseId)
        val evidence = LocalCashEvidenceV1(fx.nextId(), t1)

        // Fail-closed refusals: wrong previous owner, stale revision, ineligible recipient.
        val wrongOwnerReq = LocalReturnCaseRequestV1.Reassign(caseId, Revision(0), manager, employeeB, "manager.shift_handover", evidence)
        val wrongOwnerOutcome = assertIs<ProposedOutcome.Reject>(
            returnCaseReassignProduction(identity(manager, fx.nextOperation(), wrongOwnerReq), wrongOwnerReq, cutBefore, null, emptySet(), true).propose(t1),
        )
        assertEquals(LocalReturnCaseResultV1.Refused("OWNER_REQUIRED"), LocalReturnCaseCommandCodecV1.decodeResult(wrongOwnerOutcome.result))

        val staleReq = LocalReturnCaseRequestV1.Reassign(caseId, Revision(1), employeeA, employeeB, "manager.shift_handover", evidence)
        val staleOutcome = assertIs<ProposedOutcome.Reject>(
            returnCaseReassignProduction(identity(manager, fx.nextOperation(), staleReq), staleReq, cutBefore, null, emptySet(), true).propose(t1),
        )
        assertEquals(LocalReturnCaseResultV1.Refused("REVISION_CONFLICT"), LocalReturnCaseCommandCodecV1.decodeResult(staleOutcome.result))

        val ineligibleReq = LocalReturnCaseRequestV1.Reassign(caseId, Revision(0), employeeA, employeeB, "manager.shift_handover", evidence)
        val ineligibleOutcome = assertIs<ProposedOutcome.Reject>(
            returnCaseReassignProduction(identity(manager, fx.nextOperation(), ineligibleReq), ineligibleReq, cutBefore, null, emptySet(), false).propose(t1),
        )
        assertEquals(LocalReturnCaseResultV1.Refused("PERMISSION_DENIED"), LocalReturnCaseCommandCodecV1.decodeResult(ineligibleOutcome.result))

        // Authorized atomic reassignment from Employee A to eligible Employee B.
        val reassignOp = fx.nextOperation()
        val reassignReq = LocalReturnCaseRequestV1.Reassign(
            caseId = caseId,
            expectedCaseRevision = Revision(0),
            previousOwnerId = employeeA,
            recipientId = employeeB,
            reasonCode = "manager.shift_handover",
            evidence = evidence,
        )
        val reassignProduction = returnCaseReassignProduction(
            identity = identity(manager, reassignOp, reassignReq),
            request = reassignReq,
            cut = cutBefore,
            recipientWork = findReturnCaseWork(store, employeeB),
            recipientDependencies = emptySet(),
            recipientEligible = true,
        )
        assertEquals(SecurityAction.ORDER_REASSIGN, reassignProduction.requirement.permission.action)

        val beforeSnapshot = store.snapshot()
        val reassignOutcome = assertIs<ProposedOutcome.Apply>(reassignProduction.propose(t1))
        val appliedResult = assertIs<LocalReturnCaseResultV1.Applied>(LocalReturnCaseCommandCodecV1.decodeResult(reassignOutcome.result))
        assertEquals(LocalReturnCaseActionV1.REASSIGNED, appliedResult.action)
        assertEquals(caseId, appliedResult.caseId)
        assertEquals(Revision(1), appliedResult.caseRevision)
        assertEquals(LocalReturnCaseStageV1.PENDING, appliedResult.stage)
        assertEquals(reassignOp, appliedResult.eventOperationId)

        val committedReassign = store.commit(manager, reassignOp, reassignReq, reassignOutcome, t1)

        // Verify storage invariants: owner moved, original facts & recordedAt immutable, permanent case claim unchanged.
        val cutAfter = assertNotNull(findReturnCase(store, caseId))
        assertEquals(employeeB, cutAfter.row.value.ownerId)
        assertEquals(Revision(1), cutAfter.row.value.revision)
        assertEquals(originalFacts, cutAfter.row.value.facts)
        assertEquals(t0, cutAfter.row.value.recordedAt)
        assertEquals(employeeA, store.claim(LocalReturnCaseProfileV1.source("case", caseId)))

        val oldWork = assertNotNull(findReturnCaseWork(store, employeeA))
        assertTrue(oldWork.value.entries.isEmpty())
        assertEquals(Revision(1), oldWork.value.revision)
        assertEquals(reassignOp, oldWork.value.lastOperationId)

        val newWork = assertNotNull(findReturnCaseWork(store, employeeB))
        assertEquals(listOf(caseId), newWork.value.entries.map { it.caseId })
        assertEquals(Revision(0), newWork.value.revision)
        assertEquals(reassignOp, newWork.value.lastOperationId)

        // Verify read visibility after reassignment.
        val readHandler = LocalReturnCaseReadHandler()
        val oldOwnerWork = assertIs<LocalReturnCaseReadResultV1.Work>(runRead(readHandler, store, employeeA, LocalReturnCaseQueryV1.OwnWork()).second)
        assertTrue(oldOwnerWork.cases.isEmpty())
        assertEquals(LocalReturnCaseReadResultV1.NotAvailable, runRead(readHandler, store, employeeA, LocalReturnCaseQueryV1.Case(caseId)).second)

        val newOwnerWork = assertIs<LocalReturnCaseReadResultV1.Work>(runRead(readHandler, store, employeeB, LocalReturnCaseQueryV1.OwnWork()).second)
        assertEquals(listOf(caseId), newOwnerWork.cases.map { it.caseId })

        val newOwnerEvents = assertIs<LocalReturnCaseReadResultV1.Events>(runRead(readHandler, store, employeeB, LocalReturnCaseQueryV1.Events(caseId)).second)
        assertEquals(listOf(LocalReturnCaseActionV1.RECORDED, LocalReturnCaseActionV1.REASSIGNED), newOwnerEvents.events.map { it.action })
        val reassignedEventView = newOwnerEvents.events.last()
        assertEquals(employeeA, reassignedEventView.previousOwnerId)
        assertEquals(employeeB, reassignedEventView.recipientId)
        assertEquals("manager.shift_handover", reassignedEventView.reassignmentReason)

        val managerView = assertIs<LocalReturnCaseReadResultV1.Case>(runRead(readHandler, store, manager, LocalReturnCaseQueryV1.ManagerCase(caseId)).second).value
        assertEquals(employeeB, managerView.ownerId)
        assertEquals(originalFacts, managerView.facts)
        assertEquals(t0, managerView.summary.recordedAt)

        // Verify history replay producer checks RETURN_CLAIM recipient eligibility symmetrically:
        // 1. Fails closed when recipient lacks RETURN_CLAIM eligibility before the command.
        val ineligibleProgram = beforeSnapshot.originalProgram(
            committedReassign, reassignProduction.requirement, reassignOutcome, reassignProduction.affectedResources,
            eligibleReturnClaimRecipients = emptySet(),
        )
        assertFailsWith<IllegalStateException> {
            LocalReturnCaseHistoryProducer().requireOriginal(ineligibleProgram)
        }

        // 2. Passes when recipient holds RETURN_CLAIM eligibility before the command.
        val program = beforeSnapshot.originalProgram(
            committedReassign, reassignProduction.requirement, reassignOutcome, reassignProduction.affectedResources,
            eligibleReturnClaimRecipients = setOf(employeeB),
        )
        LocalReturnCaseHistoryProducer().requireOriginal(program)
        assertTrue(program.requirementVerified)
        assertTrue(program.effectsVerified)
    }

    @Test
    fun recipientEligibilityChecksReturnClaimIndependentlyOfOrderHandoff() {
        val caseId = fx.nextId()
        val returnClaimOnlyPolicy = ActivatedLocalPolicy(
            scope = fx.scope,
            actorId = employeeB,
            revision = Revision(1),
            grants = listOf(
                PermissionGrant(
                    Permission(SecurityAction.RETURN_CLAIM, PermissionVerb.PERFORM),
                    fx.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(),
                ),
            ),
            sessionPolicy = LocalSessionPolicy(),
            throttlePolicy = ThrottlePolicy(),
        )
        assertTrue(AuthorizationEvaluator.permitsLocalRecipient(returnClaimOnlyPolicy, fx.scope, caseId, SecurityAction.RETURN_CLAIM))
        assertTrue(!AuthorizationEvaluator.permitsLocalHandoffRecipient(returnClaimOnlyPolicy, fx.scope, caseId))

        val orderHandoffOnlyPolicy = ActivatedLocalPolicy(
            scope = fx.scope,
            actorId = employeeB,
            revision = Revision(1),
            grants = listOf(
                PermissionGrant(
                    Permission(SecurityAction.ORDER_HANDOFF, PermissionVerb.PERFORM),
                    fx.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(),
                ),
            ),
            sessionPolicy = LocalSessionPolicy(),
            throttlePolicy = ThrottlePolicy(),
        )
        assertTrue(AuthorizationEvaluator.permitsLocalHandoffRecipient(orderHandoffOnlyPolicy, fx.scope, caseId))
        assertTrue(!AuthorizationEvaluator.permitsLocalRecipient(orderHandoffOnlyPolicy, fx.scope, caseId, SecurityAction.RETURN_CLAIM))
    }

    @Test
    fun handlerPrepareReassignFailsClosedWithoutLiveTransactionHandoffDirectory() = runTest {
        val store = InMemoryReturnCaseStore(fx.scope)
        val caseId = fx.nextId()
        val recordOp = fx.nextOperation()
        val recordReq = LocalReturnCaseRequestV1.Record(caseId, sampleFacts())
        val recordOutcome = assertIs<ProposedOutcome.Apply>(
            returnCaseRecordProduction(identity(employeeA, recordOp, recordReq), recordReq, null, emptySet(), duplicate = false).propose(t0),
        )
        store.commit(employeeA, recordOp, recordReq, recordOutcome, t0)

        val handler = LocalReturnCaseHandler()
        val reassignOp = fx.nextOperation()
        val reassignReq = LocalReturnCaseRequestV1.Reassign(
            caseId = caseId,
            expectedCaseRevision = Revision(0),
            previousOwnerId = employeeA,
            recipientId = employeeB,
            reasonCode = "manager.shift_handover",
            evidence = LocalCashEvidenceV1(fx.nextId(), t2),
        )
        val normalized = LocalReturnCaseCommandCodecV1.encode(reassignReq)
        assertTrue(handler.supportsRpcWorkflow(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, normalized))

        val context = CommandContext(
            scope = fx.scope,
            originalActorId = manager,
            operationId = reassignOp,
            key = LocalReturnCaseProfileV1.COMMAND,
            semanticDigest = semanticDigest(fx.scope, manager, LocalReturnCaseProfileV1.COMMAND, normalized),
        )
        val retainedReqs = handler.rpcRetainedResultRequirements(LocalMasterRpcWorkflowProfile.LAN_BUSINESS, normalized, context)
        assertEquals(listOf(SecurityAction.ORDER_REASSIGN), retainedReqs.map { it.permission.action })

        // Non-TransactionView CommandReadView cannot certify live recipient eligibility -> fails closed.
        assertFailsWith<IllegalStateException> {
            handler.prepare(normalized, store, context)
        }
    }

    private fun identity(
        actorId: DomainId,
        operationId: OperationId,
        request: LocalReturnCaseRequestV1,
    ): LocalReturnCaseProductionIdentity {
        val encoded = LocalReturnCaseCommandCodecV1.encode(request)
        return LocalReturnCaseProductionIdentity(
            scope = fx.scope,
            actorId = actorId,
            operationId = operationId,
            semanticDigest = semanticDigest(fx.scope, actorId, LocalReturnCaseProfileV1.COMMAND, encoded),
        )
    }

    private suspend fun runRead(
        handler: LocalReturnCaseReadHandler,
        store: CommandReadView,
        actorId: DomainId,
        query: LocalReturnCaseQueryV1,
    ): Pair<List<AuthorizationRequirement>, LocalReturnCaseReadResultV1> {
        val normalized = LocalReturnCaseReadCodecV1.encode(query)
        val context = ReadContext(
            scope = fx.scope,
            actorId = actorId,
            key = LocalReturnCaseReadCodecV1.QUERY,
            semanticDigest = sha256(normalized.copyBytes()),
        )
        val prepared = handler.prepare(normalized, store, context)
        val auths = prepared.requirements.map { req -> fx.authorization(req, actorId) }
        val replyBytes = prepared.project(auths, t2)
        return prepared.requirements to LocalReturnCaseReadCodecV1.decode(replyBytes)
    }

    private class InMemoryReturnCaseStore(
        override val scope: BranchScope,
        private val aggregates: MutableMap<AggregateKey, StoredAggregate> = linkedMapOf(),
        private val claims: MutableMap<ClaimKey, DomainId> = linkedMapOf(),
        private val retained: MutableMap<OperationId, RetainedCommandEvidence> = linkedMapOf(),
        private val writers: MutableMap<AggregateKey, OperationId> = linkedMapOf(),
        private var journalSeq: Long = 0L,
    ) : CommandReadView {
        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = aggregates[key]
        override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = retained[operationId]

        fun snapshot(): InMemoryReturnCaseStore = InMemoryReturnCaseStore(
            scope = scope,
            aggregates = LinkedHashMap(aggregates),
            claims = LinkedHashMap(claims),
            retained = LinkedHashMap(retained),
            writers = LinkedHashMap(writers),
            journalSeq = journalSeq,
        )

        fun commit(
            actorId: DomainId,
            operationId: OperationId,
            request: LocalReturnCaseRequestV1,
            outcome: ProposedOutcome.Apply,
            recordedAt: UtcInstant,
        ): RetainedCommandEvidence {
            val normalized = LocalReturnCaseCommandCodecV1.encode(request)
            val writes = mutableListOf<RetainedAggregateWrite>()
            for (change in outcome.changes) {
                assertEquals(aggregates[change.key]?.revision, change.expectedRevision)
                val nextRev = (change.expectedRevision ?: Revision(0)).next()
                val digest = sha256(change.payload.copyBytes())
                val stored = StoredAggregate(change.key, nextRev, change.schema, change.payload, digest)
                aggregates[change.key] = stored
                writers[change.key] = operationId
                writes += RetainedAggregateWrite(change.key, nextRev, change.schema, change.payload, digest)
            }
            val claimChanges = mutableListOf<RetainedClaimChange>()
            for (claim in outcome.claims) {
                when (claim) {
                    is ClaimChange.Acquire -> {
                        assertNull(claims[claim.key])
                        claims[claim.key] = claim.ownerId
                        claimChanges += RetainedClaimChange(RetainedClaimAction.ACQUIRE, claim.key, claim.ownerId)
                    }
                    is ClaimChange.Release -> {
                        assertEquals(claim.ownerId, claims[claim.key])
                        claims.remove(claim.key)
                        claimChanges += RetainedClaimChange(RetainedClaimAction.RELEASE, claim.key, claim.ownerId)
                    }
                }
            }
            journalSeq++
            val evidence = RetainedCommandEvidence(
                scope = scope,
                operationId = operationId,
                originalActorId = actorId,
                command = LocalReturnCaseProfileV1.COMMAND,
                assignmentId = cashId(90),
                authorityEpoch = Revision(1),
                sequence = JournalSequence(journalSeq),
                recordedAt = recordedAt,
                authenticationId = cashId(91),
                policyRevision = Revision(1),
                semanticDigest = semanticDigest(scope, actorId, LocalReturnCaseProfileV1.COMMAND, normalized),
                code = "committed",
                normalized = normalized,
                result = outcome.result,
                resultHash = sha256(outcome.result.copyBytes()),
                previousJournalHash = sha256("prev-$journalSeq".encodeToByteArray()),
                journalHash = sha256("journal-$journalSeq".encodeToByteArray()),
                aggregateWrites = writes,
                claimChanges = claimChanges,
                jobs = emptyList(),
            )
            retained[operationId] = evidence
            return evidence
        }

        fun originalProgram(
            targetEvidence: RetainedCommandEvidence,
            expectedReq: AuthorizationRequirement,
            expectedApply: ProposedOutcome.Apply,
            expectedResources: Set<RecoveryResourceKey>,
            eligibleReturnClaimRecipients: Set<DomainId> = emptySet(),
        ): VerifyingOriginalProgram = VerifyingOriginalProgram(
            evidence = targetEvidence,
            expectedReq = expectedReq,
            expectedApply = expectedApply,
            expectedResources = expectedResources,
            eligibleReturnClaimRecipients = eligibleReturnClaimRecipients,
        )

        inner class VerifyingOriginalProgram(
            override val evidence: RetainedCommandEvidence,
            private val expectedReq: AuthorizationRequirement,
            private val expectedApply: ProposedOutcome.Apply,
            private val expectedResources: Set<RecoveryResourceKey>,
            private val eligibleReturnClaimRecipients: Set<DomainId>,
        ) : BusinessOriginalProgram {
            var requirementVerified = false
            var effectsVerified = false
            override val authorizationGeneration: SessionGeneration = SessionGeneration(1)

            override suspend fun localRecipientBefore(
                targetId: DomainId,
                recipientId: DomainId,
                action: SecurityAction,
            ): RuntimeHistoricalLocalHandoffRecipient? {
                if (action == SecurityAction.RETURN_CLAIM && recipientId in eligibleReturnClaimRecipients) {
                    return RuntimeHistoricalLocalHandoffRecipient(recipientId, "recipient", Revision(1), Revision(1))
                }
                return null
            }

            override suspend fun aggregate(key: AggregateKey): StoredAggregate? = aggregates[key]
            override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
            override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = retained[operationId]

            override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
                val keys = aggregates.keys.filter { it.kind == kind && (after == null || it.id.value > after.value) }
                    .sortedBy { it.id.value }
                val page = keys.take(limit)
                return AggregateKeyPage(page, if (keys.size > limit) page.last().id else null)
            }

            override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage {
                val entries = claims.entries
                    .filter { it.key.namespace == namespace && it.key.key.startsWith(prefix) && (after == null || it.key.key > after) }
                    .sortedBy { it.key.key }
                val page = entries.take(limit).map { ClaimKeyEntry(it.key, it.value) }
                return ClaimKeyPage(page, if (entries.size > limit) page.last().key.key else null)
            }

            override suspend fun aggregateSource(key: AggregateKey): BusinessOriginalAggregate? {
                val row = aggregates[key] ?: return null
                val opId = writers[key] ?: return null
                val orig = retained[opId] ?: return null
                return BusinessOriginalAggregate(row, RetainedOriginalV2.Legacy(orig))
            }

            override suspend fun earlierOriginal(operationId: OperationId): RetainedOriginalV2? =
                retained[operationId]?.let { RetainedOriginalV2.Legacy(it) }

            override suspend fun forEachAggregate(kind: String, consume: suspend (StoredAggregate) -> Unit) {
                aggregates.values.filter { it.key.kind == kind }.sortedBy { it.key.id.value }.forEach { consume(it) }
            }

            override suspend fun completedNativeBusinessPublicationsBefore(): List<CompanyBusinessPublicationOutput> = emptyList()

            override suspend fun requireRequirement(expected: AuthorizationRequirement) {
                assertEquals(expectedReq, expected)
                requirementVerified = true
            }

            override suspend fun requireLegacyReadEvidence(): StockReadObservations? = null

            override suspend fun requireLegacyEffects(expected: ProposedOutcome.Apply, resources: Set<RecoveryResourceKey>) {
                assertEquals(expectedApply.result, expected.result)
                assertEquals(expectedApply.changes.size, expected.changes.size)
                expectedApply.changes.zip(expected.changes).forEach { (exp, act) ->
                    assertEquals(exp.key, act.key)
                    assertEquals(exp.expectedRevision, act.expectedRevision)
                    assertEquals(exp.schema, act.schema)
                    assertEquals(exp.payload, act.payload)
                }
                assertEquals(expectedApply.claims, expected.claims)
                assertEquals(expectedApply.jobs.size, expected.jobs.size)
                expectedApply.jobs.zip(expected.jobs).forEach { (exp, act) ->
                    assertEquals(exp.kind, act.kind)
                    assertEquals(exp.body, act.body)
                }
                assertEquals(expectedApply.mustCommitBefore, expected.mustCommitBefore)
                assertEquals(expectedResources, resources)
                effectsVerified = true
            }
        }
    }
}
