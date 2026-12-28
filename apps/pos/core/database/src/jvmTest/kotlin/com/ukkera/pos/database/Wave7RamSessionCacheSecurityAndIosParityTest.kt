package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Wave 7 Pass 4 regression suite covering:
 * 1. Direct-writer Master (iOS Master parity where `database.runtimeHistoryOwner == null`):
 *    - `current()` and `verifyLocal()` use `localSecurityReadOnlyLane` and do NOT bump `directWriterGeneration`.
 *    - Tier 2A RAM verified session cache populates and serves hits with 0 AEAD/Room opens.
 *    - `withDirectWriterSeqlock` writes and `logout()` immediately invalidate cached sessions.
 * 2. Live `protection.protectionStatus != QUALIFIED_SUPERVISED_SERVICE_CONTEXT` fail-closed gating:
 *    - Flipping `protection.status` to `UNQUALIFIED_CONTEXT` after warming the RAM cache immediately
 *      causes BOTH `current()` and `principalFactory.authenticateLocal()` to fail closed with 0 clock calls.
 * 3. Zero premature monotonic clock observation on Tier 2A RAM cache misses / unqualified protection.
 */
class Wave7RamSessionCacheSecurityAndIosParityTest {

    private class DirectWriterMasterHarness : AutoCloseable {
        val fixture = StoreFixture()
        val actorId = testId(9610)
        val deviceId = TEST_AUTHORITY.deviceId
        val connId = testId(9611)
        val storageRef = ProtectedStorageKeyReference(testId(9612))
        val pepperRef = ProtectedPepperReference(testId(9613))
        val issuerContextId = testId(9614)
        val bootId = testId(9615)
        val protection = TestLocalStorageAead(storageRef, ByteArray(32) { (it + 41).toByte() })
        val envCalls = AtomicInteger(0)
        @Volatile var monoMs: Long = 20_000L
        @Volatile var peerCurrent: Boolean = true
        @Volatile var ceremonyOpen: Boolean = true

        private val pepperKey = SecretKeySpec(ByteArray(32) { (it + 67).toByte() }, "HmacSHA256")
        private val pepper = object : DeviceProtectedPepper {
            override val protectionStatus: KeyProtectionStatus
                get() = protection.protectionStatus

            override suspend fun hmacSha256(reference: ProtectedPepperReference, message: ByteArray): PepperMacResult {
                if (protectionStatus != KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT) {
                    return PepperMacResult.Unavailable(ProtectedKeyFailure.CONTEXT_NOT_QUALIFIED)
                }
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(pepperKey)
                return PepperMacResult.Authenticated(mac.doFinal(message))
            }
        }

        private val deps = LocalMasterSecurityDependencies(
            protection = protection,
            storageKey = storageRef,
            passwords = JvmLocalPasswordHasher(pepper, PasswordHashParameters()),
            pepperReference = pepperRef,
            entropy = LocalAuthenticationEntropy { out -> SecureRandom().nextBytes(out) },
            environment = LocalAuthenticationEnvironment {
                envCalls.incrementAndGet()
                LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, monoMs))
            },
            peers = LocalAuthenticatedPeerSource { id ->
                if (id == connId) {
                    LocalAuthenticatedPeer(connId, TEST_SCOPE, deviceId, "ios-direct-key", "ios-direct-fp") {
                        peerCurrent
                    }
                } else null
            },
            maximumConcurrentAuthentication = 256,
            provisioning = LocalProvisioningAuthority { request ->
                if (ceremonyOpen) LocalProvisioningPermit(request) { ceremonyOpen } else null
            },
        )

        val security = LocalMasterSecurity(fixture.database, TEST_SCOPE, deps)

        suspend fun seedAndSignIn(): LocalSessionTokens {
            fixture.seed()
            val admission = LocalDeviceAdmission(
                TEST_SCOPE, deviceId, Revision(0), true, "ios-direct-key", "ios-direct-fp", setOf("pos.local"),
            )
            assertIs<LocalCredentialAdministrationResult.Applied>(
                security.credentials.admitDevice(DomainId.random(), admission),
            )
            val policy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = actorId,
                revision = Revision(0),
                grants = listOf(allowLocal(SecurityAction.INVENTORY_ADJUST)),
                sessionPolicy = LocalSessionPolicy(4),
                throttlePolicy = ThrottlePolicy(),
            )
            val tokenPolicy = LocalTokenPolicy(accessLifetimeMillis = 3_600_000L, workLifetimeMillis = 7_200_000L)
            assertIs<LocalCredentialAdministrationResult.Applied>(
                security.credentials.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(actorId, LocalLoginIdentifier("ios.cashier"), policy, tokenPolicy, setOf(deviceId)),
                    "ios-pass-2026".toCharArray(),
                ),
            )
            ceremonyOpen = false
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                security.authentication.signIn(connId, LocalLoginIdentifier("ios.cashier"), "ios-pass-2026".toCharArray()),
            )
            return auth.tokens
        }

        fun creds(tokens: LocalSessionTokens): LocalGatewayCredentials =
            LocalGatewayCredentials(connId, tokens.access.useBytes(::OpaqueCredential))

        override fun close() {
            fixture.close()
        }
    }

    @Test
    fun directWriterIosParityRamCacheHitsWithoutBumpingGenerationAndInvalidatesOnWriteAndLogout(): Unit = runBlocking {
        DirectWriterMasterHarness().use { h ->
            assertNull(h.fixture.database.runtimeHistoryOwner, "Harness must exercise direct-writer iOS Master path")
            val tokens = h.seedAndSignIn()
            try {
                val genBefore = h.fixture.database.currentStableDirectWriterGeneration()
                assertTrue(genBefore >= 0L, "Direct writer generation must be stable after sign-in")
                val opensBeforeCold = h.protection.openCalls

                // Cold current() populates Tier 2A RAM cache WITHOUT bumping directWriterGeneration.
                val c1 = h.creds(tokens)
                val firstView = try {
                    assertIs<LocalSessionViewResult.Current>(h.security.authentication.current(c1)).view
                } finally { c1.bearer.destroy() }
                assertEquals(h.actorId, firstView.actorId)
                assertEquals(
                    genBefore,
                    h.fixture.database.currentStableDirectWriterGeneration(),
                    "Read-only current() on direct-writer Master must NOT bump directWriterGeneration",
                )
                assertTrue(h.protection.openCalls > opensBeforeCold, "Cold miss must decrypt from protected store")

                // Warm current() and principalFactory.authenticateLocal() MUST hit RAM cache with 0 AEAD opens.
                val opensAfterWarm = h.protection.openCalls
                repeat(3) {
                    val c = h.creds(tokens)
                    try {
                        val view = assertIs<LocalSessionViewResult.Current>(h.security.authentication.current(c)).view
                        assertEquals(h.actorId, view.actorId)
                        val principal = assertNotNull(h.security.principalFactory.authenticateLocal(c))
                        assertEquals(h.actorId, principal.actorId)
                    } finally { c.bearer.destroy() }
                }
                assertEquals(
                    opensAfterWarm,
                    h.protection.openCalls,
                    "Warm current() and authenticateLocal() on direct-writer Master must hit RAM cache with 0 AEAD opens",
                )
                assertEquals(
                    genBefore,
                    h.fixture.database.currentStableDirectWriterGeneration(),
                    "Warm reads must leave directWriterGeneration unchanged",
                )

                // A direct writer transaction bumps directWriterGeneration and invalidates the RAM cache immediately.
                h.fixture.database.withDirectWriterSeqlock { }
                val genAfterWrite = h.fixture.database.currentStableDirectWriterGeneration()
                assertTrue(genAfterWrite > genBefore, "Direct writer seqlock must advance generation")
                val cAfterWrite = h.creds(tokens)
                try {
                    assertIs<LocalSessionViewResult.Current>(h.security.authentication.current(cAfterWrite))
                } finally { cAfterWrite.bearer.destroy() }
                assertTrue(
                    h.protection.openCalls > opensAfterWarm,
                    "Advancing directWriterGeneration must force a fresh protected Room read",
                )

                // Logout immediately revokes both current() and authenticateLocal().
                val cLogout = h.creds(tokens)
                try {
                    assertEquals(LocalSignOutResult.Revoked, h.security.authentication.logout(cLogout))
                } finally { cLogout.bearer.destroy() }

                val cRevoked = h.creds(tokens)
                try {
                    assertEquals(LocalSessionViewResult.Denied, h.security.authentication.current(cRevoked))
                    assertNull(h.security.principalFactory.authenticateLocal(cRevoked))
                } finally { cRevoked.bearer.destroy() }
            } finally {
                tokens.destroy()
            }
        }
    }

    @Test
    fun unqualifiedProtectionStatusImmediatelyFailsClosedOnWarmedRamCacheWithZeroClockCalls(): Unit = runBlocking {
        DirectWriterMasterHarness().use { h ->
            val tokens = h.seedAndSignIn()
            try {
                // Warm the RAM cache first.
                val cWarm = h.creds(tokens)
                try {
                    assertIs<LocalSessionViewResult.Current>(h.security.authentication.current(cWarm))
                    val opensBeforeHit = h.protection.openCalls
                    assertIs<LocalSessionViewResult.Current>(h.security.authentication.current(cWarm))
                    assertEquals(opensBeforeHit, h.protection.openCalls, "Precondition: RAM cache must be warm")
                } finally { cWarm.bearer.destroy() }

                // Simulate AndroidSelfOwnedInstallationOwner.denyDataUse() / key context loss.
                h.protection.status = KeyProtectionStatus.UNQUALIFIED_CONTEXT
                val clockCallsBefore = h.envCalls.get()

                val cDenied = h.creds(tokens)
                try {
                    assertEquals(
                        LocalSessionViewResult.Unavailable,
                        h.security.authentication.current(cDenied),
                        "current() must fail closed immediately when protectionStatus becomes UNQUALIFIED_CONTEXT",
                    )
                    assertUnavailable { h.security.principalFactory.authenticateLocal(cDenied) }
                } finally { cDenied.bearer.destroy() }

                assertEquals(
                    clockCallsBefore,
                    h.envCalls.get(),
                    "Fail-closed unqualified protection path must perform 0 monotonic clock observations",
                )

                // Restoring qualified status resumes cleanly.
                h.protection.status = KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT
                val cRestored = h.creds(tokens)
                try {
                    assertIs<LocalSessionViewResult.Current>(h.security.authentication.current(cRestored))
                    assertNotNull(h.security.principalFactory.authenticateLocal(cRestored))
                } finally { cRestored.bearer.destroy() }
            } finally {
                tokens.destroy()
            }
        }
    }

    @Test
    fun ramCacheMissDoesNotPrematurelyObserveMonotonicClock(): Unit = runBlocking {
        DirectWriterMasterHarness().use { h ->
            val tokens = h.seedAndSignIn()
            try {
                // Verify an unknown/invalid bearer on an un-warmed cache performs 0 clock observations.
                val clockBeforeBad = h.envCalls.get()
                val badCreds = LocalGatewayCredentials(h.connId, OpaqueCredential(ByteArray(52) { 0x55 }))
                try {
                    assertEquals(LocalSessionViewResult.Denied, h.security.authentication.current(badCreds))
                    assertNull(h.security.principalFactory.authenticateLocal(badCreds))
                } finally { badCreds.bearer.destroy() }
                assertEquals(
                    clockBeforeBad,
                    h.envCalls.get(),
                    "RAM cache miss with invalid/unknown bearer must perform 0 monotonic clock observations",
                )

                // Verify a valid bearer with cold cache + unqualified protection performs 0 clock observations.
                h.protection.status = KeyProtectionStatus.UNQUALIFIED_CONTEXT
                val clockBeforeUnqual = h.envCalls.get()
                val cUnqual = h.creds(tokens)
                try {
                    assertEquals(LocalSessionViewResult.Unavailable, h.security.authentication.current(cUnqual))
                    assertUnavailable { h.security.principalFactory.authenticateLocal(cUnqual) }
                } finally { cUnqual.bearer.destroy() }
                assertEquals(
                    clockBeforeUnqual,
                    h.envCalls.get(),
                    "Cold RAM miss under unqualified protection must perform 0 monotonic clock observations",
                )
            } finally {
                tokens.destroy()
            }
        }
    }
}
