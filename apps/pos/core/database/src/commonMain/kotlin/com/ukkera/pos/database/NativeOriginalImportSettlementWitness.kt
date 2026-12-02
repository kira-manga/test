package com.ukkera.pos.database

import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

/**
 * Closed non-authoritative classification of a retained physical original body.
 * Only KNOWN originals are eligible for an import-settlement witness; UNKNOWN originals
 * retain unresolved physical evidence for separately authorized resolution.
 */
public enum class NativeOriginalEvidenceKind { KNOWN, UNKNOWN }

/**
 * Explicit settlement boundary represented by [NativeOriginalImportSettlementWitness].
 * IMPORT_SETTLED proves only that the exact raw physical original is durably committed in
 * authenticated native history; it is strictly distinct from terminal financial Apply/Finalize
 * and grants no active clearing, deletion or vacancy authority.
 */
public enum class NativeOriginalSettlementStage { IMPORT_SETTLED }

/** Which durable native post-outer path authenticated the retained original. */
public enum class NativeOriginalSettlementPath { FRESH_IMPORT, SAME_CUT_ALREADY_PRESENT }

/**
 * Immutable, persistence-safe identity of one settled ordinary founding cohost retail
 * (`RETAIL_PAYMENT_V3` or `RETAIL_REFUND_V3`) KNOWN original and its settled native history event.
 *
 * Deliberately excludes transient in-process handles (store/service incarnation, invocation/lease
 * IDs), settlement path, and the later observed parent cut/root, so [stableIdentityDigest] is
 * bit-for-bit identical between fresh import and any subsequent same-cut ALREADY_PRESENT replay.
 */
public data class NativeOriginalStableSettlementIdentity(
    public val domain: NativeOriginalDomain,
    public val scope: BranchScope,
    public val installationId: DomainId,
    public val installationGenesisDigest: PayloadDigest,
    public val authorityAssignmentId: DomainId,
    public val authorityDeviceId: DomainId,
    public val authorityEpoch: Revision,
    public val foundingActorId: DomainId,
    public val intentOperationId: OperationId,
    public val recordingOperationId: OperationId,
    public val originalSemanticDigest: PayloadDigest,
    public val originalBodyDigest: PayloadDigest,
    public val certificateDigest: PayloadDigest,
    public val requirementDigest: PayloadDigest,
    public val masterSource: NativeOriginalJournalProvenanceV1.Source,
    public val clientSource: NativeOriginalJournalProvenanceV1.Source,
    public val originalRuntimeParent: NativeOriginalJournalProvenanceV1.RuntimeParent,
    public val settledEventSequence: Long,
    public val settledEventDigest: PayloadDigest,
    public val retainedJournalHash: PayloadDigest,
    public val retainedCommandSequence: JournalSequence,
) {
    init {
        require(supportsDomain(domain))
        require(masterSource.role == NativeOriginalJournalProvenanceV1.SourceRole.MASTER &&
            clientSource.role == NativeOriginalJournalProvenanceV1.SourceRole.CLIENT &&
            masterSource.allocationId != clientSource.allocationId)
        require(masterSource.installationId == installationId && clientSource.installationId == installationId &&
            masterSource.deviceId == authorityDeviceId && clientSource.deviceId == authorityDeviceId)
        require(settledEventSequence > 0L && retainedCommandSequence.value > 0L &&
            originalRuntimeParent.sequence.value < settledEventSequence)
    }

    /** Canonical commitment over immutable original/provenance/event identity only. */
    public val stableIdentityDigest: PayloadDigest = sha256(frame(listOf(
        "ukkera.native-original.stable-settlement-identity/v1",
        NativeOriginalSettlementStage.IMPORT_SETTLED.name,
        domain.name,
        domain.command.name,
        domain.command.version.toString(),
        domain.domainProfile,
        scope.storageKey(),
        installationId.value,
        installationGenesisDigest.value,
        authorityAssignmentId.value,
        authorityDeviceId.value,
        authorityEpoch.value.toString(),
        foundingActorId.value,
        intentOperationId.value,
        recordingOperationId.value,
        originalSemanticDigest.value,
        originalBodyDigest.value,
        certificateDigest.value,
        requirementDigest.value,
        masterSource.installationId.value,
        masterSource.deviceId.value,
        masterSource.catalogueId.value,
        masterSource.keyId.value,
        masterSource.allocationId.value,
        masterSource.nativeSlotIndex.toString(),
        masterSource.sourcePayloadDigest.value,
        masterSource.headerDigest.value,
        masterSource.allocationDigest.value,
        masterSource.nativeIdentityDigest.value,
        clientSource.installationId.value,
        clientSource.deviceId.value,
        clientSource.catalogueId.value,
        clientSource.keyId.value,
        clientSource.allocationId.value,
        clientSource.nativeSlotIndex.toString(),
        clientSource.sourcePayloadDigest.value,
        clientSource.headerDigest.value,
        clientSource.allocationDigest.value,
        clientSource.nativeIdentityDigest.value,
        originalRuntimeParent.sequence.value.toString(),
        originalRuntimeParent.frameHash.value,
        settledEventSequence.toString(),
        settledEventDigest.value,
        retainedJournalHash.value,
        retainedCommandSequence.value.toString(),
    ).map(String::encodeToByteArray)))

    override public fun toString(): String = "NativeOriginalStableSettlementIdentityV1([REDACTED])"

    public companion object {
        public fun supportsDomain(domain: NativeOriginalDomain): Boolean =
            domain == NativeOriginalDomain.RETAIL_PAYMENT_V3 ||
                domain == NativeOriginalDomain.RETAIL_REFUND_V3
    }
}

/**
 * Opaque, immutable, kernel-minted witness proving durable native post-outer settlement of one
 * exact ordinary founding cohost retail (`RETAIL_PAYMENT_V3` or `RETAIL_REFUND_V3`) KNOWN original
 * (fresh commit or root-authenticated zero-write committed ALREADY_PRESENT retry).
 *
 * Construction is strictly internal to core after actual outer Room+native settlement. Core delivers
 * it to the genuine registered intake source ONLY after post-outer native recheck == VERIFIED and
 * releaseOriginal == RELEASED when [NativeOriginalIntakeSource.retailImportSettlementWitnessOptIn] is
 * enabled. Possession proves IMPORT_SETTLED only, never terminal finance or physical clearing/deletion.
 */
public class NativeOriginalImportSettlementWitness internal constructor(
    private val ownerSource: NativeOriginalIntakeSource,
    private val invocation: NativeOriginalIntakeInvocation,
    private val lease: NativeOriginalRetainedLease,
    public val stage: NativeOriginalSettlementStage,
    public val path: NativeOriginalSettlementPath,
    public val stableIdentity: NativeOriginalStableSettlementIdentity,
    public val provenance: NativeOriginalJournalProvenanceV1,
    /** Current durable native head at which this witness was observed (anti-rollback anchor). */
    public val observedCutHead: NativeHistoryRecordedHeadV2,
    /** Authenticated state-tree root digest at [observedCutHead] (current-root anchor). */
    public val observedCutStateRootDigest: PayloadDigest,
    public val storeIncarnationId: DomainId,
    public val serviceIncarnationId: DomainId,
    public val invocationId: DomainId,
    public val leaseId: DomainId,
) {
    init {
        require(stage == NativeOriginalSettlementStage.IMPORT_SETTLED)
        require(lease.invocation === invocation && invocation.source === ownerSource)
        require(invocation.scope == stableIdentity.scope &&
            invocation.storeIncarnationId == storeIncarnationId &&
            invocation.serviceIncarnationId == serviceIncarnationId &&
            invocation.invocationId == invocationId &&
            lease.leaseId == leaseId &&
            invocation.locator.clientAllocationId == stableIdentity.clientSource.allocationId)
        require(provenance.scope == stableIdentity.scope &&
            provenance.historicalStart.originalActorId == stableIdentity.foundingActorId &&
            provenance.historicalStart.intentOperationId == stableIdentity.intentOperationId &&
            provenance.historicalStart.command == stableIdentity.domain.command &&
            provenance.historicalStart.masterDeviceId == stableIdentity.authorityDeviceId &&
            provenance.nativeOriginal.domainProfile == stableIdentity.domain.domainProfile &&
            provenance.nativeOriginal.recordingOperationId == stableIdentity.recordingOperationId &&
            provenance.nativeOriginal.requirementDigest == stableIdentity.requirementDigest &&
            provenance.nativeOriginal.certificateDigest == stableIdentity.certificateDigest &&
            provenance.nativeOriginal.originalBodyDigest == stableIdentity.originalBodyDigest &&
            provenance.nativeOriginal.originalSemanticDigest == stableIdentity.originalSemanticDigest &&
            provenance.nativeOriginal.masterSource == stableIdentity.masterSource &&
            provenance.nativeOriginal.clientSource == stableIdentity.clientSource &&
            provenance.currentWriter.installationId == stableIdentity.installationId &&
            provenance.currentWriter.masterDeviceId == stableIdentity.authorityDeviceId &&
            provenance.currentWriter.assignmentId == stableIdentity.authorityAssignmentId &&
            provenance.currentWriter.epoch == stableIdentity.authorityEpoch &&
            provenance.runtimeParent == stableIdentity.originalRuntimeParent)
        require(observedCutHead.installationGenesisDigest == stableIdentity.installationGenesisDigest &&
            observedCutHead.commandEpoch == stableIdentity.authorityEpoch.value &&
            stableIdentity.settledEventSequence in 1L..observedCutHead.historySequence &&
            stableIdentity.retainedCommandSequence.value in 1L..observedCutHead.commandSequence)
        if (path == NativeOriginalSettlementPath.FRESH_IMPORT) {
            require(stableIdentity.settledEventSequence == observedCutHead.historySequence &&
                stableIdentity.settledEventDigest == observedCutHead.historyDigest &&
                stableIdentity.retainedJournalHash == observedCutHead.commandDigest &&
                stableIdentity.retainedCommandSequence.value == observedCutHead.commandSequence &&
                provenance.currentWriter.storeIncarnationId == storeIncarnationId &&
                provenance.currentWriter.serviceIncarnationId == serviceIncarnationId &&
                provenance.currentWriter.invocationId == invocationId)
        }
    }

    /** Exact registered intake source association, never a structural copy. */
    public fun belongsTo(source: NativeOriginalIntakeSource): Boolean = ownerSource === source

    /** Exact intake invocation/lease association for one-shot post-release handoff verification. */
    public fun matchesInvocation(
        invocation: NativeOriginalIntakeInvocation,
        lease: NativeOriginalRetainedLease,
    ): Boolean = this.invocation === invocation && this.lease === lease

    override public fun toString(): String = "NativeOriginalImportSettlementWitnessV1([REDACTED])"
}

/**
 * Strictly in-frame candidate staged during native-original intake BEFORE outer Room/native
 * settlement. Never exposed outside core and discarded unless post-outer settlement succeeds.
 */
internal sealed interface NativeOriginalSettlementCandidate {
    val projection: NativeOriginalProjection
    val provenance: NativeOriginalJournalProvenanceV1
    val originalBodyDigest: PayloadDigest
    val certificateDigest: PayloadDigest
    val requirementDigest: PayloadDigest
    val originalSemanticDigest: PayloadDigest
    val foundingActorId: DomainId
    val authority: AuthorityIdentity

    class FreshImport(
        override val projection: NativeOriginalProjection,
        override val provenance: NativeOriginalJournalProvenanceV1,
        override val originalBodyDigest: PayloadDigest,
        override val certificateDigest: PayloadDigest,
        override val requirementDigest: PayloadDigest,
        override val originalSemanticDigest: PayloadDigest,
        override val foundingActorId: DomainId,
        override val authority: AuthorityIdentity,
    ) : NativeOriginalSettlementCandidate

    class SameCutAlreadyPresent(
        override val projection: NativeOriginalProjection,
        override val provenance: NativeOriginalJournalProvenanceV1,
        override val originalBodyDigest: PayloadDigest,
        override val certificateDigest: PayloadDigest,
        override val requirementDigest: PayloadDigest,
        override val originalSemanticDigest: PayloadDigest,
        override val foundingActorId: DomainId,
        override val authority: AuthorityIdentity,
        val retainedEventSequence: Long,
        val retainedEventDigest: PayloadDigest,
        val retainedJournalHash: PayloadDigest,
        val retainedCommandSequence: JournalSequence,
        val parentCutHead: NativeHistoryRecordedHeadV2,
        val parentStateRootDigest: PayloadDigest,
    ) : NativeOriginalSettlementCandidate
}
