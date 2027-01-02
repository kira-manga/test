package com.ukkera.pos.app.training

import androidx.compose.runtime.Immutable
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.posBilingualText
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

public enum class TrainingOperatingMode { SOLO, TEAM }

public enum class TrainingPairingStage { IDLE, DISCOVERING, AWAITING_APPROVAL, CONNECTED }

public enum class TrainingTender { CASH, CARD }

public enum class TrainingOrderChannel { COUNTER_SALE, TABLE_ORDER, DELIVERY_ORDER }

public enum class TrainingKitchenStage { WAITING, PREPARING, READY, SERVED }

public enum class TrainingOrderStatus { ACTIVE, COMPLETED, REFUNDED }

public enum class TrainingReportRange { TODAY, WEEK, MONTH }

public enum class TrainingStaffRole { MANAGER, CASHIER, KITCHEN }

@Immutable
public data class TrainingPairedDevice(
    val id: String,
    val name: BilingualText,
    val isMaster: Boolean,
    val online: Boolean = true,
)

@Immutable
public data class TrainingPendingDevice(
    val id: String,
    val name: BilingualText,
    val matchCode: String,
)

@Immutable
public data class TrainingParkedTicket(
    val id: String,
    val number: Int,
    val lines: List<TrainingLine>,
) {
    val itemCount: Int get() = lines.sumOf { it.quantity }
    val total: Money
        get() = lines.fold(Money(lines.firstOrNull()?.product?.unitPrice?.currency ?: Currency.EGP, 0)) { sum, line ->
            sum + line.total
        }
}

@Immutable
public data class TrainingReceipt(
    val receiptNumber: Int,
    val orderId: DomainId,
    val lines: List<TrainingLine>,
    val total: Money,
    val tender: TrainingTender,
)

@Immutable
public data class TrainingOrder(
    val id: DomainId,
    val number: Int,
    val channel: TrainingOrderChannel,
    val lines: List<TrainingLine>,
    val kitchenStage: TrainingKitchenStage,
    val status: TrainingOrderStatus,
    val tender: TrainingTender = TrainingTender.CASH,
) {
    val total: Money
        get() = lines.fold(Money(lines.firstOrNull()?.product?.unitPrice?.currency ?: Currency.EGP, 0)) { sum, line ->
            sum + line.total
        }
}

@Immutable
public data class TrainingDrawerEvent(
    val id: Int,
    val summary: BilingualText,
    val amountDeltaMinor: Long? = null,
    val currency: Currency = Currency.EGP,
)

@Immutable
public data class TrainingSupplier(
    val id: String,
    val name: BilingualText,
)

@Immutable
public data class TrainingPurchaseOrder(
    val id: String,
    val number: Int,
    val supplierName: BilingualText,
    val productId: DomainId,
    val quantity: Int,
    val received: Boolean = false,
)

@Immutable
public data class TrainingStaffMember(
    val id: String,
    val name: BilingualText,
    val role: TrainingStaffRole,
)

@Immutable
public data class TrainingSandboxState(
    val storeName: BilingualText,
    val branchName: BilingualText,
    val masterLaunched: Boolean = true,
    val operatingMode: TrainingOperatingMode = TrainingOperatingMode.SOLO,
    val pairedDevices: List<TrainingPairedDevice> = emptyList(),
    val pairingStage: TrainingPairingStage = TrainingPairingStage.IDLE,
    val pendingPairingDevice: TrainingPendingDevice? = null,
    val products: List<TrainingProduct> = emptyList(),
    val parkedTickets: List<TrainingParkedTicket> = emptyList(),
    val orders: List<TrainingOrder> = emptyList(),
    val lastReceipt: TrainingReceipt? = null,
    val drawerShiftOpen: Boolean = true,
    val openingFloatMinor: Long = 50_000L,
    val cashReceivedMinor: Long = 124_000L,
    val cardReceivedMinor: Long = 68_500L,
    val cashPaidOutMinor: Long = 15_000L,
    val safeBalanceMinor: Long = 200_000L,
    val drawerEvents: List<TrainingDrawerEvent> = emptyList(),
    val suppliers: List<TrainingSupplier> = emptyList(),
    val purchaseOrders: List<TrainingPurchaseOrder> = emptyList(),
    val staff: List<TrainingStaffMember> = emptyList(),
    val reportRange: TrainingReportRange = TrainingReportRange.TODAY,
    val lastExportReportLabel: BilingualText? = null,
    val backgroundGraceMinutes: Int = 5,
    val introDismissed: Boolean = false,
    val nextOrderNumber: Int = 4,
    val nextTicketNumber: Int = 2,
    val nextDeviceNumber: Int = 2,
    val nextEventId: Int = 5,
    val nextProductSeq: Int = 13,
) {
    public val currency: Currency
        get() = products.firstOrNull()?.unitPrice?.currency ?: Currency.EGP

    public val expectedDrawerCashMinor: Long
        get() = if (drawerShiftOpen) {
            (openingFloatMinor + cashReceivedMinor - cashPaidOutMinor).coerceAtLeast(0L)
        } else {
            0L
        }

    public val grossSalesMinor: Long
        get() = orders
            .filter { it.status != TrainingOrderStatus.REFUNDED }
            .sumOf { it.total.minor }

    public val lowStockCount: Int
        get() = products.count { it.available <= 8 }
}

/**
 * 100% locally simulated, instant, self-contained in-memory engine for Guided Training / Practice Mode.
 *
 * Holds ZERO Room databases, OS Keystore/Keychain/DPAPI keys, Foreground Services, Desktop IPC
 * pipes, or UDP/mDNS sockets. Boots synchronously in <50ms with pre-seeded bilingual demo data
 * and supports simulated Master launch, simulated 250ms LAN pairing, Solo/Team mode switching,
 * cart checkout, hold/resume, kitchen bumps, refunds, drawer shifts/safes, stock/catalog edits,
 * purchasing, staff management, reports, and 1-tap reset.
 */
public class TrainingSandboxEngine {
    private val mutableState = MutableStateFlow(createInitialState())
    public val state: StateFlow<TrainingSandboxState> = mutableState.asStateFlow()

    public fun dismissIntro() {
        mutableState.update { it.copy(introDismissed = true) }
    }

    public fun reopenIntro() {
        mutableState.update { it.copy(introDismissed = false) }
    }

    public fun simulateMasterLaunch(customStoreName: String? = null) {
        val clean = customStoreName?.trim().orEmpty()
        mutableState.update { current ->
            val updatedStoreName = if (clean.isNotEmpty()) BilingualText(clean, clean) else current.storeName
            current.copy(
                storeName = updatedStoreName,
                masterLaunched = true,
            )
        }
    }

    public fun setOperatingMode(mode: TrainingOperatingMode) {
        mutableState.update { it.copy(operatingMode = mode) }
    }

    public fun toggleOperatingMode() {
        mutableState.update { current ->
            val next = if (current.operatingMode == TrainingOperatingMode.SOLO) {
                TrainingOperatingMode.TEAM
            } else {
                TrainingOperatingMode.SOLO
            }
            current.copy(operatingMode = next)
        }
    }

    public fun startSimulatedPairing() {
        mutableState.update { current ->
            current.copy(
                masterLaunched = true,
                operatingMode = TrainingOperatingMode.TEAM,
                pairingStage = TrainingPairingStage.DISCOVERING,
                pendingPairingDevice = null,
            )
        }
    }

    /** Completes the ~250ms simulated discovery pulse with a virtual Counter Tablet and 6-digit code. */
    public fun completeSimulatedDiscovery() {
        mutableState.update { current ->
            if (current.pairingStage != TrainingPairingStage.DISCOVERING) return@update current
            val num = current.nextDeviceNumber
            val deviceName = if (num == 2) {
                posBilingualText(
                    Res.string.pos_w19_trns_virtual_device_name_en,
                    Res.string.pos_w19_trns_virtual_device_name_ar,
                )
            } else {
                BilingualText(
                    en = posResolvedText(
                        AppLanguage.ENGLISH,
                        Res.string.pos_w19_trns_virtual_device_extra_en,
                        Res.string.pos_w19_trns_virtual_device_extra_ar,
                        num.toString(),
                    ),
                    ar = posResolvedText(
                        AppLanguage.ARABIC,
                        Res.string.pos_w19_trns_virtual_device_extra_en,
                        Res.string.pos_w19_trns_virtual_device_extra_ar,
                        AppLanguage.ARABIC.digits(num.toString()),
                    ),
                )
            }
            val codePrefix = (480 + num).toString().padStart(3, '0')
            val codeSuffix = (914 + num).toString().padStart(3, '0')
            current.copy(
                pairingStage = TrainingPairingStage.AWAITING_APPROVAL,
                pendingPairingDevice = TrainingPendingDevice(
                    id = "sim-device-$num",
                    name = deviceName,
                    matchCode = "$codePrefix-$codeSuffix",
                ),
            )
        }
    }

    public fun acceptSimulatedDevice(): Boolean {
        var accepted = false
        mutableState.update { current ->
            val pending = current.pendingPairingDevice ?: return@update current
            accepted = true
            val newDevice = TrainingPairedDevice(
                id = pending.id,
                name = pending.name,
                isMaster = false,
                online = true,
            )
            current.copy(
                operatingMode = TrainingOperatingMode.TEAM,
                pairedDevices = current.pairedDevices + newDevice,
                pairingStage = TrainingPairingStage.CONNECTED,
                pendingPairingDevice = null,
                nextDeviceNumber = current.nextDeviceNumber + 1,
            )
        }
        return accepted
    }

    public fun resetSimulatedPairing() {
        mutableState.update { current ->
            current.copy(
                pairingStage = TrainingPairingStage.IDLE,
                pendingPairingDevice = null,
            )
        }
    }

    public fun holdBasket(basket: TrainingBasket): TrainingParkedTicket? {
        if (basket.lines.isEmpty()) return null
        var created: TrainingParkedTicket? = null
        mutableState.update { current ->
            val ticket = TrainingParkedTicket(
                id = "sim-park-${current.nextTicketNumber}",
                number = current.nextTicketNumber,
                lines = basket.lines,
            )
            created = ticket
            current.copy(
                parkedTickets = listOf(ticket) + current.parkedTickets,
                nextTicketNumber = current.nextTicketNumber + 1,
            )
        }
        return created
    }

    public fun takeParkedTicket(ticketId: String): TrainingParkedTicket? {
        var taken: TrainingParkedTicket? = null
        mutableState.update { current ->
            val found = current.parkedTickets.firstOrNull { it.id == ticketId } ?: return@update current
            taken = found
            current.copy(parkedTickets = current.parkedTickets.filterNot { it.id == ticketId })
        }
        return taken
    }

    public fun discardParkedTicket(ticketId: String) {
        mutableState.update { current ->
            current.copy(parkedTickets = current.parkedTickets.filterNot { it.id == ticketId })
        }
    }

    public fun checkout(basket: TrainingBasket, tender: TrainingTender): TrainingReceipt? {
        if (basket.lines.isEmpty()) return null
        var receipt: TrainingReceipt? = null
        mutableState.update { current ->
            val orderNumber = current.nextOrderNumber
            val orderId = syntheticOrderId(orderNumber)
            val total = basket.total
            val newOrder = TrainingOrder(
                id = orderId,
                number = orderNumber,
                channel = TrainingOrderChannel.COUNTER_SALE,
                lines = basket.lines,
                kitchenStage = TrainingKitchenStage.READY,
                status = TrainingOrderStatus.COMPLETED,
                tender = tender,
            )
            val newReceipt = TrainingReceipt(
                receiptNumber = orderNumber,
                orderId = orderId,
                lines = basket.lines,
                total = total,
                tender = tender,
            )
            receipt = newReceipt

            val qtyByProduct = basket.lines.associate { it.product.id to it.quantity }
            val updatedProducts = current.products.map { product ->
                val sold = qtyByProduct[product.id] ?: 0
                if (sold > 0) product.copy(available = (product.available - sold).coerceAtLeast(0)) else product
            }

            val updatedCashReceived = if (tender == TrainingTender.CASH && current.drawerShiftOpen) {
                current.cashReceivedMinor + total.minor
            } else {
                current.cashReceivedMinor
            }
            val updatedCardReceived = if (tender == TrainingTender.CARD) {
                current.cardReceivedMinor + total.minor
            } else {
                current.cardReceivedMinor
            }
            val updatedEvents = if (tender == TrainingTender.CASH) {
                val saleSummary = BilingualText(
                    en = posResolvedText(
                        AppLanguage.ENGLISH,
                        Res.string.pos_w19_trns_drawer_evt_sale_en,
                        Res.string.pos_w19_trns_drawer_evt_sale_ar,
                        orderNumber.toString().padStart(3, '0'),
                    ),
                    ar = posResolvedText(
                        AppLanguage.ARABIC,
                        Res.string.pos_w19_trns_drawer_evt_sale_en,
                        Res.string.pos_w19_trns_drawer_evt_sale_ar,
                        AppLanguage.ARABIC.digits(orderNumber.toString().padStart(3, '0')),
                    ),
                )
                listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = saleSummary,
                        amountDeltaMinor = total.minor,
                        currency = total.currency,
                    ),
                ) + current.drawerEvents
            } else {
                current.drawerEvents
            }

            current.copy(
                products = updatedProducts,
                orders = listOf(newOrder) + current.orders,
                lastReceipt = newReceipt,
                cashReceivedMinor = updatedCashReceived,
                cardReceivedMinor = updatedCardReceived,
                drawerEvents = updatedEvents,
                nextOrderNumber = orderNumber + 1,
                nextEventId = if (tender == TrainingTender.CASH) current.nextEventId + 1 else current.nextEventId,
            )
        }
        return receipt
    }

    public fun clearLastReceipt() {
        mutableState.update { it.copy(lastReceipt = null) }
    }

    public fun bumpKitchenOrder(orderId: DomainId): TrainingKitchenStage? {
        var nextStage: TrainingKitchenStage? = null
        mutableState.update { current ->
            val updated = current.orders.map { order ->
                if (order.id != orderId || order.status == TrainingOrderStatus.REFUNDED) {
                    order
                } else {
                    val bumped = when (order.kitchenStage) {
                        TrainingKitchenStage.WAITING -> TrainingKitchenStage.PREPARING
                        TrainingKitchenStage.PREPARING -> TrainingKitchenStage.READY
                        TrainingKitchenStage.READY -> TrainingKitchenStage.SERVED
                        TrainingKitchenStage.SERVED -> TrainingKitchenStage.SERVED
                    }
                    nextStage = bumped
                    order.copy(kitchenStage = bumped)
                }
            }
            current.copy(orders = updated)
        }
        return nextStage
    }

    public fun refundOrder(orderId: DomainId): Boolean {
        var refunded = false
        mutableState.update { current ->
            val target = current.orders.firstOrNull { it.id == orderId } ?: return@update current
            if (target.status == TrainingOrderStatus.REFUNDED) return@update current
            refunded = true
            val refundAmount = target.total.minor
            val updatedOrders = current.orders.map {
                if (it.id == orderId) it.copy(status = TrainingOrderStatus.REFUNDED) else it
            }
            val refundSummary = BilingualText(
                en = posResolvedText(
                    AppLanguage.ENGLISH,
                    Res.string.pos_w19_trns_drawer_evt_refund_en,
                    Res.string.pos_w19_trns_drawer_evt_refund_ar,
                    target.number.toString().padStart(3, '0'),
                ),
                ar = posResolvedText(
                    AppLanguage.ARABIC,
                    Res.string.pos_w19_trns_drawer_evt_refund_en,
                    Res.string.pos_w19_trns_drawer_evt_refund_ar,
                    AppLanguage.ARABIC.digits(target.number.toString().padStart(3, '0')),
                ),
            )
            current.copy(
                orders = updatedOrders,
                cashPaidOutMinor = if (current.drawerShiftOpen) current.cashPaidOutMinor + refundAmount else current.cashPaidOutMinor,
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = refundSummary,
                        amountDeltaMinor = -refundAmount,
                        currency = target.total.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
        return refunded
    }

    public fun openShift(openingFloatMinor: Long = 50_000L) {
        mutableState.update { current ->
            val floatMinor = openingFloatMinor.coerceAtLeast(0L)
            current.copy(
                drawerShiftOpen = true,
                openingFloatMinor = floatMinor,
                cashReceivedMinor = 0L,
                cashPaidOutMinor = 0L,
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = posBilingualText(
                            Res.string.pos_w19_trns_drawer_evt_open_en,
                            Res.string.pos_w19_trns_drawer_evt_open_ar,
                        ),
                        amountDeltaMinor = floatMinor,
                        currency = current.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
    }

    public fun popDrawer() {
        mutableState.update { current ->
            current.copy(
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = posBilingualText(
                            Res.string.pos_w19_trns_drawer_evt_pop_en,
                            Res.string.pos_w19_trns_drawer_evt_pop_ar,
                        ),
                        amountDeltaMinor = null,
                        currency = current.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
    }

    public fun recordCashIn(amountMinor: Long = 10_000L) {
        if (amountMinor <= 0L) return
        mutableState.update { current ->
            if (!current.drawerShiftOpen) return@update current
            current.copy(
                cashReceivedMinor = current.cashReceivedMinor + amountMinor,
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = posBilingualText(
                            Res.string.pos_w19_trns_drawer_evt_in_en,
                            Res.string.pos_w19_trns_drawer_evt_in_ar,
                        ),
                        amountDeltaMinor = amountMinor,
                        currency = current.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
    }

    public fun recordCashOut(amountMinor: Long = 5_000L) {
        if (amountMinor <= 0L) return
        mutableState.update { current ->
            if (!current.drawerShiftOpen) return@update current
            current.copy(
                cashPaidOutMinor = current.cashPaidOutMinor + amountMinor,
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = posBilingualText(
                            Res.string.pos_w19_trns_drawer_evt_out_en,
                            Res.string.pos_w19_trns_drawer_evt_out_ar,
                        ),
                        amountDeltaMinor = -amountMinor,
                        currency = current.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
    }

    public fun recordSafeDrop(amountMinor: Long = 20_000L) {
        if (amountMinor <= 0L) return
        mutableState.update { current ->
            if (!current.drawerShiftOpen) return@update current
            val effective = amountMinor.coerceAtMost(current.expectedDrawerCashMinor)
            if (effective <= 0L) return@update current
            current.copy(
                cashPaidOutMinor = current.cashPaidOutMinor + effective,
                safeBalanceMinor = current.safeBalanceMinor + effective,
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = posBilingualText(
                            Res.string.pos_w19_trns_drawer_evt_safe_drop_en,
                            Res.string.pos_w19_trns_drawer_evt_safe_drop_ar,
                        ),
                        amountDeltaMinor = -effective,
                        currency = current.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
    }

    public fun withdrawFromSafe(amountMinor: Long = 20_000L) {
        if (amountMinor <= 0L) return
        mutableState.update { current ->
            val effective = amountMinor.coerceAtMost(current.safeBalanceMinor)
            if (effective <= 0L) return@update current
            current.copy(
                safeBalanceMinor = current.safeBalanceMinor - effective,
                cashReceivedMinor = if (current.drawerShiftOpen) current.cashReceivedMinor + effective else current.cashReceivedMinor,
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = posBilingualText(
                            Res.string.pos_w19_trns_drawer_evt_safe_withdraw_en,
                            Res.string.pos_w19_trns_drawer_evt_safe_withdraw_ar,
                        ),
                        amountDeltaMinor = effective,
                        currency = current.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
    }

    public fun closeShift(countedMinor: Long): Long {
        var varianceMinor = 0L
        mutableState.update { current ->
            if (!current.drawerShiftOpen) return@update current
            varianceMinor = countedMinor - current.expectedDrawerCashMinor
            val varianceMoney = Money(current.currency, varianceMinor)
            val closeSummary = BilingualText(
                en = posResolvedText(
                    AppLanguage.ENGLISH,
                    Res.string.pos_w19_trns_drawer_evt_close_en,
                    Res.string.pos_w19_trns_drawer_evt_close_ar,
                    AppLanguage.ENGLISH.money(varianceMoney),
                ),
                ar = posResolvedText(
                    AppLanguage.ARABIC,
                    Res.string.pos_w19_trns_drawer_evt_close_en,
                    Res.string.pos_w19_trns_drawer_evt_close_ar,
                    AppLanguage.ARABIC.money(varianceMoney),
                ),
            )
            current.copy(
                drawerShiftOpen = false,
                drawerEvents = listOf(
                    TrainingDrawerEvent(
                        id = current.nextEventId,
                        summary = closeSummary,
                        amountDeltaMinor = varianceMinor,
                        currency = current.currency,
                    ),
                ) + current.drawerEvents,
                nextEventId = current.nextEventId + 1,
            )
        }
        return varianceMinor
    }

    public fun quickStockIn(productId: DomainId, addedUnits: Int = 10): Boolean {
        if (addedUnits <= 0) return false
        var updatedAny = false
        mutableState.update { current ->
            val updated = current.products.map { product ->
                if (product.id == productId) {
                    updatedAny = true
                    product.copy(available = (product.available + addedUnits).coerceAtMost(9999))
                } else {
                    product
                }
            }
            current.copy(products = updated)
        }
        return updatedAny
    }

    public fun addProduct(
        name: String,
        priceMinor: Long,
        category: TrainingCategory = TrainingCategory.GROCERY,
        initialStock: Int = 20,
    ): TrainingProduct? {
        val clean = name.trim().take(120)
        if (clean.isEmpty() || priceMinor !in 0..100_000_000L) return null
        var created: TrainingProduct? = null
        mutableState.update { current ->
            val seq = current.nextProductSeq
            val product = TrainingProduct(
                id = DomainId("00000000-0000-4000-8000-${seq.toString().padStart(12, '0')}"),
                barcode = seq.toString().padStart(12, '0'),
                name = BilingualText(clean, clean),
                detail = posBilingualText(
                    Res.string.pos_w19_trns_sample_detail_en,
                    Res.string.pos_w19_trns_sample_detail_ar,
                ),
                category = category,
                unitPrice = Money(Currency.EGP, priceMinor),
                available = initialStock.coerceIn(0, 9999),
            )
            created = product
            current.copy(
                products = listOf(product) + current.products,
                nextProductSeq = seq + 1,
            )
        }
        return created
    }

    public fun addSupplier(name: String): TrainingSupplier? {
        val clean = name.trim().take(120)
        if (clean.isEmpty()) return null
        var created: TrainingSupplier? = null
        mutableState.update { current ->
            val supplier = TrainingSupplier(
                id = "sim-sup-${current.suppliers.size + 1}",
                name = BilingualText(clean, clean),
            )
            created = supplier
            current.copy(suppliers = listOf(supplier) + current.suppliers)
        }
        return created
    }

    public fun receivePurchaseOrder(poId: String): Boolean {
        var receivedAny = false
        mutableState.update { current ->
            val target = current.purchaseOrders.firstOrNull { it.id == poId && !it.received }
                ?: return@update current
            receivedAny = true
            val updatedOrders = current.purchaseOrders.map {
                if (it.id == poId) it.copy(received = true) else it
            }
            val updatedProducts = current.products.map { product ->
                if (product.id == target.productId) {
                    product.copy(available = (product.available + target.quantity).coerceAtMost(9999))
                } else {
                    product
                }
            }
            current.copy(
                purchaseOrders = updatedOrders,
                products = updatedProducts,
            )
        }
        return receivedAny
    }

    public fun addStaffMember(name: String, role: TrainingStaffRole = TrainingStaffRole.CASHIER): TrainingStaffMember? {
        val clean = name.trim().take(120)
        if (clean.isEmpty()) return null
        var created: TrainingStaffMember? = null
        mutableState.update { current ->
            val member = TrainingStaffMember(
                id = "sim-staff-${current.staff.size + 1}",
                name = BilingualText(clean, clean),
                role = role,
            )
            created = member
            current.copy(staff = current.staff + member)
        }
        return created
    }

    public fun setReportRange(range: TrainingReportRange) {
        mutableState.update { it.copy(reportRange = range) }
    }

    public fun simulateReportExport(reportTitle: BilingualText) {
        mutableState.update { it.copy(lastExportReportLabel = reportTitle) }
    }

    public fun setBackgroundGraceMinutes(minutes: Int) {
        mutableState.update { it.copy(backgroundGraceMinutes = minutes.coerceIn(1, 60)) }
    }

    public fun resetDemoData(keepIntroDismissed: Boolean = true) {
        mutableState.value = createInitialState(introDismissed = keepIntroDismissed)
    }

    private companion object {
        private fun syntheticOrderId(number: Int): DomainId =
            DomainId("00000000-0000-4000-8000-${(100 + number).toString().padStart(12, '0')}")

        private fun createInitialState(introDismissed: Boolean = false): TrainingSandboxState {
            val seedProducts = TrainingWorkspace.products
            val order1 = TrainingOrder(
                id = syntheticOrderId(1),
                number = 1,
                channel = TrainingOrderChannel.COUNTER_SALE,
                lines = listOf(
                    TrainingLine(seedProducts[0], 1), // Fresh milk 42.50
                    TrainingLine(seedProducts[1], 1), // Basmati rice 78.00
                ),
                kitchenStage = TrainingKitchenStage.SERVED,
                status = TrainingOrderStatus.COMPLETED,
                tender = TrainingTender.CASH,
            )
            val order2 = TrainingOrder(
                id = syntheticOrderId(2),
                number = 2,
                channel = TrainingOrderChannel.TABLE_ORDER,
                lines = listOf(
                    TrainingLine(seedProducts[6], 2), // Cappuccino x2
                    TrainingLine(seedProducts[4], 2), // Butter croissant x2
                ),
                kitchenStage = TrainingKitchenStage.WAITING,
                status = TrainingOrderStatus.ACTIVE,
                tender = TrainingTender.CARD,
            )
            val order3 = TrainingOrder(
                id = syntheticOrderId(3),
                number = 3,
                channel = TrainingOrderChannel.DELIVERY_ORDER,
                lines = listOf(
                    TrainingLine(seedProducts[8], 1), // Grilled chicken wrap
                    TrainingLine(seedProducts[9], 1), // Garden salad
                ),
                kitchenStage = TrainingKitchenStage.PREPARING,
                status = TrainingOrderStatus.ACTIVE,
                tender = TrainingTender.CASH,
            )
            val initialParked = TrainingParkedTicket(
                id = "sim-park-1",
                number = 1,
                lines = listOf(
                    TrainingLine(seedProducts[6], 1),
                    TrainingLine(seedProducts[7], 1),
                ),
            )
            val supplier1 = TrainingSupplier(
                id = "sim-sup-1",
                name = posBilingualText(Res.string.pos_w19_trns_supplier_1_en, Res.string.pos_w19_trns_supplier_1_ar),
            )
            val supplier2 = TrainingSupplier(
                id = "sim-sup-2",
                name = posBilingualText(Res.string.pos_w19_trns_supplier_2_en, Res.string.pos_w19_trns_supplier_2_ar),
            )
            val initialPo = TrainingPurchaseOrder(
                id = "sim-po-1",
                number = 101,
                supplierName = supplier1.name,
                productId = seedProducts[0].id,
                quantity = 12,
                received = false,
            )
            val initialEvents = listOf(
                TrainingDrawerEvent(
                    id = 3,
                    summary = posBilingualText(
                        Res.string.pos_w19_trns_drawer_evt_out_en,
                        Res.string.pos_w19_trns_drawer_evt_out_ar,
                    ),
                    amountDeltaMinor = -5_000L,
                ),
                TrainingDrawerEvent(
                    id = 2,
                    summary = posBilingualText(
                        Res.string.pos_w19_trns_drawer_evt_in_en,
                        Res.string.pos_w19_trns_drawer_evt_in_ar,
                    ),
                    amountDeltaMinor = 10_000L,
                ),
                TrainingDrawerEvent(
                    id = 1,
                    summary = posBilingualText(
                        Res.string.pos_w19_trns_drawer_evt_open_en,
                        Res.string.pos_w19_trns_drawer_evt_open_ar,
                    ),
                    amountDeltaMinor = 50_000L,
                ),
            )
            return TrainingSandboxState(
                storeName = posBilingualText(
                    Res.string.pos_w19_trns_company_name_en,
                    Res.string.pos_w19_trns_company_name_ar,
                ),
                branchName = posBilingualText(
                    Res.string.pos_w19_trns_branch_name_en,
                    Res.string.pos_w19_trns_branch_name_ar,
                ),
                masterLaunched = true,
                operatingMode = TrainingOperatingMode.SOLO,
                pairedDevices = listOf(
                    TrainingPairedDevice(
                        id = "sim-device-1",
                        name = posBilingualText(
                            Res.string.pos_w19_trns_primary_device_name_en,
                            Res.string.pos_w19_trns_primary_device_name_ar,
                        ),
                        isMaster = true,
                        online = true,
                    ),
                ),
                products = seedProducts,
                parkedTickets = listOf(initialParked),
                orders = listOf(order1, order2, order3),
                drawerShiftOpen = true,
                openingFloatMinor = 50_000L,
                cashReceivedMinor = 124_000L,
                cardReceivedMinor = 68_500L,
                cashPaidOutMinor = 15_000L,
                safeBalanceMinor = 200_000L,
                drawerEvents = initialEvents,
                suppliers = listOf(supplier1, supplier2),
                purchaseOrders = listOf(initialPo),
                staff = listOf(
                    TrainingStaffMember(
                        id = "sim-staff-1",
                        name = posBilingualText(
                            Res.string.pos_w19_trns_actor_name_en,
                            Res.string.pos_w19_trns_actor_name_ar,
                        ),
                        role = TrainingStaffRole.MANAGER,
                    ),
                    TrainingStaffMember(
                        id = "sim-staff-2",
                        name = posBilingualText(
                            Res.string.pos_w19_trns_staff_seed_1_en,
                            Res.string.pos_w19_trns_staff_seed_1_ar,
                        ),
                        role = TrainingStaffRole.CASHIER,
                    ),
                    TrainingStaffMember(
                        id = "sim-staff-3",
                        name = posBilingualText(
                            Res.string.pos_w19_trns_staff_seed_2_en,
                            Res.string.pos_w19_trns_staff_seed_2_ar,
                        ),
                        role = TrainingStaffRole.KITCHEN,
                    ),
                ),
                introDismissed = introDismissed,
            )
        }
    }
}
