package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CompanyBusinessPublicationProfileV1
import com.ukkera.pos.security.LocalAuthEvent
import com.ukkera.pos.security.LocalEnvelope
import com.ukkera.pos.security.NativeHistoryOwnedSqlV2
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.NativeSerialPrivatePublicationOperationV1
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.ProtectedLocalActionApproval
import com.ukkera.pos.security.ProtectedLocalRecordKey
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Protected authentication row/login/membership verification, approval issuance/retirement
 * origin audits, and serial publication history verification for [RoomRuntimeHistoryFrame].
 */
internal class RoomRuntimeHistoryAuthVerifier(
    private val frame: RoomRuntimeHistoryFrame,
) {
    /** Complete native startup admission and this owner's contiguous, serialized loans are
     * prerequisites even for a nullable tombstone read. A copied or omitted native tail cannot
     * acquire this actual frame; no point-query fallback manufactures an unused approval. */
    internal fun requireApprovalRetirementHistory() {
        frame.body()
        check(
            frame.owner.permitsHeldResults && frame.view != null && frame.writerActor != null && frame.originalInvocation == null &&
                frame.native.original.record.pending == null && frame.native.original.record.receipt != null &&
                frame.native.original.record.parent != null && frame.native.original.record.parent == frame.owner.originalRecord.record.parent &&
                frame.native.original.record.allocation.digest == frame.owner.originalRecord.record.allocation.digest,
        )
    }

    internal suspend fun verifySettledProtectedAuthRow(
        key: ProtectedLocalRecordKey,
        expected: LocalEnvelope?,
        requireGloballyUnmutated: Boolean,
    ) {
        verifySettledProtectedAuthRows(listOf(key to expected), requireGloballyUnmutated)
    }

    internal suspend fun verifySettledProtectedAuthRows(
        selected: List<Pair<ProtectedLocalRecordKey, LocalEnvelope?>>,
        requireGloballyUnmutated: Boolean,
    ) {
        historyShapeV2(selected.size in 1..4 && selected.map { it.first }.toSet().size == selected.size)
        val parent = requireSettledProtectedAuthLane(requireGloballyUnmutated)
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(parent))
        val commitments = selected.map { (key, envelope) ->
            readSettledProtectedAuthCommitment(key, envelope, requireGloballyUnmutated)
        }
        RuntimeHistoryStateValues.requireProtectedPhysicalRows(root, frame.checkpointPointNodes, commitments)
        check(requireSettledProtectedAuthLane(requireGloballyUnmutated) == parent)
    }

    private suspend fun readSettledProtectedAuthCommitment(
        key: ProtectedLocalRecordKey,
        expected: LocalEnvelope?,
        requireGloballyUnmutated: Boolean,
    ): RuntimeHistoryStateValues.PhysicalRowCommitment {
        val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == key.table }
        val idColumn = table.keyColumns[1]
        val dimension = (key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey
        historyShapeV2(key.scope == frame.coordinates.scope)
        // The borrowed command authorization lane admits writes outside its four tables.
        // Extra protected reads are enabled only on the stronger, pre-write loan.
        if (!requireGloballyUnmutated) {
            historyShapeV2(
                table == RuntimeHistoryTableV2.ACCOUNT || table == RuntimeHistoryTableV2.POLICY ||
                    table == RuntimeHistoryTableV2.ADMISSION || table == RuntimeHistoryTableV2.ACCESS,
            )
        }
        val packedKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(table, key.scope, key.recordId, dimension)
        val parameters = listOf(key.scope.storageKey(), key.recordId.value) + listOfNotNull(dimension)
        val selection = " FROM main.`${table.sqlName}` WHERE " + table.keyColumns.joinToString(" AND ") { "`$it`=?" }
        return try {
            if (expected == null) {
                requireZeroRows(selection, parameters)
                RuntimeHistoryStateValues.physicalRowCommitment(table, packedKey, null)
            } else {
                val physical = frame.io.readPhysicalRow(table, "rowid", selection, parameters)
                try {
                    requirePhysicalMatchesEnvelope(table, idColumn, dimension, physical, expected)
                    RuntimeHistoryStateValues.physicalRowCommitment(table, packedKey, physical)
                } finally {
                    physical.clear()
                }
            }
        } finally {
            packedKey.fill(0)
        }
    }

    internal suspend fun verifyCurrentFrameProtectedAuthRow(
        key: ProtectedLocalRecordKey,
        expected: LocalEnvelope?,
    ) {
        val table = RuntimeHistoryTableV2.entries.singleOrNull { it.protectedTable == key.table }
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        val dimension = (key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey
        historyShapeV2(
            table.application && table.protectedTable != null && key.scope == frame.coordinates.scope &&
                (table == RuntimeHistoryTableV2.THROTTLE) == (dimension != null) &&
                table.keyColumns.size == (if (dimension == null) 2 else 3),
        )
        val idColumn = table.keyColumns[1]
        val parent = requireProtectedAuthFrameActive()
        val captureCountForTable = requireTableCaptureAndImageIntegrity(table, dimension)
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(parent))
        val nodes = RoomRuntimeHistoryStateNodes(frame.connection)
        val packedKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(table, key.scope, key.recordId, dimension)
        val parameters = listOf(key.scope.storageKey(), key.recordId.value) + listOfNotNull(dimension)
        val selection = " FROM main.`${table.sqlName}` WHERE " + table.keyColumns.joinToString(" AND ") { "`$it`=?" }
        try {
            val ordinals = matchingCaptureOrdinals(table, key.scope, key.recordId, dimension)
            if (ordinals.isEmpty()) {
                if (expected == null) {
                    requireZeroRows(selection, parameters)
                    RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, table, packedKey, null)
                } else {
                    val physical = frame.io.readPhysicalRow(table, "rowid", selection, parameters)
                    try {
                        RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, table, packedKey, physical)
                        requirePhysicalMatchesEnvelope(table, idColumn, dimension, physical, expected)
                    } finally {
                        physical.clear()
                    }
                }
            } else {
                var previousOrdinal = 0L
                var previousAfterExisted = false
                var previousAfterRowId: Long? = null
                var previousAfterDigest: PayloadDigest? = null
                for ((index, ordinal) in ordinals.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    historyShapeV2(ordinal > previousOrdinal)
                    val captured = frame.io.readCapture(ordinal)
                    historyShapeV2(
                        captured.captureOrdinal == ordinal &&
                            captured.frameId == frame.native.frameId.value &&
                            captured.tableTag == table.tag,
                    )
                    val kind = RuntimeHistoryMutationKindV2.fromTag(captured.mutationKind)
                    var beforeImage: NativeHistoryPhysicalRowV2? = null
                    var afterImage: NativeHistoryPhysicalRowV2? = null
                    try {
                        val before = if (captured.beforeRowId != null) frame.io.readImage(table, ordinal, 0).also { beforeImage = it } else null
                        val after = if (captured.afterRowId != null) frame.io.readImage(table, ordinal, 1).also { afterImage = it } else null
                        historyShapeV2(before?.rowId == captured.beforeRowId && after?.rowId == captured.afterRowId)
                        frame.io.requireCapturedKeys(captured, before, after)
                        before?.let {
                            val beforeKey = RuntimeHistoryRowCodecV2.key(it)
                            try { historyShapeV2(beforeKey.contentEquals(packedKey)) } finally { beforeKey.fill(0) }
                        }
                        after?.let {
                            val afterKey = RuntimeHistoryRowCodecV2.key(it)
                            try { historyShapeV2(afterKey.contentEquals(packedKey)) } finally { afterKey.fill(0) }
                        }
                        if (index == 0) {
                            RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, table, packedKey, before)
                        } else if (!previousAfterExisted) {
                            historyShapeV2(kind == RuntimeHistoryMutationKindV2.INSERT && before == null && after != null)
                        } else {
                            historyShapeV2(
                                before != null && before.rowId == previousAfterRowId &&
                                    RuntimeHistoryRowCodecV2.rowDigest(before) == previousAfterDigest,
                            )
                        }
                        previousOrdinal = ordinal
                        previousAfterExisted = after != null
                        previousAfterRowId = after?.rowId
                        previousAfterDigest = after?.let(RuntimeHistoryRowCodecV2::rowDigest)
                        if (index == ordinals.lastIndex) {
                            if (after == null) {
                                historyShapeV2(expected == null)
                                requireZeroRows(selection, parameters)
                            } else {
                                val actualExpected = expected
                                    ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                                val current = frame.io.readPhysicalRow(table, "rowid", selection, parameters)
                                try {
                                    val currentKey = RuntimeHistoryRowCodecV2.key(current)
                                    try { historyShapeV2(currentKey.contentEquals(packedKey)) } finally { currentKey.fill(0) }
                                    historyShapeV2(
                                        current.table == table && current.rowId == after.rowId &&
                                            RuntimeHistoryRowCodecV2.rowDigest(current) == previousAfterDigest,
                                    )
                                    requirePhysicalMatchesEnvelope(table, idColumn, dimension, current, actualExpected)
                                } finally {
                                    current.clear()
                                }
                            }
                        }
                    } finally {
                        beforeImage?.clear()
                        afterImage?.clear()
                    }
                }
            }
        } finally {
            packedKey.fill(0)
        }
        check(requireProtectedAuthFrameActive() == parent)
        check(frame.io.scalar("SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag}") == captureCountForTable)
    }

    private fun requirePhysicalMatchesEnvelope(
        table: RuntimeHistoryTableV2,
        idColumn: String,
        dimension: String?,
        physical: NativeHistoryPhysicalRowV2,
        expected: LocalEnvelope,
    ) {
        val row = RuntimeHistoryRowViewV2(physical)
        historyShapeV2(
            row.text("scope") == expected.scope &&
                row.text(idColumn) == expected.recordId &&
                expected.dimensionKey == dimension &&
                (dimension == null || row.text("dimensionKey") == dimension) &&
                expected.loginKey == (if (table == RuntimeHistoryTableV2.CONFIGURATION) row.text("loginKey") else null) &&
                row.int("schemaVersion") == expected.schemaVersion &&
                row.int("formatVersion") == expected.formatVersion &&
                row.text("algorithm") == expected.algorithm &&
                row.number("revision") == expected.revision &&
                row.text("keyId") == expected.keyId,
        )
        val nonce = row.bytes("nonce")
        try { historyShapeV2(nonce.contentEquals(expected.nonce)) } finally { nonce.fill(0) }
        val ciphertext = row.bytes("ciphertextAndTag")
        try { historyShapeV2(ciphertext.contentEquals(expected.ciphertextAndTag)) } finally { ciphertext.fill(0) }
    }

    private suspend fun requireZeroRows(selection: String, parameters: List<String>) {
        val count = frame.connection.usePrepared("SELECT count(*)$selection") { statement ->
            parameters.forEachIndexed { index, value -> statement.bindText(index + 1, value) }
            check(statement.step() && statement.getColumnType(0) == 1)
            statement.getLong(0).also { check(!statement.step()) }
        }
        historyShapeV2(count == 0L)
    }

    internal suspend fun requireTableCaptureAndImageIntegrity(
        table: RuntimeHistoryTableV2,
        dimension: String?,
    ): Long {
        val totalCaptures = frame.io.scalar("SELECT count(*) FROM runtime_history_capture_v2")
        historyCapacityV2(totalCaptures <= RuntimeHistoryProfileV2.MAX_CHANGES)
        if (totalCaptures > 0L) {
            val validKinds = "${RuntimeHistoryMutationKindV2.INSERT.tag}," +
                "${RuntimeHistoryMutationKindV2.UPDATE.tag},${RuntimeHistoryMutationKindV2.DELETE.tag}"
            frame.connection.usePrepared(
                "SELECT count(*) FROM runtime_history_capture_v2 WHERE typeof(captureOrdinal)!='integer' " +
                    "OR captureOrdinal<1 OR captureOrdinal>? OR typeof(frameId)!='text' OR frameId!=? " +
                    "OR typeof(tableTag)!='integer' OR typeof(mutationKind)!='integer' OR mutationKind NOT IN ($validKinds)",
            ) { statement ->
                statement.bindLong(1, totalCaptures)
                statement.bindText(2, frame.native.frameId.value)
                check(statement.step() && statement.getColumnType(0) == 1 && statement.getLong(0) == 0L && !statement.step())
            }
        }
        val beforeKey3Check = if (dimension != null) {
            "typeof(beforeKey3Text)!='blob' OR beforeKey3Integer IS NOT NULL"
        } else {
            "beforeKey3Text IS NOT NULL OR beforeKey3Integer IS NOT NULL"
        }
        val afterKey3Check = if (dimension != null) {
            "typeof(afterKey3Text)!='blob' OR afterKey3Integer IS NOT NULL"
        } else {
            "afterKey3Text IS NOT NULL OR afterKey3Integer IS NOT NULL"
        }
        val malformedTableCaptures = frame.io.scalar(
            "SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag} AND (" +
                "(beforeRowId IS NULL AND (beforeKey1 IS NOT NULL OR beforeKey2Text IS NOT NULL OR beforeKey2Integer IS NOT NULL OR beforeKey3Text IS NOT NULL OR beforeKey3Integer IS NOT NULL)) OR " +
                "(beforeRowId IS NOT NULL AND (typeof(beforeRowId)!='integer' OR typeof(beforeKey1)!='blob' OR typeof(beforeKey2Text)!='blob' OR beforeKey2Integer IS NOT NULL OR $beforeKey3Check)) OR " +
                "(afterRowId IS NULL AND (afterKey1 IS NOT NULL OR afterKey2Text IS NOT NULL OR afterKey2Integer IS NOT NULL OR afterKey3Text IS NOT NULL OR afterKey3Integer IS NOT NULL)) OR " +
                "(afterRowId IS NOT NULL AND (typeof(afterRowId)!='integer' OR typeof(afterKey1)!='blob' OR typeof(afterKey2Text)!='blob' OR afterKey2Integer IS NOT NULL OR $afterKey3Check)) OR " +
                "(mutationKind=${RuntimeHistoryMutationKindV2.INSERT.tag} AND (beforeRowId IS NOT NULL OR afterRowId IS NULL)) OR " +
                "(mutationKind=${RuntimeHistoryMutationKindV2.UPDATE.tag} AND (beforeRowId IS NULL OR afterRowId IS NULL OR beforeRowId!=afterRowId OR beforeKey1!=afterKey1 OR beforeKey2Text!=afterKey2Text OR beforeKey3Text IS NOT afterKey3Text)) OR " +
                "(mutationKind=${RuntimeHistoryMutationKindV2.DELETE.tag} AND (beforeRowId IS NULL OR afterRowId IS NOT NULL))" +
                (if (table.immutable) " OR mutationKind!=${RuntimeHistoryMutationKindV2.INSERT.tag}" else "") +
                ")",
        )
        historyShapeV2(malformedTableCaptures == 0L)
        val captureCountForTable = frame.io.scalar("SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag}")
        val expectedImages = frame.io.scalar(
            "SELECT COALESCE(sum((beforeRowId IS NOT NULL)+(afterRowId IS NOT NULL)),0) " +
                "FROM runtime_history_capture_v2 WHERE tableTag=${table.tag}",
        )
        val ordinalColumn = NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN
        val sideColumn = NativeHistoryOwnedSqlV2.IMAGE_SIDE_COLUMN
        val rowIdColumn = NativeHistoryOwnedSqlV2.IMAGE_ROW_ID_COLUMN
        historyShapeV2(frame.io.scalar("SELECT count(*) FROM temp.`__rh_image_${table.tag}`") == expectedImages)
        historyShapeV2(
            frame.io.scalar(
                "SELECT count(*) FROM temp.`__rh_image_${table.tag}` AS i " +
                    "LEFT JOIN runtime_history_capture_v2 AS c ON c.captureOrdinal=i.`$ordinalColumn` AND c.tableTag=${table.tag} " +
                    "WHERE c.captureOrdinal IS NULL OR typeof(i.`$ordinalColumn`)!='integer' OR typeof(i.`$sideColumn`)!='integer' OR typeof(i.`$rowIdColumn`)!='integer' " +
                    "OR i.`$sideColumn` NOT IN (0,1) OR (i.`$sideColumn`=0 AND (c.beforeRowId IS NULL OR i.`$rowIdColumn`!=c.beforeRowId)) " +
                    "OR (i.`$sideColumn`=1 AND (c.afterRowId IS NULL OR i.`$rowIdColumn`!=c.afterRowId))",
            ) == 0L,
        )
        return captureCountForTable
    }

    internal suspend fun matchingCaptureOrdinals(
        table: RuntimeHistoryTableV2,
        scope: BranchScope,
        recordId: DomainId,
        dimension: String?,
    ): List<Long> {
        val scopeBytes = scope.storageKey().encodeToByteArray(throwOnInvalidSequence = true)
        val idBytes = recordId.value.encodeToByteArray(throwOnInvalidSequence = true)
        val dimensionBytes = dimension?.encodeToByteArray(throwOnInvalidSequence = true)
        return try {
            val sql = if (dimensionBytes != null) {
                "SELECT captureOrdinal FROM runtime_history_capture_v2 WHERE tableTag=? AND (" +
                    "(beforeKey1=? AND beforeKey2Text=? AND beforeKey3Text=?) OR " +
                    "(afterKey1=? AND afterKey2Text=? AND afterKey3Text=?)) ORDER BY captureOrdinal ASC"
            } else {
                "SELECT captureOrdinal FROM runtime_history_capture_v2 WHERE tableTag=? AND (" +
                    "(beforeKey1=? AND beforeKey2Text=? AND beforeKey3Text IS NULL) OR " +
                    "(afterKey1=? AND afterKey2Text=? AND afterKey3Text IS NULL)) ORDER BY captureOrdinal ASC"
            }
            frame.connection.usePrepared(sql) { statement ->
                statement.bindLong(1, table.tag.toLong())
                if (dimensionBytes != null) {
                    statement.bindBlob(2, scopeBytes)
                    statement.bindBlob(3, idBytes)
                    statement.bindBlob(4, dimensionBytes)
                    statement.bindBlob(5, scopeBytes)
                    statement.bindBlob(6, idBytes)
                    statement.bindBlob(7, dimensionBytes)
                } else {
                    statement.bindBlob(2, scopeBytes)
                    statement.bindBlob(3, idBytes)
                    statement.bindBlob(4, scopeBytes)
                    statement.bindBlob(5, idBytes)
                }
                val ordinals = mutableListOf<Long>()
                while (statement.step()) {
                    historyShapeV2(statement.getColumnType(0) == 1)
                    ordinals += statement.getLong(0)
                    historyCapacityV2(ordinals.size <= RuntimeHistoryProfileV2.MAX_CHANGES)
                }
                ordinals
            }
        } finally {
            scopeBytes.fill(0)
            idBytes.fill(0)
            dimensionBytes?.fill(0)
        }
    }

    internal suspend fun requireProtectedMemberCount(
        table: RuntimeHistoryTableV2,
        maximum: Int,
        requireGloballyUnmutated: Boolean,
    ): Int {
        historyShapeV2(maximum > 0 && RuntimeHistoryStateValues.tracksProtectedMembership(table))
        val parent = if (requireGloballyUnmutated) requireSettledProtectedAuthLane(true)
        else requireProtectedAuthFrameActive()
        val inserts = if (requireGloballyUnmutated) 0L else {
            requireTableCaptureAndImageIntegrity(table, dimension = null)
            val read = frame.connection.usePrepared(
                "SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=? AND " +
                    "(mutationKind=? OR (beforeKey1 IS NOT NULL AND beforeKey1!=CAST(? AS BLOB)) OR " +
                    "(afterKey1 IS NOT NULL AND afterKey1!=CAST(? AS BLOB)))",
            ) { statement ->
                statement.bindLong(1, table.tag.toLong())
                statement.bindLong(2, RuntimeHistoryMutationKindV2.DELETE.tag.toLong())
                statement.bindText(3, frame.scopeKey)
                statement.bindText(4, frame.scopeKey)
                check(statement.step() && statement.getColumnType(0) == 1)
                statement.getLong(0).also { check(!statement.step()) }
            }
            // No account/device enumeration consumes tombstones. A provisional deletion
            // cannot stand in for a rooted member omitted from the actual enumeration.
            historyShapeV2(read == 0L)
            frame.io.scalar(
                "SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag} " +
                    "AND mutationKind=${RuntimeHistoryMutationKindV2.INSERT.tag}",
            )
        }
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(parent))
        val settled = RuntimeHistoryStateValues.protectedMemberCount(root, frame.checkpointPointNodes, table)
        historyCapacityV2(settled <= maximum.toLong() && inserts <= maximum - settled)
        val expected = settled + inserts
        val actual = frame.connection.usePrepared(
            "SELECT count(*) FROM (SELECT 1 FROM main.`${table.sqlName}` WHERE scope=? LIMIT ?)",
        ) { statement ->
            statement.bindText(1, frame.scopeKey)
            statement.bindLong(2, maximum.toLong() + 1L)
            check(statement.step() && statement.getColumnType(0) == 1)
            statement.getLong(0).also { check(!statement.step()) }
        }
        historyShapeV2(actual == expected)
        check(requireProtectedAuthFrameActive() == parent)
        return expected.toInt()
    }

    internal suspend fun verifySettledLoginActor(loginKey: PayloadDigest, actor: DomainId?) {
        val parent = requireSettledProtectedAuthLane(requireGloballyUnmutated = true)
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(parent))
        requireLoginCardinality(loginKey, actor)
        RuntimeHistoryStateValues.requireLoginActor(root, frame.checkpointPointNodes, loginKey, actor)
        check(requireSettledProtectedAuthLane(requireGloballyUnmutated = true) == parent)
    }

    internal suspend fun verifyCurrentFrameLoginActor(loginKey: PayloadDigest, actor: DomainId?) {
        val parent = requireProtectedAuthFrameActive()
        val table = RuntimeHistoryTableV2.CONFIGURATION
        val captures = requireTableCaptureAndImageIntegrity(table, dimension = null)
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(parent))
        var settledActor = actor
        if (captures != 0L) {
            historyShapeV2(
                frame.io.scalar(
                    "SELECT count(*) FROM runtime_history_capture_v2 WHERE tableTag=${table.tag} " +
                        "AND mutationKind!=${RuntimeHistoryMutationKindV2.INSERT.tag}",
                ) == 0L,
            )
            val ordinalColumn = NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN
            val ordinal = frame.connection.usePrepared(
                "SELECT `$ordinalColumn` FROM temp.`__rh_image_${table.tag}` WHERE loginKey=? LIMIT 2",
            ) { statement ->
                statement.bindText(1, loginKey.value)
                if (!statement.step()) null else {
                    historyShapeV2(statement.getColumnType(0) == 1)
                    statement.getLong(0).also { historyShapeV2(!statement.step()) }
                }
            }
            if (ordinal != null) {
                val captured = frame.io.readCapture(ordinal)
                val after = frame.io.readImage(table, ordinal, 1)
                try {
                    frame.io.requireCapturedKeys(captured, null, after)
                    val image = RuntimeHistoryRowViewV2(after)
                    historyShapeV2(
                        captured.frameId == frame.native.frameId.value && captured.tableTag == table.tag &&
                            captured.captureOrdinal == ordinal && captured.afterRowId == after.rowId &&
                            captured.beforeRowId == null && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                            image.text("scope") == frame.scopeKey && image.text("loginKey") == loginKey.value &&
                            actor != null && image.text("actorId") == actor.value && image.number("revision") == 0L,
                    )
                    settledActor = null
                } finally {
                    after.clear()
                }
            }
        }
        requireLoginCardinality(loginKey, actor)
        RuntimeHistoryStateValues.requireLoginActor(root, frame.checkpointPointNodes, loginKey, settledActor)
        check(requireProtectedAuthFrameActive() == parent)
    }

    private suspend fun requireLoginCardinality(loginKey: PayloadDigest, actor: DomainId?) {
        val table = RuntimeHistoryTableV2.CONFIGURATION
        val rows = frame.connection.usePrepared(
            "SELECT count(*) FROM (SELECT 1 FROM main.`${table.sqlName}` WHERE scope=? AND loginKey=? LIMIT 2)",
        ) { statement ->
            statement.bindText(1, frame.scopeKey)
            statement.bindText(2, loginKey.value)
            check(statement.step() && statement.getColumnType(0) == 1)
            statement.getLong(0).also { check(!statement.step()) }
        }
        historyShapeV2(rows == if (actor == null) 0L else 1L)
    }

    internal suspend fun requireProtectedAuthFrameActive(
        inventorySql: String = frameInventorySql,
    ): NativeHistoryRecordedHeadV2 {
        frame.body()
        val actual = currentCoroutineContext()
        actual.ensureActive()
        val retained = frame.owner.originalRecord
        val parent = frame.native.original.record.parent
        check(
            actual == frame.coroutineContext && frame.connection.inTransaction() && frame.owner.permitsHeldResults &&
                parent != null && frame.native.original.record.pending == null &&
                frame.native.original.record.receipt != null && frame.native.original.record.firstChild != null &&
                frame.native.original.record.issuerAcknowledgement != null &&
                frame.native.original.lifetimeId == retained.lifetimeId &&
                frame.native.original.recordDigest == retained.recordDigest &&
                frame.native.original.record.allocation.digest == retained.record.allocation.digest &&
                parent == retained.record.parent &&
                parent.commandEpoch == frame.originalAuthority.epoch.value,
        )
        frame.connection.usePrepared(inventorySql) { statement ->
            check(
                statement.step() && statement.getColumnType(0) == 1 && statement.getLong(0) == 1L &&
                    statement.getColumnType(1) == 3 && statement.getText(1) == frame.native.frameId.value &&
                    statement.getColumnType(2) == 1 && statement.getLong(2) == 0L &&
                    statement.getColumnType(3) == 1 && statement.getLong(3) == 0L &&
                    !statement.step(),
            )
        }
        return parent
    }

    internal suspend fun requireSettledProtectedAuthLane(requireGloballyUnmutated: Boolean): NativeHistoryRecordedHeadV2 =
        requireProtectedAuthFrameActive(
            if (requireGloballyUnmutated) globallyUnmutatedAuthFrameSql else unmutatedAuthTablesFrameSql,
        )

    internal suspend fun unmutatedCommandAuthorizationReadCut(): NativeHistoryRecordedHeadV2 {
        check(frame.securityTransaction == null && frame.originalInvocation == null && frame.owner.operational)
        return requireSettledProtectedAuthLane(requireGloballyUnmutated = true)
    }

    internal suspend fun unmutatedAuthenticationReadCut(caller: RoomLocalSecurityTransaction): NativeHistoryRecordedHeadV2 {
        check(frame.securityTransaction === caller && frame.owner.operational)
        return requireSettledProtectedAuthLane(requireGloballyUnmutated = true)
    }

    internal suspend fun approvalIssuanceOrigins(): List<RuntimeApprovalIssuanceOrigin> {
        requireApprovalRetirementHistory()
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(frame.originalParent))
        val nodes = RoomRuntimeHistoryStateNodes(frame.connection)
        val state = RuntimeHistoryCheckoutState(root, nodes) { requireApprovalRetirementHistory() }
        val origins = mutableListOf<RuntimeApprovalIssuanceOrigin>()
        var retainedEvidenceBytes = 0L
        for (decision in frame.native.original.record.protectedFinalDecisions) {
            val recorded = frame.checkpointReader.checkpointEventInternal(decision.child.historySequence, root, nodes)
            val header = recorded.header
            check(
                header.sequence <= frame.originalParent.historySequence && header.scope == frame.scopeKey &&
                    header.storageId == frame.coordinates.storageInstanceId && header.assignmentId == frame.coordinates.assignmentId &&
                    header.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                    decision.scope == frame.coordinates.scope && decision.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                    decision.child == NativeHistoryRecordedHeadV2(
                        header.sequence, recorded.digest, header.installationGenesisDigest,
                        header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment,
                    ),
            )
            val selected = frame.io.readProtectedDecisionIntent(header, decision)
            if (selected.intent.purposeTag != RuntimeWritePurposeV2.APPROVAL_ISSUE.tag) continue
            check(header.changeCount == 4 && origins.size < RuntimeBusinessHistoryJoin.MAX_COMMANDS)
            val evidence = checkNotNull(selected.approvalIssuance)
            retainedEvidenceBytes = historyAddV2(
                retainedEvidenceBytes,
                header.factBytes.toLong() * 2L,
                RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES,
            )
            val id = decision.declaration.originalRequestId
            val key = runtimeSecurityKey(RuntimeHistoryTableV2.APPROVAL, listOf(frame.scopeKey, id.value))
            var tip: RuntimeHistoryRowTipRowV2? = null
            var row: NativeHistoryPhysicalRowV2? = null
            try {
                tip = frame.io.readTip(RuntimeHistoryTableV2.APPROVAL, key)
                state.requireRowTip(RuntimeHistoryTableV2.APPROVAL, key, tip)
                val retained = checkNotNull(tip)
                check(
                    retained.key.contentEquals(key) && retained.tombstone == 0 && retained.version in 1L..2L &&
                        retained.sequence in header.sequence..frame.originalParent.historySequence &&
                        retained.targetRowId != null && retained.rowDigest != null,
                )
                row = frame.io.readPhysicalRow(
                    RuntimeHistoryTableV2.APPROVAL,
                    "rowid",
                    " FROM protected_local_action_approval WHERE scope=? AND approvalId=?",
                    listOf(frame.scopeKey, id.value),
                )
                state.requirePhysicalRow(RuntimeHistoryTableV2.APPROVAL, key, row)
                check(row.rowId == retained.targetRowId && RuntimeHistoryRowCodecV2.rowDigest(row).value == retained.rowDigest)
                origins += RuntimeApprovalIssuanceOrigin(header.sequence, evidence)
            } finally {
                key.fill(0)
                tip?.key?.fill(0)
                row?.clear()
            }
        }
        check(
            origins.map { it.approvalId }.distinct().size == origins.size &&
                origins.map { it.historySequence }.distinct().size == origins.size &&
                frame.io.scalar("SELECT count(*) FROM protected_local_action_approval") == origins.size.toLong() &&
                frame.io.scalar("SELECT count(*) FROM runtime_history_row_tip_v2 WHERE tableTag=${RuntimeHistoryTableV2.APPROVAL.tag}") == origins.size.toLong(),
        )
        state.requireCut()
        return origins.sortedBy { it.historySequence }
    }

    internal suspend fun verifyApprovalRetirementHistory(value: ProtectedLocalActionApproval, event: LocalAuthEvent?): Long? {
        requireApprovalRetirementHistory()
        check(value.record.requirement.scope == frame.coordinates.scope)
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(frame.originalParent))
        val nodes = RoomRuntimeHistoryStateNodes(frame.connection)
        val state = RuntimeHistoryCheckoutState(root, nodes) { requireApprovalRetirementHistory() }
        val retirementId = actionApprovalRetirementId(frame.coordinates.scope, value.record.approvalId)
        val originalApprovalDigest = runtimeApprovalDigest(value)
        val nativeRetirements = frame.native.original.record.protectedFinalDecisions.filter {
            it.scope == frame.coordinates.scope && it.declaration.originalRequestId == retirementId &&
                it.declaration.originalRequestDigest == originalApprovalDigest
        }
        val key = runtimeSecurityKey(RuntimeHistoryTableV2.AUTH_EVENT, listOf(frame.scopeKey, retirementId.value))
        var tip: RuntimeHistoryRowTipRowV2? = null
        try {
            tip = frame.io.readTip(RuntimeHistoryTableV2.AUTH_EVENT, key)
            state.requireRowTip(RuntimeHistoryTableV2.AUTH_EVENT, key, tip)
            val versions = frame.connection.usePrepared("SELECT count(*) FROM runtime_history_row_version_v2 WHERE tableTag=? AND `key`=?") {
                it.bindLong(1, RuntimeHistoryTableV2.AUTH_EVENT.tag.toLong())
                it.bindBlob(2, key)
                check(it.step() && it.getColumnType(0) == 1)
                it.getLong(0).also { _ -> check(!it.step()) }
            }
            val currentCapture = (frame.captures.slot as? FrameEvidenceSlot.ApprovalRetirement.InProgress)?.capture
                ?.takeIf { it.approval.record.approvalId == value.record.approvalId }
            val currentEvidence = (frame.captures.slot as? FrameEvidenceSlot.ApprovalRetirement.Completed)?.evidence
                ?.takeIf { it.approvalId == value.record.approvalId }
            if (event == null) {
                check(tip == null && versions == 0L && nativeRetirements.isEmpty() && currentCapture == null && currentEvidence == null)
                state.requirePhysicalRow(RuntimeHistoryTableV2.AUTH_EVENT, key, null)
                state.requireCut()
                return null
            }
            requireActionApprovalRetirementEvent(value, event)
            val currentEvent = currentCapture?.event() ?: currentEvidence?.event()
            if (currentEvent != null) {
                check(
                    tip == null && versions == 0L && nativeRetirements.isEmpty() && sameActionApprovalRetirementEvent(currentEvent, event) &&
                        (currentCapture?.approval?.let(::runtimeApprovalDigest) ?: currentEvidence?.value()?.let(::runtimeApprovalDigest)) == originalApprovalDigest &&
                        frame.io.scalar("SELECT count(*) FROM runtime_history_capture_v2") == 1L,
                )
                val expected = currentCapture?.images?.singleOrNull() ?: currentEvidence?.images?.singleOrNull()
                    ?: error("Retirement image missing")
                check(
                    expected == RuntimeApprovalImageV1.capture(
                        ProtectedLocalRecordKey.AuthEvent(frame.coordinates.scope, retirementId),
                        Revision(0),
                        LocalAuthenticationCodec.encodeEvent(event),
                    ),
                )
                val capture = frame.io.readCapture(1L)
                var image: NativeHistoryPhysicalRowV2? = null
                var current: NativeHistoryPhysicalRowV2? = null
                try {
                    check(
                        capture.frameId == frame.native.frameId.value && capture.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag &&
                            capture.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && capture.beforeRowId == null && capture.afterRowId != null,
                    )
                    image = frame.io.readImage(RuntimeHistoryTableV2.AUTH_EVENT, capture.captureOrdinal, 1)
                    frame.io.requireCapturedKeys(capture, null, image)
                    val actualKey = RuntimeHistoryRowCodecV2.key(image)
                    try { check(actualKey.contentEquals(key)) } finally { actualKey.fill(0) }
                    current = frame.io.readRetirementRow(retirementId)
                    check(
                        current.rowId == capture.afterRowId && current.rowId == image.rowId &&
                            RuntimeHistoryRowCodecV2.rowDigest(current) == RuntimeHistoryRowCodecV2.rowDigest(image),
                    )
                } finally {
                    image?.clear()
                    current?.clear()
                    clearCapture(capture)
                }
                state.requireCut()
                return null
            }
            val retained = checkNotNull(tip)
            check(
                versions == 1L && retained.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && retained.key.contentEquals(key) &&
                    retained.version == 1L && retained.tombstone == 0 && retained.sequence in 2L..frame.originalParent.historySequence &&
                    retained.ordinal == 0 && retained.targetRowId != null && retained.rowDigest != null,
            )
            val version = frame.io.readVersion(retained.sequence, retained.ordinal)
            var current: NativeHistoryPhysicalRowV2? = null
            try {
                check(
                    version.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && version.key.contentEquals(key) &&
                        version.version == 1L && version.previousSequence == null && version.previousOrdinal == null && version.previousVersion == null &&
                        version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && version.beforeRowId == null && version.beforeDigest == null &&
                        version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag && version.imageOffset == null && version.imageBytes == null &&
                        version.afterRowId == retained.targetRowId && version.afterDigest == retained.rowDigest,
                )
                val decision = frame.native.original.record.protectedFinalDecisions.singleOrNull { it.child.historySequence == retained.sequence }
                    ?: error("Original retirement decision missing")
                check(nativeRetirements.singleOrNull() === decision)
                val recorded = frame.checkpointReader.checkpointEventInternal(retained.sequence, root, nodes)
                val header = recorded.header
                frame.io.readProtectedDecisionIntent(header, decision)
                check(
                    header.purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE && header.changeCount == 1 &&
                        header.sequence == retained.sequence && header.scope == frame.scopeKey &&
                        header.storageId == frame.coordinates.storageInstanceId &&
                        header.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                        header.assignmentId == frame.coordinates.assignmentId &&
                        decision.scope == frame.coordinates.scope &&
                        decision.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                        decision.child == NativeHistoryRecordedHeadV2(
                            header.sequence, recorded.digest, header.installationGenesisDigest,
                            header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment,
                        ) &&
                        decision.declaration.originalRequestId == event.eventId &&
                        decision.declaration.originalRequestDigest == event.contentDigest &&
                        decision.declaration.actorId == event.operatorId &&
                        decision.declaration.sessionId == event.sessionId &&
                        decision.declaration.lastObservedAt == event.at,
                )
                current = frame.io.readRetirementRow(retirementId)
                state.requirePhysicalRow(RuntimeHistoryTableV2.AUTH_EVENT, key, current)
                check(current.rowId == retained.targetRowId && RuntimeHistoryRowCodecV2.rowDigest(current).value == retained.rowDigest)
            } finally {
                version.key.fill(0)
                current?.clear()
            }
            state.requireCut()
            return retained.sequence
        } finally {
            tip?.key?.fill(0)
            key.fill(0)
        }
    }

    internal suspend fun serialPublicationOrigins(actor: DomainId): List<RuntimeSerialPublicationRequestEvidenceV1> {
        requireApprovalRetirementHistory()
        frame.captures.requireNoApprovalRetirement()
        check(frame.writerActor == actor)
        val origins = mutableListOf<RuntimeSerialPublicationRequestEvidenceV1>()
        var retainedBytes = 0L
        for (decision in frame.native.original.record.protectedFinalDecisions) {
            if (decision.declaration.actorId != actor) continue
            val recorded = frame.io.readRetirementHeader(decision.child.historySequence)
            val header = recorded.first
            check(
                header.sequence in 2L..frame.originalParent.historySequence && header.scope == frame.scopeKey &&
                    header.storageId == frame.coordinates.storageInstanceId && header.assignmentId == frame.coordinates.assignmentId &&
                    header.originalAllocationDigest == frame.native.original.record.allocation.digest && decision.scope == frame.coordinates.scope &&
                    decision.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                    decision.child == NativeHistoryRecordedHeadV2(
                        header.sequence, recorded.second, header.installationGenesisDigest,
                        header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment,
                    ),
            )
            val classified = frame.io.readProtectedDecisionIntent(header, decision)
            if (classified.intent.purposeTag != RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST.tag) continue
            val selected = checkNotNull(classified.serialPublication)
            if (selected.requestValue().operation != NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE) continue
            retainedBytes = historyAddV2(retainedBytes, header.factBytes.toLong() * 2L, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES)
            check(origins.size < CompanyBusinessPublicationProfileV1.MAXIMUM_PUBLICATIONS)
            val exact = checkNotNull(readSerialPublicationRequest(decision.declaration.originalRequestId))
            check(exact == selected && origins.none { it.requestValue().requestId == exact.requestValue().requestId })
            origins += exact
        }
        return origins.toList()
    }

    internal suspend fun readSerialPublicationRequest(id: DomainId): RuntimeSerialPublicationRequestEvidenceV1? {
        requireApprovalRetirementHistory()
        check(frame.captures.slot !is FrameEvidenceSlot.ApprovalRetirement)
        val event = checkNotNull(frame.securityTransaction).readAuthEvent(frame.coordinates.scope, id)
        val matches = frame.native.original.record.protectedFinalDecisions.filter { it.declaration.originalRequestId == id }
        check(matches.size <= 1)
        val key = runtimeSecurityKey(RuntimeHistoryTableV2.AUTH_EVENT, listOf(frame.scopeKey, id.value))
        var tip: RuntimeHistoryRowTipRowV2? = null
        try {
            tip = frame.io.readTip(RuntimeHistoryTableV2.AUTH_EVENT, key)
            val versions = frame.connection.usePrepared("SELECT count(*) FROM runtime_history_row_version_v2 WHERE tableTag=? AND `key`=?") {
                it.bindLong(1, RuntimeHistoryTableV2.AUTH_EVENT.tag.toLong())
                it.bindBlob(2, key)
                check(it.step())
                it.getLong(0).also { _ -> check(!it.step()) }
            }
            val decision = matches.singleOrNull()
            if (decision == null) {
                check(event == null && tip == null && versions == 0L)
                return null
            }
            check(event != null)
            val retained = checkNotNull(tip)
            check(
                versions == 1L && retained.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && retained.key.contentEquals(key) &&
                    retained.version == 1L && retained.tombstone == 0 && retained.sequence in 2L..frame.originalParent.historySequence &&
                    retained.ordinal == 0 && retained.targetRowId != null && retained.rowDigest != null,
            )
            val recorded = frame.io.readRetirementHeader(retained.sequence)
            val header = recorded.first
            check(
                header.purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && header.changeCount == 1 &&
                    header.sequence == retained.sequence && header.scope == frame.scopeKey &&
                    header.storageId == frame.coordinates.storageInstanceId &&
                    header.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                    header.assignmentId == frame.coordinates.assignmentId &&
                    decision.scope == frame.coordinates.scope &&
                    decision.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                    decision.child == NativeHistoryRecordedHeadV2(
                        header.sequence, recorded.second, header.installationGenesisDigest,
                        header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment,
                    ),
            )
            val selected = checkNotNull(frame.io.readProtectedDecisionIntent(header, decision).serialPublication)
            check(
                selected.requestValue().requestId == id && selected.matchesEvent(event) &&
                    selected.protectedFinalDeclaration() == decision.declaration,
            )
            val version = frame.io.readVersion(retained.sequence, 0)
            var current: NativeHistoryPhysicalRowV2? = null
            try {
                check(
                    version.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && version.key.contentEquals(key) &&
                        version.version == 1L && version.previousSequence == null && version.previousOrdinal == null && version.previousVersion == null &&
                        version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && version.beforeRowId == null && version.beforeDigest == null &&
                        version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag && version.imageOffset == null && version.imageBytes == null &&
                        version.afterRowId == retained.targetRowId && version.afterDigest == retained.rowDigest,
                )
                current = frame.io.readRetirementRow(id)
                check(current.rowId == retained.targetRowId && RuntimeHistoryRowCodecV2.rowDigest(current).value == retained.rowDigest)
            } finally {
                version.key.fill(0)
                current?.clear()
            }
            return selected
        } finally {
            tip?.key?.fill(0)
            key.fill(0)
        }
    }
}
