package com.ukkera.pos.security

import org.bouncycastle.math.ec.rfc8032.Ed25519
import kotlin.coroutines.cancellation.CancellationException

private class ValidatedAndroidEd25519Key(val bytes: ByteArray) {
    private val hash = bytes.contentHashCode()
    override fun hashCode(): Int = hash
    override fun equals(other: Any?): Boolean = other is ValidatedAndroidEd25519Key && bytes.contentEquals(other.bytes)
}

// Public curve point validation cache only; no signature result, private key, or grant is retained.
private val validatedAndroidEd25519Points = java.util.LinkedHashMap<ValidatedAndroidEd25519Key, Ed25519.PublicPoint>(16, 0.75f, true)

private fun validatedAndroidEd25519Point(publicKey: ByteArray): Ed25519.PublicPoint? {
    val lookup = ValidatedAndroidEd25519Key(publicKey)
    synchronized(validatedAndroidEd25519Points) { validatedAndroidEd25519Points[lookup]?.let { return it } }
    val point = Ed25519.validatePublicKeyFullExport(publicKey, 0) ?: return null
    val key = ValidatedAndroidEd25519Key(publicKey.copyOf())
    return synchronized(validatedAndroidEd25519Points) {
        validatedAndroidEd25519Points[key] ?: point.also {
            validatedAndroidEd25519Points[key] = it
            if (validatedAndroidEd25519Points.size > 64) validatedAndroidEd25519Points.entries.iterator().run { next(); remove() }
        }
    }
}

/** Fixed RFC8032 implementation on supported Android versions; no global provider registration. */
internal actual fun nativeBusinessPublicationVerifyEd25519(publicKey: ByteArray, content: ByteArray, signature: ByteArray): Boolean {
    if (publicKey.size != 32 || signature.size != 64 || content.size !in 1..CompanyBusinessPublicationProfileV1.MAXIMUM_CONTENT_BYTES) return false
    return try {
        val point = validatedAndroidEd25519Point(publicKey) ?: return false
        Ed25519.verify(signature, 0, point, content, 0, content.size)
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { false }
}
