package com.ukkera.pos.database

import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*
import kotlin.test.*

/** Self-authored, NOT independent. EXR v1.0.0 inert candidate DATA; unchanged
 * CCJR inputs grant no authority or native admission. Real refusal closure runs separately. */
class ExchangeRejectionCandidateSupportingTest {
    private val input = CashClosingRejectionDataInputs
    private val profile = RuntimeHistoricalExchangeRejectionProfile
    private fun data(): RuntimeCommandAuthorizationEvidenceV1 {
        val seed = input.evidence()
        return seed.copy(commandName = profile.command.name, commandVersion = 1,
            requirement = seed.requirement.copy(action = SecurityAction.REFUND_RECORD, verb = PermissionVerb.PERFORM,
                reasonCode = "exchange.offset.apply", ownerId = input.employee, limitKind = "monetary",
                amount = Money(Currency.EGP, 11400), baseAmount = null))
    }

    @Test fun onlyDistinctExactKeySelectsTheNewCarrier() {
        assertSame(profile, RuntimeHistoricalConfigurationRejectionSelector.fromCommand(profile.command))
        assertNull(RuntimeHistoricalConfigurationRejectionProfile.fromCommand(profile.command))
        assertNull(RuntimeHistoricalConfigurationRejectionSelector.fromCommand(CommandKey(profile.command.name, 2)))
        for (old in RuntimeHistoricalConfigurationRejectionProfile.entries) {
            assertSame(old, RuntimeHistoricalConfigurationRejectionSelector.fromCommand(old.command))
            assertFalse(old.matches(input.header(), data()))
        }
    }

    @Test fun exactAmountOwnerPurposeAndFiveEffectsAreMandatory() {
        val original = data(); val r = original.requirement
        assertTrue(profile.matches(input.header(), original))
        assertTrue(profile.matchesAdditionalDeviceCandidate(input.header(), original))
        for (changed in listOf(r.copy(action = SecurityAction.CASH_MOVE), r.copy(verb = PermissionVerb.ADMINISTER),
            r.copy(reasonCode = "exchange.unavailable"), r.copy(ownerId = null), r.copy(amount = Money(Currency.EGP, 0)),
            r.copy(amount = Money(Currency.EGP, -1)), r.copy(baseAmount = Money(Currency.EGP, 1)),
            r.copy(limitKind = "none", amount = null), r.copy(operationId = OperationId.random())))
            assertFalse(profile.matches(input.header(), original.copy(requirement = changed)))
        for (changed in listOf(original.copy(actionApprovalId = DomainId.random()), original.copy(commandVersion = 2),
            original.copy(commandName = "sales.cash.control"), original.copy(capturedChanges = 6),
            original.copy(purposeTag = RuntimeWritePurposeV2.COMMAND_APPLY.tag))) {
            assertFalse(profile.matches(input.header(), changed))
            assertFalse(profile.acceptsRejection(changed, "sales.exchange.refused"))
        }
        assertFalse(profile.matches(input.header().copy(changeCount = 6), original))
        assertFalse(profile.matches(input.header().copy(purpose = RuntimeWritePurposeV2.COMMAND_APPLY), original))
    }

    @Test fun onlyFiniteDuplicateDomainAndCapacityCodesCanReachWholeOriginalProof() {
        for (code in listOf("sales.exchange.refused", "sales.domain_rejected", "sales.profile_unavailable"))
            assertTrue(profile.acceptsRejection(data(), code))
        for (code in listOf("committed", "sales.deposit.refused", "cash.safe.float.refused", "sales.other"))
            assertFalse(profile.acceptsRejection(data(), code))
    }
}
