package com.ukkera.pos.sales.store

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.StockStreamingCommandsV2
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.CollectionBinding
import com.ukkera.pos.inventory.CollectionExposure
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** New explicit NONPHYSICAL route. An old pending food/financial operation is never rekeyed. */
@Serializable public sealed interface LocalFoodStockRequestV2 {
    @Serializable @SerialName("ACTIVITY_PROTECTED") public data class ActivityProtected(public val request: LocalFoodDraftCreateV1) : LocalFoodStockRequestV2
    @Serializable @SerialName("ACTIVITY_PROTECTED_ADD") public data class ActivityProtectedAdd(public val request: LocalFoodRequestV1.Add) : LocalFoodStockRequestV2
    @Serializable @SerialName("ACTIVITY_PROTECTED_QUOTED_ADD") public data class ActivityProtectedQuotedAdd(public val request: LocalFoodRequestV1.Add) : LocalFoodStockRequestV2
    @Serializable @SerialName("CREATE_DRAFT") public data class CreateDraft(public val request: LocalFoodDraftCreateV1) : LocalFoodStockRequestV2
    @Serializable @SerialName("PREPARATION") public data class Preparation(public val request: LocalFoodRequestV1) : LocalFoodStockRequestV2
    @Serializable @SerialName("FINANCIAL") public data class Financial(public val request: LocalFoodFinancialRequestV1) : LocalFoodStockRequestV2
    /** Splits selected unsent servings off a grouped multi-serving commercial line without repricing. */
    @Serializable @SerialName("SPLIT_COMMERCIAL_LINE") public data class SplitCommercialLine(
        public val orderId: DomainId,
        public val expectedOrderRevision: Revision,
        public val sourceLineId: DomainId,
        public val splitPortionIds: List<DomainId>,
    ) : LocalFoodStockRequestV2 {
        init {
            require(splitPortionIds.size in 1 until LocalFoodProfileV1.MAX_PORTIONS_PER_COMMAND &&
                splitPortionIds.distinct().size == splitPortionIds.size)
        }
    }
}
public object LocalFoodStockCodecV2 {
    public val COMMAND: CommandKey = StockStreamingCommandsV2.FOOD
    public fun encode(value: LocalFoodStockRequestV2): StoredBytes {
        when (value) {
            is LocalFoodStockRequestV2.ActivityProtected -> require(value.request.activity in setOf(LocalSalesActivity.RESTAURANT, LocalSalesActivity.CAFE))
            is LocalFoodStockRequestV2.ActivityProtectedAdd -> LocalFoodCodecV1.encode(value.request)
            is LocalFoodStockRequestV2.ActivityProtectedQuotedAdd -> LocalFoodCodecV1.encode(value.request)
            is LocalFoodStockRequestV2.CreateDraft -> require(value.request.activity in setOf(LocalSalesActivity.RESTAURANT, LocalSalesActivity.CAFE))
            is LocalFoodStockRequestV2.Preparation -> {
                LocalFoodCodecV1.encode(value.request)
                require(value.request !is LocalFoodRequestV1.OfferHandoff && value.request !is LocalFoodRequestV1.AcceptHandoff &&
                    value.request !is LocalFoodRequestV1.CancelHandoff) { "food.stock.handoff_original_profile_required" }
            }
            is LocalFoodStockRequestV2.Financial -> {
                LocalFoodFinancialCodecV1.encode(value.request)
                require(foodNonphysicalRequest(value.request)) { "food.stock.physical_admission_not_installed" }
            }
            is LocalFoodStockRequestV2.SplitCommercialLine -> {
                require(value.expectedOrderRevision.value > 0 &&
                    value.splitPortionIds.size in 1 until LocalFoodProfileV1.MAX_PORTIONS_PER_COMMAND &&
                    value.splitPortionIds.distinct().size == value.splitPortionIds.size)
            }
        }
        return localSalesEncode(value, LocalFoodStockRequestV2.serializer(), 32_768)
    }
    public fun decode(bytes: StoredBytes): LocalFoodStockRequestV2 = localSalesDecode(bytes, LocalFoodStockRequestV2.serializer(), 32_768)
    public fun normalize(bytes: StoredBytes): StoredBytes = encode(decode(bytes))
    public fun command(id: OperationId, request: LocalFoodStockRequestV2): MutationRequest = MutationRequest(id, COMMAND, encode(request))
}

/**
 * The real catalog adapter supplies BOTH same-loan current reads and exact original literal
 * verification. No default, Boolean certificate, invented current view or accepting provider.
 */
public interface TransactionFoodStockSource : TransactionFoodRecipeSourceV1, TransactionCommerceStockAuthority {
    public suspend fun prepareActivity(view: CommandReadView, activity: LocalSalesActivity): PreparedFoodActivityAdmission
    public suspend fun requireOriginalActivity(sources: LocalCommerceOriginalSources,
        activity: LocalSalesActivity): Set<RecoveryResourceKey>
    public suspend fun requireOriginalHistorical(sources: LocalCommerceOriginalSources,
        snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey>
    public suspend fun requireOriginalCurrentForSend(sources: LocalCommerceOriginalSources,
        snapshot: LocalFoodRecipeSnapshotV1): Set<RecoveryResourceKey>
    public suspend fun requireOriginalQuote(sources: LocalCommerceOriginalSources, activity: LocalSalesActivity,
        service: LocalFoodServiceV1, catalogRevision: Revision, selections: List<LocalFoodPortionSelectionV1>,
        quoted: LocalFoodQuotedBatchV1): Set<RecoveryResourceKey>
    /** Mandatory signature check on recipes returned by the COMPLETE original v1 commerce proof. */
    public fun requireLegacyRecipe(snapshot: LocalFoodRecipeSnapshotV1, scope: BranchScope)
}

/** Request-confined source observation, not a transferable employee or activity grant. */
public class PreparedFoodActivityAdmission(public val sourceEnabled: Boolean, recoveryResources: Set<RecoveryResourceKey>) {
    private val resources: Set<RecoveryResourceKey> = recoveryResources.toSet()
    public val recoveryResources: Set<RecoveryResourceKey> get() = resources.toSet()
}

internal fun foodStockSchema(kind: String): String = "$kind/stock-v2"

/** Original send actor is not substituted by a later collection owner, KDS actor or handoff. */
@Serializable internal data class FoodStockIssueReferenceV2(val issueId: DomainId, val reservationId: DomainId,
    val operationId: OperationId, val actorId: DomainId, val semanticDigest: PayloadDigest,
    val orderId: DomainId, val lockedQuoteRevision: Revision, val collectionId: DomainId, val collectionActorId: DomainId,
    val exposure: String, val allocationCount: Long, val originalValue: Money, val recipeSnapshotId: DomainId,
    val requiredStationIds: List<DomainId>) {
    fun binding(): CollectionBinding = CollectionBinding(orderId, lockedQuoteRevision, collectionId, collectionActorId,
        CollectionExposure.entries.single { it.name == exposure })
}
