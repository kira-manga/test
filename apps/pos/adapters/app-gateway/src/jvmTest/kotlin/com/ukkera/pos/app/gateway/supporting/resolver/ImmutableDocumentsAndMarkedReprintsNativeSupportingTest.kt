package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.FoodCollectionStatus
import com.ukkera.pos.sales.FoodStationDeliveryMode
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
    private val productId = id()
    private val sizeAxis = id()
    private val colorAxis = id()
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
            company, id(), sku, productId, Revision(1), Revision(1),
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
            productDefinition = LocalPublishedProductV1(
                productId,
                Revision(0),
                LocalNamesV1("Synthetic cotton shirt", "قميص قطني اختبار"),
                emptyList(),
                listOf(
                    LocalVariantAxisV1(sizeAxis, Code.exact("Size"), listOf(Code.exact("Large"), Code.exact("Small"))),
                    LocalVariantAxisV1(colorAxis, Code.exact("Color"), listOf(Code.exact("Navy"))),
                ),
                emptyList(),
                LocalProductStatusV1.ACTIVE,
            ),
            variantValues = listOf(
                LocalVariantValueV1(sizeAxis, Code.exact("Large")),
                LocalVariantValueV1(colorAxis, Code.exact("Navy")),
            ),
            returnPromise = LocalRetailReturnPromiseV1(
                id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                "وعد إرجاع اختبار",
                changeOfMindReceiptWindowDays = 14,
                defectiveReceiptWindowDays = 30,
                defectiveResolutionDays = 7,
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
            f.enrollSupervisor()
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

    /**
     * #464 / #183 / #33: Qualifies a genuine older-profile `LocalCollectionRequestV1.Finalize`
     * receipt source (`legacyFinalizeProfile == true`, `priceSourceReference == null`,
     * `returnPolicySourceReference == null`) independently of the normalized V2 Finalize control
     * and independently of remaining return entitlement, including marked reprint and cold reopen.
     */
    @Test
    fun legacyFinalizeReceiptSourceQualifiesIndependentlyOfEntitlementChangesAndColdReopen(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.CATALOG_READ,
                SecurityAction.RETURN_CLAIM,
                SecurityAction.RETURN_ACCEPT,
            ),
        )
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val legacySku = id()
            val legacyWarehouse = id()
            val legacyDrawer = id()
            val legacyCash = id()

            val publication = LocalPublishedSkuV1(
                company, id(), legacySku, id(), Revision(1), Revision(1),
                LocalNamesV1("Synthetic legacy finalize item", "صنف إقفال قديم اختبار"), "LEG-FIN-464", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "0"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publication.publicationId, legacySku, LocalConfigurationCodec.canonicalPublication(publication),
                ),
            ).readNativeCompanySku()

            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(legacyWarehouse, LocalNamesV1("Legacy warehouse", "مخزن قديم"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, legacyWarehouse, true)))
            val basis = id()
            val alloc = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(alloc, legacySku, legacyWarehouse, Quantity(each, 12, 0), money(48_000), false)),
                    ),
                ),
            )
            // Genuine legacy stock opening (stock.opening.post/1) + legacy order + legacy collection Finalize (sales.collection.write/1).
            applied(
                f.execute(
                    LocalStockCommands.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0), listOf(LocalStockItemVersion(legacySku, null)),
                            listOf(LocalGoodsReceiptLine(id(), alloc, id(), legacySku, legacyWarehouse, Quantity(each, 12, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(48_000))),
                            "synthetic.doc464.opening",
                        ),
                    ),
                ),
            )
            suspend fun cashCmd(req: LocalCashRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(req))))
            cashCmd(LocalCashRequestV1.ConfigureDrawer(legacyDrawer, "Legacy drawer", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
            cashCmd(LocalCashRequestV1.Open(legacyCash, legacyDrawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(50_000), LocalCashEvidenceV1(id(), now())))

            val legacyOrderId = id()
            val legacyPortionId = id()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSalesStoreProfile.ORDER_COMMAND,
                        LocalOrderCommandCodec.encode(
                            LocalOrderRequestV1.Create(
                                legacyOrderId,
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                    listOf(LocalOrderLineV1(id(), legacyPortionId, legacySku, Quantity(each, 2, 0))),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val legacyCollectionId = id()
            val legacyReservationId = id()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSalesStoreProfile.COLLECTION_COMMAND,
                        LocalCollectionCommandCodec.encode(
                            LocalCollectionRequestV1.Begin(
                                legacyOrderId, Revision(0), legacyCash, Revision(0),
                                legacyCollectionId, legacyReservationId,
                                listOf(LocalSalesStockRevisionV1(legacySku, Revision(1))),
                            ),
                        ),
                    ),
                ),
            )
            val legacySaleId = id()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSalesStoreProfile.COLLECTION_COMMAND,
                        LocalCollectionCommandCodec.encode(
                            LocalCollectionRequestV1.Finalize(
                                legacyCollectionId, Revision(0), Revision(1), Revision(0), Revision(1),
                                listOf(LocalSalesStockRevisionV1(legacySku, Revision(2))),
                                legacySaleId, id(),
                            ),
                        ),
                    ),
                ),
            )

            // 1. Read immutable PAID_RECEIPT from the genuine older-profile Finalize source.
            val legacyPaidBeforeReturn = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(legacySaleId)))).payload,
                ),
            ).document
            assertEquals(LocalDocumentKindV1.PAID_RECEIPT, legacyPaidBeforeReturn.kind)
            assertTrue(legacyPaidBeforeReturn.legacyFinalizeProfile, "Older-profile Finalize must be distinguished via legacyFinalizeProfile=true")
            assertNull(legacyPaidBeforeReturn.returnPolicySourceId)
            assertTrue(legacyPaidBeforeReturn.documentNumber.startsWith("RCP-"))
            assertEquals(f.scope.companyId, legacyPaidBeforeReturn.companyId)
            assertEquals(f.scope.branchId, legacyPaidBeforeReturn.branchId)
            assertEquals(f.actor, legacyPaidBeforeReturn.originalCreatorId)
            assertEquals(f.actor, legacyPaidBeforeReturn.collectorId)
            assertEquals(legacyCash, legacyPaidBeforeReturn.cashSessionId)
            assertEquals(legacyOrderId, legacyPaidBeforeReturn.relatedOrderId)
            assertEquals(legacySaleId, legacyPaidBeforeReturn.relatedSaleId)
            assertEquals(money(0), legacyPaidBeforeReturn.totalPayable)
            assertEquals(Quantity(each, 2, 0), legacyPaidBeforeReturn.lines.single().quantity)
            assertEquals(0L, legacyPaidBeforeReturn.reprintCount)

            // 2. Record a genuine legacy return claim intake (LocalReturnRequestV1.RecordClaim) and
            // activate a later branch return-rights policy AFTER the older-profile sale finalized:
            // the older-profile receipt must remain 100% immutable (legacyFinalizeProfile=true,
            // returnPolicySourceId=null), and RefundDocument must return NotAvailable (no fabricated refund).
            val legacyClaimId = id()
            val claimedAt = now()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalSalesStoreProfile.RETURN_COMMAND,
                        LocalReturnCommandCodec.encode(
                            LocalReturnRequestV1.RecordClaim(
                                legacyClaimId,
                                LocalReturnClaimFactsV1(
                                    legacySaleId, legacyPortionId, Quantity(each, 1, 0), claimedAt, claimedAt,
                                    "synthetic.doc464.legacy.return", LocalCashEvidenceV1(id(), claimedAt),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            val laterRights = LocalPublishedReturnRightsPolicy(
                company, id(), id(), Revision(1), "EG",
                "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
                listOf(LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
                "Later branch policy after legacy finalize", "سياسة لاحقة بعد الإقفال القديم",
            )
            val signedLaterRights = publish(f, laterRights.toNativeCompanyReturnRightsProposal()).readNativeCompanyReturnRightsPolicy()
            applied(
                f.execute(
                    LocalReturnRightsActivationCodecV1.activate(
                        op(),
                        LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(signedLaterRights)),
                    ),
                ),
            )

            // Immutable older-profile PAID_RECEIPT remains 100% unchanged after claim intake and later policy activation!
            val legacyPaidAfterReturn = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(legacySaleId)))).payload,
                ),
            ).document
            assertEquals(legacyPaidBeforeReturn.copy(observedAt = legacyPaidAfterReturn.observedAt), legacyPaidAfterReturn)
            assertTrue(legacyPaidAfterReturn.legacyFinalizeProfile)
            assertNull(legacyPaidAfterReturn.returnPolicySourceId)
            assertEquals(Quantity(each, 2, 0), legacyPaidAfterReturn.lines.single().quantity)

            // Unaccepted/unbound claim never fabricates a REFUND_DOCUMENT.
            assertEquals(
                LocalImmutableDocumentReadResultV1.NotAvailable,
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.RefundDocument(legacySaleId, legacyClaimId, id())))).payload,
                ),
            )

            // 3. Marked reprint on the older-profile receipt + bilingual English/Arabic RTL formatting.
            val reprintId = id()
            val reprintBegun = assertIs<LocalDocumentReprintResultV1.Recorded>(
                LocalImmutableDocumentCodec.decodeReprintResult(
                    applied(f.execute(LocalImmutableDocumentCodec.reprintCommand(op(),
                        LocalDocumentReprintRequestV1.Begin(reprintId, LocalDocumentKindV1.PAID_RECEIPT, legacySaleId, reason = "Legacy receipt duplicate copy")))).result,
                ),
            ).reprint
            assertEquals(1L, reprintBegun.reprintSequence)
            val reprintPrinted = assertIs<LocalDocumentReprintResultV1.Recorded>(
                LocalImmutableDocumentCodec.decodeReprintResult(
                    applied(f.execute(LocalImmutableDocumentCodec.reprintCommand(op(),
                        LocalDocumentReprintRequestV1.RecordOutcome(reprintId, Revision(0), LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED)))).result,
                ),
            ).reprint
            assertEquals(LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED, reprintPrinted.outcome)
            val enText = LocalImmutableDocumentFormatter.formatEnglish(legacyPaidAfterReturn, reprintPrinted)
            val arText = LocalImmutableDocumentFormatter.formatArabicRtl(legacyPaidAfterReturn, reprintPrinted)
            assertTrue(enText.contains("PAID RECEIPT") && enText.contains("REPRINT COPY #1"))
            assertTrue(arText.contains("إيصال بيع مدفوع") && arText.contains("نسخة / إعادة طباعة"))

            // 4. Cold reopen verifies the entire older-profile Finalize + legacy claim intake + later policy + reprint history qualifies OPERATIONAL!
            f.reopen()
            val coldLegacyPaid = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(legacySaleId)))).payload,
                ),
            ).document
            assertTrue(coldLegacyPaid.legacyFinalizeProfile)
            assertNull(coldLegacyPaid.returnPolicySourceId)
            assertEquals(1L, coldLegacyPaid.reprintCount)
            assertEquals(Quantity(each, 2, 0), coldLegacyPaid.lines.single().quantity)
            assertEquals(legacyPaidBeforeReturn.copy(reprintCount = 1L, observedAt = coldLegacyPaid.observedAt), coldLegacyPaid)
        } finally {
            f.close()
        }
    }

    @Test
    fun ordinaryEmployeeGatewayWorkflowDisplaysBilingualOriginalAndMarkedReprints(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT, SecurityAction.CUSTOMER_RECEIPT_RECORD),
            extraSupervisorActions = setOf(SecurityAction.ORDER_READ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            f.enrollSupervisor()
            setupBranch(f)
            owner = f.uiOwner()

            // 1. Create an unpaid order owned by f.actor and view it via ordinary employee workflow (no direct formatter calls).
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

            val orderPage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId))),
            ).page
            val unpaidLink = assertNotNull(
                orderPage.records.firstOrNull { it.reference.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK && it.reference.id == orderId },
                "Open order page must link to immutable unpaid check preview",
            )
            val unpaidPage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = unpaidLink.reference)),
            ).page
            val unpaidRecord = unpaidPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK }
            val unpaidRendered = unpaidRecord.values.first { it.label.english == "Rendered immutable document" }.value
            assertTrue(unpaidRendered.english.contains("UNPAID CHECK — NOT A PAID RECEIPT"), unpaidRendered.english)
            assertTrue(unpaidRendered.arabic.contains("فاتورة غير مدفوعة — ليست إيصال سداد"), unpaidRendered.arabic)
            assertTrue(unpaidPage.forms.none { it.action == LocalAction.DOCUMENT_REPRINT_BEGIN })

            // Cross-owner actor with OWN_ONLY ORDER_READ (and no RETURN_RECEIPT_LOOKUP) gets NotAvailable on another owner's unpaid check.
            val supervisorCreds = f.supervisorCredentials()
            val crossOwnerUnpaid = assertIs<LocalImmutableDocumentReadResultV1.NotAvailable>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(
                        f.readAs(supervisorCreds, LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.UnpaidCheck(orderId))),
                    ).payload,
                ),
            )
            assertEquals(LocalImmutableDocumentReadResultV1.NotAvailable, crossOwnerUnpaid)

            // 2. Collect cash payment & finalize sale.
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

            // 3. Open sale:<saleId> through ordinary employee workflow -> follow IMMUTABLE_DOCUMENT link -> inspect displayed bilingual original!
            val salePage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, search = "sale:${saleId.value}")),
            ).page
            val receiptLink = assertNotNull(
                salePage.records.firstOrNull { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT && it.reference.id == saleId },
                "Paid sale page must link to immutable paid receipt & marked reprints",
            )
            val docPage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = receiptLink.reference)),
            ).page
            val origRecord = docPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT }
            val origRendered = origRecord.values.first { it.label.english == "Rendered immutable document" }.value
            assertTrue(origRendered.english.contains("PAID RECEIPT"), origRendered.english)
            assertTrue(origRendered.english.contains("Creator: ${f.actor.value}"), origRendered.english)
            assertTrue(origRendered.english.contains("Collector: ${f.actor.value}"), origRendered.english)
            assertTrue(origRendered.english.contains("Line ${portionId.value} — Synthetic cotton shirt Synthetic receipt item [DOC-33-ITEM]: qty"), origRendered.english)
            assertTrue(origRendered.english.contains("EA"), origRendered.english)
            assertTrue(origRendered.english.contains("Variant: Size=Large, Color=Navy"), origRendered.english)
            assertTrue(origRendered.english.contains("Terms [SYNTHETIC]: Synthetic 14 day promise"), origRendered.english)
            assertTrue(origRendered.english.contains("Change-of-mind: 14d | Defective: 30d | Resolution: 7d"), origRendered.english)
            assertTrue(origRendered.english.contains("200.00"), origRendered.english)
            assertTrue(origRendered.english.contains("28.00"), origRendered.english)
            assertTrue(origRendered.english.contains("228.00"), origRendered.english)
            assertTrue(origRendered.arabic.contains("إيصال بيع مدفوع"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("المنشئ الأصلي: \u2066${f.actor.value}\u2069"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("المحصّل: \u2066${f.actor.value}\u2069"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("بند \u2066${portionId.value}\u2069 — قميص قطني اختبار صنف إيصال اختبار [\u2066DOC-33-ITEM\u2069]"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("المتغيرات: \u2066Size\u2069=\u2066Large\u2069، \u2066Color\u2069=\u2066Navy\u2069"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("الشروط (\u2066SYNTHETIC\u2069): وعد إرجاع اختبار"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("مهلة الاسترجاع: \u206614\u2069 يوم"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("200.00") && origRendered.arabic.contains("28.00") && origRendered.arabic.contains("228.00"), origRendered.arabic)
            assertTrue(origRendered.arabic.contains("\u2066") && origRendered.arabic.contains("\u2069"), "Arabic RTL receipt must use LRI/PDI isolates")
            assertTrue(docPage.forms.any { it.action == LocalAction.DOCUMENT_REPRINT_BEGIN })

            // 3b. Install a LATER catalog revision with mutated item name & terms and prove the immutable
            //     receipt STILL renders the exact original item, variant, and terms (never mutable current catalog).
            val laterPub = LocalPublishedSkuV1(
                CompanyScope(f.scope.organizationId, f.scope.companyId),
                id(), sku, productId, Revision(2), Revision(2),
                LocalNamesV1("Mutated later item", "صنف معدل لاحقًا"), "DOC-33-ITEM", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(2), null, 0, Quantity(each, 1, 0), effectiveFrom = UtcInstant.parseCanonical("2026-10-23T12:00:00Z"),
                        unitPrice = UnitPrice.parse(Currency.EGP, "150"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                productDefinition = LocalPublishedProductV1(
                    productId,
                    Revision(1),
                    LocalNamesV1("Mutated later product", "منتج معدل لاحقًا"),
                    emptyList(),
                    listOf(
                        LocalVariantAxisV1(sizeAxis, Code.exact("Size"), listOf(Code.exact("Large"), Code.exact("Small"))),
                        LocalVariantAxisV1(colorAxis, Code.exact("Color"), listOf(Code.exact("Navy"))),
                    ),
                    emptyList(),
                    LocalProductStatusV1.ACTIVE,
                ),
                variantValues = listOf(
                    LocalVariantValueV1(sizeAxis, Code.exact("Large")),
                    LocalVariantValueV1(colorAxis, Code.exact("Navy")),
                ),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(2), "SYNTHETIC", "Mutated later terms",
                    "شروط معدلة لاحقًا",
                    changeOfMindReceiptWindowDays = 21,
                ),
            )
            val signedLater = publish(
                f,
                CompanyBusinessPublicationProposal(
                    CompanyScope(f.scope.organizationId, f.scope.companyId),
                    CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    laterPub.publicationId, sku, LocalConfigurationCodec.canonicalPublication(laterPub),
                ),
            ).readNativeCompanySku()
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedLater)))))

            val docAfterCatalogEdit = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = receiptLink.reference)),
            ).page
            val origAfterCatalogEdit = docAfterCatalogEdit.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT }
                .values.first { it.label.english == "Rendered immutable document" }.value
            assertTrue(origAfterCatalogEdit.english.contains("Synthetic receipt item") && !origAfterCatalogEdit.english.contains("Mutated later"), origAfterCatalogEdit.english)
            assertTrue(origAfterCatalogEdit.english.contains("Variant: Size=Large, Color=Navy"), origAfterCatalogEdit.english)
            assertTrue(origAfterCatalogEdit.english.contains("Synthetic 14 day promise"), origAfterCatalogEdit.english)
            assertTrue(origAfterCatalogEdit.arabic.contains("صنف إيصال اختبار") && !origAfterCatalogEdit.arabic.contains("معدل لاحقًا"), origAfterCatalogEdit.arabic)
            assertTrue(origAfterCatalogEdit.arabic.contains("وعد إرجاع اختبار"), origAfterCatalogEdit.arabic)

            // 4. Issue marked reprint #1 through ordinary employee workflow and record PRINT_FAILED.
            val reprint1Id = id()
            val begin1Op = op()
            val begin1Staged = assertIs<LocalStageResult.Staged>(
                owner.workflows.stage(
                    LocalCommandIntent(
                        operationId = begin1Op,
                        action = LocalAction.DOCUMENT_REPRINT_BEGIN,
                        formVersion = 1,
                        reference = origRecord.reference,
                        values = listOf(
                            LocalScalarInput(LocalField.REPRINT_ID, LocalScalarValue.Identifier(reprint1Id)),
                            LocalScalarInput(LocalField.DOCUMENT_KIND, LocalScalarValue.Choice(LocalDocumentKindV1.PAID_RECEIPT.name)),
                            LocalScalarInput(LocalField.DOCUMENT_ID, LocalScalarValue.Identifier(saleId)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Customer requested duplicate")),
                        ),
                    ),
                ),
            )
            val begin1Recorded = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(begin1Staged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, begin1Recorded.decision, begin1Recorded.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(begin1Staged.operation.operationId))

            val openReprintPage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = receiptLink.reference)),
            ).page
            assertTrue(openReprintPage.forms.any { it.action == LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME })
            val outcome1Staged = assertIs<LocalStageResult.Staged>(
                owner.workflows.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.DOCUMENT_REPRINT_RECORD_OUTCOME,
                        formVersion = 1,
                        reference = LocalRecordReference(LocalRecordKind.DOCUMENT_REPRINT, reprint1Id, Revision(0), saleId),
                        values = listOf(
                            LocalScalarInput(LocalField.REPRINT_ID, LocalScalarValue.Identifier(reprint1Id)),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.PRINT_OUTCOME, LocalScalarValue.Choice(LocalDocumentPrintOutcomeV1.PRINT_FAILED.name)),
                            LocalScalarInput(LocalField.DIAGNOSTIC_CODE, LocalScalarValue.Text("PAPER_OUT")),
                        ),
                    ),
                ),
            )
            val outcome1Recorded = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(outcome1Staged.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, outcome1Recorded.decision, outcome1Recorded.message.english)
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(outcome1Staged.operation.operationId))

            val afterReprint1Page = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = receiptLink.reference)),
            ).page
            val reprint1Rec = afterReprint1Page.records.single { it.reference.kind == LocalRecordKind.DOCUMENT_REPRINT && it.reference.id == reprint1Id }
            val reprint1Rendered = reprint1Rec.values.first { it.label.english == "Rendered marked reprint" }.value
            assertTrue(reprint1Rendered.english.contains("REPRINT COPY #1"), reprint1Rendered.english)
            assertTrue(reprint1Rendered.english.contains("Creator: ${f.actor.value}") && reprint1Rendered.english.contains("Collector: ${f.actor.value}"), reprint1Rendered.english)
            assertTrue(reprint1Rendered.english.contains("Line ${portionId.value} — Synthetic cotton shirt Synthetic receipt item [DOC-33-ITEM]: qty"), reprint1Rendered.english)
            assertTrue(reprint1Rendered.english.contains("Variant: Size=Large, Color=Navy"), reprint1Rendered.english)
            assertTrue(reprint1Rendered.english.contains("Terms [SYNTHETIC]: Synthetic 14 day promise"), reprint1Rendered.english)
            assertTrue(reprint1Rendered.english.contains("200.00") && reprint1Rendered.english.contains("28.00"), reprint1Rendered.english)
            assertTrue(reprint1Rendered.arabic.contains("نسخة / إعادة طباعة"), reprint1Rendered.arabic)
            assertTrue(reprint1Rendered.arabic.contains("بند \u2066${portionId.value}\u2069 — قميص قطني اختبار صنف إيصال اختبار"), reprint1Rendered.arabic)
            assertTrue(reprint1Rendered.arabic.contains("المتغيرات: \u2066Size\u2069=\u2066Large\u2069، \u2066Color\u2069=\u2066Navy\u2069"), reprint1Rendered.arabic)
            assertTrue(reprint1Rendered.arabic.contains("الشروط (\u2066SYNTHETIC\u2069): وعد إرجاع اختبار"), reprint1Rendered.arabic)
            assertTrue(reprint1Rendered.arabic.contains("28.00"), reprint1Rendered.arabic)
            assertEquals("PRINT_FAILED", reprint1Rec.values.first { it.label.english == "Print outcome" }.value.english)

            // 4b. Issue 199 more marked reprints (total 200 reprints) using 128-char 3-byte UTF-8 reasons
            //     (200 * 384 bytes = 76,800 bytes of reasons alone > 65,536-byte wire ceiling) and prove
            //     Master-side pagination keeps page 1 and the original accessible and walks all 200 copies cleanly.
            val longThreeBytePrefix = "€".repeat(123) // 123 * 3 = 369 UTF-8 bytes + " #NNN" (5 bytes) = 374 bytes/reason -> >74 KiB total
            for (seq in 2..200) {
                val reason = "$longThreeBytePrefix #${seq.toString().padStart(3, '0')}"
                assertEquals(128, reason.length)
                applied(
                    f.execute(
                        LocalImmutableDocumentCodec.reprintCommand(
                            op(),
                            LocalDocumentReprintRequestV1.Begin(
                                reprintId = id(),
                                documentKind = LocalDocumentKindV1.PAID_RECEIPT,
                                documentId = saleId,
                                reason = reason,
                            ),
                        ),
                    ),
                )
            }
            val collectedReprintIds = linkedSetOf<DomainId>()
            var pageCursor: String? = null
            var pageCount = 0
            while (true) {
                val paged = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = receiptLink.reference, cursor = pageCursor)),
                ).page
                pageCount++
                assertTrue(paged.records.size in 2..17, "Each page must carry original + <=16 reprints; got ${paged.records.size}")
                val origOnPage = paged.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT }
                assertEquals("200", origOnPage.values.first { it.label.english == "Recorded reprints" }.value.english)
                paged.records.filter { it.reference.kind == LocalRecordKind.DOCUMENT_REPRINT }.forEach {
                    collectedReprintIds += it.reference.id
                }
                pageCursor = paged.nextCursor
                if (pageCursor == null) break
            }
            assertEquals(200, collectedReprintIds.size, "Master-side pagination must reach all 200 marked reprints beyond 65,536-byte wire ceiling")
            assertEquals(13, pageCount, "200 reprints at 16/page must span 13 bounded pages")

            // 5. Verify Master RPC profile gating: LAN_BUSINESS permits authorized reads/reprints, narrow profiles deny!
            val paidReadReq = LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId))
            val reprintReadReq = LocalImmutableDocumentCodec.readReprints(LocalDocumentReprintQueryV1(LocalDocumentKindV1.PAID_RECEIPT, saleId))
            val reprintCmd = LocalImmutableDocumentCodec.reprintCommand(
                op(),
                LocalDocumentReprintRequestV1.Begin(id(), LocalDocumentKindV1.PAID_RECEIPT, saleId, reason = "LAN probe"),
            )
            val canonicalBegin1 = LocalImmutableDocumentCodec.normalizeReprint(
                LocalImmutableDocumentCodec.reprintCommand(
                    begin1Op,
                    LocalDocumentReprintRequestV1.Begin(reprint1Id, LocalDocumentKindV1.PAID_RECEIPT, saleId, reason = "Customer requested duplicate"),
                ).payload,
            )
            val begin1Identity = OperationIdentity(
                f.scope.branchId,
                begin1Op,
                f.actor,
                1,
                semanticDigest(f.scope, f.actor, LocalImmutableDocumentCodec.REPRINT_COMMAND, canonicalBegin1).value,
            )
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(paidReadReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(reprintReadReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Execute(reprintCmd, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Lookup(begin1Identity, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            for (narrow in listOf(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, LocalMasterRpcWorkflowProfile.WAREHOUSES, LocalMasterRpcWorkflowProfile.KITCHEN)) {
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(paidReadReq, narrow)))
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(reprintReadReq, narrow)))
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Execute(reprintCmd, narrow)))
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Lookup(begin1Identity, narrow)))
            }
            // Supervisor without RETURN_RECEIPT_LOOKUP is denied PaidReceipt/Reprints/Begin over LAN_BUSINESS.
            assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(supervisorCreds, LocalMasterRpcBusinessAccess.Read(paidReadReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(supervisorCreds, LocalMasterRpcBusinessAccess.Read(reprintReadReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(supervisorCreds, LocalMasterRpcBusinessAccess.Execute(reprintCmd, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
        } finally {
            owner?.close()
            f.close()
        }
    }

    @Test
    fun foodUnpaidCheckAndPaidReceiptRenderImmutableModifiersChoiceAndBilingualDetail(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(station)
        var owner: BranchUiSession? = null
        try {
            f.install()
            val time = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val eachUnit = id(); val ingredient = id(); val output = id()
            val warehouseId = id(); val recipeId = id(); val choiceId = id()
            val modExtraCheese = id(); val modNoOnions = id()
            val drawerId = id(); val cashId = id()

            suspend fun publishFood(p: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(p)).value
                val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    f.publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
            }
            suspend fun config(body: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

            for (itemSku in listOf(ingredient, output)) {
                val isFood = itemSku == output
                val def = LocalPublishedSkuV1(
                    company, id(), itemSku, id(), Revision(1), Revision(1),
                    LocalNamesV1(if (isFood) "Synthetic burger" else "Synthetic patty", if (isFood) "برجر اختباري" else "مكون اختباري"),
                    if (isFood) "FOOD-BRG-33" else "FOOD-ING-33", emptyList(), eachUnit, 0, LocalTrackingV1.QUANTITY,
                    if (isFood) LocalFulfillmentV1.MADE_TO_ORDER else LocalFulfillmentV1.RETAIL,
                    false, !isFood, isFood, true, emptyList(),
                    if (isFood) listOf(
                        LocalPriceV1(
                            id(), Revision(1), "DINE_IN", 0,
                            Quantity(eachUnit, 1, 0), effectiveFrom = time, unitPrice = UnitPrice.parse(Currency.EGP, "100"),
                            inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ) else emptyList(),
                    unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
                val signed = publishFood(
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        def.publicationId, itemSku, LocalConfigurationCodec.canonicalPublication(def),
                    ),
                ).readNativeCompanySku()
                config(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            val activity = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.RESTAURANT))
            val signedActivity = publishFood(activity.toNativeCompanyActivityProposal()).readNativeCompanyActivityProfile()
            applied(
                f.execute(
                    LocalBranchActivityCodecV1.activateInitial(
                        op(),
                        LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                    ),
                ),
            )
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Kitchen warehouse", "مخزن المطبخ"), true)))
            val basis = id(); val alloc = id()
            config(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, time, null,
                        listOf(LocalApprovedStockLineV1(alloc, ingredient, warehouseId, Quantity(eachUnit, 10, 0), money(40_000), false)),
                    ),
                ),
            )
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.doc33.food")))
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0), listOf(LocalStockItemVersion(ingredient, null)),
                            listOf(LocalGoodsReceiptLine(id(), alloc, id(), ingredient, warehouseId, Quantity(eachUnit, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                            "synthetic.doc33.food",
                        ),
                    ),
                ),
            )
            val routeKey = id()
            val recipe = LocalPublishedFoodRecipeV1(
                company, id(), recipeId, Revision(1), output, Revision(1), Quantity(eachUnit, 1, 0), Quantity(eachUnit, 1, 0),
                listOf(
                    LocalFoodRecipeChoiceV1(
                        choiceId, LocalNamesV1("Double Cheese", "جبن مضاعف"), listOf(modExtraCheese, modNoOnions),
                        listOf(LocalFoodIngredientDefinitionV1(id(), ingredient, Revision(1), Quantity(eachUnit, 1, 0))),
                        listOf(routeKey), output,
                    ),
                ),
                true,
            )
            val signedRecipe = publishFood(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.FOOD_RECIPE_V1,
                    recipe.publicationId, recipeId, LocalFoodConfigurationCodecV1.canonicalPublication(recipe),
                ),
            ).readNativeCompanyFoodRecipe()
            for (body in listOf(
                LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(station, LocalNamesV1("Grill", "شواء"), FoodStationDeliveryMode.DISPLAY, true)),
                LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe),
                LocalFoodConfigurationRequestV1.Route(
                    null,
                    LocalFoodRecipeRouteV1(id(), recipeId, Revision(1), LocalSalesActivity.RESTAURANT, LocalSalesChannel.DINE_IN, warehouseId, listOf(LocalFoodRouteTargetV1(routeKey, station)), true),
                ),
            )) {
                applied(f.execute(LocalFoodConfigurationCodecV1.command(op(), body)))
            }
            for (body in listOf(
                LocalCashRequestV1.ConfigureDrawer(drawerId, "Food drawer", Currency.EGP),
                LocalCashRequestV1.ConfigureCustodian(f.actor),
                LocalCashRequestV1.Open(cashId, drawerId, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), time)),
            )) {
                applied(f.execute(MutationRequest(op(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(body))))
            }
            val menu = LocalFoodMenuCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload)
            val catRev = checkNotNull(menu.catalogRevision)

            val orderId = id()
            val portionId = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 12")),
                        ),
                    ),
                ),
            )
            val foodOrderRev = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail!!.summary.revision
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderId, foodOrderRev, catRev,
                                listOf(
                                    LocalFoodPortionSelectionV1(
                                        portionId = portionId,
                                        itemId = output,
                                        recipeId = recipeId,
                                        expectedRecipeRevision = Revision(1),
                                        choiceId = choiceId,
                                        modifierIds = listOf(modExtraCheese, modNoOnions),
                                        quantity = Quantity(eachUnit, 1, 0),
                                        itemNote = "Well done",
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            )

            // 1. Unpaid food check renders item, choice, modifiers, and itemNote in EN & AR!
            val unpaidDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.UnpaidCheck(orderId)))).payload,
                ),
            ).document
            val unpaidLine = unpaidDoc.lines.single()
            assertEquals(choiceId, unpaidLine.choiceId)
            assertEquals(listOf(modExtraCheese.value, modNoOnions.value), unpaidLine.modifiers)
            assertEquals("Well done", unpaidLine.itemNote)
            val unpaidEn = LocalImmutableDocumentFormatter.formatEnglish(unpaidDoc)
            val unpaidAr = LocalImmutableDocumentFormatter.formatArabicRtl(unpaidDoc)
            assertTrue(unpaidEn.contains("Synthetic burger") && unpaidEn.contains("Choice: ${choiceId.value}") && unpaidEn.contains("Modifiers: ${modExtraCheese.value}, ${modNoOnions.value}") && unpaidEn.contains("Note: Well done"), unpaidEn)
            assertTrue(unpaidAr.contains("برجر اختباري") && unpaidAr.contains("الاختيار: \u2066${choiceId.value}\u2069") && unpaidAr.contains("الإضافات:") && unpaidAr.contains(modExtraCheese.value) && unpaidAr.contains("ملاحظة: Well done"), unpaidAr)

            // 2. Collect & finalize food paid sale -> open PAID_RECEIPT + marked reprint #1 through ordinary workflow!
            owner = f.uiOwner()
            val afterAddRev = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail!!.summary.revision
            val ownCash = assertIs<LocalCashReadResultV1.OwnCash>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
            ).session!!
            val colId = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Financial(
                            LocalFoodFinancialRequestV1.BeginCollection(orderId, afterAddRev, colId, cashId, ownCash.revision),
                        ),
                    ),
                ),
            )
            val payPrep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(colId, subject = LocalPaymentSubject.FOOD))).value
            val payStart = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(payPrep)).value.operationId
            val payLifetime = LocalRetailPhysicalLifetime()
            try {
                val instr = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payStart, payLifetime)).value
                val recOp = instr.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                    instr.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), money(11_400), money(0))),
                )
                withTimeout(90_000L) {
                    while (true) {
                        val value = owner.retailPhysical.recoverFood(recOp)
                        if (value is LocalRetailPhysicalReply.Progress && value.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                        delay(100)
                    }
                }
                val appPrep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL, LocalPaymentSubject.FOOD))).value
                val appOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(appPrep)).value.operationId
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(appOp)).value.state)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(payStart))
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(appOp))
            } finally {
                payLifetime.deny()
            }
            val covered = assertIs<LocalFoodFinancialReadResultV1.Collection>(
                LocalFoodFinancialReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(colId)))).payload),
            ).value
            val foodSaleId = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Financial(
                            LocalFoodFinancialRequestV1.FinalizePaid(colId, covered.collectionDomainRevision, foodSaleId),
                        ),
                    ),
                ),
            )

            // Issue marked reprint #1 for the Food paid receipt and verify both original and marked copy render modifiers in EN & AR!
            val rId = id()
            applied(
                f.execute(
                    LocalImmutableDocumentCodec.reprintCommand(
                        op(),
                        LocalDocumentReprintRequestV1.Begin(rId, LocalDocumentKindV1.PAID_RECEIPT, foodSaleId, reason = "Kitchen copy check"),
                    ),
                ),
            )
            val paidFoodPage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.IMMUTABLE_DOCUMENT, foodSaleId))),
            ).page
            val paidFoodOrig = paidFoodPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT }
                .values.first { it.label.english == "Rendered immutable document" }.value
            val paidFoodCopy = paidFoodPage.records.single { it.reference.kind == LocalRecordKind.DOCUMENT_REPRINT && it.reference.id == rId }
                .values.first { it.label.english == "Rendered marked reprint" }.value
            for (rendered in listOf(paidFoodOrig, paidFoodCopy)) {
                assertTrue(rendered.english.contains("PAID RECEIPT") && rendered.english.contains("Synthetic burger") && rendered.english.contains("Choice: ${choiceId.value}") && rendered.english.contains("Modifiers: ${modExtraCheese.value}, ${modNoOnions.value}") && rendered.english.contains("Note: Well done"), rendered.english)
                assertTrue(rendered.arabic.contains("إيصال بيع مدفوع") && rendered.arabic.contains("برجر اختباري") && rendered.arabic.contains("الاختيار: \u2066${choiceId.value}\u2069") && rendered.arabic.contains("الإضافات:") && rendered.arabic.contains(modExtraCheese.value) && rendered.arabic.contains("ملاحظة: Well done"), rendered.arabic)
            }
            assertTrue(paidFoodCopy.english.contains("REPRINT COPY #1"), paidFoodCopy.english)
            assertTrue(paidFoodCopy.arabic.contains("نسخة / إعادة طباعة"), paidFoodCopy.arabic)

            // 3. All-cancelled Food unpaid check MUST show 0.00 EGP balance (never stale original quote total)!
            val cancelledOrderId = id()
            val (cancelPortion1, cancelPortion2) = listOf(id(), id()).sortedBy { it.value }
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(cancelledOrderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "Table 13")),
                        ),
                    ),
                ),
            )
            val rev0 = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(cancelledOrderId)))).payload).detail!!.summary.revision
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                cancelledOrderId, rev0, catRev,
                                listOf(
                                    LocalFoodPortionSelectionV1(cancelPortion1, output, recipeId, Revision(1), choiceId, listOf(modExtraCheese, modNoOnions), Quantity(eachUnit, 1, 0), ""),
                                    LocalFoodPortionSelectionV1(cancelPortion2, output, recipeId, Revision(1), choiceId, listOf(modExtraCheese, modNoOnions), Quantity(eachUnit, 1, 0), ""),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            // Cancel portion 1 -> partial unpaid check drops from 228.00 to 114.00 EGP!
            val detailBeforeCancel1 = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(cancelledOrderId)))).payload).detail!!
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Cancel(
                                cancelledOrderId,
                                detailBeforeCancel1.summary.revision,
                                cancelPortion1,
                                detailBeforeCancel1.portions.single { it.portionId == cancelPortion1 }.preparation.revision,
                                id(),
                            ),
                        ),
                    ),
                ),
            )
            val partialUnpaid = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.UnpaidCheck(cancelledOrderId)))).payload,
                ),
            ).document
            assertEquals(money(11_400), partialUnpaid.totalPayable)
            assertEquals(listOf(cancelPortion2), partialUnpaid.lines.map { it.portionId })

            // Cancel portion 2 -> ALL portions cancelled before start -> unpaid check MUST be 0.00 EGP!
            val detailBeforeCancel2 = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(cancelledOrderId)))).payload).detail!!
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Preparation(
                            LocalFoodRequestV1.Cancel(
                                cancelledOrderId,
                                detailBeforeCancel2.summary.revision,
                                cancelPortion2,
                                detailBeforeCancel2.portions.single { it.portionId == cancelPortion2 }.preparation.revision,
                                id(),
                            ),
                        ),
                    ),
                ),
            )
            val allCancelledUnpaid = assertIs<LocalImmutableDocumentReadResultV1.Document>(
                LocalImmutableDocumentCodec.decodeDocumentResult(
                    assertIs<ReadReply.Data>(f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.UnpaidCheck(cancelledOrderId)))).payload,
                ),
            ).document
            assertEquals(money(0), allCancelledUnpaid.totalPayable)
            assertEquals(money(0), allCancelledUnpaid.beforeDiscountPayable)
            assertTrue(allCancelledUnpaid.lines.isEmpty())
            assertTrue(allCancelledUnpaid.components.isEmpty())
            val cancelledPage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.IMMUTABLE_UNPAID_CHECK, cancelledOrderId))),
            ).page
            val cancelledRendered = cancelledPage.records.single { it.reference.kind == LocalRecordKind.IMMUTABLE_UNPAID_CHECK }
                .values.first { it.label.english == "Rendered immutable document" }.value
            assertTrue(cancelledRendered.english.contains("0.00 EGP") && !cancelledRendered.english.contains("114.00") && !cancelledRendered.english.contains("228.00"), cancelledRendered.english)
            assertTrue(cancelledRendered.arabic.contains("0.00 EGP"), cancelledRendered.arabic)
        } finally {
            owner?.close()
            f.close()
        }
    }

    @Test
    fun eightPortionsWithMaximumLengthSignedBilingualTermsOpenViaMasterLinePaginationAndGateway(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.doc33.longterms")))
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val unitId = id()
            val whId = id()
            val drwId = id()
            val cshId = id()

            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whId, LocalNamesV1("Main warehouse", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, whId, true)))

            // Install 4 distinct SKUs (within the 64 KiB company publication ledger cap), each carrying distinct
            // maximum-length (4,096-char) bilingual signed terms (~12.3 KiB each), then sell 8 portions (2 per SKU):
            // 8 * ~12.3 KiB = ~98 KiB un-deduplicated (> 65,536-byte single-reply ceiling) and > 48,000-byte page target!
            val skuCount = 4
            val skuIds = List(skuCount) { id() }
            val portionIds = List(8) { id() }
            val enMarkers = List(skuCount) { idx -> "LONGTERM-EN-$idx" }
            val arMarkers = List(skuCount) { idx -> "شرط-طويل-$idx" }
            val surrogateBoundaryEn = "X\n" + "a".repeat(2_000) + "\n" + "b".repeat(1_999) + "\uD83D\uDE00"
            val surrogateBoundaryAr = "ش\n" + "ب".repeat(2_000) + "\n" + "ت".repeat(1_999) + "\uD83D\uDE00"
            assertEquals(4_004, surrogateBoundaryEn.length)
            assertEquals(4_004, surrogateBoundaryAr.length)
            // Also exercise the first cut path (filling remaining space on an existing non-empty chunk) with a surrogate pair.
            val firstCutSurrogateEn = "${enMarkers[1]}:" + "\uD83D\uDE00".repeat(1_500) + "E".repeat(4_096 - enMarkers[1].length - 1 - 3_000)
            val firstCutSurrogateAr = "${arMarkers[1]}:" + "\uD83D\uDE00".repeat(1_500) + "ع".repeat(4_096 - arMarkers[1].length - 1 - 3_000)
            assertEquals(4_096, firstCutSurrogateEn.length)
            assertEquals(4_096, firstCutSurrogateAr.length)
            val signedEnTerms = List(skuCount) { idx ->
                when (idx) {
                    0 -> surrogateBoundaryEn
                    1 -> firstCutSurrogateEn
                    else -> "${enMarkers[idx]}:" + "E".repeat(4_096 - enMarkers[idx].length - 1)
                }
            }
            val signedArTerms = List(skuCount) { idx ->
                when (idx) {
                    0 -> surrogateBoundaryAr
                    1 -> firstCutSurrogateAr
                    else -> "${arMarkers[idx]}:" + "ع".repeat(4_096 - arMarkers[idx].length - 1)
                }
            }
            val approvedLines = mutableListOf<LocalApprovedStockLineV1>()
            val receiptLines = mutableListOf<LocalGoodsReceiptLine>()
            val itemVersions = mutableListOf<LocalStockItemVersion>()

            for (idx in 0 until skuCount) {
                val enTerm = signedEnTerms[idx]
                val arTerm = signedArTerms[idx]
                assertTrue(enTerm.length <= 4_096)
                assertTrue(arTerm.length <= 4_096)
                val pub = LocalPublishedSkuV1(
                    company, id(), skuIds[idx], id(), Revision(1), Revision(1),
                    LocalNamesV1("Long Terms Item $idx", "صنف شروط طويلة $idx"), "LT-$idx", emptyList(), unitId, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, Quantity(unitId, 1, 0), effectiveFrom = at,
                            unitPrice = UnitPrice.parse(Currency.EGP, "10"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(unitId, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = LocalRetailReturnPromiseV1(
                        id(), Revision(1), "SYNTHETIC", enTerm, arTerm,
                        changeOfMindReceiptWindowDays = 14, defectiveReceiptWindowDays = 30, defectiveResolutionDays = 7,
                    ),
                )
                val signed = publish(
                    f,
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        pub.publicationId, skuIds[idx], LocalConfigurationCodec.canonicalPublication(pub),
                    ),
                ).readNativeCompanySku()
                configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
                val allocId = id()
                approvedLines += LocalApprovedStockLineV1(allocId, skuIds[idx], whId, Quantity(unitId, 4, 0), money(2_000), false)
                receiptLines += LocalGoodsReceiptLine(id(), allocId, id(), skuIds[idx], whId, Quantity(unitId, 4, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(2_000))
                itemVersions += LocalStockItemVersion(skuIds[idx], null)
            }
            val basisId = id()
            configure(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basisId, LocalBasisKindV1.OPENING, null, at, null, approvedLines)))
            applied(f.execute(LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basisId, Revision(0), itemVersions, receiptLines, "synthetic.doc33.longterms.open"))))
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
            cashCmd(LocalCashRequestV1.ConfigureDrawer(drwId, "Long terms drawer", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
            cashCmd(
                LocalCashRequestV1.Open(
                    cshId, drwId, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                    money(50_000), LocalCashEvidenceV1(id(), at),
                ),
            )

            // Create 8-portion retail order (2 portions per max-terms SKU), collect, and finalize paid sale!
            val orderId = id()
            val colId = id()
            val saleId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderId,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(skuCount - 1L),
                                List(8) { idx -> LocalOrderLineV1(id(), portionIds[idx], skuIds[idx % skuCount], Quantity(unitId, 1, 0)) },
                            ),
                        ),
                    ),
                ),
            )
            val curCashSession = assertIs<LocalCashReadResultV1.Session>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cshId)))).payload),
            ).session
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cshId, curCashSession.revision, colId, id()),
                    ),
                ),
            )
            owner = f.uiOwner()
            // 8 * 11.40 = 91.20 EGP = 9_120 minor
            val prep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(colId, amount = money(9_120)))).value
            val payOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(prep)).value.operationId
            val lifetime = LocalRetailPhysicalLifetime()
            try {
                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
                val recOp = instruction.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                    instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), money(10_000), money(880))),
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
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Finalize(cur.orderId, cur.orderRevision, colId, cur.collectionRevision, reservation.revision, saleId, id()),
                    ),
                ),
            )

            // 1. Master-side line pagination keeps every single reply <= 65,536 bytes and traverses all 8 lines!
            var offset: Int? = 0
            var masterPages = 0
            val seenPortions = linkedSetOf<DomainId>()
            while (offset != null) {
                val reply = assertIs<ReadReply.Data>(
                    f.read(LocalImmutableDocumentCodec.readDocument(LocalImmutableDocumentQueryV1.PaidReceipt(saleId, lineOffset = offset))),
                )
                assertTrue(reply.payload.size <= 65_536, "Wire reply exceeded 65,536 bytes: ${reply.payload.size}")
                val pageDoc = assertIs<LocalImmutableDocumentReadResultV1.Document>(LocalImmutableDocumentCodec.decodeDocumentResult(reply.payload)).document
                assertEquals(8, pageDoc.totalLineCount)
                assertEquals(offset, pageDoc.lineOffset)
                assertTrue(pageDoc.lines.isNotEmpty())
                pageDoc.lines.forEach { line ->
                    assertTrue(seenPortions.add(line.portionId))
                    assertNotNull(line.termsIndex)
                    assertNotNull(pageDoc.termsCatalog.getOrNull(line.termsIndex!!))
                }
                offset = pageDoc.nextLineOffset
                masterPages++
            }
            assertEquals(8, seenPortions.size)
            assertTrue(masterPages >= 2, "Expected multi-page Master line pagination for >96 KiB distinct terms, got $masterPages")

            // 2. Issue 17 marked reprints (2 reprint pages: copies #1..#16 and copy #17) and verify 2D gateway cursor
            //    pagination stays inside snapshotBatch's 65,536-byte ceiling AND renders ALL lines & signed terms
            //    (including the final portion on page 2!) for BOTH the original AND copy #17 in EN & AR!
            val reprintIds = List(17) { id() }
            reprintIds.forEachIndexed { idx, rId ->
                applied(
                    f.execute(
                        LocalImmutableDocumentCodec.reprintCommand(
                            op(),
                            LocalDocumentReprintRequestV1.Begin(rId, LocalDocumentKindV1.PAID_RECEIPT, saleId, reason = "Long terms reprint #${idx + 1}"),
                        ),
                    ),
                )
            }
            val reprint17Id = reprintIds.last()
            fun assertValidUnicodeScalars(value: String, context: String) {
                var i = 0
                while (i < value.length) {
                    val ch = value[i]
                    if (ch.isHighSurrogate()) {
                        assertTrue(
                            i + 1 < value.length && value[i + 1].isLowSurrogate(),
                            "$context contains unpaired high surrogate at index $i",
                        )
                        i += 2
                    } else {
                        assertTrue(!ch.isLowSurrogate(), "$context contains unpaired low surrogate at index $i")
                        i++
                    }
                }
            }
            fun countOccurrences(chunks: List<String>, needle: String): Int =
                chunks.sumOf { chunk ->
                    var count = 0
                    var pos = 0
                    while (true) {
                        val found = chunk.indexOf(needle, pos)
                        if (found < 0) break
                        count++
                        pos = found + needle.length
                    }
                    count
                }
            val origEnChunks = mutableListOf<String>()
            val origArChunks = mutableListOf<String>()
            val copy17EnChunks = mutableListOf<String>()
            val copy17ArChunks = mutableListOf<String>()
            var cursor: String? = null
            var gatewayPages = 0
            do {
                val page = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.IMMUTABLE_DOCUMENT, saleId), cursor = cursor)),
                ).page
                page.records.forEach { rec ->
                    rec.values.forEach { v ->
                        assertValidUnicodeScalars(v.value.english, "EN ${rec.reference.kind} ${v.label.english}")
                        assertValidUnicodeScalars(v.value.arabic, "AR ${rec.reference.kind} ${v.label.english}")
                    }
                }
                page.records.filter { it.reference.kind == LocalRecordKind.IMMUTABLE_DOCUMENT }.forEach { rec ->
                    rec.values.filter { it.label.english.startsWith("Rendered immutable document") }.forEach { v ->
                        origEnChunks += v.value.english
                        origArChunks += v.value.arabic
                    }
                }
                page.records.filter {
                    it.reference.kind == LocalRecordKind.DOCUMENT_REPRINT &&
                        (it.reference.id == reprint17Id || it.title.english.startsWith("Marked reprint #17"))
                }.forEach { rec ->
                    rec.values.filter { it.label.english.startsWith("Rendered marked reprint") }.forEach { v ->
                        copy17EnChunks += v.value.english
                        copy17ArChunks += v.value.arabic
                    }
                }
                cursor = page.nextCursor
                gatewayPages++
            } while (cursor != null && gatewayPages < 32)
            assertNull(cursor)
            assertTrue(gatewayPages >= 4, "Expected >= 4 gateway pages (2 line pages x 2 reprint pages) for 17 copies of long-terms receipt, got $gatewayPages")
            val origEn = origEnChunks.joinToString("\n")
            val origAr = origArChunks.joinToString("\n")
            val copy17En = copy17EnChunks.joinToString("\n")
            val copy17Ar = copy17ArChunks.joinToString("\n")
            val origEnFlat = origEnChunks.joinToString("").replace("\n", "")
            val origArFlat = origArChunks.joinToString("").replace("\n", "")
            val copy17EnFlat = copy17EnChunks.joinToString("").replace("\n", "")
            val copy17ArFlat = copy17ArChunks.joinToString("").replace("\n", "")
            assertTrue(copy17En.contains("REPRINT COPY #17"), "Copy #17 EN missing watermark")
            assertTrue(copy17Ar.contains("نسخة / إعادة طباعة"), "Copy #17 AR missing watermark")
            for (pid in portionIds) {
                assertTrue(origEn.contains(pid.value), "Original EN missing portion ${pid.value}")
                assertTrue(origAr.contains(pid.value), "Original AR missing portion ${pid.value}")
                assertTrue(copy17En.contains(pid.value), "Copy #17 EN missing portion ${pid.value}")
                assertTrue(copy17Ar.contains(pid.value), "Copy #17 AR missing portion ${pid.value}")
            }
            // Verify every signed term is preserved intact (including surrogate-pair boundaries) on both original and copy #17.
            // Note: original document is emitted once per reprint page (2 reprint pages x 2 portions per SKU = 4x),
            // while copy #17 appears on reprint page 2 only (1x x 2 portions per SKU = 2x).
            val expectedCopy17Smileys = 2 * (1 + 1_500)
            assertEquals(expectedCopy17Smileys, countOccurrences(copy17EnChunks, "\uD83D\uDE00"), "Copy #17 EN lost U+1F600 characters")
            assertEquals(expectedCopy17Smileys, countOccurrences(copy17ArChunks, "\uD83D\uDE00"), "Copy #17 AR lost U+1F600 characters")
            assertTrue(countOccurrences(origEnChunks, "\uD83D\uDE00") >= expectedCopy17Smileys, "Original EN lost U+1F600 characters")
            assertTrue(countOccurrences(origArChunks, "\uD83D\uDE00") >= expectedCopy17Smileys, "Original AR lost U+1F600 characters")
            assertTrue(origEnChunks.joinToString("").contains("b".repeat(1_999) + "\uD83D\uDE00"), "Original EN broke b*1999 + U+1F600")
            assertTrue(origArChunks.joinToString("").contains("ت".repeat(1_999) + "\uD83D\uDE00"), "Original AR broke ت*1999 + U+1F600")
            assertTrue(copy17EnChunks.joinToString("").contains("b".repeat(1_999) + "\uD83D\uDE00"), "Copy #17 EN broke b*1999 + U+1F600")
            assertTrue(copy17ArChunks.joinToString("").contains("ت".repeat(1_999) + "\uD83D\uDE00"), "Copy #17 AR broke ت*1999 + U+1F600")
            for (idx in 0 until skuCount) {
                val expectedEnFlat = signedEnTerms[idx].replace("\n", "")
                val expectedArFlat = signedArTerms[idx].replace("\n", "")
                assertTrue(origEnFlat.contains(expectedEnFlat), "Original EN missing full signed term for SKU $idx")
                assertTrue(origArFlat.contains(expectedArFlat), "Original AR missing full signed term for SKU $idx")
                assertTrue(copy17EnFlat.contains(expectedEnFlat), "Copy #17 EN missing full signed term for SKU $idx")
                assertTrue(copy17ArFlat.contains(expectedArFlat), "Copy #17 AR missing full signed term for SKU $idx")
            }
        } finally {
            owner?.close()
            f.close()
        }
    }
}
