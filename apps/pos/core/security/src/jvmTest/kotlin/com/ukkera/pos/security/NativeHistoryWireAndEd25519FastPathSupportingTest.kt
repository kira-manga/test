package com.ukkera.pos.security

import org.bouncycastle.math.ec.rfc8032.Ed25519
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeHistoryWireAndEd25519FastPathSupportingTest {
    private val uuidA = "11111111-2222-4333-8444-555555555555"
    private val uuidB = "aaaaaaaa-bbbb-4ccc-9ddd-eeeeeeeeeeee"
    private val uuidC = "01234567-89ab-4cde-8f01-23456789abcd"
    private val hex64 = "0123456789abcdef".repeat(4)

    @Test
    fun nativeHistoryPhysicalRowWireValidationMatchesStrictRules() {
        val scopeCol = NativeHistoryColumnV2("scope", NativeHistorySqliteTypeV2.TEXT, 110, 110)
        val uuidCol = NativeHistoryColumnV2("id", NativeHistorySqliteTypeV2.TEXT, 36, 36)
        val optUuidCol = NativeHistoryColumnV2("optionalId", NativeHistorySqliteTypeV2.TEXT, 0, 36)
        val hexCol = NativeHistoryColumnV2("digest", NativeHistorySqliteTypeV2.TEXT, 64, 64)
        val dimCol = NativeHistoryColumnV2("dimensionKey", NativeHistorySqliteTypeV2.TEXT, 7, 43)
        val keyCol = NativeHistoryColumnV2("key", NativeHistorySqliteTypeV2.TEXT, 1, 128)
        val exactCol = NativeHistoryColumnV2("kind", NativeHistorySqliteTypeV2.TEXT, 5, 5, exactText = "order")
        val textCol = NativeHistoryColumnV2("note", NativeHistorySqliteTypeV2.TEXT, 0, 256)

        // Valid inputs across ASCII and multi-byte UTF-8.
        NativeHistoryPhysicalRowWireV2.requireBytes(scopeCol, "$uuidA/$uuidB/$uuidC".encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(uuidCol, uuidA.encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(optUuidCol, ByteArray(0))
        NativeHistoryPhysicalRowWireV2.requireBytes(hexCol, hex64.encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(dimCol, "account".encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(dimCol, "device:$uuidA".encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(keyCol, "sale/12345/event/1".encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(exactCol, "order".encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(textCol, "plain ascii note".encodeToByteArray())
        NativeHistoryPhysicalRowWireV2.requireBytes(textCol, "caf\u00e9 \u0642\u0647\u0648\u0629 \u2615".encodeToByteArray())

        // Invalid UUID / scope / hex / dimensionKey / key / exactText / UTF-8 / NUL rejections.
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(uuidCol, uuidB.uppercase().encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(uuidCol, uuidA.replace('-', '_').encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(scopeCol, "$uuidA:$uuidB/$uuidC".encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(hexCol, ("A" + hex64.drop(1)).encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(dimCol, "device:${uuidB.uppercase()}".encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(keyCol, "bad space".encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(exactCol, "Order".encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(textCol, byteArrayOf('a'.code.toByte(), 0, 'b'.code.toByte()))
        }
        assertFailsWith<CharacterCodingException> {
            NativeHistoryPhysicalRowWireV2.requireBytes(textCol, byteArrayOf(0xff.toByte(), 0xfe.toByte()))
        }
    }

    @Test
    fun wireWritersAndReadersPreserveAsciiAndUtf8WhileRejectingMalformedInput() {
        val samples = listOf("", "ascii-123", "caf\u00e9", "\u0645\u0631\u062d\u0628\u0627 \uD83D\uDE00")

        // SelfOwnedWireWriterV1 / ReaderV1
        val v1Writer = SelfOwnedWireWriterV1(4096)
        v1Writer.int(0x01020304)
        v1Writer.long(0x0102030405060708L)
        samples.forEach(v1Writer::string)
        val v1Bytes = v1Writer.finish()
        v1Writer.clear()

        val v1Reader = SelfOwnedWireReaderV1(v1Bytes)
        assertEquals(0x01020304, v1Reader.int())
        assertEquals(0x0102030405060708L, v1Reader.long())
        for (expected in samples) assertEquals(expected, v1Reader.string(256))
        v1Reader.finish()

        assertFailsWith<IllegalArgumentException> {
            SelfOwnedWireWriterV1(64).string("\uD800")
        }

        // NativeHistoryWriterV2 / ReaderV2
        val v2Writer = NativeHistoryWriterV2(4096)
        v2Writer.int(0x11223344)
        v2Writer.long(0x1122334455667788L)
        samples.forEach(v2Writer::string)
        val v2Bytes = v2Writer.finish()
        v2Writer.clear()

        val v2Reader = NativeHistoryReaderV2(v2Bytes)
        assertEquals(0x11223344, v2Reader.int())
        assertEquals(0x1122334455667788L, v2Reader.long())
        for (expected in samples) assertEquals(expected, v2Reader.string(256))
        v2Reader.end()
        v2Reader.clear()

        assertFailsWith<IllegalArgumentException> {
            NativeHistoryWriterV2(64).string("nul\u0000byte")
        }
        assertFailsWith<Exception> {
            NativeHistoryWriterV2(64).string("\uD800")
        }
        val badUtf8Frame = NativeHistoryWriterV2(64).run {
            field(byteArrayOf(0x80.toByte(), 0xff.toByte()))
            finish()
        }
        assertFailsWith<Exception> {
            NativeHistoryReaderV2(badUtf8Frame).string(64)
        }
    }

    @Test
    fun ed25519VerificationAcceptsValidAcrossCacheHitsAndRejectsSmallOrderAndBadInputs() {
        val secret = ByteArray(Ed25519.SECRET_KEY_SIZE) { (it + 7).toByte() }
        val publicKey = ByteArray(Ed25519.PUBLIC_KEY_SIZE)
        Ed25519.generatePublicKey(secret, 0, publicKey, 0)
        val message = "company-publication-payload-v1".encodeToByteArray()
        val signature = ByteArray(Ed25519.SIGNATURE_SIZE)
        Ed25519.sign(secret, 0, message, 0, message.size, signature, 0)

        // Verify twice to exercise both cold validation and cached PublicPoint lookup.
        assertTrue(nativeBusinessPublicationVerifyEd25519(publicKey, message, signature))
        assertTrue(nativeBusinessPublicationVerifyEd25519(publicKey, message, signature))

        // Corrupted signature or message must fail.
        val badSig = signature.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertFalse(nativeBusinessPublicationVerifyEd25519(publicKey, message, badSig))
        val badMsg = message.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertFalse(nativeBusinessPublicationVerifyEd25519(publicKey, badMsg, signature))

        // Wrong lengths must fail closed.
        assertFalse(nativeBusinessPublicationVerifyEd25519(publicKey.copyOf(31), message, signature))
        assertFalse(nativeBusinessPublicationVerifyEd25519(publicKey, ByteArray(0), signature))
        assertFalse(nativeBusinessPublicationVerifyEd25519(publicKey, message, signature.copyOf(63)))

        // Small-order / identity RFC 8032 public key (y = 1, x = 0 -> 0x01 followed by 31 zero bytes) must fail.
        val identityPoint = ByteArray(32).also { it[0] = 1 }
        assertFalse(nativeBusinessPublicationVerifyEd25519(identityPoint, message, signature))
    }
}
