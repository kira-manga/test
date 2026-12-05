package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored single-host cohost/Room + cold-restart regression for #223 (parent #59):
 * exercises retained production services (`DesktopSelfOwnedProvisionerV2`, `MasterRoomDatabase`,
 * `LocalBranchCommerceRegistry`, `DesktopOriginalPhysicalJournalExecutionGate`,
 * `DesktopLocalBranchRuntime`, and cold `f.reopen()`) on a single-owner synthetic slice
 * (one SKU at 12.00 EGP, 0% tax, tender 2,000, change 800, payment 1,200).
 *
 * Scope & attribution note (#445 reconciliation):
 * - Preserved intact as a single-host retained-services regression slice covering local
 *   configuration/opening stock, paid sale + customer receipt, replay/conflict detection,
 *   retained-original actor/digest lookup, warehouse transfer, stale-revision refusal +
 *   handoff, post-logout read denial, and cold reopen.
 * - It does NOT satisfy the three-origin frozen `LAN-B01` inputs (`F-RETAIL`: `sku-A` 100.00
 *   EXCLUSIVE + 14%, `sku-B` 114.00 INCLUSIVE + 14%, tender 25,000, change 2,200, net cash
 *   22,800, two mounted observing UIs), which are separately bound across all three origins
 *   (`M`, `C1`, `C2`) in `FrozenLanB01ThreeOriginConvergenceNativeSupportingTest`.
 * - Full three-process frozen obligations for `LAN-A06` (lost remote logout reply + explicit
 *   device-move consent + stale callback privacy), `LAN-R03` (same-Master restart with retained
 *   unknown reply on C1 and saved cut on C2), and the remaining multi-process cases in
 *   `qa/pos/designs/lan-master-client-v1/cases.json` remain tracked under #223 / #59.
 * - Frozen design files under `qa/pos/designs/` are untouched.
 */
class FrozenProductionCasesRetainedServicesNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, count: Long) = Quantity(unit, count, 0)

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun refused(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected refusal but committed: ${it.code}")
        }

    private suspend fun FinancialResolverNativeFixture.data(request: ReadRequest): StoredBytes =
        assertIs<ReadReply.Data>(read(request), request.query.toString()).payload

    private suspend fun FinancialResolverNativeFixture.collectionRead(query: LocalCollectionQueryV1): LocalCollectionReadResultV1 =
        LocalCollectionReadCodec.decode(data(LocalCollectionReadCodec.request(query)))

    private suspend fun FinancialResolverNativeFixture.orderRead(orderId: DomainId, asCreds: LocalGatewayCredentials = credentials): LocalOrderViewV1 =
        LocalOrderReadCodecV2.decode(
            assertIs<ReadReply.Data>(readAs(asCreds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId)))).payload,
        ).orders.single().order

    private suspend fun stage(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request))
        return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared.value)).value.operationId
    }

    private suspend fun publishSku(
        f: FinancialResolverNativeFixture,
        company: CompanyScope,
        skuId: DomainId,
        unit: DomainId,
        code: String,
        price: String,
        effectiveFrom: UtcInstant,
    ): LocalSignedSkuV1 {
        val publication = LocalPublishedSkuV1(
            company, id(), skuId, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic $code", "صنف $code"), code, emptyList(), unit, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, qty(unit, 1), effectiveFrom = effectiveFrom,
                    unitPrice = UnitPrice.parse(Currency.EGP, price), inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(unit, Code.exact("EA"), UnitDimension.COUNT, 0)),
        )
        val proposal = CompanyBusinessPublicationProposal(
            company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            publication.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(publication),
        )
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(prepared.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value.readNativeCompanySku()
    }

    @Test
    fun frozenLanProductionCasesBindToGenuineRetainedServicesAndSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.CATALOG_READ,
                SecurityAction.CUSTOMER_RECEIPT_RECORD,
                SecurityAction.ORDER_HANDOFF,
            ),
            extraSupervisorActions = setOf(
                SecurityAction.ORDER_HANDOFF,
                SecurityAction.ORDER_EDIT,
                SecurityAction.ORDER_READ,
                SecurityAction.INVENTORY_QUANTITY_READ,
            ),
        )
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            f.install()
            f.enrollSupervisor()
            val supCreds = f.supervisorCredentials()
            val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val unit = id()
            val skuA = id()
            val whA = id()
            val whB = id()
            val drawer = id()
            val cash = id()

            // Single-host configuration & opening stock slice (related to LAN-B09; 10 units @ 5,000 minor).
            committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.frozen223")))
            suspend fun configure(request: LocalConfigurationRequestV1) =
                committed(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            val signedSkuA = publishSku(f, company, skuA, unit, "FROZEN-223-A", "12.00", effectiveFrom)
            configure(LocalConfigurationRequestV1.InstallCompanySku(signedSkuA))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whA, LocalNamesV1("WH-A", "مخزن أ"), true)))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whB, LocalNamesV1("WH-B", "مخزن ب"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, whA, true)))
            val basis = id()
            val allowance = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                        listOf(LocalApprovedStockLineV1(allowance, skuA, whA, qty(unit, 10), money(5_000), false)),
                    ),
                ),
            )
            committed(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0), listOf(LocalStockItemVersion(skuA, null)),
                            listOf(LocalGoodsReceiptLine(id(), allowance, id(), skuA, whA, qty(unit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(5_000))),
                            "synthetic.frozen223.opening",
                        ),
                    ),
                ),
            )
            for (cmd in listOf(
                LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic frozen drawer", Currency.EGP),
                LocalCashRequestV1.ConfigureCustodian(f.actor),
                LocalCashRequestV1.ConfigureCustodian(f.supervisorActor),
                LocalCashRequestV1.Open(cash, drawer, Revision(0), Revision(0), BusinessDate.parseCanonical("2026-08-01"), id(), money(10_000), LocalCashEvidenceV1(id(), now())),
            )) {
                committed(f.execute(LocalSalesCommands.cash(op(), cmd)))
            }

            // Single-host paid retail sale regression slice (12.00 EGP, 0% tax, tender 2,000, change 800).
            // Exact frozen LAN-B01 / F-RETAIL inputs & 3-origin live convergence are bound separately in
            // FrozenLanB01ThreeOriginConvergenceNativeSupportingTest.
            val catalogRevision = checkNotNull(
                LocalConfigurationCodec.decodePage(
                    f.data(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))),
                ).catalogRevision,
            )
            val orderId = id()
            val collectionId = id()
            val reservationId = id()
            val saleId = id()
            val portionId = id()
            val orderSelection = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision,
                listOf(LocalOrderLineV1(id(), portionId, skuA, qty(unit, 1))),
            )
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(orderId, orderSelection))))
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, Revision(0), collectionId, reservationId))))

            val session = f.uiOwner()
            try {
                val startOp = stage(session, LocalRetailPhysicalRequest.Payment(collectionId))
                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(startOp, lifetime)).value
                assertEquals(money(1_200), instruction.display.amount)
                val recordingOp = instruction.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                    instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), money(2_000), money(800))),
                )
                withTimeout(90_000L) {
                    while (true) {
                        val state = session.retailPhysical.recover(recordingOp)
                        if (state is LocalRetailPhysicalReply.Progress && state.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                        delay(100)
                    }
                }
                val applyOp = stage(session, LocalRetailPhysicalRequest.Apply(recordingOp, LocalRetailObservationPhase.ORIGINAL))
                assertEquals(
                    LocalRetailDurableState.FINANCIALLY_APPLIED,
                    assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(applyOp)).value.state,
                )
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(startOp))
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(applyOp))
            } finally {
                session.close()
            }

            val currentCol = assertIs<LocalCollectionReadResultV1.Collection>(f.collectionRead(LocalCollectionQueryV1.Collection(collectionId))).value
            val currentRes = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(f.collectionRead(LocalCollectionQueryV1.StockCut(collectionId)))
            val finalizeReq = LocalCollectionStockCodecV2.command(
                op(),
                LocalCollectionStockRequestV2.Finalize(orderId, currentCol.orderRevision, collectionId, currentCol.collectionRevision, currentRes.revision, saleId, id()),
            )
            val finalized = committed(f.execute(finalizeReq))

            val receiptBody = LocalRetailCustomerReceiptRequestV1(
                saleId, Revision(0), now(), LocalRetailCustomerReceiptProfileV1.RECEIPT_TIME_ZONE_ID,
                LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                listOf(LocalRetailCustomerReceiptPortionV1(portionId, qty(unit, 1))),
            )
            val receiptReq = LocalRetailCustomerReceiptCodec.command(op(), receiptBody)
            val receiptRecorded = committed(f.execute(receiptReq))

            // LAN-D04 & LAN-D05: Exact duplicate replay returns identical original; same opId with changed semantics conflicts.
            val replayFinalize = committed(f.execute(finalizeReq))
            assertTrue(replayFinalize.replayed)
            assertEquals(finalized.result, replayFinalize.result)
            assertEquals(setOf(1L), f.operationCounts(finalizeReq.operationId).values.toSet())
            val conflictingReceipt = LocalRetailCustomerReceiptCodec.command(
                receiptReq.operationId,
                receiptBody.copy(receivedAt = UtcInstant.parseCanonical("2026-08-02T00:00:00Z")),
            )
            assertIs<MutationReply.IdentityConflict>(f.execute(conflictingReceipt))

            // LAN-A07: Retained original lookup & RPC authorization allow exact actor + digest and deny foreign actor / wrong digest.
            val finalizeIdentity = f.originalIdentity(finalizeReq.operationId, finalizeReq.command)
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeLanOriginalAs(f.credentials, finalizeIdentity))
            assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeLanOriginalAs(supCreds, finalizeIdentity))
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeLanOriginalAs(f.credentials, finalizeIdentity.copy(semanticSha256 = "f".repeat(64))),
            )

            // LAN-B05: Warehouse transfer with exact quantity and moving-average carrying value conservation (9 -> 6 @ WH-A + 3 @ WH-B).
            val stockBeforeTransfer = LocalStockQueries.decodeQuantities(f.data(LocalStockCommands.quantities(skuA)))
            val itemRevBeforeTransfer = checkNotNull(stockBeforeTransfer.itemStorageRevision)
            committed(
                f.execute(
                    LocalStockRelationalCommandsV2.transfer(
                        op(),
                        LocalWarehouseTransferRequest(
                            id(), id(), id(),
                            LocalStockPositionRef(skuA, whA, null, StockCustody.RELEASED),
                            whB, itemRevBeforeTransfer, qty(unit, 3), "synthetic.frozen223.transfer",
                        ),
                    ),
                ),
            )

            // LAN-B08, LAN-D02, LAN-D12: Order edit stale-revision refusal + explicit version-bound handoff to enrolled supervisor.
            val handoffOrderId = id()
            val handoffSel1 = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision,
                listOf(LocalOrderLineV1(id(), id(), skuA, qty(unit, 1))),
            )
            val handoffSel2 = LocalOrderSelectionV1(
                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, catalogRevision,
                listOf(LocalOrderLineV1(id(), id(), skuA, qty(unit, 2))),
            )
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(handoffOrderId, handoffSel1))))
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.ReplaceUnlockedOrder(handoffOrderId, Revision(0), handoffSel2))))
            // LAN-D02: Stale edit loses without clobbering winner.
            refused(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.ReplaceUnlockedOrder(handoffOrderId, Revision(0), handoffSel1))))
            assertEquals(Revision(1), f.orderRead(handoffOrderId).revision)

            // LAN-B08 / LAN-D12: Offer handoff -> recipient accepts -> owner transfers and handoff clears.
            val handoffId = id()
            committed(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.OfferHandoff(handoffOrderId, Revision(1), handoffId, f.supervisorActor, LocalCashEvidenceV1(id(), now())))))
            val offered = f.orderRead(handoffOrderId)
            committed(f.executeAs(supCreds, LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.AcceptHandoff(handoffOrderId, offered.revision, handoffId, LocalCashEvidenceV1(id(), now())))))
            val accepted = f.orderRead(handoffOrderId, supCreds)
            assertEquals(f.supervisorActor, accepted.ownerId)
            assertNull(accepted.handoffId)
            // Original owner no longer sees the transferred order under OWN_ONLY scoping.
            assertTrue(
                LocalOrderReadCodecV2.decode(f.data(LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(handoffOrderId)))).orders.isEmpty(),
            )

            // Single-host post-logout read-denial slice (related to LAN-A06/LAN-C15; full 3-process lost-reply/device-move LAN-A06 remains open under #223).
            assertIs<LocalSignOutResult.Revoked>(f.logoutAs(supCreds))
            assertEquals(
                ReadFailure.AUTHORIZATION_DENIED,
                assertIs<ReadReply.Unavailable>(f.readAs(supCreds, LocalStockCommands.quantities(skuA))).reason,
            )

            // Single-host cold-restart retention slice (related to LAN-R03/LAN-R04; full 3-process LAN-R03 with C1/C2 reconnection remains open under #223).
            f.reopen()

            val reopenedCash = assertIs<LocalCashReadResultV1.Session>(
                LocalCashReadCodec.decode(f.data(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))),
            ).session
            assertEquals(money(11_200), reopenedCash.expectedCash)

            val reopenedStock = LocalStockQueries.decodeQuantities(f.data(LocalStockCommands.quantities(skuA)))
            assertEquals(6L, reopenedStock.rows.single { it.position.warehouseId == whA }.onHand.scaled)
            assertEquals(3L, reopenedStock.rows.single { it.position.warehouseId == whB }.onHand.scaled)
            val reopenedCosts = LocalStockQueries.decodeCosts(f.data(LocalStockCommands.costs(skuA)))
            assertEquals(4_500L, reopenedCosts.rows.sumOf { it.carryingValue.minor })

            val supAfterReopen = f.supervisorCredentials()
            val reopenedOrder = f.orderRead(handoffOrderId, supAfterReopen)
            assertEquals(f.supervisorActor, reopenedOrder.ownerId)
            assertNull(reopenedOrder.handoffId)

            val lookupAfterReopen = assertIs<LookupReply.Found>(
                f.lookupAs(f.credentials, OperationIdentity(f.scope.branchId, receiptReq.operationId, f.actor, 1, semanticDigest(f.scope, f.actor, receiptReq.command, receiptReq.payload).value)),
            ).result
            assertEquals(receiptRecorded.result, lookupAfterReopen.result)
            assertEquals(setOf(1L), f.operationCounts(receiptReq.operationId).values.toSet())
        } finally {
            lifetime.deny()
            f.close()
        }
    }
}
