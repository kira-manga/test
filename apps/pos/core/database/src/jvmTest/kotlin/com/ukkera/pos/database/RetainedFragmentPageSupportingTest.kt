package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

/** Self-authored supporting check of the real retained SQLite reader with synthetic data. */
class RetainedFragmentPageSupportingTest {
    @Test
    fun smallRootsShareBatchClosureWithinTheByteBound() = runTest {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val scope = TEST_SCOPE.storageKey()
            val command = StockStreamingCommandsV2.COLLECTION
            val normalized = StoredBytes(byteArrayOf(1))
            val result = StoredBytes(byteArrayOf(2))
            val resultHash = sha256(result.copyBytes())
            val digest = semanticDigest(TEST_SCOPE, TEST_ACTOR, command, normalized)
            val authentication = testId(880)
            val order = StockFrameOrderV2()
            val writer = StockFrameWriterV2(4_096)
            val bytes = byteArrayOf(3)
            val write = RetainedAggregateWrite(AggregateKey("qualification.record", testId(881)),
                Revision(1), "qualification/v1", StoredBytes(bytes), sha256(bytes))
            for (frame in listOf(RetainedCommandFrameV2.Normalized(normalized), RetainedCommandFrameV2.Result(result),
                RetainedCommandFrameV2.Write(write))) {
                val wire = RetainedCommandFramesV2.encode(frame)
                order.append(frame, wire.size)
                writer.bytes(wire, STOCK_FRAME_BYTES_V2)
            }
            val fragment = writer.finish()
            val commitment = StockFragmentChainV2().also { it.append(0, fragment) }.finish()
            val operations = (2_000 until 7_000).map { OperationId(testId(it).value) }
            val owner = fixture.store()
            fixture.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    var previous = PayloadDigest("0".repeat(64))
                    for ((index, operation) in operations.withIndex()) {
                        val sequence = index.toLong() + 1
                        val identity = RetainedCommandIdentityV2(TEST_SCOPE,
                            StreamedProducerIdentityV2(operation, command, TEST_ACTOR, digest), TEST_AUTHORITY.assignmentId,
                            Revision(1), JournalSequence(sequence), TEST_TIME, authentication, Revision(1),
                            resultHash, previous)
                        val root = RetainedCommandFramesV2.encodeRoot(JournalRootV2(identity, commitment.count,
                            commitment.bytes, commitment.commitment, order.counts, order.bytes))
                        val hash = sha256(root)
                        fixture.database.facts().insertOperation(OperationRow(scope, operation.value, TEST_ACTOR.value,
                            command.name, command.version, digest.value, "committed", result.copyBytes(), resultHash.value,
                            sequence, 1, TEST_TIME.toString(), authentication.value, 1))
                        fixture.database.facts().insertJournal(JournalRow(scope, sequence, operation.value,
                            TEST_AUTHORITY.assignmentId.value, 1, previous.value, hash.value, root))
                        connection.usePrepared("INSERT INTO main.journal_fragment_v2 " +
                            "(scope,operationId,ordinal,byteCount,payload,payloadHash) VALUES(?,?,0,?,?,?)") {
                            it.bindText(1, scope)
                            it.bindText(2, operation.value)
                            it.bindLong(3, fragment.size.toLong())
                            it.bindBlob(4, fragment)
                            it.bindText(5, sha256(fragment).value)
                            check(!it.step())
                        }
                        previous = hash
                    }
                }
                for ((count, sharesClosure) in listOf(150 to true, operations.size to false)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(884), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        var returned = false
                        assertFailsWith<IllegalStateException> {
                            reader.withLiteralRevalidationBatch {
                                var selected: RetainedStreamedCommand? = null
                                for (operation in operations.take(count)) {
                                    selected = assertIs<RetainedOriginalV2.Streamed>(reader.read(operation)).evidence
                                }
                                val original = checkNotNull(selected)
                                val changed = fragment.copyOf().also { it[0] = it[0].inc() }
                                connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                    "WHERE scope=? AND operationId=? AND ordinal=0") {
                                    it.bindBlob(1, changed)
                                    it.bindText(2, sha256(changed).value)
                                    it.bindText(3, scope)
                                    it.bindText(4, original.identity.producer.operationId.value)
                                    check(!it.step())
                                }
                                original.requireSameLiteralStreamInBatch()
                                returned = true
                            }
                        }
                        assertEquals(sharesClosure, returned)
                        assertFailsWith<IllegalStateException> { loan.requireBody() }
                        rollback(Unit)
                    }
                }
                for (alterFragment in listOf(false, true)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(887), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        val operation = operations.first()
                        var reused = false
                        suspend fun afterParseEviction() = reader.withLiteralRevalidationBatch {
                            val first = assertIs<RetainedOriginalV2.Streamed>(reader.read(operation)).evidence
                            for (other in operations.drop(1).take(4_800)) {
                                assertIs<RetainedOriginalV2.Streamed>(reader.read(other))
                            }
                            val selected = assertIs<RetainedOriginalV2.Streamed>(reader.read(operation)).evidence
                            assertNotSame(first, selected)
                            assertSame(first.root, selected.root)
                            assertEquals(first.result, selected.result)
                            if (alterFragment) {
                                val changed = fragment.copyOf().also { it[0] = it[0].inc() }
                                connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                    "WHERE scope=? AND operationId=? AND ordinal=0") {
                                    it.bindBlob(1, changed)
                                    it.bindText(2, sha256(changed).value)
                                    it.bindText(3, scope)
                                    it.bindText(4, operation.value)
                                    check(!it.step())
                                }
                            }
                            selected.requireSameLiteralStreamInBatch()
                            reused = true
                        }
                        if (alterFragment) {
                            assertFailsWith<IllegalStateException> { afterParseEviction() }
                            check(reused)
                            assertFailsWith<IllegalStateException> { loan.requireBody() }
                            rollback(Unit)
                        } else {
                            afterParseEviction()
                            check(reused)
                            loan.prepareNormalReturn()
                            loan.finishNow()
                        }
                    }
                }
                for (changeResult in listOf(false, true)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(886), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        val operation = operations.first()
                        val refusal = IllegalStateException("would otherwise record a domain refusal")
                        var completed = false
                        val failure = assertFailsWith<IllegalStateException> {
                            reader.withLiteralRevalidationBatch {
                                val first = assertIs<RetainedOriginalV2.Streamed>(reader.read(operation)).evidence
                                // Inject a bad pair in this temporary fixture only.
                                // Rollback restores the checked trigger and original row.
                                connection.usePrepared("DROP TRIGGER main.operation_result_immutable_update") {
                                    check(!it.step())
                                }
                                if (changeResult) {
                                    val changed = byteArrayOf(9)
                                    connection.usePrepared("UPDATE main.operation_result SET result=?,resultHash=? " +
                                        "WHERE scope=? AND operationId=?") {
                                        it.bindBlob(1, changed)
                                        it.bindText(2, sha256(changed).value)
                                        it.bindText(3, scope)
                                        it.bindText(4, operation.value)
                                        check(!it.step())
                                    }
                                } else {
                                    connection.usePrepared("UPDATE main.operation_result SET policyRevision=2 " +
                                        "WHERE scope=? AND operationId=?") {
                                        it.bindText(1, scope)
                                        it.bindText(2, operation.value)
                                        check(!it.step())
                                    }
                                }
                                assertSame(first, assertIs<RetainedOriginalV2.Streamed>(reader.read(operation)).evidence)
                                completed = true
                                if (!changeResult) throw refusal
                            }
                        }
                        assertEquals(true, completed)
                        assertEquals("Stock v2 storage unavailable", failure.message)
                        assertFailsWith<IllegalStateException> { loan.requireBody() }
                        rollback(Unit)
                    }
                }
            }
        } finally { fixture.close() }
    }

    @Test
    fun decodedLegacyPairStillRequiresActualRowsOnEverySelection() = runTest {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val owner = fixture.store()
            val request = fixture.request(881)
            val recorded = assertIs<MutationReply.Recorded>(owner.execute(testPrincipal(), request))
            fixture.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                for (changedColumn in listOf("authenticationId", "result", "envelope")) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(882), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        val original = assertIs<RetainedOriginalV2.Legacy>(reader.read(request.operationId)).evidence
                        assertEquals(recorded.result, original.result)
                        assertEquals(recorded.sequence, original.sequence)
                        val retrieved = assertIs<RetainedOriginalV2.Legacy>(reader.read(request.operationId)).evidence
                        assertEquals(original.result, retrieved.result)
                        assertEquals(original.journalHash, retrieved.journalHash)
                        // Controlled corruption is confined to the temporary database and rolled back.
                        val table = if (changedColumn == "envelope") "journal_envelope" else "operation_result"
                        connection.usePrepared("DROP TRIGGER main.${table}_immutable_update") { check(!it.step()) }
                        connection.usePrepared("UPDATE main.$table SET $changedColumn=? WHERE scope=? AND operationId=?") {
                            if (changedColumn == "authenticationId") it.bindText(1, testId(883).value)
                            else it.bindBlob(1, byteArrayOf(127))
                            it.bindText(2, TEST_SCOPE.storageKey())
                            it.bindText(3, request.operationId.value)
                            check(!it.step())
                        }
                        assertFailsWith<IllegalStateException> { reader.read(request.operationId) }
                        assertFailsWith<IllegalStateException> { loan.requireBody() }
                        rollback(Unit)
                    }
                }
            }
            assertEquals(1L, fixture.count("operation_result"))
            assertEquals(1L, fixture.count("journal_envelope"))
        } finally { fixture.close() }
    }

    @Test
    fun readsEveryFragmentAndRejectsABadHashBeyondTheFirstPage() = runTest {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val scope = TEST_SCOPE.storageKey()
            val id = OperationId(testId(860).value)
            val key = StockStreamingCommandsV2.COLLECTION
            val normalized = StoredBytes(byteArrayOf(1))
            val result = StoredBytes(byteArrayOf(2))
            val resultHash = sha256(result.copyBytes())
            val digest = semanticDigest(TEST_SCOPE, TEST_ACTOR, key, normalized)
            val previous = PayloadDigest("0".repeat(64))
            val authentication = testId(861)
            val identity = RetainedCommandIdentityV2(TEST_SCOPE, StreamedProducerIdentityV2(id, key, TEST_ACTOR, digest),
                TEST_AUTHORITY.assignmentId, Revision(1), JournalSequence(1), TEST_TIME, authentication, Revision(1),
                resultHash, previous)
            val frames = buildList {
                add(RetainedCommandFrameV2.Normalized(normalized))
                add(RetainedCommandFrameV2.Result(result))
                for (index in 1..7) {
                    val bytes = ByteArray(65_000) { (it + index).toByte() }
                    val write = RetainedAggregateWrite(AggregateKey("qualification.record", testId(index)),
                        Revision(1), "qualification/v1", StoredBytes(bytes), sha256(bytes))
                    add(RetainedCommandFrameV2.Write(write))
                }
            }
            val order = StockFrameOrderV2()
            val packed = StockFrameWriterV2(524_288)
            for (frame in frames) {
                val bytes = RetainedCommandFramesV2.encode(frame)
                order.append(frame, bytes.size)
                packed.bytes(bytes, STOCK_FRAME_BYTES_V2)
            }
            val stream = packed.finish()
            val chain = StockFragmentChainV2()
            val fragments = (stream.indices step STOCK_JOURNAL_FRAGMENT_BYTES_V2).mapIndexed { index, offset ->
                stream.copyOfRange(offset, minOf(offset + STOCK_JOURNAL_FRAGMENT_BYTES_V2, stream.size))
                    .also { chain.append(index.toLong(), it) }
            }
            check(fragments.size > 8)
            val sum = chain.finish()
            val root = RetainedCommandFramesV2.encodeRoot(JournalRootV2(identity, sum.count, sum.bytes, sum.commitment,
                order.counts, order.bytes))
            val owner = AtomicMasterStore(fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(fixture.handler),
                fixture.auth, fixture.runtime, MasterClock { TEST_TIME },
                stockProjection = StockCanonicalProjectionV2 { _, _ -> error("No stock projection in literal frame reader") })
            var firstSelected: RetainedStreamedCommand? = null
            fixture.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    fixture.database.facts().insertOperation(OperationRow(scope, id.value, TEST_ACTOR.value, key.name, key.version,
                        digest.value, "committed", result.copyBytes(), resultHash.value, 1, 1, TEST_TIME.toString(),
                        authentication.value, 1))
                    fixture.database.facts().insertJournal(JournalRow(scope, 1, id.value, TEST_AUTHORITY.assignmentId.value, 1,
                        previous.value, sha256(root).value, root))
                    for ((ordinal, payload) in fragments.withIndex()) {
                        connection.usePrepared("INSERT INTO main.journal_fragment_v2 " +
                            "(scope,operationId,ordinal,byteCount,payload,payloadHash) VALUES(?,?,?,?,?,?)") {
                            it.bindText(1, scope)
                            it.bindText(2, id.value)
                            it.bindLong(3, ordinal.toLong())
                            it.bindLong(4, payload.size.toLong())
                            it.bindBlob(5, payload)
                            it.bindText(6, sha256(payload).value)
                            check(!it.step())
                        }
                    }
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(862), connection, currentCoroutineContext())
                    val reader = RetainedOriginalReader(loan)
                    val original = assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence
                    firstSelected = original
                    assertSame(original, assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence)
                    var readCount = 0
                    original.frames { frame ->
                        // Re-enter the same loan from the consumer, after the page statement closed.
                        original.requireCurrent()
                        assertContentEquals(RetainedCommandFramesV2.encode(frames[readCount]), RetainedCommandFramesV2.encode(frame))
                        readCount++
                    }
                    assertEquals(frames.size, readCount)
                    var observed = 0
                    val selected = assertIs<RetainedOriginalV2.Streamed>(original.originalObservingFrames(id) { frame ->
                        assertContentEquals(RetainedCommandFramesV2.encode(frames[observed++]), RetainedCommandFramesV2.encode(frame))
                    }).evidence
                    assertEquals(frames.size, observed)
                    assertEquals(original.identity, selected.identity)
                    var verifiedCount = 0
                    val replay = assertIs<RetainedOriginalV2.Streamed>(selected.originalSelectingVerifiedFrames(id) { frame ->
                        assertContentEquals(RetainedCommandFramesV2.encode(frames[verifiedCount++]), RetainedCommandFramesV2.encode(frame))
                    }).evidence
                    assertSame(selected, replay)
                    assertEquals(frames.size, verifiedCount)
                    original.requireSameLiteralStream()
                    val batchResult = reader.withLiteralRevalidationBatch {
                        assertSame(selected, assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence)
                        selected.requireSameLiteralStreamInBatch()
                        assertSame(selected, assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence)
                        var outer = 0
                        selected.frames { frame ->
                            if (outer == 0) {
                                var nested = 0
                                selected.frames {
                                    assertContentEquals(RetainedCommandFramesV2.encode(frames[nested++]),
                                        RetainedCommandFramesV2.encode(it))
                                }
                                assertEquals(frames.size, nested)
                            }
                            assertContentEquals(RetainedCommandFramesV2.encode(frames[outer++]),
                                RetainedCommandFramesV2.encode(frame))
                        }
                        assertEquals(frames.size, outer)
                        selected.result
                    }
                    assertEquals(result, batchResult)
                    assertEquals(original.sectionSummary(StreamedSectionV2.RESULT) to original.sectionSummary(StreamedSectionV2.WRITES),
                        original.sectionSummaries(StreamedSectionV2.RESULT, StreamedSectionV2.WRITES))
                    loan.prepareNormalReturn()
                    loan.finishNow()
                }
                assertFailsWith<IllegalStateException> { checkNotNull(firstSelected).requireCurrentInLiteralBatch() }
                for (alterLastFragment in listOf(false, true)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(862), connection, currentCoroutineContext())
                        val journal = JournalRow(scope, 1, id.value, TEST_AUTHORITY.assignmentId.value, 1,
                            previous.value, sha256(root).value, root)
                        val memo = assertNotNull(owner.retainedOriginalFrames?.matching(id, journal))
                        assertEquals(frames.size, memo.frames.values.size)
                        if (alterLastFragment) {
                            val last = fragments.last().copyOf().also { it[it.lastIndex] = it.last().inc() }
                            connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                "WHERE scope=? AND operationId=? AND ordinal=?") {
                                it.bindBlob(1, last)
                                it.bindText(2, sha256(last).value)
                                it.bindText(3, scope)
                                it.bindText(4, id.value)
                                it.bindLong(5, fragments.lastIndex.toLong())
                                check(!it.step())
                            }
                        }
                        var delivered = 0
                        val reader = RetainedOriginalReader(loan)
                        suspend fun selectOnNewLoan() = reader.readSelectingVerifiedFrames(id) { frame ->
                            assertContentEquals(RetainedCommandFramesV2.encode(frames[delivered++]),
                                RetainedCommandFramesV2.encode(frame))
                        }
                        if (alterLastFragment) {
                            assertFailsWith<IllegalStateException> { selectOnNewLoan() }
                            assertEquals(0, delivered)
                            assertFailsWith<IllegalStateException> { loan.requireBody() }
                            rollback(Unit)
                        } else {
                            val actual = assertIs<RetainedOriginalV2.Streamed>(selectOnNewLoan()).evidence
                            assertNotSame(firstSelected, actual)
                            assertEquals(firstSelected?.identity, actual.identity)
                            assertEquals(frames.size, delivered)
                            loan.prepareNormalReturn()
                            loan.finishNow()
                        }
                    }
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(864), connection, currentCoroutineContext())
                    val original = assertIs<RetainedOriginalV2.Streamed>(RetainedOriginalReader(loan).read(id)).evidence
                    connection.usePrepared("UPDATE main.journal_fragment_v2 SET payloadHash=? " +
                        "WHERE scope=? AND operationId=? AND ordinal=8") {
                        it.bindText(1, previous.value)
                        it.bindText(2, scope)
                        it.bindText(3, id.value)
                        check(!it.step())
                    }
                    var observed = 0
                    val failure = assertFailsWith<IllegalStateException> { original.originalObservingFrames(id) { observed++ } }
                    assertEquals("Stock v2 storage unavailable", failure.message)
                    check(observed in 1 until frames.size)
                    assertFailsWith<IllegalStateException> { loan.requireBody() }
                    rollback(Unit)
                }
                for (rejectAfterCheck in listOf(false, true)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(869), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        val rejected = IllegalArgumentException("known refusal")
                        var requestedCheck = false
                        val invalid = assertFailsWith<IllegalStateException> {
                            reader.withLiteralRevalidationBatch {
                                val established = assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence
                                val changed = fragments.last().copyOf().also { it[0] = it[0].inc() }
                                connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                    "WHERE scope=? AND operationId=? AND ordinal=?") {
                                    it.bindBlob(1, changed)
                                    it.bindText(2, sha256(changed).value)
                                    it.bindText(3, scope)
                                    it.bindText(4, id.value)
                                    it.bindLong(5, fragments.lastIndex.toLong())
                                    check(!it.step())
                                }
                                established.requireSameLiteralStreamInBatch()
                                requestedCheck = true
                                if (rejectAfterCheck) throw rejected
                                established.result
                            }
                        }
                        check(requestedCheck)
                        if (rejectAfterCheck) check(rejected in invalid.suppressedExceptions)
                        assertFailsWith<IllegalStateException> { loan.requireBody() }
                        rollback(Unit)
                    }
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(865), connection, currentCoroutineContext())
                    val original = assertIs<RetainedOriginalV2.Streamed>(RetainedOriginalReader(loan).read(id)).evidence
                    val changed = fragments[8].copyOf().also { it[0] = it[0].inc() }
                    connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                        "WHERE scope=? AND operationId=? AND ordinal=8") {
                        it.bindBlob(1, changed)
                        it.bindText(2, sha256(changed).value)
                        it.bindText(3, scope)
                        it.bindText(4, id.value)
                        check(!it.step())
                    }
                    // The body is different even when its own fragment hash and
                    // unchanged journal-root row separately pass their shape checks.
                    original.requireCurrent()
                    assertFailsWith<IllegalStateException> { original.requireSameLiteralStream() }
                    assertFailsWith<IllegalStateException> { loan.requireBody() }
                    rollback(Unit)
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(866), connection, currentCoroutineContext())
                    val reader = RetainedOriginalReader(loan)
                    assertIs<RetainedOriginalV2.Streamed>(reader.read(id))
                    val changed = fragments[8].copyOf().also { it[0] = it[0].inc() }
                    connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                        "WHERE scope=? AND operationId=? AND ordinal=8") {
                        it.bindBlob(1, changed)
                        it.bindText(2, sha256(changed).value)
                        it.bindText(3, scope)
                        it.bindText(4, id.value)
                        check(!it.step())
                    }
                    assertFailsWith<IllegalStateException> { reader.read(id) }
                    assertFailsWith<IllegalStateException> { loan.requireBody() }
                    rollback(Unit)
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(868), connection, currentCoroutineContext())
                    val original = assertIs<RetainedOriginalV2.Streamed>(RetainedOriginalReader(loan).read(id)).evidence
                    val changed = fragments[8].copyOf().also { it[0] = it[0].inc() }
                    connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                        "WHERE scope=? AND operationId=? AND ordinal=8") {
                        it.bindBlob(1, changed)
                        it.bindText(2, sha256(changed).value)
                        it.bindText(3, scope)
                        it.bindText(4, id.value)
                        check(!it.step())
                    }
                    var verifiedCount = 0
                    assertFailsWith<IllegalStateException> { original.originalSelectingVerifiedFrames(id) { verifiedCount++ } }
                    assertEquals(0, verifiedCount)
                    assertFailsWith<IllegalStateException> { loan.requireBody() }
                    rollback(Unit)
                }
                for (refuse in listOf(false, true)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(869), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        val original = assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence
                        val refusal = IllegalArgumentException("Synthetic domain refusal")
                        val failure = assertFailsWith<IllegalStateException> {
                            reader.withLiteralRevalidationBatch {
                                assertSame(original, assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence)
                                assertSame(original, assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence)
                                val changed = fragments[8].copyOf().also { it[0] = it[0].inc() }
                                connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                    "WHERE scope=? AND operationId=? AND ordinal=8") {
                                    it.bindBlob(1, changed)
                                    it.bindText(2, sha256(changed).value)
                                    it.bindText(3, scope)
                                    it.bindText(4, id.value)
                                    check(!it.step())
                                }
                                if (refuse) throw refusal
                            }
                        }
                        assertEquals("Stock v2 storage unavailable", failure.message)
                        assertEquals(if (refuse) listOf(refusal) else emptyList(), failure.suppressedExceptions)
                        assertFailsWith<IllegalStateException> { loan.requireBody() }
                        rollback(Unit)
                    }
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(870), connection, currentCoroutineContext())
                    val reader = RetainedOriginalReader(loan)
                    val original = assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence
                    val changed = fragments[8].copyOf().also { it[0] = it[0].inc() }
                    connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                        "WHERE scope=? AND operationId=? AND ordinal=8") {
                        it.bindBlob(1, changed)
                        it.bindText(2, sha256(changed).value)
                        it.bindText(3, scope)
                        it.bindText(4, id.value)
                        check(!it.step())
                    }
                    val beforeDamagedFragment = fragments.take(8).sumOf { it.size.toLong() }
                    val verifiedPrefix = frames.runningFold(0L) { sum, frame ->
                        sum + 4L + RetainedCommandFramesV2.encode(frame).size
                    }.drop(1).count { it <= beforeDamagedFragment }
                    var delivered = 0
                    assertFailsWith<IllegalStateException> {
                        original.frames { frame ->
                            assertContentEquals(RetainedCommandFramesV2.encode(frames[delivered++]),
                                RetainedCommandFramesV2.encode(frame))
                        }
                    }
                    assertEquals(verifiedPrefix, delivered)
                    assertFailsWith<IllegalStateException> { loan.requireBody() }
                    rollback(Unit)
                }
                // A replay-only caller has no later read to catch a changed root
                // or fragment. Its owning batch must fail before returning the result.
                for ((corruptRoot, replayFrames) in listOf(false to false, true to false, false to true, true to true)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(874), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        val failure = assertFailsWith<IllegalStateException> {
                            reader.withLiteralRevalidationBatch {
                                val original = assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence
                                if (replayFrames) {
                                    var delivered = 0
                                    original.frames { frame ->
                                        assertContentEquals(RetainedCommandFramesV2.encode(frames[delivered++]),
                                            RetainedCommandFramesV2.encode(frame))
                                    }
                                    assertEquals(frames.size, delivered)
                                } else original.requireCurrentInLiteralBatch()
                                if (corruptRoot) {
                                    // Inject corruption only in this synthetic, rolled-back transaction.
                                    // The installed immutable-row guard normally refuses this write.
                                    connection.usePrepared("DROP TRIGGER main.journal_envelope_immutable_update") { check(!it.step()) }
                                    val changed = root.copyOf().also { it[it.lastIndex] = it.last().inc() }
                                    connection.usePrepared("UPDATE main.journal_envelope SET envelope=?,hash=? " +
                                        "WHERE scope=? AND operationId=?") {
                                        it.bindBlob(1, changed)
                                        it.bindText(2, sha256(changed).value)
                                        it.bindText(3, scope)
                                        it.bindText(4, id.value)
                                        check(!it.step())
                                    }
                                } else {
                                    val changed = fragments.last().copyOf().also { it[0] = it[0].inc() }
                                    connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                        "WHERE scope=? AND operationId=? AND ordinal=?") {
                                        it.bindBlob(1, changed)
                                        it.bindText(2, sha256(changed).value)
                                        it.bindText(3, scope)
                                        it.bindText(4, id.value)
                                        it.bindLong(5, fragments.lastIndex.toLong())
                                        check(!it.step())
                                    }
                                }
                                original.result
                            }
                        }
                        assertEquals("Stock v2 storage unavailable", failure.message)
                        assertFailsWith<IllegalStateException> { loan.requireBody() }
                        rollback(Unit)
                    }
                }
                connection.usePrepared("SELECT COUNT(*) FROM main.sqlite_schema WHERE type='trigger' " +
                    "AND name='journal_envelope_immutable_update' AND tbl_name='journal_envelope'") {
                    check(it.step())
                    assertEquals(1L, it.getLong(0))
                    check(!it.step())
                }
                // Two actual retained roots share the batch. Open in reverse
                // order and alter the later root only after both memos were used.
                val secondId = OperationId(testId(872).value)
                val secondIdentity = identity.copy(producer = identity.producer.copy(operationId = secondId),
                    sequence = JournalSequence(2), previousJournalHash = sha256(root))
                val secondRoot = RetainedCommandFramesV2.encodeRoot(JournalRootV2(secondIdentity, sum.count,
                    sum.bytes, sum.commitment, order.counts, order.bytes))
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    fixture.database.facts().insertOperation(OperationRow(scope, secondId.value, TEST_ACTOR.value,
                        key.name, key.version, digest.value, "committed", result.copyBytes(), resultHash.value, 2, 1,
                        TEST_TIME.toString(), authentication.value, 1))
                    fixture.database.facts().insertJournal(JournalRow(scope, 2, secondId.value,
                        TEST_AUTHORITY.assignmentId.value, 1, sha256(root).value, sha256(secondRoot).value, secondRoot))
                    connection.usePrepared("INSERT INTO main.journal_fragment_v2 " +
                        "(scope,operationId,ordinal,byteCount,payload,payloadHash) " +
                        "SELECT scope,?,ordinal,byteCount,payload,payloadHash FROM main.journal_fragment_v2 " +
                        "WHERE scope=? AND operationId=?") {
                        it.bindText(1, secondId.value)
                        it.bindText(2, scope)
                        it.bindText(3, id.value)
                        check(!it.step())
                    }
                }
                // Both ~900 KiB canonical parses fit the owner memo, but not the
                // loan's 1 MiB decoded window. The evicted first entry can share
                // only this batch's earlier literal proof and mandatory exit check.
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(875), connection, currentCoroutineContext())
                    val reader = RetainedOriginalReader(loan)
                    assertFailsWith<IllegalStateException> {
                        reader.withLiteralRevalidationBatch {
                            val first = assertIs<RetainedOriginalV2.Streamed>(reader.read(id)).evidence
                            assertIs<RetainedOriginalV2.Streamed>(reader.read(secondId))
                            val changed = fragments.last().copyOf().also { it[0] = it[0].inc() }
                            connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                "WHERE scope=? AND operationId=? AND ordinal=?") {
                                it.bindBlob(1, changed)
                                it.bindText(2, sha256(changed).value)
                                it.bindText(3, scope)
                                it.bindText(4, id.value)
                                it.bindLong(5, fragments.lastIndex.toLong())
                                check(!it.step())
                            }
                            var callbacks = 0
                            val rebound = assertIs<RetainedOriginalV2.Streamed>(
                                reader.readSelectingVerifiedFrames(id) { callbacks++ }
                            ).evidence
                            assertNotSame(first, rebound)
                            assertEquals(first.identity, rebound.identity)
                            assertEquals(frames.size, callbacks)
                        }
                    }.also { assertEquals("Stock v2 storage unavailable", it.message) }
                    assertFailsWith<IllegalStateException> { loan.requireBody() }
                    rollback(Unit)
                }
                for ((corruptLaterRoot, reuseCount) in listOf(false to 2, true to 2, true to 1)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(873), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        suspend fun reusedResults(): List<StoredBytes> = reader.withLiteralRevalidationBatch {
                            val requested = listOf(secondId, id)
                            val selected = requested.map { assertIs<RetainedOriginalV2.Streamed>(reader.read(it)).evidence }
                            repeat(reuseCount) {
                                for (value in selected) {
                                    val operation = value.identity.producer.operationId
                                    assertSame(value, assertIs<RetainedOriginalV2.Streamed>(reader.read(operation)).evidence)
                                }
                            }
                            if (corruptLaterRoot) {
                                val changed = fragments[8].copyOf().also { it[0] = it[0].inc() }
                                connection.usePrepared("UPDATE main.journal_fragment_v2 SET payload=?,payloadHash=? " +
                                    "WHERE scope=? AND operationId=? AND ordinal=8") {
                                    it.bindBlob(1, changed)
                                    it.bindText(2, sha256(changed).value)
                                    it.bindText(3, scope)
                                    it.bindText(4, secondId.value)
                                    check(!it.step())
                                }
                            }
                            selected.map { it.result }
                        }
                        if (corruptLaterRoot) {
                            assertFailsWith<IllegalStateException> { reusedResults() }
                            assertFailsWith<IllegalStateException> { loan.requireBody() }
                            rollback(Unit)
                        } else {
                            assertEquals(listOf(result, result), reusedResults())
                            loan.prepareNormalReturn()
                            loan.finishNow()
                        }
                    }
                }
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    connection.usePrepared("UPDATE main.journal_fragment_v2 SET payloadHash=? " +
                        "WHERE scope=? AND operationId=? AND ordinal=8") {
                        it.bindText(1, previous.value)
                        it.bindText(2, scope)
                        it.bindText(3, id.value)
                        check(!it.step())
                    }
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(863), connection, currentCoroutineContext())
                    val reader = RetainedOriginalReader(loan)
                    val failure = assertFailsWith<IllegalStateException> { reader.read(id) }
                    assertEquals("Stock v2 storage unavailable", failure.message)
                    assertFailsWith<IllegalStateException> { loan.requireBody() }
                }
            }
        } finally { fixture.close() }
    }

    @Test
    fun ownerLegacyMemoRespectsScopeEvictionCloseAndTamperCheck() = runTest {
        val memo = RetainedOriginalReader.OwnerFrameMemo()
        val otherScope = TEST_SCOPE.copy(branchId = testId(991))
        fun sampleEvidence(op: OperationId): RetainedCommandEvidence {
            val normalized = StoredBytes("{\"k\":1}".encodeToByteArray())
            val result = StoredBytes("{\"ok\":true}".encodeToByteArray())
            val digest = semanticDigest(TEST_SCOPE, TEST_ACTOR, CommandKey("legacy.memo.test", 1), normalized)
            return RetainedCommandEvidence(
                scope = TEST_SCOPE,
                operationId = op,
                originalActorId = TEST_ACTOR,
                command = CommandKey("legacy.memo.test", 1),
                assignmentId = TEST_AUTHORITY.assignmentId,
                authorityEpoch = Revision(1),
                sequence = JournalSequence(1),
                recordedAt = com.ukkera.pos.types.UtcInstant.parseCanonical("2026-06-01T00:00:00Z"),
                authenticationId = testId(992),
                policyRevision = Revision(1),
                semanticDigest = digest,
                code = "committed",
                normalized = normalized,
                result = result,
                resultHash = sha256(result.copyBytes()),
                previousJournalHash = sha256("prev".encodeToByteArray()),
                journalHash = sha256("env".encodeToByteArray()),
                aggregateWrites = emptyList(),
                claimChanges = emptyList(),
                jobs = emptyList(),
            )
        }
        val op1 = OperationId(testId(993).value)
        val op2 = OperationId(testId(994).value)
        val ev1 = sampleEvidence(op1)
        val ev2 = sampleEvidence(op2)
        // Scope isolation & basic hit.
        memo.rememberLegacy(TEST_SCOPE, op1, ev1, 20_000_000L)
        assertSame(ev1, memo.matchingLegacy(TEST_SCOPE, op1))
        assertNull(memo.matchingLegacy(otherScope, op1))
        // 32 MiB bound evicts LRU entry cleanly.
        memo.rememberLegacy(TEST_SCOPE, op2, ev2, 20_000_000L)
        assertNull(memo.matchingLegacy(TEST_SCOPE, op1))
        assertSame(ev2, memo.matchingLegacy(TEST_SCOPE, op2))
        // Close clears and rejects subsequent inserts.
        memo.close()
        assertNull(memo.matchingLegacy(TEST_SCOPE, op2))
        memo.rememberLegacy(TEST_SCOPE, op1, ev1, 1_024L)
        assertNull(memo.matchingLegacy(TEST_SCOPE, op1))
    }

    @Test
    fun ownerFrameMemoPromotesMatchedEntryToMruBeforeEviction() = runTest {
        val memo = RetainedOriginalReader.OwnerFrameMemo(maxFramesBytes = 2_500)
        fun entryAndRow(tag: Int): Triple<OperationId, RetainedOriginalReader.OwnerFrameMemo.Entry, JournalRow> {
            val op = OperationId(testId(tag).value)
            val envBytes = "env-$tag".encodeToByteArray()
            val hash = sha256(envBytes).value
            val normalized = StoredBytes("{\"n\":$tag}".encodeToByteArray())
            val result = StoredBytes("{\"r\":$tag}".encodeToByteArray())
            val frames = RetainedOriginalReader.ParsedFrames(emptyList(), LongArray(0), emptyList(), 1_000)
            val entry = RetainedOriginalReader.OwnerFrameMemo.Entry(StoredBytes(envBytes), hash, normalized, result, frames)
            val row = JournalRow(TEST_SCOPE.storageKey(), tag.toLong(), op.value, TEST_AUTHORITY.assignmentId.value, 1L,
                sha256("prev".encodeToByteArray()).value, hash, envBytes)
            return Triple(op, entry, row)
        }
        val (op1, e1, r1) = entryAndRow(995)
        val (op2, e2, r2) = entryAndRow(996)
        val (op3, e3, r3) = entryAndRow(997)
        memo.remember(op1, e1)
        memo.remember(op2, e2)
        // Mismatched hash/envelope must return null without promoting op1.
        assertNull(memo.matching(op1, r1.copy(hash = r2.hash)))
        assertNull(memo.matching(op1, r1.copy(envelope = r2.envelope)))
        // Matching hit promotes op1 to MRU so inserting op3 evicts op2 instead of op1.
        assertSame(e1, memo.matching(op1, r1))
        memo.remember(op3, e3)
        assertSame(e1, memo.matching(op1, r1))
        assertNull(memo.matching(op2, r2))
        assertSame(e3, memo.matching(op3, r3))
        // Close clears and rejects subsequent inserts.
        memo.close()
        assertNull(memo.matching(op1, r1))
        memo.remember(op2, e2)
        assertNull(memo.matching(op2, r2))
    }

    @Test
    fun ownerFrameMemoSlruResistsCyclicScanThrashingAndPromotesReusedEntries() = runTest {
        // 4,800 B total -> 3,600 B protected (fits 3 entries @ ~1,167 B), 1,200 B probationary (fits 1 entry).
        val memo = RetainedOriginalReader.OwnerFrameMemo(maxFramesBytes = 4_800)
        fun entryAndRow(tag: Int, frameBytes: Int = 1_000): Triple<OperationId, RetainedOriginalReader.OwnerFrameMemo.Entry, JournalRow> {
            val op = OperationId(testId(tag).value)
            val envBytes = "env-$tag".encodeToByteArray()
            val hash = sha256(envBytes).value
            val normalized = StoredBytes("{\"n\":$tag}".encodeToByteArray())
            val result = StoredBytes("{\"r\":$tag}".encodeToByteArray())
            val frames = RetainedOriginalReader.ParsedFrames(emptyList(), LongArray(0), emptyList(), frameBytes)
            val entry = RetainedOriginalReader.OwnerFrameMemo.Entry(StoredBytes(envBytes), hash, normalized, result, frames)
            val row = JournalRow(TEST_SCOPE.storageKey(), tag.toLong(), op.value, TEST_AUTHORITY.assignmentId.value, 1L,
                sha256("prev".encodeToByteArray()).value, hash, envBytes)
            return Triple(op, entry, row)
        }
        val items = (1..6).map { entryAndRow(1200 + it) }
        // Warm and promote items 0, 1, 2 into the protected segment.
        for (i in 0..2) {
            memo.remember(items[i].first, items[i].second)
            assertSame(items[i].second, memo.matching(items[i].first, items[i].third))
        }
        // Repeated cyclic scan over unseen items 3, 4, 5 exceeds total capacity, but must
        // evict only probationary entries and never thrash protected hot entries 0, 1, 2.
        repeat(2) {
            for (i in 3..5) {
                memo.remember(items[i].first, items[i].second)
            }
        }
        for (i in 0..2) {
            assertSame(items[i].second, memo.matching(items[i].first, items[i].third))
        }
        // A genuinely reused probationary entry (items[5]) promotes into protected and demotes
        // the oldest protected entry (items[0]) into probationary rather than dropping it outright.
        assertSame(items[5].second, memo.matching(items[5].first, items[5].third))
        assertSame(items[0].second, memo.matching(items[0].first, items[0].third))
        // Oversized entry (> maxFramesBytes) is ignored without evicting valid resident entries.
        val (hugeOp, hugeEntry, hugeRow) = entryAndRow(1299, frameBytes = 10_000)
        memo.remember(hugeOp, hugeEntry)
        assertNull(memo.matching(hugeOp, hugeRow))
        assertSame(items[5].second, memo.matching(items[5].first, items[5].third))
    }

    @Test
    fun legacyLiteralBatchReusesAndFailsClosedOnMutationAndRejection() = runTest {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val scope = TEST_SCOPE.storageKey()
            val owner = fixture.store()
            val req1 = fixture.request(996, CounterInput(id = testId(9961), delta = 1))
            val req2 = fixture.request(997, CounterInput(id = testId(9962), delta = 2))
            val rec1 = assertIs<MutationReply.Recorded>(owner.execute(testPrincipal(), req1))
            val rec2 = assertIs<MutationReply.Recorded>(owner.execute(testPrincipal(), req2))
            val op1 = req1.operationId
            val op2 = req2.operationId
            fixture.database.useWriterConnection { connection ->
                requireDurableWriter(connection)
                // 1. Clean multi-entry legacy reuse succeeds and revalidates both pairs on batch exit.
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val loan = StockSqlLoan(owner, TEST_SCOPE, testId(998), connection, currentCoroutineContext())
                    val reader = RetainedOriginalReader(loan)
                    val out = reader.withLiteralRevalidationBatch {
                        val first1 = assertIs<RetainedOriginalV2.Legacy>(reader.read(op1)).evidence
                        val first2 = assertIs<RetainedOriginalV2.Legacy>(reader.read(op2)).evidence
                        assertSame(first1, assertIs<RetainedOriginalV2.Legacy>(reader.read(op1)).evidence)
                        assertSame(first2, assertIs<RetainedOriginalV2.Legacy>(reader.read(op2)).evidence)
                        assertSame(first1, assertIs<RetainedOriginalV2.Legacy>(reader.readSelectingVerifiedFrames(op1) { error("legacy has no v2 frames") }).evidence)
                        listOf(first1.result, first2.result)
                    }
                    assertEquals(listOf(rec1.result, rec2.result), out)
                    loan.prepareNormalReturn()
                    loan.finishNow()
                }

                // 2. Single-entry & multi-entry tampering before batch exit fails closed (including precedence over domain refusal).
                for ((multiEntry, refuse) in listOf(false to false, false to true, true to false, true to true)) {
                    connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                        val loan = StockSqlLoan(owner, TEST_SCOPE, testId(999), connection, currentCoroutineContext())
                        val reader = RetainedOriginalReader(loan)
                        val refusal = IllegalArgumentException("synthetic legacy refusal")
                        val failure = assertFailsWith<IllegalStateException> {
                            reader.withLiteralRevalidationBatch {
                                val first1 = assertIs<RetainedOriginalV2.Legacy>(reader.read(op1)).evidence
                                val first2 = if (multiEntry) assertIs<RetainedOriginalV2.Legacy>(reader.read(op2)).evidence else null
                                assertSame(first1, assertIs<RetainedOriginalV2.Legacy>(reader.read(op1)).evidence)
                                if (first2 != null) {
                                    assertSame(first2, assertIs<RetainedOriginalV2.Legacy>(reader.read(op2)).evidence)
                                }
                                connection.usePrepared("DROP TRIGGER main.journal_envelope_immutable_update") { check(!it.step()) }
                                val targetOp = if (multiEntry) op2 else op1
                                val changed = byteArrayOf(127)
                                connection.usePrepared("UPDATE main.journal_envelope SET envelope=?,hash=? " +
                                    "WHERE scope=? AND operationId=?") {
                                    it.bindBlob(1, changed)
                                    it.bindText(2, sha256(changed).value)
                                    it.bindText(3, scope)
                                    it.bindText(4, targetOp.value)
                                    check(!it.step())
                                }
                                if (refuse) throw refusal
                            }
                        }
                        assertEquals("Stock v2 storage unavailable", failure.message)
                        assertEquals(if (refuse) listOf(refusal) else emptyList(), failure.suppressedExceptions)
                        assertFailsWith<IllegalStateException> { loan.requireBody() }
                        rollback(Unit)
                    }
                }
            }
        } finally { fixture.close() }
    }
}
