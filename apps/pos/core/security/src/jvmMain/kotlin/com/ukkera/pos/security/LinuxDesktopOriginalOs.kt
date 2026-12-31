package com.ukkera.pos.security

import java.nio.file.Path

/**
 * Linux Master custody: the running user's `0700` XDG data directory (`~/.local/share/ukkera-pos/master`),
 * OS-isolated user vault (`0700`/`0600` AES-256-GCM wrapped keys bound to `/etc/machine-id` + UID),
 * POSIX `O_NOFOLLOW` + `fsync` + `flock` file custody, and the genuine Linux kernel boot session UUID
 * (`/proc/sys/kernel/random/boot_id`).
 */
internal class LinuxDesktopOriginalOs private constructor(
    private val expected: SelfOwnedLinuxServiceIdentityV2,
    private val boot: LinuxOriginalBootSession,
    override val files: DesktopFiles,
) : DesktopOriginalOs {
    override val platform: SelfOwnedNativePlatformV2 = SelfOwnedNativePlatformV2.LINUX
    override val custody: DesktopKeyCustody = LinuxDesktopKeyCustody(LinuxSecureIdentityStore.openMasterCustodyStore())
    override val keySecurity: SelfOwnedNativeSecurityV1 = SelfOwnedNativeSecurityV1.SOFTWARE
    override val supportedProtections: Set<SelfOwnedKeyProtectionV1> = setOf(PROTECTION)

    override fun observeInstalledTarget(): SelfOwnedNativeInstalledTargetBindingV1 =
        when (val actual = LinuxInstalledApplicationIdentity.captureService(expected)) {
            is SelfOwnedInstalledIdentityResultV2.Data -> SelfOwnedNativeInstalledTargetBindingV1(actual.value)
            is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }

    override fun observeBootSession(): SelfOwnedNativeBootSessionV2 {
        boot.elapsedMillis()
        return boot.identity
    }

    override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.LinuxUid(LinuxOriginalNative.effectiveUid())
    override fun elapsedMillis(): Long = boot.elapsedMillis()
    override fun elapsedRealtimeNanos(): Long = boot.elapsedRealtimeNanos()

    override fun openSdkIdentityStore(profile: SelfOwnedNativeProfileV1): dev.p2pkit.core.security.JvmSecureIdentityStore =
        LinuxSecureIdentityStore.openMaster()

    override fun warn(message: String) {
        System.err.println("UkkeraNativeOwner W $message")
        runCatching { com.ukkera.pos.diagnostics.PosDiag.warn("native.owner", "warning", message = message) }
    }

    override fun fatalSync(message: String) {
        runCatching {
            System.err.println("UkkeraNativeOwner F $message")
            System.err.flush()
        }
        runCatching { com.ukkera.pos.diagnostics.PosDiag.fatal("native.owner", "fatal", message = message) }
    }

    override fun toString(): String = "LinuxDesktopOriginalOs([REDACTED])"

    companion object {
        private val PROTECTION = SelfOwnedKeyProtectionV1.OS_ISOLATED

        fun observe(expected: SelfOwnedLinuxServiceIdentityV2): LinuxDesktopOriginalOs {
            LinuxOriginalNative.requireSupported()
            if (LinuxInstalledApplicationIdentity.captureService(expected) !is SelfOwnedInstalledIdentityResultV2.Data) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
            }
            val base = LinuxDesktopFiles.masterDataDirectory()
            return LinuxDesktopOriginalOs(expected, LinuxOriginalBootSession.observe(), LinuxMasterFiles(base.toString()))
        }
    }
}

/** Genuine Linux POSIX descriptor custody over [LinuxOriginalNative]; symlinks are never followed. */
internal class LinuxMasterFiles(override val baseDirectory: String) : DesktopFiles {
    override val platform: SelfOwnedNativePlatformV2 = SelfOwnedNativePlatformV2.LINUX
    override val ownerName: String = LinuxOriginalNative.effectiveUid().toString()

    override fun child(directory: String, name: String): String {
        desktopKnown(name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name)
        return Path.of(directory, name).toString()
    }

    override fun observe(path: String): DesktopStamp? = LinuxOriginalNative.observe(Path.of(path))

    override fun openDirectory(path: String): DesktopHandle = Handle(path, LinuxOriginalNative.openDirectory(Path.of(path)))

    override fun openFile(path: String, write: Boolean): DesktopHandle = Handle(
        path,
        if (write) LinuxOriginalNative.openReadWriteFile(Path.of(path))
        else LinuxOriginalNative.openReadFile(Path.of(path)),
    )

    override fun createFile(path: String): DesktopHandle {
        val fd = LinuxOriginalNative.createExclusiveFile(Path.of(path))
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return Handle(path, fd)
    }

    override fun createDirectory(path: String) {
        desktopKnown(LinuxOriginalNative.mkdir(Path.of(path)))
    }

    override fun names(directory: String): List<String> =
        java.io.File(directory).list()?.asList() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)

    override fun remove(path: String) {
        val stamp = LinuxOriginalNative.observe(Path.of(path))
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (stamp.kind == DesktopEntryKind.DIRECTORY) LinuxOriginalNative.rmdir(Path.of(path))
        else LinuxOriginalNative.unlink(Path.of(path))
    }

    override fun rename(from: String, to: String) = LinuxOriginalNative.rename(Path.of(from), Path.of(to))

    override fun volumeUuid(handle: DesktopHandle): String =
        LinuxOriginalNative.volumeUuidOfFd((handle as Handle).descriptor.fd)

    private inner class Handle(val path: String, internal val descriptor: LinuxOriginalFd) : DesktopHandle {
        override fun stamp(): DesktopStamp {
            LinuxOriginalNative.requireNoExtendedAcl(descriptor.fd)
            return LinuxOriginalNative.observeFd(descriptor.fd)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            LinuxOriginalNative.transfer(descriptor.fd, buffer, offset, length, -1L, write = false)

        override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int {
            desktopKnown(position >= 0)
            return LinuxOriginalNative.transfer(descriptor.fd, buffer, offset, length, position, write = false)
        }

        override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int {
            desktopKnown(position >= 0)
            return LinuxOriginalNative.transfer(descriptor.fd, bytes, offset, length, position, write = true)
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int): Int =
            LinuxOriginalNative.transfer(descriptor.fd, bytes, offset, length, -1L, write = true)

        override fun rewind() = LinuxOriginalNative.rewind(descriptor.fd)
        override fun sync() = LinuxOriginalNative.fsync(descriptor.fd)
        override fun tryLockExclusive(): Boolean = LinuxOriginalNative.flockExclusive(descriptor.fd)
        override fun close() = descriptor.close()
        override fun toString(): String = "LinuxMasterFiles.Handle([REDACTED])"
    }

    override fun toString(): String = "LinuxMasterFiles([REDACTED])"
}
