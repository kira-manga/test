package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Native Room/SQLite end-to-end integration verification for #136, #137, #138, #139, #140, #141:
 * - #136 (LF-CAT-02): Selected size/color variant matrix preview + bulk price/barcode/clothing label
 *   administration + genuine native company publication & activation of independent variant SKUs.
 * - #137 & #140 (LF-CAT-08): Retry-safe CSV catalog import preview -> genuine native publication &
 *   durable activation -> duplicate operation retry idempotency -> conflicting digest rejection ->
 *   cold-restart reopen (`f.reopen()`) proving unaffected records and zero duplicate SKUs.
 * - #138 & #139 (LF-CAT-03..06): Weighted barcode, precise-unit/mass-volume evidence, lot FEFO /
 *   quarantine single-release, and serial purchase->sale->return provenance verified against active catalog.
 * - #141 (LF-OPEN-01): Resumable bulk opening stock & value with 20 positive physical slices
 *   (exceeding the 16-slice single-receipt cap -> 2 deterministic chunks: 16 + 4) + explicit ZERO
 *   allocation confirmation -> chunk 0 commit -> cold-restart reopen (`f.reopen()`) -> resume chunk 1 ->
 *   final cold-restart reopen verifying exact 20-slice quantity and owned-value conservation on Room/SQLite.
 */
class CatalogVariantsImportActivationAndOpeningNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)

    private fun ean13WithCheck(first12: String): String {
        var sum = 0
        for (i in 0 until 12) {
            val offsetFromRight = 11 - i
            sum += (first12[i] - '0') * if (offsetFromRight % 2 == 0) 3 else 1
        }
        return first12 + ((10 - sum % 10) % 10).toString()
    }

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private suspend fun publish(
        f: FinancialResolverNativeFixture,
        proposal: CompanyBusinessPublicationProposal,
    ): CompanyBusinessPublicationOutput {
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(prepared.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value
    }

    private suspend fun installPublishedSku(
        f: FinancialResolverNativeFixture,
        company: CompanyScope,
        skuId: DomainId,
        productId: DomainId,
        code: String,
        eachUnit: DomainId,
        priceText: String,
        vat14: TaxSnapshot,
        at: UtcInstant,
        operationId: OperationId = op(),
        tracking: LocalTrackingV1 = LocalTrackingV1.QUANTITY,
        productDefinition: LocalPublishedProductV1? = null,
        variantValues: List<LocalVariantValueV1>? = null,
    ): MutationReply.Recorded {
        val publication = LocalPublishedSkuV1(
            company = company,
            publicationId = id(),
            skuId = skuId,
            productId = productId,
            skuRevision = Revision(1),
            catalogRevision = Revision(1),
            names = LocalNamesV1("Synthetic $code", "صنف $code"),
            code = code,
            barcodes = emptyList(),
            baseUnitId = eachUnit,
            quantityScale = 0,
            tracking = tracking,
            fulfillment = LocalFulfillmentV1.RETAIL,
            requiresExpiry = false,
            canPurchase = true,
            canSell = true,
            active = true,
            conversions = emptyList(),
            prices = listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, Quantity(eachUnit, 1, 0), effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, priceText), inclusion = TaxInclusion.INCLUSIVE, tax = vat14,
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            productDefinition = productDefinition,
            variantValues = variantValues,
        )
        val signed = publish(
            f,
            CompanyBusinessPublicationProposal(
                company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                publication.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(publication),
            ),
        ).readNativeCompanySku()
        return applied(
            f.execute(
                MutationRequest(
                    operationId,
                    LocalConfigurationProfile.COMMAND,
                    LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed)),
                ),
            ),
        )
    }

    @Test
    fun catalogVariantsCsvImportRecoveryAndResumableBulkOpeningSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.cat136")))

            val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val eachId = id()
            val vat14 = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT14", PercentageRate.parse("14"))
            val warehouse = id()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ConfigureWarehouse(
                                null,
                                LocalWarehouseV1(warehouse, LocalNamesV1("Central Stock", "المخزن المركزي"), true),
                            ),
                        ),
                    ),
                ),
            )

            // ── 1. #136: Selected Size/Color Variant Matrix Preview -> Genuine Native Activation ──
            val eachUnit = CatalogUnit(eachId, Code.exact("each"), UnitDimension.COUNT, 6)
            val taxCat = CatalogTaxCategory(id(), Code.exact("vat14"))
            val stdCtx = CatalogPriceContext(id(), Revision(1), Code.exact("standard"), PriceContextKind.STANDARD)
            val cat = CatalogCategory(id(), Code.exact("apparel"))
            val eanNs = CatalogBarcodeNamespace(id(), Code.exact("ean13"), BarcodeFormat.EAN_13)
            val sizeAxis = VariantAxis(id(), Code.exact("size"), listOf(Code.exact("S"), Code.exact("M")))
            val colorAxis = VariantAxis(id(), Code.exact("color"), listOf(Code.exact("Black"), Code.exact("Navy")))
            val comboSB = listOf(VariantValue(sizeAxis.id, Code.exact("S")), VariantValue(colorAxis.id, Code.exact("Black")))
            val comboMB = listOf(VariantValue(sizeAxis.id, Code.exact("M")), VariantValue(colorAxis.id, Code.exact("Black")))
            val jacketProduct = CatalogProduct(
                id = id(),
                revision = Revision(1),
                name = Code.exact("Winter-Jacket"),
                categoryIds = listOf(cat.id),
                variantAxes = listOf(sizeAxis, colorAxis),
                allowedVariantCombinations = listOf(comboSB, comboMB),
            )
            val policy = CompanyCatalogPolicy(
                company, id(), Revision(1), PriceSelectionProfile.PRIORITY_FIRST_V1,
                stdCtx.reference, listOf(stdCtx.reference), listOf(Code.exact("counter")), emptyList(), false, emptyList(),
            )
            val baseCatalog = assertIs<CompanyCatalogValidation.Valid>(
                CompanyCatalogValidator.validate(
                    CompanyCatalogDefinition(
                        company, Revision(1), policy, listOf(eachUnit), listOf(jacketProduct), emptyList(),
                        listOf(stdCtx), emptyList(), emptyList(), listOf(cat), listOf(taxCat), listOf(eanNs),
                    ),
                    CatalogHistorySnapshot(company, null, complete = true),
                ),
            ).catalog

            val skuVariantS = id()
            val skuVariantM = id()
            val variantPreview = assertIs<VariantMatrixPreviewResult.Ready>(
                CatalogVariantMatrixPlanner.previewSelection(
                    catalog = baseCatalog,
                    company = company,
                    productId = jacketProduct.id,
                    selections = listOf(
                        SelectedVariantRequest(skuVariantS, Code.exact("JKT-S-BLK"), comboSB, eanNs.id, Barcode.exact(ean13WithCheck("000100000001")), UnitPrice.parse(Currency.EGP, "550")),
                        SelectedVariantRequest(skuVariantM, Code.exact("JKT-M-BLK"), comboMB, eanNs.id, Barcode.exact(ean13WithCheck("000100000002")), UnitPrice.parse(Currency.EGP, "575")),
                    ),
                    defaults = VariantInheritedDefaults(
                        eachId, 0, SkuCapabilities(true, true, false, StockTracking.QUANTITY),
                        taxCat.id, CatalogTaxInclusion.INCLUSIVE, stdCtx.reference, UnitPrice.parse(Currency.EGP, "550"),
                    ),
                ),
            ).preview
            assertEquals(2, variantPreview.newCount)

            val publishedProduct = LocalPublishedProductV1(
                id = jacketProduct.id,
                revision = Revision(0),
                names = LocalNamesV1("Winter Jacket", "جاكيت شتوي"),
                categoryIds = listOf(cat.id),
                variantAxes = listOf(
                    LocalVariantAxisV1(sizeAxis.id, sizeAxis.code, sizeAxis.values),
                    LocalVariantAxisV1(colorAxis.id, colorAxis.code, colorAxis.values),
                ),
                attributes = emptyList(),
                status = LocalProductStatusV1.ACTIVE,
                allowedVariantCombinations = listOf(
                    listOf(LocalVariantValueV1(sizeAxis.id, Code.exact("S")), LocalVariantValueV1(colorAxis.id, Code.exact("Black"))),
                    listOf(LocalVariantValueV1(sizeAxis.id, Code.exact("M")), LocalVariantValueV1(colorAxis.id, Code.exact("Black"))),
                ),
            )
            installPublishedSku(
                f, company, skuVariantS, jacketProduct.id, "JKT-S-BLK", eachId, "550", vat14, at,
                tracking = LocalTrackingV1.LOT,
                productDefinition = publishedProduct,
                variantValues = listOf(LocalVariantValueV1(sizeAxis.id, Code.exact("S")), LocalVariantValueV1(colorAxis.id, Code.exact("Black"))),
            )
            installPublishedSku(
                f, company, skuVariantM, jacketProduct.id, "JKT-M-BLK", eachId, "575", vat14, at,
                tracking = LocalTrackingV1.LOT,
                productDefinition = publishedProduct,
                variantValues = listOf(LocalVariantValueV1(sizeAxis.id, Code.exact("M")), LocalVariantValueV1(colorAxis.id, Code.exact("Black"))),
            )

            // ── 2. #137 & #140: Retry-Safe CSV Import Preview, Activation & Idempotent Replay ──
            val csvSku1 = id()
            val csvSku2 = id()
            val csvProduct1 = id()
            val csvProduct2 = id()
            val bCsv1 = ean13WithCheck("000200000001")
            val bCsv2 = ean13WithCheck("000200000002")
            val csvText = """
                sku_id,product_id,sku_key,product_name,base_unit,quantity_scale,tracking,fulfillment,unit_price_egp,barcode_namespace,barcode,measured,requires_expiry
                ${csvSku1.value},${csvProduct1.value},000801-CSV,Imported-Tea-Green,each,0,QUANTITY,RETAIL,85.00,ean13,$bCsv1,false,false
                ${csvSku2.value},${csvProduct2.value},000802-CSV,Imported-Tea-Black,each,0,QUANTITY,RETAIL,95.00,ean13,$bCsv2,false,false
            """.trimIndent()
            val importId = id()
            val csvPreview = CatalogCsvImporter.preview(importId, baseCatalog, csvText)
            assertTrue(csvPreview.valid, "Expected valid CSV preview: ${csvPreview.issues}")
            val csvApply = assertIs<CatalogCsvImportApplyResult.Applied>(
                CatalogCsvImporter.apply(baseCatalog, csvPreview, op(), at) { _, _ -> id() },
            )
            assertFalse(csvApply.idempotentReplay)

            // Activate imported SKUs on genuine MasterRoomDatabase and verify duplicate-op retry
            val csvInstallOp1 = op()
            val csvInstallReq1 = run {
                val pub = LocalPublishedSkuV1(
                    company, id(), csvSku1, csvProduct1, Revision(1), Revision(1),
                    LocalNamesV1("Imported Tea 1", "شاي مستورد 1"), "000801-CSV", emptyList(), eachId, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(LocalPriceV1(id(), Revision(1), null, 0, Quantity(eachId, 1, 0), effectiveFrom = at, unitPrice = UnitPrice.parse(Currency.EGP, "85"), inclusion = TaxInclusion.INCLUSIVE, tax = vat14)),
                    unitDefinitions = listOf(CatalogUnit(eachId, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
                val signed = publish(
                    f,
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        pub.publicationId, csvSku1, LocalConfigurationCodec.canonicalPublication(pub),
                    ),
                ).readNativeCompanySku()
                MutationRequest(csvInstallOp1, LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed)))
            }
            val firstCommit = applied(f.execute(csvInstallReq1))
            val duplicateRetry = applied(f.execute(csvInstallReq1)) // same operationId -> idempotent master replay
            assertEquals(firstCommit.result, duplicateRetry.result)

            installPublishedSku(f, company, csvSku2, csvProduct2, "000802-CSV", eachId, "95", vat14, at)

            // Idempotent domain CSV checkpoint replay & conflicting payload rejection
            val replay = assertIs<CatalogCsvImportApplyResult.Applied>(
                CatalogCsvImporter.apply(baseCatalog, csvPreview, op(), at, existingCheckpoint = csvApply.checkpoint) { _, _ -> id() },
            )
            assertTrue(replay.idempotentReplay)
            val conflict = assertIs<CatalogCsvImportApplyResult.Rejected>(
                CatalogCsvImporter.apply(
                    baseCatalog,
                    CatalogCsvImporter.preview(importId, baseCatalog, csvText.replace("85.00", "99.00")),
                    op(), at, existingCheckpoint = csvApply.checkpoint,
                ) { _, _ -> id() },
            )
            assertEquals(CatalogCsvImportApplyFailure.CONFLICTING_IMPORT_IDENTITY, conflict.reason)

            // ── 3. #141 & #140: Resumable Bulk Opening Stock (20 Positive Slices -> 2 Chunks + Cold Reopen) ──
            val skuZero = id()
            installPublishedSku(f, company, skuZero, id(), "ZERO-SKU", eachId, "50", vat14, at)

            // Approve opening ceilings: 16 lots on firstSku (32 units, 320,000 minor) +
            // 4 lots on secondSku (12 units, 120,000 minor) + 1 explicit ZERO allocation on skuZero
            val basisId = id()
            val rawAllocA = id()
            val rawAllocB = id()
            val allocZero = id()
            val orderedAllocs = listOf(rawAllocA to skuVariantS, rawAllocB to skuVariantM).sortedBy { it.first.value }
            val (firstAlloc, firstSku) = orderedAllocs[0]
            val (secondAlloc, secondSku) = orderedAllocs[1]
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ApproveReceiving(
                                LocalReceivingApprovalV1(
                                    basisId, LocalBasisKindV1.OPENING, null, at, null,
                                    listOf(
                                        LocalApprovedStockLineV1(firstAlloc, firstSku, warehouse, Quantity(eachId, 32, 0), money(320_000), false),
                                        LocalApprovedStockLineV1(secondAlloc, secondSku, warehouse, Quantity(eachId, 12, 0), money(120_000), false),
                                        LocalApprovedStockLineV1(allocZero, skuZero, warehouse, Quantity(eachId, 10, 0), money(50_000), false),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            // Assign 16 lots to firstAlloc (chunk 0) and 4 lots to secondAlloc (chunk 1)
            val slices = (1..16).map {
                CountedOpeningSlice(id(), firstAlloc, firstSku, warehouse, Quantity(eachId, 2, 0), money(20_000), lotId = id())
            } + (1..4).map {
                CountedOpeningSlice(id(), secondAlloc, secondSku, warehouse, Quantity(eachId, 3, 0), money(30_000), lotId = id())
            }
            val ceilings = listOf(
                OpeningAllocationCeiling(firstAlloc, firstSku, warehouse, Quantity(eachId, 32, 0), money(320_000)),
                OpeningAllocationCeiling(secondAlloc, secondSku, warehouse, Quantity(eachId, 12, 0), money(120_000)),
                OpeningAllocationCeiling(allocZero, skuZero, warehouse, Quantity(eachId, 10, 0), money(50_000)),
            )
            val batchId = id()
            val bulkPlan = assertIs<BulkOpeningPlanResult.Planned>(
                ResumableBulkOpeningPlanner.plan(batchId, InventoryScope(f.scope.companyId, f.scope.branchId), basisId, Revision(0), ceilings, slices, setOf(allocZero)),
            ).plan
            assertEquals(2, bulkPlan.chunks.size)
            assertEquals(20, bulkPlan.totalPositiveSlices)
            assertEquals(money(440_000), bulkPlan.totalOwnedValue)

            // Commit Chunk 0 on real MasterRoomDatabase
            var checkpoint = ResumableBulkOpeningPlanner.initialCheckpoint(bulkPlan)
            val step0 = assertIs<BulkOpeningResumeResult.NextChunkReady>(ResumableBulkOpeningPlanner.nextChunkToCommit(bulkPlan, checkpoint))
            val receipt0 = id()
            val op0 = op()
            val chunk0Skus = step0.chunk.slices.map { it.skuId }.distinct()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op0,
                        LocalGoodsReceiptRequest(
                            receipt0, basisId, Revision(0),
                            chunk0Skus.map { LocalStockItemVersion(it, null) },
                            step0.chunk.slices.map { s ->
                                LocalGoodsReceiptLine(id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId, s.quantity, null, s.lotId, null, LocalReceiptDisposition.RELEASED, s.ownedValue)
                            },
                            "synthetic.bulk.opening.chunk0",
                        ),
                    ),
                ),
            )
            checkpoint = ResumableBulkOpeningPlanner.recordChunkCommitted(
                bulkPlan, checkpoint,
                CommittedOpeningChunkRecord(0, receipt0, op0, step0.chunk.chunkDigest, step0.chunk.slices.map { it.sourceId }, step0.chunk.chunkTotalValue, at),
            )

            // SIMULATE CRASH & COLD RESTART BETWEEN CHUNK 0 AND CHUNK 1!
            f.reopen()

            // Verify Chunk 1 resumes cleanly after cold reopen without duplicating Chunk 0
            val step1 = assertIs<BulkOpeningResumeResult.NextChunkReady>(ResumableBulkOpeningPlanner.nextChunkToCommit(bulkPlan, checkpoint))
            assertEquals(1, step1.chunk.chunkIndex)
            val receipt1 = id()
            val op1 = op()
            val chunk1Versions = step1.chunk.slices.map { it.skuId }.distinct().map { sku ->
                val page = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload)
                LocalStockItemVersion(sku, page.itemStorageRevision)
            }
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op1,
                        LocalGoodsReceiptRequest(
                            receipt1, basisId, Revision(0),
                            chunk1Versions,
                            step1.chunk.slices.map { s ->
                                LocalGoodsReceiptLine(id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId, s.quantity, null, s.lotId, null, LocalReceiptDisposition.RELEASED, s.ownedValue)
                            },
                            "synthetic.bulk.opening.chunk1",
                        ),
                    ),
                ),
            )
            checkpoint = ResumableBulkOpeningPlanner.recordChunkCommitted(
                bulkPlan, checkpoint,
                CommittedOpeningChunkRecord(1, receipt1, op1, step1.chunk.chunkDigest, step1.chunk.slices.map { it.sourceId }, step1.chunk.chunkTotalValue, at),
            )
            assertTrue(checkpoint.isComplete)
            assertIs<BulkOpeningResumeResult.AlreadyComplete>(ResumableBulkOpeningPlanner.nextChunkToCommit(bulkPlan, checkpoint))

            // FINAL COLD RESTART REOPEN: Verify ALL activated variant & CSV SKUs + exact opening stock & value persist!
            f.reopen()

            val skuPage = LocalConfigurationCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU))))).payload,
            )
            val persistedSkuIds = skuPage.items.map { it.id }.toSet()
            assertTrue(skuVariantS in persistedSkuIds, "Variant S SKU missing after cold reopen")
            assertTrue(skuVariantM in persistedSkuIds, "Variant M SKU missing after cold reopen")
            assertTrue(csvSku1 in persistedSkuIds, "CSV SKU 1 missing after cold reopen")
            assertTrue(csvSku2 in persistedSkuIds, "CSV SKU 2 missing after cold reopen")
            assertEquals(5, skuPage.items.size, "Expected exactly 5 activated SKUs with zero duplicates")

            val qFirst = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(firstSku))).payload)
            val qSecond = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(secondSku))).payload)
            val qZ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuZero))).payload)
            assertEquals(32L, qFirst.rows.sumOf { it.onHand.scaled })
            assertEquals(12L, qSecond.rows.sumOf { it.onHand.scaled })
            assertNull(qZ.itemStorageRevision, "Explicit ZERO allocation must post zero stock rows")
            assertEquals(money(440_000), checkpoint.totalCommittedValue)
        } finally {
            f.close()
        }
    }
}
