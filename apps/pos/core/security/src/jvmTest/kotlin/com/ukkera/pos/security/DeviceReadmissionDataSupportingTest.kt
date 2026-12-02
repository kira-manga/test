package com.ukkera.pos.security

import com.ukkera.pos.security.independent.masterboundpairing.MasterBoundPairingDataFixture as Data
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Self-authored, NOT independent. DRD v1.0.0 was frozen before implementation.
 * All identities and source digests here are syntax DATA; no native original, approval,
 * key, SDK owner, consumption, admitted connection or authority is established. */
class DeviceReadmissionDataSupportingTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-" + n.toString(16).padStart(12, '0'))
    private fun admission(v: LocalDeviceAdmission = Data.target().admission,
        revision: Long = v.revision.value, admitted: Boolean = v.admitted,
        scope: BranchScope = v.scope, device: DomainId = v.deviceId,
        key: String? = v.publicKeyIdentifier, fingerprint: String? = v.publicFingerprint,
        capabilities: Set<String> = v.capabilities) = LocalDeviceAdmission(scope, device,
        Revision(revision), admitted, key, fingerprint, capabilities)
    private fun origin(revision: Long = 0, action: DomainId = id(0x301), request: DomainId = id(0x302),
        digest: PayloadDigest = PayloadDigest("1".repeat(64)), master: LocalMasterSdkOriginal = Data.master()) =
        LocalDeviceReadmissionOriginV1.capture(action, request, digest, admission(revision = revision), Data.sdk(), master)
    private fun before(revision: Long = 1, admitted: Boolean = false) = admission(revision = revision, admitted = admitted)
    private fun census(old: LocalDeviceAdmission = before()) = listOf(Data.retainedAdmission(), old)
    private fun definition(request: DomainId = id(0x303), original: LocalDeviceReadmissionOriginV1 = origin(),
        old: LocalDeviceAdmission = before(), sdk: LocalDevicePairingSdkIdentityV2 = Data.sdk(),
        retained: List<LocalDeviceAdmission> = census(old), mode: LocalDeviceReadmissionModeV1 =
            LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL) =
        LocalDeviceReadmissionDefinitionV1.capture(request, mode, original, old, sdk, retained)
    private fun replacement(device: DomainId = id(0x304), key: DomainId = id(0x305),
        acquisition: DomainId = id(0x306), preparation: DomainId = id(0x307),
        fingerprint: PeerFingerprint = PeerFingerprint("p2f1-" + "b".repeat(51) + "a"),
        peer: PeerId = PeerId("p2id2-" + "b".repeat(51) + "a")): LocalDevicePairingSdkIdentityV2 {
        val point = ByteArray(65) { if (it == 0) 4 else 42 }
        val target = LocalDevicePairingTargetDescriptor.capture(LocalDeviceAdmission(Data.scope, device,
            Revision(0), true, key.value, sha256(point).value, setOf("synthetic.data")), key, point)
        point.fill(0)
        return LocalDevicePairingSdkIdentityV2.capture(acquisition, preparation, target, Data.application,
            Data.master().appId, peer, fingerprint, "p2pkit:v2:p2a1-" + "a".repeat(52) + ":" + fingerprint.value)
    }

    @Test fun exactReinstatementRoundTripsWithoutAdoptingOldRevision() {
        val d = definition(); val decoded = LocalDeviceReadmissionDefinitionV1.decode(d.copyWireBytes())
        assertContentEquals(d.copyWireBytes(), decoded.copyWireBytes())
        assertEquals(LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL, decoded.mode)
        assertEquals(Revision(1), decoded.retiredAdmission.revision)
        assertFalse(decoded.retiredAdmission.admitted)
        assertEquals(Revision(2), decoded.admission.revision); assertTrue(decoded.admission.admitted)
        assertEquals(decoded.target.admission.deviceId, decoded.request.targetId)
        assertEquals(decoded.definitionDigest, decoded.request.contentDigest)
        assertEquals(LocalProvisioningAction.ADMIT_DEVICE, decoded.request.action)
        assertContentEquals(Data.sdk().copyWireBytes(), decoded.sdkIdentity.copyWireBytes())
        assertContentEquals(Data.master().copyWireBytes(), decoded.masterSdkOriginal.copyWireBytes())
        assertEquals(2, decoded.retainedAdmissions.size)
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingDefinition.decode(d.copyWireBytes()) }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionDefinitionV1.decode(Data.definition().copyWireBytes()) }
    }

    @Test fun explicitReplacementLeavesOriginalRevokedAndNamesDistinctRevisionZeroTarget() {
        val sdk = replacement()
        val d = definition(sdk = sdk, mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        val decoded = LocalDeviceReadmissionDefinitionV1.decode(d.copyWireBytes())
        assertContentEquals(d.copyWireBytes(), decoded.copyWireBytes())
        assertEquals(Revision(0), decoded.admission.revision)
        assertNotEquals(decoded.retiredAdmission.deviceId, decoded.admission.deviceId)
        assertFalse(decoded.retainedAdmissions.single { it.deviceId == decoded.retiredAdmission.deviceId }.admitted)
        assertEquals(decoded.admission.deviceId, decoded.request.targetId)
        assertContentEquals(sdk.copyWireBytes(), decoded.sdkIdentity.copyWireBytes())
        assertEquals(2, decoded.retainedAdmissions.size)
    }

    @Test fun activeStaleSkippedAndOverflowingBeforeCannotDescribeReadmission() {
        assertFailsWith<IllegalArgumentException> { definition(old = before(admitted = true)) }
        for (revision in listOf(0L, 2L, 9L))
            assertFailsWith<IllegalArgumentException> { definition(old = before(revision)) }
        assertFailsWith<IllegalArgumentException> { definition(original = origin(Long.MAX_VALUE)) }
        assertFailsWith<IllegalArgumentException> {
            definition(original = origin(Long.MAX_VALUE - 1), old = before(Long.MAX_VALUE))
        }
        val d = definition(original = origin(8), old = before(9))
        assertEquals(Revision(10), d.admission.revision)
    }

    @Test fun modesDoNotPermitPartialOriginalOrReplacementIdentitySubstitution() {
        assertFailsWith<IllegalArgumentException> { definition(sdk = replacement()) }
        assertFailsWith<IllegalArgumentException> { definition(mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL) }
        assertFailsWith<IllegalArgumentException> {
            definition(sdk = replacement(device = Data.targetDevice), mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        }
        assertFailsWith<IllegalArgumentException> {
            definition(sdk = replacement(key = Data.sdk().target.keyId), mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        }
        assertFailsWith<IllegalArgumentException> {
            definition(sdk = replacement(acquisition = Data.sdk().originalAcquisitionId), mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        }
        assertFailsWith<IllegalArgumentException> {
            definition(sdk = replacement(peer = Data.sdk().peerId), mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        }
        assertFailsWith<IllegalArgumentException> {
            definition(sdk = replacement(fingerprint = Data.sdk().fingerprint), mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        }
    }

    @Test fun sourceAndBeforeMustNameTheExactSameIdentityAndBranch() {
        for (changed in listOf(admission(revision = 1, admitted = false, key = id(0x399).value),
            admission(revision = 1, admitted = false, fingerprint = "f".repeat(64)),
            admission(revision = 1, admitted = false, capabilities = setOf("changed")),
            admission(revision = 1, admitted = false, scope = BranchScope(id(0x391), Data.scope.companyId, Data.scope.branchId))))
            assertFailsWith<IllegalArgumentException> { definition(old = changed) }
        assertFailsWith<IllegalArgumentException> {
            LocalDeviceReadmissionOriginV1.capture(id(0x301), id(0x302), PayloadDigest("1".repeat(64)),
                before(), Data.sdk(), Data.master())
        }
        assertFailsWith<IllegalArgumentException> {
            LocalDeviceReadmissionOriginV1.capture(id(0x301), id(0x302), PayloadDigest("1".repeat(64)),
                admission(key = id(0x399).value), Data.sdk(), Data.master())
        }
    }

    @Test fun requestAndPriorOriginalIdsCannotAliasNativeOrSdkIdentities() {
        val o = origin()
        for (collision in listOf(o.originalActionId, o.originalRequestId, o.admission.deviceId,
            o.sdkIdentity.target.keyId, o.sdkIdentity.originalAcquisitionId, o.sdkIdentity.originalPreparationId,
            o.masterSdkOriginal.originalAcquisitionId, Data.scope.branchId, Data.masterDevice))
            assertFailsWith<IllegalArgumentException> { definition(request = collision) }
        assertFailsWith<IllegalArgumentException> { origin(action = id(0x302)) }
        assertFailsWith<IllegalArgumentException> { origin(action = Data.sdk().originalAcquisitionId) }
        assertFailsWith<IllegalArgumentException> { origin(request = Data.masterDevice) }
        assertFailsWith<IllegalArgumentException> {
            definition(sdk = replacement(acquisition = id(0x301)), mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        }
    }

    @Test fun completeCensusIsBoundAndRefusesMissingDuplicateOrAlteredOrigins() {
        assertFailsWith<IllegalArgumentException> { definition(retained = listOf(Data.retainedAdmission())) }
        assertFailsWith<IllegalArgumentException> { definition(retained = census() + before()) }
        assertFailsWith<IllegalArgumentException> { definition(retained = census(before(3))) }
        assertFailsWith<IllegalArgumentException> { definition(retained = census() + admission(device = id(0x398))) }
        assertFailsWith<IllegalArgumentException> {
            definition(retained = census() + admission(device = id(0x398), key = id(0x398).value))
        }
        assertFailsWith<IllegalArgumentException> {
            definition(retained = listOf(admission(Data.retainedAdmission(), admitted = false), before()))
        }
        assertFailsWith<IllegalArgumentException> {
            definition(retained = listOf(admission(Data.retainedAdmission(), revision = 1), before()))
        }
        assertFailsWith<IllegalArgumentException> {
            definition(retained = listOf(admission(Data.retainedAdmission(), fingerprint = "e".repeat(64)), before()))
        }
        val newSdk = replacement()
        assertFailsWith<IllegalArgumentException> {
            definition(sdk = newSdk, retained = census() + newSdk.target.admission,
                mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        }
        assertContentEquals(definition().copyWireBytes(), definition(retained = census().reversed()).copyWireBytes())
    }

    @Test fun everyPriorReferenceRequestedRevisionAndMasterDescriptionChangesTheDigest() {
        val d = definition()
        for (changed in listOf(definition(request = id(0x310)), definition(original = origin(action = id(0x311))),
            definition(original = origin(request = id(0x312))),
            definition(original = origin(digest = PayloadDigest("2".repeat(64)))),
            definition(original = origin(master = Data.master(name = "Changed descriptive Master"))),
            definition(original = origin(2), old = before(3)),
            definition(sdk = replacement(), mode = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL))) {
            assertNotEquals(d.definitionDigest, changed.definitionDigest)
            assertNotEquals(d.request.contentDigest, changed.request.contentDigest)
        }
    }

    @Test fun callerMutationCannotChangeCanonicalOriginOrDefinition() {
        val d = definition(); val bytes = d.copyWireBytes(); val saved = bytes.copyOf()
        val decoded = LocalDeviceReadmissionDefinitionV1.decode(bytes); bytes.fill(0)
        assertContentEquals(saved, d.copyWireBytes()); assertContentEquals(saved, decoded.copyWireBytes())
        val o = origin(); val originBytes = o.copyWireBytes(); val retained = originBytes.copyOf()
        val originDecoded = LocalDeviceReadmissionOriginV1.decode(originBytes); originBytes.fill(0)
        assertContentEquals(retained, o.copyWireBytes()); assertContentEquals(retained, originDecoded.copyWireBytes())
        decoded.copyWireBytes().fill(0); decoded.previousOriginal.copyWireBytes().fill(0)
        assertContentEquals(saved, decoded.copyWireBytes())
        assertEquals("LocalDeviceReadmissionDefinitionV1([REDACTED])", decoded.toString())
        assertEquals("LocalDeviceReadmissionOriginV1([REDACTED])", o.toString())
    }

    @Test fun malformedUnknownTrailingTruncatedAndOversizedDataIsRefused() {
        val bytes = definition().copyWireBytes()
        for (size in listOf(0, 1, 7, bytes.size - 1))
            assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionDefinitionV1.decode(bytes.copyOf(size)) }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionDefinitionV1.decode(bytes + byteArrayOf(0)) }
        assertFailsWith<IllegalArgumentException> {
            LocalDeviceReadmissionDefinitionV1.decode(ByteArray(LocalDeviceReadmissionProfileV1.MAXIMUM_DEFINITION_BYTES + 1))
        }
        val unknownDomain = bytes.copyOf(); unknownDomain[8] = 127
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionDefinitionV1.decode(unknownDomain) }
        val marker = "REINSTATE_ORIGINAL".encodeToByteArray()
        val modeAt = bytes.indices.first { i -> i + marker.size <= bytes.size && marker.indices.all { j -> bytes[i + j] == marker[j] } }
        val unknownMode = bytes.copyOf(); unknownMode[modeAt] = 'X'.code.toByte()
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionDefinitionV1.decode(unknownMode) }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionOriginV1.decode(origin().copyWireBytes() + byteArrayOf(0)) }
    }
}
