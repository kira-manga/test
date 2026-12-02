package com.ukkera.pos.sales.store

import com.ukkera.pos.types.Money

/**
 * Pure bilingual (English + Arabic RTL) immutable document renderer (LF-UI-05, #184).
 * Uses Unicode LRI/PDI isolates (\u2066...\u2069) around document numbers, monetary amounts,
 * and IDs so mixed Arabic/LTR numbers and barcodes never reorder under RTL layout.
 */
public object LocalImmutableDocumentFormatter {
    private const val LRI: String = "\u2066"
    private const val PDI: String = "\u2069"

    private fun ltr(value: String): String = "$LRI$value$PDI"

    private fun formatMoney(m: Money): String {
        val sign = if (m.minor < 0L) "-" else ""
        val abs = kotlin.math.abs(m.minor)
        val whole = abs / 100L
        val frac = (abs % 100L).toString().padStart(2, '0')
        return ltr("$sign$whole.$frac ${m.currency.name}")
    }

    public fun formatEnglish(
        document: LocalImmutableDocumentViewV1,
        reprint: LocalDocumentReprintViewV1? = null,
    ): String = buildString {
        val banner = when (document.kind) {
            LocalDocumentKindV1.UNPAID_CHECK -> "UNPAID CHECK — NOT A PAID RECEIPT"
            LocalDocumentKindV1.PAID_RECEIPT -> "PAID RECEIPT"
            LocalDocumentKindV1.REFUND_DOCUMENT -> "REFUND DOCUMENT"
        }
        appendLine(banner)
        reprint?.let { appendLine("*** ${it.watermarkLabel} (Reason: ${it.reason}) ***") }
        appendLine("Document: ${document.documentNumber} (${document.documentId.value})")
        appendLine("Company: ${document.companyId.value} | Branch: ${document.branchId.value}")
        appendLine("Fiscal Status: ${document.fiscalStatus.name}")
        if (document.advertisedDiscount.minor > 0L) {
            appendLine("Before Discount: ${formatMoney(document.beforeDiscountPayable)}")
            appendLine("Advertised Discount: ${formatMoney(document.advertisedDiscount)}")
        }
        appendLine("Total: ${formatMoney(document.totalPayable)}")
        for (p in document.payments) {
            val cashDetail = p.cashReceived?.let { r ->
                " (Tendered: ${formatMoney(r)}, Change: ${formatMoney(p.changeGiven ?: Money(r.currency, 0L))})"
            }.orEmpty()
            appendLine("Payment [${p.tender.kind}]: ${formatMoney(p.amount)}$cashDetail")
        }
    }

    public fun formatArabicRtl(
        document: LocalImmutableDocumentViewV1,
        reprint: LocalDocumentReprintViewV1? = null,
    ): String = buildString {
        val banner = when (document.kind) {
            LocalDocumentKindV1.UNPAID_CHECK -> "فاتورة غير مدفوعة — ليست إيصال سداد"
            LocalDocumentKindV1.PAID_RECEIPT -> "إيصال بيع مدفوع"
            LocalDocumentKindV1.REFUND_DOCUMENT -> "مستند استرداد مبلغ"
        }
        appendLine(banner)
        reprint?.let { appendLine("*** نسخة / إعادة طباعة #${ltr(it.reprintSequence.toString())} ***") }
        appendLine("رقم المستند: ${ltr(document.documentNumber)} (${ltr(document.documentId.value)})")
        appendLine("الحالة الضريبية: ${when (document.fiscalStatus) {
            LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY -> "محلي فقط — غير مرسل للضرائب"
            LocalDocumentFiscalStatusV1.QUEUED_FOR_FISCAL -> "في انتظار الإرسال الضريبي"
            LocalDocumentFiscalStatusV1.FISCAL_CONFIRMED -> "معتمد ضريبيًا"
        }}")
        appendLine("الإجمالي: ${formatMoney(document.totalPayable)}")
        for (p in document.payments) {
            val cashDetail = p.cashReceived?.let { r ->
                " (المدفوع نقدًا: ${formatMoney(r)}، الباقي: ${formatMoney(p.changeGiven ?: Money(r.currency, 0L))})"
            }.orEmpty()
            appendLine("الدفع (${ltr(p.tender.kind)}): ${formatMoney(p.amount)}$cashDetail")
        }
    }
}
