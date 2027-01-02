package com.ukkera.pos.security

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.security.auth.Destroyable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared JCA PBKDF2-HMAC-SHA256 primitives for JVM and Android. Always clears `PBEKeySpec`,
 * zeroes exposed encoded byte arrays after copying, and calls `(SecretKey as? Destroyable)?.destroy()`.
 */
internal class JcaPasswordKeyDerivation(
    private val factoryProvider: () -> SecretKeyFactory,
) : LocalPasswordKeyDerivation {
    override suspend fun deriveInto(password: CharArray, salt: ByteArray, iterations: Int, output: ByteArray): Unit =
        withContext(Dispatchers.Default) {
            jcaDerivePbkdf2Sha256Into(factoryProvider(), password, salt, iterations, output)
        }
}

internal fun jcaDerivePbkdf2Sha256Into(
    factory: SecretKeyFactory,
    password: CharArray,
    salt: ByteArray,
    iterations: Int,
    output: ByteArray,
) {
    val specification = PBEKeySpec(password, salt, iterations, 256)
    var material: SecretKey? = null
    var rawEncoded: ByteArray? = null
    try {
        val created = factory.generateSecret(specification)
        material = created
        val derived = created.encoded ?: error("Password derivation unavailable")
        rawEncoded = derived
        check(derived.size == output.size) { "Password derivation unavailable" }
        derived.copyInto(output)
    } finally {
        rawEncoded?.fill(0)
        specification.clearPassword()
        try {
            (material as? Destroyable)?.destroy()
        } catch (_: Exception) {
            /* best effort provider cleanup */
        }
    }
}

/**
 * Derives a 32-byte PBKDF2-HMAC-SHA256 key copy, zeroing the provider's returned encoded buffer
 * and destroying the `SecretKey` in `finally`.
 */
internal fun jcaDerivePbkdf2Sha256Key(
    factory: SecretKeyFactory,
    secret: CharArray,
    salt: ByteArray,
    iterations: Int = SelfOwnedInstallationProfileV1.PASSWORD_ITERATIONS,
): ByteArray {
    val specification = PBEKeySpec(secret, salt, iterations, 256)
    var material: SecretKey? = null
    var rawEncoded: ByteArray? = null
    try {
        val created = factory.generateSecret(specification)
        material = created
        val encoded = created.encoded ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        rawEncoded = encoded
        if (encoded.size != 32) selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        // Copy before finally zeroes rawEncoded and destroys material (BouncyCastle BCPBEKey may alias).
        return encoded.copyOf()
    } finally {
        rawEncoded?.fill(0)
        specification.clearPassword()
        try {
            (material as? Destroyable)?.destroy()
        } catch (_: Exception) {
            /* best effort provider cleanup */
        }
    }
}

/**
 * Derives a 32-byte PBKDF2-HMAC-SHA256 key, passes it to [use], and unconditionally zeroes the
 * derived buffer in `finally`. Shared by desktop company head and provisioner verifiers.
 */
internal inline fun <R> jcaWithDerivedPbkdf2Sha256Key(
    factory: SecretKeyFactory,
    secret: CharArray,
    salt: ByteArray,
    iterations: Int = SelfOwnedInstallationProfileV1.PASSWORD_ITERATIONS,
    use: (ByteArray) -> R,
): R {
    val derived = jcaDerivePbkdf2Sha256Key(factory, secret, salt, iterations)
    return try {
        use(derived)
    } finally {
        derived.fill(0)
    }
}

/**
 * Runs the two independent 600k-iteration PBKDF2-HMAC-SHA256 founding derivations (installer and
 * company head) in parallel across two CPU cores while keeping all native key-custody HMAC tags
 * and single-owner thread assertions strictly on the calling worker thread.
 *
 * Uses `AtomicBoolean`/`AtomicReference`, an interrupt-safe full join loop on exit, and
 * unconditional zeroing of all worker secrets, salts, and derived material in `finally`.
 */
internal fun <R> jcaDeriveFoundingPbkdf2Parallel(
    factoryProvider: () -> SecretKeyFactory,
    threadName: String,
    installerSecret: CharArray,
    installerSalt: ByteArray,
    headSecret: CharArray,
    headSalt: ByteArray,
    onDerived: (installerRaw: ByteArray, headRaw: ByteArray) -> R,
): R {
    val workerHeadSecret = headSecret.copyOf()
    val workerHeadSalt = headSalt.copyOf()
    val workerCancelled = AtomicBoolean(false)
    val headDerivedRef = AtomicReference<ByteArray?>(null)
    val headErrorRef = AtomicReference<Throwable?>(null)
    val headWorker = Thread({
        var derived: ByteArray? = null
        try {
            if (!workerCancelled.get()) {
                derived = jcaDerivePbkdf2Sha256Key(factoryProvider(), workerHeadSecret, workerHeadSalt)
                if (workerCancelled.get() || !headDerivedRef.compareAndSet(null, derived)) {
                    derived.fill(0)
                } else {
                    derived = null
                    if (workerCancelled.get()) {
                        headDerivedRef.getAndSet(null)?.fill(0)
                    }
                }
            }
        } catch (t: Throwable) {
            headErrorRef.compareAndSet(null, t)
        } finally {
            derived?.fill(0)
            workerHeadSecret.fill('\u0000')
            workerHeadSalt.fill(0)
        }
    }, threadName).apply { isDaemon = true }
    var installerDerived: ByteArray? = null
    var workerStarted = false
    try {
        headWorker.start()
        workerStarted = true
        installerDerived = jcaDerivePbkdf2Sha256Key(factoryProvider(), installerSecret, installerSalt)
        var interrupted = false
        while (headWorker.isAlive) {
            try {
                headWorker.join()
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
        headErrorRef.get()?.let { throw it }
        val instRaw = checkNotNull(installerDerived)
        val headRaw = checkNotNull(headDerivedRef.get())
        return onDerived(instRaw, headRaw)
    } finally {
        workerCancelled.set(true)
        headDerivedRef.getAndSet(null)?.fill(0)
        if (!workerStarted) {
            workerHeadSecret.fill('\u0000')
            workerHeadSalt.fill(0)
        } else if (headWorker.isAlive) {
            headWorker.interrupt()
            var interrupted = false
            while (headWorker.isAlive) {
                try {
                    headWorker.join()
                } catch (_: InterruptedException) {
                    interrupted = true
                }
            }
            if (interrupted) Thread.currentThread().interrupt()
            headDerivedRef.getAndSet(null)?.fill(0)
        }
        installerDerived?.fill(0)
    }
}
