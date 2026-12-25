package com.ukkera.pos.database

import com.ukkera.pos.security.*

/** Exact current account siblings; their present grants never re-authorize past events. */
internal class AccountRelations(
    private val scanner: RuntimeHistoryScanner,
    account: ProtectedLocalAccount,
) {
    private val state = account.state
    private var stage = 0
    private var policies = 0
    private var configurations = 0
    private var accountThrottles = 0
    private var previousDimension: String? = null

    fun policy(value: ActivatedLocalPolicy) {
        historyShapeV2(stage == 0 && ++policies == 1 && value.scope == state.scope && value.actorId == state.actorId)
        scanner.policyRelationCount = scanner.addCount(scanner.policyRelationCount)
    }

    fun configuration(value: LocalAuthConfiguration) {
        historyShapeV2(stage == 1 && ++configurations == 1 && value.scope == state.scope && value.actorId == state.actorId)
        scanner.configurationRelationCount = scanner.addCount(scanner.configurationRelationCount)
    }

    fun throttle(value: PersistentThrottleState) {
        historyShapeV2(stage == 2 && value.key.scope == state.scope && value.key.actorId == state.actorId)
        val dimension = when (val d = value.key.dimension) {
            ThrottleDimension.Account -> { historyShapeV2(++accountThrottles == 1); "account" }
            is ThrottleDimension.Device -> "device:${d.deviceId.value}"
        }
        previousDimension?.let { historyShapeV2(it < dimension) }; previousDimension = dimension
        scanner.throttleRelationCount = scanner.addCount(scanner.throttleRelationCount)
    }

    fun end(pass: NativeHistoryReadPassV2) {
        when (pass) {
            NativeHistoryReadPassV2.ACCOUNT_POLICY -> historyShapeV2(stage == 0 && policies == 1)
            NativeHistoryReadPassV2.ACCOUNT_CONFIGURATION -> historyShapeV2(stage == 1 && configurations == 1)
            NativeHistoryReadPassV2.ACCOUNT_THROTTLES -> historyShapeV2(stage == 2 && accountThrottles == 1)
            else -> historyShapeV2(false)
        }
        stage++
    }

    fun finish() { historyShapeV2(stage == 3) }
}

/** Fixed exhaustive candidates are native-owned; only exact decoded identities count. */
internal class AccessRelations(
    private val scanner: RuntimeHistoryScanner,
    private val access: LocalAccessIssuance,
) {
    private var stage = 0
    private var refresh: LocalRefreshIssuance? = null
    private var archive: LocalSessionArchive? = null
    private var refreshes = 0
    private var archives = 0
    private var accountCandidates = 0L
    private var admissionCandidates = 0L
    private var configurationCandidates = 0L
    private var accounts = 0
    private var admissions = 0
    private var configurations = 0
    private var currentSessions = 0

    fun refresh(value: LocalRefreshIssuance) {
        historyShapeV2(stage == 0 && ++refreshes == 1)
        historyShapeV2(value.scope == access.scope && value.actorId == access.actorId && value.sessionId == access.sessionId &&
            value.deviceId == access.deviceId && value.generation == access.generation &&
            value.credentialRevisionAtIssue == access.credentialRevisionAtIssue && value.admissionRevisionAtIssue == access.admissionRevisionAtIssue &&
            value.issuerContextId == access.issuerContextId && value.issuedAt == access.issuedAt &&
            access.expiresAtElapsedMillis <= value.expiresAtElapsedMillis)
        if (value.originalSessionId == value.sessionId) historyShapeV2(value.workStartedAt == value.issuedAt)
        refresh = value; scanner.refreshRelationCount = scanner.addCount(scanner.refreshRelationCount)
    }

    fun archive(value: LocalSessionArchive) {
        historyShapeV2(stage == 1 && ++archives == 1)
        requireSameSession(access, value.session)
        historyShapeV2(value.session.status == SessionStatus.REVOKED)
        if (value.archivedAt.bootId == access.issuedAt.bootId)
            historyShapeV2(value.archivedAt.elapsedMillis >= access.issuedAt.elapsedMillis)
        archive = value
    }

    fun account(value: ProtectedLocalAccount) {
        val state = value.state
        historyShapeV2(stage == 2 && state.scope == scanner.scope)
        accountCandidates = scanner.addCount(accountCandidates)
        if (state.actorId != access.actorId) return
        historyShapeV2(++accounts == 1 && state.generation.value >= access.generation.value &&
            value.credentialRevision.value >= access.credentialRevisionAtIssue.value)
        state.sessions.singleOrNull { it.sessionId == access.sessionId }?.let { session ->
            requireSameSession(access, session); historyShapeV2(++currentSessions == 1)
        }
        // Disabled/revoked/expired historical issuances remain evidence. No current-time
        // eligibility predicate, credential verifier or permissive login check is invoked.
    }

    fun admission(value: LocalDeviceAdmission) {
        historyShapeV2(stage == 3 && value.scope == scanner.scope)
        admissionCandidates = scanner.addCount(admissionCandidates)
        if (value.deviceId != access.deviceId) return
        historyShapeV2(++admissions == 1 && value.revision.value >= access.admissionRevisionAtIssue.value)
    }

    fun configuration(value: LocalAuthConfiguration) {
        historyShapeV2(stage == 4 && value.scope == scanner.scope)
        configurationCandidates = scanner.addCount(configurationCandidates)
        if (value.actorId != access.actorId) return
        historyShapeV2(++configurations == 1 && value.revision.value >= requireNotNull(refresh).configurationRevisionAtIssue.value)
    }

    fun end(pass: NativeHistoryReadPassV2) {
        when (pass) {
            NativeHistoryReadPassV2.ACCESS_REFRESH -> historyShapeV2(stage == 0 && refreshes == 1)
            NativeHistoryReadPassV2.ACCESS_ARCHIVE -> historyShapeV2(stage == 1 && archives in 0..1)
            NativeHistoryReadPassV2.ACCESS_ACCOUNTS -> historyShapeV2(stage == 2 && accounts == 1 && accountCandidates == scanner.count(RuntimeHistoryTableV2.ACCOUNT))
            NativeHistoryReadPassV2.ACCESS_ADMISSIONS -> historyShapeV2(stage == 3 && admissions == 1 && admissionCandidates == scanner.count(RuntimeHistoryTableV2.ADMISSION))
            NativeHistoryReadPassV2.ACCESS_CONFIGURATIONS -> historyShapeV2(stage == 4 && configurations == 1 && configurationCandidates == scanner.count(RuntimeHistoryTableV2.CONFIGURATION))
            else -> historyShapeV2(false)
        }
        stage++
    }

    fun finish() {
        historyShapeV2(stage == 5 && currentSessions + archives == 1 && (archive != null) == (archives == 1))
        if (currentSessions == 1) scanner.matchedCurrentSessionCount = scanner.addCount(scanner.matchedCurrentSessionCount)
        if (archives == 1) scanner.matchedAccessArchiveCount = scanner.addCount(scanner.matchedAccessArchiveCount)
    }
}

internal fun requireSameSession(access: LocalAccessIssuance, session: LocalSessionRecord) {
    historyShapeV2(session.scope == access.scope && session.actorId == access.actorId && session.sessionId == access.sessionId &&
        session.deviceId == access.deviceId && session.generation == access.generation &&
        session.authenticationPurpose == access.authenticationPurpose)
}

internal class ArchiveRelations(private val archive: LocalSessionArchive) {
    private var accesses = 0
    private var ended = false

    fun access(value: LocalAccessIssuance) {
        historyShapeV2(!ended && ++accesses == 1)
        requireSameSession(value, archive.session)
        if (archive.archivedAt.bootId == value.issuedAt.bootId)
            historyShapeV2(archive.archivedAt.elapsedMillis >= value.issuedAt.elapsedMillis)
    }

    fun end() { historyShapeV2(!ended && accesses == 1); ended = true }
    fun finish() { historyShapeV2(ended && accesses == 1) }
}

internal class ApprovalRelations(
    private val scanner: RuntimeHistoryScanner,
    private val approval: ProtectedLocalActionApproval,
) {
    private var candidates = 0L
    private var matched = 0
    private var ended = false

    fun operation(row: OperationRow) {
        historyShapeV2(!ended && row.scope == scanner.scopeKey)
        candidates = scanner.addCount(candidates)
        scanner.approvals.retirementOperation(approval.record.approvalId, row)
        val record = approval.record
        val consumed = record.consumedByOperationId ?: return // An unrelated row grants nothing.
        if (row.operationId != consumed.value) return
        val binding = requireNotNull(record.requirement.binding)
        historyShapeV2(++matched == 1 && binding.operationId == consumed && row.actorId == record.requestorId.value &&
            row.authenticationId == approval.requestorSessionId.value && row.policyRevision == record.requestorPolicyRevision.value &&
            row.digest == binding.payloadDigest.value && row.outcome == "committed" && approval.hasApproverIncarnation)
        // Current row linkage alone grants nothing. The separate approval original
        // owner must also close both humans, exact issuance/use and native images.
    }

    fun end() {
        historyShapeV2(!ended && candidates == scanner.count(RuntimeHistoryTableV2.OPERATION))
        historyShapeV2(matched == if (approval.record.consumedByOperationId == null) 0 else 1)
        ended = true
    }

    fun finish() {
        historyShapeV2(ended)
        if (!scanner.approvals.relation(approval))
            scanner.holds += RuntimeHistoryReadHold.NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED
    }
}

internal fun RuntimeHistoryScanner.consumeProtectedRelation(pass: NativeHistoryReadPassV2, value: Any) {
    when (pass) {
        NativeHistoryReadPassV2.CENSUS, NativeHistoryReadPassV2.LINEAGE_IMAGE, NativeHistoryReadPassV2.LINEAGE_CURRENT -> Unit
        NativeHistoryReadPassV2.EVENT_MUTATIONS -> historyShapeV2(
            session.hasChronologicalProtectedSeedTraversal ||
                session.hasChronologicalAccountImageTraversal && value is ProtectedLocalAccount)
        NativeHistoryReadPassV2.ACCOUNT_RELATIONS -> {
            historyShapeV2(accountRelations == null)
            accountRelations = AccountRelations(this, value as? ProtectedLocalAccount ?: runtimeHistoryMalformed())
            accountRelationCount = addCount(accountRelationCount)
        }
        NativeHistoryReadPassV2.ACCOUNT_POLICY -> requireNotNull(accountRelations).policy(value as? ActivatedLocalPolicy ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ACCOUNT_CONFIGURATION -> requireNotNull(accountRelations).configuration(value as? LocalAuthConfiguration ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ACCOUNT_THROTTLES -> requireNotNull(accountRelations).throttle(value as? PersistentThrottleState ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ACCESS_RELATIONS -> {
            historyShapeV2(accessRelations == null)
            accessRelations = AccessRelations(this, value as? LocalAccessIssuance ?: runtimeHistoryMalformed())
            accessRelationCount = addCount(accessRelationCount)
        }
        NativeHistoryReadPassV2.ACCESS_REFRESH -> requireNotNull(accessRelations).refresh(value as? LocalRefreshIssuance ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ACCESS_ARCHIVE -> requireNotNull(accessRelations).archive(value as? LocalSessionArchive ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ACCESS_ACCOUNTS -> requireNotNull(accessRelations).account(value as? ProtectedLocalAccount ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ACCESS_ADMISSIONS -> requireNotNull(accessRelations).admission(value as? LocalDeviceAdmission ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ACCESS_CONFIGURATIONS -> requireNotNull(accessRelations).configuration(value as? LocalAuthConfiguration ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.ARCHIVE_RELATIONS -> {
            historyShapeV2(archiveRelations == null)
            archiveRelations = ArchiveRelations(value as? LocalSessionArchive ?: runtimeHistoryMalformed())
            archiveRelationCount = addCount(archiveRelationCount)
        }
        NativeHistoryReadPassV2.ARCHIVE_ACCESS -> requireNotNull(archiveRelations).access(value as? LocalAccessIssuance ?: runtimeHistoryMalformed())
        NativeHistoryReadPassV2.APPROVAL_RELATIONS -> {
            historyShapeV2(approvalRelations == null)
            approvalRelations = ApprovalRelations(this, value as? ProtectedLocalActionApproval ?: runtimeHistoryMalformed())
            approvalRelationCount = addCount(approvalRelationCount)
        }
        else -> historyShapeV2(false)
    }
}

internal fun RuntimeHistoryScanner.consumeApprovalOperation(row: OperationRow) {
    try { requireNotNull(approvalRelations).operation(row) } finally { row.result.fill(0) }
}

internal fun RuntimeHistoryScanner.protectedRelationBoundary(
    pass: NativeHistoryReadPassV2,
    table: RuntimeHistoryTableV2,
): Boolean {
    when (pass) {
        NativeHistoryReadPassV2.ACCOUNT_POLICY, NativeHistoryReadPassV2.ACCOUNT_CONFIGURATION, NativeHistoryReadPassV2.ACCOUNT_THROTTLES -> {
            val expected = when (pass) {
                NativeHistoryReadPassV2.ACCOUNT_POLICY -> RuntimeHistoryTableV2.POLICY
                NativeHistoryReadPassV2.ACCOUNT_CONFIGURATION -> RuntimeHistoryTableV2.CONFIGURATION
                else -> RuntimeHistoryTableV2.THROTTLE
            }
            historyShapeV2(table == expected); requireNotNull(accountRelations).end(pass)
        }
        NativeHistoryReadPassV2.ACCOUNT_RELATIONS -> { historyShapeV2(table == RuntimeHistoryTableV2.ACCOUNT); requireNotNull(accountRelations).finish(); accountRelations = null }
        NativeHistoryReadPassV2.ACCESS_REFRESH, NativeHistoryReadPassV2.ACCESS_ARCHIVE, NativeHistoryReadPassV2.ACCESS_ACCOUNTS,
        NativeHistoryReadPassV2.ACCESS_ADMISSIONS, NativeHistoryReadPassV2.ACCESS_CONFIGURATIONS -> {
            val expected = when (pass) {
                NativeHistoryReadPassV2.ACCESS_REFRESH -> RuntimeHistoryTableV2.REFRESH
                NativeHistoryReadPassV2.ACCESS_ARCHIVE -> RuntimeHistoryTableV2.ARCHIVE
                NativeHistoryReadPassV2.ACCESS_ACCOUNTS -> RuntimeHistoryTableV2.ACCOUNT
                NativeHistoryReadPassV2.ACCESS_ADMISSIONS -> RuntimeHistoryTableV2.ADMISSION
                else -> RuntimeHistoryTableV2.CONFIGURATION
            }
            historyShapeV2(table == expected); requireNotNull(accessRelations).end(pass)
        }
        NativeHistoryReadPassV2.ACCESS_RELATIONS -> { historyShapeV2(table == RuntimeHistoryTableV2.ACCESS); requireNotNull(accessRelations).finish(); accessRelations = null }
        NativeHistoryReadPassV2.ARCHIVE_ACCESS -> { historyShapeV2(table == RuntimeHistoryTableV2.ACCESS); requireNotNull(archiveRelations).end() }
        NativeHistoryReadPassV2.ARCHIVE_RELATIONS -> { historyShapeV2(table == RuntimeHistoryTableV2.ARCHIVE); requireNotNull(archiveRelations).finish(); archiveRelations = null }
        NativeHistoryReadPassV2.APPROVAL_OPERATIONS -> { historyShapeV2(table == RuntimeHistoryTableV2.OPERATION); requireNotNull(approvalRelations).end() }
        NativeHistoryReadPassV2.APPROVAL_RELATIONS -> { historyShapeV2(table == RuntimeHistoryTableV2.APPROVAL); requireNotNull(approvalRelations).finish(); approvalRelations = null }
        else -> return false
    }
    return true
}
