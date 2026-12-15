package com.ukkera.pos.app.gateway.peripherals

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Creates the Desktop (Windows / macOS / Linux JVM) native peripheral hardware gateway (#731).
 *
 * - TCP/IP port 9100 ESC/POS thermal printer & cash drawer via real `java.net.Socket`.
 * - USB / serial OS device endpoints (`/dev/usb/lp*`, `/dev/ttyUSB*`, `/dev/ttyACM*`, `/dev/cu.*`, `\\.\COM*`).
 * - HID keyboard-wedge barcode scanning + EAN-13 20–29 / RS-232 CAS & Mettler-Toledo SICS scale decoding.
 */
public fun createDesktopPeripheralHardwareGateway(
    initialConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(),
): LocalPeripheralHardwareGateway = LocalPeripheralHardwareDriverBase(
    capabilities = LocalPeripheralDriverCapabilities(
        platformFamily = PlatformFamily.DESKTOP,
        supportsTcpEscPos = true,
        supportsUsbEscPos = true,
        supportsBluetoothEscPos = false,
        supportsSerialScanner = true,
        supportsSerialScale = true,
        transportNotes = LocalText(
            "Desktop native drivers active: TCP/IP 9100 ESC/POS sockets, OS USB/serial device endpoints, HID keyboard-wedge scanner, and EAN-13 / RS-232 CAS & Mettler-Toledo SICS scales.",
            "برامج تشغيل سطح المكتب الأصلية مفعّلة: منافذ شبكة TCP/IP 9100 للطابعات الحرارية، ومنافذ USB/التسلسل، وماسح HID، وموازين EAN-13 وCAS وMettler-Toledo SICS.",
        ),
    ),
    transport = DesktopPeripheralByteTransport,
    initialConfig = initialConfig,
)

internal object DesktopPeripheralByteTransport : LocalPeripheralByteTransport {
    private const val MAX_SERIAL_LINE_BYTES: Int = 256

    override suspend fun sendTcp9100(
        host: String,
        port: Int,
        payload: ByteArray,
        connectTimeoutMs: Int,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = JcaTcpEscPosTransport.send(host, port, payload, connectTimeoutMs, writeTimeoutMs)

    override suspend fun sendUsb(
        deviceEndpoint: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = withContext(Dispatchers.IO) {
        val cleanPath = deviceEndpoint.trim()
        val validationError = validateOsDevicePath(cleanPath)
        if (validationError != null) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(validationError)
        }
        val deviceFile = File(cleanPath)
        if (!deviceFile.exists()) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("USB printer device '$cleanPath' is not attached.")
        }
        var writeStarted = false
        try {
            FileOutputStream(deviceFile).use { out ->
                writeStarted = true
                out.write(payload)
                out.flush()
            }
            LocalPeripheralActionResult.Acknowledged("USB $cleanPath", payload.size)
        } catch (e: IOException) {
            if (!writeStarted) {
                LocalPeripheralActionResult.FailedBeforeDispatch("Failed to open USB printer '$cleanPath': ${e.message ?: "I/O error"}")
            } else {
                LocalPeripheralActionResult.Uncertain(
                    LocalPeripheralUncertainCause.DISCONNECTED,
                    "USB printer write interrupted on '$cleanPath': ${e.message ?: "I/O error"}",
                )
            }
        } catch (e: SecurityException) {
            LocalPeripheralActionResult.FailedBeforeDispatch("OS permission denied for USB device '$cleanPath'.")
        }
    }

    override suspend fun sendBluetooth(
        deviceAddress: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult {
        // On desktop OSes, paired Bluetooth SPP printers are exposed as OS serial devices (e.g. /dev/cu.* or \\.\COM*).
        val clean = deviceAddress.trim()
        if (clean.startsWith("/dev/") || clean.startsWith("\\\\.\\COM", ignoreCase = true)) {
            return sendUsb(clean, payload, writeTimeoutMs)
        }
        return LocalPeripheralActionResult.FailedBeforeDispatch(
            "On desktop, bind Bluetooth SPP printers via their OS serial port path (e.g. /dev/cu.* or \\\\.\\COM3).",
        )
    }

    override suspend fun readSerialLine(
        devicePath: String,
        baudRate: Int,
        timeoutMs: Int,
        pollCommand: ByteArray?,
    ): LocalSerialReadOutcome = withContext(Dispatchers.IO) {
        val cleanPath = devicePath.trim()
        val validationError = validateOsDevicePath(cleanPath)
        if (validationError != null) {
            return@withContext LocalSerialReadOutcome.Unavailable(validationError)
        }
        val deviceFile = File(cleanPath)
        if (!deviceFile.exists()) {
            return@withContext LocalSerialReadOutcome.Unavailable("Serial device '$cleanPath' is not attached.")
        }
        try {
            if (pollCommand != null && pollCommand.isNotEmpty()) {
                FileOutputStream(deviceFile).use { out ->
                    out.write(pollCommand)
                    out.flush()
                }
            }
            val deadlineNanos = System.nanoTime() + timeoutMs.coerceIn(100, 10_000) * 1_000_000L
            val collected = ByteArrayOutputStream(64)
            FileInputStream(deviceFile).use { input ->
                while (System.nanoTime() < deadlineNanos && collected.size() < MAX_SERIAL_LINE_BYTES) {
                    val available = input.available()
                    if (available > 0) {
                        val b = input.read()
                        if (b < 0) break
                        collected.write(b)
                        if (b == 0x0A || (b == 0x0D && input.available() == 0)) {
                            break
                        }
                    } else {
                        delay(10L)
                    }
                }
            }
            val bytes = collected.toByteArray()
            if (bytes.isEmpty()) {
                LocalSerialReadOutcome.Unavailable("No serial frame received from '$cleanPath' within ${timeoutMs} ms.")
            } else {
                LocalSerialReadOutcome.Line(bytes)
            }
        } catch (e: IOException) {
            LocalSerialReadOutcome.Unavailable("Serial I/O error on '$cleanPath': ${e.message ?: "I/O error"}")
        } catch (e: SecurityException) {
            LocalSerialReadOutcome.Unavailable("OS permission denied for serial device '$cleanPath'.")
        }
    }

    internal fun validateOsDevicePath(path: String): String? {
        if (path.isEmpty() || path.length > 160) return "Invalid OS device path."
        if (path.contains("..") || path.any { it.code < 0x20 }) return "Device path contains disallowed characters or traversal."
        val isUnixDevice = path.startsWith("/dev/")
        val isWindowsCom = path.startsWith("\\\\.\\COM", ignoreCase = true) || path.startsWith("COM", ignoreCase = true)
        if (!isUnixDevice && !isWindowsCom) {
            return "Desktop USB/serial endpoint must be an OS device node (/dev/... or \\\\.\\COMn)."
        }
        return null
    }
}
