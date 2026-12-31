package com.ukkera.pos.security

/**
 * Shared iOS native-custody P-256 DER <-> canonical low-S IEEE P1363 (64-byte) signature helpers
 * and hex/Base utilities used by iOS self-owned provisioner, target, and Master receipt custody
 * (#447, #436). Delegates strict DER/low-S scalar logic to shared [P256LowSCodec].
 */
internal object IosP256LowS {
    fun isCanonicalLowSP1363(sig: ByteArray): Boolean = P256LowSCodec.isCanonicalLowSP1363(sig)

    fun derToLowSP1363(der: ByteArray): ByteArray = P256LowSCodec.derToLowSP1363(der)

    fun p1363ToDer(sig: ByteArray): ByteArray = P256LowSCodec.lowSP1363ToDer(sig)

    fun bytesToHex(bytes: ByteArray): String = P256LowSCodec.bytesToHex(bytes)

    fun hexToBytes(hex: String): ByteArray = P256LowSCodec.hexToBytes(hex)
}

internal fun signIosCustodyDocumentP1363(key: IosSelfOwnedSigningKey, domain: String, payload: ByteArray): ByteArray {
    val der = when (domain) {
        SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN -> key.signBindingBody(payload)
        SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN -> key.signJournalRecord(payload)
        SelfOwnedIosNativeProfileV1.SDK_ASSOCIATION_DOMAIN -> key.signSdkAssociation(payload)
        else -> error("Unsupported iOS signing domain")
    }
    return try {
        val p1363 = P256LowSCodec.derToLowSP1363(der)
        val lowSDer = try {
            P256LowSCodec.lowSP1363ToDer(p1363)
        } catch (failure: Throwable) {
            p1363.fill(0)
            throw failure
        }
        try {
            if (!key.verifyDomainSeparated(domain, payload, lowSDer)) {
                p1363.fill(0)
                error("iOS low-S signature self-verification failed")
            }
        } finally {
            lowSDer.fill(0)
        }
        p1363
    } finally {
        der.fill(0)
    }
}
