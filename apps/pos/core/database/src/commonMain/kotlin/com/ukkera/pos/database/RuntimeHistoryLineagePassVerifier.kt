package com.ukkera.pos.database

import com.ukkera.pos.security.*

internal class LineageHeader(
    val encoded: PayloadDigest,
    val event: PayloadDigest,
    val value: RuntimeHistoryEventHeaderV2,
)

internal class LineageScan(val row: RuntimeHistoryRowVersionRowV2) {
    var eventRows = 0
    var eventEnded = false
    var imageRows = 0
    var imageEnded = false
    var tipRows = 0
    var tipEnded = false
    var currentRows = 0
    var currentEnded = false
    var keyClosed = false
    var receiptEvent = false
    var eventHeader: RuntimeHistoryEventHeaderV2? = null
    var eventDigest: PayloadDigest? = null
    var capsule: RuntimeHistoryCapsule? = null
    var lifecycleIntent: NativeHistoryOriginalIntentV2? = null
    var capsuleEnded = !RuntimeHistoryTableV2.fromTag(row.tableTag).hasAuthenticationImages
    var throttleEvidence: RuntimeThrottleEvidenceV1? = null
    var authenticationImage: RuntimeAuthenticationImageV1? = null
    var sessionRevocationImage: RuntimeAuthenticationImageV1? = null
    var administrationCancellationImage: RuntimeAuthenticationImageV1? = null
    var employeeCreationCancellationImage: RuntimeAuthenticationImageV1? = null
    var enrolledEmployeeCreationCancellationImage = false
    var deviceRevocationImage: RuntimeAdditionalDeviceRevocationImage? = null
    var employeeDeviceRevocationImage = false
    var employeeAuthenticationImage = false
    var employeeSessionRevocationImage = false
    var employeeAdministrationCancellationImage = false
    var employeeThrottleEvidence = false
    var previousThrottle: PersistentThrottleState? = null
    var afterThrottle: PersistentThrottleState? = null
    var previousAccountDigest: PayloadDigest? = null
    var afterAccountDigest: PayloadDigest? = null
    var previousPolicyDigest: PayloadDigest? = null
    var afterPolicyDigest: PayloadDigest? = null
    var previousAdmissionDigest: PayloadDigest? = null
    var afterAdmissionDigest: PayloadDigest? = null

    fun requireVersionComplete() {
        historyShapeV2(eventRows == 1 && eventEnded && capsuleEnded)
        if (row.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) historyShapeV2(imageRows == 0)
        else historyShapeV2(imageRows == 1 && imageEnded)
    }

    fun clear() {
        row.key.fill(0); capsule?.clear(); capsule = null; throttleEvidence = null; authenticationImage = null; sessionRevocationImage = null
        administrationCancellationImage = null; employeeCreationCancellationImage = null; deviceRevocationImage = null
        previousAdmissionDigest = null; afterAdmissionDigest = null
        previousPolicyDigest = null; afterPolicyDigest = null
        eventHeader = null; eventDigest = null; lifecycleIntent = null
        previousThrottle = null; afterThrottle = null; previousAccountDigest = null; afterAccountDigest = null
    }
}

/** Exact EVENT-to-LINEAGE crosswalk, not a count replacing genuine protected images. */
internal fun RuntimeHistoryScanner.deviceRevocationLineageImage(
    active: LineageScan,
    value: RuntimeDeviceRevocationEvidenceV1,
): RuntimeDeviceRevocationImageV1 {
    val retained = checkNotNull(deviceRevocationEvent)
    historyShapeV2(retained.header == active.eventHeader && retained.evidence == value)
    val version = retained.versions.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
    val expected = value.images.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
    val eventBytes = RuntimeHistoryCodecV2.encodeMutation(version)
    val lineageBytes = RuntimeHistoryCodecV2.encodeMutation(active.row)
    try { historyShapeV2(eventBytes.contentEquals(lineageBytes)) } finally { eventBytes.fill(0); lineageBytes.fill(0) }
    requireDeviceRevocationMutation(active.row, value, expected, active.row.ordinal)
    if (expected.table == RuntimeHistoryTableV2.ADMISSION)
        historyShapeV2(active.previousAdmissionDigest == value.admissionBeforeDigest)
    else if (expected.table == RuntimeHistoryTableV2.ACCOUNT)
        historyShapeV2(active.previousAccountDigest == value.accounts.single { it.actorId == expected.recordId }.accountBeforeDigest)
    return expected
}

internal fun RuntimeHistoryScanner.startLineage(row: RuntimeHistoryRowVersionRowV2) {
    try {
        if (cold == null) business?.lineageVersion(row)
        employees.lineageSourceImage(row)
        policies.lineageSourceImage(row)
        val previous = lineage
        var previousThrottle: PersistentThrottleState? = null
        var previousAccountDigest: PayloadDigest? = null
        var previousAdmissionDigest: PayloadDigest? = null
        var previousPolicyDigest: PayloadDigest? = null
        if (previous == null) historyShapeV2(row.version == 1L)
        else {
            previous.requireVersionComplete()
            val same = previous.row.tableTag == row.tableTag && previous.row.key.contentEquals(row.key)
            if (same) {
                // Receipt observations are immutable facts. A rewrite or
                // tombstone cannot vanish through a current-only selector.
                historyShapeV2(!previous.receiptEvent)
                previousThrottle = previous.afterThrottle
                previousAccountDigest = previous.afterAccountDigest
                previousAdmissionDigest = previous.afterAdmissionDigest
                previousPolicyDigest = previous.afterPolicyDigest
                historyShapeV2(!previous.keyClosed && row.version == previous.row.version + 1 && row.previousVersion == previous.row.version &&
                    row.previousSequence == previous.row.sequence && row.previousOrdinal == previous.row.ordinal)
                if (previous.row.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
                    historyShapeV2(row.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && row.beforeRowId == null && row.beforeDigest == null)
                else historyShapeV2(row.mutationKind != RuntimeHistoryMutationKindV2.INSERT.tag &&
                    row.beforeRowId == previous.row.afterRowId && row.beforeDigest == previous.row.afterDigest)
                if (row.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag) historyShapeV2(row.afterRowId == row.beforeRowId)
            } else historyShapeV2(previous.keyClosed && row.version == 1L && (row.tableTag > previous.row.tableTag ||
                row.tableTag == previous.row.tableTag && compareBytes(previous.row.key, row.key) < 0))
            previous.clear()
        }
        lineage = LineageScan(row).also {
            it.previousThrottle = previousThrottle; it.previousAccountDigest = previousAccountDigest
            it.previousAdmissionDigest = previousAdmissionDigest
            it.previousPolicyDigest = previousPolicyDigest
        }; lineageCount = addCount(lineageCount)
    } catch (failure: Throwable) { row.key.fill(0); throw failure }
}

internal fun RuntimeHistoryScanner.consumeLineageEvent(row: RuntimeHistoryEventRowV2) {
    try {
        val active = requireNotNull(lineage)
        historyShapeV2(++active.eventRows == 1 && row.sequence == active.row.sequence)
        val eventDigest = PayloadDigest(row.eventDigest)
        active.eventHeader = lineageEventHeader(row, eventDigest)
        active.eventDigest = eventDigest
        employees.lineageSourceEvent(active.row, row, checkNotNull(active.eventHeader))
        deviceAdmissions.lineageSourceEvent(active.row, row, checkNotNull(active.eventHeader), active.previousAdmissionDigest,
            active.previousAccountDigest)
        policies.lineageSourceEvent(active.row, row, checkNotNull(active.eventHeader), when (active.row.tableTag) {
            RuntimeHistoryTableV2.POLICY.tag -> active.previousPolicyDigest
            RuntimeHistoryTableV2.ACCOUNT.tag -> active.previousAccountDigest
            else -> null
        })
        deviceRevocationEvent?.takeIf { it.header.sequence == active.row.sequence }?.let { retained ->
            historyShapeV2(retained.header == active.eventHeader && retained.digest.value == row.eventDigest)
            if (active.row.tableTag == RuntimeHistoryTableV2.ADMISSION.tag)
                active.deviceRevocationImage = deviceRevocationLineageImage(active, retained.evidence)
        }
        branchPolicyUpdateEvents[active.row.sequence]?.let { registered ->
            historyShapeV2(registered.header == active.eventHeader && registered.digest.value == row.eventDigest)
            if (active.row.tableTag == RuntimeHistoryTableV2.POLICY.tag) {
                val version = registered.versions.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
                val expected = registered.evidence.images.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
                val eventBytes = RuntimeHistoryCodecV2.encodeMutation(version)
                val lineageBytes = RuntimeHistoryCodecV2.encodeMutation(active.row)
                try { historyShapeV2(eventBytes.contentEquals(lineageBytes)) } finally { eventBytes.fill(0); lineageBytes.fill(0) }
                requireEmployeePolicyUpdateMutation(active.row, registered.evidence, expected, active.row.ordinal)
            }
        }
        deviceAdmissions.withdrawalImage(active.row)?.let { image ->
            if (image.table == RuntimeHistoryTableV2.ACCOUNT || image.table == RuntimeHistoryTableV2.AUTH_EVENT) {
                active.deviceRevocationImage = image
                active.employeeDeviceRevocationImage = if (image.table == RuntimeHistoryTableV2.ACCOUNT)
                    image.recordId != coordinates.firstActorId else deviceAdmissions.employeeWithdrawalAudit(active.row)
            }
        }
        if (RuntimeHistoryTableV2.fromTag(active.row.tableTag).hasAuthenticationImages) {
            coldScanMemory?.beforeTraversalAllocation(
                RuntimeHistoryColdScanMemory.eventBytes(checkNotNull(active.eventHeader)))
            active.capsule = RuntimeHistoryCapsule(checkNotNull(active.eventHeader), capsuleOnly = true)
        }
    } finally { row.header.fill(0) }
}

internal fun RuntimeHistoryScanner.lineageEventHeader(
    row: RuntimeHistoryEventRowV2,
    eventDigest: PayloadDigest,
): RuntimeHistoryEventHeaderV2 {
    val memory = if (cold != null) coldScanMemory?.memory else null
    if (memory == null) return RuntimeHistoryCodecV2.decodeHeader(row.header).also(::requireHeaderOriginal)
    val digest = sha256(row.header)
    val cached = lineageHeaders.remove(row.sequence)
    if (cached != null) {
        lineageHeaders[row.sequence] = cached
        historyShapeV2(cached.encoded == digest && cached.event == eventDigest)
        return cached.value.also(::requireHeaderOriginal)
    }
    val decoded = RuntimeHistoryCodecV2.decodeHeader(row.header).also(::requireHeaderOriginal)
    if (lineageHeaders.size == RuntimeHistoryScanner.MAX_LINEAGE_HEADERS) {
        lineageHeaders.remove(lineageHeaders.keys.first())
        memory.release(RuntimeHistoryScanner.LINEAGE_HEADER_BYTES)
    }
    if (RuntimeHistoryScanner.LINEAGE_HEADER_BYTES + 8L * 1024 * 1024 <= RuntimeHistoryColdMemory.MAX_BYTES - memory.retainedBytes) {
        memory.reserve(RuntimeHistoryScanner.LINEAGE_HEADER_BYTES)
        try { lineageHeaders[row.sequence] = LineageHeader(digest, eventDigest, decoded) }
        catch (failure: Throwable) { memory.release(RuntimeHistoryScanner.LINEAGE_HEADER_BYTES); throw failure }
    }
    return decoded
}

internal fun RuntimeHistoryScanner.consumeLineageImage(row: RuntimeHistoryRowViewV2) {
    val active = requireNotNull(lineage); val version = active.row
    historyShapeV2(active.eventEnded && active.capsuleEnded && ++active.imageRows == 1 && version.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag &&
        row.table.tag == version.tableTag && row.rowId == version.afterRowId && row.digest().value == version.afterDigest)
    val key = row.key()
    try { historyShapeV2(key.contentEquals(version.key)) } finally { key.fill(0) }
    if (row.table == RuntimeHistoryTableV2.AGGREGATE &&
        row.text("kind") == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND) {
        historyShapeV2(version.version == 1L && version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
            version.previousSequence == null && version.previousOrdinal == null && version.previousVersion == null &&
            version.beforeRowId == null && version.beforeDigest == null &&
            row.number("revision") == 1L && row.text("schema") == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA)
        active.receiptEvent = true
    }
    if (cold == null) business?.lineageImage(version, row)
    if (version.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag) active.imageEnded = true
    if (version.sequence == 1L) {
        historyShapeV2(version.version == 1L && version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag)
        if (row.table == RuntimeHistoryTableV2.BRANCH) {
            historyShapeV2(c1Branch == null); c1Branch = row.branch()
        } else historyShapeV2(row.table in RuntimeHistoryScanner.ORIGINAL_PROTECTED_TABLES)
    }
    if (row.table == RuntimeHistoryTableV2.BRANCH) {
        val branch = row.branch(); val header = requireNotNull(active.eventHeader)
        historyShapeV2(branch.epoch == header.commandEpoch && branch.sequence == header.commandSequence &&
            branch.journalHash == header.commandDigest.value && RuntimeHistoryCodecV2.roleCommitment(branch) == header.roleCommitment &&
            RuntimeHistoryCodecV2.recoveryCommitment(branch) == header.recoveryCommitment)
    }
}

internal fun RuntimeHistoryScanner.consumeThrottleImage(state: PersistentThrottleState) {
    val active = requireNotNull(lineage)
    historyShapeV2(active.row.tableTag == RuntimeHistoryTableV2.THROTTLE.tag && active.afterThrottle == null && active.capsuleEnded)
    active.afterThrottle = state
    active.throttleEvidence?.let { evidence ->
        historyShapeV2(active.row.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag &&
            active.previousThrottle == evidence.before(state.key) && state == evidence.after(state.key) &&
            state != active.previousThrottle && evidence.changed().any { it.key == state.key })
        if (active.authenticationImage == null) {
            if (active.employeeThrottleEvidence) employeeThrottleImages = addCount(employeeThrottleImages)
            else originalThrottleImages = addCount(originalThrottleImages)
        }
    }
}

internal fun RuntimeHistoryScanner.consumeLineageTip(tip: RuntimeHistoryRowTipRowV2) {
    try {
        val active = requireNotNull(lineage); val row = active.row
        active.requireVersionComplete()
        historyShapeV2(++active.tipRows == 1 && tip.tableTag == row.tableTag && tip.key.contentEquals(row.key) &&
            tip.version == row.version && tip.sequence == row.sequence && tip.ordinal == row.ordinal &&
            tip.targetRowId == row.afterRowId && tip.rowDigest == row.afterDigest &&
            (tip.tombstone == 1) == (row.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag))
        serialPublications.tip(row)
        tipCount = addCount(tipCount)
    } finally { tip.key.fill(0) }
}

internal fun RuntimeHistoryScanner.consumeLineageCurrent(row: RuntimeHistoryRowViewV2) {
    val active = requireNotNull(lineage); val tip = active.row
    historyShapeV2(active.tipRows == 1 && ++active.currentRows == 1 && row.table.tag == tip.tableTag &&
        row.rowId == tip.afterRowId && row.digest().value == tip.afterDigest)
    val key = row.key()
    try { historyShapeV2(key.contentEquals(tip.key)) } finally { key.fill(0) }
    liveTips[row.table.ordinal] = addCount(liveTips[row.table.ordinal])
}

internal fun RuntimeHistoryScanner.finishLineageEventChunks(table: RuntimeHistoryTableV2) {
    val active = requireNotNull(lineage)
    historyShapeV2(table == RuntimeHistoryTableV2.CHUNK && RuntimeHistoryTableV2.fromTag(active.row.tableTag).hasAuthenticationImages &&
        active.eventEnded && !active.capsuleEnded)
    val capsule = requireNotNull(active.capsule)
    val intent = capsule.finish()
    employees.lineageSourceCapsule(active.row, checkNotNull(active.eventHeader),
        checkNotNull(active.eventDigest), capsule, intent)
    policies.lineageSourceCapsule(active.row, capsule, intent)
    deviceAdmissions.lineageSourceCapsule(active.row, capsule, intent)
    val header = checkNotNull(active.eventHeader)
    val authentication = boundAuthentication(header, capsule, intent)?.takeIf {
        isOriginalAuthentication(it, header.sequence) || isEmployeeAuthentication(it, header.sequence)
    }
    val sessionRevocation = boundSessionRevocation(header, capsule, intent)
    val employeePolicyUpdate = boundEmployeePolicyUpdate(header, capsule, intent)
    val administrationCancellation = boundAdministrationCancellation(header, capsule, intent)
    val creationCancellation = boundEmployeeCreationCancellation(header, capsule, intent)
    val deviceRevocation = boundDeviceRevocation(header, capsule, intent)
    val additionalDeviceRevocation = boundAdditionalDeviceRevocation(header, capsule, intent)
    val approvalIssuance = boundApprovalIssuance(header, capsule, intent)
    val approvalRetirement = boundApprovalRetirement(header, capsule, intent)
    val approvedCommand = boundApprovedCommand(header, capsule, intent)
    val serialPublication = boundSerialPublicationRequest(header, capsule, intent)
    if (serialPublication != null) {
        val registered = serialPublications.evidence(header, requireNotNull(active.eventDigest), active.row)
        if (registered != null) historyShapeV2(registered == serialPublication)
    } else if (approvalRetirement != null) {
        val registered = approvals.retirementEvidence(header, requireNotNull(active.eventDigest), active.row)
        if (registered != null) historyShapeV2(registered == approvalRetirement)
    } else if (approvalIssuance != null) {
        val registered = approvals.issuanceEvidence(header, requireNotNull(active.eventDigest), active.row)
        if (registered != null) {
            historyShapeV2(registered == approvalIssuance)
            if (active.row.tableTag == RuntimeHistoryTableV2.THROTTLE.tag) {
                active.throttleEvidence = registered.throttle.takeIf {
                    isOriginalThrottle(it) || employees.matchesThrottle(it)
                }
                active.employeeThrottleEvidence = active.throttleEvidence?.let(employees::matchesThrottle) == true
            }
        }
    } else if (approvedCommand != null) {
        val registered = approvals.commandEvidence(header, requireNotNull(active.eventDigest), active.row)
        if (registered != null) historyShapeV2(registered == approvedCommand)
    } else if (additionalDeviceRevocation != null) {
        val expected = deviceAdmissions.withdrawalImage(active.row)
        if (expected != null) {
            historyShapeV2(expected == additionalDeviceRevocation.images.getOrNull(active.row.ordinal) &&
                (expected.table == RuntimeHistoryTableV2.ACCOUNT || expected.table == RuntimeHistoryTableV2.AUTH_EVENT))
            active.deviceRevocationImage = expected
            active.employeeDeviceRevocationImage = if (expected.table == RuntimeHistoryTableV2.ACCOUNT)
                expected.recordId != coordinates.firstActorId else deviceAdmissions.employeeWithdrawalAudit(active.row)
        }
    } else if (deviceRevocation != null) {
        val expected = deviceRevocationLineageImage(active, deviceRevocation)
        active.deviceRevocationImage = expected
        active.employeeDeviceRevocationImage = employees.matchesDeviceRevocationImage(deviceRevocation, expected)
    } else if (employeePolicyUpdate != null) {
        val registered = branchPolicyUpdateEvents[header.sequence]
        val expected = employeePolicyUpdate.images.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
        if (registered != null) {
            historyShapeV2(registered.header == header && registered.evidence == employeePolicyUpdate)
            val version = registered.versions.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
            val eventBytes = RuntimeHistoryCodecV2.encodeMutation(version)
            val lineageBytes = RuntimeHistoryCodecV2.encodeMutation(active.row)
            try { historyShapeV2(eventBytes.contentEquals(lineageBytes)) } finally { eventBytes.fill(0); lineageBytes.fill(0) }
        } else {
            historyShapeV2(RuntimeHistoryReadHold.NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED in holds)
        }
        requireEmployeePolicyUpdateMutation(active.row, employeePolicyUpdate, expected, active.row.ordinal)
    } else if (sessionRevocation != null) {
        val expected = sessionRevocation.images.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
        requireSessionRevocationMutation(active.row, expected, active.row.ordinal)
        sessionRevocation.retained?.let {
            requireAccountAdministrationPredecessor(active.row, it.command.expectedRevision, active.row.ordinal)
            if (active.row.ordinal == 0) historyShapeV2(active.previousAccountDigest == it.target.accountBeforeDigest)
        }
        sessionRevocation.disable?.let {
            requireAccountAdministrationPredecessor(active.row, it.command.expectedRevision, active.row.ordinal)
            if (active.row.ordinal == 0) historyShapeV2(active.previousAccountDigest == it.target.accountBeforeDigest)
        }
        sessionRevocation.credentialFreeDisable?.let {
            requireAccountAdministrationPredecessor(active.row, it.command.expectedRevision, active.row.ordinal)
            if (active.row.ordinal == 0) historyShapeV2(active.previousAccountDigest == it.target.accountBeforeDigest)
        }
        sessionRevocation.reactivation?.let {
            requireAccountAdministrationPredecessor(active.row, it.command.expectedRevision, active.row.ordinal)
            if (active.row.ordinal == 0) historyShapeV2(active.previousAccountDigest == it.target.accountBeforeDigest)
        }
        sessionRevocation.activation?.let {
            requireAccountAdministrationPredecessor(active.row, it.command.expectedRevision, active.row.ordinal)
            if (active.row.ordinal == 0) historyShapeV2(active.previousAccountDigest == it.target.accountBeforeDigest)
        }
        sessionRevocation.reset?.let {
            requireAccountAdministrationPredecessor(active.row, it.command.expectedRevision, active.row.ordinal)
            if (active.row.ordinal == 0) historyShapeV2(active.previousAccountDigest == it.target.accountBeforeDigest)
        }
        active.sessionRevocationImage = expected
        active.employeeSessionRevocationImage = sessionRevocation.self?.let(employees::matchesSessionRevocation)
            ?: sessionRevocation.retained?.let(employees::matchesRetainedSessionRevocationTarget)
            ?: sessionRevocation.reactivation?.let(employees::matchesAccountReactivationTarget)
            ?: sessionRevocation.disable?.let(employees::matchesAccountDisableTarget)
            ?: sessionRevocation.credentialFreeDisable?.let(employees::matchesCredentialFreeAccountDisableTarget)
            ?: sessionRevocation.activation?.let(employees::matchesAccountActivationTarget)
            ?: employees.matchesCredentialResetTarget(checkNotNull(sessionRevocation.reset))
    } else if (creationCancellation != null) {
        val expected = creationCancellation.images.single()
        requireAdministrationCancellationMutation(active.row, expected)
        active.employeeCreationCancellationImage = expected
        active.enrolledEmployeeCreationCancellationImage = employees.matchesEmployeeCreationCancellation(creationCancellation)
    } else if (administrationCancellation != null) {
        val expected = administrationCancellation.images.single()
        requireAdministrationCancellationMutation(active.row, expected)
        active.administrationCancellationImage = expected
        active.employeeAdministrationCancellationImage = employees.matchesAdministrationCancellation(administrationCancellation)
    } else if (authentication != null) {
        val expected = authentication.images.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
        val key = expected.key(scope)
        try { historyShapeV2(expected.tableTag == active.row.tableTag &&
            key.contentEquals(active.row.key) && active.row.mutationKind == expected.mutation.tag) }
        finally { key.fill(0) }
        active.authenticationImage = expected
        active.employeeAuthenticationImage = isEmployeeAuthentication(authentication, header.sequence)
        if (active.row.tableTag == RuntimeHistoryTableV2.THROTTLE.tag) {
            active.throttleEvidence = authentication.throttle?.takeIf {
                isOriginalAuthenticationThrottle(it, header.sequence) || isEmployeeAuthenticationThrottle(it, header.sequence)
            }
            active.employeeThrottleEvidence = active.throttleEvidence?.let {
                isEmployeeAuthenticationThrottle(it, header.sequence)
            } == true
        }
    } else if (active.row.tableTag == RuntimeHistoryTableV2.THROTTLE.tag) {
        active.throttleEvidence = boundThrottle(header, capsule, intent)?.takeIf {
            isOriginalAuthenticationThrottle(it, header.sequence) || isEmployeeAuthenticationThrottle(it, header.sequence)
        }
        active.employeeThrottleEvidence = active.throttleEvidence?.let {
            isEmployeeAuthenticationThrottle(it, header.sequence)
        } == true
    }
    if (header.purpose == RuntimeWritePurposeV2.ROLE_TRANSITION &&
        active.row.tableTag == RuntimeHistoryTableV2.AUTH_EVENT.tag) {
        historyShapeV2(active.lifecycleIntent == null)
        active.lifecycleIntent = intent
    }
    capsule.clear(); active.capsule = null; active.capsuleEnded = true
}

internal fun RuntimeHistoryScanner.consumeLineageImagePlaintext(
    expected: ExpectedPlaintext,
    bytes: ByteArray,
    value: Any,
) {
    val active = requireNotNull(lineage)
    if (expected.table == RuntimeHistoryTableV2.AUTH_EVENT &&
        active.eventHeader?.purpose == RuntimeWritePurposeV2.ROLE_TRANSITION) {
        val event = value as? LocalAuthEvent ?: runtimeHistoryMalformed()
        val audit = event.lifecycle
        val intent = active.lifecycleIntent ?: runtimeHistoryMalformed()
        val evidence = masterLifecycleEvidence[active.row.sequence] ?: runtimeHistoryMalformed()
        historyShapeV2(event.kind == LocalAuthEventKind.MASTER_LIFECYCLE &&
            evidence.matchesEvent(event) &&
            event.targetId == coordinates.installationId && event.operatorId != null &&
            event.sessionId != null && event.accountRevision != null && event.contentDigest != null &&
            audit != null && audit.installationId == event.targetId &&
            audit.deviceId != null && audit.sessionGeneration != null &&
            audit.admissionRevision != null && audit.issuerContextId != null &&
            audit.coordinatesDigest == lifecycleCoordinatesDigest(coordinates) &&
            audit.requestDigest == lifecycleRequestDigest(coordinates,
                LocalMasterLifecycleRequest(event.eventId, audit.action)) &&
            audit.requestDigest == event.contentDigest &&
            intent.purposeTag == RuntimeWritePurposeV2.ROLE_TRANSITION.tag &&
            intent.originalRequestId == event.eventId && intent.originalActorId == event.operatorId &&
            intent.originalRequestDigest == event.contentDigest && intent.originalOperationId == null &&
            intent.resources.isEmpty())
        historyShapeV2(masterLifecycleImages.add(active.row.sequence))
        active.lifecycleIntent = null
    }
    employees.lineageSourcePlaintext(active.row, expected.binding, bytes)
    policies.lineageSourcePlaintext(active.row, expected.binding, bytes, value)
    deviceAdmissions.lineageSourcePlaintext(active.row, expected.binding, bytes, value)
    approvals.lineageImage(requireNotNull(active.eventHeader), requireNotNull(active.eventDigest),
        active.row, expected.binding, bytes)
    serialPublications.lineageImage(requireNotNull(active.eventHeader), requireNotNull(active.eventDigest),
        active.row, expected.binding, bytes)
    when (value) {
        is ActivatedLocalPolicy -> {
            historyShapeV2(active.row.tableTag == RuntimeHistoryTableV2.POLICY.tag && active.afterPolicyDigest == null)
            active.afterPolicyDigest = sha256(bytes)
        }
        is LocalDeviceAdmission -> {
            historyShapeV2(active.row.tableTag == RuntimeHistoryTableV2.ADMISSION.tag && active.afterAdmissionDigest == null)
            active.afterAdmissionDigest = sha256(bytes)
        }
        is ProtectedLocalAccount -> {
            historyShapeV2(active.row.tableTag == RuntimeHistoryTableV2.ACCOUNT.tag && active.afterAccountDigest == null)
            active.afterAccountDigest = sha256(bytes)
        }
    }
    active.authenticationImage?.let { image ->
        historyShapeV2(image.matches(expected.binding) && image.plaintextDigest == sha256(bytes))
        if (active.employeeAuthenticationImage) employeeAuthenticationImages = addCount(employeeAuthenticationImages)
        else originalAuthenticationImages = addCount(originalAuthenticationImages)
    }
    branchPolicyUpdateEvents[active.row.sequence]?.let { registered ->
        val image = registered.evidence.images.getOrNull(active.row.ordinal) ?: runtimeHistoryMalformed()
        historyShapeV2(image.matches(expected.binding) && image.plaintextDigest == sha256(bytes))
        when (image.table) {
            RuntimeHistoryTableV2.POLICY -> historyShapeV2(active.previousPolicyDigest == registered.evidence.target.previousPolicyDigest)
            RuntimeHistoryTableV2.ACCOUNT -> historyShapeV2(active.previousAccountDigest == registered.evidence.target.accountBeforeDigest)
            RuntimeHistoryTableV2.AUTH_EVENT -> Unit
            else -> runtimeHistoryMalformed()
        }
        if (registered.targetOwner == RuntimeEmployeePolicyActivationTargetOwner.ENROLLED_EMPLOYEE) {
            employeeBranchPolicyUpdateImages = addCount(employeeBranchPolicyUpdateImages)
        } else {
            originalBranchPolicyUpdateImages = addCount(originalBranchPolicyUpdateImages)
        }
    }
    active.sessionRevocationImage?.let { image ->
        historyShapeV2(image.matches(expected.binding) && image.plaintextDigest == sha256(bytes))
        if (active.employeeSessionRevocationImage) employeeSessionRevocationImages = addCount(employeeSessionRevocationImages)
        else originalSessionRevocationImages = addCount(originalSessionRevocationImages)
    }
    active.employeeCreationCancellationImage?.let { image ->
        historyShapeV2(image.matches(expected.binding) && image.plaintextDigest == sha256(bytes))
        if (active.enrolledEmployeeCreationCancellationImage)
            employeeCreationCancellationImages = addCount(employeeCreationCancellationImages)
        else originalEmployeeCreationCancellationImages = addCount(originalEmployeeCreationCancellationImages)
    }
    active.administrationCancellationImage?.let { image ->
        historyShapeV2(image.matches(expected.binding) && image.plaintextDigest == sha256(bytes))
        if (active.employeeAdministrationCancellationImage)
            employeeAdministrationCancellationImages = addCount(employeeAdministrationCancellationImages)
        else originalAdministrationCancellationImages = addCount(originalAdministrationCancellationImages)
    }
    active.deviceRevocationImage?.let { image ->
        historyShapeV2(image.matches(expected.binding) && image.plaintextDigest == sha256(bytes))
        if (active.employeeDeviceRevocationImage)
            employeeDeviceRevocationImages = addCount(employeeDeviceRevocationImages)
        else originalDeviceRevocationImages = addCount(originalDeviceRevocationImages)
    }
    if (active.row.sequence == 1L) recordOriginalProtectedSeed(expected, bytes, value)
    if (value is PersistentThrottleState) consumeThrottleImage(value)
}

internal fun RuntimeHistoryScanner.consumeLineagePassRow(
    pass: NativeHistoryReadPassV2,
    row: RuntimeHistoryRowViewV2,
): Boolean {
    when (pass) {
        NativeHistoryReadPassV2.LINEAGE -> startLineage(row.version())
        NativeHistoryReadPassV2.LINEAGE_EVENT -> consumeLineageEvent(row.event())
        NativeHistoryReadPassV2.LINEAGE_EVENT_CHUNKS -> {
            val active = requireNotNull(lineage)
            historyShapeV2(active.eventEnded && !active.capsuleEnded &&
                RuntimeHistoryTableV2.fromTag(active.row.tableTag).hasAuthenticationImages)
            val chunk = row.chunk()
            try { requireNotNull(active.capsule).append(chunk) } finally { chunk.bytes.fill(0) }
        }
        NativeHistoryReadPassV2.LINEAGE_IMAGE -> consumeLineageImage(row)
        NativeHistoryReadPassV2.LINEAGE_TIP -> consumeLineageTip(row.tip())
        NativeHistoryReadPassV2.LINEAGE_CURRENT -> consumeLineageCurrent(row)
        else -> return false
    }
    return true
}

internal fun RuntimeHistoryScanner.lineageBoundary(
    pass: NativeHistoryReadPassV2,
    table: RuntimeHistoryTableV2,
): Boolean {
    when (pass) {
        NativeHistoryReadPassV2.LINEAGE_EVENT -> {
            val active = requireNotNull(lineage)
            historyShapeV2(table == RuntimeHistoryTableV2.EVENT && active.eventRows == 1 && !active.eventEnded)
            active.eventEnded = true
        }
        NativeHistoryReadPassV2.LINEAGE_EVENT_CHUNKS -> finishLineageEventChunks(table)
        NativeHistoryReadPassV2.LINEAGE_IMAGE -> {
            val active = requireNotNull(lineage)
            historyShapeV2(table.tag == active.row.tableTag && active.row.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag &&
                active.eventEnded && active.imageRows == 1 && !active.imageEnded)
            active.imageEnded = true
        }
        NativeHistoryReadPassV2.LINEAGE_CURRENT -> {
            val active = requireNotNull(lineage)
            historyShapeV2(table.tag == active.row.tableTag && active.tipRows == 1 && active.currentRows == 1 && !active.currentEnded)
            active.currentEnded = true
        }
        NativeHistoryReadPassV2.LINEAGE_TIP -> {
            val active = requireNotNull(lineage); active.requireVersionComplete()
            historyShapeV2(table == RuntimeHistoryTableV2.ROW_TIP && active.tipRows == 1 && !active.tipEnded)
            if (active.row.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) historyShapeV2(active.currentRows == 0 && !active.currentEnded)
            else historyShapeV2(active.currentRows == 1 && active.currentEnded)
            active.tipEnded = true
        }
        NativeHistoryReadPassV2.LINEAGE -> {
            val active = requireNotNull(lineage); active.requireVersionComplete()
            historyShapeV2(table.tag == active.row.tableTag && active.tipEnded && !active.keyClosed); active.keyClosed = true
            if (active.receiptEvent) {
                historyShapeV2(active.tipRows == 1 && active.currentRows == 1 && active.currentEnded)
                immutableReceiptEvents = addCount(immutableReceiptEvents)
            }
        }
        else -> return false
    }
    return true
}

internal fun compareBytes(left: ByteArray, right: ByteArray): Int {
    for (at in 0 until minOf(left.size, right.size)) {
        val difference = (left[at].toInt() and 255) - (right[at].toInt() and 255)
        if (difference != 0) return difference
    }
    return left.size.compareTo(right.size)
}
