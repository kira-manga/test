package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.LocalCollectionStockCodecV2
import com.ukkera.pos.sales.store.LocalCollectionStockRequestV2
import com.ukkera.pos.sales.store.LocalOrderLineV1
import com.ukkera.pos.sales.store.LocalOrderSelectionV1
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.sales.store.LocalSalesChannel
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** NON-INDEPENDENT supporting check over the real local endpoint and native authorization writer. */
internal class StagedCollectionRecoveryNativeSupportingTest {
    @Test
    fun absentStagedCommandStillRequiresOriginalRecoveryPermission(): Unit = runBlocking {
        val fixture = FinancialResolverNativeFixture(denyOwnerResultRecovery = true)
        try {
            fixture.install()
            val id = OperationId(DomainId.random().value)
            val request = LocalCollectionStockCodecV2.command(id, LocalCollectionStockRequestV2.CreateOrder(
                DomainId.random(),
                LocalOrderSelectionV1(LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                    listOf(LocalOrderLineV1(DomainId.random(), DomainId.random(), DomainId.random(),
                        Quantity(DomainId.random(), 1, 0))), null),
            ))
            val digest = semanticDigest(fixture.scope, fixture.actor, request.command, request.payload)
            val identity = OperationIdentity(fixture.scope.branchId, id, fixture.actor, 1, digest.value)

            val lookup = assertIs<LookupReply.Deferred>(fixture.lookupAs(fixture.credentials, identity))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, lookup.reason)
            val staged = assertIs<MutationReply.Deferred>(fixture.submitStagedCollection(request, identity))
            assertEquals(id, staged.operationId)
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, staged.reason)
            assertIs<MutationReply.IdentityConflict>(fixture.submitStagedCollection(
                request, identity.copy(semanticSha256 = "0".repeat(64))))
        } finally {
            fixture.close()
        }
    }
}
