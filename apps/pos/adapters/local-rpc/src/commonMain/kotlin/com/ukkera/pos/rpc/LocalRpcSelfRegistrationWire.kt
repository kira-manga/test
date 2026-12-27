package com.ukkera.pos.rpc

import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcProcedure
import dev.p2pkit.rpc.RpcRetrySafety
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.CharArraySerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.encoding.encodeStructure

@Serializable
public enum class LocalRpcSelfRegistrationError {
    UNAVAILABLE,
    INVALID_INPUT,
    CAPACITY_FULL,
    NOT_FOUND,
}

@Serializable
public data class LocalRpcBranchInfoRequest(
    public val nonce: String = "",
) {
    public fun validateShape(): Boolean = nonce.length <= 64
}

@Serializable
public data class LocalRpcBranchInfoResponse(
    public val companyName: String,
    public val branchName: String,
    public val businessType: String = "RETAIL",
    public val currencyCode: String = "EGP",
)

/**
 * Paired-device employee self-registration request transported strictly over the P2pKit mTLS RPC
 * channel. The [password] buffer is owned by this request and scrubbed via [destroy] immediately
 * after serialization on the Client and in a `finally` block on the Master.
 */
@Serializable(with = LocalRpcSelfRegistrationSubmitRequestSerializer::class)
public class LocalRpcSelfRegistrationSubmitRequest(
    public val requestId: String,
    public val displayName: String,
    public val login: String,
    private val password: CharArray,
    public val requestedRole: String,
    public val requestedActions: List<String>,
    public val sourceDeviceName: String,
) {
    private enum class Lifetime { UNCLAIMED, CLAIMED, DESTROYED }
    private val lifetime = MutableStateFlow(Lifetime.UNCLAIMED)
    private val cleanupCompleted = CompletableDeferred<Unit>()

    internal val isCleanupComplete: Boolean get() = lifetime.value == Lifetime.DESTROYED

    internal fun claimForCallback(): Boolean = lifetime.compareAndSet(Lifetime.UNCLAIMED, Lifetime.CLAIMED)

    internal fun destroyIfUnclaimed() {
        if (lifetime.compareAndSet(Lifetime.UNCLAIMED, Lifetime.DESTROYED)) {
            password.fill('\u0000')
            cleanupCompleted.complete(Unit)
        }
    }

    internal suspend fun awaitCleanup() {
        cleanupCompleted.await()
    }

    public fun copyPassword(): CharArray? {
        if (lifetime.value == Lifetime.DESTROYED) return null
        val snapshot = password.copyOf()
        if (lifetime.value == Lifetime.DESTROYED) {
            snapshot.fill('\u0000')
            return null
        }
        return snapshot
    }

    internal fun rawPasswordForSerialization(): CharArray {
        check(lifetime.value != Lifetime.DESTROYED) { "Self-registration submit request has already been wiped" }
        return password
    }

    public fun validateShape(): Boolean {
        if (lifetime.value == Lifetime.DESTROYED) return false
        return try {
            DomainId(requestId)
            displayName.trim().length in 1..120 &&
                LOGIN_REGEX.matches(login.trim().lowercase()) &&
                password.size in 4..256 &&
                requestedRole.length in 1..40 &&
                requestedActions.size <= 128 &&
                requestedActions.all { it.length in 1..80 } &&
                sourceDeviceName.length <= 120
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    public fun destroy() {
        while (true) {
            val current = lifetime.value
            if (current == Lifetime.DESTROYED) return
            if (lifetime.compareAndSet(current, Lifetime.DESTROYED)) {
                password.fill('\u0000')
                cleanupCompleted.complete(Unit)
                return
            }
        }
    }

    override fun toString(): String = "LocalRpcSelfRegistrationSubmitRequest([REDACTED])"

    private companion object {
        private val LOGIN_REGEX = Regex("[a-z][a-z0-9._-]{2,63}")
    }
}

public object LocalRpcSelfRegistrationSubmitRequestSerializer : KSerializer<LocalRpcSelfRegistrationSubmitRequest> {
    private val charArraySerializer = CharArraySerializer()
    private val stringListSerializer = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor(
        "com.ukkera.pos.rpc.LocalRpcSelfRegistrationSubmitRequest",
    ) {
        element<String>("requestId")
        element<String>("displayName")
        element<String>("login")
        element("password", charArraySerializer.descriptor)
        element<String>("requestedRole")
        element("requestedActions", stringListSerializer.descriptor)
        element<String>("sourceDeviceName")
    }

    override fun serialize(encoder: Encoder, value: LocalRpcSelfRegistrationSubmitRequest) {
        // Do NOT destroy `value` here: `selfRegistrationSubmitProcedure` has
        // `RpcRetrySafety.Idempotent`, so P2pKit may re-serialize on retry.
        // The Client caller owns and wipes `value` in its `finally { request.destroy() }` block.
        encoder.encodeStructure(descriptor) {
            encodeStringElement(descriptor, 0, value.requestId)
            encodeStringElement(descriptor, 1, value.displayName)
            encodeStringElement(descriptor, 2, value.login)
            encodeSerializableElement(descriptor, 3, charArraySerializer, value.rawPasswordForSerialization())
            encodeStringElement(descriptor, 4, value.requestedRole)
            encodeSerializableElement(descriptor, 5, stringListSerializer, value.requestedActions)
            encodeStringElement(descriptor, 6, value.sourceDeviceName)
        }
    }

    override fun deserialize(decoder: Decoder): LocalRpcSelfRegistrationSubmitRequest {
        var requestId: String? = null
        var displayName: String? = null
        var login: String? = null
        var password: CharArray? = null
        var requestedRole: String? = null
        var requestedActions: List<String>? = null
        var sourceDeviceName: String? = null
        try {
            decoder.decodeStructure(descriptor) {
                while (true) {
                    when (val index = decodeElementIndex(descriptor)) {
                        CompositeDecoder.DECODE_DONE -> break
                        0 -> requestId = decodeStringElement(descriptor, 0)
                        1 -> displayName = decodeStringElement(descriptor, 1)
                        2 -> login = decodeStringElement(descriptor, 2)
                        3 -> {
                            password?.fill('\u0000')
                            password = decodeSerializableElement(descriptor, 3, charArraySerializer)
                        }
                        4 -> requestedRole = decodeStringElement(descriptor, 4)
                        5 -> requestedActions = decodeSerializableElement(descriptor, 5, stringListSerializer)
                        6 -> sourceDeviceName = decodeStringElement(descriptor, 6)
                        else -> throw SerializationException("Unknown field index: $index")
                    }
                }
            }
            val actualPassword = password ?: throw SerializationException("Missing password field")
            val result = LocalRpcSelfRegistrationSubmitRequest(
                requestId = requestId ?: throw SerializationException("Missing requestId field"),
                displayName = displayName ?: throw SerializationException("Missing displayName field"),
                login = login ?: throw SerializationException("Missing login field"),
                password = actualPassword,
                requestedRole = requestedRole ?: throw SerializationException("Missing requestedRole field"),
                requestedActions = requestedActions ?: emptyList(),
                sourceDeviceName = sourceDeviceName ?: "",
            )
            password = null // ownership transferred to result
            return result
        } finally {
            password?.fill('\u0000')
        }
    }
}

@Serializable
public data class LocalRpcSelfRegistrationStatusRequest(
    public val requestId: String,
) {
    public fun validateShape(): Boolean = try {
        DomainId(requestId)
        true
    } catch (_: IllegalArgumentException) {
        false
    }
}

@Serializable
public data class LocalRpcSelfRegistrationStatusResponse(
    public val requestId: String,
    public val status: String,
)

/**
 * Typed status-poll outcome so clients distinguish a Master-confirmed [NotFound] from transient
 * disconnect/reconnect/transport failures ([TransientUnavailable]) and never prematurely expire
 * a pending self-registration during a brief LAN reconnect.
 */
public sealed interface LocalRpcSelfRegistrationStatusOutcome {
    public data class Status(public val response: LocalRpcSelfRegistrationStatusResponse) : LocalRpcSelfRegistrationStatusOutcome
    public data object NotFound : LocalRpcSelfRegistrationStatusOutcome
    public data object TransientUnavailable : LocalRpcSelfRegistrationStatusOutcome
}

/**
 * Master-side business handler for paired-device employee self-registration.
 * [sourceDeviceId] is ALWAYS derived from the verified mTLS peer admission on the Master,
 * never from client-supplied request fields.
 */
public interface LocalRpcSelfRegistrationHandler {
    public fun branchInfo(sourceDeviceId: DomainId): LocalRpcBranchInfoResponse?

    /**
     * Submits (or idempotently re-checks) a pending employee self-registration.
     * Ownership of [passwordCopy] transfers to the handler, which MUST scrub it when done.
     */
    public suspend fun submitRegistration(
        sourceDeviceId: DomainId,
        requestId: DomainId,
        displayName: String,
        login: String,
        passwordCopy: CharArray,
        requestedRole: String,
        requestedActions: List<String>,
        sourceDeviceName: String,
    ): LocalRpcSelfRegistrationStatusResponse?

    /** Returns status strictly if [requestId] was submitted by [sourceDeviceId]; null otherwise. */
    public fun queryRegistrationStatus(
        sourceDeviceId: DomainId,
        requestId: DomainId,
    ): LocalRpcSelfRegistrationStatusResponse?
}

internal val selfRegistrationBranchInfoProcedure: RpcProcedure<
    LocalRpcBranchInfoRequest,
    LocalRpcBranchInfoResponse,
    LocalRpcSelfRegistrationError,
> = RpcProcedure(
    name = "pos.registration.branch-info",
    version = 1,
    request = LocalRpcBranchInfoRequest.serializer(),
    response = LocalRpcBranchInfoResponse.serializer(),
    applicationError = LocalRpcSelfRegistrationError.serializer(),
    retrySafety = RpcRetrySafety.Idempotent,
    requestLimitBytes = 256,
    responseLimitBytes = 2048,
    errorLimitBytes = 64,
)

internal val selfRegistrationSubmitProcedure: RpcProcedure<
    LocalRpcSelfRegistrationSubmitRequest,
    LocalRpcSelfRegistrationStatusResponse,
    LocalRpcSelfRegistrationError,
> = RpcProcedure(
    name = "pos.registration.submit",
    version = 1,
    request = LocalRpcSelfRegistrationSubmitRequestSerializer,
    response = LocalRpcSelfRegistrationStatusResponse.serializer(),
    applicationError = LocalRpcSelfRegistrationError.serializer(),
    retrySafety = RpcRetrySafety.Idempotent,
    requestLimitBytes = 8192,
    responseLimitBytes = 512,
    errorLimitBytes = 64,
)

internal fun selfRegistrationSubmitProcedureWithCustody(
    custody: LocalRpcBusinessRequestCustody,
): RpcProcedure<
    LocalRpcSelfRegistrationSubmitRequest,
    LocalRpcSelfRegistrationStatusResponse,
    LocalRpcSelfRegistrationError,
> = RpcProcedure(
    name = selfRegistrationSubmitProcedure.name,
    version = selfRegistrationSubmitProcedure.version,
    request = custody.serializer(
        selfRegistrationSubmitProcedure.request,
        { it.isCleanupComplete },
        { it.destroyIfUnclaimed() },
        { it.destroy() },
        { it.awaitCleanup() },
    ),
    response = selfRegistrationSubmitProcedure.response,
    applicationError = selfRegistrationSubmitProcedure.applicationError,
    retrySafety = selfRegistrationSubmitProcedure.retrySafety,
    requestLimitBytes = selfRegistrationSubmitProcedure.requestLimitBytes,
    responseLimitBytes = selfRegistrationSubmitProcedure.responseLimitBytes,
    errorLimitBytes = selfRegistrationSubmitProcedure.errorLimitBytes,
)

internal val selfRegistrationStatusProcedure: RpcProcedure<
    LocalRpcSelfRegistrationStatusRequest,
    LocalRpcSelfRegistrationStatusResponse,
    LocalRpcSelfRegistrationError,
> = RpcProcedure(
    name = "pos.registration.status",
    version = 1,
    request = LocalRpcSelfRegistrationStatusRequest.serializer(),
    response = LocalRpcSelfRegistrationStatusResponse.serializer(),
    applicationError = LocalRpcSelfRegistrationError.serializer(),
    retrySafety = RpcRetrySafety.Idempotent,
    requestLimitBytes = 256,
    responseLimitBytes = 512,
    errorLimitBytes = 64,
)
