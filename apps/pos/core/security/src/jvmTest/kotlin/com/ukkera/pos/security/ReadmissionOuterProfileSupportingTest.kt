package com.ukkera.pos.security

import com.ukkera.pos.security.independent.masterboundpairing.MasterBoundPairingDataFixture as Data
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

/** Self-authored, NOT independent; NDR-OUTER-PROFILE v1.0.0.
 * The two root-key classification methods additionally use NDR-ROOT-ENDORSEMENT-GUARD v1.0.0.
 * Synthetic DATA signatures are never verified or represented as real authority. */
class ReadmissionOuterProfileSupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString(16).padStart(12, '0'))
    private fun body(replace: Boolean = false): NativeDevicePairingBodyV1 {
        val old = Data.target().admission
        val before = LocalDeviceAdmission(old.scope, old.deviceId, Revision(1), false,
            old.publicKeyIdentifier, old.publicFingerprint, old.capabilities)
        val origin = LocalDeviceReadmissionOriginV1.capture(id(0x501), id(0x502), PayloadDigest("1".repeat(64)),
            old, Data.sdk(), Data.master())
        val sdk = if (!replace) Data.sdk() else {
            val point = ByteArray(65) { if (it == 0) 4 else 19 }
            val target = LocalDevicePairingTargetDescriptor.capture(LocalDeviceAdmission(old.scope,
                id(0x506), Revision(0), true, id(0x507).value, sha256(point).value, old.capabilities), id(0x507), point)
            val fp = dev.p2pkit.core.PeerFingerprint("p2f1-" + "c".repeat(51) + "a")
            LocalDevicePairingSdkIdentityV2.capture(id(0x508), id(0x509), target, Data.application, Data.master().appId,
                dev.p2pkit.core.PeerId("p2id2-" + "c".repeat(51) + "a"), fp,
                "p2pkit:v2:p2a1-" + "a".repeat(52) + ":" + fp.value)
        }
        val definition = LocalDeviceReadmissionDefinitionV1.capture(id(0x503), if (replace)
            LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL else LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL, origin, before, sdk,
            listOf(Data.retainedAdmission(), before))
        return Data.body(LocalDevicePairingDefinition.captureReadmission(definition), previousUnsignedRetirementDigest = null)
    }

    private fun approved(body: NativeDevicePairingBodyV1): NativeDevicePairingRecordV1 {
        val challenge = LocalDevicePairingChallenge.fromNative(body)
        val proof = LocalDevicePairingPossession.capture(challenge, ByteArray(64) { 1 })
        val target = NativeDevicePairingRecordV1(body, LocalDevicePairingPhase.TARGET_PROVED,
            SelfOwnedOctetsV1(proof.copyWireBytes(), LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES))
        val message = NativeDevicePairingWireV1.actionMessage(target)
        val consent = try { NativeDevicePairingConsentV1(id(0x504), sha256(message), body.preparedHead.observation,
            3, 4, 5, 6, 1900) } finally { message.fill(0) }
        return target.copy(phase = LocalDevicePairingPhase.APPROVED, consent = consent,
            approvedHead = NativeDevicePairingApprovedHeadV1(3, 4, 5, 6, 1800),
            rootEndorsement = SelfOwnedOctetsV1(ByteArray(64) { 2 }, 64))
    }

    /** Changes one exact length-prefixed outer field while leaving all payload bytes intact. */
    private fun outer(bytes: ByteArray, value: String): ByteArray {
        val reader = SelfOwnedWireReaderV1(bytes)
        val profile = reader.string(128); val old = reader.string(128)
        val prefix = selfOwnedEncode(old) { }
        val replacement = selfOwnedEncode(value) { }
        assertEquals(SelfOwnedInstallationProfileV1.ID, profile)
        assertContentEquals(prefix, bytes.copyOfRange(0, prefix.size))
        return replacement + bytes.copyOfRange(prefix.size, bytes.size)
    }

    @Test fun challengeAndPossessionHaveDistinctCanonicalReadmissionProfiles() {
        val value = body(); val bytes = NativeDevicePairingWireV1.encodeChallenge(value)
        assertEquals(NativeDevicePairingOuterProfileV1.READMISSION,
            NativeDevicePairingOuterProfileV1.decode(bytes, "original-full-device-pairing-challenge/v1"))
        val challenge = LocalDevicePairingChallenge.decode(bytes)
        assertEquals(LocalDeviceReadmissionProfileV1.PURPOSE, challenge.purpose)
        assertContentEquals(bytes, challenge.copyWireBytes())
        val proof = LocalDevicePairingPossession.capture(challenge, ByteArray(64) { 1 })
        assertEquals(true, LocalDevicePairingPossession.decode(proof.copyWireBytes()).value.readmission)
        assertContentEquals(proof.copyWireBytes(), LocalDevicePairingPossession.decode(proof.copyWireBytes()).copyWireBytes())
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingChallenge.decode(bytes + byteArrayOf(0)) }
        assertNotEquals(LocalDevicePairingChallenge.fromNative(Data.body()).challengeDigest, challenge.challengeDigest)
    }

    @Test fun neitherReadmissionNorOldBodiesCanBeRelabelledThroughAnotherOuterProfile() {
        val readmission = NativeDevicePairingWireV1.encodeChallenge(body())
        for (suffix in listOf("v1", "v2", "v99")) assertFailsWith<IllegalArgumentException> {
            LocalDevicePairingChallenge.decode(outer(readmission, "original-full-device-pairing-challenge/$suffix"))
        }
        assertFailsWith<IllegalArgumentException> {
            LocalDevicePairingChallenge.decode(outer(NativeDevicePairingWireV1.encodeChallenge(Data.body()),
                "original-full-device-pairing-challenge/v3"))
        }
        val proof = LocalDevicePairingPossession.capture(LocalDevicePairingChallenge.fromNative(body()), ByteArray(64) { 1 })
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingPossession.decode(outer(proof.copyWireBytes(),
            "target-device-pairing-possession-data/v2")) }
    }

    @Test fun approvalCertificateRetainsNewProfileAndRejectsOldOuterDomains() {
        val record = approved(body()); val bytes = NativeDevicePairingWireV1.certificate(record)
        assertEquals(record, NativeDevicePairingWireV1.decodeApprovedCertificate(bytes))
        for (suffix in listOf("v1", "v2")) assertFailsWith<IllegalArgumentException> {
            NativeDevicePairingWireV1.decodeApprovedCertificate(outer(bytes, "one-device-pairing-approval-certificate-data/$suffix"))
        }
        val proof = checkNotNull(record.possession).copyBytes()
        val wrong = LocalDevicePairingPossession.decode(proof).value.copy(readmission = false)
        assertFailsWith<IllegalArgumentException> { record.copy(possession =
            SelfOwnedOctetsV1(NativeDevicePairingWireV1.encodePossession(wrong), LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES)) }
    }

    @Test fun distinctReplacementUsesTheSameExplicitReadmissionEnvelopes() {
        val body = body(replace = true)
        val challenge = LocalDevicePairingChallenge.fromNative(body)
        assertEquals(LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL, challenge.requested.readmission?.mode)
        assertEquals(LocalDeviceReadmissionProfileV1.PURPOSE, challenge.purpose)
        assertEquals(Revision(0), challenge.requested.admission.revision)
        assertContentEquals(challenge.copyWireBytes(), LocalDevicePairingChallenge.decode(challenge.copyWireBytes()).copyWireBytes())
        val record = approved(body); val certificate = NativeDevicePairingWireV1.certificate(record)
        assertEquals(record, NativeDevicePairingWireV1.decodeApprovedCertificate(certificate))
        assertNotEquals(LocalDevicePairingChallenge.fromNative(body()).challengeDigest, challenge.challengeDigest)
        assertFailsWith<IllegalArgumentException> { NativeDevicePairingWireV1.decodeApprovedCertificate(outer(certificate,
            "one-device-pairing-approval-certificate-data/v2")) }
    }

    @Test fun unsignedTerminalUsesSeparateReadmissionPurposeAndPreservesOriginalData() {
        val body = body()
        val disposition = NativeDevicePairingUnsignedDispositionV1(id(0x505), LocalDevicePairingPhase.PREPARED,
            NativeDevicePairingWireV1.unsignedRecordDigest(body, LocalDevicePairingPhase.PREPARED, null, null),
            5, 3, 4, 6, body.preparedHead.observation)
        val record = NativeDevicePairingRecordV1(body, LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED,
            unsignedDisposition = disposition, retirementEndorsement = SelfOwnedOctetsV1(ByteArray(64) { 3 }, 64))
        val bytes = NativeDevicePairingWireV1.retirementCertificate(record, SelfOwnedOctetsV1(byteArrayOf(1)))
        assertEquals(record, NativeDevicePairingWireV1.decodeRetirementCertificate(bytes).record)
        for (suffix in listOf("v1", "v2")) assertFailsWith<IllegalArgumentException> {
            NativeDevicePairingWireV1.decodeRetirementCertificate(outer(bytes,
                "original-known-unsigned-device-pairing-terminal-certificate-data/$suffix"))
        }
    }

    @Test fun completeReadmissionRootMessagesHaveFiniteCanonicalClassification() {
        val record = approved(body())
        SelfOwnedNativeCompanyLedgerWireV2.requireRootEndorsementMessage(NativeDevicePairingWireV1.endorsementMessage(record))
        val original = body()
        val disposition = NativeDevicePairingUnsignedDispositionV1(id(0x505), LocalDevicePairingPhase.PREPARED,
            NativeDevicePairingWireV1.unsignedRecordDigest(original, LocalDevicePairingPhase.PREPARED, null, null),
            5, 3, 4, 6, original.preparedHead.observation)
        val unsigned = NativeDevicePairingRecordV1(original, LocalDevicePairingPhase.UNSIGNED_RETIREMENT_SIGNING_INTENT,
            unsignedDisposition = disposition)
        SelfOwnedNativeCompanyLedgerWireV2.requireRootEndorsementMessage(NativeDevicePairingWireV1.retirementMessage(unsigned))
    }

    @Test fun readmissionRootDomainsCannotAuthorizePrefixesOldBodiesOrNoncanonicalMessages() {
        val canonical = NativeDevicePairingWireV1.endorsementMessage(approved(body()))
        val domain = "original-root-head-approved-one-device-pairing/v3"
        val old = NativeDevicePairingWireV1.endorsementMessage(approved(Data.body()))
        val invalid = listOf(
            selfOwnedEncode(domain) { },
            selfOwnedEncode(domain) { string(LocalDeviceReadmissionProfileV1.PURPOSE) },
            selfOwnedEncode(domain) { string(LocalDevicePairingProfileV2.PURPOSE) },
            outer(old, domain), canonical + byteArrayOf(0),
            outer(canonical, "original-root-head-approved-one-device-pairing/v4"),
            selfOwnedEncode("original-root-explicit-known-unsigned-device-pairing-disposition/v3") {
                string(LocalDeviceReadmissionProfileV1.UNSIGNED_RETIREMENT_PURPOSE)
            },
        )
        for (bytes in invalid) {
            val failure = assertFailsWith<SelfOwnedFailureV1> { SelfOwnedNativeCompanyLedgerWireV2.requireRootEndorsementMessage(bytes) }
            assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, failure.reason)
        }
    }
}
