package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalDomain
import com.ukkera.pos.database.NativeOriginalJournalProvenanceV1
import com.ukkera.pos.database.NativeOriginalStableSettlementIdentity
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import kotlin.test.*

/**
 * Self-authored supporting tests for [LocalPhysicalDiscoveryIndexStore] and
 * [LocalPhysicalDiscoveryIndexCodecV1]:
 * - O(1) cold-reopen single-slot read with mandatory provider-issued ancestry gate (no Boolean/head DTO);
 * - Immutable root lists (caller mutation of input/output lists cannot affect the root);
 * - Real worst-case byte capacity (128 max-length active + 128 max-length settled) and explicit
 *   BOUND_EXCEEDED refusal without corrupting existing state;
 * - Monotonic parity root-pin anti-replay & disjoint pin-namespace binding;
 * - Crash-boundary `{g, g+1}` recovery + tamper no-fallback;
 * - Explicit missing/corrupt/unmatched/watermark-drift/disjointness refusals.
 */
internal class LocalPhysicalDiscoveryIndexSupportingTest {
    private class TestAesCipher : PhysicalSpoolCipher {
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val random = SecureRandom()
        override val identity: String = "test-aes256-gcm/v1:${DomainId.random().value}"

        override fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray {
            val nonce = ByteArray(12).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plaintext)
            return physicalSpoolEnvelope(nonce, ct)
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

    private class ControlledSlotFiles(override val cipher: PhysicalSpoolCipher) : LocalPhysicalDiscoverySlotFiles {
        val slots = mutableMapOf<LocalPhysicalDiscoverySlot, ByteArray>()
        var readCount = 0
        var failNextWrite = false
        private val evenId = LocalPhysicalSpoolNativeIdentity(
            LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
            "dir-id-1", "file-even", "owner-1", cipher.identity)
        private val oddId = LocalPhysicalSpoolNativeIdentity(
            LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
            "dir-id-1", "file-odd", "owner-1", cipher.identity)

        override fun slotIdentity(slot: LocalPhysicalDiscoverySlot): LocalPhysicalSpoolNativeIdentity =
            if (slot == LocalPhysicalDiscoverySlot.EVEN) evenId else oddId

        override fun readSlot(slot: LocalPhysicalDiscoverySlot): ByteArray? {
            readCount++
            return slots[slot]?.copyOf()
        }

        override fun writeAndForceSlot(slot: LocalPhysicalDiscoverySlot, bytes: ByteArray): Boolean {
            if (failNextWrite) { failNextWrite = false; return false }
            slots[slot] = bytes.copyOf()
            return true
        }

        override fun close(): LocalPhysicalSpoolClose = LocalPhysicalSpoolClose.CLOSED
    }

    private class ControlledParityPin(
        namespaceTag: String = "ukkera.test.physical-discovery-pin.v1/ns-1/",
    ) : LocalPhysicalDiscoveryRootPin {
        override val pinNamespaceDigest: PayloadDigest =
            sha256("ukkera.physical.discovery-pin-namespace/v1:$namespaceTag".encodeToByteArray())
        val paritySlots = mutableMapOf<Long, LocalPhysicalDiscoveryPinnedHead>()
        var failNextPin = false
        var failNextDelete = false

        override fun readPins(): List<LocalPhysicalDiscoveryPinnedHead> =
            paritySlots.values.sortedBy { it.generation }

        override fun pinNext(generation: Long, sealedRootDigest: PayloadDigest): Boolean {
            if (failNextPin) { failNextPin = false; return false }
            val key = generation and 1L
            if (paritySlots[key] != null) return false
            paritySlots[key] = LocalPhysicalDiscoveryPinnedHead(generation, sealedRootDigest)
            return true
        }

        override fun deleteSuperseded(generation: Long, sealedRootDigest: PayloadDigest): Boolean {
            if (failNextDelete) { failNextDelete = false; return false }
            val key = generation and 1L
            if (paritySlots[key] != LocalPhysicalDiscoveryPinnedHead(generation, sealedRootDigest)) return false
            paritySlots.remove(key)
            return true
        }
    }

    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
    private val installationId = DomainId.random()
    private val deviceId = DomainId.random()
    private val assignmentId = DomainId.random()
    private val foundingActorId = DomainId.random()
    private val keyId = DomainId.random()
    private val genesisDigest = sha256("genesis-test".encodeToByteArray())
    private val authority = AuthorityIdentity(assignmentId, deviceId, Revision(1))
    private val masterBinding = LocalPhysicalCatalogueBinding(scope, installationId, deviceId, DomainId.random(), LocalPhysicalSpoolRole.MASTER, keyId)
    private val clientBinding = LocalPhysicalCatalogueBinding(scope, installationId, deviceId, DomainId.random(), LocalPhysicalSpoolRole.CLIENT, keyId)
    private val watermark0 = LocalPhysicalDiscoveryCatalogueWatermark(0, sha256("m0".encodeToByteArray()), 0, sha256("c0".encodeToByteArray()))

    private fun head(seq: Long, cmdSeq: Long = seq): NativeHistoryRecordedHeadV2 = NativeHistoryRecordedHeadV2(
        historySequence = seq,
        historyDigest = sha256("hist-$seq".encodeToByteArray()),
        installationGenesisDigest = genesisDigest,
        commandEpoch = authority.epoch.value,
        commandSequence = cmdSeq,
        commandDigest = sha256("cmd-$cmdSeq".encodeToByteArray()),
        roleCommitment = sha256("role-$seq".encodeToByteArray()),
        recoveryCommitment = sha256("rec-$seq".encodeToByteArray()),
    )

    private fun activeEntry(
        clientId: DomainId = DomainId.random(),
        masterId: DomainId = DomainId.random(),
        state: LocalPhysicalDiscoveryActiveState = LocalPhysicalDiscoveryActiveState.PENDING_IMPORT,
        slotIndex: Int = 0,
    ): LocalPhysicalDiscoveryActiveEntry = LocalPhysicalDiscoveryActiveEntry(
        clientAllocationId = clientId,
        masterAllocationId = masterId,
        masterGeneration = 0,
        clientGeneration = 0,
        masterSlotIndex = slotIndex,
        clientSlotIndex = slotIndex,
        requirementDigest = sha256("req-${clientId.value}".encodeToByteArray()),
        state = state,
    )

    private fun stableIdentity(
        clientId: DomainId,
        masterId: DomainId,
        eventSeq: Long = 5L,
        cmdSeq: Long = 4L,
        slotIndex: Int = 0,
        domain: NativeOriginalDomain = NativeOriginalDomain.RETAIL_PAYMENT_V3,
    ): NativeOriginalStableSettlementIdentity = NativeOriginalStableSettlementIdentity(
        domain = domain,
        scope = scope,
        installationId = installationId,
        installationGenesisDigest = genesisDigest,
        authorityAssignmentId = assignmentId,
        authorityDeviceId = deviceId,
        authorityEpoch = authority.epoch,
        foundingActorId = foundingActorId,
        intentOperationId = OperationId.random(),
        recordingOperationId = OperationId.random(),
        originalSemanticDigest = sha256("sem-${clientId.value}".encodeToByteArray()),
        originalBodyDigest = sha256("body-${clientId.value}".encodeToByteArray()),
        certificateDigest = sha256("cert-${clientId.value}".encodeToByteArray()),
        requirementDigest = sha256("req-${clientId.value}".encodeToByteArray()),
        masterSource = NativeOriginalJournalProvenanceV1.Source(
            NativeOriginalJournalProvenanceV1.SourceRole.MASTER,
            installationId, deviceId, masterBinding.catalogueId, keyId, masterId, slotIndex,
            sha256("msrc-${masterId.value}".encodeToByteArray()),
            sha256("mhdr-${masterId.value}".encodeToByteArray()),
            sha256("mall-${masterId.value}".encodeToByteArray()),
            sha256("mnat-${masterId.value}".encodeToByteArray()),
        ),
        clientSource = NativeOriginalJournalProvenanceV1.Source(
            NativeOriginalJournalProvenanceV1.SourceRole.CLIENT,
            installationId, deviceId, clientBinding.catalogueId, keyId, clientId, slotIndex,
            sha256("csrc-${clientId.value}".encodeToByteArray()),
            sha256("chdr-${clientId.value}".encodeToByteArray()),
            sha256("call-${clientId.value}".encodeToByteArray()),
            sha256("cnat-${clientId.value}".encodeToByteArray()),
        ),
        originalRuntimeParent = NativeOriginalJournalProvenanceV1.RuntimeParent(
            JournalSequence(eventSeq - 1L), sha256("parent-${eventSeq - 1L}".encodeToByteArray())),
        settledEventSequence = eventSeq,
        settledEventDigest = sha256("ev-$eventSeq".encodeToByteArray()),
        retainedJournalHash = sha256("jhash-$cmdSeq".encodeToByteArray()),
        retainedCommandSequence = JournalSequence(cmdSeq),
    )

    private fun persistDirectly(
        files: ControlledSlotFiles,
        pin: ControlledParityPin,
        root: LocalPhysicalDiscoveryRootV1,
    ) {
        val slot = LocalPhysicalDiscoverySlot.forGeneration(root.indexGeneration)
        val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
            masterBinding, clientBinding, slot, files.slotIdentity(slot), pin.pinNamespaceDigest)
        val packed = LocalPhysicalDiscoveryIndexCodecV1.packSlot(files.cipher, aad, LocalPhysicalDiscoveryIndexCodecV1.encode(root))
        assertTrue(files.writeAndForceSlot(slot, packed))
        assertTrue(pin.pinNext(root.indexGeneration, root.sealedRootDigest))
    }

    @Test
    fun o1ColdReopenWithholdsSettledResultsUntilProviderIssuedAncestryProofAndEnforcesDisjointPinNamespace() {
        val cipher = TestAesCipher()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin("ukkera.test.physical-discovery-pin.v1/ns-a/")
        val clientId = DomainId.random()
        val masterId = DomainId.random()
        val settled = LocalPhysicalDiscoverySettledEntry(stableIdentity(clientId, masterId, eventSeq = 7L, cmdSeq = 6L), 0, 0, 2L)
        val cut7 = head(7L, 6L)
        val rootDigest7 = sha256("state-root-7".encodeToByteArray())
        val root2 = LocalPhysicalDiscoveryRootV1(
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
            watermark = watermark0,
            anchorObservedHead = cut7,
            anchorObservedStateRootDigest = rootDigest7,
            activeEntries = emptyList(),
            recentSettled = listOf(settled),
            totalSettledCount = 1L,
            sealedSettledGenerationWatermark = -1,
            sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
        )
        persistDirectly(files, pin, root2)
        files.readCount = 0

        // O(1) cold reopen reads exactly 1 pinned A/B slot, enters PendingAncestryVerification,
        // and withholds every positive settled entry until a provider-issued proof is applied.
        val ownerToken = Any()
        val (reopened, load) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0, expectedOwnerToken = ownerToken)
        assertEquals(1, files.readCount)
        assertIs<LocalPhysicalDiscoveryIndexLoad.PendingAncestryVerification>(load)
        val store = assertNotNull(reopened)
        assertTrue(store.needsAncestryVerification)
        assertNull(store.lookupSettledImport(clientId))
        assertNull(store.verifiedRootOrNull())
        val query = assertNotNull(store.buildAncestryQuery())
        assertEquals(cut7, query.anchorObservedHead)
        assertEquals(rootDigest7, query.anchorObservedStateRootDigest)
        assertEquals(listOf(settled.identity), query.settledIdentities)
        // Mutations are refused while cold-reopened settled ancestry is unproven.
        assertEquals(
            LocalPhysicalDiscoveryRefusalReason.SETTLED_ANCESTRY_UNPROVEN,
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                store.recordActiveAllocation(activeEntry(), watermark0)).reason,
        )

        // Different pin namespace bound into AAD cannot decrypt the slot (CORRUPT_CIPHERTEXT).
        val otherPin = ControlledParityPin("ukkera.test.physical-discovery-pin.v1/ns-other/")
        otherPin.pinNext(2L, root2.sealedRootDigest)
        val (wrongNsStore, wrongNsLoad) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, otherPin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertNull(wrongNsStore)
        assertEquals(LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Corrupt>(wrongNsLoad).reason)

        // Desktop pin-namespace exclusivity refuses identical or shared-prefix data-key namespaces.
        val dataKey = "ukkera.desktop-master.physical-journal-key.v1/${DomainId.random().value}/${DomainId.random().value}"
        val samePrefixOtherKey = dataKey.substringBeforeLast('/') + "/" + DomainId.random().value
        val disjointPin = "ukkera.desktop-master.physical-discovery-pin.v1/${DomainId.random().value}/${DomainId.random().value}"
        assertFailsWith<IllegalArgumentException> { DesktopPhysicalDiscoveryRootPin.requireDisjointNamespace(dataKey, dataKey) }
        assertFailsWith<IllegalArgumentException> { DesktopPhysicalDiscoveryRootPin.requireDisjointNamespace(samePrefixOtherKey, dataKey) }
        val (pinPrefix, dataPrefix) = DesktopPhysicalDiscoveryRootPin.requireDisjointNamespace(disjointPin, dataKey)
        assertNotEquals(pinPrefix, dataPrefix)
    }

    @Test
    fun rootListsAreDeeplyImmutableAndFull128ActivePlus128SettledCapacityFitsAndRefuses129th() {
        val activeInput = mutableListOf<LocalPhysicalDiscoveryActiveEntry>()
        val settledInput = mutableListOf<LocalPhysicalDiscoverySettledEntry>()
        val cutMax = head(10_000L, 9_999L)
        val rootDigestMax = sha256("state-root-max".encodeToByteArray())
        repeat(LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES) { idx ->
            activeInput += activeEntry(
                state = if (idx % 2 == 0) LocalPhysicalDiscoveryActiveState.PENDING_IMPORT
                else LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED,
                slotIndex = idx,
            )
        }
        repeat(LocalPhysicalDiscoveryIndexFormatV1.MAX_RECENT_SETTLED_ENTRIES) { idx ->
            val seq = 100L + idx
            settledInput += LocalPhysicalDiscoverySettledEntry(
                identity = stableIdentity(DomainId.random(), DomainId.random(), eventSeq = seq, cmdSeq = seq - 1L, slotIndex = idx),
                masterGeneration = 0,
                clientGeneration = 0,
                recordedAtIndexGeneration = 1_000_000L + idx,
            )
        }
        activeInput.sortBy { it.clientAllocationId.value }
        settledInput.sortBy { it.identity.clientSource.allocationId.value }

        val fullRoot = LocalPhysicalDiscoveryRootV1(
            indexGeneration = 9_999_999L,
            scope = scope,
            installationId = installationId,
            installationGenesisDigest = genesisDigest,
            authorityAssignmentId = assignmentId,
            authorityDeviceId = deviceId,
            authorityEpoch = authority.epoch,
            foundingActorId = foundingActorId,
            masterCatalogue = masterBinding,
            clientCatalogue = clientBinding,
            watermark = watermark0,
            anchorObservedHead = cutMax,
            anchorObservedStateRootDigest = rootDigestMax,
            activeEntries = activeInput,
            recentSettled = settledInput,
            totalSettledCount = 128L,
            sealedSettledGenerationWatermark = -1,
            sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
        )
        // Mutating caller's input lists after construction cannot mutate the root.
        val originalDigest = fullRoot.sealedRootDigest
        activeInput.clear()
        settledInput.clear()
        assertEquals(128, fullRoot.activeEntries.size)
        assertEquals(128, fullRoot.recentSettled.size)
        assertEquals(originalDigest, fullRoot.sealedRootDigest)
        // Returned lists are fresh copies.
        assertNotSame(fullRoot.activeEntries, fullRoot.activeEntries)
        assertNotSame(fullRoot.recentSettled, fullRoot.recentSettled)

        // Full 128-active + 128-settled worst-case payload fits inside MAX_INDEX_PLAINTEXT_BYTES
        // and INDEX_SLOT_BYTES and round-trips bit-for-bit.
        val cipher = TestAesCipher()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin()
        val encoded = LocalPhysicalDiscoveryIndexCodecV1.encode(fullRoot)
        assertTrue(encoded.size <= LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
        val slot = LocalPhysicalDiscoverySlot.forGeneration(fullRoot.indexGeneration)
        val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
            masterBinding, clientBinding, slot, files.slotIdentity(slot), pin.pinNamespaceDigest)
        val packed = LocalPhysicalDiscoveryIndexCodecV1.packSlot(cipher, aad, encoded)
        assertEquals(LocalPhysicalDiscoveryIndexFormatV1.INDEX_SLOT_BYTES, packed.size)
        val decoded = LocalPhysicalDiscoveryIndexCodecV1.decode(LocalPhysicalDiscoveryIndexCodecV1.unpackSlot(cipher, aad, packed))
        assertEquals(fullRoot, decoded)
        assertEquals(fullRoot.sealedRootDigest, decoded.sealedRootDigest)

        // Adding a 129th active entry to a full 128-active store explicitly returns Refused(BOUND_EXCEEDED)
        // without corrupting currentRoot.
        val (store, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val s = assertNotNull(store)
        repeat(LocalPhysicalDiscoveryIndexFormatV1.MAX_ACTIVE_ENTRIES) { idx ->
            assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
                s.recordActiveAllocation(activeEntry(slotIndex = idx), watermark0))
        }
        val genAt128 = s.root.indexGeneration
        val refused = assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
            s.recordActiveAllocation(activeEntry(), watermark0))
        assertEquals(LocalPhysicalDiscoveryRefusalReason.BOUND_EXCEEDED, refused.reason)
        assertEquals(genAt128, s.root.indexGeneration)
        assertEquals(128, s.root.activeEntries.size)

        // NativeOriginalSettledAncestryQuery caps input BEFORE copying/hashing (>128 refused).
        val overCap = (0..128).map { idx ->
            val seq = 200L + idx
            stableIdentity(DomainId.random(), DomainId.random(), eventSeq = seq, cmdSeq = seq - 1L, slotIndex = idx % 128)
        }
        assertFailsWith<IllegalArgumentException> {
            com.ukkera.pos.database.NativeOriginalSettledAncestryQuery(
                scope, installationId, genesisDigest, assignmentId, deviceId, authority.epoch,
                foundingActorId, cutMax, rootDigestMax, overCap)
        }
        assertFailsWith<IllegalArgumentException> {
            com.ukkera.pos.database.NativeOriginalSettledAncestryQuery.settledIdentitiesDigest(overCap)
        }
    }

    @Test
    fun tier2ArchiveSegmentSupportsFull128EntryO1LookupHashChainAndTamperRefusal() {
        val cipher = TestAesCipher()
        val pin = ControlledParityPin("ukkera.test.physical-discovery-pin.v1/archive-ns/")
        var readCount = 0
        val storedSegments = mutableMapOf<Int, ByteArray>()
        val storedManifests = mutableMapOf<Pair<Int, Int>, ByteArray>()
        val archiveFiles = object : LocalPhysicalDiscoveryArchiveFiles {
            override val cipher: PhysicalSpoolCipher = cipher
            override fun segmentIdentity(generation: Int): LocalPhysicalSpoolNativeIdentity =
                LocalPhysicalSpoolNativeIdentity(
                    LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                    "archive-dir-1", "archive-gen-$generation", "owner-1", cipher.identity)
            override fun readSegment(generation: Int): ByteArray? {
                readCount++
                return storedSegments[generation]?.copyOf()
            }
            override fun createAndForceSegment(generation: Int, bytes: ByteArray): LocalPhysicalDiscoveryArchiveCreateOutcome {
                if (generation in storedSegments) return LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS
                storedSegments[generation] = bytes.copyOf()
                return LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED
            }
            override fun bucketManifestIdentity(bucket: Int, sealedCount: Int): LocalPhysicalSpoolNativeIdentity =
                LocalPhysicalSpoolNativeIdentity(
                    LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                    "archive-dir-1", "bucket-$bucket-s$sealedCount", "owner-1", cipher.identity)
            override fun readBucketManifest(bucket: Int, sealedCount: Int): ByteArray? =
                storedManifests[bucket to sealedCount]?.copyOf()
            override fun createAndForceBucketManifest(
                bucket: Int,
                sealedCount: Int,
                bytes: ByteArray,
            ): LocalPhysicalDiscoveryArchiveCreateOutcome {
                if ((bucket to sealedCount) in storedManifests) return LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS
                storedManifests[bucket to sealedCount] = bytes.copyOf()
                return LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED
            }
            override fun deleteSupersededBucketManifest(bucket: Int, supersededSealedCount: Int): Boolean {
                storedManifests.remove(bucket to supersededSealedCount)
                return true
            }
        }
        val entriesGen0 = (0 until 128).map { idx ->
            val seq = 50L + idx
            LocalPhysicalDiscoverySettledEntry(
                identity = stableIdentity(DomainId.random(), DomainId.random(), eventSeq = seq, cmdSeq = seq - 1L, slotIndex = idx),
                masterGeneration = 0,
                clientGeneration = 0,
                recordedAtIndexGeneration = 10L + idx,
            )
        }.sortedBy { it.identity.clientSource.allocationId.value }.toMutableList()
        val targetEntry = entriesGen0[77]
        val seg0 = LocalPhysicalDiscoveryArchiveSegmentV1(
            generation = 0,
            scope = scope,
            installationId = installationId,
            installationGenesisDigest = genesisDigest,
            authorityAssignmentId = assignmentId,
            authorityDeviceId = deviceId,
            authorityEpoch = authority.epoch,
            foundingActorId = foundingActorId,
            masterCatalogue = masterBinding,
            clientCatalogue = clientBinding,
            previousSealedChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
            entries = entriesGen0,
        )
        entriesGen0.clear()
        assertEquals(128, seg0.entries.size)
        assertNotSame(seg0.entries, seg0.entries)

        val archiveStore = LocalPhysicalDiscoveryArchiveStore(archiveFiles, pin.pinNamespaceDigest)
        assertNull(archiveStore.sealGenerationSegment(seg0))
        // Re-sealing an existing immutable generation refuses cleanly (CREATE_NEW semantics).
        assertEquals(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE, archiveStore.sealGenerationSegment(seg0))

        // O(1) point lookup reads exactly 1 segment and recovers the exact settled identity.
        readCount = 0
        val found = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
            archiveStore.lookupSettledInGeneration(
                0, seg0.segmentDigest, scope, installationId, genesisDigest, authority,
                foundingActorId, masterBinding, clientBinding, targetEntry.identity.clientSource.allocationId))
        assertEquals(1, readCount)
        assertEquals(targetEntry, found.entry)
        assertEquals(seg0.segmentDigest, found.segmentDigest)

        // Absent allocation in valid segment returns NotInSegment.
        assertEquals(
            LocalPhysicalDiscoveryArchiveLookupResult.NotInSegment,
            archiveStore.lookupSettledInGeneration(
                0, seg0.segmentDigest, scope, installationId, genesisDigest, authority,
                foundingActorId, masterBinding, clientBinding, DomainId.random()),
        )

        // Wrong expected segment digest refuses with Unmatched(PIN_MISMATCH).
        val wrongDigest = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Unmatched>(
            archiveStore.lookupSettledInGeneration(
                0, sha256("wrong-seg-digest".encodeToByteArray()), scope, installationId, genesisDigest, authority,
                foundingActorId, masterBinding, clientBinding, targetEntry.identity.clientSource.allocationId))
        assertEquals(LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH, wrongDigest.reason)

        // Missing generation returns Missing(MISSING_INDEX).
        val missing = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Missing>(
            archiveStore.lookupSettledInGeneration(
                1, seg0.segmentDigest, scope, installationId, genesisDigest, authority,
                foundingActorId, masterBinding, clientBinding, targetEntry.identity.clientSource.allocationId))
        assertEquals(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX, missing.reason)

        // Tampered segment ciphertext fails closed with Corrupt(CORRUPT_CIPHERTEXT).
        storedSegments[0]!![64] = (storedSegments[0]!![64].toInt() xor 0xFF).toByte()
        val tampered = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Corrupt>(
            archiveStore.lookupSettledInGeneration(
                0, seg0.segmentDigest, scope, installationId, genesisDigest, authority,
                foundingActorId, masterBinding, clientBinding, targetEntry.identity.clientSource.allocationId))
        assertEquals(LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT, tampered.reason)
    }

    @Test
    fun dataKeyCiphertextReplayIsDefeatedByMonotonicParityPin() {
        val cipher = TestAesCipher()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin()
        val (store1, created) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(created)
        val snapshotGen1SlotOdd = files.slots[LocalPhysicalDiscoverySlot.ODD]!!.copyOf()
        val s = assertNotNull(store1)
        // Advance to gen 2 (EVEN) and gen 3 (ODD), overwriting ODD with gen 3.
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(s.recordActiveAllocation(activeEntry(), watermark0))
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(s.recordActiveAllocation(activeEntry(), watermark0))
        assertEquals(3L, s.root.indexGeneration)
        // Attacker replays validly-sealed gen 1 ciphertext into ODD slot while parity pin holds gen 3.
        files.slots[LocalPhysicalDiscoverySlot.ODD] = snapshotGen1SlotOdd
        val (reopened, load) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertNull(reopened)
        assertEquals(LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Unmatched>(load).reason)
    }

    @Test
    fun crashBetweenPinNextAndDeleteSupersededRecoversHigherGenAndRefusesFallbackOnTamper() {
        val cipher = TestAesCipher()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin()
        val (store1, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val s = assertNotNull(store1)
        // Crash right after pinNext(gen=2) before deleteSuperseded(gen=1): both parity slots {1, 2} remain.
        pin.failNextDelete = true
        val entry = activeEntry()
        assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(s.recordActiveAllocation(entry, watermark0))
        assertEquals(listOf(1L, 2L), pin.readPins().map { it.generation })

        // Cold reopen verifies gen 2, cleans up superseded gen 1 pin, and recovers entry.
        val (recovered, load) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load)
        assertEquals(2L, assertNotNull(recovered).root.indexGeneration)
        assertEquals(entry, recovered.lookupActive(entry.clientAllocationId))
        assertEquals(listOf(2L), pin.readPins().map { it.generation })

        // Now crash at {2, 3} AND corrupt gen 3 slot: reopen MUST refuse (Corrupt), NEVER silently fall back to gen 2.
        pin.failNextDelete = true
        assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(recovered.recordActiveAllocation(activeEntry(), watermark0))
        assertEquals(listOf(2L, 3L), pin.readPins().map { it.generation })
        files.slots[LocalPhysicalDiscoverySlot.ODD]!![100] =
            (files.slots[LocalPhysicalDiscoverySlot.ODD]!![100].toInt() xor 0xFF).toByte()
        val (tampered, tamperedLoad) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertNull(tampered)
        assertEquals(LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Corrupt>(tamperedLoad).reason)
    }

    @Test
    fun missingCorruptUnmatchedWatermarkAndDisjointnessFailClosedExplicitly() {
        val cipher = TestAesCipher()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin()

        // Missing pin -> Missing(MISSING_ROOT_PIN)
        val (_, missingPin) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertEquals(LocalPhysicalDiscoveryRefusalReason.MISSING_ROOT_PIN,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Missing>(missingPin).reason)

        // Pin present, missing file -> Missing(MISSING_INDEX)
        pin.pinNext(1L, sha256("missing".encodeToByteArray()))
        val (_, missingFile) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertEquals(LocalPhysicalDiscoveryRefusalReason.MISSING_INDEX,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Missing>(missingFile).reason)

        // Wrong catalogue watermark on reopen (same-gen tip drift OR unindexed next-gen drift) -> Unmatched
        val files2 = ControlledSlotFiles(cipher)
        val pin2 = ControlledParityPin()
        LocalPhysicalDiscoveryIndexStore.createInitial(
            files2, pin2, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val differentTip = watermark0.copy(clientTipRootDigest = sha256("different-tip".encodeToByteArray()))
        val (_, wrongWatermark) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files2, pin2, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, differentTip)
        assertEquals(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Unmatched>(wrongWatermark).reason)
        val aheadGen = watermark0.copy(clientMaxGeneration = 1, clientTipRootDigest = sha256("gen1-tip".encodeToByteArray()))
        val (_, unindexedGen) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files2, pin2, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, aheadGen)
        assertEquals(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Unmatched>(unindexedGen).reason)

        // Overlapping active + settled IDs rejected by root invariants.
        val sharedClient = DomainId.random()
        val sharedMaster = DomainId.random()
        val settled = LocalPhysicalDiscoverySettledEntry(stableIdentity(sharedClient, sharedMaster), 0, 0, 1L)
        assertFailsWith<IllegalArgumentException> {
            LocalPhysicalDiscoveryRootV1(
                indexGeneration = 1L,
                scope = scope,
                installationId = installationId,
                installationGenesisDigest = genesisDigest,
                authorityAssignmentId = assignmentId,
                authorityDeviceId = deviceId,
                authorityEpoch = authority.epoch,
                foundingActorId = foundingActorId,
                masterCatalogue = masterBinding,
                clientCatalogue = clientBinding,
                watermark = watermark0,
                anchorObservedHead = head(5L, 4L),
                anchorObservedStateRootDigest = sha256("r5".encodeToByteArray()),
                activeEntries = listOf(activeEntry(sharedClient, sharedMaster)),
                recentSettled = listOf(settled),
                totalSettledCount = 1L,
                sealedSettledGenerationWatermark = -1,
                sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
            )
        }
    }

    private class ControlledArchiveFiles(
        override val cipher: PhysicalSpoolCipher,
        val opsLog: MutableList<String>,
    ) : LocalPhysicalDiscoveryArchiveFiles {
        val segments = mutableMapOf<Int, ByteArray>()
        val manifests = mutableMapOf<Pair<Int, Int>, ByteArray>()
        var segmentReads = 0
        var manifestReads = 0
        var failNextSegmentCreate = false
        var failNextManifestCreate = false
        var failNextManifestDelete = false

        override fun segmentIdentity(generation: Int): LocalPhysicalSpoolNativeIdentity =
            LocalPhysicalSpoolNativeIdentity(
                LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                "archive-dir-1",
                "${LocalPhysicalJournalFormatV2.bucketDirName(LocalPhysicalJournalFormatV2.bucketOf(generation))}/${LocalPhysicalJournalFormatV2.archiveSegmentFilename(generation)}",
                "owner-1",
                cipher.identity,
            )

        override fun readSegment(generation: Int): ByteArray? {
            segmentReads++
            return segments[generation]?.copyOf()
        }

        override fun createAndForceSegment(generation: Int, bytes: ByteArray): LocalPhysicalDiscoveryArchiveCreateOutcome {
            opsLog += "CREATE_SEGMENT:$generation"
            if (failNextSegmentCreate) { failNextSegmentCreate = false; return LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED }
            if (generation in segments) return LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS
            segments[generation] = bytes.copyOf()
            return LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED
        }

        override fun bucketManifestIdentity(bucket: Int, sealedCount: Int): LocalPhysicalSpoolNativeIdentity =
            LocalPhysicalSpoolNativeIdentity(
                LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                "archive-dir-1",
                "${LocalPhysicalJournalFormatV2.bucketDirName(bucket)}/${LocalPhysicalJournalFormatV2.bucketManifestFilename(bucket, sealedCount)}",
                "owner-1",
                cipher.identity,
            )

        override fun readBucketManifest(bucket: Int, sealedCount: Int): ByteArray? {
            manifestReads++
            return manifests[bucket to sealedCount]?.copyOf()
        }

        override fun createAndForceBucketManifest(
            bucket: Int,
            sealedCount: Int,
            bytes: ByteArray,
        ): LocalPhysicalDiscoveryArchiveCreateOutcome {
            opsLog += "CREATE_MANIFEST:$bucket:$sealedCount"
            if (failNextManifestCreate) { failNextManifestCreate = false; return LocalPhysicalDiscoveryArchiveCreateOutcome.FAILED }
            if ((bucket to sealedCount) in manifests) return LocalPhysicalDiscoveryArchiveCreateOutcome.ALREADY_EXISTS
            manifests[bucket to sealedCount] = bytes.copyOf()
            return LocalPhysicalDiscoveryArchiveCreateOutcome.CREATED
        }

        override fun deleteSupersededBucketManifest(bucket: Int, supersededSealedCount: Int): Boolean {
            opsLog += "DELETE_MANIFEST:$bucket:$supersededSealedCount"
            if (failNextManifestDelete) { failNextManifestDelete = false; return false }
            manifests.remove(bucket to supersededSealedCount)
            return true
        }
    }

    private fun buildSettledForGeneration(
        generation: Int,
        slotRange: IntRange,
        baseEventSeq: Long,
        indexGen: Long,
    ): List<LocalPhysicalDiscoverySettledEntry> = slotRange.map { slot ->
        val seq = baseEventSeq + slot
        LocalPhysicalDiscoverySettledEntry(
            identity = stableIdentity(DomainId.random(), DomainId.random(), eventSeq = seq, cmdSeq = seq - 1L, slotIndex = slot),
            masterGeneration = generation,
            clientGeneration = generation,
            recordedAtIndexGeneration = indexGen,
        )
    }.sortedBy { it.identity.clientSource.allocationId.value }

    @Test
    fun archiveBeforeRootSealEnforcesCommitOrderMixedUnsealableOutOfOrderAndBeyond100kLookup() {
        val cipher = TestAesCipher()
        val opsLog = mutableListOf<String>()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin("ukkera.test.physical-discovery-pin.v1/archive-commit-order/")
        val archiveFiles = ControlledArchiveFiles(cipher, opsLog)
        val archiveStore = LocalPhysicalDiscoveryArchiveStore(archiveFiles, pin.pinNamespaceDigest)

        // Generation 0: mixed closed generation (126 settled RETAIL_PAYMENT_V3 + 1 UNKNOWN_UNRESOLVED + 1 RETAIL_REFUND_V3).
        val settledGen0 = buildSettledForGeneration(0, 0..125, baseEventSeq = 100L, indexGen = 2L)
        val unknownGen0 = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = DomainId.random(),
            masterAllocationId = DomainId.random(),
            masterGeneration = 0,
            clientGeneration = 0,
            masterSlotIndex = 126,
            clientSlotIndex = 126,
            requirementDigest = sha256("req-unknown-126".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED,
            allocationKind = LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_V3,
        )
        val refundGen0 = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = DomainId.random(),
            masterAllocationId = DomainId.random(),
            masterGeneration = 0,
            clientGeneration = 0,
            masterSlotIndex = 127,
            clientSlotIndex = 127,
            requirementDigest = sha256("req-refund-127".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.PENDING_IMPORT,
            allocationKind = LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_V3,
        )
        val watermarkGen3 = LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = 3,
            masterTipRootDigest = sha256("m3".encodeToByteArray()),
            clientMaxGeneration = 3,
            clientTipRootDigest = sha256("c3".encodeToByteArray()),
            masterTipEntriesDigest = sha256("me3".encodeToByteArray()),
            clientTipEntriesDigest = sha256("ce3".encodeToByteArray()),
        )
        val cut500 = head(500L, 499L)
        val stateRoot500 = sha256("state-root-500".encodeToByteArray())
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
            watermark = watermarkGen3,
            anchorObservedHead = cut500,
            anchorObservedStateRootDigest = stateRoot500,
            activeEntries = listOf(unknownGen0, refundGen0).sortedBy { it.clientAllocationId.value },
            recentSettled = settledGen0,
            totalSettledCount = 126L,
            sealedSettledGenerationWatermark = -1,
            sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
        )
        persistDirectly(files, pin, currentRoot)

        fun persistNext(next: LocalPhysicalDiscoveryRootV1): LocalPhysicalDiscoveryPersistResult {
            val prev = currentRoot
            val nextSlot = LocalPhysicalDiscoverySlot.forGeneration(next.indexGeneration)
            val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
                next.masterCatalogue, next.clientCatalogue, nextSlot, files.slotIdentity(nextSlot), pin.pinNamespaceDigest)
            val packed = LocalPhysicalDiscoveryIndexCodecV1.packSlot(cipher, aad, LocalPhysicalDiscoveryIndexCodecV1.encode(next))
            opsLog += "WRITE_ROOT_SLOT:${next.indexGeneration}"
            if (!files.writeAndForceSlot(nextSlot, packed)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            opsLog += "PIN_NEXT:${next.indexGeneration}"
            if (!pin.pinNext(next.indexGeneration, next.sealedRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            opsLog += "DELETE_SUPERSEDED_PIN:${prev.indexGeneration}"
            if (!pin.deleteSuperseded(prev.indexGeneration, prev.sealedRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            currentRoot = next
            return LocalPhysicalDiscoveryPersistResult.Persisted(next)
        }

        // Seal mixed generation 0: archive segment + bucket manifest MUST precede root slot & pin.
        val seal0 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 0,
                masterGenerationRootDigest = sha256("mg0".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg0".encodeToByteArray()),
                watermark = watermarkGen3,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertEquals(
            listOf("CREATE_SEGMENT:0", "CREATE_MANIFEST:0:1", "WRITE_ROOT_SLOT:3", "PIN_NEXT:3", "DELETE_SUPERSEDED_PIN:2"),
            opsLog,
        )
        assertFalse(seal0.supersededManifestDeleted)
        assertEquals(0, seal0.root.sealedSettledGenerationWatermark)
        assertTrue(seal0.root.isGenerationSealed(0))
        assertTrue(seal0.root.recentSettled.isEmpty())
        assertEquals(2, seal0.root.activeEntries.size)
        assertTrue(unknownGen0 in seal0.root.activeEntries)
        assertTrue(refundGen0 in seal0.root.activeEntries)
        assertEquals(2, seal0.segment.retainedActiveSlots.size)
        assertEquals(126, seal0.segment.entries.size)

        // O(1) lookup of archived gen 0 entry reads exactly 1 bucket manifest + 1 archive segment.
        archiveFiles.manifestReads = 0
        archiveFiles.segmentReads = 0
        val target0 = settledGen0[42]
        val found0 = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
            LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
                seal0.root, archiveStore, 0, target0.identity.clientSource.allocationId),
        )
        assertEquals(1, archiveFiles.manifestReads)
        assertEquals(1, archiveFiles.segmentReads)
        assertEquals(target0, found0.entry)

        // Out-of-order sealing: gen 1 still has 1 PENDING_IMPORT retail payment -> gen 1 refuses,
        // while closed gen 2 (128 settled) seals cleanly into bit 2 and deletes superseded manifest s01 ONLY AFTER commit!
        val pendingGen1 = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = DomainId.random(),
            masterAllocationId = DomainId.random(),
            masterGeneration = 1,
            clientGeneration = 1,
            masterSlotIndex = 127,
            clientSlotIndex = 127,
            requirementDigest = sha256("req-pending-gen1".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.PENDING_IMPORT,
            allocationKind = LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_V3,
        )
        val settledGen2 = buildSettledForGeneration(2, 0..127, baseEventSeq = 250L, indexGen = 4L)
        currentRoot = seal0.root.withTransition(
            indexGeneration = 4L,
            activeEntries = (seal0.root.activeEntries + pendingGen1).sortedBy { it.clientAllocationId.value },
            recentSettled = settledGen2,
            totalSettledCount = seal0.root.totalSettledCount + 128L,
        )
        // Re-pin root gen 4 cleanly for test progression.
        pin.paritySlots.clear()
        persistDirectly(files, pin, currentRoot)

        // Gen 1 cannot seal while it has a PENDING_IMPORT retail payment (and no 128 settled).
        val refusedGen1 = assertIs<LocalPhysicalDiscoverySealResult.Refused>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 1,
                masterGenerationRootDigest = sha256("mg1".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg1".encodeToByteArray()),
                watermark = watermarkGen3,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertEquals(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE, refusedGen1.reason)

        opsLog.clear()
        val seal2 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 2,
                masterGenerationRootDigest = sha256("mg2".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg2".encodeToByteArray()),
                watermark = watermarkGen3,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertEquals(
            listOf(
                "CREATE_SEGMENT:2",
                "CREATE_MANIFEST:0:2",
                "WRITE_ROOT_SLOT:5",
                "PIN_NEXT:5",
                "DELETE_SUPERSEDED_PIN:4",
                "DELETE_MANIFEST:0:1",
            ),
            opsLog,
        )
        assertTrue(seal2.supersededManifestDeleted)
        // Prefix watermark remains 0 (gen 1 not yet sealed), while bit 2 is set and both segments 0 & 2 remain intact!
        assertEquals(0, seal2.root.sealedSettledGenerationWatermark)
        assertTrue(seal2.root.isGenerationSealed(0))
        assertFalse(seal2.root.isGenerationSealed(1))
        assertTrue(seal2.root.isGenerationSealed(2))
        assertTrue(0 in archiveFiles.segments && 2 in archiveFiles.segments)
        assertFalse((0 to 1) in archiveFiles.manifests)
        assertTrue((0 to 2) in archiveFiles.manifests)

        // Beyond 100k addressing: generation 4094 (bucket 63, allocation > 524,000) seals & point-rehydrates in O(1)!
        val watermark4095 = LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = 4095,
            masterTipRootDigest = sha256("m4095".encodeToByteArray()),
            clientMaxGeneration = 4095,
            clientTipRootDigest = sha256("c4095".encodeToByteArray()),
            masterTipEntriesDigest = sha256("me4095".encodeToByteArray()),
            clientTipEntriesDigest = sha256("ce4095".encodeToByteArray()),
        )
        val settledGen4094 = buildSettledForGeneration(4094, 0..127, baseEventSeq = 200_000L, indexGen = 6L)
        val cutHigh = head(300_000L, 299_999L)
        currentRoot = seal2.root.withTransition(
            indexGeneration = 6L,
            watermark = watermark4095,
            anchorObservedHead = cutHigh,
            anchorObservedStateRootDigest = sha256("state-root-high".encodeToByteArray()),
            recentSettled = settledGen4094,
            totalSettledCount = seal2.root.totalSettledCount + 128L,
        )
        pin.paritySlots.clear()
        persistDirectly(files, pin, currentRoot)

        val seal4094 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 4094,
                masterGenerationRootDigest = sha256("mg4094".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg4094".encodeToByteArray()),
                watermark = watermark4095,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertTrue(seal4094.root.isGenerationSealed(4094))
        assertTrue(63 in seal4094.root.sealedBucketDigests)
        // Full bit-for-bit AEAD + codec round-trip at >524k allocation range.
        val encodedHigh = LocalPhysicalDiscoveryIndexCodecV1.encode(seal4094.root)
        assertEquals(seal4094.root, LocalPhysicalDiscoveryIndexCodecV1.decode(encodedHigh))
        archiveFiles.manifestReads = 0
        archiveFiles.segmentReads = 0
        val target4094 = settledGen4094[111]
        val found4094 = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
            LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
                seal4094.root, archiveStore, 4094, target4094.identity.clientSource.allocationId),
        )
        assertEquals(1, archiveFiles.manifestReads)
        assertEquals(1, archiveFiles.segmentReads)
        assertEquals(target4094, found4094.entry)
    }

    @Test
    fun archiveBeforeRootCrashBoundariesRetainLastAcceptedStateVerifyOrphansAndFailClosedOnTamper() {
        val cipher = TestAesCipher()
        val opsLog = mutableListOf<String>()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin("ukkera.test.physical-discovery-pin.v1/crash-boundaries/")
        val archiveFiles = ControlledArchiveFiles(cipher, opsLog)
        val archiveStore = LocalPhysicalDiscoveryArchiveStore(archiveFiles, pin.pinNamespaceDigest)
        val watermarkGen2 = LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = 2,
            masterTipRootDigest = sha256("m2".encodeToByteArray()),
            clientMaxGeneration = 2,
            clientTipRootDigest = sha256("c2".encodeToByteArray()),
            masterTipEntriesDigest = sha256("me2".encodeToByteArray()),
            clientTipEntriesDigest = sha256("ce2".encodeToByteArray()),
        )
        val settledGen0 = buildSettledForGeneration(0, 0..127, baseEventSeq = 100L, indexGen = 2L)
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
            watermark = watermarkGen2,
            anchorObservedHead = head(400L, 399L),
            anchorObservedStateRootDigest = sha256("sr-400".encodeToByteArray()),
            activeEntries = emptyList(),
            recentSettled = settledGen0,
            totalSettledCount = 128L,
            sealedSettledGenerationWatermark = -1,
            sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
        )
        persistDirectly(files, pin, currentRoot)

        fun persistNext(next: LocalPhysicalDiscoveryRootV1): LocalPhysicalDiscoveryPersistResult {
            val prev = currentRoot
            val nextSlot = LocalPhysicalDiscoverySlot.forGeneration(next.indexGeneration)
            val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
                next.masterCatalogue, next.clientCatalogue, nextSlot, files.slotIdentity(nextSlot), pin.pinNamespaceDigest)
            val packed = LocalPhysicalDiscoveryIndexCodecV1.packSlot(cipher, aad, LocalPhysicalDiscoveryIndexCodecV1.encode(next))
            if (!files.writeAndForceSlot(nextSlot, packed)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            if (!pin.pinNext(next.indexGeneration, next.sealedRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            if (!pin.deleteSuperseded(prev.indexGeneration, prev.sealedRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            currentRoot = next
            return LocalPhysicalDiscoveryPersistResult.Persisted(next)
        }

        // 1) Crash after archive segment 0 written (manifest write fails): pre-seal root & pin intact.
        archiveFiles.failNextManifestCreate = true
        val crash1 = assertIs<LocalPhysicalDiscoverySealResult.Refused>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot, archiveStore, 0, sha256("mg0".encodeToByteArray()), sha256("cg0".encodeToByteArray()),
                watermarkGen2, { fail("unexpected corrupt") }, ::persistNext),
        )
        assertEquals(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE, crash1.reason)
        assertTrue(0 in archiveFiles.segments)
        assertFalse((0 to 1) in archiveFiles.manifests)
        assertEquals(2L, currentRoot.indexGeneration)
        assertEquals(128, currentRoot.recentSettled.size)
        assertFalse(currentRoot.isGenerationSealed(0))

        // 2) Crash after manifest s01 written (A/B slot write fails): orphan segment 0 verified
        //    idempotently, manifest s01 written, pre-seal root & pin STILL intact.
        files.failNextWrite = true
        val crash2 = assertIs<LocalPhysicalDiscoverySealResult.Refused>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot, archiveStore, 0, sha256("mg0".encodeToByteArray()), sha256("cg0".encodeToByteArray()),
                watermarkGen2, { fail("unexpected corrupt") }, ::persistNext),
        )
        assertEquals(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE, crash2.reason)
        assertTrue((0 to 1) in archiveFiles.manifests)
        assertEquals(2L, currentRoot.indexGeneration)
        assertEquals(listOf(2L), pin.readPins().map { it.generation })

        // 3) Retry with both authentic orphans present succeeds idempotently and commits gen 3.
        val recoveredSeal0 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot, archiveStore, 0, sha256("mg0".encodeToByteArray()), sha256("cg0".encodeToByteArray()),
                watermarkGen2, { fail("unexpected corrupt") }, ::persistNext),
        )
        assertEquals(3L, recoveredSeal0.root.indexGeneration)
        assertTrue(recoveredSeal0.root.isGenerationSealed(0))
        assertTrue(recoveredSeal0.root.recentSettled.isEmpty())

        // 4) Corrupt orphan segment 1 on disk MUST fail closed without overwriting or deleting it.
        val settledGen1 = buildSettledForGeneration(1, 0..127, baseEventSeq = 250L, indexGen = 4L)
        currentRoot = recoveredSeal0.root.withTransition(
            indexGeneration = 4L,
            recentSettled = settledGen1,
            totalSettledCount = recoveredSeal0.root.totalSettledCount + 128L,
        )
        pin.paritySlots.clear()
        persistDirectly(files, pin, currentRoot)
        val corruptBytes = ByteArray(LocalPhysicalDiscoveryArchiveFormatV1.ARCHIVE_SLOT_BYTES) { 0x5A.toByte() }
        archiveFiles.segments[1] = corruptBytes.copyOf()
        var corruptFlagged = false
        val refusedCorrupt = assertIs<LocalPhysicalDiscoverySealResult.Refused>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot, archiveStore, 1, sha256("mg1".encodeToByteArray()), sha256("cg1".encodeToByteArray()),
                watermarkGen2, { corruptFlagged = true }, ::persistNext),
        )
        assertEquals(LocalPhysicalDiscoveryRefusalReason.CORRUPT_CIPHERTEXT, refusedCorrupt.reason)
        assertTrue(corruptFlagged)
        assertContentEquals(corruptBytes, archiveFiles.segments[1])
        assertEquals(4L, currentRoot.indexGeneration)
        assertFalse(currentRoot.isGenerationSealed(1))

        // 5) Failure in deleteSupersededBucketManifest AFTER commit leaves committed root durable.
        archiveFiles.segments.remove(1)
        archiveFiles.failNextManifestDelete = true
        val seal1 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot, archiveStore, 1, sha256("mg1".encodeToByteArray()), sha256("cg1".encodeToByteArray()),
                watermarkGen2, { fail("unexpected corrupt") }, ::persistNext),
        )
        assertFalse(seal1.supersededManifestDeleted)
        assertEquals(5L, seal1.root.indexGeneration)
        assertTrue(seal1.root.isGenerationSealed(1))
        assertEquals(1, seal1.root.sealedSettledGenerationWatermark)
    }

    @Test
    fun authoritativeAllocationCannotAdoptAnUnindexedCatalogueCut() {
        val files = ControlledSlotFiles(TestAesCipher())
        val pin = ControlledParityPin()
        val (opened, created) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(created)
        val store = assertNotNull(opened)
        try {
            val entry = activeEntry(state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START, slotIndex = 0)
            val landed = watermark0.copy(clientTipEntriesDigest = sha256("client append".encodeToByteArray()))
            val unrelated = watermark0.copy(masterTipEntriesDigest = sha256("unindexed append".encodeToByteArray()))
            val before = assertNotNull(store.verifiedRootOrNull())
            fun requireRefusal(result: LocalPhysicalDiscoveryPersistResult, unchanged: LocalPhysicalDiscoveryRootV1) {
                assertEquals(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH,
                    assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(result).reason)
                assertEquals(unchanged, store.verifiedRootOrNull())
                assertEquals(unchanged.indexGeneration, pin.readPins().single().generation)
            }
            requireRefusal(store.recordActiveAllocation(entry, landed, unrelated), before)
            val append = assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
                store.recordActiveAllocation(entry, landed, watermark0)).root
            val pending = entry.copy(state = LocalPhysicalDiscoveryActiveState.PENDING_IMPORT)
            requireRefusal(store.recordActiveAllocation(pending, unrelated, landed), append)
            assertEquals(landed, assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
                store.recordActiveAllocation(pending, landed, landed)).root.watermark)
        } finally {
            store.close()
        }
    }

    @Test
    fun pairedAppendReservationSurvivesReopenAndOnlyItsExactPairCanAdvance() {
        val files = ControlledSlotFiles(TestAesCipher())
        val pin = ControlledParityPin()
        val entry = activeEntry(state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START)
        val reservation = LocalPhysicalDiscoveryPendingAppendV1(
            OperationId(DomainId.random().value), entry.requirementDigest, entry.masterAllocationId, entry.clientAllocationId,
            entry.masterSlotIndex, sha256("prior master vacancy".encodeToByteArray()),
            entry.clientSlotIndex, sha256("prior client vacancy".encodeToByteArray()), entry.allocationKind,
        )
        val (created, initial) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(initial)
        val store = assertNotNull(created)
        val pending = assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
            store.reserveAppend(reservation, watermark0)).root
        assertEquals(emptyList(), pending.activeEntries)
        assertEquals(reservation, pending.pendingAppend)
        store.close()
        val (reopened, load) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        assertEquals(pending, assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load).root)
        val resumed = assertNotNull(reopened)
        try {
            val landed = watermark0.copy(masterTipEntriesDigest = sha256("landed master receipt".encodeToByteArray()),
                clientTipEntriesDigest = sha256("landed client receipt".encodeToByteArray()))
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(resumed.recordActiveAllocation(entry, landed))
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                resumed.recordActiveAllocation(entry.copy(clientSlotIndex = 1), landed, watermark0, reservation))
            assertEquals(pending, resumed.root)
            val active = assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
                resumed.recordActiveAllocation(entry, landed, watermark0, reservation)).root
            assertNull(active.pendingAppend)
            assertEquals(listOf(entry), active.activeEntries)
            assertEquals(landed, active.watermark)
            assertEquals(active.indexGeneration, pin.readPins().single().generation)
        } finally {
            resumed.close()
        }
    }

    @Test
    fun coldPairedRecoveryRetainsPriorPinUntilTheClosedCutMatches() {
        val files = ControlledSlotFiles(TestAesCipher())
        val pin = ControlledParityPin()
        val entry = activeEntry(state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START)
        val pending = LocalPhysicalDiscoveryPendingAppendV1(
            OperationId(DomainId.random().value), entry.requirementDigest, entry.masterAllocationId, entry.clientAllocationId,
            entry.masterSlotIndex, sha256("old master".encodeToByteArray()),
            entry.clientSlotIndex, sha256("old client".encodeToByteArray()), entry.allocationKind,
        )
        val (initial, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val writer = assertNotNull(initial)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(writer.reserveAppend(pending, watermark0))
        writer.close()
        val (preflight, load) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val retained = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load).root
        val reader = assertNotNull(preflight)
        try {
            assertNull(reader.verifiedRootOrNull())
            val landed = watermark0.copy(masterTipEntriesDigest = sha256("master pair".encodeToByteArray()),
                clientTipEntriesDigest = sha256("client pair".encodeToByteArray()))
            assertFailsWith<IllegalStateException> { reader.finishRecoveredAppend(retained, landed, null) }
            assertFailsWith<IllegalStateException> {
                reader.finishRecoveredAppend(retained, landed.copy(masterMaxGeneration = 1), entry)
            }
            assertEquals(retained.indexGeneration, pin.readPins().single().generation)
            assertEquals(pending, reader.root.pendingAppend)
            val next = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(reader.finishRecoveredAppend(retained, landed, entry)).root
            assertEquals(next, reader.verifiedRootOrNull())
            assertEquals(listOf(entry), next.activeEntries)
            assertNull(next.pendingAppend)
        } finally {
            reader.close()
        }
    }

    @Test
    fun coldRecoveryCanAdoptAnEmptyMasterSuccessorAfterAReservedRollover() {
        val files = ControlledSlotFiles(TestAesCipher())
        val pin = ControlledParityPin()
        val entry = activeEntry(state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START)
        val pending = LocalPhysicalDiscoveryPendingAppendV1(
            OperationId(DomainId.random().value), entry.requirementDigest, entry.masterAllocationId, entry.clientAllocationId,
            0, null, 0, sha256("client vacancy".encodeToByteArray()), entry.allocationKind,
        )
        val (store, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val writer = assertNotNull(store)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(writer.reserveAppend(pending, watermark0))
        writer.close()
        val (preflight, load) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val retained = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load).root
        val reader = assertNotNull(preflight)
        try {
            val successor = watermark0.copy(
                masterMaxGeneration = 1,
                masterTipRootDigest = sha256("master successor".encodeToByteArray()),
                masterTipEntriesDigest = sha256("empty successor slots".encodeToByteArray()),
            )
            assertFailsWith<IllegalStateException> {
                reader.finishRecoveredAppend(retained, successor.copy(masterMaxGeneration = 2), null)
            }
            assertFailsWith<IllegalStateException> {
                reader.finishRecoveredAppend(retained, successor.copy(
                    clientTipEntriesDigest = sha256("unexpected client slot".encodeToByteArray())), null)
            }
            assertEquals(retained.indexGeneration, pin.readPins().single().generation)
            val recovered = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(
                reader.finishRecoveredAppend(retained, successor, null)).root
            assertNull(recovered.pendingAppend)
            assertEquals(emptyList(), recovered.activeEntries)
            assertEquals(successor, recovered.watermark)
            assertEquals(recovered.indexGeneration, pin.readPins().single().generation)
        } finally {
            reader.close()
        }
    }

    @Test
    fun masterOnlyRecoveryKeepsTheReservationPinnedUntilItsClientIsPaired() {
        val files = ControlledSlotFiles(TestAesCipher())
        val pin = ControlledParityPin()
        val entry = activeEntry(state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START)
        val pending = LocalPhysicalDiscoveryPendingAppendV1(
            OperationId(DomainId.random().value), entry.requirementDigest, entry.masterAllocationId, entry.clientAllocationId,
            0, sha256("master vacancy".encodeToByteArray()), 0, sha256("client vacancy".encodeToByteArray()), entry.allocationKind,
        )
        val (store, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val writer = assertNotNull(store)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(writer.reserveAppend(pending, watermark0))
        writer.close()
        val (preflight, load) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val retained = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load).root
        val reader = assertNotNull(preflight)
        try {
            val masterOnly = watermark0.copy(masterTipEntriesDigest = sha256("master present".encodeToByteArray()))
            val both = masterOnly.copy(clientTipEntriesDigest = sha256("client present".encodeToByteArray()))
            assertFailsWith<IllegalStateException> { reader.retainRecoveredMasterAppend(retained, both) }
            assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(reader.retainRecoveredMasterAppend(retained, masterOnly))
            assertEquals(retained, reader.root)
            assertEquals(retained.indexGeneration, pin.readPins().single().generation)
            assertTrue(reader.isVerifiedPartialMasterAppend(retained, masterOnly))
            assertFalse(reader.isVerifiedPartialMasterAppend(retained, both))
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                reader.reserveAppend(pending.copy(intentOperationId = OperationId(DomainId.random().value)), watermark0))
            val paired = assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
                reader.recordActiveAllocation(entry, both, watermark0, pending)).root
            assertEquals(listOf(entry), paired.activeEntries)
            assertNull(paired.pendingAppend)
            assertFalse(reader.isVerifiedPartialMasterAppend(retained, masterOnly))
        } finally {
            reader.close()
        }
    }

    @Test
    fun masterAllocatedWithEmptyClientSuccessorRebasesClientVacancyOnDurablePartialCut() {
        val files = ControlledSlotFiles(TestAesCipher())
        val pin = ControlledParityPin()
        val entry = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = DomainId.random(),
            masterAllocationId = DomainId.random(),
            masterGeneration = 1,
            clientGeneration = 1,
            masterSlotIndex = 0,
            clientSlotIndex = 0,
            requirementDigest = sha256("rollover-req".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START,
        )
        val pending = LocalPhysicalDiscoveryPendingAppendV1(
            OperationId(DomainId.random().value), entry.requirementDigest, entry.masterAllocationId, entry.clientAllocationId,
            0, null, 0, null, entry.allocationKind,
        )
        val (store, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val writer = assertNotNull(store)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(writer.reserveAppend(pending, watermark0))
        writer.close()

        val masterAndEmptyClient = LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = 1,
            masterTipRootDigest = sha256("master-gen1-root".encodeToByteArray()),
            clientMaxGeneration = 1,
            clientTipRootDigest = sha256("client-gen1-root".encodeToByteArray()),
            masterTipEntriesDigest = sha256("master-gen1-slot0-filled".encodeToByteArray()),
            clientTipEntriesDigest = sha256("client-gen1-empty".encodeToByteArray()),
        )
        val clientSlot0Vacant = sha256("client-gen1-slot0-vacant".encodeToByteArray())
        val pairedBoth = masterAndEmptyClient.copy(
            clientTipEntriesDigest = sha256("client-gen1-slot0-filled".encodeToByteArray()),
        )

        // Cold reopen #1: Master landed slot 0 in gen 1, Client forced empty gen 1 then crashed.
        val (preflight1, load1) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val retained = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load1).root
        val reader1 = assertNotNull(preflight1)
        val rebased = try {
            // Without explicit empty-successor frame, Client generation advance must be refused.
            assertFailsWith<IllegalStateException> {
                reader1.retainRecoveredMasterAppend(retained, masterAndEmptyClient)
            }
            val loaded = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(
                reader1.retainRecoveredMasterAppend(retained, masterAndEmptyClient, clientSlot0Vacant)).root
            // Old paired watermark stays untouched (no conflation); pending stays pinned with partial cut.
            assertEquals(watermark0, loaded.watermark)
            assertEquals(retained.indexGeneration + 1L, loaded.indexGeneration)
            assertEquals(loaded.indexGeneration, pin.readPins().single().generation)
            val pinnedPending = assertNotNull(loaded.pendingAppend)
            val partial = assertNotNull(pinnedPending.partialClientSuccessor)
            assertEquals(masterAndEmptyClient.masterTipRootDigest, partial.masterTipRootDigest)
            assertEquals(masterAndEmptyClient.masterTipEntriesDigest, partial.masterTipEntriesDigest)
            assertEquals(masterAndEmptyClient.clientTipRootDigest, partial.clientTipRootDigest)
            assertEquals(masterAndEmptyClient.clientTipEntriesDigest, partial.clientTipEntriesDigest)
            assertEquals(clientSlot0Vacant, partial.clientSlot0VacantFrame)
            assertEquals(masterAndEmptyClient, pinnedPending.observedPartialWatermark(loaded.watermark))
            assertTrue(reader1.isVerifiedPartialMasterAppend(loaded, masterAndEmptyClient))
            assertFalse(reader1.isVerifiedPartialMasterAppend(loaded, pairedBoth))
            // Canonical wire round-trip of 14-field partial-cut pendingAppend.
            val wire = LocalPhysicalDiscoveryIndexCodecV1.encode(loaded)
            assertEquals(loaded, LocalPhysicalDiscoveryIndexCodecV1.decode(wire))
            loaded
        } finally {
            reader1.close()
        }

        // Cold reopen #2 (process crashed again before resume): reloads pinned partial cut without extra write.
        val (preflight2, load2) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val reloaded = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load2).root
        assertEquals(rebased, reloaded)
        val reader2 = assertNotNull(preflight2)
        try {
            val expectedGen = reloaded.indexGeneration
            assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(
                reader2.retainRecoveredMasterAppend(reloaded, masterAndEmptyClient))
            assertEquals(expectedGen, reader2.root.indexGeneration)
            assertEquals(expectedGen, pin.readPins().single().generation)
            assertTrue(reader2.isVerifiedPartialMasterAppend(reloaded, masterAndEmptyClient))

            // No other request or non-matching partial cut can reserve or complete.
            val pinnedPending = assertNotNull(reloaded.pendingAppend)
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                reader2.reserveAppend(pending, watermark0))
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                reader2.reserveAppend(pinnedPending.copy(intentOperationId = OperationId(DomainId.random().value)), watermark0))
            assertEquals(
                reloaded,
                assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
                    reader2.reserveAppend(pinnedPending, watermark0),
                ).root,
            )
            // Unchanged Client entries or drifted Master tip must be refused on active registration.
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                reader2.recordActiveAllocation(entry, masterAndEmptyClient, watermark0, pinnedPending))
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                reader2.recordActiveAllocation(
                    entry,
                    pairedBoth.copy(masterTipEntriesDigest = sha256("drifted-master".encodeToByteArray())),
                    watermark0,
                    pinnedPending,
                ))
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                reader2.recordActiveAllocation(
                    entry,
                    pairedBoth.copy(clientTipRootDigest = sha256("drifted-client-root".encodeToByteArray())),
                    watermark0,
                    pinnedPending,
                ))

            // Exact matching Client slot 0 lands -> clears pendingAppend and advances watermark cleanly.
            val paired = assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(
                reader2.recordActiveAllocation(entry, pairedBoth, watermark0, pinnedPending)).root
            assertEquals(listOf(entry), paired.activeEntries)
            assertEquals(pairedBoth, paired.watermark)
            assertNull(paired.pendingAppend)
            assertFalse(reader2.isVerifiedPartialMasterAppend(reloaded, masterAndEmptyClient))
        } finally {
            reader2.close()
        }
    }

    @Test
    fun masterAllocatedWithPinnedEmptyClientSuccessorFinishesWhenClientLandsBeforeRootUpdateAndRefusesTamper() {
        val files = ControlledSlotFiles(TestAesCipher())
        val pin = ControlledParityPin()
        val entry = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = DomainId.random(),
            masterAllocationId = DomainId.random(),
            masterGeneration = 0,
            clientGeneration = 1,
            masterSlotIndex = 0,
            clientSlotIndex = 0,
            requirementDigest = sha256("post-empty-master-req".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START,
        )
        // Post-empty-Master-rollover shape: Master already has vacant slot 0 in gen 0, Client rolls 0 -> 1.
        val pending = LocalPhysicalDiscoveryPendingAppendV1(
            OperationId(DomainId.random().value), entry.requirementDigest, entry.masterAllocationId, entry.clientAllocationId,
            0, sha256("master-gen0-slot0-vacant".encodeToByteArray()), 0, null, entry.allocationKind,
        )
        val (store, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val writer = assertNotNull(store)
        val forgedPartial = LocalPhysicalDiscoveryPartialClientSuccessorV1(
            masterTipRootDigest = watermark0.masterTipRootDigest,
            masterTipEntriesDigest = sha256("m-landed".encodeToByteArray()),
            clientTipRootDigest = sha256("c-gen1-root".encodeToByteArray()),
            clientTipEntriesDigest = sha256("c-gen1-empty".encodeToByteArray()),
            clientSlot0VacantFrame = sha256("c-gen1-slot0-vacant".encodeToByteArray()),
        )
        // Fresh reserveAppend may never mint a pre-populated partialClientSuccessor.
        assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
            writer.reserveAppend(pending.withPartialClientSuccessor(forgedPartial), watermark0))
        // Non-rollover Client vacancy may never carry partialClientSuccessor.
        assertFailsWith<IllegalArgumentException> {
            LocalPhysicalDiscoveryPendingAppendV1(
                pending.intentOperationId, pending.requirementDigest, pending.masterAllocationId, pending.clientAllocationId,
                0, pending.masterVacantFrame, 0, sha256("non-rollover-client".encodeToByteArray()),
                pending.kind, forgedPartial,
            )
        }
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(writer.reserveAppend(pending, watermark0))
        writer.close()

        val masterAndEmptyClient = watermark0.copy(
            masterTipEntriesDigest = forgedPartial.masterTipEntriesDigest,
            clientMaxGeneration = 1,
            clientTipRootDigest = forgedPartial.clientTipRootDigest,
            clientTipEntriesDigest = forgedPartial.clientTipEntriesDigest,
        )
        val pairedBoth = masterAndEmptyClient.copy(
            clientTipEntriesDigest = sha256("c-gen1-slot0-filled".encodeToByteArray()),
        )

        val (preflight1, load1) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val retained = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load1).root
        val reader1 = assertNotNull(preflight1)
        try {
            // Refuses skipped Client generation or unchanged Client root/entries.
            assertFailsWith<IllegalStateException> {
                reader1.retainRecoveredMasterAppend(
                    retained, masterAndEmptyClient.copy(clientMaxGeneration = 2), forgedPartial.clientSlot0VacantFrame)
            }
            assertFailsWith<IllegalStateException> {
                reader1.retainRecoveredMasterAppend(
                    retained, masterAndEmptyClient.copy(clientTipRootDigest = watermark0.clientTipRootDigest),
                    forgedPartial.clientSlot0VacantFrame)
            }
            assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(
                reader1.retainRecoveredMasterAppend(retained, masterAndEmptyClient, forgedPartial.clientSlot0VacantFrame))
        } finally {
            reader1.close()
        }

        // Cold reopen after Client landed slot 0 in gen 1 before root update: refuses clearing as null,
        // refuses drifted Master/Client roots, and finishes cleanly on exact paired watermark.
        val (preflight2, load2) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val pinned = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(load2).root
        val reader2 = assertNotNull(preflight2)
        try {
            assertFailsWith<IllegalStateException> {
                reader2.finishRecoveredAppend(pinned, watermark0, null)
            }
            assertFailsWith<IllegalStateException> {
                reader2.finishRecoveredAppend(pinned, masterAndEmptyClient, null)
            }
            assertFailsWith<IllegalStateException> {
                reader2.finishRecoveredAppend(pinned, masterAndEmptyClient, entry)
            }
            assertFailsWith<IllegalStateException> {
                reader2.finishRecoveredAppend(
                    pinned, pairedBoth.copy(masterTipEntriesDigest = sha256("tampered-master".encodeToByteArray())), entry)
            }
            assertFailsWith<IllegalStateException> {
                reader2.finishRecoveredAppend(
                    pinned, pairedBoth.copy(clientTipRootDigest = sha256("tampered-client-root".encodeToByteArray())), entry)
            }
            assertFailsWith<IllegalStateException> {
                reader2.retainRecoveredMasterAppend(
                    pinned, masterAndEmptyClient.copy(clientTipEntriesDigest = sha256("tampered-empty".encodeToByteArray())))
            }
            assertFailsWith<IllegalStateException> {
                reader2.retainRecoveredMasterAppend(pinned, masterAndEmptyClient, forgedPartial.clientSlot0VacantFrame)
            }
            val finished = assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(
                reader2.finishRecoveredAppend(pinned, pairedBoth, entry)).root
            assertNull(finished.pendingAppend)
            assertEquals(listOf(entry), finished.activeEntries)
            assertEquals(pairedBoth, finished.watermark)
            assertEquals(finished.indexGeneration, pin.readPins().single().generation)
        } finally {
            reader2.close()
        }
    }

    @Test
    fun discoveryIndexStoreCloseIsStickyHeldOnRetryAndDistinguishesUncertainCloseFlag() {
        var closeAttempts = 0
        val flakyFiles = object : LocalPhysicalDiscoverySlotFiles {
            private val backing = ControlledSlotFiles(TestAesCipher())
            override val cipher: PhysicalSpoolCipher get() = backing.cipher
            override fun slotIdentity(slot: LocalPhysicalDiscoverySlot): LocalPhysicalSpoolNativeIdentity =
                backing.slotIdentity(slot)
            override fun readSlot(slot: LocalPhysicalDiscoverySlot): ByteArray? = backing.readSlot(slot)
            override fun writeAndForceSlot(slot: LocalPhysicalDiscoverySlot, bytes: ByteArray): Boolean =
                backing.writeAndForceSlot(slot, bytes)
            override fun close(): LocalPhysicalSpoolClose {
                closeAttempts += 1
                // Return HELD on first attempt, CLOSED on any retry to verify store caches HELD.
                return if (closeAttempts == 1) LocalPhysicalSpoolClose.HELD else LocalPhysicalSpoolClose.CLOSED
            }
        }
        val pin = ControlledParityPin()
        val (created, _) = LocalPhysicalDiscoveryIndexStore.createInitial(
            flakyFiles, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, watermark0)
        val store = assertNotNull(created)
        assertEquals(LocalPhysicalSpoolClose.HELD, store.close())
        assertTrue(store.isUncertain)
        assertEquals(1, closeAttempts)
        // Retrying close() must remain HELD without re-invoking files.close() or flipping to CLOSED.
        assertEquals(LocalPhysicalSpoolClose.HELD, store.close())
        assertEquals(1, closeAttempts)

        val ordinary = LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH)
        assertFalse(ordinary.cleanupUncertain)
        val uncertain = LocalPhysicalDiscoveryIndexLoad.Unmatched.uncertainClose(
            LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
        assertTrue(uncertain.cleanupUncertain)
    }

    @Test
    fun newActionCapacityAuthenticatesEveryCellAcrossForce() {
        // Supporting test uses real AES-GCM with an injected mutation at the exact force boundary.
        val cipher = TestAesCipher()
        class ForceFile(size: Int) : PhysicalSpoolFile {
            private val data = ByteArray(size)
            var changeAtForce: PhysicalJournalCellV1? = null
            var captures = 0

            override fun <T> access(block: () -> T): PhysicalSpoolAccess<T> = PhysicalSpoolAccess.Value(block())
            override fun initialize(bytes: ByteArray) { bytes.copyInto(data) }
            override fun read(offset: Int, size: Int): ByteArray = data.copyOfRange(offset, offset + size)
            override fun overwrite(offset: Int, bytes: ByteArray) { bytes.copyInto(data, offset) }
            override fun force() {
                changeAtForce?.let { cell ->
                    val offset = cell.offset + 80
                    data[offset] = (data[offset].toInt() xor 1).toByte()
                    changeAtForce = null
                }
            }
            override fun close(): LocalPhysicalSpoolClose = LocalPhysicalSpoolClose.CLOSED
            override fun capture(onRetirement: () -> Unit): PhysicalSpoolLease {
                captures++
                return object : PhysicalSpoolLease { override fun release() = Unit }
            }
        }

        val profile = LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1
        fun own(name: String, file: ForceFile) = PhysicalNativeOwnedFileV1(
            LocalPhysicalSpoolNativeIdentity(profile, "test-directory", name, "test-owner", cipher.identity), file, cipher)
        val files = PhysicalJournalNativeFilesV1 { spec, _, create ->
            check(create && spec.generation == 0)
            when (spec.layout) {
                PhysicalNativeLayoutV1.ANCHOR, PhysicalNativeLayoutV1.CATALOGUE ->
                    PhysicalNativeOpenV1.Opened(own(spec.filename, ForceFile(spec.layout.bytes)))
                else -> PhysicalNativeOpenV1.Held
            }
        }
        val catalogue = assertIs<LocalPhysicalCatalogueOpen.Opened>(createPhysicalCatalogue(masterBinding, files)).catalogue
        val selected = NativeOriginalDomain.RETAIL_PAYMENT_V3
        val domain = object : LocalPhysicalJournalDomain {
            override val domainProfile = selected.domainProfile
            override val command = selected.command
            override val startKind = LocalPhysicalJournalStartKind.PAYMENT
            override fun validateRequirement(requirement: LocalPhysicalJournalRequirementV1) {
                check(requirement.domainProfile == domainProfile && requirement.command == command)
            }
            override fun classifyOriginal(requirement: LocalPhysicalJournalRequirementV1, body: StoredBytes): LocalPhysicalOriginalKind =
                error("The allocated journal has no original")
            override fun validateResolution(requirement: LocalPhysicalJournalRequirementV1, original: StoredBytes,
                resolverActorId: DomainId, resolverAuthorization: StoredBytes, body: StoredBytes) {
                error("The allocated journal has no resolution")
            }
        }

        fun journal(slot: Int): Pair<LocalPhysicalJournal, ForceFile> {
            val digest = sha256("capacity-$slot".encodeToByteArray())
            val allocation = DomainId.random()
            val requirement = LocalPhysicalJournalRequirementV1(scope, foundingActorId,
                OperationId(DomainId.random().value), digest, OperationId(DomainId.random().value),
                OperationId(DomainId.random().value), DomainId.random(), domain.domainProfile, domain.command,
                digest, allocation, DomainId.random(), masterBinding.deviceId, clientBinding.deviceId,
                profile, profile, StoredBytes(byteArrayOf(1)))
            val binding = LocalPhysicalJournalBinding(requirement, masterBinding, slot, allocation)
            val file = ForceFile(LocalPhysicalJournalFormatV1.JOURNAL_BYTES)
            return initializePhysicalJournal(catalogue, binding, own("test-journal-$slot", file), domain)
                .also { it.markPublished() } to file
        }

        try {
            val (healthy, healthyFile) = journal(0)
            assertNotNull(healthy.captureNewAction(allocatedOnly = true) {}).release()
            assertEquals(1, healthyFile.captures)

            val (optionalDamage, optionalFile) = journal(1)
            optionalFile.changeAtForce = PhysicalJournalCellV1.SQL_APPLICATION_ACK
            assertNull(optionalDamage.captureNewAction(allocatedOnly = true) {})
            assertNull(optionalDamage.captureNewAction(allocatedOnly = true) {})
            assertEquals(0, optionalFile.captures)
            assertEquals(LocalPhysicalJournalState.ALLOCATED,
                assertIs<LocalPhysicalOriginalRead.Read>(optionalDamage.readOriginal()).snapshot.state)

            val (requiredDamage, requiredFile) = journal(2)
            requiredFile.changeAtForce = PhysicalJournalCellV1.ORIGINAL
            assertFailsWith<IllegalStateException> { requiredDamage.captureNewAction(allocatedOnly = true) {} }
            assertEquals(0, requiredFile.captures)
        } finally {
            assertEquals(LocalPhysicalSpoolClose.CLOSED, catalogue.close())
        }
    }

    @Test
    fun catalogueMaterializationPreservesOrdinaryRefusalsRetainsUnclosedHandlesAndMakesUnreturnedOwnersSticky() {
        val cipher = TestAesCipher()

        fun createInMemoryFile(size: Int, onClose: () -> LocalPhysicalSpoolClose = { LocalPhysicalSpoolClose.CLOSED }): PhysicalSpoolFile =
            object : PhysicalSpoolFile {
                private val data = ByteArray(size)
                override fun <T> access(block: () -> T): PhysicalSpoolAccess<T> = PhysicalSpoolAccess.Value(block())
                override fun initialize(bytes: ByteArray) { bytes.copyInto(data) }
                override fun read(offset: Int, size: Int): ByteArray = data.copyOfRange(offset, offset + size)
                override fun overwrite(offset: Int, bytes: ByteArray) { bytes.copyInto(data, offset) }
                override fun force() = Unit
                override fun close(): LocalPhysicalSpoolClose = onClose()
            }

        fun nativeId(dir: String, file: String) = LocalPhysicalSpoolNativeIdentity(
            LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1, dir, file, "owner-1", cipher.identity)

        // Create a valid generation-0 catalogue first so we have authentic anchor/catalogue bytes.
        val gen0AnchorFile = createInMemoryFile(LocalPhysicalJournalFormatV1.ANCHOR_BYTES)
        val gen0CatFile = createInMemoryFile(LocalPhysicalJournalFormatV1.CATALOGUE_BYTES)
        val gen0AnchorId = nativeId("dir-anchor", "anchor-0")
        val gen0CatId = nativeId("dir-cat", "cat-0")
        val initFiles = PhysicalJournalNativeFilesV1 { spec, _, create ->
            check(create && spec.generation == 0)
            when (spec.layout) {
                PhysicalNativeLayoutV1.ANCHOR -> PhysicalNativeOpenV1.Opened(
                    PhysicalNativeOwnedFileV1(gen0AnchorId, gen0AnchorFile, cipher))
                PhysicalNativeLayoutV1.CATALOGUE -> PhysicalNativeOpenV1.Opened(
                    PhysicalNativeOwnedFileV1(gen0CatId, gen0CatFile, cipher))
                else -> PhysicalNativeOpenV1.Held
            }
        }
        val created = assertIs<LocalPhysicalCatalogueOpen.Opened>(createPhysicalCatalogue(masterBinding, initFiles)).catalogue
        val gen0Digest = created.catalogueWatermark().second
        assertEquals(LocalPhysicalSpoolClose.CLOSED, created.close())

        // Case 1: Ordinary Busy refusal on deferred gen 1 preserves clean close().
        val busyFiles = object : PhysicalJournalNativeFilesV1 {
            override fun open(spec: PhysicalNativeFileSpecV1, expected: LocalPhysicalSpoolNativeIdentity?, create: Boolean): PhysicalNativeOpenV1 =
                when {
                    spec.generation == 0 && spec.layout == PhysicalNativeLayoutV1.ANCHOR ->
                        PhysicalNativeOpenV1.Opened(PhysicalNativeOwnedFileV1(gen0AnchorId, gen0AnchorFile, cipher))
                    spec.generation == 0 && spec.layout == PhysicalNativeLayoutV1.CATALOGUE ->
                        PhysicalNativeOpenV1.Opened(PhysicalNativeOwnedFileV1(gen0CatId, gen0CatFile, cipher))
                    else -> PhysicalNativeOpenV1.Busy
                }
            override fun list(spec: PhysicalNativeFileSpecV1, expectedDirectoryIdentity: String): List<String> =
                when (spec.layout) {
                    PhysicalNativeLayoutV1.ANCHOR -> listOf(
                        PhysicalNativeLayoutV1.ANCHOR.generationFilename(0),
                        PhysicalNativeLayoutV1.ANCHOR.generationFilename(1),
                    )
                    PhysicalNativeLayoutV1.CATALOGUE -> listOf(
                        PhysicalNativeLayoutV1.CATALOGUE.generationFilename(0),
                        PhysicalNativeLayoutV1.CATALOGUE.generationFilename(1),
                    )
                    else -> emptyList()
                }
        }
        // Open gen 0 with deferred gen 1 digest (pinnedTip = 2 would open gen 2; instead test gen 0 + deferred gen 1).
        val gen1Digest = sha256("deferred-gen-1".encodeToByteArray())
        val gen0ForBusy = PhysicalCatalogueGeneration(
            masterBinding,
            readCatalogueRoot(masterBinding, gen0AnchorId,
                checkNotNull(journalOpen(cipher, "catalogue-anchor", catalogueAnchorBinding(masterBinding, gen0AnchorId),
                    0, LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, null,
                    gen0AnchorFile.read(0, LocalPhysicalJournalFormatV1.CELL_BYTES)))),
            PhysicalNativeOwnedFileV1(gen0AnchorId, gen0AnchorFile, cipher),
            PhysicalNativeOwnedFileV1(gen0CatId, gen0CatFile, cipher),
        ).also { it.establish() }
        val busyCat = LocalPhysicalAllocationCatalogue(
            masterBinding, busyFiles, mutableListOf(gen0ForBusy),
            initialDeferredGenerations = mapOf(1 to gen1Digest),
        )
        assertNull(busyCat.ensureGenerationMaterialized(1))
        assertEquals(LocalPhysicalSpoolClose.CLOSED, busyCat.close())

        // Case 2: Tracked returned anchor whose close returns HELD is retained until it closes cleanly.
        var anchorCanClose = false
        val stickyAnchor = createInMemoryFile(LocalPhysicalJournalFormatV1.ANCHOR_BYTES) {
            if (anchorCanClose) LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD
        }
        val trackedFiles = PhysicalJournalNativeFilesV1 { spec, _, _ ->
            when {
                spec.generation == 1 && spec.layout == PhysicalNativeLayoutV1.ANCHOR ->
                    PhysicalNativeOpenV1.Opened(PhysicalNativeOwnedFileV1(nativeId("dir-anchor", "anchor-1"), stickyAnchor, cipher))
                else -> PhysicalNativeOpenV1.Busy
            }
        }
        val trackedCat = LocalPhysicalAllocationCatalogue(
            masterBinding, trackedFiles, mutableListOf(gen0ForBusy),
            initialDeferredGenerations = mapOf(1 to gen1Digest),
        )
        // Anchor bytes are blank -> decode fails -> finally attempts anchor.close() -> HELD -> retained!
        assertNull(trackedCat.ensureGenerationMaterialized(1))
        assertEquals(LocalPhysicalSpoolClose.HELD, trackedCat.close())
        anchorCanClose = true
        assertEquals(LocalPhysicalSpoolClose.CLOSED, trackedCat.close())

        val unreturnedFactories = listOf(
            PhysicalJournalNativeFilesV1 { _, _, _ -> error("unreturned native handle") },
            PhysicalJournalNativeFilesV1 { _, _, _ -> PhysicalNativeOpenV1.Uncertain },
        )
        for (files in unreturnedFactories) {
            val unreturnedCat = LocalPhysicalAllocationCatalogue(
                masterBinding, files, mutableListOf(gen0ForBusy),
                initialDeferredGenerations = mapOf(1 to gen1Digest),
            )
            assertNull(unreturnedCat.ensureGenerationMaterialized(1))
            assertTrue(unreturnedCat.nativeCleanupUncertain)
            assertNull(unreturnedCat.ensureGenerationMaterialized(0))
            assertEquals(LocalPhysicalSpoolClose.HELD, unreturnedCat.close())
            assertEquals(LocalPhysicalSpoolClose.HELD, unreturnedCat.close())
        }
        assertEquals(gen0Digest, gen0ForBusy.root.rootDigest)
    }

    @Test
    fun activeMetadataEnforcesMonotonicStatesAndMasterClientTipEntriesWatermarkDrift() {
        val cipher = TestAesCipher()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin("ukkera.test.physical-discovery-pin.v1/active-monotonic/")
        val wmInitial = LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = 0,
            masterTipRootDigest = sha256("m0".encodeToByteArray()),
            clientMaxGeneration = 0,
            clientTipRootDigest = sha256("c0".encodeToByteArray()),
            masterTipEntriesDigest = sha256("me0-empty".encodeToByteArray()),
            clientTipEntriesDigest = sha256("ce0-empty".encodeToByteArray()),
        )
        val (store, created) = LocalPhysicalDiscoveryIndexStore.createInitial(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, wmInitial)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(created)
        val s = assertNotNull(store)

        val cId = DomainId.random()
        val mId = DomainId.random()
        val wmAfterSlot0 = wmInitial.copy(
            masterTipEntriesDigest = sha256("me0-slot0".encodeToByteArray()),
            clientTipEntriesDigest = sha256("ce0-slot0".encodeToByteArray()),
        )
        val preStart = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = cId,
            masterAllocationId = mId,
            masterGeneration = 0,
            clientGeneration = 0,
            masterSlotIndex = 0,
            clientSlotIndex = 0,
            requirementDigest = sha256("req-0".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START,
            allocationKind = LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_V3,
        )
        // ALLOCATED_PRE_START -> PENDING_IMPORT -> UNKNOWN_UNRESOLVED progresses cleanly.
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(s.recordActiveAllocation(preStart, wmAfterSlot0))
        val pending = preStart.copy(state = LocalPhysicalDiscoveryActiveState.PENDING_IMPORT)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(s.recordActiveAllocation(pending, wmAfterSlot0))
        // Downgrade PENDING_IMPORT -> ALLOCATED_PRE_START refused.
        assertEquals(
            LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION,
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(s.recordActiveAllocation(preStart, wmAfterSlot0)).reason,
        )
        // Mutating allocationKind refused.
        assertEquals(
            LocalPhysicalDiscoveryRefusalReason.DISJOINTNESS_VIOLATION,
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(
                s.recordActiveAllocation(pending.copy(allocationKind = LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_V3), wmAfterSlot0),
            ).reason,
        )
        // Upgrade to UNKNOWN_UNRESOLVED is sticky (cannot downgrade to PENDING_IMPORT or ALLOCATED_PRE_START).
        val unknown = preStart.copy(state = LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED)
        assertIs<LocalPhysicalDiscoveryPersistResult.Persisted>(s.recordActiveAllocation(unknown, wmAfterSlot0))
        assertEquals(
            LocalPhysicalDiscoveryRefusalReason.UNKNOWN_NOT_SETTLEABLE,
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(s.recordActiveAllocation(pending, wmAfterSlot0)).reason,
        )

        // Drift in EITHER masterTipEntriesDigest OR clientTipEntriesDigest fails closed on reopen!
        val masterDrifted = wmAfterSlot0.copy(masterTipEntriesDigest = sha256("me0-unindexed-slot1".encodeToByteArray()))
        val (_, masterDriftLoad) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, masterDrifted)
        assertEquals(
            LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Unmatched>(masterDriftLoad).reason,
        )
        val clientDrifted = wmAfterSlot0.copy(clientTipEntriesDigest = sha256("ce0-unindexed-slot1".encodeToByteArray()))
        val (_, clientDriftLoad) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, clientDrifted)
        assertEquals(
            LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH,
            assertIs<LocalPhysicalDiscoveryIndexLoad.Unmatched>(clientDriftLoad).reason,
        )
        // Exact match recovers UNKNOWN_UNRESOLVED entry cleanly.
        val (reopened, exactLoad) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, wmAfterSlot0)
        assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(exactLoad)
        assertEquals(unknown, assertNotNull(reopened).lookupActive(cId))

        // Preflight open (currentWatermark = null) withholds ALL authority until exact master+client
        // watermark confirmation succeeds; drift in confirmCatalogueWatermark marks store uncertain.
        val (preflight1, preLoad1) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(preLoad1)
        val pf1 = assertNotNull(preflight1)
        assertTrue(pf1.needsWatermarkVerification)
        assertNull(pf1.verifiedRootOrNull())
        assertNull(pf1.lookupActive(cId))
        assertEquals(
            LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH,
            assertIs<LocalPhysicalDiscoveryPersistResult.Refused>(pf1.recordActiveAllocation(unknown, wmAfterSlot0)).reason,
        )
        assertIs<LocalPhysicalDiscoveryIndexLoad.Loaded>(pf1.confirmCatalogueWatermark(wmAfterSlot0))
        assertFalse(pf1.needsWatermarkVerification)
        assertEquals(unknown, pf1.lookupActive(cId))

        val (preflight2, _) = LocalPhysicalDiscoveryIndexStore.openExisting(
            files, pin, scope, installationId, genesisDigest, authority, foundingActorId,
            masterBinding, clientBinding, currentWatermark = null)
        val pf2 = assertNotNull(preflight2)
        val mismatched = assertIs<LocalPhysicalDiscoveryIndexLoad.Unmatched>(pf2.confirmCatalogueWatermark(clientDrifted))
        assertEquals(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH, mismatched.reason)
        assertTrue(pf2.isUncertain)
        assertNull(pf2.verifiedRootOrNull())
    }

    @Test
    fun foundingRetailRefundClosureSealsMixedAndAllRefundGenerationsWhilePreservingLegacyAndUnknownGuards() {
        // Distinct founding refund allocation kind keeps legacy/employee RETAIL_REFUND_V3 unsealable
        // and enforces strict 1:1 domain-to-kind settlement correspondence.
        assertEquals(
            LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_FOUNDING_V3,
            LocalPhysicalDiscoveryAllocationKind.fromDomain(LocalRetailRefundJournalDomain, foundingActor = true),
        )
        assertEquals(
            LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_V3,
            LocalPhysicalDiscoveryAllocationKind.fromDomain(LocalRetailRefundJournalDomain, foundingActor = false),
        )
        assertEquals(
            LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_V3,
            LocalPhysicalDiscoveryAllocationKind.fromDomain(LocalRetailPaymentJournalDomain, foundingActor = true),
        )
        assertEquals(
            LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_EMPLOYEE_V3,
            LocalPhysicalDiscoveryAllocationKind.fromDomain(LocalRetailPaymentJournalDomain, foundingActor = false),
        )
        assertTrue(LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_FOUNDING_V3.sealableWhenImportSettled)
        assertFalse(LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_V3.sealableWhenImportSettled)
        assertFalse(LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_EMPLOYEE_V3.sealableWhenImportSettled)
        assertTrue(LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_V3.matchesSettledDomain(NativeOriginalDomain.RETAIL_PAYMENT_V3))
        assertFalse(LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_V3.matchesSettledDomain(NativeOriginalDomain.RETAIL_REFUND_V3))
        assertTrue(LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_FOUNDING_V3.matchesSettledDomain(NativeOriginalDomain.RETAIL_REFUND_V3))
        assertFalse(LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_FOUNDING_V3.matchesSettledDomain(NativeOriginalDomain.RETAIL_PAYMENT_V3))
        assertFalse(LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_V3.matchesSettledDomain(NativeOriginalDomain.RETAIL_REFUND_V3))
        assertFalse(LocalPhysicalDiscoveryAllocationKind.RETAIL_PAYMENT_EMPLOYEE_V3.matchesSettledDomain(NativeOriginalDomain.RETAIL_PAYMENT_V3))

        // Stable settlement identity accepts RETAIL_PAYMENT_V3 and RETAIL_REFUND_V3 with distinct
        // digests and continues rejecting non-retail domains.
        val sampleClient = DomainId.random()
        val sampleMaster = DomainId.random()
        val paymentId = stableIdentity(sampleClient, sampleMaster, eventSeq = 10L, cmdSeq = 9L, domain = NativeOriginalDomain.RETAIL_PAYMENT_V3)
        val refundId = paymentId.copy(domain = NativeOriginalDomain.RETAIL_REFUND_V3)
        assertNotEquals(paymentId.stableIdentityDigest, refundId.stableIdentityDigest)
        for (unsupported in listOf(
            NativeOriginalDomain.FOOD_PAYMENT_V1,
            NativeOriginalDomain.FOOD_REFUND_V1,
            NativeOriginalDomain.SUPPLIER_CASH_V1,
        )) {
            assertFailsWith<IllegalArgumentException> {
                stableIdentity(DomainId.random(), DomainId.random(), eventSeq = 11L, cmdSeq = 10L, domain = unsupported)
            }
        }

        val cipher = TestAesCipher()
        val opsLog = mutableListOf<String>()
        val files = ControlledSlotFiles(cipher)
        val pin = ControlledParityPin("ukkera.test.physical-discovery-pin.v1/founding-refund-closure/")
        val archiveFiles = ControlledArchiveFiles(cipher, opsLog)
        val archiveStore = LocalPhysicalDiscoveryArchiveStore(archiveFiles, pin.pinNamespaceDigest)
        val watermarkGen3 = LocalPhysicalDiscoveryCatalogueWatermark(
            masterMaxGeneration = 3,
            masterTipRootDigest = sha256("m3-refund".encodeToByteArray()),
            clientMaxGeneration = 3,
            clientTipRootDigest = sha256("c3-refund".encodeToByteArray()),
            masterTipEntriesDigest = sha256("me3-refund".encodeToByteArray()),
            clientTipEntriesDigest = sha256("ce3-refund".encodeToByteArray()),
        )
        val cut900 = head(900L, 899L)
        val stateRoot900 = sha256("state-root-900-refund".encodeToByteArray())

        // 1. A pending founding refund blocks closing generation 0 until genuinely settled.
        val settled127 = (0 until 127).map { slot ->
            val seq = 100L + slot
            val domain = if (slot % 2 == 0) NativeOriginalDomain.RETAIL_PAYMENT_V3 else NativeOriginalDomain.RETAIL_REFUND_V3
            LocalPhysicalDiscoverySettledEntry(
                identity = stableIdentity(DomainId.random(), DomainId.random(), eventSeq = seq, cmdSeq = seq - 1L, slotIndex = slot, domain = domain),
                masterGeneration = 0,
                clientGeneration = 0,
                recordedAtIndexGeneration = 2L,
            )
        }.sortedBy { it.identity.clientSource.allocationId.value }
        val pendingFoundingRefund = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = DomainId.random(),
            masterAllocationId = DomainId.random(),
            masterGeneration = 0,
            clientGeneration = 0,
            masterSlotIndex = 127,
            clientSlotIndex = 127,
            requirementDigest = sha256("req-pending-founding-refund-127".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.PENDING_IMPORT,
            allocationKind = LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_FOUNDING_V3,
        )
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
            watermark = watermarkGen3,
            anchorObservedHead = cut900,
            anchorObservedStateRootDigest = stateRoot900,
            activeEntries = listOf(pendingFoundingRefund),
            recentSettled = settled127,
            totalSettledCount = 127L,
            sealedSettledGenerationWatermark = -1,
            sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
        )
        persistDirectly(files, pin, currentRoot)

        fun persistNext(next: LocalPhysicalDiscoveryRootV1): LocalPhysicalDiscoveryPersistResult {
            val prev = currentRoot
            val nextSlot = LocalPhysicalDiscoverySlot.forGeneration(next.indexGeneration)
            val aad = LocalPhysicalDiscoveryIndexCodecV1.aad(
                next.masterCatalogue, next.clientCatalogue, nextSlot, files.slotIdentity(nextSlot), pin.pinNamespaceDigest)
            val packed = LocalPhysicalDiscoveryIndexCodecV1.packSlot(cipher, aad, LocalPhysicalDiscoveryIndexCodecV1.encode(next))
            if (!files.writeAndForceSlot(nextSlot, packed)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            if (!pin.pinNext(next.indexGeneration, next.sealedRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            if (!pin.deleteSuperseded(prev.indexGeneration, prev.sealedRootDigest)) {
                return LocalPhysicalDiscoveryPersistResult.Refused(LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            currentRoot = next
            return LocalPhysicalDiscoveryPersistResult.Persisted(next)
        }

        val refusedPending = assertIs<LocalPhysicalDiscoverySealResult.Refused>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 0,
                masterGenerationRootDigest = sha256("mg0-refund".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg0-refund".encodeToByteArray()),
                watermark = watermarkGen3,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertEquals(LocalPhysicalDiscoveryRefusalReason.GENERATION_NOT_SEALABLE, refusedPending.reason)

        // 2. Once slot 127 settles as RETAIL_REFUND_V3, mixed generation 0 seals with zero retainedActiveSlots.
        val settledSlot127 = LocalPhysicalDiscoverySettledEntry(
            identity = stableIdentity(
                pendingFoundingRefund.clientAllocationId,
                pendingFoundingRefund.masterAllocationId,
                eventSeq = 227L,
                cmdSeq = 226L,
                slotIndex = 127,
                domain = NativeOriginalDomain.RETAIL_REFUND_V3,
            ),
            masterGeneration = 0,
            clientGeneration = 0,
            recordedAtIndexGeneration = 3L,
        )
        currentRoot = currentRoot.withTransition(
            indexGeneration = 3L,
            activeEntries = emptyList(),
            recentSettled = (settled127 + settledSlot127).sortedBy { it.identity.clientSource.allocationId.value },
            totalSettledCount = 128L,
        )
        pin.paritySlots.clear()
        persistDirectly(files, pin, currentRoot)

        val seal0 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 0,
                masterGenerationRootDigest = sha256("mg0-refund".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg0-refund".encodeToByteArray()),
                watermark = watermarkGen3,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertTrue(seal0.segment.retainedActiveSlots.isEmpty())
        assertEquals(128, seal0.segment.entries.size)
        assertTrue(seal0.root.activeEntries.isEmpty())
        assertTrue(seal0.root.recentSettled.isEmpty())
        assertEquals(0, seal0.root.sealedSettledGenerationWatermark)
        val foundRefund0 = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
            LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
                seal0.root, archiveStore, 0, settledSlot127.identity.clientSource.allocationId),
        )
        assertEquals(NativeOriginalDomain.RETAIL_REFUND_V3, foundRefund0.entry.identity.domain)
        assertEquals(settledSlot127, foundRefund0.entry)

        // 3. All-refund generation 1 (128 RETAIL_REFUND_V3) seals cleanly within byte budgets with zero retainedActiveSlots.
        val allRefundGen1 = (0 until 128).map { slot ->
            val seq = 300L + slot
            LocalPhysicalDiscoverySettledEntry(
                identity = stableIdentity(
                    DomainId.random(),
                    DomainId.random(),
                    eventSeq = seq,
                    cmdSeq = seq - 1L,
                    slotIndex = slot,
                    domain = NativeOriginalDomain.RETAIL_REFUND_V3,
                ),
                masterGeneration = 1,
                clientGeneration = 1,
                recordedAtIndexGeneration = 5L,
            )
        }.sortedBy { it.identity.clientSource.allocationId.value }
        currentRoot = seal0.root.withTransition(
            indexGeneration = 5L,
            recentSettled = allRefundGen1,
            totalSettledCount = seal0.root.totalSettledCount + 128L,
        )
        assertTrue(LocalPhysicalDiscoveryIndexCodecV1.encode(currentRoot).size <= LocalPhysicalDiscoveryIndexFormatV1.MAX_INDEX_PLAINTEXT_BYTES)
        pin.paritySlots.clear()
        persistDirectly(files, pin, currentRoot)

        val seal1 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 1,
                masterGenerationRootDigest = sha256("mg1-refund".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg1-refund".encodeToByteArray()),
                watermark = watermarkGen3,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertTrue(LocalPhysicalDiscoveryArchiveCodecV1.encode(seal1.segment).size <= LocalPhysicalDiscoveryArchiveFormatV1.MAX_ARCHIVE_PLAINTEXT_BYTES)
        assertTrue(seal1.segment.retainedActiveSlots.isEmpty())
        assertEquals(128, seal1.segment.entries.size)
        assertTrue(seal1.root.activeEntries.isEmpty())
        assertTrue(seal1.root.recentSettled.isEmpty())
        assertEquals(1, seal1.root.sealedSettledGenerationWatermark)
        val foundAllRefund1 = assertIs<LocalPhysicalDiscoveryArchiveLookupResult.Found>(
            LocalPhysicalDiscoveryGenerationSealer.lookupArchivedSettled(
                seal1.root, archiveStore, 1, allRefundGen1[77].identity.clientSource.allocationId),
        )
        assertEquals(allRefundGen1[77], foundAllRefund1.entry)

        // 4. UNKNOWN_UNRESOLVED founding refund stays retained in activeEntries and retainedActiveSlots when generation 2 seals.
        val settledGen2 = (0 until 127).map { slot ->
            val seq = 500L + slot
            LocalPhysicalDiscoverySettledEntry(
                identity = stableIdentity(
                    DomainId.random(),
                    DomainId.random(),
                    eventSeq = seq,
                    cmdSeq = seq - 1L,
                    slotIndex = slot,
                    domain = NativeOriginalDomain.RETAIL_REFUND_V3,
                ),
                masterGeneration = 2,
                clientGeneration = 2,
                recordedAtIndexGeneration = 7L,
            )
        }.sortedBy { it.identity.clientSource.allocationId.value }
        val unknownRefundGen2 = LocalPhysicalDiscoveryActiveEntry(
            clientAllocationId = DomainId.random(),
            masterAllocationId = DomainId.random(),
            masterGeneration = 2,
            clientGeneration = 2,
            masterSlotIndex = 127,
            clientSlotIndex = 127,
            requirementDigest = sha256("req-unknown-refund-gen2".encodeToByteArray()),
            state = LocalPhysicalDiscoveryActiveState.UNKNOWN_UNRESOLVED,
            allocationKind = LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_FOUNDING_V3,
        )
        currentRoot = seal1.root.withTransition(
            indexGeneration = 7L,
            activeEntries = listOf(unknownRefundGen2),
            recentSettled = settledGen2,
            totalSettledCount = seal1.root.totalSettledCount + 127L,
        )
        pin.paritySlots.clear()
        persistDirectly(files, pin, currentRoot)

        val seal2 = assertIs<LocalPhysicalDiscoverySealResult.Sealed>(
            LocalPhysicalDiscoveryGenerationSealer.seal(
                currentRoot = currentRoot,
                archive = archiveStore,
                generation = 2,
                masterGenerationRootDigest = sha256("mg2-refund".encodeToByteArray()),
                clientGenerationRootDigest = sha256("cg2-refund".encodeToByteArray()),
                watermark = watermarkGen3,
                onCorruptOrMismatch = { fail("unexpected corrupt") },
                persistRoot = ::persistNext,
            ),
        )
        assertEquals(127, seal2.segment.entries.size)
        assertEquals(1, seal2.segment.retainedActiveSlots.size)
        assertEquals(unknownRefundGen2.clientAllocationId, seal2.segment.retainedActiveSlots.single().clientAllocationId)
        assertEquals(LocalPhysicalDiscoveryAllocationKind.RETAIL_REFUND_FOUNDING_V3, seal2.segment.retainedActiveSlots.single().allocationKind)
        assertEquals(listOf(unknownRefundGen2), seal2.root.activeEntries)
    }
}
