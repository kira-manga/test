package com.ukkera.pos.app.gateway

import com.ukkera.pos.types.OperationId
import java.nio.ByteBuffer

/**
 * One exact encrypted journal transition: either a single file replacement / immutable archive
 * addition ([Single], v1 wire format) or an atomic archive-segment compaction ([Compact], v2
 * wire format). This private write-ahead record contains ciphertext, not credentials in plaintext.
 * It is NOT authority on its own: recovery requires the existing native successor head and the
 * complete before/after file cut. A missing successor never permits creation of a head from this
 * filesystem record.
 */
internal sealed class ClientJournalWrite {
    abstract val previousSequence: Long
    abstract val previousDigest: String
    abstract val nextDigest: String
    abstract fun clear()
    override fun toString(): String = "ClientJournalWrite([REDACTED])"

    class Single(
        override val previousSequence: Long,
        override val previousDigest: String,
        override val nextDigest: String,
        val archiveId: OperationId?,
        val ciphertext: ByteArray,
    ) : ClientJournalWrite() {
        override fun clear() { ciphertext.fill(0) }
    }

    class Compact(
        override val previousSequence: Long,
        override val previousDigest: String,
        override val nextDigest: String,
        val segmentName: String,
        val compactedNames: List<String>,
        val segmentCiphertext: ByteArray,
        val manifestCiphertext: ByteArray,
    ) : ClientJournalWrite() {
        override fun clear() {
            segmentCiphertext.fill(0)
            manifestCiphertext.fill(0)
        }
    }

    class Prune(
        override val previousSequence: Long,
        override val previousDigest: String,
        override val nextDigest: String,
        val prunedSegmentNames: List<String>,
        val manifestCiphertext: ByteArray,
    ) : ClientJournalWrite() {
        override fun clear() {
            manifestCiphertext.fill(0)
        }
    }
}

/** Persisted local recovery format; independent of the unchanged journal/credential formats. */
internal object ClientJournalWriteCodecV1 {
    const val FILE_NAME = "write-ahead.v1.pending"
    const val MAX_HEADER_BYTES = 117
    const val MAX_PRUNE_SEGMENTS = 256
    const val MAX_COMPACT_HEADER_BYTES =
        4 + 8 + 32 + 32 + 2 + 27 + 4 + ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT * 43 + 4 + 4
    private const val MAGIC = 0x41435731
    private const val MAGIC_COMPACT_V2 = 0x41435732
    private const val MAGIC_PRUNE_V3 = 0x41435733
    private const val ARCHIVE_NAME_BYTES = 43 // 36-char UUID + ".v1.enc"

    fun encode(value: ClientJournalWrite, maximumCiphertext: Int, maximumSegmentCiphertext: Int = 0): ByteArray = when (value) {
        is ClientJournalWrite.Single -> encodeSingle(value, maximumCiphertext)
        is ClientJournalWrite.Compact -> encodeCompact(value, maximumCiphertext, maximumSegmentCiphertext)
        is ClientJournalWrite.Prune -> encodePrune(value, maximumCiphertext)
    }

    fun decode(bytes: ByteArray, maximumCiphertext: Int, maximumSegmentCiphertext: Int = 0): ClientJournalWrite {
        check(bytes.size >= 4)
        val magic = ByteBuffer.wrap(bytes, 0, 4).int
        return when (magic) {
            MAGIC -> decodeSingle(bytes, maximumCiphertext)
            MAGIC_COMPACT_V2 -> decodeCompact(bytes, maximumCiphertext, maximumSegmentCiphertext)
            MAGIC_PRUNE_V3 -> decodePrune(bytes, maximumCiphertext)
            else -> error("client.journal.write-format")
        }
    }

    private fun encodeSingle(value: ClientJournalWrite.Single, maximumCiphertext: Int): ByteArray {
        validateSingle(value, maximumCiphertext)
        val out = ByteBuffer.allocate(MAX_HEADER_BYTES + value.ciphertext.size)
        try {
            out.putInt(MAGIC).putLong(value.previousSequence)
            decodeHex(value.previousDigest, 32).useWiped(out::put)
            decodeHex(value.nextDigest, 32).useWiped(out::put)
            out.put(if (value.archiveId == null) 0.toByte() else 1.toByte())
            value.archiveId?.value?.encodeToByteArray()?.useWiped(out::put)
            out.putInt(value.ciphertext.size).put(value.ciphertext)
            return out.array().copyOf(out.position())
        } finally { out.array().fill(0) }
    }

    private fun decodeSingle(bytes: ByteArray, maximumCiphertext: Int): ClientJournalWrite.Single {
        check(bytes.size in 82..(MAX_HEADER_BYTES + maximumCiphertext))
        val input = ByteBuffer.wrap(bytes)
        check(input.int == MAGIC)
        val sequence = input.long
        fun digest(): String = ByteArray(32).useWiped { input.get(it); encodeHex(it) }
        val previous = digest()
        val next = digest()
        val archive = when (input.get().toInt()) {
            0 -> null
            1 -> ByteArray(36).useWiped { input.get(it); OperationId(it.decodeToString(throwOnInvalidSequence = true)) }
            else -> error("client.journal.write-format")
        }
        val size = input.int
        check(size in 1..maximumCiphertext && size == input.remaining())
        val ciphertext = ByteArray(size)
        try {
            input.get(ciphertext)
            val value = ClientJournalWrite.Single(sequence, previous, next, archive, ciphertext)
            validateSingle(value, maximumCiphertext)
            encodeSingle(value, maximumCiphertext).useWiped { check(it.contentEquals(bytes)) }
            return value
        } catch (failure: Throwable) { ciphertext.fill(0); throw failure }
    }

    private fun encodeCompact(
        value: ClientJournalWrite.Compact,
        maximumManifestCiphertext: Int,
        maximumSegmentCiphertext: Int,
    ): ByteArray {
        validateCompact(value, maximumManifestCiphertext, maximumSegmentCiphertext)
        val segNameBytes = value.segmentName.encodeToByteArray(throwOnInvalidSequence = true)
        val capacity = MAX_COMPACT_HEADER_BYTES + value.segmentCiphertext.size + value.manifestCiphertext.size
        val out = ByteBuffer.allocate(capacity)
        try {
            out.putInt(MAGIC_COMPACT_V2).putLong(value.previousSequence)
            decodeHex(value.previousDigest, 32).useWiped(out::put)
            decodeHex(value.nextDigest, 32).useWiped(out::put)
            out.putShort(segNameBytes.size.toShort()).put(segNameBytes)
            out.putInt(value.compactedNames.size)
            for (name in value.compactedNames) {
                name.encodeToByteArray(throwOnInvalidSequence = true).useWiped {
                    check(it.size == ARCHIVE_NAME_BYTES)
                    out.put(it)
                }
            }
            out.putInt(value.segmentCiphertext.size).put(value.segmentCiphertext)
            out.putInt(value.manifestCiphertext.size).put(value.manifestCiphertext)
            return out.array().copyOf(out.position())
        } finally { out.array().fill(0) }
    }

    private fun decodeCompact(
        bytes: ByteArray,
        maximumManifestCiphertext: Int,
        maximumSegmentCiphertext: Int,
    ): ClientJournalWrite.Compact {
        check(maximumSegmentCiphertext > 0)
        check(bytes.size in 90..(MAX_COMPACT_HEADER_BYTES + maximumSegmentCiphertext + maximumManifestCiphertext))
        val input = ByteBuffer.wrap(bytes)
        check(input.int == MAGIC_COMPACT_V2)
        val sequence = input.long
        fun digest(): String = ByteArray(32).useWiped { input.get(it); encodeHex(it) }
        val previous = digest()
        val next = digest()
        val segNameLen = input.short.toInt() and 0xffff
        check(segNameLen in 1..64 && input.remaining() >= segNameLen + 4)
        val segmentName = ByteArray(segNameLen).useWiped { input.get(it); it.decodeToString(throwOnInvalidSequence = true) }
        val count = input.int
        check(count in 1..ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT)
        check(input.remaining() >= count * ARCHIVE_NAME_BYTES + 8)
        val compactedNames = ArrayList<String>(count)
        for (i in 0 until count) {
            val name = ByteArray(ARCHIVE_NAME_BYTES).useWiped { input.get(it); it.decodeToString(throwOnInvalidSequence = true) }
            compactedNames += name
        }
        val segSize = input.int
        check(segSize in 1..maximumSegmentCiphertext && input.remaining() >= segSize + 4)
        val segmentCiphertext = ByteArray(segSize)
        var manifestCiphertext: ByteArray? = null
        try {
            input.get(segmentCiphertext)
            val manSize = input.int
            check(manSize in 1..maximumManifestCiphertext && manSize == input.remaining())
            val manBytes = ByteArray(manSize)
            manifestCiphertext = manBytes
            input.get(manBytes)
            val value = ClientJournalWrite.Compact(
                previousSequence = sequence,
                previousDigest = previous,
                nextDigest = next,
                segmentName = segmentName,
                compactedNames = compactedNames,
                segmentCiphertext = segmentCiphertext,
                manifestCiphertext = manBytes,
            )
            validateCompact(value, maximumManifestCiphertext, maximumSegmentCiphertext)
            encodeCompact(value, maximumManifestCiphertext, maximumSegmentCiphertext).useWiped { check(it.contentEquals(bytes)) }
            return value
        } catch (failure: Throwable) {
            segmentCiphertext.fill(0)
            manifestCiphertext?.fill(0)
            throw failure
        }
    }

    private fun validateHeader(value: ClientJournalWrite) {
        check(value.previousSequence in 0 until Long.MAX_VALUE && value.previousDigest != value.nextDigest)
        for (digest in listOf(value.previousDigest, value.nextDigest))
            check(digest.length == 64 && digest.all { it in '0'..'9' || it in 'a'..'f' })
    }

    private fun validateSingle(value: ClientJournalWrite.Single, maximumCiphertext: Int) {
        validateHeader(value)
        value.archiveId?.let { check(CLIENT_JOURNAL_UUID_V1.matches(it.value)) }
        check(value.ciphertext.size in 1..maximumCiphertext)
    }

    private fun validateCompact(
        value: ClientJournalWrite.Compact,
        maximumManifestCiphertext: Int,
        maximumSegmentCiphertext: Int,
    ) {
        validateHeader(value)
        check(ClientArchiveSegmentCodecV2.isSegmentName(value.segmentName))
        check(value.compactedNames.size in 1..ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT)
        for (i in value.compactedNames.indices) {
            val name = value.compactedNames[i]
            check(name.length == ARCHIVE_NAME_BYTES && name.endsWith(".v1.enc"))
            check(CLIENT_JOURNAL_UUID_V1.matches(name.removeSuffix(".v1.enc")))
            if (i > 0) check(value.compactedNames[i - 1] < name)
        }
        check(value.segmentCiphertext.size in 1..maximumSegmentCiphertext)
        check(value.manifestCiphertext.size in 1..maximumManifestCiphertext)
    }

    private fun encodePrune(
        value: ClientJournalWrite.Prune,
        maximumManifestCiphertext: Int,
    ): ByteArray {
        validatePrune(value, maximumManifestCiphertext)
        val nameBytesList = value.prunedSegmentNames.map { it.encodeToByteArray(throwOnInvalidSequence = true) }
        val namesTotal = nameBytesList.sumOf { 2 + it.size }
        val out = ByteBuffer.allocate(4 + 8 + 32 + 32 + 4 + namesTotal + 4 + value.manifestCiphertext.size)
        try {
            out.putInt(MAGIC_PRUNE_V3).putLong(value.previousSequence)
            decodeHex(value.previousDigest, 32).useWiped(out::put)
            decodeHex(value.nextDigest, 32).useWiped(out::put)
            out.putInt(nameBytesList.size)
            for (nameBytes in nameBytesList) {
                out.putShort(nameBytes.size.toShort()).put(nameBytes)
            }
            out.putInt(value.manifestCiphertext.size).put(value.manifestCiphertext)
            return out.array().copyOf(out.position())
        } finally {
            out.array().fill(0)
            nameBytesList.forEach { it.fill(0) }
        }
    }

    private fun decodePrune(
        bytes: ByteArray,
        maximumManifestCiphertext: Int,
    ): ClientJournalWrite.Prune {
        val maxPruneHeader = 4 + 8 + 32 + 32 + 4 + MAX_PRUNE_SEGMENTS * (2 + 64) + 4
        check(bytes.size in 86..(maxPruneHeader + maximumManifestCiphertext))
        val input = ByteBuffer.wrap(bytes)
        check(input.int == MAGIC_PRUNE_V3)
        val sequence = input.long
        fun digest(): String = ByteArray(32).useWiped { input.get(it); encodeHex(it) }
        val previous = digest()
        val next = digest()
        val count = input.int
        check(count in 1..MAX_PRUNE_SEGMENTS)
        val names = ArrayList<String>(count)
        for (i in 0 until count) {
            check(input.remaining() >= 2)
            val len = input.short.toInt() and 0xffff
            check(len in 1..64 && input.remaining() >= len)
            names += ByteArray(len).useWiped { input.get(it); it.decodeToString(throwOnInvalidSequence = true) }
        }
        check(input.remaining() >= 4)
        val manSize = input.int
        check(manSize in 1..maximumManifestCiphertext && manSize == input.remaining())
        val manBytes = ByteArray(manSize)
        try {
            input.get(manBytes)
            val value = ClientJournalWrite.Prune(
                previousSequence = sequence,
                previousDigest = previous,
                nextDigest = next,
                prunedSegmentNames = names,
                manifestCiphertext = manBytes,
            )
            validatePrune(value, maximumManifestCiphertext)
            encodePrune(value, maximumManifestCiphertext).useWiped { check(it.contentEquals(bytes)) }
            return value
        } catch (failure: Throwable) {
            manBytes.fill(0)
            throw failure
        }
    }

    private fun validatePrune(
        value: ClientJournalWrite.Prune,
        maximumManifestCiphertext: Int,
    ) {
        validateHeader(value)
        check(value.prunedSegmentNames.size in 1..MAX_PRUNE_SEGMENTS)
        for (i in value.prunedSegmentNames.indices) {
            val name = value.prunedSegmentNames[i]
            check(ClientArchiveSegmentCodecV2.isSegmentName(name))
            if (i > 0) check(value.prunedSegmentNames[i - 1] < name)
        }
        check(value.manifestCiphertext.size in 1..maximumManifestCiphertext)
    }
}
