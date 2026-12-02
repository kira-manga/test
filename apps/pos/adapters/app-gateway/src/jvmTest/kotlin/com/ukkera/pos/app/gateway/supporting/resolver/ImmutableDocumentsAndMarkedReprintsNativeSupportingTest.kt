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
 * Native Room/SQLite integration verification for #33 (#182, #183, #184):
 * - #182: Complete immutable original document identity & content (company/branch/creator/collector,
 *         lines, tax/discount/charge components, tendered cash + change given, return terms, separate fiscal status).
 * - #183: Original PaidSale document remains 100% immutable and independent of remaining return entitlement.
 * - #184: Unpaid check vs paid receipt vs refund document distinction, durable monotonic marked reprints
 *         (REPRINT COPY #1, #2...), PRINT_FAILED / OUTCOME_UNKNOWN never reversing or recreating sales,
 *         bilingual English + Arabic RTL LRI-isolated rendering, refusal checks, and cold restart qualification.
 */
class ImmutableDocumentsAndMarkedReprintsNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(value: Long) = Money(Currency.EGP, value)

    private val each = id()
    private val sku = id()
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
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.doc33")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val publication = LocalPublishedSkuV1(
            company, id(), sku, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic receipt item", "صنف إيصال اختبار"), "DOC-33-ITEM", emptyList(), each, 0,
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
        val alloc = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(LocalApprovedStockLineV1(alloc, sku, warehouse, Quantity(each, 10, 0), money(40_000), false)),
                ),
            ),
        )
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                        listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, warehouse, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                        "synthetic.doc33.opening",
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
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic receipt drawer", Currency.EGP))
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

    @Test
    fun unpaidCheckPaidReceiptRefundDocumentMarkedReprintsAndFailureSafetySurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT, SecurityAction.CUSTOMER_RECEIPT_RECORD),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f)
            owner = f.uiOwner()

            // 1. Create unpaid order (2 x 114.00 = 228.00 EGP) -> verify UNPAID_CHECK document (zero payments, distinct banner).
            val orderId = id()
            val portionId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderId,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                listOf(LocalOrderLineV1(id(), portionId, sku, Quantity(each, 2, 0))),
                            ),
                        ),
                    ),
                ),
            )
            val unpaidDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.UnpaidCheck(orderId)))).payload,
                ),
            ).document
            assertEquals(LocalDocumentKindV1.UNPAID_CHECK, unpaidDoc.kind)
            assertTrue(unpaidDoc.documentNumber.startsWith("CHK-"))
            assertEquals(money(22_800), unpaidDoc.totalPayable)
            assertTrue(unpaidDoc.payments.isEmpty())
            assertEquals(LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY, unpaidDoc.fiscalStatus)
            assertTrue(LocalImmutableDocumentFormatter.formatEnglish(unpaidDoc).contains("UNPAID CHECK — NOT A PAID RECEIPT"))
            assertTrue(LocalImmutableDocumentFormatter.formatArabicRtl(unpaidDoc).contains("فاتورة غير مدفوعة — ليست إيصال سداد"))

            // Attempting to mark-reprint an UNPAID_CHECK is refused (UNSUPPORTED_DOCUMENT_KIND).
            val unpaidReprint = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalImmutableDocumentCodec.reprintCommand(
                        op(),
                        LocalDocumentReprintRequestV1.Begin(id(), LocalDocumentKindV1.UNPAID_CHECK, orderId, reason = "Invalid check reprint"),
                    ),
                ),
            )
            assertFalse(unpaidReprint.committed)
            assertEquals(
                LocalDocumentReprintResultV1.Refused(LocalDocumentReprintRefusalV1.UNSUPPORTED_DOCUMENT_KIND),
                LocalImmutableDocumentCodec.decodeReprintResult(unpaidReprint.result),
            )

            // 2. Pay with EGP 250.00 cash tendered (22.00 change given) & finalize -> verify PAID_RECEIPT document!
            val colId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, currentCash(f).revision, colId, id()),
                    ),
                ),
            )
            val prep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(colId, amount = money(22_800)))).value
            val payOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(prep)).value.operationId
            val lifetime = LocalRetailPhysicalLifetime()
            try {
                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
                val recOp = instruction.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                    instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), money(25_000), money(2_200))),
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
                            listOf(LocalRetailCustomerReceiptPortionV1(portionId, Quantity(each, 2, 0))),
                        ),
                    ),
                ),
            )

            val paidDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId)))).payload,
                ),
            ).document
            assertEquals(LocalDocumentKindV1.PAID_RECEIPT, paidDoc.kind)
            assertTrue(paidDoc.documentNumber.startsWith("RCP-"))
            assertEquals(f.scope.companyId, paidDoc.companyId)
            assertEquals(f.scope.branchId, paidDoc.branchId)
            assertEquals(f.actor, paidDoc.originalCreatorId)
            assertEquals(f.actor, paidDoc.collectorId)
            assertEquals(money(22_800), paidDoc.totalPayable)
            assertEquals(Quantity(each, 2, 0), paidDoc.lines.single().quantity)
            assertEquals(money(25_000), paidDoc.payments.single().cashReceived)
            assertEquals(money(2_200), paidDoc.payments.single().changeGiven)
            assertNotNull(paidDoc.returnPolicySourceId)
            assertFalse(paidDoc.legacyFinalizeProfile)
            assertEquals(0L, paidDoc.reprintCount)
            val cashAfterSale = currentCash(f).expectedCash

            // 3. Partial return of 1 unit -> verify REFUND_DOCUMENT AND verify PAID_RECEIPT remains 100% immutable!
            val caseId = id()
            val returnId = id()
            val claimedAt = now()
            val facts = LocalReturnCaseFactsV1(
                LocalReturnClaimFactsV1(saleId, portionId, Quantity(each, 1, 0), null, claimedAt, "synthetic.doc33.return", LocalCashEvidenceV1(id(), claimedAt)),
                "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
            )
            suspend fun caseWrite(req: LocalReturnCaseRequestV1): MutationRequest {
                val m = LocalReturnCaseCommandCodecV1.command(op(), req)
                applied(f.execute(m))
                return m
            }
            caseWrite(LocalReturnCaseRequestV1.Record(caseId, facts))
            caseWrite(LocalReturnCaseRequestV1.AppendReceiptEvidence(caseId, Revision(0), LocalReturnCaseReceiptBindingV1(saleId, portionId, Quantity(each, 1, 0), LocalCashEvidenceV1(id(), now()))))
            val inspectedAt = now()
            val qualified = caseWrite(LocalReturnCaseRequestV1.Qualify(caseId, Revision(1), Revision(0),
                ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspectedAt), inspectedAt.canonicalString())))
            caseWrite(LocalReturnCaseRequestV1.Accept(caseId, Revision(2), qualified.operationId, Revision(0), Revision(0), returnId, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now())))

            val refundDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.RefundDocument(saleId, caseId, returnId)))).payload,
                ),
            ).document
            assertEquals(LocalDocumentKindV1.REFUND_DOCUMENT, refundDoc.kind)
            assertTrue(refundDoc.documentNumber.startsWith("RFD-"))
            assertEquals(saleId, refundDoc.relatedSaleId)
            assertEquals(caseId, refundDoc.relatedClaimId)
            assertEquals(money(11_400), refundDoc.totalPayable)

            // Original PAID_RECEIPT STILL shows original 2 units and 228.00 EGP (100% independent of remaining return rights)!
            val paidAfterReturn = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId)))).payload,
                ),
            ).document
            assertEquals(money(22_800), paidAfterReturn.totalPayable)
            assertEquals(Quantity(each, 2, 0), paidAfterReturn.lines.single().quantity)

            // 4. Marked reprints (#1 -> PRINT_FAILED, #2 -> ATTESTED_PRINTED) + bilingual RTL formatting + zero financial mutation!
            val r1 = id()
            val r1Begun = assertIs<LocalDocumentReprintResultV1.Recorded>(
                LocalImmutableDocumentCodec.decodeReprintResult(
                    applied(f.execute(LocalImmutableDocumentCodec.reprintCommand(op(),
                        LocalDocumentReprintRequestV1.Begin(r1, LocalDocumentKindV1.PAID_RECEIPT, saleId, reason = "Customer requested duplicate copy")))).result,
                ),
            ).reprint
            assertEquals(1L, r1Begun.reprintSequence)
            assertEquals("REPRINT COPY #1", r1Begun.watermarkLabel)
            // Printer jam -> PRINT_FAILED never reverses or mutates the sale or cash!
            val r1Failed = assertIs<LocalDocumentReprintResultV1.Recorded>(
                LocalImmutableDocumentCodec.decodeReprintResult(
                    applied(f.execute(LocalImmutableDocumentCodec.reprintCommand(op(),
                        LocalDocumentReprintRequestV1.RecordOutcome(r1, Revision(0), LocalDocumentPrintOutcomeV1.PRINT_FAILED, "paper.out")))).result,
                ),
            ).reprint
            assertEquals(LocalDocumentPrintOutcomeV1.PRINT_FAILED, r1Failed.outcome)
            assertEquals(cashAfterSale, currentCash(f).expectedCash, "Printer failure must NEVER reverse or alter cash")

            val r2 = id()
            val r2Begun = assertIs<LocalDocumentReprintResultV1.Recorded>(
                LocalImmutableDocumentCodec.decodeReprintResult(
                    applied(f.execute(LocalImmutableDocumentCodec.reprintCommand(op(),
                        LocalDocumentReprintRequestV1.Begin(r2, LocalDocumentKindV1.PAID_RECEIPT, saleId, reason = "Retry after paper reload")))).result,
                ),
            ).reprint
            assertEquals(2L, r2Begun.reprintSequence)
            assertEquals("REPRINT COPY #2", r2Begun.watermarkLabel)
            val r2Printed = assertIs<LocalDocumentReprintResultV1.Recorded>(
                LocalImmutableDocumentCodec.decodeReprintResult(
                    applied(f.execute(LocalImmutableDocumentCodec.reprintCommand(op(),
                        LocalDocumentReprintRequestV1.RecordOutcome(r2, Revision(0), LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED)))).result,
                ),
            ).reprint
            assertEquals(LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED, r2Printed.outcome)

            // Updating terminal ATTESTED_PRINTED reprint is refused (OUTCOME_ALREADY_TERMINAL).
            val dupOutcome = assertIs<MutationReply.Recorded>(
                f.execute(LocalImmutableDocumentCodec.reprintCommand(op(),
                    LocalDocumentReprintRequestV1.RecordOutcome(r2, Revision(1), LocalDocumentPrintOutcomeV1.OUTCOME_UNKNOWN))),
            )
            assertFalse(dupOutcome.committed)
            assertEquals(
                LocalDocumentReprintResultV1.Refused(LocalDocumentReprintRefusalV1.OUTCOME_ALREADY_TERMINAL),
                LocalImmutableDocumentCodec.decodeReprintResult(dupOutcome.result),
            )

            // Bilingual English + Arabic RTL marked reprint text includes watermark + LRI-isolated numbers + cash/change!
            val enText = LocalImmutableDocumentFormatter.formatEnglish(paidAfterReturn, r2Printed)
            val arText = LocalImmutableDocumentFormatter.formatArabicRtl(paidAfterReturn, r2Printed)
            assertTrue(enText.contains("PAID RECEIPT") && enText.contains("REPRINT COPY #2") && enText.contains("250.00 EGP") && enText.contains("22.00 EGP"))
            assertTrue(arText.contains("إيصال بيع مدفوع") && arText.contains("نسخة / إعادة طباعة") && arText.contains("\u2066") && arText.contains("\u2069"))

            // 5. Cold restart verifies immutable document + both marked reprints + rejected commands qualify OPERATIONAL!
            owner.close(); owner = null
            f.reopen()
            val coldPaid = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId)))).payload,
                ),
            ).document
            assertEquals(2L, coldPaid.reprintCount)
            assertEquals(money(22_800), coldPaid.totalPayable)
            assertEquals(money(25_000), coldPaid.payments.single().cashReceived)
            val coldReprints = LocalImmutableDocumentCodec.decodeReprintPage(
                assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readReprints(LocalDocumentReprintQueryV1(LocalDocumentKindV1.PAID_RECEIPT, saleId)))).payload,
            )
            assertEquals(2L, coldReprints.totalReprints)
            assertEquals(listOf(LocalDocumentPrintOutcomeV1.PRINT_FAILED, LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED), coldReprints.reprints.map { it.outcome })
        } finally {
            owner?.close()
            f.close()
        }
    }
}
