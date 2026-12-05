package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

/** Self-authored, NOT independent; RUI02-RETAINED-REFERENCE v1.0.0.
 * Actual native/SDK/Room/head ceremony with persistent Linux SOFTWARE custody.
 * RUI02 supporting expectations frozen before execution. Actual preparation/approval/reopen
 * only; approval must not apply admission or restore sessions. This is not a Client/UI/TCP test. */
class ReadmissionRetainedReferenceNativeSupportingTest {
    private fun snapshots(root: Path): Map<String, List<Byte>> = Files.walk(root).use { paths ->
        paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }.toList().associate { path ->
            root.relativize(path).toString() to MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).toList()
        }
    }
    private fun import(target: DesktopDevicePairingTarget, approval: LocalDevicePairingApproval): LocalDevicePairingApprovedMaster {
        val transfer = LocalDevicePairingMasterTransfer.capture(approval)
        val certificate = transfer.copyAuthorityCertificate(); val root = transfer.copyRootAnnouncement()
        return try { target.importApprovedMaster(certificate, root) } finally { certificate.fill(0); root.fill(0) }
    }

    @Test fun exactImportedReferenceSurvivesReadmissionWithoutRetargetingCredentialOriginal() = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-readmission-retained-reference-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("RUI02-RETAINED-REFERENCE v1.0.0 SOFTWARE originals retained at $root")
            for (role in listOf("master", "original")) LanProcessNativeSupport.privateDirectory(root.resolve(role))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            val platform = LanLinuxClientTargetPlatform(root.resolve("original"))
            var held: DesktopDevicePairingTarget? = null
            try {
                master.installAndOpen(administrativeOwnerActions = setOf(SecurityAction.DEVICE_ADMINISTRATION))
                val original = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(original.recoverRpcMasterOriginal()).value
                val target = DesktopDevicePairingTarget.prepareNew(platform, master.coordinates.scope, setOf("POS_CLIENT")).also { held = it }
                val sdk = target.acquireSdkIdentity(masterSdk.appId, "Synthetic same-original readmission target")
                val prepared = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareSdkBoundDevicePairing(DomainId.random(), sdk)).value
                val firstPossession = target.respond(prepared.challenge)
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(prepared, firstPossession)).value
                val first = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(first))
                val importedFirst = import(target, first)
                val originalTarget = target.original()
                assertEquals(originalTarget, target.recoverApprovedReference(first.originalActionId))
                master.withOwner { endpoint, credentials ->
                    assertIs<LocalCredentialAdministrationResult.Applied>(assertIs<LocalMasterEndpoint>(endpoint)
                        .revokeDevice(credentials, DomainId.random(), sdk.target.admission.deviceId, Revision(0)))
                }
                val before = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                val input = assertIs<LocalCompanyAuthorityResult.Value<LocalDeviceReadmissionDefinitionV1>>(
                    master.service.prepareDeviceReadmissionData(original, DomainId.random(), sdk.target.admission.deviceId,
                        sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)).value
                assertEquals(Revision(2), input.admission.revision)
                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    master.service.prepareDeviceReadmission(original, input)).value
                val oldSnapshots = snapshots(platform.parentDirectory())
                assertFails { target.respond(action.challenge) } // Old ordinary response cannot retarget an imported slot.
                assertEquals(oldSnapshots, snapshots(platform.parentDirectory()))
                val possession = target.respondReadmission(action.challenge)
                assertNotEquals(originalTarget.originalResponseId, target.original().originalResponseId)
                assertEquals(originalTarget.keyId, target.original().keyId)
                assertContentEquals(firstPossession.copyWireBytes(), target.recoverPossession(first.originalActionId).copyWireBytes())
                val afterResponse = snapshots(platform.parentDirectory())
                assertContentEquals(possession.copyWireBytes(), target.respondReadmission(action.challenge).copyWireBytes())
                assertEquals(afterResponse, snapshots(platform.parentDirectory()))
                val targetProved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(action, possession)).value
                val second = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(targetProved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                val importedSecond = import(target, second)
                assertNotEquals(importedFirst.approvalCertificateDigest, importedSecond.approvalCertificateDigest)
                val latest = target.original()
                val complete = snapshots(platform.parentDirectory())
                assertEquals(originalTarget, target.recoverApprovedReference(first.originalActionId))
                assertEquals(latest, target.recoverApprovedReference(second.originalActionId))
                assertEquals(latest, target.original(), "Reading old approval must not change current allocation")
                assertFails { target.recoverApprovedReference(DomainId.random()) }
                assertEquals(latest, target.original())
                assertEquals(complete, snapshots(platform.parentDirectory()))
                for ((name, digest) in oldSnapshots) assertEquals(digest, complete[name], "Old target snapshot changed: $name")
                target.close(); held = null
                val reopened = DesktopDevicePairingTarget.openExisting(platform).also { held = it }
                assertContentEquals(sdk.copyWireBytes(), reopened.recoverSdkIdentity().copyWireBytes())
                assertEquals(originalTarget.keyId, reopened.original().keyId)
                assertEquals(importedFirst.approvalCertificateDigest, reopened.recoverApprovedMaster(first.originalActionId).approvalCertificateDigest)
                assertEquals(importedSecond.approvalCertificateDigest, reopened.recoverApprovedMaster(second.originalActionId).approvalCertificateDigest)
                assertContentEquals(firstPossession.copyWireBytes(), reopened.recoverPossession(first.originalActionId).copyWireBytes())
                assertContentEquals(possession.copyWireBytes(), reopened.recoverPossession(second.originalActionId).copyWireBytes())
                assertEquals(originalTarget, reopened.recoverApprovedReference(first.originalActionId))
                assertEquals(latest, reopened.recoverApprovedReference(second.originalActionId))
                assertEquals(latest, reopened.original())
                assertEquals(complete, snapshots(platform.parentDirectory()))
                val after = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    master.service.readDeviceAdmissionDataForReadmission(original)).value
                assertEquals(before.originalRecordDigest, after.originalRecordDigest)
                assertEquals(2, after.admissions.size)
                val withdrawn = after.admissions.single { it.deviceId == sdk.target.admission.deviceId }
                assertFalse(withdrawn.admitted); assertEquals(Revision(1), withdrawn.revision)
            } finally { try { held?.close() } finally { master.close() } }
            println("NDR-SAME-ORIGINAL-RESPONSE confirmed existing-only reopen/all closes; both originals retained, no admission effects at $root")
        }
    }
}
