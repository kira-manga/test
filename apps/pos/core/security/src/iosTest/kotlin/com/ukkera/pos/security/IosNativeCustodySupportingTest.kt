package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFAllocatorDefault
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionNone
import platform.Foundation.NSLock
import platform.Foundation.NSRunLoop
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import platform.posix.EACCES
import platform.posix.ENOENT
import platform.posix.ENOMEM
import platform.posix.EPERM
import platform.Foundation.NSTemporaryDirectory
import platform.posix.lstat
import platform.posix.stat
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Real iOS Simulator native custody tests covering #248 (boot session + private namespace),
 * #249 (Keychain P-256 signing & CryptoKit AES-256-GCM storage key + device-protected storage),
 * #232 (Keychain-backed P2pKit SDK identity store), #438 (256 KiB state cap vs > 256 KiB journal
 * custody), #440 (explicit unavailable-prerequisite failure on missing Keychain entitlements),
 * #462 (production vs simulator-fixture boundary), #465 (serialized boot-clock observation),
 * and #466 (native handle release on validation failure).
 *
 * Runs exclusively in the real `iosSimulatorArm64Test` binary on macOS/Xcode; uses zero mocks.
 * If the simulator test host lacks `keychain-access-groups` entitlements and Apple
 * Security.framework refuses writes with `-34018` (`errSecMissingEntitlement`), these tests MUST
 * fail loudly with an explicit `UNAVAILABLE_PREREQUISITE` classification rather than silently
 * passing (#440).
 */
@OptIn(ExperimentalForeignApi::class)
class IosNativeCustodySupportingTest {
    private enum class KeychainPrerequisiteOutcome {
        UNAVAILABLE_MISSING_ENTITLEMENT,
        UNEXPECTED_FAILURE,
    }

    private fun syntheticAppIdentity(): SelfOwnedIosActiveAppIdentityV2 =
        SelfOwnedIosActiveAppIdentityV2(
            bundleIdentifier = "com.ukkera.pos.local",
            appIdGroup = "TEAM123456.com.ukkera.pos.local",
        )

    private fun freshContainerBase(): String {
        val path = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-custody-${DomainId.random().value}"
        NSFileManager.defaultManager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
        return path
    }

    private fun trainingSlot1(): SelfOwnedIosCompositionNamespaceV1 =
        SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, LocalTrainingCompositionSlot.TRAINING_1)

    private fun classifyKeychainFailure(failure: Throwable): KeychainPrerequisiteOutcome =
        if (failure.message?.contains("-34018") == true) {
            KeychainPrerequisiteOutcome.UNAVAILABLE_MISSING_ENTITLEMENT
        } else {
            KeychainPrerequisiteOutcome.UNEXPECTED_FAILURE
        }

    private inline fun <T> requireKeychainPrerequisite(label: String, block: () -> T): T =
        try {
            block()
        } catch (failure: IllegalStateException) {
            when (classifyKeychainFailure(failure)) {
                KeychainPrerequisiteOutcome.UNAVAILABLE_MISSING_ENTITLEMENT ->
                    throw AssertionError(
                        "UNAVAILABLE_PREREQUISITE[errSecMissingEntitlement/-34018] for $label: " +
                            "simulator test host lacked keychain-access-groups entitlement; refusing silent pass",
                        failure,
                    )
                KeychainPrerequisiteOutcome.UNEXPECTED_FAILURE -> throw failure
            }
        }

    private inline fun <T> withDiagnosticMessage(label: String, block: () -> T): T =
        try {
            block()
        } catch (t: Throwable) {
            throw AssertionError("$label failed: ${t::class.simpleName}: ${t.message}", t)
        }

    @Test
    fun iosOriginalBootSessionIsMonotonicAndConsistent() {
        val boot = IosOriginalBootSession.observe()
        val first = boot.elapsedMillis()
        val second = boot.elapsedMillis()
        assertTrue(boot.identity.bootSessionUuid.isNotBlank())
        assertTrue(first >= 0L)
        assertTrue(second >= first, "Monotonic elapsed clock must never go backwards")
    }

    @Test
    fun iosBootSessionFallsBackToStableProcessScopedUuidWhenSandboxDeniesSysctl() {
        for (deniedErrno in listOf(EPERM, EACCES, ENOENT)) {
            val state = IosOriginalBootSession.BootIdResolutionState()
            var mintedCount = 0
            val mintedUuid = "12345678-90ab-4def-8123-456789abcdef"
            var nanos = 10_000_000uL

            val observerA = IosOriginalBootSession.observeWith(
                bootIdReader = {
                    state.resolve(
                        sysctlReader = { IosOriginalBootSession.SysctlBootUuidRead.Failed(deniedErrno) },
                        fallbackUuidGenerator = {
                            mintedCount += 1
                            mintedUuid
                        },
                    )
                },
                monotonicNanosReader = {
                    nanos += 1_000_000uL
                    nanos
                },
            )
            val observerB = IosOriginalBootSession.observeWith(
                bootIdReader = {
                    state.resolve(
                        sysctlReader = { IosOriginalBootSession.SysctlBootUuidRead.Failed(deniedErrno) },
                        fallbackUuidGenerator = {
                            mintedCount += 1
                            "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
                        },
                    )
                },
                monotonicNanosReader = {
                    nanos += 1_000_000uL
                    nanos
                },
            )

            assertEquals(1, mintedCount, "Fallback UUID must be minted once per process for errno=$deniedErrno")
            assertEquals(SelfOwnedIosBootSessionV1(mintedUuid), observerA.identity)
            assertEquals(observerA.identity, observerB.identity)
            val t1 = observerA.elapsedMillis()
            val t2 = observerA.elapsedMillis()
            assertTrue(t2 >= t1, "Monotonic elapsed time must keep advancing under sandbox fallback")

            // Once fallback is established, a sudden transition back to a kernel UUID must fail closed.
            assertFailsWith<IllegalStateException> {
                state.resolve(
                    sysctlReader = {
                        IosOriginalBootSession.SysctlBootUuidRead.Value(
                            "99999999-8888-4777-8666-555555555555",
                        )
                    },
                    fallbackUuidGenerator = { mintedUuid },
                )
            }
        }

        // Unexpected non-sandbox errno must still fail closed even before any kernel observation.
        val nonSandboxState = IosOriginalBootSession.BootIdResolutionState()
        assertFailsWith<IllegalStateException> {
            nonSandboxState.resolve(
                sysctlReader = { IosOriginalBootSession.SysctlBootUuidRead.Failed(ENOMEM) },
                fallbackUuidGenerator = { "12345678-90ab-4def-8123-456789abcdef" },
            )
        }

        // Once kern.bootsessionuuid has succeeded, a later EPERM must fail closed and permanently retire observer.
        val observedKernelState = IosOriginalBootSession.BootIdResolutionState()
        val kernelUuid = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        var sysctlResult: IosOriginalBootSession.SysctlBootUuidRead =
            IosOriginalBootSession.SysctlBootUuidRead.Value(kernelUuid)
        var kernelNanos = 20_000_000uL
        val kernelObserver = IosOriginalBootSession.observeWith(
            bootIdReader = {
                observedKernelState.resolve(
                    sysctlReader = { sysctlResult },
                    fallbackUuidGenerator = { "12345678-90ab-4def-8123-456789abcdef" },
                )
            },
            monotonicNanosReader = {
                kernelNanos += 1_000_000uL
                kernelNanos
            },
        )
        assertEquals(SelfOwnedIosBootSessionV1(kernelUuid), kernelObserver.identity)
        assertTrue(kernelObserver.elapsedMillis() >= 20L)
        sysctlResult = IosOriginalBootSession.SysctlBootUuidRead.Failed(EPERM)
        assertFailsWith<IllegalStateException> { kernelObserver.elapsedMillis() }
        // Even if sysctl succeeds again later, the observer remains permanently retired.
        sysctlResult = IosOriginalBootSession.SysctlBootUuidRead.Value(kernelUuid)
        val retiredError = assertFailsWith<IllegalStateException> { kernelObserver.elapsedMillis() }
        assertTrue(retiredError.message?.contains("retired") == true)

        // Concurrent multi-thread fallback resolution must mint exactly once and return the same UUID.
        runBlocking {
            val concurrentState = IosOriginalBootSession.BootIdResolutionState()
            val mintLock = NSLock()
            var concurrentMints = 0
            val results = (1..8).map {
                async(Dispatchers.Default) {
                    concurrentState.resolve(
                        sysctlReader = { IosOriginalBootSession.SysctlBootUuidRead.Failed(EPERM) },
                        fallbackUuidGenerator = {
                            mintLock.lock()
                            try {
                                concurrentMints += 1
                                "11111111-2222-4333-8444-555555555555"
                            } finally {
                                mintLock.unlock()
                            }
                        },
                    )
                }
            }.map { it.await() }
            assertEquals(1, concurrentMints, "Concurrent fallback callers must mint exactly one UUID")
            assertTrue(results.all { it == SelfOwnedIosBootSessionV1("11111111-2222-4333-8444-555555555555") })
        }
    }

    @Test
    fun iosInstalledIdentityMainQueueHelperFailsClosedOnErrorTimeoutAndRunsOnMainFromBackground() {
        // 1. Inline main-thread fast path + non-positive timeout guard.
        assertEquals("ok", IosInstalledApplicationIdentity.observeOnMainQueueBounded(1_000_000_000L) { "ok" })
        assertNull(IosInstalledApplicationIdentity.observeOnMainQueueBounded(1_000_000_000L) {
            error("simulated UIKit read failure")
        })
        assertNull(IosInstalledApplicationIdentity.observeOnMainQueueBounded(0L) { "never" })
        assertNull(IosInstalledApplicationIdentity.observeOnMainQueueBounded(-1L) { "never" })

        // 2. Non-positive timeout from background thread must return null without running block.
        runBlocking {
            var executed = false
            val res = async(Dispatchers.Default) {
                IosInstalledApplicationIdentity.observeOnMainQueueBounded(0L) {
                    executed = true
                    "never"
                }
            }.await()
            assertNull(res)
            assertFalse(executed, "Non-positive timeout must not execute block")
        }

        // 3. Blocked main thread: background caller must time out cleanly without deadlocking.
        runBlocking {
            val timedOut = async(Dispatchers.Default) {
                IosInstalledApplicationIdentity.observeOnMainQueueBounded(50_000_000L) {
                    "blocked-main"
                }
            }.await()
            assertNull(timedOut, "Background observation must fail closed when main queue is blocked")
        }
        // Drain the queued main-thread closure from test 3 so it doesn't interfere with test 4.
        NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.05))

        // 4. Active main run loop: background caller hops to main queue and gets value (or null on throw).
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val successDone = CompletableDeferred<Pair<Boolean, String>?>()
            scope.launch {
                val observed = IosInstalledApplicationIdentity.observeOnMainQueueBounded(2_000_000_000L) {
                    NSThread.isMainThread to "from-main-queue"
                }
                successDone.complete(observed)
            }
            val successDeadline = NSDate.dateWithTimeIntervalSinceNow(2.0).timeIntervalSinceReferenceDate
            while (!successDone.isCompleted && NSDate().timeIntervalSinceReferenceDate < successDeadline) {
                NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
            }
            assertTrue(successDone.isCompleted, "Background main-queue hop must complete while main runloop pumps")
            val successValue = runBlocking { successDone.await() }
            assertEquals(true to "from-main-queue", successValue)

            val failureDone = CompletableDeferred<String?>()
            scope.launch {
                val observed = IosInstalledApplicationIdentity.observeOnMainQueueBounded(2_000_000_000L) {
                    error("main-queue failure")
                }
                failureDone.complete(observed)
            }
            val failureDeadline = NSDate.dateWithTimeIntervalSinceNow(2.0).timeIntervalSinceReferenceDate
            while (!failureDone.isCompleted && NSDate().timeIntervalSinceReferenceDate < failureDeadline) {
                NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
            }
            assertTrue(failureDone.isCompleted, "Failed main-queue hop must settle without hanging")
            assertNull(runBlocking { failureDone.await() })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun iosBootSessionSerializesOverlappingObservationsAndRetiresOnBackwardOrBootChange() = runBlocking {
        val bootIdA = SelfOwnedIosBootSessionV1("11111111-2222-3333-4444-555555555555")
        val bootIdB = SelfOwnedIosBootSessionV1("66666666-7777-8888-9999-aaaaaaaaaaaa")

        // 1. Overlapping concurrent observations MUST be serialized so an earlier tick cannot
        // complete after a later tick and falsely retire a healthy observer (#465).
        val counterLock = NSLock()
        var currentBoot = bootIdA
        var nextTickNanos = 10_000_000uL
        var activeInsideObservation = 0
        var maxConcurrentObservations = 0
        var bootReadCount = 0
        val events = mutableListOf<String>()
        val firstCallerInsideSecondBootRead = CompletableDeferred<Unit>()
        val allowFirstCallerFinish = CompletableDeferred<Unit>()
        var initialized = false

        val observer = IosOriginalBootSession.observeWith(
            bootIdReader = {
                counterLock.lock()
                val readNumber = ++bootReadCount
                val isInitialized = initialized
                val boot = currentBoot
                if (isInitialized) {
                    if (readNumber % 2 == 1) {
                        activeInsideObservation += 1
                        if (activeInsideObservation > maxConcurrentObservations) {
                            maxConcurrentObservations = activeInsideObservation
                        }
                        events += "enter-$readNumber"
                    }
                }
                counterLock.unlock()

                if (isInitialized && readNumber == 6) {
                    // First concurrent caller pauses BEFORE updating lastNanos and BEFORE releasing
                    // the lock; without serialization, the second caller would enter here and race.
                    firstCallerInsideSecondBootRead.complete(Unit)
                    runBlocking { allowFirstCallerFinish.await() }
                }

                counterLock.lock()
                if (isInitialized && readNumber % 2 == 0) {
                    events += "exit-$readNumber"
                    activeInsideObservation -= 1
                }
                counterLock.unlock()
                boot
            },
            monotonicNanosReader = {
                counterLock.lock()
                try {
                    val value = nextTickNanos
                    nextTickNanos += 10_000_000uL
                    value
                } finally {
                    counterLock.unlock()
                }
            },
        )
        counterLock.lock()
        initialized = true
        counterLock.unlock()

        val firstCall = async(Dispatchers.Default) { observer.elapsedMillis() }
        firstCallerInsideSecondBootRead.await()
        val secondCall = async(Dispatchers.Default) { observer.elapsedMillis() }
        // Give the second caller time to reach the observer lock while the first is still inside.
        delay(50)
        allowFirstCallerFinish.complete(Unit)

        val firstMillis = firstCall.await()
        val secondMillis = secondCall.await()
        assertEquals(1, maxConcurrentObservations, "Boot observations must not overlap concurrently")
        assertTrue(secondMillis >= firstMillis, "Serialized observations must stay monotonic")
        assertEquals(listOf("enter-5", "exit-6", "enter-7", "exit-8"), events)
        // Healthy observer must remain active for further calls.
        assertTrue(observer.elapsedMillis() >= secondMillis)

        // 2. Genuine backward tick MUST throw and permanently retire the observer.
        var tickForBackward = 50_000_000uL
        val backwardObserver = IosOriginalBootSession.observeWith(
            bootIdReader = { bootIdA },
            monotonicNanosReader = { tickForBackward },
        )
        assertEquals(50L, backwardObserver.elapsedMillis())
        tickForBackward = 49_000_000uL
        assertFailsWith<IllegalStateException> { backwardObserver.elapsedMillis() }
        // Even if the clock later advances past 50ms, the retired observer stays permanently retired.
        tickForBackward = 80_000_000uL
        val retiredAfterBackward = assertFailsWith<IllegalStateException> { backwardObserver.elapsedMillis() }
        assertTrue(retiredAfterBackward.message?.contains("retired") == true)

        // 3. Genuine changed boot UUID MUST throw and permanently retire the observer.
        var changingBoot = bootIdA
        var tickForBootChange = 100_000_000uL
        val bootChangeObserver = IosOriginalBootSession.observeWith(
            bootIdReader = { changingBoot },
            monotonicNanosReader = {
                tickForBootChange += 1_000_000uL
                tickForBootChange
            },
        )
        assertTrue(bootChangeObserver.elapsedMillis() >= 100L)
        changingBoot = bootIdB
        assertFailsWith<IllegalStateException> { bootChangeObserver.elapsedMillis() }
        changingBoot = bootIdA
        val retiredAfterBootChange = assertFailsWith<IllegalStateException> { bootChangeObserver.elapsedMillis() }
        assertTrue(retiredAfterBootChange.message?.contains("retired") == true)
    }

    @Test
    fun iosProductionNamespaceRefusesMissingObservationAndWrongTarget() {
        val expected = syntheticAppIdentity()
        val wrongTarget = SelfOwnedIosActiveAppIdentityV2(
            bundleIdentifier = "com.example.foreign.app",
            appIdGroup = "FOREIGN999.com.example.foreign.app",
        )
        val slot = trainingSlot1()

        // Production API unconditionally enforces installed-target observation and OS container (#462).
        // On simulator (missing physical-device code-signed observation) or wrong target, both
        // createNew and openExisting MUST fail closed.
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedOriginalNamespace.createNew(expected, slot)
        }
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedOriginalNamespace.openExisting(expected, slot)
        }
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedOriginalNamespace.createNew(wrongTarget, slot)
        }
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedOriginalNamespace.openExisting(wrongTarget, slot)
        }
    }

    @Test
    fun iosPrivateNamespaceCreateReopenAtomicReplaceAndFailClosedOnMissing() = withDiagnosticMessage("namespace") {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val missingSlot = SelfOwnedIosCompositionNamespaceV1(
            LocalSetupCompositionMode.TRAINING,
            LocalTrainingCompositionSlot.TRAINING_2,
        )
        // openExisting MUST fail closed on an absent target — never silently create.
        assertFailsWith<IllegalStateException> {
            IosSimulatorFixtureNamespace.openExisting(
                expectedTarget = expected,
                composition = missingSlot,
                baseContainerPath = base,
            )
        }

        val slot = trainingSlot1()
        val created = IosSimulatorFixtureNamespace.createNew(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
        )
        val firstIdentity: SelfOwnedIosNamespaceV1
        try {
            assertTrue(created.createdThisLifetime)
            firstIdentity = created.identity()
            assertTrue(firstIdentity.backupExcluded)
            assertTrue(firstIdentity.directoryInode != 0L)
            assertTrue(firstIdentity.lockInode != 0L)
            assertTrue(firstIdentity.databaseDirectoryInode != 0L)
            assertNull(created.readFile("state.bin", 4096))

            val payload = "ukkera-ios-namespace-v1".encodeToByteArray()
            created.replaceFileAtomic("state.bin", payload, 4096)
            assertContentEquals(payload, created.readFile("state.bin", 4096))

            val exclusive = "ukkera-ios-archive-v1".encodeToByteArray()
            created.createExclusiveFile("archive-01.bin", exclusive, 4096)
            assertContentEquals(exclusive, created.readFile("archive-01.bin", 4096))
            assertTrue("archive-01.bin" in created.listFileNames("archive-"))
            // Exclusive creation MUST refuse duplicate filenames.
            assertFailsWith<IllegalStateException> {
                created.createExclusiveFile("archive-01.bin", exclusive, 4096)
            }

            // Second concurrent createNew on the same slot MUST fail closed.
            assertFailsWith<IllegalStateException> {
                IosSimulatorFixtureNamespace.createNew(
                    expectedTarget = expected,
                    composition = slot,
                    baseContainerPath = base,
                )
            }
        } finally {
            created.close()
        }

        // Cold reopen preserves exact inodes, volume, backup-exclusion, and written files.
        val reopened = IosSimulatorFixtureNamespace.openExisting(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
        )
        try {
            assertFalse(reopened.createdThisLifetime)
            val secondIdentity = reopened.identity()
            assertEquals(firstIdentity.directoryInode, secondIdentity.directoryInode)
            assertEquals(firstIdentity.lockInode, secondIdentity.lockInode)
            assertEquals(firstIdentity.databaseDirectoryInode, secondIdentity.databaseDirectoryInode)
            assertEquals(firstIdentity.volumeId, secondIdentity.volumeId)
            assertContentEquals("ukkera-ios-namespace-v1".encodeToByteArray(), reopened.readFile("state.bin", 4096))
            reopened.deleteFileIfPresent("state.bin")
            assertNull(reopened.readFile("state.bin", 4096))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun iosSigningKeyAcquisitionReleasesAllHandlesOnceOnEveryRefusalAndTransfersOnSuccess() {
        class TrackedNativeHandle(val label: String, val cfRef: CFDataRef) {
            var releases: Int = 0
            fun releaseOnce() {
                releases += 1
                if (releases == 1) {
                    CFRelease(cfRef)
                }
            }
        }

        fun allocateHandle(label: String): TrackedNativeHandle {
            val raw = label.encodeToByteArray()
            val ref = raw.usePinned { pinned ->
                checkNotNull(CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret(), raw.size.toLong()))
            }
            return TrackedNativeHandle(label, ref)
        }

        val validPoint = ByteArray(65) { idx -> if (idx == 0) 4.toByte() else ((idx % 251) + 1).toByte() }
        val mismatchedPoint = ByteArray(65) { idx -> if (idx == 0) 4.toByte() else 0x5A.toByte() }

        // 1. Normal successful handoff transfers both handles without releasing either.
        val okPriv = allocateHandle("ok-priv")
        val okPub = allocateHandle("ok-pub")
        var handedOffPoint: ByteArray? = null
        val okOwner = IosSelfOwnedSigningKey.completeKeyAcquisition(
            privateKey = okPriv,
            derivePublicKey = { okPub },
            extractPublicPoint = { validPoint.copyOf() },
            expectedPublicPoint = validPoint,
            provePossession = { _, _ -> },
            releaseHandle = { it.releaseOnce() },
            buildOwner = { priv, pub, pt ->
                handedOffPoint = pt
                Triple(priv, pub, pt)
            },
        )
        assertSame(okPriv, okOwner.first)
        assertSame(okPub, okOwner.second)
        assertEquals(0, okPriv.releases)
        assertEquals(0, okPub.releases)
        assertContentEquals(validPoint, assertNotNull(handedOffPoint))
        okPub.releaseOnce()
        okPriv.releaseOnce()
        assertEquals(1, okPub.releases)
        assertEquals(1, okPriv.releases)

        // 2. Public-point mismatch MUST release BOTH public and private handles once and zero the point (#466).
        val mismatchPriv = allocateHandle("mismatch-priv")
        val mismatchPub = allocateHandle("mismatch-pub")
        lateinit var extractedMismatchPoint: ByteArray
        val mismatchFailure = assertFailsWith<IllegalStateException> {
            IosSelfOwnedSigningKey.completeKeyAcquisition(
                privateKey = mismatchPriv,
                derivePublicKey = { mismatchPub },
                extractPublicPoint = { validPoint.copyOf().also { extractedMismatchPoint = it } },
                expectedPublicPoint = mismatchedPoint,
                provePossession = { _, _ -> error("must not run after public-point mismatch") },
                releaseHandle = { it.releaseOnce() },
                buildOwner = { _, _, _ -> error("must not construct owner after mismatch") },
            )
        }
        assertTrue(mismatchFailure.message?.contains("public point does not match") == true)
        assertEquals(1, mismatchPub.releases, "Derived public handle must be released once on mismatch")
        assertEquals(1, mismatchPriv.releases, "Private handle must be released once on mismatch")
        assertTrue(extractedMismatchPoint.all { it == 0.toByte() }, "Extracted point must be zeroed on refusal")

        // 3. extractPublicPoint failure MUST release BOTH public and private handles once.
        val extractPriv = allocateHandle("extract-priv")
        val extractPub = allocateHandle("extract-pub")
        val extractFailure = assertFailsWith<IllegalStateException> {
            IosSelfOwnedSigningKey.completeKeyAcquisition(
                privateKey = extractPriv,
                derivePublicKey = { extractPub },
                extractPublicPoint = { error("simulated export failure") },
                expectedPublicPoint = null,
                provePossession = { _, _ -> },
                releaseHandle = { it.releaseOnce() },
                buildOwner = { _, _, _ -> Unit },
            )
        }
        assertEquals("simulated export failure", extractFailure.message)
        assertEquals(1, extractPub.releases)
        assertEquals(1, extractPriv.releases)

        // 4. provePossession failure MUST release BOTH handles once and preserve suppressed cleanup failure.
        val provePriv = allocateHandle("prove-priv")
        val provePub = allocateHandle("prove-pub")
        lateinit var extractedProvePoint: ByteArray
        val cleanupUncertainty = IllegalStateException("simulated public-key release fault")
        val proveFailure = assertFailsWith<IllegalStateException> {
            IosSelfOwnedSigningKey.completeKeyAcquisition(
                privateKey = provePriv,
                derivePublicKey = { provePub },
                extractPublicPoint = { validPoint.copyOf().also { extractedProvePoint = it } },
                expectedPublicPoint = validPoint,
                provePossession = { _, _ -> error("simulated possession failure") },
                releaseHandle = { handle ->
                    handle.releaseOnce()
                    if (handle === provePub) throw cleanupUncertainty
                },
                buildOwner = { _, _, _ -> Unit },
            )
        }
        assertEquals("simulated possession failure", proveFailure.message)
        assertEquals(1, provePub.releases)
        assertEquals(1, provePriv.releases, "Private handle must still be released even when public cleanup throws")
        assertTrue(extractedProvePoint.all { it == 0.toByte() })
        assertTrue(
            proveFailure.suppressedExceptions.any { it === cleanupUncertainty },
            "Original failure must preserve cleanup uncertainty as suppressed exception",
        )
    }

    @Test
    fun iosKeychainMissingEntitlementIsNeverSilentlyPassedAndClassifiedAsUnavailablePrerequisite() {
        val typed = assertFailsWith<IosKeychainEntitlementUnavailableException> {
            throwIfMissingKeychainEntitlement("synthetic-keychain-op", -34018)
        }
        assertEquals(-34018, typed.osStatus)
        assertTrue(
            typed.message?.contains("UNAVAILABLE_PREREQUISITE[errSecMissingEntitlement/-34018]") == true,
            "Typed missing-entitlement exception must carry explicit UNAVAILABLE_PREREQUISITE classification",
        )
        val entitlementError = assertFailsWith<AssertionError> {
            requireKeychainPrerequisite("synthetic-keychain-op") {
                throw typed
            }
        }
        assertTrue(
            entitlementError.message?.contains("UNAVAILABLE_PREREQUISITE[errSecMissingEntitlement/-34018]") == true,
            "Missing Keychain entitlement must fail with explicit UNAVAILABLE_PREREQUISITE classification",
        )
        val unexpected = assertFailsWith<IllegalStateException> {
            requireKeychainPrerequisite("synthetic-keychain-op") {
                error("SecItemAdd failed with OSStatus -25299")
            }
        }
        assertTrue(unexpected.message?.contains("-25299") == true)
    }

    @Test
    fun iosStorageKeyAndNamespacePreserve256KiBStateCapWhileSupportingLargerJournalPayloads() =
        withDiagnosticMessage("journalSizing") {
            val expected = syntheticAppIdentity()
            val base = freshContainerBase()
            val slot = trainingSlot1()
            val keyId = DomainId.random()
            val purpose = "journal-cap-${keyId.value.take(12)}"
            val aad = "ukkera.ios.test.journal-cap/v1|${keyId.value}".encodeToByteArray()

            val ns = IosSimulatorFixtureNamespace.createNew(expected, slot, base)
            val key = requireKeychainPrerequisite("storageKey.createNew(journalCap)") {
                IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
            }
            val overStateCap = ByteArray(SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES + 1) { (it % 251).toByte() }
            val largeJournalPlaintext = ByteArray(SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES + 64 * 1024) {
                ((it * 7) % 251).toByte()
            }
            val journalScope = "intent-0123456789abcdef0123456789abcdef"
            val maxJournalPlain = 512 * 1024
            val maxJournalFile = maxJournalPlain + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
            try {
                // Unrelated native state APIs MUST keep the strict 256 KiB cap (#438), and the
                // legacy root journal API MUST refuse unrelated filenames leaving prior state intact.
                val priorStateBytes = "prior-state-bytes-v1".encodeToByteArray()
                ns.replaceFileAtomic("state.bin", priorStateBytes, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                assertFailsWith<IllegalArgumentException> { key.seal(overStateCap, aad) }
                assertFailsWith<IllegalArgumentException> {
                    ns.replaceFileAtomic("oversize.bin", overStateCap, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                }
                assertFailsWith<IllegalArgumentException> {
                    ns.replaceFileAtomic("oversize.bin", overStateCap, overStateCap.size)
                }
                assertFailsWith<IllegalArgumentException> {
                    ns.replaceLegacyRootJournalFileAtomic("state.bin", overStateCap, overStateCap.size)
                }
                assertFailsWith<IllegalArgumentException> {
                    ns.createExclusiveLegacyRootJournalFile("other-state.bin", overStateCap, overStateCap.size)
                }
                assertFailsWith<IllegalArgumentException> {
                    ns.readLegacyRootJournalFile("state.bin", overStateCap.size)
                }
                assertFailsWith<IllegalArgumentException> {
                    ns.listLegacyRootJournalFileNames("")
                }
                // Legacy root journal filenames enforce their exact per-kind ceilings (#438).
                assertFailsWith<IllegalArgumentException> {
                    ns.readLegacyRootJournalFile(
                        "ios-client-credentials.manifest.enc",
                        4 * 1024 * 1024 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES + 1,
                    )
                }
                assertFailsWith<IllegalArgumentException> {
                    ns.readLegacyRootJournalFile(
                        "ios-client-intent-archive-op1.enc",
                        256 * 1024 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES + 1,
                    )
                }
                assertFailsWith<IllegalArgumentException> {
                    ns.readLegacyRootJournalFile(
                        "ios-client-intents.manifest.enc",
                        21_237_760 + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES + 1,
                    )
                }
                assertContentEquals(
                    priorStateBytes,
                    assertNotNull(ns.readFile("state.bin", SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)),
                )

                // Journal APIs accept payloads > 256 KiB and account for the exact 28-byte AES-GCM overhead (#438).
                val sealedJournal = key.sealJournal(largeJournalPlaintext, aad, maxJournalPlain)
                assertEquals(
                    largeJournalPlaintext.size + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES,
                    sealedJournal.size,
                )
                assertContentEquals(largeJournalPlaintext, key.openJournal(sealedJournal, aad, maxJournalPlain))

                ns.replaceJournalFileAtomic(journalScope, "manifest.enc", sealedJournal, maxJournalFile)
                val readBack = assertNotNull(ns.readJournalFile(journalScope, "manifest.enc", maxJournalFile))
                assertContentEquals(sealedJournal, readBack)

                // Exact over-limit refusal on both CryptoKit journal sealing and namespace journal file writes
                // MUST fail closed and leave the previously committed journal file intact.
                val overJournalCap = ByteArray(maxJournalPlain + 1) { 0x3C.toByte() }
                assertFailsWith<IllegalArgumentException> { key.sealJournal(overJournalCap, aad, maxJournalPlain) }
                assertFailsWith<IllegalArgumentException> {
                    ns.replaceJournalFileAtomic(journalScope, "manifest.enc", ByteArray(maxJournalFile + 1) { 1 }, maxJournalFile)
                }
                assertContentEquals(
                    sealedJournal,
                    assertNotNull(ns.readJournalFile(journalScope, "manifest.enc", maxJournalFile)),
                )
            } finally {
                key.close()
                ns.close()
            }

            // Cold reopen of namespace + Keychain key preserves the > 256 KiB journal file byte-exact.
            val ns2 = IosSimulatorFixtureNamespace.openExisting(expected, slot, base)
            val key2 = requireKeychainPrerequisite("storageKey.reopenExistingOnly(journalCap)") {
                IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
            }
            try {
                val reopenedSealed = assertNotNull(ns2.readJournalFile(journalScope, "manifest.enc", maxJournalFile))
                assertContentEquals(largeJournalPlaintext, key2.openJournal(reopenedSealed, aad, maxJournalPlain))
            } finally {
                key2.close()
                ns2.close()
            }
        }

    @Test
    fun iosKeychainStorageKeyAndDeviceProtectedLocalStorageSealOpenAndRejectTamper() = runBlocking { withDiagnosticMessage("storageKey") {
        val keyId = DomainId.random()
        val storageRef = ProtectedStorageKeyReference(keyId)
        val slot = trainingSlot1()
        val purpose = "storage-${keyId.value.take(12)}"

        // reopenExistingOnly MUST fail closed when key does not exist in Keychain.
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        }

        val created = requireKeychainPrerequisite("IosSelfOwnedStorageKey.createNew") {
            IosSelfOwnedStorageKey.createNew(slot, purpose, keyId, appIdGroup = null)
        }
        val envelope: ByteArray
        val aad = "ukkera.ios.test.aad/v1|${keyId.value}".encodeToByteArray()
        val plaintext = "sensitive-local-account-row-v1".encodeToByteArray()
        try {
            envelope = created.seal(plaintext, aad)
            assertFalse(envelope.contentEquals(plaintext))
            assertContentEquals(plaintext, created.open(envelope, aad))

            // Tampered AAD must fail closed.
            assertFailsWith<Throwable> {
                created.open(envelope, "tampered-aad".encodeToByteArray())
            }
            // Tampered ciphertext must fail closed.
            val corrupted = envelope.copyOf()
            corrupted[corrupted.lastIndex] = (corrupted[corrupted.lastIndex].toInt() xor 0xFF).toByte()
            assertFailsWith<Throwable> {
                created.open(corrupted, aad)
            }

            // DeviceProtectedLocalStorage adapter binds exact key reference, binding, and lifetime.
            val protectedStorage = IosDeviceProtectedLocalStorage(
                expectedReference = storageRef,
                storageKey = created,
                requireCurrentLifetime = { true },
            )
            val binding = ProtectedLocalBinding(
                key = ProtectedLocalRecordKey.Account(
                    scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()),
                    actorId = DomainId.random(),
                ),
                revision = Revision(1),
            )
            val sealedResult = assertIs<LocalSealResult.Sealed>(protectedStorage.seal(storageRef, binding, plaintext))
            assertEquals(storageRef, sealedResult.record.keyReference)
            val openedResult = assertIs<LocalOpenResult.Opened>(
                protectedStorage.open(storageRef, binding, sealedResult.record),
            )
            assertContentEquals(plaintext, openedResult.copyPlaintext())
            assertIs<LocalSealResult.Unavailable>(
                protectedStorage.seal(ProtectedStorageKeyReference(DomainId.random()), binding, plaintext),
            )

            // Pepper HMAC-SHA-256 works through CryptoKit over the same Keychain key.
            val pepperRef = ProtectedPepperReference(keyId)
            val pepper = created.asDeviceProtectedPepper(pepperRef)
            val mac1 = assertIs<PepperMacResult.Authenticated>(pepper.hmacSha256(pepperRef, plaintext))
            val mac2 = assertIs<PepperMacResult.Authenticated>(pepper.hmacSha256(pepperRef, plaintext))
            assertContentEquals(mac1.copyTag(), mac2.copyTag())
        } finally {
            created.close()
        }

        // Reopen existing Keychain key across cold lifecycle and decrypt original envelope.
        val reopened = IosSelfOwnedStorageKey.reopenExistingOnly(slot, purpose, keyId, appIdGroup = null)
        try {
            assertContentEquals(plaintext, reopened.open(envelope, aad))
        } finally {
            reopened.close()
        }
    } }

    @Test
    fun iosKeychainSigningKeySignsVerifiesAndSurvivesReopen() = withDiagnosticMessage("signingKey") {
        val binding = IosSelfOwnedSigningKeyBinding(
            composition = trainingSlot1(),
            rootId = DomainId.random(),
            signingKeyId = DomainId.random(),
            appIdGroup = null,
        )

        assertFailsWith<IllegalStateException> {
            IosSelfOwnedSigningKey.reopenExistingOnly(binding, SelfOwnedKeyProtectionV1.OS_ISOLATED)
        }

        val created = requireKeychainPrerequisite("IosSelfOwnedSigningKey.createAfterForcedIntent") {
            IosSelfOwnedSigningKey.createAfterForcedIntent(binding, SelfOwnedKeyProtectionV1.OS_ISOLATED)
        }
        val payload = "ukkera-ios-signing-payload-v1".encodeToByteArray()
        val pubPoint: ByteArray
        val sig: ByteArray
        try {
            pubPoint = created.uncompressedPublicPoint()
            assertEquals(65, pubPoint.size)
            sig = created.signBindingBody(payload)
            assertTrue(sig.isNotEmpty())
            assertTrue(created.verifyDomainSeparated(SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, payload, sig))
            assertFalse(
                created.verifyDomainSeparated(
                    SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN,
                    "tampered".encodeToByteArray(),
                    sig,
                ),
            )
        } finally {
            created.close()
        }

        // Mismatched expectedPublicPoint MUST fail closed and cleanly release both native refs (#466).
        val wrongPoint = pubPoint.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        assertFailsWith<IllegalStateException> {
            IosSelfOwnedSigningKey.reopenExistingOnly(
                binding = binding,
                protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                expectedPublicPoint = wrongPoint,
            )
        }

        val reopened = IosSelfOwnedSigningKey.reopenExistingOnly(
            binding = binding,
            protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
            expectedPublicPoint = pubPoint,
        )
        try {
            assertContentEquals(pubPoint, reopened.uncompressedPublicPoint())
            assertTrue(reopened.verifyDomainSeparated(SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, payload, sig))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun iosKeychainSdkIdentityStoreCreatesReopensAndFailsClosedWhenMissing() = withDiagnosticMessage("sdkIdentity") {
        val slot = trainingSlot1()
        val allocationId = DomainId.random()
        val store = IosKeychainSdkIdentityStore(slot, allocationId, appIdGroup = null)

        val initial = requireKeychainPrerequisite("IosKeychainSdkIdentityStore.readExistingIdentityBlob") {
            store.readExistingIdentityBlob()
        }
        assertNull(initial)
        val blob = "ukkera-ios-p2pkit-identity-blob-v1-${allocationId.value}".encodeToByteArray()
        requireKeychainPrerequisite("IosKeychainSdkIdentityStore.createIdentityBlobExclusive") {
            store.createIdentityBlobExclusive(blob)
        }
        assertContentEquals(blob, assertNotNull(store.readExistingIdentityBlob()))

        // Exclusive creation MUST refuse overwriting an existing identity blob.
        assertFailsWith<IllegalStateException> {
            store.createIdentityBlobExclusive("replacement".encodeToByteArray())
        }

        val reopened = IosKeychainSdkIdentityStore(slot, allocationId, appIdGroup = null)
        assertContentEquals(blob, assertNotNull(reopened.readExistingIdentityBlob()))
    }

    @Test
    fun iosNamespaceEnforcesObservedFileProtectionOnCreateReopenAndReplaceAndRecordsSimulatorLimitation() =
        withDiagnosticMessage("fileProtection443") {
            val expected = syntheticAppIdentity()
            val slot = trainingSlot1()
            val requiredClass = IosPrivateNamespaceLease.requiredFileProtectionClass()
            val downgradedClass = checkNotNull(NSFileProtectionNone)

            fun inodeKey(path: String): Pair<Long, Long>? = memScoped {
                val st = alloc<stat>()
                if (lstat(path, st.ptr) != 0) null else (st.st_dev.toLong() to st.st_ino.toLong())
            }

            // 1. Default simulator fixture explicitly records the simulator host-FS limitation (#443).
            val simBase = freshContainerBase()
            val simNs = IosSimulatorFixtureNamespace.createNew(expected, slot, simBase)
            try {
                assertEquals(
                    SelfOwnedIosFileProtectionStatusV1.SIMULATOR_UNENFORCED_HOST_FILESYSTEM,
                    simNs.identity().fileProtection,
                )
            } finally {
                simNs.close()
            }

            // 2. Refused setProtection on createNew MUST fail closed without claiming custody.
            val refuseSetBase = freshContainerBase()
            val refuseSetAdapter = object : IosFileProtectionAdapter {
                override fun setProtection(path: String, protectionClass: String): Pair<Boolean, String?> =
                    false to "simulated NSFileProtection assignment refused"
                override fun observeProtection(path: String): String? = null
            }
            val assignRefusal = assertFailsWith<IllegalStateException> {
                IosSimulatorFixtureNamespace.createNew(
                    expectedTarget = expected,
                    composition = slot,
                    baseContainerPath = refuseSetBase,
                    requireObservedFileProtection = true,
                    fileProtectionAdapter = refuseSetAdapter,
                )
            }
            assertTrue(assignRefusal.message?.contains("Failed to assign iOS file protection") == true)

            // 3. Assignment succeeds but readback returns mismatched class -> createNew MUST fail closed.
            val mismatchCreateBase = freshContainerBase()
            val mismatchCreateAdapter = object : IosFileProtectionAdapter {
                override fun setProtection(path: String, protectionClass: String): Pair<Boolean, String?> = true to null
                override fun observeProtection(path: String): String? = downgradedClass
            }
            val mismatchCreateRefusal = assertFailsWith<IllegalStateException> {
                IosSimulatorFixtureNamespace.createNew(
                    expectedTarget = expected,
                    composition = slot,
                    baseContainerPath = mismatchCreateBase,
                    requireObservedFileProtection = true,
                    fileProtectionAdapter = mismatchCreateAdapter,
                )
            }
            assertTrue(mismatchCreateRefusal.message?.contains("missing or mismatched") == true)

            // 4. Full physical-enforcement lifecycle through an inode-tracked native-boundary adapter:
            // create -> write/replace/read -> refuse failed replace & post-rename mismatch -> cold reopen
            // -> refuse missing/downgraded protection on reopen without claiming custody.
            val enforcedBase = freshContainerBase()
            val inodeProtection = mutableMapOf<Pair<Long, Long>, String?>()
            var failSetOnSuffix: String? = null
            var overrideObservedOnPath: Pair<String, String?>? = null
            val trackedAdapter = object : IosFileProtectionAdapter {
                override fun setProtection(path: String, protectionClass: String): Pair<Boolean, String?> {
                    if (failSetOnSuffix != null && path.endsWith(failSetOnSuffix!!)) {
                        return false to "simulated setProtection refusal for $failSetOnSuffix"
                    }
                    val key = inodeKey(path) ?: return false to "missing target"
                    inodeProtection[key] = protectionClass
                    return true to null
                }

                override fun observeProtection(path: String): String? {
                    val override = overrideObservedOnPath
                    if (override != null && path == override.first) return override.second
                    val key = inodeKey(path) ?: return null
                    return inodeProtection[key]
                }
            }

            val ns = IosSimulatorFixtureNamespace.createNew(
                expectedTarget = expected,
                composition = slot,
                baseContainerPath = enforcedBase,
                requireObservedFileProtection = true,
                fileProtectionAdapter = trackedAdapter,
            )
            val rootPath: String
            val dbDirPath: String
            try {
                assertEquals(
                    SelfOwnedIosFileProtectionStatusV1.OBSERVED_COMPLETE_UNTIL_FIRST_USER_AUTHENTICATION,
                    ns.identity().fileProtection,
                )
                rootPath = ns.namespaceRootPath()
                dbDirPath = ns.databaseDirectoryPath()

                val v1 = "protected-payload-v1".encodeToByteArray()
                ns.replaceFileAtomic("state.bin", v1, 4096)
                assertContentEquals(v1, ns.readFile("state.bin", 4096))

                // Refused setProtection during atomic replace MUST fail closed and preserve v1 untouched.
                failSetOnSuffix = ".state.bin.pending"
                assertFailsWith<IllegalStateException> {
                    ns.replaceFileAtomic("state.bin", "unprotected-v2".encodeToByteArray(), 4096)
                }
                failSetOnSuffix = null
                assertContentEquals(v1, ns.readFile("state.bin", 4096))

                // Mismatched protection observed on replaced file after rename MUST fail closed.
                val statePath = "$rootPath/state.bin"
                overrideObservedOnPath = statePath to downgradedClass
                assertFailsWith<IllegalStateException> {
                    ns.replaceFileAtomic("state.bin", "replaced-v2".encodeToByteArray(), 4096)
                }
                // Reading a file whose protection was downgraded MUST fail closed.
                assertFailsWith<IllegalStateException> {
                    ns.readFile("state.bin", 4096)
                }
                overrideObservedOnPath = null
                assertContentEquals("replaced-v2".encodeToByteArray(), ns.readFile("state.bin", 4096))

                // Post-open downgrade of database directory MUST fail assertContinuity().
                overrideObservedOnPath = dbDirPath to null
                assertFailsWith<IllegalStateException> { ns.assertContinuity() }
                overrideObservedOnPath = null
                ns.assertContinuity()
            } finally {
                ns.close()
            }

            // Existing-only reopen with missing/mismatched protection on lock or database dir MUST fail closed.
            val dbKey = checkNotNull(inodeKey(dbDirPath))
            inodeProtection[dbKey] = downgradedClass
            assertFailsWith<IllegalStateException> {
                IosSimulatorFixtureNamespace.openExisting(
                    expectedTarget = expected,
                    composition = slot,
                    baseContainerPath = enforcedBase,
                    requireObservedFileProtection = true,
                    fileProtectionAdapter = trackedAdapter,
                )
            }
            inodeProtection.remove(dbKey)
            assertFailsWith<IllegalStateException> {
                IosSimulatorFixtureNamespace.openExisting(
                    expectedTarget = expected,
                    composition = slot,
                    baseContainerPath = enforcedBase,
                    requireObservedFileProtection = true,
                    fileProtectionAdapter = trackedAdapter,
                )
            }

            // Restoring valid protection allows existing-only reopen and preserves observed status.
            inodeProtection[dbKey] = requiredClass
            val reopened = IosSimulatorFixtureNamespace.openExisting(
                expectedTarget = expected,
                composition = slot,
                baseContainerPath = enforcedBase,
                requireObservedFileProtection = true,
                fileProtectionAdapter = trackedAdapter,
            )
            try {
                assertEquals(
                    SelfOwnedIosFileProtectionStatusV1.OBSERVED_COMPLETE_UNTIL_FIRST_USER_AUTHENTICATION,
                    reopened.identity().fileProtection,
                )
                assertContentEquals("replaced-v2".encodeToByteArray(), reopened.readFile("state.bin", 4096))
            } finally {
                reopened.close()
            }
        }

    @Test
    fun iosSigningKeyQualifiesObservedSoftwareAndHardwareProfilesSeparatelyAndRefusesMismatchedAttributes() =
        withDiagnosticMessage("signingKeyProtection444") {
            val slot = trainingSlot1()
            val binding = IosSelfOwnedSigningKeyBinding(
                composition = slot,
                rootId = DomainId.random(),
                signingKeyId = DomainId.random(),
                appIdGroup = null,
            )

            // 1. STRONGBOX is refused with documented UNSUPPORTED_PLATFORM on both create and reopen.
            val strongBoxCreate = assertFailsWith<IosSelfOwnedSigningKeyRefusalException> {
                IosSelfOwnedSigningKey.createAfterForcedIntent(binding, SelfOwnedKeyProtectionV1.STRONGBOX)
            }
            assertEquals(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM, strongBoxCreate.reason)
            val strongBoxReopen = assertFailsWith<IosSelfOwnedSigningKeyRefusalException> {
                IosSelfOwnedSigningKey.reopenExistingOnly(binding, SelfOwnedKeyProtectionV1.STRONGBOX)
            }
            assertEquals(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM, strongBoxReopen.reason)

            // 2. SECURE_HARDWARE on iOS Simulator (no Secure Enclave) MUST refuse with UNSUPPORTED_PLATFORM
            // and never silently downgrade to software or create a software key under the binding.
            val hwBinding = IosSelfOwnedSigningKeyBinding(
                composition = slot,
                rootId = DomainId.random(),
                signingKeyId = DomainId.random(),
                appIdGroup = null,
            )
            val hwRefusal = requireKeychainPrerequisite("IosSelfOwnedSigningKey.createAfterForcedIntent(SECURE_HARDWARE)") {
                assertFailsWith<IosSelfOwnedSigningKeyRefusalException> {
                    IosSelfOwnedSigningKey.createAfterForcedIntent(hwBinding, SelfOwnedKeyProtectionV1.SECURE_HARDWARE)
                }
            }
            assertEquals(
                SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
                hwRefusal.reason,
                "Unexpected refusal for SECURE_HARDWARE on iOS Simulator: ${hwRefusal.message}",
            )
            val hwAfterAbsent = assertFailsWith<IosSelfOwnedSigningKeyRefusalException> {
                IosSelfOwnedSigningKey.reopenExistingOnly(hwBinding, SelfOwnedKeyProtectionV1.OS_ISOLATED)
            }
            assertEquals(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN, hwAfterAbsent.reason)

            // 3. OS_ISOLATED create observes real stored Keychain + SecKey attributes, refuses duplicate create,
            // and refuses SECURE_HARDWARE reopen while preserving the existing OS_ISOLATED identity intact.
            val created = requireKeychainPrerequisite("IosSelfOwnedSigningKey.createAfterForcedIntent(OS_ISOLATED)") {
                IosSelfOwnedSigningKey.createAfterForcedIntent(binding, SelfOwnedKeyProtectionV1.OS_ISOLATED)
            }
            val originalPoint: ByteArray
            val originalPayload = "ukkera-ios-key-444-v1".encodeToByteArray()
            val originalSig: ByteArray
            try {
                assertEquals(SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE, created.security)
                originalPoint = created.uncompressedPublicPoint()
                originalSig = created.signBindingBody(originalPayload)
            } finally {
                created.close()
            }

            val duplicateRefusal = assertFailsWith<IosSelfOwnedSigningKeyRefusalException> {
                IosSelfOwnedSigningKey.createAfterForcedIntent(binding, SelfOwnedKeyProtectionV1.OS_ISOLATED)
            }
            assertEquals(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED, duplicateRefusal.reason)

            val wrongProfileReopen = assertFailsWith<IosSelfOwnedSigningKeyRefusalException> {
                IosSelfOwnedSigningKey.reopenExistingOnly(binding, SelfOwnedKeyProtectionV1.SECURE_HARDWARE)
            }
            assertEquals(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN, wrongProfileReopen.reason)

            // Existing identity MUST survive the refused SECURE_HARDWARE reopen completely unchanged.
            val reopened = IosSelfOwnedSigningKey.reopenExistingOnly(
                binding = binding,
                protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                expectedPublicPoint = originalPoint,
            )
            try {
                assertEquals(SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE, reopened.security)
                assertContentEquals(originalPoint, reopened.uncompressedPublicPoint())
                assertTrue(reopened.verifyDomainSeparated(SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, originalPayload, originalSig))
            } finally {
                reopened.close()
            }

            // 4. Separate qualification verification of software and hardware observed native attributes
            // including unavailable/mismatched attributes (#444).
            val tag = binding.applicationTag()
            val validSoftwareAttrs = IosObservedSigningKeyAttributes(
                applicationTag = tag,
                itemIsPermanent = true,
                itemSynchronizable = false,
                itemAccessibleMatchesWhenUnlockedThisDeviceOnly = true,
                itemAccessGroup = "TEAM123456.com.ukkera.pos.local",
                itemHasValidAccessControl = false,
                itemHasAccessControlAttribute = false,
                itemTokenIsSecureEnclave = false,
                itemHasTokenIdAttribute = false,
                privateKeyClassIsPrivate = true,
                privateKeyTypeIsEcSecPrimeRandom = true,
                privateKeySizeBits = 256,
                privateKeyIsPermanent = true,
                privateKeyCanSign = true,
                privateKeyTokenIsSecureEnclave = false,
                privateKeyHasTokenIdAttribute = false,
                privateKeySignAlgorithmSupported = true,
                privateKeyExportable = null,
                publicKeyClassIsPublic = true,
                publicKeyTypeIsEcSecPrimeRandom = true,
                publicKeySizeBits = 256,
                publicKeyCanVerify = true,
                publicKeyVerifyAlgorithmSupported = true,
            )
            val validHardwareAttrs = validSoftwareAttrs.copy(
                itemHasValidAccessControl = true,
                itemHasAccessControlAttribute = true,
                itemTokenIsSecureEnclave = true,
                itemHasTokenIdAttribute = true,
                privateKeyTokenIsSecureEnclave = true,
                privateKeyHasTokenIdAttribute = true,
                privateKeyExportable = false,
            )

            assertEquals(
                SelfOwnedIosSigningKeySecurityV1.DATA_PROTECTION_KEYCHAIN_SOFTWARE,
                IosSelfOwnedSigningKey.qualifyObservedProtection(
                    requested = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    expectedTag = tag,
                    expectedAppIdGroup = "TEAM123456.com.ukkera.pos.local",
                    observed = validSoftwareAttrs,
                ),
            )
            assertEquals(
                SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE,
                IosSelfOwnedSigningKey.qualifyObservedProtection(
                    requested = SelfOwnedKeyProtectionV1.SECURE_HARDWARE,
                    expectedTag = tag,
                    expectedAppIdGroup = "TEAM123456.com.ukkera.pos.local",
                    observed = validHardwareAttrs,
                ),
            )
            // Real physical iPhones omit top-level kSecAttrAccessible when kSecAttrAccessControl
            // is set on Secure Enclave keys; protection (`aku`) is carried inside SecAccessControlRef.
            val realPhysicalIphoneHardwareAttrs = validHardwareAttrs.copy(
                itemAccessibleMatchesWhenUnlockedThisDeviceOnly = null,
                itemAccessControlProtectsWhenUnlockedThisDeviceOnly = true,
            )
            assertEquals(
                SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE,
                IosSelfOwnedSigningKey.qualifyObservedProtection(
                    requested = SelfOwnedKeyProtectionV1.SECURE_HARDWARE,
                    expectedTag = tag,
                    expectedAppIdGroup = "TEAM123456.com.ukkera.pos.local",
                    observed = realPhysicalIphoneHardwareAttrs,
                ),
            )
            // Physical iOS 27.0.1 Secure Enclave keys return legacy placeholder "dk" in top-level
            // kSecAttrAccessible while SecAccessControlRef proves hardware `aku`/`akpu` (#900).
            val realPhysicalIphoneIos27HardwareAttrs = validHardwareAttrs.copy(
                itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false,
                itemAccessibleRaw = "dk",
                itemHasValidAccessControl = true,
                itemAccessControlProtectsWhenUnlockedThisDeviceOnly = true,
            )
            assertEquals(
                SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE,
                IosSelfOwnedSigningKey.qualifyObservedProtection(
                    requested = SelfOwnedKeyProtectionV1.SECURE_HARDWARE,
                    expectedTag = tag,
                    expectedAppIdGroup = "TEAM123456.com.ukkera.pos.local",
                    observed = realPhysicalIphoneIos27HardwareAttrs,
                ),
            )
            assertTrue(
                IosSelfOwnedSigningKey.isAccessControlDescriptionWhenUnlockedThisDeviceOnly(
                    "<SecAccessControlRef: aku;prp(true);dacl(true)>",
                ),
            )
            assertTrue(
                IosSelfOwnedSigningKey.isAccessControlDescriptionWhenUnlockedThisDeviceOnly(
                    "<SecAccessControlRef: 0x600003a1b2c0; prot=aku; flags=0x40000000>",
                ),
            )
            assertFalse(
                IosSelfOwnedSigningKey.isAccessControlDescriptionWhenUnlockedThisDeviceOnly(
                    "<SecAccessControlRef: ak;prp(true);dacl(true)>",
                ),
            )
            assertFalse(
                IosSelfOwnedSigningKey.isAccessControlDescriptionWhenUnlockedThisDeviceOnly(
                    "<SecAccessControlRef: cku;prp(true);dacl(true)>",
                ),
            )
            assertFalse(
                IosSelfOwnedSigningKey.isAccessControlDescriptionWhenUnlockedThisDeviceOnly(
                    "<SecAccessControlRef: dku;prp(true);dacl(true)>",
                ),
            )
            // Physical iOS 27 Secure Enclave raw kSecAttrAccessible classification (#893).
            assertEquals(true, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("aku", isExactOrStricterCfMatch = true))
            assertEquals(true, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("akpu", isExactOrStricterCfMatch = false))
            assertEquals(false, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("ak", isExactOrStricterCfMatch = false))
            assertEquals(false, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("ck", isExactOrStricterCfMatch = false))
            assertEquals(false, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("cku", isExactOrStricterCfMatch = false))
            assertEquals(false, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("dk", isExactOrStricterCfMatch = false))
            assertEquals(false, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("dku", isExactOrStricterCfMatch = false))
            assertEquals(null, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute(null, isExactOrStricterCfMatch = false))
            assertEquals(null, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("", isExactOrStricterCfMatch = false))
            assertEquals(null, IosSelfOwnedSigningKey.classifyObservedAccessibleAttribute("custom_ios27_sentinel", isExactOrStricterCfMatch = false))

            val invalidCases = listOf(
                // Software profile mismatches
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemAccessibleMatchesWhenUnlockedThisDeviceOnly = null),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemSynchronizable = true),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemSynchronizable = null),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemIsPermanent = false),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemIsPermanent = null, privateKeyIsPermanent = null),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(applicationTag = "wrong-tag".encodeToByteArray()),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemAccessGroup = "FOREIGN999.com.example"),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(itemHasAccessControlAttribute = true, itemHasValidAccessControl = false),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(privateKeySizeBits = 384),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validSoftwareAttrs.copy(privateKeySignAlgorithmSupported = false),
                SelfOwnedKeyProtectionV1.OS_ISOLATED to validHardwareAttrs,
                // Hardware profile mismatches
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validSoftwareAttrs,
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(itemHasValidAccessControl = false),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(itemAccessibleMatchesWhenUnlockedThisDeviceOnly = null),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = null,
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = false,
                ),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = true,
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = false,
                ),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false,
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = null,
                ),
                // Non-"dk" downgraded top-level kSecAttrAccessible MUST be refused even when acProtAku == true (#900).
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false,
                    itemAccessibleRaw = "ak",
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = true,
                ),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false,
                    itemAccessibleRaw = "ck",
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = true,
                ),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false,
                    itemAccessibleRaw = "cku",
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = true,
                ),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false,
                    itemAccessibleRaw = "dku",
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = true,
                ),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(
                    itemAccessibleMatchesWhenUnlockedThisDeviceOnly = false,
                    itemAccessibleRaw = null,
                    itemAccessControlProtectsWhenUnlockedThisDeviceOnly = true,
                ),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(privateKeyTokenIsSecureEnclave = false),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(privateKeyExportable = true),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(privateKeyExportable = null),
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE to validHardwareAttrs.copy(publicKeyVerifyAlgorithmSupported = false),
            )
            for ((policy, attrs) in invalidCases) {
                val refusal = assertFailsWith<IosSelfOwnedSigningKeyRefusalException> {
                    IosSelfOwnedSigningKey.qualifyObservedProtection(
                        requested = policy,
                        expectedTag = tag,
                        expectedAppIdGroup = "TEAM123456.com.ukkera.pos.local",
                        observed = attrs,
                    )
                }
                assertEquals(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN, refusal.reason)
            }
        }
}
