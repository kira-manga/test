package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.types.OperationId

/**
 * A closed read dependency set. Retained operation IDs use 16 bytes each.
 * Both present and absent originals retain exact membership. Mutable rows,
 * claims, ranges and resources keep the original bound and matching rules.
 */
internal class PhysicalInstructionDependencies private constructor(
    private val reads: Set<PhysicalReadDependency>,
    private val retained: LongArray,
) {
    val isEmpty: Boolean get() = reads.isEmpty() && retained.isEmpty()

    fun intersects(writes: Set<PhysicalReadDependency>): Boolean = writes.any { dependency ->
        when (dependency) {
            is PhysicalReadDependency.Retained -> containsRetained(dependency.operationId)
            else -> dependency in reads
        }
    }

    fun usesResources(resources: Set<RecoveryResourceKey>): Boolean =
        reads.any { it is PhysicalReadDependency.Resource && it.key in resources }

    private fun containsRetained(id: OperationId): Boolean {
        val high = id.signedWord(0, 18)
        val low = id.signedWord(19, 36)
        var first = 0
        var last = retained.size / 2 - 1
        while (first <= last) {
            val middle = (first + last) ushr 1
            val index = middle * 2
            val highOrder = retained[index].compareTo(high)
            val order = if (highOrder != 0) highOrder else retained[index + 1].compareTo(low)
            when {
                order < 0 -> first = middle + 1
                order > 0 -> last = middle - 1
                else -> return true
            }
        }
        return false
    }

    companion object {
        // At most 128 KiB of exact operation IDs per active instruction.
        const val MAX_RETAINED_IDS = 8_192

        fun pack(reads: Set<PhysicalReadDependency>, retained: Set<OperationId>): PhysicalInstructionDependencies {
            check(reads.size <= PhysicalInstructionPublicationRegistry.MAX_DEPENDENCIES &&
                reads.none { it is PhysicalReadDependency.Retained } && retained.size <= MAX_RETAINED_IDS)
            val packed = LongArray(retained.size * 2)
            for ((index, id) in retained.sortedBy(OperationId::value).withIndex()) {
                packed[index * 2] = id.signedWord(0, 18)
                packed[index * 2 + 1] = id.signedWord(19, 36)
            }
            return PhysicalInstructionDependencies(reads.toSet(), packed)
        }
    }
}

/** Converting the high bit makes signed order match canonical UUID text order. */
private fun OperationId.signedWord(first: Int, end: Int): Long {
    var word = 0L
    for (index in first until end) {
        val hex = value[index]
        if (hex == '-') continue
        val digit = if (hex <= '9') hex - '0' else hex - 'a' + 10
        word = (word shl 4) or digit.toLong()
    }
    return word xor Long.MIN_VALUE
}
