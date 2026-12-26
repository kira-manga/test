package com.ukkera.pos.types

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Supported ISO-4217 currencies; [EGP] remains first and default across R1/R2 contracts. */
@Serializable
public enum class Currency(public val fractionDigits: Int) {
    EGP(2),
    USD(2),
    EUR(2),
    GBP(2),
    SAR(2),
    AED(2),
    QAR(2),
    KWD(3),
    BHD(3),
    OMR(3),
    JOD(3),
}

/** Posted money. Exact intermediate arithmetic must precede this bounded boundary. */
@Serializable
public data class Money(
    public val currency: Currency,
    @Serializable(with = MinorUnitsSerializer::class)
    public val minor: Long,
) {
    public operator fun plus(other: Money): Money {
        require(currency == other.currency) { "Currency mismatch" }
        val r = minor + other.minor
        if (((minor xor r) and (other.minor xor r)) < 0L) throw ArithmeticException("Money overflow")
        return copy(minor = r)
    }

    public operator fun minus(other: Money): Money {
        require(currency == other.currency) { "Currency mismatch" }
        val r = minor - other.minor
        if (((minor xor other.minor) and (minor xor r)) < 0L) throw ArithmeticException("Money overflow")
        return copy(minor = r)
    }

    public operator fun unaryMinus(): Money {
        if (minor == Long.MIN_VALUE) throw ArithmeticException("Money overflow")
        return copy(minor = -minor)
    }
}

/** Canonical decimal-string JSON, never an IEEE-754 number or exponent. */
public object MinorUnitsSerializer : KSerializer<Long> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("MinorUnits", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Long): Unit = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): Long {
        val text = decoder.strictScalarString("Minor units", 20)
        if (!isCanonicalInteger(text)) {
            throw SerializationException("Minor units must be a canonical signed integer string")
        }
        return text.toLongOrNull() ?: throw SerializationException("Minor units exceed signed 64-bit bounds")
    }

    private fun isCanonicalInteger(text: String): Boolean {
        val len = text.length
        if (len == 0) return false
        if (len == 1) return text[0] in '0'..'9'
        val start = if (text[0] == '-') 1 else 0
        val digits = len - start
        if (digits !in 1..19) return false
        if (text[start] !in '1'..'9') return false
        for (i in start + 1 until len) {
            if (text[i] !in '0'..'9') return false
        }
        return true
    }
}
