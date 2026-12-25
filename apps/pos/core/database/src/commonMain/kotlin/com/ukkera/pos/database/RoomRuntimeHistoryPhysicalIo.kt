package com.ukkera.pos.database

import androidx.sqlite.SQLiteStatement
import com.ukkera.pos.security.NativeHistoryCellMetadataV2
import com.ukkera.pos.security.NativeHistoryOriginalIntentV2
import com.ukkera.pos.security.NativeHistoryOwnedSqlV2
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.NativeHistoryProtectedFinalDecision
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.currentCoroutineContext

internal fun imageRowsExist(tables: List<RuntimeHistoryTableV2>): String =
    tables.joinToString(separator = " UNION ALL ", prefix = "EXISTS(", postfix = ")") {
        "SELECT 1 FROM temp.`__rh_image_${it.tag}`"
    }

internal val anyImageRows: String = imageRowsExist(RuntimeHistoryTableV2.entries.filter { it.application })
internal val emptyImageCensusSql: String = "SELECT $anyImageRows"

internal val invalidImageCensusSql: String = RuntimeHistoryTableV2.entries.filter { it.application }
    .joinToString(separator = " UNION ALL ", prefix = "SELECT EXISTS(", postfix = ")", transform = ::invalidImageCensusArm)

private val boundedPhysicalRowSelections: Map<RuntimeHistoryTableV2, String> = RuntimeHistoryTableV2.entries.mapNotNull { table ->
    val columns = historyColumnsV2(table)
    if (columns.filter { it.type != RuntimeSqliteTypeV2.INTEGER }.sumOf { it.maximum } >
        NativeHistoryPhysicalReadProfileV2.MAX_ROW_BYTES) return@mapNotNull null
    table to columns.joinToString(",") { column ->
        val name = "`${column.name}`"
        val type = "typeof($name)"
        val expected = column.type.name.lowercase()
        if (column.type == RuntimeSqliteTypeV2.INTEGER) {
            "$type,NULL,CASE WHEN $type='$expected' THEN $name END"
        } else {
            val bytes = "CAST($name AS BLOB)"
            val length = "length($bytes)"
            "$type,$length,CASE WHEN $type='$expected' AND $length BETWEEN ${column.minimum} AND ${column.maximum} THEN $bytes END"
        }
    }
}.toMap()

private fun invalidImageCensusArm(table: RuntimeHistoryTableV2): String {
    val images = "temp.`__rh_image_${table.tag}`"
    val capture = "runtime_history_capture_v2"
    val ordinal = "i.`${NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN}`"
    val side = "i.`${NativeHistoryOwnedSqlV2.IMAGE_SIDE_COLUMN}`"
    val rowId = "i.`${NativeHistoryOwnedSqlV2.IMAGE_ROW_ID_COLUMN}`"
    return """
        SELECT 1 WHERE (SELECT count(*) FROM $images) != (
            SELECT COALESCE(sum((beforeRowId IS NOT NULL)+(afterRowId IS NOT NULL)),0)
            FROM $capture WHERE tableTag=${table.tag}
        ) OR EXISTS (
            SELECT 1 FROM $images AS i
            LEFT JOIN $capture AS c ON c.captureOrdinal=$ordinal AND c.tableTag=${table.tag}
            WHERE c.captureOrdinal IS NULL
                OR typeof($ordinal)!='integer' OR typeof($side)!='integer' OR typeof($rowId)!='integer'
                OR $side NOT IN (0,1)
                OR ($side=0 AND (c.beforeRowId IS NULL OR $rowId!=c.beforeRowId))
                OR ($side=1 AND (c.afterRowId IS NULL OR $rowId!=c.afterRowId))
        )
    """.trimIndent()
}

internal val protectedAuthTables: List<RuntimeHistoryTableV2> = listOf(
    RuntimeHistoryTableV2.ACCOUNT,
    RuntimeHistoryTableV2.POLICY,
    RuntimeHistoryTableV2.ADMISSION,
    RuntimeHistoryTableV2.ACCESS,
)
internal const val frameInventory: String = "SELECT count(*), min(frameId)"
internal const val frameFrom: String = " FROM main.runtime_history_write_frame_v2"
internal const val frameInventorySql: String = "$frameInventory,0,0$frameFrom"
internal val globallyUnmutatedAuthFrameSql: String = "$frameInventory," +
    "EXISTS(SELECT 1 FROM main.runtime_history_capture_v2),$anyImageRows$frameFrom"
internal val unmutatedAuthTablesFrameSql: String = "$frameInventory," +
    "EXISTS(SELECT 1 FROM main.runtime_history_capture_v2 WHERE tableTag IN (" +
    protectedAuthTables.joinToString(",") { it.tag.toString() } + "))," +
    imageRowsExist(protectedAuthTables) + frameFrom

/** Every application table whose rows an ordinary business compare or retained pair reads
 * (including the derived stock index). A rooted commit-phase proof is against the frame's
 * unmutated parent root only, so none of these may hold a same-frame capture. */
internal val commitPhaseBusinessTables: List<RuntimeHistoryTableV2> = listOf(
    RuntimeHistoryTableV2.OPERATION,
    RuntimeHistoryTableV2.JOURNAL,
    RuntimeHistoryTableV2.JOURNAL_FRAGMENT,
    RuntimeHistoryTableV2.AGGREGATE,
    RuntimeHistoryTableV2.CLAIM,
    RuntimeHistoryTableV2.STOCK_POSITION,
    RuntimeHistoryTableV2.STOCK_ALLOCATION,
    RuntimeHistoryTableV2.STOCK_RESERVATION,
    RuntimeHistoryTableV2.STOCK_VALUE,
)

internal val commitPhaseBusinessCaptureSql: String = "SELECT EXISTS(SELECT 1 FROM runtime_history_capture_v2 WHERE tableTag IN (" +
    commitPhaseBusinessTables.joinToString(",") { it.tag.toString() } + "))"

internal val commitPhaseBusinessImageSql: String = commitPhaseBusinessTables
    .joinToString(separator = " UNION ALL ", prefix = "SELECT EXISTS(", postfix = ")") {
        "SELECT 1 FROM temp.`__rh_image_${it.tag}`"
    }

/**
 * Physical SQLite I/O, bounded row metadata preflight, image/capture/tip/version/chunk
 * readers, and chunked payload writer for [RoomRuntimeHistoryFrame].
 */
internal class RoomRuntimeHistoryPhysicalIo(
    private val frame: RoomRuntimeHistoryFrame,
) {
    internal class ProtectedDecisionIntent(
        val intent: NativeHistoryOriginalIntentV2,
        val approvalIssuance: RuntimeActionApprovalIssuanceEvidenceV1?,
        val serialPublication: RuntimeSerialPublicationRequestEvidenceV1?,
    )

    internal inner class PayloadWriter(private val sequence: Long) {
        private val bytes = ByteArray(RuntimeHistoryProfileV2.MAX_CHUNK_BYTES)
        private var used = 0
        var chunks: Int = 0
            private set
        private var total = 0L

        suspend fun append(value: ByteArray) {
            total = historyAddV2(total, value.size.toLong(), RuntimeHistoryProfileV2.MAX_EVENT_BYTES)
            var at = 0
            while (at < value.size) {
                val length = minOf(bytes.size - used, value.size - at)
                value.copyInto(bytes, used, at, at + length)
                used += length
                at += length
                if (used == bytes.size) flush()
            }
        }

        private suspend fun flush() {
            historyCapacityV2(chunks < RuntimeHistoryProfileV2.MAX_EVENT_CHUNKS)
            val value = bytes.copyOf(used)
            val stored = StorageBlobCompressionV1.encodeIfSmaller(value, 64)
            try {
                execute(
                    "INSERT INTO runtime_history_chunk_v2 VALUES(?,?,?,?)",
                    listOf(sequence, chunks, RuntimeHistoryCodecV2.chunkDigest(sequence, chunks, value).value, stored),
                )
            } finally {
                if (stored !== value) stored.fill(0)
                value.fill(0)
                bytes.fill(0)
                used = 0
            }
            chunks++
        }

        suspend fun finish() {
            if (used > 0) flush()
            check(chunks > 0)
        }

        fun clear() {
            bytes.fill(0)
        }
    }

    internal suspend fun scalar(sql: String): Long = frame.connection.usePrepared(sql) { check(it.step()); it.getLong(0) }

    internal suspend fun execute(sql: String, values: List<Any?> = emptyList()) {
        check(frame.checkpointReader.closedSourceReadDepth == 0)
        frame.checkpointReader.clearClosedSourceReadCaches()
        frame.checkpointPointNodes.clearFrameCache()
        frame.connection.usePrepared(sql) { statement ->
            values.forEachIndexed { index, value -> statement.bindHistory(index + 1, value) }
            check(!statement.step())
        }
    }

    /** When the actual capture table is empty, each owned image table must be empty.
     * Verify the entire set each time with one fixed query. */
    internal suspend fun requireEmptyImages() {
        check(scalar(emptyImageCensusSql) == 0L)
    }

    /** The full per-table image inventory is checked, including tables with no captures.
     * Unique (ordinal,side) in the native-owned spool plus exact one-row reads below make
     * these counts a crosswalk, not a count-only completeness claim. */
    internal suspend fun requireImageCensus() {
        check(scalar(invalidImageCensusSql) == 0L)
    }

    internal suspend fun readImage(table: RuntimeHistoryTableV2, ordinal: Long, side: Int): NativeHistoryPhysicalRowV2 =
        readPhysicalRow(
            table,
            "`${NativeHistoryOwnedSqlV2.IMAGE_ROW_ID_COLUMN}`",
            " FROM temp.`__rh_image_${table.tag}` WHERE `${NativeHistoryOwnedSqlV2.IMAGE_ORDINAL_COLUMN}`=? AND `${NativeHistoryOwnedSqlV2.IMAGE_SIDE_COLUMN}`=?",
            listOf(ordinal, side),
        )

    internal suspend fun readRetirementRow(retirementId: DomainId): NativeHistoryPhysicalRowV2 =
        readPhysicalRow(
            RuntimeHistoryTableV2.AUTH_EVENT,
            "rowid",
            " FROM protected_local_auth_event WHERE scope=? AND eventId=?",
            listOf(frame.scopeKey, retirementId.value),
        )

    /** Private source-fixed selections share the exact native column/type/size preflight. */
    internal suspend fun readPhysicalRow(
        table: RuntimeHistoryTableV2,
        rowIdColumn: String,
        suffix: String,
        values: List<Any?>,
    ): NativeHistoryPhysicalRowV2 {
        boundedPhysicalRowSelections[table]?.let { selection ->
            return readBoundedPhysicalRow(table, "SELECT $rowIdColumn,$selection$suffix", values)
        }
        val columns = historyColumnsV2(table)
        // No TEXT/BLOB getter is invoked until the complete row's scalar lengths and types
        // pass the source-fixed cell/row capacities. SQLite NULL is storage type5, wire tag0.
        val metadata = frame.connection.usePrepared(
            "SELECT $rowIdColumn," + columns.joinToString(",") {
                "typeof(`${it.name}`),length(CAST(`${it.name}` AS BLOB)),CASE WHEN typeof(`${it.name}`)='integer' THEN `${it.name}` ELSE NULL END"
            } + suffix,
        ) { statement ->
            values.forEachIndexed { index, value -> statement.bindHistory(index + 1, value) }
            check(statement.step())
            check(statement.getColumnType(0) == 1)
            val rid = statement.getLong(0)
            var total = 0L
            val cells = columns.mapIndexed { index, column ->
                val at = 1 + index * 3
                check(statement.getColumnType(at) == 3)
                val type = when (statement.getText(at)) {
                    "null" -> RuntimeSqliteTypeV2.NULL
                    "integer" -> RuntimeSqliteTypeV2.INTEGER
                    "text" -> RuntimeSqliteTypeV2.TEXT
                    "blob" -> RuntimeSqliteTypeV2.BLOB
                    else -> error("Unexpected original image storage class")
                }
                when (type) {
                    RuntimeSqliteTypeV2.NULL -> {
                        check(column.nullable && statement.isNull(at + 1) && statement.isNull(at + 2))
                        NativeHistoryCellMetadataV2(column.name, type, 0)
                    }
                    RuntimeSqliteTypeV2.INTEGER -> {
                        check(column.type == type && statement.getColumnType(at + 2) == 1)
                        val value = statement.getLong(at + 2)
                        check(value in column.minimum..column.maximum)
                        NativeHistoryCellMetadataV2(column.name, type, 0, value)
                    }
                    else -> {
                        check(column.type == type && statement.getColumnType(at + 1) == 1)
                        val bytes = statement.getLong(at + 1)
                        check(bytes in column.minimum..column.maximum && bytes <= NativeHistoryPhysicalReadProfileV2.MAX_CELL_BYTES)
                        total = historyAddV2(total, bytes, NativeHistoryPhysicalReadProfileV2.MAX_ROW_BYTES)
                        NativeHistoryCellMetadataV2(column.name, type, bytes)
                    }
                }
            }
            check(!statement.step())
            rid to cells
        }
        val cells = mutableListOf<NativeHistoryPhysicalCellV2>()
        try {
            frame.connection.usePrepared(
                "SELECT $rowIdColumn," + columns.joinToString(",") { column ->
                    val name = "`${column.name}`"
                    "typeof($name)," + if (column.type in setOf(RuntimeSqliteTypeV2.TEXT, RuntimeSqliteTypeV2.BLOB)) "CAST($name AS BLOB)" else name
                } + suffix,
            ) { statement ->
                values.forEachIndexed { index, value -> statement.bindHistory(index + 1, value) }
                check(statement.step())
                check(statement.getColumnType(0) == 1 && statement.getLong(0) == metadata.first)
                metadata.second.forEachIndexed { index, expected ->
                    val at = 1 + index * 2
                    check(statement.getText(at) == expected.type.name.lowercase())
                    cells += when (expected.type) {
                        RuntimeSqliteTypeV2.NULL -> {
                            check(statement.isNull(at + 1))
                            NativeHistoryPhysicalCellV2.Null
                        }
                        RuntimeSqliteTypeV2.INTEGER -> {
                            check(statement.getColumnType(at + 1) == 1 && statement.getLong(at + 1) == expected.integerValue)
                            NativeHistoryPhysicalCellV2.Integer(checkNotNull(expected.integerValue))
                        }
                        else -> {
                            check(statement.getColumnType(at + 1) == 4)
                            val bytes = statement.getBlob(at + 1)
                            try {
                                check(bytes.size.toLong() == expected.byteCount)
                                if (expected.type == RuntimeSqliteTypeV2.TEXT) NativeHistoryPhysicalCellV2.Text(bytes)
                                else NativeHistoryPhysicalCellV2.Blob(bytes)
                            } finally {
                                bytes.fill(0)
                            }
                        }
                    }
                }
                check(!statement.step())
            }
            return NativeHistoryPhysicalRowV2(table, metadata.first, cells).also { cells.clear() }
        } finally {
            cells.forEach { cell ->
                when (cell) {
                    is NativeHistoryPhysicalCellV2.Text -> cell.clear()
                    is NativeHistoryPhysicalCellV2.Blob -> cell.clear()
                    else -> Unit
                }
            }
        }
    }

    /** Read from one SQLite cursor when the declared column bounds fit in a row.
     * SQLite suppresses invalid values and the full metadata preflight precedes
     * every payload getter. */
    internal suspend fun readBoundedPhysicalRow(
        table: RuntimeHistoryTableV2,
        sql: String,
        values: List<Any?>,
    ): NativeHistoryPhysicalRowV2 {
        val columns = historyColumnsV2(table)
        val cells = mutableListOf<NativeHistoryPhysicalCellV2>()
        try {
            val observedRowId = frame.connection.usePrepared(sql) { statement ->
                values.forEachIndexed { index, value -> statement.bindHistory(index + 1, value) }
                check(statement.step() && statement.getColumnType(0) == 1)
                val rowId = statement.getLong(0)
                val metadata = columns.mapIndexed { index, column ->
                    val at = 1 + index * 3
                    check(statement.getColumnType(at) == 3)
                    val type = statement.getText(at)
                    if (type == "null") {
                        check(column.nullable && statement.isNull(at + 1) && statement.isNull(at + 2))
                        NativeHistoryCellMetadataV2(column.name, RuntimeSqliteTypeV2.NULL, 0)
                    } else {
                        check(type == column.type.name.lowercase())
                        if (column.type == RuntimeSqliteTypeV2.INTEGER) {
                            check(statement.getColumnType(at + 2) == 1)
                            val number = statement.getLong(at + 2)
                            check(number in column.minimum..column.maximum)
                            NativeHistoryCellMetadataV2(column.name, column.type, 0, number)
                        } else {
                            check(statement.getColumnType(at + 1) == 1 && statement.getColumnType(at + 2) == 4)
                            val size = statement.getLong(at + 1)
                            check(size in column.minimum..column.maximum)
                            NativeHistoryCellMetadataV2(column.name, column.type, size)
                        }
                    }
                }
                metadata.forEachIndexed { index, expected ->
                    cells += when (expected.type) {
                        RuntimeSqliteTypeV2.NULL -> NativeHistoryPhysicalCellV2.Null
                        RuntimeSqliteTypeV2.INTEGER -> NativeHistoryPhysicalCellV2.Integer(checkNotNull(expected.integerValue))
                        else -> {
                            val bytes = statement.getBlob(3 + index * 3)
                            try {
                                check(bytes.size.toLong() == expected.byteCount)
                                if (expected.type == RuntimeSqliteTypeV2.TEXT) NativeHistoryPhysicalCellV2.Text(bytes)
                                else NativeHistoryPhysicalCellV2.Blob(bytes)
                            } finally {
                                bytes.fill(0)
                            }
                        }
                    }
                }
                check(!statement.step())
                rowId
            }
            return NativeHistoryPhysicalRowV2(table, observedRowId, cells).also { cells.clear() }
        } finally {
            cells.forEach { cell ->
                when (cell) {
                    is NativeHistoryPhysicalCellV2.Text -> cell.clear()
                    is NativeHistoryPhysicalCellV2.Blob -> cell.clear()
                    else -> Unit
                }
            }
        }
    }

    internal fun requireCapturedKeys(
        capture: RuntimeHistoryCaptureRowV2,
        before: NativeHistoryPhysicalRowV2?,
        after: NativeHistoryPhysicalRowV2?,
    ) {
        capture.requireShape()
        for ((row, isAfter) in listOf(before to false, after to true)) {
            if (row == null) continue
            val columns = historyColumnsV2(row.table)
            for ((index, name) in row.table.keyColumns.withIndex()) {
                val cell = row.cells[columns.indexOfFirst { it.name == name }]
                val text = if (isAfter) when (index) {
                    0 -> capture.afterKey1; 1 -> capture.afterKey2Text; else -> capture.afterKey3Text
                } else when (index) {
                    0 -> capture.beforeKey1; 1 -> capture.beforeKey2Text; else -> capture.beforeKey3Text
                }
                val integer = if (isAfter) when (index) {
                    1 -> capture.afterKey2Integer; 2 -> capture.afterKey3Integer; else -> null
                } else when (index) {
                    1 -> capture.beforeKey2Integer; 2 -> capture.beforeKey3Integer; else -> null
                }
                when (cell) {
                    is NativeHistoryPhysicalCellV2.Text -> {
                        val bytes = cell.bytes()
                        try {
                            check(integer == null && text != null && bytes.contentEquals(text))
                        } finally {
                            bytes.fill(0)
                        }
                    }
                    is NativeHistoryPhysicalCellV2.Integer -> check(text == null && integer == cell.value)
                    else -> error("Original key storage class changed")
                }
            }
        }
    }

    internal suspend fun readCapture(ordinal: Long): RuntimeHistoryCaptureRowV2 = frame.connection.usePrepared(
        "SELECT * FROM runtime_history_capture_v2 WHERE captureOrdinal=?",
    ) { s ->
        s.bindLong(1, ordinal)
        check(s.step())
        RuntimeHistoryCaptureRowV2(
            s.getLong(0), s.getText(1), s.getLong(2).toInt(), s.getLong(3).toInt(), s.optionalLong(4), s.optionalLong(5),
            s.optionalBlob(6), s.optionalBlob(7), s.optionalLong(8), s.optionalBlob(9), s.optionalLong(10), s.optionalBlob(11),
            s.optionalBlob(12), s.optionalLong(13), s.optionalBlob(14), s.optionalLong(15),
        ).also { check(!s.step()) }
    }

    internal suspend fun readTip(table: RuntimeHistoryTableV2, key: ByteArray): RuntimeHistoryRowTipRowV2? = frame.connection.usePrepared(
        "SELECT * FROM runtime_history_row_tip_v2 WHERE tableTag=? AND `key`=?",
    ) { s ->
        s.bindLong(1, table.tag.toLong())
        s.bindBlob(2, key)
        if (!s.step()) null else RuntimeHistoryRowTipRowV2(
            s.getLong(0).toInt(), s.getBlob(1), s.getLong(2), s.getLong(3), s.getLong(4).toInt(),
            s.getLong(5).toInt(), s.optionalLong(6), s.optionalText(7),
        ).also { check(!s.step()) }
    }

    internal suspend fun readRetirementHeader(sequence: Long): Pair<RuntimeHistoryEventHeaderV2, PayloadDigest> = frame.connection.usePrepared(
        "SELECT typeof(header),length(header),header,typeof(eventDigest),length(eventDigest),eventDigest FROM runtime_history_event_v2 WHERE sequence=?",
    ) { s ->
        s.bindLong(1, sequence)
        check(s.step())
        check(
            s.getText(0) == "blob" && s.getColumnType(1) == 1 &&
                s.getLong(1) in 1L..RuntimeHistoryProfileV2.MAX_HEADER_BYTES.toLong() && s.getColumnType(2) == 4 &&
                s.getText(3) == "text" && s.getColumnType(4) == 1 && s.getLong(4) == 64L && s.getColumnType(5) == 3,
        )
        val bytes = s.getBlob(2)
        try {
            check(bytes.size.toLong() == s.getLong(1))
            (RuntimeHistoryCodecV2.decodeHeader(bytes) to PayloadDigest(s.getText(5))).also { check(!s.step()) }
        } finally {
            bytes.fill(0)
        }
    }

    /** Classify a native final decision using its actual bounded canonical intent, not
     * an SQL purpose or a copied event-digest string. This also binds the dependencies
     * and facts whose digests are inside that native-protected original intent. */
    internal suspend fun readProtectedDecisionIntent(
        header: RuntimeHistoryEventHeaderV2,
        decision: NativeHistoryProtectedFinalDecision,
    ): ProtectedDecisionIntent {
        val capsule = RuntimeHistoryCapsule(header, capsuleOnly = true)
        try {
            val first = (header.imageBytes / RuntimeHistoryProfileV2.MAX_CHUNK_BYTES).toInt()
            for (ordinal in first until header.chunkCount) {
                val chunk = frame.connection.usePrepared(
                    "SELECT typeof(digest),length(digest),digest,typeof(bytes),length(bytes),bytes " +
                        "FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?",
                ) { s ->
                    s.bindLong(1, header.sequence)
                    s.bindLong(2, ordinal.toLong())
                    check(s.step())
                    check(
                        s.getText(0) == "text" && s.getColumnType(1) == 1 && s.getLong(1) == 64L &&
                            s.getColumnType(2) == 3 && s.getText(3) == "blob" && s.getColumnType(4) == 1 &&
                            s.getLong(4) in 1L..RuntimeHistoryProfileV2.MAX_CHUNK_BYTES.toLong() && s.getColumnType(5) == 4,
                    )
                    val stored = s.getBlob(5)
                    val bytes = try {
                        check(stored.size.toLong() == s.getLong(4))
                        StorageBlobCompressionV1.decodeHistoryChunk(stored)
                    } catch (failure: Throwable) {
                        stored.fill(0)
                        throw failure
                    }
                    if (bytes !== stored) stored.fill(0)
                    try {
                        val digest = s.getText(2)
                        check(RuntimeHistoryCodecV2.chunkDigest(header.sequence, ordinal, bytes).value == digest && !s.step())
                        RuntimeHistoryChunkRowV2(header.sequence, ordinal, digest, bytes)
                    } catch (failure: Throwable) {
                        bytes.fill(0)
                        throw failure
                    }
                }
                try {
                    capsule.append(chunk)
                } finally {
                    chunk.bytes.fill(0)
                }
            }
            val intent = capsule.finish()
            check(
                sha256(capsule.intent) == decision.originalIntentDigest &&
                    intent.originalRequestId == decision.declaration.originalRequestId &&
                    intent.originalRequestDigest == decision.declaration.originalRequestDigest &&
                    intent.originalActorId == decision.declaration.actorId,
            )
            val issuance = if (intent.purposeTag == RuntimeWritePurposeV2.APPROVAL_ISSUE.tag) {
                check(RuntimeActionApprovalEvidenceCodec.hasIssuanceProfile(capsule.facts))
                val evidence = RuntimeActionApprovalEvidenceCodec.decodeIssuance(capsule.facts)
                check(
                    header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.APPROVAL_ISSUE && header.changeCount == 4 &&
                        evidence.requestor.scope == frame.coordinates.scope && intent.originalRequestId == evidence.approvalId &&
                        intent.originalActorId == evidence.requestor.actorId && intent.originalOperationId == null && intent.resources.isEmpty() &&
                        intent.originalRequestDigest == evidence.value().issueRequestDigest && decision.declaration == evidence.protectedFinalDeclaration(),
                )
                val dependencies = RuntimeActionApprovalEvidenceCodec.dependencies(evidence)
                try {
                    check(dependencies.contentEquals(capsule.dependencies))
                } finally {
                    dependencies.fill(0)
                }
                evidence
            } else null
            val serial = if (intent.purposeTag == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST.tag) {
                val evidence = RuntimeSerialPublicationRequestEvidenceCodec.decode(capsule.facts)
                val request = evidence.requestValue()
                check(
                    header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && header.changeCount == 1 &&
                        request.scope == frame.coordinates.scope && request.originalAllocationDigest == frame.native.original.record.allocation.digest &&
                        intent.originalRequestId == request.requestId && intent.originalActorId == evidence.authorization.actorId &&
                        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == evidence.semanticDigest &&
                        decision.declaration == evidence.protectedFinalDeclaration(),
                )
                val dependencies = RuntimeSerialPublicationRequestEvidenceCodec.dependencies(evidence)
                try {
                    check(dependencies.contentEquals(capsule.dependencies))
                } finally {
                    dependencies.fill(0)
                }
                evidence
            } else null
            return ProtectedDecisionIntent(intent, issuance, serial)
        } finally {
            capsule.clear()
        }
    }

    internal suspend fun readVersion(sequence: Long, ordinal: Int): RuntimeHistoryRowVersionRowV2 = frame.connection.usePrepared(
        "SELECT * FROM runtime_history_row_version_v2 WHERE sequence=? AND ordinal=?",
    ) { s ->
        s.bindLong(1, sequence)
        s.bindLong(2, ordinal.toLong())
        check(s.step())
        RuntimeHistoryRowVersionRowV2(
            s.getLong(0), s.getLong(1).toInt(), s.getLong(2).toInt(), s.getBlob(3), s.getLong(4), s.optionalLong(5),
            s.optionalInt(6), s.optionalLong(7), s.getLong(8).toInt(), s.optionalLong(9), s.optionalText(10), s.optionalLong(11),
            s.optionalText(12), s.getLong(13).toInt(), s.optionalLong(14), s.optionalInt(15),
        ).also { check(!s.step()) }
    }

    internal suspend fun streamVersions(
        sequence: Long,
        expectedCount: Int,
        consume: (RuntimeHistoryRowVersionRowV2) -> Unit,
    ) = frame.connection.usePrepared(
        "SELECT * FROM runtime_history_row_version_v2 WHERE sequence=? ORDER BY ordinal ASC",
    ) { s ->
        s.bindLong(1, sequence)
        var at = 0
        while (s.step()) {
            check(at < expectedCount)
            val row = RuntimeHistoryRowVersionRowV2(
                s.getLong(0), s.getLong(1).toInt(), s.getLong(2).toInt(), s.getBlob(3),
                s.getLong(4), s.optionalLong(5), s.optionalInt(6), s.optionalLong(7), s.getLong(8).toInt(),
                s.optionalLong(9), s.optionalText(10), s.optionalLong(11), s.optionalText(12), s.getLong(13).toInt(),
                s.optionalLong(14), s.optionalInt(15),
            )
            check(row.sequence == sequence && row.ordinal == at)
            consume(row)
            at++
        }
        check(at == expectedCount)
    }

    internal suspend fun streamChunks(
        sequence: Long,
        expectedCount: Int,
        consume: (RuntimeHistoryChunkRowV2) -> Unit,
    ) = frame.connection.usePrepared(
        "SELECT ordinal,digest,bytes FROM runtime_history_chunk_v2 WHERE sequence=? ORDER BY ordinal ASC",
    ) { s ->
        s.bindLong(1, sequence)
        var at = 0
        while (s.step()) {
            check(at < expectedCount)
            val ordinal = s.getLong(0).toInt()
            check(ordinal == at)
            val stored = s.getBlob(2)
            val plain = try {
                StorageBlobCompressionV1.decodeHistoryChunk(stored)
            } catch (failure: Throwable) {
                stored.fill(0)
                throw failure
            }
            if (plain !== stored) stored.fill(0)
            consume(RuntimeHistoryChunkRowV2(sequence, ordinal, s.getText(1), plain))
            at++
        }
        check(at == expectedCount)
    }

    internal suspend fun <T> foodCheckFixedPhysical(
        table: RuntimeHistoryTableV2,
        suffix: String,
        values: List<Any?>,
        decode: (RuntimeHistoryRowViewV2) -> T,
    ): T {
        frame.body()
        check(currentCoroutineContext() == frame.coroutineContext)
        val physical = readPhysicalRow(table, "rowid", suffix, values)
        val row = RuntimeHistoryRowViewV2(physical)
        return try {
            decode(row)
        } finally {
            row.clear()
        }
    }

    internal suspend fun foodCheckHistoryHead(): RuntimeHistoryHeadRowV2 =
        foodCheckFixedPhysical(RuntimeHistoryTableV2.HEAD, " FROM runtime_history_head_v2 WHERE singleton=1", emptyList()) { it.head() }

    internal suspend fun historicalSourcePrefixCensus(through: Long): RoomHistoricalSourcePrefixCensus {
        frame.body()
        check(currentCoroutineContext() == frame.coroutineContext && through in 1 until frame.originalParent.historySequence)
        return frame.connection.usePrepared(
            "SELECT (SELECT count(*) FROM runtime_history_event_v2 WHERE sequence<=?)," +
                "(SELECT count(*) FROM runtime_history_row_version_v2 WHERE sequence<=?)," +
                "(SELECT count(*) FROM runtime_history_chunk_v2 WHERE sequence<=?)",
        ) { statement ->
            for (index in 1..3) statement.bindLong(index, through)
            check(statement.step())
            val counts = RoomHistoricalSourcePrefixCensus(statement.getLong(0), statement.getLong(1), statement.getLong(2))
            check(!statement.step())
            counts
        }
    }

    internal suspend fun foodCheckHistoryEvent(sequence: Long): RuntimeHistoryEventRowV2 =
        foodCheckFixedPhysical(RuntimeHistoryTableV2.EVENT, " FROM runtime_history_event_v2 WHERE sequence=?", listOf(sequence)) { it.event() }

    internal suspend fun foodCheckHistoryVersion(sequence: Long, ordinal: Int): RuntimeHistoryRowVersionRowV2 =
        foodCheckFixedPhysical(
            RuntimeHistoryTableV2.ROW_VERSION,
            " FROM runtime_history_row_version_v2 WHERE sequence=? AND ordinal=?",
            listOf(sequence, ordinal),
        ) { it.version() }

    internal suspend fun foodCheckHistoryTip(table: RuntimeHistoryTableV2, key: ByteArray): RuntimeHistoryRowTipRowV2 {
        check(table.application)
        return foodCheckFixedPhysical(
            RuntimeHistoryTableV2.ROW_TIP,
            " FROM runtime_history_row_tip_v2 WHERE tableTag=? AND `key`=?",
            listOf(table.tag, key),
        ) { it.tip() }
    }

    internal suspend fun foodCheckHistoryCurrentRow(table: RuntimeHistoryTableV2, rowId: Long): NativeHistoryPhysicalRowV2 {
        frame.body()
        check(currentCoroutineContext() == frame.coroutineContext && table.application)
        // Table and columns derive only from the native registry and authenticated descriptor.
        return readPhysicalRow(table, "rowid", " FROM `${table.sqlName}` WHERE rowid=?", listOf(rowId))
    }

    internal suspend fun foodCheckHistoryCensus(): RoomFoodCheckNativeCensus {
        frame.body()
        check(currentCoroutineContext() == frame.coroutineContext)
        return RoomFoodCheckNativeCensus(
            scalar("SELECT count(*) FROM runtime_history_head_v2"),
            scalar("SELECT count(*) FROM runtime_history_event_v2"),
            scalar("SELECT count(*) FROM runtime_history_row_version_v2"),
            scalar("SELECT count(*) FROM runtime_history_chunk_v2"),
            scalar("SELECT count(*) FROM runtime_history_row_tip_v2"),
            RuntimeHistoryTableV2.entries.filter { it.application }.associateWith { scalar("SELECT count(*) FROM `${it.sqlName}`") },
        )
    }
}

internal fun SQLiteStatement.bindHistory(index: Int, value: Any?) {
    when (value) {
        null -> bindNull(index)
        is String -> bindText(index, value)
        is Long -> bindLong(index, value)
        is Int -> bindLong(index, value.toLong())
        is ByteArray -> bindBlob(index, value)
        else -> error("Unsupported history scalar")
    }
}

internal fun SQLiteStatement.optionalLong(column: Int): Long? = if (isNull(column)) null else getLong(column)
internal fun SQLiteStatement.optionalInt(column: Int): Int? = optionalLong(column)?.toInt()
internal fun SQLiteStatement.optionalText(column: Int): String? = if (isNull(column)) null else getText(column)
internal fun SQLiteStatement.optionalBlob(column: Int): ByteArray? = if (isNull(column)) null else getBlob(column)
internal fun clearCapture(c: RuntimeHistoryCaptureRowV2) {
    listOf(c.beforeKey1, c.beforeKey2Text, c.beforeKey3Text, c.afterKey1, c.afterKey2Text, c.afterKey3Text).forEach { it?.fill(0) }
}
