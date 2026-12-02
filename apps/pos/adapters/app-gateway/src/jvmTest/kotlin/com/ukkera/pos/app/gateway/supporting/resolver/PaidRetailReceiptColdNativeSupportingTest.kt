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
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.CompanyBusinessPublicationAction
import com.ukkera.pos.security.CompanyBusinessPublicationKind
import com.ukkera.pos.security.CompanyBusinessPublicationOutput
import com.ukkera.pos.security.CompanyBusinessPublicationProposal
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.TimeSource

/** Self-authored supporting check for the native paid-sale writer and receipt sources used by #280. */
class PaidRetailReceiptColdNativeSupportingTest {
    private class Item(val code: String, val price: String, val openingUnits: Long, val openingValue: Long, val portion: DomainId) {
        val sku = DomainId.random()
        val allowance = DomainId.random()
        val orderedLine = DomainId.random()
    }

    private val a = Item("SYNTHETIC-A", "12", 10, 5_000, DomainId("b357a95c-5132-4708-8832-6d3913ec08c9"))
    private val b = Item("SYNTHETIC-B", "3.50", 20, 2_000, DomainId("94210185-03b0-450c-9909-c0e096540ada"))
    private val unit = DomainId.random()
    private val warehouse = DomainId.random()
    private val drawer = DomainId.random()
    private val cash = DomainId.random()
    private val sale = DomainId.random()
    private val order = DomainId.random()
    private val collection = DomainId.random()
    private val reservationId = DomainId("533123ac-968a-4fdc-9f2e-7a934f4359f4")
    private val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")

    @Test fun paidSaleAndTwoExactReceiptOriginalsSurviveNativeReopen(): Unit = runBlocking {
        verifyPaidSaleAndReceipts(workspace = false)
    }

    @Test fun paidSaleAndTwoExactReceiptOriginalsSurviveWorkspaceBackedReopen(): Unit = runBlocking {
        assumeTrue("Run the 257-command native workload explicitly", java.lang.Boolean.getBoolean("ukkera.pos.paidReceiptWorkspace"))
        verifyPaidSaleAndReceipts(workspace = true)
    }

    private suspend fun verifyPaidSaleAndReceipts(workspace: Boolean) {
        val fixture = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.CUSTOMER_RECEIPT_RECORD),
        )
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            fixture.install()
            configure(fixture)
            val finalize = recordPaidSale(fixture, lifetime)
            val finalized = committed(fixture.execute(finalize))
            val sold = portions(a to 1L, b to 2L)
            val original = assertIs<LocalRetailCustomerReceiptReadResultV1.NotRecorded>(fixture.receiptHead()).original
            assertEquals(LocalRetailCustomerReceiptOriginalV1(sale, fixture.actor, finalized.recordedAt, sold), original)
            assertSaleEffects(fixture)

            val firstBody = receipt(Revision(0), portions(a to 1L, b to 1L))
            val first = LocalRetailCustomerReceiptCodec.command(OperationId.random(), firstBody)
            val firstResult = committed(fixture.execute(first))
            val secondBody = receipt(Revision(1), portions(b to 1L))
            val second = LocalRetailCustomerReceiptCodec.command(OperationId.random(), secondBody)
            val secondResult = committed(fixture.execute(second))
            for ((request, body, result) in listOf(Triple(first, firstBody, firstResult), Triple(second, secondBody, secondResult))) {
                assertEquals(LocalRetailCustomerReceiptResultV1.Applied(
                    sale, request.operationId, Revision(body.expectedHeadRevision.value + 1),
                    body.receivedAt, body.receiptTimeZoneId, result.recordedAt,
                ), LocalRetailCustomerReceiptCodec.decodeResult(result.result))
            }
            val expectedHead = LocalRetailCustomerReceiptHeadViewV1(original, Revision(2), 2, sold, second.operationId)
            assertEquals(expectedHead, assertIs<LocalRetailCustomerReceiptReadResultV1.Head>(fixture.receiptHead()).value)
            val firstEvent = fixture.receiptEvent(first.operationId)
            val secondEvent = fixture.receiptEvent(second.operationId)
            assertEquals(firstBody.portions, firstEvent.portions)
            assertEquals(secondBody.portions, secondEvent.portions)
            assertEquals(finalize.operationId, firstEvent.sourceOperationId)
            assertEquals(finalize.operationId, secondEvent.sourceOperationId)
            assertEquals(firstResult.recordedAt, firstEvent.recordedAt)
            assertEquals(secondResult.recordedAt, secondEvent.recordedAt)
            assertSaleEffects(fixture)

            if (workspace) appendDrawerDefinitions(fixture, secondResult.sequence.value)
            val cold = TimeSource.Monotonic.markNow()
            fixture.reopen()
            println("Paid retail receipt original reopened in ${cold.elapsedNow()}")
            assertEquals(expectedHead, assertIs<LocalRetailCustomerReceiptReadResultV1.Head>(fixture.receiptHead()).value)
            assertEquals(firstEvent, fixture.receiptEvent(first.operationId))
            assertEquals(secondEvent, fixture.receiptEvent(second.operationId))

            for ((request, initial) in listOf(finalize to finalized, first to firstResult, second to secondResult)) {
                val identity = OperationIdentity(fixture.scope.branchId, request.operationId, fixture.actor, 1,
                    semanticDigest(fixture.scope, fixture.actor, request.command, request.payload).value)
                val recovered = assertIs<LookupReply.Found>(fixture.lookupAs(fixture.credentials, identity)).result
                assertSameOriginal(initial, recovered)
                assertSameOriginal(initial, committed(fixture.execute(request)))
                assertEquals(setOf(1L), fixture.operationCounts(request.operationId).values.toSet())
            }
            val sameIdDifferentTime = firstBody.copy(receivedAt = secondBody.receivedAt)
            assertNotEquals(firstBody.receivedAt, sameIdDifferentTime.receivedAt)
            assertIs<MutationReply.IdentityConflict>(
                fixture.execute(LocalRetailCustomerReceiptCodec.command(first.operationId, sameIdDifferentTime)),
            )
            assertEquals(expectedHead, assertIs<LocalRetailCustomerReceiptReadResultV1.Head>(fixture.receiptHead()).value)
            assertSaleEffects(fixture)
        } finally {
            lifetime.deny()
            fixture.close()
        }
    }

    private suspend fun appendDrawerDefinitions(fixture: FinancialResolverNativeFixture, lastReceiptSequence: Long) {
        assertEquals(18L, lastReceiptSequence)
        for (sequence in 19L..257L) {
            val request = LocalSalesCommands.cash(OperationId.random(),
                LocalCashRequestV1.ConfigureDrawer(DomainId.random(), "Synthetic growth drawer $sequence", Currency.EGP))
            assertEquals(sequence, committed(fixture.execute(request)).sequence.value)
        }
        println("Paid retail receipts retained at command sequence 257")
    }

    private suspend fun configure(f: FinancialResolverNativeFixture) {
        committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), DomainId.random(),
            "synthetic.paid-receipt.opening")))
        suspend fun configure(request: LocalConfigurationRequestV1) = committed(f.execute(MutationRequest(
            OperationId.random(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        for (item in listOf(a, b)) {
            val publication = LocalPublishedSkuV1(company, DomainId.random(), item.sku, DomainId.random(), Revision(1), Revision(1),
                LocalNamesV1(item.code, "صنف إيصال اختبار"), item.code, emptyList(), unit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(LocalPriceV1(DomainId.random(), Revision(1), null, 0, quantity(1), effectiveFrom = effectiveFrom,
                    unitPrice = UnitPrice.parse(Currency.EGP, item.price), inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(DomainId.random(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")))),
                unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)))
            val proposal = CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                publication.publicationId, item.sku, LocalConfigurationCodec.canonicalPublication(publication))
            val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
            val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
                f.publications.review(prepared.originalActionId)).value
            val approved = f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray())
            val signed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(approved).value.readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
        }
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null,
            LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic warehouse", "مخزن اختبار"), true)))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(DomainId.random(), LocalSalesActivity.CLOTHING,
            LocalSalesChannel.COUNTER, warehouse, true)))
        val basis = DomainId.random()
        configure(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(
            basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(a, b).map { item ->
                LocalApprovedStockLineV1(item.allowance, item.sku, warehouse, quantity(item.openingUnits), money(item.openingValue), false)
            })))
        committed(f.execute(LocalStockRelationalCommandsV2.opening(OperationId.random(), LocalGoodsReceiptRequest(
            DomainId.random(), basis, Revision(0), listOf(a, b).map { LocalStockItemVersion(it.sku, null) },
            listOf(a, b).map { item -> LocalGoodsReceiptLine(DomainId.random(), item.allowance, DomainId.random(),
                item.sku, warehouse, quantity(item.openingUnits), null, null, null, LocalReceiptDisposition.RELEASED,
                money(item.openingValue)) }, "synthetic.paid-receipt.opening"))))
        for (cashCommand in listOf(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic receipt drawer", Currency.EGP),
            LocalCashRequestV1.ConfigureCustodian(f.actor), LocalCashRequestV1.Open(cash, drawer, Revision(0), Revision(0),
                BusinessDate.parseCanonical("2026-08-01"), DomainId.random(), money(10_000), LocalCashEvidenceV1(DomainId.random(), now())))) {
            committed(f.execute(LocalSalesCommands.cash(OperationId.random(), cashCommand)))
        }
    }

    private suspend fun recordPaidSale(f: FinancialResolverNativeFixture, lifetime: LocalRetailPhysicalLifetime): MutationRequest {
        val catalog = LocalConfigurationCodec.decodePage(f.data(ReadRequest(LocalConfigurationProfile.QUERY,
            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))))
        assertEquals(setOf(a.sku, b.sku), catalog.items.map { it.id }.toSet())
        assertEquals(Revision(1), catalog.catalogRevision)
        // Exercise the same submitted order as the retained STOCK_PROOF_MISMATCH refusal.
        assertTrue(a.portion.value > b.portion.value)
        val selection = LocalOrderSelectionV1(LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP,
            checkNotNull(catalog.catalogRevision), listOf(LocalOrderLineV1(a.orderedLine, a.portion, a.sku, quantity(1)),
                LocalOrderLineV1(b.orderedLine, b.portion, b.sku, quantity(2))))
        committed(f.execute(LocalCollectionStockCodecV2.command(OperationId.random(),
            LocalCollectionStockRequestV2.CreateOrder(order, selection))))
        committed(f.execute(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Begin(
            order, Revision(0), cash, Revision(0), collection, reservationId))))
        val session = f.uiOwner()
        try {
            val start = stage(session, LocalRetailPhysicalRequest.Payment(collection))
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(start, lifetime)).value
            assertEquals(money(1_900), instruction.display.amount)
            val recording = instruction.display.recordingOperationId
            val observation = LocalRetailObservation.CashReceived(LocalRetailEvidence(DomainId.random(), now()), money(2_000), money(100))
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(observation))
            withTimeout(90_000) {
                while (true) {
                    val original = session.retailPhysical.recover(recording)
                    if (original is LocalRetailPhysicalReply.Progress && original.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(100)
                }
            }
            val apply = stage(session, LocalRetailPhysicalRequest.Apply(recording, LocalRetailObservationPhase.ORIGINAL))
            val paid = assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(apply)).value
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, paid.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(start))
            assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(apply))
        } finally { session.close() }

        val current = assertIs<LocalCollectionReadResultV1.Collection>(f.collectionRead(LocalCollectionQueryV1.Collection(collection))).value
        val reservation = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(
            f.collectionRead(LocalCollectionQueryV1.StockCut(collection)))
        assertEquals(reservationId, reservation.reservationId)
        assertEquals(money(1_900), current.collected)
        assertEquals(money(0), current.remainingPayable)
        return LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Finalize(
            order, current.orderRevision, collection, current.collectionRevision, reservation.revision, sale, DomainId.random()))
    }

    private suspend fun stage(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request))
        return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared.value)).value.operationId
    }

    private suspend fun assertSaleEffects(f: FinancialResolverNativeFixture) {
        val paid = assertIs<LocalCollectionReadResultV1.PaidSale>(f.collectionRead(LocalCollectionQueryV1.PaidSale(sale))).value
        assertEquals(money(1_900), paid.payable)
        assertEquals(portions(a to 1L, b to 2L).associate { it.portionId to it.quantity },
            paid.lines.associate { it.portionId to it.quantity })
        val ledger = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(
            f.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash))))).session
        assertEquals(money(11_900), ledger.expectedCash)
        assertEquals(money(2_000), ledger.received)
        assertEquals(money(100), ledger.change)
        for ((item, remaining, value) in listOf(Triple(a, 9L, 4_500L), Triple(b, 18L, 1_800L))) {
            val available = LocalStockQueries.decodeQuantities(f.data(LocalStockCommands.quantities(item.sku))).rows.single()
            assertEquals(quantity(remaining), available.onHand)
            assertEquals(quantity(0), available.reserved)
            val cost = LocalStockQueries.decodeCosts(f.data(LocalStockCommands.costs(item.sku))).rows.single()
            assertEquals(quantity(remaining), cost.quantity)
            assertEquals(money(value), cost.carryingValue)
        }
    }

    private suspend fun FinancialResolverNativeFixture.data(request: ReadRequest): StoredBytes =
        assertIs<ReadReply.Data>(read(request), request.query.toString()).payload

    private suspend fun FinancialResolverNativeFixture.collectionRead(query: LocalCollectionQueryV1): LocalCollectionReadResultV1 =
        LocalCollectionReadCodec.decode(data(LocalCollectionReadCodec.request(query)))

    private suspend fun FinancialResolverNativeFixture.receiptHead(): LocalRetailCustomerReceiptReadResultV1 =
        LocalRetailCustomerReceiptReadCodec.decode(data(LocalRetailCustomerReceiptReadCodec.request(LocalRetailCustomerReceiptQueryV1.Head(sale))))

    private suspend fun FinancialResolverNativeFixture.receiptEvent(operation: OperationId): LocalRetailCustomerReceiptEventViewV1 =
        assertIs<LocalRetailCustomerReceiptReadResultV1.Event>(LocalRetailCustomerReceiptReadCodec.decode(data(
            LocalRetailCustomerReceiptReadCodec.request(LocalRetailCustomerReceiptQueryV1.Event(sale, operation))))).value

    private fun receipt(revision: Revision, portions: List<LocalRetailCustomerReceiptPortionV1>) =
        LocalRetailCustomerReceiptRequestV1(sale, revision, now(), "Africa/Cairo",
            LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER, portions)

    private fun portions(vararg values: Pair<Item, Long>) =
        values.map { (item, units) -> LocalRetailCustomerReceiptPortionV1(item.portion, quantity(units)) }.sortedBy { it.portionId.value }

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, if (reply is MutationReply.Deferred) reply.reason.name else null).also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun assertSameOriginal(initial: MutationReply.Recorded, replay: MutationReply.Recorded) {
        assertTrue(replay.replayed)
        assertEquals(initial.operationId, replay.operationId)
        assertEquals(initial.originalActorId, replay.originalActorId)
        assertEquals(initial.authorityEpoch, replay.authorityEpoch)
        assertEquals(initial.sequence, replay.sequence)
        assertEquals(initial.recordedAt, replay.recordedAt)
        assertEquals(initial.committed, replay.committed)
        assertEquals(initial.code, replay.code)
        assertEquals(initial.result, replay.result)
    }

    private fun now() = UtcInstant(Clock.System.now())
    private fun quantity(units: Long) = Quantity(unit, units, 0)
    private fun money(minor: Long) = Money(Currency.EGP, minor)
}
