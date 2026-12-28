package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.nio.ByteBuffer
import java.nio.file.Path
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.withLock

/**
 * OS-isolated Linux user vault (`0700` directory, `0600` files, ACL-free, symlink-free) wrapping
 * stored secrets with AES-256-GCM bound to:
 *  - a random 32-byte per-vault root key created once (`0600`, atomic `RENAME_NOREPLACE`),
 *  - the Linux host machine ID (`/etc/machine-id`),
 *  - the running user's effective UID (`geteuid()`), and
 *  - the vault role (`master` vs `client`) + exact item namespace as AAD.
 *
 * Serializes both in-process threads (per-directory [ReentrantLock]) and cross-process callers
 * (exclusive `flock` on `.vault.lock`), reads exclusively through `O_NOFOLLOW | O_CLOEXEC` FDs,
 * and zeroes temporary key material immediately in `finally`.
 */
internal class LinuxLocalKeyVault private constructor(
    private val directory: Path,
    private val role: String,
    private val uid: Int,
) {
    private val rootKeyPath: Path = directory.resolve(".vault-root.v1")
    private val lockFilePath: Path = directory.resolve(".vault.lock")
    private val jvmLock: ReentrantLock = directoryLocks.computeIfAbsent(directory) { ReentrantLock() }

    /** Serializes multi-step vault operations across threads AND OS processes. */
    fun <T> withVaultLock(block: () -> T): T = jvmLock.withLock {
        LinuxOriginalNative.requireSupported()
        if (LinuxOriginalNative.effectiveUid() != uid) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        LinuxOriginalNative.verifyOwnerOnlyDirectory(directory)
        val lockFd = LinuxOriginalNative.openOrCreateOwnerOnlyLockFile(lockFilePath)
        try {
            LinuxOriginalNative.flockExclusiveBlocking(lockFd.fd)
            block()
        } finally {
            lockFd.close()
        }
    }

    private fun deriveWrappingKeyLocked(): ByteArray {
        val rootSeed = readOrCreateRootSeedLocked()
        return try {
            val machineId = LinuxOriginalNative.readMachineId()
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(rootSeed, "HmacSHA256"))
            mac.update("ukkera.linux-vault-wrap/v1\u0000".encodeToByteArray())
            mac.update(role.encodeToByteArray())
            mac.update(byteArrayOf(0))
            mac.update(uid.toString().encodeToByteArray())
            mac.update(byteArrayOf(0))
            mac.update(machineId.encodeToByteArray())
            mac.doFinal()
        } finally {
            rootSeed.fill(0)
        }
    }

    private fun readOrCreateRootSeedLocked(): ByteArray {
        val existing = LinuxOriginalNative.readOwnerOnlyRegularFileIfPresent(rootKeyPath, 64)
        val bytes = if (existing != null) {
            existing
        } else {
            val candidate = JvmP256Primitives.randomBytes(32)
            try {
                LinuxOriginalNative.createAtomicIfAbsentOwnerOnlyFile(rootKeyPath, candidate)
            } finally {
                candidate.fill(0)
            }
            LinuxOriginalNative.readOwnerOnlyRegularFileIfPresent(rootKeyPath, 64)
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        if (bytes.size != 32) {
            bytes.fill(0)
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        return bytes
    }

    private fun entryPath(namespace: String): Path {
        require(namespace.isNotEmpty() && namespace.length <= 1024 && namespace.none { it.isISOControl() }) {
            "Invalid Linux vault namespace"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(namespace.encodeToByteArray())
        val hex = HexFormat.of().formatHex(digest)
        return directory.resolve("$hex.v1")
    }

    private fun aadFor(namespace: String): ByteArray =
        "ukkera.linux-vault-entry/v1\u0000$role\u0000$uid\u0000$namespace".encodeToByteArray()

    private fun sealLocked(namespace: String, plaintext: ByteArray): ByteArray {
        val wrappingKey = deriveWrappingKeyLocked()
        val nonce = JvmP256Primitives.randomBytes(12)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrappingKey, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aadFor(namespace))
            val sealed = cipher.doFinal(plaintext)
            try {
                byteArrayOf(VERSION) + nonce + sealed
            } finally {
                sealed.fill(0)
            }
        } finally {
            wrappingKey.fill(0)
            nonce.fill(0)
        }
    }

    private fun openLocked(namespace: String, blob: ByteArray): ByteArray {
        if (blob.size < 1 + 12 + 16 || blob[0] != VERSION) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        val wrappingKey = deriveWrappingKeyLocked()
        val nonce = blob.copyOfRange(1, 13)
        val ciphertext = blob.copyOfRange(13, blob.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(wrappingKey, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aadFor(namespace))
            try {
                cipher.doFinal(ciphertext)
            } catch (_: java.security.GeneralSecurityException) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            }
        } finally {
            wrappingKey.fill(0)
            nonce.fill(0)
            ciphertext.fill(0)
        }
    }

    fun read(namespace: String): ByteArray? = withVaultLock { readLocked(namespace) }

    internal fun readLocked(namespace: String): ByteArray? {
        val path = entryPath(namespace)
        val blob = LinuxOriginalNative.readOwnerOnlyRegularFileIfPresent(path, MAX_VAULT_ENTRY_BYTES) ?: return null
        return try {
            openLocked(namespace, blob)
        } finally {
            blob.fill(0)
        }
    }

    fun putIfAbsent(namespace: String, value: ByteArray): Pair<Boolean, ByteArray> =
        withVaultLock { putIfAbsentLocked(namespace, value) }

    internal fun putIfAbsentLocked(namespace: String, value: ByteArray): Pair<Boolean, ByteArray> {
        require(value.size <= MAX_VAULT_ENTRY_BYTES - 29) { "Linux vault entry exceeds size limit" }
        val path = entryPath(namespace)
        val sealed = sealLocked(namespace, value)
        val created = try {
            LinuxOriginalNative.createAtomicIfAbsentOwnerOnlyFile(path, sealed)
        } finally {
            sealed.fill(0)
        }
        val winner = readLocked(namespace) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        if (created && !MessageDigest.isEqual(value, winner)) {
            winner.fill(0)
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        return created to winner
    }

    fun delete(namespace: String): Boolean = withVaultLock { deleteLocked(namespace) }

    internal fun deleteLocked(namespace: String): Boolean {
        val path = entryPath(namespace)
        if (LinuxOriginalNative.observe(path) == null) return false
        LinuxOriginalNative.verifyOwnerOnlyRegularFile(path)
        LinuxOriginalNative.unlink(path)
        LinuxOriginalNative.syncDirectoryPath(directory)
        return true
    }

    fun listIndex(indexNamespace: String): Set<String> = withVaultLock { listIndexLocked(indexNamespace) }

    internal fun listIndexLocked(indexNamespace: String): Set<String> {
        val raw = readLocked(indexNamespace) ?: return emptySet()
        return try {
            raw.decodeToString(throwOnInvalidSequence = true)
                .lineSequence()
                .filter { it.isNotEmpty() }
                .toSet()
        } finally {
            raw.fill(0)
        }
    }

    internal fun writeIndexLocked(indexNamespace: String, names: Set<String>) {
        val path = entryPath(indexNamespace)
        val plain = names.sorted().joinToString("\n").encodeToByteArray()
        val sealed = try {
            sealLocked(indexNamespace, plain)
        } finally {
            plain.fill(0)
        }
        try {
            LinuxOriginalNative.writeAtomicOwnerOnlyFile(path, sealed)
        } finally {
            sealed.fill(0)
        }
    }

    override fun toString(): String = "LinuxLocalKeyVault([REDACTED])"

    companion object {
        private const val VERSION: Byte = 1
        private const val MAX_VAULT_ENTRY_BYTES: Int = 512 * 1024
        private val directoryLocks: ConcurrentHashMap<Path, ReentrantLock> = ConcurrentHashMap()

        fun open(directory: Path, role: String): LinuxLocalKeyVault {
            LinuxOriginalNative.requireSupported()
            val uid = LinuxOriginalNative.effectiveUid()
            LinuxOriginalNative.ensureOwnerOnlyDirectoryTree(directory)
            return LinuxLocalKeyVault(directory.toAbsolutePath().normalize(), role, uid)
        }
    }
}

/** Single-record encoding for a P-256 keypair `(pkcs8, 65-byte uncompressed point)` to eliminate two-file split-brain. */
private object LinuxP256RecordCodec {
    private const val MAGIC: Byte = 0x50 // 'P'
    private const val POINT_BYTES: Int = 65

    fun encode(pkcs8: ByteArray, publicPoint: ByteArray): ByteArray {
        require(pkcs8.size in 1..4096 && publicPoint.size == POINT_BYTES && publicPoint[0].toInt() == 4)
        val out = ByteBuffer.allocate(1 + 4 + pkcs8.size + POINT_BYTES)
        out.put(MAGIC)
        out.putInt(pkcs8.size)
        out.put(pkcs8)
        out.put(publicPoint)
        return out.array()
    }

    fun decode(bytes: ByteArray): Pair<ByteArray, ByteArray> {
        if (bytes.size < 1 + 4 + 1 + POINT_BYTES || bytes[0] != MAGIC) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        val buf = ByteBuffer.wrap(bytes)
        buf.get() // magic
        val pkcs8Len = buf.int
        if (pkcs8Len !in 1..4096 || bytes.size != 1 + 4 + pkcs8Len + POINT_BYTES) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        val pkcs8 = ByteArray(pkcs8Len)
        val point = ByteArray(POINT_BYTES)
        buf.get(pkcs8)
        buf.get(point)
        if (point[0].toInt() != 4) {
            pkcs8.fill(0)
            point.fill(0)
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        return pkcs8 to point
    }
}

/** OS-isolated Linux SDK & index secret store implementing [JvmSecureIdentityStore]. */
public class LinuxSecureIdentityStore private constructor(
    private val vault: LinuxLocalKeyVault,
    private val prefix: String,
) : JvmSecureIdentityStore {
    override fun read(namespace: String): ByteArray? = vault.read("$prefix/$namespace")

    override fun putIfAbsent(namespace: String, value: ByteArray): ByteArray =
        vault.putIfAbsent("$prefix/$namespace", value).second

    override fun delete(namespace: String): Boolean = vault.delete("$prefix/$namespace")

    override fun toString(): String = "LinuxSecureIdentityStore([REDACTED])"

    public companion object {
        public fun openClient(): LinuxSecureIdentityStore = LinuxSecureIdentityStore(
            LinuxLocalKeyVault.open(LinuxDesktopFiles.clientVaultDirectory(), "client"),
            "sdk.identity.v1",
        )

        public fun openMaster(): LinuxSecureIdentityStore = LinuxSecureIdentityStore(
            LinuxLocalKeyVault.open(LinuxDesktopFiles.masterVaultDirectory(), "master"),
            "sdk.identity.v1",
        )

        internal fun openMasterCustodyStore(): LinuxSecureIdentityStore = LinuxSecureIdentityStore(
            LinuxLocalKeyVault.open(LinuxDesktopFiles.masterVaultDirectory(), "master"),
            "master.custody.v1",
        )
    }
}

/** Linux Master key custody: symmetric keys via [DesktopSecretStoreCustody] + atomic single-record P-256 signing keys. */
internal class LinuxDesktopKeyCustody(
    private val store: JvmSecureIdentityStore,
) : DesktopSecretStoreCustody(store) {
    private fun p256Namespace(alias: String): String {
        desktopKnown(alias.length in 1..200 && alias.all { it.code in 0x21..0x7e })
        return "ukkera.desktop-master.p256-pair.v2/$alias"
    }

    override fun p256Point(alias: String): ByteArray? {
        val record = store.read(p256Namespace(alias)) ?: return null
        return try {
            val (pkcs8, point) = LinuxP256RecordCodec.decode(record)
            pkcs8.fill(0)
            point
        } finally {
            record.fill(0)
        }
    }

    override fun createP256(alias: String): ByteArray {
        val ns = p256Namespace(alias)
        if (store.read(ns)?.also { it.fill(0) } != null) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        }
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pair = kpg.generateKeyPair()
        val pkcs8 = pair.private.encoded
        val point = JvmP256Primitives.point(pair.public as ECPublicKey)
        val encoded = LinuxP256RecordCodec.encode(pkcs8, point)
        try {
            val stored = store.putIfAbsent(ns, encoded)
            try {
                if (!JvmP256Primitives.same(encoded, stored)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
                }
            } finally {
                stored.fill(0)
            }
            return point.copyOf()
        } finally {
            encoded.fill(0)
            pkcs8.fill(0)
            point.fill(0)
        }
    }

    override fun signP256(alias: String, message: ByteArray): ByteArray {
        val (point, signature) = signP256WithPoint(alias, message)
        point.fill(0)
        return signature
    }

    override fun signP256WithPoint(alias: String, message: ByteArray): Pair<ByteArray, ByteArray> {
        val record = store.read(p256Namespace(alias))
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        var pkcs8: ByteArray? = null
        var point: ByteArray? = null
        return try {
            val decoded = LinuxP256RecordCodec.decode(record)
            pkcs8 = decoded.first
            point = decoded.second
            val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
            val signature = JvmP256Primitives.sign(key, message)
            if (!JvmP256Primitives.verify(point, message, signature)) {
                signature.fill(0)
                selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            }
            val resultPoint = point.copyOf()
            resultPoint to signature
        } catch (failure: SelfOwnedFailureV1) {
            throw failure
        } catch (_: Exception) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        } finally {
            record.fill(0)
            pkcs8?.fill(0)
            point?.fill(0)
        }
    }

    override fun toString(): String = "LinuxDesktopKeyCustody([REDACTED])"
}

/** Linux Client target P-256 key stored atomically as a single wrapped record inside the user's client vault. */
internal class LinuxClientTargetKey private constructor(
    private val vault: LinuxLocalKeyVault,
    private val pairNamespace: String,
    private val point: ByteArray,
) : DesktopClientTargetKey {
    override val security: SelfOwnedNativeSecurityV1 get() = SelfOwnedNativeSecurityV1.SOFTWARE
    private var closed = false

    @Synchronized
    override fun publicPoint(): ByteArray {
        check(!closed) { "Client target key is closed" }
        return point.copyOf()
    }

    @Synchronized
    override fun sign(message: ByteArray): ByteArray {
        if (closed) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        val record = vault.read(pairNamespace)
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        var pkcs8: ByteArray? = null
        var storedPoint: ByteArray? = null
        return try {
            val decoded = LinuxP256RecordCodec.decode(record)
            pkcs8 = decoded.first
            storedPoint = decoded.second
            if (!MessageDigest.isEqual(storedPoint, point)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            }
            val privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
            val signature = JvmP256Primitives.sign(privateKey, message)
            if (!JvmP256Primitives.verify(point, message, signature)) {
                signature.fill(0)
                selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            }
            signature
        } catch (failure: SelfOwnedFailureV1) {
            throw failure
        } catch (_: Exception) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        } finally {
            record.fill(0)
            pkcs8?.fill(0)
            storedPoint?.fill(0)
        }
    }

    @Synchronized
    override fun close() {
        closed = true
        point.fill(0)
    }

    override fun toString(): String = "LinuxClientTargetKey([REDACTED])"

    companion object {
        private fun pairNs(slot: LocalTrainingCompositionSlot?, preparationId: DomainId, keyId: DomainId, identityDigest: String): String =
            "client-target.p256-pair.v2:${slot?.name?.lowercase() ?: "live"}:${preparationId.value}:${keyId.value}:$identityDigest"

        fun exists(slot: LocalTrainingCompositionSlot?, preparationId: DomainId, keyId: DomainId, identityDigest: String): Boolean {
            val vault = LinuxLocalKeyVault.open(LinuxDesktopFiles.clientVaultDirectory(), "client")
            return vault.read(pairNs(slot, preparationId, keyId, identityDigest))?.also { it.fill(0) } != null
        }

        fun create(slot: LocalTrainingCompositionSlot?, preparationId: DomainId, keyId: DomainId, identityDigest: String): LinuxClientTargetKey {
            val vault = LinuxLocalKeyVault.open(LinuxDesktopFiles.clientVaultDirectory(), "client")
            val ns = pairNs(slot, preparationId, keyId, identityDigest)
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            val pair = kpg.generateKeyPair()
            val pkcs8 = pair.private.encoded
            val point = JvmP256Primitives.point(pair.public as ECPublicKey)
            val encoded = LinuxP256RecordCodec.encode(pkcs8, point)
            try {
                val (created, stored) = vault.putIfAbsent(ns, encoded)
                stored.fill(0)
                check(created) { "Client target key already exists" }
                return LinuxClientTargetKey(vault, ns, point.copyOf())
            } finally {
                encoded.fill(0)
                pkcs8.fill(0)
                point.fill(0)
            }
        }

        fun openExisting(
            slot: LocalTrainingCompositionSlot?,
            preparationId: DomainId,
            keyId: DomainId,
            identityDigest: String,
            originalPoint: ByteArray,
        ): LinuxClientTargetKey {
            val vault = LinuxLocalKeyVault.open(LinuxDesktopFiles.clientVaultDirectory(), "client")
            val ns = pairNs(slot, preparationId, keyId, identityDigest)
            val record = vault.read(ns) ?: error("Retained client target key is missing")
            return try {
                val (pkcs8, point) = LinuxP256RecordCodec.decode(record)
                pkcs8.fill(0)
                if (!MessageDigest.isEqual(point, originalPoint)) {
                    point.fill(0)
                    error("Not the retained original key")
                }
                LinuxClientTargetKey(vault, ns, point)
            } finally {
                record.fill(0)
            }
        }
    }
}

/**
 * Linux Client journal key store: exact peer of [MacClientJournalKeyStore], storing 32-byte
 * AES-256-GCM journal keys and anti-rollback head names inside the user's `0700`/`0600` client vault,
 * serialized across threads and processes under the vault `flock`.
 */
public class LinuxClientJournalKeyStore private constructor(
    private val vault: LinuxLocalKeyVault,
) {
    private fun validateKeyName(name: String) {
        require(name.isNotEmpty() && name.length <= 512 && name.none { it.isISOControl() }) {
            "Invalid Linux journal key name"
        }
    }

    public fun keyNames(prefix: String): List<String> = vault.withVaultLock {
        vault.listIndexLocked(INDEX_NS)
            .filter { it.startsWith(prefix) && vault.readLocked(entryNs(it))?.also { b -> b.fill(0) } != null }
            .sorted()
    }

    public fun keyExists(name: String): Boolean {
        validateKeyName(name)
        return vault.read(entryNs(name))?.also { it.fill(0) } != null
    }

    public fun createKey(name: String) {
        validateKeyName(name)
        val material = JvmP256Primitives.randomBytes(32)
        try {
            vault.withVaultLock {
                val (created, winner) = vault.putIfAbsentLocked(entryNs(name), material)
                winner.fill(0)
                check(created) { "Journal key already exists" }
                val updated = vault.listIndexLocked(INDEX_NS) + name
                vault.writeIndexLocked(INDEX_NS, updated)
            }
        } finally {
            material.fill(0)
        }
    }

    public fun deleteKey(name: String) {
        validateKeyName(name)
        vault.withVaultLock {
            check(vault.deleteLocked(entryNs(name))) { "Journal key is absent" }
            val updated = vault.listIndexLocked(INDEX_NS) - name
            vault.writeIndexLocked(INDEX_NS, updated)
        }
    }

    public fun inspectKey(name: String): String {
        validateKeyName(name)
        val material = checkNotNull(vault.read(entryNs(name))) { "Journal key is absent" }
        try {
            check(material.size == 32) { "Journal key profile differs" }
        } finally {
            material.fill(0)
        }
        return POLICY
    }

    public fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        validateKeyName(name)
        val nonce = JvmP256Primitives.randomBytes(12)
        return nonce to cipher(name, Cipher.ENCRYPT_MODE, nonce, aad, plaintext)
    }

    public fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        validateKeyName(name)
        return cipher(name, Cipher.DECRYPT_MODE, nonce, aad, ciphertext)
    }

    private fun cipher(name: String, mode: Int, nonce: ByteArray, aad: ByteArray, input: ByteArray): ByteArray {
        val material = checkNotNull(vault.read(entryNs(name))) { "Journal key is absent" }
        try {
            check(material.size == 32)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode, SecretKeySpec(material, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(input)
        } finally {
            material.fill(0)
        }
    }

    private fun entryNs(name: String): String = "client-journal.key.v1/$name"

    override fun toString(): String = "LinuxClientJournalKeyStore([REDACTED])"

    public companion object {
        public const val POLICY: String = "LINUX_USER_VAULT_AES256GCM_V1"
        private const val INDEX_NS: String = "client-journal.index.v1"

        public fun open(): LinuxClientJournalKeyStore = LinuxClientJournalKeyStore(
            LinuxLocalKeyVault.open(LinuxDesktopFiles.clientVaultDirectory(), "client"),
        )
    }
}
