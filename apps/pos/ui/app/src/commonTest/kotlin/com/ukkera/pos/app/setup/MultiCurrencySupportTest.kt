package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalSetupConfigurationInput
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.formatLocalizedMoneyText
import com.ukkera.pos.app.ui.formatMoneyGrouped
import com.ukkera.pos.app.ui.isFormattedGroupedMoney
import com.ukkera.pos.app.ui.parseTrainingCash
import com.ukkera.pos.security.BranchRoleTemplateDefaultsV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NoMonetaryCeiling
import com.ukkera.pos.security.RequiredLimits
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MultiCurrencySupportTest {
    private val scope = BranchScope(
        DomainId("00000000-0000-4000-8000-000000000001"),
        DomainId("00000000-0000-4000-8000-000000000002"),
        DomainId("00000000-0000-4000-8000-000000000003"),
    )
    private val actor = DomainId("00000000-0000-4000-8000-000000000004")

    @Test
    fun appLanguageMoneyPreservesLegacyEgpByteForByteAndFormatsTwoAndThreeDecimalCurrencies() {
        // Legacy EGP outputs must remain byte-for-byte identical.
        assertEquals("\u2066120.50\u2069 EGP", AppLanguage.ENGLISH.money(Money(Currency.EGP, 12_050L)))
        assertEquals("\u2066١٢٠٫٥٠\u2069 ج.م", AppLanguage.ARABIC.money(Money(Currency.EGP, 12_050L)))
        assertEquals("\u2066-0.01\u2069 EGP", AppLanguage.ENGLISH.money(Money(Currency.EGP, -1L)))
        assertEquals("\u2066-92233720368547758.08\u2069 EGP", AppLanguage.ENGLISH.money(Money(Currency.EGP, Long.MIN_VALUE)))

        // 2-decimal currencies in English and Arabic.
        assertEquals("\u206645.99\u2069 USD", AppLanguage.ENGLISH.money(Money(Currency.USD, 4_599L)))
        assertEquals("\u2066٤٥٫٩٩\u2069 دولار", AppLanguage.ARABIC.money(Money(Currency.USD, 4_599L)))
        assertEquals("\u2066150.00\u2069 SAR", AppLanguage.ENGLISH.money(Money(Currency.SAR, 15_000L)))
        assertEquals("\u2066١٥٠٫٠٠\u2069 ر.س", AppLanguage.ARABIC.money(Money(Currency.SAR, 15_000L)))
        assertEquals("\u206675.25\u2069 AED", AppLanguage.ENGLISH.money(Money(Currency.AED, 7_525L)))
        assertEquals("\u2066٧٥٫٢٥\u2069 د.إ", AppLanguage.ARABIC.money(Money(Currency.AED, 7_525L)))
        assertEquals("\u206619.95\u2069 EUR", AppLanguage.ENGLISH.money(Money(Currency.EUR, 1_995L)))
        assertEquals("\u2066١٩٫٩٥\u2069 يورو", AppLanguage.ARABIC.money(Money(Currency.EUR, 1_995L)))
        assertEquals("\u20668.50\u2069 GBP", AppLanguage.ENGLISH.money(Money(Currency.GBP, 850L)))
        assertEquals("\u2066٨٫٥٠\u2069 جنيه إسترليني", AppLanguage.ARABIC.money(Money(Currency.GBP, 850L)))
        assertEquals("\u206610.00\u2069 QAR", AppLanguage.ENGLISH.money(Money(Currency.QAR, 1_000L)))
        assertEquals("\u2066١٠٫٠٠\u2069 ر.ق", AppLanguage.ARABIC.money(Money(Currency.QAR, 1_000L)))

        // 3-decimal currencies (KWD, BHD, OMR, JOD) in English and Arabic, including sub-unit and negative values.
        assertEquals("\u206612.345\u2069 KWD", AppLanguage.ENGLISH.money(Money(Currency.KWD, 12_345L)))
        assertEquals("\u2066١٢٫٣٤٥\u2069 د.ك", AppLanguage.ARABIC.money(Money(Currency.KWD, 12_345L)))
        assertEquals("\u20660.005\u2069 KWD", AppLanguage.ENGLISH.money(Money(Currency.KWD, 5L)))
        assertEquals("\u2066-0.001\u2069 JOD", AppLanguage.ENGLISH.money(Money(Currency.JOD, -1L)))
        assertEquals("\u2066٧٫٥٠٠\u2069 د.أ", AppLanguage.ARABIC.money(Money(Currency.JOD, 7_500L)))
        assertEquals("\u20663.250\u2069 BHD", AppLanguage.ENGLISH.money(Money(Currency.BHD, 3_250L)))
        assertEquals("\u2066٣٫٢٥٠\u2069 د.ب", AppLanguage.ARABIC.money(Money(Currency.BHD, 3_250L)))
        assertEquals("\u20661.050\u2069 OMR", AppLanguage.ENGLISH.money(Money(Currency.OMR, 1_050L)))
        assertEquals("\u2066١٫٠٥٠\u2069 ر.ع", AppLanguage.ARABIC.money(Money(Currency.OMR, 1_050L)))
        assertEquals("\u2066-9223372036854775.808\u2069 KWD", AppLanguage.ENGLISH.money(Money(Currency.KWD, Long.MIN_VALUE)))
    }

    @Test
    fun groupedMoneyFormattingAndParsingHandleTwoAndThreeDecimalCurrencies() {
        val groupedSarEn = formatMoneyGrouped(Money(Currency.SAR, 125_050L), AppLanguage.ENGLISH)
        assertEquals("\u20661,250.50\u2069\u00A0SAR", groupedSarEn)
        assertTrue(isFormattedGroupedMoney(groupedSarEn))

        val groupedKwdAr = formatMoneyGrouped(Money(Currency.KWD, 1_250_375L), AppLanguage.ARABIC)
        assertEquals("\u2066١٬٢٥٠٫٣٧٥\u2069\u00A0د.ك", groupedKwdAr)
        assertTrue(isFormattedGroupedMoney(groupedKwdAr))

        assertEquals(groupedKwdAr, formatLocalizedMoneyText("1,250.375 KWD", AppLanguage.ARABIC))
        // 3 fractional digits are rejected for a 2-decimal currency (returned unchanged).
        assertEquals("12.345 EGP", formatLocalizedMoneyText("12.345 EGP", AppLanguage.ENGLISH))

        assertEquals(12_345L, parseTrainingCash("12.345", Currency.KWD))
        assertEquals(12_345L, parseTrainingCash("١٢٫٣٤٥", Currency.KWD))
        assertNull(parseTrainingCash("12.3456", Currency.KWD))
        assertNull(parseTrainingCash("12.345", Currency.EGP))
    }

    @Test
    fun starterPermissionSetsDefaultToEgpAndParameterizeMultiCurrency() {
        val egpGrants = buildStarterPermissionSetGrants(
            preset = StarterPermissionSet.CASHIER,
            scope = scope,
            actor = actor,
            maximumMinor = 500_000L,
        )
        val egpMonetary = egpGrants.filter { it.permission.action.requiredLimits != RequiredLimits.NONE }
        assertTrue(egpMonetary.isNotEmpty())
        assertTrue(egpMonetary.all { it.limits.maximumAmount == Money(Currency.EGP, 500_000L) })

        val sarGrants = buildStarterPermissionSetGrants(
            preset = StarterPermissionSet.CASHIER,
            scope = scope,
            actor = actor,
            maximumMinor = 250_000L,
            currency = Currency.SAR,
        )
        val sarMonetary = sarGrants.filter { it.permission.action.requiredLimits != RequiredLimits.NONE }
        assertTrue(sarMonetary.all { it.limits.maximumAmount == Money(Currency.SAR, 250_000L) })

        val usdUnlimited = buildStarterPermissionSetGrants(
            preset = StarterPermissionSet.RETURNS_REFUNDS,
            scope = scope,
            actor = actor,
            noCeiling = true,
            currency = Currency.USD,
        )
        val usdMonetary = usdUnlimited.filter { it.permission.action.requiredLimits != RequiredLimits.NONE }
        assertTrue(usdMonetary.isNotEmpty())
        assertTrue(usdMonetary.all { it.limits.noMonetaryCeiling == NoMonetaryCeiling(Currency.USD) })

        val kwdGrants = buildStarterPermissionSetGrants(
            preset = StarterPermissionSet.CASHIER,
            scope = scope,
            actor = actor,
            maximumMinor = parseMajorAmountToMinor("100.500", Currency.KWD),
            currency = Currency.KWD,
        )
        val kwdMonetary = kwdGrants.filter { it.permission.action.requiredLimits != RequiredLimits.NONE }
        assertTrue(kwdMonetary.all { it.limits.maximumAmount == Money(Currency.KWD, 100_500L) })
    }

    @Test
    fun setupLimitsDraftDefaultsToEgpAndSupportsMajorAndMinorMultiCurrencyUnits() {
        // Default currency is EGP.
        val defaultMinor = SetupLimitsDraft(amount = "50000", percentage = "1500").value(humanFriendlyUnits = false)
        assertEquals(Money(Currency.EGP, 50_000L), defaultMinor.maximumAmount)
        assertEquals(1_500, defaultMinor.maximumPercentageBasisPoints)

        // SAR major units (2 decimals).
        val sarMajor = SetupLimitsDraft(amount = "1250.75", percentage = "10.5").value(
            humanFriendlyUnits = true,
            currency = Currency.SAR,
        )
        assertEquals(Money(Currency.SAR, 125_075L), sarMajor.maximumAmount)
        assertEquals(1_050, sarMajor.maximumPercentageBasisPoints)

        // USD no monetary ceiling.
        val usdNoCeiling = SetupLimitsDraft(unlimited = true).value(
            humanFriendlyUnits = true,
            currency = Currency.USD,
        )
        assertEquals(NoMonetaryCeiling(Currency.USD), usdNoCeiling.noMonetaryCeiling)
        assertNull(usdNoCeiling.maximumAmount)

        // KWD major units (3 decimals) and minor units.
        val kwdMajor = SetupLimitsDraft(amount = "50.125").value(
            humanFriendlyUnits = true,
            currency = Currency.KWD,
        )
        assertEquals(Money(Currency.KWD, 50_125L), kwdMajor.maximumAmount)
        val kwdMinor = SetupLimitsDraft(amount = "50125").value(
            humanFriendlyUnits = false,
            currency = Currency.KWD,
        )
        assertEquals(Money(Currency.KWD, 50_125L), kwdMinor.maximumAmount)

        // Excess decimal places beyond currency precision are rejected.
        assertFailsWith<IllegalArgumentException> {
            SetupLimitsDraft(amount = "10.123").value(humanFriendlyUnits = true, currency = Currency.SAR)
        }
        assertFailsWith<IllegalArgumentException> {
            SetupLimitsDraft(amount = "10.1234").value(humanFriendlyUnits = true, currency = Currency.KWD)
        }
    }

    @Test
    fun quickBranchSetupConfigurationAndRoleTemplatesAcceptMultiCurrencyWithEgpDefault() {
        val defaultQuick = LocalSetupQuickBranchInput(
            branchName = "Cairo Branch",
            ownerDisplayName = "Owner",
            ownerLogin = "owner",
        )
        assertEquals("EGP", defaultQuick.currencyCode)

        val kwdQuick = LocalSetupQuickBranchInput(
            branchName = "Kuwait Branch",
            currencyCode = Currency.KWD.name,
            ownerDisplayName = "Owner",
            ownerLogin = "owner",
        )
        assertEquals("KWD", kwdQuick.currencyCode)

        val sarConfig = LocalSetupConfigurationInput(
            expectedRevision = Revision(0),
            currencyCode = Currency.SAR.name,
            timeZone = "Asia/Riyadh",
            businessDayCutoffMinute = 0,
            legalName = "Synthetic Riyadh Store",
            taxRegistrationId = null,
            taxRegistrationAbsent = true,
        )
        assertEquals("SAR", sarConfig.currencyCode)
        assertFailsWith<IllegalArgumentException> {
            sarConfig.copy(currencyCode = "ZZZ")
        }

        val roleTemplate = BranchRoleTemplateDefaultsV1.cashierTemplate(
            templateId = DomainId.random(),
            currency = Currency.AED,
            defaultCollectionCeilingMinor = 200_000L,
        )
        assertTrue(roleTemplate.grants.any { it.maximumAmountCurrency == Currency.AED && it.maximumAmountMinor == 200_000L })
    }
}
