package com.ukkera.pos.security

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import java.io.File
import java.util.concurrent.atomic.AtomicLong


/** Actual native driver, never created from a supplied path/driver or verifier. Room receives
 * this exact instance from P2. The native statement RETURN, not an exception class, records
 * COMMIT/ROLLBACK. Unknown close/fate retains P2 process exclusion. */
public class AndroidSelfOwnedRoomDriver internal constructor(
    private val owner: AndroidSelfOwnedInstallationLifetime,
    private val work: AndroidOwnedInstallationWork,
    private val namespace: SelfOwnedOriginalDatabaseNamespace,
    private val anchor: AndroidSelfOwnedHistoryAnchor,
    public val databasePath: String,
) : SQLiteDriver, SelfOwnedNativeRoomCoroutineDriver {
    private val coroutines = work.roomCoroutines
    override public val ownedRoomCoroutines: SelfOwnedNativeRoomCoroutineBinding =
        SelfOwnedNativeRoomCoroutineBinding(this, object : SelfOwnedNativeRoomCoroutineController {
            override fun queryContext(): kotlin.coroutines.CoroutineContext = coroutines.queryContext()
            override fun afterActualBuilder() = coroutines.afterActualBuilder()
        })
    public data class SqliteExecutedSelectCounts(
        public val totalSelects: Long,
        public val aggregateSelects: Long,
        public val claimSelects: Long,
    )

    private val totalSelectExecutions = AtomicLong(0L)
    private val aggregateSelectExecutions = AtomicLong(0L)
    private val claimSelectExecutions = AtomicLong(0L)

    /** Passive read-only SQLite driver SELECT execution telemetry; never alters authority or SQL behavior. */
    public fun executedSelectCounts(): SqliteExecutedSelectCounts = SqliteExecutedSelectCounts(
        totalSelects = totalSelectExecutions.get(),
        aggregateSelects = aggregateSelectExecutions.get(),
        claimSelects = claimSelectExecutions.get(),
    )

    private fun recordExecutedSelect(sql: String) {
        val trimmed = sql.trimStart()
        if (!trimmed.startsWith("SELECT", ignoreCase = true) && !trimmed.startsWith("WITH", ignoreCase = true)) return
        totalSelectExecutions.incrementAndGet()
        if (trimmed.contains("aggregate_state", ignoreCase = true)) aggregateSelectExecutions.incrementAndGet()
        if (trimmed.contains("unique_claim", ignoreCase = true)) claimSelectExecutions.incrementAndGet()
    }

    override public val hasConnectionPool: Boolean get() = false
    private var connection: OwnedConnection? = null
    private var ready = false
    private var closed = false
    private var frame: SelfOwnedNativeRoomFrame? = null
    private var frameInvocation: Any? = null
    private var historyReadLoan: HistoryReadLoan? = null
    private var ordinaryCommitWitness: NativeOrdinaryCommitWitnessV2? = null
    private var ordinaryWitnessSubmissionStarted = false

    override public fun open(fileName: String): SQLiteConnection {
        coroutines.traceStage("driver-open-before-actor")
        val actor = coroutines.sqlActor()
        check(actor.kind == AndroidOwnedRoomCoroutines.Kind.FOREGROUND)
        work.requireActive()
        check(fileName == databasePath && connection == null && !closed)
        val value = OwnedConnection(); connection = value // Retain before the real driver call.
        value.openNative()
        return value
    }

    internal fun finishOriginalRoomOpen(): Unit = coroutines.nativeSql {
        work.requireActive(); check(!ready && frame == null)
        val actual = checkNotNull(connection)
        actual.requireNoLiveSteppedStatements()
        val hash = actual.scalarText("SELECT identity_hash FROM room_master_table WHERE id=42")
        check(actual.scalarLong("PRAGMA main.user_version") == NativeHistoryPhysicalReadProfileV2.ROOM_SCHEMA_VERSION.toLong())
        check(actual.scalarText("PRAGMA main.journal_mode").lowercase() == "wal" &&
            actual.scalarLong("PRAGMA main.synchronous") == 2L && actual.scalarLong("PRAGMA foreign_keys") == 1L)
        val identity = namespace.observeRoomDatabaseIdentity(databasePath, hash)
        anchor.bindOriginalDatabase(identity)
        actual.installCaptureSpool()
        ready = true
    }
    internal fun attach(value: SelfOwnedNativeRoomFrame) {
        check(ready && !closed && frame == null && ordinaryCommitWitness == null &&
            !ordinaryWitnessSubmissionStarted && !value.consumed)
        work.requireActive()
        frameInvocation = coroutines.currentNativeInvocation()
        frame = value
    }
    internal fun releaseAfterOuter(value: SelfOwnedNativeRoomFrame): Unit {
        val body: () -> Unit = {
            check(frame === value && value.nativeDisposition != SelfOwnedNativeSqlDisposition.UNKNOWN && historyReadLoan == null)
            checkNotNull(connection).requireNoLiveSteppedStatements()
            checkNotNull(connection).requireCaptureSpool()
            clearOrdinaryCommitWitness()
            frame = null; frameInvocation = null
        }
        if (value.readOnly || value.isCleanUnmutated) coroutines.nativeSqlForReadOnlySettlement(body)
        else coroutines.nativeSql(body)
    }
    internal fun retainOrdinaryCommitWitness(value: SelfOwnedNativeRoomFrame, witness: NativeOrdinaryCommitWitnessV2) {
        requireAttached(value)
        check(ordinaryCommitWitness == null && value.nativeBegan && !value.finalized && !value.consumed &&
            value.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN &&
            value.preparedChild?.historySequence == witness.sequence)
        ordinaryCommitWitness = witness
    }
    private fun clearOrdinaryCommitWitness() {
        ordinaryCommitWitness?.clear()
        ordinaryCommitWitness = null
        ordinaryWitnessSubmissionStarted = false
    }
    internal fun requireAttached(value: SelfOwnedNativeRoomFrame) { check(frame === value && ready && !closed) }
    internal fun readDeviceAdmissionCiphertexts(value: SelfOwnedNativeRoomFrame): List<SealedLocalRecord> {
        requireAttached(value)
        check(value.nativeBegan && !value.finalized && !value.consumed &&
            value.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN)
        work.requireActive()
        return checkNotNull(connection).readDeviceAdmissionCiphertexts(value)
    }

    /** The existing physical history reader borrows this exact active writer's retained
     * connection. It owns only its read statements; it cannot open/close a second pool or
     * settle the transaction. The loan is registered before any reader work is admitted. */
    internal fun borrowHistoryRead(value: SelfOwnedNativeRoomFrame): HistoryReadLoan {
        requireAttached(value); work.requireActive()
        check(historyReadLoan == null)
        checkNotNull(connection).requireHistoryReadFrame(value)
        checkNotNull(connection).requireHistoryReadStatementsClosed()
        return HistoryReadLoan(value).also { historyReadLoan = it }
    }

    internal inner class HistoryReadLoan internal constructor(internal val native: SelfOwnedNativeRoomFrame) {
        private var closed = false
        internal fun requireCurrent() {
            check(!closed && historyReadLoan === this)
            requireAttached(native); work.requireActive()
            checkNotNull(connection).requireHistoryReadFrame(native)
            anchor.requireSameOriginalCut(native.original)
            val database = checkNotNull(native.original.record.nativeDatabase)
            check(namespace.observeRoomDatabaseIdentity(databasePath, database.boundRoomIdentityHash) == database)
        }
        internal fun connectionForRead(): SQLiteConnection {
            requireCurrent()
            return checkNotNull(connection)
        }
        internal fun requireOriginalDatabase() {
            requireCurrent()
            checkNotNull(connection).requireHistoryReadDatabase()
        }
        internal fun releaseAfterReadStatements() {
            requireCurrent()
            checkNotNull(connection).requireHistoryReadStatementsClosed()
            closed = true; historyReadLoan = null
        }
        internal val actuallyReleased: Boolean get() = closed && historyReadLoan !== this
    }
    /**
     * Native-only consistent copy between frames: `VACUUM INTO` a new private file on the SAME
     * owned connection (no second handle, no live-file copy). The destination must not exist.
     * Returns the copied schema version and Room identity read from the original connection.
     */
    internal fun captureBackupInto(destinationPath: String): Pair<Int, String> = coroutines.nativeSql {
        work.requireActive(); check(ready && !closed && frame == null)
        val destination = File(destinationPath)
        check(destination.isAbsolute && !destination.exists() && destination.parentFile?.isDirectory == true &&
            destination.canonicalPath != File(databasePath).canonicalPath)
        val actual = checkNotNull(connection)
        actual.requireNoLiveSteppedStatements()
        val version = actual.scalarLong("PRAGMA main.user_version").toInt()
        val identity = actual.scalarText("SELECT identity_hash FROM room_master_table WHERE id=42")
        actual.vacuumInto(destination.canonicalPath)
        actual.requireNoLiveSteppedStatements()
        actual.requireCaptureSpool()
        version to identity
    }
    internal fun closeNative() {
        if (closed) return
        coroutines.requireActualClose()
        try { connection?.close(); closed = true }
        catch (failure: Throwable) { coroutines.fault(failure); throw failure }
        finally { clearOrdinaryCommitWitness() }
    }

    private class Transaction(val actor: AndroidOwnedRoomCoroutines.Actor,
        val financial: SelfOwnedNativeRoomFrame?, val housekeeping: Boolean, val immediate: Boolean) {
        // DATA subordinate to this actual outer transaction; never a native child/receipt.
        val daoScope = NativeHistoryRoomDaoScopeV1()
    }

    private inner class OwnedConnection : SQLiteConnection {
        private var raw: SQLiteConnection? = null
        private val statements = linkedSetOf<OwnedStatement>()
        private var closeStarted = false
        private var actuallyClosed = false
        private var transaction: Transaction? = null
        private var witnessStatement: SQLiteStatement? = null
        private var witnessStatementCloseStarted = false

        fun openNative() {
            check(raw == null)
            val driver = BundledSQLiteDriver(); check(!driver.hasConnectionPool)
            coroutines.traceStage("bundled-driver-open-before")
            work.requireActive()
            raw = driver.open(databasePath, SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW)
            // Apply busy_timeout immediately on native open so initial Room migrations/open are protected.
            checkNotNull(raw).prepare("PRAGMA busy_timeout = 15000").use { it.step() }
            coroutines.traceStage("bundled-driver-open-returned")
            val current = anchor.snapshotOriginal().record.nativeDatabase
            current?.let { check(namespace.observeRoomDatabaseIdentity(databasePath, it.boundRoomIdentityHash) == it) }
        }
        override fun inTransaction(): Boolean {
            coroutines.sqlActor(); check(!closeStarted && !actuallyClosed)
            return checkNotNull(raw).inTransaction()
        }
        override fun prepare(sql: String): SQLiteStatement {
            if (!ready) coroutines.traceStage("initial-sql-prepare-before-actor")
            val actor = coroutines.sqlActor()
            check(!closeStarted && !actuallyClosed)
            val actualSql = if (!ready) {
                val trimmed = sql.trim()
                when {
                    trimmed == "PRAGMA temp_store = MEMORY" -> "PRAGMA temp_store = FILE"
                    trimmed.equals("PRAGMA synchronous = NORMAL", ignoreCase = true) ||
                        trimmed.equals("PRAGMA main.synchronous = NORMAL", ignoreCase = true) -> "PRAGMA synchronous = FULL"
                    else -> sql
                }
            } else sql
            val kind = SqlKind(actualSql)
            authorize(actor, kind, submitting = false)
            return OwnedStatement(checkNotNull(raw).prepare(actualSql), kind).also { statements += it }
        }
        override fun close() {
            if (actuallyClosed) return
            coroutines.requireActualClose()
            if (closeStarted) { coroutines.fault(); error("Original Room close uncertain") }
            closeStarted = true
            try {
                statements.toList().forEach { it.closeFromConnection() }
                closeWitnessStatement()
                val actualRaw = checkNotNull(raw)
                if (!actualRaw.inTransaction()) {
                    try {
                        actualRaw.prepare("PRAGMA main.wal_checkpoint(TRUNCATE)").use { stmt ->
                            if (stmt.step()) {
                                val busy = stmt.getLong(0)
                                val log = stmt.getLong(1)
                                val checkpointed = stmt.getLong(2)
                                if (busy != 0L || (log != -1L && log != checkpointed)) {
                                    try {
                                        work.platform.warn(
                                            "WAL checkpoint incomplete on close (non-fatal): busy=$busy log=$log checkpointed=$checkpointed",
                                        )
                                    } catch (_: Throwable) { /* best-effort diagnostic */ }
                                }
                            }
                        }
                    } catch (failure: Throwable) {
                        try {
                            work.platform.warn(
                                "WAL checkpoint skipped on close (non-fatal): type=${failure.javaClass.simpleName}",
                            )
                        } catch (_: Throwable) { /* best-effort diagnostic */ }
                    }
                }
                actualRaw.close(); raw = null; actuallyClosed = true
            } catch (failure: Throwable) { coroutines.fault(failure); throw failure }
        }
        fun requireNoLiveSteppedStatements() {
            check(transaction == null && witnessStatement == null && statements.none { it.stepped && !it.resetAfterStep })
            check(!inTransaction())
        }
        // Native direct schema/capture work uses the same retained statement inventory, AFTER
        // real query/background draining. There is no untracked raw prepare/use cleanup edge.
        fun scalarText(sql: String): String = prepare(sql).use { check(it.step()); it.getText(0) }
        fun scalarLong(sql: String): Long = prepare(sql).use { check(it.step()); it.getLong(0) }
        fun readDeviceAdmissionCiphertexts(value: SelfOwnedNativeRoomFrame): List<SealedLocalRecord> {
            requireHistoryReadFrame(value)
            val c = value.original.record.allocation.coordinates
            return OwnedDeviceAdmissionCiphertextReaderV1.read(this, c.scope, ProtectedStorageKeyReference(c.storageKeyId))
        }
        fun requireHistoryReadFrame(value: SelfOwnedNativeRoomFrame) {
            val actor = coroutines.sqlActor(); val current = checkNotNull(transaction)
            coroutines.requireSameActor(actor, current.actor)
            check(frame === value && current.financial === value && !current.housekeeping && current.immediate &&
                frameInvocation === actor.invocation && inTransaction() && value.nativeBegan &&
                !value.finalized && !value.consumed && value.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN &&
                value.preparedChild == null && value.preparedIntentDigest == null)
        }
        fun requireHistoryReadDatabase() {
            prepare("PRAGMA database_list").use { statement ->
                check(statement.step() && statement.getColumnType(0) == 1 && statement.getLong(0) == 0L &&
                    statement.getColumnType(1) == 3 && statement.getText(1) == "main" &&
                    statement.getColumnType(2) == 3 && statement.getText(2) == databasePath)
                if (statement.step()) check(statement.getColumnType(0) == 1 && statement.getLong(0) == 1L &&
                    statement.getColumnType(1) == 3 && statement.getText(1) == "temp" &&
                    statement.getColumnType(2) == 3 && statement.getText(2).isEmpty() && !statement.step())
            }
            // The active Room connection has the original fixed capture spool and Room
            // tracking tables. It must not be checked as an empty startup TEMP database.
            requireCaptureSpool()
        }
        fun requireHistoryReadStatementsClosed() {
            check(statements.none { it.stepped && !it.resetAfterStep })
            check(inTransaction()) // The reader never settles the owning writer.
        }
        private fun execute(sql: String) { prepare(sql).use { check(!it.step()) } }
        fun vacuumInto(path: String) { prepare("VACUUM main INTO ?").use { it.bindText(1, path); check(!it.step()) } }
        fun installCaptureSpool() {
            for (objectSql in NativeHistoryOwnedSqlV2.captureObjects.values) objectSql.sql?.let(::execute)
            requireCaptureSpool()
        }
        fun requireCaptureSpool() {
            if (hasCanonicalCaptureSpool()) return
            val remaining = captureDefinitions.keys.toMutableSet()
            prepare("SELECT type,name,tbl_name,sql FROM temp.sqlite_schema ORDER BY rowid").use { statement ->
                var count = 0
                while (statement.step()) {
                    check(++count <= NativeHistoryPhysicalReadProfileV2.MAX_SCHEMA_OBJECTS)
                    val type = statement.getText(0); val name = statement.getText(1); val table = statement.getText(2)
                    val sql = if (statement.isNull(3)) null else statement.getText(3)
                    val expected = captureDefinitions[name]
                    if (expected == null) check(NativeHistoryOwnedSqlV2.isTrackingTable(type, name, table, sql))
                    else check(remaining.remove(name) && type == expected.type && table == expected.table &&
                        (sql == expected.sql || NativeHistoryOwnedSqlV2.normalized(sql) == expected.sql))
                }
            }
            check(remaining.isEmpty())
        }

        private fun hasCanonicalCaptureSpool(): Boolean {
            return prepare(CAPTURE_SCHEMA_PROJECTION).use { statement ->
                statement.bindLong(1, canonicalCaptureRowByteLimit)
                // A complete canonical schema has either N or N+1 rows. The extra
                // row makes truncation at the limit incapable of matching either.
                statement.bindLong(2, canonicalCaptureRows.size.toLong() + 2)
                check(statement.step())
                val actual = if (statement.isNull(0)) null else statement.getBlob(0)
                check(!statement.step())
                actual != null && (actual.contentEquals(canonicalCaptureSchema) ||
                    actual.contentEquals(canonicalCaptureSchemaWithTracking))
            }
        }

        private fun authorize(actor: AndroidOwnedRoomCoroutines.Actor, sql: SqlKind, submitting: Boolean) {
            if (actor.kind == AndroidOwnedRoomCoroutines.Kind.NATIVE) {
                check(transaction == null); work.requireActive(); return
            }
            if (actor.kind == AndroidOwnedRoomCoroutines.Kind.NATIVE_READ_ONLY_SETTLEMENT) {
                val selected = checkNotNull(frame)
                check(transaction == null && frameInvocation === actor.invocation &&
                    (selected.readOnly || selected.isCleanUnmutated) &&
                    !sql.begin && !sql.commit && !sql.rollback && !sql.housekeeping && !sql.daoScopeControl &&
                    (sql.sql == CAPTURE_SCHEMA_PROJECTION ||
                        sql.sql == "SELECT type,name,tbl_name,sql FROM temp.sqlite_schema ORDER BY rowid"))
                work.requireWatchedRoom(actor.invocation)
                return
            }
            val active = transaction
            if (active != null) coroutines.requireSameActor(actor, active.actor)
            if (actor.kind == AndroidOwnedRoomCoroutines.Kind.BACKGROUND) {
                check(sql.begin || sql.commit || sql.rollback || sql.housekeeping)
                check(active == null || active.housekeeping)
                // TEMP cleanup belongs to the already-admitted actor, even after data denial.
                // It cannot finalize or overwrite any financial frame attached to the driver.
                return
            }
            if (ready) {
                val selected = checkNotNull(frame)
                check(frameInvocation === actor.invocation)
                if (selected.finalized && selected.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN)
                    check(sql.commit || sql.rollback)
                if (selected.nativeBegan && selected.nativeDisposition != SelfOwnedNativeSqlDisposition.UNKNOWN)
                    error("SQL after financial disposition")
                if (sql.daoScopeControl) {
                    // Room3 wraps a generated DAO write in its one fixed savepoint. Only the
                    // SAME already-begun financial writer may use it; no nested public entry,
                    // background actor, new invocation/deadline or finalized frame is admitted.
                    check(active != null && active.financial === selected && !active.housekeeping &&
                        selected.nativeBegan && selected.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN &&
                        !selected.finalized)
                }
                active?.takeIf { it.financial === selected }?.daoScope?.before(sql.sql)
            } else {
                // Schema bootstrap cannot write application rows before DATABASE_BOUND.
                val target = APPLICATION_WRITE.find(sql.sql.trim())?.groupValues?.get(1)
                check(target == null || NativeHistoryTableV2.entries.none { it.application && it.sqlName.equals(target, true) })
            }
            if (submitting && !sql.rollback) {
                val selected = if (ready) frame else null
                if (selected != null && selected.readOnly) {
                    work.requireWatchedRoom(actor.invocation)
                } else {
                    work.requireActive()
                }
            }
        }

        private fun requireOrdinaryWitnessSubmissionActive() {
            work.requireActive()
            if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        }

        private fun stageOrdinaryCommitWitness(value: SelfOwnedNativeRoomFrame) {
            check(!ordinaryWitnessSubmissionStarted)
            val witness = ordinaryCommitWitness ?: run {
                check(!value.requiresOrdinaryCommitWitness)
                return
            }
            ordinaryWitnessSubmissionStarted = true
            ordinaryCommitWitness = null
            try {
                requireAttached(value)
                requireOrdinaryWitnessSubmissionActive()
                check(value.finalized && !value.consumed && value.nativeBegan && inTransaction() &&
                    value.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN &&
                    value.preparedChild?.historySequence == witness.sequence)
                val name = NativeHistoryTableV2.ORDINARY_COMMIT_WITNESS.sqlName
                // This fixed SQL is private to the original submitting driver. It runs
                // on the transaction that already sealed the exact business child.
                executeWitnessStatement("DELETE FROM main.$name WHERE singleton=1") { check(!it.step()) }
                executeWitnessStatement("INSERT INTO main.$name(singleton,sequence,bytes) VALUES(1,?,?)") { statement ->
                    statement.bindLong(1, witness.sequence)
                    statement.bindBlob(2, witness.bytes)
                    check(!statement.step())
                }
                check(inTransaction())
                requireOrdinaryWitnessSubmissionActive()
            } finally {
                witness.clear()
            }
        }

        private inline fun executeWitnessStatement(sql: String, execute: (SQLiteStatement) -> Unit) {
            check(witnessStatement == null && !witnessStatementCloseStarted)
            val statement = checkNotNull(raw).prepare(sql)
            witnessStatement = statement
            try {
                execute(statement)
            } finally {
                closeWitnessStatement()
            }
        }

        private fun closeWitnessStatement() {
            val statement = witnessStatement ?: return
            check(!witnessStatementCloseStarted)
            witnessStatementCloseStarted = true
            try {
                statement.close()
                witnessStatement = null
                witnessStatementCloseStarted = false
            } catch (failure: Throwable) {
                coroutines.fault(failure)
                throw failure
            }
        }

        private inner class OwnedStatement(private val delegate: SQLiteStatement, private val sql: SqlKind) : SQLiteStatement {
            var stepped = false; private set
            var resetAfterStep = false; private set
            private var closing = false
            private var closedStatement = false
            private var useActor: AndroidOwnedRoomCoroutines.Actor? = null

            private fun actor(claim: Boolean = true): AndroidOwnedRoomCoroutines.Actor {
                check(!closedStatement && !closing && !actuallyClosed)
                val current = coroutines.sqlActor()
                useActor?.let { coroutines.requireSameActor(current, it) }
                if (claim && useActor == null) useActor = current
                return current
            }
            override fun step(): Boolean {
                if (!ready) coroutines.traceStage("initial-sql-step-before-actor")
                val current = actor()
                authorize(current, sql, submitting = true)
                if (current.kind == AndroidOwnedRoomCoroutines.Kind.NATIVE ||
                    current.kind == AndroidOwnedRoomCoroutines.Kind.NATIVE_READ_ONLY_SETTLEMENT)
                    return stepDelegate() // Only the closed-purpose, quiescent native cut.
                val daoAction = if (ready && sql.daoScopeControl &&
                    current.kind == AndroidOwnedRoomCoroutines.Kind.FOREGROUND)
                    checkNotNull(transaction).daoScope.before(sql.sql) else null
                var ending: Transaction? = null
                if (sql.begin) {
                    check(transaction == null)
                    val financial = if (ready && current.kind == AndroidOwnedRoomCoroutines.Kind.FOREGROUND) checkNotNull(frame) else null
                    if (financial != null) {
                        check(!financial.nativeBegan && financial.nativeDisposition == SelfOwnedNativeSqlDisposition.NOT_SUBMITTED)
                        financial.nativeBegan = true; financial.nativeDisposition = SelfOwnedNativeSqlDisposition.UNKNOWN
                    }
                    transaction = Transaction(current, financial, current.kind == AndroidOwnedRoomCoroutines.Kind.BACKGROUND,
                        sql.normalized == "BEGIN IMMEDIATE TRANSACTION")
                } else if (sql.commit || sql.rollback) {
                    ending = checkNotNull(transaction)
                    coroutines.requireSameActor(current, ending.actor)
                    if (sql.commit && ending.financial != null) check(ending.financial.finalized)
                }
                return try {
                    if (sql.commit) ending?.financial?.let(::stageOrdinaryCommitWitness)
                    val result = stepDelegate()
                    if (daoAction != null) {
                        check(!result)
                        checkNotNull(transaction).daoScope.completed(daoAction)
                    }
                    if (ending != null && !result) {
                        ending.financial?.let {
                            check(it.nativeBegan && it.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN)
                            it.nativeDisposition = if (sql.commit) SelfOwnedNativeSqlDisposition.COMMITTED else SelfOwnedNativeSqlDisposition.ROLLED_BACK
                        }
                        transaction = null
                    }
                    result
                } catch (failure: Throwable) {
                    // Only the ACTUAL financial transaction can change financial disposition.
                    // A later TEMP failure cannot turn its successful COMMIT into ROLLED_BACK.
                    // Propagate SQL/transient background statement exceptions normally without
                    // calling coroutines.fault() / halt(70); reserve fault() for genuine unknown
                    // native FD/handle closure failures.
                    val actual = transaction
                    if ((sql.begin || sql.commit || sql.rollback) && actual?.financial != null)
                        actual.financial.nativeDisposition = SelfOwnedNativeSqlDisposition.UNKNOWN
                    throw failure
                }
            }
            private fun stepDelegate(): Boolean {
                if (!stepped || resetAfterStep) recordExecutedSelect(sql.sql)
                stepped = true; resetAfterStep = false; return delegate.step()
            }
            override fun bindBlob(index: Int, value: ByteArray) { actor(); delegate.bindBlob(index, value) }
            override fun bindDouble(index: Int, value: Double) { actor(); delegate.bindDouble(index, value) }
            override fun bindLong(index: Int, value: Long) { actor(); delegate.bindLong(index, value) }
            override fun bindText(index: Int, value: String) { actor(); delegate.bindText(index, value) }
            override fun bindNull(index: Int) { actor(); delegate.bindNull(index) }
            override fun getBlob(index: Int): ByteArray { actor(); return delegate.getBlob(index) }
            override fun getDouble(index: Int): Double { actor(); return delegate.getDouble(index) }
            override fun getLong(index: Int): Long { actor(); return delegate.getLong(index) }
            override fun getText(index: Int): String { actor(); return delegate.getText(index) }
            override fun getColumnCount(): Int { actor(); return delegate.getColumnCount() }
            override fun getColumnName(index: Int): String { actor(); return delegate.getColumnName(index) }
            override fun getColumnType(index: Int): Int { actor(); return delegate.getColumnType(index) }
            override fun isNull(index: Int): Boolean { actor(); return delegate.isNull(index) }
            override fun clearBindings() { actor(claim = false); delegate.clearBindings() }
            override fun reset() {
                actor(claim = false)
                try { delegate.reset(); resetAfterStep = true; useActor = null }
                catch (failure: Throwable) { coroutines.fault(failure); throw failure }
            }
            override fun close() {
                if (closedStatement) return
                coroutines.requireStatementClose(useActor); closeDelegate()
            }
            fun closeFromConnection() {
                if (closedStatement) return
                coroutines.requireActualClose(); closeDelegate()
            }
            private fun closeDelegate() {
                if (closing) { coroutines.fault(); error("Original statement close uncertain") }
                closing = true
                try { delegate.close(); closedStatement = true; statements.remove(this); useActor = null }
                catch (failure: Throwable) { coroutines.fault(failure); throw failure }
            }
        }
    }

    private class SqlKind(val sql: String) {
        val housekeeping = sql in NativeHistoryOwnedSqlV2.housekeepingStatements
        val normalized: String
        val commit: Boolean
        val rollback: Boolean
        val begin: Boolean
        val daoScopeControl: Boolean

        init {
            var start = 0
            val len = sql.length
            while (start < len && sql[start] <= ' ') start++
            val first = if (start < len) sql[start] else '\u0000'
            val maybeControl = first == 'B' || first == 'b' || first == 'C' || first == 'c' ||
                first == 'E' || first == 'e' || first == 'R' || first == 'r' ||
                ((first == 'S' || first == 's') && sql.regionMatches(start, "SAVEPOINT", 0, 9, ignoreCase = true))
            if (!maybeControl) {
                normalized = ""
                commit = false
                rollback = false
                begin = false
                daoScopeControl = false
            } else {
                val up = sql.trim().uppercase()
                normalized = up
                commit = up in COMMIT_STATEMENTS
                rollback = up in ROLLBACK_STATEMENTS
                begin = up in BEGIN_STATEMENTS
                daoScopeControl = up.startsWith("SAVEPOINT") || up.startsWith("RELEASE") ||
                    (!rollback && up.startsWith("ROLLBACK"))
            }
        }
    }
    private companion object {
        private val COMMIT_STATEMENTS = setOf("COMMIT", "COMMIT TRANSACTION", "END TRANSACTION")
        private val ROLLBACK_STATEMENTS = setOf("ROLLBACK", "ROLLBACK TRANSACTION")
        private val BEGIN_STATEMENTS = setOf("BEGIN", "BEGIN DEFERRED TRANSACTION", "BEGIN IMMEDIATE TRANSACTION", "BEGIN EXCLUSIVE TRANSACTION")
        // Every census still observes the whole TEMP schema. Only the source-fixed
        // definitions are normalized once, independent of any connection or frame.
        val captureDefinitions = NativeHistoryOwnedSqlV2.captureObjects.mapValues { (_, definition) ->
            definition.copy(sql = NativeHistoryOwnedSqlV2.normalized(definition.sql))
        }
        private const val CAPTURE_FIELD_SEPARATOR = '\u001f'
        private const val CAPTURE_ROW_SEPARATOR = '\u001e'
        private const val CAPTURE_SCHEMA_PROJECTION = """
            WITH observed AS (
                SELECT CASE WHEN typeof(type)='text' AND typeof(name)='text' AND typeof(tbl_name)='text'
                    AND (sql IS NULL OR typeof(sql)='text')
                    AND length(CAST(type AS BLOB)) + length(CAST(name AS BLOB)) + length(CAST(tbl_name AS BLOB))
                        + coalesce(length(CAST(sql AS BLOB)),0) + 4 <= ?
                THEN type||char(31)||name||char(31)||tbl_name||char(31)||
                    CASE WHEN sql IS NULL THEN '0' ELSE '1'||sql END END AS definition
                FROM temp.sqlite_schema LIMIT ?
            )
            SELECT CASE WHEN count(*)=count(definition)
                AND coalesce(sum(instr(CAST(definition AS BLOB),x'1e')),0)=0
            THEN CAST(group_concat(definition,char(30) ORDER BY definition COLLATE BINARY) AS BLOB)
            END FROM observed
        """

        // A canonical row has exactly three separators and an explicit SQL null tag.
        // The complete field-by-field census handles other SQLite DDL spellings.
        private fun canonicalCaptureRow(type: String, name: String, table: String, sql: String?): String {
            val fields = listOf(type, name, table, if (sql == null) "0" else "1$sql")
            check(fields.none { CAPTURE_FIELD_SEPARATOR in it || CAPTURE_ROW_SEPARATOR in it })
            return fields.joinToString(CAPTURE_FIELD_SEPARATOR.toString())
        }
        private val canonicalCaptureRows = captureDefinitions.map { (name, definition) ->
            canonicalCaptureRow(definition.type, name, definition.table, definition.sql)
        }.also { check(it.size < NativeHistoryPhysicalReadProfileV2.MAX_SCHEMA_OBJECTS) }
        private val canonicalTrackingRow = canonicalCaptureRow("table", NativeHistoryOwnedSqlV2.TRACKING,
            NativeHistoryOwnedSqlV2.TRACKING, NativeHistoryOwnedSqlV2.normalized(NativeHistoryOwnedSqlV2.TRACKING_TABLE_SQL))
        private val canonicalCaptureRowsWithTracking = canonicalCaptureRows + canonicalTrackingRow
        private val canonicalCaptureRowByteLimit = canonicalCaptureRowsWithTracking.maxOf { it.encodeToByteArray().size }.toLong()

        private fun encodeCanonicalCaptureSchema(rows: List<String>): ByteArray =
            rows.sorted().joinToString(CAPTURE_ROW_SEPARATOR.toString()).encodeToByteArray()

        private val canonicalCaptureSchema = encodeCanonicalCaptureSchema(canonicalCaptureRows)
        private val canonicalCaptureSchemaWithTracking = encodeCanonicalCaptureSchema(canonicalCaptureRowsWithTracking)
        val APPLICATION_WRITE = Regex("^(?:INSERT(?: OR [A-Z]+)? INTO|UPDATE(?: OR [A-Z]+)?|DELETE FROM)\\s+[`\"]?([a-zA-Z0-9_]+)", RegexOption.IGNORE_CASE)
    }
}
