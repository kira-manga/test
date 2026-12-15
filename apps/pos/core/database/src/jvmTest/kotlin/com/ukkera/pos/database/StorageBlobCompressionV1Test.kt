package com.ukkera.pos.database

import androidx.room3.useReaderConnection
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Verifies #717 / #693 / #728 additive lossless LZ4 storage compression for
 * `journal_envelope` (`>= 4 KiB`, length-prefixed `ukkera.journal/lz4/v1` tag),
 * `journal_fragment_v2`, `aggregate_state`, `runtime_history_chunk_v2`, `runtime_history_state_node_v1`,
 * and self-delimiting archive blobs (`MasterHistoryCompactionExecutorV1`):
 * - Bit-for-bit deterministic round-trip & substantial size reduction on repetitive POS JSON/binary payloads.
 * - 100% backward compatibility with legacy uncompressed rows (passthrough).
 * - Lossless round-trip even if an incompressible/small raw blob happens to start with the 8-byte MAGIC prefix.
 * - Fail-closed rejection of tampered headers, truncated streams, oversized lengths, and non-shrinking wrappers.
 * - End-to-end `AtomicMasterStore` large-envelope LZ4 storage + cold reopen + `decodeRetainedCommand` verification.
 */
class StorageBlobCompressionV1Test {

    @Test
    fun repetitivePayloadCompressesDeterministicallyAndRoundTripsIdentically() {
        val sample = buildString {
            repeat(400) { idx ->
                append("""{"sku":"SKU-001","qty":"1.000000","price":10000,"vat":1400,"seq":$idx}""")
            }
        }.encodeToByteArray()

        val encoded1 = StorageBlobCompressionV1.encodeIfSmaller(sample)
        val encoded2 = StorageBlobCompressionV1.encodeIfSmaller(sample)
        assertContentEquals(encoded1, encoded2, "LZ4 storage compression must be bit-for-bit deterministic")
        assertTrue(StorageBlobCompressionV1.isCompressed(encoded1))
        assertTrue(
            encoded1.size < sample.size / 3,
            "Expected >66% compression on repetitive POS payload (raw=${sample.size}, compressed=${encoded1.size})",
        )

        val decoded = StorageBlobCompressionV1.decode(encoded1, maxOutputBytes = 65_536, expectedLength = sample.size)
        assertContentEquals(sample, decoded)

        val decodedChunk = StorageBlobCompressionV1.decodeHistoryChunk(encoded1)
        assertContentEquals(sample, decodedChunk)
    }

    @Test
    fun legacyUncompressedAndIncompressibleBlobsPassThroughCleanly() {
        val tiny = "small-legacy-row".encodeToByteArray()
        assertFalse(StorageBlobCompressionV1.isCompressed(tiny))
        assertContentEquals(tiny, StorageBlobCompressionV1.encodeIfSmaller(tiny))
        assertContentEquals(tiny, StorageBlobCompressionV1.decode(tiny, maxOutputBytes = 65_536, expectedLength = tiny.size))

        // Pseudo-random incompressible 512-byte buffer must stay uncompressed (never expand)
        var state = 0x9E3779B97F4A7C15UL
        val randomBytes = ByteArray(512) {
            state = state * 6364136223846793005UL + 1442695040888963407UL
            (state shr 56).toByte()
        }
        val stored = StorageBlobCompressionV1.encodeIfSmaller(randomBytes)
        assertFalse(StorageBlobCompressionV1.isCompressed(stored))
        assertContentEquals(randomBytes, stored)
        assertContentEquals(randomBytes, StorageBlobCompressionV1.decode(stored, maxOutputBytes = 65_536, expectedLength = randomBytes.size))

        // Raw blob starting with the exact 8-byte MAGIC prefix ("UKZ4\u0001\u0000\u0000\u0000")
        // and left uncompressed (below minInputBytes or incompressible) must round-trip losslessly
        // when expectedLength matches stored.size (no false-positive decompression!).
        val magicPrefixShort = byteArrayOf(
            0x55, 0x4B, 0x5A, 0x34, 0x01, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x40, 0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte(),
        )
        val encodedMagicShort = StorageBlobCompressionV1.encodeIfSmaller(magicPrefixShort)
        assertContentEquals(magicPrefixShort, encodedMagicShort)
        assertContentEquals(
            magicPrefixShort,
            StorageBlobCompressionV1.decode(encodedMagicShort, maxOutputBytes = 65_536, expectedLength = magicPrefixShort.size),
        )
    }

    @Test
    fun tamperedTruncatedAndLengthMismatchedBlobsFailClosed() {
        val sample = ("{\"order\":\"ORD-2026\",\"line\":\"SKU-A\",\"tax\":1400}".repeat(100)).encodeToByteArray()
        val encoded = StorageBlobCompressionV1.encodeIfSmaller(sample)
        assertTrue(StorageBlobCompressionV1.isCompressed(encoded))

        // Expected length mismatch -> IllegalStateException
        assertFailsWith<IllegalStateException> {
            StorageBlobCompressionV1.decode(encoded, maxOutputBytes = 65_536, expectedLength = sample.size - 1)
        }
        // Max output bound exceeded -> IllegalStateException
        assertFailsWith<IllegalStateException> {
            StorageBlobCompressionV1.decode(encoded, maxOutputBytes = sample.size - 1)
        }
        // Truncated LZ4 stream -> IllegalStateException / RuntimeHistoryFormatRejectedV2
        val truncated = encoded.copyOf(encoded.size - 3)
        assertFailsWith<IllegalStateException> {
            StorageBlobCompressionV1.decode(truncated, maxOutputBytes = 65_536, expectedLength = sample.size)
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            StorageBlobCompressionV1.decodeHistoryChunk(truncated)
        }
        // Corrupted payload byte inside LZ4 stream -> fails closed
        val corrupted = encoded.copyOf().also { it[12] = (it[12].toInt() xor 0xFF).toByte() }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            StorageBlobCompressionV1.decodeHistoryChunk(corrupted)
        }
    }

    @Test
    fun atomicMasterStoreCompressesLargeJournalEnvelopeAndSurvivesColdReopen() = runBlocking {
        val fixture = StoreFixture()
        val largeDocId = testId(950)
        val largeDocId2 = testId(951)
        val largePayload = ("{\"receipt\":\"SALE-950\",\"item\":\"SKU-A\",\"qty\":\"1.000000\",\"net\":10000,\"tax\":1400}".repeat(500))
            .encodeToByteArray() // ~36 KB (<= 65,536 B MAX_STORED_BYTES; total envelope with normalized+result+2 writes > 140 KB > 65,536 B threshold!)
        val largeHandler = object : MasterCommandHandler {
            override val key = CommandKey("qualification.large-envelope", 1)
            override val writableKinds = setOf("qualification.large-envelope")
            override val claimNamespaces = emptySet<String>()
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(
                normalized: StoredBytes,
                view: CommandReadView,
                context: CommandContext,
            ): PreparedMutation = object : PreparedMutation() {
                override val requirement = AuthorizationRequirement(
                    Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
                    view.scope,
                    ActionBinding(largeDocId, Revision(0), context.semanticDigest, context.operationId, "large.envelope"),
                )
                override val affectedResources = setOf(
                    com.ukkera.pos.recovery.RecoveryResourceKey(com.ukkera.pos.recovery.RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
                    com.ukkera.pos.recovery.RecoveryResourceKey(com.ukkera.pos.recovery.RecoveryResourceKind.STOCK, largeDocId),
                )
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Apply(
                        StoredBytes(largePayload),
                        listOf(
                            AggregateChange(AggregateKey("qualification.large-envelope", largeDocId), null, "large/v1", StoredBytes(largePayload)),
                            AggregateChange(AggregateKey("qualification.large-envelope", largeDocId2), null, "large/v1", StoredBytes(largePayload)),
                        ),
                    )
            }
        }

        val opId = OperationId.random()
        val dbPath = fixture.path
        try {
            fixture.seed()
            val store = AtomicMasterStore(
                fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(largeHandler),
                fixture.auth, fixture.runtime, MasterClock { fixture.clockValue },
            )
            val reply = assertIs<MutationReply.Recorded>(
                store.execute(testPrincipal(), MutationRequest(opId, largeHandler.key, StoredBytes(largePayload))),
            )
            assertTrue(reply.committed)
            assertContentEquals(largePayload, reply.result.copyBytes())

            // Verify journal_envelope stored on disk is compressed (< 50% of largePayload)
            val storedEnvelopeSize = fixture.database.facts().retainedJournal(TEST_SCOPE.storageKey(), opId.value)!!.envelope.size
            assertTrue(
                storedEnvelopeSize < largePayload.size / 2,
                "Expected LZ4-compressed journal_envelope < ${largePayload.size / 2} B, got $storedEnvelopeSize B",
            )
            fixture.close()

            // Cold reopen and verify retainedCommand decodes exact normalized, result, and aggregateWrites!
            val reopened = StoreFixture(path = dbPath)
            try {
                val opRow = reopened.database.facts().operation(TEST_SCOPE.storageKey(), opId.value)
                val jRow = reopened.database.facts().retainedJournal(TEST_SCOPE.storageKey(), opId.value)
                val decoded = checkNotNull(decodeRetainedCommand(TEST_SCOPE, opId, opRow, jRow))
                assertEquals(opId, decoded.operationId)
                assertContentEquals(largePayload, decoded.normalized.copyBytes())
                assertContentEquals(largePayload, decoded.result.copyBytes())
                assertEquals(2, decoded.aggregateWrites.size)
                assertContentEquals(largePayload, decoded.aggregateWrites[0].payload.copyBytes())
                assertContentEquals(largePayload, decoded.aggregateWrites[1].payload.copyBytes())
            } finally {
                reopened.close()
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun atomicMasterStoreCompressesOrdinaryRetailJournalEnvelopeAt4KiBThreshold() = runBlocking {
        val fixture = StoreFixture()
        val saleId = testId(952)
        val retailPayload = ("{\"sale\":\"ORD-1001\",\"sku\":\"SKU-001\",\"qty\":\"1.000000\",\"net\":10000,\"tax\":1400}".repeat(75))
            .encodeToByteArray() // ~5.3 KiB typical retail payload (>= 4 KiB threshold)
        val retailHandler = object : MasterCommandHandler {
            override val key = CommandKey("qualification.retail-envelope", 1)
            override val writableKinds = setOf("qualification.retail-envelope")
            override val claimNamespaces = emptySet<String>()
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(
                normalized: StoredBytes,
                view: CommandReadView,
                context: CommandContext,
            ): PreparedMutation = object : PreparedMutation() {
                override val requirement = AuthorizationRequirement(
                    Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
                    view.scope,
                    ActionBinding(saleId, Revision(0), context.semanticDigest, context.operationId, "retail.envelope"),
                )
                override val affectedResources = setOf(
                    com.ukkera.pos.recovery.RecoveryResourceKey(com.ukkera.pos.recovery.RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
                    com.ukkera.pos.recovery.RecoveryResourceKey(com.ukkera.pos.recovery.RecoveryResourceKind.STOCK, saleId),
                )
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Apply(
                        StoredBytes(retailPayload),
                        listOf(AggregateChange(AggregateKey("qualification.retail-envelope", saleId), null, "retail/v1", StoredBytes(retailPayload))),
                    )
            }
        }
        val opId = OperationId.random()
        try {
            fixture.seed()
            val store = AtomicMasterStore(
                fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(retailHandler),
                fixture.auth, fixture.runtime, MasterClock { fixture.clockValue },
            )
            val reply = assertIs<MutationReply.Recorded>(
                store.execute(testPrincipal(), MutationRequest(opId, retailHandler.key, StoredBytes(retailPayload))),
            )
            assertTrue(reply.committed)
            val jRow = checkNotNull(fixture.database.facts().retainedJournal(TEST_SCOPE.storageKey(), opId.value))
            assertTrue(
                jRow.envelope.size < retailPayload.size,
                "Expected >=4 KiB retail journal_envelope LZ4-compressed below raw payload (${retailPayload.size} B), got ${jRow.envelope.size} B",
            )
            val opRow = fixture.database.facts().operation(TEST_SCOPE.storageKey(), opId.value)
            val decoded = checkNotNull(decodeRetainedCommand(TEST_SCOPE, opId, opRow, jRow))
            assertContentEquals(retailPayload, decoded.normalized.copyBytes())
            assertContentEquals(retailPayload, decoded.aggregateWrites.single().payload.copyBytes())
            // Verify aggregate_state.payload is ALSO stored LZ4-compressed while preserving uncompressed payloadHash (#728)
            val rawAggRow = checkNotNull(fixture.database.facts().aggregate(TEST_SCOPE.storageKey(), "qualification.retail-envelope", saleId.value))
            assertTrue(
                StorageBlobCompressionV1.isCompressed(rawAggRow.payload) && rawAggRow.payload.size < retailPayload.size,
                "Expected aggregate_state.payload LZ4-compressed below ${retailPayload.size} B, got ${rawAggRow.payload.size} B",
            )
            assertEquals(sha256(retailPayload).value, rawAggRow.payloadHash)
            val readAgg = fixture.database.useReaderConnection {
                readCurrentAggregate(fixture.database.facts(), TEST_SCOPE, AggregateKey("qualification.retail-envelope", saleId)) {}
            }
            assertNotNull(readAgg)
            assertContentEquals(retailPayload, readAgg.payload.copyBytes())
            assertEquals(sha256(retailPayload), readAgg.digest)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun historyChunkAggregateAndStateNodeDecodersFailClosedOnCorruption() {
        val sample = "{\"node\":\"merkle-leaf\",\"entries\":[1,2,3,4,5,6,7,8,9,10]}".repeat(8).encodeToByteArray()
        val compressed = StorageBlobCompressionV1.encodeIfSmaller(sample, 64)
        assertTrue(StorageBlobCompressionV1.isCompressed(compressed))
        assertContentEquals(sample, StorageBlobCompressionV1.decodeHistoryChunk(compressed))
        assertContentEquals(sample, StorageBlobCompressionV1.decodeHistoryAggregate(compressed))
        assertContentEquals(sample, StorageBlobCompressionV1.decodeStateTreeNode(compressed, 65_536))

        // Truncating the compressed block violates the declared UKZ4 raw-length / block boundary fail-closed.
        val corrupt = compressed.copyOf(compressed.size - 2)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { StorageBlobCompressionV1.decodeHistoryChunk(corrupt) }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { StorageBlobCompressionV1.decodeHistoryAggregate(corrupt) }
        val treeErr = assertFailsWith<RuntimeStateTreeRejectedV1> {
            StorageBlobCompressionV1.decodeStateTreeNode(corrupt, 65_536)
        }
        assertEquals(RuntimeStateTreeFailureV1.CORRUPT_NODE, treeErr.failure)
    }
}
