package com.ukkera.pos.app.gateway.peripherals

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Activity-scoped runtime permission requester for Android peripheral hardware (#731).
 *
 * Triggering an OS permission dialog never grants POS financial authority and never retries
 * automatically; the driver still fails closed until the OS actually confirms the grant.
 */
public interface AndroidPeripheralPermissionRequester {
    public fun requestBluetoothConnect()
    public fun requestUsbPermission(usbManager: UsbManager, device: UsbDevice)
}

/**
 * Thread-safe bridge allowing [MainActivity] to bind/unbind its live permission launcher without
 * leaking Activity references across lifecycle teardown.
 */
public class AndroidPeripheralPermissionBridge {
    private val activeRequester = AtomicReference<AndroidPeripheralPermissionRequester?>(null)

    public fun bind(requester: AndroidPeripheralPermissionRequester): AutoCloseable {
        activeRequester.set(requester)
        return AutoCloseable { activeRequester.compareAndSet(requester, null) }
    }

    internal fun requestBluetoothConnect() {
        activeRequester.get()?.requestBluetoothConnect()
    }

    internal fun requestUsbPermission(usbManager: UsbManager, device: UsbDevice) {
        activeRequester.get()?.requestUsbPermission(usbManager, device)
    }

    public companion object {
        public const val ACTION_USB_PERMISSION: String = "com.ukkera.pos.android.action.USB_PERIPHERAL_PERMISSION"

        public fun buildUsbPermissionPendingIntent(context: Context): PendingIntent {
            val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, 0, intent, flags)
        }
    }
}

/**
 * Creates the Android native peripheral hardware gateway (#731).
 *
 * - TCP/IP port 9100 ESC/POS thermal printer & cash drawer via `java.net.Socket`.
 * - USB ESC/POS printer & USB-CDC/serial scanner/scale via `android.hardware.usb.UsbManager` bulk endpoints.
 * - Bluetooth SPP ESC/POS printer via `android.bluetooth.BluetoothSocket` (UUID `00001101-0000-1000-8000-00805F9B34FB`).
 *
 * All platform permissions (`BLUETOOTH_CONNECT`, `UsbManager.hasPermission`) are strictly checked
 * fail-closed before dispatch.
 */
/** App-private no-backup persistence for Android station [LocalPeripheralStationConfig]. */
public class AndroidPeripheralStationConfigStore(
    context: Context,
) : LocalPeripheralStationConfigStore {
    private val appContext = context.applicationContext
    private val lock = ReentrantLock()
    private val directory: File get() = File(appContext.noBackupFilesDir, LocalPeripheralStationConfigCodecV1.DIR_NAME)
    private val configFile: File get() = File(directory, LocalPeripheralStationConfigCodecV1.FILE_NAME)

    override fun load(): LocalPeripheralStationConfig? = lock.withLock {
        try {
            if (!configFile.exists() || !configFile.isFile) return null
            val len = configFile.length()
            if (len <= 0L || len > LocalPeripheralStationConfigCodecV1.MAX_BYTES) return null
            LocalPeripheralStationConfigCodecV1.decodeBytes(configFile.readBytes())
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
        val tmp = File(directory, ".${LocalPeripheralStationConfigCodecV1.FILE_NAME}.${UUID.randomUUID()}.tmp")
        try {
            if (!directory.exists() && !directory.mkdirs()) {
                return Result.failure(IOException("Could not create station peripheral config directory."))
            }
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            if (!tmp.renameTo(configFile)) {
                runCatching { tmp.delete() }
                return Result.failure(IOException("Failed to atomically persist Android station peripheral config."))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            Result.failure(e)
        }
    }
}

public fun createAndroidPeripheralHardwareGateway(
    context: Context,
    initialConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(),
    permissionBridge: AndroidPeripheralPermissionBridge? = null,
    configStore: LocalPeripheralStationConfigStore? = null,
): LocalPeripheralHardwareGateway = LocalPeripheralHardwareDriverBase(
    capabilities = LocalPeripheralDriverCapabilities(
        platformFamily = PlatformFamily.ANDROID,
        supportsTcpEscPos = true,
        supportsUsbEscPos = true,
        supportsBluetoothEscPos = true,
        supportsSerialScanner = true,
        supportsSerialScale = true,
        transportNotes = LocalText(
            "Android native drivers active: TCP/IP 9100 ESC/POS sockets, Android UsbManager bulk USB printing & serial endpoints, Bluetooth SPP RFCOMM printers, HID keyboard-wedge scanner, and EAN-13 / RS-232 scales.",
            "برامج تشغيل أندرويد الأصلية مفعّلة: طابعات الشبكة TCP/IP 9100، وطابعات ومنافذ USB عبر UsbManager، وطابعات بلوتوث SPP، وماسح HID، وموازين EAN-13 والموازين التسلسلية.",
        ),
    ),
    transport = AndroidPeripheralByteTransport(context.applicationContext, permissionBridge),
    initialConfig = initialConfig,
    configStore = configStore,
)

internal class AndroidPeripheralByteTransport(
    private val appContext: Context,
    private val permissionBridge: AndroidPeripheralPermissionBridge? = null,
) : LocalPeripheralByteTransport {

    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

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
        val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Android UsbManager service is unavailable.")
        val device = findUsbDevice(usbManager, deviceEndpoint.trim())
            ?: return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(
                "No attached USB device matching '${deviceEndpoint.trim()}' (use device name or VID:PID hex).",
            )
        if (!usbManager.hasPermission(device)) {
            runCatching { permissionBridge?.requestUsbPermission(usbManager, device) }
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(
                "USB permission has not been granted for '${device.deviceName}'. Approve the Android USB permission prompt and retry.",
            )
        }
        val (iface, outEndpoint) = findBulkEndpoints(device, requireIn = false)
            ?: return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(
                "USB device '${device.deviceName}' has no bulk-OUT endpoint for ESC/POS printing.",
            )
        val connection = usbManager.openDevice(device)
            ?: return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(
                "Could not open USB connection to '${device.deviceName}'.",
            )
        try {
            if (!connection.claimInterface(iface, true)) {
                return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(
                    "Could not claim USB printer interface on '${device.deviceName}'.",
                )
            }
            val boundedTimeoutMs = writeTimeoutMs.coerceIn(250, 30_000)
            val deadlineNanos = System.nanoTime() + boundedTimeoutMs * 1_000_000L
            var offset = 0
            while (offset < payload.size) {
                currentCoroutineContext().ensureActive()
                val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000L).toInt()
                if (remainingMs <= 0) {
                    return@withContext if (offset == 0) {
                        LocalPeripheralActionResult.Uncertain(
                            LocalPeripheralUncertainCause.LOST_RESPONSE,
                            "USB bulkTransfer timed out before sending bytes to '${device.deviceName}'.",
                        )
                    } else {
                        LocalPeripheralActionResult.Uncertain(
                            LocalPeripheralUncertainCause.DISCONNECTED,
                            "Partial USB bulk transfer ($offset of ${payload.size} bytes before timeout) to '${device.deviceName}'.",
                        )
                    }
                }
                val chunkSize = (payload.size - offset).coerceAtMost(USB_BULK_CHUNK_BYTES)
                val transferred = connection.bulkTransfer(outEndpoint, payload, offset, chunkSize, remainingMs)
                if (transferred <= 0) {
                    return@withContext if (offset > 0) {
                        LocalPeripheralActionResult.Uncertain(
                            LocalPeripheralUncertainCause.DISCONNECTED,
                            "Partial USB bulk transfer ($offset of ${payload.size} bytes, code=$transferred) to '${device.deviceName}'.",
                        )
                    } else {
                        LocalPeripheralActionResult.Uncertain(
                            LocalPeripheralUncertainCause.LOST_RESPONSE,
                            "USB bulkTransfer failed (code=$transferred) on '${device.deviceName}'.",
                        )
                    }
                }
                offset += transferred
            }
            LocalPeripheralActionResult.Acknowledged("USB ${device.deviceName}", offset)
        } finally {
            runCatching { connection.releaseInterface(iface) }
            runCatching { connection.close() }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendBluetooth(
        deviceAddress: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = withContext(Dispatchers.IO) {
        val address = deviceAddress.trim().uppercase()
        if (!BluetoothAdapter.checkBluetoothAddress(address)) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(
                "Invalid Bluetooth MAC address '$deviceAddress'. Expected format AA:BB:CC:DD:EE:FF.",
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val granted = appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                runCatching { permissionBridge?.requestBluetoothConnect() }
                return@withContext LocalPeripheralActionResult.FailedBeforeDispatch(
                    "Android BLUETOOTH_CONNECT permission is required before connecting to '$address'. Approve the permission prompt and retry.",
                )
            }
        }
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
            ?: return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Bluetooth adapter is unavailable on this device.")
        if (!adapter.isEnabled) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Bluetooth is turned off.")
        }
        val remote = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Invalid Bluetooth device '$address'.")
        }
        val socket = try {
            remote.createRfcommSocketToServiceRecord(sppUuid)
        } catch (e: IOException) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Could not create Bluetooth SPP socket: ${e.message}")
        } catch (e: SecurityException) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Bluetooth permission denied for '$address'.")
        }
        val boundedTimeoutMs = writeTimeoutMs.coerceIn(250, 30_000).toLong()
        val connected = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)
        val completed = AtomicBoolean(false)
        coroutineScope {
            val watchdog = launch {
                try {
                    delay(boundedTimeoutMs)
                    timedOut.set(true)
                    runCatching { socket.close() }
                } finally {
                    if (!completed.get()) {
                        runCatching { socket.close() }
                    }
                }
            }
            try {
                socket.connect()
                connected.set(true)
                val out = socket.outputStream
                out.write(payload)
                out.flush()
                completed.set(true)
                LocalPeripheralActionResult.Acknowledged("Bluetooth SPP $address", payload.size)
            } catch (e: IOException) {
                completed.set(true)
                if (!currentCoroutineContext().isActive) {
                    throw CancellationException("Bluetooth SPP transfer cancelled", e)
                }
                when {
                    timedOut.get() && !connected.get() -> LocalPeripheralActionResult.FailedBeforeDispatch(
                        "Timed out connecting to Bluetooth printer $address after ${boundedTimeoutMs}ms.",
                    )
                    timedOut.get() -> LocalPeripheralActionResult.Uncertain(
                        LocalPeripheralUncertainCause.LOST_RESPONSE,
                        "Bluetooth SPP write timed out for $address after ${boundedTimeoutMs}ms.",
                    )
                    !connected.get() -> LocalPeripheralActionResult.FailedBeforeDispatch(
                        "Could not connect to Bluetooth printer $address: ${e.message}",
                    )
                    else -> LocalPeripheralActionResult.Uncertain(
                        LocalPeripheralUncertainCause.DISCONNECTED,
                        "Bluetooth SPP write interrupted for $address: ${e.message}",
                    )
                }
            } catch (e: SecurityException) {
                completed.set(true)
                LocalPeripheralActionResult.FailedBeforeDispatch("Bluetooth permission denied while connecting to $address.")
            } finally {
                watchdog.cancel()
                runCatching { socket.close() }
            }
        }
    }

    override suspend fun readSerialLine(
        devicePath: String,
        baudRate: Int,
        timeoutMs: Int,
        pollCommand: ByteArray?,
    ): LocalSerialReadOutcome = withContext(Dispatchers.IO) {
        val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return@withContext LocalSerialReadOutcome.Unavailable("Android UsbManager service is unavailable.")
        val device = findUsbDevice(usbManager, devicePath.trim())
            ?: return@withContext LocalSerialReadOutcome.Unavailable(
                "No attached USB-CDC/serial device matching '${devicePath.trim()}'.",
            )
        if (!usbManager.hasPermission(device)) {
            runCatching { permissionBridge?.requestUsbPermission(usbManager, device) }
            return@withContext LocalSerialReadOutcome.Unavailable(
                "USB permission not granted for '${device.deviceName}'. Approve the Android USB permission prompt and retry.",
            )
        }
        val endpoints = findBulkEndpoints(device, requireIn = true)
            ?: return@withContext LocalSerialReadOutcome.Unavailable("USB device '${device.deviceName}' lacks bulk IN/OUT serial endpoints.")
        val (iface, outEndpoint, inEndpoint) = endpoints
        val connection = usbManager.openDevice(device)
            ?: return@withContext LocalSerialReadOutcome.Unavailable("Could not open USB serial device '${device.deviceName}'.")
        try {
            if (!connection.claimInterface(iface, true)) {
                return@withContext LocalSerialReadOutcome.Unavailable("Could not claim USB serial interface on '${device.deviceName}'.")
            }
            configureCdcSerialLine(connection, iface, baudRate.coerceIn(1_200, 921_600))
            val boundedTimeoutMs = timeoutMs.coerceIn(250, 5_000)
            if (pollCommand != null && pollCommand.isNotEmpty()) {
                val sent = connection.bulkTransfer(outEndpoint, pollCommand, pollCommand.size, boundedTimeoutMs)
                if (sent < 0) {
                    return@withContext LocalSerialReadOutcome.Unavailable("Failed to write scale poll command to '${device.deviceName}'.")
                }
            }
            val readBuf = ByteArray(128)
            val collected = ByteArrayOutputStream(128)
            val deadlineNanos = System.nanoTime() + boundedTimeoutMs * 1_000_000L
            while (collected.size() < MAX_SERIAL_LINE_BYTES) {
                currentCoroutineContext().ensureActive()
                val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000L).toInt()
                if (remainingMs <= 0) break
                val chunkTimeoutMs = remainingMs.coerceAtMost(250)
                val received = connection.bulkTransfer(inEndpoint!!, readBuf, readBuf.size, chunkTimeoutMs)
                if (received > 0) {
                    var foundTerminator = false
                    for (idx in 0 until received) {
                        if (collected.size() >= MAX_SERIAL_LINE_BYTES) break
                        val b = readBuf[idx].toInt() and 0xFF
                        // Skip leading \r/\n leftover from a prior CRLF USB-CDC bulk packet so
                        // consecutive reads do not alternate with EMPTY_FRAME.
                        if (collected.size() == 0 && (b == 0x0A || b == 0x0D)) continue
                        collected.write(b)
                        if (b == 0x0A || (b == 0x0D && idx == received - 1)) {
                            foundTerminator = true
                            break
                        }
                    }
                    if (foundTerminator) break
                }
            }
            val bytes = collected.toByteArray()
            if (bytes.isEmpty()) {
                return@withContext LocalSerialReadOutcome.Unavailable("No serial frame received from '${device.deviceName}'.")
            }
            LocalSerialReadOutcome.Line(bytes)
        } finally {
            runCatching { connection.releaseInterface(iface) }
            runCatching { connection.close() }
        }
    }

    private fun configureCdcSerialLine(
        connection: UsbDeviceConnection,
        iface: UsbInterface,
        baudRate: Int,
    ) {
        // USB CDC-ACM SET_LINE_CODING (0x20): 4-byte LE baudRate, 1 stop bit (0), no parity (0), 8 data bits (8).
        val lineCoding = byteArrayOf(
            (baudRate and 0xFF).toByte(),
            ((baudRate ushr 8) and 0xFF).toByte(),
            ((baudRate ushr 16) and 0xFF).toByte(),
            ((baudRate ushr 24) and 0xFF).toByte(),
            0x00,
            0x00,
            0x08,
        )
        runCatching {
            connection.controlTransfer(
                CDC_REQ_TYPE_HOST_TO_INTERFACE,
                CDC_SET_LINE_CODING,
                0,
                iface.id,
                lineCoding,
                lineCoding.size,
                500,
            )
            // Assert DTR (bit 0) and RTS (bit 1) so USB-CDC serial scales begin responding.
            connection.controlTransfer(
                CDC_REQ_TYPE_HOST_TO_INTERFACE,
                CDC_SET_CONTROL_LINE_STATE,
                0x03,
                iface.id,
                null,
                0,
                500,
            )
        }
    }

    private companion object {
        const val USB_BULK_CHUNK_BYTES: Int = 16_384
        const val MAX_SERIAL_LINE_BYTES: Int = 256
        const val CDC_REQ_TYPE_HOST_TO_INTERFACE: Int = 0x21
        const val CDC_SET_LINE_CODING: Int = 0x20
        const val CDC_SET_CONTROL_LINE_STATE: Int = 0x22
    }

    private fun findUsbDevice(usbManager: UsbManager, selector: String): UsbDevice? {
        if (selector.isEmpty()) return null
        val devices = usbManager.deviceList.values
        devices.firstOrNull { it.deviceName.equals(selector, ignoreCase = true) }?.let { return it }
        val parts = selector.split(':')
        if (parts.size == 2) {
            val vid = parts[0].toIntOrNull(16)
            val pid = parts[1].toIntOrNull(16)
            if (vid != null && pid != null) {
                return devices.firstOrNull { it.vendorId == vid && it.productId == pid }
            }
        }
        return null
    }

    private data class BulkEndpointTriple(
        val iface: UsbInterface,
        val outEndpoint: UsbEndpoint,
        val inEndpoint: UsbEndpoint?,
    )

    private fun findBulkEndpoints(device: UsbDevice, requireIn: Boolean): BulkEndpointTriple? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            var bulkOut: UsbEndpoint? = null
            var bulkIn: UsbEndpoint? = null
            for (e in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_OUT && bulkOut == null) bulkOut = ep
                    if (ep.direction == UsbConstants.USB_DIR_IN && bulkIn == null) bulkIn = ep
                }
            }
            if (bulkOut != null && (!requireIn || bulkIn != null)) {
                return BulkEndpointTriple(iface, bulkOut, bulkIn)
            }
        }
        return null
    }
}
