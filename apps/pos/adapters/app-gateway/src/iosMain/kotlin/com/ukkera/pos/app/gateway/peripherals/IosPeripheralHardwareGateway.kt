package com.ukkera.pos.app.gateway.peripherals

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalPeripheralUncertainCause
import com.ukkera.pos.app.ui.BilingualRtlCodeIsolation
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy
import platform.posix.AF_UNSPEC
import platform.posix.EAGAIN
import platform.posix.EINPROGRESS
import platform.posix.EINTR
import platform.posix.EWOULDBLOCK
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.O_NONBLOCK
import platform.posix.POLLOUT
import platform.posix.SHUT_WR
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.SO_NOSIGPIPE
import platform.posix.SO_SNDTIMEO
import platform.posix.addrinfo
import platform.posix.close
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.getsockopt
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.socket
import platform.posix.socklen_tVar
import platform.posix.timeval
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Optional iOS host bridge for MFi ExternalAccessory (`EAAccessory` / `EASession`) or CoreBluetooth
 * peripheral transports when bound by the Swift iOS app container (#731).
 */
public interface IosExternalPeripheralTransportHook {
    public suspend fun sendUsbOrMfi(
        deviceEndpoint: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult

    public suspend fun sendBluetooth(
        deviceAddress: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult

    public suspend fun readSerialLine(
        devicePath: String,
        baudRate: Int,
        timeoutMs: Int,
        pollCommand: ByteArray?,
    ): LocalSerialReadOutcome
}

/**
 * Creates the iOS / iPadOS native peripheral hardware gateway (#731).
 *
 * - Real POSIX BSD TCP/IP port 9100 ESC/POS thermal printer & cash-drawer socket driver (`getaddrinfo` +
 *   non-blocking `connect`/`poll` with bounded timeout + `SO_NOSIGPIPE` + `SO_SNDTIMEO` + `send`).
 * - Optional [IosExternalPeripheralTransportHook] for MFi ExternalAccessory / CoreBluetooth printers & scales
 *   (fails closed when not attached).
 */
/**
 * App-private iOS persistence for station [LocalPeripheralStationConfig] under Application Support
 * with `NSDataWritingAtomic`, `NSFileProtectionCompleteUntilFirstUserAuthentication`, and backup exclusion.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
public class IosPeripheralStationConfigStore : LocalPeripheralStationConfigStore {
    private val lock = NSRecursiveLock()

    private fun directoryPath(): String? {
        val base = NSSearchPathForDirectoriesInDomains(
            NSApplicationSupportDirectory,
            NSUserDomainMask,
            true,
        ).firstOrNull() as? String ?: return null
        return "$base/ukkera-pos/${LocalPeripheralStationConfigCodecV1.DIR_NAME}"
    }

    private fun filePath(): String? = directoryPath()?.let { "$it/${LocalPeripheralStationConfigCodecV1.FILE_NAME}" }

    override fun load(): LocalPeripheralStationConfig? {
        lock.lock()
        try {
            val path = filePath() ?: return null
            val fm = NSFileManager.defaultManager
            if (!fm.fileExistsAtPath(path)) return null
            val data = NSData.dataWithContentsOfFile(path) ?: return null
            if (data.length == 0UL || data.length > LocalPeripheralStationConfigCodecV1.MAX_BYTES.toULong()) return null
            val size = data.length.toInt()
            val bytes = ByteArray(size)
            bytes.usePinned { pinned -> memcpy(pinned.addressOf(0), data.bytes, data.length) }
            return LocalPeripheralStationConfigCodecV1.decodeBytes(bytes)
        } catch (_: Exception) {
            return null
        } finally {
            lock.unlock()
        }
    }

    override fun save(config: LocalPeripheralStationConfig): Result<Unit> {
        lock.lock()
        try {
            val bytes = try {
                LocalPeripheralStationConfigCodecV1.encodeBytes(config)
            } catch (e: Exception) {
                return Result.failure(e)
            }
            val dir = directoryPath() ?: return Result.failure(IllegalStateException("iOS Application Support unavailable."))
            val path = "$dir/${LocalPeripheralStationConfigCodecV1.FILE_NAME}"
            val fm = NSFileManager.defaultManager
            if (!fm.fileExistsAtPath(dir)) {
                if (!fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)) {
                    return Result.failure(IllegalStateException("Could not create iOS station peripheral config directory."))
                }
                NSURL.fileURLWithPath(dir).setResourceValue(
                    NSNumber(bool = true),
                    forKey = NSURLIsExcludedFromBackupKey,
                    error = null,
                )
            }
            val data = bytes.usePinned { pinned ->
                NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
            }
            val options = NSDataWritingAtomic or NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
            if (!data.writeToFile(path, options = options, error = null)) {
                return Result.failure(IllegalStateException("Failed to write iOS station peripheral config."))
            }
            NSURL.fileURLWithPath(path).setResourceValue(
                NSNumber(bool = true),
                forKey = NSURLIsExcludedFromBackupKey,
                error = null,
            )
            return Result.success(Unit)
        } catch (e: Exception) {
            return Result.failure(e)
        } finally {
            lock.unlock()
        }
    }
}

public fun createIosPeripheralHardwareGateway(
    externalHook: IosExternalPeripheralTransportHook? = null,
    initialConfig: LocalPeripheralStationConfig = LocalPeripheralStationConfig(),
    configStore: LocalPeripheralStationConfigStore? = null,
): LocalPeripheralHardwareGateway {
    val ios = BilingualRtlCodeIsolation.isolateCode("iOS")
    val tcp = BilingualRtlCodeIsolation.isolateCode("TCP/IP 9100")
    val extAcc = BilingualRtlCodeIsolation.isolateCode("ExternalAccessory")
    val hid = BilingualRtlCodeIsolation.isolateCode("HID")
    val usb = BilingualRtlCodeIsolation.isolateCode("USB")
    val ean13 = BilingualRtlCodeIsolation.isolateCode("EAN-13")
    val mfi = BilingualRtlCodeIsolation.isolateCode("Apple MFi ExternalAccessory")
    return LocalPeripheralHardwareDriverBase(
        capabilities = LocalPeripheralDriverCapabilities(
            platformFamily = PlatformFamily.IOS,
            supportsTcpEscPos = true,
            supportsUsbEscPos = externalHook != null,
            supportsBluetoothEscPos = externalHook != null,
            supportsSerialScanner = externalHook != null,
            supportsSerialScale = externalHook != null,
            transportNotes = LocalText(
                if (externalHook != null) {
                    "iOS native drivers active: TCP/IP 9100 ESC/POS BSD sockets, ExternalAccessory/Bluetooth bridge, HID keyboard-wedge scanner, and EAN-13 scale labels."
                } else {
                    "iOS native drivers active: TCP/IP 9100 ESC/POS network printers, HID keyboard-wedge USB/Bluetooth scanners, and EAN-13 scale labels. Direct USB/Bluetooth thermal printers on iOS require Apple MFi ExternalAccessory hardware entitlements and a dedicated host accessory bridge."
                },
                if (externalHook != null) {
                    "برامج تشغيل $ios الأصلية مفعّلة: منافذ شبكة $tcp وجسر $extAcc/البلوتوث وماسح $hid وملصقات الميزان $ean13."
                } else {
                    "برامج تشغيل $ios الأصلية مفعّلة: طابعات الشبكة $tcp وماسحات $hid ($usb/بلوتوث) وملصقات الميزان $ean13. تتطلب طابعات $usb/البلوتوث المباشرة على $ios ترخيص $mfi وجسر ملحقات خاصًا."
                },
            ),
        ),
        transport = IosPeripheralByteTransport(externalHook),
        initialConfig = initialConfig,
        configStore = configStore,
    )
}

@OptIn(ExperimentalForeignApi::class)
internal class IosPeripheralByteTransport(
    private val externalHook: IosExternalPeripheralTransportHook?,
) : LocalPeripheralByteTransport {

    override suspend fun sendTcp9100(
        host: String,
        port: Int,
        payload: ByteArray,
        connectTimeoutMs: Int,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty() || port !in 1..65_535) {
            return@withContext LocalPeripheralActionResult.FailedBeforeDispatch("Invalid TCP printer endpoint '$host:$port'.")
        }
        sendOverPosixTcpSocket(
            host = cleanHost,
            port = port,
            payload = payload,
            connectTimeoutMs = connectTimeoutMs.coerceIn(250, 15_000),
            writeTimeoutMs = writeTimeoutMs.coerceIn(250, 30_000),
        )
    }

    override suspend fun sendUsb(
        deviceEndpoint: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = externalHook?.sendUsbOrMfi(deviceEndpoint, payload, writeTimeoutMs)
        ?: LocalPeripheralActionResult.FailedBeforeDispatch(
            "iOS MFi ExternalAccessory printer bridge is not attached; use TCP/IP 9100 or bind ExternalAccessory host hook.",
        )

    override suspend fun sendBluetooth(
        deviceAddress: String,
        payload: ByteArray,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = externalHook?.sendBluetooth(deviceAddress, payload, writeTimeoutMs)
        ?: LocalPeripheralActionResult.FailedBeforeDispatch(
            "iOS ExternalAccessory / CoreBluetooth printer bridge is not attached.",
        )

    override suspend fun readSerialLine(
        devicePath: String,
        baudRate: Int,
        timeoutMs: Int,
        pollCommand: ByteArray?,
    ): LocalSerialReadOutcome = externalHook?.readSerialLine(devicePath, baudRate, timeoutMs, pollCommand)
        ?: LocalSerialReadOutcome.Unavailable(
            "iOS serial scale/scanner bridge is not attached; use EAN-13 printed scale labels or HID keyboard-wedge scanner.",
        )

    private suspend fun sendOverPosixTcpSocket(
        host: String,
        port: Int,
        payload: ByteArray,
        connectTimeoutMs: Int,
        writeTimeoutMs: Int,
    ): LocalPeripheralActionResult = memScoped {
        val hints = alloc<addrinfo>()
        memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_STREAM

        val resPtr = alloc<CPointerVar<addrinfo>>()
        val gaiErr = getaddrinfo(host, port.toString(), hints.ptr, resPtr.ptr)
        if (gaiErr != 0 || resPtr.value == null) {
            return LocalPeripheralActionResult.FailedBeforeDispatch(
                "Could not resolve TCP printer host '$host:$port' (getaddrinfo=$gaiErr).",
            )
        }
        val firstResult = resPtr.value!!
        var fd = -1
        var writeShutDown = false
        try {
            val connectDeadline = TimeSource.Monotonic.markNow() + connectTimeoutMs.milliseconds
            var cursor: kotlinx.cinterop.CPointer<addrinfo>? = firstResult
            var lastConnectErr = 0
            while (cursor != null) {
                currentCoroutineContext().ensureActive()
                val remainingBeforeAttempt = (-connectDeadline.elapsedNow()).inWholeMilliseconds
                if (remainingBeforeAttempt <= 0L) break
                val ai = cursor.pointed
                val candidate = socket(ai.ai_family, ai.ai_socktype, ai.ai_protocol)
                if (candidate < 0) {
                    lastConnectErr = errno
                    cursor = ai.ai_next
                    continue
                }
                val noSigPipe = alloc<IntVar>().apply { value = 1 }
                setsockopt(candidate, SOL_SOCKET, SO_NOSIGPIPE, noSigPipe.ptr, sizeOf<IntVar>().convert())

                val origFlags = fcntl(candidate, F_GETFL, 0)
                if (origFlags >= 0) {
                    fcntl(candidate, F_SETFL, origFlags or O_NONBLOCK)
                }
                val rc = connect(candidate, ai.ai_addr, ai.ai_addrlen)
                val connectedOk = if (rc == 0) {
                    true
                } else if (errno == EINPROGRESS) {
                    val pfd = alloc<pollfd>().apply {
                        this.fd = candidate
                        this.events = POLLOUT.toShort()
                        this.revents = 0
                    }
                    var pollRc = 0
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val remainingMs = (-connectDeadline.elapsedNow()).inWholeMilliseconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        if (remainingMs <= 0) {
                            pollRc = 0
                            break
                        }
                        pfd.revents = 0
                        pollRc = poll(pfd.ptr, 1u, remainingMs)
                        if (pollRc < 0 && errno == EINTR) continue
                        break
                    }
                    if (pollRc > 0) {
                        val soErr = alloc<IntVar>()
                        val len = alloc<socklen_tVar>().apply { value = sizeOf<IntVar>().convert() }
                        val optRc = getsockopt(candidate, SOL_SOCKET, SO_ERROR, soErr.ptr, len.ptr)
                        if (optRc == 0 && soErr.value == 0) {
                            true
                        } else {
                            lastConnectErr = soErr.value
                            false
                        }
                    } else {
                        lastConnectErr = errno
                        false
                    }
                } else {
                    lastConnectErr = errno
                    false
                }
                if (connectedOk) {
                    if (origFlags >= 0) {
                        fcntl(candidate, F_SETFL, origFlags and O_NONBLOCK.inv())
                    }
                    fd = candidate
                    break
                } else {
                    close(candidate)
                    cursor = ai.ai_next
                }
            }
            if (fd < 0) {
                return LocalPeripheralActionResult.FailedBeforeDispatch(
                    "Could not connect to TCP printer $host:$port (errno=$lastConnectErr).",
                )
            }
            val writeDeadline = kotlin.time.TimeSource.Monotonic.markNow() + writeTimeoutMs.milliseconds
            val tv = alloc<timeval>()
            var offset = 0
            payload.usePinned { pinned ->
                while (offset < payload.size) {
                    currentCoroutineContext().ensureActive()
                    val remainingMs = (-writeDeadline.elapsedNow()).inWholeMilliseconds
                    if (remainingMs <= 0L) {
                        return LocalPeripheralActionResult.Uncertain(
                            LocalPeripheralUncertainCause.LOST_RESPONSE,
                            "TCP write timed out after $offset/${payload.size} bytes to $host:$port.",
                        )
                    }
                    tv.tv_sec = (remainingMs / 1000L).convert()
                    tv.tv_usec = ((remainingMs % 1000L) * 1000L).convert()
                    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, tv.ptr, sizeOf<timeval>().convert())
                    val written = send(fd, pinned.addressOf(offset), (payload.size - offset).convert(), 0).toInt()
                    if (written < 0) {
                        val err = errno
                        if (err == EINTR) continue
                        if (err == EAGAIN || err == EWOULDBLOCK) {
                            return LocalPeripheralActionResult.Uncertain(
                                LocalPeripheralUncertainCause.LOST_RESPONSE,
                                "TCP write timed out after $offset/${payload.size} bytes to $host:$port (errno=$err).",
                            )
                        }
                        return LocalPeripheralActionResult.Uncertain(
                            LocalPeripheralUncertainCause.DISCONNECTED,
                            "TCP write interrupted after $offset/${payload.size} bytes to $host:$port (errno=$err).",
                        )
                    }
                    if (written == 0) {
                        return LocalPeripheralActionResult.Uncertain(
                            LocalPeripheralUncertainCause.LOST_RESPONSE,
                            "TCP printer $host:$port closed connection after $offset/${payload.size} bytes.",
                        )
                    }
                    offset += written
                }
            }
            shutdown(fd, SHUT_WR)
            writeShutDown = true
            LocalPeripheralActionResult.Acknowledged("TCP $host:$port", offset)
        } finally {
            if (fd >= 0) {
                if (!writeShutDown) shutdown(fd, SHUT_WR)
                close(fd)
            }
            freeaddrinfo(firstResult)
        }
    }
}
