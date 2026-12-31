package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupEmployeePolicies
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyOutcome
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalEmployeePolicyActivationAction
import com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeePolicyActivationPhase
import com.ukkera.pos.security.LocalEmployeePolicyActivationReference
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.types.DomainId

/**
 * Owns all employee policy activation ceremonies, original policy inspection, and
 * activation outcome lookups for [LocalSetupCoordinator].
 */
internal class SetupEmployeePolicyCoordinator(private val host: SetupCoordinatorHost) {

    fun openEmployeePolicies(): Unit = openEmployeePoliciesSelection(null)

    fun openEmployeePolicies(target: LocalSetupEmployeePolicyTarget): Unit =
        openEmployeePoliciesSelection(target)

    private fun openEmployeePoliciesSelection(selection: LocalSetupEmployeePolicyTarget?) {
        host.start(LocalSetupWork.READING_EMPLOYEE_POLICY, SetupCoordinatorConstants.EMPLOYEE_POLICY_OPEN_PHASES) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            setupOperation {
                requireOriginal(selection == null || selection.scope == target.context.materialAtOpen.coordinates.scope)
                val originals = policyOriginals(target, client) ?: return@setupOperation
                val retained = target.employeePolicyOriginal
                host.change {
                    it.copy(
                        phase = LocalSetupPhase.EMPLOYEE_POLICY,
                        employeePolicies = LocalSetupEmployeePolicies(
                            originals,
                            retained == null && originals.all { original -> original.phase in SetupCoordinatorConstants.TERMINAL_EMPLOYEE_POLICY_PHASES },
                            selection,
                        ),
                        employeePolicy = retained?.let { original ->
                            host.view.employeePolicy?.takeIf { selected -> selected.originalRequestId == original.requestId }
                                ?: original.projection(LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED)
                        },
                        problem = null,
                    )
                }
                if (retained != null) inspectPolicyOriginal(target, client, retained.requestId, originals)
            }
        }
    }

    fun closeEmployeePolicies() {
        host.start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            requirePolicyTarget().also { requireOriginal(it.employeePolicyOriginal == null && host.view.employeePolicy == null) }
            setupOperation {
                host.change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, employeePolicies = null, problem = null) }
            }
        }
    }

    fun beginEmployeePolicy() {
        host.start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            requireOriginal(
                host.view.employeePolicies?.newDefinitionAvailable == true && host.view.employeePolicy == null &&
                    target.employeePolicyOriginal == null,
            )
            setupOperation {
                val originals = policyOriginals(target, client) ?: return@setupOperation
                requireOriginal(originals.all { it.phase in SetupCoordinatorConstants.TERMINAL_EMPLOYEE_POLICY_PHASES })
                if (!policyOwnerCurrent(target, client)) return@setupOperation
                val original = LocalSetupEmployeePolicyOriginal(DomainId.random(), target.context.materialAtOpen.coordinates.scope)
                target.employeePolicyOriginal = original
                host.change {
                    it.copy(
                        employeePolicies = LocalSetupEmployeePolicies(originals, false, host.view.employeePolicies?.suggestedTarget),
                        employeePolicy = original.projection(LocalSetupEmployeePolicyStage.DEFINITION).copy(
                            suggestedTarget = host.view.employeePolicies?.suggestedTarget,
                        ),
                        problem = null,
                    )
                }
            }
        }
    }

    fun inspectEmployeePolicy(originalRequestId: DomainId) {
        host.start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            requireOriginal(target.employeePolicyOriginal?.let { it.requestId == originalRequestId } != false)
            setupOperation { inspectPolicyOriginal(target, client, originalRequestId) }
        }
    }

    fun prepareEmployeePolicy(reviewId: DomainId, nextPolicy: ActivatedLocalPolicy) {
        host.start(LocalSetupWork.PREPARING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            val selected = requireNotNull(host.view.employeePolicy)
            requireOriginal(
                selected.reviewId == reviewId && selected.originalRequestId == original.requestId &&
                    selected.stage == LocalSetupEmployeePolicyStage.DEFINITION && !original.preparationAttempted &&
                    nextPolicy.scope == original.scope && nextPolicy.revision.value > 0L,
            )
            setupOperation {
                val originals = policyOriginals(target, client) ?: return@setupOperation
                requireOriginal(
                    originals.none { it.originalRequestId == original.requestId } &&
                        originals.all { it.phase in SetupCoordinatorConstants.TERMINAL_EMPLOYEE_POLICY_PHASES },
                )
                if (!policyOwnerCurrent(target, client)) return@setupOperation
                original.actorId = nextPolicy.actorId
                original.submittedPolicy = nextPolicy
                original.preparationAttempted = true // BEFORE native preparation; no unknown-result re-prepare.
                host.change { it.copy(employeePolicy = original.projection(LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED)) }
                when (val result = client.prepareEmployeePolicy(original.requestId, nextPolicy)) {
                    is LocalCompanyAuthorityResult.Value -> {
                        retainPolicyAction(original, result.value)
                        if (policyOwnerCurrent(target, client)) presentPolicy(original, LocalSetupEmployeePolicyStage.REVIEW)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (policyOwnerCurrent(target, client)) policyAuthorityFailure(result)
                }
            }
        }
    }

    fun approveEmployeePolicy(
        reviewId: DomainId,
        headSecret: CharArray,
        managerAuthGate: SetupManagerAuthGate? = null,
    ) {
        var handedToOperation = false
        try {
            host.start(LocalSetupWork.APPROVING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
                val target = requirePolicyTarget()
                val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.employeePolicyOriginal)
                val selected = requireNotNull(host.view.employeePolicy)
                val action = requireNotNull(original.action)
                requireOriginal(
                    selected.reviewId == reviewId && selected.stage == LocalSetupEmployeePolicyStage.REVIEW &&
                        selected.originalRequestId == original.requestId && selected.originalActionId == action.originalActionId &&
                        selected.requested === original.requested && !original.activationAttempted,
                )
                require(headSecret.size in 12..256)
                val head = headSecret.copyOf()
                try {
                    setupOperation(clear = { head.fill('\u0000'); managerAuthGate?.clear() }) {
                        if (managerAuthGate != null && !managerAuthGate.verify()) return@setupOperation
                        val originals = policyOriginals(target, client) ?: return@setupOperation
                        val reference = policyReference(original, originals)
                        requireOriginal(reference?.phase == LocalEmployeePolicyActivationPhase.PREPARED)
                        // A stale review cannot sign. The native owner rechecks the complete original
                        // and its head lifetime; this fresh read does not allocate or approve anything.
                        val current = when (val read = client.reviewEmployeePolicy(action.originalActionId)) {
                            is LocalCompanyAuthorityResult.Value -> read.value
                            is LocalCompanyAuthorityResult.Unavailable -> {
                                if (policyOwnerCurrent(target, client)) policyAuthorityFailure(read)
                                return@setupOperation
                            }
                        }
                        requireOriginal(
                            original.actionId == current.originalActionId && original.matches(current.requested) &&
                                current.headLogin == action.headLogin && current.headName == action.headName &&
                                current.companyName == action.companyName && current.rootFingerprint == action.rootFingerprint,
                        )
                        retainPolicyAction(original, current)
                        if (!policyOwnerCurrent(target, client)) return@setupOperation
                        host.change { it.copy(employeePolicy = original.projection(LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED)) }
                        val result = try { client.approveEmployeePolicy(current, current.headLogin, head) }
                        finally { head.fill('\u0000') }
                        when (result) {
                            is LocalCompanyAuthorityResult.Value -> {
                                retainPolicyApproval(original, result.value)
                                original.phase = LocalEmployeePolicyActivationPhase.APPROVED
                                if (policyOwnerCurrent(target, client)) presentPolicy(original, LocalSetupEmployeePolicyStage.APPROVED)
                            }
                            is LocalCompanyAuthorityResult.Unavailable -> if (policyOwnerCurrent(target, client)) policyAuthorityFailure(result)
                        }
                    }.also { handedToOperation = true }
                } catch (failure: Throwable) { head.fill('\u0000'); throw failure }
            }
        } finally {
            headSecret.fill('\u0000')
            if (!handedToOperation) managerAuthGate?.clear()
        }
    }

    fun activateApprovedEmployeePolicy(reviewId: DomainId) {
        host.start(LocalSetupWork.ACTIVATING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            val selected = requireNotNull(host.view.employeePolicy)
            val approval = requireNotNull(original.approval)
            requireOriginal(
                selected.reviewId == reviewId && selected.stage == LocalSetupEmployeePolicyStage.APPROVED &&
                    selected.originalRequestId == original.requestId && selected.originalActionId == original.actionId &&
                    selected.requested === original.requested && !original.activationAttempted,
            )
            setupOperation {
                val originals = policyOriginals(target, client) ?: return@setupOperation
                requireOriginal(policyReference(original, originals)?.phase == LocalEmployeePolicyActivationPhase.APPROVED)
                val current = when (val read = client.recoverEmployeePolicyApproval(requireNotNull(original.actionId))) {
                    is LocalCompanyAuthorityResult.Value -> read.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (policyOwnerCurrent(target, client)) policyAuthorityFailure(read)
                        return@setupOperation
                    }
                }
                requireOriginal(current.authorityDigest == approval.authorityDigest)
                retainPolicyApproval(original, current)
                if (!policyOwnerCurrent(target, client)) return@setupOperation
                original.activationAttempted = true // BEFORE dispatch; only genuine APPROVED recovery can re-arm this original.
                host.change { it.copy(employeePolicy = original.projection(LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED)) }
                val result = client.activateEmployeePolicy(current, requireNotNull(original.requested).nextPolicy)
                if (!policyOwnerCurrent(target, client)) return@setupOperation
                when (result) {
                    is LocalCredentialAdministrationResult.Applied -> {
                        original.phase = LocalEmployeePolicyActivationPhase.CONSUMED
                        presentPolicy(
                            original,
                            LocalSetupEmployeePolicyStage.APPLIED,
                            LocalSetupEmployeePolicyOutcome.APPLIED,
                            result.eventId,
                        )
                    }
                    else -> presentPolicy(
                        original,
                        LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                        when (result) {
                            LocalCredentialAdministrationResult.Denied -> LocalSetupEmployeePolicyOutcome.DENIED
                            LocalCredentialAdministrationResult.Unavailable -> LocalSetupEmployeePolicyOutcome.UNAVAILABLE
                            LocalCredentialAdministrationResult.StorageUncertain -> LocalSetupEmployeePolicyOutcome.STORAGE_UNCERTAIN
                            LocalCredentialAdministrationResult.Busy -> LocalSetupEmployeePolicyOutcome.BUSY
                            is LocalCredentialAdministrationResult.Applied -> error("setup.policy-original-result-required")
                        },
                    )
                }
            }
        }
    }

    fun lookupEmployeePolicy(reviewId: DomainId) {
        host.start(LocalSetupWork.LOOKING_UP_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            requireOriginal(
                host.view.employeePolicy?.let {
                    it.reviewId == reviewId && it.originalRequestId == original.requestId &&
                        it.stage != LocalSetupEmployeePolicyStage.DEFINITION
                } == true,
            )
            setupOperation { inspectPolicyOriginal(target, client, original.requestId) }
        }
    }

    fun finishEmployeePolicy(reviewId: DomainId) {
        host.start(LocalSetupWork.READING_EMPLOYEE_POLICY, setOf(LocalSetupPhase.EMPLOYEE_POLICY)) {
            val target = requirePolicyTarget()
            val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.employeePolicyOriginal)
            val selected = requireNotNull(host.view.employeePolicy)
            requireOriginal(
                selected.reviewId == reviewId && selected.originalRequestId == original.requestId &&
                    ((!original.preparationAttempted && selected.stage == LocalSetupEmployeePolicyStage.DEFINITION) ||
                        selected.stage in setOf(LocalSetupEmployeePolicyStage.APPLIED, LocalSetupEmployeePolicyStage.NOT_RECORDED)),
            )
            setupOperation {
                if (original.preparationAttempted) {
                    val originals = policyOriginals(target, client) ?: return@setupOperation
                    requireOriginal(policyReference(original, originals)?.phase in SetupCoordinatorConstants.TERMINAL_EMPLOYEE_POLICY_PHASES)
                    inspectPolicyOriginal(target, client, original.requestId, originals)
                    requireOriginal(
                        host.view.employeePolicy?.stage in setOf(
                            LocalSetupEmployeePolicyStage.APPLIED,
                            LocalSetupEmployeePolicyStage.NOT_RECORDED,
                        ),
                    )
                }
                if (!policyOwnerCurrent(target, client)) return@setupOperation
                target.employeePolicyOriginal = null
                host.change {
                    it.copy(
                        phase = LocalSetupPhase.INSTALLATION_RETAINED,
                        employeePolicy = null,
                        employeePolicies = null,
                        problem = null,
                    )
                }
            }
        }
    }

    private fun requirePolicyTarget(): Target = host.ownership.requireTarget().also { target ->
        requireOriginal(policyOwnerCurrent(target, target.localClient))
    }

    fun policyOwnerCurrent(target: Target, client: LocalSetupClient?): Boolean = withSetupLock(host.gate) {
        val current = !host.retiring && host.native === target && target.localClient === client && client?.isCurrent() == true &&
            host.view.localClientConnected && target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL
        if (!current && !host.retiring && host.native === target) {
            // Retain native work and original data privately. A stale owner's late answer
            // cannot publish another review, an absence claim or successful activation.
            host.view = host.view.copy(
                locked = true,
                localClientConnected = false,
                localClientConnectionAvailable = false,
                problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                employeePolicy = host.view.employeePolicy?.copy(
                    stage = LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED,
                    outcome = null,
                    eventId = null,
                ),
            )
            host.publishLocked()
        }
        current
    }

    private suspend fun policyOriginals(target: Target, client: LocalSetupClient): List<LocalEmployeePolicyActivationReference>? {
        if (!policyOwnerCurrent(target, client)) return null
        val read = client.retainedEmployeePolicies()
        if (!policyOwnerCurrent(target, client)) return null
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> read.value.also { originals ->
                requireOriginal(
                    originals.map { it.originalActionId }.distinct().size == originals.size &&
                        originals.map { it.originalRequestId }.distinct().size == originals.size,
                )
            }
            is LocalCompanyAuthorityResult.Unavailable -> { policyAuthorityFailure(read); null }
        }
    }

    private fun policyReference(
        original: LocalSetupEmployeePolicyOriginal,
        originals: List<LocalEmployeePolicyActivationReference>,
    ): LocalEmployeePolicyActivationReference? =
        originals.singleOrNull { it.originalRequestId == original.requestId }?.also { reference ->
            requireOriginal(
                (original.actionId == null || original.actionId == reference.originalActionId) &&
                    (original.actorId == null || original.actorId == reference.actorId),
            )
        }

    private suspend fun inspectPolicyOriginal(
        target: Target,
        client: LocalSetupClient,
        requestId: DomainId,
        suppliedOriginals: List<LocalEmployeePolicyActivationReference>? = null,
    ) {
        val originals = suppliedOriginals ?: policyOriginals(target, client) ?: return
        if (!policyOwnerCurrent(target, client)) return
        val reference = originals.singleOrNull { it.originalRequestId == requestId }
        val retained = target.employeePolicyOriginal
        requireOriginal(retained == null || retained.requestId == requestId)
        val original = retained ?: reference?.let {
            LocalSetupEmployeePolicyOriginal(it.originalRequestId, target.context.materialAtOpen.coordinates.scope, it.actorId)
                .also { selected -> selected.actionId = it.originalActionId; selected.preparationAttempted = true }
        } ?: throw SetupOriginalRequired()
        target.employeePolicyOriginal = original
        if (reference == null) {
            presentPolicy(
                original,
                if (!original.preparationAttempted) LocalSetupEmployeePolicyStage.DEFINITION
                else if (original.actionId == null) LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED
                else LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED,
            )
            if (original.preparationAttempted) host.change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
            return // Missing reference never re-prepares or allocates another request.
        }
        policyReference(original, originals)
        original.phase = reference.phase
        host.change {
            it.copy(
                employeePolicies = LocalSetupEmployeePolicies(originals, false),
                employeePolicy = original.projection(LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED),
                problem = null,
            )
        }
        when (reference.phase) {
            LocalEmployeePolicyActivationPhase.PREPARED -> {
                val read = client.reviewEmployeePolicy(reference.originalActionId)
                if (read is LocalCompanyAuthorityResult.Value) retainPolicyAction(original, read.value)
                if (!policyOwnerCurrent(target, client)) return
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> presentPolicy(
                        original,
                        if (original.activationAttempted) LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED
                        else LocalSetupEmployeePolicyStage.REVIEW,
                    )
                    is LocalCompanyAuthorityResult.Unavailable -> policyAuthorityFailure(read)
                }
            }
            LocalEmployeePolicyActivationPhase.SIGNING_INTENT -> presentPolicy(
                original,
                LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.STORAGE_UNCERTAIN,
            )
            LocalEmployeePolicyActivationPhase.APPROVED -> {
                val read = client.recoverEmployeePolicyApproval(reference.originalActionId)
                if (read is LocalCompanyAuthorityResult.Value) retainPolicyApproval(original, read.value)
                if (!policyOwnerCurrent(target, client)) return
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> {
                        // Successful native APPROVED recovery excludes pending dispatch/frame work
                        // and rechecks the original head lifetime and preparation cut. Admission
                        // Busy alone proves none of that. Re-arm only this fully joined original;
                        // the rotated review still needs a separate explicit activation decision.
                        original.activationAttempted = false
                        presentPolicy(original, LocalSetupEmployeePolicyStage.APPROVED)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> policyAuthorityFailure(read)
                }
            }
            LocalEmployeePolicyActivationPhase.DISPATCH_INTENT, LocalEmployeePolicyActivationPhase.CONSUMPTION_INTENT,
            LocalEmployeePolicyActivationPhase.CONSUMED, LocalEmployeePolicyActivationPhase.REJECTED -> {
                original.activationAttempted = true
                val read = client.recoverEmployeePolicyConnection(reference.originalActionId)
                if (read is LocalCompanyAuthorityResult.Value) retainPolicyApproval(original, read.value)
                if (!policyOwnerCurrent(target, client)) return
                when (read) {
                    is LocalCompanyAuthorityResult.Value -> {
                        presentPolicy(original, LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED)
                        lookupPolicyOutcome(target, client, original)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> policyAuthorityFailure(read)
                }
            }
        }
    }

    private fun retainPolicyAction(original: LocalSetupEmployeePolicyOriginal, action: LocalEmployeePolicyActivationAction) {
        requireOriginal(
            (original.actionId == null || original.actionId == action.originalActionId) &&
                original.matches(action.requested) && original.approval == null,
        )
        original.actionId = action.originalActionId
        original.requested = action.requested
        original.action = action
        original.phase = LocalEmployeePolicyActivationPhase.PREPARED
        original.companyName = action.companyName
        original.headName = action.headName
        original.headLogin = action.headLogin
        original.rootFingerprint = action.rootFingerprint
    }

    private fun retainPolicyApproval(
        original: LocalSetupEmployeePolicyOriginal,
        approval: LocalEmployeePolicyActivationAuthorityReceipt,
    ) {
        requireOriginal(
            original.actionId == approval.originalActionId && original.matches(approval.requested) &&
                (original.rootFingerprint == null || original.rootFingerprint == approval.rootFingerprint) &&
                (original.approval == null || original.approval?.authorityDigest == approval.authorityDigest),
        )
        original.requested = approval.requested
        original.approval = approval
        original.rootFingerprint = approval.rootFingerprint
    }

    private suspend fun lookupPolicyOutcome(target: Target, client: LocalSetupClient, original: LocalSetupEmployeePolicyOriginal) {
        val approval = requireNotNull(original.approval)
        requireOriginal(original.matches(approval.requested) && original.actionId == approval.originalActionId)
        if (!policyOwnerCurrent(target, client)) return
        val result = client.lookupEmployeePolicy(approval, requireNotNull(original.requested).nextPolicy)
        if (!policyOwnerCurrent(target, client)) return
        when (result) {
            is LocalProvisioningStatus.Applied -> presentPolicy(
                original,
                LocalSetupEmployeePolicyStage.APPLIED,
                LocalSetupEmployeePolicyOutcome.APPLIED,
                result.eventId,
            )
            LocalProvisioningStatus.NotRecorded -> presentPolicy(
                original,
                if (original.phase == LocalEmployeePolicyActivationPhase.REJECTED) LocalSetupEmployeePolicyStage.NOT_RECORDED
                else LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.NOT_RECORDED,
            )
            LocalProvisioningStatus.Denied -> presentPolicy(
                original,
                LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.DENIED,
            )
            LocalProvisioningStatus.Unavailable -> presentPolicy(
                original,
                LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.UNAVAILABLE,
            )
            LocalProvisioningStatus.StorageUncertain -> presentPolicy(
                original,
                LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.STORAGE_UNCERTAIN,
            )
            LocalProvisioningStatus.Busy -> presentPolicy(
                original,
                LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                LocalSetupEmployeePolicyOutcome.BUSY,
            )
        }
    }

    private fun presentPolicy(
        original: LocalSetupEmployeePolicyOriginal,
        stage: LocalSetupEmployeePolicyStage,
        outcome: LocalSetupEmployeePolicyOutcome? = null,
        eventId: DomainId? = null,
    ) = host.change {
        it.copy(
            phase = LocalSetupPhase.EMPLOYEE_POLICY,
            employeePolicy = original.projection(stage, outcome, eventId),
            problem = null,
        )
    }

    private fun policyAuthorityFailure(result: LocalCompanyAuthorityResult.Unavailable) = host.change {
        it.copy(
            phase = LocalSetupPhase.EMPLOYEE_POLICY,
            problem = authorityProblem(result),
            employeePolicy = it.employeePolicy?.let { original ->
                original.copy(
                    reviewId = DomainId.random(),
                    stage = when (original.stage) {
                        LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED
                        LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED -> LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED
                        LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED -> LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED
                        else -> LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED
                    },
                    outcome = null,
                    eventId = null,
                )
            },
        )
    }
}
