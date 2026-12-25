package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryWireV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * Cohesive native-original intake, historical source restoration, frame-scoped import body,
 * and provenance/persistence collaborator for [AtomicMasterStore].
 */
internal class AtomicMasterNativeOriginalImporter(
    private val store: AtomicMasterStore,
    private val database: MasterRoomDatabase,
    private val dao: MasterDao,
    private val scope: BranchScope,
    private val authority: AuthorityIdentity,
    private val handlers: Map<CommandKey, MasterCommandHandler>,
    private val nativeOriginalImports: Map<NativeOriginalDomain, NativeOriginalImportInterpreter>,
    private val clock: MasterClock,
    private val fault: StoreFaultProbe,
    private val physicalRecordingGate: PhysicalRecordingExecutionGate,
    private val physicalInstructionRegistry: PhysicalInstructionPublicationRegistry?,
    private val runtimeHistoryOwner: RoomRuntimeHistoryOwner?,
    private val stockProjection: StockCanonicalProjectionV2?,
    private val physicalCoordinator: AtomicMasterPhysicalRecordingCoordinator,
) {
    private val nativeOriginalIngress = MutableStateFlow<NativeOriginalIntake?>(null)
    private val nativeOriginalInstalled = MutableStateFlow(false)
    private val nativeOriginalCalls = MutableStateFlow<List<NativeOriginalCall>>(emptyList())

    private class NativeOriginalCall(
        val invocation: NativeOriginalIntakeInvocation,
        val lease: NativeOriginalRetainedLease,
    )

    internal fun denyCalls() {
        nativeOriginalCalls.value.forEach { it.invocation.deny() }
    }

    /** No supplied owner/status flag can create this companion. Missing genuine D2-W stays HELD. */
    internal fun nativeOriginalIntakeFor(endpoint: LocalMasterEndpoint): NativeOriginalIntake? {
        if (physicalCoordinator.endpointFlow.value !== endpoint || runtimeHistoryOwner == null || physicalInstructionRegistry == null ||
            physicalRecordingGate !is NativeOriginalIntakeSource || physicalRecordingGate !is PhysicalRecordingInteractiveGate ||
            !physicalCoordinator.serviceLatch.current() || nativeOriginalImports.keys != NativeOriginalDomain.entries.toSet() ||
            NativeOriginalDomain.entries.any { physicalCoordinator.physicalAuthorizers[it.command]?.domainProfile != it.domainProfile }) return null
        val intake = NativeOriginalIntake(endpoint, physicalRecordingGate)
        check(nativeOriginalIngress.compareAndSet(null, intake)) { "Native original ingress already owned" }
        return intake
    }

    /** Exact already-registered association, including the first installation handshake.
     * Matching the association alone never admits enqueue/import: those also require the
     * completed history/source installation below. */
    internal fun ownsNativeOriginalIntake(endpoint: LocalMasterEndpoint, intake: NativeOriginalIntake): Boolean =
        physicalCoordinator.endpointFlow.value === endpoint && nativeOriginalIngress.value === intake &&
            intake.registeredSource === physicalRecordingGate && physicalCoordinator.serviceLatch.current()

    internal fun acceptsNativeOriginal(endpoint: LocalMasterEndpoint, intake: NativeOriginalIntake): Boolean =
        nativeOriginalInstalled.value && ownsNativeOriginalIntake(endpoint, intake)

    /** Runs as bounded Work on the SAME actual clean worker, including installation/restart wake. */
    internal suspend fun enqueueRetainedNativeOriginals(
        intake: NativeOriginalIntake,
        ingress: PhysicalRecordingOwnedIngress,
    ): NativeOriginalWorkerResult {
        if (!physicalCoordinator.physicalWorkerCurrent(ingress, currentCoroutineContext()) || nativeOriginalIngress.value !== intake ||
            intake.registeredSource !== physicalRecordingGate || !physicalCoordinator.serviceLatch.current()) return NativeOriginalWorkerResult.HELD
        val owner = runtimeHistoryOwner ?: return NativeOriginalWorkerResult.HELD
        if (!nativeOriginalInstalled.value) {
            // Concrete original owner registration only, never a callback/VERIFIED substitute.
            // The separately owned D2-W body must exist before this composition is available.
            owner.bindNativeOriginalIntake(store, database, ingress.endpointOwner, intake)
            check(intake.registeredSource.installedIntake(intake)) { "Native original source registration failed" }
            check(nativeOriginalInstalled.compareAndSet(false, true)) { "Native original source already installed" }
        }
        intake.registeredSource.enqueueRetainedOriginals()
        currentCoroutineContext().ensureActive()
        return if (physicalCoordinator.physicalWorkerCurrent(ingress, currentCoroutineContext()) && physicalCoordinator.serviceLatch.current())
            NativeOriginalWorkerResult.SETTLED else NativeOriginalWorkerResult.HELD
    }

    /**
     * Locator-only independent service custody. No employee principal, old session or permission
     * snapshot is made here. Native acquisition/recheck/release NEVER borrows a Room context.
     * The SAME concrete original history owner supplies the one outer transaction and its true
     * disposition. A thrown/unknown outer result retains the exact native lease for retirement.
     */
    internal suspend fun importNativeOriginalFromOwnedIngress(
        intake: NativeOriginalIntake,
        locator: NativeOriginalIntakeLocator,
        ingress: PhysicalRecordingOwnedIngress,
    ): NativeOriginalWorkerResult {
        if (!physicalCoordinator.physicalWorkerCurrent(ingress, currentCoroutineContext()) ||
            !acceptsNativeOriginal(ingress.endpointOwner, intake)) return NativeOriginalWorkerResult.HELD
        val owner = runtimeHistoryOwner ?: return NativeOriginalWorkerResult.HELD
        val source = intake.registeredSource
        val invocation = NativeOriginalIntakeInvocation(store, ingress.endpointOwner, source, locator, scope,
            physicalCoordinator.storeIncarnation, physicalCoordinator.serviceIncarnation, DomainId.random())
        var call: NativeOriginalCall? = null
        var disposition: NativeOriginalIntakeDisposition? = null
        var pendingWitness: NativeOriginalImportSettlementWitness? = null
        var releaseConfirmed = false
        var result = NativeOriginalWorkerResult.HELD
        var cleanupUncertain = false
        try {
            val acquired = try { source.acquireOriginal(invocation) }
                finally { invocation.sealHistoricalSources() }
            if (acquired is NativeOriginalAcquire.Retained) {
                // Take custody BEFORE any cancellation point after delivery. A wrong object is
                // uncertainty, not permission to release somebody else's native acquisition.
                check(acquired.lease.invocation === invocation) { "Native original acquisition owner mismatch" }
                val owned = NativeOriginalCall(invocation, acquired.lease)
                while (true) {
                    val current = nativeOriginalCalls.value
                    check(current.size < 128 && current.none { it.invocation === invocation })
                    if (nativeOriginalCalls.compareAndSet(current, current + owned)) break
                }
                call = owned
            }
            currentCoroutineContext().ensureActive()
            when (acquired) {
                NativeOriginalAcquire.Held -> reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_ACQUIRE_HELD)
                NativeOriginalAcquire.StorageUncertain -> result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                is NativeOriginalAcquire.Retained -> {
                    reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_ACQUIRE_RETAINED)
                    if (!physicalCoordinator.physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                        result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                    } else when (source.recheckOriginal(acquired.lease)) {
                        PhysicalRecordingNativeCheck.STORAGE_UNCERTAIN -> result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                        PhysicalRecordingNativeCheck.HELD -> {
                            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_RECHECK_HELD)
                            // This exact worker has NOT entered any Room/history-owner call.
                            disposition = NativeOriginalIntakeDisposition(invocation, NativeOriginalIntakeDisposition.State.DISPOSED)
                        }
                        PhysicalRecordingNativeCheck.VERIFIED -> {
                            currentCoroutineContext().ensureActive()
                            if (!physicalCoordinator.physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                                result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                            } else if (invocation.denied || !physicalCoordinator.serviceLatch.current()) {
                                // Still a known no-SQL path, not inference from an exception.
                                disposition = NativeOriginalIntakeDisposition(invocation, NativeOriginalIntakeDisposition.State.DISPOSED)
                            } else {
                                // Fixed real-owner entry. It owns one original parent, complete
                                // all-writer capture, finalization, actual outer COMMIT/cleanup and
                                // native settlement. Never replace this with MasterRuntimeVerifier.
                                reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_ENTERED)
                                val outer = owner.importNativeOriginal(store, intake, invocation, acquired.lease)
                                check(outer.invocation === invocation) { "Native original disposition owner mismatch" }
                                disposition = outer
                                when (outer.state) {
                                    NativeOriginalIntakeDisposition.State.UNCERTAIN -> {
                                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_UNCERTAIN)
                                        result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                                    }
                                    NativeOriginalIntakeDisposition.State.DISPOSED -> reportRuntimeHistoryStage(
                                        RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_DISPOSED)
                                    NativeOriginalIntakeDisposition.State.SETTLED -> {
                                        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OWNER_SETTLED)
                                        // Actual native recheck AFTER the real Room/native-history
                                        // owner returned, not an in-transaction provider callback.
                                        disposition = null // reacquire the release candidate only after real native recheck
                                        if (!physicalCoordinator.physicalWorkerCurrent(ingress, currentCoroutineContext())) {
                                            result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                                        } else {
                                            val recheck = source.recheckOriginal(acquired.lease)
                                            when {
                                                recheck == PhysicalRecordingNativeCheck.VERIFIED -> {
                                                    disposition = outer
                                                    if (source.retailImportSettlementWitnessOptIn) {
                                                        pendingWitness = outer.settlementWitness
                                                    }
                                                    result = NativeOriginalWorkerResult.SETTLED
                                                }
                                                recheck == PhysicalRecordingNativeCheck.HELD &&
                                                    ingress.endpointOwner.health.value == LocalMasterEndpointHealth.STOPPING &&
                                                    !physicalCoordinator.serviceLatch.current() -> {
                                                    // Actual outer settlement is known. Closing can deny use of
                                                    // this lease before the delivery recheck. Release only the
                                                    // temporary lease and keep the original for exact replay.
                                                    disposition = NativeOriginalIntakeDisposition(invocation,
                                                        NativeOriginalIntakeDisposition.State.DISPOSED)
                                                }
                                                else -> result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            // Accepted work belongs to this service. Unknown fate is retained, even if native
            // storage or the outer COMMIT completed before the cancelled continuation resumed.
            store.denyPhysicalRecording()
            throw cancelled
        } catch (failure: Exception) {
            reportPhysicalRecordingFailure(failure)
            result = NativeOriginalWorkerResult.STORAGE_UNCERTAIN
        } finally {
            invocation.deny()
            val owned = call
            if (owned != null) {
                val actual = disposition
                if (actual == null || actual.state == NativeOriginalIntakeDisposition.State.UNCERTAIN ||
                    !ingress.sameWorkerContext(currentCoroutineContext())) {
                    cleanupUncertain = true // retain in BOTH the store and the actual source registry
                } else {
                    val released = try { withContext(NonCancellable) { source.releaseOriginal(owned.lease, actual) } }
                    catch (_: Exception) { PhysicalRecordingNativeRelease.STORAGE_UNCERTAIN }
                    if (released != PhysicalRecordingNativeRelease.RELEASED) cleanupUncertain = true
                    else {
                        releaseConfirmed = actual.state == NativeOriginalIntakeDisposition.State.SETTLED
                        while (true) {
                            val current = nativeOriginalCalls.value
                            if (nativeOriginalCalls.compareAndSet(current, current.filterNot { it === owned })) break
                        }
                    }
                }
            }
            if (cleanupUncertain || result == NativeOriginalWorkerResult.STORAGE_UNCERTAIN) store.denyPhysicalRecording()
        }
        if (!cleanupUncertain && releaseConfirmed && result == NativeOriginalWorkerResult.SETTLED &&
            source.retailImportSettlementWitnessOptIn &&
            physicalCoordinator.physicalWorkerCurrent(ingress, currentCoroutineContext()) && physicalCoordinator.serviceLatch.current()) {
            pendingWitness?.let { witness ->
                try {
                    source.observeImportSettlementWitness(witness)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Lost or rejected witness delivery never turns a confirmed native release
                    // into STORAGE_UNCERTAIN and never treats a missing witness as persisted success.
                }
            }
        }
        return if (cleanupUncertain) NativeOriginalWorkerResult.STORAGE_UNCERTAIN else result
    }

    /**
     * BODY of the real owner-created native-original frame, never a second outer transaction.
     * The frame comes only from the SAME D2-W owner and binds this exact TransactionView before
     * its first read. It alone owns complete physical mutation capture/finalization/outer fate.
     * A returned enum is DATA, NOT proof that Room committed or native custody may be released.
     */
    internal suspend fun importNativeOriginalInFrame(
        frame: RoomRuntimeHistoryFrame,
        invocation: NativeOriginalIntakeInvocation,
        lease: NativeOriginalRetainedLease,
    ): NativeOriginalHistoryBodyResult {
        check(invocation.store === store && invocation.endpoint === physicalCoordinator.endpointFlow.value &&
            invocation.source === physicalRecordingGate && lease.invocation === invocation &&
            nativeOriginalCalls.value.singleOrNull { it.invocation === invocation }?.lease === lease)
        val view = TransactionView.forNativeOriginal(scope, dao, frame, store, invocation, lease)
        stockProjection?.let { view.bindNativeStock(store, frame, it) }
        fun held(stage: RuntimeHistoryDiagnosticStage): NativeOriginalHistoryBodyResult {
            reportRuntimeHistoryStage(stage)
            return NativeOriginalHistoryBodyResult.HELD
        }
        try {
            val result = run originalBody@ {
                if (invocation.denied) return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_BODY_DENIED)
                val native = lease.retained
                val domain = NativeOriginalDomain.entries.singleOrNull {
                    it.command == native.command && it.domainProfile == native.domainProfile
                } ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_DOMAIN_UNAVAILABLE)
                // HELD cashier preview: the retail payment original only, with the installed opt-in.
                if (store.retailCashierPreview && (domain != NativeOriginalDomain.RETAIL_PAYMENT_V3 ||
                        handlers[domain.command]?.let { h ->
                            store.admitsRetailCashierPreviewCommand(h, domain.command, native.originalBody, null, null)
                        } != true))
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_DOMAIN_UNAVAILABLE)
                val interpreter = nativeOriginalImports[domain] ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_DOMAIN_UNAVAILABLE)
                val projection = interpreter.project(native)
                if (projection.domain != domain || projection.scope != scope ||
                    projection.clientSource.allocationId != invocation.locator.clientAllocationId ||
                    // Cohost catalogues share the POS installation ID. Distributed catalogues
                    // have their own persisted namespace. That path must instead match the
                    // exact source snapshot restored by THIS invocation from THIS actual POS
                    // original owner; caller-supplied catalogue/retained DATA cannot attach it.
                    (projection.masterSource.installationId != frame.originalInstallationId &&
                        !invocation.matchesHistoricalMasterRoot(frame.originalInstallationId, native)) ||
                    projection.masterSource.deviceId != frame.originalAuthority.deviceId || frame.originalAuthority != authority)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PROJECTION_MISMATCH)
                val handler = handlers[domain.command] ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_HANDLER_MISMATCH)
                if (handler.normalize(native.originalBody) != native.originalBody ||
                    handler.physicalRecordingAction(native.originalBody) != PhysicalRecordingAction.RETAIN_ORIGINAL ||
                    handler.reservedOperationBinding(native.originalBody) != projection.reservedBinding)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_HANDLER_MISMATCH)
                val branch = dao.branch(scope.storageKey()) ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PARENT_MISMATCH)
                val parent = frame.originalParent
                if (!branch.writable || branch.assignmentId != authority.assignmentId.value || branch.deviceId != authority.deviceId.value ||
                    branch.epoch != authority.epoch.value || parent.commandEpoch != branch.epoch ||
                    parent.commandSequence != branch.sequence || parent.commandDigest.value != branch.journalHash)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PARENT_MISMATCH)
                if (domain == NativeOriginalDomain.RETAIL_PAYMENT_V3) {
                    view.bindNativeRetailCaptureCheckpoint(frame)
                } else if (frame.rootedBusinessReads) {
                    view.bindNativeOriginalCaptureCheckpoint(frame, domain)
                }
                val historicalStart = nativeOriginalStart(view, native, projection)
                    ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_START_UNAVAILABLE)
                if (domain == NativeOriginalDomain.RETAIL_PAYMENT_V3) {
                    view.bindNativeRecordedPaymentStart(historicalStart)
                }
                val digest = semanticDigest(scope, projection.originalActorId, domain.command, native.originalBody)
                val existing = view.retainedCommand(projection.recordingOperationId)
                if (existing != null) {
                    // PRIVATE original recognition only. Never an employee status/result API.
                    // The concrete reader verifies the current raw+advanced application lineage;
                    // matching IDs/digests alone neither authorize nor rematerialize the fact.
                    if (!matchesNativeOriginal(existing, native, projection, historicalStart, digest) ||
                        !view.withLiteralRevalidationBatch {
                            interpreter.verifyExisting(view, NativeOriginalImportContext(native, historicalStart, existing.recordedAt), existing)
                        })
                        return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_EXISTING_UNJOINED)
                    if (invocation.source.retailImportSettlementWitnessOptIn) {
                        frame.stageSameCutCohostAlreadyPresentCandidate(view, projection, existing, native, digest, authority)
                    }
                    return@originalBody NativeOriginalHistoryBodyResult.ALREADY_PRESENT
                }
                val at = clock.now().also(::requireEvidenceV1Time)
                val plan = view.withLiteralRevalidationBatch {
                    interpreter.prepare(view, NativeOriginalImportContext(native, historicalStart, at))
                }
                    ?: return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_PLAN_UNAVAILABLE)
                check(plan.domain == domain && plan.command == domain.command && plan.operationId == projection.recordingOperationId &&
                    plan.originalActorId == projection.originalActorId && plan.canonicalBody == native.originalBody &&
                    plan.semanticDigest == digest && plan.reservedBinding == projection.reservedBinding &&
                    plan.result.size in 1..NativeOriginalRetainedCodecV1.MAX_RESULT_BYTES)
                val changes = listOf(plan.rawOriginal, plan.initialApplication)
                NativeOriginalRetainedCodecV1.requireChanges(plan.domain, plan.operationId, changes)
                // Partial/advanced data is never overwritten, even if a bad interpreter proposed it.
                if (changes.any { view.aggregate(it.key) != null } || invocation.denied)
                    return@originalBody held(RuntimeHistoryDiagnosticStage.PHYSICAL_ORIGINAL_OUTPUT_OCCUPIED)
                val provenance = nativeOriginalProvenance(frame, invocation, native, projection, historicalStart, digest)
                if (invocation.source.retailImportSettlementWitnessOptIn) {
                    frame.stageFreshCohostImportSettlementCandidate(view, projection, provenance, native, digest, authority)
                }
                view.finishPreparationCheckpoints()
                store.invalidatePhysicalBeforeWrite(plan.operationId, changes.map { it.key }.toSet(), emptySet(), emptySet())
                frame.captureNativeOriginal(plan, projection, provenance)
                persistNativeOriginal(branch, plan, provenance, at)
                fault.at(StoreFaultPoint.BEFORE_COMMIT)
                // HELD MUST be a real rollback in the owner, even after tentative writes. The
                // owner's closed finalizer rechecks the same denial through its own commit cut.
                if (invocation.denied) NativeOriginalHistoryBodyResult.HELD else NativeOriginalHistoryBodyResult.IMPORTED
            }
            view.prepareNormalReturn()
            view.finishNow()
            return if (invocation.denied) NativeOriginalHistoryBodyResult.HELD else result
        } finally { view.close() }
    }

    /**
     * Read-only restoration of the exact generation-one source DATA for ONE actual native
     * acquisition. No locator/actor/key query is exposed. The kernel-created invocation and
     * original held certificate/requirement select the whole closed pair. Parsing the DATA
     * never recreates a Start or proves a remote OS force. Native source retention/rechecks
     * and the subsequent original-owner transaction remain required and unchanged.
     */
    internal suspend fun captureNativeOriginalSources(
        invocation: NativeOriginalIntakeInvocation,
        source: NativeOriginalIntakeSource,
        requirement: StoredBytes,
        encodedCertificate: StoredBytes,
    ): NativeOriginalSourceData? {
        // This detached historical source reader belongs to distributed acquisition.
        if (store.retailCashierPreview) return null
        fun sameAssociation(): Boolean = invocation.store === store &&
            invocation.endpoint === physicalCoordinator.endpointFlow.value && source === physicalRecordingGate &&
            invocation.source === source && invocation.scope == scope &&
            invocation.storeIncarnationId == physicalCoordinator.storeIncarnation &&
            invocation.serviceIncarnationId == physicalCoordinator.serviceIncarnation && nativeOriginalInstalled.value &&
            nativeOriginalIngress.value?.let { it.registeredSource === source &&
                ownsNativeOriginalIntake(invocation.endpoint, it) } == true
        if (!sameAssociation() || !physicalCoordinator.serviceLatch.current() || !invocation.claimHistoricalSources(source) ||
            requirement.size !in 1..PhysicalCommittedStartProjectionV1.MAX_REQUIREMENT_BYTES ||
            encodedCertificate.size !in 1..PhysicalCommittedStartProjectionV1.MAX_BYTES) return null
        return try {
            val certificate = PhysicalCommittedStartProjectionV1.parse(encodedCertificate)
            val domain = NativeOriginalDomain.entries.singleOrNull { it.command == certificate.command &&
                it.domainProfile == certificate.domainProfile && it.startKind == certificate.startKind }
                ?: return null
            if (certificate.scope != scope || certificate.requirementBytes != requirement ||
                domain !in nativeOriginalImports || certificate.sourceStamps.size != 2 ||
                certificate.sourceStamps.none { it.key.id == invocation.locator.clientAllocationId }) return null
            // The separately owned native acquisition has no borrowed Room context.
            // Enter this SAME database's actual native owner for the read-only cut;
            // a raw Room loan would dispatch without its watched ownership context.
            val restored = database.runtimeWriterConnection { connection ->
                connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                    // This cut returns DATA through a real known ROLLBACK. It has no
                    // employee grant or business/native write finalizer and must never
                    // commit an unfinalized native frame. The exact owner still observes
                    // actual outer rollback/cleanup before any snapshot escapes.
                    val restored = run sourceRead@ {
                        val view = TransactionView(scope, dao)
                        try {
                            val start = view.retainedCommand(certificate.intentOperationId)
                                ?: return@sourceRead null
                            if (!start.committed || start.nativeOriginalProvenance != null || start.scope != scope ||
                                start.originalActorId != certificate.originalActorId || start.command != certificate.command ||
                                start.semanticDigest != certificate.intentSemanticDigest ||
                                start.assignmentId != certificate.assignmentId || start.authorityEpoch != certificate.epoch ||
                                start.sequence != certificate.sequence || start.journalHash != certificate.journalHash ||
                                start.resultHash != certificate.resultDigest || start.recordedAt != certificate.recordedAt)
                                return@sourceRead null
                            val sources = mutableListOf<AggregateChange>()
                            for (stamp in certificate.sourceStamps) {
                                val original = start.aggregateWrites.singleOrNull { it.key == stamp.key }
                                    ?: return@sourceRead null
                                val current = view.aggregate(stamp.key) ?: return@sourceRead null
                                if (original.storageGeneration != Revision(1) || current.revision != Revision(1) ||
                                    original.schema != PhysicalRecordingSourceProfileV1.SCHEMA || current.schema != original.schema ||
                                    original.payload != current.payload || original.payloadDigest != current.digest ||
                                    stamp.schema != original.schema || stamp.generation != original.storageGeneration ||
                                    stamp.payloadDigest != original.payloadDigest || sha256(current.payload.copyBytes()) != current.digest)
                                    return@sourceRead null
                                sources += AggregateChange(stamp.key, null, original.schema, original.payload)
                            }
                            NativeOriginalSourceData(invocation, requirement, encodedCertificate, sources,
                                checkNotNull(runtimeHistoryOwner).frameFor(connection).originalInstallationId)
                        } finally { view.close() }
                    }
                    rollback(restored)
                }
            }
            if (restored == null) {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_ORIGINAL_SOURCE_UNAVAILABLE, null)
                null
            } else if (!invocation.historicalSourcesPending() || !physicalCoordinator.serviceLatch.current() || !sameAssociation()) {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_ORIGINAL_SOURCE_WINDOW_CLOSED, null)
                null
            } else restored.takeIf { invocation.retainHistoricalSources(it) }
        } catch (cancelled: CancellationException) { throw cancelled }
          catch (failure: Exception) {
              reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PHYSICAL_ORIGINAL_SOURCE_READ_FAILED, failure)
              null
          }
    }

    private suspend fun nativeOriginalStart(
        view: CommandReadView,
        native: NativeOriginalRetained,
        projection: NativeOriginalProjection,
    ): RetainedCommandEvidence? {
        val certificate = PhysicalCommittedStartProjectionV1.parse(native.certificate)
        val start = view.retainedCommand(projection.intentOperationId) ?: return null
        if (!start.committed || start.nativeOriginalProvenance != null || start.scope != scope ||
            start.operationId != projection.intentOperationId || start.originalActorId != projection.originalActorId ||
            start.command != projection.domain.command || start.semanticDigest != projection.intentSemanticDigest ||
            certificate.scope != scope || certificate.originalActorId != start.originalActorId ||
            certificate.intentOperationId != start.operationId || certificate.command != start.command ||
            certificate.intentSemanticDigest != start.semanticDigest || certificate.assignmentId != start.assignmentId ||
            certificate.epoch != start.authorityEpoch || certificate.sequence != start.sequence || certificate.journalHash != start.journalHash ||
            certificate.resultDigest != start.resultHash || certificate.recordedAt != start.recordedAt ||
            certificate.domainProfile != projection.domain.domainProfile || certificate.startKind != projection.domain.startKind ||
            certificate.masterDeviceId != projection.masterSource.deviceId || certificate.requirementBytes != native.canonicalRequirement) return null
        val sources = listOf(projection.masterSource, projection.clientSource)
        if (native.sourceRows.map { it.key }.toSet() != sources.map {
                AggregateKey(PhysicalRecordingSourceProfileV1.KIND, it.allocationId) }.toSet()) return null
        for (source in sources) {
            val key = AggregateKey(PhysicalRecordingSourceProfileV1.KIND, source.allocationId)
            val held = native.sourceRows.single { it.key == key }
            val row = view.aggregate(key) ?: return null
            val original = start.aggregateWrites.singleOrNull { it.key == key } ?: return null
            val stamp = certificate.sourceStamps.singleOrNull { it.key == key } ?: return null
            if (held.expectedRevision != null || row.revision != Revision(1) || row.schema != PhysicalRecordingSourceProfileV1.SCHEMA ||
                held.schema != row.schema || held.payload != row.payload || source.sourcePayloadDigest != row.digest ||
                sha256(held.payload.bytes()) != row.digest || original.storageGeneration != row.revision ||
                original.schema != row.schema || original.payload != row.payload || original.payloadDigest != row.digest ||
                stamp.schema != row.schema || stamp.generation != row.revision || stamp.payloadDigest != row.digest) return null
        }
        val key = ReservedOperations.key(projection.recordingOperationId)
        val fence = view.aggregate(key) ?: return null
        val reservation = view.reservedOperation(projection.recordingOperationId) ?: return null
        val originalFence = start.aggregateWrites.singleOrNull { it.key == key } ?: return null
        if (reservation.operationId != projection.recordingOperationId || reservation.actorId != projection.originalActorId ||
            reservation.command != projection.domain.command || reservation.targetBinding != projection.reservedBinding ||
            originalFence.storageGeneration != fence.revision || originalFence.schema != fence.schema ||
            originalFence.payload != fence.payload || originalFence.payloadDigest != fence.digest) return null
        return start
    }

    private fun matchesNativeOriginal(
        existing: RetainedCommandEvidence,
        native: NativeOriginalRetained,
        projection: NativeOriginalProjection,
        start: RetainedCommandEvidence,
        digest: PayloadDigest,
    ): Boolean {
        if (!existing.committed || existing.scope != scope || existing.operationId != projection.recordingOperationId ||
            existing.originalActorId != projection.originalActorId || existing.command != projection.domain.command ||
            existing.normalized != native.originalBody || existing.semanticDigest != digest ||
            existing.claimChanges.isNotEmpty() || existing.jobs.isNotEmpty() || existing.aggregateWrites.any { it.storageGeneration != Revision(1) }) return false
        NativeOriginalRetainedCodecV1.requireChanges(projection.domain, existing.operationId,
            existing.aggregateWrites.map { AggregateChange(it.key, null, it.schema, it.payload) })
        val provenance = existing.nativeOriginalProvenance ?: return true // genuine employee v1 original is also exact prior retention
        return provenance.historicalStart == nativeOriginalHistoricalStart(start, projection) &&
            provenance.nativeOriginal == nativeOriginalFacts(native, projection, digest)
    }

    private fun nativeOriginalHistoricalStart(
        start: RetainedCommandEvidence,
        projection: NativeOriginalProjection,
    ): NativeOriginalJournalProvenanceV1.HistoricalStart = NativeOriginalJournalProvenanceV1.HistoricalStart(
        start.originalActorId, start.operationId, start.command, start.semanticDigest, start.authenticationId, start.policyRevision,
        start.assignmentId, projection.masterSource.deviceId, start.authorityEpoch, start.sequence, start.journalHash, start.resultHash, start.recordedAt)

    private fun nativeOriginalFacts(
        native: NativeOriginalRetained,
        projection: NativeOriginalProjection,
        digest: PayloadDigest,
    ): NativeOriginalJournalProvenanceV1.NativeOriginal = NativeOriginalJournalProvenanceV1.NativeOriginal(
        projection.domain.domainProfile, projection.recordingOperationId, sha256(native.canonicalRequirement.bytes()),
        sha256(native.certificate.bytes()), sha256(native.originalBody.bytes()), digest, projection.masterSource, projection.clientSource)

    private fun nativeOriginalProvenance(
        frame: RoomRuntimeHistoryFrame,
        invocation: NativeOriginalIntakeInvocation,
        native: NativeOriginalRetained,
        projection: NativeOriginalProjection,
        start: RetainedCommandEvidence,
        digest: PayloadDigest,
    ): NativeOriginalJournalProvenanceV1 {
        val binding = frame.originalBinding.copyWireBytes()
        val commitment = try { sha256(binding) } finally { binding.fill(0) }
        return NativeOriginalJournalProvenanceV1(scope, nativeOriginalHistoricalStart(start, projection),
            nativeOriginalFacts(native, projection, digest), NativeOriginalJournalProvenanceV1.CurrentWriter(
                frame.originalInstallationId, frame.originalAuthority.deviceId,
                physicalCoordinator.storeIncarnation, physicalCoordinator.serviceIncarnation,
                invocation.invocationId, authority.assignmentId, authority.epoch, SelfOwnedNativeHistoryWireV2.PROFILE, commitment),
            NativeOriginalJournalProvenanceV1.RuntimeParent(JournalSequence(frame.originalParent.historySequence), frame.originalParent.historyDigest))
    }

    /** No fake LocalEmployeePrincipal and no path to money/stock/claims/jobs/source updates. */
    private suspend fun persistNativeOriginal(
        branch: BranchRow,
        plan: NativeOriginalImportPlan,
        provenance: NativeOriginalJournalProvenanceV1,
        at: UtcInstant,
    ) {
        val next = JournalSequence(branch.sequence).next()
        val historical = provenance.historicalStart
        val row = OperationRow(scope.storageKey(), plan.operationId.value, plan.originalActorId.value,
            plan.command.name, plan.command.version, plan.semanticDigest.value, "committed", plan.result.copyBytes(),
            sha256(plan.result.bytes()).value, next.value, authority.epoch.value, at.toString(),
            historical.authenticationId.value, historical.policyRevision.value)
        val changes = listOf(plan.rawOriginal, plan.initialApplication)
        val envelope = NativeOriginalRetainedCodecV1.encode(row, authority, PayloadDigest(branch.journalHash),
            plan.canonicalBody, changes, provenance)
        val hash = sha256(envelope)
        dao.insertOperation(row)
        fault.at(StoreFaultPoint.AFTER_RESULT)
        for (change in changes.sortedWith(compareBy({ it.key.kind }, { it.key.id.value }))) {
            val plain = change.payload.copyBytes()
            val stored = StorageBlobCompressionV1.encodeIfSmaller(plain, 64)
            dao.insertAggregate(AggregateRow(scope.storageKey(), change.key.kind, change.key.id.value, 1,
                change.schema, stored, sha256(plain).value))
        }
        fault.at(StoreFaultPoint.AFTER_EFFECTS)
        dao.insertJournal(JournalRow(scope.storageKey(), next.value, plan.operationId.value, authority.assignmentId.value,
            authority.epoch.value, branch.journalHash, hash.value, envelope))
        fault.at(StoreFaultPoint.AFTER_JOURNAL)
        // Distinct historical custody retention event, never a current employee command grant.
        dao.insertAudit(AuditRow(DomainId.random().value, scope.storageKey(), plan.operationId.value, "native-original.retained",
            plan.originalActorId.value, plan.originalActorId.value, historical.policyRevision.value, row.committedAt, plan.semanticDigest.value))
        fault.at(StoreFaultPoint.AFTER_AUDIT)
        val upload = frame(listOf("ukkera.journal-upload/v1", scope.branchId.value, authority.epoch.value.toString(),
            next.value.toString(), hash.value).map(String::encodeToByteArray))
        dao.insertOutbox(listOf(OutboxRow(scope.storageKey(), plan.operationId.value, 0, SYNC_JOB, upload, sha256(upload).value)))
        fault.at(StoreFaultPoint.AFTER_OUTBOX)
        check(dao.advance(scope.storageKey(), branch.revision, Revision(branch.revision).next().value, next.value, hash.value) == 1)
    }
}
