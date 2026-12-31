package com.ukkera.pos.types

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class CoreTypesUtilitiesTest {
    @Test
    fun canonicalSha256StreamingMatchesSingleShotAndNistVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            CanonicalSha256.digestHex(""),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            CanonicalSha256.digestHex("abc"),
        )
        val multiBlock = "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"
        val expected = "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1"
        assertEquals(expected, CanonicalSha256.digestHex(multiBlock))

        val bytes = multiBlock.encodeToByteArray()
        val hasher = CanonicalSha256.Hasher()
        hasher.update(bytes, offset = 0, length = 7)
        hasher.update(bytes, offset = 7, length = 25)
        hasher.update(bytes, offset = 32, length = bytes.size - 32)
        assertEquals(expected, hasher.digestHex())

        val bytesHasher = CanonicalSha256.Hasher()
        bytesHasher.update("abc")
        val raw = bytesHasher.digestBytes()
        assertEquals(32, raw.size)
        assertContentEquals(
            byteArrayOf(0xba.toByte(), 0x78.toByte(), 0x16.toByte(), 0xbf.toByte()),
            raw.copyOfRange(0, 4),
        )
        assertFailsWith<IllegalStateException> { bytesHasher.update("more") }
    }

    @Test
    fun jsonEnvelopeBoundsEnforcesAllLimitsWithoutAllocation() {
        assertNull(JsonEnvelopeBounds.check("""{"a":[1,2,3]}""", maxUtf8Bytes = 64, maxDepth = 4, maxArrayElements = 3))
        assertEquals(
            JsonEnvelopeViolation.TOO_MANY_CHARACTERS,
            JsonEnvelopeBounds.check("12345", maxUtf8Bytes = 10, maxDepth = 4, maxArrayElements = 4, maxCharacters = 4),
        )
        assertEquals(
            JsonEnvelopeViolation.TOO_MANY_UTF8_BYTES,
            JsonEnvelopeBounds.check("\"\u0800\u0800\"", maxUtf8Bytes = 6, maxDepth = 4, maxArrayElements = 4, maxCharacters = 10),
        )
        assertEquals(
            JsonEnvelopeViolation.MALFORMED_UTF16,
            JsonEnvelopeBounds.check("\"\uD800\"", maxUtf8Bytes = 32, maxDepth = 4, maxArrayElements = 4),
        )
        assertEquals(
            JsonEnvelopeViolation.MAX_DEPTH_EXCEEDED,
            JsonEnvelopeBounds.check("[[[]]]", maxUtf8Bytes = 32, maxDepth = 2, maxArrayElements = 4),
        )
        assertEquals(
            JsonEnvelopeViolation.MAX_CONTAINERS_EXCEEDED,
            JsonEnvelopeBounds.check("[{},{}]", maxUtf8Bytes = 32, maxDepth = 4, maxArrayElements = 4, maxContainers = 2),
        )
        assertEquals(
            JsonEnvelopeViolation.MAX_ARRAY_ELEMENTS_EXCEEDED,
            JsonEnvelopeBounds.check("[1,2,3,4]", maxUtf8Bytes = 32, maxDepth = 4, maxArrayElements = 3),
        )
        assertEquals(
            JsonEnvelopeViolation.INVALID_NESTING,
            JsonEnvelopeBounds.check("[}", maxUtf8Bytes = 32, maxDepth = 4, maxArrayElements = 4),
        )
        assertEquals(
            JsonEnvelopeViolation.INCOMPLETE_JSON,
            JsonEnvelopeBounds.check("{\"a\":1", maxUtf8Bytes = 32, maxDepth = 4, maxArrayElements = 4),
        )
    }

    @Test
    fun frozenListCopiesDefensivelyAndBlocksMutableCast() {
        val backing = mutableListOf("a", "b")
        val frozen = frozenList(backing)
        backing.add("c")
        assertEquals(listOf("a", "b"), frozen)
        assertSame(frozen, frozenList(frozen))
        assertEquals(emptyList<String>(), frozenList(emptyList<String>()))
        assertFails { (frozen as MutableList<*>).clear() }
    }

    @Test
    fun checkedMathHandlesOverflowUnderflowAndPow10() {
        assertEquals(5L, checkedAddNonNegative(2L, 3L))
        assertNull(checkedAddNonNegative(Long.MAX_VALUE, 1L))
        assertNull(checkedAddNonNegative(-1L, 1L))

        assertEquals(2L, checkedSubNonNegative(5L, 3L))
        assertNull(checkedSubNonNegative(2L, 3L))
        assertNull(checkedSubNonNegative(-1L, 0L))

        assertEquals(0L, checkedAddSigned(Long.MAX_VALUE, -Long.MAX_VALUE))
        assertNull(checkedAddSigned(Long.MAX_VALUE, 1L))
        assertNull(checkedAddSigned(Long.MIN_VALUE, -1L))

        assertEquals(-5L, checkedSubSigned(5L, 10L))
        assertNull(checkedSubSigned(Long.MIN_VALUE, 1L))
        assertNull(checkedSubSigned(Long.MAX_VALUE, -1L))

        assertEquals(1L, pow10(0))
        assertEquals(1_000_000L, pow10(6))
        assertEquals(1_000_000_000_000_000_000L, pow10(18))
        assertFailsWith<IllegalArgumentException> { pow10(-1) }
        assertFailsWith<IllegalArgumentException> { pow10(19) }
    }
}
