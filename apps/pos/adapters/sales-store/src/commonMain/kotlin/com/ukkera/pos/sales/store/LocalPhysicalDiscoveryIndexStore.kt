package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalImportSettlementWitness
import com.ukkera.pos.database.NativeOriginalSettledAncestryProof
import com.ukkera.pos.database.NativeOriginalSettledAncestryQuery
import com.ukkera.pos.database.NativeOriginalSettledAncestryVerification
import com.ukkera.pos.database.NativeOriginalSettlementStage
import com.ukkera.pos.database.NativeOriginalStableSettlementIdentity
import com.ukkera.pos.database.PhysicalArchiveAllocation
import com.ukkera.pos.database.PhysicalArchiveAllocationIndex
import com.ukkera.pos.database.PhysicalArchiveAllocationRoot
import com.ukkera.pos.database.PhysicalArchiveAllocationSide
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException

/**
 * Sole-writer durable discovery index & archive-before-root store for one paired cohost installation.
 *
 * Crash & rollback contract:
 * - Ordinary root transition:
 *   1. Write & force inactive A/B slot (`generation + 1`). Crash here leaves prior pin & slot intact.
 *   2. Pin `(generation + 1, digest)` in the disjoint monotonic parity root pin BEFORE removing `generation`.
 *      Crash here leaves consecutive pins `{g, g+1}`; cold reopen selects `g+1`, verifies its A/B slot
 *      hash & AEAD against `digest(g+1)`, and deletes `g` only after verification succeeds (never falling
 *      back to `g` if `g+1` is missing/corrupt!).
 *   3. Delete superseded parity pin `g`.
 * - Closed-generation archive-before-root transition ([sealClosedGeneration]):
 *   1. `CREATE_NEW` + force immutable Tier-2 archive segment (`archive-gGGGGGG-v2.enc`), idempotent
 *      ONLY if an orphan on disk verifies byte-for-byte identical under AEAD + AAD + canonical decode.
 *   2. `CREATE_NEW` + force next immutable Tier-2 bucket manifest (`bucket-bBBB-sSS-v2.enc`), never
 *      overwriting the predecessor manifest `s(SS-1)`.
 *   3. Write & force inactive A/B root + advance monotonic parity pin + delete superseded parity pin.
 *   4. ONLY AFTER step 3 commits durably: delete ONLY the superseded derived bucket manifest
 *      `s(SS-1)`. Never deletes any archive segment or original physical evidence file.
 *
 * Cold-reopen settled-ancestry gate:
 * Whenever a cold-reopened root contains settled entries, sealed archive generations, or a pinned
 * anchor head, it starts in [pendingAncestryVerification] (`lookupSettledImport`, `lookupArchivedSettled`,
 * and `verifiedRootOrNull()` return null/refused) until the live native history provider issues an
 * opaque [NativeOriginalSettledAncestryProof] bound to the exact same current owner lifetime.
 */
internal class LocalPhysicalDiscoveryIndexStore private constructor(
    private val files: LocalPhysicalDiscoverySlotFiles,
    private val rootPin: LocalPhysicalDiscoveryRootPin,
    private val archiveStore: LocalPhysicalDiscoveryArchiveStore?,
    initialRoot: LocalPhysicalDiscoveryRootV1,
    private val expectedOwnerToken: Any?,
    private val liveOwnerCheck: (() -> Boolean)?,
    initialPendingAncestry: Boolean,
    initialPendingWatermark: Boolean = false,
) {
    private var currentRoot: LocalPhysicalDiscoveryRootV1 = initialRoot
    private var closed = false
    private var uncertain = false
    private var closeResult: LocalPhysicalSpoolClose? = null
    private var pendingAncestryVerification: Boolean = initialPendingAncestry
    private var pendingWatermarkVerification: Boolean = initialPendingWatermark
    private var verifiedAncestryProof: NativeOriginalSettledAncestryProof? = null

    val root: LocalPhysicalDiscoveryRootV1 get() = currentRoot
    val isUncertain: Boolean get() = uncertain
    val needsAncestryVerification: Boolean get() = !closed && !uncertain && pendingAncestryVerification
    val needsWatermarkVerification: Boolean get() = !closed && !uncertain && pendingWatermarkVerification
    val ancestryProof: NativeOriginalSettledAncestryProof? get() = verifiedAncestryProof
    private var partialMasterWatermark: LocalPhysicalDiscoveryCatalogueWatermark? = null

    internal fun isVerifiedPartialMasterAppend(
        selected: LocalPhysicalDiscoveryRootV1,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): Boolean = hasVerifiedAuthority() && currentRoot === selected && selected.pendingAppend != null &&
        partialMasterWatermark == watermark

    /**
     * The attached cold loan verified the allocated Master and either the Client's original vacancy
     * or (when [clientEmptySuccessorSlot0Frame] is provided) Client's provably empty successor
     * generation (`watermark.clientMaxGeneration + 1`). When rebasing an empty Client successor, the
     * old paired watermark stays untouched and an explicit durable partial cut is pinned until the
     * matching Client receipt lands.
     */
    internal fun retainRecoveredMasterAppend(
        before: LocalPhysicalDiscoveryRootV1,
        actual: LocalPhysicalDiscoveryCatalogueWatermark,
        clientEmptySuccessorSlot0Frame: PayloadDigest? = null,
    ): LocalPhysicalDiscoveryIndexLoad {
        val pending = checkNotNull(before.pendingAppend)
        val prior = before.watermark
        check(!closed && !uncertain && !pendingAncestryVerification && pendingWatermarkVerification &&
            currentRoot === before && actual != prior &&
            actual.masterMaxGeneration == prior.masterMaxGeneration + (if (pending.masterVacantFrame == null) 1 else 0) &&
            (actual.masterTipRootDigest == prior.masterTipRootDigest) == (pending.masterVacantFrame != null) &&
            actual.masterTipEntriesDigest != prior.masterTipEntriesDigest)
        val existingPartial = pending.partialClientSuccessor
        if (existingPartial != null) {
            check(clientEmptySuccessorSlot0Frame == null && actual == pending.observedPartialWatermark(prior))
            partialMasterWatermark = actual
            pendingWatermarkVerification = false
            return LocalPhysicalDiscoveryIndexLoad.Loaded(before)
        }
        if (clientEmptySuccessorSlot0Frame == null) {
            check(actual.clientMaxGeneration == prior.clientMaxGeneration &&
                actual.clientTipRootDigest == prior.clientTipRootDigest &&
                actual.clientTipEntriesDigest == prior.clientTipEntriesDigest)
            partialMasterWatermark = actual
            pendingWatermarkVerification = false
            return LocalPhysicalDiscoveryIndexLoad.Loaded(before)
        }
        check(pending.clientVacantFrame == null && pending.clientSlot == 0 &&
            actual.clientMaxGeneration == prior.clientMaxGeneration + 1 &&
            actual.clientTipRootDigest != prior.clientTipRootDigest &&
            actual.clientTipEntriesDigest != prior.clientTipEntriesDigest)
        val rebased = pending.withPartialClientSuccessor(
            LocalPhysicalDiscoveryPartialClientSuccessorV1(
                masterTipRootDigest = actual.masterTipRootDigest,
                masterTipEntriesDigest = actual.masterTipEntriesDigest,
                clientTipRootDigest = actual.clientTipRootDigest,
                clientTipEntriesDigest = actual.clientTipEntriesDigest,
                clientSlot0VacantFrame = clientEmptySuccessorSlot0Frame,
            ),
        )
        val next = before.withTransition(
            indexGeneration = before.indexGeneration + 1L,
            pendingAppend = rebased,
        )
        return when (val persisted = persistTransition(next)) {
            is LocalPhysicalDiscoveryPersistResult.Persisted -> {
                partialMasterWatermark = actual
                pendingWatermarkVerification = false
                LocalPhysicalDiscoveryIndexLoad.Loaded(persisted.root)
            }
            is LocalPhysicalDiscoveryPersistResult.Refused -> LocalPhysicalDiscoveryIndexLoad.Unmatched(persisted.reason)
        }
    }

    /**
     * Completes Phase-2 exact master+client catalogue watermark verification for a preflight-opened
     * store. Authority remains strictly withheld until BOTH live settled ancestry AND exact master
     * + client catalogue watermarks match; any drift marks the store uncertain and fails closed.
     */
    fun confirmCatalogueWatermark(
        currentWatermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryIndexLoad {
        if (closed || uncertain) {
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        if (currentRoot.watermark != currentWatermark) {
            uncertain = true
            verifiedAncestryProof = null
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        pendingWatermarkVerification = false
        return if (pendingAncestryVerification) {
            LocalPhysicalDiscoveryIndexLoad.PendingAncestryVerification(
                currentRoot.indexGeneration, currentRoot.sealedRootDigest)
        } else {
            LocalPhysicalDiscoveryIndexLoad.Loaded(currentRoot)
        }
    }

    /** Used after the watched cold verifier closes both planned slot and journal observations. */
    internal fun finishRecoveredAppend(
        before: LocalPhysicalDiscoveryRootV1,
        actualWatermark: LocalPhysicalDiscoveryCatalogueWatermark,
        entry: LocalPhysicalDiscoveryActiveEntry?,
    ): LocalPhysicalDiscoveryIndexLoad {
        val pending = checkNotNull(before.pendingAppend)
        check(!closed && !uncertain && !pendingAncestryVerification && pendingWatermarkVerification &&
            currentRoot === before)
        val prior = before.watermark
        val partial = pending.partialClientSuccessor
        if (partial != null) {
            // Master already durably landed and Client's empty successor was pinned: recovery may
            // never clear pendingAppend with entry == null, and a landed pair must match the exact
            // pinned Master tip and Client successor root.
            check(entry != null &&
                actualWatermark.masterTipRootDigest == partial.masterTipRootDigest &&
                actualWatermark.masterTipEntriesDigest == partial.masterTipEntriesDigest &&
                actualWatermark.clientTipRootDigest == partial.clientTipRootDigest &&
                actualWatermark.clientTipEntriesDigest != partial.clientTipEntriesDigest)
        }
        // A watched read can find the Master successor fully installed and empty. Its
        // preceding catalogue and every journal slot were checked before this transition.
        val emptyMasterSuccessor = partial == null && pending.masterVacantFrame == null &&
            actualWatermark.masterMaxGeneration == prior.masterMaxGeneration + 1 &&
            actualWatermark.masterTipRootDigest != prior.masterTipRootDigest &&
            actualWatermark.masterTipEntriesDigest != prior.masterTipEntriesDigest &&
            actualWatermark.clientMaxGeneration == prior.clientMaxGeneration &&
            actualWatermark.clientTipRootDigest == prior.clientTipRootDigest &&
            actualWatermark.clientTipEntriesDigest == prior.clientTipEntriesDigest
        check(if (entry == null) actualWatermark == prior || emptyMasterSuccessor else
            pending.matches(entry, prior) &&
                actualWatermark.masterMaxGeneration == entry.masterGeneration &&
                actualWatermark.clientMaxGeneration == entry.clientGeneration &&
                (actualWatermark.masterTipRootDigest == before.watermark.masterTipRootDigest) ==
                    (pending.masterVacantFrame != null) &&
                (actualWatermark.clientTipRootDigest == before.watermark.clientTipRootDigest) ==
                    (pending.clientVacantFrame != null))
        val entries = if (entry == null) before.activeEntries else
            (before.activeEntries + entry).sortedBy { it.clientAllocationId.value }
        val next = before.withTransition(indexGeneration = before.indexGeneration + 1L, watermark = actualWatermark,
            activeEntries = entries, pendingAppend = null)
        return when (val persisted = persistTransition(next)) {
            is LocalPhysicalDiscoveryPersistResult.Persisted -> {
                pendingWatermarkVerification = false
                LocalPhysicalDiscoveryIndexLoad.Loaded(persisted.root)
            }
            is LocalPhysicalDiscoveryPersistResult.Refused -> LocalPhysicalDiscoveryIndexLoad.Unmatched(persisted.reason)
        }
    }

    fun verifiedRootOrNull(): LocalPhysicalDiscoveryRootV1? {
        if (!hasVerifiedAuthority()) return null
        return currentRoot
    }

    /** Plans which catalogue files can be deferred. Positive operational authority still
     * requires an exact watermark match after the active catalogues have been opened. */
    fun preflightSealedGenerationDescriptors(): Map<Int, LocalPhysicalDiscoverySealedGenerationDescriptor>? {
        if (!hasVerifiedAncestry()) return null
        val root = currentRoot
        if (root.sealedGenerationCount == 0) return emptyMap()
        val archive = archiveStore ?: return null
        val authority = AuthorityIdentity(root.authorityAssignmentId, root.authorityDeviceId, root.authorityEpoch)
        val descriptors = linkedMapOf<Int, LocalPhysicalDiscoverySealedGenerationDescriptor>()
        for ((bucket, digest) in root.sealedBucketDigests) {
            val (manifest, _) = archive.readAndVerifyBucketManifest(
                bucket = bucket,
                sealedCount = root.sealedCountInBucket(bucket),
                expectedManifestDigest = digest,
                expectedScope = root.scope,
                expectedInstallationId = root.installationId,
                expectedGenesisDigest = root.installationGenesisDigest,
                expectedAuthority = authority,
                expectedFoundingActorId = root.foundingActorId,
                expectedMaster = root.masterCatalogue,
                expectedClient = root.clientCatalogue,
            )
            for (descriptor in (manifest ?: return null).descriptors) {
                if (!root.isGenerationSealed(descriptor.generation) ||
                    descriptors.put(descriptor.generation, descriptor) != null) return null
            }
        }
        return descriptors.takeIf { it.size == root.sealedGenerationCount && hasVerifiedAncestry() && currentRoot === root }
    }

    /**
     * Exposes a canonical persisted positive IMPORT_SETTLED record from the hot Tier-1 window ONLY
     * when the store is open, certain, live-owner current, and (after cold reopen) backed by a
     * provider-issued [NativeOriginalSettledAncestryProof] on this exact owner lifetime.
     */
    fun lookupSettledImport(clientAllocationId: DomainId): LocalPhysicalDiscoverySettledEntry? {
        if (!hasVerifiedAuthority()) return null
        return currentRoot.recentSettled.singleOrNull { it.identity.clientSource.allocationId == clientAllocationId }
    }

    /**
     * O(1) point-rehydration lookup inside a sealed Tier-2 generation: reads ONLY the single
     * root-pinned bucket manifest and the single descriptor-pinned archive segment. Never bypasses
     * the monotonic parity pin or live settled-ancestry proof gate.
     */
    fun lookupArchivedSettled(
        generation: Int,
        clientAllocationId: DomainId,
    ): LocalPhysicalDiscoveryArchiveLookupResult {
        if (!hasVerifiedAuthority()) {
            return LocalPhysicalDiscoveryArchiveLookupResult.Unmatched(
                if (pendingAncestryVerification) LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN
                else LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE,
            )
        }
        val archive = archiveStore
            ?: return LocalPhysicalDiscoveryArchiveLookupResult.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX)
        return LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
            verifiedRoot = currentRoot,
            archive = archive,
            generation = generation,
            clientAllocationId = clientAllocationId,
        )
    }

    fun lookupActive(clientAllocationId: DomainId): LocalPhysicalDiscoveryActiveEntry? {
        if (!hasVerifiedAuthority()) return null
        return currentRoot.activeEntries.singleOrNull { it.clientAllocationId == clientAllocationId }
    }

    /** Only an active exact-cut reader may use a sealed allocation point. */
    suspend fun lookupSealedAllocation(
        root: LocalPhysicalDiscoveryRootV1,
        side: PhysicalArchiveAllocationSide,
        id: DomainId,
    ): PhysicalArchiveAllocation? {
        check(hasVerifiedAuthority() && currentRoot === root)
        val allocationRoot = checkNotNull(root.sealedAllocationRoot)
        val archive = checkNotNull(archiveStore)
        check(archive.supportsAllocationNodes)
        val selected = PhysicalArchiveAllocationIndex.find(allocationRoot, archive.allocationNodes(root), side, id)
        check(hasVerifiedAuthority() && currentRoot === root)
        selected?.let { check(root.isGenerationSealed(it.generation)) }
        return selected
    }

    class SealedAllocationAbsence private constructor(
        private val index: LocalPhysicalDiscoveryIndexStore,
        private val root: LocalPhysicalDiscoveryRootV1,
        private val catalogue: LocalPhysicalAllocationCatalogue,
        private val id: DomainId,
    ) {
        fun requireCurrent(catalogue: LocalPhysicalAllocationCatalogue, id: DomainId) {
            check(this.catalogue === catalogue && this.id == id && index.verifiedRootOrNull() === root)
        }

        fun afterReservation(reserved: LocalPhysicalDiscoveryRootV1): SealedAllocationAbsence {
            val pending = checkNotNull(reserved.pendingAppend)
            val reservedId = when (catalogue.binding) {
                reserved.masterCatalogue -> pending.masterAllocationId
                reserved.clientCatalogue -> pending.clientAllocationId
                else -> error("physical.discovery.catalogue_owner")
            }
            check(index.verifiedRootOrNull() === reserved && id == reservedId &&
                reserved.sealedAllocationRoot == root.sealedAllocationRoot && reserved.watermark == root.watermark &&
                (reserved === root || reserved.indexGeneration == root.indexGeneration + 1L))
            return SealedAllocationAbsence(index, reserved, catalogue, id)
        }

        companion object {
            suspend fun prove(
                index: LocalPhysicalDiscoveryIndexStore,
                root: LocalPhysicalDiscoveryRootV1,
                catalogue: LocalPhysicalAllocationCatalogue,
                id: DomainId,
            ): SealedAllocationAbsence? {
                val side = when (catalogue.binding) {
                    root.masterCatalogue -> PhysicalArchiveAllocationSide.MASTER
                    root.clientCatalogue -> PhysicalArchiveAllocationSide.CLIENT
                    else -> error("physical.discovery.catalogue_owner")
                }
                if (index.lookupSealedAllocation(root, side, id) != null) return null
                return SealedAllocationAbsence(index, root, catalogue, id)
            }
        }
    }

    /** Builds the bounded query for the live native history provider on cold reopen. */
    fun buildAncestryQuery(): NativeOriginalSettledAncestryQuery? {
        if (closed || uncertain || !pendingAncestryVerification) return null
        val r = currentRoot
        val anchor = r.anchorObservedHead ?: return null
        val anchorRoot = r.anchorObservedStateRootDigest ?: return null
        return try {
            NativeOriginalSettledAncestryQuery(
                scope = r.scope,
                installationId = r.installationId,
                installationGenesisDigest = r.installationGenesisDigest,
                authorityAssignmentId = r.authorityAssignmentId,
                authorityDeviceId = r.authorityDeviceId,
                authorityEpoch = r.authorityEpoch,
                foundingActorId = r.foundingActorId,
                anchorObservedHead = anchor,
                anchorObservedStateRootDigest = anchorRoot,
                settledIdentities = r.recentSettled.map { it.identity },
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Applies the opaque provider-issued [NativeOriginalSettledAncestryVerification] at the exact
     * same current owner lifetime. Refuses any missing, mismatched, rolled-back, wrong-advanced-head,
     * or foreign-owner proof without ever exposing persisted settled entries or archive authority.
     */
    fun applyAncestryVerification(
        verification: NativeOriginalSettledAncestryVerification,
        ownerToken: Any,
    ): LocalPhysicalDiscoveryIndexLoad {
        if (closed || uncertain || !pendingAncestryVerification) {
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        if (expectedOwnerToken != null && expectedOwnerToken !== ownerToken) {
            uncertain = true
            verifiedAncestryProof = null
            return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
        }
        when (verification) {
            is NativeOriginalSettledAncestryVerification.Refused -> {
                uncertain = true
                verifiedAncestryProof = null
                return LocalPhysicalDiscoveryIndexLoad.Unmatched(mapAncestryRefusal(verification.reason))
            }
            is NativeOriginalSettledAncestryVerification.Verified -> {
                val proof = verification.proof
                val r = currentRoot
                val expectedIdentitiesDigest = NativeOriginalSettledAncestryQuery.settledIdentitiesDigest(
                    r.recentSettled.map { it.identity })
                if (!proof.belongsToCurrentOwner(ownerToken) ||
                    proof.scope != r.scope ||
                    proof.installationId != r.installationId ||
                    proof.installationGenesisDigest != r.installationGenesisDigest ||
                    proof.authorityAssignmentId != r.authorityAssignmentId ||
                    proof.authorityDeviceId != r.authorityDeviceId ||
                    proof.authorityEpoch != r.authorityEpoch ||
                    proof.foundingActorId != r.foundingActorId ||
                    proof.verifiedAnchorHead != r.anchorObservedHead ||
                    proof.verifiedAnchorStateRootDigest != r.anchorObservedStateRootDigest ||
                    proof.verifiedIdentitiesDigest != expectedIdentitiesDigest ||
                    proof.verifiedIdentityDigests.size != r.recentSettled.size) {
                    uncertain = true
                    verifiedAncestryProof = null
                    return LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
                }
                verifiedAncestryProof = proof
                pendingAncestryVerification = false
                return LocalPhysicalDiscoveryIndexLoad.Loaded(r)
            }
        }
    }

    /**
     * Authoritative pre-publication / pre-capture active registration across all domains.
     * Enforces monotonic state transitions (`ALLOCATED_PRE_START -> PENDING_IMPORT -> UNKNOWN_UNRESOLVED`),
     * immutable `allocationKind`, strict disjointness, and bounded capacity.
     */
    internal fun reserveAppend(
        entry: LocalPhysicalDiscoveryPendingAppendV1,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryPersistResult {
        if (!hasVerifiedAuthority() || closed || uncertain) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        val prev = currentRoot
        if (prev.watermark != watermark || (prev.pendingAppend != null && prev.pendingAppend != entry)) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.pendingAppend == entry) return LocalPhysicalDiscoveryPersistResult.Persisted(prev)
        if (entry.partialClientSuccessor != null) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.activeEntries.size >= LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        val reserved = try {
            prev.withTransition(indexGeneration = prev.indexGeneration + 1L, pendingAppend = entry)
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        return persistTransition(reserved)
    }

    fun recordActiveAllocation(
        entry: LocalPhysicalDiscoveryActiveEntry,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryPersistResult = recordActiveAllocation(entry, watermark, null)

    internal fun recordActiveAllocation(
        entry: LocalPhysicalDiscoveryActiveEntry,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
        precedingWatermark: LocalPhysicalDiscoveryCatalogueWatermark?,
        reservedAppend: LocalPhysicalDiscoveryPendingAppendV1? = null,
    ): LocalPhysicalDiscoveryPersistResult {
        if (closed || uncertain) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        if (pendingWatermarkVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        if (pendingAncestryVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
        val prev = currentRoot
        if (prev.pendingAppend != reservedAppend ||
            (reservedAppend != null && !reservedAppend.matches(entry, prev.watermark))) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        reservedAppend?.partialClientSuccessor?.let { partial ->
            if (watermark.masterMaxGeneration != entry.masterGeneration ||
                watermark.masterTipRootDigest != partial.masterTipRootDigest ||
                watermark.masterTipEntriesDigest != partial.masterTipEntriesDigest ||
                watermark.clientMaxGeneration != entry.clientGeneration ||
                watermark.clientTipRootDigest != partial.clientTipRootDigest ||
                watermark.clientTipEntriesDigest == partial.clientTipEntriesDigest) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
            }
        }
        if (precedingWatermark != null && (prev.watermark != precedingWatermark ||
                (entry.state != LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START && watermark != precedingWatermark))) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (watermark.masterMaxGeneration < prev.watermark.masterMaxGeneration ||
            watermark.clientMaxGeneration < prev.watermark.clientMaxGeneration) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.recentSettled.any {
                it.identity.clientSource.allocationId == entry.clientAllocationId ||
                    it.identity.masterSource.allocationId == entry.masterAllocationId
            }) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if ((prev.isGenerationSealed(entry.clientGeneration) || prev.isGenerationSealed(entry.masterGeneration)) &&
            entry.allocationKind.sealableWhenImportSettled &&
            entry.state != LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        val existing = prev.activeEntries.singleOrNull { it.clientAllocationId == entry.clientAllocationId }
        if (existing != null) {
            return if (existing == entry && prev.watermark == watermark) LocalPhysicalDiscoveryPersistResult.Persisted(prev)
            else if (existing.masterAllocationId != entry.masterAllocationId ||
                existing.requirementDigest != entry.requirementDigest ||
                existing.masterGeneration != entry.masterGeneration ||
                existing.clientGeneration != entry.clientGeneration ||
                existing.masterSlotIndex != entry.masterSlotIndex ||
                existing.clientSlotIndex != entry.clientSlotIndex ||
                existing.allocationKind != entry.allocationKind) {
                LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            } else {
                // Monotonic progression only: ALLOCATED_PRE_START -> PENDING_IMPORT -> UNKNOWN_UNRESOLVED.
                if (!existing.state.canAdvanceTo(entry.state)) {
                    return LocalPhysicalDiscoveryPersistResult.Refused(
                        if (existing.state == LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED)
                            LocalPhysicalDiscoveryRefusalReason.UNKNOWN_NOT_SETTLEABLE
                        else LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION,
                    )
                }
                val nextActive = (prev.activeEntries.filterNot { it.clientAllocationId == entry.clientAllocationId } + entry)
                    .sortedBy { it.clientAllocationId.value }
                val candidate = try {
                    prev.withTransition(
                        indexGeneration = prev.indexGeneration + 1L,
                        watermark = watermark,
                        activeEntries = nextActive,
                    )
                } catch (_: IllegalArgumentException) {
                    return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
                }
                persistTransition(candidate)
            }
        }
        if (prev.activeEntries.any { it.masterAllocationId == entry.masterAllocationId }) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if (prev.activeEntries.size >= LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        val nextActive = (prev.activeEntries + entry).sortedBy { it.clientAllocationId.value }
        val candidate = try {
            prev.withTransition(
                indexGeneration = prev.indexGeneration + 1L,
                watermark = watermark,
                activeEntries = nextActive,
                pendingAppend = null,
            )
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        return persistTransition(candidate).also {
            if (it is LocalPhysicalDiscoveryPersistResult.Persisted) partialMasterWatermark = null
        }
    }

    /**
     * Persists a positive IMPORT_SETTLED record from an opaque root-authenticated witness.
     * Moves the exact retail-payment allocation out of [activeEntries] (refusing UNKNOWN_UNRESOLVED
     * and non-retail-payment kinds) into [recentSettled] with monotonic anti-rollback cut advancement.
     */
    fun recordImportSettled(
        witness: NativeOriginalImportSettlementWitness,
        masterGeneration: Int,
        clientGeneration: Int,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoveryPersistResult = recordImportSettled(witness, masterGeneration, clientGeneration, watermark,
        requireActiveAtCurrentWatermark = false)

    internal fun recordImportSettled(
        witness: NativeOriginalImportSettlementWitness,
        masterGeneration: Int,
        clientGeneration: Int,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
        requireActiveAtCurrentWatermark: Boolean,
    ): LocalPhysicalDiscoveryPersistResult {
        if (closed || uncertain) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        if (pendingWatermarkVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        if (pendingAncestryVerification) return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
        val prev = currentRoot
        if (prev.pendingAppend != null || (requireActiveAtCurrentWatermark && prev.watermark != watermark)) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        val stable = witness.stableIdentity
        if (witness.stage != NativeOriginalSettlementStage.IMPORT_SETTLED ||
            !NativeOriginalStableSettlementIdentity.supportsDomain(stable.domain) ||
            stable.scope != prev.scope ||
            stable.installationId != prev.installationId ||
            stable.installationGenesisDigest != prev.installationGenesisDigest ||
            stable.authorityAssignmentId != prev.authorityAssignmentId ||
            stable.authorityDeviceId != prev.authorityDeviceId ||
            stable.authorityEpoch != prev.authorityEpoch ||
            stable.foundingActorId != prev.foundingActorId ||
            stable.masterSource.catalogueId != prev.masterCatalogue.catalogueId ||
            stable.masterSource.keyId != prev.masterCatalogue.keyId ||
            stable.clientSource.catalogueId != prev.clientCatalogue.catalogueId ||
            stable.clientSource.keyId != prev.clientCatalogue.keyId) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
        }
        if (watermark.masterMaxGeneration < prev.watermark.masterMaxGeneration ||
            watermark.clientMaxGeneration < prev.watermark.clientMaxGeneration ||
            masterGeneration > watermark.masterMaxGeneration ||
            clientGeneration > watermark.clientMaxGeneration) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        if (prev.isGenerationSealed(clientGeneration)) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        val observedHead = witness.observedCutHead
        val observedRoot = witness.observedCutStateRootDigest
        if (observedHead.installationGenesisDigest != prev.installationGenesisDigest) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH)
        }
        prev.anchorObservedHead?.let { priorAnchor ->
            if (observedHead.historySequence < priorAnchor.historySequence) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.HISTORY_CUT_ROLLBACK)
            }
            if (observedHead.historySequence == priorAnchor.historySequence &&
                (observedHead != priorAnchor || observedRoot != prev.anchorObservedStateRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.HISTORY_HEAD_MISMATCH)
            }
        }
        val clientId = stable.clientSource.allocationId
        val masterId = stable.masterSource.allocationId
        val activeMatch = prev.activeEntries.singleOrNull { it.clientAllocationId == clientId }
        if (activeMatch != null) {
            if (activeMatch.state == LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED ||
                !activeMatch.allocationKind.sealableWhenImportSettled) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.UNKNOWN_NOT_SETTLEABLE)
            }
            if (!activeMatch.allocationKind.matchesSettledDomain(stable.domain) ||
                activeMatch.masterAllocationId != masterId ||
                activeMatch.requirementDigest != stable.requirementDigest ||
                activeMatch.masterGeneration != masterGeneration ||
                activeMatch.clientGeneration != clientGeneration ||
                activeMatch.masterSlotIndex != stable.masterSource.nativeSlotIndex ||
                activeMatch.clientSlotIndex != stable.clientSource.nativeSlotIndex) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            }
        }
        val existingSettled = prev.recentSettled.singleOrNull { it.identity.clientSource.allocationId == clientId }
        if (existingSettled != null) {
            return if (existingSettled.identity == stable &&
                existingSettled.stableIdentityDigest == stable.stableIdentityDigest &&
                existingSettled.masterGeneration == masterGeneration &&
                existingSettled.clientGeneration == clientGeneration) {
                if (prev.anchorObservedHead == observedHead && prev.anchorObservedStateRootDigest == observedRoot &&
                    prev.watermark == watermark) {
                    LocalPhysicalDiscoveryPersistResult.Persisted(prev)
                } else {
                    val candidate = try {
                        prev.withTransition(
                            indexGeneration = prev.indexGeneration + 1L,
                            watermark = watermark,
                            anchorObservedHead = observedHead,
                            anchorObservedStateRootDigest = observedRoot,
                        )
                    } catch (_: IllegalArgumentException) {
                        return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
                    }
                    persistTransition(candidate)
                }
            } else {
                LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
            }
        }
        if (requireActiveAtCurrentWatermark && activeMatch == null) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if (prev.recentSettled.any {
                it.identity.masterSource.allocationId == masterId ||
                    it.identity.recordingOperationId == stable.recordingOperationId ||
                    it.identity.intentOperationId == stable.intentOperationId ||
                    it.stableIdentityDigest == stable.stableIdentityDigest
            }) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION)
        }
        if (prev.recentSettled.size >= LocalPhysicalDiscoveryIndexFormatV1.MAX_RECENT_SETTLED_ENTRIES) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        val nextGen = prev.indexGeneration + 1L
        val settledEntry = LocalPhysicalDiscoverySettledEntry(
            identity = stable,
            masterGeneration = masterGeneration,
            clientGeneration = clientGeneration,
            recordedAtIndexGeneration = nextGen,
        )
        val nextActive = prev.activeEntries.filterNot { it.clientAllocationId == clientId }
        val nextSettled = (prev.recentSettled + settledEntry).sortedBy { it.identity.clientSource.allocationId.value }
        val candidate = try {
            prev.withTransition(
                indexGeneration = nextGen,
                watermark = watermark,
                anchorObservedHead = observedHead,
                anchorObservedStateRootDigest = observedRoot,
                activeEntries = nextActive,
                recentSettled = nextSettled,
                totalSettledCount = prev.totalSettledCount + 1L,
            )
        } catch (_: IllegalArgumentException) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        }
        return persistTransition(candidate)
    }

    /**
     * Genuine archive-before-root commit primitive for one closed catalogue generation [generation].
     *
     * Requires BOTH master and client writers to have closed [generation] (strictly below current
     * watermark max generations), exact 128-slot master & client accounting (`settled + retained
     * unsealable active == 128`), and zero sealable `ALLOCATED_PRE_START` / `PENDING_IMPORT`
     * entries remaining in [generation].
     *
     * Commit order:
     * 1. Write & force immutable Tier-2 archive segment (`CREATE_NEW`, authenticated-idempotent on orphan).
     * 2. Write & force next immutable Tier-2 bucket manifest (`s(prevCount + 1)`).
     * 3. Write & force inactive Tier-1 A/B root + monotonic parity `pinNext` + `deleteSuperseded`.
     * 4. ONLY AFTER step 3 succeeds durably: delete ONLY the superseded derived bucket manifest
     *    `s(prevCount)`. Original physical files and archive segments are NEVER deleted.
     */
    suspend fun sealClosedGeneration(
        generation: Int,
        masterGenerationRootDigest: PayloadDigest,
        clientGenerationRootDigest: PayloadDigest,
        watermark: LocalPhysicalDiscoveryCatalogueWatermark,
    ): LocalPhysicalDiscoverySealResult {
        if (generation !in 0 until LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
        }
        if (closed || uncertain) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        }
        if (pendingAncestryVerification) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN)
        }
        if (!hasVerifiedAuthority()) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
        }
        val archive = archiveStore
            ?: return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        val previous = currentRoot
        if (previous.pendingAppend != null) {
            return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
        }
        val advance = if (archive.supportsAllocationNodes && !previous.isGenerationSealed(generation) &&
            (previous.sealedAllocationRoot != null || previous.sealedGenerationCount == 0)) {
            val allocations = previous.recentSettled.filter { it.masterGeneration == generation && it.clientGeneration == generation }
                .map {
                    val identity = it.identity
                    PhysicalArchiveAllocation(
                        identity.masterSource.allocationId, identity.masterSource.nativeSlotIndex,
                        identity.clientSource.allocationId, identity.clientSource.nativeSlotIndex, generation, identity.requirementDigest,
                    )
                }
            if (allocations.isEmpty()) return LocalPhysicalDiscoverySealResult.Refused(
                LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE)
            try {
                PhysicalArchiveAllocationIndex.appendClosedGeneration(
                    previous.sealedAllocationRoot ?: PhysicalArchiveAllocationRoot.EMPTY, archive.allocationNodes(previous),
                    generation, allocations,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                uncertain = true
                return LocalPhysicalDiscoverySealResult.Refused(LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT)
            }
        } else null
        check(currentRoot === previous)
        return LocalPhysicalDiscoveryGenerationSealer.sealWithAllocationRoot(
            currentRoot = previous,
            archive = archive,
            generation = generation,
            masterGenerationRootDigest = masterGenerationRootDigest,
            clientGenerationRootDigest = clientGenerationRootDigest,
            watermark = watermark,
            onCorruptOrMismatch = { uncertain = true },
            nextAllocationRoot = advance?.root ?: previous.sealedAllocationRoot,
            persistRoot = { next ->
                val forced = if (advance == null) true else try {
                    archive.forceAllocationNodes(previous, advance)
                } catch (_: Exception) {
                    false
                }
                if (forced && currentRoot === previous && hasVerifiedAuthority()) persistTransition(next)
                else LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            },
        )
    }

    private fun hasVerifiedAuthority(): Boolean = !pendingWatermarkVerification && hasVerifiedAncestry()

    private fun hasVerifiedAncestry(): Boolean {
        if (closed || uncertain || pendingAncestryVerification) return false
        if (!liveOwnerStillCurrent()) return false
        val proof = verifiedAncestryProof
        if (proof != null) {
            val expected = expectedOwnerToken ?: return false
            if (!proof.belongsToCurrentOwner(expected)) return false
        }
        return true
    }

    private fun liveOwnerStillCurrent(): Boolean = liveOwnerCheck?.invoke() != false

    private fun persistTransition(next: LocalPhysicalDiscoveryRootV1): LocalPhysicalDiscoveryPersistResult {
        val prev = currentRoot
        val nextSlot = LocalPhysicalDiscoverySlot.forGeneration(next.indexGeneration)
        val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
            next.masterCatalogue, next.clientCatalogue, nextSlot, files.slotIdentity(nextSlot), rootPin.pinNamespaceDigest)
        val plaintext = LocalPhysicalDiscoveryIndexCodecV1.encode(next)
        val packed = try {
            LocalPhysicalDiscoveryIndexCodecV1.packSlot(files.cipher, aad, plaintext)
        } catch (_: Exception) {
            return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED)
        } finally { plaintext.fill(0) }
        try {
            // Step 1: write & force inactive A/B slot BEFORE updating monotonic parity root pin.
            if (!files.writeAndForceSlot(nextSlot, packed)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            // Step 2: write successor parity pin BEFORE removing predecessor parity pin.
            if (!rootPin.pinNext(next.indexGeneration, next.sealedRootDigest)) {
                uncertain = true
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            // Step 3: remove superseded parity pin (crash before here leaves consecutive {g, g+1} recoverable).
            if (!rootPin.deleteSuperseded(prev.indexGeneration, prev.sealedRootDigest)) {
                uncertain = true
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            currentRoot = next
            return LocalPhysicalDiscoveryPersistResult.Persisted(next)
        } finally { packed.fill(0) }
    }

    fun close(): LocalPhysicalSpoolClose {
        closeResult?.let { return it }
        closed = true
        val result = try { files.close() } catch (_: Exception) { LocalPhysicalSpoolClose.HELD }
        verifiedAncestryProof = null
        if (result != LocalPhysicalSpoolClose.CLOSED) uncertain = true
        return result.also { closeResult = it }
    }

    private fun mapAncestryRefusal(reason: NativeOriginalSettledAncestryVerification.Reason): LocalPhysicalDiscoveryRefusalReason =
        when (reason) {
            NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE ->
                LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH
            NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH ->
                LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH
            NativeOriginalSettledAncestryVerification.Reason.HISTORY_CUT_ROLLBACK ->
                LocalPhysicalDiscoveryRefusalReason.HISTORY_CUT_ROLLBACK
            NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH ->
                LocalPhysicalDiscoveryRefusalReason.HISTORY_HEAD_MISMATCH
            NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN ->
                LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN
            NativeOriginalSettledAncestryVerification.Reason.CAPACITY_OR_FORMAT_REJECTED ->
                LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT
        }

    companion object {
        fun createInitial(
            files: LocalPhysicalDiscoverySlotFiles,
            rootPin: LocalPhysicalDiscoveryRootPin,
            scope: BranchScope,
            installationId: DomainId,
            installationGenesisDigest: PayloadDigest,
            authority: AuthorityIdentity,
            foundingActorId: DomainId,
            masterCatalogue: LocalPhysicalCatalogueBinding,
            clientCatalogue: LocalPhysicalCatalogueBinding,
            watermark: LocalPhysicalDiscoveryCatalogueWatermark,
            expectedOwnerToken: Any? = null,
            liveOwnerCheck: (() -> Boolean)? = null,
            archiveStore: LocalPhysicalDiscoveryArchiveStore? = null,
        ): Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryPersistResult> {
            val pins = rootPin.readPins()
                ?: return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            if (pins.isNotEmpty()) {
                return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.DUPLICATE_OR_GAP_PIN)
            }
            val initial = LocalPhysicalDiscoveryRootV1(
                indexGeneration = 1L,
                scope = scope,
                installationId = installationId,
                installationGenesisDigest = installationGenesisDigest,
                authorityAssignmentId = authority.assignmentId,
                authorityDeviceId = authority.deviceId,
                authorityEpoch = authority.epoch,
                foundingActorId = foundingActorId,
                masterCatalogue = masterCatalogue,
                clientCatalogue = clientCatalogue,
                watermark = watermark,
                anchorObservedHead = null,
                anchorObservedStateRootDigest = null,
                activeEntries = emptyList(),
                recentSettled = emptyList(),
                totalSettledCount = 0L,
                sealedSettledGenerationWatermark = -1,
                sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
            )
            val slot = LocalPhysicalDiscoverySlot.forGeneration(initial.indexGeneration)
            val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
                masterCatalogue, clientCatalogue, slot, files.slotIdentity(slot), rootPin.pinNamespaceDigest)
            val plaintext = LocalPhysicalDiscoveryIndexCodecV1.encode(initial)
            val packed = try {
                LocalPhysicalDiscoveryIndexCodecV1.packSlot(files.cipher, aad, plaintext)
            } finally { plaintext.fill(0) }
            try {
                if (!files.writeAndForceSlot(slot, packed)) {
                    return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
                }
                if (!rootPin.pinNext(initial.indexGeneration, initial.sealedRootDigest)) {
                    return null to LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
                }
                val store = LocalPhysicalDiscoveryIndexStore(
                    files = files,
                    rootPin = rootPin,
                    archiveStore = archiveStore,
                    initialRoot = initial,
                    expectedOwnerToken = expectedOwnerToken,
                    liveOwnerCheck = liveOwnerCheck,
                    initialPendingAncestry = false,
                )
                return store to LocalPhysicalDiscoveryPersistResult.Persisted(initial)
            } finally { packed.fill(0) }
        }

        /**
         * Cold reopen & strict verification in O(1) independent of historical allocations.
         * Reads ONLY the disjoint monotonic parity root pin and the single pinned A/B slot.
         *
         * Whenever the decoded root contains any settled entry, sealed archive generation, or
         * pinned anchor head, the returned store starts in
         * [LocalPhysicalDiscoveryIndexLoad.PendingAncestryVerification] and withholds all settled
         * and archive results until [applyAncestryVerification] succeeds with an opaque
         * provider-issued [NativeOriginalSettledAncestryProof] at the exact same current owner.
         */
        fun openExisting(
            files: LocalPhysicalDiscoverySlotFiles,
            rootPin: LocalPhysicalDiscoveryRootPin,
            expectedScope: BranchScope,
            expectedInstallationId: DomainId,
            expectedGenesisDigest: PayloadDigest,
            expectedAuthority: AuthorityIdentity,
            expectedFoundingActorId: DomainId,
            expectedMaster: LocalPhysicalCatalogueBinding,
            expectedClient: LocalPhysicalCatalogueBinding,
            currentWatermark: LocalPhysicalDiscoveryCatalogueWatermark?,
            expectedOwnerToken: Any? = null,
            liveOwnerCheck: (() -> Boolean)? = null,
            archiveStore: LocalPhysicalDiscoveryArchiveStore? = null,
        ): Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryIndexLoad> {
            val pins = rootPin.readPins()
                ?: return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            if (pins.isEmpty()) {
                return null to LocalPhysicalDiscoveryIndexLoad.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_ROOT_PIN)
            }
            val sorted = pins.sortedBy { it.generation }
            if (sorted.size > 2 || (sorted.size == 2 && sorted[1].generation != sorted[0].generation + 1L)) {
                return null to LocalPhysicalDiscoveryIndexLoad.Corrupt(LocalPhysicalDiscoveryRefusalReason.DUPLICATE_OR_GAP_PIN)
            }
            val highest = sorted.last()
            val slot = LocalPhysicalDiscoverySlot.forGeneration(highest.generation)
            val raw = files.readSlot(slot)
                ?: return null to LocalPhysicalDiscoveryIndexLoad.Missing(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX)
            val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
                expectedMaster, expectedClient, slot, files.slotIdentity(slot), rootPin.pinNamespaceDigest)
            val plaintext = try {
                LocalPhysicalDiscoveryIndexCodecV1.unpackSlot(files.cipher, aad, raw)
            } catch (_: Exception) {
                return null to LocalPhysicalDiscoveryIndexLoad.Corrupt(LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT)
            } finally { raw.fill(0) }
            val decoded = try {
                LocalPhysicalDiscoveryIndexCodecV1.decode(plaintext)
            } catch (_: Exception) {
                return null to LocalPhysicalDiscoveryIndexLoad.Corrupt(LocalPhysicalDiscoveryRefusalReason.CORRUPT_FORMAT)
            } finally { plaintext.fill(0) }
            if (decoded.indexGeneration != highest.generation || decoded.sealedRootDigest != highest.sealedRootDigest) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH)
            }
            if (decoded.scope != expectedScope ||
                decoded.installationId != expectedInstallationId ||
                decoded.authorityAssignmentId != expectedAuthority.assignmentId ||
                decoded.authorityDeviceId != expectedAuthority.deviceId ||
                decoded.authorityEpoch != expectedAuthority.epoch ||
                decoded.foundingActorId != expectedFoundingActorId ||
                decoded.masterCatalogue != expectedMaster ||
                decoded.clientCatalogue != expectedClient) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.OWNER_BINDING_MISMATCH)
            }
            if (decoded.installationGenesisDigest != expectedGenesisDigest) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.HISTORY_GENESIS_MISMATCH)
            }
            // Pin must match exact current catalogue generation, tip root digest, AND tip entries
            // commitment for BOTH master and client writers; if deferred to Phase 2 preflight,
            // authority remains withheld until confirmCatalogueWatermark(watermark) succeeds.
            if (currentWatermark != null && decoded.watermark != currentWatermark) {
                return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
            }
            // Clean up superseded parity pin ONLY after the higher generation slot verified completely.
            if (sorted.size == 2) {
                val superseded = sorted[0]
                if (!rootPin.deleteSuperseded(superseded.generation, superseded.sealedRootDigest)) {
                    return null to LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
                }
            }
            val requiresAncestry = decoded.anchorObservedHead != null ||
                decoded.recentSettled.isNotEmpty() ||
                decoded.sealedGenerationCount > 0
            val store = LocalPhysicalDiscoveryIndexStore(
                files = files,
                rootPin = rootPin,
                archiveStore = archiveStore,
                initialRoot = decoded,
                expectedOwnerToken = expectedOwnerToken,
                liveOwnerCheck = liveOwnerCheck,
                initialPendingAncestry = requiresAncestry,
                initialPendingWatermark = currentWatermark == null,
            )
            val load = if (requiresAncestry) {
                LocalPhysicalDiscoveryIndexLoad.PendingAncestryVerification(
                    decoded.indexGeneration, decoded.sealedRootDigest)
            } else {
                LocalPhysicalDiscoveryIndexLoad.Loaded(decoded)
            }
            return store to load
        }
    }
}
