package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest

internal class RuntimeEmployeeReturnStockDispositionRejectionHistoryAuthorization internal constructor(
    owner: RuntimeEmployeeAuthenticationReplay, source: RuntimeEmployeeHistoryOrigin,
    header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
    profile: RuntimeHistoricalReturnStockDispositionRejectionProfile, evidence: RuntimeCommandAuthorizationEvidenceV1,
    capturedPolicyDigest: PayloadDigest,
) : RuntimeEmployeeRejectionHistoryAuthorizationBase<RuntimeHistoricalReturnStockDispositionRejectionProfile>(
    owner, source, header, eventDigest, profile, evidence, capturedPolicyDigest,
) {
    override fun requireIssued() = owner.requireIssuedReturnStockDispositionRejection(this)
    override fun matchesProfile(header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        profile.matches(header, evidence)
}
