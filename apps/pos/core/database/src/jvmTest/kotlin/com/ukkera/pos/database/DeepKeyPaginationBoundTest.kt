package com.ukkera.pos.database

import androidx.room3.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * Verifies #422: resumed aggregateKeys and claimKeys pages seek directly past the cursor
 * using the existing Room 10 primary keys without rescanning earlier prefix entries.
 * Measures BOTH actual Room-executed SQL EXPLAIN QUERY PLAN / SQLite VM work counters
 * (`SQLITE_STMTSTATUS_VM_STEP`, `SQLITE_STMTSTATUS_FULLSCAN_STEP`) and wall-clock time.
 */
class DeepKeyPaginationBoundTest {
    private data class CapturedQuery(
        val sql: String,
        val bindings: Map<Int, Any?>,
    )

    private class RecordingDriver(private val delegate: SQLiteDriver = BundledSQLiteDriver()) : SQLiteDriver {
        val captured = CopyOnWriteArrayList<CapturedQuery>()
        override val hasConnectionPool: Boolean get() = delegate.hasConnectionPool
        override fun open(fileName: String): SQLiteConnection {
            val conn = delegate.open(fileName)
            return object : SQLiteConnection by conn {
                override fun prepare(sql: String): SQLiteStatement {
                    val stmt = conn.prepare(sql)
                    val bindings = linkedMapOf<Int, Any?>()
                    return object : SQLiteStatement by stmt {
                        override fun bindText(index: Int, value: String) { bindings[index] = value; stmt.bindText(index, value) }
                        override fun bindLong(index: Int, value: Long) { bindings[index] = value; stmt.bindLong(index, value) }
                        override fun bindInt(index: Int, value: Int) { bindings[index] = value.toLong(); stmt.bindInt(index, value) }
                        override fun bindNull(index: Int) { bindings[index] = null; stmt.bindNull(index) }
                        override fun reset() { recorded = false; stmt.reset() }
                        override fun clearBindings() { bindings.clear(); recorded = false; stmt.clearBindings() }
                        override fun step(): Boolean {
                            val first = !recorded
                            if (first) {
                                recorded = true
                                captured += CapturedQuery(sql, bindings.toMap())
                            }
                            return stmt.step()
                        }
                        private var recorded = false
                    }
                }
            }
        }
    }

    private val scope = BranchScope(
        DomainId("42200000-0000-4000-8000-000000000001"),
        DomainId("42200000-0000-4000-8000-000000000002"),
        DomainId("42200000-0000-4000-8000-000000000003"),
    )
    private val scopeKey = scope.storageKey()
    private val kind = "audit.pagination"
    private val namespace = "audit.claim"
    private val prefix = "p:"
    private val upper = "p;"
    private val ownerId = "42200000-0000-4000-8000-999999999999"

    private fun aggregateId(index: Int): String =
        "42200000-0000-4000-8000-" + index.toString().padStart(12, '0')

    private fun claimKey(index: Int): String =
        prefix + index.toString().padStart(8, '0')

    private fun withDatabase(block: suspend (Path, MasterRoomDatabase, RecordingDriver) -> Unit) = runBlocking {
        val dir = Files.createTempDirectory("deep-key-pagination-")
        val path = dir.resolve("master.sqlite")
        val recorder = RecordingDriver()
        val db = buildDurableRoom(
            Room.databaseBuilder<MasterRoomDatabase>(path.toString(), MasterRoomConstructor::initialize),
            driver = recorder,
        )
        try {
            // Trigger Room schema creation before direct bulk seeding on the same SQLite file.
            assertTrue(db.facts().aggregateKeys(scopeKey, kind, null, 1).isEmpty())
            recorder.captured.clear()
            block(path, db, recorder)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun paginationPreservesOrderingBoundariesAndMalformedDetection(): Unit = withDatabase { path, db, _ ->
        val dao = db.facts()
        val hash = "a".repeat(64)
        // Seed boundary rows outside and inside prefix, plus valid & malformed rows.
        BundledSQLiteDriver().open(path.toString()).use { conn ->
            conn.exec("BEGIN IMMEDIATE")
            for (i in 0 until 12) {
                conn.exec(
                    "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) " +
                        "VALUES('$scopeKey', '$kind', '${aggregateId(i)}', 1, 's/v1', X'01', '$hash')"
                )
            }
            // Malformed id length (not 36 bytes) right after index 11 to test lookahead/selection.
            conn.exec(
                "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) " +
                    "VALUES('$scopeKey', '$kind', '42200000-0000-4000-8000-bad', 1, 's/v1', X'01', '$hash')"
            )
            // Claim rows: before prefix ("o:..."), inside prefix ("p:..."), malformed owner, and at/after upper ("p;...").
            conn.exec(
                "INSERT INTO unique_claim(scope, namespace, `key`, ownerId) VALUES('$scopeKey', '$namespace', 'o:00000000', '$ownerId')"
            )
            for (i in 0 until 10) {
                conn.exec(
                    "INSERT INTO unique_claim(scope, namespace, `key`, ownerId) VALUES('$scopeKey', '$namespace', '${claimKey(i)}', '$ownerId')"
                )
            }
            conn.exec(
                "INSERT INTO unique_claim(scope, namespace, `key`, ownerId) VALUES('$scopeKey', '$namespace', 'p:99999999', 'short-owner')"
            )
            conn.exec(
                "INSERT INTO unique_claim(scope, namespace, `key`, ownerId) VALUES('$scopeKey', '$namespace', '${upper}00000000', '$ownerId')"
            )
            conn.exec("COMMIT")
        }

        // First, middle, and last aggregate pages (limit 5 + 1 lookahead).
        val aggFirst = dao.aggregateKeys(scopeKey, kind, null, 6)
        assertEquals((0..5).map(::aggregateId), aggFirst.map { it.boundedId })

        val aggMiddle = dao.aggregateKeys(scopeKey, kind, aggregateId(4), 6)
        assertEquals((5..10).map(::aggregateId), aggMiddle.map { it.boundedId })

        val aggLast = dao.aggregateKeys(scopeKey, kind, aggregateId(10), 6)
        assertEquals(2, aggLast.size)
        assertEquals(aggregateId(11), aggLast[0].boundedId)
        assertNull(aggLast[1].boundedId, "Malformed lookahead/selected aggregate id must surface as null")

        // First, middle, and last claim pages respecting prefix/upper bounds and malformed owner detection.
        val claimFirst = dao.claimKeys(scopeKey, namespace, prefix, upper, null, 5)
        assertEquals((0..4).map(::claimKey), claimFirst.map { it.boundedKey })
        assertTrue(claimFirst.all { it.boundedOwnerId == ownerId })

        val claimMiddle = dao.claimKeys(scopeKey, namespace, prefix, upper, claimKey(3), 5)
        assertEquals((4..8).map(::claimKey), claimMiddle.map { it.boundedKey })

        val claimLast = dao.claimKeys(scopeKey, namespace, prefix, upper, claimKey(8), 5)
        assertEquals(2, claimLast.size)
        assertEquals(claimKey(9), claimLast[0].boundedKey)
        assertEquals(ownerId, claimLast[0].boundedOwnerId)
        assertEquals("p:99999999", claimLast[1].boundedKey)
        assertNull(claimLast[1].boundedOwnerId, "Malformed lookahead/selected claim owner must surface as null")

        // Cursor before prefix still respects prefix lower bound.
        val claimBeforePrefix = dao.claimKeys(scopeKey, namespace, prefix, upper, "o:00000000", 3)
        assertEquals((0..2).map(::claimKey), claimBeforePrefix.map { it.boundedKey })
    }

    @Test
    fun deepResumedPagesAt100kRowsUseDirectPkSeekWithBoundedWork(): Unit = withDatabase { path, db, recorder ->
        val count = 100_000
        val hash = "b".repeat(64)
        // Populate 100,000 rows in one transaction via BundledSQLiteDriver so setup takes ~1s.
        BundledSQLiteDriver().open(path.toString()).use { conn ->
            conn.exec("PRAGMA synchronous = OFF")
            conn.exec("BEGIN IMMEDIATE")
            conn.prepare(
                "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?, ?, ?, 1, 's/v1', X'01', ?)"
            ).use { stmt ->
                for (i in 0 until count) {
                    stmt.reset()
                    stmt.bindText(1, scopeKey)
                    stmt.bindText(2, kind)
                    stmt.bindText(3, aggregateId(i))
                    stmt.bindText(4, hash)
                    stmt.step()
                }
            }
            conn.prepare(
                "INSERT INTO unique_claim(scope, namespace, `key`, ownerId) VALUES(?, ?, ?, ?)"
            ).use { stmt ->
                for (i in 0 until count) {
                    stmt.reset()
                    stmt.bindText(1, scopeKey)
                    stmt.bindText(2, namespace)
                    stmt.bindText(3, claimKey(i))
                    stmt.bindText(4, ownerId)
                    stmt.step()
                }
            }
            conn.exec("COMMIT")
            conn.exec("PRAGMA synchronous = FULL")
        }

        val dao = db.facts()
        // Execute actual Room DAO queries and capture the EXACT SQL + bindings Room executed.
        recorder.captured.clear()
        val aggEarly = dao.aggregateKeys(scopeKey, kind, aggregateId(0), 51)
        val aggEarlyCaptured = recorder.captured.singleOrNull { it.sql.contains("aggregate_state") }
            ?: error("aggEarly not captured; captured=${recorder.captured.map { it.sql }}")
        recorder.captured.clear()
        val aggDeep = dao.aggregateKeys(scopeKey, kind, aggregateId(99_000), 51)
        val aggDeepCaptured = recorder.captured.singleOrNull { it.sql.contains("aggregate_state") }
            ?: error("aggDeep not captured; captured=${recorder.captured.map { it.sql }}")
        assertEquals((1..51).map(::aggregateId), aggEarly.map { it.boundedId })
        assertEquals((99_001..99_051).map(::aggregateId), aggDeep.map { it.boundedId })

        recorder.captured.clear()
        val claimEarly = dao.claimKeys(scopeKey, namespace, prefix, upper, claimKey(0), 51)
        val claimEarlyCaptured = recorder.captured.singleOrNull { it.sql.contains("unique_claim") }
            ?: error("claimEarly not captured; captured=${recorder.captured.map { it.sql }}")
        recorder.captured.clear()
        val claimDeep = dao.claimKeys(scopeKey, namespace, prefix, upper, claimKey(99_000), 51)
        val claimDeepCaptured = recorder.captured.singleOrNull { it.sql.contains("unique_claim") }
            ?: error("claimDeep not captured; captured=${recorder.captured.map { it.sql }}")
        assertEquals((1..51).map(::claimKey), claimEarly.map { it.boundedKey })
        assertEquals((99_001..99_051).map(::claimKey), claimDeep.map { it.boundedKey })

        // Verify EXPLAIN QUERY PLAN on the ACTUAL Room-executed SQL (not hand-written SQL).
        BundledSQLiteDriver().open(path.toString()).use { conn ->
            val aggPlan = conn.explainPlanWithBindings(aggDeepCaptured)
            assertTrue(aggPlan.contains("id>?"), "Expected direct PK seek on Room aggregateKeys SQL, got: $aggPlan")
            assertFalse(aggPlan.contains("SCAN "), "Room aggregateKeys SQL must not full-scan: $aggPlan")

            val claimPlan = conn.explainPlanWithBindings(claimDeepCaptured)
            assertTrue(claimPlan.contains("key>?") && claimPlan.contains("key<?"),
                "Expected direct PK seek on Room claimKeys SQL, got: $claimPlan")
            assertFalse(claimPlan.contains("SCAN "), "Room claimKeys SQL must not full-scan: $claimPlan")
        }

        // Measure actual bundled SQLite VM work counters (SQLITE_STMTSTATUS_VM_STEP & SQLITE_STMTSTATUS_FULLSCAN_STEP)
        // using the exact native library packaged inside BundledSQLiteDriver (never host libsqlite3).
        val bundledVersion = BundledSQLiteDriver().open(path.toString()).use { conn ->
            conn.prepare("SELECT sqlite_version()").use { stmt ->
                assertTrue(stmt.step())
                stmt.getText(0)
            }
        }
        val bundledNativeLib = extractBundledSqliteNativeLibrary(path.parent)
        val aggEarlyStats = measureBundledSqliteStmtStatus(bundledNativeLib, bundledVersion, path, aggEarlyCaptured)
        val aggDeepStats = measureBundledSqliteStmtStatus(bundledNativeLib, bundledVersion, path, aggDeepCaptured)
        assertEquals(51, aggEarlyStats.rows)
        assertEquals(51, aggDeepStats.rows)
        assertEquals(0, aggEarlyStats.fullscanSteps, "Early aggregateKeys full-scanned: $aggEarlyStats")
        assertEquals(0, aggDeepStats.fullscanSteps, "Deep aggregateKeys full-scanned: $aggDeepStats")
        assertTrue(
            aggDeepStats.vmSteps in 1..5_000 && aggDeepStats.vmSteps <= aggEarlyStats.vmSteps * 2,
            "Deep aggregateKeys VM steps must stay O(log N + K): early=$aggEarlyStats deep=$aggDeepStats",
        )

        val claimEarlyStats = measureBundledSqliteStmtStatus(bundledNativeLib, bundledVersion, path, claimEarlyCaptured)
        val claimDeepStats = measureBundledSqliteStmtStatus(bundledNativeLib, bundledVersion, path, claimDeepCaptured)
        assertEquals(51, claimEarlyStats.rows)
        assertEquals(51, claimDeepStats.rows)
        assertEquals(0, claimEarlyStats.fullscanSteps, "Early claimKeys full-scanned: $claimEarlyStats")
        assertEquals(0, claimDeepStats.fullscanSteps, "Deep claimKeys full-scanned: $claimDeepStats")
        assertTrue(
            claimDeepStats.vmSteps in 1..5_000 && claimDeepStats.vmSteps <= claimEarlyStats.vmSteps * 2,
            "Deep claimKeys VM steps must stay O(log N + K): early=$claimEarlyStats deep=$claimDeepStats",
        )

        // Retain wall-clock timing verification across 100 repeated DAO calls.
        val iterations = 100
        val aggEarlyStart = TimeSource.Monotonic.markNow()
        repeat(iterations) { dao.aggregateKeys(scopeKey, kind, aggregateId(0), 51) }
        val aggEarlyMs = aggEarlyStart.elapsedNow().inWholeMilliseconds

        val aggDeepStart = TimeSource.Monotonic.markNow()
        repeat(iterations) { dao.aggregateKeys(scopeKey, kind, aggregateId(99_000), 51) }
        val aggDeepMs = aggDeepStart.elapsedNow().inWholeMilliseconds

        val claimEarlyStart = TimeSource.Monotonic.markNow()
        repeat(iterations) { dao.claimKeys(scopeKey, namespace, prefix, upper, claimKey(0), 51) }
        val claimEarlyMs = claimEarlyStart.elapsedNow().inWholeMilliseconds

        val claimDeepStart = TimeSource.Monotonic.markNow()
        repeat(iterations) { dao.claimKeys(scopeKey, namespace, prefix, upper, claimKey(99_000), 51) }
        val claimDeepMs = claimDeepStart.elapsedNow().inWholeMilliseconds

        assertTrue(aggDeepMs < 1_500L && aggDeepMs <= maxOf(aggEarlyMs * 4L, 250L),
            "Deep aggregate pagination was not bounded: early=${aggEarlyMs}ms deep=${aggDeepMs}ms")
        assertTrue(claimDeepMs < 1_500L && claimDeepMs <= maxOf(claimEarlyMs * 4L, 250L),
            "Deep claim pagination was not bounded: early=${claimEarlyMs}ms deep=${claimDeepMs}ms")
    }

    private data class SqliteStmtStatus(val rows: Int, val fullscanSteps: Int, val vmSteps: Int)

    private fun extractBundledSqliteNativeLibrary(workDir: Path): Path {
        val os = System.getProperty("os.name").lowercase()
        val arch = System.getProperty("os.arch").lowercase()
        val archTag = when {
            arch.contains("aarch64") || arch.contains("arm64") -> "arm64"
            arch.contains("64") -> "x64"
            else -> "x86"
        }
        val (resourcePath, fileName) = when {
            os.contains("linux") -> "natives/linux_$archTag/libsqliteJni.so" to "libsqliteJni.so"
            os.contains("mac") || os.contains("darwin") -> "natives/osx_$archTag/libsqliteJni.dylib" to "libsqliteJni.dylib"
            os.contains("win") -> "natives/windows_$archTag/sqliteJni.dll" to "sqliteJni.dll"
            else -> error("Unsupported OS for bundled SQLite library extraction: $os/$arch")
        }
        val outPath = workDir.resolve(fileName)
        val stream = BundledSQLiteDriver::class.java.classLoader.getResourceAsStream(resourcePath)
            ?: error("Bundled SQLite native library resource missing: $resourcePath")
        stream.use { Files.copy(it, outPath) }
        return outPath
    }

    private fun measureBundledSqliteStmtStatus(
        bundledNativeLib: Path,
        expectedVersion: String,
        dbPath: Path,
        query: CapturedQuery,
    ): SqliteStmtStatus {
        val orderedArgs = (1..(query.bindings.keys.maxOrNull() ?: 0)).map { idx ->
            when (val v = query.bindings[idx]) {
                null -> "N:"
                is Long -> "I:$v"
                is Int -> "I:$v"
                else -> "S:$v"
            }
        }
        val script = """
            import ctypes, sys
            lib = ctypes.CDLL(sys.argv[1])
            lib.sqlite3_libversion.argtypes = []
            lib.sqlite3_libversion.restype = ctypes.c_char_p
            actual_ver = lib.sqlite3_libversion().decode()
            assert actual_ver == sys.argv[2], f"Bundled SQLite version mismatch: {actual_ver} != {sys.argv[2]}"
            lib.sqlite3_open_v2.argtypes = [ctypes.c_char_p, ctypes.POINTER(ctypes.c_void_p), ctypes.c_int, ctypes.c_char_p]
            lib.sqlite3_open_v2.restype = ctypes.c_int
            lib.sqlite3_prepare_v2.argtypes = [ctypes.c_void_p, ctypes.c_char_p, ctypes.c_int, ctypes.POINTER(ctypes.c_void_p), ctypes.POINTER(ctypes.c_char_p)]
            lib.sqlite3_prepare_v2.restype = ctypes.c_int
            lib.sqlite3_bind_text.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_char_p, ctypes.c_int, ctypes.c_void_p]
            lib.sqlite3_bind_int64.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int64]
            lib.sqlite3_bind_null.argtypes = [ctypes.c_void_p, ctypes.c_int]
            lib.sqlite3_step.argtypes = [ctypes.c_void_p]
            lib.sqlite3_step.restype = ctypes.c_int
            lib.sqlite3_stmt_status.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int]
            lib.sqlite3_stmt_status.restype = ctypes.c_int
            lib.sqlite3_finalize.argtypes = [ctypes.c_void_p]
            lib.sqlite3_close.argtypes = [ctypes.c_void_p]
            db = ctypes.c_void_p()
            assert lib.sqlite3_open_v2(sys.argv[3].encode(), ctypes.byref(db), 1, None) == 0
            stmt = ctypes.c_void_p()
            sql_b = sys.argv[4].encode()
            assert lib.sqlite3_prepare_v2(db, sql_b, -1, ctypes.byref(stmt), None) == 0
            refs = []
            for idx, item in enumerate(sys.argv[5:], start=1):
                tag, val = item[:2], item[2:]
                if tag == "N:":
                    lib.sqlite3_bind_null(stmt, idx)
                elif tag == "I:":
                    lib.sqlite3_bind_int64(stmt, idx, int(val))
                else:
                    b = val.encode()
                    refs.append(b)
                    lib.sqlite3_bind_text(stmt, idx, b, -1, ctypes.c_void_p(-1))
            rows = 0
            while True:
                rc = lib.sqlite3_step(stmt)
                if rc == 100:
                    rows += 1
                elif rc == 101:
                    break
                else:
                    raise RuntimeError(f"sqlite3_step failed rc={rc}")
            fullscan = lib.sqlite3_stmt_status(stmt, 1, 0)
            vm_steps = lib.sqlite3_stmt_status(stmt, 4, 0)
            lib.sqlite3_finalize(stmt)
            lib.sqlite3_close(db)
            print(f"{rows},{fullscan},{vm_steps}")
        """.trimIndent()
        val cmd = listOf("python3", "-c", script, bundledNativeLib.toString(), expectedVersion, dbPath.toString(), query.sql) + orderedArgs
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText().trim()
        assertEquals(0, proc.waitFor(), "bundled sqlite3_stmt_status helper failed: $output")
        val parts = output.lines().last().split(",")
        assertEquals(3, parts.size, "Unexpected bundled sqlite3_stmt_status output: $output")
        return SqliteStmtStatus(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
    }

    private fun SQLiteConnection.exec(sql: String) {
        prepare(sql).use { it.step() }
    }

    private fun SQLiteConnection.explainPlanWithBindings(query: CapturedQuery): String =
        prepare("EXPLAIN QUERY PLAN ${query.sql}").use { stmt ->
            query.bindings.forEach { (idx, value) ->
                when (value) {
                    null -> stmt.bindNull(idx)
                    is Long -> stmt.bindLong(idx, value)
                    is Int -> stmt.bindInt(idx, value)
                    else -> stmt.bindText(idx, value.toString())
                }
            }
            buildString {
                while (stmt.step()) {
                    append(stmt.getText(3))
                    append('\n')
                }
            }
        }
}
