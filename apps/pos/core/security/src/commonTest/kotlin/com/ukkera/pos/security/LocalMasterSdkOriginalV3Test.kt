package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs

class LocalMasterSdkOriginalV3Test {

    @Test
    fun roundTripsCanonicalIosMasterSdkOriginalViaUnifiedDecoder() {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val coords = SelfOwnedAllocationCoordinatesV1(
            allocationId = DomainId.random(),
            scope = scope,
            installationId = DomainId.random(),
            assignmentId = DomainId.random(),
            deviceId = DomainId.random(),
            storageInstanceId = DomainId.random(),
            storageKeyId = DomainId.random(),
            pepperKeyId = DomainId.random(),
            targetSigningKeyId = DomainId.random(),
            firstActorId = DomainId.random(),
        )
        val pubPoint = ByteArray(65).also { it[0] = 0x04; for (i in 1..64) it[i] = (i and 0xff).toByte() }
        val allocation = OriginalAllocationCommitmentV2(
            coordinates = coords,
            originalNativeBindingDigest = sha256("binding".encodeToByteArray()),
            p1RootDocumentDigest = sha256("root".encodeToByteArray()),
            p1DelegationDigest = sha256("del".encodeToByteArray()),
            p1PreparationDigest = sha256("prep".encodeToByteArray()),
            targetPublicKey = pubPoint,
        )
        val iosTarget = SelfOwnedIosInstalledTargetBindingV1(
            SelfOwnedIosActiveAppIdentityV2(
                bundleIdentifier = "com.ukkera.pos.local",
                appIdGroup = "TESTTEAM01.com.ukkera.pos.local",
            ),
        )
        val appId = LocalMasterSdkProfileV1.appId(scope)
        val peerId = PeerId("p2id2-aaaqeayeaudaocajbifqydiob4ibceqtcqkrmfyydenbwha5dypq")
        val fingerprint = PeerFingerprint("p2f1-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
        val qr = "p2pkit:v2:p2a1-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa:p2f1-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val acqId = DomainId.random()

        val captured = LocalMasterSdkOriginalV3.capture(
            originalAcquisitionId = acqId,
            allocation = allocation,
            installedTarget = iosTarget,
            appId = appId,
            peerId = peerId,
            fingerprint = fingerprint,
            pairingQr = qr,
            exactDeviceName = "Master ${coords.deviceId.value}",
        )
        assertEquals(3, captured.formatVersion)
        assertEquals(LocalMasterSdkProfileV1, captured.compositionProfile)

        val wire = captured.copyWireBytes()
        val decoded = LocalMasterSdkOriginal.decode(wire)
        val decodedV3 = assertIs<LocalMasterSdkOriginalV3>(decoded)
        assertEquals(captured.descriptorDigest, decodedV3.descriptorDigest)
        assertEquals(captured.appId, decodedV3.appId)
        assertEquals(captured.peerId, decodedV3.peerId)
        assertEquals(captured.fingerprint, decodedV3.fingerprint)
        assertEquals(captured.installedTarget.target, decodedV3.installedTarget.target)
        assertContentEquals(wire, decodedV3.copyWireBytes())

        // Tampered domain header, truncated frame, or illegal control byte must fail closed.
        val tamperedHeader = wire.copyOf().also { it[0] = (it[0].toInt() xor 0x01).toByte() }
        assertFails { LocalMasterSdkOriginal.decode(tamperedHeader) }
        val truncated = wire.copyOf(wire.size - 1)
        assertFails { LocalMasterSdkOriginal.decode(truncated) }
        val illegalControl = wire.copyOf().also { it[it.lastIndex] = 0x00 }
        assertFails { LocalMasterSdkOriginal.decode(illegalControl) }
    }
}
