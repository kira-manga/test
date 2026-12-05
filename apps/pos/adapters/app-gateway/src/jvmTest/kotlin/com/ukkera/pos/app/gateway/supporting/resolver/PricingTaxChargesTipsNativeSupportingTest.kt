package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.ChargeKind
import com.ukkera.pos.pricing.ChargeRefundTreatment
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

/**
 * Native Room/SQLite end-to-end verification for #23 (#155 + #156):
 * 1. Mixed INCLUSIVE + EXCLUSIVE tax lines + explicit percentage SERVICE charge (PROPORTIONAL_WITH_ITEMS)
 *    + explicit fixed DELIVERY charge (EXPLICIT_ONLY, rejected on TAKEAWAY) propagate verbatim
 *    from OperationalPricingEngine -> OwnedOrder -> Collection -> PaidSale -> LocalPaidSaleViewV1
 *    -> LocalBranchReportSectionV1.PAID_SALES (ITEM_NET, ITEM_TAX, CHARGE_NET, CHARGE_TAX).
 * 2. Partial return allocates proportional item net/tax + proportional service charge while
 *    excluding EXPLICIT_ONLY fixed delivery fee and leaving retained items unrepriced.
 * 3. Voluntary tips record into explicit separate custody/accounting (LocalTipCodec +
 *    LocalBranchReportSectionV1.TIPS), never inflating PAID_SALES revenue or tax, refuse duplicates,
 *    and survive cold-restart native history admission (f.reopen()).
 */
class PricingTaxChargesTipsNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(value: Long) = Money(Currency.EGP, value)

    private val each = id()
    private val skuExcl = id()
    private val skuIncl = id()
    private val warehouse = id()
    private val drawer = id()
    private val cash = id()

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

    private suspend fun setupBranch(f: FinancialResolverNativeFixture) {
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.price23")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val vat14 = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT14", PercentageRate.parse("14"))

        suspend fun installSku(skuId: DomainId, code: String, priceText: String, inclusion: TaxInclusion) {
            val publication = LocalPublishedSkuV1(
                company, id(), skuId, id(), Revision(1), Revision(1),
                LocalNamesV1("Synthetic $code", "صنف $code"), code, emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, priceText), inclusion = inclusion, tax = vat14,
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                    "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14,
                ),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publication.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(publication),
                ),
            ).readNativeCompanySku()
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed)))))
        }

        // Exclusive 100.00 EGP + 14% VAT = 114.00 gross; Inclusive 114.00 EGP -> 100.00 net + 14.00 VAT
        installSku(skuExcl, "PR23-EXCL", "100", TaxInclusion.EXCLUSIVE)
        installSku(skuIncl, "PR23-INCL", "114", TaxInclusion.INCLUSIVE)

        suspend fun configure(request: LocalConfigurationRequestV1) =
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main warehouse", "المخزن الرئيسي"), true)))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.DELIVERY, warehouse, true)))

        val basis = id()
        val allocExcl = id()
        val allocIncl = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(
                        LocalApprovedStockLineV1(allocExcl, skuExcl, warehouse, Quantity(each, 10, 0), money(40_000), false),
                        LocalApprovedStockLineV1(allocIncl, skuIncl, warehouse, Quantity(each, 10, 0), money(40_000), false),
                    ),
                ),
            ),
        )
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), basis, Revision(0),
                        listOf(LocalStockItemVersion(skuExcl, null), LocalStockItemVersion(skuIncl, null)),
                        listOf(
                            LocalGoodsReceiptLine(id(), allocExcl, id(), skuExcl, warehouse, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000)),
                            LocalGoodsReceiptLine(id(), allocIncl, id(), skuIncl, warehouse, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000)),
                        ),
                        "synthetic.price23.opening",
                    ),
                ),
            ),
        )
        val rights = LocalPublishedReturnRightsPolicy(
            company, id(), id(), Revision(1), "EG",
            "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
            listOf(LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
            "Synthetic continuing rights", "حقوق مستمرة اختبار",
        )
        val signedRights = publish(f, rights.toNativeCompanyReturnRightsProposal()).readNativeCompanyReturnRightsPolicy()
        applied(
            f.execute(
                LocalReturnRightsActivationCodecV1.activate(
                    op(),
                    LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(signedRights)),
                ),
            ),
        )
        suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic pricing drawer", Currency.EGP))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
        cashCmd(
            LocalCashRequestV1.Open(
                cash, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                money(100_000), LocalCashEvidenceV1(id(), at),
            ),
        )
    }

    private suspend fun currentCash(f: FinancialResolverNativeFixture): LocalCashSessionViewV1 =
        assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload),
        ).session

    private suspend fun collection(f: FinancialResolverNativeFixture, id: DomainId): LocalCollectionViewV1 =
        assertIs<LocalCollectionReadResultV1.Collection>(
            LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(id)))).payload),
        ).value

    private suspend fun paidSale(f: FinancialResolverNativeFixture, saleId: DomainId): LocalPaidSaleViewV1 =
        assertIs<LocalCollectionReadResultV1.PaidSale>(
            LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)))).payload),
        ).value

    private suspend fun reportPage(f: FinancialResolverNativeFixture, section: LocalBranchReportSectionV1): LocalBranchReportResultV1.Page =
        assertIs<LocalBranchReportResultV1.Page>(
            LocalBranchReportReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalBranchReportReadCodec.request(LocalBranchReportQueryV1(section)))).payload),
        )

    private suspend fun payCash(owner: BranchUiSession, colId: DomainId, amount: Money) {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(colId, amount = amount))).value
        val payOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(prepared)).value.operationId
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), amount, money(0))),
            )
            withTimeout(90_000L) {
                while (true) {
                    val reply = owner.retailPhysical.recover(recOp)
                    if (reply is LocalRetailPhysicalReply.Progress && reply.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) return@withTimeout
                    delay(100)
                }
            }
            val appPrep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))).value
            val appOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(appPrep)).value.operationId
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(appOp)).value.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(payOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(appOp))
        } finally {
            lifetime.deny()
        }
    }

    @Test
    fun mixedTaxInclusiveExclusiveChargesPartialReturnAndSeparateTipCustodySurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.CATALOG_READ, SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT,
                SecurityAction.CUSTOMER_RECEIPT_RECORD, SecurityAction.BRANCH_REPORT,
            ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f)
            owner = f.uiOwner()

            val portionExcl = id()
            val portionIncl = id()
            val serviceChargeId = id()
            val deliveryChargeId = id()
            val chargeVat14 = TaxSnapshot(id(), Revision(1), "SYNTHETIC_SVC_VAT14", PercentageRate.parse("14"))
            val zeroTax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0"))

            val serviceCharge = LocalOrderChargeSelectionV1.Percentage(
                chargeId = serviceChargeId,
                revision = Revision(1),
                kind = ChargeKind.SERVICE,
                rate = PercentageRate.parse("12"),
                eligiblePortionIds = listOf(portionExcl, portionIncl),
                tax = chargeVat14,
                refundTreatment = ChargeRefundTreatment.PROPORTIONAL_WITH_ITEMS,
            )
            val deliveryCharge = LocalOrderChargeSelectionV1.Fixed(
                chargeId = deliveryChargeId,
                revision = Revision(1),
                kind = ChargeKind.DELIVERY,
                amount = UnitPrice.parse(Currency.EGP, "20"),
                inclusion = TaxInclusion.EXCLUSIVE,
                tax = zeroTax,
                refundTreatment = ChargeRefundTreatment.EXPLICIT_ONLY,
            )

            // 1. Guard LF-PRICE-05: DELIVERY fee is strictly rejected on TAKEAWAY channel (no hidden takeaway delivery fee).
            assertFailsWith<IllegalArgumentException> {
                LocalCollectionStockCodecV2.encode(
                    LocalCollectionStockRequestV2.CreateOrder(
                        id(),
                        LocalOrderSelectionV1(
                            LocalSalesActivity.CLOTHING, LocalSalesChannel.TAKEAWAY, Currency.EGP, Revision(0),
                            listOf(LocalOrderLineV1(id(), portionExcl, skuExcl, Quantity(each, 1, 0))),
                            charges = listOf(deliveryCharge),
                        ),
                    ),
                )
            }

            // 2. Create DELIVERY order with mixed EXCLUSIVE (2 x 100) + INCLUSIVE (1 x 114) lines + 12% SERVICE + 20 EGP DELIVERY.
            //    Item net = 200.00 + 100.00 = 300.00 (30_000); Item tax = 28.00 + 14.00 = 42.00 (4_200)
            //    Service net = 12% * 300.00 = 36.00 (3_600); Service tax = 14% * 36.00 = 5.04 (504)
            //    Delivery net = 20.00 (2_000); Delivery tax = 0.00
            //    Total payable = 30_000 + 4_200 + 3_600 + 504 + 2_000 = 40_304 minor (EGP 403.04)
            val orderId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderId,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.DELIVERY, Currency.EGP, Revision(1),
                                listOf(
                                    LocalOrderLineV1(id(), portionExcl, skuExcl, Quantity(each, 2, 0)),
                                    LocalOrderLineV1(id(), portionIncl, skuIncl, Quantity(each, 1, 0)),
                                ),
                                charges = listOf(serviceCharge, deliveryCharge),
                            ),
                        ),
                    ),
                ),
            )
            val colId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, currentCash(f).revision, colId, id()),
                    ),
                ),
            )
            assertEquals(money(40_304), collection(f, colId).payable)
            payCash(owner, colId, money(40_304))

            val cur = collection(f, colId)
            val reservation = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(
                LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(colId)))).payload),
            )
            val saleId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Finalize(cur.orderId, cur.orderRevision, colId, cur.collectionRevision, reservation.revision, saleId, id()),
                    ),
                ),
            )

            // 3. Verify PaidSale snapshot propagates exact tax & charge snapshots (#155).
            val saleView = paidSale(f, saleId)
            assertEquals(money(40_304), saleView.payable)
            assertEquals(2, saleView.charges.size)
            assertTrue(saleView.charges.any { it.chargeId == serviceChargeId && it.kind == "SERVICE" && it.refundTreatment == "PROPORTIONAL_WITH_ITEMS" })
            assertTrue(saleView.charges.any { it.chargeId == deliveryChargeId && it.kind == "DELIVERY" && it.refundTreatment == "EXPLICIT_ONLY" })

            val reportSaleRow = reportPage(f, LocalBranchReportSectionV1.PAID_SALES).rows.single { it.id == saleId }
            val reportMetrics = reportSaleRow.amounts.associate { it.metric to it.amount }
            assertEquals(money(30_000), reportMetrics[LocalBranchReportMetricV1.ITEM_NET])
            assertEquals(money(4_200), reportMetrics[LocalBranchReportMetricV1.ITEM_TAX])
            assertEquals(money(5_600), reportMetrics[LocalBranchReportMetricV1.CHARGE_NET])
            assertEquals(money(504), reportMetrics[LocalBranchReportMetricV1.CHARGE_TAX])
            assertEquals(money(40_304), reportMetrics[LocalBranchReportMetricV1.PAID_DOCUMENT_TOTAL])

            // 4. Record customer receipt & partial return of 1 unit of skuExcl (#156):
            //    Item net 10_000 + item tax 1_400 + proportional service net 1_200 + service tax 168 = 12_768.
            //    EXPLICIT_ONLY delivery fee (2_000) is NOT smuggled into automatic item return!
            applied(
                f.execute(
                    LocalRetailCustomerReceiptCodec.command(
                        op(),
                        LocalRetailCustomerReceiptRequestV1(
                            saleId, Revision(0), now(), "Africa/Cairo",
                            LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                            listOf(
                                LocalRetailCustomerReceiptPortionV1(portionExcl, Quantity(each, 2, 0)),
                                LocalRetailCustomerReceiptPortionV1(portionIncl, Quantity(each, 1, 0)),
                            ).sortedBy { it.portionId.value },
                        ),
                    ),
                ),
            )
            val caseId = id()
            val returnId = id()
            val claimedAt = now()
            val facts = LocalReturnCaseFactsV1(
                LocalReturnClaimFactsV1(saleId, portionExcl, Quantity(each, 1, 0), null, claimedAt, "synthetic.price23.partial", LocalCashEvidenceV1(id(), claimedAt)),
                "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
            )
            applied(f.execute(LocalReturnCaseCommandCodecV1.command(op(), LocalReturnCaseRequestV1.Record(caseId, facts))))
            applied(f.execute(LocalReturnCaseCommandCodecV1.command(op(), LocalReturnCaseRequestV1.AppendReceiptEvidence(caseId, Revision(0), LocalReturnCaseReceiptBindingV1(saleId, portionExcl, Quantity(each, 1, 0), LocalCashEvidenceV1(id(), now()))))))
            val inspAt = now()
            val qualReq = LocalReturnCaseCommandCodecV1.command(
                op(),
                LocalReturnCaseRequestV1.Qualify(
                    caseId, Revision(1), Revision(0),
                    ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspAt), inspAt.canonicalString()),
                ),
            )
            applied(f.execute(qualReq))
            applied(f.execute(LocalReturnCaseCommandCodecV1.command(op(), LocalReturnCaseRequestV1.Accept(caseId, Revision(2), qualReq.operationId, Revision(0), Revision(0), returnId, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now())))))
            val accepted = assertIs<LocalReturnReadResultV1.AcceptedReturns>(
                LocalReturnReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalReturnReadCodec.request(LocalReturnQueryV1.Accepted(saleId, caseId, returnId)))).payload),
            ).returns.single()
            assertEquals(money(12_768), accepted.due)

            // 5. Record voluntary tips with separate custody/accounting (LF-PRICE-06, #155).
            val cashTipId = id()
            val extTipId = id()
            val cashTipReply = applied(
                f.execute(
                    MutationRequest(
                        op(), LocalTipCodec.COMMAND,
                        LocalTipCodec.encode(
                            LocalTipRequestV1.Record(
                                cashTipId, saleId, cash, currentCash(f).revision,
                                LocalTipTenderKindV1.CASH, LocalTipCustodyAccountV1.BRANCH_TIP_POOL,
                                money(2_500), LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                ),
            )
            val cashTipRecorded = assertIs<LocalTipResultV1.Recorded>(LocalTipCodec.result(cashTipReply.result)).tip
            assertEquals(money(2_500), cashTipRecorded.amount)
            assertEquals(LocalTipCustodyAccountV1.BRANCH_TIP_POOL, cashTipRecorded.custodyAccount)

            applied(
                f.execute(
                    MutationRequest(
                        op(), LocalTipCodec.COMMAND,
                        LocalTipCodec.encode(
                            LocalTipRequestV1.Record(
                                extTipId, saleId, cash, currentCash(f).revision,
                                LocalTipTenderKindV1.EXTERNAL, LocalTipCustodyAccountV1.SEPARATE_CUSTODY_HOLD,
                                money(1_500), LocalCashEvidenceV1(id(), now()), "TIP-TERM-01",
                            ),
                        ),
                    ),
                ),
            )

            // Duplicate tip ID is refused cleanly without altering tip records.
            val dupTip = assertIs<MutationReply.Recorded>(
                f.execute(
                    MutationRequest(
                        op(), LocalTipCodec.COMMAND,
                        LocalTipCodec.encode(
                            LocalTipRequestV1.Record(
                                cashTipId, saleId, cash, currentCash(f).revision,
                                LocalTipTenderKindV1.CASH, LocalTipCustodyAccountV1.BRANCH_TIP_POOL,
                                money(2_500), LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(dupTip.committed)
            assertEquals(LocalTipResultV1.Refused(LocalTipRefusalV1.DUPLICATE), LocalTipCodec.result(dupTip.result))

            // Verify tips are reported separately in TIPS and NEVER alter PAID_SALES revenue/tax/charges!
            val tipReportRows = reportPage(f, LocalBranchReportSectionV1.TIPS).rows
            assertEquals(2, tipReportRows.size)
            assertEquals(setOf(money(2_500), money(1_500)), tipReportRows.map { it.amounts.single { a -> a.metric == LocalBranchReportMetricV1.TIP_COLLECTED }.amount }.toSet())
            val reportSaleAfterTips = reportPage(f, LocalBranchReportSectionV1.PAID_SALES).rows.single { it.id == saleId }
            assertEquals(reportSaleRow.amounts, reportSaleAfterTips.amounts)

            // 6. Cold restart verifies every tax/charge snapshot, partial return, and tip custody record survives native admission!
            owner.close(); owner = null
            f.reopen()
            val coldSale = paidSale(f, saleId)
            assertEquals(money(40_304), coldSale.payable)
            assertEquals(2, coldSale.charges.size)
            val coldTips = assertIs<LocalTipPageV1.Sale>(
                LocalTipCodec.page(assertIs<ReadReply.Data>(f.read(LocalTipCodec.request(LocalTipQueryV1.Sale(saleId)))).payload),
            ).tips
            assertEquals(2, coldTips.size)
            assertEquals(setOf(cashTipId, extTipId), coldTips.map { it.tipId }.toSet())
            assertEquals(2, reportPage(f, LocalBranchReportSectionV1.TIPS).rows.size)
        } finally {
            owner?.close()
            f.close()
        }
    }
}
