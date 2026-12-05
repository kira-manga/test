package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY

import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.UnavailableRetailJournalParticipantsSource
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.*

/** Self-authored, NOT independent. NDR-NATIVE-CONSUMPTION v1.0.0.
 * Actual provisioner/native P256/SDK/Room/head/history composition with persistent
 * Linux SOFTWARE keys. No installed OS, TCP or Client-journal acceptance claim. */
class DeviceReadmissionNativeEffectsSupportingTest {
    @Test fun sameOriginalReadmissionRetainsExactReceiptsThroughRepeatedWithdrawalAndColdReplay() = runBlocking {
        withTimeout(360_000L) {
            val f = Fixture("same-original")
            try {
                f.install()
                val target = f.target("original")
                val sdk = target.acquireSdkIdentity(f.masterSdk.appId, "Synthetic reinstatement target")
                val key = target.original().keyId
                val first = f.initial(target, sdk)
                f.apply(first)
                f.importApproval(target, first)
                f.withdraw(sdk.target.admission.deviceId, Revision(0))
                val second = f.readmission(target, sdk.target.admission.deviceId, sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
                assertEquals(Revision(2), second.requested.admission.revision)
                f.apply(second)
                f.importApproval(target, second)
                val beforeRetry = f.data()
                f.apply(first); f.apply(second); f.apply(second)
                val afterRetry = f.data()
                assertEquals(beforeRetry.originalRecordDigest, afterRetry.originalRecordDigest)
                assertEquals(Revision(2), afterRetry.admissions.single { it.deviceId == sdk.target.admission.deviceId }.revision)
                assertTrue(afterRetry.admissions.single { it.deviceId == sdk.target.admission.deviceId }.admitted)
                f.withdraw(sdk.target.admission.deviceId, Revision(2))
                f.apply(second) // An original receipt must not undo its subsequent withdrawal.
                assertFalse(f.data().admissions.single { it.deviceId == sdk.target.admission.deviceId }.admitted)
                assertEquals(Revision(3), f.data().admissions.single { it.deviceId == sdk.target.admission.deviceId }.revision)
                val third = f.readmission(target, sdk.target.admission.deviceId, sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
                assertEquals(Revision(4), third.requested.admission.revision)
                f.apply(third)
                f.importApproval(target, third)
                assertEquals(key, target.original().keyId)
                assertContentEquals(sdk.copyWireBytes(), target.recoverSdkIdentity().copyWireBytes())
                for (approval in listOf(first, second, third)) assertEquals(approval.authorityDigest,
                    target.recoverApprovedMaster(approval.originalActionId).approvalCertificateDigest)
                val state = f.data()
                assertEquals(2, state.admissions.size)
                assertEquals(Revision(4), state.admissions.single { it.deviceId == sdk.target.admission.deviceId }.revision)
                assertTrue(state.admissions.single { it.deviceId == sdk.target.admission.deviceId }.admitted)
                f.cold(listOf(first, second, third), state)
            } finally { f.close() }
        }
    }

    @Test fun replacementPreservesRevokedOriginalAndBothReceiptsThroughColdReplay() = runBlocking {
        withTimeout(360_000L) {
            val f = Fixture("replacement")
            try {
                f.install()
                val old = f.target("original")
                val oldSdk = old.acquireSdkIdentity(f.masterSdk.appId, "Synthetic replaced target")
                val first = f.initial(old, oldSdk)
                f.apply(first); f.importApproval(old, first)
                f.withdraw(oldSdk.target.admission.deviceId, Revision(0))
                val replacement = f.target("replacement")
                val sdk = replacement.acquireSdkIdentity(f.masterSdk.appId, "Synthetic new replacement target")
                assertNotEquals(oldSdk.target.admission.deviceId, sdk.target.admission.deviceId)
                val second = f.readmission(replacement, oldSdk.target.admission.deviceId, sdk, LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
                f.apply(second); f.importApproval(replacement, second)
                val state = f.data()
                assertEquals(3, state.admissions.size)
                val retired = state.admissions.single { it.deviceId == oldSdk.target.admission.deviceId }
                assertFalse(retired.admitted); assertEquals(Revision(1), retired.revision)
                val added = state.admissions.single { it.deviceId == sdk.target.admission.deviceId }
                assertTrue(added.admitted); assertEquals(Revision(0), added.revision)
                f.apply(first); f.apply(second); f.apply(second)
                assertEquals(state.originalRecordDigest, f.data().originalRecordDigest)
                f.cold(listOf(first, second), state)
            } finally { f.close() }
        }
    }

    /** Self-authored, NOT independent; NDR-REGISTERED-PENALTIES v1.0.0. */
    @Test fun registeredEmployeePenaltiesAndUnrelatedSessionSurviveReadmissionAndColdReplay() = runBlocking {
        withTimeout(360_000L) {
            val f = Fixture("registered-penalties")
            var tokens: LocalSessionTokens? = null
            try {
                f.install()
                val target = f.target("original")
                val sdk = target.acquireSdkIdentity(f.masterSdk.appId, "Synthetic registered employee readmission target")
                val first = f.initial(target, sdk)
                f.apply(first); f.importApproval(target, first)
                val actor = DomainId.random()
                val definition = f.master.account(actor, "staff.readmission", setOf(SecurityAction.CASH_READ),
                    setOf(f.master.coordinates.deviceId, sdk.target.admission.deviceId))
                val request = DomainId.random()
                val prepared = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
                    f.original().prepareEmployeeEnrollment(request, definition, true)).value
                val enrolled = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
                    f.original().approveEmployeeEnrollment(prepared, "head.one", "synthetic-head-pass-2026".toCharArray())).value
                assertIs<LocalCredentialAdministrationResult.Applied>(enrolled.provisionAccount(request, definition,
                    "synthetic-readmission-staff-pass-2026".toCharArray()))
                val client = checkNotNull(f.master.service.client)
                val connection = checkNotNull(f.master.service.localConnectionId)
                val authenticated = assertIs<LocalAuthenticationResult.Authenticated>(client.signIn(connection,
                    LocalLoginIdentifier("staff.readmission"), "synthetic-readmission-staff-pass-2026".toCharArray()))
                tokens = authenticated.tokens
                val credentials = LocalGatewayCredentials(connection, authenticated.tokens.access)
                val beforeFailure = f.throttleImages(actor)
                val refused = assertIs<LocalAuthenticationResult.Denied>(client.signIn(connection,
                    LocalLoginIdentifier("staff.readmission"), "synthetic-wrong-readmission-password".toCharArray()))
                assertEquals(LocalAuthenticationDenial.AUTHENTICATION_REFUSED, refused.reason)
                val afterFailure = f.throttleImages(actor)
                assertTrue(afterFailure.single { it.dimension == "account" }.revision >
                    beforeFailure.single { it.dimension == "account" }.revision)
                assertNotEquals(beforeFailure.single { it.dimension == "account" }.ciphertext,
                    afterFailure.single { it.dimension == "account" }.ciphertext)
                f.withdraw(sdk.target.admission.deviceId, Revision(0))
                val before = f.throttleImages(actor)
                assertEquals(3, before.size) // Account, actual M and original T buckets.
                val currentBefore = assertIs<LocalSessionViewResult.Current>(client.current(credentials)).view
                assertEquals(actor, currentBefore.actorId); assertEquals(f.master.coordinates.deviceId, currentBefore.deviceId)
                val second = f.readmission(target, sdk.target.admission.deviceId, sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
                f.apply(second); f.importApproval(target, second)
                assertEquals(before, f.throttleImages(actor))
                val currentAfter = assertIs<LocalSessionViewResult.Current>(client.current(credentials)).view
                assertEquals(actor, currentAfter.actorId); assertEquals(f.master.coordinates.deviceId, currentAfter.deviceId)
                f.apply(first); f.apply(second)
                assertEquals(before, f.throttleImages(actor))
                assertEquals(LocalSignOutResult.Revoked, client.logout(credentials))
                authenticated.tokens.destroy(); tokens = null
                val state = f.data()
                assertEquals(Revision(2), state.admissions.single { it.deviceId == sdk.target.admission.deviceId }.revision)
                assertTrue(state.admissions.single { it.deviceId == sdk.target.admission.deviceId }.admitted)
                f.cold(listOf(first, second), state)
            } finally { try { tokens?.destroy() } finally { f.close() } }
        }
    }

    /** Self-authored, NOT independent; separate pre-execution NDR-NATIVE-REFUSALS v1.0.0. */
    @Test fun consumedDefinitionCannotPrepareAnotherEffectButItsExactReceiptSurvives() = runBlocking {
        withTimeout(240_000L) {
            val f = Fixture("consumed-refusal")
            try {
                val approval = f.withdrawnReadmission()
                f.apply(approval); f.importOnly(approval)
                val before = f.data()
                assertTrue(before.admissions.single { it.deviceId == approval.requested.admission.deviceId }.admitted)
                assertEquals(Revision(2), before.admissions.single { it.deviceId == approval.requested.admission.deviceId }.revision)
                assertIs<LocalCompanyAuthorityResult.Unavailable>(f.master.service.prepareDeviceReadmission(f.original(),
                    checkNotNull(approval.requested.readmission)))
                assertCensusUnchanged(before, f.data())
                f.apply(approval)
                assertCensusUnchanged(before, f.data())
            } finally { f.close() }
        }
    }

    @Test fun staleApprovedParentCannotConsumeReadmissionOrChangeWithdrawnCensus() = runBlocking {
        withTimeout(240_000L) {
            val f = Fixture("stale-refusal")
            try {
                val approval = f.withdrawnReadmission()
                // Actual current-owner sign-in/logout advances history; no supplied head or clock.
                f.master.withOwner { _, _ -> Unit }
                val before = f.data()
                val retired = before.admissions.single { it.deviceId == approval.requested.admission.deviceId }
                assertFalse(retired.admitted); assertEquals(Revision(1), retired.revision)
                assertKnownRefusal(f.original().admitOriginalDevice(approval))
                assertCensusUnchanged(before, f.data())
            } finally { f.close() }
        }
    }

    @Test fun expiredApprovalCannotConsumeAfterRealNativeDeadlineWithoutClockOverride() = runBlocking {
        withTimeout(480_000L) {
            val f = Fixture("expired-refusal")
            try {
                val approval = f.withdrawnReadmission()
                val before = f.data()
                println("NDR-NATIVE-REFUSALS REAL_EXPIRY_WAIT_STARTED")
                // The original issued native pending-action window is 300 seconds.
                // Wait real time beyond it; change neither the issuer nor its deadline.
                delay(300_100L)
                println("NDR-NATIVE-REFUSALS REAL_EXPIRY_WAIT_FINISHED")
                assertKnownRefusal(f.original().admitOriginalDevice(approval))
                assertCensusUnchanged(before, f.data())
                val retired = f.data().admissions.single { it.deviceId == approval.requested.admission.deviceId }
                assertFalse(retired.admitted); assertEquals(Revision(1), retired.revision)
            } finally { f.close() }
        }
    }

    @Test fun wrongBranchGenuineApprovalCannotEnterOtherOriginalMaster() = runBlocking {
        withTimeout(300_000L) {
            val first = Fixture("foreign-source")
            val approval = try { first.withdrawnReadmission() } finally { first.close() }
            val second = Fixture("wrong-branch-refusal")
            try {
                second.install()
                assertNotEquals(approval.requested.request.scope, second.master.coordinates.scope)
                val before = second.data()
                assertEquals(1, before.admissions.size)
                assertEquals(LocalCredentialAdministrationResult.Denied, second.original().admitOriginalDevice(approval))
                assertCensusUnchanged(before, second.data())
            } finally { second.close() }
        }
    }

    private fun assertKnownRefusal(result: LocalCredentialAdministrationResult) {
        assertTrue(result == LocalCredentialAdministrationResult.Denied || result == LocalCredentialAdministrationResult.Unavailable,
            "Expected an actual refusal, not Busy, indeterminate storage or an applied result: $result")
    }
    private fun assertCensusUnchanged(before: NativeDeviceAdmissionReadV1, after: NativeDeviceAdmissionReadV1) {
        assertEquals(before.originalRecordDigest, after.originalRecordDigest)
        assertEquals(before.admissions.map { it.deviceId }, after.admissions.map { it.deviceId })
        for ((original, retained) in before.admissions.zip(after.admissions)) {
            val a = LocalDeviceAdmissionPlaintextCodecV1.encode(original)
            val b = LocalDeviceAdmissionPlaintextCodecV1.encode(retained)
            try { assertContentEquals(a, b) } finally { a.fill(0); b.fill(0) }
        }
    }

    internal data class ThrottleImage(val dimension: String, val revision: Long,
        val schemaVersion: Long, val formatVersion: Long, val algorithm: String, val keyId: String,
        val nonce: List<Byte>, val ciphertext: List<Byte>)

    internal class Fixture(label: String, private val wrapCustody: (DesktopKeyCustody) -> DesktopKeyCustody = { it }) {
        val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-readmission-effect-$label-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        private val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val master = LanGenuineProcessEndpoint.LanGenuineMaster(masterRoot, LanLinuxOriginalOs(masterRoot, wrapCustody))
        lateinit var masterSdk: LocalMasterSdkOriginal
        private val targets = mutableListOf<DesktopDevicePairingTarget>()
        init {
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            println("NDR-NATIVE-CONSUMPTION v1.0.0 SOFTWARE originals retained at $root")
        }
        suspend fun install(additionalAdministrativeActions: Set<SecurityAction> = emptySet()) {
            master.installAndOpen(administrativeOwnerActions =
                setOf(SecurityAction.DEVICE_ADMINISTRATION) + additionalAdministrativeActions)
            masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(original().recoverRpcMasterOriginal()).value
        }
        suspend fun withdrawnReadmission(): LocalDevicePairingApproval {
            install()
            val target = target("original")
            val sdk = target.acquireSdkIdentity(masterSdk.appId, "Synthetic readmission refusal target")
            val first = initial(target, sdk)
            apply(first); importApproval(target, first)
            withdraw(sdk.target.admission.deviceId, Revision(0))
            return readmission(target, sdk.target.admission.deviceId, sdk, LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)
        }
        fun importOnly(approval: LocalDevicePairingApproval) = importApproval(targets.single(), approval)
        suspend fun original(): AndroidOriginalLocalClient = master.service.originalLocalClient()
        fun target(role: String): DesktopDevicePairingTarget {
            val path = LanProcessNativeSupport.privateDirectory(root.resolve(role))
            return DesktopDevicePairingTarget.prepareNew(LanLinuxClientTargetPlatform(path), master.coordinates.scope, setOf("POS_CLIENT"))
                .also { targets += it }
        }
        suspend fun initial(target: DesktopDevicePairingTarget, sdk: LocalDevicePairingSdkIdentityV2): LocalDevicePairingApproval {
            val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                original().prepareSdkBoundDevicePairing(DomainId.random(), sdk)).value
            val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                original().proveDevicePairingTarget(action, target.respond(action.challenge))).value
            return approve(proved)
        }
        suspend fun readmission(target: DesktopDevicePairingTarget, retired: DomainId, sdk: LocalDevicePairingSdkIdentityV2,
            mode: LocalDeviceReadmissionModeV1): LocalDevicePairingApproval {
            val input = assertIs<LocalCompanyAuthorityResult.Value<LocalDeviceReadmissionDefinitionV1>>(
                master.service.prepareDeviceReadmissionData(original(), DomainId.random(), retired, sdk, mode)).value
            val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                master.service.prepareDeviceReadmission(original(), input)).value
            val possession = when (mode) {
                LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL -> target.respondReadmission(action.challenge)
                LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL -> target.respond(action.challenge)
            }
            val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                original().proveDevicePairingTarget(action, possession)).value
            return approve(proved)
        }
        private suspend fun approve(action: LocalDevicePairingAction): LocalDevicePairingApproval =
            assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(original().approveDevicePairing(action,
                "head.one", "synthetic-head-pass-2026".toCharArray())).value
        fun importApproval(target: DesktopDevicePairingTarget, approval: LocalDevicePairingApproval) {
            val transfer = LocalDevicePairingMasterTransfer.capture(approval)
            val certificate = transfer.copyAuthorityCertificate(); val announcement = transfer.copyRootAnnouncement()
            try { target.importApprovedMaster(certificate, announcement) }
            finally { certificate.fill(0); announcement.fill(0) }
        }
        suspend fun apply(approval: LocalDevicePairingApproval) {
            assertEquals(approval.requested.request.requestId,
                assertIs<LocalCredentialAdministrationResult.Applied>(original().admitOriginalDevice(approval)).eventId)
        }
        suspend fun withdraw(device: DomainId, revision: Revision) = master.withOwner { endpoint, credentials ->
            assertIs<LocalCredentialAdministrationResult.Applied>(assertIs<LocalMasterEndpoint>(endpoint)
                .revokeDevice(credentials, DomainId.random(), device, revision))
        }
        /** Independent read-only assertion observer after real operations have settled.
         * Its sealed row fields never enter a production authority or history provider. */
        fun throttleImages(actor: DomainId): List<ThrottleImage> {
            val result = mutableListOf<ThrottleImage>()
            val path = root.resolve("master/native-data/ukkera-self-owned-target-v1/database/master.db")
            BundledSQLiteDriver().open(path.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { database ->
                database.prepare("SELECT dimensionKey,revision,schemaVersion,formatVersion,algorithm,keyId,nonce,ciphertextAndTag " +
                    "FROM protected_login_throttle WHERE scope=? AND actorId=? ORDER BY dimensionKey").use { row ->
                    row.bindText(1, master.coordinates.scope.storageKey()); row.bindText(2, actor.value)
                    while (row.step()) result += ThrottleImage(row.getText(0), row.getLong(1), row.getLong(2), row.getLong(3),
                        row.getText(4), row.getText(5), row.getBlob(6).toList(), row.getBlob(7).toList())
                }
            }
            return result
        }
        suspend fun data(): NativeDeviceAdmissionReadV1 = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
            master.service.readDeviceAdmissionDataForReadmission(original())).value
        suspend fun cold(approvals: List<LocalDevicePairingApproval>, expected: NativeDeviceAdmissionReadV1,
            verify: suspend (AndroidOriginalLocalClient) -> Unit = {},
        ) {
            master.close()
            val opened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(
                LanLinuxOriginalOs(masterRoot, wrapCustody), SelfOwnedNativeProfileV1.LIVE))
            val publications = when (val read = opened.context.readOriginalBusinessPublications()) {
                is LocalCompanyAuthorityResult.Value -> read.value
                is LocalCompanyAuthorityResult.Unavailable -> error("Existing native publications refused: ${read.reason}")
            }
            val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
                UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = UnavailableRetailJournalParticipantsSource, nativePublications = publications)
            val service = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(master.factory.fromOriginalContext(opened.context,
                registry.commands, registry.reads, UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports,
                registry.stockProjection, registry.historyProducer)).service
            try {
                assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
                val original = service.originalLocalClient()
                val before = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    service.readDeviceAdmissionDataForReadmission(original)).value
                assertEquals(expected.admissions.map { it.deviceId to it.revision }, before.admissions.map { it.deviceId to it.revision })
                for (approval in approvals) assertEquals(approval.requested.request.requestId,
                    assertIs<LocalCredentialAdministrationResult.Applied>(original.admitOriginalDevice(approval)).eventId)
                val after = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                    service.readDeviceAdmissionDataForReadmission(original)).value
                assertEquals(before.originalRecordDigest, after.originalRecordDigest)
                for (expectedAdmission in expected.admissions) {
                    val a = LocalDeviceAdmissionPlaintextCodecV1.encode(expectedAdmission)
                    val b = LocalDeviceAdmissionPlaintextCodecV1.encode(after.admissions.single { it.deviceId == expectedAdmission.deviceId })
                    try { assertContentEquals(a, b) } finally { a.fill(0); b.fill(0) }
                }
                verify(original)
                println("NDR-NATIVE-CONSUMPTION cold OPERATIONAL/exact receipts retained at $root")
            } finally { withContext(NonCancellable) { assertTrue(service.quiesceAndClose()) } }
        }
        suspend fun close() { try { targets.asReversed().forEach { it.close() } } finally { master.close() } }
    }
}
