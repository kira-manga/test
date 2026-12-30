package com.ukkera.pos.sales.store

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.PhysicalRecordingSourceProfileV1
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId

/** Journal retention bounds, NOT reserved SQLite growth or a hardware zero-loss promise. */
public object LocalPhysicalJournalFormatV1 {
    public const val PROFILE: String = "physical.journal-first/v1"
    public const val SOURCE_KIND: String = PhysicalRecordingSourceProfileV1.KIND
    public const val SOURCE_SCHEMA: String = PhysicalRecordingSourceProfileV1.SCHEMA
    public const val CELL_BYTES: Int = 32_768
    public const val JOURNAL_BYTES: Int = 262_144
    public const val CATALOGUE_ENTRIES: Int = 128
    /** Bounded append-only successor generations; each keeps the immutable 128-slot geometry. */
    public const val MAX_CATALOGUE_GENERATIONS: Int = 128
    public const val CATALOGUE_BYTES: Int = 4_227_072
    public const val ANCHOR_BYTES: Int = 32_768
    public const val MAX_REQUIREMENT_BYTES: Int = 8_192
    public const val MAX_HEADER_BYTES: Int = 16_384
    public const val MAX_START_BYTES: Int = 16_384
    public const val MAX_CONSUMED_BYTES: Int = 4_096
    public const val MAX_ORIGINAL_BYTES: Int = 8_192
    public const val MAX_RESOLUTION_BYTES: Int = 16_384
    public const val MAX_ACK_BYTES: Int = 4_096
    public const val MAX_APPLICATION_ACK_BYTES: Int = 16_384
    public const val MAX_CATALOGUE_ENTRY_BYTES: Int = 24_576
}

/** One catalogue read covers at most 512 KiB under the original native file owner. */
internal const val PHYSICAL_CATALOGUE_READ_LIMIT: Int = 16

internal enum class PhysicalJournalCellV1(val index: Int, val maximumBody: Int) {
    HEADER(0, LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES),
    TRUE_START_CERT(1, LocalPhysicalJournalFormatV1.MAX_START_BYTES),
    ACTION_MAY_HAVE_STARTED(2, LocalPhysicalJournalFormatV1.MAX_CONSUMED_BYTES),
    ORIGINAL(3, LocalPhysicalJournalFormatV1.MAX_ORIGINAL_BYTES),
    LINKED_RESOLUTION(4, LocalPhysicalJournalFormatV1.MAX_RESOLUTION_BYTES),
    MASTER_RAW_ACK(5, LocalPhysicalJournalFormatV1.MAX_ACK_BYTES),
    SQL_IMPORT_ACK(6, LocalPhysicalJournalFormatV1.MAX_ACK_BYTES),
    SQL_APPLICATION_ACK(7, LocalPhysicalJournalFormatV1.MAX_APPLICATION_ACK_BYTES);

    val offset: Int get() = index * LocalPhysicalJournalFormatV1.CELL_BYTES
}

/** Read-only groups used while reobserving the journal after an actual force. */
internal enum class PhysicalJournalCapacityRegion(
    val first: PhysicalJournalCellV1,
    val last: PhysicalJournalCellV1,
) {
    PRIMARY(PhysicalJournalCellV1.TRUE_START_CERT, PhysicalJournalCellV1.ORIGINAL),
    FUTURE(PhysicalJournalCellV1.LINKED_RESOLUTION, PhysicalJournalCellV1.SQL_APPLICATION_ACK);

    val cellCount: Int get() = last.index - first.index + 1
    val byteLength: Int get() = cellCount * LocalPhysicalJournalFormatV1.CELL_BYTES
}

/** Closed native byte geometries. A caller cannot supply an arbitrary writable range. */
internal enum class PhysicalNativeLayoutV1(val bytes: Int, val filename: String) {
    LEGACY(LocalPhysicalSpoolFormatV1.FILE_BYTES, "allocation.native-v1.enc"),
    JOURNAL(LocalPhysicalJournalFormatV1.JOURNAL_BYTES, "physical.journal-first-v1.enc"),
    CATALOGUE(LocalPhysicalJournalFormatV1.CATALOGUE_BYTES, "physical.catalogue-v1.enc"),
    ANCHOR(LocalPhysicalJournalFormatV1.ANCHOR_BYTES, "physical.catalogue-anchor-v1.enc");

    /**
     * Generation zero keeps the original exact leaf filename. A successor is a new immutable
     * file in the SAME installer-owned leaf directory; it never rewrites, renames or reuses an
     * older generation. The bounded suffix is canonical and closed.
     */
    fun generationFilename(
        generation: Int,
        maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    ): String {
        require(maxGenerations in LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS..LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        require(generation in 0 until maxGenerations)
        if (generation == 0) return filename
        require(this != LEGACY)
        val suffix = generation.toString().padStart(4, '0')
        return filename.removeSuffix(".enc") + ".g" + suffix + ".enc"
    }

    /** Returns the exact canonical generation for [name], or null for an unknown/torn name. */
    fun generationOf(
        name: String,
        maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
    ): Int? {
        if (maxGenerations !in LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS..LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS) return null
        if (name == filename) return 0
        if (this == LEGACY || !name.startsWith(filename.removeSuffix(".enc") + ".g") || !name.endsWith(".enc")) return null
        val digits = name.substring(filename.length - 2, name.length - 4)
        if (digits.length != 4 || digits.any { it !in '0'..'9' }) return null
        val generation = digits.toIntOrNull() ?: return null
        if (generation !in 1 until maxGenerations) return null
        return generation.takeIf { generationFilename(it, maxGenerations) == name }
    }

    fun catalogueEntryOffset(firstSlot: Int, count: Int): Int {
        check(this == CATALOGUE && count in 1..PHYSICAL_CATALOGUE_READ_LIMIT &&
            firstSlot in 0..(LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES - count))
        // The entry range excludes the independently verified immutable header.
        return (firstSlot + 1) * LocalPhysicalJournalFormatV1.CELL_BYTES
    }

    fun range(offset: Int, size: Int, writable: Boolean = false) {
        if (this == LEGACY) return physicalSpoolRange(offset, size, writable)
        check(size == LocalPhysicalJournalFormatV1.CELL_BYTES && offset >= 0 &&
            offset % LocalPhysicalJournalFormatV1.CELL_BYTES == 0 && offset.toLong() + size <= bytes.toLong())
        if (writable) check(this != ANCHOR && offset != 0)
    }
}

internal class PhysicalNativeFileSpecV1(
    val installationId: DomainId,
    val keyId: DomainId,
    val segments: List<String>,
    val layout: PhysicalNativeLayoutV1,
    val generation: Int = 0,
    val maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
) {
    init {
        check(segments.size in 1..12 && segments.all(::isValidPhysicalSegment))
        check(maxGenerations in LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS..LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS)
        check(generation in 0 until maxGenerations)
        check(layout != PhysicalNativeLayoutV1.LEGACY || generation == 0)
    }
    val filename: String get() = layout.generationFilename(generation, maxGenerations)
}

private fun isValidPhysicalSegment(segment: String): Boolean {
    if (segment.length !in 1..64) return false
    for (i in 0 until segment.length) {
        val c = segment[i]
        if (c !in 'a'..'z' && c !in 'A'..'Z' && c !in '0'..'9' && c != '_' && c != '-') return false
    }
    return true
}

internal fun physicalJournalNativeSpec(
    owner: LocalPhysicalCatalogueBinding,
    layout: PhysicalNativeLayoutV1,
    slot: Int? = null,
    generation: Int = 0,
    maxGenerations: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS,
): PhysicalNativeFileSpecV1 {
    check(layout != PhysicalNativeLayoutV1.LEGACY)
    check((layout == PhysicalNativeLayoutV1.JOURNAL) == (slot != null))
    if (slot != null) check(slot in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
    val leaf = when (layout) {
        PhysicalNativeLayoutV1.ANCHOR -> "anchor"
        PhysicalNativeLayoutV1.CATALOGUE -> "catalogue"
        PhysicalNativeLayoutV1.JOURNAL -> "slot-${slot.toString().padStart(3, '0')}"
        PhysicalNativeLayoutV1.LEGACY -> error("physical.journal.layout")
    }
    return PhysicalNativeFileSpecV1(owner.installationId, owner.keyId,
        listOf("physical-journal-v1", owner.installationId.value, owner.catalogueId.value, owner.role.name.lowercase(), leaf),
        layout, generation, maxGenerations)
}

internal class PhysicalNativeOwnedFileV1(
    val native: LocalPhysicalSpoolNativeIdentity,
    val file: PhysicalSpoolFile,
    val cipher: PhysicalSpoolCipher,
)

internal sealed interface PhysicalNativeOpenV1 {
    class Opened(val owned: PhysicalNativeOwnedFileV1) : PhysicalNativeOpenV1
    data object Busy : PhysicalNativeOpenV1
    data object Held : PhysicalNativeOpenV1
    data object Uncertain : PhysicalNativeOpenV1
}

/** Implemented only by the actual Android/JVM native factories in this module. */
internal fun interface PhysicalJournalNativeFilesV1 {
    fun open(spec: PhysicalNativeFileSpecV1, expected: LocalPhysicalSpoolNativeIdentity?, create: Boolean): PhysicalNativeOpenV1

    /**
     * Exact no-follow listing of the already installed leaf directory that contains [spec]'s
     * files, bound to the already opened original directory identity. Null means the native owner could not provide a trustworthy bounded observation.
     * The result is untrusted metadata: every caller must authenticate each canonical generation
     * file it selects. A listing is never an allocation permit or proof of absence.
     */
    fun list(spec: PhysicalNativeFileSpecV1, expectedDirectoryIdentity: String): List<String>? = null

    /** The catalogue and the archived generation descriptors have completed custody admission. */
    fun useSelectedFileCensus() {}
    fun requireFullFileCensus() {}
}

internal class PhysicalJournalPlanV1(val binding: LocalPhysicalJournalBinding,
    val native: LocalPhysicalSpoolNativeIdentity) {
    val bindingBytes: ByteArray = journalBindingBytes(binding)
    val bindingDigest: PayloadDigest = sha256(bindingBytes)
    val bytes: ByteArray = journalFrame(listOf(journalText("physical.journal-first/header-v1"), bindingBytes,
        journalNativeBytes(native), journalGeometryBytes()), LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)
    val digest: PayloadDigest = sha256(bytes)
}

internal fun journalGeometryBytes(): ByteArray = journalFrame(listOf(journalText(LocalPhysicalJournalFormatV1.PROFILE),
    journalText(LocalPhysicalJournalFormatV1.JOURNAL_BYTES.toString()),
    journalFrame(PhysicalJournalCellV1.entries.map { cell -> journalFrame(listOf(journalText(cell.name),
        journalText(cell.index.toString()), journalText(cell.offset.toString()),
        journalText(LocalPhysicalJournalFormatV1.CELL_BYTES.toString()), journalText(cell.maximumBody.toString()))) })))

internal fun journalOwnerBytes(owner: LocalPhysicalCatalogueBinding): ByteArray = journalFrame(listOf(
    "physical.journal-first/catalogue-owner-v1", owner.scope.organizationId.value, owner.scope.companyId.value,
    owner.scope.branchId.value, owner.installationId.value, owner.deviceId.value, owner.catalogueId.value,
    owner.role.name, owner.keyId.value, LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES.toString(),
    LocalPhysicalJournalFormatV1.CATALOGUE_BYTES.toString(), LocalPhysicalJournalFormatV1.ANCHOR_BYTES.toString(),
).map(::journalText))

internal fun journalReadOwner(bytes: ByteArray): LocalPhysicalCatalogueBinding {
    val fields = journalFields(bytes, 12).map(::journalString)
    check(fields[0] == "physical.journal-first/catalogue-owner-v1" &&
        fields[9] == LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES.toString() &&
        fields[10] == LocalPhysicalJournalFormatV1.CATALOGUE_BYTES.toString() &&
        fields[11] == LocalPhysicalJournalFormatV1.ANCHOR_BYTES.toString())
    return LocalPhysicalCatalogueBinding(BranchScope(DomainId(fields[1]), DomainId(fields[2]), DomainId(fields[3])),
        DomainId(fields[4]), DomainId(fields[5]), DomainId(fields[6]), LocalPhysicalSpoolRole.valueOf(fields[7]),
        DomainId(fields[8])).also { check(journalOwnerBytes(it).contentEquals(bytes)) }
}

internal fun journalNativeBytes(native: LocalPhysicalSpoolNativeIdentity): ByteArray = journalFrame(listOf(
    native.profile.name, native.directoryIdentity, native.fileIdentity, native.ownerIdentity, native.cryptographyIdentity,
).map(::journalText))

internal fun journalReadNative(bytes: ByteArray): LocalPhysicalSpoolNativeIdentity {
    val fields = journalFields(bytes, 5).map(::journalString)
    return LocalPhysicalSpoolNativeIdentity(LocalPhysicalSpoolStorageProfileV1.valueOf(fields[0]), fields[1], fields[2], fields[3], fields[4])
}

internal fun journalRequirementBytes(value: LocalPhysicalJournalRequirementV1): ByteArray = journalFrame(listOf(
    journalText("physical.journal-first/requirement-v1"),
    journalFrame(listOf(value.scope.organizationId.value, value.scope.companyId.value, value.scope.branchId.value,
        value.originalActorId.value, value.intentOperationId.value, value.intentSemanticDigest.value,
        value.recordingOperationId.value, value.resolutionOperationId.value, value.attemptId.value,
        value.domainProfile, value.command.name, value.command.version.toString(), value.targetBinding.value,
        value.masterAllocationId.value, value.clientAllocationId.value, value.masterDeviceId.value, value.clientDeviceId.value,
        value.masterStorageProfile.name, value.clientStorageProfile.name).map(::journalText)),
    value.canonicalDomainRequirement.copyBytes(),
), LocalPhysicalJournalFormatV1.MAX_REQUIREMENT_BYTES)

internal fun journalReadRequirement(bytes: ByteArray): LocalPhysicalJournalRequirementV1 {
    val outer = journalFields(bytes, 3)
    check(journalString(outer[0]) == "physical.journal-first/requirement-v1")
    val f = journalFields(outer[1], 19).map(::journalString)
    return LocalPhysicalJournalRequirementV1(BranchScope(DomainId(f[0]), DomainId(f[1]), DomainId(f[2])),
        DomainId(f[3]), OperationId(f[4]), PayloadDigest(f[5]), OperationId(f[6]), OperationId(f[7]), DomainId(f[8]), f[9],
        CommandKey(f[10], journalPositiveInt(f[11])), PayloadDigest(f[12]), DomainId(f[13]), DomainId(f[14]),
        DomainId(f[15]), DomainId(f[16]), LocalPhysicalSpoolStorageProfileV1.valueOf(f[17]),
        LocalPhysicalSpoolStorageProfileV1.valueOf(f[18]), StoredBytes(outer[2]))
        .also { check(journalRequirementBytes(it).contentEquals(bytes)) }
}

internal fun journalBindingBytes(value: LocalPhysicalJournalBinding): ByteArray = journalFrame(listOf(
    journalText("physical.journal-first/allocation-v1"), journalRequirementBytes(value.requirement),
    journalOwnerBytes(value.owner), journalText(value.slotIndex.toString()), journalText(value.allocationId.value),
), LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES)

internal fun journalReadBinding(bytes: ByteArray, owner: LocalPhysicalCatalogueBinding): LocalPhysicalJournalBinding {
    val fields = journalFields(bytes, 5)
    check(journalString(fields[0]) == "physical.journal-first/allocation-v1" && fields[2].contentEquals(journalOwnerBytes(owner)))
    return LocalPhysicalJournalBinding(journalReadRequirement(fields[1]), owner,
        journalNonnegativeInt(journalString(fields[3])), DomainId(journalString(fields[4])))
        .also { check(journalBindingBytes(it).contentEquals(bytes)) }
}

internal fun journalReceiptBytes(receipt: LocalPhysicalJournalReceipt): ByteArray = journalFrame(listOf(
    journalText("physical.journal-first/receipt-v1"), journalBindingBytes(receipt.binding),
    journalNativeBytes(receipt.nativeIdentity), journalText(receipt.headerDigest.value),
), LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES)

internal fun journalReadReceipt(bytes: ByteArray, owner: LocalPhysicalCatalogueBinding): LocalPhysicalJournalReceipt {
    val fields = journalFields(bytes, 4)
    check(journalString(fields[0]) == "physical.journal-first/receipt-v1")
    return LocalPhysicalJournalReceipt(journalReadBinding(fields[1], owner), journalReadNative(fields[2]),
        PayloadDigest(journalString(fields[3]))).also { check(journalReceiptBytes(it).contentEquals(bytes)) }
}

/** The AEAD envelope is the existing native primitive; purpose/AAD/frame versions are distinct. */
internal fun journalSeal(cipher: PhysicalSpoolCipher, purpose: String, binding: PayloadDigest,
    index: Int, maximumBody: Int, header: PayloadDigest?, body: ByteArray?): ByteArray {
    check(body == null || body.size in 1..maximumBody)
    val value = body ?: ByteArray(0)
    val plain = ByteArray(LocalPhysicalJournalFormatV1.CELL_BYTES - PHYSICAL_SPOOL_ENVELOPE_BYTES)
    journalPutInt(plain, 0, 1)
    journalPutInt(plain, 4, index)
    journalPutInt(plain, 8, if (body == null) 0 else 1)
    journalPutInt(plain, 12, value.size)
    journalDigestBytes(binding).copyInto(plain, 16)
    journalDigestBytes(sha256(value)).copyInto(plain, 48)
    value.copyInto(plain, 80)
    return plain.withSpoolBytes { p -> journalAad(purpose, binding, index, maximumBody, header).withSpoolBytes { aad ->
        cipher.seal(p, aad).also { check(it.size == LocalPhysicalJournalFormatV1.CELL_BYTES) }
    } }
}

internal fun journalOpen(cipher: PhysicalSpoolCipher, purpose: String, binding: PayloadDigest,
    index: Int, maximumBody: Int, header: PayloadDigest?, encrypted: ByteArray): ByteArray? {
    check(encrypted.size == LocalPhysicalJournalFormatV1.CELL_BYTES)
    return journalAad(purpose, binding, index, maximumBody, header).withSpoolBytes { aad ->
        cipher.open(encrypted, aad).withSpoolBytes { p ->
            check(p.size == LocalPhysicalJournalFormatV1.CELL_BYTES - PHYSICAL_SPOOL_ENVELOPE_BYTES &&
                journalInt(p, 0) == 1 && journalInt(p, 4) == index)
            val state = journalInt(p, 8)
            val size = journalInt(p, 12)
            check(state in 0..1 && size in 0..maximumBody && 80L + size <= p.size.toLong())
            check(if (state == 0) size == 0 else size > 0)
            check(p.copyOfRange(16, 48).contentEquals(journalDigestBytes(binding)))
            check((80 + size until p.size).all { p[it] == 0.toByte() })
            val body = p.copyOfRange(80, 80 + size)
            var transferred = false
            try {
                check(p.copyOfRange(48, 80).contentEquals(journalDigestBytes(sha256(body))))
                if (state == 0) null else body.also { transferred = true }
            } finally { if (!transferred) body.fill(0) }
        }
    }
}

private fun journalAad(purpose: String, binding: PayloadDigest, index: Int,
    maximumBody: Int, header: PayloadDigest?): ByteArray = journalFrame(listOf(
    "physical.journal-first/aes-gcm-v1", purpose, binding.value, index.toString(),
    LocalPhysicalJournalFormatV1.CELL_BYTES.toString(), maximumBody.toString(), header?.value ?: "immutable-root",
).map(::journalText))

internal const val PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES: Int = 32
internal const val PHYSICAL_CATALOGUE_VACANT_V2_MAGIC: Int = 0x55505632 // "UPV2"
private const val PHYSICAL_CATALOGUE_VACANT_V2_VERSION: Int = 2
private const val PHYSICAL_CATALOGUE_VACANT_V2_TAG_BYTES: Int = 32

private val CATALOGUE_VACANT_V2_MAC_DOMAIN: ByteArray = journalFrame(listOf(
    journalText("physical.journal-first/catalogue-vacant-v2"),
    journalText("catalogue"),
    journalText(LocalPhysicalJournalFormatV1.CELL_BYTES.toString()),
    journalText(LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES.toString()),
))

internal fun isCatalogueVacantV2Cell(cell: ByteArray): Boolean =
    cell.size == LocalPhysicalJournalFormatV1.CELL_BYTES &&
        journalInt(cell, 0) == PHYSICAL_CATALOGUE_VACANT_V2_MAGIC

internal fun catalogueCellNonceIdentity(cell: ByteArray): String {
    check(cell.size >= PHYSICAL_SPOOL_ENVELOPE_BYTES)
    return if (journalInt(cell, 0) == PHYSICAL_CATALOGUE_VACANT_V2_MAGIC) {
        cell.copyOfRange(4, 16).withSpoolBytes { nonce ->
            nonce.joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }
        }
    } else {
        physicalSpoolNonceIdentity(cell)
    }
}

/**
 * Software-authenticated 32 KiB vacant catalogue cell for v2 catalogues.
 *
 * Layout (exact [LocalPhysicalJournalFormatV1.CELL_BYTES] = 32_768 bytes):
 * - 0..3:     magic "UPV2" (distinct from TEE AEAD magic "UPS1")
 * - 4..15:    12-byte CSPRNG nonce (participates in per-catalogue nonce uniqueness)
 * - 16..19:   format version (2)
 * - 20..23:   1-based cellIndex (1..128)
 * - 24..55:   32-byte planDigest
 * - 56..87:   32-byte headerDigest
 * - 88..32735: incompressible CSPRNG padding
 * - 32736..32767: 32-byte HMAC-SHA256(vacancyKey, domain || cell[0..32735])
 */
internal fun sealCatalogueVacantCellV2(
    vacancyKey: ByteArray,
    planDigest: PayloadDigest,
    cellIndex: Int,
    headerDigest: PayloadDigest,
): ByteArray {
    check(vacancyKey.size == PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES)
    check(cellIndex in 1..LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
    val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
    val tagOffset = cellBytes - PHYSICAL_CATALOGUE_VACANT_V2_TAG_BYTES
    val cell = physicalSpoolSecureRandomBytes(cellBytes)
    var transferred = false
    try {
        journalPutInt(cell, 0, PHYSICAL_CATALOGUE_VACANT_V2_MAGIC)
        journalPutInt(cell, 16, PHYSICAL_CATALOGUE_VACANT_V2_VERSION)
        journalPutInt(cell, 20, cellIndex)
        journalDigestBytes(planDigest).withSpoolBytes { it.copyInto(cell, 24) }
        journalDigestBytes(headerDigest).withSpoolBytes { it.copyInto(cell, 56) }
        journalHmacSha256(vacancyKey, CATALOGUE_VACANT_V2_MAC_DOMAIN, cell, 0, tagOffset).withSpoolBytes { tag ->
            check(tag.size == PHYSICAL_CATALOGUE_VACANT_V2_TAG_BYTES)
            tag.copyInto(cell, tagOffset)
        }
        transferred = true
        return cell
    } finally {
        if (!transferred) cell.fill(0)
    }
}

internal fun verifyCatalogueVacantCellV2(
    vacancyKey: ByteArray,
    planDigest: PayloadDigest,
    cellIndex: Int,
    headerDigest: PayloadDigest,
    cell: ByteArray,
) {
    check(vacancyKey.size == PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES)
    check(cellIndex in 1..LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES)
    val cellBytes = LocalPhysicalJournalFormatV1.CELL_BYTES
    val tagOffset = cellBytes - PHYSICAL_CATALOGUE_VACANT_V2_TAG_BYTES
    check(cell.size == cellBytes)
    check(journalInt(cell, 0) == PHYSICAL_CATALOGUE_VACANT_V2_MAGIC)
    check(journalInt(cell, 16) == PHYSICAL_CATALOGUE_VACANT_V2_VERSION)
    check(journalInt(cell, 20) == cellIndex)
    val expectedPlan = journalDigestBytes(planDigest)
    val expectedHeader = journalDigestBytes(headerDigest)
    try {
        val planMatches = constantTimeEquals(cell, 24, expectedPlan, 0, 32)
        val headerMatches = constantTimeEquals(cell, 56, expectedHeader, 0, 32)
        val tagMatches = journalHmacSha256(vacancyKey, CATALOGUE_VACANT_V2_MAC_DOMAIN, cell, 0, tagOffset)
            .withSpoolBytes { expectedTag ->
                constantTimeEquals(cell, tagOffset, expectedTag, 0, PHYSICAL_CATALOGUE_VACANT_V2_TAG_BYTES)
            }
        check(planMatches && headerMatches && tagMatches) { "physical.catalogue.vacant_v2_mac" }
    } finally {
        expectedPlan.fill(0)
        expectedHeader.fill(0)
    }
}

internal fun journalHmacSha256(
    key: ByteArray,
    domain: ByteArray,
    data: ByteArray,
    dataOffset: Int,
    dataLength: Int,
): ByteArray {
    check(key.size == PHYSICAL_CATALOGUE_VACANCY_KEY_BYTES)
    check(dataOffset >= 0 && dataLength >= 0 && dataOffset.toLong() + dataLength <= data.size.toLong())
    val blockSize = 64
    val innerInput = ByteArray(blockSize + domain.size + dataLength)
    val outerInput = ByteArray(blockSize + 32)
    var innerHash: ByteArray? = null
    try {
        for (i in 0 until blockSize) {
            val k = if (i < key.size) key[i].toInt() and 0xff else 0
            innerInput[i] = (k xor 0x36).toByte()
            outerInput[i] = (k xor 0x5c).toByte()
        }
        domain.copyInto(innerInput, blockSize)
        data.copyInto(innerInput, blockSize + domain.size, dataOffset, dataOffset + dataLength)
        val ih = journalDigestBytes(sha256(innerInput))
        innerHash = ih
        ih.copyInto(outerInput, blockSize)
        return journalDigestBytes(sha256(outerInput))
    } finally {
        innerInput.fill(0)
        outerInput.fill(0)
        innerHash?.fill(0)
    }
}

internal fun constantTimeEquals(
    left: ByteArray,
    leftOffset: Int,
    right: ByteArray,
    rightOffset: Int,
    length: Int,
): Boolean {
    check(length >= 0 && leftOffset >= 0 && rightOffset >= 0 &&
        leftOffset.toLong() + length <= left.size.toLong() &&
        rightOffset.toLong() + length <= right.size.toLong())
    var diff = 0
    for (i in 0 until length) {
        diff = diff or ((left[leftOffset + i].toInt() and 0xff) xor (right[rightOffset + i].toInt() and 0xff))
    }
    return diff == 0
}

internal fun journalFrame(fields: List<ByteArray>, maximum: Int = LocalPhysicalJournalFormatV1.MAX_HEADER_BYTES): ByteArray {
    check(fields.size <= 64)
    val size = 4L + fields.sumOf { 4L + it.size }
    require(size <= maximum.toLong()) { "physical.journal.frame_bound" }
    val output = ByteArray(size.toInt())
    journalPutInt(output, 0, fields.size)
    var offset = 4
    for (field in fields) {
        journalPutInt(output, offset, field.size)
        field.copyInto(output, offset + 4)
        offset += 4 + field.size
    }
    return output
}

internal fun journalFields(
    bytes: ByteArray,
    count: Int,
    maximum: Int = LocalPhysicalJournalFormatV1.MAX_CATALOGUE_ENTRY_BYTES,
): List<ByteArray> {
    require(bytes.size <= maximum)
    check(count in 0..64 && journalInt(bytes, 0) == count)
    var offset = 4
    val fields = List(count) {
        val length = journalInt(bytes, offset)
        check(length >= 0 && offset.toLong() + 4L + length <= bytes.size.toLong())
        bytes.copyOfRange(offset + 4, offset + 4 + length).also { offset += 4 + length }
    }
    check(offset == bytes.size)
    return fields
}

internal fun journalText(value: String): ByteArray = value.encodeToByteArray(throwOnInvalidSequence = true)
internal fun journalString(value: ByteArray): String = value.decodeToString(throwOnInvalidSequence = true)
internal fun journalNonnegativeInt(value: String): Int = value.toInt().also { check(it >= 0 && it.toString() == value) }
internal fun journalPositiveInt(value: String): Int = journalNonnegativeInt(value).also { check(it > 0) }
internal fun journalBodyDigest(body: StoredBytes): PayloadDigest = body.copyBytes().withSpoolBytes(::sha256)
internal fun journalDigestBytes(digest: PayloadDigest): ByteArray = ByteArray(32) { i ->
    ((digest.value[2 * i].digitToInt(16) shl 4) or digest.value[2 * i + 1].digitToInt(16)).toByte()
}
internal fun journalPutInt(bytes: ByteArray, offset: Int, value: Int) {
    for (i in 0..3) bytes[offset + i] = (value ushr (24 - i * 8)).toByte()
}
internal fun journalInt(bytes: ByteArray, offset: Int): Int {
    check(offset >= 0 && offset.toLong() + 4 <= bytes.size.toLong())
    var result = 0
    for (i in 0..3) result = (result shl 8) or (bytes[offset + i].toInt() and 255)
    return result
}
