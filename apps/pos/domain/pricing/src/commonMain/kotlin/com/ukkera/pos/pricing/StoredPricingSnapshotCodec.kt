package com.ukkera.pos.pricing

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactRational
import com.ukkera.pos.types.JsonEnvelopeBounds
import com.ukkera.pos.types.JsonEnvelopeViolation
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Canonical local-storage envelope, not a wire capability, signature or durable commit. */
public object StoredPricingSnapshotCodec {
    public const val SCHEMA_VERSION: Int = 1
    public const val MAX_JSON_CHARACTERS: Int = 8 * 1_024 * 1_024
    public const val MAX_ENCODED_BYTES: Int = 8 * 1_024 * 1_024
    public const val MAX_STORED_RECORDS: Int = 16_384
    private val json = Json { encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = false }

    public fun encode(snapshot: PricingSnapshot): String {
        checkStorageBudget(snapshot)
        validateStoredPricingSnapshot(snapshot)
        val encoded = json.encodeToString(StoredSnapshot.from(snapshot))
        require(encoded.length <= MAX_JSON_CHARACTERS) { "Stored pricing snapshot exceeds envelope bound" }
        require(encoded.encodeToByteArray().size <= MAX_ENCODED_BYTES) { "Stored pricing UTF-8 envelope exceeds bound" }
        return encoded
    }

    /** Canonical structural equality of two pricing snapshots without allocating JSON text. */
    public fun sameSnapshot(left: PricingSnapshot, right: PricingSnapshot): Boolean =
        left === right || StoredSnapshot.from(left) == StoredSnapshot.from(right)

    /** Validates stored historical amounts; never calls calculate or a current catalog. */
    public fun decode(encoded: String): PricingSnapshot {
        checkJsonEnvelope(encoded)
        val wire = json.decodeFromString<StoredSnapshot>(encoded)
        require(wire.schemaVersion == SCHEMA_VERSION) { "Unsupported stored pricing schema; explicit migration required" }
        require(json.encodeToString(wire) == encoded) { "Stored pricing JSON must be canonical; ambiguous/duplicate fields reject" }
        val snapshot = wire.snapshot()
        checkStorageBudget(snapshot)
        validateStoredPricingSnapshot(snapshot)
        return snapshot
    }

    /**
     * Deterministically partitions an unadjusted food batch snapshot by portion IDs without
     * repricing or touching any catalog. Returns null if exact minor-unit conservation does not hold.
     */
    public fun splitByPortions(
        snapshot: PricingSnapshot,
        movedPortionIds: Set<DomainId>,
        movedSnapshotId: DomainId,
    ): Pair<PricingSnapshot, PricingSnapshot>? {
        if (snapshot.charges.isNotEmpty() || snapshot.discounts.isNotEmpty()) return null
        val knownPortionIds = snapshot.lines.mapTo(HashSet(snapshot.lines.size * 2)) { it.portionId }
        if (movedPortionIds.isEmpty() || !knownPortionIds.containsAll(movedPortionIds)) return null
        val keptLines = snapshot.lines.filterNot { it.portionId in movedPortionIds }
        val movedLines = snapshot.lines.filter { it.portionId in movedPortionIds }
        if (keptLines.isEmpty() || movedLines.isEmpty()) return null
        val currency = snapshot.currency
        fun buildHalf(id: DomainId, revision: Revision, subsetLines: List<PricedLineSnapshot>): PricingSnapshot {
            val portionSet = subsetLines.map { it.portionId }.toSet()
            val subsetComponents = snapshot.components.filter { it.portionId in portionSet }
            val exacts = subsetComponents.associate { it.key to it.exactBeforeDiscounts }
            val floors = exacts.mapValues { Money(currency, it.value.floorScaled(currency.fractionDigits)) }
            val exactTotal = exacts.values.sumExact()
            val targetMoney = exactTotal.toMoney(currency)
            val floorTotal = floors.values.sumMoney(currency)
            val extra = (targetMoney - floorTotal).minor
            require(extra in 0L..exacts.size.toLong())
            val winners = exacts.keys.sortedWith(
                compareByDescending<String> { exacts.getValue(it) - floors.getValue(it).toFraction() }.thenBy { it },
            ).take(extra.toInt()).toSet()
            val postedByKey = exacts.keys.associateWith { key ->
                floors.getValue(key) + Money(currency, if (key in winners) 1L else 0L)
            }
            val nextComponents = subsetComponents.map { c ->
                val p = postedByKey.getValue(c.key)
                c.copy(postedBeforeDiscounts = p, posted = p)
            }
            val linePayables = nextComponents.groupBy { requireNotNull(it.portionId) }
                .mapValues { (_, list) -> list.fold(Money(currency, 0L)) { acc, c -> acc + c.posted } }
            val nextLines = subsetLines.map { line ->
                line.copy(payable = linePayables.getValue(line.portionId))
            }
            return PricingSnapshot(
                snapshotId = id,
                revision = revision,
                currency = currency,
                profile = snapshot.profile,
                taxPostingPolicy = snapshot.taxPostingPolicy,
                promotionResolution = snapshot.promotionResolution,
                discountLimits = snapshot.discountLimits,
                beforeDiscountPayable = targetMoney,
                payable = targetMoney,
                exactBeforeDiscountPayable = exactTotal,
                exactPayable = exactTotal,
                lines = nextLines,
                charges = emptyList(),
                components = nextComponents,
                discounts = emptyList(),
            ).also(::validateStoredPricingSnapshot)
        }
        val kept = buildHalf(snapshot.snapshotId, snapshot.revision, keptLines)
        val moved = buildHalf(movedSnapshotId, Revision(0), movedLines)
        if (kept.exactPayable + moved.exactPayable != snapshot.exactPayable ||
            kept.payable + moved.payable != snapshot.payable ||
            kept.beforeDiscountPayable + moved.beforeDiscountPayable != snapshot.beforeDiscountPayable
        ) {
            return null
        }
        return kept to moved
    }

    /**
     * Re-anchors commercial [lineId] values on existing priced portions without repricing,
     * altering any component money, or touching any catalog. Preserves exact commercial totals.
     */
    public fun reanchorCommercialLines(
        snapshot: PricingSnapshot,
        lineIdByPortion: Map<DomainId, DomainId>,
    ): PricingSnapshot {
        val portionIds = snapshot.lines.map { it.portionId }.toSet()
        require(lineIdByPortion.keys == portionIds) { "Re-anchoring must cover every portion in the batch" }
        val nextLines = snapshot.lines.map { line ->
            line.copy(lineId = lineIdByPortion.getValue(line.portionId))
        }
        val nextComponents = snapshot.components.map { component ->
            component.portionId?.let { pid ->
                component.copy(lineId = lineIdByPortion.getValue(pid))
            } ?: component
        }
        return PricingSnapshot(
            snapshotId = snapshot.snapshotId,
            revision = snapshot.revision,
            currency = snapshot.currency,
            profile = snapshot.profile,
            taxPostingPolicy = snapshot.taxPostingPolicy,
            promotionResolution = snapshot.promotionResolution,
            discountLimits = snapshot.discountLimits,
            beforeDiscountPayable = snapshot.beforeDiscountPayable,
            payable = snapshot.payable,
            exactBeforeDiscountPayable = snapshot.exactBeforeDiscountPayable,
            exactPayable = snapshot.exactPayable,
            lines = nextLines,
            charges = snapshot.charges,
            components = nextComponents,
            discounts = snapshot.discounts,
        ).also(::validateStoredPricingSnapshot)
    }

    private fun checkJsonEnvelope(encoded: String) {
        val violation = JsonEnvelopeBounds.check(
            encoded = encoded,
            maxUtf8Bytes = MAX_ENCODED_BYTES,
            maxDepth = 24,
            maxArrayElements = PricingProfiles.MAX_COMPONENTS,
            maxCharacters = MAX_JSON_CHARACTERS,
        ) ?: return
        val message = when (violation) {
            JsonEnvelopeViolation.TOO_MANY_CHARACTERS -> "Stored pricing snapshot exceeds envelope bound"
            JsonEnvelopeViolation.TOO_MANY_UTF8_BYTES -> "Stored pricing UTF-8 envelope exceeds bound"
            JsonEnvelopeViolation.MALFORMED_UTF16 -> "Invalid UTF-16 sequence in stored pricing JSON"
            JsonEnvelopeViolation.MAX_DEPTH_EXCEEDED -> "Stored pricing JSON nesting exceeds bound"
            JsonEnvelopeViolation.MAX_CONTAINERS_EXCEEDED -> "Stored pricing JSON container count exceeds bound"
            JsonEnvelopeViolation.MAX_ARRAY_ELEMENTS_EXCEEDED -> "Stored pricing array exceeds bound"
            JsonEnvelopeViolation.INVALID_NESTING -> "Invalid JSON nesting"
            JsonEnvelopeViolation.INCOMPLETE_JSON -> "Incomplete stored pricing JSON"
        }
        throw IllegalArgumentException(message)
    }

    /** Conservative pre-encode character budget prevents a giant intermediate JSON allocation. */
    private fun checkStorageBudget(snapshot: PricingSnapshot) {
        val records = snapshot.lines.size.toLong() + snapshot.charges.size + snapshot.components.size +
            snapshot.discounts.sumOf { it.allocations.size.toLong() + it.eligiblePortions.size + 1 }
        require(records <= MAX_STORED_RECORDS) { "Stored pricing record count exceeds bound" }
        var characters = 4_096L
        fun add(overhead: Int, vararg rationals: ExactRational) {
            characters += overhead + rationals.sumOf { it.canonicalString().length }
            require(characters <= MAX_JSON_CHARACTERS) { "Stored pricing conservative character budget exceeded" }
        }
        add(0, snapshot.exactBeforeDiscountPayable, snapshot.exactPayable)
        snapshot.lines.forEach { add(4_096, it.exactOriginalItemNet, it.exactItemNet) }
        snapshot.charges.forEach { add(2_048 + 40 * it.eligiblePortionIds.size) }
        snapshot.components.forEach { add(2_048, it.exactBeforeDiscounts, it.exact) }
        snapshot.discounts.forEach { discount ->
            add(2_048 + 256 * discount.eligiblePortions.size, discount.exactEligiblePayable,
                discount.exactAvailablePayableReduction, discount.exactPayableReduction)
            discount.allocations.forEach { add(1_024, it.exactBefore, it.exactAfter, it.exactReduction, it.roundingDifference) }
        }
    }
}

@Serializable
private data class StoredSnapshot(
    val schemaVersion: Int,
    val snapshotId: DomainId,
    val revision: Revision,
    val currency: Currency,
    val profile: String,
    val taxPostingPolicy: TaxPostingPolicy,
    val promotionResolution: PromotionResolution,
    val discountLimits: DiscountLimits,
    val beforeDiscountPayable: Money,
    val payable: Money,
    val exactBeforeDiscountPayable: ExactRational,
    val exactPayable: ExactRational,
    val lines: List<PricedLineSnapshot>,
    val charges: List<StoredCharge>,
    val components: List<PostedPriceComponent>,
    val discounts: List<StoredDiscount>,
) {
    fun snapshot(): PricingSnapshot = PricingSnapshot(snapshotId, revision, currency, profile, taxPostingPolicy,
        promotionResolution, discountLimits, beforeDiscountPayable, payable, exactBeforeDiscountPayable,
        exactPayable, lines, charges.map { it.snapshot() }, components, discounts.map { it.snapshot() })

    companion object {
        fun from(snapshot: PricingSnapshot): StoredSnapshot = StoredSnapshot(StoredPricingSnapshotCodec.SCHEMA_VERSION,
            snapshot.snapshotId, snapshot.revision, snapshot.currency, snapshot.profile, snapshot.taxPostingPolicy,
            snapshot.promotionResolution, snapshot.discountLimits, snapshot.beforeDiscountPayable, snapshot.payable,
            snapshot.exactBeforeDiscountPayable, snapshot.exactPayable, snapshot.lines,
            snapshot.charges.map { StoredCharge.from(it) }, snapshot.components, snapshot.discounts.map { StoredDiscount.from(it) })
    }
}

@Serializable
private data class StoredCharge(
    val chargeId: DomainId,
    val revision: Revision,
    val kind: ChargeKind,
    val tax: TaxSnapshot,
    val refundTreatment: ChargeRefundTreatment,
    val fixedAmount: UnitPrice?,
    val inclusion: TaxInclusion,
    val percentage: PercentageRate?,
    val eligiblePortionIds: List<DomainId>,
) {
    fun snapshot(): ChargeRuleSnapshot = ChargeRuleSnapshot(chargeId, revision, kind, tax, refundTreatment,
        fixedAmount, inclusion, percentage, eligiblePortionIds)
    companion object {
        fun from(source: ChargeRuleSnapshot): StoredCharge = StoredCharge(source.chargeId, source.revision, source.kind,
            source.tax, source.refundTreatment, source.fixedAmount, source.inclusion, source.percentage, source.eligiblePortionIds)
    }
}

@Serializable
private data class StoredDiscount(
    val adjustmentId: DomainId,
    val ruleRevision: Revision,
    val stage: AdjustmentStage,
    val value: DiscountValue,
    val limits: DiscountLimits,
    val stacking: StackingPermission,
    val eligiblePortions: List<EligibleDiscountPortion>,
    val maximumPayableReduction: Money?,
    val capacityPayableReductionUpperBound: Money,
    val exactEligiblePayable: ExactRational,
    val exactAvailablePayableReduction: ExactRational,
    val exactPayableReduction: ExactRational,
    val advertisedPayableReduction: Money,
    val beforePayable: Money,
    val afterPayable: Money,
    val allocations: List<DiscountComponentAllocation>,
) {
    fun snapshot(): AppliedDiscountSnapshot = AppliedDiscountSnapshot(adjustmentId, ruleRevision, stage, value, limits,
        stacking, eligiblePortions, maximumPayableReduction, capacityPayableReductionUpperBound,
        exactEligiblePayable, exactAvailablePayableReduction, exactPayableReduction, advertisedPayableReduction,
        beforePayable, afterPayable, allocations)
    companion object {
        fun from(source: AppliedDiscountSnapshot): StoredDiscount = StoredDiscount(source.adjustmentId, source.ruleRevision,
            source.stage, source.value, source.limits, source.stacking, source.eligiblePortions,
            source.maximumPayableReduction, source.capacityPayableReductionUpperBound, source.exactEligiblePayable,
            source.exactAvailablePayableReduction, source.exactPayableReduction, source.advertisedPayableReduction,
            source.beforePayable, source.afterPayable, source.allocations)
    }
}
