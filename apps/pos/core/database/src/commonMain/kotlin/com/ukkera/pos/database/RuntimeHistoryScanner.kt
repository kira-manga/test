package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Actual original raw-reader consumer. Traverses the entire fixed schema, every physical
 * row and protected plaintext, every event/mutation/chunk, every per-key lineage/current
 * row, all retained commands/fragments and fixed protected relationship passes. It accepts
 * no SQL/key/path/current-view/decryptor callback and performs no write or repair.
 */
internal class RuntimeHistoryScanner private constructor(
    internal val session: SelfOwnedNativeHistoryReadSession,
    internal val pendingOriginalRecovery: Boolean = false,
    internal val producer: RuntimeHistoryBusinessProducer? = null,
    internal val stockCodec: StockCanonicalProjectionV2? = null,
    coldReplay: RuntimeHistoryColdReplay? = null,
    internal val earlierTarget: RuntimeHistoryColdReplayTarget? = null,
    internal val coldScanMemory: RuntimeHistoryColdScanMemory? = null,
    internal val receiptMembershipBuilder: RuntimeRetailCustomerReceiptMembershipBuilder? = null,
    private val receiptMembershipMemory: RuntimeHistoryColdMemory? = null,
    internal val readmissionSource: NativeDeviceReadmissionHistoryReadV1? = null,
    internal val warmupReplay: RuntimeHistoryColdReplay.WarmupScope? = null,
) {
    internal val chronologicalWarmup: Boolean get() = warmupReplay != null
    internal val original = session.original
    internal val native = original.record
    internal val allocation = native.allocation
    internal val coordinates = allocation.coordinates
    internal val scope = coordinates.scope
    internal val scopeKey = scope.storageKey()
    internal val definition = requireNotNull(native.definition)
    internal val attempt = requireNotNull(native.attempt)
    internal var observedFirstChild = native.firstChild
    internal val firstChild: LocalInstallationCompletedChildFactsV2 get() = requireNotNull(observedFirstChild)
    internal val originalGenesis = native.firstChild?.installationGenesisDigest ?: run {
        historyShapeV2(pendingOriginalRecovery && native.parent == null && native.receipt == null &&
            attempt.phase == NativeHistoryAttemptPhaseV2.RETIRING && native.denialGeneration > attempt.denialGeneration &&
            native.pending?.child?.historySequence == 1L && native.retiredAttempts.all { it.issuerRetirementDigest != null })
        requireNotNull(native.pending).child.installationGenesisDigest
    }
    private val dao = RuntimeHistoryDao(session)
    private val coldProfile = if (coldScanMemory != null && earlierTarget == null && retainedOriginalReadProfileEnabled())
        RuntimeHistoryColdProfile() else null
    internal var coldTranscript: RuntimeHistoryColdTranscript? = null
    internal var cold = coldReplay
    internal var earlierOriginal: RuntimeHistoricalCommand? = null
    internal var pendingEarlierTargetJoin: PendingColdCommandJoin? = null
    private val receiptEventClassifier = producer?.retailCustomerReceiptEventClassifier
    internal val sourceAnchors = if (earlierTarget == null && readmissionSource == null && !pendingOriginalRecovery)
        RuntimeHistorySourceAnchors() else null
    internal var immutableReceiptEvents = 0L
    private var receiptMembershipFinished = false
    internal val holds = linkedSetOf<RuntimeHistoryReadHold>()
    internal var commandCaptureRefusalReported = false
    internal val census = LongArray(RuntimeHistoryTableV2.entries.size)
    internal val liveTips = LongArray(census.size)
    internal val expectedRoots = buildList {
        for (table in RuntimeHistoryTableV2.entries) add(NativeHistoryReadPassV2.CENSUS to table)
        if (session.hasEmployeeSeedTraversal) add(NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS to RuntimeHistoryTableV2.EVENT)
        add(NativeHistoryReadPassV2.EVENTS to RuntimeHistoryTableV2.EVENT)
        add(NativeHistoryReadPassV2.LINEAGE to RuntimeHistoryTableV2.ROW_VERSION)
        add(NativeHistoryReadPassV2.COMMANDS to RuntimeHistoryTableV2.JOURNAL)
        add(NativeHistoryReadPassV2.STOCK_AGGREGATES to RuntimeHistoryTableV2.AGGREGATE)
        for (table in STOCK_TABLES) add(NativeHistoryReadPassV2.STOCK_REVERSE to table)
        add(NativeHistoryReadPassV2.ACCOUNT_RELATIONS to RuntimeHistoryTableV2.ACCOUNT)
        add(NativeHistoryReadPassV2.ACCESS_RELATIONS to RuntimeHistoryTableV2.ACCESS)
        add(NativeHistoryReadPassV2.ARCHIVE_RELATIONS to RuntimeHistoryTableV2.ARCHIVE)
        add(NativeHistoryReadPassV2.APPROVAL_RELATIONS to RuntimeHistoryTableV2.APPROVAL)
    }
    internal var rootAt = 0
    internal var censusRowId: Long? = null
    private var traversedBytes = 0L
    internal var censusBytes = 0L
    internal var censusReceiptEvents = 0L
    internal var expectedPlaintext: ExpectedPlaintext? = null
    internal var currentBranch: BranchRow? = null
    internal var head: RuntimeHistoryHeadRowV2? = null
    internal var originalReceiptBytes: ByteArray? = null
    internal var originalReceipt: LocalBranchInstallationReceiptV2? = null
    internal val originalSeedDigests = linkedMapOf<String, PayloadDigest>()
    internal var c1Branch: BranchRow? = null
    internal var event: EventScan? = null
    internal var previousEvent: RuntimeHistoryEventHeaderV2? = null
    internal var previousEventDigest: PayloadDigest? = null
    internal var firstEventDigest: PayloadDigest? = null
    internal var eventCount = 0L
    internal var matchedFinalDeadlineDecisions = 0L
    internal var matchedProtectedFinalDecisions = 0L
    internal val protectedFinalRequestKeys = mutableSetOf<Pair<ProtectedFinalRequestLane, DomainId>>()
    internal var eventMutationCount = 0L
    internal var eventChunkCount = 0L
    internal var originalThrottleEvents = 0L
    internal var originalThrottleMutations = 0L
    internal var originalThrottleImages = 0L
    internal var originalAuthenticationEvents = 0L
    internal var originalAuthenticationMutations = 0L
    internal var originalAuthenticationImages = 0L
    internal var originalSessionRevocationEvents = 0L
    internal var originalSessionRevocationMutations = 0L
    internal var originalSessionRevocationImages = 0L
    internal var originalAdministrationCancellationEvents = 0L
    internal var originalAdministrationCancellationMutations = 0L
    internal var originalAdministrationCancellationImages = 0L
    internal var originalEmployeeCreationCancellationEvents = 0L
    internal var originalEmployeeCreationCancellationMutations = 0L
    internal var originalEmployeeCreationCancellationImages = 0L
    internal var deviceRevocationEvents = 0L
    internal var originalDeviceRevocationMutations = 0L
    internal var originalDeviceRevocationImages = 0L
    internal var employeeDeviceRevocationImages = 0L
    internal val branchPolicyUpdateEvents = linkedMapOf<Long, BranchPolicyUpdateEvent>()
    internal var deviceRevocationEvent: DeviceRevocationEvent? = null
    internal val employees = if (warmupReplay == null) earlierTarget?.evidence?.let { evidence ->
        val target = checkNotNull(earlierTarget)
        RuntimeEmployeeEnrollmentHistoryJoin.forEarlierOrdinaryReplay(session, target.header,
            target.eventDigest, evidence)
    } ?: RuntimeEmployeeEnrollmentHistoryJoin(session) else RuntimeEmployeeEnrollmentHistoryJoin(session)
    internal val deviceAdmissions = RuntimeDeviceAdmissionHistoryJoin(session)
    internal val policies = RuntimeEmployeePolicyActivationHistoryJoin(session)
    internal val approvals = RuntimeActionApprovalHistoryJoin(session)
    internal val serialPublications = RuntimeSerialPublicationHistoryJoin(session)
    internal var originalPolicyActivationEvents = 0L
    internal var originalPolicyActivationMutations = 0L
    internal var originalBranchPolicyUpdateEvents = 0L
    internal var originalBranchPolicyUpdateMutations = 0L
    internal var originalBranchPolicyUpdateImages = 0L
    internal var employeeBranchPolicyUpdateImages = 0L
    internal var employeeThrottleImages = 0L
    internal var employeeAuthenticationImages = 0L
    internal var employeeSessionRevocationImages = 0L
    internal var employeeAdministrationCancellationImages = 0L
    internal val heldAccounts = linkedMapOf<DomainId, ProtectedLocalAccount>()
    internal val heldConfigurationsByLogin = linkedMapOf<String, LocalAuthConfiguration>()
    internal val heldPolicies = linkedMapOf<DomainId, ActivatedLocalPolicy>()
    internal val heldAdmissions = linkedMapOf<DomainId, LocalDeviceAdmission>()
    internal val heldThrottles = linkedMapOf<ThrottleKey, PersistentThrottleState>()
    internal val heldAccessIssuances = linkedMapOf<DomainId, LocalAccessIssuance>()
    internal val heldPurchasingAggregates = linkedMapOf<AggregateKey, StoredAggregate>()
    internal val heldPurchasingClaims = linkedMapOf<ClaimKey, DomainId>()
    internal val heldPurchasingProducers = linkedMapOf<OperationId, RetainedCommandEvidence>()
    internal var heldSnapshotOverflow = false
    internal var employeeCreationCancellationImages = 0L
    internal var originalBusinessEvents = 0L
    internal var originalBusinessMutations = 0L
    internal var employeeBusinessEvents = 0L
    internal var employeeBusinessMutations = 0L
    internal var originalApprovedBusinessEvents = 0L
    internal var originalApprovedBusinessMutations = 0L
    internal var employeeApprovedBusinessEvents = 0L
    internal var employeeApprovedBusinessMutations = 0L
    internal var employeeNativeOriginalEvents = 0L
    internal var employeeNativeOriginalMutations = 0L
    internal val rejections = RejectionLedger()
    private val receiptCheckpointCrosswalk = if (!pendingOriginalRecovery && earlierTarget == null &&
        readmissionSource == null && native.pending == null && native.issuerAcknowledgement != null &&
        native.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
        receiptEventClassifier != null && stockCodec != null) {
        RuntimeRetailCustomerReceiptCheckpointCrosswalk.forMainScan(session, receiptEventClassifier)
    } else null
    internal var business = if (!pendingOriginalRecovery && producer != null && stockCodec != null)
        RuntimeBusinessHistoryJoin(session, producer, stockCodec, coldReplay?.index, warmupReplay ?: coldReplay,
            receiptMembershipBuilder, receiptMembershipMemory.takeIf { coldReplay == null },
            receiptCheckpointCrosswalk) else null
    internal var authenticationReplay: RuntimeOriginalAuthenticationReplay? = null
    internal val masterLifecycleEvidence = linkedMapOf<Long, RuntimeMasterLifecycleEvidenceV1>()
    internal val masterLifecycleImages = linkedSetOf<Long>()
    internal var censusOriginalAccountDigest: PayloadDigest? = null
    internal var censusOriginalAccount: ProtectedLocalAccount? = null
    internal var censusOriginalPolicy: ActivatedLocalPolicy? = null
    internal var censusOriginalAdmission: LocalDeviceAdmission? = null
    internal var censusOriginalConfiguration: LocalAuthConfiguration? = null
    internal var censusOriginalAccountThrottle: PersistentThrottleState? = null
    internal var censusOriginalDeviceThrottle: PersistentThrottleState? = null
    internal var lineageCount = 0L
    internal var tipCount = 0L
    internal var lineage: LineageScan? = null
    internal val lineageHeaders = linkedMapOf<Long, LineageHeader>()
    internal var command: CommandScan? = null
    internal var commandCount = 0L
    internal var commandAuditCount = 0L
    internal var commandOutboxCount = 0L
    internal var commandFragmentCount = 0L
    internal var previousCommandEpoch: Long? = null
    internal var previousCommandSequence = 0L
    internal var previousCommandHash: String? = null
    internal var stockAggregate: AggregateIdentity? = null
    internal var stockProjectionCount = 0
    internal var stockProjectionEnded = false
    internal var stockAggregateCount = 0L
    internal var stockIndex: IndexIdentity? = null
    internal var stockReverseCount = 0L
    internal var stockReverseAggregateCount = 0
    internal var accountRelations: AccountRelations? = null
    internal var accessRelations: AccessRelations? = null
    internal var archiveRelations: ArchiveRelations? = null
    internal var approvalRelations: ApprovalRelations? = null
    internal var accountRelationCount = 0L
    internal var policyRelationCount = 0L
    internal var configurationRelationCount = 0L
    internal var throttleRelationCount = 0L
    internal var accessRelationCount = 0L
    internal var refreshRelationCount = 0L
    internal var archiveRelationCount = 0L
    internal var approvalRelationCount = 0L
    private var censusAccountSessionCount = 0L
    internal var matchedCurrentSessionCount = 0L
    internal var matchedAccessArchiveCount = 0L

    private class ScannedCensus(val table: RuntimeHistoryTableV2, val first: Long, val end: Long,
        val rows: Long, val bytes: Long, val receiptEvents: Long, val foodCensusHeld: Boolean)

    private suspend fun scan(): RuntimeHistoryReadSelection {
        historyShapeV2(earlierTarget == null && cold == null)
        historyShapeV2(!session.hasChronologicalProtectedSeedTraversal || session.hasChronologicalAccountImageTraversal)
        historyShapeV2(native.nativeDatabase != null && attempt.approvals != null)
        if (!pendingOriginalRecovery) historyShapeV2(firstChild.originalAllocationDigest == allocation.digest &&
            firstChild.definitionDigest == definition.definitionDigest)
        val schema = RuntimeHistorySchemaCensusV2()
        while (true) {
            currentCoroutineContext().ensureActive()
            val page = dao.schemaPage() ?: break
            historyShapeV2(page.items.isNotEmpty() && page.items.size <= RuntimeHistoryProfileV2.MAX_METADATA_PAGE)
            page.items.forEach(schema::consume)
        }
        schema.finish(original)
        var firstAfterCensus = 1L
        var censusSizeBeforeTable = 0L
        val censusCuts = mutableListOf<ScannedCensus>()
        val captured = coldScanMemory?.let {
            RuntimeHistoryColdTranscript.captureIndexed(session, it.memory, receiptEventClassifier, coldProfile) { item, position ->
                consume(item)
                if (item.metadata.kind == NativeHistoryRowKindV2.PASS_END) {
                    val table = checkNotNull(item.metadata.table)
                    censusCuts += ScannedCensus(table, firstAfterCensus, position, count(table),
                        censusBytes - censusSizeBeforeTable, censusReceiptEvents,
                        RuntimeHistoryReadHold.FOOD_CURRENT_TYPED_CENSUS_WRITER_CLOSURE_UNJOINED in holds)
                    firstAfterCensus = position + 1
                    censusSizeBeforeTable = censusBytes
                }
            }
        }
        captured?.let { (transcript, index) ->
            coldTranscript = transcript
            historyShapeV2(censusCuts.size == RuntimeHistoryTableV2.entries.size && expectedPlaintext == null &&
                rootAt == censusCuts.size)
            val replay = RuntimeHistoryColdReplay(transcript, index, checkNotNull(producer), checkNotNull(stockCodec), readmissionSource)
            for (cut in censusCuts) replay.recordCensus(cut.table, cut.first, cut.end, cut.rows, cut.bytes,
                cut.receiptEvents, cut.foodCensusHeld)
            business?.clear()
            cold = replay
            business = RuntimeBusinessHistoryJoin(session, checkNotNull(producer), checkNotNull(stockCodec), index, replay,
                receiptMembershipBuilder, receiptCheckpointCrosswalk = receiptCheckpointCrosswalk)
        }
        val replay = captured?.first?.openCursor(firstAfterCensus)
        if (replay != null) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_HISTORY_REPLAY_ENTERED)
        coldProfile?.reset()
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val item = if (replay == null) dao.next() else replay.next()
                if (item == null) break
                try { consume(item) } finally { item.clear() }
            }
        } finally { replay?.close() }
        coldScanMemory?.retireTraversal()
        historyShapeV2(rootAt == expectedRoots.size && expectedPlaintext == null && event == null && lineage == null && command == null)
        finishCoverage()
        val receiptBytes = requireNotNull(originalReceiptBytes)
        val receipt = requireNotNull(OriginalInstallationReceiptSelection.selectCandidate(
            definition, attempt.facts, requireNotNull(attempt.approvals), firstChild,
            ProtectedLocalBinding(ProtectedLocalRecordKey.AuthEvent(scope, coordinates.installationId), Revision(0)), receiptBytes))
        requireOriginalSeeds(receipt)
        requireOriginalReceiptClosure(receipt)
        historyShapeV2(immutableReceiptEvents == censusReceiptEvents)
        val receiptMembership = if (holds.isEmpty() && receiptEventClassifier != null && receiptMembershipBuilder != null) {
            receiptMembershipBuilder.requireClassifier(receiptEventClassifier)
            if (count(RuntimeHistoryTableV2.AGGREGATE) == 0L) {
                historyShapeV2(censusReceiptEvents == 0L && receiptMembershipBuilder.count == 0L)
            } else checkNotNull(business).requireRetailCustomerReceiptMembershipClosed(
                receiptEventClassifier, receiptMembershipBuilder)
            historyShapeV2(receiptMembershipBuilder.count == immutableReceiptEvents)
            receiptMembershipBuilder.finish().also { receiptMembershipFinished = true }
        } else null
        val receiptCrosswalk = if (holds.isEmpty() && receiptEventClassifier != null && receiptCheckpointCrosswalk != null) {
            receiptCheckpointCrosswalk.requireClassifier(receiptEventClassifier)
            if (count(RuntimeHistoryTableV2.AGGREGATE) == 0L) {
                historyShapeV2(censusReceiptEvents == 0L && receiptCheckpointCrosswalk.observedCount == 0L)
            } else checkNotNull(business).requireRetailCustomerReceiptCrosswalkClosed(
                receiptEventClassifier, receiptCheckpointCrosswalk)
            historyShapeV2(receiptCheckpointCrosswalk.observedCount == immutableReceiptEvents)
            receiptCheckpointCrosswalk.finishAuditedSummary()
        } else null
        currentCoroutineContext().ensureActive()
        val heldFiniteSource = buildHeldFiniteSourceSnapshot()
        return RuntimeHistoryReadSelection(receipt, firstChild, holds.toSet(), original.recordDigest, receiptMembership,
            sourceAnchors.takeIf { holds.isEmpty() }, receiptCrosswalk,
            count(RuntimeHistoryTableV2.ACCOUNT), count(RuntimeHistoryTableV2.ADMISSION),
            native.pending?.child?.takeIf { it.historySequence == head?.sequence }, heldFiniteSource)
    }

    internal suspend fun consume(item: RuntimeHistoryReadItem) {
        historyShapeV2(rootAt < expectedRoots.size)
        val metadata = item.metadata
        requirePass(metadata.pass)
        coldScanMemory?.beforeInput(item)
        if (item is RuntimeHistoryReadItem.Plaintext) {
            val expected = requireNotNull(expectedPlaintext)
            historyShapeV2(metadata.pass == expected.pass && metadata.table == expected.table && metadata.rowId == expected.rowId &&
                metadata.protectedBinding == expected.binding)
            expectedPlaintext = null
            charge(item.bytes.size.toLong())
            val value = decodeProtected(expected, item.bytes)
            when (expected.pass) {
                NativeHistoryReadPassV2.CENSUS -> {
                    captureOriginalAuthenticationCensus(value, item.bytes)
                    captureHeldSourceCensusPlaintext(value)
                    employees.census(expected.binding, item.bytes, value)
                    deviceAdmissions.census(expected.binding, item.bytes, value)
                    if (value is LocalBranchInstallationReceiptV2) {
                        historyShapeV2(originalReceiptBytes == null)
                        coldScanMemory?.retainDecoded(item.bytes.size.toLong())
                        originalReceiptBytes = item.bytes.copyOf(); originalReceipt = value
                    }
                    if (value is ProtectedLocalAccount)
                        censusAccountSessionCount = historyAddV2(censusAccountSessionCount, value.state.sessions.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                }
                NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_IMAGE -> {
                    employees.seedPlaintext(expected.binding, item.bytes, value)
                    return
                }
                NativeHistoryReadPassV2.EVENT_MUTATIONS ->
                    requireNotNull(event).protectedEventPlaintext(expected.binding, item.bytes, value)
                NativeHistoryReadPassV2.LINEAGE_IMAGE -> consumeLineageImagePlaintext(expected, item.bytes, value)
                NativeHistoryReadPassV2.LINEAGE_CURRENT -> {
                    approvals.current(expected.binding, item.bytes)
                    serialPublications.current(expected.binding, item.bytes)
                    deviceAdmissions.current(expected.binding, item.bytes, value)
                }
                else -> Unit
            }
            consumeProtectedRelation(expected.pass, value)
            return
        }
        historyShapeV2(expectedPlaintext == null)
        when (item) {
            is RuntimeHistoryReadItem.Row -> {
                charge(item.encodedBytes)
                validateRow(item.row, metadata.pass)
                if (item.row.table.protectedTable != null) expectedPlaintext = expectedPlaintext(item.row, metadata.pass)
                when {
                    metadata.pass == NativeHistoryReadPassV2.CENSUS -> consumeCensus(item)
                    consumeEventOrSeedRow(item) -> Unit
                    consumeLineagePassRow(metadata.pass, item.row) -> Unit
                    consumeCommandOrStockRow(metadata.pass, item.row) -> Unit
                    metadata.pass == NativeHistoryReadPassV2.APPROVAL_OPERATIONS -> consumeApprovalOperation(item.row.operation())
                    else -> historyShapeV2(item.row.table.protectedTable != null)
                }
            }
            is RuntimeHistoryReadItem.Boundary -> boundary(metadata)
            is RuntimeHistoryReadItem.Plaintext -> error("unreachable")
        }
    }

    internal fun holdUnjoinedAuthorization() {
        if (RuntimeHistoryReadHold.NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED !in holds &&
            localMasterRpcReadTraceEnabled()) {
            try { reportRuntimeHistoryLoanFailure(IllegalStateException()) }
            catch (_: Throwable) { /* Static first-hold location cannot change the original denial. */ }
        }
        authenticationReplay?.clear(); authenticationReplay = null
        if (earlierTarget == null) cold?.closeOriginalLoans()
        warmupReplay?.closeLocalLoans()
        business?.abandon(); employees.abandon(); policies.abandon(); deviceAdmissions.abandon()
        holds += RuntimeHistoryReadHold.NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED
    }

    internal fun captureRecipientAccounts(header: RuntimeHistoryEventHeaderV2, actors: Set<DomainId>) {
        val join = business?.takeIf { it.enabled } ?: return
        for (actor in actors) {
            if (actor == coordinates.firstActorId)
                join.captureRecipientAccountAfter(header, authenticationReplay ?: runtimeHistoryMalformed())
            else employees.captureRecipientAccountAfter(join, header, actor)
        }
    }

    internal fun charge(bytes: Long) { traversedBytes = historyAddV2(traversedBytes, bytes, RuntimeHistoryProfileV2.MAX_DATASET_BYTES) }
    internal fun addCount(value: Long): Long = historyAddV2(value, 1, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    internal fun count(table: RuntimeHistoryTableV2): Long = census[table.ordinal]

    private suspend fun boundary(metadata: RuntimeHistoryReadMetadata) {
        val pass = metadata.pass
        val table = requireNotNull(metadata.table)
        if (metadata.kind == NativeHistoryRowKindV2.PASS_END) {
            historyShapeV2(expectedRoots[rootAt] == (pass to table))
            when (pass) {
                NativeHistoryReadPassV2.CENSUS -> censusRowId = null
                NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS -> employees.endSeedPass()
                NativeHistoryReadPassV2.EVENTS -> { historyShapeV2(event == null); business?.closeRecipientEvents() }
                NativeHistoryReadPassV2.LINEAGE -> {
                    lineage?.let { it.requireVersionComplete(); historyShapeV2(it.keyClosed); it.clear() }; lineage = null
                    if (cold == null) business?.closeLineages()
                }
                NativeHistoryReadPassV2.COMMANDS -> historyShapeV2(command == null)
                NativeHistoryReadPassV2.STOCK_AGGREGATES -> finishStockAggregate()
                NativeHistoryReadPassV2.STOCK_REVERSE -> historyShapeV2(stockIndex == null)
                NativeHistoryReadPassV2.ACCOUNT_RELATIONS -> historyShapeV2(accountRelations == null)
                NativeHistoryReadPassV2.ACCESS_RELATIONS -> historyShapeV2(accessRelations == null)
                NativeHistoryReadPassV2.ARCHIVE_RELATIONS -> historyShapeV2(archiveRelations == null)
                NativeHistoryReadPassV2.APPROVAL_RELATIONS -> historyShapeV2(approvalRelations == null)
                else -> historyShapeV2(false)
            }
            rootAt++
            if (cold != null) coldProfile?.completed(RuntimeHistoryColdPhase.REPLAY, pass, table)
            return
        }
        historyShapeV2(metadata.kind == NativeHistoryRowKindV2.GROUP_END)
        val handled = eventOrSeedBoundary(pass, table) ||
            lineageBoundary(pass, table) ||
            commandOrStockBoundary(pass, table) ||
            protectedRelationBoundary(pass, table)
        historyShapeV2(handled)
    }

    private fun finishCoverage() {
        historyShapeV2(matchedFinalDeadlineDecisions == native.finalDeadlineDecisions.size.toLong())
        historyShapeV2(matchedProtectedFinalDecisions == native.protectedFinalDecisions.size.toLong() &&
            protectedFinalRequestKeys.size.toLong() == matchedProtectedFinalDecisions)
        historyShapeV2(accountRelations == null)
        historyShapeV2(accessRelations == null)
        historyShapeV2(archiveRelations == null)
        historyShapeV2(approvalRelations == null)
        historyShapeV2(stockAggregate == null)
        historyShapeV2(stockIndex == null)
        historyShapeV2(count(RuntimeHistoryTableV2.BRANCH) == 1L)
        historyShapeV2(count(RuntimeHistoryTableV2.HEAD) == 1L)
        historyShapeV2(eventCount > 0 && eventCount == count(RuntimeHistoryTableV2.EVENT) &&
            eventMutationCount == count(RuntimeHistoryTableV2.ROW_VERSION) && lineageCount == eventMutationCount &&
            eventChunkCount == count(RuntimeHistoryTableV2.CHUNK) && tipCount == count(RuntimeHistoryTableV2.ROW_TIP) &&
            count(RuntimeHistoryTableV2.WRITE_FRAME) == (if (readmissionSource == null) 0L else 1L) &&
            count(RuntimeHistoryTableV2.CAPTURE) == 0L)
        for (table in RuntimeHistoryTableV2.entries.filter { it.application }) historyShapeV2(liveTips[table.ordinal] == count(table))
        historyShapeV2(commandCount == count(RuntimeHistoryTableV2.JOURNAL) && commandCount == count(RuntimeHistoryTableV2.OPERATION) &&
            commandAuditCount == count(RuntimeHistoryTableV2.AUDIT) && commandOutboxCount == count(RuntimeHistoryTableV2.OUTBOX) &&
            commandFragmentCount == count(RuntimeHistoryTableV2.JOURNAL_FRAGMENT))
        historyShapeV2(stockAggregateCount == count(RuntimeHistoryTableV2.AGGREGATE) && stockReverseCount == STOCK_TABLES.sumOf(::count))
        historyShapeV2(accountRelationCount == count(RuntimeHistoryTableV2.ACCOUNT) && policyRelationCount == count(RuntimeHistoryTableV2.POLICY) &&
            configurationRelationCount == count(RuntimeHistoryTableV2.CONFIGURATION) && throttleRelationCount == count(RuntimeHistoryTableV2.THROTTLE) &&
            accessRelationCount == count(RuntimeHistoryTableV2.ACCESS) && refreshRelationCount == count(RuntimeHistoryTableV2.REFRESH) &&
            archiveRelationCount == count(RuntimeHistoryTableV2.ARCHIVE) && approvalRelationCount == count(RuntimeHistoryTableV2.APPROVAL) &&
            matchedAccessArchiveCount == count(RuntimeHistoryTableV2.ARCHIVE) && matchedCurrentSessionCount == censusAccountSessionCount)
        val sql = requireNotNull(head); val last = requireNotNull(previousEvent)
        historyShapeV2(sql.sequence == eventCount && last.sequence == eventCount && sql.eventDigest == requireNotNull(previousEventDigest).value &&
            sql.installationGenesisDigest == last.installationGenesisDigest.value && sql.commandEpoch == last.commandEpoch &&
            sql.commandSequence == last.commandSequence && sql.commandDigest == last.commandDigest.value &&
            sql.roleCommitment == last.roleCommitment.value && sql.recoveryCommitment == last.recoveryCommitment.value)
        val actual = NativeHistoryRecordedHeadV2(sql.sequence, PayloadDigest(sql.eventDigest), PayloadDigest(sql.installationGenesisDigest),
            sql.commandEpoch, sql.commandSequence, PayloadDigest(sql.commandDigest), PayloadDigest(sql.roleCommitment), PayloadDigest(sql.recoveryCommitment))
        historyShapeV2(actual == native.parent || actual == native.pending?.child)
        historyShapeV2((attempt.phase in setOf(NativeHistoryAttemptPhaseV2.DATABASE_BOUND, NativeHistoryAttemptPhaseV2.NATIVE_PENDING,
            NativeHistoryAttemptPhaseV2.COMPLETED) || pendingOriginalRecovery && attempt.phase == NativeHistoryAttemptPhaseV2.RETIRING) &&
            attempt.denialGeneration <= native.denialGeneration)
        val branch = requireNotNull(currentBranch)
        historyShapeV2(branch.epoch == sql.commandEpoch && branch.sequence == sql.commandSequence && branch.journalHash == sql.commandDigest &&
            RuntimeHistoryCodecV2.roleCommitment(branch).value == sql.roleCommitment &&
            RuntimeHistoryCodecV2.recoveryCommitment(branch).value == sql.recoveryCommitment)
        val commandEpoch = previousCommandEpoch
        if (commandEpoch == sql.commandEpoch) historyShapeV2(sql.commandSequence == previousCommandSequence && sql.commandDigest == previousCommandHash)
        else {
            historyShapeV2((commandEpoch == null || commandEpoch < sql.commandEpoch) && sql.commandSequence == 0L)
            if (sql.commandEpoch == definition.definition.authorityEpoch.value) historyShapeV2(sql.commandDigest == firstChild.installationGenesisDigest.value)
            else holds += RuntimeHistoryReadHold.RECOVERY_ORIGIN_AND_RESOURCE_CROSSWALKS_UNJOINED
        }
        historyShapeV2(firstEventDigest == firstChild.historyDigest && originalReceipt != null && originalReceiptBytes != null && censusBytes <= traversedBytes)
    }

    private suspend fun requireOriginalReceiptClosure(receipt: LocalBranchInstallationReceiptV2) {
        if (native.pending != null || native.parent?.historySequence != eventCount ||
            attempt.phase != NativeHistoryAttemptPhaseV2.COMPLETED || native.receipt == null)
            holds += RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_NATIVE_COMPLETION_UNRESOLVED
        if (native.issuerAcknowledgement == null || native.retiredAttempts.any { it.issuerRetirementDigest == null })
            holds += RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_ISSUER_TERMINAL_JOIN_UNRESOLVED
        native.receipt?.let { historyShapeV2(it.digest == receipt.digest && it.genesis == receipt.genesis) }
        native.issuerAcknowledgement?.let { retained ->
            val expected = LocalBranchInstallationWireV2.acknowledgement(definition, attempt.facts, requireNotNull(attempt.approvals), receipt, firstChild)
            val expectedBytes = expected.copyWireBytes()
            try {
                val actualBytes = retained.frame.copyWireBytes()
                try { historyShapeV2(expectedBytes.contentEquals(actualBytes)) } finally { actualBytes.fill(0) }
            } finally { expectedBytes.fill(0) }
        }
        historyShapeV2(masterLifecycleImages == masterLifecycleEvidence.keys)
        val lifecycleAudits = masterLifecycleEvidence.size.toLong()
        val nonBusinessEvents = originalThrottleEvents + originalAuthenticationEvents + originalSessionRevocationEvents +
            originalAdministrationCancellationEvents + originalEmployeeCreationCancellationEvents + deviceRevocationEvents +
            deviceAdmissions.eventCount + originalPolicyActivationEvents + originalBranchPolicyUpdateEvents +
            serialPublications.originalEvents + employees.eventCount + approvals.issuanceEvents + approvals.retirementEvents + lifecycleAudits
        val businessEvents = originalBusinessEvents + employeeBusinessEvents + employeeNativeOriginalEvents +
            rejections.allEvents + originalApprovedBusinessEvents + employeeApprovedBusinessEvents
        if (eventCount == 1L) {
            employees.finish(); policies.finish(); deviceAdmissions.finish(); approvals.requireClosure(); serialPublications.requireClosure()
            for (table in RuntimeHistoryTableV2.entries.filter { it.application }) {
                val expected = when (table) {
                    RuntimeHistoryTableV2.BRANCH, RuntimeHistoryTableV2.ACCOUNT, RuntimeHistoryTableV2.POLICY,
                    RuntimeHistoryTableV2.ADMISSION, RuntimeHistoryTableV2.CONFIGURATION, RuntimeHistoryTableV2.AUTH_EVENT -> 1L
                    RuntimeHistoryTableV2.THROTTLE -> 2L
                    else -> 0L
                }
                historyShapeV2(count(table) == expected)
            }
            historyShapeV2(eventMutationCount == 8L && lineageCount == eventMutationCount &&
                originalThrottleImages == 0L && originalAuthenticationImages == 0L && originalSessionRevocationImages == 0L &&
                originalAdministrationCancellationImages == 0L && employeeAdministrationCancellationImages == 0L &&
                originalEmployeeCreationCancellationEvents == 0L && originalEmployeeCreationCancellationMutations == 0L &&
                originalEmployeeCreationCancellationImages == 0L && employeeCreationCancellationImages == 0L &&
                employees.employeeCreationCancellationMutations == 0L &&
                deviceRevocationEvents == 0L && originalDeviceRevocationImages == 0L && employeeDeviceRevocationImages == 0L &&
                originalPolicyActivationEvents == 0L && policies.eventCount == 0L && policies.originalImages == 0L && policies.employeeImages == 0L &&
                originalBranchPolicyUpdateEvents == 0L && originalBranchPolicyUpdateMutations == 0L && originalBranchPolicyUpdateImages == 0L &&
                employeeBranchPolicyUpdateImages == 0L && employees.branchPolicyUpdateMutations == 0L &&
                serialPublications.eventCount == 0L && serialPublications.imageCount == 0L && employees.serialPublicationRequestMutations == 0L &&
                tipCount == 8L && commandCount == 0L && censusAccountSessionCount == 0L && firstEventDigest == previousEventDigest &&
                requireNotNull(previousEvent).commandSequence == 0L)
        } else if (nonBusinessEvents == eventCount - 1L && authenticationReplay != null) {
            val replay = checkNotNull(authenticationReplay)
            replay.finish(); employees.finish(); policies.finish(); deviceAdmissions.finish(); approvals.requireClosure(); serialPublications.requireClosure()
            for (table in RuntimeHistoryTableV2.entries.filter { it.application })
                historyShapeV2(count(table) == replay.count(table) + employees.count(table) + deviceAdmissions.count(table) + approvals.count(table) +
                    (if (table == RuntimeHistoryTableV2.AUTH_EVENT) lifecycleAudits else 0L))
            requireNonBusinessImagesAndCounts(replay, 0L, lifecycleAudits)
            historyShapeV2(approvals.commandEvents == 0L && serialPublications.employeeEvents == employees.serialPublicationRequestMutations &&
                lineageCount == eventMutationCount && tipCount == replay.tipCount + employees.tipCount + deviceAdmissions.tipCount + approvals.tipCount + lifecycleAudits &&
                commandCount == 0L && censusAccountSessionCount == replay.sessionCount + employees.sessionCount &&
                requireNotNull(previousEvent).commandSequence == 0L)
        } else if (authenticationReplay != null && business?.enabled == true &&
            nonBusinessEvents + businessEvents == eventCount - 1L) {
            val replay = checkNotNull(authenticationReplay)
            val joined = checkNotNull(business)
            val businessMutations = originalBusinessMutations + employeeBusinessMutations + employeeNativeOriginalMutations +
                rejections.allMutations + originalApprovedBusinessMutations + employeeApprovedBusinessMutations
            replay.finish(); employees.finish(); policies.finish(); deviceAdmissions.finish(); joined.finish(commandCount, businessMutations)
            approvals.requireClosure(); serialPublications.requireClosure()
            for (table in RuntimeHistoryTableV2.entries.filter { it.application })
                historyShapeV2(count(table) == replay.count(table) + employees.count(table) + deviceAdmissions.count(table) + joined.currentCount(table) + approvals.count(table) +
                    (if (table == RuntimeHistoryTableV2.AUTH_EVENT) lifecycleAudits else 0L))
            historyShapeV2(businessEvents == commandCount &&
                originalApprovedBusinessEvents == approvals.originalCommandEvents &&
                originalApprovedBusinessMutations == approvals.originalCommandMutations &&
                employeeApprovedBusinessEvents == approvals.employeeCommandEvents &&
                employeeApprovedBusinessMutations == approvals.employeeCommandMutations &&
                originalApprovedBusinessEvents + employeeApprovedBusinessEvents == joined.approvedCommandEvents &&
                originalApprovedBusinessMutations + employeeApprovedBusinessMutations == joined.approvedCommandMutations &&
                employeeApprovedBusinessEvents == joined.employeeApprovedCommandEvents &&
                employeeApprovedBusinessMutations == joined.employeeApprovedCommandMutations &&
                employeeBusinessEvents == employees.commandCount &&
                employeeBusinessMutations == employees.commandMutationCount &&
                employeeBusinessEvents == joined.employeeCommandEvents &&
                employeeBusinessMutations == joined.employeeCommandMutations &&
                employeeNativeOriginalEvents == joined.employeeNativeOriginalEvents &&
                employeeNativeOriginalMutations == joined.employeeNativeOriginalMutations &&
                rejections.foundingAdditionalEvents(RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW) == replay.additionalSupervisorReviewCount &&
                rejections.foundingAdditionalMutations(RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW) == replay.additionalSupervisorReviewMutationCount &&
                rejections.foundingAdditionalEvents(RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW) == joined.foundingAdditionalSupervisorReviewEvents &&
                rejections.foundingAdditionalMutations(RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW) == joined.foundingAdditionalSupervisorReviewMutations)
            for (family in RuntimeHistoryRejectionFamily.entries) {
                historyShapeV2(
                    rejections.employeeEvents(family) == employees.rejectionCount(family) &&
                    rejections.employeeMutations(family) == employees.rejectionMutationCount(family) &&
                    rejections.employeeEvents(family) == joined.employeeRejectionEvents(family) &&
                    rejections.employeeMutations(family) == joined.employeeRejectionMutations(family) &&
                    rejections.totalEvents(family) == joined.rejectionEvents(family) &&
                    rejections.totalMutations(family) == joined.rejectionMutations(family),
                )
            }
            requireNonBusinessImagesAndCounts(replay, businessMutations, lifecycleAudits)
            historyShapeV2(serialPublications.employeeEvents == employees.serialPublicationRequestMutations &&
                lineageCount == eventMutationCount &&
                tipCount == replay.tipCount + employees.tipCount + deviceAdmissions.tipCount + joined.tipDelta + approvals.tipCount + lifecycleAudits &&
                censusAccountSessionCount == replay.sessionCount + employees.sessionCount)
            holds -= RuntimeHistoryReadHold.STOCK_CANONICAL_CODEC_AND_ORIGINAL_PRODUCER_UNJOINED
            if (RuntimeHistoryReadHold.FOOD_CURRENT_TYPED_CENSUS_WRITER_CLOSURE_UNJOINED in holds && joined.joinCurrentFood())
                holds -= RuntimeHistoryReadHold.FOOD_CURRENT_TYPED_CENSUS_WRITER_CLOSURE_UNJOINED
        } else {
            holds += RuntimeHistoryReadHold.NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED
        }
    }

    internal suspend fun clear(): Unit = withContext(NonCancellable) {
        var failure: Throwable? = null
        if (!receiptMembershipFinished) try { receiptMembershipBuilder?.abort() }
        catch (caught: Throwable) { failure = caught }
        try { business?.clearCold() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        try { warmupReplay?.closeLocalLoans() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        try { if (coldTranscript != null) cold?.closeOriginalLoans() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        try { clearMemory() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        }
        try { coldTranscript?.close() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) failure.addSuppressed(caught)
        } finally { coldTranscript = null }
        failure?.let { throw it }
    }

    private var memoryCleared = false

    internal fun releaseEarlierPrefixStateKeepingEmployeeProof() {
        if (memoryCleared) return
        val employeeEntries = employees.releaseEarlierPrefixStateBeforeJoin()
        releaseEarlierPrefixStateAfterEmployeeCheck(employeeEntries, 1)
    }

    internal fun releaseChronologicalWarmupPrefixState(target: RuntimeHistoryColdReplayTarget) {
        if (memoryCleared) return
        val (employeeEntries, retainedCommands) = employees.releaseChronologicalWarmupPrefixBeforeJoin(target)
        releaseEarlierPrefixStateAfterEmployeeCheck(employeeEntries, retainedCommands)
    }

    internal fun releaseEarlierPrefixStateAfterEmployeeCheck(employeeEntries: Int, retainedCommands: Int = 1) {
        if (memoryCleared) return
        clearSharedTransientState()
        coldScanMemory?.retainOnlyEarlierEmployeeProof(employeeEntries, retainedCommands)
    }

    internal fun clearMemory() {
        if (memoryCleared) return
        employees.clear()
        earlierOriginal = null
        pendingEarlierTargetJoin?.clear(); pendingEarlierTargetJoin = null
        clearSharedTransientState()
        coldScanMemory?.close()
        memoryCleared = true
    }

    companion object {
        internal const val MAX_LINEAGE_HEADERS = 256
        internal const val LINEAGE_HEADER_BYTES = 4096L
        internal val STOCK_TABLES = listOf(RuntimeHistoryTableV2.STOCK_POSITION, RuntimeHistoryTableV2.STOCK_ALLOCATION,
            RuntimeHistoryTableV2.STOCK_RESERVATION, RuntimeHistoryTableV2.STOCK_VALUE)
        internal val ORIGINAL_PROTECTED_TABLES = setOf(RuntimeHistoryTableV2.ACCOUNT, RuntimeHistoryTableV2.POLICY,
            RuntimeHistoryTableV2.CONFIGURATION, RuntimeHistoryTableV2.ADMISSION, RuntimeHistoryTableV2.THROTTLE, RuntimeHistoryTableV2.AUTH_EVENT)

        internal suspend fun replayEarlierOrdinary(replay: RuntimeHistoryColdReplay,
            producer: RuntimeHistoryBusinessProducer, stockCodec: StockCanonicalProjectionV2,
            target: RuntimeHistoryColdReplayTarget): RuntimeHistoryColdReplayLoan {
            val budget = RuntimeHistoryColdScanMemory.open(replay.session, replay.transcript.records.memory)
            val scanner = try {
                RuntimeHistoryScanner(replay.session, producer = producer, stockCodec = stockCodec,
                    coldReplay = replay, earlierTarget = target, coldScanMemory = budget,
                    readmissionSource = replay.readmissionSource)
            } catch (failure: Throwable) {
                try { budget.close() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
                throw failure
            }
            return scanner.replayEarlierOrdinary()
        }

        internal suspend fun replayEarlierChronological(replay: RuntimeHistoryColdReplay,
            producer: RuntimeHistoryBusinessProducer, stockCodec: StockCanonicalProjectionV2,
            target: RuntimeHistoryColdReplayTarget): RuntimeHistoryColdReplayLoan {
            val budget = RuntimeHistoryColdScanMemory.open(replay.session, replay.transcript.records.memory)
            val scope = replay.WarmupScope()
            val scanner = try {
                scope.install()
                RuntimeHistoryScanner(replay.session, producer = producer, stockCodec = stockCodec,
                    coldReplay = replay, earlierTarget = target, coldScanMemory = budget,
                    readmissionSource = replay.readmissionSource, warmupReplay = scope)
            } catch (failure: Throwable) {
                try { scope.closeLocalLoans() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
                try { budget.close() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
                throw failure
            }
            return scanner.replayEarlierOrdinary()
        }

        suspend fun scanOriginal(session: SelfOwnedNativeHistoryReadSession,
            producer: RuntimeHistoryBusinessProducer? = null, stockCodec: StockCanonicalProjectionV2? = null,
            receiptMembershipFactory: (suspend (RuntimeHistoryColdMemory) -> RuntimeRetailCustomerReceiptMembershipBuilder)? = null):
            RuntimeHistoryReadSelection = scanSession(session, producer, stockCodec, receiptMembershipFactory, null)

        suspend fun scanReadmissionSource(source: NativeDeviceReadmissionHistoryReadV1,
            producer: RuntimeHistoryBusinessProducer?, stockCodec: StockCanonicalProjectionV2?): RuntimeHistoryReadSelection =
            scanSession(source.session, producer, stockCodec, null, source)

        private suspend fun scanSession(session: SelfOwnedNativeHistoryReadSession,
            producer: RuntimeHistoryBusinessProducer?, stockCodec: StockCanonicalProjectionV2?,
            receiptMembershipFactory: (suspend (RuntimeHistoryColdMemory) -> RuntimeRetailCustomerReceiptMembershipBuilder)?,
            readmissionSource: NativeDeviceReadmissionHistoryReadV1?): RuntimeHistoryReadSelection {
            historyShapeV2(readmissionSource == null || readmissionSource.session === session && receiptMembershipFactory == null)
            val useCold = producer != null && stockCodec != null && session.hasDataWorkspace &&
                ((session.original.record.parent?.commandSequence ?: 0L) > RuntimeBusinessHistoryJoin.MAX_COMMANDS ||
                    session.exceedsCommandCaptureLimits(
                        RuntimeBusinessHistoryJoin.MAX_COMMANDS, RuntimeBusinessHistoryJoin.MAX_VERSIONS))
            historyShapeV2(receiptMembershipFactory == null || producer?.retailCustomerReceiptEventClassifier != null && stockCodec != null)
            val memory = if (useCold || receiptMembershipFactory != null) RuntimeHistoryColdMemory() else null
            val budget = if (useCold) RuntimeHistoryColdScanMemory.open(session, checkNotNull(memory)) else null
            val membership = try { receiptMembershipFactory?.invoke(checkNotNull(memory)) }
            catch (failure: Throwable) {
                try { budget?.close() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
                throw failure
            }
            val scanner = try {
                RuntimeHistoryScanner(session, producer = producer, stockCodec = stockCodec, coldScanMemory = budget,
                    receiptMembershipBuilder = membership, receiptMembershipMemory = memory,
                    readmissionSource = readmissionSource)
            } catch (failure: Throwable) {
                withContext(NonCancellable) {
                    try { membership?.abort() } catch (cleanup: Throwable) {
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                    try { budget?.close() } catch (cleanup: Throwable) {
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                }
                throw failure
            }
            return scanner.scanAndClear()
        }

        suspend fun scanFencedPendingOriginal(session: SelfOwnedNativeHistoryReadSession): RuntimeHistoryReadSelection {
            val record = session.original.record
            historyShapeV2(record.firstChild == null && record.receipt == null && record.parent == null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.RETIRING && record.pending != null)
            val scanner = RuntimeHistoryScanner(session, pendingOriginalRecovery = true)
            return scanner.scanAndClear()
        }
    }

    private suspend fun scanAndClear(): RuntimeHistoryReadSelection {
        var failure: Throwable? = null
        val selection = try { scan() } catch (caught: Throwable) { failure = caught; null }
        try { clear() } catch (cleanup: Throwable) {
            if (failure == null) failure = cleanup
            else if (failure !== cleanup) failure.addSuppressed(cleanup)
        }
        try { currentCoroutineContext().ensureActive() } catch (caught: Throwable) {
            if (failure == null) failure = caught
            else if (failure !== caught) failure.addSuppressed(caught)
        }
        if (failure != null) {
            if (receiptMembershipFinished) withContext(NonCancellable) {
                try { receiptMembershipBuilder?.abort() } catch (cleanup: Throwable) {
                    if (failure !== cleanup) checkNotNull(failure).addSuppressed(cleanup)
                }
            }
            throw checkNotNull(failure)
        }
        return checkNotNull(selection)
    }
}

/** Internal selection DATA, not Found, a transferable complete-history proof or a writer grant. */
internal class RuntimeHistoryReadSelection(
    val receipt: LocalBranchInstallationReceiptV2,
    val firstChild: LocalInstallationCompletedChildFactsV2,
    holds: Set<RuntimeHistoryReadHold>,
    val recordDigest: PayloadDigest,
    val retailCustomerReceiptMembership: RuntimeRetailCustomerReceiptMembershipSeed?,
    val sourceAnchors: RuntimeHistorySourceAnchors?,
    val retailCustomerReceiptCrosswalk: RuntimeRetailCustomerReceiptAuditedSummary?,
    val accountCount: Long,
    val admissionCount: Long,
    val observedPendingChild: NativeHistoryRecordedHeadV2?,
    val heldFinitePurchaseApprovalSource: RuntimeHistoryHeldSourceSnapshot? = null,
) {
    private val unresolved = holds.toSet()
    val holds: Set<RuntimeHistoryReadHold> get() = unresolved.toSet()
    override fun toString(): String = "RuntimeHistoryReadSelectionV1([REDACTED])"
}
