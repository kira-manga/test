package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.UnavailableRetailJournalParticipantsSource
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.*
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

/** Self-authored, NOT independent. RTN v1.0.0: actual native/SDK/Room trust
 * projection, not an SDK callback, employee grant, socket or installed-OS test.
 * Inputs frozen in qa/pos/rpc-readmission-trust-native-supporting-v1.json. */
class DeviceReadmissionRpcTrustNativeSupportingTest {
    @Test fun repeatedOriginalReinstatementProjectsOnlyCurrentNativeTipThroughCold() = runBlocking {
        withTimeout(360_000L) {
            val f = DeviceReadmissionNativeEffectsSupportingTest.Fixture("rpc-trust-reinstate")
            try {
                f.install()
                val target = f.target("original")
                val sdk = target.acquireSdkIdentity(f.masterSdk.appId, "Synthetic trust reinstatement")
                val first = f.initial(target, sdk)
                f.apply(first); f.importApproval(target, first)
                assertPins(f.master.service, f.masterSdk.appId, setOf(sdk.fingerprint))
                f.withdraw(sdk.target.admission.deviceId, Revision(0))
                assertPins(f.master.service, f.masterSdk.appId, emptySet())
                val second = f.readmission(target, sdk.target.admission.deviceId, sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
                f.apply(second); f.importApproval(target, second)
                assertPins(f.master.service, f.masterSdk.appId, setOf(sdk.fingerprint))
                f.withdraw(sdk.target.admission.deviceId, Revision(2))
                assertPins(f.master.service, f.masterSdk.appId, emptySet())
                val third = f.readmission(target, sdk.target.admission.deviceId, sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
                f.apply(third); f.importApproval(target, third)
                assertPins(f.master.service, f.masterSdk.appId, setOf(sdk.fingerprint))
                val trust = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterRpcTrust>>(
                    f.original().acquireRpcHostTrust()).value
                assertFailsWith<LocalMasterRpcTrustSetChanged> { trust.assertCurrentHostClients(f.masterSdk.appId, emptySet()) }
                assertPins(f.master.service, f.masterSdk.appId, setOf(sdk.fingerprint))
                cold(f, listOf(first, second, third), setOf(sdk.fingerprint))
                println("RTN01 exact r0/r1/r2/r3/r4 pins/originals/cold PASS; retained at ${f.root}")
            } finally { f.close() }
        }
    }

    @Test fun replacementProjectsNewDeviceWithoutRevivingOldOriginalThroughCold() = runBlocking {
        withTimeout(360_000L) {
            val f = DeviceReadmissionNativeEffectsSupportingTest.Fixture("rpc-trust-replace")
            try {
                f.install()
                val old = f.target("original")
                val a = old.acquireSdkIdentity(f.masterSdk.appId, "Synthetic replaced trust")
                val first = f.initial(old, a)
                f.apply(first); f.importApproval(old, first)
                f.withdraw(a.target.admission.deviceId, Revision(0))
                val target = f.target("replacement")
                val b = target.acquireSdkIdentity(f.masterSdk.appId, "Synthetic replacement trust")
                assertNotEquals(a.fingerprint, b.fingerprint)
                val second = f.readmission(target, a.target.admission.deviceId, b, LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
                f.apply(second); f.importApproval(target, second)
                f.apply(first); f.apply(second); f.apply(second)
                assertPins(f.master.service, f.masterSdk.appId, setOf(b.fingerprint))
                cold(f, listOf(first, second), setOf(b.fingerprint))
                println("RTN02 replacement/old remains withdrawn/pins/exact originals/cold PASS; retained at ${f.root}")
            } finally { f.close() }
        }
    }

    private suspend fun assertPins(service: AndroidSelfOwnedMasterService, app: AppId, expected: Set<PeerFingerprint>) {
        val client = service.originalLocalClient()
        val before = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
            service.readDeviceAdmissionDataForReadmission(client)).value
        val trust = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterRpcTrust>>(client.acquireRpcHostTrust()).value
        assertEquals(expected, trust.loadCurrentHostClients(app))
        val after = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
            service.readDeviceAdmissionDataForReadmission(client)).value
        assertEquals(before.originalRecordDigest, after.originalRecordDigest)
        assertEquals(before.admissions.map { it.deviceId to it.revision }, after.admissions.map { it.deviceId to it.revision })
    }

    private suspend fun cold(f: DeviceReadmissionNativeEffectsSupportingTest.Fixture,
        approvals: List<LocalDevicePairingApproval>, expected: Set<PeerFingerprint>) {
        f.master.close()
        val opened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(
            LanLinuxOriginalOs(f.root.resolve("master")), SelfOwnedNativeProfileV1.LIVE))
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            opened.context.readOriginalBusinessPublications()).value
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = UnavailableRetailJournalParticipantsSource, nativePublications = publications)
        val service = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(f.master.factory.fromOriginalContext(opened.context,
            registry.commands, registry.reads, UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports,
            registry.stockProjection, registry.historyProducer)).service
        try {
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
            val client = service.originalLocalClient()
            for (approval in approvals) assertEquals(approval.requested.request.requestId,
                assertIs<LocalCredentialAdministrationResult.Applied>(client.admitOriginalDevice(approval)).eventId)
            assertPins(service, f.masterSdk.appId, expected)
            val trust = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterRpcTrust>>(client.acquireRpcHostTrust()).value
            assertFails { trust.loadCurrentHostClients(AppId(f.masterSdk.appId.value + ".foreign")) }
        } finally { assertTrue(service.quiesceAndClose()) }
    }
}
