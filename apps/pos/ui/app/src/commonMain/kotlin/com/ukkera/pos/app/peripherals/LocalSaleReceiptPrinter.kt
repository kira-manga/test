package com.ukkera.pos.app.peripherals

import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock

/** Non-blocking hardware feedback shown to operators after a live receipt print or drawer kick. */
sealed interface LocalReceiptDispatchStatus {
    val message: LocalText
    val caution: Boolean

    data class Dispatched(override val message: LocalText) : LocalReceiptDispatchStatus {
        override val caution: Boolean = false
    }

    data class NotConfigured(override val message: LocalText) : LocalReceiptDispatchStatus {
        override val caution: Boolean = false
    }

    data class HardwareFault(override val message: LocalText) : LocalReceiptDispatchStatus {
        override val caution: Boolean = true
    }
}

/** Immutable snapshot of a committed sale used for initial print and marked reprints. */
data class LocalSaleReceiptSummary(
    val saleId: DomainId?,
    val orderId: DomainId?,
    val receiptNumber: String,
    val branchNameEn: String,
    val branchNameAr: String? = null,
    val cashierName: String,
    val timestampUtc: String,
    val lines: List<LocalReceiptLineItem>,
    val subtotalText: String,
    val taxText: String? = null,
    val totalText: String,
    val paymentMethodCode: String = "CASH",
    val paidText: String? = null,
    val changeText: String? = null,
)

/**
 * Wires committed sales and operator cash-drawer actions to the station's [LocalPeripheralHardwareGateway].
 *
 * Security & custody invariant: peripheral dispatch never mutates committed sales, refunds, or cash
 * ledgers. Cash-drawer kick is strictly suppressed on reprints and non-cash card/external tenders.
 */
object LocalSaleReceiptPrinter {
    fun shortReceiptNumber(saleId: DomainId?, orderId: DomainId?): String {
        val raw = (saleId ?: orderId)?.value ?: return "SALE"
        return "RCP-" + raw.take(8).uppercase()
    }

    fun buildSaleReceiptDocument(
        summary: LocalSaleReceiptSummary,
        config: LocalPeripheralStationConfig,
        isReprint: Boolean,
        reprintSequence: Int,
    ): LocalReceiptPrintDocument {
        val isCash = summary.paymentMethodCode.equals("CASH", ignoreCase = true)
        val shouldKickDrawer = !isReprint && isCash && config.printerEnabled && config.drawerEnabled &&
            config.printerProtocol != LocalPrinterTransportProtocol.LAN_KITCHEN_KDS
        val effectiveReprintSeq = if (isReprint) reprintSequence.coerceAtLeast(1) else 0
        return LocalReceiptPrintDocument(
            branchNameEn = summary.branchNameEn.ifBlank { "Ukkera POS" }.take(128),
            branchNameAr = summary.branchNameAr?.takeIf { it.isNotBlank() }?.take(128),
            receiptNumber = summary.receiptNumber.ifBlank { shortReceiptNumber(summary.saleId, summary.orderId) }.take(64),
            timestampUtc = summary.timestampUtc.ifBlank { UtcInstant(Clock.System.now()).canonicalString() },
            cashierName = summary.cashierName.ifBlank { "Cashier" }.take(64),
            lines = summary.lines.ifEmpty {
                listOf(
                    LocalReceiptLineItem(
                        nameEn = "Committed Sale",
                        nameAr = "فاتورة بيع مثبتة",
                        quantityText = "1",
                        amountText = summary.totalText,
                    ),
                )
            }.take(500),
            subtotalText = summary.subtotalText.ifBlank { summary.totalText },
            taxText = summary.taxText?.takeIf { it.isNotBlank() },
            totalText = summary.totalText.ifBlank { "0.00 EGP" },
            paidText = summary.paidText?.takeIf { it.isNotBlank() },
            changeText = summary.changeText?.takeIf { it.isNotBlank() },
            isReprint = isReprint,
            reprintSequence = effectiveReprintSeq,
            footerNoteEn = if (isReprint) "DUPLICATE COPY — THANK YOU" else "THANK YOU FOR SHOPPING WITH US",
            footerNoteAr = if (isReprint) "نسخة مكررة — شكرًا لتعاملكم معنا" else "شكرًا لتعاملكم معنا",
            kickDrawerOnPrint = shouldKickDrawer,
        )
    }

    fun buildReceiptSummaryFromRecord(
        record: LocalRecord,
        branchName: String?,
        cashierName: String?,
        fallbackLines: List<LocalReceiptLineItem> = emptyList(),
        paymentMethodCode: String = "CASH",
        paidText: String? = null,
        changeText: String? = null,
        orderIdOverride: DomainId? = null,
        totalOverride: String? = null,
    ): LocalSaleReceiptSummary {
        fun findValue(vararg keywords: String): String? = record.values.firstOrNull { entry ->
            val en = entry.label.english.lowercase()
            keywords.any { kw -> en.contains(kw) }
        }?.value?.english?.trim()?.takeIf { it.isNotBlank() }

        val total = totalOverride?.takeIf { it.isNotBlank() }
            ?: findValue("payable", "total", "gross", "amount")
            ?: "—"
        val tax = findValue("tax")
        val subtotal = findValue("subtotal", "net") ?: total
        val timestamp = findValue("recorded at", "finalized", "occurred", "time")
            ?: UtcInstant(Clock.System.now()).canonicalString()
        val saleId = if (record.reference.kind.name == "SALE") record.reference.id else null
        val orderId = orderIdOverride ?: if (record.reference.kind.name == "ORDER") record.reference.id else record.reference.parentId
        val branch = branchName?.trim()?.takeIf { it.isNotBlank() } ?: "Ukkera POS"
        return LocalSaleReceiptSummary(
            saleId = saleId,
            orderId = orderId,
            receiptNumber = shortReceiptNumber(saleId, orderId),
            branchNameEn = branch,
            branchNameAr = null,
            cashierName = cashierName?.trim()?.takeIf { it.isNotBlank() } ?: "Cashier",
            timestampUtc = timestamp,
            lines = fallbackLines,
            subtotalText = subtotal,
            taxText = tax,
            totalText = total,
            paymentMethodCode = paymentMethodCode,
            paidText = paidText ?: findValue("paid", "tendered", "collected"),
            changeText = changeText ?: findValue("change"),
        )
    }

    suspend fun dispatchSaleReceipt(
        gateway: LocalPeripheralHardwareGateway,
        summary: LocalSaleReceiptSummary,
        isReprint: Boolean,
        reprintSequence: Int = 0,
    ): LocalReceiptDispatchStatus {
        val config = gateway.config.value
        if (!config.printerEnabled) {
            return LocalReceiptDispatchStatus.NotConfigured(
                LocalText(
                    "No receipt printer configured on this station — sale is saved safely. Enable a printer under Devices to print receipts.",
                    "لم تُضبط طابعة إيصالات على هذه المحطة — تم حفظ البيع بأمان. فعّل الطابعة من قسم الأجهزة لطباعة الإيصالات.",
                ),
            )
        }
        val doc = buildSaleReceiptDocument(summary, config, isReprint = isReprint, reprintSequence = reprintSequence)
        val result = try {
            gateway.printReceipt(doc)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            LocalPeripheralActionResult.FailedBeforeDispatch(failure.message ?: "Printer transport error")
        }
        return when (result) {
            is LocalPeripheralActionResult.Acknowledged -> LocalReceiptDispatchStatus.Dispatched(
                if (doc.kickDrawerOnPrint) {
                    LocalText(
                        "Receipt printed & cash drawer opened (${result.transportSummary}).",
                        "تمت طباعة الإيصال وفتح درج النقدية (${result.transportSummary}).",
                    )
                } else if (isReprint) {
                    LocalText(
                        "Marked reprint #${doc.reprintSequence} sent to printer (${result.transportSummary}).",
                        "أُرسلت النسخة المطبوعة رقم #${doc.reprintSequence} إلى الطابعة (${result.transportSummary}).",
                    )
                } else {
                    LocalText(
                        "Receipt sent to printer (${result.transportSummary}).",
                        "تم إرسال الإيصال إلى الطابعة (${result.transportSummary}).",
                    )
                },
            )
            is LocalPeripheralActionResult.Uncertain -> LocalReceiptDispatchStatus.HardwareFault(
                LocalText(
                    "Printer status uncertain (${result.cause.name}): ${result.detail}. Sale is saved safely — check printer before reprinting.",
                    "حالة الطابعة غير مؤكدة (${result.cause.name}): ${result.detail}. البيع محفوظ بأمان — افحص الطابعة قبل إعادة الطباعة.",
                ),
            )
            is LocalPeripheralActionResult.FailedBeforeDispatch -> LocalReceiptDispatchStatus.HardwareFault(
                LocalText(
                    "Could not print receipt (${result.reason}). Sale is saved safely — tap Reprint once the printer is ready.",
                    "تعذرت طباعة الإيصال (${result.reason}). البيع محفوظ بأمان — اضغط إعادة الطباعة عند جاهزية الطابعة.",
                ),
            )
        }
    }

    suspend fun dispatchDrawerKick(
        gateway: LocalPeripheralHardwareGateway,
        purpose: String,
    ): LocalReceiptDispatchStatus {
        val config = gateway.config.value
        if (!config.printerEnabled || !config.drawerEnabled ||
            config.printerProtocol == LocalPrinterTransportProtocol.LAN_KITCHEN_KDS) {
            return LocalReceiptDispatchStatus.NotConfigured(
                LocalText(
                    "RJ-11 cash drawer kick is not enabled on this station. Configure a receipt printer & drawer under Devices.",
                    "فتح درج النقدية RJ-11 غير مفعّل على هذه المحطة. اضبط طابعة إيصالات ودرجًا من قسم الأجهزة.",
                ),
            )
        }
        val result = try {
            gateway.kickCashDrawer(purpose)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            LocalPeripheralActionResult.FailedBeforeDispatch(failure.message ?: "Drawer kick transport error")
        }
        return when (result) {
            is LocalPeripheralActionResult.Acknowledged -> LocalReceiptDispatchStatus.Dispatched(
                LocalText(
                    "Cash drawer opened (${result.transportSummary}).",
                    "تم فتح درج النقدية (${result.transportSummary}).",
                ),
            )
            is LocalPeripheralActionResult.Uncertain -> LocalReceiptDispatchStatus.HardwareFault(
                LocalText(
                    "Cash drawer pulse uncertain (${result.cause.name}): ${result.detail}.",
                    "نبضة فتح الدرج غير مؤكدة (${result.cause.name}): ${result.detail}.",
                ),
            )
            is LocalPeripheralActionResult.FailedBeforeDispatch -> LocalReceiptDispatchStatus.HardwareFault(
                LocalText(
                    "Could not open cash drawer (${result.reason}).",
                    "تعذر فتح درج النقدية (${result.reason}).",
                ),
            )
        }
    }
}
