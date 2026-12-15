package com.ukkera.pos.app.gateway.peripherals

import com.ukkera.pos.app.peripherals.EscPosReceiptBuilderV1
import com.ukkera.pos.app.peripherals.LocalDrawerPin
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.app.peripherals.LocalReceiptLineItem
import com.ukkera.pos.app.peripherals.LocalReceiptPrintDocument
import com.ukkera.pos.catalog.ScaleDecodeFailureV1
import com.ukkera.pos.catalog.ScaleDecodeResultV1
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Deterministic loopback-socket and protocol tests for Wave 3b real OS peripheral drivers (#731).
 */
class DesktopPeripheralHardwareGatewayTest {

    private val kgUnitId = DomainId("00000000-0000-4000-8000-000000000001")

    @Test
    fun tcp9100EscPosBilingualReceiptAndReprintBannerTransmitOverRealLoopbackSocket() = runTest {
        val captured = ByteArrayOutputStream()
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val reader = thread(start = true) {
                server.accept().use { client ->
                    client.getInputStream().copyTo(captured)
                }
            }
            val gateway = createDesktopPeripheralHardwareGateway()
            val updated = gateway.updateConfig(
                LocalPeripheralStationConfig(
                    printerEnabled = true,
                    printerProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                    printerHost = "127.0.0.1",
                    printerPort = server.localPort,
                    printerColumns = 42,
                    drawerEnabled = true,
                    drawerPin = LocalDrawerPin.PIN_2,
                ),
            )
            assertTrue(updated.isSuccess)

            val doc = LocalReceiptPrintDocument(
                branchNameEn = "Cairo Downtown Branch",
                branchNameAr = "فرع وسط البلد القاهرة",
                receiptNumber = "INV-2026-00042",
                timestampUtc = "2026-12-15T12:30:00Z",
                cashierName = "Omar",
                lines = listOf(
                    LocalReceiptLineItem(
                        nameEn = "Espresso Double",
                        nameAr = "إسبريسو دبل",
                        quantityText = "2",
                        amountText = "120.00",
                    ),
                ),
                subtotalText = "120.00",
                taxText = "16.80",
                totalText = "136.80",
                paidText = "150.00",
                changeText = "13.20",
                isReprint = true,
                reprintSequence = 2,
                footerNoteEn = "Thank you for visiting",
                footerNoteAr = "شكرًا لزيارتكم",
                kickDrawerOnPrint = false,
            )

            val result = gateway.printReceipt(doc)
            reader.join(5_000)

            val ack = assertIs<LocalPeripheralActionResult.Acknowledged>(result)
            val wire = captured.toByteArray()
            assertEquals(wire.size, ack.bytesTransferred)
            assertTrue(wire.size >= 40)
            // Starts with ESC @ (1B 40)
            assertEquals(0x1B.toByte(), wire[0])
            assertEquals(0x40.toByte(), wire[1])
            // Ends with GS V 66 0 partial cut (1D 56 42 00)
            assertContentEquals(
                EscPosReceiptBuilderV1.CMD_PARTIAL_CUT,
                wire.copyOfRange(wire.size - 4, wire.size),
            )
            val utf8 = wire.decodeToString()
            assertTrue(utf8.contains("Cairo Downtown Branch"))
            assertTrue(utf8.contains("فرع وسط البلد القاهرة"))
            assertTrue(utf8.contains("INV-2026-00042"))
            assertTrue(utf8.contains("MARKED REPRINT #2"))
            assertTrue(utf8.contains("نسخة مطبوعة #2"))
            assertTrue(utf8.contains("إسبريسو دبل"))
            assertTrue(utf8.contains("136.80"))
        }
    }

    @Test
    fun tcp9100CashDrawerKickEmitsExactEscPPulseForPin2AndPin5() = runTest {
        for ((pin, expectedPinByte) in listOf(LocalDrawerPin.PIN_2 to 0x00.toByte(), LocalDrawerPin.PIN_5 to 0x01.toByte())) {
            val captured = ByteArrayOutputStream()
            ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
                val reader = thread(start = true) {
                    server.accept().use { client ->
                        client.getInputStream().copyTo(captured)
                    }
                }
                val gateway = createDesktopPeripheralHardwareGateway()
                assertTrue(
                    gateway.updateConfig(
                        LocalPeripheralStationConfig(
                            printerEnabled = true,
                            printerProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                            printerHost = "127.0.0.1",
                            printerPort = server.localPort,
                            drawerEnabled = true,
                            drawerPin = pin,
                            drawerOnTimeUnits = 25,
                            drawerOffTimeUnits = 250,
                        ),
                    ).isSuccess,
                )

                val result = gateway.kickCashDrawer("Cash sale change drawer kick")
                reader.join(5_000)

                val ack = assertIs<LocalPeripheralActionResult.Acknowledged>(result)
                assertEquals(5, ack.bytesTransferred)
                assertContentEquals(
                    byteArrayOf(0x1B, 0x70, expectedPinByte, 25.toByte(), 250.toByte()),
                    captured.toByteArray(),
                )
            }
        }
    }

    @Test
    fun refusedTcpConnectionAndDisabledPrinterFailClosedBeforeDispatch() = runTest {
        val unusedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val gateway = createDesktopPeripheralHardwareGateway()

        // Disabled by default -> FailedBeforeDispatch
        val disabledResult = gateway.printReceipt(EscPosReceiptBuilderV1.sampleBilingualTestReceipt("Branch"))
        assertIs<LocalPeripheralActionResult.FailedBeforeDispatch>(disabledResult)

        // Enabled against closed loopback port -> FailedBeforeDispatch (never Uncertain or Acknowledged)
        assertTrue(
            gateway.updateConfig(
                LocalPeripheralStationConfig(
                    printerEnabled = true,
                    printerProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                    printerHost = "127.0.0.1",
                    printerPort = unusedPort,
                    printerConnectTimeoutMs = 1_000,
                ),
            ).isSuccess,
        )
        val refused = gateway.printReceipt(EscPosReceiptBuilderV1.sampleBilingualTestReceipt("Branch"))
        assertIs<LocalPeripheralActionResult.FailedBeforeDispatch>(refused)
    }

    @Test
    fun serialScannerAndCasToledoScaleProtocolsParseExactAndRejectUnstableOrOverload() {
        val gateway = createDesktopPeripheralHardwareGateway()
        assertTrue(
            gateway.updateConfig(
                LocalPeripheralStationConfig(
                    scannerEnabled = true,
                    scannerProtocol = ScannerProtocolV1.SERIAL_ASCII_CDC,
                    scannerTerminator = ScannerLineTerminatorV1.CRLF,
                    scannerSerialDevice = "/dev/ttyACM0",
                    scaleEnabled = true,
                    scaleProtocol = ScaleProtocolV1.SERIAL_CAS_CONTINUOUS,
                    scaleSerialDevice = "/dev/ttyUSB0",
                    scaleBaudRate = 9600,
                ),
            ).isSuccess,
        )

        // Chunked serial ASCII scanner preserving leading zeros
        val part1 = gateway.decodeSerialScannerChunk("00048".encodeToByteArray())
        assertTrue(part1.isEmpty())
        val part2 = gateway.decodeSerialScannerChunk("12345\r\n".encodeToByteArray())
        assertEquals(1, part2.size)
        val decodedScan = assertIs<ScannerDecodeResultV1.Decoded>(part2.single())
        assertEquals("0004812345", decodedScan.barcode.original)

        // CAS stable weight: 1.250 kg
        val casOk = assertIs<ScaleDecodeResultV1.StableWeight>(
            gateway.parseSerialScaleFrame("ST,GS,+  1.250kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(1_250_000L, casOk.reading.canonicalKgQuantity.scaled)
        // CAS unstable motion -> fail closed
        val casMotion = assertIs<ScaleDecodeResultV1.Rejected>(
            gateway.parseSerialScaleFrame("US,GS,+  1.250kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleDecodeFailureV1.UNSTABLE_WEIGHT, casMotion.reason)

        // Switch to Mettler-Toledo MT-SICS
        assertTrue(
            gateway.updateConfig(
                gateway.config.value.copy(scaleProtocol = ScaleProtocolV1.SERIAL_TOLEDO_SICS),
            ).isSuccess,
        )
        val sicsOk = assertIs<ScaleDecodeResultV1.StableWeight>(
            gateway.parseSerialScaleFrame("S S     2.350 kg\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(2_350_000L, sicsOk.reading.canonicalKgQuantity.scaled)
        val sicsOverload = assertIs<ScaleDecodeResultV1.Rejected>(
            gateway.parseSerialScaleFrame("S +\r\n".encodeToByteArray(), kgUnitId),
        )
        assertEquals(ScaleDecodeFailureV1.OVERLOAD, sicsOverload.reason)
    }

    @Test
    fun printReceiptWithKickDrawerOnPrintFailsClosedWhenDrawerDisabledOrKitchenKds() = runTest {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val gateway = createDesktopPeripheralHardwareGateway()

            // 1. Receipt printer enabled, drawer disabled -> kickDrawerOnPrint=true MUST fail closed!
            assertTrue(
                gateway.updateConfig(
                    LocalPeripheralStationConfig(
                        printerEnabled = true,
                        printerProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                        printerHost = "127.0.0.1",
                        printerPort = server.localPort,
                        drawerEnabled = false,
                    ),
                ).isSuccess,
            )
            val docWithKick = EscPosReceiptBuilderV1.sampleBilingualTestReceipt("Branch").copy(kickDrawerOnPrint = true)
            val refusedDisabled = gateway.printReceipt(docWithKick)
            assertIs<LocalPeripheralActionResult.FailedBeforeDispatch>(refusedDisabled)

            // 2. Kitchen KDS printer -> kickDrawerOnPrint=true MUST fail closed!
            assertTrue(
                gateway.updateConfig(
                    LocalPeripheralStationConfig(
                        printerEnabled = true,
                        printerProtocol = LocalPrinterTransportProtocol.LAN_KITCHEN_KDS,
                        printerHost = "127.0.0.1",
                        printerPort = server.localPort,
                        drawerEnabled = false,
                    ),
                ).isSuccess,
            )
            val refusedKds = gateway.printReceipt(docWithKick)
            assertIs<LocalPeripheralActionResult.FailedBeforeDispatch>(refusedKds)

            // 3. Receipt printer + drawerEnabled=true -> succeeds and transmits trailing ESC p pulse!
            val captured = ByteArrayOutputStream()
            val reader = thread(start = true) {
                server.accept().use { client -> client.getInputStream().copyTo(captured) }
            }
            assertTrue(
                gateway.updateConfig(
                    LocalPeripheralStationConfig(
                        printerEnabled = true,
                        printerProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                        printerHost = "127.0.0.1",
                        printerPort = server.localPort,
                        drawerEnabled = true,
                        drawerPin = LocalDrawerPin.PIN_2,
                        drawerOnTimeUnits = 25,
                        drawerOffTimeUnits = 250,
                    ),
                ).isSuccess,
            )
            val ack = assertIs<LocalPeripheralActionResult.Acknowledged>(gateway.printReceipt(docWithKick))
            reader.join(5_000)
            val wire = captured.toByteArray()
            assertEquals(wire.size, ack.bytesTransferred)
            assertContentEquals(
                byteArrayOf(0x1B, 0x70, 0x00, 25.toByte(), 250.toByte()),
                wire.copyOfRange(wire.size - 5, wire.size),
            )
        }
    }

    @Test
    fun desktopDevicePathValidationEnforcesStrictOsAllowlistAndRejectsRelativeOrRegularFiles() {
        // Strict Unix allowlist
        assertNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/usb/lp0", osName = "Linux"))
        assertNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/ttyUSB0", osName = "Linux"))
        assertNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/ttyACM1", osName = "Linux"))
        assertNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/rfcomm0", osName = "Linux"))
        assertNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/cu.usbserial-1410", osName = "Mac OS X"))

        // Reject arbitrary relative files starting with "com" on ALL OSes!
        for (os in listOf("Linux", "Mac OS X", "Windows 11")) {
            assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("company.db", osName = os))
            assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("com/data.bin", osName = os))
            assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("common.json", osName = os))
            assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/../etc/passwd", osName = os))
            assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("/tmp/fake-printer.bin", osName = os))
        }

        // Reject non-printer/non-serial /dev/ nodes on Unix and COM ports on Unix
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/shm/evil", osName = "Linux"))
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/sda", osName = "Linux"))
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("COM3", osName = "Linux"))
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("\\\\.\\COM3", osName = "Linux"))

        // Strict Windows COM allowlist
        assertNull(DesktopPeripheralByteTransport.validateOsDevicePath("COM3", osName = "Windows 11"))
        assertNull(DesktopPeripheralByteTransport.validateOsDevicePath("\\\\.\\COM12", osName = "Windows 11"))
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("COM0", osName = "Windows 11"))
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("COM1000", osName = "Windows 11"))
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("\\\\.\\COM3_evil", osName = "Windows 11"))
        assertNotNull(DesktopPeripheralByteTransport.validateOsDevicePath("/dev/ttyUSB0", osName = "Windows 11"))

        // Regular files outside /dev/ fail existing-target check on Unix
        val tempFile = Files.createTempFile("ukkera-device-test-", ".bin")
        try {
            assertNotNull(DesktopPeripheralByteTransport.validateExistingDeviceTarget(tempFile.toString(), osName = "Linux"))
        } finally {
            Files.deleteIfExists(tempFile)
        }
    }
}
