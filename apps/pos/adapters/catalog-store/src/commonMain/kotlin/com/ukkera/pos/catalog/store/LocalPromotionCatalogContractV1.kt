package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.pricing.DiscountLimits
import com.ukkera.pos.pricing.DiscountValue
import com.ukkera.pos.pricing.PromotionBenefit
import com.ukkera.pos.pricing.PromotionBundleRequirement
import com.ukkera.pos.pricing.PromotionBuyGetStrategy
import com.ukkera.pos.pricing.PromotionCalculationGrants
import com.ukkera.pos.pricing.PromotionDisclosure
import com.ukkera.pos.pricing.PromotionDiscountInterpretation
import com.ukkera.pos.pricing.PromotionEligibility
import com.ukkera.pos.pricing.PromotionGroup
import com.ukkera.pos.pricing.PromotionGroupPair
import com.ukkera.pos.pricing.PromotionItemSelector
import com.ukkera.pos.pricing.PromotionMatchMode
import com.ukkera.pos.pricing.PromotionProfiles
import com.ukkera.pos.pricing.PromotionQuantityTier
import com.ukkera.pos.pricing.PromotionRedemptionScope
import com.ukkera.pos.pricing.PromotionReturnAllocation
import com.ukkera.pos.pricing.PromotionRule
import com.ukkera.pos.pricing.PromotionStage
import com.ukkera.pos.pricing.PromotionTargetBasis
import com.ukkera.pos.pricing.PromotionThresholdBasis
import com.ukkera.pos.pricing.PromotionTierStrategy
import com.ukkera.pos.pricing.PromotionTimeMode
import com.ukkera.pos.pricing.PromotionWindow
import com.ukkera.pos.pricing.validatePromotionCampaign
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException

/**
 * Signed company-to-branch promotion catalog activation profile (#870 Part 2).
 * Branch activation requires both a valid Ed25519 company publication signature targeting this
 * exact company/branch AND current branch-side [com.ukkera.pos.security.SecurityAction.CATALOG_ACTIVATE]
 * authorization.
 */
public object LocalPromotionCatalogProfileV1 {
    public val COMMAND: CommandKey = CommandKey("local.catalog.promotions", 1)
    public val QUERY: ReadKey = ReadKey("local.catalog.promotions", 1)
    public const val ACTIVE: String = "local.catalog.promotions.active"
    public const val PUBLICATION: String = "local.catalog.promotions.publication"
    public const val PUBLICATION_CLAIM: String = "local.catalog.promotions.publication"
    public const val CANONICAL_DOMAIN: String = "ukkera.company-promotion-catalog/v1\n"
    public const val ACTIVATED: String = "catalog.promotions.activated"
    public const val WRONG_COMPANY: String = "catalog.promotions.wrong_company"
    public const val WRONG_BRANCH: String = "catalog.promotions.wrong_branch"
    public const val SIGNATURE_INVALID: String = "catalog.promotions.signature_invalid"
    public const val STALE_REVISION: String = "catalog.promotions.stale_revision"
    public const val DUPLICATE_PUBLICATION: String = "catalog.promotions.duplicate_publication"
    public const val NON_MONOTONIC_REVISION: String = "catalog.promotions.non_monotonic_revision"
    public const val NOT_YET_EFFECTIVE: String = "catalog.promotions.not_yet_effective"
    public const val EXPIRED: String = "catalog.promotions.expired"
    public const val CAPACITY_REQUIRED: String = "catalog.promotions.capacity_required"
    public const val MAX_INPUT_BYTES: Int = 64 * 1024
    public const val MAX_QUERY_BYTES: Int = 1024
    public const val MAX_RECORD_BYTES: Int = 64 * 1024
    public fun key(kind: String, id: DomainId): AggregateKey = AggregateKey(kind, id)
    public fun schema(kind: String): String = "$kind/v1"
}

@Serializable
public data class LocalPromotionItemSelectorV1(
    public val mode: PromotionMatchMode,
    public val includedSkuIds: List<DomainId> = emptyList(),
    public val includedCategoryIds: List<DomainId> = emptyList(),
    public val excludedSkuIds: List<DomainId> = emptyList(),
) {
    init {
        require(includedSkuIds.size <= 256 && includedSkuIds.distinct().size == includedSkuIds.size)
        require(includedCategoryIds.size <= 256 && includedCategoryIds.distinct().size == includedCategoryIds.size)
        require(excludedSkuIds.size <= 256 && excludedSkuIds.distinct().size == excludedSkuIds.size)
    }

    public fun toDomain(): PromotionItemSelector = PromotionItemSelector(
        mode = mode,
        includedSkuIds = includedSkuIds.toSet(),
        includedCategoryIds = includedCategoryIds.toSet(),
        excludedSkuIds = excludedSkuIds.toSet(),
    )
}

@Serializable
public data class LocalPromotionWindowV1(
    public val mode: PromotionTimeMode = PromotionTimeMode.UTC_HALF_OPEN_WINDOW,
    public val fromInclusive: UtcInstant? = null,
    public val untilExclusive: UtcInstant? = null,
) {
    public fun toDomain(): PromotionWindow = PromotionWindow(mode, fromInclusive, untilExclusive)
}

@Serializable
public data class LocalPromotionEligibilityV1(
    public val items: LocalPromotionItemSelectorV1,
    public val channels: List<Code> = emptyList(),
    public val window: LocalPromotionWindowV1 = LocalPromotionWindowV1(),
    public val thresholdBasis: PromotionThresholdBasis = PromotionThresholdBasis.ORIGINAL_COHORT_MARGINAL_GROSS,
    public val requiredCode: Code? = null,
    public val minimumQuantity: Quantity? = null,
    public val minimumSpend: Money? = null,
) {
    init {
        require(channels.size <= 64 && channels.distinct().size == channels.size)
    }

    public fun toDomain(): PromotionEligibility = PromotionEligibility(
        items = items.toDomain(),
        channels = channels.toSet(),
        window = window.toDomain(),
        thresholdBasis = thresholdBasis,
        requiredCode = requiredCode,
        minimumQuantity = minimumQuantity,
        minimumSpend = minimumSpend,
    )
}

@Serializable
public data class LocalPromotionDisclosureV1(
    public val termsId: DomainId,
    public val revision: Revision,
    public val receiptText: Code,
) {
    public fun toDomain(): PromotionDisclosure = PromotionDisclosure(termsId, revision, receiptText)
}

@Serializable
public data class LocalPromotionBundleRequirementV1(
    public val skuId: DomainId,
    public val unitId: DomainId,
    public val units: Int,
) {
    public fun toDomain(): PromotionBundleRequirement = PromotionBundleRequirement(skuId, unitId, units)
}

@Serializable
public data class LocalPromotionQuantityTierV1(
    public val minimumQuantity: Quantity,
    public val value: DiscountValue,
) {
    public fun toDomain(): PromotionQuantityTier = PromotionQuantityTier(minimumQuantity, value)
}

@Serializable
public sealed interface LocalPromotionBenefitV1 {
    @Serializable @SerialName("SCOPED_DISCOUNT")
    public data class ScopedDiscount(
        public val value: DiscountValue,
        public val interpretation: PromotionDiscountInterpretation = PromotionDiscountInterpretation.ONCE_PER_MATCHED_SCOPE,
    ) : LocalPromotionBenefitV1

    @Serializable @SerialName("QUANTITY_TIERS")
    public data class QuantityTiers(
        public val tiers: List<LocalPromotionQuantityTierV1>,
        public val strategy: PromotionTierStrategy = PromotionTierStrategy.ALL_MATCHED_UNITS_HIGHEST_THRESHOLD,
    ) : LocalPromotionBenefitV1 {
        init { require(tiers.size <= PromotionProfiles.MAX_RULES) }
    }

    @Serializable @SerialName("FIXED_PRICE_BUNDLE")
    public data class FixedPriceBundle(
        public val requirements: List<LocalPromotionBundleRequirementV1>,
        public val payable: Money,
        public val targetBasis: PromotionTargetBasis = PromotionTargetBasis.POSTED_PORTION_GROSS_WITH_DEPENDENT_CHARGES,
        public val returnAllocation: PromotionReturnAllocation = PromotionReturnAllocation.ORIGINAL_PAID_VALUE_ACROSS_ALL_CONSUMED_PORTIONS,
        public val disclosure: LocalPromotionDisclosureV1,
    ) : LocalPromotionBenefitV1 {
        init { require(requirements.size <= PromotionProfiles.MAX_PORTIONS) }
    }

    @Serializable @SerialName("BUY_X_GET_Y")
    public data class BuyXGetY(
        public val skuId: DomainId,
        public val unitId: DomainId,
        public val buyUnits: Int,
        public val rewardUnits: Int,
        public val strategy: PromotionBuyGetStrategy = PromotionBuyGetStrategy.EQUAL_CURRENT_VALUE_SAME_SKU,
        public val targetBasis: PromotionTargetBasis = PromotionTargetBasis.POSTED_PORTION_GROSS_WITH_DEPENDENT_CHARGES,
        public val returnAllocation: PromotionReturnAllocation = PromotionReturnAllocation.ORIGINAL_PAID_VALUE_ACROSS_ALL_CONSUMED_PORTIONS,
        public val disclosure: LocalPromotionDisclosureV1,
    ) : LocalPromotionBenefitV1

    public fun toDomain(): PromotionBenefit = when (this) {
        is ScopedDiscount -> PromotionBenefit.ScopedDiscount(value, interpretation)
        is QuantityTiers -> PromotionBenefit.QuantityTiers(tiers.map { it.toDomain() }, strategy)
        is FixedPriceBundle -> PromotionBenefit.FixedPriceBundle(
            requirements.map { it.toDomain() }, payable, targetBasis, returnAllocation, disclosure.toDomain(),
        )
        is BuyXGetY -> PromotionBenefit.BuyXGetY(
            skuId, unitId, buyUnits, rewardUnits, strategy, targetBasis, returnAllocation, disclosure.toDomain(),
        )
    }
}

@Serializable
public data class LocalPromotionGroupV1(
    public val groupId: DomainId,
    public val stage: PromotionStage,
    public val compatibleGroupIds: List<DomainId> = emptyList(),
    public val permitsFollowingManualDiscount: Boolean = false,
) {
    init {
        require(compatibleGroupIds.size <= PromotionProfiles.MAX_RULES &&
            compatibleGroupIds.distinct().size == compatibleGroupIds.size)
    }

    public fun toDomain(): PromotionGroup = PromotionGroup(
        groupId = groupId,
        stage = stage,
        compatibleGroupIds = compatibleGroupIds.toSet(),
        permitsFollowingManualDiscount = permitsFollowingManualDiscount,
    )
}

@Serializable
public data class LocalPromotionRuleV1(
    public val ruleId: DomainId,
    public val revision: Revision,
    public val groupId: DomainId,
    public val priority: Int,
    public val eligibility: LocalPromotionEligibilityV1,
    public val benefit: LocalPromotionBenefitV1,
    public val limits: DiscountLimits,
    public val maximumApplicationsPerBasket: Int = 1,
    public val redemptionScope: PromotionRedemptionScope = PromotionRedemptionScope.BASKET_ONLY,
) {
    public fun toDomain(): PromotionRule = PromotionRule(
        ruleId = ruleId,
        revision = revision,
        groupId = groupId,
        priority = priority,
        eligibility = eligibility.toDomain(),
        benefit = benefit.toDomain(),
        limits = limits,
        maximumApplicationsPerBasket = maximumApplicationsPerBasket,
        redemptionScope = redemptionScope,
    )
}

@Serializable
public data class LocalPromotionGroupPairV1(
    public val first: DomainId,
    public val second: DomainId,
) {
    init { require(first.value < second.value) { "Stacking pair must contain distinct canonical ascending group IDs" } }
    public fun toDomain(): PromotionGroupPair = PromotionGroupPair(first, second)
}

/**
 * Signed company promotion campaign snapshot targeted at one specific branch.
 * Validated immediately against [validatePromotionCampaign] so malformed or unsupported
 * campaign configurations fail closed at decode/construction time.
 */
@Serializable
public data class LocalPromotionCatalogV1(
    public val company: CompanyScope,
    public val targetBranchId: DomainId,
    public val catalogId: DomainId,
    public val publicationId: DomainId,
    public val revision: Revision,
    public val currency: Currency = Currency.EGP,
    public val effectiveFrom: UtcInstant,
    public val effectiveUntil: UtcInstant? = null,
    public val groups: List<LocalPromotionGroupV1>,
    public val rules: List<LocalPromotionRuleV1>,
    public val automaticStackingPairs: List<LocalPromotionGroupPairV1> = emptyList(),
    public val manualStackingGroupIds: List<DomainId> = emptyList(),
) {
    init {
        require(effectiveUntil == null || effectiveUntil > effectiveFrom) {
            "Promotion catalog UTC window must be nonempty and increasing"
        }
        require(groups.size <= PromotionProfiles.MAX_RULES && rules.size <= PromotionProfiles.MAX_RULES) {
            "Promotion catalog exceeds bounded profile"
        }
        require(automaticStackingPairs.size <= PromotionProfiles.MAX_RULES * (PromotionProfiles.MAX_RULES - 1) / 2 &&
            automaticStackingPairs.distinct().size == automaticStackingPairs.size) {
            "Invalid automatic stacking pairs"
        }
        require(manualStackingGroupIds.size <= PromotionProfiles.MAX_RULES &&
            manualStackingGroupIds.distinct().size == manualStackingGroupIds.size) {
            "Invalid manual stacking group IDs"
        }
        val domainGroups = groups.map { it.toDomain() }
        val domainRules = rules.map { it.toDomain() }
        validatePromotionCampaign(domainGroups, domainRules, currency)
        val groupMap = domainGroups.associateBy { it.groupId }
        for (pair in automaticStackingPairs) {
            val domainPair = pair.toDomain()
            require(domainPair.first in groupMap && domainPair.second in groupMap &&
                domainPair.second in groupMap.getValue(domainPair.first).compatibleGroupIds) {
                "Automatic stacking pair cannot enlarge configured group compatibility"
            }
        }
        require(manualStackingGroupIds.all { it in groupMap && groupMap.getValue(it).permitsFollowingManualDiscount }) {
            "Manual stacking group IDs cannot enlarge configured manual stacking permission"
        }
    }

    public fun domainGroups(): List<PromotionGroup> = groups.map { it.toDomain() }
    public fun domainRules(): List<PromotionRule> = rules.map { it.toDomain() }
    public fun domainCalculationGrants(): PromotionCalculationGrants = PromotionCalculationGrants(
        automaticStackingPairs = automaticStackingPairs.map { it.toDomain() }.toSet(),
        manualStackingGroupIds = manualStackingGroupIds.toSet(),
    )
}

@Serializable
public data class LocalSignedPromotionCatalogV1(
    public val definition: LocalPromotionCatalogV1,
    public val signingKeyId: DomainId,
    /** Canonical lowercase hexadecimal, 64-byte Ed25519 signature. Never a private key. */
    public val signatureHex: String,
) {
    init { require(signatureHex.length == 128 && signatureHex.all { it in '0'..'9' || it in 'a'..'f' }) }
    override fun toString(): String = "LocalSignedPromotionCatalogV1([REDACTED])"
}

@Serializable
public sealed interface LocalPromotionCatalogRequestV1 {
    @Serializable @SerialName("ACTIVATE")
    public data class Activate(
        public val expectedActiveStorageRevision: Revision?,
        public val publication: LocalSignedPromotionCatalogV1,
    ) : LocalPromotionCatalogRequestV1
}

@Serializable
public sealed interface LocalPromotionCatalogQueryV1 {
    @Serializable @SerialName("ACTIVE")
    public data object Active : LocalPromotionCatalogQueryV1
    @Serializable @SerialName("PUBLICATION")
    public data class Publication(public val publicationId: DomainId) : LocalPromotionCatalogQueryV1
}

@Serializable
public data class LocalPromotionCatalogResultV1(
    public val code: String,
    public val catalogId: DomainId? = null,
    public val publicationId: DomainId? = null,
    public val activeStorageRevision: Revision? = null,
)

/** Public projection only; never exposes signature hex or signing key material. */
@Serializable
public data class LocalPromotionCatalogViewV1(
    public val catalogId: DomainId,
    public val publicationId: DomainId,
    public val revision: Revision,
    public val activeStorageRevision: Revision,
    public val currency: Currency,
    public val effectiveFrom: UtcInstant,
    public val effectiveUntil: UtcInstant?,
    public val groups: List<LocalPromotionGroupV1>,
    public val rules: List<LocalPromotionRuleV1>,
    public val automaticStackingPairs: List<LocalPromotionGroupPairV1>,
    public val manualStackingGroupIds: List<DomainId>,
    public val activatedBy: DomainId,
    public val activatedAt: UtcInstant,
    public val effectiveNow: Boolean,
)

@Serializable
public data class LocalPromotionCatalogReadReplyV1(
    public val status: String,
    public val catalog: LocalPromotionCatalogViewV1? = null,
)

public object LocalPromotionCatalogCodecV1 {
    public fun encode(request: LocalPromotionCatalogRequestV1): StoredBytes =
        promotionCatalogEncode(request, LocalPromotionCatalogRequestV1.serializer(), LocalPromotionCatalogProfileV1.MAX_INPUT_BYTES)

    public fun decode(bytes: StoredBytes): LocalPromotionCatalogRequestV1 =
        promotionCatalogDecode(bytes, LocalPromotionCatalogRequestV1.serializer(), LocalPromotionCatalogProfileV1.MAX_INPUT_BYTES)

    public fun normalize(bytes: StoredBytes): StoredBytes = encode(decode(bytes))

    public fun query(request: LocalPromotionCatalogQueryV1): StoredBytes =
        promotionCatalogEncode(request, LocalPromotionCatalogQueryV1.serializer(), LocalPromotionCatalogProfileV1.MAX_QUERY_BYTES)

    public fun decodeQuery(bytes: StoredBytes): LocalPromotionCatalogQueryV1 =
        promotionCatalogDecode(bytes, LocalPromotionCatalogQueryV1.serializer(), LocalPromotionCatalogProfileV1.MAX_QUERY_BYTES)

    public fun encodeResult(result: LocalPromotionCatalogResultV1): StoredBytes =
        promotionCatalogEncode(result, LocalPromotionCatalogResultV1.serializer(), LocalPromotionCatalogProfileV1.MAX_RECORD_BYTES)

    public fun decodeResult(bytes: StoredBytes): LocalPromotionCatalogResultV1 =
        promotionCatalogDecode(bytes, LocalPromotionCatalogResultV1.serializer(), LocalPromotionCatalogProfileV1.MAX_RECORD_BYTES)

    public fun encodeReadReply(reply: LocalPromotionCatalogReadReplyV1): StoredBytes =
        promotionCatalogEncode(reply, LocalPromotionCatalogReadReplyV1.serializer(), LocalPromotionCatalogProfileV1.MAX_RECORD_BYTES)

    public fun decodeReadReply(bytes: StoredBytes): LocalPromotionCatalogReadReplyV1 =
        promotionCatalogDecode(bytes, LocalPromotionCatalogReadReplyV1.serializer(), LocalPromotionCatalogProfileV1.MAX_RECORD_BYTES)

    public fun canonicalPublication(definition: LocalPromotionCatalogV1): ByteArray =
        (LocalPromotionCatalogProfileV1.CANONICAL_DOMAIN +
            promotionCatalogJson.encodeToString(LocalPromotionCatalogV1.serializer(), definition))
            .encodeToByteArray(throwOnInvalidSequence = true)

    public fun verify(
        signed: LocalSignedPromotionCatalogV1,
        signatures: CompanyPublicationSignatureVerifier,
    ): Boolean {
        val canonical = canonicalPublication(signed.definition)
        return try {
            signatures.verify(signed.definition.company, signed.signingKeyId, canonical, signed.signatureHex)
        } finally {
            canonical.fill(0)
        }
    }

    public fun activate(operationId: OperationId, request: LocalPromotionCatalogRequestV1.Activate): MutationRequest =
        MutationRequest(operationId, LocalPromotionCatalogProfileV1.COMMAND, encode(request))

    public fun readActive(): ReadRequest =
        ReadRequest(LocalPromotionCatalogProfileV1.QUERY, query(LocalPromotionCatalogQueryV1.Active))

    public fun readPublication(publicationId: DomainId): ReadRequest =
        ReadRequest(LocalPromotionCatalogProfileV1.QUERY, query(LocalPromotionCatalogQueryV1.Publication(publicationId)))
}

@OptIn(ExperimentalSerializationApi::class)
internal val promotionCatalogJson: Json = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = false
    isLenient = false
    coerceInputValues = false
}

internal fun <T> boundedPromotionCatalogEncode(
    value: T,
    serializer: KSerializer<T>,
    maximum: Int = LocalPromotionCatalogProfileV1.MAX_RECORD_BYTES,
): StoredBytes? {
    val bytes = promotionCatalogJson.encodeToString(serializer, value).encodeToByteArray(throwOnInvalidSequence = true)
    return try {
        if (bytes.size in 1..maximum) StoredBytes(bytes) else null
    } finally {
        bytes.fill(0)
    }
}

internal fun <T> promotionCatalogEncode(
    value: T,
    serializer: KSerializer<T>,
    maximum: Int = LocalPromotionCatalogProfileV1.MAX_RECORD_BYTES,
): StoredBytes {
    val bytes = promotionCatalogJson.encodeToString(serializer, value).encodeToByteArray(throwOnInvalidSequence = true)
    try {
        require(bytes.size in 1..maximum) { "Local promotion catalog capacity" }
        return StoredBytes(bytes)
    } finally {
        bytes.fill(0)
    }
}

internal fun <T> promotionCatalogDecode(
    bytes: StoredBytes,
    serializer: KSerializer<T>,
    maximum: Int = LocalPromotionCatalogProfileV1.MAX_RECORD_BYTES,
): T {
    require(bytes.size in 1..maximum) { "Local promotion catalog capacity" }
    val content = bytes.copyBytes()
    try {
        val value = promotionCatalogJson.decodeFromString(serializer, content.decodeToString(throwOnInvalidSequence = true))
        require(promotionCatalogEncode(value, serializer, maximum) == bytes) { "Noncanonical local promotion catalog encoding" }
        return value
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        throw IllegalArgumentException("Invalid local promotion catalog encoding")
    } finally {
        content.fill(0)
    }
}

internal fun promotionCatalogDigest(bytes: StoredBytes): PayloadDigest {
    val content = bytes.copyBytes()
    return try { sha256(content) } finally { content.fill(0) }
}
