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
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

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
    private val WINDOWS_COM_REGEX: Regex = Regex("^(\\\\\\\\\\.\\\\)?COM[1-9][0-9]{0,2}$", RegexOption.IGNORE_CASE)
    private val UNIX_DEVICE_REGEX: Regex = Regex(
        "^/dev/(usb/lp[0-9]+|lp[0-9]+|ttyUSB[0-9]+|ttyACM[0-9]+|ttyS[0-9]+|cu\\.[A-Za-z0-9._-]+|tty\\.[A-Za-z0-9._-]+|rfcomm[0-9]+)$",
    )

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
        val targetError = validateExistingDeviceTarget(cleanPath)
        if (targetError != null) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(targetError)
        }
        val deviceFile = File(cleanPath)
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
        // On desktop OSes, paired Bluetooth SPP printers are exposed as OS serial devices (e.g. /dev/rfcomm0, /dev/cu.*, or \\.\COM3).
        val clean = deviceAddress.trim()
        if (validateOsDevicePath(clean) == null) {
            return sendUsb(clean, payload, writeTimeoutMs)
        }
        return LocalPeripheralActionResult.FailedBeforeDispatch(
            "On desktop, bind Bluetooth SPP printers via their OS serial port path (e.g. /dev/rfcomm0, /dev/cu.*, or \\\\.\\COM3).",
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
        val targetError = validateExistingDeviceTarget(cleanPath)
        if (targetError != null) {
            return@withContext LocalSerialReadOutcome.Unavailable(targetError)
        }
        configureOsSerialPort(cleanPath, baudRate.coerceIn(1_200, 921_600))
        val deviceFile = File(cleanPath)
        try {
            // Keep a single bidirectional OS descriptor open across TX and RX so DTR/RTS
            // lines are not toggled between sending the scale poll command and reading the reply.
            RandomAccessFile(deviceFile, "rw").use { raf ->
                if (pollCommand != null && pollCommand.isNotEmpty()) {
                    raf.write(pollCommand)
                }
                val deadlineNanos = System.nanoTime() + timeoutMs.coerceIn(100, 10_000) * 1_000_000L
                val collected = ByteArrayOutputStream(64)
                val fdStream = FileInputStream(raf.fd)
                while (System.nanoTime() < deadlineNanos && collected.size() < MAX_SERIAL_LINE_BYTES) {
                    val available = fdStream.available()
                    if (available > 0) {
                        val b = fdStream.read()
                        if (b < 0) break
                        collected.write(b)
                        if (b == 0x0A || (b == 0x0D && fdStream.available() == 0)) {
                            break
                        }
                    } else {
                        delay(10L)
                    }
                }
                val bytes = collected.toByteArray()
                if (bytes.isEmpty()) {
                    LocalSerialReadOutcome.Unavailable("No serial frame received from '$cleanPath' within ${timeoutMs} ms.")
                } else {
                    LocalSerialReadOutcome.Line(bytes)
                }
            }
        } catch (e: IOException) {
            LocalSerialReadOutcome.Unavailable("Serial I/O error on '$cleanPath': ${e.message ?: "I/O error"}")
        } catch (e: SecurityException) {
            LocalSerialReadOutcome.Unavailable("OS permission denied for serial device '$cleanPath'.")
        }
    }

    internal fun validateOsDevicePath(
        path: String,
        osName: String = System.getProperty("os.name").orEmpty(),
    ): String? {
        if (path.isEmpty() || path.length > 160) return "Invalid OS device path."
        if (path.contains("..") || path.any { it.code < 0x20 || it.isWhitespace() }) {
            return "Device path contains disallowed characters or traversal."
        }
        val isWindows = osName.contains("windows", ignoreCase = true)
        if (isWindows) {
            if (!WINDOWS_COM_REGEX.matches(path)) {
                return "Windows serial/USB endpoint must be a COM port (COM1–COM999 or \\\\.\\COM1–\\\\.\\COM999)."
            }
            return null
        }
        if (!UNIX_DEVICE_REGEX.matches(path)) {
            return "Unix USB/serial endpoint must be an allowlisted printer/serial device under /dev/ (e.g. /dev/usb/lp0, /dev/ttyUSB0, /dev/ttyACM0, /dev/cu.*)."
        }
        return null
    }

    internal fun validateExistingDeviceTarget(
        cleanPath: String,
        osName: String = System.getProperty("os.name").orEmpty(),
    ): String? {
        val isWindows = osName.contains("windows", ignoreCase = true)
        if (isWindows) {
            if (!File(cleanPath).exists()) {
                return "Serial/USB device '$cleanPath' is not attached."
            }
            return null
        }
        val parsedPath = try {
            Path.of(cleanPath)
        } catch (e: InvalidPathException) {
            return "Invalid device path '$cleanPath'."
        }
        if (!Files.exists(parsedPath)) {
            return "USB/serial device '$cleanPath' is not attached."
        }
        val realPath = try {
            parsedPath.toRealPath()
        } catch (e: IOException) {
            return "Could not resolve device target '$cleanPath'."
        }
        if (!realPath.startsWith(Path.of("/dev"))) {
            return "Device path '$cleanPath' resolves outside /dev/ and is refused."
        }
        if (Files.isRegularFile(realPath) || Files.isDirectory(realPath)) {
            return "Device path '$cleanPath' resolves to a regular file or directory, not a character device."
        }
        return null
    }

    private fun configureOsSerialPort(cleanPath: String, baudRate: Int) {
        val osName = System.getProperty("os.name").orEmpty()
        val cmd = when {
            osName.contains("windows", ignoreCase = true) -> {
                val comName = cleanPath.removePrefix("\\\\.\\").uppercase()
                listOf("cmd.exe", "/c", "mode", "$comName:", "BAUD=$baudRate", "PARITY=n", "DATA=8", "STOP=1")
            }
            osName.contains("mac", ignoreCase = true) || osName.contains("darwin", ignoreCase = true) ->
                listOf("stty", "-f", cleanPath, baudRate.toString(), "raw", "-echo", "cs8", "-cstopb", "-parenb")
            else ->
                listOf("stty", "-F", cleanPath, baudRate.toString(), "raw", "-echo", "cs8", "-cstopb", "-parenb")
        }
        runCatching {
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            if (!proc.waitFor(1_500L, TimeUnit.MILLISECONDS)) {
                proc.destroyForcibly()
            }
        }
    }
}
