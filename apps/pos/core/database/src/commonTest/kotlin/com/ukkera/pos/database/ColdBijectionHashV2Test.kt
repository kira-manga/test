package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ColdBijectionHashV2Test {
    private fun digestOf(text: String): PayloadDigest = sha256(text.encodeToByteArray())

    @Test
    fun observationsAndMutationsMatchAcrossShuffledOrder() {
        val census = ColdBijectionHashV2()
        val lineage = ColdBijectionHashV2()
        val items = listOf(
            Triple(3, "agg:alpha".encodeToByteArray(), 101L to digestOf("alpha-v1")),
            Triple(3, "agg:beta".encodeToByteArray(), 202L to digestOf("beta-v2")),
            Triple(3, "agg:gamma".encodeToByteArray(), 303L to digestOf("gamma-v3")),
        )
        for ((tag, key, pair) in items) {
            census.addObservation(tag, key, pair.first, pair.second)
        }
        for ((tag, key, pair) in items.reversed()) {
            lineage.addObservation(tag, key, pair.first, pair.second)
        }
        assertEquals(3L, census.count)
        assertTrue(census.matches(lineage))

        val mutEvents = ColdBijectionHashV2()
        val mutLineage = ColdBijectionHashV2()
        val muts = listOf(
            Triple(1L, 0, digestOf("m-1-0")),
            Triple(2L, 0, digestOf("m-2-0")),
            Triple(2L, 1, digestOf("m-2-1")),
        )
        muts.forEach { (s, o, d) -> mutEvents.addMutation(s, o, d) }
        listOf(muts[2], muts[0], muts[1]).forEach { (s, o, d) -> mutLineage.addMutation(s, o, d) }
        assertTrue(mutEvents.matches(mutLineage))
    }

    @Test
    fun failsClosedOnSingleFieldTamperMissingExtraOrDuplicate() {
        val base = ColdBijectionHashV2()
        val k1 = "row:1".encodeToByteArray()
        val k2 = "row:2".encodeToByteArray()
        val d1 = digestOf("d1")
        val d2 = digestOf("d2")
        base.addObservation(103, k1, 1L, d1)
        base.addObservation(103, k2, 2L, d2)

        val wrongTag = ColdBijectionHashV2().apply {
            addObservation(105, k1, 1L, d1)
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongTag))

        val wrongKey = ColdBijectionHashV2().apply {
            addObservation(103, "row:X".encodeToByteArray(), 1L, d1)
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongKey))

        val wrongRowId = ColdBijectionHashV2().apply {
            addObservation(103, k1, 9L, d1)
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongRowId))

        val wrongDigest = ColdBijectionHashV2().apply {
            addObservation(103, k1, 1L, digestOf("d1-tampered"))
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongDigest))

        val missingRow = ColdBijectionHashV2().apply {
            addObservation(103, k1, 1L, d1)
        }
        assertFalse(base.matches(missingRow))

        val duplicateForMissing = ColdBijectionHashV2().apply {
            addObservation(103, k1, 1L, d1)
            addObservation(103, k1, 1L, d1)
        }
        assertFalse(base.matches(duplicateForMissing))

        val extraRow = ColdBijectionHashV2().apply {
            addObservation(103, k1, 1L, d1)
            addObservation(103, k2, 2L, d2)
            addObservation(103, "row:3".encodeToByteArray(), 3L, digestOf("d3"))
        }
        assertFalse(base.matches(extraRow))
    }

    @Test
    fun carriesAcrossAll256BitLimbsAssociativelyAndClears() {
        val left = ColdBijectionHashV2().apply {
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
            addLimbs(1UL, 0UL, 0UL, 0UL)
            addLimbs(42UL, ULong.MAX_VALUE, 7UL, 9UL)
        }
        val right = ColdBijectionHashV2().apply {
            addLimbs(42UL, ULong.MAX_VALUE, 7UL, 9UL)
            addLimbs(1UL, 0UL, 0UL, 0UL)
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
        }
        assertTrue(left.matches(right))

        val differentCarry = ColdBijectionHashV2().apply {
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
            addLimbs(2UL, 0UL, 0UL, 0UL)
            addLimbs(41UL, ULong.MAX_VALUE, 7UL, 9UL)
        }
        assertTrue(left.matches(differentCarry))

        val offByHighBit = ColdBijectionHashV2().apply {
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
            addLimbs(1UL, 0UL, 0UL, 1UL)
            addLimbs(42UL, ULong.MAX_VALUE, 7UL, 9UL)
        }
        assertFalse(left.matches(offByHighBit))

        left.clear()
        assertEquals(0L, left.count)
        assertTrue(left.matches(ColdBijectionHashV2()))
    }
}
