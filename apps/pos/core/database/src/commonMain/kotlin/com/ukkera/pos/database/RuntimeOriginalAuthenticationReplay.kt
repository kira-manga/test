package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/**
 * Bounded historical proof for the original employee with native original policy,
 * admission origins and configuration. Additional-device authentication requires its earlier
 * genuinely consumed native admission and complete chronological account/bucket joins.
 * The distinct first cohost revocation projects admission
 * only after original authority/whole-census proof; revoked-device startup remains held.
 * Credentials advance only through the distinct captured reset
 * and its actual native-opened AFTER; arbitrary replacements remain held. This is NOT an
 * application session store. No bearer is restored or command executed. Every predicted image still needs the independent
 * native-selected plaintext/key/lineage join in RuntimeHistoryScanner before admission.
 *
 * Retains at most the account's existing 256 session identities and their immutable issuance
 * facts. Archival removes them from this verification working set ONLY after predicting every
 * immutable archive insertion. Historical archive/issuance rows themselves are never removed.
 * Unknown identities and arbitrary changed policy/credentials invalidate the bounded proof. A captured
 * ordinary command may preserve it only after the original historical authorization join below;
 * its actual mutations and complete business producer remain separate mandatory joins.
 */
internal class RuntimeOriginalAuthenticationReplay private constructor(
    private val original: OriginalNativeHistorySnapshot,
    account: ProtectedLocalAccount,
    policy: ActivatedLocalPolicy,
    admission: LocalDeviceAdmission,
    configuration: LocalAuthConfiguration,
    private val currentAccountDigest: PayloadDigest,
    private val currentPolicyDigest: PayloadDigest,
    private val currentAccountThrottle: PersistentThrottleState,
    private val currentDeviceThrottle: PersistentThrottleState,
    private var nativeAccountSeedDigest: PayloadDigest?,
) {
    private val coordinates = original.record.allocation.coordinates
    private val scope = coordinates.scope
    private val actor = coordinates.firstActorId
    private val seeds = checkNotNull(original.record.receipt).core.seeds
    private val core = RuntimeAuthenticationReplayCore(
        scope = scope,
        actor = actor,
        cohostDeviceId = coordinates.deviceId,
        account = account,
        policy = policy,
        admission = admission,
        configuration = configuration,
        policyDigest = seeds.policy,
        cohostAdmissionDigest = seeds.admission,
        configurationDigest = seeds.configuration,
        rows = LongArray(RuntimeHistoryTableV2.entries.size).also { counts ->
            for (table in ORIGINAL_TABLES) counts[table.ordinal] = if (table == RuntimeHistoryTableV2.THROTTLE) 2L else 1L
        },
        initialMutationCount = 8L,
    )
    private var currentAdmissionDigest = replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(admission))
    private var accountThrottle: PersistentThrottleState? = null
    private var deviceThrottle: PersistentThrottleState? = null
    private val additionalDeviceThrottles = linkedMapOf<DomainId, PersistentThrottleState>()
    private val additionalSupervisorAdmissionOrigins = linkedMapOf<DomainId, NativeDeviceAdmissionHistorySource>()
    private val additionalSupervisorReviews = linkedMapOf<Long, RuntimeFoundingAdditionalDeviceSupervisorReviewHistoryAuthorization>()
    private var additionalSupervisorSession: SelfOwnedNativeHistoryReadSession? = null
    private var lastAdditionalSupervisorSequence = 0L

    val additionalSupervisorReviewCount: Long get() = additionalSupervisorReviews.size.toLong()
    val additionalSupervisorReviewMutationCount: Long get() = additionalSupervisorReviews.values.sumOf { it.evidence.capturedChanges.toLong() }
    val mutationCount: Long get() = core.mutationCount
    val sessionCount: Long get() = core.sessionCount
    val tipCount: Long get() = core.tipCount
    fun count(table: RuntimeHistoryTableV2): Long = core.count(table)

    /** Account BEFORE from the genuine chronological C1 seed, not today's census. */
    internal fun deviceAdmissionAccountDigest(session: SelfOwnedNativeHistoryReadSession): PayloadDigest? {
        if (nativeAccountSeedDigest != seeds.account || session.original !== original) return null
        return core.currentAccountDigest()
    }

    /** Only the coordinator's already-bound native admission may add a device origin.
     * Admission owns these INSERT counts; authentication preserves and advances this bucket
     * without resetting the account or any other device's guessing protection. */
    internal fun deviceAdmissionThrottle(source: NativeDeviceAdmissionHistorySource) {
        val next = source.requested.admission
        historyShapeV2(nativeAccountSeedDigest == seeds.account && source.requested.request.scope == scope &&
            source.originalCohostDeviceId == coordinates.deviceId && next.deviceId != coordinates.deviceId &&
            next.admitted && next.revision == Revision(0) && next.deviceId !in core.additionalAdmissions &&
            core.additionalAdmissions.size < 255 && source.evidence.accountDigests.singleOrNull { it.first == actor }?.second ==
                core.currentAccountDigest())
        val key = ThrottleKey(scope, actor, ThrottleDimension.Device(next.deviceId))
        val fresh = PersistentThrottleState(key, Revision(0), 0, source.evidence.eventAt, 0, null)
        historyShapeV2(source.evidence.images.singleOrNull { it.table == ProtectedLocalTable.THROTTLE &&
            it.recordId == actor && it.dimension == ProtectedLocalRecordKey.Throttle(key).dimensionKey }?.plaintextDigest ==
            replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(fresh)))
        core.additionalAdmissions[next.deviceId] = next
        additionalDeviceThrottles[next.deviceId] = fresh
        historyShapeV2(additionalSupervisorAdmissionOrigins.put(next.deviceId, source) == null)
    }

    /** A fresh native head/target effect changes admission only. Every current
     * account/session and both existing penalty commitments precede this projection. */
    internal fun deviceReadmission(source: NativeDeviceAdmissionHistorySource) {
        val evidence = source.evidence as? LocalDeviceReadmissionEffectEvidenceV1 ?: replayMalformed()
        val input = evidence.readmission
        val before = core.additionalAdmissions[input.retiredAdmission.deviceId] ?: replayMalformed()
        historyShapeV2(nativeAccountSeedDigest == seeds.account && source.requested.request.scope == scope &&
            source.originalCohostDeviceId == coordinates.deviceId && !before.admitted &&
            source.evidence.accountDigests.singleOrNull { it.first == actor }?.second == core.currentAccountDigest() &&
            replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(before)) == replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(input.retiredAdmission)) &&
            core.account.state.sessions.none { it.status == SessionStatus.ACTIVE &&
                it.deviceId in setOf(before.deviceId, input.admission.deviceId) })
        val preservedAccount = evidence.preservedThrottles.single { it.actorId == actor && it.dimension == "account" }
        historyShapeV2(preservedAccount.revision == (accountThrottle?.revision ?: Revision(0)) &&
            preservedAccount.plaintextDigest == (accountThrottle?.let { replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(it)) }
                ?: seeds.accountThrottle))
        val device = additionalDeviceThrottles[before.deviceId] ?: replayMalformed()
        val preservedDevice = evidence.preservedThrottles.single { it.actorId == actor && it.dimension == "device:${before.deviceId.value}" }
        historyShapeV2(preservedDevice.revision == device.revision &&
            preservedDevice.plaintextDigest == replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(device)))
        if (input.mode == LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL) deviceAdmissionThrottle(source)
        else {
            core.additionalAdmissions[before.deviceId] = input.admission
            additionalSupervisorAdmissionOrigins[before.deviceId] = source
        }
    }

    /** Receiving projection only for the actual native C1 seed lane. The older census
     * candidate has no origin here and must never become proven recipient absence/state. */
    internal fun nativeHandoffRecipientFacts(session: SelfOwnedNativeHistoryReadSession): RuntimeHistoricalLocalHandoffRecipientFacts? {
        val seed = nativeAccountSeedDigest ?: return null
        historyShapeV2(session.original === original && seed == seeds.account)
        return RuntimeHistoricalLocalHandoffRecipientFacts.capture(core.account, core.policy, core.configuration)
    }

    /** New approval authority comparisons require the ACTUAL native chronological ACCOUNT
     * seed. The older census candidate cannot gain either human's approval history lane. */
    internal fun approvalActor(session: SelfOwnedNativeHistoryReadSession,
        header: RuntimeHistoryEventHeaderV2): RuntimeActionApprovalHistoryActorFacts? {
        val seed = nativeAccountSeedDigest ?: return null
        historyShapeV2(session.original === original && seed == seeds.account)
        return RuntimeActionApprovalHistoryActorFacts.founding(session, original, seed, header, core.account.state,
            core.account.credentialRevision, core.account.credential != null, core.policy, core.admission,
            RuntimeThrottleDependenciesV1(core.currentAccountDigest(), core.policyDigest,
                replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(core.admission)), seeds.configuration),
            core.issuances.mapValues { it.value.access })
    }

    /** Predict only the one immutable serial audit after its dedicated authentic join.
     * Legacy census seeds and generic owned-decision facts cannot advance this count. */
    internal fun serialPublicationRequest(proof: RuntimeSerialPublicationHistoryRequest) {
        historyShapeV2(nativeAccountSeedDigest == seeds.account && proof.actorId == actor)
        proof.accountFounding(original)
        core.recordAuthEventMutation()
    }

    /** The coordinator calls this only after the exact native original event/capsule binding.
     * Legacy census seeding cannot acquire this lane. Credentials, issuance, admission,
     * configuration and persistent throttle incarnations are preserved, never re-seeded. */
    internal fun policyActivation(source: NativeEmployeePolicyActivationHistorySource): Boolean {
        if (nativeAccountSeedDigest != seeds.account || source.requested.request.scope != scope ||
            source.requested.request.targetId != actor) return false
        core.applyPolicyActivation(source)
        return true
    }

    fun throttle(value: RuntimeThrottleEvidenceV1) {
        val images = applyThrottle(value)
        historyShapeV2(images.isNotEmpty()) // A no-write request must not invent a history event.
        core.accountImages(images)
    }

    private fun applyThrottle(value: RuntimeThrottleEvidenceV1): List<RuntimeAuthenticationImageV1> {
        value.validate()
        val device = core.authenticationAdmission(value.deviceId)
        historyShapeV2(value.scope == scope && value.actorId == actor && device.admitted &&
            value.policy.value() == core.policy.throttlePolicy && value.dependencies == core.authenticationDependencies(device))
        val beforeAccount = value.before(value.accountKey)
        val beforeDevice = value.before(value.deviceKey)
        val previousAccount = accountThrottle
        val previousDevice = if (value.deviceId == coordinates.deviceId) deviceThrottle
            else additionalDeviceThrottles[value.deviceId] ?: replayMalformed()
        if (previousAccount == null)
            historyShapeV2(replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(beforeAccount)) == seeds.accountThrottle)
        else historyShapeV2(previousAccount == beforeAccount)
        if (previousDevice == null) historyShapeV2(value.deviceId == coordinates.deviceId &&
            replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(beforeDevice)) == seeds.deviceThrottle)
        else historyShapeV2(previousDevice == beforeDevice)
        accountThrottle = value.after(value.accountKey)
        if (value.deviceId == coordinates.deviceId) deviceThrottle = value.after(value.deviceKey)
        else additionalDeviceThrottles[value.deviceId] = value.after(value.deviceKey)
        // Exact event-order continuity proves an unchanged peer as well as a changed bucket.
        // Each changed bucket still has its own genuine native image/lineage proof.
        return value.changed().map { replayImage(ProtectedLocalRecordKey.Throttle(it.key), it.revision,
            ProtectedLocalSecurityCodec.encodeThrottle(it)) }
    }

    fun authentication(value: RuntimeAuthenticationEvidenceV1) =
        core.authentication(value, requireCredential = false, applyThrottle = ::applyThrottle)

    /**
     * Verify a MASTER_LIFECYCLE audit against this original's genuine chronological session,
     * account, admission, policy and issuance evidence at the event cut. Non-null metadata is
     * not authority: the active session/device/generation, access window, policy revision and
     * MASTER_LIFECYCLE/ADMINISTER grant are all joined before returning true.
     */
    internal fun lifecycle(event: LocalAuthEvent, audit: LocalMasterLifecycleAudit): Boolean =
        core.lifecycle(event, audit)

    /** Original event-order facts, never today's authorization state or a restored principal.
     * Every predicted protected image is still joined to native plaintext/lineage by the scanner.
     * The supplied immutable access window must be exactly the original issuance, unextended. */
    fun command(value: RuntimeCommandAuthorizationEvidenceV1): Boolean {
        val supplied = value.authorization
        if (value.actionApprovalId != null || supplied.scope != scope || supplied.actorId != actor ||
            supplied.deviceId != coordinates.deviceId || supplied.principalKind != PrincipalKind.LOCAL_EMPLOYEE ||
            supplied.authenticationPurpose != AuthenticationPurpose.INTERACTIVE) return false
        val originalAccess = core.issuances[supplied.sessionId]?.access ?: return false
        val identity = core.requireInteractiveAuthorizationMatch(supplied, originalAccess, core.admission, seeds.admission)
        historyShapeV2(LocalAccessEligibility.matchesCurrentFacts(identity, originalAccess, core.account.state,
            core.account.credentialRevision, core.account.credential != null, core.admission, supplied.access.issuerContextId,
            supplied.access.observedAt))
        return AuthorizationEvaluator.permitsHistoricalInteractiveLocalRequirement(core.policy, actor, scope, value.requirement.value())
    }

    /** Separate registered founding/additional-device Review/refusal purpose only.
     * Existing cohost command() is deliberately unchanged. No positive command or
     * current action receives authority from these original replay facts. */
    internal fun additionalDeviceSupervisorReview(value: RuntimeCommandAuthorizationEvidenceV1,
        header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        session: SelfOwnedNativeHistoryReadSession): RuntimeFoundingAdditionalDeviceSupervisorReviewHistoryAuthorization? {
        if (nativeAccountSeedDigest != seeds.account) return null
        value.validate()
        if (value.actionApprovalId != null) return null
        val profile = RuntimeHistoricalSupervisorReviewProfile.fromCommand(CommandKey(value.commandName, value.commandVersion)) ?: return null
        when (profile) {
            RuntimeHistoricalSupervisorReviewProfile.RETAIL, RuntimeHistoricalSupervisorReviewProfile.FOOD,
            RuntimeHistoricalSupervisorReviewProfile.FOOD_REFUND, RuntimeHistoricalSupervisorReviewProfile.SUPPLIER_CASH -> Unit
        }
        if (!(profile.matches(header, value) || profile.matchesApplicationRefusal(header, value))) return null
        val supplied = value.authorization
        if (supplied.actorId != actor || supplied.scope != scope || supplied.deviceId == coordinates.deviceId ||
            supplied.principalKind != PrincipalKind.LOCAL_EMPLOYEE || supplied.authenticationPurpose != AuthenticationPurpose.INTERACTIVE ||
            value.requirement.scope != scope || value.requirement.operationId != value.operationId ||
            value.requirement.payloadDigest != value.semanticDigest) return null
        val device = core.additionalAdmissions[supplied.deviceId] ?: return null
        val origin = additionalSupervisorAdmissionOrigins[supplied.deviceId] ?: return null
        val originalAccess = core.issuances[supplied.sessionId]?.access ?: return null
        if (!device.admitted || device.revision != origin.requested.admission.revision) return null
        val admissionDigest = replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(device))
        historyShapeV2(session.original === original && session.hasChronologicalAccountImageTraversal &&
            session.hasDeviceAdmissionHistoryTraversal && session.deviceAdmissions.any { it === origin } &&
            origin.originalCohostDeviceId == coordinates.deviceId && origin.requested.request.scope == scope &&
            origin.requested.request.targetId == device.deviceId && origin.child.historySequence > 1L &&
            origin.child.historySequence < header.sequence && origin.child.commandSequence < header.commandSequence &&
            origin.child.commandEpoch == header.commandEpoch &&
            origin.child.installationGenesisDigest == checkNotNull(original.record.firstChild).installationGenesisDigest &&
            header.installationGenesisDigest == origin.child.installationGenesisDigest &&
            header.assignmentId == coordinates.assignmentId && header.scope == scope.storageKey() &&
            header.commandEpoch == checkNotNull(original.record.definition).definition.authorityEpoch.value &&
            origin.evidence.images.first().plaintextDigest == admissionDigest)
        val identity = core.requireInteractiveAuthorizationMatch(supplied, originalAccess, device, admissionDigest)
        historyShapeV2(LocalAccessEligibility.matchesCurrentFacts(identity, originalAccess, core.account.state,
            core.account.credentialRevision, core.account.credential != null, device, supplied.access.issuerContextId, supplied.access.observedAt))
        if (!AuthorizationEvaluator.permitsHistoricalInteractiveLocalRequirement(core.policy, actor, scope, value.requirement.value())) return null
        historyCapacityV2(additionalSupervisorReviews.size.toLong() < RuntimeHistoryProfileV2.MAX_EVENTS)
        historyShapeV2(header.sequence > lastAdditionalSupervisorSequence && header.sequence !in additionalSupervisorReviews &&
            (additionalSupervisorSession == null || additionalSupervisorSession === session))
        additionalSupervisorSession = session
        val proof = RuntimeFoundingAdditionalDeviceSupervisorReviewHistoryAuthorization(this, original, session, origin,
            header, eventDigest, profile, value, core.policyDigest, admissionDigest)
        additionalSupervisorReviews[header.sequence] = proof
        lastAdditionalSupervisorSequence = header.sequence
        return proof
    }

    internal fun requireIssuedAdditionalDeviceSupervisorReview(
        proof: RuntimeFoundingAdditionalDeviceSupervisorReviewHistoryAuthorization, session: SelfOwnedNativeHistoryReadSession) {
        historyShapeV2(nativeAccountSeedDigest == seeds.account && additionalSupervisorSession === session && session.original === original &&
            additionalSupervisorReviews[proof.sequence] === proof)
    }

    /** Closed historical self-revocation. No policy/credential/admission change or second
     * actor is admitted. The original interactive issuance and complete original policy must
     * permit this exact target/revision/request before the reducer advances the account. */
    fun selfSessionRevocation(value: RuntimeSessionRevocationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision?): Boolean =
        core.selfSessionRevocation(value, finalDecision)

    /** Operator proof at this actual event cut for the distinct retained-session profile.
     * This does not advance a target or substitute today's policy/access for original facts. */
    internal fun retainedSessionRevocationAuthority(value: RuntimeRetainedSessionRevocationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    /** Separate closed disable profile; its operator must be eligible at both original
     * observation and the actual native protected-final observation before any target moves. */
    internal fun accountDisableAuthority(value: RuntimeAccountDisableEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    internal fun credentialFreeAccountDisableAuthority(value: RuntimeCredentialFreeAccountDisableEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    /** Explicit newer resolution; operator proof remains separate from the disabled target. */
    internal fun accountReactivationAuthority(value: RuntimeAccountReactivationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    internal fun employeePolicyUpdateAuthority(value: RuntimeEmployeePolicyUpdateEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): ActivatedLocalPolicy? {
        value.validate()
        if (core.account.credential == null) return null
        if (!core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)) return null
        return core.policy
    }

    internal fun accountActivationAuthority(value: RuntimeAccountActivationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        if (core.account.credential == null) return false
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    /** Reset never authorizes through its replacement credential or a null credential. The
     * operator proof is the identical original event-cut/native-final authority as disable. */
    internal fun credentialResetAuthority(value: RuntimeCredentialResetEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        if (core.account.credential == null) return false
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    /** Prove this original operator/final cut, then predict ONLY the immutable audit.
     * No target read/state, account/session/credential change, issuance or dispatch occurs. */
    internal fun administrationCancellation(value: RuntimeAdministrationCancellationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean =
        core.administrationCancellation(value, finalDecision)

    /** The exact creator's historical authority and native-final cut precede the one
     * immutable cancellation audit. The intended recipient is inert original DATA;
     * no target account, credential, session or enrollment seed is constructed here. */
    internal fun employeeCreationCancellation(value: RuntimeEmployeeCreationCancellationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean =
        core.employeeCreationCancellation(value, finalDecision)

    /** The original actual device ADMINISTER requirement and unchanged authority helper.
     * A revoked target is never used to re-authorize the operator at the native-final cut. */
    internal fun deviceRevocationAuthority(value: RuntimeDeviceRevocationEvidenceV1,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        if (core.account.credential == null) return false
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    /** Separate additional-device profile. Target history is proved by the admission
     * coordinator; this helper proves only this original operator's current event cut. */
    internal fun additionalDeviceRevocationAuthority(value: RuntimeAdditionalDeviceRevocationEvidence,
        finalDecision: NativeHistoryProtectedFinalDecision): Boolean {
        value.validate()
        if (core.account.credential == null) return false
        return core.accountAdministrationAuthority(value.authorization, value.requirement, value.protectedFinalDeclaration(), finalDecision)
    }

    /** Whole canonical account BEFORE for a distinct target; no target session is seeded
     * or authenticated here. The coordinator checks every account before any effect. */
    internal fun additionalDeviceRevocationCensus(deviceId: DomainId): RuntimeDeviceRevocationAccountV1 =
        core.additionalDeviceRevocationCensus(deviceId)

    /** Exact account effect only after the coordinator's complete PRE-effect census and
     * original operator/native-final proof. The retained issuances are not credentials. */
    internal fun additionalDeviceRevocationAccount(value: RuntimeAdditionalDeviceRevocationEvidence,
        record: RuntimeDeviceRevocationAccountV1) =
        core.additionalDeviceRevocationAccount(value, record)

    /** Negative-only projection after every complete target-session account effect.
     * Retained issuance/rotation/logout facts remain; they cannot authenticate the device again. */
    internal fun additionalDeviceRevocationAdmission(value: RuntimeAdditionalDeviceRevocationEvidence) =
        core.additionalDeviceRevocationAdmission(value, missingAllowed = false)

    internal fun additionalDeviceRevocationAudit(value: RuntimeAdditionalDeviceRevocationEvidence) =
        core.additionalDeviceRevocationAudit(value)

    /** Genuine event-cut account census only, never a seed from current revoked rows.
     * Every retained identity already belongs to this actor's own native-seeded replay. */
    internal fun deviceRevocationCensus(deviceId: DomainId): RuntimeDeviceRevocationAccountV1 =
        core.deviceRevocationCensus(deviceId)

    /** Called only after the coordinator has checked ALL census records and original
     * operator/native-final authority. Preserve private credentials and immutable issuances. */
    internal fun deviceRevocationAccount(value: RuntimeDeviceRevocationEvidenceV1, record: RuntimeDeviceRevocationAccountV1) =
        core.deviceRevocationAccount(value, record)

    /** This one audit belongs to the ORIGINAL OPERATOR only, not every affected account. */
    internal fun deviceRevocationAudit(value: RuntimeDeviceRevocationEvidenceV1) =
        core.deviceRevocationAudit(value)

    /** One SHARED admission UPDATE is attributed to the founding replay, regardless of
     * the original operator. Its complete public descriptors remain the immutable C1 ones. */
    internal fun deviceRevocationAdmission(value: RuntimeDeviceRevocationEvidenceV1) =
        core.deviceRevocationAdmission(value, countMutation = true)

    /** Called only by the closed target/operator coordinator after genuine operator proof.
     * Target issuance is original retained data; expiry cannot make it a new credential. */
    internal fun retainedSessionRevocationTarget(value: RuntimeRetainedSessionRevocationEvidenceV1): Boolean =
        core.retainedSessionRevocationTarget(value)

    /** Own complete native-founded prefix only, after the coordinator's operator proof.
     * Disable revokes every ACTIVE retained interactive identity without changing issuance
     * rows or restoring a bearer. A genuinely already-disabled prefix is not re-seeded. */
    internal fun accountDisableTarget(value: RuntimeAccountDisableEvidenceV1): Boolean =
        core.accountDisableTarget(value)

    /** Reduce this target's own enabled credential-free prefix before first activation.
     * Existing credentials and session/issuance histories cannot use this distinct profile. */
    internal fun credentialFreeAccountDisableTarget(value: RuntimeCredentialFreeAccountDisableEvidenceV1): Boolean =
        core.credentialFreeAccountDisableTarget(value)

    /** Reduce only this target's genuine disabled prefix; retained tokens stay revoked. */
    internal fun accountReactivationTarget(value: RuntimeAccountReactivationEvidenceV1): Boolean =
        core.accountReactivationTarget(value)

    internal fun employeePolicyUpdateTarget(
        value: RuntimeEmployeePolicyUpdateEvidenceV1,
        operatorPolicy: ActivatedLocalPolicy,
    ): Boolean = core.employeePolicyUpdateTarget(value, operatorPolicy)

    /** First credential comes only from the genuinely opened chronological ACCOUNT AFTER.
     * The disabled credential-free BEFORE, unchanged policy/configuration and both images
     * are reduced from this target's own prefix; no issuance or operator grant is created. */
    internal fun accountActivationTarget(value: RuntimeAccountActivationEvidenceV1,
        actualAfter: ProtectedLocalAccount): Boolean =
        core.accountActivationTarget(value, actualAfter)

    /** Only the closed coordinator calls this after genuine operator/native-final proof.
     * The actual opened AFTER contributes its credential, never its account state. Reduce
     * this target's full original BEFORE, preserve all issuances and compare both images. */
    internal fun credentialResetTarget(value: RuntimeCredentialResetEvidenceV1,
        actualAfter: ProtectedLocalAccount): Boolean =
        core.credentialResetTarget(value, actualAfter)

    fun finish() {
        historyShapeV2(additionalSupervisorReviews.values.all { it.joined })
        historyShapeV2(core.currentAccountDigest() == currentAccountDigest &&
            replayDigest(LocalEffectivePolicyCodec.encodePolicy(core.policy)) == core.policyDigest && core.policyDigest == currentPolicyDigest &&
            replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(core.admission)) == currentAdmissionDigest &&
            core.issuances.keys == core.account.state.sessions.map { it.sessionId }.toSet() &&
            replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(currentAccountThrottle)) ==
                (accountThrottle?.let { replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(it)) } ?: seeds.accountThrottle) &&
            replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(currentDeviceThrottle)) ==
                (deviceThrottle?.let { replayDigest(ProtectedLocalSecurityCodec.encodeThrottle(it)) } ?: seeds.deviceThrottle))
    }

    fun clear() {
        core.clearWorkingSet()
        accountThrottle = null
        deviceThrottle = null
        nativeAccountSeedDigest = null
        additionalDeviceThrottles.clear()
        additionalSupervisorReviews.values.forEach { it.clear() }
        additionalSupervisorReviews.clear()
        additionalSupervisorAdmissionOrigins.clear()
        additionalSupervisorSession = null
    }

    companion object {
        private val ORIGINAL_TABLES = setOf(RuntimeHistoryTableV2.BRANCH, RuntimeHistoryTableV2.ACCOUNT, RuntimeHistoryTableV2.POLICY,
            RuntimeHistoryTableV2.ADMISSION, RuntimeHistoryTableV2.CONFIGURATION, RuntimeHistoryTableV2.AUTH_EVENT, RuntimeHistoryTableV2.THROTTLE)

        /** The chronological controller protocol supplied this ACTUAL opened C1 account.
         * Current census is only a final hash/unchanged dependency closure, never a source
         * of credential bytes. A missing original image has no fromCensus fallback. */
        fun fromNativeSeed(original: OriginalNativeHistorySnapshot, seed: ProtectedLocalAccount?, currentDigest: PayloadDigest?,
            policy: ActivatedLocalPolicy?, admission: LocalDeviceAdmission?, configuration: LocalAuthConfiguration?,
            accountThrottle: PersistentThrottleState?, deviceThrottle: PersistentThrottleState?): RuntimeOriginalAuthenticationReplay? {
            val receipt = original.record.receipt ?: return null
            if (seed == null || currentDigest == null || policy == null || admission == null || configuration == null ||
                accountThrottle == null || deviceThrottle == null || seed.credential == null || seed.credentialRevision != Revision(0)) return null
            val coordinates = original.record.allocation.coordinates
            val scope = coordinates.scope
            val actor = coordinates.firstActorId
            val state = seed.state
            val originPolicy = original.record.definition?.definition?.firstAccount?.policy ?: return null
            if (state.scope != scope || state.actorId != actor || !state.enabled || state.revision != Revision(0) ||
                state.generation != SessionGeneration(0) || state.sessions.isNotEmpty() || policy.scope != scope || policy.actorId != actor ||
                originPolicy.scope != scope || originPolicy.actorId != actor || originPolicy.revision != Revision(0) ||
                configuration.scope != scope || configuration.actorId != actor || admission.scope != scope || admission.deviceId != coordinates.deviceId ||
                accountThrottle.key != ThrottleKey(scope, actor, ThrottleDimension.Account) ||
                deviceThrottle.key != ThrottleKey(scope, actor, ThrottleDimension.Device(coordinates.deviceId))) return null
            val seeds = receipt.core.seeds
            if (replayDigest(ProtectedLocalSecurityCodec.encodeAccount(seed)) != seeds.account ||
                replayDigest(LocalEffectivePolicyCodec.encodePolicy(originPolicy)) != seeds.policy ||
                replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(admission)) != seeds.admission ||
                replayDigest(LocalAuthenticationCodec.encodeConfiguration(configuration)) != seeds.configuration) return null
            return RuntimeOriginalAuthenticationReplay(original, seed, originPolicy, admission, configuration,
                currentDigest, replayDigest(LocalEffectivePolicyCodec.encodePolicy(policy)), accountThrottle, deviceThrottle, seeds.account)
        }

        /** Explicit genuine C1/native ADMISSION seed lane for the chronological account
         * protocol. The native definition already retains the complete actual admission;
         * final current admission is a separate closure hash, NEVER reversed into rights.
         * Full C1 LINEAGE still independently opens/joins this original admission later. */
        fun fromNativeAdmissionSeed(original: OriginalNativeHistorySnapshot, seed: ProtectedLocalAccount?, currentDigest: PayloadDigest?,
            policy: ActivatedLocalPolicy?, currentAdmission: LocalDeviceAdmission?, configuration: LocalAuthConfiguration?,
            accountThrottle: PersistentThrottleState?, deviceThrottle: PersistentThrottleState?): RuntimeOriginalAuthenticationReplay? {
            val coordinates = original.record.allocation.coordinates
            if (currentAdmission == null || currentAdmission.scope != coordinates.scope ||
                currentAdmission.deviceId != coordinates.deviceId) return null
            val origin = original.record.definition?.definition?.masterAdmission ?: return null
            val seedDigest = original.record.receipt?.core?.seeds?.admission ?: return null
            if (origin.scope != coordinates.scope || origin.deviceId != coordinates.deviceId || !origin.admitted ||
                origin.revision != Revision(0) || replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(origin)) != seedDigest) return null
            return fromNativeSeed(original, seed, currentDigest, policy, origin, configuration, accountThrottle, deviceThrottle)?.also {
                it.currentAdmissionDigest = replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(currentAdmission))
            }
        }

        /**
         * The current protected credential is only a candidate for the original immutable
         * credential. Reconstructed original account bytes MUST match the native receipt's
         * original seed digest; the actual first historical seed is independently joined later.
         * A changed/reset/missing credential or policy yields no bounded proof, not re-seeding.
         */
        fun fromCensus(original: OriginalNativeHistorySnapshot, current: ProtectedLocalAccount?, policy: ActivatedLocalPolicy?,
            admission: LocalDeviceAdmission?, configuration: LocalAuthConfiguration?,
            accountThrottle: PersistentThrottleState?, deviceThrottle: PersistentThrottleState?): RuntimeOriginalAuthenticationReplay? {
            val receipt = original.record.receipt ?: return null
            if (current == null || policy == null || admission == null || configuration == null ||
                accountThrottle == null || deviceThrottle == null || current.credential == null || current.credentialRevision != Revision(0)) return null
            val coordinates = original.record.allocation.coordinates
            val scope = coordinates.scope
            val actor = coordinates.firstActorId
            if (current.state.scope != scope || current.state.actorId != actor || policy.scope != scope || policy.actorId != actor ||
                configuration.scope != scope || configuration.actorId != actor || admission.scope != scope || admission.deviceId != coordinates.deviceId ||
                accountThrottle.key != ThrottleKey(scope, actor, ThrottleDimension.Account) ||
                deviceThrottle.key != ThrottleKey(scope, actor, ThrottleDimension.Device(coordinates.deviceId))) return null
            val account = ProtectedLocalAccount(LocalAccountSessionState(scope, actor, true, Revision(0), SessionGeneration(0), emptyList()),
                Revision(0), current.credential)
            val seeds = receipt.core.seeds
            if (replayDigest(ProtectedLocalSecurityCodec.encodeAccount(account)) != seeds.account ||
                replayDigest(LocalEffectivePolicyCodec.encodePolicy(policy)) != seeds.policy ||
                replayDigest(ProtectedLocalSecurityCodec.encodeAdmission(admission)) != seeds.admission ||
                replayDigest(LocalAuthenticationCodec.encodeConfiguration(configuration)) != seeds.configuration) return null
            return RuntimeOriginalAuthenticationReplay(original, account, policy, admission, configuration,
                replayDigest(ProtectedLocalSecurityCodec.encodeAccount(current)), seeds.policy, accountThrottle, deviceThrottle, null)
        }
    }
}
