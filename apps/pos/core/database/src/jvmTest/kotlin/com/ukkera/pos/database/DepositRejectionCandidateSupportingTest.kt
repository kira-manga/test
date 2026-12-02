package com.ukkera.pos.database

import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*
import kotlin.test.*

/** Self-authored, NOT independent. DHC v1.0.1 candidate DATA only; the unchanged
 * frozen CCJR inputs mint no authority. Genuine original completion is tested separately. */
class DepositRejectionCandidateSupportingTest {
    private val input = CashClosingRejectionDataInputs
    private val profile = RuntimeHistoricalDepositRejectionProfile
    private fun data(reason: String, action: SecurityAction): RuntimeCommandAuthorizationEvidenceV1 {
        val seed = input.evidence()
        return seed.copy(commandName = profile.command.name, commandVersion = 1,
            requirement = seed.requirement.copy(action = action, reasonCode = reason, ownerId = input.employee,
                verb = PermissionVerb.PERFORM, limitKind = "monetary", amount = Money(Currency.EGP, 200), baseAmount = null))
    }

    @Test fun distinctExactKeyDoesNotChangeOriginalEnumSelectionOrMatchers() {
        assertNull(RuntimeHistoricalConfigurationRejectionProfile.fromCommand(profile.command))
        assertSame(profile, RuntimeHistoricalConfigurationRejectionSelector.fromCommand(profile.command))
        assertNull(RuntimeHistoricalConfigurationRejectionSelector.fromCommand(CommandKey(profile.command.name, 2)))
        for (old in RuntimeHistoricalConfigurationRejectionProfile.entries) {
            assertSame(old, RuntimeHistoricalConfigurationRejectionSelector.fromCommand(old.command))
            assertFalse(old.matches(input.header(), data("sales.deposit.collect", SecurityAction.CASH_MOVE)))
        }
    }

    @Test fun onlyExactFiveEffectOwnerBoundInteractiveDepositCarriersAreCandidates() {
        for ((reason, action) in listOf("sales.deposit.collect" to SecurityAction.CASH_MOVE,
            "sales.deposit.refund" to SecurityAction.REFUND_RECORD)) {
            val original = data(reason, action)
            assertTrue(profile.matches(input.header(), original))
            assertTrue(profile.acceptsRejection(original, "sales.deposit.refused"))
            val none = original.copy(requirement = original.requirement.copy(limitKind = "none", amount = null))
            assertFalse(profile.matches(input.header(), none)) // required-amount auth cannot admit this original
            val r = original.requirement
            for (changed in listOf(r.copy(ownerId = null), r.copy(verb = PermissionVerb.ADMINISTER),
                r.copy(reasonCode = "$reason.extra"), r.copy(amount = Money(Currency.EGP, 0)),
                r.copy(amount = Money(Currency.EGP, -1)), r.copy(baseAmount = Money(Currency.EGP, 1)),
                r.copy(operationId = OperationId.random()), r.copy(action = SecurityAction.CASH_CONFIGURE))) {
                assertFalse(profile.matches(input.header(), original.copy(requirement = changed)))
            }
            for (changed in listOf(original.copy(commandVersion = 2), original.copy(commandName = "sales.cash.control"),
                original.copy(actionApprovalId = DomainId.random()), original.copy(capturedChanges = 6),
                original.copy(purposeTag = RuntimeWritePurposeV2.COMMAND_APPLY.tag))) {
                assertFalse(profile.matches(input.header(), changed))
                assertFalse(profile.acceptsRejection(changed, "sales.deposit.refused"))
            }
            assertFalse(profile.matches(input.header().copy(changeCount = 6), original))
            assertFalse(profile.matches(input.header().copy(purpose = RuntimeWritePurposeV2.COMMAND_APPLY), original))
            assertFalse(profile.acceptsRejection(original, "committed"))
            assertFalse(profile.acceptsRejection(original, "cash.safe.float.refused"))
        }
    }

    @Test fun signedAbsenceHasExplicitZeroAndMissingAmountCannotBecomeARecordedOriginal() {
        val seed = data("sales.deposit.no_terms", SecurityAction.CASH_MOVE)
        val absent = seed.copy(requirement = seed.requirement.copy(amount = Money(Currency.EGP, 0)))
        assertTrue(profile.matches(input.header(), absent))
        assertFalse(profile.matches(input.header(), seed))
        assertFalse(profile.matches(input.header(), absent.copy(requirement = absent.requirement.copy(action = SecurityAction.REFUND_RECORD))))
        assertFalse(profile.matches(input.header(), absent.copy(requirement = absent.requirement.copy(reasonCode = "sales.deposit.collect"))))
        for (action in listOf(SecurityAction.CASH_MOVE, SecurityAction.REFUND_RECORD)) {
            val v = data("sales.deposit.unavailable", action)
            val missing = v.copy(requirement = v.requirement.copy(limitKind = "none", amount = null))
            assertFalse(profile.matches(input.header(), missing))
            assertFalse(profile.matches(input.header(), v))
            assertFalse(profile.matches(input.header(), missing.copy(requirement = missing.requirement.copy(ownerId = null))))
        }
    }
}
