package com.ukkera.pos.security

/**
 * Actual Windows/macOS original Master installation owner, the desktop counterpart of
 * `AndroidSelfOwnedInstallationOwner` over the SAME shared [SelfOwnedInstallationOwnerCore]. The
 * OS custody is observed from the running process ([DesktopNativeOriginalOs.current]); there is no
 * supplied path, key, provider or clock. An unsupported host refuses with UNSUPPORTED_PLATFORM.
 */
public object DesktopSelfOwnedInstallationOwner {
    /** [service] is the build's fixed expected Master service identity; the process token/signature decides. */
    public suspend fun prepareOriginal(service: SelfOwnedInstalledIdentityTargetV2): SelfOwnedNativeOpenResult =
        prepare(DesktopNativeOriginalOs.current(service), SelfOwnedNativeProfileV1.LIVE)
    public suspend fun openOriginal(service: SelfOwnedInstalledIdentityTargetV2): SelfOwnedNativeOpenResult =
        open(DesktopNativeOriginalOs.current(service), SelfOwnedNativeProfileV1.LIVE)
    public suspend fun prepareTraining(service: SelfOwnedInstalledIdentityTargetV2, slot: LocalTrainingCompositionSlot): SelfOwnedNativeOpenResult =
        prepare(DesktopNativeOriginalOs.current(service), SelfOwnedNativeProfileV1.training(slot))
    public suspend fun openTraining(service: SelfOwnedInstalledIdentityTargetV2, slot: LocalTrainingCompositionSlot): SelfOwnedNativeOpenResult =
        open(DesktopNativeOriginalOs.current(service), SelfOwnedNativeProfileV1.training(slot))

    public suspend fun claimOriginalHistoryCustody(actualContext: SelfOwnedLocalSecurityContext): SelfOwnedNativeHistoryClaimResult =
        actualContext.claimOriginalHistoryCustody()
    public suspend fun openRoomDriver(custody: SelfOwnedNativeHistoryCustody): AndroidSelfOwnedRoomDriver =
        SelfOwnedInstallationOwnerCore.openRoomDriver(custody)
    public suspend fun finishRoomOpen(custody: SelfOwnedNativeHistoryCustody, driver: AndroidSelfOwnedRoomDriver): Unit =
        SelfOwnedInstallationOwnerCore.finishRoomOpen(custody, driver)
    public suspend fun yieldExistingMasterSdkForHost(custody: SelfOwnedNativeHistoryCustody,
        expectedCurrentSnapshot: OriginalNativeHistorySnapshot): LocalMasterSdkOriginal =
        SelfOwnedInstallationOwnerCore.yieldExistingMasterSdkForHost(custody, expectedCurrentSnapshot)

    internal suspend fun prepare(os: DesktopOriginalOs, profile: SelfOwnedNativeProfileV1): SelfOwnedNativeOpenResult =
        SelfOwnedInstallationOwnerCore.prepare(DesktopSelfOwnedOriginalPlatform(os), profile)
    internal suspend fun prepareAdditionalBranch(
        os: DesktopOriginalOs,
        profile: SelfOwnedNativeProfileV1,
        packet: SelfOwnedPreparationPacketV2,
    ): SelfOwnedNativeOpenResult =
        SelfOwnedInstallationOwnerCore.prepareAdditionalBranch(DesktopSelfOwnedOriginalPlatform(os), profile, packet)
    internal suspend fun open(os: DesktopOriginalOs, profile: SelfOwnedNativeProfileV1): SelfOwnedNativeOpenResult =
        SelfOwnedInstallationOwnerCore.open(DesktopSelfOwnedOriginalPlatform(os), profile)

    /**
     * Non-authoritative on-disk inspection of the Desktop Master service custody directories
     * for [slot] (`null` = LIVE). Used only to drive safe Master <-> Client role-switch UX (#884).
     */
    public enum class LocalMasterDiskState { NONE, INCOMPLETE_MASTER, ACTIVE_MASTER }

    public fun inspectLocalMasterDiskState(
        service: SelfOwnedInstalledIdentityTargetV2,
        slot: LocalTrainingCompositionSlot?,
    ): LocalMasterDiskState {
        val os = runCatching { DesktopNativeOriginalOs.current(service) }.getOrNull()
            ?: return LocalMasterDiskState.NONE
        val profile = slot?.let { SelfOwnedNativeProfileV1.training(it) } ?: SelfOwnedNativeProfileV1.LIVE
        val base = java.nio.file.Path.of(os.files.baseDirectory)
        val targetDir = base.resolve(profile.targetDirectoryName)
        val provisionerDir = base.resolve(profile.provisionerDirectoryName)
        val targetExists = java.nio.file.Files.exists(targetDir, java.nio.file.LinkOption.NOFOLLOW_LINKS)
        val provExists = java.nio.file.Files.exists(provisionerDir, java.nio.file.LinkOption.NOFOLLOW_LINKS)
        if (!targetExists && !provExists) return LocalMasterDiskState.NONE
        val stateFile = targetDir.resolve("native-state.v2")
        val historyFile = targetDir.resolve("native-history.v2")
        val dbFile = targetDir.resolve("database").resolve("master.db")
        val hasActiveMaster = targetExists && (
            java.nio.file.Files.exists(stateFile, java.nio.file.LinkOption.NOFOLLOW_LINKS) ||
                java.nio.file.Files.exists(historyFile, java.nio.file.LinkOption.NOFOLLOW_LINKS) ||
                java.nio.file.Files.exists(dbFile, java.nio.file.LinkOption.NOFOLLOW_LINKS)
            )
        return if (hasActiveMaster) LocalMasterDiskState.ACTIVE_MASTER else LocalMasterDiskState.INCOMPLETE_MASTER
    }

    /**
     * Explicit slot-isolated wipe of Desktop Master custody directories for [slot] (`null` = LIVE)
     * after all native handles have been closed (#884). Refuses active Master data unless
     * [allowActiveReset] is explicitly true. Preserves the host-wide monotonic boot ledger.
     */
    public fun resetLocalMasterDiskState(
        service: SelfOwnedInstalledIdentityTargetV2,
        slot: LocalTrainingCompositionSlot?,
        allowActiveReset: Boolean,
    ): Boolean {
        val state = inspectLocalMasterDiskState(service, slot)
        if (state == LocalMasterDiskState.ACTIVE_MASTER && !allowActiveReset) return false
        val os = runCatching { DesktopNativeOriginalOs.current(service) }.getOrNull() ?: return false
        val profile = slot?.let { SelfOwnedNativeProfileV1.training(it) } ?: SelfOwnedNativeProfileV1.LIVE
        val base = java.nio.file.Path.of(os.files.baseDirectory)
        val dotSuffix = slot?.let { "." + it.name.lowercase().replace('_', '-') }.orEmpty()
        val dirs = listOf(
            base.resolve(profile.targetDirectoryName),
            base.resolve(profile.provisionerDirectoryName),
            base.resolve("ukkera.desktop-master-client-journals$dotSuffix.v2"),
            base.resolve("ukkera.desktop-master-backups$dotSuffix.v1"),
        )
        var allOk = true
        for (dir in dirs) {
            if (java.nio.file.Files.exists(dir, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                val deleted = runCatching { dir.toFile().deleteRecursively() }.getOrDefault(false)
                if (!deleted && java.nio.file.Files.exists(dir, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    allOk = false
                }
            }
        }
        return allOk
    }
}

/** Selection of the running host's genuine native OS custody. */
internal object DesktopNativeOriginalOs {
    fun current(service: SelfOwnedInstalledIdentityTargetV2): DesktopOriginalOs {
        val name = System.getProperty("os.name").orEmpty().lowercase()
        return when {
            name.startsWith("windows") && service.kind.platform == SelfOwnedInstalledIdentityPlatformV2.WINDOWS &&
                service.kind.role == SelfOwnedInstalledIdentityRoleV2.MASTER_SERVICE -> WindowsDesktopOriginalOs.observe(service)
            name.startsWith("mac") && service is SelfOwnedMacServiceIdentityV2 -> MacDesktopOriginalOs.observe(service)
            name.startsWith("linux") && service is SelfOwnedLinuxServiceIdentityV2 -> LinuxDesktopOriginalOs.observe(service)
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
    }
}
