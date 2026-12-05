package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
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
 * Native Room/SQLite integration verification for #85 (#214 / #215):
 * joins inspected return stock disposition (RELEASED + QUARANTINE) with original-tender
 * refund payout across both orderings, verifies quarantined goods are never sellable,
 * preserves closed drawers and unresolved physical refund attempts (RET-04), reconciles
 * branch reports, prevents double payout, and survives cold-restart native history admission.
 */
class ReturnDispositionRefundJoinNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(value: Long) = Money(Currency.EGP, value)

    private val each = id()
    private val sku = id()
    private val warehouse = id()
    private val drawer = id()
    private val cash = id()
    private val safe = id()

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

    private suspend fun setupBranch(f: FinancialResolverNativeFixture, initialQty: Long) {
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.ret85.join")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val publication = LocalPublishedSkuV1(
            company, id(), sku, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic return item", "صنف مرتجع اختبار"), "RET-85-ITEM", emptyList(), each, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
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
                publication.publicationId, sku, LocalConfigurationCodec.canonicalPublication(publication),
            ),
        ).readNativeCompanySku()

        suspend fun configure(request: LocalConfigurationRequestV1) =
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

        configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main warehouse", "المخزن الرئيسي"), true)))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))
        val basis = id()
        val allocation = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(LocalApprovedStockLineV1(allocation, sku, warehouse, Quantity(each, initialQty, 0), money(initialQty * 4_000L), false)),
                ),
            ),
        )
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), basis, Revision(0),
                        listOf(LocalStockItemVersion(sku, null)),
                        listOf(
                            LocalGoodsReceiptLine(
                                id(), allocation, id(), sku, warehouse,
                                Quantity(each, initialQty, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(initialQty * 4_000L),
                            ),
                        ),
                        "synthetic.ret85.opening",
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
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic return drawer", Currency.EGP))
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

    private suspend fun stage(owner: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(request)).value
        return assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(prepared)).value.operationId
    }

    private suspend fun awaitOriginal(owner: BranchUiSession, recording: OperationId) {
        withTimeout(90_000L) {
            while (true) {
                val reply = owner.retailPhysical.recover(recording)
                if (reply is LocalRetailPhysicalReply.Progress && reply.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) return@withTimeout
                delay(100)
            }
        }
    }

    private suspend fun completePaidSale(f: FinancialResolverNativeFixture, owner: BranchUiSession, quantity: Long): Pair<DomainId, DomainId> {
        val order = id()
        val portion = id()
        applied(
            f.execute(
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.CreateOrder(
                        order,
                        LocalOrderSelectionV1(
                            LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                            listOf(LocalOrderLineV1(id(), portion, sku, Quantity(each, quantity, 0))),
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
                    LocalCollectionStockRequestV2.Begin(order, Revision(0), cash, currentCash(f).revision, colId, id()),
                ),
            ),
        )
        val payOp = stage(owner, LocalRetailPhysicalRequest.Payment(colId))
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), instruction.display.amount, money(0))),
            )
            awaitOriginal(owner, recOp)
            val appOp = stage(owner, LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            assertEquals(
                LocalRetailDurableState.FINANCIALLY_APPLIED,
                assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(appOp)).value.state,
            )
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(payOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(appOp))
        } finally {
            lifetime.deny()
        }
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
        applied(
            f.execute(
                LocalRetailCustomerReceiptCodec.command(
                    op(),
                    LocalRetailCustomerReceiptRequestV1(
                        saleId, Revision(0), now(), "Africa/Cairo",
                        LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                        listOf(LocalRetailCustomerReceiptPortionV1(portion, Quantity(each, quantity, 0))),
                    ),
                ),
            ),
        )
        return saleId to portion
    }

    private suspend fun acceptReturnCase(
        f: FinancialResolverNativeFixture,
        saleId: DomainId,
        portionId: DomainId,
        quantity: Long,
        disposition: LocalReturnDispositionV1,
    ): Pair<DomainId, DomainId> {
        val caseId = id()
        val returnId = id()
        val claimedAt = now()
        val facts = LocalReturnCaseFactsV1(
            LocalReturnClaimFactsV1(saleId, portionId, Quantity(each, quantity, 0), null, claimedAt, "synthetic.ret85", LocalCashEvidenceV1(id(), claimedAt)),
            "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
        )
        suspend fun caseWrite(request: LocalReturnCaseRequestV1): MutationRequest {
            val m = LocalReturnCaseCommandCodecV1.command(op(), request)
            applied(f.execute(m))
            return m
        }
        caseWrite(LocalReturnCaseRequestV1.Record(caseId, facts))
        caseWrite(LocalReturnCaseRequestV1.AppendReceiptEvidence(caseId, Revision(0), LocalReturnCaseReceiptBindingV1(saleId, portionId, Quantity(each, quantity, 0), LocalCashEvidenceV1(id(), now()))))
        val inspectedAt = now()
        val qualified = caseWrite(
            LocalReturnCaseRequestV1.Qualify(
                caseId, Revision(1), Revision(0),
                ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspectedAt), inspectedAt.canonicalString()),
            ),
        )
        caseWrite(LocalReturnCaseRequestV1.Accept(caseId, Revision(2), qualified.operationId, Revision(0), Revision(0), returnId, disposition, LocalCashEvidenceV1(id(), now())))
        return caseId to returnId
    }

    private suspend fun readAccepted(f: FinancialResolverNativeFixture, saleId: DomainId, caseId: DomainId, returnId: DomainId): LocalAcceptedReturnViewV1 =
        assertIs<LocalReturnReadResultV1.AcceptedReturns>(
            LocalReturnReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalReturnReadCodec.request(LocalReturnQueryV1.Accepted(saleId, caseId, returnId)))).payload),
        ).returns.single()

    private suspend fun readReturnStock(f: FinancialResolverNativeFixture, saleId: DomainId, caseId: DomainId, returnId: DomainId): LocalReturnStockReadResultV1.Original =
        assertIs<LocalReturnStockReadResultV1.Original>(
            LocalReturnStockReadCodecV1.decode(assertIs<ReadReply.Data>(f.read(LocalReturnStockReadCodecV1.request(LocalReturnStockQueryV1(saleId, caseId, returnId)))).payload),
        )

    private suspend fun reportPage(f: FinancialResolverNativeFixture, section: LocalBranchReportSectionV1): LocalBranchReportResultV1.Page =
        assertIs<LocalBranchReportResultV1.Page>(
            LocalBranchReportReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalBranchReportReadCodec.request(LocalBranchReportQueryV1(section)))).payload),
        )

    private suspend fun payCashRefund(owner: BranchUiSession, saleId: DomainId, caseId: DomainId, returnId: DomainId, originalPaymentId: DomainId, unknownOnly: Boolean = false): OperationId {
        val refundOp = stage(owner, LocalRetailPhysicalRequest.Refund(saleId, caseId, returnId, originalPaymentId))
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(refundOp, lifetime)).value
            val recOp = instruction.display.recordingOperationId
            val obs = if (unknownOnly) LocalRetailObservation.Unknown(LocalRetailEvidence(id(), now()))
            else LocalRetailObservation.CashPaid(LocalRetailEvidence(id(), now()))
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(obs))
            awaitOriginal(owner, recOp)
            val appOp = stage(owner, LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            val expected = if (unknownOnly) LocalRetailDurableState.OBSERVATION_APPLIED_UNRESOLVED else LocalRetailDurableState.FINANCIALLY_APPLIED
            assertEquals(expected, assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(appOp)).value.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(refundOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(appOp))
            return recOp
        } finally {
            lifetime.deny()
        }
    }

    @Test
    fun inspectedDispositionBeforeRefundQuarantineNotSellableAndReconcilesThroughColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT,
                SecurityAction.CUSTOMER_RECEIPT_RECORD, SecurityAction.BRANCH_REPORT,
            ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f, initialQty = 2)
            owner = f.uiOwner()

            // Sell all 2 units (on-hand sellable becomes 0).
            val (saleId, portionId) = completePaidSale(f, owner, quantity = 2)
            val (caseId, returnId) = acceptReturnCase(f, saleId, portionId, quantity = 2, disposition = LocalReturnDispositionV1.INSPECTED_SELLABLE)

            // 1. Before disposition and before refund: PENDING_STOCK_AND_REFUND.
            val beforeBoth = readAccepted(f, saleId, caseId, returnId)
            assertEquals(LocalReturnStockStatusV1.PENDING, beforeBoth.stockDispositionStatus)
            assertEquals(LocalReturnCompletionStatusV1.PENDING_STOCK_AND_REFUND, beforeBoth.completionStatus)
            val reportBefore = reportPage(f, LocalBranchReportSectionV1.ACCEPTED_RETURNS).rows.single { it.id == returnId }
            assertEquals("PENDING", reportBefore.stockDispositionStatus)
            assertEquals("PENDING_STOCK_AND_REFUND", reportBefore.completionStatus)

            // 2. Post inspected disposition split across two postings: 1 RELEASED + 1 QUARANTINE.
            val stockBefore = readReturnStock(f, saleId, caseId, returnId)
            val allocId = stockBefore.allocations.single().allocationId
            applied(
                f.execute(
                    LocalReturnStockCodecV1.request(
                        op(),
                        LocalReturnStockRequestV1(
                            saleId = saleId, caseId = caseId, returnId = returnId,
                            expectedCaseRevision = stockBefore.caseRevision,
                            expectedDispositionRevision = stockBefore.dispositionRevision,
                            acceptedQuantity = stockBefore.acceptedQuantity,
                            expectedPostedQuantity = stockBefore.postedQuantity,
                            issueId = stockBefore.issueId,
                            expectedIssueRevision = stockBefore.issueRevision,
                            restorationId = id(),
                            selections = listOf(LocalReturnStockSelectionV1(allocId, Quantity(each, 1, 0), LocalReturnStockCustodyV1.RELEASED)),
                            inspectionEvidence = LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            val afterPartialStock = readAccepted(f, saleId, caseId, returnId)
            assertEquals(LocalReturnStockStatusV1.PARTIALLY_POSTED, afterPartialStock.stockDispositionStatus)
            assertEquals(LocalReturnCompletionStatusV1.PENDING_STOCK_AND_REFUND, afterPartialStock.completionStatus)

            val stockMid = readReturnStock(f, saleId, caseId, returnId)
            applied(
                f.execute(
                    LocalReturnStockCodecV1.request(
                        op(),
                        LocalReturnStockRequestV1(
                            saleId = saleId, caseId = caseId, returnId = returnId,
                            expectedCaseRevision = stockMid.caseRevision,
                            expectedDispositionRevision = stockMid.dispositionRevision,
                            acceptedQuantity = stockMid.acceptedQuantity,
                            expectedPostedQuantity = stockMid.postedQuantity,
                            issueId = stockMid.issueId,
                            expectedIssueRevision = stockMid.issueRevision,
                            restorationId = id(),
                            selections = listOf(LocalReturnStockSelectionV1(allocId, Quantity(each, 1, 0), LocalReturnStockCustodyV1.QUARANTINE)),
                            inspectionEvidence = LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            val afterFullStock = readAccepted(f, saleId, caseId, returnId)
            assertEquals(LocalReturnStockStatusV1.POSTED, afterFullStock.stockDispositionStatus)
            assertEquals(LocalReturnCompletionStatusV1.STOCK_POSTED_REFUND_PENDING, afterFullStock.completionStatus)
            val reportAfterStock = reportPage(f, LocalBranchReportSectionV1.ACCEPTED_RETURNS).rows.single { it.id == returnId }
            assertEquals("POSTED", reportAfterStock.stockDispositionStatus)
            assertEquals("STOCK_POSTED_REFUND_PENDING", reportAfterStock.completionStatus)

            // 3. Quarantined unit is NEVER sellable: attempting to reserve/begin a 2-unit order fails (only 1 RELEASED exists).
            val testOrder = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            testOrder,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 2, 0))),
                            ),
                        ),
                    ),
                ),
            )
            val overReserve = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(testOrder, Revision(0), cash, currentCash(f).revision, id(), id()),
                    ),
                ),
            )
            assertFalse(overReserve.committed, "Quarantined stock must not be allocatable for sale")

            // 4. Record original-tender cash refund payout -> joined completion transitions to COMPLETE.
            val origPaymentId = afterFullStock.obligations.single().originalPaymentId
            payCashRefund(owner, saleId, caseId, returnId, origPaymentId)
            val afterBoth = readAccepted(f, saleId, caseId, returnId)
            assertEquals("SETTLED", afterBoth.status)
            assertEquals(money(0), afterBoth.due)
            assertEquals(LocalReturnStockStatusV1.POSTED, afterBoth.stockDispositionStatus)
            assertEquals(LocalReturnCompletionStatusV1.COMPLETE, afterBoth.completionStatus)
            val reportComplete = reportPage(f, LocalBranchReportSectionV1.ACCEPTED_RETURNS).rows.single { it.id == returnId }
            assertEquals("SETTLED", reportComplete.status)
            assertEquals("POSTED", reportComplete.stockDispositionStatus)
            assertEquals("COMPLETE", reportComplete.completionStatus)

            // 5. No double payout: preparing a second refund on the settled obligation is refused.
            val secondRefund = owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Refund(saleId, caseId, returnId, origPaymentId))
            assertFalse(secondRefund is LocalRetailPhysicalReply.Prepared, "Double refund must be refused")

            // 6. Cold-restart native history admission preserves exact COMPLETE state.
            owner.close(); owner = null
            f.reopen()
            val afterReopen = readAccepted(f, saleId, caseId, returnId)
            assertEquals(LocalReturnCompletionStatusV1.COMPLETE, afterReopen.completionStatus)
            assertEquals(LocalReturnStockStatusV1.POSTED, afterReopen.stockDispositionStatus)
            assertEquals("SETTLED", afterReopen.status)
        } finally {
            owner?.close()
            f.close()
        }
    }

    @Test
    fun refundBeforeDispositionPreservesDrawerAndReconcilesThroughColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT,
                SecurityAction.CUSTOMER_RECEIPT_RECORD, SecurityAction.BRANCH_REPORT,
            ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f, initialQty = 1)
            owner = f.uiOwner()

            val (sale1, portion1) = completePaidSale(f, owner, quantity = 1)
            val (case1, return1) = acceptReturnCase(f, sale1, portion1, quantity = 1, disposition = LocalReturnDispositionV1.QUARANTINE)

            // Pay refund for return1 BEFORE stock disposition.
            val origPay1 = readAccepted(f, sale1, case1, return1).obligations.single().originalPaymentId
            payCashRefund(owner, sale1, case1, return1, origPay1)
            val afterRefund1 = readAccepted(f, sale1, case1, return1)
            assertEquals("SETTLED", afterRefund1.status)
            assertEquals(LocalReturnStockStatusV1.PENDING, afterRefund1.stockDispositionStatus)
            assertEquals(LocalReturnCompletionStatusV1.REFUND_SETTLED_STOCK_PENDING, afterRefund1.completionStatus)

            // Capture cash totals, then post QUARANTINE disposition on return1 and verify cash totals are untouched.
            val cashBeforeDisposition = currentCash(f)
            val stock1 = readReturnStock(f, sale1, case1, return1)
            applied(
                f.execute(
                    LocalReturnStockCodecV1.request(
                        op(),
                        LocalReturnStockRequestV1(
                            saleId = sale1, caseId = case1, returnId = return1,
                            expectedCaseRevision = stock1.caseRevision,
                            expectedDispositionRevision = stock1.dispositionRevision,
                            acceptedQuantity = stock1.acceptedQuantity,
                            expectedPostedQuantity = stock1.postedQuantity,
                            issueId = stock1.issueId,
                            expectedIssueRevision = stock1.issueRevision,
                            restorationId = id(),
                            selections = listOf(LocalReturnStockSelectionV1(stock1.allocations.single().allocationId, Quantity(each, 1, 0), LocalReturnStockCustodyV1.QUARANTINE)),
                            inspectionEvidence = LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            val cashAfterDisposition = currentCash(f)
            assertEquals(cashBeforeDisposition.expectedCash, cashAfterDisposition.expectedCash)
            assertEquals(cashBeforeDisposition.refunds, cashAfterDisposition.refunds)
            assertEquals(cashBeforeDisposition.reservedCashOut, cashAfterDisposition.reservedCashOut)
            val complete1 = readAccepted(f, sale1, case1, return1)
            assertEquals(LocalReturnCompletionStatusV1.COMPLETE, complete1.completionStatus)
            assertEquals(LocalReturnStockStatusV1.POSTED, complete1.stockDispositionStatus)

            owner.close(); owner = null
            f.reopen()
            assertEquals(LocalReturnCompletionStatusV1.COMPLETE, readAccepted(f, sale1, case1, return1).completionStatus)
        } finally {
            owner?.close()
            f.close()
        }
    }

    @Test
    fun unknownRefundWithPostedDispositionStaysIncompleteThroughColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT,
                SecurityAction.CUSTOMER_RECEIPT_RECORD, SecurityAction.BRANCH_REPORT,
            ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f, initialQty = 1)
            owner = f.uiOwner()

            val (sale2, portion2) = completePaidSale(f, owner, quantity = 1)
            val (case2, return2) = acceptReturnCase(f, sale2, portion2, quantity = 1, disposition = LocalReturnDispositionV1.QUARANTINE)

            // Start an UNKNOWN refund attempt on return2 (RET-04) and post full stock disposition on return2.
            val origPay2 = readAccepted(f, sale2, case2, return2).obligations.single().originalPaymentId
            payCashRefund(owner, sale2, case2, return2, origPay2, unknownOnly = true)
            val stock2 = readReturnStock(f, sale2, case2, return2)
            applied(
                f.execute(
                    LocalReturnStockCodecV1.request(
                        op(),
                        LocalReturnStockRequestV1(
                            saleId = sale2, caseId = case2, returnId = return2,
                            expectedCaseRevision = stock2.caseRevision,
                            expectedDispositionRevision = stock2.dispositionRevision,
                            acceptedQuantity = stock2.acceptedQuantity,
                            expectedPostedQuantity = stock2.postedQuantity,
                            issueId = stock2.issueId,
                            expectedIssueRevision = stock2.issueRevision,
                            restorationId = id(),
                            selections = listOf(LocalReturnStockSelectionV1(stock2.allocations.single().allocationId, Quantity(each, 1, 0), LocalReturnStockCustodyV1.QUARANTINE)),
                            inspectionEvidence = LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            // return2 has POSTED stock + UNKNOWN refund -> must stay STOCK_POSTED_REFUND_PENDING (NOT COMPLETE!).
            val view2 = readAccepted(f, sale2, case2, return2)
            assertEquals("OUTCOME_UNKNOWN", view2.status)
            assertEquals(LocalReturnStockStatusV1.POSTED, view2.stockDispositionStatus)
            assertEquals(LocalReturnCompletionStatusV1.STOCK_POSTED_REFUND_PENDING, view2.completionStatus)
            val rep2 = reportPage(f, LocalBranchReportSectionV1.ACCEPTED_RETURNS).rows.single { it.id == return2 }
            assertEquals("OUTCOME_UNKNOWN", rep2.status)
            assertEquals(1, rep2.pendingCount)
            assertEquals("POSTED", rep2.stockDispositionStatus)
            assertEquals("STOCK_POSTED_REFUND_PENDING", rep2.completionStatus)

            owner.close(); owner = null
            f.reopen()
            assertEquals(LocalReturnCompletionStatusV1.STOCK_POSTED_REFUND_PENDING, readAccepted(f, sale2, case2, return2).completionStatus)
        } finally {
            owner?.close()
            f.close()
        }
    }
}
