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
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/** Self-authored, NOT independent; NDR-DATA v1.0.0. Production owner/Room/native
 * key operations on actual Linux files using explicit SOFTWARE OS/key stand-ins.
 * No new readmission, history-origin qualification, TCP or installed-device pass. */
class DeviceAdmissionNativeReadSupportingTest {
    @Test fun actualNativeReaderObservesOnlyTheGenuinelyCommittedCensus() = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-admission-read-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("NDR-DATA v1.0.0 SOFTWARE original evidence retained at $root")
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client"))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            var target: DesktopClientTargetHandle? = null
            try {
                master.installAndOpen()
                val original = master.service.originalLocalClient()
                val first = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                val initial = first.admissions.single()
                assertEquals(master.coordinates.deviceId, initial.deviceId)
                assertEquals(master.coordinates.scope, initial.scope)
                assertEquals(Revision(0), initial.revision); assertTrue(initial.admitted)

                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    original.recoverRpcMasterOriginal()).value
                val platform = LanLinuxClientTargetPlatform(root.resolve("client"))
                val active = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(platform,
                    master.coordinates.scope, setOf("POS_CLIENT"))).also { target = it }
                val sdk = active.acquireSdkIdentity(masterSdk.appId, "Synthetic admission read target")
                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareSdkBoundDevicePairing(DomainId.random(), sdk)).value
                val proof = active.respond(action.challenge)
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(action, proof)).value
                val approval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(approval))
                val imported = active.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approval))
                assertEquals(sdk.target.admission.deviceId, imported.targetDeviceId)

                val second = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                assertNotEquals(first.originalRecordDigest, second.originalRecordDigest)
                assertEquals(2, second.admissions.size)
                val observed = second.admissions.single { it.deviceId == sdk.target.admission.deviceId }
                assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(sdk.target.admission),
                    LocalDeviceAdmissionPlaintextCodecV1.encode(observed))
                assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(initial),
                    LocalDeviceAdmissionPlaintextCodecV1.encode(second.admissions.single { it.deviceId == initial.deviceId }))

                val third = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                assertNotSame(second, third)
                assertEquals(second.originalRecordDigest, third.originalRecordDigest)
                assertEquals(second.admissions.map { it.deviceId }, third.admissions.map { it.deviceId })
                second.admissions.zip(third.admissions).forEach { (a, b) ->
                    assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(a),
                        LocalDeviceAdmissionPlaintextCodecV1.encode(b))
                }
                assertEquals("NativeDeviceAdmissionReadV1([REDACTED])", third.toString())
            } finally {
                try { target?.close() } finally { master.close() }
            }
            println("NDR-DATA confirmed target/Master close; native source/original/software evidence retained at $root")
        }
    }
}
