package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentView
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollments
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeeEnrollmentPhase
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.types.DomainId

/**
 * Owns all employee enrollment ceremonies, original inspection, and employee intent-journal
 * connection transitions for [LocalSetupCoordinator].
 */
internal class SetupEmployeeEnrollmentCoordinator(private val host: SetupCoordinatorHost) {

    fun openEmployeeEnrollment() {
        host.start(LocalSetupWork.READING_EMPLOYEE_ENROLLMENT, SetupCoordinatorConstants.EMPLOYEE_OPEN_PHASES) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            setupOperation {
                val originals = employeeOriginals(client) ?: return@setupOperation
                val records = employeeRecords(target)
                val pending = records.singleOrNull { !it.complete }
                val mayBegin = pending == null && originals.all { original ->
                    original.phase in setOf(LocalEmployeeEnrollmentPhase.CONSUMED, LocalEmployeeEnrollmentPhase.REJECTED) &&
                        records.any { it.identity.requestId == original.originalRequestId && it.complete }
                }
                host.change {
                    it.copy(
                        phase = LocalSetupPhase.EMPLOYEE_ENROLLMENT,
                        employeeEnrollments = LocalSetupEmployeeEnrollments(originals, mayBegin),
                        employeeEnrollment = null,
                        problem = null,
                    )
                }
                if (pending != null) inspectEmployeeOriginal(target, client, pending.identity.requestId, originals)
            }
        }
    }

    fun closeEmployeeEnrollment() {
        host.start(LocalSetupWork.READING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            setupOperation {
                // Return to local setup without discarding any persisted original intent on disk.
                target.employeeIdentity = null
                target.employeeAction = null
                target.employeeConnection = null
                target.employeeJournalOpenedRequestId = null
                host.change {
                    it.copy(
                        phase = LocalSetupPhase.INSTALLATION_RETAINED,
                        employeeEnrollments = null,
                        employeeEnrollment = null,
                        problem = null,
                    )
                }
            }
        }
    }

    fun beginEmployeeEnrollment() {
        host.start(LocalSetupWork.RETAINING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            requireOriginal(host.view.employeeEnrollments?.newDefinitionAvailable == true && host.view.employeeEnrollment == null)
            setupOperation {
                val originals = employeeOriginals(client) ?: return@setupOperation
                val records = employeeRecords(target)
                requireOriginal(
                    records.none { !it.complete } && originals.all { original ->
                        original.phase in setOf(LocalEmployeeEnrollmentPhase.CONSUMED, LocalEmployeeEnrollmentPhase.REJECTED) &&
                            records.any { it.identity.requestId == original.originalRequestId && it.complete }
                    },
                )
                val material = target.context.materialAtOpen.coordinates
                val identity = LocalEmployeeSetupIntents.Identity(
                    material.installationId, material.scope, material.deviceId, DomainId.random(), DomainId.random(),
                )
                requireOriginal(identity.actorId != material.firstActorId)
                target.employeeIdentity = identity
                target.employeeAction = null
                target.employeeConnection = null
                target.employeeJournalOpenedRequestId = null
                val admittedDevices = client.currentAdmittedDeviceIds()?.takeIf { identity.deviceId in it }
                    ?: setOf(identity.deviceId)
                // Publish the original IDs before the first exclusive write. Unknown writes keep
                // those same IDs visible for inspection, never another fresh allocation.
                host.change {
                    it.copy(
                        employeeEnrollments = LocalSetupEmployeeEnrollments(originals, false),
                        employeeEnrollment = employeeView(
                            identity,
                            LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                            admittedDeviceIds = admittedDevices,
                        ),
                    )
                }
                host.employeeSetupIntents.begin(identity)
                host.change {
                    it.copy(
                        employeeEnrollment = employeeView(
                            identity,
                            LocalSetupEmployeeEnrollmentStage.DEFINITION,
                            admittedDeviceIds = admittedDevices,
                        ),
                        problem = null,
                    )
                }
            }
        }
    }

    fun inspectEmployeeEnrollment(originalRequestId: DomainId) {
        host.start(LocalSetupWork.READING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            setupOperation { inspectEmployeeOriginal(target, client, originalRequestId) }
        }
    }

    fun prepareEmployeeEnrollment(account: LocalAccountProvisioning) {
        host.start(LocalSetupWork.REVIEWING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            val identity = requireNotNull(target.employeeIdentity)
            val expectedDevices = host.view.employeeEnrollment?.admittedDeviceIds.orEmpty()
            requireOriginal(
                host.view.employeeEnrollment?.stage == LocalSetupEmployeeEnrollmentStage.DEFINITION &&
                    account.actorId == identity.actorId && account.policy.scope == identity.scope &&
                    identity.deviceId in expectedDevices && account.admittedDeviceIds == expectedDevices,
            )
            setupOperation {
                val original = host.employeeSetupIntents.readOriginal(identity)
                requireOriginal(!original.preparing && original.actionId == null && !original.complete)
                // Read-only duplicate-username check (existing Room accounts + active PENDING self-registrations)
                // BEFORE writing irreversible `markPreparing(identity)` so entering an existing or pending
                // username keeps the Add Employee form open & editable with a clear localized error instead of
                // stranding `employeeSetupIntents` in ORIGINAL_UNRESOLVED.
                val pendingDuplicate = withSetupLock(host.gate) {
                    host.selfRegistration.hasPendingLoginLocked(account.login.value)
                }
                if (pendingDuplicate || client.isEmployeeLoginTaken(account.login) == true) {
                    PosDiag.info(
                        component = "setup.coordinator",
                        event = "prepare_employee_username_taken",
                        fields = mapOf(
                            "requestId" to identity.requestId.value,
                            "source" to if (pendingDuplicate) "pending_self_reg" else "master_db",
                        ),
                    )
                    host.change { it.copy(problem = LocalSetupProblem.USERNAME_ALREADY_EXISTS) }
                    return@setupOperation
                }
                host.employeeSetupIntents.markPreparing(identity) // BEFORE native prepare can allocate/admit anything.
                host.change {
                    it.copy(
                        employeeEnrollment = employeeView(
                            identity,
                            LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                            admittedDeviceIds = account.admittedDeviceIds,
                        ),
                    )
                }
                when (val result = client.prepareEmployeeEnrollment(identity.requestId, account)) {
                    is LocalCompanyAuthorityResult.Value -> {
                        val action = result.value
                        host.employeeSetupIntents.retainNativeOriginal(identity, action)
                        target.employeeAction = action
                        presentEmployeeReview(identity, action)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(result)
                }
            }
        }
    }

    fun approveEmployeeEnrollment(
        reviewId: DomainId,
        headSecret: CharArray,
        managerAuthGate: SetupManagerAuthGate? = null,
    ) {
        var handedToOperation = false
        try {
            host.start(LocalSetupWork.APPROVING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
                val target = requireEmployeeTarget()
                val client = requireNotNull(target.localClient)
                val identity = requireNotNull(target.employeeIdentity)
                val review = requireNotNull(host.view.employeeEnrollment)
                val action = requireNotNull(target.employeeAction)
                requireOriginal(
                    review.reviewId == reviewId && review.stage == LocalSetupEmployeeEnrollmentStage.REVIEW &&
                        review.requested === action.requested && review.originalActionId == action.originalActionId,
                )
                require(headSecret.size in 12..256)
                val head = headSecret.copyOf()
                try {
                    setupOperation(clear = { head.fill('\u0000'); managerAuthGate?.clear() }) {
                        if (managerAuthGate != null && !managerAuthGate.verify()) return@setupOperation
                        val record = host.employeeSetupIntents.readOriginal(identity)
                        requireOriginal(
                            record.actionId == action.originalActionId &&
                                record.definitionDigest == action.requested.definitionDigest.value &&
                                !record.passwordAttempted && !record.complete,
                        )
                        host.employeeSetupIntents.markHeadAttempt(identity)
                        host.change { it.copy(employeeEnrollment = review.copy(stage = LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED)) }
                        when (val result = client.approveEmployeeEnrollment(action, action.headLogin, head)) {
                            is LocalCompanyAuthorityResult.Value ->
                                presentEmployeeConnection(target, result.value, LocalEmployeeEnrollmentPhase.APPROVED)
                            is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(result)
                        }
                    }.also { handedToOperation = true }
                } catch (failure: Throwable) { head.fill('\u0000'); throw failure }
            }
        } finally {
            headSecret.fill('\u0000')
            if (!handedToOperation) managerAuthGate?.clear()
        }
    }

    fun enrollApprovedEmployee(reviewId: DomainId, employeePassword: CharArray) {
        try {
            host.start(LocalSetupWork.ENROLLING_EMPLOYEE_ACCOUNT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
                val target = requireEmployeeTarget()
                val client = requireNotNull(target.localClient)
                val identity = requireNotNull(target.employeeIdentity)
                val review = requireNotNull(host.view.employeeEnrollment)
                val connection = requireNotNull(target.employeeConnection)
                requireOriginal(
                    review.reviewId == reviewId && review.stage == LocalSetupEmployeeEnrollmentStage.APPROVED &&
                        host.services.ownsEmployeeConnection(connection) && connection.originalRequestId == identity.requestId &&
                        connection.requested === review.requested,
                )
                require(employeePassword.size in 4..256)
                val password = employeePassword.copyOf()
                try {
                    setupOperation(clear = { password.fill('\u0000') }) {
                        val record = host.employeeSetupIntents.readOriginal(identity)
                        requireOriginal(!record.passwordAttempted && !record.complete)
                        host.employeeSetupIntents.markPasswordAttempt(identity) // BEFORE the real gateway's encrypted original dispatch.
                        host.change { it.copy(employeeEnrollment = review.copy(stage = LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED)) }
                        presentEmployeeAccountResult(target, client.enrollApprovedEmployee(identity.requestId, password))
                    }
                } catch (failure: Throwable) { password.fill('\u0000'); throw failure }
            }
        } finally { employeePassword.fill('\u0000') }
    }

    fun enrollEmployeeIntentJournal(reviewId: DomainId): Unit =
        connectEmployeeJournal(reviewId, NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE)

    fun reopenEmployeeIntentJournal(reviewId: DomainId): Unit =
        connectEmployeeJournal(reviewId, NativeEmployeeClientJournalAction.REOPEN_EXISTING)

    fun recoverEmployeeIntentJournalWrites(reviewId: DomainId): Unit =
        connectEmployeeJournal(reviewId, NativeEmployeeClientJournalAction.RECOVER_PENDING_WRITES)

    private fun connectEmployeeJournal(reviewId: DomainId, action: NativeEmployeeClientJournalAction) {
        host.start(LocalSetupWork.CONNECTING_EMPLOYEE_INTENT_JOURNAL, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val client = requireNotNull(target.localClient)
            val identity = requireNotNull(target.employeeIdentity)
            val review = requireNotNull(host.view.employeeEnrollment)
            requireOriginal(
                review.reviewId == reviewId && review.stage in setOf(
                    LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED,
                    LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED,
                ),
            )
            requireOriginal(host.services.ownsEmployeeConnection(requireNotNull(target.employeeConnection)))
            setupOperation {
                val record = host.employeeSetupIntents.readOriginal(identity)
                if (action == NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE) {
                    requireOriginal(!record.journalAttempted && !record.complete && review.firstJournalEnrollmentAvailable)
                }
                host.employeeSetupIntents.markJournalAttempt(identity)
                host.change {
                    it.copy(
                        employeeEnrollment = review.copy(
                            stage = LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED,
                            firstJournalEnrollmentAvailable = false,
                        ),
                    )
                }
                // Native consumed-child custody and its exact journal allocation are acquired
                // here. A UI UUID, success flag or account directory cannot construct them.
                if (client.acquireEmployeeIntentJournal(identity.requestId, action) && host.continueWork() && client.isCurrent()) {
                    target.employeeJournalOpenedRequestId = identity.requestId
                    host.change {
                        it.copy(
                            employeeEnrollment = review.copy(
                                stage = LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED,
                                firstJournalEnrollmentAvailable = false,
                            ),
                            problem = null,
                        )
                    }
                } else host.change { it.copy(problem = LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE) }
            }
        }
    }

    fun finishEmployeeEnrollment(reviewId: DomainId) {
        host.start(LocalSetupWork.RETAINING_EMPLOYEE_ENROLLMENT, setOf(LocalSetupPhase.EMPLOYEE_ENROLLMENT)) {
            val target = requireEmployeeTarget()
            val identity = requireNotNull(target.employeeIdentity)
            val review = requireNotNull(host.view.employeeEnrollment)
            requireOriginal(
                review.reviewId == reviewId && review.stage in setOf(
                    LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED,
                    LocalSetupEmployeeEnrollmentStage.REJECTED,
                ),
            )
            val client = requireNotNull(target.localClient)
            setupOperation {
                if (review.stage == LocalSetupEmployeeEnrollmentStage.REJECTED) {
                    val originals = employeeOriginals(client) ?: return@setupOperation
                    requireOriginal(
                        originals.singleOrNull { it.originalRequestId == identity.requestId }?.let { original ->
                            original.originalActionId == review.originalActionId && original.actorId == identity.actorId &&
                                original.phase == LocalEmployeeEnrollmentPhase.REJECTED
                        } == true,
                    )
                    host.employeeSetupIntents.markRejectedComplete(identity)
                } else {
                    requireOriginal(target.employeeJournalOpenedRequestId == identity.requestId && client.isCurrent())
                    host.employeeSetupIntents.markComplete(identity) // Actual positive journal acquisition, never receipt-as-login.
                }
                target.employeeIdentity = null
                target.employeeAction = null
                target.employeeConnection = null
                target.employeeJournalOpenedRequestId = null
                host.change {
                    it.copy(
                        phase = LocalSetupPhase.INSTALLATION_RETAINED,
                        employeeEnrollment = null,
                        employeeEnrollments = null,
                        problem = null,
                    )
                }
            }
        }
    }

    fun requireEmployeeTarget(): Target = host.ownership.requireTarget().also { target ->
        requireOriginal(
            target.localClient?.isCurrent() == true && host.view.localClientConnected &&
                target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL,
        )
    }

    private fun employeeRecords(target: Target): List<LocalEmployeeSetupIntents.Record> {
        val coordinates = target.context.materialAtOpen.coordinates
        return host.employeeSetupIntents.records(coordinates.installationId, coordinates.scope, coordinates.deviceId)
    }

    private suspend fun employeeOriginals(client: LocalSetupClient): List<LocalEmployeeEnrollmentReference>? =
        when (val read = client.retainedEmployeeEnrollments()) {
            is LocalCompanyAuthorityResult.Value -> read.value
            is LocalCompanyAuthorityResult.Unavailable -> { employeeAuthorityFailure(read); null }
        }

    private suspend fun inspectEmployeeOriginal(
        target: Target,
        client: LocalSetupClient,
        requestId: DomainId,
        suppliedOriginals: List<LocalEmployeeEnrollmentReference>? = null,
    ) {
        target.employeeJournalOpenedRequestId = null
        val originals = suppliedOriginals ?: employeeOriginals(client) ?: return
        val reference = originals.singleOrNull { it.originalRequestId == requestId }
        val record = employeeRecords(target).singleOrNull { it.identity.requestId == requestId }
        if (reference == null) {
            val existing = requireNotNull(record)
            target.employeeIdentity = existing.identity
            target.employeeAction = null
            target.employeeConnection = null
            val admittedDevices = client.currentAdmittedDeviceIds()?.takeIf { existing.identity.deviceId in it }
                ?: setOf(existing.identity.deviceId)
            host.change {
                it.copy(
                    employeeEnrollment = employeeView(
                        existing.identity,
                        if (!existing.preparing && existing.actionId == null) LocalSetupEmployeeEnrollmentStage.DEFINITION
                        else LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                        existing.actionId,
                        admittedDeviceIds = admittedDevices,
                    ),
                    problem = if (existing.preparing) LocalSetupProblem.STATE_UNCERTAIN else null,
                )
            }
            return // Absence never permits automatic re-prepare of a previously attempted original.
        }
        record?.let {
            requireOriginal(it.identity.actorId == reference.actorId && (it.actionId == null || it.actionId == reference.originalActionId))
        }
        when (reference.phase) {
            LocalEmployeeEnrollmentPhase.PREPARED -> when (val reviewed = client.reviewEmployeeEnrollment(reference.originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> {
                    val action = reviewed.value
                    val coordinates = target.context.materialAtOpen.coordinates
                    val identity = record?.identity ?: LocalEmployeeSetupIntents.Identity(
                        coordinates.installationId, coordinates.scope, coordinates.deviceId,
                        reference.originalRequestId, reference.actorId,
                    )
                    requireOriginal(action.originalActionId == reference.originalActionId && action.requested.request.requestId == requestId)
                    host.employeeSetupIntents.retainNativeOriginal(identity, action)
                    target.employeeIdentity = identity
                    target.employeeAction = action
                    target.employeeConnection = null
                    presentEmployeeReview(identity, action)
                }
                is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(reviewed)
            }
            LocalEmployeeEnrollmentPhase.SIGNING_INTENT -> {
                val identity = requireNotNull(record).identity
                target.employeeIdentity = identity
                target.employeeAction = null
                target.employeeConnection = null
                host.change {
                    it.copy(
                        employeeEnrollment = employeeView(
                            identity,
                            LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED,
                            reference.originalActionId,
                            reference.phase,
                        ),
                        problem = LocalSetupProblem.STATE_UNCERTAIN,
                    )
                }
            }
            LocalEmployeeEnrollmentPhase.APPROVED -> when (val recovered = client.recoverEmployeeEnrollmentApproval(reference.originalActionId)) {
                is LocalCompanyAuthorityResult.Value -> {
                    val existing = requireNotNull(record) // UI state alone never recreates the native original.
                    target.employeeIdentity = existing.identity
                    presentEmployeeConnection(target, recovered.value, reference.phase)
                    if (existing.passwordAttempted) presentEmployeeAccountResult(target, client.lookupEmployeeEnrollment(requestId))
                }
                is LocalCompanyAuthorityResult.Unavailable -> employeeAuthorityFailure(recovered)
            }
            LocalEmployeeEnrollmentPhase.DISPATCH_INTENT, LocalEmployeeEnrollmentPhase.CONSUMPTION_INTENT,
            LocalEmployeeEnrollmentPhase.CONSUMED, LocalEmployeeEnrollmentPhase.REJECTED -> {
                val existing = requireNotNull(record)
                target.employeeIdentity = existing.identity
                target.employeeAction = null
                target.employeeConnection = null
                // The runtime restores the exact original lookup publication, using only the
                // genuine warm handle or fully admitted native cold history. Late-phase
                // recovery never reapproves the head or dispatches an employee password.
                val connection = when (val recovered = client.recoverEmployeeEnrollmentConnection(reference.originalActionId)) {
                    is LocalCompanyAuthorityResult.Value -> recovered.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        host.change {
                            it.copy(
                                employeeEnrollment = employeeView(
                                    existing.identity,
                                    LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                                    reference.originalActionId,
                                    reference.phase,
                                ),
                                problem = authorityProblem(recovered),
                            )
                        }
                        return
                    }
                }
                if (!host.services.ownsEmployeeConnection(connection) || connection.originalRequestId != requestId) {
                    host.change {
                        it.copy(
                            employeeEnrollment = employeeView(
                                existing.identity,
                                LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                                reference.originalActionId,
                                reference.phase,
                            ),
                            problem = LocalSetupProblem.STATE_UNCERTAIN,
                        )
                    }
                    return
                }
                presentEmployeeConnection(target, connection, reference.phase)
                presentEmployeeAccountResult(target, client.lookupEmployeeEnrollment(requestId))
            }
        }
    }

    private fun presentEmployeeReview(identity: LocalEmployeeSetupIntents.Identity, action: LocalEmployeeEnrollmentAction) {
        requireOriginal(
            action.requested.request.requestId == identity.requestId &&
                action.requested.request.targetId == identity.actorId &&
                action.requested.request.scope == identity.scope &&
                identity.deviceId in action.requested.definition.admittedDeviceIds,
        )
        host.change {
            it.copy(
                employeeEnrollment = employeeView(
                    identity,
                    LocalSetupEmployeeEnrollmentStage.REVIEW,
                    action.originalActionId,
                    LocalEmployeeEnrollmentPhase.PREPARED,
                    admittedDeviceIds = action.requested.definition.admittedDeviceIds,
                ).copy(
                    requested = action.requested,
                    companyName = action.companyName,
                    headName = action.headName,
                    headLogin = action.headLogin,
                    rootFingerprint = action.rootFingerprint,
                ),
                problem = null,
            )
        }
    }

    private fun presentEmployeeConnection(
        target: Target,
        connection: LocalSetupEmployeeConnection,
        phase: LocalEmployeeEnrollmentPhase,
    ) {
        val identity = requireNotNull(target.employeeIdentity)
        val record = host.employeeSetupIntents.readOriginal(identity)
        requireOriginal(
            host.services.ownsEmployeeConnection(connection) && connection.originalRequestId == identity.requestId &&
                connection.actorId == identity.actorId && connection.originalActionId == record.actionId &&
                connection.requested.definitionDigest.value == record.definitionDigest &&
                connection.requested.request.scope == identity.scope &&
                identity.deviceId in connection.requested.definition.admittedDeviceIds,
        )
        target.employeeConnection = connection
        val previous = host.view.employeeEnrollment?.takeIf { it.originalRequestId == identity.requestId }
        host.change {
            it.copy(
                employeeEnrollment = (
                    previous ?: employeeView(
                        identity,
                        LocalSetupEmployeeEnrollmentStage.APPROVED,
                        admittedDeviceIds = connection.requested.definition.admittedDeviceIds,
                    )
                    ).copy(
                    reviewId = DomainId.random(),
                    originalActionId = connection.originalActionId,
                    nativePhase = phase,
                    admittedDeviceIds = connection.requested.definition.admittedDeviceIds,
                    requested = connection.requested,
                    rootFingerprint = connection.approval.rootFingerprint,
                    stage = if (record.passwordAttempted || phase != LocalEmployeeEnrollmentPhase.APPROVED) {
                        LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED
                    } else {
                        LocalSetupEmployeeEnrollmentStage.APPROVED
                    },
                    serviceProblem = null,
                ),
                problem = null,
            )
        }
    }

    private fun presentEmployeeAccountResult(target: Target, result: LocalEnrollmentResult) {
        val identity = requireNotNull(target.employeeIdentity)
        val record = host.employeeSetupIntents.readOriginal(identity)
        val review = requireNotNull(host.view.employeeEnrollment)
        if (result == LocalEnrollmentResult.Created) {
            val grantedActions = review.requested?.definition?.policy?.grants
                ?.map { it.permission.action }
                .orEmpty()
            host.onEmployeeAccountCreated(
                scope = identity.scope,
                actorId = identity.actorId,
                needsCashCustody = com.ukkera.pos.app.gateway.actionsNeedCashCustody(grantedActions),
                tryImmediateActiveSession = false,
            )
        }
        host.change {
            it.copy(
                employeeEnrollment = when (result) {
                    LocalEnrollmentResult.Created -> review.copy(
                        stage = LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED,
                        nativePhase = LocalEmployeeEnrollmentPhase.CONSUMED,
                        firstJournalEnrollmentAvailable = !record.journalAttempted && !record.complete,
                        serviceProblem = null,
                    )
                    LocalEnrollmentResult.Unresolved -> review.copy(stage = LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED)
                    is LocalEnrollmentResult.Rejected -> review.copy(
                        stage = if (review.nativePhase == LocalEmployeeEnrollmentPhase.REJECTED) {
                            LocalSetupEmployeeEnrollmentStage.REJECTED
                        } else {
                            LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED
                        },
                        serviceProblem = result.problem,
                    )
                },
                problem = null,
            )
        }
    }

    private fun employeeView(
        identity: LocalEmployeeSetupIntents.Identity,
        stage: LocalSetupEmployeeEnrollmentStage,
        actionId: DomainId? = null,
        phase: LocalEmployeeEnrollmentPhase? = null,
        admittedDeviceIds: Set<DomainId> = setOf(identity.deviceId),
    ): LocalSetupEmployeeEnrollmentView = LocalSetupEmployeeEnrollmentView(
        DomainId.random(), identity.requestId, identity.actorId, identity.scope,
        admittedDeviceIds, stage, originalActionId = actionId, nativePhase = phase,
    )

    private fun employeeAuthorityFailure(result: LocalCompanyAuthorityResult.Unavailable) {
        PosDiag.warn(
            component = "setup.coordinator",
            event = "employee_authority_failure",
            fields = mapOf("reason" to result.reason.name, "phase" to host.view.phase.name),
        )
        host.change { it.copy(phase = LocalSetupPhase.EMPLOYEE_ENROLLMENT, problem = authorityProblem(result)) }
    }
}
