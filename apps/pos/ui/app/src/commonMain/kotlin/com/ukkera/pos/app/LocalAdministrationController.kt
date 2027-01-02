package com.ukkera.pos.app

import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.navigation.GuardHandle
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.BranchRoleGrantTemplateV1
import com.ukkera.pos.security.BranchRolePolicyComposerV1
import com.ukkera.pos.security.BranchRoleTemplateV1
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.Permission
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.security.LocalDelegatedEmployeeCreationV1
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalEmployeeCreationTargetV1
import com.ukkera.pos.security.LocalEmployeeCreationDraftV1
import com.ukkera.pos.security.LocalAdministrationReactivationRevisions
import com.ukkera.pos.security.LocalAdministrationActivationRevisions
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalAdministrationView
import com.ukkera.pos.security.SessionStatus
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class LocalAdministrationBusy { NONE, READING, RECOVERING, PREPARING, SUBMITTING, CANCELLING, ACKNOWLEDGING }

internal enum class CashHandlingEnableNotice { ENABLED, ALREADY_ENABLED, UNAUTHORIZED, FAILED }

internal enum class EmployeeCashCustodianState { UNKNOWN, LOADING, ENABLED, DISABLED }

internal data class LocalAdministrationWorkspace(
    val query: LocalAdministrationQuery = LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS),
    val view: LocalAdministrationView? = null,
    val targetInput: String = "",
    val invalidTarget: Boolean = false,
    val readProblem: LocalServiceProblem? = null,
    val reconnectingFromOffline: Boolean = false,
    val restartRequired: Boolean = false,
    val busy: LocalAdministrationBusy = LocalAdministrationBusy.NONE,
    val pendingLoaded: Boolean = false,
    val pendingProblem: LocalServiceProblem? = null,
    /** Exact metadata retained even when local preparation has an uncertain response. No secret. */
    val original: LocalAdministrationCommand? = null,
    val pending: LocalAdministrationPending? = null,
    val operationProblem: LocalServiceProblem? = null,
    val preparationUncertain: Boolean = false,
    val acknowledgementAttempted: Boolean = false,
    val passwordEntryOpen: Boolean = false,
    /** Keep the exact protected original for recovery without redisplaying denied metadata. */
    val originalDetailsRestricted: Boolean = false,
    val creation: LocalEmployeeCreationWorkspace = LocalEmployeeCreationWorkspace(),
    val roleTemplates: LocalRoleTemplatesWorkspace = LocalRoleTemplatesWorkspace(),
    val lastDirectSuccess: LocalAdministrationAction? = null,
    val cashHandlingNotice: CashHandlingEnableNotice? = null,
    val cashCustodianActorId: DomainId? = null,
    val cashCustodianState: EmployeeCashCustodianState = EmployeeCashCustodianState.UNKNOWN,
) {
    val displayedOriginal: LocalAdministrationCommand? get() = original.takeUnless { originalDetailsRestricted }
    val working: Boolean get() = busy != LocalAdministrationBusy.NONE
    val creationOwnsInput: Boolean get() = creation.target != null || creation.passwordEntryOpen
    val canPrepare: Boolean get() = !working && pendingLoaded && pendingProblem == null && original == null &&
        pending == null && view != null && readProblem == null && !restartRequired &&
        !creationOwnsInput
    val canSubmit: Boolean get() = !working && !originalDetailsRestricted && !preparationUncertain && operationProblem == null &&
        !creationOwnsInput && pending?.let { !it.terminal && !it.cancellationRequested &&
            (!it.command.action.requiresNewPassword || it.phase == LocalAdministrationPhase.PREPARED) } == true
}

/**
 * Nav3-entry/employee-owned presentation. The dedicated gateway owns durable requests and
 * protected authorization; this controller never uses the generic business command journal.
 * No password is stored in state, saved state, a draft, a log or an administrative command.
 */
internal class LocalAdministrationController(
    private val runtime: UkkeraRuntime,
    private val session: BranchUiSession,
    private val owner: NavigationToken,
    private val scope: CoroutineScope,
    private var continuation: LocalAdministrationWorkspace? = null,
) {
    private val attachmentKey = session.attachmentKey
    private val gateway = session.administration
    private val creationGateway = gateway.employeeCreation
    private val roleTemplatesGateway = gateway.roleTemplatesAndPolicies
    val employeeCreationConfigured: Boolean get() = creationGateway.configured
    val roleTemplatesConfigured: Boolean get() = roleTemplatesGateway.configured
    val canConfigureCashHandling: Boolean
        get() = com.ukkera.pos.app.navigation.AppArea.DRAWER in session.display.allowedAreas &&
            session.workflows !== UnavailableLocalWorkflows
    val operatorId: DomainId get() = session.display.actorId
    val branchCurrency: Currency get() = session.display.branchCurrency
    private val mutableState = MutableStateFlow(continuation ?: LocalAdministrationWorkspace())
    val state: StateFlow<LocalAdministrationWorkspace> = mutableState.asStateFlow()
    private var active = false
    private var paused = false
    private var closed = false
    private var activation = 0L
    private var loadedBranchDataVersion = -1L
    private var work: Job? = null
    private var monitor: Job? = null
    private var branchDataMonitor: Job? = null
    private var cashCustodianProbeJob: Job? = null
    private var guard: GuardHandle? = null
    private var guardKind = LeaveGuard.CLEAN
    private var peripheralsDirty: Boolean = false
    private var directConfirmOpen: Boolean = false
    private var backgroundCancelledJob: Job? = null
    private data class Ticket(val activation: Long, val navigation: NavigationToken)

    fun activate(directory: LocalAdministrationDirectory) {
        if (closed || !runtime.ownsLocalAttachment(session, owner, attachmentKey)) return
        if (active) {
            if (paused) resumeFromBackground()
            return
        }
        active = true
        paused = false
        activation++
        mutableState.update { continuation ?: LocalAdministrationWorkspace(query = LocalAdministrationQuery(directory)) }
        continuation = null
        val lifecycle = session.lifecycle
        if (!gateway.configured || lifecycle == null) {
            mutableState.update {
                it.copy(
                    readProblem = LocalServiceProblem.NOT_CONFIGURED,
                    pendingProblem = LocalServiceProblem.NOT_CONFIGURED,
                )
            }
            return
        }
        val generation = activation
        monitor = scope.launch {
            lifecycle.collect { value ->
                if (active && !closed && generation == activation && value != LocalSessionLifecycle.ACTIVE) {
                    val problem = when (value) {
                        LocalSessionLifecycle.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
                        LocalSessionLifecycle.AUTHORITY_UNAVAILABLE -> LocalServiceProblem.UNAVAILABLE
                        else -> LocalServiceProblem.SESSION_ENDED
                    }
                    // Clear even if the synchronous capability has already become invalid.
                    endSession(problem)
                }
            }
        }
        startBranchDataMonitor(generation)
        launchWork(LocalAdministrationBusy.RECOVERING) { ticket ->
            val saved = gateway.pending()
            if (current(ticket)) adoptPending(saved)
            if (!current(ticket)) return@launchWork
            if (directory == LocalAdministrationDirectory.ACCOUNTS && creationGateway.configured) {
                val creation = creationGateway.pending()
                if (current(ticket)) adoptCreationPending(creation)
                if (!current(ticket)) return@launchWork
            }
            val read = gateway.read(state.value.query)
            if (current(ticket)) adoptRead(read)
            if (current(ticket) && directory == LocalAdministrationDirectory.ACCOUNTS &&
                roleTemplatesGateway.configured && read is LocalAdministrationReadResult.Available
            ) {
                val listed = roleTemplatesGateway.listTemplates(includeArchived = state.value.roleTemplates.includeArchived)
                if (current(ticket)) adoptRoleTemplateList(listed, state.value.roleTemplates.includeArchived)
            }
        }
    }

    private fun startBranchDataMonitor(generation: Long) {
        if (session.branchChangeSequence == null) return
        branchDataMonitor?.cancel()
        branchDataMonitor = scope.launch {
            var lastObserved = runtime.branchDataVersion.value
            runtime.branchDataVersion.collect { version ->
                if (version <= lastObserved) return@collect
                delay(150L)
                val latest = runtime.branchDataVersion.value
                lastObserved = latest
                if (!current(generation) || paused || directConfirmOpen) return@collect
                if (loadedBranchDataVersion >= latest) return@collect
                val s = state.value
                if (!s.working && !s.passwordEntryOpen && !s.creationOwnsInput && s.original == null &&
                    s.readProblem != LocalServiceProblem.DENIED && !s.restartRequired
                ) {
                    val refreshTemplates = s.query.directory == LocalAdministrationDirectory.ACCOUNTS &&
                        roleTemplatesGateway.configured
                    read(s.query, preserveView = s.view != null, refreshRoleTemplates = refreshTemplates)
                }
            }
        }
    }

    fun pauseForBackground() {
        if (closed || !active || paused) return
        paused = true
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { branchDataMonitor?.cancel(); branchDataMonitor = null }
        cleanup.attempt { cashCustodianProbeJob?.cancel(); cashCustodianProbeJob = null }
        if (state.value.cashCustodianState == EmployeeCashCustodianState.LOADING) {
            mutableState.update { it.copy(cashCustodianState = EmployeeCashCustodianState.UNKNOWN) }
        }
        if (state.value.busy in setOf(LocalAdministrationBusy.READING, LocalAdministrationBusy.RECOVERING)) {
            val toCancel = work
            backgroundCancelledJob = toCancel
            work = null
            cleanup.attempt { toCancel?.cancel() }
            mutableState.update { it.copy(busy = LocalAdministrationBusy.NONE) }
        }
        cleanup.throwIfFailed()
    }

    fun resumeFromBackground(token: NavigationToken? = null) {
        if (closed || !active || !paused) return
        if (!runtime.ownsLocalAttachment(session, owner, attachmentKey)) return
        if (token != null && !accepts(token)) return
        paused = false
        startBranchDataMonitor(activation)
        val s = state.value
        val idle = !s.working && !s.passwordEntryOpen && !s.creationOwnsInput && s.original == null && !directConfirmOpen
        if (idle && s.readProblem != LocalServiceProblem.DENIED && !s.restartRequired) {
            val staleData = loadedBranchDataVersion < runtime.branchDataVersion.value
            val needsRead = s.view == null || staleData
            val needsTemplates = s.query.directory == LocalAdministrationDirectory.ACCOUNTS &&
                roleTemplatesGateway.configured &&
                (!s.roleTemplates.loaded || staleData)
            if (needsRead || needsTemplates) {
                read(s.query, preserveView = s.view != null, refreshRoleTemplates = needsTemplates)
            } else if (canConfigureCashHandling && s.view?.directory == LocalAdministrationDirectory.ACCOUNTS) {
                val detailActorId = s.view.accountDetail?.account?.actorId
                if (detailActorId != null &&
                    (s.cashCustodianActorId != detailActorId ||
                        s.cashCustodianState == EmployeeCashCustodianState.UNKNOWN ||
                        s.cashCustodianState == EmployeeCashCustodianState.LOADING)
                ) {
                    probeEmployeeCashCustodian(detailActorId, activation)
                }
            }
        }
    }

    fun deactivate() {
        active = false
        paused = false
        directConfirmOpen = false
        backgroundCancelledJob = null
        loadedBranchDataVersion = -1L
        activation++ // Fence non-cooperative late replies before cancelling or clearing views.
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { work?.cancel(); work = null }
        cleanup.attempt { monitor?.cancel(); monitor = null }
        cleanup.attempt { branchDataMonitor?.cancel(); branchDataMonitor = null }
        cleanup.attempt { cashCustodianProbeJob?.cancel(); cashCustodianProbeJob = null }
        mutableState.update { LocalAdministrationWorkspace() }
        continuation = null
        peripheralsDirty = false
        cleanup.attempt { removeGuard() }
        cleanup.throwIfFailed()
    }

    fun close() { try { deactivate() } finally { closed = true } }
    fun retireForAttachment(): LocalAdministrationWorkspace? {
        if (closed) { close(); return null }
        if (!active) return continuation.also { close() }
        val before = state.value
        val retained = before.copy(query = before.query.copy(cursor = null), view = null,
            busy = LocalAdministrationBusy.NONE, pendingLoaded = false, pendingProblem = null,
            readProblem = null, reconnectingFromOffline = false, passwordEntryOpen = false,
            // Even known metadata is reread before submission; cancellation/ACK uncertainty
            // retains its exact original request. No credential input crosses attachments.
            operationProblem = before.original?.let { LocalServiceProblem.STORAGE_UNCERTAIN },
            creation = before.creation.retire(),
            roleTemplates = before.roleTemplates.retire(),
            lastDirectSuccess = null,
            cashHandlingNotice = null,
            cashCustodianActorId = null,
            cashCustodianState = EmployeeCashCustodianState.UNKNOWN)
        close()
        return retained
    }
    private fun alive(generation: Long = activation): Boolean = !closed && active && generation == activation &&
        runtime.ownsLocalAttachment(session, owner, attachmentKey) && session.lifecycle?.value == LocalSessionLifecycle.ACTIVE
    private fun current(generation: Long = activation): Boolean = alive(generation) && !paused
    private fun current(ticket: Ticket): Boolean = current(ticket.activation) && runtime.navigator.isCurrent(ticket.navigation)
    private fun accepts(token: NavigationToken): Boolean = current() && runtime.navigator.isCurrent(token) &&
        token.rootGeneration == owner.rootGeneration && token.entryId == owner.entryId && token.area == owner.area
    fun displayCurrent(token: NavigationToken): Boolean = alive() && runtime.navigator.isCurrent(token) &&
        token.rootGeneration == owner.rootGeneration && token.entryId == owner.entryId && token.area == owner.area

    /** A new request/target pair is selected once for the no-effect input phase. */
    fun beginCreation(token: NavigationToken, actorId: DomainId? = null) {
        if (!creationActionAvailable(token) || state.value.original != null || state.value.creation.original != null ||
            !state.value.creation.loaded || state.value.creation.restricted || state.value.creation.problem != null) return
        val target = state.value.creation.target ?: LocalEmployeeCreationTargetV1(DomainId.random(), actorId ?: DomainId.random())
        if (target.actorId == operatorId) return
        mutableState.update { it.copy(creation = it.creation.copy(target = target, context = null)) }
        launchCreationWork(LocalAdministrationBusy.READING) { ticket ->
            when (val result = creationGateway.context(target)) {
                is LocalEmployeeCreationContextResult.Available -> if (current(ticket)) {
                    val context = result.context
                    if (context.target != target || context.operatorId != operatorId ||
                        context.scope.companyId != session.display.companyId || context.scope.branchId != session.display.branchId)
                        creationFailed(LocalServiceProblem.INVALID_INPUT)
                    else mutableState.update { it.copy(creation = it.creation.copy(context = context)) }
                }
                is LocalEmployeeCreationContextResult.Refused -> if (current(ticket)) creationFailed(LocalServiceProblem.INVALID_INPUT)
                is LocalEmployeeCreationContextResult.Unavailable -> if (current(ticket)) creationFailed(result.problem)
            }
        }
    }

    fun discardCreationInputs(token: NavigationToken) {
        if (!creationActionAvailable(token) || state.value.creation.original != null) return
        mutableState.update { it.copy(creation = it.creation.copy(target = null, context = null)) }
        syncGuard()
    }

    /** Capture with actual protected codecs/admissions, retain BEFORE attempting journal IO. */
    fun prepareCreation(token: NavigationToken, definition: LocalAccountProvisioning, credentialWasProvided: Boolean) {
        if (!creationActionAvailable(token) || state.value.creation.original != null) return
        val context = state.value.creation.context ?: return
        if (context.scope != definition.policy.scope || context.target.actorId != definition.actorId ||
            context.admittedDeviceIds != definition.admittedDeviceIds) return
        val draft = LocalEmployeeCreationDraftV1(context.target.requestId, definition, credentialWasProvided)
        launchCreationWork(LocalAdministrationBusy.PREPARING) { ticket ->
            when (val result = creationGateway.capture(draft)) {
                is LocalEmployeeCreationDefinitionResult.Captured -> if (current(ticket)) {
                    val original = result.original
                    if (original.operatorId != operatorId || !draft.matchesRequested(original)) {
                        creationFailed(LocalServiceProblem.INVALID_INPUT)
                        return@launchCreationWork
                    }
                    mutableState.update {
                        it.copy(
                            creation = it.creation.copy(
                                original = original,
                                target = null,
                                context = null,
                                pending = null,
                                loaded = false,
                                restricted = true,
                            ),
                        )
                    }
                    val prepared = creationGateway.prepare(original)
                    if (current(ticket)) {
                        adoptCreationControl(prepared, original)
                        runtime.notifyPendingChanged()
                    }
                }
                is LocalEmployeeCreationDefinitionResult.Refused -> if (current(ticket)) creationFailed(LocalServiceProblem.INVALID_INPUT)
                is LocalEmployeeCreationDefinitionResult.Unavailable -> if (current(ticket)) creationFailed(result.problem)
            }
        }
    }

    /**
     * 1-step employee creation: captures canonical definition, prepares locally, submits once
     * (with optional transient initial password), and auto-acknowledges terminal APPLIED outcome,
     * then refreshes the directory. On interruption or failure, the exact captured original stays
     * retained so [com.ukkera.pos.app.ui.LocalEmployeeCreationRecoveryCard] surfaces automatically.
     */
    fun createEmployeeDirect(
        token: NavigationToken,
        definition: LocalAccountProvisioning,
        password: CharArray? = null,
    ): Boolean {
        var owned: CharArray? = null
        try {
            if (!creationActionAvailable(token) || state.value.original != null || state.value.creation.original != null) return false
            val context = state.value.creation.context ?: return false
            if (context.scope != definition.policy.scope || context.target.actorId != definition.actorId ||
                context.admittedDeviceIds != definition.admittedDeviceIds) return false
            val credentialWasProvided = password != null
            if (password != null && password.size !in 4..1024) return false
            owned = password?.copyOf()
            val input = owned
            val draft = LocalEmployeeCreationDraftV1(context.target.requestId, definition, credentialWasProvided)
            launchCreationWork(LocalAdministrationBusy.SUBMITTING, secret = input) { ticket ->
                when (val captured = creationGateway.capture(draft)) {
                    is LocalEmployeeCreationDefinitionResult.Captured -> if (current(ticket)) {
                        val original = captured.original
                        if (original.operatorId != operatorId || !draft.matchesRequested(original)) {
                            creationFailed(LocalServiceProblem.INVALID_INPUT)
                            return@launchCreationWork
                        }
                        mutableState.update {
                            it.copy(
                                creation = it.creation.copy(
                                    original = original,
                                    target = null,
                                    context = null,
                                    pending = null,
                                    loaded = false,
                                    restricted = true,
                                ),
                            )
                        }
                        val prepared = creationGateway.prepare(original)
                        if (!current(ticket)) return@launchCreationWork
                        adoptCreationControl(prepared, original)
                        if (!state.value.creation.canSubmit) {
                            runtime.notifyPendingChanged()
                            return@launchCreationWork
                        }
                        val submitted = creationGateway.submit(original, input)
                        if (!current(ticket)) return@launchCreationWork
                        when (submitted) {
                            is LocalEmployeeCreationSubmissionResult.Inserted -> adoptCreationKnown(submitted.operation, original)
                            is LocalEmployeeCreationSubmissionResult.Existing -> adoptCreationKnown(submitted.operation, original)
                            is LocalEmployeeCreationSubmissionResult.NeedsRecovery -> adoptCreationKnown(submitted.operation, original)
                            is LocalEmployeeCreationSubmissionResult.NotDispatched -> {
                                creationFailed(submitted.problem)
                                runtime.notifyPendingChanged()
                                return@launchCreationWork
                            }
                            is LocalEmployeeCreationSubmissionResult.Refused -> {
                                creationFailed(
                                    if (submitted.requestId == original.requestId) LocalServiceProblem.INVALID_INPUT
                                    else LocalServiceProblem.STORAGE_UNCERTAIN,
                                )
                                runtime.notifyPendingChanged()
                                return@launchCreationWork
                            }
                            is LocalEmployeeCreationSubmissionResult.Unresolved -> {
                                creationFailed(
                                    if (submitted.requestId == original.requestId) submitted.problem
                                    else LocalServiceProblem.STORAGE_UNCERTAIN,
                                )
                                runtime.notifyPendingChanged()
                                return@launchCreationWork
                            }
                        }
                        if (state.value.creation.displayed?.phase == LocalEmployeeCreationPhase.APPLIED) {
                            runtime.notifyBranchDataMutated()
                            mutableState.update {
                                it.copy(
                                    creation = it.creation.copy(
                                        acknowledgementAttempted = true,
                                        terminalBeforeAcknowledgement = true,
                                    ),
                                )
                            }
                            val acked = creationGateway.acknowledge(original)
                            if (current(ticket)) {
                                adoptCreationControl(acked, original)
                                if (acked is LocalEmployeeCreationControlResult.AcknowledgedTerminal &&
                                    grantsNeedCashCustody(definition.policy.grants) &&
                                    canConfigureCashHandling
                                ) {
                                    ensureCashCustodianConfiguredUi(
                                        workflows = session.workflows,
                                        actorId = original.actorId,
                                        ensureDefaultDrawer = true,
                                    )
                                }
                                if (current(ticket)) {
                                    val refreshed = gateway.read(state.value.query)
                                    if (current(ticket)) adoptRead(refreshed)
                                }
                            }
                        }
                        runtime.notifyPendingChanged()
                    }
                    is LocalEmployeeCreationDefinitionResult.Refused -> if (current(ticket)) creationFailed(LocalServiceProblem.INVALID_INPUT)
                    is LocalEmployeeCreationDefinitionResult.Unavailable -> if (current(ticket)) creationFailed(captured.problem)
                }
            }
            owned = null
            return true
        } finally {
            password?.fill('\u0000')
            owned?.fill('\u0000')
        }
    }

    /** Idempotent local preparation only; the gateway never rearms DISPATCHED originals. */
    fun retryCreationPreparation(token: NavigationToken) {
        if (!creationActionAvailable(token)) return
        val original = state.value.creation.original ?: return
        if (state.value.creation.displayed != null) return
        launchCreationWork(LocalAdministrationBusy.PREPARING) { ticket ->
            val result = creationGateway.prepare(original)
            if (current(ticket)) adoptCreationControl(result, original)
        }
    }

    fun openCreationPasswordEntry(token: NavigationToken) {
        if (!creationActionAvailable(token) || !state.value.creation.canSubmit ||
            state.value.creation.displayed?.original?.copyRequestedDefinition()?.credentialWasProvided != true) return
        mutableState.update { it.copy(creation = it.creation.copy(passwordEntryOpen = true)) }
        syncGuard()
    }

    fun closeCreationPasswordEntry(token: NavigationToken) {
        if (!accepts(token) || state.value.working) return
        mutableState.update { it.copy(creation = it.creation.copy(passwordEntryOpen = false)) }
        syncGuard()
    }

    /** Consumes every caller buffer; the completion hook covers cancelled lazy coroutines. */
    fun submitCreation(token: NavigationToken, password: CharArray? = null) {
        var owned: CharArray? = null
        try {
            if (!accepts(token) || state.value.working || state.value.passwordEntryOpen || !state.value.creation.canSubmit) return
            val selected = state.value.creation.displayed ?: return
            val passwordRequired = selected.original.copyRequestedDefinition().credentialWasProvided
            if (passwordRequired != (password != null) || (passwordRequired &&
                (!state.value.creation.passwordEntryOpen || password!!.size !in 4..1024))) return
            owned = password?.copyOf()
            mutableState.update { it.copy(creation = it.creation.copy(passwordEntryOpen = false)) }
            val input = owned
            launchCreationWork(LocalAdministrationBusy.SUBMITTING, secret = input) { ticket ->
                val result = creationGateway.submit(selected.original, input)
                if (current(ticket)) {
                    when (result) {
                        is LocalEmployeeCreationSubmissionResult.Inserted -> {
                            adoptCreationKnown(result.operation, selected.original)
                            if (result.operation.phase == LocalEmployeeCreationPhase.APPLIED) runtime.notifyBranchDataMutated()
                        }
                        is LocalEmployeeCreationSubmissionResult.Existing -> {
                            adoptCreationKnown(result.operation, selected.original)
                            if (result.operation.phase == LocalEmployeeCreationPhase.APPLIED) runtime.notifyBranchDataMutated()
                        }
                        is LocalEmployeeCreationSubmissionResult.NeedsRecovery -> {
                            adoptCreationKnown(result.operation, selected.original)
                            if (result.operation.phase == LocalEmployeeCreationPhase.APPLIED) runtime.notifyBranchDataMutated()
                        }
                        is LocalEmployeeCreationSubmissionResult.NotDispatched -> creationFailed(result.problem)
                        is LocalEmployeeCreationSubmissionResult.Refused -> creationFailed(
                            if (result.requestId == selected.original.requestId) LocalServiceProblem.INVALID_INPUT else LocalServiceProblem.STORAGE_UNCERTAIN)
                        is LocalEmployeeCreationSubmissionResult.Unresolved -> creationFailed(
                            if (result.requestId == selected.original.requestId) result.problem else LocalServiceProblem.STORAGE_UNCERTAIN)
                    }
                    runtime.notifyPendingChanged()
                }
            }
            owned = null
        } finally { password?.fill('\u0000'); owned?.fill('\u0000') }
    }

    fun reloadCreation(token: NavigationToken) {
        if (!creationActionAvailable(token) || state.value.creation.target != null) return
        launchCreationWork(LocalAdministrationBusy.RECOVERING) { ticket ->
            val result = creationGateway.pending()
            if (current(ticket)) adoptCreationPending(result)
        }
    }

    /** Lookup may restore a restricted projection only through the exact protected result.
     * An unavailable/missing result never removes or rearms the selected original. */
    fun recoverCreation(token: NavigationToken) {
        if (!creationActionAvailable(token)) return
        val original = state.value.creation.original ?: return
        launchCreationWork(LocalAdministrationBusy.RECOVERING) { ticket ->
            val result = creationGateway.lookup(original)
            if (current(ticket)) adoptCreationRecovery(result, original)
        }
    }

    fun stopCreation(token: NavigationToken) {
        if (!creationActionAvailable(token)) return
        val selected = state.value.creation.displayed?.takeUnless { it.terminal } ?: return
        launchCreationWork(LocalAdministrationBusy.CANCELLING) { ticket ->
            val result = creationGateway.stop(selected.original)
            if (current(ticket)) {
                adoptCreationControl(result, selected.original)
                runtime.notifyPendingChanged()
            }
        }
    }

    fun cancelCreation(token: NavigationToken) {
        if (!creationActionAvailable(token)) return
        val selected = state.value.creation.displayed?.takeIf {
            it.phase == LocalEmployeeCreationPhase.DISPATCHED && it.stopRequested } ?: return
        launchCreationWork(LocalAdministrationBusy.CANCELLING) { ticket ->
            val result = creationGateway.cancel(selected.original)
            if (current(ticket)) {
                adoptCreationRecovery(result, selected.original)
                runtime.notifyPendingChanged()
            }
        }
    }

    fun acknowledgeCreation(token: NavigationToken) {
        if (!creationActionAvailable(token)) return
        val selected = state.value.creation.displayed?.takeIf { it.terminal } ?: return
        val wasApplied = selected.phase == LocalEmployeeCreationPhase.APPLIED
        val targetActorId = selected.original.actorId
        val needsCashCustody = wasApplied && runCatching {
            grantsNeedCashCustody(selected.original.copyRequestedDefinition().definition.policy.grants)
        }.getOrDefault(false)
        mutableState.update {
            it.copy(
                creation = it.creation.copy(
                    acknowledgementAttempted = true,
                    terminalBeforeAcknowledgement = true,
                ),
            )
        }
        launchCreationWork(LocalAdministrationBusy.ACKNOWLEDGING) { ticket ->
            val result = creationGateway.acknowledge(selected.original)
            if (current(ticket)) {
                adoptCreationControl(result, selected.original)
                if (result is LocalEmployeeCreationControlResult.AcknowledgedTerminal) {
                    if (wasApplied) runtime.notifyBranchDataMutated()
                    if (needsCashCustody && canConfigureCashHandling) {
                        ensureCashCustodianConfiguredUi(
                            workflows = session.workflows,
                            actorId = targetActorId,
                            ensureDefaultDrawer = true,
                        )
                    }
                }
                runtime.notifyPendingChanged()
            }
        }
    }

    private fun creationActionAvailable(token: NavigationToken): Boolean = accepts(token) &&
        !state.value.working && !state.value.passwordEntryOpen && !state.value.creation.passwordEntryOpen && creationGateway.configured &&
        state.value.query.directory == LocalAdministrationDirectory.ACCOUNTS

    private fun launchCreationWork(kind: LocalAdministrationBusy, secret: CharArray? = null, block: suspend (Ticket) -> Unit) {
        mutableState.update { it.copy(creation = it.creation.copy(problem = null, observation = null)) }
        launchWork(kind, secret = secret, failed = { creationFailed(LocalServiceProblem.UNAVAILABLE) }, block = block)
    }

    private fun adoptCreationPending(result: LocalEmployeeCreationPendingResult) {
        when (result) {
            is LocalEmployeeCreationPendingResult.Unavailable -> creationFailed(result.problem)
            is LocalEmployeeCreationPendingResult.Available -> {
                val before = state.value.creation
                val selected = result.operation
                if (selected != null && (selected.original.operatorId != operatorId ||
                    selected.original.scope.companyId != session.display.companyId ||
                    selected.original.scope.branchId != session.display.branchId)) {
                    creationFailed(LocalServiceProblem.STORAGE_UNCERTAIN)
                    return
                }
                if (before.original == null) {
                    mutableState.update {
                        it.copy(
                            creation = LocalEmployeeCreationWorkspace(
                                original = selected?.original,
                                pending = selected,
                                loaded = true,
                                restricted = false,
                            ),
                        )
                    }
                } else if (selected != null && sameEmployeeCreationOriginal(before.original, selected.original)) {
                    adoptCreationKnown(selected, before.original)
                } else if (selected == null && before.acknowledgementAttempted && before.terminalBeforeAcknowledgement) {
                    // Only a previously selected terminal record plus its explicit local ACK
                    // can use this current local absence to retire presentation custody.
                    mutableState.update {
                        it.copy(
                            creation = LocalEmployeeCreationWorkspace(
                                loaded = true,
                                restricted = false,
                                observation = LocalEmployeeCreationObservation.TERMINAL_ACKNOWLEDGED,
                            ),
                        )
                    }
                } else {
                    // Do not replace an unresolved original with another journal row, or
                    // turn local absence into server rollback/cancellation/redispatch.
                    creationFailed(LocalServiceProblem.STORAGE_UNCERTAIN)
                }
            }
        }
    }

    private fun adoptCreationKnown(selected: LocalEmployeeCreationPending, original: LocalDelegatedEmployeeCreationV1) {
        val before = state.value.creation
        if (before.original?.let { sameEmployeeCreationOriginal(it, original) } != true ||
            !sameEmployeeCreationOriginal(selected.original, original)) {
            creationFailed(LocalServiceProblem.STORAGE_UNCERTAIN)
            return
        }
        mutableState.update {
            it.copy(
                creation = it.creation.copy(
                    pending = selected,
                    loaded = true,
                    restricted = false,
                    problem = null,
                    observation = null,
                ),
            )
        }
    }

    private fun adoptCreationRecovery(result: LocalEmployeeCreationRecoveryResult, original: LocalDelegatedEmployeeCreationV1) {
        when (result) {
            is LocalEmployeeCreationRecoveryResult.Known -> adoptCreationKnown(result.operation, original)
            is LocalEmployeeCreationRecoveryResult.NotObserved -> {
                if (result.requestId != original.requestId) creationFailed(LocalServiceProblem.STORAGE_UNCERTAIN)
                else mutableState.update {
                    it.copy(creation = it.creation.copy(problem = null, observation = LocalEmployeeCreationObservation.NOT_OBSERVED))
                }
            }
            LocalEmployeeCreationRecoveryResult.NoLocalOriginal -> creationFailed(LocalServiceProblem.UNAVAILABLE)
            is LocalEmployeeCreationRecoveryResult.Unresolved -> creationFailed(
                if (result.requestId == original.requestId) result.problem else LocalServiceProblem.STORAGE_UNCERTAIN)
        }
    }

    private fun adoptCreationControl(result: LocalEmployeeCreationControlResult, original: LocalDelegatedEmployeeCreationV1) {
        when (result) {
            is LocalEmployeeCreationControlResult.Retained -> adoptCreationKnown(result.operation, original)
            LocalEmployeeCreationControlResult.RemovedPrepared -> mutableState.update {
                it.copy(
                    creation = LocalEmployeeCreationWorkspace(
                        loaded = true,
                        restricted = false,
                        observation = LocalEmployeeCreationObservation.PREPARED_REMOVED,
                    ),
                )
            }
            LocalEmployeeCreationControlResult.AcknowledgedTerminal -> mutableState.update {
                it.copy(
                    creation = LocalEmployeeCreationWorkspace(
                        loaded = true,
                        restricted = false,
                        observation = LocalEmployeeCreationObservation.TERMINAL_ACKNOWLEDGED,
                    ),
                )
            }
            LocalEmployeeCreationControlResult.NoLocalOriginal -> creationFailed(LocalServiceProblem.UNAVAILABLE)
            is LocalEmployeeCreationControlResult.Refused -> creationFailed(LocalServiceProblem.INVALID_INPUT)
            is LocalEmployeeCreationControlResult.NotPrepared -> creationFailed(result.problem)
            is LocalEmployeeCreationControlResult.Unresolved -> creationFailed(
                if (result.requestId == original.requestId) result.problem else LocalServiceProblem.STORAGE_UNCERTAIN)
        }
    }

    private fun creationFailed(problem: LocalServiceProblem) {
        mutableState.update {
            it.copy(
                creation = it.creation.copy(
                    pending = null,
                    loaded = false,
                    restricted = true,
                    problem = problem,
                    observation = null,
                    context = null,
                    passwordEntryOpen = false,
                ),
            )
        }
        handleSessionProblem(problem)
    }

    /** A bounded navigation hint from this exact displayed detail, never an effect permit. */
    fun employeePolicyTarget(displayed: LocalAdministrationView, token: NavigationToken):
        LocalSetupEmployeePolicyTarget? {
        if (!accepts(token) || !state.value.canPrepare || state.value.passwordEntryOpen || state.value.creationOwnsInput ||
            state.value.view !== displayed || displayed.directory != LocalAdministrationDirectory.ACCOUNTS) return null
        val detail = displayed.accountDetail ?: return null
        val account = detail.account
        if (state.value.query.targetId != account.actorId || detail.policy.scope != displayed.scope ||
            detail.policy.actorId != account.actorId || detail.policy.revision != account.policyRevision ||
            account.policyRevision.value == Long.MAX_VALUE) return null
        return LocalSetupEmployeePolicyTarget(displayed.scope, account.actorId, account.policyRevision, account.login.value)
    }

    fun refresh(
        token: NavigationToken,
        firstPage: Boolean = false,
        nextPage: Boolean = false,
        silent: Boolean = false,
    ) {
        if (!accepts(token) || state.value.working || state.value.passwordEntryOpen || state.value.creationOwnsInput) return
        val query = when {
            firstPage -> LocalAdministrationQuery(state.value.query.directory)
            nextPage -> state.value.query.copy(cursor = state.value.view?.next ?: return)
            else -> state.value.query.copy(cursor = null)
        }
        read(query, preserveView = silent)
    }

    fun select(targetId: DomainId, displayed: LocalAdministrationView, token: NavigationToken) {
        if (!accepts(token) || state.value.working || state.value.passwordEntryOpen || state.value.creationOwnsInput || state.value.view !== displayed) return
        val present = when (displayed.directory) {
            LocalAdministrationDirectory.ACCOUNTS -> displayed.accounts.any { it.actorId == targetId }
            LocalAdministrationDirectory.DEVICES -> displayed.devices.any { it.deviceId == targetId }
        }
        if (present) read(LocalAdministrationQuery(displayed.directory, targetId = targetId))
    }

    fun changeTarget(value: String, token: NavigationToken) {
        if (accepts(token) && !state.value.working && !state.value.passwordEntryOpen && value.length <= 36)
            mutableState.update { it.copy(targetInput = value, invalidTarget = false) }
    }

    /** An exact target can be authorized even when the operator may not enumerate the directory. */
    fun selectExactTarget(token: NavigationToken) {
        if (!accepts(token) || state.value.working || state.value.passwordEntryOpen || state.value.creationOwnsInput) return
        val id = try { DomainId(state.value.targetInput) } catch (_: IllegalArgumentException) {
            mutableState.update { it.copy(invalidTarget = true) }
            return
        }
        read(LocalAdministrationQuery(state.value.query.directory, targetId = id))
    }

    private fun read(
        query: LocalAdministrationQuery,
        preserveView: Boolean = false,
        refreshRoleTemplates: Boolean = false,
    ) {
        val targetChanged = query.targetId != state.value.cashCustodianActorId ||
            query.directory != LocalAdministrationDirectory.ACCOUNTS
        if (!preserveView || targetChanged) {
            cashCustodianProbeJob?.cancel()
            cashCustodianProbeJob = null
        }
        mutableState.update {
            val nextCustodianActorId = if (query.directory == LocalAdministrationDirectory.ACCOUNTS) query.targetId else null
            val nextCustodianState = when {
                nextCustodianActorId == null || !canConfigureCashHandling -> EmployeeCashCustodianState.UNKNOWN
                preserveView && !targetChanged && it.cashCustodianActorId == nextCustodianActorId -> it.cashCustodianState
                else -> EmployeeCashCustodianState.LOADING
            }
            it.copy(
                query = query,
                view = if (preserveView) it.view else null,
                readProblem = null,
                reconnectingFromOffline = it.readProblem in connectivityReadProblems,
                restartRequired = false,
                targetInput = query.targetId?.value.orEmpty(),
                invalidTarget = false,
                lastDirectSuccess = if (preserveView) it.lastDirectSuccess else null,
                cashHandlingNotice = if (preserveView) it.cashHandlingNotice else null,
                cashCustodianActorId = nextCustodianActorId,
                cashCustodianState = nextCustodianState,
            )
        }
        launchWork(LocalAdministrationBusy.READING) { ticket ->
            val result = gateway.read(query)
            if (current(ticket)) adoptRead(result)
            if (current(ticket) && refreshRoleTemplates &&
                query.directory == LocalAdministrationDirectory.ACCOUNTS &&
                roleTemplatesGateway.configured &&
                result is LocalAdministrationReadResult.Available
            ) {
                val includeArchived = state.value.roleTemplates.includeArchived
                val listed = roleTemplatesGateway.listTemplates(includeArchived = includeArchived)
                if (current(ticket)) adoptRoleTemplateList(listed, includeArchived)
            }
        }
    }

    private fun buildCommand(
        action: LocalAdministrationAction,
        displayed: LocalAdministrationView,
        sessionId: DomainId?,
    ): LocalAdministrationCommand? = if (action == LocalAdministrationAction.REVOKE_DEVICE) {
        val device = displayed.devices.singleOrNull()?.takeIf { it.admitted } ?: return null
        if (displayed.directory != LocalAdministrationDirectory.DEVICES || sessionId != null) return null
        LocalAdministrationCommand(DomainId.random(), action, device.deviceId, device.revision)
    } else {
        val detail = displayed.accountDetail ?: return null
        if (displayed.directory != LocalAdministrationDirectory.ACCOUNTS) return null
        if (action == LocalAdministrationAction.REVOKE_SESSION) {
            if (detail.retainedSessions.none { it.sessionId == sessionId && it.status == SessionStatus.ACTIVE }) return null
        } else if (action == LocalAdministrationAction.ACTIVATE_ACCOUNT) {
            if (detail.account.enabled || detail.account.credentialPresent || detail.account.actorId == operatorId ||
                sessionId != null || detail.retainedSessions.any { it.status == SessionStatus.ACTIVE }) return null
        } else if (action == LocalAdministrationAction.REACTIVATE_ACCOUNT) {
            if (detail.account.enabled || !detail.account.credentialPresent || detail.account.actorId == operatorId ||
                sessionId != null || detail.retainedSessions.any { it.status == SessionStatus.ACTIVE }) return null
        } else if (!detail.account.enabled || sessionId != null) return null
        LocalAdministrationCommand(DomainId.random(), action, detail.account.actorId, detail.account.accountRevision,
            sessionId, detail.account.credentialRevision.takeIf { action.requiresNewPassword },
            if (action == LocalAdministrationAction.REACTIVATE_ACCOUNT) LocalAdministrationReactivationRevisions(
                detail.account.credentialRevision, detail.account.policyRevision, detail.account.configurationRevision) else null,
            if (action == LocalAdministrationAction.ACTIVATE_ACCOUNT) LocalAdministrationActivationRevisions(
                detail.account.policyRevision, detail.account.configurationRevision) else null)
    }

    fun prepare(action: LocalAdministrationAction, displayed: LocalAdministrationView, token: NavigationToken,
        sessionId: DomainId? = null) {
        if (!accepts(token) || !state.value.canPrepare || state.value.view !== displayed || state.value.query.targetId == null) return
        val command = buildCommand(action, displayed, sessionId) ?: return
        mutableState.update {
            it.copy(
                original = command,
                pending = null,
                operationProblem = null,
                preparationUncertain = true,
                acknowledgementAttempted = false,
                lastDirectSuccess = null,
            )
        }
        prepareOriginal(command)
    }

    /**
     * 1-click confirmed admin action: prepares, submits (with transient password if required),
     * and auto-acknowledges terminal APPLIED outcome, then refreshes the current view. If any
     * step is interrupted or fails, the exact original remains retained for recovery.
     */
    fun executeDirectAdminAction(
        action: LocalAdministrationAction,
        displayed: LocalAdministrationView,
        token: NavigationToken,
        sessionId: DomainId? = null,
        password: CharArray? = null,
    ) {
        var owned: CharArray? = null
        try {
            if (!accepts(token) || !state.value.canPrepare || state.value.view !== displayed || state.value.query.targetId == null) return
            val secretRequired = action.requiresNewPassword
            if (secretRequired != (password != null) || (secretRequired && password!!.size !in 4..1024)) return
            val command = buildCommand(action, displayed, sessionId) ?: return
            owned = password?.copyOf()
            val input = owned
            mutableState.update {
                it.copy(
                    original = command,
                    pending = null,
                    operationProblem = null,
                    preparationUncertain = true,
                    acknowledgementAttempted = false,
                    passwordEntryOpen = false,
                    lastDirectSuccess = null,
                )
            }
            launchWork(LocalAdministrationBusy.SUBMITTING, secret = input) { ticket ->
                val prepared = gateway.prepare(command)
                if (!current(ticket)) return@launchWork
                adopt(prepared, command, allowNotPrepared = true)
                if (prepared !is LocalAdministrationResult.Known || prepared.operation.terminal || prepared.operation.cancellationRequested) {
                    runtime.notifyPendingChanged()
                    return@launchWork
                }
                val submitted = gateway.submit(command.requestId, input)
                if (!current(ticket)) return@launchWork
                adopt(submitted, command)
                if (submitted !is LocalAdministrationResult.Known || !submitted.operation.terminal) {
                    runtime.notifyPendingChanged()
                    return@launchWork
                }
                if (submitted.operation.phase == LocalAdministrationPhase.APPLIED) {
                    runtime.notifyBranchDataMutated()
                    mutableState.update { it.copy(acknowledgementAttempted = true) }
                    val acknowledged = gateway.acknowledge(command.requestId)
                    if (!current(ticket)) return@launchWork
                    if (acknowledged) {
                        mutableState.update { current ->
                            current.copy(
                                original = null,
                                pending = null,
                                pendingLoaded = true,
                                pendingProblem = null,
                                operationProblem = null,
                                acknowledgementAttempted = false,
                                originalDetailsRestricted = false,
                                lastDirectSuccess = action,
                            )
                        }
                        val refreshed = gateway.read(state.value.query)
                        if (current(ticket)) adoptRead(refreshed)
                    } else {
                        mutableState.update { current ->
                            current.copy(operationProblem = LocalServiceProblem.STORAGE_UNCERTAIN, view = null)
                        }
                    }
                }
                runtime.notifyPendingChanged()
            }
            owned = null
        } finally {
            password?.fill('\u0000')
            owned?.fill('\u0000')
        }
    }

    /** Uncertain staging is retried only with the exact metadata and ID already selected. */
    fun retryPreparation(token: NavigationToken) {
        if (!accepts(token) || state.value.working || !state.value.preparationUncertain) return
        prepareOriginal(state.value.original ?: return)
    }

    private fun prepareOriginal(command: LocalAdministrationCommand) {
        launchWork(LocalAdministrationBusy.PREPARING) { ticket ->
            val result = gateway.prepare(command)
            if (current(ticket)) {
                adopt(result, command)
                runtime.notifyPendingChanged()
            }
        }
    }

    fun openPasswordEntry(token: NavigationToken) {
        if (!accepts(token) || !state.value.canSubmit || state.value.original?.action?.requiresNewPassword != true) return
        mutableState.update { it.copy(passwordEntryOpen = true) }
        syncGuard()
    }

    fun closePasswordEntry(token: NavigationToken) {
        if (!accepts(token) || state.value.working) return
        mutableState.update { it.copy(passwordEntryOpen = false) }
        syncGuard()
    }

    /** Consumes input on every path; completion cleanup also covers a never-started coroutine. */
    fun submit(token: NavigationToken, password: CharArray? = null) {
        var owned: CharArray? = null
        try {
            if (!accepts(token) || !state.value.canSubmit) return
            val original = state.value.original ?: return
            val secretRequired = original.action.requiresNewPassword
            if (secretRequired != (password != null) || (secretRequired && (!state.value.passwordEntryOpen || password!!.size !in 4..1024))) return
            owned = password?.copyOf()
            mutableState.update { it.copy(passwordEntryOpen = false, operationProblem = null) }
            val input = owned
            launchWork(LocalAdministrationBusy.SUBMITTING, secret = input) { ticket ->
                val result = gateway.submit(original.requestId, input)
                if (current(ticket)) {
                    adopt(result, original)
                    if (result is LocalAdministrationResult.Known && result.operation.phase == LocalAdministrationPhase.APPLIED) {
                        runtime.notifyBranchDataMutated()
                    }
                    runtime.notifyPendingChanged()
                }
            }
            owned = null // The job/completion hook now owns this transient copy.
        } finally { password?.fill('\u0000'); owned?.fill('\u0000') }
    }

    fun recover(token: NavigationToken) {
        if (!accepts(token) || state.value.working || state.value.passwordEntryOpen || state.value.creationOwnsInput) return
        val original = state.value.original
        launchWork(LocalAdministrationBusy.RECOVERING) { ticket ->
            if (original == null || state.value.acknowledgementAttempted) {
                val result = gateway.pending()
                if (current(ticket)) adoptPending(result)
            } else {
                val result = gateway.lookup(original.requestId)
                if (current(ticket)) adopt(result, original)
            }
        }
    }

    fun cancel(token: NavigationToken) {
        if (!accepts(token) || state.value.working || state.value.passwordEntryOpen || state.value.creationOwnsInput || state.value.originalDetailsRestricted || state.value.pending?.terminal == true) return
        val original = state.value.original ?: return
        launchWork(LocalAdministrationBusy.CANCELLING) { ticket ->
            val result = gateway.cancel(original.requestId)
            if (current(ticket)) {
                adopt(result, original)
                runtime.notifyPendingChanged()
            }
        }
    }

    fun acknowledge(token: NavigationToken) {
        if (!accepts(token) || state.value.working || state.value.creationOwnsInput || state.value.pending?.terminal != true || state.value.operationProblem != null) return
        val original = state.value.original ?: return
        val wasApplied = state.value.pending?.phase == LocalAdministrationPhase.APPLIED
        mutableState.update { it.copy(acknowledgementAttempted = true) }
        launchWork(LocalAdministrationBusy.ACKNOWLEDGING) { ticket ->
            val acknowledged = gateway.acknowledge(original.requestId)
            if (current(ticket)) {
                if (acknowledged && wasApplied) {
                    runtime.notifyBranchDataMutated()
                }
                // Old target revisions are not reused after an applied operation or an uncertain ACK.
                mutableState.update { current ->
                    if (acknowledged) {
                        current.copy(
                            original = null,
                            pending = null,
                            pendingLoaded = true,
                            pendingProblem = null,
                            operationProblem = null,
                            acknowledgementAttempted = false,
                            originalDetailsRestricted = false,
                            view = null,
                        )
                    } else {
                        current.copy(operationProblem = LocalServiceProblem.STORAGE_UNCERTAIN, view = null)
                    }
                }
                runtime.notifyPendingChanged()
            }
        }
    }

    private fun adoptPending(result: LocalAdministrationPendingResult) {
        mutableState.update { current ->
            when (result) {
                is LocalAdministrationPendingResult.Available -> {
                    val previous = current.original
                    // Absence from a refresh never erases a known uncertain, nonterminal intent.
                    if (result.operation == null && previous != null && !current.acknowledgementAttempted) {
                        current.copy(pendingLoaded = true, pendingProblem = null, operationProblem = LocalServiceProblem.STORAGE_UNCERTAIN)
                    } else {
                        current.copy(
                            pendingLoaded = true,
                            pendingProblem = null,
                            original = result.operation?.command,
                            pending = result.operation,
                            operationProblem = null,
                            preparationUncertain = false,
                            acknowledgementAttempted = false,
                            originalDetailsRestricted = false,
                        )
                    }
                }
                is LocalAdministrationPendingResult.Unavailable -> current.copy(pendingLoaded = false, pendingProblem = result.problem)
            }
        }
        if (result is LocalAdministrationPendingResult.Unavailable) handleSessionProblem(result.problem)
    }

    private fun adopt(
        result: LocalAdministrationResult,
        expected: LocalAdministrationCommand,
        allowNotPrepared: Boolean = false,
    ) {
        mutableState.update { current ->
            when (result) {
                is LocalAdministrationResult.Known -> {
                    check(result.operation.command == expected)
                    current.copy(
                        original = expected,
                        pending = result.operation,
                        pendingLoaded = true,
                        pendingProblem = null,
                        operationProblem = null,
                        preparationUncertain = false,
                        originalDetailsRestricted = false,
                        view = if (result.operation.terminal) null else current.view,
                    )
                }
                is LocalAdministrationResult.NotPrepared -> {
                    check(current.busy == LocalAdministrationBusy.PREPARING || allowNotPrepared)
                    current.copy(
                        original = null,
                        pending = null,
                        preparationUncertain = false,
                        operationProblem = result.problem,
                        originalDetailsRestricted = false,
                        view = null,
                    )
                }
                is LocalAdministrationResult.Unresolved -> {
                    check(result.requestId == expected.requestId)
                    current.copy(operationProblem = result.problem, view = null)
                }
            }
        }
        when (result) {
            is LocalAdministrationResult.Unresolved -> handleSessionProblem(result.problem)
            is LocalAdministrationResult.NotPrepared -> handleSessionProblem(result.problem)
            else -> Unit
        }
    }

    private fun adoptRead(result: LocalAdministrationReadResult) {
        if (result is LocalAdministrationReadResult.Available) {
            loadedBranchDataVersion = runtime.branchDataVersion.value
        }
        val detailActorId = (result as? LocalAdministrationReadResult.Available)
            ?.view
            ?.takeIf { it.directory == LocalAdministrationDirectory.ACCOUNTS }
            ?.accountDetail
            ?.account
            ?.actorId
        if (detailActorId == null) {
            cashCustodianProbeJob?.cancel()
            cashCustodianProbeJob = null
        }
        mutableState.update { current ->
            when (result) {
                is LocalAdministrationReadResult.Available -> {
                    val nextCustodianState = when {
                        detailActorId == null || !canConfigureCashHandling -> EmployeeCashCustodianState.UNKNOWN
                        current.cashCustodianActorId == detailActorId &&
                            current.cashCustodianState == EmployeeCashCustodianState.ENABLED -> EmployeeCashCustodianState.ENABLED
                        else -> EmployeeCashCustodianState.LOADING
                    }
                    if (current.view == result.view &&
                        current.readProblem == null &&
                        !current.reconnectingFromOffline &&
                        !current.restartRequired &&
                        current.cashCustodianActorId == detailActorId &&
                        current.cashCustodianState == nextCustodianState
                    ) {
                        current
                    } else {
                        current.copy(
                            view = result.view,
                            readProblem = null,
                            reconnectingFromOffline = false,
                            restartRequired = false,
                            cashCustodianActorId = detailActorId,
                            cashCustodianState = nextCustodianState,
                        )
                    }
                }
                LocalAdministrationReadResult.StaleSnapshot -> current.copy(
                    view = null,
                    readProblem = null,
                    reconnectingFromOffline = false,
                    restartRequired = true,
                    cashCustodianActorId = null,
                    cashCustodianState = EmployeeCashCustodianState.UNKNOWN,
                )
                else -> current.copy(
                    view = null,
                    reconnectingFromOffline = false,
                    restartRequired = false,
                    cashCustodianActorId = null,
                    cashCustodianState = EmployeeCashCustodianState.UNKNOWN,
                    readProblem = when (result) {
                        LocalAdministrationReadResult.Denied -> LocalServiceProblem.DENIED
                        LocalAdministrationReadResult.StorageUncertain -> LocalServiceProblem.STORAGE_UNCERTAIN
                        LocalAdministrationReadResult.Busy -> LocalServiceProblem.RETRY_LATER
                        else -> LocalServiceProblem.UNAVAILABLE
                    },
                )
            }
        }
        if (detailActorId != null && canConfigureCashHandling) {
            probeEmployeeCashCustodian(detailActorId, activation)
        }
        if (result == LocalAdministrationReadResult.Denied) handleSessionProblem(LocalServiceProblem.DENIED)
    }

    private fun probeEmployeeCashCustodian(targetActorId: DomainId, generation: Long) {
        cashCustodianProbeJob?.cancel()
        if (!current(generation) || !canConfigureCashHandling) return
        cashCustodianProbeJob = scope.launch {
            val resolvedState = try {
                resolveEmployeeCashCustodianState(targetActorId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                EmployeeCashCustodianState.UNKNOWN
            }
            if (!current(generation)) return@launch
            mutableState.update { current ->
                if (current.view?.accountDetail?.account?.actorId != targetActorId) {
                    current
                } else {
                    val effective = if (resolvedState == EmployeeCashCustodianState.UNKNOWN &&
                        current.cashCustodianActorId == targetActorId &&
                        current.cashCustodianState == EmployeeCashCustodianState.ENABLED
                    ) {
                        EmployeeCashCustodianState.ENABLED
                    } else {
                        resolvedState
                    }
                    current.copy(
                        cashCustodianActorId = targetActorId,
                        cashCustodianState = effective,
                    )
                }
            }
        }
    }

    private suspend fun resolveEmployeeCashCustodianState(targetActorId: DomainId): EmployeeCashCustodianState {
        var cursor: String? = null
        var pagesRead = 0
        var sawAuthoritativeRead = false
        do {
            val read = session.workflows.read(
                LocalWorkflowQuery(LocalWorkflow.CASH, search = "custodians", cursor = cursor),
            )
            when (read) {
                is LocalReadResult.Available -> {
                    sawAuthoritativeRead = true
                    val matchingRecord = read.page.records.firstOrNull {
                        it.reference.kind == LocalRecordKind.CUSTODIAN &&
                            it.reference.id == targetActorId &&
                            it.reference.revision != null
                    }
                    if (matchingRecord != null) {
                        val inactive = matchingRecord.status?.english?.equals("Disabled", ignoreCase = true) == true ||
                            matchingRecord.status?.english?.equals("Inactive", ignoreCase = true) == true
                        return if (inactive) EmployeeCashCustodianState.DISABLED else EmployeeCashCustodianState.ENABLED
                    }
                    cursor = read.page.nextCursor
                    pagesRead++
                }
                is LocalReadResult.Unavailable -> {
                    return if (read.problem == LocalServiceProblem.DENIED && !sawAuthoritativeRead) {
                        EmployeeCashCustodianState.UNKNOWN
                    } else {
                        EmployeeCashCustodianState.UNKNOWN
                    }
                }
            }
        } while (cursor != null && pagesRead < 8)
        return if (sawAuthoritativeRead) EmployeeCashCustodianState.DISABLED else EmployeeCashCustodianState.UNKNOWN
    }

    private fun handleSessionProblem(problem: LocalServiceProblem) {
        if (problem == LocalServiceProblem.DENIED) mutableState.update { current ->
            current.copy(
                query = LocalAdministrationQuery(current.query.directory),
                view = null,
                targetInput = "",
                invalidTarget = false,
                readProblem = problem,
                reconnectingFromOffline = false,
                restartRequired = false,
                // A denied observation cannot erase or acknowledge an already selected original.
                // Its exact metadata stays negative recovery custody; only an authorized original
                // lookup may expose it again. Directory recovery alone does not restore that grant.
                pending = null,
                pendingLoaded = false,
                pendingProblem = problem,
                operationProblem = problem,
                originalDetailsRestricted = true,
                preparationUncertain = false,
                passwordEntryOpen = false,
                creation = current.creation.copy(
                    pending = null,
                    loaded = false,
                    restricted = true,
                    problem = problem,
                    observation = null,
                    target = null,
                    context = null,
                    passwordEntryOpen = false,
                ),
                roleTemplates = LocalRoleTemplatesWorkspace(problem = problem),
                lastDirectSuccess = null,
                cashHandlingNotice = null,
                cashCustodianActorId = null,
                cashCustodianState = EmployeeCashCustodianState.UNKNOWN,
            )
        }
        if (problem == LocalServiceProblem.SESSION_ENDED) endSession(problem)
    }

    private fun endSession(problem: LocalServiceProblem) {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { deactivate() }
        // Failed child cancellation/guard removal cannot leave the old runtime root attached.
        cleanup.attempt { runtime.localSessionEnded(session, problem) }
        cleanup.throwIfFailed()
    }

    private fun launchWork(kind: LocalAdministrationBusy, secret: CharArray? = null,
        failed: (() -> Unit)? = null, block: suspend (Ticket) -> Unit) {
        if (!current() || state.value.working) { secret?.fill('\u0000'); return }
        mutableState.update { it.copy(busy = kind) }
        syncGuard()
        val ticket = Ticket(activation, runtime.navigator.token())
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try { if (current(ticket)) block(ticket); currentCoroutineContext().ensureActive() }
            catch (cancelled: CancellationException) {
                if (backgroundCancelledJob !== job && current(ticket)) {
                    if (failed != null) failed() else unavailable(kind)
                }
                throw cancelled
            }
            catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("ui.admin", "launchWork_failed", error = failure)
                if (current(ticket)) { if (failed != null) failed() else unavailable(kind) }
            }
            finally {
                if (backgroundCancelledJob === job) {
                    backgroundCancelledJob = null
                }
                if (alive(ticket.activation) && work === job) {
                    if (!runtime.navigator.isCurrent(ticket.navigation)) {
                        mutableState.update {
                            LocalAdministrationWorkspace(
                                query = LocalAdministrationQuery(it.query.directory),
                                readProblem = LocalServiceProblem.UNAVAILABLE,
                            )
                        }
                    } else {
                        mutableState.update {
                            it.copy(
                                busy = LocalAdministrationBusy.NONE,
                                reconnectingFromOffline = if (kind == LocalAdministrationBusy.READING || kind == LocalAdministrationBusy.RECOVERING) false else it.reconnectingFromOffline,
                            )
                        }
                    }
                    work = null
                    syncGuard()
                }
            }
        }
        job.invokeOnCompletion { secret?.fill('\u0000') }
        work = job
        job.start()
    }

    private fun unavailable(kind: LocalAdministrationBusy) {
        mutableState.update { current ->
            when (kind) {
                LocalAdministrationBusy.READING -> current.copy(view = null, readProblem = LocalServiceProblem.UNAVAILABLE, reconnectingFromOffline = false)
                LocalAdministrationBusy.RECOVERING -> current.copy(view = null, pendingLoaded = false, pendingProblem = LocalServiceProblem.UNAVAILABLE, reconnectingFromOffline = false)
                else -> current.copy(view = null, passwordEntryOpen = false, operationProblem = LocalServiceProblem.UNAVAILABLE)
            }
        }
    }

    internal fun updateDirectConfirmOpen(open: Boolean) {
        directConfirmOpen = open
    }

    internal fun updatePeripheralsDirtyGuard(dirty: Boolean) {
        if (peripheralsDirty == dirty) return
        peripheralsDirty = dirty
        syncGuard()
    }

    private fun syncGuard() {
        if (!current()) return
        val desired = when {
            state.value.busy !in setOf(
                LocalAdministrationBusy.NONE,
                LocalAdministrationBusy.READING,
                LocalAdministrationBusy.RECOVERING,
            ) -> LeaveGuard.CRITICAL
            state.value.passwordEntryOpen || state.value.creation.passwordEntryOpen || state.value.creation.target != null || peripheralsDirty -> LeaveGuard.DIRTY
            else -> LeaveGuard.CLEAN // Durable pending metadata survives navigation; no secret does.
        }
        if (desired == guardKind) return
        if (desired == LeaveGuard.CLEAN) removeGuard()
        else { guard = runtime.navigator.registerGuard(owner.entryId, desired); guardKind = if (guard == null) LeaveGuard.CLEAN else desired }
    }

    fun refreshRoleTemplates(token: NavigationToken, includeArchived: Boolean = state.value.roleTemplates.includeArchived) {
        if (!roleTemplateActionAvailable(token)) return
        mutableState.update {
            it.copy(
                roleTemplates = it.roleTemplates.copy(
                    includeArchived = includeArchived,
                    problem = null,
                    rejectedCode = null,
                ),
            )
        }
        launchWork(LocalAdministrationBusy.READING, failed = { roleTemplateFailed(LocalServiceProblem.UNAVAILABLE) }) { ticket ->
            val result = roleTemplatesGateway.listTemplates(includeArchived = includeArchived)
            if (current(ticket)) adoptRoleTemplateList(result, includeArchived)
        }
    }

    fun saveRoleTemplate(
        token: NavigationToken,
        template: BranchRoleTemplateV1,
        expectedRevision: Revision?,
    ) {
        if (!roleTemplateActionAvailable(token)) return
        mutableState.update {
            it.copy(
                roleTemplates = it.roleTemplates.copy(
                    problem = null,
                    rejectedCode = null,
                    lastSavedTemplateId = null,
                ),
            )
        }
        val operationId = OperationId.random()
        launchWork(LocalAdministrationBusy.SUBMITTING, failed = { roleTemplateFailed(LocalServiceProblem.UNAVAILABLE) }) { ticket ->
            when (val result = roleTemplatesGateway.upsertTemplate(operationId, template, expectedRevision)) {
                is LocalRoleTemplateWriteResult.Saved -> if (current(ticket)) {
                    runtime.notifyBranchDataMutated()
                    val includeArchived = state.value.roleTemplates.includeArchived
                    val listed = roleTemplatesGateway.listTemplates(includeArchived = includeArchived)
                    if (current(ticket)) {
                        adoptRoleTemplateList(listed, includeArchived)
                        mutableState.update {
                            it.copy(
                                roleTemplates = it.roleTemplates.copy(
                                    lastSavedTemplateId = result.template.templateId,
                                    rejectedCode = null,
                                ),
                            )
                        }
                    }
                }
                is LocalRoleTemplateWriteResult.Rejected -> if (current(ticket)) {
                    mutableState.update {
                        it.copy(roleTemplates = it.roleTemplates.copy(rejectedCode = result.code))
                    }
                }
                is LocalRoleTemplateWriteResult.Unavailable -> if (current(ticket)) {
                    roleTemplateFailed(result.problem)
                }
            }
        }
    }

    fun archiveRoleTemplate(
        token: NavigationToken,
        templateId: DomainId,
        expectedRevision: Revision,
    ) {
        if (!roleTemplateActionAvailable(token)) return
        mutableState.update {
            it.copy(
                roleTemplates = it.roleTemplates.copy(
                    problem = null,
                    rejectedCode = null,
                    lastSavedTemplateId = null,
                ),
            )
        }
        val operationId = OperationId.random()
        launchWork(LocalAdministrationBusy.SUBMITTING, failed = { roleTemplateFailed(LocalServiceProblem.UNAVAILABLE) }) { ticket ->
            when (val result = roleTemplatesGateway.archiveTemplate(operationId, templateId, expectedRevision)) {
                is LocalRoleTemplateWriteResult.Saved -> if (current(ticket)) {
                    runtime.notifyBranchDataMutated()
                    val includeArchived = state.value.roleTemplates.includeArchived
                    val listed = roleTemplatesGateway.listTemplates(includeArchived = includeArchived)
                    if (current(ticket)) {
                        adoptRoleTemplateList(listed, includeArchived)
                        mutableState.update {
                            it.copy(
                                roleTemplates = it.roleTemplates.copy(
                                    lastSavedTemplateId = result.template.templateId,
                                    rejectedCode = null,
                                ),
                            )
                        }
                    }
                }
                is LocalRoleTemplateWriteResult.Rejected -> if (current(ticket)) {
                    mutableState.update {
                        it.copy(roleTemplates = it.roleTemplates.copy(rejectedCode = result.code))
                    }
                }
                is LocalRoleTemplateWriteResult.Unavailable -> if (current(ticket)) {
                    roleTemplateFailed(result.problem)
                }
            }
        }
    }

    fun applyRoleTemplateToSelectedEmployee(
        token: NavigationToken,
        displayed: LocalAdministrationView,
        template: BranchRoleTemplateV1,
        additionalGrants: List<BranchRoleGrantTemplateV1> = emptyList(),
        revokedPermissions: Set<Permission> = emptySet(),
    ) {
        if (!roleTemplateActionAvailable(token) || state.value.view !== displayed ||
            displayed.directory != LocalAdministrationDirectory.ACCOUNTS || template.archived
        ) return
        val detail = displayed.accountDetail ?: return
        val targetActorId = detail.account.actorId
        if (targetActorId == operatorId || detail.policy.revision.value == Long.MAX_VALUE) return
        val nextPolicy = try {
            BranchRolePolicyComposerV1.composeNextPolicy(
                scope = displayed.scope,
                actorId = targetActorId,
                previousPolicyRevision = detail.policy.revision,
                roleTemplate = template,
                additionalGrants = additionalGrants,
                revokedPermissions = revokedPermissions,
                throttlePolicy = detail.policy.throttlePolicy,
                employeeCreationConfiguration = detail.policy.employeeCreationConfiguration,
            )
        } catch (_: IllegalArgumentException) {
            roleTemplateFailed(LocalServiceProblem.INVALID_INPUT)
            return
        }
        val requestId = DomainId.random()
        mutableState.update {
            it.copy(roleTemplates = it.roleTemplates.copy(problem = null, rejectedCode = null))
        }
        launchWork(LocalAdministrationBusy.SUBMITTING, failed = { roleTemplateFailed(LocalServiceProblem.UNAVAILABLE) }) { ticket ->
            when (val result = roleTemplatesGateway.updateEmployeePolicy(requestId, nextPolicy)) {
                is LocalEmployeePolicyUpdateResult.Applied -> if (current(ticket)) {
                    runtime.notifyBranchDataMutated()
                    mutableState.update {
                        it.copy(
                            roleTemplates = it.roleTemplates.copy(
                                problem = null,
                                rejectedCode = null,
                                lastPolicyUpdateEventId = result.eventId,
                                lastPolicyUpdateActorId = targetActorId,
                                lastPolicyUpdateRevision = result.resultingRevision,
                            ),
                        )
                    }
                    val refreshed = gateway.read(state.value.query)
                    if (current(ticket)) adoptRead(refreshed)
                }
                is LocalEmployeePolicyUpdateResult.Unavailable -> if (current(ticket)) {
                    // updateEmployeePolicy may return DENIED on non-escalation refusal while the operator
                    // still holds LOCAL_ACCOUNT_ADMINISTRATION; preserve the view and surface the refusal.
                    roleTemplateFailed(result.problem, clearOnDenied = false)
                }
            }
        }
    }

    private fun roleTemplateActionAvailable(token: NavigationToken): Boolean = accepts(token) &&
        !state.value.working && !state.value.passwordEntryOpen && !state.value.creationOwnsInput &&
        roleTemplatesGateway.configured && state.value.query.directory == LocalAdministrationDirectory.ACCOUNTS

    private fun adoptRoleTemplateList(result: LocalRoleTemplateListResult, includeArchived: Boolean) {
        when (result) {
            is LocalRoleTemplateListResult.Available -> mutableState.update {
                it.copy(
                    roleTemplates = it.roleTemplates.copy(
                        loaded = true,
                        includeArchived = includeArchived,
                        templates = result.templates,
                        nextAfter = result.nextAfter,
                        problem = null,
                    ),
                )
            }
            is LocalRoleTemplateListResult.Unavailable -> roleTemplateFailed(result.problem, clearOnDenied = true)
        }
    }

    private fun roleTemplateFailed(problem: LocalServiceProblem, clearOnDenied: Boolean = true) {
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            endSession(problem)
            return
        }
        if (problem == LocalServiceProblem.DENIED && clearOnDenied) {
            handleSessionProblem(LocalServiceProblem.DENIED)
            return
        }
        mutableState.update {
            it.copy(roleTemplates = it.roleTemplates.copy(problem = problem))
        }
    }

    /**
     * Best-effort 1-click cash handling setup for an existing employee (e.g. pre-Wave-15 accounts).
     * Strictly kernel-authorized via caller's `BranchUiSession` and never leaves a pending operation.
     */
    fun enableCashHandling(displayed: LocalAdministrationView, token: NavigationToken) {
        if (!accepts(token) || !state.value.canPrepare || state.value.view !== displayed ||
            displayed.directory != LocalAdministrationDirectory.ACCOUNTS || !canConfigureCashHandling
        ) return
        val detail = displayed.accountDetail ?: return
        if (!detail.account.enabled) return
        val targetActorId = detail.account.actorId
        if (state.value.cashCustodianActorId == targetActorId &&
            state.value.cashCustodianState == EmployeeCashCustodianState.ENABLED
        ) return
        mutableState.update { it.copy(cashHandlingNotice = null) }
        launchWork(LocalAdministrationBusy.SUBMITTING) { ticket ->
            val outcome = ensureCashCustodianConfiguredUi(
                workflows = session.workflows,
                actorId = targetActorId,
                ensureDefaultDrawer = true,
            )
            if (current(ticket)) {
                val notice = when (outcome.custodianStatus) {
                    UiCashCustodianStatus.CONFIGURED -> CashHandlingEnableNotice.ENABLED
                    UiCashCustodianStatus.ALREADY_CONFIGURED -> CashHandlingEnableNotice.ALREADY_ENABLED
                    UiCashCustodianStatus.UNAUTHORIZED -> CashHandlingEnableNotice.UNAUTHORIZED
                    UiCashCustodianStatus.SKIPPED, UiCashCustodianStatus.FAILED -> CashHandlingEnableNotice.FAILED
                }
                val nowEnabled = outcome.custodianStatus == UiCashCustodianStatus.CONFIGURED ||
                    outcome.custodianStatus == UiCashCustodianStatus.ALREADY_CONFIGURED
                if (outcome.custodianStatus == UiCashCustodianStatus.CONFIGURED) {
                    runtime.notifyBranchDataMutated()
                }
                mutableState.update { current ->
                    current.copy(
                        cashHandlingNotice = notice,
                        cashCustodianActorId = if (nowEnabled) targetActorId else current.cashCustodianActorId,
                        cashCustodianState = if (nowEnabled) EmployeeCashCustodianState.ENABLED else current.cashCustodianState,
                    )
                }
                runtime.notifyPendingChanged()
            }
        }
    }

    private fun removeGuard() { guard?.let(runtime.navigator::removeGuard); guard = null; guardKind = LeaveGuard.CLEAN }
}
