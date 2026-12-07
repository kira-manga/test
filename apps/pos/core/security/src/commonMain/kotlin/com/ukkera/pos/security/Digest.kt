package com.ukkera.pos.security

import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive

/**
 * SHA-256 syntax only, NOT authenticated evidence. A gateway recomputes the hash from its own
 * canonical semantic bytes. Accepting a digest supplied in a request does not verify its payload.
 */
@Serializable(with = PayloadDigestSerializer::class)
public data class PayloadDigest(public val value: String) {
    init {
        require(isCanonicalSha256Hex(value)) {
            "SHA-256 must be 64 canonical lowercase hexadecimal characters"
        }
    }
}

private val LOWERCASE_HEX_TABLE = ByteArray(128).apply {
    for (c in '0'..'9') this[c.code] = 1
    for (c in 'a'..'f') this[c.code] = 1
}

private fun isCanonicalSha256Hex(value: String): Boolean {
    if (value.length != 64) return false
    val table = LOWERCASE_HEX_TABLE
    var index = 0
    while (index < 64) {
        val c0 = value[index].code
        val c1 = value[index + 1].code
        val c2 = value[index + 2].code
        val c3 = value[index + 3].code
        if (((c0 or c1 or c2 or c3) and -128) != 0) return false
        if ((table[c0].toInt() and table[c1].toInt() and table[c2].toInt() and table[c3].toInt()) == 0) return false
        index += 4
    }
    return true
}

public object PayloadDigestSerializer : KSerializer<PayloadDigest> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("PayloadDigest", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: PayloadDigest): Unit = encoder.encodeString(value.value)
    override fun deserialize(decoder: Decoder): PayloadDigest {
        val text = if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            if (element !is JsonPrimitive || !element.isString) {
                throw SerializationException("SHA-256 must be a canonical hexadecimal string")
            }
            element.content
        } else {
            decoder.decodeString()
        }
        return try {
            PayloadDigest(text)
        } catch (_: IllegalArgumentException) {
            throw SerializationException("Invalid SHA-256 syntax")
        }
    }
}

public typealias Sha256Digest = PayloadDigest

/** Platform-reviewed digest primitive, not password hashing, encryption, signing, or key storage. */
public expect fun sha256(bytes: ByteArray): PayloadDigest

private val LOWERCASE_HEXADECIMAL_CHARS = "0123456789abcdef".toCharArray()

internal fun ByteArray.hexDigest(): PayloadDigest {
    val chars = CharArray(size * 2)
    var out = 0
    for (byte in this) {
        val value = byte.toInt() and 0xff
        chars[out++] = LOWERCASE_HEXADECIMAL_CHARS[value ushr 4]
        chars[out++] = LOWERCASE_HEXADECIMAL_CHARS[value and 0x0f]
    }
    return PayloadDigest(chars.concatToString())
}
