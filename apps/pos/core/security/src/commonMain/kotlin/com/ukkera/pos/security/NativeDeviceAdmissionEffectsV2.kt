package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Closed typed sum of two separately encoded effect profiles. Old evidence and
 * old decoders keep their exact byte domains and validation. No unknown/default arm. */
public sealed interface NativeDeviceAdmissionEffectProof {
    public val request: LocalProvisioningRequest
    public val definitionDigest: PayloadDigest
    public val authorityDigest: PayloadDigest
    public val nativeBindingDigest: PayloadDigest
    public val eventAt: MonotonicMoment
    public val protectedPreflight: LocalAuthenticationObservation
    public val admissionDigests: List<Pair<DomainId, PayloadDigest>>
    public val accountDigests: List<Pair<DomainId, PayloadDigest>>
    public val images: List<NativeDeviceAdmissionEffectImage>
    public fun copyWireBytes(): ByteArray
}

public sealed interface NativeDeviceAdmissionEffectImage {
    public val table: ProtectedLocalTable
    public val recordId: DomainId
    public val dimension: String
    public val revision: Revision
    public val mutation: LocalDeviceReadmissionMutationV1
    /** Plaintext BEFORE commitment, distinct from the native encrypted-row digest. */
    public val beforeDigest: PayloadDigest?
    public val plaintextDigest: PayloadDigest
}

internal fun decodeNativeDeviceAdmissionEffectProof(bytes: ByteArray): NativeDeviceAdmissionEffectProof {
    val reader = SelfOwnedWireReaderV1(bytes)
    require(reader.string(128) == SelfOwnedInstallationProfileV1.ID)
    return when (reader.string(128)) {
        "original-device-admission-effects/v1" -> LocalDeviceAdmissionEffectEvidence.decode(bytes)
        "explicit-source-bound-revoked-device-readmission-effects/v1" -> LocalDeviceReadmissionEffectEvidenceV1.decode(bytes)
        else -> throw IllegalArgumentException("Unknown native device admission effect profile")
    }
}

public fun localNativeDeviceAdmissionDependencies(evidence: NativeDeviceAdmissionEffectProof): ByteArray = when (evidence) {
    is LocalDeviceAdmissionEffectEvidence -> localDeviceAdmissionDependenciesV1(evidence)
    is LocalDeviceReadmissionEffectEvidenceV1 -> localDeviceReadmissionDependenciesV1(evidence)
}
