package com.ukkera.pos.app.peripherals

import com.ukkera.pos.app.OperationalBusinessDay
import com.ukkera.pos.types.UtcInstant
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Character encoding mode for thermal ESC/POS output.
 * - [UTF8]: preserves exact UTF-8 byte streams (default; compatible with modern UTF-8 printers and wire tests).
 * - [PC864_ARABIC_SHAPED]: selects ESC/POS PC864 code page (`ESC t 22`), shapes Arabic contextual forms,
 *   and reverses Arabic visual runs for legacy 8-bit Arabic thermal printers.
 */
enum class EscPosEncodingMode {
    UTF8,
    PC864_ARABIC_SHAPED,
}

/**
 * Pure multiplatform ESC/POS binary receipt and cash-drawer command encoder (#731, #202, #301).
 *
 * Produces genuine ESC/POS byte streams:
 * - `ESC @` (`1B 40`) initialize printer
 * - `ESC a n` (`1B 61 n`) text alignment (0=left, 1=center, 2=right)
 * - `ESC E n` (`1B 45 n`) bold emphasis on/off
 * - `GS ! n` (`1D 21 n`) character size (normal `0x00`, double-height `0x01`)
 * - Bilingual English + Arabic lines sized to `columns` with clean wrapping on 32-col 58mm paper
 * - Explicit `MARKED REPRINT #N / نسخة مطبوعة #N` banner whenever `isReprint = true`
 * - `ESC d 4` (`1B 64 04`) feed 4 lines + `GS V 66 0` (`1D 56 42 00`) partial paper cut
 * - Optional `ESC p m t1 t2` (`1B 70 m t1 t2`) cash-drawer solenoid kick pulse
 */
object EscPosReceiptBuilderV1 {
    val CMD_INIT: ByteArray = byteArrayOf(0x1B, 0x40)
    val CMD_CODEPAGE_PC864: ByteArray = byteArrayOf(0x1B, 0x74, 0x16)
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
        encodingMode: EscPosEncodingMode = EscPosEncodingMode.UTF8,
    ): ByteArray {
        val width = columns.coerceIn(24, 64)
        val out = ByteBufferBuilder(encodingMode)
        val rule = "-".repeat(width)

        out.append(CMD_INIT)
        if (encodingMode == EscPosEncodingMode.PC864_ARABIC_SHAPED) {
            out.append(CMD_CODEPAGE_PC864)
        }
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
        out.appendLines(formatPairLines("Receipt / الإيصال", document.receiptNumber, width))
        val printedTimestamp = document.timestampLocal?.takeIf { it.isNotBlank() } ?: document.timestampUtc
        out.appendLines(formatPairLines("Date / التاريخ", printedTimestamp, width))
        out.appendLines(formatPairLines("Cashier / الكاشير", document.cashierName, width))
        out.appendLine(rule)

        for (line in document.lines) {
            val itemLabel = sanitizeLine(line.nameEn)
            out.appendLines(formatPairLines("${sanitizeLine(line.quantityText)} x $itemLabel", sanitizeLine(line.amountText), width))
            line.nameAr?.takeIf { it.isNotBlank() }?.let { ar ->
                out.appendLines(wrapLine("  ${sanitizeLine(ar)}", width))
            }
        }

        out.appendLine(rule)
        out.appendLines(formatPairLines("Subtotal / المجموع الفرعي", document.subtotalText, width))
        document.taxText?.takeIf { it.isNotBlank() }?.let { tax ->
            out.appendLines(formatPairLines("Tax / الضريبة", tax, width))
        }
        out.append(CMD_BOLD_ON)
        out.appendLines(formatPairLines("TOTAL / الإجمالي", document.totalText, width))
        out.append(CMD_BOLD_OFF)
        document.paidText?.takeIf { it.isNotBlank() }?.let { paid ->
            out.appendLines(formatPairLines("Paid / المدفوع", paid, width))
        }
        document.changeText?.takeIf { it.isNotBlank() }?.let { change ->
            out.appendLines(formatPairLines("Change / الباقي", change, width))
        }
        out.appendLine(rule)

        out.append(CMD_ALIGN_CENTER)
        document.footerNoteEn?.takeIf { it.isNotBlank() }?.let { out.appendLines(wrapLine(sanitizeLine(it), width)) }
        document.footerNoteAr?.takeIf { it.isNotBlank() }?.let { out.appendLines(wrapLine(sanitizeLine(it), width)) }
        out.append(CMD_FEED_4)
        out.append(CMD_PARTIAL_CUT)
        if (document.kickDrawerOnPrint) {
            out.append(encodeDrawerKick(drawerPin, drawerOnTimeUnits, drawerOffTimeUnits))
        }
        return out.toByteArray()
    }

    /** Formats a [UtcInstant] cleanly for thermal receipts (`YYYY-MM-DD HH:MM:SS UTC`). */
    fun formatReceiptUtcTimestamp(instant: UtcInstant = UtcInstant(Clock.System.now())): String {
        val raw = instant.canonicalString()
        return if (raw.length >= 19 && raw[10] == 'T') "${raw.substring(0, 10)} ${raw.substring(11, 19)} UTC" else raw
    }

    /**
     * Formats a [UtcInstant] in local wall-clock time for thermal receipts
     * (`YYYY-MM-DD HH:MM:SS UTC+HH:MM` or custom [zoneLabel], e.g. `EET`).
     * Pure formatting only; never reads device timezone state.
     */
    fun formatReceiptLocalTimestamp(
        instant: UtcInstant = UtcInstant(Clock.System.now()),
        utcOffsetMinutes: Int = 0,
        zoneLabel: String? = null,
    ): String {
        require(utcOffsetMinutes in OperationalBusinessDay.MIN_UTC_OFFSET_MINUTES..OperationalBusinessDay.MAX_UTC_OFFSET_MINUTES) {
            "utcOffsetMinutes out of range"
        }
        val local = (instant.value + utcOffsetMinutes.minutes).toLocalDateTime(TimeZone.UTC)
        val datePart = "${local.year.toString().padStart(4, '0')}-${local.monthNumber.toString().padStart(2, '0')}-${local.dayOfMonth.toString().padStart(2, '0')}"
        val timePart = "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}:${local.second.toString().padStart(2, '0')}"
        val suffix = zoneLabel?.trim()?.takeIf { it.isNotEmpty() } ?: formatUtcOffsetLabel(utcOffsetMinutes)
        return "$datePart $timePart $suffix"
    }

    private fun formatUtcOffsetLabel(utcOffsetMinutes: Int): String {
        if (utcOffsetMinutes == 0) return "UTC"
        val sign = if (utcOffsetMinutes > 0) "+" else "-"
        val total = abs(utcOffsetMinutes)
        val hours = (total / 60).toString().padStart(2, '0')
        val mins = (total % 60).toString().padStart(2, '0')
        return "UTC$sign$hours:$mins"
    }

    /** Generates a clearly non-fiscal bilingual hardware test receipt for Peripherals Settings. */
    fun sampleBilingualTestReceipt(
        branchNameEn: String,
        branchNameAr: String? = "فرع عُكرة لنقاط البيع",
        cashierName: String = "Station Test",
        timestampUtc: String = formatReceiptUtcTimestamp(),
        timestampLocal: String? = null,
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
        footerNoteAr = "ليس إيصال بيع مالي - للاختبار فقط",
        kickDrawerOnPrint = false,
        timestampLocal = timestampLocal,
    )

    private fun sanitizeLine(raw: String): String =
        raw.replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\u2014', '-')
            .replace('\u2013', '-')
            .filterNot { it.isISOControl() }
            .trim()

    fun formatPairLines(left: String, right: String, width: Int): List<String> {
        val cleanLeft = sanitizeLine(left)
        val cleanRight = sanitizeLine(right)
        if (cleanRight.isEmpty()) return wrapLine(cleanLeft, width)
        val gap = width - cleanLeft.length - cleanRight.length
        if (gap >= 1) {
            return listOf(cleanLeft + " ".repeat(gap) + cleanRight)
        }
        val wrappedLeft = wrapLine(cleanLeft, width)
        val rightPadded = if (cleanRight.length < width) {
            " ".repeat(width - cleanRight.length) + cleanRight
        } else {
            cleanRight
        }
        return wrappedLeft + rightPadded
    }

    private fun wrapLine(text: String, width: Int): List<String> {
        if (text.length <= width) return listOf(text)
        val lines = mutableListOf<String>()
        var remaining = text
        while (remaining.length > width) {
            val splitAt = remaining.lastIndexOf(' ', startIndex = width).takeIf { it > 0 } ?: width
            lines += remaining.substring(0, splitAt).trimEnd()
            remaining = remaining.substring(splitAt).trimStart()
        }
        if (remaining.isNotEmpty()) lines += remaining
        return lines.ifEmpty { listOf("") }
    }

    /**
     * Shapes Arabic letters into Presentation Forms-B contextual glyphs and reverses Arabic runs
     * into visual LTR print order for 8-bit thermal ESC/POS printers (PC864).
     * Combining Arabic diacritics/tashkeel (`\u064B..\u065F`, `\u0670`) are skipped during
     * contextual joining and stripped so PC864 printers never emit literal `'?'`.
     */
    fun shapeArabicForThermal(line: String): String {
        val cleaned = if (line.any { isArabicDiacritic(it) }) line.filterNot { isArabicDiacritic(it) } else line
        if (cleaned.none { isArabicLetter(it) }) return cleaned
        val shaped = StringBuilder(cleaned.length)
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            // Handle Lam-Alef ligature
            if (ch == '\u0644' && i + 1 < cleaned.length) {
                val next = cleaned[i + 1]
                val prevConnects = i > 0 && connectsLeft(cleaned[i - 1])
                val lig = when (next) {
                    '\u0622' -> if (prevConnects) '\uFEF6' else '\uFEF5'
                    '\u0623' -> if (prevConnects) '\uFEF8' else '\uFEF7'
                    '\u0625' -> if (prevConnects) '\uFEFA' else '\uFEF9'
                    '\u0627' -> if (prevConnects) '\uFEFC' else '\uFEFB'
                    else -> null
                }
                if (lig != null) {
                    shaped.append(lig)
                    i += 2
                    continue
                }
            }
            val forms = ARABIC_FORMS[ch]
            if (forms == null) {
                shaped.append(ch)
            } else {
                val prevConnects = i > 0 && connectsLeft(cleaned[i - 1])
                val nextConnects = i + 1 < cleaned.length && ARABIC_FORMS.containsKey(cleaned[i + 1])
                val canLeft = forms[2] != '\u0000'
                val form = when {
                    prevConnects && nextConnects && canLeft -> forms[3] // medial
                    prevConnects -> forms[1] // final
                    nextConnects && canLeft -> forms[2] // initial
                    else -> forms[0] // isolated
                }
                shaped.append(form)
            }
            i++
        }
        // Reverse contiguous Arabic runs into visual left-to-right print order while keeping LTR runs intact.
        val src = shaped.toString()
        val visual = StringBuilder(src.length)
        var idx = 0
        while (idx < src.length) {
            if (isArabicOrPresentation(src[idx])) {
                var end = idx
                while (end < src.length && (isArabicOrPresentation(src[end]) || src[end] == ' ')) {
                    end++
                }
                // Trim trailing space out of the reversed run so separator spacing stays natural
                var runEnd = end
                while (runEnd > idx && src[runEnd - 1] == ' ') runEnd--
                for (k in runEnd - 1 downTo idx) visual.append(src[k])
                for (k in runEnd until end) visual.append(src[k])
                idx = end
            } else {
                visual.append(src[idx])
                idx++
            }
        }
        return visual.toString()
    }

    fun encodePc864Line(line: String): ByteArray {
        val shaped = shapeArabicForThermal(line)
        val bytes = ByteArray(shaped.length)
        for (i in shaped.indices) {
            val ch = shaped[i]
            bytes[i] = when {
                ch.code in 0x20..0x7E -> ch.code.toByte()
                else -> (PC864_MAP[ch] ?: '?'.code).toByte()
            }
        }
        return bytes
    }

    private fun isArabicDiacritic(ch: Char): Boolean = ch in '\u064B'..'\u065F' || ch == '\u0670'
    private fun isArabicLetter(ch: Char): Boolean = ch in '\u0621'..'\u064A'
    private fun isArabicOrPresentation(ch: Char): Boolean =
        ch in '\u0600'..'\u06FF' || ch in '\uFE70'..'\uFEFF'
    private fun connectsLeft(ch: Char): Boolean = ARABIC_FORMS[ch]?.get(2)?.let { it != '\u0000' } == true

    // Isolated, Final, Initial (0 if non-left-joining), Medial (0 if non-left-joining)
    private val ARABIC_FORMS: Map<Char, CharArray> = mapOf(
        '\u0621' to charArrayOf('\uFE80', '\uFE80', '\u0000', '\u0000'),
        '\u0622' to charArrayOf('\uFE81', '\uFE82', '\u0000', '\u0000'),
        '\u0623' to charArrayOf('\uFE83', '\uFE84', '\u0000', '\u0000'),
        '\u0624' to charArrayOf('\uFE85', '\uFE86', '\u0000', '\u0000'),
        '\u0625' to charArrayOf('\uFE87', '\uFE88', '\u0000', '\u0000'),
        '\u0626' to charArrayOf('\uFE89', '\uFE8A', '\uFE8B', '\uFE8C'),
        '\u0627' to charArrayOf('\uFE8D', '\uFE8E', '\u0000', '\u0000'),
        '\u0628' to charArrayOf('\uFE8F', '\uFE90', '\uFE91', '\uFE92'),
        '\u0629' to charArrayOf('\uFE93', '\uFE94', '\u0000', '\u0000'),
        '\u062A' to charArrayOf('\uFE95', '\uFE96', '\uFE97', '\uFE98'),
        '\u062B' to charArrayOf('\uFE99', '\uFE9A', '\uFE9B', '\uFE9C'),
        '\u062C' to charArrayOf('\uFE9D', '\uFE9E', '\uFE9F', '\uFEA0'),
        '\u062D' to charArrayOf('\uFEA1', '\uFEA2', '\uFEA3', '\uFEA4'),
        '\u062E' to charArrayOf('\uFEA5', '\uFEA6', '\uFEA7', '\uFEA8'),
        '\u062F' to charArrayOf('\uFEA9', '\uFEAA', '\u0000', '\u0000'),
        '\u0630' to charArrayOf('\uFEAB', '\uFEAC', '\u0000', '\u0000'),
        '\u0631' to charArrayOf('\uFEAD', '\uFEAE', '\u0000', '\u0000'),
        '\u0632' to charArrayOf('\uFEAF', '\uFEB0', '\u0000', '\u0000'),
        '\u0633' to charArrayOf('\uFEB1', '\uFEB2', '\uFEB3', '\uFEB4'),
        '\u0634' to charArrayOf('\uFEB5', '\uFEB6', '\uFEB7', '\uFEB8'),
        '\u0635' to charArrayOf('\uFEB9', '\uFEBA', '\uFEBB', '\uFEBC'),
        '\u0636' to charArrayOf('\uFEBD', '\uFEBE', '\uFEBF', '\uFEC0'),
        '\u0637' to charArrayOf('\uFEC1', '\uFEC2', '\uFEC3', '\uFEC4'),
        '\u0638' to charArrayOf('\uFEC5', '\uFEC6', '\uFEC7', '\uFEC8'),
        '\u0639' to charArrayOf('\uFEC9', '\uFECA', '\uFECB', '\uFECC'),
        '\u063A' to charArrayOf('\uFECD', '\uFECE', '\uFECF', '\uFED0'),
        '\u0641' to charArrayOf('\uFED1', '\uFED2', '\uFED3', '\uFED4'),
        '\u0642' to charArrayOf('\uFED5', '\uFED6', '\uFED7', '\uFED8'),
        '\u0643' to charArrayOf('\uFED9', '\uFEDA', '\uFEDB', '\uFEDC'),
        '\u0644' to charArrayOf('\uFEDD', '\uFEDE', '\uFEDF', '\uFEE0'),
        '\u0645' to charArrayOf('\uFEE1', '\uFEE2', '\uFEE3', '\uFEE4'),
        '\u0646' to charArrayOf('\uFEE5', '\uFEE6', '\uFEE7', '\uFEE8'),
        '\u0647' to charArrayOf('\uFEE9', '\uFEEA', '\uFEEB', '\uFEEC'),
        '\u0648' to charArrayOf('\uFEED', '\uFEEE', '\u0000', '\u0000'),
        '\u0649' to charArrayOf('\uFEEF', '\uFEF0', '\u0000', '\u0000'),
        '\u064A' to charArrayOf('\uFEF1', '\uFEF2', '\uFEF3', '\uFEF4'),
    )

    private val PC864_MAP: Map<Char, Int> = mapOf(
        '\u060C' to 0xAC, '\u061B' to 0xBB, '\u061F' to 0xBF,
        '\u0660' to 0xB0, '\u0661' to 0xB1, '\u0662' to 0xB2, '\u0663' to 0xB3, '\u0664' to 0xB4,
        '\u0665' to 0xB5, '\u0666' to 0xB6, '\u0667' to 0xB7, '\u0668' to 0xB8, '\u0669' to 0xB9,
        '\uFE80' to 0xC1, '\uFE81' to 0xC2, '\uFE82' to 0xA2, '\uFE83' to 0xC3, '\uFE84' to 0xA5,
        '\uFE85' to 0xC4, '\uFE86' to 0xC4, '\uFE87' to 0xC7, '\uFE88' to 0xA8, '\uFE89' to 0xC6,
        '\uFE8A' to 0xC6, '\uFE8B' to 0xC6, '\uFE8C' to 0xC6, '\uFE8D' to 0xC7, '\uFE8E' to 0xA8,
        '\uFE8F' to 0xA9, '\uFE90' to 0xA9, '\uFE91' to 0xC8, '\uFE92' to 0xC8,
        '\uFE93' to 0xC9, '\uFE94' to 0xC9,
        '\uFE95' to 0xAA, '\uFE96' to 0xAA, '\uFE97' to 0xCA, '\uFE98' to 0xCA,
        '\uFE99' to 0xAB, '\uFE9A' to 0xAB, '\uFE9B' to 0xCB, '\uFE9C' to 0xCB,
        '\uFE9D' to 0xAD, '\uFE9E' to 0xAD, '\uFE9F' to 0xCC, '\uFEA0' to 0xCC,
        '\uFEA1' to 0xAE, '\uFEA2' to 0xAE, '\uFEA3' to 0xCD, '\uFEA4' to 0xCD,
        '\uFEA5' to 0xAF, '\uFEA6' to 0xAF, '\uFEA7' to 0xCE, '\uFEA8' to 0xCE,
        '\uFEA9' to 0xCF, '\uFEAA' to 0xCF, '\uFEAB' to 0xD0, '\uFEAC' to 0xD0,
        '\uFEAD' to 0xD1, '\uFEAE' to 0xD1, '\uFEAF' to 0xD2, '\uFEB0' to 0xD2,
        '\uFEB1' to 0xBC, '\uFEB2' to 0xBC, '\uFEB3' to 0xD3, '\uFEB4' to 0xD3,
        '\uFEB5' to 0xBD, '\uFEB6' to 0xBD, '\uFEB7' to 0xD4, '\uFEB8' to 0xD4,
        '\uFEB9' to 0xBE, '\uFEBA' to 0xBE, '\uFEBB' to 0xD5, '\uFEBC' to 0xD5,
        '\uFEBD' to 0xEB, '\uFEBE' to 0xEB, '\uFEBF' to 0xD6, '\uFEC0' to 0xD6,
        '\uFEC1' to 0xD7, '\uFEC2' to 0xD7, '\uFEC3' to 0xD7, '\uFEC4' to 0xD7,
        '\uFEC5' to 0xD8, '\uFEC6' to 0xD8, '\uFEC7' to 0xD8, '\uFEC8' to 0xD8,
        '\uFEC9' to 0xDF, '\uFECA' to 0xC5, '\uFECB' to 0xD9, '\uFECC' to 0xEC,
        '\uFECD' to 0xEE, '\uFECE' to 0xED, '\uFECF' to 0xDA, '\uFED0' to 0xF7,
        '\uFED1' to 0xBA, '\uFED2' to 0xBA, '\uFED3' to 0xE1, '\uFED4' to 0xE1,
        '\uFED5' to 0xF8, '\uFED6' to 0xF8, '\uFED7' to 0xE2, '\uFED8' to 0xE2,
        '\uFED9' to 0xFC, '\uFEDA' to 0xFC, '\uFEDB' to 0xE3, '\uFEDC' to 0xE3,
        '\uFEDD' to 0xFB, '\uFEDE' to 0xFB, '\uFEDF' to 0xE4, '\uFEE0' to 0xE4,
        '\uFEE1' to 0xEF, '\uFEE2' to 0xEF, '\uFEE3' to 0xE5, '\uFEE4' to 0xE5,
        '\uFEE5' to 0xF2, '\uFEE6' to 0xF2, '\uFEE7' to 0xE6, '\uFEE8' to 0xE6,
        '\uFEE9' to 0xF3, '\uFEEA' to 0xF3, '\uFEEB' to 0xE7, '\uFEEC' to 0xF4,
        '\uFEED' to 0xE8, '\uFEEE' to 0xE8,
        '\uFEEF' to 0xE9, '\uFEF0' to 0xEA,
        '\uFEF1' to 0xF6, '\uFEF2' to 0xF5, '\uFEF3' to 0xEA, '\uFEF4' to 0xEA,
        '\uFEF5' to 0x99, '\uFEF6' to 0x9A, '\uFEF7' to 0x9B, '\uFEF8' to 0x9C,
        '\uFEF9' to 0x9D, '\uFEFA' to 0x9E, '\uFEFB' to 0x9D, '\uFEFC' to 0x9E,
    )

    private class ByteBufferBuilder(private val encodingMode: EscPosEncodingMode) {
        private var buffer = ByteArray(512)
        private var size = 0

        fun append(bytes: ByteArray) {
            ensureCapacity(size + bytes.size)
            bytes.copyInto(buffer, destinationOffset = size)
            size += bytes.size
        }

        fun appendLine(line: String) {
            val encoded = when (encodingMode) {
                EscPosEncodingMode.UTF8 -> line.encodeToByteArray()
                EscPosEncodingMode.PC864_ARABIC_SHAPED -> encodePc864Line(line)
            }
            append(encoded)
            append(byteArrayOf(0x0A))
        }

        fun appendLines(lines: List<String>) {
            for (line in lines) appendLine(line)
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
