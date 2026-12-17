package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

/** Linux Client target platform: exact peer of [MacClientTargetPlatform] over Linux user custody. */
internal class LinuxClientTargetPlatform private constructor(
    private val installed: SelfOwnedLinuxUiIdentityV2,
    override val slot: LocalTrainingCompositionSlot?,
    private val boot: LinuxOriginalBootSession,
) : DesktopClientTargetPlatform {
    private val identityDigest: String = SelfOwnedInstalledIdentityWireV2.encodeTarget(installed).let { bytes ->
        try { JvmP256Primitives.hashHex(bytes) } finally { bytes.fill(0) }
    }

    override fun physicalJournalNative(action: LocalPairedDeviceCredentialJournalAction): DesktopPairedDevicePhysicalJournalNative =
        LinuxPairedDevicePhysicalJournalNative(installed, parentDirectory().toAbsolutePath().normalize(), boot)

    override fun parentDirectory(): Path = LinuxDesktopFiles.clientDataDirectory()

    override fun origin(directory: Path): TargetOrigin.Desktop {
        requireIdentity()
        val dir = checkNotNull(LinuxOriginalNative.observe(directory)) { "Client target directory is absent" }
        val lock = checkNotNull(LinuxOriginalNative.observe(directory.resolve(DesktopTargetSnapshotStore.LOCK))) { "Client target lock is absent" }
        check(dir.volume == lock.volume && dir.owner == lock.owner)
        val canonical = directory.toRealPath(LinkOption.NOFOLLOW_LINKS).toString()
        return TargetOrigin.Desktop(
            installed,
            TargetDesktopNamespaceV2(
                SelfOwnedNativePlatformV2.LINUX,
                canonical,
                dir.owner,
                LinuxOriginalNative.volumeUuid(directory),
                dir.fileId,
                lock.fileId,
            ),
        )
    }

    override fun bootSessionId(): String {
        boot.elapsedMillis()
        return boot.identity.bootSessionUuid
    }

    override fun elapsedMillis(): Long = boot.elapsedMillis()

    override fun keyExists(preparationId: DomainId, keyId: DomainId): Boolean =
        LinuxClientTargetKey.exists(slot, preparationId, keyId, identityDigest)

    override fun createKey(preparationId: DomainId, keyId: DomainId): DesktopClientTargetKey {
        requireIdentity()
        return LinuxClientTargetKey.create(slot, preparationId, keyId, identityDigest)
    }

    override fun openKey(preparationId: DomainId, keyId: DomainId, originalPoint: ByteArray): DesktopClientTargetKey {
        requireIdentity()
        return LinuxClientTargetKey.openExisting(slot, preparationId, keyId, identityDigest, originalPoint)
    }

    override fun newSdkOwner(installed: SelfOwnedInstalledIdentityTargetV2): DevicePairingTargetSdkOwner =
        desktopSdkOwner(installed) { LinuxSecureIdentityStore.openClient() }

    private fun requireIdentity() {
        val result = LinuxInstalledApplicationIdentity.captureUi(installed)
        check(result is SelfOwnedInstalledIdentityResultV2.Data) { "Linux desktop app identity is unavailable" }
    }

    override fun toString(): String = "LinuxClientTargetPlatform([REDACTED])"

    companion object {
        fun observe(slot: LocalTrainingCompositionSlot?): LinuxClientTargetPlatform =
            LinuxClientTargetPlatform(LinuxDesktopFiles.observeOwnUiIdentity(), slot, LinuxOriginalBootSession.observe())
    }
}

internal class LinuxPairedDevicePhysicalJournalNative(
    private val installed: SelfOwnedLinuxUiIdentityV2,
    private val parent: Path,
    private val boot: LinuxOriginalBootSession,
) : DesktopPairedDevicePhysicalJournalNative {
    override val installedApplication: SelfOwnedInstalledIdentityTargetV2 get() = installed
    override val parentDirectory: Path get() = parent
    override val kind = DesktopPairedDevicePhysicalStorageKind.POSIX_FULL_WRITE_FORCE_V1
    private var held: LinuxClientJournalKeyStore? = null
    private fun store(): LinuxClientJournalKeyStore = held ?: LinuxClientJournalKeyStore.open().also { held = it }

    override fun requireCurrent() {
        boot.elapsedMillis()
        check(LinuxInstalledApplicationIdentity.captureUi(installed) is SelfOwnedInstalledIdentityResultV2.Data)
    }

    override fun directoryFiles(): DesktopFiles {
        requireCurrent()
        return LinuxMasterFiles(parent.toString())
    }

    override fun createKey(name: String) = store().createKey(name)
    override fun keyNames(prefix: String): List<String> = store().keyNames(prefix)
    override fun inspectKey(name: String): String = store().inspectKey(name)
    override fun encrypt(name: String, aad: ByteArray, plain: ByteArray) = store().encrypt(name, aad, plain)
    override fun decrypt(name: String, nonce: ByteArray, sealed: ByteArray, aad: ByteArray) = store().decrypt(name, nonce, sealed, aad)

    override fun toString(): String = "LinuxPairedDevicePhysicalJournalNative([REDACTED])"
}

/** Public Linux XDG data/runtime directories and identity observations for desktop composition. */
public object LinuxDesktopFiles {
    public const val CLIENT_APP_ID: String = "com.ukkera.pos.local.desktop"
    public const val MASTER_SERVICE_ID: String = "com.ukkera.pos.local.desktop.master"

    @Volatile
    private var isolatedDataRootForTests: Path? = null

    /**
     * Test-only override for isolating Linux custody directories inside synthetic temporary roots
     * even when `XDG_DATA_HOME` is set in the host environment. Never used in production paths.
     */
    public fun <T> withIsolatedDataRootForTests(root: Path, block: () -> T): T {
        val previous = isolatedDataRootForTests
        isolatedDataRootForTests = root.toAbsolutePath().normalize()
        return try {
            block()
        } finally {
            isolatedDataRootForTests = previous
        }
    }

    public fun observeOwnUiIdentity(): SelfOwnedLinuxUiIdentityV2 {
        val result = LinuxInstalledApplicationIdentity.observeUi(CLIENT_APP_ID)
        check(result is SelfOwnedInstalledIdentityResultV2.Data) { "Linux desktop UI identity was refused" }
        return result.value
    }

    public fun observeOwnServiceIdentity(): SelfOwnedLinuxServiceIdentityV2 {
        val result = LinuxInstalledApplicationIdentity.observeService(MASTER_SERVICE_ID)
        check(result is SelfOwnedInstalledIdentityResultV2.Data) { "Linux desktop Master service identity was refused" }
        return result.value
    }

    /**
     * Base XDG data root for Ukkera POS (`$XDG_DATA_HOME/ukkera-pos` when `$XDG_DATA_HOME` is an
     * absolute path, otherwise `~/.local/share/ukkera-pos`), enforced `0700` owned by the current UID,
     * symlink-free and ACL-free.
     */
    public fun dataRoot(): Path {
        LinuxOriginalNative.requireSupported()
        val testOverride = isolatedDataRootForTests
        val root = if (testOverride != null) {
            testOverride.resolve("ukkera-pos").toAbsolutePath().normalize()
        } else {
            val xdg = System.getenv("XDG_DATA_HOME")?.trim()?.takeIf { it.startsWith("/") }
            val base = if (xdg != null) {
                Paths.get(xdg)
            } else {
                val home = checkNotNull(System.getProperty("user.home")) { "user.home is unavailable" }
                Paths.get(home, ".local", "share")
            }
            base.resolve("ukkera-pos").toAbsolutePath().normalize()
        }
        LinuxOriginalNative.ensureOwnerOnlyDirectoryTree(root)
        return root
    }

    /**
     * Preferred Linux runtime directory for ephemeral local sockets (`setup.sock`) and PID files:
     * uses `$XDG_RUNTIME_DIR/ukkera-pos` when `$XDG_RUNTIME_DIR` is an absolute, symlink-free,
     * local, `0700`, ACL-free directory owned by `geteuid()` (and short enough for `UNIX_PATH_MAX`),
     * otherwise falls back to [dataRoot].
     */
    public fun runtimeDirectory(): Path {
        LinuxOriginalNative.requireSupported()
        if (isolatedDataRootForTests != null) return dataRoot()
        val xdgRuntime = System.getenv("XDG_RUNTIME_DIR")?.trim()?.takeIf { it.startsWith("/") }
        if (xdgRuntime != null) {
            val base = Paths.get(xdgRuntime).toAbsolutePath().normalize()
            val candidate = runCatching {
                LinuxOriginalNative.verifyOwnerOnlyDirectory(base)
                val sub = base.resolve("ukkera-pos").toAbsolutePath().normalize()
                LinuxOriginalNative.ensureOwnerOnlyDirectoryTree(sub)
                sub
            }.getOrNull()
            if (candidate != null) return candidate
        }
        return dataRoot()
    }

    public fun clientDataDirectory(): Path = ensureChild(dataRoot(), "client")
    public fun masterDataDirectory(): Path = ensureChild(dataRoot(), "master")
    public fun clientVaultDirectory(): Path = ensureChild(dataRoot(), "vault-client")
    public fun masterVaultDirectory(): Path = ensureChild(dataRoot(), "vault-master")
    public fun masterSetupDirectory(suffix: String): Path = ensureChild(dataRoot(), "master-setup$suffix")

    public fun effectiveUid(): Int = LinuxOriginalNative.effectiveUid()
    public fun verifyOwnerOnlyDirectory(directory: Path) {
        LinuxOriginalNative.verifyOwnerOnlyDirectory(directory)
    }
    public fun ensureOwnerOnlyDirectory(directory: Path) {
        LinuxOriginalNative.ensureOwnerOnlyDirectoryTree(directory)
    }
    public fun prepareOwnerOnlyRegularFile(file: Path) {
        LinuxOriginalNative.openOrCreateOwnerOnlyLockFile(file).close()
    }
    public fun writeAtomicOwnerOnlyFile(file: Path, bytes: ByteArray) {
        LinuxOriginalNative.writeAtomicOwnerOnlyFile(file, bytes)
    }
    public fun readOwnerOnlyRegularFileIfPresent(file: Path, maxBytes: Int): ByteArray? =
        LinuxOriginalNative.readOwnerOnlyRegularFileIfPresent(file, maxBytes)
    public fun volumeUuid(directory: Path): String = LinuxOriginalNative.volumeUuid(directory)

    private fun ensureChild(parent: Path, name: String): Path {
        val child = parent.resolve(name).toAbsolutePath().normalize()
        LinuxOriginalNative.ensureOwnerOnlyDirectoryTree(child)
        return child
    }
}
