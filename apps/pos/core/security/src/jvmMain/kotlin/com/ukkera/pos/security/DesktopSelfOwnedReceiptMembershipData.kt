package com.ukkera.pos.security

/**
 * Desktop Windows/macOS/Linux wrapper for [SelfOwnedReceiptMembershipCore].
 * Preserves exact [DesktopFiles] handle and positional I/O custody semantics.
 */
internal class DesktopSelfOwnedReceiptMembershipData(
    files: DesktopFiles,
    owner: AndroidSelfOwnedInstallationLifetime,
    work: AndroidOwnedInstallationWork,
    @Suppress("UNUSED_PARAMETER") environment: SelfOwnedOriginalEnvironment,
    readIdentity: Any?,
) : SelfOwnedReceiptMembershipCore(
    platform = DesktopSelfOwnedReceiptMembershipPlatform(files, work),
    owner = owner,
    work = work,
    readIdentity = readIdentity,
)

private class DesktopSelfOwnedReceiptMembershipPlatform(
    private val files: DesktopFiles,
    private val work: AndroidOwnedInstallationWork,
) : SelfOwnedReceiptMembershipPlatform {
    override val baseDirectory: String get() = files.baseDirectory

    override fun child(directory: String, name: String): String = files.child(directory, name)

    override fun observeOrNull(path: String): SelfOwnedReceiptMembershipStamp? =
        files.observe(path)?.let(::DesktopReceiptStamp)

    override fun requireParentDirectory(stamp: SelfOwnedReceiptMembershipStamp) {
        val value = stamp.desktop()
        known(value.kind == DesktopEntryKind.DIRECTORY && value.owner == files.ownerName && value.ownerOnly)
    }

    override fun requireOwnedDirectory(
        stamp: SelfOwnedReceiptMembershipStamp,
        parent: SelfOwnedReceiptMembershipStamp,
    ) {
        val value = stamp.desktop()
        known(value.kind == DesktopEntryKind.DIRECTORY && value.owner == files.ownerName && value.ownerOnly)
        known(value.volume == parent.desktop().volume)
    }

    override fun requireOwnedFile(
        stamp: SelfOwnedReceiptMembershipStamp,
        directory: SelfOwnedReceiptMembershipStamp,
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
        expected: SelfOwnedReceiptMembershipStamp,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle {
        val descriptor = DesktopReceiptHandle(files.openDirectory(path), work).also(register)
        known(expected.sameDirectory(descriptor.stamp()) && expected.sameDirectory(observe(path)))
        return descriptor
    }

    override fun createFile(
        path: String,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle = DesktopReceiptHandle(files.createFile(path), work).also(register)

    override fun openExistingFile(
        path: String,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle = DesktopReceiptHandle(files.openFile(path, write = true), work).also(register)

    override fun listNames(directory: String, maxNames: Int, active: Boolean): List<String> {
        val result = files.names(directory)
        known(result.size <= maxNames)
        return result
    }

    override fun remove(path: String) {
        files.remove(path)
    }

    private class DesktopReceiptHandle(
        private var native: DesktopHandle?,
        private val work: AndroidOwnedInstallationWork,
    ) : SelfOwnedReceiptMembershipHandle {
        private var closeStarted = false

        override fun stamp(): SelfOwnedReceiptMembershipStamp =
            DesktopReceiptStamp(requireNotNull(native).stamp())

        override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int =
            requireNotNull(native).preadAt(buffer, offset, length, position)
                .also { if (it < 0) uncertain() }

        override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int =
            requireNotNull(native).pwriteAt(bytes, offset, length, position)
                .also { if (it < 0) uncertain() }

        override fun closeActual() {
            if (closeStarted) {
                work.nativeClosureUnknown()
                selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            }
            closeStarted = true
            native?.let {
                try { it.close(); native = null }
                catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
            }
        }
    }

    private data class DesktopReceiptStamp(val value: DesktopStamp) : SelfOwnedReceiptMembershipStamp {
        override val byteSize: Long get() = value.size

        override fun sameIdentity(other: SelfOwnedReceiptMembershipStamp): Boolean =
            other is DesktopReceiptStamp && value.sameIdentity(other.value)

        override fun sameDirectory(other: SelfOwnedReceiptMembershipStamp): Boolean =
            other is DesktopReceiptStamp && value.sameDirectory(other.value)
    }

    private fun observe(path: String): SelfOwnedReceiptMembershipStamp =
        observeOrNull(path) ?: uncertain()

    private fun SelfOwnedReceiptMembershipStamp.desktop(): DesktopStamp =
        (this as? DesktopReceiptStamp)?.value ?: uncertain()

    private fun known(value: Boolean) { if (!value) uncertain() }

    private companion object {
        fun uncertain(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }
}
