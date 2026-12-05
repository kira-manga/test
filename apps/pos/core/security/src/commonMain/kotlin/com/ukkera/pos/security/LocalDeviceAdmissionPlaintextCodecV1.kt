package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Exact existing protected ADMISSION plaintext, shared with the closed native reader.
 * The caller must authenticate/decrypt the expected binding FIRST. This codec neither
 * opens ciphertext nor proves current membership, a native source or any authority.
 * The persisted schema/field order/defaults remain the original Room representation. */
public object LocalDeviceAdmissionPlaintextCodecV1 {
    public fun encode(value: LocalDeviceAdmission): ByteArray = admissionCodec {
        val wire = AdmissionPlaintextV1.capture(value)
        wire.value()
        val bytes = admissionJson.encodeToString(AdmissionPlaintextV1.serializer(), wire)
            .encodeToByteArray(throwOnInvalidSequence = true)
        if (bytes.size !in 1..ProtectedLocalTable.ADMISSION.maximumPlaintextBytes) {
            bytes.fill(0)
            error("Protected plaintext exceeds its profile")
        }
        bytes
    }

    public fun decode(binding: ProtectedLocalBinding, plaintext: ByteArray): LocalDeviceAdmission = admissionCodec {
        require(binding.table == ProtectedLocalTable.ADMISSION && binding.schemaVersion == 1)
        binding.requirePlaintextSize(plaintext.size)
        val snapshot = plaintext.copyOf()
        try {
            val wire = admissionJson.decodeFromString(AdmissionPlaintextV1.serializer(),
                snapshot.decodeToString(throwOnInvalidSequence = true))
            val value = wire.value()
            require(binding.key.scope == value.scope && binding.key.recordId == value.deviceId &&
                binding.revision == value.revision)
            val canonical = encode(value)
            try { require(canonical.contentEquals(snapshot)) } finally { canonical.fill(0) }
            value
        } finally { snapshot.fill(0) }
    }
}

private const val ADMISSION_SCHEMA_V1 = "ukkera.local-device-admission/v1"
private val admissionJson = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = false
    isLenient = false
    coerceInputValues = false
    allowSpecialFloatingPointValues = false
    allowStructuredMapKeys = false
    prettyPrint = false
}

private inline fun <T> admissionCodec(block: () -> T): T = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    // Preserve Room's fixed failure, with no parser message, plaintext or cause.
    throw IllegalStateException("Protected local record unavailable")
}

@Serializable
private class AdmissionPlaintextV1(
    val schema: String,
    val scope: BranchScope,
    val deviceId: DomainId,
    val revision: Revision,
    val admitted: Boolean,
    val publicKeyIdentifier: String?,
    val publicFingerprint: String?,
    val capabilities: List<String>,
) {
    fun value(): LocalDeviceAdmission {
        require(schema == ADMISSION_SCHEMA_V1 && capabilities.size <= ProtectedLocalStorageFormat.MAX_DEVICE_CAPABILITIES)
        val captured = capabilities.toSet()
        require(captured.size == capabilities.size)
        return LocalDeviceAdmission(scope, deviceId, revision, admitted, publicKeyIdentifier, publicFingerprint, captured)
    }

    companion object {
        fun capture(value: LocalDeviceAdmission): AdmissionPlaintextV1 = AdmissionPlaintextV1(ADMISSION_SCHEMA_V1,
            value.scope, value.deviceId, value.revision, value.admitted, value.publicKeyIdentifier,
            value.publicFingerprint, value.capabilities.sorted())
    }
}
