package com.ukkera.pos.app

import com.ukkera.pos.app.files.desktopDocumentDialogTitle
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CatalogQuickAddBannerStore
import com.ukkera.pos.app.ui.QuickAddPublishedSummary
import com.ukkera.pos.app.ui.QuickStockInOutcome
import com.ukkera.pos.app.ui.QuickStockInPath
import com.ukkera.pos.app.ui.applyQuickAddExpiryToggle
import com.ukkera.pos.app.ui.buildQuickProductSkuDraft
import com.ukkera.pos.app.ui.canonicalLotId
import com.ukkera.pos.app.ui.canonicalStandardUnitId
import com.ukkera.pos.app.ui.executeQuickStockIn
import com.ukkera.pos.app.ui.expiryDateIsoToEndOfDayUtc
import com.ukkera.pos.app.ui.optionalReturnPromiseDays
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Wave19CatalogStockAndPurchasingTest {

    @Test
    fun quickAddExpiryToggleOnThenOffRestoresQuantityUnlessLotWasChosenExplicitly() {
        // Default QUANTITY -> toggle expiry ON -> auto-selects LOT
        val turnedOn = applyQuickAddExpiryToggle(
            currentTracking = LocalCompanyStockTracking.QUANTITY,
            currentAutoSelected = false,
            enabledExpiry = true,
        )
        assertEquals(LocalCompanyStockTracking.LOT, turnedOn.tracking)
        assertTrue(turnedOn.requiresExpiry)
        assertTrue(turnedOn.lotAutoSelectedByExpiry)

        // Toggle expiry back OFF -> restores QUANTITY (no trap!)
        val turnedOff = applyQuickAddExpiryToggle(
            currentTracking = turnedOn.tracking,
            currentAutoSelected = turnedOn.lotAutoSelectedByExpiry,
            enabledExpiry = false,
        )
        assertEquals(LocalCompanyStockTracking.QUANTITY, turnedOff.tracking)
        assertFalse(turnedOff.requiresExpiry)
        assertFalse(turnedOff.lotAutoSelectedByExpiry)

        // Explicitly chosen LOT + expiry ON -> expiry OFF keeps LOT
        val explicitLotOn = applyQuickAddExpiryToggle(
            currentTracking = LocalCompanyStockTracking.LOT,
            currentAutoSelected = false,
            enabledExpiry = true,
        )
        assertEquals(LocalCompanyStockTracking.LOT, explicitLotOn.tracking)
        assertTrue(explicitLotOn.requiresExpiry)
        assertFalse(explicitLotOn.lotAutoSelectedByExpiry)

        val explicitLotOff = applyQuickAddExpiryToggle(
            currentTracking = explicitLotOn.tracking,
            currentAutoSelected = explicitLotOn.lotAutoSelectedByExpiry,
            enabledExpiry = false,
        )
        assertEquals(LocalCompanyStockTracking.LOT, explicitLotOff.tracking)
        assertFalse(explicitLotOff.requiresExpiry)
        assertFalse(explicitLotOff.lotAutoSelectedByExpiry)
    }

    @Test
    fun secondPackEnabledProductGeneratesDeterministicPackUnitIdWithoutCollision() {
        val companyId = DomainId.random()
        val first = assertNotNull(
            buildQuickProductSkuDraft(
                englishName = "Sparkling Water",
                arabicName = "مياه فوارة",
                sellingPriceEgp = "15.00",
                skuCodeInput = "WTR-01",
                barcodeInput = "",
                baseUnitCode = "EA",
                unitDimension = UnitDimension.COUNT,
                quantityScale = 0,
                taxCategory = "VAT_STANDARD",
                taxPercent = "14",
                taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
                canPurchase = true,
                companyId = companyId,
                packEnabled = true,
                packUnitCode = "PACK",
                unitsPerPack = 12,
            ),
        )
        val second = assertNotNull(
            buildQuickProductSkuDraft(
                englishName = "Orange Juice",
                arabicName = "عصير برتقال",
                sellingPriceEgp = "22.50",
                skuCodeInput = "JUC-02",
                barcodeInput = "",
                baseUnitCode = "EA",
                unitDimension = UnitDimension.COUNT,
                quantityScale = 0,
                taxCategory = "VAT_STANDARD",
                taxPercent = "14",
                taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
                canPurchase = true,
                companyId = companyId,
                packEnabled = true,
                packUnitCode = "PACK",
                unitsPerPack = 24,
            ),
        )

        val firstPackUnit = assertNotNull(first.unitDefinitions?.firstOrNull { it.code.original == "PACK" })
        val secondPackUnit = assertNotNull(second.unitDefinitions?.firstOrNull { it.code.original == "PACK" })
        val expectedPackId = canonicalStandardUnitId(companyId, "COUNT:PACK")

        assertEquals(expectedPackId, firstPackUnit.id)
        assertEquals(firstPackUnit.id, secondPackUnit.id, "2nd pack-enabled product must reuse deterministic packUnitId")
        assertNotEquals(first.baseUnitId, firstPackUnit.id)
        assertEquals(firstPackUnit.id, first.conversions.single().sourceUnitId)
        assertEquals(secondPackUnit.id, second.conversions.single().sourceUnitId)
    }

    @Test
    fun quickStockInLotAndExpirySubmitsLotIdAndExpiryAtOnBothOpeningAndReceiptPost() = runBlocking {
        val skuId = DomainId.random()
        val unitId = DomainId.random()
        val warehouseRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))
        val supplierRef = LocalRecordReference(LocalRecordKind.SUPPLIER, DomainId.random(), Revision(1))
        val now = UtcInstant.parseCanonical("2027-03-10T10:00:00Z")
        val sameDayExpiry = "2027-03-10"
        val expectedExpiry = assertNotNull(expiryDateIsoToEndOfDayUtc(sameDayExpiry))
        assertEquals("2027-03-10T23:59:59Z", expectedExpiry.canonicalString())
        val expectedLotId = canonicalLotId(skuId, "BATCH-2027-03")

        // Path A: First-time STOCK_OPENING
        val openingGateway = LotTestWorkflowGateway(
            skuId = skuId,
            unitId = unitId,
            trackingCode = "LOT",
            requiresExpiry = true,
            canPurchase = true,
            hasExistingStock = false,
            supplierRef = supplierRef,
        )
        val openingOutcome = executeQuickStockIn(
            workflows = openingGateway,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "20",
            normalizedUnitCost = "12.50",
            reasonCode = "opening_batch",
            now = now,
            lotCode = "BATCH-2027-03",
            expiryDateIso = sameDayExpiry,
        )
        val postedOpening = assertIs<QuickStockInOutcome.Posted>(openingOutcome)
        assertEquals(QuickStockInPath.OPENING, postedOpening.path)
        val openingIntent = openingGateway.stagedIntents.single { it.action == LocalAction.STOCK_OPENING }
        val openingLine = openingIntent.lines.single()
        assertEquals(
            LocalScalarValue.Identifier(expectedLotId),
            openingLine.values.single { it.field == LocalField.LOT_ID }.value,
        )
        assertEquals(
            LocalScalarValue.Text("2027-03-10T23:59:59Z"),
            openingLine.values.single { it.field == LocalField.EXPIRY_AT }.value,
        )

        // Path B: Repeat RECEIPT_POST
        val receiptGateway = LotTestWorkflowGateway(
            skuId = skuId,
            unitId = unitId,
            trackingCode = "LOT",
            requiresExpiry = true,
            canPurchase = true,
            hasExistingStock = true,
            supplierRef = supplierRef,
        )
        val receiptOutcome = executeQuickStockIn(
            workflows = receiptGateway,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "35",
            normalizedUnitCost = "14.00",
            reasonCode = "restock_batch",
            now = now,
            supplierRefOverride = supplierRef,
            lotCode = "BATCH-2027-03",
            expiryDateIso = sameDayExpiry,
        )
        val postedReceipt = assertIs<QuickStockInOutcome.Posted>(receiptOutcome)
        assertEquals(QuickStockInPath.RECEIPT_POST, postedReceipt.path)
        val receiptIntent = receiptGateway.stagedIntents.single { it.action == LocalAction.RECEIPT_POST }
        val receiptLine = receiptIntent.lines.single()
        assertEquals(
            LocalScalarValue.Identifier(expectedLotId),
            receiptLine.values.single { it.field == LocalField.LOT_ID }.value,
        )
        assertEquals(
            LocalScalarValue.Text("2027-03-10T23:59:59Z"),
            receiptLine.values.single { it.field == LocalField.EXPIRY_AT }.value,
        )
    }

    @Test
    fun quickStockInBlocksMissingExpirySerialAndNonPurchasableBeforeReceivingApprove() = runBlocking {
        val skuId = DomainId.random()
        val unitId = DomainId.random()
        val warehouseRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(1))
        val supplierRef = LocalRecordReference(LocalRecordKind.SUPPLIER, DomainId.random(), Revision(1))
        val now = UtcInstant.parseCanonical("2027-03-10T10:00:00Z")

        // 1. Missing expiry on requiresExpiry=true blocks BEFORE staging RECEIVING_APPROVE
        val missingExpiryGw = LotTestWorkflowGateway(skuId, unitId, "LOT", requiresExpiry = true, canPurchase = true, hasExistingStock = false, supplierRef = supplierRef)
        val missingExpiryOutcome = executeQuickStockIn(
            workflows = missingExpiryGw,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "10",
            normalizedUnitCost = "5.00",
            reasonCode = "test",
            now = now,
            lotCode = "LOT-1",
            expiryDateIso = null,
        )
        assertIs<QuickStockInOutcome.ValidationBlocked>(missingExpiryOutcome)
        assertTrue(missingExpiryGw.stagedIntents.isEmpty(), "Must not commit orphaned RECEIVING_APPROVE when expiry is missing")

        // 2. SERIAL SKU blocks BEFORE staging RECEIVING_APPROVE
        val serialGw = LotTestWorkflowGateway(skuId, unitId, "SERIAL", requiresExpiry = false, canPurchase = true, hasExistingStock = false, supplierRef = supplierRef)
        val serialOutcome = executeQuickStockIn(
            workflows = serialGw,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "1",
            normalizedUnitCost = "500.00",
            reasonCode = "test",
            now = now,
        )
        assertIs<QuickStockInOutcome.ValidationBlocked>(serialOutcome)
        assertTrue(serialGw.stagedIntents.isEmpty(), "Must not commit orphaned RECEIVING_APPROVE for SERIAL SKU")

        // 3. Path B with canPurchase=false blocks BEFORE staging RECEIVING_APPROVE
        val nonPurchasableGw = LotTestWorkflowGateway(skuId, unitId, "QUANTITY", requiresExpiry = false, canPurchase = false, hasExistingStock = true, supplierRef = supplierRef)
        val nonPurchasableOutcome = executeQuickStockIn(
            workflows = nonPurchasableGw,
            skuId = skuId,
            warehouseRef = warehouseRef,
            rawQuantity = "5",
            normalizedUnitCost = "10.00",
            reasonCode = "test",
            now = now,
            supplierRefOverride = supplierRef,
        )
        assertIs<QuickStockInOutcome.ValidationBlocked>(nonPurchasableOutcome)
        assertTrue(nonPurchasableGw.stagedIntents.isEmpty(), "Must not commit orphaned RECEIVING_APPROVE for non-purchasable restock")
    }

    @Test
    fun validDocumentaryTextHandlesInvalidUtf16SurrogatesAndArabicDigitsNormalizeCleanly() {
        // Lone high surrogate, lone low surrogate, and reversed surrogate pair must return false without throwing.
        assertFalse(validDocumentaryText("INV-\uD800-1", 192))
        assertFalse(validDocumentaryText("INV-\uDC00-2", 192))
        assertFalse(validDocumentaryText("\uDC00\uD800", 192))
        // Control characters and blank still rejected
        assertFalse(validDocumentaryText("   ", 192))
        assertFalse(validDocumentaryText("INV\u0007", 192))
        // Valid ASCII, Arabic, and properly paired UTF-16 supplementary character pass
        assertTrue(validDocumentaryText("INV-2027-001", 192))
        assertTrue(validDocumentaryText("فاتورة مورد ٢٠٢٧", 192))
        assertTrue(validDocumentaryText("BOX \uD83D\uDCE6 12", 192))

        // Positive revision parsing accepts Western & Arabic-Indic digits while rejecting zero/leading-zero/signs
        assertEquals(Revision(12), parsePurchasingDocumentPositiveRevision("١٢"))
        assertEquals(Revision(7), parsePurchasingDocumentPositiveRevision("7"))
        assertNull(parsePurchasingDocumentPositiveRevision("0"))
        assertNull(parsePurchasingDocumentPositiveRevision("٠١"))
        assertNull(parsePurchasingDocumentPositiveRevision("-3"))
        assertNull(parsePurchasingDocumentPositiveRevision(" 5"))

        // Return promise days accept Arabic-Indic digits while rejecting leading zeroes & signs
        assertEquals(14, optionalReturnPromiseDays("١٤"))
        assertEquals(30, optionalReturnPromiseDays("30"))
        assertNull(optionalReturnPromiseDays(""))

        // Desktop dialog titles are cleanly single-language (no mixed EN / AR)
        val enSave = desktopDocumentDialogTitle(save = true, language = AppLanguage.ENGLISH)
        val arSave = desktopDocumentDialogTitle(save = true, language = AppLanguage.ARABIC)
        val enOpen = desktopDocumentDialogTitle(save = false, language = AppLanguage.ENGLISH)
        val arOpen = desktopDocumentDialogTitle(save = false, language = AppLanguage.ARABIC)
        assertFalse(enSave.contains("/"))
        assertFalse(arSave.contains("/"))
        assertFalse(enOpen.contains("/"))
        assertFalse(arOpen.contains("/"))
        assertNotEquals(enSave, arSave)
        assertNotEquals(enOpen, arOpen)

        // CatalogQuickAddBannerStore session cleanup
        val summary = QuickAddPublishedSummary(LocalText("Tea", "شاي"), openingStockPosted = false)
        val keyA = LocalSessionAttachmentKey(DomainId.random(), 1L)
        val keyB = LocalSessionAttachmentKey(DomainId.random(), 2L)
        CatalogQuickAddBannerStore.publish(keyA, summary)
        assertNotNull(CatalogQuickAddBannerStore.banner.value)
        CatalogQuickAddBannerStore.clearIfDifferentAttachment(keyA)
        assertNotNull(CatalogQuickAddBannerStore.banner.value)
        CatalogQuickAddBannerStore.clearIfDifferentAttachment(keyB)
        assertNull(CatalogQuickAddBannerStore.banner.value)
    }

    private class LotTestWorkflowGateway(
        private val skuId: DomainId,
        private val unitId: DomainId,
        private val trackingCode: String,
        private val requiresExpiry: Boolean,
        private val canPurchase: Boolean,
        private val hasExistingStock: Boolean,
        private val supplierRef: LocalRecordReference,
    ) : LocalWorkflowGateway by UnavailableLocalWorkflows {
        val stagedIntents = mutableListOf<LocalCommandIntent>()
        private val stagedOps = mutableMapOf<OperationId, LocalCommandIntent>()

        override suspend fun read(query: LocalWorkflowQuery): LocalReadResult = when (query.workflow) {
            LocalWorkflow.CATALOG -> {
                val ref = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1))
                LocalReadResult.Available(
                    LocalWorkflowPage(
                        workflow = LocalWorkflow.CATALOG,
                        records = listOf(LocalRecord(ref, LocalText("Milk", "حليب"))),
                        forms = emptyList(),
                        notice = LocalText("", ""),
                        priceControls = LocalPriceReadControls(
                            skuId = skuId,
                            unitId = unitId,
                            quantityScale = 0,
                            trackingCode = trackingCode,
                            requiresExpiry = requiresExpiry,
                            canPurchase = canPurchase,
                        ),
                    ),
                )
            }
            LocalWorkflow.INVENTORY -> {
                if (query.inventory == LocalInventorySection.OPENING) {
                    val basisId = query.reference?.parentId ?: DomainId.random()
                    val allocLine = LocalInputLine(
                        lineId = DomainId.random(),
                        values = listOf(
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1)))),
                        ),
                    )
                    val form = LocalActionForm(
                        action = LocalAction.STOCK_OPENING,
                        version = 1,
                        title = LocalText("Opening", "افتتاحي"),
                        fields = listOf(
                            LocalFormField.Scalar(
                                field = LocalField.EXPECTED_BASIS_REVISION,
                                label = LocalText("Rev", "مراجعة"),
                                kind = LocalInputKind.INTEGER,
                                initialValue = LocalScalarValue.Integer(1L),
                            ),
                            testLinesField(allocLine),
                        ),
                        explanation = LocalText("", ""),
                        confirmation = LocalText("", ""),
                    )
                    LocalReadResult.Available(
                        LocalWorkflowPage(
                            workflow = LocalWorkflow.INVENTORY,
                            records = emptyList(),
                            forms = listOf(form),
                            notice = LocalText("", ""),
                        ),
                    )
                } else {
                    val records = if (hasExistingStock) {
                        listOf(LocalRecord(LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(2)), LocalText("Stock", "مخزون")))
                    } else {
                        emptyList()
                    }
                    LocalReadResult.Available(
                        LocalWorkflowPage(LocalWorkflow.INVENTORY, records, emptyList(), LocalText("", "")),
                    )
                }
            }
            LocalWorkflow.RECEIVING -> {
                val initLine = LocalInputLine(
                    lineId = DomainId.random(),
                    values = listOf(
                        LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(DomainId.random())),
                        LocalScalarInput(LocalField.EXPECTED_ITEM_STORAGE_REVISION, LocalScalarValue.Integer(2L)),
                    ),
                )
                val form = LocalActionForm(
                    action = LocalAction.RECEIPT_POST,
                    version = 1,
                    title = LocalText("Receive", "استلام"),
                    fields = listOf(
                        LocalFormField.Scalar(
                            field = LocalField.EXPECTED_BASIS_REVISION,
                            label = LocalText("Rev", "مراجعة"),
                            kind = LocalInputKind.INTEGER,
                            initialValue = LocalScalarValue.Integer(1L),
                        ),
                        testLinesField(initLine),
                    ),
                    explanation = LocalText("", ""),
                    confirmation = LocalText("", ""),
                )
                LocalReadResult.Available(
                    LocalWorkflowPage(LocalWorkflow.RECEIVING, emptyList(), listOf(form), LocalText("", "")),
                )
            }
            else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList(), LocalText("", "")))
        }

        override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
            LocalReferenceResult.Available(
                LocalReferencePage(
                    query = query,
                    choices = listOf(LocalReferenceChoice(supplierRef, LocalText("Supplier A", "مورد أ"))),
                ),
            )

        override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
            stagedIntents += intent
            stagedOps[intent.operationId] = intent
            return LocalStageResult.Staged(
                LocalPendingOperation(
                    operationId = intent.operationId,
                    action = intent.action,
                    label = LocalText("Staged", "محفوظ"),
                ),
            )
        }

        override suspend fun submit(operationId: OperationId): LocalOperationResult =
            LocalOperationResult.Recorded(
                operationId = operationId,
                decision = LocalRecordedDecision.APPLIED,
                message = LocalText("OK", "تم"),
            )

        override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
            LocalAcknowledgementResult.Acknowledged(operationId)

        private fun testLinesField(line: LocalInputLine): LocalFormField.Lines = LocalFormField.Lines(
            field = LocalField.LINES,
            label = LocalText("Lines", "سطور"),
            columns = line.values.map { input ->
                val kind = when (input.value) {
                    is LocalScalarValue.Identifier -> LocalInputKind.IDENTIFIER
                    is LocalScalarValue.Reference -> LocalInputKind.REFERENCE
                    is LocalScalarValue.Integer -> LocalInputKind.INTEGER
                    is LocalScalarValue.Decimal -> LocalInputKind.DECIMAL
                    is LocalScalarValue.Flag -> LocalInputKind.CHECKBOX
                    is LocalScalarValue.Choice -> LocalInputKind.CHOICE
                    else -> LocalInputKind.TEXT
                }
                LocalFormField.Scalar(
                    field = input.field,
                    label = LocalText(input.field.name, input.field.name),
                    kind = kind,
                )
            },
            initialLines = listOf(line),
        )
    }
}
