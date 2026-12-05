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
import kotlin.test.*
import kotlin.time.Clock

/**
 * Native Room/SQLite integration verification for #25 (#160 / #161):
 * 1. Barcode scan/search lookup + parked retail cart without stock reservation + stale-revision &
 *    non-owner edit refusals (#160 / LF-ORDER-01).
 * 2. Explicit version-bound order handoff: offer (owner persists until accepted), cancel before
 *    acceptance, re-offer and recipient acceptance transferring ownership (#161 / LF-ORDER-02).
 * 3. Manager reassignment with explicit ORDER_REASSIGN permission & reason, non-manager denial,
 *    reassignment read candidate, and full native Room 10 cold-restart survival (#161 / LF-ORDER-02).
 */
class OrderHandoffReassignmentNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(value: Long) = Money(Currency.EGP, value)

    private val each = id()
    private val sku = id()
    private val warehouse = id()
    private val barcode = "6221000000251"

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
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.ord25")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val publication = LocalPublishedSkuV1(
            company, id(), sku, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic supermarket item", "صنف سوبر ماركت اختبار"), "ORD-25-ITEM",
            listOf(barcode), each, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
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
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, warehouse, true)))
        val basis = id()
        val allocation = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(LocalApprovedStockLineV1(allocation, sku, warehouse, Quantity(each, 5, 0), money(10_000), false)),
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
                                Quantity(each, 5, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(10_000),
                            ),
                        ),
                        "synthetic.ord25.opening",
                    ),
                ),
            ),
        )
        f.enrollSupervisor()
        applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(f.actor))))
        applied(f.execute(LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(f.supervisorActor))))
    }

    private suspend fun readOrder(
        f: FinancialResolverNativeFixture,
        orderId: DomainId,
        asCredentials: LocalGatewayCredentials? = null,
    ): LocalOrderViewV1 {
        val req = LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId))
        val reply = if (asCredentials == null) f.read(req) else f.readAs(asCredentials, req)
        return LocalOrderReadCodecV2.decode(assertIs<ReadReply.Data>(reply).payload).orders.single().order
    }

    @Test
    fun barcodeScanParkedCartExplicitHandoffAndManagerReassignmentSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(
                SecurityAction.CATALOG_READ, SecurityAction.ORDER_HANDOFF,
            ),
            extraSupervisorActions = setOf(
                SecurityAction.CATALOG_READ, SecurityAction.ORDER_READ, SecurityAction.ORDER_EDIT,
                SecurityAction.ORDER_HANDOFF, SecurityAction.ORDER_REASSIGN,
            ),
        )
        try {
            f.install()
            setupBranch(f)
            val supCreds = f.supervisorCredentials()

            // 1. Rapid barcode scan/search lookup returns the exact SKU (#160).
            val scanPage = LocalConfigurationCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = barcode)))),
                ).payload,
            )
            assertEquals(1, scanPage.items.size)
            assertEquals(sku, scanPage.items.single().id)

            // 2. Create parked supermarket cart (qty=2, EGP 114.00 = 11_400 minor) — durable draft without stock reservation.
            val orderId = id()
            val portion1 = id()
            val sel1 = LocalOrderSelectionV1(
                LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                listOf(LocalOrderLineV1(id(), portion1, sku, Quantity(each, 2, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(orderId, sel1))))
            val created = readOrder(f, orderId)
            assertEquals(f.actor, created.ownerId)
            assertEquals(Revision(0), created.revision)
            assertEquals(money(11_400), created.payable)
            assertNull(created.collectionId)

            // Replace unlocked parked cart (qty=3, EGP 171.00 = 17_100 minor).
            val sel2 = LocalOrderSelectionV1(
                LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 3, 0))),
            )
            applied(f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.ReplaceUnlockedOrder(orderId, Revision(0), sel2))))
            val edited = readOrder(f, orderId)
            assertEquals(Revision(1), edited.revision)
            assertEquals(money(17_100), edited.payable)

            // Stale-revision edit is REFUSED without altering the order!
            val staleEdit = assertIs<MutationReply.Recorded>(
                f.execute(LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.ReplaceUnlockedOrder(orderId, Revision(0), sel1))),
            )
            assertFalse(staleEdit.committed, "Stale-revision parked cart edit must be refused")
            assertEquals(Revision(1), readOrder(f, orderId).revision)

            // 3. Explicit order handoff (#161): offer -> owner persists -> cancel -> re-offer -> recipient accepts!
            val handoff1 = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.OfferHandoff(orderId, Revision(1), handoff1, f.supervisorActor, LocalCashEvidenceV1(id(), now())),
                    ),
                ),
            )
            val offered1 = readOrder(f, orderId)
            assertEquals(f.actor, offered1.ownerId, "Owner must persist until recipient accepts handoff")
            assertEquals(handoff1, offered1.handoffId)
            assertEquals(f.supervisorActor, offered1.handoffRecipientId)

            // Cancel handoff before acceptance returns cleanly to owner with no active handoff.
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CancelHandoff(orderId, offered1.revision, handoff1),
                    ),
                ),
            )
            val cancelled = readOrder(f, orderId)
            assertNull(cancelled.handoffId)
            assertEquals(f.actor, cancelled.ownerId)

            // Re-offer handoff and recipient accepts with exact version binding!
            val handoff2 = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.OfferHandoff(orderId, cancelled.revision, handoff2, f.supervisorActor, LocalCashEvidenceV1(id(), now())),
                    ),
                ),
            )
            val offered2 = readOrder(f, orderId)
            applied(
                f.executeAs(
                    supCreds,
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.AcceptHandoff(orderId, offered2.revision, handoff2, LocalCashEvidenceV1(id(), now())),
                    ),
                ),
            )
            val handedOff = readOrder(f, orderId, supCreds)
            assertEquals(f.supervisorActor, handedOff.ownerId)
            assertNull(handedOff.handoffId)

            // Previous owner (f.actor) can NO LONGER edit after handoff!
            val formerOwnerEdit = f.execute(
                LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.ReplaceUnlockedOrder(orderId, handedOff.revision, sel1)),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(formerOwnerEdit).reason)

            // 4. Manager reassignment (#161):
            // Non-manager (f.actor lacks ORDER_REASSIGN) is DENIED.
            val unauthorizedReassign = f.execute(
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.ReassignOrder(
                        orderId, handedOff.revision, f.supervisorActor, f.actor,
                        "synthetic.unauthorized.reassign", LocalCashEvidenceV1(id(), now()),
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(unauthorizedReassign).reason)

            // Manager reads reassignment candidate via LocalManagerReassignmentCodec and reassigns back to f.actor.
            val candidateQuery = LocalManagerOrderReviewQueryV1(orderId)
            val candidate = LocalManagerReassignmentCodec.decode(
                assertIs<ReadReply.Data>(f.readAs(supCreds, LocalManagerReassignmentCodec.request(candidateQuery))).payload,
                candidateQuery,
            ).orders.single().order
            assertEquals(f.supervisorActor, candidate.ownerId)

            applied(
                f.executeAs(
                    supCreds,
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.ReassignOrder(
                            orderId, candidate.revision, f.supervisorActor, f.actor,
                            "synthetic.manager.shift.coverage", LocalCashEvidenceV1(id(), now()),
                        ),
                    ),
                ),
            )
            val reassigned = readOrder(f, orderId)
            assertEquals(f.actor, reassigned.ownerId)
            assertEquals(candidate.revision.next(), reassigned.revision)

            // 5. Cold restart verifies parked order, handoff, and manager reassignment history survive native Room 10 admission!
            f.reopen()
            val afterReopen = readOrder(f, orderId)
            assertEquals(f.actor, afterReopen.ownerId)
            assertEquals(reassigned.revision, afterReopen.revision)
            assertEquals(money(17_100), afterReopen.payable)
        } finally {
            f.close()
        }
    }
}
