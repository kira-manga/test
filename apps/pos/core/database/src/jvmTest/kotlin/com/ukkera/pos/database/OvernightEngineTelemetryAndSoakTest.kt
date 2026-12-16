package com.ukkera.pos.database

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cross-platform (Linux / Windows / macOS) Room v10 + SQLite WAL engine telemetry,
 * 20-client concurrent burst latency, 150-cycle write/read/checkpoint memory & FD leak soak,
 * idle vs peak CPU %, and clean WAL-close verification.
 */
class OvernightEngineTelemetryAndSoakTest {

    private fun telemetryDir(): Path {
        val dir = Path.of(System.getProperty("pos.overnight.telemetryDir", "build/reports/overnight-telemetry"))
        Files.createDirectories(dir)
        return dir
    }

    @Test
    fun measureRoomWalBurstConcurrencySoakPragmasAndCleanClose() = runBlocking {
        val outDir = telemetryDir()
        val tempDir = Files.createTempDirectory("ukkera-overnight-engine-")
        val dbPath = tempDir.resolve("master.db")
        try {
            // 1. Cold open & seed
            val coldStart = System.nanoTime()
            val fixture1 = StoreFixture(path = dbPath)
            fixture1.seed()
            val coldOpenAndSeedMs = (System.nanoTime() - coldStart) / 1_000_000.0
            fixture1.close()

            // 2. Warm reopen + verify production SQLite PRAGMAs
            val reopenStart = System.nanoTime()
            val fixture = StoreFixture(path = dbPath)
            val store = fixture.store()
            val principal = testPrincipal()
            val warmReopenMs = (System.nanoTime() - reopenStart) / 1_000_000.0

            val writerJournalMode = fixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA journal_mode") { check(it.step()); it.getText(0).lowercase() }
            }
            val writerSynchronous = fixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA synchronous") { check(it.step()); it.getLong(0) }
            }
            val writerForeignKeys = fixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA foreign_keys") { check(it.step()); it.getLong(0) }
            }
            val writerBusyTimeout = fixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA busy_timeout") { check(it.step()); it.getLong(0) }
            }
            val writerCacheSize = fixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA cache_size") { check(it.step()); it.getLong(0) }
            }
            val readerCacheSize = fixture.database.useReaderConnection { conn ->
                conn.usePrepared("PRAGMA cache_size") { check(it.step()); it.getLong(0) }
            }
            assertEquals("wal", writerJournalMode, "Expected SQLite WAL mode")
            assertEquals(2L, writerSynchronous, "Expected PRAGMA synchronous=FULL (2)")
            assertEquals(1L, writerForeignKeys, "Expected PRAGMA foreign_keys=ON (1)")
            assertEquals(15_000L, writerBusyTimeout, "Expected PRAGMA busy_timeout=15000")

            // 3. 20-client concurrent burst (20 clients x 10 commits = 200 distinct concurrent transactions)
            val burstCpuBefore = processCpuTimeNanos()
            val burstWallBefore = System.nanoTime()
            var peakHeapDuringBurstMb = usedHeapMb()
            val burstLatenciesMs = coroutineScope {
                (0 until 20).map { clientIdx ->
                    async(Dispatchers.IO) {
                        val localLatencies = ArrayList<Double>(10)
                        for (step in 0 until 10) {
                            val opSeed = 10_000 + clientIdx * 100 + step
                            val docId = testId(2_000 + clientIdx)
                            val expectedRev = if (step == 0) null else com.ukkera.pos.types.Revision(step.toLong())
                            val req = fixture.request(
                                number = opSeed,
                                input = CounterInput(id = docId, delta = 1, expectedRevision = expectedRev),
                            )
                            val t0 = System.nanoTime()
                            val res = store.execute(principal, req)
                            localLatencies.add((System.nanoTime() - t0) / 1_000_000.0)
                            assertTrue(
                                res is MutationReply.Recorded && res.committed,
                                "Burst client=$clientIdx step=$step failed: $res",
                            )
                            val h = usedHeapMb()
                            if (h > peakHeapDuringBurstMb) peakHeapDuringBurstMb = h
                        }
                        localLatencies
                    }
                }.awaitAll().flatten()
            }
            val burstWallMs = (System.nanoTime() - burstWallBefore) / 1_000_000.0
            val burstCpuNanos = max(0L, processCpuTimeNanos() - burstCpuBefore)
            val processors = max(1, Runtime.getRuntime().availableProcessors())
            val burstPeakCpuPercent = (burstCpuNanos.toDouble() / max(1.0, burstWallMs * 1_000_000.0)) * 100.0 / processors.toDouble()
            val burstThroughputOpsPerSec = burstLatenciesMs.size.toDouble() / max(0.001, burstWallMs / 1000.0)

            // 4. 150-cycle write / read / periodic WAL checkpoint leak soak
            System.gc()
            Thread.sleep(50)
            val heapBeforeSoakMb = usedHeapMb()
            val threadsBeforeSoak = ManagementFactory.getThreadMXBean().threadCount
            val fdsBeforeSoak = openFileDescriptorCount()
            val soakLatenciesMs = ArrayList<Double>(150)

            val soakDocId = testId(9_999)
            for (cycle in 0 until 150) {
                val expectedRev = if (cycle == 0) null else com.ukkera.pos.types.Revision(cycle.toLong())
                val req = fixture.request(
                    number = 50_000 + cycle,
                    input = CounterInput(id = soakDocId, delta = 1, expectedRevision = expectedRev),
                )
                val t0 = System.nanoTime()
                val res = store.execute(principal, req)
                assertTrue(res is MutationReply.Recorded && res.committed, "Soak cycle=$cycle failed: $res")
                // Read back committed command results via reader connection to exercise pooled readers.
                fixture.database.useReaderConnection { conn ->
                    conn.usePrepared("SELECT COUNT(*) FROM operation_result") { check(it.step()); it.getLong(0) }
                }
                if ((cycle + 1) % 50 == 0) {
                    fixture.database.useWriterConnection { conn ->
                        conn.usePrepared("PRAGMA wal_checkpoint(PASSIVE)") { it.step() }
                    }
                }
                soakLatenciesMs.add((System.nanoTime() - t0) / 1_000_000.0)
            }

            // 5. 3-second idle CPU check while Room database remains open
            val idleCpuBefore = processCpuTimeNanos()
            val idleWallBefore = System.nanoTime()
            Thread.sleep(3_000)
            val idleWallNanos = max(1L, System.nanoTime() - idleWallBefore)
            val idleCpuNanos = max(0L, processCpuTimeNanos() - idleCpuBefore)
            val idleCpuPercent = (idleCpuNanos.toDouble() / idleWallNanos.toDouble()) * 100.0 / processors.toDouble()

            System.gc()
            Thread.sleep(50)
            val heapAfterSoakMb = usedHeapMb()
            val threadsAfterSoak = ManagementFactory.getThreadMXBean().threadCount
            val fdsAfterSoak = openFileDescriptorCount()

            val pageCount = fixture.database.useReaderConnection { conn ->
                conn.usePrepared("PRAGMA page_count") { check(it.step()); it.getLong(0) }
            }
            val pageSize = fixture.database.useReaderConnection { conn ->
                conn.usePrepared("PRAGMA page_size") { check(it.step()); it.getLong(0) }
            }
            val totalOps = fixture.count("operation_result")
            assertEquals(350L, totalOps, "Expected 200 burst + 150 soak = 350 committed operations")

            // 6. Clean WAL truncate & close verification
            fixture.database.useWriterConnection { conn ->
                conn.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() }
            }
            fixture.close()

            val dbBytes = Files.size(dbPath)
            val walPath = Path.of("${dbPath}-wal")
            val closedWalBytes = if (Files.exists(walPath)) Files.size(walPath) else 0L
            assertEquals(0L, closedWalBytes, "Expected closed_wal_bytes == 0 after clean checkpoint+close")
            assertTrue(dbBytes > 0L, "Expected positive database file size")

            val json = buildString {
                append("{\n")
                append("  \"os\": \"${escapeJson(System.getProperty("os.name").orEmpty())}\",\n")
                append("  \"arch\": \"${escapeJson(System.getProperty("os.arch").orEmpty())}\",\n")
                append("  \"coldOpenAndSeedMs\": ${fmt(coldOpenAndSeedMs)},\n")
                append("  \"warmReopenMs\": ${fmt(warmReopenMs)},\n")
                append("  \"pragmas\": {\n")
                append("    \"journal_mode\": \"$writerJournalMode\",\n")
                append("    \"synchronous\": $writerSynchronous,\n")
                append("    \"foreign_keys\": $writerForeignKeys,\n")
                append("    \"busy_timeout\": $writerBusyTimeout,\n")
                append("    \"writer_cache_size\": $writerCacheSize,\n")
                append("    \"reader_cache_size\": $readerCacheSize\n")
                append("  },\n")
                append("  \"burst20Clients200Tx\": {\n")
                append("    \"wallMs\": ${fmt(burstWallMs)},\n")
                append("    \"throughputOpsPerSec\": ${fmt(burstThroughputOpsPerSec)},\n")
                append("    \"p50Ms\": ${fmt(percentile(burstLatenciesMs, 50.0))},\n")
                append("    \"p95Ms\": ${fmt(percentile(burstLatenciesMs, 95.0))},\n")
                append("    \"p99Ms\": ${fmt(percentile(burstLatenciesMs, 99.0))},\n")
                append("    \"maxMs\": ${fmt(burstLatenciesMs.max())},\n")
                append("    \"peakHeapMb\": ${fmt(peakHeapDuringBurstMb)},\n")
                append("    \"peakCpuPercent\": ${fmt(burstPeakCpuPercent)}\n")
                append("  },\n")
                append("  \"soak150Cycles\": {\n")
                append("    \"p50Ms\": ${fmt(percentile(soakLatenciesMs, 50.0))},\n")
                append("    \"p95Ms\": ${fmt(percentile(soakLatenciesMs, 95.0))},\n")
                append("    \"maxMs\": ${fmt(soakLatenciesMs.max())},\n")
                append("    \"heapBeforeMb\": ${fmt(heapBeforeSoakMb)},\n")
                append("    \"heapAfterMb\": ${fmt(heapAfterSoakMb)},\n")
                append("    \"heapDeltaMb\": ${fmt(heapAfterSoakMb - heapBeforeSoakMb)},\n")
                append("    \"threadsBefore\": $threadsBeforeSoak,\n")
                append("    \"threadsAfter\": $threadsAfterSoak,\n")
                append("    \"threadsDelta\": ${threadsAfterSoak - threadsBeforeSoak},\n")
                append("    \"openFdsBefore\": $fdsBeforeSoak,\n")
                append("    \"openFdsAfter\": $fdsAfterSoak\n")
                append("  },\n")
                append("  \"idleCpuPercent3s\": ${fmt(idleCpuPercent)},\n")
                append("  \"storage\": {\n")
                append("    \"committedOperations\": $totalOps,\n")
                append("    \"pageCount\": $pageCount,\n")
                append("    \"pageSize\": $pageSize,\n")
                append("    \"databaseBytes\": $dbBytes,\n")
                append("    \"closedWalBytes\": $closedWalBytes\n")
                append("  }\n")
                append("}\n")
            }
            val reportFile = outDir.resolve("engine-telemetry.json")
            Files.writeString(reportFile, json)
            assertTrue(Files.size(reportFile) > 100L)
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    private companion object {
        fun usedHeapMb(): Double {
            val rt = Runtime.getRuntime()
            return (rt.totalMemory() - rt.freeMemory()).toDouble() / (1024.0 * 1024.0)
        }

        fun processCpuTimeNanos(): Long {
            val bean = ManagementFactory.getOperatingSystemMXBean()
            return if (bean is com.sun.management.OperatingSystemMXBean) bean.processCpuTime else 0L
        }

        fun openFileDescriptorCount(): Long {
            val bean = ManagementFactory.getOperatingSystemMXBean()
            return if (bean is com.sun.management.UnixOperatingSystemMXBean) bean.openFileDescriptorCount else -1L
        }

        fun percentile(values: List<Double>, p: Double): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val idx = (ceil((p / 100.0) * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
            return sorted[idx]
        }

        fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

        fun escapeJson(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
