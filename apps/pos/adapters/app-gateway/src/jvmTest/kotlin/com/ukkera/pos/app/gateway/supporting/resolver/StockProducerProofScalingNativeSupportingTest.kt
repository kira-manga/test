package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.*

/**
 * Verifies single-transaction `StockReadProducerProof` replay reuse (`#622`, parent `#198`)
 * across many concurrent open reservations on the same SKU position:
 * - Opening stock + 24 open retail reservations on one position (`M = 24`)
 * - Genuine `stock.quantities` read, warehouse transfer while reservations are active,
 *   and cold Master reopen exact reconciliation.
 */
class StockProducerProofScalingNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, count: Long) = Quantity(unit, count, 0)
    private val effectiveFrom = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    @Test
    fun manyOpenReservationsOnSinglePositionReconcileAcrossReadsTransferAndColdReopen(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(station)
        try {
            f.install()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val each = id()
            val whMain = id()
            val whBack = id()
            val sku = id()
            val drawer = id()
            val cash = id()

            suspend fun publish(p: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(p)).value
                val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    f.publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
            }
            suspend fun config(body: LocalConfigurationRequestV1) =
                committed(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

            committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.622.init")))
            val actProfile = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.CLOTHING))
            val signedAct = publish(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.COMPANY_ACTIVITY_PROFILE_V1, actProfile.publicationId, actProfile.profileId,
                    LocalCompanyActivityPublicationCodecV1.canonicalPublication(actProfile),
                ),
            ).readNativeCompanyActivityProfile()
            committed(f.execute(LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedAct)))))

            val skuDef = LocalPublishedSkuV1(
                company, id(), sku, id(), Revision(1), Revision(1),
                LocalNamesV1("Synthetic Scale SKU", "صنف مقياس"), "SCALE-SKU-1", listOf("622900000001"), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50.00"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signedSku = publish(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, skuDef.publicationId, skuDef.skuId,
                    LocalConfigurationCodec.canonicalPublication(skuDef),
                ),
            ).readNativeCompanySku()
            config(LocalConfigurationRequestV1.InstallCompanySku(signedSku))
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whMain, LocalNamesV1("Main WH", "مخزن رئيسي"), true)))
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whBack, LocalNamesV1("Back WH", "مخزن خلفي"), true)))
            config(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, whMain, true)))

            val basis = id()
            val alloc = id()
            config(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                        listOf(LocalApprovedStockLineV1(alloc, sku, whMain, qty(each, 100), money(100_000), false)),
                    ),
                ),
            )
            committed(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                            listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, whMain, qty(each, 100), null, null, null, LocalReceiptDisposition.RELEASED, money(100_000))),
                            "synthetic.622.opening",
                        ),
                    ),
                ),
            )

            committed(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawer, "Scale Drawer", Currency.EGP))))
            committed(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(f.actor))))
            committed(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.Open(
                            cash, drawer, Revision(0), Revision(0),
                            BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom),
                        ),
                    ),
                ),
            )

            val catalogRevision = checkNotNull(
                LocalConfigurationCodec.decodePage(
                    assertIs<ReadReply.Data>(f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU))))).payload,
                ).catalogRevision,
            )

            val openReservations = 24
            val orderIds = mutableListOf<DomainId>()
            for (i in 0 until openReservations) {
                val orderId = id()
                val sel = LocalOrderSelectionV1(
                    LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision,
                    listOf(LocalOrderLineV1(id(), id(), sku, qty(each, 1))),
                )
                committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(orderId, sel))))
                committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, Revision(0), id(), id()))))
                orderIds += orderId
            }

            // Read stock quantities across all 24 competing open reservations on the single SKU position.
            val qBeforeTransfer = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload,
            )
            val mainBefore = qBeforeTransfer.rows.single { it.position.warehouseId == whMain }
            assertEquals(100L, mainBefore.onHand.scaled)
            assertEquals(openReservations.toLong(), mainBefore.reserved.scaled)
            assertEquals(100L - openReservations.toLong(), mainBefore.available.scaled)

            // Transfer 5 units while all 24 reservations remain active on whMain.
            committed(
                f.execute(
                    LocalStockRelationalCommandsV2.transfer(
                        op(),
                        LocalWarehouseTransferRequest(
                            id(), id(), id(),
                            LocalStockPositionRef(sku, whMain, null, StockCustody.RELEASED),
                            whBack, checkNotNull(qBeforeTransfer.itemStorageRevision), qty(each, 5), "synthetic.622.transfer",
                        ),
                    ),
                ),
            )

            suspend fun assertExactQuantities() {
                val q = LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload,
                )
                val main = q.rows.single { it.position.warehouseId == whMain }
                val back = q.rows.single { it.position.warehouseId == whBack }
                assertEquals(95L, main.onHand.scaled)
                assertEquals(openReservations.toLong(), main.reserved.scaled)
                assertEquals(95L - openReservations.toLong(), main.available.scaled)
                assertEquals(5L, back.onHand.scaled)
                assertEquals(0L, back.reserved.scaled)
                assertEquals(5L, back.available.scaled)
            }

            assertExactQuantities()

            // Cold reopen must preserve exact stock & open-order reconciliation.
            f.reopen()
            assertExactQuantities()
            for (orderId in orderIds.take(5)) {
                val view = LocalOrderReadCodecV2.decode(
                    assertIs<ReadReply.Data>(f.read(LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId)))).payload,
                )
                assertEquals(orderId, view.orders.single().order.orderId)
            }
        } finally {
            f.close()
        }
    }

    @Test
    fun multiLineApproveReceivingRepeatedSkuAndWarehouseSurvivesColdReopen(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(station)
        try {
            f.install()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val each = id()
            val whMain = id()
            val skuA = id()
            val skuB = id()

            suspend fun publish(p: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(p)).value
                val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    f.publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
            }
            suspend fun config(body: LocalConfigurationRequestV1) =
                committed(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

            committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.636.init")))
            val actProfile = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.CLOTHING))
            val signedAct = publish(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.COMPANY_ACTIVITY_PROFILE_V1, actProfile.publicationId, actProfile.profileId,
                    LocalCompanyActivityPublicationCodecV1.canonicalPublication(actProfile),
                ),
            ).readNativeCompanyActivityProfile()
            committed(f.execute(LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedAct)))))

            suspend fun installSku(skuId: DomainId, code: String, barcode: String, rev: Long) {
                val skuDef = LocalPublishedSkuV1(
                    company, id(), skuId, id(), Revision(1), Revision(rev),
                    LocalNamesV1("Synthetic $code", "صنف $code"), code, listOf(barcode), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "40.00"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
                val signed = publish(
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, skuDef.publicationId, skuDef.skuId,
                        LocalConfigurationCodec.canonicalPublication(skuDef),
                    ),
                ).readNativeCompanySku()
                config(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installSku(skuA, "MEMO-SKU-A", "636900000001", 1L)
            installSku(skuB, "MEMO-SKU-B", "636900000002", 2L)
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whMain, LocalNamesV1("Main WH", "مخزن رئيسي"), true)))

            // Multi-line ApproveReceiving repeating both SKU and warehouse across 4 lines.
            val basis = id()
            val allocA1 = id()
            val allocA2 = id()
            val allocB1 = id()
            val allocB2 = id()
            config(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                        listOf(
                            LocalApprovedStockLineV1(allocA1, skuA, whMain, qty(each, 10), money(10_000), false),
                            LocalApprovedStockLineV1(allocA2, skuA, whMain, qty(each, 15), money(15_000), false),
                            LocalApprovedStockLineV1(allocB1, skuB, whMain, qty(each, 20), money(20_000), false),
                            LocalApprovedStockLineV1(allocB2, skuB, whMain, qty(each, 25), money(25_000), false),
                        ),
                    ),
                ),
            )
            committed(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0),
                            listOf(LocalStockItemVersion(skuA, null), LocalStockItemVersion(skuB, null)),
                            listOf(
                                LocalGoodsReceiptLine(id(), allocA1, id(), skuA, whMain, qty(each, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(10_000)),
                                LocalGoodsReceiptLine(id(), allocA2, id(), skuA, whMain, qty(each, 15), null, null, null, LocalReceiptDisposition.RELEASED, money(15_000)),
                                LocalGoodsReceiptLine(id(), allocB1, id(), skuB, whMain, qty(each, 20), null, null, null, LocalReceiptDisposition.RELEASED, money(20_000)),
                                LocalGoodsReceiptLine(id(), allocB2, id(), skuB, whMain, qty(each, 25), null, null, null, LocalReceiptDisposition.RELEASED, money(25_000)),
                            ),
                            "synthetic.636.opening",
                        ),
                    ),
                ),
            )

            // Cold reopen exercises LocalConfigurationHistoryProducer.ApproveReceiving with per-command SKU/warehouse memo.
            f.reopen()
            val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuA))).payload).rows.single()
            val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuB))).payload).rows.single()
            assertEquals(25L, qA.onHand.scaled)
            assertEquals(45L, qB.onHand.scaled)
        } finally {
            f.close()
        }
    }
}
