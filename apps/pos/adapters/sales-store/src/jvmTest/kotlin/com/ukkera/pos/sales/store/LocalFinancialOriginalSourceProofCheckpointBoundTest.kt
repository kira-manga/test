package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/**
 * Fast JVM unit tests for #668:
 * - Verifies O(1) checkpoint-authenticated direct source verification in
 *   [LocalFinancialOriginalProofScope.aggregate] and [LocalCashHistoryRead] (`CashFinancialObservation`)
 *   without recursive [CommandReadView.retainedCommand] lookups into prior shift sales.
 * - Verifies fail-closed [FinancialOriginalSourceQualificationUnavailable] wrapping on every
 *   tampered/invalid field (payload, digest, revision, schema, missing write row, sequence ordering,
 *   same operationId, wrong scope/assignment/epoch, non-committed status).
 * - Verifies preserved full [LocalFinancialOriginalProofScope.requireOriginal] recursion for
 *   `checkpointAuthenticated == false`, `CASH_COMMAND`, `DRAWER_KIND`, `CUSTODIAN_KIND`, and
 *   `APPLICATION_KIND`.
 */
class LocalFinancialOriginalSourceProofCheckpointBoundTest {
    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
    private val assignmentId = DomainId.random()
    private val authorityEpoch = Revision(1)
    private val actor = DomainId.random()
    private val at = UtcInstant.parseCanonical("2026-12-12T00:00:00Z")

    private class NoRecursionReadView(
        override val scope: BranchScope,
        private val onRetainedCommand: (OperationId) -> RetainedCommandEvidence? = {
            error("unexpected_recursive_retained_command:${it.value}")
        },
    ) : CommandReadView {
        val retainedCommandCalls = mutableListOf<OperationId>()
        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = error("unexpected_live_aggregate")
        override suspend fun claim(key: ClaimKey): DomainId? = error("unexpected_live_claim")
        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? {
            retainedCommandCalls += operationId
            return onRetainedCommand(operationId)
        }
    }

    private fun evidence(
        command: CommandKey,
        sequence: Long,
        operationId: OperationId = OperationId.random(),
        evidenceScope: BranchScope = scope,
        evidenceAssignmentId: DomainId = assignmentId,
        evidenceEpoch: Revision = authorityEpoch,
        code: String = "committed",
        writes: List<RetainedAggregateWrite> = emptyList(),
    ): RetainedCommandEvidence {
        val normalized = StoredBytes("{\"seq\":$sequence,\"op\":\"${operationId.value}\"}".encodeToByteArray())
        val digest = semanticDigest(evidenceScope, actor, command, normalized)
        val result = StoredBytes("ok:$sequence".encodeToByteArray())
        return RetainedCommandEvidence(
            scope = evidenceScope,
            operationId = operationId,
            originalActorId = actor,
            command = command,
            assignmentId = evidenceAssignmentId,
            authorityEpoch = evidenceEpoch,
            sequence = JournalSequence(sequence),
            recordedAt = at,
            authenticationId = DomainId.random(),
            policyRevision = Revision(1),
            semanticDigest = digest,
            code = code,
            normalized = normalized,
            result = result,
            resultHash = sha256(result.copyBytes()),
            previousJournalHash = sha256("prev-$sequence-${operationId.value}".encodeToByteArray()),
            journalHash = sha256("journal-$sequence-${operationId.value}".encodeToByteArray()),
            aggregateWrites = writes,
            claimChanges = emptyList(),
            jobs = emptyList(),
        )
    }

    private fun requirement(root: RetainedCommandEvidence): AuthorizationRequirement = AuthorizationRequirement(
        permission = Permission(SecurityAction.COLLECTION_ATTEST, PermissionVerb.PERFORM),
        scope = root.scope,
        binding = ActionBinding(
            documentId = DomainId.random(),
            revision = Revision(0),
            payloadDigest = root.semanticDigest,
            operationId = root.operationId,
            reasonCode = "test.checkpoint.bound",
        ),
        owner = OwnerConstraint.OwnerPrivate(root.originalActorId),
    )

    private fun storedAndWrite(
        key: AggregateKey,
        revision: Long = 5L,
        schema: String = CashNonSaleStoreProfile.SESSION_SCHEMA,
        payloadText: String = "{\"synthetic\":\"shift-row\"}",
    ): Pair<StoredAggregate, RetainedAggregateWrite> {
        val bytes = StoredBytes(payloadText.encodeToByteArray())
        val digest = sha256(bytes.copyBytes())
        val row = StoredAggregate(key, Revision(revision), schema, bytes, digest)
        val write = RetainedAggregateWrite(key, Revision(revision), schema, bytes, digest)
        return row to write
    }

    private suspend fun <T> withScope(
        root: RetainedCommandEvidence,
        view: CommandReadView,
        block: suspend (LocalFinancialOriginalProofScope) -> T,
    ): T {
        val services = LocalFinancialOriginalSourceServices(
            stock = LocalStockRepository(),
            recipes = null,
            tenderPolicies = UnavailableHistoricalSalesTenderPolicySourceV1,
        )
        val proofScope = LocalFinancialOriginalProofScope(services, view, root)
        return proofScope.withRoot { block(proofScope) }
    }

    @Test
    fun checkpointAuthenticatedSessionAndWorkVerifyInO1WithoutRecursing() = runTest {
        val sessionKey = CashNonSaleStoreProfile.sessionKey(DomainId.random())
        val workKey = LocalSalesStoreProfile.key(LocalSalesStoreProfile.WORK_KIND, actor)
        val (sessionRow, sessionWrite) = storedAndWrite(sessionKey, revision = 12L, schema = CashNonSaleStoreProfile.SESSION_SCHEMA)
        val (workRow, workWrite) = storedAndWrite(workKey, revision = 12L, schema = LocalSalesStoreProfile.schema(LocalSalesStoreProfile.WORK_KIND))

        val priorApply = evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, writes = listOf(sessionWrite))
        val priorWork = evidence(LocalFoodFinancialProfileV1.COMMAND, sequence = 11L, writes = listOf(workWrite))
        val root = evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 12L)

        val sources = RuntimeHistoricalFinancialSources(
            evidence = root,
            requirement = requirement(root),
            aggregates = listOf(
                RuntimeNativeLiteralAggregateSource(sessionRow, RetainedOriginalV2.Legacy(priorApply), 10L),
                RuntimeNativeLiteralAggregateSource(workRow, RetainedOriginalV2.Legacy(priorWork), 11L),
            ),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
            checkpointAuthenticated = true,
        )

        val view = NoRecursionReadView(scope)
        withScope(root, view) { proofScope ->
            assertEquals(sessionRow, proofScope.aggregate(sources, sessionKey))
            assertEquals(workRow, proofScope.aggregate(sources, workKey))
        }
        assertTrue(view.retainedCommandCalls.isEmpty(), "O(1) checkpoint path must never recurse via retainedCommand")
    }

    @Test
    fun cashHistoryReadUsesO1AggregatePathWhenCheckpointAuthenticatedAndRecursesWhenFalse() = runTest {
        val sessionId = DomainId.random()
        val sessionKey = CashNonSaleStoreProfile.sessionKey(sessionId)
        val (sessionRow, sessionWrite) = storedAndWrite(sessionKey, revision = 7L, schema = CashNonSaleStoreProfile.SESSION_SCHEMA, payloadText = "not-json-stops-after-aggregate")
        val priorApply = evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, writes = listOf(sessionWrite))
        val root = evidence(LocalSupplierCashProfile.COMMAND, sequence = 11L)

        // When checkpointAuthenticated == true, LocalCashHistoryRead.cash(sessionId) must verify SESSION_KIND in O(1)
        // without calling view.retainedCommand, then fail only when decoding the synthetic non-JSON payload.
        val rootedSources = RuntimeHistoricalFinancialSources(
            evidence = root,
            requirement = requirement(root),
            aggregates = listOf(RuntimeNativeLiteralAggregateSource(sessionRow, RetainedOriginalV2.Legacy(priorApply), 10L)),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
            checkpointAuthenticated = true,
        )
        val o1View = NoRecursionReadView(scope)
        val o1Failure = assertFailsWith<Exception> {
            withScope(root, o1View) { proofScope ->
                LocalCashHistoryRead(rootedSources, proofScope.view).cash(sessionId)
            }
        }
        assertFalse(
            o1Failure is FinancialOriginalSourceQualificationUnavailable,
            "Unexpected qualification failure on O(1) supplier cash read: $o1Failure",
        )
        assertTrue(o1View.retainedCommandCalls.isEmpty(), "CashFinancialObservation must use O(1) aggregate path")

        // When checkpointAuthenticated == false, LocalCashHistoryRead.cash(sessionId) MUST still call requireOriginal -> retainedCommand.
        val nonRootedSources = RuntimeHistoricalFinancialSources(
            evidence = root,
            requirement = requirement(root),
            aggregates = listOf(RuntimeNativeLiteralAggregateSource(sessionRow, RetainedOriginalV2.Legacy(priorApply), 10L)),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
            checkpointAuthenticated = false,
        )
        val recursingView = NoRecursionReadView(scope)
        assertFailsWith<FinancialOriginalSourceQualificationUnavailable> {
            withScope(root, recursingView) { proofScope ->
                LocalCashHistoryRead(nonRootedSources, proofScope.view).cash(sessionId)
            }
        }
        assertEquals(listOf(priorApply.operationId), recursingView.retainedCommandCalls)
    }

    @Test
    fun nonCheckpointOrNonShiftSourcesPreserveFullRecursiveVerification() = runTest {
        val sessionKey = CashNonSaleStoreProfile.sessionKey(DomainId.random())
        val drawerKey = LocalSalesStoreProfile.key(LocalSalesStoreProfile.DRAWER_KIND, DomainId.random())
        val custodianKey = LocalSalesStoreProfile.key(LocalSalesStoreProfile.CUSTODIAN_KIND, DomainId.random())
        val applicationKey = LocalSalesStoreProfile.key(LocalSalesStoreProfile.PHYSICAL_APPLICATION_KIND, DomainId.random())

        val (sessionRow, sessionWrite) = storedAndWrite(sessionKey)
        val (drawerRow, drawerWrite) = storedAndWrite(drawerKey, schema = LocalSalesStoreProfile.schema(LocalSalesStoreProfile.DRAWER_KIND))
        val (custodianRow, custodianWrite) = storedAndWrite(custodianKey, schema = LocalSalesStoreProfile.schema(LocalSalesStoreProfile.CUSTODIAN_KIND))
        val (appRow, appWrite) = storedAndWrite(applicationKey, schema = LocalSalesStoreProfile.PHYSICAL_APPLICATION_SCHEMA)

        val cashOpen = evidence(LocalSalesStoreProfile.CASH_COMMAND, sequence = 2L, writes = listOf(sessionWrite))
        val priorApply = evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 3L, writes = listOf(sessionWrite, drawerWrite, custodianWrite, appWrite))
        val root = evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 4L)

        // 1. checkpointAuthenticated == false must recurse even for COLLECTION_COMMAND on SESSION_KIND
        val unrooted = RuntimeHistoricalFinancialSources(
            evidence = root,
            requirement = requirement(root),
            aggregates = listOf(RuntimeNativeLiteralAggregateSource(sessionRow, RetainedOriginalV2.Legacy(priorApply), 3L)),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
            checkpointAuthenticated = false,
        )
        val v1 = NoRecursionReadView(scope)
        assertFailsWith<FinancialOriginalSourceQualificationUnavailable> {
            withScope(root, v1) { it.aggregate(unrooted, sessionKey) }
        }
        assertEquals(listOf(priorApply.operationId), v1.retainedCommandCalls)

        // 2. CASH_COMMAND on SESSION_KIND must ALWAYS recurse even when checkpointAuthenticated == true
        val cashCmdSources = RuntimeHistoricalFinancialSources(
            evidence = root,
            requirement = requirement(root),
            aggregates = listOf(RuntimeNativeLiteralAggregateSource(sessionRow, RetainedOriginalV2.Legacy(cashOpen), 2L)),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
            checkpointAuthenticated = true,
        )
        val v2 = NoRecursionReadView(scope)
        assertFailsWith<FinancialOriginalSourceQualificationUnavailable> {
            withScope(root, v2) { it.aggregate(cashCmdSources, sessionKey) }
        }
        assertEquals(listOf(cashOpen.operationId), v2.retainedCommandCalls)

        // 3. DRAWER_KIND, CUSTODIAN_KIND, APPLICATION_KIND must ALWAYS recurse even when checkpointAuthenticated == true
        val otherKinds = RuntimeHistoricalFinancialSources(
            evidence = root,
            requirement = requirement(root),
            aggregates = listOf(
                RuntimeNativeLiteralAggregateSource(drawerRow, RetainedOriginalV2.Legacy(priorApply), 3L),
                RuntimeNativeLiteralAggregateSource(custodianRow, RetainedOriginalV2.Legacy(priorApply), 3L),
                RuntimeNativeLiteralAggregateSource(appRow, RetainedOriginalV2.Legacy(priorApply), 3L),
            ),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
            checkpointAuthenticated = true,
        )
        for (key in listOf(drawerKey, custodianKey, applicationKey)) {
            val view = NoRecursionReadView(scope)
            assertFailsWith<FinancialOriginalSourceQualificationUnavailable> {
                withScope(root, view) { it.aggregate(otherKinds, key) }
            }
            assertEquals(listOf(priorApply.operationId), view.retainedCommandCalls, "Kind ${key.kind} must recurse")
        }
    }

    @Test
    fun verifyCheckpointAuthenticatedDirectSourceFailsClosedWithQualificationUnavailableOnTampering() = runTest {
        val sessionKey = CashNonSaleStoreProfile.sessionKey(DomainId.random())
        val (validRow, validWrite) = storedAndWrite(sessionKey, revision = 5L)
        val root = evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 20L)

        suspend fun assertRefused(label: String, writer: RetainedCommandEvidence, row: StoredAggregate) {
            val sources = RuntimeHistoricalFinancialSources(
                evidence = root,
                requirement = requirement(root),
                aggregates = listOf(RuntimeNativeLiteralAggregateSource(row, RetainedOriginalV2.Legacy(writer), 10L)),
                claims = emptyList(),
                absentAggregates = emptySet(),
                absentClaims = emptySet(),
                mustCommitBefore = null,
                checkpointAuthenticated = true,
            )
            val view = NoRecursionReadView(scope)
            assertFailsWith<FinancialOriginalSourceQualificationUnavailable>("Expected refusal for $label") {
                withScope(root, view) { it.aggregate(sources, sessionKey) }
            }
            assertTrue(view.retainedCommandCalls.isEmpty(), "$label must fail inside direct check without recursing")
        }

        val validWriter = evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, writes = listOf(validWrite))

        // Tampered payload
        val badPayload = StoredBytes("{\"synthetic\":\"tampered\"}".encodeToByteArray())
        assertRefused("tampered payload", validWriter, StoredAggregate(sessionKey, validRow.revision, validRow.schema, badPayload, validRow.digest))
        // Tampered digest
        assertRefused("tampered digest", validWriter, StoredAggregate(sessionKey, validRow.revision, validRow.schema, validRow.payload, sha256("other".encodeToByteArray())))
        // Tampered revision
        assertRefused("tampered revision", validWriter, StoredAggregate(sessionKey, Revision(6L), validRow.schema, validRow.payload, validRow.digest))
        // Tampered schema
        assertRefused("tampered schema", validWriter, StoredAggregate(sessionKey, validRow.revision, "wrong.schema.v9", validRow.payload, validRow.digest))
        // Missing write row
        assertRefused("missing write row", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, writes = emptyList()), validRow)
        // Sequence == parent.sequence
        assertRefused("sequence == parent", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 20L, writes = listOf(validWrite)), validRow)
        // Sequence > parent.sequence
        assertRefused("sequence > parent", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 21L, writes = listOf(validWrite)), validRow)
        // Same operationId as parent
        assertRefused("same operationId", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, operationId = root.operationId, writes = listOf(validWrite)), validRow)
        // Wrong scope
        assertRefused("wrong scope", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, evidenceScope = scope.copy(branchId = DomainId.random()), writes = listOf(validWrite)), validRow)
        // Wrong assignmentId
        assertRefused("wrong assignmentId", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, evidenceAssignmentId = DomainId.random(), writes = listOf(validWrite)), validRow)
        // Wrong authorityEpoch
        assertRefused("wrong authorityEpoch", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, evidenceEpoch = Revision(2L), writes = listOf(validWrite)), validRow)
        // Non-committed status
        assertRefused("non-committed", evidence(LocalFinancialJournalProfileV3.COLLECTION_COMMAND, sequence = 10L, code = "rejected", writes = listOf(validWrite)), validRow)
    }
}
