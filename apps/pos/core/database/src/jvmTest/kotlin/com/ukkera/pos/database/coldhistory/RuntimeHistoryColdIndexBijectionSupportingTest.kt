package com.ukkera.pos.database.coldhistory

import com.ukkera.pos.database.LanFixtureExchange
import com.ukkera.pos.database.LanGenuineProcessEndpoint
import com.ukkera.pos.database.LanLinuxOriginalOs
import com.ukkera.pos.database.RuntimeHistoryColdIndex
import com.ukkera.pos.database.RuntimeHistoryColdRecords
import com.ukkera.pos.database.RuntimeHistoryColdTranscript
import com.ukkera.pos.database.RuntimeHistoryDao
import com.ukkera.pos.database.RuntimeHistoryFormatFailureV2
import com.ukkera.pos.database.RuntimeHistoryFormatRejectedV2
import com.ukkera.pos.database.RuntimeHistoryReadItem
import com.ukkera.pos.database.RuntimeHistoryReadMetadata
import com.ukkera.pos.database.RuntimeHistoryRowCodecV2
import com.ukkera.pos.database.RuntimeHistoryRowViewV2
import com.ukkera.pos.database.RuntimeHistorySchemaCensusV2
import com.ukkera.pos.database.RuntimeHistoryTableV2
import com.ukkera.pos.database.historyColumnsV2
import com.ukkera.pos.sales.store.LocalCashEvidenceV1
import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.security.DesktopOriginalOs
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.NativeHistoryReadPassV2
import com.ukkera.pos.security.NativeHistoryRowKindV2
import com.ukkera.pos.security.SelfOwnedNativeHistoryClaimResult
import com.ukkera.pos.security.SelfOwnedNativeHistoryCustody
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * End-to-end fail-closed bijection corruption tests for [RuntimeHistoryColdIndex].
 *
 * Captures a real native traversal from an installed Master with populated ROW_VERSION,
 * ROW_TIP, AGGREGATE, and CLAIM rows, then verifies that single-row cross-pass tampering
 * across CENSUS, EVENT_MUTATIONS, LINEAGE, LINEAGE_TIP, LINEAGE_CURRENT, and PHYSICAL
 * LINEAGE_IMAGE on mutable bijection tables fails closed with MALFORMED and zero leaked
 * memory or scratch directories.
 */
class RuntimeHistoryColdIndexBijectionSupportingTest {
    private sealed interface CapturedEntry {
        val metadata: RuntimeHistoryReadMetadata

        class Row(
            override val metadata: RuntimeHistoryReadMetadata,
            val rowBytes: ByteArray,
            val encodedBytes: Long,
            val digestBytes: ByteArray = rowBytes,
        ) : CapturedEntry

        class Plaintext(
            override val metadata: RuntimeHistoryReadMetadata,
            val bytes: ByteArray,
        ) : CapturedEntry

        class Boundary(override val metadata: RuntimeHistoryReadMetadata) : CapturedEntry
    }

    @Test
    fun runtimeHistoryColdIndexFailsClosedOnCrossPassBijectionAndPhysicalImageCorruption(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-cold-bijection-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            val os = LanLinuxOriginalOs(root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, os)
            try {
                master.installAndOpen()
                master.observeAndAcknowledgeSavedSetup(LanFixtureExchange(root.resolve("setup-observations")))
                val owner = master.coordinates.firstActorId
                val drawer = DomainId.random()
                val session = DomainId.random()
                val evidence = LocalCashEvidenceV1(
                    DomainId.random(),
                    UtcInstant.parseCanonical("2026-11-18T00:00:00Z"),
                )
                master.withOwner { endpoint, credentials ->
                    master.cash(endpoint, credentials, LocalCashRequestV1.ConfigureCustodian(owner))
                    master.cash(
                        endpoint,
                        credentials,
                        LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic bijection drawer", Currency.EGP),
                    )
                    master.cash(
                        endpoint,
                        credentials,
                        LocalCashRequestV1.Open(
                            session,
                            drawer,
                            Revision(0),
                            Revision(0),
                            BusinessDate(LocalDate(2026, 11, 18)),
                            DomainId.random(),
                            Money(Currency.EGP, 100_000),
                            evidence,
                        ),
                    )
                }
                master.close()

                val baseline = captureThroughLineage(os)
                assertTrue(
                    baseline.any { it is CapturedEntry.Row && it.metadata.pass == NativeHistoryReadPassV2.CENSUS && it.metadata.table == RuntimeHistoryTableV2.ROW_VERSION },
                    "Expected ROW_VERSION rows in captured baseline",
                )
                assertTrue(
                    baseline.any { it is CapturedEntry.Row && it.metadata.pass == NativeHistoryReadPassV2.CENSUS && it.metadata.table == RuntimeHistoryTableV2.ROW_TIP },
                    "Expected ROW_TIP rows in captured baseline",
                )
                assertTrue(
                    baseline.any { it is CapturedEntry.Row && it.metadata.pass == NativeHistoryReadPassV2.CENSUS && it.metadata.table == RuntimeHistoryTableV2.AGGREGATE },
                    "Expected AGGREGATE rows in captured baseline",
                )
                assertTrue(
                    baseline.any { it is CapturedEntry.Row && it.metadata.pass == NativeHistoryReadPassV2.CENSUS && it.metadata.table == RuntimeHistoryTableV2.CLAIM },
                    "Expected CLAIM rows in captured baseline",
                )

                // Clean baseline completes through LINEAGE PASS_END with zero leaked bytes/scratch.
                replayIntoColdIndex(root, os, baseline)

                // 1. Tampered CENSUS row for every bijection table (ROW_VERSION, ROW_TIP, AGGREGATE, CLAIM).
                for (table in listOf(
                    RuntimeHistoryTableV2.ROW_VERSION,
                    RuntimeHistoryTableV2.ROW_TIP,
                    RuntimeHistoryTableV2.AGGREGATE,
                    RuntimeHistoryTableV2.CLAIM,
                )) {
                    val tampered = replaceFirstRow(
                        baseline,
                        pass = NativeHistoryReadPassV2.CENSUS,
                        table = table,
                    ) { row ->
                        val mutated = tamperRowId(row.rowBytes)
                        CapturedEntry.Row(row.metadata, mutated, mutated.size.toLong(), mutated)
                    }
                    assertMalformed(root, os, tampered, "tampered CENSUS $table")
                }

                // 2. Missing CENSUS row for mutable bijection tables (AGGREGATE, CLAIM).
                for (table in listOf(RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM)) {
                    val missing = dropFirstRow(baseline, NativeHistoryReadPassV2.CENSUS, table)
                    assertMalformed(root, os, missing, "missing CENSUS $table")
                }

                // 3. Tampered EVENT_MUTATIONS row digest (detected by rowVersionCensus vs rowVersionFromEvents).
                val tamperedEventMutationRow = replaceFirstRow(
                    baseline,
                    pass = NativeHistoryReadPassV2.EVENT_MUTATIONS,
                    table = RuntimeHistoryTableV2.ROW_VERSION,
                ) { row ->
                    val mutated = tamperRowId(row.rowBytes)
                    CapturedEntry.Row(row.metadata, mutated, mutated.size.toLong(), mutated)
                }
                assertMalformed(root, os, tamperedEventMutationRow, "tampered EVENT_MUTATIONS row")

                // 4. Tampered EVENT_MUTATIONS mutation wire while keeping rowDigest equal to CENSUS
                //    (isolated check for eventMutationsExpected vs eventMutationsLineage at LINEAGE PASS_END).
                val tamperedEventMutationWire = replaceFirstRow(
                    baseline,
                    pass = NativeHistoryReadPassV2.EVENT_MUTATIONS,
                    table = RuntimeHistoryTableV2.ROW_VERSION,
                    predicate = { hasIntegerAfterRowId(it.rowBytes) },
                ) { row ->
                    val mutated = tamperRowVersionAfterRowId(row.rowBytes)
                    CapturedEntry.Row(row.metadata, mutated, row.encodedBytes, digestBytes = row.rowBytes)
                }
                assertMalformed(root, os, tamperedEventMutationWire, "tampered EVENT_MUTATIONS mutation bijection")

                // 5. Tampered LINEAGE ROW_VERSION rowId (detected by rowVersionCensus vs rowVersionFromLineage).
                val tamperedLineageRow = replaceFirstRow(
                    baseline,
                    pass = NativeHistoryReadPassV2.LINEAGE,
                    table = RuntimeHistoryTableV2.ROW_VERSION,
                ) { row ->
                    val mutated = tamperRowId(row.rowBytes)
                    CapturedEntry.Row(row.metadata, mutated, mutated.size.toLong(), mutated)
                }
                assertMalformed(root, os, tamperedLineageRow, "tampered LINEAGE ROW_VERSION")

                // 6. Tampered LINEAGE_TIP ROW_TIP rowId (detected by rowTipCensus vs rowTipFromLineage).
                val tamperedLineageTip = replaceFirstRow(
                    baseline,
                    pass = NativeHistoryReadPassV2.LINEAGE_TIP,
                    table = RuntimeHistoryTableV2.ROW_TIP,
                ) { row ->
                    val mutated = tamperRowId(row.rowBytes)
                    CapturedEntry.Row(row.metadata, mutated, mutated.size.toLong(), mutated)
                }
                assertMalformed(root, os, tamperedLineageTip, "tampered LINEAGE_TIP ROW_TIP")

                // 7. Tampered LINEAGE_CURRENT rows for AGGREGATE and CLAIM.
                for (table in listOf(RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM)) {
                    val tamperedCurrent = replaceFirstRow(
                        baseline,
                        pass = NativeHistoryReadPassV2.LINEAGE_CURRENT,
                        table = table,
                    ) { row ->
                        val mutated = tamperRowId(row.rowBytes)
                        CapturedEntry.Row(row.metadata, mutated, mutated.size.toLong(), mutated)
                    }
                    assertMalformed(root, os, tamperedCurrent, "tampered LINEAGE_CURRENT $table")
                }

                // 8. PHYSICAL LINEAGE_IMAGE on mutable bijection tables (AGGREGATE, CLAIM) must fail closed.
                for (table in listOf(RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM)) {
                    val physicalImage = replaceFirstRow(
                        baseline,
                        pass = NativeHistoryReadPassV2.LINEAGE_IMAGE,
                        table = table,
                    ) { row ->
                        val forgedMetadata = RuntimeHistoryReadMetadata(
                            pass = row.metadata.pass,
                            kind = NativeHistoryRowKindV2.PHYSICAL,
                            table = row.metadata.table,
                            rowId = row.metadata.rowId,
                            cells = row.metadata.cells,
                            protectedBinding = row.metadata.protectedBinding,
                        )
                        CapturedEntry.Row(forgedMetadata, row.rowBytes, row.encodedBytes, row.digestBytes)
                    }
                    assertMalformed(root, os, physicalImage, "PHYSICAL LINEAGE_IMAGE $table")
                }
            } finally {
                withContext(NonCancellable) { master.close() }
            }
        }
    }

    private suspend fun assertMalformed(
        root: Path,
        os: DesktopOriginalOs,
        entries: List<CapturedEntry>,
        label: String,
    ) {
        val failure = assertFailsWith<RuntimeHistoryFormatRejectedV2>(label) {
            replayIntoColdIndex(root, os, entries)
        }
        assertEquals(RuntimeHistoryFormatFailureV2.MALFORMED, failure.failure, label)
    }

    private suspend fun replayIntoColdIndex(
        root: Path,
        os: DesktopOriginalOs,
        entries: List<CapturedEntry>,
    ) {
        assertTrue(scratchDirectories(root).isEmpty())
        withOriginalRead(os) { _, read ->
            val records = RuntimeHistoryColdRecords.open(read)
            val transcript = RuntimeHistoryColdTranscript(records)
            val index = RuntimeHistoryColdIndex(transcript, receiptClassifier = null)
            try {
                var position = 0L
                for (entry in entries) {
                    position++
                    when (entry) {
                        is CapturedEntry.Row -> {
                            val view = RuntimeHistoryRowViewV2.fromEncoded(
                                entry.rowBytes,
                                hashCanonicalImage = entry.metadata.kind == NativeHistoryRowKindV2.IMAGE,
                            )
                            val item = RuntimeHistoryReadItem.Row(entry.metadata, view, entry.encodedBytes)
                            try {
                                index.observeCapturedItem(item, position, entry.digestBytes)
                            } finally {
                                item.clear()
                            }
                        }
                        is CapturedEntry.Plaintext -> {
                            val item = RuntimeHistoryReadItem.Plaintext(entry.metadata, entry.bytes.copyOf())
                            try {
                                index.observeCapturedItem(item, position, null)
                            } finally {
                                item.clear()
                            }
                        }
                        is CapturedEntry.Boundary -> {
                            val item = RuntimeHistoryReadItem.Boundary(entry.metadata)
                            index.observeCapturedItem(item, position, null)
                        }
                    }
                }
            } finally {
                index.clearPartialCapture()
                transcript.close()
            }
            assertEquals(0L, records.memory.retainedBytes)
        }
        assertTrue(scratchDirectories(root).isEmpty())
    }

    private suspend fun captureThroughLineage(os: DesktopOriginalOs): List<CapturedEntry> {
        val entries = mutableListOf<CapturedEntry>()
        withOriginalRead(os) { custody, read ->
            custody.runRoomWork(block = {
                val dao = RuntimeHistoryDao(read)
                val schema = RuntimeHistorySchemaCensusV2()
                while (true) {
                    val page = dao.schemaPage() ?: break
                    page.items.forEach(schema::consume)
                }
                schema.finish(read.original)
                var lineageCompleted = false
                while (true) {
                    val item = dao.next() ?: break
                    try {
                        if (!lineageCompleted) {
                            when (item) {
                                is RuntimeHistoryReadItem.Row -> {
                                    val encoded = RuntimeHistoryRowCodecV2.encode(item.row.physical)
                                    entries += CapturedEntry.Row(item.metadata, encoded, item.encodedBytes)
                                }
                                is RuntimeHistoryReadItem.Plaintext -> {
                                    entries += CapturedEntry.Plaintext(item.metadata, item.bytes.copyOf())
                                }
                                is RuntimeHistoryReadItem.Boundary -> {
                                    entries += CapturedEntry.Boundary(item.metadata)
                                    if (item.metadata.pass == NativeHistoryReadPassV2.LINEAGE &&
                                        item.metadata.kind == NativeHistoryRowKindV2.PASS_END
                                    ) {
                                        lineageCompleted = true
                                    }
                                }
                            }
                        }
                    } finally {
                        item.clear()
                    }
                }
                assertTrue(lineageCompleted, "Expected LINEAGE PASS_END in native traversal")
                val after = custody.reobserveAfterActualClose(read.closeOriginalRead())
                assertEquals(read.original.recordDigest, after.recordDigest)
                custody.completeOriginalReadDelivery(after)
            }, discard = { custody.denyDataUse() })
        }
        return entries
    }

    private fun replaceFirstRow(
        entries: List<CapturedEntry>,
        pass: NativeHistoryReadPassV2,
        table: RuntimeHistoryTableV2,
        predicate: (CapturedEntry.Row) -> Boolean = { true },
        transform: (CapturedEntry.Row) -> CapturedEntry.Row,
    ): List<CapturedEntry> {
        val index = entries.indexOfFirst {
            it is CapturedEntry.Row && it.metadata.pass == pass && it.metadata.table == table && predicate(it)
        }
        assertTrue(index >= 0, "Missing entry for pass=$pass table=$table")
        val copy = entries.toMutableList()
        copy[index] = transform(copy[index] as CapturedEntry.Row)
        return copy
    }

    private fun dropFirstRow(
        entries: List<CapturedEntry>,
        pass: NativeHistoryReadPassV2,
        table: RuntimeHistoryTableV2,
    ): List<CapturedEntry> {
        val index = entries.indexOfFirst {
            it is CapturedEntry.Row && it.metadata.pass == pass && it.metadata.table == table
        }
        assertTrue(index >= 0, "Missing entry to drop for pass=$pass table=$table")
        val copy = entries.toMutableList()
        copy.removeAt(index)
        return copy
    }

    private fun tamperRowId(rowBytes: ByteArray): ByteArray {
        val decoded = RuntimeHistoryRowCodecV2.decode(rowBytes)
        return try {
            val mutated = NativeHistoryPhysicalRowV2(decoded.table, decoded.rowId + 1L, decoded.cells)
            RuntimeHistoryRowCodecV2.encode(mutated)
        } finally {
            decoded.clear()
        }
    }

    private fun hasIntegerAfterRowId(rowBytes: ByteArray): Boolean {
        val decoded = RuntimeHistoryRowCodecV2.decode(rowBytes)
        return try {
            val col = historyColumnsV2(RuntimeHistoryTableV2.ROW_VERSION).indexOfFirst { it.name == "afterRowId" }
            col >= 0 && decoded.cells[col] is NativeHistoryPhysicalCellV2.Integer
        } finally {
            decoded.clear()
        }
    }

    private fun tamperRowVersionAfterRowId(rowBytes: ByteArray): ByteArray {
        val decoded = RuntimeHistoryRowCodecV2.decode(rowBytes)
        return try {
            val col = historyColumnsV2(RuntimeHistoryTableV2.ROW_VERSION).indexOfFirst { it.name == "afterRowId" }
            assertTrue(col >= 0, "Missing afterRowId column on ROW_VERSION")
            val cells = decoded.cells.toMutableList()
            val current = assertIs<NativeHistoryPhysicalCellV2.Integer>(cells[col])
            cells[col] = NativeHistoryPhysicalCellV2.Integer(current.value + 1L)
            RuntimeHistoryRowCodecV2.encode(NativeHistoryPhysicalRowV2(decoded.table, decoded.rowId, cells))
        } finally {
            decoded.clear()
        }
    }

    private suspend fun withOriginalRead(
        os: DesktopOriginalOs,
        block: suspend (SelfOwnedNativeHistoryCustody, SelfOwnedNativeHistoryReadSession) -> Unit,
    ) {
        val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE),
        ).context
        val custody = try {
            assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context),
            ).custody
        } catch (failure: Throwable) {
            withContext(NonCancellable) { context.close() }
            throw failure
        }
        try {
            custody.recoverOriginalRollbackPager()
            block(custody, custody.openOriginalReadOnly())
        } finally {
            withContext(NonCancellable) { custody.close() }
        }
    }

    private fun scratchDirectories(root: Path): List<Path> = Files.list(root.resolve("native-data")).use { children ->
        children.filter { it.fileName.toString().startsWith("ukkera-native-history-data-v1-") }.toList()
    }
}
