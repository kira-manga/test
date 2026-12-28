package com.ukkera.pos.security

import java.util.concurrent.atomic.AtomicLong


/**
 * Actual native V2 companion on the original P2 worker, keys, namespace and process lease.
 * N-only P2 state remains unchanged. Ordinary read/verification never initializes, repairs, signs a
 * missing receipt, settles a pending child, renews a head grant or creates a SQL permission.
 * The separate startup coordinator may classify only a fenced, completely scanned original
 * pending C1. Its actual close/custody checks and STOP-only result do not grant business use.
 */
internal class AndroidSelfOwnedHistoryAnchor(
    private val owner: AndroidSelfOwnedInstallationLifetime,
    private val environment: SelfOwnedOriginalEnvironment,
    private val work: AndroidOwnedInstallationWork,
    private val namespace: SelfOwnedOriginalDatabaseNamespace,
    private val signing: SelfOwnedOriginalSigning,
    private val material: SelfOwnedOriginalDataKeys,
    private val ownerIdentity: Any,
    private val lifetimeId: com.ukkera.pos.types.DomainId,
) {
    private var originalProposal: OriginalInstallationProposal? = null
    private var originalAttempt: OriginalInstallationAttempt? = null
    // Actual SQL/cleanup/native settlement creates the first completion. Closed-scan startup
    // can rebind an already native-settled C1 or positively classify its fenced original
    // pending child after complete original history/seed validation and actual native close.
    // No D2-R reader, deserializer, supplied facts, close callback or Boolean can do so.
    private var originalCompletion: OriginalInstallationCompletion? = null
    private var originalRetirement: OriginalAttemptRetirement? = null
    private class VerifiedReadSnapshot(
        val anchorEnvelopeDigest: PayloadDigest,
        val journalEnvelopeDigest: PayloadDigest,
        val snapshot: OriginalNativeHistorySnapshot,
    )

    private val cacheGate = Any()
    private val clearGeneration = AtomicLong(0L)

    /** Atomic immutable snapshot of the last fully verified settled read-only state (#901). */
    @Volatile private var lastVerifiedRead: VerifiedReadSnapshot? = null

    fun clearVerifiedReadCache() {
        synchronized(cacheGate) {
            clearGeneration.incrementAndGet()
            lastVerifiedRead = null
        }
    }

    /** First companion is possible only in the namespace actually created by this P2 run.
     * An immutable intention is forced first; restart never synthesizes a missing anchor. */
    fun initializeOriginalCompanion(initialization: AndroidOriginalCompanionInitialization) {
        initialization.requireAnchor(this)
        known(namespace.createdThisLifetime)
        guard()
        known(namespace.readHistoryAnchorBytes() == null)
        val binding = owner.readOriginalStateForHistoryNative().originalBinding
        val allocation = signing.originalHistoryAllocation(binding,initialization)
        namespace.retainHistoryOriginIntent(allocation.digest)
        val masterOriginal = owner.captureInitialMasterSdkOriginalNative(initialization, allocation)
        val initial = NativeHistoryAnchorRecordV2(allocation, 1, 0, null, null, null, null,
            null, null, emptyList(), null, null, null,
            recordFormat = SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT,
            masterSdkOriginal = masterOriginal)
        writeRecord(initial,initialization)
        val reread = readOriginal(initialization)
        known(reread.record.generation == 1L && reread.record.allocation.digest == allocation.digest &&
            reread.record.masterSdkOriginal?.descriptorDigest == masterOriginal.descriptorDigest)
    }

    fun signAndRetainOriginalTarget(attempt: OriginalInstallationAttempt) {
        val cut = observeHistoryTransition()
        val current = cut.original.record
        requireCurrentInstallationAttempt(attempt, current)
        val original = requireNotNull(current.attempt)
        if (original.targetApproval != null) return
        val target = signing.signOriginalTargetApproval(this, attempt, requireNotNull(original.humanApproval))
        retainObservedHistoryTransition(cut, next(current, attempt = original.copy(targetApproval = target)))
    }

    fun armOriginalSql(attempt: OriginalInstallationAttempt) {
        val cut = observeHistoryTransition()
        val current = cut.original.record
        requireCurrentInstallationAttempt(attempt, current)
        val a = requireNotNull(current.attempt)
        val approvals = requireNotNull(a.approvals)
        val submission = LocalBranchInstallationWireV2.targetApprovalFrame(attempt.snapshot, attempt.facts, approvals.human).digest
        // This force/readback MUST precede the first native file or SQLite open.
        retainObservedHistoryTransition(cut, next(current, attempt = a.copy(phase = NativeHistoryAttemptPhaseV2.SQL_SUBMISSION_ARMED,
            submissionDigest = submission)))
    }

    fun bindOriginalDatabase(identity: NativeHistoryDatabaseIdentity) {
        val cut = snapshotOriginal(); val old = cut.record
        old.nativeDatabase?.let { known(it == identity); return }
        val a = requireNotNull(old.attempt)
        known(a.phase == NativeHistoryAttemptPhaseV2.SQL_SUBMISSION_ARMED && old.parent == null && old.pending == null)
        retain(cut, next(old, database = identity, attempt = a.copy(phase = NativeHistoryAttemptPhaseV2.DATABASE_BOUND)))
    }

    fun retainRoomChild(frame: SelfOwnedNativeRoomFrame, child: NativeHistoryRecordedHeadV2,
        intent: NativeHistoryOriginalIntentV2, installation: SelfOwnedInstallationChild?,
        finalDeadline: NativeHistoryFinalDeadlineDeclaration?, protectedFinal: NativeHistoryProtectedFinalDeclaration?,
        businessPublications: NativeCompanyBusinessPublicationObservation?,
        businessPublicationDependencies: ByteArray?,
        ordinaryCommitEvidence: NativeOrdinaryCommitEvidenceV2? = null): OriginalNativeHistorySnapshot {
        known(frame.ownerIdentity === ownerIdentity && !frame.consumed && frame.nativeBegan &&
            frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN && frame.preparedChild == null)
        val ordinaryCut = if (isUntimedUnapprovedApply(frame, intent) && finalDeadline == null &&
            protectedFinal == null && businessPublications == null) observeHistoryTransition(ordinaryRoom = true) else null
        val cut = ordinaryCut?.original ?: snapshotOriginal()
        val old = cut.record
        known(old.pending == null && old.parent == frame.original.record.parent && old.nativeDatabase == frame.original.record.nativeDatabase)
        known(child.historySequence == (old.parent?.historySequence ?: 0L) + 1L)
        val a = requireNotNull(old.attempt)
        if (old.parent == null) {
            known(installation != null && a.phase == NativeHistoryAttemptPhaseV2.DATABASE_BOUND && intent.purposeTag == 1)
            val facts = requireNotNull(installation).facts
            known(facts.historyDigest == child.historyDigest && facts.installationGenesisDigest == child.installationGenesisDigest &&
                facts.receiptDigest == installation.receipt.digest && facts.issuedAttemptId == a.facts.issuedAttemptId &&
                facts.definitionDigest == requireNotNull(old.definition).definitionDigest)
        } else known(a.phase == NativeHistoryAttemptPhaseV2.COMPLETED && old.issuerAcknowledgement != null && installation == null)
        finalDeadline?.let { known(old.parent != null); it.requireIntent(intent) }
        protectedFinal?.let {
            known(old.parent != null); it.requireIntent(intent)
            if (intent.purposeTag in setOf(2, 3)) known(frame.approvedOperationId == intent.originalOperationId)
        }
        requireNativeApprovalFinalPair(intent, finalDeadline, protectedFinal)
        if (finalDeadline != null && protectedFinal != null) known(frame.approvedOperationId == intent.originalOperationId)
        val intentBytes = SelfOwnedNativeHistoryWireV2.encodeIntent(intent)
        val intentDigest = try { sha256(intentBytes) } finally { intentBytes.fill(0) }
        val publicationProof = if (businessPublications == null) {
            known(businessPublicationDependencies == null)
            null
        } else {
            known(frame.registeredBusinessPublicationObservation === businessPublications &&
                businessPublications.nativeFrame === frame && cut.recordDigest == frame.original.recordDigest &&
                businessPublications.originalAnchorDigest == frame.original.recordDigest &&
                businessPublications.originalAllocationDigest == old.allocation.digest &&
                old.parent != null && installation == null && intent.purposeTag in 2..3 &&
                intent.originalOperationId != null && intent.originalActorId != null &&
                intent.originalRequestId == intent.originalOperationId &&
                old.businessPublicationObservations.size < NativeBusinessPublicationObservationWire.MAX_OBSERVATIONS)
            val dependencies = businessPublicationDependencies ?: uncertain()
            try {
                known(sha256(dependencies) == intent.dependenciesDigest)
                NativeBusinessPublicationObservationWire.requireDependency(dependencies, businessPublications.dependencyFields())
            } catch (_: IllegalArgumentException) { uncertain() }
            val manifest = NativeBusinessPublicationObservationWire.encodeManifest(businessPublications.manifest)
            try { NativeHistoryBusinessPublicationObservationProof(old.allocation.coordinates.scope, old.allocation.digest,
                frame.original.recordDigest, requireNotNull(old.parent), frame.frameId, businessPublications.observationDigest,
                child, intentDigest, intent.purposeTag, intent.originalRequestId, requireNotNull(intent.originalOperationId),
                requireNotNull(intent.originalActorId), intent.originalRequestDigest, intent.dependenciesDigest,
                intent.originalFactsDigest, SelfOwnedOctetsV1(manifest)) }
            finally { manifest.fill(0) }
        }
        val ordinary = if (ordinaryCommitEvidence != null && old.recordFormat >= SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT)
            NativeOrdinaryRoomSubmission.RESERVED else NativeOrdinaryRoomSubmission.UNSUPPORTED
        val pending = NativeHistoryPendingV2(child, intent, finalDeadline, protectedFinal, publicationProof, ordinary)
        val prepared = next(old, pending = pending,
            recordFormat = when {
                ordinary == NativeOrdinaryRoomSubmission.RESERVED -> SelfOwnedNativeHistoryWireV2.ORDINARY_SUBMISSION_RECORD_FORMAT
                publicationProof != null -> maxOf(old.recordFormat, SelfOwnedNativeHistoryWireV2.BUSINESS_PUBLICATION_RECORD_FORMAT)
                protectedFinal != null -> maxOf(old.recordFormat, SelfOwnedNativeHistoryWireV2.PROTECTED_FINAL_RECORD_FORMAT)
                old.parent != null -> maxOf(old.recordFormat, SelfOwnedNativeHistoryWireV2.FINAL_DECISION_RECORD_FORMAT)
                else -> old.recordFormat
            },
            attempt = if (old.parent == null) a.copy(phase = NativeHistoryAttemptPhaseV2.NATIVE_PENDING) else a)
        if (ordinary == NativeOrdinaryRoomSubmission.RESERVED)
            known(prepared.isOrdinaryCommitWitnessCut() && frame.approvedOperationId == null && installation == null)
        // Encode the ACTUAL pending child before its force. The codec reserves the entire
        // possible final decision, so a captured successful sample cannot outgrow settlement.
        val capacity = SelfOwnedNativeHistoryWireV2.encodeRecord(prepared)
        capacity.fill(0)
        val preparedCut = if (ordinaryCut != null) retainObservedHistoryTransition(ordinaryCut, prepared)
            else retain(cut, prepared)
        frame.requiresOrdinaryCommitWitness = ordinary == NativeOrdinaryRoomSubmission.RESERVED
        frame.preparedChild = child; frame.installationChild = installation
        frame.preparedIntentDigest = intentDigest; frame.finalDeadline = finalDeadline
        frame.protectedFinal = protectedFinal
        frame.preparedBusinessPublicationProof = publicationProof
        return preparedCut
    }

    fun prepareOrdinaryCommitWitness(frame: SelfOwnedNativeRoomFrame,
        preparedCut: OriginalNativeHistorySnapshot, evidence: NativeOrdinaryCommitEvidenceV2): NativeOrdinaryCommitWitnessV2 {
        val record = preparedCut.record
        val pending = checkNotNull(record.pending)
        known(preparedCut.ownerIdentity === ownerIdentity && frame.ownerIdentity === ownerIdentity &&
            frame.nativeBegan && !frame.finalized && !frame.consumed && frame.approvedOperationId == null &&
            frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN && frame.preparedChild == pending.child &&
            frame.installationChild == null && record.parent == frame.original.record.parent &&
            record.nativeDatabase == frame.original.record.nativeDatabase && record.isOrdinaryCommitWitnessCut())
        val submission = if (pending.ordinarySubmission == NativeOrdinaryRoomSubmission.RESERVED) {
            known(frame.requiresOrdinaryCommitWitness)
            val current = observeHistoryTransition(ordinaryRoom = true)
            requireOriginalCutMatch(preparedCut, current.original)
            retainObservedHistoryTransition(current, next(current.original.record,
                pending = pending.copy(ordinarySubmission = NativeOrdinaryRoomSubmission.SUBMISSION_ALLOWED)))
        } else preparedCut
        val witness = NativeOrdinaryCommitWitnessV2.prepare(submission, evidence, material)
        try { guard(); return witness }
        catch (failure: Throwable) { witness.clear(); throw failure }
    }

    fun requireOrdinaryCommitWitness(original: OriginalNativeHistorySnapshot, sequence: Long,
        headerDigest: PayloadDigest, bytes: ByteArray): PayloadDigest {
        known(original.ownerIdentity === ownerIdentity && original.record.isOrdinaryCommitWitnessCut())
        val bodySeal = NativeOrdinaryCommitWitnessV2.requireAuthentic(original, sequence, headerDigest, bytes, material)
        requireSameOriginalCut(original)
        return bodySeal
    }

    internal fun settleWitnessedOrdinaryRoomChild(original: OriginalNativeHistorySnapshot,
        child: NativeHistoryRecordedHeadV2): OriginalNativeHistorySnapshot {
        val cut = requireSameOriginalCut(original)
        val old = cut.record
        known(old.isOrdinaryCommitWitnessCut() && old.pending?.child == child)
        return retain(cut, next(old, parent = child, pending = null))
    }

    internal fun abandonUnsubmittedOrdinaryRoomChild(original: OriginalNativeHistorySnapshot): OriginalNativeHistorySnapshot {
        val cut = requireSameOriginalCut(original)
        val old = cut.record
        known(old.isOrdinaryCommitWitnessCut() && old.pending?.ordinarySubmission == NativeOrdinaryRoomSubmission.RESERVED)
        return retain(cut, next(old, pending = null))
    }

    fun settleRoomAfterActualOuter(frame: SelfOwnedNativeRoomFrame): SelfOwnedNativeRoomSettlement {
        known(frame.ownerIdentity === ownerIdentity && !frame.consumed)
        val child = frame.preparedChild
        val disposition = frame.nativeDisposition
        known(disposition != SelfOwnedNativeSqlDisposition.UNKNOWN)
        if (child == null && (frame.readOnly || frame.isCleanUnmutated) && owner.dataUseDeniedNoIo()) {
            // Host retirement raced with an already-admitted read-only or clean unmutated loan.
            // No SQL mutation or history child was ever prepared; settle cleanly against the
            // original authenticated snapshot rather than firing an unknown native closure.
            environment.requireCurrent()
            val original = frame.original
            known(original.ownerIdentity === ownerIdentity && original.record.pending == null &&
                frame.installationChild == null &&
                disposition in setOf(SelfOwnedNativeSqlDisposition.NOT_SUBMITTED, SelfOwnedNativeSqlDisposition.ROLLED_BACK))
            frame.consumed = true
            return SelfOwnedNativeRoomSettlement(disposition, original)
        }
        if (child == null && frame.readOnly && frame.installationChild == null) {
            // Read-only Room frame with zero SQL mutation: verify live environment, work lifetime,
            // namespace continuity, and that the persisted anchor envelope bytes are byte-for-byte
            // unchanged since the frame's opening snapshotOriginal() before settling (#896).
            environment.requireExistingOriginalObservation()
            work.requireActive()
            if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            namespace.assertContinuity()
            val cached = lastVerifiedRead
            if (cached != null &&
                cached.snapshot.ownerIdentity === ownerIdentity &&
                cached.snapshot.lifetimeId == lifetimeId &&
                cached.snapshot.recordDigest == frame.original.recordDigest &&
                cached.snapshot.record.generation == frame.original.record.generation &&
                cached.snapshot.record.denialGeneration == frame.original.record.denialGeneration &&
                cached.snapshot.record.pending == null &&
                cached.snapshot.record.parent == frame.original.record.parent
            ) {
                val rawAnchor = namespace.readHistoryAnchorBytes()
                if (rawAnchor != null) {
                    val actualDigest = try { sha256(rawAnchor) } finally { rawAnchor.fill(0) }
                    if (actualDigest == cached.anchorEnvelopeDigest) {
                        work.requireActive()
                        if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                        frame.consumed = true
                        return SelfOwnedNativeRoomSettlement(disposition, frame.original)
                    }
                }
            }
        }
        val ordinaryCut = if (child != null && disposition == SelfOwnedNativeSqlDisposition.COMMITTED &&
            frame.original.record.parent != null && frame.approvedOperationId == null &&
            frame.finalDeadline == null && frame.protectedFinal == null &&
            frame.preparedBusinessPublicationProof == null) observeHistoryTransition(ordinaryRoom = true) else null
        val cut = ordinaryCut?.original ?: snapshotOriginal()
        val old = cut.record
        if (child == null) {
            known(old.pending == null && old.parent == frame.original.record.parent)
            frame.consumed = true
            return SelfOwnedNativeRoomSettlement(disposition, cut)
        }
        known(old.pending?.child == child && old.parent == frame.original.record.parent)
        if (disposition == SelfOwnedNativeSqlDisposition.COMMITTED) {
            known(frame.finalized)
            val deadline = old.pending?.finalDeadline
            val decision = frame.finalDeadlineDecision
            known(deadline == frame.finalDeadline && (deadline == null) == (decision == null))
            decision?.let {
                known(it.child == child && it.declaration == deadline && it.originalIntentDigest == frame.preparedIntentDigest &&
                    it.scope == old.allocation.coordinates.scope && it.originalAllocationDigest == old.allocation.digest)
            }
            val protectedDeclaration = old.pending?.protectedFinal
            val protectedDecision = frame.protectedFinalDecision
            known(protectedDeclaration == frame.protectedFinal && (protectedDeclaration == null) == (protectedDecision == null))
            protectedDecision?.let {
                known(it.child == child && it.declaration == protectedDeclaration &&
                    it.originalIntentDigest == frame.preparedIntentDigest && it.scope == old.allocation.coordinates.scope &&
                    it.originalAllocationDigest == old.allocation.digest)
            }
            if (decision != null && protectedDecision != null) {
                val pending = requireNotNull(old.pending)
                requireNativeApprovalFinalPair(pending.originalIntent, deadline, protectedDeclaration)
                known(frame.approvedOperationId == pending.originalIntent.originalOperationId &&
                    decision.child == protectedDecision.child && decision.originalIntentDigest == protectedDecision.originalIntentDigest)
            }
            val publicationProof = old.pending?.businessPublications
            known(publicationProof == frame.preparedBusinessPublicationProof)
            publicationProof?.let {
                known(it.child == child && it.originalIntentDigest == frame.preparedIntentDigest &&
                    it.scope == old.allocation.coordinates.scope && it.originalAllocationDigest == old.allocation.digest &&
                    it.preparationParent == frame.original.record.parent && it.frameId == frame.frameId &&
                    it.originalAnchorDigest == frame.original.recordDigest)
            }
            val first = frame.installationChild
            val a = requireNotNull(old.attempt)
            val role = old.roleIntent ?: NativeHistoryRoleIntentV2(NativeHistoryDesiredRoleV2.RUN, old.generation + 1,
                requireNotNull(old.definition).definition.originalRequestId, old.definition.definitionDigest, requireNotNull(a.targetApproval).digest)
            val nextRecord = next(old, parent = child, pending = null, role = role,
                attempt = if (first != null) a.copy(phase = NativeHistoryAttemptPhaseV2.COMPLETED) else a,
                firstChild = first?.facts ?: old.firstChild, receipt = first?.receipt ?: old.receipt,
                finalDecisions = if (decision == null) old.finalDeadlineDecisions else old.finalDeadlineDecisions + decision,
                protectedDecisions = if (protectedDecision == null) old.protectedFinalDecisions else old.protectedFinalDecisions + protectedDecision,
                publicationObservations = if (publicationProof == null) old.businessPublicationObservations
                    else old.businessPublicationObservations + publicationProof)
            val previousPending = checkNotNull(old.pending)
            val settled = if (ordinaryCut != null && isUntimedUnapprovedApply(frame, previousPending.originalIntent))
                retainObservedHistoryTransition(ordinaryCut, nextRecord) else retain(cut, nextRecord)
            if (first != null) originalCompletion = OriginalInstallationCompletion(ownerIdentity, Any(), requireNotNull(old.definition),
                a.facts, requireNotNull(a.approvals), first.receipt, first.facts, settled.record.generation, settled.recordDigest)
            frame.consumed = true
            return SelfOwnedNativeRoomSettlement(disposition, settled)
        }
        known(disposition == SelfOwnedNativeSqlDisposition.ROLLED_BACK)
        // A passed final sample is not COMMIT. A real rollback publishes no witness.
        frame.finalDeadlineDecision = null
        frame.protectedFinalDecision = null
        frame.preparedBusinessPublicationProof = null
        if (old.parent == null) {
            // Never erase a first-install pending capsule merely because the body threw.
            // Real rollback is known, but the issuer retirement join must remain explicit.
            val a = requireNotNull(old.attempt)
            val retiring = retain(cut, next(old, denial = old.denialGeneration + 1,
                attempt = a.copy(phase = NativeHistoryAttemptPhaseV2.RETIRING)))
            frame.consumed = true
            return SelfOwnedNativeRoomSettlement(disposition, retiring)
        }
        val settled = retain(cut, next(old, pending = null))
        frame.consumed = true
        return SelfOwnedNativeRoomSettlement(disposition, settled)
    }

    fun completedOriginalForIssuer(): OriginalInstallationCompletion {
        // An actual writer settlement or the narrowly checked closed-scan startup below
        // owns this capability. Parsed receipt bytes and pending SQL never supply it.
        return checkNotNull(originalCompletion).also(::requireOriginalCompletion)
    }

    /** Called only by the original native owner after consuming its exact fully traversed,
     * actually closed/reobserved read. All COMMIT/first-child facts must ALREADY be retained
     * in authenticated native state. This performs no write or repair of that state. */
    fun recoverSettledOriginalForIssuer(afterClosedRead: OriginalNativeHistorySnapshot) {
        known(originalCompletion == null && originalAttempt == null && originalRetirement == null)
        val cut = requireSameOriginalCut(afterClosedRead)
        val record = cut.record
        val original = requireNotNull(record.attempt)
        val definition = requireNotNull(record.definition)
        val parent = requireNotNull(record.parent)
        val first = requireNotNull(record.firstChild)
        val receipt = requireNotNull(record.receipt)
        known(record.nativeDatabase != null && record.pending == null && record.issuerAcknowledgement == null &&
            original.phase == NativeHistoryAttemptPhaseV2.COMPLETED && original.approvals != null &&
            record.retiredAttempts.all { it.issuerRetirementDigest != null })
        // Never turn a later suffix, rollback or an unsettled SQL result into the original C1.
        known(parent.historySequence == 1L && parent.commandSequence == 0L &&
            parent.commandEpoch == definition.definition.authorityEpoch.value &&
            parent.historyDigest == first.historyDigest &&
            parent.installationGenesisDigest == first.installationGenesisDigest &&
            parent.commandDigest == first.installationGenesisDigest &&
            first.originalAllocationDigest == record.allocation.digest &&
            first.definitionDigest == definition.definitionDigest &&
            first.issuedAttemptId == original.facts.issuedAttemptId &&
            first.receiptDigest == receipt.digest && receipt.genesis == first.installationGenesisDigest)
        originalCompletion = OriginalInstallationCompletion(ownerIdentity, Any(), definition,
            original.facts, requireNotNull(original.approvals), receipt, first, record.generation, cut.recordDigest)
    }

    /** New original-custody startup only, never a live writer's cancellation/finally. */
    fun fencePendingOriginalInstallation(): OriginalNativeHistorySnapshot {
        known(originalAttempt == null && originalCompletion == null && originalRetirement == null)
        val cut = snapshotOriginal()
        val record = cut.record
        val attempt = requireNotNull(record.attempt)
        requirePendingOriginal(record)
        if (attempt.phase == NativeHistoryAttemptPhaseV2.RETIRING) return cut // Already durably fenced.
        known(attempt.phase == NativeHistoryAttemptPhaseV2.NATIVE_PENDING && record.denialGeneration < Long.MAX_VALUE)
        return retain(cut, next(record, denial = record.denialGeneration + 1,
            attempt = attempt.copy(phase = NativeHistoryAttemptPhaseV2.RETIRING)))
    }

    /** Actual fully closed scan proved the ORIGINAL retained pending child is present, with
     * its full canonical C1/seed history. No schema/SQL write, absent-child inference, fresh
     * identity or replacement approval occurs here. The original native pending/intent remain
     * until this exact positive classification has been forced/read back under the old keys. */
    fun settlePendingOriginalInstallation(afterClosedRead: OriginalNativeHistorySnapshot,
        child: SelfOwnedInstallationChild): OriginalNativeHistorySnapshot {
        known(originalAttempt == null && originalCompletion == null && originalRetirement == null)
        val cut = requireSameOriginalCut(afterClosedRead)
        val record = cut.record
        requirePendingOriginal(record)
        val attempt = requireNotNull(record.attempt)
        known(attempt.phase == NativeHistoryAttemptPhaseV2.RETIRING && record.denialGeneration > attempt.denialGeneration)
        val definition = requireNotNull(record.definition)
        val pending = requireNotNull(record.pending)
        val facts = child.facts
        val receipt = child.receipt
        val approvals = requireNotNull(attempt.approvals)
        // Pure original receipt/approval/coordinate validation, NOT signing or human consent.
        LocalBranchInstallationWireV2.acknowledgement(definition, attempt.facts, approvals, receipt, facts)
        known(pending.child.historySequence == 1L && pending.child.commandSequence == 0L &&
            pending.child.commandEpoch == facts.commandEpoch.value &&
            pending.child.historyDigest == facts.historyDigest &&
            pending.child.installationGenesisDigest == receipt.genesis && pending.child.commandDigest == receipt.genesis)
        val intent = pending.originalIntent
        known(intent.purposeTag == 1 && intent.originalRequestId == definition.definition.originalRequestId &&
            intent.originalRequestDigest == definition.definitionDigest && intent.originalOperationId == null &&
            intent.originalActorId == null && intent.resources.isEmpty())
        val dependencies = definition.copyWireBytes()
        try {
            val encodedReceipt = LocalBranchInstallationWireV2.encodeReceipt(receipt)
            try { known(sha256(dependencies) == intent.dependenciesDigest && sha256(encodedReceipt) == intent.originalFactsDigest) }
            finally { encodedReceipt.fill(0) }
        } finally { dependencies.fill(0) }
        // Classification cannot undo the fence or promote a recovered original into RUN.
        val stopped = NativeHistoryRoleIntentV2(NativeHistoryDesiredRoleV2.STOP, record.generation + 1,
            definition.definition.originalRequestId, definition.definitionDigest, approvals.target.digest)
        val settled = retain(cut, next(record, parent = pending.child, pending = null, role = stopped,
            attempt = attempt.copy(phase = NativeHistoryAttemptPhaseV2.COMPLETED), firstChild = facts, receipt = receipt))
        originalCompletion = OriginalInstallationCompletion(ownerIdentity, Any(), definition,
            attempt.facts, approvals, receipt, facts, settled.record.generation, settled.recordDigest)
        return settled
    }

    private fun requirePendingOriginal(record: NativeHistoryAnchorRecordV2) {
        val attempt = requireNotNull(record.attempt)
        known(record.nativeDatabase != null && record.parent == null && record.firstChild == null && record.receipt == null &&
            record.issuerAcknowledgement == null && record.pending?.child?.historySequence == 1L &&
            attempt.approvals != null && attempt.submissionDigest != null &&
            attempt.phase in setOf(NativeHistoryAttemptPhaseV2.NATIVE_PENDING, NativeHistoryAttemptPhaseV2.RETIRING) &&
            record.retiredAttempts.all { it.issuerRetirementDigest != null } &&
            record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN)
    }

    fun requireIssuerParticipant(actualWork: AndroidOwnedInstallationWork, actualEnvironment: SelfOwnedOriginalEnvironment) {
        known(actualWork === work && actualEnvironment === environment)
        guard()
    }

    fun snapshotOriginal(): OriginalNativeHistorySnapshot {
        environment.requireExistingOriginalObservation()
        return readOriginal(null)
    }
    private fun readOriginal(
        initialization: AndroidOriginalCompanionInitialization?,
        ordinaryTransition: Boolean = false,
        observeEnvelope: ((PayloadDigest, SelfOwnedOriginalJournalState) -> Unit)? = null,
    ): OriginalNativeHistorySnapshot {
        initialization?.requireAnchor(this)
        known(!ordinaryTransition || initialization == null)
        // Fast path for operational reads when both persisted journal and history-anchor
        // envelopes are byte-for-byte unchanged since the last fully verified snapshot in this
        // active lifetime: still enforces live OS identity/no-impersonation, active lifetime,
        // non-denial, and live namespace continuity without re-signing, re-opening TPM keys,
        // or re-decrypting (#901).
        if (initialization == null) {
            environment.requireExistingOriginalObservation()
            work.requireActive()
            if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            val cached = lastVerifiedRead
            if (cached != null &&
                cached.snapshot.ownerIdentity === ownerIdentity &&
                cached.snapshot.lifetimeId == lifetimeId &&
                cached.snapshot.record.parent != null
            ) {
                namespace.assertContinuity()
                val rawState = namespace.readStateInBracket()
                val rawAnchor = namespace.readHistoryAnchorBytesInBracket()
                val matched = try {
                    rawState != null && rawAnchor != null &&
                        sha256(rawState) == cached.journalEnvelopeDigest &&
                        sha256(rawAnchor) == cached.anchorEnvelopeDigest
                } finally {
                    rawState?.fill(0)
                    rawAnchor?.fill(0)
                }
                if (matched) {
                    val observedJournal = if (observeEnvelope != null) guard() else null
                    work.requireActive()
                    if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                    if (observeEnvelope != null) {
                        observeEnvelope.invoke(cached.anchorEnvelopeDigest, checkNotNull(observedJournal))
                    }
                    return cached.snapshot
                }
            }
        }
        // An existing-reader snapshot (no initialization) is bracketed by the full BEFORE proof
        // here and the full AFTER proof below, which must authenticate the exact same journal
        // state before any result escapes. Its interior steps keep environment/work currentness
        // only. The initial-companion pathway keeps every full proof and is otherwise unchanged.
        val interior = initialization == null
        val genBefore = clearGeneration.get()
        val before = guard()
        val binding = before.originalBinding
        var pendingEnvelopeDigest: PayloadDigest? = null
        var pendingJournalDigest: PayloadDigest? = null
        fun readInterior(): OriginalNativeHistorySnapshot {
            if (interior) {
                val rawState = namespace.readStateInBracket()
                pendingJournalDigest = rawState?.let { try { sha256(it) } finally { it.fill(0) } }
            }
            val selected = signing.readHistoryEnvelope(
                binding, initialization, ordinaryTransition, observeEnvelope != null || interior, possessionBracketed = interior,
            ) {
                (if (interior) namespace.readHistoryAnchorBytesInBracket() else namespace.readHistoryAnchorBytes()) ?: uncertain()
            }
            val allocation = selected.allocation
            val envelope = selected.envelope
            var plaintext: ByteArray? = null
            try {
                val bytes = material.openStorage(selected.aad, envelope.nonce, envelope.ciphertext); plaintext = bytes
                known(bytes.size in 1..SelfOwnedNativeHistoryWireV2.MAX_ANCHOR_BYTES)
                val record = SelfOwnedNativeHistoryWireV2.decodeRecord(bytes)
                if(initialization!=null) requireInitialRecord(record)
                known(record.allocation.digest == allocation.digest &&
                    record.allocation.originalNativeBindingDigest == allocation.originalNativeBindingDigest)
                requireOriginalMasterSdkAssociation(record, allocation, initialization, fullProof = !interior)
                record.nativeDatabase?.let {
                    val expectedDigest = if (interior) namespace.historyNamespaceDigestInBracket() else namespace.historyNamespaceDigest()
                    known(it.boundNamespaceDigest == expectedDigest)
                }
                verifyOriginalProofs(record, fullProof = !interior, verifiedAllocation = allocation.takeIf { interior })
                val result = OriginalNativeHistorySnapshot(ownerIdentity, Any(), lifetimeId, binding, record, sha256(bytes), bytes.size)
                material.assertOriginalDataKeys()
                if (observeEnvelope != null || interior) {
                    // Defer envelope observation until after the postflight guard below.
                    pendingEnvelopeDigest = checkNotNull(selected.encodedDigest)
                }
                return result
            } finally { plaintext?.fill(0); selected.clear() }
        }
        val result = if (interior) owner.withJournalContinuityBracket { readInterior() } else readInterior()
        val after = guard()
        if (interior) {
            requireSameJournalState(before, after)
            val anchorDigest = pendingEnvelopeDigest
            val journalDigest = pendingJournalDigest
            synchronized(cacheGate) {
                if (clearGeneration.get() == genBefore &&
                    anchorDigest != null && journalDigest != null &&
                    result.record.pending == null && result.record.parent != null &&
                    !owner.dataUseDeniedNoIo()
                ) {
                    lastVerifiedRead = VerifiedReadSnapshot(anchorDigest, journalDigest, result)
                } else if (clearGeneration.get() == genBefore) {
                    lastVerifiedRead = null
                }
            }
        }
        observeEnvelope?.invoke(checkNotNull(pendingEnvelopeDigest), after)
        return result
    }

    fun requireSameOriginalCut(expected: OriginalNativeHistorySnapshot): OriginalNativeHistorySnapshot {
        known(expected.ownerIdentity === ownerIdentity && expected.lifetimeId == lifetimeId)
        val actual = snapshotOriginal()
        requireOriginalCutMatch(expected, actual)
        return actual
    }

    private fun requireOriginalCutMatch(expected: OriginalNativeHistorySnapshot, actual: OriginalNativeHistorySnapshot) {
        known(expected.ownerIdentity === actual.ownerIdentity && expected.lifetimeId == actual.lifetimeId)
        known(actual.record.generation == expected.record.generation && actual.recordDigest == expected.recordDigest &&
            actual.record.denialGeneration == expected.record.denialGeneration)
    }

    private fun verifyOriginalProofs(
        record: NativeHistoryAnchorRecordV2,
        fullProof: Boolean,
        verifiedAllocation: OriginalAllocationCommitmentV2?,
    ) {
        val attempt = record.attempt
        if (attempt != null) {
            val definition = requireNotNull(record.definition)
            val targetApproval = attempt.targetApproval
            if (targetApproval != null) {
                val human = requireNotNull(attempt.humanApproval)
                if (verifiedAllocation == null) signing.verifyOriginalTargetApproval(definition, attempt.facts, human, targetApproval)
                else signing.verifyRetainedHistoryTargetApproval(verifiedAllocation, definition, attempt.facts, human, targetApproval)
            } else {
                attempt.humanApproval?.let { signing.verifyOriginalHumanApproval(definition, attempt.facts, it) }
            }
            record.receipt?.let { receipt ->
                val first = requireNotNull(record.firstChild)
                val expected = LocalBranchInstallationWireV2.acknowledgement(definition,attempt.facts,requireNotNull(attempt.approvals),receipt,first)
                record.issuerAcknowledgement?.let { retained ->
                    val expectedBytes = expected.copyWireBytes()
                    try {
                        val actualBytes = retained.frame.copyWireBytes()
                        try { known(expectedBytes.contentEquals(actualBytes)) } finally { actualBytes.fill(0) }
                    } finally { expectedBytes.fill(0) }
                }
            }
        }
        record.issuerAcknowledgement?.let { signing.verifyOriginalAcknowledgement(it) }
        if (fullProof) guard() else interiorGuard()
    }

    /** Authenticating the companion also joins its SDK original to these CURRENT exact
     * native allocation/application participants. C1 preparation, completion and recovered
     * closure all read through this path; legacy absence never authorizes SDK acquisition. */
    private fun requireOriginalMasterSdkAssociation(record: NativeHistoryAnchorRecordV2,
        actualAllocation: OriginalAllocationCommitmentV2, initialization: AndroidOriginalCompanionInitialization?,
        fullProof: Boolean = true) {
        val original = record.masterSdkOriginal
        if (original == null) {
            known(record.recordFormat < SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT)
            return
        }
        known(record.recordFormat >= SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT &&
            original.allocation.originalNativeBindingDigest == actualAllocation.originalNativeBindingDigest &&
            original.namesInstalledTarget(environment, owner.materialAtOpen))
        val actualBytes = LocalBranchInstallationWireV2.encodeAllocation(actualAllocation)
        try {
            val originalBytes = LocalBranchInstallationWireV2.encodeAllocation(original.allocation)
            try { known(actualBytes.contentEquals(originalBytes)) } finally { originalBytes.fill(0) }
        } finally { actualBytes.fill(0) }
        // Only the first producer still holds a Kit. Existing readers never create one
        // just to turn persisted public DATA into evidence of current SDK custody.
        if (initialization != null) owner.requireInitialMasterSdkOriginalNative(initialization, original)
        if (fullProof) guard() else interiorGuard()
    }

    /**
     * Native producer for a proposal ONLY. Not exposed by the D2-R facade; the separately
     * approved D2-W owner must perform complete canonical/protected-seed capacity preflight
     * before calling. Existing original record is mandatory: missing companion is not fresh.
     */
    fun retainOriginalProposal(snapshot: LocalBranchInstallationSnapshotV2): OriginalInstallationProposal {
        val cut = snapshotOriginal(); val record = cut.record
        known(record.parent == null && record.pending == null && record.nativeDatabase == null && record.attempt == null)
        known(record.retiredAttempts.lastOrNull()?.issuerRetirementDigest != null || record.retiredAttempts.isEmpty())
        known(snapshot.allocationDigest == record.allocation.digest)
        val canonical = LocalBranchInstallationWireV2.snapshotDefinition(snapshot.definition)
        known(canonical.definitionDigest == snapshot.definitionDigest)
        val previous = record.definition
        known(previous == null || previous.definitionDigest == canonical.definitionDigest)
        // This native promise must exist BEFORE A0b accepts its durable P1 admission.
        // Definition alone is insufficient: after a terminal issuer join it is historical,
        // and must not silently reserve a fresh attempt or spend the last terminal force.
        val reservation = NativeHistoryInstallationReservationV2(record.retiredAttempts.size.toLong()+1,canonical.definitionDigest)
        known(record.installationReservation == null || record.installationReservation == reservation)
        val retained = if (previous == null || record.installationReservation == null)
            retain(cut, next(record,definition=canonical,reservation=reservation)) else cut
        requireInstallationReservation(retained.record,canonical)
        return OriginalInstallationProposal(ownerIdentity,Any(),canonical,retained.record.generation,retained.recordDigest)
            .also { originalProposal = it }
    }

    fun requireOriginalProposal(proposal: OriginalInstallationProposal): LocalBranchInstallationSnapshotV2 =
        requireOriginalProposal(proposal, snapshotOriginal().record)

    private fun requireOriginalProposal(
        proposal: OriginalInstallationProposal,
        actual: NativeHistoryAnchorRecordV2,
    ): LocalBranchInstallationSnapshotV2 {
        known(proposal.ownerIdentity === ownerIdentity && proposal === originalProposal)
        known(actual.parent == null && actual.pending == null && actual.nativeDatabase == null && actual.attempt == null &&
            actual.definition?.definitionDigest == proposal.snapshot.definitionDigest && actual.allocation.digest == proposal.snapshot.allocationDigest)
        known(actual.retiredAttempts.lastOrNull()?.issuerRetirementDigest != null || actual.retiredAttempts.isEmpty())
        requireInstallationReservation(actual,proposal.snapshot)
        return requireNotNull(actual.definition)
    }

    /**
     * Latent D2-W join, not exposed by P3. Only the SAME-work actual P1 helper can supply its
     * currently installed one-shot admission. Its durable claim/output/terminal capacity and
     * full reserved-ID census MUST precede this first attempt force. Raw head scalars, expired
     * snapshot facts, cancellation or a parsed reservation cannot replace that capability.
     */
    fun reserveOriginalInstallationAttempt(
        proposal: OriginalInstallationProposal,
        admission: AndroidLocalCompanyInstallationAdmission,
    ): OriginalInstallationAttempt {
        val cut = observeHistoryTransition()
        val previous = cut.original.record
        val snapshot = requireOriginalProposal(proposal, previous)
        known(previous.attempt == null && previous.retiredAttempts.size < SelfOwnedNativeHistoryWireV2.MAX_RETIRED_ATTEMPTS)
        requireInstallationReservation(previous,snapshot)
        val sequence = previous.retiredAttempts.size.toLong()+1
        val candidateId = AndroidP256Primitives.newId()
        val c = previous.allocation.coordinates; val h = snapshot.definition.human
        val reserved = setOf(c.allocationId,c.scope.organizationId,c.scope.companyId,c.scope.branchId,c.installationId,
            c.assignmentId,c.deviceId,c.storageInstanceId,c.storageKeyId,c.pepperKeyId,c.targetSigningKeyId,c.firstActorId,
            h.rootId,h.rootKeyId,h.foundingActionId,h.headAuthorityId,h.headEnrollmentId,h.headInstallationKeyId,
            snapshot.definition.originalRequestId,lifetimeId)
        known(candidateId !in reserved && previous.retiredAttempts.none { it.facts.issuedAttemptId == candidateId })
        // Consumed exactly once before any attempt write; refusal leaves P1's durable admission
        // reserved. The genuine P1 helper invalidates the token on this call's return OR throw.
        admission.requireBeforeAttemptRetention(this,work,environment,proposal,snapshot,sequence,candidateId)
        val clock = owner.historyClockSampleNative()
        known(candidateId != clock.issuerContextId && candidateId != clock.moment.bootId)
        val now = clock.moment.elapsedMillis
        // Both V1 (Android) and V2 (Desktop) bind the signed attempt to the original ceremony's
        // expiry; each subsequent native stage runs under its own watchdog deadline and revalidates
        // issuer authority before SQLite arm/commit.
        val deadline = admission.deadlineElapsedMillis
        work.requireActive()
        known(now >= 0 && deadline > now)
        // OS wall time is original audit information only. Cross-attempt UTC ordering is not
        // a purchasing schedule, cloud clock grant, startup condition or ceremony authority.
        val wall = System.currentTimeMillis(); known(wall >= 0)
        val facts = LocalInstallationAttemptFactsV2(candidateId,sequence,
            clock.issuerContextId,lifetimeId,previous.generation,cut.original.recordDigest,admission.headAccountRevision,admission.headCredentialRevision,
            admission.installationPurposeRevision,admission.installationKeyRevision,admission.protectedHeadStateDigest,
            cut.original.recordDigest,environment.bootCount,clock.moment.bootId,now,deadline,wall,null)
        val attempt = NativeHistoryAttemptRecordV2(facts,NativeHistoryAttemptPhaseV2.PRE_SQL,previous.denialGeneration,null,null,null,null)
        // Atomic native conversion of the retained capacity reservation into this exact
        // attempt. A failed/unknown force cannot cancel either side or refund its budget.
        val retained = retainObservedHistoryTransition(cut, next(previous, attempt = attempt, reservation = null))
        val value = OriginalInstallationAttempt(ownerIdentity,Any(),snapshot,facts,previous.denialGeneration)
        originalAttempt = value; originalProposal = null
        requireCurrentInstallationAttempt(value, retained.record)
        return value
    }

    /**
     * Additive attempt reservation for an independently enrolled additional-branch Master (serial > 1)
     * whose company authority lives on another host. The returned attempt still requires the company's
     * genuine INSTALLATION head signature before target signing and SQL arming can proceed.
     */
    fun reserveAdditionalBranchInstallationAttempt(
        proposal: OriginalInstallationProposal,
    ): OriginalInstallationAttempt {
        val cut = observeHistoryTransition()
        val previous = cut.original.record
        val snapshot = requireOriginalProposal(proposal, previous)
        known(previous.attempt == null && previous.retiredAttempts.size < SelfOwnedNativeHistoryWireV2.MAX_RETIRED_ATTEMPTS)
        requireInstallationReservation(previous, snapshot)
        val sequence = previous.retiredAttempts.size.toLong() + 1L
        val candidateId = AndroidP256Primitives.newId()
        val c = previous.allocation.coordinates; val h = snapshot.definition.human
        val reserved = setOf(c.allocationId,c.scope.organizationId,c.scope.companyId,c.scope.branchId,c.installationId,
            c.assignmentId,c.deviceId,c.storageInstanceId,c.storageKeyId,c.pepperKeyId,c.targetSigningKeyId,c.firstActorId,
            h.rootId,h.rootKeyId,h.foundingActionId,h.headAuthorityId,h.headEnrollmentId,h.headInstallationKeyId,
            snapshot.definition.originalRequestId,lifetimeId)
        known(candidateId !in reserved && previous.retiredAttempts.none { it.facts.issuedAttemptId == candidateId })
        val clock = owner.historyClockSampleNative()
        known(candidateId != clock.issuerContextId && candidateId != clock.moment.bootId)
        val now = clock.moment.elapsedMillis
        val deadline = now + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
        work.requireActive()
        known(now >= 0 && deadline > now)
        val wall = System.currentTimeMillis(); known(wall >= 0)
        val facts = LocalInstallationAttemptFactsV2(
            candidateId, sequence, clock.issuerContextId, lifetimeId, previous.generation,
            cut.original.recordDigest, 0L, 0L, 0L, 0L, cut.original.recordDigest, cut.original.recordDigest,
            environment.bootCount, clock.moment.bootId, now, deadline, wall, null,
        )
        val attempt = NativeHistoryAttemptRecordV2(facts, NativeHistoryAttemptPhaseV2.PRE_SQL, previous.denialGeneration, null, null, null, null)
        val retained = retainObservedHistoryTransition(cut, next(previous, attempt = attempt, reservation = null))
        val value = OriginalInstallationAttempt(ownerIdentity, Any(), snapshot, facts, previous.denialGeneration)
        originalAttempt = value; originalProposal = null
        requireCurrentInstallationAttempt(value, retained.record)
        return value
    }

    /** Historical original output may be reread after expiry/withdrawal. This does not sign. */
    fun readOriginalInstallationAttempt(): OriginalInstallationAttempt {
        val record = snapshotOriginal().record
        val stored = record.attempt ?: uncertain()
        val definition = record.definition ?: uncertain()
        val existing = originalAttempt
        if (existing != null && existing.facts == stored.facts && existing.denialGeneration == stored.denialGeneration &&
            existing.snapshot.definitionDigest == definition.definitionDigest) return existing
        return OriginalInstallationAttempt(ownerIdentity,Any(),definition,stored.facts,stored.denialGeneration).also { originalAttempt = it }
    }
    fun readOriginalInstallationAttempt(attempt: OriginalInstallationAttempt): OriginalInstallationAttempt {
        requireHistoricalAttempt(attempt, snapshotOriginal().record)
        return attempt
    }

    fun requireOriginalAttemptForIssuance(attempt: OriginalInstallationAttempt) {
        requireCurrentInstallationAttempt(attempt, snapshotOriginal().record)
    }

    private fun requireCurrentInstallationAttempt(attempt: OriginalInstallationAttempt, actual: NativeHistoryAnchorRecordV2) {
        requireHistoricalAttempt(attempt, actual)
        known(actual.parent == null && actual.pending == null && actual.nativeDatabase == null &&
            actual.attempt?.phase == NativeHistoryAttemptPhaseV2.PRE_SQL && actual.denialGeneration == attempt.denialGeneration)
        val clock = owner.historyClockSampleNative(); val facts = attempt.facts
        known(facts.nativeCustodyLifetimeId == lifetimeId && facts.issuerContextId == clock.issuerContextId &&
            facts.osBootCount == environment.bootCount && facts.monotonicBootId == clock.moment.bootId &&
            clock.moment.elapsedMillis >= facts.observedElapsedMillis && clock.moment.elapsedMillis < facts.deadlineElapsedMillis)
        known(owner.newCeremoniesAllowedNoIo())
    }

    /**
     * P1 has already forced/reread its exact original issued proof. Rejoining those exact bytes
     * is bookkeeping, not another signature or fresh head authentication. A conflicting proof
     * cannot replace a prior output, including after withdrawal/expiry/caller cancellation.
     */
    fun retainOriginalIssuerApproval(attempt: OriginalInstallationAttempt, proof: LocalInstallationSignedApprovalV2) {
        val cut = observeHistoryTransition()
        val previous = cut.original.record
        requireHistoricalAttempt(attempt, previous)
        val stored = requireNotNull(previous.attempt)
        signing.verifyOriginalHumanApproval(attempt.snapshot,attempt.facts,proof)
        stored.humanApproval?.let { known(it.digest == proof.digest); return }
        known(stored.phase == NativeHistoryAttemptPhaseV2.PRE_SQL && previous.denialGeneration == attempt.denialGeneration)
        // A0b independently checks its retained claim against this exact original snapshot,
        // facts and signed HUMAN envelope. This field references that output, not claim absence.
        val updated = stored.copy(issuerClaimDigest=proof.digest,humanApproval=proof)
        retainObservedHistoryTransition(cut, next(previous, attempt = updated))
    }

    fun requireOriginalCompletion(completion: OriginalInstallationCompletion) {
        known(completion.ownerIdentity === ownerIdentity && completion === originalCompletion)
        val record = snapshotOriginal().record
        val attempt = record.attempt ?: uncertain()
        known(record.pending == null && record.parent != null && attempt.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
            record.firstChild == completion.childFacts && record.receipt?.digest == completion.receipt.digest &&
            record.definition?.definitionDigest == completion.snapshot.definitionDigest && attempt.facts == completion.facts)
    }
    fun retainOriginalIssuerAcknowledgement(completion: OriginalInstallationCompletion, acknowledgement: LocalInstallationSignedAcknowledgementV2) {
        requireOriginalCompletion(completion)
        val expected = LocalBranchInstallationWireV2.acknowledgement(completion.snapshot,completion.facts,
            completion.approvals,completion.receipt,completion.childFacts)
        known(expected.digest == acknowledgement.frame.digest)
        signing.verifyOriginalAcknowledgement(acknowledgement)
        val cut = snapshotOriginal(); val previous = cut.record
        previous.issuerAcknowledgement?.let { known(it.digest == acknowledgement.digest); return }
        retain(cut,next(previous,acknowledgement=acknowledgement))
    }

    /**
     * No D2-R producer exists for this capability. D2-W must irreversibly fence the exact old
     * attempt under its real admission gate, drain actual key/SQL jobs and outer loans, and
     * complete both actual raw closes before a RECONCILED_UNINSTALLED token can be registered.
     * ARMED is NOT DB_BOUND, and a missing file/signature never proves NEVER_SUBMITTED.
     */
    fun requireOriginalRetirement(retirement: OriginalAttemptRetirement) {
        known(retirement.ownerIdentity === ownerIdentity && retirement === originalRetirement)
        val record = snapshotOriginal().record
        val retained = record.retiredAttempts.singleOrNull { it.facts.issuedAttemptId == retirement.facts.issuedAttemptId } ?: uncertain()
        known(retained.facts == retirement.facts && retained.digest == retirement.retirementDigest &&
            retained.denialGeneration == retirement.denialGeneration && record.denialGeneration >= retirement.denialGeneration)
        known(record.pending == null && record.parent == null)
        val actual = retained.copyEvidenceBytes()
        try {
            val supplied = retirement.copyEvidenceBytes()
            try { known(actual.contentEquals(supplied)) } finally { supplied.fill(0) }
        } finally { actual.fill(0) }
    }
    fun retainOriginalIssuerRetirement(retirement: OriginalAttemptRetirement, issuerClaimDigest: PayloadDigest) {
        requireOriginalRetirement(retirement)
        val cut = snapshotOriginal(); val previous = cut.record
        val entry = previous.retiredAttempts.single { it.facts.issuedAttemptId == retirement.facts.issuedAttemptId }
        entry.issuerRetirementDigest?.let { known(it == issuerClaimDigest); return }
        val evidence = entry.copyEvidenceBytes()
        try {
            val updated = NativeHistoryRetiredAttemptV2(entry.facts,entry.fate,entry.denialGeneration,evidence,issuerClaimDigest)
            retain(cut,next(previous,retired=previous.retiredAttempts.map { if (it === entry) updated else it }))
        } finally { evidence.fill(0) }
    }

    private fun requireHistoricalAttempt(value: OriginalInstallationAttempt, record: NativeHistoryAnchorRecordV2) {
        known(value.ownerIdentity === ownerIdentity && value === originalAttempt)
        val original = record.attempt ?: uncertain()
        known(original.facts == value.facts && original.denialGeneration == value.denialGeneration &&
            record.definition?.definitionDigest == value.snapshot.definitionDigest && record.allocation.digest == value.snapshot.allocationDigest)
    }

    /** Original-key force/replace/reread. Never an arbitrary generation/head reset. */
    private fun retain(previous: OriginalNativeHistorySnapshot, next: NativeHistoryAnchorRecordV2): OriginalNativeHistorySnapshot {
        return forceTransition(requireSameOriginalCut(previous).record, next)
    }

    /** One synchronous, authenticated anchor observation, consumed before the write. */
    private class HistoryTransitionCut(
        val original: OriginalNativeHistorySnapshot,
        val envelopeDigest: PayloadDigest,
        val journalState: SelfOwnedOriginalJournalState,
        val ordinaryRoom: Boolean,
    )

    private fun isUntimedUnapprovedApply(
        frame: SelfOwnedNativeRoomFrame,
        intent: NativeHistoryOriginalIntentV2,
    ): Boolean = frame.original.record.parent != null && frame.approvedOperationId == null &&
        intent.purposeTag == 2 && intent.originalOperationId != null &&
        intent.originalOperationId == intent.originalRequestId && intent.originalActorId != null

    private fun observeHistoryTransition(ordinaryRoom: Boolean = false): HistoryTransitionCut {
        environment.requireExistingOriginalObservation()
        var envelopeDigest: PayloadDigest? = null
        var journalState: SelfOwnedOriginalJournalState? = null
        val original = readOriginal(null, ordinaryTransition = ordinaryRoom) { digest, state ->
            envelopeDigest = digest
            journalState = state
        }
        return HistoryTransitionCut(original, checkNotNull(envelopeDigest), checkNotNull(journalState), ordinaryRoom)
    }

    private fun retainObservedHistoryTransition(
        selected: HistoryTransitionCut,
        next: NativeHistoryAnchorRecordV2,
    ): OriginalNativeHistorySnapshot {
        val current = selected.original.record
        known(selected.original.ownerIdentity === ownerIdentity && selected.original.lifetimeId == lifetimeId)
        // The physical namespace reads the actual file and checks its identity. An exact
        // envelope match carries the deterministic checks from this synchronous observation.
        // Journal continuity and key possession are rechecked before the force.
        environment.requireExistingOriginalObservation()
        val before = guard()
        requireSameJournalState(selected.journalState, before)
        val actual = namespace.readHistoryAnchorBytes() ?: uncertain()
        try { known(sha256(actual) == selected.envelopeDigest) } finally { actual.fill(0) }
        current.nativeDatabase?.let { known(it.boundNamespaceDigest == namespace.historyNamespaceDigest()) }
        material.assertOriginalDataKeys()
        return forceTransition(current, next, before, ordinaryRoom = selected.ordinaryRoom)
    }

    private class WrittenHistoryRecord(
        val recordDigest: PayloadDigest,
        val encodedDigest: PayloadDigest,
        val plaintextSize: Int,
        val journalBeforeSealing: SelfOwnedOriginalJournalState,
    )

    private fun forceTransition(
        current: NativeHistoryAnchorRecordV2,
        next: NativeHistoryAnchorRecordV2,
        originalJournalBefore: SelfOwnedOriginalJournalState? = null,
        ordinaryRoom: Boolean = false,
    ): OriginalNativeHistorySnapshot {
        // No writer exemption, including role/denial bookkeeping, repeated unknown cuts
        // or issuer joins. Only closed lifecycle progress can consume the reserved tail.
        NativeHistoryLifecycleCapacityV2.requireTransition(current,next)
        val written = writeRecord(next, originalJournalBefore = originalJournalBefore)
        val genAfterWrite = clearGeneration.get()
        if (current.parent != null && next.parent != null) {
            // Operational transition on an already-installed branch (excludes first installation
            // completion current.parent == null -> next.parent != null): writeRecord just sealed
            // with live AES, signed with live hardware P-256, and atomically replaced+fsynced the
            // anchor file. Verify physical readback bytes, namespace digest, and post-write journal
            // continuity instead of paying a redundant full re-decrypt/re-verify pass (#901).
            environment.requireExistingOriginalObservation()
            work.requireActive()
            if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            val readback = namespace.readHistoryAnchorBytes() ?: uncertain()
            val readbackDigest = try { sha256(readback) } finally { readback.fill(0) }
            known(readbackDigest == written.encodedDigest)
            next.nativeDatabase?.let { known(it.boundNamespaceDigest == namespace.historyNamespaceDigestInBracket()) }
            val rawState = namespace.readStateInBracket() ?: uncertain()
            val stateDigest = try { sha256(rawState) } finally { rawState.fill(0) }
            val after = guard()
            requireSameJournalState(written.journalBeforeSealing, after)
            work.requireActive()
            if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            val actual = OriginalNativeHistorySnapshot(
                ownerIdentity, Any(), lifetimeId, after.originalBinding, next, written.recordDigest, written.plaintextSize,
            )
            synchronized(cacheGate) {
                if (clearGeneration.get() == genAfterWrite && !owner.dataUseDeniedNoIo()) {
                    lastVerifiedRead = VerifiedReadSnapshot(written.encodedDigest, stateDigest, actual)
                } else {
                    lastVerifiedRead = null
                }
            }
            return actual
        }
        val actual = if (!ordinaryRoom) snapshotOriginal() else {
            environment.requireExistingOriginalObservation()
            readOriginal(null, ordinaryTransition = true)
        }
        known(actual.record.generation == next.generation && actual.recordDigest == written.recordDigest)
        return actual
    }

    private fun requireInitialRecord(record: NativeHistoryAnchorRecordV2) {
        val original = record.masterSdkOriginal ?: uncertain()
        known(record.recordFormat==SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT &&
            original.compositionProfile == environment.profile.sdkProfile &&
            original.exactDeviceName == original.compositionProfile.deviceName(record.allocation.coordinates.deviceId) &&
            record.generation==1L && record.denialGeneration==0L && record.definition==null && record.nativeDatabase==null &&
            record.parent==null && record.pending==null && record.roleIntent==null && record.attempt==null &&
            record.retiredAttempts.isEmpty() && record.firstChild==null && record.receipt==null &&
            record.issuerAcknowledgement==null && record.installationReservation==null && record.finalDeadlineDecisions.isEmpty() &&
            record.protectedFinalDecisions.isEmpty() && record.businessPublicationObservations.isEmpty())
    }
    private fun writeRecord(
        next: NativeHistoryAnchorRecordV2,
        initialization: AndroidOriginalCompanionInitialization? = null,
        originalJournalBefore: SelfOwnedOriginalJournalState? = null,
    ): WrittenHistoryRecord {
        if(initialization==null) environment.requireExistingOriginalObservation()
        else {
            initialization.requireAnchor(this); requireInitialRecord(next)
            requireOriginalMasterSdkAssociation(next, next.allocation, initialization)
        }
        clearVerifiedReadCache()
        val plaintext = SelfOwnedNativeHistoryWireV2.encodeRecord(next)
        val aad = SelfOwnedNativeHistoryWireV2.envelopeAad(next.allocation)
        var nonce: ByteArray? = null; var ciphertext: ByteArray? = null
        var signature: ByteArray? = null; var envelope: ByteArray? = null
        try {
            // The reread must authenticate the exact canonical plaintext passed to sealing.
            val recordDigest = sha256(plaintext)
            val plaintextSize = plaintext.size
            // For the existing ordinary child, this full observation also closes the
            // journal bracket around its reobserved envelope and native data keys.
            val journalBeforeSealing = guard()
            if (originalJournalBefore != null) requireSameJournalState(originalJournalBefore, journalBeforeSealing)
            // The original key requires randomized encryption. The native key store must
            // generate the 12-byte IV; a caller-selected IV is refused even when random.
            val sealed = material.sealStorage(aad, plaintext, SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val actualNonce = sealed.nonce; nonce = actualNonce
            val encrypted = sealed.ciphertext; ciphertext = encrypted
            val signed = signing.signHistoryEnvelope(next.allocation, aad, actualNonce, encrypted,initialization); signature = signed
            val encoded = SelfOwnedNativeHistoryWireV2.encodeEnvelope(actualNonce, encrypted, signed); envelope = encoded
            val encodedDigest = sha256(encoded)
            namespace.retainHistoryAnchorBytes(encoded)
            if (initialization != null) requireOriginalMasterSdkAssociation(next, next.allocation, initialization)
            return WrittenHistoryRecord(recordDigest, encodedDigest, plaintextSize, journalBeforeSealing)
        } finally { plaintext.fill(0); aad.fill(0); nonce?.fill(0); ciphertext?.fill(0); signature?.fill(0); envelope?.fill(0) }
    }

    private fun next(old: NativeHistoryAnchorRecordV2, definition: LocalBranchInstallationSnapshotV2? = old.definition,
        attempt: NativeHistoryAttemptRecordV2? = old.attempt, retired: List<NativeHistoryRetiredAttemptV2> = old.retiredAttempts,
        acknowledgement: LocalInstallationSignedAcknowledgementV2? = old.issuerAcknowledgement,
        reservation: NativeHistoryInstallationReservationV2? = old.installationReservation,
        database: NativeHistoryDatabaseIdentity? = old.nativeDatabase,
        parent: NativeHistoryRecordedHeadV2? = old.parent, pending: NativeHistoryPendingV2? = old.pending,
        role: NativeHistoryRoleIntentV2? = old.roleIntent, denial: Long = old.denialGeneration,
        firstChild: LocalInstallationCompletedChildFactsV2? = old.firstChild,
        receipt: LocalBranchInstallationReceiptV2? = old.receipt,
        recordFormat: Int = old.recordFormat,
        finalDecisions: List<NativeHistoryFinalDeadlineDecision> = old.finalDeadlineDecisions,
        protectedDecisions: List<NativeHistoryProtectedFinalDecision> = old.protectedFinalDecisions,
        publicationObservations: List<NativeHistoryBusinessPublicationObservationProof> = old.businessPublicationObservations): NativeHistoryAnchorRecordV2 {
        known(old.generation < Long.MAX_VALUE)
        return NativeHistoryAnchorRecordV2(old.allocation,old.generation+1,denial,definition,database,
            parent,pending,role,attempt,retired,firstChild,receipt,acknowledgement,reservation,recordFormat,finalDecisions,protectedDecisions,
            publicationObservations, masterSdkOriginal = old.masterSdkOriginal)
    }
    private fun requireInstallationReservation(record: NativeHistoryAnchorRecordV2, snapshot: LocalBranchInstallationSnapshotV2) {
        known(record.attempt == null && record.definition?.definitionDigest == snapshot.definitionDigest &&
            record.installationReservation == NativeHistoryInstallationReservationV2(record.retiredAttempts.size.toLong()+1,snapshot.definitionDigest))
        // Canonical encoding checks the derived byte AND monotone-generation/denial
        // obligations. The authenticated reservation survives unrelated writes/restart.
        val bytes = SelfOwnedNativeHistoryWireV2.encodeRecord(record)
        bytes.fill(0)
    }
    /** Interior step of a read already bracketed by full [guard] proofs: the same
     * environment/work currentness, without re-authenticating the native journal. */
    private fun interiorGuard() {
        environment.requireCurrent()
        work.requireActive()
    }
    /** Both full proofs of one read authenticated the identical journal state (format,
     * revision, original binding and ceremony permission), compared by canonical bytes. */
    private fun requireSameJournalState(before: SelfOwnedOriginalJournalState, after: SelfOwnedOriginalJournalState) {
        known(before.format == after.format && before.revision == after.revision)
        val expected = before.encode()
        try {
            val actual = after.encode()
            try { known(expected.contentEquals(actual)) } finally { actual.fill(0) }
        } finally { expected.fill(0) }
    }
    private fun guard(): SelfOwnedOriginalJournalState {
        environment.requireCurrent()
        val state = owner.requireDataNativeState()
        work.requireActive()
        return state
    }
    private fun known(value: Boolean) { if (!value) uncertain() }
    private fun uncertain(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
}
