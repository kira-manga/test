package com.ukkera.pos.sales.store

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Quantity

/** One commercial line's independently prepared configured servings in a single new quote batch. */
public class LocalFoodSelectionGroup internal constructor(
    public val lineId: DomainId,
    portions: List<LocalFoodPortionSelectionV1>,
    public val totalQuantity: Quantity,
) {
    public val portions: List<LocalFoodPortionSelectionV1> = portions.toList()
}

/** Grouping validates selection identity; it does not provide catalog or stock authority. */
public object LocalFoodSelectionGroups {
    public fun group(portions: List<LocalFoodPortionSelectionV1>): List<LocalFoodSelectionGroup> {
        require(portions.size in 1..LocalFoodProfileV1.MAX_PORTIONS_PER_COMMAND &&
            portions.map { it.portionId }.distinct().size == portions.size)
        return portions.groupBy { it.commercialLineId }.map { (lineId, members) ->
            val first = members.first()
            require(members.any { it.portionId == lineId }) { "food.line.anchor_not_in_batch" }
            // Members already share commercialLineId. The anchor may omit its raw
            // lineId while another member names it explicitly; preserve those bytes.
            require(members.all { it.itemId == first.itemId &&
                it.recipeId == first.recipeId && it.expectedRecipeRevision == first.expectedRecipeRevision &&
                it.choiceId == first.choiceId && it.modifierIds.toSet() == first.modifierIds.toSet() &&
                it.quantity == first.quantity && it.itemNote == first.itemNote && it.seatNote == first.seatNote &&
                it.course == first.course && it.held == first.held
            }) { "food.line.incompatible_portions" }
            val total = members.fold(first.quantity.copy(scaled = 0)) { sum, member ->
                require(member.quantity.scaled <= Long.MAX_VALUE - sum.scaled) { "food.line.quantity_capacity" }
                sum + member.quantity
            }
            LocalFoodSelectionGroup(lineId, members, total)
        }
    }

    /**
     * Splits [splitPortionIds] off a grouped multi-serving commercial line ([sourceLineId]) onto
     * a new anchor lineId (= first split-off portionId) while preserving the anchor invariant
     * (`members.any { it.portionId == lineId }`) for both resulting commercial lines.
     */
    public fun splitLine(
        portions: List<LocalFoodPortionSelectionV1>,
        sourceLineId: DomainId,
        splitPortionIds: List<DomainId>,
    ): List<LocalFoodPortionSelectionV1> {
        val groups = group(portions)
        val targetGroup = groups.singleOrNull { it.lineId == sourceLineId }
            ?: throw IllegalArgumentException("food.line.not_found")
        require(targetGroup.portions.size >= 2) { "food.line.multi_serving_required" }
        require(splitPortionIds.isNotEmpty() && splitPortionIds.distinct().size == splitPortionIds.size) {
            "food.line.split_portions_invalid"
        }
        val memberIds = targetGroup.portions.map { it.portionId }.toSet()
        require(splitPortionIds.all { it in memberIds }) { "food.line.split_portion_not_member" }
        val splitSet = splitPortionIds.toSet()
        val remainingMembers = targetGroup.portions.filterNot { it.portionId in splitSet }
        require(remainingMembers.isNotEmpty()) { "food.line.cannot_leave_empty" }

        val newSplitAnchor = splitPortionIds.first()
        val remainingAnchor = if (remainingMembers.any { it.portionId == sourceLineId }) sourceLineId
            else remainingMembers.first().portionId
        val splitLineId: DomainId? = if (splitSet.size == 1) null else newSplitAnchor
        val remainingLineId: DomainId? = if (remainingMembers.size == 1) null else remainingAnchor

        val updated = portions.map { selection ->
            when {
                selection.portionId in splitSet -> selection.copy(lineId = splitLineId)
                selection.commercialLineId == sourceLineId -> selection.copy(lineId = remainingLineId)
                else -> selection
            }
        }
        group(updated)
        return updated
    }
}
