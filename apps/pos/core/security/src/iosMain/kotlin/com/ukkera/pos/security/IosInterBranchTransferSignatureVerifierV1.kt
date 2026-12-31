package com.ukkera.pos.security

internal actual fun verifyP256LowSP1363Signature(
    publicPoint: ByteArray,
    message: ByteArray,
    signature: ByteArray,
): Boolean = try {
    IosSelfOwnedSigningKey.verifyP256LowSP1363(publicPoint, message, signature)
} catch (_: Exception) {
    false
}
