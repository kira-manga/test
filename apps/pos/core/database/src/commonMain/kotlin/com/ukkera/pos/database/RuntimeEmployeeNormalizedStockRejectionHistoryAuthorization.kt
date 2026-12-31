package com.ukkera.pos.database

import com.ukkera.pos.security.NativeDeviceAdmissionHistorySource
import com.ukkera.pos.security.PayloadDigest

internal class RuntimeEmployeeNormalizedStockRejectionHistoryAuthorization internal constructor(
    owner: RuntimeEmployeeAuthenticationReplay, source: RuntimeEmployeeHistoryOrigin,
    header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
    profile: RuntimeHistoricalNormalizedStockRejectionProfile, evidence: RuntimeCommandAuthorizationEvidenceV1,
    capturedPolicyDigest: PayloadDigest,
    additionalDeviceOrigin: NativeDeviceAdmissionHistorySource?,
    capturedAdmissionDigest: PayloadDigest,
) : RuntimeEmployeeRejectionHistoryAuthorizationBase<RuntimeHistoricalNormalizedStockRejectionProfile>(
    owner, source, header, eventDigest, profile, evidence, capturedPolicyDigest,
    requireCommandSession = true, additionalDeviceOrigin = additionalDeviceOrigin,
    capturedAdmissionDigest = capturedAdmissionDigest,
) {
    override fun requireIssued() = owner.requireIssuedNormalizedStockRejection(this)
    override fun matchesProfile(header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        profile.matches(header, evidence)
}
