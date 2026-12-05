package com.ukkera.pos.security

import com.ukkera.pos.security.independent.masterboundpairing.MasterBoundPairingDataFixture as Data
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Self-authored, NOT independent; NDR-REVISIONED-EFFECTS v1.0.0.
 * Synthetic DATA commitments do not stand for native capture, authority or runtime proof. */
class DeviceReadmissionEffectDataSupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString(16).padStart(12, '0'))
    private fun digest(c: Char) = PayloadDigest(c.toString().repeat(64))
    private val actors = listOf(id(0x901), id(0x902))
    private fun definition(replacement: Boolean = false): LocalDeviceReadmissionDefinitionV1 {
        val old = Data.target().admission
        val withdrawn = LocalDeviceAdmission(old.scope, old.deviceId, Revision(1), false,
            old.publicKeyIdentifier, old.publicFingerprint, old.capabilities)
        val prior = LocalDeviceReadmissionOriginV1.capture(id(0x501), id(0x502), digest('1'), old, Data.sdk(), Data.master())
        val sdk = if (!replacement) Data.sdk() else {
            val point = ByteArray(65) { if (it == 0) 4 else 19 }
            val key = id(0x507)
            val target = LocalDevicePairingTargetDescriptor.capture(LocalDeviceAdmission(old.scope, id(0x506), Revision(0), true,
                key.value, sha256(point).value, old.capabilities), key, point)
            val fp = dev.p2pkit.core.PeerFingerprint("p2f1-" + "c".repeat(51) + "a")
            LocalDevicePairingSdkIdentityV2.capture(id(0x508), id(0x509), target, Data.application, Data.master().appId,
                dev.p2pkit.core.PeerId("p2id2-" + "c".repeat(51) + "a"), fp,
                "p2pkit:v2:p2a1-" + "a".repeat(52) + ":" + fp.value)
        }
        return LocalDeviceReadmissionDefinitionV1.capture(id(0x503), if (replacement)
            LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL else LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL,
            prior, withdrawn, sdk, listOf(Data.retainedAdmission(), withdrawn))
    }
    private fun images(value: LocalDeviceReadmissionDefinitionV1): List<LocalDeviceReadmissionProtectedImageV1> {
        val replacing = value.mode == LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL
        val before = LocalDeviceAdmissionPlaintextCodecV1.encode(value.retiredAdmission)
        val after = LocalDeviceAdmissionPlaintextCodecV1.encode(value.admission)
        return try {
            listOf(LocalDeviceReadmissionProtectedImageV1(ProtectedLocalTable.ADMISSION, value.admission.deviceId, "", value.admission.revision,
                if (replacing) LocalDeviceReadmissionMutationV1.INSERT else LocalDeviceReadmissionMutationV1.UPDATE,
                if (replacing) null else sha256(before), sha256(after))) +
                (if (replacing) actors.map { actor -> LocalDeviceReadmissionProtectedImageV1(ProtectedLocalTable.THROTTLE, actor,
                    "device:${value.admission.deviceId.value}", Revision(0), LocalDeviceReadmissionMutationV1.INSERT, null, digest('b')) } else emptyList()) +
                LocalDeviceReadmissionProtectedImageV1(ProtectedLocalTable.AUTH_EVENT, value.request.requestId, "", Revision(0),
                    LocalDeviceReadmissionMutationV1.INSERT, null, digest('c'))
        } finally { before.fill(0); after.fill(0) }
    }
    private fun throttles(value: LocalDeviceReadmissionDefinitionV1) = actors.flatMap { actor -> listOf(
        LocalDeviceReadmissionThrottleImageV1(actor, "account", Revision(3), digest('4')),
        LocalDeviceReadmissionThrottleImageV1(actor, "device:${value.retiredAdmission.deviceId.value}", Revision(5), digest('5'))) }
    private fun evidence(value: LocalDeviceReadmissionDefinitionV1,
        accounts: List<Pair<DomainId, PayloadDigest>> = actors.map { it to digest('3') },
        preserved: List<LocalDeviceReadmissionThrottleImageV1> = throttles(value),
        images: List<LocalDeviceReadmissionProtectedImageV1> = images(value),
        at: MonotonicMoment = MonotonicMoment(id(0x601), 100),
        observed: LocalAuthenticationObservation = LocalAuthenticationObservation(id(0x602), MonotonicMoment(id(0x601), 101))) =
        LocalDeviceReadmissionEffectEvidenceV1(value, digest('6'), digest('7'), at, observed, accounts, preserved, images)

    @Test fun bothModesPreserveCompleteCensusAndRoundTripSeparateEvidence() {
        for (replacement in listOf(false, true)) {
            val value = evidence(definition(replacement))
            val encoded = value.copyWireBytes(); val read = LocalDeviceReadmissionEffectEvidenceV1.decode(encoded)
            assertContentEquals(encoded, read.copyWireBytes())
            assertEquals(value.request, read.request)
            assertEquals(value.definitionDigest, read.definitionDigest)
            assertEquals(value.preservedThrottles, read.preservedThrottles)
            assertEquals(value.accountDigests, read.accountDigests)
            assertEquals(if (replacement) 4 else 2, read.images.size)
            assertEquals(if (replacement) LocalDeviceReadmissionMutationV1.INSERT else LocalDeviceReadmissionMutationV1.UPDATE,
                read.images.first().mutation)
        }
    }

    @Test fun oldMixedUnknownTrailingAndTruncatedDomainsAreRefused() {
        val encoded = evidence(definition()).copyWireBytes()
        assertFailsWith<IllegalArgumentException> { LocalDeviceAdmissionEffectEvidence.decode(encoded) }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionEffectEvidenceV1.decode(selfOwnedEncode("original-device-admission-effects/v1") {}) }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionEffectEvidenceV1.decode(selfOwnedEncode("unknown-readmission-effects/v1") {}) }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionEffectEvidenceV1.decode(encoded + 0.toByte()) }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionEffectEvidenceV1.decode(encoded.copyOf(encoded.size - 1)) }
    }

    @Test fun missingDuplicateForeignAndReorderedCensusCannotDescribePreservation() {
        val value = definition()
        val buckets = throttles(value)
        assertFailsWith<IllegalArgumentException> { evidence(value, preserved = buckets.dropLast(1)) }
        assertFailsWith<IllegalArgumentException> { evidence(value, preserved = buckets + buckets.last()) }
        assertFailsWith<IllegalArgumentException> { evidence(value, preserved = buckets.reversed()) }
        assertFailsWith<IllegalArgumentException> { evidence(value, preserved = buckets.mapIndexed { i, b -> if (i == 0) b.copy(actorId = id(0x999)) else b }) }
        assertFailsWith<IllegalArgumentException> { evidence(value, preserved = buckets.mapIndexed { i, b -> if (i == 1) b.copy(dimension = "device:${id(0x999).value}") else b }) }
        assertFailsWith<IllegalArgumentException> { evidence(value, accounts = listOf(actors.first() to digest('3'), actors.first() to digest('4'))) }
        assertFailsWith<IllegalArgumentException> { evidence(value, accounts = actors.reversed().map { it to digest('3') }) }
    }

    @Test fun wrongLiteralEffectsRevisionAndObservationChronologyAreRefused() {
        val value = definition()
        val expected = images(value)
        assertFailsWith<IllegalArgumentException> { evidence(value, images = expected.reversed()) }
        assertFailsWith<IllegalArgumentException> { evidence(value, images = listOf(expected.first().copy(beforeDigest = digest('f')), expected.last())) }
        assertFailsWith<IllegalArgumentException> { evidence(value, images = listOf(expected.first().copy(plaintextDigest = digest('f')), expected.last())) }
        assertFailsWith<IllegalArgumentException> { evidence(value, images = listOf(expected.first().copy(revision = Revision(4)), expected.last())) }
        assertFailsWith<IllegalArgumentException> { evidence(value, images = listOf(expected.first(), expected.last().copy(recordId = id(0x999)))) }
        assertFailsWith<IllegalArgumentException> { evidence(value, images = expected + expected.last()) }
        assertFailsWith<IllegalArgumentException> { evidence(value, at = MonotonicMoment(id(0x601), 102)) }
        assertFailsWith<IllegalArgumentException> { evidence(value, at = MonotonicMoment(id(0x999), 100)) }
        assertFailsWith<IllegalArgumentException> { expected.first().copy(mutation = LocalDeviceReadmissionMutationV1.INSERT, beforeDigest = null) }
        val replacement = definition(true)
        val replacementImages = images(replacement)
        assertFailsWith<IllegalArgumentException> { evidence(replacement, images = replacementImages.mapIndexed { i, b ->
            if (i == 1) b.copy(dimension = "device:${value.admission.deviceId.value}") else b }) }
    }

    /** NDR-NATIVE-REVISIONED-CONSUMPTION v1.0.0, DATA routing only. */
    @Test fun closedEffectDispatchRequiresTheExactCanonicalProfile() {
        val value = evidence(definition())
        val routed = kotlin.test.assertIs<LocalDeviceReadmissionEffectEvidenceV1>(decodeNativeDeviceAdmissionEffectProof(value.copyWireBytes()))
        assertContentEquals(value.copyWireBytes(), routed.copyWireBytes())
        assertContentEquals(localDeviceReadmissionDependenciesV1(value), localNativeDeviceAdmissionDependencies(routed))
        assertEquals(value.admissionDigests, routed.admissionDigests)
        assertFailsWith<IllegalArgumentException> {
            decodeNativeDeviceAdmissionEffectProof(selfOwnedEncode("unknown-native-device-effect/v1") {})
        }
        assertFailsWith<IllegalArgumentException> { decodeNativeDeviceAdmissionEffectProof(value.copyWireBytes() + 0.toByte()) }
    }

    /** NDR-NATIVE-REVISIONED-CONSUMPTION v1.0.0, unchanged initial profile DATA. */
    @Test fun initialEvidenceDispatchAndDependencyBytesStayExact() {
        val target = Data.target().admission.deviceId
        val request = LocalProvisioningRequest(Data.scope, id(0x901), LocalProvisioningAction.ADMIT_DEVICE, target, digest('a'))
        val eventAt = MonotonicMoment(id(0x902), 100)
        val original = LocalDeviceAdmissionEffectEvidence(request, digest('1'), digest('2'), digest('3'), eventAt,
            LocalAuthenticationObservation(id(0x903), MonotonicMoment(eventAt.bootId, 101)),
            listOf(Data.retainedAdmission().deviceId to digest('4')), listOf(actors.first() to digest('5')),
            listOf(LocalDeviceAdmissionProtectedImage(ProtectedLocalTable.ADMISSION, target, "", digest('6')),
                LocalDeviceAdmissionProtectedImage(ProtectedLocalTable.THROTTLE, actors.first(), "device:${target.value}", digest('7')),
                LocalDeviceAdmissionProtectedImage(ProtectedLocalTable.AUTH_EVENT, request.requestId, "", digest('8'))))
        val bytes = original.copyWireBytes()
        val routed = kotlin.test.assertIs<LocalDeviceAdmissionEffectEvidence>(decodeNativeDeviceAdmissionEffectProof(bytes))
        assertContentEquals(bytes, routed.copyWireBytes())
        assertContentEquals(localDeviceAdmissionDependenciesV1(original), localNativeDeviceAdmissionDependencies(routed))
        for (image in routed.images) {
            assertEquals(Revision(0), image.revision)
            assertEquals(LocalDeviceReadmissionMutationV1.INSERT, image.mutation)
            assertEquals(null, image.beforeDigest)
        }
        assertFailsWith<IllegalArgumentException> { LocalDeviceReadmissionEffectEvidenceV1.decode(bytes) }
    }

}
