package com.ukkera.pos.database.coldhistory

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.LanGenuineProcessEndpoint
import com.ukkera.pos.database.LanLinuxOriginalOs
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.RetainedCommandIdentityV2
import com.ukkera.pos.database.RuntimeHistoryColdIndexStore
import com.ukkera.pos.database.RuntimeHistoryColdIo
import com.ukkera.pos.database.RuntimeHistoryColdMemory
import com.ukkera.pos.database.RuntimeHistoryColdOrder
import com.ukkera.pos.database.RuntimeHistoryColdProfile
import com.ukkera.pos.database.RuntimeHistoryColdTranscript
import com.ukkera.pos.database.RuntimeHistoryDao
import com.ukkera.pos.database.RuntimeHistoryEventHeaderV2
import com.ukkera.pos.database.RuntimeHistoryParentKindV2
import com.ukkera.pos.database.RuntimeWritePurposeV2
import com.ukkera.pos.database.StockSqlScalar
import com.ukkera.pos.database.StreamedProducerIdentityV2
import com.ukkera.pos.database.RuntimeHistoryColdRecords
import com.ukkera.pos.database.RuntimeHistoryFormatRejectedV2
import com.ukkera.pos.database.RuntimeHistoryScanner
import com.ukkera.pos.security.DesktopFiles
import com.ukkera.pos.security.DesktopOriginalOs
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.NativeHistoryUnavailable
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryClaimResult
import com.ukkera.pos.security.SelfOwnedNativeHistoryCustody
import com.ukkera.pos.security.SelfOwnedNativeHistoryDataPartition
import com.ukkera.pos.security.SelfOwnedNativeHistoryDataEntry
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession
import com.ukkera.pos.security.SelfOwnedNativeHistoryWorkspace
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored binding of the CHB-W01 stream and two CHB-W02 cancellation cuts. */
class NativeColdHistoryWorkspaceSupportingTest {
    @Test fun completeStreamAndCancelledWorkspaceCutsPreserveOriginal() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-workspace-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("Native history SOFTWARE workspace original retained at " + root)
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                val receipt = master.service.originalLocalClient().receipt.copyWireBytes()
                master.close()
                for (cut in listOf(null, StreamCut.APPEND, null, StreamCut.REPLAY, null)) {
                    runWorkspace(root, os, cut, receipt)
                }
                requireWorkspaceCreateRefusal(root, os)
                runWorkspace(root, os, null, receipt)
                master.openExisting()
                assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.service.mode.value)
                assertContentEquals(receipt, master.service.originalLocalClient().receipt.copyWireBytes())
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    @Test fun orderedIndexSurvivesSpillAndReleasesItsReservation() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(120_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-index-spill-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                val receipt = master.service.originalLocalClient().receipt.copyWireBytes()
                master.close()
                withOriginalRead(os) { _, read ->
                    val records = RuntimeHistoryColdRecords.open(read)
                    val index = RuntimeHistoryColdIndexStore(records)
                    val partition = SelfOwnedNativeHistoryDataPartition.MUTATION
                    val key = byteArrayOf(0x41)
                    val payload = ByteArray(4 * 1024 * 1024) { 0x21 }
                    try {
                        index.append(partition, key, 2, 1, payload)
                        index.append(partition, key, 1, 0, byteArrayOf(1))
                        assertTrue(records.memory.retainedBytes >= payload.size)
                        assertFailsWith<RuntimeHistoryFormatRejectedV2> { index.append(partition, key, 1, 0, byteArrayOf(2)) }
                        val beforeSpill = assertNotNull(index.floor(partition, key, 2))
                        index.withPayload(beforeSpill) { assertContentEquals(byteArrayOf(1), it) }

                        payload.fill(0x42)
                        index.append(partition, key, 3, 0, payload)
                        index.append(partition, key, 3, 1, byteArrayOf(3))
                        index.seal()
                        assertEquals(0L, records.memory.retainedBytes)
                        val cursor = index.openCursor(partition, key)
                        try {
                            val order = mutableListOf<Pair<Long, Int>>()
                            while (true) {
                                val row = cursor.next() ?: break
                                order += row.sequence to row.ordinal
                            }
                            assertEquals(listOf(1L to 0, 2L to 1, 3L to 0, 3L to 1), order)
                        } finally { cursor.close() }
                        for ((sequence, expected) in listOf(2L to 0x21.toByte(), 3L to 0x42.toByte())) {
                            val row = assertNotNull(index.exact(partition, key, sequence, if (sequence == 2L) 1 else 0))
                            try {
                                index.withPayload(row) { bytes ->
                                    assertEquals(payload.size, bytes.size)
                                    assertTrue(bytes.all { it == expected })
                                }
                            } finally { row.clear() }
                        }
                        val floor = assertNotNull(index.floor(partition, key, 3))
                        try { assertEquals(2L to 1, floor.sequence to floor.ordinal) }
                        finally { floor.clear() }
                    } finally {
                        payload.fill(0)
                        index.close()
                        records.close()
                    }
                    assertEquals(0L, records.memory.retainedBytes)
                }
                assertTrue(scratchDirectories(root).isEmpty())
                master.openExisting()
                assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.service.mode.value)
                assertContentEquals(receipt, master.service.originalLocalClient().receipt.copyWireBytes())
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    @Test fun supportingStableOrderWithOneRunAndWithSpill() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(120_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-order-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                master.close()
                withOriginalRead(os) { _, read ->
                    val records = RuntimeHistoryColdRecords.open(read)
                    try {
                        for ((size, maxRun) in listOf(9 to 128, 131 to 128, 520 to 64, 520 to RuntimeHistoryColdOrder.DEFAULT_RUN_ENTRIES)) {
                            val keys = (0 until size).map { ((size - it) % 7).toLong() }
                            val expected = keys.indices.sortedWith(compareBy({ keys[it] }, { it }))
                            var input = 0
                            val sortId = size.toLong() * 10_000L + maxRun.toLong()
                            val cursor = RuntimeHistoryColdOrder.open(records, sortId, maxRunEntries = maxRun) {
                                if (input == size) null else {
                                    val at = input++
                                    RuntimeHistoryColdOrder.Entry(listOf(StockSqlScalar.Number(keys[at])),
                                        byteArrayOf((at ushr 8).toByte(), (at and 0xFF).toByte()))
                                }
                            }
                            try {
                                for (at in expected) {
                                    val entry = assertNotNull(cursor.next())
                                    assertEquals(listOf(StockSqlScalar.Number(keys[at])), entry.order)
                                    assertContentEquals(byteArrayOf((at ushr 8).toByte(), (at and 0xFF).toByte()), entry.payload)
                                }
                                assertEquals(null, cursor.next())
                            } finally { cursor.close() }
                            assertEquals(0L, records.memory.retainedBytes)
                        }
                    } finally { records.close() }
                }
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    @Test fun nativeOrderedPayloadBatchRequiresEveryExactOrdinal() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(120_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-ordered-payload-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                master.close()
                withOriginalRead(os) { _, read ->
                    val workspace = read.openDataWorkspace()
                    try {
                        val key = byteArrayOf(12)
                        workspace.appendBatch(listOf(2, 0, 1).map { ordinal ->
                            SelfOwnedNativeHistoryDataEntry(PARTITION, key, 3, ordinal, byteArrayOf((ordinal + 11).toByte()))
                        })
                        val payloads = assertNotNull(workspace.readOrderedSmallPayloads(PARTITION, key, 3, 1, 2, 1))
                        try { assertEquals(listOf(12.toByte(), 13.toByte()), payloads.map { it.single() }) }
                        finally { payloads.forEach { it.fill(0) } }
                        assertEquals(null, workspace.readOrderedSmallPayloads(PARTITION, key, 3, 1, 3, 1))
                    } finally { workspace.close() }
                }
                assertTrue(scratchDirectories(root).isEmpty())
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    @Test fun nativeKeyFloorBatchPreservesExactOrderAndStrictCut() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(120_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-key-floors-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                master.close()
                withOriginalRead(os) { _, read ->
                    val workspace = read.openDataWorkspace()
                    try {
                        val a = byteArrayOf(1)
                        val b = byteArrayOf(2)
                        val missing = byteArrayOf(3)
                        workspace.append(PARTITION, a, 1, 0, byteArrayOf(11)).clear()
                        workspace.append(PARTITION, a, 2, 0, byteArrayOf(20)).clear()
                        workspace.append(PARTITION, a, 2, 1, byteArrayOf(21)).clear()
                        workspace.append(PARTITION, a, 3, 0, byteArrayOf(30)).clear()
                        workspace.append(PARTITION, b, 1, 0, byteArrayOf(12)).clear()
                        val actual = workspace.readKeyFloorPayloads(PARTITION, listOf(b, missing, a, b), 3, 1)
                        try {
                            assertEquals(listOf(1L, null, 2L, 1L), actual.map { it?.sequence })
                            assertEquals(listOf(0, null, 1, 0), actual.map { it?.ordinal })
                            assertEquals(listOf<Byte?>(12, null, 21, 12), actual.map { it?.bytes?.single() })
                        } finally { actual.forEach { it?.clear() } }
                        val exact = checkNotNull(workspace.readExactPayload(PARTITION, a, 2, 0, 1))
                        try {
                            assertEquals(2L, exact.sequence)
                            assertEquals(0, exact.ordinal)
                            assertContentEquals(byteArrayOf(20), exact.bytes)
                        } finally { exact.clear() }
                        assertEquals(null, workspace.readExactPayload(PARTITION, b, 2, 0, 1))
                        assertEquals(null, workspace.readExactPayload(PARTITION, a, 3, 1, 1))
                        val strict = workspace.readKeyFloorPayloads(PARTITION, listOf(a, b), 1, 1)
                        try { assertEquals(listOf(null, null), strict) }
                        finally { strict.forEach { it?.clear() } }

                        val pageKey = byteArrayOf(4)
                        val sizes = IntArray(12) { if (it % 2 == 0) 400 * 1024 else 8 }
                        for ((index, size) in sizes.withIndex()) {
                            val payload = ByteArray(size) { index.toByte() }
                            workspace.append(PARTITION, pageKey, index + 1L, 0, payload).clear()
                            payload.fill(0)
                        }
                        val cuts = LongArray(sizes.size) { it + 2L }
                        val pages = workspace.readFloorPayloads(PARTITION, pageKey, cuts, sizes)
                        try {
                            assertEquals(sizes.size, pages.size)
                            for ((index, value) in pages.withIndex()) {
                                val page = assertNotNull(value)
                                assertEquals(index + 1L, page.sequence)
                                assertEquals(0, page.ordinal)
                                assertEquals(sizes[index], page.bytes.size)
                                assertTrue(page.bytes.all { it == index.toByte() })
                            }
                        } finally { pages.forEach { it?.clear() } }
                        val oversized = assertFailsWith<NativeHistoryUnavailable> {
                            workspace.readFloorPayloads(PARTITION, pageKey, cuts, 400 * 1024)
                        }
                        assertEquals(SelfOwnedInstallationFailureV1.INVALID_INPUT, oversized.reason)
                    } finally { workspace.close() }
                }
                assertTrue(scratchDirectories(root).isEmpty())
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    @Test fun nativeAppendBatchRollsBackBeforePublishingAnyConflictingRows() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(120_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-batch-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                master.close()
                withOriginalRead(os) { _, read ->
                    val workspace = read.openDataWorkspace()
                    try {
                        val key = byteArrayOf(1)
                        fun row(sequence: Long, payload: Byte) =
                            SelfOwnedNativeHistoryDataEntry(PARTITION, key, sequence, 0, byteArrayOf(payload))
                        workspace.append(PARTITION, key, 2, 0, byteArrayOf(22)).clear()
                        val failure = assertFailsWith<NativeHistoryUnavailable> {
                            workspace.appendBatch(listOf(row(1, 11), row(2, 99), row(3, 33)))
                        }
                        assertEquals(SelfOwnedInstallationFailureV1.CONFLICT, failure.reason)
                        assertEquals(null, workspace.exact(PARTITION, key, 1, 0))
                        assertEquals(null, workspace.exact(PARTITION, key, 3, 0))
                        workspace.appendBatch(listOf(row(3, 33), row(1, 11)))
                        assertTrue(workspace.matchesBatch(listOf(row(3, 33), row(2, 22), row(1, 11))))
                        assertEquals(false, workspace.matchesBatch(listOf(row(1, 11), row(2, 99))))
                        assertEquals(false, workspace.matchesBatch(listOf(row(1, 11), row(4, 44))))
                        val cursor = workspace.openCursor(PARTITION, key)
                        try {
                            val rows = cursor.nextPage()
                            try {
                                assertEquals(listOf(1L, 2L, 3L), rows.map { it.sequence })
                                for ((record, expected) in rows.zip(listOf(11.toByte(), 22.toByte(), 33.toByte()))) {
                                    val payload = workspace.readPayloadChunk(record, 0)
                                    try { assertContentEquals(byteArrayOf(expected), payload) }
                                    finally { payload.fill(0) }
                                }
                            } finally { rows.forEach { it.clear() } }
                            assertTrue(cursor.nextPage().isEmpty())
                        } finally { cursor.close() }
                        val exactBatch = workspace.readExactPayloads(
                            PARTITION,
                            key,
                            longArrayOf(3L, 99L, 1L),
                            intArrayOf(0, 0, 0),
                            64,
                        )
                        try {
                            assertEquals(3, exactBatch.size)
                            assertContentEquals(byteArrayOf(33), assertNotNull(exactBatch[0]).bytes)
                            assertEquals(null, exactBatch[1])
                            assertContentEquals(byteArrayOf(11), assertNotNull(exactBatch[2]).bytes)
                        } finally { exactBatch.forEach { it?.clear() } }
                        val varKey = byteArrayOf(7)
                        workspace.appendBatch(listOf(
                            SelfOwnedNativeHistoryDataEntry(PARTITION, varKey, 10, 0, byteArrayOf(1)),
                            SelfOwnedNativeHistoryDataEntry(PARTITION, varKey, 10, 1, byteArrayOf(2, 3)),
                            SelfOwnedNativeHistoryDataEntry(PARTITION, varKey, 10, 2, byteArrayOf(4, 5, 6)),
                            SelfOwnedNativeHistoryDataEntry(PARTITION, varKey, 11, 0, byteArrayOf(7, 8, 9, 10)),
                        ))
                        val varRun = assertNotNull(workspace.readOrderedSmallPayloads(
                            PARTITION, varKey, 10L, 0, intArrayOf(1, 2, 3),
                        ))
                        try {
                            assertEquals(3, varRun.size)
                            assertContentEquals(byteArrayOf(1), varRun[0])
                            assertContentEquals(byteArrayOf(2, 3), varRun[1])
                            assertContentEquals(byteArrayOf(4, 5, 6), varRun[2])
                        } finally { varRun.forEach { it.fill(0) } }
                        assertEquals(null, workspace.readOrderedSmallPayloads(PARTITION, varKey, 10L, 1, intArrayOf(2, 3, 4)))
                        assertEquals(SelfOwnedInstallationFailureV1.INVALID_INPUT, assertFailsWith<NativeHistoryUnavailable> {
                            workspace.readOrderedRangePayloads(
                                PARTITION, varKey, 10L, 1, maximumRecords = 4, maximumRecordBytes = 64, maximumTotalBytes = 5,
                            )
                        }.reason)
                        val rangeBounded = workspace.readOrderedRangePayloads(
                            PARTITION, varKey, 10L, 1, maximumRecords = 4, maximumRecordBytes = 5, maximumTotalBytes = 5,
                        )
                        try {
                            assertEquals(2, rangeBounded.size)
                            assertEquals(10L, rangeBounded[0].sequence)
                            assertEquals(1, rangeBounded[0].ordinal)
                            assertContentEquals(byteArrayOf(2, 3), rangeBounded[0].bytes)
                            assertEquals(10L, rangeBounded[1].sequence)
                            assertEquals(2, rangeBounded[1].ordinal)
                            assertContentEquals(byteArrayOf(4, 5, 6), rangeBounded[1].bytes)
                        } finally { rangeBounded.forEach { it.clear() } }
                        val rangeFull = workspace.readOrderedRangePayloads(
                            PARTITION, varKey, 10L, 1, maximumRecords = 4, maximumRecordBytes = 64, maximumTotalBytes = 64,
                        )
                        try {
                            assertEquals(3, rangeFull.size)
                            assertEquals(11L, rangeFull[2].sequence)
                            assertEquals(0, rangeFull[2].ordinal)
                            assertContentEquals(byteArrayOf(7, 8, 9, 10), rangeFull[2].bytes)
                        } finally { rangeFull.forEach { it.clear() } }
                    } finally { workspace.close() }
                }
                withOriginalRead(os) { _, read ->
                    val records = RuntimeHistoryColdRecords.open(read)
                    val index = RuntimeHistoryColdIndexStore(records)
                    val previousKey = byteArrayOf(2)
                    val queuedKey = byteArrayOf(3)
                    val spillPayload = ByteArray(4 * 1024 * 1024)
                    try {
                        // The second large row crosses the bounded in-memory index.
                        index.append(PARTITION, previousKey, 1, 0, spillPayload)
                        index.append(PARTITION, previousKey, 2, 0, spillPayload)
                        index.append(PARTITION, queuedKey, 3, 0, byteArrayOf(31))
                        val previous = assertNotNull(index.exact(PARTITION, previousKey, 2, 0))
                        try { assertEquals(2L, previous.sequence) } finally { previous.clear() }
                        val exact = assertNotNull(index.exact(PARTITION, queuedKey, 3, 0))
                        try { index.withPayload(exact) { assertContentEquals(byteArrayOf(31), it) } }
                        finally { exact.clear() }
                        index.append(PARTITION, queuedKey, 4, 0, byteArrayOf(41))
                        val floor = assertNotNull(index.floor(PARTITION, queuedKey, 5))
                        try {
                            assertEquals(4L, floor.sequence)
                            index.withPayload(floor) { assertContentEquals(byteArrayOf(41), it) }
                        } finally { floor.clear() }
                        index.seal()
                        val cursor = index.openCursor(PARTITION, queuedKey)
                        try {
                            for (sequence in listOf(3L, 4L)) {
                                val row = assertNotNull(cursor.next())
                                try { assertEquals(sequence, row.sequence) } finally { row.clear() }
                            }
                            assertEquals(null, cursor.next())
                        } finally { cursor.close() }
                    } finally {
                        spillPayload.fill(0)
                        index.close()
                        records.close()
                    }
                }
                withOriginalRead(os) { _, read ->
                    val memory = RuntimeHistoryColdMemory()
                    val profile = RuntimeHistoryColdProfile()
                    val records = RuntimeHistoryColdRecords.open(read, memory, profile)
                    val peer = RuntimeHistoryColdIndexStore(records)
                    val spilled = RuntimeHistoryColdIndexStore(records)
                    val peerHold = 45L * 1024 * 1024
                    var pressureCalls = 0
                    var heldBytes = 0L
                    spilled.onSpillBufferPressure = { requiredFree ->
                        pressureCalls++
                        if (heldBytes > 0L) {
                            memory.release(heldBytes)
                            heldBytes = 0L
                        }
                        if (RuntimeHistoryColdMemory.MAX_BYTES - memory.retainedBytes < requiredFree) {
                            peer.spillNow()
                        }
                    }
                    val spillKey = byteArrayOf(7)
                    val batchKey = byteArrayOf(8)
                    val trigger = ByteArray(4 * 1024 * 1024) { 0x2A }
                    try {
                        spilled.append(PARTITION, spillKey, 1, 0, trigger)
                        spilled.append(PARTITION, spillKey, 2, 0, trigger)
                        assertTrue(spilled.isSpilled)
                        // Simulate peer capture stores pushing retainedBytes past MAX_BYTES - SPILL_BUFFER_HEADROOM_BYTES.
                        memory.reserve(peerHold)
                        heldBytes = peerHold
                        profile.reset()
                        for (seq in 3L..102L) {
                            spilled.append(PARTITION, batchKey, seq, 0, byteArrayOf(seq.toByte()))
                        }
                        spilled.flushSpilledBuffers()
                        assertTrue(pressureCalls >= 1, "Expected cross-store spill buffer pressure reclaim to run")
                        // Without cross-store reclaim, every single row would flush individually (100 writes).
                        val writeCount = profile.callCount(RuntimeHistoryColdIo.WORKSPACE_WRITE)
                        assertTrue(writeCount <= 4L, "Expected batched spilled writes, got $writeCount")
                        // Now verify requireMatch stays batched under the same cross-store pressure.
                        memory.reserve(peerHold)
                        heldBytes = peerHold
                        profile.reset()
                        for (seq in 3L..102L) {
                            spilled.requireMatch(PARTITION, batchKey, seq, 0, byteArrayOf(seq.toByte()))
                        }
                        spilled.verifyComparisons()
                        val readCount = profile.callCount(RuntimeHistoryColdIo.WORKSPACE_READ)
                        assertTrue(readCount <= 4L, "Expected batched spilled comparisons, got $readCount")
                        spilled.seal()
                    } finally {
                        trigger.fill(0)
                        if (heldBytes > 0L) memory.release(heldBytes)
                        spilled.close()
                        peer.close()
                        records.close()
                    }
                }
                withOriginalRead(os) { _, read ->
                    val memory = RuntimeHistoryColdMemory()
                    val records = RuntimeHistoryColdRecords.open(read, memory)
                    val transientPeer = RuntimeHistoryColdIndexStore(records, maxIndexBytes = 8L * 1024 * 1024, memoryHeadroomBytes = 8L * 1024 * 1024)
                    val hot = RuntimeHistoryColdIndexStore(records, maxIndexBytes = 4L * 1024 * 1024, memoryHeadroomBytes = 16L * 1024 * 1024)
                    val fillerHold = 42L * 1024 * 1024
                    var heldBytes = 0L
                    var beforeSpillCalls = 0
                    hot.onBeforeSpill = { requiredFree, requester ->
                        assertTrue(requester === hot)
                        beforeSpillCalls++
                        if (RuntimeHistoryColdMemory.MAX_BYTES - memory.retainedBytes < requiredFree && !transientPeer.isSpilled) {
                            transientPeer.spillNow()
                        }
                    }
                    val peerPayload = ByteArray(2 * 1024 * 1024) { 0x19 }
                    val hotKey = byteArrayOf(12)
                    try {
                        transientPeer.append(PARTITION, byteArrayOf(10), 1, 0, peerPayload)
                        transientPeer.append(PARTITION, byteArrayOf(11), 2, 0, peerPayload)
                        transientPeer.append(PARTITION, byteArrayOf(13), 3, 0, peerPayload)
                        assertFalse(transientPeer.isSpilled)
                        memory.reserve(fillerHold)
                        heldBytes = fillerHold
                        // Remaining free memory (< 16 MiB headroom) would previously force `hot` to spill
                        // permanently; onBeforeSpill must spill `transientPeer` first and keep `hot` in memory.
                        hot.append(PARTITION, hotKey, 10, 0, byteArrayOf(99))
                        assertEquals(1, beforeSpillCalls)
                        assertTrue(transientPeer.isSpilled, "Expected transient peer store to spill before hot store")
                        assertFalse(hot.isSpilled, "Expected hot store to stay in memory after transient spill")
                        hot.seal()
                        val exact = assertNotNull(hot.exact(PARTITION, hotKey, 10, 0))
                        try { hot.withPayload(exact) { assertContentEquals(byteArrayOf(99), it) } }
                        finally { exact.clear() }
                        // Active in-memory cursor defers sealed spill until closed; once closed, spillSealed
                        // releases in-memory bytes while preserving exact encrypted workspace lookups.
                        val cursor = hot.openCursor(PARTITION, hotKey)
                        try {
                            hot.spillSealed()
                            assertFalse(hot.isSpilled, "Sealed store must not spill while an in-memory cursor is active")
                            assertNotNull(cursor.next())
                        } finally { cursor.close() }
                        hot.spillSealed()
                        assertTrue(hot.isSpilled, "Sealed store must spill once active in-memory cursors close")
                        assertEquals(0L, hot.retainedBytes)
                        val spilledExact = assertNotNull(hot.exact(PARTITION, hotKey, 10, 0))
                        try { hot.withPayload(spilledExact) { assertContentEquals(byteArrayOf(99), it) } }
                        finally { spilledExact.clear() }
                    } finally {
                        peerPayload.fill(0)
                        if (heldBytes > 0L) memory.release(heldBytes)
                        hot.close()
                        transientPeer.close()
                        records.close()
                    }
                }
                assertTrue(scratchDirectories(root).isEmpty())
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    private suspend fun runWorkspace(root: Path, os: LanLinuxOriginalOs, cut: StreamCut?, receipt: ByteArray) {
        assertTrue(scratchDirectories(root).isEmpty())
        withOriginalRead(os) { custody, read ->
            val workspace = read.openDataWorkspace()
            try {
                val directory = scratchDirectories(root).single()
                assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(directory))
                val empty = workspace.openCursor(PARTITION)
                try { assertTrue(empty.nextPage().isEmpty()) } finally { empty.close() }
                coroutineScope {
                    val reached = CompletableDeferred<StreamCut>()
                    val stream = async {
                        writeAndReplay(workspace) { stage, chunks ->
                            if (stage == cut && chunks == 32) {
                                reached.complete(stage)
                                awaitCancellation()
                            }
                        }
                    }
                    if (cut == null) stream.await()
                    else {
                        assertEquals(cut, reached.await())
                        stream.cancelAndJoin()
                        assertTrue(stream.isCancelled)
                    }
                }
            } finally { workspace.close() }
            assertTrue(scratchDirectories(root).isEmpty())
            custody.runRoomWork(block = {
                val selected = RuntimeHistoryScanner.scanOriginal(read)
                assertTrue(selected.holds.isEmpty())
                assertContentEquals(receipt, selected.receipt.copyWireBytes())
                val after = custody.reobserveAfterActualClose(read.closeOriginalRead())
                assertEquals(read.original.recordDigest, after.recordDigest)
                custody.completeOriginalReadDelivery(after)
            }, discard = { custody.denyDataUse() })
        }
        assertTrue(scratchDirectories(root).isEmpty())
    }

    private suspend fun requireWorkspaceCreateRefusal(root: Path, os: LanLinuxOriginalOs) {
        val attempts = AtomicInteger()
        val unavailable = object : DesktopOriginalOs by os {
            override val files = object : DesktopFiles by os.files {
                override fun createDirectory(path: String) {
                    if (Path.of(path).fileName.toString().startsWith(SCRATCH_PREFIX)) {
                        attempts.incrementAndGet()
                        throw AccessDeniedException(path)
                    }
                    os.files.createDirectory(path)
                }
            }
        }
        withOriginalRead(unavailable) { _, read ->
            assertFailsWith<NativeHistoryUnavailable> { read.openDataWorkspace() }
        }
        assertEquals(1, attempts.get())
        assertTrue(scratchDirectories(root).isEmpty())
    }

    private suspend fun withOriginalRead(os: DesktopOriginalOs,
        block: suspend (SelfOwnedNativeHistoryCustody, SelfOwnedNativeHistoryReadSession) -> Unit) {
        val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE)).context
        val custody = try {
            assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context)).custody
        } catch (failure: Throwable) {
            withContext(NonCancellable) { context.close() }
            throw failure
        }
        try {
            custody.recoverOriginalRollbackPager()
            block(custody, custody.openOriginalReadOnly())
        } finally { withContext(NonCancellable) { custody.close() } }
    }

    private suspend fun writeAndReplay(workspace: SelfOwnedNativeHistoryWorkspace,
        afterChunk: suspend (StreamCut, Int) -> Unit) {
        val key = byteArrayOf(1)
        try {
            for (index in 0..FULL_CHUNKS) {
                val bytes = ByteArray(if (index == FULL_CHUNKS) FINAL_BYTES else CHUNK_BYTES) {
                    ((index * CHUNK_BYTES + it) % 251).toByte()
                }
                try { workspace.append(PARTITION, key, index.toLong(), 0, bytes).clear() }
                finally { bytes.fill(0) }
                afterChunk(StreamCut.APPEND, index + 1)
            }
            val cursor = workspace.openCursor(PARTITION)
            var chunks = 0
            var offset = 0
            try {
                while (true) {
                    val page = cursor.nextPage()
                    if (page.isEmpty()) break
                    try {
                        for (record in page) {
                            assertEquals(chunks.toLong(), record.sequence)
                            assertEquals(1, record.chunkCount)
                            val bytes = workspace.readPayloadChunk(record, 0)
                            try {
                                assertEquals(if (chunks == FULL_CHUNKS) FINAL_BYTES else CHUNK_BYTES, bytes.size)
                                for (value in bytes) {
                                    assertEquals((offset % 251).toByte(), value)
                                    offset++
                                }
                            } finally { bytes.fill(0) }
                            afterChunk(StreamCut.REPLAY, ++chunks)
                        }
                    } finally { page.forEach { it.clear() } }
                }
            } finally { withContext(NonCancellable) { cursor.close() } }
            assertEquals(FULL_CHUNKS + 1, chunks)
            assertEquals(1_048_589, offset)
        } finally { key.fill(0) }
    }

    @Test fun sealedIndexDefersSpillWhileInMemoryVisitorsActive() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(120_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-index-pin-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                master.close()
                withOriginalRead(os) { _, read ->
                    val records = RuntimeHistoryColdRecords.open(read)
                    val index = RuntimeHistoryColdIndexStore(records)
                    val partition = SelfOwnedNativeHistoryDataPartition.MUTATION
                    val key = byteArrayOf(0x55)
                    try {
                        index.append(partition, key, 1L, 0, byteArrayOf(11, 22))
                        index.append(partition, key, 2L, 0, byteArrayOf(33, 44))
                        index.seal()
                        assertFalse(index.isSpilled)

                        // Each in-memory visitor pins activeInMemoryCursors so spillSealed() is safely deferred.
                        index.visitExactPayloads(partition, key, longArrayOf(1L, 2L), intArrayOf(0, 0), 16) { idx, payload ->
                            index.spillSealed()
                            assertFalse(index.isSpilled, "visitExactPayloads must pin against spillSealed")
                            assertContentEquals(if (idx == 0) byteArrayOf(11, 22) else byteArrayOf(33, 44), payload)
                        }
                        index.visitFixedKeyFloors(partition, listOf(key), 3L, 2) { _, seq, _, payload ->
                            index.spillSealed()
                            assertFalse(index.isSpilled, "visitFixedKeyFloors must pin against spillSealed")
                            assertEquals(2L, seq)
                            assertContentEquals(byteArrayOf(33, 44), payload)
                        }
                        index.visitOrderedSmallPayloads(partition, key, 1L, 0, 1, 2) { _, payload ->
                            index.spillSealed()
                            assertFalse(index.isSpilled, "visitOrderedSmallPayloads(fixed) must pin against spillSealed")
                            assertContentEquals(byteArrayOf(11, 22), payload)
                        }
                        index.visitOrderedSmallPayloads(partition, key, 2L, 0, intArrayOf(2)) { _, payload ->
                            index.spillSealed()
                            assertFalse(index.isSpilled, "visitOrderedSmallPayloads(var) must pin against spillSealed")
                            assertContentEquals(byteArrayOf(33, 44), payload)
                        }
                        index.visitMemoryPrefix(partition, key, 1L, 3L, 4) { row ->
                            index.spillSealed()
                            assertFalse(index.isSpilled, "visitMemoryPrefix must pin against spillSealed")
                            index.withPayload(row) { payload ->
                                index.spillSealed()
                                assertFalse(index.isSpilled, "withPayload must pin against spillSealed")
                                assertEquals(2, payload.size)
                            }
                        }

                        // Once all in-memory visitors exit, spillSealed() succeeds and preserves exact records.
                        index.spillSealed()
                        assertTrue(index.isSpilled)
                        assertEquals(0L, records.memory.retainedBytes)
                        val spilledRow = assertNotNull(index.exact(partition, key, 2L, 0))
                        try {
                            index.withPayload(spilledRow) { assertContentEquals(byteArrayOf(33, 44), it) }
                        } finally { spilledRow.clear() }
                    } finally {
                        index.close()
                        records.close()
                    }
                }
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    @Test fun joinedAggregateWriterReusesCommittedLegacyWriterAcrossMemoryAndWorkspaceAndFailsClosed() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-legacy-writer-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                master.close()
                withOriginalRead(os) { _, read ->
                    val dao = RuntimeHistoryDao(read, null)
                    while (dao.schemaPage() != null) Unit
                    val memory = RuntimeHistoryColdMemory()
                    val (transcript, _) = RuntimeHistoryColdTranscript.captureIndexed(read, memory, null, null) { _, _ -> }
                    try {
                        val coordinates = read.original.record.allocation.coordinates
                        val scope = coordinates.scope
                        val assignmentId = coordinates.assignmentId
                        val legacyOpId = OperationId.random()
                        val rejectedOpId = OperationId.random()
                        val zeroDigest = PayloadDigest("0".repeat(64))
                        val legacyDigest = PayloadDigest("1".repeat(64))
                        val legacyProducer = StreamedProducerIdentityV2(
                            operationId = legacyOpId,
                            command = CommandKey("sales.order.write", 1),
                            originalActorId = coordinates.firstActorId,
                            semanticDigest = legacyDigest,
                        )
                        val wrongProducer = legacyProducer.copy(semanticDigest = PayloadDigest("2".repeat(64)))
                        val legacyIdentity = RetainedCommandIdentityV2(
                            scope = scope,
                            producer = legacyProducer,
                            assignmentId = assignmentId,
                            authorityEpoch = Revision(1),
                            sequence = JournalSequence(2L),
                            recordedAt = UtcInstant(Instant.fromEpochMilliseconds(1_700_000_000_000L)),
                            authenticationId = DomainId.random(),
                            policyRevision = Revision(1),
                            resultHash = zeroDigest,
                            previousJournalHash = zeroDigest,
                        )
                        transcript.appendJoinedOperation(2L, legacyOpId, legacyIdentity)
                        transcript.retainJoinedStreamedWriter(2L, legacyIdentity)
                        transcript.appendJoinedOperation(3L, rejectedOpId, null)

                        val header = RuntimeHistoryEventHeaderV2(
                            scope = scope.storageKey(),
                            storageId = DomainId.random(),
                            bindingDigest = zeroDigest,
                            originalAllocationDigest = zeroDigest,
                            definitionDigest = zeroDigest,
                            installationAttemptId = DomainId.random(),
                            installationAttemptSequence = 1L,
                            installationGenesisDigest = zeroDigest,
                            sequence = 5L,
                            parentKind = RuntimeHistoryParentKindV2.RECORDED_EVENT.tag,
                            parentSequence = 4L,
                            parentDigest = zeroDigest,
                            transactionId = DomainId.random(),
                            assignmentId = assignmentId,
                            purpose = RuntimeWritePurposeV2.COMMAND_APPLY,
                            commandEpoch = 1L,
                            commandSequence = 5L,
                            commandDigest = zeroDigest,
                            roleCommitment = zeroDigest,
                            recoveryCommitment = zeroDigest,
                            changeCount = 1,
                            chunkCount = 1,
                            imageBytes = 0L,
                            intentBytes = 1,
                            intentDigest = zeroDigest,
                            dependencyBytes = 0,
                            dependencyDigest = zeroDigest,
                            factBytes = 0,
                            factDigest = zeroDigest,
                        )

                        suspend fun verifyContract() {
                            assertEquals(legacyProducer, transcript.joinedAggregateWriter(2L, header))
                            assertTrue(transcript.matchesJoinedStreamedWriter(2L, header, legacyProducer))
                            assertFalse(transcript.matchesJoinedStreamedWriter(2L, header, wrongProducer))
                            assertNull(transcript.joinedAggregateWriter(3L, header))
                            assertFalse(transcript.matchesJoinedStreamedWriter(3L, header, legacyProducer))
                            assertNull(transcript.joinedAggregateWriter(2L, header.copy(commandEpoch = 2L)))
                            assertNull(transcript.joinedAggregateWriter(2L, header.copy(assignmentId = DomainId.random())))
                            assertNull(transcript.joinedAggregateWriter(2L, header.copy(commandSequence = 2L)))
                        }

                        // 1. Hot in-memory joinedStreamedWriters map path
                        verifyContract()

                        // 2. Flushed authenticated COMMAND/joined/v2 workspace path after optional lookup eviction
                        transcript.flushJoinedOperations()
                        memory.reclaimOptionalLookups?.invoke(Long.MAX_VALUE)
                        verifyContract()
                    } finally {
                        transcript.close()
                    }
                }
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    private fun scratchDirectories(root: Path): List<Path> = Files.list(root.resolve("native-data")).use { children ->
        children.filter { it.fileName.toString().startsWith(SCRATCH_PREFIX) }.toList()
    }

    private enum class StreamCut { APPEND, REPLAY }

    private companion object {
        const val FULL_CHUNKS = 128
        const val CHUNK_BYTES = 8_192
        const val FINAL_BYTES = 13
        const val SCRATCH_PREFIX = "ukkera-native-history-data-v1-"
        val PARTITION = SelfOwnedNativeHistoryDataPartition.DERIVED
    }
}
