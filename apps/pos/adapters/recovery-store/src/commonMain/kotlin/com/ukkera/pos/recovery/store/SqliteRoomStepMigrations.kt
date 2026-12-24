package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import com.ukkera.pos.security.NativeHistoryOwnedSqlV2
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.security.NativeHistoryTableV2

/**
 * Generated Room schema identities exported under
 * `core/database/schemas/com.ukkera.pos.database.MasterRoomDatabase/{7,8,9,10}.json`.
 */
public object MasterRoomSchemaMigrationRegistry {
    public const val ROOM_7_IDENTITY: String = "a06a6ac54e0e94955d5e8ccb3236db07"
    public const val ROOM_8_IDENTITY: String = "0469a73b6b2fbc64c216409a3e72daf8"
    public const val ROOM_9_IDENTITY: String = "b5ec656e50ee8f7500033aa642016395"
    public const val ROOM_10_IDENTITY: String = "23be03e7b60a5aa0d98e14a54b23cf65"

    public const val TARGET_SCHEMA_VERSION: Int = NativeHistoryPhysicalReadProfileV2.ROOM_SCHEMA_VERSION

    public val supportedIdentities: Map<Int, String> = mapOf(
        7 to ROOM_7_IDENTITY,
        8 to ROOM_8_IDENTITY,
        9 to ROOM_9_IDENTITY,
        10 to ROOM_10_IDENTITY,
    )
}

/**
 * Pure [SQLiteConnection] step migrations for Master Room schemas 7 -> 8 -> 9 -> 10.
 * Shared across JVM, Android, and iOS backup restore migration runners.
 */
internal fun applyRoomStepMigration(conn: SQLiteConnection, fromVersion: Int, toVersion: Int) {
    val hasOwnedGuards = conn.hasSqliteObject("trigger", "__rh_guard_1_update")
    when (fromVersion to toVersion) {
        7 to 8 -> {
            if (conn.hasSqliteObject("table", "runtime_history_state_node_v1")) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Unexpected preexisting runtime_history_state_node_v1 in schema 7",
                )
            }
            conn.execSql(
                "CREATE TABLE `runtime_history_state_node_v1` " +
                    "(`digest` TEXT NOT NULL, `bytes` BLOB NOT NULL, PRIMARY KEY(`digest`))",
            )
        }
        8 to 9 -> {
            if (conn.hasSqliteObject("table", "runtime_history_ordinary_commit_witness_v1")) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Unexpected preexisting runtime_history_ordinary_commit_witness_v1 in schema 8",
                )
            }
            conn.execSql(
                "CREATE TABLE `runtime_history_ordinary_commit_witness_v1` " +
                    "(`singleton` INTEGER NOT NULL, `sequence` INTEGER NOT NULL, `bytes` BLOB NOT NULL, PRIMARY KEY(`singleton`))",
            )
            if (hasOwnedGuards) {
                installOwnedGuardsForTable(conn, NativeHistoryTableV2.ORDINARY_COMMIT_WITNESS.sqlName)
            }
        }
        9 to 10 -> {
            if (!conn.hasSqliteObject("table", "runtime_history_state_node_v1")) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Missing runtime_history_state_node_v1 in schema 9",
                )
            }
            val existingColumns = conn.tableColumns("runtime_history_state_node_v1").map { it.name }
            if (existingColumns != listOf("digest", "bytes")) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Unexpected runtime_history_state_node_v1 columns in schema 9: $existingColumns",
                )
            }
            val legacyRows = conn.queryLong("SELECT count(*) FROM `runtime_history_state_node_v1`")
            if (legacyRows != 0L) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Non-empty legacy digest-only runtime_history_state_node_v1 rows cannot map to v10 locations",
                )
            }
            conn.execSql("DROP TABLE `runtime_history_state_node_v1`")
            conn.execSql(
                "CREATE TABLE `runtime_history_state_node_v1` " +
                    "(`location` BLOB NOT NULL, `digest` TEXT NOT NULL, `bytes` BLOB NOT NULL, PRIMARY KEY(`location`))",
            )
            if (hasOwnedGuards) {
                installOwnedGuardsForTable(conn, NativeHistoryTableV2.STATE_NODE.sqlName)
            }
        }
        else -> throw MasterRestoreMigrationException(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            "No defined Room migration step from $fromVersion to $toVersion",
        )
    }
}

private fun installOwnedGuardsForTable(conn: SQLiteConnection, tableName: String) {
    for ((name, guard) in NativeHistoryOwnedSqlV2.persistentGuards) {
        if (guard.table != tableName) continue
        if (conn.hasSqliteObject("trigger", name)) {
            conn.execSql("DROP TRIGGER `$name`")
        }
        conn.execSql(requireNotNull(guard.sql))
    }
}
