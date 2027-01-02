package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.LocalBasisKindV1
import com.ukkera.pos.catalog.store.LocalBulkOpeningBatchStatusV1
import com.ukkera.pos.catalog.store.LocalTrackingV1
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.store.LocalReceiptDisposition
import com.ukkera.pos.inventory.store.LocalStockCommandCodec
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockResult
import com.ukkera.pos.inventory.store.LocalStockResultKind
import com.ukkera.pos.inventory.store.LocalStockStoreProfile
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.sales.store.LocalFoodPaymentPendingReason
import com.ukkera.pos.sales.store.LocalFoodRefundPendingReason
import com.ukkera.pos.sales.store.LocalSalesResultCodec
import com.ukkera.pos.sales.store.LocalSalesResultV1
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.sales.store.LocalSalesUnavailable
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.*
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Wave 19B verification for gateway localization, human-readable bilingual dates/timestamps,
 * structured [LocalOperationResult.Recorded.rejectionCode], and multi-currency field labels.
 */
class Wave19GatewayLocalizationAndDatesTest {
    private val rawEnumPattern = Regex("""\b[A-Z]{2,}_[A-Z0-9_]+\b""")

    private fun assertCleanBilingual(label: String, text: LocalText) {
        assertTrue(text.english.isNotBlank(), "$label english must not be blank")
        assertTrue(text.arabic.isNotBlank(), "$label arabic must not be blank")
        assertNotEquals(text.english, text.arabic, "$label english and arabic must be localized separately")
        assertFalse(
            rawEnumPattern.containsMatchIn(text.english),
            "$label english leaked raw UPPER_SNAKE_CASE enum: ${text.english}",
        )
        assertFalse(
            rawEnumPattern.containsMatchIn(text.arabic),
            "$label arabic leaked raw UPPER_SNAKE_CASE enum: ${text.arabic}",
        )
    }

    @Test
    fun everyLocalStockFailureMapsToCleanBilingualTextWithoutRawEnumNames() {
        for (failure in LocalStockFailure.entries) {
            val mapped = stockFailureText(failure)
            assertCleanBilingual("LocalStockFailure.${failure.name}", mapped)
            assertFalse(
                mapped.english.contains(failure.name, ignoreCase = true),
                "LocalStockFailure.${failure.name} leaked into english: ${mapped.english}",
            )
            assertFalse(
                mapped.arabic.contains(failure.name, ignoreCase = true),
                "LocalStockFailure.${failure.name} leaked into arabic: ${mapped.arabic}",
            )
        }
        val invalidLot = stockFailureText(LocalStockFailure.INVALID_LOT)
        assertTrue(invalidLot.english.contains("Batch / lot", ignoreCase = true))
        assertTrue(invalidLot.arabic.contains("التشغيلة"))

        val stockMissing = stockFailureText(LocalStockFailure.STOCK_MISSING)
        assertTrue(stockMissing.english.contains("stock", ignoreCase = true))
        assertTrue(stockMissing.arabic.contains("مخزون"))

        val insufficient = stockFailureText(LocalStockFailure.INSUFFICIENT_STOCK)
        assertTrue(insufficient.english.contains("Not enough stock", ignoreCase = true))
        assertTrue(insufficient.arabic.contains("لا يتوفر مخزون كافٍ"))
    }

    @Test
    fun everySalesRuleAndUnavailableMapsToCleanBilingualTextWithoutRawEnumNames() {
        for (rule in SalesRule.entries) {
            val mapped = salesRuleText(rule)
            assertCleanBilingual("SalesRule.${rule.name}", mapped)
            assertFalse(
                mapped.english.contains(rule.name, ignoreCase = true),
                "SalesRule.${rule.name} leaked into english: ${mapped.english}",
            )
            assertFalse(
                mapped.arabic.contains(rule.name, ignoreCase = true),
                "SalesRule.${rule.name} leaked into arabic: ${mapped.arabic}",
            )
        }

        for (reason in LocalSalesUnavailable.entries) {
            val mapped = salesUnavailableText(reason)
            assertCleanBilingual("LocalSalesUnavailable.${reason.name}", mapped)
            assertFalse(
                mapped.english.contains(reason.name, ignoreCase = true),
                "LocalSalesUnavailable.${reason.name} leaked into english: ${mapped.english}",
            )
            assertFalse(
                mapped.arabic.contains(reason.name, ignoreCase = true),
                "LocalSalesUnavailable.${reason.name} leaked into arabic: ${mapped.arabic}",
            )
        }
    }

    @Test
    fun everyAuxiliaryDomainEnumAndCommonBackendCodeMapsCleanly() {
        LocalTrackingV1.entries.forEach { assertCleanBilingual("LocalTrackingV1.$it", trackingLabel(it)) }
        LocalBasisKindV1.entries.forEach { assertCleanBilingual("LocalBasisKindV1.$it", basisKindLabel(it)) }
        LocalBulkOpeningBatchStatusV1.entries.forEach { assertCleanBilingual("LocalBulkOpeningBatchStatusV1.$it", bulkOpeningStatusLabel(it)) }
        LocalFoodPaymentPendingReason.entries.forEach { assertCleanBilingual("LocalFoodPaymentPendingReason.$it", foodPaymentPendingReasonText(it)) }
        LocalFoodRefundPendingReason.entries.forEach { assertCleanBilingual("LocalFoodRefundPendingReason.$it", foodRefundPendingReasonText(it)) }
        LocalServiceProblem.entries.forEach { assertCleanBilingual("LocalServiceProblem.$it", serviceProblemText(it)) }
        LocalReceiptDisposition.entries.forEach { assertCleanBilingual("LocalReceiptDisposition.$it", receiptDispositionLabel(it)) }

        for (code in listOf(
            "warehouse.controlled_retirement_required",
            "purchasing.stale_revision",
            "catalog.branch_price_changed",
            "food.recorded",
            "stock.recorded",
        )) {
            val mapped = localizedBackendCodeText(code)
            assertCleanBilingual("backendCode($code)", mapped)
            assertFalse(mapped.english.contains(code), "Raw backend code leaked into EN: ${mapped.english}")
            assertFalse(mapped.arabic.contains(code), "Raw backend code leaked into AR: ${mapped.arabic}")
        }

        assertEquals(LocalText("Yes", "نعم"), yesNoText(true))
        assertEquals(LocalText("No", "لا"), yesNoText(false))
        assertEquals(LocalText("Not set", "غير محدد"), absentText())
    }

    @Test
    fun formatInstantAndBusinessDateEmitCleanLocalizedTextWithoutIsoOrUtc() {
        val instant = UtcInstant.parseCanonical("2026-04-15T14:30:00Z")
        val formattedInstant = formatInstantText(instant)
        assertEquals("15 Apr 2026, 2:30 PM", formattedInstant.english)
        assertEquals("١٥ أبريل ٢٠٢٦، ٠٢:٣٠ م", formattedInstant.arabic)

        for (raw in listOf(
            "2026-01-01T00:05:00Z",
            "2026-04-15T14:30:00Z",
            "2026-12-31T23:59:59Z",
        )) {
            val ts = formatInstantText(UtcInstant.parseCanonical(raw))
            assertFalse(ts.english.contains("T"), "EN instant must not contain ISO 'T': ${ts.english}")
            assertFalse(ts.english.contains("Z"), "EN instant must not contain ISO 'Z': ${ts.english}")
            assertFalse(ts.english.contains("UTC"), "EN instant must not contain 'UTC': ${ts.english}")
            assertFalse(ts.arabic.contains("T"), "AR instant must not contain ISO 'T': ${ts.arabic}")
            assertFalse(ts.arabic.contains("Z"), "AR instant must not contain ISO 'Z': ${ts.arabic}")
            assertFalse(ts.arabic.contains("UTC"), "AR instant must not contain 'UTC': ${ts.arabic}")
        }

        val businessDate = BusinessDate(LocalDate(2026, 4, 15))
        val formattedDate = formatBusinessDateText(businessDate)
        assertEquals("15 Apr 2026", formattedDate.english)
        assertEquals("١٥ أبريل ٢٠٢٦", formattedDate.arabic)

        val readReply = ReadReply.Data(
            payload = StoredBytes(byteArrayOf()),
            branchRevision = Revision(42),
            observedAt = instant,
        )
        val cut = readCut(readReply)
        assertFalse(cut.english.contains("UTC"), "readCut EN must not contain UTC: ${cut.english}")
        assertFalse(cut.english.contains("T"), "readCut EN must not contain ISO T: ${cut.english}")
        assertFalse(cut.arabic.contains("UTC"), "readCut AR must not contain UTC: ${cut.arabic}")
        assertTrue(cut.english.contains("15 Apr 2026, 2:30 PM"))
        assertTrue(cut.arabic.contains("١٥ أبريل ٢٠٢٦، ٠٢:٣٠ م"))
    }

    @Test
    fun renderRecordedPopulatesStructuredRejectionCodeAndCleanLocalizedMessage() {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val owner = LocalClientIdentity(scope, DomainId.random(), DomainId.random())
        val now = UtcInstant.parseCanonical("2026-04-15T14:30:00Z")
        val dummyDigest = PayloadDigest("0".repeat(64))

        fun stagedEntry(op: OperationId, action: LocalAction, command: CommandKey, en: String, ar: String): StoredClientIntentV1 =
            StoredClientIntentV1(
                owner = owner,
                operationId = op,
                action = action.name,
                formVersion = 1,
                inputDigest = dummyDigest,
                commandName = command.name,
                commandVersion = command.version,
                payloadHex = "7b7d",
                semanticSha256 = dummyDigest,
                label = JournalTextV1(en, ar),
                summary = listOf(JournalValueV1(JournalTextV1("Ref", "مرجع"), JournalTextV1("1", "1"))),
            )

        // 1. SalesRule rejection (DUPLICATE_SOURCE_ALLOCATION)
        val salesOp = OperationId.random()
        val salesEntry = stagedEntry(salesOp, LocalAction.ORDER_CREATE, LocalSalesStoreProfile.ORDER_COMMAND, "Create order", "إنشاء طلب")
        val salesReply = MutationReply.Recorded(
            operationId = salesOp,
            originalActorId = owner.actorId,
            committed = false,
            code = "sales.rejected",
            result = LocalSalesResultCodec.encode(LocalSalesResultV1.Rejected(SalesRule.DUPLICATE_SOURCE_ALLOCATION)),
            authorityEpoch = Revision(1),
            sequence = JournalSequence(1),
            recordedAt = now,
            replayed = false,
        )
        val renderedSales = renderRecorded(salesEntry, salesReply)
        assertEquals(LocalRecordedDecision.REJECTED, renderedSales.decision)
        assertEquals(SalesRule.DUPLICATE_SOURCE_ALLOCATION.name, renderedSales.rejectionCode)
        assertCleanBilingual("renderRecorded(SalesRule.DUPLICATE_SOURCE_ALLOCATION)", renderedSales.message)
        assertFalse(renderedSales.message.english.contains("DUPLICATE_SOURCE_ALLOCATION"))

        // 2. LocalSalesUnavailable refusal (STOCK_REQUIRED)
        val unavailOp = OperationId.random()
        val unavailEntry = stagedEntry(unavailOp, LocalAction.SALE_FINALIZE, LocalSalesStoreProfile.COLLECTION_COMMAND, "Finalize sale", "تثبيت البيع")
        val unavailReply = MutationReply.Recorded(
            operationId = unavailOp,
            originalActorId = owner.actorId,
            committed = false,
            code = "sales.unavailable",
            result = LocalSalesResultCodec.encode(LocalSalesResultV1.Unavailable(LocalSalesUnavailable.STOCK_REQUIRED)),
            authorityEpoch = Revision(1),
            sequence = JournalSequence(2),
            recordedAt = now,
            replayed = false,
        )
        val renderedUnavail = renderRecorded(unavailEntry, unavailReply)
        assertEquals(LocalRecordedDecision.REJECTED, renderedUnavail.decision)
        assertEquals(LocalSalesUnavailable.STOCK_REQUIRED.name, renderedUnavail.rejectionCode)
        assertCleanBilingual("renderRecorded(LocalSalesUnavailable.STOCK_REQUIRED)", renderedUnavail.message)
        assertFalse(renderedUnavail.message.english.contains("STOCK_REQUIRED"))

        // 3. LocalStockFailure rejection (INVALID_LOT)
        val stockOp = OperationId.random()
        val stockEntry = stagedEntry(stockOp, LocalAction.RECEIPT_POST, LocalStockStoreProfile.RECEIVE, "Post goods receipt", "ترحيل استلام بضاعة")
        val stockReply = MutationReply.Recorded(
            operationId = stockOp,
            originalActorId = owner.actorId,
            committed = false,
            code = "stock.invalid_lot",
            result = LocalStockCommandCodec.result(
                LocalStockResult(LocalStockResultKind.REJECTED, DomainId.random(), emptyList(), LocalStockFailure.INVALID_LOT),
            ),
            authorityEpoch = Revision(1),
            sequence = JournalSequence(3),
            recordedAt = now,
            replayed = false,
        )
        val renderedStock = renderRecorded(stockEntry, stockReply)
        assertEquals(LocalRecordedDecision.REJECTED, renderedStock.decision)
        assertEquals(LocalStockFailure.INVALID_LOT.name, renderedStock.rejectionCode)
        assertCleanBilingual("renderRecorded(LocalStockFailure.INVALID_LOT)", renderedStock.message)
        assertFalse(renderedStock.message.english.contains("INVALID_LOT", ignoreCase = true))
        assertTrue(renderedStock.message.english.contains("Batch / lot", ignoreCase = true))
        assertTrue(renderedStock.message.arabic.contains("التشغيلة"))
    }

    @Test
    fun fieldLabelsRespectBranchCurrencyAndOmitRawUtcSuffix() {
        val sarAmount = fieldLabel(LocalField.AMOUNT, Currency.SAR)
        assertTrue(sarAmount.english.contains("SAR"))
        assertFalse(sarAmount.english.contains("EGP"))
        assertTrue(sarAmount.arabic.contains("SAR"))
        assertFalse(sarAmount.arabic.contains("جنيه"))

        val egpAmount = fieldLabel(LocalField.AMOUNT, Currency.EGP)
        assertEquals("Amount, EGP", egpAmount.english)

        for (field in listOf(
            LocalField.CUSTOMER_RECEIVED_AT,
            LocalField.EXPIRY_AT,
            LocalField.OCCURRED_AT,
            LocalField.EXPIRY_DATE,
            LocalField.DELIVERY_OCCURRED_AT,
            LocalField.VALID_FROM,
            LocalField.VALID_UNTIL,
        )) {
            val label = fieldLabel(field)
            assertFalse(label.english.contains("UTC"), "${field.name} EN label leaked UTC: ${label.english}")
            assertFalse(label.arabic.contains("UTC"), "${field.name} AR label leaked UTC: ${label.arabic}")
        }
    }
}
