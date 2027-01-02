package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalBranchReportExportHistory
import com.ukkera.pos.app.LocalBranchReportExportLifetime
import com.ukkera.pos.app.LocalBranchReportExportProgress
import com.ukkera.pos.app.LocalBranchReportExportResult
import com.ukkera.pos.app.LocalBranchReportExportSelection
import com.ukkera.pos.app.LocalBranchReportFileDelivery
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalFoodPreviewInput
import com.ukkera.pos.app.LocalFoodPricePreviewResult
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalPendingResult
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalReferenceQuery
import com.ukkera.pos.app.LocalReferenceResult
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.LocalStockCommands
import com.ukkera.pos.inventory.store.LocalStockRelationalCommandsV2
import com.ukkera.pos.inventory.store.LocalStockRelationalProfileV2
import com.ukkera.pos.inventory.store.LocalStockStoreProfile
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.sha256
import com.ukkera.pos.security.LocalAuthenticationService
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.LocalMasterClientResultAcceptance
import com.ukkera.pos.database.LocalMasterChangesBatchClient
import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesPullBatchClient
import com.ukkera.pos.database.LocalMasterChangesPullBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesPullItemV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangeSignal
import com.ukkera.pos.database.LocalMasterEndpoint
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LocalMasterLanBusinessRpcKeysV1
import com.ukkera.pos.database.LocalMasterApprovalClient
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadFailure
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.sales.store.LocalCashQueryV1
import com.ukkera.pos.sales.store.LocalCashReadCodec
import com.ukkera.pos.sales.store.LocalSalesResultCodec
import com.ukkera.pos.sales.store.LocalSalesResultV1
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.sales.store.LocalOrderQueryV1
import com.ukkera.pos.sales.store.LocalOrderReadCodec
import com.ukkera.pos.sales.store.LocalOrderReadCodecV2
import com.ukkera.pos.sales.store.LocalPaymentCorrectionCodec
import com.ukkera.pos.sales.store.LocalPaymentCorrectionCodecV2
import com.ukkera.pos.sales.store.LocalRetailCustomerReceiptCodec
import com.ukkera.pos.sales.store.LocalRetailCustomerReceiptReadCodec
import com.ukkera.pos.sales.store.LocalReturnCaseProfileV1
import com.ukkera.pos.sales.store.LocalReturnStockProfileV1
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.LocalBranchReportExportCodecV1
import com.ukkera.pos.sales.store.LocalBranchReportReadCodec
import com.ukkera.pos.sales.store.LocalBranchSummaryCodec
import com.ukkera.pos.sales.store.LocalFoodTableAssignmentProfileV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex

/** An owned credential snapshot bound to the SAME interactive session lifetime. */
public class LocalWorkflowCredentialLease internal constructor(
    public val credentials: LocalGatewayCredentials,
    private val currentLifetime: () -> Boolean,
    private val retireOriginalSession: () -> Unit,
    private val originalSession: LocalWorkflowSessionAssociation?,
    acquiredCurrent: AcquiredLocalWorkflowCurrent? = null,
    private val onInvalidateCachedView: () -> Unit = {},
    private val trySilentRefreshOnDenied: (suspend () -> Boolean)? = null,
) {
    public constructor(credentials: LocalGatewayCredentials, currentLifetime: () -> Boolean) :
        this(credentials, currentLifetime, {}, null)

    private val terminalObserved = MutableStateFlow(false)
    private val acquired = MutableStateFlow(acquiredCurrent)
    public fun isCurrent(): Boolean = currentLifetime()
    internal fun invalidateCachedView() { onInvalidateCachedView() }
    public fun destroy() {
        acquired.value = null
        credentials.bearer.destroy()
    }

    internal fun hasAcquiredCurrent(endpoint: LocalMasterClient): Boolean =
        acquired.value?.endpoint === endpoint

    /** The direct endpoint was observed while acquiring this exact credential lease. Only
     * one caller may use the observation. Actual lookup and execution still reauthenticate. */
    internal fun takeAcquiredCurrent(endpoint: LocalMasterClient): LocalSessionViewResult.Current? {
        val checked = acquired.value ?: return null
        if (checked.endpoint !== endpoint || !isCurrent() ||
            originalSession?.matches(checked.view) != true || !acquired.compareAndSet(checked, null)) return null
        return LocalSessionViewResult.Current(checked.view)
    }

    /** Denial or conflicting session metadata ends only the original installed attachment.
     * For remote clients using cached views, an expired access token triggers one serialized
     * silent refresh before retiring the session; genuine Master revocation or work expiry
     * still fails closed immediately. */
    internal suspend fun observeSession(endpoint: LocalAuthenticationService): LocalSessionViewResult {
        val observation = endpoint.current(credentials)
        val conflictingSession = observation is LocalSessionViewResult.Current &&
            originalSession?.matches(observation.view) == false
        if (observation == LocalSessionViewResult.Denied && !conflictingSession && trySilentRefreshOnDenied != null) {
            val refreshed = try {
                trySilentRefreshOnDenied.invoke()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (refreshed) {
                // Access token rotated cleanly into the successor attachment; return Busy
                // (mapped to RETRY_LATER) so in-flight callers never emit a false SESSION_ENDED.
                return LocalSessionViewResult.Busy
            }
        }
        if ((observation == LocalSessionViewResult.Denied || conflictingSession) &&
            terminalObserved.compareAndSet(false, true)) {
            try { retireOriginalSession() } catch (_: Exception) {
                // The installed owner fences its lifecycle in finally. Exact failed negative
                // holders remain in that owner's existing retry custody; this is not close.
            }
        }
        if (conflictingSession) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
        return observation
    }

    override fun toString(): String = "LocalWorkflowCredentialLease([REDACTED])"
}

internal class AcquiredLocalWorkflowCurrent(
    val endpoint: LocalMasterClient,
    val view: LocalSessionView,
)

/** Immutable nonsecret association, copied before the journal snapshot destroys its tokens.
 * Policy revision and resource grants can change within the same original session. */
internal class LocalWorkflowSessionAssociation(row: StoredClientSessionV1) {
    private val identity = row.identity
    private val login = row.login
    private val sessionId = row.sessionId
    private val generation = row.generation
    private val accessExpiresAt = row.accessExpiresAt
    private val workExpiresAt = row.workExpiresAt

    fun matches(view: LocalSessionView): Boolean =
        identity == LocalClientIdentity(view.scope, view.actorId, view.deviceId) &&
            login == view.login && sessionId == view.sessionId && generation == view.generation &&
            accessExpiresAt == view.accessExpiresAt && workExpiresAt == view.workExpiresAt &&
            view.policy.actorId == identity.actorId && view.policy.scope == identity.scope

    override fun toString(): String = "LocalWorkflowSessionAssociation([REDACTED])"
}

/** The root must not return a login for a different actor or retain a lease after lock/close. */
public fun interface LocalWorkflowCredentialSource {
    public suspend fun acquire(): LocalWorkflowCredentialLease?
}

/** Actual composition registry hints only. This cannot install a handler or authorize a command. */
public class LocalWorkflowInstallation private constructor(
    commands: Set<CommandKey>,
    reads: Set<ReadKey>,
    internal val directoryProfile: LocalMasterRpcWorkflowProfile?,
) {
    /** Existing full-Master roots retain their original registry-key semantics. */
    public constructor(commands: Set<CommandKey>, reads: Set<ReadKey>) : this(commands, reads, null)

    private val commandKeys: Set<CommandKey> = commands.toSet()
    private val readKeys: Set<ReadKey> = reads.toSet()
    internal val policy: LocalWorkflowProfilePolicy? = directoryProfile?.let(LocalWorkflowProfilePolicy::forProfile)

    init { require(commandKeys.size <= 128 && readKeys.size <= 128) }

    internal val isRestricted: Boolean get() = directoryProfile != null
    internal val isLanBusiness: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS
    internal val isSupplierOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.SUPPLIERS
    internal val isWarehouseOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.WAREHOUSES
    internal val isReportsOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.REPORTS
    internal val isStockTransfersOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS
    internal val isKitchenOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.KITCHEN
    internal val isFoodChecksOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.FOOD_CHECKS
    internal val isFoodCashFinancialOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL
    internal val isFoodTableAssignmentsOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS
    internal val isRetailOrdersOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.RETAIL_ORDERS
    internal val isPaymentCorrectionsOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS
    internal val isCustomerReceiptsOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS
    internal val isInvoiceCaptureOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE
    internal val isInvoiceMatchingOnly: Boolean get() = directoryProfile == LocalMasterRpcWorkflowProfile.INVOICE_MATCHING
    internal val isDirectoryOnly: Boolean get() = policy?.isDirectoryOnly == true
    internal val directoryKind: String? get() = policy?.directoryKind

    internal fun has(command: CommandKey): Boolean = command in commandKeys
    internal fun has(read: ReadKey): Boolean = read in readKeys
    internal fun allows(action: LocalAction): Boolean = policy?.allowsAction?.invoke(action) ?: true
    internal fun requireWorkflow(query: LocalWorkflowQuery) { policy?.validateWorkflow?.invoke(query) }
    internal fun requireReferences(query: LocalReferenceQuery) { policy?.validateReferences?.invoke(query) }
    internal fun requireIntent(intent: LocalCommandIntent) { policy?.validateIntent?.invoke(this, intent) }

    internal fun requireRead(request: ReadRequest) {
        if (!has(request.query)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        policy?.validateRead?.invoke(this, request)
    }

    internal fun requireMutation(action: LocalAction, request: MutationRequest) {
        if (isReportsOnly) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        if (!has(request.command)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        policy?.validateMutation?.invoke(this, action, request)
    }

    internal fun requireOriginal(entry: StoredClientIntentV1) {
        policy?.validateOriginal?.invoke(this, entry)
    }

    public companion object {
        /** Fixed explicit LAN vocabulary, not capability negotiation or employee authority. */
        public fun remoteBusiness(): LocalWorkflowInstallation = LocalWorkflowInstallation(
            LocalMasterLanBusinessRpcKeysV1.commandKeys, LocalMasterLanBusinessRpcKeysV1.readKeys,
            LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
        )

        /** Fixed bounded profile; shared configuration keys never install their other variants. */
        public fun directoryOnly(profile: LocalMasterRpcWorkflowProfile, supplierReferences: Boolean = false): LocalWorkflowInstallation {
            val keysProvider = LocalWorkflowProfilePolicy.forProfile(profile).directoryOnlyKeys
                ?: throw IllegalArgumentException("LAN business requires its authenticated journal composition")
            val (commands, reads) = keysProvider(supplierReferences)
            return LocalWorkflowInstallation(commands, reads, profile)
        }

        public fun supplierOnly(supplierReferences: Boolean = false): LocalWorkflowInstallation =
            directoryOnly(LocalMasterRpcWorkflowProfile.SUPPLIERS, supplierReferences)
    }
}

/**
 * Session client of the actually bound master client port and real durable client journal. It never
 * accepts a raw principal, arbitrary command, actor replacement, SQL, synthetic balance or script.
 * The kernel independently authorizes every request. Display hints do not supply authority.
 * This adapter does not create a transport, host a master or qualify a client-port implementation.
 */
public class LocalEndpointWorkflowGateway(
    private val endpoint: LocalMasterClient,
    private val journal: LocalClientIntentJournal,
    private val credentials: LocalWorkflowCredentialSource,
    private val installed: LocalWorkflowInstallation,
    /** A same-endpoint composition capability, not authority or remote qualification. */
    private val actionApprovals: LocalMasterApprovalClient? = if (installed.isRestricted) null else endpoint as? LocalMasterApprovalClient,
    /** Attached remote physical-companion vocabulary for acknowledging/recovering shared-journal physical originals on LAN_BUSINESS. */
    private val remotePhysicalInstallation: LocalWorkflowInstallation? = null,
    /** Branch currency for workflow input parsing/formatting; defaults to [Currency.EGP] for legacy roots. */
    private val branchCurrency: Currency = Currency.EGP,
) : LocalWorkflowGateway, LocalWorkflowLiveViews {
    init {
        require(actionApprovals == null || actionApprovals === endpoint)
        require(!installed.isRestricted || actionApprovals == null)
        require(remotePhysicalInstallation == null || installed.isLanBusiness)
    }
    private val approvalWorkflow = LocalActionApprovalWorkflow(actionApprovals, journal)
    private val documentDownloads = Mutex()
    private val accessRunner = LocalGatewayAccessRunner(
        endpoint = endpoint,
        owner = journal.owner,
        credentials = credentials,
        installed = installed,
        actionApprovalsBound = actionApprovals != null,
        retainForReceipt = ::retainForTransportReceipt,
        remotePhysicalInstallation = remotePhysicalInstallation,
        branchCurrency = branchCurrency,
    )
    /** Bounded in-memory record of Master-verified recorded results in THIS live gateway session
     * (never persisted to disk). Eliminates the redundant post-submit lookup RPC inside
     * acknowledgeRecorded() on LAN_BUSINESS when sessionId, generation, policyRevision, identity,
     * and retained result match identically. */
    private data class RecentlyVerifiedRecordedV1(
        val sessionId: DomainId,
        val sessionGeneration: SessionGeneration,
        val policyRevision: Revision,
        val identity: OperationIdentity,
        val result: StoredKernelResultV1,
    )
    private val recentlyVerifiedRecorded = LinkedHashMap<OperationId, RecentlyVerifiedRecordedV1>(16)

    /** Bounded non-authoritative selector-key hint mapping recently staged orderId -> distinct SKU IDs
     * so opening the Payment sheet for a brand-new orderId fetches all projections in ONE coherent
     * Master `pos.changes.snapshot-batch` RPC instead of sequential discovery `snapshot` RPCs. */
    private val recentOrderSkuHints = LinkedHashMap<DomainId, List<DomainId>>(16)

    private val checkoutPrefetchClient: OrderCheckoutPrefetchChangesClient? =
        if (endpoint is LocalMasterChangesClient && endpoint is LocalMasterChangesBatchClient &&
            (installed.isLanBusiness || !installed.isRestricted)
        ) {
            if (endpoint is LocalMasterChangesPullBatchClient) {
                PullBatchOrderCheckoutPrefetchChangesClient(endpoint, endpoint, endpoint)
            } else {
                OrderCheckoutPrefetchChangesClient(endpoint, endpoint)
            }
        } else null

    private val readViews: LocalWorkflowReadViewCoordinator? = (endpoint as? LocalMasterChangesClient)?.let { client ->
        journal.readViews?.let { store ->
            val changesClient = checkoutPrefetchClient ?: client
            LocalWorkflowReadViewCoordinator(
                changesClient,
                store,
                installed.directoryProfile ?: LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                allowMasterLocalOnlyFallback = !installed.isRestricted,
            )
        }
    }

    private fun recordRecentlyVerified(access: GatewayAccess, entry: StoredClientIntentV1, result: StoredKernelResultV1) {
        if (!installed.isLanBusiness || entry.localAction in physicalActions || entry.actionApproval != null) return
        if (recentlyVerifiedRecorded.size >= 64 && entry.operationId !in recentlyVerifiedRecorded) {
            val oldest = recentlyVerifiedRecorded.entries.iterator()
            if (oldest.hasNext()) { oldest.next(); oldest.remove() }
        }
        recentlyVerifiedRecorded[entry.operationId] = RecentlyVerifiedRecordedV1(
            sessionId = access.view.sessionId,
            sessionGeneration = access.view.generation,
            policyRevision = access.view.policy.revision,
            identity = entry.identity(),
            result = result,
        )
    }

    private fun recordOrderSkuHints(intent: LocalCommandIntent) {
        if (intent.action != LocalAction.ORDER_CREATE && intent.action != LocalAction.ORDER_REPLACE) return
        val orderId = (intent.values.firstOrNull { it.field == LocalField.ORDER_ID }?.value as? LocalScalarValue.Identifier)?.value
            ?: intent.reference?.takeIf { it.kind == LocalRecordKind.ORDER }?.id
            ?: return
        val skuIds = intent.lines.asSequence()
            .mapNotNull { line ->
                (line.values.firstOrNull { it.field == LocalField.SKU_ID }?.value as? LocalScalarValue.Reference)
                    ?.value?.takeIf { it.kind == LocalRecordKind.SKU }?.id
            }
            .distinct()
            .take(16)
            .toList()
        if (skuIds.isEmpty()) return
        if (recentOrderSkuHints.size >= 16 && orderId !in recentOrderSkuHints) {
            val oldest = recentOrderSkuHints.entries.iterator()
            if (oldest.hasNext()) { oldest.next(); oldest.remove() }
        }
        recentOrderSkuHints[orderId] = skuIds
    }

    private fun buildOrderCheckoutPrefetchSelections(access: GatewayAccess, query: LocalWorkflowQuery): List<ReadRequest>? {
        if (query.cursor != null || query.search.isNotBlank()) return null
        if (query.workflow == LocalWorkflow.CASH && query.reference == null &&
            (query.cash?.section ?: LocalCashSection.MY_CASH) == LocalCashSection.MY_CASH
        ) {
            if (!installed.has(LocalCashReadCodec.QUERY) ||
                !access.hasHint(Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM), access.view.actorId)
            ) return null
            val selections = ArrayList<ReadRequest>(2)
            selections += LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)
            if (access.allow(LocalAction.CASH_DROP_TO_SAFE) || access.allow(LocalAction.CASH_DELIVER_COUNTED)) {
                selections += LocalCashReadCodec.request(LocalCashQueryV1.SafeChoices())
            }
            return selections.takeIf { it.size > 1 }
        }
        if (query.workflow == LocalWorkflow.CHECKOUT && query.reference == null) {
            if (!installed.has(LocalConfigurationProfile.QUERY) ||
                !installed.has(LocalCashReadCodec.QUERY) ||
                !access.hasHint(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM)) ||
                !access.hasHint(Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM), access.view.actorId)
            ) return null
            return listOf(
                ReadRequest(
                    LocalConfigurationProfile.QUERY,
                    LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, limit = 25)),
                ),
                LocalCashReadCodec.request(LocalCashQueryV1.OwnCash),
            )
        }
        if (query.workflow != LocalWorkflow.CHECKOUT) return null
        val orderId = query.reference?.takeIf { it.kind == LocalRecordKind.ORDER }?.id ?: return null
        val orderReq = when {
            installed.has(LocalOrderReadCodecV2.QUERY) -> LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(orderId))
            installed.has(LocalOrderReadCodec.QUERY) -> LocalOrderReadCodec.request(LocalOrderQueryV1.Order(orderId))
            else -> return null
        }
        val selections = ArrayList<ReadRequest>(6)
        selections += orderReq
        val skuIds = recentOrderSkuHints[orderId].orEmpty()
        if (skuIds.isNotEmpty() && installed.has(LocalConfigurationProfile.QUERY) &&
            access.allow(LocalAction.ORDER_REPLACE, orderId) &&
            access.hasHint(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM))
        ) {
            for (skuId in skuIds) {
                val req = ReadRequest(
                    LocalConfigurationProfile.QUERY,
                    LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = skuId)),
                )
                if (selections.none { it.query == req.query && it.payload == req.payload }) {
                    selections += req
                }
            }
        }
        if (installed.has(LocalCashReadCodec.QUERY) &&
            access.hasHint(Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM))
        ) {
            val cashReq = LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)
            if (selections.none { it.query == cashReq.query && it.payload == cashReq.payload }) {
                selections += cashReq
            }
        }
        if (installed.has(LocalConfigurationProfile.QUERY) &&
            access.hasHint(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM))
        ) {
            val tenderReq = ReadRequest(
                LocalConfigurationProfile.QUERY,
                LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.TENDER, limit = 32)),
            )
            if (selections.none { it.query == tenderReq.query && it.payload == tenderReq.payload }) {
                selections += tenderReq
            }
        }
        if (selections.size <= 1 || selections.size > MAX_CLIENT_READ_VIEW_SELECTORS_V1 ||
            selections.sumOf { it.payload.size.toLong() } > 65_536
        ) return null
        return selections
    }

    override suspend fun downloadPurchasingDocument(documentId: DomainId, files: LocalPurchasingDocumentFiles,
        isCurrent: () -> Boolean): LocalPurchasingDocumentDownloadResult = documentDownloads.withLock {
        if (installed.isRestricted) return@withLock LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.NOT_IMPLEMENTED)
        var destination: LocalPurchasingDocumentFileDestination? = null
        val result = try {
            if (!files.bound) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
            if (!isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
            val original = withAccess { readDocumentaryDownloadSource(it, documentId) }
            if (!isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
            // No financial journal lock or credential is held across an external native dialog.
            when (val chosen = files.chooseDestination(original.originalFileName, original.media, isCurrent)) {
                LocalPurchasingDocumentFileDestinationSelection.Cancelled -> LocalPurchasingDocumentDownloadResult.Cancelled(documentId)
                is LocalPurchasingDocumentFileDestinationSelection.Unavailable ->
                    LocalPurchasingDocumentDownloadResult.Unavailable(documentId, documentaryFileProblem(chosen.problem))
                is LocalPurchasingDocumentFileDestinationSelection.Chosen -> {
                    destination = chosen.destination
                    withAccess { access ->
                        if (!isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
                        if (readDocumentaryDownloadSource(access, documentId) != original)
                            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                        val bytes = reconstructDocumentaryDownload(access, original, isCurrent)
                        try {
                            revalidateDocumentaryDownload(access, original, bytes)
                            access.checkCurrent()
                            if (!isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
                            when (val written = chosen.destination.write(bytes) { isCurrent() && access.lease.isCurrent() }) {
                                LocalPurchasingDocumentFileIoResult.Succeeded -> Unit
                                is LocalPurchasingDocumentFileIoResult.Unavailable -> throw GatewayFailure(documentaryFileProblem(written.problem))
                            }
                            access.checkCurrent()
                            if (!isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
                            when (val closed = chosen.destination.close()) {
                                LocalPurchasingDocumentFileIoResult.Succeeded -> Unit
                                is LocalPurchasingDocumentFileIoResult.Unavailable -> throw GatewayFailure(documentaryFileProblem(closed.problem))
                            }
                            LocalPurchasingDocumentDownloadResult.Saved(documentId)
                        } finally { bytes.fill(0) }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                try {
                    val cleanup = destination?.abort()
                    if (destination != null && cleanup != LocalPurchasingDocumentFileIoResult.Succeeded)
                        cancelled.addSuppressed(IllegalStateException("Document output cleanup remains unresolved"))
                } catch (failure: Exception) {
                    if (failure !== cancelled) cancelled.addSuppressed(failure)
                }
            }
            // The runtime-owned destination registry retains failed cleanup across retirement.
            throw cancelled
        } catch (failure: GatewayFailure) { LocalPurchasingDocumentDownloadResult.Unavailable(documentId, failure.problem) }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "downloadPurchasingDocument", failure); LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.STORAGE_UNCERTAIN) }
        if (result !is LocalPurchasingDocumentDownloadResult.Saved && destination != null) {
            val cleanup = withContext(NonCancellable) {
                try { destination?.abort() } catch (_: Exception) { null }
            }
            if (cleanup != LocalPurchasingDocumentFileIoResult.Succeeded)
                return@withLock LocalPurchasingDocumentDownloadResult.Unavailable(documentId, LocalServiceProblem.STORAGE_UNCERTAIN)
        }
        result
    }

    override suspend fun savePurchasingDocument(capture: LocalPurchasingDocumentCapture,
        originalBytes: ByteArray): LocalPurchasingDocumentSourceResult {
        if (installed.isRestricted) return LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED, capture.documentId)
        // Snapshot bounded caller-owned bytes before the first suspension, including mutex wait.
        val maximum = if (capture.parentOriginalId == null) LocalPurchasingDocumentProfileV1.MAX_ORIGINAL_BYTES
            else LocalPurchasingDocumentProfileV1.MAX_ATTACHMENT_BYTES
        if (originalBytes.size !in 1..maximum) return LocalPurchasingDocumentSourceResult.Unavailable(
            LocalServiceProblem.INVALID_INPUT, capture.documentId)
        val ownedBytes = originalBytes.copyOf()
        return try {
            journal.requests.withLock {
                try {
                    withAccess { access ->
                        val action = if (capture.parentOriginalId == null) LocalAction.PURCHASING_DOCUMENT_CAPTURE else LocalAction.PURCHASING_DOCUMENT_ATTACH
                        if (documentaryKeys.any { !installed.has(it) }) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                        if (!access.allow(action, capture.documentId)) throw GatewayFailure(LocalServiceProblem.DENIED)
                        // A repeated UI identity cannot replace bytes or fabricate another step schedule.
                        val existing = required(journal.documentarySource(capture.documentId))
                        if (existing != null) {
                            existing.validate(journal.owner)
                            val bytes = existing.copyOriginalBytes()
                            val manifest = existing.begin
                            try {
                                if (!bytes.contentEquals(ownedBytes) || manifest.supplierId != capture.supplierId ||
                                    manifest.expectedSupplierRevision != capture.expectedSupplierRevision ||
                                    manifest.supplierReferenceOriginal != capture.supplierReferenceOriginal || manifest.documentDate != capture.documentDate ||
                                    manifest.purpose != capture.purpose || manifest.media != capture.media || manifest.originalFileName != capture.originalFileName ||
                                    manifest.parentOriginalId != capture.parentOriginalId || manifest.correctionOf != capture.correctionOf ||
                                    manifest.correctionReason != capture.correctionReason ||
                                    existing.complete.expectedParentAttachmentsRevision != capture.expectedParentAttachmentsRevision)
                                    throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                            } finally { bytes.fill(0) }
                            return@withAccess LocalPurchasingDocumentSourceResult.Saved(capture.documentId)
                        }
                        val content = LocalPurchasingDocumentCodecV1.content(ownedBytes)
                        val begin = LocalBeginPurchasingDocumentV1(capture.documentId, capture.supplierId,
                            capture.expectedSupplierRevision, capture.supplierReferenceOriginal, capture.documentDate,
                            capture.purpose, capture.media, capture.originalFileName, content.byteLength,
                            content.exactBytesDigest, content.chunkDigests, capture.parentOriginalId, capture.correctionOf, capture.correctionReason)
                        val beginOperation = OperationId.random()
                        val source = journal.prepareDocumentarySource(beginOperation, begin,
                            content.chunkDigests.map { OperationId.random() }, OperationId.random(),
                            LocalCompletePurchasingDocumentV1(capture.documentId, beginOperation, capture.expectedParentAttachmentsRevision), ownedBytes)
                        access.checkCurrent()
                        when (journal.saveDocumentarySource(source)) {
                            JournalWrite.DURABLE -> LocalPurchasingDocumentSourceResult.Saved(capture.documentId)
                            JournalWrite.NO_CAPACITY -> LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.RETRY_LATER, capture.documentId)
                            else -> LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN, capture.documentId)
                        }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: GatewayFailure) { LocalPurchasingDocumentSourceResult.Unavailable(failure.problem, capture.documentId) }
                catch (_: IllegalArgumentException) { LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.INVALID_INPUT, capture.documentId) }
                catch (failure: Exception) { logGatewayException("gateway.workflow", "savePurchasingDocument", failure); LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN, capture.documentId) }
            }

        } finally { ownedBytes.fill(0) }
    }

    override suspend fun purchasingDocumentSources(): LocalPurchasingDocumentSourcesResult = journal.requests.withLock {
        if (installed.isRestricted) return@withLock LocalPurchasingDocumentSourcesResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED)
        try {
            withAccess { access ->
                val sources = required(journal.documentarySources())
                // No source content is returned through a different actor or a stale grant cache.
                LocalPurchasingDocumentSourcesResult.Available(sources.filter { source ->
                    access.allow(if (source.begin.parentOriginalId == null) LocalAction.PURCHASING_DOCUMENT_CAPTURE
                        else LocalAction.PURCHASING_DOCUMENT_ATTACH, source.documentId)
                }.map { source -> source.validate(journal.owner)
                    LocalPurchasingDocumentSourceSummary(source.documentId, source.begin.originalFileName,
                        source.begin.byteLength, source.begin.parentOriginalId) })
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) { LocalPurchasingDocumentSourcesResult.Unavailable(failure.problem) }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "purchasingDocumentSources", failure); LocalPurchasingDocumentSourcesResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN) }
    }

    override suspend fun transferPurchasingDocument(documentId: DomainId): LocalPurchasingDocumentTransferResult = journal.requests.withLock {
        if (installed.isRestricted) return@withLock LocalPurchasingDocumentTransferResult.Unresolved(documentId, null, LocalServiceProblem.NOT_IMPLEMENTED)
        var currentOperation: OperationId? = null
        try {
            withAccess { access ->
                val source = required(journal.documentarySource(documentId)) ?: throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                source.validate(journal.owner)
                val action = if (source.begin.parentOriginalId == null) LocalAction.PURCHASING_DOCUMENT_CAPTURE else LocalAction.PURCHASING_DOCUMENT_ATTACH
                // A reviewed retry never erases or dispatches its refused predecessor again.
                for (previous in source.priorCompletionOperationIds) {
                    currentOperation = previous
                    archiveStaleDocumentaryCompletion(access, source, previous)
                }
                val requests = listOf(source.beginRequest()) + source.chunkOperationIds.indices.map(source::chunkRequest) + source.latestCompleteRequest()
                for (request in requests) {
                    currentOperation = request.operationId
                    access.checkCurrent()
                    var entry = required(journal.find(request.operationId))
                    if (entry == null) {
                        if (required(journal.pending()).isNotEmpty()) throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                        if (!installed.has(request.command)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                        if (!access.allow(action, documentId)) throw GatewayFailure(LocalServiceProblem.DENIED)
                        val digest = request.payload.copyBytes().useWiped { sha256(it).value }
                        val intent = LocalCommandIntent(request.operationId, action, 1, null,
                            listOf(LocalScalarInput(LocalField.DOCUMENT_ID, LocalScalarValue.Identifier(documentId)),
                                LocalScalarInput(LocalField.PURCHASING_DOCUMENT_BODY_DIGEST, LocalScalarValue.Text(digest))))
                        val staged = StoredClientIntentV1.staged(journal.owner, intent, request,
                            text("Transfer documentary original", "نقل أصل مستندي"),
                            listOf(recordValue(text("Document", "المستند"), literal(documentId.value))))
                        when (journal.stage(staged)) {
                            JournalWrite.DURABLE -> Unit
                            JournalWrite.NO_CAPACITY -> throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                            else -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                        }
                        entry = staged
                    }
                    if (entry.owner != journal.owner || entry.localAction != action || entry.request().command != request.command ||
                        entry.request().payload != request.payload || entry.request().actionApprovalId != null)
                        throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                    val reply = when (val found = access.lookup(entry)) {
                        is LookupReply.Found -> found.result
                        is LookupReply.AbsentAtCurrentWriter -> {
                            if (found.operationId != request.operationId || entry.recorded != null || entry.acknowledged)
                                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                            if (!access.canContinue(entry)) throw GatewayFailure(LocalServiceProblem.DENIED)
                            if (journal.markDispatched(request.operationId) != JournalWrite.DURABLE)
                                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                            access.checkCurrent()
                            when (val sent = access.execute(entry, request)) {
                                is MutationReply.Recorded -> sent
                                is MutationReply.Deferred -> throw GatewayFailure(
                                    if (sent.operationId == request.operationId) problem(sent.reason) else LocalServiceProblem.STORAGE_UNCERTAIN)
                                is MutationReply.IdentityConflict -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                            }
                        }
                        is LookupReply.Deferred -> throw GatewayFailure(
                            if (found.operationId == request.operationId) problem(found.reason) else LocalServiceProblem.STORAGE_UNCERTAIN)
                        is LookupReply.IdentityConflict -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                    }
                    access.checkCurrent()
                    val body = validateDocumentaryTransferResult(source, request, reply)
                    val recorded = StoredKernelResultV1.from(reply)
                    if (entry.recorded != null && entry.recorded != recorded ||
                        journal.remember(request.operationId, recorded) != JournalWrite.DURABLE)
                        throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                    if (!reply.committed) return@withAccess LocalPurchasingDocumentTransferResult.Rejected(documentId, request.operationId, body.code)
                    // Technical transfer acknowledgements retain every immutable archived step/result.
                    // No money instruction, source deletion or Master evidence removal occurs here.
                    if (journal.acknowledge(request.operationId, recorded) != JournalWrite.DURABLE)
                        throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                }
                LocalPurchasingDocumentTransferResult.Captured(documentId, source.latestCompleteOperationId)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) { LocalPurchasingDocumentTransferResult.Unresolved(documentId, currentOperation, failure.problem) }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "transferPurchasingDocument", failure); LocalPurchasingDocumentTransferResult.Unresolved(documentId, currentOperation, LocalServiceProblem.STORAGE_UNCERTAIN) }
    }

    override suspend fun retryPurchasingDocumentCompletion(documentId: DomainId,
        refusedCompleteOperationId: OperationId, newParentAttachmentsRevision: Revision): LocalPurchasingDocumentSourceResult =
        journal.requests.withLock {
            if (installed.isRestricted) return@withLock LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED, documentId)
            try {
                withAccess { access ->
                    if (!installed.has(LocalPurchasingDocumentProfileV1.COMPLETE)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                    if (!access.allow(LocalAction.PURCHASING_DOCUMENT_ATTACH, documentId)) throw GatewayFailure(LocalServiceProblem.DENIED)
                    val source = required(journal.documentarySource(documentId)) ?: throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                    source.validate(journal.owner)
                    if (source.begin.parentOriginalId == null) throw GatewayFailure(LocalServiceProblem.INVALID_INPUT)
                    val retained = required(journal.find(refusedCompleteOperationId)) ?: throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                    requireStaleDocumentaryCompletion(access, source, retained)
                    val latest = LocalPurchasingDocumentCodecV1.decodeComplete(source.latestCompleteRequest().payload)
                    val next = when {
                        source.latestCompleteOperationId == refusedCompleteOperationId -> {
                            // A bad submitted CAS may be ahead of the real parent. The Master,
                            // not local numeric ordering, decides whether this reviewed CAS is current.
                            if (newParentAttachmentsRevision.value < 1 ||
                                newParentAttachmentsRevision == latest.expectedParentAttachmentsRevision)
                                throw GatewayFailure(LocalServiceProblem.INVALID_INPUT)
                            if (source.completionAttemptCount >= MAX_CLIENT_DOCUMENTARY_COMPLETION_ATTEMPTS)
                                throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                            source.prepareCompletionRetry(OperationId.random(), newParentAttachmentsRevision)
                        }
                        // Lost local save reply: recover the exact immediate child, not another attempt.
                        source.priorCompletionOperationIds.lastOrNull() == refusedCompleteOperationId &&
                            latest.expectedParentAttachmentsRevision == newParentAttachmentsRevision -> source
                        else -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                    }
                    access.checkCurrent()
                    when (journal.appendDocumentaryCompletionRetry(next)) {
                        JournalWrite.DURABLE -> Unit
                        JournalWrite.NO_CAPACITY -> throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                        else -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                    }
                    archiveStaleDocumentaryCompletion(access, next, refusedCompleteOperationId)
                    // Private save only. Dispatch of the new immutable completion is a separate action.
                    LocalPurchasingDocumentSourceResult.Saved(documentId)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: GatewayFailure) { LocalPurchasingDocumentSourceResult.Unavailable(failure.problem, documentId) }
            catch (failure: Exception) { logGatewayException("gateway.workflow", "retryPurchasingDocumentCompletion", failure); LocalPurchasingDocumentSourceResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN, documentId) }
        }

    private suspend fun requireStaleDocumentaryCompletion(access: GatewayAccess,
        source: StoredClientDocumentarySourceV1, entry: StoredClientIntentV1): StoredKernelResultV1 {
        if (!source.hasClosedStaleCompletion(entry)) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        val found = access.lookup(entry)
        if (found is LookupReply.Deferred) throw GatewayFailure(
            if (found.operationId == entry.operationId) problem(found.reason) else LocalServiceProblem.STORAGE_UNCERTAIN)
        if (found !is LookupReply.Found) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        val value = validateDocumentaryTransferResult(source, entry.request(), found.result)
        if (found.result.committed || value.code != "purchasing.document.stale_revision")
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        val result = StoredKernelResultV1.from(found.result)
        if (entry.recorded != result) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        return result
    }

    private suspend fun archiveStaleDocumentaryCompletion(access: GatewayAccess,
        source: StoredClientDocumentarySourceV1, operationId: OperationId) {
        val entry = required(journal.find(operationId)) ?: throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        val result = requireStaleDocumentaryCompletion(access, source, entry)
        access.checkCurrent()
        if (journal.acknowledge(operationId, result) != JournalWrite.DURABLE)
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
    }

    // Never hold the financial journal's request mutex across a native dialog/file operation:
    // the original session's protected current/refresh monitor must remain able to invalidate it.
    private val reportExports = Mutex()

    override suspend fun exportBranchReport(selection: LocalBranchReportExportSelection, files: LocalBranchReportFileDelivery,
        lifetime: LocalBranchReportExportLifetime, progress: (LocalBranchReportExportProgress) -> Unit): LocalBranchReportExportResult = reportExports.withLock {
        if (installed.isRestricted && !installed.isReportsOnly && !installed.isLanBusiness)
            return@withLock LocalBranchReportExportResult.Unavailable(serviceProblem = LocalServiceProblem.NOT_IMPLEMENTED)
        try { withAccess { exportLocalBranchReport(it, selection, files, lifetime, progress) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) { LocalBranchReportExportResult.Unavailable(serviceProblem = failure.problem) }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "exportBranchReport", failure); LocalBranchReportExportResult.Unavailable(serviceProblem = LocalServiceProblem.UNAVAILABLE) }
    }

    override suspend fun branchReportExports(files: LocalBranchReportFileDelivery, lifetime: LocalBranchReportExportLifetime,
        after: DomainId?): LocalBranchReportExportHistory = reportExports.withLock {
        if (installed.isRestricted && !installed.isReportsOnly && !installed.isLanBusiness)
            return@withLock LocalBranchReportExportHistory.Unavailable(serviceProblem = LocalServiceProblem.NOT_IMPLEMENTED)
        try { withAccess { listLocalBranchReportExports(it, files, lifetime, after) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) { LocalBranchReportExportHistory.Unavailable(serviceProblem = failure.problem) }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "branchReportExports", failure); LocalBranchReportExportHistory.Unavailable(serviceProblem = LocalServiceProblem.UNAVAILABLE) }
    }

    override suspend fun recoverBranchReportExport(exportId: DomainId, files: LocalBranchReportFileDelivery,
        lifetime: LocalBranchReportExportLifetime): LocalBranchReportExportResult = reportExports.withLock {
        if (installed.isRestricted && !installed.isReportsOnly && !installed.isLanBusiness)
            return@withLock LocalBranchReportExportResult.Unavailable(serviceProblem = LocalServiceProblem.NOT_IMPLEMENTED, exportId = exportId)
        try { withAccess { recoverLocalBranchReportExport(it, exportId, files, lifetime) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) { LocalBranchReportExportResult.Unavailable(serviceProblem = failure.problem, exportId = exportId) }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "recoverBranchReportExport", failure); LocalBranchReportExportResult.Unavailable(serviceProblem = LocalServiceProblem.UNAVAILABLE, exportId = exportId) }
    }

    override public suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
        com.ukkera.pos.diagnostics.PosActionTrace.trace("TAB_READ", detail = query.workflow.name) {
            journal.requests.withLock {
                try { withAccess { access ->
                    // Multi-source supervisor exceptions disclosure reads each optional source directly so
                    // partial authorization denial discloses restricted sources without failing the whole view
                    // or exceeding single-batch readView projection ceilings.
                    val page = if (query.workflow == LocalWorkflow.EXCEPTIONS) readPage(access, query)
                        else {
                            val prefetch = checkoutPrefetchClient
                            val plan = if (prefetch != null && readViews != null) {
                                buildOrderCheckoutPrefetchSelections(access, query)
                            } else null
                            if (prefetch != null && plan != null) prefetch.arm(plan)
                            try {
                                readViews?.read(access, query, ::readPage) ?: readPage(access, query)
                            } finally {
                                prefetch?.clear()
                            }
                        }
                    LocalReadResult.Available(page)
                } }
                catch (cancelled: CancellationException) { invalidateAfterReadFailure(); throw cancelled }
                catch (failure: GatewayFailure) { invalidateAfterReadFailure(); LocalReadResult.Unavailable(failure.problem) }
                catch (failure: Exception) { logGatewayException("gateway.workflow", "read", failure); invalidateAfterReadFailure(); LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            }
        }

    private suspend fun readPage(access: GatewayAccess, query: LocalWorkflowQuery): LocalWorkflowPage =
        if (installed.isCustomerReceiptsOnly) {
            installed.requireWorkflow(query)
            customerReceiptWorkflow(access, query)
        } else if (installed.isFoodCashFinancialOnly) {
            installed.requireWorkflow(query)
            foodCashFinancialWorkflow(access, query)
        } else if (installed.isFoodChecksOnly) {
            installed.requireWorkflow(query)
            foodCheckWorkflow(access, query)
        } else readLocalWorkflow(access, query)

    override public fun readUpdates(query: LocalWorkflowQuery): Flow<LocalWorkflowReadUpdate> =
        readUpdates(query) { true }

    override public fun readUpdates(query: LocalWorkflowQuery, pollingAllowed: () -> Boolean): Flow<LocalWorkflowReadUpdate> = flow {
        // Defer background polling while this view owns an active form or foreground operation.
        fun canPoll(): Boolean = pollingAllowed()
        if (query.workflow == LocalWorkflow.EXCEPTIONS) return@flow
        val changeSignal = endpoint as? LocalMasterChangeSignal
        if (changeSignal != null) {
            if (query.workflow == LocalWorkflow.REPORTS && query.branchReport?.after != null) return@flow
            var lastObserved = changeSignal.commitSequence.value
            var pendingChange = false
            while (currentCoroutineContext().isActive) {
                if (!pendingChange) {
                    val nextSeq = changeSignal.commitSequence.first { it != lastObserved }
                    lastObserved = nextSeq
                    // Coalesce burst commits over 150ms before running a single authorized local read.
                    delay(150L)
                    lastObserved = changeSignal.commitSequence.value
                    pendingChange = true
                } else {
                    delay(150L)
                    lastObserved = changeSignal.commitSequence.value
                }
                if (!canPoll()) continue
                if (!journal.requests.tryLock()) continue
                val update = try {
                    if (!canPoll()) {
                        null
                    } else {
                        pendingChange = false
                        try {
                            withAccess { access -> LocalWorkflowReadUpdate.Available(readPage(access, query)) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: GatewayFailure) {
                            LocalWorkflowReadUpdate.Unavailable(failure.problem)
                        } catch (failure: Exception) {
                            logGatewayException("gateway.workflow", "readUpdates.masterLive", failure)
                            LocalWorkflowReadUpdate.Unavailable(LocalServiceProblem.UNAVAILABLE)
                        }
                    }
                } finally {
                    journal.requests.unlock()
                }
                currentCoroutineContext().ensureActive()
                if (update != null) {
                    emit(update)
                    if (update is LocalWorkflowReadUpdate.Unavailable &&
                        (update.problem == LocalServiceProblem.DENIED || update.problem == LocalServiceProblem.SESSION_ENDED)
                    ) {
                        return@flow
                    }
                }
            }
            return@flow
        }
        val views = readViews ?: return@flow
        // Bounded adaptive repair polling: 1s while actively changing, exponentially backing off
        // 1s -> 2s -> 4s -> 8s -> 15s when idle so background tabs do not saturate Master locks.
        // Local mutex contention retries quickly (250ms) without increasing idle backoff.
        // Resets immediately to 1s whenever an update arrives or foreground actions resume polling.
        var pollDelayMs = 1_000L
        var retryDelayOverrideMs: Long? = null
        while (currentCoroutineContext().isActive) {
            delay(retryDelayOverrideMs ?: pollDelayMs)
            retryDelayOverrideMs = null
            if (!canPoll()) {
                pollDelayMs = 1_000L
                continue
            }
            var lockContended = false
            val update = com.ukkera.pos.diagnostics.PosActionTrace.trace("BACKGROUND_POLL", detail = query.workflow.name) {
                if (!journal.requests.tryLock()) {
                    lockContended = true
                    return@trace null
                }
                try {
                    if (!canPoll()) return@trace null
                    try { withAccess { access -> views.poll(access, query, ::readPage, ::canPoll) } }
                    catch (cancelled: CancellationException) { invalidateAfterReadFailure(); throw cancelled }
                    catch (failure: GatewayFailure) {
                        com.ukkera.pos.database.reportLocalMasterRpcReadFailure(
                            com.ukkera.pos.database.LocalMasterRpcReadStage.QUERY_EXECUTION, failure)
                        invalidateAfterReadFailure()
                        if (failure.problem == LocalServiceProblem.READ_RESTART_REQUIRED) LocalWorkflowReadUpdate.RestartRequired
                        else LocalWorkflowReadUpdate.Unavailable(failure.problem)
                    }
                    catch (failure: Exception) {
                        com.ukkera.pos.database.reportLocalMasterRpcReadFailure(
                            com.ukkera.pos.database.LocalMasterRpcReadStage.QUERY_EXECUTION, failure)
                        invalidateAfterReadFailure()
                        LocalWorkflowReadUpdate.Unavailable(LocalServiceProblem.UNAVAILABLE)
                    }
                } finally {
                    journal.requests.unlock()
                }
            }
            currentCoroutineContext().ensureActive()
            if (lockContended) {
                retryDelayOverrideMs = 250L
                continue
            }
            if (update != null) {
                pollDelayMs = 1_000L
                emit(update)
            } else {
                pollDelayMs = (pollDelayMs * 2L).coerceAtMost(15_000L)
            }
            if (update is LocalWorkflowReadUpdate.Unavailable &&
                (update.problem == LocalServiceProblem.DENIED || update.problem == LocalServiceProblem.SESSION_ENDED)) {
                return@flow // A new selection must use current authority and its own read cut.
            }
        }
    }

    override public suspend fun invalidateReadViews(): Unit = journal.requests.withLock { invalidateAfterReadFailure() }

    private suspend fun invalidateAfterReadFailure(): Unit = withContext(NonCancellable) {
        // Failure to erase a disposable cache must never revive or expose its data. Every
        // subsequent use still requires a current protected Master read and this exact lifetime.
        try { readViews?.invalidate() } catch (_: Exception) { /* cache remains unusable */ }
    }

    override suspend fun references(query: LocalReferenceQuery): LocalReferenceResult = journal.requests.withLock {
        try { withAccess { installed.requireReferences(query); LocalReferenceResult.Available(readLocalReferences(it, query)) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) { LocalReferenceResult.Unavailable(failure.problem) }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "references", failure); LocalReferenceResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
    }

    override suspend fun previewFood(input: LocalFoodPreviewInput): LocalFoodPricePreviewResult {
        if (installed.isRestricted && !installed.isFoodChecksOnly && !installed.isLanBusiness)
            return LocalFoodPricePreviewResult.Unavailable(LocalServiceProblem.NOT_IMPLEMENTED)
        // Snapshot before waiting for another action. LocalInputLine has identity equality;
        // the structural comparison also rejects edits while the protected reads are awaited.
        val selection = try { input.snapshot() }
        catch (_: IllegalArgumentException) { return LocalFoodPricePreviewResult.Unavailable(LocalServiceProblem.INVALID_INPUT) }
        return journal.requests.withLock {
            try {
                if (!selection.sameSelection(input)) invalid()
                val result = withAccess { access ->
                    if (!selection.sameSelection(input)) invalid()
                    val preview = if (installed.isFoodChecksOnly || installed.isLanBusiness) previewFoodCheckSelection(access, selection)
                        else previewLocalFoodSelection(access, selection)
                    access.checkCurrent()
                    if (!selection.sameSelection(input)) invalid()
                    LocalFoodPricePreviewResult.Available(preview)
                }
                if (!selection.sameSelection(input)) invalid()
                result
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: GatewayFailure) { LocalFoodPricePreviewResult.Unavailable(failure.problem, failure.field) }
            catch (failure: Exception) { logGatewayException("gateway.workflow", "previewFood", failure); LocalFoodPricePreviewResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
        }
    }

    override suspend fun previewActionApproval(operationId: OperationId): LocalActionApprovalResult = journal.requests.withLock {
        approvalOperation(operationId) { access, entry -> approvalWorkflow.preview(access, entry) }
    }

    override suspend fun issueActionApproval(operationId: OperationId, confirmationDigest: PayloadDigest,
        approverLogin: String, approverPassword: CharArray): LocalActionApprovalResult {
        if (installed.isRestricted) return LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
        // Caller owns this array. Snapshot bounded input BEFORE mutex wait/credential acquisition,
        // never retain an immutable password String and never sign the requestor out.
        if (approverPassword.size !in 4..1024) return LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.INVALID_INPUT)
        val login = try { LocalLoginIdentifier(approverLogin) }
        catch (_: IllegalArgumentException) { return LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.INVALID_INPUT) }
        val ownedPassword = approverPassword.copyOf()
        return try {
            journal.requests.withLock {
                approvalOperation(operationId) { access, entry ->
                    approvalWorkflow.issue(access, entry, confirmationDigest, login, ownedPassword)
                }
            }
        } finally { ownedPassword.fill('\u0000') }
    }

    override suspend fun lookupActionApproval(operationId: OperationId): LocalActionApprovalResult = journal.requests.withLock {
        approvalOperation(operationId) { access, entry -> approvalWorkflow.lookup(access, entry) }
    }

    override suspend fun retireActionApproval(operationId: OperationId): LocalActionApprovalResult =
        approvalOperation(operationId, readLocked = true) { access, entry ->
            // LocalActionApprovalWorkflow.retire serializes pre-RPC retirement setup and post-RPC
            // persistence under journal.requests.withLock while releasing it over the remote RPC
            // so concurrent status lookups stay non-blocking.
            approvalWorkflow.retire(access, entry)
        }

    override suspend fun beginActionApprovalReplacement(operationId: OperationId): LocalActionApprovalResult = journal.requests.withLock {
        approvalOperation(operationId) { access, entry -> approvalWorkflow.beginReplacement(access, entry) }
    }

    override public suspend fun stage(intent: LocalCommandIntent): LocalStageResult = journal.requests.withLock {
        var absenceEstablished = false
        var writeStarted = false
        try {
            withAccess { access ->
                val existing = required(journal.find(intent.operationId))
                if (existing != null) {
                    access.requireOriginal(existing)
                    if (existing.localAction != intent.action || existing.formVersion != intent.formVersion || existing.inputDigest != inputDigest(intent))
                        return@withAccess LocalStageResult.Uncertain(intent.operationId)
                    return@withAccess when (val recovered = recover(access, existing)) {
                        is LocalOperationResult.Pending -> LocalStageResult.Staged(recovered.operation)
                        is LocalOperationResult.Recorded -> LocalStageResult.Staged(pendingOriginal(existing.copy(
                            phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED.name,
                            recorded = requiredRecorded(access, existing)), submitAllowed = false))
                        is LocalOperationResult.Unresolved -> LocalStageResult.Uncertain(intent.operationId)
                    }
                }
                absenceEstablished = true
                installed.requireIntent(intent)
                // Do not let bypassing the Compose guard mint more work over this client's unknown
                // or unacknowledged result. Another session sharing the journal uses this same lock.
                val pending = required(journal.pending())
                pending.forEach(access::requireOriginal)
                if (pending.isNotEmpty()) return@withAccess LocalStageResult.NotStaged(LocalServiceProblem.RETRY_LATER)
                if (!supportsLocalForm(intent)) return@withAccess LocalStageResult.NotStaged(LocalServiceProblem.INVALID_INPUT)
                val stageAccess = if (intent.action == LocalAction.SALE_FINALIZE && intent.formVersion == 3 && readViews != null) {
                    access.withRetainedReadProvider { req -> readViews.retainedRead(access, req) }
                } else access
                val mapped = if (installed.isFoodCashFinancialOnly) prepareFoodCashFinancialIntent(stageAccess, intent)
                    else if (installed.isFoodChecksOnly) prepareFoodCheckIntent(stageAccess, intent)
                    else prepareLocalIntent(stageAccess, intent)
                access.checkCurrent()
                installed.requireMutation(intent.action, mapped.request)
                val entry = StoredClientIntentV1.staged(journal.owner, intent, mapped.request, mapped.label, mapped.summary)
                writeStarted = true
                when (journal.stage(entry)) {
                    JournalWrite.DURABLE -> {
                        access.checkCurrent()
                        recordOrderSkuHints(intent)
                        // No mutation was dispatched by stage, even when a subsequent lookup is unavailable.
                        LocalStageResult.Staged(pendingOriginal(entry, access.canContinue(entry)))
                    }
                    JournalWrite.NO_CAPACITY -> LocalStageResult.NotStaged(LocalServiceProblem.RETRY_LATER)
                    JournalWrite.IDENTITY_CONFLICT, JournalWrite.UNAVAILABLE -> LocalStageResult.Uncertain(intent.operationId)
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) {
            if (absenceEstablished && !writeStarted) LocalStageResult.NotStaged(failure.problem, failure.field)
            else LocalStageResult.Uncertain(intent.operationId)
        } catch (_: IllegalArgumentException) {
            if (absenceEstablished && !writeStarted) LocalStageResult.NotStaged(LocalServiceProblem.INVALID_INPUT)
            else LocalStageResult.Uncertain(intent.operationId)
        } catch (_: ArithmeticException) {
            if (absenceEstablished && !writeStarted) LocalStageResult.NotStaged(LocalServiceProblem.INVALID_INPUT)
            else LocalStageResult.Uncertain(intent.operationId)
        } catch (failure: Exception) { logGatewayException("gateway.workflow", "stage", failure); LocalStageResult.Uncertain(intent.operationId) }
    }

    override public suspend fun submit(operationId: OperationId): LocalOperationResult =
        com.ukkera.pos.diagnostics.PosActionTrace.trace("WRITE_SUBMIT") {
            journal.requests.withLock {
                operation(operationId, useAcquiredFinalizeCurrent = true) { access, entry ->
            // Dedicated native-payment entries are lookup-only here, even if their current result is
            // absent. In particular, generic submit can NEVER replay a physical Start.
            if (entry.localAction in physicalActions && !sqlFoodOriginalApply(entry)) return@operation recover(access, entry)
            val direct = endpoint as? LocalMasterEndpoint
            if (direct != null && !installed.isRestricted && entry.isStagedFinalize() &&
                direct.supportsStagedCollectionSubmission() && maySubmitStagedFinalize(access, entry))
                return@operation submitSaved(access, entry, direct)
            // For a brand-new STAGED non-physical, non-approval LAN_BUSINESS intent that has
            // never been dispatched on this client, submit directly to Master's idempotent execute
            // path instead of paying a redundant pre-execute lookup RPC. Any DISPATCH_UNRESOLVED,
            // recovered, physical, approval-bearing, or non-continuable entry still runs lookup first.
            if (installed.isLanBusiness && entry.isFreshStagedOrdinary() && access.canContinue(entry)) {
                return@operation submitSaved(access, entry)
            }
            // First recover the exact original identity; absence is not cancellation or new-ID
            // permission. Only the same immutable body may be continued, under fresh kernel auth.
            when (val lookup = access.lookup(entry)) {
                is LookupReply.Found -> publishRecorded(access, entry, lookup.result)
                is LookupReply.AbsentAtCurrentWriter -> {
                    if (lookup.operationId != operationId || entry.recorded != null || entry.acknowledged) {
                        PosDiag.warn(
                            component = "gateway.workflow",
                            event = "submit_absent_unresolved",
                            fields = mapOf(
                                "action" to entry.localAction.name,
                                "reason" to "state_mismatch",
                            ),
                        )
                        unresolved(operationId)
                    } else {
                        // Issuance lookup can attach only the SAME original receipt. An absent
                        // or consumed approval never permits the base unapproved command to run.
                        val continuation = reconcileApproval(access, entry)
                        if (continuation.actionApproval != null &&
                            continuation.actionApproval.localPhase != LocalActionApprovalPhase.ATTACHED)
                            LocalOperationResult.Pending(pendingOriginal(continuation, false))
                        else if (!access.canContinue(continuation)) {
                            PosDiag.warn(
                                component = "gateway.workflow",
                                event = "submit_absent_unresolved",
                                fields = mapOf(
                                    "action" to entry.localAction.name,
                                    "reason" to "continuation_denied",
                                ),
                            )
                            LocalOperationResult.Unresolved(operationId, LocalServiceProblem.DENIED)
                        } else submitSaved(access, continuation)
                    }
                }
                is LookupReply.Deferred -> {
                    PosDiag.warn(
                        component = "gateway.workflow",
                        event = "submit_lookup_deferred",
                        fields = mapOf(
                            "action" to entry.localAction.name,
                            "reason" to lookup.reason.name,
                        ),
                    )
                    LocalOperationResult.Unresolved(operationId,
                        if (lookup.operationId == operationId) problem(lookup.reason, entry.localAction) else LocalServiceProblem.UNAVAILABLE)
                }
                is LookupReply.IdentityConflict -> {
                    PosDiag.warn(
                        component = "gateway.workflow",
                        event = "submit_lookup_identity_conflict",
                        fields = mapOf("action" to entry.localAction.name),
                    )
                    unresolved(operationId)
                }
            }
        }
    }
    }

    private fun StoredClientIntentV1.isStagedFinalize(): Boolean =
        localAction == LocalAction.SALE_FINALIZE && localPhase == LocalPendingPhase.STAGED &&
            actionApproval == null && recorded == null && !acknowledged

    private fun StoredClientIntentV1.isFreshStagedOrdinary(): Boolean =
        localPhase == LocalPendingPhase.STAGED && recorded == null && !acknowledged &&
            actionApproval == null && localAction !in physicalActions

    private suspend fun maySubmitStagedFinalize(access: GatewayAccess, entry: StoredClientIntentV1): Boolean =
        try { access.canContinue(entry) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "maySubmitStagedFinalize", failure); false }

    private suspend fun submitSaved(access: GatewayAccess, entry: StoredClientIntentV1,
        direct: LocalMasterEndpoint? = null): LocalOperationResult {
        val id = entry.operationId
        val dispatched = journal.markDispatched(id)
        if (dispatched != JournalWrite.DURABLE) {
            PosDiag.warn(
                component = "gateway.workflow",
                event = "submit_mark_dispatched_failed",
                fields = mapOf("action" to entry.localAction.name, "write" to dispatched.name),
            )
            return unresolved(id)
        }
        access.checkCurrent()
        val original = entry.request()
        installed.requireMutation(entry.localAction, original)
        val reply = if (direct == null) access.execute(entry, original) else {
            access.requireOriginal(entry)
            direct.submitStagedCollection(access.lease.credentials, original, entry.identity())
        }
        return when (reply) {
            is MutationReply.Recorded -> {
                if (direct != null) return publishRecorded(access, entry, reply, retryReceipt = true)
                // Retain the committed observation even if the UI became locked while awaiting it.
                if (matches(entry, reply)) {
                    validateRecordedResult(entry, reply)
                    rememberRecorded(entry, StoredKernelResultV1.from(reply))
                }
                access.checkCurrent()
                publishRecorded(access, entry, reply)
            }
            is MutationReply.Deferred -> {
                PosDiag.warn(
                    component = "gateway.workflow",
                    event = "submit_execute_deferred",
                    fields = mapOf("action" to entry.localAction.name, "reason" to reply.reason.name),
                )
                access.checkCurrent()
                LocalOperationResult.Unresolved(id,
                    if (reply.operationId == id) problem(reply.reason, entry.localAction) else LocalServiceProblem.UNAVAILABLE)
            }
            is MutationReply.IdentityConflict -> {
                PosDiag.warn(
                    component = "gateway.workflow",
                    event = "submit_execute_identity_conflict",
                    fields = mapOf("action" to entry.localAction.name),
                )
                unresolved(id)
            }
        }
    }

    override public suspend fun lookup(operationId: OperationId): LocalOperationResult = journal.requests.withLock {
        operation(operationId) { access, entry -> recover(access, entry) }
    }

    override public suspend fun pending(cursor: String?): LocalPendingResult = journal.requests.withLock {
        try {
            withAccess { access ->
                val originals = required(journal.pending())
                // Validate the complete retained set before accepting a caller frontier.
                // Unsupported or malformed history never becomes an empty successful page.
                originals.forEach(access::requireOriginal)
                val after = cursor?.let {
                    if (!it.startsWith("p1:")) throw GatewayFailure(LocalServiceProblem.INVALID_INPUT)
                    try { OperationId(it.removePrefix("p1:")) } catch (_: IllegalArgumentException) { throw GatewayFailure(LocalServiceProblem.INVALID_INPUT) }
                }
                val entries = originals.sortedBy { it.operationId.value }
                    .filter { after == null || it.operationId.value > after.value }
                val page = entries.take(16)
                val result = ArrayList<LocalPendingOperation>(page.size)
                for (entry in page) {
                    // Current session identity alone is not sufficient: explicit result-recovery
                    // denies and original-actor/digest matching remain the kernel's decision.
                    when (val lookup = access.lookup(entry)) {
                        is LookupReply.Found -> {
                            if (!matches(entry, lookup.result)) throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                            validateRecordedResult(entry, lookup.result)
                            val stored = StoredKernelResultV1.from(lookup.result)
                            if (entry.recorded != null && entry.recorded != stored) throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                            val remembered = rememberRecorded(entry, stored)
                            if (remembered == JournalWrite.DURABLE) {
                                access.checkCurrent()
                                recordRecentlyVerified(access, entry, stored)
                            }
                            result += pendingOriginal(entry.copy(phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED.name, recorded = stored), false)
                        }
                        is LookupReply.AbsentAtCurrentWriter -> {
                            if (lookup.operationId != entry.operationId || entry.recorded != null) throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                            val continuation = reconcileApproval(access, entry)
                            result += pendingOriginal(continuation, access.canContinue(continuation))
                        }
                        is LookupReply.Deferred -> throw GatewayFailure(problem(lookup.reason))
                        is LookupReply.IdentityConflict -> throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                    }
                }
                access.checkCurrent()
                LocalPendingResult.Available(result, if (entries.size > page.size) "p1:${page.last().operationId.value}" else null)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) {
            PosDiag.warn(
                component = "gateway.workflow",
                event = "pending_failed",
                fields = mapOf("problem" to failure.problem.name),
            )
            LocalPendingResult.Unavailable(failure.problem)
        }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "pending", failure); LocalPendingResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
    }

    override public suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult = journal.requests.withLock {
        try {
            withAccess { access ->
                val entry = required(journal.find(operationId)) ?: throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                access.requireOriginal(entry)
                // Never archive an unobserved result, lost body, incomplete tail, or a caller's label.
                val retained = entry.recorded ?: throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                val cached = recentlyVerifiedRecorded[operationId]
                val verifiedInSession = installed.isLanBusiness &&
                    entry.localAction !in physicalActions &&
                    entry.actionApproval == null &&
                    cached != null &&
                    cached.sessionId == access.view.sessionId &&
                    cached.sessionGeneration == access.view.generation &&
                    cached.policyRevision == access.view.policy.revision &&
                    cached.identity == entry.identity() &&
                    cached.result == retained
                val actual = if (verifiedInSession) {
                    access.checkCurrent()
                    retained
                } else {
                    recentlyVerifiedRecorded.remove(operationId)
                    requiredRecorded(access, entry)
                }
                if (actual != retained) {
                    recentlyVerifiedRecorded.remove(operationId)
                    throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                }
                if (journal.acknowledge(operationId, actual) != JournalWrite.DURABLE) {
                    recentlyVerifiedRecorded.remove(operationId)
                    throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
                }
                recentlyVerifiedRecorded.remove(operationId)
                access.checkCurrent()
                LocalAcknowledgementResult.Acknowledged(operationId)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: GatewayFailure) {
            PosDiag.warn(
                component = "gateway.workflow",
                event = "acknowledge_failed",
                fields = mapOf("problem" to failure.problem.name),
            )
            if (failure.problem == LocalServiceProblem.SESSION_ENDED || failure.problem == LocalServiceProblem.DENIED) {
                recentlyVerifiedRecorded.clear()
            }
            LocalAcknowledgementResult.Unresolved(operationId, failure.problem)
        }
        catch (failure: Exception) { logGatewayException("gateway.workflow", "acknowledgeRecorded", failure); LocalAcknowledgementResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE) }
    }

    private suspend fun requiredRecorded(access: GatewayAccess, entry: StoredClientIntentV1): StoredKernelResultV1 {
        val lookup = access.lookup(entry)
        if (lookup is LookupReply.Deferred) throw GatewayFailure(problem(lookup.reason))
        if (lookup !is LookupReply.Found || !matches(entry, lookup.result)) throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
        validateRecordedResult(entry, lookup.result)
        return StoredKernelResultV1.from(lookup.result)
    }

    private suspend fun recover(access: GatewayAccess, entry: StoredClientIntentV1): LocalOperationResult = when (val lookup = access.lookup(entry)) {
        is LookupReply.Found -> publishRecorded(access, entry, lookup.result)
        is LookupReply.AbsentAtCurrentWriter -> if (lookup.operationId == entry.operationId && entry.recorded == null && !entry.acknowledged) {
            val continuation = reconcileApproval(access, entry)
            LocalOperationResult.Pending(pendingOriginal(continuation, access.canContinue(continuation)))
        } else unresolved(entry.operationId)
        is LookupReply.Deferred -> LocalOperationResult.Unresolved(entry.operationId,
            if (lookup.operationId == entry.operationId) problem(lookup.reason, entry.localAction) else LocalServiceProblem.UNAVAILABLE)
        is LookupReply.IdentityConflict -> unresolved(entry.operationId)
    }

    private fun pendingOriginal(entry: StoredClientIntentV1, submitAllowed: Boolean): LocalPendingOperation =
        if (installed.isFoodCashFinancialOnly || installed.isLanBusiness && entry.localAction in foodCashFinancialActions)
            foodCashFinancialPending(entry, submitAllowed) else pendingEntry(entry, submitAllowed)

    private fun sqlFoodOriginalApply(entry: StoredClientIntentV1): Boolean = (installed.isFoodCashFinancialOnly || installed.isLanBusiness) &&
        entry.localAction == LocalAction.FOOD_PAYMENT_APPLY && entry.formVersion == 1 &&
        savedFoodCashFinancialRequest(entry) is LocalFoodCashFinancialOriginal.ApplyOriginal

    private suspend fun reconcileApproval(access: GatewayAccess, entry: StoredClientIntentV1): StoredClientIntentV1 =
        if (entry.actionApproval == null) entry else approvalWorkflow.reconcile(access, entry)

    private suspend fun publishRecorded(access: GatewayAccess, entry: StoredClientIntentV1, reply: MutationReply.Recorded,
        retryReceipt: Boolean = false): LocalOperationResult {
        if (!matches(entry, reply)) return unresolved(entry.operationId)
        validateRecordedResult(entry, reply)
        val stored = StoredKernelResultV1.from(reply)
        if (entry.recorded != null && entry.recorded != stored) return unresolved(entry.operationId)
        // A failed CLIENT receipt write cannot undo a committed master result. The durably
        // dispatched intent remains outstanding and this retired journal cannot acknowledge it.
        var retained = rememberRecorded(entry, stored)
        if (retryReceipt && retained != JournalWrite.DURABLE) {
            access.checkCurrent()
            retained = rememberRecorded(entry, stored)
        }
        access.checkCurrent()
        if (retained == JournalWrite.DURABLE) {
            recordRecentlyVerified(access, entry, stored)
        }
        if (!reply.committed) {
            PosDiag.warn(
                component = "gateway.workflow",
                event = "publish_recorded_rejected",
                fields = extractRecordedRejectionFields(entry, reply),
            )
        }
        val result = if (installed.isFoodCashFinancialOnly) foodCashFinancialRecordedUi(entry, reply)
            else if (installed.isFoodChecksOnly) foodCheckRecordedUi(entry, reply) else renderRecorded(entry, reply)
        return result.copy(originalAction = entry.localAction)
    }

    private suspend fun validateRecordedResult(entry: StoredClientIntentV1, reply: MutationReply.Recorded) {
        // Validate the exact typed outcome before retaining, exposing or acknowledging it.
        // Matching actor/operation identity alone cannot establish the reviewed destination/CAS.
        if (installed.isStockTransfersOnly) stockTransferRecorded(entry, reply)
        if (installed.isKitchenOnly || installed.isLanBusiness && entry.localAction in kitchenStationActions) kitchenStationRecorded(entry, reply)
        if (installed.isFoodChecksOnly) foodCheckRecorded(entry, reply)
        if (installed.isFoodCashFinancialOnly) foodCashFinancialRecorded(entry, reply)
        if (installed.isFoodTableAssignmentsOnly && reply.sequence.value == 0L)
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        if (installed.isRetailOrdersOnly || installed.isLanBusiness && entry.localAction in retailOrderActions)
            retailOrderRecorded(entry, reply)
        if (installed.isLanBusiness && entry.localAction in lanCollectionActions) lanCollectionRecorded(entry, reply)
        if (entry.localAction == LocalAction.RETAIL_CUSTOMER_RECEIPT ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalRetailCustomerReceiptCodec.COMMAND)
            customerReceiptRecorded(entry, reply)
        if (entry.localAction == LocalAction.PAYMENT_CLASSIFICATION_CORRECT ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPaymentCorrectionCodec.COMMAND ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPaymentCorrectionCodecV2.COMMAND)
            validatePaymentCorrectionRecorded(entry, reply)
        directoryConfigurationProfile(entry.localAction)?.let {
            if (entry.isSupplierV2()) supplierConfigurationRecordedV2(entry, reply)
            else directoryConfigurationRecorded(it, entry, reply)
        }
        if (entry.localAction == LocalAction.FOOD_ASSIGN_TABLE ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalFoodTableAssignmentProfileV1.COMMAND)
            tableAssignmentRecorded(entry, reply)
        if (entry.localAction in returnCaseActions ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalReturnCaseProfileV1.COMMAND)
            validateReturnCaseRecorded(entry, reply)
        if (entry.localAction == LocalAction.RETURN_STOCK_POST ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalReturnStockProfileV1.COMMAND)
            validateReturnStockRecorded(entry, reply)
        if (entry.localAction == LocalAction.SUPPLIER_INVOICE_CAPTURE ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPurchasingProfile.CAPTURE_INVOICE)
            supplierInvoiceCaptureRecorded(entry, reply)
        if (entry.localAction == LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPurchasingProfile.MATCH_CAPTURED_INVOICE)
            capturedInvoiceMatchRecorded(entry, reply)
        if (entry.localAction in documentaryActions) {
            val source = required(journal.documentarySource(documentaryTarget(entry.request())))
                ?: throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            if (!source.accepts(entry)) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            validateDocumentaryTransferResult(source, entry.request(), reply)
        }
    }

    /** Runs inside the official transport acceptance callback, before its terminal Receipt. */
    private suspend fun retainForTransportReceipt(access: GatewayAccess, entry: StoredClientIntentV1,
        reply: MutationReply.Recorded) {
        access.checkCurrent()
        if (!matches(entry, reply)) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        validateRecordedResult(entry, reply)
        val stored = StoredKernelResultV1.from(reply)
        if (entry.recorded != null && entry.recorded != stored)
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        if (withContext(NonCancellable) { journal.remember(entry.operationId, stored) } != JournalWrite.DURABLE)
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        access.checkCurrent()
    }

    private suspend fun rememberRecorded(entry: StoredClientIntentV1, result: StoredKernelResultV1): JournalWrite {
        val retained = withContext(NonCancellable) { journal.remember(entry.operationId, result) }
        // Restricted mutation result presentation/ACK requires a genuinely retained terminal result.
        // A failed receipt write leaves its original outstanding and cannot become success.
        if ((entry.localAction == LocalAction.WAREHOUSE_CONFIGURE || entry.localAction in supplierConfigurationActions || installed.isStockTransfersOnly ||
            entry.localAction == LocalAction.SUPPLIER_INVOICE_RECORD ||
            entry.localAction == LocalAction.SUPPLIER_INVOICE_CAPTURE ||
            entry.localAction == LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE ||
            installed.isKitchenOnly || installed.isFoodChecksOnly || installed.isFoodCashFinancialOnly ||
            installed.isFoodTableAssignmentsOnly || installed.isRetailOrdersOnly ||
            entry.localAction == LocalAction.RETAIL_CUSTOMER_RECEIPT ||
            entry.localAction == LocalAction.PAYMENT_CLASSIFICATION_CORRECT) &&
            retained != JournalWrite.DURABLE)
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        return retained
    }

    private fun matches(entry: StoredClientIntentV1, reply: MutationReply.Recorded): Boolean =
        reply.operationId == entry.operationId && reply.originalActorId == entry.owner.actorId

    private suspend fun operation(id: OperationId, useAcquiredFinalizeCurrent: Boolean = false,
        body: suspend (GatewayAccess, StoredClientIntentV1) -> LocalOperationResult): LocalOperationResult = try {
        var selectedFinalize: StoredClientIntentV1? = null
        val useAcquired: (suspend (LocalWorkflowCredentialLease) -> LocalSessionViewResult.Current?)? =
            if (useAcquiredFinalizeCurrent && !installed.isRestricted) { lease ->
                if (!lease.hasAcquiredCurrent(endpoint)) null
                else {
                    val read = try { journal.find(id) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { logGatewayException("gateway.workflow", "operation", failure); JournalRead.Unavailable }
                    val entry = when (read) {
                        is JournalRead.Value -> read.value
                        JournalRead.Unavailable -> null
                    }
                    if (entry != null && entry.isStagedFinalize()) {
                        lease.takeAcquiredCurrent(endpoint)?.also { selectedFinalize = entry }
                    } else null
                }
            } else null
        withAccess(useAcquired) { access ->
            val entry = selectedFinalize ?: required(journal.find(id)) ?: return@withAccess unresolved(id)
            access.requireOriginal(entry)
            val result = body(access, entry)
            if (selectedFinalize != null && result is LocalOperationResult.Unresolved &&
                result.problem == LocalServiceProblem.DENIED) {
                when (access.lease.observeSession(endpoint)) {
                    LocalSessionViewResult.Denied -> throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
                    LocalSessionViewResult.Busy -> throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                    else -> Unit
                }
            }
            result
        }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: GatewayFailure) { LocalOperationResult.Unresolved(id, failure.problem) }
    catch (failure: Exception) { logGatewayException("gateway.workflow", "operation", failure); unresolved(id) }

    private suspend fun approvalOperation(
        id: OperationId,
        readLocked: Boolean = false,
        body: suspend (GatewayAccess, StoredClientIntentV1) -> LocalActionApprovalResult,
    ): LocalActionApprovalResult = try {
        if (installed.isRestricted) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        withAccess { access ->
            val entry = (if (readLocked) journal.requests.withLock { required(journal.find(id)) } else required(journal.find(id)))
                ?: throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
            body(access, entry)
        }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: GatewayFailure) { LocalActionApprovalResult.Unavailable(id, failure.problem) }
    // Caller login/confirmation validation is handled explicitly. A malformed retained/server
    // preview or receipt is uncertainty, not permission to replace the original ceremony.
    catch (_: IllegalArgumentException) { LocalActionApprovalResult.Unavailable(id, LocalServiceProblem.STORAGE_UNCERTAIN) }
    catch (failure: Exception) { logGatewayException("gateway.workflow", "approvalOperation", failure); LocalActionApprovalResult.Unavailable(id, LocalServiceProblem.STORAGE_UNCERTAIN) }

    private suspend fun <T> withAccess(
        useAcquiredCurrent: (suspend (LocalWorkflowCredentialLease) -> LocalSessionViewResult.Current?)? = null,
        block: suspend (GatewayAccess) -> T,
    ): T = accessRunner.withAccess(
        useAcquiredCurrent = useAcquiredCurrent,
        useTakeAcquired = true,
        body = block,
    )
}

internal fun extractRecordedRejectionFields(
    entry: StoredClientIntentV1,
    reply: MutationReply.Recorded,
): Map<String, String> = buildMap {
    put("action", entry.localAction.name)
    put("command", entry.commandName)
    put("replyCode", reply.code)
    val key = CommandKey(entry.commandName, entry.commandVersion)
    val decoded = runCatching {
        when (key) {
            LocalSalesStoreProfile.ORDER_COMMAND,
            LocalSalesStoreProfile.COLLECTION_COMMAND,
            LocalSalesStoreProfile.RETURN_COMMAND,
            LocalSalesStoreProfile.CASH_COMMAND,
            LocalCollectionStockCodecV2.COMMAND,
            -> when (val v = LocalSalesResultCodec.decode(reply.result)) {
                is LocalSalesResultV1.Rejected -> put("salesRule", v.rule.name)
                is LocalSalesResultV1.Unavailable -> put("salesUnavailable", v.reason.name)
                is LocalSalesResultV1.StockResolutionRequired -> put("salesResolution", "STOCK_RESOLUTION_REQUIRED")
                is LocalSalesResultV1.Applied -> Unit
            }
            LocalSafeFloatCodec.COMMAND -> when (val v = LocalSafeFloatCodec.result(reply.result)) {
                is LocalSafeFloatResultV1.Refused -> put("safeFloatRefusal", v.reason.name)
                is LocalSafeFloatResultV1.Recorded -> Unit
            }
            LocalDepositCodec.COMMAND -> when (val v = LocalDepositCodec.result(reply.result)) {
                is LocalDepositResultV1.Refused -> put("depositRefusal", v.reason.name)
                is LocalDepositResultV1.Recorded -> Unit
            }
            LocalExchangeCodec.COMMAND -> when (val v = LocalExchangeCodec.result(reply.result)) {
                is LocalExchangeResultV1.Refused -> put("exchangeRefusal", v.reason.name)
                is LocalExchangeResultV1.Applied -> Unit
            }
            LocalCashCloseNoteCodec.COMMAND -> when (val v = LocalCashCloseNoteCodec.result(reply.result)) {
                is LocalCashCloseNoteResultV1.Refused -> put("cashCloseNoteRefusal", v.reason.name)
                is LocalCashCloseNoteResultV1.Recorded -> Unit
            }
            LocalPaymentCorrectionCodec.COMMAND,
            LocalPaymentCorrectionCodecV2.COMMAND,
            -> when (val v = LocalPaymentCorrectionCodec.result(reply.result)) {
                is LocalPaymentCorrectionResultV1.Refused -> put("paymentCorrectionRefusal", v.reason.name)
                is LocalPaymentCorrectionResultV1.Recorded -> Unit
            }
            LocalReturnStockProfileV1.COMMAND -> when (val v = LocalReturnStockResultCodecV1.decode(reply.result)) {
                is LocalReturnStockResultV1.Rejected -> put("returnStockReason", v.reason)
                is LocalReturnStockResultV1.Applied -> Unit
            }
            LocalBulkOpeningCodec.COMMAND -> when (val v = LocalBulkOpeningCodec.decodeResult(reply.result)) {
                is LocalBulkOpeningResultV1.Refused -> {
                    put("bulkOpeningRefusal", v.reason.name)
                    v.detail?.takeIf { it.isNotBlank() }?.let { put("detail", it.take(120)) }
                }
                is LocalBulkOpeningResultV1.Recorded -> Unit
            }
            LocalSupplierReturnCodec.COMMAND -> when (val v = LocalSupplierReturnCodec.decodeResult(reply.result)) {
                is LocalSupplierReturnResultV1.Refused -> put("supplierReturnRefusal", v.reason.name)
                is LocalSupplierReturnResultV1.Recorded -> Unit
            }
            LocalProductionBatchCodec.COMMAND -> when (val v = LocalProductionBatchCodec.decodeResult(reply.result)) {
                is LocalProductionBatchResultV1.Refused -> put("productionBatchRefusal", v.reason.name)
                is LocalProductionBatchResultV1.Recorded -> Unit
            }
            LocalStockRelationalProfileV2.COMMAND -> {
                val stock = runCatching { LocalStockRelationalCommandsV2.decodeResult(entry.request().payload, reply.result) }
                    .getOrElse { LocalStockCommands.decodeResult(reply.result) }
                stock.failure?.let { put("stockFailure", it.name) }
                    ?: put("stockResultKind", stock.kind.name)
            }
            LocalConfigurationProfile.COMMAND,
            LocalFoodConfigurationProfileV1.COMMAND,
            -> put("configurationCode", LocalConfigurationCodec.decodeResult(reply.result).code)
            LocalPricingProfile.COMMAND -> put("pricingCode", LocalPricingCodec.decodeResult(reply.result).code)
            in purchasingKeys -> put("purchasingCode", LocalPurchasingCodec.result(reply.result).code)
            LocalPurchaseRequisitionCodec.COMMAND -> when (val v = LocalPurchaseRequisitionCodec.decodeResult(reply.result)) {
                is LocalPurchaseRequisitionResultV1.Refused -> put("requisitionRefusal", v.reason.name)
                is LocalPurchaseRequisitionResultV1.Recorded,
                is LocalPurchaseRequisitionResultV1.PlanningRuleRecorded,
                -> Unit
            }
            LocalFoodProfileV1.COMMAND,
            LocalFoodStockCodecV2.COMMAND,
            -> put("foodCode", LocalFoodCodecV1.result(reply.result).code)
            LocalFoodFinancialProfileV1.COMMAND -> {
                val v = LocalFoodFinancialCodecV1.result(reply.result)
                put("foodFinancialCode", v.code)
                v.pendingReason?.takeIf { it.isNotBlank() }?.let { put("pendingReason", it) }
            }
            LocalFoodPaymentProfile.COMMAND -> when (val v = LocalFoodPaymentCodec.result(reply.result)) {
                is LocalFoodPaymentResult.Unavailable -> put("foodPaymentCode", v.code)
                is LocalFoodPaymentResult.Pending -> put("foodPaymentPending", v.reason.name)
                is LocalFoodPaymentResult.AlreadyApplied -> put("foodPaymentCode", "ALREADY_APPLIED")
                is LocalFoodPaymentResult.AttemptStarted,
                is LocalFoodPaymentResult.RawRetained,
                is LocalFoodPaymentResult.Applied,
                -> Unit
            }
            LocalFoodRefundProfile.COMMAND -> when (val v = LocalFoodRefundCodec.result(reply.result)) {
                is LocalFoodRefundResult.Unavailable -> put("foodRefundCode", v.code)
                is LocalFoodRefundResult.Pending -> put("foodRefundPending", v.reason.name)
                is LocalFoodRefundResult.AlreadyApplied -> put("foodRefundCode", "ALREADY_APPLIED")
                is LocalFoodRefundResult.AttemptStarted,
                is LocalFoodRefundResult.RawRetained,
                is LocalFoodRefundResult.Applied,
                -> Unit
            }
            LocalReturnCaseProfileV1.COMMAND -> when (val v = LocalReturnCaseCommandCodecV1.decodeResult(reply.result)) {
                is LocalReturnCaseResultV1.Refused -> put("returnCaseReason", v.reason)
                is LocalReturnCaseResultV1.Applied -> Unit
            }
            else -> {
                if (entry.localAction in stockActions || entry.commandName.startsWith("stock.")) {
                    val stock = LocalStockCommands.decodeResult(reply.result)
                    stock.failure?.let { put("stockFailure", it.name) }
                        ?: put("stockResultKind", stock.kind.name)
                }
            }
        }
    }
    if (decoded.isFailure) {
        put("decodeFallback", "true")
    }
}

internal class GatewayAccess(
    private val endpoint: LocalMasterClient,
    val lease: LocalWorkflowCredentialLease,
    val view: LocalSessionView,
    val installed: LocalWorkflowInstallation,
    val actionApprovalsBound: Boolean = false,
    private val retainForReceipt: (suspend (GatewayAccess, StoredClientIntentV1, MutationReply.Recorded) -> Unit)? = null,
    private val readOverride: (suspend (ReadRequest) -> ReadReply.Data)? = null,
    private val remotePhysicalInstallation: LocalWorkflowInstallation? = null,
    val branchCurrency: Currency = Currency.EGP,
    private val retainedReadProvider: (suspend (ReadRequest) -> ReadReply.Data?)? = null,
) {
    fun withReadOverride(reader: suspend (ReadRequest) -> ReadReply.Data): GatewayAccess = GatewayAccess(
        endpoint, lease, view, installed, actionApprovalsBound, retainForReceipt, reader, remotePhysicalInstallation, branchCurrency, retainedReadProvider)
    fun withRetainedReadProvider(provider: suspend (ReadRequest) -> ReadReply.Data?): GatewayAccess = GatewayAccess(
        endpoint, lease, view, installed, actionApprovalsBound, retainForReceipt, readOverride, remotePhysicalInstallation, branchCurrency, provider)
    suspend fun retainedRead(request: ReadRequest): ReadReply.Data? {
        checkCurrent()
        val provider = retainedReadProvider ?: return null
        return provider(request)?.also { checkCurrent() }
    }
    suspend fun checkCurrent() {
        currentCoroutineContext().ensureActive()
        if (!lease.isCurrent()) throw GatewayFailure(LocalServiceProblem.SESSION_ENDED)
    }
    suspend fun read(request: ReadRequest): ReadReply.Data {
        checkCurrent()
        readOverride?.let { reader -> return reader(request).also { checkCurrent() } }
        installed.requireRead(request)
        val reply = endpoint.read(lease.credentials, request)
        checkCurrent()
        return when (reply) {
            is ReadReply.Data -> reply
            is ReadReply.Unavailable -> throw GatewayFailure(problem(reply.reason))
        }
    }
    suspend fun lookup(entry: StoredClientIntentV1): LookupReply {
        checkCurrent()
        requireOriginal(entry)
        val retention = retainForReceipt
        val result = if (endpoint is LocalMasterClientResultAcceptance && retention != null)
            endpoint.lookupAccepting(lease.credentials, entry.identity()) { reply -> retention(this, entry, reply) }
        else endpoint.lookup(lease.credentials, entry.identity())
        checkCurrent()
        return result
    }

    suspend fun execute(entry: StoredClientIntentV1, request: MutationRequest): MutationReply {
        checkCurrent()
        requireOriginal(entry)
        val retention = retainForReceipt
        return try {
            if (endpoint is LocalMasterClientResultAcceptance && retention != null)
                endpoint.executeAccepting(lease.credentials, request) { reply -> retention(this, entry, reply) }
            else endpoint.execute(lease.credentials, request)
        } catch (failure: dev.p2pkit.rpc.RpcFailure) {
            val recoverableKinds = setOf(
                dev.p2pkit.rpc.RpcFailureKind.DeadlineExceeded,
                dev.p2pkit.rpc.RpcFailureKind.UnknownOutcome,
                dev.p2pkit.rpc.RpcFailureKind.NotConnected,
                dev.p2pkit.rpc.RpcFailureKind.Closed,
            )
            if (failure.executionEvidence !in setOf(dev.p2pkit.rpc.RpcExecutionEvidence.MayHaveExecuted,
                    dev.p2pkit.rpc.RpcExecutionEvidence.HandlerFinished) ||
                failure.kind !in recoverableKinds)
                throw failure
            // The saved request remains dispatched. A second current-authorized read may
            // recover its exact original; no retry, replacement operation or effect is made.
            checkCurrent()
            when (val recovered = recoverDispatchedOriginal(entry)) {
                is LookupReply.Found -> if (recovered.result.operationId == entry.operationId &&
                    recovered.result.originalActorId == entry.owner.actorId) recovered.result
                    else MutationReply.Deferred(entry.operationId, DeferredReason.STORAGE_UNCERTAIN)
                is LookupReply.Deferred -> MutationReply.Deferred(entry.operationId,
                    if (recovered.operationId == entry.operationId) recovered.reason else DeferredReason.STORAGE_UNCERTAIN)
                // A conflicting lookup is not a new execution outcome. Keep its
                // already-dispatched original unresolved; only the kernel records conflicts.
                is LookupReply.IdentityConflict -> MutationReply.Deferred(entry.operationId, DeferredReason.STORAGE_UNCERTAIN)
                is LookupReply.AbsentAtCurrentWriter -> MutationReply.Deferred(entry.operationId, DeferredReason.STORAGE_UNCERTAIN)
            }
        }
    }

    /** Only reads retry: an accepted command is never submitted a second time here.
     * A currentness cut, concrete refusal or uncertain local persistence stops recovery. */
    private suspend fun recoverDispatchedOriginal(entry: StoredClientIntentV1): LookupReply {
        val recoverableKinds = setOf(
            dev.p2pkit.rpc.RpcFailureKind.DeadlineExceeded,
            dev.p2pkit.rpc.RpcFailureKind.UnknownOutcome,
            dev.p2pkit.rpc.RpcFailureKind.NotConnected,
            dev.p2pkit.rpc.RpcFailureKind.Closed,
        )
        for (attempt in 0 until 3) {
            checkCurrent()
            try { return lookup(entry) }
            catch (failure: dev.p2pkit.rpc.RpcFailure) {
                if (attempt == 2 || failure.executionEvidence !in setOf(
                        dev.p2pkit.rpc.RpcExecutionEvidence.MayHaveExecuted,
                        dev.p2pkit.rpc.RpcExecutionEvidence.HandlerFinished) ||
                    failure.kind !in recoverableKinds) throw failure
                kotlinx.coroutines.delay(250)
            }
        }
        error("Original recovery bound exhausted")
    }

    fun requireOriginal(entry: StoredClientIntentV1) {
        if (entry.localAction == LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPurchasingProfile.MATCH_CAPTURED_INVOICE) {
            if (entry.owner != LocalClientIdentity(view.scope, view.actorId, view.deviceId))
                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            savedCapturedInvoiceMatchRequest(entry)
        }
        if (entry.localAction == LocalAction.SUPPLIER_INVOICE_CAPTURE ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPurchasingProfile.CAPTURE_INVOICE) {
            if (entry.owner != LocalClientIdentity(view.scope, view.actorId, view.deviceId))
                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            savedSupplierInvoiceCaptureRequest(entry)
        }
        if (entry.localAction == LocalAction.RETAIL_CUSTOMER_RECEIPT ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalRetailCustomerReceiptCodec.COMMAND) {
            if (entry.owner != LocalClientIdentity(view.scope, view.actorId, view.deviceId))
                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            savedCustomerReceiptRequest(entry)
        }
        if (entry.localAction == LocalAction.PAYMENT_CLASSIFICATION_CORRECT ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPaymentCorrectionCodec.COMMAND ||
            CommandKey(entry.commandName, entry.commandVersion) == LocalPaymentCorrectionCodecV2.COMMAND) {
            if (entry.owner != LocalClientIdentity(view.scope, view.actorId, view.deviceId))
                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            savedPaymentCorrectionRequestAny(entry)
        }
        if (entry.isSupplierV2() || entry.localAction in supplierConfigurationActions && entry.formVersion == 2) {
            if (entry.owner != LocalClientIdentity(view.scope, view.actorId, view.deviceId))
                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            savedSupplierConfigurationRequestV2(entry)
        }
        if (installed.isLanBusiness && remotePhysicalInstallation != null && entry.localAction in physicalActions) {
            if (entry.owner != LocalClientIdentity(view.scope, view.actorId, view.deviceId))
                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            if (!remotePhysicalInstallation.has(entry.request().command))
                throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
            requirePhysicalEntry(entry)
            return
        }
        if (!installed.isRestricted && entry.localAction != LocalAction.WAREHOUSE_CONFIGURE) return
        if (entry.owner != LocalClientIdentity(view.scope, view.actorId, view.deviceId))
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        if (installed.isRestricted) installed.requireOriginal(entry)
        else savedDirectoryConfigurationRequest(LocalMasterRpcWorkflowProfile.WAREHOUSES, entry)
    }

    /** Narrow audit transport used only by the typed begin/finish/lookup export adapter. */
    suspend fun reportExportCommand(request: MutationRequest,
        acceptRecorded: (suspend (MutationReply.Recorded) -> Unit)? = null): MutationReply {
        checkCurrent()
        require(request.command == LocalBranchReportExportCodecV1.COMMAND && request.actionApprovalId == null)
        if (!installed.has(request.command)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        val result = if (endpoint is LocalMasterClientResultAcceptance && acceptRecorded != null)
            endpoint.executeAccepting(lease.credentials, request, acceptRecorded)
        else endpoint.execute(lease.credentials, request)
        checkCurrent()
        return result
    }

    suspend fun reportExportOperation(identity: OperationIdentity,
        acceptRecorded: (suspend (MutationReply.Recorded) -> Unit)? = null): LookupReply {
        checkCurrent()
        if (!installed.has(LocalBranchReportExportCodecV1.COMMAND)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        val result = if (endpoint is LocalMasterClientResultAcceptance && acceptRecorded != null)
            endpoint.lookupAccepting(lease.credentials, identity, acceptRecorded)
        else endpoint.lookup(lease.credentials, identity)
        checkCurrent()
        return result
    }

    /** Conservative display/continuation hint only; never substitutes for kernel limits/ownership. */
    fun hasHint(permission: Permission, target: DomainId? = null): Boolean {
        val grants = view.policy.grants.filter { it.permission == permission &&
            (it.scope == view.scope || it.scope == view.scope.company()) &&
            (it.namedSubjectId == null || it.namedSubjectId == view.actorId) &&
            (it.targetIds == null || target != null && target in it.targetIds.orEmpty()) }
        return grants.none { it.effect == GrantEffect.DENY } && grants.any {
            it.effect == GrantEffect.ALLOW &&
                (permission.action != SecurityAction.KITCHEN_TASK || it.targetIds != null)
        }
    }

    suspend fun canContinue(entry: StoredClientIntentV1): Boolean {
        requireOriginal(entry)
        val sqlOriginalApply = (installed.isFoodCashFinancialOnly || installed.isLanBusiness) && entry.localAction == LocalAction.FOOD_PAYMENT_APPLY &&
            entry.formVersion == 1 && savedFoodCashFinancialRequest(entry) is LocalFoodCashFinancialOriginal.ApplyOriginal
        return (entry.localAction !in physicalActions || sqlOriginalApply) && entry.recorded == null && !entry.acknowledged &&
            installed.has(CommandKey(entry.commandName, entry.commandVersion)) && when {
                installed.isFoodCashFinancialOnly || installed.isLanBusiness && entry.localAction in foodCashFinancialActions ->
                    foodCashFinancialContinuationHint(this, entry)
                installed.isFoodChecksOnly || installed.isLanBusiness && entry.localAction in foodCheckActions ->
                    foodCheckContinuationHint(this, entry)
                else -> continuationHint(this, entry)
            }
    }
}

internal class GatewayFailure(val problem: LocalServiceProblem, val field: com.ukkera.pos.app.LocalField? = null) : Exception()
internal fun invalid(field: com.ukkera.pos.app.LocalField? = null): Nothing = throw GatewayFailure(LocalServiceProblem.INVALID_INPUT, field)
internal fun unavailable(): Nothing = throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
internal fun <T> required(result: JournalRead<T>): T = when (result) {
    is JournalRead.Value -> result.value
    JournalRead.Unavailable -> throw GatewayFailure(LocalServiceProblem.UNAVAILABLE)
}
private fun unresolved(id: OperationId): LocalOperationResult = LocalOperationResult.Unresolved(id, LocalServiceProblem.UNAVAILABLE)
internal fun pendingEntry(entry: StoredClientIntentV1, submitAllowed: Boolean): LocalPendingOperation = LocalPendingOperation(
    operationId = entry.operationId, action = entry.localAction, label = entry.label.ui(), summary = entry.summary.map { it.ui() },
    submitAllowed = submitAllowed && entry.recorded == null &&
        (entry.actionApproval == null || entry.actionApproval.localPhase == LocalActionApprovalPhase.ATTACHED), phase = entry.localPhase,
    recordedDecision = entry.recorded?.let { physicalRecordedDecision(entry, it) },
    actionApproval = entry.actionApproval?.ui(entry),
)
internal fun problem(reason: ReadFailure): LocalServiceProblem = when (reason) {
    ReadFailure.AUTHORIZATION_DENIED, ReadFailure.WRONG_SCOPE -> LocalServiceProblem.DENIED
    ReadFailure.UNKNOWN_QUERY -> LocalServiceProblem.NOT_IMPLEMENTED
    ReadFailure.MALFORMED_REQUEST -> LocalServiceProblem.INVALID_INPUT
    ReadFailure.SERVICE_BUSY -> LocalServiceProblem.RETRY_LATER
    ReadFailure.WRITER_NOT_QUALIFIED -> LocalServiceProblem.UNAVAILABLE
    ReadFailure.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
}
internal fun problem(reason: DeferredReason, action: LocalAction? = null): LocalServiceProblem = when (reason) {
    DeferredReason.AUTHORIZATION_DENIED, DeferredReason.WRONG_SCOPE -> LocalServiceProblem.DENIED
    DeferredReason.UNKNOWN_COMMAND -> LocalServiceProblem.NOT_IMPLEMENTED
    DeferredReason.MALFORMED_REQUEST -> LocalServiceProblem.INVALID_INPUT
    DeferredReason.SERVICE_BUSY -> LocalServiceProblem.RETRY_LATER
    DeferredReason.WRITER_NOT_QUALIFIED, DeferredReason.HISTORY_INCOMPLETE, DeferredReason.RESOURCE_RECONCILIATION_REQUIRED,
    DeferredReason.RESERVED_OPERATION_NOT_RECORDED, DeferredReason.PRECONDITION_EXPIRED,
    DeferredReason.PHYSICAL_RECORDING_HELD -> LocalServiceProblem.UNAVAILABLE
    DeferredReason.CURRENT_SOURCE_UNAVAILABLE -> if (action == LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE)
        LocalServiceProblem.PURCHASING_MATCH_SOURCE_UNAVAILABLE else LocalServiceProblem.UNAVAILABLE
    DeferredReason.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
}

/**
 * Single-read-scoped coherent prefetch adapter for `LocalWorkflowReadViewCoordinator`.
 *
 * When opening the Payment sheet for a brand-new `orderId`, `LocalWorkflowReadViewCoordinator`
 * has no cached selector template for that dynamic `orderId` yet and would otherwise fire K
 * sequential `pos.changes.snapshot` RPCs followed by a redundant `pos.changes.snapshot-batch` RPC.
 *
 * This adapter executes ONE genuine Master `snapshotBatch` on the first discovery selector and
 * serves both discovery and the immediately following coordinator `snapshotBatch` from that exact
 * single-cut Master response — then clears immediately in `finally`. Never caches across calls,
 * never weakens Master authorization, and falls back transparently to normal discovery if any
 * optional selector is refused or an unexpected selector is requested.
 */
private open class OrderCheckoutPrefetchChangesClient(
    private val changes: LocalMasterChangesClient,
    private val batch: LocalMasterChangesBatchClient,
) : LocalMasterChangesClient, LocalMasterChangesBatchClient {
    private var armedSelections: List<ReadRequest>? = null
    private var prefetchedCredentials: LocalGatewayCredentials? = null
    private var prefetchedProfile: LocalMasterRpcWorkflowProfile? = null
    private var prefetchedSnapshots: List<Pair<ReadRequest, LocalMasterChangesReplyV1.Snapshot>>? = null

    fun arm(selections: List<ReadRequest>) {
        clear()
        armedSelections = selections
    }

    fun clear() {
        armedSelections = null
        prefetchedCredentials = null
        prefetchedProfile = null
        prefetchedSnapshots = null
    }

    private fun sameSelection(a: ReadRequest, b: ReadRequest): Boolean =
        a.query == b.query && a.payload == b.payload

    override suspend fun snapshot(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        expectedCut: LocalMasterChangeCursorV1?,
    ): LocalMasterChangesReplyV1 {
        val armed = armedSelections
        if (armed != null && expectedCut == null && profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            sameSelection(armed.first(), selection)
        ) {
            armedSelections = null
            val reply = batch.snapshotBatch(credentials, profile, armed)
            if (reply is LocalMasterChangesBatchReplyV1.Snapshot && reply.snapshots.size == armed.size) {
                prefetchedCredentials = credentials
                prefetchedProfile = profile
                prefetchedSnapshots = armed.zip(reply.snapshots)
                return reply.snapshots.first()
            }
            // Fall back cleanly to ordinary single-selector discovery if any optional selector
            // in the prefetch bundle was refused or unavailable.
            clear()
            return changes.snapshot(credentials, profile, selection, expectedCut)
        }
        val cached = prefetchedSnapshots
        if (cached != null && prefetchedCredentials === credentials && prefetchedProfile == profile) {
            val match = cached.firstOrNull { sameSelection(it.first, selection) }?.second
            if (match != null && (expectedCut == null || sameClientReadCut(expectedCut, match.cursor))) {
                return match
            }
            // Fetch the unpredicted selector pinned to expectedCut. If Master returns a
            // snapshot on the exact same coherent cut and observation timestamp, extend the
            // single-cut bundle so the immediately following coordinator snapshotBatch reuses
            // it without a redundant round-trip; otherwise discard so snapshotBatch re-fetches.
            val reply = changes.snapshot(credentials, profile, selection, expectedCut)
            val anchor = cached.firstOrNull()?.second
            if (reply is LocalMasterChangesReplyV1.Snapshot && anchor != null &&
                sameClientReadCut(anchor.cursor, reply.cursor) &&
                reply.data.observedAt == anchor.data.observedAt &&
                cached.size < MAX_CLIENT_READ_VIEW_SELECTORS_V1
            ) {
                prefetchedSnapshots = cached + (selection to reply)
            } else {
                clear()
            }
            return reply
        }
        return changes.snapshot(credentials, profile, selection, expectedCut)
    }

    override suspend fun snapshotBatch(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        selections: List<ReadRequest>,
    ): LocalMasterChangesBatchReplyV1 {
        val cached = prefetchedSnapshots
        if (cached != null && prefetchedCredentials === credentials && prefetchedProfile == profile) {
            val resolved = ArrayList<LocalMasterChangesReplyV1.Snapshot>(selections.size)
            var allMatched = true
            for (req in selections) {
                val match = cached.firstOrNull { sameSelection(it.first, req) }?.second
                if (match == null) {
                    allMatched = false
                    break
                }
                resolved += match
            }
            clear()
            if (allMatched && resolved.size == selections.size && resolved.isNotEmpty()) {
                return LocalMasterChangesBatchReplyV1.Snapshot(resolved)
            }
        }
        return batch.snapshotBatch(credentials, profile, selections)
    }

    override suspend fun pull(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        selection: ReadRequest,
        cursor: LocalMasterChangeCursorV1,
    ): LocalMasterChangesReplyV1 = changes.pull(credentials, profile, selection, cursor)
}

private class PullBatchOrderCheckoutPrefetchChangesClient(
    changes: LocalMasterChangesClient,
    batch: LocalMasterChangesBatchClient,
    private val pullBatchClient: LocalMasterChangesPullBatchClient,
) : OrderCheckoutPrefetchChangesClient(changes, batch), LocalMasterChangesPullBatchClient {
    override suspend fun pullBatch(
        credentials: LocalGatewayCredentials,
        profile: LocalMasterRpcWorkflowProfile,
        items: List<LocalMasterChangesPullItemV1>,
    ): LocalMasterChangesPullBatchReplyV1 = pullBatchClient.pullBatch(credentials, profile, items)
}
