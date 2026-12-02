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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

/** Self-authored, NOT independent; NDR-FRESH-NATIVE-APPROVAL v1.0.0.
 * Genuine native/SDK/Room/head ceremony on Linux SOFTWARE custody. Explicit replacement
 * preparation/approval only; no readmission consumption or old-session restoration. */
class DeviceReadmissionFreshApprovalSupportingTest {
    @Test fun actualReplacementUsesFreshSourcePossessionAndHeadApprovalWithoutAdmissionEffects() = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-readmission-approval-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("NDR-FRESH-NATIVE-APPROVAL v1.0.0 SOFTWARE originals retained at $root")
            for (role in listOf("master", "original", "replacement")) LanProcessNativeSupport.privateDirectory(root.resolve(role))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            var oldTarget: DesktopClientTargetHandle? = null
            var newTarget: DesktopClientTargetHandle? = null
            try {
                master.installAndOpen(administrativeOwnerActions = setOf(SecurityAction.DEVICE_ADMINISTRATION))
                val original = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    original.recoverRpcMasterOriginal()).value
                val old = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(
                    LanLinuxClientTargetPlatform(root.resolve("original")), master.coordinates.scope, setOf("POS_CLIENT")))
                    .also { oldTarget = it }
                val sdk = old.acquireSdkIdentity(masterSdk.appId, "Synthetic original readmission approval target")
                val prepared = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareSdkBoundDevicePairing(DomainId.random(), sdk)).value
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(prepared, old.respond(prepared.challenge))).value
                val previous = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(previous))
                old.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(previous))
                master.withOwner { endpoint, credentials ->
                    assertIs<LocalCredentialAdministrationResult.Applied>(assertIs<LocalMasterEndpoint>(endpoint)
                        .revokeDevice(credentials, DomainId.random(), sdk.target.admission.deviceId, Revision(0)))
                }
                old.close(); oldTarget = null // Preserve all original files, release only actual custody.
                val next = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(
                    LanLinuxClientTargetPlatform(root.resolve("replacement")), master.coordinates.scope, setOf("POS_CLIENT")))
                    .also { newTarget = it }
                val nextSdk = next.acquireSdkIdentity(masterSdk.appId, "Synthetic distinct replacement approval target")
                val input = assertIs<LocalCompanyAuthorityResult.Value<LocalDeviceReadmissionDefinitionV1>>(
                    master.service.prepareDeviceReadmissionData(original, DomainId.random(), sdk.target.admission.deviceId,
                        nextSdk, LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)).value
                val readBefore = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                val references = assertIs<LocalCompanyAuthorityResult.Value<List<LocalDevicePairingReference>>>(
                    original.retainedDevicePairings()).value
                val before = input.previousOriginal
                val corruptOrigin = LocalDeviceReadmissionOriginV1.capture(before.originalActionId, before.originalRequestId,
                    PayloadDigest("f".repeat(64)), before.admission, before.sdkIdentity, before.masterSdkOriginal)
                val corrupt = LocalDeviceReadmissionDefinitionV1.capture(input.request.requestId, input.mode, corruptOrigin,
                    input.retiredAdmission, input.sdkIdentity, input.retainedAdmissions)
                assertIs<LocalCompanyAuthorityResult.Unavailable>(master.service.prepareDeviceReadmission(original, corrupt))
                assertEquals(references, assertIs<LocalCompanyAuthorityResult.Value<List<LocalDevicePairingReference>>>(
                    original.retainedDevicePairings()).value)

                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    master.service.prepareDeviceReadmission(original, input)).value
                assertEquals(LocalDeviceReadmissionProfileV1.PURPOSE, action.purpose)
                assertEquals(previous.originalActionId, action.requested.readmission?.previousOriginal?.originalActionId)
                val possession = next.respond(action.challenge)
                val targetProved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(action, possession)).value
                val approved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(targetProved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertEquals(LocalDeviceReadmissionProfileV1.PURPOSE, approved.purpose)
                assertNotEquals(previous.authorityDigest, approved.authorityDigest)
                val imported = next.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approved))
                assertEquals(approved.originalActionId, imported.originalPairingActionId)
                assertEquals(approved.authorityDigest, imported.approvalCertificateDigest)
                val after = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                assertEquals(readBefore.originalRecordDigest, after.originalRecordDigest)
                assertEquals(2, after.admissions.size)
                assertFalse(after.admissions.single { it.deviceId == sdk.target.admission.deviceId }.admitted)
                assertEquals(Revision(1), after.admissions.single { it.deviceId == sdk.target.admission.deviceId }.revision)
                assertFalse(after.admissions.any { it.deviceId == nextSdk.target.admission.deviceId })
            } finally { try { newTarget?.close() } finally { try { oldTarget?.close() } finally { master.close() } } }
            println("NDR-FRESH-NATIVE-APPROVAL confirmed all closes; original remains withdrawn; no admission effect at $root")
        }
    }
}
