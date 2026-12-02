package com.ukkera.pos.security

import androidx.sqlite.SQLiteConnection
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Fixed DATA selection. Production calls this only from the actual driver's guarded
 * current transaction; this helper does not prove native ownership or authorize effects.
 * Every TEXT/BLOB length and storage class is checked before a payload getter. */
internal object OwnedDeviceAdmissionCiphertextReaderV1 {
    fun read(connection: SQLiteConnection, scope: BranchScope,
        key: ProtectedStorageKeyReference): List<SealedLocalRecord> {
        val count = connection.prepare("SELECT count(*) FROM protected_device_admission").use {
            check(it.step() && it.getColumnType(0) == 1)
            val n = it.getLong(0); check(n in 1..256 && !it.step()); n.toInt()
        }
        val ids = connection.prepare("SELECT rowid FROM protected_device_admission ORDER BY scope,deviceId").use {
            val rows = ArrayList<Long>(count)
            while (it.step()) {
                check(rows.size < count && it.getColumnType(0) == 1)
                rows += it.getLong(0).also { row -> check(row > 0L) }
            }
            check(rows.size == count); rows
        }
        val columns = NativeHistoryPhysicalReadProfileV2.columns(NativeHistoryTableV2.ADMISSION)
        val metadataSql = "SELECT " + columns.joinToString(",") {
            "typeof(`${it.name}`),length(CAST(`${it.name}` AS BLOB))," +
                "CASE WHEN typeof(`${it.name}`)='integer' THEN `${it.name}` ELSE NULL END"
        } + " FROM protected_device_admission WHERE rowid=?"
        val dataSql = "SELECT " + columns.joinToString(",") { "`${it.name}`" } +
            " FROM protected_device_admission WHERE rowid=?"
        val scopeText = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}"
        return ids.map { rowId ->
            val observed = connection.prepare(metadataSql).use { statement ->
                statement.bindLong(1, rowId); check(statement.step())
                val cells = columns.mapIndexed { index, column ->
                    val at = index * 3
                    check(statement.getColumnType(at) == 3)
                    val type = statement.getText(at)
                    val expected = when (column.type) {
                        NativeHistorySqliteTypeV2.INTEGER -> "integer"
                        NativeHistorySqliteTypeV2.TEXT -> "text"
                        NativeHistorySqliteTypeV2.BLOB -> "blob"
                        else -> error("Unsupported admission cell")
                    }
                    check(type == expected && statement.getColumnType(at + 1) == 1)
                    val amount = if (column.type == NativeHistorySqliteTypeV2.INTEGER) {
                        check(statement.getColumnType(at + 2) == 1); statement.getLong(at + 2)
                    } else {
                        check(statement.isNull(at + 2)); statement.getLong(at + 1)
                    }
                    check(amount in column.minimum..column.maximum)
                    amount
                }
                check(!statement.step()); cells
            }
            connection.prepare(dataSql).use { statement ->
                statement.bindLong(1, rowId); check(statement.step())
                val text = HashMap<String, String>(); val integers = HashMap<String, Long>()
                val blobs = HashMap<String, ByteArray>()
                try {
                    columns.forEachIndexed { index, column ->
                        check(statement.getColumnType(index) == column.type.tag)
                        when (column.type) {
                            NativeHistorySqliteTypeV2.INTEGER -> integers[column.name] = statement.getLong(index).also {
                                check(it == observed[index])
                            }
                            NativeHistorySqliteTypeV2.TEXT -> {
                                val value = statement.getText(index)
                                val bytes = value.encodeToByteArray(throwOnInvalidSequence = true)
                                try { check(bytes.size.toLong() == observed[index]) } finally { bytes.fill(0) }
                                check(column.exactText == null || value == column.exactText)
                                text[column.name] = value
                            }
                            NativeHistorySqliteTypeV2.BLOB -> {
                                val bytes = statement.getBlob(index); blobs[column.name] = bytes
                                check(bytes.size.toLong() == observed[index])
                            }
                            else -> error("Unsupported admission cell")
                        }
                    }
                    check(!statement.step() && text.getValue("scope") == scopeText &&
                        DomainId(text.getValue("keyId")) == key.keyId)
                    val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.Admission(scope,
                        DomainId(text.getValue("deviceId"))), Revision(integers.getValue("revision")))
                    SealedLocalRecord(binding, key, blobs.getValue("nonce"), blobs.getValue("ciphertextAndTag"))
                } finally { blobs.values.forEach { it.fill(0) } }
            }
        }.also { rows ->
            check(rows.map { it.binding.key.recordId }.distinct().size == rows.size &&
                rows.map { it.binding.key.recordId.value } == rows.map { it.binding.key.recordId.value }.sorted())
        }
    }
}
