package com.ukkera.pos.security

/** Verifies the bytes committed by an already pinned V3 history event. */
public object NativeHistoryCheckpointCommitmentV3 {
    private const val HEADER_DOMAIN = "ukkera.runtime-history/event-header/v3"
    private const val EVENT_DOMAIN = "ukkera.runtime-history/event-commit/v3"
    private const val DIGEST_BYTES = 32
    private const val ROOT_TRAILER_BYTES = 3 * DIGEST_BYTES + 4

    public class Root internal constructor(
        public val digest: PayloadDigest,
        public val byteLength: Int,
        public val profile: PayloadDigest,
    )

    public fun eventDigest(
        headerDigest: PayloadDigest,
        bodyDigest: PayloadDigest,
        encodedBytes: Long,
        changeCount: Int,
        chunkCount: Int,
    ): PayloadDigest {
        require(encodedBytes in 1L..NativeHistoryPhysicalReadProfileV2.MAX_EVENT_BYTES)
        require(changeCount in 0..NativeHistoryPhysicalReadProfileV2.MAX_CHANGES &&
            chunkCount in 1..NativeHistoryPhysicalReadProfileV2.MAX_EVENT_CHUNKS)
        val out = NativeHistoryWriterV2(256)
        try {
            out.string(EVENT_DOMAIN)
            out.rawDigest(headerDigest)
            out.rawDigest(bodyDigest)
            out.long(encodedBytes)
            out.int(changeCount)
            out.int(chunkCount)
            val bytes = out.finish()
            return try { sha256(bytes) } finally { bytes.fill(0) }
        } finally { out.clear() }
    }

    /** Authenticates a root against [pinnedEventDigest] from the native owner. The immutable
     * V3 header suffix is root digest, root length, checkpoint profile and body digest. */
    public fun requirePinnedRoot(
        pinnedEventDigest: PayloadDigest,
        headerBytes: ByteArray,
        encodedBytes: Long,
        changeCount: Int,
        chunkCount: Int,
    ): Root {
        require(headerBytes.size in ROOT_TRAILER_BYTES + 32..NativeHistoryPhysicalReadProfileV2.MAX_SQL_TEXT_BYTES)
        require(encodedBytes >= headerBytes.size + 4L)
        val snapshot = headerBytes.copyOf()
        val header = NativeHistoryReaderV2(snapshot)
        val core = snapshot.copyOfRange(0, snapshot.size - DIGEST_BYTES)
        try {
            require(header.string(64) == HEADER_DOMAIN && header.int() == 3 &&
                header.string(64) == SelfOwnedNativeHistoryWireV2.PROFILE)
            val bodyDigest = snapshot.rawDigest(core.size)
            require(eventDigest(sha256(core), bodyDigest, encodedBytes, changeCount, chunkCount) == pinnedEventDigest)
            val start = snapshot.size - ROOT_TRAILER_BYTES
            val length = start + DIGEST_BYTES
            var rootBytes = 0
            repeat(4) { rootBytes = (rootBytes shl 8) or (snapshot[length + it].toInt() and 255) }
            val root = snapshot.rawDigest(start)
            require(rootBytes in 1..StateTreePointProofV1.MAX_NODE_BYTES && root != StateTreePointProofV1.EMPTY_ROOT_DIGEST)
            return Root(root, rootBytes, snapshot.rawDigest(length + 4))
        } finally {
            header.clear()
            core.fill(0)
            snapshot.fill(0)
        }
    }

    private fun NativeHistoryWriterV2.rawDigest(digest: PayloadDigest) {
        repeat(DIGEST_BYTES) { index ->
            byte((digest.value[index * 2].digitToInt(16) shl 4) or digest.value[index * 2 + 1].digitToInt(16))
        }
    }

    private fun ByteArray.rawDigest(offset: Int): PayloadDigest = PayloadDigest(buildString(2 * DIGEST_BYTES) {
        repeat(DIGEST_BYTES) { index ->
            val value = this@rawDigest[offset + index].toInt() and 255
            append("0123456789abcdef"[value ushr 4])
            append("0123456789abcdef"[value and 15])
        }
    })
}
