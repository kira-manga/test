package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.MasterReadHandler
import com.ukkera.pos.database.PreparedRead
import com.ukkera.pos.database.ReadContext
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.normalizedPurchaseReference
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

private const val MAX_PAYABLE_DIRECTORY_BYTES = 65_536

/** A null side of a continuation cursor is exhausted. A null cursor starts both sources. */
@Serializable
public data class LocalPayablesCursorV2(
    public val invoiceAfter: DomainId?,
    public val openingAfter: DomainId?,
) {
    init { require(invoiceAfter != null || openingAfter != null) }
}

@Serializable
public data class LocalPayablesQueryV2(
    public val cursor: LocalPayablesCursorV2? = null,
    public val limit: Int = 5,
) {
    init { require(limit in 1..5) }
}

/** Opening debt keeps its own document and result identity. Invoice allocation does not use this type. */
@Serializable
public data class LocalOpeningPayableV2(
    public val id: DomainId,
    public val supplierId: DomainId,
    public val supplierNames: LocalNamesV1,
    public val sourceReference: String,
    public val openingDate: BusinessDate,
    public val amount: Money,
    public val operationId: OperationId,
) {
    init {
        require(amount.currency == Currency.EGP && amount.minor > 0)
        normalizedPurchaseReference(sourceReference)
    }
}

@Serializable
public data class LocalPayablesPageV2(
    public val query: LocalPayablesQueryV2,
    public val invoices: List<LocalPurchasingDocumentViewV1>,
    public val openingObligations: List<LocalOpeningPayableV2>,
    public val next: LocalPayablesCursorV2?,
    public val availability: LocalPurchasingReadAvailabilityV1 = LocalPurchasingReadAvailabilityV1.AVAILABLE,
) {
    init {
        requireSide(invoices.map { it.id }, query.cursor?.invoiceAfter, next?.invoiceAfter)
        requireSide(openingObligations.map { it.id }, query.cursor?.openingAfter, next?.openingAfter)
        require(availability == LocalPurchasingReadAvailabilityV1.AVAILABLE ||
            invoices.isEmpty() && openingObligations.isEmpty() && next == null)
    }

    private fun requireSide(ids: List<DomainId>, after: DomainId?, nextAfter: DomainId?) {
        require(ids.size <= query.limit && ids.zipWithNext().all { (a, b) -> a.value < b.value })
        require(query.cursor == null || after != null || ids.isEmpty())
        require(after == null || ids.all { it.value > after.value })
        require(nextAfter == null || ids.lastOrNull() == nextAfter)
    }
}

public object LocalPayablesDirectoryV2 {
    public val READ: ReadKey = ReadKey("local.purchasing.payables", 2)
    public fun read(query: LocalPayablesQueryV2): ReadRequest =
        ReadRequest(READ, purchasingEncode(query, LocalPayablesQueryV2.serializer()))

    public fun decodePage(payload: StoredBytes): LocalPayablesPageV2 =
        purchasingDecode(payload, LocalPayablesPageV2.serializer())
}

internal class PayablesDirectoryReadV2(
    private val configuration: LocalConfigurationRepository,
    stock: LocalStockRepository,
) : MasterReadHandler {
    override val key: ReadKey = LocalPayablesDirectoryV2.READ
    private val invoiceReader = PurchasingReadHandler(stock)

    override fun normalize(input: StoredBytes): StoredBytes =
        LocalPayablesDirectoryV2.read(purchasingDecode(input, LocalPayablesQueryV2.serializer())).payload

    override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS && normalize(normalized) == normalized

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        requirePurchasingReadContext(view, context, key, normalized)
        val query = purchasingDecode(normalized, LocalPayablesQueryV2.serializer())
        val cursor = query.cursor
        val invoicePage = if (cursor == null || cursor.invoiceAfter != null)
            view.aggregateKeys(LocalPurchasingProfile.PAYABLE, cursor?.invoiceAfter, query.limit) else null
        val openingPage = if (cursor == null || cursor.openingAfter != null)
            view.aggregateKeys(LocalOpeningSupplierObligationProfile.OBLIGATION, cursor?.openingAfter, query.limit) else null
        val selected = invoicePage?.keys.orEmpty() + openingPage?.keys.orEmpty()
        val bindings = selected.map { key ->
            val row = checkNotNull(view.aggregate(key))
            check(row.key == key)
            key.id to row.revision
        }.ifEmpty { listOf(view.scope.branchId to Revision(0)) }

        fun unavailable(availability: LocalPurchasingReadAvailabilityV1): StoredBytes =
            purchasingEncode(LocalPayablesPageV2(query, emptyList(), emptyList(), null, availability), LocalPayablesPageV2.serializer())
        fun capacity(): StoredBytes = unavailable(LocalPurchasingReadAvailabilityV1.HYDRATION_CAPACITY_UNAVAILABLE)

        return boundedPurchasingRead(context, bindings, true, false, ::capacity,
            { unavailable(LocalPurchasingReadAvailabilityV1.UNSUPPORTED_INVOICE_CAPTURE) }) {
            try {
                val purchasing = PurchasingReader(view)
                val invoiceQuery = LocalPurchasingQueryV1(LocalPurchasingSectionV1.PAYABLE, includeCosts = true)
                val invoices = invoicePage?.keys.orEmpty().map { invoiceReader.invoiceView(purchasing, view, it.id, invoiceQuery) }
                val opening = OpeningSupplierObligationReader(configuration, view)
                val obligations = openingPage?.keys.orEmpty().map { key ->
                    val record = checkNotNull(opening.row(key.id)).record
                    val request = record.request
                    val supplier = (record.supplierSource.configuration.body as ConfigurationBody.Supplier).value
                    LocalOpeningPayableV2(request.obligationId, request.supplierId, supplier.names,
                        request.sourceReference, request.openingDate, request.amount, record.operationId)
                }
                val invoiceAfter = invoicePage?.nextAfter
                val openingAfter = openingPage?.nextAfter
                val next = if (invoiceAfter != null || openingAfter != null) LocalPayablesCursorV2(invoiceAfter, openingAfter) else null
                val page = LocalPayablesPageV2(query, invoices, obligations, next)
                val bytes = purchasingJson.encodeToString(LocalPayablesPageV2.serializer(), page)
                    .encodeToByteArray(throwOnInvalidSequence = true)
                if (bytes.size > MAX_PAYABLE_DIRECTORY_BYTES) capacity() else StoredBytes(bytes)
            } catch (_: OpeningSupplierObligationHydrationCapacityUnavailable) {
                capacity()
            }
        }
    }
}
