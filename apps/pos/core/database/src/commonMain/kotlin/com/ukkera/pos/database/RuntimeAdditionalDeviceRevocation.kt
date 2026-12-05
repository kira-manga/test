package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

internal sealed interface RuntimeAdditionalDeviceRevocationImage {
    val tableTag: Int
    val recordId: DomainId
    val revision: Revision
    val plaintextDigest: PayloadDigest
    val table: RuntimeHistoryTableV2
    val mutation: RuntimeHistoryMutationKindV2
    fun validate()
    fun key(scope: BranchScope): ByteArray
    fun matches(binding: ProtectedLocalBinding): Boolean
}

/** Finite additional-device profiles. Each concrete codec keeps its own strict grammar. */
internal sealed interface RuntimeAdditionalDeviceRevocationEvidence {
    val command: LocalAdministrationCommand
    val requirement: RuntimeCommandRequirementV1
    val authorization: RuntimeCommandAuthorizationSnapshotV1
    val at: MonotonicMoment
    val admissionBeforeDigest: PayloadDigest
    val accounts: List<RuntimeDeviceRevocationAccountV1>
    val images: List<RuntimeAdditionalDeviceRevocationImage>
    val purpose: RuntimeWritePurposeV2
    val semanticDigest: PayloadDigest
    val affectedAccounts: List<RuntimeDeviceRevocationAccountV1>
    fun protectedFinalDeclaration(): NativeHistoryProtectedFinalDeclaration
    fun validate()
}
internal sealed interface RuntimeAdditionalDeviceRevocationCapture {
    val scope: BranchScope
    val actorId: DomainId
    val requestId: DomainId
    val operatorDeviceId: DomainId
    val targetDeviceId: DomainId
    val operatorAdmissionBeforeDigest: PayloadDigest
    val semanticDigest: PayloadDigest
    val expectedWrites: Int
    val accountCount: Int
    val images: MutableList<out RuntimeAdditionalDeviceRevocationImage>
    fun expectedAccount(actor: DomainId): PayloadDigest?
    fun captureImage(binding: ProtectedLocalBinding, commitment: PayloadDigest)
    fun evidence(): RuntimeAdditionalDeviceRevocationEvidence
}
internal object RuntimeAdditionalDeviceRevocationCodec {
    fun hasProfile(bytes: ByteArray): Boolean = RuntimeDeviceRevocationEvidenceCodecV2.hasProfile(bytes) ||
        RuntimeDeviceRevocationEvidenceCodecV3.hasProfile(bytes)
    fun decode(bytes: ByteArray): RuntimeAdditionalDeviceRevocationEvidence = when {
        RuntimeDeviceRevocationEvidenceCodecV2.hasProfile(bytes) -> RuntimeDeviceRevocationEvidenceCodecV2.decode(bytes)
        RuntimeDeviceRevocationEvidenceCodecV3.hasProfile(bytes) -> RuntimeDeviceRevocationEvidenceCodecV3.decode(bytes)
        else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
    }
    fun encode(value: RuntimeAdditionalDeviceRevocationEvidence): ByteArray = when (value) {
        is RuntimeDeviceRevocationEvidenceV2 -> RuntimeDeviceRevocationEvidenceCodecV2.encode(value)
        is RuntimeDeviceRevocationEvidenceV3 -> RuntimeDeviceRevocationEvidenceCodecV3.encode(value)
    }
    fun dependencies(value: RuntimeAdditionalDeviceRevocationEvidence): ByteArray = when (value) {
        is RuntimeDeviceRevocationEvidenceV2 -> RuntimeDeviceRevocationEvidenceCodecV2.dependencies(value)
        is RuntimeDeviceRevocationEvidenceV3 -> RuntimeDeviceRevocationEvidenceCodecV3.dependencies(value)
    }
}
internal fun additionalDeviceRevocationAuditImage(value: RuntimeAdditionalDeviceRevocationEvidence): RuntimeAdditionalDeviceRevocationImage = when (value) {
    is RuntimeDeviceRevocationEvidenceV2 -> deviceRevocationAuditImageV2(value)
    is RuntimeDeviceRevocationEvidenceV3 -> deviceRevocationAuditImageV3(value)
}
internal fun additionalDeviceRevocationAdmissionAfter(value: RuntimeAdditionalDeviceRevocationEvidence,
    before: LocalDeviceAdmission): LocalDeviceAdmission {
    value.validate()
    require(before.scope == value.authorization.scope && before.deviceId == value.command.targetId &&
        before.revision == value.command.expectedRevision && before.admitted &&
        deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(before)) == value.admissionBeforeDigest)
    return when (value) {
        is RuntimeDeviceRevocationEvidenceV2 -> deviceRevocationAdmissionAfterV1(before)
        is RuntimeDeviceRevocationEvidenceV3 -> LocalDeviceAdmission(before.scope, before.deviceId, before.revision.next(), false,
            before.publicKeyIdentifier, before.publicFingerprint, before.capabilities)
    }
}

internal fun additionalDeviceRevocationImage(value: RuntimeAdditionalDeviceRevocationEvidence,
    key: ProtectedLocalRecordKey, revision: Revision, bytes: ByteArray): RuntimeAdditionalDeviceRevocationImage = when (value) {
    is RuntimeDeviceRevocationEvidenceV2 -> RuntimeDeviceRevocationImageV1.capture(key, revision, bytes)
    is RuntimeDeviceRevocationEvidenceV3 -> RuntimeDeviceRevocationImageV3.capture(key, revision, bytes)
}
