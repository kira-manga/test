package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalDomain
import com.ukkera.pos.database.NativeOriginalIntakeDisposition
import com.ukkera.pos.database.NativeOriginalIntakeInvocation
import com.ukkera.pos.database.NativeOriginalJournalProvenanceV1
import com.ukkera.pos.database.NativeOriginalRetainedLease
import com.ukkera.pos.database.PhysicalRecordingNativeCheck
import com.ukkera.pos.database.PhysicalRecordingNativeRelease
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256

/**
 * Immutable native-side snapshot captured strictly from a post-outer recheck == VERIFIED
 * ordinary cohost retail (`RETAIL_PAYMENT_V3` or `RETAIL_REFUND_V3`) KNOWN original after
 * releaseOriginal == RELEASED.
 * Used only to independently verify a subsequent one-shot opaque IMPORT_SETTLED witness;
 * grants no active clearing, deletion, vacancy or terminal financial authority.
 */
internal class ReleasedCohostOriginalSnapshot(
    val domain: NativeOriginalDomain,
    val invocation: NativeOriginalIntakeInvocation,
    val lease: NativeOriginalRetainedLease,
    val scope: BranchScope,
    val requirement: LocalPhysicalJournalRequirementV1,
    val requirementDigest: PayloadDigest,
    val certificateDigest: PayloadDigest,
    val originalBodyDigest: PayloadDigest,
    val originalSemanticDigest: PayloadDigest,
    val masterSource: NativeOriginalJournalProvenanceV1.Source,
    val clientSource: NativeOriginalJournalProvenanceV1.Source,
)

/**
 * Private actual native custody, held across the entire core P4 import. The public lease is
 * only a reference to this SAME registered object; no DTO/body/certificate creates this entry.
 * The source keeps both catalogue+journal native owners until definite outer settlement.
 */
internal class LocalNativeOriginalIntakeEntry(
    val lease: NativeOriginalRetainedLease,
    private val master: LocalPhysicalJournal,
    private val client: LocalPhysicalJournal,
    private val native: List<PhysicalSpoolLease>,
    private val denial: PhysicalJournalDenial,
    private val witnessOptIn: Boolean = false,
) {
    private var released = false
    private var cleanupUncertain = false
    private var lastRecheckVerified = false
    private var lastVerifiedKnownWithoutResolution = false
    val allocationId get() = client.receipt.binding.allocationId
    internal fun pinsJournal(journal: LocalPhysicalJournal): Boolean = master === journal || client === journal

    private fun cohostRetailWitnessDomain(): NativeOriginalDomain? = when {
        master.domain === LocalRetailPaymentJournalDomain && client.domain === LocalRetailPaymentJournalDomain ->
            NativeOriginalDomain.RETAIL_PAYMENT_V3
        master.domain === LocalRetailRefundJournalDomain && client.domain === LocalRetailRefundJournalDomain ->
            NativeOriginalDomain.RETAIL_REFUND_V3
        else -> null
    }

    fun recheck(): PhysicalRecordingNativeCheck {
        lastRecheckVerified = false
        lastVerifiedKnownWithoutResolution = false
        if (released || cleanupUncertain || denial.denied || lease.invocation.denied) return PhysicalRecordingNativeCheck.HELD
        val current = LocalPhysicalJournalDelivery.deliverLocalOriginal(client, master)
            as? LocalPhysicalDelivery.MasterRawRetained ?: return PhysicalRecordingNativeCheck.HELD
        val retained = current.retention
        val expected = lease.retained
        val verified = !denial.denied && !lease.invocation.denied && !retained.resolution &&
            retained.requirement.canonicalBytes == expected.canonicalRequirement && retained.certificate == expected.certificate &&
            retained.originalBody == expected.originalBody &&
            master.receipt.sourceCommitment == expected.sourceRows.single { it.key.id == master.receipt.binding.allocationId }.payload &&
            client.receipt.sourceCommitment == expected.sourceRows.single { it.key.id == client.receipt.binding.allocationId }.payload
        if (!verified) return PhysicalRecordingNativeCheck.HELD
        lastRecheckVerified = true
        // Explicit narrow opt-in only: default and unrelated intake performs zero extra resolution reads.
        // Reuses the already-verified retained.originalKind from deliverLocalOriginal and requires BOTH
        // resolution reads to be concrete LocalPhysicalResolutionRead.Read with resolution == null;
        // Damaged/Busy/Held can never masquerade as absent.
        if (witnessOptIn && retained.originalKind == LocalPhysicalOriginalKind.KNOWN &&
            cohostRetailWitnessDomain() != null) {
            val clientResolution = client.readResolution()
            val masterResolution = master.readResolution()
            lastVerifiedKnownWithoutResolution =
                clientResolution is LocalPhysicalResolutionRead.Read && clientResolution.resolution == null &&
                masterResolution is LocalPhysicalResolutionRead.Read && masterResolution.resolution == null
        }
        return PhysicalRecordingNativeCheck.VERIFIED
    }

    fun settle(disposition: NativeOriginalIntakeDisposition): PhysicalRecordingNativeRelease {
        if (disposition.invocation !== lease.invocation || disposition.state == NativeOriginalIntakeDisposition.State.UNCERTAIN)
            return PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN
        return release()
    }

    /** Returns an immutable native verification snapshot ONLY after confirmed release of a
     * recheck-verified cohost KNOWN retail (`RETAIL_PAYMENT_V3` or `RETAIL_REFUND_V3`) original
     * with no linked resolution. */
    fun cohostKnownSnapshotAfterRelease(): ReleasedCohostOriginalSnapshot? {
        if (!released || cleanupUncertain || denial.denied || !lastRecheckVerified || !lastVerifiedKnownWithoutResolution)
            return null
        val domain = cohostRetailWitnessDomain() ?: return null
        val m = master.receipt
        val c = client.receipt
        val requirement = m.binding.requirement
        if (requirement.command != domain.command || requirement.domainProfile != domain.domainProfile ||
            m.binding.owner.role != LocalPhysicalSpoolRole.MASTER || c.binding.owner.role != LocalPhysicalSpoolRole.CLIENT ||
            m.binding.owner.installationId != c.binding.owner.installationId ||
            m.binding.owner.deviceId != c.binding.owner.deviceId ||
            m.binding.allocationId == c.binding.allocationId ||
            m.binding.requirement.canonicalBytes != c.binding.requirement.canonicalBytes ||
            m.binding.requirement.canonicalBytes != lease.retained.canonicalRequirement) return null
        fun source(receipt: LocalPhysicalJournalReceipt, role: NativeOriginalJournalProvenanceV1.SourceRole):
            NativeOriginalJournalProvenanceV1.Source = NativeOriginalJournalProvenanceV1.Source(
            role = role,
            installationId = receipt.binding.owner.installationId,
            deviceId = receipt.binding.owner.deviceId,
            catalogueId = receipt.binding.owner.catalogueId,
            keyId = receipt.binding.owner.keyId,
            allocationId = receipt.binding.allocationId,
            nativeSlotIndex = receipt.binding.slotIndex,
            sourcePayloadDigest = retailJournalDigestV3(receipt.sourceCommitment),
            headerDigest = receipt.headerDigest,
            allocationDigest = receipt.allocationDigest,
            nativeIdentityDigest = sha256(journalNativeBytes(receipt.nativeIdentity)),
        )
        return ReleasedCohostOriginalSnapshot(
            domain = domain,
            invocation = lease.invocation,
            lease = lease,
            scope = requirement.scope,
            requirement = requirement,
            requirementDigest = retailJournalDigestV3(lease.retained.canonicalRequirement),
            certificateDigest = retailJournalDigestV3(lease.retained.certificate),
            originalBodyDigest = retailJournalDigestV3(lease.retained.originalBody),
            originalSemanticDigest = semanticDigest(requirement.scope, requirement.originalActorId, requirement.command, lease.retained.originalBody),
            masterSource = source(m, NativeOriginalJournalProvenanceV1.SourceRole.MASTER),
            clientSource = source(c, NativeOriginalJournalProvenanceV1.SourceRole.CLIENT),
        )
    }

    /** Only used by the gate before an acquisition was delivered to core; no SQL can have run. */
    fun abandonUndelivered(): PhysicalRecordingNativeRelease { lease.invocation.deny(); return release() }

    private fun release(): PhysicalRecordingNativeRelease {
        if (cleanupUncertain) return PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN
        if (!released) {
            if (!releasePhysicalSpoolLeases(native)) { cleanupUncertain = true; return PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN }
            released = true
        }
        // Never unlink/reclaim, clear raw evidence, free accounting resources or close owners.
        return PhysicalRecordingNativeRelease.RELEASED
    }
}
