package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.database.setup.LocalSetupResultCodecV1
import com.ukkera.pos.database.setup.LocalSetupResultProfileV1
import com.ukkera.pos.sales.store.LocalCashCommandCodec
import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.security.AndroidProvisionerProcessLease
import com.ukkera.pos.security.DesktopKeyAliases
import com.ukkera.pos.security.DesktopKeyCustody
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalMasterSdkOriginal
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored supporting result over the real shared owner on Linux software custody. */
class TrainingMasterIsolationNativeSupportingTest {
    @Test fun originalProfilesStayIsolatedThroughCloseAndReopen() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-native-training-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("Native training SOFTWARE originals retained at " + root)
            val os = LanLinuxOriginalOs(root)
            val profiles = listOf(SelfOwnedNativeProfileV1.LIVE) + LocalTrainingCompositionSlot.entries.map {
                SelfOwnedNativeProfileV1.training(it)
            }
            val masters = profiles.associateWith { LanGenuineProcessEndpoint.LanGenuineMaster(root, os, it.slot) }
            val operation = OperationId(DomainId.random().value)
            val cuts = mutableListOf<InstallationCut>()
            try {
                for ((profile, master) in masters) {
                    if (profile.training) {
                        val absent = DesktopSelfOwnedInstallationOwner.open(os, profile)
                        if (absent is SelfOwnedNativeOpenResult.Opened) absent.context.close()
                        assertIs<SelfOwnedNativeOpenResult.Unresolved>(absent)
                        assertFalse(Files.exists(root.resolve("native-data").resolve(profile.targetDirectoryName)))
                        awaitActualRelease(profile)
                    }
                    master.installAndOpen()
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.service.mode.value)
                    val original = master.service.originalLocalClient()
                    val sdk = sdkOriginal(original)
                    assertEquals(profile.mode, original.compositionMode)
                    assertEquals(profile.sdkProfile, sdk.compositionProfile)
                    assertEquals(profile.sdkProfile.appId(master.coordinates.scope), sdk.appId)
                    val request = MutationRequest(operation, LocalSalesStoreProfile.CASH_COMMAND,
                        LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureCustodian(master.coordinates.firstActorId)))
                    val result = master.withOwner { endpoint, credentials ->
                        requireSetupVisibility(endpoint, credentials, master.coordinates.installationId, profile.mode)
                        val recorded = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, request))
                        assertTrue(recorded.committed)
                        assertFalse(recorded.replayed)
                        recorded
                    }
                    cuts += InstallationCut(profile, master, original, sdk, request, result)
                }
                assertEquals(profiles.size, cuts.map { it.sdk.appId }.toSet().size)
                assertEquals(profiles.size, cuts.map { it.sdk.peerId }.toSet().size)
                assertEquals(profiles.size, cuts.map { it.sdk.fingerprint }.toSet().size)
                assertEquals(profiles.size, cuts.map { it.original.material.originalNativeBindingDigest }.toSet().size)
                for (cut in cuts) {
                    cut.master.withOwner { endpoint, credentials ->
                        for (foreign in cuts.filter { it !== cut }) {
                            requireDenied(endpoint.read(credentials, setupRead(foreign.master.coordinates.installationId)))
                        }
                    }
                    cut.master.close()
                    assertFalse(cut.original.isCurrent())
                }
                assertSeparateEffects(root, cuts, operation)
                requireWrongKeyRefusal(root, cuts.first(), cuts[1])

                for (cut in cuts) {
                    cut.master.openExisting()
                    val reopened = cut.master.service.originalLocalClient()
                    val before = cut.original.material.coordinates
                    val after = reopened.material.coordinates
                    assertEquals(before.scope, after.scope)
                    assertEquals(before.installationId, after.installationId)
                    assertEquals(before.storageInstanceId, after.storageInstanceId)
                    assertEquals(cut.original.material.originalNativeBindingDigest, reopened.material.originalNativeBindingDigest)
                    assertContentEquals(cut.original.receipt.copyWireBytes(), reopened.receipt.copyWireBytes())
                    assertContentEquals(cut.sdk.copyWireBytes(), sdkOriginal(reopened).copyWireBytes())
                    cut.master.withOwner { endpoint, credentials ->
                        requireSetupVisibility(endpoint, credentials, cut.master.coordinates.installationId, cut.profile.mode)
                        val replayed = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, cut.request))
                        assertTrue(replayed.committed)
                        assertTrue(replayed.replayed)
                        assertEquals(cut.result.originalActorId, replayed.originalActorId)
                        assertEquals(cut.result.sequence, replayed.sequence)
                        assertEquals(cut.result.authorityEpoch, replayed.authorityEpoch)
                        assertEquals(cut.result.recordedAt, replayed.recordedAt)
                        assertEquals(cut.result.result, replayed.result)
                    }
                    cut.master.close()
                }
                assertSeparateEffects(root, cuts, operation)
            } finally {
                withContext(NonCancellable) { masters.values.forEach { it.close() } }
            }
        }
    }

    private data class InstallationCut(
        val profile: SelfOwnedNativeProfileV1,
        val master: LanGenuineProcessEndpoint.LanGenuineMaster,
        val original: AndroidOriginalLocalClient,
        val sdk: LocalMasterSdkOriginal,
        val request: MutationRequest,
        val result: MutationReply.Recorded,
    )

    private suspend fun awaitActualRelease(profile: SelfOwnedNativeProfileV1) = withTimeout(5_000L) {
        // A refused open retains cleanup asynchronously. Only the owner's actual release
        // grants this separate, unused lease. The refused lifetime remains untouched.
        var lease = AndroidProvisionerProcessLease.acquire(profile)
        while (lease == null) {
            delay(10L)
            lease = AndroidProvisionerProcessLease.acquire(profile)
        }
        lease.releaseUnusedBeforeNativeOpen()
    }

    private suspend fun requireWrongKeyRefusal(root: Path, live: InstallationCut, training: InstallationCut) {
        val liveAlias = DesktopKeyAliases.target(live.profile, live.master.coordinates.targetSigningKeyId)
        val trainingAlias = DesktopKeyAliases.target(training.profile, training.master.coordinates.targetSigningKeyId)
        val wrongPublicObservation = LanLinuxOriginalOs(root) { custody ->
            object : DesktopKeyCustody by custody {
                override fun p256Point(alias: String): ByteArray? =
                    if (alias == liveAlias) checkNotNull(custody.p256Point(trainingAlias)) else custody.p256Point(alias)
            }
        }
        val refused = DesktopSelfOwnedInstallationOwner.open(wrongPublicObservation, live.profile)
        if (refused is SelfOwnedNativeOpenResult.Opened) refused.context.close()
        assertEquals(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
            assertIs<SelfOwnedNativeOpenResult.Unresolved>(refused).reason)
        awaitActualRelease(live.profile)
    }

    private suspend fun sdkOriginal(original: AndroidOriginalLocalClient): LocalMasterSdkOriginal =
        assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(original.recoverRpcMasterOriginal()).value

    private fun setupRead(installation: DomainId): ReadRequest =
        ReadRequest(LocalSetupResultProfileV1.READ, LocalSetupResultCodecV1.encodeRequest(installation))

    private suspend fun requireSetupVisibility(endpoint: LocalMasterClient, credentials: LocalGatewayCredentials,
        installation: DomainId, mode: LocalSetupCompositionMode) {
        val read = endpoint.read(credentials, setupRead(installation))
        if (mode == LocalSetupCompositionMode.LIVE) {
            val saved = LocalSetupResultCodecV1.decodeProjection(assertIs<ReadReply.Data>(read).payload)
            assertEquals(installation, saved.original.installationId)
        } else requireDenied(read)
    }

    private fun requireDenied(read: ReadReply) =
        assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(read).reason)

    private fun assertSeparateEffects(root: Path, cuts: List<InstallationCut>, operation: OperationId) {
        val databases = cuts.map { root.resolve("native-data").resolve(it.profile.targetDirectoryName).resolve("database/master.db") }
        val objects = databases.map {
            checkNotNull(Files.readAttributes(it, BasicFileAttributes::class.java).fileKey())
        }
        assertEquals(databases.size, objects.toSet().size)
        for ((cut, database) in cuts.zip(databases)) {
            BundledSQLiteDriver().open(database.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { sql ->
                for (table in listOf("operation_result", "journal_envelope", "audit_event", "outbox_intent")) {
                    sql.prepare("SELECT scope FROM " + table + " WHERE operationId=?").use { rows ->
                        rows.bindText(1, operation.value)
                        assertTrue(rows.step(), table)
                        assertEquals(cut.master.coordinates.scope.storageKey(), rows.getText(0), table)
                        assertFalse(rows.step(), table)
                    }
                }
            }
        }
    }
}
