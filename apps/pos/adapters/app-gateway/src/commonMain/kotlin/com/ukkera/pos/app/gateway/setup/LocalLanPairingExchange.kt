package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import kotlinx.coroutines.CoroutineScope

internal enum class LanPairingVerb(val wire: String, val maxPayloadBytes: Int) {
    PUT_IDENTITY("PUT_IDENTITY", LocalSetupPairingDocumentKind.SDK_IDENTITY.maximumBytes),
    GET_CHALLENGE("GET_CHALLENGE", 0),
    PUT_POSSESSION("PUT_POSSESSION", LocalSetupPairingDocumentKind.POSSESSION.maximumBytes),
    GET_APPROVED("GET_APPROVED", 0);

    companion object {
        fun fromWire(value: String): LanPairingVerb? = entries.firstOrNull { it.wire == value }
    }
}

internal sealed interface LanPairingClientResult {
    data class Ok(val bytes: ByteArray) : LanPairingClientResult
    data object Pending : LanPairingClientResult
    data class Failed(val reason: String) : LanPairingClientResult
}

internal class LanPairingCourierState(
    val pairingToken: String,
    private val onChanged: () -> Unit,
) {
    private val lock = LocalSetupMonitor()
    private var identityBytes: ByteArray? = null
    private var challengeBytes: ByteArray? = null
    private var possessionBytes: ByteArray? = null
    private var approvedMasterBytes: ByteArray? = null

    fun hasIdentity(): Boolean = withSetupLock(lock) { identityBytes != null }
    fun hasChallenge(): Boolean = withSetupLock(lock) { challengeBytes != null }
    fun hasPossession(): Boolean = withSetupLock(lock) { possessionBytes != null }
    fun hasApprovedMaster(): Boolean = withSetupLock(lock) { approvedMasterBytes != null }

    fun copyIdentity(): ByteArray? = withSetupLock(lock) { identityBytes?.copyOf() }
    fun copyPossession(): ByteArray? = withSetupLock(lock) { possessionBytes?.copyOf() }

    fun publishChallenge(bytes: ByteArray) {
        require(bytes.size in 1..LocalSetupPairingDocumentKind.CHALLENGE.maximumBytes)
        withSetupLock(lock) { challengeBytes = bytes.copyOf() }
        onChanged()
    }

    fun publishApprovedMaster(bytes: ByteArray) {
        require(bytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
        withSetupLock(lock) { approvedMasterBytes = bytes.copyOf() }
        onChanged()
    }

    fun clearSecrets() {
        withSetupLock(lock) {
            identityBytes?.fill(0); identityBytes = null
            challengeBytes?.fill(0); challengeBytes = null
            possessionBytes?.fill(0); possessionBytes = null
            approvedMasterBytes?.fill(0); approvedMasterBytes = null
        }
    }

    /** Handles a single authenticated protocol exchange and returns the wire response frame. */
    fun handleRequest(token: String, verbWire: String, payload: ByteArray): ByteArray {
        if (!constantTimeEquals(token, pairingToken)) return encodeLanPairingResponse("UNAUTHORIZED", ByteArray(0))
        val verb = LanPairingVerb.fromWire(verbWire) ?: return encodeLanPairingResponse("INVALID", ByteArray(0))
        if (payload.size > verb.maxPayloadBytes) return encodeLanPairingResponse("TOO_LARGE", ByteArray(0))
        return when (verb) {
            LanPairingVerb.PUT_IDENTITY -> {
                if (payload.isEmpty()) return encodeLanPairingResponse("INVALID", ByteArray(0))
                withSetupLock(lock) { identityBytes = payload.copyOf() }
                onChanged()
                encodeLanPairingResponse("OK", ByteArray(0))
            }
            LanPairingVerb.GET_CHALLENGE -> {
                val data = withSetupLock(lock) { challengeBytes?.copyOf() }
                if (data == null) encodeLanPairingResponse("PENDING", ByteArray(0))
                else encodeLanPairingResponse("OK", data)
            }
            LanPairingVerb.PUT_POSSESSION -> {
                if (payload.isEmpty()) return encodeLanPairingResponse("INVALID", ByteArray(0))
                withSetupLock(lock) { possessionBytes = payload.copyOf() }
                onChanged()
                encodeLanPairingResponse("OK", ByteArray(0))
            }
            LanPairingVerb.GET_APPROVED -> {
                val data = withSetupLock(lock) { approvedMasterBytes?.copyOf() }
                if (data == null) encodeLanPairingResponse("PENDING", ByteArray(0))
                else encodeLanPairingResponse("OK", data)
            }
        }
    }
}

internal interface LanPairingServerHandle {
    val boundAddress: String
    val boundPort: Int
    fun close()
}

internal const val LAN_PAIRING_PROTOCOL_MAGIC: String = "UKKPAIR1"
internal const val LAN_PAIRING_MAX_FRAME_BYTES: Int = 2_200_000

internal fun encodeLanPairingRequest(token: String, verb: LanPairingVerb, payload: ByteArray): ByteArray {
    val header = "$LAN_PAIRING_PROTOCOL_MAGIC\n$token\n${verb.wire}\n${payload.size}\n".encodeToByteArray()
    return ByteArray(header.size + payload.size).also { out ->
        header.copyInto(out, 0)
        if (payload.isNotEmpty()) payload.copyInto(out, header.size)
    }
}

internal fun encodeLanPairingResponse(status: String, payload: ByteArray): ByteArray {
    val header = "$status\n${payload.size}\n".encodeToByteArray()
    return ByteArray(header.size + payload.size).also { out ->
        header.copyInto(out, 0)
        if (payload.isNotEmpty()) payload.copyInto(out, header.size)
    }
}

internal fun constantTimeEquals(a: String, b: String): Boolean {
    if (a.length != b.length) return false
    var diff = 0
    for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
    return diff == 0
}

internal expect fun startLanPairingServer(
    bindAddress: String,
    state: LanPairingCourierState,
    scope: CoroutineScope,
): LanPairingServerHandle

internal expect suspend fun executeLanPairingClientRequest(
    invite: LocalLanPairingInviteV1,
    verb: LanPairingVerb,
    payload: ByteArray = ByteArray(0),
): LanPairingClientResult
