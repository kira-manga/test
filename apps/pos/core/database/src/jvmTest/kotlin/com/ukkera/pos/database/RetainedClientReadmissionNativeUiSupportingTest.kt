package com.ukkera.pos.database

import com.ukkera.pos.app.gateway.setup.*
import com.ukkera.pos.app.setup.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.test.*

/** Self-authored, NOT independent; RUI02/RUI06 v1.0.0 supporting native UI composition.
 * Actual production coordinator/Desktop Client adapter, native/SDK target, Master/Room/head,
 * persistent Linux SOFTWARE custody and real forced intent files. No RPC or financial claim. */
class RetainedClientReadmissionNativeUiSupportingTest {
    private class Documents : LocalSetupPairingDocuments {
        var incoming: Pair<LocalSetupPairingDocumentKind, ByteArray>? = null
        var outgoing: Pair<LocalSetupPairingDocumentKind, ByteArray>? = null
        override suspend fun importDocument(kind: LocalSetupPairingDocumentKind, isCurrent: () -> Boolean): LocalSetupPairingDocumentImportResult {
            check(isCurrent()); val selected = checkNotNull(incoming); check(selected.first == kind)
            incoming = null
            return LocalSetupPairingDocumentImportResult.Completed(kind, selected.second)
        }
        override suspend fun exportDocument(kind: LocalSetupPairingDocumentKind, bytes: ByteArray,
            isCurrent: () -> Boolean): LocalSetupPairingDocumentExportResult {
            check(isCurrent()); outgoing = kind to bytes.copyOf()
            return LocalSetupPairingDocumentExportResult.Completed
        }
    }
    private fun snapshots(root: Path): Map<String, List<Byte>> = Files.walk(root).use { paths ->
        paths.filter { Files.isRegularFile(it, java.nio.file.LinkOption.NOFOLLOW_LINKS) }.toList().associate {
            root.relativize(it).toString() to MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(it)).toList()
        }
    }
    private fun import(target: DesktopDevicePairingTarget, approval: LocalDevicePairingApproval): LocalDevicePairingApprovedMaster {
        val transfer = LocalDevicePairingMasterTransfer.capture(approval)
        val certificate = transfer.copyAuthorityCertificate(); val root = transfer.copyRootAnnouncement()
        return try { target.importApprovedMaster(certificate, root) } finally { certificate.fill(0); root.fill(0) }
    }
    private suspend fun idle(coordinator: LocalSetupCoordinator): LocalSetupView = withTimeout(30_000) {
        coordinator.state.first { it.work == null }
    }
    private suspend fun stage(coordinator: LocalSetupCoordinator, wanted: LocalSetupRetainedReadmissionStage): LocalSetupRetainedReadmissionView {
        val view = idle(coordinator)
        assertNull(view.problem, "Readmission UI refused at ${view.retainedReadmission?.stage}")
        return assertNotNull(view.retainedReadmission).also { assertEquals(wanted, it.stage) }
    }

    @Test fun realClientCoordinatorRetainsOriginalPairingThroughReadmissionAndExistingOnlyReopen() = runBlocking {
        withTimeout(240_000) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-readmission-client-ui-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("RUI-NATIVE-CLIENT v1.0.0 Linux SOFTWARE originals retained at $root")
            for (role in listOf("master", "original", "client-ui")) LanProcessNativeSupport.privateDirectory(root.resolve(role))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            val platform = LanLinuxClientTargetPlatform(root.resolve("original"))
            val storages = DesktopSetupStorages(root.resolve("client-ui"))
            val intents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster)
            val documents = Documents()
            var target: DesktopDevicePairingTarget? = null
            var coordinator: LocalSetupCoordinator? = null
            var nativeOpenCount = 0
            fun compose(): LocalSetupCoordinator {
                val services = DesktopLocalSetupNativeServices(DesktopClientSetupPlatform(
                    prepare = { _, _, _ -> error("Readmission must never create a target") },
                    openExisting = { _ -> nativeOpenCount++; DesktopClientTargetHandle(DesktopDevicePairingTarget.openExisting(platform)) },
                    journalStorage = { error("No credential/financial journal enrollment may run during readmission") },
                    identityStore = platform::identityStore,
                ), com.ukkera.pos.app.gateway.LocalClientPublication())
                return LocalSetupCoordinator(services, LocalEmployeeSetupIntents(storages.employee),
                    LocalMasterLaunchRecord(storages.launch), execution = DesktopLocalSetupExecution(),
                    beforeRetirement = { _, _ -> }, beforeClientHosting = {},
                    freshDevicePairingIntents = intents, pairingDocuments = documents)
            }
            try {
                master.installAndOpen(administrativeOwnerActions = setOf(SecurityAction.DEVICE_ADMINISTRATION))
                val original = master.service.originalLocalClient()
                val sdkMaster = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(original.recoverRpcMasterOriginal()).value
                val intentId = DomainId.random()
                val name = "Synthetic retained readmission UI Client"
                intents.beginTarget(intentId, master.coordinates.scope, setOf("POS_CLIENT"), sdkMaster.appId.value, name)
                intents.markTargetPreparation(intentId)
                val held = DesktopDevicePairingTarget.prepareNew(platform, master.coordinates.scope, setOf("POS_CLIENT")).also { target = it }
                intents.retainTargetReference(intentId, held.original())
                intents.markTargetSdkAttempt(intentId)
                val sdk = held.acquireSdkIdentity(sdkMaster.appId, name)
                intents.retainTargetSdkIdentity(intentId, sdk)
                val firstAction = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareSdkBoundDevicePairing(DomainId.random(), sdk)).value
                intents.markTargetResponse(intentId, firstAction.challenge)
                val firstPossession = held.respond(firstAction.challenge)
                intents.retainTargetPossession(intentId, firstPossession)
                val firstProved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(firstAction, firstPossession)).value
                val firstApproval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(firstProved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(firstApproval))
                import(held, firstApproval)
                val originalReference = held.original()
                val oldNative = snapshots(platform.parentDirectory())
                val oldIntents = intents.target()
                held.close(); target = null
                master.withOwner { endpoint, credentials ->
                    assertIs<LocalCredentialAdministrationResult.Applied>(assertIs<LocalMasterEndpoint>(endpoint)
                        .revokeDevice(credentials, DomainId.random(), sdk.target.admission.deviceId, Revision(0)))
                }
                val controller = compose().also { coordinator = it }
                controller.openRetainedClientReadmission()
                stage(controller, LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE)
                assertEquals(1, nativeOpenCount)
                val input = assertIs<LocalCompanyAuthorityResult.Value<LocalDeviceReadmissionDefinitionV1>>(
                    original.prepareDeviceReadmissionData(DomainId.random(), sdk.target.admission.deviceId, sdk,
                        LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)).value
                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.prepareDeviceReadmission(input)).value
                documents.incoming = LocalSetupPairingDocumentKind.CHALLENGE to action.challenge.copyWireBytes()
                controller.importRetainedReadmissionDocument(stage(controller, LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE).reviewId,
                    LocalSetupPairingDocumentKind.CHALLENGE)
                controller.respondRetainedReadmission(stage(controller, LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW).reviewId)
                val ready = stage(controller, LocalSetupRetainedReadmissionStage.POSSESSION_READY)
                controller.exportRetainedReadmissionPossession(ready.reviewId)
                stage(controller, LocalSetupRetainedReadmissionStage.POSSESSION_READY)
                val exported = assertNotNull(documents.outgoing)
                assertEquals(LocalSetupPairingDocumentKind.POSSESSION, exported.first)
                val possession = LocalDevicePairingPossession.decode(exported.second)
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    original.proveDevicePairingTarget(action, possession)).value
                val approval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(approval))
                documents.incoming = LocalSetupPairingDocumentKind.APPROVED_MASTER to LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes()
                controller.importRetainedReadmissionDocument(stage(controller, LocalSetupRetainedReadmissionStage.POSSESSION_READY).reviewId,
                    LocalSetupPairingDocumentKind.APPROVED_MASTER)
                controller.verifyRetainedReadmission(stage(controller, LocalSetupRetainedReadmissionStage.MASTER_REVIEW).reviewId)
                val verified = stage(controller, LocalSetupRetainedReadmissionStage.VERIFIED)
                assertEquals(firstAction.originalActionId, verified.journalOriginalActionId)
                assertEquals(Revision(2), verified.challenge?.requested?.admission?.revision)
                controller.lockPresentation()
                assertNull(controller.state.value.retainedReadmission)
                controller.resumePresentation()
                val renewed = stage(controller, LocalSetupRetainedReadmissionStage.VERIFIED)
                assertNotEquals(verified.reviewId, renewed.reviewId)
                controller.finishRetainedReadmission(renewed.reviewId)
                val finished = idle(controller)
                assertNull(finished.retainedReadmission)
                assertEquals(firstAction.originalActionId, finished.freshDevicePairing?.targetReference?.originalPairingActionId)
                assertEquals(originalReference.originalResponseId, finished.freshDevicePairing?.targetReference?.originalResponseId)
                assertFalse(finished.localClientConnected)
                assertEquals(oldIntents, intents.target())
                for ((file, digest) in oldNative) assertEquals(digest, snapshots(platform.parentDirectory())[file], "Old snapshot changed: $file")
                controller.requestRetirement().await(); coordinator = null
                val after = snapshots(platform.parentDirectory())
                val reopened = compose().also { coordinator = it }
                reopened.openRetainedClientReadmission()
                val restored = stage(reopened, LocalSetupRetainedReadmissionStage.VERIFIED)
                assertEquals(firstAction.originalActionId, restored.journalOriginalActionId)
                assertEquals(action.originalActionId, restored.challenge?.originalActionId)
                assertEquals(2, nativeOpenCount)
                assertEquals(after, snapshots(platform.parentDirectory()))
                assertEquals(oldIntents, intents.target())
                reopened.requestRetirement().await(); coordinator = null
                println("RUI-NATIVE-CLIENT exact journals/reference/persistent target/UI reopen and confirmed closes at $root")
            } finally {
                withContext(NonCancellable) { coordinator?.requestRetirement()?.await(); target?.close(); master.close() }
            }
        }
    }
}
