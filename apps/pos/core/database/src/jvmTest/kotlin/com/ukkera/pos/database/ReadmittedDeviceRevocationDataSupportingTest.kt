package com.ukkera.pos.database

import com.ukkera.pos.database.independent.admitteddevicewithdrawal.AdmittedDeviceWithdrawalV2SupplementaryData
import com.ukkera.pos.security.*
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/** Self-authored, NOT independent. Strict DATA grammar/compatibility, not native authority or replay. */
class ReadmittedDeviceRevocationDataSupportingTest {
    @Test fun originalV2BytesAndStrictRevisionPredicateRemainSeparate() = runTest {
        val old = AdmittedDeviceWithdrawalV2SupplementaryData().completedDeclaration()
        val bytes = RuntimeDeviceRevocationEvidenceCodecV2.encode(old)
        try {
            assertContentEquals(bytes, RuntimeAdditionalDeviceRevocationCodec.encode(RuntimeAdditionalDeviceRevocationCodec.decode(bytes)))
            assertFalse(RuntimeDeviceRevocationEvidenceCodecV3.hasProfile(bytes))
            val command = old.command.copy(expectedRevision = Revision(2))
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { RuntimeDeviceRevocationEvidenceCodecV2.encode(old.copy(command = command,
                requirement = RuntimeCommandRequirementV1.capture(deviceRevocationRequirementV1(old.authorization.scope, old.authorization.actorId, command)))) }
        } finally { bytes.fill(0) }
    }
    @Test fun revisionedDeclarationRoundTripsWithoutBeingAcceptedAsV2() = runTest {
        val value = declaration()
        val bytes = RuntimeDeviceRevocationEvidenceCodecV3.encode(value)
        try {
            assertFalse(RuntimeDeviceRevocationEvidenceCodecV2.hasProfile(bytes))
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { RuntimeDeviceRevocationEvidenceCodecV2.decode(bytes) }
            assertContentEquals(bytes, RuntimeAdditionalDeviceRevocationCodec.encode(RuntimeAdditionalDeviceRevocationCodec.decode(bytes)))
            assertEquals(Revision(3), value.images.first().revision)
        } finally { bytes.fill(0) }
    }
    @Test fun wrongRevisionOrRequirementCannotUseRevisionedProfile() = runTest {
        val value = declaration()
        for (revision in listOf(0L, 1L, 3L, Long.MAX_VALUE)) {
            val command = value.command.copy(expectedRevision = Revision(revision))
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { RuntimeDeviceRevocationEvidenceCodecV3.encode(value.copy(command = command,
                requirement = RuntimeCommandRequirementV1.capture(deviceRevocationRequirementV1(value.authorization.scope, value.authorization.actorId, command)))) }
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { RuntimeDeviceRevocationEvidenceCodecV3.encode(value.copy(command = value.command.copy(expectedRevision = Revision(4)))) }
    }
    @Test fun revisionedReducerRequiresTheExactDeclaredBefore() = runTest {
        val data = AdmittedDeviceWithdrawalV2SupplementaryData()
        val value = declaration()
        val before = atRevision(data.targetAdmission, Revision(2))
        val after = additionalDeviceRevocationAdmissionAfter(value, before)
        assertFalse(after.admitted)
        assertEquals(Revision(3), after.revision)
        assertEquals(before.publicKeyIdentifier, after.publicKeyIdentifier)
        assertFailsWith<IllegalArgumentException> { additionalDeviceRevocationAdmissionAfter(value, data.targetAdmission) }
        assertFailsWith<IllegalArgumentException> { additionalDeviceRevocationAdmissionAfter(value, atRevision(before, before.revision, false)) }
    }
    private fun atRevision(before: LocalDeviceAdmission, revision: Revision, admitted: Boolean = before.admitted): LocalDeviceAdmission =
        LocalDeviceAdmission(before.scope, before.deviceId, revision, admitted, before.publicKeyIdentifier, before.publicFingerprint, before.capabilities)
    private suspend fun declaration(): RuntimeDeviceRevocationEvidenceV3 {
        val data = AdmittedDeviceWithdrawalV2SupplementaryData()
        val old = data.completedDeclaration()
        val command = old.command.copy(expectedRevision = Revision(2))
        val before = atRevision(data.targetAdmission, Revision(2))
        val after = atRevision(before, Revision(3), false)
        val provisional = RuntimeDeviceRevocationEvidenceV3(command = command,
            requirement = RuntimeCommandRequirementV1.capture(deviceRevocationRequirementV1(data.scope, data.foundingAccount, command)),
            authorization = old.authorization, at = old.at,
            admissionBeforeDigest = deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(before)), accounts = old.accounts,
            images = emptyList())
        return provisional.copy(images = listOf(RuntimeDeviceRevocationImageV3.capture(
            ProtectedLocalRecordKey.Admission(data.scope, data.target), after.revision, ProtectedLocalSecurityCodec.encodeAdmission(after)),
            deviceRevocationAuditImageV3(provisional)))
    }
}
