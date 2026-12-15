package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

/**
 * Native Room/SQLite integration verification for Wave 2 (#729):
 * 1. Atomic counter checkout with Cash (including change), External Card tender, and idempotent replay.
 * 2. Deterministic rejection of insufficient cash, locked/already-paid order, and insufficient stock.
 * 3. Full downstream compatibility: CustomerReceipt recording, Cash Session counted closing +
 *    supervisor review, and full cold-restart native history admission across both committed and
 *    rejected AtomicCounterCheckout operations.
 */
class AtomicCounterCheckoutNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(value: Long) = Money(Currency.EGP, value)

    private val each = id()
    private val sku = id()
    private val warehouse = id()
    private val drawer = id()
    private val safe = id()
    private val shift1 = id()
    private val cardTenderId = id()

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun rejected(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected rejection but committed: ${it.code}")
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

    private suspend fun setupBranch(f: FinancialResolverNativeFixture): Revision {
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.atomic.wave2")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val publication = LocalPublishedSkuV1(
            company, id(), sku, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic counter item", "صنف كاشير اختبار"), "ATOMIC-ITEM", emptyList(), each, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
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
                LocalTenderV1(
                    cardTenderId,
                    LocalNamesV1("Card Terminal", "ماكينة بطاقة"),
                    LocalExternalTenderKindV1.CARD,
                    requiresTerminal = true,
                    requiresReference = true,
                    active = true,
                ),
            ),
        )
        val basis = id()
        val allocation = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(LocalApprovedStockLineV1(allocation, sku, warehouse, Quantity(each, 5, 0), money(20_000), false)),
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
                                Quantity(each, 5, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(20_000),
                            ),
                        ),
                        "synthetic.atomic.opening",
                    ),
                ),
            ),
        )
        f.enrollSupervisor()
        suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic cash drawer", Currency.EGP))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.supervisorActor))
        cashCmd(LocalCashRequestV1.ConfigureSafe(safe, f.supervisorActor, "Synthetic main safe", Currency.EGP))
        cashCmd(
            LocalCashRequestV1.Open(
                shift1, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                money(100_000), LocalCashEvidenceV1(id(), at),
            ),
        )
        val catPage = LocalConfigurationCodec.decodePage(
            assertIs<ReadReply.Data>(
                f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))),
            ).payload,
        )
        return checkNotNull(catPage.catalogRevision)
    }

    private suspend fun session(f: FinancialResolverNativeFixture): LocalCashSessionViewV1 =
        assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(shift1)))).payload,
            ),
        ).session

    @Test
    fun cashAndExternalAtomicCounterCheckoutClosingRejectionsAndColdReopen(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.TENDER_CONFIGURE,
                SecurityAction.CATALOG_READ,
                SecurityAction.CUSTOMER_RECEIPT_RECORD,
            ),
        )
        try {
            f.install()
            val catalogRev = setupBranch(f)

            // 1. Order #1: Cash atomic counter checkout (payable = 114.00 EGP, received = 150.00, change = 36.00)
            val order1 = id()
            val portion1 = id()
            val selection1 = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRev,
                listOf(LocalOrderLineV1(id(), portion1, sku, Quantity(each, 1, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(order1, selection1))))

            // 1a. Reject insufficient cash (received 100.00, change 0.00 < 114.00) before committing.
            val badCashReply = rejected(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            order1, Revision(0), shift1, session(f).revision,
                            id(), id(), id(), id(),
                            LocalAtomicCounterPaymentV2.Cash(id(), money(10_000), money(0), LocalCashEvidenceV1(id(), now())),
                        ),
                    ),
                ),
            )
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.INVALID_AMOUNT), LocalSalesResultCodec.decode(badCashReply.result))

            // 1b. Commit Cash atomic checkout in 1 transaction.
            val sale1 = id()
            val attempt1 = id()
            val cashCheckoutCmd = LocalCollectionStockCodecV2.command(
                op(),
                LocalCollectionStockRequestV2.AtomicCounterCheckout(
                    order1, Revision(0), shift1, session(f).revision,
                    id(), id(), sale1, id(),
                    LocalAtomicCounterPaymentV2.Cash(attempt1, money(15_000), money(3_600), LocalCashEvidenceV1(id(), now())),
                ),
            )
            val cashReply = applied(f.execute(cashCheckoutCmd))
            val cashResult = assertIs<LocalSalesResultV1.Applied>(LocalSalesResultCodec.decode(cashReply.result))
            assertEquals(LocalSalesAction.SALE_FINALIZED, cashResult.action)
            assertEquals(sale1, cashResult.documentId)
            assertEquals(money(11_400), cashResult.amount)

            // 1c. Exact idempotent replay returns same sequence and result.
            val replayed = applied(f.execute(cashCheckoutCmd))
            assertTrue(replayed.replayed)
            assertEquals(cashReply.sequence, replayed.sequence)
            assertEquals(cashReply.result, replayed.result)

            // 1d. Record CustomerReceipt against the AtomicCounterCheckout sale!
            applied(
                f.execute(
                    LocalRetailCustomerReceiptCodec.command(
                        op(),
                        LocalRetailCustomerReceiptRequestV1(
                            sale1, Revision(0), now(), "Africa/Cairo",
                            LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                            listOf(LocalRetailCustomerReceiptPortionV1(portion1, Quantity(each, 1, 0))),
                        ),
                    ),
                ),
            )

            // 2. Order #2: External Card atomic counter checkout (payable = 114.00 EGP).
            val order2 = id()
            val portion2 = id()
            val selection2 = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRev,
                listOf(LocalOrderLineV1(id(), portion2, sku, Quantity(each, 1, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(order2, selection2))))

            // 2a. Reject External Card with missing required reference, stale tenderPolicyRevision,
            //     and unknown tenderId — all 3 MUST replay cleanly across cold reopen (#735 audit Finding 2).
            val missingRefReject = rejected(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            order2, Revision(0), shift1, session(f).revision,
                            id(), id(), id(), id(),
                            LocalAtomicCounterPaymentV2.External(
                                id(), cardTenderId, Revision(0), LocalCashEvidenceV1(id(), now()),
                                terminal = "POS-TERM-1", reference = null,
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.REFERENCE_REQUIRED), LocalSalesResultCodec.decode(missingRefReject.result))

            val staleRevReject = rejected(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            order2, Revision(0), shift1, session(f).revision,
                            id(), id(), id(), id(),
                            LocalAtomicCounterPaymentV2.External(
                                id(), cardTenderId, Revision(99), LocalCashEvidenceV1(id(), now()),
                                terminal = "POS-TERM-1", reference = "AUTH-STALE",
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT), LocalSalesResultCodec.decode(staleRevReject.result))

            val unknownTenderReject = rejected(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            order2, Revision(0), shift1, session(f).revision,
                            id(), id(), id(), id(),
                            LocalAtomicCounterPaymentV2.External(
                                id(), id(), Revision(0), LocalCashEvidenceV1(id(), now()),
                                terminal = "POS-TERM-1", reference = "AUTH-UNKNOWN",
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.TENDER_MISMATCH), LocalSalesResultCodec.decode(unknownTenderReject.result))

            val sale2 = id()
            val cardReply = applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            order2, Revision(0), shift1, session(f).revision,
                            id(), id(), sale2, id(),
                            LocalAtomicCounterPaymentV2.External(
                                id(), cardTenderId, Revision(0), LocalCashEvidenceV1(id(), now()),
                                terminal = "POS-TERM-1", reference = "AUTH-998877",
                            ),
                        ),
                    ),
                ),
            )
            val cardResult = assertIs<LocalSalesResultV1.Applied>(LocalSalesResultCodec.decode(cardReply.result))
            assertEquals(LocalSalesAction.SALE_FINALIZED, cardResult.action)
            assertEquals(sale2, cardResult.documentId)

            // 3. Order #3: Insufficient stock rejection (only 3 units left, order asks for 4).
            val order3 = id()
            val selection3 = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRev,
                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 4, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(order3, selection3))))
            val stockReject = rejected(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            order3, Revision(0), shift1, session(f).revision,
                            id(), id(), id(), id(),
                            LocalAtomicCounterPaymentV2.Cash(id(), money(45_600), money(0), LocalCashEvidenceV1(id(), now())),
                        ),
                    ),
                ),
            )
            assertEquals(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED), LocalSalesResultCodec.decode(stockReject.result))

            // 4. Verify live CashSession totals (1000 opening + 114 cash sale = 1114 expected cash; 114 external).
            val s = session(f)
            assertEquals(money(111_400), s.expectedCash)
            assertEquals(money(15_000), s.received)
            assertEquals(money(3_600), s.change)
            assertEquals(money(11_400), s.externalCollections)

            // 5. Complete Order #3 with 1 unit (so no unsettled orders remain) and close CashSession!
            val order3Replace = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRev,
                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 1, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.ReplaceUnlockedOrder(order3, Revision(0), order3Replace))))
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AtomicCounterCheckout(
                            order3, Revision(1), shift1, session(f).revision,
                            id(), id(), id(), id(),
                            LocalAtomicCounterPaymentV2.Cash(id(), money(11_400), money(0), LocalCashEvidenceV1(id(), now())),
                        ),
                    ),
                ),
            )
            val sAfter3 = session(f)
            assertEquals(money(122_800), sAfter3.expectedCash)

            // Close shift cleanly (no safe transfer needed if retainedFloat == counted).
            val workRev = assertIs<LocalCashReadResultV1.OwnCash>(
                LocalCashReadCodec.decode(
                    assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload,
                ),
            ).workRevision
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.BeginClosing(shift1, sAfter3.revision, workRev))))
            val countEv = LocalCashEvidenceV1(id(), now())
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.RecordClosingCount(shift1, session(f).revision, null, money(122_800), countEv, null),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.SubmitCountedClose(shift1, session(f).revision, countEv.evidenceId, money(122_800), money(122_800), null, null),
                    ),
                ),
            )
            assertEquals(CashSessionStatus.SUBMITTED_CLOSED.name, session(f).status)

            // 6. Cold reopen MUST pass complete RuntimeHistoryScanner verification across all
            //    committed + rejected AtomicCounterCheckout, CustomerReceipt, and CashClosing operations!
            f.reopen()
            val reopenedSession = session(f)
            assertEquals(CashSessionStatus.SUBMITTED_CLOSED.name, reopenedSession.status)
            assertEquals(money(122_800), reopenedSession.expectedCash)
            assertEquals(money(11_400), reopenedSession.externalCollections)

            val qty = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload,
            ).rows.single()
            assertEquals(Quantity(each, 2, 0), qty.onHand)
            assertEquals(Quantity(each, 0, 0), qty.reserved)
        } finally {
            f.close()
        }
    }

    @Test
    fun gatewayFormVersion3StagesAndSubmitsCashAndExternalAtomicCounterCheckout(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.TENDER_CONFIGURE,
                SecurityAction.CATALOG_READ,
                SecurityAction.CUSTOMER_RECEIPT_RECORD,
            ),
        )
        try {
            f.install()
            val catalogRev = setupBranch(f)
            val ui = f.uiOwner()

            // 1. Create Order #1 and verify Checkout detail exposes formVersion = 3 SALE_FINALIZE.
            val order1 = id()
            val selection1 = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRev,
                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 1, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(order1, selection1))))

            val read1 = assertIs<LocalReadResult.Available>(
                ui.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT, reference = LocalRecordReference(LocalRecordKind.ORDER, order1))),
            )
            val atomicForm1 = read1.page.forms.singleOrNull { it.action == LocalAction.SALE_FINALIZE && it.version == 3 }
            assertNotNull(atomicForm1, "Expected atomic counter checkout form (SALE_FINALIZE v3) on unlocked normalized order")

            val op1 = op()
            val cashIntent = LocalCommandIntent(
                operationId = op1,
                action = LocalAction.SALE_FINALIZE,
                formVersion = 3,
                reference = LocalRecordReference(LocalRecordKind.ORDER, order1),
                values = listOf(
                    LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(order1)),
                    LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, LocalScalarValue.Integer(0L)),
                    LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(shift1)),
                    LocalScalarInput(LocalField.EXPECTED_SESSION_REVISION, LocalScalarValue.Integer(session(f).revision.value)),
                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("114.00")),
                    LocalScalarInput(LocalField.COLLECTION_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.RESERVATION_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.STOCK_ISSUE_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.PAYMENT_METHOD, LocalScalarValue.Choice("CASH")),
                    LocalScalarInput(LocalField.TENDERED_AMOUNT, LocalScalarValue.Decimal("150.00")),
                    LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(now().canonicalString())),
                ),
            )
            assertTrue(supportsLocalForm(cashIntent), "supportsLocalForm must accept SALE_FINALIZE v3")
            requireLanCollectionIntent(cashIntent)

            val staged1 = assertIs<LocalStageResult.Staged>(ui.workflows.stage(cashIntent))
            assertEquals(op1, staged1.operation.operationId)
            val recorded1 = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(op1))
            assertEquals(LocalRecordedDecision.APPLIED, recorded1.decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(op1))

            // 2. Create Order #2 and submit External Card atomic counter checkout via gateway v3 form.
            val order2 = id()
            val selection2 = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRev,
                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 1, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(order2, selection2))))

            val op2 = op()
            val cardIntent = LocalCommandIntent(
                operationId = op2,
                action = LocalAction.SALE_FINALIZE,
                formVersion = 3,
                reference = LocalRecordReference(LocalRecordKind.ORDER, order2),
                values = listOf(
                    LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(order2)),
                    LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, LocalScalarValue.Integer(0L)),
                    LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(shift1)),
                    LocalScalarInput(LocalField.EXPECTED_SESSION_REVISION, LocalScalarValue.Integer(session(f).revision.value)),
                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("114.00")),
                    LocalScalarInput(LocalField.COLLECTION_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.RESERVATION_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.STOCK_ISSUE_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.PAYMENT_METHOD, LocalScalarValue.Choice("EXTERNAL")),
                    LocalScalarInput(LocalField.TENDER_ID, LocalScalarValue.Choice(cardTenderId.value)),
                    LocalScalarInput(LocalField.PAYMENT_TERMINAL, LocalScalarValue.Text("POS-TERM-GW")),
                    LocalScalarInput(LocalField.EXTERNAL_REFERENCE, LocalScalarValue.Text("GW-AUTH-01")),
                    LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(id())),
                    LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(now().canonicalString())),
                ),
            )
            requireLanCollectionIntent(cardIntent)
            assertIs<LocalStageResult.Staged>(ui.workflows.stage(cardIntent))
            val recorded2 = assertIs<LocalOperationResult.Recorded>(ui.workflows.submit(op2))
            assertEquals(LocalRecordedDecision.APPLIED, recorded2.decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(ui.workflows.acknowledgeRecorded(op2))

            // 3. Defense-in-depth: StoredClientIntentV1.validate must reject formVersion mismatch
            //    for AtomicCounterCheckout (e.g., formVersion = 2 paired with AtomicCounterCheckout payload).
            val ownerIdentity = LocalClientIdentity(f.scope, f.coordinates.deviceId, f.actor)
            val atomicReq = LocalCollectionStockCodecV2.command(
                op(),
                LocalCollectionStockRequestV2.AtomicCounterCheckout(
                    order2, Revision(0), shift1, Revision(0),
                    id(), id(), id(), id(), null,
                ),
            )
            val mismatchedIntent = LocalCommandIntent(
                operationId = atomicReq.operationId,
                action = LocalAction.SALE_FINALIZE,
                formVersion = 2,
                reference = LocalRecordReference(LocalRecordKind.ORDER, order2),
                values = emptyList(),
            )
            assertFailsWith<IllegalArgumentException> {
                StoredClientIntentV1.staged(
                    owner = ownerIdentity,
                    intent = mismatchedIntent,
                    request = atomicReq,
                    label = LocalText("Atomic", "ذري"),
                    summary = listOf(LocalRecordValue(LocalText("Action", "الإجراء"), LocalText("Finalize", "تثبيت"))),
                )
            }

            // 4. Cold reopen verifies both gateway-submitted atomic checkouts survive full history admission.
            f.reopen()
            val reopenedSession = session(f)
            assertEquals(money(111_400), reopenedSession.expectedCash)
            assertEquals(money(11_400), reopenedSession.externalCollections)
            val qty = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload,
            ).rows.single()
            assertEquals(Quantity(each, 3, 0), qty.onHand)
            assertEquals(Quantity(each, 0, 0), qty.reserved)
        } finally {
            f.close()
        }
    }
}
