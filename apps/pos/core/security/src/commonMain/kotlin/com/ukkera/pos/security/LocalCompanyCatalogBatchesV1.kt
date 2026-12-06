package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId

/**
 * Additive head-approved catalog batch publication profile. Preserves all frozen V1
 * [CompanyBusinessPublicationProfileV1] limits (256 single-item publications) unchanged while
 * allowing a self-owned local company to publish large supermarket/clothing/restaurant catalogs
 * (P0 5,000 SKUs, P1 25,000 SKUs, P2 up to 100,000 SKUs) under one explicit head ceremony and
 * one P-256 original root endorsement over an ephemeral Ed25519 signing key bound to the exact
 * committed set of canonical SKU SHA-256 digests.
 */
public object CompanyCatalogBatchProfileV1 {
    public const val MAXIMUM_BATCHES: Int = 64
    public const val MAXIMUM_BATCH_ITEMS: Int = 100_000
    public const val MAXIMUM_TOTAL_ITEMS: Int = 100_000
    internal const val MAXIMUM_PACKED_DIGEST_BYTES: Int = MAXIMUM_TOTAL_ITEMS * 32
    internal const val PURPOSE: String = "EXPLICIT_EXACT_LOCAL_COMPANY_CATALOG_BATCH_ED25519_V1"
    internal const val LEDGER_DOMAIN: String = "native-company-catalog-batches/v1"
    internal const val ACTION_DOMAIN: String = "company-catalog-batch-head-action/v1"
    internal const val ROOT_ENDORSEMENT_DOMAIN: String = "company-catalog-batch-root-endorsement/v1"
}

/** One canonical SKU item inside a head-approved batch proposal. */
public class CompanyCatalogBatchItemProposal(
    public val publicationId: DomainId,
    public val entityId: DomainId,
    canonicalContent: ByteArray,
) {
    private val content = canonicalContent.copyOf()
    public val contentDigest: PayloadDigest = sha256(content)

    init {
        try {
            require(content.size in 1..CompanyBusinessPublicationProfileV1.MAXIMUM_CONTENT_BYTES)
            val prefix = CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain.encodeToByteArray()
            try {
                require(content.size > prefix.size && prefix.indices.all { content[it] == prefix[it] })
            } finally {
                prefix.fill(0)
            }
        } catch (failure: Throwable) {
            content.fill(0)
            throw failure
        }
    }

    public fun copyCanonicalContent(): ByteArray = content.copyOf()
    internal fun clear() { content.fill(0) }
    override fun toString(): String = "CompanyCatalogBatchItemProposal([REDACTED])"
}

/** Requested catalog batch content, never employee-supplied trust or authority. */
public class CompanyCatalogBatchProposal(
    public val company: CompanyScope,
    public val batchId: DomainId,
    items: List<CompanyCatalogBatchItemProposal>,
) {
    private val retained = items.toList()
    public val items: List<CompanyCatalogBatchItemProposal> get() = retained.toList()
    public val itemCount: Int get() = retained.size
    public val itemsCommitmentDigest: PayloadDigest

    init {
        require(retained.size in 1..CompanyCatalogBatchProfileV1.MAXIMUM_BATCH_ITEMS)
        val seenPubs = HashSet<DomainId>(retained.size * 2)
        val seenDigests = HashSet<PayloadDigest>(retained.size * 2)
        for (item in retained) {
            require(seenPubs.add(item.publicationId)) { "Duplicate publicationId in catalog batch" }
            require(seenDigests.add(item.contentDigest)) { "Duplicate canonical item digest in catalog batch" }
        }
        itemsCommitmentDigest = computeCatalogBatchItemsDigest(retained.map { it.contentDigest })
    }

    override fun toString(): String = "CompanyCatalogBatchProposal([REDACTED])"
}

/** One signed SKU output from a completed head-approved catalog batch ceremony. */
public data class CompanyCatalogBatchItemSignature(
    public val publicationId: DomainId,
    public val entityId: DomainId,
    public val contentDigest: PayloadDigest,
    public val signingKeyId: DomainId,
    public val signatureHex: String,
) {
    init {
        require(signatureHex.length == 128 && signatureHex.all { it in '0'..'9' || it in 'a'..'f' })
    }
    override fun toString(): String = "CompanyCatalogBatchItemSignature([REDACTED])"
}

/** Positive durable output of one head-approved catalog batch ceremony. */
public class CompanyCatalogBatchOutput internal constructor(
    public val originalActionId: DomainId,
    public val batchId: DomainId,
    public val company: CompanyScope,
    public val signingKeyId: DomainId,
    public val rootFingerprint: String,
    public val itemsCommitmentDigest: PayloadDigest,
    signatures: List<CompanyCatalogBatchItemSignature>,
) {
    private val retained = signatures.toList()
    public val itemSignatures: List<CompanyCatalogBatchItemSignature> get() = retained.toList()
    override fun toString(): String = "CompanyCatalogBatchOutput([REDACTED])"
}

internal data class NativeCatalogBatchRecordV1(
    val originalActionId: DomainId,
    val company: CompanyScope,
    val batchId: DomainId,
    val keyId: DomainId,
    val head: NativeCompanyBusinessPublicationHeadV1,
    val publicKey: SelfOwnedOctetsV1,
    val rootEndorsement: SelfOwnedOctetsV1,
    val itemsCommitmentDigest: PayloadDigest,
    val packedDigests: SelfOwnedOctetsV1,
) {
    val itemCount: Int get() = packedDigests.size / 32

    init {
        require(publicKey.size == 32 && rootEndorsement.size == 64)
        require(packedDigests.size > 0 && packedDigests.size % 32 == 0)
        require(itemCount in 1..CompanyCatalogBatchProfileV1.MAXIMUM_BATCH_ITEMS)
        val raw = packedDigests.copyBytes()
        try {
            // Packed 32-byte digests must be strictly sorted and unique for canonical encoding.
            for (i in 1 until itemCount) {
                require(compareDigestSlice(raw, (i - 1) * 32, i * 32) < 0)
            }
            val expected = computeCatalogBatchPackedDigest(raw, itemCount)
            require(expected == itemsCommitmentDigest)
        } finally {
            raw.fill(0)
        }
    }

    fun unpackDigestSet(): Set<PayloadDigest> {
        val raw = packedDigests.copyBytes()
        return try {
            val result = HashSet<PayloadDigest>((itemCount * 4) / 3 + 1)
            for (i in 0 until itemCount) {
                result += PayloadDigest(hexDigestSlice(raw, i * 32))
            }
            result
        } finally {
            raw.fill(0)
        }
    }

    override fun toString(): String = "NativeCatalogBatchRecordV1([REDACTED])"
}

internal data class NativeCatalogBatchStateV1(
    val generation: Long,
    val records: List<NativeCatalogBatchRecordV1>,
) {
    init {
        require(generation in 0 until Long.MAX_VALUE)
        require(records.size in 1..CompanyCatalogBatchProfileV1.MAXIMUM_BATCHES)
        require(records.map { it.originalActionId }.distinct().size == records.size)
        require(records.map { it.batchId }.distinct().size == records.size)
        require(records.map { it.keyId }.distinct().size == records.size)
        val totalItems = records.sumOf { it.itemCount }
        require(totalItems in 1..CompanyCatalogBatchProfileV1.MAXIMUM_TOTAL_ITEMS)
    }

    fun next(record: NativeCatalogBatchRecordV1): NativeCatalogBatchStateV1 {
        if (generation >= Long.MAX_VALUE - 1) selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
        return copy(generation = generation + 1, records = records + record)
    }

    override fun toString(): String = "NativeCatalogBatchStateV1([REDACTED])"
}

internal data class VerifiedNativeCatalogBatch(
    val keyId: DomainId,
    val batchId: DomainId,
    val publicKey: SelfOwnedOctetsV1,
    val itemDigests: Set<PayloadDigest>,
)

internal object SelfOwnedCatalogBatchLedgerV2 : SelfOwnedCompanyLedgerDefinitionV2 {
    override val ledgerDomain: String = "native-company-catalog-batch-ledger/v2"
    override val aadDomain: String = "native-company-catalog-batch-ledger-aad/v2"
    override val purpose: String = "ORIGINAL_NATIVE_COMPANY_CATALOG_BATCHES_V2"
}

internal interface LocalCompanyCatalogBatchController {
    suspend fun publishCatalogBatch(
        proposal: CompanyCatalogBatchProposal,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<CompanyCatalogBatchOutput>
}

internal object NativeCatalogBatchWireV1 {
    fun packSortedDigests(digests: Collection<PayloadDigest>): SelfOwnedOctetsV1 {
        val sorted = digests.sortedBy { it.value }
        val packed = ByteArray(sorted.size * 32)
        return try {
            for (i in sorted.indices) {
                val hex = sorted[i].value
                val base = i * 32
                for (b in 0 until 32) {
                    packed[base + b] = ((hex[b * 2].digitToInt(16) shl 4) or hex[b * 2 + 1].digitToInt(16)).toByte()
                }
            }
            SelfOwnedOctetsV1(packed, CompanyCatalogBatchProfileV1.MAXIMUM_PACKED_DIGEST_BYTES)
        } finally {
            packed.fill(0)
        }
    }

    fun encode(value: NativeCatalogBatchStateV1): ByteArray =
        selfOwnedEncode(CompanyCatalogBatchProfileV1.LEDGER_DOMAIN, CompanyBusinessPublicationProfileV1.MAXIMUM_PLAINTEXT_BYTES) {
            long(value.generation)
            int(value.records.size)
            for (record in value.records) {
                id(record.originalActionId)
                id(record.company.organizationId)
                id(record.company.companyId)
                id(record.batchId)
                id(record.keyId)
                long(record.head.accountRevision)
                long(record.head.credentialRevision)
                int(record.head.boot)
                long(record.head.expiresElapsedMillis)
                octets(record.publicKey)
                octets(record.rootEndorsement)
                string(record.itemsCommitmentDigest.value)
                octets(record.packedDigests)
            }
        }

    fun decode(bytes: ByteArray): NativeCatalogBatchStateV1 =
        selfOwnedDecode(bytes, CompanyCatalogBatchProfileV1.LEDGER_DOMAIN) {
            val generation = long()
            val count = int()
            require(count in 1..CompanyCatalogBatchProfileV1.MAXIMUM_BATCHES)
            NativeCatalogBatchStateV1(
                generation,
                List(count) {
                    val actionId = id()
                    val company = CompanyScope(id(), id())
                    val batchId = id()
                    val keyId = id()
                    val head = NativeCompanyBusinessPublicationHeadV1(long(), long(), int(), long())
                    val publicKey = octets(32)
                    val rootEndorsement = octets(64)
                    val commitment = PayloadDigest(string(64))
                    val packedDigests = octets(CompanyCatalogBatchProfileV1.MAXIMUM_PACKED_DIGEST_BYTES)
                    NativeCatalogBatchRecordV1(
                        actionId, company, batchId, keyId, head, publicKey, rootEndorsement, commitment, packedDigests,
                    )
                },
            )
        }

    fun actionMessage(
        originalActionId: DomainId,
        company: CompanyScope,
        batchId: DomainId,
        keyId: DomainId,
        itemCount: Int,
        itemsCommitmentDigest: PayloadDigest,
        original: SelfOwnedCompanyBootstrapView,
    ): ByteArray = selfOwnedEncode(CompanyCatalogBatchProfileV1.ACTION_DOMAIN) {
        string(CompanyCatalogBatchProfileV1.PURPOSE)
        commonFields(originalActionId, company, batchId, keyId, itemCount, itemsCommitmentDigest, original)
    }

    fun endorsementMessage(
        record: NativeCatalogBatchRecordV1,
        original: SelfOwnedCompanyBootstrapView,
    ): ByteArray = selfOwnedEncode(CompanyCatalogBatchProfileV1.ROOT_ENDORSEMENT_DOMAIN) {
        string(CompanyCatalogBatchProfileV1.PURPOSE)
        string("NATIVE_NEW_LOCAL_COMPANY_ONLY_NOT_CENTRAL_REGISTRATION_OR_IMPORTED_AUTHORITY")
        string("P256-SHA256-ENDORSEMENT")
        string("Ed25519-CANONICAL-CATALOG-SKU-BATCH-CONTENT")
        commonFields(
            record.originalActionId, record.company, record.batchId, record.keyId,
            record.itemCount, record.itemsCommitmentDigest, original,
        )
        long(record.head.accountRevision)
        long(record.head.credentialRevision)
        int(record.head.boot)
        long(record.head.expiresElapsedMillis)
        octets(record.publicKey)
    }

    /** Exact closed-message guard for desktop V2 root signing. */
    fun requireRootEndorsementMessage(bytes: ByteArray) {
        selfOwnedDecode(bytes, CompanyCatalogBatchProfileV1.ROOT_ENDORSEMENT_DOMAIN) {
            require(string(96) == CompanyCatalogBatchProfileV1.PURPOSE)
            require(string(96) == "NATIVE_NEW_LOCAL_COMPANY_ONLY_NOT_CENTRAL_REGISTRATION_OR_IMPORTED_AUTHORITY")
            require(string(64) == "P256-SHA256-ENDORSEMENT")
            require(string(64) == "Ed25519-CANONICAL-CATALOG-SKU-BATCH-CONTENT")
            id(); id(); id(); id(); id()
            id(); id(); id(); id(); id()
            require(string(64) == CompanyBusinessPublicationKind.CATALOG_SKU_V1.name)
            require(string(64) == CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain)
            val count = int()
            require(count in 1..CompanyCatalogBatchProfileV1.MAXIMUM_BATCH_ITEMS)
            PayloadDigest(string(64))
            long(); long(); int(); long()
            require(octets(32).size == 32)
        }
    }

    fun validateTransition(previous: NativeCatalogBatchStateV1?, next: NativeCatalogBatchStateV1) {
        if (previous == null) {
            require(next.generation == 0L && next.records.size == 1)
            return
        }
        require(next.generation == previous.generation + 1L && next.records.size == previous.records.size + 1)
        require(next.records.take(previous.records.size) == previous.records)
    }

    private fun SelfOwnedWireWriterV1.commonFields(
        originalActionId: DomainId,
        company: CompanyScope,
        batchId: DomainId,
        keyId: DomainId,
        itemCount: Int,
        itemsCommitmentDigest: PayloadDigest,
        original: SelfOwnedCompanyBootstrapView,
    ) {
        id(original.original.rootId)
        id(original.original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId)
        id(original.original.actionId)
        id(original.headAuthorityId)
        id(original.headEnrollmentId)
        id(company.organizationId)
        id(company.companyId)
        id(originalActionId)
        id(batchId)
        id(keyId)
        string(CompanyBusinessPublicationKind.CATALOG_SKU_V1.name)
        string(CompanyBusinessPublicationKind.CATALOG_SKU_V1.domain)
        int(itemCount)
        string(itemsCommitmentDigest.value)
    }
}

private fun computeCatalogBatchItemsDigest(digests: Collection<PayloadDigest>): PayloadDigest {
    val packed = NativeCatalogBatchWireV1.packSortedDigests(digests)
    val raw = packed.copyBytes()
    return try {
        computeCatalogBatchPackedDigest(raw, digests.size)
    } finally {
        raw.fill(0)
    }
}

private fun computeCatalogBatchPackedDigest(raw: ByteArray, itemCount: Int): PayloadDigest {
    val prefix = "ukkera.company-sku-batch-items/v1\n$itemCount\n".encodeToByteArray()
    val combined = ByteArray(prefix.size + raw.size)
    return try {
        prefix.copyInto(combined, 0)
        raw.copyInto(combined, prefix.size)
        sha256(combined)
    } finally {
        prefix.fill(0)
        combined.fill(0)
    }
}

private fun compareDigestSlice(raw: ByteArray, leftOffset: Int, rightOffset: Int): Int {
    for (i in 0 until 32) {
        val a = raw[leftOffset + i].toInt() and 0xFF
        val b = raw[rightOffset + i].toInt() and 0xFF
        if (a != b) return a - b
    }
    return 0
}

private val HEX_CHARS = "0123456789abcdef".toCharArray()

private fun hexDigestSlice(raw: ByteArray, offset: Int): String {
    val out = CharArray(64)
    for (i in 0 until 32) {
        val v = raw[offset + i].toInt() and 0xFF
        out[i * 2] = HEX_CHARS[v ushr 4]
        out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
    }
    return out.concatToString()
}
