package com.ukkera.pos.database

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Actual production Room/native bridge: ONE original protected store/source/sole writer.
 * This full review takes no employee password, makes no INSERT and grants no local session.
 * Native independently joins the genuine original cut, head verification and retained definition. */
internal class RoomSelfOwnedEmployeeEnrollments(
    private val owner: RoomRuntimeHistoryOwner,
    private val store: RoomLocalSecurityStore,
    private val source: RoomCurrentLocalAuthorizationSource,
    val administration: RoomLocalCredentialAdministration,
    val native: LocalCompanyEmployeeEnrollments,
) {
    init { check(store.database === owner.database && source.belongsTo(store)) }

    /** Pure qualification with the ORIGINAL unchanged production codecs before dispatch.
     * Complete semantic bytes, not caller login/actor labels or a partial definition hash. */
    fun matchesRetained(requested: LocalEmployeeEnrollmentDefinition, requestId: DomainId,
        definition: LocalAccountProvisioning, credentialWasProvided: Boolean): Boolean {
        if (requested.request.requestId != requestId || requested.credentialWasProvided != credentialWasProvided ||
            definition.policy.scope != owner.originalScope) return false
        val policy = LocalEffectivePolicyCodec.encodePolicy(definition.policy)
        val configuration = LocalAuthenticationCodec.encodeConfiguration(LocalAuthConfiguration(owner.originalScope,
            definition.actorId, Revision(0), definition.login, definition.tokenPolicy))
        return try {
            val captured = LocalEmployeeEnrollmentDefinition.capture(requestId, definition, credentialWasProvided,
                policy, configuration, requested.admissions)
            val actual = captured.copyWireBytes(); val retained = requested.copyWireBytes()
            try { actual.contentEquals(retained) } finally { actual.fill(0); retained.fill(0) }
        } finally { policy.fill(0); configuration.fill(0) }
    }

    suspend fun prepare(requestId: DomainId, definition: LocalAccountProvisioning, credentialWasProvided: Boolean):
        LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> {
        currentCoroutineContext().ensureActive()
        check(owner.operational && definition.policy.scope == owner.originalScope &&
            definition.actorId != owner.originalRecord.record.allocation.coordinates.firstActorId)
        val requested = store.transaction { transaction ->
            val scope = owner.originalScope; val actor = definition.actorId
            fun refuseWithDiag(check: String): Nothing {
                PosDiag.warn(
                    component = "db.employee_enroll",
                    event = "prepare_refused",
                    fields = mapOf("check" to check, "requestId" to requestId.value),
                )
                transaction.refuse()
            }
            if (transaction.readAuthEvent(scope, requestId) != null) refuseWithDiag("existing_auth_event")
            if (transaction.readProtectedAccount(scope, actor) != null) refuseWithDiag("existing_account")
            if (transaction.readPolicy(scope, actor) != null) refuseWithDiag("existing_policy")
            if (transaction.readAuthConfiguration(scope, actor) != null) refuseWithDiag("existing_auth_config")
            if (transaction.resolveLogin(scope, definition.login) != null) refuseWithDiag("duplicate_login")
            val admissions = transaction.readAdmissions(scope).sortedBy { it.deviceId.value }
            val admittedSet = admissions.filter { it.admitted }.map { it.deviceId }.toSet()
            if (admittedSet != definition.admittedDeviceIds) {
                PosDiag.warn(
                    component = "db.employee_enroll",
                    event = "prepare_refused",
                    fields = mapOf(
                        "check" to "admitted_devices_mismatch",
                        "expectedCount" to admittedSet.size.toString(),
                        "suppliedCount" to definition.admittedDeviceIds.size.toString(),
                    ),
                )
                transaction.refuse()
            }
            val dimensions = listOf<ThrottleDimension>(ThrottleDimension.Account) + admissions.map { ThrottleDimension.Device(it.deviceId) }
            for (dimension in dimensions) if (transaction.readThrottle(ThrottleKey(scope, actor, dimension)) != null) refuseWithDiag("existing_throttle")
            val accounts = mutableSetOf<DomainId>()
            transaction.forEachAccount(scope) { account -> check(accounts.add(account.state.actorId)) }
            if (accounts.size >= 4096 || actor in accounts) refuseWithDiag("account_limit")
            transaction.ensureAuthorizationHealthy()
            val policy = try {
                LocalEffectivePolicyCodec.encodePolicy(definition.policy)
            } catch (e: Exception) {
                PosDiag.warn("db.employee_enroll", "prepare_refused", fields = mapOf("check" to "policy_encode_failed"), error = e)
                throw e
            }
            val configuration = try {
                LocalAuthenticationCodec.encodeConfiguration(LocalAuthConfiguration(scope, actor,
                    Revision(0), definition.login, definition.tokenPolicy))
            } catch (e: Exception) {
                policy.fill(0)
                PosDiag.warn("db.employee_enroll", "prepare_refused", fields = mapOf("check" to "config_encode_failed"), error = e)
                throw e
            }
            try {
                LocalEmployeeEnrollmentDefinition.capture(requestId, definition, credentialWasProvided, policy, configuration, admissions)
            } catch (e: Exception) {
                PosDiag.warn("db.employee_enroll", "prepare_refused", fields = mapOf("check" to "capture_failed"), error = e)
                throw e
            } finally { policy.fill(0); configuration.fill(0) }
        }
        // Serialize native employee-enrollment prepare with Room business loans so enrolling
        // while a LAN client is active never fails with BUSY (#887).
        return owner.serialPublicationLoan { loan ->
            check(owner.operational && loan.original.record.pending == null)
            native.prepare(requested, loan.original)
        }
    }

    suspend fun currentAdmittedDeviceIds(): Set<DomainId> {
        currentCoroutineContext().ensureActive()
        check(owner.operational)
        return store.readOnlyTransaction { transaction ->
            transaction.ensureAuthorizationHealthy()
            transaction.admittedDeviceIds(owner.originalScope)
        }
    }

    suspend fun isLoginTaken(login: LocalLoginIdentifier): Boolean {
        currentCoroutineContext().ensureActive()
        check(owner.operational)
        return store.readOnlyTransaction { transaction ->
            transaction.ensureAuthorizationHealthy()
            transaction.resolveLogin(owner.originalScope, login) != null
        }
    }
}
