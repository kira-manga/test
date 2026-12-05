package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

/**
 * Native Room/SQLite store-level E2E test for #84 (#211 / #212 / #213):
 * 1. Mixed-tender original sale (Cash + Card) -> accepted return with 2 tender obligations.
 * 2. Abandoned/uncovered replacement BEFORE offset (RET-07) leaves accepted return untouched.
 * 3. Residual cash collection + 2-slice exchange offset (Cash + Card -> replacement, RET-05).
 * 4. Abandoned replacement AFTER offset guards (#212): order edit refused (PAYABLE_LOCKED),
 *    drawer close blocked while unfinalized (CLOSING_BLOCKED), and settled return cannot be
 *    double-offset or double-refunded.
 * 5. Finalize replacement -> return replacement -> refund obligations restore original Cash and
 *    Card tenders (never store credit or EXCHANGE_OFFSET), surviving cold restart.
 */
class ExchangeLifecycleNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(value: Long) = Money(Currency.EGP, value)

    private val each = id()
    private val sku = id()
    private val warehouse = id()
    private val drawer = id()
    private val cash = id()
    private val cardTender = id()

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
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.ex84")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val publication = LocalPublishedSkuV1(
            company, id(), sku, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic exchange sku", "صنف استبدال اختبار"), "EX-84-ITEM", emptyList(), each, 0,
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
        configure(
            LocalConfigurationRequestV1.ConfigureTender(
                null,
                LocalTenderV1(cardTender, LocalNamesV1("Card terminal", "جهاز بطاقة"), LocalExternalTenderKindV1.CARD, requiresTerminal = true, requiresReference = true, active = true),
            ),
        )
        val basis = id()
        val allocation = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(LocalApprovedStockLineV1(allocation, sku, warehouse, Quantity(each, 20, 0), money(80_000), false)),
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
                                Quantity(each, 20, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(80_000),
                            ),
                        ),
                        "synthetic.ex84.opening",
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
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic exchange drawer", Currency.EGP))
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

    private suspend fun currentOwnCash(f: FinancialResolverNativeFixture): LocalCashReadResultV1.OwnCash =
        assertIs<LocalCashReadResultV1.OwnCash>(
            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
        )

    private suspend fun collection(f: FinancialResolverNativeFixture, id: DomainId): LocalCollectionViewV1 =
        assertIs<LocalCollectionReadResultV1.Collection>(
            LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(id)))).payload),
        ).value

    private suspend fun stage(owner: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(request), "$request").value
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

    private suspend fun pay(owner: BranchUiSession, request: LocalRetailPhysicalRequest.Payment, observation: LocalRetailObservation) {
        val payOp = stage(owner, request)
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(observation))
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
    }

    private suspend fun beginOrder(f: FinancialResolverNativeFixture, quantity: Long): Triple<DomainId, DomainId, DomainId> {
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
                            listOf(LocalOrderLineV1(id(), portionId, sku, Quantity(each, quantity, 0))),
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
        return Triple(orderId, colId, portionId)
    }

    private suspend fun finalizeSale(f: FinancialResolverNativeFixture, colId: DomainId, portionId: DomainId, quantity: Long): DomainId {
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
                        listOf(LocalRetailCustomerReceiptPortionV1(portionId, Quantity(each, quantity, 0))),
                    ),
                ),
            ),
        )
        return saleId
    }

    private suspend fun acceptReturn(f: FinancialResolverNativeFixture, saleId: DomainId, portionId: DomainId, quantity: Long): Pair<DomainId, DomainId> {
        val caseId = id()
        val returnId = id()
        val claimedAt = now()
        val facts = LocalReturnCaseFactsV1(
            LocalReturnClaimFactsV1(saleId, portionId, Quantity(each, quantity, 0), null, claimedAt, "synthetic.ex84", LocalCashEvidenceV1(id(), claimedAt)),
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
        caseWrite(LocalReturnCaseRequestV1.Accept(caseId, Revision(2), qualified.operationId, Revision(0), Revision(0), returnId, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now())))
        return caseId to returnId
    }

    private suspend fun readAccepted(f: FinancialResolverNativeFixture, saleId: DomainId, caseId: DomainId, returnId: DomainId): LocalAcceptedReturnViewV1 =
        assertIs<LocalReturnReadResultV1.AcceptedReturns>(
            LocalReturnReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalReturnReadCodec.request(LocalReturnQueryV1.Accepted(saleId, caseId, returnId)))).payload),
        ).returns.single()

    @Test
    fun mixedTenderMultiSliceExchangeAbandonmentGuardsAndReplacementReturnRestoresOriginalTenders(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.TENDER_CONFIGURE, SecurityAction.CATALOG_READ,
                SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_ACCEPT,
                SecurityAction.CUSTOMER_RECEIPT_RECORD, SecurityAction.BRANCH_REPORT,
            ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f)
            owner = f.uiOwner()

            // 1. Mixed-tender original sale (2 units = EGP 228.00 = 22_800 minor): 12_800 Cash + 10_000 Card.
            val (_, origCol, origPortion) = beginOrder(f, quantity = 2)
            pay(
                owner,
                LocalRetailPhysicalRequest.Payment(origCol, amount = money(12_800)),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), money(12_800), money(0)),
            )
            pay(
                owner,
                LocalRetailPhysicalRequest.Payment(origCol, amount = money(10_000), externalTenderId = cardTender, expectedTenderRevision = Revision(0)),
                LocalRetailObservation.ExternalAttested(LocalRetailEvidence(id(), now()), "TERM-EX-84", "REF-EX-84"),
            )
            val origSale = finalizeSale(f, origCol, origPortion, quantity = 2)

            // Accept full return (2 units = 22_800 due across 2 distinct tender obligations: Cash 12_800 + Card 10_000).
            val (origCase, origReturn) = acceptReturn(f, origSale, origPortion, quantity = 2)
            val accepted = readAccepted(f, origSale, origCase, origReturn)
            assertEquals(money(22_800), accepted.due)
            assertEquals(2, accepted.obligations.size)
            val cashObl = accepted.obligations.single { it.tender.kind == "CASH" }
            val cardObl = accepted.obligations.single { it.tender.kind == "CARD" }
            assertEquals(money(12_800), cashObl.amount)
            assertEquals(money(10_000), cardObl.amount)

            // 2. Replacement order for 3 units (34_200 minor = 11_400 residual + 22_800 offset, RET-05).
            val (repOrder, repCol, repPortion) = beginOrder(f, quantity = 3)

            // 2a. Abandoned/uncovered replacement BEFORE residual collection (RET-07):
            // trying to apply the 22_800 offset while 34_200 remains payable is REFUSED; accepted return stays untouched!
            val premature = assertIs<MutationReply.Recorded>(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalExchangeCodec.COMMAND,
                        LocalExchangeCodec.encode(
                            LocalExchangeRequestV1(
                                id(), origSale, origCase, origReturn, accepted.revision, repCol, collection(f, repCol).collectionRevision,
                                listOf(
                                    LocalExchangeSliceV1(id(), cashObl.originalPaymentId, money(12_800)),
                                    LocalExchangeSliceV1(id(), cardObl.originalPaymentId, money(10_000)),
                                ),
                                LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(premature.committed, "Uncovered replacement must refuse exchange offset (RET-07)")
            assertEquals(money(22_800), readAccepted(f, origSale, origCase, origReturn).due)

            // 3. Collect residual 11_400 cash on replacement, then apply 2-slice exchange offset (Cash 12_800 + Card 10_000).
            pay(
                owner,
                LocalRetailPhysicalRequest.Payment(repCol, amount = money(11_400)),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), money(11_400), money(0)),
            )
            val repBeforeOffset = collection(f, repCol)
            assertEquals(money(22_800), repBeforeOffset.remainingPayable)
            val offsetReply = applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalExchangeCodec.COMMAND,
                        LocalExchangeCodec.encode(
                            LocalExchangeRequestV1(
                                id(), origSale, origCase, origReturn, accepted.revision, repCol, repBeforeOffset.collectionRevision,
                                listOf(
                                    LocalExchangeSliceV1(id(), cashObl.originalPaymentId, money(12_800)),
                                    LocalExchangeSliceV1(id(), cardObl.originalPaymentId, money(10_000)),
                                ),
                                LocalCashEvidenceV1(id(), now()),
                            ),
                        ),
                    ),
                ),
            )
            val offsetResult = assertIs<LocalExchangeResultV1.Applied>(LocalExchangeCodec.result(offsetReply.result))
            assertEquals(money(22_800), offsetResult.amount)
            assertEquals(money(0), offsetResult.returnDue)
            assertEquals(money(0), collection(f, repCol).remainingPayable)

            // 4. Abandoned replacement AFTER offset guards (#212):
            // 4a. Locked replacement order cannot be unlocked/replaced (PAYABLE_LOCKED).
            val unlockAttempt = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.ReplaceUnlockedOrder(
                            repOrder, Revision(1),
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 1, 0))),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(unlockAttempt.committed, "Offset-carrying replacement order cannot be unlocked/replaced")
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.PAYABLE_LOCKED), LocalSalesResultCodec.decode(unlockAttempt.result))

            // 4b. Cash drawer cannot close while the offset-covered replacement collection is unfinalized (CLOSING_BLOCKED).
            val closeBlocked = assertIs<MutationReply.Recorded>(
                f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.BeginClosing(cash, currentCash(f).revision, currentOwnCash(f).workRevision))),
            )
            assertFalse(closeBlocked.committed, "Drawer closing must be blocked while offset-covered replacement is unfinalized")

            // 4c. Offset return cannot also be refunded (never both offset and refundable).
            assertFalse(
                owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Refund(origSale, origCase, origReturn, cashObl.originalPaymentId)) is LocalRetailPhysicalReply.Prepared,
                "Offset return must not remain cash-refundable",
            )
            assertFalse(
                owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Refund(origSale, origCase, origReturn, cardObl.originalPaymentId)) is LocalRetailPhysicalReply.Prepared,
                "Offset return must not remain card-refundable",
            )

            // 5. Finalize replacement sale -> return replacement -> refund obligations restore original Cash + Card tenders (#213).
            val repSale = finalizeSale(f, repCol, repPortion, quantity = 3)
            val (repCase, repReturn) = acceptReturn(f, repSale, repPortion, quantity = 3)
            val repAccepted = readAccepted(f, repSale, repCase, repReturn)
            assertEquals(money(34_200), repAccepted.due)
            assertTrue(repAccepted.obligations.none { it.tender.kind == "EXCHANGE_OFFSET" }, "Replacement return must refund by original tender, never store credit or EXCHANGE_OFFSET")
            val cashDue = repAccepted.obligations.filter { it.tender.kind == "CASH" }.fold(money(0)) { s, o -> s + o.amount }
            val cardDue = repAccepted.obligations.filter { it.tender.kind == "CARD" }.fold(money(0)) { s, o -> s + o.amount }
            assertEquals(money(24_200), cashDue) // 12_800 original cash offset + 11_400 residual cash
            assertEquals(money(10_000), cardDue) // 10_000 original card offset

            // 6. Cold restart preserves exact exchange & replacement-return history cleanly.
            owner.close(); owner = null
            f.reopen()
            val afterReopen = readAccepted(f, repSale, repCase, repReturn)
            assertEquals(money(34_200), afterReopen.due)
            assertEquals(money(10_000), afterReopen.obligations.filter { it.tender.kind == "CARD" }.fold(money(0)) { s, o -> s + o.amount })
        } finally {
            owner?.close()
            f.close()
        }
    }
}
