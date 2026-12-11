package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Cold-reopen regression test for `LocalConfigurationBatchHistoryProducer` BEFORE-cut
 * prefetching (#632 / #198). Exercises multi-batch SKU installs (absent and present
 * `UNIT_INDEX`, `HISTORY_INDEX`, `BATCH_UNIT_INDEX_MODE_CLAIM`, `POLICY_CURRENT`, and
 * `OVERRIDE_CURRENT` keys) followed by a SKU revision update and genuine cold reopen.
 */
class LocalConfigurationBatchColdReopenNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun qty(unit: DomainId, count: Long) = Quantity(unit, count, 0)
    private val effectiveFrom = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    @Test
    fun multiBatchCatalogInstallAndUpdateSurvivesColdReopenWithBeforePrefetch(): Unit = runBlocking {
        val f = FoodRefundResolverNativeFixture(id())
        try {
            f.install()
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val each = id()
            val unitDef = CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)

            val batch1Defs = (1..20).map { idx ->
                val skuId = id()
                val ruleId = id()
                LocalPublishedSkuV1(
                    company, id(), skuId, id(),
                    /* catalogRevision = */ Revision(idx.toLong()), /* skuRevision = */ Revision(1),
                    LocalNamesV1("Batch1 SKU $idx", "صنف دفعة1 $idx"), "B1-$idx",
                    listOf("622901${idx.toString().padStart(6, '0')}"), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            ruleId, Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "${10 + idx}.00"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(unitDef),
                )
            }
            val updatedFirst = batch1Defs.first().copy(
                publicationId = id(),
                skuRevision = Revision(2),
                catalogRevision = Revision(21),
                prices = listOf(
                    batch1Defs.first().prices.single().copy(
                        revision = Revision(2),
                        unitPrice = UnitPrice.parse(Currency.EGP, "99.50"),
                    ),
                ),
            )
            val batch2NewDefs = (21..39).map { idx ->
                val skuId = id()
                LocalPublishedSkuV1(
                    company, id(), skuId, id(),
                    /* catalogRevision = */ Revision((idx + 1).toLong()), /* skuRevision = */ Revision(1),
                    LocalNamesV1("Batch2 SKU $idx", "صنف دفعة2 $idx"), "B2-$idx",
                    listOf("622902${idx.toString().padStart(6, '0')}"), each, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, qty(each, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, "${20 + idx}.00"), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(unitDef),
                )
            }

            suspend fun signAndApplyBatch(defs: List<LocalPublishedSkuV1>) {
                val batchItems = defs.map { def ->
                    CompanyCatalogBatchItemProposal(
                        def.publicationId, def.skuId, LocalConfigurationCodec.canonicalPublication(def),
                    )
                }
                val batchOut = assertIs<LocalCompanyAuthorityResult.Value<CompanyCatalogBatchOutput>>(
                    f.publications.publishCatalogBatch(
                        CompanyCatalogBatchProposal(company, id(), batchItems),
                        "head.one",
                        "synthetic-head-pass-2026".toCharArray(),
                    ),
                ).value
                val sigByPub = batchOut.itemSignatures.associateBy { it.publicationId }
                val signed = defs.map { def ->
                    val sig = sigByPub.getValue(def.publicationId)
                    LocalSignedSkuV1(def, sig.signingKeyId, sig.signatureHex)
                }
                committed(f.execute(LocalConfigurationBatchCodec.command(op(), LocalConfigurationBatchRequestV1(signed))))
            }

            // Batch 1 creates HISTORY_INDEX, BATCH_UNIT_INDEX_MODE_CLAIM, UNIT_INDEX + 20 SKUs.
            signAndApplyBatch(batch1Defs)
            // Batch 2 reuses existing HISTORY_INDEX/UNIT_INDEX/mode claim, updates SKU #1, and inserts 19 new SKUs.
            signAndApplyBatch(listOf(updatedFirst) + batch2NewDefs)

            // Cold reopen exercises LocalConfigurationBatchHistoryProducer with withBeforePrefetch across both batches.
            f.reopen()

            val updatedLookup = LocalConfigurationCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(
                        ReadRequest(
                            LocalConfigurationProfile.QUERY,
                            LocalConfigurationCodec.query(
                                LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = updatedFirst.skuId),
                            ),
                        ),
                    ),
                ).payload,
            )
            val reopenedFirst = assertIs<LocalConfigurationDetailV1.Sku>(updatedLookup.detail)
            assertEquals(updatedFirst.skuId, reopenedFirst.skuId)
            assertEquals(Revision(2), reopenedFirst.skuRevision)
            assertEquals(Revision(21), reopenedFirst.publicationRevision)
            assertEquals(UnitPrice.parse(Currency.EGP, "99.50"), reopenedFirst.prices.single().unitPrice)

            val lastExpected = batch2NewDefs.last()
            val lastLookup = LocalConfigurationCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(
                        ReadRequest(
                            LocalConfigurationProfile.QUERY,
                            LocalConfigurationCodec.query(
                                LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, barcode = lastExpected.barcodes.single()),
                            ),
                        ),
                    ),
                ).payload,
            )
            val reopenedLast = assertIs<LocalConfigurationDetailV1.Sku>(lastLookup.detail)
            assertEquals(lastExpected.skuId, reopenedLast.skuId)
            assertEquals(Revision(1), reopenedLast.skuRevision)
            assertEquals(Revision(40), reopenedLast.publicationRevision)
            // Batch 1 initializes catalogRevision = 0; Batch 2 increments catalogRevision once to 1.
            assertEquals(Revision(1), lastLookup.catalogRevision)
            assertEquals(Revision(1), updatedLookup.catalogRevision)
        } finally {
            f.close()
        }
    }
}
