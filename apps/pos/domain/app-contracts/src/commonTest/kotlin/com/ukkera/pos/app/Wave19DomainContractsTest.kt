package com.ukkera.pos.app

import com.ukkera.pos.app.peripherals.EscPosReceiptBuilderV1
import com.ukkera.pos.app.peripherals.LocalPeripheralConfigError
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

class Wave19DomainContractsTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun op(n: Int): OperationId = OperationId("10000000-0000-4000-8000-${n.toString().padStart(12, '0')}")

    @Test
    fun operationalBusinessDayHandlesMidnightAndOvernightCutoffs() {
        // Cairo UTC+2 (+120 min), 04:00 AM cutoff (240 min)
        val beforeCutoff = UtcInstant.parseCanonical("2026-06-15T01:59:59Z") // 03:59:59 local
        val atCutoff = UtcInstant.parseCanonical("2026-06-15T02:00:00Z")     // 04:00:00 local
        val afterMidnightLocal = UtcInstant.parseCanonical("2026-06-15T22:30:00Z") // 2026-06-16 00:30 local
        assertEquals(LocalDate(2026, 6, 14), OperationalBusinessDay.resolveBusinessDate(beforeCutoff, 120, 240))
        assertEquals(LocalDate(2026, 6, 15), OperationalBusinessDay.resolveBusinessDate(atCutoff, 120, 240))
        assertEquals(LocalDate(2026, 6, 15), OperationalBusinessDay.resolveBusinessDate(afterMidnightLocal, 120, 240))
        // With midnight cutoff (0), 00:30 local on June 16 is June 16
        assertEquals(LocalDate(2026, 6, 16), OperationalBusinessDay.resolveBusinessDate(afterMidnightLocal, 120, 0))

        // Window boundaries round-trip cleanly across positive, negative, half-hour offsets and leap year
        val cases = listOf(
            Triple(LocalDate(2026, 6, 15), 120, 240),
            Triple(LocalDate(2025, 12, 31), 180, 240),
            Triple(LocalDate(2024, 2, 29), -300, 240),
            Triple(LocalDate(2026, 1, 1), 330, 0),
            Triple(LocalDate(2026, 3, 1), 0, 1439),
        )
        for ((date, offset, cutoff) in cases) {
            val (start, end) = OperationalBusinessDay.businessDayUtcWindow(date, offset, cutoff)
            assertEquals(24.hours, end.value - start.value)
            assertEquals(date, OperationalBusinessDay.resolveBusinessDate(start, offset, cutoff))
            assertEquals(
                date.minus(1, DateTimeUnit.DAY),
                OperationalBusinessDay.resolveBusinessDate(UtcInstant(start.value - 1.milliseconds), offset, cutoff),
            )
            assertEquals(
                date,
                OperationalBusinessDay.resolveBusinessDate(UtcInstant(end.value - 1.milliseconds), offset, cutoff),
            )
            assertEquals(date.plus(1, DateTimeUnit.DAY), OperationalBusinessDay.resolveBusinessDate(end, offset, cutoff))
        }
    }

    @Test
    fun operationalBusinessDayRejectsOutOfRangeArguments() {
        val now = UtcInstant.parseCanonical("2026-06-15T12:00:00Z")
        assertFailsWith<IllegalArgumentException> { OperationalBusinessDay.resolveBusinessDate(now, 1081, 0) }
        assertFailsWith<IllegalArgumentException> { OperationalBusinessDay.resolveBusinessDate(now, -1081, 0) }
        assertFailsWith<IllegalArgumentException> { OperationalBusinessDay.resolveBusinessDate(now, 120, -1) }
        assertFailsWith<IllegalArgumentException> { OperationalBusinessDay.resolveBusinessDate(now, 120, 1440) }
    }

    @Test
    fun foodPricePreviewAcceptsFixedOrderChargesAndPercentageCharges() {
        val lineId = id(1)
        val unitId = id(2)
        val input = LocalFoodPreviewInput(
            action = LocalAction.FOOD_CREATE,
            formVersion = 1,
            values = listOf(LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(id(3)))),
            lines = listOf(LocalInputLine(lineId, emptyList())),
        )
        val line = LocalFoodPricePreviewLine(
            lineId = lineId,
            quantity = Quantity(unitId, 1, 0),
            unitPrice = UnitPrice.parse(Currency.EGP, "100.00"),
            payable = Money(Currency.EGP, 10_000),
            taxIncluded = true,
            net = Money(Currency.EGP, 8_772),
            tax = Money(Currency.EGP, 1_228),
        )
        // Fixed order-level delivery/service charge (15.00 EGP = 13.16 net + 1.84 tax) outside line.payable
        val fixedPreview = LocalFoodPricePreview(
            input = input,
            lines = listOf(line),
            payable = Money(Currency.EGP, 11_500),
            beforeDiscount = Money(Currency.EGP, 11_500),
            discount = Money(Currency.EGP, 0),
            tax = Money(Currency.EGP, 1_412),
            charges = Money(Currency.EGP, 1_500),
            net = Money(Currency.EGP, 10_088),
        )
        assertEquals(11_500L, fixedPreview.payable.minor)

        // Percentage charge already allocated into line.payable
        val pctPreview = LocalFoodPricePreview(
            input = input,
            lines = listOf(line),
            payable = Money(Currency.EGP, 10_000),
            beforeDiscount = Money(Currency.EGP, 10_000),
            discount = Money(Currency.EGP, 0),
            tax = Money(Currency.EGP, 1_228),
            charges = Money(Currency.EGP, 1_000),
            net = Money(Currency.EGP, 8_772),
        )
        assertEquals(10_000L, pctPreview.payable.minor)

        // Gap exceeding charges MUST still fail closed
        assertFailsWith<IllegalArgumentException> {
            LocalFoodPricePreview(
                input = input,
                lines = listOf(line),
                payable = Money(Currency.EGP, 12_000),
                beforeDiscount = Money(Currency.EGP, 12_000),
                discount = Money(Currency.EGP, 0),
                tax = Money(Currency.EGP, 1_500),
                charges = Money(Currency.EGP, 1_500),
                net = Money(Currency.EGP, 10_500),
            )
        }
    }

    @Test
    fun recordedResultRejectionCodeAndMultiCurrencyFoodCheckAndCatalogDraft() {
        val defaultRecorded = LocalOperationResult.Recorded(
            operationId = op(1),
            decision = LocalRecordedDecision.APPLIED,
            message = LocalText("OK", "تم"),
        )
        assertNull(defaultRecorded.rejectionCode)
        val rejected = LocalOperationResult.Recorded(
            operationId = op(2),
            decision = LocalRecordedDecision.REJECTED,
            message = LocalText("Already assigned", "معين مسبقاً"),
            rejectionCode = "cash.custodian_assigned",
        )
        assertEquals("cash.custodian_assigned", rejected.rejectionCode)

        // Empty food check accepts non-EGP branch currencies (KWD / SAR)
        val emptyCheck = LocalFoodUiCheck(
            orderId = id(10),
            ownerId = id(11),
            orderStorageRevision = Revision(1),
            activity = "RESTAURANT",
            service = LocalFoodUiService("DINE_IN", "T-1", ""),
            portionCount = 0,
            handoffId = null,
            recipientId = null,
        )
        val kwdEmptyBody = LocalFoodUiBody.Check(
            check = emptyCheck,
            portions = emptyList(),
            originalQuotedTotal = Money(Currency.KWD, 0),
            chargeResolutionRequired = false,
        )
        assertEquals(Currency.KWD, kwdEmptyBody.originalQuotedTotal.currency)

        // Non-EGP deposit & SKU draft validation
        val deposit = LocalCompanyContainerDepositDraft(Money(Currency.SAR, 250), id(20), id(21))
        val skuDraft = LocalCompanySkuDraft(
            publicationId = id(30),
            skuId = id(31),
            productId = id(32),
            baseUnitId = id(33),
            priceRuleId = id(34),
            taxPolicyId = id(35),
            englishName = "Water Bottle",
            arabicName = "زجاجة مياه",
            code = "WTR-01",
            barcodes = listOf("6221000000011"),
            unitPriceEgp = "12.50",
            taxCategory = "VAT15",
            taxPercent = "15",
            taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
            canPurchase = true,
            containerDeposit = deposit,
        )
        skuDraft.validatePublicationInput(Currency.SAR)
        // Currency mismatch between branch currency and deposit currency must still reject
        assertFailsWith<IllegalArgumentException> {
            skuDraft.validatePublicationInput(Currency.EGP)
        }
    }

    @Test
    fun branchReportReadOnlyReceiptAndHistorySkipDirectoryFsyncs() = runTest {
        val forcedPaths = mutableListOf<String>()
        val files = mutableMapOf<String, ByteArray>()
        val dirs = mutableSetOf("receipts")
        val exportId = id(50)
        val initial = LocalBranchReportFileReceipt(
            exportId = exportId,
            receiptId = id(51),
            beginOperationId = op(52),
            finishOperationId = op(53),
            recoveryOperationId = op(54),
            owner = LocalBranchReportFileOwner(id(1), id(2), id(3), id(4), id(5), id(6), 1L, id(7)),
            query = LocalBranchReportFileQuery(LocalBranchReportSection.CASH_SESSIONS.name),
            fileName = "report.csv",
            destinationKind = LocalBranchReportFileDestinationKind.DESKTOP_LOCAL_FILE,
        )
        val disk = object : LocalReportReceiptDisk() {
            override fun entries(directory: String, maximum: Int): List<String> = when (directory) {
                "receipts" -> dirs.filter { it.startsWith("receipts/") }.map { it.removePrefix("receipts/") }
                else -> files.keys.filter { it.startsWith("$directory/") }.map { it.removePrefix("$directory/") }
            }
            override fun makeDirectory(path: String) { dirs += path }
            override fun exists(path: String): Boolean = path in files || path in dirs
            override fun readBounded(path: String, maximum: Int): ByteArray = files.getValue(path).copyOf()
            override fun writeExclusive(path: String, bytes: ByteArray) { files[path] = bytes.copyOf() }
            override fun writeExclusiveAtCommitStart(path: String, bytes: ByteArray, commitStart: LocalReportCommitStart): Boolean {
                if (!commitStart.admit()) return false
                files[path] = bytes.copyOf()
                return true
            }
            override fun identity(path: String): String = "id:$path"
            override fun forceDirectory(path: String) { forcedPaths += path }
            override fun linkComplete(receipt: LocalBranchReportFileReceipt, commitStart: LocalReportCommitStart) = LocalReportLinkOutcome.DURABLE
            override fun verifyPublished(receipt: LocalBranchReportFileReceipt) = true
            override fun recoverPublication(receipt: LocalBranchReportFileReceipt) = LocalReportRecoveredPublication.NOT_VERIFIED
        }

        // Write path still forces directories
        disk.create(initial)
        assertTrue(forcedPaths.isNotEmpty())
        forcedPaths.clear()

        // Read-only receipt(id) and receipts() must NOT call forceDirectory
        assertEquals(initial, disk.receipt(exportId))
        assertEquals(listOf(initial), disk.receipts())
        assertTrue(forcedPaths.isEmpty(), "Expected zero forceDirectory calls on read-only inspection, got $forcedPaths")
    }

    @Test
    fun escPosLocalTimestampAndPeripheralTypedValidation() {
        val instant = UtcInstant.parseCanonical("2026-06-15T12:30:45Z")
        assertEquals("2026-06-15 12:30:45 UTC", EscPosReceiptBuilderV1.formatReceiptUtcTimestamp(instant))
        assertEquals("2026-06-15 14:30:45 UTC+02:00", EscPosReceiptBuilderV1.formatReceiptLocalTimestamp(instant, utcOffsetMinutes = 120))
        assertEquals("2026-06-15 14:30:45 EET", EscPosReceiptBuilderV1.formatReceiptLocalTimestamp(instant, utcOffsetMinutes = 120, zoneLabel = "EET"))
        assertEquals("2026-06-15 07:30:45 UTC-05:00", EscPosReceiptBuilderV1.formatReceiptLocalTimestamp(instant, utcOffsetMinutes = -300))

        val doc = EscPosReceiptBuilderV1.sampleBilingualTestReceipt(
            branchNameEn = "Cairo Main",
            timestampUtc = EscPosReceiptBuilderV1.formatReceiptUtcTimestamp(instant),
            timestampLocal = EscPosReceiptBuilderV1.formatReceiptLocalTimestamp(instant, 120, "EET"),
        )
        val encoded = EscPosReceiptBuilderV1.encodeReceipt(doc).decodeToString()
        assertTrue(encoded.contains("2026-06-15 14:30:45 EET"))

        assertNull(LocalPeripheralStationConfig().validateTyped())
        assertEquals(
            LocalPeripheralConfigError.INVALID_PRINTER_PORT,
            LocalPeripheralStationConfig(printerPort = 0).validateTyped(),
        )
        assertEquals(
            LocalPeripheralConfigError.MISSING_PRINTER_HOST,
            LocalPeripheralStationConfig(printerEnabled = true, printerHost = "").validateTyped(),
        )
        assertEquals(
            LocalPeripheralConfigError.DRAWER_REQUIRES_ESC_POS_PRINTER,
            LocalPeripheralStationConfig(drawerEnabled = true, printerEnabled = false).validateTyped(),
        )
        assertEquals(
            LocalPeripheralConfigError.MISSING_SCANNER_SERIAL_DEVICE,
            LocalPeripheralStationConfig(scannerEnabled = true, scannerProtocol = ScannerProtocolV1.SERIAL_ASCII_CDC, scannerSerialDevice = "").validateTyped(),
        )
        assertEquals(
            LocalPeripheralConfigError.INVALID_SCALE_BAUD_RATE,
            LocalPeripheralStationConfig(
                scaleEnabled = true,
                scaleProtocol = ScaleProtocolV1.SERIAL_CAS_CONTINUOUS,
                scaleSerialDevice = "/dev/ttyUSB0",
                scaleBaudRate = 12345,
            ).validateTyped(),
        )
        val badEndpoint = LocalPeripheralStationConfig(
            printerEnabled = true,
            printerProtocol = LocalPrinterTransportProtocol.ESC_POS_USB,
            printerDeviceEndpoint = "",
        )
        assertEquals(LocalPeripheralConfigError.MISSING_PRINTER_ENDPOINT, badEndpoint.validateTyped())
        assertEquals(LocalPeripheralConfigError.MISSING_PRINTER_ENDPOINT.englishMessage(), badEndpoint.validate())
    }
}
