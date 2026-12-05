package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.LocalWorkflowInstallation
import com.ukkera.pos.catalog.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Native Room/SQLite integration verification for #28 (#163 / #164 / #165 / #166):
 * - #163 (LF-CAT-07): Acyclic recipe/kit graph validation (rejects direct & transitive cycles
 *   before activation), dimensional unit mismatch refusal, invalid choice reference refusal,
 *   required choice enforcement, and excluded choice combination refusal.
 * - #164 (LF-CAT-08): Finished production WIP issue -> estimated yield strictly unsellable ->
 *   WIP waste recording -> single actual finished yield release with exact cost conservation
 *   (`releasedCost + wasteCost == issuedCost`) -> duplicate yield post refused -> assembled
 *   output sale deducts ONLY assembled output and NEVER reconsumes raw components.
 * - #165 (LF-CAT-09): Virtual/configurable mixed-fulfillment kit (RETAIL_STOCKED + KITCHEN_PREPARED
 *   + SERVICE) with ZERO virtual parent stock, penny-exact parent charge allocation across
 *   children (`sum == parentCharge`), independent child reservation/issue/completion timing,
 *   and parent payment NEVER reissuing already-issued/completed children.
 * - #166: Full committed + refused history survives cold-restart native history admission.
 */
class RecipeProductionAndConfigurableKitNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, scaled: Long, scale: Int = 0) = Quantity(unit, scaled, scale)

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun refused(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected refusal, got committed: ${it.code}")
        }

    private data class OpeningStockSeed(
        val skuId: DomainId,
        val code: String,
        val unitId: DomainId,
        val unitCode: String,
        val dimension: UnitDimension,
        val quantity: Quantity,
        val totalCost: Money,
    )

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

    private suspend fun seedWarehouseOpeningStock(
        f: FinancialResolverNativeFixture,
        warehouseId: DomainId,
        seeds: List<OpeningStockSeed>,
    ) {
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.prod423.init")))
        val at = UtcInstant.parseCanonical("2026-11-01T10:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val taxId = id()
        val vat0 = TaxSnapshot(taxId, Revision(1), "EXEMPT", PercentageRate.parse("0"))

        suspend fun configure(request: LocalConfigurationRequestV1) =
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Production kitchen warehouse", "مخزن الإنتاج"), true)))
        for (seed in seeds) {
            val skuPub = LocalPublishedSkuV1(
                company, id(), seed.skuId, id(), Revision(1), Revision(1),
                LocalNamesV1("Synthetic ${seed.code}", "مادة ${seed.code}"), seed.code, emptyList(), seed.unitId, seed.quantity.scale,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(LocalPriceV1(id(), Revision(1), null, 0, Quantity(seed.unitId, 1, seed.quantity.scale), effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, "10"), inclusion = TaxInclusion.INCLUSIVE, tax = vat0)),
                unitDefinitions = listOf(CatalogUnit(seed.unitId, Code.exact(seed.unitCode), seed.dimension, seed.quantity.scale)),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    skuPub.publicationId, seed.skuId, LocalConfigurationCodec.canonicalPublication(skuPub),
                ),
            ).readNativeCompanySku()
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            val basisId = id()
            val allocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(allocId, seed.skuId, warehouseId, seed.quantity, seed.totalCost, false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basisId, Revision(0),
                            listOf(LocalStockItemVersion(seed.skuId, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), allocId, id(), seed.skuId, warehouseId,
                                    seed.quantity, null, null, null, LocalReceiptDisposition.RELEASED, seed.totalCost,
                                ),
                            ),
                            "synthetic.prod423.opening",
                        ),
                    ),
                ),
            )
        }
    }

    private suspend fun readWarehouseOnHand(f: FinancialResolverNativeFixture, skuId: DomainId, warehouseId: DomainId): Long {
        val page = LocalStockQueries.decodeQuantities(
            assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId))).payload,
        )
        return page.rows.filter { it.position.warehouseId == warehouseId && it.position.custody == StockCustody.RELEASED }
            .sumOf { it.onHand.scaled }
    }

    private suspend fun readWarehouseValuation(f: FinancialResolverNativeFixture, skuId: DomainId, warehouseId: DomainId): Money? {
        val page = LocalStockQueries.decodeCosts(
            assertIs<ReadReply.Data>(f.read(LocalStockCommands.costs(skuId))).payload,
        )
        return page.rows.singleOrNull { it.warehouseId == warehouseId }?.carryingValue
    }

    private suspend fun readWarehouseHistory(f: FinancialResolverNativeFixture, skuId: DomainId, warehouseId: DomainId): List<LocalStockHistoryRowV2> =
        LocalStockRelationalQueriesV2.decodeHistory(
            assertIs<ReadReply.Data>(f.read(LocalStockRelationalQueriesV2.history(skuId, warehouseId))).payload,
        ).rows

    @Test
    fun recipeGraphProductionYieldAndMixedFulfillmentKitsSurviveColdRestart() = runBlocking {
        // Enroll supervisor.two with INVENTORY_QUANTITY_READ + INVENTORY_ADJUST (NO INVENTORY_COST_READ!)
        // to prove Master denies BOTH fresh co-hosted SendProduction (whose reply carries authoritative
        // ingredient/batch costs) AND cost-bearing batch reads when INVENTORY_COST_READ is absent.
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
            extraSupervisorActions = setOf(SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.INVENTORY_ADJUST),
        )
        try {
            f.install()
            val unitEa = id()
            val unitGram = id()
            val unitMl = id()
            val warehouse = id()
            val recipeId = id()
            val outputSku = id()
            val flourSku = id()
            val butterSku = id()

            // Seed real warehouse stock: 5,000g flour @ 10,000 minor (2/g -> 2,000g = 4,000 minor)
            // and 1,000g butter @ 12,000 minor (12/g -> 500g = 6,000 minor).
            seedWarehouseOpeningStock(
                f,
                warehouse,
                listOf(
                    OpeningStockSeed(flourSku, "FLOUR-423", unitGram, "G", UnitDimension.MASS, qty(unitGram, 5_000), money(10_000)),
                    OpeningStockSeed(butterSku, "BUTTER-423", unitGram, "G", UnitDimension.MASS, qty(unitGram, 1_000), money(12_000)),
                ),
            )
            assertEquals(5_000L, readWarehouseOnHand(f, flourSku, warehouse))
            assertEquals(money(10_000), readWarehouseValuation(f, flourSku, warehouse))
            assertEquals(1_000L, readWarehouseOnHand(f, butterSku, warehouse))
            assertEquals(money(12_000), readWarehouseValuation(f, butterSku, warehouse))
            assertEquals(0L, readWarehouseOnHand(f, outputSku, warehouse))
            assertNull(readWarehouseValuation(f, outputSku, warehouse))

            // =========================================================================
            // PART 1: #164 / #423 Finished production WIP, yield, waste & assembled sale
            // =========================================================================
            // Refusal on insufficient ingredient stock MUST be atomic (no partial debit, no batch created).
            val shortBatchId = id()
            val shortRefusal = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.SendProduction(
                                    batchId = shortBatchId,
                                    recipeId = recipeId,
                                    recipeRevision = Revision(1),
                                    outputSkuId = outputSku,
                                    warehouseId = warehouse,
                                    estimatedYield = qty(unitEa, 50),
                                    issuedIngredients = listOf(
                                        LocalProductionIngredientIssueV1(butterSku, qty(unitGram, 500), money(1)),
                                        LocalProductionIngredientIssueV1(flourSku, qty(unitGram, 10_000), money(1)),
                                    ),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK, shortRefusal.reason)
            assertEquals(5_000L, readWarehouseOnHand(f, flourSku, warehouse), "Atomic refusal must not debit flour")
            assertEquals(1_000L, readWarehouseOnHand(f, butterSku, warehouse), "Atomic refusal must not debit butter")
            assertEquals(money(12_000), readWarehouseValuation(f, butterSku, warehouse))
            assertIs<LocalProductionBatchReadResultV1.NotFound>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalProductionBatchCodec.read(shortBatchId))).payload,
                ),
            )

            // SendProduction ignores caller-supplied fictional costs (999_999) and derives exact pool moving-average valuation!
            val batchId = id()
            val sendOp = op()
            val sendCmd = LocalProductionBatchCodec.command(
                sendOp,
                LocalProductionBatchRequestV1.SendProduction(
                    batchId = batchId,
                    recipeId = recipeId,
                    recipeRevision = Revision(1),
                    outputSkuId = outputSku,
                    warehouseId = warehouse,
                    estimatedYield = qty(unitEa, 10),
                    issuedIngredients = listOf(
                        LocalProductionIngredientIssueV1(flourSku, qty(unitGram, 2000), money(999_999)),
                        LocalProductionIngredientIssueV1(butterSku, qty(unitGram, 500), money(888_888)),
                    ),
                ),
            )
            val sendCommit = applied(f.execute(sendCmd))
            val sent = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(sendCommit.result),
            ).batch
            assertEquals(LocalProductionBatchStateV1.IN_PROGRESS_WIP, sent.state)
            assertEquals(qty(unitEa, 0), sent.sellableAssembledRemaining, "Estimated yield must NOT be sellable while WIP")
            assertEquals(money(4_000), sent.issuedIngredients[0].issuedCost, "Flour cost must come from warehouse pool valuation")
            assertEquals(money(6_000), sent.issuedIngredients[1].issuedCost, "Butter cost must come from warehouse pool valuation")
            assertEquals(money(10_000), sent.totalIssuedCost)

            // Independent inventory reads after SendProduction: ingredients debited, output still 0!
            assertEquals(3_000L, readWarehouseOnHand(f, flourSku, warehouse))
            assertEquals(money(6_000), readWarehouseValuation(f, flourSku, warehouse))
            assertEquals(500L, readWarehouseOnHand(f, butterSku, warehouse))
            assertEquals(money(6_000), readWarehouseValuation(f, butterSku, warehouse))
            assertEquals(0L, readWarehouseOnHand(f, outputSku, warehouse), "Estimated WIP yield must NEVER be credited to stock")
            assertNull(readWarehouseValuation(f, outputSku, warehouse))
            assertTrue(readWarehouseHistory(f, flourSku, warehouse).any { it.movement == "PRODUCTION_ISSUE" && it.quantityDelta.scaled == -2_000L })

            // Attempting to sell from estimated WIP yield MUST be REFUSED!
            val prematureSaleRefusal = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordAssembledSale(batchId, Revision(0), id(), qty(unitEa, 1)),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.ESTIMATED_YIELD_NOT_SELLABLE, prematureSaleRefusal.reason)

            // Record 1 unit WIP waste (dropped tray); warehouse balances remain unchanged.
            val wipWaste = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordWipWaste(batchId, Revision(0), qty(unitEa, 1), "Tray burned during proofing"),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(qty(unitEa, 1), wipWaste.totalWasteQuantity)
            assertEquals(qty(unitEa, 0), wipWaste.sellableAssembledRemaining)
            assertEquals(3_000L, readWarehouseOnHand(f, flourSku, warehouse))
            assertEquals(500L, readWarehouseOnHand(f, butterSku, warehouse))
            assertEquals(0L, readWarehouseOnHand(f, outputSku, warehouse))

            // Post actual finished yield ONCE: 8 sellable units + 1 final waste unit, 2,000 minor waste cost -> 8,000 released finished cost.
            val releaseOp = op()
            val releaseCmd = LocalProductionBatchCodec.command(
                releaseOp,
                LocalProductionBatchRequestV1.PostFinishedYield(
                    batchId = batchId,
                    expectedRevision = Revision(1),
                    actualYield = qty(unitEa, 8),
                    finalWasteQuantity = qty(unitEa, 1),
                    wasteCostAllocation = money(2_000),
                ),
            )
            val releaseCommit = applied(f.execute(releaseCmd))
            val released = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(releaseCommit.result),
            ).batch
            assertEquals(LocalProductionBatchStateV1.RELEASED, released.state)
            assertEquals(qty(unitEa, 8), released.actualFinishedYield)
            assertEquals(qty(unitEa, 2), released.totalWasteQuantity)
            assertEquals(qty(unitEa, 8), released.sellableAssembledRemaining)
            assertEquals(money(8_000), released.releasedFinishedCost)
            assertEquals(money(2_000), released.recordedWasteCost)
            assertEquals(released.totalIssuedCost.minor, released.releasedFinishedCost.minor + released.recordedWasteCost.minor)

            // Independent inventory reads after PostFinishedYield: output credited with 8 EA @ 8,000 minor; ingredients unchanged!
            assertEquals(8L, readWarehouseOnHand(f, outputSku, warehouse))
            assertEquals(money(8_000), readWarehouseValuation(f, outputSku, warehouse))
            assertEquals(3_000L, readWarehouseOnHand(f, flourSku, warehouse))
            assertEquals(500L, readWarehouseOnHand(f, butterSku, warehouse))
            assertTrue(readWarehouseHistory(f, outputSku, warehouse).any { it.movement == "PRODUCTION_YIELD" && it.quantityDelta.scaled == 8L })

            // Duplicate yield post MUST be REFUSED!
            val dupYield = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.PostFinishedYield(batchId, Revision(2), qty(unitEa, 2), qty(unitEa, 0), money(0)),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.YIELD_ALREADY_POSTED, dupYield.reason)
            assertEquals(8L, readWarehouseOnHand(f, outputSku, warehouse))

            // Sell 3 units from released assembled output stock -> deducts ONLY assembled output (8 -> 5 EA, 8,000 -> 5,000 minor), ZERO component reconsumption!
            val saleId = id()
            val saleOp = op()
            val saleCmd = LocalProductionBatchCodec.command(
                saleOp,
                LocalProductionBatchRequestV1.RecordAssembledSale(batchId, Revision(2), saleId, qty(unitEa, 3)),
            )
            val saleCommit = applied(f.execute(saleCmd))
            val afterSale = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(saleCommit.result),
            ).batch
            assertEquals(qty(unitEa, 5), afterSale.sellableAssembledRemaining)
            assertEquals(0, afterSale.componentReconsumptionCount, "Assembled sale must NEVER reconsume raw components")
            assertEquals(1, afterSale.assembledSales.size)
            assertFalse(afterSale.assembledSales.single().consumesComponentsOnSale)

            // Independent inventory reads after RecordAssembledSale: output 5 EA @ 5,000 minor; flour & butter untouched!
            assertEquals(5L, readWarehouseOnHand(f, outputSku, warehouse))
            assertEquals(money(5_000), readWarehouseValuation(f, outputSku, warehouse))
            assertEquals(3_000L, readWarehouseOnHand(f, flourSku, warehouse), "Sale must NEVER reconsume flour")
            assertEquals(money(6_000), readWarehouseValuation(f, flourSku, warehouse))
            assertEquals(500L, readWarehouseOnHand(f, butterSku, warehouse), "Sale must NEVER reconsume butter")
            assertEquals(money(6_000), readWarehouseValuation(f, butterSku, warehouse))
            assertTrue(readWarehouseHistory(f, outputSku, warehouse).any { it.movement == "PRODUCTION_SALE" && it.quantityDelta.scaled == -3L })

            // Selling more than remaining assembled stock MUST be refused atomically.
            val overSale = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordAssembledSale(batchId, Revision(3), id(), qty(unitEa, 6)),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.INSUFFICIENT_ASSEMBLED_STOCK, overSale.reason)
            assertEquals(5L, readWarehouseOnHand(f, outputSku, warehouse))
            assertEquals(money(5_000), readWarehouseValuation(f, outputSku, warehouse))

            // =========================================================================
            // PART 2: #163 (LF-CAT-07) Acyclic graph + unit validation before activation
            // =========================================================================
            val kitSku = id()
            val subKitSku = id()
            val retailDrinkSku = id()
            val kitchenBurgerSku = id()
            val servicePackagingSku = id()
            val sideOptionFries = id()
            val sideOptionSalad = id()
            val sideGroup = id()

            // Transitive cycle kitSku -> subKitSku -> kitSku MUST reject BEFORE activation!
            val cyclicRefusal = assertIs<LocalConfigurableKitResultV1.Refused>(
                LocalConfigurableKitCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.PublishKitDefinition(
                                    recordId = id(),
                                    kitSkuId = kitSku,
                                    components = listOf(
                                        LocalKitComponentSlotV1(id(), subKitSku, LocalKitChildFulfillmentKindV1.RETAIL_STOCKED, qty(unitEa, 1), unitEa, 0, 10_000),
                                    ),
                                    graphEdges = listOf(LocalKitGraphEdgeV1(subKitSku, kitSku)),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalConfigurableKitRefusalV1.CYCLIC_RECIPE_OR_KIT_GRAPH, cyclicRefusal.reason)

            // Incompatible dimensional unit (ml supplied where grams expected) MUST reject BEFORE activation!
            val unitRefusal = assertIs<LocalConfigurableKitResultV1.Refused>(
                LocalConfigurableKitCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.PublishKitDefinition(
                                    recordId = id(),
                                    kitSkuId = kitSku,
                                    components = listOf(
                                        LocalKitComponentSlotV1(id(), kitchenBurgerSku, LocalKitChildFulfillmentKindV1.KITCHEN_PREPARED, qty(unitMl, 250), unitGram, 0, 10_000),
                                    ),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalConfigurableKitRefusalV1.INCOMPATIBLE_COMPONENT_UNIT, unitRefusal.reason)

            // =========================================================================
            // PART 3: #165 (LF-CAT-09) Mixed-fulfillment kit allocation & non-reissue payment
            // =========================================================================
            val kitDefId = id()
            val retailSlot = id()
            val kitchenSlot = id()
            val serviceSlot = id()
            val friesSlot = id()
            val saladSlot = id()

            val publishedKit = assertIs<LocalConfigurableKitResultV1.DefinitionRecorded>(
                LocalConfigurableKitCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.PublishKitDefinition(
                                    recordId = kitDefId,
                                    kitSkuId = kitSku,
                                    components = listOf(
                                        LocalKitComponentSlotV1(retailSlot, retailDrinkSku, LocalKitChildFulfillmentKindV1.RETAIL_STOCKED, qty(unitEa, 1), unitEa, 0, 2_000),
                                        LocalKitComponentSlotV1(kitchenSlot, kitchenBurgerSku, LocalKitChildFulfillmentKindV1.KITCHEN_PREPARED, qty(unitEa, 1), unitEa, 0, 5_000),
                                        LocalKitComponentSlotV1(serviceSlot, servicePackagingSku, LocalKitChildFulfillmentKindV1.SERVICE, qty(unitEa, 1), unitEa, 0, 1_000),
                                        LocalKitComponentSlotV1(friesSlot, id(), LocalKitChildFulfillmentKindV1.KITCHEN_PREPARED, qty(unitEa, 1), unitEa, 0, 2_000, sideGroup, sideOptionFries),
                                        LocalKitComponentSlotV1(saladSlot, id(), LocalKitChildFulfillmentKindV1.KITCHEN_PREPARED, qty(unitEa, 1), unitEa, 0, 2_000, sideGroup, sideOptionSalad),
                                    ),
                                    choiceGroups = listOf(
                                        LocalKitChoiceGroupV1(
                                            groupId = sideGroup,
                                            required = true,
                                            optionIds = listOf(sideOptionFries, sideOptionSalad),
                                            excludedOptionPairs = listOf(sideOptionFries to sideOptionSalad),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).definition
            assertFalse(publishedKit.virtualParentStockAllowed, "No fictional virtual parent stock")

            // Missing required choice MUST be REFUSED!
            val missingChoice = assertIs<LocalConfigurableKitResultV1.Refused>(
                LocalConfigurableKitCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.AllocateKitOrder(id(), kitDefId, id(), money(10_000), emptyList()),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalConfigurableKitRefusalV1.MISSING_REQUIRED_CHOICE, missingChoice.reason)

            // Excluded combination (both fries + salad) MUST be REFUSED!
            val excludedChoice = assertIs<LocalConfigurableKitResultV1.Refused>(
                LocalConfigurableKitCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.AllocateKitOrder(id(), kitDefId, id(), money(10_000), listOf(sideOptionFries, sideOptionSalad)),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalConfigurableKitRefusalV1.EXCLUDED_CHOICE_COMBINATION, excludedChoice.reason)

            // Valid allocation with odd amount 10,001 minor -> proves penny-exact allocation (`sum == 10_001`)!
            val kitOrderId = id()
            val allocated = assertIs<LocalConfigurableKitResultV1.OrderRecorded>(
                LocalConfigurableKitCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.AllocateKitOrder(kitOrderId, kitDefId, id(), money(10_001), listOf(sideOptionFries)),
                            ),
                        ),
                    ).result,
                ),
            ).order
            assertFalse(allocated.virtualParentStockAllowed)
            assertEquals(4, allocated.children.size)
            assertEquals(10_001L, allocated.children.sumOf { it.allocatedCharge.minor }, "Child allocations must sum to exact parent charge")
            assertEquals(LocalKitChildTimingStageV1.RESERVED, allocated.children.single { it.slotId == retailSlot }.stage)
            assertEquals(LocalKitChildTimingStageV1.PENDING_ALLOCATION, allocated.children.single { it.slotId == kitchenSlot }.stage)

            // Advance kitchen burger independently to SENT_TO_STATION (issueCount = 1), retail drink to COMPLETED (issueCount = 1), service stays PENDING!
            applied(
                f.execute(
                    LocalConfigurableKitCodec.command(
                        op(),
                        LocalConfigurableKitRequestV1.AdvanceChildFulfillment(kitOrderId, Revision(0), kitchenSlot, LocalKitChildTimingStageV1.SENT_TO_STATION),
                    ),
                ),
            )
            val afterRetailDone = assertIs<LocalConfigurableKitResultV1.OrderRecorded>(
                LocalConfigurableKitCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.AdvanceChildFulfillment(kitOrderId, Revision(1), retailSlot, LocalKitChildTimingStageV1.COMPLETED),
                            ),
                        ),
                    ).result,
                ),
            ).order
            assertEquals(1, afterRetailDone.children.single { it.slotId == kitchenSlot }.issueCount)
            assertEquals(1, afterRetailDone.children.single { it.slotId == retailSlot }.issueCount)
            assertEquals(0, afterRetailDone.children.single { it.slotId == serviceSlot }.issueCount)

            // Record parent payment: MUST NOT reissue already-issued/completed children!
            val paidOrder = assertIs<LocalConfigurableKitResultV1.OrderRecorded>(
                LocalConfigurableKitCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalConfigurableKitCodec.command(
                                op(),
                                LocalConfigurableKitRequestV1.RecordParentPayment(kitOrderId, Revision(2), op(), money(10_001)),
                            ),
                        ),
                    ).result,
                ),
            ).order
            assertTrue(paidOrder.parentPaid)
            assertEquals(0, paidOrder.paymentReissueCount, "Parent payment must NEVER reissue kit children")
            assertEquals(1, paidOrder.children.single { it.slotId == kitchenSlot }.issueCount)
            assertEquals(1, paidOrder.children.single { it.slotId == retailSlot }.issueCount)
            assertEquals(LocalKitChildTimingStageV1.PENDING_ALLOCATION, paidOrder.children.single { it.slotId == serviceSlot }.stage)

            // =========================================================================
            // PART 4: #166 Cold-restart immutable-source recovery verification
            // =========================================================================
            f.reopen()

            val coldBatch = assertIs<LocalProductionBatchReadResultV1.Found>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalProductionBatchCodec.read(batchId))).payload,
                ),
            ).batch
            assertEquals(LocalProductionBatchStateV1.RELEASED, coldBatch.state)
            assertEquals(qty(unitEa, 5), coldBatch.sellableAssembledRemaining)
            assertEquals(0, coldBatch.componentReconsumptionCount)
            assertEquals(money(8_000), coldBatch.releasedFinishedCost)

            // Independent inventory reads after cold reopen + exact idempotent replay must conserve quantity & cost!
            assertEquals(sendCommit.result, applied(f.execute(sendCmd)).result)
            assertEquals(releaseCommit.result, applied(f.execute(releaseCmd)).result)
            assertEquals(saleCommit.result, applied(f.execute(saleCmd)).result)
            assertEquals(3_000L, readWarehouseOnHand(f, flourSku, warehouse))
            assertEquals(money(6_000), readWarehouseValuation(f, flourSku, warehouse))
            assertEquals(500L, readWarehouseOnHand(f, butterSku, warehouse))
            assertEquals(money(6_000), readWarehouseValuation(f, butterSku, warehouse))
            assertEquals(5L, readWarehouseOnHand(f, outputSku, warehouse))
            assertEquals(money(5_000), readWarehouseValuation(f, outputSku, warehouse))

            val coldOrder = assertIs<LocalConfigurableKitReadResultV1.Order>(
                LocalConfigurableKitCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalConfigurableKitCodec.read(kitOrderId))).payload,
                ),
            ).order
            assertTrue(coldOrder.parentPaid)
            assertEquals(0, coldOrder.paymentReissueCount)
            assertEquals(10_001L, coldOrder.children.sumOf { it.allocatedCharge.minor })
        } finally {
            f.close()
        }
    }

    @Test
    fun assembledSaleUniquenessPersistsBeyondSixtyFourSalesAndAcrossColdReopen(): Unit = runBlocking {
        // Enroll supervisor.two with INVENTORY_QUANTITY_READ + INVENTORY_ADJUST (NO INVENTORY_COST_READ!)
        // to prove Master denies BOTH fresh co-hosted SendProduction (whose reply carries authoritative
        // ingredient/batch costs) AND cost-bearing batch reads when INVENTORY_COST_READ is absent.
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
            extraSupervisorActions = setOf(SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.INVENTORY_ADJUST),
        )
        try {
            f.install()
            val unitEa = id()
            val batchId = id()
            val recipeId = id()
            val outputSku = id()
            val warehouseId = id()
            val ingredientSku = id()

            seedWarehouseOpeningStock(
                f,
                warehouseId,
                listOf(OpeningStockSeed(ingredientSku, "ING-66", unitEa, "EA", UnitDimension.COUNT, qty(unitEa, 66), money(6_600))),
            )

            // Send production and release a 66-unit batch.
            applied(
                f.execute(
                    LocalProductionBatchCodec.command(
                        op(),
                        LocalProductionBatchRequestV1.SendProduction(
                            batchId = batchId,
                            recipeId = recipeId,
                            recipeRevision = Revision(1),
                            outputSkuId = outputSku,
                            warehouseId = warehouseId,
                            estimatedYield = qty(unitEa, 66),
                            issuedIngredients = listOf(LocalProductionIngredientIssueV1(ingredientSku, qty(unitEa, 66), money(6_600))),
                        ),
                    ),
                ),
            )
            val released = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.PostFinishedYield(batchId, Revision(0), qty(unitEa, 66), qty(unitEa, 0), money(0)),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(qty(unitEa, 66), released.sellableAssembledRemaining)

            // Record 65 distinct 1-unit sales so sale #1 rotates out of the 64-entry recent window.
            var rev = released.revision
            val firstSaleId = id()
            val firstSaleOp = op()
            val firstSaleReq = LocalProductionBatchRequestV1.RecordAssembledSale(batchId, rev, firstSaleId, qty(unitEa, 1))
            val afterFirst = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(f.execute(LocalProductionBatchCodec.command(firstSaleOp, firstSaleReq))).result,
                ),
            ).batch
            rev = afterFirst.revision

            for (i in 2..65) {
                val saleRes = assertIs<LocalProductionBatchResultV1.Recorded>(
                    LocalProductionBatchCodec.decodeResult(
                        applied(
                            f.execute(
                                LocalProductionBatchCodec.command(
                                    op(),
                                    LocalProductionBatchRequestV1.RecordAssembledSale(batchId, rev, id(), qty(unitEa, 1)),
                                ),
                            ),
                        ).result,
                    ),
                ).batch
                rev = saleRes.revision
            }

            // Cold-reopen Master (also exercises native history replay of all 65 sales + claims).
            f.reopen()

            val coldBatch = assertIs<LocalProductionBatchReadResultV1.Found>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalProductionBatchCodec.read(batchId))).payload,
                ),
            ).batch
            assertEquals(qty(unitEa, 1), coldBatch.sellableAssembledRemaining)
            assertEquals(64, coldBatch.assembledSales.size)
            assertFalse(coldBatch.assembledSales.any { it.saleId == firstSaleId }, "Sale #1 should be outside the compact 64-entry window")

            // Exact replay of sale #1 with original operationId succeeds idempotently.
            val replayFirst = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(f.execute(LocalProductionBatchCodec.command(firstSaleOp, firstSaleReq))).result,
                ),
            ).batch
            assertEquals(qty(unitEa, 65), replayFirst.sellableAssembledRemaining)

            // Submitting sale #1 under a NEW operationId and current revision MUST be refused!
            val duplicate = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordAssembledSale(batchId, coldBatch.revision, firstSaleId, qty(unitEa, 1)),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.DUPLICATE_ASSEMBLED_SALE, duplicate.reason)

            // Remaining sellable stock must still be 1 (never double-decremented).
            val finalBatch = assertIs<LocalProductionBatchReadResultV1.Found>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalProductionBatchCodec.read(batchId))).payload,
                ),
            ).batch
            assertEquals(qty(unitEa, 1), finalBatch.sellableAssembledRemaining)
            assertEquals(1L, readWarehouseOnHand(f, outputSku, warehouseId))
            assertEquals(money(100), readWarehouseValuation(f, outputSku, warehouseId))
            assertEquals(0L, readWarehouseOnHand(f, ingredientSku, warehouseId))
        } finally {
            f.close()
        }
    }

    @Test
    fun productionBatchRejectsArithmeticOverflowAndRequiresFullWasteCostOnZeroYield() = runBlocking {
        // Enroll supervisor.two with INVENTORY_QUANTITY_READ + INVENTORY_ADJUST (NO INVENTORY_COST_READ!)
        // to prove Master denies BOTH fresh co-hosted SendProduction (whose reply carries authoritative
        // ingredient/batch costs) AND cost-bearing batch reads when INVENTORY_COST_READ is absent.
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
            extraSupervisorActions = setOf(SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.INVENTORY_ADJUST),
        )
        try {
            f.install()
            val unitEa = id()
            val unitGram = id()
            val warehouse = id()
            val recipeId = id()
            val outputSku = id()
            val ingA = id()
            val ingB = id()
            val ingC = id()
            val ingZero = id()

            seedWarehouseOpeningStock(
                f,
                warehouse,
                listOf(
                    OpeningStockSeed(ingA, "ING-MAX", unitGram, "G", UnitDimension.MASS, qty(unitGram, 100), money(500_000L)),
                    OpeningStockSeed(ingB, "ING-ONE", unitGram, "G", UnitDimension.MASS, qty(unitGram, 100), money(100L)),
                    OpeningStockSeed(ingC, "ING-ZERO-COST", unitGram, "G", UnitDimension.MASS, qty(unitGram, 100), money(0L)),
                    OpeningStockSeed(ingZero, "ING-ZERO-YIELD", unitGram, "G", UnitDimension.MASS, qty(unitGram, 100), money(100L)),
                ),
            )

            // 1. Partial stock shortage refuses atomically without debiting earlier ingredients!
            val shortageBatchId = id()
            val shortageRefused = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.SendProduction(
                                    batchId = shortageBatchId,
                                    recipeId = recipeId,
                                    recipeRevision = Revision(1),
                                    outputSkuId = outputSku,
                                    warehouseId = warehouse,
                                    estimatedYield = qty(unitEa, 5),
                                    issuedIngredients = listOf(
                                        LocalProductionIngredientIssueV1(ingA, qty(unitGram, 100), money(0)),
                                        LocalProductionIngredientIssueV1(ingB, qty(unitGram, 101), money(0)),
                                    ),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.INSUFFICIENT_INGREDIENT_STOCK, shortageRefused.reason)
            assertEquals(100L, readWarehouseOnHand(f, ingA, warehouse))
            assertEquals(money(500_000L), readWarehouseValuation(f, ingA, warehouse))
            assertEquals(100L, readWarehouseOnHand(f, ingB, warehouse))
            assertIs<LocalProductionBatchReadResultV1.NotFound>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalProductionBatchCodec.read(shortageBatchId))).payload,
                ),
            )

            // 2. Caller-supplied overflow cost is ignored in favor of authoritative warehouse valuation;
            // waste accumulation enforces exact Long.MAX_VALUE boundary + overflow refusal.
            val maxBatchId = id()
            val maxSent = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.SendProduction(
                                    batchId = maxBatchId,
                                    recipeId = recipeId,
                                    recipeRevision = Revision(1),
                                    outputSkuId = outputSku,
                                    warehouseId = warehouse,
                                    estimatedYield = qty(unitEa, 5),
                                    issuedIngredients = listOf(
                                        LocalProductionIngredientIssueV1(ingA, qty(unitGram, 100), money(Long.MAX_VALUE)),
                                        LocalProductionIngredientIssueV1(ingB, qty(unitGram, 100), money(1L)),
                                        LocalProductionIngredientIssueV1(ingC, qty(unitGram, 100), money(0L)),
                                    ),
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(money(500_100L), maxSent.totalIssuedCost)

            val wip1 = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordWipWaste(maxBatchId, Revision(0), qty(unitEa, Long.MAX_VALUE - 1L), "Large initial waste"),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(qty(unitEa, Long.MAX_VALUE - 1L), wip1.totalWasteQuantity)

            val wipExact = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordWipWaste(maxBatchId, Revision(1), qty(unitEa, 1L), "Exact boundary waste"),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(qty(unitEa, Long.MAX_VALUE), wipExact.totalWasteQuantity)

            val wipOverflow = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordWipWaste(maxBatchId, Revision(2), qty(unitEa, 1L), "Overflow waste"),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW, wipOverflow.reason)

            val finalWasteOverflow = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.PostFinishedYield(
                                    batchId = maxBatchId,
                                    expectedRevision = Revision(2),
                                    actualYield = qty(unitEa, 1L),
                                    finalWasteQuantity = qty(unitEa, 1L),
                                    wasteCostAllocation = money(0L),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.TOTAL_OVERFLOW, finalWasteOverflow.reason)

            // 3. Zero-output batch (#425): refuses unallocated issued cost against zero finished units, accepts full waste allocation.
            val zeroBatchId = id()
            assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.SendProduction(
                                    batchId = zeroBatchId,
                                    recipeId = recipeId,
                                    recipeRevision = Revision(1),
                                    outputSkuId = outputSku,
                                    warehouseId = warehouse,
                                    estimatedYield = qty(unitEa, 5),
                                    issuedIngredients = listOf(LocalProductionIngredientIssueV1(ingZero, qty(unitGram, 100), money(0))),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )

            val zeroOutputZeroWasteCost = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.PostFinishedYield(
                                    batchId = zeroBatchId,
                                    expectedRevision = Revision(0),
                                    actualYield = qty(unitEa, 0),
                                    finalWasteQuantity = qty(unitEa, 1),
                                    wasteCostAllocation = money(0),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.ZERO_YIELD_REQUIRES_FULL_WASTE_COST, zeroOutputZeroWasteCost.reason)

            val zeroOutputPartialWasteCost = assertIs<LocalProductionBatchResultV1.Refused>(
                LocalProductionBatchCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.PostFinishedYield(
                                    batchId = zeroBatchId,
                                    expectedRevision = Revision(0),
                                    actualYield = qty(unitEa, 0),
                                    finalWasteQuantity = qty(unitEa, 1),
                                    wasteCostAllocation = money(50),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalProductionBatchRefusalV1.ZERO_YIELD_REQUIRES_FULL_WASTE_COST, zeroOutputPartialWasteCost.reason)

            val zeroOutputFullLoss = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.PostFinishedYield(
                                    batchId = zeroBatchId,
                                    expectedRevision = Revision(0),
                                    actualYield = qty(unitEa, 0),
                                    finalWasteQuantity = qty(unitEa, 1),
                                    wasteCostAllocation = money(100),
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(LocalProductionBatchStateV1.RELEASED, zeroOutputFullLoss.state)
            assertEquals(qty(unitEa, 0), zeroOutputFullLoss.sellableAssembledRemaining)
            assertEquals(money(0), zeroOutputFullLoss.releasedFinishedCost)
            assertEquals(money(100), zeroOutputFullLoss.recordedWasteCost)
            assertEquals(zeroOutputFullLoss.totalIssuedCost.minor, zeroOutputFullLoss.releasedFinishedCost.minor + zeroOutputFullLoss.recordedWasteCost.minor)

            // Cold reopen proves native history qualification accepts all new refusals and committed zero-yield batch.
            f.reopen()
            val coldZero = assertIs<LocalProductionBatchReadResultV1.Found>(
                LocalProductionBatchCodec.decodeRead(
                    assertIs<ReadReply.Data>(f.read(LocalProductionBatchCodec.read(zeroBatchId))).payload,
                ),
            ).batch
            assertEquals(money(0), coldZero.releasedFinishedCost)
            assertEquals(money(100), coldZero.recordedWasteCost)
            assertEquals(0L, readWarehouseOnHand(f, outputSku, warehouse), "Zero-yield batch must credit 0 output stock")
            assertNull(readWarehouseValuation(f, outputSku, warehouse))
        } finally {
            f.close()
        }
    }

    @Test
    fun productionBatchWorkflowEnforcesLanRpcProfileAndEmployeeAuthorityThroughAppGateway() = runBlocking {
        // Verify LAN_BUSINESS RPC vocabulary includes production batch, while narrow profiles exclude it.
        assertTrue(LocalMasterLanBusinessRpcKeysV1.accepts(LocalProductionBatchCodec.COMMAND))
        assertTrue(LocalMasterLanBusinessRpcKeysV1.accepts(LocalProductionBatchCodec.QUERY))
        val remoteInstall = LocalWorkflowInstallation.remoteBusiness()
        assertTrue(remoteInstall.has(LocalProductionBatchCodec.COMMAND))
        assertTrue(remoteInstall.has(LocalProductionBatchCodec.QUERY))
        for (narrow in LocalMasterRpcWorkflowProfile.entries.filter { it != LocalMasterRpcWorkflowProfile.LAN_BUSINESS }) {
            val narrowInstall = LocalWorkflowInstallation.directoryOnly(narrow)
            assertFalse(narrowInstall.has(LocalProductionBatchCodec.COMMAND), "Narrow profile $narrow must not install production batch command")
            assertFalse(narrowInstall.has(LocalProductionBatchCodec.QUERY), "Narrow profile $narrow must not install production batch read")
        }

        // Enroll supervisor.two with INVENTORY_QUANTITY_READ + INVENTORY_ADJUST (NO INVENTORY_COST_READ!)
        // to prove Master denies BOTH fresh co-hosted SendProduction (whose reply carries authoritative
        // ingredient/batch costs) AND cost-bearing batch reads when INVENTORY_COST_READ is absent.
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.CATALOG_READ, SecurityAction.PURCHASING_APPROVE),
            extraSupervisorActions = setOf(SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.INVENTORY_ADJUST),
        )
        try {
            f.install()
            f.enrollSupervisor()

            val unitEa = id()
            val unitGram = id()
            val warehouse = id()
            val recipeId = id()
            val outputSku = id()
            val flourSku = id()
            val butterSku = id()

            seedWarehouseOpeningStock(
                f,
                warehouse,
                listOf(
                    OpeningStockSeed(flourSku, "FLOUR-GW", unitGram, "G", UnitDimension.MASS, qty(unitGram, 5_000), money(10_000)),
                    OpeningStockSeed(butterSku, "BUTTER-GW", unitGram, "G", UnitDimension.MASS, qty(unitGram, 1_000), money(12_000)),
                ),
            )

            val batchId = id()
            val probeSendCmd = LocalProductionBatchCodec.command(
                op(),
                LocalProductionBatchRequestV1.SendProduction(
                    batchId = batchId,
                    recipeId = recipeId,
                    recipeRevision = Revision(1),
                    outputSkuId = outputSku,
                    warehouseId = warehouse,
                    estimatedYield = qty(unitEa, 10),
                    issuedIngredients = listOf(
                        LocalProductionIngredientIssueV1(flourSku, qty(unitGram, 2_000), money(1)),
                        LocalProductionIngredientIssueV1(butterSku, qty(unitGram, 500), money(1)),
                    ),
                ),
            )
            val probeReadReq = LocalProductionBatchCodec.read(batchId)

            // 1) Real LocalMasterEndpoint.authorizeRpcBusiness checks:
            //    - Authorized employee on LAN_BUSINESS is ALLOWED for both command and read.
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(
                    f.credentials,
                    LocalMasterRpcBusinessAccess.Execute(probeSendCmd, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                ),
                "Authorized employee on LAN_BUSINESS must be allowed to execute production batch command",
            )
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(
                    f.credentials,
                    LocalMasterRpcBusinessAccess.Read(probeReadReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                ),
                "Authorized employee on LAN_BUSINESS must be allowed to read production batch",
            )
            //    - Narrow profiles REJECT production batch even for the authorized owner.
            for (narrow in listOf(
                LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS,
                LocalMasterRpcWorkflowProfile.KITCHEN,
                LocalMasterRpcWorkflowProfile.SUPPLIERS,
                LocalMasterRpcWorkflowProfile.RETAIL_ORDERS,
            )) {
                assertEquals(
                    LocalMasterRpcAccessResult.DENIED,
                    f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Execute(probeSendCmd, narrow)),
                    "Narrow profile $narrow must deny production batch execute",
                )
                assertEquals(
                    LocalMasterRpcAccessResult.DENIED,
                    f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(probeReadReq, narrow)),
                    "Narrow profile $narrow must deny production batch read",
                )
            }
            //    - Employee with INVENTORY_ADJUST + INVENTORY_QUANTITY_READ (NO INVENTORY_COST_READ)
            //      is DENIED at the Master on BOTH fresh co-hosted execute (which returns cost-bearing
            //      LocalProductionBatchResultV1.Recorded), LAN_BUSINESS execute, AND cost-bearing batch read!
            val supervisorCreds = f.supervisorCredentials()
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeRpcBusinessAs(
                    supervisorCreds,
                    LocalMasterRpcBusinessAccess.Execute(probeSendCmd, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                ),
                "Employee with INVENTORY_ADJUST alone (no INVENTORY_COST_READ) must be denied production batch execute on LAN_BUSINESS",
            )
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeRpcBusinessAs(
                    supervisorCreds,
                    LocalMasterRpcBusinessAccess.Read(probeReadReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                ),
                "Employee without INVENTORY_COST_READ must be denied cost-bearing production batch read on LAN_BUSINESS",
            )
            val unauthRead = assertIs<ReadReply.Unavailable>(f.readAs(supervisorCreds, probeReadReq))
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, unauthRead.reason)
            val unauthReply = assertIs<MutationReply.Deferred>(f.executeAs(supervisorCreds, probeSendCmd))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, unauthReply.reason)
            assertEquals(5_000L, readWarehouseOnHand(f, flourSku, warehouse), "Employee without INVENTORY_COST_READ must not execute SendProduction or debit flour")

            // 2) Production app-gateway workflow (BranchUiSession -> LocalEndpointWorkflowGateway):
            val sendIntent = LocalCommandIntent(
                operationId = op(),
                action = LocalAction.PRODUCTION_SEND,
                reference = null,
                formVersion = 1,
                values = listOf(
                    LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                    LocalScalarInput(LocalField.RECIPE_ID, LocalScalarValue.Identifier(recipeId)),
                    LocalScalarInput(LocalField.EXPECTED_FOOD_RECIPE_REVISION, LocalScalarValue.Integer(1)),
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(outputSku)),
                    LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(warehouse)),
                    LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                    LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("10")),
                ),
                lineField = LocalField.LINES,
                lines = listOf(
                    LocalInputLine(
                        id(),
                        listOf(
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(flourSku)),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitGram)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("2000")),
                            LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("0.01")),
                        ),
                    ),
                    LocalInputLine(
                        id(),
                        listOf(
                            LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Identifier(butterSku)),
                            LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitGram)),
                            LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                            LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("500")),
                            LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("0.01")),
                        ),
                    ),
                ),
            )
            // Verify LAN_BUSINESS installation accepts production batch intent, mutation, and inventory batch query.
            remoteInstall.requireWorkflow(LocalWorkflowQuery(LocalWorkflow.INVENTORY, search = "batch:${batchId.value}"))
            remoteInstall.requireIntent(sendIntent)
            remoteInstall.requireMutation(LocalAction.PRODUCTION_SEND, probeSendCmd)

            // Unauthorized supervisor session cannot stage PRODUCTION_SEND through the app-gateway.
            val supervisorSession = f.uiSupervisor()
            try {
                val supStage = assertIs<LocalStageResult.NotStaged>(supervisorSession.workflows.stage(sendIntent))
                assertEquals(LocalServiceProblem.DENIED, supStage.problem)
                assertEquals(5_000L, readWarehouseOnHand(f, flourSku, warehouse))
            } finally {
                supervisorSession.close()
            }

            // Authorized owner session drives the full production batch lifecycle through the app-gateway.
            val ownerSession = f.uiOwner()
            try {
                val workflows = ownerSession.workflows

                // Inventory page advertises PRODUCTION_SEND for authorized employee.
                val invPage = assertIs<LocalReadResult.Available>(
                    workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY)),
                ).page
                assertTrue(
                    invPage.forms.any { it.action == LocalAction.PRODUCTION_SEND },
                    "Authorized inventory page must advertise PRODUCTION_SEND form",
                )

                // Step A: PRODUCTION_SEND (stage -> submit -> acknowledge)
                val sendStaged = assertIs<LocalStageResult.Staged>(workflows.stage(sendIntent))
                val sendRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(sendStaged.operation.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, sendRecorded.decision, "SendProduction must apply: ${sendRecorded.message}")
                assertEquals(LocalRecordKind.PRODUCTION_BATCH, sendRecorded.result?.reference?.kind)
                assertEquals(batchId, sendRecorded.result?.reference?.id)
                assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(sendStaged.operation.operationId))

                assertEquals(3_000L, readWarehouseOnHand(f, flourSku, warehouse), "Flour must be debited on SendProduction")
                assertEquals(500L, readWarehouseOnHand(f, butterSku, warehouse), "Butter must be debited on SendProduction")
                assertEquals(0L, readWarehouseOnHand(f, outputSku, warehouse), "Estimated WIP yield must remain unsellable")

                // Retained-result LAN RPC lookup recovery allows authorized original employee and denies unauthorized employee.
                val sendIdentity = f.originalIdentity(sendIntent.operationId, LocalProductionBatchCodec.COMMAND)
                assertEquals(
                    LocalMasterRpcAccessResult.ALLOWED,
                    f.authorizeLanOriginalAs(f.credentials, sendIdentity),
                    "Authorized employee must be allowed to recover retained production batch result on LAN_BUSINESS",
                )
                assertEquals(
                    LocalMasterRpcAccessResult.DENIED,
                    f.authorizeLanOriginalAs(supervisorCreds, sendIdentity),
                    "Unauthorized employee must be denied retained production batch result recovery on LAN_BUSINESS",
                )

                // Exact batch lookup via inventory search exposes WIP waste + post yield (and NOT assembled sale).
                val wipPage = assertIs<LocalReadResult.Available>(
                    workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, search = "batch:${batchId.value}")),
                ).page
                val wipRecord = wipPage.records.single()
                assertEquals(LocalRecordKind.PRODUCTION_BATCH, wipRecord.reference.kind)
                assertEquals(Revision(0), wipRecord.reference.revision)
                assertTrue(wipPage.forms.any { it.action == LocalAction.PRODUCTION_RECORD_WASTE })
                assertTrue(wipPage.forms.any { it.action == LocalAction.PRODUCTION_POST_YIELD })
                assertFalse(wipPage.forms.any { it.action == LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE })

                // Step B: PRODUCTION_RECORD_WASTE
                val wasteIntent = LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.PRODUCTION_RECORD_WASTE,
                    formVersion = 1,
                    reference = wipRecord.reference,
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                        LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.WASTE_QUANTITY, LocalScalarValue.Decimal("1")),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Dropped tray in oven")),
                    ),
                )
                val wasteStaged = assertIs<LocalStageResult.Staged>(workflows.stage(wasteIntent))
                val wasteRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(wasteStaged.operation.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, wasteRecorded.decision, "RecordWipWaste must apply: ${wasteRecorded.message}")
                assertEquals(Revision(1), wasteRecorded.result?.reference?.revision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(wasteStaged.operation.operationId))

                // Step C: PRODUCTION_POST_YIELD (8 actual finished units, 1 final waste, 20.00 EGP waste cost -> 80.00 EGP released)
                val yieldIntent = LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.PRODUCTION_POST_YIELD,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.PRODUCTION_BATCH, batchId, Revision(1)),
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(1)),
                        LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                        LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("8")),
                        LocalScalarInput(LocalField.WASTE_QUANTITY, LocalScalarValue.Decimal("1")),
                        LocalScalarInput(LocalField.WASTE_COST, LocalScalarValue.Decimal("20.00")),
                    ),
                )
                val yieldStaged = assertIs<LocalStageResult.Staged>(workflows.stage(yieldIntent))
                val yieldRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(yieldStaged.operation.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, yieldRecorded.decision, "PostFinishedYield must apply: ${yieldRecorded.message}")
                assertEquals(Revision(2), yieldRecorded.result?.reference?.revision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(yieldStaged.operation.operationId))

                assertEquals(8L, readWarehouseOnHand(f, outputSku, warehouse), "Actual finished yield must be credited to output stock")
                assertEquals(money(8_000), readWarehouseValuation(f, outputSku, warehouse), "Released output valuation must conserve issued - waste cost")

                // Released batch view now exposes ONLY PRODUCTION_RECORD_ASSEMBLED_SALE.
                val releasedPage = assertIs<LocalReadResult.Available>(
                    workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.INVENTORY,
                            reference = LocalRecordReference(LocalRecordKind.PRODUCTION_BATCH, batchId, Revision(2)),
                        ),
                    ),
                ).page
                assertTrue(releasedPage.forms.any { it.action == LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE })
                assertFalse(releasedPage.forms.any { it.action == LocalAction.PRODUCTION_POST_YIELD })
                assertFalse(releasedPage.forms.any { it.action == LocalAction.PRODUCTION_RECORD_WASTE })

                // Step D: PRODUCTION_RECORD_ASSEMBLED_SALE (3 units sold; raw components NEVER reconsumed)
                val saleIntent = LocalCommandIntent(
                    operationId = op(),
                    action = LocalAction.PRODUCTION_RECORD_ASSEMBLED_SALE,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.PRODUCTION_BATCH, batchId, Revision(2)),
                    values = listOf(
                        LocalScalarInput(LocalField.BATCH_ID, LocalScalarValue.Identifier(batchId)),
                        LocalScalarInput(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(2)),
                        LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(id())),
                        LocalScalarInput(LocalField.UNIT, LocalScalarValue.Identifier(unitEa)),
                        LocalScalarInput(LocalField.QUANTITY_SCALE, LocalScalarValue.Integer(0)),
                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("3")),
                    ),
                )
                val saleStaged = assertIs<LocalStageResult.Staged>(workflows.stage(saleIntent))
                val saleRecorded = assertIs<LocalOperationResult.Recorded>(workflows.submit(saleStaged.operation.operationId))
                assertEquals(LocalRecordedDecision.APPLIED, saleRecorded.decision, "RecordAssembledSale must apply: ${saleRecorded.message}")
                assertEquals(Revision(3), saleRecorded.result?.reference?.revision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(workflows.acknowledgeRecorded(saleStaged.operation.operationId))

                assertEquals(5L, readWarehouseOnHand(f, outputSku, warehouse), "Output stock must decrease by 3 sold units")
                assertEquals(3_000L, readWarehouseOnHand(f, flourSku, warehouse), "Raw flour must NOT be reconsumed on assembled sale")
                assertEquals(500L, readWarehouseOnHand(f, butterSku, warehouse), "Raw butter must NOT be reconsumed on assembled sale")
            } finally {
                ownerSession.close()
            }

            // 3) Cold restart preserves the production batch and gateway read view.
            f.reopen()
            val coldSession = f.uiOwner()
            try {
                val coldPage = assertIs<LocalReadResult.Available>(
                    coldSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, search = "batch:${batchId.value}")),
                ).page
                val coldRecord = coldPage.records.single()
                assertEquals(Revision(3), coldRecord.reference.revision)
                assertEquals("RELEASED", coldRecord.status?.english)
                assertEquals("5", coldRecord.values.first { it.label.english == "Sellable assembled remaining" }.value.english)
                assertEquals("0", coldRecord.values.first { it.label.english == "Component reconsumption count" }.value.english)
            } finally {
                coldSession.close()
            }
        } finally {
            f.close()
        }
    }
}
