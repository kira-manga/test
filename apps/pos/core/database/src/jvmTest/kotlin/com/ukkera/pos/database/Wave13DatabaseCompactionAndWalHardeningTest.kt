package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.Transactor
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.JournalPosition
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryCheckpoint
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.recovery.RecoveryHoldReason
import com.ukkera.pos.recovery.RecoveryResourceHold
import com.ukkera.pos.recovery.RecoveryResourceSelector
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

class Wave13DatabaseCompactionAndWalHardeningTest {

    @Test
    fun compactionDetectsRealActiveHoldsInBranchAuthorityRecoveryJson() = runBlocking {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val scopeKey = TEST_SCOPE.storageKey()
            val authority = TEST_AUTHORITY
            val installationId = testId(901)
            val now = UtcInstant.parseCanonical("2026-12-14T10:00:00Z")

            // Clean initiallyProvisioned branch_authority reports hasActiveHolds == false.
            val cleanStatus = LocalMasterCompactionSupportV1.inspectStatus(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
            )
            assertFalse(cleanStatus.hasActiveHolds)
            assertNull(cleanStatus.eligibleFirstSequence)

            // Persist a genuine RecoveryResourceHold in branch_authority.recoveryJson.
            val holdId = testId(902)
            val heldState = RecoveryAdmissionState.initiallyProvisioned(TEST_SCOPE.branchId).copy(
                revision = Revision(1),
                incidentId = holdId,
                sourceCheckpoint = RecoveryCheckpoint(
                    checkpointId = testId(903),
                    position = JournalPosition(TEST_SCOPE.branchId, authority, JournalSequence(0L)),
                    manifestSha256 = "a".repeat(64),
                ),
                holds = listOf(
                    RecoveryResourceHold(
                        holdId = holdId,
                        selectors = listOf(RecoveryResourceSelector.WholeBranch),
                        reason = RecoveryHoldReason.RESTORED_STATE_NOT_TRUSTWORTHY,
                        createdRevision = Revision(1),
                    ),
                ),
            )
            val heldJson = Json.encodeToString(RecoveryAdmissionState.serializer(), heldState)
            fixture.database.useWriterConnection { conn ->
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    usePrepared("UPDATE branch_authority SET revision = 1, recoveryJson = ? WHERE scope = ?") { stmt ->
                        stmt.bindText(1, heldJson)
                        stmt.bindText(2, scopeKey)
                        stmt.step()
                    }
                }
            }

            // Even with caller hasActiveHolds = false, inspectStatus and executeBackupGated must detect the DB hold.
            val heldStatus = LocalMasterCompactionSupportV1.inspectStatus(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
            )
            assertTrue(heldStatus.hasActiveHolds)

            val outcome = LocalMasterCompactionSupportV1.executeBackupGated(
                database = fixture.database,
                scope = TEST_SCOPE,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = false,
                backupCoverage = LocalVerifiedBackupCoverageV1(
                    proof = RecoveryEvidenceRef(testId(904), sha256("proof".encodeToByteArray()).value),
                    installationId = installationId,
                    createdAtEpochMillis = now.value.toEpochMilliseconds(),
                ),
                verifier = RecoveryEvidenceVerifier { EvidenceVerification.VERIFIED },
                archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ -> true },
            )
            val refused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(outcome)
            assertEquals(CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE.name, refused.reason)
            assertTrue(refused.status?.hasActiveHolds == true)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun durableWalConnectionPropagatesRawCloseFailure() = runBlocking {
        val fixture = StoreFixture()
        val failOnClose = AtomicBoolean(false)
        try {
            val baseDriver = BundledSQLiteDriver()
            val faultingDriver = object : SQLiteDriver {
                override val hasConnectionPool: Boolean get() = false
                override fun open(fileName: String): SQLiteConnection {
                    val real = baseDriver.open(fileName)
                    return object : SQLiteConnection by real {
                        override fun close() {
                            real.close()
                            if (failOnClose.get()) {
                                throw IOException("Simulated native SQLite close failure")
                            }
                        }
                    }
                }
            }
            val db = buildDurableRoom(
                Room.databaseBuilder<MasterRoomDatabase>(
                    fixture.path.resolveSibling("wal-close-fault.db").toString(),
                    MasterRoomConstructor::initialize,
                ),
                faultingDriver,
            )
            db.useWriterConnection { requireDurableWriter(it) }
            failOnClose.set(true)
            val failure = assertFailsWith<IOException> {
                db.close()
            }
            assertTrue(failure.message.orEmpty().contains("Simulated native SQLite close failure"))
        } finally {
            fixture.close()
        }
    }
}
