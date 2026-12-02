package com.ukkera.pos.security.desktopmasterv2

import com.ukkera.pos.security.AndroidOwnedInstallationWork
import com.ukkera.pos.security.AndroidProvisionerProcessLease
import com.ukkera.pos.security.DesktopEntryKind
import com.ukkera.pos.security.DesktopFiles
import com.ukkera.pos.security.DesktopHandle
import com.ukkera.pos.security.DesktopKeyCustody
import com.ukkera.pos.security.DesktopOriginalOs
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.DesktopSelfOwnedOriginalPlatform
import com.ukkera.pos.security.DesktopStamp
import com.ukkera.pos.security.LocalCompanyFoundingFactsV1
import com.ukkera.pos.security.LocalCompanyHeadLifetimeV1
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.SelfOwnedCompanyFactsV1
import com.ukkera.pos.security.SelfOwnedDesktopProvisionerV2
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeBootSessionV2
import com.ukkera.pos.security.SelfOwnedNativeHistoryClaimResult
import com.ukkera.pos.security.SelfOwnedNativeInstalledTargetBindingV1
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativePlatformV2
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.SelfOwnedNativeSecurityV1
import com.ukkera.pos.security.SelfOwnedProcessPrincipal
import com.ukkera.pos.security.SelfOwnedProvisionerRegistryStoreV2
import com.ukkera.pos.security.selfOwnedFail
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Self-authored (NOT independent) Windows-profile minimal setup & cold-reopen fixture (E3-020 / #240).
 *
 * Drives the real [DesktopSelfOwnedOriginalPlatform], [SelfOwnedDesktopProvisionerV2], and
 * [DesktopSelfOwnedInstallationOwner] under [SelfOwnedNativePlatformV2.WINDOWS] target identity,
 * Windows SID principal, Windows 128-bit file IDs, and Windows boot session transitions:
 * missing-target refusal -> V2 company/head + branch grant -> prepare -> close -> cold reopen ->
 * OS reboot (`nextBoot()`) -> cold reopen -> concurrent BUSY refusal -> single history custody claim.
 * Genuine Windows DPAPI + CNG AES-256-GCM native custody is verified separately on `windows-2025`.
 */
class WindowsMinimalSetupReopenPlatformFixtureTest {
    private val base: Path = Files.createTempDirectory(
        "win-master-setup-reopen",
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
    )
    private val os = WindowsProfileTestOs(base, N.binding(N.windowsIdentity))
    private val facts = SelfOwnedCompanyFactsV1(
        "Synthetic Windows Company",
        "Synthetic Installer",
        "installer.win",
        SelfOwnedKeyProtectionV1.OS_ISOLATED,
    )
    private val founding = LocalCompanyFoundingFactsV1(
        facts,
        "Synthetic Head",
        "head.win",
        LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
        LocalCompanyHeadPurposeV1.entries.toSet(),
    )
    // Use TRAINING_1 so this test never collides with DesktopMasterPlatformV2EndToEndTest (TRAINING_2) or LIVE.
    private val profile = SelfOwnedNativeProfileV1.training(com.ukkera.pos.security.LocalTrainingCompositionSlot.TRAINING_1)

    @AfterTest fun clean() { base.toFile().deleteRecursively() }

    private suspend fun <T> provisioner(block: (SelfOwnedDesktopProvisionerV2) -> T): T {
        val platform = DesktopSelfOwnedOriginalPlatform(os)
        var lease: AndroidProvisionerProcessLease? = null
        var attempts = 0
        while (lease == null && attempts < 200) {
            lease = AndroidProvisionerProcessLease.acquire(profile)
            if (lease == null) {
                attempts++
                kotlinx.coroutines.delay(10L)
            }
        }
        val work = AndroidOwnedInstallationWork(
            checkNotNull(lease) { "Provisioner process lease did not release after previous close" },
            platform.process,
        )
        try {
            val environment = platform.captureEnvironment(work, profile, preparation = true)
            val registry = platform.provisionerRegistry(environment, work)
            registry.openNative()
            try {
                val keys = platform.provisionerKeys(environment, registry, work)
                return block(
                    SelfOwnedDesktopProvisionerV2(
                        environment,
                        registry as SelfOwnedProvisionerRegistryStoreV2,
                        keys,
                        work,
                    ),
                )
            } finally {
                registry.closeNative()
            }
        } finally {
            runBlocking { withTimeout(30_000L) { work.requestClose { }.await() } }
        }
    }

    @Test
    fun windowsProfileMinimalSetupPreparesReopensAfterRebootAndClaimsHistory(): Unit = runBlocking {
        // 1. Existing-only open MUST refuse an absent installation rather than creating empty state.
        val missing = assertIs<SelfOwnedNativeOpenResult.Unresolved>(
            DesktopSelfOwnedInstallationOwner.open(os, profile),
        )
        assertTrue(missing.reason != SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

        // 2. Provision Windows V2 company + head + original branch grant.
        val view = provisioner { p ->
            p.completeNewCompanyAndHead(
                p.prepareNewCompanyAndHead(founding),
                "synthetic-win-installer-pass".toCharArray(),
                "synthetic-win-head-pass-2026".toCharArray(),
            )
        }
        provisioner { p ->
            p.issueOriginalPreparation(
                p.prepareOriginalBranch("Windows Main Branch", view.rootFingerprint),
                "installer.win",
                "synthetic-win-installer-pass".toCharArray(),
            )
        }

        // 3. Prepare Windows original target, close, cold reopen same boot.
        val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.prepare(os, profile),
        )
        assertEquals("Windows Main Branch", prepared.context.materialAtOpen.branchName)
        val digest = prepared.context.materialAtOpen.originalNativeBindingDigest
        prepared.context.close()

        val reopenedSameBoot = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(os, profile),
        )
        assertEquals(digest, reopenedSameBoot.context.materialAtOpen.originalNativeBindingDigest)
        reopenedSameBoot.context.close()

        // 4. Advance Windows boot session and cold reopen; enforce single-owner BUSY and one-shot history claim.
        os.nextBoot()
        val afterBoot = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(os, profile),
        )
        assertEquals(digest, afterBoot.context.materialAtOpen.originalNativeBindingDigest)
        val second = assertIs<SelfOwnedNativeOpenResult.Unresolved>(
            DesktopSelfOwnedInstallationOwner.open(os, profile),
        )
        assertEquals(SelfOwnedInstallationFailureV1.BUSY, second.reason)

        val claimed = assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
            DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(afterBoot.context),
        )
        claimed.custody.snapshotOriginal()
        assertIs<SelfOwnedNativeHistoryClaimResult.Unresolved>(
            DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(afterBoot.context),
        )
    }

    private class WindowsProfileTestFiles(private val hostRoot: Path) : DesktopFiles {
        override val platform: SelfOwnedNativePlatformV2 = SelfOwnedNativePlatformV2.WINDOWS
        override val ownerName: String = N.OWNER_SID
        override val baseDirectory: String = "C:\\ProgramData\\Ukkera"

        private fun resolveHost(winPath: String): Path {
            if (winPath == baseDirectory) return hostRoot
            val prefix = "$baseDirectory\\"
            if (!winPath.startsWith(prefix)) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val rel = winPath.removePrefix(prefix).replace('\\', '/')
            return hostRoot.resolve(rel)
        }

        override fun child(directory: String, name: String): String {
            if (name.isEmpty() || '/' in name || '\\' in name || name == "." || name == "..") {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            return "$directory\\$name"
        }

        override fun observe(path: String): DesktopStamp? {
            val host = resolveHost(path)
            return if (!Files.exists(host, LinkOption.NOFOLLOW_LINKS)) null else stamp(host)
        }

        private fun stamp(host: Path): DesktopStamp {
            val a = Files.readAttributes(
                host,
                "unix:dev,ino,mode,nlink,size,lastModifiedTime,ctime",
                LinkOption.NOFOLLOW_LINKS,
            )
            val mode = a["mode"] as Int
            val kind = when (mode and 0xf000) {
                0x4000 -> DesktopEntryKind.DIRECTORY
                0x8000 -> DesktopEntryKind.FILE
                else -> DesktopEntryKind.OTHER
            }
            val fileId = "%016x%016x".format(a["dev"] as Long, a["ino"] as Long)
            fun nanos(k: String) = (a[k] as FileTime).to(TimeUnit.NANOSECONDS)
            return DesktopStamp(
                volume = N.VOLUME,
                fileId = fileId,
                owner = ownerName,
                kind = kind,
                ownerOnly = (mode and 0x3f) == 0,
                links = (a["nlink"] as Int).toLong(),
                size = a["size"] as Long,
                modified = nanos("lastModifiedTime"),
                changed = nanos("ctime"),
            )
        }

        override fun openDirectory(path: String): DesktopHandle {
            if (observe(path)?.kind != DesktopEntryKind.DIRECTORY) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val host = resolveHost(path)
            return Handle(host, FileChannel.open(host, StandardOpenOption.READ))
        }

        override fun openFile(path: String, write: Boolean): DesktopHandle {
            if (observe(path)?.kind != DesktopEntryKind.FILE) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val host = resolveHost(path)
            val opts = if (write) arrayOf<java.nio.file.OpenOption>(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
            else arrayOf<java.nio.file.OpenOption>(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)
            return Handle(host, FileChannel.open(host, *opts))
        }

        override fun createFile(path: String): DesktopHandle = try {
            val host = resolveHost(path)
            Files.createFile(host, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
            Handle(host, FileChannel.open(host, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS))
        } catch (_: FileAlreadyExistsException) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }

        override fun createDirectory(path: String) {
            try {
                Files.createDirectory(
                    resolveHost(path),
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
                )
            } catch (_: FileAlreadyExistsException) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }

        override fun names(directory: String): List<String> =
            Files.list(resolveHost(directory)).use { s -> s.map { it.fileName.toString() }.toList() }

        override fun remove(path: String) = Files.delete(resolveHost(path))

        override fun rename(from: String, to: String) {
            Files.move(resolveHost(from), resolveHost(to), StandardCopyOption.ATOMIC_MOVE)
        }

        override fun volumeUuid(handle: DesktopHandle): String = N.VOLUME

        private inner class Handle(private val host: Path, private val channel: FileChannel) : DesktopHandle {
            private var lock: FileLock? = null
            override fun stamp(): DesktopStamp = this@WindowsProfileTestFiles.stamp(host)
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                channel.read(ByteBuffer.wrap(buffer, offset, length))
            override fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int =
                channel.read(ByteBuffer.wrap(buffer, offset, length), position)
            override fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int =
                channel.write(ByteBuffer.wrap(bytes, offset, length), position)
            override fun write(bytes: ByteArray, offset: Int, length: Int): Int =
                channel.write(ByteBuffer.wrap(bytes, offset, length))
            override fun rewind() { channel.position(0L) }
            override fun sync() { channel.force(true) }
            override fun tryLockExclusive(): Boolean = try {
                lock = channel.tryLock(); lock != null
            } catch (_: Throwable) { false }
            override fun close() {
                try { lock?.release() } finally { channel.close() }
            }
        }
    }

    private class WindowsProfileTestOs(
        base: Path,
        private val target: SelfOwnedNativeInstalledTargetBindingV1,
    ) : DesktopOriginalOs {
        override val platform: SelfOwnedNativePlatformV2 = SelfOwnedNativePlatformV2.WINDOWS
        override val files: DesktopFiles = WindowsProfileTestFiles(base)
        override val custody: DesktopKeyCustody = SoftwareTestCustody()
        override val keySecurity: SelfOwnedNativeSecurityV1 = SelfOwnedNativeSecurityV1.SOFTWARE
        override val supportedProtections: Set<SelfOwnedKeyProtectionV1> = setOf(SelfOwnedKeyProtectionV1.OS_ISOLATED)
        private val identityStore = MemoryIdentityStore()
        private var boot = 0
        private val elapsedOriginNanos = System.nanoTime()
        private var session: SelfOwnedNativeBootSessionV2 = sessionOf(0)
        fun nextBoot() { session = sessionOf(++boot) }
        private fun sessionOf(n: Int) =
            SelfOwnedNativeBootSessionV2.Windows("%08x-0000-4000-8000-%012x".format(0x8000 + n, n))
        override fun observeInstalledTarget(): SelfOwnedNativeInstalledTargetBindingV1 = target
        override fun observeBootSession(): SelfOwnedNativeBootSessionV2 = session
        override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.WindowsSid(N.OWNER_SID)
        override fun elapsedMillis(): Long = elapsedRealtimeNanos() / 1_000_000L
        override fun elapsedRealtimeNanos(): Long = 10_000_000_000L + (System.nanoTime() - elapsedOriginNanos)
        override fun openSdkIdentityStore(profile: SelfOwnedNativeProfileV1): JvmSecureIdentityStore = identityStore
        override fun info(message: String) {}
        override fun warn(message: String) {}
    }
}
