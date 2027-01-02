package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.cancellation.CancellationException

/**
 * Exact read-only held-source classification established ONLY by a complete, intact original
 * history scan. Never emitted for corruption, malformed evidence, misbound/late deadline
 * witnesses, authentication/custody gaps, or revoked cohost devices.
 */
public enum class LocalMasterHeldSourceClassification {
    FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE,
}

internal val HELD_PURCHASING_CAPTURED_MATCH_SOURCE_READ_KEY: ReadKey =
    ReadKey("local.purchasing.invoice.match-recognize-source", 2)
internal val HELD_PURCHASING_CAPTURED_MATCH_COMMAND_KEY: CommandKey =
    CommandKey("local.purchasing.invoice.match-recognize", 2)
internal val HELD_PURCHASING_AGGREGATE_KINDS: Set<String> = setOf(
    "local.purchasing.order",
    "local.purchasing.invoice",
    "local.purchasing.basis",
)
internal val HELD_PURCHASING_CLAIM_NAMESPACES: Set<String> = setOf(
    "local.purchasing.document",
    "local.purchasing.reference",
    "local.configuration.source",
)
internal val HELD_PURCHASING_PRODUCER_COMMANDS: Set<CommandKey> = setOf(
    CommandKey("local.purchasing.order.approve", 1),
    CommandKey("local.purchasing.invoice.record", 2),
)

/**
 * Immutable read-only snapshot captured ONLY from an otherwise completely verified original
 * history scan held solely for [RuntimeHistoryReadHold.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE].
 * Confers zero writer, operational, or business execution authority.
 */
internal class RuntimeHistoryHeldSourceSnapshot(
    val scope: BranchScope,
    val coordinates: SelfOwnedAllocationCoordinatesV1,
    val originalRecordDigest: PayloadDigest,
    val accounts: Map<DomainId, ProtectedLocalAccount>,
    val configurationsByLogin: Map<String, LocalAuthConfiguration>,
    val policies: Map<DomainId, ActivatedLocalPolicy>,
    val admissions: Map<DomainId, LocalDeviceAdmission>,
    val throttles: Map<ThrottleKey, PersistentThrottleState>,
    val accessIssuances: Map<DomainId, LocalAccessIssuance>,
    val purchasingAggregates: Map<AggregateKey, StoredAggregate>,
    val purchasingClaims: Map<ClaimKey, DomainId>,
    val purchasingProducers: Map<OperationId, RetainedCommandEvidence>,
    val committedOperationIds: Set<OperationId>,
) {
    override fun toString(): String = "RuntimeHistoryHeldSourceSnapshot([REDACTED])"
}

/**
 * Read-only current-authority evaluator for a held Master classified solely as
 * [LocalMasterHeldSourceClassification.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE].
 * Performs ZERO SQLite/native writes, NEVER opens Room, and ONLY evaluates bounded
 * captured-invoice match source reads and source-unavailable deferrals under current authority.
 */
internal class RuntimeHistoryHeldSourceEvaluator(
    private val snapshot: RuntimeHistoryHeldSourceSnapshot,
) {
    private val throttles: MutableMap<ThrottleKey, PersistentThrottleState> =
        snapshot.throttles.toMutableMap()

    internal class AuthenticatedActor(
        val principal: LocalEmployeePrincipal,
        val authorizationSnapshot: AuthorizationSnapshot,
    )

    private fun peerMatchesAdmission(peer: LocalAuthenticatedPeer, admission: LocalDeviceAdmission): Boolean =
        admission.scope == snapshot.scope && admission.scope == peer.scope &&
            admission.deviceId == peer.deviceId && admission.admitted &&
            (admission.publicKeyIdentifier != null || admission.publicFingerprint != null) &&
            (admission.publicKeyIdentifier == null || admission.publicKeyIdentifier == peer.publicKeyIdentifier) &&
            (admission.publicFingerprint == null || admission.publicFingerprint == peer.publicFingerprint)

    internal suspend fun authenticatePassword(
        peer: LocalAuthenticatedPeer,
        login: LocalLoginIdentifier,
        password: CharArray,
        passwords: LocalPasswordHasher,
        moment: MonotonicMoment,
    ): AuthenticatedActor? {
        val secretCopy = password.copyOf()
        try {
            if (secretCopy.size !in 4..1024 || !peer.isCurrent() || peer.scope != snapshot.scope) return null
            val config = snapshot.configurationsByLogin[localLoginKey(snapshot.scope, login)] ?: return null
            val account = snapshot.accounts[config.actorId] ?: return null
            val policy = snapshot.policies[config.actorId] ?: return null
            val admission = snapshot.admissions[peer.deviceId] ?: return null
            if (!peerMatchesAdmission(peer, admission)) return null
            val state = account.state
            val credential = account.credential ?: return null
            if (!state.enabled || state.revision.value == Long.MAX_VALUE || state.generation.value == Long.MAX_VALUE) {
                return null
            }
            val accountKey = ThrottleKey(snapshot.scope, config.actorId, ThrottleDimension.Account)
            val deviceKey = ThrottleKey(snapshot.scope, config.actorId, ThrottleDimension.Device(peer.deviceId))
            val accountThrottle = throttles[accountKey] ?: return null
            val deviceThrottle = throttles[deviceKey] ?: return null
            val attemptId = DomainId.random()
            val accountBegin = ThrottleReducer.begin(accountThrottle, attemptId, moment, policy.throttlePolicy)
            val deviceBegin = ThrottleReducer.begin(deviceThrottle, attemptId, moment, policy.throttlePolicy)
            if (accountBegin !is ThrottleTransition.Reserved || deviceBegin !is ThrottleTransition.Reserved) {
                if (accountBegin is ThrottleTransition.Blocked) throttles[accountKey] = accountBegin.state
                if (deviceBegin is ThrottleTransition.Blocked) throttles[deviceKey] = deviceBegin.state
                return null
            }
            throttles[accountKey] = accountBegin.state
            throttles[deviceKey] = deviceBegin.state
            val binding = CredentialBinding(snapshot.scope, config.actorId, account.credentialRevision)
            val verification = passwords.verify(secretCopy.copyOf(), binding, credential)
            val outcome = when (verification) {
                is PasswordVerificationResult.Match -> CredentialAttemptOutcome.MATCH
                is PasswordVerificationResult.Mismatch -> CredentialAttemptOutcome.MISMATCH
                is PasswordVerificationResult.Unavailable -> CredentialAttemptOutcome.VERIFIER_UNAVAILABLE
            }
            val accountEnd = ThrottleReducer.complete(accountBegin.state, attemptId, outcome, moment, policy.throttlePolicy)
            val deviceEnd = ThrottleReducer.complete(deviceBegin.state, attemptId, outcome, moment, policy.throttlePolicy)
            throttles[accountKey] = when (accountEnd) {
                is ThrottleCompletionTransition.Completed -> accountEnd.state
                is ThrottleCompletionTransition.Rejected -> accountEnd.state
            }
            throttles[deviceKey] = when (deviceEnd) {
                is ThrottleCompletionTransition.Completed -> deviceEnd.state
                is ThrottleCompletionTransition.Rejected -> deviceEnd.state
            }
            if (verification !is PasswordVerificationResult.Match || !peer.isCurrent()) return null
            val sessionId = DomainId.random()
            val identity = VerifiedLocalIdentity(
                actorId = config.actorId,
                scope = snapshot.scope,
                deviceId = peer.deviceId,
                sessionId = sessionId,
                sessionGeneration = state.generation,
                admissionRevision = admission.revision,
                purpose = AuthenticationPurpose.INTERACTIVE,
            )
            val principal = issuePrincipal(peer.connectionId, identity) ?: return null
            val authSnapshot = AuthorizationSnapshot(
                subjectId = principal.actorId,
                kind = principal.kind,
                scope = principal.scope,
                authenticationId = principal.sessionId,
                generation = state.generation,
                deviceId = principal.deviceId,
                admissionRevision = admission.revision,
                policyRevision = policy.revision,
                accountEnabled = state.enabled,
                sessionActive = true,
                deviceAdmitted = admission.admitted,
                authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
                grants = policy.grants,
            )
            return AuthenticatedActor(principal, authSnapshot)
        } finally {
            secretCopy.fill('\u0000')
        }
    }

    internal suspend fun authenticateCredentials(
        peer: LocalAuthenticatedPeer,
        credentials: LocalGatewayCredentials,
        issuerContextId: DomainId,
        moment: MonotonicMoment,
    ): AuthenticatedActor? {
        if (!peer.isCurrent() || peer.scope != snapshot.scope || credentials.connectionId != peer.connectionId) return null
        val bearer = credentials.bearer.useBytes { ParsedLocalAccessBearer.parse(it) } ?: return null
        try {
            val issuance = snapshot.accessIssuances[bearer.sessionId] ?: return null
            val account = snapshot.accounts[issuance.actorId] ?: return null
            val policy = snapshot.policies[issuance.actorId] ?: return null
            val admission = snapshot.admissions[peer.deviceId] ?: return null
            if (issuance.deviceId != peer.deviceId || !peerMatchesAdmission(peer, admission) ||
                !bearer.matches(issuance.tokenHash)
            ) return null
            val identity = VerifiedLocalIdentity(
                actorId = issuance.actorId,
                scope = issuance.scope,
                deviceId = issuance.deviceId,
                sessionId = issuance.sessionId,
                sessionGeneration = issuance.generation,
                admissionRevision = issuance.admissionRevisionAtIssue,
                purpose = issuance.authenticationPurpose,
            )
            if (!LocalAccessEligibility.matchesCurrentFacts(
                    identity, issuance, account.state, account.credentialRevision, account.credential != null,
                    admission, issuerContextId, moment,
                )
            ) return null
            val principal = TrustedPrincipalFactory(object : PrincipalVerifier by DenyAllPrincipalVerifier {
                override suspend fun verifyLocal(actual: LocalGatewayCredentials): VerifiedLocalIdentity? =
                    if (actual === credentials) identity else null
            }).authenticateLocal(credentials) ?: return null
            val authSnapshot = AuthorizationSnapshot(
                subjectId = principal.actorId,
                kind = principal.kind,
                scope = principal.scope,
                authenticationId = principal.sessionId,
                generation = issuance.generation,
                deviceId = principal.deviceId,
                admissionRevision = admission.revision,
                policyRevision = policy.revision,
                accountEnabled = account.state.enabled,
                sessionActive = true,
                deviceAdmitted = admission.admitted,
                authenticationPurpose = issuance.authenticationPurpose,
                grants = policy.grants,
            )
            return AuthenticatedActor(principal, authSnapshot)
        } finally {
            bearer.close()
        }
    }

    private suspend fun issuePrincipal(connectionId: DomainId, identity: VerifiedLocalIdentity): LocalEmployeePrincipal? {
        val placeholder = LocalGatewayCredentials(connectionId, OpaqueCredential("held-read-only-check".encodeToByteArray()))
        return try {
            TrustedPrincipalFactory(object : PrincipalVerifier by DenyAllPrincipalVerifier {
                override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? =
                    if (credentials === placeholder) identity else null
            }).authenticateLocal(placeholder)
        } finally {
            placeholder.bearer.destroy()
        }
    }

    private fun readOnlyView(): CommandReadView = object : CommandReadView {
        override val scope: BranchScope = snapshot.scope
        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = snapshot.purchasingAggregates[key]
        override suspend fun claim(key: ClaimKey): DomainId? = snapshot.purchasingClaims[key]
        override suspend fun hasOriginalPurchaseApprovalDeadline(operationId: OperationId, deadline: UtcInstant): Boolean = false
        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? {
            snapshot.purchasingProducers[operationId]?.let { return it }
            check(operationId !in snapshot.committedOperationIds) { "Retained command unavailable in held read-only mode" }
            return null
        }
    }

    internal suspend fun evaluateHeldRead(
        actor: AuthenticatedActor,
        request: ReadRequest,
        reads: List<MasterReadHandler>,
        observedAt: UtcInstant,
    ): ReadReply {
        if (request.query != HELD_PURCHASING_CAPTURED_MATCH_SOURCE_READ_KEY) {
            return ReadReply.Unavailable(ReadFailure.WRITER_NOT_QUALIFIED)
        }
        val handler = reads.singleOrNull { it.key == request.query }
            ?: return ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
        return try {
            val normalized = handler.normalize(request.payload)
            val digest = queryDigest(snapshot.scope, actor.principal.actorId, request.query, normalized)
            val prepared = handler.prepare(normalized, readOnlyView(), ReadContext(snapshot.scope, actor.principal.actorId, request.query, digest))
            val requirements = prepared.requirements.toList()
            check(requirements.size in 1..256)
            val grants = requirements.map { requirement ->
                check(requirement.scope == snapshot.scope)
                requirement.binding?.let { check(it.operationId == null && it.payloadDigest == digest) }
                when (val decision = AuthorizationEvaluator.evaluate(actor.principal, actor.authorizationSnapshot, requirement)) {
                    is AuthorizationDecision.Allowed -> decision.authorization
                    is AuthorizationDecision.Denied -> return ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
                }
            }
            ReadReply.Data(prepared.project(grants, observedAt), Revision(snapshot.committedOperationIds.size.toLong()), observedAt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            ReadReply.Unavailable(ReadFailure.STORAGE_UNCERTAIN)
        }
    }

    internal suspend fun evaluateHeldDeferredMutation(
        actor: AuthenticatedActor,
        request: MutationRequest,
        handlers: List<MasterCommandHandler>,
    ): MutationReply {
        if (request.command != HELD_PURCHASING_CAPTURED_MATCH_COMMAND_KEY ||
            request.operationId in snapshot.committedOperationIds
        ) {
            return MutationReply.Deferred(request.operationId, DeferredReason.HISTORY_INCOMPLETE)
        }
        val handler = handlers.singleOrNull { it.key == request.command }
            ?: return MutationReply.Deferred(request.operationId, DeferredReason.HISTORY_INCOMPLETE)
        return try {
            val normalized = handler.normalize(request.payload)
            val digest = semanticDigest(snapshot.scope, actor.principal.actorId, request.command, normalized)
            val prepared = handler.prepare(
                normalized,
                readOnlyView(),
                CommandContext(snapshot.scope, actor.principal.actorId, request.operationId, request.command, digest),
            )
            check(prepared.requirement.scope == snapshot.scope)
            when (AuthorizationEvaluator.evaluate(actor.principal, actor.authorizationSnapshot, prepared.requirement)) {
                is AuthorizationDecision.Allowed -> Unit
                is AuthorizationDecision.Denied ->
                    return MutationReply.Deferred(request.operationId, DeferredReason.AUTHORIZATION_DENIED)
            }
            if (prepared.admissionRestriction == PreparedMutationAdmissionRestriction.SOURCE_UNAVAILABLE) {
                MutationReply.Deferred(request.operationId, DeferredReason.CURRENT_SOURCE_UNAVAILABLE)
            } else {
                MutationReply.Deferred(request.operationId, DeferredReason.HISTORY_INCOMPLETE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            MutationReply.Deferred(request.operationId, DeferredReason.HISTORY_INCOMPLETE)
        }
    }
}
