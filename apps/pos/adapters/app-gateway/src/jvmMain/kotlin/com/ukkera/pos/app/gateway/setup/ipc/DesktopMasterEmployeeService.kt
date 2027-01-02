package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.io.Closeable
import java.util.IdentityHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One OS-authenticated console connection, owning only its actual service-side employee session. */
internal class DesktopMasterEmployeeService(
    private val gateway: BranchUiGateway?,
    private val scope: CoroutineScope? = null,
    private val onBranchChange: ((String, Long) -> Unit)? = null,
) : Closeable {
    private var employee: BranchUiSession? = null
    private var originalAttachment: LocalSessionAttachmentKey? = null
    private var correlation: DomainId? = null
    private var changeWatchJob: Job? = null
    private val reviews = LinkedHashMap<DomainId, Any>()
    private val reviewIds = IdentityHashMap<Any, DomainId>()
    private var retailPhysicalSessionLifetime = LocalRetailPhysicalLifetime()
    private val requests = Mutex()

    private class RetainedRetailPhysicalInstruction(
        val instruction: LocalRetailPhysicalInstruction,
        val entryLifetime: LocalRetailPhysicalLifetime,
        val attachment: LocalRetailPhysicalLifetime.Attachment?,
    ) {
        fun deny() {
            runCatching { entryLifetime.deny() }
            runCatching { instruction.deny() }
            runCatching { attachment?.close() }
        }
    }

    private fun clearEphemeralHandles() {
        val currentReviews = reviews.values.toList()
        reviews.clear()
        reviewIds.clear()
        for (item in currentReviews) {
            if (item is RetainedRetailPhysicalInstruction) item.deny()
        }
        runCatching { retailPhysicalSessionLifetime.deny() }
        retailPhysicalSessionLifetime = LocalRetailPhysicalLifetime()
    }
    /** Cleanup handle only: never consulted by checked() or any interactive dispatch. */
    private class Retired(val correlation: DomainId, val session: BranchUiSession) {
        var result: LocalSessionEndResult? = null
    }
    private var retired: Retired? = null

    suspend fun request(message: IpcMessage.EmployeeRequest, frame: DesktopSetupIpcWire.Frame): IpcMessage.EmployeeReply = requests.withLock {
        try {
            require(message.requestId > 0 && message.secretCount == frame.secrets.size)
            val data = DesktopMasterEmployeeData.decode(message.payload) as List<*>
            val result = when (message.method) {
                "signIn" -> {
                    require(message.session == null && data.size == 2 && frame.secrets.size == 1)
                    close()
                    revokeRetired()
                    val result = gateway?.signIn(data[0] as String, frame.secret(0).copyOf(), data[1] as Boolean)
                        ?: SignInResult.Rejected(SignInFailure.NOT_CONFIGURED)
                    when (result) {
                        is SignInResult.Rejected -> listOf(result.reason)
                        is SignInResult.Authenticated -> {
                            val s = result.session
                            if (!s.isCurrent()) { s.close(); listOf(SignInFailure.UNAVAILABLE) }
                            else {
                                val nextCorrelation = DomainId.random()
                                employee = s; originalAttachment = s.attachmentKey; correlation = nextCorrelation
                                changeWatchJob?.cancel()
                                changeWatchJob = null
                                val watchScope = scope
                                val notifyChange = onBranchChange
                                val seqFlow = s.branchChangeSequence
                                if (watchScope != null && notifyChange != null && seqFlow != null) {
                                    val sessionId = nextCorrelation.value
                                    changeWatchJob = watchScope.launch {
                                        seqFlow.collect { seq ->
                                            notifyChange(sessionId, seq)
                                        }
                                    }
                                }
                                listOf(project(s.display), s.attachmentKey, s.administration.configured,
                                    s.companyCatalog.configured, s.companyCatalog.foodConfiguration.configured,
                                    s.companyCatalog.returnRights.configured, s.companyCatalog.pricePolicies.configured,
                                    s.companyCatalog.releases.configured, s.companyCatalog.serialRegistrations.configured,
                                    s.setupClosure.availability(),
                                    s.administration.roleTemplatesAndPolicies.configured,
                                    s.administration.employeeCreation.configured,
                                    s.companyCatalog.supportsAutoSign)
                            }
                        }
                    }
                }
                "cleanupStatus", "retryCleanup" -> {
                    require(data.isEmpty() && frame.secrets.isEmpty())
                    if (message.method == "retryCleanup") gateway?.retryCleanup() ?: LocalClientCleanupStatus(false)
                    else gateway?.cleanupStatus() ?: LocalClientCleanupStatus(false)
                }
                "close", "logout" -> {
                    require(message.session != null && data.isEmpty() && frame.secrets.isEmpty())
                    if (message.session == correlation?.value) close()
                    else require(message.session == retired?.correlation?.value)
                    val result = revokeRetired()
                    if (message.method == "logout") result else true
                }
                else -> {
                    val s = checked(message.session, explicitRefresh = message.method == "refresh")
                    if (message.method == "current" || message.method == "refresh") {
                        require(data.isEmpty() && frame.secrets.isEmpty())
                        // The current check above already reauthorizes without inheriting a replaced attachment.
                        LocalSessionCheckResult.Current(project(s.display), originalAttachment)
                    } else try { dispatch(s, message.method, data, frame) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        // Current employee/session checks succeeded above. An unavailable
                        // individual operation (for example an old review correlation) does
                        // not revoke this otherwise-current session. No outcome is inferred.
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "desktop.ipc.service",
                            event = "operation_unavailable",
                            fields = mapOf("method" to message.method),
                            error = failure,
                        )
                        return@withLock IpcMessage.EmployeeReply(message.requestId, correlation?.value,
                            problem = "OPERATION_UNAVAILABLE")
                    }
                }
            }
            return@withLock IpcMessage.EmployeeReply(message.requestId, correlation?.value,
                DesktopMasterEmployeeData.encode(result, ::retainReview))
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "desktop.ipc.service",
                event = "request_failed",
                fields = mapOf("method" to message.method),
                error = failure,
            )
            return@withLock IpcMessage.EmployeeReply(message.requestId, correlation?.value, problem = "UNAVAILABLE")
        }
    }

    private suspend fun checked(selected: String?, explicitRefresh: Boolean = false): BranchUiSession {
        val s = checkNotNull(employee)
        check(selected != null && selected == correlation?.value)
        if (!s.isCurrent()) {
            com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "session_not_current",
                fields = mapOf("explicitRefresh" to explicitRefresh.toString()))
            close(); error("Employee attachment ended")
        }
        val checked = if (explicitRefresh) s.refresh() else s.current()
        if (checked !is LocalSessionCheckResult.Current || !s.isCurrent()) {
            com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "session_check_non_current",
                fields = mapOf("explicitRefresh" to explicitRefresh.toString(), "result" to checked::class.simpleName.orEmpty()))
            close()
            error("Employee attachment is unavailable or replaced")
        }
        val prev = originalAttachment
        val next = checked.attachmentKey
        if (explicitRefresh) {
            val validRotation = s.attachmentKey == next &&
                ((prev == null && next == null) ||
                    (prev != null && next != null && next.ownerId == prev.ownerId && next.generation >= prev.generation))
            if (!validRotation) {
                com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "session_refresh_invalid_rotation")
                close()
                error("Employee attachment is unavailable or replaced")
            }
            if (next != prev) {
                originalAttachment = next
                clearEphemeralHandles()
            }
            com.ukkera.pos.diagnostics.PosDiag.info("desktop.ipc.service", "session_refresh_ok",
                fields = mapOf("generation" to (next?.generation?.toString() ?: "none")))
        } else {
            val unchanged = s.attachmentKey == prev && next == prev
            val validSilentRotation = s.attachmentKey == next &&
                prev != null && next != null && next.ownerId == prev.ownerId && next.generation > prev.generation
            if (!unchanged && !validSilentRotation) {
                com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "session_attachment_mismatch")
                close()
                error("Employee attachment is unavailable or replaced")
            }
            if (validSilentRotation) {
                originalAttachment = next
                clearEphemeralHandles()
                com.ukkera.pos.diagnostics.PosDiag.info("desktop.ipc.service", "session_silent_refresh_ok",
                    fields = mapOf("generation" to next.generation.toString()))
            }
        }
        return s
    }

    private fun retainReview(value: Any): DomainId = reviewIds[value] ?: run {
        check(employee?.isCurrent() == true)
        if (reviews.size == 64) {
            // Retire only an ephemeral display correlation, never its native original.
            // A stale view can be re-reviewed by original ID. Completed publications must
            // not exhaust the console after 64 ordinary catalog edits in one session.
            val oldest = reviews.entries.first()
            reviews.remove(oldest.key)
            reviewIds.remove(oldest.value)
            val evicted = oldest.value
            if (evicted is RetainedRetailPhysicalInstruction) {
                runCatching { evicted.deny() }
            }
        }
        DomainId.random().also { reviews[it] = value; reviewIds[value] = it }
    }
    private inline fun <reified T : Any> retainedReview(id: DomainId): T =
        reviews[id] as? T
            ?: error("Review is stale or belongs to another session")

    private suspend fun dispatch(s: BranchUiSession, method: String, data: List<*>, frame: DesktopSetupIpcWire.Frame): Any? =
        when (method) {
            "administration.read" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.read(data[0] as LocalAdministrationQuery) }
            "administration.pending" -> { require(data.size == 0 && frame.secrets.size == 0); s.administration.pending() }
            "administration.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.prepare(data[0] as LocalAdministrationCommand) }
            "administration.submit" -> { require(data.size == 1 && frame.secrets.size in 0..1); s.administration.submit(data[0] as DomainId, frame.secrets.getOrNull(0)?.copyOf()) }
            "administration.lookup" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.lookup(data[0] as DomainId) }
            "administration.cancel" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.cancel(data[0] as DomainId) }
            "administration.acknowledge" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.acknowledge(data[0] as DomainId) }
            "roleTemplates.list" -> { require(data.size == 3 && frame.secrets.size == 0); s.administration.roleTemplatesAndPolicies.listTemplates(data[0] as Boolean, data[1] as DomainId?, data[2] as Int) }
            "roleTemplates.upsert" -> { require(data.size == 3 && frame.secrets.size == 0); s.administration.roleTemplatesAndPolicies.upsertTemplate(data[0] as OperationId, data[1] as BranchRoleTemplateV1, data[2] as Revision?) }
            "roleTemplates.archive" -> { require(data.size == 3 && frame.secrets.size == 0); s.administration.roleTemplatesAndPolicies.archiveTemplate(data[0] as OperationId, data[1] as DomainId, data[2] as Revision) }
            "roleTemplates.updatePolicy" -> { require(data.size == 2 && frame.secrets.size == 0); s.administration.roleTemplatesAndPolicies.updateEmployeePolicy(data[0] as DomainId, data[1] as ActivatedLocalPolicy) }
            "employeeCreation.context" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.employeeCreation.context(data[0] as LocalEmployeeCreationTargetV1) }
            "employeeCreation.capture" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.employeeCreation.capture(data[0] as LocalEmployeeCreationDraftV1) }
            "employeeCreation.pending" -> { require(data.size == 0 && frame.secrets.size == 0); s.administration.employeeCreation.pending() }
            "employeeCreation.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.employeeCreation.prepare(data[0] as LocalDelegatedEmployeeCreationV1) }
            "employeeCreation.submit" -> { require(data.size == 1 && frame.secrets.size in 0..1); s.administration.employeeCreation.submit(data[0] as LocalDelegatedEmployeeCreationV1, frame.secrets.getOrNull(0)?.copyOf()) }
            "employeeCreation.lookup" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.employeeCreation.lookup(data[0] as LocalDelegatedEmployeeCreationV1) }
            "employeeCreation.stop" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.employeeCreation.stop(data[0] as LocalDelegatedEmployeeCreationV1) }
            "employeeCreation.cancel" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.employeeCreation.cancel(data[0] as LocalDelegatedEmployeeCreationV1) }
            "employeeCreation.acknowledge" -> { require(data.size == 1 && frame.secrets.size == 0); s.administration.employeeCreation.acknowledge(data[0] as LocalDelegatedEmployeeCreationV1) }
            "catalog.prepareIngredient" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.prepareIngredient(data[0] as LocalCompanyIngredientSkuDraft) }
            "catalog.prepareFoodOutput" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.prepareFoodOutput(data[0] as LocalCompanyFoodOutputSkuDraft) }
            "catalog.status" -> { require(data.size == 0 && frame.secrets.size == 0); s.companyCatalog.status() }
            "catalog.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.prepare(data[0] as LocalCompanySkuDraft) }
            "catalog.review" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.review(data[0] as DomainId) }
            "catalog.approve" -> { require(data.size == 2 && frame.secrets.size == 1); s.companyCatalog.approve(retainedReview<LocalCompanyCatalogReview>(data[0] as DomainId), data[1] as String, frame.secrets.getOrNull(0)?.copyOf() ?: error("Missing transient secret")) }
            "catalog.autoApprove" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.autoApprove(retainedReview<LocalCompanyCatalogReview>(data[0] as DomainId)) }
            "catalog.completed" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.completed(data[0] as DomainId) }
            "catalog.stageActivation" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.stageActivation(data[0] as DomainId) }
            "food.status" -> { require(data.size == 0 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.status() }
            "food.sources" -> { require(data.size == 2 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.sources(data[0] as LocalFoodConfigurationSourceKind, data[1] as DomainId?) }
            "food.source" -> { require(data.size == 2 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.source(data[0] as LocalFoodConfigurationSourceKind, data[1] as DomainId) }
            "food.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.prepare(data[0] as LocalFoodRecipeDraft) }
            "food.review" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.review(data[0] as DomainId) }
            "food.approve" -> { require(data.size == 2 && frame.secrets.size == 1); s.companyCatalog.foodConfiguration.approve(retainedReview<LocalFoodRecipeReview>(data[0] as DomainId), data[1] as String, frame.secrets.getOrNull(0)?.copyOf() ?: error("Missing transient secret")) }
            "food.stageActivation" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.stageActivation(data[0] as DomainId) }
            "food.stageStation" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.stageStation(data[0] as LocalFoodStationDraft) }
            "food.stageRoute" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.foodConfiguration.stageRoute(data[0] as LocalFoodRouteDraft) }
            "rights.status" -> { require(data.size == 0 && frame.secrets.size == 0); s.companyCatalog.returnRights.status() }
            "rights.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.returnRights.prepare(data[0] as LocalReturnRightsPublicationDraft) }
            "rights.review" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.returnRights.review(data[0] as DomainId) }
            "rights.approve" -> { require(data.size == 2 && frame.secrets.size == 1); s.companyCatalog.returnRights.approve(retainedReview<LocalReturnRightsPublicationReview>(data[0] as DomainId), data[1] as String, frame.secrets.getOrNull(0)?.copyOf() ?: error("Missing transient secret")) }
            "rights.completed" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.returnRights.completed(data[0] as DomainId) }
            "rights.stageActivation" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.returnRights.stageActivation(data[0] as DomainId) }
            "prices.status" -> { require(data.size == 0 && frame.secrets.size == 0); s.companyCatalog.pricePolicies.status() }
            "prices.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.pricePolicies.prepare(data[0] as LocalPricePolicyPublicationDraft) }
            "prices.review" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.pricePolicies.review(data[0] as DomainId) }
            "prices.approve" -> { require(data.size == 2 && frame.secrets.size == 1); s.companyCatalog.pricePolicies.approve(retainedReview<LocalPricePolicyPublicationReview>(data[0] as DomainId), data[1] as String, frame.secrets.getOrNull(0)?.copyOf() ?: error("Missing transient secret")) }
            "prices.completed" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.pricePolicies.completed(data[0] as DomainId) }
            "prices.stageReceipt" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.pricePolicies.stageReceipt(data[0] as DomainId) }
            "releases.status" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.releases.status(data[0] as DomainId?) }
            "releases.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.releases.prepare(data[0] as LocalCatalogReleasePublicationDraft) }
            "releases.review" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.releases.review(data[0] as DomainId) }
            "releases.approve" -> { require(data.size == 2 && frame.secrets.size == 1); s.companyCatalog.releases.approve(retainedReview<LocalCatalogReleasePublicationReview>(data[0] as DomainId), data[1] as String, frame.secrets.getOrNull(0)?.copyOf() ?: error("Missing transient secret")) }
            "releases.completed" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.releases.completed(data[0] as DomainId) }
            "releases.stageActivation" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.releases.stageActivation(data[0] as DomainId) }
            "serials.status" -> { require(data.size == 2 && frame.secrets.size == 0); s.companyCatalog.serialRegistrations.status(data[0] as DomainId?, data[1] as DomainId?) }
            "serials.prepareAuthority" -> { require(data.size == 0 && frame.secrets.size == 0); s.companyCatalog.serialRegistrations.prepareAuthority() }
            "serials.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.serialRegistrations.prepare(data[0] as LocalSerialRegistrationDraft) }
            "serials.review" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.serialRegistrations.review(data[0] as DomainId) }
            "serials.approve" -> { require(data.size == 2 && frame.secrets.size == 1); s.companyCatalog.serialRegistrations.approve(retainedReview<LocalSerialPublicationReview>(data[0] as DomainId), data[1] as String, frame.secrets.getOrNull(0)?.copyOf() ?: error("Missing transient secret")) }
            "serials.completed" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.serialRegistrations.completed(data[0] as DomainId) }
            "serials.stageActivation" -> { require(data.size == 1 && frame.secrets.size == 0); s.companyCatalog.serialRegistrations.stageActivation(data[0] as DomainId) }
            "setup.readResult" -> { require(data.size == 0 && frame.secrets.size == 0); s.setupClosure.readResult() }
            "setup.readCheckpoints" -> { require(data.size == 0 && frame.secrets.size == 0); s.setupClosure.readCheckpoints() }
            "setup.pending" -> { require(data.size == 0 && frame.secrets.size == 0); s.setupClosure.pending() }
            "setup.acknowledge" -> { require(data.size == 1 && frame.secrets.size == 0); s.setupClosure.acknowledge(data[0] as OperationId) }
            "setup.goLive" -> { require(data.size == 1 && frame.secrets.size == 0); s.setupClosure.goLive(data[0] as OperationId) }
            "setup.configure" -> { require(data.size == 2 && frame.secrets.size == 0); s.setupClosure.configure(data[0] as OperationId, data[1] as LocalSetupConfigurationInput) }
            "setup.recordCatalogRow" -> { require(data.size == 2 && frame.secrets.size == 0); s.setupClosure.recordCatalogRow(data[0] as OperationId, data[1] as LocalSetupCatalogRow) }
            "setup.completeCatalogImport" -> { require(data.size == 2 && frame.secrets.size == 0); s.setupClosure.completeCatalogImport(data[0] as OperationId, data[1] as LocalSetupCatalogCompletionInput) }
            "setup.recordOpeningStockRow" -> { require(data.size == 2 && frame.secrets.size == 0); s.setupClosure.recordOpeningStockRow(data[0] as OperationId, data[1] as LocalSetupOpeningStockRow) }
            "setup.recordOpeningFloatRow" -> { require(data.size == 2 && frame.secrets.size == 0); s.setupClosure.recordOpeningFloatRow(data[0] as OperationId, data[1] as LocalSetupOpeningFloatRow) }
            "setup.completeOpening" -> { require(data.size == 2 && frame.secrets.size == 0); s.setupClosure.completeOpening(data[0] as OperationId, data[1] as LocalSetupOpeningCompletionInput) }
            "setup.lookup" -> { require(data.size == 1 && frame.secrets.size == 0); s.setupClosure.lookup(data[0] as OperationId) }
            "setup.resume" -> { require(data.size == 1 && frame.secrets.size == 0); s.setupClosure.resume(data[0] as OperationId) }
            "setup.acknowledgeRecorded" -> { require(data.size == 1 && frame.secrets.size == 0); s.setupClosure.acknowledgeRecorded(data[0] as OperationId) }
            "workflows.read" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.read(data[0] as LocalWorkflowQuery) }
            "workflows.references" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.references(data[0] as LocalReferenceQuery) }
            "workflows.previewFood" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.previewFood(data[0] as LocalFoodPreviewInput) }
            "workflows.previewActionApproval" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.previewActionApproval(data[0] as OperationId) }
            "workflows.issueActionApproval" -> { require(data.size == 3 && frame.secrets.size == 1); s.workflows.issueActionApproval(data[0] as OperationId, data[1] as PayloadDigest, data[2] as String, frame.secret(0).copyOf()) }
            "workflows.lookupActionApproval" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.lookupActionApproval(data[0] as OperationId) }
            "workflows.retireActionApproval" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.retireActionApproval(data[0] as OperationId) }
            "workflows.beginActionApprovalReplacement" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.beginActionApprovalReplacement(data[0] as OperationId) }
            "workflows.stage" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.stage(data[0] as LocalCommandIntent) }
            "workflows.submit" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.submit(data[0] as OperationId) }
            "workflows.lookup" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.lookup(data[0] as OperationId) }
            "workflows.pending" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.pending(data[0] as String?) }
            "workflows.acknowledgeRecorded" -> { require(data.size == 1 && frame.secrets.size == 0); s.workflows.acknowledgeRecorded(data[0] as OperationId) }
            "retailPhysical.paymentContext" -> { require(data.size == 2 && frame.secrets.size == 0); s.retailPhysical.paymentContext(data[0] as DomainId, data[1] as DomainId?) }
            "retailPhysical.foodPaymentContext" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.foodPaymentContext(data[0] as DomainId) }
            "retailPhysical.recoverFood" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.recoverFood(data[0] as OperationId) }
            "retailPhysical.pendingFood" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.pendingFood(data[0] as DomainId?) }
            "retailPhysical.pendingFoodResolutions" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.pendingFoodResolutions(data[0] as DomainId?) }
            "retailPhysical.foodRefundContext" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.foodRefundContext(data[0] as DomainId) }
            "retailPhysical.recoverFoodRefund" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.recoverFoodRefund(data[0] as OperationId) }
            "retailPhysical.recoverFoodRefundAttempt" -> { require(data.size == 2 && frame.secrets.size == 0); s.retailPhysical.recoverFoodRefundAttempt(data[0] as DomainId, data[1] as DomainId) }
            "retailPhysical.foodRefundOriginal" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.foodRefundOriginal(data[0] as OperationId) }
            "retailPhysical.pendingFoodRefunds" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.pendingFoodRefunds(data[0] as DomainId?) }
            "retailPhysical.pendingFoodRefundResolutions" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.pendingFoodRefundResolutions(data[0] as DomainId?) }
            "retailPhysical.recoverSupplierCash" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.recoverSupplierCash(data[0] as OperationId) }
            "retailPhysical.pendingSupplierCash" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.pendingSupplierCash(data[0] as DomainId?) }
            "retailPhysical.prepare" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.prepare(data[0] as LocalRetailPhysicalRequest) }
            "retailPhysical.stage" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.stage(retainedReview<LocalRetailPhysicalPreparation>(data[0] as DomainId)) }
            "retailPhysical.start" -> {
                require(data.size == 1 && frame.secrets.size == 0)
                val opId = data[0] as OperationId
                val entryLifetime = LocalRetailPhysicalLifetime()
                val attachment = retailPhysicalSessionLifetime.attach(entryLifetime)
                if (attachment == null) {
                    runCatching { entryLifetime.deny() }
                    LocalRetailPhysicalReply.Unavailable(LocalServiceProblem.SESSION_ENDED, opId)
                } else {
                    val reply = s.retailPhysical.start(opId, entryLifetime)
                    if (reply is LocalRetailPhysicalReply.Instruction) {
                        val retained = RetainedRetailPhysicalInstruction(reply.value, entryLifetime, attachment)
                        val handleId = retainReview(retained)
                        RemoteRetailPhysicalInstructionHandle(handleId, reply.value.display)
                    } else {
                        runCatching { entryLifetime.deny() }
                        runCatching { attachment.close() }
                        reply
                    }
                }
            }
            "retailPhysical.instructionDeliverable" -> {
                require(data.size == 1 && frame.secrets.size == 0)
                val retained = reviews[data[0] as DomainId] as? RetainedRetailPhysicalInstruction
                retained != null && !retained.entryLifetime.denied && retained.instruction.deliverable()
            }
            "retailPhysical.instructionCapture" -> {
                require(data.size == 2 && frame.secrets.size == 0)
                val id = data[0] as DomainId
                val retained = reviews[id] as? RetainedRetailPhysicalInstruction
                if (retained == null || retained.entryLifetime.denied) {
                    LocalRetailPhysicalCapture.Rejected
                } else {
                    val captured = retained.instruction.capture(data[1] as LocalRetailObservation)
                    if (captured != LocalRetailPhysicalCapture.InvalidInput) {
                        reviews.remove(id)
                        reviewIds.remove(retained)
                        retained.deny()
                    }
                    captured
                }
            }
            "retailPhysical.instructionDeny" -> {
                require(data.size == 1 && frame.secrets.size == 0)
                val id = data[0] as DomainId
                val retained = reviews.remove(id) as? RetainedRetailPhysicalInstruction
                if (retained != null) {
                    reviewIds.remove(retained)
                    retained.deny()
                }
                true
            }
            "retailPhysical.continueSql" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.continueSql(data[0] as OperationId) }
            "retailPhysical.recover" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.recover(data[0] as OperationId) }
            "retailPhysical.pending" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.pending(data[0] as DomainId?) }
            "retailPhysical.refundDues" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.refundDues(data[0] as DomainId?) }
            "retailPhysical.acceptedRefundDues" -> { require(data.size == 2 && frame.secrets.size == 0); s.retailPhysical.acceptedRefundDues(data[0] as DomainId, data[1] as DomainId) }
            "retailPhysical.pendingRefunds" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.pendingRefunds(data[0] as DomainId?) }
            "retailPhysical.recoverRefundOperation" -> { require(data.size == 1 && frame.secrets.size == 0); s.retailPhysical.recoverRefundOperation(data[0] as OperationId) }
            "retailPhysical.recoverRefund" -> { require(data.size == 4 && frame.secrets.size == 0); s.retailPhysical.recoverRefund(data[0] as DomainId, data[1] as DomainId, data[2] as DomainId, data[3] as DomainId) }
            else -> error("Unknown employee-console method")
        }

    /**
     * Verifies whether an active, current interactive manager session on this IPC connection holds
     * [requiredArea]. If no employee is signed in, returns `!requireSignedIn`; if an employee IS
     * signed in (e.g. a Cashier), always enforces [requiredArea] against current Master state.
     */
    internal suspend fun verifyCustodyAuthority(
        requiredArea: AppArea,
        requireSignedIn: Boolean,
    ): Boolean = requests.withLock {
        val s = employee ?: return@withLock !requireSignedIn
        if (!s.isCurrent()) {
            close()
            return@withLock false
        }
        val checked = try {
            s.current()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "custody_authority_check_failed",
                fields = mapOf("area" to requiredArea.name), error = failure)
            close()
            return@withLock false
        }
        if (checked !is LocalSessionCheckResult.Current || !s.isCurrent()) {
            com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "custody_authority_denied",
                fields = mapOf("area" to requiredArea.name, "result" to checked::class.simpleName.orEmpty()))
            close()
            return@withLock false
        }
        val prev = originalAttachment
        val next = checked.attachmentKey
        val unchanged = s.attachmentKey == prev && next == prev
        val validSilentRotation = s.attachmentKey == next &&
            prev != null && next != null && next.ownerId == prev.ownerId && next.generation > prev.generation
        if (!unchanged && !validSilentRotation) {
            com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "custody_authority_denied",
                fields = mapOf("area" to requiredArea.name, "result" to "attachment_mismatch"))
            close()
            return@withLock false
        }
        if (validSilentRotation) {
            originalAttachment = next
            clearEphemeralHandles()
        }
        requiredArea in checked.display.allowedAreas
    }

    /**
     * Authenticates transient manager credentials against the Master's [BranchUiGateway],
     * verifies [requiredArea], and immediately logs out/closes the verification session.
     */
    internal suspend fun authenticateManagerCredentials(
        login: String,
        password: CharArray,
        requiredArea: AppArea,
    ): Boolean {
        val gw = gateway ?: run {
            password.fill('\u0000')
            return false
        }
        return try {
            when (val result = gw.signIn(login.trim(), password, false)) {
                is SignInResult.Rejected -> {
                    com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "manager_auth_rejected",
                        fields = mapOf("area" to requiredArea.name, "reason" to result.reason.name))
                    false
                }
                is SignInResult.Authenticated -> {
                    val session = result.session
                    try {
                        val current = session.current()
                        val allowed = current is LocalSessionCheckResult.Current &&
                            session.isCurrent() &&
                            requiredArea in current.display.allowedAreas
                        if (!allowed) {
                            com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "manager_auth_area_denied",
                                fields = mapOf("area" to requiredArea.name, "result" to current::class.simpleName.orEmpty()))
                        }
                        allowed
                    } finally {
                        withContext(NonCancellable) {
                            runCatching { session.logout() }
                            runCatching { session.close() }
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            com.ukkera.pos.diagnostics.PosDiag.warn("desktop.ipc.service", "manager_auth_failed",
                fields = mapOf("area" to requiredArea.name), error = failure)
            false
        } finally {
            password.fill('\u0000')
        }
    }

    /** Returns the currently signed-in session correlation and Master commit sequence, if any. */
    internal suspend fun currentBranchChangeSnapshot(): Pair<String, Long>? = requests.withLock {
        val corr = correlation?.value ?: return@withLock null
        val seq = employee?.branchChangeSequence?.value ?: return@withLock null
        corr to seq
    }

    /** Synchronous denial only: closing a console never retires the cohost or Master service. */
    override fun close() {
        changeWatchJob?.cancel()
        changeWatchJob = null
        val s = employee
        val selected = correlation
        employee = null; originalAttachment = null; correlation = null
        clearEphemeralHandles()
        if (s != null && selected != null) {
            // The root gateway, not this transport handle, owns durable credential/revocation
            // custody. Its logout contract remains callable after synchronous close().
            retired = Retired(selected, s)
            s.close()
        }
    }
    private suspend fun revokeRetired(): LocalSessionEndResult {
        val exact = retired ?: return LocalSessionEndResult.UNAVAILABLE
        exact.result?.let { return it }
        return try { exact.session.logout().also { exact.result = it } }
        finally { exact.session.close() }
    }

    /** Connection loss denies immediately, then awaits only the exact native session cleanup. */
    suspend fun retireConnection(): Unit = requests.withLock {
        close()
        withContext(NonCancellable) { withTimeoutOrNull(25_000L) { revokeRetired() } }
        // An unknown result/timeout never closes native journals or Master custody. The root's
        // durable cleanupStatus/retryCleanup and next sign-in retain that original revocation.
    }

    private fun project(display: SessionDisplayContext): SessionDisplayContext = display
}
