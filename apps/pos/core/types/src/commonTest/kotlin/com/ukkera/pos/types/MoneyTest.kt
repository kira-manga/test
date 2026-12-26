package com.ukkera.pos.types

import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MoneyTest {
    @Test
    fun postedMoneyUsesStringMinorUnitsIncludingSignedBoundaries() {
        for (minor in listOf(0L, 1L, -1L, 9_007_199_254_740_993L, Long.MAX_VALUE, Long.MIN_VALUE)) {
            val value = Money(Currency.EGP, minor)
            val wire = """{"currency":"EGP","minor":"$minor"}"""
            assertEquals(wire, Json.encodeToString(value))
            assertEquals(value, Json.decodeFromString<Money>(wire))
        }
    }

    @Test
    fun numbersAndOtherJsonTypesCannotMasqueradeAsMinorUnitStrings() {
        for (token in listOf("0", "123", "1.0", "1e3", "null", "true", "[]", "{}")) {
            assertFailsWith<SerializationException>(token) {
                Json.decodeFromString<Money>("""{"currency":"EGP","minor":$token}""")
            }
        }
    }

    @Test
    fun malformedNoncanonicalAndOutOfRangeMinorUnitsAreRejected() {
        val invalid = listOf("", "-0", "00", "01", "-01", "+1", "1.0", "1e2", " 1", "1 ",
            "١", "NaN", "Infinity", "9223372036854775808", "-9223372036854775809", "1".repeat(100))
        for (token in invalid) {
            assertFailsWith<SerializationException>(token) {
                Json.decodeFromString<Money>("""{"currency":"EGP","minor":"$token"}""")
            }
        }
    }

    @Test
    fun unrecognizedCurrencyIsRejectedRatherThanConverted() {
        assertFailsWith<SerializationException> {
            Json.decodeFromString<Money>("""{"currency":"ZZZ","minor":"1"}""")
        }
    }

    @Test
    fun multiCurrencyTwoAndThreeDecimalRoundTripsAndExactDecimalPostingAreExact() {
        val twoDecimal = listOf(Currency.EGP, Currency.USD, Currency.EUR, Currency.GBP, Currency.SAR, Currency.AED, Currency.QAR)
        for (currency in twoDecimal) {
            assertEquals(2, currency.fractionDigits, currency.name)
            val money = Money(currency, 12_345L)
            val wire = """{"currency":"${currency.name}","minor":"12345"}"""
            assertEquals(wire, Json.encodeToString(money), currency.name)
            assertEquals(money, Json.decodeFromString<Money>(wire), currency.name)
            assertEquals(money, ExactDecimal.parse("123.45").toFraction().toMoney(currency), currency.name)
            assertEquals(Money(currency, 12_346L), ExactDecimal.parse("123.455").toFraction().toMoney(currency), currency.name)
        }
        val threeDecimal = listOf(Currency.KWD, Currency.BHD, Currency.OMR, Currency.JOD)
        for (currency in threeDecimal) {
            assertEquals(3, currency.fractionDigits, currency.name)
            val money = Money(currency, 12_345L)
            val wire = """{"currency":"${currency.name}","minor":"12345"}"""
            assertEquals(wire, Json.encodeToString(money), currency.name)
            assertEquals(money, Json.decodeFromString<Money>(wire), currency.name)
            assertEquals(money, ExactDecimal.parse("12.345").toFraction().toMoney(currency), currency.name)
            assertEquals(Money(currency, 12_346L), ExactDecimal.parse("12.3455").toFraction().toMoney(currency), currency.name)
        }
        assertFailsWith<IllegalArgumentException> { Money(Currency.EGP, 100) + Money(Currency.USD, 100) }
        assertFailsWith<IllegalArgumentException> { Money(Currency.KWD, 1000) - Money(Currency.SAR, 1000) }
    }

    @Test
    fun additionSubtractionAndNegationAreExact() {
        val a = Money(Currency.EGP, 25_080)
        val b = Money(Currency.EGP, 2_508)
        assertEquals(22_572L, (a - b).minor)
        assertEquals(a, a - b + b)
        assertEquals(-2_508L, (-b).minor)
        assertEquals(Long.MIN_VALUE, (Money(Currency.EGP, Long.MIN_VALUE + 1) - Money(Currency.EGP, 1)).minor)
        assertEquals(Long.MAX_VALUE, (Money(Currency.EGP, Long.MAX_VALUE - 1) + Money(Currency.EGP, 1)).minor)
    }

    @Test
    fun postedOverflowIsNotWrapped() {
        assertFailsWith<ArithmeticException> { Money(Currency.EGP, Long.MAX_VALUE) + Money(Currency.EGP, 1) }
        assertFailsWith<ArithmeticException> { Money(Currency.EGP, Long.MIN_VALUE) - Money(Currency.EGP, 1) }
        assertFailsWith<ArithmeticException> { -Money(Currency.EGP, Long.MIN_VALUE) }
    }
}
