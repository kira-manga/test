package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Durable printer/KDS routing, output jobs, uncertain-output resolution, visibly marked reprints,
 * and cash-drawer hardware boundary strictly separate from recorded cash custody (#41, #202, #204).
 *
 * Equipment-specific scanner/scale protocols remain separately tracked under #203 / #301.
 * POS never initiates bank-terminal payments in this scope.
 */
@Serializable
public enum class LocalPeripheralTransportV1 { LAN, USB, BLUETOOTH }

@Serializable
public enum class LocalPeripheralRoleV1 { RECEIPT_PRINTER, KITCHEN_PRINTER, KDS_STATION, CASH_DRAWER_BRIDGE }

@Serializable
public enum class LocalOutputSourceKindV1 { PAID_SALE_RECEIPT, KITCHEN_STATION_TICKET, REFUND_DOCUMENT }

@Serializable
public enum class LocalOutputCopyKindV1 { ORIGINAL, MARKED_REPRINT }

@Serializable
public enum class LocalOutputJobStatusV1 {
    QUEUED,
    DISPATCHING,
    ACKNOWLEDGED,
    ACKNOWLEDGED_MANUALLY,
    UNCERTAIN,
    FAILED_BEFORE_DISPATCH,
}

@Serializable
public enum class LocalUncertainOutputCauseV1 {
    PAPER_OUT,
    CUTTER_FAULT,
    DISCONNECTED,
    LOST_RESPONSE,
}

@Serializable
public enum class LocalDrawerKickPurposeV1 { CASH_SALE_CHANGE, NO_SALE_OPEN, CLOSE_COUNT }

@Serializable
public enum class LocalDrawerHardwareOutcomeV1 { OPENED, REPEAT_OPEN_DETECTED, DRAWER_JAMMED, DISCONNECTED }

@Serializable
public data class LocalOutputRouteViewV1(
    public val routeId: DomainId,
    public val revision: Revision,
    public val role: LocalPeripheralRoleV1,
    public val transport: LocalPeripheralTransportV1,
    public val osCapabilityProfile: String,
    public val stationCode: String,
    public val ownerDeviceId: DomainId,
    public val active: Boolean,
    public val updatedBy: DomainId,
    public val updatedAt: UtcInstant,
)

@Serializable
public data class LocalPeripheralOutputJobViewV1(
    public val jobId: DomainId,
    public val revision: Revision,
    public val routeId: DomainId,
    public val sourceKind: LocalOutputSourceKindV1,
    public val sourceDocumentId: DomainId,
    public val sourceCommitOperationId: OperationId,
    public val copyKind: LocalOutputCopyKindV1,
    public val reprintSequence: Int,
    public val parentJobId: DomainId?,
    public val copyBannerLabel: String,
    public val reprintReason: String?,
    public val payloadDigest: PayloadDigest,
    public val status: LocalOutputJobStatusV1,
    public val dispatchAttemptCount: Int,
    public val adapterAckReference: String?,
    public val uncertainCause: LocalUncertainOutputCauseV1?,
    public val preDispatchFailureReason: String?,
    public val resolutionNote: String?,
    public val createdBy: DomainId,
    public val updatedBy: DomainId,
    public val createdAt: UtcInstant,
    public val updatedAt: UtcInstant,
) {
    /** Hardware output faults NEVER mutate or undo committed sale/kitchen/cash records. */
    public val committedSourcePreserved: Boolean get() = true
}

@Serializable
public data class LocalDrawerHardwareEventV1(
    public val eventId: DomainId,
    public val sequence: Int,
    public val purpose: LocalDrawerKickPurposeV1,
    public val outcome: LocalDrawerHardwareOutcomeV1,
    public val reason: String,
    public val actorId: DomainId,
    public val recordedAt: UtcInstant,
)

@Serializable
public data class LocalDrawerHardwareAuditViewV1(
    public val drawerId: DomainId,
    public val revision: Revision,
    public val assignedRouteId: DomainId,
    public val assignedCustodianId: DomainId,
    public val openCount: Int,
    public val repeatOpenCount: Int,
    public val jamCount: Int,
    public val lastOutcome: LocalDrawerHardwareOutcomeV1?,
    public val events: List<LocalDrawerHardwareEventV1>,
    /** Hardware drawer audit NEVER alters cash custody ledger totals. */
    public val cashCustodyBalanceDeltaMinor: Long,
    public val updatedAt: UtcInstant,
)

@Serializable
public sealed interface LocalPeripheralOutputRequestV1 {
    public val recordId: DomainId

    @Serializable @SerialName("CONFIGURE_ROUTE")
    public data class ConfigureRoute(
        public val routeId: DomainId,
        public val expectedRevision: Revision?,
        public val role: LocalPeripheralRoleV1,
        public val transport: LocalPeripheralTransportV1,
        public val osCapabilityProfile: String,
        public val stationCode: String,
        public val ownerDeviceId: DomainId,
        public val active: Boolean,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = routeId
    }

    @Serializable @SerialName("ENQUEUE_ORIGINAL_JOB")
    public data class EnqueueOriginalJob(
        public val jobId: DomainId,
        public val routeId: DomainId,
        public val sourceKind: LocalOutputSourceKindV1,
        public val sourceDocumentId: DomainId,
        public val sourceCommitOperationId: OperationId,
        public val payloadDigest: PayloadDigest,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = jobId
    }

    @Serializable @SerialName("MARK_DISPATCHING")
    public data class MarkDispatching(
        public val jobId: DomainId,
        public val expectedRevision: Revision,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = jobId
    }

    @Serializable @SerialName("ACKNOWLEDGE_JOB")
    public data class AcknowledgeJob(
        public val jobId: DomainId,
        public val expectedRevision: Revision,
        public val adapterAckReference: String,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = jobId
    }

    @Serializable @SerialName("RECORD_UNCERTAIN_OUTCOME")
    public data class RecordUncertainOutcome(
        public val jobId: DomainId,
        public val expectedRevision: Revision,
        public val cause: LocalUncertainOutputCauseV1,
        public val diagnosticDetail: String,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = jobId
    }

    @Serializable @SerialName("RECORD_PRE_DISPATCH_FAILURE")
    public data class RecordPreDispatchFailure(
        public val jobId: DomainId,
        public val expectedRevision: Revision,
        public val reason: String,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = jobId
    }

    @Serializable @SerialName("CONFIRM_DELIVERED")
    public data class ConfirmDelivered(
        public val jobId: DomainId,
        public val expectedRevision: Revision,
        public val verificationNote: String,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = jobId
    }

    @Serializable @SerialName("ISSUE_MARKED_REPRINT")
    public data class IssueMarkedReprint(
        public val reprintJobId: DomainId,
        public val parentJobId: DomainId,
        public val routeId: DomainId,
        public val reprintSequence: Int,
        public val reason: String,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = reprintJobId
    }

    @Serializable @SerialName("TRIGGER_DRAWER_KICK")
    public data class TriggerDrawerKick(
        public val drawerId: DomainId,
        public val expectedRevision: Revision?,
        public val routeId: DomainId,
        public val assignedCustodianId: DomainId,
        public val eventId: DomainId,
        public val purpose: LocalDrawerKickPurposeV1,
        public val outcome: LocalDrawerHardwareOutcomeV1,
        public val reason: String,
    ) : LocalPeripheralOutputRequestV1 {
        override val recordId: DomainId get() = drawerId
    }
}

@Serializable
public sealed interface LocalPeripheralOutputResultV1 {
    @Serializable @SerialName("ROUTE_RECORDED")
    public data class RouteRecorded(public val route: LocalOutputRouteViewV1) : LocalPeripheralOutputResultV1
    @Serializable @SerialName("JOB_RECORDED")
    public data class JobRecorded(public val job: LocalPeripheralOutputJobViewV1) : LocalPeripheralOutputResultV1
    @Serializable @SerialName("DRAWER_RECORDED")
    public data class DrawerRecorded(public val drawer: LocalDrawerHardwareAuditViewV1) : LocalPeripheralOutputResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: String) : LocalPeripheralOutputResultV1
}

@Serializable
public data class LocalPeripheralOutputQueryV1(public val recordId: DomainId)

@Serializable
public sealed interface LocalPeripheralOutputReadResultV1 {
    @Serializable @SerialName("ROUTE")
    public data class Route(public val route: LocalOutputRouteViewV1) : LocalPeripheralOutputReadResultV1
    @Serializable @SerialName("JOB")
    public data class Job(public val job: LocalPeripheralOutputJobViewV1) : LocalPeripheralOutputReadResultV1
    @Serializable @SerialName("DRAWER")
    public data class Drawer(public val drawer: LocalDrawerHardwareAuditViewV1) : LocalPeripheralOutputReadResultV1
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalPeripheralOutputReadResultV1
}

@Serializable
internal sealed interface PeripheralOutputStoredBodyV1 {
    @Serializable @SerialName("ROUTE") data class Route(val view: LocalOutputRouteViewV1) : PeripheralOutputStoredBodyV1
    @Serializable @SerialName("JOB") data class Job(val view: LocalPeripheralOutputJobViewV1) : PeripheralOutputStoredBodyV1
    @Serializable @SerialName("DRAWER") data class Drawer(val view: LocalDrawerHardwareAuditViewV1) : PeripheralOutputStoredBodyV1
}

@Serializable
internal data class PeripheralOutputStoredRecordV1(
    val scope: LocalSalesScope,
    val body: PeripheralOutputStoredBodyV1,
)

public object LocalPeripheralOutputCodec {
    public val COMMAND: CommandKey = CommandKey("sales.peripheral-output.write", 1)
    public val READ: ReadKey = ReadKey("sales.peripheral-output.read", 1)
    public const val KIND: String = "sales.peripheral.output"
    public const val SCHEMA: String = "sales.peripheral.output/v1"
    public const val REFUSED: String = "sales.peripheral-output.refused"
    public const val ORIGINAL_CLAIM_NS: String = "sales.peripheral.original-job"
    public const val REPRINT_CLAIM_NS: String = "sales.peripheral.reprint-seq"

    public fun originalClaim(sourceKind: LocalOutputSourceKindV1, sourceDocumentId: DomainId, routeId: DomainId): ClaimKey =
        ClaimKey(ORIGINAL_CLAIM_NS, "${sourceKind.name}:${sourceDocumentId.value}:${routeId.value}")

    public fun reprintClaim(parentJobId: DomainId, reprintSequence: Int): ClaimKey =
        ClaimKey(REPRINT_CLAIM_NS, "${parentJobId.value}:$reprintSequence")

    public fun encode(request: LocalPeripheralOutputRequestV1): StoredBytes =
        localSalesEncode(request, LocalPeripheralOutputRequestV1.serializer(), 16_384)

    public fun decode(bytes: StoredBytes): LocalPeripheralOutputRequestV1 =
        localSalesDecode(bytes, LocalPeripheralOutputRequestV1.serializer(), 16_384)

    public fun command(operationId: OperationId, request: LocalPeripheralOutputRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))

    public fun read(recordId: DomainId): ReadRequest =
        ReadRequest(READ, localSalesEncode(LocalPeripheralOutputQueryV1(recordId), LocalPeripheralOutputQueryV1.serializer(), 1_024))

    public fun decodeResult(bytes: StoredBytes): LocalPeripheralOutputResultV1 =
        localSalesDecode(bytes, LocalPeripheralOutputResultV1.serializer(), 32_768)

    public fun decodeRead(bytes: StoredBytes): LocalPeripheralOutputReadResultV1 =
        localSalesDecode(bytes, LocalPeripheralOutputReadResultV1.serializer(), 32_768)
}

internal suspend fun readPeripheralOutputRecord(view: CommandReadView, id: DomainId): LocalSalesRow<PeripheralOutputStoredBodyV1>? {
    val row = view.aggregate(AggregateKey(LocalPeripheralOutputCodec.KIND, id)) ?: return null
    requireLocalSalesSource(row.schema == LocalPeripheralOutputCodec.SCHEMA)
    val record = decodeLocalSalesSource(row.payload, PeripheralOutputStoredRecordV1.serializer(), 32_768)
    val expectedRev = when (val b = record.body) {
        is PeripheralOutputStoredBodyV1.Route -> { requireLocalSalesSource(b.view.routeId == id); b.view.revision }
        is PeripheralOutputStoredBodyV1.Job -> { requireLocalSalesSource(b.view.jobId == id); b.view.revision }
        is PeripheralOutputStoredBodyV1.Drawer -> { requireLocalSalesSource(b.view.drawerId == id); b.view.revision }
    }
    requireLocalSalesSource(record.scope.value() == view.scope && expectedRev == row.domainRevision())
    return LocalSalesRow(row, record.body)
}

internal suspend fun readPeripheralOutputRecord(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<PeripheralOutputStoredBodyV1>? {
    val row = command.aggregate(AggregateKey(LocalPeripheralOutputCodec.KIND, id)) ?: return null
    requireLocalSalesSource(row.schema == LocalPeripheralOutputCodec.SCHEMA)
    val record = decodeLocalSalesSource(row.payload, PeripheralOutputStoredRecordV1.serializer(), 32_768)
    val expectedRev = when (val b = record.body) {
        is PeripheralOutputStoredBodyV1.Route -> { requireLocalSalesSource(b.view.routeId == id); b.view.revision }
        is PeripheralOutputStoredBodyV1.Job -> { requireLocalSalesSource(b.view.jobId == id); b.view.revision }
        is PeripheralOutputStoredBodyV1.Drawer -> { requireLocalSalesSource(b.view.drawerId == id); b.view.revision }
    }
    requireLocalSalesSource(record.scope.value() == command.scope && expectedRev == row.domainRevision())
    return LocalSalesRow(row, record.body)
}

internal fun peripheralOutputAuthorizationRequirement(
    scope: BranchScope,
    request: LocalPeripheralOutputRequestV1,
    actorId: DomainId,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
    existingJobCreator: DomainId? = null,
): AuthorizationRequirement = when (request) {
    is LocalPeripheralOutputRequestV1.ConfigureRoute -> AuthorizationRequirement(
        Permission(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER),
        scope,
        ActionBinding(request.routeId, request.expectedRevision ?: Revision(0), semanticDigest, operationId, "peripheral.route.configure"),
    )
    is LocalPeripheralOutputRequestV1.TriggerDrawerKick -> AuthorizationRequirement(
        Permission(SecurityAction.CASH_CONFIGURE, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.drawerId, request.expectedRevision ?: Revision(0), semanticDigest, operationId, "peripheral.drawer.kick"),
    )
    is LocalPeripheralOutputRequestV1.EnqueueOriginalJob -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.jobId, Revision(0), semanticDigest, operationId, "peripheral.job.enqueue"),
        owner = OwnerConstraint.OwnerPrivate(actorId),
    )
    is LocalPeripheralOutputRequestV1.MarkDispatching -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.jobId, request.expectedRevision, semanticDigest, operationId, "peripheral.job.dispatch"),
        owner = OwnerConstraint.OwnerPrivate(existingJobCreator ?: actorId),
    )
    is LocalPeripheralOutputRequestV1.AcknowledgeJob -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.jobId, request.expectedRevision, semanticDigest, operationId, "peripheral.job.ack"),
        owner = OwnerConstraint.OwnerPrivate(existingJobCreator ?: actorId),
    )
    is LocalPeripheralOutputRequestV1.RecordUncertainOutcome -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.jobId, request.expectedRevision, semanticDigest, operationId, "peripheral.job.uncertain"),
        owner = OwnerConstraint.OwnerPrivate(existingJobCreator ?: actorId),
    )
    is LocalPeripheralOutputRequestV1.RecordPreDispatchFailure -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.jobId, request.expectedRevision, semanticDigest, operationId, "peripheral.job.pre_dispatch_fail"),
        owner = OwnerConstraint.OwnerPrivate(existingJobCreator ?: actorId),
    )
    is LocalPeripheralOutputRequestV1.ConfirmDelivered -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.jobId, request.expectedRevision, semanticDigest, operationId, "peripheral.job.confirm_delivered"),
        owner = OwnerConstraint.OwnerPrivate(existingJobCreator ?: actorId),
    )
    is LocalPeripheralOutputRequestV1.IssueMarkedReprint -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.reprintJobId, Revision(0), semanticDigest, operationId, "peripheral.job.marked_reprint"),
        owner = OwnerConstraint.OwnerPrivate(existingJobCreator ?: actorId),
    )
}

internal fun peripheralOutputResources(recordId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> = setOf(
    RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, recordId),
    RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
)

private fun peripheralRefuse(reason: String): ProposedOutcome.Reject = ProposedOutcome.Reject(
    LocalPeripheralOutputCodec.REFUSED,
    localSalesEncode(LocalPeripheralOutputResultV1.Refused(reason), LocalPeripheralOutputResultV1.serializer(), 4_096),
)

internal fun proposePeripheralOutput(
    scope: BranchScope,
    actorId: DomainId,
    request: LocalPeripheralOutputRequestV1,
    currentRecord: LocalSalesRow<PeripheralOutputStoredBodyV1>?,
    routeRecord: LocalSalesRow<PeripheralOutputStoredBodyV1>?,
    parentJobRecord: LocalSalesRow<PeripheralOutputStoredBodyV1>?,
    existingClaimOwner: DomainId?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun applyBody(
        id: DomainId,
        expectedStorage: Revision?,
        body: PeripheralOutputStoredBodyV1,
        result: LocalPeripheralOutputResultV1,
        claims: List<ClaimChange> = emptyList(),
    ): ProposedOutcome = try {
        val bytes = localSalesEncode(PeripheralOutputStoredRecordV1(LocalSalesScope.from(scope), body), PeripheralOutputStoredRecordV1.serializer(), 32_768)
        ProposedOutcome.Apply(
            result = localSalesEncode(result, LocalPeripheralOutputResultV1.serializer(), 32_768),
            changes = listOf(AggregateChange(AggregateKey(LocalPeripheralOutputCodec.KIND, id), expectedStorage, LocalPeripheralOutputCodec.SCHEMA, bytes)),
            claims = claims,
        )
    } catch (_: LocalSalesWireCapacityExceeded) {
        peripheralRefuse("capacity_required")
    } catch (_: LocalSalesCapacityExceeded) {
        peripheralRefuse("capacity_required")
    }

    return when (request) {
        is LocalPeripheralOutputRequestV1.ConfigureRoute -> {
            if (request.stationCode.isBlank() || request.stationCode.length > 64) return peripheralRefuse("invalid_station_code")
            if (request.osCapabilityProfile.isBlank() || request.osCapabilityProfile.length > 128) return peripheralRefuse("invalid_os_capability_profile")
            val existing = currentRecord?.let { it.value as? PeripheralOutputStoredBodyV1.Route ?: return peripheralRefuse("record_kind_mismatch") }
            if (existing == null) {
                if (request.expectedRevision != null) return peripheralRefuse("route_revision_conflict")
                val view = LocalOutputRouteViewV1(
                    routeId = request.routeId, revision = Revision(0), role = request.role,
                    transport = request.transport, osCapabilityProfile = request.osCapabilityProfile.trim(),
                    stationCode = request.stationCode.trim(), ownerDeviceId = request.ownerDeviceId,
                    active = request.active, updatedBy = actorId, updatedAt = recordedAt,
                )
                applyBody(request.routeId, null, PeripheralOutputStoredBodyV1.Route(view), LocalPeripheralOutputResultV1.RouteRecorded(view))
            } else {
                if (request.expectedRevision != existing.view.revision) return peripheralRefuse("route_revision_conflict")
                val view = existing.view.copy(
                    revision = existing.view.revision.next(), role = request.role,
                    transport = request.transport, osCapabilityProfile = request.osCapabilityProfile.trim(),
                    stationCode = request.stationCode.trim(), ownerDeviceId = request.ownerDeviceId,
                    active = request.active, updatedBy = actorId, updatedAt = recordedAt,
                )
                applyBody(request.routeId, currentRecord.stored.revision, PeripheralOutputStoredBodyV1.Route(view), LocalPeripheralOutputResultV1.RouteRecorded(view))
            }
        }
        is LocalPeripheralOutputRequestV1.EnqueueOriginalJob -> {
            if (currentRecord != null) return peripheralRefuse("job_already_exists")
            val route = (routeRecord?.value as? PeripheralOutputStoredBodyV1.Route)?.view ?: return peripheralRefuse("route_not_found")
            if (!route.active) return peripheralRefuse("route_inactive")
            val validRole = when (request.sourceKind) {
                LocalOutputSourceKindV1.PAID_SALE_RECEIPT, LocalOutputSourceKindV1.REFUND_DOCUMENT ->
                    route.role == LocalPeripheralRoleV1.RECEIPT_PRINTER
                LocalOutputSourceKindV1.KITCHEN_STATION_TICKET ->
                    route.role == LocalPeripheralRoleV1.KITCHEN_PRINTER || route.role == LocalPeripheralRoleV1.KDS_STATION
            }
            if (!validRole) return peripheralRefuse("route_role_incompatible")
            if (existingClaimOwner != null) return peripheralRefuse("duplicate_original_job_refused")
            val view = LocalPeripheralOutputJobViewV1(
                jobId = request.jobId, revision = Revision(0), routeId = request.routeId,
                sourceKind = request.sourceKind, sourceDocumentId = request.sourceDocumentId,
                sourceCommitOperationId = request.sourceCommitOperationId,
                copyKind = LocalOutputCopyKindV1.ORIGINAL, reprintSequence = 0, parentJobId = null,
                copyBannerLabel = "ORIGINAL", reprintReason = null,
                payloadDigest = request.payloadDigest, status = LocalOutputJobStatusV1.QUEUED,
                dispatchAttemptCount = 0, adapterAckReference = null, uncertainCause = null,
                preDispatchFailureReason = null, resolutionNote = null,
                createdBy = actorId, updatedBy = actorId, createdAt = recordedAt, updatedAt = recordedAt,
            )
            applyBody(
                request.jobId, null, PeripheralOutputStoredBodyV1.Job(view),
                LocalPeripheralOutputResultV1.JobRecorded(view),
                claims = listOf(ClaimChange.Acquire(LocalPeripheralOutputCodec.originalClaim(request.sourceKind, request.sourceDocumentId, request.routeId), request.jobId)),
            )
        }
        is LocalPeripheralOutputRequestV1.MarkDispatching -> {
            val row = currentRecord ?: return peripheralRefuse("job_not_found")
            val job = (row.value as? PeripheralOutputStoredBodyV1.Job)?.view ?: return peripheralRefuse("record_kind_mismatch")
            if (job.revision != request.expectedRevision) return peripheralRefuse("job_revision_conflict")
            if (job.status == LocalOutputJobStatusV1.UNCERTAIN) return peripheralRefuse("uncertain_output_requires_explicit_resolution")
            if (job.status != LocalOutputJobStatusV1.QUEUED && job.status != LocalOutputJobStatusV1.FAILED_BEFORE_DISPATCH) {
                return peripheralRefuse("job_not_dispatchable")
            }
            val updated = job.copy(
                revision = job.revision.next(),
                status = LocalOutputJobStatusV1.DISPATCHING,
                dispatchAttemptCount = job.dispatchAttemptCount + 1,
                preDispatchFailureReason = null,
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            applyBody(job.jobId, row.stored.revision, PeripheralOutputStoredBodyV1.Job(updated), LocalPeripheralOutputResultV1.JobRecorded(updated))
        }
        is LocalPeripheralOutputRequestV1.AcknowledgeJob -> {
            val row = currentRecord ?: return peripheralRefuse("job_not_found")
            val job = (row.value as? PeripheralOutputStoredBodyV1.Job)?.view ?: return peripheralRefuse("record_kind_mismatch")
            if (job.revision != request.expectedRevision) return peripheralRefuse("job_revision_conflict")
            if (job.status != LocalOutputJobStatusV1.DISPATCHING) return peripheralRefuse("job_not_dispatching")
            if (request.adapterAckReference.isBlank() || request.adapterAckReference.length > 128) return peripheralRefuse("invalid_ack_reference")
            val updated = job.copy(
                revision = job.revision.next(),
                status = LocalOutputJobStatusV1.ACKNOWLEDGED,
                adapterAckReference = request.adapterAckReference.trim(),
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            applyBody(job.jobId, row.stored.revision, PeripheralOutputStoredBodyV1.Job(updated), LocalPeripheralOutputResultV1.JobRecorded(updated))
        }
        is LocalPeripheralOutputRequestV1.RecordUncertainOutcome -> {
            val row = currentRecord ?: return peripheralRefuse("job_not_found")
            val job = (row.value as? PeripheralOutputStoredBodyV1.Job)?.view ?: return peripheralRefuse("record_kind_mismatch")
            if (job.revision != request.expectedRevision) return peripheralRefuse("job_revision_conflict")
            if (job.status != LocalOutputJobStatusV1.DISPATCHING) return peripheralRefuse("job_not_dispatching")
            if (request.diagnosticDetail.isBlank() || request.diagnosticDetail.length > 256) return peripheralRefuse("invalid_diagnostic_detail")
            val updated = job.copy(
                revision = job.revision.next(),
                status = LocalOutputJobStatusV1.UNCERTAIN,
                uncertainCause = request.cause,
                resolutionNote = request.diagnosticDetail.trim(),
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            applyBody(job.jobId, row.stored.revision, PeripheralOutputStoredBodyV1.Job(updated), LocalPeripheralOutputResultV1.JobRecorded(updated))
        }
        is LocalPeripheralOutputRequestV1.RecordPreDispatchFailure -> {
            val row = currentRecord ?: return peripheralRefuse("job_not_found")
            val job = (row.value as? PeripheralOutputStoredBodyV1.Job)?.view ?: return peripheralRefuse("record_kind_mismatch")
            if (job.revision != request.expectedRevision) return peripheralRefuse("job_revision_conflict")
            if (job.status != LocalOutputJobStatusV1.DISPATCHING) return peripheralRefuse("job_not_dispatching")
            if (request.reason.isBlank() || request.reason.length > 256) return peripheralRefuse("invalid_failure_reason")
            val updated = job.copy(
                revision = job.revision.next(),
                status = LocalOutputJobStatusV1.FAILED_BEFORE_DISPATCH,
                preDispatchFailureReason = request.reason.trim(),
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            applyBody(job.jobId, row.stored.revision, PeripheralOutputStoredBodyV1.Job(updated), LocalPeripheralOutputResultV1.JobRecorded(updated))
        }
        is LocalPeripheralOutputRequestV1.ConfirmDelivered -> {
            val row = currentRecord ?: return peripheralRefuse("job_not_found")
            val job = (row.value as? PeripheralOutputStoredBodyV1.Job)?.view ?: return peripheralRefuse("record_kind_mismatch")
            if (job.revision != request.expectedRevision) return peripheralRefuse("job_revision_conflict")
            if (job.status != LocalOutputJobStatusV1.UNCERTAIN) return peripheralRefuse("job_not_uncertain")
            if (request.verificationNote.isBlank() || request.verificationNote.length > 256) return peripheralRefuse("invalid_verification_note")
            val updated = job.copy(
                revision = job.revision.next(),
                status = LocalOutputJobStatusV1.ACKNOWLEDGED_MANUALLY,
                resolutionNote = request.verificationNote.trim(),
                updatedBy = actorId,
                updatedAt = recordedAt,
            )
            applyBody(job.jobId, row.stored.revision, PeripheralOutputStoredBodyV1.Job(updated), LocalPeripheralOutputResultV1.JobRecorded(updated))
        }
        is LocalPeripheralOutputRequestV1.IssueMarkedReprint -> {
            if (currentRecord != null) return peripheralRefuse("reprint_job_already_exists")
            if (request.reprintSequence < 1 || request.reprintSequence > 1_000) return peripheralRefuse("invalid_reprint_sequence")
            if (request.reason.isBlank() || request.reason.length > 256) return peripheralRefuse("reprint_reason_required")
            val parent = (parentJobRecord?.value as? PeripheralOutputStoredBodyV1.Job)?.view ?: return peripheralRefuse("parent_job_not_found")
            val route = (routeRecord?.value as? PeripheralOutputStoredBodyV1.Route)?.view ?: return peripheralRefuse("route_not_found")
            if (!route.active) return peripheralRefuse("route_inactive")
            val validRole = when (parent.sourceKind) {
                LocalOutputSourceKindV1.PAID_SALE_RECEIPT, LocalOutputSourceKindV1.REFUND_DOCUMENT ->
                    route.role == LocalPeripheralRoleV1.RECEIPT_PRINTER
                LocalOutputSourceKindV1.KITCHEN_STATION_TICKET ->
                    route.role == LocalPeripheralRoleV1.KITCHEN_PRINTER || route.role == LocalPeripheralRoleV1.KDS_STATION
            }
            if (!validRole) return peripheralRefuse("route_role_incompatible")
            if (existingClaimOwner != null) return peripheralRefuse("duplicate_reprint_sequence")
            val view = LocalPeripheralOutputJobViewV1(
                jobId = request.reprintJobId,
                revision = Revision(0),
                routeId = request.routeId,
                sourceKind = parent.sourceKind,
                sourceDocumentId = parent.sourceDocumentId,
                sourceCommitOperationId = parent.sourceCommitOperationId,
                copyKind = LocalOutputCopyKindV1.MARKED_REPRINT,
                reprintSequence = request.reprintSequence,
                parentJobId = parent.jobId,
                copyBannerLabel = "MARKED REPRINT #${request.reprintSequence} / نسخة مطبوعة #${request.reprintSequence}",
                reprintReason = request.reason.trim(),
                payloadDigest = parent.payloadDigest,
                status = LocalOutputJobStatusV1.QUEUED,
                dispatchAttemptCount = 0,
                adapterAckReference = null,
                uncertainCause = null,
                preDispatchFailureReason = null,
                resolutionNote = null,
                createdBy = actorId,
                updatedBy = actorId,
                createdAt = recordedAt,
                updatedAt = recordedAt,
            )
            applyBody(
                request.reprintJobId, null, PeripheralOutputStoredBodyV1.Job(view),
                LocalPeripheralOutputResultV1.JobRecorded(view),
                claims = listOf(ClaimChange.Acquire(LocalPeripheralOutputCodec.reprintClaim(parent.jobId, request.reprintSequence), request.reprintJobId)),
            )
        }
        is LocalPeripheralOutputRequestV1.TriggerDrawerKick -> {
            if (request.reason.isBlank() || request.reason.length > 256) return peripheralRefuse("drawer_reason_required")
            val route = (routeRecord?.value as? PeripheralOutputStoredBodyV1.Route)?.view ?: return peripheralRefuse("drawer_route_not_found")
            if (!route.active || route.role != LocalPeripheralRoleV1.CASH_DRAWER_BRIDGE) return peripheralRefuse("drawer_route_incompatible")
            val existing = currentRecord?.let { it.value as? PeripheralOutputStoredBodyV1.Drawer ?: return peripheralRefuse("record_kind_mismatch") }
            if (existing == null) {
                if (request.expectedRevision != null) return peripheralRefuse("drawer_revision_conflict")
                val ev = LocalDrawerHardwareEventV1(request.eventId, 1, request.purpose, request.outcome, request.reason.trim(), actorId, recordedAt)
                val view = LocalDrawerHardwareAuditViewV1(
                    drawerId = request.drawerId,
                    revision = Revision(0),
                    assignedRouteId = request.routeId,
                    assignedCustodianId = request.assignedCustodianId,
                    openCount = if (request.outcome == LocalDrawerHardwareOutcomeV1.OPENED) 1 else 0,
                    repeatOpenCount = if (request.outcome == LocalDrawerHardwareOutcomeV1.REPEAT_OPEN_DETECTED) 1 else 0,
                    jamCount = if (request.outcome == LocalDrawerHardwareOutcomeV1.DRAWER_JAMMED) 1 else 0,
                    lastOutcome = request.outcome,
                    events = listOf(ev),
                    cashCustodyBalanceDeltaMinor = 0L,
                    updatedAt = recordedAt,
                )
                applyBody(request.drawerId, null, PeripheralOutputStoredBodyV1.Drawer(view), LocalPeripheralOutputResultV1.DrawerRecorded(view))
            } else {
                if (request.expectedRevision != existing.view.revision) return peripheralRefuse("drawer_revision_conflict")
                if (existing.view.assignedCustodianId != request.assignedCustodianId) return peripheralRefuse("drawer_custodian_mismatch")
                if (existing.view.events.any { it.eventId == request.eventId }) return peripheralRefuse("duplicate_drawer_event")
                val nextSequence = (existing.view.events.maxOfOrNull { it.sequence } ?: 0) + 1
                val ev = LocalDrawerHardwareEventV1(request.eventId, nextSequence, request.purpose, request.outcome, request.reason.trim(), actorId, recordedAt)
                val allEvents = (existing.view.events + ev).takeLast(64)
                val nextOpenCount = existing.view.openCount + if (request.outcome == LocalDrawerHardwareOutcomeV1.OPENED) 1 else 0
                val nextRepeatOpenCount = existing.view.repeatOpenCount + if (request.outcome == LocalDrawerHardwareOutcomeV1.REPEAT_OPEN_DETECTED) 1 else 0
                val nextJamCount = existing.view.jamCount + if (request.outcome == LocalDrawerHardwareOutcomeV1.DRAWER_JAMMED) 1 else 0
                // Trim oldest retained drawer-kick events by exact UTF-8 wire budget so multi-byte
                // (e.g. Arabic) reasons never exceed the 32 KiB stored record or reply ceiling.
                var keepFrom = 0
                var view: LocalDrawerHardwareAuditViewV1
                while (true) {
                    view = existing.view.copy(
                        revision = existing.view.revision.next(),
                        openCount = nextOpenCount,
                        repeatOpenCount = nextRepeatOpenCount,
                        jamCount = nextJamCount,
                        lastOutcome = request.outcome,
                        events = allEvents.subList(keepFrom, allEvents.size),
                        cashCustodyBalanceDeltaMinor = 0L,
                        updatedAt = recordedAt,
                    )
                    val fitsRecord = runCatching {
                        localSalesEncode(
                            PeripheralOutputStoredRecordV1(LocalSalesScope.from(scope), PeripheralOutputStoredBodyV1.Drawer(view)),
                            PeripheralOutputStoredRecordV1.serializer(),
                            32_768,
                        )
                    }.isSuccess
                    val fitsResult = fitsRecord && runCatching {
                        localSalesEncode(
                            LocalPeripheralOutputResultV1.DrawerRecorded(view),
                            LocalPeripheralOutputResultV1.serializer(),
                            32_768,
                        )
                    }.isSuccess
                    if (fitsResult) break
                    if (keepFrom + 1 >= allEvents.size) return peripheralRefuse("capacity_required")
                    keepFrom++
                }
                applyBody(request.drawerId, currentRecord.stored.revision, PeripheralOutputStoredBodyV1.Drawer(view), LocalPeripheralOutputResultV1.DrawerRecorded(view))
            }
        }
    }
}

public class LocalPeripheralOutputHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalPeripheralOutputCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalPeripheralOutputCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(
        LocalPeripheralOutputCodec.ORIGINAL_CLAIM_NS,
        LocalPeripheralOutputCodec.REPRINT_CLAIM_NS,
    )
    override public fun normalize(input: StoredBytes): StoredBytes =
        LocalPeripheralOutputCodec.encode(LocalPeripheralOutputCodec.decode(input))

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        val request = LocalPeripheralOutputCodec.decode(normalized)
        val resources = peripheralOutputResources(request.recordId, context.originalActorId)
        val currentRecord: LocalSalesRow<PeripheralOutputStoredBodyV1>?
        val routeRecord: LocalSalesRow<PeripheralOutputStoredBodyV1>?
        val parentJobRecord: LocalSalesRow<PeripheralOutputStoredBodyV1>?
        try {
            currentRecord = readPeripheralOutputRecord(view, request.recordId)
            routeRecord = when (request) {
                is LocalPeripheralOutputRequestV1.EnqueueOriginalJob -> readPeripheralOutputRecord(view, request.routeId)
                is LocalPeripheralOutputRequestV1.IssueMarkedReprint -> readPeripheralOutputRecord(view, request.routeId)
                is LocalPeripheralOutputRequestV1.TriggerDrawerKick -> readPeripheralOutputRecord(view, request.routeId)
                else -> null
            }
            parentJobRecord = when (request) {
                is LocalPeripheralOutputRequestV1.IssueMarkedReprint -> readPeripheralOutputRecord(view, request.parentJobId)
                else -> null
            }
        } catch (_: LocalSalesSourceUnavailable) {
            val req = peripheralOutputAuthorizationRequirement(
                context.scope, request, context.originalActorId, context.operationId, context.semanticDigest, null,
            )
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    peripheralRefuse("source_unavailable")
            }
        }
        val existingClaimOwner = when (request) {
            is LocalPeripheralOutputRequestV1.EnqueueOriginalJob ->
                view.claim(LocalPeripheralOutputCodec.originalClaim(request.sourceKind, request.sourceDocumentId, request.routeId))
            is LocalPeripheralOutputRequestV1.IssueMarkedReprint ->
                view.claim(LocalPeripheralOutputCodec.reprintClaim(request.parentJobId, request.reprintSequence))
            else -> null
        }
        val targetJobCreator = ((currentRecord?.value ?: parentJobRecord?.value) as? PeripheralOutputStoredBodyV1.Job)?.view?.createdBy
        val req = peripheralOutputAuthorizationRequirement(
            context.scope, request, context.originalActorId, context.operationId, context.semanticDigest, targetJobCreator,
        )
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    proposePeripheralOutput(
                        context.scope, context.originalActorId, request,
                        currentRecord, routeRecord, parentJobRecord, existingClaimOwner, recordedAt,
                    )
                } catch (_: LocalSalesWireCapacityExceeded) {
                    peripheralRefuse("capacity_required")
                } catch (_: LocalSalesCapacityExceeded) {
                    peripheralRefuse("capacity_required")
                }
            }
        }
    }
}

public class LocalPeripheralOutputReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalPeripheralOutputCodec.READ
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalPeripheralOutputQueryV1.serializer(), 1_024),
            LocalPeripheralOutputQueryV1.serializer(), 1_024)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        val query = localSalesDecode(normalized, LocalPeripheralOutputQueryV1.serializer(), 1_024)
        val found = readPeripheralOutputRecord(view, query.recordId)?.value
        val result: LocalPeripheralOutputReadResultV1 = when (found) {
            null -> LocalPeripheralOutputReadResultV1.NotFound
            is PeripheralOutputStoredBodyV1.Route -> LocalPeripheralOutputReadResultV1.Route(found.view)
            is PeripheralOutputStoredBodyV1.Job -> LocalPeripheralOutputReadResultV1.Job(found.view)
            is PeripheralOutputStoredBodyV1.Drawer -> LocalPeripheralOutputReadResultV1.Drawer(found.view)
        }
        val binding = ActionBinding(query.recordId, Revision(0), context.semanticDigest, null, "peripheral.output.read")
        val required = listOf(
            when (found) {
                is PeripheralOutputStoredBodyV1.Route -> AuthorizationRequirement(
                    Permission(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.PERFORM),
                    context.scope,
                    binding,
                )
                is PeripheralOutputStoredBodyV1.Drawer -> AuthorizationRequirement(
                    Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM),
                    context.scope,
                    binding,
                    owner = OwnerConstraint.OwnerPrivate(found.view.assignedCustodianId),
                )
                is PeripheralOutputStoredBodyV1.Job -> AuthorizationRequirement(
                    Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
                    context.scope,
                    binding,
                    owner = OwnerConstraint.OwnerPrivate(found.view.createdBy),
                )
                null -> AuthorizationRequirement(
                    Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
                    context.scope,
                    binding,
                    owner = OwnerConstraint.OwnerPrivate(context.actorId),
                )
            },
        )
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(result, LocalPeripheralOutputReadResultV1.serializer(), 32_768)
            }
        }
    }
}
