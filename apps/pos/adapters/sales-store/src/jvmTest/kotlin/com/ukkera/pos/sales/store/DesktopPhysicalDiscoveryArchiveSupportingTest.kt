package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalDomain
import com.ukkera.pos.database.NativeOriginalJournalProvenanceV1
import com.ukkera.pos.database.NativeOriginalStableSettlementIdentity
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import kotlin.test.*

/**
 * Real POSIX filesystem supporting tests for [DesktopPhysicalDiscoveryArchiveFiles] and
 * [LocalPhysicalDiscoveryGenerationSealer]:
 * - Real `0700` directory and `0600` file permissions under `archive/bucket-BBB/`;
 * - Real `CREATE_NEW` + `fsync` archive segments and bucket manifests across generations 0, 1, and 4094;
 * - Exact cleanup of ONLY superseded derived bucket manifest (`s01`) after `s02` commits, preserving
 *   all immutable archive segments and never touching original journal files;
 * - Real reopened O(1) verified point-lookup and fail-closed refusal on corrupt orphan files.
 */
internal class DesktopPhysicalDiscoveryArchiveSupportingTest {
    private class PosixTestAesCipher : PhysicalSpoolCipher {
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val random = SecureRandom()
        override val identity: String = "posix-test-aes256-gcm/v1:${DomainId.random().value}"

        override fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray {
            val nonce = ByteArray(12).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return physicalSpoolEnvelope(nonce, cipher.doFinal(plaintext))
        }

        override fun open(envelope: ByteArray, aad: ByteArray): ByteArray {
            val nonce = physicalSpoolNonce(envelope)
            val ct = envelope.copyOfRange(PHYSICAL_SPOOL_ENVELOPE_BYTES - PHYSICAL_SPOOL_TAG_BYTES, envelope.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(ct)
        }
    }

    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
    private val installationId = DomainId.random()
    private val deviceId = DomainId.random()
    private val assignmentId = DomainId.random()
    private val foundingActorId = DomainId.random()
    private val keyId = DomainId.random()
    private val genesisDigest = sha256("posix-archive-genesis".encodeToByteArray())
    private val authority = AuthorityIdentity(assignmentId, deviceId, Revision(1))
    private val masterBinding = LocalPhysicalCatalogueBinding(
        scope, installationId, deviceId, DomainId.random(), LocalPhysicalSpoolRole.MASTER, keyId)
    private val clientBinding = LocalPhysicalCatalogueBinding(
        scope, installationId, deviceId, DomainId.random(), LocalPhysicalSpoolRole.CLIENT, keyId)

    private fun head(seq: Long): NativeHistoryRecordedHeadV2 = NativeHistoryRecordedHeadV2(
        historySequence = seq,
        historyDigest = sha256("ph-$seq".encodeToByteArray()),
        installationGenesisDigest = genesisDigest,
        commandEpoch = authority.epoch.value,
        commandSequence = seq - 1L,
        commandDigest = sha256("pc-${seq - 1L}".encodeToByteArray()),
        roleCommitment = sha256("pr-$seq".encodeToByteArray()),
        recoveryCommitment = sha256("px-$seq".encodeToByteArray()),
    )

    private fun settledGeneration(generation: Int, baseEventSeq: Long, indexGen: Long): List<LocalPhysicalDiscoverySettledEntry> =
        (0 until 128).map { slot ->
            val cId = DomainId.random()
            val mId = DomainId.random()
            val seq = baseEventSeq + slot
            val id = NativeOriginalStableSettlementIdentity(
                domain = NativeOriginalDomain.RETAIL_PAYMENT_V3,
                scope = scope,
                installationId = installationId,
                installationGenesisDigest = genesisDigest,
                authorityAssignmentId = assignmentId,
                authorityDeviceId = deviceId,
                authorityEpoch = authority.epoch,
                foundingActorId = foundingActorId,
                intentOperationId = OperationId.random(),
                recordingOperationId = OperationId.random(),
                originalSemanticDigest = sha256("psem-${cId.value}".encodeToByteArray()),
                originalBodyDigest = sha256("pbody-${cId.value}".encodeToByteArray()),
                certificateDigest = sha256("pcert-${cId.value}".encodeToByteArray()),
                requirementDigest = sha256("preq-${cId.value}".encodeToByteArray()),
                masterSource = NativeOriginalJournalProvenanceV1.Source(
                    NativeOriginalJournalProvenanceV1.SourceRole.MASTER,
                    installationId, deviceId, masterBinding.catalogueId, keyId, mId, slot,
                    sha256("pmsrc-${mId.value}".encodeToByteArray()),
                    sha256("pmhdr-${mId.value}".encodeToByteArray()),
                    sha256("pmall-${mId.value}".encodeToByteArray()),
                    sha256("pmnat-${mId.value}".encodeToByteArray()),
                ),
                clientSource = NativeOriginalJournalProvenanceV1.Source(
                    NativeOriginalJournalProvenanceV1.SourceRole.CLIENT,
                    installationId, deviceId, clientBinding.catalogueId, keyId, cId, slot,
                    sha256("pcsrc-${cId.value}".encodeToByteArray()),
                    sha256("pchdr-${cId.value}".encodeToByteArray()),
                    sha256("pcall-${cId.value}".encodeToByteArray()),
                    sha256("pcnat-${cId.value}".encodeToByteArray()),
                ),
                originalRuntimeParent = NativeOriginalJournalProvenanceV1.RuntimeParent(
                    JournalSequence(seq - 1L), sha256("pparent-${seq - 1L}".encodeToByteArray())),
                settledEventSequence = seq,
                settledEventDigest = sha256("pev-$seq".encodeToByteArray()),
                retainedJournalHash = sha256("pjhash-${seq - 1L}".encodeToByteArray()),
                retainedCommandSequence = JournalSequence(seq - 1L),
            )
            LocalPhysicalDiscoverySettledEntry(id, generation, generation, indexGen)
        }.sortedBy { it.identity.clientSource.allocationId.value }

    @Test
    fun posixDesktopArchivePersistsSealsCleansOnlySupersededDerivedManifestAndFailsClosedOnCorruptOrphan() {
        val tempRoot = Files.createTempDirectory("ukkera-posix-archive-test-")
        if (windowsPhysicalProfile(tempRoot)) {
            Files.deleteIfExists(tempRoot)
            return
        }
        try {
            val leaf = Files.createDirectory(
                tempRoot.resolve("leaf"),
                PosixFilePermissions.asFileAttribute(DesktopPhysicalDiscoverySlotFiles.DIR_PERMS),
            )
            val ownerName = Files.readAttributes(leaf, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).owner().name
            val cipher = PosixTestAesCipher()
            val pinNamespaceDigest = sha256("ukkera.test.posix-archive-pin-ns/v1".encodeToByteArray())
            val archiveFiles = assertNotNull(
                DesktopPhysicalDiscoveryArchiveFiles.openAtDirectory(leaf, ownerName, cipher, create = true) { })
            val archiveStore = LocalPhysicalDiscoveryArchiveStore(archiveFiles, pinNamespaceDigest)

            val watermark = LocalPhysicalDiscoveryCatalogueWatermark(
                masterMaxGeneration = 4095,
                masterTipRootDigest = sha256("m4095".encodeToByteArray()),
                clientMaxGeneration = 4095,
                clientTipRootDigest = sha256("c4095".encodeToByteArray()),
                masterTipEntriesDigest = sha256("me4095".encodeToByteArray()),
                clientTipEntriesDigest = sha256("ce4095".encodeToByteArray()),
            )
            val gen0Entries = settledGeneration(0, 1_000L, 2L)
            var currentRoot = LocalPhysicalDiscoveryRootV1(
                indexGeneration = 2L,
                scope = scope,
                installationId = installationId,
                installationGenesisDigest = genesisDigest,
                authorityAssignmentId = assignmentId,
                authorityDeviceId = deviceId,
                authorityEpoch = authority.epoch,
                foundingActorId = foundingActorId,
                masterCatalogue = masterBinding,
                clientCatalogue = clientBinding,
                watermark = watermark,
                anchorObservedHead = head(300_000L),
                anchorObservedStateRootDigest = sha256("psr-300000".encodeToByteArray()),
                activeEntries = emptyList(),
                recentSettled = gen0Entries,
                totalSettledCount = 128L,
                sealedSettledGenerationWatermark = -1,
                sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
            )

            // Seal gen 0 into real POSIX bucket-000.
            val seal0 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
                LocalPhysicalDiscoveryGenerationSealer.seal(
                    currentRoot = currentRoot,
                    archive = archiveStore,
                    generation = 0,
                    masterGenerationRootDigest = sha256("pmg0".encodeToByteArray()),
                    clientGenerationRootDigest = sha256("pcg0".encodeToByteArray()),
                    watermark = watermark,
                    onCorruptOrMismatch = { fail("unexpected corrupt") },
                    persistRoot = { next -> currentRoot = next; LocalPhysicalDiscoveryPersistResult.Persisted(next) },
                ),
            )
            val bucket0Dir = archiveFiles.archiveRoot.resolve("bucket-000")
            val seg0Path = bucket0Dir.resolve(LocalPhysicalJournalFormatV2.archiveSegmentFilename(0))
            val man01Path = bucket0Dir.resolve(LocalPhysicalJournalFormatV2.bucketManifestFilename(0, 1))
            assertTrue(Files.isRegularFile(seg0Path, LinkOption.NOFOLLOW_LINKS))
            assertTrue(Files.isRegularFile(man01Path, LinkOption.NOFOLLOW_LINKS))
            assertEquals(
                DesktopPhysicalDiscoverySlotFiles.DIR_PERMS,
                Files.readAttributes(bucket0Dir, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).permissions(),
            )
            assertEquals(
                DesktopPhysicalDiscoverySlotFiles.FILE_PERMS,
                Files.readAttributes(seg0Path, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).permissions(),
            )
            assertEquals(LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES.toLong(), Files.size(seg0Path))

            // Seal gen 1 into bucket-000: s02 created, s01 deleted ONLY after commit, BOTH segments preserved!
            val gen1Entries = settledGeneration(1, 2_000L, 4L)
            currentRoot = seal0.root.withTransition(
                indexGeneration = 4L,
                recentSettled = gen1Entries,
                totalSettledCount = seal0.root.totalSettledCount + 128L,
            )
            val seal1 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
                LocalPhysicalDiscoveryGenerationSealer.seal(
                    currentRoot = currentRoot,
                    archive = archiveStore,
                    generation = 1,
                    masterGenerationRootDigest = sha256("pmg1".encodeToByteArray()),
                    clientGenerationRootDigest = sha256("pcg1".encodeToByteArray()),
                    watermark = watermark,
                    onCorruptOrMismatch = { fail("unexpected corrupt") },
                    persistRoot = { next -> currentRoot = next; LocalPhysicalDiscoveryPersistResult.Persisted(next) },
                ),
            )
            assertTrue(seal1.supersededManifestDeleted)
            val seg1Path = bucket0Dir.resolve(LocalPhysicalJournalFormatV2.archiveSegmentFilename(1))
            val man02Path = bucket0Dir.resolve(LocalPhysicalJournalFormatV2.bucketManifestFilename(0, 2))
            assertTrue(Files.isRegularFile(seg0Path, LinkOption.NOFOLLOW_LINKS))
            assertTrue(Files.isRegularFile(seg1Path, LinkOption.NOFOLLOW_LINKS))
            assertTrue(Files.isRegularFile(man02Path, LinkOption.NOFOLLOW_LINKS))
            assertFalse(Files.exists(man01Path, LinkOption.NOFOLLOW_LINKS))

            // Seal gen 4094 into bucket-063 (>524k allocation addressability on real POSIX filesystem).
            val gen4094Entries = settledGeneration(4094, 250_000L, 6L)
            currentRoot = seal1.root.withTransition(
                indexGeneration = 6L,
                recentSettled = gen4094Entries,
                totalSettledCount = seal1.root.totalSettledCount + 128L,
            )
            val seal4094 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
                LocalPhysicalDiscoveryGenerationSealer.seal(
                    currentRoot = currentRoot,
                    archive = archiveStore,
                    generation = 4094,
                    masterGenerationRootDigest = sha256("pmg4094".encodeToByteArray()),
                    clientGenerationRootDigest = sha256("pcg4094".encodeToByteArray()),
                    watermark = watermark,
                    onCorruptOrMismatch = { fail("unexpected corrupt") },
                    persistRoot = { next -> currentRoot = next; LocalPhysicalDiscoveryPersistResult.Persisted(next) },
                ),
            )

            // Reopen archive files (create = false) and verify O(1) point-lookup on gen 0, gen 1, and gen 4094.
            val reopenedFiles = assertNotNull(
                DesktopPhysicalDiscoveryArchiveFiles.openAtDirectory(leaf, ownerName, cipher, create = false) { })
            val reopenedStore = LocalPhysicalDiscoveryArchiveStore(reopenedFiles, pinNamespaceDigest)
            val found0 = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
                LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
                    seal4094.root, reopenedStore, 0, gen0Entries[17].identity.clientSource.allocationId))
            assertEquals(gen0Entries[17], found0.entry)
            val found1 = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
                LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
                    seal4094.root, reopenedStore, 1, gen1Entries[99].identity.clientSource.allocationId))
            assertEquals(gen1Entries[99], found1.entry)
            val found4094 = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
                LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
                    seal4094.root, reopenedStore, 4094, gen4094Entries[63].identity.clientSource.allocationId))
            assertEquals(gen4094Entries[63], found4094.entry)

            // Plant corrupt orphan file for generation 2 on real disk: seal MUST fail closed without overwriting/deleting it.
            val gen2Entries = settledGeneration(2, 3_000L, 8L)
            currentRoot = seal4094.root.withTransition(
                indexGeneration = 8L,
                recentSettled = gen2Entries,
                totalSettledCount = seal4094.root.totalSettledCount + 128L,
            )
            val corruptOrphanPath = bucket0Dir.resolve(LocalPhysicalJournalFormatV2.archiveSegmentFilename(2))
            val corruptBytes = ByteArray(LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES) { 0x3C.toByte() }
            Files.write(corruptOrphanPath, corruptBytes)
            Files.setPosixFilePermissions(corruptOrphanPath, DesktopPhysicalDiscoverySlotFiles.FILE_PERMS)
            var flagged = false
            val refused = assertIs<LocalPhysicalDiscoverySealResult.Refused>(
                LocalPhysicalDiscoveryGenerationSealer.seal(
                    currentRoot = currentRoot,
                    archive = reopenedStore,
                    generation = 2,
                    masterGenerationRootDigest = sha256("pmg2".encodeToByteArray()),
                    clientGenerationRootDigest = sha256("pcg2".encodeToByteArray()),
                    watermark = watermark,
                    onCorruptOrMismatch = { flagged = true },
                    persistRoot = { next -> currentRoot = next; LocalPhysicalDiscoveryPersistResult.Persisted(next) },
                ),
            )
            assertEquals(LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT, refused.reason)
            assertTrue(flagged)
            assertContentEquals(corruptBytes, Files.readAllBytes(corruptOrphanPath))
            assertFalse(currentRoot.isGenerationSealed(2))
        } finally {
            deleteRecursively(tempRoot)
        }
    }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return
        Files.walk(root).use { stream ->
            stream.sorted(java.util.Comparator.reverseOrder<Path>()).forEach { Files.deleteIfExists(it) }
        }
    }
}
