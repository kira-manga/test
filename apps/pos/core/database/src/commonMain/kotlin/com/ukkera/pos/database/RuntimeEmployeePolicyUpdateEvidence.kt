package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal fun branchEmployeePolicyUpdateDigest(
    scope: BranchScope,
    operatorId: DomainId,
    requestId: DomainId,
    nextPolicy: ActivatedLocalPolicy,
): PayloadDigest {
    val encodedNext = LocalEffectivePolicyCodec.encodePolicy(nextPolicy)
    val policyDigest = try { sha256(encodedNext) } finally { encodedNext.fill(0) }
    val bytes = frame(
        listOf(
            "ukkera.local-branch-employee-policy-update/v1",
            scope.organizationId.value,
            scope.companyId.value,
            scope.branchId.value,
            operatorId.value,
            requestId.value,
            nextPolicy.actorId.value,
            nextPolicy.revision.value.toString(),
            policyDigest.value,
        ).map(String::encodeToByteArray),
    )
    return try { sha256(bytes) } finally { bytes.fill(0) }
}

internal fun branchEmployeePolicyUpdateRequirement(
    scope: BranchScope,
    operatorId: DomainId,
    requestId: DomainId,
    targetId: DomainId,
    expectedAccountRevision: Revision,
    nextPolicy: ActivatedLocalPolicy,
): AuthorizationRequirement = AuthorizationRequirement(
    Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
    scope,
    ActionBinding(
        targetId,
        expectedAccountRevision,
        branchEmployeePolicyUpdateDigest(scope, operatorId, requestId, nextPolicy),
        OperationId(requestId.value),
        "local-credential-administration",
    ),
)

@Serializable
internal data class RuntimeEmployeePolicyUpdateImageV1(
    val tableTag: Int,
    val recordId: DomainId,
    val revision: Revision,
    val plaintextDigest: PayloadDigest,
) {
    val table: RuntimeHistoryTableV2 get() = RuntimeHistoryTableV2.fromTag(tableTag)
    val protectedTable: ProtectedLocalTable
        get() = when (table) {
            RuntimeHistoryTableV2.POLICY -> ProtectedLocalTable.EFFECTIVE_POLICY
            RuntimeHistoryTableV2.ACCOUNT -> ProtectedLocalTable.ACCOUNT
            RuntimeHistoryTableV2.AUTH_EVENT -> ProtectedLocalTable.AUTH_EVENT
            else -> throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
    val mutation: RuntimeHistoryMutationKindV2
        get() = if (table == RuntimeHistoryTableV2.AUTH_EVENT) RuntimeHistoryMutationKindV2.INSERT
        else RuntimeHistoryMutationKindV2.UPDATE

    fun validate() {
        require(table in setOf(RuntimeHistoryTableV2.POLICY, RuntimeHistoryTableV2.ACCOUNT, RuntimeHistoryTableV2.AUTH_EVENT))
        if (table == RuntimeHistoryTableV2.AUTH_EVENT) require(revision == Revision(0))
        else require(revision.value >= 1L)
    }

    fun key(scope: BranchScope): ByteArray = runtimeSecurityKey(
        table,
        listOf(scope.storageKey(), recordId.value),
    )

    fun matches(binding: ProtectedLocalBinding): Boolean =
        binding.revision == revision && when (table) {
            RuntimeHistoryTableV2.POLICY -> (binding.key as? ProtectedLocalRecordKey.EffectivePolicy)?.actorId == recordId
            RuntimeHistoryTableV2.ACCOUNT -> (binding.key as? ProtectedLocalRecordKey.Account)?.actorId == recordId
            RuntimeHistoryTableV2.AUTH_EVENT -> (binding.key as? ProtectedLocalRecordKey.AuthEvent)?.eventId == recordId
            else -> false
        }

    fun toReplayImage(previousPlaintextDigest: PayloadDigest?): RuntimePolicyActivationReplayImage =
        RuntimePolicyActivationReplayImage.capture(
            LocalEmployeePolicyActivationProtectedImage(
                table = protectedTable,
                recordId = recordId,
                revision = revision,
                previousPlaintextDigest = previousPlaintextDigest,
                plaintextDigest = plaintextDigest,
            ),
        )

    override fun toString(): String = "RuntimeEmployeePolicyUpdateImageV1([REDACTED])"

    companion object {
        fun capture(binding: ProtectedLocalBinding, plaintextDigest: PayloadDigest): RuntimeEmployeePolicyUpdateImageV1 =
            when (val key = binding.key) {
                is ProtectedLocalRecordKey.EffectivePolicy ->
                    RuntimeEmployeePolicyUpdateImageV1(RuntimeHistoryTableV2.POLICY.tag, key.actorId, binding.revision, plaintextDigest)
                is ProtectedLocalRecordKey.Account ->
                    RuntimeEmployeePolicyUpdateImageV1(RuntimeHistoryTableV2.ACCOUNT.tag, key.actorId, binding.revision, plaintextDigest)
                is ProtectedLocalRecordKey.AuthEvent ->
                    RuntimeEmployeePolicyUpdateImageV1(RuntimeHistoryTableV2.AUTH_EVENT.tag, key.eventId, binding.revision, plaintextDigest)
                else -> throw IllegalStateException("Unsupported employee policy update protected image: ${key.table}")
            }.also { it.validate() }
    }
}

@Serializable
internal data class RuntimeEmployeePolicyUpdateTargetV1(
    val targetId: DomainId,
    val expectedAccountRevision: Revision,
    val accountBeforeDigest: PayloadDigest,
    val previousPolicyRevision: Revision,
    val previousPolicyDigest: PayloadDigest,
    val nextPolicyJson: String,
    val revokeSessions: Boolean,
) {
    fun decodeNextPolicy(scope: BranchScope): ActivatedLocalPolicy {
        val bytes = nextPolicyJson.encodeToByteArray(throwOnInvalidSequence = true)
        return try {
            val binding = ProtectedLocalBinding(
                ProtectedLocalRecordKey.EffectivePolicy(scope, targetId),
                previousPolicyRevision.next(),
            )
            val decoded = LocalEffectivePolicyCodec.decodePolicy(binding, bytes)
            val canonical = LocalEffectivePolicyCodec.encodePolicy(decoded)
            try {
                require(canonical.contentEquals(bytes))
            } finally {
                canonical.fill(0)
            }
            decoded
        } finally {
            bytes.fill(0)
        }
    }

    fun validate(scope: BranchScope, operatorId: DomainId) {
        require(targetId != operatorId)
        require(expectedAccountRevision.value < Long.MAX_VALUE - 1L)
        require(previousPolicyRevision.value in 0L until Long.MAX_VALUE)
        require(nextPolicyJson.length in 1..MAX_POLICY_JSON_CHARS)
        val next = decodeNextPolicy(scope)
        require(next.scope == scope && next.actorId == targetId && next.revision == previousPolicyRevision.next())
    }

    override fun toString(): String = "RuntimeEmployeePolicyUpdateTargetV1([REDACTED])"

    companion object {
        const val MAX_POLICY_JSON_CHARS: Int = 32 * 1024
    }
}

@Serializable
internal data class RuntimeEmployeePolicyUpdateDependenciesV1(
    val operator: RuntimeCommandAuthorizationDependenciesV1,
    val targetAccount: PayloadDigest,
    val targetPolicy: PayloadDigest,
) {
    override fun toString(): String = "RuntimeEmployeePolicyUpdateDependenciesV1([REDACTED])"
}

/**
 * Signed runtime-history evidence for a live Branch Manager / Admin employee policy update
 * (`RoomLocalAdministrationService.updateEmployeePolicy`, #728 / #715).
 *
 * Binds the interactive operator authorization, non-escalation & delegation-ceiling check,
 * target BEFORE policy/account digests, canonical replacement policy, optional session
 * revocation when active sessions exceed the new cap, and exact protected plaintext images.
 */
@Serializable
internal data class RuntimeEmployeePolicyUpdateEvidenceV1(
    val schema: String = PROFILE,
    val requestId: DomainId,
    val target: RuntimeEmployeePolicyUpdateTargetV1,
    val requirement: RuntimeCommandRequirementV1,
    val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val at: MonotonicMoment,
    val images: List<RuntimeEmployeePolicyUpdateImageV1>,
) {
    val purpose: RuntimeWritePurposeV2 get() = RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION
    val semanticDigest: PayloadDigest
        get() = branchEmployeePolicyUpdateDigest(
            authorization.scope,
            authorization.actorId,
            requestId,
            target.decodeNextPolicy(authorization.scope),
        )
    val dependencies: RuntimeEmployeePolicyUpdateDependenciesV1
        get() = RuntimeEmployeePolicyUpdateDependenciesV1(
            authorization.dependencies,
            target.accountBeforeDigest,
            target.previousPolicyDigest,
        )

    fun protectedFinalDeclaration(): NativeHistoryProtectedFinalDeclaration {
        validate()
        return NativeHistoryProtectedFinalDeclaration(
            requestId,
            semanticDigest,
            authorization.actorId,
            authorization.sessionId,
            authorization.access.issuerContextId,
            authorization.access.issuedAt,
            at,
            authorization.access.expiresAtElapsedMillis,
        )
    }

    fun validate() {
        require(schema == PROFILE)
        authorization.validate()
        target.validate(authorization.scope, authorization.actorId)
        val nextPolicy = target.decodeNextPolicy(authorization.scope)
        require(
            requirement.value() == branchEmployeePolicyUpdateRequirement(
                authorization.scope,
                authorization.actorId,
                requestId,
                target.targetId,
                target.expectedAccountRevision,
                nextPolicy,
            ),
        )
        val access = authorization.access
        require(
            at.bootId == access.observedAt.bootId &&
                at.elapsedMillis >= access.observedAt.elapsedMillis &&
                at.elapsedMillis < access.expiresAtElapsedMillis,
        )
        val expectedCount = if (target.revokeSessions) 3 else 2
        require(images.size == expectedCount)
        images.forEach { it.validate() }
        require(
            images[0].table == RuntimeHistoryTableV2.POLICY &&
                images[0].recordId == target.targetId &&
                images[0].revision == nextPolicy.revision,
        )
        if (target.revokeSessions) {
            require(
                images[1].table == RuntimeHistoryTableV2.ACCOUNT &&
                    images[1].recordId == target.targetId &&
                    images[1].revision == target.expectedAccountRevision.next(),
            )
            require(
                images[2].table == RuntimeHistoryTableV2.AUTH_EVENT &&
                    images[2].recordId == requestId &&
                    images[2].revision == Revision(0),
            )
        } else {
            require(
                images[1].table == RuntimeHistoryTableV2.AUTH_EVENT &&
                    images[1].recordId == requestId &&
                    images[1].revision == Revision(0),
            )
        }
    }

    override fun toString(): String = "RuntimeEmployeePolicyUpdateEvidenceV1([REDACTED])"

    companion object {
        const val PROFILE: String = "ukkera.runtime-branch-employee-policy-update-evidence/v1"
        const val MAX_IMAGES: Int = 3
    }
}

internal class RuntimeEmployeePolicyUpdateCapture private constructor(
    val requestId: DomainId,
    val target: RuntimeEmployeePolicyUpdateTargetV1,
    private val requirement: RuntimeCommandRequirementV1,
    private val authorization: RuntimeCommandAuthorizationSnapshotV1,
    private val at: MonotonicMoment,
    val semanticDigest: PayloadDigest,
) {
    val scope: BranchScope get() = authorization.scope
    val actorId: DomainId get() = authorization.actorId
    val maxImages: Int get() = if (target.revokeSessions) 3 else 2
    val images = mutableListOf<RuntimeEmployeePolicyUpdateImageV1>()

    fun captureImage(binding: ProtectedLocalBinding, plaintextDigest: PayloadDigest) {
        check(binding.key.scope == scope && images.size < maxImages)
        images += RuntimeEmployeePolicyUpdateImageV1.capture(binding, plaintextDigest)
    }

    fun evidence(): RuntimeEmployeePolicyUpdateEvidenceV1 = RuntimeEmployeePolicyUpdateEvidenceV1(
        requestId = requestId,
        target = target,
        requirement = requirement,
        authorization = authorization,
        at = at,
        images = images.toList(),
    ).also { it.validate() }

    override fun toString(): String = "RuntimeEmployeePolicyUpdateCapture([REDACTED])"

    companion object {
        fun capture(
            principal: LocalEmployeePrincipal,
            facts: RoomLocalAuthorizationFacts,
            permitted: AuthorizedAction,
            observed: RoomLocalAuthorizationObservation,
            event: LocalAuthEvent,
            targetBefore: ProtectedLocalAccount,
            previousPolicy: ActivatedLocalPolicy,
            nextPolicy: ActivatedLocalPolicy,
        ): RuntimeEmployeePolicyUpdateCapture? {
            val before = targetBefore.state
            if (before.actorId == principal.actorId ||
                before.scope != principal.scope ||
                previousPolicy.scope != principal.scope ||
                previousPolicy.actorId != before.actorId ||
                nextPolicy.scope != principal.scope ||
                nextPolicy.actorId != before.actorId ||
                previousPolicy.revision.value >= Long.MAX_VALUE ||
                nextPolicy.revision != previousPolicy.revision.next() ||
                before.revision.value >= Long.MAX_VALUE - 1L ||
                before.generation.value >= Long.MAX_VALUE - 1L
            ) {
                return null
            }
            if (!BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = principal.scope,
                    operatorId = principal.actorId,
                    operatorPolicy = facts.policy,
                    previousPolicy = previousPolicy,
                    nextPolicy = nextPolicy,
                )
            ) {
                return null
            }
            val revokeSessions = before.sessions.count { it.status == SessionStatus.ACTIVE } >
                nextPolicy.sessionPolicy.maximumConcurrentSessions
            val expectedAccountRevisionAfter = if (revokeSessions) before.revision.next() else before.revision
            val requirement = branchEmployeePolicyUpdateRequirement(
                principal.scope,
                principal.actorId,
                event.eventId,
                before.actorId,
                before.revision,
                nextPolicy,
            )
            val digest = branchEmployeePolicyUpdateDigest(principal.scope, principal.actorId, event.eventId, nextPolicy)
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
                    event.kind == LocalAuthEventKind.POLICY_ACTIVATED &&
                    event.targetId == before.actorId &&
                    event.operatorId == principal.actorId &&
                    event.sessionId == null &&
                    event.accountRevision == expectedAccountRevisionAfter &&
                    event.contentDigest == digest,
            )
            val encodedNext = LocalEffectivePolicyCodec.encodePolicy(nextPolicy)
            val nextJson = try { encodedNext.decodeToString(throwOnInvalidSequence = true) } finally { encodedNext.fill(0) }
            val target = RuntimeEmployeePolicyUpdateTargetV1(
                targetId = before.actorId,
                expectedAccountRevision = before.revision,
                accountBeforeDigest = policyUpdateDigest(ProtectedLocalSecurityCodec.encodeAccount(targetBefore)),
                previousPolicyRevision = previousPolicy.revision,
                previousPolicyDigest = policyUpdateDigest(LocalEffectivePolicyCodec.encodePolicy(previousPolicy)),
                nextPolicyJson = nextJson,
                revokeSessions = revokeSessions,
            )
            target.validate(principal.scope, principal.actorId)
            return RuntimeEmployeePolicyUpdateCapture(
                requestId = event.eventId,
                target = target,
                requirement = RuntimeCommandRequirementV1.capture(requirement),
                authorization = snapshot,
                at = event.at,
                semanticDigest = digest,
            )
        }
    }
}

internal object RuntimeEmployeePolicyUpdateEvidenceCodec {
    private const val MAX_BYTES: Int = 48 * 1024
    private val json = Json {
        encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = false; isLenient = false
        coerceInputValues = false; allowSpecialFloatingPointValues = false; allowStructuredMapKeys = false; prettyPrint = false
    }
    private val prefix = ("{\"schema\":\"" + RuntimeEmployeePolicyUpdateEvidenceV1.PROFILE + "\",").encodeToByteArray()

    fun hasProfile(bytes: ByteArray): Boolean = bytes.size in prefix.size..MAX_BYTES && prefix.indices.all { bytes[it] == prefix[it] }

    fun encode(value: RuntimeEmployeePolicyUpdateEvidenceV1): ByteArray = guarded {
        value.validate()
        val bytes = json.encodeToString(RuntimeEmployeePolicyUpdateEvidenceV1.serializer(), value)
            .encodeToByteArray(throwOnInvalidSequence = true)
        if (bytes.size !in 1..MAX_BYTES) { bytes.fill(0); historyCapacityV2(false) }
        bytes
    }

    fun decode(bytes: ByteArray): RuntimeEmployeePolicyUpdateEvidenceV1 = guarded {
        historyCapacityV2(bytes.size in 1..MAX_BYTES)
        val value = json.decodeFromString(
            RuntimeEmployeePolicyUpdateEvidenceV1.serializer(),
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        val canonical = encode(value)
        try { historyShapeV2(canonical.contentEquals(bytes)) } finally { canonical.fill(0) }
        value
    }

    fun dependencies(value: RuntimeEmployeePolicyUpdateEvidenceV1): ByteArray =
        json.encodeToString(RuntimeEmployeePolicyUpdateDependenciesV1.serializer(), value.dependencies).encodeToByteArray()

    private inline fun <T> guarded(block: () -> T): T = try { block() }
    catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: RuntimeHistoryFormatRejectedV2) { throw failure }
    catch (_: Exception) { throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED) }
}

private fun policyUpdateDigest(bytes: ByteArray): PayloadDigest = try { sha256(bytes) } finally { bytes.fill(0) }
