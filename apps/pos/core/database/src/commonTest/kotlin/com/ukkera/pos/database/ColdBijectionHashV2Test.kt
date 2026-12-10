package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ColdBijectionHashV2Test {
    private fun digestOf(text: String): PayloadDigest = sha256(text.encodeToByteArray())

    private fun fixedSalt(seed: Int): ByteArray =
        ByteArray(ColdBijectionHashV2.SALT_BYTES) { index -> ((seed * 31 + index * 17) and 0xff).toByte() }

    @Test
    fun observationsAndMutationsMatchAcrossShuffledOrderWithRandomCaptureSalt() {
        val salt = coldBijectionRandomSalt()
        val otherSalt = coldBijectionRandomSalt()
        try {
            assertEquals(ColdBijectionHashV2.SALT_BYTES, salt.size)
            assertEquals(ColdBijectionHashV2.SALT_BYTES, otherSalt.size)
            assertFalse(salt.contentEquals(otherSalt))

            val census = ColdBijectionHashV2(salt)
            val lineage = ColdBijectionHashV2(salt)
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

            val mutEvents = ColdBijectionHashV2(salt)
            val mutLineage = ColdBijectionHashV2(salt)
            val muts = listOf(
                Triple(1L, 0, digestOf("m-1-0")),
                Triple(2L, 0, digestOf("m-2-0")),
                Triple(2L, 1, digestOf("m-2-1")),
            )
            muts.forEach { (s, o, d) -> mutEvents.addMutation(s, o, d) }
            listOf(muts[2], muts[0], muts[1]).forEach { (s, o, d) -> mutLineage.addMutation(s, o, d) }
            assertEquals(3L, mutEvents.count)
            assertTrue(mutEvents.matches(mutLineage))
        } finally {
            salt.fill(0)
            otherSalt.fill(0)
        }
    }

    @Test
    fun failsClosedOnObservationSingleFieldTamperMissingExtraOrDuplicate() {
        val salt = fixedSalt(1)
        val base = ColdBijectionHashV2(salt)
        val k1 = "row:1".encodeToByteArray()
        val k2 = "row:2".encodeToByteArray()
        val d1 = digestOf("d1")
        val d2 = digestOf("d2")
        base.addObservation(103, k1, 1L, d1)
        base.addObservation(103, k2, 2L, d2)

        val wrongTag = ColdBijectionHashV2(salt).apply {
            addObservation(105, k1, 1L, d1)
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongTag))

        val wrongKey = ColdBijectionHashV2(salt).apply {
            addObservation(103, "row:X".encodeToByteArray(), 1L, d1)
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongKey))

        val wrongRowId = ColdBijectionHashV2(salt).apply {
            addObservation(103, k1, 9L, d1)
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongRowId))

        val wrongDigest = ColdBijectionHashV2(salt).apply {
            addObservation(103, k1, 1L, digestOf("d1-tampered"))
            addObservation(103, k2, 2L, d2)
        }
        assertFalse(base.matches(wrongDigest))

        val missingRow = ColdBijectionHashV2(salt).apply {
            addObservation(103, k1, 1L, d1)
        }
        assertFalse(base.matches(missingRow))

        val duplicateForMissing = ColdBijectionHashV2(salt).apply {
            addObservation(103, k1, 1L, d1)
            addObservation(103, k1, 1L, d1)
        }
        assertFalse(base.matches(duplicateForMissing))

        val extraRow = ColdBijectionHashV2(salt).apply {
            addObservation(103, k1, 1L, d1)
            addObservation(103, k2, 2L, d2)
            addObservation(103, "row:3".encodeToByteArray(), 3L, digestOf("d3"))
        }
        assertFalse(base.matches(extraRow))
    }

    @Test
    fun failsClosedOnMutationSingleFieldTamperMissingExtraOrDuplicate() {
        val salt = fixedSalt(2)
        val d1 = digestOf("mut-1")
        val d2 = digestOf("mut-2")
        val base = ColdBijectionHashV2(salt).apply {
            addMutation(10L, 0, d1)
            addMutation(10L, 1, d2)
        }

        val wrongSequence = ColdBijectionHashV2(salt).apply {
            addMutation(11L, 0, d1)
            addMutation(10L, 1, d2)
        }
        assertFalse(base.matches(wrongSequence))

        val wrongOrdinal = ColdBijectionHashV2(salt).apply {
            addMutation(10L, 2, d1)
            addMutation(10L, 1, d2)
        }
        assertFalse(base.matches(wrongOrdinal))

        val wrongDigest = ColdBijectionHashV2(salt).apply {
            addMutation(10L, 0, digestOf("mut-1-tampered"))
            addMutation(10L, 1, d2)
        }
        assertFalse(base.matches(wrongDigest))

        val missingMutation = ColdBijectionHashV2(salt).apply {
            addMutation(10L, 0, d1)
        }
        assertFalse(base.matches(missingMutation))

        val duplicateForMissing = ColdBijectionHashV2(salt).apply {
            addMutation(10L, 0, d1)
            addMutation(10L, 0, d1)
        }
        assertFalse(base.matches(duplicateForMissing))

        val extraMutation = ColdBijectionHashV2(salt).apply {
            addMutation(10L, 0, d1)
            addMutation(10L, 1, d2)
            addMutation(11L, 0, digestOf("mut-3"))
        }
        assertFalse(base.matches(extraMutation))
    }

    @Test
    fun separatesObservationAndMutationDomainsAndPerSessionSalts() {
        val saltA = fixedSalt(3)
        val saltB = fixedSalt(4)
        val digest = digestOf("shared-payload")

        // Observation and mutation domains never collide even with identical salt and digest.
        val observation = ColdBijectionHashV2(saltA).apply {
            addObservation(0, ByteArray(0), 1L, digest)
        }
        val mutation = ColdBijectionHashV2(saltA).apply {
            addMutation(1L, 0, digest)
        }
        assertFalse(observation.matches(mutation))

        // Different capture salts never match, whether empty or carrying identical items.
        val emptyA = ColdBijectionHashV2(saltA)
        val emptyB = ColdBijectionHashV2(saltB)
        assertTrue(emptyA.matches(ColdBijectionHashV2(saltA)))
        assertFalse(emptyA.matches(emptyB))

        val obsB = ColdBijectionHashV2(saltB).apply {
            addObservation(0, ByteArray(0), 1L, digest)
        }
        assertFalse(observation.matches(obsB))

        val mutB = ColdBijectionHashV2(saltB).apply {
            addMutation(1L, 0, digest)
        }
        assertFalse(mutation.matches(mutB))

        // Defensive copy: wiping caller salt after construction must not affect hash state.
        val mutableSalt = saltA.copyOf()
        val copied = ColdBijectionHashV2(mutableSalt)
        mutableSalt.fill(0)
        copied.addObservation(0, ByteArray(0), 1L, digest)
        assertTrue(observation.matches(copied))
    }

    @Test
    fun rejectsInvalidSaltLengthAndFailsClosedAfterClear() {
        for (badLength in listOf(0, 1, 16, 31, 33, 64)) {
            val rejected = assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                ColdBijectionHashV2(ByteArray(badLength))
            }
            assertEquals(RuntimeHistoryFormatFailureV2.MALFORMED, rejected.failure)
        }

        val salt = fixedSalt(5)
        val left = ColdBijectionHashV2(salt)
        val right = ColdBijectionHashV2(salt)
        val digest = digestOf("before-clear")
        left.addObservation(103, "row:1".encodeToByteArray(), 1L, digest)
        right.addObservation(103, "row:1".encodeToByteArray(), 1L, digest)
        assertTrue(left.matches(right))

        left.clear()
        assertEquals(0L, left.count)
        assertFalse(left.matches(right))
        assertFalse(left.matches(ColdBijectionHashV2(salt)))
        assertFalse(left.matches(left))
        right.clear()
        assertFalse(left.matches(right))

        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                left.addObservation(103, "row:1".encodeToByteArray(), 1L, digest)
            }.failure,
        )
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                left.addMutation(1L, 0, digest)
            }.failure,
        )
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                left.accumulate(digest)
            }.failure,
        )
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                left.addLimbs(1UL, 0UL, 0UL, 0UL)
            }.failure,
        )
    }

    @Test
    fun carriesAcrossAll256BitLimbsAssociatively() {
        val salt = fixedSalt(6)
        val left = ColdBijectionHashV2(salt).apply {
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
            addLimbs(1UL, 0UL, 0UL, 0UL)
            addLimbs(42UL, ULong.MAX_VALUE, 7UL, 9UL)
        }
        val right = ColdBijectionHashV2(salt).apply {
            addLimbs(42UL, ULong.MAX_VALUE, 7UL, 9UL)
            addLimbs(1UL, 0UL, 0UL, 0UL)
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
        }
        assertTrue(left.matches(right))

        val differentCarry = ColdBijectionHashV2(salt).apply {
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
            addLimbs(2UL, 0UL, 0UL, 0UL)
            addLimbs(41UL, ULong.MAX_VALUE, 7UL, 9UL)
        }
        assertTrue(left.matches(differentCarry))

        val offByHighBit = ColdBijectionHashV2(salt).apply {
            addLimbs(ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE, ULong.MAX_VALUE)
            addLimbs(1UL, 0UL, 0UL, 1UL)
            addLimbs(42UL, ULong.MAX_VALUE, 7UL, 9UL)
        }
        assertFalse(left.matches(offByHighBit))
    }
}
