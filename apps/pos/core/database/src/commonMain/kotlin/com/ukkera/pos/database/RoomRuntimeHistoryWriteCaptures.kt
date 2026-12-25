package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceSelector
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Mutually-exclusive primary write-capture/evidence lane for a single [RoomRuntimeHistoryFrame].
 * Replaces the ~25 independent nullable capture/evidence field pairs and cross-lane null-check walls
 * with compile-time mutual exclusion.
 */
internal sealed interface FrameEvidenceSlot {
    /** Marker for unfinished in-progress captures that must complete before [prepareNative]. */
    sealed interface InProgress : FrameEvidenceSlot

    fun clear() {}

    data object None : FrameEvidenceSlot

    class Installation(
        val definitionBytes: ByteArray,
        val factBytes: ByteArray,
        val receipt: LocalBranchInstallationReceiptV2,
    ) : FrameEvidenceSlot {
        override fun clear() {
            definitionBytes.fill(0)
            factBytes.fill(0)
        }
    }

    class Command(val capture: RuntimeCommandAuthorizationCapture) : FrameEvidenceSlot

    class NativeOriginal(val capture: RuntimeNativeOriginalImportCapture) : FrameEvidenceSlot

    sealed interface Authentication : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeAuthenticationCapture) : Authentication, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeAuthenticationEvidenceV1) : Authentication
    }

    sealed interface ApprovalIssuance : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeActionApprovalIssuanceCapture) : ApprovalIssuance, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeActionApprovalIssuanceEvidenceV1) : ApprovalIssuance
    }

    sealed interface ApprovalRetirement : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeActionApprovalRetirementCapture) : ApprovalRetirement, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeActionApprovalRetirementEvidenceV1) : ApprovalRetirement
    }

    sealed interface SerialPublication : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeSerialPublicationRequestCapture) : SerialPublication, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(
            val evidence: RuntimeSerialPublicationRequestEvidenceV1,
            val origin: NativeSerialPrivateRequestCapsuleV1,
        ) : SerialPublication
    }

    class MasterLifecycle(val evidence: RuntimeMasterLifecycleEvidenceV1) : FrameEvidenceSlot

    sealed interface SessionRevocation : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeSessionRevocationHistoryCapture) : SessionRevocation, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeSessionRevocationHistoryEvidence) : SessionRevocation
    }

    sealed interface EmployeePolicyUpdate : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeEmployeePolicyUpdateCapture) : EmployeePolicyUpdate, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeEmployeePolicyUpdateEvidenceV1) : EmployeePolicyUpdate
    }

    sealed interface AdministrationCancellation : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeAdministrationCancellationCapture) : AdministrationCancellation, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeAdministrationCancellationEvidenceV1) : AdministrationCancellation
    }

    sealed interface EmployeeCreationCancellation : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeEmployeeCreationCancellationCapture) : EmployeeCreationCancellation, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(
            val evidence: RuntimeEmployeeCreationCancellationEvidenceV1,
            var preparedIntentDigest: PayloadDigest? = null,
        ) : EmployeeCreationCancellation {
            override fun clear() { preparedIntentDigest = null }
        }
    }

    sealed interface DeviceRevocation : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeDeviceRevocationCapture) : DeviceRevocation, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeDeviceRevocationEvidenceV1) : DeviceRevocation
    }

    sealed interface AdditionalDeviceRevocation : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeAdditionalDeviceRevocationCapture) : AdditionalDeviceRevocation, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(val evidence: RuntimeAdditionalDeviceRevocationEvidence) : AdditionalDeviceRevocation
    }

    sealed interface EmployeeCreation : FrameEvidenceSlot {
        class InProgress(val capture: RuntimeDelegatedEmployeeCreationCapture) : EmployeeCreation, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.clear() }
        }
        class Completed(
            val evidence: RuntimeDelegatedEmployeeCreationEvidenceV1,
            var preparedIntentDigest: PayloadDigest? = null,
        ) : EmployeeCreation {
            override fun clear() { preparedIntentDigest = null }
        }
    }

    sealed interface EmployeeProvisioning : FrameEvidenceSlot {
        class InProgress(
            val capture: RuntimeEmployeeProvisioningCapture,
            val nativeFrame: NativeEmployeeProvisioningFrame,
        ) : EmployeeProvisioning, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(
            val evidence: LocalEmployeeEnrollmentEffectEvidence,
            val nativeFrame: NativeEmployeeProvisioningFrame,
        ) : EmployeeProvisioning
    }

    sealed interface EmployeePolicyActivation : FrameEvidenceSlot {
        class InProgress(
            val capture: RuntimeEmployeePolicyActivationCapture,
            val nativeFrame: NativeEmployeePolicyActivationFrame,
        ) : EmployeePolicyActivation, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(
            val evidence: LocalEmployeePolicyActivationEffectEvidence,
            val nativeFrame: NativeEmployeePolicyActivationFrame,
        ) : EmployeePolicyActivation
    }

    sealed interface DeviceAdmission : FrameEvidenceSlot {
        class InProgress(
            val capture: RuntimeDeviceAdmissionCapture,
            val nativeFrame: NativeDeviceAdmissionFrame,
        ) : DeviceAdmission, FrameEvidenceSlot.InProgress {
            override fun clear() { capture.images.clear() }
        }
        class Completed(
            val evidence: NativeDeviceAdmissionEffectProof,
            val nativeFrame: NativeDeviceAdmissionFrame,
        ) : DeviceAdmission
    }
}

/**
 * Write-capture state machine, per-lane evidence verification, protected image matching,
 * and dependency/fact capsule encoding for [RoomRuntimeHistoryFrame].
 */
internal class RoomRuntimeHistoryWriteCaptures(
    private val frame: RoomRuntimeHistoryFrame,
) {
    internal class RowImageVerifyCursor(var approvalUseImageAt: Int, var throttleOnly: Boolean)

    internal var slot: FrameEvidenceSlot = FrameEvidenceSlot.None
    internal var requestId: DomainId = frame.native.frameId
    internal var requestDigest: PayloadDigest = frame.native.original.recordDigest
    internal var operationId: DomainId? = null
    internal var actorId: DomainId? = null
    internal var purpose: RuntimeWritePurposeV2 = RuntimeWritePurposeV2.PROVISIONING
    internal var resources: List<NativeHistoryOriginalResourceV2> = emptyList()
    internal val dependencyRows: MutableList<ByteArray> = mutableListOf()
    internal var dependencyBytes: Long = 0L

    // Orthogonal auxiliary capture state that may legally co-exist with specific primary slots.
    internal var throttleEvidence: RuntimeThrottleEvidenceV1? = null
    internal var approvalAttemptCompletion: Boolean = false
    internal var approvalUseCapture: RuntimeActionApprovalUseCapture? = null
    internal var finalDeadline: NativeHistoryFinalDeadlineDeclaration? = null
    internal var finalDeadlineCaptured: Boolean = false
    internal var businessPublications: NativeCompanyBusinessPublicationObservation? = null

    internal fun requireNoApprovalRetirement() {
        check(
            slot !is FrameEvidenceSlot.EmployeeCreation &&
                slot !is FrameEvidenceSlot.EmployeeCreationCancellation &&
                slot !is FrameEvidenceSlot.ApprovalRetirement &&
                slot !is FrameEvidenceSlot.SerialPublication,
        )
    }

    internal fun requireNoAdminOrProvisioningSlot() {
        check(
            slot !is FrameEvidenceSlot.EmployeeCreation &&
                slot !is FrameEvidenceSlot.EmployeeProvisioning &&
                slot !is FrameEvidenceSlot.EmployeePolicyActivation &&
                slot !is FrameEvidenceSlot.DeviceAdmission &&
                slot !is FrameEvidenceSlot.AdministrationCancellation &&
                slot !is FrameEvidenceSlot.EmployeeCreationCancellation &&
                slot !is FrameEvidenceSlot.DeviceRevocation &&
                slot !is FrameEvidenceSlot.AdditionalDeviceRevocation,
        )
    }

    internal fun captureCommand(
        request: MutationRequest,
        principal: LocalEmployeePrincipal,
        digest: PayloadDigest,
        affected: Set<RecoveryResourceKey>,
        applied: Boolean,
        requirement: AuthorizationRequirement,
        authorization: AuthorizedAction,
        mustCommitBefore: UtcInstant?,
        foodCheckScalarRefusal: Boolean = false,
    ) {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && principal.scope == frame.coordinates.scope &&
                frame.writerActor == principal.actorId && frame.originalInvocation == null &&
                finalDeadline == null && !finalDeadlineCaptured,
        )
        check(applied || mustCommitBefore == null)
        check(!foodCheckScalarRefusal || !applied && request.command == StockStreamingCommandsV2.FOOD)
        check(applied || request.command != StockStreamingCommandsV2.FOOD || foodCheckScalarRefusal)
        val captured = RuntimeCommandAuthorizationCapture.capture(
            request, principal, digest, requirement, authorization,
            checkNotNull(frame.view).captureRuntimeCommandAuthorization(frame, principal), applied,
        )
        if (request.actionApprovalId != null) {
            val approval = checkNotNull(frame.view).captureRuntimeApprovalUse(frame, principal, applied)
            check(
                approvalUseCapture === approval && approval.issued.record.approvalId == request.actionApprovalId &&
                    approval.issued.record.requirement == requirement && authorization.approverId == approval.approver.actorId,
            )
        } else check(approvalUseCapture == null)
        slot = FrameEvidenceSlot.Command(captured)
        requestId = DomainId(request.operationId.value)
        operationId = requestId
        actorId = principal.actorId
        requestDigest = digest
        purpose = if (applied) RuntimeWritePurposeV2.COMMAND_APPLY else RuntimeWritePurposeV2.COMMAND_REJECT
        finalDeadline = mustCommitBefore?.let { NativeHistoryFinalDeadlineDeclaration(requestId, checkNotNull(operationId), digest, it) }
        resources = affected.sortedWith(compareBy({ it.kind.name }, { it.resourceId.value })).map {
            RuntimeHistoryCodecV2.originalResource(RecoveryResourceSelector.Resource(it), true, digest)
        }
        recordDependency(
            listOf(
                "command", request.command.name, request.command.version.toString(), principal.actorId.value,
                principal.authenticationId.value, principal.deviceId.value, principal.sessionId.value,
                principal.generation.value.toString(), digest.value,
            ),
        )
        if (foodCheckScalarRefusal) {
            recordDependency(
                listOf(
                    RuntimeHistoricalFoodCheckRejectionProfile.MARKER, request.operationId.value,
                    digest.value, frame.originalParent.historySequence.toString(), frame.originalParent.historyDigest.value,
                ),
            )
        }
    }

    internal fun captureSecurityPurpose(
        value: RuntimeWritePurposeV2,
        actor: DomainId? = null,
        request: DomainId? = null,
        contentDigest: PayloadDigest? = null,
    ) {
        frame.body()
        when (slot) {
            FrameEvidenceSlot.None,
            is FrameEvidenceSlot.ApprovalIssuance,
            is FrameEvidenceSlot.SerialPublication,
            is FrameEvidenceSlot.Installation -> Unit
            is FrameEvidenceSlot.MasterLifecycle -> check(
                value == purpose && actor == actorId && request == requestId &&
                    (contentDigest == null || contentDigest == requestDigest),
            )
            is FrameEvidenceSlot.Authentication.Completed -> check(
                value == purpose && actor == actorId && request == requestId && contentDigest == null,
            )
            else -> error("Incompatible frame slot for security purpose")
        }
        if (throttleEvidence != null && value != purpose) {
            throttleEvidence = null
            requestDigest = frame.native.original.recordDigest
        }
        purpose = value
        actorId = actor
        request?.let { requestId = it }
        contentDigest?.let { requestDigest = it }
    }

    internal fun captureThrottle(evidence: RuntimeThrottleEvidenceV1) {
        frame.body()
        requireNoApprovalRetirement()
        requireNoAdminOrProvisioningSlot()
        check(throttleEvidence == null && evidence.scope == frame.coordinates.scope && operationId == null)
        evidence.validate()
        throttleEvidence = evidence
        purpose = evidence.purpose
        actorId = evidence.actorId
        requestId = evidence.attemptId
        val bytes = RuntimeThrottleEvidenceCodec.encode(evidence)
        try { requestDigest = sha256(bytes) } finally { bytes.fill(0) }
    }

    internal fun captureApprovalAttempt() {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && !approvalAttemptCompletion &&
                approvalUseCapture == null && frame.originalInvocation == null,
        )
        val throttle = checkNotNull(throttleEvidence)
        check(throttle.outcome == CredentialAttemptOutcome.MATCH && throttle.denial == null)
        approvalAttemptCompletion = true
    }

    internal fun beginApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && approvalAttemptCompletion && frame.securityTransaction != null &&
                approvalUseCapture == null && operationId == null && frame.originalInvocation == null &&
                capture.requestor.scope == frame.coordinates.scope && capture.images.isEmpty(),
        )
        val throttle = checkNotNull(throttleEvidence)
        check(
            throttle.actorId == capture.approver.actorId && throttle.deviceId == capture.approver.deviceId &&
                throttle.dependencies.account == capture.approver.dependencies.account &&
                throttle.dependencies.policy == capture.approver.dependencies.policy &&
                throttle.dependencies.admission == capture.approver.dependencies.admission,
        )
        slot = FrameEvidenceSlot.ApprovalIssuance.InProgress(capture)
        purpose = RuntimeWritePurposeV2.APPROVAL_ISSUE
        actorId = capture.requestor.actorId
        requestId = capture.approval.record.approvalId
        requestDigest = checkNotNull(capture.approval.issueRequestDigest)
        resources = emptyList()
    }

    internal fun completeApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.ApprovalIssuance.InProgress
        check(current != null && current.capture === capture)
        slot = FrameEvidenceSlot.ApprovalIssuance.Completed(
            capture.evidence(checkNotNull(throttleEvidence), frame.native.original.recordDigest),
        )
    }

    internal fun beginApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) {
        frame.authVerifier.requireApprovalRetirementHistory()
        check(
            slot is FrameEvidenceSlot.None && frame.securityTransaction != null &&
                frame.writerActor == capture.requestor.actorId &&
                capture.requestor.scope == frame.coordinates.scope &&
                capture.approval.record.requestorId == frame.writerActor &&
                capture.images.isEmpty() && operationId == null && resources.isEmpty() &&
                !approvalAttemptCompletion && approvalUseCapture == null && throttleEvidence == null &&
                finalDeadline == null && !finalDeadlineCaptured,
        )
        val event = capture.event()
        requireActionApprovalRetirementEvent(capture.approval, event)
        slot = FrameEvidenceSlot.ApprovalRetirement.InProgress(capture)
        purpose = RuntimeWritePurposeV2.APPROVAL_RETIRE
        actorId = capture.requestor.actorId
        requestId = event.eventId
        requestDigest = runtimeApprovalDigest(capture.approval)
        resources = emptyList()
    }

    internal fun requireApprovalRetirementEvent(event: LocalAuthEvent) {
        frame.authVerifier.requireApprovalRetirementHistory()
        val capture = (slot as? FrameEvidenceSlot.ApprovalRetirement.InProgress)?.capture
            ?: error("Approval retirement capture missing")
        check(
            capture.images.isEmpty() && sameActionApprovalRetirementEvent(capture.event(), event) &&
                event.eventId == requestId && event.contentDigest == requestDigest &&
                purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE,
        )
        requireActionApprovalRetirementEvent(capture.approval, event)
    }

    internal fun completeApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) {
        frame.authVerifier.requireApprovalRetirementHistory()
        val current = slot as? FrameEvidenceSlot.ApprovalRetirement.InProgress
        check(current != null && current.capture === capture)
        slot = FrameEvidenceSlot.ApprovalRetirement.Completed(
            capture.evidence(frame.native.original.recordDigest, frame.originalParent),
        )
        capture.images.clear()
    }

    internal fun beginSerialPublication(capture: RuntimeSerialPublicationRequestCapture) {
        frame.authVerifier.requireApprovalRetirementHistory()
        check(
            slot is FrameEvidenceSlot.None && frame.securityTransaction != null &&
                frame.writerActor == capture.actorId && capture.scope == frame.coordinates.scope &&
                capture.images.isEmpty() && operationId == null && resources.isEmpty() &&
                !approvalAttemptCompletion && approvalUseCapture == null && throttleEvidence == null &&
                finalDeadline == null && !finalDeadlineCaptured,
        )
        slot = FrameEvidenceSlot.SerialPublication.InProgress(capture)
        purpose = RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST
        actorId = capture.actorId
        requestId = capture.requestId
        requestDigest = capture.semanticDigest
    }

    internal fun completeSerialPublication(capture: RuntimeSerialPublicationRequestCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.SerialPublication.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        evidence.validate()
        check(evidence.matchesEvent(capture.event()) && evidence.images.size == 1)
        slot = FrameEvidenceSlot.SerialPublication.Completed(evidence, capture.originCapsule())
    }

    internal fun requireSerialPublicationEvent(event: LocalAuthEvent) {
        frame.body()
        val capture = (slot as? FrameEvidenceSlot.SerialPublication.InProgress)?.capture
            ?: error("Serial publication capture missing")
        check(
            capture.images.isEmpty() && purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST &&
                event.eventId == requestId && event.contentDigest == requestDigest,
        )
        val expected = LocalAuthenticationCodec.encodeEvent(capture.event())
        try {
            val actual = LocalAuthenticationCodec.encodeEvent(event)
            try { check(actual.contentEquals(expected)) } finally { actual.fill(0) }
        } finally {
            expected.fill(0)
        }
    }

    internal fun captureMasterLifecycleEvidence(
        transaction: RoomLocalSecurityTransaction,
        value: RuntimeMasterLifecycleEvidenceV1,
        principal: LocalEmployeePrincipal,
        authorization: AuthorizedAction,
        facts: RoomLocalAuthorizationFacts,
        observed: RoomLocalAuthorizationObservation,
    ) {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && frame.securityTransaction === transaction &&
                frame.view == null && frame.writerActor == null && operationId == null && resources.isEmpty() &&
                approvalUseCapture == null && throttleEvidence == null && frame.originalInvocation == null &&
                finalDeadline == null && !finalDeadlineCaptured,
        )
        value.validate()
        val snapshot = RuntimeCommandAuthorizationSnapshotV1.capture(principal, facts, observed)
        val event = value.event()
        check(
            value.scope == frame.coordinates.scope && value.installationId == frame.coordinates.installationId &&
                value.coordinatesDigest == lifecycleCoordinatesDigest(frame.coordinates) &&
                value.requestDigest == lifecycleRequestDigest(frame.coordinates, LocalMasterLifecycleRequest(value.eventId, value.action)) &&
                snapshot.admissionRevision == principal.admissionRevision &&
                value.actorId == snapshot.actorId && value.sessionId == snapshot.sessionId &&
                value.deviceId == snapshot.deviceId && value.sessionGeneration == snapshot.generation &&
                value.accountRevision == snapshot.accountRevision && value.policyRevision == snapshot.policyRevision &&
                value.admissionRevision == snapshot.admissionRevision &&
                value.issuerContextId == snapshot.access.issuerContextId && value.at == snapshot.access.observedAt &&
                authorization.isBoundTo(runtimeLifecycleRequirement(value.scope, checkNotNull(event.lifecycle), event), principal.actorId) &&
                authorization.principalKind == principal.kind &&
                authorization.authenticationId == principal.authenticationId && authorization.generation == principal.generation &&
                authorization.policyRevision == snapshot.policyRevision && authorization.approvalId == null,
        )
        slot = FrameEvidenceSlot.MasterLifecycle(value)
        purpose = RuntimeWritePurposeV2.ROLE_TRANSITION
        actorId = value.actorId
        requestId = value.eventId
        requestDigest = value.requestDigest
    }

    internal fun beginApprovalUse(capture: RuntimeActionApprovalUseCapture) {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && frame.view != null &&
                frame.writerActor == capture.issued.record.requestorId &&
                capture.issued.record.requirement.scope == frame.coordinates.scope &&
                approvalUseCapture == null && throttleEvidence == null && frame.originalInvocation == null &&
                capture.images.isEmpty() && capture.consumed == null,
        )
        approvalUseCapture = capture
    }

    internal fun beginAuthentication(capture: RuntimeAuthenticationCapture) {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && operationId == null &&
                capture.scope == frame.coordinates.scope && frame.originalInvocation == null,
        )
        if (capture.action == RuntimeAuthenticationActionV1.SIGN_IN) {
            val throttle = checkNotNull(throttleEvidence)
            check(
                throttle.outcome == CredentialAttemptOutcome.MATCH && throttle.denial == null &&
                    throttle.actorId == capture.actorId && throttle.deviceId == capture.deviceId &&
                    throttle.dependencies == capture.dependencies,
            )
        } else check(throttleEvidence == null)
        slot = FrameEvidenceSlot.Authentication.InProgress(capture)
        purpose = capture.action.purpose
        actorId = capture.actorId
        requestId = capture.eventId
    }

    internal fun completeAuthentication(
        capture: RuntimeAuthenticationCapture,
        denial: SessionTransitionDenial?,
        access: LocalAccessIssuance?,
        refresh: LocalRefreshIssuance?,
    ) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.Authentication.InProgress
        check(current != null && current.capture === capture)
        val prefix = throttleEvidence?.changed().orEmpty().map { state ->
            RuntimeAuthenticationImageV1.capture(
                ProtectedLocalRecordKey.Throttle(state.key), state.revision, ProtectedLocalSecurityCodec.encodeThrottle(state),
            )
        }
        val evidence = RuntimeAuthenticationEvidenceV1(
            scope = capture.scope, actorId = capture.actorId, deviceId = capture.deviceId, eventId = capture.eventId,
            action = capture.action, issuerContextId = capture.at.issuerContextId, at = capture.at.moment,
            newSessionId = capture.newSessionId, previousSessionId = capture.previousSessionId,
            explicitDeviceMove = capture.explicitDeviceMove, dependencies = capture.dependencies,
            throttle = throttleEvidence, denial = denial,
            access = access?.let { RuntimeAuthenticationEvidenceV1.encoded(ProtectedLocalSecurityCodec.encodeIssuance(it)) },
            refresh = refresh?.let { RuntimeAuthenticationEvidenceV1.encoded(LocalAuthenticationCodec.encodeRefresh(it)) },
            images = prefix + capture.images,
        )
        val bytes = RuntimeAuthenticationEvidenceCodec.encode(evidence)
        try { requestDigest = sha256(bytes) } finally { bytes.fill(0) }
        slot = FrameEvidenceSlot.Authentication.Completed(evidence)
        capture.images.clear()
    }

    internal fun captureProtectedImage(binding: ProtectedLocalBinding, plaintext: ByteArray) {
        frame.body()
        val approvalUse = approvalUseCapture
        val current = slot
        check(approvalUse == null || current !is FrameEvidenceSlot.InProgress)
        when (current) {
            is FrameEvidenceSlot.Authentication.InProgress -> {
                val c = current.capture
                check(binding.key.scope == c.scope && c.images.size < RuntimeAuthenticationEvidenceV1.MAX_IMAGES)
                c.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
            }
            is FrameEvidenceSlot.SessionRevocation.InProgress -> {
                val c = current.capture
                check(binding.key.scope == c.scope && c.images.size < RuntimeSessionRevocationHistoryEvidence.MAX_IMAGES)
                c.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
            }
            is FrameEvidenceSlot.EmployeePolicyUpdate.InProgress -> current.capture.captureImage(binding, sha256(plaintext))
            is FrameEvidenceSlot.AdministrationCancellation.InProgress -> {
                val c = current.capture
                check(
                    binding.key == ProtectedLocalRecordKey.AuthEvent(c.scope, c.requestId) &&
                        binding.revision == Revision(0) && c.images.size < RuntimeAdministrationCancellationEvidenceV1.MAX_IMAGES,
                )
                c.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
            }
            is FrameEvidenceSlot.EmployeeCreationCancellation.InProgress -> {
                val c = current.capture
                check(
                    binding.key == ProtectedLocalRecordKey.AuthEvent(c.scope, c.requestId) &&
                        binding.revision == Revision(0) && c.images.size < RuntimeEmployeeCreationCancellationEvidenceV1.MAX_IMAGES,
                )
                c.images += RuntimeAuthenticationImageV1.capture(binding, sha256(plaintext))
            }
            is FrameEvidenceSlot.DeviceRevocation.InProgress -> {
                val c = current.capture
                check(binding.key.scope == c.scope && c.images.size < RuntimeDeviceRevocationEvidenceV1.MAX_IMAGES)
                c.images += RuntimeDeviceRevocationImageV1.capture(binding, sha256(plaintext))
            }
            is FrameEvidenceSlot.AdditionalDeviceRevocation.InProgress -> current.capture.captureImage(binding, sha256(plaintext))
            is FrameEvidenceSlot.EmployeeCreation.InProgress -> current.capture.captureImage(binding, sha256(plaintext))
            is FrameEvidenceSlot.EmployeeProvisioning.InProgress -> current.capture.captureImage(binding, sha256(plaintext))
            is FrameEvidenceSlot.EmployeePolicyActivation.InProgress -> current.capture.captureImage(binding, sha256(plaintext))
            is FrameEvidenceSlot.DeviceAdmission.InProgress -> current.capture.captureImage(binding, sha256(plaintext))
            is FrameEvidenceSlot.ApprovalIssuance.InProgress -> {
                val c = current.capture
                check(c.images.size < 2)
                c.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
            }
            is FrameEvidenceSlot.ApprovalRetirement.InProgress -> {
                val c = current.capture
                check(
                    binding.key == ProtectedLocalRecordKey.AuthEvent(frame.coordinates.scope, c.event().eventId) &&
                        binding.revision == Revision(0) && c.images.isEmpty(),
                )
                c.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
            }
            is FrameEvidenceSlot.SerialPublication.InProgress -> {
                val c = current.capture
                check(
                    binding.key == ProtectedLocalRecordKey.AuthEvent(frame.coordinates.scope, c.requestId) &&
                        binding.revision == Revision(0) && c.images.isEmpty(),
                )
                c.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
            }
            else -> if (approvalUse != null) {
                check(approvalUse.images.size < 2)
                approvalUse.images += RuntimeApprovalImageV1.capture(binding, sha256(plaintext))
            }
        }
        if (binding.key is ProtectedLocalRecordKey.Admission) frame.markAdmissionImage()
    }

    private fun requireCleanSecurityAdminSlot(
        expectedPurpose: RuntimeWritePurposeV2,
        scope: BranchScope,
        actor: DomainId,
        reqId: DomainId,
        digest: PayloadDigest,
    ) {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && frame.securityTransaction != null && frame.view == null &&
                frame.writerActor == null && frame.originalInvocation == null && operationId == null &&
                finalDeadline == null && !finalDeadlineCaptured && throttleEvidence == null &&
                dependencyRows.isEmpty() && resources.isEmpty() && scope == frame.coordinates.scope &&
                purpose == expectedPurpose && actorId == actor && requestId == reqId && requestDigest == digest,
        )
    }

    internal fun beginSessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) {
        requireCleanSecurityAdminSlot(
            RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION, capture.scope, capture.actorId, capture.requestId, capture.semanticDigest,
        )
        check(capture.images.isEmpty())
        slot = FrameEvidenceSlot.SessionRevocation.InProgress(capture)
    }

    internal fun completeSessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.SessionRevocation.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        check(
            evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
                evidence.command.requestId == requestId && evidence.semanticDigest == requestDigest,
        )
        slot = FrameEvidenceSlot.SessionRevocation.Completed(evidence)
        capture.images.clear()
    }

    internal fun beginEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) {
        requireCleanSecurityAdminSlot(
            RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION, capture.scope, capture.actorId, capture.requestId, capture.semanticDigest,
        )
        check(capture.images.isEmpty())
        slot = FrameEvidenceSlot.EmployeePolicyUpdate.InProgress(capture)
    }

    internal fun completeEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.EmployeePolicyUpdate.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        check(
            evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
                evidence.requestId == requestId && evidence.semanticDigest == requestDigest,
        )
        slot = FrameEvidenceSlot.EmployeePolicyUpdate.Completed(evidence)
        capture.images.clear()
    }

    internal fun beginEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) {
        requireCleanSecurityAdminSlot(
            capture.purpose, capture.scope, capture.actorId, capture.requestId, capture.semanticDigest,
        )
        check(approvalUseCapture == null && capture.images.isEmpty())
        slot = FrameEvidenceSlot.EmployeeCreationCancellation.InProgress(capture)
    }

    internal fun completeEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.EmployeeCreationCancellation.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        val original = evidence.original()
        check(
            evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
                original.requestId == requestId && original.contentDigest == requestDigest,
        )
        slot = FrameEvidenceSlot.EmployeeCreationCancellation.Completed(evidence)
        capture.images.clear()
    }

    internal fun beginAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) {
        requireCleanSecurityAdminSlot(
            capture.purpose, capture.scope, capture.actorId, capture.requestId, capture.semanticDigest,
        )
        check(capture.images.isEmpty())
        slot = FrameEvidenceSlot.AdministrationCancellation.InProgress(capture)
    }

    internal fun completeAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.AdministrationCancellation.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        check(
            evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
                evidence.command.requestId == requestId && evidence.semanticDigest == requestDigest,
        )
        slot = FrameEvidenceSlot.AdministrationCancellation.Completed(evidence)
        capture.images.clear()
    }

    internal fun originalCohostDeviceRevocationOrigin(
        principal: LocalEmployeePrincipal,
        before: LocalDeviceAdmission,
    ): LocalDeviceAdmission? {
        frame.body()
        if (principal.scope != frame.coordinates.scope || principal.deviceId != frame.coordinates.deviceId ||
            before.scope != frame.coordinates.scope || before.deviceId != frame.coordinates.deviceId ||
            !before.admitted || before.revision != Revision(0)) return null
        val origin = frame.native.original.record.definition?.definition?.masterAdmission ?: return null
        val seed = frame.native.original.record.receipt?.core?.seeds?.admission ?: return null
        if (deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(origin)) != seed ||
            deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(before)) != seed) return null
        return origin
    }

    internal fun isAdditionalDeviceRevocationCaptureCandidate(
        principal: LocalEmployeePrincipal,
        operatorBefore: LocalDeviceAdmission,
        targetBefore: LocalDeviceAdmission,
    ): Boolean {
        frame.body()
        if (principal.scope != frame.coordinates.scope || principal.deviceId != frame.coordinates.deviceId ||
            operatorBefore.scope != frame.coordinates.scope || operatorBefore.deviceId != principal.deviceId ||
            !operatorBefore.admitted || operatorBefore.revision != Revision(0) ||
            targetBefore.scope != frame.coordinates.scope || targetBefore.deviceId == frame.coordinates.deviceId ||
            !targetBefore.admitted || (targetBefore.revision.value != 0L &&
                (targetBefore.revision.value < 2L || targetBefore.revision.value % 2L != 0L || targetBefore.revision.value == Long.MAX_VALUE))) return false
        return matchesOriginalCohostAdmissionBefore(
            principal.deviceId,
            deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(operatorBefore)),
        )
    }

    internal fun matchesOriginalCohostAdmissionBefore(deviceId: DomainId, digest: PayloadDigest): Boolean {
        if (deviceId != frame.coordinates.deviceId) return false
        val admission = frame.native.original.record.definition?.definition?.masterAdmission ?: return false
        val seed = frame.native.original.record.receipt?.core?.seeds?.admission ?: return false
        return admission.scope == frame.coordinates.scope && admission.deviceId == frame.coordinates.deviceId &&
            admission.admitted && admission.revision == Revision(0) && digest == seed &&
            deviceRevocationDigestV1(ProtectedLocalSecurityCodec.encodeAdmission(admission)) == seed
    }

    internal fun beginDeviceRevocation(capture: RuntimeDeviceRevocationCapture) {
        requireCleanSecurityAdminSlot(
            RuntimeWritePurposeV2.DEVICE_ADMINISTRATION, capture.scope, capture.actorId, capture.requestId, capture.semanticDigest,
        )
        check(capture.images.isEmpty())
        slot = FrameEvidenceSlot.DeviceRevocation.InProgress(capture)
    }

    internal fun completeDeviceRevocation(capture: RuntimeDeviceRevocationCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.DeviceRevocation.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        check(
            evidence.purpose == purpose && evidence.authorization.actorId == actorId &&
                evidence.command.requestId == requestId && evidence.semanticDigest == requestDigest &&
                evidence.command.targetId == frame.coordinates.deviceId,
        )
        slot = FrameEvidenceSlot.DeviceRevocation.Completed(evidence)
        capture.images.clear()
    }

    internal fun beginAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) {
        requireCleanSecurityAdminSlot(
            RuntimeWritePurposeV2.DEVICE_ADMINISTRATION, capture.scope, capture.actorId, capture.requestId, capture.semanticDigest,
        )
        check(
            approvalUseCapture == null && !approvalAttemptCompletion && capture.images.isEmpty() &&
                capture.expectedWrites in RuntimeDeviceRevocationEvidenceV2.MIN_IMAGES..RuntimeDeviceRevocationEvidenceV2.MAX_IMAGES &&
                capture.accountCount in 1..RuntimeDeviceRevocationEvidenceV2.MAX_ACCOUNTS &&
                capture.targetDeviceId != frame.coordinates.deviceId &&
                matchesOriginalCohostAdmissionBefore(capture.operatorDeviceId, capture.operatorAdmissionBeforeDigest),
        )
        slot = FrameEvidenceSlot.AdditionalDeviceRevocation.InProgress(capture)
    }

    internal fun completeAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.AdditionalDeviceRevocation.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        check(
            evidence.purpose == purpose && evidence.authorization.scope == frame.coordinates.scope &&
                evidence.authorization.actorId == actorId && evidence.command.requestId == requestId &&
                evidence.semanticDigest == requestDigest && evidence.command.targetId != frame.coordinates.deviceId &&
                matchesOriginalCohostAdmissionBefore(evidence.authorization.deviceId, evidence.authorization.dependencies.admission),
        )
        slot = FrameEvidenceSlot.AdditionalDeviceRevocation.Completed(evidence)
        capture.images.clear()
    }

    internal fun beginEmployeeCreation(capture: RuntimeDelegatedEmployeeCreationCapture) {
        requireCleanSecurityAdminSlot(
            RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION, capture.scope, capture.actorId, capture.requestId, capture.semanticDigest,
        )
        check(approvalUseCapture == null)
        capture.requireReadyForSealing()
        slot = FrameEvidenceSlot.EmployeeCreation.InProgress(capture)
    }

    internal fun completeEmployeeCreation(capture: RuntimeDelegatedEmployeeCreationCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.EmployeeCreation.InProgress
        check(current != null && current.capture === capture)
        val evidence = capture.evidence()
        val original = evidence.original()
        check(
            purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION && operationId == null &&
                actorId == original.operatorId && requestId == original.requestId && requestDigest == original.contentDigest,
        )
        slot = FrameEvidenceSlot.EmployeeCreation.Completed(evidence)
    }

    private fun requireCleanProvisioningSlot(scope: BranchScope, nativeFrameId: DomainId) {
        frame.body()
        check(
            slot is FrameEvidenceSlot.None && frame.securityTransaction != null && frame.view == null &&
                frame.writerActor == null && frame.originalInvocation == null && operationId == null && actorId == null &&
                requestId == frame.native.frameId && requestDigest == frame.native.original.recordDigest &&
                purpose == RuntimeWritePurposeV2.PROVISIONING && finalDeadline == null && !finalDeadlineCaptured &&
                throttleEvidence == null && dependencyRows.isEmpty() && resources.isEmpty() &&
                scope == frame.coordinates.scope && nativeFrameId == frame.native.frameId,
        )
    }

    internal fun beginEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) {
        requireCleanProvisioningSlot(capture.scope, capture.native.frameId)
        check(
            capture.images.isEmpty() && capture.request.action == LocalProvisioningAction.PROVISION_ACCOUNT &&
                capture.request.targetId != frame.coordinates.firstActorId,
        )
        slot = FrameEvidenceSlot.EmployeeProvisioning.InProgress(capture, capture.native)
        requestId = capture.request.requestId
        requestDigest = capture.request.contentDigest
    }

    internal fun completeEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.EmployeeProvisioning.InProgress
        check(current != null && current.capture === capture && current.nativeFrame === capture.native)
        val evidence = capture.evidence()
        check(
            purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                evidence.request.scope == frame.coordinates.scope && evidence.request.requestId == requestId &&
                evidence.request.contentDigest == requestDigest,
        )
        slot = FrameEvidenceSlot.EmployeeProvisioning.Completed(evidence, current.nativeFrame)
        capture.images.clear()
    }

    internal fun beginEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) {
        requireCleanProvisioningSlot(capture.scope, capture.native.frameId)
        check(capture.images.isEmpty() && capture.request.action == LocalProvisioningAction.ACTIVATE_POLICY)
        slot = FrameEvidenceSlot.EmployeePolicyActivation.InProgress(capture, capture.native)
        requestId = capture.request.requestId
        requestDigest = capture.request.contentDigest
    }

    internal fun completeEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.EmployeePolicyActivation.InProgress
        check(current != null && current.capture === capture && current.nativeFrame === capture.native)
        val evidence = capture.evidence()
        check(
            purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                evidence.request.scope == frame.coordinates.scope && evidence.request.requestId == requestId &&
                evidence.request.contentDigest == requestDigest,
        )
        slot = FrameEvidenceSlot.EmployeePolicyActivation.Completed(evidence, current.nativeFrame)
        capture.images.clear()
    }

    internal fun beginDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) {
        requireCleanProvisioningSlot(capture.scope, capture.native.frameId)
        check(
            approvalUseCapture == null && !approvalAttemptCompletion && capture.images.isEmpty() &&
                capture.request.action == LocalProvisioningAction.ADMIT_DEVICE &&
                capture.request.targetId != frame.coordinates.deviceId,
        )
        slot = FrameEvidenceSlot.DeviceAdmission.InProgress(capture, capture.native)
        requestId = capture.request.requestId
        requestDigest = capture.request.contentDigest
    }

    internal fun completeDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) {
        frame.body()
        val current = slot as? FrameEvidenceSlot.DeviceAdmission.InProgress
        check(current != null && current.capture === capture && current.nativeFrame === capture.native)
        val evidence = capture.evidence()
        check(
            purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                evidence.request.scope == frame.coordinates.scope && evidence.request.requestId == requestId &&
                evidence.request.contentDigest == requestDigest,
        )
        slot = FrameEvidenceSlot.DeviceAdmission.Completed(evidence, current.nativeFrame)
        capture.images.clear()
    }

    internal fun recordDependency(fields: List<String>) {
        frame.body()
        requireNoAdminOrProvisioningSlot()
        val encoded = frame(fields.map(String::encodeToByteArray))
        dependencyBytes = historyAddV2(dependencyBytes, encoded.size.toLong() + 4, RuntimeHistoryProfileV2.MAX_CAPSULE_BYTES.toLong())
        dependencyRows += encoded
    }

    internal fun recordAggregate(key: AggregateKey, value: StoredAggregate?) = recordDependency(
        listOf("aggregate", key.kind, key.id.value, value?.revision?.value?.toString() ?: "absent", value?.schema ?: "", value?.digest?.value ?: ""),
    )

    internal fun recordClaim(key: ClaimKey, value: DomainId?) = recordDependency(
        listOf("claim", key.namespace, key.key, value?.value ?: "absent"),
    )

    private class LiteralDependency(private val wire: ByteArray) {
        override fun equals(other: Any?): Boolean = other is LiteralDependency && wire.contentEquals(other.wire)
        override fun hashCode(): Int = wire.contentHashCode()
    }

    private fun frameRetailRefundDependencies(): ByteArray {
        if (dependencyRows.size <= MAX_FRAMED_FIELDS) return frame(dependencyRows).also {
            if (retainedOriginalReadProfileEnabled())
                reportRetainedOriginalReadProfile("POS_REFUND_NATIVE_DEPENDENCY_BOUND before=${dependencyRows.size} after=${dependencyRows.size}")
        }
        val aggregate = frame(listOf("aggregate".encodeToByteArray()))
        val claim = frame(listOf("claim".encodeToByteArray()))
        val literalReads = HashSet<LiteralDependency>()
        val rows = dependencyRows.filter { row ->
            val literal = row.hasPrefix(aggregate) || row.hasPrefix(claim)
            !literal || literalReads.add(LiteralDependency(row))
        }
        return frame(rows).also {
            if (retainedOriginalReadProfileEnabled()) {
                reportRetainedOriginalReadProfile("POS_REFUND_NATIVE_DEPENDENCY_COMPACTION before=${dependencyRows.size} after=${rows.size}")
                reportRetainedOriginalReadProfile("POS_REFUND_NATIVE_DEPENDENCY_BOUND before=${dependencyRows.size} after=${rows.size}")
            }
        }
    }

    private fun ByteArray.hasPrefix(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    internal fun originalBusinessPublications(caller: TransactionView, context: CoroutineContext): NativeCompanyBusinessPublicationSnapshot? {
        frame.body()
        context.ensureActive()
        check(
            context == frame.coroutineContext && frame.view === caller && frame.writerActor != null &&
                frame.originalInvocation == null &&
                slot !is FrameEvidenceSlot.EmployeeCreation && slot !is FrameEvidenceSlot.EmployeeProvisioning &&
                slot !is FrameEvidenceSlot.EmployeePolicyActivation && slot !is FrameEvidenceSlot.DeviceAdmission,
        )
        val observation = frame.native.originalBusinessPublicationObservation ?: return null
        if (businessPublications == null) {
            check(observation.frameId == frame.native.frameId && observation.originalAnchorDigest == frame.native.original.recordDigest)
            recordDependency(observation.dependencyFields())
            businessPublications = observation
        } else check(businessPublications === observation)
        return observation.snapshot
    }

    internal fun captureInstallation(snapshot: LocalBranchInstallationSnapshotV2, receipt: LocalBranchInstallationReceiptV2) {
        frame.body()
        requireNoApprovalRetirement()
        requireNoAdminOrProvisioningSlot()
        check(
            slot is FrameEvidenceSlot.None && frame.native.original.record.parent == null &&
                frame.native.original.record.definition?.definitionDigest == snapshot.definitionDigest,
        )
        purpose = RuntimeWritePurposeV2.ORIGINAL_INSTALLATION
        requestId = snapshot.definition.originalRequestId
        requestDigest = snapshot.definitionDigest
        actorId = null
        operationId = null
        resources = emptyList()
        slot = FrameEvidenceSlot.Installation(
            snapshot.copyWireBytes(),
            LocalBranchInstallationCodecV2.encodeReceipt(receipt),
            receipt,
        )
    }

    internal fun captureNativeOriginal(
        plan: NativeOriginalImportPlan,
        projection: NativeOriginalProjection,
        provenance: NativeOriginalJournalProvenanceV1,
    ) {
        frame.body()
        check(slot is FrameEvidenceSlot.None && frame.originalInvocation != null && finalDeadline == null)
        slot = FrameEvidenceSlot.NativeOriginal(
            RuntimeNativeOriginalImportCapture.capture(
                plan, projection, checkNotNull(frame.originalInvocation), checkNotNull(frame.originalLease), provenance,
            ),
        )
        operationId = DomainId(plan.operationId.value)
        requestId = checkNotNull(operationId)
        actorId = plan.originalActorId
        requestDigest = plan.semanticDigest
        resources = projection.resources.sortedWith(compareBy({ it.kind.name }, { it.resourceId.value })).map {
            RuntimeHistoryCodecV2.originalResource(RecoveryResourceSelector.Resource(it), true, plan.semanticDigest)
        }
    }

    internal fun captureFinalDeadlineNow(operation: OperationId, digest: PayloadDigest, deadline: UtcInstant, finalWall: UtcInstant) {
        check(
            frame.isFinishedPhase() && slot is FrameEvidenceSlot.Command && frame.originalInvocation == null &&
                purpose == RuntimeWritePurposeV2.COMMAND_APPLY && !finalDeadlineCaptured,
        )
        val declaration = checkNotNull(finalDeadline)
        check(
            declaration.originalOperationId.value == operation.value && declaration.originalRequestId == requestId &&
                declaration.originalOperationId == operationId && declaration.originalRequestDigest == digest &&
                digest == requestDigest && declaration.mustCommitBefore == deadline && finalWall < deadline,
        )
        frame.owner.captureFinalDeadlineNow(frame, finalWall)
        finalDeadlineCaptured = true
    }

    private fun requireBranchUnchanged(branch: BranchRow) {
        val parent = frame.originalParent
        check(
            branch.epoch == parent.commandEpoch && branch.sequence == parent.commandSequence &&
                PayloadDigest(branch.journalHash) == parent.commandDigest &&
                RuntimeHistoryCodecV2.roleCommitment(branch) == parent.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(branch) == parent.recoveryCommitment,
        )
    }

    internal fun verifyCapturedEvidence(
        changes: Long,
        branch: BranchRow,
        commandAuthorization: RuntimeCommandAuthorizationEvidenceV1?,
        approvedCommand: RuntimeApprovedCommandEvidenceV1?,
        nativeOriginal: RuntimeNativeOriginalImportEvidenceV1?,
    ) {
        val coords = frame.coordinates
        when (val active = slot) {
            FrameEvidenceSlot.None, is FrameEvidenceSlot.Installation -> Unit
            is FrameEvidenceSlot.InProgress -> error("Unfinished capture cannot be prepared")
            is FrameEvidenceSlot.NativeOriginal -> {
                val ev = checkNotNull(nativeOriginal)
                check(
                    frame.originalInvocation != null && throttleEvidence == null &&
                        purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
                        ev.producer.operationId.value == operationId?.value &&
                        ev.producer.originalActorId == actorId && ev.producer.semanticDigest == requestDigest,
                )
            }
            is FrameEvidenceSlot.Command -> {
                val ev = checkNotNull(commandAuthorization)
                check(
                    ev.purposeTag == purpose.tag && ev.operationId.value == operationId?.value &&
                        ev.operationId.value == requestId.value && ev.semanticDigest == requestDigest &&
                        ev.authorization.actorId == actorId && throttleEvidence == null && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.ApprovalIssuance.Completed -> {
                val ev = active.evidence
                check(
                    purpose == RuntimeWritePurposeV2.APPROVAL_ISSUE && ev.requestor.actorId == actorId &&
                        ev.approvalId == requestId && ev.value().issueRequestDigest == requestDigest &&
                        changes == 4L && operationId == null && finalDeadline == null &&
                        frame.originalInvocation == null && resources.isEmpty(),
                )
            }
            is FrameEvidenceSlot.ApprovalRetirement.Completed -> {
                val ev = active.evidence
                val parent = frame.originalParent
                check(
                    purpose == RuntimeWritePurposeV2.APPROVAL_RETIRE && ev.requestor.scope == coords.scope &&
                        ev.requestor.actorId == actorId && ev.retirementId() == requestId &&
                        runtimeApprovalDigest(ev.value()) == requestDigest &&
                        ev.nativeRecordDigest == frame.native.original.recordDigest &&
                        ev.beforeHistorySequence == parent.historySequence && ev.beforeHistoryDigest == parent.historyDigest &&
                        ev.beforeCommandEpoch.value == parent.commandEpoch &&
                        ev.beforeCommandSequence.value == parent.commandSequence && ev.beforeCommandDigest == parent.commandDigest &&
                        changes == 1L && operationId == null && resources.isEmpty() &&
                        approvalUseCapture == null && !approvalAttemptCompletion && throttleEvidence == null &&
                        finalDeadline == null && frame.originalInvocation == null,
                )
                requireBranchUnchanged(branch)
            }
            is FrameEvidenceSlot.SerialPublication.Completed -> {
                val ev = active.evidence
                check(
                    purpose == RuntimeWritePurposeV2.SERIAL_PUBLICATION_REQUEST && ev.requestValue().scope == coords.scope &&
                        ev.authorization.actorId == actorId && ev.requestValue().requestId == requestId &&
                        ev.semanticDigest == requestDigest && changes == 1L && operationId == null && resources.isEmpty() &&
                        approvalUseCapture == null && !approvalAttemptCompletion && throttleEvidence == null &&
                        finalDeadline == null && frame.originalInvocation == null,
                )
                requireBranchUnchanged(branch)
            }
            is FrameEvidenceSlot.MasterLifecycle -> {
                val ev = active.evidence
                check(
                    purpose == RuntimeWritePurposeV2.ROLE_TRANSITION && ev.scope == coords.scope && ev.actorId == actorId &&
                        ev.eventId == requestId && ev.requestDigest == requestDigest && ev.installationId == coords.installationId &&
                        ev.coordinatesDigest == lifecycleCoordinatesDigest(coords) && changes == 1L && operationId == null &&
                        resources.isEmpty() && approvalUseCapture == null && !approvalAttemptCompletion &&
                        throttleEvidence == null && finalDeadline == null && frame.originalInvocation == null,
                )
                requireBranchUnchanged(branch)
            }
            is FrameEvidenceSlot.SessionRevocation.Completed -> {
                val ev = active.evidence
                check(
                    ev.purpose == purpose && ev.authorization.scope == coords.scope && ev.authorization.actorId == actorId &&
                        ev.command.requestId == requestId && ev.semanticDigest == requestDigest &&
                        changes == RuntimeSessionRevocationHistoryEvidence.MAX_IMAGES.toLong() &&
                        dependencyRows.isEmpty() && resources.isEmpty() && operationId == null &&
                        throttleEvidence == null && finalDeadline == null && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.EmployeePolicyUpdate.Completed -> {
                val ev = active.evidence
                check(
                    ev.purpose == purpose && ev.authorization.scope == coords.scope && ev.authorization.actorId == actorId &&
                        ev.requestId == requestId && ev.semanticDigest == requestDigest &&
                        changes == ev.images.size.toLong() && dependencyRows.isEmpty() && resources.isEmpty() &&
                        operationId == null && throttleEvidence == null && finalDeadline == null && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.AdministrationCancellation.Completed -> {
                val ev = active.evidence
                check(
                    ev.purpose == purpose && ev.authorization.scope == coords.scope && ev.authorization.actorId == actorId &&
                        ev.command.requestId == requestId && ev.semanticDigest == requestDigest &&
                        changes == RuntimeAdministrationCancellationEvidenceV1.MAX_IMAGES.toLong() &&
                        dependencyRows.isEmpty() && resources.isEmpty() && operationId == null &&
                        throttleEvidence == null && finalDeadline == null && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.EmployeeCreationCancellation.Completed -> {
                val ev = active.evidence
                check(
                    ev.purpose == purpose && ev.authorization.scope == coords.scope && ev.authorization.actorId == actorId &&
                        ev.original().requestId == requestId && ev.original().contentDigest == requestDigest &&
                        changes == RuntimeEmployeeCreationCancellationEvidenceV1.MAX_IMAGES.toLong() &&
                        dependencyRows.isEmpty() && resources.isEmpty() && operationId == null &&
                        throttleEvidence == null && finalDeadline == null && frame.originalInvocation == null &&
                        approvedCommand == null && approvalUseCapture == null,
                )
            }
            is FrameEvidenceSlot.DeviceRevocation.Completed -> {
                val ev = active.evidence
                check(
                    ev.purpose == purpose && ev.authorization.scope == coords.scope && ev.authorization.actorId == actorId &&
                        ev.command.targetId == coords.deviceId && ev.command.requestId == requestId &&
                        ev.semanticDigest == requestDigest && changes == ev.images.size.toLong() &&
                        changes in RuntimeDeviceRevocationEvidenceV1.MIN_IMAGES.toLong()..RuntimeDeviceRevocationEvidenceV1.MAX_IMAGES.toLong() &&
                        dependencyRows.isEmpty() && resources.isEmpty() && operationId == null &&
                        throttleEvidence == null && finalDeadline == null && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.AdditionalDeviceRevocation.Completed -> {
                val ev = active.evidence
                check(
                    ev.purpose == purpose && ev.authorization.scope == coords.scope && ev.authorization.actorId == actorId &&
                        ev.command.targetId != coords.deviceId && ev.command.requestId == requestId &&
                        matchesOriginalCohostAdmissionBefore(ev.authorization.deviceId, ev.authorization.dependencies.admission) &&
                        ev.semanticDigest == requestDigest && changes == ev.images.size.toLong() &&
                        changes in RuntimeDeviceRevocationEvidenceV2.MIN_IMAGES.toLong()..RuntimeDeviceRevocationEvidenceV2.MAX_IMAGES.toLong() &&
                        dependencyRows.isEmpty() && resources.isEmpty() && operationId == null &&
                        throttleEvidence == null && finalDeadline == null && !finalDeadlineCaptured &&
                        frame.originalInvocation == null && approvalUseCapture == null && !approvalAttemptCompletion,
                )
                requireBranchUnchanged(branch)
            }
            is FrameEvidenceSlot.Authentication.Completed -> {
                val ev = active.evidence
                check(
                    ev.purpose == purpose && ev.actorId == actorId && ev.eventId == requestId &&
                        changes == ev.images.size.toLong() && dependencyRows.isEmpty() && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.EmployeeCreation.Completed -> {
                val ev = active.evidence
                val original = ev.original()
                ev.validateStructure()
                check(
                    purpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION && actorId == original.operatorId &&
                        operationId == null && original.scope == coords.scope && requestId == original.requestId &&
                        requestDigest == original.contentDigest && changes == ev.images.size.toLong() &&
                        dependencyRows.isEmpty() && resources.isEmpty() && throttleEvidence == null &&
                        finalDeadline == null && frame.originalInvocation == null && approvalUseCapture == null,
                )
                requireBranchUnchanged(branch)
            }
            is FrameEvidenceSlot.EmployeeProvisioning.Completed -> {
                val ev = active.evidence
                check(
                    purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                        ev.request.scope == coords.scope && ev.request.requestId == requestId &&
                        ev.request.contentDigest == requestDigest && changes == ev.images.size.toLong() &&
                        active.nativeFrame.frameId == frame.native.frameId && dependencyRows.isEmpty() &&
                        resources.isEmpty() && throttleEvidence == null && finalDeadline == null && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.EmployeePolicyActivation.Completed -> {
                val ev = active.evidence
                check(
                    purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                        ev.request.scope == coords.scope && ev.request.requestId == requestId &&
                        ev.request.contentDigest == requestDigest && changes == ev.images.size.toLong() &&
                        changes in 2L..3L && active.nativeFrame.frameId == frame.native.frameId &&
                        dependencyRows.isEmpty() && resources.isEmpty() && throttleEvidence == null &&
                        finalDeadline == null && frame.originalInvocation == null,
                )
            }
            is FrameEvidenceSlot.DeviceAdmission.Completed -> {
                val ev = active.evidence
                check(
                    purpose == RuntimeWritePurposeV2.PROVISIONING && actorId == null && operationId == null &&
                        ev.request.action == LocalProvisioningAction.ADMIT_DEVICE &&
                        ev.request.scope == coords.scope && ev.request.requestId == requestId &&
                        ev.request.contentDigest == requestDigest && changes == ev.images.size.toLong() &&
                        when (ev) {
                            is LocalDeviceAdmissionEffectEvidence -> changes in 3L..4098L
                            is LocalDeviceReadmissionEffectEvidenceV1 ->
                                if (ev.readmission.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL) changes == 2L
                                else changes in 3L..4098L
                        } && active.nativeFrame.frameId == frame.native.frameId &&
                        dependencyRows.isEmpty() && resources.isEmpty() && throttleEvidence == null &&
                        finalDeadline == null && frame.originalInvocation == null &&
                        approvalUseCapture == null && !approvalAttemptCompletion,
                )
                requireBranchUnchanged(branch)
            }
        }
    }

    internal fun verifyRowImagesBeforeTip(
        ordinal: Int,
        table: RuntimeHistoryTableV2,
        captured: RuntimeHistoryCaptureRowV2,
        before: NativeHistoryPhysicalRowV2?,
        after: NativeHistoryPhysicalRowV2?,
        selectedKey: ByteArray,
        approvedCommand: RuntimeApprovedCommandEvidenceV1?,
        throttleChanges: List<PersistentThrottleState>,
        cursor: RowImageVerifyCursor,
    ): RuntimeApprovalImageV1? {
        val coords = frame.coordinates
        val active = slot
        val approvalImage = when {
            active is FrameEvidenceSlot.ApprovalIssuance.Completed && ordinal >= 2 ->
                active.evidence.images.getOrNull(ordinal - 2) ?: error("Approval issuance image missing")
            active is FrameEvidenceSlot.ApprovalRetirement.Completed ->
                active.evidence.images.getOrNull(ordinal) ?: error("Retirement image missing")
            active is FrameEvidenceSlot.SerialPublication.Completed ->
                active.evidence.images.getOrNull(ordinal) ?: error("Serial requester image missing")
            approvedCommand != null && table.protectedTable != null ->
                approvedCommand.approvalUse.images.getOrNull(cursor.approvalUseImageAt++) ?: error("Unexpected protected approval mutation")
            else -> null
        }
        if (active is FrameEvidenceSlot.ApprovalIssuance.Completed && ordinal < 2) {
            val expected = active.evidence.throttle.changed()[ordinal]
            val expectedKey = runtimeThrottleKey(expected.key)
            try {
                check(
                    table == RuntimeHistoryTableV2.THROTTLE && captured.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag &&
                        expectedKey.contentEquals(selectedKey) && before != null && after != null &&
                        RuntimeHistoryRowViewV2(after).number("revision") == expected.revision.value,
                )
            } finally { expectedKey.fill(0) }
        }
        approvalImage?.let { expected ->
            val expectedKey = expected.key(coords.scope)
            try {
                check(
                    table == expected.table && captured.mutationKind == expected.mutation.tag && expectedKey.contentEquals(selectedKey) &&
                        after != null && (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT),
                )
                val row = RuntimeHistoryRowViewV2(after)
                check(
                    row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                        row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                        row.text("keyId") == coords.storageKeyId.value,
                )
                if (before != null) check(RuntimeHistoryRowViewV2(before).number("revision") == 0L)
            } finally { expectedKey.fill(0) }
        }
        when (active) {
            is FrameEvidenceSlot.EmployeePolicyUpdate.Completed -> {
                val expected = active.evidence.images[ordinal]
                val expectedKey = expected.key(coords.scope)
                try {
                    check(
                        table == expected.table && captured.mutationKind == expected.mutation.tag &&
                            expectedKey.contentEquals(selectedKey) && after != null &&
                            (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT),
                    )
                    val row = RuntimeHistoryRowViewV2(after)
                    check(
                        row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                            row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                            row.text("keyId") == coords.storageKeyId.value,
                    )
                } finally { expectedKey.fill(0) }
            }
            is FrameEvidenceSlot.Authentication.Completed -> verifyAuthImage(active.evidence.images[ordinal], table, captured, before, after, selectedKey)
            is FrameEvidenceSlot.SessionRevocation.Completed -> verifyAuthImage(active.evidence.images[ordinal], table, captured, before, after, selectedKey)
            is FrameEvidenceSlot.AdministrationCancellation.Completed -> verifyAuthImage(active.evidence.images[ordinal], table, captured, before, after, selectedKey)
            is FrameEvidenceSlot.EmployeeCreationCancellation.Completed -> verifyAuthImage(active.evidence.images[ordinal], table, captured, before, after, selectedKey)
            is FrameEvidenceSlot.DeviceRevocation.Completed -> verifyDeviceRevocationImage(
                active.evidence.images[ordinal], active.evidence.command.expectedRevision,
                { id -> active.evidence.accounts.single { it.actorId == id }.accountRevision },
                table, captured, before, after, selectedKey,
            )
            is FrameEvidenceSlot.AdditionalDeviceRevocation.Completed -> {
                val expected = active.evidence.images[ordinal]
                verifyDeviceRevocationImage(
                    expectedKey = expected.key(coords.scope),
                    expectedTable = expected.table,
                    expectedMutation = expected.mutation,
                    expectedRevision = expected.revision,
                    expectedRecordId = expected.recordId,
                    expectedAdmissionRevision = active.evidence.command.expectedRevision,
                    accountRevisionFor = { id -> active.evidence.accounts.single { it.actorId == id }.accountRevision },
                    table = table,
                    captured = captured,
                    before = before,
                    after = after,
                    selectedKey = selectedKey,
                )
            }
            is FrameEvidenceSlot.EmployeeCreation.Completed -> {
                val expected = active.evidence.images[ordinal]
                val expectedKey = expected.key(coords.scope)
                try {
                    check(
                        table == expected.table && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                            expectedKey.contentEquals(selectedKey) && before == null && after != null && captured.beforeRowId == null,
                    )
                    val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                    check(
                        row.number("revision") == 0L && row.number("schemaVersion") == 1L && row.number("formatVersion") == 1L &&
                            row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM && row.text("keyId") == coords.storageKeyId.value,
                    )
                } finally { expectedKey.fill(0) }
            }
            is FrameEvidenceSlot.EmployeeProvisioning.Completed -> {
                val expected = active.evidence.images[ordinal]
                val expectedKey = expected.runtimeKey(coords.scope)
                try {
                    check(
                        table.protectedTable == expected.table && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                            expectedKey.contentEquals(selectedKey) && before == null && after != null && captured.beforeRowId == null,
                    )
                    val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                    check(
                        row.number("revision") == 0L && row.number("schemaVersion") == 1L && row.number("formatVersion") == 1L &&
                            row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM && row.text("keyId") == coords.storageKeyId.value,
                    )
                } finally { expectedKey.fill(0) }
            }
            is FrameEvidenceSlot.DeviceAdmission.Completed -> {
                val proof = active.evidence
                val expected = proof.images[ordinal]
                val expectedKey = expected.runtimeDeviceAdmissionKey(coords.scope)
                try {
                    when (proof) {
                        is LocalDeviceAdmissionEffectEvidence -> {
                            check(
                                table.protectedTable == expected.table && captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                                    expectedKey.contentEquals(selectedKey) && before == null && after != null && captured.beforeRowId == null,
                            )
                            check(RuntimeHistoryRowViewV2(checkNotNull(after)).number("revision") == 0L)
                        }
                        is LocalDeviceReadmissionEffectEvidenceV1 -> {
                            check(table.protectedTable == expected.table && expectedKey.contentEquals(selectedKey) && after != null)
                            when (expected.mutation) {
                                LocalDeviceReadmissionMutationV1.INSERT -> check(
                                    expected.revision == Revision(0) &&
                                        captured.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                                        before == null && captured.beforeRowId == null,
                                )
                                LocalDeviceReadmissionMutationV1.UPDATE -> {
                                    val input = proof.readmission
                                    check(
                                        input.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL &&
                                            expected.table == ProtectedLocalTable.ADMISSION && expected.revision == input.admission.revision &&
                                            captured.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag && before != null &&
                                            captured.beforeRowId == before.rowId && before.rowId == checkNotNull(after).rowId,
                                    )
                                    val priorRow = RuntimeHistoryRowViewV2(checkNotNull(before))
                                    check(
                                        priorRow.number("revision") == input.retiredAdmission.revision.value &&
                                            priorRow.number("schemaVersion") == 1L && priorRow.number("formatVersion") == 1L &&
                                            priorRow.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                                            priorRow.text("keyId") == coords.storageKeyId.value,
                                    )
                                    val declaredBefore = ProtectedLocalSecurityCodec.encodeAdmission(input.retiredAdmission)
                                    try { check(expected.beforeDigest == sha256(declaredBefore)) } finally { declaredBefore.fill(0) }
                                }
                            }
                            check(RuntimeHistoryRowViewV2(checkNotNull(after)).number("revision") == expected.revision.value)
                        }
                    }
                    val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                    check(
                        row.number("schemaVersion") == 1L && row.number("formatVersion") == 1L &&
                            row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM && row.text("keyId") == coords.storageKeyId.value,
                    )
                } finally { expectedKey.fill(0) }
            }
            is FrameEvidenceSlot.EmployeePolicyActivation.Completed -> {
                val expected = active.evidence.images[ordinal]
                val expectedKey = expected.runtimePolicyKey(coords.scope)
                try {
                    val insert = expected.table == ProtectedLocalTable.AUTH_EVENT
                    check(
                        table.protectedTable == expected.table &&
                            captured.mutationKind == (if (insert) RuntimeHistoryMutationKindV2.INSERT.tag else RuntimeHistoryMutationKindV2.UPDATE.tag) &&
                            expectedKey.contentEquals(selectedKey) && after != null && (before == null) == insert,
                    )
                    val row = RuntimeHistoryRowViewV2(checkNotNull(after))
                    check(
                        row.number("revision") == expected.revision.value && row.number("schemaVersion") == 1L &&
                            row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                            row.text("keyId") == coords.storageKeyId.value,
                    )
                    if (!insert) check(RuntimeHistoryRowViewV2(checkNotNull(before)).number("revision") == expected.revision.value - 1L)
                } finally { expectedKey.fill(0) }
            }
            else -> Unit
        }
        if (cursor.throttleOnly) {
            val expectedKey = runtimeThrottleKey(throttleChanges[ordinal].key)
            try {
                cursor.throttleOnly = table == RuntimeHistoryTableV2.THROTTLE &&
                    captured.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag && expectedKey.contentEquals(selectedKey)
            } finally { expectedKey.fill(0) }
        }
        return approvalImage
    }

    private fun verifyAuthImage(
        expected: RuntimeAuthenticationImageV1,
        table: RuntimeHistoryTableV2,
        captured: RuntimeHistoryCaptureRowV2,
        before: NativeHistoryPhysicalRowV2?,
        after: NativeHistoryPhysicalRowV2?,
        selectedKey: ByteArray,
    ) {
        val expectedKey = expected.key(frame.coordinates.scope)
        try {
            check(
                table == expected.table && captured.mutationKind == expected.mutation.tag &&
                    expectedKey.contentEquals(selectedKey) && after != null &&
                    (before == null) == (expected.mutation == RuntimeHistoryMutationKindV2.INSERT),
            )
        } finally { expectedKey.fill(0) }
    }

    private fun verifyDeviceRevocationImage(
        expected: RuntimeDeviceRevocationImageV1,
        expectedAdmissionRevision: Revision,
        accountRevisionFor: (DomainId) -> Revision,
        table: RuntimeHistoryTableV2,
        captured: RuntimeHistoryCaptureRowV2,
        before: NativeHistoryPhysicalRowV2?,
        after: NativeHistoryPhysicalRowV2?,
        selectedKey: ByteArray,
    ) = verifyDeviceRevocationImage(
        expectedKey = expected.key(frame.coordinates.scope),
        expectedTable = expected.table,
        expectedMutation = expected.mutation,
        expectedRevision = expected.revision,
        expectedRecordId = expected.recordId,
        expectedAdmissionRevision = expectedAdmissionRevision,
        accountRevisionFor = accountRevisionFor,
        table = table,
        captured = captured,
        before = before,
        after = after,
        selectedKey = selectedKey,
    )

    private fun verifyDeviceRevocationImage(
        expectedKey: ByteArray,
        expectedTable: RuntimeHistoryTableV2,
        expectedMutation: RuntimeHistoryMutationKindV2,
        expectedRevision: Revision,
        expectedRecordId: DomainId,
        expectedAdmissionRevision: Revision,
        accountRevisionFor: (DomainId) -> Revision,
        table: RuntimeHistoryTableV2,
        captured: RuntimeHistoryCaptureRowV2,
        before: NativeHistoryPhysicalRowV2?,
        after: NativeHistoryPhysicalRowV2?,
        selectedKey: ByteArray,
    ) {
        try {
            check(
                table == expectedTable && captured.mutationKind == expectedMutation.tag &&
                    expectedKey.contentEquals(selectedKey) && after != null &&
                    (before == null) == (expectedMutation == RuntimeHistoryMutationKindV2.INSERT),
            )
            val row = RuntimeHistoryRowViewV2(checkNotNull(after))
            check(
                row.number("revision") == expectedRevision.value && row.number("schemaVersion") == 1L &&
                    row.number("formatVersion") == 1L && row.text("algorithm") == ProtectedLocalStorageFormat.ALGORITHM &&
                    row.text("keyId") == frame.coordinates.storageKeyId.value,
            )
            if (before != null) {
                val revision = if (table == RuntimeHistoryTableV2.ADMISSION) expectedAdmissionRevision
                else accountRevisionFor(expectedRecordId)
                check(RuntimeHistoryRowViewV2(before).number("revision") == revision.value)
            }
        } finally { expectedKey.fill(0) }
    }

    internal fun verifyPriorTipForSlot(
        ordinal: Int,
        table: RuntimeHistoryTableV2,
        prior: RuntimeHistoryRowTipRowV2?,
        approvalImage: RuntimeApprovalImageV1?,
    ) {
        approvalImage?.let { expected ->
            if (expected.mutation == RuntimeHistoryMutationKindV2.INSERT) check(prior == null)
            else check(prior?.version == 1L)
        }
        when (val active = slot) {
            is FrameEvidenceSlot.EmployeeProvisioning.Completed,
            is FrameEvidenceSlot.AdministrationCancellation.Completed,
            is FrameEvidenceSlot.EmployeeCreationCancellation.Completed -> check(prior == null)
            is FrameEvidenceSlot.DeviceAdmission.Completed -> {
                val admissionUpdate = active.evidence.images[ordinal].takeIf { it.mutation == LocalDeviceReadmissionMutationV1.UPDATE }
                if (admissionUpdate == null) check(prior == null)
                else check(
                    table == RuntimeHistoryTableV2.ADMISSION && prior?.version == admissionUpdate.revision.value &&
                        (active.evidence as? LocalDeviceReadmissionEffectEvidenceV1)?.readmission?.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL,
                )
            }
            is FrameEvidenceSlot.DeviceRevocation.Completed -> {
                if (table == RuntimeHistoryTableV2.AUTH_EVENT) check(prior == null)
            }
            is FrameEvidenceSlot.AdditionalDeviceRevocation.Completed -> {
                if (table == RuntimeHistoryTableV2.AUTH_EVENT) check(prior == null)
                if (table == RuntimeHistoryTableV2.ADMISSION) check(prior?.version == active.evidence.command.expectedRevision.value + 1L)
            }
            is FrameEvidenceSlot.EmployeePolicyActivation.Completed -> {
                if (table == RuntimeHistoryTableV2.AUTH_EVENT) check(prior == null)
                val expected = active.evidence.images[ordinal]
                if (expected.table != ProtectedLocalTable.AUTH_EVENT) check(prior?.version == expected.revision.value)
            }
            else -> Unit
        }
    }

    internal fun encodeDependencies(
        commandAuthorization: RuntimeCommandAuthorizationEvidenceV1?,
        approvedCommand: RuntimeApprovedCommandEvidenceV1?,
        throttleOnly: Boolean,
        throttle: RuntimeThrottleEvidenceV1?,
    ): ByteArray = when (val active = slot) {
        is FrameEvidenceSlot.EmployeeCreation.Completed -> RuntimeDelegatedEmployeeCreationWireV1.dependencies(active.evidence)
        is FrameEvidenceSlot.EmployeeProvisioning.Completed -> localEmployeeEnrollmentDependenciesV1(active.evidence)
        is FrameEvidenceSlot.EmployeePolicyActivation.Completed -> localEmployeePolicyActivationDependenciesV1(active.evidence)
        is FrameEvidenceSlot.DeviceAdmission.Completed -> localNativeDeviceAdmissionDependencies(active.evidence)
        is FrameEvidenceSlot.SessionRevocation.Completed -> active.evidence.dependencies()
        is FrameEvidenceSlot.EmployeePolicyUpdate.Completed -> RuntimeEmployeePolicyUpdateEvidenceCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.EmployeeCreationCancellation.Completed -> RuntimeEmployeeCreationCancellationWireV1.dependencies(active.evidence)
        is FrameEvidenceSlot.AdministrationCancellation.Completed -> RuntimeAdministrationCancellationEvidenceCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.DeviceRevocation.Completed -> RuntimeDeviceRevocationEvidenceCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.AdditionalDeviceRevocation.Completed -> RuntimeAdditionalDeviceRevocationCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.Authentication.Completed -> RuntimeAuthenticationEvidenceCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.ApprovalIssuance.Completed -> RuntimeActionApprovalEvidenceCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.ApprovalRetirement.Completed -> RuntimeActionApprovalRetirementEvidenceCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.SerialPublication.Completed -> RuntimeSerialPublicationRequestEvidenceCodec.dependencies(active.evidence)
        is FrameEvidenceSlot.Installation -> active.definitionBytes.copyOf()
        else -> if (throttleOnly) RuntimeThrottleEvidenceCodec.dependencies(checkNotNull(throttle))
        else if (purpose == RuntimeWritePurposeV2.COMMAND_APPLY && approvedCommand == null &&
            commandAuthorization?.let { CommandKey(it.commandName, it.commandVersion) == NativeOriginalDomain.RETAIL_REFUND_V3.command } == true)
            frameRetailRefundDependencies()
        else frame(dependencyRows)
    }

    internal fun encodeFacts(
        changes: Long,
        commandAuthorization: RuntimeCommandAuthorizationEvidenceV1?,
        approvedCommand: RuntimeApprovedCommandEvidenceV1?,
        nativeOriginal: RuntimeNativeOriginalImportEvidenceV1?,
        throttleOnly: Boolean,
        throttle: RuntimeThrottleEvidenceV1?,
    ): ByteArray = when (val active = slot) {
        is FrameEvidenceSlot.EmployeeCreation.Completed -> RuntimeDelegatedEmployeeCreationWireV1.encode(active.evidence)
        is FrameEvidenceSlot.EmployeeProvisioning.Completed -> active.evidence.copyWireBytes()
        is FrameEvidenceSlot.EmployeePolicyActivation.Completed -> active.evidence.copyWireBytes()
        is FrameEvidenceSlot.DeviceAdmission.Completed -> active.evidence.copyWireBytes()
        is FrameEvidenceSlot.SessionRevocation.Completed -> active.evidence.encode()
        is FrameEvidenceSlot.EmployeePolicyUpdate.Completed -> RuntimeEmployeePolicyUpdateEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.EmployeeCreationCancellation.Completed -> RuntimeEmployeeCreationCancellationWireV1.encode(active.evidence)
        is FrameEvidenceSlot.AdministrationCancellation.Completed -> RuntimeAdministrationCancellationEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.DeviceRevocation.Completed -> RuntimeDeviceRevocationEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.AdditionalDeviceRevocation.Completed -> RuntimeAdditionalDeviceRevocationCodec.encode(active.evidence)
        is FrameEvidenceSlot.Authentication.Completed -> RuntimeAuthenticationEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.ApprovalIssuance.Completed -> RuntimeActionApprovalEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.ApprovalRetirement.Completed -> RuntimeActionApprovalRetirementEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.SerialPublication.Completed -> RuntimeSerialPublicationRequestEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.MasterLifecycle -> RuntimeMasterLifecycleEvidenceCodec.encode(active.evidence)
        is FrameEvidenceSlot.Command -> if (approvedCommand != null) RuntimeActionApprovalEvidenceCodec.encode(approvedCommand)
        else RuntimeCommandAuthorizationEvidenceCodec.encode(checkNotNull(commandAuthorization))
        is FrameEvidenceSlot.NativeOriginal -> RuntimeNativeOriginalImportEvidenceCodec.encode(checkNotNull(nativeOriginal))
        is FrameEvidenceSlot.Installation -> active.factBytes.copyOf()
        else -> if (throttleOnly) RuntimeThrottleEvidenceCodec.encode(checkNotNull(throttle))
        else frame(
            listOf(
                "ukkera.runtime-history/owned-decision/v1", purpose.tag.toString(),
                requestId.value, actorId?.value ?: "", frame.native.original.recordDigest.value, changes.toString(),
            ).map(String::encodeToByteArray),
        )
    }

    internal fun protectedFinalDeclaration(
        commandAuthorization: RuntimeCommandAuthorizationEvidenceV1?,
        approvedCommand: RuntimeApprovedCommandEvidenceV1?,
    ): NativeHistoryProtectedFinalDeclaration? = when (val active = slot) {
        is FrameEvidenceSlot.EmployeeCreation.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.SessionRevocation.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.EmployeePolicyUpdate.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.AdministrationCancellation.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.EmployeeCreationCancellation.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.DeviceRevocation.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.AdditionalDeviceRevocation.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.ApprovalIssuance.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.ApprovalRetirement.Completed -> active.evidence.protectedFinalDeclaration()
        is FrameEvidenceSlot.Command -> approvedCommand?.approvalUse?.protectedFinalDeclaration(checkNotNull(commandAuthorization))
        else -> null
    }

    internal suspend fun onChildPrepared(header: RuntimeHistoryEventHeaderV2, originalIntent: NativeHistoryOriginalIntentV2) {
        when (val active = slot) {
            is FrameEvidenceSlot.EmployeeCreation.Completed -> active.preparedIntentDigest = header.intentDigest
            is FrameEvidenceSlot.EmployeeCreationCancellation.Completed -> active.preparedIntentDigest = header.intentDigest
            is FrameEvidenceSlot.EmployeeProvisioning.Completed ->
                active.nativeFrame.retainOriginalPreparedEffect(originalIntent, active.evidence)
            is FrameEvidenceSlot.EmployeePolicyActivation.Completed ->
                active.nativeFrame.retainOriginalPreparedEffect(originalIntent, active.evidence)
            is FrameEvidenceSlot.DeviceAdmission.Completed -> when (val proof = active.evidence) {
                is LocalDeviceAdmissionEffectEvidence -> active.nativeFrame.retainOriginalPreparedEffect(originalIntent, proof)
                is LocalDeviceReadmissionEffectEvidenceV1 -> active.nativeFrame.retainOriginalPreparedReadmissionEffect(originalIntent, proof)
            }
            else -> Unit
        }
    }

    internal fun clear() {
        dependencyRows.forEach { it.fill(0) }
        dependencyRows.clear()
        businessPublications = null
        throttleEvidence = null
        approvalAttemptCompletion = false
        approvalUseCapture?.images?.clear()
        approvalUseCapture = null
        slot.clear()
        slot = FrameEvidenceSlot.None
        finalDeadline = null
        finalDeadlineCaptured = false
    }
}
