@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * SELF-AUTHORED, NOT independent. paid-sale-commerce-link-selector-supporting-v1.0.0.
 * Expectations written before execution from the selector contract only: exactly the canonical,
 * self-hashed producer link of a paid sale under its own derived key is permanent. Links of
 * orders, collections, entitlements or return stock, a link under another key, a non-canonical
 * or damaged payload and a foreign schema stay updateable (and traced).
 */
class PaidSaleCommerceLinkSelectorSupportingTest {
    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())

    private fun link(kind: String, id: DomainId, generation: Revision = Revision(1)) = CommerceRowLinkV2(scope, kind, id,
        generation, sha256("row".encodeToByteArray()), OperationId.random(), DomainId.random(), "sales.collection.stock", 2,
        sha256("semantic".encodeToByteArray()))

    private fun row(key: AggregateKey, payload: StoredBytes, revision: Revision = Revision(1),
        schema: String = commerceLinkSchema(), digest: Boolean = true): StoredAggregate =
        StoredAggregate(key, revision, schema, payload,
            if (digest) sha256(payload.copyBytes()) else sha256("other".encodeToByteArray()))

    private fun encoded(value: CommerceRowLinkV2): StoredBytes = localSalesEncode(value, CommerceRowLinkV2.serializer())

    @Test fun selectsOnlyTheCanonicalPaidSaleLink() {
        val sale = DomainId.random()
        val saleKey = AggregateKey(LocalSalesStoreProfile.SALE_KIND, sale)
        val value = link(LocalSalesStoreProfile.SALE_KIND, sale)
        assertTrue(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(saleKey), encoded(value))))
        // The store refuses a rewrite of a selected row at any storage revision.
        assertTrue(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(saleKey), encoded(value), Revision(2))))

        for (kind in listOf(LocalSalesStoreProfile.ORDER_KIND, LocalSalesStoreProfile.COLLECTION_KIND,
            LocalSalesStoreProfile.ENTITLEMENT_KIND, LocalReturnStockProfileV1.STATE)) {
            val other = AggregateKey(kind, sale)
            assertFalse(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(other), encoded(link(kind, sale)))), kind)
        }
        val otherSale = AggregateKey(LocalSalesStoreProfile.SALE_KIND, DomainId.random())
        assertFalse(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(otherSale), encoded(value))))
        val text = encoded(value).copyBytes().decodeToString()
        val spaced = StoredBytes(("{ " + text.removePrefix("{")).encodeToByteArray())
        assertFalse(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(saleKey), spaced)))
        assertFalse(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(saleKey), StoredBytes("{".encodeToByteArray()))))
        assertFalse(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(saleKey), encoded(value), digest = false)))
        assertFalse(PaidSaleCommerceLinkSelectorV1.permanent(row(commerceLinkKey(saleKey), encoded(value),
            schema = "$COMMERCE_STOCK_LINK_KIND_V2/v1")))
        assertFalse(PaidSaleCommerceLinkSelectorV1.permanent(row(saleKey, encoded(value))))
    }
}
