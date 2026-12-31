package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY

internal const val SQLITE_OPEN_URI_FLAG: Int = 0x00000040

/**
 * Formats a canonical SQLite URI with `?immutable=1` for read-only inspection of stopped
 * snapshots or staged restore candidates without creating WAL/SHM sidecars.
 */
internal fun sqliteImmutableReadOnlyUri(path: String): String {
    val normalized = path.replace('\\', '/')
    return buildString(normalized.length + 24) {
        append("file:")
        if (!normalized.startsWith("/")) append('/')
        for (ch in normalized) {
            when (ch) {
                '%' -> append("%25")
                '?' -> append("%3F")
                '#' -> append("%23")
                else -> append(ch)
            }
        }
        append("?immutable=1")
    }
}

/**
 * Opens an immutable read-only SQLite connection with `PRAGMA trusted_schema=OFF` applied
 * immediately before any schema/table query runs on untrusted or restored database files.
 */
internal fun openSqliteImmutableReadOnly(path: String, extraFlags: Int = 0): SQLiteConnection {
    val conn = BundledSQLiteDriver().open(
        sqliteImmutableReadOnlyUri(path),
        SQLITE_OPEN_READONLY or SQLITE_OPEN_URI_FLAG or extraFlags,
    )
    return try {
        conn.execSql("PRAGMA trusted_schema=OFF")
        conn
    } catch (failure: Throwable) {
        runCatching { conn.close() }
        throw failure
    }
}
