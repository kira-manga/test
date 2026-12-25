package com.ukkera.pos.pricing

import com.ukkera.pos.types.CanonicalSha256
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant

/**
 * Promotion and branch price override administration (#154 / #23).
 *
 * Connects validated promotion campaigns ([PromotionValidator] / [PromotionSelector]) with
 * company-bounded branch price override administration:
 * - Enforces company price policy bounds (`allowBranchOverrides`, min/max percentage/amount deviation,
 *   immutable tax inclusion & tax category) on every branch price override change.
 * - Stages, activates, suspends, and retires promotion rules and groups strictly through
 *   [PromotionValidator.validate] (mutual compatibility, ITEM-before-BILL stage order, bounded rule
 *   counts, explicit disclosure pinning).
 * - Binds every administrative change to an idempotent `operationId` + canonical `planDigest` so
 *   retries never create duplicate promotions or silently drift policy bounds.
 */
public data class BranchPriceOverridePolicyBounds(
    public val scope: DomainId,
    public val skuId: DomainId,
    public val companyRuleId: DomainId,
    public val companyBaseUnitPrice: UnitPrice,
    public val companyTaxInclusion: TaxInclusion,
    public val companyTaxCategoryCode: String,
    public val overridesPermitted: Boolean,
    public val minimumAllowedUnitPrice: UnitPrice,
    public val maximumAllowedUnitPrice: UnitPrice,
)

public data class BranchPriceOverrideAdminRecord(
    public val overrideId: DomainId,
    public val revision: Revision,
    public val scope: DomainId,
    public val skuId: DomainId,
    public val companyRuleId: DomainId,
    public val overrideUnitPrice: UnitPrice?,
    public val effectiveFrom: UtcInstant,
    public val effectiveUntil: UtcInstant?,
    public val actorId: DomainId,
    public val reasonCode: String,
    public val recordedAt: UtcInstant,
)

public enum class PromotionAdminStatus {
    ACTIVE,
    SUSPENDED,
    RETIRED,
}

public data class ManagedPromotionRule(
    public val rule: PromotionRule,
    public val status: PromotionAdminStatus,
    public val updatedBy: DomainId,
    public val updatedAt: UtcInstant,
)

public data class PromotionAndOverrideAdminState(
    public val scope: DomainId,
    public val revision: Revision,
    public val groups: List<PromotionGroup>,
    public val rules: Map<DomainId, ManagedPromotionRule>,
    public val branchOverrides: Map<Pair<DomainId, DomainId>, BranchPriceOverrideAdminRecord>,
    public val committedOpDigests: Map<OperationId, String>,
) {
    public fun activePromotionRules(): List<PromotionRule> =
        rules.values.filter { it.status == PromotionAdminStatus.ACTIVE }.map { it.rule }.sortedBy { it.ruleId.value }

    public fun effectiveUnitPrice(
        skuId: DomainId,
        companyRuleId: DomainId,
        base: UnitPrice,
        at: UtcInstant,
        overridesPermitted: Boolean = true,
    ): UnitPrice {
        if (!overridesPermitted) return base
        val active = branchOverrides[skuId to companyRuleId] ?: return base
        val price = active.overrideUnitPrice ?: return base
        val inWindow = at >= active.effectiveFrom && (active.effectiveUntil == null || at < active.effectiveUntil)
        return if (inWindow) price else base
    }

    public fun effectiveUnitPrice(bounds: BranchPriceOverridePolicyBounds, at: UtcInstant): UnitPrice =
        effectiveUnitPrice(
            skuId = bounds.skuId,
            companyRuleId = bounds.companyRuleId,
            base = bounds.companyBaseUnitPrice,
            at = at,
            overridesPermitted = bounds.overridesPermitted,
        )

    public companion object {
        public fun empty(scope: DomainId): PromotionAndOverrideAdminState =
            PromotionAndOverrideAdminState(scope, Revision(0), emptyList(), emptyMap(), emptyMap(), emptyMap())
    }
}

public enum class PromotionOverrideAdminFailure {
    WRONG_SCOPE,
    BRANCH_OVERRIDES_DISABLED_BY_COMPANY,
    OVERRIDE_PRICE_OUT_OF_COMPANY_BOUNDS,
    INVALID_EFFECTIVE_WINDOW,
    STALE_REVISION,
    PROMOTION_VALIDATION_FAILED,
    RULE_NOT_FOUND,
    RETIRED_RULE_CANNOT_REACTIVATE,
    CONFLICTING_RETRY_DIGEST,
}

public sealed interface PromotionOverrideAdminResult {
    public data class Updated(
        public val state: PromotionAndOverrideAdminState,
        public val idempotentReplay: Boolean,
    ) : PromotionOverrideAdminResult

    public data class Rejected(
        public val reason: PromotionOverrideAdminFailure,
        public val detail: String,
    ) : PromotionOverrideAdminResult
}

public object PromotionAndBranchOverrideAdmin {
    /**
     * Sets or clears (resets to company base) a branch price override within company-authorized bounds.
     * Tax inclusion and tax category remain immutably governed by the company policy.
     */
    public fun setBranchPriceOverride(
        state: PromotionAndOverrideAdminState,
        operationId: OperationId,
        expectedRevision: Revision,
        bounds: BranchPriceOverridePolicyBounds,
        overrideId: DomainId,
        newUnitPrice: UnitPrice?,
        effectiveFrom: UtcInstant,
        effectiveUntil: UtcInstant?,
        actorId: DomainId,
        reasonCode: String,
        at: UtcInstant,
    ): PromotionOverrideAdminResult {
        if (bounds.scope != state.scope) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.WRONG_SCOPE, "Override scope does not match branch admin scope")
        }
        val digest = overrideDigest(
            overrideId = overrideId,
            skuId = bounds.skuId,
            companyRuleId = bounds.companyRuleId,
            newUnitPrice = newUnitPrice,
            effectiveFrom = effectiveFrom,
            effectiveUntil = effectiveUntil,
            reasonCode = reasonCode,
        )
        val existingDigest = state.committedOpDigests[operationId]
        if (existingDigest != null) {
            return if (existingDigest == digest) PromotionOverrideAdminResult.Updated(state, idempotentReplay = true)
            else PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.CONFLICTING_RETRY_DIGEST, "Override operation already committed with different payload")
        }
        if (state.revision != expectedRevision) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.STALE_REVISION, "Expected admin revision ${expectedRevision.value}, actual ${state.revision.value}")
        }
        if (newUnitPrice != null && !bounds.overridesPermitted) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.BRANCH_OVERRIDES_DISABLED_BY_COMPANY, "Company policy prohibits branch price overrides for SKU ${bounds.skuId}")
        }
        if (effectiveUntil != null && effectiveUntil <= effectiveFrom) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.INVALID_EFFECTIVE_WINDOW, "effectiveUntil must be strictly after effectiveFrom")
        }
        if (newUnitPrice != null) {
            if (newUnitPrice.currency != Currency.EGP || newUnitPrice.amount < ExactDecimal.parse("0") ||
                newUnitPrice.amount < bounds.minimumAllowedUnitPrice.amount || newUnitPrice.amount > bounds.maximumAllowedUnitPrice.amount) {
                return PromotionOverrideAdminResult.Rejected(
                    PromotionOverrideAdminFailure.OVERRIDE_PRICE_OUT_OF_COMPANY_BOUNDS,
                    "Override unit price ${newUnitPrice.amount.canonicalString()} outside company bounds [${bounds.minimumAllowedUnitPrice.amount.canonicalString()}, ${bounds.maximumAllowedUnitPrice.amount.canonicalString()}]",
                )
            }
        }
        val key = bounds.skuId to bounds.companyRuleId
        val nextOverrideRev = Revision((state.branchOverrides[key]?.revision?.value ?: 0L) + 1L)
        val record = BranchPriceOverrideAdminRecord(
            overrideId = overrideId,
            revision = nextOverrideRev,
            scope = state.scope,
            skuId = bounds.skuId,
            companyRuleId = bounds.companyRuleId,
            overrideUnitPrice = newUnitPrice,
            effectiveFrom = effectiveFrom,
            effectiveUntil = effectiveUntil,
            actorId = actorId,
            reasonCode = reasonCode,
            recordedAt = at,
        )
        return PromotionOverrideAdminResult.Updated(
            state.copy(
                revision = state.revision.next(),
                branchOverrides = state.branchOverrides + (key to record),
                committedOpDigests = state.committedOpDigests + (operationId to digest),
            ),
            idempotentReplay = false,
        )
    }

    /**
     * Installs or updates a validated set of promotion groups & active rule, rejecting any campaign
     * violating [PromotionValidator] (incompatible group ordering, non-mutual stacking, invalid windows, etc.).
     */
    public fun upsertPromotionRule(
        state: PromotionAndOverrideAdminState,
        operationId: OperationId,
        expectedRevision: Revision,
        groups: List<PromotionGroup>,
        rule: PromotionRule,
        actorId: DomainId,
        at: UtcInstant,
    ): PromotionOverrideAdminResult {
        val digest = upsertRuleDigest(groups, rule)
        val existingDigest = state.committedOpDigests[operationId]
        if (existingDigest != null) {
            return if (existingDigest == digest) PromotionOverrideAdminResult.Updated(state, idempotentReplay = true)
            else PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.CONFLICTING_RETRY_DIGEST, "Promotion upsert operation already committed with different payload")
        }
        if (state.revision != expectedRevision) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.STALE_REVISION, "Expected admin revision ${expectedRevision.value}, actual ${state.revision.value}")
        }
        val existing = state.rules[rule.ruleId]
        if (existing?.status == PromotionAdminStatus.RETIRED) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.RETIRED_RULE_CANNOT_REACTIVATE, "Retired promotion ${rule.ruleId} cannot be reactivated; create a new rule")
        }
        val candidateRules = state.rules + (rule.ruleId to ManagedPromotionRule(rule, PromotionAdminStatus.ACTIVE, actorId, at))
        val groupIds = groups.mapTo(hashSetOf()) { it.groupId }
        val orphanedSuspended = candidateRules.values.firstOrNull {
            it.status == PromotionAdminStatus.SUSPENDED && it.rule.groupId !in groupIds
        }
        if (orphanedSuspended != null) {
            return PromotionOverrideAdminResult.Rejected(
                PromotionOverrideAdminFailure.PROMOTION_VALIDATION_FAILED,
                "Cannot remove group ${orphanedSuspended.rule.groupId} still referenced by suspended promotion ${orphanedSuspended.rule.ruleId}",
            )
        }
        val activeRules = candidateRules.values.filter { it.status == PromotionAdminStatus.ACTIVE }.map { it.rule }.sortedBy { it.ruleId.value }
        try {
            validatePromotionCampaign(groups, activeRules, Currency.EGP)
        } catch (ex: Exception) {
            return PromotionOverrideAdminResult.Rejected(
                PromotionOverrideAdminFailure.PROMOTION_VALIDATION_FAILED,
                ex.message ?: "Promotion validation rejected campaign",
            )
        }
        return PromotionOverrideAdminResult.Updated(
            state.copy(
                revision = state.revision.next(),
                groups = groups.toList(),
                rules = candidateRules,
                committedOpDigests = state.committedOpDigests + (operationId to digest),
            ),
            idempotentReplay = false,
        )
    }

    /** Suspends or permanently retires a promotion rule. */
    public fun transitionPromotionStatus(
        state: PromotionAndOverrideAdminState,
        operationId: OperationId,
        expectedRevision: Revision,
        ruleId: DomainId,
        targetStatus: PromotionAdminStatus,
        actorId: DomainId,
        at: UtcInstant,
    ): PromotionOverrideAdminResult {
        val digest = pricingSha256Hex("promo.status|${ruleId.value}|${targetStatus.name}")
        val existingDigest = state.committedOpDigests[operationId]
        if (existingDigest != null) {
            return if (existingDigest == digest) PromotionOverrideAdminResult.Updated(state, idempotentReplay = true)
            else PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.CONFLICTING_RETRY_DIGEST, "Status transition operation already committed with different payload")
        }
        if (state.revision != expectedRevision) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.STALE_REVISION, "Stale admin revision")
        }
        val current = state.rules[ruleId]
            ?: return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.RULE_NOT_FOUND, "Promotion rule $ruleId not found")
        if (current.status == PromotionAdminStatus.RETIRED && targetStatus != PromotionAdminStatus.RETIRED) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.RETIRED_RULE_CANNOT_REACTIVATE, "Retired promotion rule $ruleId cannot leave RETIRED")
        }
        val updated = current.copy(status = targetStatus, updatedBy = actorId, updatedAt = at)
        val nextRules = state.rules + (ruleId to updated)
        if (targetStatus == PromotionAdminStatus.ACTIVE) {
            val activeRules = nextRules.values.filter { it.status == PromotionAdminStatus.ACTIVE }
                .map { it.rule }
                .sortedBy { it.ruleId.value }
            try {
                validatePromotionCampaign(state.groups, activeRules, Currency.EGP)
            } catch (ex: Exception) {
                return PromotionOverrideAdminResult.Rejected(
                    PromotionOverrideAdminFailure.PROMOTION_VALIDATION_FAILED,
                    ex.message ?: "Promotion campaign validation failed on reactivation",
                )
            }
        }
        return PromotionOverrideAdminResult.Updated(
            state.copy(
                revision = state.revision.next(),
                rules = nextRules,
                committedOpDigests = state.committedOpDigests + (operationId to digest),
            ),
            idempotentReplay = false,
        )
    }

    private fun StringBuilder.field(value: String) {
        append(value.length).append(':').append(value).append('\n')
    }

    private fun StringBuilder.appendDiscountValue(value: DiscountValue) {
        when (value) {
            is DiscountValue.FixedPayable -> {
                field("FIXED")
                field(value.amount.currency.name)
                field(value.amount.minor.toString())
            }
            is DiscountValue.Percentage -> {
                field("PCT")
                field(value.rate.percent.canonicalString())
            }
        }
    }

    private fun StringBuilder.appendDisclosure(d: PromotionDisclosure) {
        field(d.termsId.value)
        field(d.revision.value.toString())
        field(d.receiptText.original)
    }

    private fun overrideDigest(
        overrideId: DomainId,
        skuId: DomainId,
        companyRuleId: DomainId,
        newUnitPrice: UnitPrice?,
        effectiveFrom: UtcInstant,
        effectiveUntil: UtcInstant?,
        reasonCode: String,
    ): String {
        val canonical = buildString {
            field("override.v2")
            field(overrideId.value)
            field(skuId.value)
            field(companyRuleId.value)
            field(newUnitPrice?.currency?.name ?: "RESET")
            field(newUnitPrice?.amount?.canonicalString() ?: "RESET")
            field(effectiveFrom.canonicalString())
            field(effectiveUntil?.canonicalString() ?: "")
            field(reasonCode)
        }
        return pricingSha256Hex(canonical)
    }

    private fun upsertRuleDigest(groups: List<PromotionGroup>, rule: PromotionRule): String {
        val canonical = buildString {
            field("promo.upsert.v2")
            field(groups.size.toString())
            for (g in groups) {
                field(g.groupId.value)
                field(g.stage.name)
                field(g.permitsFollowingManualDiscount.toString())
                val compat = g.compatibleGroupIds.map { it.value }.sorted()
                field(compat.size.toString())
                compat.forEach { field(it) }
            }
            field(rule.ruleId.value)
            field(rule.revision.value.toString())
            field(rule.groupId.value)
            field(rule.priority.toString())
            field(rule.maximumApplicationsPerBasket.toString())
            field(rule.redemptionScope.name)
            field(rule.limits.maximumPayableReduction.currency.name)
            field(rule.limits.maximumPayableReduction.minor.toString())
            field(rule.limits.maximumPercentage.percent.canonicalString())
            val el = rule.eligibility
            field(el.items.mode.name)
            val incSkus = el.items.includedSkuIds.map { it.value }.sorted()
            field(incSkus.size.toString()); incSkus.forEach { field(it) }
            val incCats = el.items.includedCategoryIds.map { it.value }.sorted()
            field(incCats.size.toString()); incCats.forEach { field(it) }
            val excSkus = el.items.excludedSkuIds.map { it.value }.sorted()
            field(excSkus.size.toString()); excSkus.forEach { field(it) }
            val channels = el.channels.map { it.original }.sorted()
            field(channels.size.toString()); channels.forEach { field(it) }
            field(el.window.mode.name)
            field(el.window.fromInclusive?.canonicalString() ?: "")
            field(el.window.untilExclusive?.canonicalString() ?: "")
            field(el.thresholdBasis.name)
            field(el.requiredCode?.original ?: "")
            field(el.minimumQuantity?.let { "${it.unitId.value}:${it.scaled}:${it.scale}" } ?: "")
            field(el.minimumSpend?.let { "${it.currency.name}:${it.minor}" } ?: "")
            when (val b = rule.benefit) {
                is PromotionBenefit.ScopedDiscount -> {
                    field("SCOPED")
                    appendDiscountValue(b.value)
                    field(b.interpretation.name)
                }
                is PromotionBenefit.QuantityTiers -> {
                    field("TIERS")
                    field(b.strategy.name)
                    field(b.tiers.size.toString())
                    for (t in b.tiers) {
                        field("${t.minimumQuantity.unitId.value}:${t.minimumQuantity.scaled}:${t.minimumQuantity.scale}")
                        appendDiscountValue(t.value)
                    }
                }
                is PromotionBenefit.FixedPriceBundle -> {
                    field("BUNDLE")
                    field(b.payable.currency.name)
                    field(b.payable.minor.toString())
                    field(b.targetBasis.name)
                    field(b.returnAllocation.name)
                    appendDisclosure(b.disclosure)
                    field(b.requirements.size.toString())
                    for (req in b.requirements) {
                        field("${req.skuId.value}:${req.unitId.value}:${req.units}")
                    }
                }
                is PromotionBenefit.BuyXGetY -> {
                    field("BXGY")
                    field(b.skuId.value)
                    field(b.unitId.value)
                    field(b.buyUnits.toString())
                    field(b.rewardUnits.toString())
                    field(b.strategy.name)
                    field(b.targetBasis.name)
                    field(b.returnAllocation.name)
                    appendDisclosure(b.disclosure)
                }
            }
        }
        return pricingSha256Hex(canonical)
    }
}

private fun pricingSha256Hex(text: String): String = CanonicalSha256.digestHex(text)
