package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.security.sha256
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal enum class LanPairingVerb(val wire: String, val maxPayloadBytes: Int) {
    /** Public non-secret Master discovery info for quiet manual IP/port fallback (token = "PROBE"). */
    GET_INFO("GET_INFO", 0),
    PUT_IDENTITY("PUT_IDENTITY", LocalSetupPairingDocumentKind.SDK_IDENTITY.maximumBytes),
    GET_CHALLENGE("GET_CHALLENGE", 0),
    PUT_POSSESSION("PUT_POSSESSION", LocalSetupPairingDocumentKind.POSSESSION.maximumBytes),
    GET_APPROVED("GET_APPROVED", 0);

    companion object {
        fun fromWire(value: String): LanPairingVerb? = entries.firstOrNull { it.wire == value }
    }
}

internal const val LAN_PAIRING_PROBE_TOKEN: String = "PROBE"

internal sealed interface LanPairingClientResult {
    data class Ok(val bytes: ByteArray) : LanPairingClientResult
    data object Pending : LanPairingClientResult
    data class Failed(val reason: String) : LanPairingClientResult
}

internal sealed interface LanPairingHeaderValidation {
    data class Accepted(val verb: LanPairingVerb) : LanPairingHeaderValidation
    data class Rejected(val response: ByteArray) : LanPairingHeaderValidation
}

internal class LanPairingCourierState(
    val pairingToken: String,
    private val ttl: Duration = LAN_PAIRING_SESSION_TTL,
    private val approvedGraceWindow: Duration = LAN_PAIRING_APPROVED_GRACE_WINDOW,
    private val onChanged: () -> Unit,
) {
    private val lock = LocalSetupMonitor()
    private val createdMark: TimeMark = TimeSource.Monotonic.markNow()
    private var approvedServedMark: TimeMark? = null
    private var retired: Boolean = false
    private val candidateIdentities = LinkedHashMap<String, ByteArray>()
    private var activeIdentityKey: String? = null
    private var challengeBytes: ByteArray? = null
    private var possessionBytes: ByteArray? = null
    private var approvedMasterBytes: ByteArray? = null
    private var publicBeaconBytes: ByteArray? = null
    private val challengeReady = CompletableDeferred<Unit>()
    private val approvedReady = CompletableDeferred<Unit>()

    fun setPublicBeacon(beacon: LocalLanPairingBeaconV1) {
        withSetupLock(lock) {
            if (!isExpiredLocked()) publicBeaconBytes = beacon.encodeWire()
        }
    }

    fun isExpired(): Boolean = withSetupLock(lock) { isExpiredLocked() }

    private fun isExpiredLocked(): Boolean {
        if (retired) return true
        if (createdMark.elapsedNow() > ttl) return true
        val served = approvedServedMark
        if (served != null && served.elapsedNow() > approvedGraceWindow) return true
        return false
    }

    fun hasIdentity(): Boolean = withSetupLock(lock) { !isExpiredLocked() && candidateIdentities.isNotEmpty() }
    fun hasChallenge(): Boolean = withSetupLock(lock) { !isExpiredLocked() && challengeBytes != null }
    fun hasPossession(): Boolean = withSetupLock(lock) { !isExpiredLocked() && possessionBytes != null }
    fun hasApprovedMaster(): Boolean = withSetupLock(lock) { !isExpiredLocked() && approvedMasterBytes != null }

    fun copyIdentity(): ByteArray? = withSetupLock(lock) {
        if (isExpiredLocked()) return@withSetupLock null
        val key = activeIdentityKey ?: candidateIdentities.keys.firstOrNull() ?: return@withSetupLock null
        candidateIdentities[key]?.copyOf()
    }

    fun copyCandidateIdentities(): Map<String, ByteArray> = withSetupLock(lock) {
        if (isExpiredLocked()) emptyMap()
        else candidateIdentities.entries.associate { (k, v) -> k to v.copyOf() }
    }

    fun selectCandidateIdentity(digestKey: String): Boolean = withSetupLock(lock) {
        if (isExpiredLocked() || digestKey !in candidateIdentities) false
        else {
            activeIdentityKey = digestKey
            true
        }
    }

    fun evictCandidateIdentity(digestKey: String) {
        val changed = withSetupLock(lock) {
            val removed = candidateIdentities.remove(digestKey) ?: return@withSetupLock false
            removed.fill(0)
            if (activeIdentityKey == digestKey) {
                activeIdentityKey = candidateIdentities.keys.firstOrNull()
            }
            true
        }
        if (changed) onChanged()
    }

    fun copyPossession(): ByteArray? = withSetupLock(lock) { if (isExpiredLocked()) null else possessionBytes?.copyOf() }

    fun publishChallenge(bytes: ByteArray) {
        require(bytes.size in 1..LocalSetupPairingDocumentKind.CHALLENGE.maximumBytes)
        withSetupLock(lock) {
            if (!isExpiredLocked()) {
                challengeBytes?.fill(0)
                challengeBytes = bytes.copyOf()
            }
        }
        challengeReady.complete(Unit)
        onChanged()
    }

    fun publishApprovedMaster(bytes: ByteArray) {
        require(bytes.size in 1..LocalSetupPairingDocumentKind.APPROVED_MASTER.maximumBytes)
        withSetupLock(lock) {
            if (!isExpiredLocked()) {
                approvedMasterBytes?.fill(0)
                approvedMasterBytes = bytes.copyOf()
            }
        }
        approvedReady.complete(Unit)
        onChanged()
    }

    fun clearSecrets() {
        withSetupLock(lock) {
            retired = true
            candidateIdentities.values.forEach { it.fill(0) }
            candidateIdentities.clear()
            activeIdentityKey = null
            challengeBytes?.fill(0); challengeBytes = null
            possessionBytes?.fill(0); possessionBytes = null
            approvedMasterBytes?.fill(0); approvedMasterBytes = null
        }
        challengeReady.complete(Unit)
        approvedReady.complete(Unit)
    }

    /**
     * Validates session TTL, pairing token (constant-time), verb, and verb-specific payload
     * size BEFORE any request body buffer is allocated or read from the socket.
     */
    fun validateHeader(token: String, verbWire: String, declaredLength: Int): LanPairingHeaderValidation {
        if (isExpired()) return LanPairingHeaderValidation.Rejected(encodeLanPairingResponse("EXPIRED", ByteArray(0)))
        val verb = LanPairingVerb.fromWire(verbWire)
            ?: return LanPairingHeaderValidation.Rejected(encodeLanPairingResponse("INVALID", ByteArray(0)))
        val isPublicInfoProbe = verb == LanPairingVerb.GET_INFO && token == LAN_PAIRING_PROBE_TOKEN
        if (!isPublicInfoProbe && !constantTimeEquals(token, pairingToken)) {
            return LanPairingHeaderValidation.Rejected(encodeLanPairingResponse("UNAUTHORIZED", ByteArray(0)))
        }
        if (declaredLength < 0 || declaredLength > verb.maxPayloadBytes) {
            return LanPairingHeaderValidation.Rejected(encodeLanPairingResponse("TOO_LARGE", ByteArray(0)))
        }
        return LanPairingHeaderValidation.Accepted(verb)
    }

    /** Handles a validated, authenticated protocol exchange and returns the wire response frame. */
    fun handleValidatedRequest(verb: LanPairingVerb, payload: ByteArray): ByteArray {
        if (isExpired()) return encodeLanPairingResponse("EXPIRED", ByteArray(0))
        if (payload.size > verb.maxPayloadBytes) return encodeLanPairingResponse("TOO_LARGE", ByteArray(0))
        return when (verb) {
            LanPairingVerb.GET_INFO -> {
                val data = withSetupLock(lock) { if (isExpiredLocked()) null else publicBeaconBytes?.copyOf() }
                if (isExpired()) encodeLanPairingResponse("EXPIRED", ByteArray(0))
                else if (data == null) encodeLanPairingResponse("PENDING", ByteArray(0))
                else encodeLanPairingResponse("OK", data)
            }
            LanPairingVerb.PUT_IDENTITY -> {
                if (payload.isEmpty()) return encodeLanPairingResponse("INVALID", ByteArray(0))
                val key = sha256(payload).value
                var changed = false
                val status = withSetupLock(lock) {
                    if (isExpiredLocked()) return@withSetupLock "EXPIRED"
                    val existing = candidateIdentities[key]
                    if (existing != null) {
                        return@withSetupLock if (existing.contentEquals(payload)) "OK" else "CONFLICT"
                    }
                    if (candidateIdentities.size >= LAN_PAIRING_MAX_CANDIDATE_IDENTITIES) {
                        return@withSetupLock "CONFLICT"
                    }
                    candidateIdentities[key] = payload.copyOf()
                    if (activeIdentityKey == null) activeIdentityKey = key
                    changed = true
                    "OK"
                }
                if (changed) onChanged()
                encodeLanPairingResponse(status, ByteArray(0))
            }
            LanPairingVerb.GET_CHALLENGE -> {
                val data = withSetupLock(lock) { if (isExpiredLocked()) null else challengeBytes?.copyOf() }
                try {
                    if (isExpired()) encodeLanPairingResponse("EXPIRED", ByteArray(0))
                    else if (data == null) encodeLanPairingResponse("PENDING", ByteArray(0))
                    else encodeLanPairingResponse("OK", data)
                } finally {
                    data?.fill(0)
                }
            }
            LanPairingVerb.PUT_POSSESSION -> {
                if (payload.isEmpty()) return encodeLanPairingResponse("INVALID", ByteArray(0))
                var changed = false
                val status = withSetupLock(lock) {
                    if (isExpiredLocked()) return@withSetupLock "EXPIRED"
                    val existing = possessionBytes
                    if (existing != null) {
                        return@withSetupLock if (existing.contentEquals(payload)) "OK" else "CONFLICT"
                    }
                    possessionBytes = payload.copyOf()
                    changed = true
                    "OK"
                }
                if (changed) onChanged()
                encodeLanPairingResponse(status, ByteArray(0))
            }
            LanPairingVerb.GET_APPROVED -> {
                val data = withSetupLock(lock) {
                    if (isExpiredLocked()) return@withSetupLock null
                    approvedMasterBytes?.copyOf()?.also {
                        if (approvedServedMark == null) approvedServedMark = TimeSource.Monotonic.markNow()
                    }
                }
                try {
                    if (isExpired()) encodeLanPairingResponse("EXPIRED", ByteArray(0))
                    else if (data == null) encodeLanPairingResponse("PENDING", ByteArray(0))
                    else encodeLanPairingResponse("OK", data)
                } finally {
                    data?.fill(0)
                }
            }
        }
    }

    /**
     * Long-polling server handler: waits up to [maxWaitMillis] for `GET_CHALLENGE` or
     * `GET_APPROVED` to become available so paired Clients wake up in <5ms the instant Master
     * publishes instead of burning 1.5s-4.0s sleep-poll cycles.
     */
    suspend fun handleValidatedRequestAwaiting(
        verb: LanPairingVerb,
        payload: ByteArray,
        maxWaitMillis: Long = LAN_PAIRING_LONG_POLL_WAIT_MILLIS,
    ): ByteArray {
        if (maxWaitMillis > 0L && !isExpired()) {
            when (verb) {
                LanPairingVerb.GET_CHALLENGE -> {
                    val ready = withSetupLock(lock) { isExpiredLocked() || challengeBytes != null }
                    if (!ready) {
                        val remaining = (ttl - createdMark.elapsedNow()).inWholeMilliseconds.coerceAtLeast(0L)
                        val waitMs = minOf(maxWaitMillis, remaining)
                        if (waitMs > 0L) withTimeoutOrNull(waitMs) { challengeReady.await() }
                    }
                }
                LanPairingVerb.GET_APPROVED -> {
                    val ready = withSetupLock(lock) { isExpiredLocked() || approvedMasterBytes != null }
                    if (!ready) {
                        val remaining = (ttl - createdMark.elapsedNow()).inWholeMilliseconds.coerceAtLeast(0L)
                        val waitMs = minOf(maxWaitMillis, remaining)
                        if (waitMs > 0L) withTimeoutOrNull(waitMs) { approvedReady.await() }
                    }
                }
                else -> Unit
            }
        }
        return handleValidatedRequest(verb, payload)
    }

    /** Convenience wrapper for unit tests. */
    fun handleRequest(token: String, verbWire: String, payload: ByteArray): ByteArray =
        when (val check = validateHeader(token, verbWire, payload.size)) {
            is LanPairingHeaderValidation.Rejected -> check.response
            is LanPairingHeaderValidation.Accepted -> handleValidatedRequest(check.verb, payload)
        }
}

internal interface LanPairingServerHandle {
    val boundAddress: String
    val boundPort: Int
    fun close()
}

internal const val LAN_PAIRING_PROTOCOL_MAGIC: String = "UKKPAIR1"
internal const val LAN_PAIRING_MAX_FRAME_BYTES: Int = 2_200_000
internal const val LAN_PAIRING_MAX_CONCURRENT_CONNECTIONS: Int = 8
internal const val LAN_PAIRING_MAX_CANDIDATE_IDENTITIES: Int = 4
internal const val LAN_PAIRING_LONG_POLL_WAIT_MILLIS: Long = 3_000L
internal val LAN_PAIRING_CONNECTION_DEADLINE: Duration = 10.seconds
internal val LAN_PAIRING_SESSION_TTL: Duration = 15.minutes
internal val LAN_PAIRING_APPROVED_GRACE_WINDOW: Duration = 60.seconds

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

/** Direct TCP probe for quiet manual router fallback (returns non-secret Master beacon). */
internal expect suspend fun probeLanPairingEndpointInfo(
    hostAddress: String,
    port: Int,
): LanPairingClientResult
