package com.ukkera.pos.app.ui

import com.ukkera.pos.app.LocalCompanyContainerDepositDraft
import com.ukkera.pos.app.LocalCompanyPriceTaxInclusion
import com.ukkera.pos.app.LocalCompanyStockTracking
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Reviewer-specified DP208-03 editor slice. Supporting only. */
class CompanySkuDepositEditorSupportingTest {
    @Test
    fun acceptsExactDepositOnlyOnWholeCountRetailDrafts() {
        val syntheticDepositTerms = LocalCompanyContainerDepositDraft(Money(Currency.EGP, 100), id(10), id(11))
        val editor = CompanySkuEditor(
            publicationId = id(3), skuId = id(4), productId = id(5), baseUnitId = id(8),
            priceRuleId = id(12), taxPolicyId = id(13), englishName = "Synthetic", arabicName = "اختبار", code = "TEST",
            price = "1", taxCategory = "SYNTHETIC_ZERO", taxPercent = "0",
            inclusion = LocalCompanyPriceTaxInclusion.EXCLUDED, canPurchase = true, taxConfirmed = true,
            baseUnitCode = "EA", unitDimension = UnitDimension.COUNT, baseMaximumScale = 1,
            containerDepositEnabled = true, depositAmount = "1.00",
            depositLiabilityMappingId = syntheticDepositTerms.liabilityMappingId.value,
            depositTaxCategoryId = syntheticDepositTerms.taxCategoryId.value,
        )
        assertEquals(syntheticDepositTerms, assertNotNull(editor.toDraft()).containerDeposit)
        val invalid = listOf(
            editor.copy(depositAmount = "0"), editor.copy(depositAmount = "-1.00"),
            editor.copy(depositLiabilityMappingId = ""), editor.copy(depositTaxCategoryId = ""),
            editor.copy(depositLiabilityMappingId = "invalid"), editor.copy(depositTaxCategoryId = "invalid"),
            editor.copy(quantityScale = 1), editor.copy(unitDimension = UnitDimension.MASS),
            editor.copy(tracking = LocalCompanyStockTracking.LOT), editor.copy(tracking = LocalCompanyStockTracking.SERIAL),
            editor.copy(template = CompanySkuTemplate.INGREDIENT),
            editor.copy(template = CompanySkuTemplate.FOOD_OUTPUT, canPurchase = false),
        )
        invalid.forEach { assertNull(it.toDraft()) }
    }

    private fun id(number: Int) = DomainId("00000000-0000-4000-8000-${number.toString().padStart(12, '0')}")
}
