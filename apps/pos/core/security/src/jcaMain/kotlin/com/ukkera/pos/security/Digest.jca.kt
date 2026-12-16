package com.ukkera.pos.security

import java.security.MessageDigest

private val threadLocalSha256: ThreadLocal<MessageDigest> = object : ThreadLocal<MessageDigest>() {
    override fun initialValue(): MessageDigest = MessageDigest.getInstance("SHA-256")
}

public actual fun sha256(bytes: ByteArray): PayloadDigest {
    val md = checkNotNull(threadLocalSha256.get())
    md.reset()
    return md.digest(bytes).hexDigest()
}
