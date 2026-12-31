package com.ukkera.pos.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query

// The original four-table DAO stays usable by a genuinely generated v2 database. Invalid
// storage is reported as such, never filtered away into an apparently missing issuance.
@Dao
internal interface LocalAccessIssuanceDao {
    @Query("SELECT COALESCE(length(ciphertextAndTag), -1) AS ciphertextByteCount, CASE WHEN " +
        PROTECTED_ENVELOPE_STORAGE_TEST +
        " AND typeof(sessionId)='text' AND length(CAST(sessionId AS BLOB))=36" +
        " AND instr(CAST(sessionId AS BLOB), x'00')=0 AND revision=0" +
        " THEN 1 ELSE 0 END AS storageValid, " +
        "CASE WHEN typeof(revision)='integer' AND revision=0 THEN revision ELSE -1 END AS revision " +
        "FROM protected_local_access_issuance WHERE scope=:scope AND sessionId=:sessionId")
    suspend fun metadata(scope: String, sessionId: String): LocalSecurityMetadata?

    @Query("SELECT * FROM protected_local_access_issuance WHERE scope=:scope AND sessionId=:sessionId")
    suspend fun read(scope: String, sessionId: String): ProtectedLocalAccessIssuanceRow?

    /** Internal inert primitive only; no replacement, rotation, provisioning or login endpoint. */
    @Insert suspend fun insert(row: ProtectedLocalAccessIssuanceRow)
}
