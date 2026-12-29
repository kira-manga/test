package com.ukkera.pos.security

import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Same-device original (cohost) client journal custody of the desktop Master SERVICE. Everything
 * comes from the SAME [DesktopOriginalOs] the Master service observes: an owner-only directory
 * under its fixed application data root, its non-exportable symmetric key custody for the journal
 * data keys and its OS-protected secret store (DPAPI for the service account / data-protection
 * Keychain) for the journal key index and anti-rollback head markers. It is never the UI-process
 * DPAPI/login-Keychain journal store and accepts no caller path, key, provider or clock.
 *
 * The client journal engine addresses keys by name and must enumerate a journal's namespace. The
 * shared desktop custody cannot enumerate, so each journal prefix keeps fixed index slots in the
 * secret store: one data-key slot (written BEFORE the key is created, never replaced) and two
 * head slots by sequence parity (heads are consecutive, so they never collide). An index entry
 * without its key, or any unexpected entry, fails closed; nothing is repaired or recreated.
 */
public class DesktopMasterClientJournalCustody private constructor(
    private val os: DesktopOriginalOs,
    private val registry: JvmSecureIdentityStore,
    private val suffix: String,
    /** Owner-only parent directory for the client journal roots. */
    public val parentDirectory: Path,
    /** Canonical volume UUID holding [parentDirectory]. */
    public val volumeId: String,
    /** SHA-256 of the canonical installed service target, bound into every journal AEAD. */
    public val targetDigest: String,
    private val target: SelfOwnedNativeInstalledTargetBindingV1,
    private val principal: SelfOwnedProcessPrincipal,
) {
    private val verifiedDataSlots = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val headsLock = Any()
    private val headsCache = HashMap<String, MutableMap<String, String>>()

    /** Re-observes the installed service identity and process principal; any change fails closed. */
    public fun requireCurrent() {
        val observed = os.observeInstalledTarget()
        desktopKnown(observed.matches(target) && os.principal() == principal)
    }

    /** Internal native directory source of THIS actual service custody; never a caller path/key provider. */
    internal fun physicalDirectoryFiles(): DesktopFiles { requireCurrent(); return os.files }

    public fun keyNames(prefix: String): List<String> {
        val journal = journalPrefix(prefix)
        desktopKnown(journal == prefix)
        val dataName = readSlot(prefix, DATA_SLOT)
        if (dataName == null) {
            verifiedDataSlots.remove(prefix)
            val legacyHeads = HEAD_SLOTS.mapNotNull { slot -> readSlot(prefix, slot) }
            for (name in legacyHeads) desktopKnown(name.startsWith(prefix) && classify(name).first == prefix)
            return legacyHeads.sorted()
        }
        verifiedDataSlots[prefix] = dataName
        val names = buildList {
            add(dataName)
            synchronized(headsLock) {
                addAll(loadHeadsLocked(prefix, dataName).values)
            }
        }
        for (name in names) desktopKnown(name.startsWith(prefix) && classify(name).first == prefix)
        return names.sorted()
    }

    public fun keyExists(name: String): Boolean {
        val (prefix, slot) = classify(name)
        if (slot == DATA_SLOT) {
            val indexed = readSlot(prefix, DATA_SLOT)
            if (indexed == null) {
                verifiedDataSlots.remove(prefix)
                return false
            }
            desktopKnown(indexed == name)
            desktopKnown(os.custody.symmetricCheck(aesAlias(name))?.also { it.fill(0) } != null)
            verifiedDataSlots[prefix] = name
            return true
        }
        val dataName = cachedOrReadDataSlot(prefix)
        if (dataName == null) {
            val indexed = readSlot(prefix, slot) ?: return false
            desktopKnown(indexed == name)
            return true
        }
        val indexed = synchronized(headsLock) { loadHeadsLocked(prefix, dataName)[slot] } ?: return false
        desktopKnown(indexed == name)
        return true
    }

    /** Index intent first (never replaced), then the non-exportable data key; heads are index-only. */
    public fun createKey(name: String) {
        val (prefix, slot) = classify(name)
        if (slot == DATA_SLOT) {
            desktopKnown(readSlot(prefix, DATA_SLOT) == null)
            val bytes = name.encodeToByteArray(throwOnInvalidSequence = true)
            try {
                val kept = registry.putIfAbsent(namespace(prefix, DATA_SLOT), bytes)
                try { desktopKnown(MessageDigest.isEqual(kept, bytes)) } finally { kept.fill(0) }
            } finally { bytes.fill(0) }
            desktopKnown(os.custody.symmetricCheck(aesAlias(name))?.also { it.fill(0) } == null)
            os.custody.createAes(aesAlias(name))
            desktopKnown(keyExists(name))
            return
        }
        val dataName = cachedOrReadDataSlot(prefix)
        if (dataName == null) {
            desktopKnown(readSlot(prefix, slot) == null)
            val bytes = name.encodeToByteArray(throwOnInvalidSequence = true)
            try {
                val kept = registry.putIfAbsent(namespace(prefix, slot), bytes)
                try { desktopKnown(MessageDigest.isEqual(kept, bytes)) } finally { kept.fill(0) }
            } finally { bytes.fill(0) }
            desktopKnown(keyExists(name))
            return
        }
        synchronized(headsLock) {
            val map = loadHeadsLocked(prefix, dataName)
            desktopKnown(map[slot] == null)
            val next = LinkedHashMap(map)
            next[slot] = name
            try {
                persistHeadsLocked(prefix, dataName, next)
                headsCache[prefix] = next
            } catch (failure: Throwable) {
                headsCache.remove(prefix)
                throw failure
            }
        }
        desktopKnown(keyExists(name))
    }

    /** Only superseded anti-rollback heads are ever removed; a data key is never deleted. */
    public fun deleteKey(name: String) {
        val (prefix, slot) = classify(name)
        desktopKnown(slot != DATA_SLOT)
        val dataName = cachedOrReadDataSlot(prefix)
        if (dataName == null) {
            desktopKnown(readSlot(prefix, slot) == name)
            desktopKnown(registry.delete(namespace(prefix, slot)))
            desktopKnown(readSlot(prefix, slot) == null)
            return
        }
        synchronized(headsLock) {
            val map = loadHeadsLocked(prefix, dataName)
            desktopKnown(map[slot] == name)
            val next = LinkedHashMap(map)
            next.remove(slot)
            try {
                persistHeadsLocked(prefix, dataName, next)
                headsCache[prefix] = next
            } catch (failure: Throwable) {
                headsCache.remove(prefix)
                throw failure
            }
            desktopKnown(next[slot] == null)
        }
    }

    /** Opaque, stable policy observation compared by equality; reveals no key material. */
    public fun inspectKey(name: String): String {
        val (prefix, slot) = classify(name)
        if (slot != DATA_SLOT) {
            val dataName = cachedOrReadDataSlot(prefix)
            val indexed = if (dataName == null) readSlot(prefix, slot)
                else synchronized(headsLock) { loadHeadsLocked(prefix, dataName)[slot] }
            desktopKnown(indexed == name)
            return "head:" + os.keySecurity.name
        }
        val indexed = readSlot(prefix, DATA_SLOT)
        if (indexed != name) verifiedDataSlots.remove(prefix)
        desktopKnown(indexed == name)
        val check = os.custody.symmetricCheck(aesAlias(name)) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
        try {
            verifiedDataSlots[prefix] = name
            return "aes256-gcm:" + os.keySecurity.name + ":" + hex(MessageDigest.getInstance("SHA-256").digest(check))
        } finally { check.fill(0) }
    }

    private fun cachedOrReadDataSlot(prefix: String): String? =
        verifiedDataSlots[prefix] ?: readSlot(prefix, DATA_SLOT)?.also { verifiedDataSlots[prefix] = it }

    private fun headsFilePath(prefix: String): String =
        os.files.child(parentDirectory.toString(), hex(sha256(prefix)) + ".heads.v2")

    private fun headsAad(prefix: String): ByteArray =
        "ukkera.desktop-master.client-journal-heads$suffix.v2|$targetDigest|$prefix".encodeToByteArray()

    /**
     * Loads anti-rollback head slots from the owner-only AEAD-authenticated `.heads.v2` sidecar
     * (migrating legacy DPAPI/Keychain registry head slots once on upgrade). Avoids per-write
     * Windows `RegFlushKey` full-hive flushes on every LOGIN while preserving NTFS owner-only
     * + AES-256-GCM AEAD + FlushFileBuffers + atomic MOVEFILE_WRITE_THROUGH durability.
     */
    private fun loadHeadsLocked(prefix: String, dataName: String): MutableMap<String, String> {
        headsCache[prefix]?.let { return it }
        val filePath = headsFilePath(prefix)
        val stamp = os.files.observe(filePath)
        val loaded = LinkedHashMap<String, String>()
        if (stamp != null) {
            desktopKnown(stamp.kind == DesktopEntryKind.FILE && stamp.owner == os.files.ownerName && stamp.ownerOnly)
            desktopKnown(stamp.size in 32L..MAX_HEADS_FILE_BYTES.toLong())
            val raw = ByteArray(stamp.size.toInt())
            try {
                os.files.openFile(filePath, write = false).use { handle ->
                    desktopKnown(handle.stamp().sameFile(stamp))
                    var offset = 0
                    while (offset < raw.size) {
                        val read = handle.read(raw, offset, raw.size - offset)
                        desktopKnown(read > 0)
                        offset += read
                    }
                }
                desktopKnown(raw.size >= 4 + 12 + 16 &&
                    raw[0] == HEADS_MAGIC[0] && raw[1] == HEADS_MAGIC[1] &&
                    raw[2] == HEADS_MAGIC[2] && raw[3] == HEADS_MAGIC[3])
                val nonce = raw.copyOfRange(4, 16)
                val ciphertext = raw.copyOfRange(16, raw.size)
                val aad = headsAad(prefix)
                try {
                    val plain = os.custody.openAes(aesAlias(dataName), aad, nonce, ciphertext)
                    try {
                        val text = plain.decodeToString(throwOnInvalidSequence = true)
                        for (line in text.lineSequence()) {
                            if (line.isEmpty()) continue
                            val eq = line.indexOf('=')
                            desktopKnown(eq > 0)
                            val slot = line.substring(0, eq)
                            val value = line.substring(eq + 1)
                            desktopKnown(slot in HEAD_SLOTS && value.startsWith(prefix) && classify(value) == (prefix to slot))
                            desktopKnown(loaded.put(slot, value) == null)
                        }
                    } finally { plain.fill(0) }
                } finally { nonce.fill(0); ciphertext.fill(0); aad.fill(0) }
            } finally { raw.fill(0) }
            headsCache[prefix] = loaded
            return loaded
        }
        // Seamless one-time migration from legacy registry head slots (if any exist).
        val migratedSlots = ArrayList<String>()
        for (slot in HEAD_SLOTS) {
            val legacy = readSlot(prefix, slot)
            if (legacy != null) {
                desktopKnown(legacy.startsWith(prefix) && classify(legacy) == (prefix to slot))
                loaded[slot] = legacy
                migratedSlots.add(slot)
            }
        }
        if (migratedSlots.isNotEmpty()) {
            persistHeadsLocked(prefix, dataName, loaded)
            for (slot in migratedSlots) {
                runCatching { registry.delete(namespace(prefix, slot)) }
            }
        }
        headsCache[prefix] = loaded
        return loaded
    }

    private fun persistHeadsLocked(prefix: String, dataName: String, map: Map<String, String>) {
        val text = buildString {
            for (slot in HEAD_SLOTS) {
                val value = map[slot] ?: continue
                append(slot).append('=').append(value).append('\n')
            }
        }
        val plain = text.encodeToByteArray(throwOnInvalidSequence = true)
        val aad = headsAad(prefix)
        val (nonce, ciphertext) = try {
            os.custody.sealAes(aesAlias(dataName), aad, plain)
        } finally { plain.fill(0); aad.fill(0) }
        val payload = ByteArray(4 + nonce.size + ciphertext.size)
        try {
            desktopKnown(nonce.size == 12)
            HEADS_MAGIC.copyInto(payload, 0)
            nonce.copyInto(payload, 4)
            ciphertext.copyInto(payload, 16)
            val finalPath = headsFilePath(prefix)
            val tmpPath = os.files.child(
                parentDirectory.toString(),
                hex(sha256(prefix)) + ".heads.v2.tmp." + java.util.UUID.randomUUID().toString(),
            )
            var renamed = false
            try {
                os.files.createFile(tmpPath).use { handle ->
                    var offset = 0
                    while (offset < payload.size) {
                        val written = handle.write(payload, offset, payload.size - offset)
                        desktopKnown(written > 0)
                        offset += written
                    }
                    handle.sync()
                }
                os.files.rename(tmpPath, finalPath)
                renamed = true
                if (os.files.platform != SelfOwnedNativePlatformV2.WINDOWS) {
                    os.files.openDirectory(parentDirectory.toString()).use { it.sync() }
                }
                val observed = os.files.observe(finalPath)
                desktopKnown(observed != null && observed.kind == DesktopEntryKind.FILE &&
                    observed.owner == os.files.ownerName && observed.ownerOnly && observed.size == payload.size.toLong())
            } finally {
                if (!renamed) runCatching { os.files.remove(tmpPath) }
            }
        } finally { nonce.fill(0); ciphertext.fill(0); payload.fill(0) }
    }

    public fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val (prefix, slot) = classify(name)
        desktopKnown(slot == DATA_SLOT)
        if (verifiedDataSlots[prefix] != name) {
            desktopKnown(readSlot(prefix, slot) == name)
            verifiedDataSlots[prefix] = name
        }
        return os.custody.sealAes(aesAlias(name), aad, plaintext)
    }

    public fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        val (prefix, slot) = classify(name)
        desktopKnown(slot == DATA_SLOT)
        if (verifiedDataSlots[prefix] != name) {
            desktopKnown(readSlot(prefix, slot) == name)
            verifiedDataSlots[prefix] = name
        }
        return os.custody.openAes(aesAlias(name), aad, nonce, ciphertext)
    }

    override fun toString(): String = "DesktopMasterClientJournalCustody([REDACTED])"

    private fun readSlot(prefix: String, slot: String): String? {
        val bytes = registry.read(namespace(prefix, slot)) ?: return null
        try {
            desktopKnown(bytes.size in 1..MAX_NAME)
            return bytes.decodeToString(throwOnInvalidSequence = true)
        } finally { bytes.fill(0) }
    }

    private fun namespace(prefix: String, slot: String): String =
        "ukkera.desktop-master.client-journal-index$suffix.v2/" + hex(sha256(prefix)) + "/" + slot

    private fun aesAlias(name: String): String = "client-journal$suffix.v2/" + hex(sha256(name))

    /** Journal prefix (through the first UUID segment) and slot of a data key or head name. */
    private fun classify(name: String): Pair<String, String> {
        desktopKnown(name.length in 1..MAX_NAME && name.all { it.code in 0x21..0x7e })
        val segments = name.split('/')
        val index = segments.indexOfFirst { UUID.matches(it) }
        desktopKnown(index > 0)
        val prefix = segments.take(index + 1).joinToString("/") + "/"
        val rest = segments.drop(index + 1)
        return when {
            rest.size == 1 && UUID.matches(rest[0]) -> prefix to DATA_SLOT
            rest.size == 3 && UUID.matches(rest[0]) && rest[1].length == 16 && rest[1].all(::lowerHex) &&
                rest[2].length == 64 && rest[2].all(::lowerHex) -> prefix to "head-" + (rest[1].toLong(16) and 1L)
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    private fun journalPrefix(prefix: String): String {
        desktopKnown(prefix.endsWith("/") && prefix.length in 2..MAX_NAME)
        val segments = prefix.removeSuffix("/").split('/')
        desktopKnown(segments.size >= 2 && UUID.matches(segments.last()) && segments.dropLast(1).none { UUID.matches(it) })
        return prefix
    }

    public companion object {
        private const val DATA_SLOT = "data"
        private const val MAX_NAME = 512
        private const val MAX_HEADS_FILE_BYTES = 16_384
        private val HEAD_SLOTS = listOf("head-0", "head-1")
        private val HEADS_MAGIC = byteArrayOf('U'.code.toByte(), 'K'.code.toByte(), 'H'.code.toByte(), '2'.code.toByte())
        private val SLOTS = listOf(DATA_SLOT, "head-0", "head-1")
        private val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private fun lowerHex(c: Char): Boolean = c in '0'..'9' || c in 'a'..'f'
        private fun sha256(value: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
        private fun hex(bytes: ByteArray): String = HexFormat.of().formatHex(bytes)

        /** Live composition of the running Windows/macOS Master service. Unsupported hosts refuse. */
        public fun open(service: SelfOwnedInstalledIdentityTargetV2): DesktopMasterClientJournalCustody =
            of(DesktopNativeOriginalOs.current(service), SelfOwnedNativeProfileV1.LIVE)

        /** Training slot composition of the running Windows/macOS Master service. */
        public fun openTraining(service: SelfOwnedInstalledIdentityTargetV2, slot: LocalTrainingCompositionSlot):
            DesktopMasterClientJournalCustody = of(DesktopNativeOriginalOs.current(service), SelfOwnedNativeProfileV1.training(slot))

        internal fun of(os: DesktopOriginalOs, profile: SelfOwnedNativeProfileV1): DesktopMasterClientJournalCustody {
            val suffix = profile.slot?.let { "." + it.name.lowercase().replace('_', '-') } ?: ""
            val target = os.observeInstalledTarget()
            val principal = os.principal()
            val files = os.files
            val parent = files.child(files.baseDirectory, "ukkera.desktop-master-client-journals$suffix.v2")
            val existing = files.observe(parent)
            if (existing == null) files.createDirectory(parent)
            val observed = files.observe(parent) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            desktopKnown(observed.kind == DesktopEntryKind.DIRECTORY && observed.owner == files.ownerName)
            val volume = files.openDirectory(parent).let { handle -> try { files.volumeUuid(handle) } finally { handle.close() } }
            val encoded = SelfOwnedInstalledIdentityWireV2.encodeTarget(target.target)
            val digest = try { hex(MessageDigest.getInstance("SHA-256").digest(encoded)) } finally { encoded.fill(0) }
            return DesktopMasterClientJournalCustody(os, os.openSdkIdentityStore(profile), suffix, Path.of(parent), volume,
                digest, target, principal)
        }
    }
}
