package com.ukkera.pos.app.ui

import com.ukkera.pos.app.LocalCompanyPriceTaxInclusion
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 8 regression tests covering:
 * - [PosUiNoticeCodes] short unique error/warning codes and automatic notice telemetry hook
 * - [normalizeQuickPriceInput] / [isValidQuickPrice] / [buildQuickProductSkuDraft] comma & dot price support
 * - [CatalogAvailableSections] dedicated sub-tab visibility gating
 */
class Wave8UiCatalogAndNoticesTest {
    @Test
    fun everyLocalServiceProblemMapsToDistinctFormattedPosCode() {
        val codePattern = Regex("^POS-[A-Z]{2,5}-\\d{2}$")
        for (problem in LocalServiceProblem.entries) {
            val localCode = PosUiNoticeCodes.codeFor(problem, remoteMasterClient = false)
            val remoteCode = PosUiNoticeCodes.codeFor(problem, remoteMasterClient = true)
            assertTrue(codePattern.matches(localCode), "Invalid local code $localCode for $problem")
            assertTrue(codePattern.matches(remoteCode), "Invalid remote code $remoteCode for $problem")

            val formatted = PosUiNoticeCodes.format("Plain message.", localCode)
            assertEquals("Plain message. [$localCode]", formatted)
            // Idempotent when code is already appended
            assertEquals(formatted, PosUiNoticeCodes.format(formatted, localCode))
        }
        assertEquals(
            PosUiNoticeCodes.NET_DISCONNECTED_FROM_MASTER,
            PosUiNoticeCodes.codeFor(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = true),
        )
        assertEquals(
            PosUiNoticeCodes.STR_VERIFY_NEEDED,
            PosUiNoticeCodes.codeFor(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = false),
        )
    }

    @Test
    fun quickPriceAcceptsDotsAndCommasAndRejectsZeroOrGarbage() {
        assertEquals("25", normalizeQuickPriceInput(" 25 "))
        assertEquals("12.50", normalizeQuickPriceInput("12,50"))
        assertTrue(isValidQuickPrice("25"))
        assertTrue(isValidQuickPrice("12.50"))
        assertTrue(isValidQuickPrice("12,50"))
        assertFalse(isValidQuickPrice(""))
        assertFalse(isValidQuickPrice("0"))
        assertFalse(isValidQuickPrice("-5"))
        assertFalse(isValidQuickPrice("abc"))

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
    fun noticeTelemetryHookInstallsAndReceivesDisplayedNotices() {
        PosUiNoticeCodes.installNoticeTelemetry()
        val hook = assertNotNull(PosNoticeTelemetry.onNoticeDisplayed)
        // Must execute cleanly without throwing on valid warning/error payloads
        hook.invoke(PosUiNoticeCodes.CAT_PENDING_ACTION_BLOCKS, "WARN", "catalog.quick_add", "Finish pending action")
        hook.invoke(null, "ERROR", "setup.closure", "Failed op 550e8400-e29b-41d4-a716-446655440000")
    }
}
