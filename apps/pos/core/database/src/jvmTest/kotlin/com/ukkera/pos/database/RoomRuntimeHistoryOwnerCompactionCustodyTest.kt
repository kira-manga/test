package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.readOriginalBusinessPublications
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue

/**
 * Owned-Room custody regression tests for Master storage compaction (#730 / PR #773):
 * - Exercises [AndroidSelfOwnedMasterService.inspectCompactionStatus] and
 *   [AndroidSelfOwnedMasterService.executeBackupGatedCompaction] through a real
 *   [DesktopSelfOwnedMasterNativeOwner] + `AndroidSelfOwnedRoomDriver` + `AndroidOwnedRoomCoroutines`.
 * - Verifies read-only rolled-back native frames leave the owner `OPERATIONAL` with an unchanged
 *   native history anchor across repeated inspections and reopen.
 * - Verifies [LocalMasterCompactionSupportV1.executeBackupGatedWithReader] executes sealing and
 *   IO-dispatching [LocalCompactedArchiveSinkV1.persist] strictly outside SQL read loans and
 *   propagates [CancellationException].
 */
class RoomRuntimeHistoryOwnerCompactionCustodyTest {

    @Test
    fun ownedRoomMasterInspectAndBackupGatedCompactionPreserveOperationalCustody(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(150_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("owned-room-compaction-custody")
            try {
                fixture.install()
                val expected = fixture.data()
                fixture.master.close()
                val root = fixture.root.resolve("master")

                val service = openOperational(root)
                try {
                    val now = UtcInstant.parseCanonical("2026-12-18T00:00:00Z")
                    val firstStatus = assertNotNull(service.inspectCompactionStatus(now))
                    assertTrue(firstStatus.headSequence >= 0L)
                    assertFalse(firstStatus.hasEligiblePrefix)
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)

                    val refuseVerifier = RecoveryEvidenceVerifier { EvidenceVerification.REFUSED }
                    val sinkInvoked = AtomicBoolean(false)
                    val outcome = service.executeBackupGatedCompaction(
                        now = now,
                        backupCoverage = null,
                        verifier = refuseVerifier,
                        archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ ->
                            sinkInvoked.set(true)
                            withContext(Dispatchers.IO) { true }
                        },
                    )
                    assertIs<LocalMasterCompactionOutcomeV1.NothingEligible>(outcome)
                    assertFalse(sinkInvoked.get())
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)

                    // Second read-only inspection confirms the prior read-only frame settled cleanly.
                    val secondStatus = assertNotNull(service.inspectCompactionStatus(now))
                    assertEquals(firstStatus.headSequence, secondStatus.headSequence)
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)

                    val census = assertIs<LocalCompanyAuthorityResult.Value<*>>(
                        service.readDeviceAdmissionDataForReadmission(service.originalLocalClient()),
                    )
                    assertNotNull(census.value)
                } finally {
                    assertTrue(withContext(NonCancellable) { service.quiesceAndClose() })
                }

                // Fresh reopen confirms the native history anchor was untouched by read-only compaction loans.
                val reopened = openOperational(root)
                try {
                    val current = assertIs<LocalCompanyAuthorityResult.Value<com.ukkera.pos.security.NativeDeviceAdmissionReadV1>>(
                        reopened.readDeviceAdmissionDataForReadmission(reopened.originalLocalClient()),
                    ).value
                    assertEquals(expected.originalRecordDigest, current.originalRecordDigest)
                } finally {
                    assertTrue(withContext(NonCancellable) { reopened.quiesceAndClose() })
                }
            } finally {
                withContext(NonCancellable) { fixture.close() }
            }
        }
    }

    @Test
    fun backupGatedCompactionRunsIoSinkOutsideReadLoanAndPropagatesCancellation(): Unit = runBlocking {
        val fixture = StoreFixture()
        try {
            fixture.seed()
            val scopeKey = TEST_SCOPE.storageKey()
            val authority = TEST_AUTHORITY
            val installationId = testId(601)
            val actorId = testId(31)
            val authId = testId(32)
            val cmdKey = CommandKey("qualification.sale.record", 1)

            val oldTimestamp = "2026-08-10T10:00:00Z"
            val oldMillis = UtcInstant.parseCanonical(oldTimestamp).value.toEpochMilliseconds()
            val recentTimestamp = "2026-12-09T10:00:00Z"
            val now = UtcInstant.parseCanonical("2026-12-14T10:00:00Z")

            val coldPayload = ("{\"sale\":\"COLD\",\"sku\":\"SKU-001\",\"qty\":1}".repeat(120)).encodeToByteArray()
            val hotPayload = ("{\"sale\":\"HOT\",\"sku\":\"SKU-002\",\"qty\":1}".repeat(28)).encodeToByteArray()

            var prevHash = "0".repeat(64)
            fixture.database.useWriterConnection { conn ->
                requireDurableWriter(conn)
                conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    for (seq in 1L..4_200L) {
                        val isCold = seq <= 50L
                        val opId = OperationId(testId(30_000 + seq.toInt()).value)
                        val resultBytes = "{\"seq\":$seq,\"ok\":true}".encodeToByteArray()
                        val resultHash = sha256(resultBytes).value
                        val semDigest = sha256("sem-custody:$seq".encodeToByteArray())
                        val envelopeBytes = (if (isCold) coldPayload else hotPayload) + ":seq=$seq".encodeToByteArray()
                        val journalHash = sha256(envelopeBytes).value
                        val committedAt = if (isCold) oldTimestamp else recentTimestamp

                        usePrepared(
                            """
                            INSERT INTO operation_result(scope, operationId, actorId, command, commandVersion, digest, outcome, result, resultHash,
                                                         sequence, epoch, committedAt, authenticationId, policyRevision)
                            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                            """.trimIndent(),
                        ) { s ->
                            s.bindText(1, scopeKey); s.bindText(2, opId.value); s.bindText(3, actorId.value)
                            s.bindText(4, cmdKey.name); s.bindLong(5, cmdKey.version.toLong()); s.bindText(6, semDigest.value)
                            s.bindText(7, "committed"); s.bindBlob(8, resultBytes); s.bindText(9, resultHash)
                            s.bindLong(10, seq); s.bindLong(11, authority.epoch.value); s.bindText(12, committedAt)
                            s.bindText(13, authId.value); s.bindLong(14, 1L)
                            s.step()
                        }
                        usePrepared(
                            "INSERT INTO journal_envelope(scope, sequence, operationId, assignmentId, epoch, previousHash, hash, envelope) VALUES(?,?,?,?,?,?,?,?)",
                        ) { s ->
                            s.bindText(1, scopeKey); s.bindLong(2, seq); s.bindText(3, opId.value)
                            s.bindText(4, authority.assignmentId.value); s.bindLong(5, authority.epoch.value)
                            s.bindText(6, prevHash); s.bindText(7, journalHash); s.bindBlob(8, envelopeBytes)
                            s.step()
                        }
                        prevHash = journalHash
                    }
                    usePrepared("UPDATE branch_authority SET revision = 2, sequence = 4200, journalHash = ? WHERE scope = ?") { s ->
                        s.bindText(1, prevHash); s.bindText(2, scopeKey); s.step()
                    }
                }
            }

            val inReadLoan = AtomicBoolean(false)
            val loanCount = AtomicInteger(0)
            val trackedReader = object : CompactionReadLoanProvider {
                override suspend fun <T> read(block: suspend (Transactor) -> T): CompactionReadLoanResult<T> {
                    loanCount.incrementAndGet()
                    assertTrue(inReadLoan.compareAndSet(false, true), "Nested read loans are forbidden")
                    return try {
                        val value = fixture.database.useReaderConnection { connection ->
                            connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                                val readValue = block(connection)
                                rollback(readValue)
                            }
                        }
                        CompactionReadLoanResult.Value(value)
                    } finally {
                        inReadLoan.set(false)
                    }
                }
            }

            val proofRef = RecoveryEvidenceRef(testId(773), sha256("custody-backup-proof".encodeToByteArray()).value)
            val verifier = RecoveryEvidenceVerifier { assertion ->
                if (assertion.evidence.all { it == proofRef }) EvidenceVerification.VERIFIED else EvidenceVerification.REFUSED
            }
            val coverage = LocalVerifiedBackupCoverageV1(
                proof = proofRef,
                installationId = installationId,
                createdAtEpochMillis = oldMillis + 60_000L,
            )

            val sinkRanOutsideLoan = AtomicBoolean(false)
            val compacted = assertIs<LocalMasterCompactionOutcomeV1.Compacted>(
                LocalMasterCompactionSupportV1.executeBackupGatedWithReader(
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coverage,
                    verifier = verifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, segment ->
                        assertFalse(inReadLoan.get(), "archiveSegmentSink.persist MUST run outside SQL read loans")
                        withContext(Dispatchers.IO) {
                            assertTrue(segment.verifyAndDecompress().isNotEmpty())
                            sinkRanOutsideLoan.set(true)
                            true
                        }
                    },
                    readLoan = trackedReader,
                ),
            )
            assertTrue(sinkRanOutsideLoan.get())
            assertEquals(2, loanCount.get())
            assertEquals(1L, compacted.archivedFirstSequence)
            assertEquals(50L, compacted.archivedLastSequence)

            // CancellationException from archiveSegmentSink.persist must propagate and never be swallowed.
            assertFailsWith<CancellationException> {
                LocalMasterCompactionSupportV1.executeBackupGatedWithReader(
                    scope = TEST_SCOPE,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = false,
                    backupCoverage = coverage,
                    verifier = verifier,
                    archiveSegmentSink = LocalCompactedArchiveSinkV1 { _, _ ->
                        assertFalse(inReadLoan.get())
                        throw CancellationException("Controlled caller cancellation during archive persistence")
                    },
                    readLoan = trackedReader,
                )
            }
            Unit
        } finally {
            fixture.close()
        }
    }

    private suspend fun openOperational(root: Path): AndroidSelfOwnedMasterService {
        val os = LanLinuxOriginalOs(root)
        val native = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE),
        )
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            native.context.readOriginalBusinessPublications(),
        ).value
        val registry = LocalBranchCommerceRegistry(
            NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy,
            UnavailableSalesRecordingCapacity,
            UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications,
        )
        val factory = DesktopSelfOwnedMasterServiceFactory(
            DesktopSelfOwnedMasterNativeOwner,
            DesktopSelfOwnedMasterDiagnostics,
        )
        val opened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
            AndroidSelfOwnedMasterService.open(
                factory.owner,
                factory.owner.platform,
                native.context,
                registry.commands,
                registry.reads,
                UnavailablePhysicalRecordingExecutionGate,
                registry.nativeOriginalImports,
                registry.stockProjection,
                registry.historyProducer,
                installationOnly = false,
            ),
        )
        assertEquals(LocalMasterLifecycleMode.OPERATIONAL, opened.service.mode.value)
        return opened.service
    }
}
