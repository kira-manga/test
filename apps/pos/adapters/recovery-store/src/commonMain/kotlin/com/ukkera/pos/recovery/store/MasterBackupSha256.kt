package com.ukkera.pos.recovery.store

import com.ukkera.pos.types.CanonicalSha256

/**
 * Streaming FIPS 180-4 SHA-256 for bounded chunk verification in common code, delegating to
 * [CanonicalSha256.Hasher]. Used only to compare decrypted snapshot bytes with the digest
 * recorded at capture; not a MAC or KDF.
 */
internal class MasterBackupSha256 {
    private val hasher = CanonicalSha256.Hasher()

    fun update(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset) {
        hasher.update(bytes, offset, length)
    }

    fun digestHex(): String = hasher.digestHex()

    companion object {
        fun hex(bytes: ByteArray): String = CanonicalSha256.digestHex(bytes)
    }
}
