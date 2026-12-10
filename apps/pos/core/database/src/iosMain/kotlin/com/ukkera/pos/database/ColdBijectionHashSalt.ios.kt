package com.ukkera.pos.database

import com.ukkera.pos.security.IosLocalAuthenticationEntropy

internal actual fun coldBijectionRandomSalt(): ByteArray {
    val bytes = ByteArray(ColdBijectionHashV2.SALT_BYTES)
    try {
        IosLocalAuthenticationEntropy.fill(bytes)
        return bytes
    } catch (failure: Throwable) {
        bytes.fill(0)
        throw failure
    }
}
