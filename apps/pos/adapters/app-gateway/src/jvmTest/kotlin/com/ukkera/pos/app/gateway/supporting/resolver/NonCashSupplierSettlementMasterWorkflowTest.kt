package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.sales.store.LocalSupplierCashSource
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.*

/**
 * Genuine Room/SQLite Master + LocalWorkflowGateway + cold-restart verification for #427 (#152 / #22):
 * Exercises cheque submission, bank transfer, pending reservation, bounce (zero spendable advance),
 * clearance (invoice allocation + released excess advance), excess advance allocation to a second
 * invoice, unauthorized rejection, identity/advance conflict rejection, cold restart (`reopen()`),
 * and exact idempotent replay — all verified by independent Master reads.
 */
class NonCashSupplierSettlementMasterWorkflowTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun refused(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected durable refusal, got committed: ${it.code}")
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

    private suspend fun readPayable(f: FinancialResolverNativeFixture, invoiceId: DomainId): LocalPurchasingDocumentViewV1 {
        val page = LocalPurchasingCodec.page(
            assertIs<ReadReply.Data>(
                f.read(ReadRequest(LocalPurchasingProfile.READ, LocalPurchasingCodec.query(
                    LocalPurchasingQueryV1(LocalPurchasingSectionV1.PAYABLE, id = invoiceId, includeCosts = true),
                ))),
            ).payload,
        )
        assertEquals(LocalPurchasingReadAvailabilityV1.AVAILABLE, page.availability)
        return page.documents!!.single()
    }

    private suspend fun readNonCash(
        f: FinancialResolverNativeFixture,
        settlementId: DomainId? = null,
        invoiceId: DomainId? = null,
    ): List<LocalNonCashSupplierSettlementViewV1> {
        val page = LocalSupplierSettlementCodec.nonCash(
            assertIs<ReadReply.Data>(
                f.read(ReadRequest(LocalSupplierSettlementProfile.READ_NON_CASH, LocalSupplierSettlementCodec.nonCash(
                    LocalNonCashSupplierSettlementQueryV1(invoiceId = invoiceId, id = settlementId, limit = 5),
                ))),
            ).payload,
        )
        assertNull(page.unavailableCode, "Unexpected unavailableCode=${page.unavailableCode}")
        return checkNotNull(page.settlements)
    }

    private suspend fun readAdvances(
        f: FinancialResolverNativeFixture,
        supplierId: DomainId,
    ): List<LocalSupplierAdvanceViewV1> {
        val page = LocalSupplierSettlementCodec.advances(
            assertIs<ReadReply.Data>(
                f.read(ReadRequest(LocalSupplierSettlementProfile.READ_ADVANCES, LocalSupplierSettlementCodec.advances(
                    LocalSupplierAdvanceQueryV1(supplierId = supplierId, limit = 5),
                ))),
            ).payload,
        )
        assertNull(page.unavailableCode, "Unexpected unavailableCode=${page.unavailableCode}")
        return checkNotNull(page.advances)
    }

    private suspend fun readSource(
        f: FinancialResolverNativeFixture,
        supplierId: DomainId,
        invoiceId: DomainId,
        advanceId: DomainId? = null,
    ): LocalSupplierSettlementSourceV1 = LocalSupplierSettlementCodec.source(
        assertIs<ReadReply.Data>(
            f.read(ReadRequest(LocalSupplierSettlementProfile.READ_SOURCE, LocalSupplierSettlementCodec.source(
                LocalSupplierSettlementSourceQueryV1(supplierId = supplierId, invoiceId = invoiceId, advanceId = advanceId),
            ))),
        ).payload,
    )

    private suspend fun createMatchedPayable(
        f: FinancialResolverNativeFixture,
        supplierId: DomainId,
        warehouseId: DomainId,
        productId: DomainId,
        skuId: DomainId,
        eachId: DomainId,
        taxSourceId: DomainId,
        at: UtcInstant,
        orderDate: BusinessDate,
        dueDate: BusinessDate,
        qty: Long,
        unitMinor: Long,
        poRef: String,
        invRef: String,
        itemStorageRev: Revision?,
    ): Pair<DomainId, Revision> {
        val poId = id()
        val allocId = id()
        val net = money(qty * unitMinor)
        val goods = PurchaseGoodsV1(
            skuId = skuId,
            supplierItemReference = "SUP-$poRef",
            units = PurchaseUnitsV1(productId, eachId, eachId, 0, null, null, UnitConversionRate.ratio(1, 1)),
            quantity = Quantity(eachId, qty, 0),
            unitPrice = UnitPrice.parse(Currency.EGP, "${unitMinor / 100}.${(unitMinor % 100).toString().padStart(2, '0')}"),
            discount = PercentageRate.parse("0"),
            tax = PurchaseTaxV1(taxSourceId, Revision(1), "EXEMPT", PercentageRate.parse("0")),
            net = net,
            taxAmount = money(0),
        )
        applied(
            f.execute(
                LocalPurchasingCommands.approve(
                    op(),
                    LocalApprovePurchaseOrderV1(
                        order = PurchaseOrderV1(
                            id = poId,
                            supplierId = supplierId,
                            reference = poRef,
                            orderDate = orderDate,
                            expectedDelivery = orderDate,
                            paymentTerms = "NET_30",
                            validFrom = at,
                            validUntil = null,
                            lines = listOf(PurchaseOrderLineV1(allocId, warehouseId, PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, false, orderDate, goods)),
                            charges = emptyList(),
                        ),
                        expectedSupplierRevision = Revision(1),
                        reasonCode = "synthetic.po.approve",
                    ),
                ),
            ),
        )
        val receiptId = id()
        val receiptLineId = id()
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.receivePo(
                    op(),
                    LocalPoReceiptRequestV1(
                        receiptId = receiptId,
                        orderId = poId,
                        expectedOrderRevision = Revision(1),
                        expectedBasisRevision = Revision(0),
                        items = listOf(LocalStockItemVersion(skuId, itemStorageRev)),
                        allowances = listOf(LocalPoAllowanceVersionV1(allocId, null)),
                        lines = listOf(
                            LocalPoReceiptLineV1(
                                lineId = receiptLineId,
                                allocationId = allocId,
                                sourceId = id(),
                                skuId = skuId,
                                warehouseId = warehouseId,
                                quantity = Quantity(eachId, qty, 0),
                                lotId = id(),
                                expiresAt = null,
                                disposition = LocalReceiptDisposition.RELEASED,
                            ),
                        ),
                        reasonCode = "synthetic.po.receive",
                    ),
                ),
            ),
        )
        val stockAfter = LocalStockQueries.decodeQuantities(
            assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId))).payload,
        )
        val nextItemRev = checkNotNull(stockAfter.itemStorageRevision)

        val invoiceId = id()
        val invoiceLineId = id()
        applied(
            f.execute(
                LocalPurchasingCommands.invoice(
                    op(),
                    LocalRecordSupplierInvoiceV1(
                        invoice = PurchaseInvoiceV1(
                            id = invoiceId,
                            orderId = poId,
                            supplierId = supplierId,
                            reference = invRef,
                            invoiceDate = orderDate,
                            dueDate = dueDate,
                            sourceEvidenceId = id(),
                            lines = listOf(PurchaseInvoiceLineV1(invoiceLineId, allocId, goods)),
                            charges = emptyList(),
                        ),
                        expectedOrderRevision = Revision(1),
                        expectedSupplierRevision = Revision(1),
                        reasonCode = "synthetic.inv.record",
                    ),
                ),
            ),
        )
        val matchSource = LocalPurchasingCodec.matchSourceResult(
            assertIs<ReadReply.Data>(
                f.read(ReadRequest(LocalPurchasingProfile.READ_MATCH_SOURCE, LocalPurchasingCodec.matchSource(
                    LocalPurchasingMatchSourceQueryV1(invoiceId, invoiceLineId, receiptId, receiptLineId),
                ))),
            ).payload,
        )
        assertEquals(true, matchSource.sourcePresent)
        applied(
            f.execute(
                LocalPurchasingCommands.match(
                    op(),
                    LocalMatchSupplierInvoiceV1(
                        matchId = id(),
                        invoiceId = invoiceId,
                        invoiceLineId = invoiceLineId,
                        expectedInvoiceRevision = checkNotNull(matchSource.invoiceRevision),
                        expectedProgressRevision = checkNotNull(matchSource.progressRevision),
                        expectedOrderMatchRevision = checkNotNull(matchSource.orderMatchRevision),
                        expectedOrderBillingRevision = checkNotNull(matchSource.orderBillingRevision),
                        expectedPayableRevision = matchSource.payableRevision,
                        receiptId = receiptId,
                        receiptLineId = receiptLineId,
                        expectedReceiptRevision = checkNotNull(matchSource.receiptRevision),
                        expectedReceiptBillingRevision = matchSource.receiptBillingRevision,
                        quantity = Quantity(eachId, qty, 0),
                        reasonCode = "synthetic.inv.match",
                    ),
                ),
            ),
        )
        return invoiceId to nextItemRev
    }

    @Test
    fun chequeBankTransferClearanceBounceAdvanceAndReplaySurviveReopenThroughOrdinarySupplierFlow(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            f.enrollSupervisor()
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.noncash427")))

            val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")
            val orderDate = BusinessDate(LocalDate(2026, 11, 1))
            val dueDate = BusinessDate(LocalDate(2026, 12, 1))
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val eachId = id()
            val productId = id()
            val skuId = id()
            val taxId = id()
            val warehouseId = id()
            val supplierId = id()
            val vat0 = TaxSnapshot(taxId, Revision(1), "EXEMPT", PercentageRate.parse("0"))

            val skuPub = LocalPublishedSkuV1(
                company, id(), skuId, productId, Revision(1), Revision(1),
                LocalNamesV1("Synthetic Espresso Beans", "بن إسبريسو"), "ESP-427", emptyList(), eachId, 0,
                LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(LocalPriceV1(id(), Revision(1), null, 0, Quantity(eachId, 1, 0), effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, "150"), inclusion = TaxInclusion.INCLUSIVE, tax = vat0)),
                unitDefinitions = listOf(CatalogUnit(eachId, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signedSku = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    skuPub.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(skuPub),
                ),
            ).readNativeCompanySku()
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)))))
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
            applied(f.execute(MutationRequest(op(), LocalSupplierProfileV2.COMMAND, LocalSupplierCodecV2.encode(LocalSupplierRequestV2(null, LocalSupplierV2(supplierId, LocalNamesV1("Delta Roasters", "محامص الدلتا"), true, Code.exact("SUP-427")))))))

            // Invoice 1: 100.00 EGP recognized payable (10,000 minor)
            val (invoice1, itemRev1) = createMatchedPayable(
                f, supplierId, warehouseId, productId, skuId, eachId, taxId, at, orderDate, dueDate,
                qty = 10, unitMinor = 1_000, poRef = "PO-427-1", invRef = "INV-427-1", itemStorageRev = null,
            )
            // Invoice 2: 50.00 EGP recognized payable (5,000 minor) for spending the cleared excess advance later
            val (invoice2, _) = createMatchedPayable(
                f, supplierId, warehouseId, productId, skuId, eachId, taxId, at, orderDate, dueDate,
                qty = 5, unitMinor = 1_000, poRef = "PO-427-2", invRef = "INV-427-2", itemStorageRev = itemRev1,
            )

            // 1) Unauthorized actor (supervisor lacks PURCHASING_APPROVE) is refused by Master
            val initialSrc = readSource(f, supplierId, invoice1)
            val initialInv = assertIs<LocalSupplierCashSource.Invoice>(initialSrc.source)
            val unauthCreds = f.supervisorCredentials()
            val unauthReply = f.executeAs(
                unauthCreds,
                LocalSupplierSettlementCodec.recordNonCash(
                    op(),
                    LocalRecordNonCashSupplierSettlementV1(
                        settlementId = id(),
                        allocationId = id(),
                        invoice = initialInv,
                        instrument = NonCashSettlementInstrument.CHEQUE,
                        documentaryReference = "CHQ-UNAUTH",
                        evidenceId = id(),
                        amount = money(5_000),
                        requireExternalClearance = true,
                        reasonCode = "unauthorized.attempt",
                    ),
                ),
            )
            assertIs<MutationReply.Deferred>(unauthReply)
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, unauthReply.reason)

            // 2) Ordinary supplier UI/gateway flow: open PAYABLES detail -> stage & submit PENDING 120.00 EGP CHEQUE
            //    with 20.00 EGP excess overpayment reserved (must stay off spendable advances until cleared!)
            var ownerSession: BranchUiSession? = f.uiOwner()
            val workflows = checkNotNull(ownerSession).workflows
            val payableRead = workflows.read(LocalWorkflowQuery(
                workflow = LocalWorkflow.PURCHASING,
                reference = LocalRecordReference(LocalRecordKind.SUPPLIER_PAYABLE, invoice1),
                purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.PAYABLES, includeCosts = true),
            ))
            val payablePage = assertIs<LocalReadResult.Available>(payableRead, "Payable read failed: $payableRead").page
            assertTrue(payablePage.forms.any { it.action == LocalAction.SUPPLIER_NON_CASH_RECORD },
                "Ordinary PAYABLES workflow must expose SUPPLIER_NON_CASH_RECORD form")

            val bouncedChequeId = id()
            val bouncedAllocId = id()
            val bouncedAdvId = id()
            val bouncedRecordOp = op()
            val bouncedStage = assertIs<LocalStageResult.Staged>(
                workflows.stage(
                    LocalCommandIntent(
                        operationId = bouncedRecordOp,
                        action = LocalAction.SUPPLIER_NON_CASH_RECORD,
                        formVersion = 1,
                        reference = LocalRecordReference(LocalRecordKind.SUPPLIER_PAYABLE, invoice1),
                        values = listOf(
                            LocalScalarInput(LocalField.SETTLEMENT_ID, LocalScalarValue.Identifier(bouncedChequeId)),
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(bouncedAllocId)),
                            LocalScalarInput(LocalField.INVOICE_ID, LocalScalarValue.Identifier(invoice1)),
                            LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Identifier(supplierId)),
                            LocalScalarInput(LocalField.SETTLEMENT_INSTRUMENT, LocalScalarValue.Choice(NonCashSettlementInstrument.CHEQUE.name)),
                            LocalScalarInput(LocalField.EXTERNAL_REFERENCE, LocalScalarValue.Text("CHQ-BOUNCE-001")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("120.00")),
                            LocalScalarInput(LocalField.REQUIRE_EXTERNAL_CLEARANCE, LocalScalarValue.Flag(true)),
                            LocalScalarInput(LocalField.ALLOW_EXCESS_AS_ADVANCE, LocalScalarValue.Flag(true)),
                            LocalScalarInput(LocalField.ADVANCE_ID, LocalScalarValue.Identifier(bouncedAdvId)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("cheque.pending.bounce")),
                        ),
                    ),
                ),
            )
            val bouncedSubmit = assertIs<LocalOperationResult.Recorded>(workflows.submit(bouncedStage.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, bouncedSubmit.decision, "Pending cheque submit must commit: ${bouncedSubmit.message}")
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(bouncedStage.operation.operationId))

            // Independent Master reads while cheque is PENDING_CLEARANCE
            val payableWhilePending = readPayable(f, invoice1)
            assertEquals(money(10_000), payableWhilePending.remainingDue)
            assertEquals(money(10_000), payableWhilePending.reservedSupplierCash)
            assertEquals(money(0), payableWhilePending.availableToAllocate)
            assertEquals("UNSETTLED_AWAITING_NON_CASH_CLEARANCE", payableWhilePending.settlementStatus)
            assertNull(payableWhilePending.settlementAllocations)

            val pendingView = readNonCash(f, settlementId = bouncedChequeId).single()
            assertEquals(SettlementClearanceStatus.PENDING_CLEARANCE, pendingView.status)
            assertEquals(money(10_000), pendingView.amountAppliedToInvoice)
            assertEquals(money(2_000), pendingView.excessRecordedAsAdvance)
            assertNull(pendingView.allocationId)
            assertNull(pendingView.excessAdvanceId)
            assertTrue(readAdvances(f, supplierId).isEmpty(), "Pending overpayment must NOT fund spendable advance before clearance")

            // Conflicting settlementId and conflicting reserved advanceId must be durably refused
            val pendingSrc = assertIs<LocalSupplierCashSource.Invoice>(readSource(f, supplierId, invoice1).source)
            val conflictSettlement = refused(
                f.execute(
                    LocalSupplierSettlementCodec.recordNonCash(
                        op(),
                        LocalRecordNonCashSupplierSettlementV1(
                            settlementId = bouncedChequeId,
                            allocationId = id(),
                            invoice = pendingSrc,
                            instrument = NonCashSettlementInstrument.BANK_TRANSFER,
                            documentaryReference = "WIRE-DUP-ID",
                            evidenceId = id(),
                            amount = money(1_000),
                            allowExcessAsAdvance = true,
                            newAdvanceIdForExcess = id(),
                            reasonCode = "conflict.settlement.id",
                        ),
                    ),
                ),
            )
            assertEquals("purchasing.non_cash.conflicting_settlement_id", conflictSettlement.code)

            val conflictAdvance = refused(
                f.execute(
                    LocalSupplierSettlementCodec.recordNonCash(
                        op(),
                        LocalRecordNonCashSupplierSettlementV1(
                            settlementId = id(),
                            allocationId = null,
                            invoice = pendingSrc,
                            instrument = NonCashSettlementInstrument.BANK_TRANSFER,
                            documentaryReference = "WIRE-DUP-ADV",
                            evidenceId = id(),
                            amount = money(1_000),
                            allowExcessAsAdvance = true,
                            newAdvanceIdForExcess = bouncedAdvId,
                            reasonCode = "conflict.advance.id",
                        ),
                    ),
                ),
            )
            assertEquals("purchasing.non_cash.conflicting_advance_id", conflictAdvance.code)

            // 3) Cold restart while cheque is PENDING_CLEARANCE -> verify persistence + exact replay!
            ownerSession.close(); ownerSession = null
            f.reopen()
            val pendingAfterReopen = readNonCash(f, settlementId = bouncedChequeId).single()
            assertEquals(SettlementClearanceStatus.PENDING_CLEARANCE, pendingAfterReopen.status)
            assertEquals(money(10_000), readPayable(f, invoice1).reservedSupplierCash)
            assertTrue(readAdvances(f, supplierId).isEmpty())

            // 4) Bounce the cheque through the ordinary NON_CASH_SETTLEMENTS workflow
            ownerSession = f.uiOwner()
            val workflowsAfterReopen = checkNotNull(ownerSession).workflows
            val nonCashPage = assertIs<LocalReadResult.Available>(
                workflowsAfterReopen.read(LocalWorkflowQuery(
                    workflow = LocalWorkflow.PURCHASING,
                    reference = LocalRecordReference(LocalRecordKind.SUPPLIER_NON_CASH_SETTLEMENT, bouncedChequeId),
                    purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.NON_CASH_SETTLEMENTS, includeCosts = true),
                )),
            ).page
            assertTrue(nonCashPage.forms.any { it.action == LocalAction.SUPPLIER_NON_CASH_RESOLVE },
                "Pending non-cash settlement must expose SUPPLIER_NON_CASH_RESOLVE form")

            val bounceStage = assertIs<LocalStageResult.Staged>(
                workflowsAfterReopen.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.SUPPLIER_NON_CASH_RESOLVE,
                        formVersion = 1,
                        reference = LocalRecordReference(LocalRecordKind.SUPPLIER_NON_CASH_SETTLEMENT, bouncedChequeId),
                        values = listOf(
                            LocalScalarInput(LocalField.SETTLEMENT_ID, LocalScalarValue.Identifier(bouncedChequeId)),
                            LocalScalarInput(LocalField.EXPECTED_SETTLEMENT_REVISION, LocalScalarValue.Integer(1L)),
                            LocalScalarInput(LocalField.INVOICE_ID, LocalScalarValue.Identifier(invoice1)),
                            LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Identifier(supplierId)),
                            LocalScalarInput(LocalField.SETTLEMENT_CLEARED, LocalScalarValue.Flag(false)),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("cheque.bounced")),
                        ),
                    ),
                ),
            )
            val bounceSubmit = assertIs<LocalOperationResult.Recorded>(workflowsAfterReopen.submit(bounceStage.operation.operationId))
            assertEquals(LocalRecordedDecision.APPLIED, bounceSubmit.decision, "Cheque bounce must commit: ${bounceSubmit.message}")
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflowsAfterReopen.acknowledgeRecorded(bounceStage.operation.operationId))

            // Independent reads after bounce: reservation released, zero allocation, zero spendable advance!
            val payableAfterBounce = readPayable(f, invoice1)
            assertEquals(money(10_000), payableAfterBounce.remainingDue)
            assertEquals(money(0), payableAfterBounce.reservedSupplierCash)
            assertEquals(money(10_000), payableAfterBounce.availableToAllocate)
            assertNull(payableAfterBounce.settlementAllocations)
            assertEquals(SettlementClearanceStatus.BOUNCED_REVERSED, readNonCash(f, settlementId = bouncedChequeId).single().status)
            assertTrue(readAdvances(f, supplierId).isEmpty(), "Bounced cheque MUST fund zero spendable advance credit")

            // Double-resolving a bounced cheque is durably refused
            val afterBounceSrc = assertIs<LocalSupplierCashSource.Invoice>(readSource(f, supplierId, invoice1).source)
            val doubleResolve = refused(
                f.execute(
                    LocalSupplierSettlementCodec.resolveNonCash(
                        op(),
                        LocalResolveNonCashSupplierSettlementV1(
                            settlementId = bouncedChequeId,
                            expectedSettlementRevision = Revision(2),
                            invoice = afterBounceSrc,
                            cleared = true,
                            evidenceId = id(),
                            reasonCode = "double.resolve",
                        ),
                    ),
                ),
            )
            assertEquals("purchasing.non_cash.settlement_not_found_or_already_final", doubleResolve.code)

            // 5) Bank transfer (60.00 EGP immediate clearance) through ordinary gateway flow
            val wireId = id()
            val wireAllocId = id()
            val wireStage = assertIs<LocalStageResult.Staged>(
                workflowsAfterReopen.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.SUPPLIER_NON_CASH_RECORD,
                        formVersion = 1,
                        reference = LocalRecordReference(LocalRecordKind.SUPPLIER_PAYABLE, invoice1),
                        values = listOf(
                            LocalScalarInput(LocalField.SETTLEMENT_ID, LocalScalarValue.Identifier(wireId)),
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(wireAllocId)),
                            LocalScalarInput(LocalField.INVOICE_ID, LocalScalarValue.Identifier(invoice1)),
                            LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Identifier(supplierId)),
                            LocalScalarInput(LocalField.SETTLEMENT_INSTRUMENT, LocalScalarValue.Choice(NonCashSettlementInstrument.BANK_TRANSFER.name)),
                            LocalScalarInput(LocalField.EXTERNAL_REFERENCE, LocalScalarValue.Text("WIRE-427-001")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("60.00")),
                            LocalScalarInput(LocalField.REQUIRE_EXTERNAL_CLEARANCE, LocalScalarValue.Flag(false)),
                            LocalScalarInput(LocalField.ALLOW_EXCESS_AS_ADVANCE, LocalScalarValue.Flag(false)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("bank.transfer.settled")),
                        ),
                    ),
                ),
            )
            assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(workflowsAfterReopen.submit(wireStage.operation.operationId)).decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflowsAfterReopen.acknowledgeRecorded(wireStage.operation.operationId))
            val payableAfterWire = readPayable(f, invoice1)
            assertEquals(money(4_000), payableAfterWire.remainingDue)
            assertEquals(money(6_000), payableAfterWire.allocatedPayment)
            assertEquals(money(4_000), payableAfterWire.availableToAllocate)
            assertEquals(SettlementClearanceStatus.CLEARED, readNonCash(f, settlementId = wireId).single().status)

            // 6) Second cheque (55.00 EGP against 40.00 remaining -> 15.00 excess advance) -> PENDING -> CLEAR!
            val clearedChequeId = id()
            val clearedAllocId = id()
            val clearedAdvId = id()
            val clearedChequeStage = assertIs<LocalStageResult.Staged>(
                workflowsAfterReopen.stage(
                    LocalCommandIntent(
                        operationId = op(),
                        action = LocalAction.SUPPLIER_NON_CASH_RECORD,
                        formVersion = 1,
                        reference = LocalRecordReference(LocalRecordKind.SUPPLIER_PAYABLE, invoice1),
                        values = listOf(
                            LocalScalarInput(LocalField.SETTLEMENT_ID, LocalScalarValue.Identifier(clearedChequeId)),
                            LocalScalarInput(LocalField.ALLOCATION_ID, LocalScalarValue.Identifier(clearedAllocId)),
                            LocalScalarInput(LocalField.INVOICE_ID, LocalScalarValue.Identifier(invoice1)),
                            LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Identifier(supplierId)),
                            LocalScalarInput(LocalField.SETTLEMENT_INSTRUMENT, LocalScalarValue.Choice(NonCashSettlementInstrument.CHEQUE.name)),
                            LocalScalarInput(LocalField.EXTERNAL_REFERENCE, LocalScalarValue.Text("CHQ-CLEAR-002")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(id())),
                            LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("55.00")),
                            LocalScalarInput(LocalField.REQUIRE_EXTERNAL_CLEARANCE, LocalScalarValue.Flag(true)),
                            LocalScalarInput(LocalField.ALLOW_EXCESS_AS_ADVANCE, LocalScalarValue.Flag(true)),
                            LocalScalarInput(LocalField.ADVANCE_ID, LocalScalarValue.Identifier(clearedAdvId)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("cheque.pending.clear")),
                        ),
                    ),
                ),
            )
            assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(workflowsAfterReopen.submit(clearedChequeStage.operation.operationId)).decision)
            assertIs<LocalAcknowledgementResult.Acknowledged>(workflowsAfterReopen.acknowledgeRecorded(clearedChequeStage.operation.operationId))
            assertTrue(readAdvances(f, supplierId).isEmpty(), "Excess advance must still be absent while cheque 2 is pending")

            // Clear cheque 2 via direct Master command so we can also assert exact idempotent replay after reopen!
            val preClearSrc = assertIs<LocalSupplierCashSource.Invoice>(readSource(f, supplierId, invoice1).source)
            val clearOp = op()
            val clearRequest = LocalSupplierSettlementCodec.resolveNonCash(
                clearOp,
                LocalResolveNonCashSupplierSettlementV1(
                    settlementId = clearedChequeId,
                    expectedSettlementRevision = Revision(1),
                    invoice = preClearSrc,
                    cleared = true,
                    evidenceId = id(),
                    reasonCode = "cheque.cleared",
                ),
            )
            val clearCommit = applied(f.execute(clearRequest))
            val clearResult = LocalSupplierSettlementCodec.nonCashResult(clearCommit.result)
            assertEquals(SettlementClearanceStatus.CLEARED, clearResult.status)
            assertEquals(money(4_000), clearResult.amountAppliedToInvoice)
            assertEquals(money(1_500), clearResult.excessRecordedAsAdvance)
            assertEquals(clearedAllocId, clearResult.allocationId)
            assertEquals(clearedAdvId, clearResult.excessAdvanceId)
            assertEquals(money(0), clearResult.remainingDue)
            assertEquals(money(0), clearResult.reservedTotal)

            // Independent reads: invoice 1 fully settled, excess advance 15.00 EGP now spendable!
            val payable1Settled = readPayable(f, invoice1)
            assertEquals(money(0), payable1Settled.remainingDue)
            assertEquals(money(10_000), payable1Settled.allocatedPayment)
            assertEquals(money(0), payable1Settled.reservedSupplierCash)
            assertEquals("RECOGNIZED_DUE_CLEARED_BY_SETTLEMENT", payable1Settled.settlementStatus)
            assertEquals(2, payable1Settled.settlementAllocations?.size)

            val advAfterClear = readAdvances(f, supplierId).single()
            assertEquals(clearedAdvId, advAfterClear.id)
            assertEquals(clearedChequeId, advAfterClear.paymentId)
            assertEquals(money(1_500), advAfterClear.amount)
            assertEquals(money(1_500), advAfterClear.unapplied)

            // 7) Cold restart + exact idempotent replay of clearRequest -> identical result, advance NOT doubled!
            ownerSession.close(); ownerSession = null
            f.reopen()
            val replayCommit = applied(f.execute(clearRequest))
            assertEquals(clearCommit.result, replayCommit.result)
            assertEquals(1, readAdvances(f, supplierId).size)

            // 8) Spend the cleared non-cash excess advance (15.00 EGP) on Invoice 2 through ordinary ALLOCATE_ADVANCE!
            val inv2Source = readSource(f, supplierId, invoice2, advanceId = clearedAdvId)
            val inv2Cut = assertIs<LocalSupplierCashSource.Invoice>(inv2Source.source)
            val allocAdvCommit = applied(
                f.execute(
                    LocalSupplierSettlementCodec.allocate(
                        op(),
                        LocalAllocateSupplierAdvanceV1(
                            allocationId = id(),
                            advanceId = clearedAdvId,
                            expectedAdvanceRevision = checkNotNull(inv2Source.advanceRevision),
                            expectedAdvanceAllocationRevision = checkNotNull(inv2Source.advanceAllocationRevision),
                            expectedUnappliedAdvance = checkNotNull(inv2Source.unappliedAdvance),
                            invoice = inv2Cut,
                            amount = money(1_500),
                            reasonCode = "spend.cheque.overpayment.advance",
                        ),
                    ),
                ),
            )
            val allocAdvResult = LocalSupplierSettlementCodec.allocationResult(allocAdvCommit.result)
            assertEquals(money(3_500), allocAdvResult.remainingDue)
            assertEquals(money(0), allocAdvResult.unappliedAdvance)

            // 9) Final cold restart -> verify EVERY invoice, advance, and non-cash settlement survives with exact conservation!
            f.reopen()
            val finalInv1 = readPayable(f, invoice1)
            val finalInv2 = readPayable(f, invoice2)
            val finalAdv = readAdvances(f, supplierId).single()
            val finalNonCash = readNonCash(f, invoiceId = invoice1)

            assertEquals(money(0), finalInv1.remainingDue)
            assertEquals(money(10_000), finalInv1.allocatedPayment)
            assertEquals(money(3_500), finalInv2.remainingDue)
            assertEquals(money(1_500), finalInv2.allocatedPayment)
            assertEquals(money(1_500), finalAdv.allocated)
            assertEquals(money(0), finalAdv.unapplied)
            assertEquals(3, finalNonCash.size)
            assertEquals(
                mapOf(
                    bouncedChequeId to SettlementClearanceStatus.BOUNCED_REVERSED,
                    wireId to SettlementClearanceStatus.CLEARED,
                    clearedChequeId to SettlementClearanceStatus.CLEARED,
                ),
                finalNonCash.associate { it.id to it.status },
            )
            // Also verify ordinary ADVANCES workflow accepts the non-cash-funded advance cleanly!
            val finalSession = f.uiOwner()
            try {
                val advPage = assertIs<LocalReadResult.Available>(
                    finalSession.workflows.read(LocalWorkflowQuery(
                        workflow = LocalWorkflow.PURCHASING,
                        purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.ADVANCES, includeCosts = true),
                    )),
                ).page
                assertEquals(1, advPage.records.size)
                assertEquals(clearedAdvId, advPage.records.single().reference.id)
            } finally {
                finalSession.close()
            }
        } finally {
            f.close()
        }
    }
}
