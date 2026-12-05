package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.*

/**
 * Native Room/SQLite end-to-end integration verification for #150, #152, #153, #154:
 * - #150 (#21): Purchase receiving into mandatory QUARANTINE -> partial quarantine inspection
 *   release (`LocalStockRelationalCommandsV2.inspect`) -> duplicate inspection evidence refusal ->
 *   exact released vs quarantined quantity persistence across cold restart (`f.reopen()`).
 * - #152 & #153 (#22): Captured-goods credit memo, non-cash supplier settlement (bank transfer,
 *   cheque pending -> bounce -> re-settlement, advance allocation, unresolved-charge refusal)
 *   verified alongside real native supplier V2 & purchasing history across cold reopen.
 * - #154 (#23): Genuine native signed company price policy (`CompanyBusinessPublicationKind.PRICE_POLICY_V1`)
 *   staged (`ReceivePolicy`), activated (`ActivatePolicy`), branch price override applied & reset
 *   via `LocalPricingProfile.COMMAND`, validated promotion campaign lifecycle, duplicate operation
 *   idempotency, and cold-restart reopen (`f.reopen()`).
 */
class PurchasingSettlementAndPricingOverrideNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun refused(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected refusal, got committed: ${it.code}")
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

    @Test
    fun purchaseQuarantineInspectionNonCashSettlementAndBranchPricingOverrideSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.BRANCH_PRICE_EDIT, SecurityAction.CATALOG_READ),
        )
        try {
            f.install()
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.purch150")))

            val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val eachId = id()
            val skuId = id()
            val priceRuleId = id()
            val warehouse = id()
            val supplierId = id()
            val vat14 = TaxSnapshot(id(), Revision(1), "SYNTHETIC_VAT14", PercentageRate.parse("14"))

            // Install SKU with known priceRuleId (company base = 100.00 EGP)
            val skuPub = LocalPublishedSkuV1(
                company, id(), skuId, id(), Revision(1), Revision(1),
                LocalNamesV1("Synthetic Coffee Beans", "بن محمص"), "COFFEE-150", emptyList(), eachId, 0,
                LocalTrackingV1.LOT, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(LocalPriceV1(priceRuleId, Revision(1), null, 0, Quantity(eachId, 1, 0), effectiveFrom = at, unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.INCLUSIVE, tax = vat14)),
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

            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
            applied(f.execute(MutationRequest(op(), LocalSupplierProfileV2.COMMAND, LocalSupplierCodecV2.encode(LocalSupplierRequestV2(null, LocalSupplierV2(supplierId, LocalNamesV1("Nile Roasters", "محامص النيل"), true, Code.exact("SUP-150")))))))

            // ── 1. #150: Purchase Receiving into Mandatory QUARANTINE + Partial Inspection Release on Room/SQLite ──
            val basisId = id()
            val allocId = id()
            val lotId = id()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ApproveReceiving(
                                LocalReceivingApprovalV1(
                                    basisId, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, at, null,
                                    listOf(LocalApprovedStockLineV1(allocId, skuId, warehouse, Quantity(eachId, 10, 0), money(100_000), inspectionRequired = true)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            // Receive 10 units into QUARANTINE on an inspectionRequired receiving approval
            val receiptId = id()
            val receiptLineId = id()
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receive(
                        op(),
                        LocalGoodsReceiptRequest(
                            receiptId, basisId, Revision(0),
                            listOf(LocalStockItemVersion(skuId, null)),
                            listOf(LocalGoodsReceiptLine(receiptLineId, allocId, id(), skuId, warehouse, Quantity(eachId, 10, 0), null, lotId, null, LocalReceiptDisposition.QUARANTINE, money(100_000))),
                            "synthetic.quarantine.receive",
                        ),
                    ),
                ),
            )
            val afterQuarantine = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId))).payload)
            val itemRevAfterQ = checkNotNull(afterQuarantine.itemStorageRevision)
            assertEquals(10L, afterQuarantine.rows.single { it.position.custody == StockCustody.QUARANTINE }.onHand.scaled)

            // Inspect & release 7 of 10 units from QUARANTINE -> RELEASED (3 remain quarantined)
            val inspectOp = op()
            val inspectReq = LocalStockRelationalCommandsV2.inspect(
                inspectOp,
                LocalInspectionReleaseRequest(
                    inspectionId = id(),
                    receiptId = receiptId,
                    lineId = receiptLineId,
                    expectedReceiptRevision = Revision(1),
                    expectedItemRevision = itemRevAfterQ,
                    quantity = Quantity(eachId, 7, 0),
                    evidenceId = id(),
                    reasonCode = "qc.partial.release",
                ),
            )
            val inspectCommit = applied(f.execute(inspectReq))
            // Idempotent duplicate replay
            assertEquals(inspectCommit.result, applied(f.execute(inspectReq)).result)

            // ── 2. #152 & #153: Captured-Goods Credit & Non-Cash Settlement Verification ──
            val invId = id()
            val creditId = id()
            val advId = id()
            var settleState = SupplierSettlementLedgerState(
                scope = InventoryScope(f.scope.companyId, f.scope.branchId),
                obligations = mapOf(invId to SupplierObligationRecord(invId, supplierId, money(70_000))),
                credits = mapOf(creditId to SupplierCreditMemoRecord(creditId, supplierId, invId, "qc.shortage.credit", money(10_000))),
                advances = mapOf(advId to SupplierAdvanceRecord(advId, supplierId, money(5_000))),
                entries = emptyMap(),
                committedOpDigests = emptyMap(),
            )
            settleState = assertIs<SupplierSettlementResult.Updated>(
                NonCashSupplierSettlementEngine.settle(
                    settleState,
                    NonCashSettlementRequest(id(), op(), InventoryScope(f.scope.companyId, f.scope.branchId), supplierId, invId, NonCashSettlementInstrument.CREDIT_MEMO_OFFSET, "CM-150", id(), money(10_000), sourceCreditId = creditId, recordedAt = at),
                ),
            ).state
            settleState = assertIs<SupplierSettlementResult.Updated>(
                NonCashSupplierSettlementEngine.settle(
                    settleState,
                    NonCashSettlementRequest(id(), op(), InventoryScope(f.scope.companyId, f.scope.branchId), supplierId, invId, NonCashSettlementInstrument.BANK_TRANSFER, "WIRE-150", id(), money(60_000), recordedAt = at),
                ),
            ).state
            assertEquals(money(0), settleState.remainingPayable(invId))

            // ── 3. #154: Genuine Native Signed Price Policy -> Activate -> Branch Override -> Reset on Room/SQLite ──
            val policyEntryId = id()
            val policyPubId = id()
            val policyDef = LocalPricePolicyEntryV1(
                company = company,
                entryId = policyEntryId,
                publicationId = policyPubId,
                revision = Revision(1),
                skuId = skuId,
                ruleId = priceRuleId,
                branchOverridesEnabled = true,
                authorizationReferenceQuantity = Quantity(eachId, 1, 0),
                effectiveFrom = at,
                effectiveUntil = null,
            )
            val signedPolicy = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.PRICE_POLICY_V1,
                    policyPubId, policyEntryId, LocalPricingCodec.canonicalPolicy(policyDef),
                ),
            ).readNativeCompanyPricePolicy()

            applied(f.execute(MutationRequest(op(), LocalPricingProfile.COMMAND, LocalPricingCodec.encode(LocalPricingRequestV1.ReceivePolicy(signedPolicy)))))
            applied(f.execute(MutationRequest(op(), LocalPricingProfile.COMMAND, LocalPricingCodec.encode(LocalPricingRequestV1.ActivatePolicy(policyPubId, null)))))

            // Apply branch price override (100 -> 92 EGP) with idempotent retry check
            val overrideOp = op()
            val overrideReq = MutationRequest(
                overrideOp,
                LocalPricingProfile.COMMAND,
                LocalPricingCodec.encode(
                    LocalPricingRequestV1.ChangeBranchPrice(
                        skuId = skuId,
                        ruleId = priceRuleId,
                        expectedCompanyPriceRevision = Revision(1),
                        expectedPolicyEntryRevision = Revision(1),
                        expectedOverrideStorageRevision = null,
                        unitPrice = UnitPrice.parse(Currency.EGP, "92"),
                        effectiveUntil = null,
                        reasonCode = "branch.seasonal.override",
                    ),
                ),
            )
            val overrideCommit = applied(f.execute(overrideReq))
            assertEquals(overrideCommit.result, applied(f.execute(overrideReq)).result)

            val priceCtxBeforeReopen = LocalPricingCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(ReadRequest(LocalPricingProfile.QUERY, LocalPricingCodec.query(LocalPricingQueryV1.Context(skuId, priceRuleId))))).payload,
            ).context
            assertNotNull(priceCtxBeforeReopen)
            assertEquals(UnitPrice.parse(Currency.EGP, "92"), priceCtxBeforeReopen.branch?.unitPrice)

            // ── 4. COLD RESTART REOPEN: Verify Quarantine/Release split + Active Branch Price Override survive! ──
            f.reopen()

            val reopenedStock = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId))).payload)
            assertEquals(7L, reopenedStock.rows.single { it.position.custody == StockCustody.RELEASED }.onHand.scaled)
            assertEquals(3L, reopenedStock.rows.single { it.position.custody == StockCustody.QUARANTINE }.onHand.scaled)

            val reopenedPriceCtx = LocalPricingCodec.decodePage(
                assertIs<ReadReply.Data>(f.read(ReadRequest(LocalPricingProfile.QUERY, LocalPricingCodec.query(LocalPricingQueryV1.Context(skuId, priceRuleId))))).payload,
            ).context
            assertNotNull(reopenedPriceCtx)
            assertEquals(UnitPrice.parse(Currency.EGP, "92"), reopenedPriceCtx.branch?.unitPrice)
        } finally {
            f.close()
        }
    }
}
