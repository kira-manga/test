package com.ukkera.pos.security

import org.bouncycastle.math.ec.rfc8032.Ed25519
import kotlin.coroutines.cancellation.CancellationException

private class ValidatedEd25519Key(val bytes: ByteArray) {
    private val hash = bytes.contentHashCode()
    override fun hashCode(): Int = hash
    override fun equals(other: Any?): Boolean = other is ValidatedEd25519Key && bytes.contentEquals(other.bytes)
}

// Public curve point validation cache only; no signature result, private key, or grant is retained.
private val validatedEd25519Points = java.util.LinkedHashMap<ValidatedEd25519Key, Ed25519.PublicPoint>(16, 0.75f, true)

private fun validatedEd25519Point(publicKey: ByteArray): Ed25519.PublicPoint? {
    val lookup = ValidatedEd25519Key(publicKey)
    synchronized(validatedEd25519Points) { validatedEd25519Points[lookup]?.let { return it } }
    val point = Ed25519.validatePublicKeyFullExport(publicKey, 0) ?: return null
    val key = ValidatedEd25519Key(publicKey.copyOf())
    return synchronized(validatedEd25519Points) {
        validatedEd25519Points[key] ?: point.also {
            validatedEd25519Points[key] = it
            if (validatedEd25519Points.size > 64) validatedEd25519Points.entries.iterator().run { next(); remove() }
        }
    }
}

/** Fixed RFC8032 implementation shared across Android and Desktop JCA; no global JCA provider registration. */
internal actual fun nativeBusinessPublicationVerifyEd25519(publicKey: ByteArray, content: ByteArray, signature: ByteArray): Boolean {
    if (publicKey.size != 32 || signature.size != 64 || content.size !in 1..CompanyBusinessPublicationProfileV1.MAXIMUM_CONTENT_BYTES) return false
    return try {
        val point = validatedEd25519Point(publicKey) ?: return false
        Ed25519.verify(signature, 0, point, content, 0, content.size)
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { false }
}
