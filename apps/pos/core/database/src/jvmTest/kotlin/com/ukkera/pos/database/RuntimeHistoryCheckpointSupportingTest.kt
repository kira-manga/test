package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryCheckpointCommitmentV3
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.ProtectedLocalStorageFormat
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Supporting codec checks. These fixtures are DATA, not native admission or recovery. */
class RuntimeHistoryCheckpointSupportingTest {
    private val checkpoint = RuntimeHistoryStateCheckpoint(mark('a'), 7, mark('b'))
    private val payload = byteArrayOf(1, 2, 3)

    @Test fun authenticatesCheckpointWithoutOpeningBodyAndCanStillVerifyFullBody() {
        val header = eventHeader(checkpoint)
        val (row, head) = seal(header)
        val stored = RuntimeHistoryCodecV2.decodeHeader(row.header)

        assertEquals(checkpoint, RuntimeHistoryCodecV2.authenticateCheckpoint(row, head))
        val root = NativeHistoryCheckpointCommitmentV3.requirePinnedRoot(
            head.historyDigest, row.header, row.encodedBytes, row.changeCount, row.chunkCount)
        assertEquals(checkpoint, RuntimeHistoryStateCheckpoint(root.digest, root.byteLength, root.profile))
        val replay = stream(stored, payload)
        assertEquals(row.encodedBytes, replay.encodedBytes)
        assertEquals(head.historyDigest, replay.digest)
    }

    @Test fun rejectsTamperedCheckpointWitnessEvenWithUnchangedSqlDigest() {
        val (row, head) = seal(eventHeader(checkpoint))
        val stored = RuntimeHistoryCodecV2.decodeHeader(row.header)
        for (altered in listOf(stored.copy(checkpoint = checkpoint.copy(root = mark('c'))),
            stored.copy(checkpoint = checkpoint.copy(rootBytes = 8)),
            stored.copy(checkpoint = checkpoint.copy(profile = mark('d'))), stored.copy(bodyDigest = mark('e')))) {
            val forged = row.copy(header = RuntimeHistoryCodecV2.encodeHeader(altered))
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { RuntimeHistoryCodecV2.authenticateCheckpoint(forged, head) }
            assertFailsWith<IllegalArgumentException> {
                NativeHistoryCheckpointCommitmentV3.requirePinnedRoot(
                    head.historyDigest, forged.header, row.encodedBytes, row.changeCount, row.chunkCount)
            }
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryCodecV2.authenticateCheckpoint(row.copy(encodedBytes = row.encodedBytes + 1), head)
        }
    }

    @Test fun fullReplayRejectsChangedChunkEvenWithItsOwnNewDigest() {
        val (row, _) = seal(eventHeader(checkpoint))
        val stored = RuntimeHistoryCodecV2.decodeHeader(row.header)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { stream(stored, byteArrayOf(1, 2, 4)) }
    }

    @Test fun refusesAnotherSettledCutAndOnlyAssertsARealCheckpoint() {
        val (row, head) = seal(eventHeader(checkpoint))
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryCodecV2.authenticateCheckpoint(row, head.copy(commandSequence = head.commandSequence + 1))
        }
        val (legacy, legacyHead) = seal(eventHeader(null))
        val stored = RuntimeHistoryCodecV2.decodeHeader(legacy.header)
        assertEquals(legacyHead.historyDigest, stream(stored, payload).digest)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { RuntimeHistoryCodecV2.authenticateCheckpoint(legacy, legacyHead) }
    }

    @Test fun protectedMembershipCountsFollowPresenceAcrossSettlementCuts(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val accounts = RuntimeHistoryTableV2.ACCOUNT
        val devices = RuntimeHistoryTableV2.ADMISSION

        suspend fun capture(writer: RuntimeHistoryStateWriter, before: NativeHistoryPhysicalRowV2?,
            after: NativeHistoryPhysicalRowV2?) {
            writer.capture(RuntimeHistoryRowCodecV2.key(after ?: checkNotNull(before)), before, after,
                before?.let(RuntimeHistoryRowCodecV2::rowDigest), after?.let(RuntimeHistoryRowCodecV2::rowDigest))
        }

        val first = protectedAuthRow(accounts, scope, id(4), 0L, id(9), 1, 1L)
        val nextRevision = protectedAuthRow(accounts, scope, id(4), 1L, id(9), 2, 1L)
        val other = protectedAuthRow(accounts, scope, id(5), 0L, id(9), 3, 2L)
        val device = protectedAuthRow(devices, scope, id(6), 0L, id(9), 4, 1L)
        val installation = RuntimeHistoryStateWriter(nodes, null, scope, 1L)
        capture(installation, null, first)
        capture(installation, null, device)
        val installed = installation.finish()
        val originalRoot = RuntimeHistoryStateValues.requireRoot(installed)
        assertEquals(1L, RuntimeHistoryStateValues.protectedMemberCount(originalRoot, nodes, accounts))
        assertEquals(1L, RuntimeHistoryStateValues.protectedMemberCount(originalRoot, nodes, devices))

        val writer = RuntimeHistoryStateWriter(nodes, installed, scope, 2L)
        capture(writer, first, nextRevision)
        capture(writer, null, other)
        capture(writer, device, null)
        val root = RuntimeHistoryStateValues.requireRoot(writer.finish())
        assertEquals(2L, RuntimeHistoryStateValues.protectedMemberCount(root, nodes, accounts))
        assertEquals(0L, RuntimeHistoryStateValues.protectedMemberCount(root, nodes, devices))
    }

    /** NON-INDEPENDENT test of the bounded SQL point reader using a disposable Room transaction. */
    @Test fun protectedPointGroupRereadsChangedOrMissingNodes(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val table = RuntimeHistoryTableV2.ACCOUNT
        val commitments = (4..6).map { index ->
            val actor = id(index)
            val row = if (index == 6) null else protectedAuthRow(table, scope, actor, 0L, id(9), index, index.toLong())
            val key = RuntimeHistoryStateValues.protectedAuthPhysicalKey(table, scope, actor)
            try { RuntimeHistoryStateValues.physicalRowCommitment(table, key, row) }
            finally { key.fill(0); row?.clear() }
        }
        val entries = commitments.mapNotNull { commitment ->
            commitment.digest?.let { RuntimeStateTreeEntryV1.of(commitment.key, it.value.encodeToByteArray()) }
        }
        val db = buildControlledMasterRoomFixture(
            Room.inMemoryDatabaseBuilder<MasterRoomDatabase>(MasterRoomConstructor::initialize),
        )
        val proofs = RuntimeStateTreeCodecV1.PointBranchProofs()
        try {
            db.useWriterConnection { connection ->
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val nodes = RoomRuntimeHistoryStateNodes(connection, proofs)
                    val root = nodes.applyMutations(RuntimeStateTreeRootV1.EMPTY, entries.map {
                        RuntimeStateTreeMutationV1.Put.insert(it.key, it.copyValue())
                    }).newRoot
                    RuntimeHistoryStateValues.requireProtectedPhysicalRows(root, nodes, commitments)
                    val added = RuntimeStateTreeEntryV1.of(commitments.last().key, byteArrayOf(4))
                    val insert = listOf(RuntimeStateTreeMutationV1.Put.insert(added.key, added.copyValue()))
                    val branch = checkNotNull(nodes.readLocatedNode(checkNotNull(root.nodeRefOrNull()), null, -1))
                    val changed = branch.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
                    suspend fun replaceRoot(bytes: ByteArray) {
                        connection.usePrepared("UPDATE runtime_history_state_node_v1 SET bytes=? WHERE digest=?") {
                            it.bindBlob(1, bytes)
                            it.bindText(2, root.digest.value)
                            check(!it.step())
                        }
                    }
                    replaceRoot(changed)
                    val corrupt = assertFailsWith<RuntimeStateTreeRejectedV1> {
                        RuntimeHistoryStateValues.requireProtectedPhysicalRows(root, nodes, commitments.reversed())
                    }
                    assertEquals(RuntimeStateTreeFailureV1.CORRUPT_NODE, corrupt.failure)
                    val corruptWrite = assertFailsWith<RuntimeStateTreeRejectedV1> { nodes.applyMutations(root, insert) }
                    assertEquals(RuntimeStateTreeFailureV1.CORRUPT_NODE, corruptWrite.failure)
                    replaceRoot(branch)
                    val second = entries[1]
                    val secondNode = RuntimeStateTreeCodecV1.encodeLeaf(second.key, second.copyValue())
                    val address = connection.usePrepared(
                        "DELETE FROM runtime_history_state_node_v1 WHERE digest=? RETURNING location",
                    ) {
                        it.bindText(1, secondNode.digest.value)
                        check(it.step())
                        it.getBlob(0).also { _ -> check(!it.step()) }
                    }
                    val missing = assertFailsWith<RuntimeStateTreeRejectedV1> {
                        RuntimeHistoryStateValues.requireProtectedPhysicalRows(root, nodes, commitments)
                    }
                    assertEquals(RuntimeStateTreeFailureV1.MISSING_NODE, missing.failure)
                    val update = listOf(RuntimeStateTreeMutationV1.Put.update(
                        second.key, second.copyValue(), byteArrayOf(5),
                    ))
                    val missingWrite = assertFailsWith<RuntimeStateTreeRejectedV1> { nodes.applyMutations(root, update) }
                    assertEquals(RuntimeStateTreeFailureV1.MISSING_NODE, missingWrite.failure)
                    connection.usePrepared("INSERT INTO runtime_history_state_node_v1(location,digest,bytes) VALUES(?,?,?)") {
                        it.bindBlob(1, address)
                        it.bindText(2, secondNode.digest.value)
                        it.bindBlob(3, secondNode.copyBytes())
                        check(!it.step())
                    }
                    val expected = RuntimeStateTreeV1.build(entries + added, MemoryTreeNodeStore()).root
                    assertEquals(expected, nodes.applyMutations(root, insert).newRoot)
                }
            }
        } finally {
            proofs.clear()
            db.close()
        }
    }

    /** NON-INDEPENDENT storage check for stable rows, subtree moves and canonical reclamation. */
    @Test fun sqliteNodeLocationsSurviveRewritesSplitsAndCollapse(): Unit = runBlocking {
        val db = buildControlledMasterRoomFixture(
            Room.inMemoryDatabaseBuilder<MasterRoomDatabase>(MasterRoomConstructor::initialize),
        )
        val entries = (1..20).map { index ->
            RuntimeStateTreeEntryV1.of(RuntimeStateTreeKeyV1.of(byteArrayOf(0x50, index.toByte())), byteArrayOf(index.toByte()))
        }
        val outside = RuntimeStateTreeKeyV1.of(byteArrayOf(0x20, 0x01))
        val extra = byteArrayOf(7)
        try {
            db.useWriterConnection { connection ->
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    val nodes = RoomRuntimeHistoryStateNodes(connection)
                    suspend fun rootRow() = connection.usePrepared(
                        "SELECT rowid FROM runtime_history_state_node_v1 WHERE location=X'00'",
                    ) { statement ->
                        check(statement.step())
                        statement.getLong(0).also { _ -> check(!statement.step()) }
                    }
                    val initial = nodes.applyMutations(RuntimeStateTreeRootV1.EMPTY, entries.map {
                        RuntimeStateTreeMutationV1.Put.insert(it.key, it.copyValue())
                    }).newRoot
                    val initialRow = rootRow()
                    val duplicate = entries.first()
                    assertFailsWith<RuntimeStateTreeRejectedV1> {
                        nodes.applyMutations(initial, listOf(RuntimeStateTreeMutationV1.Put.insert(outside, extra),
                            RuntimeStateTreeMutationV1.Put.insert(duplicate.key, extra)))
                    }
                    assertEquals(RuntimeStateTreePointResultV1.Absent, nodes.readPoint(initial, outside))
                    val split = nodes.applyMutations(initial,
                        listOf(RuntimeStateTreeMutationV1.Put.insert(outside, extra))).newRoot
                    assertEquals(initialRow, rootRow())
                    assertEquals(RuntimeStateTreePointResultV1.Present(RuntimeStateTreeEntryV1.of(outside, extra)),
                        nodes.readPoint(split, outside))
                    for (entry in entries) {
                        assertEquals(RuntimeStateTreePointResultV1.Present(entry), nodes.readPoint(split, entry.key))
                    }
                    val collapsed = nodes.applyMutations(split,
                        listOf(RuntimeStateTreeMutationV1.Delete.of(outside, extra))).newRoot
                    assertEquals(initial, collapsed)
                    assertEquals(initialRow, rootRow())
                    val retained = entries.takeLast(2)
                    val remaining = nodes.applyMutations(collapsed, entries.dropLast(2).map {
                        RuntimeStateTreeMutationV1.Delete.of(it.key, it.copyValue())
                    }).newRoot
                    val expected = RuntimeStateTreeV1.build(retained, MemoryTreeNodeStore())
                    assertEquals(expected.root, remaining)
                    for (entry in retained) {
                        assertEquals(RuntimeStateTreePointResultV1.Present(entry), nodes.readPoint(remaining, entry.key))
                    }
                    connection.usePrepared("SELECT count(*) FROM runtime_history_state_node_v1") {
                        check(it.step())
                        assertEquals(expected.nodesWritten.toLong(), it.getLong(0))
                    }
                }
            }
        } finally {
            db.close()
        }
    }

    @Test fun receiptClassifierCommitmentRequiresOneProfileAcrossAllPriorInserts(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val profile = mark('a')
        fun root(checkpoint: RuntimeHistoryStateCheckpoint) = RuntimeHistoryStateValues.requireRoot(checkpoint)

        val installation = RuntimeHistoryStateWriter(nodes, null, scope, 1L)
        val account = protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, id(11), 0L, id(12), 1, 1L)
        applyProtectedAuthRow(installation, RuntimeHistoryTableV2.ACCOUNT, 1L, 0, null, null, account)
        val install = installation.finish()
        assertEquals(null, RuntimeHistoryStateValues.receiptClassifierProfile(root(install), nodes))
        RuntimeHistoryStateValues.requireEmptyReceiptEvents(root(install), nodes)

        val sale = id(5)
        val first = RuntimeHistoryStateWriter(nodes, install, scope, 2L)
        applyReceiptEvent(first, scope, sale, id(6), 2L, 1L, profile)
        val afterFirst = first.finish()
        assertEquals(profile, RuntimeHistoryStateValues.receiptClassifierProfile(root(afterFirst), nodes))

        val same = RuntimeHistoryStateWriter(nodes, afterFirst, scope, 3L)
        applyReceiptEvent(same, scope, sale, id(7), 3L, 2L, profile)
        val afterSame = same.finish()
        assertEquals(profile, RuntimeHistoryStateValues.receiptClassifierProfile(root(afterSame), nodes))

        val mixed = RuntimeHistoryStateWriter(nodes, afterSame, scope, 4L)
        applyReceiptEvent(mixed, scope, sale, id(8), 4L, 3L, mark('b'))
        val afterMixed = mixed.finish()
        assertEquals(null, RuntimeHistoryStateValues.receiptClassifierProfile(root(afterMixed), nodes))

        val later = RuntimeHistoryStateWriter(nodes, afterMixed, scope, 5L)
        applyReceiptEvent(later, scope, sale, id(9), 5L, 4L, profile)
        val afterLater = root(later.finish())
        assertEquals(null, RuntimeHistoryStateValues.receiptClassifierProfile(afterLater, nodes))
        assertEquals(4, RuntimeHistoryStateValues.readReceiptEvents(afterLater, nodes, sale).size)
    }

    @Test fun retainedOriginalPresenceRejectsMissingAndSubstitutedPairs(): Unit = runBlocking {
        // Supporting checkpoint DATA only. The native frame and literal readers have their own checks.
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val writer = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 2L)
        val operationId = OperationId(id(20).value)
        val absentId = OperationId(id(21).value)
        val header = eventHeader(null)
        writer.recordCommand(DomainId(operationId.value), header)
        val state = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(writer.finish()), nodes) {}
        val operation = OperationRow(scope.storageKey(), operationId.value, id(8).value, "checkout", 1,
            mark('a').value, "committed", payload, sha256(payload).value, header.commandSequence, header.commandEpoch,
            "2026-08-01T08:00:00Z", id(9).value, 1L)
        val journal = JournalRow(scope.storageKey(), header.commandSequence, operationId.value, id(7).value,
            header.commandEpoch, mark('b').value, header.commandDigest.value, payload)

        state.requireRetainedOriginal(operationId, operation, journal)
        state.requireRetainedOriginal(absentId, null, null)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> { state.requireRetainedOriginal(operationId, null, null) }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            state.requireRetainedOriginal(absentId, operation.copy(operationId = absentId.value),
                journal.copy(operationId = absentId.value))
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            state.requireRetainedOriginal(operationId, operation, journal.copy(hash = mark('c').value))
        }
    }

    @Test fun currentCheckpointPagesVerifyExactEndAndClaimOwner(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val writer = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val kind = "test.aggregate"
        val first = AggregateKey(kind, id(10))
        val second = AggregateKey(kind, id(11))
        val claim = ClaimKey("test.claim", "selected/1")
        val owner = id(20)
        val rows = listOf(
            aggregateRow(scope, kind, first.id, 1L, "test.aggregate/v1", payload, sha256(payload), 1L),
            aggregateRow(scope, kind, second.id, 1L, "test.aggregate/v1", payload, sha256(payload), 2L),
            claimRow(scope, claim.key, owner, 1L),
            claimRow(scope, "unrelated/1", id(21), 2L),
        )
        for (row in rows) {
            writer.capture(RuntimeHistoryRowCodecV2.key(row), null, row, null, RuntimeHistoryRowCodecV2.rowDigest(row))
        }
        val state = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(writer.finish()), nodes) {}
        state.requireAggregateKeys(kind, null, 1, AggregateKeyPage(listOf(first), first.id))
        state.requireAggregateKeys(kind, first.id, 1, AggregateKeyPage(listOf(second), null))
        state.requireAggregateKeys(kind, second.id, 1, AggregateKeyPage(emptyList(), null))
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            state.requireAggregateKeys(kind, null, 1, AggregateKeyPage(listOf(first), null))
        }
        state.requireClaimKeys(claim.namespace, "selected/", null, 1, ClaimKeyPage(listOf(ClaimKeyEntry(claim, owner)), null))
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            state.requireClaimKeys(claim.namespace, "selected/", null, 1,
                ClaimKeyPage(listOf(ClaimKeyEntry(claim, id(21))), null))
        }
    }

    @Test fun verifyRetainedOriginalChecksBothNamespacesAndRejectsForgedAbsencePresenceOrDrift(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val writer = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 2L)
        val operationId = OperationId(id(22).value)
        val absentId = OperationId(id(23).value)
        val header = eventHeader(null)
        val journalPhysical = journalPhysicalRow(scope, header, operationId)
        writer.capture(
            key = RuntimeHistoryRowCodecV2.key(journalPhysical),
            beforeRow = null,
            afterRow = journalPhysical,
            beforeDigest = null,
            afterDigest = RuntimeHistoryRowCodecV2.rowDigest(journalPhysical),
        )
        writer.recordCommand(DomainId(operationId.value), header)
        val root = RuntimeHistoryStateValues.requireRoot(writer.finish())

        val evidence = RetainedCommandEvidence(
            scope = scope,
            operationId = operationId,
            originalActorId = id(8),
            command = CommandKey("checkout", 1),
            assignmentId = id(7),
            authorityEpoch = Revision(header.commandEpoch),
            sequence = com.ukkera.pos.types.JournalSequence(header.commandSequence),
            recordedAt = com.ukkera.pos.types.UtcInstant.parseCanonical("2026-08-01T08:00:00Z"),
            authenticationId = id(9),
            policyRevision = Revision(1),
            semanticDigest = mark('a'),
            code = "committed",
            normalized = StoredBytes(payload),
            result = StoredBytes(payload),
            resultHash = sha256(payload),
            previousJournalHash = mark('b'),
            journalHash = header.commandDigest,
            aggregateWrites = emptyList(),
            claimChanges = emptyList(),
            jobs = emptyList(),
        )
        val legacy = RetainedOriginalV2.Legacy(evidence)

        // Exact present pair and exact both-absent check pass.
        RuntimeHistoryStateValues.verifyRetainedOriginal(root, nodes, scope, 2L, operationId, legacy)
        RuntimeHistoryStateValues.verifyRetainedOriginal(root, nodes, scope, 2L, absentId, null)

        // Deleted pair (root Present, SQLite both-absent) fails closed.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(root, nodes, scope, 2L, operationId, null)
        }
        // Forged pair (root Absent, SQLite Present) fails closed.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(
                root, nodes, scope, 2L, absentId,
                RetainedOriginalV2.Legacy(
                    RetainedCommandEvidence(
                        scope, absentId, evidence.originalActorId, evidence.command, evidence.assignmentId,
                        evidence.authorityEpoch, evidence.sequence, evidence.recordedAt, evidence.authenticationId,
                        evidence.policyRevision, evidence.semanticDigest, evidence.code, evidence.normalized,
                        evidence.result, evidence.resultHash, evidence.previousJournalHash, evidence.journalHash,
                        emptyList(), emptyList(), emptyList(),
                    ),
                ),
            )
        }
        // Mismatched journalHash, epoch, sequence, scope, or maxHistorySequence fails closed.
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(
                root, nodes, scope, 2L, operationId,
                RetainedOriginalV2.Legacy(
                    RetainedCommandEvidence(
                        scope, operationId, evidence.originalActorId, evidence.command, evidence.assignmentId,
                        evidence.authorityEpoch, evidence.sequence, evidence.recordedAt, evidence.authenticationId,
                        evidence.policyRevision, evidence.semanticDigest, evidence.code, evidence.normalized,
                        evidence.result, evidence.resultHash, evidence.previousJournalHash, mark('f'),
                        emptyList(), emptyList(), emptyList(),
                    ),
                ),
            )
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(root, nodes, scope, 1L, operationId, legacy)
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(
                root, nodes, BranchScope(id(1), id(2), id(99)), 2L, operationId, legacy,
            )
        }

        // One-sided RETAINED_ORIGINAL without JOURNAL_OPERATION fails closed for both present and absent.
        val originalOnlyNodes = MemoryTreeNodeStore()
        val originalOnlyWriter = RuntimeHistoryStateWriter(originalOnlyNodes, null, scope, sequence = 2L)
        originalOnlyWriter.recordCommand(DomainId(operationId.value), header)
        val originalOnlyRoot = RuntimeHistoryStateValues.requireRoot(originalOnlyWriter.finish())
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(originalOnlyRoot, originalOnlyNodes, scope, 2L, operationId, legacy)
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(originalOnlyRoot, originalOnlyNodes, scope, 2L, operationId, null)
        }

        // One-sided JOURNAL_OPERATION without RETAINED_ORIGINAL fails closed for both present and absent.
        val journalOnlyNodes = MemoryTreeNodeStore()
        val journalOnlyWriter = RuntimeHistoryStateWriter(journalOnlyNodes, null, scope, sequence = 2L)
        journalOnlyWriter.capture(
            key = RuntimeHistoryRowCodecV2.key(journalPhysical),
            beforeRow = null,
            afterRow = journalPhysical,
            beforeDigest = null,
            afterDigest = RuntimeHistoryRowCodecV2.rowDigest(journalPhysical),
        )
        val journalOnlyRoot = RuntimeHistoryStateValues.requireRoot(journalOnlyWriter.finish())
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(journalOnlyRoot, journalOnlyNodes, scope, 2L, operationId, legacy)
        }
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.verifyRetainedOriginal(journalOnlyRoot, journalOnlyNodes, scope, 2L, operationId, null)
        }
    }

    @Test fun rowTipAncestryVerifiesAbsentLiveTombstoneRepeatedWritesAndBatchFlush(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val writer1 = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        var ordinal = 0

        // Same-transaction INSERT -> DELETE (tombstone) -> INSERT (resurrection) before flush.
        val row0a = claimRow(scope, "k-0", id(10), rowId = 1L)
        val tip0a = applyClaimTip(writer1, sequence = 1L, ordinal = ordinal++, prior = null, before = null, after = row0a)
        val tip0b = applyClaimTip(writer1, sequence = 1L, ordinal = ordinal++, prior = tip0a, before = row0a, after = null)
        val row0c = claimRow(scope, "k-0", id(11), rowId = 2L)
        val tip0c = applyClaimTip(writer1, sequence = 1L, ordinal = ordinal++, prior = tip0b, before = null, after = row0c)

        // Insert > 128 distinct keys so BATCH_ROWS=128 flushes mid-transaction, then delete k-1.
        var tip1a: RuntimeHistoryRowTipRowV2? = null
        var row1a: NativeHistoryPhysicalRowV2? = null
        for (index in 1..135) {
            val row = claimRow(scope, "k-$index", id(20 + index), rowId = 100L + index)
            val tip = applyClaimTip(writer1, sequence = 1L, ordinal = ordinal++, prior = null, before = null, after = row)
            if (index == 1) {
                row1a = row
                tip1a = tip
            }
        }
        // Repeated write to k-0 AFTER the 128-key flush boundary, plus tombstone on k-1.
        val row0d = claimRow(scope, "k-0", id(12), rowId = 2L)
        val tip0d = applyClaimTip(writer1, sequence = 1L, ordinal = ordinal++, prior = tip0c, before = row0c, after = row0d)
        val tip1b = applyClaimTip(writer1, sequence = 1L, ordinal = ordinal++, prior = checkNotNull(tip1a), before = checkNotNull(row1a), after = null)
        val cp1 = writer1.finish()

        val state1 = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(cp1), nodes) {}
        val key0 = RuntimeHistoryRowCodecV2.key(row0d)
        val key1 = RuntimeHistoryRowCodecV2.key(checkNotNull(row1a))
        val absentKey = RuntimeHistoryRowCodecV2.key(claimRow(scope, "k-999", id(99), rowId = 999L))
        state1.requireRowTip(RuntimeHistoryTableV2.CLAIM, key0, tip0d)
        state1.requireRowTip(RuntimeHistoryTableV2.CLAIM, key1, tip1b)
        state1.requireRowTip(RuntimeHistoryTableV2.CLAIM, absentKey, null)

        // Second transaction: delete live k-0 and resurrect tombstoned k-1 against cp1.
        val writer2 = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        val tip0e = applyClaimTip(writer2, sequence = 2L, ordinal = 0, prior = tip0d, before = row0d, after = null)
        val row1c = claimRow(scope, "k-1", id(500), rowId = 500L)
        val tip1c = applyClaimTip(writer2, sequence = 2L, ordinal = 1, prior = tip1b, before = null, after = row1c)
        val cp2 = writer2.finish()

        val state2 = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(cp2), nodes) {}
        state2.requireRowTip(RuntimeHistoryTableV2.CLAIM, key0, tip0e)
        state2.requireRowTip(RuntimeHistoryTableV2.CLAIM, key1, tip1c)
    }

    @Test fun rowTipAncestryRejectsTamperedPriorAbsentTombstoneAndMismatchedMetadata(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val writer1 = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val row0 = claimRow(scope, "k-0", id(10), rowId = 1L)
        val tip0 = applyClaimTip(writer1, sequence = 1L, ordinal = 0, prior = null, before = null, after = row0)
        val row1 = claimRow(scope, "k-1", id(11), rowId = 2L)
        val tip1a = applyClaimTip(writer1, sequence = 1L, ordinal = 1, prior = null, before = null, after = row1)
        val tip1Tomb = applyClaimTip(writer1, sequence = 1L, ordinal = 2, prior = tip1a, before = row1, after = null)
        val cp1 = writer1.finish()

        // 1. Forged absent prior on tombstoned k-1 must fail EXPECTED_BEFORE_MISMATCH.
        val forgedAbsentWriter = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        val row1Resurrect = claimRow(scope, "k-1", id(12), rowId = 3L)
        applyClaimTip(forgedAbsentWriter, sequence = 2L, ordinal = 0, prior = null, before = null, after = row1Resurrect)
        assertEquals(
            RuntimeStateTreeFailureV1.EXPECTED_BEFORE_MISMATCH,
            assertFailsWith<RuntimeStateTreeRejectedV1> { forgedAbsentWriter.finish() }.failure,
        )

        // 2. Forged tombstone prior on never-created key must fail EXPECTED_BEFORE_MISMATCH.
        val forgedTombWriter = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        val rowAbsent = claimRow(scope, "k-missing", id(13), rowId = 4L)
        val absentKey = RuntimeHistoryRowCodecV2.key(rowAbsent)
        val forgedTombPrior = RuntimeHistoryRowTipRowV2(RuntimeHistoryTableV2.CLAIM.tag, absentKey, 1L, 1L, 0, 1, null, null)
        applyClaimTip(forgedTombWriter, sequence = 2L, ordinal = 0, prior = forgedTombPrior, before = null, after = rowAbsent)
        assertEquals(
            RuntimeStateTreeFailureV1.EXPECTED_BEFORE_MISMATCH,
            assertFailsWith<RuntimeStateTreeRejectedV1> { forgedTombWriter.finish() }.failure,
        )

        // 3. Tampered prior metadata (ordinal / targetRowId) must fail EXPECTED_BEFORE_MISMATCH.
        val row0Next = claimRow(scope, "k-0", id(14), rowId = 1L)
        for (tamperedPrior in listOf(
            tip0.copy(ordinal = 7),
            tip0.copy(targetRowId = 999L),
            tip0.copy(version = 9L),
        )) {
            val badPriorWriter = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
            applyClaimTip(badPriorWriter, sequence = 2L, ordinal = 0, prior = tamperedPrior, before = row0, after = row0Next,
                beforeRowIdOverride = tamperedPrior.targetRowId)
            assertEquals(
                RuntimeStateTreeFailureV1.EXPECTED_BEFORE_MISMATCH,
                assertFailsWith<RuntimeStateTreeRejectedV1> { badPriorWriter.finish() }.failure,
            )
        }

        // 4. Mismatched afterDigest rejected before staging.
        val badDigestWriter = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        val key0 = RuntimeHistoryRowCodecV2.key(row0)
        val vBad = RuntimeHistoryRowVersionRowV2(2L, 0, RuntimeHistoryTableV2.CLAIM.tag, key0, tip0.version + 1L,
            tip0.sequence, tip0.ordinal, tip0.version, RuntimeHistoryMutationKindV2.UPDATE.tag,
            tip0.targetRowId, tip0.rowDigest, row0Next.rowId, mark('f').value, RuntimeHistoryAfterKindV2.IMAGE.tag, 0L, 16)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            badDigestWriter.recordTip(RuntimeHistoryTableV2.CLAIM, key0, tip0, vBad, row0Next, mark('f'))
        }

        // 5. Mid-transaction continuity break (stale prior repeated before flush) rejected immediately by recordTip.
        val brokenContinuityWriter = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        val row0Step1 = claimRow(scope, "k-0", id(15), rowId = 1L)
        val row0Step2 = claimRow(scope, "k-0", id(16), rowId = 1L)
        applyClaimTip(brokenContinuityWriter, sequence = 2L, ordinal = 0, prior = tip0, before = row0, after = row0Step1)
        val step2Digest = RuntimeHistoryRowCodecV2.rowDigest(row0Step2)
        val vStale = RuntimeHistoryRowVersionRowV2(2L, 1, RuntimeHistoryTableV2.CLAIM.tag, key0, tip0.version + 1L,
            tip0.sequence, tip0.ordinal, tip0.version, RuntimeHistoryMutationKindV2.UPDATE.tag,
            tip0.targetRowId, tip0.rowDigest, row0Step2.rowId, step2Digest.value, RuntimeHistoryAfterKindV2.IMAGE.tag, 0L, 16)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            brokenContinuityWriter.recordTip(RuntimeHistoryTableV2.CLAIM, key0, tip0, vStale, row0Step2, step2Digest)
        }
        assertEquals(1, tip1Tomb.tombstone)
    }

    @Test fun receiptEventMembershipOrdersDeterministicallyAcrossSalesAndEnforcesCapacityCeiling(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val saleA = id(1000)
        val saleB = id(2000)
        val unknownSale = id(3000)

        // Scrambled UUID order across 64 events for saleA + 2 events for saleB.
        val saleAEventNums = (1..RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS).reversed().toList()
        val expectedSaleA = mutableListOf<RuntimeRetailCustomerReceiptEventLocator>()
        val expectedSaleB = mutableListOf<RuntimeRetailCustomerReceiptEventLocator>()

        var checkpoint: RuntimeHistoryStateCheckpoint? = null
        var sequence = 1L
        var rowId = 1L

        // Interleave saleB events in descending order with saleA's first batch.
        for (eventNum in listOf(9002, 9001)) {
            val writer = RuntimeHistoryStateWriter(nodes, checkpoint, scope, sequence = sequence)
            val locator = applyReceiptEvent(writer, scope, saleB, id(eventNum), sequence, rowId++)
            expectedSaleB.add(locator)
            checkpoint = writer.finish()
            sequence++
        }

        for (eventNum in saleAEventNums) {
            val writer = RuntimeHistoryStateWriter(nodes, checkpoint, scope, sequence = sequence)
            val locator = applyReceiptEvent(writer, scope, saleA, id(eventNum), sequence, rowId++)
            expectedSaleA.add(locator)
            checkpoint = writer.finish()
            sequence++
        }

        val state = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(checkNotNull(checkpoint)), nodes) {}
        assertEquals(expectedSaleA.sortedBy { it.key.id.value }, state.receiptEvents(saleA))
        assertEquals(expectedSaleB.sortedBy { it.key.id.value }, state.receiptEvents(saleB))
        assertEquals(emptyList(), state.receiptEvents(unknownSale))

        // 65th event for saleA must fail closed with CAPACITY before staging.
        // The native writer rolls back all provisional node changes on refusal.
        // Use an isolated store for the aborted write so the prior root stays live.
        val overflowWriter = RuntimeHistoryStateWriter(nodes.copy(), checkpoint, scope, sequence = sequence)
        val overflowId = id(9999)
        val overflowPayload = "receipt-overflow".encodeToByteArray()
        val overflowDigest = sha256(overflowPayload)
        val overflowRow = aggregateRow(scope, RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, overflowId,
            1L, RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA, overflowPayload, overflowDigest, rowId++)
        val overflowKey = RuntimeHistoryRowCodecV2.key(overflowRow)
        overflowWriter.capture(overflowKey, null, overflowRow, null, RuntimeHistoryRowCodecV2.rowDigest(overflowRow))
        val overflowDelta = RuntimeRetailCustomerReceiptMembershipDelta(
            saleA,
            RuntimeRetailCustomerReceiptEventLocator(
                AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, overflowId),
                Revision(1),
                RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA,
                overflowDigest,
            ),
        )
        assertEquals(
            RuntimeHistoryFormatFailureV2.CAPACITY,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> { overflowWriter.recordReceiptMembership(overflowDelta) }.failure,
        )

        // Independent saleB is unaffected by saleA hitting the 64-event ceiling.
        val saleBWriter = RuntimeHistoryStateWriter(nodes, checkpoint, scope, sequence = sequence)
        val thirdB = applyReceiptEvent(saleBWriter, scope, saleB, id(9000), sequence, rowId)
        val nextCheckpoint = saleBWriter.finish()
        val nextState = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(nextCheckpoint), nodes) {}
        assertEquals((expectedSaleB + thirdB).sortedBy { it.key.id.value }, nextState.receiptEvents(saleB))
        assertEquals(expectedSaleA.sortedBy { it.key.id.value }, nextState.receiptEvents(saleA))
    }

    @Test fun receiptEventMembershipRejectsMissingAggregateDuplicateEventAndTamperedTreeValues(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val saleA = id(1000)
        val saleB = id(2000)
        val event1 = id(101)
        val event2 = id(102)
        val payload1 = "receipt-1".encodeToByteArray()
        val digest1 = sha256(payload1)

        // 1. Missing AGGREGATE row in checkpoint rejected.
        val missingAggWriter = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val locator1 = RuntimeRetailCustomerReceiptEventLocator(
            AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, event1),
            Revision(1),
            RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA,
            digest1,
        )
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                missingAggWriter.recordReceiptMembership(RuntimeRetailCustomerReceiptMembershipDelta(saleA, locator1))
            }.failure,
        )

        // 2. Wrong kind / revision / schema on locator rejected before touching tree.
        for (badLocator in listOf(
            locator1.copy(key = AggregateKey("sales.customer-receipt.other", event1)),
            locator1.copy(revision = Revision(2)),
            locator1.copy(schema = "sales.customer-receipt.event/v2"),
        )) {
            assertEquals(
                RuntimeHistoryFormatFailureV2.MALFORMED,
                assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                    missingAggWriter.recordReceiptMembership(RuntimeRetailCustomerReceiptMembershipDelta(saleA, badLocator))
                }.failure,
            )
        }

        // 3. Mismatched AGGREGATE payload digest rejected.
        val badDigestWriter = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val row1 = aggregateRow(scope, RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, event1,
            1L, RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA, payload1, digest1, rowId = 1L)
        val key1 = RuntimeHistoryRowCodecV2.key(row1)
        badDigestWriter.capture(key1, null, row1, null, RuntimeHistoryRowCodecV2.rowDigest(row1))
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                badDigestWriter.recordReceiptMembership(
                    RuntimeRetailCustomerReceiptMembershipDelta(saleA, locator1.copy(digest = mark('f'))),
                )
            }.failure,
        )

        // Commit valid event1 for saleA.
        val validWriter = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val committed1 = applyReceiptEvent(validWriter, scope, saleA, event1, sequence = 1L, rowId = 1L)
        val cp1 = validWriter.finish()

        // 4. Duplicate (saleA, event1) rejected.
        val dupWriter = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                dupWriter.recordReceiptMembership(RuntimeRetailCustomerReceiptMembershipDelta(saleA, committed1))
            }.failure,
        )

        // 5. Tampered 0x1E tree value (mismatched saleId / eventId / trailing byte / wrong revision) fails closed.
        val root1 = RuntimeHistoryStateValues.requireRoot(cp1)
        val event1Key = RuntimeHistoryStateValues.receiptEventKey(saleA, event1)
        val validValue = RuntimeHistoryStateValues.receiptEventValue(saleA, committed1)
        val wrongSaleValue = RuntimeHistoryStateValues.receiptEventValue(saleB, committed1)
        val wrongEventValue = RuntimeHistoryStateValues.receiptEventValue(saleA, committed1.copy(
            key = AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, event2),
        ))
        val trailingByteValue = validValue + byteArrayOf(0)
        val wrongRevisionValue = HistoryBinaryWriterV2(256).let { out ->
            try {
                out.text("ukkera.runtime-history/receipt-event/v1", 64)
                out.id(saleA)
                out.id(event1)
                out.long(2L)
                out.text(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA, 96)
                out.digest(committed1.digest)
                out.finish()
            } finally { out.clear() }
        }
        for (tampered in listOf(wrongSaleValue, wrongEventValue, trailingByteValue, wrongRevisionValue)) {
            val tamperedNodes = nodes.copy()
            val tamperedRoot = RuntimeStateTreeV1.applyMutations(
                root1,
                listOf(RuntimeStateTreeMutationV1.Put.update(event1Key, validValue, tampered)),
                tamperedNodes,
            ).newRoot
            assertEquals(
                RuntimeHistoryFormatFailureV2.MALFORMED,
                assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                    RuntimeHistoryStateValues.readReceiptEvents(tamperedRoot, tamperedNodes, saleA)
                }.failure,
            )
        }

        // 6. Missing or corrupt tree node fails closed with RuntimeStateTreeRejectedV1.
        val missingRootNodes = MemoryTreeNodeStore()
        assertEquals(
            RuntimeStateTreeFailureV1.MISSING_NODE,
            assertFailsWith<RuntimeStateTreeRejectedV1> {
                RuntimeHistoryStateValues.readReceiptEvents(root1, missingRootNodes, saleA)
            }.failure,
        )
        val corruptNodes = nodes.copy()
        val rootDigest = root1.digest
        val originalRootBytes = checkNotNull(corruptNodes.readNode(rootDigest))
        originalRootBytes[0] = (originalRootBytes[0].toInt() xor 0xFF).toByte()
        corruptNodes.putNode(rootDigest, originalRootBytes)
        assertEquals(
            RuntimeStateTreeFailureV1.CORRUPT_NODE,
            assertFailsWith<RuntimeStateTreeRejectedV1> {
                RuntimeHistoryStateValues.readReceiptEvents(root1, corruptNodes, saleA)
            }.failure,
        )

        // 7. Forged 65th entry in 0x1E fails closed during readReceiptEvents with CAPACITY.
        val overfullNodes = MemoryTreeNodeStore()
        val forgedMutations = (1..(RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS + 1)).map { index ->
            val eventId = id(500 + index)
            val loc = RuntimeRetailCustomerReceiptEventLocator(
                AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, eventId),
                Revision(1),
                RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA,
                sha256("forged-$index".encodeToByteArray()),
            )
            RuntimeStateTreeMutationV1.Put.insert(
                RuntimeHistoryStateValues.receiptEventKey(saleA, eventId),
                RuntimeHistoryStateValues.receiptEventValue(saleA, loc),
            )
        }
        val overfullRoot = RuntimeStateTreeV1.applyMutations(
            RuntimeStateTreeRootV1.EMPTY,
            forgedMutations,
            overfullNodes,
        ).newRoot
        assertEquals(
            RuntimeStateTreeFailureV1.CAPACITY,
            assertFailsWith<RuntimeStateTreeRejectedV1> {
                RuntimeHistoryStateValues.readReceiptEvents(overfullRoot, overfullNodes, saleA)
            }.failure,
        )
    }

    @Test fun protectedAuthPhysicalRowVerificationAuthenticatesAllFourTablesAndProvedAbsence(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val actorId = id(101)
        val deviceId = id(201)
        val sessionId = id(301)
        val keyId = id(401)

        val account0 = protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, actorId, revision = 0L, keyId = keyId, seed = 1, rowId = 10L)
        val policy0 = protectedAuthRow(RuntimeHistoryTableV2.POLICY, scope, actorId, revision = 0L, keyId = keyId, seed = 2, rowId = 20L)
        val admission0 = protectedAuthRow(RuntimeHistoryTableV2.ADMISSION, scope, deviceId, revision = 0L, keyId = keyId, seed = 3, rowId = 30L)
        val access0 = protectedAuthRow(RuntimeHistoryTableV2.ACCESS, scope, sessionId, revision = 0L, keyId = keyId, seed = 4, rowId = 40L)

        val writer1 = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        var ordinal = 0
        val tipAcc0 = applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.ACCOUNT, 1L, ordinal++, null, null, account0)
        val tipPol0 = applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.POLICY, 1L, ordinal++, null, null, policy0)
        val tipAdm0 = applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.ADMISSION, 1L, ordinal++, null, null, admission0)
        applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.ACCESS, 1L, ordinal, null, null, access0)
        val cp1 = writer1.finish()

        val state1 = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(cp1), nodes) {}
        val accKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.ACCOUNT, scope, actorId)
        val polKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.POLICY, scope, actorId)
        val admKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.ADMISSION, scope, deviceId)
        val sesKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.ACCESS, scope, sessionId)

        state1.requirePhysicalRow(RuntimeHistoryTableV2.ACCOUNT, accKey, account0)
        state1.requirePhysicalRow(RuntimeHistoryTableV2.POLICY, polKey, policy0)
        state1.requirePhysicalRow(RuntimeHistoryTableV2.ADMISSION, admKey, admission0)
        state1.requirePhysicalRow(RuntimeHistoryTableV2.ACCESS, sesKey, access0)

        // Proved absence on all 4 protected auth tables for unknown IDs.
        for (table in listOf(
            RuntimeHistoryTableV2.ACCOUNT,
            RuntimeHistoryTableV2.POLICY,
            RuntimeHistoryTableV2.ADMISSION,
            RuntimeHistoryTableV2.ACCESS,
        )) {
            val missingKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(table, scope, id(9999))
            state1.requirePhysicalRow(table, missingKey, null)
        }

        // Advance account/policy/admission to revision 1 (e.g. revocation / policy update).
        val account1 = protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, actorId, revision = 1L, keyId = keyId, seed = 11, rowId = 10L)
        val policy1 = protectedAuthRow(RuntimeHistoryTableV2.POLICY, scope, actorId, revision = 1L, keyId = keyId, seed = 12, rowId = 20L)
        val admission1 = protectedAuthRow(RuntimeHistoryTableV2.ADMISSION, scope, deviceId, revision = 1L, keyId = keyId, seed = 13, rowId = 30L)
        val writer2 = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        applyProtectedAuthRow(writer2, RuntimeHistoryTableV2.ACCOUNT, 2L, 0, tipAcc0, account0, account1)
        applyProtectedAuthRow(writer2, RuntimeHistoryTableV2.POLICY, 2L, 1, tipPol0, policy0, policy1)
        applyProtectedAuthRow(writer2, RuntimeHistoryTableV2.ADMISSION, 2L, 2, tipAdm0, admission0, admission1)
        val cp2 = writer2.finish()

        val state2 = RuntimeHistoryCheckoutState(RuntimeHistoryStateValues.requireRoot(cp2), nodes) {}
        state2.requirePhysicalRow(RuntimeHistoryTableV2.ACCOUNT, accKey, account1)
        state2.requirePhysicalRow(RuntimeHistoryTableV2.POLICY, polKey, policy1)
        state2.requirePhysicalRow(RuntimeHistoryTableV2.ADMISSION, admKey, admission1)
        state2.requirePhysicalRow(RuntimeHistoryTableV2.ACCESS, sesKey, access0)
    }

    @Test fun protectedAuthPhysicalRowVerificationRejectsRollbackForgedAbsenceTamperedCellAndCorruptNodes(): Unit = runBlocking {
        val scope = BranchScope(id(1), id(2), id(3))
        val nodes = MemoryTreeNodeStore()
        val actorId = id(101)
        val deviceId = id(201)
        val sessionId = id(301)
        val keyId = id(401)

        val account0 = protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, actorId, revision = 0L, keyId = keyId, seed = 1, rowId = 10L)
        val policy0 = protectedAuthRow(RuntimeHistoryTableV2.POLICY, scope, actorId, revision = 0L, keyId = keyId, seed = 2, rowId = 20L)
        val admission0 = protectedAuthRow(RuntimeHistoryTableV2.ADMISSION, scope, deviceId, revision = 0L, keyId = keyId, seed = 3, rowId = 30L)
        val access0 = protectedAuthRow(RuntimeHistoryTableV2.ACCESS, scope, sessionId, revision = 0L, keyId = keyId, seed = 4, rowId = 40L)

        val writer1 = RuntimeHistoryStateWriter(nodes, null, scope, sequence = 1L)
        val tipAcc0 = applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.ACCOUNT, 1L, 0, null, null, account0)
        val tipPol0 = applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.POLICY, 1L, 1, null, null, policy0)
        val tipAdm0 = applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.ADMISSION, 1L, 2, null, null, admission0)
        applyProtectedAuthRow(writer1, RuntimeHistoryTableV2.ACCESS, 1L, 3, null, null, access0)
        val cp1 = writer1.finish()

        val account1 = protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, actorId, revision = 1L, keyId = keyId, seed = 21, rowId = 10L)
        val policy1 = protectedAuthRow(RuntimeHistoryTableV2.POLICY, scope, actorId, revision = 1L, keyId = keyId, seed = 22, rowId = 20L)
        val admission1 = protectedAuthRow(RuntimeHistoryTableV2.ADMISSION, scope, deviceId, revision = 1L, keyId = keyId, seed = 23, rowId = 30L)
        val writer2 = RuntimeHistoryStateWriter(nodes, cp1, scope, sequence = 2L)
        applyProtectedAuthRow(writer2, RuntimeHistoryTableV2.ACCOUNT, 2L, 0, tipAcc0, account0, account1)
        applyProtectedAuthRow(writer2, RuntimeHistoryTableV2.POLICY, 2L, 1, tipPol0, policy0, policy1)
        applyProtectedAuthRow(writer2, RuntimeHistoryTableV2.ADMISSION, 2L, 2, tipAdm0, admission0, admission1)
        val cp2 = writer2.finish()

        val root2 = RuntimeHistoryStateValues.requireRoot(cp2)
        val state2 = RuntimeHistoryCheckoutState(root2, nodes) {}
        val accKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.ACCOUNT, scope, actorId)
        val polKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.POLICY, scope, actorId)
        val admKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.ADMISSION, scope, deviceId)
        val sesKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.ACCESS, scope, sessionId)

        // 1. Rollback of account, policy, or admission to revision 0 must fail closed.
        for ((table, key, rolledBack) in listOf(
            Triple(RuntimeHistoryTableV2.ACCOUNT, accKey, account0),
            Triple(RuntimeHistoryTableV2.POLICY, polKey, policy0),
            Triple(RuntimeHistoryTableV2.ADMISSION, admKey, admission0),
        )) {
            assertEquals(
                RuntimeHistoryFormatFailureV2.MALFORMED,
                assertFailsWith<RuntimeHistoryFormatRejectedV2> { state2.requirePhysicalRow(table, key, rolledBack) }.failure,
            )
        }

        // 2. Forged absence for any committed protected auth row must fail closed.
        for ((table, key) in listOf(
            RuntimeHistoryTableV2.ACCOUNT to accKey,
            RuntimeHistoryTableV2.POLICY to polKey,
            RuntimeHistoryTableV2.ADMISSION to admKey,
            RuntimeHistoryTableV2.ACCESS to sesKey,
        )) {
            assertEquals(
                RuntimeHistoryFormatFailureV2.MALFORMED,
                assertFailsWith<RuntimeHistoryFormatRejectedV2> { state2.requirePhysicalRow(table, key, null) }.failure,
            )
        }

        // 3. Rogue present row for an absent key must fail closed.
        val rogueAccess = protectedAuthRow(RuntimeHistoryTableV2.ACCESS, scope, id(9999), revision = 0L, keyId = keyId, seed = 99, rowId = 99L)
        val rogueKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.ACCESS, scope, id(9999))
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                state2.requirePhysicalRow(RuntimeHistoryTableV2.ACCESS, rogueKey, rogueAccess)
            }.failure,
        )

        // 4. Tampered rowId, ciphertext, nonce, or keyId must fail closed.
        for (tampered in listOf(
            protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, actorId, revision = 1L, keyId = keyId, seed = 21, rowId = 999L),
            protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, actorId, revision = 1L, keyId = keyId, seed = 22, rowId = 10L),
            protectedAuthRow(RuntimeHistoryTableV2.ACCOUNT, scope, actorId, revision = 1L, keyId = id(999), seed = 21, rowId = 10L),
        )) {
            assertEquals(
                RuntimeHistoryFormatFailureV2.MALFORMED,
                assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                    state2.requirePhysicalRow(RuntimeHistoryTableV2.ACCOUNT, accKey, tampered)
                }.failure,
            )
        }

        // 5. Missing and corrupt tree nodes fail closed with RuntimeStateTreeRejectedV1.
        assertEquals(
            RuntimeStateTreeFailureV1.MISSING_NODE,
            assertFailsWith<RuntimeStateTreeRejectedV1> {
                RuntimeHistoryStateValues.requirePhysicalRow(root2, MemoryTreeNodeStore(), RuntimeHistoryTableV2.ACCOUNT, accKey, account1)
            }.failure,
        )
        val corruptNodes = nodes.copy()
        val rootBytes = checkNotNull(corruptNodes.readNode(root2.digest))
        rootBytes[0] = (rootBytes[0].toInt() xor 0xFF).toByte()
        corruptNodes.putNode(root2.digest, rootBytes)
        assertEquals(
            RuntimeStateTreeFailureV1.CORRUPT_NODE,
            assertFailsWith<RuntimeStateTreeRejectedV1> {
                RuntimeHistoryStateValues.requirePhysicalRow(root2, corruptNodes, RuntimeHistoryTableV2.ACCOUNT, accKey, account1)
            }.failure,
        )

        // 6. Throttle lookups require the full key, including its dimension.
        assertEquals(
            RuntimeHistoryFormatFailureV2.MALFORMED,
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.THROTTLE, scope, actorId)
            }.failure,
        )
    }

    @Test
    fun protectedCheckpointKeysSeparateRecordTablesAndThrottleDimensions() {
        val scope = BranchScope(id(1), id(2), id(3))
        val actor = id(4)
        val accountThrottle = RuntimeHistoryStateValues.protectedAuthPhysicalKey(
            RuntimeHistoryTableV2.THROTTLE, scope, actor, "account",
        )
        val deviceThrottle = RuntimeHistoryStateValues.protectedAuthPhysicalKey(
            RuntimeHistoryTableV2.THROTTLE, scope, actor, "device:${id(5).value}",
        )
        val config = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.CONFIGURATION, scope, actor)
        val refresh = RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.REFRESH, scope, actor)
        assertEquals(4, listOf(accountThrottle, deviceThrottle, config, refresh)
            .map(RuntimeHistoryStateValues::physicalKey).toSet().size)
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeHistoryStateValues.protectedAuthPhysicalKey(RuntimeHistoryTableV2.CONFIGURATION, scope, actor, "account")
        }
    }

    private fun protectedAuthRow(
        table: RuntimeHistoryTableV2,
        scope: BranchScope,
        recordId: DomainId,
        revision: Long,
        keyId: DomainId,
        seed: Int,
        rowId: Long,
    ): NativeHistoryPhysicalRowV2 {
        val nonce = ByteArray(ProtectedLocalStorageFormat.NONCE_BYTES) { index -> ((seed + index) and 0xFF).toByte() }
        val ciphertext = ByteArray(ProtectedLocalStorageFormat.TAG_BYTES + 8) { index -> ((seed * 7 + index) and 0xFF).toByte() }
        return NativeHistoryPhysicalRowV2(
            table,
            rowId,
            listOf(
                NativeHistoryPhysicalCellV2.Text(scope.storageKey().encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Text(recordId.value.encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Integer(1L),
                NativeHistoryPhysicalCellV2.Integer(ProtectedLocalStorageFormat.FORMAT_VERSION.toLong()),
                NativeHistoryPhysicalCellV2.Text(ProtectedLocalStorageFormat.ALGORITHM.encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Integer(revision),
                NativeHistoryPhysicalCellV2.Text(keyId.value.encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Blob(nonce),
                NativeHistoryPhysicalCellV2.Blob(ciphertext),
            ),
        )
    }

    private suspend fun applyProtectedAuthRow(
        writer: RuntimeHistoryStateWriter,
        table: RuntimeHistoryTableV2,
        sequence: Long,
        ordinal: Int,
        prior: RuntimeHistoryRowTipRowV2?,
        before: NativeHistoryPhysicalRowV2?,
        after: NativeHistoryPhysicalRowV2,
    ): RuntimeHistoryRowTipRowV2 {
        val key = RuntimeHistoryRowCodecV2.key(after)
        val beforeDigest = before?.let(RuntimeHistoryRowCodecV2::rowDigest)
        val afterDigest = RuntimeHistoryRowCodecV2.rowDigest(after)
        val mutationKind = if (before == null) RuntimeHistoryMutationKindV2.INSERT.tag else RuntimeHistoryMutationKindV2.UPDATE.tag
        val afterKind = if (table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag
        val version = RuntimeHistoryRowVersionRowV2(
            sequence = sequence,
            ordinal = ordinal,
            tableTag = table.tag,
            key = key,
            version = (prior?.version ?: 0L) + 1L,
            previousSequence = prior?.sequence,
            previousOrdinal = prior?.ordinal,
            previousVersion = prior?.version,
            mutationKind = mutationKind,
            beforeRowId = before?.rowId,
            beforeDigest = beforeDigest?.value,
            afterRowId = after.rowId,
            afterDigest = afterDigest.value,
            afterKind = afterKind,
            imageOffset = if (table.immutable) null else 0L,
            imageBytes = if (table.immutable) null else 16,
        )
        writer.capture(key, before, after, beforeDigest, afterDigest)
        writer.recordVersion(version)
        writer.recordTip(table, key, prior, version, after, afterDigest)
        return RuntimeHistoryRowTipRowV2(
            tableTag = table.tag,
            key = key.copyOf(),
            version = version.version,
            sequence = sequence,
            ordinal = ordinal,
            tombstone = 0,
            targetRowId = after.rowId,
            rowDigest = afterDigest.value,
        )
    }

    private class MemoryTreeNodeStore : RuntimeStateTreeNodeStoreV1 {
        private val map = LinkedHashMap<PayloadDigest, ByteArray>()
        override suspend fun readNode(digest: PayloadDigest): ByteArray? = map[digest]?.copyOf()
        override suspend fun putNode(digest: PayloadDigest, bytes: ByteArray) { map[digest] = bytes.copyOf() }
        override suspend fun removeNode(digest: PayloadDigest) { map.remove(digest) }
        fun copy(): MemoryTreeNodeStore = MemoryTreeNodeStore().also { clone ->
            for ((digest, bytes) in map) clone.map[digest] = bytes.copyOf()
        }
    }

    private fun aggregateRow(
        scope: BranchScope,
        kind: String,
        id: DomainId,
        revision: Long,
        schema: String,
        payload: ByteArray,
        payloadHash: PayloadDigest,
        rowId: Long,
    ): NativeHistoryPhysicalRowV2 = NativeHistoryPhysicalRowV2(
        RuntimeHistoryTableV2.AGGREGATE,
        rowId,
        listOf(
            NativeHistoryPhysicalCellV2.Text(scope.storageKey().encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(kind.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(id.value.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Integer(revision),
            NativeHistoryPhysicalCellV2.Text(schema.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Blob(payload.copyOf()),
            NativeHistoryPhysicalCellV2.Text(payloadHash.value.encodeToByteArray()),
        ),
    )

    private suspend fun applyReceiptEvent(
        writer: RuntimeHistoryStateWriter,
        scope: BranchScope,
        saleId: DomainId,
        eventId: DomainId,
        sequence: Long,
        rowId: Long,
        classifierProfile: PayloadDigest? = null,
    ): RuntimeRetailCustomerReceiptEventLocator {
        val payload = "receipt-${saleId.value}-${eventId.value}".encodeToByteArray()
        val payloadHash = sha256(payload)
        val row = aggregateRow(
            scope = scope,
            kind = RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND,
            id = eventId,
            revision = 1L,
            schema = RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA,
            payload = payload,
            payloadHash = payloadHash,
            rowId = rowId,
        )
        val key = RuntimeHistoryRowCodecV2.key(row)
        val rowDigest = RuntimeHistoryRowCodecV2.rowDigest(row)
        val version = RuntimeHistoryRowVersionRowV2(
            sequence = sequence,
            ordinal = 0,
            tableTag = RuntimeHistoryTableV2.AGGREGATE.tag,
            key = key,
            version = 1L,
            previousSequence = null,
            previousOrdinal = null,
            previousVersion = null,
            mutationKind = RuntimeHistoryMutationKindV2.INSERT.tag,
            beforeRowId = null,
            beforeDigest = null,
            afterRowId = row.rowId,
            afterDigest = rowDigest.value,
            afterKind = RuntimeHistoryAfterKindV2.IMAGE.tag,
            imageOffset = 0L,
            imageBytes = 16,
        )
        writer.capture(key, null, row, null, rowDigest)
        writer.recordVersion(version)
        writer.recordTip(RuntimeHistoryTableV2.AGGREGATE, key, null, version, row, rowDigest)
        val locator = RuntimeRetailCustomerReceiptEventLocator(
            key = AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, eventId),
            revision = Revision(1),
            schema = RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA,
            digest = payloadHash,
        )
        writer.recordReceiptMembership(RuntimeRetailCustomerReceiptMembershipDelta(saleId, locator, classifierProfile))
        return locator
    }

    private fun claimRow(scope: BranchScope, claimKey: String, owner: DomainId, rowId: Long): NativeHistoryPhysicalRowV2 =
        NativeHistoryPhysicalRowV2(
            RuntimeHistoryTableV2.CLAIM,
            rowId,
            listOf(
                NativeHistoryPhysicalCellV2.Text(scope.storageKey().encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Text("test.claim".encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Text(claimKey.encodeToByteArray()),
                NativeHistoryPhysicalCellV2.Text(owner.value.encodeToByteArray()),
            ),
        )

    private suspend fun applyClaimTip(
        writer: RuntimeHistoryStateWriter,
        sequence: Long,
        ordinal: Int,
        prior: RuntimeHistoryRowTipRowV2?,
        before: NativeHistoryPhysicalRowV2?,
        after: NativeHistoryPhysicalRowV2?,
        beforeRowIdOverride: Long? = before?.rowId,
    ): RuntimeHistoryRowTipRowV2 {
        val selected = after ?: checkNotNull(before)
        val key = RuntimeHistoryRowCodecV2.key(selected)
        val beforeDigest = before?.let(RuntimeHistoryRowCodecV2::rowDigest)
        val afterDigest = after?.let(RuntimeHistoryRowCodecV2::rowDigest)
        val mutationKind = when {
            before == null -> RuntimeHistoryMutationKindV2.INSERT.tag
            after == null -> RuntimeHistoryMutationKindV2.DELETE.tag
            else -> RuntimeHistoryMutationKindV2.UPDATE.tag
        }
        val version = RuntimeHistoryRowVersionRowV2(
            sequence = sequence,
            ordinal = ordinal,
            tableTag = RuntimeHistoryTableV2.CLAIM.tag,
            key = key,
            version = (prior?.version ?: 0L) + 1L,
            previousSequence = prior?.sequence,
            previousOrdinal = prior?.ordinal,
            previousVersion = prior?.version,
            mutationKind = mutationKind,
            beforeRowId = if (before == null) null else beforeRowIdOverride,
            beforeDigest = beforeDigest?.value,
            afterRowId = after?.rowId,
            afterDigest = afterDigest?.value,
            afterKind = if (after == null) RuntimeHistoryAfterKindV2.TOMBSTONE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag,
            imageOffset = if (after == null) null else 0L,
            imageBytes = if (after == null) null else 16,
        )
        writer.capture(key, before, after, beforeDigest, afterDigest)
        writer.recordVersion(version)
        writer.recordTip(RuntimeHistoryTableV2.CLAIM, key, prior, version, after, afterDigest)
        return RuntimeHistoryRowTipRowV2(
            tableTag = RuntimeHistoryTableV2.CLAIM.tag,
            key = key.copyOf(),
            version = version.version,
            sequence = sequence,
            ordinal = ordinal,
            tombstone = if (after == null) 1 else 0,
            targetRowId = after?.rowId,
            rowDigest = afterDigest?.value,
        )
    }

    private fun stream(header: RuntimeHistoryEventHeaderV2, bytes: ByteArray): RuntimeHistoryEventCommitmentV2 {
        val writer = RuntimeHistoryEventStreamV2(header)
        writer.appendChunk(RuntimeHistoryChunkRowV2(header.sequence, 0,
            RuntimeHistoryCodecV2.chunkDigest(header.sequence, 0, bytes).value, bytes))
        return writer.finish()
    }

    private fun seal(header: RuntimeHistoryEventHeaderV2): Pair<RuntimeHistoryEventRowV2, NativeHistoryRecordedHeadV2> {
        val commitment = stream(header, payload)
        val head = NativeHistoryRecordedHeadV2(header.sequence, commitment.digest, header.installationGenesisDigest,
            header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment)
        return RuntimeHistoryEventRowV2(header.sequence, header.transactionId.value, header.parentKind, header.parentSequence,
            header.parentDigest.value, commitment.digest.value, header.changeCount, header.chunkCount, header.payloadBytes(),
            commitment.encodedBytes, RuntimeHistoryCodecV2.encodeHeader(header.copy(bodyDigest = commitment.bodyDigest))) to head
    }

    private fun eventHeader(checkpoint: RuntimeHistoryStateCheckpoint?) = RuntimeHistoryEventHeaderV2(
        scope = listOf(id(1), id(2), id(3)).joinToString("/") { it.value }, storageId = id(4),
        bindingDigest = mark('1'), originalAllocationDigest = mark('2'), definitionDigest = mark('3'),
        installationAttemptId = id(5), installationAttemptSequence = 1, installationGenesisDigest = mark('4'),
        sequence = 2, parentKind = RuntimeHistoryParentKindV2.RECORDED_EVENT.tag, parentSequence = 1, parentDigest = mark('5'),
        transactionId = id(6), assignmentId = id(7), purpose = RuntimeWritePurposeV2.COMMAND_APPLY,
        commandEpoch = 1, commandSequence = 1, commandDigest = mark('6'), roleCommitment = mark('7'),
        recoveryCommitment = mark('8'), changeCount = 0, chunkCount = 1, imageBytes = 0, intentBytes = payload.size,
        intentDigest = sha256(payload), dependencyBytes = 0, dependencyDigest = sha256(byteArrayOf()),
        factBytes = 0, factDigest = sha256(byteArrayOf()), checkpoint = checkpoint,
    )

    private fun journalPhysicalRow(
        scope: BranchScope,
        header: RuntimeHistoryEventHeaderV2,
        operationId: OperationId,
    ): NativeHistoryPhysicalRowV2 = NativeHistoryPhysicalRowV2(
        table = RuntimeHistoryTableV2.JOURNAL,
        rowId = 1L,
        cells = listOf(
            NativeHistoryPhysicalCellV2.Text(scope.storageKey().encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Integer(header.commandSequence),
            NativeHistoryPhysicalCellV2.Text(operationId.value.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(header.assignmentId.value.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Integer(header.commandEpoch),
            NativeHistoryPhysicalCellV2.Text(mark('b').value.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Text(header.commandDigest.value.encodeToByteArray()),
            NativeHistoryPhysicalCellV2.Blob(payload),
        ),
    )

    private fun mark(value: Char) = PayloadDigest(value.toString().repeat(64))
    private fun id(value: Int) = DomainId("00000000-0000-4000-8000-${value.toString().padStart(12, '0')}")
}
