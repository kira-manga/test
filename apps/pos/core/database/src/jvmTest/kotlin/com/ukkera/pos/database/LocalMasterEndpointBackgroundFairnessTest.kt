package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.CompanyPublicationSignatureVerifier
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * Verifies #426 through the genuine 1-worker operational LocalMasterEndpoint:
 * - Recurring foreground work spaced below the 250 ms grace window cannot indefinitely
 *   starve pending retained-original discovery or subsequent background intake.
 * - Coalescing and foreground latency are preserved.
 * - Retirement with both foreground and background queues occupied drains cleanly.
 */
class LocalMasterEndpointBackgroundFairnessTest {
    private class ControlledOriginalGate(
        private val retainedLocator: NativeOriginalIntakeLocator,
        private val blockNextAcquire: CompletableDeferred<Unit>? = null,
    ) : PhysicalRecordingExecutionGate, PhysicalRecordingInteractiveGate, NativeOriginalIntakeSource {
        val armed = AtomicBoolean(false)
        val intakeRef = AtomicReference<NativeOriginalIntake?>(null)
        val scanCalls = AtomicInteger(0)
        val acquireCalls = AtomicInteger(0)
        val scanObserved = CompletableDeferred<Unit>()
        val acquireObserved = CompletableDeferred<Unit>()
        val acquireEntered = CompletableDeferred<Unit>()

        override fun installedIntake(intake: NativeOriginalIntake): Boolean =
            intakeRef.compareAndSet(null, intake)

        override suspend fun enqueueRetainedOriginals() {
            if (!armed.get()) return
            scanCalls.incrementAndGet()
            val intake = intakeRef.get() ?: return
            intake.enqueueDiscovered(retainedLocator, NativeOriginalDiscoverySource.COHOST)
            scanObserved.complete(Unit)
        }

        override suspend fun acquireOriginal(invocation: NativeOriginalIntakeInvocation): NativeOriginalAcquire {
            if (invocation.locator == retainedLocator) {
                acquireCalls.incrementAndGet()
                acquireEntered.complete(Unit)
                blockNextAcquire?.await()
                acquireObserved.complete(Unit)
            }
            return NativeOriginalAcquire.Held
        }

        override suspend fun recheckOriginal(lease: NativeOriginalRetainedLease): PhysicalRecordingNativeCheck =
            PhysicalRecordingNativeCheck.HELD

        override suspend fun releaseOriginal(
            lease: NativeOriginalRetainedLease,
            disposition: NativeOriginalIntakeDisposition,
        ): PhysicalRecordingNativeRelease = PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN

        override suspend fun acquire(binding: PhysicalRecordingInvocationBinding): PhysicalRecordingAcquire =
            PhysicalRecordingAcquire.Held

        override suspend fun recheck(lease: PhysicalRecordingNativeLease): PhysicalRecordingNativeCheck =
            PhysicalRecordingNativeCheck.HELD

        override suspend fun persistStart(
            lease: PhysicalRecordingNativeLease,
            start: PhysicalRecordingCommittedStart,
        ): PhysicalRecordingNativeCheck = PhysicalRecordingNativeCheck.HELD

        override suspend fun release(lease: PhysicalRecordingNativeLease): PhysicalRecordingNativeRelease =
            PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN

        override suspend fun prepareInstruction(
            binding: PhysicalInstructionNativeBinding,
        ): PhysicalNativeInstructionPreparation = PhysicalNativeInstructionPreparation.Held

        override suspend fun releaseInstruction(
            prepared: PhysicalNativeInstructionLease,
        ): PhysicalRecordingNativeRelease = PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN
    }

    private suspend fun openOperationalWithGate(
        gate: ControlledOriginalGate,
        block: suspend (
            service: AndroidSelfOwnedMasterService,
            endpoint: LocalMasterEndpoint,
            credentials: LocalGatewayCredentials,
            cleanup: () -> Unit,
        ) -> Unit,
    ) {
        val base = Files.createTempDirectory(
            "endpoint-bg-fairness-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        val os = LinuxTestOs(base, N.binding(N.macIdentity)) {}
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        var service: AndroidSelfOwnedMasterService? = null
        var tokens: LocalSessionTokens? = null
        try {
            val platform = DesktopSelfOwnedOriginalPlatform(os)
            val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
            try {
                val env = platform.captureEnvironment(work, profile, preparation = true)
                val reg = platform.provisionerRegistry(env, work)
                reg.openNative()
                try {
                    val p = SelfOwnedDesktopProvisionerV2(env, reg as SelfOwnedProvisionerRegistryStoreV2,
                        platform.provisionerKeys(env, reg, work), work)
                    val founding = LocalCompanyFoundingFactsV1(
                        SelfOwnedCompanyFactsV1("Fairness Co", "Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                        "Head", "head.one", LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE, LocalCompanyHeadPurposeV1.entries.toSet(),
                    )
                    val company = p.completeNewCompanyAndHead(
                        p.prepareNewCompanyAndHead(founding),
                        "synthetic-installer-pass".toCharArray(),
                        "synthetic-head-pass-2026".toCharArray(),
                    )
                    p.issueOriginalPreparation(
                        p.prepareOriginalBranch("Fairness Branch", company.rootFingerprint),
                        "installer.one",
                        "synthetic-installer-pass".toCharArray(),
                    )
                } finally { reg.closeNative() }
            } finally { withTimeout(30_000L) { work.requestClose { }.await() } }

            val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
            val coords = prepared.context.materialAtOpen.coordinates
            prepared.context.close()

            val installCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile)).context
            val installing = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(installCtx)).service
            service = installing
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
                ActivatedLocalPolicy(coords.scope, coords.firstActorId, Revision(0), grants, LocalSessionPolicy(2), ThrottlePolicy()),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                setOf(coords.deviceId),
            )
            val def = installing.prepareOriginalDefinition(account, Revision(1))
            var installed = installing.installOriginal(
                def.definition, "head.one", "synthetic-head-pass-2026".toCharArray(), "synthetic-owner-pass-2026".toCharArray(),
            )
            if (installed == LocalMasterInstallationOutcome.AcknowledgementPending) {
                installed = installing.resumeOriginalAcknowledgement()
            }
            assertIs<LocalMasterInstallationOutcome.Installed>(installed)
            assertTrue(installing.quiesceAndClose())
            service = null

            val opCtx = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile)).context
            val pubs = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                opCtx.readOriginalBusinessPublications(),
            ).value
            val registry = LocalBranchCommerceRegistry(
                CompanyPublicationSignatureVerifier { _, _, _, _ -> false },
                UnavailableSalesReturnPolicy,
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                nativePublications = pubs,
            )
            val opened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    opCtx, registry.commands, registry.reads, gate, registry.nativeOriginalImports,
                    registry.stockProjection, registry.historyProducer,
                ),
            )
            service = opened.service
            val endpoint = checkNotNull(opened.service.client as? LocalMasterEndpoint)
            val connId = checkNotNull(opened.service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(connId, LocalLoginIdentifier("owner.one"), "synthetic-owner-pass-2026".toCharArray(), false),
            )
            tokens = auth.tokens
            val credentials = LocalGatewayCredentials(connId, auth.tokens.access)
            gate.armed.set(true)
            block(opened.service, endpoint, credentials) {
                tokens?.destroy()
                tokens = null
            }
        } finally {
            tokens?.destroy()
            service?.quiesceAndClose()
            base.toFile().deleteRecursively()
        }
    }

    @Test
    fun recurringForegroundBelowGraceWindowStillAdmitsDiscoveryScanAndIntakeWithinFiniteBound(): Unit = runBlocking {
        val locator = NativeOriginalIntakeLocator(DomainId("42600000-0000-4000-8000-000000000001"))
        val gate = ControlledOriginalGate(locator)
        openOperationalWithGate(gate) { _, endpoint, credentials, _ ->
            assertNotNull(endpoint.nativeOriginalIntake, "Operational endpoint must expose nativeOriginalIntake")

            // Continuously submit foreground requests spaced 150 ms apart (< 250 ms grace window).
            // Without a finite deferral bound, every completion would reset the 250 ms grace clock
            // and neither the scan nor the discovered intake would ever run.
            val started = TimeSource.Monotonic.markNow()
            var foregroundCount = 0
            val foregroundLatenciesMs = mutableListOf<Long>()
            while ((!gate.scanObserved.isCompleted || !gate.acquireObserved.isCompleted) && foregroundCount < 40) {
                val t0 = TimeSource.Monotonic.markNow()
                val view = endpoint.current(credentials)
                assertIs<LocalSessionViewResult.Current>(view)
                foregroundLatenciesMs += t0.elapsedNow().inWholeMilliseconds
                foregroundCount++
                delay(150)
            }

            assertTrue(gate.scanObserved.isCompleted,
                "Background discovery scan was starved after $foregroundCount foreground calls (${started.elapsedNow()})")
            assertTrue(gate.acquireObserved.isCompleted,
                "Discovered background intake was starved after $foregroundCount foreground calls (${started.elapsedNow()})")
            // Bound check: both scan and intake must complete well within 40 spaced foreground calls.
            assertTrue(foregroundCount <= 25,
                "Expected bounded scheduling admission, took $foregroundCount foreground calls")
            // Active foreground requests stay responsive.
            val medianMs = foregroundLatenciesMs.sorted()[foregroundLatenciesMs.size / 2]
            assertTrue(medianMs < 1_000L, "Unexpected foreground latency degradation: median=${medianMs}ms")
        }
    }

    @Test
    fun retirementDrainsCleanlyWhenBothForegroundAndBackgroundQueuesAreOccupied(): Unit = runBlocking {
        val locatorA = NativeOriginalIntakeLocator(DomainId("42600000-0000-4000-8000-000000000010"))
        val locatorB = NativeOriginalIntakeLocator(DomainId("42600000-0000-4000-8000-000000000011"))
        val releaseAcquire = CompletableDeferred<Unit>()
        val gate = ControlledOriginalGate(locatorA, blockNextAcquire = releaseAcquire)
        try {
            openOperationalWithGate(gate) { service, endpoint, credentials, _ ->
                val intake = checkNotNull(endpoint.nativeOriginalIntake)
                // Wait until the single worker is actively holding locatorA in acquireOriginal.
                withTimeout(10_000L) { gate.acquireEntered.await() }
                // Occupy BOTH queues while the single worker is busy:
                // 1) background queue via discovery source
                val bgQueued = intake.enqueueDiscovered(locatorB, NativeOriginalDiscoverySource.REMOTE)
                assertEquals(NativeOriginalIntakeSubmission.QUEUED, bgQueued)
                // 2) foreground queue via current()
                val fgPending = async { endpoint.current(credentials) }
                delay(50)
                // Release the active worker and retire/close immediately while both queues are occupied.
                releaseAcquire.complete(Unit)
                val closed = withTimeout(15_000L) { service.quiesceAndClose() }
                assertTrue(closed, "Endpoint must quiesce and close cleanly with both queues occupied")
                // Queued foreground request must settle (either completed or unavailable), never hang.
                val fgResult = withTimeout(5_000L) { fgPending.await() }
                assertTrue(fgResult is LocalSessionViewResult.Current || fgResult is LocalSessionViewResult.Unavailable)
            }
        } finally {
            releaseAcquire.complete(Unit)
        }
    }
}
