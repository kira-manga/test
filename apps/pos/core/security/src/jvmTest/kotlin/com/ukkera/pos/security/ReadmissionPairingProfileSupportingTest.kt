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
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Self-authored, NOT independent; DRP v1.0.0. Descriptive synthetic DATA only. */
class ReadmissionPairingProfileSupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString(16).padStart(12, '0'))
    private fun readmission(replace: Boolean = false): LocalDeviceReadmissionDefinitionV1 {
        val old = Data.target().admission
        val before = LocalDeviceAdmission(old.scope, old.deviceId, Revision(1), false,
            old.publicKeyIdentifier, old.publicFingerprint, old.capabilities)
        val prior = LocalDeviceReadmissionOriginV1.capture(id(0x401), id(0x402), PayloadDigest("1".repeat(64)),
            old, Data.sdk(), Data.master())
        val sdk = if (!replace) Data.sdk() else {
            val point = ByteArray(65) { if (it == 0) 4 else 19 }
            val target = LocalDevicePairingTargetDescriptor.capture(LocalDeviceAdmission(old.scope,
                id(0x404), Revision(0), true, id(0x405).value, sha256(point).value, old.capabilities), id(0x405), point)
            val fp = PeerFingerprint("p2f1-" + "c".repeat(51) + "a")
            LocalDevicePairingSdkIdentityV2.capture(id(0x406), id(0x407), target, Data.application,
                Data.master().appId, PeerId("p2id2-" + "c".repeat(51) + "a"), fp,
                "p2pkit:v2:p2a1-" + "a".repeat(52) + ":" + fp.value)
        }
        return LocalDeviceReadmissionDefinitionV1.capture(id(0x403), if (replace)
            LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL else LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL,
            prior, before, sdk, listOf(Data.retainedAdmission(), before))
    }

    @Test fun explicitProfilePreservesCompleteRequestAndExactServicePlaintextForBothModes() {
        for (replace in listOf(false, true)) {
            val input = readmission(replace)
            val value = LocalDevicePairingDefinition.captureReadmission(input)
            val decoded = LocalDevicePairingDefinition.decode(value.copyWireBytes())
            assertContentEquals(value.copyWireBytes(), decoded.copyWireBytes())
            assertContentEquals(input.copyWireBytes(), assertNotNull(decoded.readmission).copyWireBytes())
            assertEquals(input.request, decoded.request)
            assertEquals(LocalDeviceReadmissionProfileV1.PURPOSE, decoded.purpose)
            assertEquals(if (replace) Revision(0) else Revision(2), decoded.admission.revision)
            assertEquals(Revision(0), decoded.target.admission.revision)
            assertContentEquals(input.target.copyWireBytes(), decoded.target.copyWireBytes())
            assertContentEquals(input.sdkIdentity.copyWireBytes(), assertNotNull(decoded.sdkIdentity).copyWireBytes())
            assertContentEquals(input.masterSdkOriginal.copyWireBytes(), assertNotNull(decoded.masterSdkOriginal).copyWireBytes())
            assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(input.admission), decoded.copyCanonicalServiceAdmission())
            assertEquals(input.retiredAdmission.deviceId, decoded.retainedAdmissions.single { !it.admitted }.deviceId)
            assertNotEquals(input.definitionDigest, value.definitionDigest)
        }
    }

    @Test fun readmissionSelectorCannotAuthorizeInconsistentDefinitionFields() {
        val input = readmission(); val fields = NativeDevicePairingWireV4.fields(input)
        assertFailsWith<IllegalArgumentException> { fields.copy(request = Data.definition().request) }
        assertFailsWith<IllegalArgumentException> { fields.copy(serviceAdmission = SelfOwnedOctetsV1(byteArrayOf(1), 16_384)) }
        assertFailsWith<IllegalArgumentException> { fields.copy(admissions = listOf(Data.retainedAdmission())) }
        assertFailsWith<IllegalArgumentException> { fields.copy(sdkIdentity = readmission(true).sdkIdentity) }
        assertFailsWith<IllegalArgumentException> { fields.copy(masterSdkOriginal = Data.master(name = "Changed Master")) }
        assertFailsWith<IllegalArgumentException> { fields.copy(readmission = null) }
        val service = LocalDeviceAdmissionPlaintextCodecV1.encode(input.admission)
        assertFailsWith<IllegalArgumentException> {
            LocalDevicePairingDefinition.captureMasterBound(input.request.requestId, input.target, service,
                input.retainedAdmissions, input.sdkIdentity, input.masterSdkOriginal)
        }
    }

    @Test fun oldDomainsRemainDistinctAndUnknownPurposeOrTrailingDataIsRefused() {
        val old = Data.definition(); val bytes = old.copyWireBytes()
        assertNull(LocalDevicePairingDefinition.decode(bytes).readmission)
        assertContentEquals(bytes, NativeDevicePairingWireV1.encodeDefinition(NativeDevicePairingWireV3.decodeDefinition(bytes)))
        val current = LocalDevicePairingDefinition.captureReadmission(readmission()).copyWireBytes()
        assertFailsWith<IllegalArgumentException> { NativeDevicePairingWireV3.decodeDefinition(current) }
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingDefinition.decode(current + byteArrayOf(0)) }
        val marker = LocalDeviceReadmissionProfileV1.PURPOSE.encodeToByteArray()
        val at = current.indices.first { i -> i + marker.size <= current.size && marker.indices.all { j -> current[i + j] == marker[j] } }
        val changed = current.copyOf(); changed[at] = 'X'.code.toByte()
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingDefinition.decode(changed) }
    }
}
