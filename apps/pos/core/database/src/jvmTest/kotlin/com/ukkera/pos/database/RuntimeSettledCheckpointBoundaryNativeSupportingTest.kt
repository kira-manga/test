package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.*
import org.junit.Assume.assumeTrue

/**
 * Self-authored native supporting tests for fixed-size settled checkpoint boundary checks:
 * single `branch_authority` row and indexed sequence-tail absence on `runtime_history_event_v2`,
 * `runtime_history_row_version_v2`, and `runtime_history_chunk_v2`.
 */
class RuntimeSettledCheckpointBoundaryNativeSupportingTest {
    @Test fun extraBranchRowAndStraySequenceTailsFailSettledCheckpointBoundaryClosed(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            for (kind in listOf("branch_authority", "runtime_history_event_v2", "runtime_history_row_version_v2", "runtime_history_chunk_v2")) {
                val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("checkpoint-boundary-$kind")
                try {
                    fixture.install()
                    fixture.master.close()
                    val masterRoot = fixture.root.resolve("master")
                    val settledSequence = withClaimedCustody(masterRoot) { custody ->
                        RuntimeHistoryCheckpointLedgerVerifier.verifySettledCheckpoint(custody).settledHead.historySequence
                    }
                    val dbPath = masterRoot.resolve("native-data/ukkera-self-owned-target-v1/database/master.db")
                    injectInvalidBoundaryRowPreservingTriggers(dbPath, kind, settledSequence)
                    withClaimedCustody(masterRoot) { custody ->
                        assertFails("Expected settled checkpoint boundary failure for $kind") {
                            RuntimeHistoryCheckpointLedgerVerifier.verifySettledCheckpoint(custody)
                        }
                    }
                } finally { withContext(NonCancellable) { fixture.close() } }
            }
        }
    }

    @Test fun checkpointDeliveryTokenEnforcesMutualExclusionAbandonmentAndDenialInvalidation(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("checkpoint-delivery-ownership")
            try {
                fixture.install()
                fixture.master.close()
                val masterRoot = fixture.root.resolve("master")

                // Subcase A: mutual exclusion while delivery is pending, no cross-admission into
                // exhaustive admitOriginalRoomAfterClosedRead, and one-shot abandonment invalidation.
                withClaimedCustody(masterRoot) { custody ->
                    custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openSettledCheckpointReadOnly()
                        RuntimeHistoryCheckpointLedgerVerifier.verifySession(session)
                        val closed = withContext(NonCancellable) { session.closeCheckpointRead() }
                        val delivery = custody.reobserveCheckpointReadForAdmissionAfterActualClose(closed)
                        assertEquals(session.original.recordDigest, delivery.original.recordDigest)
                        assertFails { custody.admitOriginalRoomAfterClosedRead(delivery.original) }
                        assertFails { custody.openOriginalReadOnly() }
                        assertFails { custody.openSettledCheckpointReadOnly() }
                        assertFails { DesktopSelfOwnedMasterNativeOwner.openRoomDriver(custody) }
                        custody.abandonCheckpointReadDelivery(delivery)
                        assertFails { custody.abandonCheckpointReadDelivery(delivery) }
                        assertFails { custody.admitOriginalRoomAfterSettledCheckpointRead(delivery) }
                    }, discard = { custody.denyDataUse() })
                }

                // Subcase B: denyDataUse invalidates an armed checkpoint admission before Room driver handoff.
                withClaimedCustody(masterRoot) { custody ->
                    val (_, admission) = RuntimeHistoryCheckpointLedgerVerifier.admitSettledCheckpoint(custody)
                    assertNull(admission.retailCustomerReceiptAuthority)
                    assertNull(admission.sourceAnchors)
                    val refusedDriverAfterDenial = AtomicBoolean(false)
                    // The retired lifetime refuses the outer Room delivery as well.
                    assertFailsWith<RuntimeException> {
                        custody.runRoomWork(block = {
                            assertFails { custody.openOriginalReadOnly() }
                            assertFails { custody.openSettledCheckpointReadOnly() }
                            custody.denyDataUse()
                            assertFails { DesktopSelfOwnedMasterNativeOwner.openRoomDriver(custody) }
                            refusedDriverAfterDenial.set(true)
                        }, discard = { custody.denyDataUse() })
                    }
                    assertTrue(refusedDriverAfterDenial.get())
                }
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    @Test fun checkpointAdmissionTokenPerformsOneShotRoomDriverHandoffWithoutFabricatingReceiptAuthority(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("checkpoint-driver-handoff")
            try {
                fixture.install()
                fixture.master.close()
                val masterRoot = fixture.root.resolve("master")

                val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
                    DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(masterRoot), SelfOwnedNativeProfileV1.LIVE),
                ).context
                val custody = try {
                    assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                        DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context),
                    ).custody
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { context.close() }
                    throw failure
                }
                var owner: RoomRuntimeHistoryOwner? = null
                try {
                    val (verified, admission) = RuntimeHistoryCheckpointLedgerVerifier.admitSettledCheckpoint(custody)
                    assertEquals(verified.originalRecordDigest, admission.original.recordDigest)
                    assertNull(admission.retailCustomerReceiptAuthority)
                    assertNull(admission.sourceAnchors)

                    val opened = AndroidRuntimeHistoryStartup.openAdmitted(
                        fixture.master.factory.owner.platform,
                        custody,
                        admission,
                    )
                    owner = opened
                    assertFalse(opened.operational)
                    assertFalse(opened.permitsHeldResults)
                    assertEquals(verified.originalRecordDigest, opened.originalRecord.recordDigest)
                    custody.runRoomWork(block = {
                        assertFailsWith<RuntimeException> { custody.beginRoomFrame() }
                    }, discard = { custody.denyDataUse() })
                    // One-shot handoff: driver open cannot be repeated on the same custody.
                    assertFails {
                        custody.runRoomWork(
                            block = { DesktopSelfOwnedMasterNativeOwner.openRoomDriver(custody) },
                            discard = { custody.denyDataUse() },
                        )
                    }
                } finally {
                    withContext(NonCancellable) {
                        val active = owner
                        if (active != null) active.close() else custody.close()
                    }
                }

                // Existing full-audit startup remains disconnected and unaffected.
                fixture.master.openExisting()
                try {
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, fixture.master.service.mode.value)
                } finally { fixture.master.close() }
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    @Test fun rootedLoginTracksAnInsertedConfigurationAndRefusesDamagedCapture(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("checkpoint-login-capture")
            try {
                fixture.install()
                fixture.master.close()
                withClaimedCustody(fixture.root.resolve("master")) { custody ->
                    val admitted = assertIs<RuntimeHistoryStartup.Selection.Ready>(RuntimeHistoryStartup.select(custody))
                    val owner = AndroidRuntimeHistoryStartup.openAdmitted(fixture.master.factory.owner.platform,
                        custody, admitted.admission)
                    try {
                        val initial = owner.originalRecord.record.parent
                        val security = custody.runtimeSecurity
                        val store = RoomLocalSecurityStore(owner.database, security.protection, security.storageKey,
                            rpcSessionFence = LocalMasterRpcSessionFence())
                        val current = LocalLoginIdentifier("owner.one")
                        val additional = LocalLoginIdentifier("shadow.employee")
                        val scope = owner.originalScope
                        val actor = DomainId.random()
                        owner.writerLoan { connection ->
                            connection.withTransaction<Unit>(Transactor.SQLiteTransactionType.IMMEDIATE) {
                                val frame = owner.frameFor(connection)
                                frame.enterTransaction(currentCoroutineContext())
                                val transaction = store.borrowApprovalTransaction(owner.database, connection)
                                frame.bindSecurity(transaction)
                                try {
                                    val configuration = assertNotNull(transaction.resolveLogin(scope, current))
                                    assertEquals(owner.originalRecord.record.allocation.coordinates.firstActorId,
                                        configuration.actorId)
                                    assertNull(transaction.resolveLogin(scope, additional))
                                    val inserted = LocalAuthConfiguration(scope, actor, Revision(0), additional,
                                        configuration.tokens)
                                    // Real protected envelope, captured by the ordinary trigger and rolled back.
                                    transaction.insertAuthConfiguration(inserted)
                                    assertEquals(actor, transaction.resolveLogin(scope, additional)?.actorId)
                                    assertEquals(configuration.actorId, transaction.resolveLogin(scope, current)?.actorId)

                                    val table = RuntimeHistoryTableV2.CONFIGURATION
                                    connection.usePrepared(
                                        "UPDATE temp.`__rh_image_${table.tag}` SET loginKey=? WHERE loginKey=?",
                                    ) { statement ->
                                        statement.bindText(1, localLoginKey(scope, LocalLoginIdentifier("other.employee")))
                                        statement.bindText(2, inserted.loginKey)
                                        assertFalse(statement.step())
                                    }
                                    assertFailsWith<RoomLocalStorageUncertain> { transaction.resolveLogin(scope, additional) }
                                    rollback(Unit)
                                } finally { transaction.close() }
                            }
                        }
                        assertEquals(initial, owner.originalRecord.record.parent)
                        owner.writerLoan { connection ->
                            connection.withTransaction<Unit>(Transactor.SQLiteTransactionType.IMMEDIATE) {
                                val frame = owner.frameFor(connection)
                                frame.enterTransaction(currentCoroutineContext())
                                val transaction = store.borrowApprovalTransaction(owner.database, connection)
                                frame.bindSecurity(transaction)
                                try {
                                    assertNull(transaction.resolveLogin(scope, additional))
                                    assertNotNull(transaction.resolveLogin(scope, current))
                                    rollback(Unit)
                                } finally { transaction.close() }
                            }
                        }
                        assertEquals(initial, owner.originalRecord.record.parent)
                    } finally { withContext(NonCancellable) { owner.close() } }
                }
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    private suspend fun <T> withClaimedCustody(
        masterRoot: Path,
        block: suspend (SelfOwnedNativeHistoryCustody) -> T,
    ): T {
        val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(masterRoot), SelfOwnedNativeProfileV1.LIVE),
        ).context
        val custody = try {
            assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context),
            ).custody
        } catch (failure: Throwable) {
            withContext(NonCancellable) { context.close() }
            throw failure
        }
        return try { block(custody) } finally { withContext(NonCancellable) { custody.close() } }
    }

    private fun injectInvalidBoundaryRowPreservingTriggers(databasePath: Path, table: String, settledSequence: Long) {
        BundledSQLiteDriver().open(databasePath.toString(), SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("BEGIN IMMEDIATE").use { it.step() }
            try {
                fun guards() = raw.prepare(
                    "SELECT name,sql FROM sqlite_master WHERE type='trigger' AND tbl_name=? ORDER BY name",
                ).use { stmt ->
                    stmt.bindText(1, table)
                    buildList { while (stmt.step()) add(stmt.getText(0) to stmt.getText(1)) }
                }
                val before = guards()
                fun quoted(name: String) = "`" + name.replace("`", "``") + "`"
                for ((name, _) in before) raw.prepare("DROP TRIGGER ${quoted(name)}").use { it.step() }
                when (table) {
                    "branch_authority" -> {
                        val foreignScope = "${DomainId.random().value}/${DomainId.random().value}/${DomainId.random().value}"
                        raw.prepare(
                            "INSERT INTO branch_authority " +
                                "SELECT ?,assignmentId,deviceId,epoch,revision,sequence,journalHash,writable,recoveryJson " +
                                "FROM branch_authority LIMIT 1",
                        ).use {
                            it.bindText(1, foreignScope)
                            it.step()
                        }
                    }
                    "runtime_history_event_v2" -> raw.prepare(
                        "INSERT INTO runtime_history_event_v2 " +
                            "SELECT sequence+1,?,parentKind,parentSequence,parentDigest,eventDigest,changeCount,chunkCount,payloadBytes,encodedBytes,header " +
                            "FROM runtime_history_event_v2 WHERE sequence=?",
                    ).use {
                        it.bindText(1, DomainId.random().value)
                        it.bindLong(2, settledSequence)
                        it.step()
                    }
                    "runtime_history_row_version_v2" -> raw.prepare(
                        "INSERT INTO runtime_history_row_version_v2 " +
                            "SELECT sequence+1,ordinal,tableTag,key,version+1,previousSequence,previousOrdinal,previousVersion," +
                            "mutationKind,beforeRowId,beforeDigest,afterRowId,afterDigest,afterKind,imageOffset,imageBytes " +
                            "FROM runtime_history_row_version_v2 WHERE sequence=? LIMIT 1",
                    ).use {
                        it.bindLong(1, settledSequence)
                        it.step()
                    }
                    "runtime_history_chunk_v2" -> raw.prepare(
                        "INSERT INTO runtime_history_chunk_v2 " +
                            "SELECT sequence+1,ordinal,digest,bytes FROM runtime_history_chunk_v2 WHERE sequence=? LIMIT 1",
                    ).use {
                        it.bindLong(1, settledSequence)
                        it.step()
                    }
                    else -> error("Unsupported table: $table")
                }
                raw.prepare("SELECT changes()").use { check(it.step() && it.getLong(0) == 1L && !it.step()) }
                for ((_, ddl) in before) raw.prepare(ddl).use { it.step() }
                check(guards() == before)
                raw.prepare("COMMIT").use { it.step() }
            } catch (failure: Throwable) {
                raw.prepare("ROLLBACK").use { it.step() }
                throw failure
            }
        }
    }
}
