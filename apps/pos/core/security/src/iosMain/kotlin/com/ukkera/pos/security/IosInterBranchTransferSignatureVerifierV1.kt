package com.ukkera.pos.security

import kotlin.coroutines.cancellation.CancellationException

internal actual fun verifyP256LowSP1363Signature(
    publicPoint: ByteArray,
    message: ByteArray,
    signature: ByteArray,
): Boolean = try {
    IosSelfOwnedSigningKey.verifyP256LowSP1363(publicPoint, message, signature)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}
