package com.ukkera.pos.app.gateway.peripherals

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import com.ukkera.pos.app.ui.BilingualRtlCodeIsolation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Owner-only station-local persistence for Desktop [LocalPeripheralStationConfig] across Linux,
 * macOS, and Windows. Uses atomic temp-file replacement and mode `0600`/`0700` on POSIX.
 * Never used in `TRAINING` mode.
 */
public class DesktopPeripheralStationConfigStore(
    private val directory: Path = defaultDirectory(),
) : LocalPeripheralStationConfigStore {
    private val lock = ReentrantLock()
    private val configFile: Path get() = directory.resolve(LocalPeripheralStationConfigCodecV1.FILE_NAME)
    private val posixSupported: Boolean = FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

    override fun load(): LocalPeripheralStationConfig? = lock.withLock {
        try {
            if (!Files.exists(configFile, LinkOption.NOFOLLOW_LINKS)) return null
            if (Files.isSymbolicLink(directory) || Files.isSymbolicLink(configFile)) return null
            if (!Files.isRegularFile(configFile, LinkOption.NOFOLLOW_LINKS)) return null
            val size = Files.size(configFile)
            if (size <= 0L || size > LocalPeripheralStationConfigCodecV1.MAX_BYTES) return null
            LocalPeripheralStationConfigCodecV1.decodeBytes(Files.readAllBytes(configFile))
        } catch (_: Exception) {
            null
        }
    }

    override fun save(config: LocalPeripheralStationConfig): Result<Unit> = lock.withLock {
        val bytes = try {
            LocalPeripheralStationConfigCodecV1.encodeBytes(config)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val tempFile = directory.resolve(".${LocalPeripheralStationConfigCodecV1.FILE_NAME}.${UUID.randomUUID()}.tmp")
        try {
            if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectories(directory)
            }
            if (Files.isSymbolicLink(directory) || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                return Result.failure(IOException("Station peripheral config directory is not a plain directory."))
            }
            if (posixSupported) {
                Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"))
            }
            if (Files.isSymbolicLink(configFile)) {
                return Result.failure(IOException("Refusing symlink at station peripheral config file."))
            }
            FileChannel.open(tempFile, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
                val buf = ByteBuffer.wrap(bytes)
                while (buf.hasRemaining()) channel.write(buf)
                channel.force(true)
            }
            if (posixSupported) {
                Files.setPosixFilePermissions(tempFile, PosixFilePermissions.fromString("rw-------"))
            }
            try {
                Files.move(tempFile, configFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tempFile, configFile, StandardCopyOption.REPLACE_EXISTING)
            }
            if (posixSupported && Files.isRegularFile(configFile, LinkOption.NOFOLLOW_LINKS)) {
                Files.setPosixFilePermissions(configFile, PosixFilePermissions.fromString("rw-------"))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            runCatching { Files.deleteIfExists(tempFile) }
            Result.failure(e)
        }
    }

    public companion object {
        public fun defaultDirectory(): Path {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            val home = System.getProperty("user.home").orEmpty().ifBlank { "." }
            return when {
                os.contains("win") -> {
                    val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Local"
                    Path.of(base, "UkkeraPOS", LocalPeripheralStationConfigCodecV1.DIR_NAME)
                }
                os.contains("mac") || os.contains("darwin") ->
                    Path.of(home, "Library", "Application Support", "UkkeraPOS", LocalPeripheralStationConfigCodecV1.DIR_NAME)
                else -> {
                    val xdg = System.getenv("XDG_STATE_HOME")?.takeIf { it.isNotBlank() }
                        ?: System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                        ?: "$home/.local/state"
                    Path.of(xdg, "ukkera-pos", LocalPeripheralStationConfigCodecV1.DIR_NAME)
                }
            }.toAbsolutePath().normalize()
        }
    }
}

/**
 * Creates the Desktop (Windows / macOS / Linux JVM) native peripheral hardware gateway (#731).
 *
 * - TCP/IP port 9100 ESC/POS thermal printer & cash drawer via real `java.net.Socket`.
 * - USB / serial & paired Bluetooth SPP OS device endpoints (`/dev/usb/lp*`, `/dev/ttyUSB*`,
 *   `/dev/ttyACM*`, `/dev/rfcomm*`, `/dev/cu.*`, `\\.\COM*`).
 * - HID keyboard-wedge barcode scanning + EAN-13 20–29 / RS-232 CAS & Mettler-Toledo SICS scale decoding.
 */
public fun createDesktopPeripheralHardwareGateway(
    initialConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(),
    configStore: LocalPeripheralStationConfigStore? = null,
): LocalPeripheralHardwareGateway {
    val tcp = BilingualRtlCodeIsolation.isolateCode("TCP/IP 9100")
    val usb = BilingualRtlCodeIsolation.isolateCode("USB")
    val spp = BilingualRtlCodeIsolation.isolateCode("SPP")
    val rfcomm = BilingualRtlCodeIsolation.isolateCode("/dev/rfcomm*")
    val macCu = BilingualRtlCodeIsolation.isolateCode("/dev/cu.*")
    val com = BilingualRtlCodeIsolation.isolateCode("COM*")
    val hid = BilingualRtlCodeIsolation.isolateCode("HID")
    val ean13 = BilingualRtlCodeIsolation.isolateCode("EAN-13")
    val cas = BilingualRtlCodeIsolation.isolateCode("CAS")
    val sics = BilingualRtlCodeIsolation.isolateCode("Mettler-Toledo SICS")
    return LocalPeripheralHardwareDriverBase(
        capabilities = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.DESKTOP,
            supportsTcpEscPos = true,
            supportsUsbEscPos = true,
            supportsBluetoothEscPos = true,
            supportsSerialScanner = true,
            supportsSerialScale = true,
            transportNotes = LocalText(
                "Desktop native drivers active: TCP/IP 9100 ESC/POS sockets, OS USB/serial & paired Bluetooth SPP serial ports (/dev/rfcomm*, /dev/cu.*, COM*), HID keyboard-wedge scanner, and EAN-13 / RS-232 CAS & Mettler-Toledo SICS scales.",
                "برامج تشغيل سطح المكتب الأصلية مفعّلة: منافذ شبكة $tcp ومنافذ $usb التسلسلية ومنافذ بلوتوث $spp المقترنة ($rfcomm، $macCu، $com) وماسح $hid وموازين $ean13 و$cas و$sics.",
            ),
        ),
        transport = DesktopPeripheralByteTransport,
        initialConfig = initialConfig,
        configStore = configStore,
    )
}

internal object DesktopPeripheralByteTransport : LocalPeripheralByteTransport {
    private const val MAX_SERIAL_LINE_BYTES: Int = 256
    internal const val MAX_OS_DEVICE_PAYLOAD_BYTES: Int = 1024 * 1024
    private const val POSIX_S_IFMT: Int = 0xF000
    private const val POSIX_S_IFCHR: Int = 0x2000

    private val WINDOWS_COM_REGEX: Regex = Regex("^(\\\\\\\\\\.\\\\)?COM[1-9][0-9]{0,2}$", RegexOption.IGNORE_CASE)
    private val UNIX_DEVICE_REGEX: Regex = Regex(
        "^/dev/(usb/lp[0-9]+|lp[0-9]+|ttyUSB[0-9]+|ttyACM[0-9]+|ttyS[0-9]+|cu\\.[A-Za-z0-9._-]+|rfcomm[0-9]+)$",
    )
    private val UNIX_BLUETOOTH_SPP_REGEX: Regex = Regex(
        "^/dev/(rfcomm[0-9]+|cu\\.[A-Za-z0-9._-]+|ttyUSB[0-9]+|ttyACM[0-9]+|ttyS[0-9]+)$",
    )
    private val UNIX_RAW_LP_REGEX: Regex = Regex("^/dev/(usb/lp[0-9]+|lp[0-9]+)$")

    private val deviceLocks: ConcurrentHashMap<String, Mutex> = ConcurrentHashMap()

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
    ): LocalPeripheralActionResult = sendToOsDevice(
        deviceEndpoint = deviceEndpoint,
        payload = payload,
        writeTimeoutMs = writeTimeoutMs,
        labelPrefix = "USB",
        bluetoothOnly = false,
    )

    override suspend fun sendBluetooth(
        deviceAddress: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult {
        // On desktop OSes, paired Bluetooth SPP printers are exposed as OS serial devices
        // (e.g. /dev/rfcomm0, /dev/cu.*, or \\.\COM3) — never raw /dev/usb/lp* nodes or bare MACs.
        val clean = deviceAddress.trim()
        if (validateOsDevicePath(clean, bluetoothOnly = true) == null) {
            return sendToOsDevice(
                deviceEndpoint = clean,
                payload = payload,
                writeTimeoutMs = writeTimeoutMs,
                labelPrefix = "Bluetooth SPP",
                bluetoothOnly = true,
            )
        }
        return LocalPeripheralActionResult.FailedBeforeDispatch(
            "On desktop, pair the Bluetooth SPP printer in OS settings and enter its serial port path (e.g. /dev/rfcomm0, /dev/cu.*, or \\\\.\\COM3).",
        )
    }

    private suspend fun sendToOsDevice(
        deviceEndpoint: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
        labelPrefix: String,
        bluetoothOnly: Boolean,
    ): LocalPeripheralActionResult {
        if (payload.isEmpty() || payload.size > MAX_OS_DEVICE_PAYLOAD_BYTES) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(
                "$labelPrefix payload size (${payload.size} bytes) is out of bounds.",
            )
        }
        val cleanPath = deviceEndpoint.trim()
        val osName = System.getProperty("os.name").orEmpty()
        val validationError = validateOsDevicePath(cleanPath, osName = osName, bluetoothOnly = bluetoothOnly)
        if (validationError != null) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(validationError)
        }
        val normalizedPath = normalizeOsDevicePath(cleanPath, osName = osName)
        val lock = deviceLocks.computeIfAbsent(normalizedPath) { Mutex() }
        val boundedTimeoutMs = writeTimeoutMs.coerceIn(250, 30_000).toLong()
        return lock.withLock {
            val targetError = withContext(Dispatchers.IO) {
                validateExistingDeviceTarget(normalizedPath, osName = osName, bluetoothOnly = bluetoothOnly)
            }
            if (targetError != null) {
                return@withLock LocalPeripheralActionResult.FailedBeforeDispatch(targetError)
            }
            val isWindows = osName.contains("windows", ignoreCase = true)
            executeBoundedDeviceWrite(
                normalizedPath = normalizedPath,
                labelPrefix = labelPrefix,
                payloadSize = payload.size,
                boundedTimeoutMs = boundedTimeoutMs,
            ) { registerHandle, markWriteStarted ->
                if (!isWindows && !UNIX_RAW_LP_REGEX.matches(normalizedPath)) {
                    configureUnixRawOutput(normalizedPath, osName)
                }
                if (isWindows) {
                    FileOutputStream(File(normalizedPath)).use { out ->
                        registerHandle(out)
                        markWriteStarted()
                        out.write(payload)
                        out.flush()
                    }
                } else {
                    // Open normalizedPath directly with NOFOLLOW_LINKS so the kernel enforces O_NOFOLLOW
                    // atomically on the validated path without a TOCTOU symlink resolution step.
                    FileChannel.open(
                        Path.of(normalizedPath),
                        StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS,
                    ).use { channel ->
                        registerHandle(channel)
                        markWriteStarted()
                        val buf = ByteBuffer.wrap(payload)
                        while (buf.hasRemaining()) {
                            val written = channel.write(buf)
                            if (written <= 0) throw IOException("Short write to $normalizedPath")
                        }
                    }
                }
            }
        }
    }

    internal suspend fun executeBoundedDeviceWrite(
        normalizedPath: String,
        labelPrefix: String,
        payloadSize: Int,
        boundedTimeoutMs: Long,
        block: (registerHandle: (Closeable) -> Unit, markWriteStarted: () -> Unit) -> Unit,
    ): LocalPeripheralActionResult {
        val parentJob = currentCoroutineContext()[Job]
        val writeStarted = AtomicBoolean(false)
        val writeSucceeded = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)
        val writeCompleted = AtomicBoolean(false)
        val activeHandle = AtomicReference<Closeable?>(null)

        fun isParentCancelled(): Boolean = parentJob?.isActive == false
        fun closeActiveHandle() {
            runCatching { activeHandle.getAndSet(null)?.close() }
        }

        return try {
            coroutineScope {
                val writeJob = launch {
                    try {
                        runInterruptible(Dispatchers.IO) {
                            block(
                                { handle ->
                                    activeHandle.set(handle)
                                    if (timedOut.get() || isParentCancelled() || Thread.currentThread().isInterrupted) {
                                        closeActiveHandle()
                                        throw CancellationException("Device write cancelled before dispatch")
                                    }
                                },
                                { writeStarted.set(true) },
                            )
                            writeSucceeded.set(true)
                        }
                    } finally {
                        writeCompleted.set(true)
                    }
                }
                val timeoutJob = launch(Dispatchers.Default) {
                    delay(boundedTimeoutMs)
                    if (!isParentCancelled() && writeCompleted.compareAndSet(false, true)) {
                        timedOut.set(true)
                        closeActiveHandle()
                        writeJob.cancel(CancellationException("Device write timed out after ${boundedTimeoutMs} ms"))
                    }
                }
                val externalCancelWatcher = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } catch (cancelled: CancellationException) {
                        if (isParentCancelled()) {
                            closeActiveHandle()
                            writeJob.cancel(cancelled)
                        }
                        throw cancelled
                    }
                }
                try {
                    writeJob.join()
                } catch (cancelled: CancellationException) {
                    if (isParentCancelled()) {
                        closeActiveHandle()
                        writeJob.cancel(cancelled)
                    }
                    throw cancelled
                } finally {
                    timeoutJob.cancel()
                    externalCancelWatcher.cancel()
                }
            }
            if (isParentCancelled()) {
                throw CancellationException("Device write cancelled")
            }
            if (timedOut.get()) {
                timeoutOutcome(writeStarted.get(), labelPrefix, normalizedPath, boundedTimeoutMs)
            } else if (writeSucceeded.get()) {
                LocalPeripheralActionResult.Acknowledged("$labelPrefix $normalizedPath", payloadSize)
            } else if (!writeStarted.get()) {
                LocalPeripheralActionResult.FailedBeforeDispatch(
                    "$labelPrefix write on '$normalizedPath' was interrupted before dispatch.",
                )
            } else {
                LocalPeripheralActionResult.Uncertain(
                    LocalPeripheralUncertainCause.DISCONNECTED,
                    "$labelPrefix printer write was interrupted on '$normalizedPath'.",
                )
            }
        } catch (cancelled: CancellationException) {
            closeActiveHandle()
            throw cancelled
        } catch (e: IOException) {
            if (isParentCancelled()) {
                throw CancellationException("Device write cancelled", e)
            } else if (timedOut.get()) {
                timeoutOutcome(writeStarted.get(), labelPrefix, normalizedPath, boundedTimeoutMs)
            } else if (!writeStarted.get()) {
                LocalPeripheralActionResult.FailedBeforeDispatch(
                    "Failed to open $labelPrefix printer '$normalizedPath': ${e.message ?: "I/O error"}",
                )
            } else {
                LocalPeripheralActionResult.Uncertain(
                    LocalPeripheralUncertainCause.DISCONNECTED,
                    "$labelPrefix printer write interrupted on '$normalizedPath': ${e.message ?: "I/O error"}",
                )
            }
        } catch (_: SecurityException) {
            if (isParentCancelled()) {
                throw CancellationException("Device write cancelled")
            }
            LocalPeripheralActionResult.FailedBeforeDispatch(
                "OS permission denied for $labelPrefix device '$normalizedPath'.",
            )
        } finally {
            closeActiveHandle()
        }
    }

    private fun timeoutOutcome(
        writeStarted: Boolean,
        labelPrefix: String,
        normalizedPath: String,
        boundedTimeoutMs: Long,
    ): LocalPeripheralActionResult = if (!writeStarted) {
        LocalPeripheralActionResult.FailedBeforeDispatch(
            "Timed out after ${boundedTimeoutMs} ms opening $labelPrefix device '$normalizedPath'.",
        )
    } else {
        LocalPeripheralActionResult.Uncertain(
            LocalPeripheralUncertainCause.LOST_RESPONSE,
            "$labelPrefix printer write timed out after ${boundedTimeoutMs} ms on '$normalizedPath'.",
        )
    }

    override suspend fun readSerialLine(
        devicePath: String,
        baudRate: Int,
        timeoutMs: Int,
        pollCommand: ByteArray?,
    ): LocalSerialReadOutcome {
        val cleanPath = devicePath.trim()
        val osName = System.getProperty("os.name").orEmpty()
        val validationError = validateOsDevicePath(cleanPath, osName = osName)
        if (validationError != null) {
            return LocalSerialReadOutcome.Unavailable(validationError)
        }
        val normalizedPath = normalizeOsDevicePath(cleanPath, osName = osName)
        val lock = deviceLocks.computeIfAbsent(normalizedPath) { Mutex() }
        return lock.withLock {
            withContext(Dispatchers.IO) {
                val targetError = validateExistingDeviceTarget(normalizedPath, osName = osName)
                if (targetError != null) {
                    return@withContext LocalSerialReadOutcome.Unavailable(targetError)
                }
                val boundedBaud = baudRate.coerceIn(1_200, 921_600)
                val boundedTimeoutMs = timeoutMs.coerceIn(100, 10_000)
                if (osName.contains("windows", ignoreCase = true)) {
                    return@withContext readWindowsSerialLine(
                        normalizedPath = normalizedPath,
                        baudRate = boundedBaud,
                        timeoutMs = boundedTimeoutMs,
                        pollCommand = pollCommand,
                    )
                }
                configureOsSerialPort(normalizedPath, boundedBaud, osName)
                val devicePathObj = Path.of(normalizedPath)
                try {
                    // Keep a single bidirectional OS descriptor open with NOFOLLOW_LINKS across TX
                    // and RX so symlinks are refused atomically and DTR/RTS are not toggled.
                    FileChannel.open(
                        devicePathObj,
                        StandardOpenOption.READ,
                        StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS,
                    ).use { channel ->
                        if (pollCommand != null && pollCommand.isNotEmpty()) {
                            val txBuf = ByteBuffer.wrap(pollCommand)
                            while (txBuf.hasRemaining()) {
                                channel.write(txBuf)
                            }
                        }
                        val deadlineNanos = System.nanoTime() + boundedTimeoutMs * 1_000_000L
                        val collected = ByteArrayOutputStream(64)
                        val rxBuf = ByteBuffer.allocate(64)
                        var sawCr = false
                        while (System.nanoTime() < deadlineNanos && collected.size() < MAX_SERIAL_LINE_BYTES) {
                            currentCoroutineContext().ensureActive()
                            rxBuf.clear()
                            val n = channel.read(rxBuf)
                            if (n < 0) break
                            if (n == 0) {
                                if (sawCr) break
                                delay(10L)
                                continue
                            }
                            rxBuf.flip()
                            var done = false
                            while (rxBuf.hasRemaining() && collected.size() < MAX_SERIAL_LINE_BYTES) {
                                val b = rxBuf.get().toInt() and 0xFF
                                if (collected.size() == 0 && (b == 0x0A || b == 0x0D)) continue
                                collected.write(b)
                                if (b == 0x0A) {
                                    done = true
                                    break
                                }
                                if (b == 0x0D) sawCr = true
                            }
                            if (done) break
                        }
                        val bytes = collected.toByteArray()
                        if (bytes.isEmpty()) {
                            LocalSerialReadOutcome.Unavailable("No serial frame received from '$normalizedPath' within ${boundedTimeoutMs} ms.")
                        } else {
                            LocalSerialReadOutcome.Line(bytes)
                        }
                    }
                } catch (e: IOException) {
                    LocalSerialReadOutcome.Unavailable("Serial I/O error on '$normalizedPath': ${e.message ?: "I/O error"}")
                } catch (_: SecurityException) {
                    LocalSerialReadOutcome.Unavailable("OS permission denied for serial device '$normalizedPath'.")
                }
            }
        }
    }

    /**
     * Genuine Win32 COM port I/O (`CreateFileW` + `SetCommState` + `SetCommTimeouts` + `WriteFile`/`ReadFile`).
     * Required on Windows because OpenJDK's `FileInputStream.available()` always returns `0` on
     * `FILE_TYPE_CHAR` handles (Win32 serial ports), which otherwise starves the RX loop.
     */
    private suspend fun readWindowsSerialLine(
        normalizedPath: String,
        baudRate: Int,
        timeoutMs: Int,
        pollCommand: ByteArray?,
    ): LocalSerialReadOutcome {
        val lib = try {
            Win32SerialKernel32.INSTANCE
        } catch (e: Throwable) {
            return LocalSerialReadOutcome.Unavailable("Windows serial driver unavailable: ${e.message ?: "Win32 error"}")
        }
        val handle = lib.CreateFileW(
            WString(normalizedPath),
            WinNT.GENERIC_READ or WinNT.GENERIC_WRITE,
            0,
            null,
            WinNT.OPEN_EXISTING,
            WinNT.FILE_ATTRIBUTE_NORMAL,
            null,
        )
        if (handle == null || handle == WinBase.INVALID_HANDLE_VALUE) {
            val err = Native.getLastError()
            return LocalSerialReadOutcome.Unavailable("Failed to open Windows COM port '$normalizedPath' (Win32 error $err).")
        }
        try {
            val dcb = Win32Dcb()
            dcb.DCBlength = dcb.size()
            if (!lib.GetCommState(handle, dcb)) {
                return LocalSerialReadOutcome.Unavailable("Failed to read COM state for '$normalizedPath' (Win32 error ${Native.getLastError()}).")
            }
            dcb.BaudRate = baudRate
            dcb.ByteSize = 8
            dcb.Parity = 0 // NOPARITY
            dcb.StopBits = 0 // ONESTOPBIT
            // fBinary=1 (bit 0), DTR_CONTROL_ENABLE (0x10), RTS_CONTROL_ENABLE (0x1000); disable flow/parity bits.
            dcb.fFlags = (dcb.fFlags and 0xFFFF8000.toInt()) or 0x00001011
            if (!lib.SetCommState(handle, dcb)) {
                return LocalSerialReadOutcome.Unavailable("Failed to configure COM port '$normalizedPath' at $baudRate baud (Win32 error ${Native.getLastError()}).")
            }
            val timeouts = Win32CommTimeouts().apply {
                ReadIntervalTimeout = 30
                ReadTotalTimeoutMultiplier = 0
                ReadTotalTimeoutConstant = 50
                WriteTotalTimeoutMultiplier = 0
                WriteTotalTimeoutConstant = 1_000
            }
            if (!lib.SetCommTimeouts(handle, timeouts)) {
                return LocalSerialReadOutcome.Unavailable("Failed to configure COM timeouts for '$normalizedPath' (Win32 error ${Native.getLastError()}).")
            }
            if (pollCommand != null && pollCommand.isNotEmpty()) {
                val written = IntByReference(0)
                if (!lib.WriteFile(handle, pollCommand, pollCommand.size, written, null) || written.value != pollCommand.size) {
                    return LocalSerialReadOutcome.Unavailable("Failed to write serial poll command to '$normalizedPath' (Win32 error ${Native.getLastError()}).")
                }
            }
            val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
            val collected = ByteArrayOutputStream(64)
            val oneByte = ByteArray(1)
            val bytesRead = IntByReference(0)
            var sawCr = false
            while (System.nanoTime() < deadlineNanos && collected.size() < MAX_SERIAL_LINE_BYTES) {
                currentCoroutineContext().ensureActive()
                bytesRead.value = 0
                val ok = lib.ReadFile(handle, oneByte, 1, bytesRead, null)
                if (!ok) {
                    val err = Native.getLastError()
                    return LocalSerialReadOutcome.Unavailable("Serial read failed on '$normalizedPath' (Win32 error $err).")
                }
                if (bytesRead.value > 0) {
                    val b = oneByte[0].toInt() and 0xFF
                    if (collected.size() == 0 && (b == 0x0D || b == 0x0A)) {
                        continue
                    }
                    collected.write(b)
                    if (b == 0x0A) break
                    if (b == 0x0D) sawCr = true
                } else if (sawCr) {
                    break
                }
            }
            val bytes = collected.toByteArray()
            return if (bytes.isEmpty()) {
                LocalSerialReadOutcome.Unavailable("No serial frame received from '$normalizedPath' within ${timeoutMs} ms.")
            } else {
                LocalSerialReadOutcome.Line(bytes)
            }
        } finally {
            lib.CloseHandle(handle)
        }
    }

    /**
     * Canonicalizes validated OS device paths: on Windows, always prefixes `COM<n>` with `\\.\`
     * so `COM10`–`COM999` strictly target the Win32 device namespace and never CWD regular files.
     */
    internal fun normalizeOsDevicePath(
        cleanPath: String,
        osName: String = System.getProperty("os.name").orEmpty(),
    ): String {
        val trimmed = cleanPath.trim()
        if (osName.contains("windows", ignoreCase = true)) {
            val bare = trimmed.removePrefix("\\\\.\\").uppercase()
            return "\\\\.\\$bare"
        }
        return trimmed
    }

    internal fun validateOsDevicePath(
        path: String,
        osName: String = System.getProperty("os.name").orEmpty(),
        bluetoothOnly: Boolean = false,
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
        val regex = if (bluetoothOnly) UNIX_BLUETOOTH_SPP_REGEX else UNIX_DEVICE_REGEX
        if (!regex.matches(path)) {
            return if (bluetoothOnly) {
                "Unix Bluetooth SPP endpoint must be an allowlisted serial port under /dev/ (e.g. /dev/rfcomm0, /dev/cu.*)."
            } else {
                "Unix USB/serial endpoint must be an allowlisted printer/serial device under /dev/ (e.g. /dev/usb/lp0, /dev/ttyUSB0, /dev/ttyACM0, /dev/cu.*, /dev/rfcomm0)."
            }
        }
        return null
    }

    internal fun validateExistingDeviceTarget(
        cleanPath: String,
        osName: String = System.getProperty("os.name").orEmpty(),
        bluetoothOnly: Boolean = false,
    ): String? {
        val isWindows = osName.contains("windows", ignoreCase = true)
        if (isWindows) {
            val trimmed = cleanPath.trim()
            if (!WINDOWS_COM_REGEX.matches(trimmed)) {
                return "Windows serial/USB endpoint must be a COM port (COM1–COM999 or \\\\.\\COM1–\\\\.\\COM999)."
            }
            val normalized = normalizeOsDevicePath(trimmed, osName)
            val file = File(normalized)
            if (!file.exists()) {
                return "Serial/USB device '$normalized' is not attached."
            }
            if (file.isDirectory) {
                return "Device path '$normalized' resolves to a directory, not a COM port."
            }
            return null
        }
        val parsedPath = try {
            Path.of(cleanPath)
        } catch (_: InvalidPathException) {
            return "Invalid device path '$cleanPath'."
        }
        if (!Files.exists(parsedPath, LinkOption.NOFOLLOW_LINKS)) {
            return "USB/serial device '$cleanPath' is not attached."
        }
        if (Files.isSymbolicLink(parsedPath)) {
            return "Device path '$cleanPath' is a symbolic link and is refused."
        }
        val realPath = try {
            parsedPath.toRealPath()
        } catch (_: IOException) {
            return "Could not resolve device target '$cleanPath'."
        }
        val regex = if (bluetoothOnly) UNIX_BLUETOOTH_SPP_REGEX else UNIX_DEVICE_REGEX
        if (!realPath.startsWith(Path.of("/dev")) || !regex.matches(realPath.toString())) {
            return "Device path '$cleanPath' resolves outside the allowlisted /dev/ serial/printer devices and is refused."
        }
        val mode = try {
            Files.getAttribute(realPath, "unix:mode", LinkOption.NOFOLLOW_LINKS) as? Int
        } catch (_: Exception) {
            null
        }
        if (mode == null || (mode and POSIX_S_IFMT) != POSIX_S_IFCHR) {
            return "Device path '$cleanPath' is not a POSIX character device and is refused."
        }
        return null
    }

    private fun configureUnixRawOutput(cleanPath: String, osName: String) {
        val flag = if (osName.contains("mac", ignoreCase = true) || osName.contains("darwin", ignoreCase = true)) {
            "-f"
        } else {
            "-F"
        }
        runBoundedCommand(listOf("stty", flag, cleanPath, "raw", "-echo", "-opost"))
    }

    private fun configureOsSerialPort(cleanPath: String, baudRate: Int, osName: String) {
        val flag = if (osName.contains("mac", ignoreCase = true) || osName.contains("darwin", ignoreCase = true)) {
            "-f"
        } else {
            "-F"
        }
        runBoundedCommand(
            listOf("stty", flag, cleanPath, baudRate.toString(), "raw", "-echo", "-opost", "cs8", "-cstopb", "-parenb", "clocal", "min", "0", "time", "1"),
        )
    }

    private fun runBoundedCommand(cmd: List<String>) {
        val proc = try {
            ProcessBuilder(cmd).redirectErrorStream(true).start()
        } catch (_: IOException) {
            return
        } catch (_: SecurityException) {
            return
        }
        val drainer = Thread(
            {
                runCatching {
                    proc.inputStream.use { input ->
                        val sink = ByteArray(512)
                        while (input.read(sink) != -1) {
                            // Drain combined stdout/stderr so child never blocks on a full pipe.
                        }
                    }
                }
            },
            "ukkera-serial-cmd-drain",
        ).apply {
            isDaemon = true
            start()
        }
        try {
            if (!proc.waitFor(1_500L, TimeUnit.MILLISECONDS)) {
                proc.destroyForcibly()
            }
        } catch (interrupted: InterruptedException) {
            proc.destroyForcibly()
            Thread.currentThread().interrupt()
            throw interrupted
        } finally {
            if (proc.isAlive) {
                proc.destroyForcibly()
            }
            runCatching { proc.inputStream.close() }
            runCatching { drainer.join(200L) }
        }
    }
}

@Structure.FieldOrder(
    "DCBlength", "BaudRate", "fFlags", "wReserved", "XonLim", "XoffLim",
    "ByteSize", "Parity", "StopBits", "XonChar", "XoffChar", "ErrorChar",
    "EofChar", "EvtChar", "wReserved1",
)
internal class Win32Dcb : Structure() {
    @JvmField var DCBlength: Int = 0
    @JvmField var BaudRate: Int = 0
    @JvmField var fFlags: Int = 0
    @JvmField var wReserved: Short = 0
    @JvmField var XonLim: Short = 0
    @JvmField var XoffLim: Short = 0
    @JvmField var ByteSize: Byte = 0
    @JvmField var Parity: Byte = 0
    @JvmField var StopBits: Byte = 0
    @JvmField var XonChar: Byte = 0
    @JvmField var XoffChar: Byte = 0
    @JvmField var ErrorChar: Byte = 0
    @JvmField var EofChar: Byte = 0
    @JvmField var EvtChar: Byte = 0
    @JvmField var wReserved1: Short = 0
}

@Structure.FieldOrder(
    "ReadIntervalTimeout", "ReadTotalTimeoutMultiplier", "ReadTotalTimeoutConstant",
    "WriteTotalTimeoutMultiplier", "WriteTotalTimeoutConstant",
)
internal class Win32CommTimeouts : Structure() {
    @JvmField var ReadIntervalTimeout: Int = 0
    @JvmField var ReadTotalTimeoutMultiplier: Int = 0
    @JvmField var ReadTotalTimeoutConstant: Int = 0
    @JvmField var WriteTotalTimeoutMultiplier: Int = 0
    @JvmField var WriteTotalTimeoutConstant: Int = 0
}

internal interface Win32SerialKernel32 : StdCallLibrary {
    fun CreateFileW(
        lpFileName: WString,
        dwDesiredAccess: Int,
        dwShareMode: Int,
        lpSecurityAttributes: Pointer?,
        dwCreationDisposition: Int,
        dwFlagsAndAttributes: Int,
        hTemplateFile: Pointer?,
    ): WinNT.HANDLE?

    fun GetCommState(hFile: WinNT.HANDLE, lpDCB: Win32Dcb): Boolean
    fun SetCommState(hFile: WinNT.HANDLE, lpDCB: Win32Dcb): Boolean
    fun SetCommTimeouts(hFile: WinNT.HANDLE, lpCommTimeouts: Win32CommTimeouts): Boolean
    fun WriteFile(
        hFile: WinNT.HANDLE,
        lpBuffer: ByteArray,
        nNumberOfBytesToWrite: Int,
        lpNumberOfBytesWritten: IntByReference,
        lpOverlapped: Pointer?,
    ): Boolean

    fun ReadFile(
        hFile: WinNT.HANDLE,
        lpBuffer: ByteArray,
        nNumberOfBytesToRead: Int,
        lpNumberOfBytesRead: IntByReference,
        lpOverlapped: Pointer?,
    ): Boolean

    fun CloseHandle(hObject: WinNT.HANDLE): Boolean

    companion object {
        val INSTANCE: Win32SerialKernel32 by lazy {
            Native.load("kernel32", Win32SerialKernel32::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }
    }
}
