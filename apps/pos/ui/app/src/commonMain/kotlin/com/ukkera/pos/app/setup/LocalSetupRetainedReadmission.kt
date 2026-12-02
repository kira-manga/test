package com.ukkera.pos.app.setup

import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.types.DomainId

/** Progress only. Imported approval cannot revive a revoked session or old connection. */
public enum class LocalSetupRetainedReadmissionStage {
    AWAITING_CHALLENGE, CHALLENGE_REVIEW, RESPONSE_UNRESOLVED, POSSESSION_READY,
    MASTER_REVIEW, APPROVAL_UNRESOLVED, VERIFIED, RECOVERY_REQUIRED,
}

public data class LocalSetupRetainedReadmissionView(
    public val reviewId: DomainId,
    public val journalOriginalActionId: DomainId,
    public val deviceId: DomainId,
    public val stage: LocalSetupRetainedReadmissionStage,
    public val rootFingerprint: String,
    public val challenge: LocalDevicePairingChallenge? = null,
    public val responseAttempted: Boolean = false,
    public val approvalAttempted: Boolean = false,
    public val document: LocalSetupPairingDocumentView? = null,
) {
    override fun toString(): String = "LocalSetupRetainedReadmissionView([REDACTED])"
}
