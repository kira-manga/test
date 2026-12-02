package com.ukkera.pos.security

/** Separate inner definition domain for an explicit readmission. Old pairing encodings
 * are not reinterpreted, and decoding this DATA does not install a native consumer. */
internal object NativeDevicePairingWireV4 {
    private const val DOMAIN = "full-explicit-device-readmission-definition/v4"

    fun isDefinition(bytes: ByteArray): Boolean {
        val reader = SelfOwnedWireReaderV1(bytes)
        require(reader.string(128) == SelfOwnedInstallationProfileV1.ID)
        val domain = reader.string(128)
        require(domain in setOf("full-one-new-device-pairing-definition/v1",
            "full-one-new-device-pairing-definition/v2", "full-one-new-device-pairing-definition/v3", DOMAIN))
        return domain == DOMAIN
    }

    fun encodeDefinition(value: DevicePairingDefinitionFieldsV1): ByteArray = selfOwnedEncode(DOMAIN,
        LocalDevicePairingProfileV1.MAXIMUM_DEFINITION_BYTES) {
        string(LocalDeviceReadmissionProfileV1.PURPOSE)
        val bytes = requireNotNull(value.readmission).copyWireBytes()
        try { field(bytes) } finally { bytes.fill(0) }
    }

    fun decodeDefinition(bytes: ByteArray): DevicePairingDefinitionFieldsV1 = selfOwnedDecode(bytes, DOMAIN) {
        require(string(128) == LocalDeviceReadmissionProfileV1.PURPOSE)
        val encoded = field(LocalDeviceReadmissionProfileV1.MAXIMUM_DEFINITION_BYTES)
        val requested = try { LocalDeviceReadmissionDefinitionV1.decode(encoded) } finally { encoded.fill(0) }
        fields(requested)
    }

    fun fields(requested: LocalDeviceReadmissionDefinitionV1): DevicePairingDefinitionFieldsV1 {
        val service = LocalDeviceAdmissionPlaintextCodecV1.encode(requested.admission)
        return try { DevicePairingDefinitionFieldsV1(requested.request, requested.target,
            SelfOwnedOctetsV1(service, ProtectedLocalTable.ADMISSION.maximumPlaintextBytes),
            requested.retainedAdmissions, requested.sdkIdentity, requested.masterSdkOriginal, requested) }
        finally { service.fill(0) }
    }
}
