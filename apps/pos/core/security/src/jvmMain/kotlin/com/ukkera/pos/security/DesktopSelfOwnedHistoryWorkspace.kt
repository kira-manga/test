package com.ukkera.pos.security

/**
 * Desktop Windows/macOS/Linux wrapper for [SelfOwnedHistoryWorkspaceCore].
 * Preserves exact [DesktopFiles] handle-close-before-remove custody semantics and SQLite cache tuning.
 */
internal class DesktopSelfOwnedHistoryWorkspace(
    files: DesktopFiles,
    source: AndroidSelfOwnedHistoryReadStorage,
    work: AndroidOwnedInstallationWork,
    @Suppress("UNUSED_PARAMETER") environment: SelfOwnedOriginalEnvironment,
    original: OriginalNativeHistorySnapshot,
) : SelfOwnedHistoryWorkspaceCore(
    platform = DesktopSelfOwnedHistoryWorkspacePlatform(files, work),
    source = source,
    work = work,
    original = original,
)

private class DesktopSelfOwnedHistoryWorkspacePlatform(
    private val files: DesktopFiles,
    private val work: AndroidOwnedInstallationWork,
) : SelfOwnedHistoryWorkspacePlatform {
    override val baseDirectory: String get() = files.baseDirectory
    override val sqliteCacheSizeKib: Long get() = -32768L
    override val closeHandleBeforeRemove: Boolean get() = true

    override fun child(directory: String, name: String): String = files.child(directory, name)

    override fun observeOrNull(path: String): SelfOwnedHistoryWorkspaceStamp? =
        files.observe(path)?.let(::DesktopWorkspaceStamp)

    override fun requireParentDirectory(stamp: SelfOwnedHistoryWorkspaceStamp) {
        val value = stamp.desktop()
        known(value.kind == DesktopEntryKind.DIRECTORY && value.owner == files.ownerName && value.ownerOnly)
    }

    override fun requireOwnedDirectory(
        stamp: SelfOwnedHistoryWorkspaceStamp,
        parent: SelfOwnedHistoryWorkspaceStamp,
    ) {
        val value = stamp.desktop()
        known(value.kind == DesktopEntryKind.DIRECTORY && value.owner == files.ownerName && value.ownerOnly)
        known(value.volume == parent.desktop().volume)
    }

    override fun requireOwnedFile(
        stamp: SelfOwnedHistoryWorkspaceStamp,
        directory: SelfOwnedHistoryWorkspaceStamp,
    ) {
        val value = stamp.desktop()
        known(
            value.kind == DesktopEntryKind.FILE && value.owner == files.ownerName &&
                value.ownerOnly && value.links == 1L && value.volume == directory.desktop().volume,
        )
    }

    override fun createDirectory(path: String) {
        files.createDirectory(path)
    }

    override fun openDirectory(
        path: String,
        expected: SelfOwnedHistoryWorkspaceStamp,
        register: (SelfOwnedHistoryWorkspaceHandle) -> Unit,
    ): SelfOwnedHistoryWorkspaceHandle {
        val handle = DesktopWorkspaceHandle(files.openDirectory(path), work).also(register)
        known(expected.sameDirectory(handle.stamp()))
        return handle
    }

    override fun createFile(
        path: String,
        register: (SelfOwnedHistoryWorkspaceHandle) -> Unit,
    ): SelfOwnedHistoryWorkspaceHandle = DesktopWorkspaceHandle(files.createFile(path), work).also(register)

    override fun listNames(directory: String, maxNames: Int, active: Boolean): List<String> {
        val result = files.names(directory)
        known(result.size <= maxNames)
        return result
    }

    override fun remove(path: String) {
        files.remove(path)
    }

    private class DesktopWorkspaceHandle(
        private var native: DesktopHandle?,
        private val work: AndroidOwnedInstallationWork,
    ) : SelfOwnedHistoryWorkspaceHandle {
        private var closeStarted = false

        override fun stamp(): SelfOwnedHistoryWorkspaceStamp =
            DesktopWorkspaceStamp(requireNotNull(native).stamp())

        override fun closeActual() {
            if (closeStarted) { work.nativeClosureUnknown(); uncertain() }
            closeStarted = true
            native?.let {
                try { it.close(); native = null }
                catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
            }
        }
    }

    private data class DesktopWorkspaceStamp(val value: DesktopStamp) : SelfOwnedHistoryWorkspaceStamp {
        override fun sameIdentity(other: SelfOwnedHistoryWorkspaceStamp): Boolean =
            other is DesktopWorkspaceStamp && value.sameIdentity(other.value)

        override fun sameDirectory(other: SelfOwnedHistoryWorkspaceStamp): Boolean =
            other is DesktopWorkspaceStamp && value.sameDirectory(other.value)
    }

    private fun SelfOwnedHistoryWorkspaceStamp.desktop(): DesktopStamp =
        (this as? DesktopWorkspaceStamp)?.value ?: uncertain()

    private fun known(value: Boolean) { if (!value) uncertain() }

    private companion object {
        fun uncertain(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }
}
