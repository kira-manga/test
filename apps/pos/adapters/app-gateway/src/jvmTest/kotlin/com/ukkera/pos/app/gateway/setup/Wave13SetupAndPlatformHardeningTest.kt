package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.LocalClientAuthenticationBinding
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.app.gateway.StoredClientCredentials
import com.ukkera.pos.app.gateway.StoredClientSessionV1
import com.ukkera.pos.app.gateway.StoredLoginAttemptV1
import com.ukkera.pos.app.gateway.StoredSessionPhaseV1
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.types.DomainId
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave13SetupAndPlatformHardeningTest {

    // ---------------------------------------------------------------------
    // 1. Shared runSingleFlightPreparation recovery & partial handle rollback (R2-P1-1)
    // ---------------------------------------------------------------------

    @Test
    fun singleFlightPreparationClearsSlotAndClosesPartialHandlesOnFailureThenRetriesCleanly() = runTest {
        val gate = Mutex()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        var slot: Deferred<String>? = null
        var custody: String? = null
        var creds: String? = null
        val closedCustodies = mutableListOf<String>()
        val closedCreds = mutableListOf<String>()
        var attempt = 0

        try {
            val first = gate.withLock {
                runSingleFlightPreparation(
                    scope = scope,
                    gate = gate,
                    assignSlot = { slot = it },
                    clearSlotIfSame = { if (slot === it) slot = null },
                    onCustodyAcquired = { custody = it },
                    clearCustodyIfSame = { if (custody === it) custody = null },
                    onCredentialsAcquired = { creds = it },
                    clearCredentialsIfSame = { if (creds === it) creds = null },
                    closeCustody = { closedCustodies += it },
                    closeCredentials = { closedCreds += it },
                ) { reportCustody, reportCredentials ->
                    attempt += 1
                    reportCustody("custody-$attempt")
                    reportCredentials("creds-$attempt")
                    error("transient native failure")
                }
            }

            assertFailsWith<IllegalStateException> { first.await() }
            assertNull(slot, "Failed deferred must not poison subsequent preparation attempts")
            assertNull(custody, "Partial custody reference must be cleared on failure")
            assertNull(creds, "Partial credentials reference must be cleared on failure")
            assertEquals(listOf("creds-1"), closedCreds)
            assertEquals(listOf("custody-1"), closedCustodies)

            val second = gate.withLock {
                runSingleFlightPreparation(
                    scope = scope,
                    gate = gate,
                    assignSlot = { slot = it },
                    clearSlotIfSame = { if (slot === it) slot = null },
                    onCustodyAcquired = { custody = it },
                    clearCustodyIfSame = { if (custody === it) custody = null },
                    onCredentialsAcquired = { creds = it },
                    clearCredentialsIfSame = { if (creds === it) creds = null },
                    closeCustody = { closedCustodies += it },
                    closeCredentials = { closedCreds += it },
                ) { reportCustody, reportCredentials ->
                    attempt += 1
                    reportCustody("custody-$attempt")
                    reportCredentials("creds-$attempt")
                    "ready-$attempt"
                }
            }

            assertEquals("ready-2", second.await())
            assertEquals("custody-2", custody)
            assertEquals("creds-2", creds)
            assertEquals(listOf("creds-1"), closedCreds)
            assertEquals(listOf("custody-1"), closedCustodies)
        } finally {
            scope.cancel()
        }
    }

    // ---------------------------------------------------------------------
    // 2. Shared Binary ClientCredentialJournalCodec roundtrip across all 3 profiles
    // ---------------------------------------------------------------------

    @Test
    fun clientCredentialJournalCodecRoundTripsAllThreePlatformProfilesWithExactMagics() {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val deviceId = DomainId.random()
        val owner = LocalClientDeviceIdentity(scope, deviceId)
        val journalId = DomainId.random()
        val keyId = DomainId.random()
        val actorId = DomainId.random()
        val bootId = DomainId.random()
        val sessionId = DomainId.random()
        val binding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random())

        val accessToken = makeTestOpaqueToken("ULA1", sessionId, 0x33.toByte())
        val refreshToken = makeTestOpaqueToken("ULR1", sessionId, 0x77.toByte())
        val state = StoredClientCredentials(
            revision = 7L,
            attempts = listOf(
                StoredLoginAttemptV1(DomainId.random(), LocalLoginIdentifier("cashier1"), binding, explicitDeviceMove = true),
            ),
            sessions = listOf(
                StoredClientSessionV1(
                    localId = DomainId.random(),
                    identity = LocalClientIdentity(scope, actorId, deviceId),
                    login = LocalLoginIdentifier("cashier1"),
                    binding = binding,
                    sessionId = sessionId,
                    generation = SessionGeneration(4L),
                    accessExpiresAt = MonotonicMoment(bootId, 10_000L),
                    workExpiresAt = MonotonicMoment(bootId, 60_000L),
                    phase = StoredSessionPhaseV1.RETAINED,
                    originalRevoked = false,
                    access = accessToken,
                    refresh = refreshToken,
                ),
            ),
            formatVersion = 3,
        )

        val profiles = listOf(
            ClientCredentialJournalCodecProfile.ANDROID_JCA to 0x41434333, // ACC3
            ClientCredentialJournalCodecProfile.IOS to 0x49434333, // ICC3
            ClientCredentialJournalCodecProfile.JVM_LEGACY to 3,
        )
        try {
            for ((profile, expectedMagic) in profiles) {
                val encoded = ClientCredentialJournalCodec.encode(state, owner, journalId, keyId, profile)
                val observedMagic = ((encoded[0].toInt() and 0xff) shl 24) or
                    ((encoded[1].toInt() and 0xff) shl 16) or
                    ((encoded[2].toInt() and 0xff) shl 8) or
                    (encoded[3].toInt() and 0xff)
                assertEquals(expectedMagic, observedMagic)

                val decoded = ClientCredentialJournalCodec.decode(encoded, owner, journalId, keyId, profile)
                try {
                    assertEquals(7L, decoded.revision)
                    assertEquals(3, decoded.formatVersion)
                    assertEquals(1, decoded.attempts.size)
                    assertEquals("cashier1", decoded.attempts.single().login.value)
                    assertTrue(decoded.attempts.single().explicitDeviceMove)
                    assertEquals(1, decoded.sessions.size)
                    val s = decoded.sessions.single()
                    assertEquals(sessionId, s.sessionId)
                    assertEquals(actorId, s.identity.actorId)
                    assertEquals(binding, s.binding)
                    assertEquals(4L, s.generation.value)
                } finally {
                    decoded.destroy()
                }

                // Cross-profile magic must fail closed.
                val wrongProfile = if (profile === ClientCredentialJournalCodecProfile.IOS) {
                    ClientCredentialJournalCodecProfile.ANDROID_JCA
                } else {
                    ClientCredentialJournalCodecProfile.IOS
                }
                assertFailsWith<IllegalStateException> {
                    ClientCredentialJournalCodec.decode(encoded, owner, journalId, keyId, wrongProfile).destroy()
                }
            }
        } finally {
            state.destroy()
        }
    }

    // ---------------------------------------------------------------------
    // 3. Shared LocalMasterHeadCustodyCodec roundtrip & secret generation
    // ---------------------------------------------------------------------

    @Test
    fun masterHeadCustodyCodecRoundTripsBase64AndRawUtf8AndWipesRandomSource() {
        val randomBytes = ByteArray(32) { idx -> (idx * 17 + 5).toByte() }
        val generated = LocalMasterHeadCustodyCodec.generateSecretFromRandomBytes(randomBytes)
        try {
            assertEquals(32, generated.size)
            assertTrue(randomBytes.all { it == 0.toByte() }, "Source CSPRNG bytes must be wiped")
            assertTrue(generated.all { it in LocalMasterHeadCustodyCodec.SECRET_ALPHABET })

            val profile = LocalMasterQuickBranchProfile(
                branchName = "فرع المعادي\nMain",
                businessType = LocalBusinessType.CAFE,
                currencyCode = "EGP",
                taxRatePercent = "14",
                ownerLogin = "owner1",
                ownerDisplayName = "Ahmed\rOwner",
            )

            // Base64 secret mode (JVM/Android v2)
            val b64Bytes = LocalMasterHeadCustodyCodec.encodeBase64SecretPayload(
                headLogin = "head.abc",
                headSecret = generated,
                profile = profile,
                formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V2,
            )
            val decodedB64 = assertNotNull(
                LocalMasterHeadCustodyCodec.decodeBase64SecretPayload(b64Bytes, LocalMasterHeadCustodyCodec.FORMAT_V2),
            )
            try {
                assertEquals("head.abc", decodedB64.headLogin)
                assertContentEquals(generated, decodedB64.secret)
                assertEquals("فرع المعادي Main", decodedB64.profile.branchName)
                assertEquals(LocalBusinessType.CAFE, decodedB64.profile.businessType)
                assertEquals("14", decodedB64.profile.taxRatePercent)
                assertEquals("Ahmed Owner", decodedB64.profile.ownerDisplayName)
            } finally {
                decodedB64.clear()
            }
            assertNull(
                LocalMasterHeadCustodyCodec.decodeBase64SecretPayload(b64Bytes, LocalMasterHeadCustodyCodec.FORMAT_V1),
                "Header mismatch must fail closed",
            )

            // Raw UTF-8 secret mode (iOS Keychain v1)
            val rawBytes = LocalMasterHeadCustodyCodec.encodeRawUtf8SecretPayload(
                headLogin = "head.ios",
                headSecret = generated,
                profile = profile,
                formatHeader = LocalMasterHeadCustodyCodec.FORMAT_V1,
            )
            val decodedRaw = assertNotNull(
                LocalMasterHeadCustodyCodec.decodeRawUtf8SecretPayload(rawBytes, LocalMasterHeadCustodyCodec.FORMAT_V1),
            )
            try {
                assertEquals("head.ios", decodedRaw.headLogin)
                assertContentEquals(generated, decodedRaw.secret)
                assertEquals(LocalBusinessType.CAFE, decodedRaw.profile.businessType)
            } finally {
                decodedRaw.clear()
            }
        } finally {
            generated.fill('\u0000')
        }
    }

    // ---------------------------------------------------------------------
    // 4. Shared LocalMasterMaintenanceScheduler gating, resilience & stop
    // ---------------------------------------------------------------------

    @Test
    fun masterMaintenanceSchedulerGatesResilientlyAndStopsOnRetirement() = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        var gateOpen = false
        val backupTicks = AtomicInteger(0)
        val maintenanceTicks = AtomicInteger(0)

        val scheduler = LocalMasterMaintenanceScheduler(
            scope = scope,
            intervalMillis = 1_000L,
            shouldRun = { gateOpen },
            runBackup = {
                if (backupTicks.incrementAndGet() == 1) {
                    error("transient backup error")
                }
            },
            runMaintenance = { maintenanceTicks.incrementAndGet() },
        )

        try {
            scheduler.start()
            assertTrue(scheduler.isRunning())

            // Gate closed -> skipped
            advanceTimeBy(1_500L)
            runCurrent()
            assertEquals(0, backupTicks.get())
            assertEquals(0, maintenanceTicks.get())

            // Gate open -> first tick backup fails, maintenance still runs; second tick both run
            gateOpen = true
            advanceTimeBy(2_000L)
            runCurrent()
            assertEquals(2, backupTicks.get())
            assertEquals(2, maintenanceTicks.get())

            // Stop cancels loop and prevents further ticks
            scheduler.stop()
            assertFalse(scheduler.isRunning())
            advanceTimeBy(5_000L)
            runCurrent()
            assertEquals(2, backupTicks.get())
            assertEquals(2, maintenanceTicks.get())
        } finally {
            scheduler.stop()
            scope.cancel()
        }
    }

    // ---------------------------------------------------------------------
    // 5. Shared SwappableLocalSetupController forwarding & CAS swap
    // ---------------------------------------------------------------------

    @Test
    fun swappableLocalSetupControllerMergesStateAndIgnoresStaleDelegateAfterSwap() = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val first = StubSetupController(LocalSetupView(phase = LocalSetupPhase.INSTALLATION_RETAINED))
        val second = StubSetupController(LocalSetupView(phase = LocalSetupPhase.CHOOSE_ROUTE))
        val third = StubSetupController(LocalSetupView(phase = LocalSetupPhase.CLOSED))
        val proxy = SwappableLocalSetupController(first, scope)

        try {
            runCurrent()
            assertEquals(LocalSetupPhase.INSTALLATION_RETAINED, proxy.state.value.phase)

            proxy.refreshOriginalStatus()
            assertEquals(1, first.refreshCount)
            assertEquals(0, second.refreshCount)

            // Mismatched CAS fails
            assertFalse(proxy.swap(expected = third, replacement = second))
            assertEquals(first, proxy.current)

            // Valid CAS swaps delegate and updates state immediately
            assertTrue(proxy.swap(expected = first, replacement = second))
            runCurrent()
            assertEquals(LocalSetupPhase.CHOOSE_ROUTE, proxy.state.value.phase)

            // Emissions from previous delegate are ignored
            first.mutableState.value = LocalSetupView(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED)
            runCurrent()
            assertEquals(LocalSetupPhase.CHOOSE_ROUTE, proxy.state.value.phase)

            // Emissions and commands route to active delegate
            second.mutableState.value = LocalSetupView(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING)
            runCurrent()
            assertEquals(LocalSetupPhase.FRESH_DEVICE_PAIRING, proxy.state.value.phase)

            proxy.refreshOriginalStatus()
            assertEquals(1, first.refreshCount)
            assertEquals(1, second.refreshCount)
        } finally {
            proxy.stopForwarding()
            scope.cancel()
        }
    }

    @Test
    fun swappableLocalSetupControllerLockSafeSwapNeverLeaksOldDelegateEmission() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        var current = StubSetupController(LocalSetupView(phase = LocalSetupPhase.CHOOSE_ROUTE))
        val proxy = SwappableLocalSetupController(current, scope)
        try {
            repeat(40) { round ->
                val previous = current
                val next = StubSetupController(LocalSetupView(phase = LocalSetupPhase.INSTALLATION_RETAINED))
                val emitter = launch(Dispatchers.Default) {
                    repeat(200) { tick ->
                        previous.mutableState.value = LocalSetupView(
                            phase = if (tick % 2 == 0) LocalSetupPhase.ORIGINAL_UNRESOLVED else LocalSetupPhase.CLOSED,
                        )
                    }
                }
                assertTrue(proxy.swap(expected = previous, replacement = next), "CAS swap failed at round $round")
                current = next
                emitter.join()
                assertEquals(
                    LocalSetupPhase.INSTALLATION_RETAINED,
                    proxy.state.value.phase,
                    "Stale emission from previous delegate overwrote active state at round $round",
                )
            }
        } finally {
            proxy.stopForwarding()
            scope.cancel()
        }
    }

    // ---------------------------------------------------------------------
    // 6. SetupQuickStoreCoordinator cache reset (R2-P1-5) & serialized auth gate (R2-P1-20)
    // ---------------------------------------------------------------------

    @Test
    fun quickStoreCoordinatorClearsCachedCustodyOnResetAndSerializesManagerVerifier() = runTest {
        val gate = LocalSetupMonitor()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val custody = InMemoryLocalMasterHeadCustody()
        val problems = mutableListOf<LocalSetupProblem>()
        var capturedAuthGate: SetupManagerAuthGate? = null
        val verifierCalls = AtomicInteger(0)

        val coordinator = SetupQuickStoreCoordinator(
            gate = gate,
            scope = scope,
            headCustody = custody,
            isRetiringLocked = { false },
            continueWork = { true },
            change = {},
            publishLocked = {},
            problemLocked = { problems += it },
            fail = { problems += it },
            nativeFailure = {},
            authorityFailure = {},
            start = { _, _, _ -> },
            host = object : SetupQuickStoreCoordinator.QuickStoreHost {
                override suspend fun acquireProvisioner(originalOnly: Boolean) = null
                override fun retainFoundingAction(action: LocalCompanyFoundingAction) = Unit
                override fun retainBranchAction(action: LocalProvisionerPendingAction) = Unit
                override fun retainPreparationCoordinates(coordinates: SelfOwnedAllocationCoordinatesV1) = Unit
                override suspend fun prepareAndReadTarget(coordinates: SelfOwnedAllocationCoordinatesV1, branchName: String) = false
                override suspend fun openOriginalInstallation(keepPendingOwner: Boolean) = Unit
                override fun activeOperationalTargetLocked() = null
                override suspend fun presentInstallationResult(outcome: LocalMasterInstallationOutcome) = Unit
                override suspend fun attachReopenedCohostClient() = false
                override fun approveEmployeeEnrollment(
                    reviewId: DomainId,
                    headSecret: CharArray,
                    managerAuthGate: SetupManagerAuthGate?,
                ) {
                    capturedAuthGate = managerAuthGate
                }
                override fun approveEmployeePolicy(
                    reviewId: DomainId,
                    headSecret: CharArray,
                    managerAuthGate: SetupManagerAuthGate?,
                ) = Unit
                override fun approveDeviceAdmission(
                    reviewId: DomainId,
                    headSecret: CharArray,
                    managerAuthGate: SetupManagerAuthGate?,
                ) = Unit
                override fun canOrchestrateLanDeviceAcceptLocked(): Boolean = false
                override fun runOrchestratedLanDeviceAccept(
                    reviewId: DomainId,
                    secret: CharArray,
                    managerAuthGate: SetupManagerAuthGate?,
                ) = Unit
            },
            managerAuthVerifier = { _, _ ->
                verifierCalls.incrementAndGet()
                false
            },
        )

        try {
            val profile = LocalMasterQuickBranchProfile(
                branchName = "Downtown Store",
                businessType = LocalBusinessType.SUPERMARKET,
                currencyCode = "USD",
            )
            val secret = "SuperSecretHeadPassword12345!".toCharArray()
            coordinator.saveHeadCustodyCached("head.demo", secret, profile)
            secret.fill('\u0000')

            assertTrue(withSetupLock(gate) { coordinator.hasHeadCustodyCachedLocked() })
            assertEquals("Downtown Store", withSetupLock(gate) { coordinator.readQuickProfileCachedLocked()?.branchName })

            // Trigger custody approval with manager credentials -> auth gate must be handed to host
            // (serialized inside start()), NOT executed on an unserialized background launch.
            val mgrPassword = "ManagerPassword123".toCharArray()
            val creds = LocalSetupManagerCredentials("manager1", mgrPassword)
            coordinator.approveEmployeeEnrollmentWithCustody(DomainId.random(), creds)
            assertEquals(0, verifierCalls.get(), "Verifier must run inside serialized operation, not eager launch")
            val authGate = assertNotNull(capturedAuthGate)
            assertFalse(authGate.verify())
            assertEquals(1, verifierCalls.get())
            assertEquals(listOf(LocalSetupProblem.AUTHENTICATION_REFUSED), problems)

            // R2-P1-5: Clearing custody & cache must not leave stale profile/custody in memory.
            custody.clear()
            withSetupLock(gate) { coordinator.clearCachedStateLocked() }
            assertFalse(withSetupLock(gate) { coordinator.hasHeadCustodyCachedLocked() })
            assertNull(withSetupLock(gate) { coordinator.readQuickProfileCachedLocked() })
        } finally {
            scope.cancel()
        }
    }

    private fun makeTestOpaqueToken(prefix: String, sessionId: DomainId, fillByte: Byte): OpaqueCredential {
        val raw = ByteArray(52) { fillByte }
        for (i in 0 until 4) raw[i] = prefix[i].code.toByte()
        val hex = sessionId.value.replace("-", "")
        for (i in 0 until 16) {
            raw[4 + i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
        }
        return try {
            OpaqueCredential(raw)
        } finally {
            raw.fill(0)
        }
    }

    private class StubSetupController(initial: LocalSetupView) : LocalSetupController {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<LocalSetupView> = mutableState.asStateFlow()
        var refreshCount: Int = 0
        override fun chooseNewLocalCompany() = Unit
        override fun inspectOriginalCompany() = Unit
        override fun resumeOriginalCompany() = Unit
        override fun inspectOriginalInstallation() = Unit
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) = Unit
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
            installerSecret.fill('\u0000')
            headSecret.fill('\u0000')
        }
        override fun prepareOriginalBranch(branchName: String) = Unit
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) {
            installerSecret.fill('\u0000')
        }
        override fun prepareOriginalNativeTarget() = Unit
        override fun openOriginalFirstAccount() = Unit
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) = Unit
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
            headSecret.fill('\u0000')
            employeePassword.fill('\u0000')
        }
        override fun resumeOriginalInstallationAcknowledgement() = Unit
        override fun refreshOriginalStatus() {
            refreshCount += 1
        }
        override fun lockPresentation() = Unit
        override fun resumePresentation() = Unit
    }
}
