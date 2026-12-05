package com.ukkera.pos.database

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure in-memory JCA warmup on ephemeral throwaway buffers. Pre-loads SunJCE/AES-GCM, HmacSHA256,
 * SHA-256, SunEC P-256 ECDSA (KeyPairGenerator/KeyFactory/Signature), and SecureRandom, and JITs
 * the 32 KiB physical-journal cell cipher and native anchor signing paths before the first
 * checkout. Zero files, zero DB access, zero retained keys or state.
 */
internal actual fun warmPlatformCheckoutCrypto() {
    val keyBytes = ByteArray(32) { (it + 1).toByte() }
    val iv = ByteArray(12) { (it + 7).toByte() }
    val aad = ByteArray(96) { (it + 3).toByte() }
    val plain = ByteArray(32_768 - 28) { (it and 0xFF).toByte() }
    try {
        val random = SecureRandom()
        val scratch = ByteArray(16)
        random.nextBytes(scratch)
        scratch.fill(0)

        val aesKey = SecretKeySpec(keyBytes, "AES")
        val hmacKey = SecretKeySpec(keyBytes, "HmacSHA256")
        val digest = MessageDigest.getInstance("SHA-256")
        val mac = Mac.getInstance("HmacSHA256")
        val enc = Cipher.getInstance("AES/GCM/NoPadding")
        val dec = Cipher.getInstance("AES/GCM/NoPadding")

        repeat(64) { round ->
            iv[11] = round.toByte()
            val spec = GCMParameterSpec(128, iv)
            enc.init(Cipher.ENCRYPT_MODE, aesKey, spec)
            enc.updateAAD(aad)
            val sealed = enc.doFinal(plain)
            dec.init(Cipher.DECRYPT_MODE, aesKey, spec)
            dec.updateAAD(aad)
            val opened = dec.doFinal(sealed)
            digest.reset()
            digest.update(sealed)
            digest.digest()
            mac.init(hmacKey)
            mac.doFinal(aad)
            sealed.fill(0)
            opened.fill(0)
        }

        // Warm SunEC P-256 ECDSA sign + verify + key parse for native history anchor operations.
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), random)
        val kp = kpg.generateKeyPair()
        val pubEncoded = kp.public.encoded
        val kf = KeyFactory.getInstance("EC")
        val signer = Signature.getInstance("SHA256withECDSA")
        val verifier = Signature.getInstance("SHA256withECDSA")
        try {
            repeat(32) { round ->
                aad[0] = round.toByte()
                val pub = kf.generatePublic(X509EncodedKeySpec(pubEncoded))
                signer.initSign(kp.private, random)
                signer.update(aad)
                val sig = signer.sign()
                verifier.initVerify(pub)
                verifier.update(aad)
                verifier.verify(sig)
                sig.fill(0)
            }
        } finally {
            pubEncoded.fill(0)
        }
        com.ukkera.pos.security.warmJvmP256CheckoutPrimitives()
    } finally {
        keyBytes.fill(0)
        iv.fill(0)
        aad.fill(0)
        plain.fill(0)
    }
}
