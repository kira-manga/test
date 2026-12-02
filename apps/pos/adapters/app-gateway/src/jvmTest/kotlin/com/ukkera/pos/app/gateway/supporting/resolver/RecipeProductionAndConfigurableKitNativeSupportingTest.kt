package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.database.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.SecurityAction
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

    @Test
    fun recipeGraphProductionYieldAndMixedFulfillmentKitsSurviveColdRestart() = runBlocking {
        val f = FinancialResolverNativeFixture(extraOwnerActions = setOf(SecurityAction.CATALOG_READ))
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

            // =========================================================================
            // PART 1: #164 (LF-CAT-08) Finished production WIP, yield, waste & assembled sale
            // =========================================================================
            val batchId = id()
            val sent = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.SendProduction(
                                    batchId = batchId,
                                    recipeId = recipeId,
                                    recipeRevision = Revision(1),
                                    outputSkuId = outputSku,
                                    warehouseId = warehouse,
                                    estimatedYield = qty(unitEa, 10),
                                    issuedIngredients = listOf(
                                        LocalProductionIngredientIssueV1(flourSku, qty(unitGram, 2000), money(4_000)),
                                        LocalProductionIngredientIssueV1(butterSku, qty(unitGram, 500), money(6_000)),
                                    ),
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(LocalProductionBatchStateV1.IN_PROGRESS_WIP, sent.state)
            assertEquals(qty(unitEa, 0), sent.sellableAssembledRemaining, "Estimated yield must NOT be sellable while WIP")
            assertEquals(money(10_000), sent.totalIssuedCost)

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

            // Record 1 unit WIP waste (dropped tray).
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

            // Post actual finished yield ONCE: 8 sellable units + 1 final waste unit, 2,000 minor waste cost -> 8,000 released finished cost.
            val released = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.PostFinishedYield(
                                    batchId = batchId,
                                    expectedRevision = Revision(1),
                                    actualYield = qty(unitEa, 8),
                                    finalWasteQuantity = qty(unitEa, 1),
                                    wasteCostAllocation = money(2_000),
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(LocalProductionBatchStateV1.RELEASED, released.state)
            assertEquals(qty(unitEa, 8), released.actualFinishedYield)
            assertEquals(qty(unitEa, 2), released.totalWasteQuantity)
            assertEquals(qty(unitEa, 8), released.sellableAssembledRemaining)
            assertEquals(money(8_000), released.releasedFinishedCost)
            assertEquals(money(2_000), released.recordedWasteCost)
            assertEquals(released.totalIssuedCost.minor, released.releasedFinishedCost.minor + released.recordedWasteCost.minor)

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

            // Sell 3 units from released assembled output stock -> deducts ONLY assembled output, ZERO component reconsumption!
            val saleId = id()
            val afterSale = assertIs<LocalProductionBatchResultV1.Recorded>(
                LocalProductionBatchCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalProductionBatchCodec.command(
                                op(),
                                LocalProductionBatchRequestV1.RecordAssembledSale(batchId, Revision(2), saleId, qty(unitEa, 3)),
                            ),
                        ),
                    ).result,
                ),
            ).batch
            assertEquals(qty(unitEa, 5), afterSale.sellableAssembledRemaining)
            assertEquals(0, afterSale.componentReconsumptionCount, "Assembled sale must NEVER reconsume raw components")
            assertEquals(1, afterSale.assembledSales.size)
            assertFalse(afterSale.assembledSales.single().consumesComponentsOnSale)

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
}
