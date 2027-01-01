package com.ukkera.pos.app.gateway

import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.LinuxClientJournalKeyStore
import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.LinuxInstalledApplicationIdentity
import com.ukkera.pos.security.MacClientJournalKeyStore
import com.ukkera.pos.security.MacDesktopFiles
import com.ukkera.pos.security.MacInstalledApplicationIdentity
import com.ukkera.pos.security.SelfOwnedInstalledIdentityResultV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityWireV2
import com.ukkera.pos.security.SelfOwnedLinuxUiIdentityV2
import com.ukkera.pos.security.SelfOwnedMacUiIdentityV2
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedWindowsPackagedAppIdentityV2
import com.ukkera.pos.security.WindowsClientJournalKeyStore
import com.ukkera.pos.security.WindowsDesktopFiles
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest

/** Unified OS-isolated [DesktopJournalKeys] adapter over Windows CNG, macOS Keychain, Linux user vault, and Master service custody. */
internal class OsIsolatedDesktopJournalKeys(
    private val profileLabel: String,
    private val listKeyNames: (String) -> List<String>,
    private val exists: (String) -> Boolean,
    private val create: (String) -> Unit,
    private val delete: (String) -> Unit,
    private val inspect: (String) -> Any,
    private val encryptBlock: (String, ByteArray, ByteArray) -> Pair<ByteArray, ByteArray>,
    private val decryptBlock: (String, ByteArray, ByteArray, ByteArray) -> ByteArray,
) : DesktopJournalKeys {
    override fun keyNames(prefix: String): List<String> = listKeyNames(prefix)
    override fun keyExists(name: String): Boolean = exists(name)
    override fun createKey(name: String, protection: SelfOwnedKeyProtectionV1) {
        check(protection == SelfOwnedKeyProtectionV1.OS_ISOLATED) { "Only the OS-isolated $profileLabel profile is implemented" }
        create(name)
    }
    override fun deleteKey(name: String) = delete(name)
    override fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any {
        check(protection == SelfOwnedKeyProtectionV1.OS_ISOLATED)
        return inspect(name)
    }
    override fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> =
        encryptBlock(name, aad, plaintext)
    override fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray =
        decryptBlock(name, nonce, ciphertext, aad)
}

/** Windows packaged-app facts bound into desktop journal AEAD. */
internal class WindowsJournalPlatformFacts(private val expected: SelfOwnedWindowsPackagedAppIdentityV2, parent: Path) :
    DesktopJournalPlatformFacts {
    override val targetDigest: String = SelfOwnedInstalledIdentityWireV2.encodeTarget(expected).let { bytes ->
        try { MessageDigest.getInstance("SHA-256").digest(bytes).useWiped(::encodeHex) } finally { bytes.fill(0) }
    }
    override val volumeId: String = WindowsDesktopFiles.volumeUuid(parent)
    override val expectedOwner: String get() = WindowsDesktopFiles.currentUserSid(expected)
    override fun requireCurrent() { WindowsDesktopFiles.currentUserSid(expected) }
}

/** Signed macOS app facts bound into desktop journal AEAD. */
internal class MacJournalPlatformFacts(private val expected: SelfOwnedMacUiIdentityV2, parent: Path) : DesktopJournalPlatformFacts {
    override val targetDigest: String = SelfOwnedInstalledIdentityWireV2.encodeTarget(expected).let { bytes ->
        try { MessageDigest.getInstance("SHA-256").digest(bytes).useWiped(::encodeHex) } finally { bytes.fill(0) }
    }
    override val volumeId: String = MacDesktopFiles.volumeUuid(parent)
    override fun requireCurrent() {
        check(MacInstalledApplicationIdentity.verifyUiContinuity(expected) is SelfOwnedInstalledIdentityResultV2.Data) { "client.journal.unavailable" }
    }
}

/** Linux desktop app facts bound into desktop journal AEAD. */
internal class LinuxJournalPlatformFacts(private val expected: SelfOwnedLinuxUiIdentityV2, parent: Path) : DesktopJournalPlatformFacts {
    override val targetDigest: String = SelfOwnedInstalledIdentityWireV2.encodeTarget(expected).let { bytes ->
        try { MessageDigest.getInstance("SHA-256").digest(bytes).useWiped(::encodeHex) } finally { bytes.fill(0) }
    }
    override val volumeId: String = LinuxDesktopFiles.volumeUuid(parent)
    override fun requireCurrent() {
        check(LinuxInstalledApplicationIdentity.captureUi(expected) is SelfOwnedInstalledIdentityResultV2.Data) { "client.journal.unavailable" }
    }
}

/** Installed Master service facts bound into its cohost journal AEAD; re-observed on each base check. */
internal class MasterServiceJournalPlatformFacts(private val custody: DesktopMasterClientJournalCustody) : DesktopJournalPlatformFacts {
    override val targetDigest: String get() = custody.targetDigest
    override val volumeId: String get() = custody.volumeId
    override fun requireCurrent() = custody.requireCurrent()
}

/** Public platform factories for desktop client journal storage. */
public object DesktopClientJournalStorages {
    /** Desktop Master SERVICE same-device cohost journals: the service's own owner-only directory and
     * key custody, from the SAME OS custody as its Master (never the UI-process stores). */
    public fun masterService(custody: DesktopMasterClientJournalCustody): DesktopClientJournalStorage =
        DesktopClientJournalStorage(
            custody.parentDirectory,
            OsIsolatedDesktopJournalKeys(
                profileLabel = "Master service",
                listKeyNames = custody::keyNames,
                exists = custody::keyExists,
                create = custody::createKey,
                delete = custody::deleteKey,
                inspect = custody::inspectKey,
                encryptBlock = custody::encrypt,
                decryptBlock = custody::decrypt,
            ),
            MasterServiceJournalPlatformFacts(custody),
            custody,
        )

    /** Windows packaged app: the package's own LocalState folder, CNG keys, packaged identity facts. */
    public fun windows(expected: SelfOwnedWindowsPackagedAppIdentityV2): DesktopClientJournalStorage {
        val local = System.getenv("LOCALAPPDATA") ?: error("LOCALAPPDATA is unavailable")
        val parent = Paths.get(local, "Packages", expected.packageFamilyName, "LocalState")
        check(Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) { "Package LocalState is unavailable" }
        val store = WindowsClientJournalKeyStore.open(expected)
        return DesktopClientJournalStorage(
            parent,
            OsIsolatedDesktopJournalKeys(
                profileLabel = "software KSP",
                listKeyNames = store::keyNames,
                exists = store::keyExists,
                create = store::createKey,
                delete = store::deleteKey,
                inspect = store::inspectKey,
                encryptBlock = store::encrypt,
                decryptBlock = store::decrypt,
            ),
            WindowsJournalPlatformFacts(expected, parent),
        )
    }

    /** Signed macOS app: Application Support/<bundle>, login-Keychain journal keys, Apple-anchored identity facts. */
    public fun mac(expected: SelfOwnedMacUiIdentityV2): DesktopClientJournalStorage {
        val parent = MacDesktopFiles.applicationSupport()
        val store = MacClientJournalKeyStore.open()
        return DesktopClientJournalStorage(
            parent,
            OsIsolatedDesktopJournalKeys(
                profileLabel = "login Keychain",
                listKeyNames = store::keyNames,
                exists = store::keyExists,
                create = store::createKey,
                delete = store::deleteKey,
                inspect = store::inspectKey,
                encryptBlock = store::encrypt,
                decryptBlock = store::decrypt,
            ),
            MacJournalPlatformFacts(expected, parent),
        )
    }

    /** Linux desktop app: XDG user data directory, OS-isolated Linux user vault keys, UID-bound identity facts. */
    public fun linux(expected: SelfOwnedLinuxUiIdentityV2): DesktopClientJournalStorage {
        val parent = LinuxDesktopFiles.clientDataDirectory()
        val store = LinuxClientJournalKeyStore.open()
        return DesktopClientJournalStorage(
            parent,
            OsIsolatedDesktopJournalKeys(
                profileLabel = "Linux user vault",
                listKeyNames = store::keyNames,
                exists = store::keyExists,
                create = store::createKey,
                delete = store::deleteKey,
                inspect = store::inspectKey,
                encryptBlock = store::encrypt,
                decryptBlock = store::decrypt,
            ),
            LinuxJournalPlatformFacts(expected, parent),
        )
    }
}
