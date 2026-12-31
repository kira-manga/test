package com.ukkera.pos.security

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.CoreCrypto.kCCSuccess

/**
 * Native CommonCrypto/entropy composition, using the same shared credential-v1 workflow as
 * JCA. No Keychain, service lifetime or device qualification is implied by this adapter.
 * Owned buffers are cleared; temporary runtime strings and OS crypto memory cannot be promised erased.
 */
public class IosLocalPasswordHasher(
    pepper: DeviceProtectedPepper,
    parameters: PasswordHashParameters = PasswordHashParameters(),
    entropy: LocalAuthenticationEntropy = IosLocalAuthenticationEntropy,
) : LocalPasswordHasher by ProtectedLocalPasswordHasher(pepper, parameters, entropy, IosPasswordKeyDerivation)

@OptIn(ExperimentalForeignApi::class)
internal object IosPasswordKeyDerivation : LocalPasswordKeyDerivation {
    internal fun deriveIntoSync(password: CharArray, salt: ByteArray, iterations: Int, output: ByteArray) {
        require(output.size == 32) { "Expected 32-byte PBKDF2 output buffer" }
        require(iterations > 0) { "PBKDF2 iteration count must be positive" }
        require(salt.isNotEmpty()) { "PBKDF2 salt must not be empty" }
        val bytes = password.concatToString().encodeToByteArray(throwOnInvalidSequence = true)
        try {
            require(bytes.isNotEmpty()) { "PBKDF2 password must not be empty" }
            bytes.usePinned { pass -> salt.usePinned { saltBytes -> output.usePinned { derived ->
                check(CCKeyDerivationPBKDF(kCCPBKDF2, pass.addressOf(0), bytes.size.toULong(),
                    saltBytes.addressOf(0).reinterpret(), salt.size.toULong(), kCCPRFHmacAlgSHA256,
                    iterations.toUInt(), derived.addressOf(0).reinterpret(), output.size.toULong()) == kCCSuccess) {
                    "Password derivation unavailable"
                }
            } } }
        } finally {
            bytes.fill(0)
        }
    }

    override suspend fun deriveInto(password: CharArray, salt: ByteArray, iterations: Int, output: ByteArray) {
        val copy = password.copyOf()
        try {
            withContext(Dispatchers.Default) {
                deriveIntoSync(copy, salt, iterations, output)
            }
        } finally {
            copy.fill('\u0000')
        }
    }
}
