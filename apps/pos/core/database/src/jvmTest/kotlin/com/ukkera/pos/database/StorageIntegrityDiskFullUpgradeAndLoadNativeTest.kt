package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.throwSQLiteException
import com.ukkera.pos.recovery.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/**
 * Native Room/SQLite verification for #38 (#196, #197, #198):
 * - #196: Compatible evidence retention windows (longest configured remedy/accounting/legal window),
 *   refusal of destructive reset / active holds / preserved obligations / open custody / hot-tail /
 *   missing archive proof, and archive-backed compaction preserving HistoryCoveragePolicy completeness.
 * - #197: Real-driver SQLITE_FULL (disk-full, code 13) rollback & clean reopen without corruption,
 *   real SQLite immutability trigger enforcement on operation_result/journal_envelope/audit_event/outbox_intent,
 *   and real on-disk page corruption detection via BundledSQLiteDriver PRAGMA integrity_check.
 * - #198: Bounded LocalMasterEndpoint backpressure (deterministic DeferredReason.SERVICE_BUSY under
 *   queue saturation with zero dropped commits) + sustained file-backed TRUNCATE/FULL durable write
 *   load measurement (p50/p95/max latency, exact monotonic sequence & cold-restart verification).
 */
class StorageIntegrityDiskFullUpgradeAndLoadNativeTest {
    private fun digest(label: String): String = sha256(label.encodeToByteArray()).value
    private fun ev(label: String): RecoveryEvidenceRef = RecoveryEvidenceRef(DomainId.random(), digest(label))

    @Test
    fun compatibleRetentionAndCompactionPreservesWindowsHoldsAndHistoryCoverage() {
        val branchId = testId(300)
        val authority = AuthorityIdentity(testId(301), testId(302), Revision(1))
        val checkpoint = RecoveryCheckpoint(
            checkpointId = testId(303),
            position = JournalPosition(branchId, authority, JournalSequence(500L)),
            manifestSha256 = digest("checkpoint-500"),
        )
        val genesisEv = ev("genesis-chain")
        val localIndexEv = ev("local-index-1-500")
        val tailEv = ev("live-writer-head")
        val archiveEv = ev("verified-archive-1-200")
        val lookupEv = ev("coordinated-lookup")
        val txId = testId(304)

        val verifiedSet = setOf(genesisEv, localIndexEv, tailEv, archiveEv, lookupEv)
        val verifier = RecoveryEvidenceVerifier { assertion ->
            if (assertion.branchId == branchId && assertion.evidence.isNotEmpty() && assertion.evidence.all { it in verifiedSet }) {
                EvidenceVerification.VERIFIED
            } else {
                EvidenceVerification.REFUSED
            }
        }
        val profile = LocalEvidenceRetentionProfileV1(
            receiptRemedyWindowDays = 30,
            accountingRecordWindowDays = 365,
            legalClaimWindowDays = 180,
            minimumHotIndexTailCount = 100L,
        )
        assertEquals(365, profile.effectiveRetentionWindowDays)
        val policy = CompatibleRetentionCompactionPolicy(profile, verifier)

        val coverage = HistoryCoverage(
            branchId = branchId,
            epochs = listOf(
                EpochHistoryCoverage(
                    authority = authority,
                    predecessorCheckpoint = null,
                    checkpoint = checkpoint,
                    availableRanges = listOf(
                        AvailableHistoryRange(SequenceRange(JournalSequence(1L), JournalSequence(500L)), AvailableHistorySource.VERIFIED_LOCAL_INDEX, localIndexEv),
                    ),
                    knownGaps = emptyList(),
                    unavailableArchives = emptyList(),
                    tail = HistoryTail.LiveWriterHead(txId, tailEv),
                ),
            ),
            genesisAndChainEvidence = genesisEv,
        )
        val cleanAdmission = RecoveryAdmissionState.initiallyProvisioned(branchId)
        val oldCommittedAt = UtcInstant.parseCanonical("2025-01-01T00:00:00Z")
        val now = UtcInstant.parseCanonical("2026-06-01T00:00:00Z") // > 365 days after oldCommittedAt
        val eligible = CompactionCandidateSegmentV1(
            authority = authority,
            range = SequenceRange(JournalSequence(1L), JournalSequence(200L)),
            newestCommittedAt = oldCommittedAt,
            coversOpenCustodyOrShift = false,
            referencedByActiveRemedyOrClaim = false,
            protectedArchiveEvidence = archiveEv,
        )

        // 1. Destructive reset is ALWAYS forbidden.
        assertEquals(
            CompactionRefusalReasonV1.DESTRUCTIVE_RESET_FORBIDDEN,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(
                policy.compactSegment(coverage, cleanAdmission, eligible, now, destructiveResetRequested = true),
            ).reason,
        )
        // 2. Restored/held branch or preserved recovery obligations block compaction.
        val heldAdmission = RecoveryAdmissionMachine(verifier).restore(branchId, testId(305), checkpoint, emptyList())
        assertEquals(
            CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(policy.compactSegment(coverage, heldAdmission, eligible, now)).reason,
        )
        // 3. Open custody/shift or active remedy/claim blocks compaction.
        assertEquals(
            CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(
                policy.compactSegment(coverage, cleanAdmission, eligible.copy(coversOpenCustodyOrShift = true), now),
            ).reason,
        )
        assertEquals(
            CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(
                policy.compactSegment(coverage, cleanAdmission, eligible.copy(referencedByActiveRemedyOrClaim = true), now),
            ).reason,
        )
        // 4. Segment still within longest configured retention window (365 days) MUST be refused.
        val tooRecent = UtcInstant.parseCanonical("2025-08-01T00:00:00Z")
        assertEquals(
            CompactionRefusalReasonV1.WITHIN_RETENTION_WINDOW,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(
                policy.compactSegment(coverage, cleanAdmission, eligible.copy(newestCommittedAt = tooRecent), now),
            ).reason,
        )
        // 5. Protected hot tail (seq > 500 - 100 = 400) MUST be refused.
        assertEquals(
            CompactionRefusalReasonV1.PROTECTED_HOT_TAIL_RANGE,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(
                policy.compactSegment(coverage, cleanAdmission, eligible.copy(range = SequenceRange(JournalSequence(350L), JournalSequence(450L))), now),
            ).reason,
        )
        // 6. Missing or unverified archive proof MUST be refused.
        assertEquals(
            CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(
                policy.compactSegment(coverage, cleanAdmission, eligible.copy(protectedArchiveEvidence = null), now),
            ).reason,
        )
        assertEquals(
            CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED,
            assertIs<CompatibleCompactionOutcomeV1.Refused>(
                policy.compactSegment(coverage, cleanAdmission, eligible.copy(protectedArchiveEvidence = ev("unverified-archive")), now),
            ).reason,
        )

        // 7. Eligible closed segment with verified archive proof transitions cleanly to VERIFIED_PROTECTED_ARCHIVE
        //    and HistoryCoveragePolicy continues to prove VERIFIED_COMPLETE across archived + hot index ranges.
        val compacted = assertIs<CompatibleCompactionOutcomeV1.CompactedToProtectedArchive>(
            policy.compactSegment(coverage, cleanAdmission, eligible, now),
        )
        val ranges = compacted.updatedCoverage.epochs.single().availableRanges
        assertEquals(2, ranges.size)
        assertEquals(AvailableHistorySource.VERIFIED_PROTECTED_ARCHIVE, ranges[0].source)
        assertEquals(SequenceRange(JournalSequence(1L), JournalSequence(200L)), ranges[0].range)
        assertEquals(AvailableHistorySource.VERIFIED_LOCAL_INDEX, ranges[1].source)
        assertEquals(SequenceRange(JournalSequence(201L), JournalSequence(500L)), ranges[1].range)
        val obs = CoordinatedLookupObservation(branchId, OperationId.random(), txId, authority, checkpoint, lookupEv)
        assertEquals(CoverageAssessment.VERIFIED_COMPLETE, HistoryCoveragePolicy(verifier).assess(compacted.updatedCoverage, obs))
    }

    @Test
    fun realDriverDiskFullImmutabilityTriggersAndOnDiskCorruptionFailClosed() = runBlocking {
        // 1. Seed a real file-backed MasterRoomDatabase and commit 1 baseline operation.
        val seed = StoreFixture()
        val baselineOp = seed.request(700, CounterInput(id = testId(701), delta = 5, claim = "diskfull-base"))
        val principal = testPrincipal()
        try {
            seed.seed()
            val baseReply = assertIs<MutationReply.Recorded>(seed.store().execute(principal, baselineOp))
            assertTrue(baseReply.committed)
            assertEquals(1L, seed.count("operation_result"))
        } finally {
            seed.close()
        }

        // 2. Inject real SQLITE_FULL (code 13) at outer COMMIT boundary via SQLiteDriver wrapper.
        val fullDriver = DiskFullCommitDriver()
        val diskFullDb = buildControlledMasterRoomFixture(
            Room.databaseBuilder<MasterRoomDatabase>(seed.path.toString(), MasterRoomConstructor::initialize),
            fullDriver,
        )
        val secondOp = seed.request(702, CounterInput(id = testId(701), expectedRevision = Revision(1), delta = 9))
        try {
            diskFullDb.useWriterConnection { requireDurableWriter(it) }
            val store = AtomicMasterStore(
                diskFullDb, TEST_SCOPE, TEST_AUTHORITY, listOf(seed.handler),
                seed.auth, seed.runtime, MasterClock { seed.clockValue },
                StoreFaultProbe { point -> if (point == StoreFaultPoint.BEFORE_COMMIT) fullDriver.arm() },
            )
            val uncertain = assertIs<MutationReply.Deferred>(store.execute(principal, secondOp))
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, uncertain.reason)
            assertTrue(fullDriver.injected.get(), "SQLITE_FULL must fire at END TRANSACTION")
            diskFullDb.useWriterConnection { conn ->
                assertFalse(conn.inTransaction(), "Failed SQLITE_FULL commit must roll back cleanly")
                requireDurableWriter(conn)
                assertEquals("ok", conn.usePrepared("PRAGMA integrity_check") { it.step(); it.getText(0) })
            }
        } finally {
            diskFullDb.close()
        }

        // 3. Reopen cleanly from disk: baseline intact, secondOp absent, immutability triggers reject UPDATE/DELETE.
        val reopened = StoreFixture(seed.path)
        try {
            assertEquals(1L, reopened.count("operation_result"))
            assertIs<LookupReply.AbsentAtCurrentWriter>(reopened.store().lookup(principal, reopened.identity(secondOp)))
            reopened.database.useWriterConnection { conn ->
                for (sql in listOf(
                    "UPDATE operation_result SET outcome='tampered'",
                    "DELETE FROM operation_result",
                    "UPDATE journal_envelope SET hash='${"f".repeat(64)}'",
                    "DELETE FROM audit_event",
                    "DELETE FROM outbox_intent",
                )) {
                    assertFailsWith<SQLiteException>("Immutable trigger must reject: $sql") {
                        conn.usePrepared(sql) { it.step() }
                    }
                }
            }
            // Retry secondOp after disk space recovers: commits cleanly once!
            val retryReply = assertIs<MutationReply.Recorded>(reopened.store().execute(principal, secondOp))
            assertTrue(retryReply.committed)
            assertEquals("14", retryReply.result.copyBytes().decodeToString())
            assertEquals(2L, reopened.count("operation_result"))
        } finally {
            reopened.close()
        }

        // 4. On-disk page corruption detection: corrupt page bytes directly on disk -> PRAGMA integrity_check fails closed.
        RandomAccessFile(seed.path.toFile(), "rw").use { raf ->
            assertTrue(raf.length() >= 8192L, "Expected multi-page SQLite file, got ${raf.length()} bytes")
            raf.seek(4096L + 64L)
            val garbage = ByteArray(256) { 0x5A.toByte() }
            raf.write(garbage)
            raf.fd.sync()
        }
        val corruptionDetected = try {
            BundledSQLiteDriver().open(seed.path.toString()).use { conn ->
                conn.prepare("PRAGMA integrity_check").use { stmt ->
                    !stmt.step() || stmt.getText(0) != "ok" || stmt.step()
                }
            }
        } catch (_: SQLiteException) {
            true
        }
        assertTrue(corruptionDetected, "BundledSQLiteDriver PRAGMA integrity_check must detect on-disk page corruption")
    }

    @Test
    fun boundedEndpointBackpressureAndSustainedDurableLoadMeetIntegrityAndLatencyLimits() = runBlocking {
        // 1. Bounded LocalMasterEndpoint backpressure test (workers=1, maximumQueuedRequests=2, 12 concurrent requests).
        val bpFixture = StoreFixture()
        val gateEntered = CompletableDeferred<Unit>()
        val releaseGate = CompletableDeferred<Unit>()
        val gatedHandler = object : MasterCommandHandler {
            override val key = CommandKey("qualification.gated", 1)
            override val writableKinds = setOf("qualification.gated")
            override val claimNamespaces = emptySet<String>()
            private val count = AtomicInteger(0)
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
                if (count.incrementAndGet() == 1) {
                    gateEntered.complete(Unit)
                    releaseGate.await()
                }
                val docId = DomainId(normalized.copyBytes().decodeToString())
                val document = AggregateKey("qualification.gated", docId)
                return object : PreparedMutation() {
                    override val requirement = AuthorizationRequirement(
                        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
                        view.scope,
                        ActionBinding(docId, Revision(0), context.semanticDigest, context.operationId, "qualification.gated"),
                    )
                    override val affectedResources = setOf(
                        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
                        RecoveryResourceKey(RecoveryResourceKind.STOCK, docId),
                    )
                    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                        ProposedOutcome.Apply(
                            StoredBytes("ok".encodeToByteArray()),
                            listOf(AggregateChange(document, null, "gated/v1", StoredBytes("ok".encodeToByteArray()))),
                        )
                }
            }
        }
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials) =
                VerifiedLocalIdentity(TEST_ACTOR, TEST_SCOPE, TEST_AUTHORITY.deviceId, testId(7), SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE)
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        try {
            bpFixture.seed()
            val store = AtomicMasterStore(
                bpFixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(gatedHandler),
                bpFixture.auth, bpFixture.runtime, MasterClock { bpFixture.clockValue },
            )
            val endpoint = LocalMasterEndpoint(
                store = store,
                principals = TrustedPrincipalFactory(verifier),
                authentication = UnavailableLocalAuthenticationService,
                credentials = UnavailableLocalCredentialAdministration,
                approvals = UnavailableLocalActionApprovalService,
                retirement = LocalMasterRetirement { },
                watchdogDispatcher = Dispatchers.Default,
                dispatcher = Dispatchers.Default,
                workers = 1,
                maximumQueuedRequests = 2,
                maximumRequestMillis = 10_000,
            )
            val firstJob = async(Dispatchers.Default) {
                val creds = LocalGatewayCredentials(testId(8), OpaqueCredential(ByteArray(32) { 7 }))
                endpoint.execute(creds, MutationRequest(OperationId.random(), gatedHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray())))
            }
            gateEntered.await()
            val burstJobs = (1..10).map {
                async(Dispatchers.Default) {
                    val creds = LocalGatewayCredentials(testId(8), OpaqueCredential(ByteArray(32) { 7 }))
                    endpoint.execute(creds, MutationRequest(OperationId.random(), gatedHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray())))
                }
            }
            // Give burst coroutines a brief window to fill the 2-slot bounded queue and trigger SERVICE_BUSY.
            kotlinx.coroutines.delay(150)
            releaseGate.complete(Unit)
            val allReplies = listOf(firstJob.await()) + burstJobs.awaitAll()
            val committedCount = allReplies.count { it is MutationReply.Recorded && it.committed }
            val busyCount = allReplies.count { it is MutationReply.Deferred && it.reason == DeferredReason.SERVICE_BUSY }
            assertTrue(committedCount in 1..3, "Expected 1..3 admitted operations (1 active + up to 2 queued), got $committedCount")
            assertTrue(busyCount >= 1, "Expected deterministic SERVICE_BUSY backpressure under saturation, got $busyCount")
            assertEquals(allReplies.size, committedCount + busyCount, "Every request must either commit or return SERVICE_BUSY")
            assertEquals(committedCount.toLong(), bpFixture.count("operation_result"))
            endpoint.stopAccepting()
            endpoint.awaitQuiescence()
        } finally {
            bpFixture.close()
        }

        // 2. Sustained durable write load measurement (60 sequential file-backed TRUNCATE/FULL commits + cold reopen).
        val loadFixture = StoreFixture()
        val principal = testPrincipal()
        val counterDocId = testId(888)
        val latenciesMs = mutableListOf<Double>()
        try {
            loadFixture.seed()
            val store = loadFixture.store()
            for (i in 1..60) {
                val expectedRev = if (i == 1) null else Revision((i - 1).toLong())
                val req = MutationRequest(
                    OperationId.random(),
                    loadFixture.handler.key,
                    StoredBytes(Json.encodeToString(CounterInput(id = counterDocId, expectedRevision = expectedRev, delta = 1L)).encodeToByteArray()),
                )
                val t0 = System.nanoTime()
                val reply = assertIs<MutationReply.Recorded>(store.execute(principal, req))
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                latenciesMs += elapsedMs
                assertTrue(reply.committed, "Commit #$i failed: ${reply.code}")
                assertEquals(i.toLong(), reply.sequence.value)
                assertEquals(i.toString(), reply.result.copyBytes().decodeToString())
            }
            val summary = LocalCapacityQualificationCodec.summarize(latenciesMs)
            println("LOAD_METRICS_38 count=${summary.count} p50_ms=${"%.2f".format(summary.p50Ms)} p95_ms=${"%.2f".format(summary.p95Ms)} p99_ms=${"%.2f".format(summary.p99Ms)} max_ms=${"%.2f".format(summary.maxMs)}")
            val controlReport = LocalCapacityQualificationReport(
                sourceRevision = System.getProperty("pos.source.revision")?.takeIf { it.isNotBlank() } ?: "local-working-tree",
                environment = LocalCapacityEnvironment(
                    osName = System.getProperty("os.name", "unknown"),
                    osArch = System.getProperty("os.arch", "unknown"),
                    runtimeName = "JVM ${System.getProperty("java.version", "unknown")}",
                    buildMode = "jvmTest",
                    executionClass = "non_device_jvm_storage_control",
                ),
                loadMetrics = listOf(
                    LocalCapacityMetricEntry(
                        gateId = "CONTROL-DIRECT-SQLITE-WRITE",
                        boundary = "direct_store_write_control",
                        workloadMix = mapOf("direct_counter_write" to 60),
                        datasetProfile = "control-counter-60",
                        skuCount = 0,
                        journalEventsRecorded = 60L,
                        journalEventsPerTransaction = 1.0,
                        summary = summary,
                        provisionalTargetP95Ms = null,
                        provisionalTargetP99Ms = null,
                        withinProvisionalTarget = null,
                        reconciliationExact = true,
                    ),
                ),
            )
            val encodedReport = LocalCapacityQualificationCodec.encode(controlReport)
            val outputLine = "${LocalCapacityQualificationCodec.OUTPUT_PREFIX}$encodedReport"
            println(outputLine)
            assertEquals(listOf(controlReport), LocalCapacityQualificationCodec.parseAndRequireFromOutput(outputLine))
            assertTrue(summary.p95Ms < 1_000.0, "Expected bounded control p95 latency < 1000ms, got ${summary.p95Ms}ms")
        } finally {
            loadFixture.close()
        }

        // Cold restart reopen confirms all 60 durable commits survived on disk cleanly.
        val verifyReopen = StoreFixture(loadFixture.path)
        try {
            assertEquals(60L, verifyReopen.count("operation_result"))
            assertEquals(60L, verifyReopen.count("journal_envelope"))
            assertEquals(60L, verifyReopen.count("audit_event"))
            val agg = requireNotNull(verifyReopen.database.facts().aggregate(TEST_SCOPE.storageKey(), "qualification.counter", counterDocId.value))
            assertEquals("60", agg.payload.decodeToString())
            assertEquals(60L, agg.revision)
        } finally {
            verifyReopen.close()
        }
    }

    @Test
    fun capacityReportingRejectsAbsentOrEmptyLoadMetrics() {
        val env = LocalCapacityEnvironment("Linux", "x86_64", "JVM 21", "jvmTest", "non_device_jvm_supporting")
        val emptyReport = LocalCapacityQualificationReport(
            sourceRevision = "test-rev",
            environment = env,
            loadMetrics = emptyList(),
        )
        assertFailsWith<IllegalArgumentException>("Empty load_metrics must fail reporting validation") {
            LocalCapacityQualificationCodec.encode(emptyReport)
        }
        val emptyJson = """{"schemaVersion":1,"sourceRevision":"test-rev","environment":{"osName":"Linux","osArch":"x86_64","runtimeName":"JVM 21","buildMode":"jvmTest","executionClass":"non_device_jvm_supporting"},"loadMetrics":[],"separateTracking":{"deviceHardwareExecution":"DEFERRED_TO_ISSUES_63_AND_61","centralSyncThroughput":"HELD_PENDING_CENTRAL_AUTHORIZATION"}}"""
        assertFailsWith<IllegalArgumentException>("Decoding empty loadMetrics JSON must fail") {
            LocalCapacityQualificationCodec.decode(emptyJson)
        }
        assertFailsWith<IllegalArgumentException>("Absent LOAD_METRICS_JSON output must fail") {
            LocalCapacityQualificationCodec.parseAndRequireFromOutput("tests: 41\nno metrics emitted")
        }
        assertFailsWith<IllegalArgumentException>("Empty latency sample list must fail") {
            LocalCapacityQualificationCodec.summarize(emptyList())
        }
    }
}

private class DiskFullCommitDriver : SQLiteDriver {
    private val delegate = BundledSQLiteDriver()
    private val armed = AtomicBoolean(false)
    val injected = AtomicBoolean(false)

    fun arm() { armed.set(true) }

    override fun open(fileName: String): SQLiteConnection {
        val connection = delegate.open(fileName)
        return object : SQLiteConnection by connection {
            override fun prepare(sql: String): SQLiteStatement {
                val statement = connection.prepare(sql)
                return object : SQLiteStatement by statement {
                    override fun step(): Boolean {
                        if (sql == "END TRANSACTION" && armed.compareAndSet(true, false)) {
                            injected.set(true)
                            throwSQLiteException(13, "database or disk is full")
                        }
                        return statement.step()
                    }
                }
            }
        }
    }
}

private object UnavailableLocalAuthenticationService : LocalAuthenticationService {
    override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean): LocalAuthenticationResult =
        LocalAuthenticationResult.Unavailable
    override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
        LocalAuthenticationResult.Unavailable
    override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
        LocalSessionViewResult.Unavailable
    override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
        LocalSignOutResult.Unavailable
}

private object UnavailableLocalCredentialAdministration : LocalCredentialAdministration {
    override suspend fun provisionAccount(requestId: DomainId, definition: LocalAccountProvisioning, password: CharArray?): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
    override suspend fun admitDevice(requestId: DomainId, admission: LocalDeviceAdmission): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
    override suspend fun revokeDevice(operator: LocalGatewayCredentials, requestId: DomainId, deviceId: DomainId, expectedRevision: Revision): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
    override suspend fun lookupAccountProvisioning(requestId: DomainId, definition: LocalAccountProvisioning, credentialWasProvided: Boolean): LocalProvisioningStatus =
        LocalProvisioningStatus.Unavailable
    override suspend fun lookupDeviceAdmission(requestId: DomainId, admission: LocalDeviceAdmission): LocalProvisioningStatus =
        LocalProvisioningStatus.Unavailable
    override suspend fun activatePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
    override suspend fun lookupPolicyActivation(requestId: DomainId, nextPolicy: ActivatedLocalPolicy): LocalProvisioningStatus =
        LocalProvisioningStatus.Unavailable
    override suspend fun reactivateAccount(requestId: DomainId, target: LocalAccountReactivation): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
    override suspend fun lookupAccountReactivation(requestId: DomainId, target: LocalAccountReactivation): LocalProvisioningStatus =
        LocalProvisioningStatus.Unavailable
    override suspend fun resetCredential(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision, newPassword: CharArray): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
    override suspend fun revokeSession(operator: LocalGatewayCredentials, actorId: DomainId, sessionId: DomainId, expectedRevision: Revision): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
    override suspend fun disableAccount(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision): LocalCredentialAdministrationResult =
        LocalCredentialAdministrationResult.Unavailable
}

private object UnavailableLocalActionApprovalService : LocalActionApprovalService {
    override suspend fun preview(requestor: LocalGatewayCredentials, request: MutationRequest, retiredApprovalId: DomainId?): LocalActionApprovalPreviewResult =
        LocalActionApprovalPreviewResult.Unavailable
    override suspend fun issue(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest, approverLogin: LocalLoginIdentifier, approverPassword: CharArray, retiredApprovalId: DomainId?): LocalActionApprovalIssueResult =
        LocalActionApprovalIssueResult.Unavailable
    override suspend fun lookup(approvalId: DomainId, requestor: LocalGatewayCredentials, confirmationDigest: PayloadDigest): LocalActionApprovalStatus =
        LocalActionApprovalStatus.Unavailable
    override suspend fun retire(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest): LocalActionApprovalRetireResult =
        LocalActionApprovalRetireResult.Denied
}
