package com.ukkera.pos.sales.store

import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity

/**
 * Pure bilingual (English + Arabic RTL) immutable document renderer (LF-UI-05, #184).
 * Uses Unicode LRI/PDI isolates (\u2066...\u2069) around document numbers, monetary amounts,
 * quantities, and IDs so mixed Arabic/LTR numbers and barcodes never reorder under RTL layout.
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

    private fun formatQuantity(q: Quantity): String {
        if (q.scale <= 0) return ltr(q.scaled.toString())
        val sign = if (q.scaled < 0L) "-" else ""
        val abs = kotlin.math.abs(q.scaled)
        var factor = 1L
        repeat(q.scale) { factor *= 10L }
        val whole = abs / factor
        val frac = (abs % factor).toString().padStart(q.scale, '0')
        return ltr("$sign$whole.$frac")
    }

    private fun resolveLineTerms(
        document: LocalImmutableDocumentViewV1,
        line: LocalImmutableDocumentLineV1,
    ): LocalImmutableDocumentLineTermsV1? =
        line.terms ?: line.termsIndex?.let { document.termsCatalog.getOrNull(it) }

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
        appendLine("Creator: ${document.originalCreatorId.value}")
        document.collectorId?.let { appendLine("Collector: ${it.value}") }
        document.cashSessionId?.let { appendLine("Cash Session: ${it.value}") }
        appendLine("Fiscal Status: ${document.fiscalStatus.name}")
        if (document.totalLineCount > document.lines.size && document.lines.isNotEmpty()) {
            val fromLine = document.lineOffset + 1
            val toLine = document.lineOffset + document.lines.size
            appendLine("Lines $fromLine-$toLine of ${document.totalLineCount}:")
        }
        for (line in document.lines) {
            val itemLabel = buildList {
                line.productNameEnglish?.takeIf { it.isNotBlank() && it != line.itemNameEnglish }?.let { add(it) }
                line.itemNameEnglish?.takeIf { it.isNotBlank() }?.let { add(it) }
                line.itemCode?.takeIf { it.isNotBlank() }?.let { add("[$it]") }
            }.joinToString(" ").ifBlank { line.portionId.value }
            val unitSuffix = line.unitCode?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
            appendLine("Line ${line.portionId.value} — $itemLabel: qty ${formatQuantity(line.quantity)}$unitSuffix = ${formatMoney(line.payable)}")
            if (line.variants.isNotEmpty()) {
                val variantText = line.variants.joinToString(", ") { "${it.axis}=${it.value}" }
                appendLine("  Variant: $variantText")
            }
            line.choiceId?.let { appendLine("  Choice: ${it.value}") }
            if (line.modifiers.isNotEmpty()) {
                appendLine("  Modifiers: ${line.modifiers.joinToString(", ")}")
            }
            line.itemNote?.takeIf { it.isNotBlank() }?.let { appendLine("  Note: $it") }
            resolveLineTerms(document, line)?.let { terms ->
                if (terms.state == LocalSalesReturnPromiseStateV2.SIGNED_PRESENT.name) {
                    val category = terms.categoryCode?.let { " [$it]" }.orEmpty()
                    val termsBody = terms.englishTerms?.takeIf { it.isNotBlank() }
                        ?: terms.arabicTerms?.takeIf { it.isNotBlank() }
                        ?: terms.policyId?.value.orEmpty()
                    appendLine("  Terms$category: $termsBody")
                    val windows = buildList {
                        terms.changeOfMindReceiptWindowDays?.let { add("Change-of-mind: ${it}d") }
                        terms.defectiveReceiptWindowDays?.let { add("Defective: ${it}d") }
                        terms.defectiveResolutionDays?.let { add("Resolution: ${it}d") }
                    }
                    if (windows.isNotEmpty()) {
                        appendLine("  Terms Windows: ${windows.joinToString(" | ")}")
                    }
                } else {
                    appendLine("  Terms: No signed return policy at sale")
                }
            }
        }
        for (component in document.components) {
            appendLine("Component [${component.kind}] ${component.key}: ${formatMoney(component.amount)}")
        }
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
        reprint?.let { appendLine("*** نسخة / إعادة طباعة #${ltr(it.reprintSequence.toString())} (${it.reason}) ***") }
        appendLine("رقم المستند: ${ltr(document.documentNumber)} (${ltr(document.documentId.value)})")
        appendLine("الشركة: ${ltr(document.companyId.value)} | الفرع: ${ltr(document.branchId.value)}")
        appendLine("المنشئ الأصلي: ${ltr(document.originalCreatorId.value)}")
        document.collectorId?.let { appendLine("المحصّل: ${ltr(it.value)}") }
        document.cashSessionId?.let { appendLine("جلسة الصندوق: ${ltr(it.value)}") }
        appendLine("الحالة الضريبية: ${when (document.fiscalStatus) {
            LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY -> "محلي فقط — غير مرسل للضرائب"
            LocalDocumentFiscalStatusV1.QUEUED_FOR_FISCAL -> "في انتظار الإرسال الضريبي"
            LocalDocumentFiscalStatusV1.FISCAL_CONFIRMED -> "معتمد ضريبيًا"
        }}")
        if (document.totalLineCount > document.lines.size && document.lines.isNotEmpty()) {
            val fromLine = document.lineOffset + 1
            val toLine = document.lineOffset + document.lines.size
            appendLine("البنود ${ltr("$fromLine-$toLine")} من ${ltr("${document.totalLineCount}")}:")
        }
        for (line in document.lines) {
            val itemLabel = buildList {
                line.productNameArabic?.takeIf { it.isNotBlank() && it != line.itemNameArabic }?.let { add(it) }
                (line.itemNameArabic?.takeIf { it.isNotBlank() } ?: line.itemNameEnglish?.takeIf { it.isNotBlank() })?.let { add(it) }
                line.itemCode?.takeIf { it.isNotBlank() }?.let { add("[${ltr(it)}]") }
            }.joinToString(" ").ifBlank { ltr(line.portionId.value) }
            val unitSuffix = line.unitCode?.takeIf { it.isNotBlank() }?.let { " ${ltr(it)}" }.orEmpty()
            appendLine("بند ${ltr(line.portionId.value)} — $itemLabel: الكمية ${formatQuantity(line.quantity)}$unitSuffix = ${formatMoney(line.payable)}")
            if (line.variants.isNotEmpty()) {
                val variantText = line.variants.joinToString("، ") { "${ltr(it.axis)}=${ltr(it.value)}" }
                appendLine("  المتغيرات: $variantText")
            }
            line.choiceId?.let { appendLine("  الاختيار: ${ltr(it.value)}") }
            if (line.modifiers.isNotEmpty()) {
                appendLine("  الإضافات: ${line.modifiers.joinToString("، ") { ltr(it) }}")
            }
            line.itemNote?.takeIf { it.isNotBlank() }?.let { appendLine("  ملاحظة: $it") }
            resolveLineTerms(document, line)?.let { terms ->
                if (terms.state == LocalSalesReturnPromiseStateV2.SIGNED_PRESENT.name) {
                    val category = terms.categoryCode?.let { " (${ltr(it)})" }.orEmpty()
                    val termsBody = terms.arabicTerms?.takeIf { it.isNotBlank() }
                        ?: terms.englishTerms?.takeIf { it.isNotBlank() }
                        ?: terms.policyId?.value?.let(::ltr).orEmpty()
                    appendLine("  الشروط$category: $termsBody")
                    val windows = buildList {
                        terms.changeOfMindReceiptWindowDays?.let { add("مهلة الاسترجاع: ${ltr(it.toString())} يوم") }
                        terms.defectiveReceiptWindowDays?.let { add("مهلة العيب: ${ltr(it.toString())} يوم") }
                        terms.defectiveResolutionDays?.let { add("مهلة المعالجة: ${ltr(it.toString())} يوم") }
                    }
                    if (windows.isNotEmpty()) {
                        appendLine("  فترات الشروط: ${windows.joinToString(" | ")}")
                    }
                } else {
                    appendLine("  الشروط: لا توجد سياسة استرجاع موقعة وقت البيع")
                }
            }
        }
        for (component in document.components) {
            appendLine("مكون (${ltr(component.kind)}) ${ltr(component.key)}: ${formatMoney(component.amount)}")
        }
        if (document.advertisedDiscount.minor > 0L) {
            appendLine("قبل الخصم: ${formatMoney(document.beforeDiscountPayable)}")
            appendLine("الخصم المعلن: ${formatMoney(document.advertisedDiscount)}")
        }
        appendLine("الإجمالي: ${formatMoney(document.totalPayable)}")
        for (p in document.payments) {
            val cashDetail = p.cashReceived?.let { r ->
                " (المدفوع نقدًا: ${formatMoney(r)}، الباقي: ${formatMoney(p.changeGiven ?: Money(r.currency, 0L))})"
            }.orEmpty()
            appendLine("الدفع (${ltr(p.tender.kind)}): ${formatMoney(p.amount)}$cashDetail")
        }
    }
}
