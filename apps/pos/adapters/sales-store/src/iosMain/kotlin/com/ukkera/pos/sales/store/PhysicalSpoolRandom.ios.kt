package com.ukkera.pos.sales.store

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault

@OptIn(ExperimentalForeignApi::class)
internal actual fun physicalSpoolSecureRandomBytes(size: Int): ByteArray {
    require(size > 0) { "physical.spool.random_size" }
    val bytes = ByteArray(size)
    var transferred = false
    try {
        bytes.usePinned { pinned ->
            check(SecRandomCopyBytes(kSecRandomDefault, size.toULong(), pinned.addressOf(0)) == errSecSuccess) {
                "physical.spool.random_unavailable"
            }
        }
        transferred = true
        return bytes
    } finally {
        if (!transferred) bytes.fill(0)
    }
}
