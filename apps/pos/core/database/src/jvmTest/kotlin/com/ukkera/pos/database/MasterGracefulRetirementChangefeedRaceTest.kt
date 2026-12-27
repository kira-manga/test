package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.catalog.store.CompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Verifies #872 Part (b) graceful retirement & read-only changefeed race handling through the
 * genuine self-owned desktop Master stack:
 * 1. Planned `denyNewWork()` + `quiesceAndClose()` during an in-flight `snapshotBatch` fences all
 *    new admissions immediately while letting the active read-only worker drain cleanly and reopen
 *    without `NATIVE_CLOSURE_UNKNOWN`.
 * 2. Clean read-only `CancellationException` and `POLICY_HELD` retirement settlement on
 *    `RoomRuntimeHistoryOwner` settle unmutated frames without triggering `NATIVE_CLOSURE_UNKNOWN`,
 *    and `isCleanlyRetiredReadOnlyFailure` distinguishes clean `NATIVE_RETIRED` from unknown faults.
 * 3. Emergency `LocalMasterRetirement` (`retire(emergency = true)`) still immediately denies both
 *    business admission and native `custody.denyDataUse()` and refuses clean quiesce.
 */
class MasterGracefulRetirementChangefeedRaceTest {
    private class ControlledWarehouseReadHandler(
        override val key: ReadKey,
        private val entered: CompletableDeferred<Unit>,
        private val release: CompletableDeferred<Unit>,
    ) : MasterReadHandler {
        override fun normalize(input: StoredBytes): StoredBytes = input

        override fun supportsRpcWorkflow(
            profile: LocalMasterRpcWorkflowProfile,
            normalized: StoredBytes,
        ): Boolean = profile == LocalMasterRpcWorkflowProfile.WAREHOUSES

        override suspend fun prepare(
            normalized: StoredBytes,
            view: CommandReadView,
            context: ReadContext,
        ): PreparedRead {
            entered.complete(Unit)
            release.await()
            return object : PreparedRead() {
                override val requirements: List<AuthorizationRequirement> = listOf(
                    AuthorizationRequirement(
                        Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                        context.scope,
                    ),
                )

                override fun project(
                    authorizations: List<AuthorizedAction>,
                    observedAt: UtcInstant,
                ): StoredBytes = StoredBytes("ok".encodeToByteArray())
            }
        }
    }

    private class RecordingNativeOwner : SelfOwnedMasterNativeOwner by DesktopSelfOwnedMasterNativeOwner {
        val lastClaimedCustody = AtomicReference<SelfOwnedNativeHistoryCustody?>(null)

        override suspend fun claimOriginalHistoryCustody(
            actualContext: SelfOwnedLocalSecurityContext,
        ): SelfOwnedNativeHistoryClaimResult {
            val result = DesktopSelfOwnedMasterNativeOwner.claimOriginalHistoryCustody(actualContext)
            if (result is SelfOwnedNativeHistoryClaimResult.Claimed) {
                lastClaimedCustody.set(result.custody)
            }
            return result
        }
    }

    private data class InstalledStore(
        val base: Path,
        val os: LinuxTestOs,
        val profile: SelfOwnedNativeProfileV1,
    )

    private suspend fun provisionInstalledStore(prefix: String): InstalledStore {
        val base = Files.createTempDirectory(
            prefix,
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        val os = LinuxTestOs(base, N.binding(N.macIdentity)) { System.err.println(it) }
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val factory = DesktopSelfOwnedMasterServiceFactory(
            DesktopSelfOwnedMasterNativeOwner,
            DesktopSelfOwnedMasterDiagnostics,
        )
        var installing: AndroidSelfOwnedMasterService? = null
        try {
            val platform = DesktopSelfOwnedOriginalPlatform(os)
            val work = AndroidOwnedInstallationWork(
                checkNotNull(AndroidProvisionerProcessLease.acquire(profile)),
                platform.process,
            )
            try {
                val env = platform.captureEnvironment(work, profile, preparation = true)
                val reg = platform.provisionerRegistry(env, work)
                reg.openNative()
                try {
                    val p = SelfOwnedDesktopProvisionerV2(
                        env,
                        reg as SelfOwnedProvisionerRegistryStoreV2,
                        platform.provisionerKeys(env, reg, work),
                        work,
                    )
                    val founding = LocalCompanyFoundingFactsV1(
                        SelfOwnedCompanyFactsV1(
                            "Retirement Co",
                            "Installer",
                            "installer.one",
                            SelfOwnedKeyProtectionV1.OS_ISOLATED,
                        ),
                        "Head",
                        "head.one",
                        LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                        LocalCompanyHeadPurposeV1.entries.toSet(),
                    )
                    val company = p.completeNewCompanyAndHead(
                        p.prepareNewCompanyAndHead(founding),
                        "synthetic-installer-pass".toCharArray(),
                        "synthetic-head-pass-2026".toCharArray(),
                    )
                    p.issueOriginalPreparation(
                        p.prepareOriginalBranch("Retirement Branch", company.rootFingerprint),
                        "installer.one",
                        "synthetic-installer-pass".toCharArray(),
                    )
                } finally {
                    reg.closeNative()
                }
            } finally {
                withTimeout(30_000L) { work.requestClose { }.await() }
            }

            val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(
                DesktopSelfOwnedInstallationOwner.prepare(os, profile),
            )
            val coords = prepared.context.materialAtOpen.coordinates
            prepared.context.close()

            val installCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(
                DesktopSelfOwnedInstallationOwner.open(os, profile),
            ).context
            val service = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.forOriginalInstallation(installCtx),
            ).service
            installing = service

            val grants = listOf(
                PermissionGrant(
                    Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                    coords.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                    OwnerAccess.OWN_ONLY,
                    coords.firstActorId,
                ),
            )
            val account = LocalAccountProvisioning(
                coords.firstActorId,
                LocalLoginIdentifier("owner.one"),
                ActivatedLocalPolicy(
                    coords.scope,
                    coords.firstActorId,
                    Revision(0),
                    grants,
                    LocalSessionPolicy(2),
                    ThrottlePolicy(),
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                setOf(coords.deviceId),
            )
            val def = service.prepareOriginalDefinition(account, Revision(1))
            var installed = service.installOriginal(
                def.definition,
                "head.one",
                "synthetic-head-pass-2026".toCharArray(),
                "synthetic-owner-pass-2026".toCharArray(),
            )
            if (installed == LocalMasterInstallationOutcome.AcknowledgementPending) {
                installed = service.resumeOriginalAcknowledgement()
            }
            assertIs<LocalMasterInstallationOutcome.Installed>(installed)
            assertTrue(service.quiesceAndClose())
            installing = null
            return InstalledStore(base, os, profile)
        } catch (failure: Throwable) {
            withContext(NonCancellable) { installing?.quiesceAndClose() }
            base.toFile().deleteRecursively()
            throw failure
        }
    }

    private suspend fun openCommerceRegistry(
        context: SelfOwnedLocalSecurityContext,
    ): LocalBranchCommerceRegistry {
        val pubs = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            context.readOriginalBusinessPublications(),
        ).value
        return LocalBranchCommerceRegistry(
            CompanyPublicationSignatureVerifier { _, _, _, _ -> false },
            UnavailableSalesReturnPolicy,
            UnavailableSalesRecordingCapacity,
            UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = pubs,
        )
    }

    @Test
    fun plannedDenyNewWorkAndQuiesceDuringInFlightSnapshotBatchDrainsCleanlyAndReopens(): Unit = runBlocking {
        val store = provisionInstalledStore("graceful-retire-snapshot-")
        val readKey = ReadKey("test.retirement.race.read", 1)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val recordingOwner = RecordingNativeOwner()
        val factory = DesktopSelfOwnedMasterServiceFactory(recordingOwner, DesktopSelfOwnedMasterDiagnostics)
        var service: AndroidSelfOwnedMasterService? = null
        var reopenedService: AndroidSelfOwnedMasterService? = null
        var tokens: LocalSessionTokens? = null
        try {
            val opCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(
                DesktopSelfOwnedInstallationOwner.open(store.os, store.profile),
            ).context
            val registry = openCommerceRegistry(opCtx)
            val controlledRead = ControlledWarehouseReadHandler(readKey, entered, release)
            val opened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    opCtx,
                    registry.commands,
                    registry.reads + controlledRead,
                    UnavailablePhysicalRecordingExecutionGate,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                ),
            )
            service = opened.service
            val capturedCustody = assertNotNull(recordingOwner.lastClaimedCustody.get())
            val endpoint = assertIs<LocalMasterEndpoint>(opened.service.client)
            val connId = assertNotNull(opened.service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(
                    connId,
                    LocalLoginIdentifier("owner.one"),
                    "synthetic-owner-pass-2026".toCharArray(),
                    false,
                ),
            )
            tokens = auth.tokens
            val credentials = LocalGatewayCredentials(connId, auth.tokens.access)
            val selections = listOf(ReadRequest(readKey, StoredBytes(byteArrayOf())))

            val inFlight = async {
                endpoint.snapshotBatch(credentials, LocalMasterRpcWorkflowProfile.WAREHOUSES, selections)
            }
            withTimeout(10_000L) { entered.await() }

            // Planned retirement while snapshotBatch is executing inside a read-only Room frame.
            opened.service.denyNewWork()
            assertEquals(LocalMasterLifecycleMode.UNRESOLVED, opened.service.mode.value)
            assertNull(opened.service.client)
            assertEquals(LocalMasterEndpointHealth.STOPPING, endpoint.health.value)

            // New admissions must be synchronously fenced.
            val rejectedAfterDeny = withTimeout(5_000L) {
                endpoint.snapshotBatch(credentials, LocalMasterRpcWorkflowProfile.WAREHOUSES, selections)
            }
            assertIs<LocalMasterChangesBatchReplyV1.Unavailable>(rejectedAfterDeny)

            // Native custody data use must remain available (NOT denied to NATIVE_RETIRED) while
            // the already-admitted read-only worker holds the room slot and drains cleanly.
            val busyProbe = assertFailsWith<NativeHistoryUnavailable> {
                capturedCustody.snapshotOriginal()
            }
            assertEquals(
                SelfOwnedInstallationFailureV1.BUSY,
                busyProbe.reason,
                "Planned denyNewWork must keep native custody BUSY (not NATIVE_RETIRED) while in-flight read drains",
            )

            val closing = async { opened.service.quiesceAndClose() }
            release.complete(Unit)

            val batchReply = withTimeout(10_000L) { inFlight.await() }
            assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(batchReply)
            assertTrue(
                withTimeout(15_000L) { closing.await() },
                "Planned denyNewWork() + quiesceAndClose() must drain in-flight snapshotBatch cleanly",
            )
            assertEquals(LocalMasterLifecycleMode.CLOSED, opened.service.mode.value)
            service = null

            // Reopening the exact same database proves no NATIVE_CLOSURE_UNKNOWN or pending anchor was left.
            val reopenCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(
                DesktopSelfOwnedInstallationOwner.open(store.os, store.profile),
            ).context
            val reopenRegistry = openCommerceRegistry(reopenCtx)
            val reopened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    reopenCtx,
                    reopenRegistry.commands,
                    reopenRegistry.reads,
                    UnavailablePhysicalRecordingExecutionGate,
                    reopenRegistry.nativeOriginalImports,
                    reopenRegistry.stockProjection,
                    reopenRegistry.historyProducer,
                ),
            )
            reopenedService = reopened.service
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, reopened.service.mode.value)
            assertTrue(withTimeout(15_000L) { reopened.service.quiesceAndClose() })
            reopenedService = null
        } finally {
            release.complete(Unit)
            tokens?.destroy()
            withContext(NonCancellable) {
                reopenedService?.quiesceAndClose()
                service?.quiesceAndClose()
            }
            store.base.toFile().deleteRecursively()
        }
    }

    @Test
    fun cleanReadOnlyCancellationAndPolicyHeldSettlementPreserveOwnerAndAvoidUnknownClosure(): Unit = runBlocking {
        val store = provisionInstalledStore("graceful-retire-readonly-cancel-")
        val factory = DesktopSelfOwnedMasterServiceFactory(
            DesktopSelfOwnedMasterNativeOwner,
            DesktopSelfOwnedMasterDiagnostics,
        )
        val platform = selfOwnedMasterPlatform(factory.owner)
        var claimedCustody: SelfOwnedNativeHistoryCustody? = null
        var owner: RoomRuntimeHistoryOwner? = null
        var reopenedCustody: SelfOwnedNativeHistoryCustody? = null
        var reopenedOwner: RoomRuntimeHistoryOwner? = null
        try {
            val opCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(
                DesktopSelfOwnedInstallationOwner.open(store.os, store.profile),
            ).context
            val registry = openCommerceRegistry(opCtx)
            val claim = assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                DesktopSelfOwnedMasterNativeOwner.claimOriginalHistoryCustody(opCtx),
            )
            claimedCustody = claim.custody
            val selected = assertIs<AndroidRuntimeHistoryStartup.Selection.Opened>(
                AndroidRuntimeHistoryStartup.select(
                    platform,
                    claim.custody,
                    registry.historyProducer,
                    registry.stockProjection,
                ),
            )
            val activeOwner = selected.owner
            owner = activeOwner
            assertTrue(activeOwner.operational)

            // 1. Clean CancellationException inside an unmutated read-only Room frame must settle
            // cleanly without poisoning the owner into Mode.UNKNOWN / NATIVE_CLOSURE_UNKNOWN.
            assertFailsWith<CancellationException> {
                activeOwner.readOnlyWriterLoan<Unit> { connection ->
                    connection.withTransaction<Unit>(Transactor.SQLiteTransactionType.DEFERRED) {
                        throw CancellationException("synthetic read-only cancellation")
                    }
                }
            }
            assertTrue(activeOwner.operational, "Clean read-only cancellation must keep owner operational")

            val followUp = activeOwner.readOnlyWriterLoan { connection ->
                connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                    rollback(42)
                }
            }
            assertEquals(42, followUp, "Subsequent read-only loan must succeed after clean cancellation")

            // 2. Clean retirement transition (Mode.POLICY_HELD) mid read-only frame must settle
            // without falling through to Mode.UNKNOWN / NATIVE_CLOSURE_UNKNOWN.
            val retiredRaceFailure = assertFailsWith<Throwable> {
                activeOwner.readOnlyWriterLoan<Unit> { connection ->
                    connection.withTransaction<Unit>(Transactor.SQLiteTransactionType.DEFERRED) {
                        activeOwner.denyBusiness()
                        throw IllegalStateException("synthetic retirement race during read-only frame")
                    }
                }
            }
            assertTrue(
                retiredRaceFailure is IllegalStateException || isNativeRetiredFailure(retiredRaceFailure),
                "Expected IllegalStateException or NATIVE_RETIRED after clean POLICY_HELD settlement, got: $retiredRaceFailure",
            )
            assertFalse(activeOwner.operational)
            assertFalse(
                activeOwner.isCleanlyRetiredReadOnlyFailure(IllegalStateException("non-retirement failure")),
                "Non-retirement exceptions must not be classified as cleanly retired",
            )
            activeOwner.close()
            owner = null
            claimedCustody = null

            // 3. Reopening proves zero NATIVE_CLOSURE_UNKNOWN; genuine NATIVE_RETIRED on a non-UNKNOWN
            // owner must classify cleanly via isCleanlyRetiredReadOnlyFailure.
            val reopenCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(
                DesktopSelfOwnedInstallationOwner.open(store.os, store.profile),
            ).context
            val reopenRegistry = openCommerceRegistry(reopenCtx)
            val reopenClaim = assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                DesktopSelfOwnedMasterNativeOwner.claimOriginalHistoryCustody(reopenCtx),
            )
            reopenedCustody = reopenClaim.custody
            val reopened = assertIs<AndroidRuntimeHistoryStartup.Selection.Opened>(
                AndroidRuntimeHistoryStartup.select(
                    platform,
                    reopenClaim.custody,
                    reopenRegistry.historyProducer,
                    reopenRegistry.stockProjection,
                ),
            )
            reopenedOwner = reopened.owner
            reopenClaim.custody.denyDataUse()
            val retiredFailure = assertFailsWith<Throwable> {
                reopenedOwner.readOnlyWriterLoan { 1 }
            }
            assertTrue(
                isNativeRetiredFailure(retiredFailure),
                "Expected NATIVE_RETIRED failure after denyDataUse(), got $retiredFailure",
            )
            assertTrue(
                reopenedOwner.isCleanlyRetiredReadOnlyFailure(retiredFailure),
                "Clean NATIVE_RETIRED on non-UNKNOWN owner must be recognized",
            )
            assertTrue(
                reopenedOwner.database.isCleanlyRetiredReadOnlyFailure(retiredFailure),
                "MasterRoomDatabase extension must forward cleanly retired read-only classification",
            )
            reopenedOwner.close()
            reopenedOwner = null
            reopenedCustody = null
        } finally {
            withContext(NonCancellable) {
                reopenedOwner?.close() ?: reopenedCustody?.close()
                owner?.close() ?: claimedCustody?.close()
            }
            store.base.toFile().deleteRecursively()
        }
    }

    @Test
    fun emergencyRetirementImmediatelyDeniesBusinessAndCustodyDataUse() {
        // Run emergency STORAGE_UNCERTAIN retirement inside an isolated child JVM process so the
        // fail-closed OS-level retirement requirement (quiesceAndClose() == false leaving Room open)
        // never triggers native halt(70) inside the shared Gradle Test Executor JVM (#886).
        val logFile = Files.createTempFile("emergency-retire-child-", ".log")
        try {
            val proc = ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx256m",
                "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
                "-cp",
                System.getProperty("ukkera.test.runtime.classpath") ?: System.getProperty("java.class.path"),
                MasterGracefulEmergencyRetirementChildProcess::class.java.name,
            ).apply {
                redirectErrorStream(true)
                redirectOutput(logFile.toFile())
            }.start()
            val finished = proc.waitFor(90L, java.util.concurrent.TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                throw AssertionError(
                    "Emergency retirement child process timed out after 90s.\n" +
                        runCatching { Files.readString(logFile) }.getOrDefault(""),
                )
            }
            val code = proc.exitValue()
            val output = runCatching { Files.readString(logFile) }.getOrDefault("")
            assertEquals(
                0,
                code,
                "Emergency retirement child process exited with code=$code.\n$output",
            )
            assertTrue(
                output.contains("EMERGENCY_RETIREMENT_VERIFIED_OK"),
                "Missing verification marker in child output:\n$output",
            )
        } finally {
            runCatching { Files.deleteIfExists(logFile) }
        }
    }

    internal suspend fun runEmergencyRetirementVerificationInProcess() {
        val store = provisionInstalledStore("emergency-retire-guard-")
        val readKey = ReadKey("test.retirement.race.read", 1)
        val recordingOwner = RecordingNativeOwner()
        val factory = DesktopSelfOwnedMasterServiceFactory(recordingOwner, DesktopSelfOwnedMasterDiagnostics)
        var capturedCustody: SelfOwnedNativeHistoryCustody? = null
        var tokens: LocalSessionTokens? = null
        try {
            val opCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(
                DesktopSelfOwnedInstallationOwner.open(store.os, store.profile),
            ).context
            val registry = openCommerceRegistry(opCtx)
            val opened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    opCtx,
                    registry.commands,
                    registry.reads,
                    UnavailablePhysicalRecordingExecutionGate,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                ),
            )
            capturedCustody = assertNotNull(recordingOwner.lastClaimedCustody.get())
            val endpoint = assertIs<LocalMasterEndpoint>(opened.service.client)
            val connId = assertNotNull(opened.service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(
                    connId,
                    LocalLoginIdentifier("owner.one"),
                    "synthetic-owner-pass-2026".toCharArray(),
                    false,
                ),
            )
            tokens = auth.tokens
            val credentials = LocalGatewayCredentials(connId, auth.tokens.access)

            // Trigger emergency LocalMasterRetirement (retire(emergency = true)).
            endpoint.retireFromOwner(LocalMasterRetirementReason.STORAGE_UNCERTAIN) {}

            assertEquals(LocalMasterLifecycleMode.UNRESOLVED, opened.service.mode.value)
            assertNull(opened.service.client)
            assertEquals(LocalMasterEndpointHealth.RETIRED, endpoint.health.value)

            // Emergency retirement must deny native custody data use immediately.
            val retired = assertFailsWith<NativeHistoryUnavailable> {
                capturedCustody.snapshotOriginal()
            }
            assertEquals(SelfOwnedInstallationFailureV1.NATIVE_RETIRED, retired.reason)

            // Admissions after emergency retirement must fail closed.
            val reply = withTimeout(5_000L) {
                endpoint.snapshotBatch(
                    credentials,
                    LocalMasterRpcWorkflowProfile.WAREHOUSES,
                    listOf(ReadRequest(readKey, StoredBytes(byteArrayOf()))),
                )
            }
            assertIs<LocalMasterChangesBatchReplyV1.Unavailable>(reply)

            // Emergency retirement must continue to refuse clean quiesce (OS-level retirement required).
            assertFalse(
                withTimeout(15_000L) { opened.service.quiesceAndClose() },
                "Emergency-retired Master service must not report a clean quiesce",
            )
        } finally {
            tokens?.destroy()
            // Do NOT force capturedCustody.close() while Room remains open after emergency
            // quiesce refusal — the OS child process exit reclaims the lease cleanly (#886).
            store.base.toFile().deleteRecursively()
        }
    }
}

internal object MasterGracefulEmergencyRetirementChildProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        val status = try {
            runBlocking {
                MasterGracefulRetirementChangefeedRaceTest().runEmergencyRetirementVerificationInProcess()
            }
            println("EMERGENCY_RETIREMENT_VERIFIED_OK")
            0
        } catch (failure: Throwable) {
            failure.printStackTrace(System.err)
            1
        }
        System.out.flush()
        System.err.flush()
        Runtime.getRuntime().halt(status)
    }
}
