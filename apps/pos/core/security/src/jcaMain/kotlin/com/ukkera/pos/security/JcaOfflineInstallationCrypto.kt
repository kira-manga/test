package com.ukkera.pos.security

import java.security.SecureRandom
import kotlin.coroutines.cancellation.CancellationException
import org.bouncycastle.math.ec.rfc8032.Ed25519

/**
 * Shared RFC 8032 Ed25519 verification for JVM and Android via BouncyCastle, enforcing full public
 * key validation (`Ed25519.validatePublicKeyFull`, rejecting small-order keys) on both platforms.
 */
internal actual fun offlineInstallationVerifyEd25519(
    publicKey: ByteArray,
    message: ByteArray,
    signature: ByteArray,
): Boolean {
    if (publicKey.size != 32 || signature.size != 64 || message.size !in 1..(64 * 1024)) return false
    return try {
        Ed25519.validatePublicKeyFull(publicKey, 0) &&
            Ed25519.verify(signature, 0, publicKey, 0, message, 0, message.size)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }
}

internal actual fun offlineInstallationRandomChallenge(): ByteArray? {
    val bytes = ByteArray(OfflineInstallationFormat.CHALLENGE_BYTES)
    return try {
        SecureRandom().nextBytes(bytes)
        bytes
    } catch (cancelled: CancellationException) {
        bytes.fill(0)
        throw cancelled
    } catch (_: Exception) {
        bytes.fill(0)
        null
    }
}
