package com.ukkera.pos.security

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.types.DomainId
import java.security.MessageDigest
import java.security.Provider
import java.security.Signature
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.cancellation.CancellationException
import org.bouncycastle.crypto.signers.ECDSASigner
import org.bouncycastle.jcajce.provider.symmetric.PBEPBKDF2
import org.bouncycastle.math.ec.rfc8032.Ed25519

/**
 * Pure in-memory startup pre-warmer for security wire codecs, history anchor structures,
 * JCA/BouncyCastle crypto primitives, and SQLite driver metadata/classes.
 *
 * Strictly side-effect free: never touches disk, never opens AndroidKeyStore or any OS key
 * vault, never acquires process leases or creates custody/keys/files, never mutates ECDSA or
 * Ed25519 verification caches, and never logs or retains secrets. Invoking this asynchronously
 * at process startup shifts cold class-loading, static DDL/schema initialization, and ART JIT
 * compilation (such as [NativeHistoryAnchorRecordV2]) outside the 30-second native watchdog.
 */
public object SelfOwnedColdStartPrewarmer {
    private val started: AtomicBoolean = AtomicBoolean(false)

    private const val HISTORY_WARMUP_ITERATIONS: Int = 16
    private const val PBKDF2_ALGORITHM: String = "PBKDF2WithHmacSHA256"
    private val SYNTHETIC_HEX_64: String = "0".repeat(64)
    private val SYNTHETIC_DIGEST: PayloadDigest = PayloadDigest(SYNTHETIC_HEX_64)

    // Standard public NIST P-256 generator point G (0x04 || Gx || Gy); not a secret.
    private val P256_GENERATOR_UNCOMPRESSED: ByteArray = byteArrayOf(
        0x04,
        0x6b, 0x17, 0xd1.toByte(), 0xf2.toByte(), 0xe1.toByte(), 0x2c, 0x42, 0x47,
        0xf8.toByte(), 0xbc.toByte(), 0xe6.toByte(), 0xe5.toByte(), 0x63, 0xa4.toByte(), 0x40, 0xf2.toByte(),
        0x77, 0x03, 0x7d, 0x81.toByte(), 0x2d, 0xeb.toByte(), 0x33, 0xa0.toByte(),
        0xf4.toByte(), 0xa1.toByte(), 0x39, 0x45, 0xd8.toByte(), 0x98.toByte(), 0xc2.toByte(), 0x96.toByte(),
        0x4f, 0xe3.toByte(), 0x42, 0xe2.toByte(), 0xfe.toByte(), 0x1a, 0x7f, 0x9b.toByte(),
        0x8e.toByte(), 0xe7.toByte(), 0xeb.toByte(), 0x4a, 0x7c, 0x0f, 0x9e.toByte(), 0x16,
        0x2b, 0xce.toByte(), 0x33, 0x57, 0x6b, 0x31, 0x5e, 0xce.toByte(),
        0xcb.toByte(), 0xb6.toByte(), 0x40, 0x68, 0x37, 0xbf.toByte(), 0x51, 0xf5.toByte(),
    )

    /**
     * Executes the pure in-memory warmup at most once per process. Fail-silent per stage so
     * startup can never be disrupted. Returns `true` when this call ran the warmup, or `false`
     * if warmup was already initiated.
     */
    public fun prewarmOnce(): Boolean {
        if (!started.compareAndSet(false, true)) return false
        runBestEffort { warmJcaAndCryptoPrimitives() }
        runBestEffort { warmInstallationDocumentsAndWireV1() }
        runBestEffort { warmHistoryAnchorAndWireV2() }
        runBestEffort { warmSqlMetadataAndDriverClasses() }
        return true
    }

    /** Deterministic single-pass warmup used by unit tests to verify every stage succeeds cleanly. */
    internal fun prewarmInMemoryOrThrow() {
        warmJcaAndCryptoPrimitives()
        warmInstallationDocumentsAndWireV1()
        warmHistoryAnchorAndWireV2()
        warmSqlMetadataAndDriverClasses()
    }

    private fun warmJcaAndCryptoPrimitives() {
        val sample = ByteArray(32) { index -> (index + 1).toByte() }
        val keyBytes = ByteArray(32) { index -> (index + 17).toByte() }
        val iv = ByteArray(12) { index -> (index + 3).toByte() }
        val aad = byteArrayOf(0x55, 0x4b, 0x4b, 0x31)
        val salt = ByteArray(16) { index -> (index + 7).toByte() }
        val password = "prewarm-only".toCharArray()
        try {
            // SHA-256 (direct JCA + thread-local helper + JvmP256Primitives static init)
            val md = MessageDigest.getInstance("SHA-256")
            val directDigest = md.digest(sample)
            directDigest.fill(0)
            sha256(sample)
            val p256Hash = JvmP256Primitives.hash(sample)
            p256Hash.fill(0)

            // HMAC-SHA256
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
            val macOut = mac.doFinal(sample)
            macOut.fill(0)

            // AES/GCM/NoPadding round-trip with throwaway in-memory key (no Keystore access)
            val aesKey = SecretKeySpec(keyBytes, "AES")
            val enc = Cipher.getInstance("AES/GCM/NoPadding")
            enc.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            enc.updateAAD(aad)
            val ciphertext = enc.doFinal(sample)
            val dec = Cipher.getInstance("AES/GCM/NoPadding")
            dec.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            dec.updateAAD(aad)
            val plaintext = dec.doFinal(ciphertext)
            try {
                check(plaintext.contentEquals(sample))
            } finally {
                ciphertext.fill(0)
                plaintext.fill(0)
            }

            // SHA256withECDSA provider/SPI instantiation (no key/Keystore open)
            Signature.getInstance("SHA256withECDSA")

            // Bundled BouncyCastle PBKDF2-HMAC-SHA256 (used on all Android API 24+ devices)
            val bcSpec = PBEKeySpec(password, salt, 1, 256)
            try {
                val bcDerived = BundledPbkdf2Factory().generateSecret(bcSpec).encoded
                bcDerived?.fill(0)
            } finally {
                bcSpec.clearPassword()
            }

            // Platform JCA PBKDF2WithHmacSHA256 (API 26+ and JVM; absorbed on API 24-25)
            runBestEffort {
                val platformSpec = PBEKeySpec(password, salt, 1, 256)
                try {
                    val derived = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
                        .generateSecret(platformSpec).encoded
                    derived?.fill(0)
                } finally {
                    platformSpec.clearPassword()
                }
            }

            // BouncyCastle P-256 ECDSASigner & Ed25519 base-point table (no verification cache writes)
            ECDSASigner()
            Ed25519.precompute()
        } finally {
            sample.fill(0)
            keyBytes.fill(0)
            iv.fill(0)
            aad.fill(0)
            salt.fill(0)
            password.fill('\u0000')
        }
    }

    private fun warmInstallationDocumentsAndWireV1() {
        val coordinates = syntheticCoordinates()
        val target = syntheticTarget()
        val nonce32 = ByteArray(32) { 1 }
        val nonce12 = ByteArray(12) { 2 }
        val ciphertext = ByteArray(32) { 3 }
        val syntheticSig = ByteArray(64) { 4 }
        try {
            val rootBody = SelfOwnedRootBodyV1(
                rootId = syntheticId(20),
                rootKeyId = syntheticId(21),
                organizationId = coordinates.scope.organizationId,
                companyId = coordinates.scope.companyId,
                installerId = syntheticId(22),
                companyName = "Prewarm Company",
                responsiblePersonName = "Prewarm Owner",
                installerLogin = "prewarm",
                rootPublicKey = SelfOwnedOctetsV1(P256_GENERATOR_UNCOMPRESSED),
                protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                bootstrapActionId = syntheticId(23),
            )
            val encodedRoot = SelfOwnedInstallationWireV1.encodeRoot(rootBody)
            try {
                val decodedRoot = SelfOwnedInstallationWireV1.decodeRoot(encodedRoot)
                check(decodedRoot.rootId == rootBody.rootId)

                val signedDoc = SelfOwnedSignedDocumentV1(
                    SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT,
                    encodedRoot,
                    syntheticSig,
                )
                val encodedSigned = SelfOwnedInstallationWireV1.encodeSigned(signedDoc)
                try {
                    val decodedSigned = checkNotNull(SelfOwnedInstallationWireV1.decodeSigned(encodedSigned))
                    check(decodedSigned.role == SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT)
                } finally {
                    encodedSigned.fill(0)
                }

                val signMsg = SelfOwnedInstallationWireV1.signingMessage(
                    SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT,
                    encodedRoot,
                )
                signMsg.fill(0)
            } finally {
                encodedRoot.fill(0)
            }

            val delegationBody = SelfOwnedDelegationBodyV1(
                rootId = syntheticId(20),
                rootDocumentDigest = SYNTHETIC_HEX_64,
                organizationId = coordinates.scope.organizationId,
                companyId = coordinates.scope.companyId,
                issuerId = syntheticId(24),
                issuerKeyId = syntheticId(25),
                issuerPublicKey = SelfOwnedOctetsV1(P256_GENERATOR_UNCOMPRESSED),
                installerId = syntheticId(22),
                installerRevision = 0L,
                delegationRevision = 0L,
                protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
            )
            val encodedDelegation = SelfOwnedInstallationWireV1.encodeDelegation(delegationBody)
            try {
                val decodedDelegation = SelfOwnedInstallationWireV1.decodeDelegation(encodedDelegation)
                check(decodedDelegation.issuerId == delegationBody.issuerId)
            } finally {
                encodedDelegation.fill(0)
            }

            val preparationBody = SelfOwnedPreparationBodyV1(
                rootId = syntheticId(20),
                rootDocumentDigest = SYNTHETIC_HEX_64,
                issuerId = syntheticId(24),
                delegationDigest = SYNTHETIC_HEX_64,
                installerId = syntheticId(22),
                installerRevision = 0L,
                delegationRevision = 0L,
                coordinates = coordinates,
                serial = 1L,
                nonce = SelfOwnedOctetsV1(nonce32),
                target = target,
                branchName = "Prewarm Branch",
                protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
            )
            val encodedPrep = SelfOwnedInstallationWireV1.encodePreparation(preparationBody)
            try {
                val decodedPrep = SelfOwnedInstallationWireV1.decodePreparation(encodedPrep)
                check(decodedPrep.serial == 1L)
            } finally {
                encodedPrep.fill(0)
            }

            val encodedEnvelope = SelfOwnedInstallationWireV1.encodeEnvelope(nonce12, ciphertext, syntheticSig)
            try {
                val decodedEnvelope = SelfOwnedInstallationWireV1.decodeEnvelope(encodedEnvelope)
                decodedEnvelope.clear()
            } finally {
                encodedEnvelope.fill(0)
            }
        } finally {
            nonce32.fill(0)
            nonce12.fill(0)
            ciphertext.fill(0)
            syntheticSig.fill(0)
        }
    }

    private fun warmHistoryAnchorAndWireV2() {
        val coordinates = syntheticCoordinates()
        val allocation = OriginalAllocationCommitmentV2(
            coordinates = coordinates,
            originalNativeBindingDigest = SYNTHETIC_DIGEST,
            p1RootDocumentDigest = SYNTHETIC_DIGEST,
            p1DelegationDigest = SYNTHETIC_DIGEST,
            p1PreparationDigest = SYNTHETIC_DIGEST,
            targetPublicKey = P256_GENERATOR_UNCOMPRESSED,
        )
        val encodedAllocation = LocalBranchInstallationWireV2.encodeAllocation(allocation)
        try {
            val decodedAllocation = checkNotNull(LocalBranchInstallationWireV2.decodeAllocation(encodedAllocation))
            check(decodedAllocation.digest == allocation.digest)
        } finally {
            encodedAllocation.fill(0)
        }

        // Repeatedly exercise NativeHistoryAnchorRecordV2.<init> and SelfOwnedNativeHistoryWireV2
        // encode/decode + lifecycle transition checks so ART JIT compiles the large constructor
        // outside the 30-second native watchdog window.
        repeat(HISTORY_WARMUP_ITERATIONS) { step ->
            val generation = step.toLong() + 1L
            val record = NativeHistoryAnchorRecordV2(
                allocation = allocation,
                generation = generation,
                denialGeneration = 0L,
                definition = null,
                database = null,
                parent = null,
                pending = null,
                roleIntent = null,
                attempt = null,
                retiredAttempts = emptyList(),
                firstChild = null,
                receipt = null,
                issuerAcknowledgement = null,
                installationReservation = null,
                recordFormat = SelfOwnedNativeHistoryWireV2.FORMAT,
            )
            val encoded = SelfOwnedNativeHistoryWireV2.encodeRecord(record)
            try {
                val decoded = SelfOwnedNativeHistoryWireV2.decodeRecord(encoded)
                check(decoded.generation == generation)
                val next = NativeHistoryAnchorRecordV2(
                    allocation = allocation,
                    generation = generation + 1L,
                    denialGeneration = 0L,
                    definition = null,
                    database = null,
                    parent = null,
                    pending = null,
                    roleIntent = null,
                    attempt = null,
                    retiredAttempts = emptyList(),
                    firstChild = null,
                    receipt = null,
                    issuerAcknowledgement = null,
                    installationReservation = null,
                    recordFormat = SelfOwnedNativeHistoryWireV2.FORMAT,
                )
                NativeHistoryLifecycleCapacityV2.requireTransition(decoded, next)
            } finally {
                encoded.fill(0)
            }
        }

        val aad = SelfOwnedNativeHistoryWireV2.envelopeAad(allocation)
        val nonce12 = ByteArray(12) { 5 }
        val ciphertext = ByteArray(32) { 6 }
        val signature = ByteArray(64) { 7 }
        try {
            val envelopeBytes = SelfOwnedNativeHistoryWireV2.encodeEnvelope(nonce12, ciphertext, signature)
            try {
                val decoded = SelfOwnedNativeHistoryWireV2.decodeEnvelope(envelopeBytes)
                decoded.clear()
            } finally {
                envelopeBytes.fill(0)
            }
            val sigMsg = SelfOwnedNativeHistoryWireV2.envelopeSignatureMessage(aad, nonce12, ciphertext)
            sigMsg.fill(0)
        } finally {
            aad.fill(0)
            nonce12.fill(0)
            ciphertext.fill(0)
            signature.fill(0)
        }

        val intent = NativeHistoryOriginalIntentV2(
            purposeTag = 1,
            originalRequestId = syntheticId(30),
            originalRequestDigest = SYNTHETIC_DIGEST,
            originalOperationId = null,
            originalActorId = null,
            dependenciesDigest = SYNTHETIC_DIGEST,
            originalFactsDigest = SYNTHETIC_DIGEST,
            resources = emptyList(),
        )
        val encodedIntent = SelfOwnedNativeHistoryWireV2.encodeIntent(intent)
        try {
            val decodedIntent = SelfOwnedNativeHistoryWireV2.decodeIntent(encodedIntent)
            check(decodedIntent.purposeTag == 1)
        } finally {
            encodedIntent.fill(0)
        }
    }

    private fun warmSqlMetadataAndDriverClasses() {
        // Trigger eager initialization of the static table/column/trigger/key metadata maps
        // outside the 30-second watchdog window without opening any database file.
        check(NativeHistoryPhysicalReadProfileV2.applicationTables.isNotEmpty())
        check(NativeHistoryPhysicalReadProfileV2.columnsForRead(NativeHistoryTableV2.BRANCH).isNotEmpty())
        check(NativeHistoryOwnedSqlV2.persistentGuards.isNotEmpty())
        check(NativeHistoryOwnedSqlV2.captureObjects.isNotEmpty())

        val headKey = NativeHistoryPhysicalRowWireV2.encodeKey(
            NativeHistoryTableV2.HEAD,
            listOf(NativeHistoryPhysicalCellV2.Integer(1L)),
        )
        try {
            NativeHistoryPhysicalRowWireV2.requireKey(NativeHistoryTableV2.HEAD, headKey)
        } finally {
            headKey.fill(0)
        }

        // Pure JVM/ART class loading of SQLite driver interfaces and BundledSQLiteDriver (no file/JNI open).
        val driver = BundledSQLiteDriver()
        check(!driver.hasConnectionPool)
        check(SQLiteDriver::class.java.name.isNotEmpty())
        check(SQLiteConnection::class.java.name.isNotEmpty())
        check(SQLiteStatement::class.java.name.isNotEmpty())
    }

    private fun syntheticId(index: Int): DomainId {
        val tail = index.toString(16).padStart(12, '0')
        return DomainId("00000000-0000-4000-8000-$tail")
    }

    private fun syntheticCoordinates(): SelfOwnedAllocationCoordinatesV1 =
        SelfOwnedAllocationCoordinatesV1(
            allocationId = syntheticId(1),
            scope = BranchScope(syntheticId(2), syntheticId(3), syntheticId(4)),
            installationId = syntheticId(5),
            assignmentId = syntheticId(6),
            deviceId = syntheticId(7),
            storageInstanceId = syntheticId(8),
            storageKeyId = syntheticId(9),
            pepperKeyId = syntheticId(10),
            targetSigningKeyId = syntheticId(11),
            firstActorId = syntheticId(12),
        )

    private fun syntheticTarget(): SelfOwnedTargetDescriptorV1 =
        SelfOwnedTargetDescriptorV1(
            applicationId = "com.ukkera.pos.prewarm",
            applicationUid = 10_000,
            apkSignerSha256 = SYNTHETIC_HEX_64,
            androidIdCommitment = SYNTHETIC_HEX_64,
        )

    private class BundledPbkdf2Factory : SecretKeyFactory(
        PBEPBKDF2.PBKDF2withSHA256(),
        PrewarmPbkdf2ProviderDescriptor,
        PBKDF2_ALGORITHM,
    )

    @Suppress("DEPRECATION")
    private object PrewarmPbkdf2ProviderDescriptor : Provider(
        "UkkeraPrewarmPbkdf2",
        1.0,
        "Private in-memory PBKDF2-HMAC-SHA256 prewarm descriptor",
    )

    private inline fun runBestEffort(block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Best-effort startup pre-warm only; never crash or block process startup.
        }
    }
}
