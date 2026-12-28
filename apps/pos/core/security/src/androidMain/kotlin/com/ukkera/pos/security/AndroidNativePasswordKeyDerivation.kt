package com.ukkera.pos.security

import android.os.Build
import java.security.Provider
import javax.crypto.SecretKeyFactory
import org.bouncycastle.jcajce.provider.symmetric.PBEPBKDF2

/** The same UTF-8 PBKDF2-HMAC-SHA256/256 primitive on every supported Android version. */
internal object AndroidNativePasswordKeyDerivation {
    private const val ALGORITHM: String = "PBKDF2WithHmacSHA256"

    /**
     * On Android API 26+, Android's built-in Conscrypt/BoringSSL `PBKDF2WithHmacSHA256` runs
     * the entire PBKDF2 loop in native C / ARMv8 crypto instructions (~4-6x faster than
     * pure-Java BouncyCastle on mid-range hardware) with identical RFC 2898 UTF-8 output.
     * Falls back to bundled BouncyCastle on API 24-25 or if the platform provider is unavailable.
     */
    fun secretKeyFactory(): SecretKeyFactory {
        if (Build.VERSION.SDK_INT >= 26) {
            runCatching { SecretKeyFactory.getInstance(ALGORITHM) }.getOrNull()?.let { return it }
        }
        return PasswordKeyFactory()
    }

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
