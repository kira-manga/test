package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Bounded ordinary original history, wholly selected by the active native read session.
 * These copies are a verification workspace, not a database/cache/current view. Overflow
 * fails closed, never truncates. Unknown events abandon this proof and retain scanner holds.
 * Every accepted descriptor is compared byte-for-byte with its independent native lineage;
 * all before-cuts use COMPLETE lineages and every original is read to its genuine EOF.
 * Native-enrolled employees use a separate registered historical access proof, not a
 * relaxation of the founding actor path. Native originals remain rooted in their genuine
 * earlier authorized Start and whole original certificate/source/writer authority. */
internal class RuntimeBusinessHistoryJoin(
    internal val session: SelfOwnedNativeHistoryReadSession,
    internal val producer: RuntimeHistoryBusinessProducer,
    codec: StockCanonicalProjectionV2,
    internal val coldStore: RuntimeHistoryColdBusinessStore? = null,
    internal val coldOriginalRejoin: RuntimeHistoryColdOriginalRejoin? = null,
    internal val receiptMembershipBuilder: RuntimeRetailCustomerReceiptMembershipBuilder? = null,
    internal val guardedMemory: RuntimeHistoryColdMemory? = null,
    internal val receiptCheckpointCrosswalk: RuntimeRetailCustomerReceiptCheckpointCrosswalk? = null,
    sharedContext: SharedContext? = null,
) : RetainedStreamedCommandReader {
    internal class SharedContext(
        val supportedCommands: Set<CommandKey>,
        val attributionSupport: Map<CommandKey, ActionApprovalBusinessAttributionSupport>,
        val projection: StockRelationalProjection,
        val businessPublicationSources: Map<Long, NativeCompanyBusinessPublicationHistorySource>,
    )
    internal val coordinates = session.original.record.allocation.coordinates
    internal val scope = coordinates.scope
    internal val epoch = checkNotNull(session.original.record.definition).definition.authorityEpoch
    internal val contextData = sharedContext ?: run {
        val commands = producer.commands.toSet().also { historyCapacityV2(it.size <= 128) }
        val attribution = commands.associateWith(producer::actionApprovalBusinessAttribution)
        val publications = session.businessPublicationObservations.let { selected ->
            selected.associateBy { it.child.historySequence }.also { historyShapeV2(it.size == selected.size) }
        }
        SharedContext(commands, attribution, StockRelationalProjection(codec), publications)
    }
    internal val supportedCommands = contextData.supportedCommands
    internal val attributionSupport = contextData.attributionSupport
    internal val projection = contextData.projection
    internal val captures = linkedMapOf<Long, CommandCapture>()
    internal val byOperation = linkedMapOf<OperationId, CommandCapture>()
    internal val histories = linkedMapOf<String, MutableList<Mutation>>()
    internal val originals = linkedMapOf<OperationId, RetainedOriginalV2>()
    internal val coldOriginalLoans = linkedMapOf<OperationId, RuntimeHistoryColdOriginalLoan>()
    internal val coldOwnedAggregates = mutableListOf<StoredAggregate>()
    internal var coldOwnedAggregateBytes = 0L
    internal val businessPublicationSources = contextData.businessPublicationSources
    internal var seedBranch: ByteArray? = null
    internal var retainedBytes = 0L
    internal var coldRecipientBytes = 0L
    // Shared capacity belongs to this owner's capture, never its borrowed aliases.
    internal var coldOwnedCommandVersions: Int? = null
    private val recipients = RuntimeHistoricalLocalHandoffRecipientTimeline(session, ::chargeRecipient)
    internal var versionCount = 0
    internal var lineageClosed = false
    internal var active: RuntimeHistoricalCommand? = null
    internal var heldColdOriginal: RuntimeHistoricalCommand? = null
    internal var currentFood: RuntimeHistoricalFoodCurrentState? = null
    internal var coldCurrentFoodScope: Any? = null
    internal var coldCurrentFoodCopies = 0
    internal var historyComplete = false
    internal var context: CoroutineContext? = null
    internal var coldCommandEvents = 0L
    internal var coldCommandMutations = 0L
    internal var coldEmployeeCommandEvents = 0L
    internal var coldEmployeeCommandMutations = 0L
    internal var coldEmployeeNativeOriginalEvents = 0L
    internal var coldEmployeeNativeOriginalMutations = 0L
    internal var coldFoodPaymentRejectionEvents = 0L
    internal var coldFoodPaymentRejectionMutations = 0L
    internal var coldEmployeeFoodPaymentRejectionEvents = 0L
    internal var coldEmployeeFoodPaymentRejectionMutations = 0L
    internal var coldLastCaptureSequence = 0L
    internal var coldLastRetiredSequence = 0L
    internal var coldJoinedBusinessPublicationSources = 0L
    internal var coldObservationTarget: RuntimeHistoryColdReplayTarget? = null
    internal var coldLastObservedNativeSequence = 0L
    internal var coldLastObservedNativeCommandSequence = 0L

    init {
        historyShapeV2(coldStore == null && coldOriginalRejoin == null ||
            coldStore?.session === session && coldOriginalRejoin != null)
        historyShapeV2(coldStore == null || guardedMemory == null)
        historyShapeV2(receiptMembershipBuilder == null || coldStore != null || guardedMemory != null)
    }

    var enabled: Boolean = true
        internal set
    var joinedCommands: Long = 0L
        internal set
    var unqualifiedFiniteApprovalCommands: Long = 0L
        internal set
    internal val hasUnqualifiedFiniteApprovalAbsent: Boolean get() = unqualifiedFiniteApprovalCommands > 0L
    internal fun operationIds(): Set<OperationId> = if (coldStore == null) byOperation.keys.toSet() else emptySet()
    internal fun CommandCapture.integrityVerified(): Boolean =
        joined || (hasUnqualifiedFiniteApprovalAbsent && unqualifiedFiniteApprovalAbsent)
    val commandEvents: Long get() = if (coldStore == null) captures.size.toLong() else coldCommandEvents
    val commandMutations: Long get() = if (coldStore == null) captures.values.sumOf { it.mutations.size.toLong() } else coldCommandMutations
    val employeeCommandEvents: Long get() = if (coldStore == null) captures.values.count { it.employeeHistory != null }.toLong() else coldEmployeeCommandEvents
    val employeeCommandMutations: Long get() = if (coldStore == null) captures.values.filter { it.employeeHistory != null }.sumOf { it.mutations.size.toLong() } else coldEmployeeCommandMutations
    val approvedCommandEvents: Long get() = captures.values.count { it.approvalHistory != null }.toLong()
    val approvedCommandMutations: Long get() = captures.values.filter { it.approvalHistory != null }.sumOf { it.mutations.size.toLong() }
    val employeeApprovedCommandEvents: Long get() = captures.values.count { it.approvalHistory?.requesterIsOriginal == false }.toLong()
    val employeeApprovedCommandMutations: Long get() = captures.values.filter { it.approvalHistory?.requesterIsOriginal == false }
        .sumOf { it.mutations.size.toLong() }
    val employeeNativeOriginalEvents: Long get() = if (coldStore == null)
        captures.values.count { it.nativeEmployeeStart != null }.toLong() else coldEmployeeNativeOriginalEvents
    val employeeNativeOriginalMutations: Long get() = if (coldStore == null)
        captures.values.filter { it.nativeEmployeeStart != null }.sumOf { it.mutations.size.toLong() } else coldEmployeeNativeOriginalMutations
    val foundingAdditionalSupervisorReviewEvents: Long get() = captures.values.count { it.rejection?.hasFoundingAdditionalProof == true }.toLong()
    val foundingAdditionalSupervisorReviewMutations: Long get() = captures.values.filter { it.rejection?.hasFoundingAdditionalProof == true }
        .sumOf { it.mutations.size.toLong() }

    fun rejectionEvents(family: RuntimeHistoryRejectionFamily): Long =
        if (coldStore != null && family == RuntimeHistoryRejectionFamily.FOOD_PAYMENT) coldFoodPaymentRejectionEvents
        else captures.values.count { it.rejection?.family == family }.toLong()

    fun rejectionMutations(family: RuntimeHistoryRejectionFamily): Long =
        if (coldStore != null && family == RuntimeHistoryRejectionFamily.FOOD_PAYMENT) coldFoodPaymentRejectionMutations
        else captures.values.filter { it.rejection?.family == family }.sumOf { it.mutations.size.toLong() }

    fun employeeRejectionEvents(family: RuntimeHistoryRejectionFamily): Long =
        if (coldStore != null && family == RuntimeHistoryRejectionFamily.FOOD_PAYMENT) coldEmployeeFoodPaymentRejectionEvents
        else captures.values.count { it.rejection?.family == family && it.rejection.hasEmployeeProof }.toLong()

    fun employeeRejectionMutations(family: RuntimeHistoryRejectionFamily): Long =
        if (coldStore != null && family == RuntimeHistoryRejectionFamily.FOOD_PAYMENT) coldEmployeeFoodPaymentRejectionMutations
        else captures.values.filter { it.rejection?.family == family && it.rejection.hasEmployeeProof }.sumOf { it.mutations.size.toLong() }

    val tipDelta: Long get() = coldStore?.tipDelta ?: histories.values.count { it.last().table != RuntimeHistoryTableV2.BRANCH }.toLong()
    fun currentCount(table: RuntimeHistoryTableV2): Long = coldStore?.currentCount(table) ?: if (table == RuntimeHistoryTableV2.BRANCH) 0L else
        histories.values.count { it.last().table == table && it.last().descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag }.toLong()

    internal class Mutation(val descriptor: RuntimeHistoryRowVersionRowV2, val wire: ByteArray) {
        val table = RuntimeHistoryTableV2.fromTag(descriptor.tableTag)
        val token = runtimeHistoryToken(table, descriptor.key)
        var seen = false
        var image: ByteArray? = null
        var coldImagePosition = 0L
        var coldReceiptEvent = false
        fun clear() {
            descriptor.key.fill(0); wire.fill(0); image?.fill(0)
            image = null; coldImagePosition = 0; coldReceiptEvent = false
        }
    }

    internal class CommandCapture(
        val header: RuntimeHistoryEventHeaderV2,
        val eventDigest: PayloadDigest,
        val employee: RuntimeCommandAuthorizationEvidenceV1?,
        val nativeOriginal: RuntimeNativeOriginalImportEvidenceV1?,
        val originalIntentDigest: PayloadDigest,
        val resources: Set<RecoveryResourceKey>,
        val dependencies: ByteArray,
        val mutations: List<Mutation>,
        val employeeHistory: RuntimeEmployeeCommandHistoryAuthorization?,
        val nativeEmployeeStart: CommandCapture?,
        val rejection: RuntimeCapturedRejection? = null,
        val approvalHistory: RuntimeActionApprovalHistoryAuthorization? = null,
    ) {
        init {
            historyShapeV2((employee == null) != (nativeOriginal == null) &&
                (employeeHistory == null || employee != null && employeeHistory.evidence === employee) &&
                (nativeEmployeeStart == null || nativeOriginal != null && nativeEmployeeStart.employeeHistory != null &&
                    nativeEmployeeStart.nativeOriginal == null) &&
                (employeeHistory == null || nativeEmployeeStart == null) &&
                (approvalHistory == null || employee != null && approvalHistory.evidence === employee &&
                    nativeOriginal == null && employeeHistory == null && nativeEmployeeStart == null && rejection == null) &&
                (rejection == null || employee != null && nativeOriginal == null && employeeHistory == null &&
                    nativeEmployeeStart == null && approvalHistory == null &&
                    rejection.matchesCapture(header, employee) && rejection.matchesProof(employee)))
        }
        // Native protected images have completed before an installed original producer can
        // observe this DATA. The earlier EVENTS capture retains only the registered proof.
        val originalApproval: RuntimeHistoricalActionApproval? get() = approvalHistory?.originalApproval()
        val approvalRejected: Boolean get() = approvalHistory?.wrappedEvidence?.approvalUse?.kind ==
            RuntimeActionApprovalUseKindV1.REJECTED_UNCONSUMED
        val producer: StreamedProducerIdentityV2 get() = nativeOriginal?.producer ?: checkNotNull(employee).let {
            StreamedProducerIdentityV2(it.operationId, CommandKey(it.commandName, it.commandVersion), it.authorization.actorId, it.semanticDigest)
        }
        val scope: BranchScope get() = nativeOriginal?.scope ?: checkNotNull(employee).authorization.scope
        val authenticationId get() = nativeOriginal?.provenance?.historicalStart?.authenticationId ?:
            approvalHistory?.businessAuthenticationId ?: checkNotNull(employee).authorization.sessionId
        val businessGeneration: SessionGeneration get() = approvalHistory?.businessGeneration ?: checkNotNull(employee).authorization.generation
        val policyRevision get() = nativeOriginal?.provenance?.historicalStart?.policyRevision ?: checkNotNull(employee).authorization.policyRevision
        var joined: Boolean = false
        var unqualifiedFiniteApprovalAbsent: Boolean = false
        var completedStreamedProducer: RuntimeHistoricalStreamedProducer? = null
        var coldFragmentCopy: ColdFragmentCopy? = null
        fun clear() {
            coldFragmentCopy?.clear(); coldFragmentCopy = null
            completedStreamedProducer = null
            employeeHistory?.clear()
            rejection?.clearProof()
            dependencies.fill(0); mutations.forEach { it.clear() }
        }
    }

    fun captureFoundingRecipientOrigin(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        replay: RuntimeOriginalAuthenticationReplay) {
        if (enabled) recipients.founding(header, eventDigest, replay)
    }
    fun captureEmployeeRecipientOrigin(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        replay: RuntimeEmployeeAuthenticationReplay) {
        if (enabled) recipients.enrollment(header, eventDigest, replay)
    }
    fun captureRecipientAccountAfter(header: RuntimeHistoryEventHeaderV2, replay: RuntimeOriginalAuthenticationReplay) {
        if (enabled) recipients.accountAfter(header, replay)
    }
    fun captureRecipientAccountAfter(header: RuntimeHistoryEventHeaderV2, replay: RuntimeEmployeeAuthenticationReplay) {
        if (enabled) recipients.accountAfter(header, replay)
    }
    fun captureRecipientPolicyAfter(header: RuntimeHistoryEventHeaderV2, replay: RuntimeOriginalAuthenticationReplay) {
        if (enabled) recipients.policyAfter(header, replay)
    }
    fun captureRecipientPolicyAfter(header: RuntimeHistoryEventHeaderV2, replay: RuntimeEmployeeAuthenticationReplay) {
        if (enabled) recipients.policyAfter(header, replay)
    }
    fun closeRecipientEvents() { if (enabled) recipients.closeEvents() }
    fun abandonRecipientHistory() {
        recipients.abandon()
        if (coldStore != null) {
            val released = coldRecipientBytes; coldRecipientBytes = 0L
            retainedBytes -= released; coldStore.releaseOwnedBytes(released)
        }
    }

    fun capture(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest, evidence: RuntimeCommandAuthorizationEvidenceV1,
        intent: NativeHistoryOriginalIntentV2, dependencies: ByteArray,
        mutations: List<RuntimeHistoryRowVersionRowV2>): Boolean {
        if (!enabled || header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY || evidence.actionApprovalId != null ||
            CommandKey(evidence.commandName, evidence.commandVersion) !in supportedCommands ||
            mutations.size != header.changeCount || mutations.any { RuntimeHistoryTableV2.fromTag(it.tableTag) !in TABLES }) return false
        historyShapeV2(header.commandEpoch == epoch.value && header.assignmentId == coordinates.assignmentId &&
            evidence.authorization.actorId == coordinates.firstActorId && evidence.authorization.deviceId == coordinates.deviceId &&
            header.sequence !in captures && evidence.operationId !in byOperation)
        evidence.validate()
        return captureBound(header, eventDigest, evidence, null, StreamedProducerIdentityV2(evidence.operationId,
            CommandKey(evidence.commandName, evidence.commandVersion), evidence.authorization.actorId, evidence.semanticDigest),
            evidence.authorization.scope, evidence.purposeTag, evidence.capturedChanges, intent, dependencies, mutations)
    }

    /** Separate registered approved lane, never a relaxation of direct/legacy capture.
     * Every protected sibling must be in the owner's exact complete use census. Reject is
     * the closed five-row nonbusiness terminal result and never consumes the approval. */
    fun captureApproved(proof: RuntimeActionApprovalHistoryAuthorization, intent: NativeHistoryOriginalIntentV2,
        dependencies: ByteArray, mutations: List<RuntimeHistoryRowVersionRowV2>): Boolean {
        val header = proof.header; val evidence = proof.evidence
        val command = CommandKey(evidence.commandName, evidence.commandVersion)
        if (!enabled || command !in supportedCommands || proof.requiresPreservedBusinessAttribution &&
            attributionSupport[command] != ActionApprovalBusinessAttributionSupport.PRESERVE_ORIGINAL_REQUESTER) return false
        proof.requireCaptured(session, header, proof.eventDigest, evidence)
        proof.requireIntent(intent); proof.requireVersions(mutations)
        val rejected = proof.wrappedEvidence.approvalUse.kind == RuntimeActionApprovalUseKindV1.REJECTED_UNCONSUMED
        val businessTables = if (rejected) REJECTION_TABLES else TABLES
        if (mutations.any { version ->
                val table = RuntimeHistoryTableV2.fromTag(version.tableTag)
                table !in businessTables && table !in setOf(RuntimeHistoryTableV2.APPROVAL, RuntimeHistoryTableV2.AUTH_EVENT)
            }) return false
        historyShapeV2(evidence.actionApprovalId != null && evidence.authorization.scope == scope &&
            header.commandEpoch == epoch.value && header.assignmentId == coordinates.assignmentId &&
            evidence.authorization.deviceId == coordinates.deviceId &&
            (!rejected || mutations.size == REJECTION_TABLES.size && mutations.all { RuntimeHistoryTableV2.fromTag(it.tableTag) in REJECTION_TABLES }))
        return captureBound(header, proof.eventDigest, evidence, null, StreamedProducerIdentityV2(evidence.operationId,
            CommandKey(evidence.commandName, evidence.commandVersion), evidence.authorization.actorId, evidence.semanticDigest),
            evidence.authorization.scope, evidence.purposeTag, evidence.capturedChanges, intent, dependencies, mutations, approvalHistory = proof)
    }

    /** Distinct enrolled-employee path. An actor/session/hash tuple or policy Boolean cannot
     * enter it: the exact native-seeded event-order proof must bind this same actual read.
     * The original founding capture predicate above is deliberately unchanged. */
    fun captureEmployee(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        proof: RuntimeEmployeeCommandHistoryAuthorization, intent: NativeHistoryOriginalIntentV2,
        dependencies: ByteArray, mutations: List<RuntimeHistoryRowVersionRowV2>): Boolean {
        val evidence = proof.evidence
        if (!enabled || header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY || evidence.actionApprovalId != null ||
            CommandKey(evidence.commandName, evidence.commandVersion) !in supportedCommands ||
            mutations.size != header.changeCount || mutations.any { RuntimeHistoryTableV2.fromTag(it.tableTag) !in TABLES }) return false
        historyShapeV2(header.commandEpoch == epoch.value && header.assignmentId == coordinates.assignmentId &&
            evidence.authorization.actorId != coordinates.firstActorId &&
            header.sequence !in captures && evidence.operationId !in byOperation)
        evidence.validate()
        // bind proves the actual original cohost OR selected native additional-device
        // admission, exact issuance and historical current facts for this ordinary command.
        proof.bind(session, header, eventDigest)
        return captureBound(header, eventDigest, evidence, null, StreamedProducerIdentityV2(evidence.operationId,
            CommandKey(evidence.commandName, evidence.commandVersion), evidence.authorization.actorId, evidence.semanticDigest),
            evidence.authorization.scope, evidence.purposeTag, evidence.capturedChanges, intent, dependencies, mutations,
            employeeHistory = proof)
    }

    /** Unified closed rejection capture for all 16 families (founding cohost, founding
     * additional-device supervisor review, and enrolled-employee proof lanes). */
    fun captureRejection(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        evidence: RuntimeCommandAuthorizationEvidenceV1, rejection: RuntimeCapturedRejection,
        intent: NativeHistoryOriginalIntentV2, dependencies: ByteArray,
        mutations: List<RuntimeHistoryRowVersionRowV2>): Boolean {
        val family = rejection.family
        if (!enabled || !rejection.matchesCapture(header, evidence) || rejection.command !in supportedCommands ||
            !rejection.matchesCaptureDependencies(header, evidence, dependencies) ||
            mutations.size != family.capturedChanges ||
            mutations.map { RuntimeHistoryTableV2.fromTag(it.tableTag) }.toSet() != REJECTION_TABLES) return false
        val actorAndDeviceOk = when {
            rejection.hasEmployeeProof -> evidence.authorization.actorId != coordinates.firstActorId &&
                (!family.employeeRequiresCohostDevice || evidence.authorization.deviceId == coordinates.deviceId)
            rejection.hasFoundingAdditionalProof -> evidence.authorization.actorId == coordinates.firstActorId &&
                evidence.authorization.deviceId != coordinates.deviceId
            else -> evidence.authorization.actorId == coordinates.firstActorId &&
                evidence.authorization.deviceId == coordinates.deviceId
        }
        historyShapeV2(header.commandEpoch == epoch.value && header.assignmentId == coordinates.assignmentId &&
            actorAndDeviceOk && header.sequence !in captures && evidence.operationId !in byOperation)
        evidence.validate()
        rejection.bindProof(session, header, eventDigest)
        return captureBound(header, eventDigest, evidence, null, StreamedProducerIdentityV2(evidence.operationId,
            rejection.command, evidence.authorization.actorId, evidence.semanticDigest), evidence.authorization.scope,
            evidence.purposeTag, evidence.capturedChanges, intent, dependencies, mutations, rejection = rejection)
    }

    /** No authentication replay or current employee grant is involved. The genuine Start,
     * certificate, writer, sources and closed raw effects are joined after full lineages. */
    fun captureNative(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest, evidence: RuntimeNativeOriginalImportEvidenceV1,
        intent: NativeHistoryOriginalIntentV2, dependencies: ByteArray,
        mutations: List<RuntimeHistoryRowVersionRowV2>): Boolean {
        if (!enabled || header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY || evidence.producer.command !in supportedCommands ||
            coldStore != null && (!supportsColdNativeOriginal(evidence) || !session.hasChronologicalAccountImageTraversal) ||
            mutations.size != RuntimeNativeOriginalImportEvidenceV1.CAPTURED_CHANGES || mutations.any {
                RuntimeHistoryTableV2.fromTag(it.tableTag) !in TABLES }) return false
        evidence.validate()
        val writer = evidence.provenance.currentWriter
        val binding = session.original.nativeOriginalBinding.copyWireBytes()
        try { historyShapeV2(evidence.scope == scope && evidence.producer.originalActorId == coordinates.firstActorId &&
            writer.installationId == coordinates.installationId && writer.masterDeviceId == coordinates.deviceId &&
            writer.assignmentId == coordinates.assignmentId && writer.epoch == epoch && writer.runtimeProfile == SelfOwnedNativeHistoryWireV2.PROFILE &&
            writer.runtimeBindingCommitment == sha256(binding) && header.commandEpoch == epoch.value && header.assignmentId == writer.assignmentId &&
            evidence.provenance.runtimeParent.sequence.value == header.parentSequence &&
            evidence.provenance.runtimeParent.frameHash == header.parentDigest)
        } finally { binding.fill(0) }
        return captureBound(header, eventDigest, null, evidence, evidence.producer, evidence.scope, RuntimeWritePurposeV2.COMMAND_APPLY.tag,
            evidence.capturedChanges, intent, dependencies, mutations)
    }

    /** Native ORIGINAL retention is not a fresh employee command. The guarded path needs
     * the actual strictly earlier Start capture; the cold path must independently rejoin
     * that Start and retain its exact native-enrolled historical access owner. */
    fun captureEmployeeNative(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        evidence: RuntimeNativeOriginalImportEvidenceV1, intent: NativeHistoryOriginalIntentV2,
        dependencies: ByteArray, mutations: List<RuntimeHistoryRowVersionRowV2>): Boolean {
        if (!enabled || header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY || evidence.producer.command !in supportedCommands ||
            evidence.producer.originalActorId == coordinates.firstActorId ||
            coldStore != null && (!supportsColdNativeOriginal(evidence) || !session.hasChronologicalAccountImageTraversal) ||
            mutations.size != RuntimeNativeOriginalImportEvidenceV1.CAPTURED_CHANGES || mutations.any {
                RuntimeHistoryTableV2.fromTag(it.tableTag) !in TABLES }) return false
        evidence.validate()
        val historical = evidence.provenance.historicalStart
        val start = if (coldStore == null) {
            val captured = byOperation[historical.intentOperationId] ?: return false
            val originalAuthorization = captured.employee ?: return false
            val proof = captured.employeeHistory ?: return false
            historyShapeV2(captured.nativeOriginal == null && captured.header.sequence < header.sequence && captured.scope == scope &&
                captured.header.commandEpoch == header.commandEpoch && captured.header.assignmentId == header.assignmentId &&
                captured.producer.originalActorId == historical.originalActorId && captured.producer.command == historical.command &&
                captured.producer.semanticDigest == historical.intentSemanticDigest && captured.authenticationId == historical.authenticationId &&
                captured.policyRevision == historical.policyRevision && captured.header.commandSequence == historical.sequence.value &&
                captured.header.commandDigest == historical.journalHash && historical.masterDeviceId == coordinates.deviceId)
            proof.requireCaptured(session, captured.header, captured.eventDigest, originalAuthorization)
            captured
        } else null
        val writer = evidence.provenance.currentWriter
        val binding = session.original.nativeOriginalBinding.copyWireBytes()
        try { historyShapeV2(evidence.scope == scope && writer.installationId == coordinates.installationId &&
            writer.masterDeviceId == coordinates.deviceId && writer.assignmentId == coordinates.assignmentId && writer.epoch == epoch &&
            writer.runtimeProfile == SelfOwnedNativeHistoryWireV2.PROFILE && writer.runtimeBindingCommitment == sha256(binding) &&
            header.commandEpoch == epoch.value && header.assignmentId == writer.assignmentId &&
            evidence.provenance.runtimeParent.sequence.value == header.parentSequence &&
            evidence.provenance.runtimeParent.frameHash == header.parentDigest)
        } finally { binding.fill(0) }
        return captureBound(header, eventDigest, null, evidence, evidence.producer, evidence.scope, RuntimeWritePurposeV2.COMMAND_APPLY.tag,
            evidence.capturedChanges, intent, dependencies, mutations, nativeEmployeeStart = start)
    }

    internal fun captureBound(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest, employee: RuntimeCommandAuthorizationEvidenceV1?,
        nativeOriginal: RuntimeNativeOriginalImportEvidenceV1?, producer: StreamedProducerIdentityV2, capturedScope: BranchScope,
        purposeTag: Int, capturedChanges: Int, intent: NativeHistoryOriginalIntentV2, dependencies: ByteArray,
        mutations: List<RuntimeHistoryRowVersionRowV2>, employeeHistory: RuntimeEmployeeCommandHistoryAuthorization? = null,
        nativeEmployeeStart: CommandCapture? = null, rejection: RuntimeCapturedRejection? = null,
        approvalHistory: RuntimeActionApprovalHistoryAuthorization? = null): Boolean {
        if (coldStore != null && (nativeOriginal != null && !supportsColdNativeOriginal(nativeOriginal) ||
                nativeEmployeeStart != null || approvalHistory != null ||
                (rejection != null && !rejection.family.supportsColdStore) ||
                (header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY &&
                    (header.purpose != RuntimeWritePurposeV2.COMMAND_REJECT || rejection?.family?.supportsColdStore != true)))) return false
        historyCapacityV2(captures.size < MAX_COMMANDS && mutations.size <= MAX_VERSIONS - versionCount)
        historyShapeV2(capturedScope == scope && header.sequence !in captures && producer.operationId !in byOperation &&
            (coldStore == null || active == null && captures.isEmpty() && coldOwnedCommandVersions == null &&
                header.sequence > coldLastCaptureSequence) &&
            capturedChanges == header.changeCount && mutations.size == capturedChanges && purposeTag == header.purpose.tag &&
            intent.purposeTag == purposeTag && intent.originalRequestId.value == producer.operationId.value &&
            intent.originalOperationId?.value == producer.operationId.value && intent.originalActorId == producer.originalActorId &&
            intent.originalRequestDigest == producer.semanticDigest)
        val copied = mutableListOf<Mutation>()
        var dependencyCopy: ByteArray? = null; var nativeCopy: RuntimeNativeOriginalImportEvidenceV1? = null
        var ownedCapture: CommandCapture? = null
        var commandReserved = false; var captureComplete = false; var failure: Throwable? = null
        try {
            if (coldStore != null) {
                coldStore.reserveOwnedCommand(mutations.size)
                coldOwnedCommandVersions = mutations.size; commandReserved = true
                charge(512L + intent.resources.size.toLong() * 256L + mutations.size.toLong() * 32L)
                if (nativeOriginal != null) nativeCopy = copyNativeOriginalForCold(nativeOriginal)
            }
            val resources = intent.resources.map { value ->
                historyShapeV2(value.selectorTag == 3 && value.preserveHold && value.originalEvidenceDigest == producer.semanticDigest)
                RecoveryResourceKey(RecoveryResourceKind.valueOf(checkNotNull(value.kind).name), checkNotNull(value.resourceId))
            }.toSet()
            historyShapeV2(resources.size == intent.resources.size && resources.isNotEmpty())
            copyCapturedMutations(header, mutations, copied)
            charge(dependencies.size.toLong())
            val owned = dependencies.copyOf(); dependencyCopy = owned
            val intentWorkBytes = if (coldStore == null) 0L else header.intentBytes.toLong() * 4L + 256L
            coldStore?.reserveOwnedBytes(intentWorkBytes)
            val intentDigest = try {
                val intentBytes = SelfOwnedNativeHistoryWireV2.encodeIntent(intent)
                try { sha256(intentBytes) } finally { intentBytes.fill(0) }
            } finally { coldStore?.releaseOwnedBytes(intentWorkBytes) }
            val captured = CommandCapture(header, eventDigest, employee, nativeCopy ?: nativeOriginal, intentDigest, resources, owned, copied.toList(),
                employeeHistory, nativeEmployeeStart, rejection, approvalHistory)
            ownedCapture = captured
            captures[header.sequence] = captured; byOperation[producer.operationId] = captured
            for (mutation in copied) if (coldStore == null && mutation.table.protectedTable == null)
                histories.getOrPut(mutation.token) { mutableListOf() } += mutation
            versionCount += copied.size
            if (coldStore != null) recordColdCaptureCounters(header, copied.size, employeeHistory, nativeOriginal, rejection)
            dependencyCopy = null; copied.clear(); captureComplete = true
            return true
        } catch (caught: Throwable) { failure = caught; throw caught }
        finally {
            dependencyCopy?.fill(0); copied.forEach { it.clear() }
            if (!captureComplete) {
                nativeCopy?.canonicalRequirement?.bytes()?.fill(0)
                nativeCopy?.certificate?.bytes()?.fill(0)
            }
            if (commandReserved && !captureComplete) {
                ownedCapture?.let { captured ->
                    if (captures[header.sequence] === captured) captures.remove(header.sequence)
                    if (byOperation[producer.operationId] === captured) byOperation.remove(producer.operationId)
                }
                versionCount = 0; enabled = false
                try { releaseColdOwnedCommand() } catch (cleanup: Throwable) {
                    if (failure == null) throw cleanup
                    if (failure !== cleanup) checkNotNull(failure).addSuppressed(cleanup)
                }
            }
        }
    }

    fun lineageVersion(value: RuntimeHistoryRowVersionRowV2) {
        if (!enabled || value.sequence == 1L || RuntimeHistoryTableV2.fromTag(value.tableTag).protectedTable != null) return
        historyShapeV2(coldStore == null)
        val expected = captures[value.sequence]?.mutations?.getOrNull(value.ordinal) ?: runtimeHistoryMalformed()
        val wire = RuntimeHistoryCodecV2.encodeMutation(value)
        try { historyShapeV2(!expected.seen && wire.contentEquals(expected.wire)); expected.seen = true }
        finally { wire.fill(0) }
    }

    fun lineageImage(version: RuntimeHistoryRowVersionRowV2, row: RuntimeHistoryRowViewV2) {
        if (!enabled) return
        historyShapeV2(coldStore == null)
        if (version.sequence == 1L) {
            if (row.table == RuntimeHistoryTableV2.BRANCH) {
                historyShapeV2(seedBranch == null)
                val bytes = RuntimeHistoryRowCodecV2.encode(row.physical)
                try { charge(bytes.size.toLong()); seedBranch = bytes } catch (failure: Throwable) { bytes.fill(0); throw failure }
            }
            return
        }
        if (row.table.protectedTable != null) return
        val expected = captures[version.sequence]?.mutations?.getOrNull(version.ordinal) ?: runtimeHistoryMalformed()
        historyShapeV2(expected.seen && expected.image == null && row.table == expected.table)
        val bytes = RuntimeHistoryRowCodecV2.encode(row.physical)
        try { charge(bytes.size.toLong()); expected.image = bytes } catch (failure: Throwable) { bytes.fill(0); throw failure }
    }

    fun closeLineages() {
        if (!enabled) return
        historyShapeV2(coldStore == null)
        historyShapeV2(!lineageClosed && seedBranch != null)
        for (capture in captures.values) {
            capture.approvalHistory?.requireImagesJoined()
            for (mutation in capture.mutations) {
                if (mutation.table.protectedTable != null) {
                    val approval = capture.approvalHistory ?: runtimeHistoryMalformed()
                    approval.requireProtectedVersion(mutation.descriptor)
                    historyShapeV2(!mutation.seen && mutation.image == null)
                    mutation.seen = true
                } else historyShapeV2(mutation.seen &&
                    (mutation.image == null) == (mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag))
            }
        }
        lineageClosed = true
    }

    suspend fun join(journal: JournalRow, operation: OperationRow): Boolean =
        joinBound(journal, operation, holdColdOriginal = false) == RuntimeBusinessHistoryJoinOutcome.JOINED

    suspend fun joinWithOutcome(journal: JournalRow, operation: OperationRow): RuntimeBusinessHistoryJoinOutcome =
        joinBound(journal, operation, holdColdOriginal = false)

    internal suspend fun joinBound(journal: JournalRow, operation: OperationRow, holdColdOriginal: Boolean): RuntimeBusinessHistoryJoinOutcome {
        if (!enabled) return RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED
        historyShapeV2(lineageClosed && active == null && heldColdOriginal == null && currentFood == null && !historyComplete &&
            (!holdColdOriginal || coldStore != null))
        val captured = byOperation[OperationId(operation.operationId)] ?: runtimeHistoryMalformed()
        var comparisonBytes = 0L; var ownedOperation: OperationRow? = null; var ownedJournal: JournalRow? = null
        fun reserveComparison(row: RuntimeHistoryRowViewV2) {
            if (coldStore == null) return
            val bytes = row.encodedByteCount() * 4L
            val next = historyAddV2(comparisonBytes, bytes, MAX_RETAINED_BYTES)
            coldStore.reserveOwnedBytes(bytes)
            comparisonBytes = next
        }
        try {
            val nativeOperation = withImage(captured.one(RuntimeHistoryTableV2.OPERATION)) { row ->
                reserveComparison(row); row.operation().also { ownedOperation = it }
            }
            val nativeJournal = withImage(captured.one(RuntimeHistoryTableV2.JOURNAL)) { row ->
                reserveComparison(row); row.journal().also { ownedJournal = it }
            }
            historyShapeV2(nativeOperation.copy(result = operation.result) == operation && nativeOperation.result.contentEquals(operation.result) &&
                nativeJournal.copy(envelope = journal.envelope) == journal && nativeJournal.envelope.contentEquals(journal.envelope))
            captured.rejection?.let { rejection ->
                if (rejection.family.checksOutcomeBeforeIdentity &&
                    !rejection.acceptsOutcome(captured.header, checkNotNull(captured.employee), nativeOperation.outcome))
                    return RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED
            }
            requireIdentity(captured, nativeOperation, nativeJournal)
            captured.approvalHistory?.requireCaptured(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
            captured.employeeHistory?.requireCaptured(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
            captured.rejection?.requireCapturedProof(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
            val isStreamedRoot = RetainedCommandFramesV2.isRoot(nativeJournal.envelope)
            val originalBytes = if (isStreamedRoot) nativeJournal.envelope.size.toLong()
                else nativeOperation.result.size.toLong() + nativeJournal.envelope.size.toLong()
            charge(originalBytes * (if (coldStore == null) 1L else 4L))
            val original = if (isStreamedRoot) decodeStreamedOriginal(captured, operation, journal, nativeOperation, nativeJournal)
            else RetainedOriginalV2.Legacy(checkNotNull(decodeRetainedCommand(scope, captured.producer.operationId, nativeOperation, nativeJournal)))
            historyShapeV2(originals.put(captured.producer.operationId, original) == null)
            val command = RuntimeHistoricalCommand(this, captured, original)
            context = currentCoroutineContext(); active = command
            var failure: Throwable? = null
            return try {
                withMutationBeforeKeys(captured) { requireNativeMutations(captured, original) }
                requireDependencies(captured, original)
                if (captured.nativeOriginal != null) requireNativeOriginalAuthority(captured, original)
                if (original is RetainedOriginalV2.Legacy && original.evidence.committed)
                    command.joinLegacyReadEvidence()
                if (!producer.join(command)) {
                    if (!command.unqualifiedFiniteApprovalAbsent || holdColdOriginal) {
                        RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED
                    } else {
                        historyShapeV2(!captured.joined && !captured.unqualifiedFiniteApprovalAbsent &&
                            captured.producer.command == CommandKey("local.purchasing.order.approve", 1) &&
                            captured.header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
                            captured.nativeOriginal == null &&
                            original is RetainedOriginalV2.Legacy && original.evidence.committed)
                        captured.employeeHistory?.markJoined(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
                        captured.approvalHistory?.markJoined(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
                        captured.unqualifiedFiniteApprovalAbsent = true
                        unqualifiedFiniteApprovalCommands = historyAddV2(unqualifiedFiniteApprovalCommands, 1L, Long.MAX_VALUE)
                        if (coldStore != null) {
                            coldStore.markBusinessJoined(captured.header, captured.eventDigest, captured.producer, null)
                            if (businessPublicationSourceBefore(captured) != null)
                                coldJoinedBusinessPublicationSources = historyAddV2(
                                    coldJoinedBusinessPublicationSources, 1L, Long.MAX_VALUE)
                        }
                        RuntimeBusinessHistoryJoinOutcome.UNQUALIFIED_FINITE_APPROVAL_ABSENT
                    }
                } else {
                    command.requireJoined()
                    if (holdColdOriginal) closeColdOriginalLoans()
                    historyShapeV2(!captured.joined)
                    captured.employeeHistory?.markJoined(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
                    captured.rejection?.markJoinedProof(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
                    captured.approvalHistory?.markJoined(session, captured.header, captured.eventDigest, checkNotNull(captured.employee))
                    captured.joined = true
                    if (!holdColdOriginal && coldStore != null) {
                        coldStore.markBusinessJoined(captured.header, captured.eventDigest, captured.producer,
                            (original as? RetainedOriginalV2.Streamed)?.evidence?.identity)
                        if (businessPublicationSourceBefore(captured) != null)
                            coldJoinedBusinessPublicationSources = historyAddV2(
                                coldJoinedBusinessPublicationSources, 1L, Long.MAX_VALUE)
                    }
                    if (!holdColdOriginal) projectRetailCustomerReceiptEvents(captured, original)
                    joinedCommands = historyAddV2(joinedCommands, 1L, Long.MAX_VALUE)
                    if (holdColdOriginal) heldColdOriginal = command
                    RuntimeBusinessHistoryJoinOutcome.JOINED
                }
            } catch (caught: Throwable) { failure = caught; throw caught }
            finally {
                if (heldColdOriginal !== command) {
                    try { cleanupAfter(failure) { closeColdOriginalLoans() } }
                    finally { active = null; context = null }
                }
            }
        } finally {
            ownedOperation?.result?.fill(0); ownedJournal?.envelope?.fill(0)
            coldStore?.releaseOwnedBytes(comparisonBytes)
        }
    }

    suspend fun matchesOriginalSetup(command: RuntimeHistoricalCommand, installationId: DomainId,
        originalRequestId: DomainId, issuedAttemptId: DomainId, attemptSequence: Long,
        definitionDigest: PayloadDigest, genesisDigest: PayloadDigest, receiptDigest: PayloadDigest): Boolean {
        requireActive(command)
        val native = session.original.record
        val sdkOriginal = native.masterSdkOriginal
        if (sdkOriginal != null && sdkOriginal.compositionProfile.mode !=
            com.ukkera.pos.security.LocalSetupCompositionMode.LIVE) return false
        if (sdkOriginal == null && native.recordFormat >=
            SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT) return false
        val receipt = native.receipt ?: return false
        val definition = native.definition ?: return false
        return receipt.core.allocation.coordinates.scope == scope &&
            receipt.core.allocation.coordinates.installationId == installationId &&
            receipt.core.originalRequestId == originalRequestId && receipt.core.issuedAttemptId == issuedAttemptId &&
            receipt.core.attemptSequence == attemptSequence && receipt.core.definitionDigest == definitionDigest &&
            definition.definitionDigest == definitionDigest && receipt.genesis == genesisDigest && receipt.digest == receiptDigest
    }

    suspend fun requireActive(command: RuntimeHistoricalCommand) {
        val actual = currentCoroutineContext(); actual.ensureActive()
        historyShapeV2(enabled && lineageClosed && actual == context && active === command)
    }

    /** Select only this exact original event from the actual native read session. */
    internal fun businessPublicationSourceBefore(captured: CommandCapture): NativeCompanyBusinessPublicationHistorySource? {
        historyShapeV2(enabled && lineageClosed && captures[captured.header.sequence] === captured &&
            byOperation[captured.producer.operationId] === captured)
        if (!session.hasBusinessPublicationObservationTraversal) return null
        val source = businessPublicationSources[captured.header.sequence] ?: return null
        val header = captured.header
        val child = NativeHistoryRecordedHeadV2(header.sequence, captured.eventDigest, header.installationGenesisDigest,
            header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment)
        val employee = captured.employee ?: runtimeHistoryMalformed()
        val publicationRequirement = ((captured.producer.command == CommandKey("local.configuration.write", 1) ||
            captured.producer.command == CommandKey("local.configuration.batch.write", 1)) &&
            employee.requirement.action == SecurityAction.CATALOG_ACTIVATE) ||
            (RuntimeHistoricalConfigurationRejectionProfile.CATALOG_RELEASE.matchesCatalogReleaseActivationRequirement(employee) &&
                source.originalAnchorDigest == employee.nativeRecordDigest) ||
            (RuntimeHistoricalConfigurationRejectionProfile.PRICING.matchesPricingReceiptRequirement(employee) &&
                source.originalAnchorDigest == employee.nativeRecordDigest) ||
            (RuntimeHistoricalUnpricedArrivalProfileV2.matches(employee) &&
                captured.producer.command == CommandKey(employee.commandName, employee.commandVersion) &&
                source.originalAnchorDigest == employee.nativeRecordDigest) ||
            (RuntimeHistoricalInvoiceCaptureRejectionProfile.fromCommand(captured.producer.command)
                ?.matchesPublicationSource(header, employee) == true &&
                source.originalAnchorDigest == employee.nativeRecordDigest)
        historyShapeV2(source.hasActualOriginalEvent && captured.nativeOriginal == null && publicationRequirement &&
            source.scope == scope && source.snapshot.company == scope.company() &&
            source.originalAllocationDigest == header.originalAllocationDigest &&
            source.originalAllocationDigest == session.original.record.allocation.digest &&
            source.frameId == header.transactionId && source.child == child &&
            source.preparationParent.historySequence == header.parentSequence &&
            source.preparationParent.historyDigest == header.parentDigest &&
            source.preparationParent.installationGenesisDigest == header.installationGenesisDigest &&
            source.originalRequestId.value == captured.producer.operationId.value &&
            source.originalOperationId == source.originalRequestId &&
            source.originalActorId == captured.producer.originalActorId &&
            source.semanticDigest == captured.producer.semanticDigest && source.purposeTag == header.purpose.tag &&
            source.originalIntentDigest == captured.originalIntentDigest && source.originalIntentDigest == header.intentDigest &&
            source.dependenciesDigest == header.dependencyDigest)
        return source
    }

    internal fun localHandoffRecipientBefore(capture: CommandCapture, orderId: DomainId,
        recipientId: DomainId,
        action: com.ukkera.pos.security.SecurityAction = com.ukkera.pos.security.SecurityAction.ORDER_HANDOFF): RuntimeHistoricalLocalHandoffRecipient? {
        historyShapeV2(enabled && lineageClosed && active?.capture === capture &&
            captures[capture.header.sequence] === capture && byOperation[capture.producer.operationId] === capture &&
            capture.scope == scope && capture.header.commandEpoch == epoch.value &&
            capture.header.assignmentId == coordinates.assignmentId)
        return recipients.before(capture, orderId, recipientId, action)
    }

    override suspend fun requireCurrent(evidence: RetainedStreamedCommand) {
        val command = active ?: runtimeHistoryMalformed(); requireActive(command)
        val operation = evidence.identity.producer.operationId
        val actual = originals[operation] as? RetainedOriginalV2.Streamed ?: runtimeHistoryMalformed()
        val captured = byOperation[operation] ?: runtimeHistoryMalformed()
        historyShapeV2(actual.evidence === evidence && captured.header.sequence <= command.capture.header.sequence &&
            (captured === command.capture || captured.joined))
        if (coldStore != null) captured.employeeHistory?.requireCaptured(session, captured.header, captured.eventDigest,
            checkNotNull(captured.employee))
    }

    override suspend fun frames(evidence: RetainedStreamedCommand, consume: suspend (RetainedCommandFrameV2) -> Unit) {
        requireCurrent(evidence)
        scanFrames(checkNotNull(byOperation[evidence.identity.producer.operationId]), evidence.root, consume)
        requireCurrent(evidence)
    }

    override suspend fun requireSameLiteralStream(evidence: RetainedStreamedCommand) {
        requireCurrent(evidence)
        val capture = byOperation[evidence.identity.producer.operationId] ?: runtimeHistoryMalformed()
        val retained = capture.coldFragmentCopy
        if (retained == null) scanFrames(capture, evidence.root) { }
        else {
            historyShapeV2(coldStore != null && retained.root === evidence.root)
            retained.requireLiteralStream()
        }
        requireCurrent(evidence)
        if (retained != null) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_STREAMED_LITERAL_REVALIDATED)
    }

    override suspend fun read(owner: RetainedStreamedCommand, operationId: OperationId): RetainedOriginalV2? {
        requireCurrent(owner)
        val from = checkNotNull(byOperation[owner.identity.producer.operationId])
        if (coldStore != null) return originalBefore(from, operationId)
        val found = byOperation[operationId] ?: return null
        historyShapeV2(found.header.sequence < from.header.sequence && found.header.commandEpoch == from.header.commandEpoch &&
            found.header.assignmentId == from.header.assignmentId && found.scope == scope && found.scope == from.scope && found.integrityVerified())
        return originals[operationId] ?: runtimeHistoryMalformed()
    }

    override suspend fun hasJoinedEarlierProducer(owner: RetainedStreamedCommand, earlier: RetainedStreamedCommand,
        verifier: RuntimeHistoricalStreamedProducer): Boolean {
        requireCurrent(owner)
        val from = byOperation[owner.identity.producer.operationId] ?: runtimeHistoryMalformed()
        val operation = earlier.identity.producer.operationId
        val selected = originals[operation] as? RetainedOriginalV2.Streamed ?: runtimeHistoryMalformed()
        val captured = byOperation[operation] ?: runtimeHistoryMalformed()
        historyShapeV2(selected.evidence === earlier)
        requireEarlierCapture(from, captured)
        if (coldStore != null) {
            val loan = coldOriginalLoans[operation] ?: runtimeHistoryMalformed()
            requireEarlierLoan(from, loan)
            historyShapeV2(loan.original === selected && loan.capture === captured)
        }
        earlier.requireCurrent()
        val completed = captured.completedStreamedProducer === verifier
        if (completed) reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_STREAMED_PREDECESSOR_REUSED)
        return completed
    }

    override suspend fun completedNativeBusinessPublicationsBefore(evidence: RetainedStreamedCommand): List<CompanyBusinessPublicationOutput> {
        requireCurrent(evidence)
        val captured = byOperation[evidence.identity.producer.operationId] ?: runtimeHistoryMalformed()
        val source = businessPublicationSourceBefore(captured) ?: runtimeHistoryMalformed()
        requireCurrent(evidence)
        return source.snapshot.completedPublications
    }

    fun abandon() {
        enabled = false; active = null; heldColdOriginal = null; currentFood?.clear(); currentFood = null; historyComplete = false; context = null
        coldCurrentFoodScope = null; coldCurrentFoodCopies = 0
        recipients.abandon()
        clearOwnedColdValues()
        for (captured in captures.values) if (coldOriginalLoans[captured.producer.operationId]?.capture !== captured) captured.clear()
        captures.clear(); byOperation.clear(); histories.clear(); originals.clear()
        coldObservationTarget = null
        seedBranch?.fill(0); seedBranch = null; versionCount = 0; coldRecipientBytes = 0L
        releaseColdOwnedCommand()
        val remaining = coldOriginalLoans.size.toLong() * 256L
        val released = retainedBytes - remaining; retainedBytes = remaining
        releaseSharedBytes(released)
    }

    fun clear() = abandon()

    /** Scanner finally hook. Synchronous abandon never clears a borrowed capture or
     * pretends to close its suspendable genuine owner; this settles every loan first. */
    suspend fun clearCold() {
        if (coldStore == null) { abandon(); return }
        withContext(NonCancellable) {
            var failure: Throwable? = null
            try { abandon() } catch (caught: Throwable) { failure = caught }
            try { closeColdOriginalLoans() } catch (caught: Throwable) {
                if (failure == null) failure = caught else if (failure !== caught) checkNotNull(failure).addSuppressed(caught)
            }
            val released = retainedBytes; retainedBytes = 0L
            try { coldStore.releaseOwnedBytes(released) } catch (caught: Throwable) {
                if (failure == null) failure = caught else if (failure !== caught) checkNotNull(failure).addSuppressed(caught)
            }
            failure?.let { throw it }
        }
    }

    private fun chargeRecipient(bytes: Long) {
        val next = if (coldStore == null) 0L else historyAddV2(coldRecipientBytes, bytes, MAX_RETAINED_BYTES)
        charge(bytes)
        coldRecipientBytes = next
    }

    internal fun CommandCapture.one(table: RuntimeHistoryTableV2): Mutation =
        mutations.singleOrNull { it.table == table } ?: runtimeHistoryMalformed()

    internal fun CommandCapture.ordinalMutation(table: RuntimeHistoryTableV2, ordinal: Long): Mutation {
        val key = runtimeHistoryOrdinalToken(scope, table, producer.operationId, ordinal)
        return mutations.singleOrNull { it.table == table && it.token == key } ?: runtimeHistoryMalformed()
    }

    companion object {
        const val MAX_COMMANDS: Int = 256
        const val MAX_VERSIONS: Int = 4096
        internal const val MAX_RETAINED_BYTES: Long = 64L * 1024 * 1024
        internal const val COLD_COMPLETED_EVENT_FACTS_BYTES: Long = 8L * 1024
        internal const val COLD_COMPLETED_STREAM_READER_BYTES: Long = 4L * 1024
        internal const val COLD_CURRENT_FOOD_BASE_BYTES: Long = 16_384L
        internal const val COLD_CURRENT_FOOD_COPY_BYTES: Long = 4_096L

        internal fun supportedColdNativeOriginalDomain(evidence: RuntimeNativeOriginalImportEvidenceV1): NativeOriginalDomain? = when {
            evidence.producer.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command &&
                evidence.provenance.nativeOriginal.domainProfile == NativeOriginalDomain.RETAIL_PAYMENT_V3.domainProfile -> NativeOriginalDomain.RETAIL_PAYMENT_V3
            evidence.producer.command == NativeOriginalDomain.RETAIL_REFUND_V3.command &&
                evidence.provenance.nativeOriginal.domainProfile == NativeOriginalDomain.RETAIL_REFUND_V3.domainProfile -> NativeOriginalDomain.RETAIL_REFUND_V3
            evidence.producer.command == NativeOriginalDomain.FOOD_PAYMENT_V1.command &&
                evidence.provenance.nativeOriginal.domainProfile == NativeOriginalDomain.FOOD_PAYMENT_V1.domainProfile -> NativeOriginalDomain.FOOD_PAYMENT_V1
            evidence.producer.command == NativeOriginalDomain.SUPPLIER_CASH_V1.command &&
                evidence.provenance.nativeOriginal.domainProfile == NativeOriginalDomain.SUPPLIER_CASH_V1.domainProfile -> NativeOriginalDomain.SUPPLIER_CASH_V1
            else -> null
        }

        internal fun supportsColdNativeOriginal(evidence: RuntimeNativeOriginalImportEvidenceV1): Boolean =
            supportedColdNativeOriginalDomain(evidence) != null

        internal val STOCK_TABLES = setOf(RuntimeHistoryTableV2.STOCK_POSITION, RuntimeHistoryTableV2.STOCK_ALLOCATION,
            RuntimeHistoryTableV2.STOCK_RESERVATION, RuntimeHistoryTableV2.STOCK_VALUE)
        internal val REJECTION_TABLES = setOf(RuntimeHistoryTableV2.OPERATION, RuntimeHistoryTableV2.JOURNAL,
            RuntimeHistoryTableV2.AUDIT, RuntimeHistoryTableV2.OUTBOX, RuntimeHistoryTableV2.BRANCH)
        internal val TABLES = setOf(RuntimeHistoryTableV2.OPERATION, RuntimeHistoryTableV2.JOURNAL, RuntimeHistoryTableV2.AUDIT,
            RuntimeHistoryTableV2.OUTBOX, RuntimeHistoryTableV2.JOURNAL_FRAGMENT, RuntimeHistoryTableV2.BRANCH,
            RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM) + STOCK_TABLES
    }
}
