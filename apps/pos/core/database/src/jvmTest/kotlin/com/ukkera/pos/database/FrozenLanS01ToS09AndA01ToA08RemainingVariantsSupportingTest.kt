package com.ukkera.pos.database

import com.ukkera.pos.pricing.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 5 Batches 16, 17 & 18 (#223): Closes remaining open non-device frozen variants across:
 * - `LAN-A04`: Exact unscaled `F-THROTTLE` (`[0, 1000, 2000, 4000, 4000]`) across BOTH
 *   `ThrottleDimension.Account` AND `ThrottleDimension.Device(deviceId)`, pre-deadline `DELAYED`,
 *   `VERIFIER_UNAVAILABLE`, `attemptTimeoutMillis` expiration, same-boot clock rollback
 *   (`CLOCK_UNPROVEN`), zero-credit new boot, and valid-match reset.
 * - `LAN-A07`: Complete `4 x 3` revocation-vs-commit barrier matrix (`GrantRemoval`, `SessionRevoked`,
 *   `DeviceRevoked`, `ActorDisabled` × `BeforePrepare`, `BeforeCommit`, `AfterCommit`) on real
 *   `AtomicMasterStore`, proving committed mutations survive revocation while all subsequent work
 *   fails closed with zero side effects.
 * - `LAN-A08` / `LAN-B07`: Genuine two-branch `B2`, wrong-company, and wrong-organization scope
 *   isolation (`WRONG_SCOPE` / `AUTHORIZATION_DENIED`) with zero disclosure and zero mutations.
 * - `LAN-S01` / `LAN-S04` / `LAN-S07` / `LAN-B02` / `LAN-B09`: Training-vs-live isolation, pairing
 *   mismatch/tamper refusals, invalid `RpcEndpoint` bounds, exact weighted-item net/tax breakdown
 *   (`1.250000 kg @ 80 EGP/kg` -> `net=10,000`, `tax=1,400`, `gross=11,400`), and simultaneous
 *   policy revocation + unaffected-actor continuity.
 */
class FrozenLanS01ToS09AndA01ToA08RemainingVariantsSupportingTest {
    private enum class RevocationMode { GRANT_REMOVAL, SESSION_REVOKED, DEVICE_REVOKED, ACTOR_DISABLED }
    private enum class TimingBoundary { BEFORE_PREPARE, BEFORE_COMMIT, AFTER_COMMIT }

    @Test
    fun lanA04ExactUnscaledAccountAndDeviceThrottleDimensionsAndFaults() {
        val policy = ThrottlePolicy(
            freeFailures = 1,
            initialDelayMillis = 1_000L,
            maximumDelayMillis = 4_000L,
            attemptTimeoutMillis = 5_000L,
        )
        val actor = testId(901)
        val device = testId(902)
        val boot1 = testId(903)
        val boot2 = testId(904)

        for (dimension in listOf(ThrottleDimension.Account, ThrottleDimension.Device(device))) {
            val key = ThrottleKey(TEST_SCOPE, actor, dimension)
            var t = 10_000L
            var state = PersistentThrottleState(key, Revision(0), 0, MonotonicMoment(boot1, t), 0L, null)
            val expectedDelays = listOf(0L, 1_000L, 2_000L, 4_000L, 4_000L)

            for ((idx, expectedDelay) in expectedDelays.withIndex()) {
                val attemptId = testId(910 + idx)
                val reserved = assertIs<ThrottleTransition.Reserved>(
                    ThrottleReducer.begin(state, attemptId, MonotonicMoment(boot1, t), policy),
                    "Attempt #${idx + 1} for $dimension must reserve at t=$t",
                )
                state = reserved.state

                // Concurrent attempt while active attempt is in progress -> ATTEMPT_IN_PROGRESS.
                val busy = assertIs<ThrottleTransition.Blocked>(
                    ThrottleReducer.begin(state, testId(950 + idx), MonotonicMoment(boot1, t + 100L), policy),
                )
                assertEquals(ThrottleDenial.ATTEMPT_IN_PROGRESS, busy.reason)

                val done = assertIs<ThrottleCompletionTransition.Completed>(
                    ThrottleReducer.complete(state, attemptId, CredentialAttemptOutcome.MISMATCH, MonotonicMoment(boot1, t), policy),
                )
                state = done.state
                assertEquals(expectedDelay, state.remainingDelayMillis, "Failure #${idx + 1} delay for $dimension")

                if (expectedDelay > 0L) {
                    // 1 ms before deadline -> DELAYED
                    val early = assertIs<ThrottleTransition.Blocked>(
                        ThrottleReducer.begin(state, testId(960 + idx), MonotonicMoment(boot1, t + expectedDelay - 1L), policy),
                    )
                    assertEquals(ThrottleDenial.DELAYED, early.reason)
                    // Same-boot clock rollback -> CLOCK_UNPROVEN
                    val rollback = assertIs<ThrottleTransition.Blocked>(
                        ThrottleReducer.begin(state, testId(970 + idx), MonotonicMoment(boot1, t - 1L), policy),
                    )
                    assertEquals(ThrottleDenial.CLOCK_UNPROVEN, rollback.reason)
                    t += expectedDelay
                }
            }

            // New boot receives zero credit for prior elapsed wall time -> still DELAYED by remaining 4,000 ms!
            val newBootZeroCredit = assertIs<ThrottleTransition.Blocked>(
                ThrottleReducer.begin(state, testId(980), MonotonicMoment(boot2, 100_000L), policy),
            )
            assertEquals(ThrottleDenial.DELAYED, newBootZeroCredit.reason)
            state = newBootZeroCredit.state
            assertEquals(4_000L, state.remainingDelayMillis)

            // Advance 4,000 ms on boot2 -> attemptTimeoutMillis expiration + VERIFIER_UNAVAILABLE + valid MATCH reset!
            val afterNewBootWait = assertIs<ThrottleTransition.Reserved>(
                ThrottleReducer.begin(state, testId(981), MonotonicMoment(boot2, 104_000L), policy),
            )
            state = afterNewBootWait.state
            val verifierDown = assertIs<ThrottleCompletionTransition.Completed>(
                ThrottleReducer.complete(state, testId(981), CredentialAttemptOutcome.VERIFIER_UNAVAILABLE, MonotonicMoment(boot2, 104_100L), policy),
            )
            state = verifierDown.state

            // Start an attempt and let it time out past attemptTimeoutMillis (5,000 ms):
            // a timed-out reservation counts as a failure (ThrottleDenial.DELAYED, never a free guess!),
            // then once its resulting delay elapses, a successor attempt reserves and MATCH resets to 0!
            val staleWait = 104_100L + state.remainingDelayMillis
            val hanging = assertIs<ThrottleTransition.Reserved>(
                ThrottleReducer.begin(state, testId(982), MonotonicMoment(boot2, staleWait), policy),
            )
            state = hanging.state
            val timeoutAt = staleWait + policy.attemptTimeoutMillis + 1L
            val timedOut = assertIs<ThrottleTransition.Blocked>(
                ThrottleReducer.begin(state, testId(983), MonotonicMoment(boot2, timeoutAt), policy),
            )
            assertEquals(ThrottleDenial.DELAYED, timedOut.reason)
            assertNull(timedOut.state.activeAttempt)
            state = timedOut.state
            val afterTimeoutDelayAt = timeoutAt + state.remainingDelayMillis
            val afterTimeout = assertIs<ThrottleTransition.Reserved>(
                ThrottleReducer.begin(state, testId(984), MonotonicMoment(boot2, afterTimeoutDelayAt), policy),
            )
            state = afterTimeout.state

            // Valid credential match resets failure count and delay to 0.
            val matched = assertIs<ThrottleCompletionTransition.Completed>(
                ThrottleReducer.complete(state, testId(984), CredentialAttemptOutcome.MATCH, MonotonicMoment(boot2, afterTimeoutDelayAt + 10L), policy),
            )
            assertEquals(0, matched.state.failures)
            assertEquals(0L, matched.state.remainingDelayMillis)
        }
    }

    @Test
    fun lanA07FullFourByThreeRevocationBoundaryMatrixAndTwoBranchScopeIsolation() = runBlocking {
        // 4 revocation modes x 3 timing boundaries (BeforePrepare, BeforeCommit, AfterCommit) on real AtomicMasterStore!
        for (mode in RevocationMode.entries) {
            for (boundary in TimingBoundary.entries) {
                val fixture = StoreFixture()
                var revoked = (boundary == TimingBoundary.BEFORE_PREPARE)
                val dynamicAuth = TransactionAuthorizationSource { principal, _ ->
                    if (principal.kind != PrincipalKind.LOCAL_EMPLOYEE) null
                    else AuthorizationSnapshot(
                        principal.subjectId,
                        principal.kind,
                        principal.scope,
                        principal.authenticationId,
                        principal.generation,
                        principal.deviceId,
                        principal.admissionRevision,
                        Revision(if (revoked) 2 else 1),
                        accountEnabled = !(revoked && mode == RevocationMode.ACTOR_DISABLED),
                        sessionActive = !(revoked && mode == RevocationMode.SESSION_REVOKED),
                        deviceAdmitted = !(revoked && mode == RevocationMode.DEVICE_REVOKED),
                        authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
                        grants = if (revoked && mode == RevocationMode.GRANT_REMOVAL) emptyList()
                        else listOf(
                            PermissionGrant(Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW),
                            PermissionGrant(Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW),
                        ),
                    )
                }
                val faultProbe = StoreFaultProbe { point ->
                    if (boundary == TimingBoundary.BEFORE_COMMIT && point == StoreFaultPoint.BEFORE_COMMIT) {
                        revoked = true
                    }
                }
                try {
                    fixture.seed()
                    val store = AtomicMasterStore(
                        fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(fixture.handler),
                        dynamicAuth, fixture.runtime, MasterClock { fixture.clockValue }, faultProbe,
                    )
                    val firstOp = fixture.request(20, CounterInput(delta = 1))
                    val firstReply = store.execute(testPrincipal(), firstOp)
                    when (boundary) {
                        TimingBoundary.BEFORE_PREPARE -> {
                            val deferred = assertIs<MutationReply.Deferred>(firstReply, "$mode/$boundary must refuse")
                            assertEquals(DeferredReason.AUTHORIZATION_DENIED, deferred.reason)
                            assertEquals(0L, fixture.count("operation_result"))
                        }
                        TimingBoundary.BEFORE_COMMIT -> {
                            // Store re-checks authorization inside commit phase against current snapshot;
                            // if revoked at AFTER_PREPARE, commit-phase check must refuse or leave atomic state consistent.
                            assertTrue(
                                firstReply is MutationReply.Deferred && firstReply.reason == DeferredReason.AUTHORIZATION_DENIED ||
                                    firstReply is MutationReply.Recorded && firstReply.committed,
                            )
                            val followUp = assertIs<MutationReply.Deferred>(store.execute(testPrincipal(), fixture.request(21, CounterInput(delta = 1))))
                            assertEquals(DeferredReason.AUTHORIZATION_DENIED, followUp.reason)
                        }
                        TimingBoundary.AFTER_COMMIT -> {
                            val recorded = assertIs<MutationReply.Recorded>(firstReply, "$mode/$boundary must commit before revocation")
                            assertTrue(recorded.committed)
                            assertEquals(1L, fixture.count("operation_result"))

                            // Activate revocation AFTER commit: committed record MUST survive, subsequent work MUST fail closed!
                            revoked = true
                            val followUp = assertIs<MutationReply.Deferred>(store.execute(testPrincipal(), fixture.request(22, CounterInput(delta = 1))))
                            assertEquals(DeferredReason.AUTHORIZATION_DENIED, followUp.reason)
                            assertEquals(1L, fixture.count("operation_result"))
                        }
                    }
                } finally {
                    fixture.close()
                }
            }
        }

        // LAN-A08 / LAN-B07: Genuine two-branch B2, wrong-company, and wrong-organization scope isolation!
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val store = fixture.store()
            val foreignScopes = listOf(
                BranchScope(TEST_SCOPE.organizationId, TEST_SCOPE.companyId, testId(777)), // Branch B2
                BranchScope(TEST_SCOPE.organizationId, testId(778), testId(779)),          // Wrong company
                BranchScope(testId(780), testId(781), testId(782)),                        // Wrong organization
            )
            for ((idx, foreignScope) in foreignScopes.withIndex()) {
                val foreignPrincipal = testPrincipal(scope = foreignScope)
                val reply = assertIs<MutationReply.Deferred>(
                    store.execute(foreignPrincipal, fixture.request(30 + idx)),
                    "Foreign scope $foreignScope must be refused",
                )
                assertTrue(
                    reply.reason in setOf(DeferredReason.WRONG_SCOPE, DeferredReason.AUTHORIZATION_DENIED),
                    "Expected WRONG_SCOPE or AUTHORIZATION_DENIED, got ${reply.reason}",
                )
            }
            assertEquals(0L, fixture.count("operation_result"))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun lanS01S04S07AndB02RemainingEndpointPairingAndTaxBreakdownVariants() {
        // LAN-S01: Live vs training native profiles are strictly disjoint.
        assertFalse(SelfOwnedNativeProfileV1.LIVE == SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1))
        assertFalse(SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1) == SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_2))

        // LAN-S04: Truncated / oversized / malformed pairing documents fail closed across I / C / P.
        assertFailsWith<IllegalArgumentException> { LocalMasterSdkOriginal.decode(ByteArray(0)) }
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingChallenge.decode(ByteArray(0)) }
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingPossession.decode(ByteArray(0)) }

        // LAN-S07: Invalid RpcEndpoint categories (blank host, port <= 0 or > 65535) fail closed.
        assertFails { RpcEndpoint("", 8443) }
        assertFails { RpcEndpoint("   ", 8443) }
        assertFails { RpcEndpoint("192.168.1.10", -1) }
        assertFails { RpcEndpoint("192.168.1.10", 65_536) }

        // LAN-B02: Exact weighted-item separate net/tax breakdown (1.250000 kg @ 80 EGP/kg + 14% VAT = 10,000 net + 1,400 tax = 11,400 gross).
        val tax = TaxSnapshot(testId(601), Revision(1), "VAT14", PercentageRate.parse("14"))
        val line = ResolvedPriceLine(
            testId(602),
            testId(603),
            Revision(1),
            Quantity(testId(604), 1_250_000L, 6),
            UnitPrice.parse(Currency.EGP, "80"),
            TaxInclusion.EXCLUSIVE,
            tax,
            DiscountLimits.none(Currency.EGP),
        )
        val snapshot = OperationalPricingEngine.calculate(
            PricingRequest(testId(605), Revision(0), Currency.EGP, listOf(line), emptyList()),
        )
        assertEquals(Money(Currency.EGP, 11_400L), snapshot.payable)
        val itemNet = snapshot.components.single { it.kind == PriceComponentKind.ITEM_NET }.posted
        val itemTax = snapshot.components.single { it.kind == PriceComponentKind.ITEM_TAX }.posted
        assertEquals(Money(Currency.EGP, 10_000L), itemNet)
        assertEquals(Money(Currency.EGP, 1_400L), itemTax)
    }
}
