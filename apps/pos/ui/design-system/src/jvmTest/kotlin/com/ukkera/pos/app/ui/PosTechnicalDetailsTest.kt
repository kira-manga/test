package com.ukkera.pos.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PosTechnicalDetailsTest {

    @Test
    fun sanitizeDisplayTitleStripsStandaloneUuidAndReturnsFallback() {
        val uuid = "550e8400-e29b-41d4-a716-446655440000"
        assertTrue(containsRawTechnicalId(uuid))
        assertEquals("Cash Register", sanitizeDisplayTitle(uuid, "Cash Register"))
        assertEquals("السجل", sanitizeDisplayTitle(uuid.uppercase(), "السجل"))
        assertEquals("Order", sanitizeDisplayTitle("#$uuid", "Order"))
        assertEquals("Order", sanitizeDisplayTitle("\u2066$uuid\u2069", "Order"))
    }

    @Test
    fun sanitizeDisplayTitleStripsParenthesizedAndBracketedUuidsInEnglishAndArabic() {
        val uuid = "550e8400-e29b-41d4-a716-446655440000"

        assertEquals(
            "Main Register",
            sanitizeDisplayTitle("Main Register ($uuid)", "Register"),
        )
        assertEquals(
            "Main Register",
            sanitizeDisplayTitle("Main Register [$uuid]", "Register"),
        )
        assertEquals(
            "Main Register",
            sanitizeDisplayTitle("Main Register (#$uuid)", "Register"),
        )
        assertEquals(
            "الكاشير الرئيسي",
            sanitizeDisplayTitle("الكاشير الرئيسي ($uuid)", "الكاشير"),
        )
        assertEquals(
            "الكاشير الرئيسي",
            sanitizeDisplayTitle("الكاشير الرئيسي (\u2066$uuid\u2069)", "الكاشير"),
        )
        assertEquals(
            "Main Branch",
            sanitizeDisplayTitle("$uuid - Main Branch", "Branch"),
        )
        assertEquals(
            "Cashier",
            sanitizeDisplayTitle("Cashier · $uuid", "Cashier"),
        )
    }

    @Test
    fun sanitizeDisplayTitleStripsHexUuidPrefixAndTailSuffixes() {
        assertEquals("Catalog Release", sanitizeDisplayTitle("Catalog Release (#A1B2C3)", "Release"))
        assertEquals("Table 4", sanitizeDisplayTitle("Table 4 (550e8400)", "Table"))
        assertEquals("طاولة ٤", sanitizeDisplayTitle("طاولة ٤ (550e8400)", "طاولة"))
        assertEquals("طاولة ٤", sanitizeDisplayTitle("طاولة ٤ (\u2066#A1B2C3\u2069)", "طاولة"))
        assertEquals("Drawer", sanitizeDisplayTitle("Drawer [a1b2c3d4]", "Drawer"))
        assertEquals("Order", sanitizeDisplayTitle("Order #550e8400", "Order"))
        assertEquals("الطلب", sanitizeDisplayTitle("الطلب #a1b2c3d4", "الطلب"))
        assertEquals("Device", sanitizeDisplayTitle("Device …44665544", "Device"))
        assertEquals("Device", sanitizeDisplayTitle("Device (…a1b2c3d4)", "Device"))
        assertEquals("Device", sanitizeDisplayTitle("Device (550e8400…)", "Device"))
        assertEquals("Register", sanitizeDisplayTitle("Register - 550e8400", "Register"))
        assertEquals("Register", sanitizeDisplayTitle("Register 550e8400", "Register"))
        assertEquals("Branch", sanitizeDisplayTitle("Branch A1B2C3", "Branch"))
        assertEquals("Device", sanitizeDisplayTitle("550e8400", "Device"))
        assertEquals("Device", sanitizeDisplayTitle("#a1b2c3d4", "Device"))
        assertEquals("Device", sanitizeDisplayTitle("…55440000", "Device"))
        assertEquals("Device", sanitizeDisplayTitle("550e8400…", "Device"))
        assertEquals("Device", sanitizeDisplayTitle("(#A1B2C3)", "Device"))
        assertEquals("Device", sanitizeDisplayTitle("550e8400e29b41d4a716446655440000", "Device"))
    }

    @Test
    fun sanitizeDisplayTitlePreservesHumanProductNamesSkusReceiptsAmountsAndArabic() {
        val preservedSamples = listOf(
            "Espresso Double",
            "Cappuccino 250ml",
            "Classic Cotton Shirt (Black / M)",
            "Facade Paint 5L",
            "Decade Blend Beans",
            "SKU-1042",
            "SKU-550E8400",
            "RCP-550E8400",
            "ITEM-A1B2C3",
            "Order #1042",
            "Receipt #100234",
            "Order #S-1038",
            "Return #RC-19",
            "Delivery #DEL-88",
            "Barcode 6221000123456",
            "Dress (100234)",
            "Model A12345",
            "Sale: 1,250.50 EGP",
            "قهوة تركي ٢٥٠ جم",
            "الطلب #1042",
            "الإيصال ١٢٥٫٠٠ ج.م",
            "قميص قطني (أسود / متوسط)",
            "Table 4",
            "Shift #12",
            "Loading...",
        )

        for (sample in preservedSamples) {
            assertFalse(
                containsRawTechnicalId(sample),
                "Expected no technical ID detection for human label: '$sample'",
            )
            assertEquals(
                sample,
                sanitizeDisplayTitle(sample, "Fallback"),
                "Expected human label to be preserved untouched: '$sample'",
            )
        }
    }

    @Test
    fun sanitizeDisplayTitleReturnsFallbackForBlankInputAndCleansSeparators() {
        assertEquals("Untitled", sanitizeDisplayTitle("", "Untitled"))
        assertEquals("Untitled", sanitizeDisplayTitle("   ", "Untitled"))
        assertEquals("Check · Table 2", sanitizeDisplayTitle("Check · #550e8400 · Table 2", "Check"))
        assertEquals("Main Register", sanitizeDisplayTitle("Main Register (550e8400) #a1b2c3d4", "Register"))
    }

    @Test
    fun containsRawTechnicalIdDistinguishesTechnicalIdsFromHumanValues() {
        assertTrue(containsRawTechnicalId("550e8400-e29b-41d4-a716-446655440000"))
        assertTrue(containsRawTechnicalId("Register (550e8400-e29b-41d4-a716-446655440000)"))
        assertTrue(containsRawTechnicalId("Catalog (#A1B2C3)"))
        assertTrue(containsRawTechnicalId("Table 4 (550e8400)"))
        assertTrue(containsRawTechnicalId("Order #550e8400"))
        assertTrue(containsRawTechnicalId("Device …a1b2c3d4"))
        assertTrue(containsRawTechnicalId("Device 550e8400…"))
        assertTrue(containsRawTechnicalId("550e8400"))
        assertTrue(containsRawTechnicalId("550e8400e29b41d4a716446655440000"))

        assertFalse(containsRawTechnicalId(""))
        assertFalse(containsRawTechnicalId("   "))
        assertFalse(containsRawTechnicalId("Main Cash Register"))
        assertFalse(containsRawTechnicalId("الكاشير الرئيسي"))
        assertFalse(containsRawTechnicalId("Order #1042"))
        assertFalse(containsRawTechnicalId("Receipt #100234"))
        assertFalse(containsRawTechnicalId("SKU-550E8400"))
        assertFalse(containsRawTechnicalId("Barcode 6221000123456"))
        assertFalse(containsRawTechnicalId("Model A12345"))
        assertFalse(containsRawTechnicalId("12.50 EGP"))
    }

    @Test
    fun technicalDetailEntryDefaultsToMonospace() {
        val defaultEntry = PosTechnicalDetailEntry(label = "Order ID", value = "550e8400-e29b-41d4-a716-446655440000")
        assertTrue(defaultEntry.monospace)
        assertEquals("Order ID", defaultEntry.label)

        val textEntry = PosTechnicalDetailEntry(label = "Note", value = "Local master", monospace = false)
        assertFalse(textEntry.monospace)
    }
}
