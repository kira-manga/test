package com.ukkera.pos.app.setup

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId

/**
 * Compact transport/scope bootstrap payload encoded into a QR code or copyable pairing code.
 * Pure DATA ONLY: never carries credentials, never grants admission, never replaces Master pinning
 * or Company Head approval.
 */
public data class LocalLanPairingInviteV1(
    public val scope: BranchScope,
    public val hostAddress: String,
    public val hostPort: Int,
    public val pairingToken: String,
    /**
     * Optional Master mTLS RPC listen port (`1..65535`) so paired Clients can connect directly
     * over mTLS immediately after approval without waiting 15-25s for slow LAN mDNS discovery.
     * `0` means unspecified (fall back to mDNS discovery).
     */
    public val masterRpcPort: Int = 0,
) {
    init {
        require(listOf(scope.organizationId, scope.companyId, scope.branchId).distinct().size == 3)
        require(isAllowedLanInviteHost(hostAddress)) { "Invite host must be a private LAN or loopback IPv4 address" }
        require(hostPort in 1..65535) { "Invite port out of range" }
        require(masterRpcPort in 0..65535) { "Master RPC port out of range" }
        require(pairingToken.length == 32 && pairingToken.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Pairing token must be 32 lowercase hex characters"
        }
    }

    /** Short human-verifiable code shown next to the QR for quick visual confirmation. */
    public val shortVerificationCode: String
        get() = pairingToken.substring(0, 4).uppercase() + "-" + pairingToken.substring(4, 8).uppercase()

    /** Compact URI encoded inside the QR code (~150 ASCII chars -> crisp Version 6–8 QR). */
    public fun toQrUri(): String = URI_PREFIX + encodeBase64Url(encodePayloadBytes())

    /** Copyable text code for desktop/tablet setups without a camera. */
    public fun toCopyableCode(): String = CODE_PREFIX + encodeBase64Url(encodePayloadBytes())

    override fun toString(): String =
        "LocalLanPairingInviteV1(host=$hostAddress, port=$hostPort, code=$shortVerificationCode, token=[REDACTED])"

    private fun encodePayloadBytes(): ByteArray {
        val raw = buildString {
            append("1|")
            append(scope.organizationId.value).append('|')
            append(scope.companyId.value).append('|')
            append(scope.branchId.value).append('|')
            append(hostAddress).append('|')
            append(hostPort).append('|')
            append(pairingToken)
            if (masterRpcPort in 1..65535) {
                append('|').append(masterRpcPort)
            }
        }
        return raw.encodeToByteArray()
    }

    public companion object {
        private const val URI_PREFIX = "ukkera-pair://v1/"
        private const val CODE_PREFIX = "UKK1-"
        private const val B64_URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        public fun parse(rawInput: String): LocalLanPairingInviteV1? {
            val cleaned = rawInput.trim().filterNot { it == ' ' || it == '\n' || it == '\r' || it == '\t' }
            if (cleaned.isEmpty() || cleaned.length > 512) return null
            val b64 = when {
                cleaned.startsWith(URI_PREFIX) -> cleaned.removePrefix(URI_PREFIX)
                cleaned.startsWith(CODE_PREFIX) -> cleaned.removePrefix(CODE_PREFIX)
                else -> cleaned
            }
            val decodedBytes = decodeBase64Url(b64) ?: return null
            val decoded = runCatching { decodedBytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull() ?: return null
            val parts = decoded.split('|')
            if ((parts.size != 7 && parts.size != 8) || parts[0] != "1") return null
            return runCatching {
                val scope = BranchScope(DomainId(parts[1]), DomainId(parts[2]), DomainId(parts[3]))
                val port = parts[5].toInt()
                val rpcPort = if (parts.size == 8) parts[7].toInt() else 0
                LocalLanPairingInviteV1(scope, parts[4], port, parts[6], rpcPort)
            }.getOrNull()
        }

        public fun isAllowedLanInviteHost(address: String): Boolean {
            val parts = address.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { part ->
                if (part.isEmpty() || (part.length > 1 && part.startsWith('0'))) return false
                part.toIntOrNull()?.takeIf { it in 0..255 } ?: return false
            }
            return when {
                octets[0] == 10 -> true // 10.0.0.0/8
                octets[0] == 172 && octets[1] in 16..31 -> true // 172.16.0.0/12
                octets[0] == 192 && octets[1] == 168 -> true // 192.168.0.0/16
                octets[0] == 169 && octets[1] == 254 -> true // 169.254.0.0/16 link-local
                octets[0] == 127 -> true // 127.0.0.0/8 loopback (emulator/local test)
                else -> false
            }
        }

        fun encodeBase64Url(bytes: ByteArray): String {
            val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
            var i = 0
            while (i < bytes.size) {
                val b0 = bytes[i++].toInt() and 0xFF
                val has1 = i < bytes.size
                val b1 = if (has1) bytes[i++].toInt() and 0xFF else 0
                val has2 = i < bytes.size
                val b2 = if (has2) bytes[i++].toInt() and 0xFF else 0
                val triple = (b0 shl 16) or (b1 shl 8) or b2
                sb.append(B64_URL[(triple ushr 18) and 0x3F])
                sb.append(B64_URL[(triple ushr 12) and 0x3F])
                if (has1) sb.append(B64_URL[(triple ushr 6) and 0x3F])
                if (has2) sb.append(B64_URL[triple and 0x3F])
            }
            return sb.toString()
        }

        fun decodeBase64Url(input: String): ByteArray? {
            if (input.isEmpty() || input.length % 4 == 1) return null
            val out = ByteArray((input.length * 3) / 4)
            var outIdx = 0
            var i = 0
            while (i < input.length) {
                val c0 = decodeChar(input[i++])
                val c1 = if (i < input.length) decodeChar(input[i++]) else -1
                val has2 = i < input.length
                val c2 = if (has2) decodeChar(input[i++]) else 0
                val has3 = i < input.length
                val c3 = if (has3) decodeChar(input[i++]) else 0
                if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) return null
                if (!has2 && (c1 and 0x0F) != 0) return null
                if (has2 && !has3 && (c2 and 0x03) != 0) return null
                val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
                out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
                if (has2 && outIdx < out.size) out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
                if (has3 && outIdx < out.size) out[outIdx++] = (triple and 0xFF).toByte()
            }
            return out.copyOf(outIdx)
        }

        private fun decodeChar(c: Char): Int = when (c) {
            in 'A'..'Z' -> c - 'A'
            in 'a'..'z' -> c - 'a' + 26
            in '0'..'9' -> c - '0' + 52
            '-' -> 62
            '_' -> 63
            else -> -1
        }
    }
}
