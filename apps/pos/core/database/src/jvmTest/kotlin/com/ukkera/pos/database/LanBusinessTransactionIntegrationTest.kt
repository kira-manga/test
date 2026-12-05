package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.DesktopLocalBranchRuntime
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.PurchaseGoodsV1
import com.ukkera.pos.inventory.PurchaseOrderLineV1
import com.ukkera.pos.inventory.PurchaseOrderV1
import com.ukkera.pos.inventory.PurchaseReceiptCostBasisV1
import com.ukkera.pos.inventory.PurchaseTaxV1
import com.ukkera.pos.inventory.PurchaseUnitsV1
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.math.BigDecimal
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Self-authored, NOT independent. Supporting production integration bound to frozen
 * qa/pos/designs/lan-master-client-v1/{cases,fixtures}.json: LAN-D01/D02/D03/D04/D06/D07/D11
 * and LAN-A07. No frozen oracle is edited. Genuine desktop provisioner, head approval,
 * protected authentication, Room, normalized stock and native history; business rows are
 * created only by production commands. Two independently authenticated sessions of ONE
 * expressly multi-session owner on ONE same-device native connection are NOT two admitted
 * OS Client processes. Counted non-sale cash and zero-total sales are supporting variants,
 * NOT F-RETAIL's paid sales. No TCP, UI convergence, process-kill, external-paid, native
 * Windows/macOS, device withdrawal or full-case pass is claimed by this class.
 */
class LanBusinessTransactionIntegrationTest {
    private fun next() = DomainId.random()
    private fun op() = OperationId.random()
    private fun egp(minor: Long) = Money(Currency.EGP, minor)
    private fun evidence() = LocalCashEvidenceV1(next(), TEST_TIME)
    private val each = testId(21_001)
    private val sku = testId(21_002)
    private val warehouse = testId(21_003)
    private val drawer = testId(21_004)
    private val cashSession = testId(21_005)

    private fun cash(request: LocalCashRequestV1, operation: OperationId = op()) = MutationRequest(operation,
        LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(request))
    private fun cashIntent(id: OperationId, input: LocalCashRequestV1.NonSale): LocalCommandIntent =
        LocalCommandIntent(id, LocalAction.CASH_NON_SALE, 1, null, listOf(
            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(input.sessionId)),
            LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(input.expectedRevision.value)),
            LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(input.sourceId)),
            LocalScalarInput(LocalField.MODE, LocalScalarValue.Choice(input.kind.name)),
            LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal(BigDecimal.valueOf(input.amount.minor, 2).toPlainString())),
            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(input.evidence.evidenceId)),
            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(input.evidence.occurredAt.canonicalString())),
            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(input.reason))))
    private fun collection(request: LocalCollectionStockRequestV2, operation: OperationId = op()) =
        LocalCollectionStockCodecV2.command(operation, request)
    private fun recorded(reply: MutationReply) = assertIs<MutationReply.Recorded>(reply,
        "Expected durable result; deferred=${(reply as? MutationReply.Deferred)?.reason}")
    private fun applied(reply: MutationReply) = recorded(reply).also { assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}") }
    private fun sameOriginal(expected: MutationReply.Recorded, actual: MutationReply.Recorded) {
        assertEquals(expected.operationId, actual.operationId)
        assertEquals(expected.originalActorId, actual.originalActorId)
        assertEquals(expected.committed, actual.committed)
        assertEquals(expected.code, actual.code)
        assertEquals(expected.result, actual.result)
        assertEquals(expected.authorityEpoch, actual.authorityEpoch)
        assertEquals(expected.sequence, actual.sequence)
        assertEquals(expected.recordedAt, actual.recordedAt)
        assertTrue(actual.replayed)
    }
    private fun identity(f: LanBusinessNativeFixture, request: MutationRequest, normalized: StoredBytes = request.payload) =
        OperationIdentity(f.scope.branchId, request.operationId, f.actor, 1,
            semanticDigest(f.scope, f.actor, request.command, normalized).value)
    private suspend fun lookup(f: LanBusinessNativeFixture, credentials: LocalGatewayCredentials, request: MutationRequest) =
        f.endpoint.lookup(credentials, identity(f, request))
    private suspend fun balance(f: LanBusinessNativeFixture, credentials: LocalGatewayCredentials = f.credentials) =
        assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(
            f.endpoint.read(credentials, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashSession)))).payload)).session
    private suspend fun ownCash(f: LanBusinessNativeFixture) = assertIs<LocalCashReadResultV1.OwnCash>(LocalCashReadCodec.decode(
        assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload))
    private suspend fun order(f: LanBusinessNativeFixture, id: DomainId, credentials: LocalGatewayCredentials = f.credentials) =
        LocalOrderReadCodecV2.decode(assertIs<ReadReply.Data>(f.endpoint.read(credentials,
            LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(id)))).payload).orders.single().order
    private suspend fun stock(f: LanBusinessNativeFixture) = LocalStockQueries.decodeQuantities(
        assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload).rows.single()
    private suspend fun cost(f: LanBusinessNativeFixture) = LocalStockQueries.decodeCosts(
        assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(sku))).payload).rows.single()
    private fun selection(quantity: Long = 1, line: DomainId = next(), portion: DomainId = next()) =
        LocalOrderSelectionV1(LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
            listOf(LocalOrderLineV1(line, portion, sku, Quantity(each, quantity, 0))))

    private suspend fun openCash(f: LanBusinessNativeFixture) {
        applied(f.execute(cash(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic LAN drawer", Currency.EGP))))
        applied(f.execute(cash(LocalCashRequestV1.ConfigureCustodian(f.actor))))
        applied(f.execute(cash(LocalCashRequestV1.Open(cashSession, drawer, Revision(0), Revision(0),
            BusinessDate(LocalDate(2026, 10, 23)), next(), egp(100_000), evidence()))))
    }
    private suspend fun prepareStock(f: LanBusinessNativeFixture, units: Long) {
        val receipt = prepareOpening(f, units, 4_000, next())
        applied(f.execute(LocalStockRelationalCommandsV2.opening(op(), receipt)))
    }

    private suspend fun prepareOpening(f: LanBusinessNativeFixture, units: Long, unitCostMinor: Long,
        sourceId: DomainId): LocalGoodsReceiptRequest {
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), next(), "synthetic.opening")))
        val published = LocalPublishedSkuV1(CompanyScope(f.scope.organizationId, f.scope.companyId), next(), sku,
            testId(21_006), Revision(1), Revision(1), LocalNamesV1("Synthetic LAN SKU", "صنف اختبار"),
            "LAN-SUPPORTING", emptyList(), each, 0, LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL,
            false, true, true, true, emptyList(), listOf(LocalPriceV1(testId(21_007), Revision(1), null, 0,
                Quantity(each, 1, 0), effectiveFrom = TEST_TIME, unitPrice = UnitPrice.parse(Currency.EGP, "0"), inclusion = TaxInclusion.EXCLUSIVE,
                tax = TaxSnapshot(testId(21_008), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")))),
            unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)))
        val proposal = CompanyBusinessPublicationProposal(published.company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            published.publicationId, sku, LocalConfigurationCodec.canonicalPublication(published))
        val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
        val signed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(f.publications.approve(
            reviewed, "head.one", "synthetic-head-pass-2026".toCharArray())).value.readNativeCompanySku()
        suspend fun configure(request: LocalConfigurationRequestV1) = applied(f.execute(MutationRequest(op(),
            LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))
        configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null,
            LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic warehouse", "مخزن اختبار"), true)))
        val basis = next(); val allocation = next()
        configure(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.OPENING,
            null, TEST_TIME, null, listOf(LocalApprovedStockLineV1(allocation, sku, warehouse,
                Quantity(each, units, 0), egp(units * unitCostMinor), false)))))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(next(), LocalSalesActivity.CLOTHING,
            LocalSalesChannel.COUNTER, warehouse, true)))
        return LocalGoodsReceiptRequest(next(), basis, Revision(0),
            listOf(LocalStockItemVersion(sku, null)), listOf(LocalGoodsReceiptLine(next(), allocation, sourceId, sku, warehouse,
                Quantity(each, units, 0), null, null, null, LocalReceiptDisposition.RELEASED, egp(units * unitCostMinor))),
            "synthetic.opening")
    }
    /** Both callers reach the start barrier; outcome is asserted from durable state, never timing. */
    private suspend fun race(first: suspend () -> MutationReply, second: suspend () -> MutationReply): List<MutationReply> = coroutineScope {
        val gate = CompletableDeferred<Unit>(); val ready = List(2) { CompletableDeferred<Unit>() }
        val jobs = listOf(first, second).mapIndexed { index, action -> async(Dispatchers.Default) {
            ready[index].complete(Unit); gate.await(); action()
        } }
        ready.forEach { it.await() }; gate.complete(Unit); jobs.awaitAll()
    }

    /** Self-authored supporting cut for OI-009 OPENING and OI-010 SAME-POOL, with genuine native Master custody. */
    @Test fun nativeOpeningReplyLossKeepsOneOriginalAfterReopen(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(additionalReadActions = setOf(SecurityAction.PURCHASING_READ))
            val source = DomainId("71000000-0000-4000-8000-000000000201")
            val opening = prepareOpening(f, 10, 2_000, source)
            val initial = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(sku))).payload)
            assertNull(initial.itemStorageRevision)
            assertTrue(initial.rows.isEmpty())

            val original = LocalStockRelationalCommandsV2.opening(op(), opening)
            val retainedInputs = f.openingRequestFiles()
            val inputName = retainedInputs.name("opening-original")
            retainedInputs.create(inputName, original.payload.copyBytes())
            fun savedRequest(): MutationRequest {
                val payload = StoredBytes(checkNotNull(retainedInputs.read(inputName, original.payload.size)))
                val saved = assertIs<LocalStockRelationalCommand.Receive>(LocalStockRelationalCommandsV2.decode(payload))
                assertTrue(saved.opening)
                assertEquals(source, saved.request.lines.single().sourceId)
                return MutationRequest(saved.operationId, StockStreamingCommandsV2.STOCK, payload)
            }
            val notSent = assertIs<LookupReply.AbsentAtCurrentWriter>(lookup(f, f.credentials, savedRequest()))
            assertEquals(original.operationId, notSent.operationId)
            assertTrue(f.operationCounts(original.operationId).values.all { it == 0L })

            val committedBeforeReply = CompletableDeferred<MutationReply.Recorded>()
            val caller = async {
                val committed = applied(f.execute(savedRequest()))
                committedBeforeReply.complete(committed)
                awaitCancellation()
            }
            val committed = try {
                withTimeout(30_000) { committedBeforeReply.await() }
            } finally {
                caller.cancelAndJoin()
            }
            assertTrue(caller.isCancelled)
            assertFalse(committed.replayed)
            assertEquals(f.actor, committed.originalActorId)
            val receiptResult = LocalStockRelationalCommandsV2.decodeResult(original.payload, committed.result)
            assertEquals(LocalStockResultKind.OPENED, receiptResult.kind)
            assertEquals(opening.receiptId, receiptResult.documentId)
            val once = mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L)
            assertEquals(once, f.operationCounts(original.operationId))

            f.reopen()
            val saved = savedRequest()
            assertEquals(original.operationId, saved.operationId)
            assertEquals(original.payload, saved.payload)
            sameOriginal(committed, assertIs<LookupReply.Found>(lookup(f, f.credentials, saved)).result)
            val other = f.credentials(f.secondSession())
            for (replay in race({ f.execute(saved) }, { f.endpoint.execute(other, saved) })) {
                sameOriginal(committed, applied(replay))
            }

            val revised = LocalGoodsReceiptRequest(opening.receiptId, opening.basisId, opening.expectedBasisRevision,
                opening.items, listOf(opening.lines.single().copy(quantity = Quantity(each, 11, 0), originalValue = egp(22_000))),
                opening.reasonCode)
            assertIs<MutationReply.IdentityConflict>(f.execute(LocalStockRelationalCommandsV2.opening(original.operationId, revised)))
            val duplicate = LocalStockRelationalCommandsV2.opening(op(), opening)
            val refused = recorded(f.execute(duplicate))
            assertFalse(refused.committed)
            assertEquals(LocalStockFailure.SOURCE_ALREADY_USED,
                LocalStockRelationalCommandsV2.decodeResult(duplicate.payload, refused.result).failure)
            assertEquals(once, f.operationCounts(duplicate.operationId))
            val newDocument = LocalGoodsReceiptRequest(next(), opening.basisId, opening.expectedBasisRevision,
                opening.items, opening.lines, opening.reasonCode)
            val duplicateNewDocument = LocalStockRelationalCommandsV2.opening(op(), newDocument)
            val refusedNewDocument = recorded(f.execute(duplicateNewDocument))
            assertFalse(refusedNewDocument.committed)
            assertEquals(LocalStockFailure.SOURCE_ALREADY_USED,
                LocalStockRelationalCommandsV2.decodeResult(duplicateNewDocument.payload, refusedNewDocument.result).failure)

            f.reopen()
            sameOriginal(refused, assertIs<LookupReply.Found>(lookup(f, f.credentials, duplicate)).result)
            sameOriginal(refusedNewDocument, assertIs<LookupReply.Found>(lookup(f, f.credentials, duplicateNewDocument)).result)
            sameOriginal(committed, assertIs<LookupReply.Found>(lookup(f, f.credentials, saved)).result)
            assertEquals(once, f.operationCounts(original.operationId))
            assertEquals(once, f.operationCounts(duplicate.operationId))
            assertEquals(once, f.operationCounts(duplicateNewDocument.operationId))
            assertEquals(Quantity(each, 10, 0), stock(f).onHand)
            assertEquals(Quantity(each, 0, 0), stock(f).reserved)
            assertEquals(egp(20_000), cost(f).carryingValue)
            val receipt = assertNotNull(LocalStockQueries.decodeReceipt(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.receiptCosts(opening.receiptId))).payload))
            assertEquals(opening.receiptId, receipt.receiptId)
            assertEquals(f.actor, receipt.recordedBy)
            assertEquals(LocalStockBasisKind.OPENING, receipt.basisKind)
            assertNull(receipt.supplierId)
            val line = receipt.lines.single()
            assertEquals(source, line.sourceId)
            assertEquals(Quantity(each, 10, 0), line.baseQuantity)
            assertEquals(egp(20_000), line.originalValue)
            assertNull(LocalStockQueries.decodeReceipt(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.receiptCosts(newDocument.receiptId))).payload))
            println("POS_143_OPENING exact_original=1 replay=2 changed_body_conflict=1 source_refusals=2 cold_refusals=2 quantity=10 value_minor=20000")
        } finally {
            withContext(NonCancellable) { f.close() }
        }
    }

    @Test fun staleOrderReplacementKeepsOneWholeWinnerAndIndependentCreatesBothSurvive(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(); prepareStock(f, 12); openCash(f)
            val second = f.credentials(f.secondSession())
            val id = next(); val original = selection()
            applied(f.execute(collection(LocalCollectionStockRequestV2.CreateOrder(id, original))))
            assertEquals(Revision(0), order(f, id).revision)
            assertEquals(Revision(0), order(f, id, second).revision)
            val x = selection(2); val y = selection(3)
            val requests = listOf(x, y).map { collection(LocalCollectionStockRequestV2.ReplaceUnlockedOrder(id, Revision(0), it)) }
            val replies = race({ f.execute(requests[0]) }, { f.endpoint.execute(second, requests[1]) }).map(::recorded)
            val winner = replies.indexOfFirst { it.committed }; assertTrue(winner >= 0)
            assertEquals(1, replies.count { it.committed })
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT), LocalSalesResultCodec.decode(replies[1 - winner].result))
            val retained = order(f, id)
            assertEquals(Revision(1), retained.revision)
            assertEquals(listOf(x, y)[winner], retained.selection)
            val ids = listOf(next(), next())
            val creates = ids.map { collection(LocalCollectionStockRequestV2.CreateOrder(it, selection())) }
            race({ f.execute(creates[0]) }, { f.endpoint.execute(second, creates[1]) }).forEach { applied(it) }
            ids.forEach { assertEquals(Revision(0), order(f, it).revision) }
            assertEquals(Quantity(each, 12, 0), stock(f).available)
            assertEquals(Quantity(each, 0, 0), stock(f).reserved)
            assertEquals(egp(48_000), cost(f).carryingValue)
            assertEquals(egp(100_000), balance(f).expectedCash)
            assertNull(retained.saleId)
            requests.forEach { assertEquals(1L, f.operationCounts(it.operationId).getValue("journal_envelope")) }
        } finally { f.close() }
    }

    @Test fun lastUnitReservationExcludesTheOtherSessionAndZeroSaleReplayNeverIssuesTwice(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(); prepareStock(f, 1); openCash(f)
            val second = f.credentials(f.secondSession())
            val ids = listOf(next(), next()); val collections = listOf(next(), next()); val reservations = listOf(next(), next())
            ids.forEach { applied(f.execute(collection(LocalCollectionStockRequestV2.CreateOrder(it, selection())))) }
            val requests = ids.indices.map { collection(LocalCollectionStockRequestV2.Begin(ids[it], Revision(0), cashSession,
                Revision(0), collections[it], reservations[it])) }
            val replies = race({ f.execute(requests[0]) }, { f.endpoint.execute(second, requests[1]) }).map(::recorded)
            val winner = replies.indexOfFirst { it.committed }; assertTrue(winner >= 0)
            assertEquals(1, replies.count { it.committed })
            assertEquals(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED), LocalSalesResultCodec.decode(replies[1 - winner].result))
            assertEquals(Quantity(each, 1, 0), stock(f).onHand)
            assertEquals(Quantity(each, 1, 0), stock(f).reserved)
            assertEquals(Quantity(each, 0, 0), stock(f).available)
            assertNull(order(f, ids[1 - winner]).collectionId)
            val sale = next()
            val finalize = collection(LocalCollectionStockRequestV2.Finalize(ids[winner], Revision(1), collections[winner],
                Revision(0), Revision(1), sale, next()))
            val deliveries = race({ f.execute(finalize) }, { f.endpoint.execute(second, finalize) }).map(::applied)
            assertEquals(1, deliveries.count { !it.replayed })
            sameOriginal(deliveries.first { !it.replayed }, deliveries.first { it.replayed })
            val counts = f.operationCounts(finalize.operationId)
            assertEquals(mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L), counts)
            assertEquals(sale, order(f, ids[winner]).saleId)
            assertEquals(Quantity(each, 0, 0), stock(f).onHand)
            assertEquals(Quantity(each, 0, 0), stock(f).reserved)
            assertEquals(egp(0), cost(f).carryingValue)
            assertEquals(egp(100_000), balance(f).expectedCash)
            repeat(3) { sameOriginal(deliveries[0], applied(f.endpoint.execute(second, finalize))) }
            assertEquals(counts, f.operationCounts(finalize.operationId))
        } finally { f.close() }
    }

    @Test fun independentZeroTotalSalesFromTwoSessionsBothCommitStockAndRetainTheirOwnResults(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(); prepareStock(f, 12); openCash(f)
            val second = f.credentials(f.secondSession())
            val ids = listOf(next(), next()); val collections = listOf(next(), next()); val reservations = listOf(next(), next())
            ids.forEach { applied(f.execute(collection(LocalCollectionStockRequestV2.CreateOrder(it, selection())))) }
            val begins = ids.indices.map { collection(LocalCollectionStockRequestV2.Begin(ids[it], Revision(0), cashSession,
                Revision(0), collections[it], reservations[it])) }
            race({ f.execute(begins[0]) }, { f.endpoint.execute(second, begins[1]) }).forEach { applied(it) }
            assertEquals(Quantity(each, 2, 0), stock(f).reserved)
            val sales = listOf(next(), next())
            val requests = ids.indices.map { collection(LocalCollectionStockRequestV2.Finalize(ids[it], Revision(1),
                collections[it], Revision(0), Revision(1), sales[it], next())) }
            val observation = observeLanBusinessStacks()
            val replies = try {
                race({ f.execute(requests[0]) }, { f.endpoint.execute(second, requests[1]) }).map(::applied)
            } finally { observation.close() }
            assertTrue(replies.none { it.replayed })
            ids.indices.forEach { index ->
                assertEquals(sales[index], order(f, ids[index]).saleId)
                sameOriginal(replies[index], assertIs<LookupReply.Found>(lookup(f, second, requests[index])).result)
                assertEquals(mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L),
                    f.operationCounts(requests[index].operationId))
            }
            assertEquals(Quantity(each, 10, 0), stock(f).onHand)
            assertEquals(Quantity(each, 0, 0), stock(f).reserved)
            assertEquals(egp(40_000), cost(f).carryingValue)
            assertEquals(egp(100_000), balance(f).expectedCash)
        } finally { f.close() }
    }

    @Test fun nonSaleExpenseAndExactFirstRefusalsRecoverFromOriginalNativeHistory(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(); openCash(f)
            val body = LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(11_400), evidence(), "Synthetic retained original cash")
            val requests = mutableListOf(cash(body))
            val results = mutableListOf(applied(f.execute(requests.single())))
            suspend fun refused(request: LocalCashRequestV1.NonSale, expected: LocalSalesResultV1) {
                val original = cash(request); requests += original
                val result = recorded(f.execute(original)); assertFalse(result.committed)
                assertEquals(expected, LocalSalesResultCodec.decode(result.result)); results += result
            }
            // Exact live first-refusal order: compatibility source requirement, allocated
            // source, revision, and then funds. None may be replaced by a plausible later one.
            refused(body.copy(kind = NonSaleCashKind.INVENTORY_SETTLEMENT),
                LocalSalesResultV1.Unavailable(LocalSalesUnavailable.SOURCE_REQUIRED))
            refused(body.copy(kind = NonSaleCashKind.OPERATING_EXPENSE, amount = egp(200_000)),
                LocalSalesResultV1.Rejected(SalesRule.DUPLICATE_SOURCE_ALLOCATION))
            refused(body.copy(sourceId = next(), kind = NonSaleCashKind.OPERATING_EXPENSE, amount = egp(200_000)),
                LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT))
            refused(body.copy(sourceId = next(), expectedRevision = Revision(1), kind = NonSaleCashKind.OPERATING_EXPENSE,
                amount = egp(200_000)), LocalSalesResultV1.Rejected(SalesRule.INSUFFICIENT_DRAWER_CASH))
            val expense = cash(body.copy(sourceId = next(), expectedRevision = Revision(1),
                kind = NonSaleCashKind.OPERATING_EXPENSE, amount = egp(1_400)))
            requests += expense; results += applied(f.execute(expense))
            assertEquals(egp(110_000), balance(f).expectedCash)
            val counts = requests.map { f.operationCounts(it.operationId) }
            f.reopen()
            requests.forEachIndexed { index, request ->
                sameOriginal(results[index], assertIs<LookupReply.Found>(lookup(f, f.credentials, request)).result)
                sameOriginal(results[index], recorded(f.execute(request)))
                assertEquals(counts[index], f.operationCounts(request.operationId))
            }
            val after = balance(f)
            assertEquals(egp(110_000), after.expectedCash)
            assertEquals(egp(11_400), after.payIns)
            assertEquals(egp(1_400), after.payOuts)
            assertEquals(Revision(2), after.revision)
        } finally { f.close() }
    }

    @Test fun tamperedMovementWrongRefusalOrMissingBeforeSourceCannotGainColdAdmission(): Unit = runBlocking {
        for (fault in listOf("movement-body", "wrong-first-refusal", "missing-source")) {
            val f = LanBusinessNativeFixture()
            try {
                f.install(); openCash(f)
                val body = LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                    egp(11_400), evidence(), "Synthetic retained cash integrity")
                applied(f.execute(cash(body)))
                val stale = cash(body.copy(sourceId = next()))
                val original = recorded(f.execute(stale)); assertFalse(original.committed)
                assertEquals(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT), LocalSalesResultCodec.decode(original.result))
                // Damage only inert SQL rows after confirmed close. Genuine original frames,
                // hashes and keys remain unchanged and are never forged to bless the damage.
                assertFalse(f.damageForColdReopen(fault, body.sourceId, stale.operationId),
                    "$fault must produce no operational client")
            } finally { f.close() }
        }
    }

    @Test fun cashDuplicateChangedBodyAndColdRecoveryRetainOriginalWithoutRepeatingCash(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(); openCash(f)
            val second = f.credentials(f.secondSession())
            val body = LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(11_400), evidence(), "Synthetic counted supporting cash")
            val request = cash(body)
            val replies = race({ f.execute(request) }, { f.endpoint.execute(second, request) }).map(::applied)
            assertEquals(1, replies.count { !it.replayed })
            sameOriginal(replies.first { !it.replayed }, replies.first { it.replayed })
            assertEquals(egp(111_400), balance(f).expectedCash)
            val counts = f.operationCounts(request.operationId)
            assertEquals(mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L), counts)
            assertIs<MutationReply.IdentityConflict>(f.endpoint.execute(second, cash(body.copy(amount = egp(22_800)), request.operationId)))
            // A different original with a stale expected revision cannot overwrite the winner.
            val stale = recorded(f.endpoint.execute(second, cash(body.copy(sourceId = next()))))
            assertFalse(stale.committed)
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT), LocalSalesResultCodec.decode(stale.result))
            assertEquals(egp(111_400), balance(f).expectedCash)
            sameOriginal(replies[0], assertIs<LookupReply.Found>(lookup(f, second, request)).result)
            f.reopen()
            sameOriginal(replies[0], assertIs<LookupReply.Found>(lookup(f, f.credentials, request)).result)
            sameOriginal(replies[0], applied(f.execute(request)))
            assertEquals(counts, f.operationCounts(request.operationId))
            assertEquals(egp(111_400), balance(f).expectedCash)
            assertEquals(Revision(1), balance(f).revision)
        } finally { f.close() }
    }

    @Test fun cancellingAnAcceptedCashWaiterPreservesTheSameLateCommitForRecovery(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        val release = CompletableDeferred<Unit>()
        try {
            f.install(); openCash(f)
            val second = f.credentials(f.secondSession())
            val request = cash(LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(11_400), evidence(), "Synthetic interrupted counted cash"))
            val entered = CompletableDeferred<Unit>()
            f.beforeCashPrepare = { context -> if (context.operationId == request.operationId) { entered.complete(Unit); release.await() } }
            val waiter = async(Dispatchers.Default) { f.execute(request) }
            withTimeout(10_000) { entered.await() } // Actual production prepare in the IMMEDIATE writer.
            assertEquals(mapOf("operation_result" to 0L, "journal_envelope" to 0L, "audit_event" to 0L, "outbox_intent" to 0L),
                f.operationCounts(request.operationId))
            waiter.cancelAndJoin()
            assertTrue(waiter.isCancelled)
            release.complete(Unit)
            // Same original races with still-capable accepted work. No new financial identity.
            val recovered = applied(f.endpoint.execute(second, request))
            assertTrue(recovered.replayed)
            assertEquals(f.actor, recovered.originalActorId)
            assertEquals(egp(111_400), balance(f).expectedCash)
            sameOriginal(recovered, assertIs<LookupReply.Found>(lookup(f, second, request)).result)
            assertEquals(mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L),
                f.operationCounts(request.operationId))
        } finally { release.complete(Unit); f.close() }
    }

    /** Self-authored supporting case mapped in durable-cash-intent-native-supporting-v1.json. */
    @Test fun nativeUiCashIntentSurvivesLostWaiterAndExistingOnlyReopen(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        var runtime: DesktopLocalBranchRuntime? = null
        val release = CompletableDeferred<Unit>()
        val operation = op()
        val body = LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
            egp(11_400), evidence(), "Synthetic counted cash intent")
        val request = cash(body, operation)
        suspend fun connect(action: LocalOriginalClientJournalAction): BranchUiSession {
            val opened = f.openUi(action).also { runtime = it }
            val auth = opened.branchGateway.signIn("owner.one", "synthetic-owner-pass-2026".toCharArray(), false)
            val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(auth).session
            assertIs<LocalSessionCheckResult.Current>(session.current())
            return session
        }
        suspend fun closeUi(session: BranchUiSession) {
            assertEquals(LocalSessionEndResult.REVOKED, session.logout())
            checkNotNull(runtime).close()
            runtime = null
        }
        try {
            f.install(authenticate = false)
            val initial = connect(LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT)
            f.login()
            openCash(f)
            val staged = assertIs<LocalStageResult.Staged>(initial.workflows.stage(cashIntent(operation, body))).operation
            assertEquals(operation, staged.operationId)
            assertEquals(LocalPendingPhase.STAGED, staged.phase)
            val absent = assertIs<LookupReply.AbsentAtCurrentWriter>(lookup(f, f.credentials, request))
            assertEquals(operation, absent.operationId)
            assertTrue(f.operationCounts(operation).values.all { it == 0L })
            closeUi(initial)

            val dispatching = connect(LocalOriginalClientJournalAction.REOPEN_EXISTING)
            val workflows = dispatching.workflows
            assertEquals(staged, assertIs<LocalPendingResult.Available>(workflows.pending()).operations.single())
            val entered = CompletableDeferred<Unit>()
            f.beforeCashPrepare = { context ->
                if (context.operationId == operation) {
                    check(entered.complete(Unit)) { "Second prepare for the original cash intent" }
                    release.await()
                }
            }
            val waiter = async(Dispatchers.Default) { workflows.submit(operation) }
            try {
                withTimeout(10_000) { entered.await() }
                assertFalse(waiter.isCompleted)
                assertTrue(f.operationCounts(operation).values.all { it == 0L })
                withTimeout(10_000) { waiter.cancelAndJoin() }
            } finally { release.complete(Unit) }
            assertTrue(waiter.isCancelled)
            val committed = assertIs<LookupReply.Found>(lookup(f, f.credentials, request)).result
            assertTrue(committed.committed)
            assertEquals(f.actor, committed.originalActorId)
            val once = mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L)
            assertEquals(once, f.operationCounts(operation))
            assertEquals(egp(111_400), balance(f).expectedCash)
            assertEquals(Revision(1), balance(f).revision)
            closeUi(dispatching)
            f.reopen()

            val restored = connect(LocalOriginalClientJournalAction.REOPEN_EXISTING)
            val recovery = restored.workflows
            val pending = assertIs<LocalPendingResult.Available>(recovery.pending()).operations.single()
            assertEquals(operation, pending.operationId)
            assertEquals(staged.summary, pending.summary)
            assertEquals(LocalPendingPhase.RECORDED_UNACKNOWLEDGED, pending.phase)
            val original = assertIs<LocalOperationResult.Recorded>(recovery.lookup(operation))
            assertEquals(LocalRecordedDecision.APPLIED, original.decision)
            assertEquals(LocalAction.CASH_NON_SALE, original.originalAction)
            assertEquals(original, recovery.submit(operation))
            assertEquals(LocalStageResult.Uncertain(operation), recovery.stage(cashIntent(operation, body.copy(amount = egp(11_401)))))
            assertIs<MutationReply.IdentityConflict>(f.execute(cash(body.copy(amount = egp(11_401)), operation)))
            sameOriginal(committed, assertIs<LookupReply.Found>(lookup(f, f.credentials, request)).result)
            assertEquals(LocalAcknowledgementResult.Acknowledged(operation), recovery.acknowledgeRecorded(operation))
            assertTrue(assertIs<LocalPendingResult.Available>(recovery.pending()).operations.isEmpty())

            val stale = op()
            val staleBody = body.copy(sourceId = next(), evidence = evidence())
            assertIs<LocalStageResult.Staged>(recovery.stage(cashIntent(stale, staleBody)))
            val rejected = assertIs<LocalOperationResult.Recorded>(recovery.submit(stale))
            assertEquals(LocalRecordedDecision.REJECTED, rejected.decision)
            assertEquals(rejected.copy(replayed = true), recovery.lookup(stale))
            assertEquals(rejected.copy(replayed = true), recovery.submit(stale))
            val refusal = assertIs<LookupReply.Found>(lookup(f, f.credentials, cash(staleBody, stale))).result
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT), LocalSalesResultCodec.decode(refusal.result))
            assertIs<LocalOperationResult.Unresolved>(recovery.lookup(op()))
            assertEquals(once, f.operationCounts(operation))
            assertEquals(once, f.operationCounts(stale))
            assertEquals(egp(111_400), balance(f).expectedCash)
            assertEquals(Revision(1), balance(f).revision)
            closeUi(restored)
            println("Native durable Cash intent verified for ${operation.value}; stale original ${stale.value}")
        } finally {
            release.complete(Unit)
            withContext(NonCancellable) {
                try { runtime?.close() } finally { f.close() }
            }
        }
    }

    /** Self-authored supporting case mapped in cash-original-current-authority-native-supporting-v1.0.1.json. */
    @Test fun nativeCashOriginalsRecoverUnderCurrentOperationScopedPolicy(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        fun assertDenied(reply: LookupReply) =
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<LookupReply.Deferred>(reply).reason)
        fun assertMutationDenied(reply: MutationReply) =
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(reply).reason)
        suspend fun activate(revision: Long, deniedResult: OperationId? = null) {
            val allow = listOf(SecurityAction.CASH_READ, SecurityAction.OPERATION_RESULT_RECOVERY).map { action ->
                PermissionGrant(Permission(action, PermissionVerb.PERFORM), f.scope, GrantEffect.ALLOW,
                    ownerAccess = OwnerAccess.OWN_ONLY, namedSubjectId = f.actor)
            }
            val grants = if (deniedResult == null) allow else allow + PermissionGrant(
                Permission(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM), f.scope, GrantEffect.DENY,
                ownerAccess = OwnerAccess.OWN_ONLY, namedSubjectId = f.actor, targetIds = setOf(DomainId(deniedResult.value)))
            val policy = ActivatedLocalPolicy(f.scope, f.actor, Revision(revision),
                grants, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null)
            f.activatePolicy(policy)
        }
        try {
            f.install()
            openCash(f)
            val body = LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(11_400), evidence(), "Synthetic cash result authority")
            val request = cash(body)
            val committed = applied(f.execute(request))
            val stale = cash(body.copy(sourceId = next(), evidence = evidence()))
            val rejected = recorded(f.execute(stale))
            assertFalse(rejected.committed)
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.REVISION_CONFLICT), LocalSalesResultCodec.decode(rejected.result))
            val unsubmitted = cash(body.copy(expectedRevision = Revision(1), sourceId = next(), evidence = evidence()))
            val foreign = f.enrollStockActor(includeRecoveryGrant = false)
            assertNotEquals(f.actor, assertIs<LocalSessionViewResult.Current>(f.endpoint.current(foreign)).view.actorId)
            for (candidate in listOf(request, stale, unsubmitted)) assertDenied(lookup(f, foreign, candidate))

            activate(1)
            f.reopen()
            val current = f.credentials
            assertEquals(f.actor, assertIs<LocalSessionViewResult.Current>(f.endpoint.current(current)).view.actorId)
            assertMutationDenied(f.endpoint.execute(current, unsubmitted))
            assertTrue(f.operationCounts(unsubmitted.operationId).values.all { it == 0L })
            assertEquals(unsubmitted.operationId, assertIs<LookupReply.AbsentAtCurrentWriter>(lookup(f, current, unsubmitted)).operationId)
            sameOriginal(committed, assertIs<LookupReply.Found>(lookup(f, current, request)).result)
            sameOriginal(rejected, assertIs<LookupReply.Found>(lookup(f, current, stale)).result)
            sameOriginal(committed, recorded(f.endpoint.execute(current, request)))
            sameOriginal(rejected, recorded(f.endpoint.execute(current, stale)))
            assertIs<LookupReply.IdentityConflict>(lookup(f, current, cash(body.copy(amount = egp(11_401)), request.operationId)))

            activate(2, request.operationId)
            f.login()
            val limited = f.credentials
            assertEquals(f.actor, assertIs<LocalSessionViewResult.Current>(f.endpoint.current(limited)).view.actorId)
            assertDenied(lookup(f, limited, request))
            assertMutationDenied(f.endpoint.execute(limited, request))
            sameOriginal(rejected, assertIs<LookupReply.Found>(lookup(f, limited, stale)).result)
            val once = mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L)
            assertEquals(once, f.operationCounts(request.operationId))
            assertEquals(once, f.operationCounts(stale.operationId))
            assertEquals(egp(111_400), balance(f).expectedCash)
            assertEquals(Revision(1), balance(f).revision)
            println("Native current-authority originals verified for ${request.operationId.value} and ${stale.operationId.value}")
        } finally { withContext(NonCancellable) { f.close() } }
    }

    /** Self-authored supporting case mapped in granular-live-permission-loss-native-supporting-v1.0.2.json. */
    @Test fun nativePermissionLossFinishesDeniedViewAndKeepsOriginalAndOtherReads(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(authenticate = false)
            val runtime = f.openUi(LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT)
            try {
                val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(runtime.branchGateway.signIn(
                    "owner.one", "synthetic-owner-pass-2026".toCharArray(), false)).session
                f.login()
                openCash(f)
                val workflow = session.workflows
                val attachment = checkNotNull(session.attachmentKey)
                val live = assertIs<LocalWorkflowLiveViews>(workflow)
                val updates = Channel<LocalWorkflowReadUpdate>(Channel.UNLIMITED)
                val policyActivated = CompletableDeferred<Unit>()
                val subscription = launch {
                    try {
                        live.readUpdates(LocalWorkflowQuery(LocalWorkflow.CASH)).collect {
                            updates.send(it)
                            // The initial page is delivered outside the writer and journal loans.
                            // Resume the same mounted subscription on the exact after-policy cut.
                            policyActivated.await()
                        }
                    }
                    finally { updates.close() }
                }
                try {
                    val first = assertIs<LocalWorkflowReadUpdate.Available>(withTimeout(10_000) { updates.receive() })
                    assertTrue(first.page.records.any { it.reference.id == cashSession })
                    val original = op()
                    val body = LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                        egp(11_400), evidence(), "Synthetic staged cash after policy loss")
                    val saved = assertIs<LocalStageResult.Staged>(workflow.stage(cashIntent(original, body))).operation
                    assertEquals(LocalPendingPhase.STAGED, saved.phase)
                    val originalPolicy = assertIs<LocalAdministrationReadResult.Available>(f.administration.readAdministration(
                        f.credentials, LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, f.actor)))
                        .view.accountDetail!!.policy
                    val remaining = originalPolicy.grants.filterNot { it.permission.action == SecurityAction.CASH_READ }
                    assertTrue(remaining.size < originalPolicy.grants.size)
                    f.activatePolicy(ActivatedLocalPolicy(f.scope, f.actor, originalPolicy.revision.next(), remaining,
                        originalPolicy.sessionPolicy, originalPolicy.throttlePolicy, originalPolicy.approvalPolicy,
                        originalPolicy.employeeCreationConfiguration))
                    policyActivated.complete(Unit)
                    assertEquals(LocalWorkflowReadUpdate.Unavailable(LocalServiceProblem.SESSION_ENDED),
                        withTimeout(10_000) { updates.receive() })
                    val finished = withTimeoutOrNull(8_000) { subscription.join(); true }
                    assertEquals(true, finished, "Denied cash view remained subscribed after the actual policy cut")
                    assertTrue(updates.tryReceive().isClosed, "Denied subscription emitted data after its terminal denial")
                    assertTrue(session.isCurrent())
                    assertIs<LocalSessionCheckResult.Current>(session.current())
                    assertEquals(attachment.copy(generation = attachment.generation + 1), session.attachmentKey)
                    val fresh = session.workflows
                    assertNotSame(workflow, fresh)
                    val cashAfter = assertIs<LocalReadResult.Available>(fresh.read(LocalWorkflowQuery(LocalWorkflow.CASH)))
                    assertTrue(cashAfter.page.records.isEmpty(), "Successor must disclose no cash session or balance")
                    val denied = assertIs<ReadReply.Unavailable>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashSession))))
                    assertEquals(ReadFailure.AUTHORIZATION_DENIED, denied.reason)
                    assertIs<LocalReadResult.Available>(fresh.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY)))
                    val recovered = assertIs<LocalOperationResult.Pending>(fresh.lookup(original)).operation
                    assertEquals(saved.operationId, recovered.operationId)
                    assertEquals(saved.summary, recovered.summary)
                    assertEquals(LocalPendingPhase.STAGED, recovered.phase)
                    assertTrue(f.operationCounts(original).values.all { it == 0L })
                    assertEquals(LocalSessionEndResult.REVOKED, session.logout())
                    println("Native granular permission cleanup verified for staged original ${original.value}")
                } catch (failure: Throwable) {
                    // Keep the first failing observation even if native retirement also refuses.
                    failure.printStackTrace()
                    throw failure
                } finally { subscription.cancelAndJoin() }
            } finally { runtime.close() }
        } finally { withContext(NonCancellable) { f.close() } }
    }

    /** Self-authored, NOT independent. Same-device native supporting binding of the EPF-03 cap consequence. */
    @Test fun nativeSessionCapActivationRevokesOldLineagesAndKeepsCashAcrossReopen(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(maximumConcurrentSessions = 3)
            openCash(f)
            val initialCash = balance(f)
            val additional = listOf(f.secondSession(), f.secondSession())
            val oldCredentials = listOf(f.credentials) + additional.map(f::credentials)
            val oldViews = oldCredentials.map {
                assertIs<LocalSessionViewResult.Current>(f.endpoint.current(it)).view
            }
            assertEquals(3, oldViews.map { it.sessionId }.toSet().size)
            assertTrue(oldViews.all { it.actorId == f.actor && it.policy.revision == Revision(0) &&
                it.policy.sessionPolicy.maximumConcurrentSessions == 3 })
            val previous = oldViews.first().policy
            val event = f.activatePolicy(ActivatedLocalPolicy(f.scope, f.actor, previous.revision.next(), previous.grants,
                LocalSessionPolicy(1), previous.throttlePolicy, previous.approvalPolicy, previous.employeeCreationConfiguration))
            assertEquals(1L, f.policyEventCount(event))
            val cashRead = LocalCashReadCodec.request(LocalCashQueryV1.Session(cashSession))
            for (old in oldCredentials) {
                assertEquals(LocalSessionViewResult.Denied, f.endpoint.current(old))
                assertEquals(ReadFailure.AUTHORIZATION_DENIED,
                    assertIs<ReadReply.Unavailable>(f.endpoint.read(old, cashRead)).reason)
            }
            for (old in additional) {
                val refreshed = f.endpoint.refresh(LocalGatewayCredentials(f.credentials.connectionId, old.refresh))
                if (refreshed is LocalAuthenticationResult.Authenticated) refreshed.tokens.destroy()
                assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), refreshed)
            }

            f.reopen()
            val fresh = assertIs<LocalSessionViewResult.Current>(f.endpoint.current(f.credentials)).view
            assertEquals(f.actor, fresh.actorId)
            assertEquals(Revision(1), fresh.policy.revision)
            assertEquals(1, fresh.policy.sessionPolicy.maximumConcurrentSessions)
            assertFalse(fresh.sessionId in oldViews.map { it.sessionId })
            suspend fun signIn(explicitDeviceMove: Boolean = false): LocalAuthenticationResult {
                val secret = "synthetic-owner-pass-2026".toCharArray()
                return try {
                    f.endpoint.signIn(f.credentials.connectionId, LocalLoginIdentifier("owner.one"), secret, explicitDeviceMove)
                } finally {
                    secret.fill('\u0000')
                }
            }
            val extraLogin = signIn()
            if (extraLogin is LocalAuthenticationResult.Authenticated) extraLogin.tokens.destroy()
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.EXPLICIT_DEVICE_MOVE_REQUIRED), extraLogin)
            assertEquals(fresh.sessionId, assertIs<LocalSessionViewResult.Current>(f.endpoint.current(f.credentials)).view.sessionId)
            val moved = assertIs<LocalAuthenticationResult.Authenticated>(signIn(explicitDeviceMove = true)).tokens
            try {
                assertEquals(LocalSessionViewResult.Denied, f.endpoint.current(f.credentials))
                val movedCredentials = f.credentials(moved)
                val movedView = assertIs<LocalSessionViewResult.Current>(f.endpoint.current(movedCredentials)).view
                assertEquals(f.actor, movedView.actorId)
                assertNotEquals(fresh.sessionId, movedView.sessionId)
                assertEquals(Revision(1), movedView.policy.revision)
                assertEquals(1, movedView.policy.sessionPolicy.maximumConcurrentSessions)
                val reopenedCash = balance(f, movedCredentials)
                assertEquals(initialCash.revision, reopenedCash.revision)
                assertEquals(initialCash.expectedCash, reopenedCash.expectedCash)
                assertEquals(1L, f.policyEventCount(event))
            } finally {
                moved.destroy()
            }
        } finally {
            withContext(NonCancellable) { f.close() }
        }
    }

    /** Self-authored supporting case mapped in native-command-session-revocation-order-supporting-v1.json. */
    @Test fun nativeAcceptedCashCommitsBeforeCompetingLogoutAndSurvivesColdRecovery(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        val release = CompletableDeferred<Unit>()
        try {
            f.install()
            openCash(f)
            val retired = f.credentials
            val successor = f.credentials(f.secondSession())
            val body = LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(11_400), evidence(), "Synthetic cash before session revocation")
            val request = cash(body)
            val entered = CompletableDeferred<Unit>()
            f.beforeCashPrepare = { context ->
                if (context.operationId == request.operationId) {
                    check(entered.complete(Unit)) { "Retained original re-entered preparation" }
                    release.await()
                }
            }
            val submitting = async(Dispatchers.Default) { f.endpoint.execute(retired, request) }
            withTimeout(10_000) { entered.await() }
            val logout = async(start = CoroutineStart.UNDISPATCHED) { f.endpoint.logout(retired) }
            try {
                assertFalse(logout.isCompleted, "Logout cannot commit while the earlier business writer is held")
                assertTrue(f.operationCounts(request.operationId).values.all { it == 0L })
                withTimeout(10_000) { submitting.cancelAndJoin() }
                assertTrue(submitting.isCancelled)
            } finally { release.complete(Unit) }
            assertEquals(LocalSignOutResult.Revoked, withTimeout(10_000) { logout.await() })
            assertEquals(LocalSessionViewResult.Denied, f.endpoint.current(retired))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<LookupReply.Deferred>(lookup(f, retired, request)).reason)
            val later = cash(body.copy(expectedRevision = Revision(1), sourceId = next(), evidence = evidence()))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED,
                assertIs<MutationReply.Deferred>(f.endpoint.execute(retired, later)).reason)
            assertTrue(f.operationCounts(later.operationId).values.all { it == 0L })

            assertEquals(f.actor, assertIs<LocalSessionViewResult.Current>(f.endpoint.current(successor)).view.actorId)
            val result = assertIs<LookupReply.Found>(lookup(f, successor, request)).result
            assertTrue(result.committed)
            assertEquals(f.actor, result.originalActorId)
            sameOriginal(result, applied(f.endpoint.execute(successor, request)))
            val once = mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L)
            assertEquals(once, f.operationCounts(request.operationId))
            assertEquals(egp(111_400), balance(f, successor).expectedCash)

            f.reopen()
            sameOriginal(result, assertIs<LookupReply.Found>(lookup(f, f.credentials, request)).result)
            assertEquals(once, f.operationCounts(request.operationId))
            assertTrue(f.operationCounts(later.operationId).values.all { it == 0L })
            assertEquals(egp(111_400), balance(f).expectedCash)
            assertEquals(Revision(1), balance(f).revision)
            println("Native logout order verified for committed ${request.operationId.value}, denied ${later.operationId.value}")
        } finally {
            release.complete(Unit)
            withContext(NonCancellable) { f.close() }
        }
    }

    /** Self-authored positive native case mapped in finite-approval-native-expiry-supporting-v1.0.1.json. */
    @Test fun finitePurchaseApprovalRetainsExactOriginalAfterExpiryAndColdReopen(): Unit = runBlocking {
        exerciseFiniteApproval(recordExpiredRefusal = false)
    }

    /** The separate refusal variant uses finite-approval-expired-refusal-native-supporting-v1.json. */
    @Test fun expiredPurchaseApprovalRefusalRetainsExactOriginalAfterColdReopen(): Unit = runBlocking {
        exerciseFiniteApproval(recordExpiredRefusal = true)
    }

    private suspend fun exerciseFiniteApproval(recordExpiredRefusal: Boolean) {
        val f = LanBusinessNativeFixture()
        try {
            f.install()
            val initial = assertIs<LocalAdministrationReadResult.Available>(f.administration.readAdministration(
                f.credentials, LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, f.actor)))
                .view.accountDetail!!.policy
            val permissions = listOf(Permission(SecurityAction.SUPPLIER_ADMINISTRATION, PermissionVerb.ADMINISTER),
                Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.PERFORM),
                Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM))
            f.activatePolicy(ActivatedLocalPolicy(f.scope, f.actor, initial.revision.next(),
                initial.grants + permissions.map { permission ->
                    PermissionGrant(permission, f.scope, GrantEffect.ALLOW,
                        PermissionLimits(egp(60_000), 24), OwnerAccess.OWN_ONLY, f.actor)
                }, initial.sessionPolicy, initial.throttlePolicy, initial.approvalPolicy, initial.employeeCreationConfiguration))
            openCash(f)
            prepareStock(f, 1)
            val supplier = next()
            val configured = LocalConfigurationRequestV1.ConfigureSupplier(null,
                LocalSupplierV1(supplier, LocalNamesV1("Synthetic finite order supplier", "مورد اختباري"), true))
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(configured))))
            val supplierQuery = ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(
                LocalConfigurationQueryV1(LocalConfigurationProfile.SUPPLIER, id = supplier)))
            val selectedSupplier = LocalConfigurationCodec.decodePage(assertIs<ReadReply.Data>(f.read(supplierQuery)).payload).items.single()
            assertEquals(supplier, selectedSupplier.id)
            assertEquals(true, selectedSupplier.active)
            val stockBefore = stock(f)
            val costBefore = cost(f)
            val cashBefore = balance(f)

            val price = UnitPrice.parse(Currency.EGP, "25")
            val goods = PurchaseGoodsV1(sku, "FIN-01",
                PurchaseUnitsV1(testId(21_006), each, each, 0, null, null, UnitConversionRate.ratio(1, 1)),
                Quantity(each, 24, 0), price, PercentageRate.parse("0"),
                PurchaseTaxV1(next(), Revision(1), "ZERO", PercentageRate.parse("0")), egp(60_000), egp(0))
            val now = Clock.System.now()
            val end = UtcInstant(now + 20.seconds)
            val order = PurchaseOrderV1(next(), supplier, "SYNTH-PO-FINITE", BusinessDate(LocalDate(2026, 11, 19)),
                null, "Synthetic payment terms", UtcInstant(now - 1.minutes), end,
                listOf(PurchaseOrderLineV1(next(), warehouse, PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, false, null, goods)), emptyList())
            val approval = LocalApprovePurchaseOrderV1(order, selectedSupplier.storageRevision, "synthetic.finite.order")
            val request = LocalPurchasingCommands.approve(op(), approval)
            val original = applied(f.execute(request))
            assertEquals(LocalPurchasingResultV1("purchasing.order_approved", order.id, Revision(1)), LocalPurchasingCodec.result(original.result))
            assertTrue(original.recordedAt < end)
            suspend fun approvedOrder(): LocalPurchasingDocumentViewV1 {
                val query = ReadRequest(LocalPurchasingProfile.READ, LocalPurchasingCodec.query(
                    LocalPurchasingQueryV1(LocalPurchasingSectionV1.ORDER, id = order.id, includeCosts = true)))
                val data = assertIs<ReadReply.Data>(f.read(query))
                return assertNotNull(LocalPurchasingCodec.page(data.payload).documents).single()
            }
            val originalView = approvedOrder()
            assertEquals(order.id, originalView.id)
            assertEquals(supplier, originalView.supplierId)
            assertEquals(goods.quantity, originalView.lines.single().baseQuantity)
            assertEquals(price, originalView.lines.single().unitPrice)
            withTimeout(30_000) { while (UtcInstant(Clock.System.now()) <= end) delay(100) }

            val refused = if (recordExpiredRefusal) {
                val lateOrder = order.copy(id = next(), reference = "SYNTH-PO-EXPIRED",
                    lines = order.lines.map { it.copy(allocationId = next()) })
                val late = LocalPurchasingCommands.approve(op(), approval.copy(order = lateOrder))
                val result = recorded(f.execute(late))
                assertFalse(result.committed)
                assertEquals(LocalPurchasingResultV1("purchasing.approval_not_current", lateOrder.id, null),
                    LocalPurchasingCodec.result(result.result))
                assertTrue(result.recordedAt >= end)
                println("Expired approval refusal retained before cold reopen")
                late to result
            } else null
            f.reopen()
            sameOriginal(original, assertIs<LookupReply.Found>(lookup(f, f.credentials, request)).result)
            sameOriginal(original, applied(f.execute(request)))
            val changed = approval.copy(order = order.copy(validUntil = UtcInstant(end.value + 1.seconds)))
            assertIs<MutationReply.IdentityConflict>(f.execute(LocalPurchasingCommands.approve(request.operationId, changed)))
            assertEquals(originalView, approvedOrder())
            assertEquals(stockBefore, stock(f))
            assertEquals(costBefore, cost(f))
            assertEquals(cashBefore, balance(f))
            assertEquals(mapOf("operation_result" to 1L, "journal_envelope" to 1L, "audit_event" to 1L, "outbox_intent" to 1L),
                f.operationCounts(request.operationId))
            if (refused != null) {
                val (late, result) = refused
                sameOriginal(result, assertIs<LookupReply.Found>(lookup(f, f.credentials, late)).result)
                sameOriginal(result, recorded(f.execute(late)))
                assertEquals(mapOf("operation_result" to 1L, "journal_envelope" to 1L,
                    "audit_event" to 1L, "outbox_intent" to 1L), f.operationCounts(late.operationId))
                val lateQuery = ReadRequest(LocalPurchasingProfile.READ, LocalPurchasingCodec.query(
                    LocalPurchasingQueryV1(LocalPurchasingSectionV1.ORDER,
                        id = LocalPurchasingCodec.result(result.result).id, includeCosts = true)))
                val page = LocalPurchasingCodec.page(assertIs<ReadReply.Data>(f.read(lateQuery)).payload)
                assertTrue(page.documents.isNullOrEmpty(), "Expired approval must not create an order")
            }
            println("Finite native approval verified after original expiry for ${request.operationId.value}")
        } finally { withContext(NonCancellable) { f.close() } }
    }

    @Test fun revokedSessionCannotExecuteReadOrRecoverButTheOtherSessionAndCommittedCashSurvive(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(); openCash(f)
            val tokens = f.secondSession(); val second = f.credentials(tokens)
            val committed = cash(LocalCashRequestV1.NonSale(cashSession, Revision(0), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(11_400), evidence(), "Synthetic pre-revocation cash"))
            val result = applied(f.endpoint.execute(second, committed))
            val detail = assertIs<LocalAdministrationReadResult.Available>(f.administration.readAdministration(f.credentials,
                LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, f.actor))).view.accountDetail!!
            assertIs<LocalCredentialAdministrationResult.Applied>(f.administration.administer(f.credentials,
                LocalAdministrationCommand(next(), LocalAdministrationAction.REVOKE_SESSION, f.actor,
                    detail.account.accountRevision, sessionId = tokens.view.sessionId)))
            val denied = cash(LocalCashRequestV1.NonSale(cashSession, Revision(1), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(22_800), evidence(), "Synthetic stale session attempt"))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(f.endpoint.execute(second, denied)).reason)
            assertIs<ReadReply.Unavailable>(f.endpoint.read(second, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashSession))))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<LookupReply.Deferred>(lookup(f, second, committed)).reason)
            assertTrue(f.operationCounts(denied.operationId).values.all { it == 0L })
            sameOriginal(result, assertIs<LookupReply.Found>(lookup(f, f.credentials, committed)).result)
            assertEquals(egp(111_400), balance(f).expectedCash)
            applied(f.execute(denied)) // Only the still-current independent session may perform it.
            assertEquals(egp(134_200), balance(f).expectedCash)
        } finally { f.close() }
    }

    @Test fun closingCutRefusesLaterCashAndOutstandingCollectionIsNotForgotten(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            f.install(); openCash(f)
            val second = f.credentials(f.secondSession())
            val currentWork = ownCash(f).workRevision
            applied(f.execute(cash(LocalCashRequestV1.BeginClosing(cashSession, Revision(0), currentWork))))
            val movement = cash(LocalCashRequestV1.NonSale(cashSession, Revision(1), next(), NonSaleCashKind.NON_SALE_PAY_IN,
                egp(11_400), evidence(), "Synthetic after-cut cash"))
            val refused = recorded(f.endpoint.execute(second, movement))
            assertFalse(refused.committed)
            assertEquals(egp(100_000), balance(f).closingExpected)
            assertEquals(egp(100_000), balance(f).expectedCash)
            applied(f.execute(cash(LocalCashRequestV1.CancelClosing(cashSession, Revision(1)))))
            prepareStock(f, 1)
            val orderId = next(); val collectionId = next()
            applied(f.execute(collection(LocalCollectionStockRequestV2.CreateOrder(orderId, selection()))))
            applied(f.execute(collection(LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cashSession,
                Revision(2), collectionId, next()))))
            val close = recorded(f.endpoint.execute(second, cash(LocalCashRequestV1.BeginClosing(cashSession,
                Revision(2), ownCash(f).workRevision))))
            assertFalse(close.committed)
            assertEquals(LocalSalesResultV1.Rejected(SalesRule.CLOSING_BLOCKED), LocalSalesResultCodec.decode(close.result))
            assertEquals(collectionId, order(f, orderId).collectionId)
            assertEquals(Quantity(each, 1, 0), stock(f).reserved)
            assertEquals(egp(100_000), balance(f).expectedCash)
        } finally { f.close() }
    }
}
