package com.ukkera.pos.security

import java.security.SecureRandom

/** Shared JCA CSPRNG implementation for Android and Desktop; not a substitute for protected keys. */
public class JcaLocalAuthenticationEntropy(private val random: SecureRandom = SecureRandom()) : LocalAuthenticationEntropy {
    override fun fill(bytes: ByteArray): Unit = random.nextBytes(bytes)
}
