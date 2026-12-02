package com.ukkera.pos.security

import java.security.Provider
import javax.crypto.SecretKeyFactory
import org.bouncycastle.jcajce.provider.symmetric.PBEPBKDF2

/** The same UTF-8 PBKDF2-HMAC-SHA256/256 primitive on every supported Android version. */
internal object AndroidNativePasswordKeyDerivation {
    private const val ALGORITHM: String = "PBKDF2WithHmacSHA256"

    fun secretKeyFactory(): SecretKeyFactory = PasswordKeyFactory()

    /**
     * The bundled implementation reuses the keyed SHA-256 state across PBKDF2 rounds.
     * Android's platform implementation can cross into its native digest repeatedly for
     * each round. Keep the UTF-8 input and work factor used by previously saved verifiers.
     * Each call owns a fresh factory and SPI. The descriptor is never installed globally.
     */
    private class PasswordKeyFactory : SecretKeyFactory(
        PBEPBKDF2.PBKDF2withSHA256(),
        ProviderDescriptor,
        ALGORITHM,
    )

    // The double-version constructor is available on API 24. This provider is only the
    // required JCA descriptor: no service discovery, reflective class name or registration.
    @Suppress("DEPRECATION")
    private object ProviderDescriptor : Provider(
        "UkkeraPbkdf2", 1.0, "Private official PBKDF2-HMAC-SHA256 adapter",
    )
}
