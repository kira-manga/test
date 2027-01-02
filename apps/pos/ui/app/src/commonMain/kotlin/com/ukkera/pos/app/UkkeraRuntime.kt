package com.ukkera.pos.app

import com.ukkera.pos.app.ui.PosUiDiagnostics
import com.ukkera.pos.app.ui.PosUiDiagnostics.Event

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppNavigator
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationEntry
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationResult
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.training.TrainingCategory
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CashierRegisterContinuation
import com.ukkera.pos.app.ui.LocalCashierRegisterController
import com.ukkera.pos.app.ui.LocalCompanyCatalogEntryDrafts
import com.ukkera.pos.app.ui.LocalFoodConfigurationEntryDrafts
import com.ukkera.pos.app.ui.LocalReturnRightsEntryDrafts
import com.ukkera.pos.app.ui.LocalPricePolicyEntryDrafts
import com.ukkera.pos.app.ui.LocalSerialRegistrationEntryDrafts
import com.ukkera.pos.app.ui.LocalCatalogReleaseEntryDrafts
import com.ukkera.pos.app.ui.PublicationCardWorkHost
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.InteractiveSessionFence
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.SessionFenceTicket
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.PosBackgroundGraceStore
import com.ukkera.pos.types.posMonotonicMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.koinApplication
import org.koin.dsl.module

data class RuntimePresentation(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val display: SessionDisplayContext? = null,
    val training: Boolean = false,
    val signingIn: Boolean = false,
    val signInFailure: SignInFailure? = null,
    val cleanupNeedsAttention: Boolean = false,
    val revocationPending: Boolean = false,
    val locallyLocked: Boolean = false,
    val sessionProblem: LocalServiceProblem? = null,
    val cleanupStatus: LocalClientCleanupStatus? = null,
    val checkingCleanup: Boolean = false,
    val refreshingSession: Boolean = false,
    /** Non-terminal transient busy/reconnecting hint; never grants authority or ends the session. */
    val sessionReconnecting: Boolean = false,
    /** Last accepted presentation attachment; it never authorizes a service call. */
    val localAttachment: LocalSessionAttachmentKey? = null,
    /** Presentation hint only: true when the active branch session talks over LAN to a remote Master. */
    val remoteMasterClient: Boolean = false,
    val enrollment: LocalEnrollmentPresentation = LocalEnrollmentPresentation(),
)

data class LocalEnrollmentPresentation(
    val status: LocalEnrollmentStatus? = null,
    val busy: Boolean = false,
    val statusUnavailable: Boolean = false,
    val requestId: DomainId? = null,
    val result: LocalEnrollmentResult? = null,
)

/**
 * One process-owned client container, created by the native launcher, not during recomposition.
 * No branch-service container or authoritative database is created or stopped here. A future
 * platform service lives independently and supplies gateway adapters through AppDependencies.
 */
class UkkeraRuntime(val dependencies: AppDependencies) {
    init {
        if (ScopedMediaThumbnailBridge.decoder == null) {
            ScopedMediaThumbnailBridge.decoder = ::decodeBoundedScopedMediaThumbnail
        }
    }

    val navigator = AppNavigator(
        beforeEntryDeparture = { entryId -> rootScope.clearDepartingEntry(entryId) },
        beforeEntryPause = { entryId -> rootScope.pauseDepartingEntry(entryId) },
    ).also {
        it.onWorkspaceStateChanged = { syncPersistedRouteCheckpoint(immediate = false) }
    }
    private val mediaFence = InteractiveSessionFence()
    internal val mediaCache = ScopedSessionMediaCache(mediaFence)
    internal val privateNavigation = PrivateNavigationSessionCoordinator(navigator, mediaCache)
    private var activeMediaTicket: SessionFenceTicket? = null
    private val mutablePresentation = MutableStateFlow(RuntimePresentation())
    val presentation: StateFlow<RuntimePresentation> = mutablePresentation.asStateFlow()
    internal val documentFiles = LocalPurchasingDocumentCleanup(dependencies.documentFiles) {
        mutablePresentation.update { it.copy(cleanupNeedsAttention = true) }
    }
    private val container = koinApplication { modules(clientModule()) }
    private var branchSession: BranchUiSession? = null
    private var centralSession: CentralUiSession? = null
    private var retailRootLifetime = LocalRetailPhysicalLifetime()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val backgroundPausedFlow = MutableStateFlow(false)
    val backgroundPaused: StateFlow<Boolean> = backgroundPausedFlow.asStateFlow()
    private val mutableBranchDataVersion = MutableStateFlow(0L)
    public val branchDataVersion: StateFlow<Long> = mutableBranchDataVersion.asStateFlow()
    public fun notifyBranchDataMutated() {
        mutableBranchDataVersion.update { it + 1L }
    }
    private var backgroundedAtMs: Long? = null
    private var backgroundPausedEntryId: Long? = null
    private var lastForegroundResumeAtMs: Long = -1L
    internal val globalPendingCoordinator: GlobalPendingOperationsCoordinator = GlobalPendingOperationsCoordinator(
        scope = cleanupScope,
        activeSession = { branchSession },
        isOperationalSession = {
            !closed &&
                !backgroundPausedFlow.value &&
                !presentation.value.training &&
                navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE &&
                navigator.state.value.selectedArea != AppArea.SESSION &&
                presentation.value.display?.allowedAreas?.isNotEmpty() == true
        },
        onSessionMutated = {
            if (!closed && navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE) {
                rootScope.refreshActiveEntry(navigator.token())
            }
        },
        onNavigateToOrigin = { area, route, token ->
            if (route != null && area in navigator.state.value.stacks) {
                openDestination(route, token)
            } else if (area in navigator.state.value.stacks) {
                selectPrimaryArea(area, token)
            }
        },
        onBranchDataMutated = {
            if (!closed) notifyBranchDataMutated()
        },
    )
    val globalPending: StateFlow<GlobalPendingState> get() = globalPendingCoordinator.state
    val pendingDrawerOpen: StateFlow<Boolean> get() = globalPendingCoordinator.drawerOpen
    fun openPendingDrawer() = globalPendingCoordinator.openDrawer()
    fun closePendingDrawer() = globalPendingCoordinator.closeDrawer()
    fun notifyPendingChanged() {
        if (!closed && !presentation.value.training &&
            navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE &&
            navigator.state.value.selectedArea != AppArea.SESSION &&
            presentation.value.display?.allowedAreas?.isNotEmpty() == true
        ) {
            globalPendingCoordinator.refreshAll()
        }
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val checkpointScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val checkpointChannel = Channel<Pair<Long, String?>>(Channel.CONFLATED)
    private val checkpointLock = createRouteCheckpointLock()
    private var checkpointSeq = 0L
    private var checkpointAppliedSeq = 0L
    private var pendingRevocations = 0
    private var otherCleanupNeedsAttention = false
    private var lastPersistedRouteCheckpoint: String? = null
    private var hasPersistedRouteCheckpoint: Boolean = false
    // UI resources only. Failed exact holders stay retained for negative cleanup;
    // this neither closes a native master owner nor resolves durable operation evidence.
    private val pendingUiCleanup = mutableListOf<() -> Unit>()
    internal var rootScope = newRootScope(null, null)
        private set
    var closed: Boolean = false
        private set

    init {
        if (dependencies.compositionMode == LocalSetupCompositionMode.LIVE) {
            if (dependencies.routeCheckpointStore !== NoOpPrivateRouteCheckpointStore &&
                dependencies.routeCheckpointStore.preferAsyncWrite
            ) {
                checkpointScope.launch {
                    for ((seq, encoded) in checkpointChannel) {
                        applyPersistedRouteCheckpoint(seq, encoded)
                    }
                }
            }
            val saved = try { dependencies.routeCheckpointStore.read() } catch (_: Exception) { null }
            if (!saved.isNullOrEmpty() && !privateNavigation.quarantineBeforeAuthentication(saved)) {
                clearPersistedRouteCheckpoint()
            }
        }
    }

    private fun applyPersistedRouteCheckpoint(seq: Long, encoded: String?) {
        checkpointLock.withLock {
            if (seq < checkpointSeq || seq <= checkpointAppliedSeq) return@withLock
            try {
                if (encoded != null) dependencies.routeCheckpointStore.write(encoded)
                else dependencies.routeCheckpointStore.clear()
                checkpointAppliedSeq = seq
            } catch (_: Exception) {
                // Checkpoint storage failure never grants access or breaks an active workspace.
            }
        }
    }

    private fun syncPersistedRouteCheckpoint(immediate: Boolean = true) {
        if (closed || presentation.value.training || dependencies.compositionMode != LocalSetupCompositionMode.LIVE) return
        if (!navigator.state.value.isWorkspace) return
        val encoded = privateNavigation.capturePrivateCheckpoint()
        if (hasPersistedRouteCheckpoint && encoded == lastPersistedRouteCheckpoint) {
            if (immediate && dependencies.routeCheckpointStore !== NoOpPrivateRouteCheckpointStore) {
                val flushSeq = checkpointLock.withLock {
                    if (checkpointAppliedSeq < checkpointSeq) ++checkpointSeq else null
                }
                if (flushSeq != null) applyPersistedRouteCheckpoint(flushSeq, encoded)
            }
            return
        }
        lastPersistedRouteCheckpoint = encoded
        hasPersistedRouteCheckpoint = true
        if (dependencies.routeCheckpointStore === NoOpPrivateRouteCheckpointStore) return
        val seq = checkpointLock.withLock { ++checkpointSeq }
        if (immediate || !dependencies.routeCheckpointStore.preferAsyncWrite || encoded == null) {
            applyPersistedRouteCheckpoint(seq, encoded)
        } else {
            checkpointChannel.trySend(seq to encoded)
        }
    }

    private fun clearPersistedRouteCheckpoint() {
        if (dependencies.compositionMode != LocalSetupCompositionMode.LIVE) return
        lastPersistedRouteCheckpoint = null
        hasPersistedRouteCheckpoint = false
        if (dependencies.routeCheckpointStore === NoOpPrivateRouteCheckpointStore) return
        val seq = checkpointLock.withLock { ++checkpointSeq }
        applyPersistedRouteCheckpoint(seq, null)
    }

    fun changeLanguage(language: AppLanguage) {
        if (!closed) mutablePresentation.update { it.copy(language = language) }
    }

    fun openSignIn(company: Boolean, token: NavigationToken) {
        if (closed || !navigator.isCurrent(token) || company && !dependencies.centralServicesEnabled) return
        val root = navigator.state.value.root
        if (root != SecurityRoot.BOOTSTRAP && !(root == SecurityRoot.LOCAL_ENROLLMENT && !company &&
                presentation.value.enrollment.result == LocalEnrollmentResult.Created)) return
        changeRoot(if (company) SecurityRoot.COMPANY_SIGN_IN else SecurityRoot.BRANCH_SIGN_IN)
    }

    fun openEnrollment(token: NavigationToken) {
        if (!closed && navigator.isCurrent(token) && navigator.state.value.root == SecurityRoot.BOOTSTRAP)
            changeRoot(SecurityRoot.LOCAL_ENROLLMENT)
    }

    /** Explicit training entry is not a successful production sign-in and has no production session. */
    fun openTraining(company: Boolean, token: NavigationToken) {
        if (closed || !navigator.isCurrent(token) || navigator.state.value.root != SecurityRoot.BOOTSTRAP) return
        val training = TrainingWorkspace(navigator::setRootDraft)
        if (!changeRoot(if (company) SecurityRoot.COMPANY_WORKSPACE else SecurityRoot.BRANCH_WORKSPACE,
            TrainingWorkspace.display(company), training)) closeCapability { training.close() }
    }

    /** The entry owns sign-in work, including a credential buffer when launch never starts. */
    internal fun launchSignIn(scope: CoroutineScope, account: String, secret: CharArray, token: NavigationToken,
        explicitDeviceMove: Boolean = false): Job =
        scope.launch { signIn(account, secret, token, explicitDeviceMove) }.also { job ->
            job.invokeOnCompletion { secret.fill('\u0000') }
        }

    suspend fun signIn(account: String, secret: CharArray, token: NavigationToken, explicitDeviceMove: Boolean = false) {
        var ownsSignInState = false
        var unclaimedBranch: BranchUiSession? = null
        var unclaimedCentral: CentralUiSession? = null
        try {
            if (closed || !navigator.isCurrent(token) || presentation.value.signingIn) return
            val root = navigator.state.value.root
            if (root !in setOf(SecurityRoot.BRANCH_SIGN_IN, SecurityRoot.COMPANY_SIGN_IN)) return
            if (!documentFiles.clear) {
                mutablePresentation.update { it.copy(signInFailure = SignInFailure.UNAVAILABLE, cleanupNeedsAttention = true) }
                return
            }
            val configured = if (root == SecurityRoot.BRANCH_SIGN_IN) dependencies.branchGateway.configured
                else dependencies.centralServicesEnabled && dependencies.centralGateway.configured
            if (!configured) {
                mutablePresentation.update { it.copy(signInFailure = SignInFailure.NOT_CONFIGURED) }
                return
            }
            val secretMaxLength = if (root == SecurityRoot.BRANCH_SIGN_IN) dependencies.branchGateway.signInSecretMaxLength
                else LOCAL_CREDENTIAL_SECRET_MAX_LENGTH
            if (!localSignInInputSupported(account, secret.size, secretMaxLength)) {
                mutablePresentation.update { it.copy(signInFailure = SignInFailure.DENIED) }
                return
            }
            ownsSignInState = true
            mutablePresentation.update { it.copy(signingIn = true, signInFailure = null) }
            if (root == SecurityRoot.BRANCH_SIGN_IN) {
                when (val result = dependencies.branchGateway.signIn(account, secret, explicitDeviceMove)) {
                    is SignInResult.Rejected -> if (navigator.isCurrent(token)) mutablePresentation.update { it.copy(signInFailure = result.reason) }
                    is SignInResult.Authenticated -> {
                        unclaimedBranch = result.session
                        currentCoroutineContext().ensureActive()
                        if (!navigator.isCurrent(token) || closed) return
                        val display = result.session.display
                        require(display.branchId != null)
                        // Recheck the exact capability after async gateway delivery, not merely a
                        // potentially lagging lifecycle flow. No suspension before publication.
                        // Retirement after this sample is handled by the root-owned monitor.
                        val attachment = result.session.attachmentKey
                        if (!result.session.isCurrent() || result.session.attachmentUpdates != null && attachment == null) {
                            mutablePresentation.update { it.copy(signInFailure = SignInFailure.UNAVAILABLE) }
                            return
                        }
                        if (!changeRoot(SecurityRoot.BRANCH_WORKSPACE, display)) {
                            mutablePresentation.update { it.copy(signInFailure = SignInFailure.UNAVAILABLE) }
                            return
                        }
                        branchSession = result.session
                        activeMediaTicket = mediaCache.bind(ScopedMediaScope(display.companyId, display.branchId, display.actorId))
                        mutablePresentation.update {
                            it.copy(
                                localAttachment = attachment,
                                remoteMasterClient = result.session.isRemoteMasterClient,
                            )
                        }
                        unclaimedBranch = null
                    }
                }
            } else {
                when (val result = dependencies.centralGateway.signIn(account, secret)) {
                    is SignInResult.Rejected -> if (navigator.isCurrent(token)) mutablePresentation.update { it.copy(signInFailure = result.reason) }
                    is SignInResult.Authenticated -> {
                        unclaimedCentral = result.session
                        currentCoroutineContext().ensureActive()
                        if (!navigator.isCurrent(token) || closed) return
                        val display = result.session.display
                        require(display.branchId == null)
                        if (!changeRoot(SecurityRoot.COMPANY_WORKSPACE, display)) {
                            mutablePresentation.update { it.copy(signInFailure = SignInFailure.UNAVAILABLE) }
                            return
                        }
                        centralSession = result.session
                        activeMediaTicket = mediaCache.bind(ScopedMediaScope(display.companyId, display.branchId, display.actorId))
                        unclaimedCentral = null
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("ui.runtime", "sign_in_exception", error = failure)
            if (navigator.isCurrent(token)) mutablePresentation.update { it.copy(signInFailure = SignInFailure.UNAVAILABLE) }
        } finally {
            secret.fill('\u0000')
            val cleanup = LocalSessionCleanup()
            // Also closes a FIRST slow reply, not just retries, if A has left or B now owns the UI.
            cleanup.attempt { closeCapability { unclaimedBranch?.close() } }
            cleanup.attempt { closeCapability { unclaimedCentral?.close() } }
            // An ignored duplicate owns only its own credential buffer, never the busy latch of
            // the still-running attempt. Root/entry identity also fences old-owner completion.
            cleanup.attempt {
                if (ownsSignInState && navigator.isCurrent(token)) mutablePresentation.update { it.copy(signingIn = false) }
            }
            cleanup.throwIfFailed()
        }
    }

    internal suspend fun loadEnrollmentStatus(token: NavigationToken) {
        if (!canUseEnrollment(token) || presentation.value.enrollment.busy || presentation.value.enrollment.requestId != null) return
        setEnrollment { it.copy(busy = true, statusUnavailable = false) }
        try {
            val status = dependencies.enrollmentGateway.status()
            currentCoroutineContext().ensureActive()
            if (canUseEnrollment(token)) setEnrollment { it.copy(status = status,
                requestId = status.pendingRequestId,
                result = if (status.pendingRequestId != null) LocalEnrollmentResult.Unresolved else null) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("ui.runtime", "enrollment_status_exception", error = failure)
            if (canUseEnrollment(token)) setEnrollment { it.copy(status = null, statusUnavailable = true) }
        } finally {
            if (canUseEnrollment(token)) setEnrollment { it.copy(busy = false) }
        }
    }

    internal fun launchEnrollment(scope: CoroutineScope, account: String, displayName: String, password: CharArray,
        approved: Boolean, token: NavigationToken): Job = scope.launch {
        enroll(account, displayName, password, approved, token)
    }.also { it.invokeOnCompletion { password.fill('\u0000') } }

    private suspend fun enroll(account: String, displayName: String, password: CharArray, approved: Boolean, token: NavigationToken) {
        var ownsBusy = false
        try {
            if (!canUseEnrollment(token)) return
            val current = presentation.value.enrollment
            val status = current.status ?: return
            if (current.busy || current.requestId != null || !status.available ||
                status.mode == LocalEnrollmentMode.DISABLED || !approved) return
            if (!localEnrollmentInputSupported(account, displayName, password.size, status.supportsDisplayName)) {
                setEnrollment { it.copy(result = LocalEnrollmentResult.Rejected(LocalServiceProblem.INVALID_INPUT)) }
                return
            }
            val requestId = DomainId.random()
            ownsBusy = true
            setEnrollment { it.copy(busy = true, requestId = requestId, result = null) }
            val result = dependencies.enrollmentGateway.enroll(requestId, account, displayName, password)
            currentCoroutineContext().ensureActive()
            if (canUseEnrollment(token)) applyEnrollmentResult(result)
        } catch (cancelled: CancellationException) {
            if (ownsBusy && canUseEnrollment(token)) setEnrollment { it.copy(result = LocalEnrollmentResult.Unresolved) }
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("ui.runtime", "enrollment_submit_exception", error = failure)
            if (ownsBusy && canUseEnrollment(token)) setEnrollment { it.copy(result = LocalEnrollmentResult.Unresolved) }
        } finally {
            password.fill('\u0000')
            if (ownsBusy && canUseEnrollment(token)) setEnrollment { it.copy(busy = false) }
        }
    }

    internal suspend fun recoverEnrollment(token: NavigationToken) {
        if (!canUseEnrollment(token) || presentation.value.enrollment.busy) return
        val requestId = presentation.value.enrollment.requestId ?: return
        setEnrollment { it.copy(busy = true) }
        try {
            val result = dependencies.enrollmentGateway.lookup(requestId)
            currentCoroutineContext().ensureActive()
            if (canUseEnrollment(token)) applyEnrollmentResult(result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("ui.runtime", "enrollment_recovery_exception", error = failure)
            if (canUseEnrollment(token)) setEnrollment { it.copy(result = LocalEnrollmentResult.Unresolved) }
        } finally {
            if (canUseEnrollment(token)) setEnrollment { it.copy(busy = false) }
        }
    }

    private fun applyEnrollmentResult(result: LocalEnrollmentResult) = setEnrollment { it.copy(result = result,
        requestId = if (result is LocalEnrollmentResult.Rejected) null else it.requestId) }

    private fun canUseEnrollment(token: NavigationToken): Boolean = !closed && navigator.isCurrent(token) &&
        navigator.state.value.root == SecurityRoot.LOCAL_ENROLLMENT

    private fun setEnrollment(transform: (LocalEnrollmentPresentation) -> LocalEnrollmentPresentation) {
        mutablePresentation.update { it.copy(enrollment = transform(it.enrollment)) }
    }

    /**
     * The authenticated root's effect owns restoration, not the sign-in entry removed on success.
     * It is canceled when that root leaves composition and cannot read through another session.
     * Training has no authenticated capability and never invokes these authorization reads.
     */
    internal suspend fun restoreAuthenticatedRoutes(): Boolean {
        currentCoroutineContext().ensureActive()
        if (closed || presentation.value.training) return false
        val token = navigator.token()
        val restored = try {
            when (navigator.state.value.root) {
                SecurityRoot.BRANCH_WORKSPACE -> {
                    val session = branchSession ?: return false
                    val display = session.display
                    val attachment = session.attachmentKey
                    val (ticket, ok) = privateNavigation.restoreAfterAuthentication(
                        ScopedMediaScope(display.companyId, display.branchId, display.actorId),
                    ) { route ->
                        !closed && navigator.isCurrent(token) && branchSession === session &&
                            attachment == session.attachmentKey && session.mayRestore(route) &&
                            !closed && navigator.isCurrent(token) && branchSession === session && attachment == session.attachmentKey
                    }
                    if (!closed && branchSession === session) activeMediaTicket = ticket
                    ok
                }
                SecurityRoot.COMPANY_WORKSPACE -> {
                    val session = centralSession ?: return false
                    val display = session.display
                    val (ticket, ok) = privateNavigation.restoreAfterAuthentication(
                        ScopedMediaScope(display.companyId, display.branchId, display.actorId),
                    ) { route ->
                        !closed && navigator.isCurrent(token) && centralSession === session && session.mayRestore(route)
                    }
                    if (!closed && centralSession === session) activeMediaTicket = ticket
                    ok
                }
                else -> return false
            }
        } catch (cancelled: CancellationException) {
            clearPersistedRouteCheckpoint()
            throw cancelled
        }
        if (restored) syncPersistedRouteCheckpoint() else clearPersistedRouteCheckpoint()
        return restored
    }

    /**
     * Production session-fenced media entry point (#40, #199).
     * Reads from or populates [mediaCache] ONLY while an authenticated workspace is active and
     * protected frames are permitted. Rechecks exact session, attachment key, and fence ticket
     * after loader suspension so logout, lock, or actor change during load wipes and discards
     * the fetched buffer without caching or disclosing it.
     */
    suspend fun loadScopedMedia(
        mediaKey: String,
        loader: ScopedMediaLoader = dependencies.mediaLoader,
    ): ScopedMediaAsset? {
        currentCoroutineContext().ensureActive()
        val binding = currentMediaBinding() ?: return null
        mediaCache.getAsset(binding.ticket, binding.scope, mediaKey)?.let { return it }
        val loaded = if (loader is PurchasingDocumentScopedMediaLoader) {
            val activeGateway = branchSession?.workflows ?: return null
            loader.loadFromGateway(activeGateway, binding.scope, mediaKey) {
                val now = currentMediaBinding()
                now != null && now.ticket === binding.ticket && now.scope == binding.scope &&
                    now.sessionOwner === binding.sessionOwner && now.attachmentKey == binding.attachmentKey
            }
        } else {
            loader.load(binding.scope, mediaKey)
        } ?: return null
        return try {
            currentCoroutineContext().ensureActive()
            val after = currentMediaBinding() ?: return null
            if (after.ticket !== binding.ticket || after.scope != binding.scope ||
                after.sessionOwner !== binding.sessionOwner || after.attachmentKey != binding.attachmentKey) {
                return null
            }
            if (!mediaCache.put(after.ticket, after.scope, mediaKey, loaded.mimeType, loaded.bytes)) {
                return null
            }
            val cached = mediaCache.getAsset(after.ticket, after.scope, mediaKey) ?: return null
            if (loaded.decodedThumbnail != null) {
                ScopedMediaAsset(cached.mediaKey, cached.mimeType, cached.bytes, decodedThumbnailPayload = loaded.decodedThumbnail)
            } else {
                cached
            }
        } finally {
            loaded.wipe()
        }
    }

    /** Cache-only read through the active authenticated runtime ticket and scope (#40, #199). */
    fun peekScopedMedia(mediaKey: String): ScopedMediaAsset? {
        val binding = currentMediaBinding() ?: return null
        return mediaCache.getAsset(binding.ticket, binding.scope, mediaKey)
    }

    private data class ActiveMediaBinding(
        val ticket: SessionFenceTicket,
        val scope: ScopedMediaScope,
        val sessionOwner: Any,
        val attachmentKey: LocalSessionAttachmentKey?,
    )

    private fun currentMediaBinding(): ActiveMediaBinding? {
        if (closed || presentation.value.training || !privateNavigation.isProtectedFrameAllowed) return null
        val ticket = activeMediaTicket ?: return null
        return when (navigator.state.value.root) {
            SecurityRoot.BRANCH_WORKSPACE -> {
                val session = branchSession ?: return null
                if (!session.isCurrent()) return null
                val display = session.display
                ActiveMediaBinding(
                    ticket,
                    ScopedMediaScope(display.companyId, display.branchId, display.actorId),
                    session,
                    session.attachmentKey,
                )
            }
            SecurityRoot.COMPANY_WORKSPACE -> {
                val session = centralSession ?: return null
                val display = session.display
                ActiveMediaBinding(
                    ticket,
                    ScopedMediaScope(display.companyId, display.branchId, display.actorId),
                    session,
                    null,
                )
            }
            else -> null
        }
    }

    /** Root-owned protected-session monitoring, independent of the removed sign-in entry. */
    internal suspend fun monitorAuthenticatedSession(): Unit = coroutineScope {
        val session = branchSession ?: return@coroutineScope
        val lifecycle = session.lifecycle
        val attachments = session.attachmentUpdates
        val branchChanges = session.branchChangeSequence
        if (lifecycle == null && attachments == null && branchChanges == null) return@coroutineScope
        val generation = navigator.state.value.rootGeneration
        fun currentOwner(): Boolean = !closed && branchSession === session &&
            navigator.state.value.rootGeneration == generation && navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE
        if (branchChanges != null) launch {
            var lastSeen = branchChanges.value
            branchChanges.collect { seq ->
                if (!currentOwner()) return@collect
                if (seq > lastSeen) {
                    lastSeen = seq
                    notifyBranchDataMutated()
                }
            }
        }
        if (lifecycle != null) launch {
            lifecycle.collect { state ->
                if (currentOwner() && state != LocalSessionLifecycle.ACTIVE) endLocalSessionImmediately(session, when (state) {
                    LocalSessionLifecycle.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
                    LocalSessionLifecycle.AUTHORITY_UNAVAILABLE -> LocalServiceProblem.UNAVAILABLE
                    else -> LocalServiceProblem.SESSION_ENDED
                })
            }
        }
        if (attachments != null) launch {
            attachments.collect { attachment ->
                if (!currentOwner()) return@collect
                if (attachment == null) endLocalSessionImmediately(session, LocalServiceProblem.SESSION_ENDED)
                else if (attachment != presentation.value.localAttachment) {
                    // This is a read, never another refresh. The adapter serializes it with
                    // credential replacement; a flow/presentation key is not Current evidence.
                    val requestedAttachment = session.attachmentKey
                    val result = try { session.current() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        PosDiag.warn("ui.session", "attachment_check_failed", error = failure)
                        LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, requestedAttachment)
                    }
                    if (currentOwner()) acceptLocalSessionCheck(session, result)
                }
            }
        }
        if (lifecycle == null && attachments == null) return@coroutineScope
        while (currentOwner()) {
            // Sign-in just confirmed the session against Master; wait one cadence tick before
            // the first periodic background check to avoid an immediate duplicate CURRENT RPC.
            delay(15_000) // scheduling only, never expiry/monotonic authority or a cloud lease
            if (!currentOwner()) break
            if (backgroundPausedFlow.value) {
                backgroundPausedFlow.first { !it }
                if (!currentOwner()) break
            }
            val sinceResumeMs = posMonotonicMillis() - lastForegroundResumeAtMs
            if (lastForegroundResumeAtMs >= 0L && sinceResumeMs in 0L until 3_000L) {
                delay(3_000L - sinceResumeMs)
                if (!currentOwner() || backgroundPausedFlow.value) continue
            }
            val requestedAttachment = session.attachmentKey
            val result = try { session.current() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                PosDiag.warn("ui.session", "periodic_check_failed", error = failure)
                LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, requestedAttachment)
            }
            if (!currentOwner()) break
            acceptLocalSessionCheck(session, result)
        }
    }

    /** Retry the same protected read without rotating credentials or retiring a physical terminal. */
    internal fun retryConnection(token: NavigationToken) {
        if (closed || !navigator.isCurrent(token) || !presentation.value.sessionReconnecting ||
            presentation.value.refreshingSession) return
        val session = branchSession ?: return
        val attachment = session.attachmentKey
        mutablePresentation.update { it.copy(refreshingSession = true) }
        PosUiDiagnostics.emit(Event.REFRESH_REQUESTED, navigator.state.value.activeEntry.route)
        cleanupScope.launch {
            try {
                if (!closed && session === branchSession && attachment == session.attachmentKey) {
                    acceptLocalSessionCheck(session, session.current())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                acceptLocalSessionCheck(session, LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, attachment))
            } finally {
                if (session === branchSession && !closed) {
                    mutablePresentation.update { it.copy(refreshingSession = false) }
                    PosUiDiagnostics.emit(Event.REFRESH_COMPLETED, navigator.state.value.activeEntry.route)
                }
            }
        }
    }

    /**
     * Calm manual refresh triggered by the top-bar Refresh button on an active workspace.
     * Verifies session health with `session.current()` and reloads the active screen's live data
     * WITHOUT rotating credentials, denying physical terminals, or tripping `POS-OPS-042` on idle tabs.
     */
    internal fun refreshActiveWorkspace(token: NavigationToken) {
        if (closed || !navigator.isStructurallyCurrent(token) || presentation.value.refreshingSession) return
        if (presentation.value.sessionReconnecting) {
            retryConnection(token)
            return
        }
        val session = branchSession ?: return
        val requestedAttachment = session.attachmentKey
        mutablePresentation.update { it.copy(refreshingSession = true) }
        PosUiDiagnostics.emit(Event.REFRESH_REQUESTED, navigator.state.value.activeEntry.route)
        cleanupScope.launch {
            try {
                if (!closed && session === branchSession && requestedAttachment == session.attachmentKey) {
                    val result = session.current()
                    acceptLocalSessionCheck(session, result)
                    if (!closed &&
                        branchSession === session &&
                        requestedAttachment == session.attachmentKey &&
                        !presentation.value.sessionReconnecting &&
                        navigator.isStructurallyCurrent(token)
                    ) {
                        rootScope.refreshActiveEntry(navigator.token())
                        notifyPendingChanged()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PosDiag.warn("ui.session", "workspace_refresh_failed", error = failure)
                acceptLocalSessionCheck(session, LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, requestedAttachment))
            } finally {
                if (branchSession === session && !closed) {
                    mutablePresentation.update { it.copy(refreshingSession = false) }
                    PosUiDiagnostics.emit(Event.REFRESH_COMPLETED, navigator.state.value.activeEntry.route)
                }
            }
        }
    }

    internal fun refreshLocalSession(token: NavigationToken) {
        if (closed || !navigator.isCurrent(token) || presentation.value.refreshingSession) return
        val session = branchSession ?: return
        try { denyRetailPhysical() }
        catch (failure: Throwable) {
            // A failed pre-refresh denial is terminal cleanup, not permission to keep the
            // old private UI interactive or to start a successor attachment.
            localSessionRetirementFailed(session, failure)
            return
        }
        mutablePresentation.update { it.copy(refreshingSession = true) }
        com.ukkera.pos.diagnostics.PosDiag.info(
            component = "ui.session",
            event = "refresh_requested",
            fields = mapOf("remoteMasterClient" to session.isRemoteMasterClient.toString()),
        )
        cleanupScope.launch {
            val requestedAttachment = session.attachmentKey
            try {
                val result = session.refresh()
                acceptLocalSessionCheck(session, result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                PosDiag.warn("ui.session", "refresh_failed", error = failure)
                acceptLocalSessionCheck(session, LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, requestedAttachment))
            }
            finally {
                if (branchSession === session && !closed) {
                    mutablePresentation.update { it.copy(refreshingSession = false) }
                    PosUiDiagnostics.emit(Event.REFRESH_COMPLETED, navigator.state.value.activeEntry.route)
                }
            }
        }
    }

    private fun acceptLocalSessionCheck(session: BranchUiSession, result: LocalSessionCheckResult) {
        if (closed || branchSession !== session) return
        // Late success, denial or failure belongs to its captured attachment, not whichever
        // generation happens to be current when this suspended call resumes. In particular,
        // discard it before comparing display fields or ending a valid successor session.
        val next = result.attachmentKey
        if (next != session.attachmentKey) return
        if (result is LocalSessionCheckResult.Unavailable) {
            if (result.problem == LocalServiceProblem.RETRY_LATER) {
                PosDiag.warn(
                    component = "ui.session",
                    event = "session_check_busy_retained",
                    fields = mapOf("remoteMasterClient" to session.isRemoteMasterClient.toString()),
                )
                mutablePresentation.update { it.copy(sessionReconnecting = true) }
                return
            }
            mutablePresentation.update { it.copy(sessionReconnecting = false) }
            endLocalSessionImmediately(session, result.problem)
            return
        }
        result as LocalSessionCheckResult.Current
        if (presentation.value.sessionReconnecting) {
            mutablePresentation.update { it.copy(sessionReconnecting = false) }
        }
        // A concurrent transition can retire this read before delivery. Do not adopt it and do
        // not mistake an in-progress known refresh for logout; the root monitor observes its end.
        val current = try { session.isCurrent() } catch (_: Exception) {
            if (next == session.attachmentKey) endLocalSessionImmediately(session, LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (!current || next != session.attachmentKey) return
        val before = presentation.value.display
        if (before == null || result.display.actorId != before.actorId || result.display.companyId != before.companyId ||
            result.display.branchId != before.branchId) {
            // A same-owner attachment cannot transfer private state to a different principal.
            endLocalSessionImmediately(session, LocalServiceProblem.SESSION_ENDED)
            return
        }
        val previous = presentation.value.localAttachment
        if (session.attachmentUpdates == null && next != null || session.attachmentUpdates != null &&
            (next == null || previous == null || next.ownerId != previous.ownerId || next.generation < previous.generation)) {
            endLocalSessionImmediately(session, LocalServiceProblem.SESSION_ENDED)
            return
        }
        if (next == previous) {
            if (result.display != before) endLocalSessionImmediately(session, LocalServiceProblem.SESSION_ENDED) // inconsistent same-attachment projection
            return
        }
        val oldEpochs = before.localDraftEpochs
        val newEpochs = result.display.localDraftEpochs
        if (oldEpochs != null && (newEpochs == null || newEpochs.general < oldEpochs.general || newEpochs.cashier < oldEpochs.cashier)) {
            endLocalSessionImmediately(session, LocalServiceProblem.SESSION_ENDED)
            return
        }
        val retainGeneral = if (oldEpochs != null && newEpochs != null) oldEpochs.general == newEpochs.general
            else result.display == before
        val retainCashier = if (oldEpochs != null && newEpochs != null) oldEpochs.cashier == newEpochs.cashier else retainGeneral
        val retainedEntries = navigator.state.value.stacks.filterKeys { it in result.display.allowedAreas }.values
            .flatten().filter { entry -> retainGeneral || retainCashier && when (entry.route) {
                AppRoute.Cashier, AppRoute.QuotePreview, AppRoute.Orders, is AppRoute.Order -> true
                else -> false
            } }.map { it.id }.toSet()
        try {
            denyRetailPhysical()
            // Retire jobs, physical originals and export lifetimes before publishing new UI
            // consumers. Only data-only continuation stays in the SAME entry ViewModel.
            rootScope.retireLocalAttachments(retainedEntries, retainGeneral)
            navigator.reconcileLocalAreas(result.display, retainedEntries)
        } catch (failure: Throwable) {
            // Root-owned cleanup uncertainty is terminal even if the attachment advanced.
            localSessionRetirementFailed(session, failure)
            return
        }
        val stillCurrent = try { session.isCurrent() } catch (_: Exception) {
            if (next == session.attachmentKey) endLocalSessionImmediately(session, LocalServiceProblem.UNAVAILABLE)
            return
        }
        if (closed || branchSession !== session || !stillCurrent || next != session.attachmentKey) return
        rootScope.session.display = result.display
        if (result.display.allowedAreas.isEmpty()) {
            globalPendingCoordinator.reset()
        }
        mutablePresentation.update {
            it.copy(
                display = result.display,
                localAttachment = next,
                remoteMasterClient = session.isRemoteMasterClient,
            )
        }
    }

    internal suspend fun loadCleanupStatus(token: NavigationToken, retry: Boolean = false) {
        if (closed || !navigator.isCurrent(token) || presentation.value.checkingCleanup ||
            navigator.state.value.root !in setOf(SecurityRoot.BOOTSTRAP, SecurityRoot.BRANCH_SIGN_IN) || !dependencies.branchGateway.configured) return
        mutablePresentation.update { it.copy(checkingCleanup = true) }
        try {
            if (retry) {
                val cleanup = LocalSessionCleanup()
                cleanup.attempt { denyRetailPhysical() }
                cleanup.attempt { drainPendingUiCleanup() }
                cleanup.throwIfFailed()
                check(documentFiles.retryCleanup()) { "Document output cleanup remains pending" }
                otherCleanupNeedsAttention = false
            }
            var status = if (retry) dependencies.branchGateway.retryCleanup() else dependencies.branchGateway.cleanupStatus()
            currentCoroutineContext().ensureActive()
            // After a normal session expiry (POS-AUTH-02), silently retry stale refresh-token
            // cleanup once before surfacing POS-ENT-003 ("Previous sign-out is not finished").
            if (!retry &&
                !otherCleanupNeedsAttention &&
                !documentFiles.needsAttention &&
                presentation.value.sessionProblem == LocalServiceProblem.SESSION_ENDED &&
                status.available &&
                !status.clear
            ) {
                status = try {
                    dependencies.branchGateway.retryCleanup()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    PosDiag.warn("ui.session", "session_expiry_auto_cleanup_failed", error = failure)
                    status
                }
                currentCoroutineContext().ensureActive()
            }
            if (!closed && navigator.isCurrent(token)) mutablePresentation.update {
                it.copy(cleanupStatus = status, cleanupNeedsAttention = otherCleanupNeedsAttention || documentFiles.needsAttention || !status.clear)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            PosDiag.warn("ui.session", "cleanup_check_failed", fields = mapOf("retry" to retry.toString()), error = failure)
            if (!closed && navigator.isCurrent(token)) mutablePresentation.update {
                it.copy(cleanupStatus = LocalClientCleanupStatus(available = false), cleanupNeedsAttention = true)
            }
        } finally { if (!closed && navigator.isCurrent(token)) mutablePresentation.update { it.copy(checkingCleanup = false) } }
    }

    private var pendingExitPlatform: Pair<Long, () -> Unit>? = null

    fun navigate(action: NavigationAction, token: NavigationToken, exitPlatform: () -> Unit = {}) {
        PosUiDiagnostics.emit(if (action == NavigationAction.Back) Event.BACK_REQUESTED else Event.NAVIGATION_REQUESTED,
            navigator.state.value.activeEntry.route)
        val terminal = leavesRoot(action)
        val result = try { navigator.navigate(action, token) }
        catch (failure: Throwable) {
            if (terminal) terminalNavigationFailed(failure)
            throw failure
        }
        PosUiDiagnostics.emit(when (result) {
            NavigationResult.IGNORED, NavigationResult.BLOCKED, NavigationResult.CONFIRM_DISCARD,
            NavigationResult.HANDLED_LOCALLY -> Event.NAVIGATION_BLOCKED
            else -> Event.NAVIGATION_COMPLETED
        }, navigator.state.value.activeEntry.route, result.name)
        if (result == NavigationResult.CONFIRM_DISCARD) {
            navigator.state.value.confirmation?.let { pending ->
                pendingExitPlatform = pending.id to exitPlatform
            }
        }
        handle(result, exitPlatform)
    }

    fun cancelLeave(id: Long) {
        if (pendingExitPlatform?.first == id) pendingExitPlatform = null
        PosUiDiagnostics.emit(Event.BACK_CANCELLED, navigator.state.value.activeEntry.route)
        navigator.cancelLeave(id)
    }

    fun confirmLeave(id: Long, exitPlatform: () -> Unit = {}) {
        val pending = navigator.state.value.confirmation?.takeIf { it.id == id }
        val terminal = pending?.action?.let(::leavesRoot) == true
        val originatingExit = if (pendingExitPlatform?.first == id) {
            pendingExitPlatform!!.second.also { pendingExitPlatform = null }
        } else exitPlatform
        val result = try { navigator.confirmLeave(id) }
        catch (failure: Throwable) {
            if (terminal) terminalNavigationFailed(failure)
            throw failure
        }
        if (pendingExitPlatform?.first == id) pendingExitPlatform = null
        handle(result, originatingExit)
    }

    private fun leavesRoot(action: NavigationAction): Boolean =
        action == NavigationAction.CloseHost || action == NavigationAction.ExitWorkspace ||
            action == NavigationAction.Back && navigator.state.value.activeStack.size == 1

    private fun terminalNavigationFailed(failure: Throwable): Nothing {
        try { if (!closed) changeRoot(SecurityRoot.BOOTSTRAP) }
        catch (cleanupFailure: Throwable) {
            if (cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
        }
        otherCleanupNeedsAttention = true
        mutablePresentation.update {
            it.copy(locallyLocked = true, sessionProblem = LocalServiceProblem.STORAGE_UNCERTAIN, cleanupNeedsAttention = true)
        }
        throw failure // Failed cleanup is not a successful departure or confirmed physical exit.
    }

    private fun handle(result: NavigationResult, exitPlatform: () -> Unit) {
        when (result) {
            NavigationResult.LEAVE_WORKSPACE, NavigationResult.LEAVE_AUTHENTICATION -> signOut()
            NavigationResult.EXIT_PLATFORM -> {
                try { denyRetailPhysical() }
                catch (failure: Throwable) { terminalNavigationFailed(failure) }
                exitPlatform()
            }
            else -> Unit
        }
    }

    /**
     * Primary tab selection from navigation chrome (sidebar, rail, compact bottom bar, More sheet).
     * Respects LeaveGuard.DIRTY / CRITICAL on the outgoing screen; once switched cleanly, resets
     * any stale clean sub-route (such as SetupClosure or StationSettings) back to that area's root.
     */
    internal fun selectPrimaryArea(area: AppArea, token: NavigationToken) {
        if (closed || !navigator.isCurrent(token)) return
        val before = navigator.state.value
        if (area !in before.stacks) return
        if (before.selectedArea == area) {
            if (before.activeStack.size > 1) {
                navigate(NavigationAction.SelectArea(area), token)
            }
            return
        }
        navigate(NavigationAction.SelectArea(area), token)
        val after = navigator.state.value
        if (after.selectedArea == area &&
            after.confirmation == null &&
            after.activeStack.size > 1 &&
            after.guard == LeaveGuard.CLEAN
        ) {
            navigate(NavigationAction.SelectArea(area), navigator.token())
        }
        if (navigator.state.value.selectedArea != AppArea.SESSION) {
            notifyPendingChanged()
        }
    }

    /**
     * Opens a destination directly above its area's first screen, replacing a sibling destination
     * rather than stacking on it. Back therefore always returns to that first screen, and moving
     * between siblings can never fill the bounded history. A leave guard is honoured first.
     */
    internal fun openDestination(route: AppRoute, token: NavigationToken) {
        val area = RouteRegistry.area(route)
        if (!navigator.isCurrent(token) || area !in navigator.state.value.stacks) return
        if (navigator.state.value.selectedArea != area) navigate(NavigationAction.SelectArea(area), token)
        fun current() = navigator.state.value.takeIf { it.selectedArea == area && it.confirmation == null }
        if (current()?.activeEntry?.route == route) return
        if ((current() ?: return).activeStack.size > 1) navigate(NavigationAction.SelectArea(area), navigator.token())
        if ((current() ?: return).activeStack.size == 1) navigate(NavigationAction.Push(route), navigator.token())
    }

    /** Immediate UI clearance, then revocation-only cleanup. Unknown cleanup is NOT signed out remotely. */
    fun signOut() {
        if (closed) return
        val outgoing = branchSession
        clearPersistedRouteCheckpoint()
        changeRoot(SecurityRoot.BOOTSTRAP)
        navigator.quarantineRestore("")
        if (outgoing == null) return
        pendingRevocations++
        mutablePresentation.update { it.copy(revocationPending = true, locallyLocked = true) }
        cleanupScope.launch {
            var revoked = false
            try { revoked = outgoing.logout() == LocalSessionEndResult.REVOKED }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                PosDiag.warn("ui.session", "sign_out_logout_failed", error = failure)
            }
            finally {
                pendingRevocations--
                if (!closed) mutablePresentation.update {
                    it.copy(
                        revocationPending = pendingRevocations > 0,
                        cleanupNeedsAttention = it.cleanupNeedsAttention || !revoked,
                    )
                }
            }
        }
    }

    /** Lock bypasses dirty/critical leave guards so an operator can always hide private data. */
    fun lock(token: NavigationToken) {
        if (closed || !navigator.isCurrent(token)) return
        val outgoing = branchSession
        val captured = if (dependencies.routeCheckpointStore !== NoOpPrivateRouteCheckpointStore &&
            dependencies.compositionMode == LocalSetupCompositionMode.LIVE &&
            !presentation.value.training && navigator.state.value.isWorkspace) {
            privateNavigation.capturePrivateCheckpoint()
        } else null
        syncPersistedRouteCheckpoint()
        changeRoot(SecurityRoot.BOOTSTRAP)
        if (captured != null) privateNavigation.quarantineBeforeAuthentication(captured)
        if (outgoing != null) {
            pendingRevocations++
            mutablePresentation.update { it.copy(revocationPending = true, locallyLocked = true) }
            cleanupScope.launch {
                var revoked = false
                try { revoked = outgoing.logout() == LocalSessionEndResult.REVOKED }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    PosDiag.warn("ui.session", "lock_logout_failed", error = failure)
                }
                finally {
                    pendingRevocations--
                    if (!closed) mutablePresentation.update {
                        it.copy(
                            revocationPending = pendingRevocations > 0,
                            cleanupNeedsAttention = it.cleanupNeedsAttention || !revoked,
                        )
                    }
                }
            }
        } else {
            mutablePresentation.update { it.copy(locallyLocked = true) }
        }
    }

    /**
     * Suspends live workflow/session polling while the app is backgrounded without closing the
     * active [BranchUiSession], clearing drafts, or revoking Master tokens.
     */
    fun pauseBackgroundPolling() {
        if (closed) return
        backgroundPausedFlow.value = true
        if (navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE) {
            val activeId = navigator.state.value.activeEntry.id
            backgroundPausedEntryId = activeId
            rootScope.pauseDepartingEntry(activeId)
        }
    }

    /**
     * Resumes workflow/session polling after returning to the foreground within the grace window,
     * preserving the exact active screen and [BranchUiSession].
     */
    fun resumeBackgroundPolling() {
        if (closed) return
        lastForegroundResumeAtMs = posMonotonicMillis()
        backgroundPausedFlow.value = false
        val pausedEntryId = backgroundPausedEntryId
        backgroundPausedEntryId = null
        if (pausedEntryId != null &&
            navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE &&
            navigator.state.value.activeEntry.id == pausedEntryId
        ) {
            rootScope.resumePausedEntry(pausedEntryId, navigator.token())
        }
    }

    /**
     * Records background departure and pauses background polling without locking the session.
     * Repeated calls before a foreground resume preserve the original monotonic pause timestamp
     * so the configured grace window cannot be extended.
     */
    fun pauseForBackground(nowMonotonicMs: Long = posMonotonicMillis()) {
        if (closed) return
        val activeWorkspace = navigator.state.value.isWorkspace ||
            branchSession != null ||
            centralSession != null ||
            presentation.value.training
        if (activeWorkspace && backgroundedAtMs == null) {
            backgroundedAtMs = nowMonotonicMs
        }
        pauseBackgroundPolling()
        PosDiag.info(
            component = "ui.runtime",
            event = "pause_for_background",
            fields = mapOf("activeWorkspace" to activeWorkspace.toString()),
        )
    }

    /**
     * Evaluates elapsed background time against [PosBackgroundGraceStore.current].
     * Returns `true` when the active session stays unlocked (within grace or not previously
     * paused), or `false` when the grace window expired and the session was locked cleanly.
     */
    fun resumeFromBackground(nowMonotonicMs: Long = posMonotonicMillis()): Boolean {
        if (closed) return false
        val pausedAt = backgroundedAtMs
        backgroundedAtMs = null
        if (pausedAt == null) {
            if (backgroundPausedFlow.value) resumeBackgroundPolling()
            return true
        }
        val elapsedMs = nowMonotonicMs - pausedAt
        val graceMs = PosBackgroundGraceStore.current().durationMillis
        if (elapsedMs < 0L || elapsedMs >= graceMs) {
            backgroundPausedFlow.value = false
            backgroundPausedEntryId = null
            PosDiag.info(
                component = "ui.runtime",
                event = "resume_from_background_expired",
                fields = mapOf("elapsedMs" to elapsedMs.toString(), "graceMs" to graceMs.toString()),
            )
            if (navigator.state.value.isWorkspace ||
                branchSession != null ||
                centralSession != null ||
                presentation.value.training
            ) {
                lock(navigator.token())
            }
            return false
        }
        resumeBackgroundPolling()
        PosDiag.info(
            component = "ui.runtime",
            event = "resume_from_background_preserved",
            fields = mapOf("elapsedMs" to elapsedMs.toString(), "graceMs" to graceMs.toString()),
        )
        return true
    }

    internal fun localSessionFor(token: NavigationToken): BranchUiSession? =
        if (!closed && !presentation.value.training && navigator.isCurrent(token) &&
            navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE &&
            navigator.state.value.selectedArea != AppArea.SESSION) branchSession else null

    internal fun ownsLocalEntry(session: BranchUiSession, token: NavigationToken): Boolean =
        !closed && branchSession === session && navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE &&
            navigator.state.value.selectedArea != AppArea.SESSION && navigator.isActiveEntry(token) &&
            try { session.isCurrent() } catch (_: Exception) { false }

    /** An old callback cannot read the current key lazily and inherit a replacement adapter. */
    internal fun ownsLocalAttachment(session: BranchUiSession, token: NavigationToken, key: LocalSessionAttachmentKey?): Boolean =
        ownsLocalEntry(session, token) && key == presentation.value.localAttachment && key == session.attachmentKey &&
            (session.attachmentUpdates == null || key != null)

    /** Attach before any original Start await. The UI registry can only withdraw real rights. */
    internal fun retailPhysicalLifetime(session: BranchUiSession, token: NavigationToken,
        key: LocalSessionAttachmentKey? = session.attachmentKey): LocalRetailPhysicalOwner? {
        if (!ownsLocalAttachment(session, token, key) || presentation.value.refreshingSession) return null
        val lifetime = LocalRetailPhysicalLifetime()
        val root = retailRootLifetime.attach(lifetime) ?: return null
        val entry = navigator.attachRetailPhysical(token, lifetime)
        if (entry == null) { root.close(); return null }
        return LocalRetailPhysicalOwner(lifetime, root, entry)
    }

    private fun denyRetailPhysical() {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { retailRootLifetime.deny() }
        cleanup.attempt { navigator.denyRetailPhysical() }
        // Fresh negative attachment capacity only. No old core lifetime can ever be renewed.
        // Failed exact denial custody must remain reachable, never replaced by fresh capacity.
        if (!cleanup.failed) retailRootLifetime = LocalRetailPhysicalLifetime()
        cleanup.throwIfFailed()
    }

    internal fun localSessionEnded(session: BranchUiSession, problem: LocalServiceProblem = LocalServiceProblem.SESSION_ENDED) {
        if (!closed && branchSession === session) {
            val previousAttachment = presentation.value.localAttachment
            val liveAttachment = runCatching { session.attachmentKey }.getOrNull()
            val liveCurrent = runCatching { session.isCurrent() }.getOrDefault(false)
            val monotonicSuccessor = previousAttachment != null && liveAttachment != null &&
                liveAttachment.ownerId == previousAttachment.ownerId &&
                liveAttachment.generation > previousAttachment.generation
            if (problem == LocalServiceProblem.SESSION_ENDED && liveCurrent && monotonicSuccessor) {
                // A concurrent silent token rotation already advanced the session to a strictly
                // monotonic same-owner successor attachment; reconcile asynchronously via
                // session.current() instead of locking out. Internal invariant violations bypass
                // this path and call endLocalSessionImmediately directly.
                cleanupScope.launch {
                    val checked = try { session.current() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { LocalSessionCheckResult.Unavailable(LocalServiceProblem.UNAVAILABLE, liveAttachment) }
                    acceptLocalSessionCheck(session, checked)
                }
                return
            }
            endLocalSessionImmediately(session, problem)
        }
    }

    private fun endLocalSessionImmediately(session: BranchUiSession, problem: LocalServiceProblem) {
        if (!closed && branchSession === session) {
            val wasRemote = session.isRemoteMasterClient
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "ui.session",
                event = "local_session_ended",
                fields = mapOf(
                    "problem" to problem.name,
                    "code" to com.ukkera.pos.app.ui.PosUiNoticeCodes.codeFor(problem, remoteMasterClient = wasRemote),
                    "remoteMasterClient" to wasRemote.toString(),
                ),
            )
            clearPersistedRouteCheckpoint()
            changeRoot(SecurityRoot.BOOTSTRAP)
            navigator.quarantineRestore("")
            mutablePresentation.update {
                it.copy(
                    locallyLocked = true,
                    sessionProblem = problem,
                    remoteMasterClient = wasRemote,
                )
            }
        }
    }

    private fun localSessionRetirementFailed(session: BranchUiSession, failure: Throwable) {
        try { endLocalSessionImmediately(session, LocalServiceProblem.STORAGE_UNCERTAIN) }
        catch (cleanupFailure: Throwable) {
            if (cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
        }
        otherCleanupNeedsAttention = true
        mutablePresentation.update { it.copy(cleanupNeedsAttention = true) }
        if (failure !is Exception) throw failure
    }

    fun attachHost() { if (!closed) navigator.attachHost() }

    fun detachHost() {
        if (closed) return
        syncPersistedRouteCheckpoint()
        changeRoot(SecurityRoot.BOOTSTRAP)
        closeCapability { navigator.detachHost() }
    }

    private fun changeRoot(root: SecurityRoot, display: SessionDisplayContext? = null, training: TrainingWorkspace? = null): Boolean {
        backgroundedAtMs = null
        backgroundPausedEntryId = null
        backgroundPausedFlow.value = false
        globalPendingCoordinator.reset()
        pendingExitPlatform = null
        activeMediaTicket = null
        retainCurrentUiCleanup()
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { mediaCache.evictAllOnSessionEnd(cleanup) }
        cleanup.attempt { denyRetailPhysical() }
        if (display != null) cleanup.attempt { check(documentFiles.clear) { "Document output cleanup remains pending" } }
        val requestedRoot = root.takeUnless { cleanup.failed } ?: SecurityRoot.BOOTSTRAP
        val requestedDisplay = display.takeUnless { cleanup.failed }
        val previousGeneration = navigator.state.value.rootGeneration
        cleanup.attempt {
            navigator.replaceRoot(requestedRoot, requestedDisplay) {
                // Old navigation callbacks are already fenced. Every pending child and
                // capability must retire before a requested authenticated root is published.
                branchSession = null
                centralSession = null
                drainPendingUiCleanup()
            }
        }
        if (cleanup.failed && navigator.state.value.rootGeneration == previousGeneration) {
            // Invalid replacement metadata may refuse before navigation retirement starts.
            // It must still retire the old root, rather than reuse its scope identity.
            cleanup.attempt {
                navigator.replaceRoot(SecurityRoot.BOOTSTRAP, null) {
                    branchSession = null
                    centralSession = null
                    drainPendingUiCleanup()
                }
            }
        }
        branchSession = null
        centralSession = null
        val accepted = !cleanup.failed
        val nextDisplay = display.takeIf { accepted }
        val nextTraining = training.takeIf { accepted }
        rootScope = newRootScope(nextDisplay, nextTraining)
        if (!accepted) otherCleanupNeedsAttention = true
        mutablePresentation.update {
            RuntimePresentation(
                language = it.language,
                display = nextDisplay,
                training = nextTraining != null,
                cleanupNeedsAttention = it.cleanupNeedsAttention || !accepted,
                revocationPending = it.revocationPending,
            )
        }
        try { cleanup.throwIfFailed() }
        catch (_: Exception) { return false } // UI reports cleanup attention; no replacement was admitted.
        return true
    }

    private fun retainCurrentUiCleanup() {
        documentFiles.retire()
        val outgoingRoot = rootScope
        pendingUiCleanup += { outgoingRoot.close() }
        branchSession?.let { outgoing -> pendingUiCleanup += { outgoing.close() } }
        centralSession?.let { outgoing -> pendingUiCleanup += { outgoing.close() } }
    }

    private fun drainPendingUiCleanup() {
        val cleanup = LocalSessionCleanup()
        pendingUiCleanup.toList().forEach { close ->
            if (cleanup.attempt(close)) pendingUiCleanup.remove(close)
        }
        cleanup.throwIfFailed()
    }

    private fun closeCapability(close: () -> Unit) {
        try { close() } catch (error: Throwable) {
            pendingUiCleanup += close
            otherCleanupNeedsAttention = true
            mutablePresentation.update { it.copy(cleanupNeedsAttention = true) }
            if (error !is Exception) throw error
        }
    }

    private fun newRootScope(display: SessionDisplayContext?, training: TrainingWorkspace?): UiRootScope {
        val session = UiRootSession(display, training)
        val id = "client-root-${navigator.state.value.rootGeneration}"
        return UiRootScope(container.koin.createScope(id, ROOT_SCOPE, source = session), session)
    }

    fun close() {
        val wasClosed = closed
        if (!wasClosed) syncPersistedRouteCheckpoint()
        closed = true // Fence reentrant and late UI callbacks before any negative traversal.
        backgroundedAtMs = null
        backgroundPausedEntryId = null
        backgroundPausedFlow.value = false
        globalPendingCoordinator.reset()
        pendingExitPlatform = null
        activeMediaTicket = null
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { mediaCache.evictAllOnSessionEnd(cleanup) }
        cleanup.attempt { denyRetailPhysical() }
        if (!wasClosed) {
            cleanup.attempt { closeCapability { documentFiles.close() } }
            retainCurrentUiCleanup()
            cleanup.attempt {
                navigator.replaceRoot(SecurityRoot.BOOTSTRAP, null) {
                    branchSession = null
                    centralSession = null
                    drainPendingUiCleanup()
                }
            }
            branchSession = null
            centralSession = null
            cleanup.attempt { navigator.detachHost() }
            val cancelScope = {
                if (dependencies.compositionMode == LocalSetupCompositionMode.LIVE &&
                    dependencies.routeCheckpointStore.preferAsyncWrite &&
                    hasPersistedRouteCheckpoint
                ) {
                    val flushSeq = checkpointLock.withLock {
                        if (checkpointAppliedSeq < checkpointSeq) ++checkpointSeq else null
                    }
                    if (flushSeq != null) {
                        applyPersistedRouteCheckpoint(flushSeq, lastPersistedRouteCheckpoint)
                    }
                }
                checkpointChannel.close()
                checkpointScope.cancel()
                cleanupScope.cancel()
            }
            if (!cleanup.attempt(cancelScope)) pendingUiCleanup += cancelScope
            val closeContainer = { container.close() }
            if (!cleanup.attempt(closeContainer)) pendingUiCleanup += closeContainer
            mutablePresentation.update {
                RuntimePresentation(
                    language = it.language,
                    cleanupNeedsAttention = it.cleanupNeedsAttention || cleanup.failed,
                    revocationPending = it.revocationPending,
                )
            }
        } else {
            // Repeated close retries exact failed negative holders without reopening a UI scope.
            cleanup.attempt { drainPendingUiCleanup() }
        }
        if (cleanup.failed) {
            otherCleanupNeedsAttention = true
            mutablePresentation.update { it.copy(cleanupNeedsAttention = true) }
        }
        cleanup.throwIfFailed()
    }
}

internal data class UiRootSession(var display: SessionDisplayContext?, val training: TrainingWorkspace?)

internal class UiRootScope(val koinScope: Scope, val session: UiRootSession) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private val localEntries = mutableSetOf<EntryViewModel>()
    fun register(entry: EntryViewModel) { localEntries += entry }
    fun unregister(entry: EntryViewModel) { localEntries -= entry }
    fun retireLocalAttachments(retainedEntries: Set<Long>, retainGeneral: Boolean) {
        val cleanup = LocalSessionCleanup()
        localEntries.toList().forEach { entry ->
            cleanup.attempt {
                if (entry.entryId in retainedEntries) entry.retireLocalAttachments(retainGeneral)
                else entry.clearLocalEntry()
            }
        }
        cleanup.throwIfFailed()
    }
    fun clearDepartingEntry(entryId: Long) {
        val cleanup = LocalSessionCleanup()
        localEntries.filter { it.entryId == entryId }.forEach { entry -> cleanup.attempt { entry.clearLocalEntry() } }
        cleanup.throwIfFailed()
    }
    fun pausedCatalogParent(stack: List<NavigationEntry>): LocalWorkflowController? {
        val parent = stack.dropLast(1).lastOrNull() ?: return null
        if (parent.route != AppRoute.Catalog) return null
        return localEntries.singleOrNull { it.entryId == parent.id }?.catalogController()
    }
    fun pauseDepartingEntry(entryId: Long) {
        val cleanup = LocalSessionCleanup()
        localEntries.filter { it.entryId == entryId }.forEach { entry -> cleanup.attempt { entry.pauseLocalEntry() } }
        cleanup.throwIfFailed()
    }
    fun resumePausedEntry(entryId: Long, token: NavigationToken? = null) {
        localEntries.filter { it.entryId == entryId }.forEach { entry -> entry.resumePausedLocalEntry(token) }
    }
    fun refreshActiveEntry(token: NavigationToken) {
        localEntries.firstOrNull { it.entryId == token.entryId }?.refreshActive(token)
    }
    fun close() {
        val cleanup = LocalSessionCleanup()
        // Nav3 may remove a store before child disposal fails. Close each known entry directly.
        localEntries.toList().forEach { entry -> cleanup.attempt { entry.closeResources() } }
        cleanup.attempt { viewModelStore.clear() }
        cleanup.attempt { session.training?.close() }
        cleanup.attempt { koinScope.close() }
        session.display = null
        // Failed exact holders remain reachable for a later negative-only cleanup attempt.
        if (!cleanup.failed) localEntries.clear()
        cleanup.throwIfFailed()
    }
}

internal data class EntryPresentation(
    val query: String = "",
    val category: TrainingCategory? = null,
    val countedCash: String = "",
    val rehearsalChecks: Set<Int> = emptySet(),
    val notice: Boolean = false,
    val quantityLimit: Boolean = false,
)

internal class EntryState {
    val value = MutableStateFlow(EntryPresentation())
}

/** Koin factory + Nav3 entry ViewModelStore own this, never a process singleton. */
internal class EntryViewModel(val entryId: Long, val resources: EntryState, private val entryScope: Scope) : ViewModel() {
    private var localController: LocalWorkflowController? = null
    private var cashierRegisterController: LocalCashierRegisterController? = null
    private var cashierRegisterContinuation: CashierRegisterContinuation? = null
    private var administrationController: LocalAdministrationController? = null
    private var setupClosureController: LocalSetupClosureController? = null
    private var workflowContinuation: LocalWorkflowContinuation? = null
    private var administrationContinuation: LocalAdministrationWorkspace? = null
    private var localOwner: UiRootScope? = null
    // The entry, not a lazy-list child or replaceable adapter, owns typed draft data and in-flight publication jobs.
    val publicationWorkHost = PublicationCardWorkHost(viewModelScope)
    val companyCatalogDrafts = LocalCompanyCatalogEntryDrafts()
    val foodConfigurationDrafts = LocalFoodConfigurationEntryDrafts()
    val returnRightsDrafts = LocalReturnRightsEntryDrafts()
    val pricePolicyDrafts = LocalPricePolicyEntryDrafts()
    val catalogReleaseDrafts = LocalCatalogReleaseEntryDrafts()
    val serialRegistrationDrafts = LocalSerialRegistrationEntryDrafts()
    val state: StateFlow<EntryPresentation> = resources.value.asStateFlow()
    val scopeClosed: Boolean get() = entryScope.closed
    fun change(transform: (EntryPresentation) -> EntryPresentation) {
        if (!entryScope.closed) resources.value.update(transform)
    }
    fun cashierRegister(runtime: UkkeraRuntime, workflowController: LocalWorkflowController): LocalCashierRegisterController {
        cashierRegisterController?.takeIf { it.workflowController === workflowController }?.let { return it }
        cashierRegisterController?.close()
        val continuation = cashierRegisterContinuation
        cashierRegisterContinuation = null
        return LocalCashierRegisterController(runtime, workflowController, viewModelScope, continuation = continuation).also {
            cashierRegisterController = it
        }
    }
    fun catalogController(): LocalWorkflowController? = localController

    fun localWorkflows(runtime: UkkeraRuntime, token: NavigationToken,
        attachmentKey: LocalSessionAttachmentKey? = runtime.presentation.value.localAttachment): LocalWorkflowController? {
        if (entryScope.closed) return null
        val session = runtime.localSessionFor(token) ?: return null
        register(runtime.rootScope)
        localController?.let { return it }
        if (!runtime.ownsLocalAttachment(session, token, attachmentKey)) return null
        return LocalWorkflowController(runtime, session, token, viewModelScope, workflowContinuation,
            employeeAccessDenied = { denyLocalConfigurationAccess(it) }).also {
            localController = it; workflowContinuation = null
        }
    }
    fun localAdministration(runtime: UkkeraRuntime, token: NavigationToken,
        attachmentKey: LocalSessionAttachmentKey? = runtime.presentation.value.localAttachment): LocalAdministrationController? {
        if (entryScope.closed) return null
        val session = runtime.localSessionFor(token) ?: return null
        register(runtime.rootScope)
        administrationController?.let { return it }
        if (!runtime.ownsLocalAttachment(session, token, attachmentKey)) return null
        return LocalAdministrationController(runtime, session, token, viewModelScope, administrationContinuation).also {
            administrationController = it; administrationContinuation = null
        }
    }
    fun setupClosure(runtime: UkkeraRuntime, token: NavigationToken,
        attachmentKey: LocalSessionAttachmentKey? = runtime.presentation.value.localAttachment): LocalSetupClosureController? {
        if (entryScope.closed) return null
        val session = runtime.localSessionFor(token) ?: return null
        register(runtime.rootScope)
        setupClosureController?.let { return it }
        if (!runtime.ownsLocalAttachment(session, token, attachmentKey)) return null
        return LocalSetupClosureController(runtime, session, token, viewModelScope).also {
            setupClosureController = it
        }
    }
    private fun register(owner: UiRootScope) {
        if (localOwner === owner) return
        localOwner?.unregister(this)
        localOwner = owner
        owner.register(this)
    }
    fun retireLocalAttachments(retainGeneral: Boolean = true) {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { publicationWorkHost.cancelAll() }
        cleanup.attempt {
            cashierRegisterController?.let { cashierRegisterContinuation = it.retireForAttachment() }
            cashierRegisterController = null
        }
        cleanup.attempt { localController?.let { workflowContinuation = it.retireForAttachment() }; localController = null }
        cleanup.attempt {
            administrationController?.let { administrationContinuation = it.retireForAttachment() }
            administrationController = null
        }
        cleanup.attempt { setupClosureController?.close(); setupClosureController = null }
        if (retainGeneral) {
            cleanup.attempt { companyCatalogDrafts.retireAttachment() }
            cleanup.attempt { foodConfigurationDrafts.retireAttachment() }
            cleanup.attempt { returnRightsDrafts.retireAttachment() }
            cleanup.attempt { pricePolicyDrafts.retireAttachment() }
            cleanup.attempt { catalogReleaseDrafts.retireAttachment() }
            cleanup.attempt { serialRegistrationDrafts.retireAttachment() }
        } else {
            // Route and actual workflow must both be ordinary cashier contexts. A retained
            // Orders entry can otherwise still contain food/report/return editor material.
            workflowContinuation = workflowContinuation?.cashierPolicyContinuation()
            if (workflowContinuation == null) cashierRegisterContinuation = null
            administrationContinuation = null
            cleanup.attempt { clearLocalConfigurationDrafts() }
            resources.value.update { EntryPresentation() }
        }
        if (cleanup.failed) {
            // Failed cleanup cannot publish a continuation to any successor attachment.
            workflowContinuation = null
            cashierRegisterContinuation = null
            administrationContinuation = null
            cleanup.attempt { clearLocalConfigurationDrafts() }
            resources.value.update { EntryPresentation() }
        }
        cleanup.throwIfFailed()
    }
    fun clearLocalConfigurationDrafts() {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { companyCatalogDrafts.clear() }
        cleanup.attempt { foodConfigurationDrafts.clear() }
        cleanup.attempt { returnRightsDrafts.clear() }
        cleanup.attempt { pricePolicyDrafts.clear() }
        cleanup.attempt { catalogReleaseDrafts.clear() }
        cleanup.attempt { serialRegistrationDrafts.clear() }
        cleanup.throwIfFailed()
    }
    fun denyLocalConfigurationAccess(controller: LocalWorkflowController): Boolean {
        // A retired callback must never clear the replacement controller's holders.
        if (localController !== controller) return false
        publicationWorkHost.cancelAll()
        try { companyCatalogDrafts.clear(denied = true) }
        finally {
            try { foodConfigurationDrafts.clear(denied = true) }
            finally {
                try { returnRightsDrafts.clear(denied = true) }
                finally {
                    try { pricePolicyDrafts.clear(denied = true) }
                    finally {
                        try { catalogReleaseDrafts.clear(denied = true) }
                        finally { serialRegistrationDrafts.clear(denied = true) }
                    }
                }
            }
        }
        return true
    }
    /** Pauses background polling & physical terminal bindings when an entry stays in a stack (tab switch/push). */
    fun pauseLocalEntry() {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { localController?.pauseForBackground() }
        cleanup.attempt { administrationController?.pauseForBackground() }
        cleanup.throwIfFailed()
    }
    /** Resumes a background-paused workflow/administration controller without clearing drafts, forms, or loaded pages. */
    fun resumePausedLocalEntry(token: NavigationToken? = null) {
        localController?.let { controller ->
            val st = controller.state.value
            controller.activate(
                workflow = st.workflow,
                reference = st.reference,
                food = if (st.workflow == LocalWorkflow.FOOD || st.workflow == LocalWorkflow.KITCHEN) st.foodQuery else null,
            )
        }
        administrationController?.resumeFromBackground(token)
    }
    /** Calmly reloads live data for the active screen without rotating the session attachment. */
    fun refreshActive(token: NavigationToken) {
        localController?.let { controller ->
            val st = controller.state.value
            if (!st.attachmentReviewRequired && !st.working && st.form == null && !st.formFrozen) {
                controller.refresh(token)
            }
        }
        administrationController?.let { controller ->
            val st = controller.state.value
            if (!st.working && !st.passwordEntryOpen && !st.creationOwnsInput) {
                controller.refresh(token)
            }
        }
        setupClosureController?.let { controller ->
            if (!controller.state.value.busy) {
                controller.refresh(token)
            }
        }
    }
    /** Called synchronously by the sole navigator on destructive departure (pop/root/exit). */
    fun clearLocalEntry() {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { publicationWorkHost.cancelAll() }
        cleanup.attempt { cashierRegisterController?.close(); cashierRegisterController = null }
        cleanup.attempt { localController?.close(); localController = null }
        cleanup.attempt { administrationController?.close(); administrationController = null }
        cleanup.attempt { setupClosureController?.close(); setupClosureController = null }
        workflowContinuation = null
        cashierRegisterContinuation = null
        administrationContinuation = null
        cleanup.attempt { clearLocalConfigurationDrafts() }
        resources.value.update { EntryPresentation() }
        cleanup.throwIfFailed()
    }
    /** Final negative-only disposal remains retryable after Nav3 removes the entry store. */
    fun closeResources() {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { clearLocalEntry() }
        cleanup.attempt { entryScope.close() }
        if (!cleanup.failed) {
            localOwner?.unregister(this)
            localOwner = null
        }
        cleanup.throwIfFailed()
    }
    override fun onCleared() { closeResources() }
}

private val ROOT_SCOPE = named("pos-client-root")
private val ENTRY_SCOPE = named("pos-navigation-entry")
private fun clientModule() = module {
    scope(ROOT_SCOPE) {
        factory { (entryId: Long) ->
            val child = getKoin().createScope("$id/entry/$entryId", ENTRY_SCOPE)
            child.linkTo(this)
            EntryViewModel(entryId, child.get(), child)
        }
    }
    scope(ENTRY_SCOPE) { scoped { EntryState() } }
}
