package com.ukkera.pos.catalog.store

import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.sales.store.LocalSalesChannel
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant
import kotlin.concurrent.Volatile

@Volatile
private var catalogCheckoutCodecsWarmed: Boolean = false

/**
 * Lean pure in-memory JVM warmup exercising catalog configuration, retail return promise, and
 * return-rights publication codecs once per process on operational open. Performs zero DB/file
 * IO, zero mutation, and retains no authority or business state.
 */
internal fun warmCatalogCheckoutCodecs() {
    if (catalogCheckoutCodecsWarmed) return
    catalogCheckoutCodecsWarmed = true
    val id1 = DomainId("019ad62c-d830-7000-8000-000000000501")
    val id2 = DomainId("019ad62c-d830-7000-8000-000000000502")
    val id3 = DomainId("019ad62c-d830-7000-8000-000000000503")
    val id4 = DomainId("019ad62c-d830-7000-8000-000000000504")
    val id5 = DomainId("019ad62c-d830-7000-8000-000000000505")
    val op1 = OperationId(id1.value)
    val scope = BranchScope(id1, id2, id3)
    val company = CompanyScope(id1, id2)
    val at = UtcInstant.parseCanonical("2026-08-01T08:00:00Z")
    val sigHex = "0".repeat(128)
    val names = LocalNamesV1("Warm Item", "عنصر تجريبي")
    val promise = LocalRetailReturnPromiseV1(
        policyId = id4,
        policyRevision = Revision(1),
        categoryCode = "clothing",
        englishTerms = "14-day receipt return window.",
        arabicTerms = "مهلة استرجاع ١٤ يوماً.",
        changeOfMindReceiptWindowDays = 14,
        defectiveReceiptWindowDays = 30,
        defectiveResolutionDays = 7,
    )
    val price = LocalPriceV1(
        ruleId = id5,
        revision = Revision(1),
        channel = "COUNTER",
        priority = 10,
        minimumQuantity = Quantity(id3, 1, 0),
        maximumQuantityExclusive = null,
        effectiveFrom = at,
        effectiveUntil = null,
        unitPrice = UnitPrice(Currency.EGP, ExactDecimal.parse("100.00")),
        inclusion = TaxInclusion.EXCLUSIVE,
        tax = TaxSnapshot(id4, Revision(1), "STANDARD_VAT", PercentageRate.parse("14")),
    )
    val sku = LocalPublishedSkuV1(
        company = company,
        publicationId = id1,
        skuId = id2,
        productId = id3,
        catalogRevision = Revision(1),
        skuRevision = Revision(1),
        names = names,
        code = "WARM-SKU-1",
        barcodes = listOf("6221000000011"),
        baseUnitId = id3,
        quantityScale = 0,
        tracking = LocalTrackingV1.QUANTITY,
        fulfillment = LocalFulfillmentV1.RETAIL,
        requiresExpiry = false,
        canPurchase = true,
        canSell = true,
        active = true,
        conversions = emptyList(),
        prices = listOf(price),
        returnPromise = promise,
    )
    val signedSku = LocalSignedSkuV1(sku, id4, sigHex)
    val records = listOf(
        ConfigurationRecord(scope, LocalConfigurationProfile.SKU, id2, Revision(1), ConfigurationBody.Sku(signedSku), id5, Revision(1), at),
        ConfigurationRecord(scope, LocalConfigurationProfile.WAREHOUSE, id3, Revision(1), ConfigurationBody.Warehouse(LocalWarehouseV1(id3, names, true)), id5, Revision(1), at),
        ConfigurationRecord(scope, LocalConfigurationProfile.SALES_ROUTE, id4, Revision(1), ConfigurationBody.SalesRoute(LocalSalesRouteV1(id4, LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, id3, true)), id5, Revision(1), at),
        ConfigurationRecord(scope, LocalConfigurationProfile.TENDER, id5, Revision(1), ConfigurationBody.ExternalTender(LocalTenderV1(id5, names, LocalExternalTenderKindV1.CARD, true, true, true)), id5, Revision(1), at),
    )
    val policy = LocalPublishedReturnRightsPolicy(
        company = company,
        publicationId = id1,
        policyId = id4,
        revision = Revision(1),
        jurisdictionCode = "EG",
        legalSourceUri = "https://example.com/egypt-return-rights",
        legalSourceAccessDate = "2026-08-01",
        rules = listOf(
            LocalReturnRightsRule("clothing", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, 14, null, null),
            LocalReturnRightsRule("clothing", LocalReturnRightsReason.DEFECTIVE_OR_DAMAGED, LocalReturnRightsTreatment.RECEIPT_WINDOW, 30, 7, null),
        ),
        continuingRightsEnglish = "Statutory rights remain in force.",
        continuingRightsArabic = "الحقوق القانونية محفوظة.",
    )
    val signedPolicy = LocalSignedReturnRightsPolicy(policy, id4, sigHex)
    val signedPolicyText = LocalReturnRightsPublicationCodec.signedPublication(signedPolicy)
    val activatedPolicy = LocalActivatedReturnRightsPolicyV1(
        scope = scope,
        reference = returnRightsReference(signedPolicy),
        signedPublication = signedPolicyText,
        activeRevision = Revision(1),
        operationId = op1,
        actorId = id5,
        permissionPolicyRevision = Revision(1),
        recordedAt = at,
    )
    repeat(32) {
        for (record in records) {
            decodeValue(encodeValue(record, ConfigurationRecord.serializer()), ConfigurationRecord.serializer())
        }
        LocalConfigurationCodec.canonicalPublication(sku)
        returnPromiseDescriptor(promise)
        LocalReturnRightsPublicationCodec.decodeSignedPublication(LocalReturnRightsPublicationCodec.signedPublication(signedPolicy))
        LocalReturnRightsPublicationCodec.decodeCanonicalPublication(LocalReturnRightsPublicationCodec.canonicalPublication(policy))
        decodeValue(encodeValue(activatedPolicy, LocalActivatedReturnRightsPolicyV1.serializer()), LocalActivatedReturnRightsPolicyV1.serializer())
    }
}
