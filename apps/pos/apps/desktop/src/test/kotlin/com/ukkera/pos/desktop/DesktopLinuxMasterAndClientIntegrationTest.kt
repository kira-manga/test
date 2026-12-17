package com.ukkera.pos.desktop

import com.sun.jna.Platform
import com.ukkera.pos.app.gateway.DesktopClientJournalProbe
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.setup.ipc.DesktopRemoteSetupController
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupUnixIpc
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.DesktopMasterBackupCustody
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopMasterServiceDirectories
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LinuxClientJournalKeyStore
import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.LinuxSecureIdentityStore
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedInstalledIdentityFactoryV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityResultV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityWireV2
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Genuine Linux desktop Master + Client end-to-end integration test.
 * Uses [LinuxDesktopFiles.withIsolatedDataRootForTests] so tests always execute on Linux CI
 * regardless of `XDG_DATA_HOME`, while remaining skipped on non-Linux hosts.
 */
class DesktopLinuxMasterAndClientIntegrationTest {

    private inline fun withIsolatedLinuxRoot(block: (Path) -> Unit) {
        assumeTrue("Linux host required", Platform.isLinux())
        val tempRoot = Files.createTempDirectory("ukkera-linux-desktop-test-")
        try {
            LinuxDesktopFiles.withIsolatedDataRootForTests(tempRoot) {
                block(tempRoot)
            }
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun linuxIdentityRoundTripAndFactoryDiscriminationWork() {
        assumeTrue("Linux host required", Platform.isLinux())
        val ui = LinuxDesktopFiles.observeOwnUiIdentity()
        val service = LinuxDesktopFiles.observeOwnServiceIdentity()

        val uiBytes = SelfOwnedInstalledIdentityWireV2.encodeTarget(ui)
        val decodedUi = SelfOwnedInstalledIdentityWireV2.decodeTarget(uiBytes)
        assertTrue(decodedUi is SelfOwnedInstalledIdentityResultV2.Data)
        assertEquals(ui, decodedUi.value)
        assertTrue(SelfOwnedInstalledIdentityV2.accept(SelfOwnedInstalledIdentityFactoryV2.LINUX_UI, ui) is SelfOwnedInstalledIdentityResultV2.Data)
        assertTrue(SelfOwnedInstalledIdentityV2.accept(SelfOwnedInstalledIdentityFactoryV2.LINUX_SERVICE, ui) is SelfOwnedInstalledIdentityResultV2.Refused)

        val serviceBytes = SelfOwnedInstalledIdentityWireV2.encodeTarget(service)
        val decodedService = SelfOwnedInstalledIdentityWireV2.decodeTarget(serviceBytes)
        assertTrue(decodedService is SelfOwnedInstalledIdentityResultV2.Data)
        assertEquals(service, decodedService.value)
        assertTrue(SelfOwnedInstalledIdentityV2.accept(SelfOwnedInstalledIdentityFactoryV2.LINUX_SERVICE, service) is SelfOwnedInstalledIdentityResultV2.Data)
        assertTrue(SelfOwnedInstalledIdentityV2.accept(SelfOwnedInstalledIdentityFactoryV2.LINUX_UI, service) is SelfOwnedInstalledIdentityResultV2.Refused)
    }

    @Test
    fun linuxMasterNativeCustodyProvisionerInstallationBackupAndJournalWorkEndToEnd() = withIsolatedLinuxRoot { _ ->
        val service = LinuxDesktopFiles.observeOwnServiceIdentity()
        val setupDir = DesktopMasterServiceDirectories.setup(service)
        assertTrue(Files.isDirectory(setupDir))

        // 1. Master provisioner & original installation owner over LinuxDesktopOriginalOs + LinuxMasterFiles + LinuxDesktopKeyCustody.
        runBlocking {
            val provOpened = assertIs<LocalProvisionerOpenResult.Opened>(
                DesktopSelfOwnedEnrollmentSource.open(service),
            )
            provOpened.provisioner.close()

            val unprepared = assertIs<SelfOwnedNativeOpenResult.Unresolved>(
                DesktopSelfOwnedInstallationOwner.prepareOriginal(service),
            )
            assertEquals(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED, unprepared.reason)
        }

        // 2. Master encrypted backup key custody (AES-256-GCM over Linux vault) seals, opens, and rejects tampered ciphertext.
        val backupCustody = DesktopMasterBackupCustody.open(service)
        val aad = "linux-master-backup-aad".encodeToByteArray()
        val plain = "linux-master-backup-payload".encodeToByteArray()
        val sealed = backupCustody.seal(aad, plain)
        assertContentEquals(plain, backupCustody.open(aad, sealed))
        val tampered = sealed.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
        assertFailsWith<Throwable> { backupCustody.open(aad, tampered) }

        // 3. Master cohost journal storage probe passes cleanly on Linux.
        val masterJournalProbe = DesktopClientJournalProbe.run(
            DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.open(service)),
        )
        assertTrue(masterJournalProbe.startsWith("DATA "), "Expected DATA master journal probe, got: $masterJournalProbe")
    }

    @Test
    fun linuxVaultRefusesSymlinksWidenedPermissionsTamperedEntriesAndControlCharNames() = withIsolatedLinuxRoot { tempRoot ->
        // 1. Widened pre-existing directory MUST fail closed (never silently chmod back to 0700).
        val widenedDir = tempRoot.resolve("widened-custody")
        Files.createDirectory(widenedDir)
        Files.setPosixFilePermissions(widenedDir, PosixFilePermissions.fromString("rwxr-xr-x"))
        assertFailsWith<RuntimeException> {
            LinuxDesktopFiles.ensureOwnerOnlyDirectory(widenedDir)
        }

        // 2. Symlink in ancestor chain MUST fail closed (O_NOFOLLOW).
        val realTarget = tempRoot.resolve("real-target")
        Files.createDirectory(realTarget, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        val symlinkDir = tempRoot.resolve("symlink-ancestor")
        Files.createSymbolicLink(symlinkDir, realTarget)
        assertFailsWith<RuntimeException> {
            LinuxDesktopFiles.ensureOwnerOnlyDirectory(symlinkDir.resolve("nested"))
        }

        // 3. Vault entry ciphertext tamper detection + control-char key name rejection.
        val store = LinuxSecureIdentityStore.openClient()
        val secret = "linux-vault-secret".encodeToByteArray()
        assertContentEquals(secret, store.putIfAbsent("tamper.check", secret))
        assertContentEquals(secret, assertNotNull(store.read("tamper.check")))

        val vaultDir = LinuxDesktopFiles.clientVaultDirectory()
        val entryFile = Files.list(vaultDir).use { s ->
            s.toList().first { it.fileName.toString().endsWith(".v1") && !it.fileName.toString().startsWith(".") }
        }
        val rawBytes = Files.readAllBytes(entryFile)
        rawBytes[rawBytes.lastIndex] = (rawBytes[rawBytes.lastIndex].toInt() xor 0xff).toByte()
        Files.write(entryFile, rawBytes)
        assertFailsWith<RuntimeException> { store.read("tamper.check") }

        val journalKeys = LinuxClientJournalKeyStore.open()
        assertFailsWith<IllegalArgumentException> { journalKeys.createKey("bad\nname") }
        assertFailsWith<IllegalArgumentException> { journalKeys.createKey("bad\u0000name") }
    }

    @Test
    fun linuxClientCompositionTargetAndJournalCustodyWorkEndToEnd() = withIsolatedLinuxRoot { _ ->
        val composition = DesktopClientComposition.observe()
        assertNotNull(composition, "Linux DesktopClientComposition must be available")

        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val first = DesktopClientTargetHandle.prepareNewLinux(LocalTrainingCompositionSlot.TRAINING_2, scope, setOf("cashier"))
        val ref = first.original()
        val desc = first.descriptor().copyWireBytes()
        first.closeNow()

        val reopened = DesktopClientTargetHandle.openExistingLinux(LocalTrainingCompositionSlot.TRAINING_2)
        try {
            assertEquals(ref, reopened.original())
            assertTrue(desc.contentEquals(reopened.descriptor().copyWireBytes()))
        } finally {
            reopened.closeNow()
        }

        val journalResult = DesktopClientJournalProbe.run(
            DesktopClientJournalStorages.linux(LinuxDesktopFiles.observeOwnUiIdentity()),
        )
        assertTrue(journalResult.startsWith("DATA "), "Expected DATA journal probe result, got: $journalResult")
    }

    @Test
    fun linuxMasterServiceHostServesUnixIpcWithPeerCredAndRefusesOverlongSocketPaths() = withIsolatedLinuxRoot { tempRoot ->
        // Overlong Unix socket path (>= 108 bytes sun_path) must fail closed before bind.
        val overlong = tempRoot.resolve("a".repeat(95)).resolve("b".repeat(30))
        assertFailsWith<IOException> {
            DesktopSetupUnixIpc.listen(overlong)
        }

        val host = DesktopMasterServiceHost.linux()
        host.start()
        val clientScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ipcDir = DesktopMasterServiceHost.linuxConsoleDirectory(null)
            var connected = false
            var lastError: Throwable? = null
            runBlocking {
                repeat(20) {
                    if (connected) return@repeat
                    try {
                        val conn = DesktopSetupUnixIpc.connect(ipcDir)
                        val remote = DesktopRemoteSetupController.connectMaster(
                            conn,
                            DesktopSetupPairingDocuments(),
                            clientScope,
                            LocalMasterSdkProfileV1,
                        )
                        assertTrue(remote.connected.value)
                        remote.close()
                        connected = true
                    } catch (e: Throwable) {
                        lastError = e
                        delay(150)
                    }
                }
            }
            assertTrue(connected, "Expected Linux Master Unix IPC console to connect with SO_PEERCRED: ${lastError?.message}")
        } finally {
            clientScope.cancel()
            val stopOutcome = host.stop(timeoutMillis = 15_000L)
            assertEquals(DesktopMasterStopOutcome.Confirmed, stopOutcome)
        }
    }

    @Test
    fun linuxServiceAgentHardensSystemdUnitAndValidatesPidStartTime() {
        val unit = DesktopLinuxServiceAgent.renderSystemdUnit(
            listOf("/opt/ukkera pos/%v/\$HOME/UkkeraPOS", "--service"),
        )
        assertTrue("ExecStart=\"/opt/ukkera pos/%%v/\$\$HOME/UkkeraPOS\" --service" in unit, "Expected escaped ExecStart, got:\n$unit")
        assertTrue("SuccessExitStatus=143" in unit)
        assertTrue("TimeoutStopSec=35" in unit)
        assertTrue("UMask=0077" in unit)
        assertTrue("Restart=on-failure" in unit)

        // Control characters in systemd arguments must be rejected (no directive injection).
        assertFailsWith<IllegalArgumentException> {
            DesktopLinuxServiceAgent.renderSystemdUnit(listOf("/opt/UkkeraPOS\nExecStartPost=/bin/sh", "--service"))
        }

        // PID record round-trip and stale/unrelated-process rejection.
        val encoded = DesktopLinuxServiceAgent.encodePidRecord(DesktopLinuxServiceAgent.PidRecord(12345L, 1_765_000_000_000L))
        assertEquals(DesktopLinuxServiceAgent.PidRecord(12345L, 1_765_000_000_000L), DesktopLinuxServiceAgent.decodePidRecord(encoded))
        assertNull(DesktopLinuxServiceAgent.decodePidRecord("12345\n".encodeToByteArray()))
        // Current test JVM process does NOT carry --service and must never match a service PID record.
        val current = ProcessHandle.current()
        val currentStart = current.info().startInstant().orElse(null)?.toEpochMilli() ?: 1L
        assertFalse(DesktopLinuxServiceAgent.matchesOwnedServiceProcess(current, currentStart))
    }
}
