package com.ukkera.pos.app.gateway.supporting.resolver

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
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

/**
 * Native Room/SQLite integration verification for #31 (#174 / #175 / #176 / #177):
 * - #174: Dine-in, takeaway/paid-pickup, and delivery fulfillment transitions; prepared-food
 *   failed delivery / abandoned pickup REFUSES auto-restock and requires explicit waste + fee decision.
 * - #175: Courier COD collection/change/remittance in courier's own custody (never borrows cashier
 *   cash drawer or creates a second sale).
 * - #176: Supplied-unpaid incident (300 EGP supplied, 100 EGP collected -> 200 EGP unpaid), later
 *   recovery collection in current session without resale/reissue, and supervisor-authorized write-off
 *   with zero cash movement and zero employee drawer shortage.
 * - #177: Complete lifecycle + refusals survive cold-restart native history admission.
 */
class FulfillmentCodAndSuppliedUnpaidNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(minor: Long) = Money(Currency.EGP, minor)

    private val drawer = id()
    private val cash = id()
    private val safe = id()

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private suspend fun setupCashDrawer(f: FinancialResolverNativeFixture) {
        val at = UtcInstant.parseCanonical("2026-10-24T10:00:00Z")
        suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic fulfillment drawer", Currency.EGP))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.supervisorActor))
        cashCmd(LocalCashRequestV1.ConfigureSafe(safe, f.supervisorActor, "Synthetic branch safe", Currency.EGP))
        cashCmd(
            LocalCashRequestV1.Open(
                cash, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 24)), id(),
                money(100_000), LocalCashEvidenceV1(id(), at),
            ),
        )
    }

    private suspend fun currentCash(f: FinancialResolverNativeFixture): LocalCashSessionViewV1 =
        assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload),
        ).session

    private suspend fun execFulfill(f: FinancialResolverNativeFixture, req: LocalFulfillmentRequestV1): LocalFulfillmentResultV1 =
        LocalFulfillmentCodec.decodeResult(applied(f.execute(LocalFulfillmentCodec.command(op(), req))).result)

    private suspend fun execFulfillRaw(f: FinancialResolverNativeFixture, req: LocalFulfillmentRequestV1): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(f.execute(LocalFulfillmentCodec.command(op(), req)))

    private suspend fun readFulfill(f: FinancialResolverNativeFixture, fulfillmentId: DomainId): LocalFulfillmentViewV1 =
        assertIs<LocalFulfillmentReadResultV1.Found>(
            LocalFulfillmentCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalFulfillmentCodec.read(fulfillmentId))).payload),
        ).fulfillment

    private suspend fun execUnpaid(f: FinancialResolverNativeFixture, req: LocalSuppliedUnpaidRequestV1): LocalSuppliedUnpaidResultV1 =
        LocalSuppliedUnpaidCodec.decodeResult(applied(f.execute(LocalSuppliedUnpaidCodec.command(op(), req))).result)

    private suspend fun execUnpaidAs(
        f: FinancialResolverNativeFixture,
        creds: LocalGatewayCredentials,
        req: LocalSuppliedUnpaidRequestV1,
    ): LocalSuppliedUnpaidResultV1 =
        LocalSuppliedUnpaidCodec.decodeResult(applied(f.executeAs(creds, LocalSuppliedUnpaidCodec.command(op(), req))).result)

    private suspend fun execUnpaidRaw(f: FinancialResolverNativeFixture, req: LocalSuppliedUnpaidRequestV1): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(f.execute(LocalSuppliedUnpaidCodec.command(op(), req)))

    private suspend fun readUnpaid(f: FinancialResolverNativeFixture, incidentId: DomainId): LocalSuppliedUnpaidViewV1 =
        assertIs<LocalSuppliedUnpaidReadResultV1.Found>(
            LocalSuppliedUnpaidCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalSuppliedUnpaidCodec.read(incidentId))).payload),
        ).incident

    @Test
    fun fulfillmentTransitionsCourierCodCustodyAndSuppliedUnpaidIncidentsSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.DELIVERY_ASSIGNMENT,
                SecurityAction.CASH_REVIEW,
                SecurityAction.BRANCH_REPORT,
            ),
            extraSupervisorActions = setOf(SecurityAction.CASH_REVIEW, SecurityAction.BRANCH_REPORT),
        )
        try {
            f.install()
            f.enrollSupervisor()
            val supervisorCreds = f.supervisorCredentials()
            setupCashDrawer(f)
            val cashBefore = currentCash(f).expectedCash
            assertEquals(money(100_000), cashBefore)

            // 1. #174 + #175: Delivery fulfillment with Courier COD (300 EGP expected, 400 EGP tendered, 100 EGP change).
            val deliveryId = id()
            val deliverySourceDoc = id()
            val createdDelivery = assertIs<LocalFulfillmentResultV1.Recorded>(
                execFulfill(
                    f,
                    LocalFulfillmentRequestV1.Create(
                        fulfillmentId = deliveryId,
                        sourceDocumentId = deliverySourceDoc,
                        channel = LocalFulfillmentChannelV1.DELIVERY,
                        preparedFood = false,
                        totalQuantity = 2L,
                        destination = LocalDeliveryDestinationV1("Synthetic Customer", "01000000000", "12 Nile St, Cairo"),
                        courierActorId = f.actor,
                        courierCodEnabled = true,
                        codExpectedAmount = money(30_000),
                    ),
                ),
            ).fulfillment
            assertEquals(LocalFulfillmentStateV1.PENDING_HANDOVER, createdDelivery.state)
            assertEquals(LocalCodCustodyStateV1.AWAITING_COURIER_COLLECTION, createdDelivery.codState)

            // Dispatch partial -> then complete delivery -> collect COD -> remit COD to branch safe.
            val dispatched = assertIs<LocalFulfillmentResultV1.Recorded>(
                execFulfill(f, LocalFulfillmentRequestV1.DispatchDelivery(deliveryId, Revision(0), f.actor, 2L)),
            ).fulfillment
            assertEquals(LocalFulfillmentStateV1.OUT_FOR_DELIVERY, dispatched.state)

            val delivered = assertIs<LocalFulfillmentResultV1.Recorded>(
                execFulfill(f, LocalFulfillmentRequestV1.CompleteHandover(deliveryId, Revision(1), 2L)),
            ).fulfillment
            assertEquals(LocalFulfillmentStateV1.DELIVERED, delivered.state)

            // Wrong COD net amount (250 != 300) is REFUSED!
            val badCod = execFulfillRaw(
                f,
                LocalFulfillmentRequestV1.CollectCod(deliveryId, Revision(2), id(), money(35_000), money(10_000)),
            )
            assertFalse(badCod.committed)
            assertEquals(
                LocalFulfillmentResultV1.Refused(LocalFulfillmentRefusalV1.COD_AMOUNT_MISMATCH),
                LocalFulfillmentCodec.decodeResult(badCod.result),
            )

            // Exact COD collection: 400 EGP tendered, 100 EGP change -> 300 EGP held in courier custody.
            val codColId = id()
            val collectedCod = assertIs<LocalFulfillmentResultV1.Recorded>(
                execFulfill(f, LocalFulfillmentRequestV1.CollectCod(deliveryId, Revision(2), codColId, money(40_000), money(10_000))),
            ).fulfillment
            assertEquals(LocalCodCustodyStateV1.HELD_BY_COURIER, collectedCod.codState)
            assertEquals(money(30_000), collectedCod.codCollectedNet)
            // Courier COD MUST NEVER mutate the cashier's cash drawer!
            assertEquals(cashBefore, currentCash(f).expectedCash)

            // Courier remits 300 EGP to branch safe -> REMITTED_TO_BRANCH without creating a second sale or altering drawer.
            val remitId = id()
            val remitted = assertIs<LocalFulfillmentResultV1.Recorded>(
                execFulfill(f, LocalFulfillmentRequestV1.RemitCod(deliveryId, Revision(3), remitId, safe, money(30_000))),
            ).fulfillment
            assertEquals(LocalCodCustodyStateV1.REMITTED_TO_BRANCH, remitted.codState)
            assertEquals(safe, remitted.codReceivingCustodyId)
            assertEquals(cashBefore, currentCash(f).expectedCash)

            // Duplicate remittance is REFUSED.
            val dupRemit = execFulfillRaw(
                f,
                LocalFulfillmentRequestV1.RemitCod(deliveryId, Revision(4), id(), safe, money(30_000)),
            )
            assertFalse(dupRemit.committed)
            assertEquals(
                LocalFulfillmentResultV1.Refused(LocalFulfillmentRefusalV1.COD_ALREADY_REMITTED),
                LocalFulfillmentCodec.decodeResult(dupRemit.result),
            )

            // 2. #174: Prepared food abandoned pickup REFUSES auto-restock (PACKAGED_INSPECT_REQUIRED), accepts PREPARED_FOOD_WASTE_NO_RESTOCK!
            val foodPickupId = id()
            assertIs<LocalFulfillmentResultV1.Recorded>(
                execFulfill(
                    f,
                    LocalFulfillmentRequestV1.Create(
                        fulfillmentId = foodPickupId,
                        sourceDocumentId = id(),
                        channel = LocalFulfillmentChannelV1.PAID_PICKUP,
                        preparedFood = true,
                        totalQuantity = 1L,
                        pickupOrTableReference = "PICKUP-42",
                        prepaidAmount = money(15_000),
                    ),
                ),
            )
            val restockRefused = execFulfillRaw(
                f,
                LocalFulfillmentRequestV1.RecordFailure(
                    fulfillmentId = foodPickupId,
                    expectedRevision = Revision(0),
                    abandonedPickup = true,
                    failedQuantity = 1L,
                    disposition = LocalFailedGoodsDispositionV1.PACKAGED_INSPECT_REQUIRED,
                    feeRefundDecision = "NO_REFUND_PREPARED_ABANDONED",
                    reason = "Customer never collected prepared order",
                ),
            )
            assertFalse(restockRefused.committed, "Prepared food must NEVER auto-restock on abandoned pickup")
            assertEquals(
                LocalFulfillmentResultV1.Refused(LocalFulfillmentRefusalV1.PREPARED_FOOD_CANNOT_RESTOCK),
                LocalFulfillmentCodec.decodeResult(restockRefused.result),
            )
            val abandonedFood = assertIs<LocalFulfillmentResultV1.Recorded>(
                execFulfill(
                    f,
                    LocalFulfillmentRequestV1.RecordFailure(
                        fulfillmentId = foodPickupId,
                        expectedRevision = Revision(0),
                        abandonedPickup = true,
                        failedQuantity = 1L,
                        disposition = LocalFailedGoodsDispositionV1.PREPARED_FOOD_WASTE_NO_RESTOCK,
                        feeRefundDecision = "NO_REFUND_PREPARED_ABANDONED",
                        reason = "Customer never collected prepared order",
                    ),
                ),
            ).fulfillment
            assertEquals(LocalFulfillmentStateV1.ABANDONED_PICKUP, abandonedFood.state)
            assertEquals(LocalFailedGoodsDispositionV1.PREPARED_FOOD_WASTE_NO_RESTOCK, abandonedFood.failedDisposition)

            // 3. #176: Supplied-unpaid incident: 300 EGP supplied, 100 EGP collected -> 200 EGP unpaid.
            val incident1 = id()
            val recorded1 = assertIs<LocalSuppliedUnpaidResultV1.Recorded>(
                execUnpaid(
                    f,
                    LocalSuppliedUnpaidRequestV1.RecordIncident(
                        incidentId = incident1,
                        sourceOrderId = id(),
                        suppliedAmount = money(30_000),
                        initiallyCollectedAmount = money(10_000),
                        reason = "Customer short 200 EGP after goods already supplied",
                    ),
                ),
            ).incident
            assertEquals(LocalSuppliedUnpaidStateV1.OPEN, recorded1.state)
            assertEquals(money(20_000), recorded1.remainingUnpaidAmount)
            assertFalse(recorded1.employeeShortageCreated)
            assertFalse(recorded1.resaleOrReissueCreated)

            // Over-collection (250 > 200 remaining) is REFUSED.
            val overCollect = execUnpaidRaw(
                f,
                LocalSuppliedUnpaidRequestV1.RecordLaterCollection(incident1, Revision(0), id(), cash, money(25_000)),
            )
            assertFalse(overCollect.committed)
            assertEquals(
                LocalSuppliedUnpaidResultV1.Refused(LocalSuppliedUnpaidRefusalV1.AMOUNT_EXCEEDS_REMAINING),
                LocalSuppliedUnpaidCodec.decodeResult(overCollect.result),
            )

            // Later recovery collection of 200 EGP in current session -> SETTLED_COLLECTED without resale/reissue.
            val settled1 = assertIs<LocalSuppliedUnpaidResultV1.Recorded>(
                execUnpaid(
                    f,
                    LocalSuppliedUnpaidRequestV1.RecordLaterCollection(incident1, Revision(0), id(), cash, money(20_000)),
                ),
            ).incident
            assertEquals(LocalSuppliedUnpaidStateV1.SETTLED_COLLECTED, settled1.state)
            assertEquals(money(0), settled1.remainingUnpaidAmount)
            assertFalse(settled1.resaleOrReissueCreated)
            assertEquals(1, settled1.collections.size)

            // Second incident: partial collection (50 EGP) + authorized write-off (150 EGP) with zero drawer movement.
            val incident2 = id()
            assertIs<LocalSuppliedUnpaidResultV1.Recorded>(
                execUnpaid(
                    f,
                    LocalSuppliedUnpaidRequestV1.RecordIncident(
                        incidentId = incident2,
                        sourceOrderId = id(),
                        suppliedAmount = money(30_000),
                        initiallyCollectedAmount = money(10_000),
                        reason = "Walkout after partial payment",
                    ),
                ),
            )
            val partial2 = assertIs<LocalSuppliedUnpaidResultV1.Recorded>(
                execUnpaid(
                    f,
                    LocalSuppliedUnpaidRequestV1.RecordLaterCollection(incident2, Revision(0), id(), cash, money(5_000)),
                ),
            ).incident
            assertEquals(LocalSuppliedUnpaidStateV1.PARTIALLY_COLLECTED, partial2.state)
            assertEquals(money(15_000), partial2.remainingUnpaidAmount)

            val cashBeforeWriteOff = currentCash(f).expectedCash
            assertEquals(
                Money(Currency.EGP, cashBefore.minor + 25_000L),
                cashBeforeWriteOff,
                "Later recovery collections (200 + 50 EGP) must credit the active cash session",
            )

            val writtenOff2 = assertIs<LocalSuppliedUnpaidResultV1.Recorded>(
                execUnpaidAs(
                    f,
                    supervisorCreds,
                    LocalSuppliedUnpaidRequestV1.WriteOff(
                        incidentId = incident2,
                        expectedRevision = Revision(1),
                        accountingWriteOffCode = "ACCT_BAD_DEBT_UNPAID",
                        reason = "Supervisor-approved uncollectible walkout balance",
                    ),
                ),
            ).incident
            assertEquals(LocalSuppliedUnpaidStateV1.WRITTEN_OFF, writtenOff2.state)
            assertEquals(money(15_000), writtenOff2.writtenOffAmount)
            assertEquals(money(0), writtenOff2.remainingUnpaidAmount)
            assertEquals("ACCT_BAD_DEBT_UNPAID", writtenOff2.writeOffAccountingCode)
            assertFalse(writtenOff2.employeeShortageCreated)
            assertEquals(
                Money(Currency.EGP, cashBefore.minor + 25_000L),
                currentCash(f).expectedCash,
                "Write-off must produce zero additional drawer cash movement",
            )

            // 4. #177: Cold restart verifies ALL fulfillment, COD, and supplied-unpaid states + refusals qualify OPERATIONAL!
            f.reopen()
            val coldDelivery = readFulfill(f, deliveryId)
            assertEquals(LocalFulfillmentStateV1.DELIVERED, coldDelivery.state)
            assertEquals(LocalCodCustodyStateV1.REMITTED_TO_BRANCH, coldDelivery.codState)
            assertEquals(money(30_000), coldDelivery.codCollectedNet)
            val coldFood = readFulfill(f, foodPickupId)
            assertEquals(LocalFulfillmentStateV1.ABANDONED_PICKUP, coldFood.state)
            assertEquals(LocalFailedGoodsDispositionV1.PREPARED_FOOD_WASTE_NO_RESTOCK, coldFood.failedDisposition)
            val coldInc1 = readUnpaid(f, incident1)
            assertEquals(LocalSuppliedUnpaidStateV1.SETTLED_COLLECTED, coldInc1.state)
            val coldInc2 = readUnpaid(f, incident2)
            assertEquals(LocalSuppliedUnpaidStateV1.WRITTEN_OFF, coldInc2.state)
            assertEquals(money(15_000), coldInc2.writtenOffAmount)
        } finally {
            f.close()
        }
    }
}
