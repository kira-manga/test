package com.ukkera.pos.sales.store

import java.security.SecureRandom

private val physicalSpoolRandom: ThreadLocal<SecureRandom> = ThreadLocal.withInitial(::SecureRandom)

internal actual fun physicalSpoolSecureRandomBytes(size: Int): ByteArray {
    require(size > 0) { "physical.spool.random_size" }
    return ByteArray(size).also { checkNotNull(physicalSpoolRandom.get()).nextBytes(it) }
}
