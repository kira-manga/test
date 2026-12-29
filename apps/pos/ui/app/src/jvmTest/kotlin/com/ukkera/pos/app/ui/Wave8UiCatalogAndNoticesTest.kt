package com.ukkera.pos.app.ui

import com.ukkera.pos.app.LocalCompanyPriceTaxInclusion
import com.ukkera.pos.app.LocalCompanyStockTracking
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 8 regression tests covering:
 * - [PosUiNoticeCodes] distinct food/remote/catalog/cashier codes, idempotent single-code formatting, and telemetry hook
 * - [isValidQuickPrice] exact-decimal validation, [isValidQuickSkuCode] / [isValidQuickBarcodes] separation
 * - [CompanySkuEditor.missingReasons] complete 1:1 parity with [CompanySkuEditor.complete] across basic & advanced rules
 */
class Wave8UiCatalogAndNoticesTest {
    @Test
    fun everyLocalServiceProblemMapsToDistinctFormattedPosCodeWithoutDoubleNesting() {
        val codePattern = Regex("^POS-[A-Z]{2,5}-\\d{2}$")
        for (problem in LocalServiceProblem.entries) {
            val localCode = PosUiNoticeCodes.codeFor(problem, remoteMasterClient = false)
            val remoteCode = PosUiNoticeCodes.codeFor(problem, remoteMasterClient = true)
            assertTrue(codePattern.matches(localCode), "Invalid local code $localCode for $problem")
            assertTrue(codePattern.matches(remoteCode), "Invalid remote code $remoteCode for $problem")

            val formatted = PosUiNoticeCodes.format("Plain message.", localCode)
            assertEquals("Plain message. [$localCode]", formatted)
            // Idempotent when the same or another POS code is already appended (never double-codes)
            assertEquals(formatted, PosUiNoticeCodes.format(formatted, localCode))
            assertEquals(formatted, PosUiNoticeCodes.format(formatted, PosUiNoticeCodes.SET_RESULT_UNAVAILABLE))
        }
        // Distinct remote disconnect vs remote storage-uncertain codes
        assertEquals(
            PosUiNoticeCodes.NET_DISCONNECTED_FROM_MASTER,
            PosUiNoticeCodes.codeFor(LocalServiceProblem.UNAVAILABLE, remoteMasterClient = true),
        )
        assertEquals(
            PosUiNoticeCodes.NET_REMOTE_STORAGE_UNCERTAIN,
            PosUiNoticeCodes.codeFor(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = true),
        )
        assertNotEquals(
            PosUiNoticeCodes.codeFor(LocalServiceProblem.UNAVAILABLE, remoteMasterClient = true),
            PosUiNoticeCodes.codeFor(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = true),
        )
        // Distinct food failure codes (all 4 unique)
        val foodCodes = listOf(
            PosUiNoticeCodes.codeFor(LocalServiceProblem.FOOD_TARGET_UNAVAILABLE),
            PosUiNoticeCodes.codeFor(LocalServiceProblem.FOOD_CAPACITY_REQUIRED),
            PosUiNoticeCodes.codeFor(LocalServiceProblem.FOOD_NOT_PRECOLLECTION),
            PosUiNoticeCodes.codeFor(LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED),
        )
        assertEquals(4, foodCodes.toSet().size)
    }

    @Test
    fun quickAddValidatesExactDecimalPriceAndDistinguishesInvalidSkuOrBarcode() {
        assertEquals("25", normalizeQuickPriceInput(" 25 "))
        assertEquals("12.50", normalizeQuickPriceInput("12,50"))
        assertTrue(isValidQuickPrice("25"))
        assertTrue(isValidQuickPrice("12.50"))
        assertTrue(isValidQuickPrice("12,50"))
        assertTrue(isValidQuickPrice("0.25"))
        assertFalse(isValidQuickPrice(""))
        assertFalse(isValidQuickPrice("0"))
        assertFalse(isValidQuickPrice("0.00"))
        assertFalse(isValidQuickPrice("-5"))
        assertFalse(isValidQuickPrice("01.50"))
        assertFalse(isValidQuickPrice("1e3"))
        assertFalse(isValidQuickPrice("1.23456"))
        assertFalse(isValidQuickPrice("abc"))

        // SKU / barcode validation rejects spaces and non-ASCII characters separately from price
        assertTrue(isValidQuickSkuCode(""))
        assertTrue(isValidQuickSkuCode("WATER-500ML"))
        assertFalse(isValidQuickSkuCode("WATER 500"))
        assertFalse(isValidQuickSkuCode("منتج1"))
        assertTrue(isValidQuickBarcodes("6221234567890, 6229876543210"))
        assertFalse(isValidQuickBarcodes("622 123 456"))

        val companyId = DomainId.random()
        val draftWithComma = buildQuickProductSkuDraft(
            englishName = "Mineral Water",
            arabicName = "",
            sellingPriceEgp = "12,50",
            skuCodeInput = "",
            barcodeInput = "",
            baseUnitCode = "EA",
            unitDimension = UnitDimension.COUNT,
            quantityScale = 0,
            taxCategory = "VAT_STANDARD",
            taxPercent = "14",
            taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            canPurchase = true,
            companyId = companyId,
        )
        assertNotNull(draftWithComma)
        assertEquals("12.50", draftWithComma.unitPriceEgp)

        val draftWithZeroPrice = buildQuickProductSkuDraft(
            englishName = "Mineral Water",
            arabicName = "",
            sellingPriceEgp = "0",
            skuCodeInput = "",
            barcodeInput = "",
            baseUnitCode = "EA",
            unitDimension = UnitDimension.COUNT,
            quantityScale = 0,
            taxCategory = "VAT_STANDARD",
            taxPercent = "14",
            taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            canPurchase = true,
            companyId = companyId,
        )
        assertNull(draftWithZeroPrice)
    }

    @Test
    fun detailedFormMissingReasonsMatchesCompleteAcrossBasicAndAdvancedRules() {
        val unitId = DomainId.random()
        val baseValid = CompanySkuEditor(
            englishName = "Sparkling Water",
            code = "SPK-01",
            price = "15.00",
            taxCategory = "VAT_STANDARD",
            taxPercent = "14",
            inclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            taxConfirmed = true,
            baseUnitId = unitId,
            baseUnitIdentity = unitId.value,
            baseUnitCode = "EA",
            unitDimension = UnitDimension.COUNT,
            baseMaximumScale = 0,
            quantityScale = 0,
            canPurchase = true,
        )
        assertTrue(baseValid.complete)
        assertTrue(baseValid.missingReasons().isEmpty())

        // Enabling pack conversion without filling pack details must explain PACK_CONVERSION
        val incompletePack = baseValid.copy(packEnabled = true)
        assertFalse(incompletePack.complete)
        assertTrue(CompanySkuValidationIssue.PACK_CONVERSION in incompletePack.missingReasons())

        // Enabling expiry without LOT tracking must explain EXPIRY
        val invalidExpiry = baseValid.copy(requiresExpiry = true, tracking = LocalCompanyStockTracking.QUANTITY)
        assertFalse(invalidExpiry.complete)
        assertTrue(CompanySkuValidationIssue.EXPIRY in invalidExpiry.missingReasons())

        // Enabling return promise without terms must explain RETURN_PROMISE
        val incompleteReturns = baseValid.copy(returnPromiseEnabled = true)
        assertFalse(incompleteReturns.complete)
        assertTrue(CompanySkuValidationIssue.RETURN_PROMISE in incompleteReturns.missingReasons())

        // Food output template with canPurchase=true must explain TEMPLATE_RULES
        val invalidFoodOutput = baseValid.copy(template = CompanySkuTemplate.FOOD_OUTPUT, canPurchase = true)
        assertFalse(invalidFoodOutput.complete)
        assertTrue(CompanySkuValidationIssue.TEMPLATE_RULES in invalidFoodOutput.missingReasons())

        // Malformed price (leading zero 01.50), SKU with space, and negative tax must explain exact field
        val leadingZeroPrice = baseValid.copy(price = "01.50")
        assertFalse(leadingZeroPrice.complete)
        assertTrue(CompanySkuValidationIssue.PRICE in leadingZeroPrice.missingReasons())

        val invalidSku = baseValid.copy(code = "BAD SKU")
        assertFalse(invalidSku.complete)
        assertTrue(CompanySkuValidationIssue.SKU_CODE in invalidSku.missingReasons())

        val negativeTax = baseValid.copy(taxPercent = "-5")
        assertFalse(negativeTax.complete)
        assertTrue(CompanySkuValidationIssue.TAX in negativeTax.missingReasons())

        // Arabic-Indic SKU digits normalize cleanly in both missingReasons() and toDraft()
        val arabicDigitsSku = baseValid.copy(code = " ١٢٣ ")
        assertTrue(arabicDigitsSku.complete)
        assertEquals("123", assertNotNull(arabicDigitsSku.toDraft()).code)

        // Zero-priced INGREDIENT, 8-decimal price, and 80-char printable ASCII SKU must stay valid
        val zeroIngredient = baseValid.copy(
            template = CompanySkuTemplate.INGREDIENT,
            price = "0",
            code = "ING-" + "A".repeat(76),
        )
        assertTrue(zeroIngredient.complete)
        assertNotNull(zeroIngredient.toDraft())

        val eightDecimalPrice = baseValid.copy(price = "12.12345678", taxPercent = "14.12345678")
        assertTrue(eightDecimalPrice.complete)
        assertNotNull(eightDecimalPrice.toDraft())
    }

    @Test
    fun noticeTelemetryHookInstallsAndReceivesDisplayedNotices() {
        installPosNoticeTelemetry()
        val hook = assertNotNull(PosNoticeTelemetry.onNoticeDisplayed)
        // Must execute cleanly without throwing on valid warning/error payloads
        hook.invoke(PosUiNoticeCodes.CAT_PENDING_ACTION_BLOCKS, "WARN", "catalog.quick_add", "")
        hook.invoke(PosUiNoticeCodes.CSH_PAYMENT_RECOVERY, "ERROR", "cashier.register.recovery", "")
    }
}
