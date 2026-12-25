package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.KSerializer

internal const val RUNTIME_ACCOUNT_MUTATION_EVIDENCE_MAX_BYTES: Int = 16 * 1024

internal fun runtimeAccountMutationDigest(bytes: ByteArray): PayloadDigest =
    try {
        sha256(bytes)
    } finally {
        bytes.fill(0)
    }

internal fun buildAccountMutationProtectedFinalDeclaration(
    command: LocalAdministrationCommand,
    semanticDigest: PayloadDigest,
    authorization: RuntimeCommandAuthorizationSnapshotV1,
    at: MonotonicMoment,
    validate: () -> Unit,
): NativeHistoryProtectedFinalDeclaration {
    validate()
    return NativeHistoryProtectedFinalDeclaration(
        command.requestId,
        semanticDigest,
        authorization.actorId,
        authorization.sessionId,
        authorization.access.issuerContextId,
        authorization.access.issuedAt,
        at,
        authorization.access.expiresAtElapsedMillis,
    )
}

internal fun validateAccountMutationEvidenceEnvelope(
    schema: String,
    expectedProfile: String,
    command: LocalAdministrationCommand,
    requirement: RuntimeCommandRequirementV1,
    authorization: RuntimeCommandAuthorizationSnapshotV1,
    at: MonotonicMoment,
    images: List<RuntimeAuthenticationImageV1>,
    maxImages: Int,
    validateTarget: () -> Unit,
) {
    require(schema == expectedProfile)
    authorization.validate()
    validateTarget()
    require(requirement.value() == sessionRevocationRequirement(authorization.scope, authorization.actorId, command))
    val access = authorization.access
    require(
        at.bootId == access.observedAt.bootId &&
            at.elapsedMillis >= access.observedAt.elapsedMillis &&
            at.elapsedMillis < access.expiresAtElapsedMillis,
    )
    require(images.size == maxImages)
    images.forEach { it.validate() }
    require(
        images[0].table == RuntimeHistoryTableV2.ACCOUNT &&
            images[0].recordId == command.targetId &&
            images[0].dimension == null &&
            images[0].revision == command.expectedRevision.next(),
    )
    require(
        images[1].table == RuntimeHistoryTableV2.AUTH_EVENT &&
            images[1].recordId == command.requestId &&
            images[1].dimension == null &&
            images[1].revision == Revision(0),
    )
}

internal class CapturedAccountMutationAuthorization(
    val requirement: RuntimeCommandRequirementV1,
    val snapshot: RuntimeCommandAuthorizationSnapshotV1,
)

internal fun captureAccountMutationAuthorization(
    principal: LocalEmployeePrincipal,
    facts: RoomLocalAuthorizationFacts,
    permitted: AuthorizedAction,
    command: LocalAdministrationCommand,
    observed: RoomLocalAuthorizationObservation,
    event: LocalAuthEvent,
    expectedEventKind: LocalAuthEventKind,
    expectedSessionId: DomainId?,
): CapturedAccountMutationAuthorization {
    val requirement = sessionRevocationRequirement(principal.scope, principal.actorId, command)
    val snapshot = RuntimeCommandAuthorizationSnapshotV1.capture(principal, facts, observed)
    require(
        permitted.isBoundTo(requirement, principal.actorId) &&
            permitted.approvalId == null &&
            permitted.principalKind == principal.kind &&
            permitted.authenticationId == principal.sessionId &&
            permitted.generation == principal.generation &&
            permitted.policyRevision == facts.policy.revision,
    )
    require(
        event.scope == principal.scope &&
            event.eventId == command.requestId &&
            event.kind == expectedEventKind &&
            event.targetId == command.targetId &&
            event.operatorId == principal.actorId &&
            event.sessionId == expectedSessionId &&
            event.accountRevision == command.expectedRevision.next() &&
            event.contentDigest == localAdministrationRequestDigest(principal.scope, principal.actorId, command),
    )
    return CapturedAccountMutationAuthorization(RuntimeCommandRequirementV1.capture(requirement), snapshot)
}

internal class RuntimeAccountMutationEvidenceProfileCodec<T, D>(
    profile: String,
    private val serializer: KSerializer<T>,
    private val dependenciesSerializer: KSerializer<D>,
    private val validate: (T) -> Unit,
    private val dependenciesOf: (T) -> D,
    private val maxBytes: Int = RUNTIME_ACCOUNT_MUTATION_EVIDENCE_MAX_BYTES,
) {
    private val prefix: ByteArray = ("{\"schema\":\"$profile\",").encodeToByteArray()

    fun hasProfile(bytes: ByteArray): Boolean =
        bytes.size in prefix.size..maxBytes && prefix.indices.all { bytes[it] == prefix[it] }

    fun encode(value: T): ByteArray = guarded {
        validate(value)
        val bytes = CanonicalDatabaseJson.encodeToString(serializer, value)
            .encodeToByteArray(throwOnInvalidSequence = true)
        if (bytes.size !in 1..maxBytes) {
            bytes.fill(0)
            historyCapacityV2(false)
        }
        bytes
    }

    fun decode(bytes: ByteArray): T = guarded {
        historyCapacityV2(bytes.size in 1..maxBytes)
        val value = CanonicalDatabaseJson.decodeFromString(
            serializer,
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        val canonical = encode(value)
        try {
            historyShapeV2(canonical.contentEquals(bytes))
        } finally {
            canonical.fill(0)
        }
        value
    }

    fun dependencies(value: T): ByteArray =
        CanonicalDatabaseJson.encodeToString(dependenciesSerializer, dependenciesOf(value)).encodeToByteArray()

    private inline fun <R> guarded(block: () -> R): R =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: RuntimeHistoryFormatRejectedV2) {
            throw failure
        } catch (_: Exception) {
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
}
