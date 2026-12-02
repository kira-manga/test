package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupRetainedReadmissionStage
import com.ukkera.pos.app.setup.LocalSetupRetainedReadmissionView
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentView
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId

/** Presentation correlation only. Native originals, fresh possession and the Master remain
 * authoritative. The credential/journal original is never changed to a later approval. */
internal class LocalSetupRetainedReadmissionOriginal(val identity: LocalDevicePairingSdkIdentityV2,
    val journalOriginal: LocalDevicePairingApprovedMaster) {
    var challenge: LocalDevicePairingChallenge? = null
        private set
    var possession: LocalDevicePairingPossession? = null
        private set
    var transfer: LocalDevicePairingMasterTransfer? = null
        private set
    var verified: LocalDevicePairingApprovedMaster? = null
        private set
    var responseAttempted = false
    var approvalAttempted = false
    var document: LocalSetupPairingDocumentView? = null
    var recoveryRequired = false

    init {
        require(sameFreshIdentity(identity, journalOriginal.targetSdkIdentity) &&
            identity.target.admission.deviceId == journalOriginal.targetDeviceId)
    }

    fun retainChallenge(next: LocalDevicePairingChallenge) {
        requireFreshChallengeIdentity(next, identity)
        val input = checkNotNull(next.requested.readmission)
        require(input.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL &&
            input.retiredAdmission.deviceId == journalOriginal.targetDeviceId &&
            input.masterSdkOriginal.descriptorDigest == journalOriginal.masterSdkOriginal.descriptorDigest)
        val before = challenge
        if (before != null && !sameFreshChallenge(before, next)) {
            val completed = checkNotNull(verified)
            require(input.previousOriginal.originalActionId == completed.originalPairingActionId)
            possession = null; transfer = null; verified = null
            responseAttempted = false; approvalAttempted = false
        }
        challenge = next
    }

    fun retainPossession(next: LocalDevicePairingPossession) {
        requireFreshPossession(checkNotNull(challenge), next)
        possession?.let { require(sameFreshPossession(it, next)) }
        possession = next; responseAttempted = true; recoveryRequired = false
    }

    fun retainTransfer(next: LocalDevicePairingMasterTransfer) {
        require(possession != null)
        retainChallenge(next.originalChallenge)
        require(next.originalActionId == possession?.originalActionId)
        transfer?.let { require(it.transferDigest == next.transferDigest) }
        transfer = next
    }

    fun retainVerified(next: LocalDevicePairingApprovedMaster) {
        val c = checkNotNull(challenge); val p = checkNotNull(possession)
        require(next.originalPairingActionId == c.originalActionId && next.challengeDigest == c.challengeDigest &&
            sameFreshIdentity(identity, next.targetSdkIdentity) &&
            next.masterSdkOriginal.descriptorDigest == journalOriginal.masterSdkOriginal.descriptorDigest &&
            next.possessionDigest.value == freshPossessionDigest(p))
        verified?.let { require(it.approvalCertificateDigest == next.approvalCertificateDigest) }
        verified = next; approvalAttempted = true; recoveryRequired = false
    }

    fun projection(): LocalSetupRetainedReadmissionView = LocalSetupRetainedReadmissionView(
        reviewId = DomainId.random(), journalOriginalActionId = journalOriginal.originalPairingActionId,
        deviceId = identity.target.admission.deviceId,
        stage = when {
            recoveryRequired -> LocalSetupRetainedReadmissionStage.RECOVERY_REQUIRED
            verified != null -> LocalSetupRetainedReadmissionStage.VERIFIED
            approvalAttempted -> LocalSetupRetainedReadmissionStage.APPROVAL_UNRESOLVED
            transfer != null -> LocalSetupRetainedReadmissionStage.MASTER_REVIEW
            possession != null -> LocalSetupRetainedReadmissionStage.POSSESSION_READY
            responseAttempted -> LocalSetupRetainedReadmissionStage.RESPONSE_UNRESOLVED
            challenge != null -> LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW
            else -> LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE
        }, challenge = challenge, responseAttempted = responseAttempted, approvalAttempted = approvalAttempted,
        rootFingerprint = journalOriginal.rootFingerprint, document = document)
}
