package com.ukkera.pos.sales.store

import com.ukkera.pos.database.NativeOriginalDomain

/**
 * Fresh v2 physical discovery & archive addressing bounds supporting >100,000 physical allocations
 * per cohost catalogue pair (`4,096 * 128 = 524,288`) while keeping Tier-1 root metadata strictly
 * O(1) via a 512-byte sealed-generation bitset and 64 bucketed Tier-2 archive manifests.
 *
 * Legacy v1 physical catalogue geometry (`MAX_CATALOGUE_GENERATIONS = 128`) remains unchanged;
 * v2 constants bound the fresh durable discovery/archive seam without altering v1 defaults.
 */
public object LocalPhysicalJournalFormatV2 {
    public const val MAX_CATALOGUE_GENERATIONS: Int = 4_096
    public const val MAX_ADDRESSABLE_ALLOCATIONS: Int =
        MAX_CATALOGUE_GENERATIONS * LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES
    public const val ARCHIVE_BUCKET_GENERATIONS: Int = 64
    public const val MAX_ARCHIVE_BUCKETS: Int = MAX_CATALOGUE_GENERATIONS / ARCHIVE_BUCKET_GENERATIONS
    public const val SEALED_BITSET_BYTES: Int = MAX_CATALOGUE_GENERATIONS / 8

    public fun bucketOf(generation: Int): Int {
        require(generation in 0 until MAX_CATALOGUE_GENERATIONS)
        return generation / ARCHIVE_BUCKET_GENERATIONS
    }

    public fun bucketDirName(bucket: Int): String {
        require(bucket in 0 until MAX_ARCHIVE_BUCKETS)
        return "bucket-${bucket.toString().padStart(3, '0')}"
    }

    public fun archiveSegmentFilename(generation: Int): String {
        require(generation in 0 until MAX_CATALOGUE_GENERATIONS)
        return "physical.discovery-archive-g${generation.toString().padStart(6, '0')}-v2.enc"
    }

    public fun bucketManifestFilename(bucket: Int, sealedCount: Int): String {
        require(bucket in 0 until MAX_ARCHIVE_BUCKETS)
        require(sealedCount in 1..ARCHIVE_BUCKET_GENERATIONS)
        return "physical.discovery-bucket-b${bucket.toString().padStart(3, '0')}-s${sealedCount.toString().padStart(2, '0')}-v2.enc"
    }

    public fun parseArchiveSegmentGeneration(name: String): Int? {
        if (!name.startsWith("physical.discovery-archive-g") || !name.endsWith("-v2.enc")) return null
        val digits = name.removePrefix("physical.discovery-archive-g").removeSuffix("-v2.enc")
        if (digits.length != 6 || digits.any { it !in '0'..'9' }) return null
        val generation = digits.toIntOrNull() ?: return null
        if (generation !in 0 until MAX_CATALOGUE_GENERATIONS) return null
        return generation.takeIf { archiveSegmentFilename(it) == name }
    }

    public fun parseBucketManifest(name: String): Pair<Int, Int>? {
        if (!name.startsWith("physical.discovery-bucket-b") || !name.endsWith("-v2.enc")) return null
        val body = name.removePrefix("physical.discovery-bucket-b").removeSuffix("-v2.enc")
        val sep = body.indexOf("-s")
        if (sep != 3 || body.length != 7) return null
        val bDigits = body.substring(0, 3)
        val sDigits = body.substring(5, 7)
        if (bDigits.any { it !in '0'..'9' } || sDigits.any { it !in '0'..'9' }) return null
        val bucket = bDigits.toIntOrNull() ?: return null
        val count = sDigits.toIntOrNull() ?: return null
        if (bucket !in 0 until MAX_ARCHIVE_BUCKETS || count !in 1..ARCHIVE_BUCKET_GENERATIONS) return null
        return (bucket to count).takeIf { bucketManifestFilename(bucket, count) == name }
    }

    public fun emptySealedBitset(): ByteArray = ByteArray(SEALED_BITSET_BYTES)

    public fun isGenerationBitSet(bitset: ByteArray, generation: Int): Boolean {
        require(bitset.size == SEALED_BITSET_BYTES)
        require(generation in 0 until MAX_CATALOGUE_GENERATIONS)
        val byteIndex = generation ushr 3
        val mask = 1 shl (generation and 7)
        return (bitset[byteIndex].toInt() and mask) != 0
    }

    public fun withGenerationBitSet(bitset: ByteArray, generation: Int): ByteArray {
        require(bitset.size == SEALED_BITSET_BYTES)
        require(generation in 0 until MAX_CATALOGUE_GENERATIONS)
        val next = bitset.copyOf()
        val byteIndex = generation ushr 3
        val mask = 1 shl (generation and 7)
        next[byteIndex] = (next[byteIndex].toInt() or mask).toByte()
        return next
    }

    public fun contiguousPrefixWatermark(bitset: ByteArray): Int {
        require(bitset.size == SEALED_BITSET_BYTES)
        var watermark = -1
        for (gen in 0 until MAX_CATALOGUE_GENERATIONS) {
            if (!isGenerationBitSet(bitset, gen)) break
            watermark = gen
        }
        return watermark
    }

    public fun sealedCountInBucket(bitset: ByteArray, bucket: Int): Int {
        require(bitset.size == SEALED_BITSET_BYTES)
        require(bucket in 0 until MAX_ARCHIVE_BUCKETS)
        val start = bucket * ARCHIVE_BUCKET_GENERATIONS
        val end = start + ARCHIVE_BUCKET_GENERATIONS
        var count = 0
        for (gen in start until end) {
            if (isGenerationBitSet(bitset, gen)) count++
        }
        return count
    }

    public fun sealedTotalCount(bitset: ByteArray): Int {
        require(bitset.size == SEALED_BITSET_BYTES)
        var count = 0
        for (b in bitset) {
            var v = b.toInt() and 0xFF
            while (v != 0) {
                count += v and 1
                v = v ushr 1
            }
        }
        return count
    }

    public fun hexEncodeBitset(bitset: ByteArray): String {
        require(bitset.size == SEALED_BITSET_BYTES)
        val chars = CharArray(SEALED_BITSET_BYTES * 2)
        val hex = "0123456789abcdef"
        for (i in 0 until SEALED_BITSET_BYTES) {
            val v = bitset[i].toInt() and 0xFF
            chars[2 * i] = hex[v ushr 4]
            chars[2 * i + 1] = hex[v and 0x0F]
        }
        return chars.concatToString()
    }

    public fun hexDecodeBitset(hex: String): ByteArray {
        require(hex.length == SEALED_BITSET_BYTES * 2)
        val out = ByteArray(SEALED_BITSET_BYTES)
        for (i in 0 until SEALED_BITSET_BYTES) {
            val hi = hexNibble(hex[2 * i])
            val lo = hexNibble(hex[2 * i + 1])
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexNibble(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> 10 + (c - 'a')
        else -> throw IllegalArgumentException("physical.discovery.bitset_hex")
    }
}

/**
 * Explicit domain classification of an admitted physical allocation.
 * Only founding cohost retail originals ([RETAIL_PAYMENT_V3] and [RETAIL_REFUND_FOUNDING_V3]) are
 * eligible for positive IMPORT_SETTLED sealing; legacy/employee refunds ([RETAIL_REFUND_V3]),
 * employee payments ([RETAIL_PAYMENT_EMPLOYEE_V3]), food cash, supplier cash, and any unrecognized
 * domain remain permanently unsealable active obligations.
 */
public enum class LocalPhysicalDiscoveryAllocationKind(
    public val sealableWhenImportSettled: Boolean,
) {
    RETAIL_PAYMENT_V3(sealableWhenImportSettled = true),
    /** Employee-authored retail payment: stays permanently active/discoverable and never blocks founding sealing. */
    RETAIL_PAYMENT_EMPLOYEE_V3(sealableWhenImportSettled = false),
    /** Founding-authored retail refund: eligible for positive IMPORT_SETTLED sealing while keeping legacy [RETAIL_REFUND_V3] valid. */
    RETAIL_REFUND_FOUNDING_V3(sealableWhenImportSettled = true),
    /** Legacy/unqualified or employee-authored retail refund: stays permanently active/discoverable and never blocks founding sealing. */
    RETAIL_REFUND_V3(sealableWhenImportSettled = false),
    FOOD_CASH_V1(sealableWhenImportSettled = false),
    FOOD_REFUND_V1(sealableWhenImportSettled = false),
    SUPPLIER_CASH_V1(sealableWhenImportSettled = false),
    OTHER_UNSEALABLE(sealableWhenImportSettled = false);

    internal fun matchesSettledDomain(domain: NativeOriginalDomain): Boolean = when (this) {
        RETAIL_PAYMENT_V3 -> domain == NativeOriginalDomain.RETAIL_PAYMENT_V3
        RETAIL_REFUND_FOUNDING_V3 -> domain == NativeOriginalDomain.RETAIL_REFUND_V3
        else -> false
    }

    public companion object {
        internal fun fromDomain(
            domain: LocalPhysicalJournalDomain,
            foundingActor: Boolean = true,
        ): LocalPhysicalDiscoveryAllocationKind =
            when {
                domain === LocalRetailPaymentJournalDomain ->
                    if (foundingActor) RETAIL_PAYMENT_V3 else RETAIL_PAYMENT_EMPLOYEE_V3
                domain === LocalRetailRefundJournalDomain ->
                    if (foundingActor) RETAIL_REFUND_FOUNDING_V3 else RETAIL_REFUND_V3
                domain === LocalFoodCashJournalDomain -> FOOD_CASH_V1
                domain === LocalFoodRefundCashJournalDomain -> FOOD_REFUND_V1
                domain === LocalSupplierCashJournalDomain -> SUPPLIER_CASH_V1
                else -> OTHER_UNSEALABLE
            }
    }
}
