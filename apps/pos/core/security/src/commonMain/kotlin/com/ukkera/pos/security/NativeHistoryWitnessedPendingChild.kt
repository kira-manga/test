package com.ukkera.pos.security

/**
 * Bounded physical data from an actually closed native pager. The pending commit witness
 * authenticates submission and the selected event header. The consumer still verifies the
 * body, its selected results and present business state before making any recovery decision.
 */
public class NativeHistoryWitnessedPendingChild internal constructor(
    public val original: OriginalNativeHistorySnapshot,
    public val parentEvent: NativeHistoryPhysicalRowV2,
    public val childEvent: NativeHistoryPhysicalRowV2,
    versions: List<NativeHistoryPhysicalRowV2>,
    chunks: List<NativeHistoryPhysicalRowV2>,
    currentRows: List<NativeHistoryPhysicalRowV2>,
) {
    private val versionRows = versions.toList()
    private val chunkRows = chunks.toList()
    private val current = currentRows.toList()
    public val versions: List<NativeHistoryPhysicalRowV2> get() = versionRows.toList()
    public val chunks: List<NativeHistoryPhysicalRowV2> get() = chunkRows.toList()

    public val currentRows: List<NativeHistoryPhysicalRowV2> get() = current.toList()

    public fun clear() {
        parentEvent.clear()
        childEvent.clear()
        versionRows.forEach(NativeHistoryPhysicalRowV2::clear)
        chunkRows.forEach(NativeHistoryPhysicalRowV2::clear)
        current.forEach(NativeHistoryPhysicalRowV2::clear)
    }

    override fun toString(): String = "NativeHistoryWitnessedPendingChild([REDACTED])"

    public companion object {
        public const val MAX_VERSIONS: Int = 64
        public const val MAX_CHUNKS: Int = 32
    }
}

/** Loan-bound state nodes from the same read transaction as the selected pending child. */
public class NativeHistoryWitnessedPendingStateNodes internal constructor(
    read: (PayloadDigest, Int, ByteArray) -> ByteArray?,
) {
    private var reader: ((PayloadDigest, Int, ByteArray) -> ByteArray?)? = read

    public fun readNode(digest: PayloadDigest, byteLength: Int, location: ByteArray): ByteArray? =
        checkNotNull(reader)(digest, byteLength, location)

    internal fun close() { reader = null }
}

/** SQL evidence captured by the installed typed writer immediately before the native final gate. */
public class NativeOrdinaryCommitEvidenceV2(
    public val headerDigest: PayloadDigest,
    public val bodySeal: PayloadDigest,
) {
    override fun toString(): String = "NativeOrdinaryCommitEvidenceV2([REDACTED])"

    public companion object {
        /** Version and chunk order is physical event ordinal order. After-images use the same
         * order as versions. Each digest binds the complete canonical physical row and its rowid. */
        public fun seal(
            versions: List<PayloadDigest>,
            chunks: List<PayloadDigest>,
            afterRows: List<PayloadDigest>,
        ): PayloadDigest {
            require(versions.size in 1..NativeHistoryWitnessedPendingChild.MAX_VERSIONS &&
                chunks.size in 1..NativeHistoryWitnessedPendingChild.MAX_CHUNKS &&
                afterRows.size == versions.size)
            val writer = NativeHistoryWriterV2(16 * 1024)
            return try {
                writer.string("ukkera.runtime-history/ordinary-committed-physical-body/v1")
                writer.int(versions.size)
                for (digest in versions) writer.digest(digest)
                writer.int(chunks.size)
                for (digest in chunks) writer.digest(digest)
                for (digest in afterRows) writer.digest(digest)
                val bytes = writer.finish()
                try { sha256(bytes) } finally { bytes.fill(0) }
            } finally { writer.clear() }
        }
    }
}
