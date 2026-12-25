package com.ukkera.pos.app.peripherals

/**
 * Pure multiplatform ESC/POS binary receipt and cash-drawer command encoder (#731, #202, #301).
 *
 * Produces genuine ESC/POS byte streams:
 * - `ESC @` (`1B 40`) initialize printer
 * - `ESC a n` (`1B 61 n`) text alignment (0=left, 1=center, 2=right)
 * - `ESC E n` (`1B 45 n`) bold emphasis on/off
 * - `GS ! n` (`1D 21 n`) character size (normal `0x00`, double-height/width `0x11`)
 * - Bilingual English + Arabic UTF-8 lines sized to `columns`
 * - Explicit `MARKED REPRINT #N / نسخة مطبوعة #N` banner whenever `isReprint = true`
 * - `ESC d 4` (`1B 64 04`) feed 4 lines + `GS V 66 0` (`1D 56 42 00`) partial paper cut
 * - Optional `ESC p m t1 t2` (`1B 70 m t1 t2`) cash-drawer solenoid kick pulse
 */
object EscPosReceiptBuilderV1 {
    val CMD_INIT: ByteArray = byteArrayOf(0x1B, 0x40)
    val CMD_ALIGN_LEFT: ByteArray = byteArrayOf(0x1B, 0x61, 0x00)
    val CMD_ALIGN_CENTER: ByteArray = byteArrayOf(0x1B, 0x61, 0x01)
    val CMD_BOLD_ON: ByteArray = byteArrayOf(0x1B, 0x45, 0x01)
    val CMD_BOLD_OFF: ByteArray = byteArrayOf(0x1B, 0x45, 0x00)
    val CMD_SIZE_DOUBLE_HEIGHT: ByteArray = byteArrayOf(0x1D, 0x21, 0x01)
    val CMD_SIZE_NORMAL: ByteArray = byteArrayOf(0x1D, 0x21, 0x00)
    val CMD_FEED_4: ByteArray = byteArrayOf(0x1B, 0x64, 0x04)
    val CMD_PARTIAL_CUT: ByteArray = byteArrayOf(0x1D, 0x56, 0x42, 0x00)

    /** Exact 5-byte ESC/POS cash-drawer kick pulse (`1B 70 m t1 t2`). */
    fun encodeDrawerKick(
        pin: LocalDrawerPin = LocalDrawerPin.PIN_2,
        onTimeUnits: Int = 25,
        offTimeUnits: Int = 250,
    ): ByteArray {
        require(onTimeUnits in 1..255) { "onTimeUnits must be in 1..255" }
        require(offTimeUnits in 1..255) { "offTimeUnits must be in 1..255" }
        return byteArrayOf(0x1B, 0x70, pin.wireByte, onTimeUnits.toByte(), offTimeUnits.toByte())
    }

    /** Encodes a complete ESC/POS thermal receipt payload ready for TCP 9100 / USB / Bluetooth. */
    fun encodeReceipt(
        document: LocalReceiptPrintDocument,
        columns: Int = 42,
        drawerPin: LocalDrawerPin = LocalDrawerPin.PIN_2,
        drawerOnTimeUnits: Int = 25,
        drawerOffTimeUnits: Int = 250,
    ): ByteArray {
        val width = columns.coerceIn(24, 64)
        val out = ByteBufferBuilder()
        val rule = "-".repeat(width)

        out.append(CMD_INIT)
        out.append(CMD_ALIGN_CENTER)
        out.append(CMD_BOLD_ON)
        out.append(CMD_SIZE_DOUBLE_HEIGHT)
        out.appendLine(sanitizeLine(document.branchNameEn))
        document.branchNameAr?.takeIf { it.isNotBlank() }?.let { ar ->
            out.appendLine(sanitizeLine(ar))
        }
        out.append(CMD_SIZE_NORMAL)
        out.append(CMD_BOLD_OFF)

        if (document.isReprint) {
            val banner = document.copyBannerText?.takeIf { it.isNotBlank() }
                ?: "MARKED REPRINT #${document.reprintSequence} / نسخة مطبوعة #${document.reprintSequence}"
            out.append(CMD_BOLD_ON)
            out.appendLine("*** ${sanitizeLine(banner)} ***")
            out.append(CMD_BOLD_OFF)
        } else if (!document.copyBannerText.isNullOrBlank()) {
            out.appendLine(sanitizeLine(document.copyBannerText))
        }

        out.append(CMD_ALIGN_LEFT)
        out.appendLine(rule)
        out.appendLine(formatPair("Receipt / الإيصال", document.receiptNumber, width))
        out.appendLine(formatPair("Date / التاريخ", document.timestampUtc, width))
        out.appendLine(formatPair("Cashier / الكاشير", document.cashierName, width))
        out.appendLine(rule)

        for (line in document.lines) {
            val itemLabel = sanitizeLine(line.nameEn)
            out.appendLine(formatPair("${sanitizeLine(line.quantityText)} x $itemLabel", sanitizeLine(line.amountText), width))
            line.nameAr?.takeIf { it.isNotBlank() }?.let { ar ->
                out.appendLine("  ${sanitizeLine(ar)}")
            }
        }

        out.appendLine(rule)
        out.appendLine(formatPair("Subtotal / المجموع الفرعي", document.subtotalText, width))
        document.taxText?.takeIf { it.isNotBlank() }?.let { tax ->
            out.appendLine(formatPair("Tax / الضريبة", tax, width))
        }
        out.append(CMD_BOLD_ON)
        out.appendLine(formatPair("TOTAL / الإجمالي", document.totalText, width))
        out.append(CMD_BOLD_OFF)
        document.paidText?.takeIf { it.isNotBlank() }?.let { paid ->
            out.appendLine(formatPair("Paid / المدفوع", paid, width))
        }
        document.changeText?.takeIf { it.isNotBlank() }?.let { change ->
            out.appendLine(formatPair("Change / الباقي", change, width))
        }
        out.appendLine(rule)

        out.append(CMD_ALIGN_CENTER)
        document.footerNoteEn?.takeIf { it.isNotBlank() }?.let { out.appendLine(sanitizeLine(it)) }
        document.footerNoteAr?.takeIf { it.isNotBlank() }?.let { out.appendLine(sanitizeLine(it)) }
        out.append(CMD_FEED_4)
        out.append(CMD_PARTIAL_CUT)
        if (document.kickDrawerOnPrint) {
            out.append(encodeDrawerKick(drawerPin, drawerOnTimeUnits, drawerOffTimeUnits))
        }
        return out.toByteArray()
    }

    /** Generates a clearly non-fiscal bilingual hardware test receipt for Peripherals Settings. */
    fun sampleBilingualTestReceipt(
        branchNameEn: String,
        branchNameAr: String? = "فرع أوكيرا لنقاط البيع",
        cashierName: String = "Station Test",
        timestampUtc: String = "2026-01-01T00:00:00Z",
    ): LocalReceiptPrintDocument = LocalReceiptPrintDocument(
        branchNameEn = branchNameEn.ifBlank { "Ukkera POS" },
        branchNameAr = branchNameAr,
        receiptNumber = "HW-TEST-0001",
        timestampUtc = timestampUtc,
        cashierName = cashierName.ifBlank { "Station Test" },
        lines = listOf(
            LocalReceiptLineItem(
                nameEn = "Printer Alignment Check",
                nameAr = "اختبار محاذاة الطابعة",
                quantityText = "1",
                amountText = "0.00",
            ),
            LocalReceiptLineItem(
                nameEn = "Bilingual Arabic/English Line",
                nameAr = "سطر تجريبي عربي وإنجليزي",
                quantityText = "1",
                amountText = "0.00",
            ),
        ),
        subtotalText = "0.00",
        totalText = "0.00",
        copyBannerText = "HARDWARE TEST ONLY / اختبار طابعة فقط",
        footerNoteEn = "NOT A FINANCIAL SALE RECEIPT",
        footerNoteAr = "ليس إيصال بيع مالي — للاختبار فقط",
        kickDrawerOnPrint = false,
    )

    private fun sanitizeLine(raw: String): String =
        raw.replace('\r', ' ').replace('\n', ' ').filterNot { it.isISOControl() }.trim()

    private fun formatPair(left: String, right: String, width: Int): String {
        val cleanLeft = sanitizeLine(left)
        val cleanRight = sanitizeLine(right)
        val gap = width - cleanLeft.length - cleanRight.length
        return if (gap >= 1) {
            cleanLeft + " ".repeat(gap) + cleanRight
        } else {
            "$cleanLeft  $cleanRight"
        }
    }

    private class ByteBufferBuilder {
        private var buffer = ByteArray(512)
        private var size = 0

        fun append(bytes: ByteArray) {
            ensureCapacity(size + bytes.size)
            bytes.copyInto(buffer, destinationOffset = size)
            size += bytes.size
        }

        fun appendLine(line: String) {
            append(line.encodeToByteArray())
            append(byteArrayOf(0x0A))
        }

        fun toByteArray(): ByteArray = buffer.copyOf(size)

        private fun ensureCapacity(required: Int) {
            if (required <= buffer.size) return
            var next = buffer.size * 2
            while (next < required) next *= 2
            buffer = buffer.copyOf(next)
        }
    }
}
