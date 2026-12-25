package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

internal class RuntimeEmployeeEnrollmentSeedScan(
    private val owner: RuntimeEmployeeEnrollmentHistoryJoin,
    val entry: RuntimeEmployeeEnrollmentHistoryJoin.Entry,
    val row: RuntimeHistoryEventRowV2,
    val header: RuntimeHistoryEventHeaderV2,
) {
    private val source = entry.source.companyHeadEnrollment()
    private val stream = RuntimeHistoryEventStreamV2(header)
    private val capsule = RuntimeHistoryCapsule(header)
    private var mutations = 0; private var mutationsEnded = false; private var chunksEnded = false
    private var version: RuntimeHistoryRowVersionRowV2? = null
    private var imageRows = 0; private var imageOpened = false; private var imageEnded = false
    private var account: ProtectedLocalAccount? = null; private var policy: ActivatedLocalPolicy? = null
    private var configuration: LocalAuthConfiguration? = null
    private val throttles = linkedMapOf<ThrottleKey, PersistentThrottleState>()
    private var eventOpened = false

    fun mutation(value: RuntimeHistoryRowVersionRowV2) {
        historyShapeV2(!mutationsEnded && !chunksEnded && mutations < header.changeCount)
        if (version != null) requireImageComplete()
        owner.requireEnrollmentMutation(value, source.evidence.images[mutations], mutations)
        stream.appendMutation(value)
        val retained = value.copy(key = value.key.copyOf())
        entry.versions += retained; version = retained; imageRows = 0; imageOpened = false; imageEnded = false; mutations++
    }
    fun image(value: RuntimeHistoryRowViewV2) {
        val version = checkNotNull(version)
        historyShapeV2(!mutationsEnded && ++imageRows == 1 && value.table.tag == version.tableTag &&
            value.rowId == version.afterRowId && value.digest().value == version.afterDigest && value.number("revision") == 0L)
        val key = value.key()
        try { historyShapeV2(key.contentEquals(version.key)) } finally { key.fill(0) }
        imageEnded = version.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag
    }
    fun plaintext(binding: ProtectedLocalBinding, bytes: ByteArray, value: Any) {
        val version = checkNotNull(version)
        val expected = source.evidence.images[version.ordinal]
        historyShapeV2(imageRows == 1 && !imageOpened && expected.matchesHistoryBinding(binding, owner.scope) && sha256(bytes) == expected.plaintextDigest)
        val requested = source.requested; val actor = requested.request.targetId
        when (value) {
            is ProtectedLocalAccount -> {
                val state = value.state
                historyShapeV2(account == null && expected.table == ProtectedLocalTable.ACCOUNT && state.scope == owner.scope && state.actorId == actor &&
                    state.enabled && state.revision == Revision(0) && state.generation == SessionGeneration(0) && state.sessions.isEmpty() &&
                    value.credentialRevision == Revision(0) && requested.credentialWasProvided == (value.credential != null))
                account = value
            }
            is ActivatedLocalPolicy -> {
                historyShapeV2(policy == null && value.scope == owner.scope && value.actorId == actor && value.revision == Revision(0))
                val retained = requested.copyCanonicalPolicy(); val semantic = LocalEffectivePolicyCodec.encodePolicy(requested.definition.policy)
                try { historyShapeV2(bytes.contentEquals(retained) && bytes.contentEquals(semantic)) } finally { retained.fill(0); semantic.fill(0) }
                policy = value
            }
            is LocalAuthConfiguration -> {
                historyShapeV2(configuration == null && value.scope == owner.scope && value.actorId == actor && value.revision == Revision(0) &&
                    value.login == requested.definition.login && value.tokens == requested.definition.tokenPolicy && value.tokens.canStartAt(source.evidence.eventAt))
                val retained = requested.copyCanonicalConfiguration()
                val semantic = LocalAuthenticationCodec.encodeConfiguration(LocalAuthConfiguration(owner.scope, actor, Revision(0),
                    requested.definition.login, requested.definition.tokenPolicy))
                try { historyShapeV2(bytes.contentEquals(retained) && bytes.contentEquals(semantic)) } finally { retained.fill(0); semantic.fill(0) }
                configuration = value
            }
            is PersistentThrottleState -> {
                val dimension = if (expected.dimension == "account") ThrottleDimension.Account else ThrottleDimension.Device(DomainId(expected.dimension.removePrefix("device:")))
                val key = ThrottleKey(owner.scope, actor, dimension)
                historyShapeV2(expected.table == ProtectedLocalTable.THROTTLE &&
                    value == PersistentThrottleState(key, Revision(0), 0, source.evidence.eventAt, 0, null) && throttles.put(key, value) == null)
            }
            is LocalAuthEvent -> {
                historyShapeV2(!eventOpened && value.scope == owner.scope && value.eventId == requested.request.requestId &&
                    value.kind == LocalAuthEventKind.ACCOUNT_PROVISIONED && value.targetId == actor && value.operatorId == null && value.sessionId == null &&
                    value.accountRevision == Revision(0) && value.at == source.evidence.eventAt && value.contentDigest == requested.request.contentDigest)
                eventOpened = true
            }
            else -> runtimeHistoryMalformed()
        }
        imageOpened = true
    }
    fun endImage(table: RuntimeHistoryTableV2) {
        val version = checkNotNull(version)
        historyShapeV2(version.tableTag == table.tag && version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag && imageRows == 1 && imageOpened && !imageEnded)
        imageEnded = true
    }
    private fun requireImageComplete() { historyShapeV2(imageRows == 1 && imageOpened && imageEnded) }
    fun endMutations() { historyShapeV2(!mutationsEnded && mutations == header.changeCount); requireImageComplete(); mutationsEnded = true }
    fun chunk(value: RuntimeHistoryChunkRowV2) { historyShapeV2(mutationsEnded && !chunksEnded); stream.appendChunk(value); capsule.append(value) }
    fun endChunks() {
        historyShapeV2(mutationsEnded && !chunksEnded)
        val commitment = stream.finish()
        historyShapeV2(commitment.digest == source.child.historyDigest && commitment.digest.value == row.eventDigest && commitment.encodedBytes == row.encodedBytes)
        owner.requireEnrollmentCapsule(source, capsule, capsule.finish()); chunksEnded = true
    }
    fun finish() {
        historyShapeV2(mutationsEnded && chunksEnded && entry.replay == null && entry.header == null && throttles.size == source.requested.admissions.size + 1 && eventOpened)
        owner.requireRetainedAdmissions(source)
        entry.replay = RuntimeEmployeeAuthenticationReplay.fromNativeSeeds(source, checkNotNull(account), checkNotNull(policy), checkNotNull(configuration), throttles, owner.earlierReplayTarget)
        entry.header = header
    }
    fun clear() { row.header.fill(0); capsule.clear(); stream.clear(); account = null; policy = null; configuration = null; throttles.clear(); version = null }
}

private fun RuntimeEmployeeEnrollmentHistoryJoin.collectActiveAccountDigests(
    founding: RuntimeOriginalAuthenticationReplay,
    child: NativeHistoryRecordedHeadV2,
): List<Pair<DomainId, PayloadDigest>>? = activeActors.sortedBy { it.value }.map { actor ->
    val hash = if (actor == coordinates.firstActorId) founding.deviceAdmissionAccountDigest(session) ?: return null
    else {
        val entry = active(actor) ?: return null
        historyShapeV2(entry.eventJoined && entry.source.child.historySequence < child.historySequence &&
            entry.source.child.commandEpoch == child.commandEpoch)
        checkNotNull(entry.replay).deviceAdmissionAccountDigest(session)
    }
    actor to hash
}

/** Complete chronological census before a native-selected admission. */
internal fun RuntimeEmployeeEnrollmentHistoryJoin.deviceAdmission(
    source: NativeDeviceAdmissionHistorySource,
    founding: RuntimeOriginalAuthenticationReplay?,
): Boolean {
    if (source.requested.readmission != null) return deviceReadmission(source, founding)
    if (!enabled || founding == null || !session.hasChronologicalAccountImageTraversal ||
        !session.hasDeviceAdmissionHistoryTraversal) return false
    historyShapeV2(prepassEnded && session.deviceAdmissions.any { it === source } &&
        source.requested.request.scope == scope && source.originalCohostDeviceId == coordinates.deviceId &&
        source.requested.request.targetId !in chronologicalAdmissions && chronologicalAdmissions.size < 256 &&
        source.requested.request.targetId !in joinedAdditionalAdmissions &&
        source.evidence.admissionDigests.toMap() == chronologicalAdmissions &&
        source.evidence.accountDigests.map { it.first }.toSet() == activeActors)
    val actualAccounts = collectActiveAccountDigests(founding, source.child) ?: return false
    historyShapeV2(actualAccounts == source.evidence.accountDigests)
    founding.deviceAdmissionThrottle(source)
    for (entry in entries.filter { it.activated }) checkNotNull(entry.replay).deviceAdmissionThrottle(source)
    chronologicalAdmissions[source.requested.request.targetId] = digest(source.requested.copyCanonicalServiceAdmission())
    joinedAdditionalAdmissions[source.requested.request.targetId] = source
    return true
}

private fun RuntimeEmployeeEnrollmentHistoryJoin.deviceReadmission(
    source: NativeDeviceAdmissionHistorySource,
    founding: RuntimeOriginalAuthenticationReplay?,
): Boolean {
    if (!enabled || founding == null || !session.hasChronologicalAccountImageTraversal ||
        !session.hasDeviceAdmissionHistoryTraversal) return false
    val evidence = source.evidence as? LocalDeviceReadmissionEffectEvidenceV1 ?: return false
    val input = evidence.readmission
    val previous = joinedAdditionalAdmissions[input.retiredAdmission.deviceId] ?: return false
    historyShapeV2(prepassEnded && session.deviceAdmissions.any { it === source } &&
        source.requested.request.scope == scope && source.originalCohostDeviceId == coordinates.deviceId &&
        previous.originalActionId == input.previousOriginal.originalActionId &&
        previous.child.historySequence < source.child.historySequence && previous.child.commandEpoch == source.child.commandEpoch &&
        evidence.admissionDigests.toMap() == chronologicalAdmissions &&
        chronologicalAdmissions[input.retiredAdmission.deviceId] == digest(ProtectedLocalSecurityCodec.encodeAdmission(input.retiredAdmission)) &&
        evidence.accountDigests.map { it.first }.toSet() == activeActors)
    val actual = collectActiveAccountDigests(founding, source.child) ?: return false
    historyShapeV2(actual == evidence.accountDigests)
    founding.deviceReadmission(source)
    for (entry in entries.filter { it.activated }) checkNotNull(entry.replay).deviceReadmission(session, source)
    if (input.mode == LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL)
        historyShapeV2(input.admission.deviceId !in chronologicalAdmissions && chronologicalAdmissions.size < 256 &&
            input.admission.deviceId !in joinedAdditionalAdmissions)
    chronologicalAdmissions[input.admission.deviceId] = evidence.images.first().plaintextDigest
    joinedAdditionalAdmissions[input.admission.deviceId] = source
    return true
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.creationSeed(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
    previous: RuntimeHistoryEventHeaderV2, previousDigest: PayloadDigest, evidence: RuntimeDelegatedEmployeeCreationEvidenceV1,
    images: RuntimeDelegatedEmployeeCreationSeedJoin.InitialImages?, final: NativeHistoryProtectedFinalDecision?,
    founding: RuntimeOriginalAuthenticationReplay?): Boolean {
    if (!enabled || !prepassEnded || images == null || final == null || founding == null) return false
    val original = evidence.original()
    val creator = if (original.operatorId == coordinates.firstActorId) founding.approvalActor(session, header) else approvalActor(original.operatorId, header)
    if (creator == null) return false
    val logins = linkedSetOf(checkNotNull(session.original.record.definition).definition.firstAccount.login)
    for (entry in entries.filter { it.activated }) {
        historyShapeV2(entry.eventJoined && entry.replay != null && entry.source.child.historySequence < header.sequence)
        logins += entry.source.definition.login
    }
    historyShapeV2(logins.size == activeActors.size && logins.map { localLoginKey(scope, it) }.toSet() == activeLogins)
    val creatorAdmission = joinedAdditionalAdmissions[evidence.authorization.deviceId]
    val completed = images.join(session, previous, previousDigest, eventDigest, evidence, creator,
        activeActors.toSet(), logins, chronologicalAdmissions.toMap(), creatorAdmission, final)
    var replay: RuntimeEmployeeAuthenticationReplay? = null; var retained: List<RuntimeHistoryRowVersionRowV2>? = null; var transferred = false
    try {
        historyShapeV2(completed.matchesNativeSelection(session) && original.actorId !in byActor &&
            header.sequence !in bySequence && original.actorId !in activeActors && activeActors.size < 4096 &&
            entries.size < LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS && localLoginKey(scope, completed.requested.definition.login) !in activeLogins)
        val active = RuntimeEmployeeAuthenticationReplay.fromCompletedCreation(completed, earlierReplayTarget)
        replay = active; retained = completed.takeVersions()
        val origin = active.origin
        requireRetainedAdmissions(origin)
        historyShapeV2(chronologicalAdmissions == origin.admissionDigests.toMap())
        for (admission in origin.admissions) {
            if (admission.deviceId == coordinates.deviceId || !admission.admitted) continue
            val admissionOrigin = joinedAdditionalAdmissions[admission.deviceId] ?: runtimeHistoryMalformed()
            active.enrollmentDeviceAdmission(session, admissionOrigin, checkNotNull(chronologicalAdmissions[admission.deviceId]))
        }
        earlierReplayTarget?.observeCreatedOrigin(origin)
        val current = currentByActor.getOrPut(original.actorId, RuntimeEmployeeEnrollmentHistoryJoin::Current)
        historyCapacityV2(currentByActor.size <= LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS)
        val entry = RuntimeEmployeeEnrollmentHistoryJoin.Entry(origin, current)
        entry.header = header; entry.versions += retained; entry.replay = active; entry.activated = true; entry.eventJoined = true
        entries += entry; byActor[original.actorId] = entry; bySequence[header.sequence] = entry
        activeActors += original.actorId; activeLogins += localLoginKey(scope, origin.definition.login)
        eventCount = add(eventCount, 1L); creationMutations = add(creationMutations, retained.size.toLong()); transferred = true
        return true
    } finally {
        if (!transferred) { replay?.clear(); retained?.forEach { it.key.fill(0) }; completed.clear() }
    }
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.selfSessionRevocation(value: RuntimeSessionRevocationEvidenceV1, final: NativeHistoryProtectedFinalDecision?): Boolean {
    val entry = active(value.authorization.actorId) ?: return false
    if (!matchesSessionRevocation(value) || !checkNotNull(entry.replay).selfSessionRevocation(value, final)) return false
    eventCount = add(eventCount, 1L); sessionRevocationMutations = add(sessionRevocationMutations, value.images.size.toLong())
    return true
}

private inline fun RuntimeEmployeeEnrollmentHistoryJoin.coordinateCrossAccount(
    operatorId: DomainId, targetId: DomainId, imageCount: Int, final: NativeHistoryProtectedFinalDecision,
    founding: RuntimeOriginalAuthenticationReplay?, requireChronologicalAccountImages: Boolean = false,
    foundingAuthority: (RuntimeOriginalAuthenticationReplay) -> Boolean, employeeAuthority: (RuntimeEmployeeAuthenticationReplay) -> Boolean,
    foundingTarget: (RuntimeOriginalAuthenticationReplay) -> Boolean, employeeTarget: (RuntimeEmployeeAuthenticationReplay) -> Boolean,
): RuntimeRetainedSessionRevocationTargetOwner? {
    if (!enabled || (requireChronologicalAccountImages && !session.hasChronologicalAccountImageTraversal)) return null
    val operatorPermitted = if (operatorId == coordinates.firstActorId) founding?.let(foundingAuthority) == true else {
        val operator = active(operatorId) ?: return null
        historyShapeV2(prepassEnded && operator.eventJoined && operator.source.child.historySequence < final.child.historySequence && operator.source.child.commandEpoch == final.child.commandEpoch)
        employeeAuthority(checkNotNull(operator.replay))
    }
    if (!operatorPermitted) return null
    if (targetId == coordinates.firstActorId) { if (founding?.let(foundingTarget) != true) return null; return RuntimeRetainedSessionRevocationTargetOwner.ORIGINAL }
    val target = active(targetId) ?: return null
    historyShapeV2(prepassEnded && target.eventJoined && target.source.child.historySequence < final.child.historySequence && target.source.child.commandEpoch == final.child.commandEpoch)
    if (!employeeTarget(checkNotNull(target.replay))) return null
    eventCount = add(eventCount, 1L); sessionRevocationMutations = add(sessionRevocationMutations, imageCount.toLong())
    return RuntimeRetainedSessionRevocationTargetOwner.ENROLLED_EMPLOYEE
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.retainedSessionRevocation(value: RuntimeRetainedSessionRevocationEvidenceV1, final: NativeHistoryProtectedFinalDecision, founding: RuntimeOriginalAuthenticationReplay?): RuntimeRetainedSessionRevocationTargetOwner? {
    if (!enabled) return null; value.validate()
    return coordinateCrossAccount(value.authorization.actorId, value.command.targetId, value.images.size, final, founding,
        foundingAuthority = { it.retainedSessionRevocationAuthority(value, final) }, employeeAuthority = { it.retainedSessionRevocationAuthority(value, final) },
        foundingTarget = { it.retainedSessionRevocationTarget(value) }, employeeTarget = { it.retainedSessionRevocationTarget(value) })
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.administrationCancellation(value: RuntimeAdministrationCancellationEvidenceV1, final: NativeHistoryProtectedFinalDecision, founding: RuntimeOriginalAuthenticationReplay?): Boolean {
    if (!enabled) return false; value.validate()
    if (value.authorization.actorId == coordinates.firstActorId) return founding?.administrationCancellation(value, final) == true
    val operator = active(value.authorization.actorId) ?: return false
    historyShapeV2(prepassEnded && operator.eventJoined && operator.source.child.historySequence < final.child.historySequence && operator.source.child.commandEpoch == final.child.commandEpoch)
    if (!checkNotNull(operator.replay).administrationCancellation(value, final)) return false
    eventCount = add(eventCount, 1L); administrationCancellationMutations = add(administrationCancellationMutations, value.images.size.toLong())
    return true
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.employeeCreationCancellation(value: RuntimeEmployeeCreationCancellationEvidenceV1, final: NativeHistoryProtectedFinalDecision, founding: RuntimeOriginalAuthenticationReplay?): Boolean {
    if (!enabled) return false; value.validateStructure()
    if (value.authorization.actorId == coordinates.firstActorId) return founding?.employeeCreationCancellation(value, final) == true
    val operator = active(value.authorization.actorId) ?: return false
    historyShapeV2(prepassEnded && operator.eventJoined && operator.source.child.historySequence < final.child.historySequence && operator.source.child.commandEpoch == final.child.commandEpoch)
    if (!checkNotNull(operator.replay).employeeCreationCancellation(value, final)) return false
    eventCount = add(eventCount, 1L); employeeCreationCancellationMutations = add(employeeCreationCancellationMutations, value.images.size.toLong())
    return true
}

private inline fun RuntimeEmployeeEnrollmentHistoryJoin.verifyDeviceRevocationAuthorityAndCensus(
    operatorId: DomainId,
    final: NativeHistoryProtectedFinalDecision,
    accounts: List<RuntimeDeviceRevocationAccountV1>,
    foundingAuthority: () -> Boolean,
    employeeAuthority: (RuntimeEmployeeAuthenticationReplay) -> Boolean,
    foundingCensus: () -> RuntimeDeviceRevocationAccountV1,
    employeeCensus: (RuntimeEmployeeAuthenticationReplay) -> RuntimeDeviceRevocationAccountV1,
): Boolean {
    val operatorPermitted = if (operatorId == coordinates.firstActorId) foundingAuthority()
    else {
        val operator = active(operatorId) ?: return false
        historyShapeV2(operator.eventJoined && operator.source.child.historySequence < final.child.historySequence &&
            operator.source.child.commandEpoch == final.child.commandEpoch)
        employeeAuthority(checkNotNull(operator.replay))
    }
    if (!operatorPermitted) return false
    for (record in accounts) {
        val actual = if (record.actorId == coordinates.firstActorId) foundingCensus()
        else {
            val entry = active(record.actorId) ?: return false
            historyShapeV2(entry.eventJoined && entry.source.child.historySequence < final.child.historySequence &&
                entry.source.child.commandEpoch == final.child.commandEpoch)
            employeeCensus(checkNotNull(entry.replay))
        }
        historyShapeV2(record == actual)
    }
    return true
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.deviceRevocation(
    value: RuntimeDeviceRevocationEvidenceV1, final: NativeHistoryProtectedFinalDecision,
    founding: RuntimeOriginalAuthenticationReplay?,
): Boolean {
    if (!enabled || !session.hasChronologicalAccountImageTraversal || founding == null) return false
    value.validate()
    historyShapeV2(prepassEnded && value.authorization.scope == scope && value.command.targetId == coordinates.deviceId &&
        chronologicalAdmissions[coordinates.deviceId] == value.admissionBeforeDigest &&
        value.accounts.map { it.actorId }.toSet() == activeActors)
    if (!verifyDeviceRevocationAuthorityAndCensus(value.authorization.actorId, final, value.accounts,
            { founding.deviceRevocationAuthority(value, final) }, { it.deviceRevocationAuthority(value, final) },
            { founding.deviceRevocationCensus(coordinates.deviceId) }, { it.deviceRevocationCensus(coordinates.deviceId) })) return false
    founding.deviceRevocationAdmission(value)
    for (entry in entries.filter { it.activated }) checkNotNull(entry.replay).deviceRevocationAdmission(value)
    chronologicalAdmissions[coordinates.deviceId] = value.images.first().plaintextDigest
    for (record in value.accounts) {
        if (record.actorId == coordinates.firstActorId) founding.deviceRevocationAccount(value, record)
        else checkNotNull(active(record.actorId)?.replay).deviceRevocationAccount(value, record)
    }
    if (value.authorization.actorId == coordinates.firstActorId) founding.deviceRevocationAudit(value)
    else checkNotNull(active(value.authorization.actorId)?.replay).deviceRevocationAudit(value)
    val mutations = value.affectedAccounts.count { it.actorId != coordinates.firstActorId }.toLong() +
        if (value.authorization.actorId == coordinates.firstActorId) 0L else 1L
    deviceRevocationMutations = add(deviceRevocationMutations, mutations)
    return true
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.additionalDeviceRevocation(
    value: RuntimeAdditionalDeviceRevocationEvidence, final: NativeHistoryProtectedFinalDecision,
    source: NativeDeviceAdmissionHistorySource, founding: RuntimeOriginalAuthenticationReplay?,
): Boolean {
    if (!enabled || !session.hasChronologicalAccountImageTraversal || founding == null ||
        !session.hasDeviceAdmissionHistoryTraversal) return false
    value.validate()
    historyShapeV2(prepassEnded && session.deviceAdmissions.any { it === source } &&
        source.originalCohostDeviceId == coordinates.deviceId &&
        source.child.historySequence < final.child.historySequence && source.child.commandEpoch == final.child.commandEpoch &&
        value.authorization.scope == scope && value.command.targetId == source.requested.request.targetId &&
        value.command.targetId != coordinates.deviceId &&
        chronologicalAdmissions[value.command.targetId] == value.admissionBeforeDigest &&
        value.accounts.map { it.actorId }.toSet() == activeActors)
    if (!verifyDeviceRevocationAuthorityAndCensus(value.authorization.actorId, final, value.accounts,
            { founding.additionalDeviceRevocationAuthority(value, final) }, { it.additionalDeviceRevocationAuthority(value, final) },
            { founding.additionalDeviceRevocationCensus(value.command.targetId) }, { it.additionalDeviceRevocationCensus(value.command.targetId) })) return false
    for (record in value.accounts) {
        if (record.actorId == coordinates.firstActorId) founding.additionalDeviceRevocationAccount(value, record)
        else checkNotNull(active(record.actorId)?.replay).additionalDeviceRevocationAccount(value, record)
    }
    founding.additionalDeviceRevocationAdmission(value)
    for (entry in entries.filter { it.activated }) checkNotNull(entry.replay).additionalDeviceRevocationAdmission(value)
    chronologicalAdmissions[value.command.targetId] = value.images.first().plaintextDigest
    if (value.authorization.actorId == coordinates.firstActorId) founding.additionalDeviceRevocationAudit(value)
    else checkNotNull(active(value.authorization.actorId)?.replay).additionalDeviceRevocationAudit(value)
    val mutations = value.affectedAccounts.count { it.actorId != coordinates.firstActorId }.toLong() +
        if (value.authorization.actorId == coordinates.firstActorId) 0L else 1L
    deviceRevocationMutations = add(deviceRevocationMutations, mutations)
    return true
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.accountActivation(
    value: RuntimeAccountActivationEvidenceV1, final: NativeHistoryProtectedFinalDecision,
    founding: RuntimeOriginalAuthenticationReplay?, actualAfter: ProtectedLocalAccount,
): RuntimeRetainedSessionRevocationTargetOwner? {
    if (!enabled || !session.hasChronologicalAccountImageTraversal) return null
    value.validate()
    return coordinateCrossAccount(value.authorization.actorId, value.command.targetId, value.images.size, final, founding, true,
        { it.accountActivationAuthority(value, final) }, { it.accountActivationAuthority(value, final) },
        { it.accountActivationTarget(value, actualAfter) }, { it.accountActivationTarget(value, actualAfter) })
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.credentialReset(
    value: RuntimeCredentialResetEvidenceV1, final: NativeHistoryProtectedFinalDecision,
    founding: RuntimeOriginalAuthenticationReplay?, actualAfter: ProtectedLocalAccount,
): RuntimeRetainedSessionRevocationTargetOwner? {
    if (!enabled || !session.hasChronologicalAccountImageTraversal) return null
    value.validate()
    return coordinateCrossAccount(value.authorization.actorId, value.command.targetId, value.images.size, final, founding, true,
        { it.credentialResetAuthority(value, final) }, { it.credentialResetAuthority(value, final) },
        { it.credentialResetTarget(value, actualAfter) }, { it.credentialResetTarget(value, actualAfter) })
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.accountDisable(
    value: RuntimeAccountDisableEvidenceV1, final: NativeHistoryProtectedFinalDecision, founding: RuntimeOriginalAuthenticationReplay?,
): RuntimeRetainedSessionRevocationTargetOwner? {
    if (!enabled) return null; value.validate()
    return coordinateCrossAccount(value.authorization.actorId, value.command.targetId, value.images.size, final, founding,
        foundingAuthority = { it.accountDisableAuthority(value, final) }, employeeAuthority = { it.accountDisableAuthority(value, final) },
        foundingTarget = { it.accountDisableTarget(value) }, employeeTarget = { it.accountDisableTarget(value) })
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.credentialFreeAccountDisable(
    value: RuntimeCredentialFreeAccountDisableEvidenceV1, final: NativeHistoryProtectedFinalDecision, founding: RuntimeOriginalAuthenticationReplay?,
): RuntimeRetainedSessionRevocationTargetOwner? {
    if (!enabled) return null; value.validate()
    return coordinateCrossAccount(value.authorization.actorId, value.command.targetId, value.images.size, final, founding,
        foundingAuthority = { it.credentialFreeAccountDisableAuthority(value, final) }, employeeAuthority = { it.credentialFreeAccountDisableAuthority(value, final) },
        foundingTarget = { it.credentialFreeAccountDisableTarget(value) }, employeeTarget = { it.credentialFreeAccountDisableTarget(value) })
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.accountReactivation(
    value: RuntimeAccountReactivationEvidenceV1, final: NativeHistoryProtectedFinalDecision, founding: RuntimeOriginalAuthenticationReplay?,
): RuntimeRetainedSessionRevocationTargetOwner? {
    if (!enabled) return null; value.validate()
    return coordinateCrossAccount(value.authorization.actorId, value.command.targetId, value.images.size, final, founding,
        foundingAuthority = { it.accountReactivationAuthority(value, final) }, employeeAuthority = { it.accountReactivationAuthority(value, final) },
        foundingTarget = { it.accountReactivationTarget(value) }, employeeTarget = { it.accountReactivationTarget(value) })
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.employeePolicyUpdate(
    value: RuntimeEmployeePolicyUpdateEvidenceV1,
    final: NativeHistoryProtectedFinalDecision,
    founding: RuntimeOriginalAuthenticationReplay?,
): RuntimeEmployeePolicyActivationTargetOwner? {
    if (!enabled) return null
    value.validate()
    val operatorPolicy = if (value.authorization.actorId == coordinates.firstActorId) {
        founding?.employeePolicyUpdateAuthority(value, final)
    } else {
        val operator = active(value.authorization.actorId) ?: return null
        historyShapeV2(prepassEnded && operator.eventJoined &&
            operator.source.child.historySequence < final.child.historySequence &&
            operator.source.child.commandEpoch == final.child.commandEpoch)
        checkNotNull(operator.replay).employeePolicyUpdateAuthority(value, final)
    } ?: return null
    if (value.target.targetId == coordinates.firstActorId) {
        if (founding?.employeePolicyUpdateTarget(value, operatorPolicy) != true) return null
        return RuntimeEmployeePolicyActivationTargetOwner.ORIGINAL
    }
    val target = active(value.target.targetId) ?: return null
    historyShapeV2(prepassEnded && target.eventJoined && target.source.child.historySequence < final.child.historySequence &&
        target.source.child.commandEpoch == final.child.commandEpoch)
    if (!checkNotNull(target.replay).employeePolicyUpdateTarget(value, operatorPolicy)) return null
    eventCount = add(eventCount, 1L)
    branchPolicyUpdateMutations = add(branchPolicyUpdateMutations, value.images.size.toLong())
    return RuntimeEmployeePolicyActivationTargetOwner.ENROLLED_EMPLOYEE
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesThrottle(value: RuntimeThrottleEvidenceV1): Boolean {
    val source = byActor[value.actorId]?.source ?: return false
    return value.scope == scope && value.deviceId == source.originalCohostDeviceId &&
        originDependencies(source, value.dependencies.admission, value.dependencies.configuration)
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesAuthentication(value: RuntimeAuthenticationEvidenceV1): Boolean {
    val source = byActor[value.actorId]?.source ?: return false
    return value.scope == scope && value.deviceId == source.originalCohostDeviceId &&
        originDependencies(source, value.dependencies.admission, value.dependencies.configuration)
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesAdditionalDeviceThrottle(value: RuntimeThrottleEvidenceV1, sequence: Long): Boolean =
    value.scope == scope && additionalAuthenticationOrigin(value.actorId, value.deviceId,
        value.dependencies.admission, value.dependencies.configuration, sequence)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesAdditionalDeviceAuthentication(value: RuntimeAuthenticationEvidenceV1, sequence: Long): Boolean =
    value.scope == scope && additionalAuthenticationOrigin(value.actorId, value.deviceId,
        value.dependencies.admission, value.dependencies.configuration, sequence)

private fun RuntimeEmployeeEnrollmentHistoryJoin.additionalAuthenticationOrigin(
    actor: DomainId,
    device: DomainId,
    admission: PayloadDigest,
    configuration: PayloadDigest?,
    sequence: Long,
): Boolean {
    val enrollment = byActor[actor]?.source ?: return false
    val origin = session.deviceAdmissions.filter { it.requested.request.targetId == device && it.child.historySequence < sequence }
        .maxByOrNull { it.child.historySequence } ?: return false
    if (device == coordinates.deviceId || configuration != enrollment.seedImages[2].plaintextDigest) return false
    if (enrollment.child.historySequence < origin.child.historySequence && origin.child.historySequence < sequence &&
        origin.originalCohostDeviceId == coordinates.deviceId && origin.requested.request.scope == scope &&
        origin.child.commandEpoch == enrollment.child.commandEpoch &&
        origin.child.installationGenesisDigest == enrollment.child.installationGenesisDigest &&
        origin.evidence.accountDigests.any { it.first == actor } && origin.evidence.images.first().plaintextDigest == admission) return true
    return enrollment.child.historySequence < sequence &&
        RuntimeEmployeeAuthenticationReplay.matchesEmployeeSeedDeviceAdmissionOrigin(session, enrollment, origin, admission)
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesSessionRevocation(value: RuntimeSessionRevocationEvidenceV1): Boolean {
    val facts = value.authorization
    val source = byActor[facts.actorId]?.source ?: return false
    return facts.scope == scope && facts.deviceId == source.originalCohostDeviceId &&
        facts.dependencies.admission == source.admissionDigests.single { it.first == source.originalCohostDeviceId }.second
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesRetainedSessionRevocationTarget(value: RuntimeRetainedSessionRevocationEvidenceV1): Boolean =
    matchesOriginActor(value.command.targetId, value.authorization.scope, value.target.session.deviceId) &&
        value.target.session.scope == scope && value.target.session.actorId == value.command.targetId

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesAccountDisableTarget(value: RuntimeAccountDisableEvidenceV1): Boolean =
    matchesOriginActor(value.command.targetId, value.authorization.scope, value.authorization.deviceId)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesCredentialFreeAccountDisableTarget(value: RuntimeCredentialFreeAccountDisableEvidenceV1): Boolean =
    matchesOriginActor(value.command.targetId, value.authorization.scope, value.authorization.deviceId)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesAccountActivationTarget(value: RuntimeAccountActivationEvidenceV1): Boolean =
    matchesOriginActor(value.command.targetId, value.authorization.scope, value.authorization.deviceId)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesAccountReactivationTarget(value: RuntimeAccountReactivationEvidenceV1): Boolean =
    matchesOriginActor(value.command.targetId, value.authorization.scope, value.authorization.deviceId)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesCredentialResetTarget(value: RuntimeCredentialResetEvidenceV1): Boolean =
    matchesOriginActor(value.command.targetId, value.authorization.scope, value.authorization.deviceId)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesAdministrationCancellation(value: RuntimeAdministrationCancellationEvidenceV1): Boolean =
    matchesOriginActor(value.authorization.actorId, value.authorization.scope, value.authorization.deviceId)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesEmployeeCreationCancellation(value: RuntimeEmployeeCreationCancellationEvidenceV1): Boolean =
    matchesOriginActor(value.authorization.actorId, value.authorization.scope, value.authorization.deviceId)

internal fun RuntimeEmployeeEnrollmentHistoryJoin.matchesDeviceRevocationImage(
    value: RuntimeDeviceRevocationEvidenceV1,
    image: RuntimeDeviceRevocationImageV1,
): Boolean {
    val actor = when (image.table) {
        RuntimeHistoryTableV2.ACCOUNT -> image.recordId
        RuntimeHistoryTableV2.AUTH_EVENT -> value.authorization.actorId
        else -> return false
    }
    return matchesOriginActor(actor, value.authorization.scope, value.authorization.deviceId) &&
        value.command.targetId == value.authorization.deviceId
}

private fun RuntimeEmployeeEnrollmentHistoryJoin.matchesOriginActor(
    actorId: DomainId,
    eventScope: BranchScope,
    deviceId: DomainId,
): Boolean {
    val source = byActor[actorId]?.source ?: return false
    return eventScope == scope && actorId == source.actorId && deviceId == source.originalCohostDeviceId
}

private fun originDependencies(
    source: RuntimeEmployeeHistoryOrigin,
    admission: PayloadDigest,
    configuration: PayloadDigest?,
): Boolean = configuration == source.seedImages[2].plaintextDigest &&
    admission == source.admissionDigests.single { it.first == source.originalCohostDeviceId }.second

internal fun RuntimeEmployeeEnrollmentHistoryJoin.lineageSourceImage(version: RuntimeHistoryRowVersionRowV2): LocalEmployeeEnrollmentProtectedImage? {
    val entry = bySequence[version.sequence] ?: return null
    val retained = entry.versions.getOrNull(version.ordinal) ?: runtimeHistoryMalformed()
    requireSameVersion(version, retained)
    return entry.source.seedImages[version.ordinal]
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.lineageSourceEvent(version: RuntimeHistoryRowVersionRowV2, row: RuntimeHistoryEventRowV2, header: RuntimeHistoryEventHeaderV2) {
    val entry = bySequence[version.sequence] ?: return
    historyShapeV2(entry.eventJoined && row.eventDigest == entry.source.child.historyDigest.value && entry.header == header)
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.lineageSourceCapsule(version: RuntimeHistoryRowVersionRowV2, header: RuntimeHistoryEventHeaderV2,
    eventDigest: PayloadDigest, capsule: RuntimeHistoryCapsule, intent: NativeHistoryOriginalIntentV2) {
    val entry = bySequence[version.sequence] ?: return
    historyShapeV2(entry.eventJoined && entry.header == header && entry.source.child.historyDigest == eventDigest)
    entry.source.requireCreationCapsule(session, header, eventDigest, capsule, intent)
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.lineageSourcePlaintext(version: RuntimeHistoryRowVersionRowV2, binding: ProtectedLocalBinding, bytes: ByteArray) {
    val expected = lineageSourceImage(version) ?: return
    historyShapeV2(expected.matchesHistoryBinding(binding, scope) && sha256(bytes) == expected.plaintextDigest)
    val origin = checkNotNull(bySequence[version.sequence]).source
    if (origin.eventPurpose == RuntimeWritePurposeV2.PROVISIONING) enrollmentImages = add(enrollmentImages, 1L)
    else { historyShapeV2(origin.eventPurpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION); creationImages = add(creationImages, 1L) }
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.requireEnrollmentHeader(source: NativeEmployeeEnrollmentHistorySource, row: RuntimeHistoryEventRowV2, header: RuntimeHistoryEventHeaderV2) {
    historyShapeV2(row.sequence == source.child.historySequence && row.eventDigest == source.child.historyDigest.value &&
        header.sequence == row.sequence && header.transactionId == source.frameId && header.purpose == RuntimeWritePurposeV2.PROVISIONING &&
        header.changeCount == source.evidence.images.size && header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag &&
        header.parentSequence == source.preparationParent.historySequence && header.parentDigest == source.preparationParent.historyDigest &&
        recordedHead(header, PayloadDigest(row.eventDigest)) == source.child)
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.requireEnrollmentCapsule(source: NativeEmployeeEnrollmentHistorySource, capsule: RuntimeHistoryCapsule, intent: NativeHistoryOriginalIntentV2) {
    val request = source.requested.request
    historyShapeV2(intent.purposeTag == RuntimeWritePurposeV2.PROVISIONING.tag && intent.originalRequestId == request.requestId &&
        intent.originalRequestDigest == request.contentDigest && intent.originalActorId == null && intent.originalOperationId == null &&
        intent.resources.isEmpty() && sha256(capsule.intent) == source.originalIntentDigest)
    val dependencies = localEmployeeEnrollmentDependenciesV1(source.evidence); val facts = source.evidence.copyWireBytes()
    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies) && facts.contentEquals(capsule.facts)) }
    finally { dependencies.fill(0); facts.fill(0) }
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.requireRetainedAdmissions(source: NativeEmployeeEnrollmentHistorySource) =
    requireRetainedAdmissions(RuntimeEmployeeHistoryOrigin.nativeEnrollment(source))

internal fun RuntimeEmployeeEnrollmentHistoryJoin.requireRetainedAdmissions(source: RuntimeEmployeeHistoryOrigin) {
    val actual = source.admissions.map { it.deviceId to digest(ProtectedLocalSecurityCodec.encodeAdmission(it)) }
    historyShapeV2(actual == source.admissionDigests &&
        source.admissions.filter { it.admitted }.map { it.deviceId }.toSet() == source.definition.admittedDeviceIds &&
        source.admissions.single { it.deviceId == source.originalCohostDeviceId }.admitted)
}

internal fun RuntimeEmployeeEnrollmentHistoryJoin.requireEnrollmentMutation(row: RuntimeHistoryRowVersionRowV2, expected: LocalEmployeeEnrollmentProtectedImage, ordinal: Int) {
    val key = expected.runtimeKey(scope)
    val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == expected.table }
    try { historyShapeV2(row.ordinal == ordinal && row.tableTag == table.tag && row.key.contentEquals(key) && row.version == 1L &&
        row.previousSequence == null && row.previousOrdinal == null && row.previousVersion == null && row.beforeRowId == null && row.beforeDigest == null &&
        row.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && row.afterRowId != null && row.afterDigest != null &&
        row.afterKind == (if (table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag)) }
    finally { key.fill(0) }
}

internal fun requireSameVersion(left: RuntimeHistoryRowVersionRowV2, right: RuntimeHistoryRowVersionRowV2) {
    val a = RuntimeHistoryCodecV2.encodeMutation(left); val b = RuntimeHistoryCodecV2.encodeMutation(right)
    try { historyShapeV2(a.contentEquals(b)) } finally { a.fill(0); b.fill(0) }
}

internal fun recordedHead(header: RuntimeHistoryEventHeaderV2, digest: PayloadDigest): NativeHistoryRecordedHeadV2 =
    NativeHistoryRecordedHeadV2(header.sequence, digest, header.installationGenesisDigest, header.commandEpoch, header.commandSequence,
        header.commandDigest, header.roleCommitment, header.recoveryCommitment)

internal fun LocalEmployeeEnrollmentProtectedImage.matchesHistoryBinding(binding: ProtectedLocalBinding, scope: BranchScope): Boolean =
    binding.key.scope == scope && binding.key.table == table && binding.key.recordId == recordId && binding.revision == Revision(0) &&
        ((binding.key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey ?: "") == dimension

/** Binds a computation-only prefix to one exact original ordinary target. This object
 * neither stores nor registers an authorization proof and cannot admit a native read. */
internal class RuntimeEarlierOrdinaryCommandReplayTarget private constructor(
    private var session: SelfOwnedNativeHistoryReadSession?,
    private var source: RuntimeEmployeeHistoryOrigin?,
    private val foundingTarget: Boolean,
    private var awaitingCreatedOrigin: Boolean,
    private val header: RuntimeHistoryEventHeaderV2,
    private val eventDigest: PayloadDigest,
    private val evidence: RuntimeCommandAuthorizationEvidenceV1,
) {
    val actorId: DomainId get() = evidence.authorization.actorId
    val historySequence: Long get() = header.sequence
    val isFoundingTarget: Boolean get() = foundingTarget
    private var lastOrdinarySequence = 0L
    private var lastOrdinaryCommandSequence = 0L
    private var foundingTargetAttempted = false

    fun requireSameSession(session: SelfOwnedNativeHistoryReadSession) {
        historyShapeV2(this.session === session)
    }

    /** This exact replay may discover its target only at the completed native creation
     * event. Header/caller/current-row data cannot register that origin in advance. */
    fun observeCreatedOrigin(origin: RuntimeEmployeeHistoryOrigin) {
        val session = checkNotNull(session)
        historyShapeV2(origin.eventPurpose == RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION &&
            origin.matchesNativeSelection(session))
        if (origin.actorId != actorId) return
        val coordinates = session.original.record.allocation.coordinates
        historyShapeV2(!foundingTarget && awaitingCreatedOrigin && source == null &&
            origin.actorId != coordinates.firstActorId && origin.scope == coordinates.scope &&
            origin.originalCohostDeviceId == coordinates.deviceId &&
            origin.child.historySequence < header.sequence && origin.child.commandSequence < header.commandSequence &&
            origin.child.commandEpoch == header.commandEpoch && origin.child.installationGenesisDigest == header.installationGenesisDigest)
        source = origin
        awaitingCreatedOrigin = false
    }

    fun owns(source: RuntimeEmployeeHistoryOrigin): Boolean {
        historyShapeV2(session != null)
        return this.source?.sameNativeSelection(source) == true
    }

    fun requireTarget(source: RuntimeEmployeeHistoryOrigin, header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest, evidence: RuntimeCommandAuthorizationEvidenceV1) {
        historyShapeV2(owns(source) && this.header == header && this.eventDigest == eventDigest && this.evidence === evidence &&
            header.sequence > lastOrdinarySequence && header.commandSequence > lastOrdinaryCommandSequence)
        lastOrdinarySequence = header.sequence
        lastOrdinaryCommandSequence = header.commandSequence
    }

    fun requireFoundingTarget(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        evidence: RuntimeCommandAuthorizationEvidenceV1) {
        historyShapeV2(session != null && isFoundingTarget && !foundingTargetAttempted)
        foundingTargetAttempted = true
        historyShapeV2(this.header == header && this.eventDigest == eventDigest && this.evidence === evidence &&
            header.sequence > lastOrdinarySequence && header.commandSequence > lastOrdinaryCommandSequence)
        lastOrdinarySequence = header.sequence
        lastOrdinaryCommandSequence = header.commandSequence
    }

    fun requireIssuableTarget(source: RuntimeEmployeeHistoryOrigin, sequence: Long) {
        historyShapeV2(owns(source) && sequence == header.sequence)
    }

    fun requirePrior(source: RuntimeEmployeeHistoryOrigin, header: RuntimeHistoryEventHeaderV2,
        evidence: RuntimeCommandAuthorizationEvidenceV1) {
        val session = checkNotNull(session)
        historyShapeV2(source.matchesNativeSelection(session))
        requirePriorCoordinates(header, evidence)
    }

    /** Only the closed ordinary payment refusals may additionally register prefix proofs. */
    fun requirePriorFoodPaymentRejection(source: RuntimeEmployeeHistoryOrigin?,
        header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1) {
        val session = checkNotNull(session)
        val coordinates = session.original.record.allocation.coordinates
        historyShapeV2(RuntimeHistoricalFoodPaymentRejectionProfile.fromEvidence(evidence)
            ?.matches(header, evidence) == true)
        if (source == null) historyShapeV2(evidence.authorization.actorId == coordinates.firstActorId)
        else historyShapeV2(source.matchesNativeSelection(session) &&
            source.actorId == evidence.authorization.actorId &&
            source.child.historySequence < header.sequence && source.child.commandSequence < header.commandSequence &&
            source.child.commandEpoch == header.commandEpoch && source.child.installationGenesisDigest == header.installationGenesisDigest)
        requirePriorCoordinates(header, evidence)
    }

    private fun requirePriorCoordinates(header: RuntimeHistoryEventHeaderV2,
        evidence: RuntimeCommandAuthorizationEvidenceV1) {
        historyShapeV2(session != null && this.evidence !== evidence &&
            header.sequence > lastOrdinarySequence && header.sequence < this.header.sequence &&
            header.commandSequence > lastOrdinaryCommandSequence && header.commandSequence < this.header.commandSequence &&
            header.scope == this.header.scope && header.storageId == this.header.storageId && header.bindingDigest == this.header.bindingDigest &&
            header.originalAllocationDigest == this.header.originalAllocationDigest && header.definitionDigest == this.header.definitionDigest &&
            header.installationAttemptId == this.header.installationAttemptId && header.installationAttemptSequence == this.header.installationAttemptSequence &&
            header.assignmentId == this.header.assignmentId && header.installationGenesisDigest == this.header.installationGenesisDigest &&
            header.commandEpoch == this.header.commandEpoch && header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag)
        lastOrdinarySequence = header.sequence
        lastOrdinaryCommandSequence = header.commandSequence
    }

    fun clear() { session = null; source = null; awaitingCreatedOrigin = false }

    companion object {
        private fun additionalOrdinaryDeviceTarget(session: SelfOwnedNativeHistoryReadSession,
            header: RuntimeHistoryEventHeaderV2, evidence: RuntimeCommandAuthorizationEvidenceV1): Boolean {
            val coordinates = session.original.record.allocation.coordinates
            val authorization = evidence.authorization
            if (!session.hasDeviceAdmissionHistoryTraversal || authorization.actorId == coordinates.firstActorId) return false
            val origin = session.deviceAdmissions.filter {
                it.requested.request.targetId == authorization.deviceId && it.child.historySequence < header.sequence }
                .maxByOrNull { it.child.historySequence } ?: return false
            return origin.originalCohostDeviceId == coordinates.deviceId &&
                origin.requested.request.scope == coordinates.scope && origin.requested.admission.admitted &&
                origin.requested.admission.revision == authorization.admissionRevision && origin.child.historySequence < header.sequence &&
                origin.child.commandEpoch == header.commandEpoch &&
                origin.child.installationGenesisDigest == header.installationGenesisDigest &&
                origin.evidence.images.first().plaintextDigest == authorization.dependencies.admission
        }

        fun create(session: SelfOwnedNativeHistoryReadSession, header: RuntimeHistoryEventHeaderV2,
            eventDigest: PayloadDigest, evidence: RuntimeCommandAuthorizationEvidenceV1): RuntimeEarlierOrdinaryCommandReplayTarget {
            evidence.validate()
            val native = session.original.record
            val coordinates = native.allocation.coordinates
            val authorization = evidence.authorization
            val source = if (authorization.actorId == coordinates.firstActorId) null else
                session.employeeEnrollments.singleOrNull { it.requested.request.targetId == authorization.actorId }
            historyShapeV2((session.hasEmployeeSeedTraversal || session.employeeEnrollments.isEmpty()) && session.hasChronologicalAccountImageTraversal &&
                header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && evidence.purposeTag == header.purpose.tag &&
                evidence.actionApprovalId == null && evidence.capturedChanges == header.changeCount &&
                header.scope == coordinates.scope.storageKey() && header.assignmentId == coordinates.assignmentId &&
                authorization.scope == coordinates.scope &&
                (authorization.deviceId == coordinates.deviceId || additionalOrdinaryDeviceTarget(session, header, evidence)))
            historyShapeV2(header.sequence > 1L && header.commandSequence > 0L &&
                header.installationGenesisDigest == native.receipt?.genesis &&
                header.installationGenesisDigest == native.firstChild?.installationGenesisDigest &&
                header.commandEpoch == native.definition?.definition?.authorityEpoch?.value &&
                header.commandEpoch == native.firstChild?.commandEpoch?.value)
            if (source != null) historyShapeV2(authorization.actorId != coordinates.firstActorId && source.originalCohostDeviceId == coordinates.deviceId &&
                source.requested.request.scope == coordinates.scope && source.child.historySequence < header.sequence &&
                source.child.commandSequence < header.commandSequence && source.child.commandEpoch == header.commandEpoch &&
                source.child.installationGenesisDigest == header.installationGenesisDigest)
            val founding = authorization.actorId == coordinates.firstActorId
            return RuntimeEarlierOrdinaryCommandReplayTarget(session, source?.let(RuntimeEmployeeHistoryOrigin::nativeEnrollment),
                founding, !founding && source == null, header, eventDigest, evidence)
        }
    }
}
