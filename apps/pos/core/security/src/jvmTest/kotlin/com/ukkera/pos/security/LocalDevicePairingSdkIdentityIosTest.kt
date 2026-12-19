package com.ukkera.pos.security

import com.ukkera.pos.security.independent.sdkassociationv1.FrozenNativeSdkAssociationV1
import com.ukkera.pos.security.independent.sdkassociationv1.captureOriginalIdentity
import com.ukkera.pos.security.independent.sdkassociationv1.text
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class LocalDevicePairingSdkIdentityIosTest {
    private val iosApp = SelfOwnedIosActiveAppIdentityV2(
        bundleIdentifier = "com.ukkera.pos.local",
        appIdGroup = "TEAM123456.com.ukkera.pos.local",
    )

    private fun captureIosIdentity(
        installed: SelfOwnedIosActiveAppIdentityV2 = iosApp,
    ): LocalDevicePairingSdkIdentityV2 {
        val android = captureOriginalIdentity()
        val o = FrozenNativeSdkAssociationV1.original
        return LocalDevicePairingSdkIdentityV2.captureIos(
            originalAcquisitionId = android.originalAcquisitionId,
            originalPreparationId = android.originalPreparationId,
            target = android.target,
            installedApplication = installed,
            appId = AppId(o.text("sdk_app_id")),
            peerId = PeerId(o.text("sdk_peer_id")),
            fingerprint = PeerFingerprint(o.text("sdk_fingerprint")),
            pairingQr = o.text("sdk_pairing_qr"),
        )
    }

    @Test
    fun iosActiveAppSdkIdentityRoundTripsAndPreservesInstalledApplication() {
        val value = captureIosIdentity()
        val decoded = LocalDevicePairingSdkIdentityV2.decode(value.copyWireBytes())
        assertContentEquals(value.copyWireBytes(), decoded.copyWireBytes())
        assertEquals(iosApp, decoded.installedApplication)
        assertFailsWith<IllegalStateException> { decoded.nativeApplication }
    }

    @Test
    fun iosAndAndroidAndWindowsSdkIdentitiesHaveDistinctDigests() {
        val android = captureOriginalIdentity()
        val ios = captureIosIdentity()
        val o = FrozenNativeSdkAssociationV1.original
        val windows = LocalDevicePairingSdkIdentityV2.captureDesktop(
            originalAcquisitionId = android.originalAcquisitionId,
            originalPreparationId = android.originalPreparationId,
            target = android.target,
            installedApplication = SelfOwnedWindowsPackagedAppIdentityV2(
                "Ukkera.POS.Test_n9kkbga0qmnm6",
                "Ukkera.POS.Test_n9kkbga0qmnm6!UkkeraPOS",
            ),
            appId = AppId(o.text("sdk_app_id")),
            peerId = PeerId(o.text("sdk_peer_id")),
            fingerprint = PeerFingerprint(o.text("sdk_fingerprint")),
            pairingQr = o.text("sdk_pairing_qr"),
        )
        assertNotEquals(android.descriptorDigest, ios.descriptorDigest)
        assertNotEquals(windows.descriptorDigest, ios.descriptorDigest)
    }

    @Test
    fun serviceIdentitiesRemainRefused() {
        val android = captureOriginalIdentity()
        val o = FrozenNativeSdkAssociationV1.original
        val serviceIdentities = listOf(
            SelfOwnedWindowsServiceIdentityV2("S-1-5-80-1-2-3-4-5", "S-1-5-19"),
            SelfOwnedWindowsPackagedServiceIdentityV2(
                "Ukkera.POS.Test_n9kkbga0qmnm6",
                "Ukkera.POS.Test_n9kkbga0qmnm6!UkkeraPOS",
                "S-1-5-80-1-2-3-4-5",
                "S-1-5-19",
            ),
            SelfOwnedMacServiceIdentityV2("com.ukkera.pos.master", "TEAM123456", "a".repeat(64)),
            SelfOwnedLinuxServiceIdentityV2("com.ukkera.pos.master.linux", 1000),
        )
        for (service in serviceIdentities) {
            assertFailsWith<IllegalArgumentException> {
                LocalDevicePairingSdkIdentityV2.captureDesktop(
                    originalAcquisitionId = android.originalAcquisitionId,
                    originalPreparationId = android.originalPreparationId,
                    target = android.target,
                    installedApplication = service,
                    appId = AppId(o.text("sdk_app_id")),
                    peerId = PeerId(o.text("sdk_peer_id")),
                    fingerprint = PeerFingerprint(o.text("sdk_fingerprint")),
                    pairingQr = o.text("sdk_pairing_qr"),
                )
            }
        }
    }
}
