package com.ukkera.pos.desktop

import com.sun.jna.Platform
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.setup.DesktopClientSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.LocalDeviceAdmissionIntents
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalFreshDevicePairingIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalLanLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.LinuxSecureIdentityStore
import com.ukkera.pos.security.MacDesktopFiles
import com.ukkera.pos.security.MacLoginKeychainSecureIdentityStore
import com.ukkera.pos.security.SelfOwnedInstalledIdentityResultV2
import com.ukkera.pos.security.WindowsDpapiSecureIdentityStore
import com.ukkera.pos.security.WindowsInstalledApplicationIdentity
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.Deferred

/**
 * Desktop UI-process (Client role) composition. Only a signed/packaged app with an OS-observed
 * identity gets native setup; an unpackaged run stays fail-closed UNAVAILABLE, never a fallback.
 */
internal class DesktopClientComposition private constructor(private val platform: DesktopClientSetupPlatform, private val root: Path) {
    val localClient = LocalClientPublication()
    val pairingDocuments = DesktopSetupPairingDocuments()
    private var coordinator: LocalSetupCoordinator? = null

    /** Existing-only Client startup; this process never starts the Master service. */
    fun reopenRetainedClient(): Unit = setup().reopenRetainedLanClient()

    /** Keep the exact coordinator until its actual native cleanup has settled. */
    @Synchronized fun requestRetirement(): Deferred<Unit>? = coordinator?.requestRetirement()

    @Synchronized fun setup(): LocalSetupCoordinator = coordinator ?: run {
        val storages = DesktopSetupStorages(root)
        LocalSetupCoordinator(
            services = DesktopLocalSetupNativeServices(platform, localClient),
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = LocalMasterLaunchRecord(storages.launch),
            lanLaunchRecord = LocalLanLaunchRecord(storages.lanLaunch),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster),
            pairingDocuments = pairingDocuments,
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
        ).also { coordinator = it }
    }

    companion object {
        /** Null when this process is not the packaged/signed desktop app (no native custody is opened). */
        fun observe(): DesktopClientComposition? = runCatching {
            when {
                Platform.isWindows() -> windows()
                Platform.isMac() -> mac()
                Platform.isLinux() -> linux()
                else -> null
            }
        }.getOrNull()

        private fun inspectClientRole(root: Path, slot: com.ukkera.pos.security.LocalTrainingCompositionSlot?): com.ukkera.pos.app.setup.LocalSetupExistingRoleState {
            val suffix = slot?.name?.lowercase()?.replace('_', '-').orEmpty()
            val dirName = if (suffix.isEmpty()) "ukkera-device-pairing-target-v1" else "ukkera-device-pairing-target-v1-$suffix"
            val dir = root.resolve(dirName)
            if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
                return com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE
            }
            val linked = Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) && runCatching {
                Files.list(dir).use { stream ->
                    stream.anyMatch { entry ->
                        val base = entry.fileName.toString().removeSuffix(".pending")
                        base.contains("approved-master") || base.contains("credential") || base.contains("root-announcement")
                    }
                }
            }.getOrDefault(false)
            return if (linked) com.ukkera.pos.app.setup.LocalSetupExistingRoleState.LINKED_CLIENT
            else com.ukkera.pos.app.setup.LocalSetupExistingRoleState.INCOMPLETE_CLIENT
        }

        private fun resetClientRole(
            root: Path,
            slot: com.ukkera.pos.security.LocalTrainingCompositionSlot?,
            allowActiveReset: Boolean,
            purgeUnlinked: (com.ukkera.pos.security.LocalTrainingCompositionSlot?) -> Boolean,
        ): Boolean {
            if (!allowActiveReset) return purgeUnlinked(slot)
            val suffix = slot?.name?.lowercase()?.replace('_', '-').orEmpty()
            val dotSuffix = if (suffix.isEmpty()) "" else ".$suffix"
            val dirName = if (suffix.isEmpty()) "ukkera-device-pairing-target-v1" else "ukkera-device-pairing-target-v1-$suffix"
            val trainingTag = if (suffix.isEmpty()) "" else "-training"
            val pairedSlotTag = if (suffix.isEmpty()) "" else "-$suffix"
            val targets = listOf(
                root.resolve(dirName),
                root.resolve("ukkera-local-client-journals$trainingTag-v1"),
                root.resolve("ukkera-local-employee-intent-journals$trainingTag-v1"),
                root.resolve("ukkera-local-paired-device-credential-journals$pairedSlotTag-v1"),
                root.resolve("ukkera-local-paired-device-actor-allocations$pairedSlotTag-v1"),
                root.resolve("ukkera-local-paired-device-actor-intent-journals$pairedSlotTag-v1"),
                root.resolve("ukkera.fresh-device-pairing-target-setup-ui.v1$dotSuffix"),
                root.resolve("ukkera.local-lan-launch.v1$dotSuffix"),
            )
            var ok = true
            for (path in targets) {
                if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                    val deleted = runCatching { path.toFile().deleteRecursively() }.getOrDefault(false)
                    if (!deleted && Files.exists(path, LinkOption.NOFOLLOW_LINKS)) ok = false
                }
            }
            return ok
        }

        private fun windows(): DesktopClientComposition? {
            val expected = DesktopWindowsPackageIdentity.current().target()
            if (WindowsInstalledApplicationIdentity.captureUi(expected) !is SelfOwnedInstalledIdentityResultV2.Data) return null
            val local = System.getenv("LOCALAPPDATA") ?: return null
            val root = Paths.get(local, "Packages", expected.packageFamilyName, "LocalState")
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return null
            val purge: (com.ukkera.pos.security.LocalTrainingCompositionSlot?) -> Boolean = { slot ->
                DesktopClientTargetHandle.purgeUnlinkedWindows(expected, slot)
            }
            return DesktopClientComposition(DesktopClientSetupPlatform(
                prepare = { slot, scope, capabilities -> DesktopClientTargetHandle.prepareNewWindows(expected, slot, scope, capabilities) },
                openExisting = { slot -> DesktopClientTargetHandle.openExistingWindows(expected, slot) },
                journalStorage = { DesktopClientJournalStorages.windows(expected) },
                identityStore = { WindowsDpapiSecureIdentityStore.open() },
                purgeUnlinked = purge,
                inspectRoleState = { slot -> inspectClientRole(root, slot) },
                resetRole = { slot, allowActive -> resetClientRole(root, slot, allowActive, purge) },
            ), root)
        }

        private fun mac(): DesktopClientComposition {
            val identity = MacDesktopFiles.observeOwnIdentity()
            val root = MacDesktopFiles.applicationSupport()
            val purge: (com.ukkera.pos.security.LocalTrainingCompositionSlot?) -> Boolean = { slot ->
                DesktopClientTargetHandle.purgeUnlinkedMac(slot)
            }
            return DesktopClientComposition(DesktopClientSetupPlatform(
                prepare = { slot, scope, capabilities -> DesktopClientTargetHandle.prepareNewMac(slot, scope, capabilities) },
                openExisting = { slot -> DesktopClientTargetHandle.openExistingMac(slot) },
                journalStorage = { DesktopClientJournalStorages.mac(identity) },
                identityStore = { MacLoginKeychainSecureIdentityStore.open() },
                purgeUnlinked = purge,
                inspectRoleState = { slot -> inspectClientRole(root, slot) },
                resetRole = { slot, allowActive -> resetClientRole(root, slot, allowActive, purge) },
            ), root)
        }

        private fun linux(): DesktopClientComposition {
            val identity = LinuxDesktopFiles.observeOwnUiIdentity()
            val root = LinuxDesktopFiles.clientDataDirectory()
            val purge: (com.ukkera.pos.security.LocalTrainingCompositionSlot?) -> Boolean = { slot ->
                DesktopClientTargetHandle.purgeUnlinkedLinux(slot)
            }
            return DesktopClientComposition(DesktopClientSetupPlatform(
                prepare = { slot, scope, capabilities -> DesktopClientTargetHandle.prepareNewLinux(slot, scope, capabilities) },
                openExisting = { slot -> DesktopClientTargetHandle.openExistingLinux(slot) },
                journalStorage = { DesktopClientJournalStorages.linux(identity) },
                identityStore = { LinuxSecureIdentityStore.openClient() },
                purgeUnlinked = purge,
                inspectRoleState = { slot -> inspectClientRole(root, slot) },
                resetRole = { slot, allowActive -> resetClientRole(root, slot, allowActive, purge) },
            ), root)
        }
    }
}
