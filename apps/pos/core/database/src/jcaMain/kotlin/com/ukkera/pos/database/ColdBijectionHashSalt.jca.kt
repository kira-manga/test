package com.ukkera.pos.database

import java.security.SecureRandom

private val coldBijectionSecureRandom = SecureRandom()

internal actual fun coldBijectionRandomSalt(): ByteArray {
    val bytes = ByteArray(ColdBijectionHashV2.SALT_BYTES)
    try {
        coldBijectionSecureRandom.nextBytes(bytes)
        return bytes
    } catch (failure: Throwable) {
        bytes.fill(0)
        throw failure
    }
}
