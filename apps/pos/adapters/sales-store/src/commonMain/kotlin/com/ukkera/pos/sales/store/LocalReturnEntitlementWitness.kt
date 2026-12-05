package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AggregateChange
import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.RetainedCommandEvidence
import com.ukkera.pos.database.RetainedStreamedCommand
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/**
 * HELD, default-off commit-time financial projection, bounded per Accept.
 *
 * With the held write profile, the CASE Accept that appends linked generation k+1 also
 * inserts ONE delta row keyed by its own operation. The delta holds the exact immutable
 * accepted-case part of case k (the case its complete walk read first): accepted-case facts,
 * the current-row digests the walk accepted, per-producer proof charges and immutable recovery
 * resources. The first delta (k == 1) also carries the paid Finalize charge. Each delta is
 * linked by digest to the delta of the Accept before it. Everything read through the owner WORK
 * index is excluded and stays live.
 *
 * A delta is written only when the chain is unbroken (k == 1, or the rooted case-k Accept wrote
 * its own delta) and the delta fits the actual sales wire bound. Otherwise nothing is written
 * and that sale stays on the full walk, so the outcome is identical to the profile being off.
 * Proof accounting excludes the kind, so existing capacity applies unchanged; each Accept
 * retains at most one wire-bounded delta, so extra retained bytes are O(k), not O(k^2).
 */
internal object LocalReturnEntitlementWitnessProfile {
    const val KIND = "sales.return.entitlement-witness"
    /** The actual LocalSalesWire bound. A delta that does not fit is not written. */
    const val MAX_BYTES = LOCAL_SALES_MAX_BYTES
    fun key(writer: OperationId): AggregateKey = AggregateKey(KIND, DomainId(writer.value))
    fun schema(): String = LocalSalesStoreProfile.schema(KIND)
}

/** Immutable accepted-case facts plus the exact current-row identities its walk accepted. */
@Serializable
internal data class LocalReturnEntitlementWitnessCase(
    val caseId: DomainId, val ownerId: DomainId, val caseRevision: Revision,
    val caseRow: Revision, val caseDigest: PayloadDigest,
    val acceptOperationId: OperationId, val returnId: DomainId,
    val claimRow: Revision, val claimDigest: PayloadDigest,
    val contributionDigest: PayloadDigest, val beforeDigest: PayloadDigest, val afterGeneration: Revision,
)

/** Exact proof-budget charge of one immutable producer, by the existing accounting formula. */
@Serializable
internal data class LocalReturnEntitlementWitnessProducer(val operationId: OperationId, val bytes: Long)

/** One delta, written by [producer], covering the case accepted by [coveredProducer]. */
@Serializable
internal data class LocalReturnEntitlementWitness(
    val scope: LocalSalesScope, val saleId: DomainId,
    val producer: LocalReturnEntitlementProducer, val coveredProducer: LocalReturnEntitlementProducer,
    val finalizeProducer: LocalReturnEntitlementProducer,
    val covered: LocalReturnEntitlementWitnessCase,
    /** Digest of the delta written by [coveredProducer]; null only for the first delta. */
    val previousWitnessDigest: PayloadDigest? = null,
    /** Sorted by operation id; the first delta includes the paid Finalize. */
    val producers: List<LocalReturnEntitlementWitnessProducer>,
    /** Sorted by kind then id. */
    val resources: List<RecoveryResourceKey>,
)

private val witnessResourceOrder = compareBy<RecoveryResourceKey>({ it.kind.name }, { it.resourceId.value })

/** Invocation-local observer of the FIRST walked case (and Finalize for k == 1); never authority. */
internal class LocalReturnEntitlementWitnessCoverage(private val saleId: DomainId) {
    val coverage: LocalReturnCaseStaticCoverage = LocalReturnCaseStaticCoverage()
    private var case: LocalReturnEntitlementWitnessCase? = null
    private var finalized = false
    /** The rooted case-k Accept original; its own delta write decides chain continuity. */
    var latest: RetainedCommandEvidence? = null
        private set

    fun advance(cut: LocalReturnCaseCut, original: RetainedCommandEvidence, returnId: DomainId,
        contribution: LocalSalesRow<LocalReturnEntitlementContribution>, claim: StoredAggregate, before: StoredAggregate) {
        if (case != null) return
        coverage.proof.resource(returnCaseImmutableResources(cut) + entitlementResource(returnId))
        case = LocalReturnEntitlementWitnessCase(cut.row.value.caseId, cut.row.value.ownerId, cut.row.value.revision,
            cut.row.stored.revision, cut.row.stored.digest, original.operationId, returnId,
            claim.revision, claim.digest, contribution.stored.digest, before.digest, contribution.value.afterGeneration)
        latest = original
        coverage.close()
    }

    /** Only the first delta (one walked case) carries Finalize. */
    suspend fun finalize(finalize: RetainedStreamedCommand, resources: Set<RecoveryResourceKey>, advances: Int) {
        if (advances != 1) return
        coverage.proof.original(finalize)
        coverage.proof.resource(resources)
        finalized = true
    }

    /** The exact delta of the observed first case; continuity and size are decided by the caller. */
    fun witness(scope: LocalSalesScope, writer: LocalReturnEntitlementProducer, locator: LocalReturnEntitlementLocator,
        advances: Int, previous: StoredAggregate?): LocalReturnEntitlementWitness {
        val covered = case ?: throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
        requireLocalSalesSource(advances >= 1 && locator.saleId == saleId && (advances == 1) == finalized &&
            covered.acceptOperationId == locator.producer.operationId && covered.contributionDigest == locator.contributionDigest &&
            covered.afterGeneration == locator.generation && (advances == 1) == (previous == null))
        return LocalReturnEntitlementWitness(scope, saleId, writer, locator.producer, locator.finalizeProducer, covered,
            previous?.digest,
            coverage.proof.producerSizes().map { LocalReturnEntitlementWitnessProducer(it.key, it.value) }.sortedBy { it.operationId.value },
            coverage.proof.resources().sortedWith(witnessResourceOrder))
    }
}

/** returnCaseResources(cut) without the walk's shared (partly live) dependency snapshot. */
internal fun returnCaseImmutableResources(cut: LocalReturnCaseCut): Set<RecoveryResourceKey> =
    returnCaseResources(cut.row.value.ownerId, cut.row.value.caseId) +
        cut.row.value.events.map { entitlementResource(DomainId(it.value)) } +
        returnCaseSourceResources(cut.decision?.value?.qualificationSources.orEmpty()) +
        cut.decision?.value?.sourceRecoveryResources.orEmpty()

/** Null when the delta does not fit the actual wire bound: then nothing is written. */
private fun returnEntitlementWitnessPayload(value: LocalReturnEntitlementWitness): StoredBytes? = try {
    localSalesEncode(value, LocalReturnEntitlementWitness.serializer(), LocalReturnEntitlementWitnessProfile.MAX_BYTES)
} catch (_: LocalSalesWireCapacityExceeded) { null }

/** Chain continuity, decided only by the rooted case-k Accept original. Broken means "write none". */
internal sealed interface LocalReturnEntitlementWitnessPrevious {
    object First : LocalReturnEntitlementWitnessPrevious
    object Broken : LocalReturnEntitlementWitnessPrevious
    class Linked(val row: StoredAggregate) : LocalReturnEntitlementWitnessPrevious
}

/** Current previous-delta row == the rooted case-k Accept's literal insert, or absent when it wrote none. */
internal fun returnEntitlementWitnessPrevious(coverage: LocalReturnEntitlementWitnessCoverage, advances: Int,
    current: StoredAggregate?): LocalReturnEntitlementWitnessPrevious {
    if (advances == 1) return LocalReturnEntitlementWitnessPrevious.First
    val latest = coverage.latest ?: throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.INVALID)
    val key = LocalReturnEntitlementWitnessProfile.key(latest.operationId)
    if (latest.aggregateWrites.none { it.key == key }) {
        requireLocalSalesSource(current == null && latest.aggregateWrites.none { it.key.kind == LocalReturnEntitlementWitnessProfile.KIND })
        return LocalReturnEntitlementWitnessPrevious.Broken
    }
    requireLocalSalesSource(current != null && current.key == key && current.revision == Revision(1) &&
        current.schema == LocalReturnEntitlementWitnessProfile.schema() &&
        returnEntitlementWriteMatches(latest, key, current.revision, current.schema, current.payload, current.digest))
    return LocalReturnEntitlementWitnessPrevious.Linked(checkNotNull(current))
}

/** The single insert-once delta change, or null (write none). */
internal fun returnEntitlementWitnessChange(coverage: LocalReturnEntitlementWitnessCoverage, scope: LocalSalesScope,
    writer: LocalReturnEntitlementProducer, locator: LocalReturnEntitlementLocator, advances: Int,
    previous: LocalReturnEntitlementWitnessPrevious): AggregateChange? {
    val row = when (previous) {
        LocalReturnEntitlementWitnessPrevious.Broken -> return null
        LocalReturnEntitlementWitnessPrevious.First -> null
        is LocalReturnEntitlementWitnessPrevious.Linked -> previous.row
    }
    val value = coverage.witness(scope, writer, locator, advances, row)
    val payload = returnEntitlementWitnessPayload(value) ?: return null
    return AggregateChange(LocalReturnEntitlementWitnessProfile.key(writer.operationId), null,
        LocalReturnEntitlementWitnessProfile.schema(), payload)
}

/** Literal producer shape of a delta write next to its linked contribution. Content equality
 * with the recomputed coverage is enforced by native-history proposal comparison. */
internal fun requireReturnEntitlementWitnessWrite(original: RetainedCommandEvidence, saleId: DomainId,
    contribution: LocalReturnEntitlementContribution): AggregateKey? {
    val key = LocalReturnEntitlementWitnessProfile.key(original.operationId)
    requireLocalSalesSource(original.aggregateWrites.none { it.key.kind == LocalReturnEntitlementWitnessProfile.KIND && it.key != key })
    val write = original.aggregateWrites.singleOrNull { it.key == key } ?: return null
    requireLocalSalesSource(write.schema == LocalReturnEntitlementWitnessProfile.schema() && write.storageGeneration == Revision(1) &&
        sha256(write.payload.copyBytes()) == write.payloadDigest && contribution.beforeGeneration != Revision(1))
    val value = decodeLocalSalesSource(write.payload, LocalReturnEntitlementWitness.serializer(), LocalReturnEntitlementWitnessProfile.MAX_BYTES)
    requireReturnEntitlementWitnessShape(value, saleId, contribution)
    requireLocalSalesSource(value.scope == contribution.scope)
    return key
}

/** Structural link of one delta to the contribution appended by its writer. */
internal fun requireReturnEntitlementWitnessShape(value: LocalReturnEntitlementWitness, saleId: DomainId,
    contribution: LocalReturnEntitlementContribution) {
    val first = contribution.beforeGeneration == Revision(2)
    requireLocalSalesSource(value.saleId == saleId && value.producer == contribution.producer &&
        value.coveredProducer == contribution.previousProducer && value.finalizeProducer == contribution.finalizeProducer &&
        contribution.previousContributionDigest != null && value.covered.contributionDigest == contribution.previousContributionDigest &&
        value.covered.afterGeneration == contribution.beforeGeneration &&
        value.covered.acceptOperationId == contribution.previousProducer.operationId &&
        value.covered.caseId == contribution.previousProducer.caseId &&
        (value.previousWitnessDigest == null) == first &&
        value.producers.isNotEmpty() && value.producers.size <= LocalReturnEntitlementProvenanceProfile.MAX_PRODUCERS &&
        value.producers.map { it.operationId.value } == value.producers.map { it.operationId.value }.distinct().sorted() &&
        value.producers.all { it.bytes > 0 } &&
        value.producers.any { it.operationId == value.covered.acceptOperationId } &&
        value.producers.any { it.operationId == contribution.finalizeProducer.operationId } == first &&
        value.resources.size <= LocalReturnEntitlementProvenanceProfile.MAX_RESOURCES &&
        value.resources == value.resources.distinct().sortedWith(witnessResourceOrder))
}

/** Held diagnostics only: what one walk actually loaded. Never authority. */
internal class LocalReturnEntitlementWalkCounters {
    private val retained = mutableSetOf<OperationId>()
    var ownerChecks: Int = 0
    var deltas: Int = 0
    var mode: String = "FULL"
    fun retained(value: RetainedCommandEvidence) { retained += value.operationId }
    fun line(saleId: DomainId, advances: Int): String =
        "POS_RETURN_ENTITLEMENT_WALK mode=$mode sale=${saleId.value} advances=$advances " +
            "oldProducers=${retained.size} ownerChecks=$ownerChecks deltas=$deltas"
}

/** Result of a held replay: the generation-1 image and the remaining walk state. */
internal class LocalReturnEntitlementReplayEnd(val generation: Revision, val payload: StoredBytes, val digest: PayloadDigest,
    val advances: Int)

/**
 * HELD replay reader. Given the rooted latest Accept (already fully walked by the caller),
 * consume the hash-linked deltas for every earlier case: re-check every CURRENT row/claim
 * the full walk accepts, replay exact per-producer charges and resources, then perform every
 * distinct owner's live WORK read with the exact entry predicate. Returns null (exact
 * fallback to the full walk) only when the rooted original itself wrote no delta. A missing
 * or malformed delta under the active profile fails closed.
 */
internal suspend fun replayReturnEntitlementWitness(view: CommandReadView, saleId: DomainId,
    locator: LocalReturnEntitlementLocator, latest: RetainedCommandEvidence, latestContribution: LocalReturnEntitlementContribution,
    proof: LocalReturnEntitlementProofBudget, dependencies: LocalReturnCaseDependencies, visited: MutableSet<OperationId>,
    counters: LocalReturnEntitlementWalkCounters): LocalReturnEntitlementReplayEnd? {
    val profile = LocalReturnEntitlementWitnessProfile
    val rootKey = profile.key(latest.operationId)
    if (latest.aggregateWrites.none { it.key == rootKey }) {
        requireLocalSalesSource(latest.aggregateWrites.none { it.key.kind == profile.KIND })
        counters.mode = "FALLBACK"
        return null
    }
    var row = LocalSalesStorage.required(view, rootKey, profile.schema())
    requireLocalSalesSource(row.revision == Revision(1) &&
        returnEntitlementWriteMatches(latest, rootKey, row.revision, row.schema, row.payload, row.digest))
    var newer = latestContribution
    var advances = 0
    val owners = linkedMapOf<DomainId, MutableList<LocalReturnEntitlementWitnessCase>>()
    while (true) {
        requireLocalSalesSource(sha256(row.payload.copyBytes()) == row.digest)
        val delta = decodeLocalSalesSource(row.payload, LocalReturnEntitlementWitness.serializer(), profile.MAX_BYTES)
        requireReturnEntitlementWitnessShape(delta, saleId, newer)
        requireLocalSalesSource(delta.scope.value() == view.scope && advances < LocalReturnEntitlementProvenanceProfile.MAX_ADVANCES &&
            visited.add(delta.coveredProducer.operationId) && delta.finalizeProducer == locator.finalizeProducer)
        val case = delta.covered
        // Every CURRENT predicate of the full iteration; immutable producer/event content is
        // represented by the delta the rooted chain authenticates.
        val contribution = readReturnEntitlementContribution(view, case.acceptOperationId)
        val value = contribution.value
        requireLocalSalesSource(contribution.stored.digest == case.contributionDigest && value.saleId == saleId &&
            value.producer == delta.coveredProducer && value.finalizeProducer == locator.finalizeProducer &&
            value.afterGeneration == newer.beforeGeneration && value.afterDigest == newer.beforeDigest)
        val caseKey = LocalReturnCaseProfileV1.key(LocalReturnCaseProfileV1.CASE, case.caseId)
        val caseRow = LocalSalesStorage.required(view, caseKey)
        requireLocalSalesSource(caseRow.revision == case.caseRow && caseRow.digest == case.caseDigest &&
            sha256(caseRow.payload.copyBytes()) == caseRow.digest &&
            view.claim(LocalReturnCaseProfileV1.source("case", case.caseId)) == case.ownerId &&
            view.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_INTAKE_KIND, case.caseId)) == null &&
            view.claim(LocalSalesStoreProfile.unique("return_intake", case.caseId)) == null)
        val claim = LocalSalesStorage.required(view, LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_CLAIM_KIND, case.caseId))
        requireLocalSalesSource(claim.revision == case.claimRow && claim.digest == case.claimDigest &&
            sha256(claim.payload.copyBytes()) == claim.digest &&
            view.claim(LocalReturnCaseProfileV1.source("claim", case.caseId)) == case.caseId &&
            view.claim(LocalSalesStoreProfile.unique("return_claim", case.caseId)) == saleId &&
            view.claim(LocalSalesStoreProfile.unique("accepted_return", case.returnId)) == saleId &&
            view.claim(LocalSalesStoreProfile.unique("return_claim_source", case.returnId)) == case.caseId &&
            view.claim(LocalSalesStoreProfile.unique("claim_acceptance", case.caseId)) == case.returnId)
        val beforeKey = LocalReturnCaseProfileV1.key(LocalReturnCaseProfileV1.ENTITLEMENT_BEFORE, DomainId(case.acceptOperationId.value))
        val before = LocalSalesStorage.required(view, beforeKey)
        requireLocalSalesSource(before.revision == Revision(1) && before.digest == value.beforeDigest && before.digest == case.beforeDigest &&
            sha256(before.payload.copyBytes()) == before.digest)
        owners.getOrPut(case.ownerId) { mutableListOf() } += case
        for (producer in delta.producers) proof.charge(producer.operationId, producer.bytes)
        proof.resource(delta.resources.toSet())
        advances += 1
        counters.deltas += 1
        val previous = delta.previousWitnessDigest
        if (previous == null) {
            requireLocalSalesSource(value.beforeGeneration == Revision(1) && value.previousProducer == value.finalizeProducer &&
                value.previousContributionDigest == null)
            // Every distinct owner's live WORK index, read and charged exactly as the full walk does.
            for ((owner, cases) in owners) {
                val work = dependencies.live { findReturnCaseWork(view, owner, dependencies) }
                    ?: throw LocalSalesSourceUnavailable(LocalSalesSourceFailure.MISSING)
                for (selected in cases) requireLocalSalesSource(work.value.entries.singleOrNull { it.caseId == selected.caseId } ==
                    LocalReturnCaseWorkEntryV1(selected.caseId, selected.caseRevision, LocalReturnCaseStageV1.ACCEPTED_DISPOSITION_PENDING))
                counters.ownerChecks += 1
            }
            proof.resource(dependencies.snapshot())
            counters.mode = "REPLAY"
            return LocalReturnEntitlementReplayEnd(value.beforeGeneration, before.payload, before.digest, advances)
        }
        row = LocalSalesStorage.required(view, profile.key(case.acceptOperationId), profile.schema())
        requireLocalSalesSource(row.revision == Revision(1) && row.digest == previous)
        newer = value
    }
}
