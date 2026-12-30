package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AggregateChange
import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId

/** Installed owner selection, not a wire assertion, qualification flag, or capacity receipt. */
public data class LocalPhysicalCatalogueBinding(
    public val scope: BranchScope,
    public val installationId: DomainId,
    public val deviceId: DomainId,
    public val catalogueId: DomainId,
    public val role: LocalPhysicalSpoolRole,
    public val keyId: DomainId,
) {
    override fun toString(): String = "LocalPhysicalCatalogueBindingV1([REDACTED])"
}

public class LocalPhysicalJournalBinding internal constructor(
    public val requirement: LocalPhysicalJournalRequirementV1,
    public val owner: LocalPhysicalCatalogueBinding,
    public val slotIndex: Int,
    public val allocationId: DomainId,
) {
    init {
        require(slotIndex in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES && owner.scope == requirement.scope)
        require(if (owner.role == LocalPhysicalSpoolRole.MASTER)
            allocationId == requirement.masterAllocationId && owner.deviceId == requirement.masterDeviceId
        else allocationId == requirement.clientAllocationId && owner.deviceId == requirement.clientDeviceId)
    }
    public val requirementBytes: StoredBytes get() = StoredBytes(journalRequirementBytes(requirement))
    override fun toString(): String = "LocalPhysicalJournalBindingV1([REDACTED])"
}

/** Decoded only from the protected catalogue or a freshly forced native allocation. Not a permit. */
public class LocalPhysicalJournalReceipt internal constructor(
    public val binding: LocalPhysicalJournalBinding,
    public val nativeIdentity: LocalPhysicalSpoolNativeIdentity,
    public val headerDigest: PayloadDigest,
) {
    internal val plan: PhysicalJournalPlanV1 = PhysicalJournalPlanV1(binding, nativeIdentity)
    public val allocationDigest: PayloadDigest get() = plan.digest
    public val fileBytes: Int get() = LocalPhysicalJournalFormatV1.JOURNAL_BYTES
    /** Exact immutable contribution body, not proof of a preexisting SQL source row. */
    public val sourceCommitment: StoredBytes get() = StoredBytes(journalReceiptBytes(this)).also {
        check(it.size <= LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)
    }
    /** Prospective revision-one row. Only the kernel-owned real intent transaction may commit it. */
    public val sourceChange: AggregateChange get() = AggregateChange(
        AggregateKey(LocalPhysicalJournalFormatV1.SOURCE_KIND, binding.allocationId), null,
        LocalPhysicalJournalFormatV1.SOURCE_SCHEMA, sourceCommitment)
    override fun toString(): String = "LocalPhysicalJournalReceiptV1([REDACTED])"
}

/**
 * PURE decoded proposal data, NOT an authentic native receipt, lease, certificate or capacity.
 * The typed domain checks these exact bytes ONLY from the kernel-owned transaction's two
 * sourceChanges and rederives the whole requirement. Decoding arbitrary submitted/stored bytes
 * cannot open files, mint a native receipt, prove current custody or arm a physical action.
 */
public class LocalPhysicalJournalSourceProjection private constructor(receipt: LocalPhysicalJournalReceipt) {
    public val requirement: LocalPhysicalJournalRequirementV1 = receipt.binding.requirement
    public val owner: LocalPhysicalCatalogueBinding = receipt.binding.owner
    public val slotIndex: Int = receipt.binding.slotIndex
    public val allocationId: DomainId = receipt.binding.allocationId
    public val nativeIdentity: LocalPhysicalSpoolNativeIdentity = receipt.nativeIdentity
    public val headerDigest: PayloadDigest = receipt.headerDigest
    public val allocationDigest: PayloadDigest = receipt.allocationDigest
    public val sourceCommitment: StoredBytes = receipt.sourceCommitment

    public companion object {
        /** Bounded strict canonical decoding only; malformed/extra/old-source shapes fail. */
        public fun decode(change: AggregateChange): LocalPhysicalJournalSourceProjection {
            require(change.key.kind == LocalPhysicalJournalFormatV1.SOURCE_KIND &&
                change.schema == LocalPhysicalJournalFormatV1.SOURCE_SCHEMA && change.expectedRevision == null &&
                change.payload.size in 1..LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)
            val receipt = change.payload.copyBytes().withSpoolBytes { bytes ->
                val outer = journalFields(bytes, 4)
                val allocation = journalFields(outer[1], 5)
                journalReadReceipt(bytes, journalReadOwner(allocation[2]))
            }
            require(receipt.binding.allocationId == change.key.id)
            val expectedProfile = if (receipt.binding.owner.role == LocalPhysicalSpoolRole.MASTER)
                receipt.binding.requirement.masterStorageProfile else receipt.binding.requirement.clientStorageProfile
            require(receipt.nativeIdentity.profile == expectedProfile)
            return LocalPhysicalJournalSourceProjection(receipt)
        }
    }

    override fun toString(): String = "LocalPhysicalJournalSourceProjectionV1([REDACTED])"
}

public sealed interface LocalPhysicalCatalogueOpen {
    public class Opened internal constructor(public val catalogue: LocalPhysicalAllocationCatalogue) : LocalPhysicalCatalogueOpen
    public data object Busy : LocalPhysicalCatalogueOpen
    public data object Held : LocalPhysicalCatalogueOpen
}

public sealed interface LocalPhysicalJournalOpen {
    public class Opened internal constructor(public val journal: LocalPhysicalJournal) : LocalPhysicalJournalOpen
    public data object Busy : LocalPhysicalJournalOpen
    public data object Held : LocalPhysicalJournalOpen
    public data object Exhausted : LocalPhysicalJournalOpen
    public data object IdentityConflict : LocalPhysicalJournalOpen
}

internal class PhysicalCatalogueRoot(
    val owner: LocalPhysicalCatalogueBinding,
    val anchor: LocalPhysicalSpoolNativeIdentity,
    val catalogue: LocalPhysicalSpoolNativeIdentity,
    val headerDigest: PayloadDigest,
    val generation: Int = 0,
    val predecessor: PayloadDigest? = null,
    val maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    vacancyKey: ByteArray? = null,
) {
    init {
        require(maxGenerations in LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS..LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(generation in 0 until maxGenerations)
        require((generation == 0) == (predecessor == null))
        require(vacancyKey == null || vacancyKey.size == PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES)
    }
    private val vacancyKeyBytes: ByteArray? = vacancyKey?.copyOf()
    val hasVacancyKey: Boolean get() = vacancyKeyBytes != null
    val header: ByteArray = catalogueHeader(owner, anchor, catalogue, vacancyKeyBytes)
    val planDigest: PayloadDigest = sha256(header)
    val anchorBinding: PayloadDigest = catalogueAnchorBinding(owner, anchor)
    val bytes: ByteArray = if (generation == 0) journalFrame(listOf(
        journalText("physical.journal-first/catalogue-root-v1"), journalOwnerBytes(owner),
        journalNativeBytes(anchor), journalNativeBytes(catalogue), journalText(headerDigest.value), header),
        LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES)
    else journalFrame(listOf(
        journalText("physical.journal-first/catalogue-root-v1"), journalOwnerBytes(owner),
        journalNativeBytes(anchor), journalNativeBytes(catalogue), journalText(headerDigest.value), header,
        journalText(generation.toString()), journalText(requireNotNull(predecessor).value)),
        LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES)
    val rootDigest: PayloadDigest = sha256(bytes)

    fun verifyVacantCell(cellIndex: Int, encrypted: ByteArray) {
        val key = checkNotNull(vacancyKeyBytes) { "physical.catalogue.vacant_v2_key" }
        verifyCatalogueVacantCellV2(key, planDigest, cellIndex, headerDigest, encrypted)
    }

    fun wipeSecrets() {
        vacancyKeyBytes?.fill(0)
        header.fill(0)
        bytes.fill(0)
    }

    override fun toString(): String = "PhysicalCatalogueRootV1([REDACTED])"
}

/**
 * One immutable 128-entry catalogue generation. Legacy generation zero keeps its exact filenames
 * and bytes. A successor is a new immutable anchor/catalogue/journal file in the SAME installed
 * role leaf directories; no older catalogue, receipt, slot or original is rewritten or reused.
 */
internal class PhysicalCatalogueGeneration(
    val owner: LocalPhysicalCatalogueBinding,
    val root: PhysicalCatalogueRoot,
    val anchor: PhysicalNativeOwnedFileV1,
    val catalogue: PhysicalNativeOwnedFileV1,
) {
    val generation: Int get() = root.generation
    private var expectedFrames: List<PayloadDigest>? = null
    private var verifiedPages: List<PayloadDigest>? = null
    private val verifiedVacancies = BooleanArray(LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
    private var lastVacantSlot: Int? = null
    private val usedNonces: MutableSet<String> = mutableSetOf()
    private var verifiedAllocationSlots: Map<DomainId, Int> = emptyMap()

    fun establish() {
        val result = anchor.file.access {
            anchor.cipher.withVerifiedKeyBatch {
                when (val inner = catalogue.file.access {
                    catalogue.cipher.withVerifiedKeyBatch {
                        catalogue.file.force()
                        readEntries()
                    }
                }) {
                    is PhysicalSpoolAccess.Value -> Unit
                    else -> error("physical.catalogue.open")
                }
                anchor.file.force()
                verifyAnchor()
            }
            true
        }
        check(result is PhysicalSpoolAccess.Value)
    }

    fun isEstablished(): Boolean = expectedFrames != null && verifiedPages != null

    /**
     * Verifies a freshly initialized and forced catalogue generation ONCE from disk: authenticates
     * the anchor and header via live AEAD open and verifies every catalogue page read back from
     * disk matches the SHA-256 digest of the just-written TEE ciphertext pages.
     */
    fun establishInitialized(verification: InitializedCatalogueVerification) {
        check(verification.root === root &&
            verification.expectedFrames.size == LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES + 1)
        val result = anchor.file.access {
            anchor.cipher.withVerifiedKeyBatch {
                verifyAnchor()
                val inner = catalogue.file.access {
                    catalogue.cipher.withVerifiedKeyBatch {
                        verifyCatalogueHeader()
                    }
                    val slots = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
                    val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
                    var page = 0
                    for (first in 0 until slots step PHYSICAL_CATALOGUE_READ_LIMIT) {
                        val count = minOf(PHYSICAL_CATALOGUE_READ_LIMIT, slots - first)
                        catalogue.file.readCatalogueEntries(first, count).withSpoolBytes { raw ->
                            check(raw.size == count * cellBytes && sha256(raw) == verification.expectedPages[page++])
                        }
                    }
                    check(page == verification.expectedPages.size)
                }
                when (inner) {
                    is PhysicalSpoolAccess.Value -> Unit
                    else -> error("physical.catalogue.open")
                }
                verifyAnchor()
            }
            true
        }
        check(result is PhysicalSpoolAccess.Value)
        expectedFrames = verification.expectedFrames
        verifiedPages = verification.expectedPages
        usedNonces.addAll(verification.usedNonces)
        verifiedVacancies.fill(true)
        lastVacantSlot = 0
        verifiedAllocationSlots = emptyMap()
    }

    fun isInitializedEmpty(): Boolean =
        expectedFrames != null && verifiedPages != null && lastVacantSlot == 0 &&
            verifiedAllocationSlots.isEmpty() && verifiedVacancies.all { it }

    fun access(block: () -> LocalPhysicalJournalOpen): LocalPhysicalJournalOpen = when (val outer = anchor.file.access {
        verifyAnchor()
        val result = catalogue.file.access { val value = block(); verifyCatalogueHeader(); value }
        verifyAnchor()
        result
    }) {
        is PhysicalSpoolAccess.Value -> when (val inner = outer.value) {
            is PhysicalSpoolAccess.Value -> inner.value
            PhysicalSpoolAccess.Busy -> LocalPhysicalJournalOpen.Busy
            PhysicalSpoolAccess.Held -> LocalPhysicalJournalOpen.Held
        }
        PhysicalSpoolAccess.Busy -> LocalPhysicalJournalOpen.Busy
        PhysicalSpoolAccess.Held -> LocalPhysicalJournalOpen.Held
    }

    fun readEntries(): List<LocalPhysicalJournalReceipt?> = catalogue.cipher.withVerifiedKeyBatch {
        val digests = mutableListOf(root.headerDigest)
        val nonces = mutableSetOf<String>()
        withVerifiedCatalogueHeader { encrypted -> nonces.add(physicalSpoolNonceIdentity(encrypted)) }
        val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
        val slotCount = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
        val entries = ArrayList<LocalPhysicalJournalReceipt?>(slotCount)
        val pages = if (verifiedPages == null) mutableListOf<PayloadDigest>() else null
        for (firstSlot in 0 until slotCount step PHYSICAL_CATALOGUE_READ_LIMIT) {
            val count = minOf(PHYSICAL_CATALOGUE_READ_LIMIT, slotCount - firstSlot)
            catalogue.file.readCatalogueEntries(firstSlot, count).withSpoolBytes { batch ->
                check(batch.size == count * cellBytes)
                pages?.add(sha256(batch))
                for (index in 0 until count) {
                    val offset = index * cellBytes
                    batch.copyOfRange(offset, offset + cellBytes).withSpoolBytes { encrypted ->
                        entries += openEntry(firstSlot + index, encrypted, observeVerifiedVacancy = true) { digest ->
                            digests += digest
                            check(nonces.add(catalogueCellNonceIdentity(encrypted)))
                        }
                    }
                }
            }
        }
        val slots = LinkedHashMap<DomainId, Int>()
        entries.forEachIndexed { slot, receipt ->
            if (receipt != null) check(slots.put(receipt.binding.allocationId, slot) == null)
        }
        if (expectedFrames == null) expectedFrames = digests.toList()
        if (pages != null) verifiedPages = pages.toList()
        usedNonces.addAll(nonces)
        for (slot in entries.indices) verifiedVacancies[slot] = entries[slot] == null
        lastVacantSlot = entries.indexOfFirst { it == null }.takeIf { it >= 0 }
        verifiedAllocationSlots = slots
        entries
    }

    fun knownAllocationIds(): List<DomainId> = verifiedAllocationSlots.entries.sortedBy { it.value }.map { it.key }

    fun containsVerifiedAllocation(id: DomainId): Boolean = id in verifiedAllocationSlots

    private inline fun openEntry(slot: Int, encrypted: ByteArray, observeVerifiedVacancy: Boolean = false,
        observeFrame: (PayloadDigest) -> Unit): LocalPhysicalJournalReceipt? {
        val index = slot + 1
        val digest = sha256(encrypted)
        val previous = expectedFrames
        previous?.let { check(it[index] == digest) }
        observeFrame(digest)
        // A full census first authenticates the live header under this native owner. An
        // unchanged slot already authenticated as vacant under that very header contributes
        // the same literal nonce and digest. Exact vacancy checks for new allocation still
        // decrypt the selected slot; any write invalidates its previous classification.
        if (observeVerifiedVacancy && previous != null && verifiedVacancies[slot]) return null
        if (root.hasVacancyKey) {
            if (isCatalogueVacantV2Cell(encrypted)) {
                root.verifyVacantCell(index, encrypted)
                return null
            }
            val bytes = checkNotNull(journalOpen(catalogue.cipher, "catalogue", root.planDigest, index,
                LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, root.headerDigest, encrypted)) {
                "physical.catalogue.unexpected_v1_vacancy"
            }
            return bytes.withSpoolBytes { journalReadReceipt(it, owner).also { receipt -> check(receipt.binding.slotIndex == slot) } }
        }
        val bytes = journalOpen(catalogue.cipher, "catalogue", root.planDigest, index,
            LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, root.headerDigest, encrypted)
        return bytes?.withSpoolBytes { journalReadReceipt(it, owner).also { receipt -> check(receipt.binding.slotIndex == slot) } }
    }

    fun hasVacantEntry(): Boolean = readFirstVacantSlot() != null

    fun readFirstVacantSlot(): Int? {
        val slot = lastVacantSlot ?: return readEntries().indexOfFirst { it == null }.takeIf { it >= 0 }
        // A complete catalogue census establishes the order. Prove the actual selected
        // vacancy under this native file owner before allocating into it.
        verifyCatalogueHeader()
        catalogue.file.readCatalogueEntries(slot, 1).withSpoolBytes { encrypted ->
            check(openEntry(slot, encrypted) { } == null) { "physical.catalogue.vacancy" }
        }
        return slot
    }

    fun readExpectedReceipt(allocationId: DomainId): LocalPhysicalJournalReceipt? {
        // Verify the complete live census before selecting either presence or absence.
        // The index supplies a slot only. The selected receipt still comes from a fresh AEAD read.
        requireCataloguePages()
        val slot = verifiedAllocationSlots[allocationId] ?: return null
        return catalogue.file.readCatalogueEntries(slot, 1).withSpoolBytes { encrypted ->
            check(encrypted.size == LocalPhysicalJournalFormatV1.CELL_BYTES)
            val receipt = checkNotNull(openEntry(slot, encrypted) { })
            check(receipt.binding.allocationId == allocationId)
            receipt
        }
    }

    /** Read back the publication in the same native access as its complete pre-write census. */
    fun publish(index: Int, receipt: LocalPhysicalJournalReceipt): LocalPhysicalJournalReceipt {
        check(index == lastVacantSlot && verifiedVacancies[index])
        check(receipt.binding.owner == owner && receipt.binding.slotIndex == index)
        val precedingPages = checkNotNull(verifiedPages)
        val cellIndex = index + 1
        verifiedVacancies[index] = false
        verifiedPages = null
        val bytes = journalReceiptBytes(receipt)
        try {
            journalSeal(catalogue.cipher, "catalogue", root.planDigest, cellIndex,
                LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, root.headerDigest, bytes).withSpoolBytes { encrypted ->
                check(usedNonces.add(physicalSpoolNonceIdentity(encrypted)))
                val digest = sha256(encrypted)
                catalogue.file.overwrite(cellIndex * LocalPhysicalJournalFormatV1.CELL_BYTES, encrypted)
                catalogue.file.force()
                val previous = expectedFrames ?: error("physical.catalogue.unopened")
                expectedFrames = previous.mapIndexed { i, old -> if (i == cellIndex) digest else old }
            }
        } finally { bytes.fill(0) }
        return readPublishedReceipt(index, precedingPages)
    }

    private fun readPublishedReceipt(index: Int, precedingPages: List<PayloadDigest>): LocalPhysicalJournalReceipt {
        verifyCatalogueHeader()
        val pages = precedingPages.toMutableList()
        val frames = checkNotNull(expectedFrames)
        val slotCount = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
        val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
        var retained: LocalPhysicalJournalReceipt? = null
        var page = 0
        for (first in 0 until slotCount step PHYSICAL_CATALOGUE_READ_LIMIT) {
            val count = minOf(PHYSICAL_CATALOGUE_READ_LIMIT, slotCount - first)
            catalogue.file.readCatalogueEntries(first, count).withSpoolBytes { bytes ->
                check(bytes.size == count * cellBytes)
                val digest = sha256(bytes)
                if (index in first until first + count) {
                    // This page changed. Every other cell here must match its previous
                    // authenticated frame. Open the new selected receipt under current AEAD.
                    for (slot in first until first + count) {
                        val offset = (slot - first) * cellBytes
                        bytes.copyOfRange(offset, offset + cellBytes).withSpoolBytes { encrypted ->
                            if (slot == index) retained = checkNotNull(openEntry(slot, encrypted) { })
                            else check(sha256(encrypted) == frames[slot + 1])
                        }
                    }
                    pages[page] = digest
                } else check(digest == precedingPages[page])
                page++
            }
        }
        check(page == precedingPages.size)
        val receipt = checkNotNull(retained)
        val id = receipt.binding.allocationId
        check(id !in verifiedAllocationSlots)
        verifiedAllocationSlots = verifiedAllocationSlots + (id to index)
        lastVacantSlot = verifiedVacancies.indexOfFirst { it }.takeIf { it >= 0 }
        verifiedPages = pages
        return receipt
    }

    fun close(): LocalPhysicalSpoolClose {
        val first = closeCatalogueNativeFile(catalogue.file)
        val second = closeCatalogueNativeFile(anchor.file)
        root.wipeSecrets()
        return if (first == LocalPhysicalSpoolClose.CLOSED && second == LocalPhysicalSpoolClose.CLOSED)
            LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD
    }

    /** The lease census does not return receipts. Close the actual fixed pages
     * against the bytes already authenticated in this native generation.
     * The current header/key and every physical page are still read afresh.
     * Publication invalidates the page commitments before changing the file. */
    fun requireCataloguePages() {
        val expected = verifiedPages
        if (expected == null) {
            readEntries()
            return
        }
        verifyCatalogueHeader()
        val slots = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
        val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
        var page = 0
        for (first in 0 until slots step PHYSICAL_CATALOGUE_READ_LIMIT) {
            val count = minOf(PHYSICAL_CATALOGUE_READ_LIMIT, slots - first)
            catalogue.file.readCatalogueEntries(first, count).withSpoolBytes { raw ->
                check(raw.size == count * cellBytes && sha256(raw) == expected[page++])
            }
        }
        check(page == expected.size)
    }

    fun captureCopies(copies: Int, onRetirement: () -> Unit, verifyEntries: Boolean = true): List<PhysicalSpoolLease>? {
        check(copies in 1..2)
        val leases = ArrayList<PhysicalSpoolLease>(2 * copies)
        var transferred = false
        try {
            val result = anchor.file.access {
                verifyAnchor()
                when (val inner = catalogue.file.access {
                    if (verifyEntries) requireCataloguePages() else verifyCatalogueHeader()
                    repeat(copies) {
                        leases += catalogue.file.capture(onRetirement) ?: error("physical.catalogue.lease")
                        leases += anchor.file.capture(onRetirement) ?: error("physical.catalogue.lease")
                    }
                }) {
                    is PhysicalSpoolAccess.Value -> Unit
                    else -> error("physical.catalogue.lease")
                }
                verifyAnchor()
            }
            if (result !is PhysicalSpoolAccess.Value) return null
            val captured = leases.toList()
            transferred = true
            return captured
        } finally {
            if (!transferred) {
                try { onRetirement() } finally {
                    check(releasePhysicalSpoolLeases(leases)) { "physical.catalogue.lease_cleanup" }
                }
            }
        }
    }

    fun verifyAnchor() {
        anchor.file.read(0, LocalPhysicalJournalFormatV1.CELL_BYTES).withSpoolBytes { encrypted ->
            val body = journalOpen(anchor.cipher, "catalogue-anchor", root.anchorBinding, 0,
                LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, null, encrypted) ?: error("physical.catalogue.anchor")
            body.withSpoolBytes { check(it.contentEquals(root.bytes)) }
        }
    }

    fun verifyCatalogueHeader(): Unit = withVerifiedCatalogueHeader { }

    fun vacantAppendFrame(): Pair<Int, PayloadDigest>? {
        val frames = checkNotNull(expectedFrames)
        val slot = lastVacantSlot ?: return null
        check(verifiedVacancies[slot])
        return slot to frames[slot + 1]
    }

    /** Deterministic digest over the authenticated header + 128 encrypted slot frames of this generation. */
    fun tipEntriesDigest(priorVacancy: Pair<Int, PayloadDigest>? = null): PayloadDigest {
        val frames = expectedFrames ?: error("physical.catalogue.unopened")
        check(frames.size == LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES + 1)
        check(priorVacancy == null || priorVacancy.first in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
        val prefix = "physical.catalogue-tip-entries/v1:${root.generation}:${root.rootDigest.value}:".encodeToByteArray()
        val buf = ByteArray(prefix.size + frames.size * 32)
        prefix.copyInto(buf, 0)
        var offset = prefix.size
        for ((index, current) in frames.withIndex()) {
            val digest = if (priorVacancy != null && index == priorVacancy.first + 1) priorVacancy.second else current
            journalDigestBytes(digest).copyInto(buf, offset)
            offset += 32
        }
        return try { sha256(buf) } finally { buf.fill(0) }
    }

    private inline fun withVerifiedCatalogueHeader(observe: (ByteArray) -> Unit) {
        catalogue.file.read(0, LocalPhysicalJournalFormatV1.CELL_BYTES).withSpoolBytes { encrypted ->
            check(sha256(encrypted) == root.headerDigest)
            val body = journalOpen(catalogue.cipher, "catalogue", root.planDigest, 0,
                LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES, null, encrypted) ?: error("physical.catalogue.header")
            body.withSpoolBytes { check(it.contentEquals(root.header)) }
            observe(encrypted)
        }
    }
}

/** The one vacant cell that a serialized fresh allocation may consume. */
internal data class LocalPhysicalCatalogueAppendPlan(
    val owner: LocalPhysicalCatalogueBinding,
    val allocationId: DomainId,
    val predecessorGeneration: Int,
    val predecessorRoot: PayloadDigest,
    val predecessorEntries: PayloadDigest,
    val vacantCell: Pair<Int, PayloadDigest>?,
)

internal class LocalPhysicalCatalogueNativeCensus(
    val anchorFilenames: Set<String>,
    val catalogueFilenames: Set<String>,
    val journalFilenames: Map<Int, Set<String>>,
)

/**
 * Actual fixed native catalogue family + separately authenticated expected-receipt anchor. No SQL
 * writes, scans/adoption of orphan journals, key generation, reset or reclaim. Blocking worker-only
 * API.
 *
 * Generation zero is the original 128-entry catalogue. When its 128 immutable entries are used,
 * one bounded successor generation is created from new immutable files in the same installed role
 * leaf directories. Old generations stay readable and are never reused, reset or erased. This is
 * a finite append-only successor, NOT sustained disk/worker capacity; [MAX_CATALOGUE_GENERATIONS]
 * bounds the family. The separately installed private directories/key and native supervisor
 * remain real obligations. Valid joint rollback is NOT detected by AEAD;
 * authorized/uncertain restore must quarantine.
 */
public class LocalPhysicalAllocationCatalogue internal constructor(
    public val binding: LocalPhysicalCatalogueBinding,
    private val nativeFiles: PhysicalJournalNativeFilesV1,
    private val generations: MutableList<PhysicalCatalogueGeneration>,
    initialDeferredGenerations: Map<Int, PayloadDigest> = emptyMap(),
    initialSkipGen0EntryScan: Boolean = false,
    internal val maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    initialEstablishedEmpty: Boolean = false,
) {
    private var activeIndex: Int = generations.lastIndex
    private val allocationGenerations = LinkedHashMap<DomainId, PhysicalCatalogueGeneration>()
    private val deferredGenerations = LinkedHashMap(initialDeferredGenerations)
    private val requiredLeaseGenerations = generations.toMutableSet()
    private val dormantLeaseGenerations = mutableSetOf<Int>()
    private var gen0EntriesMaterialized: Boolean = !initialSkipGen0EntryScan
    // Tracked returned native files whose close returned HELD remain owned here for close();
    // unreturnedNativeOwner records an unknown/unreturned open failure that can never certify clean close.
    private val unclosedFiles = mutableListOf<PhysicalSpoolFile>()
    private var unreturnedNativeOwner: Boolean = false
    internal val nativeCleanupUncertain: Boolean get() = unreturnedNativeOwner || unclosedFiles.isNotEmpty()


    init {
        require(generations.isNotEmpty() && generations.first().generation == 0)
        if (initialEstablishedEmpty) {
            require(generations.size == 1 && generations.single().isInitializedEmpty())
        } else {
            for (generation in generations) {
                if (generation.generation == 0 && !gen0EntriesMaterialized) continue
                val ids = if (generation.isEstablished()) generation.knownAllocationIds()
                else generation.readEntries().filterNotNull().map { it.binding.allocationId }
                for (id in ids) {
                    check(allocationGenerations.put(id, generation) == null)
                        { "physical.catalogue.duplicate_allocation" }
                }
            }
        }
    }

    /** Cached actual native observation, safe to read without IO; not current-custody evidence. */
    public val storageProfile: LocalPhysicalSpoolStorageProfileV1 = generations.first().root.catalogue.profile

    private val active: PhysicalCatalogueGeneration get() = generations[activeIndex]

    /** Fresh allocation only; a repeated ID must use explicit protected-catalogue recovery. */
    public fun allocate(requirement: LocalPhysicalJournalRequirementV1,
        domain: LocalPhysicalJournalDomain): LocalPhysicalJournalOpen = allocate(requirement, domain, null)

    internal fun allocate(
        requirement: LocalPhysicalJournalRequirementV1,
        domain: LocalPhysicalJournalDomain,
        absence: LocalPhysicalDiscoveryIndexStore.SealedAllocationAbsence?,
    ): LocalPhysicalJournalOpen {
        if (nativeCleanupUncertain) return LocalPhysicalJournalOpen.Held
        if (!validJournalInput {
            require(domain.domainProfile == requirement.domainProfile && domain.command == requirement.command &&
                requirement.scope == binding.scope && binding.deviceId ==
                (if (binding.role == LocalPhysicalSpoolRole.MASTER) requirement.masterDeviceId else requirement.clientDeviceId))
            domain.validateRequirement(requirement)
        })
            return LocalPhysicalJournalOpen.IdentityConflict
        val allocation = if (binding.role == LocalPhysicalSpoolRole.MASTER) requirement.masterAllocationId else requirement.clientAllocationId
        if (allocationGenerations.containsKey(allocation)) return LocalPhysicalJournalOpen.IdentityConflict
        // A sealed generation can still own this identifier. The open-generation map
        // cannot prove an unused identifier until the deferred catalogue has been checked.
        if (absence != null) absence.requireCurrent(this, allocation)
        else {
            nativeFiles.requireFullFileCensus()
            if (hasDeferredGenerations() && !materializeAllDeferredGenerations()) return LocalPhysicalJournalOpen.Held
        }
        if (allocationGenerations.containsKey(allocation)) return LocalPhysicalJournalOpen.IdentityConflict
        when (ensureActiveCapacity()) {
            null -> return LocalPhysicalJournalOpen.Held
            false -> return LocalPhysicalJournalOpen.Exhausted
            true -> Unit
        }
        var owned: PhysicalNativeOwnedFileV1? = null
        var transferred = false
        var answer: LocalPhysicalJournalOpen = LocalPhysicalJournalOpen.Held
        try {
            val selected = active
            answer = selected.access {
                if (allocationGenerations.containsKey(allocation)) return@access LocalPhysicalJournalOpen.IdentityConflict
                selected.requireCataloguePages()
                if (selected.containsVerifiedAllocation(allocation)) return@access LocalPhysicalJournalOpen.IdentityConflict
                val index = selected.readFirstVacantSlot() ?: return@access LocalPhysicalJournalOpen.Held
                val journalBinding = LocalPhysicalJournalBinding(requirement, binding, index, allocation)
                when (val opened = openNativeFile(physicalJournalNativeSpec(binding, PhysicalNativeLayoutV1.JOURNAL,
                    index, selected.generation, maxGenerations), null, true)) {
                    PhysicalNativeOpenV1.Busy -> return@access LocalPhysicalJournalOpen.Busy
                    PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return@access LocalPhysicalJournalOpen.Held
                    is PhysicalNativeOpenV1.Opened -> owned = opened.owned
                }
                val native = owned ?: error("physical.catalogue.native")
                val journal = initializePhysicalJournal(this, journalBinding, native, domain)
                val retained = selected.publish(index, journal.receipt)
                check(journalReceiptBytes(retained).contentEquals(journalReceiptBytes(journal.receipt)))
                allocationGenerations[allocation] = selected
                journal.markPublished()
                LocalPhysicalJournalOpen.Opened(journal)
            }
            transferred = answer is LocalPhysicalJournalOpen.Opened
        } catch (_: Exception) {
            answer = LocalPhysicalJournalOpen.Held
        } finally {
            if (!transferred && closeCatalogueNativeFile(owned?.file) == LocalPhysicalSpoolClose.HELD) {
                owned?.file?.let(::retainUnclosedFile)
                answer = LocalPhysicalJournalOpen.Held
            }
        }
        return answer
    }

    /** Exact original receipt comes from the AEAD catalogue family; never from the candidate journal. */
    public fun openExisting(allocationId: DomainId, domain: LocalPhysicalJournalDomain): LocalPhysicalJournalOpen {
        val generation = resolveGenerationForAllocation(allocationId) ?: return LocalPhysicalJournalOpen.Held
        return openExistingInResolvedGeneration(generation, allocationId, domain)
    }

    /** O(1) point rehydration when the caller holds an authenticated sealed-generation locator. */
    internal fun openExistingInGeneration(
        generationIndex: Int,
        allocationId: DomainId,
        domain: LocalPhysicalJournalDomain,
    ): LocalPhysicalJournalOpen {
        val generation = ensureGenerationMaterialized(generationIndex) ?: return LocalPhysicalJournalOpen.Held
        if (allocationGenerations[allocationId] !== generation) return LocalPhysicalJournalOpen.Held
        return openExistingInResolvedGeneration(generation, allocationId, domain)
    }

    private fun openExistingInResolvedGeneration(
        generation: PhysicalCatalogueGeneration,
        allocationId: DomainId,
        domain: LocalPhysicalJournalDomain,
    ): LocalPhysicalJournalOpen {
        if (nativeCleanupUncertain) return LocalPhysicalJournalOpen.Held
        var owned: PhysicalNativeOwnedFileV1? = null
        var transferred = false
        var answer: LocalPhysicalJournalOpen = LocalPhysicalJournalOpen.Held
        try {
            answer = generation.access {
                val receipt = generation.readExpectedReceipt(allocationId) ?: return@access LocalPhysicalJournalOpen.Held
                domain.validateRequirement(receipt.binding.requirement)
                when (val opened = openNativeFile(physicalJournalNativeSpec(binding, PhysicalNativeLayoutV1.JOURNAL,
                    receipt.binding.slotIndex, generation.generation, maxGenerations), receipt.nativeIdentity, false)) {
                    PhysicalNativeOpenV1.Busy -> return@access LocalPhysicalJournalOpen.Busy
                    PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return@access LocalPhysicalJournalOpen.Held
                    is PhysicalNativeOpenV1.Opened -> owned = opened.owned
                }
                val journal = reopenPhysicalJournal(this, receipt, owned ?: error("physical.catalogue.native"), domain)
                journal.markPublished()
                LocalPhysicalJournalOpen.Opened(journal)
            }
            transferred = answer is LocalPhysicalJournalOpen.Opened
        } catch (_: Exception) {
            answer = LocalPhysicalJournalOpen.Held
        } finally {
            if (!transferred && closeCatalogueNativeFile(owned?.file) == LocalPhysicalSpoolClose.HELD) {
                owned?.file?.let(::retainUnclosedFile)
                answer = LocalPhysicalJournalOpen.Held
            }
        }
        return answer
    }

    /** No eviction: native close retains descriptors/process claims while invocation leases exist. */
    public fun close(): LocalPhysicalSpoolClose {
        var complete = !unreturnedNativeOwner
        for (generation in generations) {
            if (generation.close() != LocalPhysicalSpoolClose.CLOSED) complete = false
        }
        for (file in unclosedFiles.toList()) {
            if (closeCatalogueNativeFile(file) != LocalPhysicalSpoolClose.CLOSED) complete = false
            else unclosedFiles.remove(file)
        }
        return if (complete) LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD
    }

    private fun retainUnclosedFile(file: PhysicalSpoolFile) {
        if (unclosedFiles.none { it === file }) unclosedFiles += file
    }

    private fun openNativeFile(
        spec: PhysicalNativeFileSpecV1,
        identity: LocalPhysicalSpoolNativeIdentity?,
        create: Boolean,
    ): PhysicalNativeOpenV1 {
        check(!nativeCleanupUncertain)
        unreturnedNativeOwner = true
        val opened = nativeFiles.open(spec, identity, create)
        if (opened !== PhysicalNativeOpenV1.Uncertain) unreturnedNativeOwner = false
        return opened
    }

    internal fun capture(onRetirement: () -> Unit): List<PhysicalSpoolLease>? =
        captureCopies(1, onRetirement)?.single()

    /** Separate actual native leases can share the same complete file census when they
     * are captured together, before any intervening work or publication. Each owner
     * releases its own captures; releasing one group cannot retire another. */
    internal fun captureCopies(copies: Int, onRetirement: () -> Unit): List<List<PhysicalSpoolLease>>? =
        captureCopies(copies, null, onRetirement)

    internal fun captureCopies(copies: Int, allocationId: DomainId?, onRetirement: () -> Unit): List<List<PhysicalSpoolLease>>? {
        check(copies in 1..2)
        if (nativeCleanupUncertain) return null
        val generationCount = generations.size
        val relevant = if (allocationId == null || requiredLeaseGenerations.size == generationCount) {
            generations.toList()
        } else {
            val selected = allocationGenerations[allocationId] ?: return null
            (requiredLeaseGenerations + selected).sortedBy { it.generation }
        }
        var transferred = false
        val held = arrayOfNulls<List<PhysicalSpoolLease>>(relevant.size)
        try {
            for (index in held.indices) {
                val gen = relevant[index]
                val verifyEntries = !(gen.generation == 0 && !gen0EntriesMaterialized)
                held[index] = gen.captureCopies(copies, onRetirement, verifyEntries = verifyEntries)
                    ?: error("physical.catalogue.lease")
            }
            val groups = List(copies) { owner ->
                buildList(2 * held.size) {
                    for (parent in held) {
                        val leases = checkNotNull(parent)
                        add(leases[2 * owner])
                        add(leases[2 * owner + 1])
                    }
                }
            }
            check(generations.size == generationCount)
            transferred = true
            return groups
        } finally {
            if (!transferred) {
                try { onRetirement() } finally {
                    var complete = true
                    for (leases in held) {
                        if (leases != null && !releasePhysicalSpoolLeases(leases)) complete = false
                    }
                    check(complete) { "physical.catalogue.lease_cleanup" }
                }
            }
        }
    }

    /** A durable seal with no remaining active evidence permits later captures for other
     * generations to omit this generation. A capture of an original here still takes its leases. */
    internal fun acceptSettledGenerationSeal(seal: LocalPhysicalDiscoverySealResult.Sealed) {
        val segment = seal.segment
        if (segment.retainedActiveSlots.isNotEmpty()) return
        val generation = requiredLeaseGenerations.singleOrNull { it.generation == segment.generation } ?: return
        val descriptor = seal.manifest.descriptors.single { it.generation == segment.generation }
        check(descriptor.segmentDigest == segment.segmentDigest && descriptor.retainedActiveCount == 0)
        val expectedDigest = when (binding.role) {
            LocalPhysicalSpoolRole.MASTER -> {
                check(seal.root.masterCatalogue == binding)
                descriptor.masterGenerationRootDigest
            }
            LocalPhysicalSpoolRole.CLIENT -> {
                check(seal.root.clientCatalogue == binding)
                descriptor.clientGenerationRootDigest
            }
        }
        check(generation !== active && generation.root.rootDigest == expectedDigest)
        check(seal.root.isGenerationSealed(segment.generation))
        dormantLeaseGenerations.add(segment.generation)
        requiredLeaseGenerations.remove(generation)
        nativeFiles.useSelectedFileCensus()
    }

    internal fun isAllocationInRetirableGeneration(id: DomainId): Boolean =
        allocationGenerations[id]?.let(::canRetireSealedGeneration) == true

    private fun canRetireSealedGeneration(generation: PhysicalCatalogueGeneration): Boolean =
        generation !== active && generation.generation != 0 && generation.generation in dormantLeaseGenerations &&
            generation.anchor.file.canCloseArchivedFile() && generation.catalogue.file.canCloseArchivedFile()

    /**
     * Retire only catalogue descriptors already covered by a durable seal. The original
     * generation remains available by its authenticated locator. Retain generation zero
     * for the installation anchor and leave every generation referenced by a live lease
     * or a cached journal open. Imported originals can still need financial application.
     * The caller owns the same gate mutex used for catalogue access and lease capture.
     */
    internal fun closeIdleSealedGenerations(openedJournalIds: Set<DomainId>): Boolean {
        if (nativeCleanupUncertain) return false
        val tip = active
        val candidates = generations.filter { generation ->
            canRetireSealedGeneration(generation) && generation.knownAllocationIds().none(openedJournalIds::contains)
        }
        for (generation in candidates) {
            check(generation !in requiredLeaseGenerations && generation.generation !in deferredGenerations)
            if (generation.close() != LocalPhysicalSpoolClose.CLOSED) return false
            for (id in generation.knownAllocationIds()) check(allocationGenerations.remove(id) === generation)
            check(generations.remove(generation))
            deferredGenerations[generation.generation] = generation.root.rootDigest
            activeIndex = generations.indexOf(tip).also { check(it >= 0) }
        }
        return true
    }

    /** Use only after checking the active catalogue and the exact pinned archive watermark. */
    internal fun confirmDeferredArchiveLeaseCut(sealed: Map<Int, PayloadDigest>) {
        for ((generation, digest) in sealed) {
            check(generation < active.generation && generationRootDigest(generation) == digest)
            dormantLeaseGenerations += generation
        }
        requiredLeaseGenerations.removeAll { it.generation in dormantLeaseGenerations }
        if (sealed.isNotEmpty()) nativeFiles.useSelectedFileCensus()
    }

    /** Authenticated bounded existing selectors for the installed restart pump; never a UI read. */
    internal fun retainedAllocationSelectors(): List<DomainId>? {
        if (!materializeAllDeferredGenerations()) return null
        return allocationGenerations.keys.toList()
    }

    internal data class RetainedIntakePage(val selectors: List<DomainId>, val nextGeneration: Int)

    internal data class ScheduledRetainedIntakePage(
        val generation: Int,
        val selectors: List<DomainId>,
        val nextHistoricalGeneration: Int,
        val nextVisitActive: Boolean,
    )

    /** Advisory work selection over one already verified generation. Acquisition still
     * rechecks the exact original; an unmaterialized catalogue needs exhaustive discovery. */
    internal fun retainedIntakePage(generationIndex: Int): RetainedIntakePage? {
        if (hasDeferredGenerations()) return null
        val generation = generations.getOrNull(generationIndex) ?: return null
        if (generation.generation != generationIndex) return null
        val selectors = generation.knownAllocationIds()
        if (selectors.any { allocationGenerations[it] !== generation }) return null
        nativeFiles.requireFullFileCensus()
        return RetainedIntakePage(selectors, (generationIndex + 1) % generations.size)
    }

    /** Advisory one-generation scheduler selection. When sealed historical generations exist,
     * alternates between the active newest generation (keeping active revisit bounded to <=2
     * ticks at any history size) and one round-robin historical generation without starvation. */
    internal fun retainedIntakeScheduledPage(
        historicalGeneration: Int,
        visitActive: Boolean,
    ): ScheduledRetainedIntakePage? {
        if (hasDeferredGenerations() || generations.isEmpty()) return null
        val activeIndex = generations.lastIndex
        if (activeIndex == 0) {
            val page = retainedIntakePage(0) ?: return null
            return ScheduledRetainedIntakePage(0, page.selectors, 0, true)
        }
        val selectedIndex = if (visitActive) activeIndex else historicalGeneration.mod(activeIndex)
        val page = retainedIntakePage(selectedIndex) ?: return null
        val nextHistorical = if (visitActive) historicalGeneration.mod(activeIndex) else (selectedIndex + 1) % activeIndex
        return ScheduledRetainedIntakePage(selectedIndex, page.selectors, nextHistorical, !visitActive)
    }

    /** In a verified cut, all sealed slots are accounted by the archive or its retained active set. */
    internal fun openedUnsealedAllocationSelectors(root: LocalPhysicalDiscoveryRootV1): List<DomainId> {
        check(binding == root.masterCatalogue || binding == root.clientCatalogue)
        return requiredLeaseGenerations.flatMap { generation ->
            if (root.isGenerationSealed(generation.generation)) emptyList() else generation.knownAllocationIds()
        }
    }

    /** Current active generation index and authenticated root digest for shadow index watermarking. */
    internal fun catalogueWatermark(): Pair<Int, PayloadDigest> = active.generation to active.root.rootDigest

    /** Authenticated commitment over the active generation's header + 128 encrypted slot frames. */
    internal fun catalogueTipEntriesDigest(): PayloadDigest = active.tipEntriesDigest()

    internal fun planFreshAppend(allocationId: DomainId): LocalPhysicalCatalogueAppendPlan? {
        if (allocationGenerations.containsKey(allocationId)) return null
        val parent = active
        return LocalPhysicalCatalogueAppendPlan(binding, allocationId, parent.generation, parent.root.rootDigest,
            parent.tipEntriesDigest(), parent.vacantAppendFrame())
    }

    /** Projects the landed catalogue back to its exact authenticated pre-append image. */
    internal fun requireAppend(plan: LocalPhysicalCatalogueAppendPlan, receipt: LocalPhysicalJournalReceipt) {
        val child = active
        check(plan.owner == binding && receipt.binding.owner == binding && receipt.binding.allocationId == plan.allocationId &&
            allocationGenerations[plan.allocationId] === child)
        val vacant = plan.vacantCell
        if (vacant != null) {
            check(child.generation == plan.predecessorGeneration && child.root.rootDigest == plan.predecessorRoot &&
                receipt.binding.slotIndex == vacant.first &&
                child.tipEntriesDigest(vacant) == plan.predecessorEntries)
        } else {
            val parent = generations.single { it.generation == plan.predecessorGeneration }
            check(child.generation == parent.generation + 1 && child.root.predecessor == plan.predecessorRoot &&
                parent.root.rootDigest == plan.predecessorRoot && parent.tipEntriesDigest() == plan.predecessorEntries &&
                receipt.binding.slotIndex == 0 && child.knownAllocationIds() == listOf(plan.allocationId))
        }
    }

    /** The pending slot can be vacant or hold the exact planned receipt, at most one generation ahead. */
    internal fun readPendingAppend(plan: LocalPhysicalCatalogueAppendPlan): LocalPhysicalJournalReceipt? {
        val generation = active
        check(plan.owner == binding)
        val vacancy = plan.vacantCell
        if (vacancy == null) {
            val predecessor = generations.single { it.generation == plan.predecessorGeneration }
            check(predecessor.root.rootDigest == plan.predecessorRoot &&
                predecessor.tipEntriesDigest() == plan.predecessorEntries && predecessor.vacantAppendFrame() == null)
            if (generation === predecessor) return null
            check(generation.generation == predecessor.generation + 1 && generation.root.predecessor == plan.predecessorRoot)
            val entries = generation.readEntries()
            val first = entries.first()
            if (first == null) {
                check(entries.all { it == null }) { "physical.catalogue.pending_successor_unfilled" }
            } else {
                requireAppend(plan, first)
            }
            return first
        }
        check(generation.generation == plan.predecessorGeneration && generation.root.rootDigest == plan.predecessorRoot)
        val entry = generation.readEntries()[vacancy.first]
        if (entry == null) {
            check(generation.tipEntriesDigest() == plan.predecessorEntries && generation.vacantAppendFrame() == vacancy)
        } else requireAppend(plan, entry)
        return entry
    }

    /**
     * Verifies that [active] is the exact empty successor generation (`predecessorGeneration + 1`)
     * linking to the full [predecessorRoot]/[predecessorEntries], and returns its slot-0 vacant frame.
     */
    internal fun emptySuccessorSlot0VacantFrame(
        predecessorGeneration: Int,
        predecessorRoot: PayloadDigest,
        predecessorEntries: PayloadDigest,
    ): PayloadDigest? {
        val generation = active
        val predecessor = generations.singleOrNull { it.generation == predecessorGeneration } ?: return null
        if (generation === predecessor || generation.generation != predecessorGeneration + 1) return null
        check(predecessor.root.rootDigest == predecessorRoot &&
            predecessor.tipEntriesDigest() == predecessorEntries && predecessor.vacantAppendFrame() == null)
        check(generation.root.predecessor == predecessorRoot)
        val entries = generation.readEntries()
        check(entries.all { it == null }) { "physical.catalogue.pending_successor_unfilled" }
        val vacant = generation.vacantAppendFrame() ?: error("physical.catalogue.pending_successor_unfilled")
        check(vacant.first == 0)
        return vacant.second
    }

    /** Exact authenticated root digest for generation [generation], or null if not opened/present. */
    internal fun generationRootDigest(generation: Int): PayloadDigest? =
        generations.singleOrNull { it.generation == generation }?.root?.rootDigest
            ?: deferredGenerations[generation]

    /** Exact catalogue generation owning an already-allocated ID, or null if absent. */
    internal fun allocationGeneration(allocationId: DomainId): Int? =
        resolveGenerationForAllocation(allocationId)?.generation

    internal fun hasDeferredGenerations(): Boolean = !gen0EntriesMaterialized || deferredGenerations.isNotEmpty()

    /** Materializes every deferred sealed generation so fallback exhaustive verification sees 100% of generations. */
    internal fun materializeAllDeferredGenerations(): Boolean {
        nativeFiles.requireFullFileCensus()
        if (!gen0EntriesMaterialized) {
            if (ensureGenerationMaterialized(0) == null) return false
        }
        for (genIndex in deferredGenerations.keys.sorted()) {
            if (ensureGenerationMaterialized(genIndex) == null) return false
        }
        return !hasDeferredGenerations()
    }

    private fun resolveGenerationForAllocation(allocationId: DomainId): PhysicalCatalogueGeneration? {
        allocationGenerations[allocationId]?.let { return it }
        if (!gen0EntriesMaterialized) {
            ensureGenerationMaterialized(0)
            allocationGenerations[allocationId]?.let { return it }
        }
        if (deferredGenerations.isNotEmpty()) {
            for (genIndex in deferredGenerations.keys.sorted()) {
                ensureGenerationMaterialized(genIndex)
                allocationGenerations[allocationId]?.let { return it }
            }
        }
        return null
    }

    internal fun ensureGenerationMaterialized(generationIndex: Int): PhysicalCatalogueGeneration? {
        if (nativeCleanupUncertain) return null
        if (generationIndex == 0) {
            val gen0 = generations.first()
            if (!gen0EntriesMaterialized) {
                try {
                    gen0.establish()
                    val ids = gen0.knownAllocationIds()
                    check(ids.none(allocationGenerations::containsKey)) { "physical.catalogue.duplicate_allocation" }
                    for (id in ids) allocationGenerations[id] = gen0
                    gen0EntriesMaterialized = true
                } catch (_: Exception) {
                    return null
                }
            }
            return gen0
        }
        generations.singleOrNull { it.generation == generationIndex }?.let { return it }
        val expectedRootDigest = deferredGenerations[generationIndex] ?: return null
        var anchor: PhysicalNativeOwnedFileV1? = null
        var catalogue: PhysicalNativeOwnedFileV1? = null
        var transferred = false
        try {
            when (val opened = openNativeFile(physicalJournalNativeSpec(binding, PhysicalNativeLayoutV1.ANCHOR,
                generation = generationIndex, maxGenerations = maxGenerations), null, false)) {
                is PhysicalNativeOpenV1.Opened -> anchor = opened.owned
                PhysicalNativeOpenV1.Busy, PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return null
            }
            val a = anchor ?: return null
            val decoded = (a.file.access {
                a.file.read(0, LocalPhysicalJournalFormatV1.CELL_BYTES).withSpoolBytes { encrypted ->
                    val bytes = journalOpen(a.cipher, "catalogue-anchor", catalogueAnchorBinding(binding, a.native), 0,
                        LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, null, encrypted) ?: error("physical.catalogue.anchor")
                    bytes.withSpoolBytes { readCatalogueRoot(binding, a.native, it, maxGenerations) }
                }
            } as? PhysicalSpoolAccess.Value)?.value ?: return null
            check(decoded.generation == generationIndex && decoded.rootDigest == expectedRootDigest)
            when (val opened = openNativeFile(physicalJournalNativeSpec(binding, PhysicalNativeLayoutV1.CATALOGUE,
                generation = generationIndex, maxGenerations = maxGenerations), decoded.catalogue, false)) {
                is PhysicalNativeOpenV1.Opened -> catalogue = opened.owned
                PhysicalNativeOpenV1.Busy, PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return null
            }
            val c = catalogue ?: return null
            check(c.native.cryptographyIdentity == a.native.cryptographyIdentity && c.native.profile == a.native.profile)
            val materialized = PhysicalCatalogueGeneration(binding, decoded, a, c)
            materialized.establish()
            val ids = materialized.knownAllocationIds()
            check(ids.none(allocationGenerations::containsKey)) { "physical.catalogue.duplicate_allocation" }
            val activeRef = active
            for (id in ids) allocationGenerations[id] = materialized
            generations.add(materialized)
            if (generationIndex !in dormantLeaseGenerations) requiredLeaseGenerations.add(materialized)
            generations.sortBy { it.generation }
            activeIndex = generations.indexOfFirst { it === activeRef }
            deferredGenerations.remove(generationIndex)
            transferred = true
            return materialized
        } catch (_: Exception) {
            return null
        } finally {
            if (!transferred) {
                catalogue?.file?.let { file ->
                    if (closeCatalogueNativeFile(file) != LocalPhysicalSpoolClose.CLOSED) retainUnclosedFile(file)
                }
                anchor?.file?.let { file ->
                    if (closeCatalogueNativeFile(file) != LocalPhysicalSpoolClose.CLOSED) retainUnclosedFile(file)
                }
            }
        }
    }

    /** Service-owned exact lookup only. No journal scan/adoption, allocation, or learned receipt. */
    internal fun readExpectedReceipt(allocationId: DomainId, selectedGeneration: Int? = null): LocalPhysicalJournalReceipt? {
        if (nativeCleanupUncertain) return null
        val generation = if (selectedGeneration != null) {
            val materialized = ensureGenerationMaterialized(selectedGeneration) ?: return null
            if (allocationGenerations[allocationId] !== materialized) return null
            materialized
        } else resolveGenerationForAllocation(allocationId) ?: return null
        val outer = generation.anchor.file.access {
            generation.verifyAnchor()
            val inner = generation.catalogue.file.access {
                val receipt = generation.readExpectedReceipt(allocationId)
                generation.verifyCatalogueHeader()
                receipt
            }
            generation.verifyAnchor()
            inner
        }
        if (outer !is PhysicalSpoolAccess.Value) return null
        return when (val inner = outer.value) {
            is PhysicalSpoolAccess.Value -> inner.value
            else -> null
        }
    }

    internal fun nativeFileCensus(): LocalPhysicalCatalogueNativeCensus {
        val anchors = mutableSetOf<String>()
        val catalogues = mutableSetOf<String>()
        val journals = mutableMapOf<Int, MutableSet<String>>()
        for (generation in generations) {
            anchors += PhysicalNativeLayoutV1.ANCHOR.generationFilename(generation.generation, maxGenerations)
            catalogues += PhysicalNativeLayoutV1.CATALOGUE.generationFilename(generation.generation, maxGenerations)
            if (generation.generation == 0 && !gen0EntriesMaterialized) {
                // Sealed closed generation 0 has exact 128-slot coverage proven by archive sealing;
                // directory census still proves every one of its 128 original journal files exists.
                val jName = PhysicalNativeLayoutV1.JOURNAL.generationFilename(0, maxGenerations)
                for (slot in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
                    journals.getOrPut(slot) { mutableSetOf() } += jName
                }
            } else {
                val generationFiles = generation.readEntries()
                for (receipt in generationFiles.filterNotNull()) {
                    journals.getOrPut(receipt.binding.slotIndex) { mutableSetOf() } +=
                        PhysicalNativeLayoutV1.JOURNAL.generationFilename(generation.generation, maxGenerations)
                }
            }
        }
        for (gen in deferredGenerations.keys) {
            anchors += PhysicalNativeLayoutV1.ANCHOR.generationFilename(gen, maxGenerations)
            catalogues += PhysicalNativeLayoutV1.CATALOGUE.generationFilename(gen, maxGenerations)
            val jName = PhysicalNativeLayoutV1.JOURNAL.generationFilename(gen, maxGenerations)
            for (slot in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
                journals.getOrPut(slot) { mutableSetOf() } += jName
            }
        }
        return LocalPhysicalCatalogueNativeCensus(anchors.toSet(), catalogues.toSet(),
            journals.mapValues { it.value.toSet() })
    }

    internal fun selectedNativeFileCensus(): Pair<LocalPhysicalCatalogueNativeCensus, Set<Int>> {
        val opened = generations.filter { it.generation != 0 || gen0EntriesMaterialized }
        val numbers = opened.map { it.generation }.toSet()
        check(numbers.size == opened.size && active.generation in numbers)
        val anchors = numbers.map { PhysicalNativeLayoutV1.ANCHOR.generationFilename(it, maxGenerations) }.toSet()
        val catalogues = numbers.map { PhysicalNativeLayoutV1.CATALOGUE.generationFilename(it, maxGenerations) }.toSet()
        val journals = mutableMapOf<Int, MutableSet<String>>()
        for (generation in opened) {
            for (receipt in generation.readEntries().filterNotNull()) {
                journals.getOrPut(receipt.binding.slotIndex) { mutableSetOf() } +=
                    PhysicalNativeLayoutV1.JOURNAL.generationFilename(generation.generation, maxGenerations)
            }
        }
        return LocalPhysicalCatalogueNativeCensus(anchors, catalogues, journals.mapValues { it.value.toSet() }) to numbers
    }

    internal fun establish() {
        for (generation in generations) {
            if (generation.generation == 0 && !gen0EntriesMaterialized) {
                val result = generation.anchor.file.access {
                    generation.verifyAnchor()
                    val inner = generation.catalogue.file.access { generation.verifyCatalogueHeader() }
                    check(inner is PhysicalSpoolAccess.Value)
                    generation.verifyAnchor()
                }
                check(result is PhysicalSpoolAccess.Value)
                continue
            }
            val result = generation.anchor.file.access {
                generation.verifyAnchor()
                when (val inner = generation.catalogue.file.access {
                    generation.readEntries()
                    generation.catalogue.file.force()
                    generation.verifyCatalogueHeader()
                }) {
                    is PhysicalSpoolAccess.Value -> Unit
                    else -> error("physical.catalogue.open")
                }
                generation.anchor.file.force()
                generation.verifyAnchor()
            }
            check(result is PhysicalSpoolAccess.Value)
        }
    }

    /**
     * True when the active generation has a vacant slot. False only when the bounded family is
     * exhausted. Null means a successor could not be created/established certainly; dependent
     * work stays HELD rather than adopting a torn generation or reusing an old entry.
     */
    private fun ensureActiveCapacity(): Boolean? {
        val selected = active
        val outer = generations.first().anchor.file.access {
            generations.first().verifyAnchor()
            val free = when (val inner = selected.catalogue.file.access {
                selected.hasVacantEntry()
            }) {
                is PhysicalSpoolAccess.Value -> inner.value
                PhysicalSpoolAccess.Busy -> null
                PhysicalSpoolAccess.Held -> null
            }
            val answer = when (free) {
                null -> null
                true -> true
                false -> if (generations.size + deferredGenerations.size >= maxGenerations) false
                    else createSuccessor(selected)?.let { successor ->
                        generations += successor
                        requiredLeaseGenerations.add(successor)
                        activeIndex = generations.lastIndex
                        true
                    }
            }
            generations.first().verifyAnchor()
            answer
        }
        if (outer !is PhysicalSpoolAccess.Value) return null
        return outer.value
    }

    private fun createSuccessor(previous: PhysicalCatalogueGeneration): PhysicalCatalogueGeneration? {
        if (nativeCleanupUncertain) return null
        val nextGeneration = previous.generation + 1
        if (nextGeneration >= maxGenerations) return null
        var anchor: PhysicalNativeOwnedFileV1? = null
        var catalogue: PhysicalNativeOwnedFileV1? = null
        var transferred = false
        try {
            when (val opened = openNativeFile(physicalJournalNativeSpec(binding, PhysicalNativeLayoutV1.ANCHOR,
                generation = nextGeneration, maxGenerations = maxGenerations), null, true)) {
                PhysicalNativeOpenV1.Busy, PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return null
                is PhysicalNativeOpenV1.Opened -> anchor = opened.owned
            }
            when (val opened = openNativeFile(physicalJournalNativeSpec(binding, PhysicalNativeLayoutV1.CATALOGUE,
                generation = nextGeneration, maxGenerations = maxGenerations), null, true)) {
                PhysicalNativeOpenV1.Busy, PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return null
                is PhysicalNativeOpenV1.Opened -> catalogue = opened.owned
            }
            val a = anchor ?: error("physical.catalogue.anchor")
            val c = catalogue ?: error("physical.catalogue.file")
            check(c.native.cryptographyIdentity == a.native.cryptographyIdentity && c.native.profile == a.native.profile)
            val initialized = initializeCatalogue(binding, a, c, nextGeneration, previous.root.rootDigest, maxGenerations)
            val value = PhysicalCatalogueGeneration(binding, initialized.root, a, c)
            value.establishInitialized(initialized)
            transferred = true
            return value
        } catch (_: Exception) {
            return null
        } finally {
            if (!transferred) {
                catalogue?.file?.let { file ->
                    if (closeCatalogueNativeFile(file) != LocalPhysicalSpoolClose.CLOSED) retainUnclosedFile(file)
                }
                anchor?.file?.let { file ->
                    if (closeCatalogueNativeFile(file) != LocalPhysicalSpoolClose.CLOSED) retainUnclosedFile(file)
                }
            }
        }
    }

    override fun toString(): String = "LocalPhysicalAllocationCatalogueV1([REDACTED])"
}

internal fun createPhysicalCatalogue(
    owner: LocalPhysicalCatalogueBinding,
    files: PhysicalJournalNativeFilesV1,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
): LocalPhysicalCatalogueOpen = acquirePhysicalCatalogue(owner, files, true, emptyMap(), maxGenerations)

internal fun openPhysicalCatalogue(
    owner: LocalPhysicalCatalogueBinding,
    files: PhysicalJournalNativeFilesV1,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
): LocalPhysicalCatalogueOpen = acquirePhysicalCatalogue(owner, files, false, emptyMap(), maxGenerations)

/**
 * The sealed generation digests were selected from the pinned bucket manifests. Each open
 * generation must link to the preceding sealed or open digest. The active tip always opens in full.
 */
internal fun openPhysicalCatalogueWithSealedGenerations(
    owner: LocalPhysicalCatalogueBinding,
    files: PhysicalJournalNativeFilesV1,
    sealedClosedGenerations: Map<Int, PayloadDigest>,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    pinnedTip: Int? = null,
): LocalPhysicalCatalogueOpen = acquirePhysicalCatalogue(owner, files, false, sealedClosedGenerations, maxGenerations, pinnedTip)

private fun acquirePhysicalCatalogue(
    owner: LocalPhysicalCatalogueBinding,
    files: PhysicalJournalNativeFilesV1,
    create: Boolean,
    sealedClosedGenerations: Map<Int, PayloadDigest>,
    maxGenerations: Int,
    pinnedTip: Int? = null,
): LocalPhysicalCatalogueOpen {
    var anchor: PhysicalNativeOwnedFileV1? = null
    var catalogue: PhysicalNativeOwnedFileV1? = null
    var transferred = false
    val generations = mutableListOf<PhysicalCatalogueGeneration>()
    val deferred = LinkedHashMap<Int, PayloadDigest>()
    var result: LocalPhysicalCatalogueOpen = LocalPhysicalCatalogueOpen.Held
    try {
        // Do not return from this function before cleanup has had the final word. A busy
        // second open followed by an uncertain first-file close must be HELD, not BUSY.
        result = run acquire@ {
            when (val opened = files.open(physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.ANCHOR,
                maxGenerations = maxGenerations), null, create)) {
                PhysicalNativeOpenV1.Busy -> return@acquire LocalPhysicalCatalogueOpen.Busy
                PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return@acquire LocalPhysicalCatalogueOpen.Held
                is PhysicalNativeOpenV1.Opened -> anchor = opened.owned
            }
            val a = anchor ?: error("physical.catalogue.anchor")
            var root: PhysicalCatalogueRoot? = null
            if (!create) {
                val decoded = a.file.access {
                    a.file.read(0, LocalPhysicalJournalFormatV1.CELL_BYTES).withSpoolBytes { encrypted ->
                        val bytes = journalOpen(a.cipher, "catalogue-anchor", catalogueAnchorBinding(owner, a.native), 0,
                            LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, null, encrypted) ?: error("physical.catalogue.anchor")
                        bytes.withSpoolBytes { readCatalogueRoot(owner, a.native, it, maxGenerations) }
                    }
                }
                val selectedRoot = (decoded as? PhysicalSpoolAccess.Value)?.value ?: error("physical.catalogue.anchor")
                check(selectedRoot.generation == 0)
                sealedClosedGenerations[0]?.let { check(selectedRoot.rootDigest == it) }
                root = selectedRoot
            }
            when (val opened = files.open(physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE,
                maxGenerations = maxGenerations), root?.catalogue, create)) {
                PhysicalNativeOpenV1.Busy -> return@acquire LocalPhysicalCatalogueOpen.Busy
                PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> return@acquire LocalPhysicalCatalogueOpen.Held
                is PhysicalNativeOpenV1.Opened -> catalogue = opened.owned
            }
            val c = catalogue ?: error("physical.catalogue.file")
            check(c.native.cryptographyIdentity == a.native.cryptographyIdentity && c.native.profile == a.native.profile)
            val initialized = if (create) initializeCatalogue(owner, a, c, maxGenerations = maxGenerations) else null
            if (initialized != null) root = initialized.root
            // Register each opened generation before discovery can acquire another owner.
            val gen0 = PhysicalCatalogueGeneration(owner, root ?: error("physical.catalogue.root"), a, c)
            generations += gen0
            val value = if (initialized != null) {
                gen0.establishInitialized(initialized)
                LocalPhysicalAllocationCatalogue(
                    owner, files, generations, deferred,
                    initialSkipGen0EntryScan = false,
                    maxGenerations = maxGenerations,
                    initialEstablishedEmpty = true,
                )
            } else {
                val maximum = discoverSuccessors(owner, files, generations, deferred, sealedClosedGenerations, maxGenerations, pinnedTip)
                val skipGen0Scan = maximum > 0 && 0 in sealedClosedGenerations
                if (skipGen0Scan) {
                    val verified = gen0.anchor.file.access {
                        gen0.anchor.cipher.withVerifiedKeyBatch {
                            gen0.verifyAnchor()
                            val inner = gen0.catalogue.file.access {
                                gen0.catalogue.cipher.withVerifiedKeyBatch { gen0.verifyCatalogueHeader() }
                            }
                            check(inner is PhysicalSpoolAccess.Value)
                            gen0.verifyAnchor()
                        }
                    }
                    check(verified is PhysicalSpoolAccess.Value)
                } else {
                    gen0.establish()
                }
                LocalPhysicalAllocationCatalogue(owner, files, generations, deferred, skipGen0Scan, maxGenerations)
            }
            LocalPhysicalCatalogueOpen.Opened(value)
        }
        transferred = result is LocalPhysicalCatalogueOpen.Opened
    } catch (failure: Exception) {
        com.ukkera.pos.database.reportLocalMasterRpcReadFailure(
            com.ukkera.pos.database.LocalMasterRpcReadStage.PHYSICAL_CATALOGUE_ACQUIRE, failure)
        result = LocalPhysicalCatalogueOpen.Held
    } finally {
        if (!transferred) {
            var complete = true
            // Discovery may have transferred several successors before a later generation fails.
            // Their native owners must participate in cleanup even though no family was returned.
            for (generation in generations.asReversed()) {
                if (generation.close() != LocalPhysicalSpoolClose.CLOSED) complete = false
            }
            if (generations.isEmpty()) {
                val c = closeCatalogueNativeFile(catalogue?.file)
                val a = closeCatalogueNativeFile(anchor?.file)
                if (c == LocalPhysicalSpoolClose.HELD || a == LocalPhysicalSpoolClose.HELD) complete = false
            }
            if (!complete) result = LocalPhysicalCatalogueOpen.Held
        }
    }
    return result
}

private fun discoverSuccessors(
    owner: LocalPhysicalCatalogueBinding,
    files: PhysicalJournalNativeFilesV1,
    generations: MutableList<PhysicalCatalogueGeneration>,
    deferred: MutableMap<Int, PayloadDigest>,
    sealedClosedGenerations: Map<Int, PayloadDigest>,
    maxGenerations: Int,
    pinnedTip: Int?,
): Int {
    val maximum = pinnedTip ?: catalogueFamilyTip(owner, files, generations.single().root, maxGenerations)
    check(maximum in 0 until maxGenerations)
    if (pinnedTip != null) check(sealedClosedGenerations.isNotEmpty() && sealedClosedGenerations.keys.all { it < pinnedTip })
    var previousRootDigest = generations.single().root.rootDigest
    for (generationIndex in 1..maximum) {
        val sealedDigest = sealedClosedGenerations[generationIndex]
        if (generationIndex < maximum && sealedDigest != null) {
            deferred[generationIndex] = sealedDigest
            previousRootDigest = sealedDigest
            continue
        }
        previousRootDigest = openCatalogueSuccessor(owner, files, generations, generationIndex, previousRootDigest, maxGenerations)
    }
    return maximum
}

private fun catalogueFamilyTip(owner: LocalPhysicalCatalogueBinding, files: PhysicalJournalNativeFilesV1,
    first: PhysicalCatalogueRoot, maxGenerations: Int): Int {
    val catalogueNames = files.list(physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE,
        maxGenerations = maxGenerations),
        first.catalogue.directoryIdentity)
        ?: error("physical.catalogue.census")
    val anchorNames = files.list(physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.ANCHOR,
        maxGenerations = maxGenerations),
        first.anchor.directoryIdentity)
        ?: error("physical.catalogue.census")
    check(catalogueNames.size <= maxGenerations && anchorNames.size <= maxGenerations)
    val catalogueGenerations = catalogueNames.map { PhysicalNativeLayoutV1.CATALOGUE.generationOf(it, maxGenerations) ?: error("physical.catalogue.census") }
    val anchorGenerations = anchorNames.map { PhysicalNativeLayoutV1.ANCHOR.generationOf(it, maxGenerations) ?: error("physical.catalogue.census") }
    val generationsObserved = catalogueGenerations.toSet()
    check(generationsObserved == anchorGenerations.toSet() &&
        generationsObserved.size == catalogueGenerations.size && generationsObserved.size == anchorGenerations.size)
    check(generationsObserved.contains(0))
    val maximum = generationsObserved.max()
    check(generationsObserved == (0..maximum).toSet() && maximum < maxGenerations)
    return maximum
}

private fun openCatalogueSuccessor(owner: LocalPhysicalCatalogueBinding, files: PhysicalJournalNativeFilesV1,
    generations: MutableList<PhysicalCatalogueGeneration>, generationIndex: Int, previousRootDigest: PayloadDigest,
    maxGenerations: Int): PayloadDigest {
    var anchor: PhysicalNativeOwnedFileV1? = null
    var catalogue: PhysicalNativeOwnedFileV1? = null
    var transferred = false
    try {
        when (val opened = files.open(physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.ANCHOR,
            generation = generationIndex, maxGenerations = maxGenerations), null, false)) {
            PhysicalNativeOpenV1.Busy -> error("physical.catalogue.census")
            PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> error("physical.catalogue.census")
            is PhysicalNativeOpenV1.Opened -> anchor = opened.owned
        }
        val a = anchor ?: error("physical.catalogue.anchor")
        val root = a.file.access {
            a.file.read(0, LocalPhysicalJournalFormatV1.CELL_BYTES).withSpoolBytes { encrypted ->
                val bytes = journalOpen(a.cipher, "catalogue-anchor", catalogueAnchorBinding(owner, a.native), 0,
                    LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, null, encrypted) ?: error("physical.catalogue.anchor")
                bytes.withSpoolBytes { readCatalogueRoot(owner, a.native, it, maxGenerations) }
            }
        }
        val decoded = (root as? PhysicalSpoolAccess.Value)?.value ?: error("physical.catalogue.anchor")
        check(decoded.generation == generationIndex && decoded.predecessor == previousRootDigest)
        when (val opened = files.open(physicalJournalNativeSpec(owner, PhysicalNativeLayoutV1.CATALOGUE,
            generation = generationIndex, maxGenerations = maxGenerations), decoded.catalogue, false)) {
            PhysicalNativeOpenV1.Busy -> error("physical.catalogue.census")
            PhysicalNativeOpenV1.Held, PhysicalNativeOpenV1.Uncertain -> error("physical.catalogue.census")
            is PhysicalNativeOpenV1.Opened -> catalogue = opened.owned
        }
        val c = catalogue ?: error("physical.catalogue.file")
        check(c.native.cryptographyIdentity == a.native.cryptographyIdentity && c.native.profile == a.native.profile)
        val value = PhysicalCatalogueGeneration(owner, decoded, a, c)
        value.establish()
        generations += value
        transferred = true
        return decoded.rootDigest
    } finally {
        if (!transferred) {
            closeCatalogueNativeFile(catalogue?.file)
            closeCatalogueNativeFile(anchor?.file)
        }
    }
}

internal class InitializedCatalogueVerification(
    val root: PhysicalCatalogueRoot,
    val expectedFrames: List<PayloadDigest>,
    val expectedPages: List<PayloadDigest>,
    val usedNonces: Set<String>,
)

private class InitializedCatalogueSeed(
    val root: PhysicalCatalogueRoot,
    val expectedFrames: List<PayloadDigest>,
    val expectedPages: List<PayloadDigest>,
    val catalogueNonces: Set<String>,
    val allNonces: MutableSet<String>,
)

private fun initializeCatalogue(
    owner: LocalPhysicalCatalogueBinding,
    anchor: PhysicalNativeOwnedFileV1,
    catalogue: PhysicalNativeOwnedFileV1,
    generation: Int = 0,
    predecessor: PayloadDigest? = null,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
): InitializedCatalogueVerification {
    val vacancyKey = physicalSpoolSecureRandomBytes(PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES)
    val header = catalogueHeader(owner, anchor.native, catalogue.native, vacancyKey)
    val digest = sha256(header)
    val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
    val slotCount = LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
    val all = ByteArray(LocalPhysicalJournalFormatV1.CATALOGUE_BYTES)
    var first: ByteArray? = null
    var createdRoot: PhysicalCatalogueRoot? = null
    var transferred = false
    try {
        val seed = catalogue.cipher.withVerifiedKeyBatch {
            val sealedHeader = journalSeal(catalogue.cipher, "catalogue", digest, 0, LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES, null, header)
            first = sealedHeader
            val headerDigest = sha256(sealedHeader)
            val root = PhysicalCatalogueRoot(owner, anchor.native, catalogue.native, headerDigest, generation, predecessor, maxGenerations, vacancyKey)
            createdRoot = root
            sealedHeader.copyInto(all)
            val frameDigests = ArrayList<PayloadDigest>(slotCount + 1)
            frameDigests += headerDigest
            val seen = mutableSetOf(physicalSpoolNonceIdentity(sealedHeader))
            for (index in 1..slotCount) {
                sealCatalogueVacantCellV2(vacancyKey, digest, index, headerDigest).withSpoolBytes { vacant ->
                    check(seen.add(catalogueCellNonceIdentity(vacant)))
                    frameDigests += sha256(vacant)
                    vacant.copyInto(all, index * cellBytes)
                }
            }
            val pageDigests = mutableListOf<PayloadDigest>()
            for (firstSlot in 0 until slotCount step PHYSICAL_CATALOGUE_READ_LIMIT) {
                val count = minOf(PHYSICAL_CATALOGUE_READ_LIMIT, slotCount - firstSlot)
                val start = (firstSlot + 1) * cellBytes
                pageDigests += all.copyOfRange(start, start + count * cellBytes).withSpoolBytes(::sha256)
            }
            InitializedCatalogueSeed(root, frameDigests.toList(), pageDigests.toList(), seen.toSet(), seen)
        }
        check(catalogue.file.access { catalogue.file.initialize(all) } is PhysicalSpoolAccess.Value)
        journalSeal(anchor.cipher, "catalogue-anchor", seed.root.anchorBinding, 0,
            LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES, null, seed.root.bytes).withSpoolBytes { bytes ->
            check(seed.allNonces.add(physicalSpoolNonceIdentity(bytes)))
            check(anchor.file.access { anchor.file.initialize(bytes) } is PhysicalSpoolAccess.Value)
        }
        transferred = true
        return InitializedCatalogueVerification(seed.root, seed.expectedFrames, seed.expectedPages, seed.catalogueNonces)
    } finally {
        vacancyKey.fill(0)
        header.fill(0)
        first?.fill(0)
        all.fill(0)
        if (!transferred) createdRoot?.wipeSecrets()
    }
}

private const val CATALOGUE_HEADER_V1_TAG: String = "physical.journal-first/catalogue-header-v1"
private const val CATALOGUE_HEADER_V2_TAG: String = "physical.journal-first/catalogue-header-v2"

private fun catalogueHeader(
    owner: LocalPhysicalCatalogueBinding,
    anchor: LocalPhysicalSpoolNativeIdentity,
    catalogue: LocalPhysicalSpoolNativeIdentity,
    vacancyKey: ByteArray? = null,
): ByteArray {
    if (vacancyKey == null) {
        return journalFrame(listOf(
            journalText(CATALOGUE_HEADER_V1_TAG), journalOwnerBytes(owner),
            journalNativeBytes(anchor), journalNativeBytes(catalogue), journalGeometryBytes(),
        ))
    }
    check(vacancyKey.size == PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES)
    return journalFrame(listOf(
        journalText(CATALOGUE_HEADER_V2_TAG), journalOwnerBytes(owner),
        journalNativeBytes(anchor), journalNativeBytes(catalogue), journalGeometryBytes(),
        vacancyKey,
    ))
}

internal fun catalogueAnchorBinding(owner: LocalPhysicalCatalogueBinding,
    native: LocalPhysicalSpoolNativeIdentity): PayloadDigest = journalFrame(listOf(
    journalText("physical.journal-first/installed-anchor-v1"), journalOwnerBytes(owner), journalNativeBytes(native),
)).withSpoolBytes(::sha256)

internal fun readCatalogueRoot(
    owner: LocalPhysicalCatalogueBinding,
    nativeAnchor: LocalPhysicalSpoolNativeIdentity,
    bytes: ByteArray,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
): PhysicalCatalogueRoot {
    val first = journalInt(bytes, 0)
    check(first == 6 || first == 8)
    val fields = journalFields(bytes, first)
    var headerFields: List<ByteArray>? = null
    var vacancyKey: ByteArray? = null
    var root: PhysicalCatalogueRoot? = null
    var transferred = false
    try {
        check(journalString(fields[0]) == "physical.journal-first/catalogue-root-v1" &&
            journalOwnerBytes(owner).withSpoolBytes { fields[1].contentEquals(it) })
        check(journalReadNative(fields[2]) == nativeAnchor)
        val generation = if (first == 8) journalNonnegativeInt(journalString(fields[6])) else 0
        val predecessor = if (first == 8) PayloadDigest(journalString(fields[7])) else null
        val catalogueNative = journalReadNative(fields[3])
        val headerFieldCount = journalInt(fields[5], 0)
        check(headerFieldCount == 5 || headerFieldCount == 6)
        val parsedHeader = journalFields(fields[5], headerFieldCount, LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)
        headerFields = parsedHeader
        val headerTag = journalString(parsedHeader[0])
        vacancyKey = when (headerFieldCount) {
            5 -> {
                check(headerTag == CATALOGUE_HEADER_V1_TAG)
                null
            }
            6 -> {
                check(headerTag == CATALOGUE_HEADER_V2_TAG &&
                    parsedHeader[5].size == PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES)
                parsedHeader[5].copyOf()
            }
            else -> error("physical.catalogue.header")
        }
        val value = PhysicalCatalogueRoot(owner, nativeAnchor, catalogueNative,
            PayloadDigest(journalString(fields[4])), generation, predecessor, maxGenerations, vacancyKey)
        root = value
        check(fields[5].contentEquals(value.header) && bytes.contentEquals(value.bytes))
        check((first == 8) == (generation != 0))
        transferred = true
        return value
    } finally {
        fields.forEach { it.fill(0) }
        headerFields?.forEach { it.fill(0) }
        vacancyKey?.fill(0)
        if (!transferred) {
            root?.wipeSecrets()
        }
    }
}

internal inline fun validJournalInput(block: () -> Unit): Boolean = try { block(); true }
    catch (_: IllegalArgumentException) { false }
    catch (_: IllegalStateException) { false }

private fun closeCatalogueNativeFile(file: PhysicalSpoolFile?): LocalPhysicalSpoolClose =
    try { file?.close() ?: LocalPhysicalSpoolClose.CLOSED } catch (_: Exception) { LocalPhysicalSpoolClose.HELD }
