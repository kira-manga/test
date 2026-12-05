package com.ukkera.pos.pricing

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

    public fun effectiveUnitPrice(skuId: DomainId, companyRuleId: DomainId, base: UnitPrice, at: UtcInstant): UnitPrice {
        val active = branchOverrides[skuId to companyRuleId] ?: return base
        val price = active.overrideUnitPrice ?: return base
        val inWindow = at >= active.effectiveFrom && (active.effectiveUntil == null || at < active.effectiveUntil)
        return if (inWindow) price else base
    }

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
        val digest = pricingSha256Hex("override|${bounds.skuId.value}|${bounds.companyRuleId.value}|${newUnitPrice?.amount?.canonicalString() ?: "RESET"}|${effectiveFrom.canonicalString()}|${effectiveUntil?.canonicalString() ?: ""}|$reasonCode")
        val existingDigest = state.committedOpDigests[operationId]
        if (existingDigest != null) {
            return if (existingDigest == digest) PromotionOverrideAdminResult.Updated(state, idempotentReplay = true)
            else PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.CONFLICTING_RETRY_DIGEST, "Override operation already committed with different payload")
        }
        if (state.revision != expectedRevision) {
            return PromotionOverrideAdminResult.Rejected(PromotionOverrideAdminFailure.STALE_REVISION, "Expected admin revision ${expectedRevision.value}, actual ${state.revision.value}")
        }
        if (!bounds.overridesPermitted) {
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
        val digest = pricingSha256Hex("promo.upsert|${rule.ruleId.value}|${rule.revision.value}|${rule.groupId.value}|${rule.priority}|${groups.size}")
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
        return PromotionOverrideAdminResult.Updated(
            state.copy(
                revision = state.revision.next(),
                rules = state.rules + (ruleId to updated),
                committedOpDigests = state.committedOpDigests + (operationId to digest),
            ),
            idempotentReplay = false,
        )
    }
}

private fun pricingSha256Hex(text: String): String {
    val input = text.encodeToByteArray()
    val k = intArrayOf(
        0x428a2f98, 0x71374491, -0x4a3f0431, -0x164a245b, 0x3956c25b, 0x59f111f1, -0x6dc07d5c, -0x54e3a12b,
        -0x27f85568, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, -0x7f214e02, -0x6423f959, -0x3e640e8c,
        -0x1b64963f, -0x1041b87a, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        -0x67c1aeae, -0x57ce3993, -0x4ffcd838, -0x40a68039, -0x391ff40d, -0x2a586eb9, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, -0x7e3d36d2, -0x6d8dd37b,
        -0x5d40175f, -0x57e599b5, -0x3db47490, -0x3893ae5d, -0x2e6d17e7, -0x2966f9dc, -0x0bf1ca7b, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, -0x7b3787ec, -0x7338fdf8, -0x6f410006, -0x5baf9315, -0x41065c09, -0x398e870e,
    )
    var h0 = 0x6a09e667; var h1 = -0x4498517b; var h2 = 0x3c6ef372; var h3 = -0x5ab00ac6
    var h4 = 0x510e527f; var h5 = -0x64fa9774; var h6 = 0x1f83d9ab; var h7 = 0x5be0cd19
    val bitLen = input.size.toLong() * 8L
    val padLen = ((56 - (input.size + 1) % 64) + 64) % 64
    val msg = ByteArray(input.size + 1 + padLen + 8)
    input.copyInto(msg)
    msg[input.size] = 0x80.toByte()
    for (i in 0 until 8) msg[msg.size - 8 + i] = ((bitLen ushr ((7 - i) * 8)) and 0xffL).toByte()
    val w = IntArray(64)
    var off = 0
    while (off < msg.size) {
        for (i in 0 until 16) {
            val j = off + i * 4
            w[i] = ((msg[j].toInt() and 0xff) shl 24) or ((msg[j + 1].toInt() and 0xff) shl 16) or
                ((msg[j + 2].toInt() and 0xff) shl 8) or (msg[j + 3].toInt() and 0xff)
        }
        for (i in 16 until 64) {
            val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
            val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = h0; var b = h1; var c = h2; var d = h3; var e = h4; var f = h5; var g = h6; var h = h7
        for (i in 0 until 64) {
            val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
            val ch = (e and f) xor (e.inv() and g)
            val t1 = h + s1 + ch + k[i] + w[i]
            val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
            val maj = (a and b) xor (a and c) xor (b and c)
            val t2 = s0 + maj
            h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
        }
        h0 += a; h1 += b; h2 += c; h3 += d; h4 += e; h5 += f; h6 += g; h7 += h
        off += 64
    }
    val hex = "0123456789abcdef"
    val out = CharArray(64)
    val hs = intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)
    for (i in 0 until 8) {
        val v = hs[i]
        for (n in 0 until 8) out[i * 8 + n] = hex[(v ushr ((7 - n) * 4)) and 0xf]
    }
    return out.concatToString()
}
