package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.*

/**
 * Native Room/SQLite end-to-end verification for #141 & #18 (Resumable bulk opening stock & value):
 * 1. Plans a multi-SKU, >16-slice bulk opening batch (20 positive slices across 2 SKUs including
 *    18 lot slices on one SKU spanning Chunk 0 and Chunk 1, plus 1 explicit ZERO allocation) through
 *    the live `LocalWorkflow.INVENTORY` (`LocalInventorySection.OPENING`) gateway.
 * 2. Commits Chunk 0 (16 slices) via `OPENING_BULK_COMMIT_NEXT_CHUNK`, simulates a cold crash/restart
 *    (`f.reopen()`) BEFORE `OPENING_BULK_RECORD_CHUNK` runs, and proves the gateway automatically
 *    reconciles the already-committed deterministic receipt without duplicating stock.
 * 3. Simulates a second cold crash/restart (`f.reopen()`) between Chunk 0 and Chunk 1, resumes
 *    Chunk 1 (remaining 2 lots of the same SKU + 2 slices of the second SKU) via gateway, confirms
 *    the checkpoint to `COMPLETED (2/2)`, and verifies exact quantity & value conservation.
 * 4. Verifies forged-receipt / already-complete refusals, preserved first-entry protection
 *    (`OPENING_ALREADY_ESTABLISHED` / `EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY` for prior stock
 *    from a different basis), `INVENTORY_COST_READ` redaction & retained lookup denial, `LAN_BUSINESS`
 *    RPC gating, and full cold startup replay (`f.reopen()`).
 */
class ResumableBulkOpeningGatewayNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)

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

    @Test
    fun liveOpeningWorkflowPlansCommitsReconcilesCrashResumesAcrossColdReopenAndEnforcesAuthority() = runBlocking {
        // Supervisor has PURCHASING_READ + INVENTORY_QUANTITY_READ + INVENTORY_ADJUST, but NO INVENTORY_COST_READ!
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ),
            extraSupervisorActions = setOf(
                SecurityAction.PURCHASING_READ,
                SecurityAction.INVENTORY_QUANTITY_READ,
                SecurityAction.INVENTORY_ADJUST,
                SecurityAction.CATALOG_READ,
            ),
        )
        try {
            f.install()
            f.enrollSupervisor()

            val each = id()
            val wh = id()
            val skuBulk = id()
            val skuSecond = id()
            val skuZero = id()
            val skuPrior = id()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.bulk141")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            suspend fun installSku(skuId: DomainId, code: String, tracking: LocalTrackingV1) {
                val productId = id()
                val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Bulk $code", "صنف $code"), code, emptyList(), each, 0,
                    tracking, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installSku(skuBulk, "BULK-LOT-18", LocalTrackingV1.LOT)
            installSku(skuSecond, "BULK-STD-2", LocalTrackingV1.QUANTITY)
            installSku(skuZero, "BULK-ZERO", LocalTrackingV1.QUANTITY)
            installSku(skuPrior, "BULK-PRIOR", LocalTrackingV1.QUANTITY)
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            // Approve a multi-SKU opening basis:
            // - allocBulk: 18 lot slices (36 units / 360.00 EGP) -> spans Chunk 0 (16) and Chunk 1 (2)!
            // - allocSecond: 2 slices (6 units / 60.00 EGP) -> lands in Chunk 1!
            // - allocZero: explicit ZERO confirmation!
            val basisId = id()
            val allocA = id()
            val allocB = id()
            val (allocBulk, allocSecond) = if (allocA.value < allocB.value) allocA to allocB else allocB to allocA
            val allocZero = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBulk, skuBulk, wh, Quantity(each, 36, 0), money(36_000), false),
                            LocalApprovedStockLineV1(allocSecond, skuSecond, wh, Quantity(each, 6, 0), money(6_000), false),
                            LocalApprovedStockLineV1(allocZero, skuZero, wh, Quantity(each, 10, 0), money(10_000), false),
                        ),
                    ),
                ),
            )

            val batchId = id()
            val planOp = op()
            val expectedReceipt0 = localBulkOpeningChunkReceiptId(batchId, 0)
            val expectedReceipt1 = localBulkOpeningChunkReceiptId(batchId, 1)

            // === Step 1: Plan the 20-slice batch through the live OPENING gateway ===
            var ownerSession: BranchUiSession? = f.uiOwner()
            try {
                val owner = checkNotNull(ownerSession)
                val basisPage = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.INVENTORY,
                            reference = LocalRecordReference(LocalRecordKind.RECEIVING_BASIS, basisId),
                            inventory = LocalInventorySection.OPENING,
                        ),
                    ),
                ).page
                assertTrue(
                    basisPage.forms.any { it.action == LocalAction.OPENING_BULK_PLAN },
                    "Live opening basis page must offer OPENING_BULK_PLAN form",
                )
                assertFalse(
                    basisPage.notice?.english?.contains("remain required, not supplied") == true,
                    "Stale unimplemented notice must be replaced",
                )

                // Regression (#141 defect 2): conflicting expiries for the same SKU/lot across chunks must be
                // rejected BEFORE claiming the basis so a corrected plan on the same basis still succeeds.
                val conflictLot = id()
                val expiryA = UtcInstant.parseCanonical("2027-06-01T00:00:00Z")
                val expiryB = UtcInstant.parseCanonical("2027-09-01T00:00:00Z")
                val conflictingSlices = (1..17).map { idx ->
                    val lot = if (idx == 1 || idx == 17) conflictLot else id()
                    val exp = if (idx == 1) expiryA else if (idx == 17) expiryB else null
                    LocalBulkOpeningSliceInputV1(
                        id(), allocBulk, skuBulk, wh, Quantity(each, 1, 0), money(1_000),
                        lotId = lot, expiresAt = exp, disposition = LocalReceiptDisposition.RELEASED,
                    )
                }
                val conflictingPlanReply = assertIs<MutationReply.Recorded>(
                    f.execute(
                        LocalBulkOpeningCodec.command(
                            op(),
                            LocalBulkOpeningRequestV1.PlanBatch(
                                id(), basisId, Revision(0), conflictingSlices, listOf(allocZero), "synthetic.expiry.conflict",
                            ),
                        ),
                    ),
                )
                assertFalse(conflictingPlanReply.committed, "Conflicting SKU/lot expiries across chunks must be refused")
                assertEquals(
                    LocalBulkOpeningRefusalV1.PLANNING_REJECTED,
                    assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(conflictingPlanReply.result)).reason,
                )

                val sliceLines = (1..18).map {
                    LocalInputLine(
                        id(),
                        listOf(
                            LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(allocBulk)),
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(skuBulk)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(wh)),
                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("2")),
                            LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal("20.00")),
                            LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice(LocalReceiptDisposition.RELEASED.name)),
                            LocalScalarInput(LocalField.LOT_ID, LocalScalarValue.Identifier(id())),
                        ),
                    )
                } + (1..2).map {
                    LocalInputLine(
                        id(),
                        listOf(
                            LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(allocSecond)),
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(skuSecond)),
                            LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(wh)),
                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("3")),
                            LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal("30.00")),
                            LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice(LocalReceiptDisposition.RELEASED.name)),
                        ),
                    )
                }

                val planIntent = LocalCommandIntent(
                    operationId = planOp,
                    action = LocalAction.OPENING_BULK_PLAN,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.RECEIVING_BASIS, basisId, Revision(0)),
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                        LocalScalarInput(LocalField.EXPECTED_BASIS_REVISION, LocalScalarValue.Integer(0L)),
                        LocalScalarInput(LocalField.ZERO_ALLOCATION_IDS, LocalScalarValue.Text(allocZero.value)),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("synthetic.opening.bulk141")),
                    ),
                    lineField = LocalField.LINES,
                    lines = sliceLines,
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(planIntent))
                val planRec = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(planOp))
                assertEquals(LocalRecordedDecision.APPLIED, planRec.decision, planRec.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(planOp))

                // Read batch page -> offers OPENING_BULK_COMMIT_NEXT_CHUNK for Chunk 0!
                val batchPage0 = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.INVENTORY,
                            reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId),
                            inventory = LocalInventorySection.OPENING,
                        ),
                    ),
                ).page
                assertEquals(listOf(LocalAction.OPENING_BULK_COMMIT_NEXT_CHUNK), batchPage0.forms.map { it.action })

                // Regression (#141 defect 1 - Chunk 0): a mismatched opening receipt using Chunk 0's receipt ID
                // (different quantity still inside approved ceiling) must be refused inside stock posting,
                // leaving stock, value, allowance, and receipt identity untouched so the real Chunk 0 still posts.
                val plannedBatch0 = LocalBulkOpeningCodec.decodePage(
                    assertIs<ReadReply.Data>(
                        f.read(LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = true))),
                    ).payload,
                ).items.single()
                val chunk0 = plannedBatch0.chunks[0]
                val mismatchedChunk0Lines = chunk0.slices.mapIndexed { idx, s ->
                    val qty = if (idx == 0) Quantity(each, 1, 0) else s.quantity
                    LocalGoodsReceiptLine(
                        lineId = id(),
                        allocationId = s.allocationId,
                        sourceId = s.sourceId,
                        skuId = s.skuId,
                        warehouseId = s.warehouseId,
                        quantity = qty,
                        conversion = null,
                        lotId = s.lotId,
                        expiresAt = s.expiresAt,
                        disposition = s.disposition,
                        originalValue = checkNotNull(s.ownedValue),
                        serialId = s.serialId,
                        serialCode = s.serialCode,
                    )
                }
                val mismatchedChunk0Reply = f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0.chunkReceiptId, basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuBulk, null)),
                            mismatchedChunk0Lines, plannedBatch0.reasonCode,
                        ),
                    ),
                )
                assertFalse(
                    assertIs<MutationReply.Recorded>(mismatchedChunk0Reply).committed,
                    "Mismatched Chunk 0 opening receipt must return a recorded refusal and never commit, got: $mismatchedChunk0Reply",
                )
                assertNull(
                    LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuBulk))).payload).itemStorageRevision,
                    "Refused mismatched Chunk 0 must leave stock completely untouched",
                )

                // === Step 2: Commit Chunk 0 (16 slices of skuBulk), then CRASH BEFORE RecordChunkCommitted! ===
                val commit0Op = op()
                val commit0Intent = LocalCommandIntent(
                    operationId = commit0Op,
                    action = LocalAction.OPENING_BULK_COMMIT_NEXT_CHUNK,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId, Revision(1)),
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.CHUNK_INDEX, LocalScalarValue.Integer(0L)),
                        LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(expectedReceipt0)),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(commit0Intent))
                val commit0Rec = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(commit0Op))
                assertEquals(LocalRecordedDecision.APPLIED, commit0Rec.decision, commit0Rec.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(commit0Op))
            } finally {
                ownerSession?.close()
                ownerSession = null
            }

            // === CRASH 1: Cold restart AFTER Chunk 0 receipt committed, BEFORE checkpoint recorded! ===
            f.reopen()

            // Reopen gateway -> MUST detect Chunk 0 receipt is ALREADY committed and offer OPENING_BULK_RECORD_CHUNK!
            ownerSession = f.uiOwner()
            try {
                val owner = checkNotNull(ownerSession)
                val afterCrash1Page = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.INVENTORY,
                            reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId),
                            inventory = LocalInventorySection.OPENING,
                        ),
                    ),
                ).page
                assertEquals(
                    listOf(LocalAction.OPENING_BULK_RECORD_CHUNK),
                    afterCrash1Page.forms.map { it.action },
                    "After crash between receipt commit and checkpoint, gateway must offer RECORD_CHUNK (never duplicate Chunk 0)",
                )

                val recChunk0Op = op()
                val recChunk0Intent = LocalCommandIntent(
                    operationId = recChunk0Op,
                    action = LocalAction.OPENING_BULK_RECORD_CHUNK,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId, Revision(1)),
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.EXPECTED_STORAGE_REVISION, LocalScalarValue.Integer(1L)),
                        LocalScalarInput(LocalField.CHUNK_INDEX, LocalScalarValue.Integer(0L)),
                        LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(expectedReceipt0)),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(recChunk0Intent))
                val recChunk0Res = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(recChunk0Op))
                assertEquals(LocalRecordedDecision.APPLIED, recChunk0Res.decision, recChunk0Res.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(recChunk0Op))
            } finally {
                ownerSession?.close()
                ownerSession = null
            }

            // === CRASH 2: Cold restart BETWEEN Chunk 0 checkpoint and Chunk 1 execution! ===
            f.reopen()

            // Forged-receipt refusal before Chunk 1 commits: Master MUST refuse advancing Chunk 1 with an uncommitted receipt!
            val forgedReceiptReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(2), 1, expectedReceipt1),
                    ),
                ),
            )
            assertFalse(forgedReceiptReply.committed)
            assertEquals(
                LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(forgedReceiptReply.result)).reason,
            )

            // Resume Chunk 1 via gateway -> commits remaining 2 lots of skuBulk (same-basis continuation!) + 2 slices of skuSecond!
            ownerSession = f.uiOwner()
            try {
                val owner = checkNotNull(ownerSession)
                val resumedPage1 = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.INVENTORY,
                            reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId),
                            inventory = LocalInventorySection.OPENING,
                        ),
                    ),
                ).page
                assertEquals(listOf(LocalAction.OPENING_BULK_COMMIT_NEXT_CHUNK), resumedPage1.forms.map { it.action })

                val commit1Op = op()
                val commit1Intent = LocalCommandIntent(
                    operationId = commit1Op,
                    action = LocalAction.OPENING_BULK_COMMIT_NEXT_CHUNK,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId, Revision(2)),
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.CHUNK_INDEX, LocalScalarValue.Integer(1L)),
                        LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(expectedReceipt1)),
                    ),
                )
                // Regression (#141 defect 1 - Chunk 1): a mismatched continuation receipt using Chunk 1's receipt ID
                // (altered quantity still within ceiling) must be refused inside stock posting without stranding
                // Chunk 1's receipt identity or altering Chunk 0's committed stock/value.
                val plannedBatch1 = LocalBulkOpeningCodec.decodePage(
                    assertIs<ReadReply.Data>(
                        f.read(LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = true))),
                    ).payload,
                ).items.single()
                val chunk1 = plannedBatch1.chunks[1]
                val skuBulkRevBeforeChunk1 = checkNotNull(
                    LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuBulk))).payload).itemStorageRevision,
                )
                val mismatchedChunk1Lines = chunk1.slices.mapIndexed { idx, s ->
                    val qty = if (idx == 0) Quantity(each, 1, 0) else s.quantity
                    LocalGoodsReceiptLine(
                        lineId = id(),
                        allocationId = s.allocationId,
                        sourceId = s.sourceId,
                        skuId = s.skuId,
                        warehouseId = s.warehouseId,
                        quantity = qty,
                        conversion = null,
                        lotId = s.lotId,
                        expiresAt = s.expiresAt,
                        disposition = s.disposition,
                        originalValue = checkNotNull(s.ownedValue),
                        serialId = s.serialId,
                        serialCode = s.serialCode,
                    )
                }
                val mismatchedChunk1Reply = f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk1.chunkReceiptId, basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuBulk, skuBulkRevBeforeChunk1), LocalStockItemVersion(skuSecond, null)),
                            mismatchedChunk1Lines, plannedBatch1.reasonCode,
                        ),
                    ),
                )
                assertFalse(
                    assertIs<MutationReply.Recorded>(mismatchedChunk1Reply).committed,
                    "Mismatched Chunk 1 opening receipt must return a recorded refusal and never commit, got: $mismatchedChunk1Reply",
                )
                val costBulkBeforeChunk1 = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuBulk))).payload).rows.single()
                assertEquals(Quantity(each, 32, 0), costBulkBeforeChunk1.quantity)
                assertEquals(money(32_000), costBulkBeforeChunk1.carryingValue)
                assertNull(
                    LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSecond))).payload).itemStorageRevision,
                    "Refused mismatched Chunk 1 must leave skuSecond untouched",
                )

                assertIs<LocalStageResult.Staged>(owner.workflows.stage(commit1Intent))
                val commit1Rec = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(commit1Op))
                assertEquals(LocalRecordedDecision.APPLIED, commit1Rec.decision, commit1Rec.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(commit1Op))

                // Confirm Chunk 1 checkpoint -> batch transitions to COMPLETED (2/2)!
                val recChunk1Op = op()
                val recChunk1Intent = LocalCommandIntent(
                    operationId = recChunk1Op,
                    action = LocalAction.OPENING_BULK_RECORD_CHUNK,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId, Revision(2)),
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.EXPECTED_STORAGE_REVISION, LocalScalarValue.Integer(2L)),
                        LocalScalarInput(LocalField.CHUNK_INDEX, LocalScalarValue.Integer(1L)),
                        LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(expectedReceipt1)),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(recChunk1Intent))
                val recChunk1Res = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(recChunk1Op))
                assertEquals(LocalRecordedDecision.APPLIED, recChunk1Res.decision, recChunk1Res.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(recChunk1Op))

                val completedPage = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.INVENTORY,
                            reference = LocalRecordReference(LocalRecordKind.OPENING_BULK_BATCH, batchId),
                            inventory = LocalInventorySection.OPENING,
                        ),
                    ),
                ).page
                assertTrue(completedPage.forms.isEmpty(), "Completed bulk opening batch must offer no further commit forms")
            } finally {
                ownerSession?.close()
                ownerSession = null
            }

            // Extra RecordChunkCommitted on completed batch MUST BE REFUSED (ALREADY_COMPLETE).
            val alreadyCompleteReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(3), 2, id()),
                    ),
                ),
            )
            assertFalse(alreadyCompleteReply.committed)
            assertEquals(
                LocalBulkOpeningRefusalV1.ALREADY_COMPLETE,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(alreadyCompleteReply.result)).reason,
            )

            // === Step 4: First-entry protection remains ironclad for a SKU with stock from a DIFFERENT basis ===
            val priorBasisId = id(); val priorAlloc = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        priorBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(priorAlloc, skuPrior, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), priorBasisId, Revision(0), listOf(LocalStockItemVersion(skuPrior, null)),
                            listOf(LocalGoodsReceiptLine(id(), priorAlloc, id(), skuPrior, wh, Quantity(each, 5, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000))),
                            "synthetic.prior.open",
                        ),
                    ),
                ),
            )
            val secondBasisForPrior = id(); val secondAllocForPrior = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        secondBasisForPrior, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(secondAllocForPrior, skuPrior, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            val conflictBatchReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            id(), secondBasisForPrior, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(id(), secondAllocForPrior, skuPrior, wh, Quantity(each, 2, 0), money(2_000))),
                            emptyList(), "synthetic.conflict.batch",
                        ),
                    ),
                ),
            )
            assertFalse(conflictBatchReply.committed)
            assertEquals(
                LocalBulkOpeningRefusalV1.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(conflictBatchReply.result)).reason,
            )

            // === Step 5: Cost authority & LAN_BUSINESS RPC gating ===
            val noCostCreds = f.supervisorCredentials()
            val qtyOnlyBatch = LocalBulkOpeningCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.readAs(noCostCreds, LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = false))),
                ).payload,
            ).items.single()
            assertEquals(LocalBulkOpeningBatchStatusV1.COMPLETED, qtyOnlyBatch.status)
            assertNull(qtyOnlyBatch.totalOwnedValue, "Cost-unauthorized read must redact totalOwnedValue")
            assertTrue(qtyOnlyBatch.chunks.all { it.chunkTotalValue == null && it.slices.all { s -> s.ownedValue == null } })
            assertEquals(
                ReadFailure.AUTHORIZATION_DENIED,
                assertIs<ReadReply.Unavailable>(
                    f.readAs(noCostCreds, LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = true))),
                ).reason,
            )
            val rpcRead = LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = true))
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(rpcRead, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)),
            )
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(rpcRead, LocalMasterRpcWorkflowProfile.WAREHOUSES)),
            )

            // === Step 6: Final cold reopen — verify exact quantity & value conservation across both chunks ===
            f.reopen()
            val persistedBatch = LocalBulkOpeningCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = batchId, includeCosts = true))),
                ).payload,
            ).items.single()
            assertEquals(LocalBulkOpeningBatchStatusV1.COMPLETED, persistedBatch.status)
            assertEquals(2, persistedBatch.committedChunks.size)
            assertEquals(money(42_000), persistedBatch.totalOwnedValue)
            assertEquals(listOf(allocZero), persistedBatch.explicitZeroAllocations)

            val costBulk = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuBulk))).payload).rows.single()
            assertEquals(Quantity(each, 36, 0), costBulk.quantity)
            assertEquals(money(36_000), costBulk.carryingValue)
            val costSecond = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuSecond))).payload).rows.single()
            assertEquals(Quantity(each, 6, 0), costSecond.quantity)
            assertEquals(money(6_000), costSecond.carryingValue)
            val qtyZero = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuZero))).payload)
            assertNull(qtyZero.itemStorageRevision, "Explicit ZERO allocation must leave zero stock rows")

            // === Step 7: Direct opening continuation guard (cross-basis & unauthorized manual same-basis opening) ===
            // Verified via rejection probe after unmodified cold reopen so exact LocalStockFailure codes are asserted cleanly.
            f.reopenWithStockRejectionProbe()
            val priorRev = checkNotNull(LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuPrior))).payload).itemStorageRevision)
            f.captureProbeStockRejection = true
            f.lastProbeStockFailure = null
            val crossBasisOpeningReply = f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), secondBasisForPrior, Revision(0), listOf(LocalStockItemVersion(skuPrior, priorRev)),
                        listOf(LocalGoodsReceiptLine(id(), secondAllocForPrior, id(), skuPrior, wh, Quantity(each, 2, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(2_000))),
                        "synthetic.cross.basis.open",
                    ),
                ),
            )
            assertTrue(
                crossBasisOpeningReply !is MutationReply.Recorded || !crossBasisOpeningReply.committed,
                "Cross-basis second opening on established SKU must never commit, got: $crossBasisOpeningReply",
            )
            assertEquals(LocalStockFailure.OPENING_ALREADY_ESTABLISHED, f.lastProbeStockFailure)

            // Same-basis manual second opening WITHOUT a planned continuation chunk receipt MUST ALSO BE REFUSED!
            f.lastProbeStockFailure = null
            val manualSameBasisReply = f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), priorBasisId, Revision(0), listOf(LocalStockItemVersion(skuPrior, priorRev)),
                        listOf(LocalGoodsReceiptLine(id(), priorAlloc, id(), skuPrior, wh, Quantity(each, 1, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(1_000))),
                        "synthetic.manual.same.basis.open",
                    ),
                ),
            )
            f.captureProbeStockRejection = false
            assertTrue(
                manualSameBasisReply !is MutationReply.Recorded || !manualSameBasisReply.committed,
                "Unauthorized manual second opening on same basis must never commit, got: $manualSameBasisReply",
            )
            assertEquals(LocalStockFailure.OPENING_ALREADY_ESTABLISHED, f.lastProbeStockFailure)
            val priorCostAfter = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuPrior))).payload).rows.single()
            assertEquals(Quantity(each, 5, 0), priorCostAfter.quantity)
            assertEquals(money(5_000), priorCostAfter.carryingValue)
        } finally {
            f.close()
        }
    }

    @Test
    fun bulkOpeningListPaginatesCleanlyWithinStoredBytesCeiling() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.paged141")))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            // Create 14 individually valid batches on 14 distinct SKUs (~6-8 KiB each -> >85 KiB combined, exceeding 65,536 bytes).
            val createdBatchIds = linkedSetOf<DomainId>()
            repeat(14) { index ->
                val sku = id(); val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, sku, productId, Revision(1), Revision(1),
                    LocalNamesV1("Paged SKU $index", "صنف مفهرس $index"), "SKU-PAGED-$index", emptyList(), each, 0,
                    LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Paged Product $index", "منتج مفهرس $index"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, sku, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
                val basisId = id()
                val allocId = id()
                val batchId = id()
                configure(
                    LocalConfigurationRequestV1.ApproveReceiving(
                        LocalReceivingApprovalV1(
                            basisId, LocalBasisKindV1.OPENING, null, at, null,
                            listOf(LocalApprovedStockLineV1(allocId, sku, wh, Quantity(each, 32, 0), money(32_000), false)),
                        ),
                    ),
                )
                val slices = (1..16).map {
                    LocalBulkOpeningSliceInputV1(
                        id(), allocId, sku, wh, Quantity(each, 1, 0), money(1_000),
                        lotId = id(), disposition = LocalReceiptDisposition.RELEASED,
                    )
                }
                val reply = assertIs<MutationReply.Recorded>(
                    f.execute(
                        LocalBulkOpeningCodec.command(
                            op(),
                            LocalBulkOpeningRequestV1.PlanBatch(batchId, basisId, Revision(0), slices, emptyList(), "synthetic.page.batch"),
                        ),
                    ),
                )
                assertTrue(reply.committed, "Batch plan $batchId should commit")
                createdBatchIds += batchId
            }

            // Enumerate all batches via cursor pagination without ever exceeding StoredBytes (65,536 bytes).
            val enumerated = mutableListOf<DomainId>()
            var cursor: DomainId? = null
            var pages = 0
            do {
                val data = assertIs<ReadReply.Data>(
                    f.read(LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(after = cursor, limit = LocalBulkOpeningQueryV1.MAX_PAGE_SIZE, includeCosts = true))),
                )
                assertTrue(data.payload.size <= 65_536, "Page payload ${data.payload.size} exceeded StoredBytes ceiling")
                val page = LocalBulkOpeningCodec.decodePage(data.payload)
                assertTrue(page.items.isNotEmpty(), "Non-terminal page must contain at least one batch")
                enumerated += page.items.map { it.batchId }
                cursor = page.nextAfter
                pages += 1
                assertTrue(pages <= 20, "Pagination loop did not terminate cleanly")
            } while (cursor != null)

            assertTrue(pages >= 2, "Combined >65 KiB batch list must split across >= 2 pages, got $pages")
            assertEquals(createdBatchIds.size, enumerated.size, "Must enumerate every batch without duplicates")
            assertEquals(createdBatchIds, enumerated.toSet(), "Enumerated batch IDs must match created set exactly")
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 2 (two-basis receipt-ID reservation):
     * - Planning Batch A reserves every chunk receipt ID globally.
     * - An otherwise valid opening on unrelated Basis B (or non-opening receiving) attempting to use
     *   Batch A's Chunk 0 or Chunk 1 receipt ID is refused cleanly (SOURCE_ALREADY_USED) without
     *   consuming the document ID or writing stock.
     * - Batch A subsequently commits Chunk 0 and Chunk 1 and completes across cold reopen.
     * - Planning a new batch whose deterministic Chunk 0 receipt ID is already occupied by an earlier
     *   receipt is refused cleanly (ALREADY_EXISTS) without claiming the basis.
     */
    @Test
    fun unrelatedOpeningBasisCannotConsumePlannedChunkReceiptId() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuA = id(); val skuB = id(); val skuC = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.two.basis.141")))

            suspend fun installSku(skuId: DomainId, code: String, tracking: LocalTrackingV1 = LocalTrackingV1.LOT) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    tracking, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installSku(skuA, "TB-A")
            installSku(skuB, "TB-B", LocalTrackingV1.QUANTITY)
            installSku(skuC, "TB-C", LocalTrackingV1.QUANTITY)
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            // Approve unrelated Opening Basis A (skuA, 17 lot slices -> 2 chunks) and Opening Basis B (skuB).
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocB = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuA, wh, Quantity(each, 17, 0), money(17_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocB, skuB, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )

            val batchA = id()
            val slicesA = (1..17).map {
                LocalBulkOpeningSliceInputV1(
                    id(), allocA, skuA, wh, Quantity(each, 1, 0), money(1_000),
                    lotId = id(), disposition = LocalReceiptDisposition.RELEASED,
                )
            }
            val planAReply = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(batchA, basisA, Revision(0), slicesA, emptyList(), "synthetic.batch.a"),
                    ),
                ),
            )
            val plannedA = assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(planAReply.result)).batch
            assertEquals(2, plannedA.chunks.size)
            val chunk0ReceiptId = plannedA.chunks[0].chunkReceiptId
            val chunk1ReceiptId = plannedA.chunks[1].chunkReceiptId

            // Attack 1: Unrelated Basis B tries to consume Batch A's Chunk 0 receipt ID!
            val stealChunk0Reply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0ReceiptId, basisB, Revision(0), listOf(LocalStockItemVersion(skuB, null)),
                            listOf(LocalGoodsReceiptLine(id(), allocB, id(), skuB, wh, Quantity(each, 2, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(2_000))),
                            "synthetic.steal.chunk0",
                        ),
                    ),
                ),
            )
            assertFalse(stealChunk0Reply.committed, "Basis B must not consume Batch A's Chunk 0 receipt ID")
            assertEquals("stock.source_already_used", stealChunk0Reply.code)

            // Attack 2: Unrelated Basis B tries to consume Batch A's Chunk 1 receipt ID!
            val stealChunk1Reply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk1ReceiptId, basisB, Revision(0), listOf(LocalStockItemVersion(skuB, null)),
                            listOf(LocalGoodsReceiptLine(id(), allocB, id(), skuB, wh, Quantity(each, 2, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(2_000))),
                            "synthetic.steal.chunk1",
                        ),
                    ),
                ),
            )
            assertFalse(stealChunk1Reply.committed, "Basis B must not consume Batch A's Chunk 1 receipt ID")
            assertEquals("stock.source_already_used", stealChunk1Reply.code)
            assertNull(
                LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuB))).payload).itemStorageRevision,
                "Refused theft attempts on Basis B must leave skuB untouched",
            )

            // Batch A MUST still commit both Chunk 0 and Chunk 1 and reach COMPLETED!
            fun chunkRequest(chunk: LocalBulkOpeningChunkV1, skuARev: Revision?): LocalGoodsReceiptRequest =
                LocalGoodsReceiptRequest(
                    chunk.chunkReceiptId, basisA, Revision(0),
                    listOf(LocalStockItemVersion(skuA, skuARev)),
                    chunk.slices.map { s ->
                        LocalGoodsReceiptLine(
                            id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                            s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                            s.serialId, s.serialCode,
                        )
                    },
                    plannedA.reasonCode,
                )

            applied(f.execute(LocalStockRelationalCommandsV2.opening(op(), chunkRequest(plannedA.chunks[0], null))))
            applied(f.execute(LocalBulkOpeningCodec.command(op(), LocalBulkOpeningRequestV1.RecordChunkCommitted(batchA, Revision(1), 0, chunk0ReceiptId))))
            val skuARevAfter0 = checkNotNull(
                LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuA))).payload).itemStorageRevision,
            )
            applied(f.execute(LocalStockRelationalCommandsV2.opening(op(), chunkRequest(plannedA.chunks[1], skuARevAfter0))))
            val completeA = applied(f.execute(LocalBulkOpeningCodec.command(op(), LocalBulkOpeningRequestV1.RecordChunkCommitted(batchA, Revision(2), 1, chunk1ReceiptId))))
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completeA.result)).batch.status,
            )

            // Pre-existing receipt check during planning: Basis B legitimately posts a receipt whose ID
            // matches a future batch's deterministic Chunk 0 receipt ID; planning that colliding batch
            // on Basis C MUST refuse ALREADY_EXISTS without claiming Basis C!
            val collidingBatchC = id()
            val occupiedReceiptId = localBulkOpeningChunkReceiptId(collidingBatchC, 0)
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            occupiedReceiptId, basisB, Revision(0), listOf(LocalStockItemVersion(skuB, null)),
                            listOf(LocalGoodsReceiptLine(id(), allocB, id(), skuB, wh, Quantity(each, 5, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000))),
                            "synthetic.legit.basis.b",
                        ),
                    ),
                ),
            )
            val basisC = id(); val allocC = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisC, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocC, skuC, wh, Quantity(each, 3, 0), money(3_000), false)),
                    ),
                ),
            )
            val collidingPlanReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            collidingBatchC, basisC, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(id(), allocC, skuC, wh, Quantity(each, 3, 0), money(3_000))),
                            emptyList(), "synthetic.colliding.c",
                        ),
                    ),
                ),
            )
            assertFalse(collidingPlanReply.committed)
            assertEquals(
                LocalBulkOpeningRefusalV1.ALREADY_EXISTS,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(collidingPlanReply.result)).reason,
            )
            // Basis C was NOT claimed -> a fresh batch ID succeeds cleanly on Basis C!
            val freshBatchC = id()
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            freshBatchC, basisC, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(id(), allocC, skuC, wh, Quantity(each, 3, 0), money(3_000))),
                            emptyList(), "synthetic.fresh.c",
                        ),
                    ),
                ),
            )

            // Cold reopen must verify all recorded refusals and commits cleanly!
            f.reopen()
            val costA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuA))).payload).rows.single()
            assertEquals(Quantity(each, 17, 0), costA.quantity)
            assertEquals(money(17_000), costA.carryingValue)
            val costB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuB))).payload).rows.single()
            assertEquals(Quantity(each, 5, 0), costB.quantity)
            assertEquals(money(5_000), costB.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 3 (exact-1-unit serial rule during planning):
     * For an approved ceiling of 2 EACH on a SERIAL-tracked SKU, a single QUARANTINE slice with
     * quantity 2 and one serial ID/code MUST be refused during planning (PLANNING_REJECTED)
     * BEFORE claiming the basis, allowing a corrected 2 x 1-unit plan on the same basis to succeed.
     */
    @Test
    fun serializedSliceAboveOneBaseUnitIsRefusedBeforeClaimingBasis() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id(); val skuSer = id(); val productId = id(); val pubId = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.serial.141")))
            val pub = LocalPublishedSkuV1(
                company, pubId, skuSer, productId, Revision(1), Revision(1),
                LocalNamesV1("Serial SKU", "صنف تسلسلي"), "SKU-SER-141", emptyList(), each, 0,
                LocalTrackingV1.SERIAL, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "500"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                ),
                productDefinition = LocalPublishedProductV1(
                    productId, Revision(0), LocalNamesV1("Serial Product", "منتج تسلسلي"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuSer, LocalConfigurationCodec.canonicalPublication(pub)),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val basisId = id(); val allocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocId, skuSer, wh, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )

            // Invalid plan: quantity=2 against a single serial ID/code in QUARANTINE.
            val badBatchId = id()
            val badReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            badBatchId, basisId, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(
                                    id(), allocId, skuSer, wh, Quantity(each, 2, 0), money(20_000),
                                    serialId = id(), serialCode = "SN-TWO-UNITS",
                                    disposition = LocalReceiptDisposition.QUARANTINE,
                                ),
                            ),
                            emptyList(), "synthetic.bad.serial.qty2",
                        ),
                    ),
                ),
            )
            assertFalse(badReply.committed, "Quantity 2 on one serial must be refused during planning")
            assertEquals(
                LocalBulkOpeningRefusalV1.PLANNING_REJECTED,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(badReply.result)).reason,
            )

            // Corrected plan on the SAME basis: 2 x 1-unit slices with distinct serials MUST succeed!
            val goodBatchId = id()
            val ser1 = id(); val ser2 = id()
            val goodReply = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            goodBatchId, basisId, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(
                                    id(), allocId, skuSer, wh, Quantity(each, 1, 0), money(10_000),
                                    serialId = ser1, serialCode = "SN-UNIT-1",
                                    disposition = LocalReceiptDisposition.QUARANTINE,
                                ),
                                LocalBulkOpeningSliceInputV1(
                                    id(), allocId, skuSer, wh, Quantity(each, 1, 0), money(10_000),
                                    serialId = ser2, serialCode = "SN-UNIT-2",
                                    disposition = LocalReceiptDisposition.QUARANTINE,
                                ),
                            ),
                            emptyList(), "synthetic.good.serial.qty1",
                        ),
                    ),
                ),
            )
            val planned = assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(goodReply.result)).batch
            val chunk0 = planned.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0.chunkReceiptId, basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuSer, null)),
                            chunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            planned.reasonCode,
                        ),
                    ),
                ),
            )
            val completed = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(goodBatchId, Revision(1), 0, chunk0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completed.result)).batch.status,
            )

            f.reopen()
            val costs = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuSer))).payload).rows.single()
            assertEquals(Quantity(each, 2, 0), costs.quantity)
            assertEquals(money(20_000), costs.carryingValue)
        } finally {
            f.close()
        }
    }

    @Serializable
    private data class LegacyPr555BulkOpeningRecordWire(
        val scope: BranchScope,
        val batch: LocalBulkOpeningBatchV1,
    )

    /**
     * Test-only PR #555 (`c34becf94`) bulk-opening command writer used exclusively to seed a real
     * `#555`-format SQLite store (no conflicting-expiry check, no chunk receipt reservation claims)
     * before upgrading onto 100% unmodified production handlers via `f.reopen()`.
     */
    private class LegacyPr555BulkOpeningWriter(
        private val writeReceiptClaims: Boolean = false,
        private val fallback: MasterCommandHandler? = null,
    ) : MasterCommandHandler {
        private val json = Json { encodeDefaults = true; explicitNulls = false }
        override val key: CommandKey = LocalBulkOpeningCodec.COMMAND
        override val writableKinds: Set<String> = setOf(LocalBulkOpeningCodec.KIND)
        override val claimNamespaces: Set<String> = setOf(LocalBulkOpeningCodec.CLAIM_NAMESPACE)
        override fun normalize(input: StoredBytes): StoredBytes = LocalBulkOpeningCodec.normalize(input)

        override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
            val decoded = LocalBulkOpeningCodec.decode(normalized)
            if (decoded !is LocalBulkOpeningRequestV1.PlanBatch) {
                return checkNotNull(fallback).prepare(normalized, view, context)
            }
            val request = decoded
            val req = AuthorizationRequirement(
                Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
                context.scope,
                ActionBinding(request.batchId, Revision(0), context.semanticDigest, context.operationId, "inventory.opening_batch.plan"),
            )
            val costReq = AuthorizationRequirement(
                Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
                context.scope,
                checkNotNull(req.binding).copy(reasonCode = "inventory.opening_batch.cost_disclosure"),
            )
            val basisRow = checkNotNull(view.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.BASIS, request.basisId)))
            val basisJson = basisRow.payload.copyBytes().decodeToString(throwOnInvalidSequence = true)
            // Build ceilings directly from the single-line test opening basis matching #555's exact deterministic plan.
            val slicesByAlloc = request.slices.groupBy { it.allocationId }
            val ceilings = slicesByAlloc.map { (allocId, list) ->
                val first = list.first()
                OpeningAllocationCeiling(
                    allocationId = allocId,
                    skuId = first.skuId,
                    warehouseId = first.warehouseId,
                    maximumBaseQuantity = Quantity(first.quantity.unitId, list.sumOf { it.quantity.scaled }, first.quantity.scale),
                    maximumOwnedValue = Money(Currency.EGP, list.sumOf { it.ownedValue.minor }),
                    inspectionRequired = false,
                )
            }
            check(basisJson.isNotEmpty())
            val resources = buildSet {
                add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId))
                add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.batchId))
                add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.batchId))
                add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, request.basisId))
                for (slice in request.slices) {
                    add(RecoveryResourceKey(RecoveryResourceKind.STOCK, slice.skuId))
                    add(RecoveryResourceKey(RecoveryResourceKind.STOCK, slice.warehouseId))
                    add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, slice.allocationId))
                }
                for (zeroAlloc in request.explicitZeroAllocations) {
                    add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, zeroAlloc))
                }
            }
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val additionalRequirements: List<AuthorizationRequirement> = listOf(costReq)
                override val allowsActionApproval: Boolean = false
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(
                    RecoveryResourceKind.STOCK,
                    RecoveryResourceKind.PO_ALLOWANCE,
                    RecoveryResourceKind.PURCHASE_CUSTODY,
                    RecoveryResourceKind.AUTHORIZATION,
                )

                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                    val plan = assertIs<BulkOpeningPlanResult.Planned>(
                        ResumableBulkOpeningPlanner.plan(
                            batchId = request.batchId,
                            scope = InventoryScope(context.scope.companyId, context.scope.branchId),
                            basisId = request.basisId,
                            basisRevision = request.expectedBasisRevision,
                            ceilings = ceilings,
                            positiveSlices = request.slices.map { it.toCountedSlice() },
                            explicitZeroAllocations = request.explicitZeroAllocations.toSet(),
                            existingStockSkuIds = emptySet(),
                            resumeExistingBatch = false,
                        ),
                    ).plan
                    val checkpoint = ResumableBulkOpeningPlanner.initialCheckpoint(plan)
                    val inputBySource = request.slices.associateBy { it.sourceId }
                    val chunks = plan.chunks.map { chunk ->
                        LocalBulkOpeningChunkV1(
                            chunkIndex = chunk.chunkIndex,
                            chunkReceiptId = localBulkOpeningChunkReceiptId(request.batchId, chunk.chunkIndex),
                            chunkDigest = chunk.chunkDigest,
                            chunkTotalValue = chunk.chunkTotalValue,
                            slices = chunk.slices.map { counted ->
                                val raw = inputBySource.getValue(counted.sourceId)
                                LocalBulkOpeningSliceViewV1(
                                    sourceId = counted.sourceId,
                                    allocationId = counted.allocationId,
                                    skuId = counted.skuId,
                                    warehouseId = counted.warehouseId,
                                    quantity = counted.quantity,
                                    ownedValue = counted.ownedValue,
                                    lotId = counted.lotId,
                                    expiresAt = raw.expiresAt,
                                    serialId = counted.serialId,
                                    serialCode = raw.serialCode,
                                    disposition = raw.disposition,
                                )
                            },
                        )
                    }
                    val batch = LocalBulkOpeningBatchV1(
                        batchId = request.batchId,
                        revision = Revision(1),
                        basisId = request.basisId,
                        basisRevision = request.expectedBasisRevision,
                        reasonCode = request.reasonCode,
                        planDigest = plan.planDigest,
                        totalPositiveSlices = plan.totalPositiveSlices,
                        totalOwnedValue = plan.totalOwnedValue,
                        explicitZeroAllocations = plan.explicitZeroAllocations.sortedBy { it.value },
                        chunks = chunks,
                        committedChunks = emptyList(),
                        status = if (checkpoint.isComplete) LocalBulkOpeningBatchStatusV1.COMPLETED else LocalBulkOpeningBatchStatusV1.IN_PROGRESS,
                        plannedByActorId = context.originalActorId,
                        plannedAt = recordedAt,
                        updatedAt = recordedAt,
                    )
                    val recordPayload = StoredBytes(
                        json.encodeToString(
                            LegacyPr555BulkOpeningRecordWire.serializer(),
                            LegacyPr555BulkOpeningRecordWire(context.scope, batch),
                        ).encodeToByteArray(throwOnInvalidSequence = true),
                    )
                    val resultPayload = StoredBytes(
                        json.encodeToString(
                            LocalBulkOpeningResultV1.serializer(),
                            LocalBulkOpeningResultV1.Recorded(batch),
                        ).encodeToByteArray(throwOnInvalidSequence = true),
                    )
                    val claims = buildList {
                        add(ClaimChange.Acquire(ClaimKey(LocalBulkOpeningCodec.CLAIM_NAMESPACE, "batch/${request.batchId.value}"), request.batchId))
                        add(ClaimChange.Acquire(LocalStockStoreProfile.bulkOpeningBasisClaim(request.basisId), request.batchId))
                        if (writeReceiptClaims) {
                            // Matches PR #557/#560 storage format (includes receipt/ claims, predates #561 first-entry conflict checks).
                            for (chunk in chunks) {
                                add(ClaimChange.Acquire(LocalStockStoreProfile.bulkOpeningReceiptClaim(chunk.chunkReceiptId), request.batchId))
                            }
                        }
                        for (chunk in chunks.drop(1)) {
                            add(
                                ClaimChange.Acquire(
                                    LocalStockStoreProfile.bulkOpeningContinuationClaim(chunk.chunkReceiptId, request.basisId),
                                    request.batchId,
                                ),
                            )
                        }
                    }
                    return ProposedOutcome.Apply(
                        resultPayload,
                        listOf(
                            AggregateChange(
                                key = AggregateKey(LocalBulkOpeningCodec.KIND, request.batchId),
                                expectedRevision = null,
                                schema = LocalBulkOpeningCodec.SCHEMA,
                                payload = recordPayload,
                            ),
                        ),
                        claims,
                    )
                }
            }
        }
    }

    /**
     * Regression for #141 Finding 1 (PR #555 -> #557 cold-upgrade compatibility):
     * 1. Seeds an actual PR #555-format SQLite store containing a committed PlanBatch with two slices
     *    of the same (SKU, lot) carrying different future expiries and NO receipts posted (plus a
     *    separate valid multi-chunk #555 batch with Chunk 0 committed).
     * 2. Cold-upgrades (`f.reopen()`) onto 100% unmodified production handlers -> succeeds OPERATIONAL.
     * 3. Resumes Chunk 1 of the valid #555 batch cleanly on the upgraded Master.
     * 4. Confirms a NEW live PlanBatch with conflicting future expiries on the same (SKU, lot) is
     *    refused (PLANNING_REJECTED) without claiming its basis, while a corrected plan succeeds.
     */
    @Test
    fun historicalPr555ConflictingExpiryPlanSurvivesColdUpgradeWhileNewLivePlansRefuse() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalBulkOpeningCodec.COMMAND) LegacyPr555BulkOpeningWriter() else handler
                    }
                },
            )
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val exp1 = UtcInstant.parseCanonical("2027-06-01T00:00:00Z")
            val exp2 = UtcInstant.parseCanonical("2027-08-01T00:00:00Z")
            val each = id(); val wh = id()
            val skuLegacyConflict = id(); val skuLegacyResume = id(); val skuFresh = id(); val skuCompetingB = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr555.upgrade")))

            suspend fun installLotSku(skuId: DomainId, code: String) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Lot SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, true, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Lot Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installLotSku(skuLegacyConflict, "PR555-CONFLICT")
            installLotSku(skuLegacyResume, "PR555-RESUME")
            installLotSku(skuFresh, "PR557-FRESH")
            installLotSku(skuCompetingB, "PR558-COMPETING-B")
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            // 1. Seed PR #555 committed PlanBatch with conflicting future expiries on same (sku, lot) and NO receipts!
            val legacyBasis = id(); val legacyAlloc = id(); val legacyBatch = id(); val sharedLot = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        legacyBasis, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(legacyAlloc, skuLegacyConflict, wh, Quantity(each, 2, 0), money(2_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            legacyBatch, legacyBasis, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), legacyAlloc, skuLegacyConflict, wh, Quantity(each, 1, 0), money(1_000), lotId = sharedLot, expiresAt = exp1),
                                LocalBulkOpeningSliceInputV1(id(), legacyAlloc, skuLegacyConflict, wh, Quantity(each, 1, 0), money(1_000), lotId = sharedLot, expiresAt = exp2),
                            ),
                            emptyList(), "synthetic.pr555.conflict.plan",
                        ),
                    ),
                ),
            )

            // 2. Also seed a valid 2-chunk PR #555 PlanBatch (no receipt-reservation claims) and commit Chunk 0 only.
            val resumeBasis = id(); val resumeAlloc = id(); val resumeBatch = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        resumeBasis, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(resumeAlloc, skuLegacyResume, wh, Quantity(each, 17, 0), money(17_000), false)),
                    ),
                ),
            )
            val resumePlanReply = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            resumeBatch, resumeBasis, Revision(0),
                            (1..17).map {
                                LocalBulkOpeningSliceInputV1(id(), resumeAlloc, skuLegacyResume, wh, Quantity(each, 1, 0), money(1_000), lotId = id(), expiresAt = exp1)
                            },
                            emptyList(), "synthetic.pr555.resume.plan",
                        ),
                    ),
                ),
            )
            val resumePlanned = assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(resumePlanReply.result)).batch
            val resumeChunk0 = resumePlanned.chunks[0]
            val resumeChunk1 = resumePlanned.chunks[1]
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            resumeChunk0.chunkReceiptId, resumeBasis, Revision(0),
                            listOf(LocalStockItemVersion(skuLegacyResume, null)),
                            resumeChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            resumePlanned.reasonCode,
                        ),
                    ),
                ),
            )

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            f.reopen()

            // Verify the historical #555 conflicting-expiry plan (with 0 receipts) survived cold upgrade cleanly!
            val upgradedConflict = LocalBulkOpeningCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalBulkOpeningCodec.read(LocalBulkOpeningQueryV1(batchId = legacyBatch, includeCosts = true))),
                ).payload,
            ).items.single()
            assertEquals(LocalBulkOpeningBatchStatusV1.IN_PROGRESS, upgradedConflict.status)
            assertTrue(upgradedConflict.committedChunks.isEmpty())

            // Regression (#141 Finding 1 after upgrade): an unrelated opening against competing Basis B
            // for a fresh SKU MUST NOT consume an upgraded #555 batch's pending Chunk 0 or Chunk 1 receipt ID!
            val competingBasisB = id(); val competingAllocB = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        competingBasisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(competingAllocB, skuCompetingB, wh, Quantity(each, 4, 0), money(4_000), false)),
                    ),
                ),
            )
            val stealLegacyChunk1Reply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            resumeChunk1.chunkReceiptId, competingBasisB, Revision(0),
                            listOf(LocalStockItemVersion(skuCompetingB, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), competingAllocB, id(), skuCompetingB, wh, Quantity(each, 1, 0),
                                    null, id(), exp1, LocalReceiptDisposition.RELEASED, money(1_000),
                                ),
                            ),
                            "synthetic.steal.legacy.chunk1",
                        ),
                    ),
                ),
            )
            assertFalse(stealLegacyChunk1Reply.committed, "Basis B must not consume upgraded #555 batch's pending Chunk 1 receipt ID")
            assertEquals("stock.source_already_used", stealLegacyChunk1Reply.code)
            val stealLegacyChunk0Reply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            upgradedConflict.chunks[0].chunkReceiptId, competingBasisB, Revision(0),
                            listOf(LocalStockItemVersion(skuCompetingB, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), competingAllocB, id(), skuCompetingB, wh, Quantity(each, 1, 0),
                                    null, id(), exp1, LocalReceiptDisposition.RELEASED, money(1_000),
                                ),
                            ),
                            "synthetic.steal.legacy.chunk0",
                        ),
                    ),
                ),
            )
            assertFalse(stealLegacyChunk0Reply.committed, "Basis B must not consume upgraded #555 batch's pending Chunk 0 receipt ID")
            assertEquals("stock.source_already_used", stealLegacyChunk0Reply.code)
            assertNull(
                LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuCompetingB))).payload).itemStorageRevision,
                "Refused competing Basis B receipts must leave skuCompetingB untouched",
            )

            // Verify the valid #555 2-chunk batch checkpoints Chunk 0 and completes Chunk 1 after upgrade!
            applied(f.execute(LocalBulkOpeningCodec.command(op(), LocalBulkOpeningRequestV1.RecordChunkCommitted(resumeBatch, Revision(1), 0, resumeChunk0.chunkReceiptId))))
            val resumeSkuRev = checkNotNull(
                LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLegacyResume))).payload).itemStorageRevision,
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            resumeChunk1.chunkReceiptId, resumeBasis, Revision(0),
                            listOf(LocalStockItemVersion(skuLegacyResume, resumeSkuRev)),
                            resumeChunk1.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            resumePlanned.reasonCode,
                        ),
                    ),
                ),
            )
            val resumeCompleted = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(resumeBatch, Revision(2), 1, resumeChunk1.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(resumeCompleted.result)).batch.status,
            )

            // Verify NEW live conflicting-expiry plans are STILL strictly refused without claiming the basis!
            val freshBasis = id(); val freshAlloc = id(); val freshLot = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        freshBasis, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(freshAlloc, skuFresh, wh, Quantity(each, 2, 0), money(2_000), false)),
                    ),
                ),
            )
            val liveConflictReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            id(), freshBasis, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), freshAlloc, skuFresh, wh, Quantity(each, 1, 0), money(1_000), lotId = freshLot, expiresAt = exp1),
                                LocalBulkOpeningSliceInputV1(id(), freshAlloc, skuFresh, wh, Quantity(each, 1, 0), money(1_000), lotId = freshLot, expiresAt = exp2),
                            ),
                            emptyList(), "synthetic.live.conflict.refused",
                        ),
                    ),
                ),
            )
            assertFalse(liveConflictReply.committed)
            assertEquals(
                LocalBulkOpeningRefusalV1.PLANNING_REJECTED,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(liveConflictReply.result)).reason,
            )
            // Corrected plan on the same fresh basis succeeds!
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            id(), freshBasis, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), freshAlloc, skuFresh, wh, Quantity(each, 2, 0), money(2_000), lotId = freshLot, expiresAt = exp1),
                            ),
                            emptyList(), "synthetic.live.corrected",
                        ),
                    ),
                ),
            )

            // Second cold reopen confirms both historical #555 records, refused competing Basis B attempts, and new commits replay cleanly!
            f.reopen()
            val resumeCosts = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuLegacyResume))).payload).rows.single()
            assertEquals(Quantity(each, 17, 0), resumeCosts.quantity)
            assertEquals(money(17_000), resumeCosts.carryingValue)
            assertNull(
                LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuCompetingB))).payload).itemStorageRevision,
                "Refused competing Basis B must still have zero stock after second cold reopen",
            )
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 2 (unpriced-arrival source conflict during bulk opening planning):
     * 1. Records a genuine V2 unpriced arrival permanently claiming `heldArrivalSourceId`.
     * 2. Attempts to plan a bulk opening batch on a fresh unused basis for a different fresh SKU
     *    reusing `heldArrivalSourceId` -> MUST be refused (`PLANNING_REJECTED`) BEFORE claiming the basis.
     * 3. Plans a corrected batch on the EXACT SAME basis with a fresh `sourceId`, posts Chunk 0,
     *    confirms checkpoint to COMPLETED, and verifies clean cold reopen (`f.reopen()`).
     */
    @Test
    fun unpricedArrivalSourceConflictIsRefusedBeforeClaimingOpeningBasis() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id(); val supplierId = id()
            val skuArrival = id(); val productArrival = id(); val skuArrivalPubId = id()
            val skuFreshOpen = id(); val productFreshOpen = id(); val skuFreshOpenPubId = id()
            val catalogId = id(); val catalogReleasePubId = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.arrival.conflict.141")))

            fun buildPublishedSku(skuId: DomainId, productId: DomainId, pubId: DomainId, code: String): LocalPublishedSkuV1 =
                LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )

            val arrDef = buildPublishedSku(skuArrival, productArrival, skuArrivalPubId, "ARR-141")
            val arrBytes = LocalConfigurationCodec.canonicalPublication(arrDef)
            val arrDigest = sha256(arrBytes)
            val signedArrSku = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, skuArrivalPubId, skuArrival, arrBytes),
            ).readNativeCompanySku()
            val openDef = buildPublishedSku(skuFreshOpen, productFreshOpen, skuFreshOpenPubId, "OPEN-141")
            val signedOpenSku = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, skuFreshOpenPubId, skuFreshOpen, LocalConfigurationCodec.canonicalPublication(openDef)),
            ).readNativeCompanySku()
            val releaseDef = LocalPublishedCatalogReleaseV1(
                company = company,
                catalogId = catalogId,
                publicationId = catalogReleasePubId,
                revision = Revision(0),
                previous = null,
                members = listOf(
                    LocalCatalogReleaseMemberV1(skuArrivalPubId, arrDigest, skuArrival, Revision(1), productArrival, Revision(0)),
                ),
            )
            val signedRelease = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company,
                    CompanyBusinessPublicationKind.CATALOG_RELEASE_V1,
                    releaseDef.publicationId,
                    releaseDef.catalogId,
                    LocalCatalogReleaseCodecV1.canonicalPublication(releaseDef),
                ),
            ).readNativeCatalogRelease()

            configure(LocalConfigurationRequestV1.InstallCompanySku(signedArrSku))
            configure(LocalConfigurationRequestV1.InstallCompanySku(signedOpenSku))
            applied(f.execute(LocalCatalogReleaseCodecV1.activate(op(), LocalActivateCatalogReleaseV1(signedRelease, null))))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Arrival Sup", "مورد وصول"), true)))

            // Publish & activate signed purchasing policy allowing V2 unpriced arrival RECORD.
            val catalogRef = PurchasingCatalogReferenceV1(catalogReleasePubId, Revision(0))
            val skuRef = PurchasingSkuReferenceV1(skuArrival, Revision(1), productArrival, Revision(0), catalogRef)
            val selection = PurchasingSelectionV1(
                listOf(PurchasingSupplierReferenceV1(supplierId, Revision(1))),
                PurchasingProductSelectionV1(listOf(skuRef), emptyList()),
            )
            val retentionClass = PurchasingRetentionClassV1(
                classId = id(),
                revision = Revision(1),
                minimumRetentionSeconds = 31_536_000L,
                obligations = listOf(PurchasingRetentionObligationV1.SUPPLIER_CLAIM),
            )
            val recordGrant = PurchasingAuthorityGrantV1.PolicyPublish(
                id(), listOf(f.scope.branchId), PurchasingRuleActionV1.ARRIVAL_RECORD, selection, PurchasingLimitsV1.NoMonetaryEffect,
            )
            val noEvidence = PurchasingEvidenceRuleV1(
                PurchasingEvidenceDecisionV1.NOT_REQUIRED,
                listOf(PurchasingEvidencePurposeV1.SUPPLIER_DELIVERY),
                listOf(PurchasingEvidenceMediaV1.PDF),
                0, 1, retentionClass.classId, retentionClass.revision,
            )
            val recordRuleDef = PurchasingPolicyRuleV1(
                id(), recordGrant.grantId, PurchasingRuleActionV1.ARRIVAL_RECORD, selection,
                PurchasingLimitsV1.NoMonetaryEffect, noEvidence,
                PurchasingApprovalRouteV1.Direct(PurchasingActorSelectionV1.CurrentBranchGrantees),
                PurchasingAcquisitionProfileV1.NOT_APPLICABLE,
            )
            val policyProposal = LocalCompanyPolicyProposal(
                expectedPredecessor = null,
                validity = PurchasingValidityV1(UtcInstant.parseCanonical("2026-01-01T00:00:00Z"), null),
                grants = listOf(recordGrant),
                retentionClasses = listOf(retentionClass),
                rules = listOf(recordRuleDef),
            )
            val policyPrepared = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPolicyAction>>(
                f.purchasingPolicies.prepare(policyProposal),
            ).value
            val policyPub = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPolicyPublication>>(
                f.purchasingPolicies.approve(policyPrepared, "head.one", "synthetic-head-pass-2026".toCharArray()),
            ).value
            val policyHex = policyPub.copyWireBytes().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            applied(f.execute(LocalPurchasingPolicyCodecV1.activate(op(), LocalActivatePurchasingPolicyV1(null, policyHex))))

            // Record genuine V2 unpriced arrival holding `heldArrivalSourceId`.
            val heldArrivalSourceId = id()
            val v2Source = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(
                    f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId, action = LocalArrivalActionV1.RECORD, skuIds = listOf(skuArrival)))),
                ).payload,
            )
            val v2Purchasing = assertNotNull(v2Source.purchasing)
            val v2RecordRule = v2Purchasing.rules.single { it.action == LocalArrivalActionV1.RECORD }
            val itemSel = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.ITEM, id = skuArrival)))).payload,
            ).items!!.single().selection
            val whSel = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.WAREHOUSE, id = wh)))).payload,
            ).warehouses!!.single().selection
            applied(
                f.execute(
                    LocalUnpricedArrivalCommandsV2.record(
                        op(),
                        LocalRecordUnpricedArrivalV2(
                            arrivalId = id(),
                            supplierId = supplierId,
                            expectedSupplierRevision = Revision(1),
                            expectedRequesterPolicyRevision = v2Source.requesterPolicyRevision,
                            supplierDeliveryReference = "DN-141-ARR-CONFLICT",
                            items = listOf(itemSel),
                            warehouses = listOf(whSel),
                            lines = listOf(
                                LocalArrivalLineV2(
                                    lineId = id(),
                                    sourceId = heldArrivalSourceId,
                                    custodyUnitId = id(),
                                    skuId = skuArrival,
                                    warehouseId = wh,
                                    baseQuantity = Quantity(each, 3, 0),
                                ),
                            ),
                            evidence = LocalArrivalEvidenceSelectionV2(
                                observationReference = "obs.141.arr.source",
                                policy = v2Purchasing.policy,
                                catalog = v2Purchasing.catalog,
                                ruleId = v2RecordRule.ruleId,
                                documents = emptyList(),
                                retention = v2RecordRule.retention,
                            ),
                            reasonCode = "arrival.record",
                        ),
                    ),
                ),
            )

            // Approve a fresh unused opening basis for DIFFERENT fresh SKU `skuFreshOpen`.
            val openBasisId = id(); val openAllocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        openBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(openAllocId, skuFreshOpen, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )

            // Conflicting PlanBatch reusing `heldArrivalSourceId` MUST refuse BEFORE claiming `openBasisId`!
            val badBatchId = id()
            val badPlanReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            badBatchId, openBasisId, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(heldArrivalSourceId, openAllocId, skuFreshOpen, wh, Quantity(each, 5, 0), money(5_000))),
                            emptyList(), "synthetic.bad.arrival.source",
                        ),
                    ),
                ),
            )
            assertFalse(badPlanReply.committed, "Opening plan reusing an unpriced-arrival sourceId must be refused")
            assertEquals(
                LocalBulkOpeningRefusalV1.PLANNING_REJECTED,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(badPlanReply.result)).reason,
            )

            // Basis `openBasisId` remained free -> commit valid PlanBatch with fresh `freshSourceId`!
            val goodBatchId = id()
            val freshSourceId = id()
            val goodPlanReply = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            goodBatchId, openBasisId, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(freshSourceId, openAllocId, skuFreshOpen, wh, Quantity(each, 5, 0), money(5_000))),
                            emptyList(), "synthetic.good.fresh.source",
                        ),
                    ),
                ),
            )
            val planned = assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(goodPlanReply.result)).batch
            val chunk0 = planned.chunks.single()

            // Reverse order (#141 Finding 2 — Plan -> Arrival before Chunk 0):
            // A valid V2 unpriced arrival on a different SKU trying to claim `freshSourceId` AFTER
            // PlanBatch committed and BEFORE Chunk 0 posts MUST be refused (`arrival.source_already_used`),
            // and the refusal MUST survive cold reopen before Chunk 0 is posted!
            val stealSourceArrivalReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalUnpricedArrivalCommandsV2.record(
                        op(),
                        LocalRecordUnpricedArrivalV2(
                            arrivalId = id(),
                            supplierId = supplierId,
                            expectedSupplierRevision = Revision(1),
                            expectedRequesterPolicyRevision = v2Source.requesterPolicyRevision,
                            supplierDeliveryReference = "DN-141-STEAL-PLANNED-SOURCE",
                            items = listOf(itemSel),
                            warehouses = listOf(whSel),
                            lines = listOf(
                                LocalArrivalLineV2(
                                    lineId = id(),
                                    sourceId = freshSourceId,
                                    custodyUnitId = id(),
                                    skuId = skuArrival,
                                    warehouseId = wh,
                                    baseQuantity = Quantity(each, 2, 0),
                                ),
                            ),
                            evidence = LocalArrivalEvidenceSelectionV2(
                                observationReference = "obs.141.steal.planned.source",
                                policy = v2Purchasing.policy,
                                catalog = v2Purchasing.catalog,
                                ruleId = v2RecordRule.ruleId,
                                documents = emptyList(),
                                retention = v2RecordRule.retention,
                            ),
                            reasonCode = "arrival.record",
                        ),
                    ),
                ),
            )
            assertFalse(stealSourceArrivalReply.committed, "V2 unpriced arrival must not claim a planned opening slice sourceId")
            assertEquals("arrival.source_already_used", stealSourceArrivalReply.code)

            // Cold reopen BETWEEN PlanBatch (+ refused arrival) and Chunk 0 receipt!
            f.reopen()

            // Now Chunk 0 MUST still post cleanly using `freshSourceId` and complete to COMPLETED!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0.chunkReceiptId, openBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuFreshOpen, null)),
                            chunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            planned.reasonCode,
                        ),
                    ),
                ),
            )
            val completed = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(goodBatchId, Revision(1), 0, chunk0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completed.result)).batch.status,
            )

            f.reopen()
            val openCosts = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuFreshOpen))).payload).rows.single()
            assertEquals(Quantity(each, 5, 0), openCosts.quantity)
            assertEquals(money(5_000), openCosts.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 1 (cold-upgrade replay of genuine PR #556 competing-batch refusal):
     * 1. Seeds a PR #556 store with two planned batches A and B (no `receipt/` reservation claims).
     * 2. Records a genuine #556 stock refusal where Batch B submits an opening using Batch A's
     *    pending Chunk 0 receipt ID and #556 records `stock.basis_unavailable` via chunk checking.
     * 3. Cold-upgrades (`f.reopen()`) onto 100% unmodified production handlers -> MUST open
     *    OPERATIONAL, verifying the historical #556 `BASIS_UNAVAILABLE` refusal cleanly.
     * 4. After upgrade, verifies a new attempt by Batch B using Batch A's pending Chunk 0 receipt ID
     *    refuses with `stock.source_already_used`, and both Batch A and Batch B complete cleanly
     *    across a second cold reopen.
     */
    @Test
    fun historicalPr556CompetingBatchBasisUnavailableRefusalReplaysCleanlyAfterUpgrade() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            var legacyBatchAReceiptId: DomainId? = null
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND -> LegacyPr555BulkOpeningWriter()
                            LocalStockRelationalProfileV2.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalStockRelationalCommandsV2.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                // Emulate exact PR #556 order: before #557 added
                                                // bulkOpeningDocumentReservationRefusal, an opening on Batch B
                                                // carrying Batch A's pending receipt ID recorded BASIS_UNAVAILABLE.
                                                if (decoded is LocalStockRelationalCommand.Receive &&
                                                    decoded.opening &&
                                                    decoded.request.receiptId == legacyBatchAReceiptId
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "stock.basis_unavailable",
                                                        LocalStockCommandCodec.result(
                                                            LocalStockResult(
                                                                LocalStockResultKind.REJECTED,
                                                                decoded.request.receiptId,
                                                                emptyList(),
                                                                LocalStockFailure.BASIS_UNAVAILABLE,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuA = id(); val skuB = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr556.replay.141")))

            suspend fun installQtySku(skuId: DomainId, code: String) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installQtySku(skuA, "PR556-A")
            installQtySku(skuB, "PR556-B")
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val basisA = id(); val allocA = id(); val batchA = id()
            val basisB = id(); val allocB = id(); val batchB = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuA, wh, Quantity(each, 3, 0), money(3_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocB, skuB, wh, Quantity(each, 4, 0), money(4_000), false)),
                    ),
                ),
            )

            // Plan both #556 batches (no `receipt/` reservation claims).
            val plannedA = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchA, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuA, wh, Quantity(each, 3, 0), money(3_000))),
                                    emptyList(), "synthetic.pr556.batch.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val plannedB = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchB, basisB, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocB, skuB, wh, Quantity(each, 4, 0), money(4_000))),
                                    emptyList(), "synthetic.pr556.batch.b",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val chunkA0 = plannedA.chunks.single()
            val chunkB0 = plannedB.chunks.single()
            legacyBatchAReceiptId = chunkA0.chunkReceiptId

            // Record genuine #556 refusal: Batch B submits an opening using Batch A's pending receipt ID
            // -> #556 records BASIS_UNAVAILABLE!
            val legacyRefusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunkA0.chunkReceiptId, basisB, Revision(0),
                            listOf(LocalStockItemVersion(skuB, null)),
                            chunkB0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            plannedB.reasonCode,
                        ),
                    ),
                ),
            )
            assertFalse(legacyRefusal.committed)
            assertEquals("stock.basis_unavailable", legacyRefusal.code)

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            f.reopen()

            // Post-upgrade: a fresh attempt by Batch B using Batch A's pending receipt ID now refuses SOURCE_ALREADY_USED!
            val postUpgradeRefusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunkA0.chunkReceiptId, basisB, Revision(0),
                            listOf(LocalStockItemVersion(skuB, null)),
                            chunkB0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            plannedB.reasonCode,
                        ),
                    ),
                ),
            )
            assertFalse(postUpgradeRefusal.committed)
            assertEquals("stock.source_already_used", postUpgradeRefusal.code)

            // Both Batch A and Batch B commit their own chunks and reach COMPLETED cleanly!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunkA0.chunkReceiptId, basisA, Revision(0),
                            listOf(LocalStockItemVersion(skuA, null)),
                            chunkA0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            plannedA.reasonCode,
                        ),
                    ),
                ),
            )
            val completedA = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchA, Revision(1), 0, chunkA0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completedA.result)).batch.status,
            )

            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunkB0.chunkReceiptId, basisB, Revision(0),
                            listOf(LocalStockItemVersion(skuB, null)),
                            chunkB0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            plannedB.reasonCode,
                        ),
                    ),
                ),
            )
            val completedB = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchB, Revision(1), 0, chunkB0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completedB.result)).batch.status,
            )

            // Second cold reopen verifies BOTH the historical #556 BASIS_UNAVAILABLE refusal, the
            // post-upgrade SOURCE_ALREADY_USED refusal, and both completed batches!
            f.reopen()
            val costA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuA))).payload).rows.single()
            assertEquals(Quantity(each, 3, 0), costA.quantity)
            assertEquals(money(3_000), costA.carryingValue)
            val costB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuB))).payload).rows.single()
            assertEquals(Quantity(each, 4, 0), costB.quantity)
            assertEquals(money(4_000), costB.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 1 (posted/unposted inventory count vs planned opening source ID):
     * 1. Order 1 (existing unposted `CaptureCount(countId = C)` -> `PlanBatch(sourceId = C)`):
     *    `PlanBatch` MUST refuse (`PLANNING_REJECTED`) WITHOUT claiming its opening basis.
     * 2. Order 2 (`PlanBatch(sourceId = S)` -> `CaptureCount(countId = S)`):
     *    `CaptureCount` MUST refuse (`stock.source_already_used`), survive cold reopen, and let
     *    Chunk 0 post using `S` and reach `COMPLETED`.
     * 3. Order 3 (legacy pre-#561 store with unposted `CaptureCount(countId = S2)` + `PlanBatch(sourceId = S2)`
     *    -> cold upgrade -> zero-difference `PostCount(countId = S2)`):
     *    `PostCount` MUST refuse (`stock.source_already_used`) before claiming `sourceClaim(S2)`,
     *    survive cold reopen, and let Chunk 0 post using `S2` and reach `COMPLETED` across cold reopen.
     */
    @Test
    fun countCaptureAndPostCannotConsumePlannedOpeningSourceAndUnpostedCountBlocksPlan() = runBlocking {
        // Part A: Live Order 1 (CaptureCount -> PlanBatch) & Order 2 (PlanBatch -> CaptureCount -> Chunk 0)
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuCounted = id(); val skuOpen = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.count.conflict.141")))

            suspend fun installQtySku(skuId: DomainId, code: String) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installQtySku(skuCounted, "CNT-EXIST")
            installQtySku(skuOpen, "CNT-OPEN")
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            // Establish stock on `skuCounted` via direct opening so counts can be captured on it.
            val countedBasisId = id(); val countedAllocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        countedBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(countedAllocId, skuCounted, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), countedBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuCounted, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), countedAllocId, id(), skuCounted, wh,
                                    Quantity(each, 5, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000),
                                ),
                            ),
                            "synthetic.counted.seed",
                        ),
                    ),
                ),
            )
            val countedPos = LocalStockPositionRef(skuCounted, wh, null, StockCustody.RELEASED)

            // Order 1: Capture an unposted count (`unpostedCountId`), then try to PlanBatch reusing it as sourceId.
            val unpostedCountId = id()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.captureCount(
                        op(),
                        LocalCountCaptureRequest(unpostedCountId, countedPos, Revision(1), "synthetic.count.capture.existing"),
                    ),
                ),
            )
            val openBasisId = id(); val openAllocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        openBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(openAllocId, skuOpen, wh, Quantity(each, 4, 0), money(4_000), false)),
                    ),
                ),
            )
            val badPlanReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            id(), openBasisId, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(unpostedCountId, openAllocId, skuOpen, wh, Quantity(each, 4, 0), money(4_000))),
                            emptyList(), "synthetic.bad.plan.count.doc",
                        ),
                    ),
                ),
            )
            assertFalse(badPlanReply.committed, "PlanBatch reusing an unposted count's countId must be refused")
            assertEquals(
                LocalBulkOpeningRefusalV1.PLANNING_REJECTED,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(badPlanReply.result)).reason,
            )

            // Order 2: Basis remained unclaimed -> commit valid PlanBatch with fresh `plannedSourceId`.
            val batchId = id()
            val plannedSourceId = id()
            val planned = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchId, openBasisId, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(plannedSourceId, openAllocId, skuOpen, wh, Quantity(each, 4, 0), money(4_000))),
                                    emptyList(), "synthetic.good.plan.after.count",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val chunk0 = planned.chunks.single()

            // Attempting CaptureCount(countId = plannedSourceId) AFTER PlanBatch MUST be refused!
            val stealCountReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.captureCount(
                        op(),
                        LocalCountCaptureRequest(plannedSourceId, countedPos, Revision(1), "synthetic.count.steal.planned"),
                    ),
                ),
            )
            assertFalse(stealCountReply.committed, "CaptureCount must not claim a planned opening slice sourceId")
            assertEquals("stock.source_already_used", stealCountReply.code)

            // Cold reopen between PlanBatch (+ refused CaptureCount) and Chunk 0 receipt!
            f.reopen()

            // Post Chunk 0 using `plannedSourceId` and confirm to COMPLETED!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0.chunkReceiptId, openBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuOpen, null)),
                            chunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            planned.reasonCode,
                        ),
                    ),
                ),
            )
            val completed = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(1), 0, chunk0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completed.result)).batch.status,
            )
            f.reopen()
            val openCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuOpen))).payload).rows.single()
            assertEquals(Quantity(each, 4, 0), openCost.quantity)
            assertEquals(money(4_000), openCost.carryingValue)
        } finally {
            f.close()
        }

        // Part B (Order 3): Pre-upgrade unposted CaptureCount(countId = S2) + legacy PlanBatch(sourceId = S2)
        // -> cold upgrade -> zero-difference PostCount(countId = S2) refused -> Chunk 0 completes cleanly!
        val upgraded = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            upgraded.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalBulkOpeningCodec.COMMAND) LegacyPr555BulkOpeningWriter() else handler
                    }
                },
            )
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuCounted = id(); val skuOpen = id()
            val company = CompanyScope(upgraded.scope.organizationId, upgraded.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(upgraded.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(upgraded.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.count.post.upgrade.141")))

            suspend fun installQtySku(skuId: DomainId, code: String) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    upgraded, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installQtySku(skuCounted, "CNT-UPG-EXIST")
            installQtySku(skuOpen, "CNT-UPG-OPEN")
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val countedBasisId = id(); val countedAllocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        countedBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(countedAllocId, skuCounted, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            applied(
                upgraded.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), countedBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuCounted, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), countedAllocId, id(), skuCounted, wh,
                                    Quantity(each, 5, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000),
                                ),
                            ),
                            "synthetic.counted.upg.seed",
                        ),
                    ),
                ),
            )
            val sharedId = id()
            applied(
                upgraded.execute(
                    LocalStockRelationalCommandsV2.captureCount(
                        op(),
                        LocalCountCaptureRequest(
                            sharedId, LocalStockPositionRef(skuCounted, wh, null, StockCustody.RELEASED),
                            Revision(1), "synthetic.upg.unposted.count",
                        ),
                    ),
                ),
            )
            val openBasisId = id(); val openAllocId = id(); val batchId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        openBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(openAllocId, skuOpen, wh, Quantity(each, 6, 0), money(6_000), false)),
                    ),
                ),
            )
            val legacyPlanned = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        upgraded.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchId, openBasisId, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(sharedId, openAllocId, skuOpen, wh, Quantity(each, 6, 0), money(6_000))),
                                    emptyList(), "synthetic.upg.legacy.plan",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val chunk0 = legacyPlanned.chunks.single()

            // Cold upgrade onto 100% unmodified production handlers!
            upgraded.reopen()

            // Zero-difference PostCount(countId = sharedId) MUST refuse BEFORE claiming sourceClaim(sharedId)!
            val postCountRefusal = assertIs<MutationReply.Recorded>(
                upgraded.execute(
                    LocalStockRelationalCommandsV2.postCount(
                        op(),
                        LocalCountPostRequest(sharedId, Revision(1), Quantity(each, 5, 0), "synthetic.upg.zero.diff.post"),
                    ),
                ),
            )
            assertFalse(postCountRefusal.committed, "Zero-difference PostCount must not claim a planned opening slice sourceId")
            assertEquals("stock.source_already_used", postCountRefusal.code)

            // Cold reopen verifies the PostCount refusal replays cleanly before Chunk 0 posts!
            upgraded.reopen()

            applied(
                upgraded.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0.chunkReceiptId, openBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuOpen, null)),
                            chunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            legacyPlanned.reasonCode,
                        ),
                    ),
                ),
            )
            val completed = applied(
                upgraded.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(1), 0, chunk0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completed.result)).batch.status,
            )

            upgraded.reopen()
            val openCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(upgraded.read(LocalStockCommands.costs(skuOpen))).payload).rows.single()
            assertEquals(Quantity(each, 6, 0), openCost.quantity)
            assertEquals(money(6_000), openCost.carryingValue)
        } finally {
            upgraded.close()
        }
    }

    /**
     * Regression for #141 Finding 2 (two approved opening bases planning first entry for the same fresh SKU):
     * 1. Approves two separate opening bases (`basisA`, `basisB`) for the same fresh quantity-tracked SKU `skuShared`.
     * 2. Commits `PlanBatch` (`batchA`) on `basisA` with 1 positive slice.
     * 3. Before `batchA` posts Chunk 0:
     *    - `PlanBatch` (`batchB`) on `basisB` with distinct IDs MUST refuse (`EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY`)
     *      WITHOUT claiming `basisB`.
     *    - Direct `Receive(opening = true)` on `basisB` MUST refuse (`stock.opening_already_established`).
     * 4. Cold reopen (`f.reopen()`) between planning (+ refusals) and posting Chunk 0 -> OPERATIONAL.
     * 5. `batchA` posts Chunk 0 and reaches `COMPLETED`; second cold reopen verifies exact stock and carrying value.
     */
    @Test
    fun competingOpeningBasesCannotBothPlanFirstEntryForSameFreshSku() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuShared = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.first.entry.race.141")))

            val productId = id(); val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuShared, productId, Revision(1), Revision(1),
                LocalNamesV1("Shared Opening SKU", "صنف مشترك"), "RACE-SKU-141", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                ),
                productDefinition = LocalPublishedProductV1(
                    productId, Revision(0), LocalNamesV1("Shared Opening Product", "منتج مشترك"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuShared, LocalConfigurationCodec.canonicalPublication(pub)),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val basisA = id(); val allocA = id(); val batchA = id()
            val basisB = id(); val allocB = id(); val batchB = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuShared, wh, Quantity(each, 3, 0), money(3_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocB, skuShared, wh, Quantity(each, 2, 0), money(2_000), false)),
                    ),
                ),
            )

            val plannedA = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchA, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuShared, wh, Quantity(each, 3, 0), money(3_000))),
                                    emptyList(), "synthetic.first.entry.batch.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val chunkA0 = plannedA.chunks.single()

            // Competing PlanBatch on basisB for the SAME fresh SKU MUST refuse BEFORE claiming basisB!
            val competingPlanReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchB, basisB, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(id(), allocB, skuShared, wh, Quantity(each, 2, 0), money(2_000))),
                            emptyList(), "synthetic.first.entry.batch.b",
                        ),
                    ),
                ),
            )
            assertFalse(competingPlanReply.committed, "Second opening basis must not plan first entry for an already-planned SKU")
            assertEquals(
                LocalBulkOpeningRefusalV1.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY,
                assertIs<LocalBulkOpeningResultV1.Refused>(LocalBulkOpeningCodec.decodeResult(competingPlanReply.result)).reason,
            )

            // Direct opening receipt on basisB MUST also refuse before Chunk A0 posts!
            val competingDirectOpen = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basisB, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), allocB, id(), skuShared, wh,
                                    Quantity(each, 2, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(2_000),
                                ),
                            ),
                            "synthetic.first.entry.direct.b",
                        ),
                    ),
                ),
            )
            assertFalse(competingDirectOpen.committed, "Direct opening on another basis must not establish first entry while batchA is pending")
            assertEquals("stock.opening_already_established", competingDirectOpen.code)

            // Cold reopen between planning (+ refusals) and Chunk A0 receipt!
            f.reopen()

            // Batch A posts Chunk 0 and reaches COMPLETED cleanly!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunkA0.chunkReceiptId, basisA, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, null)),
                            chunkA0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            plannedA.reasonCode,
                        ),
                    ),
                ),
            )
            val completedA = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchA, Revision(1), 0, chunkA0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completedA.result)).batch.status,
            )

            // Second cold reopen verifies exact stock and carrying value!
            f.reopen()
            val cost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuShared))).payload).rows.single()
            assertEquals(Quantity(each, 3, 0), cost.quantity)
            assertEquals(money(3_000), cost.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 1 (ordinary receiving/count between multi-chunk opening slices):
     * 1. Plans 17 positive slices of a single quantity-tracked SKU in one warehouse across 2 chunks
     *    (Chunk 0 = 16 slices, Chunk 1 = 1 slice).
     * 2. Posts and checkpoints Chunk 0.
     * 3. Between Chunk 0 and Chunk 1, an authorized ordinary non-opening receipt (`LOCAL_PURCHASE`)
     *    with unrelated document/source IDs AND a `CaptureCount` on that SKU MUST be refused with
     *    `stock.opening_already_established` so no non-opening valuation event pollutes the pool.
     * 4. Cold reopen (`f.reopen()`), then Chunk 1 posts and completes to `COMPLETED (2/2)`.
     * 5. Second cold reopen confirms exact opening stock (17 EA) and carrying value.
     * 6. Once all opening chunks for that SKU have posted, the same authorized ordinary receipt
     *    commits cleanly, and a third cold reopen confirms the combined stock and carrying value.
     */
    @Test
    fun ordinaryReceiptBetweenMultiChunkOpeningSlicesIsRefusedAndRemainingChunkCompletesAcrossReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id(); val supplierId = id()
            val skuMulti = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.interchunk.141")))

            val productId = id(); val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuMulti, productId, Revision(1), Revision(1),
                LocalNamesV1("Multi-Chunk Opening SKU", "صنف متعدد"), "MULTI-17-141", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                ),
                productDefinition = LocalPublishedProductV1(
                    productId, Revision(0), LocalNamesV1("Multi-Chunk Product", "منتج متعدد"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuMulti, LocalConfigurationCodec.canonicalPublication(pub)),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Ordinary Sup", "مورد عادي"), true)))

            // Approve opening basis for 17 EA and ordinary LOCAL_PURCHASE basis for 3 EA on the same SKU & warehouse.
            val openBasisId = id(); val openAllocId = id(); val batchId = id()
            val purchaseBasisId = id(); val purchaseAllocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        openBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(openAllocId, skuMulti, wh, Quantity(each, 17, 0), money(17_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        purchaseBasisId, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(purchaseAllocId, skuMulti, wh, Quantity(each, 3, 0), money(3_600), false)),
                    ),
                ),
            )

            // Plan 17 counted slices across 2 chunks (16 + 1).
            val slices = (1..17).map {
                LocalBulkOpeningSliceInputV1(id(), openAllocId, skuMulti, wh, Quantity(each, 1, 0), money(1_000))
            }
            val planned = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(batchId, openBasisId, Revision(0), slices, emptyList(), "synthetic.multi.17"),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(2, planned.chunks.size)
            val chunk0 = planned.chunks[0]
            val chunk1 = planned.chunks[1]

            // Post and checkpoint Chunk 0 (16 slices).
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0.chunkReceiptId, openBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuMulti, null)),
                            chunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            planned.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(1), 0, chunk0.chunkReceiptId),
                    ),
                ),
            )

            // Between Chunk 0 and Chunk 1: authorized ordinary LOCAL_PURCHASE receipt with unrelated IDs MUST refuse!
            val interChunkOrdinaryReceipt = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), purchaseBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuMulti, Revision(1))),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), purchaseAllocId, id(), skuMulti, wh,
                                    Quantity(each, 3, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(3_600),
                                ),
                            ),
                            "synthetic.interchunk.ordinary.receive",
                        ),
                    ),
                ),
            )
            assertFalse(interChunkOrdinaryReceipt.committed, "Ordinary receipt must be refused while remaining opening chunks for the SKU are pending")
            assertEquals("stock.opening_already_established", interChunkOrdinaryReceipt.code)

            // CaptureCount between Chunk 0 and Chunk 1 MUST also refuse!
            val interChunkCount = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.captureCount(
                        op(),
                        LocalCountCaptureRequest(
                            id(), LocalStockPositionRef(skuMulti, wh, null, StockCustody.RELEASED),
                            Revision(1), "synthetic.interchunk.count",
                        ),
                    ),
                ),
            )
            assertFalse(interChunkCount.committed, "Inventory count capture must be refused while remaining opening chunks for the SKU are pending")
            assertEquals("stock.opening_already_established", interChunkCount.code)

            // Cold reopen between the refused inter-chunk movements and Chunk 1!
            f.reopen()

            // Post Chunk 1 (remaining 1 slice) and confirm to COMPLETED (2/2)!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk1.chunkReceiptId, openBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuMulti, Revision(1))),
                            chunk1.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            planned.reasonCode,
                        ),
                    ),
                ),
            )
            val completed = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(2), 1, chunk1.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completed.result)).batch.status,
            )

            f.reopen()
            val openingCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuMulti))).payload).rows.single()
            assertEquals(Quantity(each, 17, 0), openingCost.quantity)
            assertEquals(money(17_000), openingCost.carryingValue)

            // Once all opening chunks have posted, ordinary receiving for `skuMulti` succeeds immediately!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), purchaseBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuMulti, Revision(2))),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), purchaseAllocId, id(), skuMulti, wh,
                                    Quantity(each, 3, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(3_600),
                                ),
                            ),
                            "synthetic.postopening.ordinary.receive",
                        ),
                    ),
                ),
            )
            f.reopen()
            val combinedCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuMulti))).payload).rows.single()
            assertEquals(Quantity(each, 20, 0), combinedCost.quantity)
            assertEquals(money(20_600), combinedCost.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Findings 2 & 3 (two genuine pre-#561 / #560 pending plans for the same fresh SKU,
     * where the later losing plan's Chunk 0 also carries an unrelated fresh SKU `skuY`):
     * 1. Seeds an actual #560-format store (with `receipt/` reservation claims) containing two pending
     *    plans `batchA` (planned earlier on `basisA` for `skuX`) and `batchB` (planned later on `basisB`
     *    for `{skuX, skuY}` together in Chunk 0), neither having posted Chunk 0 yet.
     * 2. Cold-upgrades (`f.reopen()`) onto 100% unmodified production handlers -> OPERATIONAL.
     * 3. Attempting the later plan Chunk 0 FIRST refuses cleanly (`stock.opening_already_established`).
     * 4. Cold reopen verifies the refusal replays cleanly before the winner posts.
     * 5. The earlier winning plan posts Chunk 0 and completes to `COMPLETED` with no deadlock.
     * 6. Retrying the losing plan Chunk 0 stays refused (`stock.opening_already_established`).
     * 7. Ordinary non-opening receiving succeeds for BOTH `skuX` AND unrelated fresh `skuY` after the
     *    winner completes (proving a superseded multi-SKU #560 loser never blocks `skuX` or `skuY`).
     * 8. Final cold reopen verifies OPERATIONAL state and exact stock/carrying value conservation.
     */
    @Test
    fun pre561CompetingPendingPlansForSameFreshSkuResolveDeterministicallyAfterUpgrade() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalBulkOpeningCodec.COMMAND) {
                            LegacyPr555BulkOpeningWriter(writeReceiptClaims = true)
                        } else handler
                    }
                },
            )
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id(); val supplierId = id()
            val skuShared = id()
            val skuUnrelatedY = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr560.competing.141")))

            suspend fun installQtySku(skuId: DomainId, code: String) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Upgraded SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Upgraded Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installQtySku(skuShared, "UPG-COMP-X")
            installQtySku(skuUnrelatedY, "UPG-COMP-Y")
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Post-Upgrade Sup", "مورد"), true)))

            // Choose deterministic IDs so batchA < batchB even when both commit within the same millisecond.
            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocBX = id(); val allocBY = id()
            val purchaseBasisX = id(); val purchaseAllocX = id()
            val purchaseBasisY = id(); val purchaseAllocY = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuShared, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBX, skuShared, wh, Quantity(each, 4, 0), money(4_000), false),
                            LocalApprovedStockLineV1(allocBY, skuUnrelatedY, wh, Quantity(each, 3, 0), money(3_000), false),
                        ),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        purchaseBasisX, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(purchaseAllocX, skuShared, wh, Quantity(each, 2, 0), money(2_400), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        purchaseBasisY, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(purchaseAllocY, skuUnrelatedY, wh, Quantity(each, 6, 0), money(6_600), false)),
                    ),
                ),
            )

            // Under #560, batchA (winner: {skuShared}) and batchB (loser: {skuShared, skuUnrelatedY} in Chunk 0) both commit!
            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuShared, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr560.plan.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val loser = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchBId, basisB, Revision(0),
                                    listOf(
                                        LocalBulkOpeningSliceInputV1(id(), allocBX, skuShared, wh, Quantity(each, 4, 0), money(4_000)),
                                        LocalBulkOpeningSliceInputV1(id(), allocBY, skuUnrelatedY, wh, Quantity(each, 3, 0), money(3_000)),
                                    ),
                                    emptyList(), "synthetic.pr560.plan.b",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val winnerChunk0 = winner.chunks.single()
            val loserChunk0 = loser.chunks.single()

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            f.reopen()

            // Attempting the losing (later) pending plan first MUST refuse cleanly rather than deadlocking!
            val loserAttemptBefore = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            loserChunk0.chunkReceiptId, loser.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, null), LocalStockItemVersion(skuUnrelatedY, null)),
                            loserChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            loser.reasonCode,
                        ),
                    ),
                ),
            )
            assertFalse(loserAttemptBefore.committed, "Superseded competing #560 plan must refuse cleanly")
            assertEquals("stock.opening_already_established", loserAttemptBefore.code)

            // Cold reopen between the loser refusal and winner posting!
            f.reopen()

            // Canonical winning plan posts Chunk 0 for `skuShared` and completes to COMPLETED!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            val completedWinner = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completedWinner.result)).batch.status,
            )

            // Retrying the losing plan after winner completion stays refused!
            val loserAttemptAfter = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            loserChunk0.chunkReceiptId, loser.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, Revision(1)), LocalStockItemVersion(skuUnrelatedY, null)),
                            loserChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            loser.reasonCode,
                        ),
                    ),
                ),
            )
            assertFalse(loserAttemptAfter.committed, "Losing #560 plan must remain refused after winning plan completed")
            assertEquals("stock.opening_already_established", loserAttemptAfter.code)

            // Ordinary non-opening receiving succeeds for BOTH `skuShared` AND unrelated fresh `skuUnrelatedY`!
            // (Finding 3: superseded multi-SKU loser `{skuShared, skuUnrelatedY}` must NOT block `skuUnrelatedY`!)
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), purchaseBasisX, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, Revision(1))),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), purchaseAllocX, id(), skuShared, wh,
                                    Quantity(each, 2, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(2_400),
                                ),
                            ),
                            "synthetic.pr560.postwinner.ordinary.x",
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), purchaseBasisY, Revision(0),
                            listOf(LocalStockItemVersion(skuUnrelatedY, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), purchaseAllocY, id(), skuUnrelatedY, wh,
                                    Quantity(each, 6, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(6_600),
                                ),
                            ),
                            "synthetic.pr560.postwinner.ordinary.y",
                        ),
                    ),
                ),
            )

            // Final cold reopen verifies OPERATIONAL state and exact conserved stock/value for BOTH SKUs!
            f.reopen()
            val costX = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuShared))).payload).rows.single()
            assertEquals(Quantity(each, 7, 0), costX.quantity)
            assertEquals(money(7_400), costX.carryingValue)
            val costY = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuUnrelatedY))).payload).rows.single()
            assertEquals(Quantity(each, 6, 0), costY.quantity)
            assertEquals(money(6_600), costY.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 1 (real retail checkout between multi-chunk opening slices):
     * 1. Plans 17 positive slices of one sellable SKU across 2 chunks (16 + 1) and posts/checkpoints Chunk 0.
     * 2. Opens a cash session, creates a real retail order for 2 EA of that SKU, and attempts real
     *    retail collection `Begin` (which calls `LocalStockRelationalServices.reserveRetail`) between
     *    Chunk 0 and Chunk 1 -> MUST refuse (`sales.stock.unavailable`) so no reservation or sale
     *    pollutes the pool before Chunk 1 posts.
     * 3. Cold reopen verifies `LocalNormalizedStockRejectionProducer` -> `requireNativeRetailInsufficiency`
     *    replays the pending-opening checkout refusal cleanly.
     * 4. Chunk 1 posts and completes to `COMPLETED (2/2)`; cold reopen verifies 17 EA / 17,000 carrying value.
     * 5. Once opening is complete, the SAME retail checkout (`Begin` -> `payCash` -> `Finalize`) succeeds,
     *    and a final cold reopen confirms 15 EA / 15,000 conserved stock and carrying value.
     */
    @Test
    fun retailCheckoutBetweenMultiChunkOpeningSlicesIsRefusedAndCompletesAfterOpeningFinishes() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuMulti = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.checkout.interchunk.141")))

            val productId = id(); val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuMulti, productId, Revision(1), Revision(1),
                LocalNamesV1("Sellable Multi-Chunk SKU", "صنف بيع متعدد"), "SELL-MULTI-141", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                ),
                productDefinition = LocalPublishedProductV1(
                    productId, Revision(0), LocalNamesV1("Sellable Multi-Chunk Product", "منتج بيع متعدد"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuMulti, LocalConfigurationCodec.canonicalPublication(pub)),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            configure(
                LocalConfigurationRequestV1.ConfigureSalesRoute(
                    null,
                    LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh, true),
                ),
            )

            // Open cash drawer and session for genuine retail checkout.
            val drawer = id(); val cash = id()
            for (cmd in listOf(
                LocalCashRequestV1.ConfigureDrawer(drawer, "Opening checkout drawer", Currency.EGP),
                LocalCashRequestV1.ConfigureCustodian(f.actor),
                LocalCashRequestV1.Open(cash, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), at)),
            )) {
                applied(f.execute(LocalSalesCommands.cash(op(), cmd)))
            }

            // Plan 17 counted slices across 2 chunks (16 + 1) and post/checkpoint Chunk 0.
            val openBasisId = id(); val openAllocId = id(); val batchId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        openBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(openAllocId, skuMulti, wh, Quantity(each, 17, 0), money(17_000), false)),
                    ),
                ),
            )
            val slices = (1..17).map {
                LocalBulkOpeningSliceInputV1(id(), openAllocId, skuMulti, wh, Quantity(each, 1, 0), money(1_000))
            }
            val planned = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(batchId, openBasisId, Revision(0), slices, emptyList(), "synthetic.checkout.multi.17"),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val chunk0 = planned.chunks[0]
            val chunk1 = planned.chunks[1]

            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk0.chunkReceiptId, openBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuMulti, null)),
                            chunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            planned.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(1), 0, chunk0.chunkReceiptId),
                    ),
                ),
            )

            // Create real retail order for 2 EA of `skuMulti` and attempt retail checkout Begin between chunks!
            val catalogRevision = checkNotNull(
                LocalConfigurationCodec.decodePage(
                    assertIs<ReadReply.Data>(f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU))))).payload,
                ).catalogRevision,
            )
            val orderId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderId,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision,
                                listOf(LocalOrderLineV1(id(), id(), skuMulti, Quantity(each, 2, 0))),
                            ),
                        ),
                    ),
                ),
            )
            val cashRev = assertIs<LocalCashReadResultV1.Session>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload),
            ).session.revision
            val interChunkBegin = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, cashRev, id(), id()),
                    ),
                ),
            )
            assertFalse(interChunkBegin.committed, "Retail checkout reservation must refuse while opening chunks remain pending")
            assertEquals("sales.stock.unavailable", interChunkBegin.code)

            // Cold reopen between the refused retail checkout and Chunk 1!
            f.reopen()

            // Post Chunk 1 (remaining 1 slice) and confirm to COMPLETED (2/2)!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunk1.chunkReceiptId, openBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuMulti, Revision(1))),
                            chunk1.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            planned.reasonCode,
                        ),
                    ),
                ),
            )
            val completed = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchId, Revision(2), 1, chunk1.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completed.result)).batch.status,
            )

            f.reopen()
            val afterOpening = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuMulti))).payload).rows.single()
            assertEquals(Quantity(each, 17, 0), afterOpening.quantity)
            assertEquals(money(17_000), afterOpening.carryingValue)

            // Now complete the real retail checkout (Begin -> payCash -> Finalize) for 2 EA!
            val collectionId = id()
            val cashRevAfterOpening = assertIs<LocalCashReadResultV1.Session>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload),
            ).session.revision
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, cashRevAfterOpening, collectionId, id()),
                    ),
                ),
            )
            val ownerSession = f.uiOwner()
            try {
                val colReadBefore = assertIs<LocalCollectionReadResultV1.Collection>(
                    LocalCollectionReadCodec.decode(
                        assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(collectionId)))).payload,
                    ),
                ).value
                val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(
                    ownerSession.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(collectionId, amount = colReadBefore.payable)),
                ).value
                val payOp = assertIs<LocalRetailPhysicalReply.Staged>(ownerSession.retailPhysical.stage(prepared)).value.operationId
                val lifetime = LocalRetailPhysicalLifetime()
                try {
                    val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(ownerSession.retailPhysical.start(payOp, lifetime)).value
                    val recOp = instruction.display.recordingOperationId
                    assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                        instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), at), colReadBefore.payable, money(0))),
                    )
                    withTimeout(90_000L) {
                        while (true) {
                            val reply = ownerSession.retailPhysical.recover(recOp)
                            if (reply is LocalRetailPhysicalReply.Progress && reply.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) return@withTimeout
                            delay(100)
                        }
                    }
                    val appPrep = assertIs<LocalRetailPhysicalReply.Prepared>(
                        ownerSession.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL)),
                    ).value
                    val appOp = assertIs<LocalRetailPhysicalReply.Staged>(ownerSession.retailPhysical.stage(appPrep)).value.operationId
                    assertEquals(
                        LocalRetailDurableState.FINANCIALLY_APPLIED,
                        assertIs<LocalRetailPhysicalReply.Progress>(ownerSession.retailPhysical.continueSql(appOp)).value.state,
                    )
                    assertIs<LocalAcknowledgementResult.Acknowledged>(ownerSession.workflows.acknowledgeRecorded(payOp))
                    assertIs<LocalAcknowledgementResult.Acknowledged>(ownerSession.workflows.acknowledgeRecorded(appOp))
                } finally {
                    lifetime.deny()
                }
                val colReadAfterPay = assertIs<LocalCollectionReadResultV1.Collection>(
                    LocalCollectionReadCodec.decode(
                        assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(collectionId)))).payload,
                    ),
                ).value
                val reservation = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(
                    LocalCollectionReadCodec.decode(
                        assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(collectionId)))).payload,
                    ),
                )
                applied(
                    f.execute(
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Finalize(
                                colReadAfterPay.orderId, colReadAfterPay.orderRevision,
                                collectionId, colReadAfterPay.collectionRevision,
                                reservation.revision, id(), id(),
                            ),
                        ),
                    ),
                )
            } finally {
                ownerSession.close()
            }

            // Final cold reopen verifies conserved inventory (15 EA) and carrying value (15,000)!
            f.reopen()
            val afterSale = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuMulti))).payload).rows.single()
            assertEquals(Quantity(each, 15, 0), afterSale.quantity)
            assertEquals(money(15_000), afterSale.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 2 (cold-upgrade replay of a genuine #561 refusal of the winning plan):
     * 1. Seeds an actual #560 store with two pending plans `batchA` (canonically earlier) and `batchB`
     *    (later) on the same fresh SKU, then records an exact #561 `stock.opening_already_established`
     *    refusal when `batchA` attempts its correctly formed Chunk 0 while `batchB` is still unposted.
     * 2. Cold-upgrades (`f.reopen()`) onto 100% unmodified production handlers -> MUST open OPERATIONAL
     *    (replay-only verification accepts the exact retained #561 refusal and its resources).
     * 3. After upgrade, `batchA` posts Chunk 0 live cleanly and reaches `COMPLETED`; second cold reopen
     *    confirms OPERATIONAL state and exact conserved stock/carrying value.
     */
    @Test
    fun historicalPr561WinningPlanRefusalReplaysCleanlyAfterUpgrade() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
        try {
            var winnerReceiptIdToRefuseLikePr561: DomainId? = null
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND -> LegacyPr555BulkOpeningWriter(writeReceiptClaims = true)
                            LocalStockRelationalProfileV2.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalStockRelationalCommandsV2.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                // Emulate exact PR #561 behavior before #563 tie-breaking:
                                                // even the canonically earlier plan refused OPENING_ALREADY_ESTABLISHED
                                                // when another unposted #560 plan existed for the same fresh SKU.
                                                if (decoded is LocalStockRelationalCommand.Receive &&
                                                    decoded.opening &&
                                                    decoded.request.receiptId == winnerReceiptIdToRefuseLikePr561
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "stock.opening_already_established",
                                                        LocalStockCommandCodec.result(
                                                            LocalStockResult(
                                                                LocalStockResultKind.REJECTED,
                                                                decoded.request.receiptId,
                                                                emptyList(),
                                                                LocalStockFailure.OPENING_ALREADY_ESTABLISHED,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuShared = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr561.winner.refusal.141")))

            val productId = id(); val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuShared, productId, Revision(1), Revision(1),
                LocalNamesV1("PR561 Replay SKU", "صنف ترقية 561"), "PR561-WIN-141", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                ),
                productDefinition = LocalPublishedProductV1(
                    productId, Revision(0), LocalNamesV1("PR561 Replay Product", "منتج ترقية 561"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuShared, LocalConfigurationCodec.canonicalPublication(pub)),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocB = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuShared, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocB, skuShared, wh, Quantity(each, 4, 0), money(4_000), false)),
                    ),
                ),
            )

            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuShared, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr561.win.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchBId, basisB, Revision(0),
                            listOf(LocalBulkOpeningSliceInputV1(id(), allocB, skuShared, wh, Quantity(each, 4, 0), money(4_000))),
                            emptyList(), "synthetic.pr561.lose.b",
                        ),
                    ),
                ),
            )
            val winnerChunk0 = winner.chunks.single()
            winnerReceiptIdToRefuseLikePr561 = winnerChunk0.chunkReceiptId

            // Record genuine #561 refusal of the canonically winning plan's correctly formed Chunk 0!
            val pr561Refusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            assertFalse(pr561Refusal.committed)
            assertEquals("stock.opening_already_established", pr561Refusal.code)

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            // Must verify the retained #561 winning-plan refusal and open OPERATIONAL!
            f.reopen()

            // Post-upgrade: the exact same winning plan's Chunk 0 now commits cleanly and completes!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuShared, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            val completed = applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )
            assertEquals(
                LocalBulkOpeningBatchStatusV1.COMPLETED,
                assertIs<LocalBulkOpeningResultV1.Recorded>(LocalBulkOpeningCodec.decodeResult(completed.result)).batch.status,
            )

            // Second cold reopen confirms BOTH the historical #561 refusal AND the post-upgrade completion!
            f.reopen()
            val cost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuShared))).payload).rows.single()
            assertEquals(Quantity(each, 5, 0), cost.quantity)
            assertEquals(money(5_000), cost.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 1 (three-version #560 -> #563 -> #565 cold-upgrade sequence):
     * 1. Seeds two #560 plans `batchA = {X}` and `batchB = {X, Y}` in one chunk each.
     * 2. Completes `batchA` (establishing `X`), then submits a valid ordinary purchase receipt
     *    (`opening = false`, unrelated receipt/source IDs) for fresh `Y` under #563 semantics,
     *    recording `stock.opening_already_established` because #563 still treated `batchB`'s
     *    unposted `Y` slice as blocking.
     * 3. Cold-upgrades (`f.reopen()`) onto 100% unmodified production handlers -> MUST open
     *    OPERATIONAL (replaying the genuine #563 ordinary-receipt refusal cleanly).
     * 4. Receives `Y` via a valid ordinary purchase receipt live, then cold-reopens again to
     *    verify exact conserved stock and carrying value for both `X` and `Y`.
     */
    @Test
    fun historicalPr563OrdinaryReceiptRefusalOnSupersededLoserReplaysAndReceivesAfterUpgrade() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
        )
        try {
            var ordinaryReceiptYRefusedUnderPr563: DomainId? = null
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND -> LegacyPr555BulkOpeningWriter(
                                writeReceiptClaims = true,
                                fallback = handler,
                            )
                            LocalStockRelationalProfileV2.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalStockRelationalCommandsV2.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                // Emulate exact PR #563 behavior before whole-chunk supersession:
                                                // ordinary purchase receipt for fresh Y was refused with
                                                // OPENING_ALREADY_ESTABLISHED because losing plan B={X,Y} listed unposted Y.
                                                if (decoded is LocalStockRelationalCommand.Receive &&
                                                    !decoded.opening &&
                                                    decoded.request.receiptId == ordinaryReceiptYRefusedUnderPr563
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "stock.opening_already_established",
                                                        LocalStockCommandCodec.result(
                                                            LocalStockResult(
                                                                LocalStockResultKind.REJECTED,
                                                                decoded.request.receiptId,
                                                                emptyList(),
                                                                LocalStockFailure.OPENING_ALREADY_ESTABLISHED,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id(); val supplierId = id()
            val skuX = id(); val skuY = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr563.threever.141")))

            for ((skuId, code) in listOf(skuX to "PR563-X-141", skuY to "PR563-Y-141")) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Supplier 563", "مورد 563"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocBX = id(); val allocBY = id()
            val purchaseBasisY = id(); val purchaseAllocY = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuX, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000), false),
                            LocalApprovedStockLineV1(allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000), false),
                        ),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        purchaseBasisY, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(purchaseAllocY, skuY, wh, Quantity(each, 6, 0), money(6_600), false)),
                    ),
                ),
            )

            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuX, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr563.win.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchBId, basisB, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000)),
                                LocalBulkOpeningSliceInputV1(id(), allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000)),
                            ),
                            emptyList(), "synthetic.pr563.lose.b",
                        ),
                    ),
                ),
            )

            // Complete winner A={X} under #563.
            val winnerChunk0 = winner.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuX, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )

            // Record genuine #563 ordinary purchase receipt refusal for fresh Y!
            val refusedReceiptId = id()
            ordinaryReceiptYRefusedUnderPr563 = refusedReceiptId
            val pr563Refusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            refusedReceiptId, purchaseBasisY, Revision(0),
                            listOf(LocalStockItemVersion(skuY, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), purchaseAllocY, id(), skuY, wh,
                                    Quantity(each, 6, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(6_600),
                                ),
                            ),
                            "synthetic.pr563.refused.ordinary.y",
                        ),
                    ),
                ),
            )
            assertFalse(pr563Refusal.committed)
            assertEquals("stock.opening_already_established", pr563Refusal.code)

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            // Must verify the genuine #563 ordinary-receipt refusal cleanly and open OPERATIONAL!
            f.reopen()

            // Post-upgrade: ordinary purchase receipt for fresh Y now succeeds cleanly!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), purchaseBasisY, Revision(0),
                            listOf(LocalStockItemVersion(skuY, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), purchaseAllocY, id(), skuY, wh,
                                    Quantity(each, 6, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(6_600),
                                ),
                            ),
                            "synthetic.pr565.postupgrade.ordinary.y",
                        ),
                    ),
                ),
            )

            f.reopen()
            val costX = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuX))).payload).rows.single()
            assertEquals(Quantity(each, 5, 0), costX.quantity)
            assertEquals(money(5_000), costX.carryingValue)
            val costY = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuY))).payload).rows.single()
            assertEquals(Quantity(each, 6, 0), costY.quantity)
            assertEquals(money(6_600), costY.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 Finding 2 (never-posted serial in a superseded losing {X, Y} chunk):
     * 1. Seeds two #560 plans `batchA = {X}` and `batchB = {X, Y(serial S)}` in one chunk each.
     * 2. Cold-upgrades (`f.reopen()`) and completes `batchA`, permanently superseding `batchB`'s
     *    never-posted chunk.
     * 3. Submits an ordinary purchase receipt (`opening = false`, fresh receipt/source IDs) for
     *    serialized `Y` using physical serial `S` -> MUST SUCCEED (releasing the unreachable
     *    never-posted reservation rather than failing `SOURCE_ALREADY_USED`).
     * 4. Cold-reopens (`f.reopen()`), verifies exact stock/value for both `X` and `Y`, and
     *    proves a duplicate receipt reusing serial `S` still refuses (`stock.source_already_used`).
     */
    @Test
    fun supersededMultiSkuLoserReleasesNeverPostedSerialForOrdinaryReceiptWhilePreservingUniqueness() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
        )
        try {
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalBulkOpeningCodec.COMMAND) {
                            LegacyPr555BulkOpeningWriter(writeReceiptClaims = true)
                        } else handler
                    }
                },
            )
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id(); val supplierId = id()
            val skuX = id(); val skuYSerial = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.superseded.serial.141")))

            for ((skuId, code, tracking) in listOf(
                Triple(skuX, "SUP-SER-X-141", LocalTrackingV1.QUANTITY),
                Triple(skuYSerial, "SUP-SER-Y-141", LocalTrackingV1.SERIAL),
            )) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    tracking, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "500"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Serial Supplier", "مورد تسلسلي"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocBX = id(); val allocBY = id()
            val purchaseBasisY = id(); val purchaseAllocY = id()
            val serialIdS = id()
            val serialCodeS = "SN-SUPERSEDED-PHYSICAL-01"
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuX, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000), false),
                            LocalApprovedStockLineV1(allocBY, skuYSerial, wh, Quantity(each, 1, 0), money(12_000), false),
                        ),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        purchaseBasisY, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(purchaseAllocY, skuYSerial, wh, Quantity(each, 2, 0), money(24_000), false)),
                    ),
                ),
            )

            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuX, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.supser.win.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchBId, basisB, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000)),
                                LocalBulkOpeningSliceInputV1(
                                    id(), allocBY, skuYSerial, wh, Quantity(each, 1, 0), money(12_000),
                                    serialId = serialIdS, serialCode = serialCodeS,
                                    disposition = LocalReceiptDisposition.QUARANTINE,
                                ),
                            ),
                            emptyList(), "synthetic.supser.lose.b",
                        ),
                    ),
                ),
            )

            // Cold-upgrade onto 100% unmodified production handlers.
            f.reopen()

            // Complete winner A={X}, permanently superseding loser B={X, Y(S)}.
            val winnerChunk0 = winner.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuX, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )

            // Ordinary purchase receipt for Y using physical serial S MUST succeed cleanly!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), purchaseBasisY, Revision(0),
                            listOf(LocalStockItemVersion(skuYSerial, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), purchaseAllocY, id(), skuYSerial, wh,
                                    Quantity(each, 1, 0), null, null, null,
                                    LocalReceiptDisposition.QUARANTINE, money(12_000),
                                    serialId = serialIdS, serialCode = serialCodeS,
                                ),
                            ),
                            "synthetic.supser.ordinary.y.serial",
                        ),
                    ),
                ),
            )

            // Cold reopen on 100% unmodified production handlers confirms conserved stock/value for X and Y(serial S)!
            f.reopen()
            val costX = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuX))).payload).rows.single()
            assertEquals(Quantity(each, 5, 0), costX.quantity)
            assertEquals(money(5_000), costX.carryingValue)
            val costY = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuYSerial))).payload).rows.single()
            assertEquals(Quantity(each, 1, 0), costY.quantity)
            assertEquals(money(12_000), costY.carryingValue)

            // Reopen with the stock-rejection probe to assert duplicate receipt of serial S refuses SOURCE_ALREADY_USED.
            f.reopenWithStockRejectionProbe()
            f.captureProbeStockRejection = true
            f.lastProbeStockFailure = null
            val duplicateSerial = f.execute(
                LocalStockRelationalCommandsV2.receive(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), purchaseBasisY, Revision(0),
                        listOf(LocalStockItemVersion(skuYSerial, Revision(1))),
                        listOf(
                            LocalGoodsReceiptLine(
                                id(), purchaseAllocY, id(), skuYSerial, wh,
                                Quantity(each, 1, 0), null, null, null,
                                LocalReceiptDisposition.QUARANTINE, money(12_000),
                                serialId = serialIdS, serialCode = serialCodeS,
                            ),
                        ),
                        "synthetic.supser.duplicate.serial",
                    ),
                ),
            )
            f.captureProbeStockRejection = false
            assertTrue(
                duplicateSerial !is MutationReply.Recorded || !duplicateSerial.committed,
                "Duplicate receipt of already-posted serial S must never commit, got: $duplicateSerial",
            )
            assertEquals(LocalStockFailure.SOURCE_ALREADY_USED, f.lastProbeStockFailure)

            val costYAfterDup = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuYSerial))).payload).rows.single()
            assertEquals(Quantity(each, 1, 0), costYAfterDup.quantity)
            assertEquals(money(12_000), costYAfterDup.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 cold-upgrade replay of PR #564 `SendProduction` refusal on a superseded
     * losing opening plan's source ID:
     * 1. Seeds two pre-#561 single-chunk plans `batchA = {X}` and `batchB = {X, Y}` where `batchB`'s
     *    slice for `Y` carries the derived `productionStockEventId("v2.production-issue", "$batchId/$skuZ")`.
     * 2. Completes `batchA` (superseding `batchB`), stocks independent ingredient `Z` via ordinary
     *    opening receipt, and records the genuine PR #564 `SendProduction` `INSUFFICIENT_INGREDIENT_STOCK`
     *    refusal caused by `batchB`'s unposted superseded slice holding that derived issue event ID.
     * 3. Cold-upgrades (`f.reopen()`) onto 100% unmodified production handlers -> MUST reopen cleanly
     *    and verify exact retained refusal code, result bytes, and resources.
     * 4. Commits a fresh `SendProduction` against `Z` (reusing `batchId`, proving the superseded
     *    source ID reservation was released live) -> MUST SUCCEED with exact cost conservation, and
     *    survives a second `f.reopen()`.
     */
    @Test
    fun historicalPr564ProductionRefusalOnSupersededSourceIdReplaysAndCommitsFreshProductionAfterUpgrade() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
        )
        try {
            val legacyRefusedBatchId = id()
            var emulatePr564SupersededProductionRefusal = false
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND ->
                                LegacyPr555BulkOpeningWriter(writeReceiptClaims = true, fallback = handler as MasterCommandHandler)
                            LocalProductionBatchCodec.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalProductionBatchCodec.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                // Emulate exact PR #564 refusal: before #565 excluded
                                                // unreachable superseded chunks from sourceId matching,
                                                // SendProduction recorded INSUFFICIENT_INGREDIENT_STOCK.
                                                if (emulatePr564SupersededProductionRefusal &&
                                                    decoded is LocalProductionBatchRequestV1.SendProduction &&
                                                    decoded.batchId == legacyRefusedBatchId
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "sales.production-batch.refused",
                                                        LocalProductionBatchCodec.result(
                                                            LocalProductionBatchResultV1.Refused(
                                                                LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )

            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuX = id(); val skuY = id(); val skuZ = id(); val outputSku = id()
            val recipeId = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr564.prod.replay.141")))

            for ((skuId, code) in listOf(
                skuX to "PR564-PROD-X",
                skuY to "PR564-PROD-Y",
                skuZ to "PR564-PROD-Z",
                outputSku to "PR564-PROD-OUT",
            )) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocBX = id(); val allocBY = id()
            val basisZ = id(); val allocZ = id()
            val collidingProductionIssueEventId = productionStockEventId(
                "v2.production-issue",
                "${legacyRefusedBatchId.value}/${skuZ.value}",
            )

            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuX, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000), false),
                            LocalApprovedStockLineV1(allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000), false),
                        ),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisZ, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocZ, skuZ, wh, Quantity(each, 10, 0), money(10_000), false)),
                    ),
                ),
            )

            // Seed pre-#561 plans A={X} and B={X, Y} where B's slice for Y uses the derived production issue event ID.
            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuX, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr564.prod.win.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchBId, basisB, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000)),
                                LocalBulkOpeningSliceInputV1(
                                    collidingProductionIssueEventId, allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000),
                                ),
                            ),
                            emptyList(), "synthetic.pr564.prod.lose.b",
                        ),
                    ),
                ),
            )

            // Complete A={X}, permanently superseding B={X, Y}.
            val winnerChunk0 = winner.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuX, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )

            // Stock independently owned ingredient Z: 10 units @ 10_000 minor (1_000 minor/unit).
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basisZ, Revision(0),
                            listOf(LocalStockItemVersion(skuZ, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), allocZ, id(), skuZ, wh,
                                    Quantity(each, 10, 0), null, null, null,
                                    LocalReceiptDisposition.RELEASED, money(10_000),
                                ),
                            ),
                            "synthetic.pr564.prod.stock.z",
                        ),
                    ),
                ),
            )

            // Record genuine PR #564 SendProduction refusal caused by B's superseded colliding source ID.
            emulatePr564SupersededProductionRefusal = true
            val sendRequest = LocalProductionBatchRequestV1.SendProduction(
                batchId = legacyRefusedBatchId,
                recipeId = recipeId,
                recipeRevision = Revision(1),
                outputSkuId = outputSku,
                warehouseId = wh,
                estimatedYield = Quantity(each, 2, 0),
                issuedIngredients = listOf(
                    LocalProductionIngredientIssueV1(skuZ, Quantity(each, 4, 0), money(1)),
                ),
            )
            val legacyRefusal = assertIs<MutationReply.Recorded>(
                f.execute(LocalProductionBatchCodec.command(op(), sendRequest)),
            )
            emulatePr564SupersededProductionRefusal = false
            assertFalse(legacyRefusal.committed)
            assertEquals("sales.production-batch.refused", legacyRefusal.code)
            assertEquals(
                LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                assertIs<LocalProductionBatchResultV1.Refused>(LocalProductionBatchCodec.decodeResult(legacyRefusal.result)).reason,
            )

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            f.reopen()

            // Post-upgrade: a fresh SendProduction against Z using the previously colliding derived event ID
            // MUST now commit cleanly with exact moving-average cost conservation (4 * 1_000 = 4_000 minor).
            val postUpgradeCommit = applied(
                f.execute(LocalProductionBatchCodec.command(op(), sendRequest)),
            )
            val recordedBatch = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(postUpgradeCommit.result),
            ).batch
            assertEquals(LocalProductionBatchStateV1.IN_PROGRESS_WIP, recordedBatch.state)
            assertEquals(money(4_000), recordedBatch.totalIssuedCost)

            // Second cold reopen confirms BOTH the retained PR #564 refusal and the post-upgrade production commit!
            f.reopen()
            val costZ = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuZ))).payload).rows.single()
            assertEquals(Quantity(each, 6, 0), costZ.quantity)
            assertEquals(money(6_000), costZ.carryingValue)
            val readBatch = assertIs<LocalProductionBatchReadResultV1.Found>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalProductionBatchCodec.read(legacyRefusedBatchId))).payload,
                ),
            ).batch
            assertEquals(LocalProductionBatchStateV1.IN_PROGRESS_WIP, readBatch.state)
            assertEquals(money(4_000), readBatch.totalIssuedCost)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #141 two-ingredient PR #564 `SendProduction` cold-upgrade replay when strict
     * replay passes ingredient 1 (whose superseded source ID was released by #565) and encounters a
     * permanent `sourceClaim` (`SOURCE_ALREADY_USED`) on ingredient 2:
     * 1. Seeds pre-#561 plans `A={X}` and `B={X, Y}` where `A`'s posted slice source ID equals the
     *    derived production issue event ID for ingredient `X` (permanent claim once `A` completes)
     *    and `B`'s unposted slice source ID equals the derived production issue event ID for `Z`.
     * 2. Completes `A` (superseding `B`), stocks `Z`, and records the genuine PR #564 two-ingredient
     *    `SendProduction([Z, X])` `INSUFFICIENT_INGREDIENT_STOCK` refusal (stopped on `Z` before `X`).
     * 3. Cold-upgrades (`f.reopen()`) onto unmodified production handlers -> MUST reopen cleanly
     *    (falling back to the historical rule instead of failing on `X`'s `SOURCE_ALREADY_USED`),
     *    leaving both `Z` and `X` stock & carrying value untouched by the refusal.
     * 4. Commits a fresh two-ingredient `SendProduction([Z, X])` with a fresh batch ID -> MUST
     *    succeed with exact cost conservation across a second `f.reopen()`.
     */
    @Test
    fun historicalPr564TwoIngredientProductionRefusalReplaysWhenSecondIngredientHitsPermanentSourceClaim() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
        )
        try {
            val legacyRefusedBatchId = id()
            var emulatePr564SupersededProductionRefusal = false
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND ->
                                LegacyPr555BulkOpeningWriter(writeReceiptClaims = true, fallback = handler)
                            LocalProductionBatchCodec.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalProductionBatchCodec.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                if (emulatePr564SupersededProductionRefusal &&
                                                    decoded is LocalProductionBatchRequestV1.SendProduction &&
                                                    decoded.batchId == legacyRefusedBatchId
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "sales.production-batch.refused",
                                                        LocalProductionBatchCodec.result(
                                                            LocalProductionBatchResultV1.Refused(
                                                                LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )

            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuX = id(); val skuY = id(); val skuZ = id(); val outputSku = id()
            val recipeId = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr564.prod2.replay.141")))

            for ((skuId, code) in listOf(
                skuX to "PR564-PROD2-X",
                skuY to "PR564-PROD2-Y",
                skuZ to "PR564-PROD2-Z",
                outputSku to "PR564-PROD2-OUT",
            )) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocBX = id(); val allocBY = id()
            val basisZ = id(); val allocZ = id()
            val collidingIssueEventIdZ = productionStockEventId(
                "v2.production-issue",
                "${legacyRefusedBatchId.value}/${skuZ.value}",
            )
            val permanentClaimIssueEventIdX = productionStockEventId(
                "v2.production-issue",
                "${legacyRefusedBatchId.value}/${skuX.value}",
            )

            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuX, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000), false),
                            LocalApprovedStockLineV1(allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000), false),
                        ),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisZ, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocZ, skuZ, wh, Quantity(each, 10, 0), money(10_000), false)),
                    ),
                ),
            )

            // Plan A={X} with X's derived production issue ID (becomes a permanent sourceClaim upon completion)
            // and Plan B={X, Y} with Z's derived production issue ID (unposted superseded slice).
            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(permanentClaimIssueEventIdX, allocA, skuX, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr564.prod2.win.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchBId, basisB, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000)),
                                LocalBulkOpeningSliceInputV1(collidingIssueEventIdZ, allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000)),
                            ),
                            emptyList(), "synthetic.pr564.prod2.lose.b",
                        ),
                    ),
                ),
            )

            // Complete A={X}: commits permanent sourceClaim for permanentClaimIssueEventIdX and supersedes B.
            val winnerChunk0 = winner.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuX, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )

            // Stock ingredient Z: 10 units @ 10_000 minor (1_000 minor/unit).
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basisZ, Revision(0),
                            listOf(LocalStockItemVersion(skuZ, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), allocZ, id(), skuZ, wh,
                                    Quantity(each, 10, 0), null, null, null,
                                    LocalReceiptDisposition.RELEASED, money(10_000),
                                ),
                            ),
                            "synthetic.pr564.prod2.stock.z",
                        ),
                    ),
                ),
            )

            // Record genuine PR #564 two-ingredient SendProduction([Z, X]) refusal on ingredient 1 (Z).
            emulatePr564SupersededProductionRefusal = true
            val legacyRefusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalProductionBatchCodec.command(
                        op(),
                        LocalProductionBatchRequestV1.SendProduction(
                            batchId = legacyRefusedBatchId,
                            recipeId = recipeId,
                            recipeRevision = Revision(1),
                            outputSkuId = outputSku,
                            warehouseId = wh,
                            estimatedYield = Quantity(each, 2, 0),
                            issuedIngredients = listOf(
                                LocalProductionIngredientIssueV1(skuZ, Quantity(each, 4, 0), money(1)),
                                LocalProductionIngredientIssueV1(skuX, Quantity(each, 2, 0), money(1)),
                            ),
                        ),
                    ),
                ),
            )
            emulatePr564SupersededProductionRefusal = false
            assertFalse(legacyRefusal.committed)
            assertEquals("sales.production-batch.refused", legacyRefusal.code)
            assertEquals(
                LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                assertIs<LocalProductionBatchResultV1.Refused>(LocalProductionBatchCodec.decodeResult(legacyRefusal.result)).reason,
            )

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            // Strict replay passes Z and hits A's permanent sourceClaim on X (SOURCE_ALREADY_USED),
            // then falls back to allowHistoricalPre565SupersededConflict = true and reproduces the exact Z refusal!
            f.reopen()

            // Verify stock & carrying value of both Z and X remain completely unchanged by the refusal!
            val costZBefore = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuZ))).payload).rows.single()
            assertEquals(Quantity(each, 10, 0), costZBefore.quantity)
            assertEquals(money(10_000), costZBefore.carryingValue)
            val costXBefore = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuX))).payload).rows.single()
            assertEquals(Quantity(each, 5, 0), costXBefore.quantity)
            assertEquals(money(5_000), costXBefore.carryingValue)

            // Fresh two-ingredient SendProduction([Z, X]) commits cleanly post-upgrade with exact cost conservation.
            val freshBatchId = id()
            val freshCommit = applied(
                f.execute(
                    LocalProductionBatchCodec.command(
                        op(),
                        LocalProductionBatchRequestV1.SendProduction(
                            batchId = freshBatchId,
                            recipeId = recipeId,
                            recipeRevision = Revision(1),
                            outputSkuId = outputSku,
                            warehouseId = wh,
                            estimatedYield = Quantity(each, 2, 0),
                            issuedIngredients = listOf(
                                LocalProductionIngredientIssueV1(skuZ, Quantity(each, 4, 0), money(1)),
                                LocalProductionIngredientIssueV1(skuX, Quantity(each, 2, 0), money(1)),
                            ),
                        ),
                    ),
                ),
            )
            val freshBatch = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(freshCommit.result),
            ).batch
            assertEquals(LocalProductionBatchStateV1.IN_PROGRESS_WIP, freshBatch.state)
            assertEquals(money(6_000), freshBatch.totalIssuedCost)

            // Second cold reopen confirms both the retained #564 refusal and the post-upgrade production commit!
            f.reopen()
            val costZAfter = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuZ))).payload).rows.single()
            assertEquals(Quantity(each, 6, 0), costZAfter.quantity)
            assertEquals(money(6_000), costZAfter.carryingValue)
            val costXAfter = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuX))).payload).rows.single()
            assertEquals(Quantity(each, 3, 0), costXAfter.quantity)
            assertEquals(money(3_000), costXAfter.carryingValue)
        } finally {
            f.close()
        }
    }

    /**
     * Negative cold-reopen regression for #141:
     * With single-chunk plans `A={X}` (completed with 5 released, unreserved units of `X`) and
     * `B={X, Y}` (unposted and permanently superseded), PR #564 already excluded superseded chunks
     * from SKU matching on production debits and could only refuse on a matching source ID.
     * Injecting an unsupported `SendProduction` `INSUFFICIENT_INGREDIENT_STOCK` refusal for 1 unit
     * of `X` with NO source ID collision MUST fail cold history qualification (`UNRESOLVED`), never
     * being accepted by the historical pre-#565 identity fallback.
     */
    @Test
    fun unsupportedProductionShortageWithoutSourceCollisionIsRejectedOnColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
        )
        try {
            val forgedBatchId = id()
            var injectUnsupportedProductionShortage = false
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND ->
                                LegacyPr555BulkOpeningWriter(writeReceiptClaims = true, fallback = handler)
                            LocalProductionBatchCodec.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalProductionBatchCodec.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                if (injectUnsupportedProductionShortage &&
                                                    decoded is LocalProductionBatchRequestV1.SendProduction &&
                                                    decoded.batchId == forgedBatchId
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "sales.production-batch.refused",
                                                        LocalProductionBatchCodec.result(
                                                            LocalProductionBatchResultV1.Refused(
                                                                LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )

            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuX = id(); val skuY = id(); val outputSku = id()
            val recipeId = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr568.neg.141")))

            for ((skuId, code) in listOf(
                skuX to "PR568-NEG-X",
                skuY to "PR568-NEG-Y",
                outputSku to "PR568-NEG-OUT",
            )) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocBX = id(); val allocBY = id()

            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuX, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000), false),
                            LocalApprovedStockLineV1(allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000), false),
                        ),
                    ),
                ),
            )

            // Plan A={X} and B={X, Y} using completely distinct fresh source IDs (NO collision with forgedBatchId).
            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuX, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr568.neg.win.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchBId, basisB, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000)),
                                LocalBulkOpeningSliceInputV1(id(), allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000)),
                            ),
                            emptyList(), "synthetic.pr568.neg.lose.b",
                        ),
                    ),
                ),
            )

            // Complete A={X} with 5 released, unreserved units of X and leave B unposted.
            val winnerChunk0 = winner.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuX, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )

            // Inject an unsupported INSUFFICIENT_INGREDIENT_STOCK refusal for 1 unit of X (5 available, no source collision).
            injectUnsupportedProductionShortage = true
            val injectedRefusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalProductionBatchCodec.command(
                        op(),
                        LocalProductionBatchRequestV1.SendProduction(
                            batchId = forgedBatchId,
                            recipeId = recipeId,
                            recipeRevision = Revision(1),
                            outputSkuId = outputSku,
                            warehouseId = wh,
                            estimatedYield = Quantity(each, 1, 0),
                            issuedIngredients = listOf(
                                LocalProductionIngredientIssueV1(skuX, Quantity(each, 1, 0), money(1)),
                            ),
                        ),
                    ),
                ),
            )
            injectUnsupportedProductionShortage = false
            assertFalse(injectedRefusal.committed)
            assertEquals("sales.production-batch.refused", injectedRefusal.code)
            assertEquals(
                LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK,
                assertIs<LocalProductionBatchResultV1.Refused>(LocalProductionBatchCodec.decodeResult(injectedRefusal.result)).reason,
            )

            // Cold reopen on unmodified production handlers MUST reject the unsupported shortage (UNRESOLVED).
            assertEquals(LocalMasterLifecycleMode.UNRESOLVED, f.reopenExpectingUnresolved())
        } finally {
            f.close()
        }
    }

    /**
     * Negative cold-reopen regression for #141 (`CaptureCount` on an already-established SKU):
     * With pre-#561 single-chunk plans `A={X}` (completed with 5 released units of `X`) and
     * `B={X, Y}` (unposted and permanently superseded), capturing a valid count on `X` with a fresh
     * unrelated count ID could NEVER produce `stock.opening_already_established` under any historical
     * writer (#561 did not check SKUs on `CaptureCount`; #563 required `otherHasPosted || !hasItemClaim`;
     * #564+ excluded superseded `B`). Injecting that unsupported refusal MUST fail cold history
     * qualification (`LocalMasterLifecycleMode.UNRESOLVED`).
     */
    @Test
    fun unsupportedCaptureCountOpeningConflictOnEstablishedSkuIsRejectedOnColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
        )
        try {
            val forgedCountId = id()
            var injectUnsupportedCountRefusal = false
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND ->
                                LegacyPr555BulkOpeningWriter(writeReceiptClaims = true, fallback = handler)
                            LocalStockRelationalProfileV2.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalStockRelationalCommandsV2.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                if (injectUnsupportedCountRefusal &&
                                                    decoded is LocalStockRelationalCommand.CaptureCount &&
                                                    decoded.request.countId == forgedCountId
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "stock.opening_already_established",
                                                        LocalStockCommandCodec.result(
                                                            LocalStockResult(
                                                                LocalStockResultKind.REJECTED,
                                                                forgedCountId,
                                                                emptyList(),
                                                                LocalStockFailure.OPENING_ALREADY_ESTABLISHED,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )

            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuX = id(); val skuY = id()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr569.neg.count.141")))

            for ((skuId, code) in listOf(
                skuX to "PR569-CNT-X",
                skuY to "PR569-CNT-Y",
            )) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id(); val allocBX = id(); val allocBY = id()

            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuX, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000), false),
                            LocalApprovedStockLineV1(allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000), false),
                        ),
                    ),
                ),
            )

            // Plan A={X} and B={X, Y} with distinct fresh source IDs.
            val winner = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuX, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr569.cnt.win.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.PlanBatch(
                            batchBId, basisB, Revision(0),
                            listOf(
                                LocalBulkOpeningSliceInputV1(id(), allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000)),
                                LocalBulkOpeningSliceInputV1(id(), allocBY, skuY, wh, Quantity(each, 3, 0), money(3_000)),
                            ),
                            emptyList(), "synthetic.pr569.cnt.lose.b",
                        ),
                    ),
                ),
            )

            // Complete A={X} with 5 released units of X and leave B unposted.
            val winnerChunk0 = winner.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            winnerChunk0.chunkReceiptId, winner.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuX, null)),
                            winnerChunk0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            winner.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(winner.batchId, Revision(1), 0, winnerChunk0.chunkReceiptId),
                    ),
                ),
            )

            // Inject an unsupported stock.opening_already_established refusal on CaptureCount for established X
            // using a fresh unrelated countId.
            injectUnsupportedCountRefusal = true
            val injectedRefusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.captureCount(
                        op(),
                        LocalCountCaptureRequest(
                            forgedCountId,
                            LocalStockPositionRef(skuX, wh, null, StockCustody.RELEASED),
                            Revision(1),
                            "synthetic.pr569.cnt.forged",
                        ),
                    ),
                ),
            )
            injectUnsupportedCountRefusal = false
            assertFalse(injectedRefusal.committed)
            assertEquals("stock.opening_already_established", injectedRefusal.code)

            // Cold reopen on unmodified production handlers MUST reject the unsupported count refusal (UNRESOLVED).
            assertEquals(LocalMasterLifecycleMode.UNRESOLVED, f.reopenExpectingUnresolved())
        } finally {
            f.close()
        }
    }

    /**
     * Cold-upgrade regression for #141 (`PostCount` PR #563 refusal on a partially-posted superseded plan):
     * 1. Seeds two pre-#561 plans: `B` has Chunk 0 = 16 lot slices of `Y` and Chunk 1 = `{X, Y(lot16)}`;
     *    `A` has Chunk 0 = `{X}`.
     * 2. Posts `B` Chunk 0 (`Y` has `otherHasPosted == true` and `otherHasUnposted == true` on `B`) and
     *    completes `A` (`X` itemClaim supersedes `B` Chunk 1 under #564+).
     * 3. Captures an inventory count on `B`'s posted `Y(lot0)` with an unrelated `countId`, and records
     *    the genuine PR #563 `PostCount` `stock.opening_already_established` refusal (since #563 checked
     *    `otherHasUnposted && otherHasPosted` for `PostCount`).
     * 4. Cold-upgrades (`f.reopen()`) onto unmodified production handlers -> MUST reopen `OPERATIONAL`
     *    via `HISTORICAL_PR563` eligibility on `PostCount`.
     * 5. Posts the count live post-upgrade -> MUST SUCCEED cleanly (superseded `B` Chunk 1 no longer
     *    blocks `Y` under `CURRENT`) and survive a second `f.reopen()`.
     */
    @Test
    fun historicalPr563PostCountRefusalOnPartiallyPostedSupersededBatchReplaysAndPostsAfterUpgrade() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
        )
        try {
            val countId = id()
            var emulatePr563PostCountRefusal = false
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        when (handler.key) {
                            LocalBulkOpeningCodec.COMMAND ->
                                LegacyPr555BulkOpeningWriter(writeReceiptClaims = true, fallback = handler)
                            LocalStockRelationalProfileV2.COMMAND -> {
                                val streaming = handler as MasterStreamingCommandHandler
                                object : MasterStreamingCommandHandler {
                                    override val key: CommandKey = streaming.key
                                    override val writableKinds: Set<String> = streaming.writableKinds
                                    override val claimNamespaces: Set<String> = streaming.claimNamespaces
                                    override fun normalize(input: StoredBytes): StoredBytes = streaming.normalize(input)
                                    override suspend fun prepare(
                                        normalized: StoredBytes,
                                        view: CommandReadView,
                                        context: CommandContext,
                                    ): PreparedStreamingMutation {
                                        val inner = streaming.prepare(normalized, view, context)
                                        val decoded = LocalStockRelationalCommandsV2.decode(normalized)
                                        return object : PreparedStreamingMutation() {
                                            override val requirement: AuthorizationRequirement = inner.requirement
                                            override val additionalRequirements: List<AuthorizationRequirement> = inner.additionalRequirements
                                            override val affectedResources: Set<RecoveryResourceKey> = inner.affectedResources
                                            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = inner.recoveryHoldBarrierKinds
                                            override val allowsActionApproval: Boolean = inner.allowsActionApproval
                                            override val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport = inner.actionApprovalBusinessAttribution
                                            override val admissionRestriction: PreparedMutationAdmissionRestriction? = inner.admissionRestriction
                                            override suspend fun propose(
                                                authorization: AuthorizedAction,
                                                recordedAt: UtcInstant,
                                                sink: StreamedCommandSink,
                                            ): StreamedMutationDecision {
                                                if (emulatePr563PostCountRefusal &&
                                                    decoded is LocalStockRelationalCommand.PostCount &&
                                                    decoded.request.countId == countId
                                                ) {
                                                    return StreamedMutationDecision.Reject(
                                                        "stock.opening_already_established",
                                                        LocalStockCommandCodec.result(
                                                            LocalStockResult(
                                                                LocalStockResultKind.REJECTED,
                                                                countId,
                                                                emptyList(),
                                                                LocalStockFailure.OPENING_ALREADY_ESTABLISHED,
                                                            ),
                                                        ),
                                                    )
                                                }
                                                return inner.propose(authorization, recordedAt, sink)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> handler
                        }
                    }
                },
            )

            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val each = id(); val wh = id()
            val skuIds = listOf(id(), id()).sortedBy { it.value }
            val skuY = skuIds[0]; val skuX = skuIds[1]
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pr563.postcount.141")))

            for ((skuId, code, tracking) in listOf(
                Triple(skuX, "PR563-PC-X", LocalTrackingV1.QUANTITY),
                Triple(skuY, "PR563-PC-Y", LocalTrackingV1.LOT),
            )) {
                val productId = id(); val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("SKU $code", "صنف $code"), code, emptyList(), each, 0,
                    tracking, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                    ),
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))

            val batchIds = listOf(id(), id()).sortedBy { it.value }
            val batchAId = batchIds[0]
            val batchBId = batchIds[1]
            val basisA = id(); val allocA = id()
            val basisB = id()
            val allocBIds = listOf(id(), id()).sortedBy { it.value }
            val allocBY = allocBIds[0]; val allocBX = allocBIds[1]
            val lotsY = (0 until 17).map { id() }

            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocA, skuX, wh, Quantity(each, 5, 0), money(5_000), false)),
                    ),
                ),
            )
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisB, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(
                            LocalApprovedStockLineV1(allocBY, skuY, wh, Quantity(each, 17, 0), money(17_000), false),
                            LocalApprovedStockLineV1(allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000), false),
                        ),
                    ),
                ),
            )

            // Plan A={X} (1 chunk) and Plan B=[Chunk 0: 16 lots of Y; Chunk 1: {Y(lot16), X}].
            val batchA = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchAId, basisA, Revision(0),
                                    listOf(LocalBulkOpeningSliceInputV1(id(), allocA, skuX, wh, Quantity(each, 5, 0), money(5_000))),
                                    emptyList(), "synthetic.pr563.pc.a",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            val sourceIdsY = (0 until 17).map { id() }.sortedBy { it.value }
            val batchBSlices = lotsY.take(16).mapIndexed { index, lotId ->
                LocalBulkOpeningSliceInputV1(sourceIdsY[index], allocBY, skuY, wh, Quantity(each, 1, 0), money(1_000), lotId = lotId)
            } + listOf(
                LocalBulkOpeningSliceInputV1(sourceIdsY[16], allocBY, skuY, wh, Quantity(each, 1, 0), money(1_000), lotId = lotsY[16]),
                LocalBulkOpeningSliceInputV1(id(), allocBX, skuX, wh, Quantity(each, 4, 0), money(4_000)),
            )
            val batchB = assertIs<LocalBulkOpeningResultV1.Recorded>(
                LocalBulkOpeningCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalBulkOpeningCodec.command(
                                op(),
                                LocalBulkOpeningRequestV1.PlanBatch(
                                    batchBId, basisB, Revision(0),
                                    batchBSlices,
                                    emptyList(), "synthetic.pr563.pc.b",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(2, batchB.chunks.size)
            assertTrue(batchB.chunks[0].slices.all { it.skuId == skuY })
            assertEquals(lotsY.take(16), batchB.chunks[0].slices.map { it.lotId })
            assertEquals(setOf(skuX, skuY), batchB.chunks[1].slices.map { it.skuId }.toSet())
            assertEquals(lotsY[16], batchB.chunks[1].slices.single { it.skuId == skuY }.lotId)

            // Post B Chunk 0 (16 lots of Y) and checkpoint Chunk 0 -> B has posted Y and unposted Chunk 1 {X, Y}.
            val chunkB0 = batchB.chunks[0]
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunkB0.chunkReceiptId, batchB.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuY, null)),
                            chunkB0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            batchB.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchB.batchId, Revision(1), 0, chunkB0.chunkReceiptId),
                    ),
                ),
            )

            // Complete A={X}: establishes X's itemClaim and permanently supersedes B Chunk 1 under #564+.
            val chunkA0 = batchA.chunks.single()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            chunkA0.chunkReceiptId, batchA.basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuX, null)),
                            chunkA0.slices.map { s ->
                                LocalGoodsReceiptLine(
                                    id(), s.allocationId, s.sourceId, s.skuId, s.warehouseId,
                                    s.quantity, null, s.lotId, s.expiresAt, s.disposition, checkNotNull(s.ownedValue),
                                    s.serialId, s.serialCode,
                                )
                            },
                            batchA.reasonCode,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalBulkOpeningCodec.command(
                        op(),
                        LocalBulkOpeningRequestV1.RecordChunkCommitted(batchA.batchId, Revision(1), 0, chunkA0.chunkReceiptId),
                    ),
                ),
            )

            // Capture an inventory count on B's posted Y(lot0) with an unrelated countId.
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.captureCount(
                        op(),
                        LocalCountCaptureRequest(
                            countId,
                            LocalStockPositionRef(skuY, wh, lotsY[0], StockCustody.RELEASED),
                            Revision(1),
                            "synthetic.pr563.pc.capture",
                        ),
                    ),
                ),
            )

            // Record genuine PR #563 PostCount refusal (`otherHasUnposted && otherHasPosted` for Y on B).
            emulatePr563PostCountRefusal = true
            val legacyPostRefusal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalStockRelationalCommandsV2.postCount(
                        op(),
                        LocalCountPostRequest(countId, Revision(1), Quantity(each, 1, 0), "synthetic.pr563.pc.post.legacy"),
                    ),
                ),
            )
            emulatePr563PostCountRefusal = false
            assertFalse(legacyPostRefusal.committed)
            assertEquals("stock.opening_already_established", legacyPostRefusal.code)

            // === COLD UPGRADE onto 100% unmodified production handlers ===
            f.reopen()

            // Post-upgrade: posting the count succeeds cleanly under CURRENT (B Chunk 1 is superseded by A).
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.postCount(
                        op(),
                        LocalCountPostRequest(countId, Revision(1), Quantity(each, 1, 0), "synthetic.pr563.pc.post.live"),
                    ),
                ),
            )

            // Second cold reopen confirms both the retained PR #563 PostCount refusal and the live posted count!
            f.reopen()
            val costY = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuY))).payload).rows.single()
            assertEquals(Quantity(each, 16, 0), costY.quantity)
            assertEquals(money(16_000), costY.carryingValue)
        } finally {
            f.close()
        }
    }
}
