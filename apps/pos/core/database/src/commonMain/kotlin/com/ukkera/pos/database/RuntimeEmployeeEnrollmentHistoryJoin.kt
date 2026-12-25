package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Employee initial-image/event join, separate from the founding employee reducer.
 * The fixed native prepass supplies ACTUAL enrollment images before EVENTS; delegated
 * actors arise only from completed chronological native creation events. Current credentials,
 * firstActor fallbacks and parsed ledger descriptors cannot create either origin.
 * All ordinary exhaustive census/events/lineages/current/relationship passes remain mandatory.
 * No source, count, current row, certificate or callback alone removes a hold or grants custody. */
internal class RuntimeEmployeeEnrollmentHistoryJoin private constructor(
    internal val session: SelfOwnedNativeHistoryReadSession,
    internal val earlierReplayTarget: RuntimeEarlierOrdinaryCommandReplayTarget?,
) {
    constructor(session: SelfOwnedNativeHistoryReadSession) : this(session, null)

    internal val original = session.original
    internal val coordinates = original.record.allocation.coordinates
    internal val scope = coordinates.scope

    /** Hash-only final census targets. Census precedes EVENTS, so a later-created actor
     * must not disappear merely because no native enrollment prepass selected it. The cold
     * workspace already retains its bounded allowance for every protected census row. */
    internal class Current {
        var account: PayloadDigest? = null
        var policy: PayloadDigest? = null
        var configuration: PayloadDigest? = null
        val throttles = linkedMapOf<ThrottleKey, PayloadDigest>()
        fun clear() { account = null; policy = null; configuration = null; throttles.clear() }
    }

    internal class Entry(val source: RuntimeEmployeeHistoryOrigin, val current: Current) {
        var header: RuntimeHistoryEventHeaderV2? = null
        val versions = mutableListOf<RuntimeHistoryRowVersionRowV2>()
        var replay: RuntimeEmployeeAuthenticationReplay? = null
        var activated = false
        var eventJoined = false
        fun clear() {
            versions.forEach { it.key.fill(0) }; versions.clear()
            replay?.clear(); replay = null; header = null
            source.clear()
        }
    }

    internal val currentByActor = linkedMapOf<DomainId, Current>()
    internal val nativeEntries = session.employeeEnrollments.map {
        Entry(RuntimeEmployeeHistoryOrigin.nativeEnrollment(it), currentByActor.getOrPut(it.requested.request.targetId, ::Current))
    }
    internal val entries = nativeEntries.toMutableList()
    internal val bySequence = entries.associateBy { it.source.child.historySequence }.toMutableMap()
    internal val byActor = entries.associateBy { it.source.actorId }.toMutableMap()
    internal val currentAdmissions = linkedMapOf<DomainId, PayloadDigest>()
    // Genuine C1/native original admission origin, NOT a reversal of current revoked rows.
    // Enrollment compares its native historical admission census at its actual event cut;
    // the final full current census is joined only after exact chronological projection.
    internal val chronologicalAdmissions = linkedMapOf(coordinates.deviceId to digest(
        ProtectedLocalSecurityCodec.encodeAdmission(checkNotNull(original.record.definition).definition.masterAdmission)))
    // Exact successfully joined original sources survive later negative admission tips.
    // A retained enrollment list or native selection alone cannot register an origin here.
    internal val joinedAdditionalAdmissions = linkedMapOf<DomainId, NativeDeviceAdmissionHistorySource>()
    internal val activeActors = linkedSetOf(coordinates.firstActorId)
    internal val activeLogins = linkedSetOf(localLoginKey(scope, checkNotNull(original.record.definition).definition.firstAccount.login))
    private var seedAt = 0
    private var seed: RuntimeEmployeeEnrollmentSeedScan? = null
    internal var prepassEnded = !session.hasEmployeeSeedTraversal
    internal var enabled = true
    private var earlierFoundingTargetAuthorized = false

    internal class NativeOriginalPrefixCutoff(
        val header: RuntimeHistoryEventHeaderV2,
        private val eventDigest: PayloadDigest,
        private var evidence: RuntimeNativeOriginalImportEvidenceV1?,
    ) {
        private var lastObservedSequence = 0L
        private var lastObservedCommandSequence = 0L
        private var settled = false

        fun requireSame(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
            evidence: RuntimeNativeOriginalImportEvidenceV1) {
            historyShapeV2(!settled && this.evidence === evidence && this.header == header && this.eventDigest == eventDigest)
        }
        fun requirePrior(value: RuntimeHistoryEventHeaderV2) {
            historyShapeV2(value.purpose == RuntimeWritePurposeV2.COMMAND_APPLY)
            requirePriorCoordinates(value)
        }
        fun requirePriorFoodPaymentRejection(value: RuntimeHistoryEventHeaderV2,
            command: RuntimeCommandAuthorizationEvidenceV1) {
            historyShapeV2(RuntimeHistoricalFoodPaymentRejectionProfile.fromEvidence(command)
                ?.matches(value, command) == true)
            requirePriorCoordinates(value)
        }
        private fun requirePriorCoordinates(value: RuntimeHistoryEventHeaderV2) {
            historyShapeV2(!settled && evidence != null &&
                value.sequence > lastObservedSequence && value.sequence < header.sequence &&
                value.commandSequence > lastObservedCommandSequence && value.commandSequence < header.commandSequence &&
                value.scope == header.scope && value.storageId == header.storageId && value.bindingDigest == header.bindingDigest &&
                value.originalAllocationDigest == header.originalAllocationDigest && value.definitionDigest == header.definitionDigest &&
                value.installationAttemptId == header.installationAttemptId && value.installationAttemptSequence == header.installationAttemptSequence &&
                value.assignmentId == header.assignmentId && value.installationGenesisDigest == header.installationGenesisDigest &&
                value.commandEpoch == header.commandEpoch && value.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag)
            lastObservedSequence = value.sequence
            lastObservedCommandSequence = value.commandSequence
        }
        fun settle() { historyShapeV2(!settled && evidence != null); settled = true }
        fun clear() { evidence = null }
    }

    // Computation-only cutoff identity; never an authorization, source capture or EOF grant.
    // Keep the disposed marker so clear() cannot turn this prefix into a full replay scope.
    private var nativeOriginalPrefixCutoff: NativeOriginalPrefixCutoff? = null

    val sourceCount: Int get() = entries.size
    var eventCount = 0L
        internal set
    var enrollmentMutations = 0L
        internal set
    var creationMutations = 0L
        internal set
    var creationImages = 0L
        internal set
    var throttleMutations = 0L
        internal set
    var authenticationMutations = 0L
        internal set
    var sessionRevocationMutations = 0L
        internal set
    var enrollmentImages = 0L
        internal set
    var administrationCancellationMutations = 0L
        internal set
    var employeeCreationCancellationMutations = 0L
        internal set
    var deviceRevocationMutations = 0L
        internal set
    var policyActivationMutations = 0L
        internal set
    var branchPolicyUpdateMutations = 0L
        internal set
    var serialPublicationRequestMutations = 0L
        internal set
    val mutationCount: Long get() = enrollmentMutations + creationMutations + throttleMutations + authenticationMutations + sessionRevocationMutations +
        administrationCancellationMutations + employeeCreationCancellationMutations + deviceRevocationMutations + policyActivationMutations + branchPolicyUpdateMutations + serialPublicationRequestMutations
    val tipCount: Long get() = entries.sumOf { it.replay?.tipCount ?: 0L }
    val sessionCount: Long get() = entries.sumOf { it.replay?.sessionCount ?: 0L }
    val commandCount: Long get() = entries.sumOf { it.replay?.commandCount ?: 0L }
    val joinedCommandCount: Long get() = entries.sumOf { it.replay?.joinedCommandCount ?: 0L }
    val retainedCommandCount: Int get() = entries.sumOf { it.replay?.retainedCommandCount ?: 0 }
    val commandMutationCount: Long get() = entries.sumOf { it.replay?.commandMutationCount ?: 0L }

    fun rejectionCount(family: RuntimeHistoryRejectionFamily): Long =
        entries.sumOf { it.replay?.rejectionCountFor(family) ?: 0L }

    fun rejectionMutationCount(family: RuntimeHistoryRejectionFamily): Long =
        entries.sumOf { it.replay?.rejectionMutationCountFor(family) ?: 0L }

    fun count(table: RuntimeHistoryTableV2): Long = entries.sumOf { it.replay?.count(table) ?: 0L }

    /** Exact historical employee lifecycle authority join at this event cut. */
    internal fun lifecycle(event: LocalAuthEvent, audit: LocalMasterLifecycleAudit): Boolean {
        val replay = event.operatorId?.let { byActor[it]?.replay } ?: return false
        return replay.lifecycle(event, audit)
    }

    init {
        earlierReplayTarget?.requireSameSession(session)
        historyShapeV2(entries.size <= LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS && bySequence.size == entries.size && byActor.size == entries.size &&
            (session.hasEmployeeSeedTraversal || nativeEntries.isEmpty()))
        for (entry in entries) historyShapeV2(entry.source.scope == scope &&
            entry.source.actorId != coordinates.firstActorId && entry.source.originalCohostDeviceId == coordinates.deviceId)
    }

    /** Hashes of decoded current rows are closure targets ONLY. Credentials/accounts used
     * to seed replay arrive later from the independently selected native initial images. */
    fun census(binding: ProtectedLocalBinding, bytes: ByteArray, value: Any) {
        val commitment = sha256(bytes)
        fun current(actor: DomainId): Current? {
            if (actor == coordinates.firstActorId) return null
            val target = currentByActor.getOrPut(actor, ::Current)
            historyCapacityV2(currentByActor.size <= LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS)
            return target
        }
        when (value) {
            is ProtectedLocalAccount -> current(value.state.actorId)?.let { target ->
                historyShapeV2(target.account == null); target.account = commitment
            }
            is ActivatedLocalPolicy -> current(value.actorId)?.let { target ->
                historyShapeV2(target.policy == null); target.policy = commitment
            }
            is LocalAuthConfiguration -> current(value.actorId)?.let { target ->
                historyShapeV2(target.configuration == null); target.configuration = commitment
            }
            is PersistentThrottleState -> current(value.key.actorId)?.let { target ->
                historyShapeV2(binding.key == ProtectedLocalRecordKey.Throttle(value.key) && target.throttles.put(value.key, commitment) == null)
                historyCapacityV2(target.throttles.size <= 257)
            }
            is LocalDeviceAdmission -> {
                historyShapeV2(currentAdmissions.put(value.deviceId, commitment) == null)
                historyCapacityV2(currentAdmissions.size <= 256)
            }
        }
    }

    fun startSeed(row: RuntimeHistoryEventRowV2, header: RuntimeHistoryEventHeaderV2) {
        try {
            historyShapeV2(session.hasEmployeeSeedTraversal && !prepassEnded && seed == null && seedAt < nativeEntries.size)
            val entry = nativeEntries[seedAt]
            requireEnrollmentHeader(entry.source.companyHeadEnrollment(), row, header)
            seed = RuntimeEmployeeEnrollmentSeedScan(this, entry, row, header)
        } catch (failure: Throwable) { row.header.fill(0); throw failure }
    }
    fun seedMutation(row: RuntimeHistoryRowVersionRowV2) = checkNotNull(seed).mutation(row)
    fun seedImage(row: RuntimeHistoryRowViewV2) = checkNotNull(seed).image(row)
    fun seedPlaintext(binding: ProtectedLocalBinding, bytes: ByteArray, value: Any) = checkNotNull(seed).plaintext(binding, bytes, value)
    fun seedChunk(row: RuntimeHistoryChunkRowV2) = checkNotNull(seed).chunk(row)
    fun endSeedMutations() = checkNotNull(seed).endMutations()
    fun endSeedImage(table: RuntimeHistoryTableV2) = checkNotNull(seed).endImage(table)
    fun endSeedChunks() = checkNotNull(seed).endChunks()
    fun endSeed() {
        val active = checkNotNull(seed)
        try { active.finish(); seedAt++ } finally { active.clear(); seed = null }
    }
    fun endSeedPass() {
        historyShapeV2(session.hasEmployeeSeedTraversal && !prepassEnded && seed == null && seedAt == nativeEntries.size)
        prepassEnded = true
    }

    /** The complete ordinary EVENTS traversal independently re-joins the selected prepass.
     * The absence census is reconstructed in real event order, not from today's accounts. */
    fun enrollment(header: RuntimeHistoryEventHeaderV2, commitment: PayloadDigest, capsule: RuntimeHistoryCapsule,
        intent: NativeHistoryOriginalIntentV2, mutations: List<RuntimeHistoryRowVersionRowV2>,
        previous: RuntimeHistoryEventHeaderV2, previousDigest: PayloadDigest): Boolean {
        if (header.purpose != RuntimeWritePurposeV2.PROVISIONING) return false
        val entry = nativeEntries.singleOrNull { it.source.child.historySequence == header.sequence } ?: return false
        val source = entry.source.companyHeadEnrollment()
        historyShapeV2(prepassEnded && !entry.eventJoined && entry.header == header && commitment == source.child.historyDigest &&
            recordedHead(previous, previousDigest) == source.preparationParent && mutations.size == entry.versions.size)
        mutations.zip(entry.versions).forEach { (actual, retained) -> requireSameVersion(actual, retained) }
        requireEnrollmentCapsule(source, capsule, intent)
        entry.eventJoined = true
        if (!enabled) return false
        historyShapeV2(!entry.activated && entry.replay != null && activeActors.size < 4096 &&
            source.requested.request.targetId !in activeActors)
        requireRetainedAdmissions(source)
        historyShapeV2(chronologicalAdmissions == source.evidence.admissionDigests.toMap())
        val request = source.requested.request
        val login = source.requested.definition.login
        historyShapeV2(localLoginKey(scope, login) !in activeLogins && source.evidence.absenceDependenciesDigest ==
            localEmployeeEnrollmentAbsenceDigestV1(request, login, activeActors, chronologicalAdmissions.keys))
        for (admission in source.requested.admissions) {
            // Withdrawn devices keep their genuine enrollment buckets for closure.
            // An admitted successor needs its exact earlier consumed native origin.
            if (admission.deviceId == coordinates.deviceId || !admission.admitted) continue
            val origin = joinedAdditionalAdmissions[admission.deviceId] ?: runtimeHistoryMalformed()
            checkNotNull(entry.replay).enrollmentDeviceAdmission(session, origin,
                checkNotNull(chronologicalAdmissions[admission.deviceId]))
        }
        activeActors += request.targetId; activeLogins += localLoginKey(scope, login); entry.activated = true
        eventCount = add(eventCount, 1L); enrollmentMutations = add(enrollmentMutations, source.evidence.images.size.toLong())
        return true
    }

    fun throttle(value: RuntimeThrottleEvidenceV1): Boolean {
        val entry = active(value.actorId) ?: return false
        if (!matchesThrottle(value)) return false
        checkNotNull(entry.replay).throttle(value)
        eventCount = add(eventCount, 1L); throttleMutations = add(throttleMutations, value.changed().size.toLong())
        return true
    }

    /** Separate admission-origin lane; ordinary cohost/approval predicates stay unchanged.
     * The native enrollment and admission must BOTH already have reduced here. */
    fun additionalDeviceThrottle(value: RuntimeThrottleEvidenceV1, sequence: Long): Boolean {
        val entry = active(value.actorId) ?: return false
        if (!matchesAdditionalDeviceThrottle(value, sequence)) return false
        historyShapeV2(prepassEnded && entry.eventJoined &&
            chronologicalAdmissions[value.deviceId] == value.dependencies.admission)
        checkNotNull(entry.replay).throttle(value)
        eventCount = add(eventCount, 1L); throttleMutations = add(throttleMutations, value.changed().size.toLong())
        return true
    }

    /** Positive ownership proof only for a fully activated later enrollment's own native
     * bucket. False leaves admission-owned routing unchanged; this never grants permission. */
    fun ownsEnrollmentDeviceThrottle(actorId: DomainId, deviceId: DomainId,
        admissionDigest: PayloadDigest, sequence: Long): Boolean {
        val entry = active(actorId) ?: return false
        val origin = joinedAdditionalAdmissions[deviceId] ?: return false
        if (!prepassEnded || !entry.eventJoined || entry.header == null ||
            chronologicalAdmissions[deviceId] != admissionDigest ||
            entry.source.child.historySequence >= sequence || origin.child.historySequence >= sequence) return false
        return checkNotNull(entry.replay).ownsEnrollmentDeviceThrottle(session, origin, admissionDigest, sequence)
    }

    /** The enclosing issuance owns the history event. Its actual MATCH completion advances
     * these same paired buckets and mutation accounting WITHOUT a second employee event. */
    internal fun approvalThrottle(value: RuntimeThrottleEvidenceV1, header: RuntimeHistoryEventHeaderV2): Boolean {
        val entry = active(value.actorId) ?: return false
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence &&
            header.purpose == RuntimeWritePurposeV2.APPROVAL_ISSUE && value.outcome == CredentialAttemptOutcome.MATCH && value.denial == null)
        if (!matchesThrottle(value)) return false
        checkNotNull(entry.replay).throttle(value)
        throttleMutations = add(throttleMutations, value.changed().size.toLong())
        return true
    }

    internal fun approvalActor(actor: DomainId, header: RuntimeHistoryEventHeaderV2): RuntimeActionApprovalHistoryActorFacts? {
        val entry = active(actor) ?: return null
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence)
        return checkNotNull(entry.replay).approvalActor(session, header)
    }

    internal fun serialPublicationRequest(proof: RuntimeSerialPublicationHistoryRequest): Boolean {
        val entry = active(proof.actorId) ?: return false
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < proof.header.sequence &&
            proof.header.purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && proof.evidence.authorization.scope == scope)
        checkNotNull(entry.replay).serialPublicationRequest(proof)
        eventCount = add(eventCount, 1L); serialPublicationRequestMutations = add(serialPublicationRequestMutations, 1L)
        return true
    }

    fun authentication(value: RuntimeAuthenticationEvidenceV1): Boolean {
        val entry = active(value.actorId) ?: return false
        if (!matchesAuthentication(value)) return false
        checkNotNull(entry.replay).authentication(value)
        eventCount = add(eventCount, 1L); authenticationMutations = add(authenticationMutations, value.images.size.toLong())
        return true
    }

    fun additionalDeviceAuthentication(value: RuntimeAuthenticationEvidenceV1, sequence: Long): Boolean {
        val entry = active(value.actorId) ?: return false
        if (!matchesAdditionalDeviceAuthentication(value, sequence)) return false
        historyShapeV2(prepassEnded && entry.eventJoined &&
            chronologicalAdmissions[value.deviceId] == value.dependencies.admission)
        checkNotNull(entry.replay).authentication(value)
        eventCount = add(eventCount, 1L); authenticationMutations = add(authenticationMutations, value.images.size.toLong())
        return true
    }

    /** Native selection is inert until the scanner has bound the complete actual policy
     * event/capsule/mutation cut. Only an already-activated target's own reducer may advance. */
    fun policyActivation(source: NativeEmployeePolicyActivationHistorySource,
        founding: RuntimeOriginalAuthenticationReplay?): RuntimeEmployeePolicyActivationTargetOwner? {
        if (!enabled || !session.hasChronologicalAccountImageTraversal || !session.hasEmployeePolicyHistoryTraversal) return null
        historyShapeV2(prepassEnded && session.employeePolicyActivations.any { it === source } &&
            source.requested.request.scope == scope)
        if (source.requested.request.targetId == coordinates.firstActorId) {
            if (founding?.policyActivation(source) != true) return null
            return RuntimeEmployeePolicyActivationTargetOwner.ORIGINAL
        }
        val entry = active(source.requested.request.targetId) ?: return null
        historyShapeV2(entry.eventJoined && entry.source.child.historySequence < source.child.historySequence)
        checkNotNull(entry.replay).policyActivation(source)
        eventCount = add(eventCount, 1L)
        policyActivationMutations = add(policyActivationMutations, source.evidence.images.size.toLong())
        return RuntimeEmployeePolicyActivationTargetOwner.ENROLLED_EMPLOYEE
    }

    /** Select only an employee whose actual native enrollment has already been joined in
     * ordinary EVENTS. The source prepass alone cannot authorize an earlier command. */
    fun command(value: RuntimeCommandAuthorizationEvidenceV1, header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest): RuntimeEmployeeCommandHistoryAuthorization? {
        historyShapeV2(nativeOriginalPrefixCutoff == null)
        val entry = active(value.authorization.actorId) ?: return null
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence)
        return checkNotNull(entry.replay).command(value, header, eventDigest)
    }

    /** Authenticate a strictly prior ordinary command in this separate replay scope.
     * The target and all state-changing or nonordinary events use their own actual paths. */
    fun observeEarlierOrdinaryCommand(value: RuntimeCommandAuthorizationEvidenceV1,
        header: RuntimeHistoryEventHeaderV2): Boolean {
        val target = earlierReplayTarget ?: runtimeHistoryMalformed()
        target.requireSameSession(session)
        val entry = active(value.authorization.actorId) ?: return false
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence)
        return checkNotNull(entry.replay).observeEarlierOrdinaryCommand(value, header)
    }

    /** Authenticate only a strictly earlier direct ordinary command for one exact native
     * target cut. */
    fun observeEarlierNativeOriginalPrefixCommand(value: RuntimeCommandAuthorizationEvidenceV1,
        header: RuntimeHistoryEventHeaderV2, cutoffHeader: RuntimeHistoryEventHeaderV2,
        cutoffDigest: PayloadDigest, cutoffEvidence: RuntimeNativeOriginalImportEvidenceV1): Boolean {
        val cutoff = requireNativeOriginalPrefixCutoff(cutoffHeader, cutoffDigest, cutoffEvidence)
        cutoff.requirePrior(header)
        val entry = active(value.authorization.actorId) ?: return false
        historyShapeV2(entry.eventJoined && entry.source.child.historySequence < header.sequence &&
            entry.source.child.commandSequence < header.commandSequence && entry.source.child.commandEpoch == header.commandEpoch &&
            entry.source.child.installationGenesisDigest == header.installationGenesisDigest)
        return checkNotNull(entry.replay).observeEarlierNativeOriginalPrefixCommand(value, header, session, cutoff.header)
    }

    /** The exact founding target uses the genuine C1-seeded original reducer, never an
     * employee proof. Its one attempt is consumed even when original authority fails. */
    fun commandEarlierOrdinaryFoundingTarget(founding: RuntimeOriginalAuthenticationReplay,
        header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val target = earlierReplayTarget ?: runtimeHistoryMalformed()
        historyShapeV2(enabled && prepassEnded && seed == null)
        target.requireSameSession(session)
        target.requireFoundingTarget(header, eventDigest, evidence)
        if (founding.deviceAdmissionAccountDigest(session) == null || !founding.command(evidence)) return false
        earlierFoundingTargetAuthorized = true
        return true
    }

    /** Ordinary retirement belongs to the actor's same native-seeded owner and actual
     * read session. Capture alone is insufficient; every proof consumer must have joined. */
    fun retireJoinedCommand(proof: RuntimeEmployeeCommandHistoryAuthorization,
        header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        evidence: RuntimeCommandAuthorizationEvidenceV1) {
        val entry = active(evidence.authorization.actorId) ?: runtimeHistoryMalformed()
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence)
        checkNotNull(entry.replay).retireJoinedCommand(proof, session, header, eventDigest, evidence)
    }

    /** Same-read retirement for the separately registered no-effect payment refusal. */
    fun retireJoinedFoodPaymentRejection(proof: RuntimeEmployeeFoodPaymentRejectionHistoryAuthorization,
        header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        evidence: RuntimeCommandAuthorizationEvidenceV1) {
        val entry = active(evidence.authorization.actorId) ?: runtimeHistoryMalformed()
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence)
        checkNotNull(entry.replay).retireJoinedFoodPaymentRejection(proof, session, header, eventDigest, evidence)
    }

    /** The enrolled target has genuinely joined and retired, or the founding target has
     * actual original authority without any employee proof. This supplies no EOF/admission. */
    fun requireEarlierOrdinaryCommandSettled() {
        val target = earlierReplayTarget ?: runtimeHistoryMalformed()
        target.requireSameSession(session)
        historyShapeV2(enabled && prepassEnded && seed == null)
        if (target.isFoundingTarget) {
            historyShapeV2(earlierFoundingTargetAuthorized && commandCount == 0L && joinedCommandCount == 0L && retainedCommandCount == 0)
        } else {
            val entry = active(target.actorId) ?: runtimeHistoryMalformed()
            historyShapeV2(entry.eventJoined && target.owns(entry.source) &&
                commandCount == 1L && joinedCommandCount == 1L && retainedCommandCount == 0)
        }
        for (retained in entries) {
            if (retained.source.child.historySequence < target.historySequence) historyShapeV2(retained.activated && retained.eventJoined)
            else historyShapeV2(!retained.activated && !retained.eventJoined)
            checkNotNull(retained.replay).requireEarlierOrdinaryCommandSettled()
        }
    }

    /** Cutoff-only settlement after the native target and every genuine earlier Start loan
     * have closed. */
    fun requireEarlierNativeOriginalPrefixSettled(header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest, evidence: RuntimeNativeOriginalImportEvidenceV1) {
        val cutoff = requireNativeOriginalPrefixCutoff(header, eventDigest, evidence)
        for (retained in entries) {
            val source = retained.source
            if (source.child.historySequence < header.sequence) historyShapeV2(retained.activated && retained.eventJoined &&
                source.child.commandSequence < header.commandSequence && source.child.commandEpoch == header.commandEpoch &&
                source.child.installationGenesisDigest == header.installationGenesisDigest)
            else historyShapeV2(!retained.activated && !retained.eventJoined)
            checkNotNull(retained.replay).requireEarlierNativeOriginalPrefixSettled(session, header.sequence)
        }
        cutoff.settle()
    }

    /** Bind only the actual original native coordinates and one exact inert cutoff tuple
     * from the closed supported retail/supplier-cash ORIGINAL families. */
    private fun requireNativeOriginalPrefixCutoff(header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest, evidence: RuntimeNativeOriginalImportEvidenceV1): NativeOriginalPrefixCutoff {
        historyShapeV2(enabled && earlierReplayTarget == null && !earlierFoundingTargetAuthorized &&
            prepassEnded && seed == null && original === session.original &&
            (session.hasEmployeeSeedTraversal || nativeEntries.isEmpty()) && session.hasChronologicalAccountImageTraversal)
        evidence.validate()
        val native = original.record
        val definition = checkNotNull(native.definition); val attempt = checkNotNull(native.attempt)
        val firstChild = checkNotNull(native.firstChild); val receipt = checkNotNull(native.receipt)
        val cut = checkNotNull(native.parent); val writer = evidence.provenance.currentWriter
        val domain = RuntimeBusinessHistoryJoin.supportedColdNativeOriginalDomain(evidence) ?: runtimeHistoryMalformed()
        val binding = original.nativeOriginalBinding.copyWireBytes()
        try {
            historyShapeV2(evidence.scope == scope && evidence.provenance.scope == scope &&
                evidence.producer.command == domain.command && evidence.provenance.nativeOriginal.domainProfile == domain.domainProfile &&
                header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && header.changeCount == evidence.capturedChanges &&
                header.scope == scope.storageKey() && header.storageId == coordinates.storageInstanceId &&
                header.bindingDigest == native.allocation.originalNativeBindingDigest && header.originalAllocationDigest == native.allocation.digest &&
                header.definitionDigest == definition.definitionDigest && header.installationAttemptId == attempt.facts.issuedAttemptId &&
                header.installationAttemptSequence == attempt.facts.attemptSequence && header.assignmentId == coordinates.assignmentId &&
                header.installationGenesisDigest == receipt.genesis && header.installationGenesisDigest == firstChild.installationGenesisDigest &&
                header.commandEpoch == definition.definition.authorityEpoch.value && header.commandEpoch == firstChild.commandEpoch.value &&
                writer.installationId == coordinates.installationId && writer.masterDeviceId == coordinates.deviceId &&
                writer.assignmentId == coordinates.assignmentId && writer.epoch.value == header.commandEpoch &&
                writer.runtimeProfile == SelfOwnedNativeHistoryWireV2.PROFILE && writer.runtimeBindingCommitment == sha256(binding) &&
                header.sequence > 1L && header.sequence <= cut.historySequence &&
                header.commandSequence > 0L && header.commandSequence <= cut.commandSequence &&
                cut.commandEpoch == header.commandEpoch && cut.installationGenesisDigest == header.installationGenesisDigest &&
                header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag &&
                evidence.provenance.runtimeParent.sequence.value == header.parentSequence &&
                evidence.provenance.runtimeParent.frameHash == header.parentDigest)
        } finally { binding.fill(0) }
        if (header.sequence == cut.historySequence) historyShapeV2(recordedHead(header, eventDigest) == cut)
        nativeOriginalPrefixCutoff?.let { retained ->
            retained.requireSame(header, eventDigest, evidence)
            return retained
        }
        return NativeOriginalPrefixCutoff(header, eventDigest, evidence).also { nativeOriginalPrefixCutoff = it }
    }

    /** Unified enrolled-employee rejection authorization across all 16 closed families. */
    fun rejectionAuthorization(
        family: RuntimeHistoryRejectionFamily,
        value: RuntimeCommandAuthorizationEvidenceV1,
        header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest,
    ): RuntimeCapturedRejection? {
        if (family == RuntimeHistoryRejectionFamily.FOOD_PAYMENT) historyShapeV2(nativeOriginalPrefixCutoff == null)
        val entry = active(value.authorization.actorId) ?: return null
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence)
        val replay = checkNotNull(entry.replay)
        return when (family) {
            RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW ->
                replay.supervisorReview(value, header, eventDigest)?.let { RuntimeCapturedRejection.SupervisorReview(it.profile, employeeProof = it) }
            RuntimeHistoryRejectionFamily.PURCHASING_POLICY ->
                replay.purchasingPolicyRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.PurchasingPolicy(it.profile, it) }
            RuntimeHistoryRejectionFamily.ORDER_REASSIGNMENT ->
                replay.orderReassignmentRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.OrderReassignment(it.profile, it) }
            RuntimeHistoryRejectionFamily.NORMALIZED_STOCK ->
                replay.normalizedStockRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.NormalizedStock(it.profile, it) }
            RuntimeHistoryRejectionFamily.OPENING_SUPPLIER_OBLIGATION ->
                replay.openingSupplierObligationRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.OpeningSupplierObligation(it.profile, it) }
            RuntimeHistoryRejectionFamily.INVOICE_CAPTURE ->
                replay.invoiceCaptureRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.InvoiceCapture(it.profile, it) }
            RuntimeHistoryRejectionFamily.CAPTURED_INVOICE_MATCH ->
                replay.capturedInvoiceMatchRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.CapturedInvoiceMatch(it.profile, it) }
            RuntimeHistoryRejectionFamily.BRANCH_ACTIVITY_ACTIVATION ->
                replay.branchActivityActivationRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.BranchActivityActivation(it.profile, it) }
            RuntimeHistoryRejectionFamily.FLOOR_CONFIGURATION ->
                replay.floorConfigurationRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.FloorConfiguration(it.profile, it) }
            RuntimeHistoryRejectionFamily.CONFIGURATION ->
                replay.configurationRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.Configuration(it.profile, it) }
            RuntimeHistoryRejectionFamily.RETURN_RIGHTS_ACTIVATION ->
                replay.returnRightsActivationRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.ReturnRightsActivation(it.profile, it) }
            RuntimeHistoryRejectionFamily.RETAIL_CUSTOMER_RECEIPT ->
                replay.retailCustomerReceiptRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.RetailCustomerReceipt(it.profile, it) }
            RuntimeHistoryRejectionFamily.FOOD_CHECK ->
                replay.foodCheckRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.FoodCheck(it.profile, it) }
            RuntimeHistoryRejectionFamily.FOOD_PAYMENT ->
                replay.foodPaymentRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.FoodPayment(it.profile, it) }
            RuntimeHistoryRejectionFamily.RETURN_CASE_QUALIFICATION ->
                replay.returnCaseQualificationRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.ReturnCaseQualification(it.profile, it) }
            RuntimeHistoryRejectionFamily.RETURN_STOCK_DISPOSITION ->
                replay.returnStockDispositionRejection(value, header, eventDigest)?.let { RuntimeCapturedRejection.ReturnStockDisposition(it.profile, it) }
        }
    }

    /** A strictly earlier founding refusal uses only its genuine C1-seeded event-cut
     * authority. It remains pending the complete native/source/typed refusal join. */
    fun foodPaymentRejectionEarlierOrdinaryFoundingPrefix(founding: RuntimeOriginalAuthenticationReplay,
        value: RuntimeCommandAuthorizationEvidenceV1, header: RuntimeHistoryEventHeaderV2): Boolean {
        val target = earlierReplayTarget ?: runtimeHistoryMalformed()
        historyShapeV2(enabled && prepassEnded && seed == null && nativeOriginalPrefixCutoff == null)
        target.requireSameSession(session)
        value.validate()
        target.requirePriorFoodPaymentRejection(null, header, value)
        return founding.deviceAdmissionAccountDigest(session) != null && founding.command(value)
    }

    /** Native-target prefix qualification is distinct from authentication-only ordinary
     * observations. The exact cutoff and joined enrollment precede this proof's issuance. */
    fun foodPaymentRejectionEarlierNativeOriginalPrefix(value: RuntimeCommandAuthorizationEvidenceV1,
        header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        cutoffHeader: RuntimeHistoryEventHeaderV2, cutoffDigest: PayloadDigest,
        cutoffEvidence: RuntimeNativeOriginalImportEvidenceV1): RuntimeEmployeeFoodPaymentRejectionHistoryAuthorization? {
        val cutoff = requireNativeOriginalPrefixCutoff(cutoffHeader, cutoffDigest, cutoffEvidence)
        cutoff.requirePriorFoodPaymentRejection(header, value)
        val entry = active(value.authorization.actorId) ?: return null
        historyShapeV2(entry.eventJoined && entry.source.child.historySequence < header.sequence &&
            entry.source.child.commandSequence < header.commandSequence && entry.source.child.commandEpoch == header.commandEpoch &&
            entry.source.child.installationGenesisDigest == header.installationGenesisDigest)
        return checkNotNull(entry.replay).foodPaymentRejectionEarlierNativeOriginalPrefix(value, header, eventDigest, session, cutoff.header)
    }

    /** The native cutoff lends no founding authority. Require the actual C1 source and
     * historical interactive reducer before capturing this closed prior refusal. */
    fun foodPaymentRejectionEarlierNativeOriginalFoundingPrefix(founding: RuntimeOriginalAuthenticationReplay,
        value: RuntimeCommandAuthorizationEvidenceV1, header: RuntimeHistoryEventHeaderV2,
        cutoffHeader: RuntimeHistoryEventHeaderV2, cutoffDigest: PayloadDigest,
        cutoffEvidence: RuntimeNativeOriginalImportEvidenceV1): Boolean {
        val cutoff = requireNativeOriginalPrefixCutoff(cutoffHeader, cutoffDigest, cutoffEvidence)
        value.validate()
        historyShapeV2(value.authorization.actorId == coordinates.firstActorId)
        cutoff.requirePriorFoodPaymentRejection(header, value)
        return founding.deviceAdmissionAccountDigest(session) != null && founding.command(value)
    }

    internal fun active(actor: DomainId): Entry? = if (!enabled) null else byActor[actor]?.takeIf { it.activated && it.replay != null }

    /** Publish only an enrollment independently re-joined and activated by ordinary EVENTS.
     * The native source prepass cannot make the recipient exist before this actual cut. */
    fun captureRecipientEnrollment(join: RuntimeBusinessHistoryJoin, header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest) {
        if (!enabled || !join.enabled) return
        val entry = bySequence[header.sequence] ?: runtimeHistoryMalformed()
        historyShapeV2(prepassEnded && entry.eventJoined && entry.activated && entry.header == header &&
            entry.source.child.historyDigest == eventDigest)
        join.captureEmployeeRecipientOrigin(header, eventDigest, checkNotNull(entry.replay))
    }

    /** Only the changed actor's own already-active native reducer is projected. */
    fun captureRecipientAccountAfter(join: RuntimeBusinessHistoryJoin, header: RuntimeHistoryEventHeaderV2,
        actorId: DomainId) {
        if (!enabled || !join.enabled) return
        val entry = active(actorId) ?: runtimeHistoryMalformed()
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence)
        join.captureRecipientAccountAfter(header, checkNotNull(entry.replay))
    }

    fun captureRecipientPolicyAfter(join: RuntimeBusinessHistoryJoin, header: RuntimeHistoryEventHeaderV2, actorId: DomainId) {
        if (!enabled || !join.enabled) return
        val entry = active(actorId) ?: runtimeHistoryMalformed()
        historyShapeV2(prepassEnded && entry.eventJoined && entry.source.child.historySequence < header.sequence &&
            (header.purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION ||
                session.employeePolicyActivations.any { it.child.historySequence == header.sequence && it.requested.request.targetId == actorId }))
        join.captureRecipientPolicyAfter(header, checkNotNull(entry.replay))
    }

    fun finish() {
        historyShapeV2(enabled && earlierReplayTarget == null && nativeOriginalPrefixCutoff == null &&
            prepassEnded && seed == null && entries.all { it.activated && it.eventJoined && it.replay != null } &&
            enrollmentImages == enrollmentMutations && creationImages == creationMutations &&
            currentByActor.keys == byActor.keys && mutationCount == entries.sumOf { checkNotNull(it.replay).mutationCount } &&
            currentAdmissions == chronologicalAdmissions)
        for (entry in entries) {
            checkNotNull(entry.replay).finish(entry.current.account, entry.current.policy, entry.current.configuration, entry.current.throttles)
        }
    }

    /** Verify every non-target employee entry is already settled and drop prefix-only
     * caches before joining an earlier enrolled-employee command. */
    fun releaseEarlierPrefixStateBeforeJoin(): Int {
        val target = earlierReplayTarget ?: runtimeHistoryMalformed()
        target.requireSameSession(session)
        historyShapeV2(enabled && prepassEnded && seed == null && !target.isFoundingTarget)
        val targetEntry = active(target.actorId) ?: runtimeHistoryMalformed()
        historyShapeV2(targetEntry.eventJoined && target.owns(targetEntry.source) &&
            commandCount == 1L && joinedCommandCount == 0L && retainedCommandCount == 1)
        for (retained in entries) {
            if (retained.source.child.historySequence < target.historySequence) historyShapeV2(retained.activated && retained.eventJoined)
            else historyShapeV2(!retained.activated && !retained.eventJoined)
            val replay = checkNotNull(retained.replay)
            if (retained !== targetEntry) replay.requireEarlierOrdinaryCommandSettled()
            replay.clearEarlierPrefixCaches()
        }
        currentByActor.values.forEach { it.clear() }; currentByActor.clear()
        currentAdmissions.clear(); chronologicalAdmissions.clear(); joinedAdditionalAdmissions.clear()
        activeLogins.clear()
        return entries.size
    }

    /** Release prefix-only session/throttle/admission caches once a chronological
     * warmup sweep has reached its target cut. */
    fun releaseChronologicalWarmupPrefixBeforeJoin(target: RuntimeHistoryColdReplayTarget): Pair<Int, Int> {
        historyShapeV2(enabled && earlierReplayTarget == null && nativeOriginalPrefixCutoff == null &&
            prepassEnded && seed == null)
        for (retained in entries) {
            if (retained.source.child.historySequence < target.header.sequence) {
                historyShapeV2(retained.activated && retained.eventJoined)
            } else {
                historyShapeV2(!retained.activated && !retained.eventJoined)
            }
            checkNotNull(retained.replay).clearEarlierPrefixCaches(allowChronologicalWarmup = true)
        }
        currentByActor.values.forEach { it.clear() }; currentByActor.clear()
        currentAdmissions.clear(); chronologicalAdmissions.clear(); joinedAdditionalAdmissions.clear()
        activeLogins.clear()
        return entries.size to retainedCommandCount
    }

    /** Verify every entry up to an earlier chronological warmup cutoff is settled. */
    fun requireChronologicalWarmupSettled(target: RuntimeHistoryColdReplayTarget,
        expectRetainedTargetProof: Boolean, clearPrefixCaches: Boolean = false): Int {
        historyShapeV2(enabled && earlierReplayTarget == null && nativeOriginalPrefixCutoff == null &&
            prepassEnded && seed == null)
        val targetActor = if (expectRetainedTargetProof) checkNotNull(target.evidence).authorization.actorId else null
        val targetEntry = targetActor?.let { active(it) ?: runtimeHistoryMalformed() }
        if (targetEntry != null) {
            historyShapeV2(targetEntry.eventJoined &&
                targetEntry.source.child.historySequence < target.header.sequence &&
                retainedCommandCount == 1)
        } else {
            historyShapeV2(retainedCommandCount == 0)
        }
        for (retained in entries) {
            if (retained.source.child.historySequence < target.header.sequence) {
                historyShapeV2(retained.activated && retained.eventJoined)
            } else {
                historyShapeV2(!retained.activated && !retained.eventJoined)
            }
            val replay = checkNotNull(retained.replay)
            replay.requireChronologicalWarmupSettled(
                if (retained === targetEntry) target.header.sequence else null)
            if (clearPrefixCaches) replay.clearEarlierPrefixCaches(allowChronologicalWarmup = true)
        }
        if (clearPrefixCaches) {
            currentByActor.values.forEach { it.clear() }; currentByActor.clear()
            currentAdmissions.clear(); chronologicalAdmissions.clear(); joinedAdditionalAdmissions.clear()
            activeLogins.clear()
        }
        return entries.size
    }

    fun abandon() {
        enabled = false; entries.forEach { it.replay?.clear(); it.replay = null }; joinedAdditionalAdmissions.clear()
        nativeOriginalPrefixCutoff?.clear()
    }

    fun clear() {
        seed?.clear(); seed = null; entries.forEach { it.clear() }
        currentByActor.values.forEach { it.clear() }; currentByActor.clear()
        currentAdmissions.clear(); chronologicalAdmissions.clear(); joinedAdditionalAdmissions.clear(); activeActors.clear(); activeLogins.clear()
        earlierFoundingTargetAuthorized = false
        nativeOriginalPrefixCutoff?.clear()
        earlierReplayTarget?.clear()
    }

    internal fun add(left: Long, right: Long): Long = historyAddV2(left, right, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    internal fun digest(bytes: ByteArray): PayloadDigest = try { sha256(bytes) } finally { bytes.fill(0) }

    companion object {
        /** Fresh computation scope on the actual original session/source objects. */
        fun forEarlierOrdinaryReplay(session: SelfOwnedNativeHistoryReadSession,
            targetHeader: RuntimeHistoryEventHeaderV2, targetDigest: PayloadDigest,
            targetEvidence: RuntimeCommandAuthorizationEvidenceV1): RuntimeEmployeeEnrollmentHistoryJoin =
            RuntimeEmployeeEnrollmentHistoryJoin(session,
                RuntimeEarlierOrdinaryCommandReplayTarget.create(session, targetHeader, targetDigest, targetEvidence))
    }
}

private fun RuntimeEmployeeAuthenticationReplay.rejectionCountFor(family: RuntimeHistoryRejectionFamily): Long = when (family) {
    RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW -> supervisorReviewCount
    RuntimeHistoryRejectionFamily.PURCHASING_POLICY -> purchasingPolicyRejectionCount
    RuntimeHistoryRejectionFamily.ORDER_REASSIGNMENT -> orderReassignmentRejectionCount
    RuntimeHistoryRejectionFamily.NORMALIZED_STOCK -> normalizedStockRejectionCount
    RuntimeHistoryRejectionFamily.OPENING_SUPPLIER_OBLIGATION -> openingSupplierObligationRejectionCount
    RuntimeHistoryRejectionFamily.INVOICE_CAPTURE -> invoiceCaptureRejectionCount
    RuntimeHistoryRejectionFamily.CAPTURED_INVOICE_MATCH -> capturedInvoiceMatchRejectionCount
    RuntimeHistoryRejectionFamily.BRANCH_ACTIVITY_ACTIVATION -> branchActivityActivationRejectionCount
    RuntimeHistoryRejectionFamily.FLOOR_CONFIGURATION -> floorConfigurationRejectionCount
    RuntimeHistoryRejectionFamily.CONFIGURATION -> configurationRejectionCount
    RuntimeHistoryRejectionFamily.RETURN_RIGHTS_ACTIVATION -> returnRightsActivationRejectionCount
    RuntimeHistoryRejectionFamily.RETAIL_CUSTOMER_RECEIPT -> retailCustomerReceiptRejectionCount
    RuntimeHistoryRejectionFamily.FOOD_CHECK -> foodCheckRejectionCount
    RuntimeHistoryRejectionFamily.FOOD_PAYMENT -> foodPaymentRejectionCount
    RuntimeHistoryRejectionFamily.RETURN_CASE_QUALIFICATION -> returnCaseQualificationRejectionCount
    RuntimeHistoryRejectionFamily.RETURN_STOCK_DISPOSITION -> returnStockDispositionRejectionCount
}

private fun RuntimeEmployeeAuthenticationReplay.rejectionMutationCountFor(family: RuntimeHistoryRejectionFamily): Long = when (family) {
    RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW -> supervisorReviewMutationCount
    RuntimeHistoryRejectionFamily.PURCHASING_POLICY -> purchasingPolicyRejectionMutationCount
    RuntimeHistoryRejectionFamily.ORDER_REASSIGNMENT -> orderReassignmentRejectionMutationCount
    RuntimeHistoryRejectionFamily.NORMALIZED_STOCK -> normalizedStockRejectionMutationCount
    RuntimeHistoryRejectionFamily.OPENING_SUPPLIER_OBLIGATION -> openingSupplierObligationRejectionMutationCount
    RuntimeHistoryRejectionFamily.INVOICE_CAPTURE -> invoiceCaptureRejectionMutationCount
    RuntimeHistoryRejectionFamily.CAPTURED_INVOICE_MATCH -> capturedInvoiceMatchRejectionMutationCount
    RuntimeHistoryRejectionFamily.BRANCH_ACTIVITY_ACTIVATION -> branchActivityActivationRejectionMutationCount
    RuntimeHistoryRejectionFamily.FLOOR_CONFIGURATION -> floorConfigurationRejectionMutationCount
    RuntimeHistoryRejectionFamily.CONFIGURATION -> configurationRejectionMutationCount
    RuntimeHistoryRejectionFamily.RETURN_RIGHTS_ACTIVATION -> returnRightsActivationRejectionMutationCount
    RuntimeHistoryRejectionFamily.RETAIL_CUSTOMER_RECEIPT -> retailCustomerReceiptRejectionMutationCount
    RuntimeHistoryRejectionFamily.FOOD_CHECK -> foodCheckRejectionMutationCount
    RuntimeHistoryRejectionFamily.FOOD_PAYMENT -> foodPaymentRejectionMutationCount
    RuntimeHistoryRejectionFamily.RETURN_CASE_QUALIFICATION -> returnCaseQualificationRejectionMutationCount
    RuntimeHistoryRejectionFamily.RETURN_STOCK_DISPOSITION -> returnStockDispositionRejectionMutationCount
}
