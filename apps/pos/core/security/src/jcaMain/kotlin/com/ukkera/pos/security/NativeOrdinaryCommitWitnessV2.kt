package com.ukkera.pos.security

/**
 * Same-transaction evidence that the native writer reached real SQLite submission.
 * The tag is prepared before final authorization. Only the concrete Room driver can
 * insert it, after the exact attached frame finalized and immediately before COMMIT.
 * Recovery must still verify the pending child and the original database after close.
 */
internal class NativeOrdinaryCommitWitnessV2 private constructor(
    val sequence: Long,
    val bytes: ByteArray,
) {
    fun clear() = bytes.fill(0)

    companion object {
        private const val NONCE_BYTES = 12
        private const val VALUE_BYTES = 65
        private const val TAG_BYTES = 16
        internal const val WIRE_BYTES = NativeHistoryPhysicalReadProfileV2.ORDINARY_COMMIT_WITNESS_BYTES
        private const val FINALIZED_MARKER: Byte = 1
        private const val DOMAIN = "ukkera.runtime-history/ordinary-sql-commit-witness/v2"

        fun prepare(original: OriginalNativeHistorySnapshot, evidence: NativeOrdinaryCommitEvidenceV2,
            material: SelfOwnedOriginalDataKeys): NativeOrdinaryCommitWitnessV2 {
            val pending = checkNotNull(original.record.pending)
            check(pending.ordinarySubmission != NativeOrdinaryRoomSubmission.RESERVED)
            val aad = associatedData(original, evidence.headerDigest)
            val marker = byteArrayOf(FINALIZED_MARKER) + evidence.bodySeal.value.encodeToByteArray()
            try {
                val sealed = material.sealStorage(aad, marker, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
                try {
                    check(sealed.nonce.size == NONCE_BYTES && sealed.ciphertext.size == VALUE_BYTES + TAG_BYTES)
                    material.requireStorageKey()
                    return NativeOrdinaryCommitWitnessV2(pending.child.historySequence, sealed.nonce + sealed.ciphertext)
                } finally {
                    sealed.clear()
                }
            } finally {
                aad.fill(0)
                marker.fill(0)
            }
        }

        fun requireAuthentic(original: OriginalNativeHistorySnapshot, sequence: Long,
            headerDigest: PayloadDigest, bytes: ByteArray, material: SelfOwnedOriginalDataKeys): PayloadDigest {
            val pending = checkNotNull(original.record.pending)
            check(pending.ordinarySubmission != NativeOrdinaryRoomSubmission.RESERVED)
            check(sequence == pending.child.historySequence && bytes.size == WIRE_BYTES)
            val aad = associatedData(original, headerDigest)
            val nonce = bytes.copyOfRange(0, NONCE_BYTES)
            val ciphertext = bytes.copyOfRange(NONCE_BYTES, WIRE_BYTES)
            try {
                val marker = material.openStorage(aad, nonce, ciphertext)
                try {
                    check(marker.size == VALUE_BYTES && marker[0] == FINALIZED_MARKER)
                    material.requireStorageKey()
                    return PayloadDigest(marker.decodeToString(1, VALUE_BYTES, throwOnInvalidSequence = true))
                } finally {
                    marker.fill(0)
                }
            } finally {
                aad.fill(0)
                nonce.fill(0)
                ciphertext.fill(0)
            }
        }

        private fun associatedData(original: OriginalNativeHistorySnapshot, headerDigest: PayloadDigest): ByteArray =
            // recordDigest authenticates the exact canonical pending record, including
            // the file/installation, previous head, child digest, intent and denial generation.
            "$DOMAIN/${original.recordDigest.value}/${headerDigest.value}".encodeToByteArray()
    }
}

internal fun NativeHistoryAnchorRecordV2.isOrdinaryCommitWitnessCut(): Boolean {
    val predecessor = parent ?: return false
    val candidate = pending ?: return false
    val intent = candidate.originalIntent
    val proposed = candidate.child
    return firstChild != null && receipt != null && issuerAcknowledgement != null &&
        nativeDatabase != null && attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
        retiredAttempts.all { it.issuerRetirementDigest != null } && roleIntent?.role == NativeHistoryDesiredRoleV2.RUN &&
        intent.purposeTag == 2 && intent.originalOperationId == intent.originalRequestId &&
        intent.originalActorId == allocation.coordinates.firstActorId &&
        candidate.finalDeadline == null && candidate.protectedFinal == null && candidate.businessPublications == null &&
        proposed.historySequence == predecessor.historySequence + 1 &&
        proposed.commandEpoch == predecessor.commandEpoch && proposed.commandSequence == predecessor.commandSequence + 1 &&
        proposed.installationGenesisDigest == predecessor.installationGenesisDigest &&
        proposed.roleCommitment == predecessor.roleCommitment && proposed.recoveryCommitment == predecessor.recoveryCommitment
}
