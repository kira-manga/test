package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest

internal class RuntimeEmployeeFoodPaymentRejectionHistoryAuthorization internal constructor(
    owner: RuntimeEmployeeAuthenticationReplay, source: RuntimeEmployeeHistoryOrigin,
    header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
    profile: RuntimeHistoricalFoodPaymentRejectionProfile, evidence: RuntimeCommandAuthorizationEvidenceV1,
    capturedPolicyDigest: PayloadDigest,
) : RuntimeEmployeeRejectionHistoryAuthorizationBase<RuntimeHistoricalFoodPaymentRejectionProfile>(
    owner, source, header, eventDigest, profile, evidence, capturedPolicyDigest,
    requireCommandSession = true,
) {
    override fun requireIssued() = owner.requireIssuedFoodPaymentRejection(this)
    override fun matchesProfile(header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        profile.matches(header, evidence)
    override fun onBeforeMarkJoined() = owner.noteFoodPaymentRejectionJoined(this)
}
