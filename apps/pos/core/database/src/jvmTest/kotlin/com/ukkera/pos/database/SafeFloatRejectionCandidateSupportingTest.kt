package com.ukkera.pos.database

import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import kotlin.test.*

/** Self-authored, NOT independent. SFH v1.0.0 candidate DATA only: unchanged inert
 * CCJR inputs supply no original authority/admission. Genuine native refusal completion
 * and exact original recovery are exercised separately in SafeFloatNativeHistorySupportingTest. */
class SafeFloatRejectionCandidateSupportingTest {
    private val input = CashClosingRejectionDataInputs
    private val profile = RuntimeHistoricalSafeFloatRejectionProfile
    private fun data(reason: String, action: SecurityAction): RuntimeCommandAuthorizationEvidenceV1 {
        val seed = input.evidence()
        return seed.copy(commandName = profile.command.name, commandVersion = profile.command.version,
            requirement = seed.requirement.copy(action = action, reasonCode = reason, ownerId = input.employee,
                limitKind = "monetary", amount = Money(Currency.EGP, 20000), baseAmount = null))
    }

    @Test fun exactSafeFloatSelectorDoesNotChangeAnyOriginalEnumVariantOrMatcher() {
        assertNull(RuntimeHistoricalConfigurationRejectionProfile.fromCommand(profile.command))
        assertSame(profile, RuntimeHistoricalConfigurationRejectionSelector.fromCommand(profile.command))
        for (old in RuntimeHistoricalConfigurationRejectionProfile.entries) {
            assertSame(old, RuntimeHistoricalConfigurationRejectionSelector.fromCommand(old.command))
            assertFalse(old.matches(input.header(), data("cash.safe.float.issue", SecurityAction.CASH_TRANSFER)))
        }
        assertNull(RuntimeHistoricalConfigurationRejectionSelector.fromCommand(CommandKey(profile.command.name, 2)))
        assertNull(RuntimeHistoricalConfigurationRejectionSelector.fromCommand(CommandKey("uninstalled.cash.write", 1)))
    }

    @Test fun onlyExactOwnerBoundPositiveAmountAndFiveNonbusinessRejectionCarriersAreCandidates() {
        for ((reason, action) in listOf("cash.safe.float.issue" to SecurityAction.CASH_TRANSFER,
            "cash.safe.float.receive" to SecurityAction.CASH_RECEIVE, "cash.safe.float.recall" to SecurityAction.CASH_TRANSFER)) {
            val actual = data(reason, action)
            assertTrue(profile.matches(input.header(), actual))
            assertTrue(profile.acceptsRejection(actual, "cash.safe.float.refused"))
            assertTrue(profile.matchesAdditionalDeviceCandidate(input.header(), actual))
            val r = actual.requirement
            for (changed in listOf(r.copy(ownerId = null), r.copy(amount = Money(Currency.EGP, 0)),
                r.copy(amount = Money(Currency.EGP, -1)), r.copy(limitKind = "none"),
                r.copy(baseAmount = Money(Currency.EGP, 1)), r.copy(verb = PermissionVerb.ADMINISTER),
                r.copy(action = SecurityAction.CASH_MOVE), r.copy(reasonCode = "$reason.extra"),
                r.copy(operationId = OperationId.random()))) {
                assertFalse(profile.matches(input.header(), actual.copy(requirement = changed)))
                assertFalse(profile.acceptsRejection(actual.copy(requirement = changed), "cash.safe.float.refused"))
            }
            for (changed in listOf(actual.copy(commandVersion = 2), actual.copy(actionApprovalId = DomainId.random()),
                actual.copy(commandName = "sales.cash.control"), actual.copy(capturedChanges = actual.capturedChanges + 1),
                actual.copy(purposeTag = RuntimeWritePurposeV2.COMMAND_APPLY.tag))) {
                assertFalse(profile.matches(input.header(), changed))
                assertFalse(profile.acceptsRejection(changed, "cash.safe.float.refused"))
            }
            assertFalse(profile.matches(input.header().copy(changeCount = 6), actual))
            assertFalse(profile.matches(input.header().copy(purpose = RuntimeWritePurposeV2.COMMAND_APPLY), actual))
            assertFalse(profile.acceptsRejection(actual, "committed"))
            assertFalse(profile.acceptsRejection(actual, "sales.domain_rejected"))
        }
    }

    @Test fun missingSourceCarrierHasNoAmountAndCannotBorrowAnotherActionOrReason() {
        for (action in listOf(SecurityAction.CASH_TRANSFER, SecurityAction.CASH_RECEIVE)) {
            val base = data("cash.safe.float.unavailable", action)
            val actual = base.copy(requirement = base.requirement.copy(limitKind = "none", amount = null))
            assertTrue(profile.matches(input.header(), actual))
            for (changed in listOf(actual.requirement.copy(limitKind = "monetary", amount = Money(Currency.EGP, 1)),
                actual.requirement.copy(ownerId = null), actual.requirement.copy(action = SecurityAction.CASH_CLOSE),
                actual.requirement.copy(reasonCode = "cash.safe.receive"),
                actual.requirement.copy(baseAmount = Money(Currency.EGP, 1))))
                assertFalse(profile.matches(input.header(), actual.copy(requirement = changed)))
        }
    }
}
