package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

/** Self-authored, NOT independent; NDR-ORIGIN-DATA v1.0.0. Actual native original,
 * protected authentication and revocation on Linux SOFTWARE custody. Only selection
 * of review DATA; no fresh readmission approval, permit, effect or whole-case claim. */
class DeviceReadmissionOriginDataSupportingTest {
    @Test fun actualWithdrawnOriginalSuppliesReviewDataWithoutCreatingAnAdmission() = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-readmission-origin-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("NDR-ORIGIN-DATA v1.0.0 SOFTWARE evidence retained at $root")
            for (name in listOf("master", "client", "replacement")) LanProcessNativeSupport.privateDirectory(root.resolve(name))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            var target: DesktopClientTargetHandle? = null
            var replacement: DesktopClientTargetHandle? = null
            try {
                master.installAndOpen(administrativeOwnerActions = setOf(SecurityAction.DEVICE_ADMINISTRATION))
                val original = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    original.recoverRpcMasterOriginal()).value
                val active = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(
                    LanLinuxClientTargetPlatform(root.resolve("client")), master.coordinates.scope, setOf("POS_CLIENT")))
                    .also { target = it }
                val sdk = active.acquireSdkIdentity(masterSdk.appId, "Synthetic original readmission target")
                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareSdkBoundDevicePairing(DomainId.random(), sdk)).value
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(action, active.respond(action.challenge))).value
                val approved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(approved))
                active.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approved))
                val device = sdk.target.admission.deviceId
                assertIs<LocalCompanyAuthorityResult.Unavailable>(master.service.prepareDeviceReadmissionData(
                    original, DomainId.random(), device, sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL))

                master.withOwner { endpoint, credentials ->
                    assertIs<LocalCredentialAdministrationResult.Applied>(assertIs<LocalMasterEndpoint>(endpoint)
                        .revokeDevice(credentials, DomainId.random(), device, Revision(0)))
                }
                val withdrawn = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                val before = withdrawn.admissions.single { it.deviceId == device }
                assertFalse(before.admitted); assertEquals(Revision(1), before.revision)
                val request = DomainId.random()
                val data = assertIs<LocalCompanyAuthorityResult.Value<LocalDeviceReadmissionDefinitionV1>>(
                    master.service.prepareDeviceReadmissionData(original, request, device, sdk,
                        LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)).value
                assertEquals(action.originalActionId, data.previousOriginal.originalActionId)
                assertEquals(action.requested.request.requestId, data.previousOriginal.originalRequestId)
                assertEquals(approved.authorityDigest, data.previousOriginal.authorityDigest)
                assertContentEquals(sdk.copyWireBytes(), data.previousOriginal.sdkIdentity.copyWireBytes())
                assertContentEquals(masterSdk.copyWireBytes(), data.masterSdkOriginal.copyWireBytes())
                assertEquals(Revision(2), data.admission.revision)
                assertEquals(device, data.admission.deviceId)
                val replay = assertIs<LocalCompanyAuthorityResult.Value<LocalDeviceReadmissionDefinitionV1>>(
                    master.service.prepareDeviceReadmissionData(original, request, device, sdk,
                        LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)).value
                assertContentEquals(data.copyWireBytes(), replay.copyWireBytes())

                active.close(); target = null // Known close; old original files remain in place.
                val successor = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(
                    LanLinuxClientTargetPlatform(root.resolve("replacement")), master.coordinates.scope, setOf("POS_CLIENT")))
                    .also { replacement = it }
                val nextSdk = successor.acquireSdkIdentity(masterSdk.appId, "Synthetic distinct replacement target")
                assertIs<LocalCompanyAuthorityResult.Unavailable>(master.service.prepareDeviceReadmissionData(original,
                    DomainId.random(), device, nextSdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL))
                val next = assertIs<LocalCompanyAuthorityResult.Value<LocalDeviceReadmissionDefinitionV1>>(
                    master.service.prepareDeviceReadmissionData(original, DomainId.random(), device, nextSdk,
                        LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)).value
                assertEquals(Revision(0), next.admission.revision)
                assertNotEquals(device, next.admission.deviceId)
                assertFalse(next.retainedAdmissions.single { it.deviceId == device }.admitted)
                val after = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                assertEquals(withdrawn.originalRecordDigest, after.originalRecordDigest)
                assertEquals(2, after.admissions.size)
                assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(before),
                    LocalDeviceAdmissionPlaintextCodecV1.encode(after.admissions.single { it.deviceId == device }))
            } finally {
                try { replacement?.close() } finally { try { target?.close() } finally { master.close() } }
            }
            println("NDR-ORIGIN-DATA confirmed close; no new admission or permission; originals retained at $root")
        }
    }
}
