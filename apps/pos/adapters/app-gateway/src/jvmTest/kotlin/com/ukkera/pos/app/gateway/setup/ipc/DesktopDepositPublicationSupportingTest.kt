package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.LocalCompanyContainerDepositDraft
import com.ukkera.pos.app.LocalCompanyFoodOutputSkuDraft
import com.ukkera.pos.app.LocalCompanyIngredientSkuDraft
import com.ukkera.pos.app.LocalCompanyPriceTaxInclusion
import com.ukkera.pos.app.LocalCompanySkuDraft
import com.ukkera.pos.app.LocalCompanySkuPreview
import com.ukkera.pos.app.LocalCompanyStockTracking
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Reviewer-specified DP208 observations v1.0.0. Supporting only. */
class DesktopDepositPublicationSupportingTest {
    @Test
    fun draftAndPreviewCarryExactTermsThroughDesktopData() {
        val draft = syntheticDepositPublicationDraft()
        val preview = legacyPreview().copy(containerDeposit = syntheticDepositTerms)
        val draftRoundTrip = assertIs<LocalCompanySkuDraft>(
            DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(draft)))
        val previewRoundTrip = assertIs<LocalCompanySkuPreview>(
            DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(preview)))
        assertEquals(draft, draftRoundTrip)
        assertEquals(preview, previewRoundTrip)
        assertEquals(syntheticDepositTerms, draftRoundTrip.containerDeposit)
        assertEquals(syntheticDepositTerms, previewRoundTrip.containerDeposit)
    }

    @Test
    fun legacyDataRetainsItsExactBytesAndRefusesMalformedExtensions() {
        val draft = assertIs<LocalCompanySkuDraft>(DesktopMasterEmployeeData.decode(Json.parseToJsonElement(LEGACY_DRAFT)))
        val preview = assertIs<LocalCompanySkuPreview>(DesktopMasterEmployeeData.decode(Json.parseToJsonElement(LEGACY_PREVIEW)))
        assertEquals(syntheticDepositPublicationDraft().copy(containerDeposit = null), draft)
        assertEquals(legacyPreview(), preview)
        assertNull(draft.containerDeposit)
        assertNull(preview.containerDeposit)
        assertEquals(LEGACY_DRAFT, DesktopMasterEmployeeData.encode(draft).toString())
        assertEquals(LEGACY_PREVIEW, DesktopMasterEmployeeData.encode(preview).toString())

        for (encoded in listOf(LEGACY_DRAFT, LEGACY_PREVIEW)) {
            val legacy = Json.parseToJsonElement(encoded).jsonArray
            assertFails { DesktopMasterEmployeeData.decode(JsonArray(legacy + JsonNull)) }
            assertFails {
                val missingMapping = Json.parseToJsonElement("""[363,[4,100],[356,[1,"00000000-0000-4000-8000-000000000010"]]]""")
                DesktopMasterEmployeeData.decode(JsonArray(legacy + missingMapping))
            }
            assertFails {
                val complete = DesktopMasterEmployeeData.encode(syntheticDepositTerms)
                DesktopMasterEmployeeData.decode(JsonArray(legacy + complete + JsonNull))
            }
        }
    }

    @Test
    fun publicDraftRefusesInvalidTermsAndIncompatibleSkuKinds() {
        val draft = syntheticDepositPublicationDraft()
        assertFailsWith<IllegalArgumentException> {
            syntheticDepositTerms.copy(amountPerContainer = Money(Currency.EGP, 0))
        }
        assertFailsWith<IllegalArgumentException> {
            syntheticDepositTerms.copy(amountPerContainer = Money(Currency.EGP, -100))
        }
        assertFailsWith<IllegalArgumentException> { draft.copy(quantityScale = 1) }
        assertFailsWith<IllegalArgumentException> { draft.copy(tracking = LocalCompanyStockTracking.LOT) }
        assertFailsWith<IllegalArgumentException> { draft.copy(tracking = LocalCompanyStockTracking.SERIAL) }
        assertFailsWith<IllegalArgumentException> { LocalCompanyIngredientSkuDraft(draft) }
        assertFailsWith<IllegalArgumentException> { LocalCompanyFoodOutputSkuDraft(draft.copy(canPurchase = false)) }
    }

    private fun legacyPreview() = LocalCompanySkuPreview(
        id(3), id(4), id(5), id(8), Revision(1), Revision(1), "Synthetic", "اختبار", "TEST", emptyList(),
        "1", "SYNTHETIC_ZERO", "0", LocalCompanyPriceTaxInclusion.EXCLUDED, id(13), id(12),
        UtcInstant.parseCanonical("2026-11-14T00:00:00Z"), true, 0, LocalCompanyStockTracking.QUANTITY, false,
    )

    private companion object {
        // The exact shape of both legacy values at 2351d965, with no extension field.
        const val LEGACY_DRAFT =
            """[145,[356,[1,"00000000-0000-4000-8000-000000000003"]],[356,[1,"00000000-0000-4000-8000-000000000004"]],[356,[1,"00000000-0000-4000-8000-000000000005"]],""" +
            """[356,[1,"00000000-0000-4000-8000-000000000008"]],[356,[1,"00000000-0000-4000-8000-000000000012"]],[356,[1,"00000000-0000-4000-8000-000000000013"]],[1,"Synthetic"],""" +
            """[1,"اختبار"],[1,"TEST"],[5],[1,"1"],""" +
            """[1,"SYNTHETIC_ZERO"],[1,"0"],[140,[1,"EXCLUDED"]],[2,true],""" +
            """[3,0],[148,[1,"QUANTITY"]],[2,false],null,""" +
            """null,[5],null,[5]]"""
        const val LEGACY_PREVIEW =
            """[147,[356,[1,"00000000-0000-4000-8000-000000000003"]],[356,[1,"00000000-0000-4000-8000-000000000004"]],[356,[1,"00000000-0000-4000-8000-000000000005"]],""" +
            """[356,[1,"00000000-0000-4000-8000-000000000008"]],[360,[4,1]],[360,[4,1]],[1,"Synthetic"],""" +
            """[1,"اختبار"],[1,"TEST"],[5],[1,"1"],""" +
            """[1,"SYNTHETIC_ZERO"],[1,"0"],[140,[1,"EXCLUDED"]],[356,[1,"00000000-0000-4000-8000-000000000013"]],""" +
            """[356,[1,"00000000-0000-4000-8000-000000000012"]],[362,[1,"2026-11-14T00:00:00Z"]],[2,true],[3,0],""" +
            """[148,[1,"QUANTITY"]],[2,false],[146,[1,"RETAIL"]],[2,true],""" +
            """null,null,[5],null,""" +
            """null]"""
    }
}

private fun id(number: Int) = DomainId("00000000-0000-4000-8000-${number.toString().padStart(12, '0')}")

internal val syntheticDepositTerms = LocalCompanyContainerDepositDraft(Money(Currency.EGP, 100), id(10), id(11))

internal fun syntheticDepositPublicationDraft() = LocalCompanySkuDraft(
    id(3), id(4), id(5), id(8), id(12), id(13), "Synthetic", "اختبار", "TEST", emptyList(),
    "1", "SYNTHETIC_ZERO", "0", LocalCompanyPriceTaxInclusion.EXCLUDED, canPurchase = true,
    containerDeposit = syntheticDepositTerms,
)
