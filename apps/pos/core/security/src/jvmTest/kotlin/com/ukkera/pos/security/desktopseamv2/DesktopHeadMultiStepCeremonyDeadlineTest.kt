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

/**
 * Regression test for multi-step employee enrollment & policy activation head approval deadlines:
 * approving an employee ceremony persists `approval.expires` for the full 5-minute
 * [SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS] ceremony window rather than clamping it to
 * the 30-second [SelfOwnedInstallationProfileV1.NATIVE_OPERATION_MILLIS] per-call watchdog, while
 * still expiring strictly at `actionDeadline` and preserving the 30-second clamp on single-call
 * ceremonies.
 */
class DesktopHeadMultiStepCeremonyDeadlineTest {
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
    private val actionId = DomainId("0f1e2d3c-4b5a-4968-8776-655443322119")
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

    private fun <T> runStage(
        work: AndroidOwnedInstallationWork,
        head: SelfOwnedDesktopCompanyHeadV2,
        block: (SelfOwnedDesktopCompanyHeadV2) -> T,
    ): AndroidOwnedResult<T> = runBlocking {
        work.run {
            object : AndroidOwnedTask<T> {
                override fun execute(): T = block(head)
                override fun discard(value: T) = Unit
                override fun clearInputs() = Unit
            }
        }
    }

    @Test
    fun multiStepEmployeeCeremoniesSurviveHumanPasswordEntryPastSingleCallWatchdogAndExpireAtActionDeadline() {
        val seam = founded()
        val work = seam.openWork()
        val head = SelfOwnedDesktopCompanyHeadV2(seam.environment, seam.store, seam.keys, work)
        try {
            for (ceremony in listOf(
                SelfOwnedDesktopHeadCeremonyV2.EMPLOYEE_ENROLLMENT,
                SelfOwnedDesktopHeadCeremonyV2.EMPLOYEE_POLICY_ACTIVATION,
            )) {
                val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
                val approval = assertIs<AndroidOwnedResult.Value<SelfOwnedDesktopCompanyHeadV2.Approval>>(
                    runStage(work, head) {
                        it.authenticate(ceremony, actionId, digest, "head.one", headSecret.toCharArray(), actionDeadline)
                    },
                ).value
                assertEquals(actionDeadline, approval.expires)

                // Human spends 45 seconds (> 30s single-call watchdog, < 5 min PENDING_ACTION_MILLIS)
                // entering the new employee password before clicking Save employee.
                seam.elapsed.addAndGet(45_000L)
                assertIs<AndroidOwnedResult.Value<Unit>>(
                    runStage(work, head) { h ->
                        h.requireStillCurrent(approval, h.readState()!!, ceremony, actionId, digest)
                    },
                )

                // Split-stage head credential flow must honor the exact same multi-step deadline.
                val splitDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
                val reserved = assertIs<AndroidOwnedResult.Value<SelfOwnedDesktopCompanyHeadV2.ReservedHeadCredential>>(
                    runStage(work, head) {
                        it.reserveHeadCredential(ceremony, actionId, digest, "head.one", splitDeadline)
                    },
                ).value
                val derived = assertIs<AndroidOwnedResult.Value<SelfOwnedDesktopCompanyHeadV2.DerivedHeadCredential>>(
                    runStage(work, head) {
                        it.deriveHeadCredential(reserved, headSecret.toCharArray())
                    },
                ).value
                val splitApproval = assertIs<AndroidOwnedResult.Value<SelfOwnedDesktopCompanyHeadV2.Approval>>(
                    runStage(work, head) { it.completeHeadCredential(derived) },
                ).value
                assertEquals(splitDeadline, splitApproval.expires)
                seam.elapsed.addAndGet(45_000L)
                assertIs<AndroidOwnedResult.Value<Unit>>(
                    runStage(work, head) { h ->
                        h.requireStillCurrent(splitApproval, h.readState()!!, ceremony, actionId, digest)
                    },
                )

                // Advancing past actionDeadline MUST still fail closed with AUTHENTICATION_REFUSED.
                seam.elapsed.set(splitDeadline + 1L)
                val expired = assertIs<AndroidOwnedResult.Unavailable>(
                    runStage(work, head) { h ->
                        h.requireStillCurrent(splitApproval, h.readState()!!, ceremony, actionId, digest)
                    },
                )
                assertEquals(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED, expired.reason)
            }
        } finally {
            head.close()
            seam.closeWork(work)
        }
    }

    @Test
    fun singleStepCeremoniesStillClampExpiryToSingleCallWatchdog() {
        val seam = founded()
        val work = seam.openWork()
        val head = SelfOwnedDesktopCompanyHeadV2(seam.environment, seam.store, seam.keys, work)
        try {
            val actionDeadline = seam.elapsed.get() + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
            val approval = assertIs<AndroidOwnedResult.Value<SelfOwnedDesktopCompanyHeadV2.Approval>>(
                runStage(work, head) {
                    it.authenticate(
                        SelfOwnedDesktopHeadCeremonyV2.POLICY_PUBLISH,
                        actionId,
                        digest,
                        "head.one",
                        headSecret.toCharArray(),
                        actionDeadline,
                    )
                },
            ).value
            seam.elapsed.addAndGet(SelfOwnedInstallationProfileV1.NATIVE_OPERATION_MILLIS + 1_000L)
            val expired = assertIs<AndroidOwnedResult.Unavailable>(
                runStage(work, head) { h ->
                    h.requireStillCurrent(
                        approval,
                        h.readState()!!,
                        SelfOwnedDesktopHeadCeremonyV2.POLICY_PUBLISH,
                        actionId,
                        digest,
                    )
                },
            )
            assertEquals(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED, expired.reason)
        } finally {
            head.close()
            seam.closeWork(work)
        }
    }
}
