package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/**
 * Shared bounded replay core for both founding-original and enrolled-employee historical
 * authentication/administration reducers. Holds only the verified historical account, policy,
 * admission, configuration, active session issuance working set, and mutation/row counters;
 * never restores bearers or grants current authority.
 */
internal class RuntimeAuthenticationReplayCore(
    val scope: BranchScope,
    val actor: DomainId,
    val cohostDeviceId: DomainId,
    var account: ProtectedLocalAccount,
    var policy: ActivatedLocalPolicy,
    var admission: LocalDeviceAdmission,
    val configuration: LocalAuthConfiguration,
    var policyDigest: PayloadDigest,
    val cohostAdmissionDigest: PayloadDigest,
    val configurationDigest: PayloadDigest,
    val rows: LongArray,
    initialMutationCount: Long,
) {
    internal data class Issuance(val access: LocalAccessIssuance, val refresh: LocalRefreshIssuance)

    val issuances: LinkedHashMap<DomainId, Issuance> = linkedMapOf()
    val additionalAdmissions: LinkedHashMap<DomainId, LocalDeviceAdmission> = linkedMapOf()
    var mutationCount: Long = initialMutationCount
        private set

    val sessionCount: Long get() = account.state.sessions.size.toLong()
    val tipCount: Long get() = rows.sum()
    fun count(table: RuntimeHistoryTableV2): Long = rows[table.ordinal]

    fun currentAccountDigest(): PayloadDigest = replayDigest(ProtectedLocalSecurityCodec.encodeAccount(account))

    fun dependencies(): RuntimeThrottleDependenciesV1 = RuntimeThrottleDependenciesV1(
        currentAccountDigest(), policyDigest, cohostAdmissionDigest, configurationDigest,
    )

    fun authenticationAdmission(deviceId: DomainId): LocalDeviceAdmission =
        if (deviceId == cohostDeviceId) admission else additionalAdmissions[deviceId] ?: replayMalformed()

    fun authenticationDependencies(device: LocalDeviceAdmission): RuntimeThrottleDependenciesV1 =
        if (device.deviceId == cohostDeviceId) dependencies()
        else RuntimeThrottleDependenciesV1(
            currentAccountDigest(), policyDigest,
            replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(device)), configurationDigest,
        )

    fun applyPolicyActivation(source: NativeEmployeePolicyActivationHistorySource) {
        val transition = RuntimeEmployeePolicyActivationTransition(source, account, policy)
        policy = transition.policy
        policyDigest = transition.policyDigest
        account = transition.account
        accountPolicyActivationImages(transition.images)
    }

    fun recordAuthEventMutation() {
        mutationCount = historyAddV2(mutationCount, 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS)
        rows[RuntimeHistoryTableV2.AUTH_EVENT.ordinal] = historyAddV2(
            rows[RuntimeHistoryTableV2.AUTH_EVENT.ordinal], 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS,
        )
    }

    fun recordSingleMutation() {
        mutationCount = historyAddV2(mutationCount, 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    }

    fun accountPolicyActivationImages(images: List<RuntimePolicyActivationReplayImage>) {
        mutationCount = historyAddV2(mutationCount, images.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
        for (image in images) if (image.mutation == RuntimeHistoryMutationKindV2.INSERT)
            rows[image.table.ordinal] = historyAddV2(rows[image.table.ordinal], 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    }

    fun accountImages(images: List<RuntimeAuthenticationImageV1>) {
        mutationCount = historyAddV2(mutationCount, images.size.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
        for (image in images) if (image.mutation == RuntimeHistoryMutationKindV2.INSERT)
            rows[image.table.ordinal] = historyAddV2(rows[image.table.ordinal], 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    }

    fun replaceAccount(next: LocalAccountSessionState, images: MutableList<RuntimeAuthenticationImageV1>) {
        account = ProtectedLocalAccount(next, account.credentialRevision, account.credential)
        images += replayImage(ProtectedLocalRecordKey.Account(scope, actor), next.revision, ProtectedLocalSecurityCodec.encodeAccount(account))
    }

    private fun authEventImage(
        value: RuntimeAuthenticationEvidenceV1,
        kind: LocalAuthEventKind,
        sessionId: DomainId,
    ): RuntimeAuthenticationImageV1 = replayImage(
        ProtectedLocalRecordKey.AuthEvent(scope, value.eventId),
        Revision(0),
        LocalAuthenticationCodec.encodeEvent(
            LocalAuthEvent(scope, value.eventId, kind, actor, actor, sessionId, account.state.revision, value.at, null),
        ),
    )

    fun authentication(
        value: RuntimeAuthenticationEvidenceV1,
        requireCredential: Boolean,
        applyThrottle: (RuntimeThrottleEvidenceV1) -> List<RuntimeAuthenticationImageV1>,
    ) {
        value.validate()
        val device = authenticationAdmission(value.deviceId)
        historyShapeV2(
            (!requireCredential || account.credential != null) &&
                value.scope == scope && value.actorId == actor && device.admitted &&
                value.dependencies == authenticationDependencies(device),
        )
        val images = mutableListOf<RuntimeAuthenticationImageV1>()
        value.throttle?.let { images += applyThrottle(it) }
        val now = LocalAuthenticationObservation(value.issuerContextId, value.at)
        if (value.action == RuntimeAuthenticationActionV1.LOGOUT) {
            val previous = checkNotNull(value.previousSessionId)
            val old = checkNotNull(issuances[previous])
            val session = account.state.sessions.singleOrNull { it.sessionId == previous }
            historyShapeV2(session?.status == SessionStatus.ACTIVE && old.access.deviceId == value.deviceId)
            val transition = LocalSessions.revoke(account.state, previous) as? SessionTransition.Applied ?: replayMalformed()
            replaceAccount(transition.state, images)
            images += authEventImage(value, LocalAuthEventKind.LOGGED_OUT, previous)
        } else {
            val previous = value.previousSessionId?.let { checkNotNull(issuances[it]) }
            if (value.action == RuntimeAuthenticationActionV1.REFRESH) {
                val retained = checkNotNull(previous)
                historyShapeV2(
                    retained.access.deviceId == value.deviceId &&
                        LocalRefreshEligibility.matchesCurrentFacts(
                            retained.refresh, retained.access, account, device, configuration, now,
                        ),
                )
            } else {
                val expired = account.state.sessions.filter { session ->
                    if (session.status != SessionStatus.ACTIVE || session.authenticationPurpose != AuthenticationPurpose.INTERACTIVE) false
                    else {
                        val retained = checkNotNull(issuances[session.sessionId])
                        LocalSessionMaintenance.retirementRequired(
                            account, session, retained.access, retained.refresh,
                            authenticationAdmission(session.deviceId), now,
                        )
                    }
                }.map { it.sessionId }.toSet()
                if (expired.isNotEmpty()) {
                    val retired = LocalSessions.revokeSelected(account.state, expired) as? SessionTransition.Applied ?: replayMalformed()
                    replaceAccount(retired.state, images)
                }
            }
            LocalSessionMaintenance.archiveWhenFull(account.state)?.let { archival ->
                for (session in archival.archived) {
                    historyShapeV2(issuances.remove(session.sessionId) != null)
                    images += replayImage(
                        ProtectedLocalRecordKey.SessionArchive(scope, session.sessionId), Revision(0),
                        LocalAuthenticationCodec.encodeArchive(LocalSessionArchive(session, value.at)),
                    )
                }
                replaceAccount(archival.retained, images)
            }
            val newId = checkNotNull(value.newSessionId)
            val transition = if (previous == null) {
                LocalSessions.signIn(account.state, newId, value.deviceId, policy.sessionPolicy, value.explicitDeviceMove)
            } else {
                LocalSessions.rotate(account.state, previous.access.sessionId, newId)
            }
            when (transition) {
                is SessionTransition.Denied -> historyShapeV2(value.denial == transition.reason)
                is SessionTransition.Applied -> {
                    historyShapeV2(value.denial == null)
                    val suppliedAccess = checkNotNull(value.accessValue())
                    val suppliedRefresh = checkNotNull(value.refreshValue())
                    val newSession = checkNotNull(transition.newSession)
                    val start = previous?.refresh?.workStartedAt ?: value.at
                    val workMillis = previous?.refresh?.workLifetimeMillis ?: configuration.tokens.workLifetimeMillis
                    historyShapeV2(workMillis <= Long.MAX_VALUE - start.elapsedMillis)
                    val end = start.elapsedMillis + workMillis
                    historyShapeV2(
                        start.bootId == value.at.bootId &&
                            value.at.elapsedMillis >= start.elapsedMillis &&
                            value.at.elapsedMillis < end,
                    )
                    val access = LocalAccessIssuance(
                        scope, actor, newId, value.deviceId, newSession.generation,
                        account.credentialRevision, device.revision, value.issuerContextId, value.at,
                        minOf(configuration.tokens.accessLifetimeMillis, end - value.at.elapsedMillis), suppliedAccess.tokenHash,
                    )
                    val refresh = LocalRefreshIssuance(
                        scope, actor, newId, value.deviceId, newSession.generation,
                        account.credentialRevision, device.revision, configuration.revision, value.issuerContextId, value.at,
                        previous?.refresh?.originalSessionId ?: newId, start, workMillis, suppliedRefresh.tokenHash,
                    )
                    historyShapeV2(
                        replayDigest(ProtectedLocalSecurityCodec.encodeIssuance(access)) ==
                            replayDigest(ProtectedLocalSecurityCodec.encodeIssuance(suppliedAccess)) &&
                            replayDigest(LocalAuthenticationCodec.encodeRefresh(refresh)) ==
                            replayDigest(LocalAuthenticationCodec.encodeRefresh(suppliedRefresh)),
                    )
                    replaceAccount(transition.state, images)
                    images += replayImage(
                        ProtectedLocalRecordKey.SessionIssuance(scope, newId), Revision(0),
                        ProtectedLocalSecurityCodec.encodeIssuance(access),
                    )
                    images += replayImage(
                        ProtectedLocalRecordKey.RefreshIssuance(scope, newId), Revision(0),
                        LocalAuthenticationCodec.encodeRefresh(refresh),
                    )
                    images += authEventImage(
                        value,
                        if (previous == null) LocalAuthEventKind.SIGNED_IN else LocalAuthEventKind.REFRESHED,
                        newId,
                    )
                    historyShapeV2(issuances.put(newId, Issuance(access, refresh)) == null && issuances.size <= 256)
                }
            }
        }
        historyShapeV2(images.isNotEmpty() && images == value.images)
        accountImages(images)
    }

    fun lifecycle(event: LocalAuthEvent, audit: LocalMasterLifecycleAudit): Boolean {
        val deviceId = audit.deviceId ?: return false
        val admissionRevision = audit.admissionRevision ?: return false
        val sessionGeneration = audit.sessionGeneration ?: return false
        val issuerContextId = audit.issuerContextId ?: return false
        if (event.operatorId != actor || event.sessionId == null || event.accountRevision != account.state.revision ||
            !account.state.enabled || account.credential == null || policy.revision != audit.policyRevision
        ) return false
        val session = account.state.sessions.singleOrNull {
            it.sessionId == event.sessionId && it.status == SessionStatus.ACTIVE
        } ?: return false
        if (session.actorId != actor || session.scope != scope || session.deviceId != deviceId ||
            session.generation != sessionGeneration ||
            session.authenticationPurpose != AuthenticationPurpose.INTERACTIVE
        ) return false
        val device = authenticationAdmission(deviceId)
        if (!device.admitted || device.revision != admissionRevision) return false
        val access = issuances[session.sessionId]?.access ?: return false
        if (access.actorId != actor || access.sessionId != session.sessionId || access.deviceId != deviceId ||
            access.generation != sessionGeneration || access.admissionRevisionAtIssue != admissionRevision ||
            access.credentialRevisionAtIssue != account.credentialRevision ||
            access.issuerContextId != issuerContextId ||
            event.at.bootId != access.issuedAt.bootId ||
            event.at.elapsedMillis < access.issuedAt.elapsedMillis ||
            event.at.elapsedMillis >= access.expiresAtElapsedMillis
        ) return false
        return AuthorizationEvaluator.historicalLocalEmployeeAllows(
            actor, scope, deviceId, session.sessionId, sessionGeneration, admissionRevision,
            AuthenticationPurpose.INTERACTIVE, audit.policyRevision, account.state.enabled,
            account.credential != null, session.status == SessionStatus.ACTIVE, device.admitted,
            policy.grants, runtimeLifecycleRequirement(scope, audit, event),
        )
    }

    fun requireInteractiveAuthorizationMatch(
        supplied: RuntimeCommandAuthorizationSnapshotV1,
        originalAccess: LocalAccessIssuance,
        device: LocalDeviceAdmission,
        deviceDigest: PayloadDigest,
    ): VerifiedLocalIdentity {
        val identity = VerifiedLocalIdentity(
            actor, scope, device.deviceId, supplied.sessionId,
            supplied.generation, supplied.admissionRevision, AuthenticationPurpose.INTERACTIVE,
        )
        historyShapeV2(
            supplied.accountRevision == account.state.revision &&
                supplied.credentialRevision == account.credentialRevision &&
                supplied.policyRevision == policy.revision &&
                supplied.admissionRevision == device.revision &&
                supplied.dependencies == RuntimeCommandAuthorizationDependenciesV1(
                    currentAccountDigest(), policyDigest, deviceDigest,
                    replayDigest(ProtectedLocalSecurityCodec.encodeIssuance(originalAccess)),
                ) &&
                supplied.access.issuerContextId == originalAccess.issuerContextId &&
                supplied.access.issuedAt == originalAccess.issuedAt &&
                supplied.access.expiresAtElapsedMillis == originalAccess.expiresAtElapsedMillis &&
                supplied.access.credentialRevisionAtIssue == originalAccess.credentialRevisionAtIssue &&
                supplied.access.admissionRevisionAtIssue == originalAccess.admissionRevisionAtIssue,
        )
        return identity
    }

    fun selfSessionRevocation(
        value: RuntimeSessionRevocationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision?,
    ): Boolean {
        value.validate()
        val supplied = value.authorization
        if (supplied.scope != scope || supplied.actorId != actor || supplied.deviceId != cohostDeviceId ||
            supplied.principalKind != PrincipalKind.LOCAL_EMPLOYEE ||
            supplied.authenticationPurpose != AuthenticationPurpose.INTERACTIVE
        ) return false
        val originalAccess = issuances[supplied.sessionId]?.access ?: return false
        val identity = requireInteractiveAuthorizationMatch(supplied, originalAccess, admission, cohostAdmissionDigest)
        historyShapeV2(
            LocalAccessEligibility.matchesCurrentFacts(
                identity, originalAccess, account.state, account.credentialRevision,
                account.credential != null, admission, supplied.access.issuerContextId, supplied.access.observedAt,
            ),
        )
        finalDecision?.let { decision ->
            historyShapeV2(
                decision.declaration == value.protectedFinalDeclaration() &&
                    LocalAccessEligibility.matchesCurrentFacts(
                        identity, originalAccess, account.state, account.credentialRevision,
                        account.credential != null, admission, decision.observed.issuerContextId, decision.observed.moment,
                    ),
            )
        }
        if (!AuthorizationEvaluator.permitsHistoricalInteractiveLocalRequirement(policy, actor, scope, value.requirement.value())) return false
        val before = account.state
        historyShapeV2(before.revision.value < Long.MAX_VALUE - 1L && before.generation.value < Long.MAX_VALUE - 1L)
        val transition = LocalSessions.revoke(before, supplied.sessionId) as? SessionTransition.Applied ?: replayMalformed()
        historyShapeV2(transition.state.enabled && transition.revokedSessionIds == setOf(supplied.sessionId))
        val images = mutableListOf<RuntimeAuthenticationImageV1>()
        replaceAccount(transition.state, images)
        images += replayImage(
            ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
            LocalAuthenticationCodec.encodeEvent(
                LocalAuthEvent(
                    scope, value.command.requestId, LocalAuthEventKind.SESSION_REVOKED, actor, actor,
                    supplied.sessionId, account.state.revision, value.at, value.semanticDigest,
                ),
            ),
        )
        historyShapeV2(images == value.images)
        accountImages(images)
        return true
    }

    fun accountAdministrationAuthority(
        supplied: RuntimeCommandAuthorizationSnapshotV1,
        requirement: RuntimeCommandRequirementV1,
        declaration: NativeHistoryProtectedFinalDeclaration,
        finalDecision: NativeHistoryProtectedFinalDecision,
    ): Boolean {
        if (supplied.scope != scope || supplied.actorId != actor || supplied.deviceId != cohostDeviceId ||
            supplied.principalKind != PrincipalKind.LOCAL_EMPLOYEE ||
            supplied.authenticationPurpose != AuthenticationPurpose.INTERACTIVE
        ) return false
        val originalAccess = issuances[supplied.sessionId]?.access ?: return false
        val identity = requireInteractiveAuthorizationMatch(supplied, originalAccess, admission, cohostAdmissionDigest)
        historyShapeV2(
            LocalAccessEligibility.matchesCurrentFacts(
                identity, originalAccess, account.state, account.credentialRevision,
                account.credential != null, admission, supplied.access.issuerContextId, supplied.access.observedAt,
            ) && finalDecision.declaration == declaration &&
                LocalAccessEligibility.matchesCurrentFacts(
                    identity, originalAccess, account.state, account.credentialRevision,
                    account.credential != null, admission, finalDecision.observed.issuerContextId, finalDecision.observed.moment,
                ),
        )
        return AuthorizationEvaluator.permitsHistoricalInteractiveLocalRequirement(policy, actor, scope, requirement.value())
    }

    fun administrationCancellation(
        value: RuntimeAdministrationCancellationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision,
    ): Boolean {
        value.validate()
        if (account.credential == null || !accountAdministrationAuthority(
                value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision,
            )
        ) return false
        val images = listOf(
            replayImage(
                ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
                LocalAuthenticationCodec.encodeEvent(
                    LocalAuthEvent(
                        scope, value.command.requestId, LocalAuthEventKind.ADMINISTRATION_CANCELLED,
                        value.command.targetId, actor, value.command.sessionId, null, value.at, value.semanticDigest,
                    ),
                ),
            ),
        )
        historyShapeV2(images == value.images)
        accountImages(images)
        return true
    }

    fun employeeCreationCancellation(
        value: RuntimeEmployeeCreationCancellationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision,
    ): Boolean {
        value.validateStructure()
        val original = value.original()
        val requirement = RuntimeCommandRequirementV1.capture(original.authorizationRequirement())
        if (account.credential == null || original.operatorId != actor ||
            !accountAdministrationAuthority(value.authorization, requirement, value.protectedFinalDeclaration(), finalDecision)
        ) return false
        val images = listOf(
            replayImage(
                ProtectedLocalRecordKey.AuthEvent(scope, original.requestId), Revision(0),
                LocalAuthenticationCodec.encodeEvent(
                    LocalAuthEvent(
                        scope, original.requestId, LocalAuthEventKind.ACCOUNT_CREATION_CANCELLED, original.actorId, actor,
                        value.authorization.sessionId, null, value.at, original.contentDigest,
                    ),
                ),
            ),
        )
        historyShapeV2(images == value.images)
        accountImages(images)
        return true
    }

    fun additionalDeviceRevocationCensus(deviceId: DomainId): RuntimeDeviceRevocationAccountV1 {
        historyShapeV2(
            deviceId != cohostDeviceId && account.state.scope == scope && account.state.actorId == actor &&
                issuances.keys == account.state.sessions.map { it.sessionId }.toSet(),
        )
        return RuntimeDeviceRevocationAccountV1.capture(account, deviceId)
    }

    fun additionalDeviceRevocationAccount(
        value: RuntimeAdditionalDeviceRevocationEvidence,
        record: RuntimeDeviceRevocationAccountV1,
    ) {
        historyShapeV2(record.actorId == actor && record == additionalDeviceRevocationCensus(value.command.targetId))
        val next = deviceRevocationAccountAfterV1(account, value.command.targetId)
        if (!record.affected) {
            historyShapeV2(next === account)
            return
        }
        val target = additionalAdmissions[value.command.targetId] ?: replayMalformed()
        historyShapeV2(target.admitted && replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(target)) == value.admissionBeforeDigest)
        val expected = additionalDeviceRevocationImage(
            value, ProtectedLocalRecordKey.Account(scope, actor), next.state.revision,
            ProtectedLocalSecurityCodec.encodeAccount(next),
        )
        historyShapeV2(expected == value.images.single { it.table == RuntimeHistoryTableV2.ACCOUNT && it.recordId == actor })
        account = next
        recordSingleMutation()
    }

    fun additionalDeviceRevocationAdmission(
        value: RuntimeAdditionalDeviceRevocationEvidence,
        missingAllowed: Boolean,
    ) {
        val before = additionalAdmissions[value.command.targetId] ?: if (missingAllowed) return else replayMalformed()
        historyShapeV2(
            account.state.sessions.none { it.deviceId == before.deviceId && it.status == SessionStatus.ACTIVE } &&
                replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(before)) == value.admissionBeforeDigest,
        )
        val next = additionalDeviceRevocationAdmissionAfter(value, before)
        historyShapeV2(
            additionalDeviceRevocationImage(
                value, ProtectedLocalRecordKey.Admission(scope, before.deviceId),
                next.revision, ProtectedLocalSecurityCodec.encodeAdmission(next),
            ) == value.images.first(),
        )
        additionalAdmissions[before.deviceId] = next
    }

    fun additionalDeviceRevocationAudit(value: RuntimeAdditionalDeviceRevocationEvidence) {
        historyShapeV2(
            value.authorization.scope == scope && value.authorization.actorId == actor &&
                additionalDeviceRevocationAuditImage(value) == value.images.last(),
        )
        recordAuthEventMutation()
    }

    fun deviceRevocationCensus(deviceId: DomainId): RuntimeDeviceRevocationAccountV1 {
        historyShapeV2(
            deviceId == cohostDeviceId && account.state.scope == scope && account.state.actorId == actor &&
                issuances.keys == account.state.sessions.map { it.sessionId }.toSet(),
        )
        return RuntimeDeviceRevocationAccountV1.capture(account, deviceId)
    }

    fun deviceRevocationAccount(value: RuntimeDeviceRevocationEvidenceV1, record: RuntimeDeviceRevocationAccountV1) {
        historyShapeV2(record.actorId == actor && record == deviceRevocationCensus(value.command.targetId))
        val next = deviceRevocationAccountAfterV1(account, value.command.targetId)
        if (!record.affected) {
            historyShapeV2(next === account)
            return
        }
        val expected = RuntimeDeviceRevocationImageV1.capture(
            ProtectedLocalRecordKey.Account(scope, actor), next.state.revision,
            ProtectedLocalSecurityCodec.encodeAccount(next),
        )
        historyShapeV2(expected == value.images.single { it.table == RuntimeHistoryTableV2.ACCOUNT && it.recordId == actor })
        account = next
        recordSingleMutation()
    }

    fun deviceRevocationAudit(value: RuntimeDeviceRevocationEvidenceV1) {
        historyShapeV2(
            value.authorization.scope == scope && value.authorization.actorId == actor &&
                deviceRevocationAuditImageV1(value) == value.images.last(),
        )
        recordAuthEventMutation()
    }

    fun deviceRevocationAdmission(value: RuntimeDeviceRevocationEvidenceV1, countMutation: Boolean) {
        historyShapeV2(
            value.command.targetId == cohostDeviceId &&
                replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(admission)) == value.admissionBeforeDigest &&
                value.admissionBeforeDigest == cohostAdmissionDigest,
        )
        val next = deviceRevocationAdmissionAfterV1(admission)
        historyShapeV2(
            RuntimeDeviceRevocationImageV1.capture(
                ProtectedLocalRecordKey.Admission(scope, cohostDeviceId), next.revision,
                ProtectedLocalSecurityCodec.encodeAdmission(next),
            ) == value.images.first(),
        )
        admission = next
        if (countMutation) recordSingleMutation()
    }

    fun retainedSessionRevocationTarget(value: RuntimeRetainedSessionRevocationEvidenceV1): Boolean {
        value.validate()
        if (value.authorization.scope != scope || value.command.targetId != actor ||
            value.target.session.deviceId != cohostDeviceId
        ) return false
        val before = account.state
        val target = value.target
        val retained = issuances[target.session.sessionId] ?: return false
        historyShapeV2(
            before.enabled && account.credential != null && before.revision == value.command.expectedRevision &&
                before.generation == target.accountGeneration && account.credentialRevision == target.credentialRevision &&
                before.sessions.singleOrNull { it.sessionId == target.session.sessionId } == target.session &&
                currentAccountDigest() == target.accountBeforeDigest &&
                target.matchesIssuances(retained.access, retained.refresh),
        )
        val transition = LocalSessions.revoke(before, target.session.sessionId) as? SessionTransition.Applied ?: replayMalformed()
        historyShapeV2(transition.state.enabled && transition.revokedSessionIds == setOf(target.session.sessionId))
        val images = mutableListOf<RuntimeAuthenticationImageV1>()
        replaceAccount(transition.state, images)
        images += replayImage(
            ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
            LocalAuthenticationCodec.encodeEvent(
                LocalAuthEvent(
                    scope, value.command.requestId, LocalAuthEventKind.SESSION_REVOKED, actor, value.authorization.actorId,
                    target.session.sessionId, account.state.revision, value.at, value.semanticDigest,
                ),
            ),
        )
        historyShapeV2(images == value.images)
        accountImages(images)
        return true
    }

    fun accountDisableTarget(value: RuntimeAccountDisableEvidenceV1): Boolean {
        value.validate()
        if (value.authorization.scope != scope || value.command.targetId != actor ||
            value.authorization.deviceId != cohostDeviceId
        ) return false
        val before = account.state
        val target = value.target
        historyShapeV2(
            account.credential != null && before.revision == value.command.expectedRevision &&
                before.generation == target.accountGeneration && account.credentialRevision == target.credentialRevision &&
                currentAccountDigest() == target.accountBeforeDigest &&
                issuances.keys == before.sessions.map { it.sessionId }.toSet() && before.sessions.all {
                    val issued = checkNotNull(issuances[it.sessionId])
                    it.scope == scope && it.actorId == actor && it.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
                        retainedSessionIssuancesMatch(
                            it, issued.access.credentialRevisionAtIssue,
                            issued.access.admissionRevisionAtIssue, issued.access, issued.refresh,
                        )
                },
        )
        val revoked = before.sessions.filter { it.status == SessionStatus.ACTIVE }.map { it.sessionId }.toSet()
        val transition = LocalSessions.disable(before) as? SessionTransition.Applied ?: replayMalformed()
        historyShapeV2(
            !transition.state.enabled && transition.newSession == null &&
                transition.state.sessions.all { it.status == SessionStatus.REVOKED } && transition.revokedSessionIds == revoked,
        )
        val images = mutableListOf<RuntimeAuthenticationImageV1>()
        replaceAccount(transition.state, images)
        images += replayImage(
            ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
            LocalAuthenticationCodec.encodeEvent(
                LocalAuthEvent(
                    scope, value.command.requestId, LocalAuthEventKind.ACCOUNT_DISABLED, actor, value.authorization.actorId,
                    null, account.state.revision, value.at, value.semanticDigest,
                ),
            ),
        )
        historyShapeV2(images == value.images)
        accountImages(images)
        return true
    }

    fun credentialFreeAccountDisableTarget(value: RuntimeCredentialFreeAccountDisableEvidenceV1): Boolean {
        value.validate()
        if (value.authorization.scope != scope || value.command.targetId != actor ||
            value.authorization.deviceId != cohostDeviceId
        ) return false
        val before = account.state
        val target = value.target
        historyShapeV2(
            account.credential == null && account.credentialRevision == Revision(0) &&
                before.enabled && before.sessions.isEmpty() && issuances.isEmpty() &&
                before.revision == value.command.expectedRevision &&
                before.generation == target.accountGeneration && account.credentialRevision == target.credentialRevision &&
                currentAccountDigest() == target.accountBeforeDigest &&
                issuances.keys == before.sessions.map { it.sessionId }.toSet() && before.sessions.all {
                    it.scope == scope && it.actorId == actor && it.deviceId == cohostDeviceId &&
                        it.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                },
        )
        val revoked = before.sessions.filter { it.status == SessionStatus.ACTIVE }.map { it.sessionId }.toSet()
        val transition = LocalSessions.disable(before) as? SessionTransition.Applied ?: replayMalformed()
        historyShapeV2(
            !transition.state.enabled && transition.newSession == null &&
                transition.state.sessions.all { it.status == SessionStatus.REVOKED } && transition.revokedSessionIds == revoked,
        )
        val images = mutableListOf<RuntimeAuthenticationImageV1>()
        replaceAccount(transition.state, images)
        images += replayImage(
            ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
            LocalAuthenticationCodec.encodeEvent(
                LocalAuthEvent(
                    scope, value.command.requestId, LocalAuthEventKind.ACCOUNT_DISABLED, actor, value.authorization.actorId,
                    null, account.state.revision, value.at, value.semanticDigest,
                ),
            ),
        )
        historyShapeV2(images == value.images)
        accountImages(images)
        return true
    }

    fun accountReactivationTarget(value: RuntimeAccountReactivationEvidenceV1): Boolean {
        value.validate()
        if (value.authorization.scope != scope || value.command.targetId != actor ||
            value.authorization.deviceId != cohostDeviceId
        ) return false
        val before = account.state
        val target = value.target
        val expected = checkNotNull(value.command.reactivationRevisions)
        historyShapeV2(
            !before.enabled && policy.revision == expected.policy && configuration.revision == expected.configuration &&
                account.credentialRevision == expected.credential &&
                replayDigest(LocalEffectivePolicyCodec.encodePolicy(policy)) == target.policyDigest &&
                replayDigest(LocalAuthenticationCodec.encodeConfiguration(configuration)) == target.configurationDigest,
        )
        historyShapeV2(
            account.credential != null && before.revision == value.command.expectedRevision &&
                before.generation == target.accountGeneration && account.credentialRevision == target.credentialRevision &&
                currentAccountDigest() == target.accountBeforeDigest &&
                issuances.keys == before.sessions.map { it.sessionId }.toSet() && before.sessions.all {
                    it.scope == scope && it.actorId == actor && it.deviceId == cohostDeviceId &&
                        it.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                },
        )
        val transition = LocalSessions.reactivate(before) as? SessionTransition.Applied ?: replayMalformed()
        historyShapeV2(
            transition.state.enabled && transition.newSession == null &&
                transition.state.sessions == before.sessions && transition.revokedSessionIds.isEmpty(),
        )
        val images = mutableListOf<RuntimeAuthenticationImageV1>()
        replaceAccount(transition.state, images)
        images += replayImage(
            ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
            LocalAuthenticationCodec.encodeEvent(
                LocalAuthEvent(
                    scope, value.command.requestId, LocalAuthEventKind.ACCOUNT_REACTIVATED, actor, value.authorization.actorId,
                    null, account.state.revision, value.at, value.semanticDigest,
                ),
            ),
        )
        historyShapeV2(images == value.images)
        accountImages(images)
        return true
    }

    fun employeePolicyUpdateTarget(
        value: RuntimeEmployeePolicyUpdateEvidenceV1,
        operatorPolicy: ActivatedLocalPolicy,
    ): Boolean {
        value.validate()
        val target = value.target
        if (value.authorization.scope != scope || target.targetId != actor) return false
        val nextPolicy = target.decodeNextPolicy(scope)
        val before = account.state
        val previousPolicyDigest = replayDigest(LocalEffectivePolicyCodec.encodePolicy(policy))
        val beforeAccountDigest = currentAccountDigest()
        historyShapeV2(
            policy.revision == target.previousPolicyRevision &&
                previousPolicyDigest == target.previousPolicyDigest &&
                before.revision == target.expectedAccountRevision &&
                beforeAccountDigest == target.accountBeforeDigest,
        )
        if (!BranchEmployeePolicyUpdateReviewV1.isPermitted(
                scope = scope,
                operatorId = value.authorization.actorId,
                operatorPolicy = operatorPolicy,
                previousPolicy = policy,
                nextPolicy = nextPolicy,
            )
        ) {
            return false
        }
        val revoke = before.sessions.count { it.status == SessionStatus.ACTIVE } >
            nextPolicy.sessionPolicy.maximumConcurrentSessions
        historyShapeV2(revoke == target.revokeSessions)
        val predictedState = if (revoke) {
            (LocalSessions.revokeAll(before) as? SessionTransition.Applied)?.state ?: replayMalformed()
        } else before
        val nextPolicyDigest = replayDigest(LocalEffectivePolicyCodec.encodePolicy(nextPolicy))
        val nextAccount = ProtectedLocalAccount(predictedState, account.credentialRevision, account.credential)
        val nextAccountDigest = replayDigest(ProtectedLocalSecurityCodec.encodeAccount(nextAccount))
        val event = LocalAuthEvent(
            scope = scope,
            eventId = value.requestId,
            kind = LocalAuthEventKind.POLICY_ACTIVATED,
            targetId = actor,
            operatorId = value.authorization.actorId,
            sessionId = null,
            accountRevision = predictedState.revision,
            at = value.at,
            contentDigest = value.semanticDigest,
        )
        val expectedImages = buildList {
            add(RuntimeEmployeePolicyUpdateImageV1(RuntimeHistoryTableV2.POLICY.tag, actor, nextPolicy.revision, nextPolicyDigest))
            if (revoke) {
                add(RuntimeEmployeePolicyUpdateImageV1(RuntimeHistoryTableV2.ACCOUNT.tag, actor, predictedState.revision, nextAccountDigest))
            }
            add(
                RuntimeEmployeePolicyUpdateImageV1(
                    RuntimeHistoryTableV2.AUTH_EVENT.tag, value.requestId, Revision(0),
                    replayDigest(LocalAuthenticationCodec.encodeEvent(event)),
                ),
            )
        }
        historyShapeV2(expectedImages == value.images)
        policy = nextPolicy
        policyDigest = nextPolicyDigest
        account = nextAccount
        val replayImages = buildList {
            add(expectedImages[0].toReplayImage(previousPolicyDigest))
            if (revoke) {
                add(expectedImages[1].toReplayImage(beforeAccountDigest))
                add(expectedImages[2].toReplayImage(null))
            } else {
                add(expectedImages[1].toReplayImage(null))
            }
        }
        accountPolicyActivationImages(replayImages)
        return true
    }

    fun accountActivationTarget(
        value: RuntimeAccountActivationEvidenceV1,
        actualAfter: ProtectedLocalAccount,
    ): Boolean {
        value.validate()
        if (value.authorization.scope != scope || value.command.targetId != actor ||
            value.authorization.deviceId != cohostDeviceId
        ) return false
        val before = account.state
        val target = value.target
        val required = checkNotNull(value.command.activationRevisions)
        historyShapeV2(
            !before.enabled && account.credential == null && policy.revision == required.policy &&
                configuration.revision == required.configuration &&
                replayDigest(LocalEffectivePolicyCodec.encodePolicy(policy)) == target.policyDigest &&
                replayDigest(LocalAuthenticationCodec.encodeConfiguration(configuration)) == target.configurationDigest &&
                before.revision == value.command.expectedRevision &&
                before.generation == target.accountGeneration && account.credentialRevision == target.credentialRevision &&
                currentAccountDigest() == target.accountBeforeDigest &&
                issuances.keys == before.sessions.map { it.sessionId }.toSet() && before.sessions.all {
                    it.scope == scope && it.actorId == actor && it.deviceId == cohostDeviceId &&
                        it.authenticationPurpose == AuthenticationPurpose.INTERACTIVE
                },
        )
        val replacement = actualAfter.credential ?: replayMalformed()
        historyShapeV2(
            actualAfter.state.scope == scope && actualAfter.state.actorId == actor &&
                actualAfter.credentialRevision == account.credentialRevision.next(),
        )
        val revoked = before.sessions.filter { it.status == SessionStatus.ACTIVE }.map { it.sessionId }.toSet()
        val transition = LocalSessions.reactivate(before) as? SessionTransition.Applied ?: replayMalformed()
        historyShapeV2(
            transition.state.enabled && transition.newSession == null &&
                transition.state.sessions.all { it.status == SessionStatus.REVOKED } && transition.revokedSessionIds == revoked,
        )
        val expected = ProtectedLocalAccount(transition.state, account.credentialRevision.next(), replacement)
        historyShapeV2(
            replayDigest(ProtectedLocalSecurityCodec.encodeAccount(expected)) ==
                replayDigest(ProtectedLocalSecurityCodec.encodeAccount(actualAfter)),
        )
        val images = listOf(
            replayImage(ProtectedLocalRecordKey.Account(scope, actor), expected.state.revision, ProtectedLocalSecurityCodec.encodeAccount(expected)),
            replayImage(
                ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
                LocalAuthenticationCodec.encodeEvent(
                    LocalAuthEvent(
                        scope, value.command.requestId, LocalAuthEventKind.ACCOUNT_ACTIVATED, actor, value.authorization.actorId,
                        null, expected.state.revision, value.at, value.semanticDigest,
                    ),
                ),
            ),
        )
        historyShapeV2(images == value.images)
        account = expected
        accountImages(images)
        return true
    }

    fun credentialResetTarget(
        value: RuntimeCredentialResetEvidenceV1,
        actualAfter: ProtectedLocalAccount,
    ): Boolean {
        value.validate()
        if (value.authorization.scope != scope || value.command.targetId != actor ||
            value.authorization.deviceId != cohostDeviceId
        ) return false
        val before = account.state
        val target = value.target
        historyShapeV2(
            before.enabled && before.revision == value.command.expectedRevision &&
                before.generation == target.accountGeneration && account.credentialRevision == target.credentialRevision &&
                currentAccountDigest() == target.accountBeforeDigest &&
                issuances.keys == before.sessions.map { it.sessionId }.toSet() && before.sessions.all {
                    val issued = checkNotNull(issuances[it.sessionId])
                    it.scope == scope && it.actorId == actor && it.authenticationPurpose == AuthenticationPurpose.INTERACTIVE &&
                        retainedSessionIssuancesMatch(
                            it, issued.access.credentialRevisionAtIssue,
                            issued.access.admissionRevisionAtIssue, issued.access, issued.refresh,
                        )
                },
        )
        val replacement = actualAfter.credential ?: replayMalformed()
        historyShapeV2(
            actualAfter.state.scope == scope && actualAfter.state.actorId == actor &&
                actualAfter.credentialRevision == account.credentialRevision.next(),
        )
        val revoked = before.sessions.filter { it.status == SessionStatus.ACTIVE }.map { it.sessionId }.toSet()
        val transition = LocalSessions.revokeAll(before) as? SessionTransition.Applied ?: replayMalformed()
        historyShapeV2(
            transition.state.enabled && transition.newSession == null &&
                transition.state.sessions.all { it.status == SessionStatus.REVOKED } && transition.revokedSessionIds == revoked,
        )
        val expected = ProtectedLocalAccount(transition.state, account.credentialRevision.next(), replacement)
        historyShapeV2(
            replayDigest(ProtectedLocalSecurityCodec.encodeAccount(expected)) ==
                replayDigest(ProtectedLocalSecurityCodec.encodeAccount(actualAfter)),
        )
        val images = listOf(
            replayImage(ProtectedLocalRecordKey.Account(scope, actor), expected.state.revision, ProtectedLocalSecurityCodec.encodeAccount(expected)),
            replayImage(
                ProtectedLocalRecordKey.AuthEvent(scope, value.command.requestId), Revision(0),
                LocalAuthenticationCodec.encodeEvent(
                    LocalAuthEvent(
                        scope, value.command.requestId, LocalAuthEventKind.CREDENTIAL_RESET, actor, value.authorization.actorId,
                        null, expected.state.revision, value.at, value.semanticDigest,
                    ),
                ),
            ),
        )
        historyShapeV2(images == value.images)
        account = expected
        accountImages(images)
        return true
    }

    fun clearWorkingSet() {
        issuances.clear()
        additionalAdmissions.clear()
    }
}

internal fun replayDigest(bytes: ByteArray): PayloadDigest = try {
    sha256(bytes)
} finally {
    bytes.fill(0)
}

internal fun replayImage(key: ProtectedLocalRecordKey, revision: Revision, bytes: ByteArray): RuntimeAuthenticationImageV1 =
    RuntimeAuthenticationImageV1.capture(key, revision, bytes)

internal fun replayMalformed(): Nothing =
    throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
