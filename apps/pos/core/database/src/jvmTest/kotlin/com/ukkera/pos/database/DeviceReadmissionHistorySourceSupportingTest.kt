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
import kotlin.test.assertIs

/** Self-authored, NOT independent; NDR-CURRENT-HISTORY-SOURCE v1.0.0.
 * Real native provisioner/head/SDK/Room/history, Linux SOFTWARE custody. A complete
 * source scan is not readmission consent, target possession or a storage permit. */
class DeviceReadmissionHistorySourceSupportingTest {
    @Test fun currentOriginalAdmissionAndWithdrawalAreFullyScannedOnTheOwningConnection() = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-readmission-history-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("NDR-CURRENT-HISTORY-SOURCE v1.0.0 SOFTWARE originals retained at $root")
            for (role in listOf("master", "client")) LanProcessNativeSupport.privateDirectory(root.resolve(role))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            var target: DesktopClientTargetHandle? = null
            try {
                master.installAndOpen(administrativeOwnerActions = setOf(SecurityAction.DEVICE_ADMINISTRATION))
                val original = master.service.originalLocalClient()
                suspend fun qualify(): OriginalNativeHistorySnapshot =
                    assertIs<LocalCompanyAuthorityResult.Value<OriginalNativeHistorySnapshot>>(
                        master.service.qualifyDeviceReadmissionHistorySource(original)).value
                val initial = qualify()
                assertEquals(1L, initial.record.parent?.historySequence)
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    original.recoverRpcMasterOriginal()).value
                val active = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(
                    LanLinuxClientTargetPlatform(root.resolve("client")), master.coordinates.scope, setOf("POS_CLIENT")))
                    .also { target = it }
                val sdk = active.acquireSdkIdentity(masterSdk.appId, "Synthetic current history source target")
                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareSdkBoundDevicePairing(DomainId.random(), sdk)).value
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(action, active.respond(action.challenge))).value
                val approved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(approved))
                active.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approved))
                val admitted = qualify()
                assertEquals(2L, admitted.record.parent?.historySequence)
                master.withOwner { endpoint, credentials ->
                    assertIs<LocalCredentialAdministrationResult.Applied>(assertIs<LocalMasterEndpoint>(endpoint)
                        .revokeDevice(credentials, DomainId.random(), sdk.target.admission.deviceId, Revision(0)))
                }
                val before = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                val withdrawn = qualify()
                assertEquals(before.originalRecordDigest, withdrawn.recordDigest)
                val repeated = qualify()
                assertEquals(withdrawn.recordDigest, repeated.recordDigest)
                assertEquals(withdrawn.record.parent, repeated.record.parent)
                val after = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                assertEquals(before.originalRecordDigest, after.originalRecordDigest)
                assertEquals(Revision(1), after.admissions.single { it.deviceId == sdk.target.admission.deviceId }.revision)
                assertEquals(false, after.admissions.single { it.deviceId == sdk.target.admission.deviceId }.admitted)
            } finally { try { target?.close() } finally { master.close() } }
            println("NDR-CURRENT-HISTORY-SOURCE actual target/Master close; no readmission or effect; retained at $root")
        }
    }
}
