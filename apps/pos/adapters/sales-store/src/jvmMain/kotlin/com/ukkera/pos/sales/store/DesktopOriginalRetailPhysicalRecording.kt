package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.SelfOwnedMasterHostOwner
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.MacPhysicalDirectoryHandle
import java.nio.channels.FileChannel
import java.nio.file.DirectoryStream
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Genuine original desktop (Windows/macOS) Master SERVICE cohost backing for retail payment,
 * existing accepted RETAIL refund obligations and FOOD CASH collection, over the shared original
 * acquisition used by Android. The actual Master owns the SAME gate installed before activation.
 *
 * Every native input comes from the Master service's own [DesktopMasterClientJournalCustody]:
 * the fixed owner-only directory below its application data root (no caller path, no UI-process
 * store) and ONE non-exportable AES-256-GCM physical key in its OS custody, addressed through its
 * never-replaced secret-store index. The key is created only by explicit original enrollment,
 * after the installation directory was proved absent; reopen requires that exact key (its
 * key-check identity is bound into every native file identity). No key replacement, repair,
 * adoption, free-space sample or ordinary retry exists; incomplete enrollment stays held.
 *
 * macOS uses the JVM POSIX full-write/force profile (`unix:` attributes, 0700/0600). Windows uses
 * the NTFS full-write/flush profile inside the service-private directory (protected service DACL,
 * handle-observed file IDs and owner SID, mandatory exclusive locks). Neither falls back to the other.
 */
public object DesktopOriginalRetailPhysicalRecording {
    /** Bound once before master activation. This backend is not an authorizing core SPI. */
    public fun createBackend(
        owner: LocalPhysicalJournalExecutionOwner,
        retailImportSettlementWitnessOptIn: Boolean = false,
        authoritativeArchiveReopenOptIn: Boolean = false,
    ): LocalOriginalPhysicalJournalBackend =
        LocalOriginalPhysicalJournalBackend.awaitingOriginal(
            owner, Dispatchers.IO, Dispatchers.IO,
            retailImportSettlementWitnessOptIn, authoritativeArchiveReopenOptIn)

    public suspend fun acquire(host: SelfOwnedMasterHostOwner, original: AndroidOriginalLocalClient,
        backend: LocalOriginalPhysicalJournalBackend, custody: DesktopMasterClientJournalCustody,
        action: AndroidOriginalRetailPhysicalAction): Boolean {
        currentCoroutineContext().ensureActive()
        if (!original.belongsTo(host) || original.physicalEndpoint(backend.registeredOwner) == null) return false
        val mode = original.compositionMode
        val enroll = action == AndroidOriginalRetailPhysicalAction.ENROLL_ORIGINAL
        val profile = (if (mode == LocalSetupCompositionMode.TRAINING) DESKTOP_TRAINING_PROFILE else DESKTOP_LIVE_PROFILE)
            .forHost(windowsPhysicalProfile(custody.parentDirectory))
        val keyId = LocalOriginalRetailPhysicalAcquisition.originalPhysicalCatalogueId(original, "key", profile.catalogueIdDomain)
        val keyName = profile.keyNamespace + LocalOriginalRetailPhysicalAcquisition.originalPhysicalCatalogueId(original,
            "key-index", profile.catalogueIdDomain).value + "/" + keyId.value
        val stillOwned = { original.belongsTo(host) && original.physicalEndpoint(backend.registeredOwner) != null }
        val storageRoot = custody.parentDirectory.resolve(profile.containerName)
        val cipher = { DesktopMasterPhysicalSpoolCipher(custody, keyName) }
        val discoveryPinBaseName = if (backend.retailImportSettlementWitnessOptIn) {
            val pinIndexId = LocalOriginalRetailPhysicalAcquisition.originalPhysicalCatalogueId(
                original, "discovery-index-pin-namespace", profile.catalogueIdDomain)
            val pinKeyId = LocalOriginalRetailPhysicalAcquisition.originalPhysicalCatalogueId(
                original, "discovery-index-pin-key", profile.catalogueIdDomain)
            profile.discoveryPinNamespace + pinIndexId.value + "/" + pinKeyId.value
        } else null
        val maxGenerations = if (backend.authoritativeArchiveReopenOptIn) {
            LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS
        } else {
            LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS
        }
        return LocalOriginalRetailPhysicalAcquisition.acquire(original, backend, enroll, profile.recording, keyId, stillOwned,
            namespace = { owners, _ ->
                DesktopMasterPhysicalNamespace(custody, original, owners, enroll, keyName, storageRoot, stillOwned)
            },
            openCatalogue = { owner ->
                if (enroll) JvmPreallocatedPhysicalJournal.createCatalogue(storageRoot, owner, cipher, maxGenerations)
                else JvmPreallocatedPhysicalJournal.openCatalogue(storageRoot, owner, cipher, maxGenerations)
            },
            openShadowDiscoveryIndex = if (discoveryPinBaseName != null) {
                { master, client ->
                    DesktopPhysicalDiscoveryIndex.acquire(
                        custody = custody,
                        original = original,
                        dataKeyName = keyName,
                        pinBaseName = discoveryPinBaseName,
                        containerName = profile.discoveryContainerName,
                        master = master,
                        client = client,
                        enroll = enroll,
                    )
                }
            } else null,
            preflightDiscoveryIndex = if (!enroll && discoveryPinBaseName != null && backend.authoritativeArchiveReopenOptIn) {
                { masterBinding, clientBinding ->
                    DesktopPhysicalDiscoveryIndex.preflightOpenForAuthoritativeReopen(
                        custody = custody,
                        original = original,
                        dataKeyName = keyName,
                        pinBaseName = discoveryPinBaseName,
                        containerName = profile.discoveryContainerName,
                        masterBinding = masterBinding,
                        clientBinding = clientBinding,
                    )
                }
            } else null,
            openCatalogueWithSealed = if (!enroll && discoveryPinBaseName != null && backend.authoritativeArchiveReopenOptIn) {
                { owner, sealedClosed, pinnedTip ->
                    JvmPreallocatedPhysicalJournal.openCatalogueWithSealedGenerations(
                        storageRoot, owner, cipher, sealedClosed, maxGenerations, pinnedTip)
                }
            } else null)
    }
}

private class DesktopPhysicalProfile(val recording: OriginalPhysicalRecordingProfile, val containerName: String,
    val keyNamespace: String, val discoveryContainerName: String, val discoveryPinNamespace: String) {
    val catalogueIdDomain: String get() = recording.catalogueIdDomain
    /** Windows hosts use the NTFS profile; the catalogue domain is unchanged (same IDs, different native files). */
    fun forHost(windows: Boolean): DesktopPhysicalProfile = if (!windows) this else DesktopPhysicalProfile(
        OriginalPhysicalRecordingProfile(recording.catalogueIdDomain, LocalPhysicalSpoolStorageProfileV1.JVM_WINDOWS_NTFS_FULL_WRITE_FLUSH_V1),
        containerName, keyNamespace, discoveryContainerName, discoveryPinNamespace)
}

private val DESKTOP_LIVE_PROFILE = DesktopPhysicalProfile(OriginalPhysicalRecordingProfile(
    "ukkera.desktop.original-retail-physical-catalogue/v1", LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1),
    "ukkera-desktop-master-physical-journals-v1", "ukkera.desktop-master.physical-journal-key.v1/",
    "ukkera-desktop-master-physical-discovery-index-v1", "ukkera.desktop-master.physical-discovery-pin.v1/")
private val DESKTOP_TRAINING_PROFILE = DesktopPhysicalProfile(OriginalPhysicalRecordingProfile(
    "ukkera.desktop.original-retail-physical-catalogue.training/v1", LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1),
    "ukkera-desktop-master-physical-journals-training-v1", "ukkera.desktop-master.physical-journal-key.training.v1/",
    "ukkera-desktop-master-physical-discovery-index-training-v1", "ukkera.desktop-master.physical-discovery-pin.training.v1/")

/**
 * The service custody's existing non-exportable AES-256-GCM key: random 12-byte IV, 128-bit tag,
 * the physical engine's own domain-separated AAD. Only ciphertexts/tags cross this seam. Its
 * identity binds the stable key-check observation, so a different key can never reopen a file.
 */
internal class DesktopMasterPhysicalSpoolCipher(
    private val custody: DesktopMasterClientJournalCustody,
    private val keyName: String,
) : PhysicalSpoolCipher {
    override val identity: String

    init {
        check(!Thread.currentThread().isInterrupted)
        custody.requireCurrent()
        identity = "desktop-master-service-aes256-gcm/v1:" + custody.inspectKey(keyName)
        physicalSpoolTextBound(identity, 512)
    }

    override fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray {
        check(!Thread.currentThread().isInterrupted)
        val (nonce, sealed) = custody.encrypt(keyName, aad, plaintext)
        try {
            check(nonce.size == PHYSICAL_SPOOL_NONCE_BYTES && sealed.size == plaintext.size + PHYSICAL_SPOOL_TAG_BYTES)
            return physicalSpoolEnvelope(nonce, sealed)
        } finally {
            nonce.fill(0)
            sealed.fill(0)
        }
    }

    override fun open(envelope: ByteArray, aad: ByteArray): ByteArray = physicalSpoolNonce(envelope).withSpoolBytes { nonce ->
        check(!Thread.currentThread().isInterrupted && envelope.size >= PHYSICAL_SPOOL_ENVELOPE_BYTES)
        envelope.copyOfRange(PHYSICAL_SPOOL_ENVELOPE_BYTES - PHYSICAL_SPOOL_TAG_BYTES, envelope.size).withSpoolBytes { sealed ->
            val plain = custody.decrypt(keyName, nonce, sealed, aad)
            var transferred = false
            try {
                check(plain.size + PHYSICAL_SPOOL_ENVELOPE_BYTES == envelope.size)
                transferred = true
                plain
            } finally { if (!transferred) plain.fill(0) }
        }
    }

    override fun toString(): String = "DesktopMasterPhysicalSpoolCipher([REDACTED])"
}

/**
 * Bounded owner-only provisioning (explicit enrollment) or complete existing-only hold of the
 * fixed catalogue tree below the Master service custody directory. Every directory is a real,
 * link-free, non-symlinked, owner-only (0700) directory of the custody owner; enrollment creates
 * each one exclusively and forces it and its parent. Each identity is re-observed on every check.
 * Nothing is unlinked, repaired or adopted, and no directory handle outlives this preparation.
 */
private class DesktopMasterPhysicalNamespace(
    private val custody: DesktopMasterClientJournalCustody,
    private val original: AndroidOriginalLocalClient,
    private val owners: List<LocalPhysicalCatalogueBinding>,
    private val enroll: Boolean,
    private val keyName: String,
    private val container: Path,
    private val stillOwned: () -> Boolean,
) : OriginalPhysicalNativeNamespace {
    private val parent: Path = custody.parentDirectory
    private val stamps = linkedMapOf<Path, DirectoryStamp>()
    private var owner: String? = null
    private var closing = false
    private var closeResult: LocalPhysicalSpoolClose? = null

    override fun prepare() {
        requireCurrent()
        check(owners.size == 2 && owners.map { it.catalogueId }.distinct().size == 2 &&
            owners.all { it.scope == original.peer.scope && it.deviceId == original.peer.deviceId &&
                it.installationId == original.material.coordinates.installationId && it.keyId == owners.first().keyId })
        check(parent.isAbsolute && parent.normalize() == parent && parent.fileSystem === FileSystems.getDefault() &&
            container.parent == parent)
        hold(parent, parentDirectory = true)
        val root = container.resolve("physical-journal-v1")
        val installation = root.resolve(original.material.coordinates.installationId.value)
        if (enroll) {
            if (absent(container)) create(container, parent) else hold(container)
            if (absent(root)) create(root, container) else hold(root)
            check(absent(installation))
            create(installation, root)
        } else {
            hold(container)
            hold(root)
            hold(installation)
        }
        for (owner in owners) {
            val catalogue = installation.resolve(owner.catalogueId.value)
            val role = catalogue.resolve(owner.role.name.lowercase())
            if (enroll) { create(catalogue, installation); create(role, catalogue) }
            else { hold(catalogue); hold(role) }
            val leaves = listOf("anchor", "catalogue") + (0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES).map(::desktopSlotName)
            if (enroll) {
                createLeaves(role, leaves)
            } else {
                holdExistingLeaves(role, leaves)
            }
            requireEntries(catalogue, setOf(owner.role.name.lowercase()))
            requireEntries(role, leaves.toSet())
            if (enroll) requireEmptyLeaves(role, leaves)
        }
        requireEntries(installation, owners.map { it.catalogueId.value }.toSet())
        // The physical key is never replaced. Enrollment creates it only after the installation
        // directory was proved absent and exclusively created; reopen requires the exact key.
        if (enroll) custody.createKey(keyName) else check(custody.keyExists(keyName))
        requireCurrent()
    }

    override fun requireCensus(owner: LocalPhysicalCatalogueBinding, census: LocalPhysicalCatalogueNativeCensus) {
        val role = roleDirectory(owner)
        val namesByDirectory = buildMap {
            put("anchor", census.anchorFilenames)
            put("catalogue", census.catalogueFilenames)
            for (index in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
                put(desktopSlotName(index), census.journalFilenames[index].orEmpty())
            }
        }
        if (!windows && !enroll && verifyCensusThroughOpenRole(role, namesByDirectory)) return
        verifyCensusBatch(role, namesByDirectory)
    }

    /**
     * Synchronous cut verification for all 130 leaf directories in one O(N) pass:
     * validates the complete namespace before and after the scan, while verifying the role
     * directory and each leaf stamp before and after reading that leaf's exact entries.
     */
    private fun verifyCensusBatch(role: Path, namesByDirectory: Map<String, Set<String>>) {
        requireCurrent()
        val roleStamp = checkNotNull(stamps[role])
        for ((name, expected) in namesByDirectory) {
            check(!closing && !Thread.currentThread().isInterrupted && stillOwned() &&
                (!enroll || original.permitsFirstEnrollment()))
            check(roleStamp.matches(role))
            val path = role.resolve(name)
            val stamp = checkNotNull(stamps[path])
            check(stamp.matches(path))
            Files.newDirectoryStream(path).use { entries -> requireExactEntries(entries, expected) }
            check(stamp.matches(path))
        }
        requireCurrent()
    }

    /** Bind each exact filename census to an already observed directory, relative to the
     * open role. The complete namespace and native custody bracket the read-only scan. */
    private fun verifyCensusThroughOpenRole(role: Path, namesByDirectory: Map<String, Set<String>>): Boolean {
        if (macPosixPhysicalProfile(role)) return verifyCensusThroughOpenMacRole(role, namesByDirectory)
        requireCurrent()
        val roleKey = stamps.getValue(role).posixFileKey ?: return false
        if (namesByDirectory.keys.any { stamps.getValue(role.resolve(it)).posixFileKey == null }) return false
        val verified = Files.newDirectoryStream(role).use { stream ->
            val directory = stream as? SecureDirectoryStream<Path> ?: return@use false
            requireOpenPosixDirectory(directory, roleKey)
            for ((name, expected) in namesByDirectory) {
                check(!Thread.currentThread().isInterrupted && stillOwned())
                custody.requireCurrent()
                val path = role.resolve(name)
                val stamp = stamps.getValue(path)
                check(stamp.matches(path))
                directory.newDirectoryStream(path.fileName, LinkOption.NOFOLLOW_LINKS).use { entries ->
                    val fileKey = checkNotNull(stamp.posixFileKey)
                    requireOpenPosixDirectory(entries, fileKey)
                    requireExactEntries(entries, expected)
                    requireOpenPosixDirectory(entries, fileKey)
                }
                check(stamp.matches(path))
                custody.requireCurrent()
                check(!Thread.currentThread().isInterrupted && stillOwned())
            }
            requireOpenPosixDirectory(directory, roleKey)
            true
        }
        if (verified) requireCurrent()
        return verified
    }

    private fun requireOpenPosixDirectory(directory: SecureDirectoryStream<Path>, expectedKey: Any) {
        val attributes = checkNotNull(directory.getFileAttributeView(PosixFileAttributeView::class.java)).readAttributes()
        check(attributes.isDirectory && attributes.fileKey() == expectedKey && attributes.permissions() == OWNER_ONLY)
    }

    /** macOS kernel-anchored dirfd equivalent of [verifyCensusThroughOpenRole] when OpenJDK omits SecureDirectoryStream. */
    private fun verifyCensusThroughOpenMacRole(role: Path, namesByDirectory: Map<String, Set<String>>): Boolean {
        requireCurrent()
        val roleStamp = stamps.getValue(role)
        if (!roleStamp.posix) return false
        MacPhysicalDirectoryHandle.open(role).use { roleDir ->
            requireOpenMacDirectory(roleDir, roleStamp)
            for ((name, expected) in namesByDirectory) {
                check(!Thread.currentThread().isInterrupted && stillOwned())
                custody.requireCurrent()
                val path = role.resolve(name)
                val stamp = stamps.getValue(path)
                check(stamp.matches(path))
                roleDir.openChildDirectory(name).use { leafDir ->
                    requireOpenMacDirectory(leafDir, stamp)
                    val entries = leafDir.listEntries(expected.size)
                    val seen = HashSet<String>(expected.size * 2)
                    for (entry in entries) {
                        check(seen.size < expected.size && entry in expected && seen.add(entry))
                    }
                    check(seen == expected)
                    requireOpenMacDirectory(leafDir, stamp)
                }
                check(stamp.matches(path))
                custody.requireCurrent()
                check(!Thread.currentThread().isInterrupted && stillOwned())
            }
            requireOpenMacDirectory(roleDir, roleStamp)
        }
        requireCurrent()
        return true
    }

    private fun requireOpenMacDirectory(directory: MacPhysicalDirectoryHandle, expected: DirectoryStamp) {
        val actual = directory.fstatDirectory()
        check(
            actual.isDirectory &&
                actual.device == expected.posixDev &&
                actual.inode == expected.posixIno &&
                actual.uid == expected.posixUid &&
                actual.permissionBits == 0b111_000_000,
        )
    }

    override fun nextGenerationAbsent(owner: LocalPhysicalCatalogueBinding, tip: Int, limit: Int): Boolean? {
        if (windows) return null
        val role = roleDirectory(owner)
        check(tip in 0 until limit)
        if (tip == limit - 1) return true
        requireCurrent()
        val next = tip + 1
        val noSuccessor = absent(role.resolve("anchor").resolve(PhysicalNativeLayoutV1.ANCHOR.generationFilename(next, limit))) &&
            absent(role.resolve("catalogue").resolve(PhysicalNativeLayoutV1.CATALOGUE.generationFilename(next, limit))) &&
            (0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES).all { slot ->
                absent(role.resolve(desktopSlotName(slot)).resolve(PhysicalNativeLayoutV1.JOURNAL.generationFilename(next, limit)))
            }
        requireCurrent()
        return noSuccessor
    }

    override fun requireSelectedCensus(
        owner: LocalPhysicalCatalogueBinding,
        census: LocalPhysicalCatalogueNativeCensus,
        generations: Set<Int>,
        tip: Int,
        limit: Int,
    ) {
        check(!windows && tip in generations && nextGenerationAbsent(owner, tip, limit) == true)
        val role = roleDirectory(owner)
        for (generation in generations) {
            val anchor = PhysicalNativeLayoutV1.ANCHOR.generationFilename(generation, limit)
            val catalogue = PhysicalNativeLayoutV1.CATALOGUE.generationFilename(generation, limit)
            val journal = PhysicalNativeLayoutV1.JOURNAL.generationFilename(generation, limit)
            check(anchor in census.anchorFilenames && catalogue in census.catalogueFilenames)
            check(!absent(role.resolve("anchor").resolve(anchor)) && !absent(role.resolve("catalogue").resolve(catalogue)))
            for (slot in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
                val expected = journal in census.journalFilenames[slot].orEmpty()
                check(absent(role.resolve(desktopSlotName(slot)).resolve(journal)) != expected)
            }
        }
        check(nextGenerationAbsent(owner, tip, limit) == true)
        requireCurrent()
    }

    private fun roleDirectory(owner: LocalPhysicalCatalogueBinding): Path {
        check(owner in owners)
        return container.resolve("physical-journal-v1").resolve(owner.installationId.value)
            .resolve(owner.catalogueId.value).resolve(owner.role.name.lowercase())
    }

    override fun requireCurrent() {
        check(!closing && !Thread.currentThread().isInterrupted && stillOwned() &&
            (!enroll || original.permitsFirstEnrollment()))
        custody.requireCurrent()
        for ((path, stamp) in stamps) check(stamp.matches(path))
    }

    private fun hold(path: Path, parentDirectory: Boolean = false) {
        requireCurrent()
        holdDirectory(path, parentDirectory)
        requireCurrent()
    }

    /** Existing directories only (Windows & POSIX). No catalogue file or key is opened until the
     * complete namespace is reobserved. Each selected leaf and its direct parent are checked during
     * the batch as well. The complete set must match at the end of this synchronous cut. */
    private fun holdExistingLeaves(role: Path, leaves: List<String>) {
        requireCurrent()
        val parentStamp = checkNotNull(stamps[role])
        for (name in leaves) {
            check(!closing && !Thread.currentThread().isInterrupted && stillOwned())
            check(parentStamp.matches(role))
            val leaf = role.resolve(name)
            holdDirectory(leaf, parentDirectory = false)
            check(checkNotNull(stamps[leaf]).matches(leaf))
        }
        requireCurrent()
    }

    /** Exclusive enrollment of all 130 leaf directories in one O(N) bracketed cut: verifies the
     * full namespace before and after, and checks the parent + new leaf stamp on every step. */
    private fun createLeaves(role: Path, leaves: List<String>) {
        requireCurrent()
        val parentStamp = checkNotNull(stamps[role])
        for (name in leaves) {
            check(!closing && !Thread.currentThread().isInterrupted && stillOwned() &&
                original.permitsFirstEnrollment())
            check(parentStamp.matches(role))
            val leaf = role.resolve(name)
            check(enroll && leaf.parent == role && role in stamps && absent(leaf))
            if (windows) Files.createDirectory(leaf) else Files.createDirectory(leaf, PosixFilePermissions.asFileAttribute(OWNER_ONLY))
            holdDirectory(leaf, parentDirectory = false)
            force(leaf)
            force(role)
        }
        requireCurrent()
    }

    /** Verifies all newly enrolled leaf directories are empty in one O(N) bracketed cut. */
    private fun requireEmptyLeaves(role: Path, leaves: List<String>) {
        requireCurrent()
        val parentStamp = checkNotNull(stamps[role])
        for (name in leaves) {
            check(!closing && !Thread.currentThread().isInterrupted && stillOwned() &&
                original.permitsFirstEnrollment())
            check(parentStamp.matches(role))
            val leaf = role.resolve(name)
            val leafStamp = checkNotNull(stamps[leaf])
            check(leafStamp.matches(leaf))
            Files.newDirectoryStream(leaf).use { entries -> requireExactEntries(entries, emptySet()) }
            check(leafStamp.matches(leaf))
        }
        requireCurrent()
    }

    private fun holdDirectory(path: Path, parentDirectory: Boolean) {
        check(path.isAbsolute && path.normalize() == path && path.toRealPath() == path && path !in stamps)
        val stamp = DirectoryStamp.of(path)
        if (parentDirectory) {
            check(stamp.noForeignWrite)
            owner = stamp.owner
        } else {
            check(stamp.owner == checkNotNull(owner) && stamp.ownerOnly)
        }
        stamps[path] = stamp
    }

    private fun create(path: Path, parentPath: Path) {
        requireCurrent()
        check(enroll && path.parent == parentPath && parentPath in stamps && absent(path))
        // Exclusive; no mkdirs/repair. Windows children inherit the service directory's protected DACL.
        if (windows) Files.createDirectory(path) else Files.createDirectory(path, PosixFilePermissions.asFileAttribute(OWNER_ONLY))
        hold(path)
        force(path)
        force(parentPath)
        requireCurrent()
    }

    private fun force(path: Path) {
        check(path in stamps)
        // NTFS directory metadata is journaled; Java cannot flush a Windows directory handle.
        if (!windows) FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { it.force(true) }
        check(checkNotNull(stamps[path]).matches(path))
    }

    private fun requireEntries(path: Path, expected: Set<String>) {
        requireCurrent()
        check(path in stamps)
        Files.newDirectoryStream(path).use { entries -> requireExactEntries(entries, expected) }
        requireCurrent()
    }

    private fun requireExactEntries(entries: DirectoryStream<Path>, expected: Set<String>) {
        val names = mutableSetOf<String>()
        for (entry in entries) {
            val name = entry.fileName.toString()
            check(names.size < expected.size && name in expected && names.add(name))
        }
        check(names == expected)
    }

    private val windows: Boolean = windowsPhysicalProfile(parent)

    private fun absent(path: Path): Boolean = try {
        Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS); false
    } catch (_: NoSuchFileException) { true }

    override fun close(): LocalPhysicalSpoolClose {
        closeResult?.let { return it }
        closing = true
        stamps.clear() // Identity observations only; no descriptor survives this preparation.
        return LocalPhysicalSpoolClose.CLOSED.also { closeResult = it }
    }
}

private val OWNER_ONLY: Set<PosixFilePermission> = PosixFilePermissions.fromString("rwx------")

private fun desktopSlotName(index: Int): String = "slot-${index.toString().padStart(3, '0')}"

/** POSIX: device/inode, uid and exact mode bits. Windows: volume serial/file ID and owner SID (no reparse point). */
private data class DirectoryStamp(
    val key: String,
    val owner: String,
    val ownerOnly: Boolean,
    val noForeignWrite: Boolean,
    val posixFileKey: Any? = null,
    val posix: Boolean = false,
    val posixDev: Long = 0L,
    val posixIno: Long = 0L,
    val posixUid: Long = 0L,
) {
    fun matches(path: Path): Boolean {
        if (!posix) return of(path) == this
        val attributes = Files.readAttributes(path, "unix:dev,ino,uid,mode", LinkOption.NOFOLLOW_LINKS)
        val mode = (attributes["mode"] as? Number)?.toInt() ?: return false
        if ((mode and 0xf000) != 0x4000) return false // S_IFMT == S_IFDIR
        val device = (attributes["dev"] as? Number)?.toLong() ?: return false
        val inode = (attributes["ino"] as? Number)?.toLong() ?: return false
        val uid = (attributes["uid"] as? Number)?.toLong()?.and(0xffffffffL) ?: return false
        val permissions = mode and 0b111_111_111
        return device == posixDev && inode == posixIno && uid == posixUid &&
            (permissions == 0b111_000_000) == ownerOnly &&
            ((permissions and 0b000_010_010) == 0) == noForeignWrite
    }

    companion object {
        fun of(path: Path): DirectoryStamp {
            if (windowsPhysicalProfile(path)) {
                val observed = com.ukkera.pos.security.WindowsDesktopFiles.observe(path)
                check(observed.directory)
                // Access is the inherited protected service DACL, verified on the custody directory itself.
                return DirectoryStamp("ntfs:%016x:%s".format(observed.volumeSerial, observed.fileId), observed.ownerSid, true, true)
            }
            val attributes = Files.readAttributes(path, "unix:dev,ino,uid,mode,fileKey", LinkOption.NOFOLLOW_LINKS)
            val mode = (attributes.getValue("mode") as Number).toInt()
            check((mode and 0xf000) == 0x4000) // S_IFMT == S_IFDIR
            val device = (attributes.getValue("dev") as Number).toLong()
            val inode = (attributes.getValue("ino") as Number).toLong()
            val uid = (attributes.getValue("uid") as Number).toLong() and 0xffffffffL
            val permissions = mode and 0b111_111_111
            return DirectoryStamp("posix:$device:$inode", uid.toString(),
                ownerOnly = permissions == 0b111_000_000,
                noForeignWrite = (permissions and 0b000_010_010) == 0,
                posixFileKey = attributes["fileKey"],
                posix = true,
                posixDev = device,
                posixIno = inode,
                posixUid = uid)
        }
    }
}
