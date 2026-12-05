package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.*

private const val FACT = "qualification.permanent-fact"
private const val LINK = "qualification.mixed-link"
private const val CUSTODY = "qualification.custody"

@Serializable
internal data class PermanenceInput(
    val kind: String,
    val id: DomainId,
    val expectedRevision: Revision? = null,
    val payload: String,
    val acquire: String? = null,
    val release: String? = null,
    val releaseOwner: DomainId? = null,
)

/** Synthetic writer whose only purpose is to PROPOSE forged rewrites/releases. */
internal class PermanenceHandler : MasterCommandHandler {
    override val key = CommandKey("qualification.permanence", 1)
    override val writableKinds = setOf(FACT, LINK)
    override val claimNamespaces = setOf(CUSTODY)
    override val insertOnceKinds = setOf(FACT)
    override val acquireOnlyClaims = setOf(ClaimKeyPrefixV1(CUSTODY, "fact/"))
    override val permanentRowSelectors = mapOf(LINK to PermanentRowSelectorV1 {
        it.payload.copyBytes().decodeToString().startsWith("permanent:")
    })
    override fun normalize(input: StoredBytes): StoredBytes {
        val value = Json.decodeFromString<PermanenceInput>(input.copyBytes().decodeToString(throwOnInvalidSequence = true))
        return StoredBytes(Json.encodeToString(value).encodeToByteArray())
    }
    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        val input = Json.decodeFromString<PermanenceInput>(normalized.copyBytes().decodeToString())
        val key = AggregateKey(input.kind, input.id)
        view.aggregate(key)
        return object : PreparedMutation() {
            override val requirement = AuthorizationRequirement(Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM), view.scope,
                ActionBinding(input.id, input.expectedRevision ?: Revision(0), context.semanticDigest, context.operationId, "qualification.permanence"))
            override val affectedResources = setOf(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
                RecoveryResourceKey(RecoveryResourceKind.STOCK, input.id))
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                ProposedOutcome.Apply(StoredBytes("ok".encodeToByteArray()),
                    listOf(AggregateChange(key, input.expectedRevision, "permanence/v1", StoredBytes(input.payload.encodeToByteArray()))),
                    listOfNotNull(input.acquire?.let { ClaimChange.Acquire(ClaimKey(CUSTODY, it), input.id) },
                        input.release?.let { ClaimChange.Release(ClaimKey(CUSTODY, it), input.releaseOwner ?: input.id) }),
                    emptyList(), null)
        }
    }
}

/**
 * SELF-AUTHORED, NOT independent. business-permanence-perimeter-supporting-v1.0.0.
 * Expectations were written before any execution and derive from the declared perimeter only:
 * an insert-once kind is never rewritten, a selector-picked row of a mixed kind is never
 * rewritten, an acquire-only claim is never released, whichever handler proposes it; only an
 * authenticated PRESENT permanent row (storage revision 1) or PRESENT permanent claim may
 * leave the interactive physical footprint. Absence and updateable rows stay dependencies.
 * Covers the ordinary persist path; the streamed seal() uses the same perimeter calls.
 */
class BusinessPermanencePerimeterSupportingTest {
    private val perimeter = BusinessPermanencePerimeterV1(listOf(PermanenceHandler()))

    private fun row(kind: String, id: Int, revision: Long, payload: String): StoredAggregate {
        val bytes = StoredBytes(payload.encodeToByteArray())
        return StoredAggregate(AggregateKey(kind, testId(id)), Revision(revision), "permanence/v1", bytes, sha256(bytes.copyBytes()))
    }

    @Test fun perimeterDecisionsAreExactlyTheDeclaredFacts() {
        assertTrue(perimeter.permitsWrite(FACT, null))
        assertFalse(perimeter.permitsWrite(FACT, Revision(1)))
        assertTrue(perimeter.permitsWrite(LINK, Revision(1)))
        assertTrue(perimeter.permitsWrite("qualification.other", Revision(4)))

        assertFalse(perimeter.permitsRewrite(row(LINK, 30, 1, "permanent:sale")))
        assertFalse(perimeter.permitsRewrite(row(LINK, 31, 3, "permanent:sale")))
        assertTrue(perimeter.permitsRewrite(row(LINK, 32, 1, "mutable:order")))
        assertTrue(perimeter.permitsRewrite(null))

        assertFalse(perimeter.permitsRelease(ClaimKey(CUSTODY, "fact/1")))
        assertTrue(perimeter.permitsRelease(ClaimKey(CUSTODY, "drawer/1")))
        assertTrue(perimeter.permitsRelease(ClaimKey("qualification.other", "fact/1")))

        assertTrue(perimeter.permanentPresent(row(FACT, 33, 1, "a")))
        assertFalse(perimeter.permanentPresent(row(FACT, 34, 2, "a")))
        assertTrue(perimeter.permanentPresent(row(LINK, 35, 1, "permanent:sale")))
        assertFalse(perimeter.permanentPresent(row(LINK, 36, 2, "permanent:sale")))
        assertFalse(perimeter.permanentPresent(row(LINK, 37, 1, "mutable:order")))
        assertTrue(perimeter.permanentClaim(ClaimKey(CUSTODY, "fact/1"), testId(38)))
        assertFalse(perimeter.permanentClaim(ClaimKey(CUSTODY, "fact/1"), null))
        assertFalse(perimeter.permanentClaim(ClaimKey(CUSTODY, "drawer/1"), testId(38)))
    }

    @Test fun perimeterRefusesUndeclaredOrProtectedDeclarations() {
        fun refused(handler: MasterCommandHandler) =
            assertFailsWith<IllegalArgumentException> { BusinessPermanencePerimeterV1(listOf(handler)) }
        refused(object : MasterCommandHandler by PermanenceHandler() {
            override val insertOnceKinds = setOf("qualification.not-writable")
        })
        refused(object : MasterCommandHandler by PermanenceHandler() {
            override val writableKinds = setOf(FACT, LINK, StockRelationalKindsV2.ITEM)
            override val insertOnceKinds = setOf(StockRelationalKindsV2.ITEM)
        })
        refused(object : MasterCommandHandler by PermanenceHandler() {
            override val acquireOnlyClaims = setOf(ClaimKeyPrefixV1("qualification.not-owned", "fact/"))
        })
        refused(object : MasterCommandHandler by PermanenceHandler() {
            override val permanentRowSelectors = mapOf(FACT to PermanentRowSelectorV1 { true })
        })
        assertFailsWith<IllegalArgumentException> { ClaimKeyPrefixV1(CUSTODY, "fact") }
        assertFailsWith<IllegalArgumentException> { ClaimKeyPrefixV1(CUSTODY, "/") }
    }

    @Test fun onlyPresentPermanentReadsLeaveTheInteractiveFootprint() {
        val trace = PhysicalInstructionReadTrace(perimeter)
        val fact = row(FACT, 40, 1, "a")
        val absentFact = AggregateKey(FACT, testId(41))
        val rewrittenFact = row(FACT, 42, 2, "a")
        val saleLink = row(LINK, 43, 1, "permanent:sale")
        val orderLink = row(LINK, 44, 1, "mutable:order")
        val heldClaim = ClaimKey(CUSTODY, "fact/45")
        val absentClaim = ClaimKey(CUSTODY, "fact/46")
        val drawerClaim = ClaimKey(CUSTODY, "drawer/47")
        val promoted = row(FACT, 48, 1, "a")
        trace.addAggregatePoint(fact.key, fact)
        trace.addAggregatePoint(absentFact, null)
        trace.addAggregatePoint(rewrittenFact.key, rewrittenFact)
        trace.addAggregatePoint(saleLink.key, saleLink)
        trace.addAggregatePoint(orderLink.key, orderLink)
        trace.addClaimPoint(heldClaim, testId(45))
        trace.addClaimPoint(absentClaim, null)
        trace.addClaimPoint(drawerClaim, testId(47))
        trace.addAggregatePoint(promoted.key, promoted)
        trace.add(PhysicalReadDependency.Aggregate(promoted.key))
        trace.add(PhysicalReadDependency.Range("qualification.stock"))
        val footprint = trace.freeze(emptySet())
        for (permanent in listOf(PhysicalReadDependency.Aggregate(fact.key), PhysicalReadDependency.Aggregate(saleLink.key),
            PhysicalReadDependency.Claim(heldClaim))) assertFalse(footprint.intersects(setOf(permanent)), permanent.toString())
        for (traced in listOf(PhysicalReadDependency.Aggregate(absentFact), PhysicalReadDependency.Aggregate(rewrittenFact.key),
            PhysicalReadDependency.Aggregate(orderLink.key), PhysicalReadDependency.Claim(absentClaim),
            PhysicalReadDependency.Claim(drawerClaim), PhysicalReadDependency.Aggregate(promoted.key),
            PhysicalReadDependency.Range("qualification.stock"))) assertTrue(footprint.intersects(setOf(traced)), traced.toString())
        assertTrue(trace.readyForFinalization())
    }

    @Test fun aTraceWithoutTheStorePerimeterClassifiesNothing() {
        val trace = PhysicalInstructionReadTrace()
        val fact = row(FACT, 50, 1, "a")
        val claim = ClaimKey(CUSTODY, "fact/51")
        trace.addAggregatePoint(fact.key, fact)
        trace.addClaimPoint(claim, testId(51))
        val footprint = trace.freeze(emptySet())
        assertTrue(footprint.intersects(setOf(PhysicalReadDependency.Aggregate(fact.key))))
        assertTrue(footprint.intersects(setOf(PhysicalReadDependency.Claim(claim))))
    }

    @Test fun storeRefusesForgedRewriteAndReleaseOfPermanentFacts() = runTest {
        val f = StoreFixture(); f.seed()
        val handler = PermanenceHandler()
        val store = AtomicMasterStore(f.database, TEST_SCOPE, TEST_AUTHORITY, listOf(handler), f.auth, f.runtime,
            MasterClock { f.clockValue }, NoStoreFault)
        var number = 200
        fun request(input: PermanenceInput) = MutationRequest(OperationId(testId(number++).value), handler.key,
            StoredBytes(Json.encodeToString(input).encodeToByteArray()))
        suspend fun committed(input: PermanenceInput) {
            val reply = assertIs<MutationReply.Recorded>(store.execute(testPrincipal(), request(input)))
            assertTrue(reply.committed, reply.code)
        }
        suspend fun refused(input: PermanenceInput) {
            val outcome = runCatching { store.execute(testPrincipal(), request(input)) }
            val reply = outcome.getOrNull()
            assertTrue(outcome.isFailure || reply !is MutationReply.Recorded || !reply.committed, "$input")
        }
        suspend fun stored(kind: String, id: DomainId): Pair<Long, String>? = f.database.useWriterConnection { connection ->
            requireDurableWriter(connection)
            connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                f.database.facts().aggregate(TEST_SCOPE.storageKey(), kind, id.value)?.let { it.revision to it.payload.decodeToString() }
            }
        }
        suspend fun owner(key: String): String? = f.database.useWriterConnection { connection ->
            requireDurableWriter(connection)
            connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                f.database.facts().claim(TEST_SCOPE.storageKey(), CUSTODY, key)?.ownerId
            }
        }
        try {
            val fact = testId(70); val sale = testId(71); val order = testId(72); val carrier = testId(73)
            committed(PermanenceInput(FACT, fact, null, "original", acquire = "fact/70"))
            // Each forged proposal is otherwise valid (current revision, real owner): only the
            // perimeter can refuse it.
            refused(PermanenceInput(FACT, fact, Revision(1), "forged"))
            refused(PermanenceInput(LINK, carrier, null, "mutable:carrier", release = "fact/70", releaseOwner = fact))
            assertEquals(1L to "original", stored(FACT, fact))
            assertEquals(fact.value, owner("fact/70"))
            assertNull(stored(LINK, carrier))

            committed(PermanenceInput(LINK, sale, null, "permanent:sale"))
            refused(PermanenceInput(LINK, sale, Revision(1), "mutable:forged"))
            assertEquals(1L to "permanent:sale", stored(LINK, sale))

            committed(PermanenceInput(LINK, order, null, "mutable:order", acquire = "drawer/72"))
            committed(PermanenceInput(LINK, order, Revision(1), "mutable:order-2", release = "drawer/72"))
            assertEquals(2L to "mutable:order-2", stored(LINK, order))
            assertNull(owner("drawer/72"))
        } finally { f.close() }
    }
}
