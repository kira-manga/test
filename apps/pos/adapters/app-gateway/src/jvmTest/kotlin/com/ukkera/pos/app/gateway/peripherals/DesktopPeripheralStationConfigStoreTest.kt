package com.ukkera.pos.app.gateway.peripherals

import com.ukkera.pos.app.peripherals.LocalDrawerPin
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPrinterTransportProtocol
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPeripheralStationConfigStoreTest {
    @Test
    fun persistsAndReloadsStationPeripheralConfigWithOwnerOnlyPermissions() {
        val dir = Files.createTempDirectory("ukkera-peripheral-store-test-")
        try {
            val store = DesktopPeripheralStationConfigStore(dir)
            assertNull(store.load())

            val expected = LocalPeripheralStationConfig(
                printerEnabled = true,
                printerProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                printerHost = "192.168.10.50",
                printerPort = 9100,
                printerColumns = 42,
                drawerEnabled = true,
                drawerPin = LocalDrawerPin.PIN_2,
                scannerEnabled = true,
                scannerProtocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
                scannerTerminator = ScannerLineTerminatorV1.CR_OR_LF,
                scannerSerialDevice = "/dev/ttyUSB0",
                scaleEnabled = true,
            )
            assertTrue(store.save(expected).isSuccess)
            val loaded = assertNotNull(store.load())
            assertEquals(expected, loaded)

            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                val file = dir.resolve(LocalPeripheralStationConfigCodecV1.FILE_NAME)
                assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dir)))
                assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun gatewayRestoresSavedConfigOnRestartAndRefusesCorruptFiles() {
        val dir = Files.createTempDirectory("ukkera-peripheral-gw-restart-")
        try {
            val store = DesktopPeripheralStationConfigStore(dir)
            val first = createDesktopPeripheralHardwareGateway(configStore = store)
            val updated = LocalPeripheralStationConfig(
                printerEnabled = true,
                printerProtocol = LocalPrinterTransportProtocol.ESC_POS_TCP_9100,
                printerHost = "192.168.50.25",
                printerPort = 9100,
                printerColumns = 42,
            )
            assertTrue(first.updateConfig(updated).isSuccess)

            val restarted = createDesktopPeripheralHardwareGateway(configStore = store)
            assertEquals(updated, restarted.config.value)

            // Corrupt JSON fails closed to null without throwing.
            Files.writeString(dir.resolve(LocalPeripheralStationConfigCodecV1.FILE_NAME), "{not-valid-json")
            assertNull(store.load())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
