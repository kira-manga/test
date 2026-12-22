package com.ukkera.pos.app.ui

import com.ukkera.pos.app.LocalCompanyPriceTaxInclusion
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.types.DomainId
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickAddProductLogicTest {

    @Test
    fun suggestQuickSkuCodeGeneratesCleanAsciiFromEnglishOrFallbackForArabicOnly() {
        val id = DomainId("11111111-1111-4111-8111-11111111abcd")
        assertEquals("ICED-LATTE-ABCD", suggestQuickSkuCode("Iced Latte!", "", id))
        assertEquals("PRD-ABCD", suggestQuickSkuCode("", "قهوة تركي", id))
    }

    @Test
    fun buildQuickProductSkuDraftProducesValidDraftWithAutoSkuAndBarcodes() {
        val draft = buildQuickProductSkuDraft(
            englishName = "Sparkling Water 500ml",
            arabicName = "مياه فوارة ٥٠٠ مل",
            sellingPriceEgp = "25.50",
            skuCodeInput = "",
            barcodeInput = "6221000012345, 6221000012346",
            baseUnitCode = "EA",
            unitDimension = UnitDimension.COUNT,
            quantityScale = 0,
            taxCategory = "VAT_STANDARD",
            taxPercent = "14",
            taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            canPurchase = true,
        )
        assertNotNull(draft)
        assertTrue(draft.code.startsWith("SPARKLING-WA-"))
        assertEquals(listOf("6221000012345", "6221000012346"), draft.barcodes)
        assertEquals("25.50", draft.unitPriceEgp)
        assertEquals(0, draft.quantityScale)
        assertTrue(draft.canPurchase)
    }

    @Test
    fun buildQuickProductSkuDraftSupportsArabicOnlyAndRejectsInvalidPrice() {
        val arabicOnly = buildQuickProductSkuDraft(
            englishName = "",
            arabicName = "شاي بالنعناع",
            sellingPriceEgp = "15",
            skuCodeInput = "",
            barcodeInput = "",
            baseUnitCode = "EA",
            unitDimension = UnitDimension.COUNT,
            quantityScale = 0,
            taxCategory = "EXEMPT",
            taxPercent = "0",
            taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            canPurchase = false,
        )
        assertNotNull(arabicOnly)
        assertEquals("شاي بالنعناع", arabicOnly.englishName)
        assertEquals("شاي بالنعناع", arabicOnly.arabicName)
        assertTrue(arabicOnly.code.startsWith("PRD-"))

        val invalid = buildQuickProductSkuDraft(
            englishName = "Tea",
            arabicName = "",
            sellingPriceEgp = "-5",
            skuCodeInput = "",
            barcodeInput = "",
            baseUnitCode = "EA",
            unitDimension = UnitDimension.COUNT,
            quantityScale = 0,
            taxCategory = "VAT_STANDARD",
            taxPercent = "14",
            taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            canPurchase = true,
        )
        assertNull(invalid)
    }
}
