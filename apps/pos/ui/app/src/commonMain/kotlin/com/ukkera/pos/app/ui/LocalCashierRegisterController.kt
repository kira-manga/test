package com.ukkera.pos.app.ui

import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalReceiptLineItem
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.peripherals.LocalSaleReceiptSummary
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource

internal const val MAX_PARKED_REGISTER_TICKETS: Int = 16

internal enum class RegisterDiscountMode { NONE, FIXED, PERCENT }

internal data class RegisterPackConversionOption(
    val conversionId: DomainId,
    val conversionRevision: Revision,
    val rateDisplay: String,
)

internal data class RegisterCartItem(
    val skuRef: LocalRecordReference,
    val title: LocalText,
    val code: String?,
    val quantity: String,
    val quantityScale: Int,
    val unitPrice: LocalText? = null,
    val serialTracked: Boolean = false,
    val serialId: String = "",
    val availableConversions: List<RegisterPackConversionOption> = emptyList(),
    val selectedConversionId: DomainId? = null,
    val lineKey: DomainId = DomainId.random(),
)

internal fun buildCartSignature(cart: List<RegisterCartItem>): List<Pair<DomainId, String>> =
    cart.mapNotNull { item ->
        val qtyCanonical = parseCanonicalPositiveDecimal(item.quantity) ?: return@mapNotNull null
        val trimmedSerial = item.serialId.trim()
        val sigValue = buildString {
            append(qtyCanonical)
            append("|l=").append(item.lineKey.value)
            if (trimmedSerial.isNotEmpty()) append("|s=").append(trimmedSerial)
            if (item.selectedConversionId != null) append("|c=").append(item.selectedConversionId.value)
        }
        item.skuRef.id to sigValue
    }

internal data class ActiveDraftOrder(
    val orderId: DomainId,
    val cartSignature: List<Pair<DomainId, String>>,
    val channel: String,
    val activity: String,
    val discountSignature: String = "",
)

internal data class ParkedRegisterTicket(
    val id: DomainId,
    val label: String,
    val parkedAtEpochMillis: Long,
    val cart: List<RegisterCartItem>,
    val channel: String,
    val activity: String?,
    val activeDraftOrder: ActiveDraftOrder?,
    val manualDiscountMode: RegisterDiscountMode = RegisterDiscountMode.NONE,
    val manualDiscountInput: String = "",
    val promoCode: String = "",
    val defaultSequenceNumber: Int? = null,
)

internal sealed interface RegisterPhase {
    data object Building : RegisterPhase
    data object Quoting : RegisterPhase
    data class ConfirmPayment(
        val orderId: DomainId,
        val orderRecord: LocalRecord?,
        val lineRecords: List<LocalRecord>,
        val atomicForm: LocalActionForm,
        val payableMinor: Long,
        val initialMethod: String,
        val requiresPayment: Boolean = true,
        val currency: Currency = Currency.EGP,
    ) : RegisterPhase
    data object Committing : RegisterPhase
    data class Completed(
        val receipt: LocalSaleReceiptSummary,
        val reprintCount: Int,
        val hardwareStatus: LocalReceiptDispatchStatus?,
        val hardwareBusy: Boolean = false,
    ) : RegisterPhase
    data class NeedsCashSession(
        val orderId: DomainId,
        val payableText: String,
        val preferredMethod: String = "CASH",
        val readiness: CashShiftReadiness = CashShiftReadiness.Unavailable,
        val selectedDrawerId: DomainId? = null,
        val openingFloatInput: String = "0.00",
        val busy: Boolean = false,
        val inlineError: LocalText? = null,
        val currency: Currency = Currency.EGP,
    ) : RegisterPhase
    data class NeedsRecovery(
        val operationId: OperationId,
        val action: LocalAction,
        val preferredMethod: String = "CASH",
        val reason: LocalText,
        val checking: Boolean = false,
        val draftCartSignature: List<Pair<DomainId, String>> = emptyList(),
        val draftChannel: String? = null,
        val draftActivity: String? = null,
        val draftDiscountSignature: String = "",
        val stagedCartSnapshot: List<RegisterCartItem> = emptyList(),
        val stagedConfirm: ConfirmPayment? = null,
        val stagedTenderedMinor: Long? = null,
        val stagedLanguage: AppLanguage = AppLanguage.ENGLISH,
    ) : RegisterPhase
}

private data class InFlightRegisterOperation(
    val operationId: OperationId,
    val action: LocalAction,
    val preferredMethod: String,
    val draftCartSignature: List<Pair<DomainId, String>> = emptyList(),
    val draftChannel: String? = null,
    val draftActivity: String? = null,
    val draftDiscountSignature: String = "",
    val stagedCartSnapshot: List<RegisterCartItem> = emptyList(),
    val stagedConfirm: RegisterPhase.ConfirmPayment? = null,
    val stagedTenderedMinor: Long? = null,
    val stagedLanguage: AppLanguage = AppLanguage.ENGLISH,
)

internal data class CashierRegisterContinuation(
    val cart: List<RegisterCartItem>,
    val selectedChannel: String,
    val selectedActivity: String?,
    val activeDraftOrder: ActiveDraftOrder?,
    val pendingRecovery: RegisterPhase.NeedsRecovery?,
    val compactTicketOpen: Boolean,
    val parkedTickets: List<ParkedRegisterTicket> = emptyList(),
    val manualDiscountMode: RegisterDiscountMode = RegisterDiscountMode.NONE,
    val manualDiscountInput: String = "",
    val promoCode: String = "",
    val nextParkedTicketSequence: Int = 1,
)

internal enum class PosRegisterErrorReason(val code: String) {
    PARKED_TICKET_LIMIT_REACHED("POS-REG-010"),
    CART_LINE_LIMIT_EXCEEDED("POS-REG-011"),
    QUANTITY_OVERFLOW("POS-REG-012"),
    SESSION_REAUTH_REQUIRED("POS-REG-013"),
    ORDER_TOTAL_UNVERIFIABLE("POS-REG-014"),
    ORDER_QUOTE_READ_UNAVAILABLE("POS-REG-015"),
    ORDER_CREATE_UNAVAILABLE("POS-REG-016"),
    INVALID_LINE_QUANTITY("POS-REG-017"),
    CATALOG_REVISION_UNAVAILABLE("POS-REG-018"),
    INVALID_DISCOUNT_FIXED("POS-REG-019"),
    INVALID_DISCOUNT_PERCENT("POS-REG-020"),
    SERIAL_ID_REQUIRED("POS-REG-021"),
    SERIAL_ID_INVALID("POS-REG-022"),
    SERIAL_ID_DUPLICATE("POS-REG-023"),
    ORDER_REPLACE_REJECTED("POS-REG-024"),
    ORDER_REPLACE_NOT_STAGED("POS-REG-025"),
    CHANNEL_SWITCH_CANCEL_FAILED("POS-REG-026"),
    ORDER_CREATE_REJECTED("POS-REG-027"),
    ORDER_CREATE_NOT_STAGED("POS-REG-028"),
    ORDER_CREATE_TRANSPORT_ERROR("POS-REG-029"),
    SALE_FINALIZE_REJECTED("POS-REG-030"),
    ORDER_STOCK_OR_ROUTE_UNAVAILABLE("POS-REG-031"),
    SALE_INSUFFICIENT_STOCK("POS-REG-032"),
    SALE_FINALIZE_NOT_STAGED("POS-REG-033"),
    SALE_FINALIZE_TRANSPORT_ERROR("POS-REG-034"),
    RECOVERY_RECORDED_REJECTION("POS-REG-035"),
    SALE_REVISION_CONFLICT("POS-REG-036"),
    ORDER_INSUFFICIENT_STOCK("POS-REG-037"),
    ORDER_MISSING_SALES_ROUTE("POS-REG-038"),
    ORDER_CASH_HANDLING_REQUIRED("POS-REG-040"),
}

internal data class RegisterErrorBanner(
    val reason: PosRegisterErrorReason,
    val message: LocalText,
) {
    val code: String get() = reason.code
}

internal fun registerErrorBanner(
    reason: PosRegisterErrorReason,
    message: LocalText,
    detail: String? = null,
): RegisterErrorBanner {
    PosDiag.warn(
        component = "cashier.register",
        event = "error_banner",
        fields = buildMap {
            put("code", reason.code)
            put("reason", reason.name)
            if (detail != null) put("detail", detail)
        },
    )
    return RegisterErrorBanner(reason = reason, message = message)
}

internal fun classifyOrderRejectionReason(
    message: LocalText,
    defaultReason: PosRegisterErrorReason,
    rejectionCode: String? = null,
): PosRegisterErrorReason {
    val code = rejectionCode?.trim()?.uppercase().orEmpty()
    when (code) {
        "SOURCE_REQUIRED" -> return PosRegisterErrorReason.ORDER_CASH_HANDLING_REQUIRED
        "STOCK_REQUIRED", "STOCK_RESOLUTION_REQUIRED", "INSUFFICIENT_STOCK", "STOCK_PROOF_MISMATCH" ->
            return PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK
        "SALES_ROUTE_REQUIRED", "MISSING_SALES_ROUTE", "WAREHOUSE_REQUIRED" ->
            return PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE
    }
    val en = message.english.lowercase()
    if ("source_required" in en || "cash handling is not set up" in en) {
        return PosRegisterErrorReason.ORDER_CASH_HANDLING_REQUIRED
    }
    val hasStock = "stock" in en || "insufficient" in en
    val hasRoute = "route" in en || "warehouse" in en
    return when {
        hasStock && hasRoute -> PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE
        hasStock -> PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK
        hasRoute -> PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE
        else -> defaultReason
    }
}

internal fun classifySaleFinalizeRejectionReason(
    message: LocalText,
    rejectionCode: String? = null,
): PosRegisterErrorReason {
    val code = rejectionCode?.trim()?.uppercase().orEmpty()
    when (code) {
        "STOCK_REQUIRED", "STOCK_RESOLUTION_REQUIRED", "INSUFFICIENT_STOCK", "STOCK_PROOF_MISMATCH",
        "SALES_ROUTE_REQUIRED", "MISSING_SALES_ROUTE", "WAREHOUSE_REQUIRED",
        -> return PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK
    }
    val en = message.english.lowercase()
    return if ("stock" in en || "route" in en || "warehouse" in en || "insufficient" in en) {
        PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK
    } else PosRegisterErrorReason.SALE_FINALIZE_REJECTED
}

private fun parseStockQuantityFromRecordValue(raw: String): ExactDecimal? {
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
        .replace("\u2066", "")
        .replace("\u2069", "")
        .replace('٫', '.')
        .replace('٬', ',')
        .trim()
        .takeWhile { it in '0'..'9' || it == '.' || it == ',' || it == '-' }
        .replace(",", "")
    if (normalized.isEmpty() || normalized == "." || normalized == "-") return null
    return try {
        ExactDecimal.parse(normalized, maxFractionDigits = 6)
    } catch (_: Exception) {
        null
    }
}

private val STOCK_ZERO: ExactDecimal = ExactDecimal.parse("0")
private val STOCK_ONE: ExactDecimal = ExactDecimal.parse("1")

private fun addStockDecimals(a: ExactDecimal, b: ExactDecimal): ExactDecimal? {
    val sumScaled = try {
        (a.toFraction() + b.toFraction()).roundHalfUp(6)
    } catch (_: Exception) {
        return null
    }
    val sign = if (sumScaled < 0L) "-" else ""
    val abs = if (sumScaled < 0L) -sumScaled else sumScaled
    val whole = abs / 1_000_000L
    val frac = (abs % 1_000_000L).toString().padStart(6, '0').trimEnd('0')
    val text = if (frac.isEmpty()) "$sign$whole" else "$sign$whole.$frac"
    return runCatching { ExactDecimal.parse(text, maxFractionDigits = 6) }.getOrNull()
}

private fun extractAvailableStockDecimal(records: List<LocalRecord>): ExactDecimal? {
    val stockRecords = records.filter { it.reference.kind == LocalRecordKind.STOCK_CUT }
    if (stockRecords.isEmpty()) return null
    var sum = STOCK_ZERO
    var parsedAny = false
    for (rec in stockRecords) {
        val qtyVal = rec.values.firstOrNull { entry ->
            val en = entry.label.english.lowercase()
            en == "available" || en.contains("available") || entry.label.arabic.contains("المتاح")
        } ?: rec.values.firstOrNull { entry ->
            val en = entry.label.english.lowercase()
            en == "on hand" || en.contains("on hand") || entry.label.arabic.contains("الموجود")
        }
        val parsed = qtyVal?.value?.let { v ->
            parseStockQuantityFromRecordValue(v.english.ifBlank { v.arabic })
        } ?: continue
        sum = addStockDecimals(sum, parsed) ?: return null
        parsedAny = true
    }
    return if (parsedAny) sum else null
}

private fun formatStockDetailMessage(
    offending: List<Pair<LocalText, ExactDecimal>>,
): LocalText {
    val enList = offending.joinToString(", ") { (title, remaining) ->
        posResolvedText(
            AppLanguage.ENGLISH,
            Res.string.pos_w19_reg_stock_remaining_entry_en,
            Res.string.pos_w19_reg_stock_remaining_entry_ar,
            title.english,
            remaining.canonicalString(),
        )
    }
    val arList = offending.joinToString("، ") { (title, remaining) ->
        val arRem = AppLanguage.ARABIC.digits(remaining.canonicalString().replace('.', '٫'))
        posResolvedText(
            AppLanguage.ARABIC,
            Res.string.pos_w19_reg_stock_remaining_entry_en,
            Res.string.pos_w19_reg_stock_remaining_entry_ar,
            title.arabic.ifBlank { title.english },
            arRem,
        )
    }
    return LocalText(
        english = posResolvedText(
            AppLanguage.ENGLISH,
            Res.string.pos_w19_reg_insufficient_stock_sku_detail_en,
            Res.string.pos_w19_reg_insufficient_stock_sku_detail_ar,
            enList,
        ),
        arabic = posResolvedText(
            AppLanguage.ARABIC,
            Res.string.pos_w19_reg_insufficient_stock_sku_detail_en,
            Res.string.pos_w19_reg_insufficient_stock_sku_detail_ar,
            arList,
        ),
    )
}

/**
 * Refines a generic stock-or-route rejection from the Master into a specific, plain-language
 * reason (zero/insufficient stock on hand with exact SKU details vs missing warehouse/sales route)
 * when diagnostic reads are available.
 * Never grants authority or hides a genuine refusal; falls back cleanly when reads are unavailable.
 */
internal suspend fun diagnoseStockOrRouteRejection(
    workflows: LocalWorkflowGateway,
    activityCode: String,
    channelCode: String,
    cartSkuIds: List<DomainId>,
    baseReason: PosRegisterErrorReason,
    originalMessage: LocalText,
    canReadSetup: Boolean = true,
    canReadInventory: Boolean = true,
    cartItems: List<RegisterCartItem> = emptyList(),
): Pair<PosRegisterErrorReason, LocalText> {
    if (baseReason !in setOf(
            PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE,
            PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK,
            PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE,
            PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK,
        )
    ) {
        return baseReason to originalMessage
    }
    if (baseReason == PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE) {
        return PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE to posLocalText(
            Res.string.pos_register_missing_sales_route_en,
            Res.string.pos_register_missing_sales_route_ar,
        )
    }

    suspend fun inspectAllCartSkusForShortage(): Pair<Boolean, List<Pair<LocalText, ExactDecimal>>> {
        if (!canReadInventory) return false to emptyList()
        val requestedBySku = LinkedHashMap<DomainId, Pair<LocalText, ExactDecimal>>()
        for (item in cartItems) {
            val qtyCanonical = parseCanonicalPositiveDecimal(item.quantity) ?: "1"
            val qtyDec = try { ExactDecimal.parse(qtyCanonical, maxFractionDigits = 6) } catch (_: Exception) { STOCK_ONE }
            val existing = requestedBySku[item.skuRef.id]
            val combined = if (existing == null) {
                qtyDec
            } else {
                addStockDecimals(existing.second, qtyDec) ?: existing.second
            }
            requestedBySku[item.skuRef.id] = item.title to combined
        }
        val skuTargets: List<Triple<DomainId, LocalText?, ExactDecimal>> = if (requestedBySku.isNotEmpty()) {
            requestedBySku.entries.map { (id, pair) -> Triple(id, pair.first, pair.second) }
        } else {
            cartSkuIds.distinct().map { id -> Triple(id, null, STOCK_ONE) }
        }
        var foundZeroOrShort = false
        val offending = mutableListOf<Pair<LocalText, ExactDecimal>>()
        for ((skuId, title, requestedQty) in skuTargets) {
            val stockRead = runCatching {
                workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)))
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (stockRead is LocalReadResult.Available) {
                val available = if (stockRead.page.records.isEmpty()) {
                    STOCK_ZERO
                } else {
                    extractAvailableStockDecimal(stockRead.page.records)
                }
                if (available != null && (available <= STOCK_ZERO || available < requestedQty)) {
                    foundZeroOrShort = true
                    if (title != null) {
                        offending += title to available
                    }
                }
            }
        }
        return foundZeroOrShort to offending
    }

    val stockReason = if (baseReason == PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK) {
        PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK
    } else {
        PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK
    }

    if (baseReason == PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK ||
        baseReason == PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK
    ) {
        val (_, offending) = inspectAllCartSkusForShortage()
        val msg = if (offending.isNotEmpty()) {
            formatStockDetailMessage(offending)
        } else {
            posLocalText(
                Res.string.pos_register_insufficient_stock_on_hand_en,
                Res.string.pos_register_insufficient_stock_on_hand_ar,
            )
        }
        return stockReason to msg
    }

    // 1. Check active sales routes in Setup (only when caller has Setup read access).
    if (canReadSetup) {
        // Establish root SETUP read cut before stepping to the SALES_ROUTE configuration cursor.
        runCatching {
            workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP))
        }.onFailure { if (it is CancellationException) throw it }
        val routeRead = runCatching {
            workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP, cursor = "cfg|local.catalog.sales-route|-"))
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        if (routeRead is LocalReadResult.Available) {
            val activeRoutes = routeRead.page.records.filter {
                it.reference.kind == LocalRecordKind.SALES_ROUTE &&
                    !it.status?.english.equals("Inactive", ignoreCase = true)
            }
            if (activeRoutes.isEmpty()) {
                return PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE to posLocalText(
                    Res.string.pos_register_missing_sales_route_en,
                    Res.string.pos_register_missing_sales_route_ar,
                )
            }
            fun recordMatchesRoute(record: LocalRecord): Boolean {
                val hay = buildString {
                    append(record.title.english).append(' ')
                    record.values.forEach { append(it.value.english).append(' ') }
                }
                return hay.contains(activityCode, ignoreCase = true) && hay.contains(channelCode, ignoreCase = true)
            }
            var routeMatched = activeRoutes.any(::recordMatchesRoute)
            if (!routeMatched && activeRoutes.size <= 8) {
                for (route in activeRoutes) {
                    val detail = runCatching {
                        workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP, reference = route.reference))
                    }.onFailure { if (it is CancellationException) throw it }.getOrNull() as? LocalReadResult.Available
                    if (detail != null && detail.page.records.any(::recordMatchesRoute)) {
                        routeMatched = true
                        break
                    }
                }
                if (!routeMatched) {
                    return PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE to posLocalText(
                        Res.string.pos_register_missing_sales_route_en,
                        Res.string.pos_register_missing_sales_route_ar,
                    )
                }
            }
            if (routeMatched) {
                val (_, offending) = inspectAllCartSkusForShortage()
                val msg = if (offending.isNotEmpty()) {
                    formatStockDetailMessage(offending)
                } else {
                    posLocalText(
                        Res.string.pos_register_insufficient_stock_on_hand_en,
                        Res.string.pos_register_insufficient_stock_on_hand_ar,
                    )
                }
                return stockReason to msg
            }
        }
    }
    // 2. If Setup read wasn't permitted/available, check ALL cart SKUs for zero/insufficient stock
    //    (only when caller has Inventory read access; never fire unauthorized TAB_READ INVENTORY).
    val (foundShortage, offending) = inspectAllCartSkusForShortage()
    if (foundShortage) {
        val msg = if (offending.isNotEmpty()) {
            formatStockDetailMessage(offending)
        } else {
            posLocalText(
                Res.string.pos_register_insufficient_stock_on_hand_en,
                Res.string.pos_register_insufficient_stock_on_hand_ar,
            )
        }
        return stockReason to msg
    }
    return baseReason to originalMessage
}

internal data class CashierRegisterUiState(
    val cart: List<RegisterCartItem> = emptyList(),
    val selectedChannel: String = "COUNTER",
    val selectedActivity: String? = null,
    val phase: RegisterPhase = RegisterPhase.Building,
    val activeDraftOrder: ActiveDraftOrder? = null,
    val mutationInFlight: Boolean = false,
    val printInFlight: Boolean = false,
    val errorBanner: RegisterErrorBanner? = null,
    val scanBanner: Pair<String, Boolean>? = null,
    val compactTicketOpen: Boolean = false,
    val parkedTickets: List<ParkedRegisterTicket> = emptyList(),
    val parkedDrawerOpen: Boolean = false,
    val manualDiscountMode: RegisterDiscountMode = RegisterDiscountMode.NONE,
    val manualDiscountInput: String = "",
    val promoCode: String = "",
    val nextParkedTicketSequence: Int = 1,
) {
    /** True while checkout is quoting, confirming payment, committing, or handling a shift/recovery flow. */
    val pausesBackgroundCheckoutPoll: Boolean
        get() = phase !is RegisterPhase.Building || mutationInFlight
}

/**
 * Entry-owned financial checkout state machine for [LocalCashierRegisterScreen].
 *
 * Hosted by [EntryViewModel] on `viewModelScope` so in-flight `ORDER_CREATE`, `ORDER_REPLACE`,
 * `SALE_FINALIZE` (v3 atomic checkout), and recovery lookup coroutines survive recomposition
 * and transient UI disposal instead of cancelling mid-checkout.
 *
 * Security invariant: no client price, tax, or grant is invented. Master computes the exact quote
 * and enforces current permissions, stock reservations, and cash session custody on every commit.
 */
internal class LocalCashierRegisterController(
    private val runtime: UkkeraRuntime,
    internal val workflowController: LocalWorkflowController,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    continuation: CashierRegisterContinuation? = null,
) {
    private val mutableState = MutableStateFlow(
        if (continuation != null) {
            val maxExistingSeq = continuation.parkedTickets.mapNotNull { it.defaultSequenceNumber }.maxOrNull() ?: 0
            val restoredNextSeq = maxOf(
                continuation.nextParkedTicketSequence,
                maxExistingSeq + 1,
                continuation.parkedTickets.size + 1,
            )
            CashierRegisterUiState(
                cart = continuation.cart,
                selectedChannel = continuation.selectedChannel,
                selectedActivity = continuation.selectedActivity,
                phase = continuation.pendingRecovery?.copy(checking = false) ?: RegisterPhase.Building,
                activeDraftOrder = continuation.activeDraftOrder,
                compactTicketOpen = continuation.compactTicketOpen,
                parkedTickets = continuation.parkedTickets,
                manualDiscountMode = continuation.manualDiscountMode,
                manualDiscountInput = continuation.manualDiscountInput,
                promoCode = continuation.promoCode,
                nextParkedTicketSequence = restoredNextSeq,
            )
        } else {
            CashierRegisterUiState()
        },
    )
    val state: StateFlow<CashierRegisterUiState> = mutableState.asStateFlow()
    private var activeJob: Job? = null
    private var printJob: Job? = null
    private var reprintJob: Job? = null
    private var inFlightOperation: InFlightRegisterOperation? = null
    private var closed: Boolean = false

    init {
        workflowController.fastRegisterPausesBackgroundPoll = mutableState.value.pausesBackgroundCheckoutPoll
    }

    private fun posLocalTextWithLocalizedArg(
        en: StringResource,
        ar: StringResource,
        arg: LocalText,
    ): LocalText = LocalText(
        english = posResolvedText(AppLanguage.ENGLISH, en, ar, arg.english),
        arabic = posResolvedText(AppLanguage.ARABIC, en, ar, arg.arabic),
    )

    private fun computeLeaveGuard(state: CashierRegisterUiState): LeaveGuard = when {
        state.phase is RegisterPhase.Quoting ||
            state.phase is RegisterPhase.Committing ||
            state.phase is RegisterPhase.NeedsRecovery -> LeaveGuard.CRITICAL
        state.phase is RegisterPhase.ConfirmPayment ||
            state.cart.isNotEmpty() ||
            state.parkedTickets.isNotEmpty() -> LeaveGuard.DIRTY
        else -> LeaveGuard.CLEAN
    }

    fun syncLeaveGuard() {
        if (closed) return
        workflowController.updateFastRegisterLeaveGuard(computeLeaveGuard(mutableState.value))
    }

    private fun updateState(transform: (CashierRegisterUiState) -> CashierRegisterUiState) {
        if (closed) return
        val previous = mutableState.value
        val next = mutableState.updateAndGetCompat(transform)
        workflowController.updateFastRegisterLeaveGuard(computeLeaveGuard(next))
        workflowController.fastRegisterPausesBackgroundPoll =
            (next.phase !is RegisterPhase.Building || next.mutationInFlight)
        val prevRecovery = previous.phase as? RegisterPhase.NeedsRecovery
        val nextRecovery = next.phase as? RegisterPhase.NeedsRecovery
        if (prevRecovery?.operationId != nextRecovery?.operationId) {
            runtime.notifyPendingChanged()
        }
    }

    private inline fun MutableStateFlow<CashierRegisterUiState>.updateAndGetCompat(
        transform: (CashierRegisterUiState) -> CashierRegisterUiState,
    ): CashierRegisterUiState {
        var result: CashierRegisterUiState = value
        update { current ->
            transform(current).also { result = it }
        }
        return result
    }

    fun retireForAttachment(): CashierRegisterContinuation {
        val snap = mutableState.value
        val inFlight = inFlightOperation
        inFlightOperation = null
        close()
        val preservedRecovery = (snap.phase as? RegisterPhase.NeedsRecovery)?.copy(checking = false)
            ?: if ((snap.phase is RegisterPhase.Quoting || snap.phase is RegisterPhase.Committing) && inFlight != null) {
                RegisterPhase.NeedsRecovery(
                    operationId = inFlight.operationId,
                    action = inFlight.action,
                    preferredMethod = inFlight.preferredMethod,
                    reason = posLocalText(
                        Res.string.pos_register_session_renewed_in_flight_en,
                        Res.string.pos_register_session_renewed_in_flight_ar,
                    ),
                    draftCartSignature = inFlight.draftCartSignature,
                    draftChannel = inFlight.draftChannel,
                    draftActivity = inFlight.draftActivity,
                    draftDiscountSignature = inFlight.draftDiscountSignature,
                    stagedCartSnapshot = inFlight.stagedCartSnapshot,
                    stagedConfirm = inFlight.stagedConfirm,
                    stagedTenderedMinor = inFlight.stagedTenderedMinor,
                    stagedLanguage = inFlight.stagedLanguage,
                )
            } else {
                null
            }
        return CashierRegisterContinuation(
            cart = snap.cart,
            selectedChannel = snap.selectedChannel,
            selectedActivity = snap.selectedActivity,
            activeDraftOrder = snap.activeDraftOrder,
            pendingRecovery = preservedRecovery,
            compactTicketOpen = snap.compactTicketOpen,
            parkedTickets = snap.parkedTickets,
            manualDiscountMode = snap.manualDiscountMode,
            manualDiscountInput = snap.manualDiscountInput,
            promoCode = snap.promoCode,
            nextParkedTicketSequence = snap.nextParkedTicketSequence,
        )
    }

    fun close() {
        closed = true
        activeJob?.cancel()
        activeJob = null
        printJob?.cancel()
        printJob = null
        reprintJob?.cancel()
        reprintJob = null
        workflowController.fastRegisterPausesBackgroundPoll = false
        workflowController.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN)
    }

    private fun canReadWorkflow(workflow: LocalWorkflow): Boolean {
        val allowed = runtime.presentation.value.display?.uiHints?.allowedWorkflows
        return allowed == null || workflow in allowed
    }

    private fun resolveDefaultActivity(
        activityChoices: List<LocalChoice>,
        preferredBusinessType: String? = null,
    ): String? {
        if (activityChoices.isEmpty()) return null
        val normalizedTarget = when (preferredBusinessType?.trim()?.uppercase()) {
            "SUPERMARKET", "RETAIL" -> "SUPERMARKET"
            "CLOTHING" -> "CLOTHING"
            "CAFE" -> "CAFE"
            "RESTAURANT" -> "RESTAURANT"
            else -> null
        }
        if (normalizedTarget != null) {
            activityChoices.firstOrNull { it.code.equals(normalizedTarget, ignoreCase = true) }?.let { return it.code }
        }
        val allowed = runtime.presentation.value.display?.uiHints?.allowedWorkflows
        if (allowed != null && LocalWorkflow.FOOD !in allowed) {
            activityChoices.firstOrNull { it.code.equals("SUPERMARKET", ignoreCase = true) }?.let { return it.code }
        }
        return activityChoices.first().code
    }

    fun syncChoices(
        activityChoices: List<LocalChoice>,
        channelChoices: List<LocalChoice>,
        preferredBusinessType: String? = null,
    ) {
        updateState { current ->
            val nextActivity = if (current.selectedActivity == null && activityChoices.isNotEmpty()) {
                resolveDefaultActivity(activityChoices, preferredBusinessType)
            } else {
                current.selectedActivity
            }
            val nextChannel = if (channelChoices.isNotEmpty() && channelChoices.none { it.code == current.selectedChannel }) {
                channelChoices.first().code
            } else {
                current.selectedChannel
            }
            if (nextActivity == current.selectedActivity && nextChannel == current.selectedChannel) {
                current
            } else {
                current.copy(selectedActivity = nextActivity, selectedChannel = nextChannel)
            }
        }
    }

    fun selectChannel(channel: String) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            current.copy(selectedChannel = channel)
        }
    }

    fun setCompactTicketOpen(open: Boolean) {
        updateState { it.copy(compactTicketOpen = open) }
    }

    fun setScanBanner(banner: Pair<String, Boolean>?) {
        updateState { it.copy(scanBanner = banner) }
    }

    fun returnToBuilding() {
        updateState { current ->
            if (current.mutationInFlight ||
                current.phase is RegisterPhase.Quoting ||
                current.phase is RegisterPhase.Committing ||
                current.phase is RegisterPhase.NeedsRecovery
            ) {
                return@updateState current
            }
            current.copy(phase = RegisterPhase.Building)
        }
    }

    fun selectQuickShiftDrawer(drawerId: DomainId) {
        updateState { current ->
            val needs = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
            if (needs.busy) return@updateState current
            current.copy(phase = needs.copy(selectedDrawerId = drawerId, inlineError = null))
        }
    }

    fun updateQuickShiftOpeningFloat(raw: String) {
        updateState { current ->
            val needs = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
            if (needs.busy) return@updateState current
            current.copy(phase = needs.copy(openingFloatInput = sanitizeOpeningFloatInput(raw), inlineError = null))
        }
    }

    /** Re-probes cash shift readiness from [RegisterPhase.NeedsCashSession] (e.g., cashier waiting card Refresh). */
    fun refreshCashShiftReadiness(token: NavigationToken) {
        val snap = mutableState.value
        val needs = snap.phase as? RegisterPhase.NeedsCashSession ?: return
        if (closed || needs.busy || snap.mutationInFlight) return
        val session = requireActiveSession(token) ?: return
        updateState { current ->
            val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
            current.copy(mutationInFlight = true, errorBanner = null, phase = cur.copy(busy = true, inlineError = null))
        }
        activeJob = scope.launch {
            try {
                val refreshed = probeCashShiftReadiness(session.workflows, needs.currency)
                if (refreshed is CashShiftReadiness.OpenSession) {
                    readOrderAndEnterPayment(session, needs.orderId, needs.preferredMethod)
                } else {
                    val nextCurrency = (refreshed as? CashShiftReadiness.ReadyToOpen)?.currency ?: needs.currency
                    updateState { current ->
                        val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                        current.copy(
                            phase = cur.copy(
                                readiness = refreshed,
                                selectedDrawerId = (refreshed as? CashShiftReadiness.ReadyToOpen)?.defaultDrawer?.reference?.id,
                                currency = nextCurrency,
                                busy = false,
                                inlineError = null,
                            ),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PosDiag.warn("CashierRegister", "refresh_cash_shift_readiness_failed", error = failure)
                updateState { current ->
                    val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                    current.copy(
                        phase = cur.copy(
                            busy = false,
                            inlineError = posLocalText(
                                Res.string.pos_w19_reg_cash_shift_refresh_failed_en,
                                Res.string.pos_w19_reg_cash_shift_refresh_failed_ar,
                            ),
                        ),
                    )
                }
            } finally {
                updateState { current ->
                    val nextPhase = (current.phase as? RegisterPhase.NeedsCashSession)?.copy(busy = false) ?: current.phase
                    current.copy(mutationInFlight = false, phase = nextPhase)
                }
            }
        }
    }

    /**
     * 1-click inline shift opening from [RegisterPhase.NeedsCashSession].
     * When the signed-in operator has `CASH_CONFIGURE` and no drawer/custodian exists yet
     * (or all existing drawers are in use on other registers), provisions the required custodian
     * and/or register drawer first, opens the shift, and immediately continues into
     * [RegisterPhase.ConfirmPayment].
     */
    fun openShiftAndContinueToPayment(token: NavigationToken) {
        val snap = mutableState.value
        val needs = snap.phase as? RegisterPhase.NeedsCashSession ?: return
        if (closed || needs.busy || snap.mutationInFlight) return
        val session = requireActiveSession(token) ?: return
        val openingFloatMinor = parseMoneyMinor(needs.openingFloatInput, needs.currency)
        if (openingFloatMinor == null || openingFloatMinor < 0L) {
            updateState { current ->
                val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                current.copy(
                    phase = cur.copy(
                        inlineError = posLocalText(
                            Res.string.pos_w15_reg_invalid_opening_float_en,
                            Res.string.pos_w15_reg_invalid_opening_float_ar,
                        ),
                    ),
                )
            }
            return
        }
        updateState { current ->
            val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
            current.copy(mutationInFlight = true, errorBanner = null, phase = cur.copy(busy = true, inlineError = null))
        }
        activeJob = scope.launch {
            try {
                var readiness = needs.readiness
                var createdDrawerLabel: String? = null
                if (readiness is CashShiftReadiness.AllDrawersInUse) {
                    if (!readiness.canConfigure) {
                        val refreshedReadiness = probeCashShiftReadiness(session.workflows, needs.currency)
                        if (refreshedReadiness is CashShiftReadiness.OpenSession) {
                            readOrderAndEnterPayment(session, needs.orderId, needs.preferredMethod)
                            return@launch
                        }
                        updateState { current ->
                            val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                            current.copy(
                                phase = cur.copy(
                                    readiness = refreshedReadiness,
                                    selectedDrawerId = (refreshedReadiness as? CashShiftReadiness.ReadyToOpen)?.defaultDrawer?.reference?.id,
                                    busy = false,
                                ),
                            )
                        }
                        return@launch
                    }
                    createdDrawerLabel = readiness.suggestedDrawerLabel
                    val setupOutcome = ensureCashCustodianConfiguredUi(
                        workflows = session.workflows,
                        actorId = session.display.actorId,
                        ensureDefaultDrawer = true,
                        defaultDrawerLabel = readiness.suggestedDrawerLabel,
                        forceCreateDrawer = true,
                    )
                    if (!setupOutcome.custodianReady || !setupOutcome.drawerReady) {
                        val refreshedReadiness = probeCashShiftReadiness(session.workflows, needs.currency)
                        updateState { current ->
                            val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                            current.copy(
                                phase = cur.copy(
                                    readiness = refreshedReadiness,
                                    selectedDrawerId = (refreshedReadiness as? CashShiftReadiness.ReadyToOpen)?.defaultDrawer?.reference?.id,
                                    busy = false,
                                    inlineError = posLocalText(
                                        Res.string.pos_w18_cash_add_drawer_failed_en,
                                        Res.string.pos_w18_cash_add_drawer_failed_ar,
                                    ),
                                ),
                            )
                        }
                        return@launch
                    }
                    readiness = probeCashShiftReadiness(session.workflows, needs.currency)
                } else if (readiness is CashShiftReadiness.NeedsDrawerSetup || readiness is CashShiftReadiness.NeedsCustodianSetup) {
                    val setupOutcome = ensureCashCustodianConfiguredUi(
                        workflows = session.workflows,
                        actorId = session.display.actorId,
                        ensureDefaultDrawer = true,
                    )
                    if (!setupOutcome.custodianReady || !setupOutcome.drawerReady) {
                        val refreshedReadiness = probeCashShiftReadiness(session.workflows, needs.currency)
                        updateState { current ->
                            val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                            current.copy(
                                phase = cur.copy(
                                    readiness = refreshedReadiness,
                                    busy = false,
                                    inlineError = posLocalText(
                                        Res.string.pos_w15_reg_cash_setup_failed_en,
                                        Res.string.pos_w15_reg_cash_setup_failed_ar,
                                    ),
                                ),
                            )
                        }
                        return@launch
                    }
                    readiness = probeCashShiftReadiness(session.workflows, needs.currency)
                }

                when (val currentReadiness = readiness) {
                    is CashShiftReadiness.OpenSession -> {
                        readOrderAndEnterPayment(session, needs.orderId, needs.preferredMethod)
                    }
                    is CashShiftReadiness.ReadyToOpen -> {
                        val probedOpeningFloatMinor = parseMoneyMinor(needs.openingFloatInput, currentReadiness.currency)
                        if (probedOpeningFloatMinor == null || probedOpeningFloatMinor < 0L) {
                            updateState { current ->
                                val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                                current.copy(
                                    phase = cur.copy(
                                        readiness = currentReadiness,
                                        currency = currentReadiness.currency,
                                        busy = false,
                                        inlineError = posLocalText(
                                            Res.string.pos_w15_reg_invalid_opening_float_en,
                                            Res.string.pos_w15_reg_invalid_opening_float_ar,
                                        ),
                                    ),
                                )
                            }
                            return@launch
                        }
                        val chosenDrawer = createdDrawerLabel?.let { expectedLabel ->
                            currentReadiness.drawers.firstOrNull { choice ->
                                choice.label.english.contains(expectedLabel, ignoreCase = true)
                            }
                        } ?: currentReadiness.drawers.firstOrNull { it.reference.id == needs.selectedDrawerId }
                            ?: currentReadiness.defaultDrawer
                        when (
                            val opened = executeQuickOpenCashShift(
                                workflows = session.workflows,
                                openForm = currentReadiness.openForm,
                                drawer = chosenDrawer,
                                openingFloatMinor = probedOpeningFloatMinor,
                                currency = currentReadiness.currency,
                                clock = clock,
                            )
                        ) {
                            is QuickOpenCashShiftResult.Opened -> {
                                runtime.notifyBranchDataMutated()
                                runtime.notifyPendingChanged()
                                readOrderAndEnterPayment(session, needs.orderId, needs.preferredMethod)
                            }
                            is QuickOpenCashShiftResult.Rejected -> {
                                runtime.notifyPendingChanged()
                                val refreshed = probeCashShiftReadiness(session.workflows, currentReadiness.currency)
                                updateState { current ->
                                    val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                                    current.copy(
                                        phase = cur.copy(
                                            readiness = refreshed,
                                            selectedDrawerId = (refreshed as? CashShiftReadiness.ReadyToOpen)?.defaultDrawer?.reference?.id,
                                            busy = false,
                                            inlineError = opened.message,
                                        ),
                                    )
                                }
                            }
                            is QuickOpenCashShiftResult.NeedsRecovery -> {
                                opened.problem?.let { handleSessionProblem(session, it) }
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = opened.operationId,
                                            action = LocalAction.CASH_OPEN,
                                            preferredMethod = needs.preferredMethod,
                                            reason = posLocalTextWithLocalizedArg(
                                                Res.string.pos_register_ack_unresolved_en,
                                                Res.string.pos_register_ack_unresolved_ar,
                                                localizedProblemText(opened.problem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                            ),
                                        ),
                                    )
                                }
                            }
                            is QuickOpenCashShiftResult.Unavailable -> {
                                handleSessionProblem(session, opened.problem)
                                updateState { current ->
                                    val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                                    current.copy(
                                        phase = cur.copy(
                                            busy = false,
                                            inlineError = localizedProblemText(opened.problem),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        updateState { current ->
                            val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                            current.copy(
                                phase = cur.copy(
                                    readiness = currentReadiness,
                                    busy = false,
                                    inlineError = posLocalText(
                                        Res.string.pos_w15_reg_cash_setup_failed_en,
                                        Res.string.pos_w15_reg_cash_setup_failed_ar,
                                    ),
                                ),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PosDiag.warn("CashierRegister", "quick_open_shift_failed", error = failure)
                updateState { current ->
                    val cur = current.phase as? RegisterPhase.NeedsCashSession ?: return@updateState current
                    current.copy(
                        phase = cur.copy(
                            busy = false,
                            inlineError = posLocalText(
                                Res.string.pos_w15_reg_cash_setup_failed_en,
                                Res.string.pos_w15_reg_cash_setup_failed_ar,
                            ),
                        ),
                    )
                }
            } finally {
                updateState { current ->
                    val nextPhase = (current.phase as? RegisterPhase.NeedsCashSession)?.copy(busy = false) ?: current.phase
                    current.copy(mutationInFlight = false, phase = nextPhase)
                }
            }
        }
    }

    /** Temporarily clears the fast-register leave guard before an intentional area switch (e.g. opening Cash Drawer). */
    fun clearLeaveGuardForNavigation() {
        if (closed) return
        workflowController.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN)
    }

    fun startNewSale(token: NavigationToken) {
        val snap = mutableState.value
        if (closed ||
            snap.mutationInFlight ||
            snap.phase is RegisterPhase.Quoting ||
            snap.phase is RegisterPhase.Committing ||
            snap.phase is RegisterPhase.NeedsRecovery
        ) {
            return
        }
        updateState { current ->
            if (current.mutationInFlight ||
                current.phase is RegisterPhase.Quoting ||
                current.phase is RegisterPhase.Committing ||
                current.phase is RegisterPhase.NeedsRecovery
            ) {
                return@updateState current
            }
            current.copy(
                phase = RegisterPhase.Building,
                errorBanner = null,
                scanBanner = null,
            )
        }
        workflowController.refresh(token)
    }

    fun clearCart() {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) {
                return@updateState current
            }
            // Retain the unlocked draft order ID with an invalidated signature so the next
            // checkout reuses it via ORDER_REPLACE instead of orphaning an unpaid sales.order.
            current.copy(
                cart = emptyList(),
                activeDraftOrder = current.activeDraftOrder?.copy(cartSignature = emptyList(), discountSignature = ""),
                manualDiscountMode = RegisterDiscountMode.NONE,
                manualDiscountInput = "",
                promoCode = "",
            )
        }
    }

    fun holdCurrentTicket(label: String? = null) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight || current.cart.isEmpty()) {
                return@updateState current
            }
            if (current.parkedTickets.size >= MAX_PARKED_REGISTER_TICKETS) {
                return@updateState current.copy(
                    errorBanner = registerErrorBanner(
                        PosRegisterErrorReason.PARKED_TICKET_LIMIT_REACHED,
                        posLocalText(
                            Res.string.pos_register_r2_parked_limit_reached_en,
                            Res.string.pos_register_r2_parked_limit_reached_ar,
                        ),
                    ),
                )
            }
            val explicitLabel = label?.trim()?.takeIf { it.isNotEmpty() }?.take(64)
            val seq = if (explicitLabel == null) {
                maxOf(
                    current.nextParkedTicketSequence,
                    (current.parkedTickets.mapNotNull { it.defaultSequenceNumber }.maxOrNull() ?: 0) + 1,
                )
            } else {
                null
            }
            val nextSeq = if (seq != null) seq + 1 else current.nextParkedTicketSequence
            val lang = runtime.presentation.value.language
            val cleanLabel = explicitLabel ?: posResolvedText(
                lang,
                Res.string.pos_register_r2_default_ticket_label_en,
                Res.string.pos_register_r2_default_ticket_label_ar,
                lang.digits(seq.toString()),
            )
            val ticket = ParkedRegisterTicket(
                id = DomainId.random(),
                label = cleanLabel,
                parkedAtEpochMillis = clock.now().toEpochMilliseconds(),
                cart = current.cart.toList(),
                channel = current.selectedChannel,
                activity = current.selectedActivity,
                activeDraftOrder = current.activeDraftOrder,
                manualDiscountMode = current.manualDiscountMode,
                manualDiscountInput = current.manualDiscountInput,
                promoCode = current.promoCode,
                defaultSequenceNumber = seq,
            )
            // Order isolation invariant: live activeDraftOrder MUST reset to null so the next
            // customer's checkout NEVER overwrites the parked customer's order via ORDER_REPLACE.
            current.copy(
                cart = emptyList(),
                activeDraftOrder = null,
                manualDiscountMode = RegisterDiscountMode.NONE,
                manualDiscountInput = "",
                promoCode = "",
                compactTicketOpen = false,
                errorBanner = null,
                parkedTickets = current.parkedTickets + ticket,
                nextParkedTicketSequence = nextSeq,
            )
        }
    }

    fun resumeParkedTicket(ticketId: DomainId) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) {
                return@updateState current
            }
            val idx = current.parkedTickets.indexOfFirst { it.id == ticketId }
            if (idx < 0) return@updateState current
            val target = current.parkedTickets[idx]
            val remaining = current.parkedTickets.filterIndexed { i, _ -> i != idx }
            var nextSeq = current.nextParkedTicketSequence
            val nextParked = if (current.cart.isNotEmpty()) {
                if (remaining.size >= MAX_PARKED_REGISTER_TICKETS) {
                    return@updateState current.copy(
                        errorBanner = registerErrorBanner(
                            PosRegisterErrorReason.PARKED_TICKET_LIMIT_REACHED,
                            posLocalText(
                                Res.string.pos_register_r2_parked_limit_reached_en,
                                Res.string.pos_register_r2_parked_limit_reached_ar,
                            ),
                        ),
                    )
                }
                val autoSeq = maxOf(
                    current.nextParkedTicketSequence,
                    (current.parkedTickets.mapNotNull { it.defaultSequenceNumber }.maxOrNull() ?: 0) + 1,
                )
                nextSeq = autoSeq + 1
                val lang = runtime.presentation.value.language
                val autoParked = ParkedRegisterTicket(
                    id = DomainId.random(),
                    label = posResolvedText(
                        lang,
                        Res.string.pos_register_r2_default_ticket_label_en,
                        Res.string.pos_register_r2_default_ticket_label_ar,
                        lang.digits(autoSeq.toString()),
                    ),
                    parkedAtEpochMillis = clock.now().toEpochMilliseconds(),
                    cart = current.cart.toList(),
                    channel = current.selectedChannel,
                    activity = current.selectedActivity,
                    activeDraftOrder = current.activeDraftOrder,
                    manualDiscountMode = current.manualDiscountMode,
                    manualDiscountInput = current.manualDiscountInput,
                    promoCode = current.promoCode,
                    defaultSequenceNumber = autoSeq,
                )
                remaining + autoParked
            } else {
                remaining
            }
            current.copy(
                cart = target.cart,
                selectedChannel = target.channel,
                selectedActivity = target.activity ?: current.selectedActivity,
                activeDraftOrder = target.activeDraftOrder,
                manualDiscountMode = target.manualDiscountMode,
                manualDiscountInput = target.manualDiscountInput,
                promoCode = target.promoCode,
                parkedTickets = nextParked,
                parkedDrawerOpen = false,
                errorBanner = null,
                nextParkedTicketSequence = nextSeq,
            )
        }
    }

    fun discardParkedTicket(ticketId: DomainId) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) {
                return@updateState current
            }
            val remaining = current.parkedTickets.filterNot { it.id == ticketId }
            current.copy(
                parkedTickets = remaining,
                parkedDrawerOpen = if (remaining.isEmpty()) false else current.parkedDrawerOpen,
            )
        }
    }

    fun setParkedDrawerOpen(open: Boolean) {
        updateState { it.copy(parkedDrawerOpen = open) }
    }

    fun setManualDiscountMode(mode: RegisterDiscountMode) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            if (mode == RegisterDiscountMode.NONE) {
                current.copy(manualDiscountMode = RegisterDiscountMode.NONE, manualDiscountInput = "", errorBanner = null)
            } else {
                current.copy(manualDiscountMode = mode, errorBanner = null)
            }
        }
    }

    fun setManualDiscountInput(raw: String) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).replace('٫', '.')
            var seenDot = false
            val cleaned = buildString(normalized.length.coerceAtMost(12)) {
                for (ch in normalized) {
                    if (length >= 12) break
                    when {
                        ch in '0'..'9' -> append(ch)
                        ch == '.' && !seenDot -> {
                            seenDot = true
                            append(ch)
                        }
                    }
                }
            }
            current.copy(manualDiscountInput = cleaned, errorBanner = null)
        }
    }

    fun setPromoCode(raw: String) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val cleaned = raw.filter { it.code >= 0x20 && it.code != 0x7f }.take(64)
            current.copy(promoCode = cleaned, errorBanner = null)
        }
    }

    fun setItemSerialId(lineKey: DomainId, raw: String) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val idx = current.cart.indexOfFirst { it.lineKey == lineKey }
            if (idx < 0) return@updateState current
            val cleaned = raw.trim().take(36)
            val updated = current.cart.toMutableList().also { it[idx] = it[idx].copy(serialId = cleaned) }
            current.copy(cart = updated, errorBanner = null)
        }
    }

    fun selectItemConversion(lineKey: DomainId, conversionId: DomainId?) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val idx = current.cart.indexOfFirst { it.lineKey == lineKey }
            if (idx < 0) return@updateState current
            val item = current.cart[idx]
            if (item.serialTracked) return@updateState current
            if (conversionId != null && item.availableConversions.none { it.conversionId == conversionId }) {
                return@updateState current
            }
            val updated = current.cart.toMutableList().also { it[idx] = item.copy(selectedConversionId = conversionId) }
            current.copy(cart = updated, errorBanner = null)
        }
    }

    fun openAdvancedWithRecovery(
        token: NavigationToken,
        operationId: OperationId? = null,
        onOpenAdvanced: () -> Unit,
    ) {
        workflowController.updateFastRegisterLeaveGuard(LeaveGuard.CLEAN)
        if (operationId != null) {
            workflowController.refreshPending(token)
            workflowController.lookup(operationId, token)
        }
        onOpenAdvanced()
    }

    private fun skuPrecision(record: LocalRecord): Int =
        record.values.firstOrNull { it.label.english.contains("precision", ignoreCase = true) }
            ?.value?.english?.trim()?.toIntOrNull()?.coerceIn(0, 6) ?: 0

    private fun skuSerialTracked(record: LocalRecord): Boolean =
        record.values.any {
            it.label.english.contains("tracking", ignoreCase = true) &&
                it.value.english.trim().equals("SERIAL", ignoreCase = true)
        }

    private fun skuConversions(record: LocalRecord): List<RegisterPackConversionOption> {
        val raw = record.values.firstOrNull { it.label.english.contains("conversion", ignoreCase = true) }
            ?.value?.english?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(',').mapNotNull { entry ->
            val trimmed = entry.trim()
            val atIdx = trimmed.indexOf('@')
            val colonIdx = trimmed.indexOf(':')
            if (atIdx <= 0 || colonIdx <= atIdx + 1 || colonIdx >= trimmed.lastIndex) return@mapNotNull null
            val id = runCatching { DomainId(trimmed.substring(0, atIdx)) }.getOrNull() ?: return@mapNotNull null
            val rev = trimmed.substring(atIdx + 1, colonIdx).toLongOrNull()?.takeIf { it >= 0L }?.let(::Revision)
                ?: return@mapNotNull null
            val rate = trimmed.substring(colonIdx + 1).trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            RegisterPackConversionOption(id, rev, rate)
        }
    }

    fun addSkuToCart(
        record: LocalRecord,
        explicitQty: String? = null,
        explicitSerialId: String? = null,
    ) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val isSerial = skuSerialTracked(record)
            val scale = if (isSerial) 0 else skuPrecision(record)
            val delta = if (isSerial) "1" else (explicitQty ?: "1")
            if (isSerial) {
                if (current.cart.size >= 256) {
                    return@updateState current.copy(
                        errorBanner = registerErrorBanner(
                            PosRegisterErrorReason.CART_LINE_LIMIT_EXCEEDED,
                            posLocalText(
                                Res.string.pos_register_maximum_256_distinct_lines_per_counte_en,
                                Res.string.pos_register_maximum_256_distinct_lines_per_counte_ar,
                            ),
                        ),
                    )
                }
                return@updateState current.copy(
                    errorBanner = null,
                    cart = current.cart + RegisterCartItem(
                        skuRef = record.reference,
                        title = record.title,
                        code = record.status?.english?.takeIf { it.isNotBlank() },
                        quantity = "1",
                        quantityScale = 0,
                        unitPrice = extractSkuSellingPriceValue(record),
                        serialTracked = true,
                        serialId = explicitSerialId?.trim()?.take(36).orEmpty(),
                        availableConversions = emptyList(),
                        lineKey = DomainId.random(),
                    ),
                )
            }
            val existingIdx = current.cart.indexOfFirst { it.skuRef.id == record.reference.id && !it.serialTracked }
            if (existingIdx >= 0) {
                val item = current.cart[existingIdx]
                val nextQty = addCanonicalDecimals(item.quantity, delta, maxOf(item.quantityScale, scale))
                if (nextQty == null) {
                    return@updateState current.copy(
                        errorBanner = registerErrorBanner(
                            PosRegisterErrorReason.QUANTITY_OVERFLOW,
                            posLocalText(
                                Res.string.pos_register_invalid_quantity_overflow_en,
                                Res.string.pos_register_invalid_quantity_overflow_ar,
                            ),
                        ),
                    )
                }
                val updated = current.cart.toMutableList().also { it[existingIdx] = item.copy(quantity = nextQty) }
                current.copy(cart = updated, errorBanner = null)
            } else {
                if (current.cart.size >= 256) {
                    return@updateState current.copy(
                        errorBanner = registerErrorBanner(
                            PosRegisterErrorReason.CART_LINE_LIMIT_EXCEEDED,
                            posLocalText(
                                Res.string.pos_register_maximum_256_distinct_lines_per_counte_en,
                                Res.string.pos_register_maximum_256_distinct_lines_per_counte_ar,
                            ),
                        ),
                    )
                }
                val normalizedQty = normalizeCanonicalDecimal(delta, scale)
                if (normalizedQty == null) {
                    return@updateState current.copy(
                        errorBanner = registerErrorBanner(
                            PosRegisterErrorReason.QUANTITY_OVERFLOW,
                            posLocalText(
                                Res.string.pos_register_invalid_quantity_overflow_en,
                                Res.string.pos_register_invalid_quantity_overflow_ar,
                            ),
                        ),
                    )
                }
                current.copy(
                    errorBanner = null,
                    cart = current.cart + RegisterCartItem(
                        skuRef = record.reference,
                        title = record.title,
                        code = record.status?.english?.takeIf { it.isNotBlank() },
                        quantity = normalizedQty,
                        quantityScale = scale,
                        unitPrice = extractSkuSellingPriceValue(record),
                        serialTracked = false,
                        availableConversions = skuConversions(record),
                        lineKey = DomainId.random(),
                    ),
                )
            }
        }
    }

    fun addAnotherSerializedUnit(lineKey: DomainId) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val sourceIdx = current.cart.indexOfFirst { it.lineKey == lineKey }
            if (sourceIdx < 0) return@updateState current
            val source = current.cart[sourceIdx]
            if (!source.serialTracked) return@updateState current
            if (current.cart.size >= 256) {
                return@updateState current.copy(
                    errorBanner = registerErrorBanner(
                        PosRegisterErrorReason.CART_LINE_LIMIT_EXCEEDED,
                        posLocalText(
                            Res.string.pos_register_maximum_256_distinct_lines_per_counte_en,
                            Res.string.pos_register_maximum_256_distinct_lines_per_counte_ar,
                        ),
                    ),
                )
            }
            val clone = source.copy(
                lineKey = DomainId.random(),
                quantity = "1",
                quantityScale = 0,
                serialId = "",
                selectedConversionId = null,
            )
            val updated = current.cart.toMutableList().also { it.add(sourceIdx + 1, clone) }
            current.copy(cart = updated, errorBanner = null)
        }
    }

    fun updateItemQty(lineKey: DomainId, deltaStep: Int) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val idx = current.cart.indexOfFirst { it.lineKey == lineKey }
            if (idx < 0) return@updateState current
            val item = current.cart[idx]
            if (item.serialTracked) {
                if (deltaStep < 0) {
                    return@updateState current.copy(
                        cart = current.cart.filterIndexed { i, _ -> i != idx },
                        errorBanner = null,
                    )
                }
                return@updateState current
            }
            val next = if (item.quantityScale >= 2) {
                stepCanonicalDecimalFractional(item.quantity, deltaStep, item.quantityScale, "0.25")
            } else {
                stepCanonicalDecimal(item.quantity, deltaStep, item.quantityScale)
            }
            if (next == null && deltaStep > 0) {
                return@updateState current.copy(
                    errorBanner = registerErrorBanner(
                        PosRegisterErrorReason.QUANTITY_OVERFLOW,
                        posLocalText(
                            Res.string.pos_register_invalid_quantity_overflow_en,
                            Res.string.pos_register_invalid_quantity_overflow_ar,
                        ),
                    ),
                )
            }
            val updated = if (next == null) {
                current.cart.filterIndexed { i, _ -> i != idx }
            } else {
                current.cart.toMutableList().also { it[idx] = item.copy(quantity = next) }
            }
            current.copy(cart = updated, errorBanner = null)
        }
    }

    fun editItemQty(lineKey: DomainId, raw: String) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            val idx = current.cart.indexOfFirst { it.lineKey == lineKey }
            if (idx < 0) return@updateState current
            val item = current.cart[idx]
            if (item.serialTracked) {
                val cleaned = if (raw.trim().isEmpty()) "" else "1"
                val updated = current.cart.toMutableList().also { it[idx] = item.copy(quantity = cleaned) }
                return@updateState current.copy(cart = updated)
            }
            val allowDecimal = item.quantityScale > 0
            val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).replace('٫', '.')
            var seenDot = false
            val cleaned = buildString(normalized.length.coerceAtMost(16)) {
                for (ch in normalized) {
                    if (length >= 16) break
                    when {
                        ch in '0'..'9' -> append(ch)
                        ch == '.' && allowDecimal && !seenDot -> {
                            seenDot = true
                            append(ch)
                        }
                    }
                }
            }
            val updated = current.cart.toMutableList().also { it[idx] = item.copy(quantity = cleaned) }
            current.copy(cart = updated)
        }
    }

    fun removeItem(lineKey: DomainId) {
        updateState { current ->
            if (current.phase !is RegisterPhase.Building || current.mutationInFlight) return@updateState current
            current.copy(cart = current.cart.filterNot { it.lineKey == lineKey })
        }
    }

    private fun requireActiveSession(token: NavigationToken): BranchUiSession? {
        val session = runtime.localSessionFor(token)
        if (session == null || !runtime.ownsLocalEntry(session, token) || !session.isCurrent()) {
            updateState {
                it.copy(
                    errorBanner = registerErrorBanner(
                        PosRegisterErrorReason.SESSION_REAUTH_REQUIRED,
                        posLocalText(
                            Res.string.pos_register_sign_in_again_to_continue_en,
                            Res.string.pos_register_sign_in_again_to_continue_ar,
                        ),
                    ),
                )
            }
            return null
        }
        return session
    }

    private fun handleSessionProblem(session: BranchUiSession, problem: LocalServiceProblem) {
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            runtime.localSessionEnded(session)
        }
    }

    private fun recoveryCodeForAction(action: LocalAction): String = when (action) {
        LocalAction.ORDER_CANCEL -> PosUiNoticeCodes.CSH_CANCEL_RECOVERY
        LocalAction.SALE_FINALIZE -> PosUiNoticeCodes.CSH_PAYMENT_RECOVERY
        else -> PosUiNoticeCodes.CSH_ORDER_RECOVERY
    }

    private fun recoveryCodeForContextLabel(contextLabel: String): String = when {
        contextLabel.contains("CANCEL", ignoreCase = true) -> PosUiNoticeCodes.CSH_CANCEL_RECOVERY
        contextLabel.contains("FINALIZE", ignoreCase = true) || contextLabel.contains("PAYMENT", ignoreCase = true) -> PosUiNoticeCodes.CSH_PAYMENT_RECOVERY
        else -> PosUiNoticeCodes.CSH_ORDER_RECOVERY
    }

    private suspend fun acknowledgeRecordedWithRetry(
        session: BranchUiSession,
        operationId: OperationId,
        contextLabel: String,
        noticeCode: String = recoveryCodeForContextLabel(contextLabel),
    ): LocalServiceProblem? {
        var lastProblem: LocalServiceProblem = LocalServiceProblem.UNAVAILABLE
        repeat(2) { attempt ->
            try {
                when (val ack = session.workflows.acknowledgeRecorded(operationId)) {
                    is LocalAcknowledgementResult.Acknowledged -> return null
                    is LocalAcknowledgementResult.Unresolved -> {
                        lastProblem = ack.problem
                        handleSessionProblem(session, ack.problem)
                        PosDiag.warn(
                            component = "CashierRegister",
                            event = "acknowledge_recorded_unresolved",
                            message = "Acknowledge unresolved for $contextLabel (attempt ${attempt + 1})",
                            fields = mapOf(
                                "code" to noticeCode,
                                "operationId" to operationId.value,
                                "problem" to ack.problem.name,
                            ),
                        )
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (ackError: Exception) {
                lastProblem = LocalServiceProblem.UNAVAILABLE
                PosDiag.warn(
                    component = "CashierRegister",
                    event = "acknowledge_recorded_failed",
                    message = "Failed to acknowledge $contextLabel (attempt ${attempt + 1})",
                    fields = mapOf(
                        "code" to noticeCode,
                        "operationId" to operationId.value,
                    ),
                    error = ackError,
                )
            }
            if (attempt == 0) delay(200)
        }
        return lastProblem
    }

    private sealed interface CancelDraftResult {
        data object Cancelled : CancelDraftResult
        data object FailedCleanly : CancelDraftResult
        data object NeedsRecovery : CancelDraftResult
    }

    private fun resolveOrderCurrency(
        orderRecord: LocalRecord?,
        lineRecords: List<LocalRecord>,
        cart: List<RegisterCartItem>,
    ): Currency {
        val orderMoneyValue = orderRecord?.values?.firstOrNull { value ->
            val lbl = value.label.english.lowercase()
            lbl.contains("exact payable") || lbl.contains("payable") || lbl.contains("before discount") || lbl == "total"
        }?.value
        if (orderMoneyValue != null && hasExplicitCurrencyToken(orderMoneyValue)) {
            return extractCurrencyFromLocalText(orderMoneyValue)
        }
        val lineMoneyValue = lineRecords.asSequence()
            .flatMap { it.values.asSequence() }
            .firstOrNull { value -> hasExplicitCurrencyToken(value.value) }
            ?.value
        if (lineMoneyValue != null) {
            return extractCurrencyFromLocalText(lineMoneyValue)
        }
        return deriveBasketCurrency(cart, runtime.presentation.value.display?.branchCurrency ?: Currency.EGP)
    }

    private suspend fun readOrderAndEnterPayment(
        session: BranchUiSession,
        targetOrderId: DomainId,
        preferredMethod: String,
        preservedErrorBanner: RegisterErrorBanner? = null,
    ) {
        val readOrder = session.workflows.read(
            LocalWorkflowQuery(
                workflow = LocalWorkflow.CHECKOUT,
                reference = LocalRecordReference(LocalRecordKind.ORDER, targetOrderId),
            ),
        )
        when (readOrder) {
            is LocalReadResult.Available -> {
                val orderPage = readOrder.page
                val atomicForm = orderPage.forms.firstOrNull {
                    it.action == LocalAction.SALE_FINALIZE && it.version == 3
                }
                val orderRecord = orderPage.records.firstOrNull {
                    it.reference.kind == LocalRecordKind.ORDER
                }
                val lineRecords = orderPage.records.filter {
                    it.reference.kind == LocalRecordKind.ORDER_LINE
                }
                val orderCurrency = resolveOrderCurrency(orderRecord, lineRecords, mutableState.value.cart)
                if (atomicForm == null) {
                    val payableText = orderRecord?.values
                        ?.firstOrNull {
                            it.label.english.contains("payable", ignoreCase = true) ||
                                it.label.english.contains("total", ignoreCase = true)
                        }
                        ?.value?.english ?: "—"
                    val readiness = if (canReadWorkflow(LocalWorkflow.CASH)) {
                        probeCashShiftReadiness(session.workflows, orderCurrency)
                    } else {
                        CashShiftReadiness.Unavailable
                    }
                    val shiftCurrency = (readiness as? CashShiftReadiness.ReadyToOpen)?.currency ?: orderCurrency
                    val defaultDrawerId = (readiness as? CashShiftReadiness.ReadyToOpen)?.defaultDrawer?.reference?.id
                    updateState {
                        it.copy(
                            phase = RegisterPhase.NeedsCashSession(
                                orderId = targetOrderId,
                                payableText = payableText,
                                preferredMethod = preferredMethod,
                                readiness = readiness,
                                selectedDrawerId = defaultDrawerId,
                                openingFloatInput = formatMoneyCanonical(0L, shiftCurrency),
                                currency = shiftCurrency,
                            ),
                        )
                    }
                    return
                }
                val atomicScalars = atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
                val amountStr = (atomicScalars
                    .firstOrNull { it.field == LocalField.AMOUNT }
                    ?.initialValue as? LocalScalarValue.Decimal)?.canonical
                val payableMinor = amountStr?.let { parseMoneyMinor(it, orderCurrency) }
                if (payableMinor == null) {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.ORDER_TOTAL_UNVERIFIABLE,
                                posLocalText(
                                    Res.string.pos_register_order_total_could_not_be_verified_fr_en,
                                    Res.string.pos_register_order_total_could_not_be_verified_fr_ar,
                                ),
                            ),
                            phase = RegisterPhase.Building,
                        )
                    }
                    return
                }
                val paymentMethodField = atomicScalars.firstOrNull { it.field == LocalField.PAYMENT_METHOD }
                val requiresPayment = payableMinor > 0L && paymentMethodField != null
                val hasExternal = paymentMethodField?.choices?.any { it.code == "EXTERNAL" } == true
                val effectiveMethod = when {
                    !requiresPayment -> "NONE"
                    preferredMethod == "EXTERNAL" && !hasExternal -> "CASH"
                    else -> preferredMethod
                }
                updateState {
                    it.copy(
                        errorBanner = preservedErrorBanner,
                        phase = RegisterPhase.ConfirmPayment(
                            orderId = targetOrderId,
                            orderRecord = orderRecord,
                            lineRecords = lineRecords,
                            atomicForm = atomicForm,
                            payableMinor = payableMinor,
                            initialMethod = effectiveMethod,
                            requiresPayment = requiresPayment,
                            currency = orderCurrency,
                        ),
                    )
                }
            }
            is LocalReadResult.Unavailable -> {
                handleSessionProblem(session, readOrder.problem)
                updateState {
                    it.copy(
                        errorBanner = registerErrorBanner(
                            PosRegisterErrorReason.ORDER_QUOTE_READ_UNAVAILABLE,
                            posLocalTextWithLocalizedArg(
                                Res.string.pos_register_order_was_created_but_quote_details_en,
                                Res.string.pos_register_order_was_created_but_quote_details_ar,
                                localizedProblemText(readOrder.problem),
                            ),
                            detail = readOrder.problem.name,
                        ),
                        phase = RegisterPhase.Building,
                    )
                }
            }
        }
    }

    fun startQuoteAndPay(
        token: NavigationToken,
        orderCreateForm: LocalActionForm?,
        activityChoices: List<LocalChoice>,
        channelChoices: List<LocalChoice>,
        workflowRecoveryRequired: Boolean,
        workflowWorking: Boolean,
        initialMethod: String,
    ) {
        val snap = mutableState.value
        if (closed || snap.phase !is RegisterPhase.Building || snap.mutationInFlight || workflowRecoveryRequired || workflowWorking) return
        if (snap.cart.isEmpty()) return
        val session = requireActiveSession(token) ?: return
        if (orderCreateForm == null) {
            updateState {
                it.copy(
                    errorBanner = registerErrorBanner(
                        PosRegisterErrorReason.ORDER_CREATE_UNAVAILABLE,
                        posLocalText(
                            Res.string.pos_register_order_creation_is_unavailable_for_th_en,
                            Res.string.pos_register_order_creation_is_unavailable_for_th_ar,
                        ),
                    ),
                )
            }
            return
        }
        val invalidItem = snap.cart.firstOrNull { parseCanonicalPositiveDecimal(it.quantity) == null }
        if (invalidItem != null) {
            updateState {
                it.copy(
                    errorBanner = registerErrorBanner(
                        PosRegisterErrorReason.INVALID_LINE_QUANTITY,
                        posLocalText(
                            Res.string.pos_register_enter_a_valid_positive_quantity_for_en,
                            Res.string.pos_register_enter_a_valid_positive_quantity_for_ar,
                            invalidItem.title.english,
                            invalidItem.title.arabic,
                        ),
                    ),
                )
            }
            return
        }
        val expectedCatalogRev = orderCreateForm.fields
            .filterIsInstance<LocalFormField.Scalar>()
            .firstOrNull { it.field == LocalField.EXPECTED_CATALOG_REVISION }
            ?.initialValue as? LocalScalarValue.Integer
        if (expectedCatalogRev == null) {
            updateState {
                it.copy(
                    errorBanner = registerErrorBanner(
                        PosRegisterErrorReason.CATALOG_REVISION_UNAVAILABLE,
                        posLocalText(
                            Res.string.pos_register_catalog_revision_is_unavailable_tap_en,
                            Res.string.pos_register_catalog_revision_is_unavailable_tap_ar,
                        ),
                    ),
                )
            }
            return
        }
        val basketCurrency = deriveBasketCurrency(
            snap.cart,
            runtime.presentation.value.display?.branchCurrency ?: Currency.EGP,
        )
        val discountAndPromoValues = mutableListOf<LocalScalarInput>()
        val discountSignature = when (snap.manualDiscountMode) {
            RegisterDiscountMode.NONE -> ""
            RegisterDiscountMode.FIXED -> {
                val fixedMinor = parseMoneyMinor(snap.manualDiscountInput, basketCurrency)?.takeIf { it > 0L }
                if (fixedMinor == null) {
                    val curEn = AppLanguage.ENGLISH.currencyLabel(basketCurrency)
                    val curAr = AppLanguage.ARABIC.currencyLabel(basketCurrency)
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.INVALID_DISCOUNT_FIXED,
                                LocalText(
                                    english = posResolvedText(
                                        AppLanguage.ENGLISH,
                                        Res.string.pos_register_r2_invalid_discount_fixed_currency_en,
                                        Res.string.pos_register_r2_invalid_discount_fixed_currency_ar,
                                        curEn,
                                    ),
                                    arabic = posResolvedText(
                                        AppLanguage.ARABIC,
                                        Res.string.pos_register_r2_invalid_discount_fixed_currency_en,
                                        Res.string.pos_register_r2_invalid_discount_fixed_currency_ar,
                                        curAr,
                                    ),
                                ),
                            ),
                        )
                    }
                    return
                }
                val canonical = formatMoneyCanonical(fixedMinor, basketCurrency)
                discountAndPromoValues += LocalScalarInput(LocalField.MANUAL_DISCOUNT_MODE, LocalScalarValue.Choice("FIXED_MINOR"))
                discountAndPromoValues += LocalScalarInput(LocalField.MANUAL_DISCOUNT_VALUE, LocalScalarValue.Decimal(canonical))
                "FIXED_MINOR:$canonical"
            }
            RegisterDiscountMode.PERCENT -> {
                val percentBps = parseStrictTwoDecimalPositiveScaled(snap.manualDiscountInput)
                if (percentBps == null || percentBps !in 1L..10_000L) {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.INVALID_DISCOUNT_PERCENT,
                                posLocalText(
                                    Res.string.pos_register_r2_invalid_discount_percent_en,
                                    Res.string.pos_register_r2_invalid_discount_percent_ar,
                                ),
                            ),
                        )
                    }
                    return
                }
                val canonical = formatMoneyCanonical(percentBps, Currency.EGP)
                discountAndPromoValues += LocalScalarInput(LocalField.MANUAL_DISCOUNT_MODE, LocalScalarValue.Choice("PERCENT_BPS"))
                discountAndPromoValues += LocalScalarInput(LocalField.MANUAL_DISCOUNT_VALUE, LocalScalarValue.Decimal(canonical))
                "PERCENT_BPS:$canonical"
            }
        }
        val trimmedPromo = snap.promoCode.trim()
        if (trimmedPromo.isNotEmpty()) {
            discountAndPromoValues += LocalScalarInput(LocalField.PROMO_CODE, LocalScalarValue.Text(trimmedPromo))
        }
        val fullDiscountSignature = if (trimmedPromo.isEmpty()) discountSignature else "$discountSignature|promo=$trimmedPromo"

        val activityCode = snap.selectedActivity ?: resolveDefaultActivity(activityChoices) ?: "SUPERMARKET"
        val channelCode = snap.selectedChannel.ifBlank { channelChoices.firstOrNull()?.code ?: "COUNTER" }
        val seenSerialIds = mutableSetOf<DomainId>()
        val lines = mutableListOf<LocalInputLine>()
        for (item in snap.cart) {
            val qtyCanonical = parseCanonicalPositiveDecimal(item.quantity)!!
            val lineValues = mutableListOf<LocalScalarInput>(
                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(item.skuRef)),
                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(qtyCanonical)),
            )
            val trimmedSerial = item.serialId.trim()
            if (item.serialTracked) {
                if (trimmedSerial.isEmpty()) {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.SERIAL_ID_REQUIRED,
                                posLocalText(
                                    Res.string.pos_register_r2_serial_id_required_en,
                                    Res.string.pos_register_r2_serial_id_required_ar,
                                    item.title.english,
                                    item.title.arabic,
                                ),
                            ),
                        )
                    }
                    return
                }
                val parsedSerial = runCatching { DomainId(trimmedSerial) }.getOrNull()
                if (parsedSerial == null) {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.SERIAL_ID_INVALID,
                                posLocalText(
                                    Res.string.pos_register_r2_invalid_serial_id_en,
                                    Res.string.pos_register_r2_invalid_serial_id_ar,
                                    item.title.english,
                                    item.title.arabic,
                                ),
                            ),
                        )
                    }
                    return
                }
                if (!seenSerialIds.add(parsedSerial)) {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.SERIAL_ID_DUPLICATE,
                                posLocalText(
                                    Res.string.pos_register_r2_duplicate_serial_id_en,
                                    Res.string.pos_register_r2_duplicate_serial_id_ar,
                                    item.title.english,
                                    item.title.arabic,
                                ),
                            ),
                        )
                    }
                    return
                }
                lineValues += LocalScalarInput(LocalField.SERIAL_ID, LocalScalarValue.Identifier(parsedSerial))
            } else if (trimmedSerial.isNotEmpty()) {
                val parsedSerial = runCatching { DomainId(trimmedSerial) }.getOrNull()
                if (parsedSerial == null) {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.SERIAL_ID_INVALID,
                                posLocalText(
                                    Res.string.pos_register_r2_invalid_serial_id_en,
                                    Res.string.pos_register_r2_invalid_serial_id_ar,
                                    item.title.english,
                                    item.title.arabic,
                                ),
                            ),
                        )
                    }
                    return
                }
                lineValues += LocalScalarInput(LocalField.SERIAL_ID, LocalScalarValue.Identifier(parsedSerial))
            }
            item.selectedConversionId?.let { convId ->
                lineValues += LocalScalarInput(LocalField.CONVERSION_ID, LocalScalarValue.Identifier(convId))
            }
            lines += LocalInputLine(lineId = item.lineKey, values = lineValues)
        }
        val cartSignature = buildCartSignature(snap.cart)

        updateState { it.copy(mutationInFlight = true, errorBanner = null, phase = RegisterPhase.Quoting) }
        activeJob = scope.launch {
            var stagedOpId: OperationId? = null
            var stagedAction = LocalAction.ORDER_CREATE
            try {
                // Reuse or replace active unlocked draft order instead of orphaning duplicate orders on Master.
                val existingDraft = mutableState.value.activeDraftOrder
                if (existingDraft != null) {
                    val sameMeta = existingDraft.channel == channelCode && existingDraft.activity == activityCode
                    if (sameMeta && existingDraft.cartSignature == cartSignature &&
                        existingDraft.discountSignature == fullDiscountSignature
                    ) {
                        readOrderAndEnterPayment(session, existingDraft.orderId, initialMethod)
                        return@launch
                    }
                    val existingRead = session.workflows.read(
                        LocalWorkflowQuery(
                            workflow = LocalWorkflow.CHECKOUT,
                            reference = LocalRecordReference(LocalRecordKind.ORDER, existingDraft.orderId),
                        ),
                    )
                    if (existingRead is LocalReadResult.Unavailable) {
                        handleSessionProblem(session, existingRead.problem)
                        if (existingRead.problem == LocalServiceProblem.SESSION_ENDED) {
                            updateState { it.copy(phase = RegisterPhase.Building) }
                            return@launch
                        }
                        updateState { it.copy(activeDraftOrder = null) }
                    } else if (existingRead is LocalReadResult.Available) {
                        val replaceForm = existingRead.page.forms.firstOrNull { it.action == LocalAction.ORDER_REPLACE }
                        val replaceScalars = replaceForm?.fields?.filterIsInstance<LocalFormField.Scalar>().orEmpty()
                        val supportsChannelSwitch = sameMeta || (
                            replaceForm != null &&
                                (existingDraft.channel == channelCode || replaceScalars.any { it.field == LocalField.CHANNEL }) &&
                                (existingDraft.activity == activityCode || replaceScalars.any { it.field == LocalField.ACTIVITY })
                            )
                        if (replaceForm != null && supportsChannelSwitch) {
                            stagedAction = LocalAction.ORDER_REPLACE
                            val replaceValues = replaceScalars.mapNotNull { f ->
                                when (f.field) {
                                    LocalField.CHANNEL -> LocalScalarInput(f.field, LocalScalarValue.Choice(channelCode))
                                    LocalField.ACTIVITY -> LocalScalarInput(f.field, LocalScalarValue.Choice(activityCode))
                                    LocalField.MANUAL_DISCOUNT_MODE,
                                    LocalField.MANUAL_DISCOUNT_VALUE,
                                    LocalField.PROMO_CODE,
                                    -> null
                                    else -> f.initialValue?.let { LocalScalarInput(f.field, it) }
                                }
                            } + discountAndPromoValues
                            val replaceIntent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.ORDER_REPLACE,
                                formVersion = replaceForm.version,
                                reference = LocalRecordReference(LocalRecordKind.ORDER, existingDraft.orderId),
                                values = replaceValues,
                                lineField = LocalField.LINES,
                                lines = lines,
                            )
                            stagedOpId = replaceIntent.operationId
                            inFlightOperation = InFlightRegisterOperation(
                                operationId = replaceIntent.operationId,
                                action = LocalAction.ORDER_REPLACE,
                                preferredMethod = initialMethod,
                                draftCartSignature = cartSignature,
                                draftChannel = channelCode,
                                draftActivity = activityCode,
                                draftDiscountSignature = fullDiscountSignature,
                            )
                            when (val staged = session.workflows.stage(replaceIntent)) {
                                is LocalStageResult.Staged -> {
                                    stagedOpId = staged.operation.operationId
                                    inFlightOperation = InFlightRegisterOperation(
                                        operationId = stagedOpId,
                                        action = LocalAction.ORDER_REPLACE,
                                        preferredMethod = initialMethod,
                                        draftCartSignature = cartSignature,
                                        draftChannel = channelCode,
                                        draftActivity = activityCode,
                                        draftDiscountSignature = fullDiscountSignature,
                                    )
                                    when (val submitted = session.workflows.submit(stagedOpId)) {
                                        is LocalOperationResult.Recorded -> {
                                            val ackProblem = acknowledgeRecordedWithRetry(
                                                session,
                                                submitted.operationId,
                                                "ORDER_REPLACE",
                                            )
                                            if (ackProblem != null) {
                                                updateState {
                                                    it.copy(
                                                        phase = RegisterPhase.NeedsRecovery(
                                                            operationId = submitted.operationId,
                                                            action = LocalAction.ORDER_REPLACE,
                                                            preferredMethod = initialMethod,
                                                            reason = posLocalTextWithLocalizedArg(
                                                                Res.string.pos_register_ack_unresolved_en,
                                                                Res.string.pos_register_ack_unresolved_ar,
                                                                localizedProblemText(ackProblem),
                                                            ),
                                                            draftCartSignature = cartSignature,
                                                            draftChannel = channelCode,
                                                            draftActivity = activityCode,
                                                            draftDiscountSignature = fullDiscountSignature,
                                                        ),
                                                    )
                                                }
                                                return@launch
                                            }
                                            if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                                val baseReason = classifyOrderRejectionReason(
                                                    submitted.message,
                                                    PosRegisterErrorReason.ORDER_REPLACE_REJECTED,
                                                    rejectionCode = submitted.rejectionCode,
                                                )
                                                val (reason, bannerMsg) = diagnoseStockOrRouteRejection(
                                                    workflows = session.workflows,
                                                    activityCode = activityCode,
                                                    channelCode = channelCode,
                                                    cartSkuIds = snap.cart.map { it.skuRef.id },
                                                    baseReason = baseReason,
                                                    originalMessage = submitted.message,
                                                    canReadSetup = canReadWorkflow(LocalWorkflow.SETUP),
                                                    canReadInventory = canReadWorkflow(LocalWorkflow.INVENTORY),
                                                    cartItems = snap.cart,
                                                )
                                                updateState { it.copy(errorBanner = registerErrorBanner(reason, bannerMsg, detail = submitted.rejectionCode ?: submitted.decision.name), phase = RegisterPhase.Building) }
                                                val shouldRefreshCheckout =
                                                    baseReason == PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE ||
                                                        reason == PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE ||
                                                        submitted.rejectionCode?.uppercase() in setOf("REVISION_CONFLICT", "REVISION_EXHAUSTED") ||
                                                        submitted.message.english.contains("catalog", ignoreCase = true) ||
                                                        submitted.message.english.contains("revision", ignoreCase = true) ||
                                                        submitted.message.english.contains("stale", ignoreCase = true)
                                                if (shouldRefreshCheckout) {
                                                    workflowController.refresh(token)
                                                }
                                                return@launch
                                            }
                                            runtime.notifyBranchDataMutated()
                                            updateState {
                                                it.copy(
                                                    activeDraftOrder = ActiveDraftOrder(
                                                        existingDraft.orderId,
                                                        cartSignature,
                                                        channelCode,
                                                        activityCode,
                                                        fullDiscountSignature,
                                                    ),
                                                )
                                            }
                                            readOrderAndEnterPayment(session, existingDraft.orderId, initialMethod)
                                            return@launch
                                        }
                                        is LocalOperationResult.Pending -> {
                                            updateState {
                                                it.copy(
                                                    phase = RegisterPhase.NeedsRecovery(
                                                        operationId = submitted.operation.operationId,
                                                        action = LocalAction.ORDER_REPLACE,
                                                        preferredMethod = initialMethod,
                                                        reason = posLocalText(
                                                            Res.string.pos_register_order_update_requires_supervisor_app_en,
                                                            Res.string.pos_register_order_update_requires_supervisor_app_ar,
                                                        ),
                                                        draftCartSignature = cartSignature,
                                                        draftChannel = channelCode,
                                                        draftActivity = activityCode,
                                                        draftDiscountSignature = fullDiscountSignature,
                                                    ),
                                                )
                                            }
                                            return@launch
                                        }
                                        is LocalOperationResult.Unresolved -> {
                                            handleSessionProblem(session, submitted.problem)
                                            updateState {
                                                it.copy(
                                                    phase = RegisterPhase.NeedsRecovery(
                                                        operationId = submitted.operationId,
                                                        action = LocalAction.ORDER_REPLACE,
                                                        preferredMethod = initialMethod,
                                                        reason = posLocalTextWithLocalizedArg(
                                                            Res.string.pos_register_order_update_outcome_is_unresolved_c_en,
                                                            Res.string.pos_register_order_update_outcome_is_unresolved_c_ar,
                                                            localizedProblemText(submitted.problem),
                                                        ),
                                                        draftCartSignature = cartSignature,
                                                        draftChannel = channelCode,
                                                        draftActivity = activityCode,
                                                        draftDiscountSignature = fullDiscountSignature,
                                                    ),
                                                )
                                            }
                                            return@launch
                                        }
                                    }
                                }
                                is LocalStageResult.NotStaged -> {
                                    stagedOpId = null
                                    inFlightOperation = null
                                    handleSessionProblem(session, staged.problem)
                                    updateState {
                                        it.copy(
                                            errorBanner = registerErrorBanner(
                                                PosRegisterErrorReason.ORDER_REPLACE_NOT_STAGED,
                                                posLocalTextWithLocalizedArg(
                                                    Res.string.pos_register_could_not_update_order_verify_stock_en,
                                                    Res.string.pos_register_could_not_update_order_verify_stock_ar,
                                                    localizedProblemText(staged.problem),
                                                ),
                                                detail = staged.problem.name,
                                            ),
                                            phase = RegisterPhase.Building,
                                        )
                                    }
                                    return@launch
                                }
                                is LocalStageResult.Uncertain -> {
                                    staged.accessProblem?.let { handleSessionProblem(session, it) }
                                    updateState {
                                        it.copy(
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = staged.operationId,
                                                action = LocalAction.ORDER_REPLACE,
                                                preferredMethod = initialMethod,
                                                reason = posLocalTextWithLocalizedArg(
                                                    Res.string.pos_register_order_update_save_status_is_uncertai_en,
                                                    Res.string.pos_register_order_update_save_status_is_uncertai_ar,
                                                    localizedProblemText(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                                ),
                                                draftCartSignature = cartSignature,
                                                draftChannel = channelCode,
                                                draftActivity = activityCode,
                                                draftDiscountSignature = fullDiscountSignature,
                                            ),
                                        )
                                    }
                                    return@launch
                                }
                            }
                        } else if (!sameMeta) {
                            // Channel/activity changed and ORDER_REPLACE does not mutate channel/activity:
                            // cancel the existing draft order before creating a new one so it is never orphaned.
                            when (
                                tryCancelDraftOrder(
                                    session = session,
                                    orderId = existingDraft.orderId,
                                    draftCartSignature = cartSignature,
                                    draftChannel = channelCode,
                                    draftActivity = activityCode,
                                    draftDiscountSignature = fullDiscountSignature,
                                )
                            ) {
                                CancelDraftResult.Cancelled -> {
                                    updateState { it.copy(activeDraftOrder = null) }
                                }
                                CancelDraftResult.NeedsRecovery -> {
                                    // tryCancelDraftOrder already entered RegisterPhase.NeedsRecovery;
                                    // never overwrite it with RegisterPhase.Building.
                                    return@launch
                                }
                                CancelDraftResult.FailedCleanly -> {
                                    updateState {
                                        it.copy(
                                            selectedChannel = existingDraft.channel,
                                            selectedActivity = existingDraft.activity,
                                            errorBanner = registerErrorBanner(
                                                PosRegisterErrorReason.CHANNEL_SWITCH_CANCEL_FAILED,
                                                posLocalText(
                                                    Res.string.pos_register_channel_switch_active_draft_en,
                                                    Res.string.pos_register_channel_switch_active_draft_ar,
                                                ),
                                            ),
                                            phase = RegisterPhase.Building,
                                        )
                                    }
                                    return@launch
                                }
                            }
                        } else {
                            updateState { it.copy(activeDraftOrder = null) }
                        }
                    }
                }

                val orderId = DomainId.random()
                stagedAction = LocalAction.ORDER_CREATE
                val createIntent = LocalCommandIntent(
                    operationId = OperationId.random(),
                    action = LocalAction.ORDER_CREATE,
                    formVersion = orderCreateForm.version,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                        LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, expectedCatalogRev),
                        LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(activityCode)),
                        LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(channelCode)),
                    ) + discountAndPromoValues,
                    lineField = LocalField.LINES,
                    lines = lines,
                )
                stagedOpId = createIntent.operationId
                inFlightOperation = InFlightRegisterOperation(
                    operationId = createIntent.operationId,
                    action = LocalAction.ORDER_CREATE,
                    preferredMethod = initialMethod,
                    draftCartSignature = cartSignature,
                    draftChannel = channelCode,
                    draftActivity = activityCode,
                    draftDiscountSignature = fullDiscountSignature,
                )
                when (val staged = session.workflows.stage(createIntent)) {
                    is LocalStageResult.Staged -> {
                        stagedOpId = staged.operation.operationId
                        inFlightOperation = InFlightRegisterOperation(
                            operationId = stagedOpId,
                            action = LocalAction.ORDER_CREATE,
                            preferredMethod = initialMethod,
                            draftCartSignature = cartSignature,
                            draftChannel = channelCode,
                            draftActivity = activityCode,
                            draftDiscountSignature = fullDiscountSignature,
                        )
                        when (val submitted = session.workflows.submit(stagedOpId)) {
                            is LocalOperationResult.Recorded -> {
                                val ackProblem = acknowledgeRecordedWithRetry(
                                    session,
                                    submitted.operationId,
                                    "ORDER_CREATE",
                                )
                                if (ackProblem != null) {
                                    updateState {
                                        it.copy(
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = submitted.operationId,
                                                action = LocalAction.ORDER_CREATE,
                                                preferredMethod = initialMethod,
                                                reason = posLocalTextWithLocalizedArg(
                                                    Res.string.pos_register_ack_unresolved_en,
                                                    Res.string.pos_register_ack_unresolved_ar,
                                                    localizedProblemText(ackProblem),
                                                ),
                                                draftCartSignature = cartSignature,
                                                draftChannel = channelCode,
                                                draftActivity = activityCode,
                                                draftDiscountSignature = fullDiscountSignature,
                                            ),
                                        )
                                    }
                                    return@launch
                                }
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    val baseReason = classifyOrderRejectionReason(
                                        submitted.message,
                                        PosRegisterErrorReason.ORDER_CREATE_REJECTED,
                                        rejectionCode = submitted.rejectionCode,
                                    )
                                    val (reason, bannerMsg) = diagnoseStockOrRouteRejection(
                                        workflows = session.workflows,
                                        activityCode = activityCode,
                                        channelCode = channelCode,
                                        cartSkuIds = snap.cart.map { it.skuRef.id },
                                        baseReason = baseReason,
                                        originalMessage = submitted.message,
                                        canReadSetup = canReadWorkflow(LocalWorkflow.SETUP),
                                        canReadInventory = canReadWorkflow(LocalWorkflow.INVENTORY),
                                        cartItems = snap.cart,
                                    )
                                    updateState { it.copy(errorBanner = registerErrorBanner(reason, bannerMsg, detail = submitted.rejectionCode ?: submitted.decision.name), phase = RegisterPhase.Building) }
                                    val shouldRefreshCheckout =
                                        baseReason == PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE ||
                                            reason == PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE ||
                                            submitted.rejectionCode?.uppercase() in setOf("REVISION_CONFLICT", "REVISION_EXHAUSTED") ||
                                            submitted.message.english.contains("catalog", ignoreCase = true) ||
                                            submitted.message.english.contains("revision", ignoreCase = true) ||
                                            submitted.message.english.contains("stale", ignoreCase = true)
                                    if (shouldRefreshCheckout) {
                                        workflowController.refresh(token)
                                    }
                                    return@launch
                                }
                                val createdOrderId = submitted.result?.reference?.id ?: orderId
                                runtime.notifyBranchDataMutated()
                                updateState {
                                    it.copy(
                                        activeDraftOrder = ActiveDraftOrder(
                                            createdOrderId,
                                            cartSignature,
                                            channelCode,
                                            activityCode,
                                            fullDiscountSignature,
                                        ),
                                    )
                                }
                                readOrderAndEnterPayment(session, createdOrderId, initialMethod)
                            }
                            is LocalOperationResult.Pending -> {
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operation.operationId,
                                            action = LocalAction.ORDER_CREATE,
                                            preferredMethod = initialMethod,
                                            reason = posLocalText(
                                                Res.string.pos_register_order_requires_supervisor_approval_o_en,
                                                Res.string.pos_register_order_requires_supervisor_approval_o_ar,
                                            ),
                                            draftCartSignature = cartSignature,
                                            draftChannel = channelCode,
                                            draftActivity = activityCode,
                                            draftDiscountSignature = fullDiscountSignature,
                                        ),
                                    )
                                }
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operationId,
                                            action = LocalAction.ORDER_CREATE,
                                            preferredMethod = initialMethod,
                                            reason = posLocalTextWithLocalizedArg(
                                                Res.string.pos_register_order_outcome_is_unresolved_check_th_en,
                                                Res.string.pos_register_order_outcome_is_unresolved_check_th_ar,
                                                localizedProblemText(submitted.problem),
                                            ),
                                            draftCartSignature = cartSignature,
                                            draftChannel = channelCode,
                                            draftActivity = activityCode,
                                            draftDiscountSignature = fullDiscountSignature,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        stagedOpId = null
                        inFlightOperation = null
                        handleSessionProblem(session, staged.problem)
                        updateState {
                            it.copy(
                                errorBanner = registerErrorBanner(
                                    PosRegisterErrorReason.ORDER_CREATE_NOT_STAGED,
                                    posLocalTextWithLocalizedArg(
                                        Res.string.pos_register_could_not_prepare_order_verify_stock_en,
                                        Res.string.pos_register_could_not_prepare_order_verify_stock_ar,
                                        localizedProblemText(staged.problem),
                                    ),
                                    detail = staged.problem.name,
                                ),
                                phase = RegisterPhase.Building,
                            )
                        }
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        updateState {
                            it.copy(
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = staged.operationId,
                                    action = LocalAction.ORDER_CREATE,
                                    preferredMethod = initialMethod,
                                    reason = posLocalTextWithLocalizedArg(
                                        Res.string.pos_register_order_save_status_is_uncertain_inspe_en,
                                        Res.string.pos_register_order_save_status_is_uncertain_inspe_ar,
                                        localizedProblemText(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                    ),
                                    draftCartSignature = cartSignature,
                                    draftChannel = channelCode,
                                    draftActivity = activityCode,
                                    draftDiscountSignature = fullDiscountSignature,
                                ),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val retained = stagedOpId
                com.ukkera.pos.diagnostics.PosDiag.error(
                    component = "cashier.register",
                    event = if (retained != null) "order_create_recovery_entered" else "order_create_failed",
                    fields = mapOf(
                        "code" to PosUiNoticeCodes.CSH_ORDER_RECOVERY,
                        "action" to stagedAction.name,
                        "hasRetainedOp" to (retained != null).toString(),
                        "opPrefix" to (retained?.value?.take(8) ?: "none"),
                    ),
                    error = failure,
                )
                if (retained != null) {
                    updateState {
                        it.copy(
                            phase = RegisterPhase.NeedsRecovery(
                                operationId = retained,
                                action = stagedAction,
                                preferredMethod = initialMethod,
                                reason = posLocalText(
                                    Res.string.pos_register_connection_interrupted_after_staging_en,
                                    Res.string.pos_register_connection_interrupted_after_staging_ar,
                                ),
                                draftCartSignature = cartSignature,
                                draftChannel = channelCode,
                                draftActivity = activityCode,
                                draftDiscountSignature = fullDiscountSignature,
                            ),
                        )
                    }
                } else {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.ORDER_CREATE_TRANSPORT_ERROR,
                                posLocalText(
                                    Res.string.pos_register_unable_to_reach_the_local_master_en,
                                    Res.string.pos_register_unable_to_reach_the_local_master_ar,
                                ),
                            ),
                            phase = RegisterPhase.Building,
                        )
                    }
                }
            } finally {
                inFlightOperation = null
                updateState { it.copy(mutationInFlight = false) }
            }
        }
    }

    private suspend fun tryCancelDraftOrder(
        session: BranchUiSession,
        orderId: DomainId,
        draftCartSignature: List<Pair<DomainId, String>>,
        draftChannel: String,
        draftActivity: String,
        draftDiscountSignature: String,
    ): CancelDraftResult {
        val read = session.workflows.read(
            LocalWorkflowQuery(
                workflow = LocalWorkflow.ORDERS,
                reference = LocalRecordReference(LocalRecordKind.ORDER, orderId),
            ),
        )
        if (read !is LocalReadResult.Available) {
            if (read is LocalReadResult.Unavailable) handleSessionProblem(session, read.problem)
            return CancelDraftResult.FailedCleanly
        }
        val cancelForm = read.page.forms.firstOrNull { it.action == LocalAction.ORDER_CANCEL }
            ?: return CancelDraftResult.FailedCleanly
        val cancelValues = cancelForm.fields
            .filterIsInstance<LocalFormField.Scalar>()
            .mapNotNull { f -> f.initialValue?.let { LocalScalarInput(f.field, it) } }
        val cancelIntent = LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.ORDER_CANCEL,
            formVersion = cancelForm.version,
            reference = LocalRecordReference(LocalRecordKind.ORDER, orderId),
            values = cancelValues,
        )
        var stagedOpId: OperationId? = cancelIntent.operationId
        inFlightOperation = InFlightRegisterOperation(
            operationId = cancelIntent.operationId,
            action = LocalAction.ORDER_CANCEL,
            preferredMethod = "CASH",
            draftCartSignature = draftCartSignature,
            draftChannel = draftChannel,
            draftActivity = draftActivity,
            draftDiscountSignature = draftDiscountSignature,
        )
        return try {
            when (val staged = session.workflows.stage(cancelIntent)) {
                is LocalStageResult.NotStaged -> {
                    stagedOpId = null
                    inFlightOperation = null
                    handleSessionProblem(session, staged.problem)
                    CancelDraftResult.FailedCleanly
                }
                is LocalStageResult.Uncertain -> {
                    staged.accessProblem?.let { handleSessionProblem(session, it) }
                    updateState {
                        it.copy(
                            phase = RegisterPhase.NeedsRecovery(
                                operationId = staged.operationId,
                                action = LocalAction.ORDER_CANCEL,
                                reason = posLocalTextWithLocalizedArg(
                                    Res.string.pos_register_order_cancel_save_status_is_uncertain_en,
                                    Res.string.pos_register_order_cancel_save_status_is_uncertain_ar,
                                    localizedProblemText(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                ),
                                draftCartSignature = draftCartSignature,
                                draftChannel = draftChannel,
                                draftActivity = draftActivity,
                                draftDiscountSignature = draftDiscountSignature,
                            ),
                        )
                    }
                    CancelDraftResult.NeedsRecovery
                }
                is LocalStageResult.Staged -> {
                    stagedOpId = staged.operation.operationId
                    inFlightOperation = InFlightRegisterOperation(
                        operationId = stagedOpId,
                        action = LocalAction.ORDER_CANCEL,
                        preferredMethod = "CASH",
                        draftCartSignature = draftCartSignature,
                        draftChannel = draftChannel,
                        draftActivity = draftActivity,
                        draftDiscountSignature = draftDiscountSignature,
                    )
                    when (val submitted = session.workflows.submit(stagedOpId)) {
                        is LocalOperationResult.Recorded -> {
                            val ackProblem = acknowledgeRecordedWithRetry(
                                session,
                                submitted.operationId,
                                "ORDER_CANCEL",
                            )
                            if (ackProblem != null) {
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operationId,
                                            action = LocalAction.ORDER_CANCEL,
                                            reason = posLocalTextWithLocalizedArg(
                                                Res.string.pos_register_ack_unresolved_en,
                                                Res.string.pos_register_ack_unresolved_ar,
                                                localizedProblemText(ackProblem),
                                            ),
                                            draftCartSignature = draftCartSignature,
                                            draftChannel = draftChannel,
                                            draftActivity = draftActivity,
                                            draftDiscountSignature = draftDiscountSignature,
                                        ),
                                    )
                                }
                                CancelDraftResult.NeedsRecovery
                            } else if (submitted.decision == LocalRecordedDecision.APPLIED) {
                                runtime.notifyBranchDataMutated()
                                CancelDraftResult.Cancelled
                            } else {
                                CancelDraftResult.FailedCleanly
                            }
                        }
                        is LocalOperationResult.Pending -> {
                            updateState {
                                it.copy(
                                    phase = RegisterPhase.NeedsRecovery(
                                        operationId = submitted.operation.operationId,
                                        action = LocalAction.ORDER_CANCEL,
                                        reason = posLocalText(
                                            Res.string.pos_register_order_cancel_requires_supervisor_app_en,
                                            Res.string.pos_register_order_cancel_requires_supervisor_app_ar,
                                        ),
                                        draftCartSignature = draftCartSignature,
                                        draftChannel = draftChannel,
                                        draftActivity = draftActivity,
                                        draftDiscountSignature = draftDiscountSignature,
                                    ),
                                )
                            }
                            CancelDraftResult.NeedsRecovery
                        }
                        is LocalOperationResult.Unresolved -> {
                            handleSessionProblem(session, submitted.problem)
                            updateState {
                                it.copy(
                                    phase = RegisterPhase.NeedsRecovery(
                                        operationId = submitted.operationId,
                                        action = LocalAction.ORDER_CANCEL,
                                        reason = posLocalTextWithLocalizedArg(
                                            Res.string.pos_register_order_cancel_outcome_is_unresolved_en,
                                            Res.string.pos_register_order_cancel_outcome_is_unresolved_ar,
                                            localizedProblemText(submitted.problem),
                                        ),
                                        draftCartSignature = draftCartSignature,
                                        draftChannel = draftChannel,
                                        draftActivity = draftActivity,
                                        draftDiscountSignature = draftDiscountSignature,
                                    ),
                                )
                            }
                            CancelDraftResult.NeedsRecovery
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val retained = stagedOpId
            com.ukkera.pos.diagnostics.PosDiag.error(
                component = "cashier.register",
                event = if (retained != null) "order_cancel_recovery_entered" else "order_cancel_failed",
                fields = mapOf(
                    "code" to PosUiNoticeCodes.CSH_CANCEL_RECOVERY,
                    "hasRetainedOp" to (retained != null).toString(),
                    "opPrefix" to (retained?.value?.take(8) ?: "none"),
                ),
                error = failure,
            )
            if (retained != null) {
                updateState {
                    it.copy(
                        phase = RegisterPhase.NeedsRecovery(
                            operationId = retained,
                            action = LocalAction.ORDER_CANCEL,
                            reason = posLocalText(
                                Res.string.pos_register_connection_interrupted_after_cancel_en,
                                Res.string.pos_register_connection_interrupted_after_cancel_ar,
                            ),
                            draftCartSignature = draftCartSignature,
                            draftChannel = draftChannel,
                            draftActivity = draftActivity,
                            draftDiscountSignature = draftDiscountSignature,
                        ),
                    )
                }
                CancelDraftResult.NeedsRecovery
            } else {
                CancelDraftResult.FailedCleanly
            }
        }
    }

    fun commitAtomicCheckout(
        token: NavigationToken,
        confirm: RegisterPhase.ConfirmPayment,
        methodCode: String,
        tenderedMinor: Long,
        selectedTenderId: String?,
        terminal: String,
        externalRef: String,
        language: AppLanguage,
    ) {
        val snap = mutableState.value
        if (closed || snap.phase !is RegisterPhase.ConfirmPayment || snap.mutationInFlight) return
        val session = requireActiveSession(token) ?: return
        val effectiveMethod = if (!confirm.requiresPayment || confirm.payableMinor == 0L) "NONE" else methodCode
        val scalars = confirm.atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
        val values = mutableListOf<LocalScalarInput>()
        val nowIso = UtcInstant(clock.now()).canonicalString()
        for (field in scalars) {
            when (field.field) {
                LocalField.PAYMENT_METHOD -> if (effectiveMethod != "NONE") {
                    values += LocalScalarInput(field.field, LocalScalarValue.Choice(effectiveMethod))
                }
                LocalField.TENDERED_AMOUNT -> if (effectiveMethod != "NONE") {
                    val amountVal = if (effectiveMethod == "CASH") formatMoneyCanonical(tenderedMinor, confirm.currency)
                    else formatMoneyCanonical(confirm.payableMinor, confirm.currency)
                    values += LocalScalarInput(field.field, LocalScalarValue.Decimal(amountVal))
                }
                LocalField.TENDER_ID -> if (effectiveMethod == "EXTERNAL" && !selectedTenderId.isNullOrBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Choice(selectedTenderId))
                }
                LocalField.PAYMENT_TERMINAL -> if (effectiveMethod == "EXTERNAL" && terminal.isNotBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Text(terminal.trim().take(128)))
                }
                LocalField.EXTERNAL_REFERENCE -> if (effectiveMethod == "EXTERNAL" && externalRef.isNotBlank()) {
                    values += LocalScalarInput(field.field, LocalScalarValue.Text(externalRef.trim().take(128)))
                }
                LocalField.OCCURRED_AT -> values += LocalScalarInput(field.field, LocalScalarValue.Text(nowIso))
                else -> field.initialValue?.let { initVal ->
                    values += LocalScalarInput(field.field, initVal)
                }
            }
        }
        val saleIdFromForm = (scalars.firstOrNull { it.field == LocalField.SALE_ID }?.initialValue as? LocalScalarValue.Identifier)?.value
        val intent = LocalCommandIntent(
            operationId = OperationId.random(),
            action = LocalAction.SALE_FINALIZE,
            formVersion = confirm.atomicForm.version,
            reference = LocalRecordReference(LocalRecordKind.ORDER, confirm.orderId),
            values = values,
        )
        val cartSnapshot = snap.cart.toList()
        updateState { it.copy(mutationInFlight = true, phase = RegisterPhase.Committing, errorBanner = null) }

        activeJob = scope.launch {
            var stagedOpId: OperationId? = intent.operationId
            inFlightOperation = InFlightRegisterOperation(
                operationId = intent.operationId,
                action = LocalAction.SALE_FINALIZE,
                preferredMethod = effectiveMethod,
                stagedCartSnapshot = cartSnapshot,
                stagedConfirm = confirm,
                stagedTenderedMinor = tenderedMinor,
                stagedLanguage = language,
            )
            try {
                when (val staged = session.workflows.stage(intent)) {
                    is LocalStageResult.Staged -> {
                        stagedOpId = staged.operation.operationId
                        inFlightOperation = InFlightRegisterOperation(
                            operationId = stagedOpId,
                            action = LocalAction.SALE_FINALIZE,
                            preferredMethod = effectiveMethod,
                            stagedCartSnapshot = cartSnapshot,
                            stagedConfirm = confirm,
                            stagedTenderedMinor = tenderedMinor,
                            stagedLanguage = language,
                        )
                        when (val submitted = session.workflows.submit(stagedOpId)) {
                            is LocalOperationResult.Recorded -> {
                                val ackProblem = acknowledgeRecordedWithRetry(
                                    session,
                                    submitted.operationId,
                                    "SALE_FINALIZE",
                                )
                                if (ackProblem != null) {
                                    updateState {
                                        it.copy(
                                            phase = RegisterPhase.NeedsRecovery(
                                                operationId = submitted.operationId,
                                                action = LocalAction.SALE_FINALIZE,
                                                preferredMethod = effectiveMethod,
                                                reason = posLocalTextWithLocalizedArg(
                                                    Res.string.pos_register_ack_unresolved_en,
                                                    Res.string.pos_register_ack_unresolved_ar,
                                                    localizedProblemText(ackProblem),
                                                ),
                                                stagedCartSnapshot = cartSnapshot,
                                                stagedConfirm = confirm,
                                                stagedTenderedMinor = tenderedMinor,
                                                stagedLanguage = language,
                                            ),
                                        )
                                    }
                                    return@launch
                                }
                                if (submitted.decision != LocalRecordedDecision.APPLIED) {
                                    val rejCode = submitted.rejectionCode?.trim()?.uppercase().orEmpty()
                                    val isRevisionConflict =
                                        rejCode in setOf("REVISION_CONFLICT", "REVISION_EXHAUSTED") ||
                                            submitted.message.english.contains("revision", ignoreCase = true) ||
                                            submitted.message.english.contains("conflict", ignoreCase = true) ||
                                            submitted.message.english.contains("stale", ignoreCase = true) ||
                                            submitted.message.english.contains("changed", ignoreCase = true)
                                    if (isRevisionConflict) {
                                        readOrderAndEnterPayment(
                                            session = session,
                                            targetOrderId = confirm.orderId,
                                            preferredMethod = effectiveMethod,
                                            preservedErrorBanner = registerErrorBanner(
                                                PosRegisterErrorReason.SALE_REVISION_CONFLICT,
                                                submitted.message,
                                            ),
                                        )
                                    } else {
                                        val baseReason = classifySaleFinalizeRejectionReason(
                                            submitted.message,
                                            rejectionCode = submitted.rejectionCode,
                                        )
                                        val currentSnap = mutableState.value
                                        val (reason, bannerMsg) = diagnoseStockOrRouteRejection(
                                            workflows = session.workflows,
                                            activityCode = currentSnap.activeDraftOrder?.activity ?: currentSnap.selectedActivity.orEmpty(),
                                            channelCode = currentSnap.activeDraftOrder?.channel ?: currentSnap.selectedChannel,
                                            cartSkuIds = cartSnapshot.map { it.skuRef.id },
                                            baseReason = baseReason,
                                            originalMessage = submitted.message,
                                            canReadSetup = canReadWorkflow(LocalWorkflow.SETUP),
                                            canReadInventory = canReadWorkflow(LocalWorkflow.INVENTORY),
                                            cartItems = cartSnapshot,
                                        )
                                        updateState { it.copy(errorBanner = registerErrorBanner(reason, bannerMsg, detail = submitted.rejectionCode ?: submitted.decision.name), phase = confirm) }
                                    }
                                    return@launch
                                }
                                val receiptSummary = buildReceiptSummary(
                                    confirm = confirm,
                                    cartSnapshot = cartSnapshot,
                                    effectiveMethod = effectiveMethod,
                                    tenderedMinor = tenderedMinor,
                                    committedSaleId = submitted.result?.reference?.id ?: saleIdFromForm,
                                    nowIso = nowIso,
                                    language = language,
                                )
                                enterCompletedAndDispatchReceipt(receiptSummary)
                            }
                            is LocalOperationResult.Pending -> {
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operation.operationId,
                                            action = LocalAction.SALE_FINALIZE,
                                            preferredMethod = effectiveMethod,
                                            reason = posLocalText(
                                                Res.string.pos_register_checkout_requires_supervisor_approva_en,
                                                Res.string.pos_register_checkout_requires_supervisor_approva_ar,
                                            ),
                                            stagedCartSnapshot = cartSnapshot,
                                            stagedConfirm = confirm,
                                            stagedTenderedMinor = tenderedMinor,
                                            stagedLanguage = language,
                                        ),
                                    )
                                }
                            }
                            is LocalOperationResult.Unresolved -> {
                                handleSessionProblem(session, submitted.problem)
                                updateState {
                                    it.copy(
                                        phase = RegisterPhase.NeedsRecovery(
                                            operationId = submitted.operationId,
                                            action = LocalAction.SALE_FINALIZE,
                                            preferredMethod = effectiveMethod,
                                            reason = posLocalTextWithLocalizedArg(
                                                Res.string.pos_register_checkout_outcome_is_unresolved_do_no_en,
                                                Res.string.pos_register_checkout_outcome_is_unresolved_do_no_ar,
                                                localizedProblemText(submitted.problem),
                                            ),
                                            stagedCartSnapshot = cartSnapshot,
                                            stagedConfirm = confirm,
                                            stagedTenderedMinor = tenderedMinor,
                                            stagedLanguage = language,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    is LocalStageResult.NotStaged -> {
                        stagedOpId = null
                        inFlightOperation = null
                        handleSessionProblem(session, staged.problem)
                        updateState {
                            it.copy(
                                errorBanner = registerErrorBanner(
                                    PosRegisterErrorReason.SALE_FINALIZE_NOT_STAGED,
                                    posLocalTextWithLocalizedArg(
                                        Res.string.pos_register_payment_could_not_be_staged_verify_c_en,
                                        Res.string.pos_register_payment_could_not_be_staged_verify_c_ar,
                                        localizedProblemText(staged.problem),
                                    ),
                                    detail = staged.problem.name,
                                ),
                                phase = confirm,
                            )
                        }
                    }
                    is LocalStageResult.Uncertain -> {
                        staged.accessProblem?.let { handleSessionProblem(session, it) }
                        updateState {
                            it.copy(
                                phase = RegisterPhase.NeedsRecovery(
                                    operationId = staged.operationId,
                                    action = LocalAction.SALE_FINALIZE,
                                    preferredMethod = effectiveMethod,
                                    reason = posLocalTextWithLocalizedArg(
                                        Res.string.pos_register_payment_save_status_is_uncertain_che_en,
                                        Res.string.pos_register_payment_save_status_is_uncertain_che_ar,
                                        localizedProblemText(staged.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN),
                                    ),
                                    stagedCartSnapshot = cartSnapshot,
                                    stagedConfirm = confirm,
                                    stagedTenderedMinor = tenderedMinor,
                                    stagedLanguage = language,
                                ),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val retained = stagedOpId
                com.ukkera.pos.diagnostics.PosDiag.error(
                    component = "cashier.register",
                    event = if (retained != null) "payment_finalize_recovery_entered" else "payment_finalize_failed",
                    fields = mapOf(
                        "code" to PosUiNoticeCodes.CSH_PAYMENT_RECOVERY,
                        "method" to effectiveMethod,
                        "hasRetainedOp" to (retained != null).toString(),
                        "opPrefix" to (retained?.value?.take(8) ?: "none"),
                    ),
                    error = failure,
                )
                if (retained != null) {
                    updateState {
                        it.copy(
                            phase = RegisterPhase.NeedsRecovery(
                                operationId = retained,
                                action = LocalAction.SALE_FINALIZE,
                                preferredMethod = effectiveMethod,
                                reason = posLocalText(
                                    Res.string.pos_register_connection_interrupted_after_staging_ef54a7_en,
                                    Res.string.pos_register_connection_interrupted_after_staging_ef54a7_ar,
                                ),
                                stagedCartSnapshot = cartSnapshot,
                                stagedConfirm = confirm,
                                stagedTenderedMinor = tenderedMinor,
                                stagedLanguage = language,
                            ),
                        )
                    }
                } else {
                    updateState {
                        it.copy(
                            errorBanner = registerErrorBanner(
                                PosRegisterErrorReason.SALE_FINALIZE_TRANSPORT_ERROR,
                                posLocalText(
                                    Res.string.pos_register_unable_to_complete_checkout_on_maste_en,
                                    Res.string.pos_register_unable_to_complete_checkout_on_maste_ar,
                                ),
                            ),
                            phase = confirm,
                        )
                    }
                }
            } finally {
                inFlightOperation = null
                updateState { it.copy(mutationInFlight = false) }
            }
        }
    }

    private fun enterCompletedAndDispatchReceipt(receiptSummary: LocalSaleReceiptSummary) {
        runtime.notifyBranchDataMutated()
        // Master commit is complete: release mutationInFlight immediately so a
        // slow or unreachable receipt printer NEVER blocks the next customer.
        updateState {
            it.copy(
                mutationInFlight = false,
                printInFlight = true,
                activeDraftOrder = null,
                cart = emptyList(),
                manualDiscountMode = RegisterDiscountMode.NONE,
                manualDiscountInput = "",
                promoCode = "",
                compactTicketOpen = false,
                phase = RegisterPhase.Completed(
                    receipt = receiptSummary,
                    reprintCount = 0,
                    hardwareStatus = null,
                    hardwareBusy = true,
                ),
            )
        }
        printJob?.cancel()
        lateinit var launched: Job
        launched = scope.launch(start = CoroutineStart.LAZY) {
            var hwStatus: LocalReceiptDispatchStatus? = null
            try {
                hwStatus = withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchSaleReceipt(
                        gateway = runtime.dependencies.peripherals,
                        summary = receiptSummary,
                        isReprint = false,
                        reprintSequence = 0,
                    )
                }
            } finally {
                val isLatest = printJob === launched
                if (isLatest) {
                    printJob = null
                }
                val otherPrintActive = reprintJob?.isActive == true
                updateState { current ->
                    val currentPhase = current.phase
                    val updatedPhase = if (currentPhase is RegisterPhase.Completed && currentPhase.receipt == receiptSummary) {
                        currentPhase.copy(hardwareStatus = hwStatus ?: currentPhase.hardwareStatus, hardwareBusy = false)
                    } else {
                        currentPhase
                    }
                    current.copy(
                        printInFlight = if (isLatest) otherPrintActive else current.printInFlight,
                        phase = updatedPhase,
                    )
                }
            }
        }
        printJob = launched
        launched.start()
    }

    private fun buildReceiptSummary(
        confirm: RegisterPhase.ConfirmPayment,
        cartSnapshot: List<RegisterCartItem>,
        effectiveMethod: String,
        tenderedMinor: Long,
        committedSaleId: DomainId?,
        nowIso: String,
        language: AppLanguage,
    ): LocalSaleReceiptSummary {
        val display = runtime.presentation.value.display
        val changeMinor = if (effectiveMethod == "CASH") (tenderedMinor - confirm.payableMinor).coerceAtLeast(0L) else 0L
        val authoritativeLineAmounts = resolveAuthoritativeReceiptLineAmounts(
            cart = cartSnapshot,
            lineRecords = confirm.lineRecords,
        )
        val receiptLines = cartSnapshot.mapIndexed { idx, item ->
            LocalReceiptLineItem(
                nameEn = item.title.english,
                nameAr = item.title.arabic.takeIf { it != item.title.english },
                quantityText = item.quantity,
                amountText = authoritativeLineAmounts?.getOrNull(idx).orEmpty(),
            )
        }
        val currency = confirm.currency
        val totalText = "${formatMoneyCanonical(confirm.payableMinor, currency)} ${currency.name}"
        val orderSubtotal = confirm.orderRecord?.values?.firstOrNull { v ->
            val lbl = v.label.english.lowercase()
            lbl.contains("before discount") || lbl.contains("subtotal") || lbl.contains("item net")
        }?.value?.english?.takeIf { it.isNotBlank() } ?: totalText
        val orderTax = confirm.orderRecord?.values?.firstOrNull { v ->
            v.label.english.contains("tax", ignoreCase = true)
        }?.value?.english?.takeIf { it.isNotBlank() }
        val paidText = when (effectiveMethod) {
            "CASH" -> "${formatMoneyCanonical(tenderedMinor, currency)} ${currency.name}"
            "EXTERNAL" -> "$totalText (${posResolvedText(language, Res.string.pos_register_card_en, Res.string.pos_register_card_ar)})"
            else -> null
        }
        val changeText = if (effectiveMethod == "CASH" && changeMinor > 0L) {
            "${formatMoneyCanonical(changeMinor, currency)} ${currency.name}"
        } else {
            null
        }
        val branchNameResolved = display?.branchName?.takeIf { it.isNotBlank() }
        val branchNameEn = branchNameResolved ?: posResolvedText(
            AppLanguage.ENGLISH,
            Res.string.pos_w19_reg_default_branch_name_en,
            Res.string.pos_w19_reg_default_branch_name_ar,
        )
        val branchNameAr = if (branchNameResolved == null) {
            posResolvedText(
                AppLanguage.ARABIC,
                Res.string.pos_w19_reg_default_branch_name_en,
                Res.string.pos_w19_reg_default_branch_name_ar,
            )
        } else {
            null
        }
        val cashierName = display?.actorName?.takeIf { it.isNotBlank() } ?: posResolvedText(
            language,
            Res.string.pos_w19_reg_default_cashier_name_en,
            Res.string.pos_w19_reg_default_cashier_name_ar,
        )
        return LocalSaleReceiptSummary(
            saleId = committedSaleId,
            orderId = confirm.orderId,
            receiptNumber = LocalSaleReceiptPrinter.shortReceiptNumber(committedSaleId, confirm.orderId),
            branchNameEn = branchNameEn,
            branchNameAr = branchNameAr,
            cashierName = cashierName,
            timestampUtc = nowIso,
            lines = receiptLines,
            subtotalText = orderSubtotal,
            taxText = orderTax,
            totalText = totalText,
            paymentMethodCode = effectiveMethod,
            paidText = paidText,
            changeText = changeText,
        )
    }

    fun reprintCompletedReceipt(completed: RegisterPhase.Completed) {
        if (closed || completed.hardwareBusy || reprintJob?.isActive == true) return
        val nextSeq = completed.reprintCount + 1
        updateState {
            it.copy(
                printInFlight = true,
                phase = completed.copy(hardwareBusy = true),
            )
        }
        lateinit var launched: Job
        launched = scope.launch(start = CoroutineStart.LAZY) {
            var status: LocalReceiptDispatchStatus? = null
            try {
                status = withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchSaleReceipt(
                        gateway = runtime.dependencies.peripherals,
                        summary = completed.receipt,
                        isReprint = true,
                        reprintSequence = nextSeq,
                    )
                }
            } finally {
                val isLatest = reprintJob === launched
                if (isLatest) {
                    reprintJob = null
                }
                val otherPrintActive = printJob?.isActive == true
                val dispatched = status
                updateState { current ->
                    val currentPhase = current.phase
                    val updatedPhase = if (currentPhase is RegisterPhase.Completed && currentPhase.receipt == completed.receipt) {
                        val updatedCount = if (dispatched is LocalReceiptDispatchStatus.Dispatched) nextSeq else currentPhase.reprintCount
                        currentPhase.copy(
                            reprintCount = updatedCount,
                            hardwareStatus = dispatched ?: currentPhase.hardwareStatus,
                            hardwareBusy = false,
                        )
                    } else {
                        currentPhase
                    }
                    current.copy(
                        printInFlight = if (isLatest) otherPrintActive else current.printInFlight,
                        phase = updatedPhase,
                    )
                }
            }
        }
        reprintJob = launched
        launched.start()
    }

    fun checkRecoveryOutcome(
        token: NavigationToken,
        recovery: RegisterPhase.NeedsRecovery,
        onOpenAdvanced: () -> Unit,
    ) {
        if (closed || recovery.checking || mutableState.value.mutationInFlight) return
        val session = requireActiveSession(token) ?: return
        updateState { it.copy(mutationInFlight = true, phase = recovery.copy(checking = true)) }
        activeJob = scope.launch {
            try {
                val looked = try {
                    session.workflows.lookup(recovery.operationId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    val lookupCode = when (recovery.action) {
                        LocalAction.ORDER_CANCEL -> PosUiNoticeCodes.CSH_CANCEL_RECOVERY
                        LocalAction.SALE_FINALIZE -> PosUiNoticeCodes.CSH_PAYMENT_RECOVERY
                        else -> PosUiNoticeCodes.CSH_ORDER_RECOVERY
                    }
                    com.ukkera.pos.diagnostics.PosDiag.error(
                        component = "cashier.register",
                        event = "recovery_lookup_failed",
                        fields = mapOf(
                            "code" to lookupCode,
                            "action" to recovery.action.name,
                            "opPrefix" to recovery.operationId.value.take(8),
                        ),
                        error = failure,
                    )
                    null
                }
                when (looked) {
                    is LocalOperationResult.Recorded -> {
                        val ackProblem = acknowledgeRecordedWithRetry(
                            session,
                            looked.operationId,
                            "RECOVERY_LOOKUP",
                            noticeCode = recoveryCodeForAction(recovery.action),
                        )
                        if (ackProblem != null) {
                            updateState {
                                it.copy(
                                    phase = recovery.copy(
                                        checking = false,
                                        reason = posLocalTextWithLocalizedArg(
                                            Res.string.pos_register_ack_unresolved_en,
                                            Res.string.pos_register_ack_unresolved_ar,
                                            localizedProblemText(ackProblem),
                                        ),
                                    ),
                                )
                            }
                            return@launch
                        }
                        val effectiveAction = looked.originalAction ?: recovery.action
                        if (looked.decision == LocalRecordedDecision.APPLIED &&
                            effectiveAction == LocalAction.SALE_FINALIZE &&
                            looked.result?.reference?.kind == LocalRecordKind.SALE
                        ) {
                            val lookedResult = checkNotNull(looked.result)
                            val summary = if (recovery.stagedConfirm != null && recovery.stagedCartSnapshot.isNotEmpty()) {
                                buildReceiptSummary(
                                    confirm = recovery.stagedConfirm,
                                    cartSnapshot = recovery.stagedCartSnapshot,
                                    effectiveMethod = recovery.preferredMethod,
                                    tenderedMinor = recovery.stagedTenderedMinor ?: recovery.stagedConfirm.payableMinor,
                                    committedSaleId = lookedResult.reference.id,
                                    nowIso = UtcInstant(clock.now()).canonicalString(),
                                    language = recovery.stagedLanguage,
                                )
                            } else {
                                val display = runtime.presentation.value.display
                                val fallbackCurrency = deriveBasketCurrency(
                                    recovery.stagedCartSnapshot,
                                    display?.branchCurrency ?: Currency.EGP,
                                )
                                val fallbackLines = recovery.stagedCartSnapshot.map { item ->
                                    val itemCurrency = if (hasExplicitCurrencyToken(item.unitPrice)) {
                                        extractCurrencyFromLocalText(item.unitPrice)
                                    } else {
                                        fallbackCurrency
                                    }
                                    val extended = computeExtendedLineMinorFromUnitPrice(item.quantity, item.unitPrice, itemCurrency)
                                    LocalReceiptLineItem(
                                        nameEn = item.title.english,
                                        nameAr = item.title.arabic.takeIf { it != item.title.english },
                                        quantityText = item.quantity,
                                        amountText = extended?.let { "${formatMoneyCanonical(it, itemCurrency)} ${itemCurrency.name}" }.orEmpty(),
                                    )
                                }
                                val paidText = if (recovery.preferredMethod == "CASH" && recovery.stagedTenderedMinor != null) {
                                    "${formatMoneyCanonical(recovery.stagedTenderedMinor, fallbackCurrency)} ${fallbackCurrency.name}"
                                } else null
                                LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
                                    record = lookedResult,
                                    branchName = display?.branchName,
                                    cashierName = display?.actorName,
                                    fallbackLines = fallbackLines,
                                    paymentMethodCode = recovery.preferredMethod,
                                    paidText = paidText,
                                )
                            }
                            enterCompletedAndDispatchReceipt(summary)
                        } else if (looked.decision == LocalRecordedDecision.APPLIED &&
                            effectiveAction == LocalAction.ORDER_CANCEL
                        ) {
                            runtime.notifyBranchDataMutated()
                            updateState {
                                it.copy(
                                    activeDraftOrder = null,
                                    errorBanner = null,
                                    phase = RegisterPhase.Building,
                                )
                            }
                        } else if (looked.decision == LocalRecordedDecision.APPLIED &&
                            effectiveAction in setOf(LocalAction.ORDER_CREATE, LocalAction.ORDER_REPLACE)
                        ) {
                            runtime.notifyBranchDataMutated()
                            val recoveredOrderId = looked.result?.reference?.id
                            if (recoveredOrderId != null) {
                                updateState { current ->
                                    val signature = recovery.draftCartSignature.ifEmpty {
                                        buildCartSignature(current.cart)
                                    }
                                    val ch = recovery.draftChannel ?: current.selectedChannel.ifBlank { "COUNTER" }
                                    val act = recovery.draftActivity ?: current.selectedActivity ?: "SUPERMARKET"
                                    current.copy(
                                        activeDraftOrder = ActiveDraftOrder(
                                            orderId = recoveredOrderId,
                                            cartSignature = signature,
                                            channel = ch,
                                            activity = act,
                                            discountSignature = recovery.draftDiscountSignature,
                                        ),
                                    )
                                }
                                readOrderAndEnterPayment(session, recoveredOrderId, recovery.preferredMethod)
                            } else {
                                updateState { it.copy(phase = recovery.copy(checking = false)) }
                                openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                            }
                        } else if (looked.decision != LocalRecordedDecision.APPLIED) {
                            updateState {
                                it.copy(
                                    errorBanner = registerErrorBanner(
                                        PosRegisterErrorReason.RECOVERY_RECORDED_REJECTION,
                                        looked.message,
                                        detail = looked.decision.name,
                                    ),
                                    phase = RegisterPhase.Building,
                                )
                            }
                        } else {
                            updateState { it.copy(phase = recovery.copy(checking = false)) }
                            openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                        }
                    }
                    is LocalOperationResult.Unresolved -> {
                        handleSessionProblem(session, looked.problem)
                        updateState { it.copy(phase = recovery.copy(checking = false)) }
                        openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                    }
                    else -> {
                        updateState { it.copy(phase = recovery.copy(checking = false)) }
                        openAdvancedWithRecovery(token, recovery.operationId, onOpenAdvanced)
                    }
                }
            } finally {
                updateState { it.copy(mutationInFlight = false) }
            }
        }
    }
}
