package com.ukkera.pos.security

import kotlinx.cinterop.ExperimentalForeignApi

/**
 * Isolated simulator-only namespace fixture confined to the testing boundary (#462).
 *
 * Distinct from [IosSelfOwnedOriginalNamespace], non-public, refused on physical `iosArm64`
 * targets, and never accepted by production Room or journal acquisition APIs. Reachable only from
 * `:core:security:iosTest` and downstream `iosTest` suites via test-only `-friend-modules`.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosSimulatorFixtureNamespace private constructor(
    private val lease: IosPrivateNamespaceLease,
) : AutoCloseable {
    val createdThisLifetime: Boolean
        get() = lease.createdThisLifetime

    fun identity(): SelfOwnedIosNamespaceV1 = lease.identity()

    fun bootSession(): SelfOwnedIosBootSessionV1 = lease.bootSession()

    fun databaseDirectoryPath(): String = lease.databaseDirectoryPath()

    fun namespaceRootPath(): String = lease.namespaceRootPath()

    fun readFile(name: String, maximumBytes: Int): ByteArray? = lease.readFile(name, maximumBytes)

    fun replaceFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.replaceFileAtomic(name, bytes, maximumBytes)
    }

    fun deleteFileIfPresent(name: String) {
        lease.deleteFileIfPresent(name)
    }

    fun listFileNames(prefix: String = ""): List<String> = lease.listFileNames(prefix)

    fun createExclusiveFile(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.createExclusiveFile(name, bytes, maximumBytes)
    }

    fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
        lease.readJournalFile(journalScope, name, maximumBytes)

    fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
    }

    fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
    }

    fun listJournalFileNames(journalScope: String, prefix: String = ""): List<String> =
        lease.listJournalFileNames(journalScope, prefix)

    fun deleteJournalFileIfPresent(journalScope: String, name: String) {
        lease.deleteJournalFileIfPresent(journalScope, name)
    }

    fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
        lease.readLegacyRootJournalFile(name, maximumBytes)

    fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
    }

    fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int) {
        lease.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
    }

    fun listLegacyRootJournalFileNames(prefix: String = IosPrivateNamespaceLease.LEGACY_INTENT_ARCHIVE_PREFIX): List<String> =
        lease.listLegacyRootJournalFileNames(prefix)

    fun deleteLegacyRootJournalFileIfPresent(name: String) {
        lease.deleteLegacyRootJournalFileIfPresent(name)
    }

    fun assertContinuity() {
        lease.assertContinuity()
    }

    fun applyAndVerifyDatabaseFileProtection(path: String) {
        lease.applyAndVerifyDatabaseFileProtection(path)
    }

    fun verifyExistingDatabaseFileProtection(path: String) {
        lease.verifyExistingDatabaseFileProtection(path)
    }

    override fun close() {
        lease.close()
    }

    override fun toString(): String = "IosSimulatorFixtureNamespace([REDACTED])"

    companion object {
        fun createNew(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
            baseContainerPath: String,
            bootObserver: () -> IosOriginalBootSession = IosOriginalBootSession::observe,
            requireObservedFileProtection: Boolean = false,
            fileProtectionAdapter: IosFileProtectionAdapter = NsFileManagerFileProtectionAdapter,
        ): IosSimulatorFixtureNamespace {
            check(!iosInstalledIdentityPhysicalDeviceTarget) {
                "iOS simulator namespace fixture is refused on physical iOS targets"
            }
            require(baseContainerPath.isNotBlank()) { "Simulator fixture container path must not be blank" }
            return IosSimulatorFixtureNamespace(
                IosPrivateNamespaceLease.createNew(
                    expectedTarget = expectedTarget,
                    composition = composition,
                    containerBase = baseContainerPath,
                    bootObserver = bootObserver,
                    requireObservedFileProtection = requireObservedFileProtection,
                    fileProtectionAdapter = fileProtectionAdapter,
                ),
            )
        }

        fun openExisting(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            composition: SelfOwnedIosCompositionNamespaceV1,
            baseContainerPath: String,
            bootObserver: () -> IosOriginalBootSession = IosOriginalBootSession::observe,
            requireObservedFileProtection: Boolean = false,
            fileProtectionAdapter: IosFileProtectionAdapter = NsFileManagerFileProtectionAdapter,
        ): IosSimulatorFixtureNamespace {
            check(!iosInstalledIdentityPhysicalDeviceTarget) {
                "iOS simulator namespace fixture is refused on physical iOS targets"
            }
            require(baseContainerPath.isNotBlank()) { "Simulator fixture container path must not be blank" }
            return IosSimulatorFixtureNamespace(
                IosPrivateNamespaceLease.openExisting(
                    expectedTarget = expectedTarget,
                    composition = composition,
                    containerBase = baseContainerPath,
                    bootObserver = bootObserver,
                    requireObservedFileProtection = requireObservedFileProtection,
                    fileProtectionAdapter = fileProtectionAdapter,
                ),
            )
        }
    }
}
