package com.ukkera.pos.database

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.*

/** Self-authored, NOT independent. DHC v1.0.1: actual head-signed SKU, normalized
 * zero-priced goods, current authority, protected native Room and same-OS existing-only cold
 * reopen. Linux SOFTWARE keys; not physical payment, TCP, native device or full #218. */
class DepositNativeHistorySupportingTest {
    private lateinit var current: DepositNativeFixture
    private val scope get() = current.scope
    private val actor get() = current.actor
    private var serial = 10_000
    private fun next() = testId(serial++)
    private fun op() = OperationId(next().value)
    private fun egp(value: Long) = Money(Currency.EGP, value)
    private fun evidence() = LocalCashEvidenceV1(next(), TEST_TIME)
    private val each = testId(201)
    private val sku = testId(202)
    private val warehouse = testId(203)
    private val drawer = testId(204)
    private val session = testId(205)
    private val order = testId(206)
    private val portion = testId(207)
    private val sale = testId(208)
    private var signatureAvailable = true
    private val signatures = CompanyPublicationSignatureVerifier { company, key, bytes, hex ->
        signatureAvailable && current.publications.trust.verify(company, key, bytes, hex)
    }

    private fun publication(deposit: Long? = 100, version: Long = 1) = LocalPublishedSkuV1(
        company = CompanyScope(scope.organizationId, scope.companyId), publicationId = next(),
        skuId = sku, productId = testId(210), catalogRevision = Revision(version), skuRevision = Revision(version),
        names = LocalNamesV1("Synthetic container", "عبوة اختبار"), code = "CONTAINER-TEST", barcodes = emptyList(),
        baseUnitId = each, quantityScale = 0, tracking = LocalTrackingV1.QUANTITY, fulfillment = LocalFulfillmentV1.RETAIL,
        requiresExpiry = false, canPurchase = true, canSell = true, active = true, conversions = emptyList(),
        prices = listOf(LocalPriceV1(testId(211), Revision(version), null, 0, Quantity(each, 1, 0),
            effectiveFrom = TEST_TIME, unitPrice = UnitPrice.parse(Currency.EGP, "0"), inclusion = TaxInclusion.EXCLUSIVE,
            tax = TaxSnapshot(testId(212), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")))),
        unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
        containerDeposit = deposit?.let { LocalContainerDepositV1(egp(it), testId(213), testId(214)) })

    private suspend fun signed(value: LocalPublishedSkuV1): LocalSignedSkuV1 {
        val publications = current.publications
        val proposal = CompanyBusinessPublicationProposal(value.company,
            CompanyBusinessPublicationKind.CATALOG_SKU_V1, value.publicationId, value.skuId,
            LocalConfigurationCodec.canonicalPublication(value))
        val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.prepare(proposal)).value
        val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.review(action.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()))
            .value.readNativeCompanySku()
    }
    private suspend fun DepositNativeFixture.apply(request: MutationRequest): MutationReply.Recorded {
        val reply = execute(request)
        return assertIs<MutationReply.Recorded>(reply, "${request.command}: ${(reply as? MutationReply.Deferred)?.reason}")
            .also { assertTrue(it.committed, "${request.command}: ${it.code} ${it.result.copyBytes().decodeToString()}") }
    }
    private suspend fun DepositNativeFixture.configure(request: LocalConfigurationRequestV1) =
        apply(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request)))
    private suspend fun DepositNativeFixture.cash(request: LocalCashRequestV1) =
        apply(MutationRequest(op(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(request)))
    private suspend fun DepositNativeFixture.collection(request: LocalCollectionStockRequestV2) =
        apply(LocalCollectionStockCodecV2.command(op(), request))

    private fun selection() = LocalOrderSelectionV1(LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER,
        Currency.EGP, Revision(0), listOf(LocalOrderLineV1(testId(215), portion, sku, Quantity(each, 2, 0))))

    private suspend fun prepare(kernel: DepositNativeFixture, deposit: Long? = 100): Pair<DepositNativeFixture, LocalPublishedSkuV1> {
        current = kernel
        kernel.install(signatures)
        val store = kernel
        store.apply(LocalStockRelationalCommandsV2.initializeFresh(op(), next(), "synthetic.opening"))
        val published = publication(deposit)
        store.configure(LocalConfigurationRequestV1.InstallCompanySku(signed(published)))
        store.configure(LocalConfigurationRequestV1.ConfigureWarehouse(null,
            LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic warehouse", "مخزن اختبار"), true)))
        val basis = next(); val allocation = next()
        store.configure(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis,
            LocalBasisKindV1.OPENING, null, TEST_TIME, null, listOf(LocalApprovedStockLineV1(allocation, sku, warehouse,
                Quantity(each, 2, 0), egp(200), false)))))
        store.configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(next(),
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, warehouse, true)))
        store.apply(LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(next(), basis, Revision(0),
            listOf(LocalStockItemVersion(sku, null)), listOf(LocalGoodsReceiptLine(next(), allocation, next(), sku, warehouse,
                Quantity(each, 2, 0), null, null, null, LocalReceiptDisposition.RELEASED, egp(200))), "synthetic.opening")))
        store.cash(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic drawer", Currency.EGP))
        store.cash(LocalCashRequestV1.ConfigureCustodian(actor))
        store.cash(LocalCashRequestV1.Open(session, drawer, Revision(0), Revision(0),
            BusinessDate(LocalDate(2026, 10, 23)), next(), egp(1_000), evidence()))
        store.collection(LocalCollectionStockRequestV2.CreateOrder(order, selection()))
        val collection = next(); val reservation = next()
        store.collection(LocalCollectionStockRequestV2.Begin(order, Revision(0), session, Revision(0), collection, reservation))
        store.collection(LocalCollectionStockRequestV2.Finalize(order, Revision(1), collection, Revision(0), Revision(1), sale, next()))
        return store to published
    }

    @Test fun dhc01CollectAndRefundKeepExactOriginalsAndMoneyThroughColdReopen(): Unit = runBlocking {
        exercise()
    }

    @Test fun dhc02ExactFirstRefusalsKeepCashAndColdOriginals(): Unit = runBlocking {
        exercise(includeRefusals = true)
    }

    @Test fun dhc03NewCatalogTermsCannotReplaceTheSoldPublication(): Unit = runBlocking {
        exercise(successor = true)
    }

    @Test fun dhc04DamagedAmountsReturnedClaimsAndOriginalPublicationCannotGainColdAdmission(): Unit = runBlocking {
        for (fault in listOf("amount", "returned", "claim", "publication")) exercise(damage = fault)
    }

    private suspend fun exercise(includeRefusals: Boolean = false, successor: Boolean = false, damage: String? = null) {
        val kernel = DepositNativeFixture(retainEvidence = true)
        try {
            val (_, published) = prepare(kernel)
            // Control: the genuine sale/catalog/cash history must already admit without deposits.
            kernel.reopen()
            if (successor) kernel.configure(LocalConfigurationRequestV1.InstallCompanySku(signed(publication(999, 2))))
            val originals = mutableListOf<Pair<MutationRequest, MutationReply.Recorded>>()
            suspend fun submit(body: LocalDepositRequestV1): MutationReply.Recorded {
                val request = MutationRequest(op(), LocalDepositCodec.COMMAND, LocalDepositCodec.encode(body))
                val received = kernel.execute(request)
                val reply = assertIs<MutationReply.Recorded>(received,
                    "Deposit ${body::class.simpleName}: ${(received as? MutationReply.Deferred)?.reason}")
                originals += request to reply
                return reply
            }
            suspend fun record(body: LocalDepositRequestV1): LocalDepositResultV1.Recorded {
                val reply = submit(body)
                assertTrue(reply.committed, reply.code)
                return assertIs<LocalDepositResultV1.Recorded>(LocalDepositCodec.result(reply.result))
            }
            suspend fun refused(body: LocalDepositRequestV1, reason: LocalDepositRefusalV1) {
                val before = kernel.balance()
                val reply = submit(body)
                assertFalse(reply.committed)
                assertEquals("sales.deposit.refused", reply.code)
                assertEquals(reason, assertIs<LocalDepositResultV1.Refused>(LocalDepositCodec.result(reply.result)).reason)
                val after = kernel.balance()
                assertEquals(before.expectedCash, after.expectedCash)
                assertEquals(before.revision, after.revision)
                assertEquals(before.payIns, after.payIns)
                assertEquals(before.payOuts, after.payOuts)
            }
            suspend fun deniedWithoutOriginal(body: LocalDepositRequestV1) {
                val count = kernel.count("operation_result")
                val before = kernel.balance()
                val reply = assertIs<MutationReply.Deferred>(kernel.execute(MutationRequest(op(), LocalDepositCodec.COMMAND,
                    LocalDepositCodec.encode(body))))
                assertEquals(DeferredReason.AUTHORIZATION_DENIED, reply.reason)
                assertEquals(count, kernel.count("operation_result"))
                val after = kernel.balance()
                assertEquals(before.expectedCash, after.expectedCash)
                assertEquals(before.revision, after.revision)
                assertEquals(before.payIns, after.payIns)
                assertEquals(before.payOuts, after.payOuts)
            }
            val id = next()
            if (includeRefusals) {
                deniedWithoutOriginal(LocalDepositRequestV1.Collect(next(), next(), portion, session, Revision(0), 2, evidence()))
                deniedWithoutOriginal(LocalDepositRequestV1.Refund(next(), Revision(0), session, Revision(0), next(), 1, evidence()))
                refused(LocalDepositRequestV1.Collect(next(), sale, portion, session, Revision(0), 3, evidence()), LocalDepositRefusalV1.CONTAINERS_EXCEEDED)
                refused(LocalDepositRequestV1.Collect(next(), sale, portion, session, Revision(1), 2, evidence()), LocalDepositRefusalV1.STALE)
            }
            val collected = record(LocalDepositRequestV1.Collect(id, sale, portion, session, Revision(0), 2, evidence())).deposit
            assertEquals(published.publicationId, collected.publicationId)
            assertEquals(egp(100), collected.amountPerContainer)
            assertEquals(2L, collected.containers)
            assertEquals(0L, collected.returned)
            assertEquals(egp(1200), kernel.balance().expectedCash)
            if (includeRefusals) {
                refused(LocalDepositRequestV1.Collect(next(), sale, portion, session, Revision(1), 2, evidence()), LocalDepositRefusalV1.DUPLICATE)
                refused(LocalDepositRequestV1.Refund(id, Revision(1), session, Revision(1), next(), 1, evidence()), LocalDepositRefusalV1.STALE)
                refused(LocalDepositRequestV1.Refund(id, Revision(0), session, Revision(1), next(), 3, evidence()), LocalDepositRefusalV1.CONTAINERS_EXCEEDED)
            }
            val refundId = next()
            val partial = record(LocalDepositRequestV1.Refund(id, Revision(0), session, Revision(1), refundId, 1, evidence())).deposit
            assertEquals(1L, partial.returned)
            assertEquals(egp(1100), kernel.balance().expectedCash)
            if (includeRefusals) refused(LocalDepositRequestV1.Refund(id, Revision(1), session, Revision(2), refundId, 1, evidence()), LocalDepositRefusalV1.DUPLICATE)
            val complete = record(LocalDepositRequestV1.Refund(id, Revision(1), session, Revision(2), next(), 1, evidence())).deposit
            assertEquals(2L, complete.returned)
            assertEquals(2, complete.refunds.size)
            assertEquals(egp(1000), kernel.balance().expectedCash)
            assertEquals(egp(200), kernel.balance().payIns)
            assertEquals(egp(200), kernel.balance().payOuts)
            if (includeRefusals) refused(LocalDepositRequestV1.Refund(id, Revision(2), session, Revision(3), next(), 1, evidence()), LocalDepositRefusalV1.CONTAINERS_EXCEEDED)
            val count = kernel.count("operation_result")
            if (damage != null) {
                kernel.close()
                damageClosedSql(kernel.evidenceRoot, id, published.publicationId, damage)
                kernel.assertDamagedHistoryCannotAdmit()
                println("DHC damage refused operational admission: $damage")
                return
            }
            kernel.reopen()
            for ((request, expected) in originals) {
                val identity = com.ukkera.pos.recovery.OperationIdentity(scope.branchId, request.operationId, actor,
                    request.command.version, semanticDigest(scope, actor, request.command, request.payload).value)
                sameOriginal(expected, assertIs<LookupReply.Found>(kernel.lookup(identity)).result)
                sameOriginal(expected, assertIs<MutationReply.Recorded>(kernel.execute(request)))
            }
            assertEquals(count, kernel.count("operation_result"))
            assertEquals(complete, assertIs<LocalDepositPageV1.Deposit>(LocalDepositCodec.page(assertIs<ReadReply.Data>(
                kernel.read(LocalDepositCodec.request(LocalDepositQueryV1.Deposit(id)))).payload)).deposit)
            assertEquals(egp(1000), kernel.balance().expectedCash)
        } finally { kernel.close() }
    }

    /** External SQL corruption only after actual native close; original native bytes
     * remain intact and all exact SQL guards are restored before existing-only reopen. */
    private fun damageClosedSql(root: Path, deposit: DomainId, publication: DomainId, fault: String) {
        val db = Files.walk(root).use { files -> files.filter { it.fileName.toString() == "master.db" }.toList() }.single().toRealPath()
        assertTrue(db.startsWith(root.toRealPath()))
        val native = db.parent.parent
        val protected = listOf("native-history.v2", "native-history-origin.v2", "native-state.v2", "native-intent.v2")
            .associateWith { sha256(Files.readAllBytes(native.resolve(it))) }
        BundledSQLiteDriver().open(db.toString(), SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("BEGIN IMMEDIATE").use { it.step() }
            try {
                val table = if (fault == "claim") "unique_claim" else "aggregate_state"
                fun guards() = raw.prepare("SELECT name,sql FROM sqlite_master WHERE type='trigger' AND tbl_name=? ORDER BY name").use {
                    it.bindText(1, table); buildList { while (it.step()) add(it.getText(0) to it.getText(1)) }
                }
                val before = guards(); assertTrue(before.isNotEmpty())
                for ((name, _) in before) raw.prepare("DROP TRIGGER `" + name.replace("`", "``") + "`").use { it.step() }
                when (fault) {
                    "amount", "returned" -> {
                        val payload = raw.prepare("SELECT payload FROM aggregate_state WHERE scope=? AND kind=? AND id=?").use {
                            it.bindText(1, scope.storageKey()); it.bindText(2, LocalDepositCodec.KIND); it.bindText(3, deposit.value)
                            assertTrue(it.step())
                            val decoded = com.ukkera.pos.security.StorageBlobCodecV1.decode(it.getBlob(0), 65_536)
                            Json.parseToJsonElement(decoded.decodeToString()).jsonObject
                        }
                        val view = payload.getValue("view").jsonObject
                        val changed = if (fault == "amount") {
                            val amount = view.getValue("amountPerContainer").jsonObject
                            assertEquals("100", amount.getValue("minor").jsonPrimitive.content)
                            JsonObject(view + ("amountPerContainer" to JsonObject(amount + ("minor" to JsonPrimitive("101")))))
                        } else {
                            assertEquals("2", view.getValue("returned").jsonPrimitive.content)
                            JsonObject(view + ("returned" to JsonPrimitive("1")))
                        }
                        val bytes = JsonObject(payload + ("view" to changed)).toString().encodeToByteArray()
                        raw.prepare("UPDATE aggregate_state SET payload=?,payloadHash=? WHERE scope=? AND kind=? AND id=?").use {
                            it.bindBlob(1, bytes); it.bindText(2, sha256(bytes).value); it.bindText(3, scope.storageKey())
                            it.bindText(4, LocalDepositCodec.KIND); it.bindText(5, deposit.value); it.step()
                        }
                    }
                    "claim" -> {
                        val key = LocalSalesStoreProfile.unique("deposit", deposit)
                        raw.prepare("UPDATE unique_claim SET ownerId=? WHERE scope=? AND namespace=? AND `key`=? AND ownerId=?").use {
                            it.bindText(1, session.value); it.bindText(2, scope.storageKey()); it.bindText(3, key.namespace)
                            it.bindText(4, key.key); it.bindText(5, sale.value); it.step()
                        }
                    }
                    "publication" -> raw.prepare("DELETE FROM aggregate_state WHERE scope=? AND kind=? AND id=?").use {
                        it.bindText(1, scope.storageKey()); it.bindText(2, LocalConfigurationProfile.PUBLICATION)
                        it.bindText(3, publication.value); it.step()
                    }
                    else -> error("Unknown frozen damage case")
                }
                raw.prepare("SELECT changes()").use { assertTrue(it.step()); assertEquals(1L, it.getLong(0)); assertFalse(it.step()) }
                for ((_, ddl) in before) raw.prepare(ddl).use { it.step() }
                assertEquals(before, guards())
                raw.prepare("COMMIT").use { it.step() }
            } catch (failure: Throwable) {
                raw.prepare("ROLLBACK").use { it.step() }; throw failure
            }
        }
        assertEquals(protected, protected.keys.associateWith { sha256(Files.readAllBytes(native.resolve(it))) })
    }

    @Test fun dhc02SignedAbsenceIsRefusedWithoutInventingDepositLiability(): Unit = runBlocking {
        val kernel = DepositNativeFixture(retainEvidence = true)
        try {
            prepare(kernel, deposit = null)
            kernel.reopen()
            val request = MutationRequest(op(), LocalDepositCodec.COMMAND,
                LocalDepositCodec.encode(LocalDepositRequestV1.Collect(next(), sale, portion, session, Revision(0), 2, evidence())))
            val reply = assertIs<MutationReply.Recorded>(kernel.execute(request))
            assertFalse(reply.committed)
            assertEquals(LocalDepositResultV1.Refused(LocalDepositRefusalV1.NO_DEPOSIT_TERMS), LocalDepositCodec.result(reply.result))
            assertEquals(egp(1000), kernel.balance().expectedCash)
            assertEquals(egp(0), kernel.balance().payIns)
            val count = kernel.count("operation_result")
            kernel.reopen()
            val identity = com.ukkera.pos.recovery.OperationIdentity(scope.branchId, request.operationId, actor, 1,
                semanticDigest(scope, actor, request.command, request.payload).value)
            sameOriginal(reply, assertIs<LookupReply.Found>(kernel.lookup(identity)).result)
            sameOriginal(reply, assertIs<MutationReply.Recorded>(kernel.execute(request)))
            assertEquals(count, kernel.count("operation_result"))
            assertEquals(egp(1000), kernel.balance().expectedCash)
        } finally { kernel.close() }
    }

    private suspend fun DepositNativeFixture.balance() = assertIs<LocalCashReadResultV1.Session>(
        LocalCashReadCodec.decode(assertIs<ReadReply.Data>(read(LocalCashReadCodec.request(LocalCashQueryV1.Session(session)))).payload)).session

    private fun sameOriginal(expected: MutationReply.Recorded, actual: MutationReply.Recorded) {
        assertEquals(expected.operationId, actual.operationId)
        assertEquals(expected.originalActorId, actual.originalActorId)
        assertEquals(expected.committed, actual.committed)
        assertEquals(expected.code, actual.code)
        assertEquals(expected.result, actual.result)
        assertEquals(expected.authorityEpoch, actual.authorityEpoch)
        assertEquals(expected.sequence, actual.sequence)
        assertEquals(expected.recordedAt, actual.recordedAt)
        assertTrue(actual.replayed)
    }
}
