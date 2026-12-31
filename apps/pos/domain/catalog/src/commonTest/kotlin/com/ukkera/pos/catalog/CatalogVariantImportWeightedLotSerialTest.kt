package com.ukkera.pos.catalog

import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.types.Barcode
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitConversionRate
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CatalogVariantImportWeightedLotSerialTest {
    private val ean13Ns = CatalogBarcodeNamespace(cid(60), Code.exact("ean13-main"), BarcodeFormat.EAN_13)
    private val literalNs = CatalogBarcodeNamespace(cid(61), Code.exact("internal-code"), BarcodeFormat.EXACT_LITERAL)

    private fun ean13WithCheck(first12: String): String {
        require(first12.length == 12 && first12.all { it in '0'..'9' })
        var sum = 0
        for (i in 0 until 12) {
            val offsetFromRight = 11 - i
            sum += (first12[i] - '0') * if (offsetFromRight % 2 == 0) 3 else 1
        }
        val check = (10 - sum % 10) % 10
        return first12 + check.toString()
    }

    @Test
    fun variantMatrixPreviewAndBulkAdminPreserveIndependentSkusAndRejectCartesianBypass() {
        val sizeAxis = VariantAxis(cid(70), Code.exact("size"), listOf(Code.exact("S"), Code.exact("M"), Code.exact("L")))
        val colorAxis = VariantAxis(cid(71), Code.exact("color"), listOf(Code.exact("Black"), Code.exact("White")))
        val allowed = listOf(
            listOf(VariantValue(sizeAxis.id, Code.exact("S")), VariantValue(colorAxis.id, Code.exact("Black"))),
            listOf(VariantValue(sizeAxis.id, Code.exact("M")), VariantValue(colorAxis.id, Code.exact("Black"))),
            listOf(VariantValue(sizeAxis.id, Code.exact("L")), VariantValue(colorAxis.id, Code.exact("White"))),
        )
        val shirt = CatalogProduct(
            id = cid(101),
            revision = Revision(1),
            name = Code.exact("Cotton-Shirt"),
            categoryIds = listOf(CF.category.id),
            variantAxes = listOf(sizeAxis, colorAxis),
            allowedVariantCombinations = allowed,
        )
        val existingSmallBlack = CatalogSku(
            id = cid(201),
            revision = Revision(1),
            productId = shirt.id,
            key = Code.exact("SHIRT-S-BLK"),
            baseUnitId = CF.each.id,
            quantityScale = 0,
            capabilities = CF.retail,
            variantValues = allowed[0],
        )
        val def = CF.definition(
            units = listOf(CF.each),
            products = listOf(shirt),
            skus = listOf(existingSmallBlack),
            prices = listOf(CF.price(target = CatalogPriceTarget.Product(shirt.id), amount = "250")),
            namespaces = listOf(ean13Ns, literalNs),
            barcodes = listOf(
                CatalogBarcodeBinding(cid(601), Revision(1), ean13Ns.id, Barcode.exact(ean13WithCheck("001234567890")), existingSmallBlack.id, CF.each.id),
            ),
        )
        val catalog = CF.valid(def)
        val defaults = VariantInheritedDefaults(
            baseUnitId = CF.each.id,
            quantityScale = 0,
            capabilities = CF.retail,
            taxCategoryId = CF.tax.id,
            taxInclusion = CatalogTaxInclusion.INCLUSIVE,
            priceContext = CF.standard.reference,
            defaultUnitPrice = UnitPrice.parse(Currency.EGP, "250"),
        )

        // 1. Explicit non-Cartesian selection: 1 existing + 1 new allowed variant (L/White intentionally omitted)
        val newBarcode = Barcode.exact(ean13WithCheck("001234567891"))
        val previewRes = assertIs<VariantMatrixPreviewResult.Ready>(
            CatalogVariantMatrixPlanner.previewSelection(
                catalog = catalog,
                company = CF.company,
                productId = shirt.id,
                selections = listOf(
                    SelectedVariantRequest(existingSmallBlack.id, existingSmallBlack.key, allowed[0]),
                    SelectedVariantRequest(cid(202), Code.exact("SHIRT-M-BLK"), allowed[1], ean13Ns.id, newBarcode, UnitPrice.parse(Currency.EGP, "275")),
                ),
                defaults = defaults,
            ),
        )
        assertEquals(2, previewRes.preview.totalSelectedCount)
        assertEquals(1, previewRes.preview.existingActiveCount)
        assertEquals(1, previewRes.preview.newCount)
        assertEquals(0, previewRes.preview.existingArchivedCount)
        val newRow = previewRes.preview.rows.single { it.disposition == VariantPreviewDisposition.NEW_VARIANT_SKU }
        assertNotNull(newRow.draftedSku)
        assertEquals(cid(202), newRow.draftedSku.id)
        assertEquals("001234567891".take(12), newRow.barcode!!.original.take(12))

        // 2. Disallowed Cartesian combination (S/White not in allowedVariantCombinations) is rejected
        val disallowed = assertIs<VariantMatrixPreviewResult.Rejected>(
            CatalogVariantMatrixPlanner.previewSelection(
                catalog, CF.company, shirt.id,
                listOf(
                    SelectedVariantRequest(
                        cid(203), Code.exact("SHIRT-S-WHT"),
                        listOf(VariantValue(sizeAxis.id, Code.exact("S")), VariantValue(colorAxis.id, Code.exact("White"))),
                    ),
                ),
                defaults,
            ),
        )
        assertTrue(disallowed.issues.any { it.code == VariantAdminRejectionCode.COMBINATION_NOT_ALLOWED_BY_MATRIX })

        // 3. Attempting to overwrite an existing variant's SKU identity fails closed
        val mutatedIdentity = assertIs<VariantMatrixPreviewResult.Rejected>(
            CatalogVariantMatrixPlanner.previewSelection(
                catalog, CF.company, shirt.id,
                listOf(SelectedVariantRequest(cid(299), Code.exact("DIFFERENT-KEY"), allowed[0])),
                defaults,
            ),
        )
        assertTrue(mutatedIdentity.issues.any { it.code == VariantAdminRejectionCode.IMMUTABLE_EXISTING_SKU_IDENTITY })

        // 4. Bulk price, barcode, and clothing label plan on the validated catalog with both SKUs
        val skuM = newRow.draftedSku
        val catalogWithTwo = CF.valid(
            CF.definition(
                revision = Revision(2),
                units = listOf(CF.each),
                products = listOf(shirt),
                skus = listOf(existingSmallBlack, skuM),
                prices = listOf(CF.price(target = CatalogPriceTarget.Product(shirt.id), amount = "250")),
                namespaces = listOf(ean13Ns),
                barcodes = def.barcodes,
            ),
            previous = catalog,
        )
        val bulkPlan = assertIs<BulkVariantAdministrationResult.Planned>(
            CatalogVariantMatrixPlanner.planBulkAdministration(
                catalogWithTwo,
                BulkVariantAdministrationRequest(
                    company = CF.company,
                    productId = shirt.id,
                    skuIds = listOf(existingSmallBlack.id, skuM.id),
                    bulkUnitPrice = UnitPrice.parse(Currency.EGP, "299.50"),
                    priceContext = CF.standard.reference,
                    taxCategoryId = CF.tax.id,
                    effectiveFrom = CF.now,
                    barcodeAssignments = mapOf(skuM.id to (ean13Ns.id to newBarcode)),
                    generateClothingLabels = true,
                ),
            ),
        ).plan
        assertEquals(2, bulkPlan.priceUpdates.size)
        assertEquals(1, bulkPlan.barcodeUpdates.size)
        assertEquals(2, bulkPlan.clothingLabels.size)
        assertTrue(bulkPlan.clothingLabels.all { it.displayUnitPrice == UnitPrice.parse(Currency.EGP, "299.50") })
        assertTrue(bulkPlan.clothingLabels.any { it.skuId == skuM.id && it.variantSummary.contains("size: M") && it.variantSummary.contains("color: Black") })
    }

    @Test
    fun retrySafeCsvImportPreservesLeadingZerosUnaffectedRecordsAndRejectsConflictingRetry() {
        val existingSku = CF.sku(id = cid(200), productId = cid(100))
        val catalog = CF.valid(
            CF.definition(
                units = listOf(CF.each, CF.kg),
                products = listOf(CF.product(cid(100)), CF.product(cid(105))),
                skus = listOf(existingSku),
                namespaces = listOf(ean13Ns),
                barcodes = listOf(
                    CatalogBarcodeBinding(cid(610), Revision(1), ean13Ns.id, Barcode.exact(ean13WithCheck("000001111111")), existingSku.id, CF.each.id),
                ),
            ),
        )
        val b1 = ean13WithCheck("000002222222")
        val b2 = ean13WithCheck("000003333333")
        val csv = """
            sku_id,product_id,sku_key,product_name,base_unit,quantity_scale,tracking,fulfillment,unit_price_egp,barcode_namespace,barcode,measured,requires_expiry
            ${cid(210).value},${cid(105).value},000123-SKU,Olive-Oil,kg,3,LOT,RETAIL,145.50,ean13-main,$b1,true,true
            ${cid(211).value},${cid(105).value},000124-SKU,Olive-Oil,each,0,QUANTITY,RETAIL,55.00,ean13-main,$b2,false,false
        """.trimIndent()

        val importId = cid(700)
        val preview = CatalogCsvImporter.preview(importId, catalog, csv)
        assertTrue(preview.valid, "Expected valid CSV preview, got issues: ${preview.issues}")
        assertEquals(2, preview.acceptedRows.size)
        assertEquals(1, preview.unaffectedExistingSkuCount)
        assertEquals("000123-SKU", preview.acceptedRows[0].skuKey.original)
        assertEquals(b1, preview.acceptedRows[0].barcode!!.original)

        val opId = OperationId(cid(701).value)
        val firstApply = assertIs<CatalogCsvImportApplyResult.Applied>(
            CatalogCsvImporter.apply(catalog, preview, opId, CF.now, existingCheckpoint = null) { row, _ -> cid(750 + row) },
        )
        assertFalse(firstApply.idempotentReplay)
        assertEquals(2, firstApply.createdSkuIds.size)
        assertEquals(3, firstApply.resultingSkus.size) // 1 untouched existing + 2 imported
        assertTrue(firstApply.resultingSkus.any { it.id == existingSku.id })

        // Idempotent retry with same importId + same CSV digest returns exact checkpoint without duplicates
        val retryApply = assertIs<CatalogCsvImportApplyResult.Applied>(
            CatalogCsvImporter.apply(catalog, preview, opId, CF.now, existingCheckpoint = firstApply.checkpoint) { row, _ -> cid(780 + row) },
        )
        assertTrue(retryApply.idempotentReplay)
        assertEquals(firstApply.checkpoint, retryApply.checkpoint)

        // Reusing same importId with different CSV payload fails closed
        val tamperedCsv = csv.replace("145.50", "199.00")
        val tamperedPreview = CatalogCsvImporter.preview(importId, catalog, tamperedCsv)
        val conflict = assertIs<CatalogCsvImportApplyResult.Rejected>(
            CatalogCsvImporter.apply(catalog, tamperedPreview, opId, CF.now, existingCheckpoint = firstApply.checkpoint) { row, _ -> cid(790 + row) },
        )
        assertEquals(CatalogCsvImportApplyFailure.CONFLICTING_IMPORT_IDENTITY, conflict.reason)

        // Attempting to downgrade a tracked SKU into an untracked SERVICE fails closed
        val downgradeCsv = """
            sku_id,product_id,sku_key,product_name,base_unit,quantity_scale,tracking,fulfillment,unit_price_egp,barcode_namespace,barcode,measured,requires_expiry
            ${existingSku.id.value},${existingSku.productId.value},${existingSku.key.original},Product,each,0,NONE,SERVICE,100.00,,,false,false
        """.trimIndent()
        val downgradePreview = CatalogCsvImporter.preview(cid(702), catalog, downgradeCsv)
        assertFalse(downgradePreview.valid)
        assertTrue(downgradePreview.issues.any { it.code == CatalogCsvRowIssueCode.TRACKED_TO_UNTRACKED_SERVICE_FORBIDDEN })

        // Verify full 13-field mapping digest sensitivity, resultingProducts/resultingPrices emission,
        // non-sellable ingredient flag preservation, and invalid SERIAL/SERVICE capability rejection.
        val altMappingPreview = CatalogCsvImporter.preview(
            importId,
            catalog,
            csv,
            CatalogCsvColumnMapping(unitPriceColumn = "different_price_col"),
        )
        assertTrue(altMappingPreview.contentDigest != preview.contentDigest, "Changing any column mapping must change contentDigest")
        assertTrue(firstApply.resultingPrices.any { it.target == CatalogPriceTarget.Sku(cid(210)) && it.terms.unitPrice == UnitPrice.parse(Currency.EGP, "145.50") })
        assertTrue(firstApply.resultingProducts.any { it.id == cid(105) })

        val ingredientSku = CatalogSku(
            id = cid(215), revision = Revision(1), productId = cid(106), key = Code.exact("ING-FLOUR"),
            baseUnitId = CF.kg.id, quantityScale = 3,
            capabilities = CF.retail.copy(canSell = false, ingredient = true, measured = true),
        )
        val ingCatalog = CF.valid(
            CF.definition(
                units = listOf(CF.each, CF.kg),
                products = listOf(CF.product(cid(100)), CF.product(cid(106))),
                skus = listOf(existingSku, ingredientSku),
                namespaces = listOf(ean13Ns),
            ),
        )
        val ingCsv = """
            sku_id,product_id,sku_key,product_name,base_unit,quantity_scale,tracking,fulfillment,unit_price_egp,barcode_namespace,barcode,measured,requires_expiry
            ${ingredientSku.id.value},${ingredientSku.productId.value},ING-FLOUR,Flour,kg,3,QUANTITY,RETAIL,25.00,,,true,false
        """.trimIndent()
        val ingPreview = CatalogCsvImporter.preview(cid(703), ingCatalog, ingCsv)
        assertTrue(ingPreview.valid)
        val ingApplied = assertIs<CatalogCsvImportApplyResult.Applied>(
            CatalogCsvImporter.apply(ingCatalog, ingPreview, OperationId(cid(704).value), CF.now) { row, _ -> cid(760 + row) },
        )
        val updatedIng = ingApplied.resultingSkus.single { it.id == ingredientSku.id }
        assertFalse(updatedIng.capabilities.canSell, "Updating an existing non-sellable ingredient SKU must preserve canSell=false")

        val badSerialCsv = """
            sku_id,product_id,sku_key,product_name,base_unit,quantity_scale,tracking,fulfillment,unit_price_egp,barcode_namespace,barcode,measured,requires_expiry
            ${cid(216).value},${cid(100).value},SER-BAD,Phone,kg,3,SERIAL,RETAIL,5000.00,,,true,false
        """.trimIndent()
        val badSerialPreview = CatalogCsvImporter.preview(cid(705), ingCatalog, badSerialCsv)
        assertFalse(badSerialPreview.valid)
        assertTrue(badSerialPreview.issues.any { it.code == CatalogCsvRowIssueCode.INVALID_TRACKING })
    }

    @Test
    fun csvImportHardeningRejectsMalformedQuotesInvalidBooleansMissingTaxAndCheckpointMismatch() {
        val existingSku = CF.sku(id = cid(200), productId = cid(100))
        val catalog = CF.valid(
            CF.definition(
                units = listOf(CF.each, CF.kg),
                products = listOf(CF.product(cid(100)), CF.product(cid(105))),
                skus = listOf(existingSku),
                namespaces = listOf(ean13Ns),
            ),
        )
        val header = "sku_id,product_id,sku_key,product_name,base_unit,quantity_scale,tracking,fulfillment,unit_price_egp,barcode_namespace,barcode,measured,requires_expiry"

        // 1a. Unterminated quote at EOF & mid-field unescaped quote -> MALFORMED_CSV_ROW
        val unterminatedCsv = """
            $header
            ${cid(240).value},${cid(105).value},000240-SKU,"Olive-Oil,each,0,QUANTITY,RETAIL,50.00,,,false,false
        """.trimIndent()
        val unterminatedPreview = CatalogCsvImporter.preview(cid(720), catalog, unterminatedCsv)
        assertFalse(unterminatedPreview.valid)
        assertTrue(unterminatedPreview.issues.any { it.code == CatalogCsvRowIssueCode.MALFORMED_CSV_ROW })

        val midFieldQuoteCsv = """
            $header
            ${cid(241).value},${cid(105).value},000241-SKU,Olive"Oil,each,0,QUANTITY,RETAIL,50.00,,,false,false
        """.trimIndent()
        val midFieldQuotePreview = CatalogCsvImporter.preview(cid(721), catalog, midFieldQuoteCsv)
        assertFalse(midFieldQuotePreview.valid)
        assertTrue(midFieldQuotePreview.issues.any { it.code == CatalogCsvRowIssueCode.MALFORMED_CSV_ROW })

        val trailingAfterCloseQuoteCsv = """
            $header
            ${cid(242).value},${cid(105).value},000242-SKU,"Olive"Oil,each,0,QUANTITY,RETAIL,50.00,,,false,false
        """.trimIndent()
        val trailingPreview = CatalogCsvImporter.preview(cid(722), catalog, trailingAfterCloseQuoteCsv)
        assertFalse(trailingPreview.valid)
        assertTrue(trailingPreview.issues.any { it.code == CatalogCsvRowIssueCode.MALFORMED_CSV_ROW })

        // Valid RFC-4180 escaped quotes still parse cleanly.
        val validQuoted = CatalogCsvImporter.parseCsvTable("a,b\n\"hello \"\"world\"\"\",00123")
        assertEquals(listOf(listOf("a", "b"), listOf("hello \"world\"", "00123")), validQuoted)

        // 1b. Strict boolean parsing: typos like "ture" / "maybe" rejected with INVALID_BOOLEAN; 1/0/yes/no/blank accepted.
        val typoBooleanCsv = """
            $header
            ${cid(243).value},${cid(105).value},000243-SKU,Tea,each,0,QUANTITY,RETAIL,40.00,,,ture,maybe
        """.trimIndent()
        val typoBooleanPreview = CatalogCsvImporter.preview(cid(723), catalog, typoBooleanCsv)
        assertFalse(typoBooleanPreview.valid)
        assertEquals(2, typoBooleanPreview.issues.count { it.code == CatalogCsvRowIssueCode.INVALID_BOOLEAN })

        val validBooleanVariantsCsv = """
            $header
            ${cid(244).value},${cid(105).value},000244-SKU,Tea-A,kg,3,LOT,RETAIL,40.00,,,1,yes
            ${cid(245).value},${cid(105).value},000245-SKU,Tea-B,each,0,QUANTITY,RETAIL,45.00,,,no,0
            ${cid(246).value},${cid(105).value},000246-SKU,Tea-C,each,0,QUANTITY,RETAIL,50.00,,,,
        """.trimIndent()
        val validBoolPreview = CatalogCsvImporter.preview(cid(724), catalog, validBooleanVariantsCsv)
        assertTrue(validBoolPreview.valid, "Expected valid boolean variants, got ${validBoolPreview.issues}")
        assertTrue(validBoolPreview.acceptedRows[0].measured)
        assertTrue(validBoolPreview.acceptedRows[0].requiresExpiry)
        assertFalse(validBoolPreview.acceptedRows[1].measured)
        assertFalse(validBoolPreview.acceptedRows[1].requiresExpiry)
        assertFalse(validBoolPreview.acceptedRows[2].measured)
        assertFalse(validBoolPreview.acceptedRows[2].requiresExpiry)

        // 1c. Missing tax category in apply must fail closed instead of silently dropping prices.
        val noTaxCatalog = CF.valid(
            CF.definition(
                units = listOf(CF.each),
                products = listOf(CF.product(cid(100))),
                skus = listOf(existingSku),
                prices = emptyList(),
                activePrices = emptyList(),
                taxCategories = emptyList(),
            ),
        )
        val noTaxCsv = """
            $header
            ${cid(247).value},${cid(100).value},000247-SKU,NoTaxItem,each,0,QUANTITY,RETAIL,60.00,,,false,false
        """.trimIndent()
        val noTaxPreview = CatalogCsvImporter.preview(cid(725), noTaxCatalog, noTaxCsv)
        assertTrue(noTaxPreview.valid)
        val noTaxApply = assertIs<CatalogCsvImportApplyResult.Rejected>(
            CatalogCsvImporter.apply(noTaxCatalog, noTaxPreview, OperationId(cid(726).value), CF.now) { row, _ -> cid(770 + row) },
        )
        assertEquals(CatalogCsvImportApplyFailure.MISSING_TAX_CATEGORY, noTaxApply.reason)

        // Unknown explicit defaultTaxCategoryId also fails closed with MISSING_TAX_CATEGORY.
        val unknownTaxApply = assertIs<CatalogCsvImportApplyResult.Rejected>(
            CatalogCsvImporter.apply(
                catalog,
                validBoolPreview,
                OperationId(cid(727).value),
                CF.now,
                defaultTaxCategoryId = cid(999),
            ) { row, _ -> cid(775 + row) },
        )
        assertEquals(CatalogCsvImportApplyFailure.MISSING_TAX_CATEGORY, unknownTaxApply.reason)

        // 1d. Idempotent replay preserves created/updated SKU IDs, and mismatched checkpoint importId is rejected.
        val mixedCsv = """
            $header
            ${existingSku.id.value},${existingSku.productId.value},${existingSku.key.original},Updated-Product,each,0,QUANTITY,RETAIL,120.00,,,false,false
            ${cid(248).value},${cid(105).value},000248-SKU,New-Product,each,0,QUANTITY,RETAIL,80.00,,,false,false
        """.trimIndent()
        val mixedImportId = cid(728)
        val mixedPreview = CatalogCsvImporter.preview(mixedImportId, catalog, mixedCsv)
        assertTrue(mixedPreview.valid)
        val firstMixed = assertIs<CatalogCsvImportApplyResult.Applied>(
            CatalogCsvImporter.apply(catalog, mixedPreview, OperationId(cid(729).value), CF.now) { row, _ -> cid(780 + row) },
        )
        assertEquals(listOf(cid(248)), firstMixed.createdSkuIds)
        assertEquals(listOf(existingSku.id), firstMixed.updatedSkuIds)
        assertEquals(Revision(2), firstMixed.resultingSkus.single { it.id == existingSku.id }.revision)

        val replayMixed = assertIs<CatalogCsvImportApplyResult.Applied>(
            CatalogCsvImporter.apply(
                catalog,
                mixedPreview,
                OperationId(cid(729).value),
                CF.now,
                existingCheckpoint = firstMixed.checkpoint,
            ) { row, _ -> cid(785 + row) },
        )
        assertTrue(replayMixed.idempotentReplay)
        assertEquals(firstMixed.createdSkuIds, replayMixed.createdSkuIds)
        assertEquals(firstMixed.updatedSkuIds, replayMixed.updatedSkuIds)

        // Mismatched existingCheckpoint.importId fails closed with CONFLICTING_IMPORT_IDENTITY.
        val otherPreview = CatalogCsvImporter.preview(cid(730), catalog, mixedCsv)
        val mismatchReject = assertIs<CatalogCsvImportApplyResult.Rejected>(
            CatalogCsvImporter.apply(
                catalog,
                otherPreview,
                OperationId(cid(731).value),
                CF.now,
                existingCheckpoint = firstMixed.checkpoint,
            ) { row, _ -> cid(788 + row) },
        )
        assertEquals(CatalogCsvImportApplyFailure.CONFLICTING_IMPORT_IDENTITY, mismatchReject.reason)

        // Duplicate CSV column header must be rejected with MALFORMED_CSV_ROW instead of silently overwriting.
        val dupHeaderCsv = """
            sku_id,product_id,sku_key,sku_key,product_name,base_unit,quantity_scale,tracking,fulfillment,unit_price_egp,barcode_namespace,barcode,measured,requires_expiry
            ${cid(249).value},${cid(105).value},000249-A,000249-B,DupHeaderItem,each,0,QUANTITY,RETAIL,50.00,,,false,false
        """.trimIndent()
        val dupHeaderPreview = CatalogCsvImporter.preview(cid(732), catalog, dupHeaderCsv)
        assertFalse(dupHeaderPreview.valid)
        assertTrue(dupHeaderPreview.issues.any { it.code == CatalogCsvRowIssueCode.MALFORMED_CSV_ROW && it.rowNumber == 1 && it.column == "sku_key" })
    }

    @Test
    fun weightedBarcodePreciseUnitsMassVolumeEvidenceAndHistoricalPackPinning() {
        val cheeseProduct = CF.product(cid(110))
        val oilProduct = CF.product(cid(111))
        val snackProduct = CF.product(cid(112))
        val packConversion = ProductUnitConversion(cid(810), Revision(1), snackProduct.id, CF.box.id, CF.each.id, UnitConversionRate.ratio(12, 1))
        val evidencedMassVol = ProductUnitConversion(cid(811), Revision(1), oilProduct.id, CF.litre.id, CF.kg.id, UnitConversionRate.ratio(92, 100), massVolumeEvidenceId = cid(899))
        val cheeseSku = CatalogSku(
            id = cid(220),
            revision = Revision(1),
            productId = cheeseProduct.id,
            key = Code.exact("00412"), // leading zeros preserved!
            baseUnitId = CF.kg.id,
            quantityScale = 3,
            capabilities = CF.retail.copy(measured = true),
        )
        val oilSku = CatalogSku(
            id = cid(221),
            revision = Revision(1),
            productId = oilProduct.id,
            key = Code.exact("00413"),
            baseUnitId = CF.kg.id,
            quantityScale = 3,
            capabilities = CF.retail.copy(measured = true),
            saleUnits = listOf(CatalogSaleUnit(CF.litre.id, 1, evidencedMassVol.reference)),
        )
        val nonMeasuredSku = CatalogSku(
            id = cid(222),
            revision = Revision(1),
            productId = snackProduct.id,
            key = Code.exact("00414"),
            baseUnitId = CF.each.id,
            quantityScale = 0,
            capabilities = CF.retail.copy(measured = false),
        )
        val catalog = CF.valid(
            CF.definition(
                units = listOf(CF.each, CF.box, CF.kg, CF.litre),
                products = listOf(cheeseProduct, oilProduct, snackProduct),
                skus = listOf(cheeseSku, oilSku, nonMeasuredSku),
                prices = listOf(
                    CF.price(cid(320), target = CatalogPriceTarget.Sku(cheeseSku.id), amount = "320", quantity = CatalogPriceQuantityRange(Quantity(CF.kg.id, 0, 3))),
                    CF.price(cid(321), target = CatalogPriceTarget.Sku(oilSku.id), amount = "180", quantity = CatalogPriceQuantityRange(Quantity(CF.kg.id, 0, 3))),
                    CF.price(cid(322), target = CatalogPriceTarget.Sku(nonMeasuredSku.id), amount = "50"),
                ),
                namespaces = listOf(ean13Ns),
                conversions = listOf(packConversion, evidencedMassVol),
            ),
        )
        val weightRule = WeightedBarcodeFormatRule(
            id = cid(820), company = CF.company, namespaceId = ean13Ns.id, prefixDigits = "20",
            itemCodeStart = 2, itemCodeLength = 5, payloadStart = 7, payloadLength = 5, payloadScale = 3,
            payloadKind = WeightedBarcodePayloadKind.WEIGHT_MILLIKILOGRAMS, weightUnitId = CF.kg.id,
        )
        val priceRule = WeightedBarcodeFormatRule(
            id = cid(821), company = CF.company, namespaceId = ean13Ns.id, prefixDigits = "25",
            itemCodeStart = 2, itemCodeLength = 5, payloadStart = 7, payloadLength = 5, payloadScale = 2,
            payloadKind = WeightedBarcodePayloadKind.PRICE_MINOR, currency = Currency.EGP,
        )

        // 1. Valid weighted barcode: prefix 20 + item 00412 + 01250 (= 1.250 kg)
        val scanWeight = Barcode.exact(ean13WithCheck("200041201250"))
        val resolvedWeight = assertIs<WeightedBarcodeResult.Resolved>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, scanWeight, listOf(weightRule, priceRule), CF.now),
        ).scan
        assertEquals(cheeseSku.id, resolvedWeight.skuId)
        assertEquals("00412", resolvedWeight.itemCode)
        assertEquals(Quantity(CF.kg.id, 1250, 3), resolvedWeight.resolvedQuantity!!.baseQuantity)

        // 2. Non-measured SKU rejects weight-embedded scan
        val badNonMeasured = assertIs<WeightedBarcodeResult.Rejected>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, Barcode.exact(ean13WithCheck("200041401000")), listOf(weightRule), CF.now),
        )
        assertEquals(WeightedBarcodeFailure.SKU_NOT_MEASURED, badNonMeasured.reason)

        // 3. Price-embedded barcode enforces currency + company policy bounds + active company price
        val scanPrice = Barcode.exact(ean13WithCheck("250041204500"))
        val resolvedPrice = assertIs<WeightedBarcodeResult.Resolved>(
            CatalogWeightedBarcodes.resolve(catalog, CF.company, ean13Ns.id, scanPrice, listOf(weightRule, priceRule), CF.now),
        ).scan
        assertEquals(Money(Currency.EGP, 4500), resolvedPrice.embeddedPrice)

        val wrongCompany = assertIs<WeightedBarcodeResult.Rejected>(
            CatalogWeightedBarcodes.resolve(catalog, CompanyScope(cid(99), cid(98)), ean13Ns.id, scanPrice, listOf(priceRule), CF.now),
        )
        assertEquals(WeightedBarcodeFailure.WRONG_COMPANY, wrongCompany.reason)

        // 4. Evidenced cross mass-volume conversion succeeds (1.0 litre -> 0.920 kg)
        val massVolRes = assertIs<WeightedBarcodeResult.Resolved>(
            CatalogWeightedBarcodes.resolvePreciseUnitWithEvidence(catalog, oilSku.id, Quantity(CF.litre.id, 10, 1)),
        )
        assertEquals(Quantity(CF.kg.id, 920, 3), massVolRes.scan.resolvedQuantity!!.baseQuantity)

        // 5. Historical pinned pack conversion stays immutable even if catalog later changes pack size
        val pinned = PinnedPackUnitSnapshot(
            skuId = nonMeasuredSku.id, saleUnitId = CF.box.id, baseUnitId = CF.each.id,
            conversion = packConversion, saleQuantity = Quantity(CF.box.id, 2, 0), pinnedBaseQuantity = Quantity(CF.each.id, 24, 0),
        )
        assertTrue(CatalogWeightedBarcodes.verifyHistoricalPinnedPack(pinned))
    }

    @Test
    fun lotFefoQuarantineSingleReleaseAndSerialPurchaseSaleReturnProvenance() {
        val milkSku = CatalogSku(
            id = cid(230), revision = Revision(1), productId = cid(100), key = Code.exact("MILK-LOT"),
            baseUnitId = CF.each.id, quantityScale = 0,
            capabilities = CF.retail.copy(tracking = StockTracking.LOT, requiresExpiry = true),
        )
        val phoneSku = CatalogSku(
            id = cid(231), revision = Revision(1), productId = cid(101), key = Code.exact("PHONE-SER"),
            baseUnitId = CF.each.id, quantityScale = 0,
            capabilities = CF.retail.copy(tracking = StockTracking.SERIAL),
        )
        val catalog = CF.valid(
            CF.definition(
                units = listOf(CF.each),
                products = listOf(CF.product(cid(100)), CF.product(cid(101))),
                skus = listOf(milkSku, phoneSku),
                prices = listOf(
                    CF.price(cid(325), target = CatalogPriceTarget.Product(cid(100)), amount = "100"),
                    CF.price(cid(326), target = CatalogPriceTarget.Product(cid(101)), amount = "5000"),
                ),
            ),
        )
        val wh = cid(900)
        val tNow = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")
        val expiredLot = CatalogLotStockRecord(cid(910), milkSku.id, wh, Code.exact("LOT-EXP"), LotStatus.RELEASED, UtcInstant.parseCanonical("2026-10-31T23:59:59Z"), Quantity(CF.each.id, 10, 0))
        val recalledLot = CatalogLotStockRecord(cid(911), milkSku.id, wh, Code.exact("LOT-REC"), LotStatus.RECALLED, UtcInstant.parseCanonical("2026-11-05T00:00:00Z"), Quantity(CF.each.id, 10, 0))
        val quarantinedLot = CatalogLotStockRecord(cid(912), milkSku.id, wh, Code.exact("LOT-Q"), LotStatus.QUARANTINED, UtcInstant.parseCanonical("2026-11-06T00:00:00Z"), Quantity(CF.each.id, 4, 0))
        val laterLot = CatalogLotStockRecord(cid(913), milkSku.id, wh, Code.exact("LOT-LATER"), LotStatus.RELEASED, UtcInstant.parseCanonical("2026-11-20T00:00:00Z"), Quantity(CF.each.id, 10, 0))
        val earlierLot = CatalogLotStockRecord(cid(914), milkSku.id, wh, Code.exact("LOT-EARLY"), LotStatus.RELEASED, UtcInstant.parseCanonical("2026-11-10T00:00:00Z"), Quantity(CF.each.id, 3, 0))

        // Quarantine inspection release succeeds once and rejects second release
        val releasedQ = assertIs<LotInspectionReleaseResult.Released>(
            CatalogLotConsumer.releaseInspectionOnce(catalog, quarantinedLot, OperationId(cid(920).value), tNow),
        ).updatedLot
        val secondRelease = assertIs<LotInspectionReleaseResult.Rejected>(
            CatalogLotConsumer.releaseInspectionOnce(catalog, releasedQ, OperationId(cid(921).value), tNow),
        )
        assertEquals(LotConsumerFailure.LOT_ALREADY_RELEASED_OR_NOT_QUARANTINED, secondRelease.reason)

        // FEFO selects earliest unexpired released lot first (releasedQ Nov-6: 4, earlierLot Nov-10: 3, laterLot Nov-20: 1 -> total 8)
        val fefo = assertIs<FefoSelectionResult.Allocated>(
            CatalogLotConsumer.selectFefo(
                catalog, milkSku.id, Quantity(CF.each.id, 8, 0),
                listOf(expiredLot, recalledLot, releasedQ, laterLot, earlierLot), tNow,
            ),
        )
        assertEquals(listOf(quarantinedLot.lotId, earlierLot.lotId, laterLot.lotId), fefo.allocations.map { it.lotId })
        assertEquals(listOf(4L, 3L, 1L), fefo.allocations.map { it.allocatedBaseQuantity.scaled })
        assertEquals(LotConsumerFailure.LOT_EXPIRED, fefo.excludedLots[expiredLot.lotId])
        assertEquals(LotConsumerFailure.LOT_RECALLED_OR_BLOCKED, fefo.excludedLots[recalledLot.lotId])

        // Serial lifecycle: purchase -> quarantine -> release -> sale -> single-use return
        val serialId = cid(930)
        val serialCode = Code.exact("SN-000991")
        val registered = assertIs<SerialTransitionResult.Updated>(
            CatalogSerialConsumer.registerFromReceipt(
                catalog, CF.company, phoneSku.id, serialId, serialCode, Quantity(CF.each.id, 1, 0),
                cid(940), OperationId(cid(941).value), tNow, emptyList(), inspectionRequired = true,
            ),
        ).provenance
        assertEquals(SerialLifecycleStatus.REGISTERED_QUARANTINED, registered.status)

        // Duplicate serial registration rejected
        val dupSerial = assertIs<SerialTransitionResult.Rejected>(
            CatalogSerialConsumer.registerFromReceipt(
                catalog, CF.company, phoneSku.id, cid(931), serialCode, Quantity(CF.each.id, 1, 0),
                cid(940), OperationId(cid(942).value), tNow, listOf(registered), inspectionRequired = false,
            ),
        )
        assertEquals(SerialConsumerFailure.DUPLICATE_SERIAL_IDENTITY, dupSerial.reason)

        // Cannot sell while quarantined
        val blockedSale = assertIs<SerialTransitionResult.Rejected>(
            CatalogSerialConsumer.sellSerial(catalog, registered, cid(950), OperationId(cid(951).value), tNow),
        )
        assertEquals(SerialConsumerFailure.SERIAL_NOT_AVAILABLE_FOR_SALE, blockedSale.reason)

        val releasedSerial = assertIs<SerialTransitionResult.Updated>(
            CatalogSerialConsumer.releaseForSale(registered, OperationId(cid(943).value)),
        ).provenance
        val soldSerial = assertIs<SerialTransitionResult.Updated>(
            CatalogSerialConsumer.sellSerial(catalog, releasedSerial, cid(950), OperationId(cid(951).value), tNow),
        ).provenance
        assertEquals(SerialLifecycleStatus.SOLD, soldSerial.status)

        // Return with wrong original sale ID fails closed
        val wrongSaleReturn = assertIs<SerialTransitionResult.Rejected>(
            CatalogSerialConsumer.returnSerial(soldSerial, cid(999), cid(960), OperationId(cid(961).value), tNow),
        )
        assertEquals(SerialConsumerFailure.SERIAL_NOT_SOLD_ON_ORIGINAL_SALE, wrongSaleReturn.reason)

        // Valid return succeeds once; second return fails closed (single-use entitlement)
        val returned = assertIs<SerialTransitionResult.Updated>(
            CatalogSerialConsumer.returnSerial(soldSerial, cid(950), cid(960), OperationId(cid(961).value), tNow),
        ).provenance
        assertEquals(SerialLifecycleStatus.RETURNED, returned.status)
        val secondReturn = assertIs<SerialTransitionResult.Rejected>(
            CatalogSerialConsumer.returnSerial(returned, cid(950), cid(962), OperationId(cid(963).value), tNow),
        )
        assertEquals(SerialConsumerFailure.RETURN_ENTITLEMENT_ALREADY_CONSUMED, secondReturn.reason)

        // FEFO rejects duplicate lotId, mixed warehouseId, and mismatched lot unit/scale!
        val dupLotFefo = assertIs<FefoSelectionResult.Rejected>(
            CatalogLotConsumer.selectFefo(
                catalog, milkSku.id, Quantity(CF.each.id, 1, 0),
                listOf(earlierLot, earlierLot), tNow,
            ),
        )
        assertEquals(LotConsumerFailure.INVALID_QUANTITY, dupLotFefo.reason)

        val mixedWhFefo = assertIs<FefoSelectionResult.Rejected>(
            CatalogLotConsumer.selectFefo(
                catalog, milkSku.id, Quantity(CF.each.id, 1, 0),
                listOf(earlierLot, laterLot.copy(warehouseId = cid(901))), tNow,
            ),
        )
        assertEquals(LotConsumerFailure.INVALID_QUANTITY, mixedWhFefo.reason)

        val wrongUnitFefo = assertIs<FefoSelectionResult.Rejected>(
            CatalogLotConsumer.selectFefo(
                catalog, milkSku.id, Quantity(CF.each.id, 1, 0),
                listOf(earlierLot.copy(availableUnreservedBaseQuantity = Quantity(CF.kg.id, 3, 0))), tNow,
            ),
        )
        assertEquals(LotConsumerFailure.INVALID_QUANTITY, wrongUnitFefo.reason)

        val wrongScaleFefo = assertIs<FefoSelectionResult.Rejected>(
            CatalogLotConsumer.selectFefo(
                catalog, milkSku.id, Quantity(CF.each.id, 1, 0),
                listOf(earlierLot.copy(availableUnreservedBaseQuantity = Quantity(CF.each.id, 3, 2))), tNow,
            ),
        )
        assertEquals(LotConsumerFailure.INVALID_QUANTITY, wrongScaleFefo.reason)

        // sellSerial rejects provenance belonging to a different company scope!
        val foreignProvenance = releasedSerial.copy(company = CompanyScope(cid(99), cid(98)))
        val wrongCompanySale = assertIs<SerialTransitionResult.Rejected>(
            CatalogSerialConsumer.sellSerial(catalog, foreignProvenance, cid(970), OperationId(cid(971).value), tNow),
        )
        assertEquals(SerialConsumerFailure.WRONG_COMPANY, wrongCompanySale.reason)
    }
}
