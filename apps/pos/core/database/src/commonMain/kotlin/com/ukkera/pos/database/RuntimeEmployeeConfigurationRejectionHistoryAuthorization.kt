package com.ukkera.pos.database

import com.ukkera.pos.security.NativeDeviceAdmissionHistorySource
import com.ukkera.pos.security.PayloadDigest

internal class RuntimeEmployeeConfigurationRejectionHistoryAuthorization internal constructor(
    owner: RuntimeEmployeeAuthenticationReplay, source: RuntimeEmployeeHistoryOrigin,
    header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
    profile: RuntimeHistoricalConfigurationRejectionSelector, evidence: RuntimeCommandAuthorizationEvidenceV1,
    capturedPolicyDigest: PayloadDigest,
    additionalDeviceOrigin: NativeDeviceAdmissionHistorySource?,
    capturedAdmissionDigest: PayloadDigest,
) : RuntimeEmployeeRejectionHistoryAuthorizationBase<RuntimeHistoricalConfigurationRejectionSelector>(
    owner, source, header, eventDigest, profile, evidence, capturedPolicyDigest,
    requireCommandSession = true, additionalDeviceOrigin = additionalDeviceOrigin,
    capturedAdmissionDigest = capturedAdmissionDigest,
) {
    override fun requireIssued() = owner.requireIssuedConfigurationRejection(this)
    override fun matchesProfile(header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        profile.matches(header, evidence)
    override fun matchesAdditionalDeviceCandidate(header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean =
        profile.matchesAdditionalDeviceCandidate(header, evidence)
}
