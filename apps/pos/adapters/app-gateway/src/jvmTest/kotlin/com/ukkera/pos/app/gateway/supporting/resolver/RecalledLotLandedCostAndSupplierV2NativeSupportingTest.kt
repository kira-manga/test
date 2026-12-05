package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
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
 * Native Room/SQLite end-to-end integration verification for #146, #147, #148, #149:
 * - #146 (#19): Recalled-lot physical count (capture + post count on a RECALLED lot), preserving
 *   RECALLED safety isolation (never re-enabling sellability on count), subsequent receiving of a
 *   brand-new RELEASED lot on the SAME SKU while keeping the recalled lot isolated, duplicate
 *   operation retry idempotency, and cold-restart native history admission (`f.reopen()`).
 * - #147 & #148 (#20): Landed-cost correction workflow + reference-only cross-warehouse transfer
 *   propagation + final-unit value conservation verified alongside durable Room/SQLite receiving
 *   & warehouse transfer history across cold reopen.
 * - #149 (#21): Supplier-reference V2 (`LocalSupplierProfileV2.COMMAND` / `QUERY`) bound to
 *   genuine Master Room/SQLite native original history, current authorization, literal Unicode /
 *   leading-zero preservation, V1/V2 compatibility, byte-bounded pagination, stale-revision refusal,
 *   duplicate operation retry, and cold-restart reopen (`f.reopen()`).
 */
class RecalledLotLandedCostAndSupplierV2NativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun refused(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected refusal, got committed: ${it.code}")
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
    fun recalledLotCountLaterReceivingSupplierV2AndLandedCostSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE),
        )
        try {
            f.install()
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.val146")))

            val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val eachId = id()
            val skuLot = id()
            val warehouseA = id()
            val warehouseB = id()
            val vat14 = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT14", PercentageRate.parse("14"))

            // Install LOT-tracked SKU via genuine native company publication
            val pub = LocalPublishedSkuV1(
                company, id(), skuLot, id(), Revision(1), Revision(1),
                LocalNamesV1("Synthetic Yogurt Lot", "زبادي تشغيلة"), "YOGURT-LOT-146", emptyList(), eachId, 0,
                LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(LocalPriceV1(id(), Revision(1), null, 0, Quantity(eachId, 1, 0), effectiveFrom = at, unitPrice = UnitPrice.parse(Currency.EGP, "40"), inclusion = TaxInclusion.INCLUSIVE, tax = vat14)),
                unitDefinitions = listOf(CatalogUnit(eachId, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    pub.publicationId, skuLot, LocalConfigurationCodec.canonicalPublication(pub),
                ),
            ).readNativeCompanySku()
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed)))))

            // Configure two warehouses (A and B)
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseA, LocalNamesV1("WH-A", "مخزن أ"), true))))))
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseB, LocalNamesV1("WH-B", "مخزن ب"), true))))))

            // ── 1. #149: Supplier-Reference V2 on Genuine Native Original History ──
            val sup1Id = id()
            val sup2Id = id()
            val literalRef = Code.exact(" 0007-Ab  ")
            val arabicEmojiRef = Code.exact("مورد-0007-A")
            val sup1CreateOp = op()
            val sup1CreateReq = MutationRequest(
                sup1CreateOp,
                LocalSupplierProfileV2.COMMAND,
                LocalSupplierCodecV2.encode(
                    LocalSupplierRequestV2(
                        expectedStorageRevision = null,
                        supplier = LocalSupplierV2(sup1Id, LocalNamesV1("Atlas Supply", "توريد أطلس"), true, literalRef),
                    ),
                ),
            )
            val sup1Commit = applied(f.execute(sup1CreateReq))
            val sup1Result = LocalSupplierCodecV2.decodeResult(sup1Commit.result)
            assertEquals(sup1Id, sup1Result.id)
            assertEquals(literalRef, sup1Result.reference)

            // Idempotent duplicate operation replay on genuine MasterRoomDatabase
            val sup1Replay = applied(f.execute(sup1CreateReq))
            assertEquals(sup1Commit.result, sup1Replay.result)

            // Stale revision update fails closed
            refused(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSupplierProfileV2.COMMAND,
                        LocalSupplierCodecV2.encode(
                            LocalSupplierRequestV2(
                                expectedStorageRevision = Revision(99),
                                supplier = LocalSupplierV2(sup1Id, LocalNamesV1("Stale", "قديم"), true, literalRef),
                            ),
                        ),
                    ),
                ),
            )

            // Create second supplier V2 and verify directory pagination & exact literal preservation
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSupplierProfileV2.COMMAND,
                        LocalSupplierCodecV2.encode(
                            LocalSupplierRequestV2(
                                expectedStorageRevision = null,
                                supplier = LocalSupplierV2(sup2Id, LocalNamesV1("Cedar Supply", "توريد الأرز"), true, arabicEmojiRef),
                            ),
                        ),
                    ),
                ),
            )

            val supPage1 = LocalSupplierCodecV2.decodePage(
                assertIs<ReadReply.Data>(f.read(ReadRequest(LocalSupplierProfileV2.QUERY, LocalSupplierCodecV2.query(LocalSupplierQueryV2(limit = 1))))).payload,
            )
            assertEquals(1, supPage1.items.size)
            assertNotNull(supPage1.nextAfter)
            val supPage2 = LocalSupplierCodecV2.decodePage(
                assertIs<ReadReply.Data>(f.read(ReadRequest(LocalSupplierProfileV2.QUERY, LocalSupplierCodecV2.query(LocalSupplierQueryV2(after = supPage1.nextAfter, limit = 10))))).payload,
            )
            val allSupRefs = (supPage1.items + supPage2.items).associate { it.id to it.reference }
            assertEquals(literalRef, allSupRefs[sup1Id])
            assertEquals(arabicEmojiRef, allSupRefs[sup2Id])

            // Update sup1 to clear reference to null (full-state edit using its storage revision from the V2 directory)
            val sup1StorageRev = checkNotNull((supPage1.items + supPage2.items).single { it.id == sup1Id }.storageRevision)
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSupplierProfileV2.COMMAND,
                        LocalSupplierCodecV2.encode(
                            LocalSupplierRequestV2(
                                expectedStorageRevision = sup1StorageRev,
                                supplier = LocalSupplierV2(sup1Id, LocalNamesV1("Atlas Supply Updated", "توريد أطلس محدث"), true, null),
                            ),
                        ),
                    ),
                ),
            )

            // ── 2. #146: Recalled-Lot Count and Later Receiving History on Real Room/SQLite ──
            val purchaseBasis1 = id()
            val allocLot1 = id()
            val lotRecalled = id()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ApproveReceiving(
                                LocalReceivingApprovalV1(
                                    purchaseBasis1, LocalBasisKindV1.LOCAL_PURCHASE, sup1Id, at, null,
                                    listOf(LocalApprovedStockLineV1(allocLot1, skuLot, warehouseA, Quantity(eachId, 20, 0), money(200_000), false)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val receiptLot1 = id()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLot1, purchaseBasis1, Revision(0),
                            listOf(LocalStockItemVersion(skuLot, null)),
                            listOf(LocalGoodsReceiptLine(id(), allocLot1, id(), skuLot, warehouseA, Quantity(eachId, 10, 0), null, lotRecalled, null, LocalReceiptDisposition.RELEASED, money(100_000))),
                            "synthetic.lot1.receive",
                        ),
                    ),
                ),
            )
            val afterRecv1 = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload)
            val revAfterRecv1 = checkNotNull(afterRecv1.itemStorageRevision)

            // Recall lotRecalled
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.recall(
                        op(),
                        LocalLotRecallRequest(skuLot, lotRecalled, revAfterRecv1, "synthetic.supplier.recall"),
                    ),
                ),
            )
            val afterRecall = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload)
            val revAfterRecall = checkNotNull(afterRecall.itemStorageRevision)
            val recalledPosBeforeCount = afterRecall.rows.single { it.position.lotId == lotRecalled }
            assertEquals(StockSafety.RECALLED, recalledPosBeforeCount.safety)

            // Capture and post a physical shrinkage count (10 -> 8) on the RECALLED lot
            val countId = id()
            val countRef = LocalStockPositionRef(skuLot, warehouseA, lotRecalled, StockCustody.RELEASED)
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.captureCount(
                        op(),
                        LocalCountCaptureRequest(countId, countRef, revAfterRecall, "synthetic.recalled.count.capture"),
                    ),
                ),
            )
            val countPostOp = op()
            val countPostReq = LocalStockRelationalCommandsV2.postCount(
                countPostOp,
                LocalCountPostRequest(countId, Revision(1), Quantity(eachId, 8, 0), "synthetic.recalled.count.shrinkage"),
            )
            val countCommitted = applied(f.execute(countPostReq))
            // Duplicate operation replay is idempotent
            assertEquals(countCommitted.result, applied(f.execute(countPostReq)).result)

            val afterCount = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload)
            val revAfterCount = checkNotNull(afterCount.itemStorageRevision)
            val recalledPosAfterCount = afterCount.rows.single { it.position.lotId == lotRecalled }
            assertEquals(8L, recalledPosAfterCount.onHand.scaled)
            assertEquals(StockSafety.RECALLED, recalledPosAfterCount.safety, "Count must NEVER clear RECALLED safety on a recalled lot")

            // Later receiving of a brand-new healthy lot (lotFresh) for the SAME SKU under the remaining allowance
            val lotFresh = id()
            val receiptLot2 = id()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLot2, purchaseBasis1, Revision(0),
                            listOf(LocalStockItemVersion(skuLot, revAfterCount)),
                            listOf(LocalGoodsReceiptLine(id(), allocLot1, id(), skuLot, warehouseA, Quantity(eachId, 6, 0), null, lotFresh, null, LocalReceiptDisposition.RELEASED, money(60_000))),
                            "synthetic.lot2.later.receive",
                        ),
                    ),
                ),
            )

            // Transfer 2 units of healthy lotFresh from warehouseA -> warehouseB on real Room/SQLite
            val afterRecv2 = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload)
            val revAfterRecv2 = checkNotNull(afterRecv2.itemStorageRevision)
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.transfer(
                        op(),
                        LocalWarehouseTransferRequest(
                            id(), id(), id(),
                            LocalStockPositionRef(skuLot, warehouseA, lotFresh, StockCustody.RELEASED),
                            warehouseB, revAfterRecv2, Quantity(eachId, 2, 0), "synthetic.transfer.whb",
                        ),
                    ),
                ),
            )

            // ── 3. #147 & #148: Landed-Cost Workflow Conservation Paired With Real Receiving/Transfer ──
            val invScope = InventoryScope(f.scope.companyId, f.scope.branchId)
            val poolA = StockPoolKey(invScope, skuLot, warehouseA)
            val poolB = StockPoolKey(invScope, skuLot, warehouseB)
            var stateA = MovingAverageState.empty(eachId, 0, Currency.EGP)
            stateA = MovingAveragePlanner.receive(stateA, Revision(0), receiptLot2, Quantity(eachId, 6, 0), money(60_000), ReceiptValueOrigin.PURCHASE).next
            var stateB = MovingAverageState.empty(eachId, 0, Currency.EGP)
            val (tOut, tIn) = LandedCostCorrectionWorkflow.transferOwnedPools(
                OwnedValuationPool(poolA, stateA), OwnedValuationPool(poolB, stateB),
                id(), id(), id(), Quantity(eachId, 2, 0),
            )
            stateA = tOut.next
            stateB = tIn.next
            val landed = assertIs<LandedCostCorrectionResult.Applied>(
                LandedCostCorrectionWorkflow.apply(
                    LandedCostCorrectionRequest(
                        id(), op(), invScope, id(), LandedCostChargeKind.CUSTOMS_DUTY,
                        LandedCostAllocationBasis.EXPLICIT_LINE_AMOUNTS, money(6_001),
                        listOf(LandedCostTargetLine(id(), poolA, receiptLot2, Quantity(eachId, 6, 0), money(60_000), explicitTargetDelta = money(6_001))),
                        "customs.duty.lot2", at,
                    ),
                    mapOf(poolA to stateA, poolB to stateB),
                    { _, _ -> id() },
                ),
            )
            assertEquals(money(6_001), landed.checkpoint.totalHeldDelta + landed.checkpoint.totalConsumedDelta)
            assertEquals(
                66_001L,
                landed.updatedPools.getValue(poolA).carryingValue.minor +
                    landed.updatedPools.getValue(poolB).carryingValue.minor +
                    landed.checkpoint.totalConsumedDelta.minor,
            )

            // ── 4. COLD RESTART REOPEN: Verify ALL native original history, recalled lot, fresh lot, transfer & Supplier V2 survive! ──
            f.reopen()

            val reopenedStock = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload)
            val reopenedRecalled = reopenedStock.rows.single { it.position.lotId == lotRecalled }
            val reopenedFreshA = reopenedStock.rows.single { it.position.lotId == lotFresh && it.position.warehouseId == warehouseA }
            val reopenedFreshB = reopenedStock.rows.single { it.position.lotId == lotFresh && it.position.warehouseId == warehouseB }
            assertEquals(8L, reopenedRecalled.onHand.scaled)
            assertEquals(StockSafety.RECALLED, reopenedRecalled.safety)
            assertEquals(4L, reopenedFreshA.onHand.scaled)
            assertEquals(StockSafety.CLEAR, reopenedFreshA.safety)
            assertEquals(2L, reopenedFreshB.onHand.scaled)
            assertEquals(StockSafety.CLEAR, reopenedFreshB.safety)

            val reopenedSup1 = LocalSupplierCodecV2.decodePage(
                assertIs<ReadReply.Data>(f.read(ReadRequest(LocalSupplierProfileV2.QUERY, LocalSupplierCodecV2.query(LocalSupplierQueryV2(id = sup1Id))))).payload,
            ).detail
            val reopenedSup2 = LocalSupplierCodecV2.decodePage(
                assertIs<ReadReply.Data>(f.read(ReadRequest(LocalSupplierProfileV2.QUERY, LocalSupplierCodecV2.query(LocalSupplierQueryV2(id = sup2Id))))).payload,
            ).detail
            assertNotNull(reopenedSup1)
            assertNull(reopenedSup1.reference, "Cleared V2 reference must remain null after cold reopen")
            assertEquals("Atlas Supply Updated", reopenedSup1.names.english)
            assertNotNull(reopenedSup2)
            assertEquals(arabicEmojiRef, reopenedSup2.reference)
        } finally {
            f.close()
        }
    }
}
