package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.LocalCapturedSupplierInvoiceMatchSourceQueryV2
import com.ukkera.pos.catalog.store.LocalMatchCapturedSupplierInvoiceV2
import com.ukkera.pos.catalog.store.LocalPurchasingCodec
import com.ukkera.pos.catalog.store.LocalPurchasingCommands
import com.ukkera.pos.catalog.store.LocalPurchasingProfile
import com.ukkera.pos.catalog.store.LocalPurchasingReadAvailabilityV1
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test

/** Self-authored operational control with a legitimately absent invoice.
 * The held-history FPH-010 case requires an intact C22 and remains separate. */
class CapturedMatchSourceDeferralNativeSupportingTest {
    @Test
    fun unavailableSourceDoesNotRetainAResultAcrossReopen(): Unit = runBlocking {
        val fixture = LanBusinessNativeFixture()
        fun id(n: Int) = DomainId("74000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
        val originalId = OperationId(id(1).value)
        val rev = Revision(1)
        val selected = LocalCapturedSupplierInvoiceMatchSourceQueryV2(
            id(2), id(3), rev, id(4), rev, id(5), rev, id(6), id(7), id(8), rev, Quantity(id(9), 22, 0),
        )
        val command = LocalPurchasingCommands.matchCapturedInvoice(originalId, LocalMatchCapturedSupplierInvoiceV2(
            id(10), selected.invoiceId, selected.invoiceLineId, rev, selected.originalDocumentId, rev,
            selected.orderId, rev, selected.allocationId, selected.receiptId, selected.receiptLineId, rev,
            null, rev, rev, null, null, selected.quantity, "synthetic.missing-invoice",
        ))
        val query = ReadRequest(LocalPurchasingProfile.READ_CAPTURED_MATCH_SOURCE,
            LocalPurchasingCodec.capturedMatchSource(selected))
        val untouched = mapOf("operation_result" to 0L, "journal_envelope" to 0L, "audit_event" to 0L, "outbox_intent" to 0L)
        suspend fun verify(stage: String) {
            val quoted = fixture.read(query) as ReadReply.Data
            val value = LocalPurchasingCodec.capturedMatchSourceResult(quoted.payload)
            check(value.query == selected && value.code == "purchasing.captured_match_source_unavailable")
            check(value.availability == LocalPurchasingReadAvailabilityV1.SOURCE_UNAVAILABLE)
            check(listOf(value.sourcePresent, value.sourceAndTermsCompatible, value.invoiceRevision,
                value.originalRevision, value.orderRevision, value.receiptRevision, value.progressRevision,
                value.orderMatchRevision, value.orderBillingRevision, value.receiptBillingRevision, value.payableRevision,
                value.sourceId, value.invoiceRemaining, value.orderRemaining, value.acceptedReceiptRemaining,
                value.originalInvoiceClaim, value.incrementNet, value.incrementTax, value.recognizedPayable).all { it == null })
            repeat(2) {
                val result = fixture.execute(command)
                check(result is MutationReply.Deferred && result.reason == DeferredReason.CURRENT_SOURCE_UNAVAILABLE) { "$stage: $result" }
                check(fixture.operationCounts(originalId) == untouched)
            }
            println("POS_279_BOUNDED_SOURCE_DEFERRAL $stage quotes=1 same_id_deferrals=2 terminal_rows=0")
        }
        try {
            fixture.install(additionalReadActions = setOf(SecurityAction.PURCHASING_READ, SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE))
            verify("initial")
            fixture.reopen()
            verify("reopen")
            val second = fixture.credentials(fixture.secondSession())
            check(fixture.endpoint.logout(second) == LocalSignOutResult.Revoked)
            val revoked = fixture.endpoint.execute(second, command)
            check(revoked is MutationReply.Deferred && revoked.reason == DeferredReason.AUTHORIZATION_DENIED) { "$revoked" }
            check(fixture.endpoint.read(second, query) is ReadReply.Unavailable)
            check(fixture.operationCounts(originalId) == untouched)
            println("POS_279_BOUNDED_SOURCE_REVOKED denied=1 redacted_read=1 terminal_rows=0")
        } finally {
            withContext(NonCancellable) { fixture.close() }
        }
        println("POS_279_BOUNDED_SOURCE_NATIVE_CLOSE")
    }
}
