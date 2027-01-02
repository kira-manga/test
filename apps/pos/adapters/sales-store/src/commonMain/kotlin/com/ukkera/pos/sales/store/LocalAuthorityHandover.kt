package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Durable branch authority handover, named offline recovery delegation, exclusive-writer
 * fencing, and controlled old-device return reconciliation (#37, #193, #194, #195).
 *
 * Delegates every planned handover, emergency appointment, and writer-fencing decision to
 * the shared [AuthorityLifecycleMachine] and [AuthorityWritePolicy] in `core/recovery`.
 * Emergency activation stays fail-closed via [UnqualifiedPhysicalRecoveryGate] (no timeout
 * promotion, cloned keys, or software-only exclusivity bypass).
 */
@Serializable
public data class LocalNamedRecoveryDelegateV1(
    public val delegateActorId: DomainId,
    public val keyFingerprintSha256: String,
    public val active: Boolean,
    public val updatedBy: DomainId,
    public val updatedAt: UtcInstant,
)

@Serializable
public data class LocalAttestedRecoveryEvidenceV1(
    public val ref: RecoveryEvidenceRef,
    public val purposeTag: String,
    public val attestedBy: DomainId,
    public val attestedAt: UtcInstant,
)

@Serializable
public enum class LocalOldDeviceReturnStatusV1 {
    RECONCILED_NO_DIVERGENCE,
    DIVERGENCE_ESCALATED_HOLD,
    RECONCILED_WITH_AUDIT,
}

@Serializable
public data class LocalReturningOldDeviceRecordV1(
    public val returnRecordId: DomainId,
    public val returningAuthority: AuthorityIdentity,
    public val observedLastSequence: Long,
    public val sealedCheckpointSequence: Long,
    public val missingTailOperationIds: List<OperationId>,
    public val uncertainObligationIds: List<DomainId>,
    public val status: LocalOldDeviceReturnStatusV1,
    public val writerAuthorityGranted: Boolean,
    public val silentReplayForbidden: Boolean,
    public val registeredBy: DomainId,
    public val registeredAt: UtcInstant,
    public val resolvedByDelegateId: DomainId? = null,
    public val acknowledgedObligationIds: List<DomainId> = emptyList(),
    public val reconciliationEvidenceRef: RecoveryEvidenceRef? = null,
    public val resolutionNote: String? = null,
    public val resolvedAt: UtcInstant? = null,
) {
    init {
        require(!writerAuthorityGranted) { "Returning old device never regains writer authority" }
        require(silentReplayForbidden) { "Missing tail / uncertain obligations cannot be silently replayed" }
    }
}

@Serializable
public data class LocalBranchAuthorityViewV1(
    public val recordId: DomainId,
    public val revision: Revision,
    public val lifecycle: AuthorityLifecycleState,
    public val delegates: List<LocalNamedRecoveryDelegateV1>,
    public val attestedEvidence: List<LocalAttestedRecoveryEvidenceV1>,
    public val returningDevices: List<LocalReturningOldDeviceRecordV1>,
    public val updatedAt: UtcInstant,
) {
    public val hasActiveDivergenceHold: Boolean
        get() = returningDevices.any { it.status == LocalOldDeviceReturnStatusV1.DIVERGENCE_ESCALATED_HOLD }
}

@Serializable
public sealed interface LocalAuthorityHandoverRequestV1 {
    public val recordId: DomainId

    @Serializable @SerialName("PROVISION_AUTHORITY")
    public data class ProvisionAuthority(
        override val recordId: DomainId,
        public val initialAuthority: AuthorityIdentity,
        public val initialDelegateActorId: DomainId,
        public val delegateKeyFingerprintSha256: String,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("PROVISION_RESTORED_AUTHORITY")
    public data class ProvisionRestoredAuthority(
        override val recordId: DomainId,
        public val sourceCheckpoint: RecoveryCheckpoint,
        public val initialDelegateActorId: DomainId,
        public val delegateKeyFingerprintSha256: String,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("SET_NAMED_DELEGATE")
    public data class SetNamedDelegate(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val delegateActorId: DomainId,
        public val keyFingerprintSha256: String,
        public val active: Boolean,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("ATTEST_EVIDENCE")
    public data class AttestEvidence(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val evidenceRef: RecoveryEvidenceRef,
        public val purposeTag: String,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("PREPARE_HANDOVER")
    public data class PreparePlannedHandover(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: PrepareHandover,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("DRAIN_HANDOVER")
    public data class DrainPlannedHandover(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: DrainHandover,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("SEAL_HANDOVER")
    public data class SealPlannedHandover(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: SealHandover,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("ACTIVATE_HANDOVER")
    public data class ActivatePlannedHandover(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: ActivateHandover,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("COMPLETE_HANDOVER")
    public data class CompletePlannedHandover(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: CompleteHandover,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("ABORT_HANDOVER")
    public data class AbortPlannedHandover(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: AbortHandover,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("ISSUE_EMERGENCY")
    public data class IssueEmergency(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: IssueEmergencyAppointment,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("ACTIVATE_EMERGENCY")
    public data class ActivateEmergency(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val proposal: ActivateEmergencyAppointment,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("REGISTER_RETURNING_DEVICE")
    public data class RegisterReturningOldDevice(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val returnRecordId: DomainId,
        public val returningAuthority: AuthorityIdentity,
        public val observedLastSequence: Long,
        public val sealedCheckpointSequence: Long,
        public val missingTailOperationIds: List<OperationId>,
        public val uncertainObligationIds: List<DomainId>,
    ) : LocalAuthorityHandoverRequestV1

    @Serializable @SerialName("RESOLVE_RETURNING_DIVERGENCE")
    public data class ResolveOldDeviceDivergence(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val returnRecordId: DomainId,
        public val approvingDelegateActorId: DomainId,
        public val acknowledgedObligationIds: List<DomainId>,
        public val reconciliationEvidenceRef: RecoveryEvidenceRef,
        public val resolutionNote: String,
    ) : LocalAuthorityHandoverRequestV1
}

@Serializable
public sealed interface LocalAuthorityHandoverResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val state: LocalBranchAuthorityViewV1) : LocalAuthorityHandoverResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: String) : LocalAuthorityHandoverResultV1
}

@Serializable
public data class LocalAuthorityWriterProbeV1(
    public val localAuthority: AuthorityIdentity,
    public val runtimeInstanceId: DomainId,
    public val ownershipEvidence: RecoveryEvidenceRef,
)

@Serializable
public data class LocalAuthorityHandoverQueryV1(
    public val recordId: DomainId,
    public val writerProbe: LocalAuthorityWriterProbeV1? = null,
)

@Serializable
public sealed interface LocalAuthorityHandoverReadResultV1 {
    @Serializable @SerialName("FOUND")
    public data class Found(
        public val state: LocalBranchAuthorityViewV1,
        public val writerDecisionName: String? = null,
    ) : LocalAuthorityHandoverReadResultV1 {
        public val writerDecision: AuthorityWriterDecision?
            get() = writerDecisionName?.let { AuthorityWriterDecision.valueOf(it) }
    }

    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalAuthorityHandoverReadResultV1
}

@Serializable
internal data class AuthorityHandoverStoredRecordV1(
    val scope: LocalSalesScope,
    val view: LocalBranchAuthorityViewV1,
)

public object LocalAuthorityHandoverCodec {
    public val COMMAND: CommandKey = CommandKey("sales.authority-handover.write", 1)
    public val READ: ReadKey = ReadKey("sales.authority-handover.read", 1)
    public const val KIND: String = "sales.authority.handover"
    public const val SCHEMA: String = "sales.authority.handover/v1"
    public const val REFUSED: String = "sales.authority-handover.refused"

    public fun encode(request: LocalAuthorityHandoverRequestV1): StoredBytes =
        localSalesEncode(request, LocalAuthorityHandoverRequestV1.serializer(), 32_768)

    public fun decode(bytes: StoredBytes): LocalAuthorityHandoverRequestV1 =
        localSalesDecode(bytes, LocalAuthorityHandoverRequestV1.serializer(), 32_768)

    public fun command(operationId: OperationId, request: LocalAuthorityHandoverRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))

    public fun read(recordId: DomainId, writerProbe: LocalAuthorityWriterProbeV1? = null): ReadRequest =
        ReadRequest(READ, localSalesEncode(LocalAuthorityHandoverQueryV1(recordId, writerProbe), LocalAuthorityHandoverQueryV1.serializer(), 4_096))

    public fun decodeResult(bytes: StoredBytes): LocalAuthorityHandoverResultV1 =
        localSalesDecode(bytes, LocalAuthorityHandoverResultV1.serializer(), 65_536)

    public fun decodeRead(bytes: StoredBytes): LocalAuthorityHandoverReadResultV1 =
        localSalesDecode(bytes, LocalAuthorityHandoverReadResultV1.serializer(), 65_536)
}

internal suspend fun readAuthorityHandoverRecord(view: CommandReadView, id: DomainId): LocalSalesRow<LocalBranchAuthorityViewV1>? {
    val row = view.aggregate(AggregateKey(LocalAuthorityHandoverCodec.KIND, id)) ?: return null
    requireLocalSalesSource(row.schema == LocalAuthorityHandoverCodec.SCHEMA)
    val record = decodeLocalSalesSource(row.payload, AuthorityHandoverStoredRecordV1.serializer(), 65_536)
    requireLocalSalesSource(record.scope.value() == view.scope && record.view.recordId == id && record.view.revision == row.domainRevision())
    return LocalSalesRow(row, record.view)
}

internal suspend fun readAuthorityHandoverRecord(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalBranchAuthorityViewV1>? {
    val row = command.aggregate(AggregateKey(LocalAuthorityHandoverCodec.KIND, id)) ?: return null
    requireLocalSalesSource(row.schema == LocalAuthorityHandoverCodec.SCHEMA)
    val record = decodeLocalSalesSource(row.payload, AuthorityHandoverStoredRecordV1.serializer(), 65_536)
    requireLocalSalesSource(record.scope.value() == command.scope && record.view.recordId == id && record.view.revision == row.domainRevision())
    return LocalSalesRow(row, record.view)
}

internal fun authorityHandoverAuthorizationRequirement(
    scope: BranchScope,
    request: LocalAuthorityHandoverRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement {
    val (expectedRev, reason) = when (request) {
        is LocalAuthorityHandoverRequestV1.ProvisionAuthority -> Revision(0) to "authority.provision"
        is LocalAuthorityHandoverRequestV1.ProvisionRestoredAuthority -> Revision(0) to "authority.provision_restored"
        is LocalAuthorityHandoverRequestV1.SetNamedDelegate -> request.expectedRevision to "authority.delegate.set"
        is LocalAuthorityHandoverRequestV1.AttestEvidence -> request.expectedRevision to "authority.evidence.attest"
        is LocalAuthorityHandoverRequestV1.PreparePlannedHandover -> request.expectedRevision to "authority.handover.prepare"
        is LocalAuthorityHandoverRequestV1.DrainPlannedHandover -> request.expectedRevision to "authority.handover.drain"
        is LocalAuthorityHandoverRequestV1.SealPlannedHandover -> request.expectedRevision to "authority.handover.seal"
        is LocalAuthorityHandoverRequestV1.ActivatePlannedHandover -> request.expectedRevision to "authority.handover.activate"
        is LocalAuthorityHandoverRequestV1.CompletePlannedHandover -> request.expectedRevision to "authority.handover.complete"
        is LocalAuthorityHandoverRequestV1.AbortPlannedHandover -> request.expectedRevision to "authority.handover.abort"
        is LocalAuthorityHandoverRequestV1.IssueEmergency -> request.expectedRevision to "authority.emergency.issue"
        is LocalAuthorityHandoverRequestV1.ActivateEmergency -> request.expectedRevision to "authority.emergency.activate"
        is LocalAuthorityHandoverRequestV1.RegisterReturningOldDevice -> request.expectedRevision to "authority.return.register"
        is LocalAuthorityHandoverRequestV1.ResolveOldDeviceDivergence -> request.expectedRevision to "authority.return.resolve"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER),
        scope,
        ActionBinding(request.recordId, expectedRev, semanticDigest, operationId, reason),
    )
}

internal fun authorityHandoverResources(recordId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> = setOf(
    RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
    RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, recordId),
)

private fun authorityRefuse(reason: String): ProposedOutcome.Reject = ProposedOutcome.Reject(
    LocalAuthorityHandoverCodec.REFUSED,
    localSalesEncode(LocalAuthorityHandoverResultV1.Refused(reason), LocalAuthorityHandoverResultV1.serializer(), 4_096),
)

private fun isCanonicalSha256(value: String): Boolean =
    value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

internal fun durableEvidenceVerifier(
    branchId: DomainId,
    attested: List<LocalAttestedRecoveryEvidenceV1>,
): RecoveryEvidenceVerifier = RecoveryEvidenceVerifier { assertion ->
    if (assertion.branchId != branchId || assertion.evidence.isEmpty()) return@RecoveryEvidenceVerifier EvidenceVerification.REFUSED
    val attestedById = attested.associateBy { it.ref.evidenceId }
    val allVerified = assertion.evidence.all { ref ->
        val record = attestedById[ref.evidenceId] ?: return@all false
        record.ref == ref
    }
    if (allVerified) EvidenceVerification.VERIFIED else EvidenceVerification.REFUSED
}

internal fun proposeAuthorityHandover(
    scope: BranchScope,
    actorId: DomainId,
    request: LocalAuthorityHandoverRequestV1,
    currentRecord: LocalSalesRow<LocalBranchAuthorityViewV1>?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun applyView(expectedStorage: Revision?, view: LocalBranchAuthorityViewV1): ProposedOutcome = try {
        val bytes = localSalesEncode(
            AuthorityHandoverStoredRecordV1(LocalSalesScope.from(scope), view),
            AuthorityHandoverStoredRecordV1.serializer(),
            65_536,
        )
        ProposedOutcome.Apply(
            result = localSalesEncode(LocalAuthorityHandoverResultV1.Recorded(view), LocalAuthorityHandoverResultV1.serializer(), 65_536),
            changes = listOf(AggregateChange(AggregateKey(LocalAuthorityHandoverCodec.KIND, view.recordId), expectedStorage, LocalAuthorityHandoverCodec.SCHEMA, bytes)),
            claims = emptyList(),
        )
    } catch (_: LocalSalesWireCapacityExceeded) {
        authorityRefuse("capacity_required")
    } catch (_: LocalSalesCapacityExceeded) {
        authorityRefuse("capacity_required")
    }

    fun requireExisting(expectedRev: Revision): Pair<LocalSalesRow<LocalBranchAuthorityViewV1>, LocalBranchAuthorityViewV1>? {
        val row = currentRecord ?: return null
        if (row.value.revision != expectedRev) return null
        return row to row.value
    }

    fun hasActiveDelegate(view: LocalBranchAuthorityViewV1, delegateActorId: DomainId): Boolean =
        view.delegates.any { it.delegateActorId == delegateActorId && it.active }

    return when (request) {
        is LocalAuthorityHandoverRequestV1.ProvisionAuthority -> {
            if (currentRecord != null) return authorityRefuse("authority_already_provisioned")
            if (!isCanonicalSha256(request.delegateKeyFingerprintSha256)) return authorityRefuse("invalid_delegate_key_fingerprint")
            val lifecycle = AuthorityLifecycleState.initiallyProvisioned(scope.branchId, request.initialAuthority)
            val delegate = LocalNamedRecoveryDelegateV1(
                delegateActorId = request.initialDelegateActorId,
                keyFingerprintSha256 = request.delegateKeyFingerprintSha256,
                active = true,
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            applyView(
                null,
                LocalBranchAuthorityViewV1(
                    recordId = request.recordId,
                    revision = Revision(0),
                    lifecycle = lifecycle,
                    delegates = listOf(delegate),
                    attestedEvidence = emptyList(),
                    returningDevices = emptyList(),
                    updatedAt = recordedAt,
                ),
            )
        }
        is LocalAuthorityHandoverRequestV1.ProvisionRestoredAuthority -> {
            if (currentRecord != null) return authorityRefuse("authority_already_provisioned")
            if (request.sourceCheckpoint.position.branchId != scope.branchId) return authorityRefuse("WRONG_BRANCH")
            if (!isCanonicalSha256(request.delegateKeyFingerprintSha256)) return authorityRefuse("invalid_delegate_key_fingerprint")
            val lifecycle = AuthorityLifecycleState.restored(request.sourceCheckpoint)
            val delegate = LocalNamedRecoveryDelegateV1(
                delegateActorId = request.initialDelegateActorId,
                keyFingerprintSha256 = request.delegateKeyFingerprintSha256,
                active = true,
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            applyView(
                null,
                LocalBranchAuthorityViewV1(
                    recordId = request.recordId,
                    revision = Revision(0),
                    lifecycle = lifecycle,
                    delegates = listOf(delegate),
                    attestedEvidence = emptyList(),
                    returningDevices = emptyList(),
                    updatedAt = recordedAt,
                ),
            )
        }
        is LocalAuthorityHandoverRequestV1.SetNamedDelegate -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            if (!isCanonicalSha256(request.keyFingerprintSha256)) return authorityRefuse("invalid_delegate_key_fingerprint")
            val updatedDelegate = LocalNamedRecoveryDelegateV1(
                delegateActorId = request.delegateActorId,
                keyFingerprintSha256 = request.keyFingerprintSha256,
                active = request.active,
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            val others = view.delegates.filterNot { it.delegateActorId == request.delegateActorId }
            if (others.size >= 64) return authorityRefuse("delegate_capacity_exceeded")
            val next = view.copy(
                revision = view.revision.next(),
                delegates = others + updatedDelegate,
                updatedAt = recordedAt,
            )
            applyView(row.stored.revision, next)
        }
        is LocalAuthorityHandoverRequestV1.AttestEvidence -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            if (request.purposeTag.isBlank() || request.purposeTag.length > 64) return authorityRefuse("evidence_purpose_required")
            val existing = view.attestedEvidence.find { it.ref.evidenceId == request.evidenceRef.evidenceId }
            if (existing != null && existing.ref != request.evidenceRef) return authorityRefuse("IDENTITY_CONFLICT")
            if (existing == null && view.attestedEvidence.size >= 256) return authorityRefuse("evidence_capacity_exceeded")
            val nextEvidence = if (existing != null) view.attestedEvidence else (
                view.attestedEvidence + LocalAttestedRecoveryEvidenceV1(
                    ref = request.evidenceRef,
                    purposeTag = request.purposeTag.trim(),
                    attestedBy = actorId,
                    attestedAt = recordedAt,
                )
            )
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), attestedEvidence = nextEvidence, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.PreparePlannedHandover -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            if (request.proposal.approvingActorId != actorId || !hasActiveDelegate(view, request.proposal.approvingActorId)) {
                return authorityRefuse("named_recovery_delegate_required")
            }
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.prepare(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), lifecycle = transition.state, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.DrainPlannedHandover -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.drain(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), lifecycle = transition.state, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.SealPlannedHandover -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.seal(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            // Durably record the committed source seal record atomically with SEALED state so subsequent
            // activation verifies DurablePlannedSealAssertion against the actual persisted seal.
            val sealAttestation = LocalAttestedRecoveryEvidenceV1(
                ref = request.proposal.sealRecord,
                purposeTag = "durable.planned.seal",
                attestedBy = actorId,
                attestedAt = recordedAt,
            )
            val existingSeal = view.attestedEvidence.find { it.ref.evidenceId == request.proposal.sealRecord.evidenceId }
            if (existingSeal != null && existingSeal.ref != request.proposal.sealRecord) {
                return authorityRefuse("IDENTITY_CONFLICT")
            }
            if (existingSeal == null && view.attestedEvidence.size >= 256) {
                return authorityRefuse("evidence_capacity_exceeded")
            }
            val nextEvidence = if (existingSeal != null) view.attestedEvidence else view.attestedEvidence + sealAttestation
            applyView(
                row.stored.revision,
                view.copy(
                    revision = view.revision.next(),
                    lifecycle = transition.state,
                    attestedEvidence = nextEvidence,
                    updatedAt = recordedAt,
                ),
            )
        }
        is LocalAuthorityHandoverRequestV1.ActivatePlannedHandover -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.activate(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), lifecycle = transition.state, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.CompletePlannedHandover -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.complete(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), lifecycle = transition.state, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.AbortPlannedHandover -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.abort(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), lifecycle = transition.state, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.IssueEmergency -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            if (request.proposal.approvingActorId != actorId || !hasActiveDelegate(view, request.proposal.approvingActorId)) {
                return authorityRefuse("named_recovery_delegate_required")
            }
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.issueEmergency(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), lifecycle = transition.state, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.ActivateEmergency -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            // Intentionally fail-closed via UnqualifiedPhysicalRecoveryGate: no timeout promotion
            // or software-only exclusivity claim can activate emergency authority.
            val machine = AuthorityLifecycleMachine(durableEvidenceVerifier(scope.branchId, view.attestedEvidence), UnqualifiedPhysicalRecoveryGate)
            val transition = machine.activateEmergency(view.lifecycle, view.lifecycle.revision, request.proposal)
            if (transition.disposition == TransitionDisposition.REFUSED) return authorityRefuse(transition.refusal!!.name)
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), lifecycle = transition.state, updatedAt = recordedAt))
        }
        is LocalAuthorityHandoverRequestV1.RegisterReturningOldDevice -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            if (request.observedLastSequence < 0L || request.sealedCheckpointSequence < 0L) {
                return authorityRefuse("invalid_sequence_position")
            }
            if (view.lifecycle.activeAuthority == request.returningAuthority) {
                return authorityRefuse("cannot_quarantine_active_authority")
            }
            val isSuperseded = request.returningAuthority.assignmentId in view.lifecycle.retiredAssignmentIds ||
                request.returningAuthority.epoch.value < view.lifecycle.lastKnownAuthority.epoch.value
            if (!isSuperseded) return authorityRefuse("returning_device_not_superseded")
            if (view.returningDevices.any { it.returnRecordId == request.returnRecordId }) {
                return authorityRefuse("duplicate_return_record")
            }
            val hasDivergence = request.observedLastSequence > request.sealedCheckpointSequence ||
                request.missingTailOperationIds.isNotEmpty() ||
                request.uncertainObligationIds.isNotEmpty()
            val status = if (hasDivergence) {
                LocalOldDeviceReturnStatusV1.DIVERGENCE_ESCALATED_HOLD
            } else {
                LocalOldDeviceReturnStatusV1.RECONCILED_NO_DIVERGENCE
            }
            val record = LocalReturningOldDeviceRecordV1(
                returnRecordId = request.returnRecordId,
                returningAuthority = request.returningAuthority,
                observedLastSequence = request.observedLastSequence,
                sealedCheckpointSequence = request.sealedCheckpointSequence,
                missingTailOperationIds = request.missingTailOperationIds.distinct(),
                uncertainObligationIds = request.uncertainObligationIds.distinct(),
                status = status,
                writerAuthorityGranted = false,
                silentReplayForbidden = true,
                registeredBy = actorId,
                registeredAt = recordedAt,
            )
            if (view.returningDevices.size >= 64) {
                return authorityRefuse("returning_device_capacity_exceeded")
            }
            applyView(
                row.stored.revision,
                view.copy(
                    revision = view.revision.next(),
                    returningDevices = view.returningDevices + record,
                    updatedAt = recordedAt,
                ),
            )
        }
        is LocalAuthorityHandoverRequestV1.ResolveOldDeviceDivergence -> {
            val (row, view) = requireExisting(request.expectedRevision) ?: return authorityRefuse("authority_revision_conflict")
            if (request.approvingDelegateActorId != actorId || !hasActiveDelegate(view, request.approvingDelegateActorId)) {
                return authorityRefuse("named_recovery_delegate_required")
            }
            if (request.resolutionNote.isBlank() || request.resolutionNote.length > 256) {
                return authorityRefuse("resolution_note_required")
            }
            val existing = view.returningDevices.find { it.returnRecordId == request.returnRecordId }
                ?: return authorityRefuse("return_record_not_found")
            if (existing.status != LocalOldDeviceReturnStatusV1.DIVERGENCE_ESCALATED_HOLD) {
                return authorityRefuse("return_record_not_in_divergence_hold")
            }
            val attested = view.attestedEvidence.any { it.ref == request.reconciliationEvidenceRef }
            if (!attested) return authorityRefuse("EVIDENCE_NOT_VERIFIED")
            if (!request.acknowledgedObligationIds.containsAll(existing.uncertainObligationIds)) {
                return authorityRefuse("OBLIGATIONS_NOT_ACKNOWLEDGED")
            }
            val resolved = existing.copy(
                status = LocalOldDeviceReturnStatusV1.RECONCILED_WITH_AUDIT,
                writerAuthorityGranted = false,
                silentReplayForbidden = true,
                resolvedByDelegateId = request.approvingDelegateActorId,
                acknowledgedObligationIds = request.acknowledgedObligationIds.distinct(),
                reconciliationEvidenceRef = request.reconciliationEvidenceRef,
                resolutionNote = request.resolutionNote.trim(),
                resolvedAt = recordedAt,
            )
            val updatedList = view.returningDevices.map { if (it.returnRecordId == resolved.returnRecordId) resolved else it }
            applyView(row.stored.revision, view.copy(revision = view.revision.next(), returningDevices = updatedList, updatedAt = recordedAt))
        }
    }
}

public class LocalAuthorityHandoverHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalAuthorityHandoverCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalAuthorityHandoverCodec.KIND)
    override public val claimNamespaces: Set<String> = emptySet()

    override public fun normalize(input: StoredBytes): StoredBytes =
        LocalAuthorityHandoverCodec.encode(LocalAuthorityHandoverCodec.decode(input))

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        val request = LocalAuthorityHandoverCodec.decode(normalized)
        val req = authorityHandoverAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val resources = authorityHandoverResources(request.recordId, context.originalActorId)
        val currentRecord = try { readAuthorityHandoverRecord(view, request.recordId) }
            catch (_: LocalSalesSourceUnavailable) {
                return object : PreparedMutation() {
                    override val requirement: AuthorizationRequirement = req
                    override val affectedResources: Set<RecoveryResourceKey> = resources
                    override val allowsActionApproval: Boolean = false
                    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                        authorityRefuse("source_unavailable")
                }
            }
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    proposeAuthorityHandover(context.scope, context.originalActorId, request, currentRecord, recordedAt)
                } catch (_: LocalSalesWireCapacityExceeded) {
                    authorityRefuse("capacity_required")
                } catch (_: LocalSalesCapacityExceeded) {
                    authorityRefuse("capacity_required")
                }
            }
        }
    }
}

public class LocalAuthorityHandoverReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalAuthorityHandoverCodec.READ

    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(
            localSalesDecode(input, LocalAuthorityHandoverQueryV1.serializer(), 4_096),
            LocalAuthorityHandoverQueryV1.serializer(),
            4_096,
        )

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        val query = localSalesDecode(normalized, LocalAuthorityHandoverQueryV1.serializer(), 4_096)
        val found = readAuthorityHandoverRecord(view, query.recordId)?.value
        val result: LocalAuthorityHandoverReadResultV1 = if (found == null) {
            LocalAuthorityHandoverReadResultV1.NotFound
        } else {
            val decision = query.writerProbe?.let { probe ->
                AuthorityWritePolicy(durableEvidenceVerifier(context.scope.branchId, found.attestedEvidence))
                    .evaluate(found.lifecycle, probe.localAuthority, probe.runtimeInstanceId, probe.ownershipEvidence)
            }
            LocalAuthorityHandoverReadResultV1.Found(found, decision?.name)
        }
        val binding = ActionBinding(query.recordId, Revision(0), context.semanticDigest, null, "authority.handover.read")
        val required = listOf(
            AuthorizationRequirement(
                Permission(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.PERFORM),
                context.scope,
                binding,
            ),
        )
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(result, LocalAuthorityHandoverReadResultV1.serializer(), 65_536)
            }
        }
    }
}
