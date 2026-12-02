package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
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
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

/**
 * Native Room/SQLite integration verification for #24 (#157 / #158 / #159):
 * 1. Close-versus-payment race: BeginClosing refused while active collection exists; new collection
 *    refused while session is CLOSING; CancelClosing before submission reopens cleanly for sales.
 * 2. Mid-shift safe drop duplicate receipt refusal & exact replay; wrong-custodian refusal;
 *    insufficient cash pay-out refusal without moving drawer cash.
 * 3. Counted closing with variance, recount, counted delivery + safe receipt (plus duplicate
 *    refusal), submit, supervisor review, next shift opening with retained float on the same drawer,
 *    append-only nonmonetary close note AFTER next shift opens (without altering closed close/count/
 *    variance or new shift cash), and cold-restart native history admission.
 */
class CashClosingLifecycleNativeSupportingTest {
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
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.cash24")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val publication = LocalPublishedSkuV1(
            company, id(), sku, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic cash item", "صنف خزينة اختبار"), "CASH-24-ITEM", emptyList(), each, 0,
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
        val basis = id()
        val allocation = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(LocalApprovedStockLineV1(allocation, sku, warehouse, Quantity(each, 10, 0), money(40_000), false)),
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
                                Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000),
                            ),
                        ),
                        "synthetic.cash24.opening",
                    ),
                ),
            ),
        )
        f.enrollSupervisor()
        suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic cash drawer", Currency.EGP))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.supervisorActor))
        // Separate safe custodian (supervisor) enforces genuine two-party custody separation.
        cashCmd(LocalCashRequestV1.ConfigureSafe(safe, f.supervisorActor, "Synthetic main safe", Currency.EGP))
        cashCmd(
            LocalCashRequestV1.Open(
                shift1, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                money(100_000), LocalCashEvidenceV1(id(), at),
            ),
        )
    }

    private suspend fun readCash(
        f: FinancialResolverNativeFixture,
        query: LocalCashQueryV1,
        asCredentials: LocalGatewayCredentials? = null,
    ): LocalCashReadResultV1 {
        val reply = if (asCredentials == null) f.read(LocalCashReadCodec.request(query))
        else f.readAs(asCredentials, LocalCashReadCodec.request(query))
        return LocalCashReadCodec.decode(assertIs<ReadReply.Data>(reply).payload)
    }

    private suspend fun session(f: FinancialResolverNativeFixture, sessionId: DomainId, asCredentials: LocalGatewayCredentials? = null): LocalCashSessionViewV1 =
        assertIs<LocalCashReadResultV1.Session>(readCash(f, LocalCashQueryV1.Session(sessionId), asCredentials)).session

    private suspend fun ownCash(f: FinancialResolverNativeFixture, asCredentials: LocalGatewayCredentials? = null): LocalCashReadResultV1.OwnCash =
        assertIs<LocalCashReadResultV1.OwnCash>(readCash(f, LocalCashQueryV1.OwnCash, asCredentials))

    private suspend fun safeView(f: FinancialResolverNativeFixture, sup: LocalGatewayCredentials): LocalCashReadResultV1.Safe =
        assertIs<LocalCashReadResultV1.Safe>(readCash(f, LocalCashQueryV1.Safe(safe), sup))

    private suspend fun transferView(f: FinancialResolverNativeFixture, sup: LocalGatewayCredentials, transferId: DomainId): LocalCashReadResultV1.Transfer =
        assertIs<LocalCashReadResultV1.Transfer>(readCash(f, LocalCashQueryV1.Transfer(transferId), sup))

    private suspend fun collection(f: FinancialResolverNativeFixture, colId: DomainId): LocalCollectionViewV1 =
        assertIs<LocalCollectionReadResultV1.Collection>(
            LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(colId)))).payload),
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

    private suspend fun createOrder(f: FinancialResolverNativeFixture): Pair<DomainId, DomainId> {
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
                            listOf(LocalOrderLineV1(id(), portionId, sku, Quantity(each, 1, 0))),
                        ),
                    ),
                ),
            ),
        )
        return orderId to portionId
    }

    private suspend fun payAndFinalize(f: FinancialResolverNativeFixture, owner: BranchUiSession, colId: DomainId): DomainId {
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
        return saleId
    }

    @Test
    fun closeVersusPaymentRaceMidShiftDuplicateSafeReceiptAndAppendOnlyPostNextShiftReviewSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.CASH_TRANSFER, SecurityAction.CASH_RECEIVE, SecurityAction.CASH_REVIEW,
            ),
            extraSupervisorActions = setOf(
                SecurityAction.CASH_RECEIVE, SecurityAction.CASH_REVIEW, SecurityAction.CASH_READ, SecurityAction.CASH_OPEN,
            ),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f)
            owner = f.uiOwner()
            val supCreds = f.supervisorCredentials()

            // 1. Close-versus-payment race (#159):
            // 1a. Start a retail collection -> BeginClosing MUST be refused while collection is active/unfinalized.
            val (order1, _) = createOrder(f)
            val col1 = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(order1, Revision(0), shift1, session(f, shift1).revision, col1, id()),
                    ),
                ),
            )
            val ownBeforeClose = ownCash(f)
            val blockedClose = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.BeginClosing(shift1, assertNotNull(ownBeforeClose.session).revision, ownBeforeClose.workRevision),
                    ),
                ),
            )
            assertFalse(blockedClose.committed, "BeginClosing must be refused while active collection exists")
            assertEquals(CashSessionStatus.OPEN.name, session(f, shift1).status)

            // 1b. Complete payment (EGP 114.00 = 11_400 minor) & finalize -> expectedCash becomes 111_400.
            payAndFinalize(f, owner, col1)
            assertEquals(money(111_400), session(f, shift1).expectedCash)

            // 1c. BeginClosing now succeeds -> status becomes CLOSING.
            val ownReady = ownCash(f)
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.BeginClosing(shift1, assertNotNull(ownReady.session).revision, ownReady.workRevision),
                    ),
                ),
            )
            assertEquals(CashSessionStatus.CLOSING.name, session(f, shift1).status)

            // 1d. Starting a NEW order/sale while drawer is CLOSING MUST be refused (close-vs-payment race: CLOSING_BLOCKED).
            val blockedCreate = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            id(),
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 1, 0))),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(blockedCreate.committed, "New order must be refused while cash session is CLOSING")
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.CLOSING_BLOCKED), LocalSalesResultCodec.decode(blockedCreate.result))

            // 1e. CancelClosing BEFORE submission safely returns drawer to OPEN -> new order + collection now succeed!
            applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.CancelClosing(shift1, session(f, shift1).revision))))
            assertEquals(CashSessionStatus.OPEN.name, session(f, shift1).status)
            val (order2, _) = createOrder(f)
            val col2 = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(order2, Revision(0), shift1, session(f, shift1).revision, col2, id()),
                    ),
                ),
            )
            payAndFinalize(f, owner, col2)
            assertEquals(money(122_800), session(f, shift1).expectedCash)

            // 2. Insufficient cash pay-out refused without moving balance; mid-shift safe drop + duplicate receipt refusal (#157/#159).
            val overPayOut = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.NonSale(
                            shift1, session(f, shift1).revision, id(), NonSaleCashKind.OPERATING_EXPENSE,
                            money(200_000), LocalCashEvidenceV1(id(), now()), "synthetic.over.payout",
                        ),
                    ),
                ),
            )
            assertFalse(overPayOut.committed, "Insufficient cash pay-out must be refused")
            assertEquals(money(122_800), session(f, shift1).expectedCash)

            // Mid-shift safe drop of EGP 500.00 (50_000 minor).
            val midDropId = id()
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.DropToSafe(
                            shift1, session(f, shift1).revision, midDropId, safe,
                            safeView(f, supCreds).revision, money(50_000), LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            val midPending = transferView(f, supCreds, midDropId)
            assertFalse(midPending.closingDisposition)
            assertNull(midPending.receivedAt)

            // Wrong custodian (cashier/owner, NOT safe custodian) attempting ReceiveSafe is denied.
            val wrongReceive = f.execute(
                LocalSalesCommands.cash(
                    op(),
                    LocalCashRequestV1.ReceiveSafe(
                        midDropId, midPending.revision, midPending.senderSessionRevision,
                        midPending.receivingCustodyRevision, LocalCashEvidenceV1(id(), now()),
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(wrongReceive).reason)

            // Authorized safe custodian (supervisor) acknowledges mid-shift drop -> safe increases by 50_000.
            val midReceiptReq = LocalSalesCommands.cash(
                op(),
                LocalCashRequestV1.ReceiveSafe(
                    midDropId, midPending.revision, midPending.senderSessionRevision,
                    midPending.receivingCustodyRevision, LocalCashEvidenceV1(id(), now()),
                ),
            )
            val midAck = applied(f.executeAs(supCreds, midReceiptReq))
            val midSettled = transferView(f, supCreds, midDropId)
            assertNotNull(midSettled.receivedAt)
            assertEquals(money(50_000), safeView(f, supCreds).received)
            assertEquals(money(72_800), session(f, shift1).expectedCash)

            // Duplicate mid-shift ReceiveSafe with current revisions & fresh operationId is REFUSED!
            val dupMidReq = LocalSalesCommands.cash(
                op(),
                LocalCashRequestV1.ReceiveSafe(
                    midDropId, midSettled.revision, midSettled.senderSessionRevision,
                    midSettled.receivingCustodyRevision, LocalCashEvidenceV1(id(), now()),
                ),
            )
            val dupMidReply = assertIs<MutationReply.Recorded>(f.executeAs(supCreds, dupMidReq))
            assertFalse(dupMidReply.committed, "Duplicate mid-shift safe receipt must be refused")
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.DUPLICATE_SOURCE_ALLOCATION), LocalSalesResultCodec.decode(dupMidReply.result))
            assertEquals(money(50_000), safeView(f, supCreds).received)

            // Exact original mid-shift receipt replays identically.
            val midReplay = assertIs<MutationReply.Recorded>(f.executeAs(supCreds, midReceiptReq))
            assertTrue(midReplay.committed && midReplay.replayed)
            assertEquals(midAck.result, midReplay.result)

            // 3. Counted closing with variance, recount, counted delivery, receipt, submit, review, next shift, and post-shift note (#158).
            val ownClose = ownCash(f)
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.BeginClosing(shift1, assertNotNull(ownClose.session).revision, ownClose.workRevision),
                    ),
                ),
            )
            // Initial count (70_000 -> variance -2_800), then recount (72_000 -> variance -800).
            val count1Ev = LocalCashEvidenceV1(id(), now())
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.RecordClosingCount(shift1, session(f, shift1).revision, null, money(70_000), count1Ev),
                    ),
                ),
            )
            val count2Ev = LocalCashEvidenceV1(id(), now())
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.RecordClosingCount(
                            shift1, session(f, shift1).revision, count1Ev.evidenceId, money(72_000),
                            count2Ev, "synthetic.recount.verified",
                        ),
                    ),
                ),
            )
            // Deliver 52_000 to safe, retain 20_000 float for incoming shift.
            val closeDropId = id()
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.DeliverCountedClose(
                            shift1, session(f, shift1).revision, count2Ev.evidenceId, money(72_000), money(20_000),
                            closeDropId, safe, safeView(f, supCreds).revision, LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            val closePending = transferView(f, supCreds, closeDropId)
            assertTrue(closePending.closingDisposition)
            assertEquals(money(52_000), closePending.amount)
            applied(
                f.executeAs(
                    supCreds,
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.ReceiveSafe(
                            closeDropId, closePending.revision, closePending.senderSessionRevision,
                            closePending.receivingCustodyRevision, LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            assertEquals(money(102_000), safeView(f, supCreds).received)

            // Submit counted close with variance reason.
            val closeSettled = transferView(f, supCreds, closeDropId)
            applied(
                f.execute(
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.SubmitCountedClose(
                            shift1, session(f, shift1).revision, count2Ev.evidenceId, money(72_000), money(20_000),
                            closeSettled.revision, "synthetic.small.shortage",
                        ),
                    ),
                ),
            )
            val submitted = session(f, shift1)
            assertEquals(CashSessionStatus.SUBMITTED_CLOSED.name, submitted.status)
            assertEquals(money(72_000), submitted.counted)
            assertEquals(money(20_000), submitted.retainedFloat)
            assertEquals(money(-800), submitted.variance)

            // Supervisor reviews shift1 -> REVIEWED.
            applied(
                f.executeAs(
                    supCreds,
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.Review(
                            shift1, submitted.revision, LocalCashEvidenceV1(id(), now()), "synthetic.supervisor.reviewed",
                        ),
                    ),
                ),
            )
            val reviewed = session(f, shift1)
            assertEquals(CashSessionStatus.REVIEWED.name, reviewed.status)

            // Incoming cashier (supervisor) opens shift2 on the SAME drawer counting retained float (20_000).
            val shift2 = id()
            applied(
                f.executeAs(
                    supCreds,
                    LocalSalesCommands.cash(
                        op(),
                        LocalCashRequestV1.Open(
                            shift2, drawer, Revision(2), Revision(0), BusinessDate(LocalDate(2026, 10, 24)), id(),
                            money(20_000), LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            assertEquals(money(20_000), session(f, shift2, supCreds).expectedCash)
            assertEquals(CashSessionStatus.OPEN.name, session(f, shift2, supCreds).status)

            // Append-only nonmonetary explanation note appended to shift1 AFTER shift2 is open!
            val noteReq = MutationRequest(
                op(),
                LocalCashCloseNoteCodec.COMMAND,
                LocalCashCloseNoteCodec.encode(
                    LocalCashCloseNoteRequestV1(
                        sessionId = shift1,
                        expectedSessionRevision = reviewed.revision,
                        expectedLatestNoteId = null,
                        evidence = LocalCashEvidenceV1(id(), now()),
                        reason = "synthetic.post.shift.explanation",
                    ),
                ),
            )
            val noteRecorded = assertIs<LocalCashCloseNoteResultV1.Recorded>(
                LocalCashCloseNoteCodec.result(applied(f.executeAs(supCreds, noteReq)).result),
            )
            assertEquals("synthetic.post.shift.explanation", noteRecorded.note.reason)
            // Original shift1 immutable totals/count/variance AND shift2 cash are untouched.
            assertEquals(reviewed, session(f, shift1))
            assertEquals(money(20_000), session(f, shift2, supCreds).expectedCash)

            // Self-review note by shift1 custodian is refused (SELF_REVIEW).
            val selfNoteReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalCashCloseNoteCodec.COMMAND,
                        LocalCashCloseNoteCodec.encode(
                            LocalCashCloseNoteRequestV1(
                                sessionId = shift1,
                                expectedSessionRevision = reviewed.revision,
                                expectedLatestNoteId = noteRecorded.note.id,
                                evidence = LocalCashEvidenceV1(id(), now()),
                                reason = "synthetic.self.note.refused",
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(selfNoteReply.committed)
            assertEquals(
                LocalCashCloseNoteResultV1.Refused(LocalCashCloseNoteRefusalV1.SELF_REVIEW),
                LocalCashCloseNoteCodec.result(selfNoteReply.result),
            )

            // Cold restart verifies every cash session, safe balance, review, and close note survives native admission!
            owner.close(); owner = null
            f.reopen()
            val coldSup = f.supervisorCredentials()
            assertEquals(CashSessionStatus.REVIEWED.name, session(f, shift1).status)
            assertEquals(money(72_000), session(f, shift1).counted)
            assertEquals(money(-800), session(f, shift1).variance)
            assertEquals(money(102_000), safeView(f, coldSup).received)
            assertEquals(money(20_000), session(f, shift2, coldSup).expectedCash)
            val coldNotes = assertIs<LocalCashCloseNotesPageV1.Page>(
                LocalCashCloseNoteCodec.page(
                    assertIs<ReadReply.Data>(f.readAs(coldSup, LocalCashCloseNoteCodec.request(LocalCashCloseNoteQueryV1(shift1, review = true)))).payload,
                ),
            )
            assertEquals(1L, coldNotes.totalNotes)
            assertEquals("synthetic.post.shift.explanation", coldNotes.notes.single().reason)
        } finally {
            owner?.close()
            f.close()
        }
    }
}
