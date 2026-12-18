package com.ukkera.pos.security.desktopseamv2

import com.ukkera.pos.security.AndroidOwnedInstallationWork
import com.ukkera.pos.security.AndroidOwnedResult
import com.ukkera.pos.security.AndroidOwnedTask
import com.ukkera.pos.security.LocalCompanyFoundingFactsV1
import com.ukkera.pos.security.LocalCompanyHeadLifetimeV1
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedCompanyFactsV1
import com.ukkera.pos.security.SelfOwnedDesktopCompanyHeadV2
import com.ukkera.pos.security.SelfOwnedDesktopHeadCeremonyV2
import com.ukkera.pos.security.SelfOwnedDesktopProvisionerV2
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedInstallationProfileV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies the split named-head credential stages ([SelfOwnedDesktopCompanyHeadV2.reserveHeadCredential],
 * [SelfOwnedDesktopCompanyHeadV2.deriveHeadCredential], [SelfOwnedDesktopCompanyHeadV2.completeHeadCredential])
 * used by Desktop V2 original-installation approval to stay within per-operation watchdog budgets
 * while preserving every durable-throttle, single-flight, withdrawal, and action-deadline invariant.
 */
class DesktopSplitHeadCredentialTest {
    private val facts = SelfOwnedCompanyFactsV1(
        "Synthetic Company",
        "Synthetic Person",
        "installer.one",
        SelfOwnedKeyProtectionV1.OS_ISOLATED,
    )
    private val founding = LocalCompanyFoundingFactsV1(
        facts,
        "Synthetic Head",
        "head.one",
        LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
        LocalCompanyHeadPurposeV1.entries.toSet(),
    )
    private val headSecret = "synthetic-head-pass-2026"
    private val action = DomainId("1f2e3d4c-5b6a-4978-8776-655443322119")
    private val digest = PayloadDigest("c".repeat(64))

    private fun founded(): DesktopSeamV2Double {
        val seam = DesktopSeamV2Double()
        val work = seam.openWork()
        try {
            val provisioner = SelfOwnedDesktopProvisionerV2(seam.environment, seam.store, seam.keys, work)
            provisioner.completeNewCompanyAndHead(
                provisioner.prepareNewCompanyAndHead(founding),
                "synthetic-installer-pass".toCharArray(),
                headSecret.toCharArray(),
            )
        } finally {
            seam.closeWork(work)
        }
        return seam
    }

    private class Session(val seam: DesktopSeamV2Double) {
        val work: AndroidOwnedInstallationWork = seam.openWork()
        val head: SelfOwnedDesktopCompanyHeadV2 = try {
            SelfOwnedDesktopCompanyHeadV2(seam.environment, seam.store, seam.keys, work)
        } catch (failure: Throwable) {
            seam.closeWork(work)
            throw failure
        }

        fun <T> stage(block: (SelfOwnedDesktopCompanyHeadV2) -> T): AndroidOwnedResult<T> = runBlocking {
            work.run {
                object : AndroidOwnedTask<T> {
                    override fun execute(): T = block(head)
                    override fun discard(value: T) = Unit
                    override fun clearInputs() = Unit
                }
            }
        }

        fun close() {
            head.close()
            seam.closeWork(work)
        }
    }

    private fun <T> session(seam: DesktopSeamV2Double, block: (Session) -> T): T {
        val s = Session(seam)
        try {
            return block(s)
        } finally {
            s.close()
        }
    }

    private fun <T> value(result: AndroidOwnedResult<T>): T = assertIs<AndroidOwnedResult.Value<T>>(result).value
    private fun reason(result: AndroidOwnedResult<*>): SelfOwnedInstallationFailureV1 =
        assertIs<AndroidOwnedResult.Unavailable>(result).reason

    @Test
    fun splitReserveDeriveCompleteSucceedsAndBindsActionDeadline() {
        val seam = founded()
        session(seam) { s ->
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            val reserved = value(
                s.stage {
                    it.reserveHeadCredential(
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                        "head.one",
                        actionDeadline,
                    )
                },
            )
            // Penalty is durably reserved before derivation runs.
            val midHead = value(s.stage { it.readState()!! }).head
            assertEquals(1, midHead.failedAttempts)
            assertTrue(midHead.reservationId != null)

            val derived = value(s.stage { it.deriveHeadCredential(reserved, headSecret.toCharArray()) })
            assertTrue(derived.matched)
            val approval = value(s.stage { it.completeHeadCredential(derived) })

            assertEquals(actionDeadline, approval.actionDeadline)
            assertTrue(approval.expires < approval.actionDeadline)
            value(
                s.stage { h ->
                    h.requireStillCurrent(
                        approval,
                        h.readState()!!,
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                    )
                },
            )
            val finalHead = value(s.stage { it.readState()!! }).head
            assertEquals(0, finalHead.failedAttempts)
            assertNull(finalHead.reservationId)
        }
    }

    @Test
    fun splitWrongSecretRetainsDurablePenaltyAndThrottles() {
        val seam = founded()
        session(seam) { s ->
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            val reserved = value(
                s.stage {
                    it.reserveHeadCredential(
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                        "head.one",
                        actionDeadline,
                    )
                },
            )
            val derived = value(s.stage { it.deriveHeadCredential(reserved, "wrong-synthetic-pass".toCharArray()) })
            assertEquals(
                SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED,
                reason(s.stage { it.completeHeadCredential(derived) }),
            )
            val penalized = value(s.stage { it.readState()!! }).head
            assertEquals(1, penalized.failedAttempts)
            assertNull(penalized.reservationId)
            assertTrue(penalized.cooldownMillis > 0L)

            // Immediate retry is throttled before PBKDF2.
            assertEquals(
                SelfOwnedInstallationFailureV1.THROTTLED,
                reason(
                    s.stage {
                        it.reserveHeadCredential(
                            SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                            action,
                            digest,
                            "head.one",
                            actionDeadline,
                        )
                    },
                ),
            )

            // Advancing past cooldown lets a fresh split ceremony succeed and clear the penalty.
            seam.elapsed.addAndGet(penalized.cooldownMillis)
            val r2 = value(
                s.stage {
                    it.reserveHeadCredential(
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                        "head.one",
                        actionDeadline,
                    )
                },
            )
            val d2 = value(s.stage { it.deriveHeadCredential(r2, headSecret.toCharArray()) })
            value(s.stage { it.completeHeadCredential(d2) })
            assertEquals(0, value(s.stage { it.readState()!! }).head.failedAttempts)
        }
    }

    @Test
    fun splitSingleFlightBusyAndDiscardedPreparationFailClosed() {
        val seam = founded()
        session(seam) { s ->
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            val reserved = value(
                s.stage {
                    it.reserveHeadCredential(
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                        "head.one",
                        actionDeadline,
                    )
                },
            )
            // Concurrent reserve and one-shot authenticate both refuse with BUSY while reserved.
            assertEquals(
                SelfOwnedInstallationFailureV1.BUSY,
                reason(
                    s.stage {
                        it.reserveHeadCredential(
                            SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                            action,
                            digest,
                            "head.one",
                            actionDeadline,
                        )
                    },
                ),
            )
            assertEquals(
                SelfOwnedInstallationFailureV1.BUSY,
                reason(
                    s.stage {
                        it.authenticate(
                            SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                            action,
                            digest,
                            "head.one",
                            headSecret.toCharArray(),
                            actionDeadline,
                        )
                    },
                ),
            )

            // Discarding the reservation releases single-flight lock, refuses stale derive, and preserves penalty.
            reserved.discard()
            assertEquals(
                SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED,
                reason(s.stage { it.deriveHeadCredential(reserved, headSecret.toCharArray()) }),
            )
            val penalized = value(s.stage { it.readState()!! }).head
            assertEquals(1, penalized.failedAttempts)
            assertTrue(penalized.cooldownMillis > 0L)
        }
    }

    @Test
    fun splitWithdrawalBetweenStagesRefusesCompletion() {
        val seam = founded()
        session(seam) { s ->
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            val reserved = value(
                s.stage {
                    it.reserveHeadCredential(
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                        "head.one",
                        actionDeadline,
                    )
                },
            )
            val derived = value(s.stage { it.deriveHeadCredential(reserved, headSecret.toCharArray()) })
            value(s.stage { it.withdrawHeadIssuance(LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE) })
            assertEquals(
                SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
                reason(s.stage { it.completeHeadCredential(derived) }),
            )
        }
    }

    @Test
    fun splitDoubleConsumeAndPairingOverlapFailClosed() {
        val seam = founded()
        session(seam) { s ->
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            val reserved = value(
                s.stage {
                    it.reserveHeadCredential(
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                        "head.one",
                        actionDeadline,
                    )
                },
            )
            // Device pairing ceremony also refuses with BUSY while split preparation is active.
            assertEquals(
                SelfOwnedInstallationFailureV1.BUSY,
                reason(
                    s.stage {
                        it.authenticateDevicePairing(
                            digest,
                            "head.one",
                            headSecret.toCharArray(),
                            actionDeadline,
                        ) {}
                    },
                ),
            )
            val derived = value(s.stage { it.deriveHeadCredential(reserved, headSecret.toCharArray()) })
            value(s.stage { it.completeHeadCredential(derived) })
            // Replaying an already-consumed DerivedHeadCredential is refused.
            assertEquals(
                SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED,
                reason(s.stage { it.completeHeadCredential(derived) }),
            )
        }
    }

    @Test
    fun splitRebootBetweenStagesRefusesCompletionAndReArmsCooldown() {
        val seam = founded()
        session(seam) { s ->
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            val reserved = value(
                s.stage {
                    it.reserveHeadCredential(
                        SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                        action,
                        digest,
                        "head.one",
                        actionDeadline,
                    )
                },
            )
            val derived = value(s.stage { it.deriveHeadCredential(reserved, headSecret.toCharArray()) })
            seam.nextBoot()
            assertEquals(
                SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED,
                reason(s.stage { it.completeHeadCredential(derived) }),
            )
        }
        // Next session on the new boot re-arms the retained cooldown from the interrupted attempt.
        session(seam) { s ->
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            assertEquals(
                SelfOwnedInstallationFailureV1.THROTTLED,
                reason(
                    s.stage {
                        it.reserveHeadCredential(
                            SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                            action,
                            digest,
                            "head.one",
                            actionDeadline,
                        )
                    },
                ),
            )
            val head = value(s.stage { it.readState()!! }).head
            assertEquals(1, head.failedAttempts)
            assertNull(head.reservationId)
            assertTrue(head.cooldownMillis > 0L)
        }
    }
}
