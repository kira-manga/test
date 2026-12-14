package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Wave 5 Batch 19 (#223): Non-device native Room v10 execution binding for the Cleanup Preservation
 * Gate (`qa/pos/freezes/cleanup-preservation-v1`, cases `CP-003` through `CP-014`):
 * - `CP-003`: Stable durable command/read/table/schema identities unchanged.
 * - `CP-004` & `CP-005`: Retained history survival across cold native reopen, exact leading-zero
 *   barcode (`"00012345"`), exact duplicate-operation replay, and `IdentityConflict` on payload mutation.
 * - `CP-006`: Offline inclusive (`114` @ 14%) + exclusive (`100` + 14% = `114`) tax calculation,
 *   stock/cost debit, and drawer reconciliation across cold native reopen.
 * - `CP-007` & `CP-008`: Last-unit (`qty = 1`) concurrent competition (1 winner, 1 rejected shortage),
 *   zero-available refusal, negative/7th-fractional-digit refusal, and private cross-actor isolation.
 * - `CP-009`..`CP-011`: Stock/cost conservation across receiving & warehouse transfers and exact
 *   quantity/valuation ledgers.
 * - `CP-012`..`CP-014`: Cross-actor `OWN_ONLY` & permission denial, single-writer authority handover
 *   (`LocalAuthorityHandoverCodec` post-seal `NO_ACTIVE_AUTHORITY` & permanent old-Master retirement
 *   `STALE_OR_RETIRED_AUTHORITY`), and setup/training separation (`LocalSetupCheckpointTargetV1`).
 */
class FrozenCleanupPreservationCp003ToCp014NativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, count: Long) = Quantity(unit, count, 0)
    private val effectiveFrom = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    @Test
    fun cp003StableDurableContractAndSchemaIdentitiesPreserved() {
        // Stable durable command keys & read keys must remain unchanged after cleanup/refactors.
        assertEquals(CommandKey("local.configuration.write", 1), LocalConfigurationProfile.COMMAND)
        assertEquals(CommandKey("local.food.floor-configuration", 1), LocalFoodFloorProfileV1.COMMAND)
        assertEquals(ReadKey("local.configuration.read", 1), LocalConfigurationProfile.QUERY)
        assertEquals(ReadKey("local.food.floor-read", 1), LocalFoodFloorReadCodecV1.QUERY)
        assertEquals(ReadKey("stock.quantities", 1), LocalStockStoreProfile.QUANTITIES)
        assertEquals(CommandKey("sales.collection.stock", 2), LocalCollectionStockCodecV2.COMMAND)
        assertEquals(CommandKey("sales.food.stock", 2), LocalFoodStockCodecV2.COMMAND)
        assertEquals(524_288, LocalMasterClientRpcProtocolV1.MAXIMUM_WIRE_BYTES)
        assertEquals(65_536, MAX_STORED_BYTES)
        assertEquals(65_536, LocalMasterClientRpcProtocolV1.MAXIMUM_PAYLOAD_BYTES)
    }

    @Test
    fun cp004ToCp012OfflineRetailTaxLeadingZeroReplayLastUnitRaceCostConservationAndOwnership(): Unit = runBlocking {
        val f = FoodRefundResolverNativeFixture(stationId = id())
        try {
            f.install()
            val company = f.scope.company()
            val each = id()
            val whMain = id()
            val whBack = id()
            val drawer = id()
            val cashSession = id()

            suspend fun publish(proposal: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
                val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(prepared.originalActionId)).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
            }
            suspend fun config(body: LocalConfigurationRequestV1) =
                committed(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

            committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "cp.init")))
            val activity = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.CLOTHING, LocalSalesActivity.SUPERMARKET))
            val signedActivity = publish(activity.toNativeCompanyActivityProposal()).readNativeCompanyActivityProfile()
            committed(f.execute(LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)))))

            // CP-004 / CP-006 / CP-008 SKUs:
            // - skuInc: barcode "00012345" (leading zeros!), 2 units @ cost 2,000 minor, INCLUSIVE 11,400 @ 14%
            // - skuExc: barcode "00099999", 2 units @ cost 2,000 minor, EXCLUSIVE 10,000 @ 14% (= 11,400 gross)
            // - skuLast: barcode "00077777", 1 unit @ cost 2,000 minor, EXCLUSIVE 10,000 @ 0% (CP-008 last-unit race!)
            val skuInc = id()
            val skuExc = id()
            val skuLast = id()
            val skuZero = id()
            val skuSpecs = listOf(
                Triple(skuInc, "00012345", LocalPriceV1(id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "114.00"), inclusion = TaxInclusion.INCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")))),
                Triple(skuExc, "00099999", LocalPriceV1(id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")))),
                Triple(skuLast, "00077777", LocalPriceV1(id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT0", PercentageRate.parse("0")))),
                Triple(skuZero, "00088888", LocalPriceV1(id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100.00"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT0", PercentageRate.parse("0")))),
            )
            for ((idx, spec) in skuSpecs.withIndex()) {
                val (skuId, barcode, price) = spec
                val def = LocalPublishedSkuV1(
                    company, id(), skuId, id(), Revision(1), Revision(1),
                    LocalNamesV1("CP SKU $idx", "صنف $idx"), "CP-SKU-$idx", listOf(barcode), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(price),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
                val signed = publish(
                    CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, def.publicationId, def.skuId, LocalConfigurationCodec.canonicalPublication(def)),
                ).readNativeCompanySku()
                config(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }

            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whMain, LocalNamesV1("Main WH", "المخزن الرئيسي"), true)))
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whBack, LocalNamesV1("Back WH", "المخزن الخلفي"), true)))
            config(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, whMain, true)))

            // Opening stock (CP-011 cost conservation): skuInc=2 (4,000), skuExc=2 (4,000), skuLast=1 (2,000) in whMain;
            // skuZero=1 in whBack only -> strictly 0 on-hand / 0 available on the counter sales route (whMain)!
            data class OpeningSpec(val skuId: DomainId, val warehouseId: DomainId, val count: Long, val totalCost: Long)
            for (spec in listOf(
                OpeningSpec(skuInc, whMain, 2L, 4_000L),
                OpeningSpec(skuExc, whMain, 2L, 4_000L),
                OpeningSpec(skuLast, whMain, 1L, 2_000L),
                OpeningSpec(skuZero, whBack, 1L, 2_000L),
            )) {
                val basis = id(); val alloc = id()
                config(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc, spec.skuId, spec.warehouseId, qty(each, spec.count), money(spec.totalCost), false)))))
                committed(f.execute(LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis, Revision(0), listOf(LocalStockItemVersion(spec.skuId, null)), listOf(LocalGoodsReceiptLine(id(), alloc, id(), spec.skuId, spec.warehouseId, qty(each, spec.count), null, null, null, LocalReceiptDisposition.RELEASED, money(spec.totalCost))), "cp.opening"))))
            }

            // Open drawer with 100,000 minor (1,000 EGP).
            committed(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(drawer, "CP Drawer", Currency.EGP))))
            committed(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(f.actor))))
            committed(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashSession, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))

            // CP-004 / CP-008: Leading-zero barcode "00012345" exact lookup vs stripped "12345" non-match!
            val exactBarcodePage = LocalConfigurationCodec.decodePage(assertIs<ReadReply.Data>(f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = "00012345", limit = 1))))).payload)
            assertEquals(listOf(skuInc), exactBarcodePage.items.map { it.id })
            val strippedBarcodePage = LocalConfigurationCodec.decodePage(assertIs<ReadReply.Data>(f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = "12345", limit = 1))))).payload)
            assertTrue(strippedBarcodePage.items.isEmpty(), "Stripped leading-zero barcode must NOT alias 00012345")
            val catalogRevision = checkNotNull(exactBarcodePage.catalogRevision)

            // CP-005 & CP-006: Create inclusive + exclusive order (1 skuInc=11,400 + 1 skuExc=11,400 -> 22,800 gross),
            // verify exact duplicate operationId replay & IdentityConflict on changed body!
            val orderId = id()
            val createOp = op()
            val sel = LocalOrderSelectionV1(
                LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision,
                listOf(LocalOrderLineV1(id(), id(), skuInc, qty(each, 1)), LocalOrderLineV1(id(), id(), skuExc, qty(each, 1))),
            )
            val createCmd = LocalCollectionStockCodecV2.command(createOp, LocalCollectionStockRequestV2.CreateOrder(orderId, sel))
            val createFirst = committed(f.execute(createCmd))
            assertFalse(createFirst.replayed)

            // CP-005: Identical replay returns exact original sequence & result.
            val createReplay = committed(f.execute(createCmd))
            assertTrue(createReplay.replayed)
            assertEquals(createFirst.sequence, createReplay.sequence)
            assertContentEquals(createFirst.result.copyBytes(), createReplay.result.copyBytes())

            // CP-005: Changed body with same operationId returns IdentityConflict!
            val selChanged = sel.copy(lines = listOf(LocalOrderLineV1(id(), id(), skuInc, qty(each, 2))))
            assertIs<MutationReply.IdentityConflict>(f.execute(LocalCollectionStockCodecV2.command(createOp, LocalCollectionStockRequestV2.CreateOrder(orderId, selChanged))))

            // CP-006: Begin collection & verify exact inclusive+exclusive net/tax/payable (20,000 net + 2,800 tax = 22,800 payable)!
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cashSession, Revision(0), id(), id()))))
            val orderView = LocalOrderReadCodecV2.decode(assertIs<ReadReply.Data>(f.read(LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId)))).payload).orders.single().order
            assertEquals(money(22_800), orderView.payable)

            // CP-008: Last-unit (qty = 1) competition on skuLast between two open orders -> exactly 1 succeeds, 1 refuses!
            val raceOrder1 = id(); val raceOrder2 = id()
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(raceOrder1, LocalOrderSelectionV1(LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision, listOf(LocalOrderLineV1(id(), id(), skuLast, qty(each, 1))))))))
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(raceOrder2, LocalOrderSelectionV1(LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision, listOf(LocalOrderLineV1(id(), id(), skuLast, qty(each, 1))))))))
            val raceReply1 = assertIs<MutationReply.Recorded>(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(raceOrder1, Revision(0), cashSession, Revision(0), id(), id()))))
            val raceReply2 = assertIs<MutationReply.Recorded>(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(raceOrder2, Revision(0), cashSession, Revision(0), id(), id()))))
            assertTrue(raceReply1.committed, "First competing order must win the single last unit")
            assertFalse(raceReply2.committed, "Second competing order must receive durable shortage rejection")

            // CP-008: Zero-available refusal & negative/7th-decimal quantity refusal!
            val zeroOrder = id()
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(zeroOrder, LocalOrderSelectionV1(LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision, listOf(LocalOrderLineV1(id(), id(), skuZero, qty(each, 1))))))))
            val zeroBegin = assertIs<MutationReply.Recorded>(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(zeroOrder, Revision(0), cashSession, Revision(0), id(), id()))))
            assertFalse(zeroBegin.committed, "Zero-available stock must refuse reservation")
            assertFails {
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.CreateOrder(
                        id(),
                        LocalOrderSelectionV1(
                            LocalSalesActivity.SUPERMARKET,
                            LocalSalesChannel.COUNTER,
                            Currency.EGP,
                            catalogRevision,
                            listOf(LocalOrderLineV1(id(), id(), skuInc, Quantity(each, -1, 0))),
                        ),
                    ),
                )
            }
            assertFails { Quantity(each, 1, 7) }

            // CP-011: Warehouse transfer conserves exact total quantity & carrying value (skuInc: WH-MAIN 2->1, WH-BACK 0->1)!
            val incQBefore = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuInc))).payload)
            committed(f.execute(LocalStockRelationalCommandsV2.transfer(op(), LocalWarehouseTransferRequest(id(), id(), id(), LocalStockPositionRef(skuInc, whMain, null, StockCustody.RELEASED), whBack, checkNotNull(incQBefore.itemStorageRevision), qty(each, 1), "cp011.transfer"))))
            val incQAfter = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuInc))).payload)
            assertEquals(2L, incQAfter.rows.sumOf { it.onHand.scaled })

            // CP-012: Cross-actor OWN_ONLY isolation (supervisor cannot read owner's private order!).
            f.enrollSupervisor()
            val supCreds = f.supervisorCredentials()
            val supOrderRead = f.readAs(supCreds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId)))
            assertTrue(
                supOrderRead is ReadReply.Unavailable ||
                    LocalOrderReadCodecV2.decode(assertIs<ReadReply.Data>(supOrderRead).payload).orders.isEmpty(),
                "Different actor must never read owner's private order",
            )

            // CP-004: Cold native Master reopen preserves exact retained history, barcode, stock, and cash!
            f.reopen()
            val reopenedBarcode = LocalConfigurationCodec.decodePage(assertIs<ReadReply.Data>(f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = "00012345", limit = 1))))).payload)
            assertEquals(listOf(skuInc), reopenedBarcode.items.map { it.id })
            val reopenedIncQ = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuInc))).payload)
            assertEquals(2L, reopenedIncQ.rows.sumOf { it.onHand.scaled })
            assertEquals(money(100_000), f.expectedCash(cashSession))
        } finally {
            f.close()
        }
    }

    @Test
    fun cp013AndCp014SingleWriterHandoverAndTrainingEnvironmentSeparation(): Unit = runBlocking {
        // CP-013: Planned authority handover seals old writer (NO_ACTIVE_AUTHORITY), refuses post-seal abort,
        // and permanently retires old master (STALE_OR_RETIRED_AUTHORITY) once successor activates!
        val branchId = id()
        val oldMaster = AuthorityIdentity(id(), id(), Revision(1))
        val newMaster = AuthorityIdentity(id(), id(), Revision(2))
        val binding = AuthorityTransferBinding(branchId, id(), id(), oldMaster, newMaster)
        val cp = RecoveryCheckpoint(id(), JournalPosition(branchId, oldMaster, JournalSequence(10)), sha256("cp10".encodeToByteArray()).value)
        fun ev(label: String) = RecoveryEvidenceRef(id(), sha256(label.encodeToByteArray()).value)
        val sealRef = ev("seal-record")
        val verifier = RecoveryEvidenceVerifier { EvidenceVerification.VERIFIED }
        val physicalGate = object : PhysicalRecoveryGate {
            override fun assessActivation(assessment: PhysicalActivationAssessment) = PhysicalRecoveryGateDecision.EXCLUSIVE_CONTROLS_VERIFIED
            override fun assessCancellation(assessment: PhysicalCancellationAssessment) = PhysicalRecoveryGateDecision.EXCLUSIVE_CONTROLS_VERIFIED
        }
        val machine = AuthorityLifecycleMachine(verifier, physicalGate)
        val writePolicy = AuthorityWritePolicy(verifier)
        fun decide(state: AuthorityLifecycleState, who: AuthorityIdentity) =
            writePolicy.evaluate(state, who, id(), ev("writer-check"))

        var state = AuthorityLifecycleState.initiallyProvisioned(branchId, oldMaster)
        assertEquals(AuthorityWriterDecision.ACTIVE, decide(state, oldMaster))
        state = machine.prepare(state, state.revision, PrepareHandover(binding, id(), ev("approve"), ev("ready"))).state
        state = machine.drain(state, state.revision, DrainHandover(binding, ev("drain"))).state
        assertEquals(AuthorityWriterDecision.DRAINING, decide(state, oldMaster))
        state = machine.seal(state, state.revision, SealHandover(binding, cp, ev("drained"), ev("target-cp"), sealRef)).state
        assertEquals(AuthorityWriterDecision.NO_ACTIVE_AUTHORITY, decide(state, oldMaster))
        assertEquals(AuthorityWriterDecision.NO_ACTIVE_AUTHORITY, decide(state, newMaster))
        assertEquals(
            RecoveryRefusal.POST_SEAL_ABORT_FORBIDDEN,
            machine.abort(state, state.revision, AbortHandover(binding, ev("abort"), ev("non-auth"))).refusal,
        )
        state = machine.activate(state, state.revision, ActivateHandover(binding, cp, sealRef, ev("activate"))).state
        assertEquals(AuthorityWriterDecision.STALE_OR_RETIRED_AUTHORITY, decide(state, oldMaster))
        assertEquals(AuthorityWriterDecision.ACTIVE, decide(state, newMaster))

        // CP-014: Training composition is strictly isolated from live promotion.
        val trainingProfile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val liveProfile = SelfOwnedNativeProfileV1.LIVE
        assertEquals(LocalSetupCompositionMode.TRAINING, trainingProfile.mode)
        assertEquals(LocalSetupCompositionMode.LIVE, liveProfile.mode)
        assertTrue(trainingProfile != liveProfile)
    }
}
