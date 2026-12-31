package com.ukkera.pos.catalog

import com.ukkera.pos.types.Barcode

/**
 * Named release-1 barcode scanner protocols (#203 / #301 / #41):
 * - [HID_KEYBOARD_WEDGE]: USB/Bluetooth HID keyboard-wedge burst/framed scanner input.
 * - [SERIAL_ASCII_CDC]: USB-CDC / RS-232 ASCII stream scanner input terminated by CR/LF/CRLF.
 *
 * Strictly preserves leading zeros via [Barcode.exact] and fails closed on truncated,
 * oversized, control-character, invalid UTF-8, or framing-mismatch inputs.
 */
public enum class ScannerProtocolV1 {
    HID_KEYBOARD_WEDGE,
    SERIAL_ASCII_CDC,
}

public enum class ScannerLineTerminatorV1 {
    CR,
    LF,
    CRLF,
    CR_OR_LF,
    TAB,
}

public data class ScannerFramingConfigV1(
    public val protocol: ScannerProtocolV1,
    public val prefix: String = "",
    public val suffix: String = "",
    public val terminator: ScannerLineTerminatorV1 = ScannerLineTerminatorV1.CR_OR_LF,
    public val maxPayloadLength: Int = 128,
    public val maxInterKeystrokeMillis: Long = 80L,
    public val enforceBurstTiming: Boolean = false,
) {
    init {
        require(maxPayloadLength in 1..256) { "maxPayloadLength must be in 1..256" }
        require(maxInterKeystrokeMillis in 1L..5_000L) { "maxInterKeystrokeMillis must be in 1..5000 ms" }
        require(prefix.length <= 16 && suffix.length <= 16) { "prefix/suffix must be <= 16 chars" }
    }
}

public enum class ScannerDecodeFailureV1 {
    EMPTY_FRAME,
    FRAME_TOO_LONG,
    MISSING_PREFIX,
    MISSING_SUFFIX,
    INVALID_CHARACTER,
    INVALID_UTF8,
    BURST_TIMING_TOO_SLOW,
    BUFFER_OVERFLOW,
}

public sealed interface ScannerDecodeResultV1 {
    public data class Decoded(
        public val barcode: Barcode,
        public val protocol: ScannerProtocolV1,
        public val rawFrameLength: Int,
    ) : ScannerDecodeResultV1

    public data class Rejected(
        public val reason: ScannerDecodeFailureV1,
        public val detail: String,
    ) : ScannerDecodeResultV1
}

public data class ScannerKeystrokeEventV1(
    public val char: Char,
    public val timestampMillis: Long,
)

/**
 * Stateful USB/Bluetooth HID keyboard-wedge scanner decoder (#203 / #301).
 *
 * Accepts keystroke events with monotonic timestamps, validates optional prefix/suffix framing
 * and optional inter-keystroke burst speed, preserves leading zeros identically, and fails closed
 * on overflow, invalid control characters, or empty payloads.
 */
public class HidKeyboardWedgeDecoderV1(
    public val config: ScannerFramingConfigV1 = ScannerFramingConfigV1(ScannerProtocolV1.HID_KEYBOARD_WEDGE),
) {
    init {
        require(config.protocol == ScannerProtocolV1.HID_KEYBOARD_WEDGE) {
            "HidKeyboardWedgeDecoderV1 requires HID_KEYBOARD_WEDGE protocol"
        }
    }

    private val maxRawLength: Int = config.prefix.length + config.maxPayloadLength + config.suffix.length
    private val buffer = StringBuilder()
    private var lastEventMillis: Long? = null
    private var timingViolated: Boolean = false
    private var overflowed: Boolean = false
    private var pendingCr: Boolean = false

    public fun reset() {
        buffer.clear()
        lastEventMillis = null
        timingViolated = false
        overflowed = false
        pendingCr = false
    }

    /**
     * Feeds one keystroke event. Returns `null` while accumulating a frame, or a terminal
     * [ScannerDecodeResultV1] once the configured terminator completes the frame.
     */
    public fun onKeystroke(event: ScannerKeystrokeEventV1): ScannerDecodeResultV1? {
        val ch = event.char
        if (pendingCr) {
            pendingCr = false
            if (config.terminator == ScannerLineTerminatorV1.CRLF) {
                if (ch == '\n') return finalizeFrame()
                // Missing LF after CR in strict CRLF mode -> reject previous broken frame
                // WITHOUT dropping `ch` so the next valid scan cannot be silently truncated or poisoned.
                val rejected = ScannerDecodeResultV1.Rejected(
                    ScannerDecodeFailureV1.INVALID_CHARACTER,
                    "Expected LF after CR in strict CRLF framing",
                )
                reset()
                if (ch == '\r') {
                    pendingCr = true
                } else {
                    lastEventMillis = event.timestampMillis
                    if (buffer.length >= maxRawLength) {
                        overflowed = true
                    } else {
                        buffer.append(ch)
                    }
                }
                return rejected
            }
            if (config.terminator == ScannerLineTerminatorV1.CR_OR_LF && ch == '\n') {
                // Ignore trailing LF of CRLF already completed by CR
                return null
            }
        }

        val isTerminator = when (config.terminator) {
            ScannerLineTerminatorV1.CR -> ch == '\r'
            ScannerLineTerminatorV1.LF -> ch == '\n'
            ScannerLineTerminatorV1.TAB -> ch == '\t'
            ScannerLineTerminatorV1.CR_OR_LF -> ch == '\r' || ch == '\n'
            ScannerLineTerminatorV1.CRLF -> {
                if (ch == '\r') {
                    pendingCr = true
                    return null
                }
                false
            }
        }

        if (isTerminator) {
            if (config.terminator == ScannerLineTerminatorV1.CR_OR_LF && ch == '\r') {
                pendingCr = true
            }
            return finalizeFrame()
        }

        val prev = lastEventMillis
        if (config.enforceBurstTiming && prev != null) {
            val delta = event.timestampMillis - prev
            if (delta < 0L || delta > config.maxInterKeystrokeMillis) {
                timingViolated = true
            }
        }
        lastEventMillis = event.timestampMillis

        if (buffer.length >= maxRawLength) {
            overflowed = true
            return null
        }
        buffer.append(ch)
        return null
    }

    /** Convenience helper to decode a complete list of keystrokes representing one scan. */
    public fun decodeBurst(events: List<ScannerKeystrokeEventV1>): ScannerDecodeResultV1 {
        reset()
        for (event in events) {
            val result = onKeystroke(event)
            if (result != null) return result
        }
        return ScannerDecodeResultV1.Rejected(
            ScannerDecodeFailureV1.EMPTY_FRAME,
            "Incomplete HID scan burst without configured terminator ${config.terminator}",
        ).also { reset() }
    }

    private fun finalizeFrame(): ScannerDecodeResultV1 {
        val raw = buffer.toString()
        val wasOverflow = overflowed
        val wasSlow = timingViolated
        val keepPendingCr = pendingCr
        reset()
        pendingCr = keepPendingCr

        if (wasOverflow) {
            return ScannerDecodeResultV1.Rejected(
                ScannerDecodeFailureV1.BUFFER_OVERFLOW,
                "HID scanner frame exceeded maximum length $maxRawLength",
            )
        }
        if (wasSlow) {
            return ScannerDecodeResultV1.Rejected(
                ScannerDecodeFailureV1.BURST_TIMING_TOO_SLOW,
                "Inter-keystroke delay exceeded ${config.maxInterKeystrokeMillis} ms burst threshold",
            )
        }
        return validateAndExtractBarcode(raw, config)
    }
}

/**
 * Streaming USB-CDC / RS-232 ASCII barcode scanner decoder (#203 / #301).
 *
 * Handles arbitrary chunk boundaries, enforces bounded internal buffer limits, rejects invalid
 * UTF-8 and control characters, and preserves leading zeros verbatim.
 */
public class SerialAsciiScannerDecoderV1(
    public val config: ScannerFramingConfigV1 = ScannerFramingConfigV1(
        protocol = ScannerProtocolV1.SERIAL_ASCII_CDC,
        terminator = ScannerLineTerminatorV1.CRLF,
    ),
) {
    init {
        require(config.protocol == ScannerProtocolV1.SERIAL_ASCII_CDC) {
            "SerialAsciiScannerDecoderV1 requires SERIAL_ASCII_CDC protocol"
        }
    }

    private val maxRawBytes: Int =
        config.prefix.encodeToByteArray().size + config.maxPayloadLength + config.suffix.encodeToByteArray().size
    private val lineBytes = ByteArray(maxRawBytes + 2)
    private var length: Int = 0
    private var overflowed: Boolean = false
    private var lastWasCr: Boolean = false

    public fun reset() {
        lineBytes.fill(0)
        length = 0
        overflowed = false
        lastWasCr = false
    }

    /** Feeds an arbitrary chunk of raw serial bytes and returns every completed frame result. */
    public fun feed(chunk: ByteArray): List<ScannerDecodeResultV1> {
        val results = mutableListOf<ScannerDecodeResultV1>()
        for (b in chunk) {
            val code = b.toInt() and 0xFF
            if (lastWasCr) {
                lastWasCr = false
                if (config.terminator == ScannerLineTerminatorV1.CRLF) {
                    if (code == 0x0A) {
                        results += emitCurrentLine()
                        continue
                    } else {
                        results += ScannerDecodeResultV1.Rejected(
                            ScannerDecodeFailureV1.INVALID_CHARACTER,
                            "Expected LF after CR in strict CRLF serial framing",
                        )
                        clearLine()
                        // Fall through to process current byte as start of next frame
                    }
                } else if (config.terminator == ScannerLineTerminatorV1.CR_OR_LF && code == 0x0A) {
                    continue
                }
            }

            when (config.terminator) {
                ScannerLineTerminatorV1.CR -> if (code == 0x0D) {
                    results += emitCurrentLine()
                    continue
                }
                ScannerLineTerminatorV1.LF -> if (code == 0x0A) {
                    results += emitCurrentLine()
                    continue
                }
                ScannerLineTerminatorV1.TAB -> if (code == 0x09) {
                    results += emitCurrentLine()
                    continue
                }
                ScannerLineTerminatorV1.CR_OR_LF -> if (code == 0x0D || code == 0x0A) {
                    if (code == 0x0D) lastWasCr = true
                    results += emitCurrentLine()
                    continue
                }
                ScannerLineTerminatorV1.CRLF -> if (code == 0x0D) {
                    lastWasCr = true
                    continue
                }
            }

            if (length >= maxRawBytes) {
                overflowed = true
            } else {
                lineBytes[length++] = b
            }
        }
        return results
    }

    private fun emitCurrentLine(): ScannerDecodeResultV1 {
        val wasOverflow = overflowed
        val rawCopy = lineBytes.copyOf(length)
        clearLine()
        if (wasOverflow) {
            return ScannerDecodeResultV1.Rejected(
                ScannerDecodeFailureV1.BUFFER_OVERFLOW,
                "Serial ASCII scanner frame exceeded maximum $maxRawBytes bytes",
            )
        }
        val decoded = try {
            rawCopy.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            return ScannerDecodeResultV1.Rejected(
                ScannerDecodeFailureV1.INVALID_UTF8,
                "Serial scanner frame contained invalid UTF-8 byte sequence",
            )
        }
        return validateAndExtractBarcode(decoded, config)
    }

    private fun clearLine() {
        lineBytes.fill(0, 0, length)
        length = 0
        overflowed = false
    }
}

internal fun validateAndExtractBarcode(
    raw: String,
    config: ScannerFramingConfigV1,
): ScannerDecodeResultV1 {
    if (raw.isEmpty()) {
        return ScannerDecodeResultV1.Rejected(ScannerDecodeFailureV1.EMPTY_FRAME, "Empty scanner frame")
    }
    if (config.prefix.isNotEmpty() && !raw.startsWith(config.prefix)) {
        return ScannerDecodeResultV1.Rejected(
            ScannerDecodeFailureV1.MISSING_PREFIX,
            "Scanner frame missing configured prefix",
        )
    }
    if (config.suffix.isNotEmpty() && !raw.endsWith(config.suffix)) {
        return ScannerDecodeResultV1.Rejected(
            ScannerDecodeFailureV1.MISSING_SUFFIX,
            "Scanner frame missing configured suffix",
        )
    }
    val start = config.prefix.length
    val end = raw.length - config.suffix.length
    if (end <= start) {
        return ScannerDecodeResultV1.Rejected(
            ScannerDecodeFailureV1.EMPTY_FRAME,
            "Scanner payload empty after stripping prefix/suffix",
        )
    }
    val payload = raw.substring(start, end)
    if (payload.length > config.maxPayloadLength) {
        return ScannerDecodeResultV1.Rejected(
            ScannerDecodeFailureV1.FRAME_TOO_LONG,
            "Scanner payload length ${payload.length} exceeds limit ${config.maxPayloadLength}",
        )
    }
    if (payload.any { it.code < 0x20 || it.code == 0x7F || it.code in 0x80..0x9F }) {
        return ScannerDecodeResultV1.Rejected(
            ScannerDecodeFailureV1.INVALID_CHARACTER,
            "Scanner payload contains non-printable control character",
        )
    }
    val barcode = try {
        Barcode.exact(payload)
    } catch (e: IllegalArgumentException) {
        return ScannerDecodeResultV1.Rejected(
            ScannerDecodeFailureV1.INVALID_CHARACTER,
            e.message ?: "Barcode rejected by Barcode.exact",
        )
    }
    return ScannerDecodeResultV1.Decoded(
        barcode = barcode,
        protocol = config.protocol,
        rawFrameLength = raw.length,
    )
}
