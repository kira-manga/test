package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.MinorUnitsSerializer
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/**
 * Versioned extension router. Original v1 bytes/meaning stay exact. The v2 envelope contains a
 * canonical v1 BASE plus explicit, index-bound extensions; a missing ceiling never becomes
 * unlimited. The v3 envelope adds a complete delegated-creation configuration catalogue around
 * an unchanged v1/v2/v4 base. The v4 envelope is a self-contained multi-currency policy wire
 * used exclusively when any grant carries a non-EGP finite [PermissionLimits.maximumAmount].
 */
internal object LocalEffectivePolicyCodec {
    private const val V4 = "ukkera.activated-local-policy/v4"
    private val prefixV4 = ("{\"schema\":\"$V4\",").encodeToByteArray()
    private const val V3 = "ukkera.activated-local-policy/v3"
    private val prefixV3 = ("{\"schema\":\"$V3\",").encodeToByteArray()
    private const val V2 = "ukkera.activated-local-policy/v2"
    private val prefix = ("{\"schema\":\"$V2\",").encodeToByteArray()
    private val json = CanonicalDatabaseJson

    fun hasNonEgpMaximumAmount(value: ActivatedLocalPolicy): Boolean = value.grants.any { grant ->
        grant.limits.maximumAmount?.let { it.currency != Currency.EGP } == true ||
            grant.delegationCeiling?.maximumAmount?.let { it.currency != Currency.EGP } == true
    }

    fun requiresExtension(value: ActivatedLocalPolicy): Boolean =
        value.employeeCreationConfiguration != null ||
            value.approvalPolicy != null ||
            hasNonEgpMaximumAmount(value) ||
            value.grants.any {
                it.limits.noMonetaryCeiling != null || it.delegationCeiling?.noMonetaryCeiling != null
            }

    fun encodePolicy(value: ActivatedLocalPolicy): ByteArray = guarded {
        value.employeeCreationConfiguration?.let { configuration ->
            val base = ActivatedLocalPolicy(value.scope, value.actorId, value.revision, value.grants,
                value.sessionPolicy, value.throttlePolicy, value.approvalPolicy)
            val baseBytes = encodePolicy(base)
            val extension = configuration.copyWireBytes()
            try {
                val bytes = json.encodeToString(PolicyV3.serializer(), PolicyV3(V3,
                    baseBytes.decodeToString(throwOnInvalidSequence = true), extension)).encodeToByteArray(throwOnInvalidSequence = true)
                if (bytes.size !in 1..ProtectedLocalTable.EFFECTIVE_POLICY.maximumPlaintextBytes) {
                    bytes.fill(0); protectedLocalUnavailable()
                }
                return@guarded bytes
            } finally { baseBytes.fill(0); extension.fill(0) }
        }
        if (hasNonEgpMaximumAmount(value)) {
            val wire = PolicyV4.capture(value)
            wire.requireByteBudget()
            wire.value()
            return@guarded writeProtectedV4(PolicyV4.serializer(), wire)
        }
        if (!requiresExtension(value)) return@guarded ProtectedLocalSecurityCodec.encodePolicy(value)
        val grants = value.grants
        val baseGrants = grants.map { grant -> PermissionGrant(grant.permission, grant.scope, grant.effect,
            grant.limits.copy(noMonetaryCeiling = null), grant.ownerAccess, grant.namedSubjectId, grant.targetIds,
            grant.delegationCeiling?.copy(noMonetaryCeiling = null)) }
        val base = ActivatedLocalPolicy(value.scope, value.actorId, value.revision, baseGrants,
            value.sessionPolicy, value.throttlePolicy)
        val baseBytes = ProtectedLocalSecurityCodec.encodePolicy(base)
        try {
            val extensions = grants.mapIndexedNotNull { index, grant ->
                val limit = grant.limits.noMonetaryCeiling?.currency
                val delegation = grant.delegationCeiling?.noMonetaryCeiling?.currency
                if (limit == null && delegation == null) null else MonetaryExtension(index, limit, delegation)
            }
            val approval = value.approvalPolicy?.let { ApprovalPolicyWire(it.validForMillis,
                it.namedSelfApprovalActions.sortedBy(SecurityAction::name)) }
            val bytes = json.encodeToString(PolicyV2.serializer(), PolicyV2(V2,
                baseBytes.decodeToString(throwOnInvalidSequence = true), extensions, approval))
                .encodeToByteArray(throwOnInvalidSequence = true)
            if (bytes.size !in 1..ProtectedLocalTable.EFFECTIVE_POLICY.maximumPlaintextBytes) {
                bytes.fill(0); protectedLocalUnavailable()
            }
            bytes
        } finally { baseBytes.fill(0) }
    }

    private class DecodedPolicyEntry(
        val binding: ProtectedLocalBinding,
        val digest: PayloadDigest,
        val value: ActivatedLocalPolicy,
    )

    private const val MAX_DECODED_CACHE_ENTRIES = 8

    // Pure deterministic decode memoization keyed by exact (ProtectedLocalBinding, sha256(plaintext))
    // after live AES-GCM opening and plaintext-size validation. ActivatedLocalPolicy is immutable
    // (defensively copies grants on every getter). Any 1-bit change misses and runs full decode +
    // canonical re-encode verification.
    @Volatile
    private var recentDecoded: List<DecodedPolicyEntry> = emptyList()

    fun decodePolicy(binding: ProtectedLocalBinding, plaintext: ByteArray): ActivatedLocalPolicy = guarded {
        require(binding.table == ProtectedLocalTable.EFFECTIVE_POLICY && binding.schemaVersion == 1)
        binding.requirePlaintextSize(plaintext.size)
        val digest = sha256(plaintext)
        val current = recentDecoded
        for (entry in current) {
            if (entry.digest == digest && entry.binding == binding) return@guarded entry.value
        }
        val decoded = decodePolicyUncached(binding, plaintext)
        val updated = buildList(minOf(current.size + 1, MAX_DECODED_CACHE_ENTRIES)) {
            add(DecodedPolicyEntry(binding, digest, decoded))
            for (entry in current) {
                if (size >= MAX_DECODED_CACHE_ENTRIES) break
                if (entry.digest != digest || entry.binding != binding) add(entry)
            }
        }
        recentDecoded = updated
        decoded
    }

    private fun decodePolicyUncached(binding: ProtectedLocalBinding, plaintext: ByteArray): ActivatedLocalPolicy {
        require(binding.table == ProtectedLocalTable.EFFECTIVE_POLICY && binding.schemaVersion == 1)
        binding.requirePlaintextSize(plaintext.size)
        if (plaintext.size >= prefixV3.size && prefixV3.indices.all { plaintext[it] == prefixV3[it] }) {
            val snapshot = plaintext.copyOf()
            try {
                val wire = json.decodeFromString(PolicyV3.serializer(), snapshot.decodeToString(throwOnInvalidSequence = true))
                try {
                    require(wire.schema == V3)
                    val baseBytes = wire.basePolicy.encodeToByteArray(throwOnInvalidSequence = true)
                    val base = try {
                        require(baseBytes.size < prefixV3.size || prefixV3.indices.any { baseBytes[it] != prefixV3[it] })
                        decodePolicyUncached(binding, baseBytes)
                    } finally { baseBytes.fill(0) }
                    require(base.employeeCreationConfiguration == null)
                    val configuration = LocalEmployeeCreationConfigurationV1.decode(wire.employeeCreationConfiguration)
                    val value = ActivatedLocalPolicy(base.scope, base.actorId, base.revision, base.grants,
                        base.sessionPolicy, base.throttlePolicy, base.approvalPolicy, configuration)
                    val canonical = encodePolicy(value)
                    try { require(canonical.contentEquals(snapshot)) } finally { canonical.fill(0) }
                    return value
                } finally { wire.employeeCreationConfiguration.fill(0) }
            } finally { snapshot.fill(0) }
        }
        if (plaintext.size >= prefixV4.size && prefixV4.indices.all { plaintext[it] == prefixV4[it] }) {
            val snapshot = plaintext.copyOf()
            try {
                val wire = json.decodeFromString(PolicyV4.serializer(), snapshot.decodeToString(throwOnInvalidSequence = true))
                val value = wire.value()
                require(binding.key.scope == value.scope && binding.key.recordId == value.actorId && binding.revision == value.revision)
                require(hasNonEgpMaximumAmount(value))
                val canonical = encodePolicy(value)
                try { require(canonical.contentEquals(snapshot)) } finally { canonical.fill(0) }
                return value
            } finally { snapshot.fill(0) }
        }
        if (plaintext.size < prefix.size || prefix.indices.any { plaintext[it] != prefix[it] }) {
            return ProtectedLocalSecurityCodec.decodePolicy(binding, plaintext)
        }
        val snapshot = plaintext.copyOf()
        try {
            val wire = json.decodeFromString(PolicyV2.serializer(), snapshot.decodeToString(throwOnInvalidSequence = true))
            require(wire.schema == V2 && wire.monetaryExtensions.size <= 1024)
            val baseBytes = wire.baseV1.encodeToByteArray(throwOnInvalidSequence = true)
            val base = try { ProtectedLocalSecurityCodec.decodePolicy(binding, baseBytes) } finally { baseBytes.fill(0) }
            val grants = base.grants.toMutableList()
            var previous = -1
            for (extension in wire.monetaryExtensions) {
                require(extension.grantIndex in grants.indices && extension.grantIndex > previous &&
                    (extension.limitCurrency != null || extension.delegationCurrency != null))
                val grant = grants[extension.grantIndex]
                val limits = if (extension.limitCurrency == null) grant.limits else {
                    require(grant.limits.maximumAmount == null)
                    grant.limits.copy(noMonetaryCeiling = NoMonetaryCeiling(extension.limitCurrency))
                }
                val delegation = if (extension.delegationCurrency == null) grant.delegationCeiling else {
                    val original = checkNotNull(grant.delegationCeiling)
                    require(original.maximumAmount == null)
                    original.copy(noMonetaryCeiling = NoMonetaryCeiling(extension.delegationCurrency))
                }
                grants[extension.grantIndex] = PermissionGrant(grant.permission, grant.scope, grant.effect, limits,
                    grant.ownerAccess, grant.namedSubjectId, grant.targetIds, delegation)
                previous = extension.grantIndex
            }
            val approval = wire.approvalPolicy?.let {
                require(it.namedSelfApprovalActions.size <= 256 && it.namedSelfApprovalActions.toSet().size == it.namedSelfApprovalActions.size)
                LocalApprovalPolicy(it.validForMillis, it.namedSelfApprovalActions.toSet())
            }
            val value = ActivatedLocalPolicy(base.scope, base.actorId, base.revision, grants,
                base.sessionPolicy, base.throttlePolicy, approval)
            val canonical = encodePolicy(value)
            try { require(canonical.contentEquals(snapshot)) } finally { canonical.fill(0) }
            return value
        } finally { snapshot.fill(0) }
    }

    private inline fun <T> guarded(block: () -> T): T = try { block() }
    catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { protectedLocalUnavailable() }
}

@Serializable
private class PolicyV2(val schema: String, val baseV1: String, val monetaryExtensions: List<MonetaryExtension>,
    val approvalPolicy: ApprovalPolicyWire?)
@Serializable
private class MonetaryExtension(val grantIndex: Int, val limitCurrency: Currency?, val delegationCurrency: Currency?)
@Serializable
private class ApprovalPolicyWire(@Serializable(with = MinorUnitsSerializer::class) val validForMillis: Long,
    val namedSelfApprovalActions: List<SecurityAction>)

/** Additive envelope; legacy v1/v2 bytes remain byte-for-byte unchanged. */
@Serializable
private class PolicyV3(val schema: String, val basePolicy: String, val employeeCreationConfiguration: ByteArray)

private const val MAX_POLICY_GRANTS_V4 = 1024
private const val MAX_GRANT_TARGETS_V4 = 256
private const val POLICY_V4_SCHEMA = "ukkera.activated-local-policy/v4"

private fun <W> writeProtectedV4(serializer: KSerializer<W>, wire: W): ByteArray {
    val bytes = CanonicalDatabaseJson.encodeToString(serializer, wire).encodeToByteArray(throwOnInvalidSequence = true)
    if (bytes.size !in 1..ProtectedLocalTable.EFFECTIVE_POLICY.maximumPlaintextBytes) {
        bytes.fill(0)
        protectedLocalUnavailable()
    }
    return bytes
}

private fun <T> boundedSnapshotV4(values: Iterable<T>, maximum: Int): List<T> {
    val result = ArrayList<T>()
    for (value in values) {
        require(result.size < maximum)
        result += value
    }
    return result
}

private fun <T> checkedSetV4(values: List<T>, maximum: Int, minimum: Int = 0): Set<T> {
    require(values.size in minimum..maximum)
    val result = values.toSet()
    require(result.size == values.size)
    return result
}

/**
 * Self-contained additive v4 policy wire supporting all 11 ISO-4217 currencies in finite monetary
 * ceilings. Used exclusively when at least one grant carries a non-EGP [PermissionLimits.maximumAmount].
 */
@Serializable
private class PolicyV4(
    val schema: String,
    val scope: BranchScope,
    val actorId: DomainId,
    val revision: Revision,
    val grants: List<GrantWireV4>,
    val sessionPolicy: SessionPolicyWireV4,
    val throttlePolicy: ThrottlePolicyWireV4,
    val approvalPolicy: ApprovalPolicyWire?,
) {
    fun value(): ActivatedLocalPolicy {
        require(schema == POLICY_V4_SCHEMA && grants.size <= MAX_POLICY_GRANTS_V4)
        val approval = approvalPolicy?.let {
            require(it.namedSelfApprovalActions.size <= 256 &&
                it.namedSelfApprovalActions.toSet().size == it.namedSelfApprovalActions.size)
            LocalApprovalPolicy(it.validForMillis, it.namedSelfApprovalActions.toSet())
        }
        return ActivatedLocalPolicy(
            scope,
            actorId,
            revision,
            grants.map { it.value(scope) },
            sessionPolicy.value(),
            throttlePolicy.value(),
            approval,
        )
    }

    fun requireByteBudget() {
        val empty = PolicyV4(schema, scope, actorId, revision, emptyList(), sessionPolicy, throttlePolicy, approvalPolicy)
        val framing = writeProtectedV4(PolicyV4.serializer(), empty)
        var size = framing.size.toLong()
        framing.fill(0)
        grants.forEachIndexed { index, grant ->
            val bytes = writeProtectedV4(GrantWireV4.serializer(), grant)
            size += bytes.size + (if (index == 0) 0 else 1)
            bytes.fill(0)
            require(size <= ProtectedLocalTable.EFFECTIVE_POLICY.maximumPlaintextBytes)
        }
    }

    companion object {
        fun capture(value: ActivatedLocalPolicy): PolicyV4 = PolicyV4(
            POLICY_V4_SCHEMA,
            value.scope,
            value.actorId,
            value.revision,
            boundedSnapshotV4(value.grants, MAX_POLICY_GRANTS_V4).map { GrantWireV4.capture(it) },
            SessionPolicyWireV4(value.sessionPolicy.maximumConcurrentSessions),
            ThrottlePolicyWireV4.capture(value.throttlePolicy),
            value.approvalPolicy?.let {
                ApprovalPolicyWire(it.validForMillis, it.namedSelfApprovalActions.sortedBy(SecurityAction::name))
            },
        )
    }
}

@Serializable
private class GrantWireV4(
    val permission: PermissionWireV4,
    val scope: GrantScopeWireV4,
    val effect: GrantEffect,
    val limits: LimitsWireV4,
    val ownerAccess: OwnerAccess,
    val namedSubjectId: DomainId?,
    val targetIds: List<DomainId>?,
    val delegationCeiling: LimitsWireV4?,
) {
    fun value(policyScope: BranchScope): PermissionGrant {
        val grantScope = scope.value()
        require(when (grantScope) {
            is BranchScope -> grantScope == policyScope
            is CompanyScope -> grantScope == policyScope.company()
        })
        return PermissionGrant(
            Permission(permission.action, permission.verb),
            grantScope,
            effect,
            limits.value(),
            ownerAccess,
            namedSubjectId,
            targetIds?.let { checkedSetV4(it, MAX_GRANT_TARGETS_V4, minimum = 1) },
            delegationCeiling?.value(),
        )
    }

    companion object {
        fun capture(value: PermissionGrant): GrantWireV4 = GrantWireV4(
            PermissionWireV4(value.permission.action, value.permission.verb),
            GrantScopeWireV4.capture(value.scope),
            value.effect,
            LimitsWireV4.capture(value.limits),
            value.ownerAccess,
            value.namedSubjectId,
            value.targetIds?.let { boundedSnapshotV4(it, MAX_GRANT_TARGETS_V4).sortedBy { id -> id.value } },
            value.delegationCeiling?.let { LimitsWireV4.capture(it) },
        )
    }
}

@Serializable
private class PermissionWireV4(val action: SecurityAction, val verb: PermissionVerb)

@Serializable
private class GrantScopeWireV4(val organizationId: DomainId, val companyId: DomainId, val branchId: DomainId?) {
    fun value(): TenantScope = branchId?.let { BranchScope(organizationId, companyId, it) }
        ?: CompanyScope(organizationId, companyId)

    companion object {
        fun capture(value: TenantScope): GrantScopeWireV4 = GrantScopeWireV4(
            value.organizationId,
            value.companyId,
            when (value) {
                is BranchScope -> value.branchId
                is CompanyScope -> null
            },
        )
    }
}

@Serializable
private class LimitsWireV4(
    val maximumAmount: Money?,
    val maximumPercentageBasisPoints: Int?,
    val noMonetaryCeiling: Currency?,
) {
    fun value(): PermissionLimits = PermissionLimits(
        maximumAmount,
        maximumPercentageBasisPoints,
        noMonetaryCeiling?.let(::NoMonetaryCeiling),
    )

    companion object {
        fun capture(value: PermissionLimits): LimitsWireV4 = LimitsWireV4(
            value.maximumAmount,
            value.maximumPercentageBasisPoints,
            value.noMonetaryCeiling?.currency,
        )
    }
}

@Serializable
private class SessionPolicyWireV4(val maximumConcurrentSessions: Int) {
    fun value(): LocalSessionPolicy = LocalSessionPolicy(maximumConcurrentSessions)
}

@Serializable
private class ThrottlePolicyWireV4(
    val freeFailures: Int,
    @Serializable(with = MinorUnitsSerializer::class) val initialDelayMillis: Long,
    @Serializable(with = MinorUnitsSerializer::class) val maximumDelayMillis: Long,
    @Serializable(with = MinorUnitsSerializer::class) val attemptTimeoutMillis: Long,
) {
    fun value(): ThrottlePolicy = ThrottlePolicy(freeFailures, initialDelayMillis, maximumDelayMillis, attemptTimeoutMillis)

    companion object {
        fun capture(value: ThrottlePolicy): ThrottlePolicyWireV4 = ThrottlePolicyWireV4(
            value.freeFailures,
            value.initialDelayMillis,
            value.maximumDelayMillis,
            value.attemptTimeoutMillis,
        )
    }
}
