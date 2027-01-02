@file:Suppress("UNCHECKED_CAST")

package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.catalog.store.setup.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** UI-only proxies; session/credential/native publication objects never leave the service. */
public class DesktopMasterEmployeeGateway internal constructor(
    private val scope: CoroutineScope,
    private val live: () -> Boolean,
    private val send: (DesktopSetupIpcWire.Frame) -> Boolean,
    private val disconnectTransport: () -> Unit,
    private val requestTimeoutMillis: Long = 120_000L,
) : BranchUiGateway {
    init { require(requestTimeoutMillis > 0L) }
    private val ids = AtomicLong()
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<IpcMessage.EmployeeReply>>()
    private class OperationUnavailable : IllegalStateException("Master operation is unavailable")
    private val active = MutableStateFlow<Session?>(null)
    private val pendingBranchChangeLock = Any()
    private var pendingBranchChange: Pair<String, Long>? = null
    override val configured: Boolean get() = live()
    override val signInSecretMaxLength: Int = 256
    internal fun reply(message: IpcMessage.EmployeeReply) { pending.remove(message.requestId)?.complete(message) }
    internal fun onBranchChange(session: String, sequence: Long) {
        val current = active.value
        if (current != null && current.matchesSession(session)) {
            current.onBranchChange(session, sequence)
        } else {
            synchronized(pendingBranchChangeLock) {
                val prev = pendingBranchChange
                if (prev == null || prev.first != session || sequence > prev.second) {
                    pendingBranchChange = session to sequence
                }
            }
        }
    }
    internal fun disconnect() {
        synchronized(pendingBranchChangeLock) { pendingBranchChange = null }
        active.value?.deny()
        pending.values.forEach { it.completeExceptionally(IllegalStateException("Master console disconnected")) }
        pending.clear()
    }
    private suspend fun request(session: String?, method: String, data: List<Any?>, vararg secrets: CharArray?): IpcMessage.EmployeeReply {
        val copies = secrets.mapNotNull { it?.copyOf() }
        secrets.forEach { it?.fill('\u0000') }
        var frame: DesktopSetupIpcWire.Frame? = null
        var transferred = false
        val id = ids.incrementAndGet()
        val result = CompletableDeferred<IpcMessage.EmployeeReply>()
        try {
            check(live())
            frame = DesktopSetupIpcWire.Frame(IpcMessage.EmployeeRequest(id, session, method,
                DesktopMasterEmployeeData.encode(data), copies.size), copies)
            pending[id] = result
            check(send(frame))
            transferred = true
            frame = null // writer owns/clears buffers after the transfer
            return withTimeoutOrNull(requestTimeoutMillis) { result.await() }
                ?: throw IllegalStateException("Master console IPC request timed out")
        } finally {
            pending.remove(id)
            frame?.clear()
            if (!transferred) copies.forEach { it.fill('\u0000') }
        }
    }
    override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> = signIn(account, secret, false)
    override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
        try {
            if (!configured) return SignInResult.Rejected(SignInFailure.NOT_CONFIGURED)
            active.value?.deny()
            val reply = request(null, "signIn", listOf(account, explicitDeviceMove), secret)
            val data = DesktopMasterEmployeeData.decode(checkNotNull(reply.payload)) as List<*>
            if (data.size == 1) return SignInResult.Rejected(data.single() as SignInFailure)
            require(data.size == 10 || data.size == 12 || data.size == 13)
            return SignInResult.Authenticated(Session(checkNotNull(reply.session), data).also { active.value = it })
        } catch (cancelled: CancellationException) { disconnectTransport(); throw cancelled }
        catch (failure: Exception) {
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "desktop.ipc.gateway",
                event = "sign_in_failed",
                error = failure,
            )
            disconnectTransport()
            return SignInResult.Rejected(SignInFailure.UNAVAILABLE)
        }
        finally { secret.fill('\u0000') }
    }
    override suspend fun cleanupStatus(): LocalClientCleanupStatus = cleanup(false)
    override suspend fun retryCleanup(): LocalClientCleanupStatus = cleanup(true)
    private suspend fun cleanup(retry: Boolean): LocalClientCleanupStatus = try {
        val reply = request(null, if (retry) "retryCleanup" else "cleanupStatus", emptyList())
        DesktopMasterEmployeeData.decode(checkNotNull(reply.payload)) as LocalClientCleanupStatus
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: Exception) {
        com.ukkera.pos.diagnostics.PosDiag.warn(
            component = "desktop.ipc.gateway",
            event = "cleanup_failed",
            fields = mapOf("retry" to retry.toString()),
            error = failure,
        )
        LocalClientCleanupStatus(false)
    }

    private inner class Session(private val correlation: String, data: List<*>) : BranchUiSession {
        @Volatile private var currentDisplay: SessionDisplayContext = data[0] as SessionDisplayContext
        override val display: SessionDisplayContext get() = currentDisplay
        private val key = MutableStateFlow(data[1] as LocalSessionAttachmentKey?)
        private val state = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        private val branchSequence = MutableStateFlow(
            synchronized(pendingBranchChangeLock) {
                val pending = pendingBranchChange
                if (pending != null && pending.first == correlation) {
                    pendingBranchChange = null
                    pending.second
                } else 0L
            },
        )
        private val checkGate = Mutex()
        private val denyLock = Any()
        override val lifecycle: StateFlow<LocalSessionLifecycle> = state
        override val branchChangeSequence: StateFlow<Long> = branchSequence
        override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> = key
        override fun isCurrent(): Boolean = active.value === this && live() && state.value == LocalSessionLifecycle.ACTIVE
        fun matchesSession(session: String): Boolean = session == correlation
        fun onBranchChange(session: String, sequence: Long) {
            synchronized(denyLock) {
                if (session != correlation || !isCurrent()) return
                if (sequence > branchSequence.value) {
                    branchSequence.value = sequence
                }
            }
        }
        fun deny() {
            synchronized(denyLock) {
                state.value = LocalSessionLifecycle.LOCKED
                key.value = null
            }
        }
        private suspend fun call(method: String, values: List<Any?> = emptyList(), vararg secrets: CharArray?): Any? {
            try {
                check(isCurrent())
                val reply = request(correlation, method, values, *secrets)
                check(reply.session == correlation && isCurrent())
                if (reply.problem == "OPERATION_UNAVAILABLE") throw OperationUnavailable()
                check(reply.problem == null)
                return DesktopMasterEmployeeData.decode(checkNotNull(reply.payload))
            } catch (cancelled: CancellationException) {
                // Navigating away from a loading view cancels its in-flight IPC read coroutine
                // without invalidating the authenticated employee session or transport framing.
                throw cancelled
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "desktop.ipc.gateway",
                    event = if (failure is OperationUnavailable) "operation_unavailable" else "call_failed_session_denied",
                    fields = mapOf("method" to method),
                    error = failure,
                )
                if (failure !is OperationUnavailable) deny()
                throw failure
            }
            finally { secrets.forEach { it?.fill('\u0000') } }
        }
        override suspend fun current(): LocalSessionCheckResult = checkCurrent("current")
        override suspend fun refresh(): LocalSessionCheckResult = checkCurrent("refresh")
        private suspend fun checkCurrent(method: String): LocalSessionCheckResult = checkGate.withLock {
            val attempted = synchronized(denyLock) {
                if (!isCurrent()) return@withLock LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED, null)
                key.value
            }
            return@withLock try {
                val result = call(method) as LocalSessionCheckResult
                if (result !is LocalSessionCheckResult.Current) {
                    val problem = (result as? LocalSessionCheckResult.Unavailable)?.problem
                    if (problem == LocalServiceProblem.RETRY_LATER) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "check_current_busy_retry_later",
                            fields = mapOf("method" to method))
                        return@withLock result
                    }
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "check_current_non_current",
                        fields = mapOf("method" to method, "result" to result::class.simpleName.orEmpty(),
                            "problem" to (problem?.name ?: "none")))
                    deny()
                } else if (method == "refresh") {
                    val next = result.attachmentKey
                    val validRotation = (attempted == null && next == null) ||
                        (attempted != null && next != null && next.ownerId == attempted.ownerId && next.generation >= attempted.generation)
                    if (!validRotation) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "refresh_invalid_rotation")
                        deny()
                        return@withLock LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED, attempted)
                    }
                    val committed = synchronized(denyLock) {
                        if (!isCurrent()) {
                            false
                        } else {
                            key.value = next
                            currentDisplay = result.display
                            true
                        }
                    }
                    if (!committed) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "refresh_denied_concurrently")
                        return@withLock LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED, null)
                    }
                    com.ukkera.pos.diagnostics.PosDiag.info("desktop.ipc.gateway", "refresh_ok",
                        fields = mapOf("generation" to (next?.generation?.toString() ?: "none")))
                } else {
                    val next = result.attachmentKey
                    val unchanged = next == attempted
                    val validSilentRotation = attempted != null && next != null &&
                        next.ownerId == attempted.ownerId && next.generation > attempted.generation
                    if (!unchanged && !validSilentRotation) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "check_current_attachment_mismatch",
                            fields = mapOf("method" to method))
                        deny()
                        return@withLock LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED, attempted)
                    }
                    val committed = synchronized(denyLock) {
                        if (!isCurrent()) {
                            false
                        } else {
                            if (validSilentRotation) key.value = next
                            currentDisplay = result.display
                            true
                        }
                    }
                    if (!committed) {
                        com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "current_denied_concurrently")
                        return@withLock LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED, null)
                    }
                    if (validSilentRotation) {
                        com.ukkera.pos.diagnostics.PosDiag.info("desktop.ipc.gateway", "current_silent_refresh_ok",
                            fields = mapOf("generation" to next.generation.toString()))
                    }
                }
                result
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: OperationUnavailable) {
                com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "check_current_operation_unavailable",
                    fields = mapOf("method" to method), error = failure)
                LocalSessionCheckResult.Unavailable(LocalServiceProblem.RETRY_LATER, attempted)
            }
            catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "check_current_failed",
                    fields = mapOf("method" to method), error = failure)
                deny()
                LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, attempted)
            }
        }
        override suspend fun mayRestore(route: AppRoute): Boolean =
            RouteRegistry.area(route) in display.allowedAreas && current() is LocalSessionCheckResult.Current
        override fun close() {
            if (state.value != LocalSessionLifecycle.ACTIVE) return
            deny()
            scope.launch {
                withContext(NonCancellable) {
                    try {
                        request(correlation, "close", emptyList())
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Peer already disconnected; local session is already denied.
                    }
                }
            }
        }
        override suspend fun logout(): LocalSessionEndResult {
            deny()
            return try {
                val reply = request(correlation, "logout", emptyList())
                DesktopMasterEmployeeData.decode(checkNotNull(reply.payload)) as LocalSessionEndResult
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "logout_failed", error = failure)
                LocalSessionEndResult.UNRESOLVED
            }
        }
        private val roleTemplatesPort: LocalRoleTemplatesAndPoliciesUiGateway = object : LocalRoleTemplatesAndPoliciesUiGateway {
            override val configured: Boolean get() = isCurrent() && data.getOrNull(10) == true
            override suspend fun listTemplates(includeArchived: Boolean, after: DomainId?, limit: Int): LocalRoleTemplateListResult =
                try { call("roleTemplates.list", listOf(includeArchived, after, limit)) as LocalRoleTemplateListResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalRoleTemplateListResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun upsertTemplate(operationId: OperationId, template: BranchRoleTemplateV1, expectedRevision: Revision?): LocalRoleTemplateWriteResult =
                try { call("roleTemplates.upsert", listOf(operationId, template, expectedRevision)) as LocalRoleTemplateWriteResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun archiveTemplate(operationId: OperationId, templateId: DomainId, expectedRevision: Revision): LocalRoleTemplateWriteResult =
                try { call("roleTemplates.archive", listOf(operationId, templateId, expectedRevision)) as LocalRoleTemplateWriteResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun updateEmployeePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy): LocalEmployeePolicyUpdateResult =
                try { call("roleTemplates.updatePolicy", listOf(requestId, nextPolicy)) as LocalEmployeePolicyUpdateResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
        }
        private val employeeCreationPort: LocalEmployeeCreationUiGateway = object : LocalEmployeeCreationUiGateway {
            override val configured: Boolean get() = isCurrent() && data.getOrNull(11) == true
            override suspend fun context(target: LocalEmployeeCreationTargetV1): LocalEmployeeCreationContextResult =
                try { call("employeeCreation.context", listOf(target)) as LocalEmployeeCreationContextResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationContextResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun capture(draft: LocalEmployeeCreationDraftV1): LocalEmployeeCreationDefinitionResult =
                try { call("employeeCreation.capture", listOf(draft)) as LocalEmployeeCreationDefinitionResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationDefinitionResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun pending(): LocalEmployeeCreationPendingResult =
                try { call("employeeCreation.pending", listOf()) as LocalEmployeeCreationPendingResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationControlResult =
                try { call("employeeCreation.prepare", listOf(original)) as LocalEmployeeCreationControlResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationControlResult.Unresolved(original.requestId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun submit(original: LocalDelegatedEmployeeCreationV1, newPassword: CharArray?): LocalEmployeeCreationSubmissionResult =
                try { call("employeeCreation.submit", listOf(original), newPassword) as LocalEmployeeCreationSubmissionResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationSubmissionResult.Unresolved(original.requestId, LocalServiceProblem.UNAVAILABLE) }
                finally { newPassword?.fill('\u0000') }
            override suspend fun lookup(original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationRecoveryResult =
                try { call("employeeCreation.lookup", listOf(original)) as LocalEmployeeCreationRecoveryResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationRecoveryResult.Unresolved(original.requestId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun stop(original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationControlResult =
                try { call("employeeCreation.stop", listOf(original)) as LocalEmployeeCreationControlResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationControlResult.Unresolved(original.requestId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun cancel(original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationRecoveryResult =
                try { call("employeeCreation.cancel", listOf(original)) as LocalEmployeeCreationRecoveryResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationRecoveryResult.Unresolved(original.requestId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun acknowledge(original: LocalDelegatedEmployeeCreationV1): LocalEmployeeCreationControlResult =
                try { call("employeeCreation.acknowledge", listOf(original)) as LocalEmployeeCreationControlResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalEmployeeCreationControlResult.Unresolved(original.requestId, LocalServiceProblem.UNAVAILABLE) }
        }
        private val administrationPort: LocalAdministrationUiGateway = object : LocalAdministrationUiGateway {
            override val configured: Boolean get() = isCurrent() && data[2] == true
            override val roleTemplatesAndPolicies: LocalRoleTemplatesAndPoliciesUiGateway get() = roleTemplatesPort
            override val employeeCreation: LocalEmployeeCreationUiGateway get() = employeeCreationPort
            override suspend fun read(query: LocalAdministrationQuery): LocalAdministrationReadResult =
                try { call("administration.read", listOf(query)) as LocalAdministrationReadResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAdministrationReadResult.Unavailable }
            override suspend fun pending(): LocalAdministrationPendingResult =
                try { call("administration.pending", listOf()) as LocalAdministrationPendingResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAdministrationPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(command: LocalAdministrationCommand): LocalAdministrationResult =
                try { call("administration.prepare", listOf(command)) as LocalAdministrationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAdministrationResult.Unresolved(command.requestId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun submit(requestId: DomainId, newPassword: CharArray?): LocalAdministrationResult =
                try { call("administration.submit", listOf(requestId) , newPassword) as LocalAdministrationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE) }
                finally { newPassword?.fill('\u0000') }
            override suspend fun lookup(requestId: DomainId): LocalAdministrationResult =
                try { call("administration.lookup", listOf(requestId)) as LocalAdministrationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun cancel(requestId: DomainId): LocalAdministrationResult =
                try { call("administration.cancel", listOf(requestId)) as LocalAdministrationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAdministrationResult.Unresolved(requestId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun acknowledge(requestId: DomainId): Boolean =
                try { call("administration.acknowledge", listOf(requestId)) as Boolean }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { false }
        }
        private val catalogPort: LocalCompanyCatalogGateway = object : LocalCompanyCatalogGateway {
            override val configured: Boolean get() = isCurrent() && data[3] == true
            override val supportsAutoSign: Boolean get() = isCurrent() && data.getOrNull(12) == true
            override val foodConfiguration: LocalFoodConfigurationGateway get() = foodPort
            override val returnRights: LocalReturnRightsPublicationGateway get() = rightsPort
            override val pricePolicies: LocalPricePolicyPublicationGateway get() = pricesPort
            override val releases: LocalCatalogReleasePublicationGateway get() = releasesPort
            override val serialRegistrations: LocalSerialRegistrationPublicationGateway get() = serialsPort
            override suspend fun prepareIngredient(draft: LocalCompanyIngredientSkuDraft): LocalCompanyCatalogReviewResult =
                try { call("catalog.prepareIngredient", listOf(draft)) as LocalCompanyCatalogReviewResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogReviewResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepareFoodOutput(draft: LocalCompanyFoodOutputSkuDraft): LocalCompanyCatalogReviewResult =
                try { call("catalog.prepareFoodOutput", listOf(draft)) as LocalCompanyCatalogReviewResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogReviewResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun status(): LocalCompanyCatalogStatusResult =
                try { call("catalog.status", listOf()) as LocalCompanyCatalogStatusResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogStatusResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(draft: LocalCompanySkuDraft): LocalCompanyCatalogReviewResult =
                try { call("catalog.prepare", listOf(draft)) as LocalCompanyCatalogReviewResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogReviewResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun review(originalActionId: DomainId): LocalCompanyCatalogReviewResult =
                try { call("catalog.review", listOf(originalActionId)) as LocalCompanyCatalogReviewResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogReviewResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun approve(review: LocalCompanyCatalogReview, headLogin: String, headSecret: CharArray): LocalCompanyCatalogApprovalResult =
                try { call("catalog.approve", listOf(review.remoteCorrelation ?: error("Review does not belong to this console"), headLogin) , headSecret) as LocalCompanyCatalogApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogApprovalResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                finally { headSecret.fill('\u0000') }
            override suspend fun autoApprove(review: LocalCompanyCatalogReview): LocalCompanyCatalogApprovalResult =
                try { call("catalog.autoApprove", listOf(review.remoteCorrelation ?: error("Review does not belong to this console"))) as LocalCompanyCatalogApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogApprovalResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun completed(originalActionId: DomainId): LocalCompanyCatalogApprovalResult =
                try { call("catalog.completed", listOf(originalActionId)) as LocalCompanyCatalogApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCompanyCatalogApprovalResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun stageActivation(originalActionId: DomainId): LocalStageResult =
                try { call("catalog.stageActivation", listOf(originalActionId)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "stage_activation_fallback_uncertain",
                        fields = mapOf("method" to "catalog.stageActivation"), error = failure)
                    LocalStageResult.Uncertain(OperationId(originalActionId.value))
                }
        }
        private val foodPort: LocalFoodConfigurationGateway = object : LocalFoodConfigurationGateway {
            override val configured: Boolean get() = isCurrent() && data[4] == true
            override suspend fun status(): LocalFoodConfigurationStatusResult =
                try { call("food.status", listOf()) as LocalFoodConfigurationStatusResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalFoodConfigurationStatusResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun sources(kind: LocalFoodConfigurationSourceKind, after: DomainId?): LocalFoodConfigurationReadResult =
                try { call("food.sources", listOf(kind, after)) as LocalFoodConfigurationReadResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalFoodConfigurationReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun source(kind: LocalFoodConfigurationSourceKind, id: DomainId): LocalFoodConfigurationReadResult =
                try { call("food.source", listOf(kind, id)) as LocalFoodConfigurationReadResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalFoodConfigurationReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(draft: LocalFoodRecipeDraft): LocalFoodRecipeResult =
                try { call("food.prepare", listOf(draft)) as LocalFoodRecipeResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalFoodRecipeResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun review(originalActionId: DomainId): LocalFoodRecipeResult =
                try { call("food.review", listOf(originalActionId)) as LocalFoodRecipeResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalFoodRecipeResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun approve(review: LocalFoodRecipeReview, headLogin: String, headSecret: CharArray): LocalFoodRecipeResult =
                try { call("food.approve", listOf(review.remoteCorrelation ?: error("Review does not belong to this console"), headLogin) , headSecret) as LocalFoodRecipeResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalFoodRecipeResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                finally { headSecret.fill('\u0000') }
            override suspend fun stageActivation(originalActionId: DomainId): LocalStageResult =
                try { call("food.stageActivation", listOf(originalActionId)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "stage_activation_fallback_uncertain",
                        fields = mapOf("method" to "food.stageActivation"), error = failure)
                    LocalStageResult.Uncertain(OperationId(originalActionId.value))
                }
            override suspend fun stageStation(draft: LocalFoodStationDraft): LocalStageResult =
                try { call("food.stageStation", listOf(draft)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalStageResult.Uncertain(draft.operationId) }
            override suspend fun stageRoute(draft: LocalFoodRouteDraft): LocalStageResult =
                try { call("food.stageRoute", listOf(draft)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalStageResult.Uncertain(draft.operationId) }
        }
        private val rightsPort: LocalReturnRightsPublicationGateway = object : LocalReturnRightsPublicationGateway {
            override val configured: Boolean get() = isCurrent() && data[5] == true
            override suspend fun status(): LocalReturnRightsPublicationStatusResult =
                try { call("rights.status", listOf()) as LocalReturnRightsPublicationStatusResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalReturnRightsPublicationStatusResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(draft: LocalReturnRightsPublicationDraft): LocalReturnRightsPublicationResult =
                try { call("rights.prepare", listOf(draft)) as LocalReturnRightsPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalReturnRightsPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun review(originalActionId: DomainId): LocalReturnRightsPublicationResult =
                try { call("rights.review", listOf(originalActionId)) as LocalReturnRightsPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalReturnRightsPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun approve(review: LocalReturnRightsPublicationReview, headLogin: String, headSecret: CharArray): LocalReturnRightsPublicationResult =
                try { call("rights.approve", listOf(review.remoteCorrelation ?: error("Review does not belong to this console"), headLogin) , headSecret) as LocalReturnRightsPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalReturnRightsPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                finally { headSecret.fill('\u0000') }
            override suspend fun completed(originalActionId: DomainId): LocalReturnRightsPublicationResult =
                try { call("rights.completed", listOf(originalActionId)) as LocalReturnRightsPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalReturnRightsPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun stageActivation(originalActionId: DomainId): LocalStageResult =
                try { call("rights.stageActivation", listOf(originalActionId)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "stage_activation_fallback_uncertain",
                        fields = mapOf("method" to "rights.stageActivation"), error = failure)
                    LocalStageResult.Uncertain(OperationId(originalActionId.value))
                }
        }
        private val pricesPort: LocalPricePolicyPublicationGateway = object : LocalPricePolicyPublicationGateway {
            override val configured: Boolean get() = isCurrent() && data[6] == true
            override suspend fun status(): LocalPricePolicyPublicationStatusResult =
                try { call("prices.status", listOf()) as LocalPricePolicyPublicationStatusResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalPricePolicyPublicationStatusResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(draft: LocalPricePolicyPublicationDraft): LocalPricePolicyPublicationResult =
                try { call("prices.prepare", listOf(draft)) as LocalPricePolicyPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalPricePolicyPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun review(originalActionId: DomainId): LocalPricePolicyPublicationResult =
                try { call("prices.review", listOf(originalActionId)) as LocalPricePolicyPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalPricePolicyPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun approve(review: LocalPricePolicyPublicationReview, headLogin: String, headSecret: CharArray): LocalPricePolicyPublicationResult =
                try { call("prices.approve", listOf(review.remoteCorrelation ?: error("Review does not belong to this console"), headLogin) , headSecret) as LocalPricePolicyPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalPricePolicyPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                finally { headSecret.fill('\u0000') }
            override suspend fun completed(originalActionId: DomainId): LocalPricePolicyPublicationResult =
                try { call("prices.completed", listOf(originalActionId)) as LocalPricePolicyPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalPricePolicyPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun stageReceipt(originalActionId: DomainId): LocalStageResult =
                try { call("prices.stageReceipt", listOf(originalActionId)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "stage_receipt_fallback_uncertain",
                        fields = mapOf("method" to "prices.stageReceipt"), error = failure)
                    LocalStageResult.Uncertain(OperationId(originalActionId.value))
                }
        }
        private val releasesPort: LocalCatalogReleasePublicationGateway = object : LocalCatalogReleasePublicationGateway {
            override val configured: Boolean get() = isCurrent() && data[7] == true
            override suspend fun status(catalogId: DomainId?): LocalCatalogReleasePublicationStatusResult =
                try { call("releases.status", listOf(catalogId)) as LocalCatalogReleasePublicationStatusResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCatalogReleasePublicationStatusResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(draft: LocalCatalogReleasePublicationDraft): LocalCatalogReleasePublicationResult =
                try { call("releases.prepare", listOf(draft)) as LocalCatalogReleasePublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCatalogReleasePublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun review(originalActionId: DomainId): LocalCatalogReleasePublicationResult =
                try { call("releases.review", listOf(originalActionId)) as LocalCatalogReleasePublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCatalogReleasePublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun approve(review: LocalCatalogReleasePublicationReview, headLogin: String, headSecret: CharArray): LocalCatalogReleasePublicationResult =
                try { call("releases.approve", listOf(review.remoteCorrelation ?: error("Review does not belong to this console"), headLogin) , headSecret) as LocalCatalogReleasePublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCatalogReleasePublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                finally { headSecret.fill('\u0000') }
            override suspend fun completed(originalActionId: DomainId): LocalCatalogReleasePublicationResult =
                try { call("releases.completed", listOf(originalActionId)) as LocalCatalogReleasePublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalCatalogReleasePublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun stageActivation(originalActionId: DomainId): LocalStageResult =
                try { call("releases.stageActivation", listOf(originalActionId)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "stage_activation_fallback_uncertain",
                        fields = mapOf("method" to "releases.stageActivation"), error = failure)
                    LocalStageResult.Uncertain(OperationId(originalActionId.value))
                }
        }
        private val serialsPort: LocalSerialRegistrationPublicationGateway = object : LocalSerialRegistrationPublicationGateway {
            override val configured: Boolean get() = isCurrent() && data[8] == true
            override suspend fun status(registrationId: DomainId?, skuId: DomainId?): LocalSerialPublicationStatusResult =
                try { call("serials.status", listOf(registrationId, skuId)) as LocalSerialPublicationStatusResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSerialPublicationStatusResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepareAuthority(): LocalSerialPublicationResult =
                try { call("serials.prepareAuthority", listOf()) as LocalSerialPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSerialPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun prepare(draft: LocalSerialRegistrationDraft): LocalSerialPublicationResult =
                try { call("serials.prepare", listOf(draft)) as LocalSerialPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSerialPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun review(originalActionId: DomainId): LocalSerialPublicationResult =
                try { call("serials.review", listOf(originalActionId)) as LocalSerialPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSerialPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun approve(review: LocalSerialPublicationReview, login: String, secret: CharArray): LocalSerialPublicationResult =
                try { call("serials.approve", listOf(review.remoteCorrelation ?: error("Review does not belong to this console"), login) , secret) as LocalSerialPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSerialPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                finally { secret.fill('\u0000') }
            override suspend fun completed(originalActionId: DomainId): LocalSerialPublicationResult =
                try { call("serials.completed", listOf(originalActionId)) as LocalSerialPublicationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSerialPublicationResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun stageActivation(originalActionId: DomainId): LocalStageResult =
                try { call("serials.stageActivation", listOf(originalActionId)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.gateway", "stage_activation_fallback_uncertain",
                        fields = mapOf("method" to "serials.stageActivation"), error = failure)
                    LocalStageResult.Uncertain(OperationId(originalActionId.value))
                }
        }
        private val setupPort: LocalSetupClosureUiGateway = object : LocalSetupClosureUiGateway {
            override fun availability(): LocalSetupClosureAvailability =
                if (isCurrent()) data[9] as LocalSetupClosureAvailability else LocalSetupClosureAvailability.NOT_CONFIGURED
            override fun catalogManifestPreview(rows: List<LocalSetupCatalogRow>): LocalSetupManifestPreview =
                LocalSetupManifestPreview(rows.size, LocalSetupCheckpointCodecV1.catalogInputManifestDigest(rows.map {
                    LocalSetupCatalogImportManifestEntryV1(it.sourceId, it.skuId, it.catalogOperationId)
                })?.value)
            override fun openingManifestPreview(stock: List<LocalSetupOpeningStockRow>, float: List<LocalSetupOpeningFloatRow>): LocalSetupOpeningManifestPreview =
                LocalSetupOpeningManifestPreview(
                    LocalSetupManifestPreview(stock.size, LocalSetupCheckpointCodecV1.stockInputManifestDigest(stock.map {
                        LocalSetupOpeningStockManifestEntryV1(it.sourceId, it.receiptId, it.openingOperationId)
                    })?.value),
                    LocalSetupManifestPreview(float.size, LocalSetupCheckpointCodecV1.floatInputManifestDigest(float.map {
                        LocalSetupOpeningFloatManifestEntryV1(it.sourceId, it.sessionId, it.openingOperationId)
                    })?.value))
            override suspend fun readResult(): LocalSetupReadResult<LocalSetupResultView> =
                try { call("setup.readResult", listOf()) as LocalSetupReadResult<LocalSetupResultView> }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun readCheckpoints(): LocalSetupReadResult<LocalSetupCheckpointView> =
                try { call("setup.readCheckpoints", listOf()) as LocalSetupReadResult<LocalSetupCheckpointView> }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun pending(): LocalSetupReadResult<List<LocalSetupPendingView>> =
                try { call("setup.pending", listOf()) as LocalSetupReadResult<List<LocalSetupPendingView>> }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun acknowledge(operationId: OperationId): LocalSetupMutationResult =
                try { call("setup.acknowledge", listOf(operationId)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun goLive(operationId: OperationId): LocalSetupMutationResult =
                try { call("setup.goLive", listOf(operationId)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun configure(operationId: OperationId, input: LocalSetupConfigurationInput): LocalSetupMutationResult =
                try { call("setup.configure", listOf(operationId, input)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun recordCatalogRow(operationId: OperationId, row: LocalSetupCatalogRow): LocalSetupMutationResult =
                try { call("setup.recordCatalogRow", listOf(operationId, row)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun completeCatalogImport(operationId: OperationId, input: LocalSetupCatalogCompletionInput): LocalSetupMutationResult =
                try { call("setup.completeCatalogImport", listOf(operationId, input)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun recordOpeningStockRow(operationId: OperationId, row: LocalSetupOpeningStockRow): LocalSetupMutationResult =
                try { call("setup.recordOpeningStockRow", listOf(operationId, row)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun recordOpeningFloatRow(operationId: OperationId, row: LocalSetupOpeningFloatRow): LocalSetupMutationResult =
                try { call("setup.recordOpeningFloatRow", listOf(operationId, row)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun completeOpening(operationId: OperationId, input: LocalSetupOpeningCompletionInput): LocalSetupMutationResult =
                try { call("setup.completeOpening", listOf(operationId, input)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun lookup(operationId: OperationId): LocalSetupMutationResult =
                try { call("setup.lookup", listOf(operationId)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun resume(operationId: OperationId): LocalSetupMutationResult =
                try { call("setup.resume", listOf(operationId)) as LocalSetupMutationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                try { call("setup.acknowledgeRecorded", listOf(operationId)) as LocalAcknowledgementResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAcknowledgementResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
        }
        private val workflowsPort = object : LocalWorkflowGateway, LocalWorkflowLiveViews {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                try { call("workflows.read", listOf(query)) as LocalReadResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override fun readUpdates(query: LocalWorkflowQuery): Flow<LocalWorkflowReadUpdate> =
                readUpdates(query) { true }
            override fun readUpdates(query: LocalWorkflowQuery, pollingAllowed: () -> Boolean): Flow<LocalWorkflowReadUpdate> = flow {
                if (query.workflow == LocalWorkflow.EXCEPTIONS) return@flow
                if (query.workflow == LocalWorkflow.REPORTS && query.branchReport?.after != null) return@flow
                var lastObserved = branchSequence.value
                var pendingChange = false
                while (currentCoroutineContext().isActive && isCurrent()) {
                    if (!pendingChange) {
                        val nextSeq = branchSequence.first { it != lastObserved }
                        lastObserved = nextSeq
                        // Coalesce burst commits over 150ms before running a single authorized IPC read.
                        delay(150L)
                        lastObserved = branchSequence.value
                        pendingChange = true
                    } else {
                        delay(150L)
                        lastObserved = branchSequence.value
                    }
                    if (!pollingAllowed()) continue
                    if (!isCurrent()) return@flow
                    pendingChange = false
                    val update = when (val result = read(query)) {
                        is LocalReadResult.Available -> LocalWorkflowReadUpdate.Available(result.page)
                        is LocalReadResult.Unavailable -> LocalWorkflowReadUpdate.Unavailable(result.problem)
                    }
                    currentCoroutineContext().ensureActive()
                    emit(update)
                    if (update is LocalWorkflowReadUpdate.Unavailable &&
                        (update.problem == LocalServiceProblem.DENIED || update.problem == LocalServiceProblem.SESSION_ENDED)
                    ) {
                        return@flow
                    }
                }
            }
            override suspend fun invalidateReadViews() = Unit
            override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult =
                try { call("workflows.references", listOf(query)) as LocalReferenceResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalReferenceResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun previewFood(input: LocalFoodPreviewInput): LocalFoodPricePreviewResult =
                try { call("workflows.previewFood", listOf(input)) as LocalFoodPricePreviewResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalFoodPricePreviewResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun previewActionApproval(operationId: OperationId): LocalActionApprovalResult =
                try { call("workflows.previewActionApproval", listOf(operationId)) as LocalActionApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun issueActionApproval(operationId: OperationId, confirmationDigest: PayloadDigest,
                approverLogin: String, approverPassword: CharArray): LocalActionApprovalResult =
                try { call("workflows.issueActionApproval", listOf(operationId, confirmationDigest, approverLogin), approverPassword) as LocalActionApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE) }
                finally { approverPassword.fill('\u0000') }
            override suspend fun lookupActionApproval(operationId: OperationId): LocalActionApprovalResult =
                try { call("workflows.lookupActionApproval", listOf(operationId)) as LocalActionApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun retireActionApproval(operationId: OperationId): LocalActionApprovalResult =
                try { call("workflows.retireActionApproval", listOf(operationId)) as LocalActionApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun beginActionApprovalReplacement(operationId: OperationId): LocalActionApprovalResult =
                try { call("workflows.beginActionApprovalReplacement", listOf(operationId)) as LocalActionApprovalResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                try { call("workflows.stage", listOf(intent)) as LocalStageResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalStageResult.Uncertain(intent.operationId) }
            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                try { call("workflows.submit", listOf(operationId)) as LocalOperationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                try { call("workflows.lookup", listOf(operationId)) as LocalOperationResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
            override suspend fun pending(cursor: String?): LocalPendingResult =
                try { call("workflows.pending", listOf(cursor)) as LocalPendingResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                try { call("workflows.acknowledgeRecorded", listOf(operationId)) as LocalAcknowledgementResult }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalAcknowledgementResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
        }
        private val retailPhysicalPort: LocalRetailPhysicalGateway = object : LocalRetailPhysicalGateway {
            private suspend fun rpCall(method: String, values: List<Any?>, opId: OperationId? = null): LocalRetailPhysicalReply =
                try { call(method, values) as LocalRetailPhysicalReply }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LocalRetailPhysicalReply.Unavailable(LocalServiceProblem.UNAVAILABLE, opId) }
            override suspend fun paymentContext(collectionId: DomainId, afterTender: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.paymentContext", listOf(collectionId, afterTender))
            override suspend fun foodPaymentContext(collectionId: DomainId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.foodPaymentContext", listOf(collectionId))
            override suspend fun recoverFood(operationId: OperationId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.recoverFood", listOf(operationId), operationId)
            override suspend fun pendingFood(afterFact: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.pendingFood", listOf(afterFact))
            override suspend fun pendingFoodResolutions(afterFact: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.pendingFoodResolutions", listOf(afterFact))
            override suspend fun foodRefundContext(refundId: DomainId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.foodRefundContext", listOf(refundId))
            override suspend fun recoverFoodRefund(operationId: OperationId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.recoverFoodRefund", listOf(operationId), operationId)
            override suspend fun recoverFoodRefundAttempt(refundId: DomainId, attemptId: DomainId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.recoverFoodRefundAttempt", listOf(refundId, attemptId))
            override suspend fun foodRefundOriginal(recordingOperationId: OperationId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.foodRefundOriginal", listOf(recordingOperationId), recordingOperationId)
            override suspend fun pendingFoodRefunds(afterFact: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.pendingFoodRefunds", listOf(afterFact))
            override suspend fun pendingFoodRefundResolutions(afterFact: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.pendingFoodRefundResolutions", listOf(afterFact))
            override suspend fun recoverSupplierCash(operationId: OperationId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.recoverSupplierCash", listOf(operationId), operationId)
            override suspend fun pendingSupplierCash(afterFact: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.pendingSupplierCash", listOf(afterFact))
            override suspend fun prepare(request: LocalRetailPhysicalRequest): LocalRetailPhysicalReply =
                rpCall("retailPhysical.prepare", listOf(request))
            override suspend fun stage(preparation: LocalRetailPhysicalPreparation): LocalRetailPhysicalReply {
                val remote = preparation as? RemoteRetailPhysicalPreparation
                    ?: return LocalRetailPhysicalReply.Unavailable(LocalServiceProblem.UNAVAILABLE, preparation.operationId)
                return rpCall("retailPhysical.stage", listOf(remote.remoteCorrelation), preparation.operationId)
            }
            override suspend fun start(operationId: OperationId, originalEntry: LocalRetailPhysicalLifetime): LocalRetailPhysicalReply {
                if (originalEntry.denied || !isCurrent()) {
                    runCatching { originalEntry.deny() }
                    return LocalRetailPhysicalReply.Unavailable(LocalServiceProblem.UNAVAILABLE, operationId)
                }
                return try {
                    when (val raw = call("retailPhysical.start", listOf(operationId))) {
                        is RemoteRetailPhysicalInstructionHandle -> {
                            val locallyDenied = AtomicBoolean(false)
                            val sendDeny = {
                                if (locallyDenied.compareAndSet(false, true)) {
                                    scope.launch {
                                        withContext(NonCancellable) {
                                            try {
                                                request(correlation, "retailPhysical.instructionDeny", listOf(raw.remoteCorrelation))
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (_: Exception) {
                                                // Peer already disconnected; local instruction is already denied.
                                            }
                                        }
                                    }
                                }
                            }
                            val proxy = object : LocalRetailPhysicalInstruction {
                                override val display: LocalRetailInstructionDisplay = raw.display
                                override fun deliverable(): Boolean = !locallyDenied.get() && !originalEntry.denied && isCurrent()
                                override fun deny() { sendDeny() }
                                override fun capture(observation: LocalRetailObservation): LocalRetailPhysicalCapture {
                                    if (!deliverable()) return LocalRetailPhysicalCapture.Rejected
                                    val resultFuture = CompletableFuture<LocalRetailPhysicalCapture>()
                                    scope.launch(Dispatchers.IO) {
                                        try {
                                            val captured = call("retailPhysical.instructionCapture", listOf(raw.remoteCorrelation, observation)) as LocalRetailPhysicalCapture
                                            resultFuture.complete(captured)
                                        } catch (cancelled: CancellationException) {
                                            resultFuture.completeExceptionally(cancelled)
                                            throw cancelled
                                        } catch (failure: Throwable) {
                                            resultFuture.completeExceptionally(failure)
                                        }
                                    }
                                    return try {
                                        val captured = resultFuture.get(requestTimeoutMillis, TimeUnit.MILLISECONDS)
                                        if (captured != LocalRetailPhysicalCapture.InvalidInput) {
                                            locallyDenied.set(true)
                                        }
                                        captured
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: InterruptedException) {
                                        Thread.currentThread().interrupt()
                                        LocalRetailPhysicalCapture.Uncertain
                                    } catch (exec: ExecutionException) {
                                        val cause = exec.cause
                                        if (cause is CancellationException) throw cause
                                        LocalRetailPhysicalCapture.Uncertain
                                    } catch (_: Exception) {
                                        LocalRetailPhysicalCapture.Uncertain
                                    }
                                }
                            }
                            val attachment = originalEntry.attach(proxy)
                            if (attachment == null || !isCurrent()) {
                                proxy.deny()
                                runCatching { originalEntry.deny() }
                                LocalRetailPhysicalReply.Unavailable(LocalServiceProblem.UNAVAILABLE, operationId)
                            } else {
                                LocalRetailPhysicalReply.Instruction(proxy)
                            }
                        }
                        is LocalRetailPhysicalReply -> {
                            runCatching { originalEntry.deny() }
                            raw
                        }
                        else -> {
                            runCatching { originalEntry.deny() }
                            LocalRetailPhysicalReply.Unavailable(LocalServiceProblem.UNAVAILABLE, operationId)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    runCatching { originalEntry.deny() }
                    throw cancelled
                } catch (_: Exception) {
                    runCatching { originalEntry.deny() }
                    LocalRetailPhysicalReply.Unavailable(LocalServiceProblem.UNAVAILABLE, operationId)
                }
            }
            override suspend fun continueSql(operationId: OperationId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.continueSql", listOf(operationId), operationId)
            override suspend fun recover(operationId: OperationId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.recover", listOf(operationId), operationId)
            override suspend fun pending(afterFact: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.pending", listOf(afterFact))
            override suspend fun refundDues(after: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.refundDues", listOf(after))
            override suspend fun acceptedRefundDues(caseId: DomainId, returnId: DomainId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.acceptedRefundDues", listOf(caseId, returnId))
            override suspend fun pendingRefunds(afterFact: DomainId?): LocalRetailPhysicalReply =
                rpCall("retailPhysical.pendingRefunds", listOf(afterFact))
            override suspend fun recoverRefundOperation(operationId: OperationId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.recoverRefundOperation", listOf(operationId), operationId)
            override suspend fun recoverRefund(saleId: DomainId, claimId: DomainId, returnId: DomainId, attemptId: DomainId): LocalRetailPhysicalReply =
                rpCall("retailPhysical.recoverRefund", listOf(saleId, claimId, returnId, attemptId))
        }
        override val administration: LocalAdministrationUiGateway get() = administrationPort
        override val companyCatalog: LocalCompanyCatalogGateway get() = catalogPort
        override val setupClosure: LocalSetupClosureUiGateway get() = setupPort
        override val workflows: LocalWorkflowGateway get() = workflowsPort
        override val retailPhysical: LocalRetailPhysicalGateway get() = retailPhysicalPort
    }
}
