package com.ukkera.pos.inventory.store

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LocalUnpricedArrivalHistoryV2FallbackTest {
    private val baseKey = RecoveryResourceKey(
        RecoveryResourceKind.PURCHASE_CUSTODY,
        DomainId("00000000-0000-4000-8000-000000000001"),
    )
    private val extraChunkKey = RecoveryResourceKey(
        RecoveryResourceKind.PURCHASE_CUSTODY,
        DomainId("00000000-0000-4000-8000-000000000002"),
    )
    private val compressedResources = setOf(baseKey)
    private val uncompressedResources = setOf(baseKey, extraChunkKey)

    @Test
    fun fallsBackOnIllegalArgumentExceptionWhenLegacyUncompressedResourcesMatch() = runTest {
        val observed = mutableListOf<Set<RecoveryResourceKey>>()
        var fallbackEvaluated = false
        verifyArrivalRejectionWithLegacyEvidenceFallback(
            resources = compressedResources,
            usedLegacyUncompressed = false,
            verifyRejection = { candidate ->
                observed += candidate
                if (candidate != uncompressedResources) {
                    throw IllegalArgumentException("runtime.history.v2.malformed")
                }
            },
            resolveLegacyUncompressedResources = {
                fallbackEvaluated = true
                uncompressedResources
            },
        )
        assertTrue(fallbackEvaluated)
        assertEquals(listOf(compressedResources, uncompressedResources), observed)
    }

    @Test
    fun failsClosedWithoutRetryingWhenAlreadyUncompressedOrIdenticalOrUnresolved() = runTest {
        // Already evaluated with compressedReadEvidence = false -> must not retry.
        var fallbackCalled = false
        val originalAlready = IllegalArgumentException("runtime.history.v2.malformed")
        val caughtAlready = assertFailsWith<IllegalArgumentException> {
            verifyArrivalRejectionWithLegacyEvidenceFallback(
                resources = compressedResources,
                usedLegacyUncompressed = true,
                verifyRejection = { throw originalAlready },
                resolveLegacyUncompressedResources = {
                    fallbackCalled = true
                    uncompressedResources
                },
            )
        }
        assertSame(originalAlready, caughtAlready)
        assertFalse(fallbackCalled)

        // Identical uncompressed resources -> must rethrow without second verify call.
        var verifyCalls = 0
        val originalSame = IllegalArgumentException("runtime.history.v2.malformed")
        val caughtSame = assertFailsWith<IllegalArgumentException> {
            verifyArrivalRejectionWithLegacyEvidenceFallback(
                resources = compressedResources,
                usedLegacyUncompressed = false,
                verifyRejection = {
                    verifyCalls++
                    throw originalSame
                },
                resolveLegacyUncompressedResources = { compressedResources },
            )
        }
        assertSame(originalSame, caughtSame)
        assertEquals(1, verifyCalls)

        // Mismatched failure (resolver returns null) -> must rethrow original mismatch.
        val originalNull = IllegalArgumentException("runtime.history.v2.malformed")
        val caughtNull = assertFailsWith<IllegalArgumentException> {
            verifyArrivalRejectionWithLegacyEvidenceFallback(
                resources = compressedResources,
                usedLegacyUncompressed = false,
                verifyRejection = { throw originalNull },
                resolveLegacyUncompressedResources = { null },
            )
        }
        assertSame(originalNull, caughtNull)
    }

    @Test
    fun doesNotSwallowIllegalStateExceptionAndFailsClosedWhenUncompressedAlsoRejects() = runTest {
        var fallbackCalled = false
        val stateError = IllegalStateException("closed-owner")
        val caughtState = assertFailsWith<IllegalStateException> {
            verifyArrivalRejectionWithLegacyEvidenceFallback(
                resources = compressedResources,
                usedLegacyUncompressed = false,
                verifyRejection = { throw stateError },
                resolveLegacyUncompressedResources = {
                    fallbackCalled = true
                    uncompressedResources
                },
            )
        }
        assertSame(stateError, caughtState)
        assertFalse(fallbackCalled)

        // Both compressed and uncompressed rejected -> second failure propagates.
        var attempts = 0
        val secondError = IllegalArgumentException("runtime.history.v2.malformed.second")
        val caughtSecond = assertFailsWith<IllegalArgumentException> {
            verifyArrivalRejectionWithLegacyEvidenceFallback(
                resources = compressedResources,
                usedLegacyUncompressed = false,
                verifyRejection = {
                    attempts++
                    if (attempts == 1) throw IllegalArgumentException("runtime.history.v2.malformed.first")
                    throw secondError
                },
                resolveLegacyUncompressedResources = { uncompressedResources },
            )
        }
        assertSame(secondError, caughtSecond)
        assertEquals(2, attempts)
    }
}
