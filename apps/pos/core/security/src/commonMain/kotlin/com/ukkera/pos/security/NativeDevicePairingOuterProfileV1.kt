package com.ukkera.pos.security

/** Explicit outer profiles, independent from the inner definition/ledger format.
 * Old V1/V2 domains and purposes remain byte-for-byte unchanged. Readmission DATA
 * cannot be interpreted as authority to admit one previously absent device. */
internal enum class NativeDevicePairingOuterProfileV1(private val suffix: String,
    val purpose: String, val retirementPurpose: String) {
    ORIGINAL("/v1", LocalDevicePairingProfileV1.PURPOSE, LocalDevicePairingProfileV1.UNSIGNED_RETIREMENT_PURPOSE),
    SDK("/v2", LocalDevicePairingProfileV2.PURPOSE, LocalDevicePairingProfileV2.UNSIGNED_RETIREMENT_PURPOSE),
    READMISSION("/v3", LocalDeviceReadmissionProfileV1.PURPOSE, LocalDeviceReadmissionProfileV1.UNSIGNED_RETIREMENT_PURPOSE);

    fun domain(original: String): String {
        require(original.endsWith("/v1"))
        return original.removeSuffix("/v1") + suffix
    }

    companion object {
        fun forBody(body: NativeDevicePairingBodyV1): NativeDevicePairingOuterProfileV1 = when {
            body.requested().readmission != null -> READMISSION
            body.sdkBound -> SDK
            else -> ORIGINAL
        }

        fun decode(bytes: ByteArray, originalDomain: String): NativeDevicePairingOuterProfileV1 {
            val reader = SelfOwnedWireReaderV1(bytes)
            require(reader.string(128) == SelfOwnedInstallationProfileV1.ID)
            val actual = reader.string(128)
            return requireNotNull(entries.singleOrNull { it.domain(originalDomain) == actual })
        }
    }
}
