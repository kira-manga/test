package com.ukkera.pos.security

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Self-authored, NOT independent; DNR v1.0.0. Controlled in-memory SQLite metadata
 * only. Random ciphertext is never authenticated/opened, and no native owner, current
 * membership, actual source, signed original or authority is established here. */
class OwnedAdmissionCiphertextReaderSupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString(16).padStart(12, '0'))
    private val scope = BranchScope(id(0x501), id(0x502), id(0x503))
    private val scopeText = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}"
    private val key = ProtectedStorageKeyReference(id(0x504))
    private val nonce = ByteArray(12) { it.toByte() }
    private val ciphertext = ByteArray(17) { (it + 1).toByte() }

    private fun database(block: (SQLiteConnection) -> Unit) {
        BundledSQLiteDriver().open(":memory:").use { connection ->
            // Deliberately no affinities/constraints: malformed storage classes must be
            // refused by the reader, not silently coerced or rejected by this test table.
            connection.prepare("CREATE TABLE protected_device_admission(scope,deviceId,schemaVersion," +
                "formatVersion,algorithm,revision,keyId,nonce,ciphertextAndTag)").use { it.step() }
            insert(connection, id(0x505))
            block(connection)
        }
    }

    private fun insert(connection: SQLiteConnection, device: DomainId) {
        connection.prepare("INSERT INTO protected_device_admission VALUES(?,?,?,?,?,?,?,?,?)").use {
            it.bindText(1, scopeText); it.bindText(2, device.value); it.bindLong(3, 1); it.bindLong(4, 1)
            it.bindText(5, ProtectedLocalStorageFormat.ALGORITHM); it.bindLong(6, 0)
            it.bindText(7, key.keyId.value); it.bindBlob(8, nonce); it.bindBlob(9, ciphertext)
            it.step()
        }
    }

    @Test fun exactEnvelopeBytesAndBindingSurviveWithoutOpeningCiphertext() = database { connection ->
        val rows = OwnedDeviceAdmissionCiphertextReaderV1.read(connection, scope, key)
        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals(ProtectedLocalRecordKey.Admission(scope, id(0x505)), row.binding.key)
        assertEquals(Revision(0), row.binding.revision)
        assertEquals(key, row.keyReference)
        assertContentEquals(nonce, row.copyNonce())
        assertContentEquals(ciphertext, row.copyCiphertextAndTag())
        row.copyNonce().fill(0); row.copyCiphertextAndTag().fill(0)
        assertContentEquals(nonce, row.copyNonce()); assertContentEquals(ciphertext, row.copyCiphertextAndTag())
    }

    @Test fun malformedStorageMetadataAndBindingsAreRefused() {
        val mutations = listOf("schemaVersion='one'", "schemaVersion=0", "formatVersion=2",
            "algorithm='AES-128-GCM'", "revision=-1", "revision='0'", "deviceId='not-a-uuid'",
            "keyId='${id(0x599).value}'", "scope='${id(0x599).value}/${scope.companyId.value}/${scope.branchId.value}'",
            "nonce=zeroblob(11)", "nonce=zeroblob(13)", "ciphertextAndTag=zeroblob(16)",
            "ciphertextAndTag=zeroblob(16401)", "ciphertextAndTag='not a blob'", "nonce=NULL")
        for (mutation in mutations) database { connection ->
            connection.prepare("UPDATE protected_device_admission SET $mutation").use { it.step() }
            assertFailsWith<IllegalStateException>(mutation) {
                OwnedDeviceAdmissionCiphertextReaderV1.read(connection, scope, key)
            }
        }
    }

    @Test fun invalidBlobMetadataIsRejectedBeforeAnyBlobPayloadGetter() {
        for (mutation in listOf("nonce=zeroblob(13)", "ciphertextAndTag=zeroblob(16401)")) database { real ->
            real.prepare("UPDATE protected_device_admission SET $mutation").use { it.step() }
            var blobReads = 0
            val observed = object : SQLiteConnection by real {
                override fun prepare(sql: String): SQLiteStatement {
                    val statement = real.prepare(sql)
                    return object : SQLiteStatement by statement {
                        override fun getBlob(index: Int): ByteArray { blobReads++; return statement.getBlob(index) }
                    }
                }
            }
            assertFailsWith<IllegalStateException> { OwnedDeviceAdmissionCiphertextReaderV1.read(observed, scope, key) }
            assertEquals(0, blobReads)
        }
    }

    @Test fun emptyDuplicateAndOverCapacityCensusesCannotBeNormalizedOrTruncated() {
        database { connection ->
            connection.prepare("DELETE FROM protected_device_admission").use { it.step() }
            assertFailsWith<IllegalStateException> { OwnedDeviceAdmissionCiphertextReaderV1.read(connection, scope, key) }
        }
        database { connection ->
            insert(connection, id(0x505))
            assertFailsWith<IllegalStateException> { OwnedDeviceAdmissionCiphertextReaderV1.read(connection, scope, key) }
        }
        database { connection ->
            repeat(255) { insert(connection, id(0x600 + it)) }
            assertEquals(256, OwnedDeviceAdmissionCiphertextReaderV1.read(connection, scope, key).size)
            insert(connection, id(0x800))
            assertFailsWith<IllegalStateException> { OwnedDeviceAdmissionCiphertextReaderV1.read(connection, scope, key) }
        }
    }
}
