package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Native Room/SQLite integration verification for #22 (PUR-11, PUR-12, LF-PUR-07):
 * 1. PUR-11 moving-average valuation example: receive 10@20 + 10@30 (pool 20/500), sell 10@25
 *    (pool 10/250), dispatch remaining 10 -> removes carrying value 250 (pool 0/0, never negative),
 *    claim 300 -> agreed credit 300 records explicit +50 purchase-cost variance without moving stock
 *    or rewriting earlier sale's 250 cost.
 * 2. PUR-11 unavailability & rejected supplier-owned custody: reserved stock cannot be returned
 *    (`INSUFFICIENT_AVAILABLE_STOCK`); returning `REJECTED_HELD` supplier-owned goods debits only
 *    the supplier-owned position with 0 carrying value and zero impact on company-owned valuation pool.
 * 3. PUR-12 replacement after dispatch: FREE replacement (0 cost, RELEASED) and CHARGED replacement
 *    (>0 cost, QUARANTINE) each post ONE inspected stock receipt; over-quantity/extra replacements
 *    are durably refused (`REPLACEMENT_NOT_ALLOWED`).
 * 4. Customer `SUPPLIER_RETURN` disposition linkage: accepted customer return case with
 *    `LocalReturnDispositionV1.SUPPLIER_RETURN` dispatches through purchasing gateway without
 *    double-debiting warehouse stock, and duplicate dispatch is refused (`RETURN_CASE_QUANTITY_EXHAUSTED`).
 * 5. Separate `INVENTORY_COST_READ` enforcement across fresh execute, co-hosted lookup, LAN RPC,
 *    and quantity-only vs cost-included reads, plus cold restart history verification.
 */
class SupplierReturnClaimAndReplacementNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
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

    private suspend fun currentCash(f: FinancialResolverNativeFixture, cash: DomainId): LocalCashSessionViewV1 =
        assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload),
        ).session

    private suspend fun collection(f: FinancialResolverNativeFixture, colId: DomainId): LocalCollectionViewV1 =
        assertIs<LocalCollectionReadResultV1.Collection>(
            LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(colId)))).payload),
        ).value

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
    fun pur11AndPur12SupplierReturnValuationRejectedCustodyCustomerDispositionReplacementAndColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.PURCHASING_APPROVE,
                SecurityAction.CATALOG_READ,
                SecurityAction.RETURN_CLAIM,
                SecurityAction.RETURN_ACCEPT,
                SecurityAction.CUSTOMER_RECEIPT_RECORD,
            ),
            // supervisor.two has purchasing/quantity/adjust grants, but NO INVENTORY_COST_READ!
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
            val skuA = id()
            val skuB = id()
            val prodA = id()
            val prodB = id()
            val warehouse = id()
            val supplierId = id()
            val drawer = id()
            val cash = id()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22")))

            suspend fun installSku(skuId: DomainId, productId: DomainId, code: String, priceText: String) {
                val pub = LocalPublishedSkuV1(
                    company, id(), skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Synthetic $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, priceText), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", "Synthetic 14 day return promise", "وعد إرجاع اختبار",
                        changeOfMindReceiptWindowDays = 14, defectiveReceiptWindowDays = 30, defectiveResolutionDays = 7,
                    ),
                )
                val signed = publish(
                    f,
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        pub.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(pub),
                    ),
                ).readNativeCompanySku()
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed)))))
            }

            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            installSku(skuA, prodA, "PUR22-A", "100")
            installSku(skuB, prodB, "PUR22-B", "80")
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main store", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Synthetic Supply Co", "شركة توريد اختبار"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))

            // Activate return rights policy for customer SUPPLIER_RETURN disposition test
            val rights = LocalPublishedReturnRightsPolicy(
                company, id(), id(), Revision(1), "EG",
                "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
                listOf(
                    LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14),
                    LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.DEFECTIVE_OR_DAMAGED, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 30, coveredResolutionDays = 7),
                ),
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

            // Open cash drawer for real retail sale of 10 units of skuA
            suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
            cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Main drawer", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
            cashCmd(
                LocalCashRequestV1.Open(
                    cash, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                    money(100_000), LocalCashEvidenceV1(id(), at),
                ),
            )

            // === PART 1: PUR-11 Blueprint 4.8 exact moving-average example on skuA ===
            // Receive 10 units @ 20 EGP (20_000 minor) + 10 units @ 30 EGP (30_000 minor) -> pool 20 / 50_000
            val basisA1 = id(); val allocA1 = id(); val receiptA1 = id(); val receiptLineA1 = id()
            val basisA2 = id(); val allocA2 = id(); val receiptA2 = id(); val receiptLineA2 = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA1, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocA1, skuA, warehouse, Quantity(each, 10, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptA1, basisA1, Revision(0),
                            listOf(LocalStockItemVersion(skuA, null)),
                            listOf(LocalGoodsReceiptLine(receiptLineA1, allocA1, id(), skuA, warehouse, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(20_000))),
                            "synthetic.pur11.r1",
                        ),
                    ),
                ),
            )
            val revA1 = checkNotNull(LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuA))).payload).itemStorageRevision)
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisA2, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocA2, skuA, warehouse, Quantity(each, 10, 0), money(30_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptA2, basisA2, Revision(0),
                            listOf(LocalStockItemVersion(skuA, revA1)),
                            listOf(LocalGoodsReceiptLine(receiptLineA2, allocA2, id(), skuA, warehouse, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(30_000))),
                            "synthetic.pur11.r2",
                        ),
                    ),
                ),
            )
            val costsAfterReceipts = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuA))).payload)
            assertEquals(Quantity(each, 20, 0), costsAfterReceipts.rows.single().quantity)
            assertEquals(money(50_000), costsAfterReceipts.rows.single().carryingValue)

            // Sell 10 units of skuA at moving-average cost 25 EGP (25_000 minor) -> pool 10 / 25_000
            val orderA = id(); val portionA = id(); val collectionA = id(); val saleA = id(); val issueA = id()
            val srIdA = id()
            val srIdB = id()
            val srCustId = id()
            val caseId = id()
            val acceptedReturnId = id()
            val basisB = id(); val allocB = id(); val receiptB = id(); val lineBRel = id(); val lineBRej = id()
            val dispatchOpA = op()
            val claimAgreeOpA = op()
            val supRef = LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId, Revision(0))
            val skuARef = LocalRecordReference(LocalRecordKind.SKU, skuA, Revision(1))
            val whRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, warehouse, Revision(0))

            var ownerSession: BranchUiSession? = f.uiOwner()
            try {
                val owner = checkNotNull(ownerSession)
                applied(
                    f.execute(
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.CreateOrder(
                                orderA,
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                                    listOf(LocalOrderLineV1(id(), portionA, skuA, Quantity(each, 10, 0))),
                                ),
                            ),
                        ),
                    ),
                )
                applied(
                    f.execute(
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Begin(orderA, Revision(0), cash, currentCash(f, cash).revision, collectionA, id()),
                        ),
                    ),
                )
                payCash(owner, collectionA, collection(f, collectionA).payable)
                val curA = collection(f, collectionA)
                val resA = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(
                    LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(collectionA)))).payload),
                )
                applied(
                    f.execute(
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Finalize(curA.orderId, curA.orderRevision, collectionA, curA.collectionRevision, resA.revision, saleA, issueA),
                        ),
                    ),
                )
                val costsAfterSale = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuA))).payload)
                assertEquals(Quantity(each, 10, 0), costsAfterSale.rows.single().quantity)
                assertEquals(money(25_000), costsAfterSale.rows.single().carryingValue)

                // Dispatch remaining 10 units of skuA linked to receiptA2 (30 EGP/unit) through purchasing gateway!
                val srQueryCosts = LocalWorkflowQuery(
                    LocalWorkflow.PURCHASING,
                    purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.SUPPLIER_RETURNS, includeCosts = true),
                )
                val initialPage = assertIs<LocalReadResult.Available>(owner.workflows.read(srQueryCosts)).page
                assertEquals(listOf(LocalAction.SUPPLIER_RETURN_DISPATCH), initialPage.forms.map { it.action })

                val dispatchIntentA = LocalCommandIntent(
                    operationId = dispatchOpA,
                    action = LocalAction.SUPPLIER_RETURN_DISPATCH,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.SUPPLIER_RETURN_ID, LocalScalarValue.Identifier(srIdA)),
                        LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Reference(supRef)),
                        LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(receiptA2)),
                        LocalScalarInput(LocalField.RECEIPT_LINE_ID, LocalScalarValue.Identifier(receiptLineA2)),
                        LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuARef)),
                        LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(whRef)),
                        LocalScalarInput(LocalField.SUPPLIER_RETURN_CUSTODY_BASIS, LocalScalarValue.Choice(LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED.name)),
                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("10")),
                        LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("300.00")),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Defective batch returned to supplier")),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(dispatchIntentA))
                val recDispA = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(dispatchOpA))
                assertEquals(LocalRecordedDecision.APPLIED, recDispA.decision, recDispA.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(dispatchOpA))

                // Independent stock cost read proves carrying value 250 removed -> 0 qty / 0 value (NEVER negative -50)!
                val costsAfterReturnA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuA))).payload)
                assertEquals(Quantity(each, 0, 0), costsAfterReturnA.rows.single().quantity)
                assertEquals(money(0), costsAfterReturnA.rows.single().carryingValue)

                // Record agreed credit of 300.00 EGP -> explicit purchase-cost variance = +50.00 EGP, zero stock move!
                val detailA = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            reference = LocalRecordReference(LocalRecordKind.SUPPLIER_RETURN, srIdA),
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.SUPPLIER_RETURNS, includeCosts = true),
                        ),
                    ),
                ).page
                val headerA = detailA.records.single { it.reference.kind == LocalRecordKind.SUPPLIER_RETURN }
                assertEquals("250.00 EGP", headerA.values.first { it.label.english == "Dispatched carrying value" }.value.english)
                assertEquals("300.00 EGP", headerA.values.first { it.label.english == "Supplier claim amount" }.value.english)
                assertTrue(detailA.forms.any { it.action == LocalAction.SUPPLIER_RETURN_CLAIM_AGREE })

                val agreeIntentA = LocalCommandIntent(
                    operationId = claimAgreeOpA,
                    action = LocalAction.SUPPLIER_RETURN_CLAIM_AGREE,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.SUPPLIER_RETURN, srIdA),
                    values = listOf(
                        LocalScalarInput(LocalField.SUPPLIER_RETURN_ID, LocalScalarValue.Identifier(srIdA)),
                        LocalScalarInput(LocalField.EXPECTED_STORAGE_REVISION, LocalScalarValue.Integer(1L)),
                        LocalScalarInput(LocalField.CLAIM_OUTCOME, LocalScalarValue.Choice(LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT.name)),
                        LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("300.00")),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Supplier credit note agreed at original 30 EGP/unit")),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(agreeIntentA))
                val recAgreeA = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(claimAgreeOpA))
                assertEquals(LocalRecordedDecision.APPLIED, recAgreeA.decision, recAgreeA.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(claimAgreeOpA))

                val agreedDetailA = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            reference = LocalRecordReference(LocalRecordKind.SUPPLIER_RETURN, srIdA),
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.SUPPLIER_RETURNS, includeCosts = true),
                        ),
                    ),
                ).page
                val agreedHeaderA = agreedDetailA.records.single { it.reference.kind == LocalRecordKind.SUPPLIER_RETURN }
                assertEquals("300.00 EGP", agreedHeaderA.values.first { it.label.english == "Agreed supplier credit / refund" }.value.english)
                assertEquals("50.00 EGP", agreedHeaderA.values.first { it.label.english == "Explicit purchase-cost variance" }.value.english)
                // Stock still 0 / 0 after claim agreement (financial claim only!)
                val costsAfterAgreeA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuA))).payload)
                assertEquals(Quantity(each, 0, 0), costsAfterAgreeA.rows.single().quantity)
                assertEquals(money(0), costsAfterAgreeA.rows.single().carryingValue)

                // === PART 2: PUR-11 Reserved unavailability + Rejected Supplier-Owned Custody + PUR-12 Replacements on skuB ===
                verifyPart2ReservedRejectedAndReplacements(
                    f, owner, each, skuB, supplierId, warehouse, cash, at, whRef,
                    basisB, allocB, receiptB, lineBRel, lineBRej, srIdB,
                )

                // === PART 3: Customer SUPPLIER_RETURN disposition -> linked supplier dispatch ===
                verifyPart3CustomerSupplierReturnLinkage(
                    f, owner, each, skuA, supplierId, warehouse, saleA, portionA,
                    receiptA1, receiptLineA1, supRef, skuARef, whRef,
                    caseId, acceptedReturnId, srCustId,
                )
            } finally {
                ownerSession?.close()
                ownerSession = null
            }

            // === PART 4 & 5: Cost authority, LAN RPC, and Cold Restart ===
            verifyPart4And5CostAuthorityRpcAndColdReopen(
                f, each, skuA, skuB, supplierId, warehouse,
                receiptA2, receiptLineA2, receiptB, lineBRel,
                srIdA, srIdB, srCustId, caseId, dispatchOpA,
            )
        } finally {
            f.close()
        }
    }

    private suspend fun verifyPart2ReservedRejectedAndReplacements(
        f: FinancialResolverNativeFixture,
        owner: BranchUiSession,
        each: DomainId,
        skuB: DomainId,
        supplierId: DomainId,
        warehouse: DomainId,
        cash: DomainId,
        at: UtcInstant,
        whRef: LocalRecordReference,
        basisB: DomainId,
        allocB: DomainId,
        receiptB: DomainId,
        lineBRel: DomainId,
        lineBRej: DomainId,
        srIdB: DomainId,
    ) {
        applied(
            f.execute(
                MutationRequest(
                    op(),
                    LocalConfigurationProfile.COMMAND,
                    LocalConfigurationCodec.encode(
                        LocalConfigurationRequestV1.ApproveReceiving(
                            LocalReceivingApprovalV1(
                                basisB, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                                listOf(LocalApprovedStockLineV1(allocB, skuB, warehouse, Quantity(each, 10, 0), money(20_000), false)),
                            ),
                        ),
                    ),
                ),
            ),
        )
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.receive(
                    op(),
                    LocalGoodsReceiptRequest(
                        receiptB, basisB, Revision(0),
                        listOf(LocalStockItemVersion(skuB, null)),
                        listOf(
                            LocalGoodsReceiptLine(lineBRel, allocB, id(), skuB, warehouse, Quantity(each, 6, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(12_000)),
                            LocalGoodsReceiptLine(lineBRej, allocB, id(), skuB, warehouse, Quantity(each, 4, 0), null, null, null, LocalReceiptDisposition.REJECTED_HELD, null),
                        ),
                        "synthetic.pur11.sku.b",
                    ),
                ),
            ),
        )
        val orderB = id()
        applied(
            f.execute(
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.CreateOrder(
                        orderB,
                        LocalOrderSelectionV1(
                            LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                            listOf(LocalOrderLineV1(id(), id(), skuB, Quantity(each, 2, 0))),
                        ),
                    ),
                ),
            ),
        )
        applied(
            f.execute(
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.Begin(orderB, Revision(0), cash, currentCash(f, cash).revision, id(), id()),
                ),
            ),
        )
        val refusedReserved = assertIs<MutationReply.Recorded>(
            f.execute(
                LocalSupplierReturnCodec.command(
                    op(),
                    LocalSupplierReturnRequestV1.Dispatch(
                        id(), supplierId, receiptB, lineBRel, skuB, warehouse,
                        LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                        Quantity(each, 5, 0), money(10_000), reason = "Over-reserved attempt",
                    ),
                ),
            ),
        )
        assertFalse(refusedReserved.committed)
        assertEquals(
            LocalSupplierReturnRefusalV1.INSUFFICIENT_AVAILABLE_STOCK,
            assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(refusedReserved.result)).reason,
        )

        val srIdRej = id()
        val rejRes = assertIs<LocalSupplierReturnResultV1.Recorded>(
            LocalSupplierReturnCodec.decodeResult(
                applied(
                    f.execute(
                        LocalSupplierReturnCodec.command(
                            op(),
                            LocalSupplierReturnRequestV1.Dispatch(
                                srIdRej, supplierId, receiptB, lineBRej, skuB, warehouse,
                                LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED,
                                Quantity(each, 4, 0), money(0), reason = "Returning supplier-owned rejected custody",
                            ),
                        ),
                    ),
                ).result,
            ),
        ).supplierReturn
        assertEquals(money(0), rejRes.dispatchedCarryingValue)
        val qtyBAfterRej = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuB))).payload)
        assertEquals(0L, qtyBAfterRej.rows.filter { it.position.custody == StockCustody.REJECTED_HELD }.sumOf { it.onHand.scaled })
        val costBAfterRej = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuB))).payload)
        assertEquals(Quantity(each, 6, 0), costBAfterRej.rows.single().quantity)
        assertEquals(money(12_000), costBAfterRej.rows.single().carryingValue)

        val dispBRes = assertIs<LocalSupplierReturnResultV1.Recorded>(
            LocalSupplierReturnCodec.decodeResult(
                applied(
                    f.execute(
                        LocalSupplierReturnCodec.command(
                            op(),
                            LocalSupplierReturnRequestV1.Dispatch(
                                srIdB, supplierId, receiptB, lineBRel, skuB, warehouse,
                                LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                                Quantity(each, 4, 0), money(8_000), reason = "Defective units for replacement",
                            ),
                        ),
                    ),
                ).result,
            ),
        ).supplierReturn
        assertEquals(money(8_000), dispBRes.dispatchedCarryingValue)
        val costBAfterDisp = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuB))).payload)
        assertEquals(Quantity(each, 2, 0), costBAfterDisp.rows.single().quantity)
        assertEquals(money(4_000), costBAfterDisp.rows.single().carryingValue)

        val replOp1 = op(); val replRecId1 = id()
        val replIntent1 = LocalCommandIntent(
            operationId = replOp1,
            action = LocalAction.SUPPLIER_RETURN_REPLACEMENT,
            formVersion = 1,
            reference = LocalRecordReference(LocalRecordKind.SUPPLIER_RETURN, srIdB),
            values = listOf(
                LocalScalarInput(LocalField.SUPPLIER_RETURN_ID, LocalScalarValue.Identifier(srIdB)),
                LocalScalarInput(LocalField.EXPECTED_STORAGE_REVISION, LocalScalarValue.Integer(1L)),
                LocalScalarInput(LocalField.REPLACEMENT_RECEIPT_ID, LocalScalarValue.Identifier(replRecId1)),
                LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(whRef)),
                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("2")),
                LocalScalarInput(LocalField.REPLACEMENT_TERMS, LocalScalarValue.Choice(LocalSupplierReplacementTermsV1.FREE_REPLACEMENT.name)),
                LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("0.00")),
                LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice(LocalSupplierReplacementDispositionV1.RELEASED.name)),
                LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Free inspected replacement batch 1")),
            ),
        )
        assertIs<LocalStageResult.Staged>(owner.workflows.stage(replIntent1))
        assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(replOp1)).decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(replOp1))

        val replOp2 = op(); val replRecId2 = id()
        val replIntent2 = LocalCommandIntent(
            operationId = replOp2,
            action = LocalAction.SUPPLIER_RETURN_REPLACEMENT,
            formVersion = 1,
            reference = LocalRecordReference(LocalRecordKind.SUPPLIER_RETURN, srIdB),
            values = listOf(
                LocalScalarInput(LocalField.SUPPLIER_RETURN_ID, LocalScalarValue.Identifier(srIdB)),
                LocalScalarInput(LocalField.EXPECTED_STORAGE_REVISION, LocalScalarValue.Integer(2L)),
                LocalScalarInput(LocalField.REPLACEMENT_RECEIPT_ID, LocalScalarValue.Identifier(replRecId2)),
                LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(whRef)),
                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("2")),
                LocalScalarInput(LocalField.REPLACEMENT_TERMS, LocalScalarValue.Choice(LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT.name)),
                LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("40.00")),
                LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice(LocalSupplierReplacementDispositionV1.QUARANTINE.name)),
                LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Charged inspected replacement batch 2")),
            ),
        )
        assertIs<LocalStageResult.Staged>(owner.workflows.stage(replIntent2))
        assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(replOp2)).decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(replOp2))

        val costBAfterRepl = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuB))).payload)
        assertEquals(Quantity(each, 6, 0), costBAfterRepl.rows.single().quantity)
        assertEquals(money(8_000), costBAfterRepl.rows.single().carryingValue)

        val extraRepl = assertIs<MutationReply.Recorded>(
            f.execute(
                LocalSupplierReturnCodec.command(
                    op(),
                    LocalSupplierReturnRequestV1.ReceiveReplacement(
                        srIdB, Revision(3), id(), warehouse, Quantity(each, 1, 0),
                        LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                        LocalSupplierReplacementDispositionV1.RELEASED, note = "Duplicate replacement attempt",
                    ),
                ),
            ),
        )
        assertFalse(extraRepl.committed)
        assertEquals(
            LocalSupplierReturnRefusalV1.REPLACEMENT_NOT_ALLOWED,
            assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(extraRepl.result)).reason,
        )
    }

    private suspend fun verifyPart3CustomerSupplierReturnLinkage(
        f: FinancialResolverNativeFixture,
        owner: BranchUiSession,
        each: DomainId,
        skuA: DomainId,
        supplierId: DomainId,
        warehouse: DomainId,
        saleA: DomainId,
        portionA: DomainId,
        receiptA1: DomainId,
        receiptLineA1: DomainId,
        supRef: LocalRecordReference,
        skuARef: LocalRecordReference,
        whRef: LocalRecordReference,
        caseId: DomainId,
        acceptedReturnId: DomainId,
        srCustId: DomainId,
    ) {
        applied(
            f.execute(
                LocalRetailCustomerReceiptCodec.command(
                    op(),
                    LocalRetailCustomerReceiptRequestV1(
                        saleA, Revision(0), now(), "Africa/Cairo",
                        LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                        listOf(LocalRetailCustomerReceiptPortionV1(portionA, Quantity(each, 10, 0))),
                    ),
                ),
            ),
        )
        val claimedAt = now()
        val facts = LocalReturnCaseFactsV1(
            LocalReturnClaimFactsV1(saleA, portionA, Quantity(each, 1, 0), null, claimedAt, "Return for supplier dispatch", LocalCashEvidenceV1(id(), claimedAt)),
            "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
        )
        suspend fun caseWrite(req: LocalReturnCaseRequestV1): MutationRequest {
            val m = LocalReturnCaseCommandCodecV1.command(op(), req)
            applied(f.execute(m))
            return m
        }
        caseWrite(LocalReturnCaseRequestV1.Record(caseId, facts))
        caseWrite(LocalReturnCaseRequestV1.AppendReceiptEvidence(caseId, Revision(0), LocalReturnCaseReceiptBindingV1(saleA, portionA, Quantity(each, 1, 0), LocalCashEvidenceV1(id(), now()))))
        val inspAt = now()
        val qual = caseWrite(
            LocalReturnCaseRequestV1.Qualify(
                caseId, Revision(1), Revision(0),
                ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspAt), inspAt.canonicalString()),
            ),
        )
        caseWrite(LocalReturnCaseRequestV1.Accept(caseId, Revision(2), qual.operationId, Revision(0), Revision(0), acceptedReturnId, LocalReturnDispositionV1.SUPPLIER_RETURN, LocalCashEvidenceV1(id(), now())))

        val srCustOp = op()
        val custDispIntent = LocalCommandIntent(
            operationId = srCustOp,
            action = LocalAction.SUPPLIER_RETURN_DISPATCH,
            formVersion = 1,
            reference = null,
            values = listOf(
                LocalScalarInput(LocalField.SUPPLIER_RETURN_ID, LocalScalarValue.Identifier(srCustId)),
                LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Reference(supRef)),
                LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(receiptA1)),
                LocalScalarInput(LocalField.RECEIPT_LINE_ID, LocalScalarValue.Identifier(receiptLineA1)),
                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuARef)),
                LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(whRef)),
                LocalScalarInput(LocalField.SUPPLIER_RETURN_CUSTODY_BASIS, LocalScalarValue.Choice(LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION.name)),
                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("20.00")),
                LocalScalarInput(LocalField.CASE_ID, LocalScalarValue.Identifier(caseId)),
                LocalScalarInput(LocalField.RETURN_ID, LocalScalarValue.Identifier(acceptedReturnId)),
                LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Dispatching customer SUPPLIER_RETURN disposition")),
            ),
        )
        assertIs<LocalStageResult.Staged>(owner.workflows.stage(custDispIntent))
        assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(srCustOp)).decision)
        assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(srCustOp))

        val dupCustDisp = assertIs<MutationReply.Recorded>(
            f.execute(
                LocalSupplierReturnCodec.command(
                    op(),
                    LocalSupplierReturnRequestV1.Dispatch(
                        id(), supplierId, receiptA1, receiptLineA1, skuA, warehouse,
                        LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION,
                        Quantity(each, 1, 0), money(20_000),
                        sourceReturnCaseId = caseId, sourceAcceptedReturnId = acceptedReturnId,
                        reason = "Duplicate dispatch of same customer disposition",
                    ),
                ),
            ),
        )
        assertFalse(dupCustDisp.committed)
        assertEquals(
            LocalSupplierReturnRefusalV1.RETURN_CASE_QUANTITY_EXHAUSTED,
            assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(dupCustDisp.result)).reason,
        )
    }

    private suspend fun verifyPart4And5CostAuthorityRpcAndColdReopen(
        f: FinancialResolverNativeFixture,
        each: DomainId,
        skuA: DomainId,
        skuB: DomainId,
        supplierId: DomainId,
        warehouse: DomainId,
        receiptA2: DomainId,
        receiptLineA2: DomainId,
        receiptB: DomainId,
        lineBRel: DomainId,
        srIdA: DomainId,
        srIdB: DomainId,
        srCustId: DomainId,
        caseId: DomainId,
        dispatchOpA: OperationId,
    ) {
        val noCostCreds = f.supervisorCredentials()
        val qtyOnlyReply = assertIs<ReadReply.Data>(
            f.readAs(noCostCreds, LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srIdA, includeCosts = false))),
        )
        val qtyOnlyItem = LocalSupplierReturnCodec.decodePage(qtyOnlyReply.payload).items.single()
        assertNull(qtyOnlyItem.dispatchedCarryingValue)
        assertNull(qtyOnlyItem.claimedAmount)
        assertNull(qtyOnlyItem.agreedCreditAmount)
        assertNull(qtyOnlyItem.purchaseCostVarianceMinor)
        assertNull(qtyOnlyItem.originalReceiptTotalValue)

        assertEquals(
            ReadFailure.AUTHORIZATION_DENIED,
            assertIs<ReadReply.Unavailable>(
                f.readAs(noCostCreds, LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srIdA, includeCosts = true))),
            ).reason,
        )
        assertEquals(
            DeferredReason.AUTHORIZATION_DENIED,
            assertIs<MutationReply.Deferred>(
                f.executeAs(
                    noCostCreds,
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            id(), supplierId, receiptB, lineBRel, skuB, warehouse,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(2_000), reason = "No cost permission",
                        ),
                    ),
                ),
            ).reason,
        )
        val rpcRead = LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srIdA, includeCosts = true))
        val canonicalDispatchA = LocalSupplierReturnCodec.normalize(
            LocalSupplierReturnCodec.command(
                dispatchOpA,
                LocalSupplierReturnRequestV1.Dispatch(
                    srIdA, supplierId, receiptA2, receiptLineA2, skuA, warehouse,
                    LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                    Quantity(each, 10, 0), money(30_000), reason = "Defective batch returned to supplier",
                ),
            ).payload,
        )
        val dispatchAIdentity = OperationIdentity(
            f.scope.branchId,
            dispatchOpA,
            f.actor,
            1,
            semanticDigest(f.scope, f.actor, LocalSupplierReturnCodec.COMMAND, canonicalDispatchA).value,
        )
        assertEquals(
            LocalMasterRpcAccessResult.ALLOWED,
            f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(rpcRead, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)),
        )
        assertEquals(
            LocalMasterRpcAccessResult.DENIED,
            f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(rpcRead, LocalMasterRpcWorkflowProfile.WAREHOUSES)),
        )
        assertEquals(
            LocalMasterRpcAccessResult.DENIED,
            f.authorizeRpcBusinessAs(noCostCreds, LocalMasterRpcBusinessAccess.Read(rpcRead, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)),
        )
        assertEquals(
            LocalMasterRpcAccessResult.ALLOWED,
            f.authorizeRpcBusinessAs(
                f.credentials,
                LocalMasterRpcBusinessAccess.Lookup(dispatchAIdentity, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
            ),
        )
        assertEquals(
            LocalMasterRpcAccessResult.DENIED,
            f.authorizeRpcBusinessAs(
                f.credentials,
                LocalMasterRpcBusinessAccess.Lookup(dispatchAIdentity, LocalMasterRpcWorkflowProfile.WAREHOUSES),
            ),
        )

        f.reopen()
        val coldPage = LocalSupplierReturnCodec.decodePage(
            assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(includeCosts = true)))).payload,
        )
        assertEquals(4, coldPage.items.size)
        val coldA = coldPage.items.single { it.supplierReturnId == srIdA }
        assertEquals(LocalSupplierReturnStatusV1.CLAIM_AGREED, coldA.status)
        assertEquals(money(25_000), coldA.dispatchedCarryingValue)
        assertEquals(money(30_000), coldA.agreedCreditAmount)
        assertEquals(5_000L, coldA.purchaseCostVarianceMinor)
        val coldB = coldPage.items.single { it.supplierReturnId == srIdB }
        assertEquals(LocalSupplierReturnStatusV1.REPLACED, coldB.status)
        assertEquals(2, coldB.replacements.size)
        val coldCust = coldPage.items.single { it.supplierReturnId == srCustId }
        assertEquals(LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION, coldCust.custodyBasis)
        assertEquals(caseId, coldCust.sourceReturnCaseId)
    }

    @Test
    fun lfPur07StockIdentityEnforcesLotBindingCrossWarehouseSerialUniquenessAndSupplierReceiptProofAcrossReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.PURCHASING_APPROVE,
                SecurityAction.CATALOG_READ,
            ),
        )
        try {
            f.install()
            val each = id()
            val wh1 = id()
            val wh2 = id()
            val supplierId = id()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.id")))

            suspend fun installTrackedSku(skuId: DomainId, productId: DomainId, code: String, tracking: LocalTrackingV1) {
                val pub = LocalPublishedSkuV1(
                    company, id(), skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Synthetic $code", "صنف $code"), code, emptyList(), each, 0,
                    tracking, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
                val signed = publish(
                    f,
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        pub.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(pub),
                    ),
                ).readNativeCompanySku()
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signed)))))
            }

            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            val skuLot = id(); val skuSer = id(); val skuOpen = id()
            installTrackedSku(skuLot, id(), "PUR22-LOT", LocalTrackingV1.LOT)
            installTrackedSku(skuSer, id(), "PUR22-SER", LocalTrackingV1.SERIAL)
            installTrackedSku(skuOpen, id(), "PUR22-OPEN", LocalTrackingV1.QUANTITY)
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH One", "مخزن 1"), true)))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh2, LocalNamesV1("WH Two", "مخزن 2"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Identity Supplier", "مورد الهوية"), true)))

            // === Case 1: Lot binding — depleted Lot A in wh1 cannot debit available Lot B in wh1 ===
            val lotA = id(); val lotB = id()
            val basisLotA = id(); val allocLotA = id(); val receiptLotA = id(); val lineLotA = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisLotA, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocLotA, skuLot, wh1, Quantity(each, 5, 0), money(10_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLotA, basisLotA, Revision(0), listOf(LocalStockItemVersion(skuLot, null)),
                            listOf(LocalGoodsReceiptLine(lineLotA, allocLotA, id(), skuLot, wh1, Quantity(each, 5, 0), null, lotA, null, LocalReceiptDisposition.RELEASED, money(10_000))),
                            "synthetic.lot.a",
                        ),
                    ),
                ),
            )
            // Transfer all 5 units of Lot A from wh1 to wh2 so Lot A is depleted (0) in wh1 while receiptLotA progress is still 0.
            val lotPosA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload)
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.transfer(
                        op(),
                        LocalWarehouseTransferRequest(
                            id(), id(), id(),
                            lotPosA.rows.single { it.position.lotId == lotA && it.position.warehouseId == wh1 }.position,
                            wh2,
                            checkNotNull(lotPosA.itemStorageRevision),
                            Quantity(each, 5, 0),
                            "synthetic.deplete.lota",
                        ),
                    ),
                ),
            )
            val revLotAfterSale = checkNotNull(LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).itemStorageRevision)
            val basisLotB = id(); val allocLotB = id(); val receiptLotB = id(); val lineLotB = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisLotB, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocLotB, skuLot, wh1, Quantity(each, 5, 0), money(10_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLotB, basisLotB, Revision(0), listOf(LocalStockItemVersion(skuLot, revLotAfterSale)),
                            listOf(LocalGoodsReceiptLine(lineLotB, allocLotB, id(), skuLot, wh1, Quantity(each, 5, 0), null, lotB, null, LocalReceiptDisposition.RELEASED, money(10_000))),
                            "synthetic.lot.b",
                        ),
                    ),
                ),
            )
            // Omitting lotId against Lot A's receipt MUST be refused as RECEIPT_LINE_MISMATCH (never steal Lot B).
            val omitLotReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            id(), supplierId, receiptLotA, lineLotA, skuLot, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 2, 0), money(4_000), lotId = null, reason = "Omitted lot ID",
                        ),
                    ),
                ),
            )
            assertFalse(omitLotReply.committed)
            assertEquals(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH, assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(omitLotReply.result)).reason)

            // Naming depleted Lot A MUST be refused as INSUFFICIENT_AVAILABLE_STOCK (never steal Lot B).
            val depletedLotReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            id(), supplierId, receiptLotA, lineLotA, skuLot, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 2, 0), money(4_000), lotId = lotA, reason = "Depleted lot A",
                        ),
                    ),
                ),
            )
            assertFalse(depletedLotReply.committed)
            assertEquals(LocalSupplierReturnRefusalV1.INSUFFICIENT_AVAILABLE_STOCK, assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(depletedLotReply.result)).reason)

            // Lot B remains completely untouched (5 units), and valid dispatch against Lot B succeeds with stored lotId = lotB.
            val lotQtyBeforeB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            assertEquals(5L, lotQtyBeforeB.single { it.position.lotId == lotB }.onHand.scaled)
            val srLotB = id()
            val dispatchLotB = applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srLotB, supplierId, receiptLotB, lineLotB, skuLot, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 2, 0), money(4_000), lotId = lotB, reason = "Valid return of lot B",
                        ),
                    ),
                ),
            )
            val recordedLotB = assertIs<LocalSupplierReturnResultV1.Recorded>(LocalSupplierReturnCodec.decodeResult(dispatchLotB.result)).supplierReturn
            assertEquals(lotB, recordedLotB.lotId)
            val lotQtyAfterB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            assertEquals(3L, lotQtyAfterB.single { it.position.lotId == lotB }.onHand.scaled)

            // === Case 2: Cross-warehouse serial uniqueness on replacement intake ===
            val ser1 = id(); val ser2 = id(); val ser3 = id()
            val basisSer = id(); val allocSer = id(); val receiptSer = id(); val lineSer1 = id(); val lineSer2 = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisSer, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocSer, skuSer, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptSer, basisSer, Revision(0), listOf(LocalStockItemVersion(skuSer, null)),
                            listOf(
                                LocalGoodsReceiptLine(lineSer1, allocSer, id(), skuSer, wh1, Quantity(each, 1, 0), null, null, null, LocalReceiptDisposition.QUARANTINE, money(10_000), ser1, "SN-PUR22-001"),
                                LocalGoodsReceiptLine(lineSer2, allocSer, id(), skuSer, wh1, Quantity(each, 1, 0), null, null, null, LocalReceiptDisposition.QUARANTINE, money(10_000), ser2, "SN-PUR22-002"),
                            ),
                            "synthetic.ser.recv",
                        ),
                    ),
                ),
            )
            val srSer = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srSer, supplierId, receiptSer, lineSer2, skuSer, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE,
                            Quantity(each, 1, 0), money(10_000), serialId = ser2, reason = "Return defective serial 2",
                        ),
                    ),
                ),
            )
            // Attempt to credit already-held ser1 into DIFFERENT warehouse wh2 QUARANTINE -> MUST BE REFUSED.
            val dupSerialIdReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSer, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = ser1, serialCode = "SN-PUR22-DUP", note = "Duplicate serial ID at wh2",
                        ),
                    ),
                ),
            )
            assertFalse(dupSerialIdReply.committed)
            assertEquals(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL, assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(dupSerialIdReply.result)).reason)

            // Attempt to reuse already-claimed serial code "SN-PUR22-001" with a fresh serialId -> MUST BE REFUSED.
            val dupSerialCodeReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSer, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = id(), serialCode = "SN-PUR22-001", note = "Duplicate serial code at wh2",
                        ),
                    ),
                ),
            )
            assertFalse(dupSerialCodeReply.committed)
            assertEquals(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL, assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(dupSerialCodeReply.result)).reason)

            // Verify wh1 still holds ser1 (qty 1, value 10_000) and wh2 has zero positions/valuation.
            val serPosBefore = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload).rows
            assertEquals(1L, serPosBefore.single { it.position.warehouseId == wh1 && it.position.serialId == ser1 }.onHand.scaled)
            assertTrue(serPosBefore.none { it.position.warehouseId == wh2 })
            val serCostBefore = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuSer))).payload).rows
            assertEquals(1L, serCostBefore.single { it.warehouseId == wh1 }.quantity.scaled)
            assertEquals(10_000L, serCostBefore.single { it.warehouseId == wh1 }.carryingValue.minor)
            assertTrue(serCostBefore.none { it.warehouseId == wh2 })

            // Valid fresh replacement serial ser3 into wh2 QUARANTINE succeeds and writes genuine SERIAL_ORIGIN + claims.
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSer, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = ser3, serialCode = "SN-PUR22-003", note = "Valid replacement serial 3",
                        ),
                    ),
                ),
            )
            val serPosAfter = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload).rows
            assertEquals(1L, serPosAfter.single { it.position.warehouseId == wh1 && it.position.serialId == ser1 }.onHand.scaled)
            assertEquals(1L, serPosAfter.single { it.position.warehouseId == wh2 && it.position.serialId == ser3 }.onHand.scaled)

            // === Case 3: Supplierless opening-stock receipt MUST NOT back a supplier claim ===
            val basisOpen = id(); val allocOpen = id(); val receiptOpen = id(); val lineOpen = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisOpen, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocOpen, skuOpen, wh1, Quantity(each, 10, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptOpen, basisOpen, Revision(0), listOf(LocalStockItemVersion(skuOpen, null)),
                            listOf(LocalGoodsReceiptLine(lineOpen, allocOpen, id(), skuOpen, wh1, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(20_000))),
                            "synthetic.open.nosup",
                        ),
                    ),
                ),
            )
            val supplierlessReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            id(), supplierId, receiptOpen, lineOpen, skuOpen, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 2, 0), money(4_000), reason = "Attempt return against supplierless opening receipt",
                        ),
                    ),
                ),
            )
            assertFalse(supplierlessReply.committed)
            assertEquals(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH, assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(supplierlessReply.result)).reason)
            val openCostAfter = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuOpen))).payload).rows.single()
            assertEquals(10L, openCostAfter.quantity.scaled)
            assertEquals(20_000L, openCostAfter.carryingValue.minor)

            // === Cold reopen: all committed and rejected stock-identity outcomes replay cleanly ===
            f.reopen()
            val coldLotPos = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            assertEquals(3L, coldLotPos.single { it.position.lotId == lotB }.onHand.scaled)
            val coldSerPos = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload).rows
            assertEquals(1L, coldSerPos.single { it.position.warehouseId == wh1 && it.position.serialId == ser1 }.onHand.scaled)
            assertEquals(1L, coldSerPos.single { it.position.warehouseId == wh2 && it.position.serialId == ser3 }.onHand.scaled)
            val coldSerCosts = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuSer))).payload).rows
            assertEquals(10_000L, coldSerCosts.single { it.warehouseId == wh1 }.carryingValue.minor)
            assertEquals(0L, coldSerCosts.single { it.warehouseId == wh2 }.carryingValue.minor)
            val coldOpenCost = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuOpen))).payload).rows.single()
            assertEquals(10L, coldOpenCost.quantity.scaled)
            assertEquals(20_000L, coldOpenCost.carryingValue.minor)
        } finally {
            f.close()
        }
    }

    /**
     * Test-only pre-#539 (`f9459415e`) supplier-return writer used exclusively to seed an actual
     * previous-format SQLite database before upgrading via `f.reopen()` onto unmodified production handlers.
     */
    private class LegacyPre539SupplierReturnWriter(
        private val configuration: LocalConfigurationRepository,
        private val stock: LocalStockRepository,
    ) : MasterStreamingCommandHandler {
        override val key: CommandKey = LocalSupplierReturnCodec.COMMAND
        override val writableKinds: Set<String> =
            StockRelationalKindsV2.all - StockRelationalKindsV2.ACTIVATION + setOf(
                LocalSupplierReturnCodec.KIND,
                LocalSupplierReturnCodec.RECEIPT_PROGRESS_KIND,
                LocalSupplierReturnCodec.CASE_PROGRESS_KIND,
            )
        override val claimNamespaces: Set<String> =
            LocalStockStoreProfile.inventoryClaimNamespaces + setOf(LocalSupplierReturnCodec.CLAIM_NAMESPACE)

        override fun normalize(input: StoredBytes): StoredBytes = LocalSupplierReturnCodec.normalize(input)

        override suspend fun prepare(
            normalized: StoredBytes,
            view: CommandReadView,
            context: CommandContext,
        ): PreparedStreamingMutation {
            val request = LocalSupplierReturnCodec.decode(normalized)
            val req = supplierReturnRequirement(context.scope, request, context.operationId, context.semanticDigest)
            val costReq = supplierReturnCostRequirement(context.scope, req)
            val resources = legacyPre539SupplierReturnResources(request, context.originalActorId)
            return object : PreparedStreamingMutation() {
                override val requirement: AuthorizationRequirement = req
                override val additionalRequirements: List<AuthorizationRequirement> = listOf(costReq)
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(
                    RecoveryResourceKind.STOCK,
                    RecoveryResourceKind.PURCHASE_CUSTODY,
                    RecoveryResourceKind.SUPPLIER_SETTLEMENT,
                    RecoveryResourceKind.AUTHORIZATION,
                )
                override val allowsActionApproval: Boolean = false
                override fun supportsRecordedRejection(rejection: StreamedMutationDecision.Reject): Boolean =
                    rejection.code == LocalSupplierReturnCodec.REFUSED_CODE

                override suspend fun propose(
                    authorization: AuthorizedAction,
                    recordedAt: UtcInstant,
                    sink: StreamedCommandSink,
                ): StreamedMutationDecision = executeProductionBatchPlan(
                    repository = stock,
                    view = view,
                    context = context,
                    normalized = normalized,
                    sink = sink,
                    now = recordedAt,
                    plan = { access ->
                        planSupplierReturn(
                            configuration,
                            access,
                            request,
                            legacyPre539 = true,
                            useLegacyResources = true,
                            enforceReplacementSkuRules = false,
                        )
                    },
                    legacyPre539ReplacementMode = true,
                )
            }
        }
    }

    /**
     * Upgrade regression for #22 Finding 1:
     * Seeds an actual pre-#539 SQLite store (recording only `Positions(skuId, warehouseId)`, no
     * `SkuPositions(skuId)` range, no `SERIAL_ORIGIN` write, no arrival negative frames, and
     * `serialId != null && serialCode == null` on a serialized quarantine replacement), reopens on
     * unmodified production handlers, verifies both pre-#539 replacements decode and replay cleanly,
     * and proves new post-upgrade live intake stays strictly enforced.
     */
    @Test
    fun pre539UpgradedStoreVerifiesNonSerializedAndSerializedQuarantineReplacementsWhileKeepingLiveIntakeStrict() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalSupplierReturnCodec.COMMAND) {
                            LegacyPre539SupplierReturnWriter(registry.configuration, registry.stock)
                        } else handler
                    }
                },
            )
            val each = id()
            val skuPlain = id()
            val skuSer = id()
            val supplierId = id()
            val wh1 = id()
            val wh2 = id()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.pre539")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            suspend fun installTrackedSku(
                skuId: DomainId,
                productId: DomainId,
                code: String,
                tracking: LocalTrackingV1,
                withReturnPromise: Boolean = true,
            ) {
                val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Pre539 $code", "صنف $code"), code, emptyList(), each, 0,
                    tracking, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = if (!withReturnPromise) null else LocalRetailReturnPromiseV1(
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

            installTrackedSku(skuPlain, id(), "PRE539-PLAIN", LocalTrackingV1.QUANTITY)
            installTrackedSku(skuSer, id(), "PRE539-SER", LocalTrackingV1.SERIAL)
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH 1", "مخزن ١"), true)))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh2, LocalNamesV1("WH 2", "مخزن ٢"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Upgrade Sup", "مورد ترقية"), true)))

            // 1) Pre-#539 non-serialized free replacement on skuPlain
            val basisPlain = id(); val allocPlain = id(); val receiptPlain = id(); val linePlain = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisPlain, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocPlain, skuPlain, wh1, Quantity(each, 4, 0), money(8_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptPlain, basisPlain, Revision(0), listOf(LocalStockItemVersion(skuPlain, null)),
                            listOf(LocalGoodsReceiptLine(linePlain, allocPlain, id(), skuPlain, wh1, Quantity(each, 4, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(8_000))),
                            "synthetic.pre539.plain",
                        ),
                    ),
                ),
            )
            val srPlain = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srPlain, supplierId, receiptPlain, linePlain, skuPlain, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 2, 0), money(4_000), reason = "Pre-539 plain return",
                        ),
                    ),
                ),
            )
            val replPlainId = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srPlain, Revision(1), replPlainId, wh1, Quantity(each, 2, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            note = "Pre-539 non-serialized free replacement",
                        ),
                    ),
                ),
            )

            // 2) Pre-#539 serialized quarantine replacement (serialId != null, serialCode == null, NO SERIAL_ORIGIN)
            val ser1 = id(); val ser2 = id(); val serPre539 = id()
            val basisSer = id(); val allocSer = id(); val receiptSer = id(); val lineSer1 = id(); val lineSer2 = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisSer, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocSer, skuSer, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptSer, basisSer, Revision(0), listOf(LocalStockItemVersion(skuSer, null)),
                            listOf(
                                LocalGoodsReceiptLine(lineSer1, allocSer, id(), skuSer, wh1, Quantity(each, 1, 0), null, null, null, LocalReceiptDisposition.QUARANTINE, money(10_000), ser1, "SN-PRE539-001"),
                                LocalGoodsReceiptLine(lineSer2, allocSer, id(), skuSer, wh1, Quantity(each, 1, 0), null, null, null, LocalReceiptDisposition.QUARANTINE, money(10_000), ser2, "SN-PRE539-002"),
                            ),
                            "synthetic.pre539.ser",
                        ),
                    ),
                ),
            )
            val srSerPre = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srSerPre, supplierId, receiptSer, lineSer2, skuSer, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE,
                            Quantity(each, 1, 0), money(10_000), serialId = ser2, reason = "Pre-539 serial return",
                        ),
                    ),
                ),
            )
            val replSerPreId = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSerPre, Revision(1), replSerPreId, wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = serPre539, serialCode = null,
                            note = "Pre-539 serialized quarantine replacement without serialCode",
                        ),
                    ),
                ),
            )

            // 3) Pre-#539 serialized ReceiveReplacement refused with NOT_FOUND (recorded WITHOUT serialId resource!).
            val refusedPre539Reply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            id(), Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = id(), serialCode = null,
                            note = "Pre-539 NOT_FOUND serialized refusal without serialId resource",
                        ),
                    ),
                ),
            )
            assertFalse(refusedPre539Reply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.NOT_FOUND,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(refusedPre539Reply.result)).reason,
            )

            // Pre-#539 lot-omitted dispatches on lot-tagged receipts (both refused & committed):
            // 1) When the only lot is fully reserved, pre-#539 recorded INSUFFICIENT_AVAILABLE_STOCK.
            // 2) When the only lot is available, pre-#539 committed a debit from that exact receipt lot.
            val skuLotRes = id(); val lotRes = id(); val basisLotRes = id(); val allocLotRes = id()
            val receiptLotRes = id(); val lineLotRes = id()
            installTrackedSku(skuLotRes, id(), "PRE539-LOT-RES", LocalTrackingV1.LOT, withReturnPromise = false)
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisLotRes, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocLotRes, skuLotRes, wh1, Quantity(each, 1, 0), money(10_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLotRes, basisLotRes, Revision(0), listOf(LocalStockItemVersion(skuLotRes, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineLotRes, allocLotRes, id(), skuLotRes, wh1, Quantity(each, 1, 0), null, lotRes, null,
                                    LocalReceiptDisposition.RELEASED, money(10_000),
                                ),
                            ),
                            "synthetic.pre539.lot.res",
                        ),
                    ),
                ),
            )
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh1, true)))
            val drawerLot = id(); val cashLot = id(); val orderLot = id(); val collectionLot = id()
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerLot, "Pre539 lot drawer", Currency.EGP))))
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(f.actor))))
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.Open(
                            cashLot, drawerLot, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                            money(10_000), LocalCashEvidenceV1(id(), at),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderLot,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(2),
                                listOf(LocalOrderLineV1(id(), id(), skuLotRes, Quantity(each, 1, 0))),
                            ),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(orderLot, Revision(0), cashLot, currentCash(f, cashLot).revision, collectionLot, id()),
                    ),
                ),
            )
            val pre539LotRefusalReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            id(), supplierId, receiptLotRes, lineLotRes, skuLotRes, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = null, reason = "Pre-539 lot-omitted while reserved",
                        ),
                    ),
                ),
            )
            assertFalse(pre539LotRefusalReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INSUFFICIENT_AVAILABLE_STOCK,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(pre539LotRefusalReply.result)).reason,
            )

            val skuLotAvail = id(); val lotAvail = id(); val basisLotAvail = id(); val allocLotAvail = id()
            val receiptLotAvail = id(); val lineLotAvail = id(); val srLotPre539 = id()
            installTrackedSku(skuLotAvail, id(), "PRE539-LOT-AVAIL", LocalTrackingV1.LOT, withReturnPromise = false)
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisLotAvail, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocLotAvail, skuLotAvail, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLotAvail, basisLotAvail, Revision(0), listOf(LocalStockItemVersion(skuLotAvail, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineLotAvail, allocLotAvail, id(), skuLotAvail, wh1, Quantity(each, 2, 0), null, lotAvail, null,
                                    LocalReceiptDisposition.RELEASED, money(20_000),
                                ),
                            ),
                            "synthetic.pre539.lot.avail",
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srLotPre539, supplierId, receiptLotAvail, lineLotAvail, skuLotAvail, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = null, reason = "Pre-539 lot-omitted available debit",
                        ),
                    ),
                ),
            )

            // === UPGRADE: cold reopen with 100% unmodified production handlers, verifiers, and history producers ===
            f.reopen()

            // Verify pre-#539 lot-omitted committed debit and stock projection survived cold reopen!
            val upgradedLotAvail = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srLotPre539, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(LocalSupplierReturnStatusV1.DISPATCHED_PENDING_CLAIM, upgradedLotAvail.status)
            assertNull(upgradedLotAvail.lotId)
            val upgradedLotAvailRows = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLotAvail))).payload,
            ).rows
            assertEquals(1L, upgradedLotAvailRows.single { it.position.lotId == lotAvail }.onHand.scaled)

            // Fresh post-upgrade Dispatch omitting lotId on the same lot-tagged receipt MUST BE REFUSED with RECEIPT_LINE_MISMATCH!
            val liveOmittedLotReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            id(), supplierId, receiptLotAvail, lineLotAvail, skuLotAvail, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = null, reason = "Live post-upgrade omitted lot must refuse",
                        ),
                    ),
                ),
            )
            assertFalse(liveOmittedLotReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(liveOmittedLotReply.result)).reason,
            )

            // Verify both pre-#539 supplier returns and their stock projections read back cleanly!
            val upgradedPlain = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srPlain, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(LocalSupplierReturnStatusV1.REPLACED, upgradedPlain.status)
            assertEquals(replPlainId, upgradedPlain.replacements.single().replacementReceiptId)

            val upgradedSer = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srSerPre, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(LocalSupplierReturnStatusV1.REPLACED, upgradedSer.status)
            assertEquals(serPre539, upgradedSer.replacements.single().serialId)
            assertNull(upgradedSer.replacements.single().serialCode)

            val upgradedSerRows = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload,
            ).rows
            assertEquals(1L, upgradedSerRows.single { it.position.serialId == ser1 }.onHand.scaled)
            assertEquals(1L, upgradedSerRows.single { it.position.serialId == serPre539 }.onHand.scaled)
            assertNull(upgradedSerRows.single { it.position.serialId == serPre539 }.serialCode)

            // === Post-upgrade live intake MUST remain strictly enforced ===
            val srSerLive = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srSerLive, supplierId, receiptSer, lineSer1, skuSer, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE,
                            Quantity(each, 1, 0), money(10_000), serialId = ser1, reason = "Post-upgrade serial return",
                        ),
                    ),
                ),
            )
            // Live serialized replacement omitting serialCode MUST BE REFUSED.
            val missingCodeReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSerLive, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = id(), serialCode = null, note = "Live missing serialCode must fail",
                        ),
                    ),
                ),
            )
            assertFalse(missingCodeReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(missingCodeReply.result)).reason,
            )

            // Live serialized replacement reusing pre-#539 serPre539 in DIFFERENT warehouse wh2 MUST BE REFUSED.
            val reusePre539Reply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSerLive, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = serPre539, serialCode = "SN-REUSE-PRE539", note = "Reuse pre-539 serial at wh2",
                        ),
                    ),
                ),
            )
            assertFalse(reusePre539Reply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(reusePre539Reply.result)).reason,
            )

            // Valid post-upgrade replacement with fresh serialId + serialCode succeeds across warehouses.
            val serUpgraded = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSerLive, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = serUpgraded, serialCode = "SN-UPGRADED-001", note = "Valid post-upgrade replacement",
                        ),
                    ),
                ),
            )

            // === Finding 2: Reusing SKU A's pre-#539 serialId (serPre539) under ANOTHER SKU B MUST BE REFUSED ===
            val skuSerB = id()
            installTrackedSku(skuSerB, id(), "PRE539-SER-B", LocalTrackingV1.SERIAL)
            val basisSerB = id(); val allocSerB = id(); val receiptSerB = id(); val lineSerB = id(); val serB1 = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisSerB, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocSerB, skuSerB, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            // Receive a legitimate serial on SKU B, dispatch it, and attempt ReceiveReplacement reusing serPre539!
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptSerB, basisSerB, Revision(0), listOf(LocalStockItemVersion(skuSerB, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineSerB, allocSerB, id(), skuSerB, wh1, Quantity(each, 1, 0), null, null, null,
                                    LocalReceiptDisposition.QUARANTINE, money(10_000), serB1, "SN-SKUB-001",
                                ),
                            ),
                            "synthetic.pre539.skub",
                        ),
                    ),
                ),
            )
            val srSerB = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srSerB, supplierId, receiptSerB, lineSerB, skuSerB, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE,
                            Quantity(each, 1, 0), money(10_000), serialId = serB1, reason = "SKU B serial return",
                        ),
                    ),
                ),
            )
            val crossSkuReplReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srSerB, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = serPre539, serialCode = "SN-STEAL-REPL", note = "Cross-SKU reuse of pre-539 serialId",
                        ),
                    ),
                ),
            )
            assertFalse(crossSkuReplReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(crossSkuReplReply.result)).reason,
            )

            // Standard production cold reopen verifies all real pre-#539 + post-upgrade history!
            f.reopen()

            // === Finding 1: Real LocalStockRelationalServices.reserveRetail scan over (skuSer, wh1) ===
            // Receives RELEASED serSellable alongside quarantined pre-#539 serPre539 (no StockSerialWire),
            // then executes real reserveRetail (LocalStockRelationalServices.kt:103-115) and cold reopen
            // (LocalStockRelationalProducer.kt:605-635 verifyLine -> serial) on the exact same Room store!
            val serSellable = id()
            val regId = id()
            val issuerId = id()
            val provenanceId = id()
            f.reopenWithTestSerialReservationProbe(serSellable, skuSer, "SN-SELLABLE-001", regId, issuerId, provenanceId)

            val basisSell = id(); val allocSell = id(); val receiptSell = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisSell, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocSell, skuSer, wh1, Quantity(each, 1, 0), money(10_000), false)),
                    ),
                ),
            )
            val skuSerRev = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload,
            ).itemStorageRevision
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptSell, basisSell, Revision(0), listOf(LocalStockItemVersion(skuSer, skuSerRev)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), allocSell, id(), skuSer, wh1, Quantity(each, 1, 0), null, null, null,
                                    LocalReceiptDisposition.RELEASED, money(10_000), serSellable, "SN-SELLABLE-001",
                                ),
                            ),
                            "synthetic.pre539.sellable",
                        ),
                    ),
                ),
            )
            val beforeReserveRows = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload,
            ).rows
            assertEquals(1L, beforeReserveRows.single { it.position.serialId == serSellable }.onHand.scaled)
            assertEquals(1L, beforeReserveRows.single { it.position.serialId == serSellable }.available.scaled)
            assertEquals(1L, beforeReserveRows.single { it.position.serialId == serPre539 }.onHand.scaled)
            assertEquals(0L, beforeReserveRows.single { it.position.serialId == serPre539 }.available.scaled)

            applied(
                f.execute(
                    f.testSerialReservationCommand(
                        op(), id(), id(), id(), id(), skuSer, wh1, each, 1L,
                    ),
                ),
            )
            val reservedRows = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload,
            ).rows
            assertEquals(1L, reservedRows.single { it.position.serialId == serSellable }.onHand.scaled)
            assertEquals(0L, reservedRows.single { it.position.serialId == serSellable }.available.scaled)
            assertEquals(1L, reservedRows.single { it.position.serialId == serPre539 }.onHand.scaled)
            assertEquals(0L, reservedRows.single { it.position.serialId == serPre539 }.available.scaled)

            // Cold reopen verifies committed serial reservation alongside quarantined pre-#539 serPre539!
            f.reopenWithTestSerialReservationProbe(serSellable, skuSer, "SN-SELLABLE-001", regId, issuerId, provenanceId)
            val finalSerRows = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload,
            ).rows
            assertEquals(1L, finalSerRows.single { it.position.warehouseId == wh1 && it.position.serialId == serPre539 }.onHand.scaled)
            assertEquals(1L, finalSerRows.single { it.position.warehouseId == wh1 && it.position.serialId == serSellable }.onHand.scaled)
            assertEquals(0L, finalSerRows.single { it.position.warehouseId == wh1 && it.position.serialId == serSellable }.available.scaled)
            assertEquals(1L, finalSerRows.single { it.position.warehouseId == wh2 && it.position.serialId == serUpgraded }.onHand.scaled)
            assertEquals("SN-UPGRADED-001", finalSerRows.single { it.position.serialId == serUpgraded }.serialCode)

            // === Finding 2 (ordinary RECEIVE): Reusing SKU A's pre-#539 serialId under SKU B throws SOURCE_ALREADY_USED ===
            val skuSerBRev = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSerB))).payload,
            ).itemStorageRevision
            f.captureProbeStockRejection = true
            f.lastProbeStockFailure = null
            val receiveReuseReply = f.execute(
                LocalStockRelationalCommandsV2.receive(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), basisSerB, Revision(0), listOf(LocalStockItemVersion(skuSerB, skuSerBRev)),
                        listOf(
                            LocalGoodsReceiptLine(
                                id(), allocSerB, id(), skuSerB, wh1, Quantity(each, 1, 0), null, null, null,
                                LocalReceiptDisposition.QUARANTINE, money(10_000), serPre539, "SN-STEAL-RCV",
                            ),
                        ),
                        "synthetic.pre539.steal.receive",
                    ),
                ),
            )
            f.captureProbeStockRejection = false
            assertTrue(
                receiveReuseReply !is MutationReply.Recorded || !receiveReuseReply.committed,
                "Ordinary receive reusing pre-#539 serialId under SKU B must never commit, got: $receiveReuseReply",
            )
            assertEquals(LocalStockFailure.SOURCE_ALREADY_USED, f.lastProbeStockFailure)
            assertTrue(
                LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSerB))).payload,
                ).rows.none { it.position.serialId == serPre539 },
            )
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #22 Finding 2:
     * An unpriced arrival at wh1 holds a serial code (with no serial ID assigned yet).
     * Replacement intake at a DIFFERENT warehouse wh2 using a fresh serialId and that held
     * arrival's serialCode MUST be durably refused, leaving arrival custody, stock positions,
     * and valuation intact across cold reopen.
     */
    @Test
    fun replacementIntakeRefusesSerialCodeHeldInUnpricedArrivalCustodyAcrossWarehousesAndColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            val each = id()
            val skuSer = id()
            val productSer = id()
            val skuPubId = id()
            val catalogId = id()
            val catalogReleasePubId = id()
            val supplierId = id()
            val wh1 = id()
            val wh2 = id()
            val at = UtcInstant.parseCanonical("2026-10-23T09:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.arrguard")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            val prodDef = LocalPublishedProductV1(
                productSer, Revision(0), LocalNamesV1("Serial Arrival Product", "منتج وصول تسلسلي"),
                emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
            )
            val skuPub = LocalPublishedSkuV1(
                company, skuPubId, skuSer, productSer, Revision(1), Revision(1),
                LocalNamesV1("Serial Arrival SKU", "صنف وصول تسلسلي"), "PUR22-ARR-SER", emptyList(), each, 0,
                LocalTrackingV1.SERIAL, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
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
                productDefinition = prodDef,
                variantValues = emptyList(),
            )
            val skuCanonical = LocalConfigurationCodec.canonicalPublication(skuPub)
            val skuDigest = sha256(skuCanonical)
            val signedSku = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, skuPubId, skuSer, skuCanonical),
            ).readNativeCompanySku()
            val releaseDef = LocalPublishedCatalogReleaseV1(
                company = company,
                catalogId = catalogId,
                publicationId = catalogReleasePubId,
                revision = Revision(0),
                previous = null,
                members = listOf(
                    LocalCatalogReleaseMemberV1(skuPubId, skuDigest, skuSer, Revision(1), productSer, Revision(0)),
                ),
            )
            val signedRelease = publish(f, makeNativeCatalogReleaseProposal(releaseDef)).readNativeCatalogRelease()

            configure(LocalConfigurationRequestV1.InstallCompanySku(signedSku))
            applied(f.execute(LocalCatalogReleaseCodecV1.activate(op(), LocalActivateCatalogReleaseV1(signedRelease, null))))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH Arrival", "مخزن وصول"), true)))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh2, LocalNamesV1("WH Repl", "مخزن بديل"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Arrival Sup", "مورد وصول"), true)))

            // Publish & activate signed purchasing policy allowing V2 unpriced arrival RECORD.
            val catalogRef = PurchasingCatalogReferenceV1(catalogReleasePubId, Revision(0))
            val skuRef = PurchasingSkuReferenceV1(skuSer, Revision(1), productSer, Revision(0), catalogRef)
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

            // Record genuine V2 unpriced arrival at wh1 holding serialCode = "SN-ARR-HOLD-001" with serialId = null!
            val heldSerialCode = "SN-ARR-HOLD-001"
            val v2Source = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(
                    f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId, action = LocalArrivalActionV1.RECORD, skuIds = listOf(skuSer)))),
                ).payload,
            )
            val v2Purchasing = assertNotNull(v2Source.purchasing)
            val v2RecordRule = v2Purchasing.rules.single { it.action == LocalArrivalActionV1.RECORD }
            val itemSel = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.ITEM, id = skuSer)))).payload,
            ).items!!.single().selection
            val wh1Sel = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.WAREHOUSE, id = wh1)))).payload,
            ).warehouses!!.single().selection

            val arrivalId = id()
            applied(
                f.execute(
                    LocalUnpricedArrivalCommandsV2.record(
                        op(),
                        LocalRecordUnpricedArrivalV2(
                            arrivalId = arrivalId,
                            supplierId = supplierId,
                            expectedSupplierRevision = Revision(1),
                            expectedRequesterPolicyRevision = v2Source.requesterPolicyRevision,
                            supplierDeliveryReference = "DN-PUR22-SER-001",
                            items = listOf(itemSel),
                            warehouses = listOf(wh1Sel),
                            lines = listOf(
                                LocalArrivalLineV2(
                                    lineId = id(),
                                    sourceId = id(),
                                    custodyUnitId = id(),
                                    skuId = skuSer,
                                    warehouseId = wh1,
                                    baseQuantity = Quantity(each, 1, 0),
                                    serialId = null,
                                    serialCode = heldSerialCode,
                                ),
                            ),
                            evidence = LocalArrivalEvidenceSelectionV2(
                                observationReference = "obs.pur22.arr.serial",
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

            // Receive an ordinary serialized unit serOrig at wh1 and dispatch it back to the supplier.
            val serOrig = id()
            val basisOrig = id(); val allocOrig = id(); val receiptOrig = id(); val lineOrig = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisOrig, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocOrig, skuSer, wh1, Quantity(each, 1, 0), money(12_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptOrig, basisOrig, Revision(0), listOf(LocalStockItemVersion(skuSer, null)),
                            listOf(LocalGoodsReceiptLine(lineOrig, allocOrig, id(), skuSer, wh1, Quantity(each, 1, 0), null, null, null, LocalReceiptDisposition.QUARANTINE, money(12_000), serOrig, "SN-ORIG-001")),
                            "synthetic.pur22.orig",
                        ),
                    ),
                ),
            )
            val srId = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srId, supplierId, receiptOrig, lineOrig, skuSer, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE,
                            Quantity(each, 1, 0), money(12_000), serialId = serOrig, reason = "Return defective original serial",
                        ),
                    ),
                ),
            )

            // Attempt replacement at DIFFERENT warehouse wh2 with fresh serialId and the arrival's held serialCode -> REFUSED!
            val conflictReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srId, Revision(1), id(), wh2, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.QUARANTINE,
                            serialId = id(), serialCode = heldSerialCode,
                            note = "Attempt to reuse serialCode held in unpriced arrival at wh1",
                        ),
                    ),
                ),
            )
            assertFalse(conflictReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(conflictReply.result)).reason,
            )

            // Verify unpriced arrival custody, stock positions across both warehouses, and valuation pools are intact!
            val arrivalViewBefore = assertNotNull(
                LocalUnpricedArrivalCommandsV2.decodePage(
                    assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.read(LocalArrivalQueryV1(id = arrivalId)))).payload,
                ).detail,
            )
            assertEquals(heldSerialCode, arrivalViewBefore.slices.single().serialCode)
            assertNull(arrivalViewBefore.slices.single().serialId)
            val qtyBefore = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload).rows
            assertTrue(qtyBefore.none { it.position.warehouseId == wh2 })
            assertEquals(0L, qtyBefore.single { it.position.serialId == serOrig }.onHand.scaled)
            val costsBefore = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuSer))).payload).rows
            assertEquals(0L, costsBefore.single { it.warehouseId == wh1 }.carryingValue.minor)
            assertTrue(costsBefore.none { it.warehouseId == wh2 })

            // Cold reopen verifies unpriced arrival, stock, valuation, AND durable refusal replay cleanly!
            f.reopen()
            val arrivalViewAfter = assertNotNull(
                LocalUnpricedArrivalCommandsV2.decodePage(
                    assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.read(LocalArrivalQueryV1(id = arrivalId)))).payload,
                ).detail,
            )
            assertEquals(heldSerialCode, arrivalViewAfter.slices.single().serialCode)
            val qtyAfter = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuSer))).payload).rows
            assertTrue(qtyAfter.none { it.position.warehouseId == wh2 })
            val srAfter = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srId, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(LocalSupplierReturnStatusV1.DISPATCHED_PENDING_CLAIM, srAfter.status)
            assertTrue(srAfter.replacements.isEmpty())
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #22 mixed-lot untagged dispatch cold replay:
     * A valid post-#539 dispatch against an untagged receipt (`lotId = null`) on a SKU & warehouse
     * that also holds an earlier-expiring tagged lot MUST debit only the untagged position and
     * replay cleanly across cold reopen without visiting or expecting observations for the tagged lot.
     */
    @Test
    fun post539UntaggedDispatchAlongsideEarlierExpiringTaggedLotReplaysCleanlyOnColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            val each = id()
            val skuMixed = id()
            val productMixed = id()
            val supplierId = id()
            val wh1 = id()
            val lotEarly = id()
            val at = UtcInstant.parseCanonical("2026-10-23T10:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.mixed")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuMixed, productMixed, Revision(1), Revision(1),
                LocalNamesV1("Mixed Lot SKU", "صنف دفعات مختلط"), "POST539-MIXED", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = null,
                productDefinition = LocalPublishedProductV1(
                    productMixed, Revision(0), LocalNamesV1("Mixed Product", "منتج مختلط"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company,
                    CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    pubId,
                    skuMixed,
                    LocalConfigurationCodec.canonicalPublication(pub),
                ),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH Mixed", "مخزن مختلط"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Mixed Sup", "مورد مختلط"), true)))

            val basisTagged = id(); val allocTagged = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisTagged, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocTagged, skuMixed, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basisTagged, Revision(0), listOf(LocalStockItemVersion(skuMixed, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), allocTagged, id(), skuMixed, wh1, Quantity(each, 2, 0), null,
                                    lotEarly, UtcInstant.parseCanonical("2027-06-01T00:00:00Z"),
                                    LocalReceiptDisposition.RELEASED, money(20_000),
                                ),
                            ),
                            "synthetic.post539.mixed.tagged",
                        ),
                    ),
                ),
            )

            val skuMixedRev = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuMixed))).payload,
            ).itemStorageRevision
            val basisUntagged = id(); val allocUntagged = id(); val receiptUntagged = id(); val lineUntagged = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisUntagged, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocUntagged, skuMixed, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptUntagged, basisUntagged, Revision(0), listOf(LocalStockItemVersion(skuMixed, skuMixedRev)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineUntagged, allocUntagged, id(), skuMixed, wh1, Quantity(each, 2, 0), null,
                                    null, null, LocalReceiptDisposition.RELEASED, money(20_000),
                                ),
                            ),
                            "synthetic.post539.mixed.untagged",
                        ),
                    ),
                ),
            )

            val srMixedUntagged = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srMixedUntagged, supplierId, receiptUntagged, lineUntagged, skuMixed, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = null, reason = "Untagged dispatch alongside earlier-expiring tagged lot",
                        ),
                    ),
                ),
            )
            val beforeReopen = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuMixed))).payload,
            ).rows
            assertEquals(2L, beforeReopen.single { it.position.lotId == lotEarly }.onHand.scaled)
            assertEquals(1L, beforeReopen.single { it.position.lotId == null }.onHand.scaled)

            f.reopen()
            val afterReopen = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuMixed))).payload,
            ).rows
            assertEquals(2L, afterReopen.single { it.position.lotId == lotEarly }.onHand.scaled)
            assertEquals(1L, afterReopen.single { it.position.lotId == null }.onHand.scaled)
            val srAfter = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srMixedUntagged, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(LocalSupplierReturnStatusV1.DISPATCHED_PENDING_CLAIM, srAfter.status)
            assertNull(srAfter.lotId)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #22 replacement intake tracking & expiry enforcement:
     * 1. Lot-tracked SKU (`LOT`, `requiresExpiry = false`): refuses RELEASED free replacement with
     *    omitted `lotId` (leaving supplier-return progress, stock, and valuation unchanged); accepts
     *    replacement with valid `lotId`; survives cold reopen and reserves cleanly via `CreateOrder`.
     * 2. Expiry-required SKU (`LOT`, `requiresExpiry = true`): refuses missing `expiresAt`, already-expired
     *    `expiresAt`, and lot-expiry mismatch against an existing lot; accepts valid `(lotId, expiresAt)`,
     *    persists expiry on the stock position, survives cold reopen, and reserves cleanly via `CreateOrder`.
     * 3. Quantity-only SKU (`QUANTITY`, `requiresExpiry = false`): remains eligible for untagged
     *    (`lotId = null`, `expiresAt = null`) replacement, survives cold reopen, and reserves cleanly.
     */
    @Test
    fun replacementIntakeEnforcesLotAndExpiryTrackingRulesAndAllowsReservingValidReplacementAfterColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            val each = id()
            val skuLot = id()
            val skuExp = id()
            val skuQty = id()
            val supplierId = id()
            val wh1 = id()
            val at = UtcInstant.parseCanonical("2026-10-23T11:00:00Z")
            val futureOrigExpiry = UtcInstant.parseCanonical("2027-08-01T00:00:00Z")
            val futureReplExpiry = UtcInstant.parseCanonical("2027-11-01T00:00:00Z")
            val pastExpiry = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.lotexp")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            suspend fun installSku(skuId: DomainId, code: String, tracking: LocalTrackingV1, requiresExpiry: Boolean) {
                val productId = id()
                val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Repl $code", "صنف $code"), code, emptyList(), each, 0,
                    tracking, LocalFulfillmentV1.RETAIL, requiresExpiry, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = null,
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f,
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId,
                        LocalConfigurationCodec.canonicalPublication(pub),
                    ),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installSku(skuLot, "PUR22-LOT", LocalTrackingV1.LOT, requiresExpiry = false)
            installSku(skuExp, "PUR22-EXP", LocalTrackingV1.LOT, requiresExpiry = true)
            installSku(skuQty, "PUR22-QTY", LocalTrackingV1.QUANTITY, requiresExpiry = false)
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH LotExp", "مخزن دفعات"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("LotExp Sup", "مورد دفعات"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh1, true)))

            // --- Case 1: LOT SKU without expiry requirement ---
            val lotOrig = id(); val lotRepl = id()
            val basisLot = id(); val allocLot = id(); val receiptLot = id(); val lineLot = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisLot, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocLot, skuLot, wh1, Quantity(each, 3, 0), money(30_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLot, basisLot, Revision(0), listOf(LocalStockItemVersion(skuLot, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineLot, allocLot, id(), skuLot, wh1, Quantity(each, 3, 0), null,
                                    lotOrig, null, LocalReceiptDisposition.RELEASED, money(30_000),
                                ),
                            ),
                            "synthetic.pur22.lot.recv",
                        ),
                    ),
                ),
            )
            val srLot = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srLot, supplierId, receiptLot, lineLot, skuLot, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = lotOrig, reason = "Return damaged lot unit",
                        ),
                    ),
                ),
            )
            // Missing lotId on LOT SKU MUST be durably refused with unchanged progress/stock/valuation.
            val lotMissingReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srLot, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = null, note = "Missing mandatory lot ID",
                        ),
                    ),
                ),
            )
            assertFalse(lotMissingReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(lotMissingReply.result)).reason,
            )
            val srLotBeforeValid = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srLot, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(Revision(1), srLotBeforeValid.revision)
            assertTrue(srLotBeforeValid.replacements.isEmpty())
            assertEquals(0L, srLotBeforeValid.replacementReceivedQuantity.scaled)
            val lotRowsBeforeValid = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            assertEquals(1, lotRowsBeforeValid.size)
            assertEquals(2L, lotRowsBeforeValid.single { it.position.lotId == lotOrig }.onHand.scaled)
            val lotCostBeforeValid = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuLot))).payload).rows.single()
            assertEquals(2L, lotCostBeforeValid.quantity.scaled)
            assertEquals(20_000L, lotCostBeforeValid.carryingValue.minor)

            // Valid named-lot replacement commits cleanly.
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srLot, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotRepl, note = "Valid named lot replacement",
                        ),
                    ),
                ),
            )

            // --- Case 2: Expiry-required LOT SKU ---
            val lotExpOrig = id(); val lotExpRepl = id()
            val basisExp = id(); val allocExp = id(); val receiptExp = id(); val lineExp = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisExp, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocExp, skuExp, wh1, Quantity(each, 3, 0), money(30_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptExp, basisExp, Revision(0), listOf(LocalStockItemVersion(skuExp, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineExp, allocExp, id(), skuExp, wh1, Quantity(each, 3, 0), null,
                                    lotExpOrig, futureOrigExpiry, LocalReceiptDisposition.RELEASED, money(30_000),
                                ),
                            ),
                            "synthetic.pur22.exp.recv",
                        ),
                    ),
                ),
            )
            val srExp = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srExp, supplierId, receiptExp, lineExp, skuExp, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = lotExpOrig, reason = "Return damaged expiry unit",
                        ),
                    ),
                ),
            )
            // Missing expiresAt on expiry-required SKU MUST be durably refused.
            val expMissingReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srExp, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotExpRepl, expiresAt = null, note = "Missing mandatory expiry",
                        ),
                    ),
                ),
            )
            assertFalse(expMissingReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(expMissingReply.result)).reason,
            )
            // Already-expired RELEASED replacement MUST be durably refused.
            val expPastReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srExp, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotExpRepl, expiresAt = pastExpiry, note = "Expired replacement lot",
                        ),
                    ),
                ),
            )
            assertFalse(expPastReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(expPastReply.result)).reason,
            )
            // Conflicting expiry on existing lotExpOrig MUST be durably refused.
            val expConflictReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srExp, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotExpOrig, expiresAt = futureReplExpiry, note = "Mismatched expiry for existing lot",
                        ),
                    ),
                ),
            )
            assertFalse(expConflictReply.committed)
            assertEquals(
                LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL,
                assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(expConflictReply.result)).reason,
            )
            // Confirm supplier return progress, stock, and valuation are completely untouched after all 3 refusals.
            val srExpBeforeValid = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srExp, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(Revision(1), srExpBeforeValid.revision)
            assertTrue(srExpBeforeValid.replacements.isEmpty())
            val expRowsBeforeValid = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(1, expRowsBeforeValid.size)
            assertEquals(2L, expRowsBeforeValid.single { it.position.lotId == lotExpOrig }.onHand.scaled)
            val expCostBeforeValid = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuExp))).payload).rows.single()
            assertEquals(2L, expCostBeforeValid.quantity.scaled)
            assertEquals(20_000L, expCostBeforeValid.carryingValue.minor)

            // Valid replacement with fresh lotExpRepl + futureReplExpiry commits cleanly.
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srExp, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotExpRepl, expiresAt = futureReplExpiry, note = "Valid replacement with expiry",
                        ),
                    ),
                ),
            )

            // --- Case 3: Quantity-only SKU remains eligible for untagged replacement ---
            val basisQty = id(); val allocQty = id(); val receiptQty = id(); val lineQty = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisQty, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocQty, skuQty, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptQty, basisQty, Revision(0), listOf(LocalStockItemVersion(skuQty, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineQty, allocQty, id(), skuQty, wh1, Quantity(each, 2, 0), null,
                                    null, null, LocalReceiptDisposition.RELEASED, money(20_000),
                                ),
                            ),
                            "synthetic.pur22.qty.recv",
                        ),
                    ),
                ),
            )
            val srQty = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srQty, supplierId, receiptQty, lineQty, skuQty, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = null, reason = "Return quantity-only unit",
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srQty, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = null, expiresAt = null, note = "Valid untagged quantity-only replacement",
                        ),
                    ),
                ),
            )

            // === Cold reopen verifies all durable refusals and valid replacements replay cleanly ===
            f.reopen()
            val expRowsAfterReopen = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(futureReplExpiry, expRowsAfterReopen.single { it.position.lotId == lotExpRepl }.expiresAt)
            assertEquals(1L, expRowsAfterReopen.single { it.position.lotId == lotExpRepl }.available.scaled)

            // Reserve ALL 3 units of skuLot (original + replacement), ALL 3 units of skuExp (original + replacement),
            // and ALL 2 units of skuQty via real CreateOrder + Begin (reserveRetail) after cold reopen -> proves zero STORAGE_INCONSISTENT!
            val drawerLotExp = id(); val cashLotExp = id(); val orderLotExp = id(); val collectionLotExp = id()
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerLotExp, "LotExp drawer", Currency.EGP))))
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(f.actor))))
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.Open(
                            cashLotExp, drawerLotExp, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                            money(10_000), LocalCashEvidenceV1(id(), at),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderLotExp,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(2),
                                listOf(
                                    LocalOrderLineV1(id(), id(), skuLot, Quantity(each, 3, 0)),
                                    LocalOrderLineV1(id(), id(), skuExp, Quantity(each, 3, 0)),
                                    LocalOrderLineV1(id(), id(), skuQty, Quantity(each, 2, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(
                            orderLotExp, Revision(0), cashLotExp, currentCash(f, cashLotExp).revision, collectionLotExp, id(),
                        ),
                    ),
                ),
            )
            assertEquals(0L, LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows.sumOf { it.available.scaled })
            assertEquals(0L, LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows.sumOf { it.available.scaled })
            assertEquals(0L, LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuQty))).payload).rows.sumOf { it.available.scaled })

            // Second cold reopen verifies committed reservations over all three replacement stock positions!
            f.reopen()
            assertEquals(0L, LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows.sumOf { it.available.scaled })
            assertEquals(0L, LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows.sumOf { it.available.scaled })
            assertEquals(0L, LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuQty))).payload).rows.sumOf { it.available.scaled })
        } finally {
            f.close()
        }
    }

    /**
     * Test-only pre-#548 (`3261db597`) supplier-return writer used exclusively to seed an actual
     * previous-format SQLite store containing malformed replacement positions (omitted lot on a LOT
     * SKU and omitted expiry on an expiry-required SKU) before upgrading onto unmodified production
     * handlers via `f.reopen()`.
     */
    private class LegacyPre548SupplierReturnWriter(
        private val configuration: LocalConfigurationRepository,
        private val stock: LocalStockRepository,
    ) : MasterStreamingCommandHandler {
        override val key: CommandKey = LocalSupplierReturnCodec.COMMAND
        override val writableKinds: Set<String> =
            StockRelationalKindsV2.all - StockRelationalKindsV2.ACTIVATION + setOf(
                LocalSupplierReturnCodec.KIND,
                LocalSupplierReturnCodec.RECEIPT_PROGRESS_KIND,
                LocalSupplierReturnCodec.CASE_PROGRESS_KIND,
                LocalStockStoreProfile.SERIAL_ORIGIN,
            )
        override val claimNamespaces: Set<String> =
            LocalStockStoreProfile.inventoryClaimNamespaces + setOf(LocalSupplierReturnCodec.CLAIM_NAMESPACE)

        override fun normalize(input: StoredBytes): StoredBytes = LocalSupplierReturnCodec.normalize(input)

        override suspend fun prepare(
            normalized: StoredBytes,
            view: CommandReadView,
            context: CommandContext,
        ): PreparedStreamingMutation {
            val request = LocalSupplierReturnCodec.decode(normalized)
            val req = supplierReturnRequirement(context.scope, request, context.operationId, context.semanticDigest)
            val costReq = supplierReturnCostRequirement(context.scope, req)
            val resources = supplierReturnResources(request, context.originalActorId)
            return object : PreparedStreamingMutation() {
                override val requirement: AuthorizationRequirement = req
                override val additionalRequirements: List<AuthorizationRequirement> = listOf(costReq)
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(
                    RecoveryResourceKind.STOCK,
                    RecoveryResourceKind.PURCHASE_CUSTODY,
                    RecoveryResourceKind.SUPPLIER_SETTLEMENT,
                    RecoveryResourceKind.AUTHORIZATION,
                )
                override val allowsActionApproval: Boolean = false
                override fun supportsRecordedRejection(rejection: StreamedMutationDecision.Reject): Boolean =
                    rejection.code == LocalSupplierReturnCodec.REFUSED_CODE

                override suspend fun propose(
                    authorization: AuthorizedAction,
                    recordedAt: UtcInstant,
                    sink: StreamedCommandSink,
                ): StreamedMutationDecision = executeProductionBatchPlan(
                    repository = stock,
                    view = view,
                    context = context,
                    normalized = normalized,
                    sink = sink,
                    now = recordedAt,
                    plan = { access ->
                        planSupplierReturn(
                            configuration,
                            access,
                            request,
                            legacyPre539 = false,
                            useLegacyResources = false,
                            enforceReplacementSkuRules = false,
                        )
                    },
                    legacyPre539ReplacementMode = false,
                )
            }
        }
    }

    /**
     * Regression for #22 Finding 1 (commit-time expiry deadline):
     * A controlled clock stays before `expiresAt` during planning (`propose`) and crosses `expiresAt`
     * before `AtomicMasterStore` runs its final `mustCommitBefore` check. Asserts the Master rolls
     * back cleanly (`DeferredReason.PRECONDITION_EXPIRED`) with zero replacement credit, valuation,
     * or progress surviving; then proves a valid pre-expiry commit survives unmodified cold reopen
     * with historical deadline verification intact.
     */
    @Test
    fun replacementCrossingExpiryBetweenProposalAndCommitRollsBackCleanlyAndValidCommitVerifiesDeadline() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            val each = id()
            val skuExp = id()
            val productExp = id()
            val supplierId = id()
            val wh1 = id()
            val lotOrig = id()
            val lotRepl = id()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val origExpiry = UtcInstant.parseCanonical("2027-09-01T00:00:00Z")
            val replExpiry = UtcInstant(
                kotlin.time.Instant.fromEpochMilliseconds((Clock.System.now() + 3600.seconds).toEpochMilliseconds()),
            )
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.deadline")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuExp, productExp, Revision(1), Revision(1),
                LocalNamesV1("Deadline SKU", "صنف موعد"), "PUR22-DEADLINE", emptyList(), each, 0,
                LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, true, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = null,
                productDefinition = LocalPublishedProductV1(
                    productExp, Revision(0), LocalNamesV1("Deadline Product", "منتج موعد"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuExp,
                    LocalConfigurationCodec.canonicalPublication(pub),
                ),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH Deadline", "مخزن موعد"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Deadline Sup", "مورد موعد"), true)))

            val basisId = id(); val allocId = id(); val receiptId = id(); val lineId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisId, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocId, skuExp, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptId, basisId, Revision(0), listOf(LocalStockItemVersion(skuExp, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineId, allocId, id(), skuExp, wh1, Quantity(each, 2, 0), null,
                                    lotOrig, origExpiry, LocalReceiptDisposition.RELEASED, money(20_000),
                                ),
                            ),
                            "synthetic.pur22.deadline.recv",
                        ),
                    ),
                ),
            )
            val srId = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srId, supplierId, receiptId, lineId, skuExp, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = lotOrig, reason = "Dispatch before expiry race test",
                        ),
                    ),
                ),
            )

            // Reopen with a controlled clock that crosses replExpiry right after propose() returns!
            var forcedWall: UtcInstant? = null
            var crossExpiryOnNextReplacement = true
            f.reopenWithControlledClock(
                clock = MasterClock { forcedWall ?: UtcInstant(Clock.System.now()) },
                onAfterPropose = { commandKey ->
                    if (crossExpiryOnNextReplacement && commandKey == LocalSupplierReturnCodec.COMMAND) {
                        crossExpiryOnNextReplacement = false
                        forcedWall = UtcInstant(replExpiry.value + 5.seconds)
                    }
                },
            )
            val expiredRaceReply = f.execute(
                LocalSupplierReturnCodec.command(
                    op(),
                    LocalSupplierReturnRequestV1.ReceiveReplacement(
                        srId, Revision(1), id(), wh1, Quantity(each, 1, 0),
                        LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                        LocalSupplierReplacementDispositionV1.RELEASED,
                        lotId = lotRepl, expiresAt = replExpiry, note = "Crosses expiry before commit finalization",
                    ),
                ),
            )
            val deferred = assertIs<MutationReply.Deferred>(expiredRaceReply, "Expected PRECONDITION_EXPIRED rollback, got $expiredRaceReply")
            assertEquals(DeferredReason.PRECONDITION_EXPIRED, deferred.reason)

            // Reset clock back before replExpiry and prove ZERO stock, valuation, or progress survived the rollback!
            forcedWall = null
            val srAfterRollback = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srId, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(Revision(1), srAfterRollback.revision)
            assertTrue(srAfterRollback.replacements.isEmpty())
            assertEquals(0L, srAfterRollback.replacementReceivedQuantity.scaled)
            val rowsAfterRollback = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(1, rowsAfterRollback.size)
            assertEquals(1L, rowsAfterRollback.single { it.position.lotId == lotOrig }.onHand.scaled)
            val costAfterRollback = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuExp))).payload).rows.single()
            assertEquals(1L, costAfterRollback.quantity.scaled)
            assertEquals(10_000L, costAfterRollback.carryingValue.minor)

            // Now commit cleanly before replExpiry and prove unmodified cold reopen verifies the commit deadline!
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srId, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotRepl, expiresAt = replExpiry, note = "Committed before expiry",
                        ),
                    ),
                ),
            )
            f.reopen()
            val rowsAfterReopen = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(1L, rowsAfterReopen.single { it.position.lotId == lotRepl }.onHand.scaled)
            assertEquals(replExpiry, rowsAfterReopen.single { it.position.lotId == lotRepl }.expiresAt)
        } finally {
            f.close()
        }
    }

    /**
     * Regression for #22 Finding 2 (pre-#548 malformed replacement positions during reservation):
     * Seeds an actual pre-#548 SQLite store where a LOT SKU received a RELEASED replacement without
     * a lot ID and an expiry-required SKU received a RELEASED replacement without an expiry. After
     * upgrading onto unmodified production handlers (`f.reopen()`), asserts:
     * 1. Valid lots of BOTH SKUs in the same warehouse can still be reserved cleanly (`CreateOrder` + `Begin`).
     * 2. The malformed legacy replacement units fail closed (cannot be reserved, causing INSUFFICIENT_STOCK
     *    when demand exceeds valid stock).
     * 3. Both the committed reservation of valid units and the INSUFFICIENT_STOCK refusal replay cleanly
     *    across unmodified cold `f.reopen()`.
     */
    @Test
    fun pre548MalformedReplacementPositionsFailClosedWhileAllowingValidLotReservationAcrossColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
            extraOwnerGrants = { scope, actor ->
                listOf(
                    PermissionGrant(
                        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                    ),
                )
            },
        )
        try {
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalSupplierReturnCodec.COMMAND) {
                            LegacyPre548SupplierReturnWriter(registry.configuration, registry.stock)
                        } else handler
                    }
                },
            )
            val each = id()
            val skuLot = id()
            val skuExp = id()
            val supplierId = id()
            val wh1 = id()
            val lotValid = id()
            val lotExpValid = id()
            val lotExpMalformed = id()
            val at = UtcInstant.parseCanonical("2026-10-23T13:00:00Z")
            val validExpiry = UtcInstant.parseCanonical("2027-10-01T00:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.pre548")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            suspend fun installSku(skuId: DomainId, code: String, requiresExpiry: Boolean) {
                val productId = id()
                val pubId = id()
                val pub = LocalPublishedSkuV1(
                    company, pubId, skuId, productId, Revision(1), Revision(1),
                    LocalNamesV1("Pre548 $code", "صنف $code"), code, emptyList(), each, 0,
                    LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, requiresExpiry, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = null,
                    productDefinition = LocalPublishedProductV1(
                        productId, Revision(0), LocalNamesV1("Product $code", "منتج $code"),
                        emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                    ),
                    variantValues = emptyList(),
                )
                val signed = publish(
                    f,
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId,
                        LocalConfigurationCodec.canonicalPublication(pub),
                    ),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            installSku(skuLot, "PRE548-LOT", requiresExpiry = false)
            installSku(skuExp, "PRE548-EXP", requiresExpiry = true)
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH Pre548", "مخزن قديم"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Pre548 Sup", "مورد قديم"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, wh1, true)))

            // Seed LOT SKU: 2 valid units on lotValid -> dispatch 1 -> pre-#548 RELEASED replacement with lotId = null!
            val basisLot = id(); val allocLot = id(); val receiptLot = id(); val lineLot = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisLot, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocLot, skuLot, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptLot, basisLot, Revision(0), listOf(LocalStockItemVersion(skuLot, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineLot, allocLot, id(), skuLot, wh1, Quantity(each, 2, 0), null,
                                    lotValid, null, LocalReceiptDisposition.RELEASED, money(20_000),
                                ),
                            ),
                            "synthetic.pre548.lot.recv",
                        ),
                    ),
                ),
            )
            val srLot = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srLot, supplierId, receiptLot, lineLot, skuLot, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = lotValid, reason = "Pre-548 lot dispatch",
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srLot, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = null, note = "Pre-548 malformed lotless replacement",
                        ),
                    ),
                ),
            )

            // Seed expiry-required SKU: 2 valid units on lotExpValid -> dispatch 1 -> pre-#548 RELEASED replacement with expiresAt = null!
            val basisExp = id(); val allocExp = id(); val receiptExp = id(); val lineExp = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisExp, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocExp, skuExp, wh1, Quantity(each, 2, 0), money(20_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptExp, basisExp, Revision(0), listOf(LocalStockItemVersion(skuExp, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineExp, allocExp, id(), skuExp, wh1, Quantity(each, 2, 0), null,
                                    lotExpValid, validExpiry, LocalReceiptDisposition.RELEASED, money(20_000),
                                ),
                            ),
                            "synthetic.pre548.exp.recv",
                        ),
                    ),
                ),
            )
            val srExp = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srExp, supplierId, receiptExp, lineExp, skuExp, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = lotExpValid, reason = "Pre-548 expiry dispatch",
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srExp, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotExpMalformed, expiresAt = null, note = "Pre-548 malformed expiryless replacement",
                        ),
                    ),
                ),
            )

            // Upgrade onto unmodified production handlers -> preserves both pre-#548 records cleanly!
            f.reopen()
            // List and single-position reads MUST agree with reservation: malformed legacy positions stay visible
            // as onHand=1 with available=0 even BEFORE any reservation occurs!
            val lotRowsPreReserve = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            val lotMalformedPre = lotRowsPreReserve.single { it.position.lotId == null }
            assertEquals(1L, lotMalformedPre.onHand.scaled)
            assertEquals(0L, lotMalformedPre.reserved.scaled)
            assertEquals(0L, lotMalformedPre.available.scaled)
            assertEquals(1L, lotRowsPreReserve.single { it.position.lotId == lotValid }.available.scaled)
            val lotMalformedPosPre = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuLot, lotMalformedPre.positionId))).payload,
            ).rows.single()
            assertEquals(1L, lotMalformedPosPre.onHand.scaled)
            assertEquals(0L, lotMalformedPosPre.available.scaled)

            val expRowsPreReserve = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            val expMalformedPre = expRowsPreReserve.single { it.position.lotId == lotExpMalformed }
            assertEquals(1L, expMalformedPre.onHand.scaled)
            assertEquals(0L, expMalformedPre.reserved.scaled)
            assertEquals(0L, expMalformedPre.available.scaled)
            assertEquals(1L, expRowsPreReserve.single { it.position.lotId == lotExpValid }.available.scaled)
            val expMalformedPosPre = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuExp, expMalformedPre.positionId))).payload,
            ).rows.single()
            assertEquals(1L, expMalformedPosPre.onHand.scaled)
            assertEquals(0L, expMalformedPosPre.available.scaled)

            val drawerPre = id(); val cashPre = id()
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawerPre, "Pre548 drawer", Currency.EGP))))
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(f.actor))))
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.Open(
                            cashPre, drawerPre, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                            money(10_000), LocalCashEvidenceV1(id(), at),
                        ),
                    ),
                ),
            )

            // 1) Attempting to reserve 2 units of skuLot (1 valid + 1 malformed) MUST FAIL CLOSED (refused, never reserves malformed unit)!
            val orderTooManyLot = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderTooManyLot,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                                listOf(LocalOrderLineV1(id(), id(), skuLot, Quantity(each, 2, 0))),
                            ),
                        ),
                    ),
                ),
            )
            val refuseTooManyLot = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(
                            orderTooManyLot, Revision(0), cashPre, currentCash(f, cashPre).revision, id(), id(),
                        ),
                    ),
                ),
            )
            assertFalse(refuseTooManyLot.committed, "Malformed legacy lotless unit must fail closed, got: $refuseTooManyLot")

            // 2) Attempting to reserve 2 units of skuExp (1 valid + 1 malformed) MUST FAIL CLOSED!
            val orderTooManyExp = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderTooManyExp,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                                listOf(LocalOrderLineV1(id(), id(), skuExp, Quantity(each, 2, 0))),
                            ),
                        ),
                    ),
                ),
            )
            val refuseTooManyExp = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(
                            orderTooManyExp, Revision(0), cashPre, currentCash(f, cashPre).revision, id(), id(),
                        ),
                    ),
                ),
            )
            assertFalse(refuseTooManyExp.committed, "Malformed legacy expiryless unit must fail closed, got: $refuseTooManyExp")

            // 3) Reserving the 1 VALID lot unit of EACH SKU in the same warehouse SUCCEEDS cleanly!
            val orderValid = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderValid,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
                                listOf(
                                    LocalOrderLineV1(id(), id(), skuLot, Quantity(each, 1, 0)),
                                    LocalOrderLineV1(id(), id(), skuExp, Quantity(each, 1, 0)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(
                            orderValid, Revision(0), cashPre, currentCash(f, cashPre).revision, id(), id(),
                        ),
                    ),
                ),
            )

            val lotRowsAfterReserve = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            assertEquals(1L, lotRowsAfterReserve.single { it.position.lotId == lotValid }.reserved.scaled)
            assertEquals(0L, lotRowsAfterReserve.single { it.position.lotId == lotValid }.available.scaled)
            val lotMalformedAfter = lotRowsAfterReserve.single { it.position.lotId == null }
            assertEquals(1L, lotMalformedAfter.onHand.scaled)
            assertEquals(0L, lotMalformedAfter.reserved.scaled)
            assertEquals(0L, lotMalformedAfter.available.scaled)
            val lotMalformedPosAfter = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuLot, lotMalformedAfter.positionId))).payload,
            ).rows.single()
            assertEquals(1L, lotMalformedPosAfter.onHand.scaled)
            assertEquals(0L, lotMalformedPosAfter.reserved.scaled)
            assertEquals(0L, lotMalformedPosAfter.available.scaled)

            val expRowsAfterReserve = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(1L, expRowsAfterReserve.single { it.position.lotId == lotExpValid }.reserved.scaled)
            assertEquals(0L, expRowsAfterReserve.single { it.position.lotId == lotExpValid }.available.scaled)
            val expMalformedAfter = expRowsAfterReserve.single { it.position.lotId == lotExpMalformed }
            assertEquals(1L, expMalformedAfter.onHand.scaled)
            assertEquals(0L, expMalformedAfter.reserved.scaled)
            assertEquals(0L, expMalformedAfter.available.scaled)
            val expMalformedPosAfter = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuExp, expMalformedAfter.positionId))).payload,
            ).rows.single()
            assertEquals(1L, expMalformedPosAfter.onHand.scaled)
            assertEquals(0L, expMalformedPosAfter.reserved.scaled)
            assertEquals(0L, expMalformedPosAfter.available.scaled)

            // Reorder planning MUST ALSO exclude both malformed legacy replacement positions from sellable stock:
            // with min=max=1, zero projected demand, zero expected receipts, and the only valid unit reserved,
            // Master MUST report sellable=0, reserved=1, belowMinimum=true, suggested=1 and accept the proposal!
            val ruleLotId = id()
            val ruleExpId = id()
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                            requisitionId = ruleLotId,
                            expectedRevision = null,
                            skuId = skuLot,
                            warehouseId = wh1,
                            minQuantity = Quantity(each, 1, 0),
                            maxQuantity = Quantity(each, 1, 0),
                            leadTimeDays = 0,
                            dailyProjectedDemand = Quantity(each, 0, 0),
                            active = true,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                            requisitionId = ruleExpId,
                            expectedRevision = null,
                            skuId = skuExp,
                            warehouseId = wh1,
                            minQuantity = Quantity(each, 1, 0),
                            maxQuantity = Quantity(each, 1, 0),
                            leadTimeDays = 0,
                            dailyProjectedDemand = Quantity(each, 0, 0),
                            active = true,
                        ),
                    ),
                ),
            )
            val planningPageBefore = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(includePlanningSuggestions = true, includePlanningRules = true))),
                ).payload,
            )
            val lotSuggestionBefore = planningPageBefore.reorderSuggestions.single { it.ruleId == ruleLotId }
            assertEquals(0L, lotSuggestionBefore.sellableQuantity.scaled)
            assertEquals(1L, lotSuggestionBefore.reservedQuantity.scaled)
            assertTrue(lotSuggestionBefore.belowMinimum)
            assertEquals(1L, lotSuggestionBefore.suggestedQuantity.scaled)
            val expSuggestionBefore = planningPageBefore.reorderSuggestions.single { it.ruleId == ruleExpId }
            assertEquals(0L, expSuggestionBefore.sellableQuantity.scaled)
            assertEquals(1L, expSuggestionBefore.reservedQuantity.scaled)
            assertTrue(expSuggestionBefore.belowMinimum)
            assertEquals(1L, expSuggestionBefore.suggestedQuantity.scaled)

            val reqId = id()
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = reqId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Reorder valid stock after malformed legacy replacement excluded",
                            requestedDate = BusinessDate(LocalDate(2026, 10, 23)),
                            preferredSupplierId = supplierId,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(
                                    lineId = id(),
                                    skuId = skuLot,
                                    warehouseId = wh1,
                                    quantity = lotSuggestionBefore.suggestedQuantity,
                                    planningBasis = lotSuggestionBefore.toBasisSnapshot(),
                                ),
                                LocalPurchaseRequisitionLineV1(
                                    lineId = id(),
                                    skuId = skuExp,
                                    warehouseId = wh1,
                                    quantity = expSuggestionBefore.suggestedQuantity,
                                    planningBasis = expSuggestionBefore.toBasisSnapshot(),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            // Cold reopen with unavailable publication completeness (e.g. retained SIGNING_INTENT leaving
            // currentCompletedSnapshot absent while verified signing keys stay retained): both skuLot and
            // skuExp carry unitDefinitions, so item(view, skuId) returns null — quantity reads AND reorder
            // planning must STILL exclude the malformed legacy replacements (available=0, sellable=0, suggested=1)
            // both before AND after full authority recovery!
            f.reopenWithPublicationCompletenessUnavailable()
            val lotRowsDegraded = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            val lotMalformedDegraded = lotRowsDegraded.single { it.position.lotId == null }
            assertEquals(1L, lotMalformedDegraded.onHand.scaled)
            assertEquals(0L, lotMalformedDegraded.available.scaled)
            assertEquals(
                0L,
                LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuLot, lotMalformedDegraded.positionId))).payload,
                ).rows.single().available.scaled,
            )
            val expRowsDegraded = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            val expMalformedDegraded = expRowsDegraded.single { it.position.lotId == lotExpMalformed }
            assertEquals(1L, expMalformedDegraded.onHand.scaled)
            assertEquals(0L, expMalformedDegraded.available.scaled)
            assertEquals(
                0L,
                LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuExp, expMalformedDegraded.positionId))).payload,
                ).rows.single().available.scaled,
            )
            val planningPageDegraded = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(includePlanningSuggestions = true, includePlanningRules = true))),
                ).payload,
            )
            val lotSuggestionDegraded = planningPageDegraded.reorderSuggestions.single { it.ruleId == ruleLotId }
            assertEquals(0L, lotSuggestionDegraded.sellableQuantity.scaled)
            assertEquals(1L, lotSuggestionDegraded.reservedQuantity.scaled)
            assertTrue(lotSuggestionDegraded.belowMinimum)
            assertEquals(1L, lotSuggestionDegraded.suggestedQuantity.scaled)
            val expSuggestionDegraded = planningPageDegraded.reorderSuggestions.single { it.ruleId == ruleExpId }
            assertEquals(0L, expSuggestionDegraded.sellableQuantity.scaled)
            assertEquals(1L, expSuggestionDegraded.reservedQuantity.scaled)
            assertTrue(expSuggestionDegraded.belowMinimum)
            assertEquals(1L, expSuggestionDegraded.suggestedQuantity.scaled)

            // Cold reopen with full authority recovery verifies BOTH the committed reservation of valid lots,
            // the INSUFFICIENT_STOCK refusals, the committed reorder requisition (sellable=0, suggested=1),
            // AND list/position/planning reads!
            f.reopen()
            val lotRowsCold = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuLot))).payload).rows
            assertEquals(1L, lotRowsCold.single { it.position.lotId == lotValid }.reserved.scaled)
            assertEquals(0L, lotRowsCold.single { it.position.lotId == lotValid }.available.scaled)
            val lotMalformedCold = lotRowsCold.single { it.position.lotId == null }
            assertEquals(1L, lotMalformedCold.onHand.scaled)
            assertEquals(0L, lotMalformedCold.reserved.scaled)
            assertEquals(0L, lotMalformedCold.available.scaled)
            assertEquals(
                0L,
                LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuLot, lotMalformedCold.positionId))).payload,
                ).rows.single().available.scaled,
            )

            val expRowsCold = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(1L, expRowsCold.single { it.position.lotId == lotExpValid }.reserved.scaled)
            assertEquals(0L, expRowsCold.single { it.position.lotId == lotExpValid }.available.scaled)
            val expMalformedCold = expRowsCold.single { it.position.lotId == lotExpMalformed }
            assertEquals(1L, expMalformedCold.onHand.scaled)
            assertEquals(0L, expMalformedCold.reserved.scaled)
            assertEquals(0L, expMalformedCold.available.scaled)
            assertEquals(
                0L,
                LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantityPosition(skuExp, expMalformedCold.positionId))).payload,
                ).rows.single().available.scaled,
            )

            val planningPageCold = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(includePlanningSuggestions = true, includePlanningRules = true))),
                ).payload,
            )
            val lotSuggestionCold = planningPageCold.reorderSuggestions.single { it.ruleId == ruleLotId }
            assertEquals(0L, lotSuggestionCold.sellableQuantity.scaled)
            assertEquals(1L, lotSuggestionCold.reservedQuantity.scaled)
            assertTrue(lotSuggestionCold.belowMinimum)
            assertEquals(1L, lotSuggestionCold.suggestedQuantity.scaled)
            val expSuggestionCold = planningPageCold.reorderSuggestions.single { it.ruleId == ruleExpId }
            assertEquals(0L, expSuggestionCold.sellableQuantity.scaled)
            assertEquals(1L, expSuggestionCold.reservedQuantity.scaled)
            assertTrue(expSuggestionCold.belowMinimum)
            assertEquals(1L, expSuggestionCold.suggestedQuantity.scaled)
            val savedReq = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(requisitionId = reqId, includePlanningSuggestions = true))),
                ).payload,
            ).items.single()
            assertEquals(2, savedReq.lines.size)
            assertEquals(0L, savedReq.lines.single { it.skuId == skuLot }.planningBasis!!.sellableQuantity.scaled)
            assertEquals(1L, savedReq.lines.single { it.skuId == skuLot }.planningBasis!!.suggestedQuantity.scaled)
            assertEquals(0L, savedReq.lines.single { it.skuId == skuExp }.planningBasis!!.sellableQuantity.scaled)
            assertEquals(1L, savedReq.lines.single { it.skuId == skuExp }.planningBasis!!.suggestedQuantity.scaled)
        } finally {
            f.close()
        }
    }

    /**
     * Test-only PR #548 (`fed4ddcb2`) supplier-return writer used exclusively to seed an actual
     * #548-format SQLite store: enforces SKU rules and persists `expiresAt`, but emits
     * `mustCommitBefore = null` (no final deadline witness), matching #548 verbatim.
     */
    private class LegacyPr548SupplierReturnWriter(
        private val configuration: LocalConfigurationRepository,
        private val stock: LocalStockRepository,
    ) : MasterStreamingCommandHandler {
        override val key: CommandKey = LocalSupplierReturnCodec.COMMAND
        override val writableKinds: Set<String> =
            StockRelationalKindsV2.all - StockRelationalKindsV2.ACTIVATION + setOf(
                LocalSupplierReturnCodec.KIND,
                LocalSupplierReturnCodec.RECEIPT_PROGRESS_KIND,
                LocalSupplierReturnCodec.CASE_PROGRESS_KIND,
                LocalStockStoreProfile.SERIAL_ORIGIN,
            )
        override val claimNamespaces: Set<String> =
            LocalStockStoreProfile.inventoryClaimNamespaces + setOf(LocalSupplierReturnCodec.CLAIM_NAMESPACE)

        override fun normalize(input: StoredBytes): StoredBytes = LocalSupplierReturnCodec.normalize(input)

        override suspend fun prepare(
            normalized: StoredBytes,
            view: CommandReadView,
            context: CommandContext,
        ): PreparedStreamingMutation {
            val request = LocalSupplierReturnCodec.decode(normalized)
            val req = supplierReturnRequirement(context.scope, request, context.operationId, context.semanticDigest)
            val costReq = supplierReturnCostRequirement(context.scope, req)
            val resources = supplierReturnResources(request, context.originalActorId)
            return object : PreparedStreamingMutation() {
                override val requirement: AuthorizationRequirement = req
                override val additionalRequirements: List<AuthorizationRequirement> = listOf(costReq)
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(
                    RecoveryResourceKind.STOCK,
                    RecoveryResourceKind.PURCHASE_CUSTODY,
                    RecoveryResourceKind.SUPPLIER_SETTLEMENT,
                    RecoveryResourceKind.AUTHORIZATION,
                )
                override val allowsActionApproval: Boolean = false
                override fun supportsRecordedRejection(rejection: StreamedMutationDecision.Reject): Boolean =
                    rejection.code == LocalSupplierReturnCodec.REFUSED_CODE

                override suspend fun propose(
                    authorization: AuthorizedAction,
                    recordedAt: UtcInstant,
                    sink: StreamedCommandSink,
                ): StreamedMutationDecision {
                    val decision = executeProductionBatchPlan(
                        repository = stock,
                        view = view,
                        context = context,
                        normalized = normalized,
                        sink = sink,
                        now = recordedAt,
                        plan = { access ->
                            planSupplierReturn(
                                configuration,
                                access,
                                request,
                                legacyPre539 = false,
                                useLegacyResources = false,
                                enforceReplacementSkuRules = true,
                            )
                        },
                        legacyPre539ReplacementMode = false,
                    )
                    return if (request is LocalSupplierReturnRequestV1.ReceiveReplacement &&
                        decision is StreamedMutationDecision.Apply
                    ) {
                        StreamedMutationDecision.Apply(decision.result, mustCommitBefore = null)
                    } else decision
                }
            }
        }
    }

    /**
     * Upgrade regression for #22 Finding 1 (#548 -> #549):
     * Seeds a genuine #548 released replacement with future expiry (SKU observation + persisted
     * `expiresAt`, NO final deadline witness), upgrades via unmodified `f.reopen()`, asserts the
     * receipt, stock quantity/availability, and valuation survive intact, and then posts a new
     * post-#549 released replacement with expiry and verifies cold reopen passes with the witness.
     */
    @Test
    fun pr548ReleasedReplacementWithExpiryUpgradesCleanlyWithoutDeadlineWitnessWhileNewWritesRequireWitness() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalSupplierReturnCodec.COMMAND) {
                            LegacyPr548SupplierReturnWriter(registry.configuration, registry.stock)
                        } else handler
                    }
                },
            )
            val each = id()
            val skuExp = id()
            val productExp = id()
            val supplierId = id()
            val wh1 = id()
            val lotOrig = id()
            val lotPr548 = id()
            val lotPost549 = id()
            val at = UtcInstant.parseCanonical("2026-10-23T14:00:00Z")
            val origExpiry = UtcInstant.parseCanonical("2027-08-01T00:00:00Z")
            val pr548Expiry = UtcInstant.parseCanonical("2027-10-15T00:00:00Z")
            val post549Expiry = UtcInstant.parseCanonical("2027-12-01T00:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur22.pr548")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuExp, productExp, Revision(1), Revision(1),
                LocalNamesV1("PR548 Expiry SKU", "صنف ترقية 548"), "PUR22-PR548", emptyList(), each, 0,
                LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, true, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = null,
                productDefinition = LocalPublishedProductV1(
                    productExp, Revision(0), LocalNamesV1("PR548 Product", "منتج 548"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuExp,
                    LocalConfigurationCodec.canonicalPublication(pub),
                ),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(wh1, LocalNamesV1("WH PR548", "مخزن 548"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("PR548 Sup", "مورد 548"), true)))

            val basisId = id(); val allocId = id(); val receiptId = id(); val lineId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisId, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                        listOf(LocalApprovedStockLineV1(allocId, skuExp, wh1, Quantity(each, 3, 0), money(30_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptId, basisId, Revision(0), listOf(LocalStockItemVersion(skuExp, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    lineId, allocId, id(), skuExp, wh1, Quantity(each, 3, 0), null,
                                    lotOrig, origExpiry, LocalReceiptDisposition.RELEASED, money(30_000),
                                ),
                            ),
                            "synthetic.pr548.recv",
                        ),
                    ),
                ),
            )
            val srPr548 = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srPr548, supplierId, receiptId, lineId, skuExp, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = lotOrig, reason = "PR548 dispatch",
                        ),
                    ),
                ),
            )
            // Seed genuine #548 released replacement with future expiry and NO final deadline witness.
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srPr548, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotPr548, expiresAt = pr548Expiry, note = "PR548 replacement without deadline witness",
                        ),
                    ),
                ),
            )

            // Upgrade onto unmodified production handlers -> MUST verify cleanly!
            f.reopen()
            val srAfterUpgrade = LocalSupplierReturnCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalSupplierReturnCodec.read(LocalSupplierReturnQueryV1(supplierReturnId = srPr548, includeCosts = true)))).payload,
            ).items.single()
            assertEquals(LocalSupplierReturnStatusV1.REPLACED, srAfterUpgrade.status)
            assertEquals(pr548Expiry, srAfterUpgrade.replacements.single().expiresAt)
            val qtyAfterUpgrade = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(1L, qtyAfterUpgrade.single { it.position.lotId == lotPr548 }.onHand.scaled)
            assertEquals(1L, qtyAfterUpgrade.single { it.position.lotId == lotPr548 }.available.scaled)
            assertEquals(pr548Expiry, qtyAfterUpgrade.single { it.position.lotId == lotPr548 }.expiresAt)
            val costAfterUpgrade = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuExp))).payload).rows.single()
            assertEquals(3L, costAfterUpgrade.quantity.scaled)
            assertEquals(20_000L, costAfterUpgrade.carryingValue.minor)

            // Post a NEW post-#549 released replacement on unmodified handlers -> captures and verifies witness on cold reopen!
            val srPost549 = id()
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.Dispatch(
                            srPost549, supplierId, receiptId, lineId, skuExp, wh1,
                            LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                            Quantity(each, 1, 0), money(10_000), lotId = lotOrig, reason = "Post-549 dispatch",
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalSupplierReturnCodec.command(
                        op(),
                        LocalSupplierReturnRequestV1.ReceiveReplacement(
                            srPost549, Revision(1), id(), wh1, Quantity(each, 1, 0),
                            LocalSupplierReplacementTermsV1.FREE_REPLACEMENT, money(0),
                            LocalSupplierReplacementDispositionV1.RELEASED,
                            lotId = lotPost549, expiresAt = post549Expiry, note = "Post-549 replacement with deadline witness",
                        ),
                    ),
                ),
            )
            f.reopen()
            val qtyFinal = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuExp))).payload).rows
            assertEquals(1L, qtyFinal.single { it.position.lotId == lotPr548 }.available.scaled)
            assertEquals(1L, qtyFinal.single { it.position.lotId == lotPost549 }.available.scaled)
            assertEquals(post549Expiry, qtyFinal.single { it.position.lotId == lotPost549 }.expiresAt)
        } finally {
            f.close()
        }
    }
}
