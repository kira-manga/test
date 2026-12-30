package com.ukkera.pos.sales.store

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Wave 10 Round 2 (P1-4) security & storage performance regression suite for
 * [LocalPhysicalAllocationCatalogue] v2 software-authenticated vacant slots,
 * `establishInitialized` readback verification, v1 backwards compatibility,
 * and [PhysicalSpoolCipher.withVerifiedKeyBatch] key verification batching.
 */
internal class Wave10PhysicalCataloguePerfAndSecurityTest {
    @Test
    fun coldCreateAndReopenEmptyCatalogueKeepTeeCallsMinimal() {
        val store = MemoryStore()
        val cipher = CountingBatchCipher()
        val port = MemoryNativeFiles(store, cipher)
        val owner = testOwner(1)

        val created = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            createPhysicalCatalogue(owner, port),
        ).catalogue
        // Cold create must seal ONLY catalogue header (1) + anchor (1) = 2 TEE seals (down from 130).
        assertEquals(2, cipher.sealCount.get(), "cold create should invoke TEE seal exactly 2 times (header + anchor)")
        assertTrue(cipher.sealCount.get() <= 2)
        // establishInitialized verifies anchor + header + anchor = 3 TEE opens, 0 for 128 vacant cells.
        assertEquals(3, cipher.openCount.get(), "establishInitialized should invoke TEE open only for anchor + header")
        assertEquals(LocalPhysicalSpoolClose.CLOSED, created.close())
        assertTrue(port.openClaims.isEmpty())

        // Cold reopen of empty catalogue must NOT call TEE open on the 128 vacant slots.
        cipher.resetCounts()
        val reopened = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            openPhysicalCatalogue(owner, port),
        ).catalogue
        assertEquals(0, cipher.sealCount.get(), "cold reopen must not invoke TEE seal")
        assertTrue(
            cipher.openCount.get() <= 4,
            "cold reopen of empty catalogue should invoke TEE open <= 4 times, was ${cipher.openCount.get()}",
        )
        assertEquals(3, cipher.openCount.get(), "expected 1 initial anchor + 1 header + 1 post-force anchor open")
        assertEquals(LocalPhysicalSpoolClose.CLOSED, reopened.close())
        assertTrue(port.openClaims.isEmpty())
    }

    @Test
    fun publishingAllocationUsesLiveTeeSealAndKeepsRemaining127VacanciesAtZeroTeeOpens() {
        val store = MemoryStore()
        // Anchor and catalogue share cryptographyIdentity in production; use one shared key/identity
        // while tracking per-layout counts via wrapper ciphers with identical identity.
        val sharedKey = SecretKeySpec(ByteArray(32) { (it + 7).toByte() }, "AES")
        val sharedIdentity = "shared-tee-aes256-gcm/v1"
        val anchorCounter = CountingBatchCipher(sharedIdentity, sharedKey)
        val catalogueCounter = CountingBatchCipher(sharedIdentity, sharedKey)
        val journalCounter = CountingBatchCipher(sharedIdentity, sharedKey)
        val port = MemoryNativeFiles(store) { spec ->
            when (spec.layout) {
                PhysicalNativeLayoutV1.ANCHOR -> anchorCounter
                PhysicalNativeLayoutV1.CATALOGUE -> catalogueCounter
                PhysicalNativeLayoutV1.JOURNAL -> journalCounter
                PhysicalNativeLayoutV1.LEGACY -> error("unexpected legacy layout")
            }
        }
        val owner = testOwner(2)

        val catalogue = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            createPhysicalCatalogue(owner, port),
        ).catalogue
        assertEquals(1, catalogueCounter.sealCount.get(), "catalogue cold create seals only header")
        assertEquals(1, anchorCounter.sealCount.get(), "anchor cold create seals only anchor")

        anchorCounter.resetCounts()
        catalogueCounter.resetCounts()
        journalCounter.resetCounts()

        val req = testRequirement(0, owner)
        val journal = assertIs<LocalPhysicalJournalOpen.Opened>(
            catalogue.allocate(req, TestDomain),
        ).journal
        val allocationId = journal.receipt.binding.allocationId
        val allocationDigest = journal.receipt.allocationDigest
        // Publishing slot 0 MUST seal directly with live catalogue.cipher (1 TEE seal on catalogue!).
        assertEquals(1, catalogueCounter.sealCount.get(), "occupied catalogue slot must be sealed with live TEE cipher")
        assertEquals(LocalPhysicalSpoolClose.CLOSED, journal.close())
        assertEquals(LocalPhysicalSpoolClose.CLOSED, catalogue.close())

        // Verify on-disk cell geometry: slot 0 is TEE "UPS1", slots 1..127 are software "UPV2".
        val catBytes = checkNotNull(store.bytes(physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE)))
        val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
        val slot0Cell = catBytes.copyOfRange(cellBytes, 2 * cellBytes)
        assertFalse(isCatalogueVacantV2Cell(slot0Cell), "occupied slot 0 must be TEE UPS1, not UPV2")
        for (slot in 1 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
            val cell = catBytes.copyOfRange((slot + 1) * cellBytes, (slot + 2) * cellBytes)
            assertTrue(isCatalogueVacantV2Cell(cell), "vacant slot $slot must be UPV2")
        }

        // Cold reopen: remaining 127 vacant slots must use 0 TEE opens; slot 0 + header = 2 catalogue opens.
        anchorCounter.resetCounts()
        catalogueCounter.resetCounts()
        journalCounter.resetCounts()
        val reopened = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            openPhysicalCatalogue(owner, port),
        ).catalogue
        assertEquals(
            2,
            catalogueCounter.openCount.get(),
            "reopen with 1 occupied + 127 vacant must invoke catalogue TEE open exactly 2 times (header + slot 0)",
        )
        assertEquals(
            2,
            anchorCounter.openCount.get(),
            "reopen should invoke anchor TEE open exactly 2 times (initial root + post-force verify)",
        )
        val existing = assertIs<LocalPhysicalJournalOpen.Opened>(
            reopened.openExisting(allocationId, TestDomain),
        ).journal
        assertEquals(allocationDigest, existing.receipt.allocationDigest)
        assertEquals(LocalPhysicalSpoolClose.CLOSED, existing.close())
        assertEquals(LocalPhysicalSpoolClose.CLOSED, reopened.close())
        assertTrue(port.openClaims.isEmpty())
    }

    @Test
    fun establishInitializedRejectsReadbackTamperInHeaderOrAnyVacantPage() {
        val owner = testOwner(3)
        val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES

        // Case 1: 1-bit flip in readback of catalogue header (cell 0) during establishInitialized.
        run {
            val store = MemoryStore()
            val port = MemoryNativeFiles(store, CountingBatchCipher())
            val catSpec = physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE)
            port.corruptOnReadAfterInitialize(catSpec, offset = 64)
            assertEquals(LocalPhysicalCatalogueOpen.Held, createPhysicalCatalogue(owner, port))
            assertTrue(port.openClaims.isEmpty(), "header readback tamper must release all native claims")
        }

        // Case 2: 1-bit flip in readback of first vacant page (slot 0) during establishInitialized.
        run {
            val store = MemoryStore()
            val port = MemoryNativeFiles(store, CountingBatchCipher())
            val catSpec = physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE)
            port.corruptOnReadAfterInitialize(catSpec, offset = cellBytes + 200)
            assertEquals(LocalPhysicalCatalogueOpen.Held, createPhysicalCatalogue(owner, port))
            assertTrue(port.openClaims.isEmpty(), "first vacant page readback tamper must release all native claims")
        }

        // Case 3: 1-bit flip in readback of last vacant page (slot 127) during establishInitialized.
        run {
            val store = MemoryStore()
            val port = MemoryNativeFiles(store, CountingBatchCipher())
            val catSpec = physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE)
            port.corruptOnReadAfterInitialize(
                catSpec,
                offset = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES * cellBytes + cellBytes - 1,
            )
            assertEquals(LocalPhysicalCatalogueOpen.Held, createPhysicalCatalogue(owner, port))
            assertTrue(port.openClaims.isEmpty(), "last vacant page readback tamper must release all native claims")
        }

        // Case 4: 1-bit flip in readback of anchor during establishInitialized.
        run {
            val store = MemoryStore()
            val port = MemoryNativeFiles(store, CountingBatchCipher())
            val anchorSpec = physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.ANCHOR)
            port.corruptOnReadAfterInitialize(anchorSpec, offset = 128)
            assertEquals(LocalPhysicalCatalogueOpen.Held, createPhysicalCatalogue(owner, port))
            assertTrue(port.openClaims.isEmpty(), "anchor readback tamper must release all native claims")
        }
    }

    @Test
    fun onDiskTamperInVacantCellsSwapsForeignCopyAndForgeryAllFailClosedOnReopen() {
        val owner = testOwner(4)
        val sharedKey = SecretKeySpec(ByteArray(32) { (it + 13).toByte() }, "AES")
        val cipher = CountingBatchCipher("tamper-test-aes256-gcm/v1", sharedKey)
        val baseStore = MemoryStore()
        val initPort = MemoryNativeFiles(baseStore, cipher)
        val created = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            createPhysicalCatalogue(owner, initPort),
        ).catalogue
        val allocated = assertIs<LocalPhysicalJournalOpen.Opened>(
            created.allocate(testRequirement(0, owner), TestDomain),
        ).journal
        assertEquals(LocalPhysicalSpoolClose.CLOSED, allocated.close())
        assertEquals(LocalPhysicalSpoolClose.CLOSED, created.close())

        val catSpec = physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE)
        val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES

        // 4a. Flip 1 bit in nonce (offset 8), padding (offset 1024), and HMAC tag (offset 32767) of vacant slot 5.
        val slot5Base = 6 * cellBytes
        for ((label, relOffset) in listOf("nonce" to 8, "padding" to 1024, "tag" to (cellBytes - 1))) {
            val mutated = baseStore.copy()
            mutated.flipBit(catSpec, slot5Base + relOffset)
            val port = MemoryNativeFiles(mutated, cipher)
            assertEquals(
                LocalPhysicalCatalogueOpen.Held,
                openPhysicalCatalogue(owner, port),
                "1-bit flip in vacant cell $label must fail closed",
            )
            assertTrue(port.openClaims.isEmpty())
        }

        // 4b. Swap vacant cell slot 3 and vacant cell slot 77.
        run {
            val swapped = baseStore.copy()
            val bytes = checkNotNull(swapped.bytes(catSpec))
            val offA = 4 * cellBytes
            val offB = 78 * cellBytes
            val cellA = bytes.copyOfRange(offA, offA + cellBytes)
            val cellB = bytes.copyOfRange(offB, offB + cellBytes)
            cellB.copyInto(bytes, offA)
            cellA.copyInto(bytes, offB)
            swapped.put(catSpec, bytes)
            val port = MemoryNativeFiles(swapped, cipher)
            assertEquals(
                LocalPhysicalCatalogueOpen.Held,
                openPhysicalCatalogue(owner, port),
                "swapping vacant slots 3 and 77 must fail closed",
            )
            assertTrue(port.openClaims.isEmpty())
        }

        // 4c. Copy vacant cell slot 5 from another independently created v2 catalogue (same owner & key!).
        run {
            val foreignStore = MemoryStore()
            val foreignCat = assertIs<LocalPhysicalCatalogueOpen.Opened>(
                createPhysicalCatalogue(owner, MemoryNativeFiles(foreignStore, cipher)),
            ).catalogue
            assertEquals(LocalPhysicalSpoolClose.CLOSED, foreignCat.close())
            val foreignBytes = checkNotNull(foreignStore.bytes(catSpec))
            val foreignSlot5 = foreignBytes.copyOfRange(slot5Base, slot5Base + cellBytes)

            val transplanted = baseStore.copy()
            val targetBytes = checkNotNull(transplanted.bytes(catSpec))
            foreignSlot5.copyInto(targetBytes, slot5Base)
            transplanted.put(catSpec, targetBytes)
            val port = MemoryNativeFiles(transplanted, cipher)
            assertEquals(
                LocalPhysicalCatalogueOpen.Held,
                openPhysicalCatalogue(owner, port),
                "copying a vacant cell from another catalogue generation must fail closed",
            )
            assertTrue(port.openClaims.isEmpty())
        }

        // 4d. Attacker tries to forge a v2 vacant cell (without vacancyKey) to replace occupied slot 0.
        run {
            val forged = baseStore.copy()
            val targetBytes = checkNotNull(forged.bytes(catSpec))
            val headerDigest = sha256(targetBytes.copyOfRange(0, cellBytes))
            val guessedKey = ByteArray(PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES) { 0x42 }
            val forgedVacant = sealCatalogueVacantCellV2(
                guessedKey,
                sha256("guessed-plan".encodeToByteArray()),
                cellIndex = 1,
                headerDigest = headerDigest,
            )
            forgedVacant.copyInto(targetBytes, cellBytes)
            forged.put(catSpec, targetBytes)
            val port = MemoryNativeFiles(forged, cipher)
            assertEquals(
                LocalPhysicalCatalogueOpen.Held,
                openPhysicalCatalogue(owner, port),
                "forged vacant cell overwriting occupied slot 0 must fail closed",
            )
            assertTrue(port.openClaims.isEmpty())
        }
    }

    @Test
    fun verifiedKeyBatchContractMinimizesKeyVerificationsAndHandlesNestedAndFailingBatches() {
        val cipher = CountingBatchCipher()
        val aad = "batch-test-aad".encodeToByteArray()
        val plain = ByteArray(128) { it.toByte() }

        // Unbatched: each seal and open verifies the key before AND after (2 verifications per call).
        val unbatchedEnvelope = cipher.seal(plain, aad)
        assertEquals(2, cipher.keyVerifyCount.get())
        assertContentEquals(plain, cipher.open(unbatchedEnvelope, aad))
        assertEquals(4, cipher.keyVerifyCount.get())

        // Batched (including nested withVerifiedKeyBatch): 1 entry + 1 exit = 2 verifications total
        // regardless of how many seal/open calls run inside the batch.
        cipher.resetCounts()
        val envelopes = cipher.withVerifiedKeyBatch {
            val inner = cipher.withVerifiedKeyBatch {
                List(10) { cipher.seal(plain, aad) }
            }
            inner.forEach { assertContentEquals(plain, cipher.open(it, aad)) }
            inner
        }
        assertEquals(10, cipher.sealCount.get())
        assertEquals(10, cipher.openCount.get())
        assertEquals(2, cipher.keyVerifyCount.get(), "batched 10 seals + 10 opens must verify key only twice")
        assertEquals(10, envelopes.size)

        // Exception inside batch clears thread-local cleanly and does not invoke post-batch verification.
        cipher.resetCounts()
        assertFailsWith<IllegalStateException> {
            cipher.withVerifiedKeyBatch {
                cipher.seal(plain, aad)
                error("boom")
            }
        }
        assertEquals(1, cipher.keyVerifyCount.get(), "failed batch should have only pre-batch key verify")
        // Next unbatched call proves ThreadLocal was cleared properly (triggers 2 verifications).
        cipher.open(unbatchedEnvelope, aad)
        assertEquals(3, cipher.keyVerifyCount.get())

        // End-to-end batching on a v2 catalogue with 10 occupied allocations:
        // Reopen reads 10 occupied receipts + 1 header inside 1 catalogue batch -> 2 key verifies on catalogue!
        val store = MemoryStore()
        val sharedKey = SecretKeySpec(ByteArray(32) { (it + 29).toByte() }, "AES")
        val id = "batched-e2e-aes256-gcm/v1"
        val anchorCipher = CountingBatchCipher(id, sharedKey)
        val catalogueCipher = CountingBatchCipher(id, sharedKey)
        val journalCipher = CountingBatchCipher(id, sharedKey)
        val port = MemoryNativeFiles(store) { spec ->
            when (spec.layout) {
                PhysicalNativeLayoutV1.ANCHOR -> anchorCipher
                PhysicalNativeLayoutV1.CATALOGUE -> catalogueCipher
                PhysicalNativeLayoutV1.JOURNAL -> journalCipher
                PhysicalNativeLayoutV1.LEGACY -> error("unexpected legacy")
            }
        }
        val owner = testOwner(5)
        val created = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            createPhysicalCatalogue(owner, port),
        ).catalogue
        repeat(10) { idx ->
            val j = assertIs<LocalPhysicalJournalOpen.Opened>(
                created.allocate(testRequirement(idx, owner), TestDomain),
            ).journal
            assertEquals(LocalPhysicalSpoolClose.CLOSED, j.close())
        }
        assertEquals(LocalPhysicalSpoolClose.CLOSED, created.close())

        anchorCipher.resetCounts()
        catalogueCipher.resetCounts()
        val reopened = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            openPhysicalCatalogue(owner, port),
        ).catalogue
        assertEquals(11, catalogueCipher.openCount.get(), "1 header + 10 occupied receipts, 0 for 118 vacant slots")
        assertEquals(
            2,
            catalogueCipher.keyVerifyCount.get(),
            "all 11 catalogue opens must share 1 withVerifiedKeyBatch (2 key verifies, not 22!)",
        )
        assertEquals(LocalPhysicalSpoolClose.CLOSED, reopened.close())
    }

    @Test
    fun legacyV1CatalogueRemainsBackwardsCompatibleAndHmacMatchesJcaOracle() {
        // 1. Verify journalHmacSha256 matches JCA HmacSHA256 bit-for-bit.
        val key = ByteArray(PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES) { (it * 7 + 3).toByte() }
        val domain = "hmac-domain-oracle-v2".encodeToByteArray()
        val data = ByteArray(256) { (it * 13).toByte() }
        val computed = journalHmacSha256(key, domain, data, 16, 128)
        val jcaMac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(key, "HmacSHA256"))
            update(domain)
            update(data, 16, 128)
        }.doFinal()
        assertContentEquals(jcaMac, computed, "journalHmacSha256 must match JCA HmacSHA256 bit-for-bit")

        // 2. Build a legacy v1 catalogue (catalogue-header-v1 + 128 TEE-sealed vacant slots) on disk.
        val owner = testOwner(6)
        val cipher = CountingBatchCipher("v1-compat-aes256-gcm/v1")
        val store = MemoryStore()
        val port = MemoryNativeFiles(store, cipher)
        val anchorSpec = physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.ANCHOR)
        val catSpec = physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE)
        val anchorNative = port.nativeIdentityFor(anchorSpec, cipher.identity)
        val catNative = port.nativeIdentityFor(catSpec, cipher.identity)

        val v1Header = journalFrame(listOf(
            journalText("physical.journal-first/catalogue-header-v1"),
            journalOwnerBytes(owner),
            journalNativeBytes(anchorNative),
            journalNativeBytes(catNative),
            journalGeometryBytes(),
        ))
        val v1PlanDigest = sha256(v1Header)
        val sealedHeader = journalSeal(
            cipher, "catalogue", v1PlanDigest, 0, LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES, null, v1Header,
        )
        val v1HeaderDigest = sha256(sealedHeader)
        val v1Root = PhysicalCatalogueRoot(owner, anchorNative, catNative, v1HeaderDigest, vacancyKey = null)
        assertFalse(v1Root.hasVacancyKey)

        val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
        val all = ByteArray(LocalPhysicalJournalFormatV1.CATALOGUE_BYTES)
        sealedHeader.copyInto(all, 0)
        for (index in 1..LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
            val vacant = journalSeal(
                cipher, "catalogue", v1PlanDigest, index,
                LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, v1HeaderDigest, null,
            )
            vacant.copyInto(all, index * cellBytes)
        }
        val sealedAnchor = journalSeal(
            cipher, "catalogue-anchor", v1Root.anchorBinding, 0,
            LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, null, v1Root.bytes,
        )
        store.put(catSpec, all)
        store.put(anchorSpec, sealedAnchor)

        // Open legacy v1 catalogue, allocate a real receipt, close, and reopen cleanly.
        cipher.resetCounts()
        val openedV1 = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            openPhysicalCatalogue(owner, port),
        ).catalogue
        // v1 opens all 128 vacant cells via cipher.open (plus header + 2 anchor opens = 131).
        assertEquals(LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES + 3, cipher.openCount.get())
        val j = assertIs<LocalPhysicalJournalOpen.Opened>(
            openedV1.allocate(testRequirement(0, owner), TestDomain),
        ).journal
        val id = j.receipt.binding.allocationId
        assertEquals(LocalPhysicalSpoolClose.CLOSED, j.close())
        assertEquals(LocalPhysicalSpoolClose.CLOSED, openedV1.close())

        val reopenedV1 = assertIs<LocalPhysicalCatalogueOpen.Opened>(
            openPhysicalCatalogue(owner, port),
        ).catalogue
        val reopenedJournal = assertIs<LocalPhysicalJournalOpen.Opened>(
            reopenedV1.openExisting(id, TestDomain),
        ).journal
        assertEquals(id, reopenedJournal.receipt.binding.allocationId)
        assertEquals(LocalPhysicalSpoolClose.CLOSED, reopenedJournal.close())
        assertEquals(LocalPhysicalSpoolClose.CLOSED, reopenedV1.close())
        assertTrue(port.openClaims.isEmpty())
    }

    /** AES-256-GCM test cipher that mirrors [AndroidPhysicalSpoolCipher.withVerifiedKeyBatch] counting. */
    private class CountingBatchCipher(
        override val identity: String = "counting-batch-aes256-gcm/v1",
        private val key: SecretKeySpec = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES"),
    ) : PhysicalSpoolCipher {
        private val random = SecureRandom()
        private val activeBatch = ThreadLocal<Boolean?>()
        val sealCount = AtomicInteger(0)
        val openCount = AtomicInteger(0)
        val keyVerifyCount = AtomicInteger(0)

        fun resetCounts() {
            sealCount.set(0)
            openCount.set(0)
            keyVerifyCount.set(0)
        }

        private fun verifyKey() {
            keyVerifyCount.incrementAndGet()
        }

        override fun <T> withVerifiedKeyBatch(block: () -> T): T {
            if (activeBatch.get() == true) return block()
            verifyKey()
            activeBatch.set(true)
            var completed = false
            return try {
                val result = block()
                completed = true
                result
            } finally {
                activeBatch.remove()
                if (completed) verifyKey()
            }
        }

        override fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray {
            val batched = activeBatch.get() == true
            if (!batched) verifyKey()
            sealCount.incrementAndGet()
            val nonce = ByteArray(PHYSICAL_SPOOL_NONCE_BYTES).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(PHYSICAL_SPOOL_TAG_BYTES * 8, nonce))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plaintext)
            if (!batched) verifyKey()
            return physicalSpoolEnvelope(nonce, ct)
        }

        override fun open(envelope: ByteArray, aad: ByteArray): ByteArray {
            val batched = activeBatch.get() == true
            if (!batched) verifyKey()
            openCount.incrementAndGet()
            val nonce = physicalSpoolNonce(envelope)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(PHYSICAL_SPOOL_TAG_BYTES * 8, nonce))
            cipher.updateAAD(aad)
            val plain = cipher.doFinal(envelope, 16, envelope.size - 16)
            if (!batched) verifyKey()
            return plain
        }
    }

    private class MemoryStore {
        private val leaves = LinkedHashMap<String, LinkedHashMap<String, ByteArray>>()

        fun key(spec: PhysicalNativeFileSpecV1): String = spec.segments.joinToString("/")

        fun bytes(spec: PhysicalNativeFileSpecV1): ByteArray? = leaves[key(spec)]?.get(spec.filename)?.copyOf()

        fun names(spec: PhysicalNativeFileSpecV1): List<String> =
            leaves[key(spec)]?.keys?.toList() ?: emptyList()

        fun put(spec: PhysicalNativeFileSpecV1, data: ByteArray) {
            leaves.getOrPut(key(spec)) { LinkedHashMap() }[spec.filename] = data.copyOf()
        }

        fun flipBit(spec: PhysicalNativeFileSpecV1, offset: Int) {
            val data = checkNotNull(leaves[key(spec)]?.get(spec.filename))
            data[offset] = (data[offset].toInt() xor 1).toByte()
        }

        fun copy(): MemoryStore {
            val out = MemoryStore()
            for ((leaf, files) in leaves) {
                val target = out.leaves.getOrPut(leaf) { LinkedHashMap() }
                for ((name, bytes) in files) target[name] = bytes.copyOf()
            }
            return out
        }
    }

    private class MemoryNativeFiles(
        private val store: MemoryStore,
        private val cipherFor: (PhysicalNativeFileSpecV1) -> PhysicalSpoolCipher,
    ) : PhysicalJournalNativeFilesV1 {
        constructor(store: MemoryStore, cipher: PhysicalSpoolCipher) : this(store, { cipher })

        val openClaims = LinkedHashSet<String>()
        private val postInitCorruptions = LinkedHashMap<String, Int>()

        fun corruptOnReadAfterInitialize(spec: PhysicalNativeFileSpecV1, offset: Int) {
            postInitCorruptions[fileKey(spec)] = offset
        }

        fun fileKey(spec: PhysicalNativeFileSpecV1): String = "${store.key(spec)}/${spec.filename}"

        fun nativeIdentityFor(spec: PhysicalNativeFileSpecV1, cryptoIdentity: String): LocalPhysicalSpoolNativeIdentity =
            LocalPhysicalSpoolNativeIdentity(
                profile = LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                directoryIdentity = "dir:${store.key(spec)}",
                fileIdentity = "file:${fileKey(spec)}",
                ownerIdentity = "uid=1000;gid=1000",
                cryptographyIdentity = cryptoIdentity,
            )

        override fun list(spec: PhysicalNativeFileSpecV1, expectedDirectoryIdentity: String): List<String>? {
            if (expectedDirectoryIdentity != "dir:${store.key(spec)}") return null
            return store.names(spec)
        }

        override fun open(
            spec: PhysicalNativeFileSpecV1,
            expected: LocalPhysicalSpoolNativeIdentity?,
            create: Boolean,
        ): PhysicalNativeOpenV1 {
            val fKey = fileKey(spec)
            if (fKey in openClaims) return PhysicalNativeOpenV1.Busy
            val existing = store.bytes(spec)
            if (create && existing != null) return PhysicalNativeOpenV1.Held
            if (!create && existing == null) return PhysicalNativeOpenV1.Held
            val cipher = cipherFor(spec)
            val native = nativeIdentityFor(spec, cipher.identity)
            if (expected != null && expected != native) return PhysicalNativeOpenV1.Held
            openClaims += fKey
            val file = MemorySpoolFile(spec, fKey, existing)
            return PhysicalNativeOpenV1.Opened(PhysicalNativeOwnedFileV1(native, file, cipher))
        }

        private inner class MemorySpoolFile(
            private val spec: PhysicalNativeFileSpecV1,
            private val fKey: String,
            initial: ByteArray?,
        ) : PhysicalSpoolFile {
            private var buffer: ByteArray? = initial?.copyOf()
            private var closed = false
            private var retired = false

            override fun <T> access(block: () -> T): PhysicalSpoolAccess<T> {
                if (closed || retired) return PhysicalSpoolAccess.Held
                return try {
                    PhysicalSpoolAccess.Value(block())
                } catch (_: Exception) {
                    retired = true
                    PhysicalSpoolAccess.Held
                }
            }

            override fun initialize(bytes: ByteArray) {
                check(buffer == null && bytes.size == spec.layout.bytes)
                val stored = bytes.copyOf()
                postInitCorruptions.remove(fKey)?.let { offset ->
                    stored[offset] = (stored[offset].toInt() xor 1).toByte()
                }
                buffer = stored
                store.put(spec, stored)
            }

            override fun read(offset: Int, size: Int): ByteArray {
                spec.layout.range(offset, size)
                val data = checkNotNull(buffer)
                return data.copyOfRange(offset, offset + size)
            }

            override fun overwrite(offset: Int, bytes: ByteArray) {
                spec.layout.range(offset, bytes.size, writable = true)
                val data = checkNotNull(buffer)
                bytes.copyInto(data, offset)
                store.put(spec, data)
            }

            override fun force() {
                checkNotNull(buffer)
            }

            override fun close(): LocalPhysicalSpoolClose {
                if (!closed) {
                    closed = true
                    openClaims.remove(fKey)
                }
                return LocalPhysicalSpoolClose.CLOSED
            }
        }
    }

    private companion object {
        val scope = BranchScope(DomainId(uuid(1)), DomainId(uuid(2)), DomainId(uuid(3)))

        fun testOwner(seed: Int): LocalPhysicalCatalogueBinding = LocalPhysicalCatalogueBinding(
            scope = scope,
            installationId = DomainId(uuid(100 + seed)),
            deviceId = DomainId(uuid(200 + seed)),
            catalogueId = DomainId(uuid(300 + seed)),
            role = LocalPhysicalSpoolRole.MASTER,
            keyId = DomainId(uuid(400 + seed)),
        )

        object TestDomain : LocalPhysicalJournalDomain {
            override val domainProfile: String = "wave10.physical.catalogue.test/v1"
            override val command: CommandKey = CommandKey("wave10.physical.catalogue.test", 1)
            override val startKind: LocalPhysicalJournalStartKind = LocalPhysicalJournalStartKind.PAYMENT
            override fun validateRequirement(requirement: LocalPhysicalJournalRequirementV1) {
                require(requirement.domainProfile == domainProfile && requirement.command == command)
            }
            override fun classifyOriginal(
                requirement: LocalPhysicalJournalRequirementV1,
                body: StoredBytes,
            ): LocalPhysicalOriginalKind = LocalPhysicalOriginalKind.KNOWN
            override fun validateResolution(
                requirement: LocalPhysicalJournalRequirementV1,
                original: StoredBytes,
                resolverActorId: DomainId,
                resolverAuthorization: StoredBytes,
                body: StoredBytes,
            ) = Unit
        }

        fun testRequirement(index: Int, owner: LocalPhysicalCatalogueBinding): LocalPhysicalJournalRequirementV1 {
            val digest = sha256(byteArrayOf(index.toByte()))
            return LocalPhysicalJournalRequirementV1(
                scope = owner.scope,
                originalActorId = DomainId(uuid(500)),
                intentOperationId = OperationId(uuid(1_000 + index)),
                intentSemanticDigest = digest,
                recordingOperationId = OperationId(uuid(2_000 + index)),
                resolutionOperationId = OperationId(uuid(3_000 + index)),
                attemptId = DomainId(uuid(4_000 + index)),
                domainProfile = TestDomain.domainProfile,
                command = TestDomain.command,
                targetBinding = digest,
                masterAllocationId = DomainId(uuid(10_000 + index)),
                clientAllocationId = DomainId(uuid(20_000 + index)),
                masterDeviceId = owner.deviceId,
                clientDeviceId = DomainId(uuid(30_000 + index)),
                masterStorageProfile = LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                clientStorageProfile = LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
                canonicalDomainRequirement = StoredBytes(byteArrayOf(1, 2, 3)),
            )
        }

        fun uuid(value: Int): String = "00000000-0000-4000-8000-" + value.toString().padStart(12, '0')
    }
}
