package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest

internal class RuntimeEmployeeCapturedInvoiceMatchRejectionHistoryAuthorization internal constructor(
    owner: RuntimeEmployeeAuthenticationReplay, source: RuntimeEmployeeHistoryOrigin,
    header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
    profile: RuntimeHistoricalCapturedInvoiceMatchRejectionProfile, evidence: RuntimeCommandAuthorizationEvidenceV1,
    capturedPolicyDigest: PayloadDigest,
) : RuntimeEmployeeRejectionHistoryAuthorizationBase<RuntimeHistoricalCapturedInvoiceMatchRejectionProfile>(
    owner, source, header, eventDigest, profile, evidence, capturedPolicyDigest,
) {
    override fun requireIssued() = owner.requireIssuedCapturedInvoiceMatchRejection(this)
    override fun matchesProfile(header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        profile.matches(header, evidence)
}
