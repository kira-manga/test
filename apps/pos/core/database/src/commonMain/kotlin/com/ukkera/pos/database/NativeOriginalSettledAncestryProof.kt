package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

/**
 * Bounded query submitted to the live native history owner on cold reopen to prove that a
 * persisted shadow discovery root's anchor head/state-root and settled original records are
 * authentic ancestors in the current settled checkpoint state tree.
 *
 * Pure input data; carrying this query confers no authority. Caps input cardinality BEFORE
 * copying or hashing so oversized caller lists cannot trigger unbounded allocation.
 */
public class NativeOriginalSettledAncestryQuery(
    public val scope: BranchScope,
    public val installationId: DomainId,
    public val installationGenesisDigest: PayloadDigest,
    public val authorityAssignmentId: DomainId,
    public val authorityDeviceId: DomainId,
    public val authorityEpoch: Revision,
    public val foundingActorId: DomainId,
    public val anchorObservedHead: NativeHistoryRecordedHeadV2,
    public val anchorObservedStateRootDigest: PayloadDigest,
    settledIdentities: List<NativeOriginalStableSettlementIdentity>,
) {
    private val settledList: List<NativeOriginalStableSettlementIdentity>
    public val settledIdentities: List<NativeOriginalStableSettlementIdentity> get() = settledList.toList()
    public val identitiesDigest: PayloadDigest

    init {
        // Cap input cardinality BEFORE copying, sorting, or hashing.
        require(settledIdentities.size <= MAX_IDENTITIES)
        val copied = settledIdentities.toList()
        require(anchorObservedHead.installationGenesisDigest == installationGenesisDigest &&
            anchorObservedHead.commandEpoch == authorityEpoch.value)
        val clients = mutableSetOf<DomainId>()
        val recordings = mutableSetOf<OperationId>()
        for (id in copied) {
            require(id.scope == scope &&
                id.installationId == installationId &&
                id.installationGenesisDigest == installationGenesisDigest &&
                id.authorityAssignmentId == authorityAssignmentId &&
                id.authorityDeviceId == authorityDeviceId &&
                id.authorityEpoch == authorityEpoch &&
                id.foundingActorId == foundingActorId &&
                id.settledEventSequence in 1L..anchorObservedHead.historySequence &&
                id.retainedCommandSequence.value in 1L..anchorObservedHead.commandSequence)
            require(clients.add(id.clientSource.allocationId) && recordings.add(id.recordingOperationId))
        }
        settledList = copied
        identitiesDigest = settledIdentitiesDigest(copied)
    }

    override public fun toString(): String = "NativeOriginalSettledAncestryQueryV1([REDACTED])"

    public companion object {
        public const val MAX_IDENTITIES: Int = 128

        public fun settledIdentitiesDigest(identities: List<NativeOriginalStableSettlementIdentity>): PayloadDigest {
            // Cap input cardinality BEFORE sorting or allocating digest buffers.
            require(identities.size <= MAX_IDENTITIES)
            val ordered = identities.sortedBy { it.clientSource.allocationId.value }
            val parts = ArrayList<ByteArray>(ordered.size + 1)
            parts += "ukkera.native-original.settled-ancestry-set/v1".encodeToByteArray()
            for (id in ordered) parts += id.stableIdentityDigest.value.encodeToByteArray()
            val total = 4 + parts.sumOf { 4 + it.size }
            val out = ByteArray(total)
            putInt(out, 0, parts.size)
            var offset = 4
            for (part in parts) {
                putInt(out, offset, part.size)
                part.copyInto(out, offset + 4)
                offset += 4 + part.size
            }
            return try { sha256(out) } finally { out.fill(0) }
        }

        private fun putInt(target: ByteArray, offset: Int, value: Int) {
            target[offset] = (value ushr 24).toByte()
            target[offset + 1] = (value ushr 16).toByte()
            target[offset + 2] = (value ushr 8).toByte()
            target[offset + 3] = value.toByte()
        }
    }
}

/**
 * Opaque, provider-issued proof minted strictly inside `core/database` by the live
 * [RoomRuntimeHistoryOwner] / [AndroidSelfOwnedMasterService] after verifying:
 * 1. Exact current settled native head, anchor record digest, and checkpoint state root on the
 *    exact same live owner lifetime;
 * 2. Cryptographic ancestry of [verifiedAnchorHead] and [verifiedAnchorStateRootDigest] via the
 *    rooted `HISTORY_EVENT` key (`eventKey`) and authenticated checkpoint event header;
 * 3. For every settled original identity: rooted `RETAINED_ORIGINAL`, `JOURNAL_OPERATION`, and
 *    `HISTORY_EVENT` point proofs, authenticated selected-event native-original capsule (`intent`,
 *    `RuntimeNativeOriginalImportEvidenceV1`, requirement, certificate, full master/client source
 *    provenance), committed `operation_result` + `journal_envelope` decoding via
 *    `decodeRetainedCommand`, KNOWN physical projection via the registered domain interpreter, and
 *    independent reconstruction of every immutable field of [NativeOriginalStableSettlementIdentity].
 *
 * Strictly `internal constructor`: no caller-supplied Boolean or head DTO can forge this proof.
 * Holding this proof confers no discovery omission, clearing, deletion, or financial authority.
 */
public class NativeOriginalSettledAncestryProof internal constructor(
    private val ownerToken: Any,
    private val isCurrentOwner: () -> Boolean,
    public val serviceIncarnationId: DomainId,
    public val nativeLifetimeId: DomainId,
    public val originalRecordDigest: PayloadDigest,
    public val scope: BranchScope,
    public val installationId: DomainId,
    public val installationGenesisDigest: PayloadDigest,
    public val authorityAssignmentId: DomainId,
    public val authorityDeviceId: DomainId,
    public val authorityEpoch: Revision,
    public val foundingActorId: DomainId,
    public val liveSettledHead: NativeHistoryRecordedHeadV2,
    public val liveStateRootDigest: PayloadDigest,
    public val verifiedAnchorHead: NativeHistoryRecordedHeadV2,
    public val verifiedAnchorStateRootDigest: PayloadDigest,
    verifiedIdentityDigests: List<PayloadDigest>,
    public val verifiedIdentitiesDigest: PayloadDigest,
) {
    private val digestsList: List<PayloadDigest> = verifiedIdentityDigests.toList()
    public val verifiedIdentityDigests: List<PayloadDigest> get() = digestsList.toList()

    /** Exact same current live owner object identity and live operational check. */
    public fun belongsToCurrentOwner(expectedOwner: Any): Boolean =
        ownerToken === expectedOwner && isCurrentOwner()

    override public fun toString(): String = "NativeOriginalSettledAncestryProofV1([REDACTED])"
}

/** Explicit sealed outcome of live native settled-ancestry/event verification. */
public sealed interface NativeOriginalSettledAncestryVerification {
    public enum class Reason {
        OWNER_UNAVAILABLE,
        GENESIS_OR_OWNER_MISMATCH,
        HISTORY_CUT_ROLLBACK,
        ANCHOR_HEAD_OR_ROOT_MISMATCH,
        SETTLED_ORIGINAL_UNPROVEN,
        CAPACITY_OR_FORMAT_REJECTED,
    }

    public class Verified internal constructor(
        public val proof: NativeOriginalSettledAncestryProof,
    ) : NativeOriginalSettledAncestryVerification

    public class Refused internal constructor(
        public val reason: Reason,
    ) : NativeOriginalSettledAncestryVerification
}
