package com.ukkera.pos.app.setup

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId

/** Commercial store type chosen during single-owner Master branch creation. */
public enum class LocalBusinessType {
    RETAIL,
    RESTAURANT,
    CAFE,
    CLOTHING,
    SUPERMARKET,
}

/**
 * Single-account store setup input entered by the Branch Manager (or technician setting up
 * the store for them). Contains zero passwords — the single owner password transfers via
 * a separate wiped CharArray argument.
 */
public class LocalSetupQuickBranchInput(
    public val branchName: String,
    public val businessType: LocalBusinessType = LocalBusinessType.RETAIL,
    public val currencyCode: String = "EGP",
    public val taxRatePercent: String = "0",
    public val ownerDisplayName: String,
    public val ownerLogin: String,
    public val protection: SelfOwnedKeyProtectionV1 = SelfOwnedKeyProtectionV1.OS_ISOLATED,
    public val initialOperatingMode: LocalBranchOperatingMode = LocalBranchOperatingMode.TEAM,
    public val ownerOnboardingCompleted: Boolean = false,
) {
    init {
        require(branchName.trim().length in 1..160) { "Branch name must be 1..160 characters" }
        require(ownerDisplayName.trim().length in 1..128) { "Owner name must be 1..128 characters" }
        require(Regex("[a-z][a-z0-9._-]{2,63}").matches(ownerLogin)) {
            "Owner login must be 3..64 lowercase characters starting with a letter"
        }
        require(currencyCode.length == 3 && currencyCode.all { it in 'A'..'Z' }) {
            "Currency code must be 3 uppercase letters"
        }
    }

    override fun toString(): String =
        "LocalSetupQuickBranchInput(branch=$branchName, type=$businessType, currency=$currencyCode, owner=[REDACTED])"
}

/**
 * Non-secret local LAN discovery advertisement broadcast by an active Master on UDP port 47471
 * so nearby Client devices list available Masters on their Register Device screen automatically.
 *
 * Pure discovery metadata only — NEVER carries passwords, tokens, or admission authority.
 * Trust is established ONLY after the cryptographic handshake AND out-of-band confirmation
 * of the matching 6-digit confirmation code on both Master and Client.
 */
public data class LocalLanPairingBeaconV1(
    public val branchName: String,
    public val companyName: String,
    public val businessType: LocalBusinessType = LocalBusinessType.RETAIL,
    public val scope: BranchScope,
    public val hostAddress: String,
    public val pairingPort: Int,
    public val sessionTag: String,
    public val masterFingerprintShort: String = "",
    public val masterRpcPort: Int = 0,
) {
    init {
        require(branchName.isNotBlank() && branchName.length <= 160)
        require(companyName.isNotBlank() && companyName.length <= 160)
        require(LocalLanPairingInviteV1.isAllowedLanInviteHost(hostAddress)) {
            "Discovery host must be a private LAN or loopback IPv4 address"
        }
        require(pairingPort in 1..65535) { "Discovery port out of range" }
        require(masterRpcPort in 0..65535) { "Master RPC port out of range" }
        require(sessionTag.length == 32 && sessionTag.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Session tag must be 32 lowercase hex characters"
        }
    }

    /** Stable deduplication key for one discovered Master endpoint on the LAN. */
    public val key: String get() = "${scope.branchId.value}@$hostAddress:$pairingPort"

    /** Converts this discovered LAN beacon into a transport-only courier invite (no QR needed). */
    public fun toCourierInvite(): LocalLanPairingInviteV1 = LocalLanPairingInviteV1(
        scope = scope,
        hostAddress = hostAddress,
        hostPort = pairingPort,
        pairingToken = sessionTag,
        masterRpcPort = masterRpcPort,
    )

    public fun encodeWire(): ByteArray {
        val safeBranch = sanitizeField(branchName)
        val safeCompany = sanitizeField(companyName)
        require(safeBranch.isNotBlank()) { "Branch name cannot be blank after wire sanitization" }
        require(safeCompany.isNotBlank()) { "Company name cannot be blank after wire sanitization" }
        val safeFp = sanitizeField(masterFingerprintShort)
        val raw = buildString {
            append(WIRE_MAGIC).append('|')
            append(safeBranch).append('|')
            append(safeCompany).append('|')
            append(businessType.name).append('|')
            append(scope.organizationId.value).append('|')
            append(scope.companyId.value).append('|')
            append(scope.branchId.value).append('|')
            append(hostAddress).append('|')
            append(pairingPort).append('|')
            append(sessionTag).append('|')
            append(safeFp)
            if (masterRpcPort in 1..65535) {
                append('|').append(masterRpcPort)
            }
        }
        return raw.encodeToByteArray()
    }

    public companion object {
        public const val UDP_PORT: Int = 47471
        public const val WIRE_MAGIC: String = "UKKDISC1"
        public const val PROBE_MAGIC: String = "UKKPROBE1"
        public const val MAX_WIRE_BYTES: Int = 768

        private fun sanitizeField(value: String): String =
            value.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim().take(160)

        public fun decodeWire(bytes: ByteArray): LocalLanPairingBeaconV1? {
            if (bytes.isEmpty() || bytes.size > MAX_WIRE_BYTES) return null
            val text = runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull() ?: return null
            val parts = text.trim().split('|')
            if ((parts.size != 11 && parts.size != 12) || parts[0] != WIRE_MAGIC) return null
            return runCatching {
                val type = LocalBusinessType.entries.firstOrNull { it.name == parts[3] } ?: return null
                val scope = BranchScope(DomainId(parts[4]), DomainId(parts[5]), DomainId(parts[6]))
                val port = parts[8].toInt()
                val rpcPort = if (parts.size == 12) parts[11].toInt() else 0
                LocalLanPairingBeaconV1(
                    branchName = parts[1],
                    companyName = parts[2],
                    businessType = type,
                    scope = scope,
                    hostAddress = parts[7],
                    pairingPort = port,
                    sessionTag = parts[9],
                    masterFingerprintShort = parts[10],
                    masterRpcPort = rpcPort,
                )
            }.getOrNull()
        }
    }
}

/**
 * Computes a deterministic, MITM-resistant Bluetooth-style 6-digit numeric comparison code
 * (formatted as `"XXX XXX"`) over the shared pairing handshake transcript. Both Client and
 * Master compute this independently from the exact branch scope, device identity, and
 * cryptographic challenge/session material; a MITM substituting keys produces a different code.
 */
public fun computePairingMatchCodeV1(
    scope: BranchScope,
    sessionTag: String,
    deviceId: DomainId,
    materialDigestHex: String = "",
): String {
    val transcript = buildString {
        append("UKK-PAIR-SAS-V1|")
        append(scope.organizationId.value).append('|')
        append(scope.companyId.value).append('|')
        append(scope.branchId.value).append('|')
        append(sessionTag.lowercase()).append('|')
        append(deviceId.value.lowercase()).append('|')
        append(materialDigestHex.lowercase())
    }
    val digestHex = sha256(transcript.encodeToByteArray()).value
    val raw = digestHex.substring(0, 8).toLong(16) and 0x7FFF_FFFFL
    val sixDigits = (raw % 1_000_000L).toString().padStart(6, '0')
    return "${sixDigits.substring(0, 3)} ${sixDigits.substring(3, 6)}"
}

/** Preset roles selectable by an employee self-registering on a paired Client device. */
public enum class LocalEmployeeRolePreset {
    CASHIER,
    INVENTORY,
    RETURNS_REFUNDS,
    MANAGER,
}

/** Status of a Client-submitted employee self-registration waiting for Master Manager approval. */
public enum class LocalSelfRegistrationStatus {
    PENDING,
    APPROVED,
    REJECTED,
    EXPIRED,
    USERNAME_TAKEN,
    SOLO_MODE_ACTIVE,
}

/** Public branch info auto-fetched by a paired Client for zero-config employee registration. */
public data class LocalBranchRegistrationInfoV1(
    public val branchName: String,
    public val companyName: String,
    public val businessType: LocalBusinessType = LocalBusinessType.RETAIL,
    public val currencyCode: String = "EGP",
)

/** View of a pending or decided employee self-registration submitted from a paired Client. */
public data class LocalPendingEmployeeRegistrationView(
    public val requestId: DomainId,
    public val login: String,
    public val displayName: String,
    public val requestedRole: LocalEmployeeRolePreset,
    public val requestedActions: Set<SecurityAction>,
    public val sourceDeviceName: String,
    public val status: LocalSelfRegistrationStatus = LocalSelfRegistrationStatus.PENDING,
)
