package com.ukkera.pos.app.peripherals

import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.posLocalText
import com.ukkera.pos.app.ui.posResolvedText

/** Non-blocking hardware feedback shown to operators after a live receipt print or drawer kick. */
sealed interface LocalReceiptDispatchStatus {
    val message: LocalText
    val caution: Boolean
    val drawerKicked: Boolean get() = false

    data class Dispatched(
        override val message: LocalText,
        override val drawerKicked: Boolean = false,
    ) : LocalReceiptDispatchStatus {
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
    val currency: Currency? = null,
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

    private val ISO_INSTANT_PREFIX = Regex("^(\\d{4}-\\d{2}-\\d{2})[Tt ](\\d{2}:\\d{2}:\\d{2})(?:\\.\\d+)?(?:[Zz])?$")

    internal fun formatReceiptTimestamp(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return EscPosReceiptBuilderV1.formatReceiptUtcTimestamp()
        val iso = ISO_INSTANT_PREFIX.matchEntire(trimmed)
        return if (iso != null) "${iso.groupValues[1]} ${iso.groupValues[2]} UTC" else trimmed
    }

    private fun zeroTotalFallback(currency: Currency?): String {
        if (currency == null) return "0.00"
        val zeros = if (currency.fractionDigits > 0) "." + "0".repeat(currency.fractionDigits) else ""
        return "0$zeros ${currency.name}"
    }

    private fun containsArabicScript(text: String): Boolean =
        text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\u08A0'..'\u08FF' }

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
        val resolvedTotal = summary.totalText.trim().ifBlank { zeroTotalFallback(summary.currency) }
        val resolvedSubtotal = summary.subtotalText.trim().ifBlank { resolvedTotal }
        val resolvedBranchEn = summary.branchNameEn.trim().ifBlank { "Ukkera POS" }.take(128)
        val resolvedBranchAr = summary.branchNameAr?.trim()?.takeIf { it.isNotBlank() }?.take(128)
            ?: resolvedBranchEn.takeIf(::containsArabicScript)
        return LocalReceiptPrintDocument(
            branchNameEn = resolvedBranchEn,
            branchNameAr = resolvedBranchAr,
            receiptNumber = summary.receiptNumber.ifBlank { shortReceiptNumber(summary.saleId, summary.orderId) }.take(64),
            timestampUtc = formatReceiptTimestamp(summary.timestampUtc),
            cashierName = summary.cashierName.ifBlank { "Cashier" }.take(64),
            lines = summary.lines.ifEmpty {
                listOf(
                    LocalReceiptLineItem(
                        nameEn = "Committed Sale",
                        nameAr = "فاتورة بيع مثبتة",
                        quantityText = "1",
                        amountText = resolvedTotal,
                    ),
                )
            }.take(500),
            subtotalText = resolvedSubtotal,
            taxText = summary.taxText?.takeIf { it.isNotBlank() },
            totalText = resolvedTotal,
            paidText = summary.paidText?.takeIf { it.isNotBlank() },
            changeText = summary.changeText?.takeIf { it.isNotBlank() },
            isReprint = isReprint,
            reprintSequence = effectiveReprintSeq,
            footerNoteEn = if (isReprint) "DUPLICATE COPY - THANK YOU" else "THANK YOU FOR SHOPPING WITH US",
            footerNoteAr = if (isReprint) "نسخة مكررة - شكرًا لتعاملكم معنا" else "شكرًا لتعاملكم معنا",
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
        branchNameAr: String? = null,
        language: AppLanguage = AppLanguage.ENGLISH,
        currency: Currency? = null,
    ): LocalSaleReceiptSummary {
        fun findValue(vararg keywords: String): String? = record.values.firstOrNull { entry ->
            val en = entry.label.english.lowercase()
            keywords.any { kw -> en.contains(kw) }
        }?.value?.let { localValue ->
            language.text(localValue).trim().ifBlank { localValue.english.trim() }
        }?.takeIf { it.isNotBlank() }

        val total = totalOverride?.takeIf { it.isNotBlank() }
            ?: findValue("payable", "total", "gross", "amount")
            ?: zeroTotalFallback(currency)
        val tax = findValue("tax")
        val subtotal = findValue("subtotal", "net") ?: total
        val rawTimestamp = record.values.firstOrNull { entry ->
            val en = entry.label.english.lowercase()
            listOf("recorded at", "finalized", "occurred", "time").any { kw -> en.contains(kw) }
        }?.value?.english?.trim()?.takeIf { it.isNotBlank() }
        val timestamp = formatReceiptTimestamp(rawTimestamp)
        val saleId = if (record.reference.kind.name == "SALE") record.reference.id else null
        val orderId = orderIdOverride ?: if (record.reference.kind.name == "ORDER") record.reference.id else record.reference.parentId
        val branch = branchName?.trim()?.takeIf { it.isNotBlank() } ?: "Ukkera POS"
        val resolvedBranchAr = branchNameAr?.trim()?.takeIf { it.isNotBlank() }
            ?: branch.takeIf(::containsArabicScript)
        return LocalSaleReceiptSummary(
            saleId = saleId,
            orderId = orderId,
            receiptNumber = shortReceiptNumber(saleId, orderId),
            branchNameEn = branch,
            branchNameAr = resolvedBranchAr,
            cashierName = cashierName?.trim()?.takeIf { it.isNotBlank() } ?: "Cashier",
            timestampUtc = timestamp,
            lines = fallbackLines,
            subtotalText = subtotal,
            taxText = tax,
            totalText = total,
            paymentMethodCode = paymentMethodCode,
            paidText = paidText ?: findValue("paid", "tendered", "collected"),
            changeText = changeText ?: findValue("change"),
            currency = currency,
        )
    }

    private fun localizedUncertainCause(cause: LocalPeripheralUncertainCause): LocalText = when (cause) {
        LocalPeripheralUncertainCause.PAPER_OUT -> posLocalText(
            Res.string.pos_register_printer_cause_paper_out_en,
            Res.string.pos_register_printer_cause_paper_out_ar,
        )
        LocalPeripheralUncertainCause.CUTTER_FAULT -> posLocalText(
            Res.string.pos_register_printer_cause_cutter_fault_en,
            Res.string.pos_register_printer_cause_cutter_fault_ar,
        )
        LocalPeripheralUncertainCause.DISCONNECTED -> posLocalText(
            Res.string.pos_register_printer_cause_disconnected_en,
            Res.string.pos_register_printer_cause_disconnected_ar,
        )
        LocalPeripheralUncertainCause.LOST_RESPONSE -> posLocalText(
            Res.string.pos_register_printer_cause_lost_response_en,
            Res.string.pos_register_printer_cause_lost_response_ar,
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
                posLocalText(Res.string.pos_register_no_receipt_printer_configured_on_thi_en, Res.string.pos_register_no_receipt_printer_configured_on_thi_ar),
            )
        }
        val doc = buildSaleReceiptDocument(summary, config, isReprint = isReprint, reprintSequence = reprintSequence)
        val result = try {
            gateway.printReceipt(doc)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn(
                component = "PeripheralPrinter",
                event = "receipt_print_exception",
                message = "Receipt print transport exception",
                fields = mapOf("isReprint" to isReprint, "reprintSeq" to doc.reprintSequence),
                error = failure,
            )
            return LocalReceiptDispatchStatus.HardwareFault(
                posLocalText(
                    Res.string.pos_register_could_not_print_receipt_localized_en,
                    Res.string.pos_register_could_not_print_receipt_localized_ar,
                ),
            )
        }
        return when (result) {
            is LocalPeripheralActionResult.Acknowledged -> {
                PosDiag.info(
                    component = "PeripheralPrinter",
                    event = "receipt_dispatched",
                    message = result.transportSummary,
                    fields = mapOf(
                        "bytesTransferred" to result.bytesTransferred,
                        "isReprint" to isReprint,
                        "reprintSeq" to doc.reprintSequence,
                        "drawerKicked" to doc.kickDrawerOnPrint,
                    ),
                )
                LocalReceiptDispatchStatus.Dispatched(
                    message = if (doc.kickDrawerOnPrint) {
                        posLocalText(
                            Res.string.pos_w19_adm_hw_receipt_printed_drawer_en,
                            Res.string.pos_w19_adm_hw_receipt_printed_drawer_ar,
                        )
                    } else if (isReprint) {
                        LocalText(
                            english = posResolvedText(
                                AppLanguage.ENGLISH,
                                Res.string.pos_w19_adm_hw_receipt_reprint_sent_en,
                                Res.string.pos_w19_adm_hw_receipt_reprint_sent_ar,
                                doc.reprintSequence.toString(),
                            ),
                            arabic = posResolvedText(
                                AppLanguage.ARABIC,
                                Res.string.pos_w19_adm_hw_receipt_reprint_sent_en,
                                Res.string.pos_w19_adm_hw_receipt_reprint_sent_ar,
                                AppLanguage.ARABIC.digits(doc.reprintSequence.toString()),
                            ),
                        )
                    } else {
                        posLocalText(
                            Res.string.pos_w19_adm_hw_receipt_sent_en,
                            Res.string.pos_w19_adm_hw_receipt_sent_ar,
                        )
                    },
                    drawerKicked = doc.kickDrawerOnPrint,
                )
            }
            is LocalPeripheralActionResult.Uncertain -> {
                PosDiag.warn(
                    component = "PeripheralPrinter",
                    event = "receipt_print_uncertain",
                    message = result.detail,
                    fields = mapOf("cause" to result.cause.name, "isReprint" to isReprint),
                )
                val causeText = localizedUncertainCause(result.cause)
                LocalReceiptDispatchStatus.HardwareFault(
                    LocalText(
                        english = posResolvedText(
                            AppLanguage.ENGLISH,
                            Res.string.pos_register_printer_status_uncertain_localized_en,
                            Res.string.pos_register_printer_status_uncertain_localized_ar,
                            causeText.english,
                        ),
                        arabic = posResolvedText(
                            AppLanguage.ARABIC,
                            Res.string.pos_register_printer_status_uncertain_localized_en,
                            Res.string.pos_register_printer_status_uncertain_localized_ar,
                            causeText.arabic,
                        ),
                    ),
                )
            }
            is LocalPeripheralActionResult.FailedBeforeDispatch -> {
                PosDiag.warn(
                    component = "PeripheralPrinter",
                    event = "receipt_print_failed_before_dispatch",
                    message = result.reason,
                    fields = mapOf("isReprint" to isReprint),
                )
                LocalReceiptDispatchStatus.HardwareFault(
                    posLocalText(
                        Res.string.pos_register_could_not_print_receipt_localized_en,
                        Res.string.pos_register_could_not_print_receipt_localized_ar,
                    ),
                )
            }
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
                posLocalText(Res.string.pos_register_rj_11_cash_drawer_kick_is_not_enable_en, Res.string.pos_register_rj_11_cash_drawer_kick_is_not_enable_ar),
            )
        }
        val result = try {
            gateway.kickCashDrawer(purpose)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn(
                component = "PeripheralPrinter",
                event = "drawer_kick_exception",
                message = "Cash drawer kick transport exception",
                error = failure,
            )
            return LocalReceiptDispatchStatus.HardwareFault(
                posLocalText(
                    Res.string.pos_register_could_not_open_cash_drawer_localized_en,
                    Res.string.pos_register_could_not_open_cash_drawer_localized_ar,
                ),
            )
        }
        return when (result) {
            is LocalPeripheralActionResult.Acknowledged -> {
                PosDiag.info(
                    component = "PeripheralPrinter",
                    event = "drawer_kicked",
                    message = result.transportSummary,
                    fields = mapOf("bytesTransferred" to result.bytesTransferred),
                )
                LocalReceiptDispatchStatus.Dispatched(
                    message = posLocalText(
                        Res.string.pos_w19_adm_hw_drawer_opened_en,
                        Res.string.pos_w19_adm_hw_drawer_opened_ar,
                    ),
                    drawerKicked = true,
                )
            }
            is LocalPeripheralActionResult.Uncertain -> {
                PosDiag.warn(
                    component = "PeripheralPrinter",
                    event = "drawer_kick_uncertain",
                    message = result.detail,
                    fields = mapOf("cause" to result.cause.name),
                )
                val causeText = localizedUncertainCause(result.cause)
                LocalReceiptDispatchStatus.HardwareFault(
                    LocalText(
                        english = posResolvedText(
                            AppLanguage.ENGLISH,
                            Res.string.pos_register_cash_drawer_pulse_uncertain_localized_en,
                            Res.string.pos_register_cash_drawer_pulse_uncertain_localized_ar,
                            causeText.english,
                        ),
                        arabic = posResolvedText(
                            AppLanguage.ARABIC,
                            Res.string.pos_register_cash_drawer_pulse_uncertain_localized_en,
                            Res.string.pos_register_cash_drawer_pulse_uncertain_localized_ar,
                            causeText.arabic,
                        ),
                    ),
                )
            }
            is LocalPeripheralActionResult.FailedBeforeDispatch -> {
                PosDiag.warn(
                    component = "PeripheralPrinter",
                    event = "drawer_kick_failed_before_dispatch",
                    message = result.reason,
                )
                LocalReceiptDispatchStatus.HardwareFault(
                    posLocalText(
                        Res.string.pos_register_could_not_open_cash_drawer_localized_en,
                        Res.string.pos_register_could_not_open_cash_drawer_localized_ar,
                    ),
                )
            }
        }
    }
}
