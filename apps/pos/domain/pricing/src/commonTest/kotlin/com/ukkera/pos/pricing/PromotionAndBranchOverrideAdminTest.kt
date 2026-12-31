package com.ukkera.pos.pricing

import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PromotionAndBranchOverrideAdminTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun op(n: Int): OperationId = OperationId(id(n).value)
    private val scope = id(3)
    private val sku = id(100)
    private val companyRule = id(101)
    private val actor = id(102)
    private val t0 = UtcInstant.parseCanonical("2026-11-01T00:00:00Z")
    private val t1 = UtcInstant.parseCanonical("2026-11-10T00:00:00Z")
    private val t2 = UtcInstant.parseCanonical("2026-12-01T00:00:00Z")

    @Test
    fun branchPriceOverrideEnforcesCompanyBoundsResetAndIdempotentRetry() {
        var state = PromotionAndOverrideAdminState.empty(scope)
        val disabledBounds = BranchPriceOverridePolicyBounds(
            scope, sku, companyRule, UnitPrice.parse(Currency.EGP, "100"), TaxInclusion.INCLUSIVE, "VAT14",
            overridesPermitted = false,
            minimumAllowedUnitPrice = UnitPrice.parse(Currency.EGP, "90"),
            maximumAllowedUnitPrice = UnitPrice.parse(Currency.EGP, "110"),
        )
        val denied = assertIs<PromotionOverrideAdminResult.Rejected>(
            PromotionAndBranchOverrideAdmin.setBranchPriceOverride(
                state, op(1), Revision(0), disabledBounds, id(200), UnitPrice.parse(Currency.EGP, "95"), t0, t2, actor, "promo.branch", t0,
            ),
        )
        assertEquals(PromotionOverrideAdminFailure.BRANCH_OVERRIDES_DISABLED_BY_COMPANY, denied.reason)

        val enabledBounds = disabledBounds.copy(overridesPermitted = true)
        val outOfBounds = assertIs<PromotionOverrideAdminResult.Rejected>(
            PromotionAndBranchOverrideAdmin.setBranchPriceOverride(
                state, op(2), Revision(0), enabledBounds, id(200), UnitPrice.parse(Currency.EGP, "50"), t0, t2, actor, "too.low", t0,
            ),
        )
        assertEquals(PromotionOverrideAdminFailure.OVERRIDE_PRICE_OUT_OF_COMPANY_BOUNDS, outOfBounds.reason)

        val setRes = assertIs<PromotionOverrideAdminResult.Updated>(
            PromotionAndBranchOverrideAdmin.setBranchPriceOverride(
                state, op(3), Revision(0), enabledBounds, id(200), UnitPrice.parse(Currency.EGP, "95"), t0, t2, actor, "branch.match", t0,
            ),
        )
        assertFalse(setRes.idempotentReplay)
        state = setRes.state
        assertEquals(UnitPrice.parse(Currency.EGP, "95"), state.effectiveUnitPrice(sku, companyRule, UnitPrice.parse(Currency.EGP, "100"), t1))
        assertEquals(UnitPrice.parse(Currency.EGP, "100"), state.effectiveUnitPrice(sku, companyRule, UnitPrice.parse(Currency.EGP, "100"), t2))

        // Idempotent replay of op(3)
        assertTrue(
            assertIs<PromotionOverrideAdminResult.Updated>(
                PromotionAndBranchOverrideAdmin.setBranchPriceOverride(
                    state, op(3), Revision(0), enabledBounds, id(200), UnitPrice.parse(Currency.EGP, "95"), t0, t2, actor, "branch.match", t0,
                ),
            ).idempotentReplay,
        )

        // Reset branch price override back to company base (null)
        state = assertIs<PromotionOverrideAdminResult.Updated>(
            PromotionAndBranchOverrideAdmin.setBranchPriceOverride(
                state, op(4), state.revision, enabledBounds, id(201), null, t1, null, actor, "reset.to.company", t1,
            ),
        ).state
        assertEquals(UnitPrice.parse(Currency.EGP, "100"), state.effectiveUnitPrice(sku, companyRule, UnitPrice.parse(Currency.EGP, "100"), t1))
    }

    @Test
    fun promotionAdministrationValidatesCampaignSuspendAndPermanentRetirement() {
        var state = PromotionAndOverrideAdminState.empty(scope)
        val itemGroup = PromotionGroup(id(300), PromotionStage.ITEM)
        val billGroup = PromotionGroup(id(301), PromotionStage.BILL)
        val rule = PromotionRule(
            ruleId = id(310),
            revision = Revision(1),
            groupId = itemGroup.groupId,
            priority = 10,
            eligibility = PromotionEligibility(
                items = PromotionItemSelector(PromotionMatchMode.INCLUDED_SKU_OR_CATEGORY, includedSkuIds = setOf(sku)),
                channels = setOf(Code.exact("counter")),
                window = PromotionWindow(PromotionTimeMode.UTC_HALF_OPEN_WINDOW, t0, t2),
                thresholdBasis = PromotionThresholdBasis.ORIGINAL_COHORT_MARGINAL_GROSS,
            ),
            benefit = PromotionBenefit.ScopedDiscount(
                DiscountValue.Percentage(PercentageRate.parse("10")),
                PromotionDiscountInterpretation.ONCE_PER_MATCHED_SCOPE,
            ),
            limits = DiscountLimits(Money(Currency.EGP, 50_000), PercentageRate.parse("25")),
            maximumApplicationsPerBasket = 1,
            redemptionScope = PromotionRedemptionScope.BASKET_ONLY,
        )

        // Invalid group ordering (BILL before ITEM) fails closed through real validatePromotionCampaign
        val badOrder = assertIs<PromotionOverrideAdminResult.Rejected>(
            PromotionAndBranchOverrideAdmin.upsertPromotionRule(state, op(10), Revision(0), listOf(billGroup, itemGroup), rule, actor, t0),
        )
        assertEquals(PromotionOverrideAdminFailure.PROMOTION_VALIDATION_FAILED, badOrder.reason)

        // Valid campaign activates cleanly
        state = assertIs<PromotionOverrideAdminResult.Updated>(
            PromotionAndBranchOverrideAdmin.upsertPromotionRule(state, op(11), Revision(0), listOf(itemGroup, billGroup), rule, actor, t0),
        ).state
        assertEquals(1, state.activePromotionRules().size)

        // Retrying same op(11) with a DIFFERENT benefit discount MUST reject as CONFLICTING_RETRY_DIGEST!
        val tamperedBenefitRule = rule.copy(
            benefit = PromotionBenefit.ScopedDiscount(
                DiscountValue.Percentage(PercentageRate.parse("20")),
                PromotionDiscountInterpretation.ONCE_PER_MATCHED_SCOPE,
            ),
        )
        val conflict = assertIs<PromotionOverrideAdminResult.Rejected>(
            PromotionAndBranchOverrideAdmin.upsertPromotionRule(state, op(11), state.revision, listOf(itemGroup, billGroup), tamperedBenefitRule, actor, t0),
        )
        assertEquals(PromotionOverrideAdminFailure.CONFLICTING_RETRY_DIGEST, conflict.reason)

        // Suspend then verify an intervening upsert CANNOT drop itemGroup while suspended rule references it!
        state = assertIs<PromotionOverrideAdminResult.Updated>(
            PromotionAndBranchOverrideAdmin.transitionPromotionStatus(state, op(12), state.revision, rule.ruleId, PromotionAdminStatus.SUSPENDED, actor, t1),
        ).state
        assertEquals(0, state.activePromotionRules().size)

        val billOnlyRule = rule.copy(ruleId = id(311), groupId = billGroup.groupId)
        val dropGroupRej = assertIs<PromotionOverrideAdminResult.Rejected>(
            PromotionAndBranchOverrideAdmin.upsertPromotionRule(state, op(15), state.revision, listOf(billGroup), billOnlyRule, actor, t1),
        )
        assertEquals(PromotionOverrideAdminFailure.PROMOTION_VALIDATION_FAILED, dropGroupRej.reason)

        // Permanently retire; retired rule cannot be reactivated
        state = assertIs<PromotionOverrideAdminResult.Updated>(
            PromotionAndBranchOverrideAdmin.transitionPromotionStatus(state, op(13), state.revision, rule.ruleId, PromotionAdminStatus.RETIRED, actor, t1),
        ).state
        val reactivate = assertIs<PromotionOverrideAdminResult.Rejected>(
            PromotionAndBranchOverrideAdmin.transitionPromotionStatus(state, op(14), state.revision, rule.ruleId, PromotionAdminStatus.ACTIVE, actor, t1),
        )
        assertEquals(PromotionOverrideAdminFailure.RETIRED_RULE_CANNOT_REACTIVATE, reactivate.reason)
    }

    @Test
    fun validatePromotionCampaignEnforcesPerGroupAndPerRuleCollectionBoundsAndWarmupCaches() {
        val group = PromotionGroup(id(400), PromotionStage.ITEM)
        val baseRule = PromotionRule(
            ruleId = id(410),
            revision = Revision(1),
            groupId = group.groupId,
            priority = 1,
            eligibility = PromotionEligibility(
                items = PromotionItemSelector(PromotionMatchMode.INCLUDED_SKU_OR_CATEGORY, includedSkuIds = setOf(sku)),
                channels = setOf(Code.exact("counter")),
                window = PromotionWindow(PromotionTimeMode.UTC_HALF_OPEN_WINDOW, t0, t2),
                thresholdBasis = PromotionThresholdBasis.ORIGINAL_COHORT_MARGINAL_GROSS,
            ),
            benefit = PromotionBenefit.ScopedDiscount(
                DiscountValue.Percentage(PercentageRate.parse("5")),
                PromotionDiscountInterpretation.ONCE_PER_MATCHED_SCOPE,
            ),
            limits = DiscountLimits(Money(Currency.EGP, 10_000), PercentageRate.parse("20")),
            maximumApplicationsPerBasket = 1,
            redemptionScope = PromotionRedemptionScope.BASKET_ONLY,
        )

        // > 256 includedSkuIds rejected with RESOURCE_LIMIT
        val tooManySkus = baseRule.copy(
            eligibility = baseRule.eligibility.copy(
                items = PromotionItemSelector(
                    PromotionMatchMode.INCLUDED_SKU_OR_CATEGORY,
                    includedSkuIds = (1..257).map { id(1000 + it) }.toSet(),
                ),
            ),
        )
        assertEquals(
            PromotionFailure.RESOURCE_LIMIT,
            kotlin.test.assertFailsWith<PromotionRejectedException> {
                validatePromotionCampaign(listOf(group), listOf(tooManySkus), Currency.EGP)
            }.failure,
        )

        // > 64 channels rejected with RESOURCE_LIMIT
        val tooManyChannels = baseRule.copy(
            eligibility = baseRule.eligibility.copy(
                channels = (1..65).map { Code.exact("ch-$it") }.toSet(),
            ),
        )
        assertEquals(
            PromotionFailure.RESOURCE_LIMIT,
            kotlin.test.assertFailsWith<PromotionRejectedException> {
                validatePromotionCampaign(listOf(group), listOf(tooManyChannels), Currency.EGP)
            }.failure,
        )

        // > 16 compatibleGroupIds rejected with RESOURCE_LIMIT
        val tooManyCompat = group.copy(compatibleGroupIds = (1..17).map { id(2000 + it) }.toSet())
        assertEquals(
            PromotionFailure.RESOURCE_LIMIT,
            kotlin.test.assertFailsWith<PromotionRejectedException> {
                validatePromotionCampaign(listOf(tooManyCompat), emptyList(), Currency.EGP)
            }.failure,
        )

        // Warmup returns identical canonical output on repeated calls
        assertEquals(warmPricingCheckoutCodecs(), warmPricingCheckoutCodecs())
    }
}
