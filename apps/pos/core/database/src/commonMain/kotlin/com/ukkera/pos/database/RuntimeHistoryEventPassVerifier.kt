package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class PendingColdCommandJoin(
    val header: RuntimeHistoryEventHeaderV2,
    val evidence: RuntimeCommandAuthorizationEvidenceV1?,
    val nativeOriginal: RuntimeNativeOriginalImportEvidenceV1?,
    val clearNativeOriginalOnFinish: Boolean,
    val foundingOriginal: Boolean,
) {
    fun clear() {
        if (clearNativeOriginalOnFinish) {
            nativeOriginal?.canonicalRequirement?.bytes()?.fill(0)
            nativeOriginal?.certificate?.bytes()?.fill(0)
        }
    }
}

internal enum class ProtectedFinalRequestLane {
    ADMINISTRATION, APPROVAL_ISSUANCE, APPROVAL_RETIREMENT, APPROVED_OPERATION, SERIAL_PUBLICATION_REQUEST
}

internal class DeviceRevocationEvent(
    val header: RuntimeHistoryEventHeaderV2,
    val digest: PayloadDigest,
    val evidence: RuntimeDeviceRevocationEvidenceV1,
    versions: List<RuntimeHistoryRowVersionRowV2>,
) {
    val versions = versions.map { it.copy(key = it.key.copyOf()) }
    fun clear() { versions.forEach { it.key.fill(0) } }
}

internal class BranchPolicyUpdateEvent(
    val header: RuntimeHistoryEventHeaderV2,
    val digest: PayloadDigest,
    val evidence: RuntimeEmployeePolicyUpdateEvidenceV1,
    val versions: List<RuntimeHistoryRowVersionRowV2>,
    val targetOwner: RuntimeEmployeePolicyActivationTargetOwner,
) {
    fun clear() { versions.forEach { it.key.fill(0) } }
}

internal fun RuntimeHistoryScanner.startEvent(row: RuntimeHistoryEventRowV2) {
    try {
        historyShapeV2(event == null && row.sequence == eventCount + 1)
        val header = RuntimeHistoryCodecV2.decodeHeader(row.header)
        requireHeaderOriginal(header)
        if (row.sequence == 1L) historyShapeV2(header.parentKind == RuntimeHistoryParentKindV2.ORIGINAL_ALLOCATION.tag &&
            header.parentDigest == allocation.digest && header.parentSequence == 0L && header.purpose == RuntimeWritePurposeV2.ORIGINAL_INSTALLATION)
        else historyShapeV2(header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag && header.parentSequence == eventCount &&
            header.parentDigest == previousEventDigest && header.purpose != RuntimeWritePurposeV2.ORIGINAL_INSTALLATION)
        previousEvent?.let { previous ->
            historyShapeV2(header.installationGenesisDigest == previous.installationGenesisDigest && header.commandEpoch >= previous.commandEpoch)
            if (header.commandEpoch == previous.commandEpoch) historyShapeV2(header.commandSequence >= previous.commandSequence)
        }
        val workspace = coldScanMemory?.memory
        val reserved = if (workspace == null) 0L else RuntimeHistoryColdScanMemory.eventBytes(header)
        workspace?.reserve(reserved)
        try { event = EventScan(this, row, header, reserved) }
        catch (failure: Throwable) { workspace?.release(reserved); throw failure }
    } catch (failure: Throwable) { row.header.fill(0); throw failure }
}

internal fun RuntimeHistoryScanner.requireHeaderOriginal(header: RuntimeHistoryEventHeaderV2) {
    historyShapeV2(header.scope == scopeKey && header.storageId == coordinates.storageInstanceId &&
        header.bindingDigest == allocation.originalNativeBindingDigest && header.originalAllocationDigest == allocation.digest &&
        header.definitionDigest == definition.definitionDigest && header.installationAttemptId == attempt.facts.issuedAttemptId &&
        header.installationAttemptSequence == attempt.facts.attemptSequence && header.assignmentId == coordinates.assignmentId &&
        header.installationGenesisDigest == originalGenesis)
}

internal class EventScan(
    private val scanner: RuntimeHistoryScanner,
    val row: RuntimeHistoryEventRowV2,
    val header: RuntimeHistoryEventHeaderV2,
    private val workspaceBytes: Long,
) {
    private var cleared = false
    private var retainedByScannerBytes = 0L
    private val stream = RuntimeHistoryEventStreamV2(header)
    private val capsule = RuntimeHistoryCapsule(header)
    private val authorizationMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private val businessMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private val employeeEnrollmentMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private val employeePolicyActivationMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private val deviceAdmissionMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private val approvalIssuanceMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private val approvalRetirementMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private val serialPublicationMutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private var decodedColdNativeOriginal: RuntimeNativeOriginalImportEvidenceV1? = null
    private var eventImageVersion: RuntimeHistoryRowVersionRowV2? = null
    private var eventImageBinding: ProtectedLocalBinding? = null
    private var retainedSeedEnd: RuntimeHistoryTableV2? = null
    private val creationImages = RuntimeDelegatedEmployeeCreationSeedJoin.InitialImages.observe(scanner.session, header)
    private var accountCandidate: ProtectedLocalAccount? = null
    private var accountCandidateBinding: ProtectedLocalBinding? = null
    private var accountCandidateDigest: PayloadDigest? = null
    private var mutations = 0
    private var chunks = 0
    var mutationsEnded = false

    fun mutation(value: RuntimeHistoryRowVersionRowV2) {
        historyShapeV2(!mutationsEnded && eventImageVersion == null && eventImageBinding == null && retainedSeedEnd == null)
        stream.appendMutation(value); mutations++
        creationImages?.mutation(value)
        if ((header.changeCount in 1..2 && header.purpose in setOf(RuntimeWritePurposeV2.THROTTLE_RESERVE,
                RuntimeWritePurposeV2.THROTTLE_COMPLETE)) ||
            (header.changeCount in 1..RuntimeAuthenticationEvidenceV1.MAX_IMAGES && header.purpose in setOf(
                RuntimeWritePurposeV2.SESSION_ISSUE, RuntimeWritePurposeV2.SESSION_REFRESH, RuntimeWritePurposeV2.SESSION_LOGOUT)) ||
            (header.changeCount in 2..RuntimeEmployeePolicyUpdateEvidenceV1.MAX_IMAGES &&
                header.purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION) ||
            (header.changeCount == RuntimeAdministrationCancellationEvidenceV1.MAX_IMAGES &&
                header.purpose in setOf(RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION, RuntimeWritePurposeV2.DEVICE_ADMINISTRATION)) ||
            (header.changeCount in RuntimeDeviceRevocationEvidenceV2.MIN_IMAGES..RuntimeDeviceRevocationEvidenceV2.MAX_IMAGES &&
                header.purpose == RuntimeWritePurposeV2.DEVICE_ADMINISTRATION) ||
            (header.changeCount == 1 && header.purpose == RuntimeWritePurposeV2.ROLE_TRANSITION))
            authorizationMutations += value.copy(key = value.key.copyOf())
        if (scanner.business?.enabled == true && (header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            header.changeCount in 1..RuntimeBusinessHistoryJoin.MAX_VERSIONS ||
            header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
                header.changeCount in RuntimeHistoryRejectionFamily.CLOSED_CHANGE_COUNTS))
            businessMutations += value.copy(key = value.key.copyOf())
        if (header.purpose == RuntimeWritePurposeV2.PROVISIONING && header.changeCount in 6..261)
            employeeEnrollmentMutations += value.copy(key = value.key.copyOf())
        if (header.purpose == RuntimeWritePurposeV2.PROVISIONING && header.changeCount in 2..3)
            employeePolicyActivationMutations += value.copy(key = value.key.copyOf())
        if (scanner.deviceAdmissions.hasSource(header.sequence)) {
            historyShapeV2(header.purpose == RuntimeWritePurposeV2.PROVISIONING && header.changeCount in 2..4098 &&
                header.changeCount == scanner.deviceAdmissions.sourceChangeCount(header.sequence))
            deviceAdmissionMutations += value.copy(key = value.key.copyOf())
        }
        if (header.purpose == RuntimeWritePurposeV2.APPROVAL_ISSUE && header.changeCount == 4)
            approvalIssuanceMutations += value.copy(key = value.key.copyOf())
        if (header.purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE && header.changeCount == 1)
            approvalRetirementMutations += value.copy(key = value.key.copyOf())
        if (header.purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && header.changeCount == 1)
            serialPublicationMutations += value.copy(key = value.key.copyOf())
        if (header.sequence == 1L) historyShapeV2(value.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && value.version == 1L)
        val table = RuntimeHistoryTableV2.fromTag(value.tableTag)
        val protectedSeed = scanner.session.hasChronologicalProtectedSeedTraversal && table.protectedTable != null &&
            value.version == 1L && value.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag
        if ((scanner.session.hasChronologicalAccountImageTraversal && table == RuntimeHistoryTableV2.ACCOUNT &&
            value.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag) || protectedSeed) {
            historyShapeV2(value.afterKind == if (table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag
                else RuntimeHistoryAfterKindV2.IMAGE.tag)
            eventImageVersion = value.copy(key = value.key.copyOf())
        }
    }

    fun protectedEventImage(value: RuntimeHistoryRowViewV2, encodedBytes: Long,
        binding: ProtectedLocalBinding, kind: NativeHistoryRowKindV2) {
        val version = requireNotNull(eventImageVersion)
        val seed = scanner.session.hasChronologicalProtectedSeedTraversal && version.version == 1L &&
            version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag
        historyShapeV2(!mutationsEnded && eventImageBinding == null && retainedSeedEnd == null &&
            value.table.protectedTable != null && value.table.tag == version.tableTag &&
            value.rowId == version.afterRowId && value.digest().value == version.afterDigest &&
            binding.key.scope == scanner.scope && binding.revision == Revision(value.number("revision")))
        if (version.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag) {
            historyShapeV2(kind == NativeHistoryRowKindV2.IMAGE && !value.table.immutable &&
                encodedBytes == requireNotNull(version.imageBytes).toLong() &&
                (seed || scanner.session.hasChronologicalAccountImageTraversal && value.table == RuntimeHistoryTableV2.ACCOUNT))
        } else historyShapeV2(seed && value.table.immutable && kind == NativeHistoryRowKindV2.PHYSICAL &&
            version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag)
        val key = value.key()
        try { historyShapeV2(key.contentEquals(version.key)) } finally { key.fill(0) }
        eventImageBinding = binding
    }

    fun protectedEventPlaintext(binding: ProtectedLocalBinding, bytes: ByteArray, value: Any) {
        val version = requireNotNull(eventImageVersion)
        historyShapeV2(!mutationsEnded && eventImageBinding == binding && retainedSeedEnd == null)
        if (version.tableTag == RuntimeHistoryTableV2.ACCOUNT.tag)
            retainAccountCandidate(version, binding, bytes, value as? ProtectedLocalAccount ?: runtimeHistoryMalformed())
        else historyShapeV2(scanner.session.hasChronologicalProtectedSeedTraversal && version.version == 1L &&
            version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag)
        creationImages?.plaintext(version, binding, bytes)
        if (version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag)
            retainedSeedEnd = RuntimeHistoryTableV2.fromTag(version.tableTag)
        version.key.fill(0); eventImageVersion = null; eventImageBinding = null
    }

    private fun retainAccountCandidate(version: RuntimeHistoryRowVersionRowV2,
        binding: ProtectedLocalBinding, bytes: ByteArray, value: ProtectedLocalAccount) {
        if (header.sequence == 1L) {
            val state = value.state
            historyShapeV2(accountCandidate == null && binding.key == ProtectedLocalRecordKey.Account(scanner.scope, scanner.coordinates.firstActorId) &&
                binding.revision == Revision(0) && state.scope == scanner.scope && state.actorId == scanner.coordinates.firstActorId && state.enabled &&
                state.revision == Revision(0) && state.generation == SessionGeneration(0) && state.sessions.isEmpty() &&
                value.credentialRevision == Revision(0) && value.credential != null &&
                version.version == 1L && version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag)
            scanner.coldScanMemory?.retainDecoded(bytes.size.toLong())
            accountCandidate = value; accountCandidateBinding = binding; accountCandidateDigest = sha256(bytes)
        } else if (header.purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
            header.changeCount == RuntimeSessionRevocationHistoryEvidence.MAX_IMAGES && version.ordinal == 0) {
            historyShapeV2(accountCandidate == null)
            scanner.coldScanMemory?.retainDecoded(bytes.size.toLong())
            accountCandidate = value; accountCandidateBinding = binding; accountCandidateDigest = sha256(bytes)
        }
    }

    fun endRetainedSeed(table: RuntimeHistoryTableV2) {
        historyShapeV2(scanner.session.hasChronologicalProtectedSeedTraversal && !mutationsEnded &&
            eventImageVersion == null && eventImageBinding == null && retainedSeedEnd == table &&
            table.protectedTable != null && table.immutable)
        retainedSeedEnd = null
    }

    fun chunk(value: RuntimeHistoryChunkRowV2) {
        historyShapeV2(mutationsEnded && eventImageVersion == null && eventImageBinding == null && retainedSeedEnd == null)
        stream.appendChunk(value); capsule.append(value); chunks++
    }

    fun endMutations() {
        historyShapeV2(!mutationsEnded && mutations == header.changeCount &&
            eventImageVersion == null && eventImageBinding == null && retainedSeedEnd == null)
        mutationsEnded = true
    }

    suspend fun finish(): PendingColdCommandJoin? {
        var deferredJoin: PendingColdCommandJoin? = null
        historyShapeV2(mutationsEnded && chunks == header.chunkCount &&
            eventImageVersion == null && eventImageBinding == null && retainedSeedEnd == null)
        val commitment = stream.finish()
        historyShapeV2(commitment.digest.value == row.eventDigest && commitment.encodedBytes == row.encodedBytes)
        val decoded = capsule.finish()
        val coldOrdinary = if (scanner.coldScanMemory != null && header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            RuntimeCommandAuthorizationEvidenceCodec.hasProfile(capsule.facts))
            RuntimeCommandAuthorizationEvidenceCodec.decode(capsule.facts) else null
        val coldNativeOriginal = if (scanner.coldScanMemory != null && header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            RuntimeNativeOriginalImportEvidenceCodec.hasProfile(capsule.facts))
            RuntimeNativeOriginalImportEvidenceCodec.decode(capsule.facts).also { decodedColdNativeOriginal = it } else null
        val coldPaymentRejection = if (scanner.coldScanMemory != null && header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT &&
            RuntimeCommandAuthorizationEvidenceCodec.hasProfile(capsule.facts))
            RuntimeCommandAuthorizationEvidenceCodec.decode(capsule.facts).takeIf { value ->
                RuntimeHistoricalFoodPaymentRejectionProfile.fromEvidence(value)?.matches(header, value) == true
            } else null
        val disposableBusinessEvent = coldOrdinary != null && coldOrdinary.actionApprovalId == null || coldPaymentRejection != null ||
            coldNativeOriginal?.let { RuntimeBusinessHistoryJoin.supportsColdNativeOriginal(it) } == true
        val retainedAfterEvent = when {
            scanner.coldScanMemory == null || header.sequence == 1L || disposableBusinessEvent -> 0L
            header.purpose == RuntimeWritePurposeV2.THROTTLE_RESERVE ||
                header.purpose == RuntimeWritePurposeV2.THROTTLE_COMPLETE ||
                header.purpose == RuntimeWritePurposeV2.SESSION_LOGOUT -> 0L
            header.purpose == RuntimeWritePurposeV2.SESSION_ISSUE ||
                header.purpose == RuntimeWritePurposeV2.SESSION_REFRESH ->
                minOf(workspaceBytes, RuntimeHistoryColdScanMemory.SESSION_RETENTION_BYTES)
            else -> workspaceBytes
        }
        if (scanner.coldScanMemory != null && retainedAfterEvent > 0L) {
            scanner.coldScanMemory.retainEventReservation(retainedAfterEvent)
            retainedByScannerBytes = retainedAfterEvent
        }
        var foundingRecipientOrigin: RuntimeOriginalAuthenticationReplay? = null
        var recipientEnrollment = false
        var changedRecipientActors: Set<DomainId> = emptySet()
        var changedRecipientPolicies: Set<DomainId> = emptySet()
        val creationCancellation = scanner.boundEmployeeCreationCancellation(header, capsule, decoded)
        val delegatedCreation = scanner.boundDelegatedCreation(header, capsule, decoded)
        val approvalIssuance = scanner.boundApprovalIssuance(header, capsule, decoded)
        val approvalRetirement = scanner.boundApprovalRetirement(header, capsule, decoded)
        val approvedCommand = scanner.boundApprovedCommand(header, capsule, decoded)
        val serialPublication = scanner.boundSerialPublicationRequest(header, capsule, decoded)
        val masterLifecycle = if (RuntimeMasterLifecycleEvidenceCodec.hasProfile(capsule.facts))
            RuntimeMasterLifecycleEvidenceCodec.decode(capsule.facts) else null
        historyShapeV2(masterLifecycle == null || header.purpose == RuntimeWritePurposeV2.ROLE_TRANSITION)
        scanner.native.finalDeadlineDecisionAt(header.sequence)?.let { decision ->
            val child = NativeHistoryRecordedHeadV2(header.sequence, commitment.digest, header.installationGenesisDigest,
                header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment)
            historyShapeV2(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
                decision.scope == scanner.scope && decision.originalAllocationDigest == scanner.allocation.digest && decision.child == child &&
                decision.originalIntentDigest == sha256(capsule.intent) && decoded.originalActorId != null &&
                decision.declaration.originalRequestId == decoded.originalRequestId &&
                decision.declaration.originalOperationId == decoded.originalOperationId &&
                decision.declaration.originalRequestDigest == decoded.originalRequestDigest &&
                decision.finalWall < decision.declaration.mustCommitBefore)
            scanner.matchedFinalDeadlineDecisions = scanner.addCount(scanner.matchedFinalDeadlineDecisions)
        }
        val protectedDecision = scanner.native.protectedFinalDecisionAt(header.sequence)
        protectedDecision?.let { decision ->
            val child = NativeHistoryRecordedHeadV2(header.sequence, commitment.digest, header.installationGenesisDigest,
                header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment)
            historyShapeV2(header.sequence > 1 && decision.scope == scanner.scope &&
                decision.originalAllocationDigest == scanner.allocation.digest && decision.child == child &&
                decision.originalIntentDigest == sha256(capsule.intent) &&
                decision.declaration.actorId == decoded.originalActorId &&
                decision.declaration.originalRequestId == decoded.originalRequestId &&
                decision.declaration.originalRequestDigest == decoded.originalRequestDigest)
            val lane = when (header.purpose) {
                RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION, RuntimeWritePurposeV2.DEVICE_ADMINISTRATION -> {
                    historyShapeV2(decoded.originalOperationId == null && decoded.resources.isEmpty() &&
                        approvalIssuance == null && approvalRetirement == null && approvedCommand == null &&
                        (delegatedCreation == null || decision.declaration == delegatedCreation.protectedFinalDeclaration()) &&
                        (creationCancellation == null || decision.declaration == creationCancellation.protectedFinalDeclaration()))
                    ProtectedFinalRequestLane.ADMINISTRATION
                }
                RuntimeWritePurposeV2.APPROVAL_ISSUE -> {
                    historyShapeV2(approvalIssuance != null && approvalRetirement == null && approvedCommand == null &&
                        decision.declaration == approvalIssuance.protectedFinalDeclaration())
                    ProtectedFinalRequestLane.APPROVAL_ISSUANCE
                }
                RuntimeWritePurposeV2.APPROVAL_RETIRE -> {
                    historyShapeV2(approvalRetirement != null && approvalIssuance == null && approvedCommand == null &&
                        decision.declaration == approvalRetirement.protectedFinalDeclaration())
                    ProtectedFinalRequestLane.APPROVAL_RETIREMENT
                }
                RuntimeWritePurposeV2.COMMAND_APPLY, RuntimeWritePurposeV2.COMMAND_REJECT -> {
                    historyShapeV2(approvedCommand != null && approvalIssuance == null && approvalRetirement == null &&
                        decision.declaration == approvedCommand.approvalUse.protectedFinalDeclaration(approvedCommand.command()))
                    ProtectedFinalRequestLane.APPROVED_OPERATION
                }
                RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST -> {
                    historyShapeV2(serialPublication != null && approvalIssuance == null && approvalRetirement == null &&
                        approvedCommand == null && decision.declaration == serialPublication.protectedFinalDeclaration())
                    ProtectedFinalRequestLane.SERIAL_PUBLICATION_REQUEST
                }
                else -> runtimeHistoryMalformed()
            }
            historyShapeV2(scanner.protectedFinalRequestKeys.add(lane to decoded.originalRequestId))
            scanner.matchedProtectedFinalDecisions = scanner.addCount(scanner.matchedProtectedFinalDecisions)
        }
        if (header.sequence == 1L) {
            val expectedDefinition = scanner.definition.copyWireBytes()
            try { historyShapeV2(expectedDefinition.contentEquals(capsule.dependencies)) } finally { expectedDefinition.fill(0) }
            val receipt = LocalBranchInstallationCodecV2.decodeReceipt(capsule.facts)
            historyShapeV2(header.changeCount == 8 && header.commandEpoch == scanner.definition.definition.authorityEpoch.value &&
                header.commandSequence == 0L && header.commandDigest == receipt.genesis && header.installationGenesisDigest == receipt.genesis &&
                decoded.originalRequestId == scanner.definition.definition.originalRequestId && decoded.originalRequestDigest == scanner.definition.definitionDigest &&
                decoded.originalOperationId == null && decoded.originalActorId == null && decoded.resources.isEmpty() &&
                receipt.digest == scanner.firstChild.receiptDigest && commitment.digest == scanner.firstChild.historyDigest)
            scanner.firstEventDigest = commitment.digest
            if (scanner.session.hasChronologicalAccountImageTraversal) {
                val seed = requireNotNull(accountCandidate)
                historyShapeV2(accountCandidateBinding == ProtectedLocalBinding(
                    ProtectedLocalRecordKey.Account(scanner.scope, scanner.coordinates.firstActorId), Revision(0)) &&
                    accountCandidateDigest == receipt.core.seeds.account)
                if (!scanner.pendingOriginalRecovery) scanner.authenticationReplay = RuntimeOriginalAuthenticationReplay.fromNativeAdmissionSeed(scanner.original,
                    seed, scanner.censusOriginalAccountDigest, scanner.censusOriginalPolicy, scanner.censusOriginalAdmission,
                    scanner.censusOriginalConfiguration, scanner.censusOriginalAccountThrottle, scanner.censusOriginalDeviceThrottle)
                foundingRecipientOrigin = scanner.authenticationReplay
            } else if (!scanner.pendingOriginalRecovery) {
                scanner.authenticationReplay = RuntimeOriginalAuthenticationReplay.fromCensus(scanner.original,
                    scanner.censusOriginalAccount, scanner.censusOriginalPolicy, scanner.censusOriginalAdmission,
                    scanner.censusOriginalConfiguration, scanner.censusOriginalAccountThrottle, scanner.censusOriginalDeviceThrottle)
            }
        } else {
            val throttle = scanner.boundThrottle(header, capsule, decoded)
            val authentication = scanner.boundAuthentication(header, capsule, decoded)
            val sessionRevocation = scanner.boundSessionRevocation(header, capsule, decoded)
            val employeePolicyUpdate = scanner.boundEmployeePolicyUpdate(header, capsule, decoded)
            val administrationCancellation = scanner.boundAdministrationCancellation(header, capsule, decoded)
            val deviceRevocation = scanner.boundDeviceRevocation(header, capsule, decoded)
            val additionalDeviceRevocation = scanner.boundAdditionalDeviceRevocation(header, capsule, decoded)
            val employeeEnrollment = scanner.employees.enrollment(header, commitment.digest, capsule, decoded,
                employeeEnrollmentMutations, requireNotNull(scanner.previousEvent), requireNotNull(scanner.previousEventDigest))
            val employeePolicyActivation = scanner.policies.event(header, commitment.digest, capsule, decoded,
                employeePolicyActivationMutations, requireNotNull(scanner.previousEvent), requireNotNull(scanner.previousEventDigest))
            val deviceAdmission = scanner.deviceAdmissions.event(header, commitment.digest, capsule, decoded,
                deviceAdmissionMutations, requireNotNull(scanner.previousEvent), requireNotNull(scanner.previousEventDigest))
            historyShapeV2(deviceAdmission == null || !employeeEnrollment && employeePolicyActivation == null)
            historyShapeV2(protectedDecision == null || approvalIssuance != null || approvalRetirement != null || approvedCommand != null ||
                serialPublication != null || administrationCancellation != null || deviceRevocation != null || additionalDeviceRevocation != null ||
                (sessionRevocation != null || employeePolicyUpdate != null || delegatedCreation != null || creationCancellation != null) && header.purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION)
            if (throttle != null || authentication != null || sessionRevocation != null || employeePolicyUpdate != null || administrationCancellation != null ||
                deviceRevocation != null || additionalDeviceRevocation != null || employeeEnrollment || employeePolicyActivation != null || deviceAdmission != null || approvalIssuance != null ||
                approvalRetirement != null || serialPublication != null || delegatedCreation != null || creationCancellation != null) {
                val previous = requireNotNull(scanner.previousEvent)
                historyShapeV2(header.commandEpoch == previous.commandEpoch && header.commandSequence == previous.commandSequence &&
                    header.commandDigest == previous.commandDigest && header.roleCommitment == previous.roleCommitment &&
                    header.recoveryCommitment == previous.recoveryCommitment)
            }
            if (creationCancellation != null) {
                historyShapeV2(delegatedCreation == null && throttle == null && authentication == null && sessionRevocation == null &&
                    administrationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                    !employeeEnrollment && employeePolicyActivation == null && deviceAdmission == null &&
                    approvalIssuance == null && approvalRetirement == null && serialPublication == null && approvedCommand == null)
                historyShapeV2(header.changeCount == RuntimeEmployeeCreationCancellationEvidenceV1.MAX_IMAGES &&
                    authorizationMutations.size == header.changeCount)
                scanner.requireAdministrationCancellationMutation(authorizationMutations.single(), creationCancellation.images.single())
                protectedDecision?.let { historyShapeV2(it.declaration == creationCancellation.protectedFinalDeclaration()) }
                val joined = protectedDecision != null && scanner.employees.employeeCreationCancellation(
                    creationCancellation, protectedDecision, scanner.authenticationReplay)
                if (!joined) scanner.holdUnjoinedAuthorization()
                else if (creationCancellation.authorization.actorId == scanner.coordinates.firstActorId) {
                    scanner.originalEmployeeCreationCancellationEvents = scanner.addCount(scanner.originalEmployeeCreationCancellationEvents)
                    scanner.originalEmployeeCreationCancellationMutations = historyAddV2(scanner.originalEmployeeCreationCancellationMutations,
                        creationCancellation.images.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                }
            } else if (delegatedCreation != null) {
                historyShapeV2(throttle == null && authentication == null && sessionRevocation == null &&
                    administrationCancellation == null && deviceRevocation == null && additionalDeviceRevocation == null &&
                    !employeeEnrollment && employeePolicyActivation == null && deviceAdmission == null &&
                    approvalIssuance == null && approvalRetirement == null && serialPublication == null && approvedCommand == null)
                val created = scanner.employees.creationSeed(header, commitment.digest, requireNotNull(scanner.previousEvent),
                    requireNotNull(scanner.previousEventDigest), delegatedCreation, creationImages, protectedDecision, scanner.authenticationReplay)
                recipientEnrollment = created
                if (!created) scanner.holdUnjoinedAuthorization()
            } else if (serialPublication != null) {
                val joined = protectedDecision != null && scanner.serialPublications.event(header, commitment.digest,
                    serialPublication, serialPublicationMutations, protectedDecision, scanner.authenticationReplay, scanner.employees)
                if (!joined) scanner.holdUnjoinedAuthorization()
            } else if (approvalRetirement != null) {
                val joined = protectedDecision != null && scanner.approvals.retirement(header, commitment.digest,
                    approvalRetirement, approvalRetirementMutations, protectedDecision, scanner.authenticationReplay, scanner.employees)
                if (!joined) scanner.holdUnjoinedAuthorization()
            } else if (approvalIssuance != null) {
                val joined = protectedDecision != null && scanner.approvals.issuance(header, commitment.digest,
                    approvalIssuance, approvalIssuanceMutations, protectedDecision, scanner.authenticationReplay, scanner.employees)
                if (!joined) scanner.holdUnjoinedAuthorization()
                else if (scanner.isOriginalThrottle(approvalIssuance.throttle))
                    scanner.originalThrottleMutations = historyAddV2(scanner.originalThrottleMutations,
                        approvalIssuance.throttle.changed().size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
            } else if (employeeEnrollment) {
                historyShapeV2(decoded.originalActorId == null && decoded.originalOperationId == null && decoded.resources.isEmpty())
                recipientEnrollment = true
            } else if (deviceAdmission != null) {
                if (!scanner.employees.deviceAdmission(deviceAdmission, scanner.authenticationReplay)) scanner.holdUnjoinedAuthorization()
                else scanner.deviceAdmissions.reduced(deviceAdmission)
            } else if (employeePolicyActivation != null) {
                val targetOwner = scanner.employees.policyActivation(employeePolicyActivation, scanner.authenticationReplay)
                if (targetOwner == null) scanner.holdUnjoinedAuthorization()
                else {
                    scanner.policies.reduced(employeePolicyActivation, targetOwner)
                    if (targetOwner == RuntimeEmployeePolicyActivationTargetOwner.ORIGINAL) {
                        scanner.originalPolicyActivationEvents = scanner.addCount(scanner.originalPolicyActivationEvents)
                        scanner.originalPolicyActivationMutations = historyAddV2(scanner.originalPolicyActivationMutations,
                            employeePolicyActivation.evidence.images.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    }
                    changedRecipientPolicies = setOf(employeePolicyActivation.requested.request.targetId)
                }
            } else if (additionalDeviceRevocation != null) {
                historyShapeV2(authorizationMutations.size == header.changeCount)
                val previousEmployeeMutations = scanner.employees.deviceRevocationMutations
                val joined = scanner.deviceAdmissions.withdrawalEvent(header, commitment.digest, capsule, decoded,
                    additionalDeviceRevocation, authorizationMutations, protectedDecision, scanner.employees, scanner.authenticationReplay)
                if (!joined) scanner.holdUnjoinedAuthorization()
                else {
                    val employeeMutations = scanner.employees.deviceRevocationMutations - previousEmployeeMutations
                    scanner.deviceRevocationEvents = scanner.addCount(scanner.deviceRevocationEvents)
                    scanner.originalDeviceRevocationMutations = historyAddV2(scanner.originalDeviceRevocationMutations,
                        additionalDeviceRevocation.images.size.toLong() - 1L - employeeMutations,
                        RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    changedRecipientActors = additionalDeviceRevocation.images.filter { it.table == RuntimeHistoryTableV2.ACCOUNT }
                        .map { it.recordId }.toSet()
                }
            } else if (deviceRevocation != null) {
                historyShapeV2(authorizationMutations.size == header.changeCount && scanner.deviceRevocationEvent == null)
                for ((index, image) in deviceRevocation.images.withIndex())
                    scanner.requireDeviceRevocationMutation(authorizationMutations[index], deviceRevocation, image, index)
                scanner.deviceRevocationEvent = DeviceRevocationEvent(header, commitment.digest, deviceRevocation, authorizationMutations)
                protectedDecision?.let { historyShapeV2(it.declaration == deviceRevocation.protectedFinalDeclaration()) }
                val previousEmployeeMutations = scanner.employees.deviceRevocationMutations
                val joined = protectedDecision != null && scanner.employees.deviceRevocation(deviceRevocation, protectedDecision, scanner.authenticationReplay)
                if (!joined) scanner.holdUnjoinedAuthorization()
                else {
                    val employeeMutations = scanner.employees.deviceRevocationMutations - previousEmployeeMutations
                    scanner.deviceRevocationEvents = scanner.addCount(scanner.deviceRevocationEvents)
                    scanner.originalDeviceRevocationMutations = historyAddV2(scanner.originalDeviceRevocationMutations,
                        deviceRevocation.images.size.toLong() - employeeMutations, RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    changedRecipientActors = deviceRevocation.images.filter { it.table == RuntimeHistoryTableV2.ACCOUNT }
                        .map { it.recordId }.toSet()
                }
            } else if (administrationCancellation != null) {
                historyShapeV2(header.changeCount == RuntimeAdministrationCancellationEvidenceV1.MAX_IMAGES &&
                    authorizationMutations.size == header.changeCount)
                scanner.requireAdministrationCancellationMutation(authorizationMutations.single(), administrationCancellation.images.single())
                protectedDecision?.let { historyShapeV2(it.declaration == administrationCancellation.protectedFinalDeclaration()) }
                val joined = protectedDecision != null && scanner.employees.administrationCancellation(
                    administrationCancellation, protectedDecision, scanner.authenticationReplay)
                if (!joined) scanner.holdUnjoinedAuthorization()
                else if (administrationCancellation.authorization.actorId == scanner.coordinates.firstActorId) {
                    scanner.originalAdministrationCancellationEvents = scanner.addCount(scanner.originalAdministrationCancellationEvents)
                    scanner.originalAdministrationCancellationMutations = historyAddV2(scanner.originalAdministrationCancellationMutations,
                        administrationCancellation.images.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                }
            } else if (employeePolicyUpdate != null) {
                historyShapeV2(header.changeCount == employeePolicyUpdate.images.size &&
                    authorizationMutations.size == header.changeCount &&
                    scanner.branchPolicyUpdateEvents[header.sequence] == null)
                for ((index, image) in employeePolicyUpdate.images.withIndex()) {
                    scanner.requireEmployeePolicyUpdateMutation(authorizationMutations[index], employeePolicyUpdate, image, index)
                }
                protectedDecision?.let { historyShapeV2(it.declaration == employeePolicyUpdate.protectedFinalDeclaration()) }
                val targetOwner = if (protectedDecision != null) {
                    scanner.employees.employeePolicyUpdate(employeePolicyUpdate, protectedDecision, scanner.authenticationReplay)
                } else null
                if (targetOwner == null) scanner.holdUnjoinedAuthorization()
                else {
                    val copiedVersions = authorizationMutations.map { it.copy(key = it.key.copyOf()) }
                    scanner.branchPolicyUpdateEvents[header.sequence] = BranchPolicyUpdateEvent(
                        header, commitment.digest, employeePolicyUpdate, copiedVersions, targetOwner,
                    )
                    if (targetOwner == RuntimeEmployeePolicyActivationTargetOwner.ORIGINAL) {
                        scanner.originalBranchPolicyUpdateEvents = scanner.addCount(scanner.originalBranchPolicyUpdateEvents)
                        scanner.originalBranchPolicyUpdateMutations = historyAddV2(
                            scanner.originalBranchPolicyUpdateMutations,
                            employeePolicyUpdate.images.size.toLong(),
                            RuntimeHistoryProfileV2.MAX_MUTATIONS,
                        )
                    }
                    changedRecipientPolicies = setOf(employeePolicyUpdate.target.targetId)
                }
            } else if (sessionRevocation != null) {
                historyShapeV2(header.changeCount == RuntimeSessionRevocationHistoryEvidence.MAX_IMAGES &&
                    authorizationMutations.size == header.changeCount)
                for ((index, image) in sessionRevocation.images.withIndex()) {
                    scanner.requireSessionRevocationMutation(authorizationMutations[index], image, index)
                    if (sessionRevocation.retained != null || sessionRevocation.disable != null || sessionRevocation.reset != null || sessionRevocation.reactivation != null || sessionRevocation.activation != null || sessionRevocation.credentialFreeDisable != null)
                        requireAccountAdministrationPredecessor(authorizationMutations[index], sessionRevocation.command.expectedRevision, index)
                }
                protectedDecision?.let { historyShapeV2(it.declaration == sessionRevocation.protectedFinalDeclaration()) }
                val replay = scanner.authenticationReplay
                val selfRevocation = sessionRevocation.self
                val retainedRevocation = sessionRevocation.retained
                val accountDisable = sessionRevocation.disable
                val credentialFreeAccountDisable = sessionRevocation.credentialFreeDisable
                val credentialReset = sessionRevocation.reset
                val accountActivation = sessionRevocation.activation
                val accountReactivation = sessionRevocation.reactivation
                if (credentialReset != null && scanner.session.hasChronologicalAccountImageTraversal) {
                    historyShapeV2(accountCandidate != null && credentialReset.images[0].matches(requireNotNull(accountCandidateBinding)) &&
                        accountCandidateDigest == credentialReset.images[0].plaintextDigest)
                }
                if (accountActivation != null && scanner.session.hasChronologicalAccountImageTraversal) {
                    historyShapeV2(accountCandidate != null && accountActivation.images[0].matches(requireNotNull(accountCandidateBinding)) &&
                        accountCandidateDigest == accountActivation.images[0].plaintextDigest)
                }
                val targetOwner = when {
                    retainedRevocation != null && protectedDecision != null ->
                        scanner.employees.retainedSessionRevocation(retainedRevocation, protectedDecision, replay)
                    accountReactivation != null && protectedDecision != null ->
                        scanner.employees.accountReactivation(accountReactivation, protectedDecision, replay)
                    accountDisable != null && protectedDecision != null ->
                        scanner.employees.accountDisable(accountDisable, protectedDecision, replay)
                    credentialFreeAccountDisable != null && protectedDecision != null ->
                        scanner.employees.credentialFreeAccountDisable(credentialFreeAccountDisable, protectedDecision, replay)
                    accountActivation != null && protectedDecision != null && scanner.session.hasChronologicalAccountImageTraversal ->
                        scanner.employees.accountActivation(accountActivation, protectedDecision, replay, requireNotNull(accountCandidate))
                    credentialReset != null && protectedDecision != null && scanner.session.hasChronologicalAccountImageTraversal ->
                        scanner.employees.credentialReset(credentialReset, protectedDecision, replay, requireNotNull(accountCandidate))
                    else -> null
                }
                val originalJoined = if (selfRevocation == null)
                    targetOwner == RuntimeRetainedSessionRevocationTargetOwner.ORIGINAL
                else scanner.isOriginalSessionRevocation(selfRevocation) && replay != null &&
                    replay.selfSessionRevocation(selfRevocation, protectedDecision)
                val employeeJoined = if (selfRevocation == null)
                    targetOwner == RuntimeRetainedSessionRevocationTargetOwner.ENROLLED_EMPLOYEE
                else !originalJoined && scanner.employees.selfSessionRevocation(selfRevocation, protectedDecision)
                if (!originalJoined && !employeeJoined) scanner.holdUnjoinedAuthorization()
                else if (protectedDecision == null) {
                    scanner.holds += RuntimeHistoryReadHold.NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED
                    scanner.business?.abandonRecipientHistory()
                } else if (originalJoined) {
                    scanner.originalSessionRevocationEvents = scanner.addCount(scanner.originalSessionRevocationEvents)
                    scanner.originalSessionRevocationMutations = historyAddV2(scanner.originalSessionRevocationMutations,
                        sessionRevocation.images.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                }
                if (protectedDecision != null && (originalJoined || employeeJoined))
                    changedRecipientActors = sessionRevocation.images.filter { it.table == RuntimeHistoryTableV2.ACCOUNT }
                        .map { it.recordId }.toSet()
            } else if (authentication != null) {
                historyShapeV2(authentication.images.size == header.changeCount && authorizationMutations.size == header.changeCount)
                for ((index, expected) in authentication.images.withIndex()) {
                    val mutation = authorizationMutations[index]
                    val key = expected.key(scanner.scope)
                    try { historyShapeV2(mutation.ordinal == index && mutation.tableTag == expected.tableTag &&
                        mutation.key.contentEquals(key) && mutation.mutationKind == expected.mutation.tag &&
                        mutation.afterKind == (if (expected.table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag
                            else RuntimeHistoryAfterKindV2.IMAGE.tag) &&
                        (expected.mutation != RuntimeHistoryMutationKindV2.INSERT || mutation.version == 1L)) }
                    finally { key.fill(0) }
                }
                val replay = scanner.authenticationReplay
                val joined = if (scanner.isOriginalAuthentication(authentication, header.sequence) && replay != null) {
                    replay.authentication(authentication)
                    scanner.originalAuthenticationEvents = scanner.addCount(scanner.originalAuthenticationEvents)
                    scanner.originalAuthenticationMutations = historyAddV2(scanner.originalAuthenticationMutations,
                        authentication.images.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    true
                } else scanner.employees.authentication(authentication) ||
                    scanner.employees.additionalDeviceAuthentication(authentication, header.sequence)
                if (!joined) scanner.holdUnjoinedAuthorization()
                else authentication.throttle?.takeIf { it.deviceId != scanner.coordinates.deviceId }?.let {
                    if (!scanner.employees.ownsEnrollmentDeviceThrottle(it.actorId, it.deviceId,
                            it.dependencies.admission, header.sequence))
                        scanner.deviceAdmissions.authenticationThrottle(it, header.sequence)
                }
                if (scanner.business?.enabled == true)
                    changedRecipientActors = authentication.images.filter { it.table == RuntimeHistoryTableV2.ACCOUNT }
                        .map { it.recordId }.toSet()
            } else if (throttle != null) {
                val changed = throttle.changed()
                historyShapeV2(changed.size in 1..2 && authorizationMutations.size == changed.size && header.changeCount == changed.size)
                for ((index, state) in changed.withIndex()) {
                    val mutation = authorizationMutations[index]
                    val key = runtimeThrottleKey(state.key)
                    try { historyShapeV2(mutation.tableTag == RuntimeHistoryTableV2.THROTTLE.tag && mutation.ordinal == index &&
                        mutation.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag && mutation.key.contentEquals(key) &&
                        mutation.version == state.revision.value + 1 && mutation.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag) }
                    finally { key.fill(0) }
                }
                val replay = scanner.authenticationReplay
                val joined = if (scanner.isOriginalAuthenticationThrottle(throttle, header.sequence) && replay != null) {
                    replay.throttle(throttle)
                    scanner.originalThrottleEvents = scanner.addCount(scanner.originalThrottleEvents)
                    scanner.originalThrottleMutations = historyAddV2(scanner.originalThrottleMutations, changed.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    true
                } else scanner.employees.throttle(throttle) || scanner.employees.additionalDeviceThrottle(throttle, header.sequence)
                if (!joined) scanner.holdUnjoinedAuthorization()
                else if (throttle.deviceId != scanner.coordinates.deviceId &&
                    !scanner.employees.ownsEnrollmentDeviceThrottle(throttle.actorId, throttle.deviceId,
                        throttle.dependencies.admission, header.sequence))
                    scanner.deviceAdmissions.authenticationThrottle(throttle, header.sequence)
            } else if (approvedCommand != null) {
                val proof = protectedDecision?.let { scanner.approvals.command(header, commitment.digest,
                    approvedCommand, businessMutations, it, scanner.authenticationReplay, scanner.employees) }
                val captured = proof != null && scanner.business?.takeIf { it.enabled }?.captureApproved(
                    proof, decoded, capsule.dependencies, businessMutations) == true
                if (!captured) scanner.holdUnjoinedAuthorization()
                else {
                    val previous = requireNotNull(scanner.previousEvent)
                    historyShapeV2(header.commandEpoch == previous.commandEpoch && header.commandSequence == previous.commandSequence + 1 &&
                        header.roleCommitment == previous.roleCommitment && header.recoveryCommitment == previous.recoveryCommitment)
                    if (checkNotNull(proof).requesterIsOriginal) {
                        scanner.originalApprovedBusinessEvents = scanner.addCount(scanner.originalApprovedBusinessEvents)
                        scanner.originalApprovedBusinessMutations = historyAddV2(scanner.originalApprovedBusinessMutations,
                            header.changeCount.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    } else {
                        scanner.employeeApprovedBusinessEvents = scanner.addCount(scanner.employeeApprovedBusinessEvents)
                        scanner.employeeApprovedBusinessMutations = historyAddV2(scanner.employeeApprovedBusinessMutations,
                            header.changeCount.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    }
                }
            } else if (header.purpose == RuntimeWritePurposeV2.ROLE_TRANSITION) {
                val evidence = masterLifecycle ?: runtimeHistoryMalformed()
                historyShapeV2(header.changeCount == 1 && authorizationMutations.size == 1 &&
                    authorizationMutations[0].tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag &&
                    authorizationMutations[0].mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                    decoded.originalActorId == evidence.actorId && decoded.originalOperationId == null &&
                    decoded.originalRequestId == evidence.eventId &&
                    decoded.originalRequestDigest == evidence.requestDigest &&
                    decoded.resources.isEmpty() && evidence.scope == scanner.scope &&
                    evidence.installationId == scanner.coordinates.installationId &&
                    evidence.coordinatesDigest == lifecycleCoordinatesDigest(scanner.coordinates))
                val lifecycleEvent = evidence.event()
                val audit = checkNotNull(lifecycleEvent.lifecycle)
                val authorized = if (evidence.actorId == scanner.coordinates.firstActorId)
                    scanner.authenticationReplay?.lifecycle(lifecycleEvent, audit) == true
                else scanner.employees.lifecycle(lifecycleEvent, audit)
                historyShapeV2(authorized)
                scanner.masterLifecycleEvidence[header.sequence] = evidence
            } else {
                deferredJoin = finishCommandEvent(commitment.digest, decoded, coldOrdinary, coldNativeOriginal, coldPaymentRejection)
            }
            if (header.purpose in setOf(RuntimeWritePurposeV2.COMMAND_APPLY, RuntimeWritePurposeV2.COMMAND_REJECT))
                historyShapeV2(decoded.originalOperationId != null && decoded.originalActorId != null)
        }
        scanner.native.pending?.takeIf { it.child.historySequence == header.sequence }?.let { pending ->
            historyShapeV2(pending.child.historyDigest == commitment.digest)
            val expected = SelfOwnedNativeHistoryWireV2.encodeIntent(pending.originalIntent)
            try { historyShapeV2(expected.contentEquals(capsule.intent)) } finally { expected.fill(0) }
        }
        val join = scanner.business
        if (join?.enabled == true) {
            foundingRecipientOrigin?.let { join.captureFoundingRecipientOrigin(header, commitment.digest, it) }
            if (recipientEnrollment) scanner.employees.captureRecipientEnrollment(join, header, commitment.digest)
            scanner.captureRecipientAccounts(header, changedRecipientActors)
            for (actor in changedRecipientPolicies) {
                if (actor == scanner.coordinates.firstActorId)
                    join.captureRecipientPolicyAfter(header, scanner.authenticationReplay ?: runtimeHistoryMalformed())
                else scanner.employees.captureRecipientPolicyAfter(join, header, actor)
            }
        }
        if (scanner.sourceAnchors != null && header.commandEpoch == scanner.native.parent?.commandEpoch &&
            (header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT)) {
            scanner.sourceAnchors.remember(NativeHistoryRecordedHeadV2(header.sequence, commitment.digest, header.installationGenesisDigest,
                header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment))
        }
        scanner.previousEvent = header; scanner.previousEventDigest = commitment.digest
        scanner.eventCount = scanner.addCount(scanner.eventCount)
        return deferredJoin
    }

    private fun finishCommandEvent(
        eventDigest: PayloadDigest,
        decoded: NativeHistoryOriginalIntentV2,
        coldOrdinary: RuntimeCommandAuthorizationEvidenceV1?,
        coldNativeOriginal: RuntimeNativeOriginalImportEvidenceV1?,
        coldPaymentRejection: RuntimeCommandAuthorizationEvidenceV1?,
    ): PendingColdCommandJoin? {
        val command = if (RuntimeCommandAuthorizationEvidenceCodec.hasProfile(capsule.facts)) {
            val decodedCommand = coldOrdinary ?: coldPaymentRejection ?: RuntimeCommandAuthorizationEvidenceCodec.decode(capsule.facts)
            if (scanner.earlierTarget?.header?.sequence == header.sequence)
                scanner.earlierTarget.select(header, eventDigest, decodedCommand) else decodedCommand
        } else null
        val nativeOriginal = if (RuntimeNativeOriginalImportEvidenceCodec.hasProfile(capsule.facts)) {
            val decodedOriginal = coldNativeOriginal ?: RuntimeNativeOriginalImportEvidenceCodec.decode(capsule.facts)
            if (scanner.earlierTarget?.header?.sequence == header.sequence)
                scanner.earlierTarget.selectNative(header, eventDigest, decodedOriginal) else decodedOriginal
        } else null
        val replay = scanner.authenticationReplay
        val join = scanner.business
        var employeeCommand: RuntimeEmployeeCommandHistoryAuthorization? = null
        var capturedRejection: RuntimeCapturedRejection? = null
        var employeeSupervisorReviewAttempted = false
        var employeeNativeOriginal = false
        val observePrior = !scanner.chronologicalWarmup && scanner.earlierTarget != null && header.sequence < scanner.earlierTarget.header.sequence &&
            header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            (command != null && nativeOriginal == null && command.actionApprovalId == null ||
                command == null && nativeOriginal != null)
        val captured = if (join == null || !join.enabled) false else if (observePrior) {
            val target = checkNotNull(scanner.earlierTarget)
            if (nativeOriginal != null)
                join.observeEarlierColdNativeOriginal(target, header, nativeOriginal, decoded,
                    capsule.dependencies, businessMutations)
            else {
                val priorCommand = checkNotNull(command)
                join.hasUnprotectedColdOrdinaryMutations(header, priorCommand, businessMutations) &&
                    (if (priorCommand.authorization.actorId == scanner.coordinates.firstActorId)
                        replay != null && replay.command(priorCommand)
                    else if (target.evidence != null) scanner.employees.observeEarlierOrdinaryCommand(priorCommand, header)
                    else scanner.employees.observeEarlierNativeOriginalPrefixCommand(priorCommand, header,
                        target.header, target.eventDigest, checkNotNull(target.nativeOriginal)))
            }
        } else if (nativeOriginal != null) {
            historyShapeV2(command == null)
            if (nativeOriginal.producer.originalActorId == scanner.coordinates.firstActorId)
                join.captureNative(header, eventDigest, nativeOriginal, decoded, capsule.dependencies, businessMutations)
            else join.captureEmployeeNative(header, eventDigest, nativeOriginal, decoded, capsule.dependencies, businessMutations)
                .also { employeeNativeOriginal = it }
        } else if (command == null) false else if (header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT) {
            val candidate = RuntimeCapturedRejection.matchFoundingCandidate(header, command, capsule.dependencies)
            if (candidate == null) false else {
                val family = candidate.family
                val selected: RuntimeCapturedRejection? = when {
                    family == RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW &&
                        command.authorization.actorId == scanner.coordinates.firstActorId &&
                        command.authorization.deviceId != scanner.coordinates.deviceId ->
                        replay?.additionalDeviceSupervisorReview(command, header, eventDigest, scanner.session)?.let {
                            RuntimeCapturedRejection.SupervisorReview(it.profile, foundingAdditionalProof = it)
                        }
                    family == RuntimeHistoryRejectionFamily.FOOD_PAYMENT -> {
                        val target = if (scanner.chronologicalWarmup) null else scanner.earlierTarget
                        if (target != null && (header.sequence >= target.header.sequence ||
                                header.commandSequence >= target.header.commandSequence)) null
                        else if (command.authorization.actorId == scanner.coordinates.firstActorId) {
                            val ok = replay != null && when {
                                target == null -> replay.command(command)
                                target.evidence != null -> scanner.employees.foodPaymentRejectionEarlierOrdinaryFoundingPrefix(replay, command, header)
                                else -> scanner.employees.foodPaymentRejectionEarlierNativeOriginalFoundingPrefix(replay, command, header,
                                    target.header, target.eventDigest, checkNotNull(target.nativeOriginal))
                            }
                            if (ok) candidate else null
                        } else {
                            if (target == null || target.evidence != null)
                                scanner.employees.rejectionAuthorization(family, command, header, eventDigest)
                            else scanner.employees.foodPaymentRejectionEarlierNativeOriginalPrefix(command, header, eventDigest,
                                target.header, target.eventDigest, checkNotNull(target.nativeOriginal))
                                ?.let { RuntimeCapturedRejection.FoodPayment(it.profile, it) }
                        }
                    }
                    command.authorization.actorId == scanner.coordinates.firstActorId ->
                        if (replay != null && replay.command(command)) candidate else null
                    else -> scanner.employees.rejectionAuthorization(family, command, header, eventDigest).also {
                        if (family == RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW && it != null)
                            employeeSupervisorReviewAttempted = true
                    }
                }
                if (selected != null && join.captureRejection(header, eventDigest, command, selected,
                        decoded, capsule.dependencies, businessMutations)) {
                    capturedRejection = selected
                    true
                } else false
            }
        } else if (command.authorization.actorId == scanner.coordinates.firstActorId)
            replay != null && (if (scanner.chronologicalWarmup || scanner.earlierTarget?.evidence == null) replay.command(command) else
                scanner.employees.commandEarlierOrdinaryFoundingTarget(replay, header, eventDigest, command)) &&
                join.capture(header, eventDigest, command, decoded, capsule.dependencies, businessMutations)
        else {
            employeeCommand = scanner.employees.command(command, header, eventDigest)
            employeeCommand?.let { join.captureEmployee(header, eventDigest, it, decoded, capsule.dependencies, businessMutations) } == true
        }
        if (captured) {
            val previous = requireNotNull(scanner.previousEvent)
            historyShapeV2(header.commandEpoch == previous.commandEpoch && header.commandSequence == previous.commandSequence + 1 &&
                header.roleCommitment == previous.roleCommitment && header.recoveryCommitment == previous.recoveryCommitment)
            if (!observePrior) {
                val rejection = capturedRejection
                when {
                    rejection != null && rejection.hasFoundingAdditionalProof ->
                        scanner.rejections.recordFoundingAdditional(rejection.family, header.changeCount.toLong())
                    rejection != null && rejection.hasEmployeeProof ->
                        scanner.rejections.recordEmployee(rejection.family, header.changeCount.toLong())
                    rejection != null ->
                        scanner.rejections.recordOriginal(rejection.family, header.changeCount.toLong())
                    employeeCommand != null -> {
                        scanner.employeeBusinessEvents = scanner.addCount(scanner.employeeBusinessEvents)
                        scanner.employeeBusinessMutations = historyAddV2(scanner.employeeBusinessMutations, header.changeCount.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    }
                    employeeNativeOriginal -> {
                        scanner.employeeNativeOriginalEvents = scanner.addCount(scanner.employeeNativeOriginalEvents)
                        scanner.employeeNativeOriginalMutations = historyAddV2(scanner.employeeNativeOriginalMutations, header.changeCount.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    }
                    else -> {
                        historyShapeV2(header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY)
                        scanner.originalBusinessEvents = scanner.addCount(scanner.originalBusinessEvents)
                        scanner.originalBusinessMutations = historyAddV2(scanner.originalBusinessMutations, header.changeCount.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
                    }
                }
            }
            if (scanner.cold != null && !observePrior) {
                val clearNative = nativeOriginal != null && nativeOriginal === decodedColdNativeOriginal
                if (clearNative) decodedColdNativeOriginal = null
                val isFounding = (command?.authorization?.actorId ?: nativeOriginal?.producer?.originalActorId) == scanner.coordinates.firstActorId &&
                    employeeCommand == null && !employeeNativeOriginal &&
                    (command == null || command.actionApprovalId == null) &&
                    capturedRejection?.hasFoundingAdditionalProof != true
                return PendingColdCommandJoin(header, command, nativeOriginal, clearNative, isFounding)
            }
            return null
        }
        if (!scanner.commandCaptureRefusalReported && runtimeHistoryCaptureDiagnosticsEnabled()) {
            scanner.commandCaptureRefusalReported = true
            try {
                val key = command?.let { CommandKey(it.commandName, it.commandVersion) }
                    ?: nativeOriginal?.producer?.command
                val branch = when {
                    join == null || !join.enabled -> RuntimeHistoryCommandCaptureBranch.NO_ACTIVE_JOIN
                    observePrior && nativeOriginal != null -> RuntimeHistoryCommandCaptureBranch.EARLIER_NATIVE
                    observePrior -> RuntimeHistoryCommandCaptureBranch.EARLIER_ORDINARY
                    nativeOriginal != null -> RuntimeHistoryCommandCaptureBranch.NATIVE_ORIGINAL
                    command == null -> RuntimeHistoryCommandCaptureBranch.UNKNOWN_EVIDENCE
                    header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT -> RuntimeHistoryCommandCaptureBranch.REJECTION_PROFILE
                    command.authorization.actorId == scanner.coordinates.firstActorId -> RuntimeHistoryCommandCaptureBranch.FOUNDING_ORDINARY
                    else -> RuntimeHistoryCommandCaptureBranch.EMPLOYEE_ORDINARY
                }
                reportRuntimeHistoryCommandCaptureRefusal(key?.takeIf { it in scanner.producer?.commands.orEmpty() },
                    header.purpose, branch,
                    (command?.authorization?.actorId ?: nativeOriginal?.producer?.originalActorId) == scanner.coordinates.firstActorId,
                    command?.authorization?.deviceId?.let { it == scanner.coordinates.deviceId },
                    employeeCommand != null, employeeSupervisorReviewAttempted)
            } catch (_: Throwable) { /* Fixed observations cannot skip mandatory denial. */ }
        }
        scanner.holdUnjoinedAuthorization()
        return null
    }

    fun clear() {
        if (cleared) return
        cleared = true
        row.header.fill(0); capsule.clear()
        decodedColdNativeOriginal?.canonicalRequirement?.bytes()?.fill(0)
        decodedColdNativeOriginal?.certificate?.bytes()?.fill(0)
        decodedColdNativeOriginal = null
        eventImageVersion?.key?.fill(0); eventImageVersion = null; eventImageBinding = null; retainedSeedEnd = null
        creationImages?.clear()
        accountCandidate = null; accountCandidateBinding = null; accountCandidateDigest = null
        authorizationMutations.forEach { it.key.fill(0) }; authorizationMutations.clear()
        businessMutations.forEach { it.key.fill(0) }; businessMutations.clear()
        employeeEnrollmentMutations.forEach { it.key.fill(0) }; employeeEnrollmentMutations.clear(); stream.clear()
        employeePolicyActivationMutations.forEach { it.key.fill(0) }; employeePolicyActivationMutations.clear()
        deviceAdmissionMutations.forEach { it.key.fill(0) }; deviceAdmissionMutations.clear()
        approvalIssuanceMutations.forEach { it.key.fill(0) }; approvalIssuanceMutations.clear()
        approvalRetirementMutations.forEach { it.key.fill(0) }; approvalRetirementMutations.clear()
        serialPublicationMutations.forEach { it.key.fill(0) }; serialPublicationMutations.clear()
        val releaseBytes = workspaceBytes - retainedByScannerBytes
        if (releaseBytes > 0L) scanner.coldScanMemory?.memory?.release(releaseBytes)
    }
}

/** Consume one whole original at its genuine chronological authorization cut.
 * The independent COMMANDS traversal still runs later; no joined marker replaces it. */
internal suspend fun RuntimeHistoryScanner.joinColdCommand(
    header: RuntimeHistoryEventHeaderV2,
    evidence: RuntimeCommandAuthorizationEvidenceV1?,
    nativeOriginal: RuntimeNativeOriginalImportEvidenceV1?,
) {
    val replay = checkNotNull(cold)
    val join = checkNotNull(business)
    val paymentRejection = evidence?.let { value ->
        RuntimeHistoricalFoodPaymentRejectionProfile.fromEvidence(value)?.matches(header, value)
    } == true
    val target = earlierTarget
    val priorWarmup = chronologicalWarmup && target != null && header.sequence < target.header.sequence
    val priorPaymentRejection = !chronologicalWarmup && target != null && paymentRejection && nativeOriginal == null &&
        header.sequence < target.header.sequence && header.commandSequence < target.header.commandSequence
    historyShapeV2(join.enabled && (header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY ||
        paymentRejection && nativeOriginal == null) &&
        (evidence == null) != (nativeOriginal == null) &&
        (target == null || priorWarmup || (header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && target.header == header) ||
            priorPaymentRejection))
    val operationId = evidence?.operationId ?: checkNotNull(nativeOriginal).producer.operationId
    val (capture, outcome) = join.withPreparedColdCommand(operationId) { capture ->
        historyShapeV2(capture.header == header && capture.employee === evidence &&
            (capture.foodPaymentRejection != null) == paymentRejection &&
            (nativeOriginal == null || capture.nativeOriginal?.let { copied ->
                copied.scope == nativeOriginal.scope && copied.producer == nativeOriginal.producer &&
                    copied.canonicalRequirement == nativeOriginal.canonicalRequirement && copied.certificate == nativeOriginal.certificate &&
                    copied.provenance == nativeOriginal.provenance && copied.nativeRecordDigest == nativeOriginal.nativeRecordDigest &&
                    copied.capturedChanges == nativeOriginal.capturedChanges
            } == true))
        val outcome = replay.index.withIndependentCommand(header.sequence) { journal, operation ->
            if (target == null) join.joinWithOutcome(journal, operation)
            else if (priorWarmup) {
                historyShapeV2(earlierOriginal == null)
                val prior = join.joinForColdLoan(journal, operation)
                    ?: return@withIndependentCommand RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED
                withContext(NonCancellable) { join.closeColdLoan(prior) }
                RuntimeBusinessHistoryJoinOutcome.JOINED
            } else if (priorPaymentRejection) {
                historyShapeV2(earlierOriginal == null)
                val refusal = join.joinForColdLoan(journal, operation)
                    ?: return@withIndependentCommand RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED
                withContext(NonCancellable) {
                    join.closeColdLoan(refusal)
                    capture.employeeFoodPaymentRejection?.let { proof ->
                        employees.retireJoinedFoodPaymentRejection(proof, capture.header, capture.eventDigest, checkNotNull(evidence))
                    }
                    join.retireColdCommand(operationId)
                }
                RuntimeBusinessHistoryJoinOutcome.JOINED
            } else {
                historyShapeV2(earlierOriginal == null)
                if (join.joinForColdLoan(journal, operation)?.also { earlierOriginal = it } != null)
                    RuntimeBusinessHistoryJoinOutcome.JOINED
                else RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED
            }
        }
        capture to outcome
    }
    when (outcome) {
        RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED -> { holdUnjoinedAuthorization(); return }
        RuntimeBusinessHistoryJoinOutcome.UNQUALIFIED_FINITE_APPROVAL_ABSENT -> {
            historyShapeV2(target == null)
            holds += RuntimeHistoryReadHold.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE
            capture.employeeHistory?.let { proof ->
                employees.retireJoinedCommand(proof, capture.header, capture.eventDigest, checkNotNull(evidence))
            }
            join.retireUnqualifiedFiniteApprovalColdCommand(operationId)
            return
        }
        RuntimeBusinessHistoryJoinOutcome.JOINED -> Unit
    }
    if (target == null || priorWarmup) {
        capture.employeeFoodPaymentRejection?.let { proof ->
            employees.retireJoinedFoodPaymentRejection(proof, capture.header, capture.eventDigest, checkNotNull(evidence))
        }
        val retireEmployeeProof: (() -> Unit)? = capture.employeeHistory?.let { proof ->
            { employees.retireJoinedCommand(proof, capture.header, capture.eventDigest, checkNotNull(evidence)) }
        }
        val retained = join.retainCompletedRetailOriginal(
            operationId,
            checkNotNull(stockCodec),
            retireEmployeeProof,
            replayForRetained = if (priorWarmup && retireEmployeeProof == null) replay else null,
        )
        if (retained == null) {
            var retireFailure: Throwable? = null
            try { retireEmployeeProof?.invoke() } catch (caught: Throwable) { retireFailure = caught }
            try { join.retireColdCommand(operationId) } catch (caught: Throwable) {
                if (retireFailure == null) retireFailure = caught else if (retireFailure !== caught) retireFailure.addSuppressed(caught)
            }
            retireFailure?.let { throw it }
        } else if (priorWarmup) {
            checkNotNull(warmupReplay).retainCompletedRetailOriginal(retained, selfContained = retireEmployeeProof == null)
        } else {
            replay.retainCompletedRetailOriginal(retained)
        }
    }
}

/** Reuse the complete original census/seed/event interpreter up to exactly the
 * requested ordinary or closed native-original event. */
internal suspend fun RuntimeHistoryScanner.replayEarlierOrdinary(): RuntimeHistoryColdReplayLoan {
    val replay = checkNotNull(cold)
    val target = checkNotNull(earlierTarget)
    var rows: RuntimeHistoryColdTranscript.Cursor? = null
    var failure: Throwable? = null
    var transferred = false
    try {
        var cursor = replay.transcript.openCursor(afterLast = target.afterLast).also { rows = it }
        while (true) {
            val (pass, table) = expectedRoots[rootAt]
            val observed = if (pass == NativeHistoryReadPassV2.CENSUS)
                replay.census(checkNotNull(table)) else null
            if (observed != null) {
                val currentTable = checkNotNull(table)
                historyShapeV2(cursor.nextPosition == observed.first && censusRowId == null &&
                    expectedPlaintext == null && count(currentTable) == 0L)
                charge(observed.encodedBytes)
                censusBytes = historyAddV2(censusBytes, observed.encodedBytes, RuntimeHistoryProfileV2.MAX_DATASET_BYTES)
                census[currentTable.ordinal] = observed.rows
                if (currentTable == RuntimeHistoryTableV2.AGGREGATE) {
                    historyShapeV2(censusReceiptEvents == 0L)
                    censusReceiptEvents = observed.receiptEvents
                }
                cursor.close()
                cursor = replay.transcript.openCursor(observed.passEnd, target.afterLast).also { rows = it }
            }
            val item = cursor.next() ?: break
            consume(item)
        }
        historyShapeV2(holds.isEmpty() && expectedPlaintext == null && event == null &&
            previousEvent == target.header && previousEventDigest == target.eventDigest &&
            eventCount == target.header.sequence && expectedRoots[rootAt].first == NativeHistoryReadPassV2.EVENTS)
        val pending = checkNotNull(pendingEarlierTargetJoin)
        pendingEarlierTargetJoin = null
        cursor.close(); rows = null
        checkNotNull(coldScanMemory).retireTraversal()
        historyShapeV2(coldTranscript == null && receiptMembershipBuilder == null)
        val join = checkNotNull(business)
        val foundingOriginal = pending.foundingOriginal &&
            (target.evidence?.authorization?.deviceId == coordinates.deviceId || target.nativeOriginal != null)
        val expectRetainedTargetEmployeeProof = target.nativeOriginal == null &&
            target.evidence?.authorization?.actorId != coordinates.firstActorId &&
            target.evidence?.actionApprovalId == null
        if (chronologicalWarmup) {
            releaseChronologicalWarmupPrefixState(target)
        } else if (foundingOriginal) {
            settleEarlierAuthorization(target)
            clearMemory()
        } else if (expectRetainedTargetEmployeeProof) {
            releaseEarlierPrefixStateKeepingEmployeeProof()
        }
        try { joinColdCommand(pending.header, pending.evidence, pending.nativeOriginal) }
        finally { pending.clear() }
        historyShapeV2(holds.isEmpty())
        val command = checkNotNull(earlierOriginal)
        earlierOriginal = null
        join.requireActive(command)
        historyShapeV2(command.capture.header == target.header && command.capture.eventDigest == target.eventDigest &&
            command.capture.employee === target.evidence && command.capture.joined)
        historyShapeV2((command.capture.nativeOriginal == null) == (target.nativeOriginal == null))
        val capture = command.capture
        val confirmedFounding = capture.producer.originalActorId == coordinates.firstActorId &&
            capture.employeeHistory == null && capture.nativeEmployeeStart == null &&
            capture.approvalHistory == null && capture.foundingAdditionalSupervisorReview == null &&
            (target.evidence?.authorization?.deviceId == coordinates.deviceId || target.nativeOriginal != null)
        historyShapeV2(confirmedFounding == foundingOriginal)
        join.settleColdLoanDependencies(command)
        if (chronologicalWarmup) {
            checkNotNull(warmupReplay).closeLocalLoans()
            if (!expectRetainedTargetEmployeeProof) {
                employees.requireChronologicalWarmupSettled(target, expectRetainedTargetProof = false)
                clearMemory()
            } else {
                val employeeEntries = employees.requireChronologicalWarmupSettled(
                    target, expectRetainedTargetProof = true, clearPrefixCaches = true)
                releaseEarlierPrefixStateAfterEmployeeCheck(employeeEntries)
            }
        }
        return object : RuntimeHistoryColdReplayLoan {
            override val session: SelfOwnedNativeHistoryReadSession get() = this@replayEarlierOrdinary.session
            override val capture: RuntimeBusinessHistoryJoin.CommandCapture get() = command.capture
            override val original: RetainedOriginalV2 get() = command.original
            private var closed = false

            override suspend fun settleEarlierLoans() {
                historyShapeV2(!closed)
                join.settleColdLoanDependencies(command)
            }

            override fun retireSettled() {
                historyShapeV2(!closed)
                join.deactivateSettledColdLoan(command)
                closed = true
                var closeFailure: Throwable? = null
                try {
                    capture.employeeHistory?.let { proof ->
                        employees.retireJoinedCommand(proof, capture.header, capture.eventDigest, checkNotNull(target.evidence))
                    }
                    if (chronologicalWarmup) {
                        if (expectRetainedTargetEmployeeProof) {
                            employees.requireChronologicalWarmupSettled(target, expectRetainedTargetProof = false)
                        }
                    } else if (!foundingOriginal) {
                        settleEarlierAuthorization(target)
                    }
                    join.retireColdCommand(capture.producer.operationId)
                } catch (caught: Throwable) { closeFailure = caught; throw caught }
                finally {
                    try { try { join.clear() } finally { clearMemory() } }
                    catch (cleanup: Throwable) {
                        if (closeFailure == null) throw cleanup
                        if (closeFailure !== cleanup) closeFailure.addSuppressed(cleanup)
                    } finally { target.close() }
                }
            }

            override suspend fun close(): Unit = withContext(NonCancellable) {
                if (closed) return@withContext
                try {
                    settleEarlierLoans(); retireSettled()
                } catch (failure: Throwable) {
                    if (!closed) {
                        closed = true
                        try { clear() } catch (cleanup: Throwable) {
                            if (cleanup !== failure) failure.addSuppressed(cleanup)
                        } finally { target.close() }
                    }
                    throw failure
                }
            }
        }.also { transferred = true }
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally {
        withContext(NonCancellable) {
            try { rows?.close() } catch (cleanup: Throwable) {
                if (failure == null) failure = cleanup else if (failure !== cleanup) checkNotNull(failure).addSuppressed(cleanup)
            }
            if (!transferred) try { clear() } catch (cleanup: Throwable) {
                if (failure == null) failure = cleanup else if (failure !== cleanup) checkNotNull(failure).addSuppressed(cleanup)
            }
        }
        if (!transferred && failure != null) throw checkNotNull(failure)
    }
}

internal fun RuntimeHistoryScanner.settleEarlierAuthorization(target: RuntimeHistoryColdReplayTarget) {
    if (target.nativeOriginal == null) employees.requireEarlierOrdinaryCommandSettled()
    else employees.requireEarlierNativeOriginalPrefixSettled(target.header, target.eventDigest, target.nativeOriginal)
}

internal fun RuntimeHistoryScanner.boundEmployeeCreationCancellation(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeEmployeeCreationCancellationEvidenceV1? {
    if (!RuntimeEmployeeCreationCancellationWireV1.hasProfile(capsule.facts)) return null
    val evidence = RuntimeEmployeeCreationCancellationWireV1.decode(capsule.facts)
    val original = evidence.original()
    historyShapeV2(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
        header.changeCount == RuntimeEmployeeCreationCancellationEvidenceV1.MAX_IMAGES && original.scope == scope &&
        intent.originalRequestId == original.requestId && intent.originalRequestDigest == original.contentDigest &&
        intent.originalActorId == original.operatorId && intent.originalOperationId == null && intent.resources.isEmpty())
    val dependencies = RuntimeEmployeeCreationCancellationWireV1.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.boundDelegatedCreation(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeDelegatedEmployeeCreationEvidenceV1? {
    if (!RuntimeDelegatedEmployeeCreationWireV1.hasProfile(capsule.facts)) return null
    val evidence = RuntimeDelegatedEmployeeCreationWireV1.decode(capsule.facts)
    val original = evidence.original()
    historyShapeV2(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
        header.changeCount == evidence.images.size && original.scope == scope &&
        intent.originalRequestId == original.requestId && intent.originalRequestDigest == original.contentDigest &&
        intent.originalActorId == original.operatorId && intent.originalOperationId == null && intent.resources.isEmpty())
    val dependencies = RuntimeDelegatedEmployeeCreationWireV1.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.boundApprovalIssuance(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeActionApprovalIssuanceEvidenceV1? {
    if (!RuntimeActionApprovalEvidenceCodec.hasIssuanceProfile(capsule.facts)) return null
    val evidence = RuntimeActionApprovalEvidenceCodec.decodeIssuance(capsule.facts)
    historyShapeV2(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.APPROVAL_ISSUE &&
        header.changeCount == 4 && evidence.requestor.scope == scope &&
        intent.originalRequestId == evidence.approvalId && intent.originalActorId == evidence.requestor.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() &&
        intent.originalRequestDigest == evidence.value().issueRequestDigest)
    val dependencies = RuntimeActionApprovalEvidenceCodec.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.boundApprovalRetirement(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeActionApprovalRetirementEvidenceV1? {
    if (!RuntimeActionApprovalRetirementEvidenceCodec.hasProfile(capsule.facts)) return null
    val evidence = RuntimeActionApprovalRetirementEvidenceCodec.decode(capsule.facts)
    historyShapeV2(header.sequence > 2 && header.purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE && header.changeCount == 1 &&
        evidence.requestor.scope == scope && header.parentKind == 2 &&
        evidence.beforeHistorySequence == header.parentSequence && evidence.beforeHistoryDigest == header.parentDigest &&
        evidence.beforeCommandEpoch.value == header.commandEpoch && evidence.beforeCommandSequence.value == header.commandSequence &&
        evidence.beforeCommandDigest == header.commandDigest &&
        intent.originalRequestId == evidence.retirementId() && intent.originalActorId == evidence.requestor.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() &&
        intent.originalRequestDigest == runtimeApprovalDigest(evidence.value()))
    val dependencies = RuntimeActionApprovalRetirementEvidenceCodec.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.boundApprovedCommand(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeApprovedCommandEvidenceV1? {
    if (!RuntimeActionApprovalEvidenceCodec.hasCommandProfile(capsule.facts)) return null
    val evidence = RuntimeActionApprovalEvidenceCodec.decodeCommand(capsule.facts)
    val command = evidence.command()
    historyShapeV2(header.sequence > 1 && header.purpose in setOf(
        RuntimeWritePurposeV2.COMMAND_APPLY, RuntimeWritePurposeV2.COMMAND_REJECT) &&
        command.purposeTag == header.purpose.tag && command.capturedChanges == header.changeCount &&
        command.authorization.scope == scope && command.actionApprovalId != null &&
        intent.originalOperationId?.value == command.operationId.value && intent.originalRequestId.value == command.operationId.value &&
        intent.originalActorId == command.authorization.actorId && intent.originalRequestDigest == command.semanticDigest)
    return evidence
}

internal fun RuntimeHistoryScanner.boundSerialPublicationRequest(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeSerialPublicationRequestEvidenceV1? {
    if (!RuntimeSerialPublicationRequestEvidenceCodec.hasProfile(capsule.facts)) {
        historyShapeV2(header.purpose != RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST)
        return null
    }
    val evidence = RuntimeSerialPublicationRequestEvidenceCodec.decode(capsule.facts)
    val request = evidence.requestValue()
    historyShapeV2(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST &&
        header.changeCount == 1 && header.imageBytes == 0L && request.scope == scope &&
        request.originalAllocationDigest == allocation.digest && intent.originalRequestId == request.requestId &&
        intent.originalActorId == evidence.authorization.actorId && intent.originalOperationId == null && intent.resources.isEmpty() &&
        intent.originalRequestDigest == evidence.semanticDigest)
    val dependencies = RuntimeSerialPublicationRequestEvidenceCodec.dependencies(evidence)
    try {
        historyShapeV2(dependencies.contentEquals(capsule.dependencies))
        val canonical = SelfOwnedNativeHistoryWireV2.encodeIntent(NativeHistoryOriginalIntentV2(
            NativeSerialPrivatePublicationRequestCodecV1.PURPOSE_TAG, request.requestId, evidence.semanticDigest, null,
            evidence.authorization.actorId, sha256(dependencies), sha256(capsule.facts), emptyList()))
        try { historyShapeV2(canonical.contentEquals(capsule.intent)) } finally { canonical.fill(0) }
    } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.boundThrottle(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeThrottleEvidenceV1? {
    if (!RuntimeThrottleEvidenceCodec.hasProfile(capsule.facts)) return null
    val evidence = RuntimeThrottleEvidenceCodec.decode(capsule.facts)
    historyShapeV2(header.sequence > 1 && evidence.purpose == header.purpose && evidence.scope == scope &&
        intent.originalRequestId == evidence.attemptId && intent.originalActorId == evidence.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == sha256(capsule.facts))
    val dependencies = RuntimeThrottleEvidenceCodec.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.isOriginalThrottle(evidence: RuntimeThrottleEvidenceV1): Boolean {
    val seeds = native.receipt?.core?.seeds ?: return false
    return !pendingOriginalRecovery && evidence.scope == scope && evidence.actorId == coordinates.firstActorId &&
        evidence.deviceId == coordinates.deviceId && evidence.dependencies.admission == seeds.admission &&
        evidence.dependencies.configuration == seeds.configuration
}

internal fun RuntimeHistoryScanner.isOriginalAuthenticationThrottle(evidence: RuntimeThrottleEvidenceV1, sequence: Long): Boolean {
    if (isOriginalThrottle(evidence)) return true
    val seeds = native.receipt?.core?.seeds ?: return false
    return !pendingOriginalRecovery && evidence.scope == scope && evidence.actorId == coordinates.firstActorId &&
        evidence.dependencies.configuration == seeds.configuration &&
        deviceAdmissions.matchesAuthenticationOrigin(evidence.actorId, evidence.deviceId, evidence.dependencies.admission, sequence)
}

internal fun RuntimeHistoryScanner.isEmployeeAuthenticationThrottle(evidence: RuntimeThrottleEvidenceV1, sequence: Long): Boolean =
    employees.matchesThrottle(evidence) || employees.matchesAdditionalDeviceThrottle(evidence, sequence)

internal fun RuntimeHistoryScanner.boundAuthentication(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeAuthenticationEvidenceV1? {
    if (!RuntimeAuthenticationEvidenceCodec.hasProfile(capsule.facts)) return null
    val evidence = RuntimeAuthenticationEvidenceCodec.decode(capsule.facts)
    historyShapeV2(header.sequence > 1 && evidence.purpose == header.purpose && evidence.scope == scope &&
        intent.originalRequestId == evidence.eventId && intent.originalActorId == evidence.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == sha256(capsule.facts))
    val dependencies = RuntimeAuthenticationEvidenceCodec.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.isOriginalAuthentication(evidence: RuntimeAuthenticationEvidenceV1, sequence: Long): Boolean {
    val seeds = native.receipt?.core?.seeds ?: return false
    return !pendingOriginalRecovery && evidence.scope == scope && evidence.actorId == coordinates.firstActorId &&
        evidence.dependencies.configuration == seeds.configuration &&
        ((evidence.deviceId == coordinates.deviceId && evidence.dependencies.admission == seeds.admission) ||
            deviceAdmissions.matchesAuthenticationOrigin(evidence.actorId, evidence.deviceId, evidence.dependencies.admission, sequence))
}

internal fun RuntimeHistoryScanner.isEmployeeAuthentication(evidence: RuntimeAuthenticationEvidenceV1, sequence: Long): Boolean =
    employees.matchesAuthentication(evidence) || employees.matchesAdditionalDeviceAuthentication(evidence, sequence)

internal fun RuntimeHistoryScanner.boundSessionRevocation(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeSessionRevocationHistoryEvidence? {
    val evidence = when {
        RuntimeSessionRevocationEvidenceCodec.hasProfile(capsule.facts) ->
            RuntimeSessionRevocationHistoryEvidence.self(RuntimeSessionRevocationEvidenceCodec.decode(capsule.facts))
        RuntimeRetainedSessionRevocationEvidenceCodec.hasProfile(capsule.facts) ->
            RuntimeSessionRevocationHistoryEvidence.retained(RuntimeRetainedSessionRevocationEvidenceCodec.decode(capsule.facts))
        RuntimeAccountReactivationEvidenceCodec.hasProfile(capsule.facts) ->
            RuntimeSessionRevocationHistoryEvidence.reactivation(RuntimeAccountReactivationEvidenceCodec.decode(capsule.facts))
        RuntimeAccountDisableEvidenceCodec.hasProfile(capsule.facts) ->
            RuntimeSessionRevocationHistoryEvidence.disable(RuntimeAccountDisableEvidenceCodec.decode(capsule.facts))
        RuntimeCredentialFreeAccountDisableEvidenceCodec.hasProfile(capsule.facts) ->
            RuntimeSessionRevocationHistoryEvidence.credentialFreeDisable(RuntimeCredentialFreeAccountDisableEvidenceCodec.decode(capsule.facts))
        RuntimeAccountActivationEvidenceCodec.hasProfile(capsule.facts) ->
            RuntimeSessionRevocationHistoryEvidence.activation(RuntimeAccountActivationEvidenceCodec.decode(capsule.facts))
        RuntimeCredentialResetEvidenceCodec.hasProfile(capsule.facts) ->
            RuntimeSessionRevocationHistoryEvidence.reset(RuntimeCredentialResetEvidenceCodec.decode(capsule.facts))
        else -> return null
    }
    historyShapeV2(header.sequence > 1 && header.purpose == evidence.purpose &&
        header.changeCount == RuntimeSessionRevocationHistoryEvidence.MAX_IMAGES && evidence.authorization.scope == scope &&
        intent.originalRequestId == evidence.command.requestId && intent.originalActorId == evidence.authorization.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == evidence.semanticDigest)
    val dependencies = evidence.dependencies()
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.boundEmployeePolicyUpdate(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeEmployeePolicyUpdateEvidenceV1? {
    if (!RuntimeEmployeePolicyUpdateEvidenceCodec.hasProfile(capsule.facts)) return null
    val evidence = RuntimeEmployeePolicyUpdateEvidenceCodec.decode(capsule.facts)
    historyShapeV2(header.sequence > 1 && header.purpose == evidence.purpose &&
        header.changeCount == evidence.images.size && evidence.authorization.scope == scope &&
        intent.originalRequestId == evidence.requestId && intent.originalActorId == evidence.authorization.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == evidence.semanticDigest)
    val dependencies = RuntimeEmployeePolicyUpdateEvidenceCodec.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.requireEmployeePolicyUpdateMutation(
    mutation: RuntimeHistoryRowVersionRowV2,
    evidence: RuntimeEmployeePolicyUpdateEvidenceV1,
    expected: RuntimeEmployeePolicyUpdateImageV1,
    ordinal: Int,
) {
    val key = expected.key(scope)
    try {
        historyShapeV2(mutation.ordinal == ordinal && mutation.tableTag == expected.tableTag &&
            mutation.key.contentEquals(key) && mutation.mutationKind == expected.mutation.tag &&
            mutation.afterRowId != null && mutation.afterDigest != null &&
            mutation.afterKind == (if (expected.table == RuntimeHistoryTableV2.AUTH_EVENT)
                RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag))
        if (expected.table == RuntimeHistoryTableV2.AUTH_EVENT) {
            historyShapeV2(ordinal == evidence.images.lastIndex &&
                mutation.version == 1L && mutation.beforeRowId == null && mutation.beforeDigest == null &&
                mutation.previousSequence == null && mutation.previousOrdinal == null && mutation.previousVersion == null &&
                mutation.imageOffset == null && mutation.imageBytes == null)
        } else {
            val previousSequence = mutation.previousSequence
            val previousVersion = mutation.previousVersion
            historyShapeV2(mutation.beforeRowId != null && mutation.beforeDigest != null &&
                mutation.afterRowId == mutation.beforeRowId &&
                previousSequence != null && previousSequence < mutation.sequence &&
                mutation.previousOrdinal != null && previousVersion != null &&
                previousVersion >= 1L && mutation.version == previousVersion + 1L &&
                mutation.imageOffset != null && mutation.imageBytes != null)
        }
    } finally { key.fill(0) }
}

internal fun RuntimeHistoryScanner.boundAdministrationCancellation(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeAdministrationCancellationEvidenceV1? {
    if (!RuntimeAdministrationCancellationEvidenceCodec.hasProfile(capsule.facts)) return null
    val evidence = RuntimeAdministrationCancellationEvidenceCodec.decode(capsule.facts)
    historyShapeV2(header.sequence > 1 && header.purpose == evidence.purpose &&
        header.changeCount == RuntimeAdministrationCancellationEvidenceV1.MAX_IMAGES && evidence.authorization.scope == scope &&
        intent.originalRequestId == evidence.command.requestId && intent.originalActorId == evidence.authorization.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == evidence.semanticDigest)
    val dependencies = RuntimeAdministrationCancellationEvidenceCodec.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.requireAdministrationCancellationMutation(
    mutation: RuntimeHistoryRowVersionRowV2,
    expected: RuntimeAuthenticationImageV1,
) {
    val key = expected.key(scope)
    try { historyShapeV2(mutation.ordinal == 0 && expected.table == RuntimeHistoryTableV2.AUTH_EVENT &&
        mutation.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag && mutation.key.contentEquals(key) &&
        mutation.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && mutation.version == 1L &&
        mutation.beforeRowId == null && mutation.beforeDigest == null && mutation.previousSequence == null &&
        mutation.previousOrdinal == null && mutation.previousVersion == null && mutation.afterRowId != null && mutation.afterDigest != null &&
        mutation.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag && mutation.imageOffset == null && mutation.imageBytes == null) }
    finally { key.fill(0) }
}

internal fun RuntimeHistoryScanner.boundDeviceRevocation(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeDeviceRevocationEvidenceV1? {
    if (!RuntimeDeviceRevocationEvidenceCodec.hasProfile(capsule.facts)) return null
    val retained = deviceRevocationEvent?.takeIf { it.header.sequence == header.sequence }
    if (retained != null) historyShapeV2(retained.header == header && sha256(capsule.facts) == header.factDigest &&
        sha256(capsule.dependencies) == header.dependencyDigest)
    val evidence = retained?.evidence ?: RuntimeDeviceRevocationEvidenceCodec.decode(capsule.facts)
    val origin = definition.definition.masterAdmission
    val originDigest = deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(origin))
    historyShapeV2(header.sequence > 1 && header.purpose == RuntimeWritePurposeV2.DEVICE_ADMINISTRATION &&
        header.changeCount == evidence.images.size && evidence.authorization.scope == scope &&
        evidence.authorization.deviceId == coordinates.deviceId && evidence.command.targetId == coordinates.deviceId &&
        origin.scope == scope && origin.deviceId == coordinates.deviceId && origin.admitted && origin.revision == Revision(0) &&
        evidence.admissionBeforeDigest == originDigest && originDigest == native.receipt?.core?.seeds?.admission &&
        intent.originalRequestId == evidence.command.requestId && intent.originalActorId == evidence.authorization.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == evidence.semanticDigest)
    if (retained == null) {
        val dependencies = RuntimeDeviceRevocationEvidenceCodec.dependencies(evidence)
        try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    }
    return evidence
}

internal fun RuntimeHistoryScanner.boundAdditionalDeviceRevocation(
    header: RuntimeHistoryEventHeaderV2,
    capsule: RuntimeHistoryCapsule,
    intent: NativeHistoryOriginalIntentV2,
): RuntimeAdditionalDeviceRevocationEvidence? {
    if (!RuntimeAdditionalDeviceRevocationCodec.hasProfile(capsule.facts)) return null
    val evidence = RuntimeAdditionalDeviceRevocationCodec.decode(capsule.facts)
    historyShapeV2(header.sequence > 1 && header.purpose == evidence.purpose && header.changeCount == evidence.images.size &&
        evidence.authorization.scope == scope && evidence.authorization.deviceId == coordinates.deviceId &&
        evidence.command.targetId != coordinates.deviceId && intent.purposeTag == evidence.purpose.tag &&
        intent.originalRequestId == evidence.command.requestId && intent.originalActorId == evidence.authorization.actorId &&
        intent.originalOperationId == null && intent.resources.isEmpty() && intent.originalRequestDigest == evidence.semanticDigest)
    val dependencies = RuntimeAdditionalDeviceRevocationCodec.dependencies(evidence)
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies)) } finally { dependencies.fill(0) }
    return evidence
}

internal fun RuntimeHistoryScanner.requireDeviceRevocationMutation(
    mutation: RuntimeHistoryRowVersionRowV2,
    value: RuntimeDeviceRevocationEvidenceV1,
    expected: RuntimeDeviceRevocationImageV1,
    ordinal: Int,
) {
    val key = expected.key(scope)
    try {
        historyShapeV2(mutation.ordinal == ordinal && mutation.tableTag == expected.tableTag && mutation.key.contentEquals(key) &&
            mutation.mutationKind == expected.mutation.tag && mutation.afterRowId != null && mutation.afterDigest != null &&
            mutation.afterKind == (if (expected.table == RuntimeHistoryTableV2.AUTH_EVENT)
                RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag))
        if (expected.table == RuntimeHistoryTableV2.AUTH_EVENT) historyShapeV2(ordinal == value.images.lastIndex &&
            mutation.version == 1L && mutation.beforeRowId == null && mutation.beforeDigest == null && mutation.previousSequence == null &&
            mutation.previousOrdinal == null && mutation.previousVersion == null && mutation.imageOffset == null && mutation.imageBytes == null)
        else {
            val previousSequence = mutation.previousSequence
            val previousVersion = mutation.previousVersion
            historyShapeV2(mutation.beforeRowId != null && mutation.beforeDigest != null && mutation.afterRowId == mutation.beforeRowId &&
                previousSequence != null && previousSequence < mutation.sequence && mutation.previousOrdinal != null &&
                previousVersion != null && previousVersion >= 1L && mutation.version == previousVersion + 1L &&
                mutation.imageOffset != null && mutation.imageBytes != null)
            if (expected.table == RuntimeHistoryTableV2.ADMISSION) historyShapeV2(ordinal == 0 && mutation.previousSequence == 1L &&
                mutation.previousVersion == 1L && mutation.version == 2L)
            else historyShapeV2(ordinal in 1 until value.images.lastIndex &&
                value.affectedAccounts[ordinal - 1].actorId == expected.recordId &&
                value.affectedAccounts[ordinal - 1].afterRevision == expected.revision)
        }
    } finally { key.fill(0) }
}

internal fun RuntimeHistoryScanner.isOriginalSessionRevocation(evidence: RuntimeSessionRevocationEvidenceV1): Boolean {
    val seeds = native.receipt?.core?.seeds ?: return false
    return !pendingOriginalRecovery && evidence.authorization.scope == scope &&
        evidence.authorization.actorId == coordinates.firstActorId && evidence.authorization.deviceId == coordinates.deviceId &&
        evidence.authorization.dependencies.admission == seeds.admission
}

internal fun RuntimeHistoryScanner.requireSessionRevocationMutation(
    mutation: RuntimeHistoryRowVersionRowV2,
    expected: RuntimeAuthenticationImageV1,
    ordinal: Int,
) {
    val key = expected.key(scope)
    try { historyShapeV2(mutation.ordinal == ordinal && mutation.tableTag == expected.tableTag &&
        mutation.key.contentEquals(key) && mutation.mutationKind == expected.mutation.tag &&
        mutation.afterKind == (if (expected.table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag
            else RuntimeHistoryAfterKindV2.IMAGE.tag) &&
        (expected.mutation != RuntimeHistoryMutationKindV2.INSERT || mutation.version == 1L)) }
    finally { key.fill(0) }
}

internal fun requireAccountAdministrationPredecessor(
    mutation: RuntimeHistoryRowVersionRowV2,
    expectedRevision: Revision,
    ordinal: Int,
) {
    val previousSequence = mutation.previousSequence
    if (ordinal == 0) historyShapeV2(mutation.beforeRowId != null && mutation.beforeDigest != null &&
        mutation.afterRowId == mutation.beforeRowId && previousSequence != null &&
        previousSequence < mutation.sequence && mutation.previousOrdinal != null &&
        mutation.previousVersion == expectedRevision.value + 1L &&
        mutation.version == expectedRevision.value + 2L)
    else historyShapeV2(ordinal == 1 && mutation.beforeRowId == null && mutation.beforeDigest == null &&
        mutation.previousSequence == null && mutation.previousOrdinal == null && mutation.previousVersion == null &&
        mutation.version == 1L && mutation.afterRowId != null && mutation.afterDigest != null)
}

internal fun RuntimeHistoryScanner.consumeEventOrSeedRow(
    item: RuntimeHistoryReadItem.Row,
): Boolean {
    val metadata = item.metadata
    when (metadata.pass) {
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS -> {
            val row = item.row.event()
            try {
                val header = RuntimeHistoryCodecV2.decodeHeader(row.header)
                requireHeaderOriginal(header)
                coldScanMemory?.retainSeedCapsule(header)
                employees.startSeed(row, header)
            } catch (failure: Throwable) { row.header.fill(0); throw failure }
        }
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_MUTATIONS -> {
            val version = item.row.version()
            try { employees.seedMutation(version) } finally { version.key.fill(0) }
        }
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_IMAGE -> employees.seedImage(item.row)
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_CHUNKS -> {
            val chunk = item.row.chunk()
            try { employees.seedChunk(chunk) } finally { chunk.bytes.fill(0) }
        }
        NativeHistoryReadPassV2.EVENTS -> startEvent(item.row.event())
        NativeHistoryReadPassV2.EVENT_MUTATIONS -> {
            if (metadata.kind == NativeHistoryRowKindV2.PHYSICAL && item.row.table == RuntimeHistoryTableV2.ROW_VERSION) {
                val version = item.row.version()
                try { requireNotNull(event).mutation(version); eventMutationCount = addCount(eventMutationCount) }
                finally { version.key.fill(0) }
            } else {
                requireNotNull(event).protectedEventImage(item.row, item.encodedBytes,
                    requireNotNull(expectedPlaintext).binding, metadata.kind)
            }
        }
        NativeHistoryReadPassV2.EVENT_CHUNKS -> {
            val chunk = item.row.chunk()
            try { requireNotNull(event).chunk(chunk); eventChunkCount = addCount(eventChunkCount) }
            finally { chunk.bytes.fill(0) }
        }
        else -> return false
    }
    return true
}

internal suspend fun RuntimeHistoryScanner.eventOrSeedBoundary(
    pass: NativeHistoryReadPassV2,
    table: RuntimeHistoryTableV2,
): Boolean {
    when (pass) {
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_MUTATIONS -> { historyShapeV2(table == RuntimeHistoryTableV2.ROW_VERSION); employees.endSeedMutations() }
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_IMAGE -> employees.endSeedImage(table)
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_CHUNKS -> { historyShapeV2(table == RuntimeHistoryTableV2.CHUNK); employees.endSeedChunks() }
        NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS -> { historyShapeV2(table == RuntimeHistoryTableV2.EVENT); employees.endSeed() }
        NativeHistoryReadPassV2.EVENT_MUTATIONS -> {
            if (table == RuntimeHistoryTableV2.ROW_VERSION) requireNotNull(event).endMutations()
            else requireNotNull(event).endRetainedSeed(table)
        }
        NativeHistoryReadPassV2.EVENT_CHUNKS -> {
            historyShapeV2(table == RuntimeHistoryTableV2.CHUNK)
            val active = requireNotNull(event)
            val deferredJoin = try { active.finish() } finally {
                active.clear(); event = null; coldScanMemory?.retireTraversal()
            }
            if (deferredJoin != null) {
                val target = earlierTarget
                if (target != null && deferredJoin.header.sequence == target.header.sequence) {
                    historyShapeV2(pendingEarlierTargetJoin == null)
                    pendingEarlierTargetJoin = deferredJoin
                } else {
                    try { joinColdCommand(deferredJoin.header, deferredJoin.evidence, deferredJoin.nativeOriginal) }
                    finally { deferredJoin.clear() }
                }
            }
        }
        else -> return false
    }
    return true
}

internal fun RuntimeHistoryScanner.requireNonBusinessImagesAndCounts(
    replay: RuntimeOriginalAuthenticationReplay,
    businessMutations: Long,
    lifecycleAudits: Long,
) {
    historyShapeV2(
        eventMutationCount == replay.mutationCount + employees.mutationCount + deviceAdmissions.mutationCount + businessMutations + approvals.nonbusinessProtectedMutationCount + lifecycleAudits &&
        eventMutationCount == 8L + originalThrottleMutations + originalAuthenticationMutations + originalSessionRevocationMutations +
            originalAdministrationCancellationMutations + originalEmployeeCreationCancellationMutations + originalDeviceRevocationMutations +
            deviceAdmissions.mutationCount + originalPolicyActivationMutations + originalBranchPolicyUpdateMutations +
            serialPublications.originalEvents + employees.mutationCount + businessMutations + approvals.nonbusinessProtectedMutationCount + lifecycleAudits &&
        originalThrottleImages == originalThrottleMutations && originalAuthenticationImages == originalAuthenticationMutations &&
        originalSessionRevocationImages == originalSessionRevocationMutations &&
        originalAdministrationCancellationImages == originalAdministrationCancellationMutations &&
        originalEmployeeCreationCancellationImages == originalEmployeeCreationCancellationMutations &&
        employeeThrottleImages == employees.throttleMutations && employeeAuthenticationImages == employees.authenticationMutations &&
        employeeSessionRevocationImages == employees.sessionRevocationMutations &&
        employeeAdministrationCancellationImages == employees.administrationCancellationMutations &&
        employeeCreationCancellationImages == employees.employeeCreationCancellationMutations &&
        originalDeviceRevocationImages == originalDeviceRevocationMutations &&
        employeeDeviceRevocationImages == employees.deviceRevocationMutations &&
        policies.originalImages == originalPolicyActivationMutations && policies.employeeImages == employees.policyActivationMutations &&
        policies.mutationCount == originalPolicyActivationMutations + employees.policyActivationMutations &&
        originalBranchPolicyUpdateImages == originalBranchPolicyUpdateMutations &&
        employeeBranchPolicyUpdateImages == employees.branchPolicyUpdateMutations &&
        approvals.imageCount == approvals.protectedMutationCount &&
        serialPublications.imageCount == serialPublications.mutationCount && serialPublications.tipCount == serialPublications.eventCount,
    )
}
