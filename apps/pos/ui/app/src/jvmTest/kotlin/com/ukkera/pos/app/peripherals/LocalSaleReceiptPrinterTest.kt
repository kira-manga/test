package com.ukkera.pos.app.peripherals

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LocalSaleReceiptPrinterTest {
    private class FakePeripheralGateway(
        initialConfig: LocalPeripheralStationConfig,
        var printOutcome: LocalPeripheralActionResult = LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 256),
        var kickOutcome: LocalPeripheralActionResult = LocalPeripheralActionResult.Acknowledged("TCP 192.168.1.50:9100", 5),
    ) : LocalPeripheralHardwareGateway {
        private val _config = MutableStateFlow(initialConfig)
        override val config: StateFlow<LocalPeripheralStationConfig> = _config.asStateFlow()
        override val capabilities = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.DESKTOP,
            supportsTcpEscPos = true,
            supportsUsbEscPos = false,
            supportsBluetoothEscPos = false,
            supportsSerialScanner = false,
            supportsSerialScale = false,
            transportNotes = LocalText("Test", "اختبار"),
        )
        val printedDocs = mutableListOf<LocalReceiptPrintDocument>()
        val kickedPurposes = mutableListOf<String>()

        override fun updateConfig(config: LocalPeripheralStationConfig): Result<Unit> {
            _config.value = config
            return Result.success(Unit)
        }

        override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult {
            printedDocs += document
            return printOutcome
        }

        override suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult {
            kickedPurposes += purpose
            return kickOutcome
        }

        override suspend fun readLiveScaleWeight(kilogramUnitId: DomainId, requirePositiveSaleWeight: Boolean) =
            LocalLiveScaleReadResult.Unavailable("unused")

        override fun decodeSerialScannerChunk(chunk: ByteArray): List<ScannerDecodeResultV1> = emptyList()

        override fun parseSerialScaleFrame(frameBytes: ByteArray, kilogramUnitId: DomainId, requirePositiveSaleWeight: Boolean): ScaleDecodeResultV1 =
            error("unused")
    }

    private fun sampleSummary(paymentMethod: String = "CASH") = LocalSaleReceiptSummary(
        saleId = DomainId("00000000-0000-4000-8000-000000000501"),
        orderId = DomainId("00000000-0000-4000-8000-000000000502"),
        receiptNumber = "RCP-00000000",
        branchNameEn = "Cairo Downtown",
        cashierName = "Sara",
        timestampUtc = "2026-12-16T12:00:00Z",
        lines = listOf(LocalReceiptLineItem("Arabic Coffee", "قهوة عربي", "2", "120.00 EGP")),
        subtotalText = "120.00 EGP",
        totalText = "120.00 EGP",
        paymentMethodCode = paymentMethod,
        paidText = "150.00 EGP",
        changeText = "30.00 EGP",
    )

    @Test
    fun cashSalePrintsAndKicksDrawerWhenBothEnabledAndNeverKicksOnReprintOrCard() = runBlocking {
        val gateway = FakePeripheralGateway(
            LocalPeripheralStationConfig(
                printerEnabled = true,
                printerHost = "192.168.1.50",
                drawerEnabled = true,
            ),
        )
        // 1. Initial CASH sale -> prints + kicks drawer
        val cashStatus = LocalSaleReceiptPrinter.dispatchSaleReceipt(gateway, sampleSummary("CASH"), isReprint = false)
        assertIs<LocalReceiptDispatchStatus.Dispatched>(cashStatus)
        assertEquals(1, gateway.printedDocs.size)
        assertTrue(gateway.printedDocs[0].kickDrawerOnPrint)
        assertFalse(gateway.printedDocs[0].isReprint)

        // 2. Reprint of CASH sale -> marked reprint, NEVER kicks drawer
        val reprintStatus = LocalSaleReceiptPrinter.dispatchSaleReceipt(gateway, sampleSummary("CASH"), isReprint = true, reprintSequence = 1)
        assertIs<LocalReceiptDispatchStatus.Dispatched>(reprintStatus)
        assertEquals(2, gateway.printedDocs.size)
        assertFalse(gateway.printedDocs[1].kickDrawerOnPrint)
        assertTrue(gateway.printedDocs[1].isReprint)
        assertEquals(1, gateway.printedDocs[1].reprintSequence)

        // 3. Initial EXTERNAL/Card sale -> prints, NEVER kicks drawer
        val cardStatus = LocalSaleReceiptPrinter.dispatchSaleReceipt(gateway, sampleSummary("EXTERNAL"), isReprint = false)
        assertIs<LocalReceiptDispatchStatus.Dispatched>(cardStatus)
        assertEquals(3, gateway.printedDocs.size)
        assertFalse(gateway.printedDocs[2].kickDrawerOnPrint)
    }

    @Test
    fun unconfiguredOrOfflineHardwareReturnsNonBlockingFeedback() = runBlocking {
        val disabled = FakePeripheralGateway(LocalPeripheralStationConfig(printerEnabled = false, drawerEnabled = false))
        val notCfg = LocalSaleReceiptPrinter.dispatchSaleReceipt(disabled, sampleSummary(), isReprint = false)
        assertIs<LocalReceiptDispatchStatus.NotConfigured>(notCfg)
        assertFalse(notCfg.caution)
        assertTrue(disabled.printedDocs.isEmpty())

        val offline = FakePeripheralGateway(
            LocalPeripheralStationConfig(printerEnabled = true, printerHost = "192.168.1.50", drawerEnabled = true),
            printOutcome = LocalPeripheralActionResult.Uncertain(LocalPeripheralUncertainCause.PAPER_OUT, "Paper empty"),
            kickOutcome = LocalPeripheralActionResult.FailedBeforeDispatch("Connection refused"),
        )
        val fault = LocalSaleReceiptPrinter.dispatchSaleReceipt(offline, sampleSummary(), isReprint = false)
        assertIs<LocalReceiptDispatchStatus.HardwareFault>(fault)
        assertTrue(fault.caution)

        val kickFault = LocalSaleReceiptPrinter.dispatchDrawerKick(offline, "No Sale")
        assertIs<LocalReceiptDispatchStatus.HardwareFault>(kickFault)
        assertEquals(listOf("No Sale"), offline.kickedPurposes)
    }

    @Test
    fun kitchenKdsSuppressesDrawerKickDefaultReprintReportsOneAndCancellationPropagates(): Unit = runBlocking {
        // 1. LAN_KITCHEN_KDS never kicks cash drawer even if drawerEnabled = true
        val kdsGateway = FakePeripheralGateway(
            LocalPeripheralStationConfig(
                printerEnabled = true,
                printerProtocol = LocalPrinterTransportProtocol.LAN_KITCHEN_KDS,
                printerHost = "192.168.1.55",
                drawerEnabled = true,
            ),
        )
        val kdsKick = LocalSaleReceiptPrinter.dispatchDrawerKick(kdsGateway, "No Sale")
        assertIs<LocalReceiptDispatchStatus.NotConfigured>(kdsKick)
        assertTrue(kdsGateway.kickedPurposes.isEmpty())

        val kdsReceipt = LocalSaleReceiptPrinter.dispatchSaleReceipt(kdsGateway, sampleSummary("CASH"), isReprint = false)
        assertIs<LocalReceiptDispatchStatus.Dispatched>(kdsReceipt)
        assertFalse(kdsGateway.printedDocs[0].kickDrawerOnPrint)

        // 2. Default reprintSequence = 0 is coerced to #1 in BOTH document and operator feedback
        val posGateway = FakePeripheralGateway(
            LocalPeripheralStationConfig(
                printerEnabled = true,
                printerHost = "192.168.1.50",
                drawerEnabled = true,
            ),
        )
        val defaultReprint = LocalSaleReceiptPrinter.dispatchSaleReceipt(posGateway, sampleSummary("CASH"), isReprint = true)
        assertIs<LocalReceiptDispatchStatus.Dispatched>(defaultReprint)
        assertEquals(1, posGateway.printedDocs[0].reprintSequence)
        assertTrue(defaultReprint.message.english.contains("#1"))
        assertFalse(defaultReprint.message.english.contains("#0"))

        // 3. Zero-payable ("NONE") never kicks drawer
        val zeroStatus = LocalSaleReceiptPrinter.dispatchSaleReceipt(posGateway, sampleSummary("NONE"), isReprint = false)
        assertIs<LocalReceiptDispatchStatus.Dispatched>(zeroStatus)
        assertFalse(posGateway.printedDocs[1].kickDrawerOnPrint)

        // 4. CancellationException is propagated, never swallowed
        val cancellingGateway = object : LocalPeripheralHardwareGateway by posGateway {
            override suspend fun printReceipt(document: LocalReceiptPrintDocument): LocalPeripheralActionResult =
                throw CancellationException("print cancelled")
            override suspend fun kickCashDrawer(purpose: String): LocalPeripheralActionResult =
                throw CancellationException("kick cancelled")
        }
        assertFailsWith<CancellationException> {
            LocalSaleReceiptPrinter.dispatchSaleReceipt(cancellingGateway, sampleSummary("CASH"), isReprint = false)
        }
        assertFailsWith<CancellationException> {
            LocalSaleReceiptPrinter.dispatchDrawerKick(cancellingGateway, "No Sale")
        }
    }
}
