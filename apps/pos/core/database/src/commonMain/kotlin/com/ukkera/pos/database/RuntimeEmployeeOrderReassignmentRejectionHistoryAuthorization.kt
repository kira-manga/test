package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest

internal class RuntimeEmployeeOrderReassignmentRejectionHistoryAuthorization internal constructor(
    owner: RuntimeEmployeeAuthenticationReplay, source: RuntimeEmployeeHistoryOrigin,
    header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
    profile: RuntimeHistoricalOrderReassignmentRejectionProfile, evidence: RuntimeCommandAuthorizationEvidenceV1,
    capturedPolicyDigest: PayloadDigest,
) : RuntimeEmployeeRejectionHistoryAuthorizationBase<RuntimeHistoricalOrderReassignmentRejectionProfile>(
    owner, source, header, eventDigest, profile, evidence, capturedPolicyDigest,
) {
    override fun requireIssued() = owner.requireIssuedOrderReassignmentRejection(this)
    override fun matchesProfile(header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        profile.matches(header, evidence)
}
