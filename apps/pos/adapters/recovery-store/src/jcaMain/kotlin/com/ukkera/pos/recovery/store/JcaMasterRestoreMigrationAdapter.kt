package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Genuine SQLite-backed migration runner operating exclusively on a verified HELD restore
 * candidate inside [FileMasterRestoreTarget] (#54, #206).
 *
 * Enforces `PRAGMA journal_mode=TRUNCATE`, `PRAGMA synchronous=FULL`, `PRAGMA foreign_keys=ON`,
 * `PRAGMA integrity_check=ok`, `PRAGMA foreign_key_check` empty, disables `branch_authority.writable`
 * (never grants writer authority!), records schema upgrade atomically, fsyncs both database and
 * `migration-record.json`, and returns exact post-migration SHA-256 and identity hash.
 */
public class JcaSqliteHeldCandidateMigrationRunner(
    private val restoreDirectory: File,
    private val targetRoomIdentityHash: String,
    private val applySchemaSql: (SQLiteConnection, Int, Int) -> Unit = { _, _, _ -> },
) : MasterHeldCandidateMigrationRunner {
    init {
        require(restoreDirectory.isAbsolute)
        require(targetRoomIdentityHash.length == 32 && targetRoomIdentityHash.all(::lowerHexChar))
    }

    override suspend fun migrateHeldCandidate(
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterMigrationExecutionResult = withContext(Dispatchers.IO) {
        require(fromSchemaVersion in 1..toSchemaVersion) { "Downgrade is forbidden" }
        val candidateDir = File(restoreDirectory, FileMasterRestoreTarget.CANDIDATE)
        val dbFile = File(candidateDir, FileMasterRestoreTarget.DATABASE)
        val heldFile = File(candidateDir, FileMasterRestoreTarget.HELD)
        check(candidateDir.isDirectory && dbFile.isFile && heldFile.isFile) { "Held restore candidate missing" }

        BundledSQLiteDriver().open(dbFile.absolutePath, SQLITE_OPEN_READWRITE).use { conn ->
            conn.execSql("PRAGMA trusted_schema=OFF")
            check(conn.queryText("PRAGMA journal_mode=TRUNCATE").lowercase() == "truncate")
            conn.execSql("PRAGMA synchronous=FULL")
            conn.execSql("PRAGMA foreign_keys=ON")
            check(conn.queryText("PRAGMA integrity_check") == "ok") { "SQLite integrity_check failed" }
            conn.prepare("PRAGMA foreign_key_check").use { stmt ->
                check(!stmt.step()) { "SQLite foreign_key_check failed" }
            }
            val actualVersion = conn.queryLong("PRAGMA main.user_version").toInt()
            check(actualVersion == fromSchemaVersion) { "Unexpected candidate schema version: $actualVersion != $fromSchemaVersion" }

            conn.execSql("BEGIN IMMEDIATE")
            try {
                if (fromSchemaVersion < toSchemaVersion) {
                    applySchemaSql(conn, fromSchemaVersion, toSchemaVersion)
                    conn.execSql("PRAGMA user_version = $toSchemaVersion")
                    conn.prepare("UPDATE room_master_table SET identity_hash = ? WHERE id = 42").use { stmt ->
                        stmt.bindText(1, targetRoomIdentityHash)
                        stmt.step()
                    }
                }
                // Fail-closed: restored database must NEVER remain writable in branch_authority.
                val hasBranchAuthority = conn.prepare(
                    "SELECT 1 FROM sqlite_master WHERE type='table' AND name='branch_authority'",
                ).use { it.step() }
                if (hasBranchAuthority) {
                    conn.execSql("UPDATE branch_authority SET writable = 0")
                }
                conn.execSql("COMMIT")
            } catch (failure: Throwable) {
                runCatching { conn.execSql("ROLLBACK") }
                throw failure
            }

            check(conn.queryText("PRAGMA integrity_check") == "ok") { "Post-migration integrity_check failed" }
            conn.prepare("PRAGMA foreign_key_check").use { stmt ->
                check(!stmt.step()) { "Post-migration foreign_key_check failed" }
            }
            check(conn.queryLong("PRAGMA main.user_version").toInt() == toSchemaVersion)
        }

        // Force durability of the migrated database before recording the migration receipt.
        RandomAccessFile(dbFile, "rw").use { it.fd.sync() }
        val (_, migratedSha) = FileMasterStateSnapshot.measure(dbFile)
        val (observedVersion, observedIdentity) = FileMasterStateSnapshot.readSchema(dbFile)
        check(observedVersion == toSchemaVersion)
        val result = MasterMigrationExecutionResult(
            targetSchemaVersion = observedVersion,
            migratedSha256 = migratedSha,
            migratedRoomIdentityHash = observedIdentity,
        )
        val recordBytes = recordWriter(buildRecord(result))
        val migrationFile = File(candidateDir, MIGRATION_RECORD_FILE)
        FileOutputStream(migrationFile).use { out ->
            out.write(recordBytes)
            out.flush()
            out.fd.sync()
        }
        runCatching { RandomAccessFile(candidateDir, "r").use { it.fd.sync() } }
        result
    }

    public companion object {
        public const val MIGRATION_RECORD_FILE: String = "migration-record.json"
    }
}

private fun SQLiteConnection.execSql(sql: String) {
    prepare(sql).use { it.step() }
}

private fun SQLiteConnection.queryLong(sql: String): Long =
    prepare(sql).use { check(it.step()); it.getLong(0) }

private fun SQLiteConnection.queryText(sql: String): String =
    prepare(sql).use { check(it.step()); it.getText(0) }
