package com.ukkera.pos.security

/** Readmission possession DATA has its own purpose/domain. Its signature still
 * covers the complete new challenge, including the exact historical reference. */
internal object NativeDeviceReadmissionPossessionWireV1 {
    private const val ORIGINAL_DOMAIN = "target-device-pairing-possession-data/v1"
    private val profile = NativeDevicePairingOuterProfileV1.READMISSION

    fun isReadmission(bytes: ByteArray): Boolean =
        NativeDevicePairingOuterProfileV1.decode(bytes, ORIGINAL_DOMAIN) == profile

    fun encode(value: NativeDevicePairingPossessionV1): ByteArray = selfOwnedEncode(profile.domain(ORIGINAL_DOMAIN),
        LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES) {
        require(value.readmission)
        string(profile.purpose); id(value.originalActionId); string(value.challengeDigest.value)
        id(value.deviceId); id(value.keyId); string(value.descriptorDigest.value)
        string(requireNotNull(value.sdkIdentityDigest).value); octets(value.signature)
    }

    fun decode(bytes: ByteArray): NativeDevicePairingPossessionV1 = selfOwnedDecode(bytes, profile.domain(ORIGINAL_DOMAIN)) {
        require(string(128) == profile.purpose)
        val action = id(); val challenge = PayloadDigest(string(64)); val device = id(); val key = id()
        val descriptor = PayloadDigest(string(64)); val sdk = PayloadDigest(string(64))
        NativeDevicePairingPossessionV1(action, challenge, device, key, descriptor, octets(64), sdk, readmission = true)
    }
}
