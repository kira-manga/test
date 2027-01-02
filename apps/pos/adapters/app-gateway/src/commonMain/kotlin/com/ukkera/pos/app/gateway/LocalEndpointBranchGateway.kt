package com.ukkera.pos.app.gateway

import com.ukkera.pos.database.LocalMasterEmployeeCreationClient
import com.ukkera.pos.diagnostics.PosDiag

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalClientCleanupStatus
import com.ukkera.pos.app.LocalAdministrationUiGateway
import com.ukkera.pos.app.LocalCompanyCatalogGateway
import com.ukkera.pos.app.UnavailableLocalAdministration
import com.ukkera.pos.app.UnavailableLocalCompanyCatalog
import com.ukkera.pos.app.LocalFoodUiQuery
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionEndResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.LocalSessionAttachmentKey
import com.ukkera.pos.app.LocalSessionDraftEpochs
import com.ukkera.pos.app.LocalSessionUiHints
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.UnavailableLocalWorkflows
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.LocalRetailPhysicalGateway
import com.ukkera.pos.app.LocalRetailPhysicalDenial
import com.ukkera.pos.app.LocalSetupClosureUiGateway
import com.ukkera.pos.app.UnavailableLocalSetupClosure
import com.ukkera.pos.app.LocalRetailPhysicalLifetime
import com.ukkera.pos.app.UnavailableLocalRetailPhysical
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInFailure
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.LocalMasterAdministrationClient
import com.ukkera.pos.database.LocalMasterEndpoint
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LocalMasterRpcReadStage
import com.ukkera.pos.database.reportLocalMasterRpcReadFailure
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalAuthenticationDenial
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalAuthenticationService
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Real configured display metadata, or explicitly labeled IDs supplied by the root; not grants. */
public class LocalBranchDisplayLabels(
    public val scope: BranchScope,
    public val companyName: String,
    public val branchName: String,
    public val branchCurrency: Currency = Currency.EGP,
) {
    public constructor(scope: BranchScope, companyName: String, branchName: String) :
        this(scope, companyName, branchName, Currency.EGP)
    init { require(companyName.length in 1..160 && branchName.length in 1..160) }
}

/**
 * The root binds one ACTUAL appointed-master client/incarnation to one current authenticated peer.
 * Publish null before maintenance, then a NEW instance after a qualified new incarnation. Never
 * construct this from a login body, guessed device/connection UUID or UI "hosting enabled" flag.
 * The lifetime closure must check the captured host status AND the same physical peer lifetime.
 * A client interface or health flow does not establish those facts or confer enrollment capability.
 */
public class LocalMasterClientConnection(
    public val endpoint: LocalMasterClient,
    public val peer: LocalAuthenticatedPeer,
    public val serviceIncarnationId: DomainId,
    public val installed: LocalWorkflowInstallation,
    override public val labels: LocalBranchDisplayLabels,
    public val retailPhysicalBinding: LocalRetailPhysicalBinding?,
    public val administrationClient: LocalMasterAdministrationClient?,
    public val companyPublications: LocalCompanyBusinessPublications?,
    /** Native-owner installation identity only; absence keeps setup closure explicitly unavailable. */
    public val installationId: DomainId? = null,
    /** Native receipt identity DATA only; the master rechecks it inside every checkpoint write. */
    public val setupOriginalBinding: com.ukkera.pos.catalog.store.setup.LocalSetupOriginalBindingV1? = null,
    /** Optional OS-custodied owner signing credentials for transparent commercial auto-publish. */
    public val companyAutoApproveCredentials: (() -> Pair<String, CharArray>?)? = null,
    private val currentLifetime: () -> Boolean,
) : LocalAuthenticationClientConnection {
    /** Older roots do not acquire company authority by adding an employee UI property. */
    public constructor(endpoint: LocalMasterClient, peer: LocalAuthenticatedPeer, serviceIncarnationId: DomainId,
        installed: LocalWorkflowInstallation, labels: LocalBranchDisplayLabels, retailPhysicalBinding: LocalRetailPhysicalBinding?,
        administrationClient: LocalMasterAdministrationClient?, currentLifetime: () -> Boolean) :
        this(endpoint, peer, serviceIncarnationId, installed, labels, retailPhysicalBinding, administrationClient, null, null, null, null, currentLifetime)
    /** Explicit absent administration for an older root; an interface cast never installs it. */
    public constructor(endpoint: LocalMasterClient, peer: LocalAuthenticatedPeer, serviceIncarnationId: DomainId,
        installed: LocalWorkflowInstallation, labels: LocalBranchDisplayLabels, retailPhysicalBinding: LocalRetailPhysicalBinding?,
        currentLifetime: () -> Boolean) : this(endpoint, peer, serviceIncarnationId, installed, labels, retailPhysicalBinding, null, null, null, null, null, currentLifetime)
    /** Preserve the old constructor/trailing-lambda form; absent native binding stays unavailable. */
    public constructor(endpoint: LocalMasterClient, peer: LocalAuthenticatedPeer, serviceIncarnationId: DomainId,
        installed: LocalWorkflowInstallation, labels: LocalBranchDisplayLabels, currentLifetime: () -> Boolean) :
        this(endpoint, peer, serviceIncarnationId, installed, labels, null, null, null, null, null, null, currentLifetime)

    init {
        require(setupOriginalBinding == null || setupOriginalBinding.installationId == installationId)
        require(labels.scope == peer.scope)
        require(retailPhysicalBinding == null || retailPhysicalBinding.endpoint === endpoint)
        require(administrationClient == null || administrationClient === endpoint)
        require(companyPublications == null || companyPublications.trust.company ==
            CompanyScope(peer.scope.organizationId, peer.scope.companyId))
    }
    override public val authentication: LocalAuthenticationService get() = endpoint
    override public val connectionId: DomainId get() = peer.connectionId
    override public val identity: LocalClientDeviceIdentity = LocalClientDeviceIdentity(peer.scope, peer.deviceId)
    override public val credentialBinding: LocalClientAuthenticationBinding =
        LocalClientAuthenticationBinding.MasterServiceIncarnation(serviceIncarnationId)

    override public fun isCurrent(): Boolean = try {
        endpoint.health.value == LocalMasterEndpointHealth.ACTIVE && peer.isCurrent() && currentLifetime()
    } catch (_: Exception) { false }
    override fun toString(): String = "LocalMasterClientConnection([REDACTED])"
}

/**
 * Root-owned already-open journals only. The root retains/releases their file locks independently
 * of a UI session, and must return the exact actor/device/scope journal without creating a missing
 * one. A failed lookup is unavailable, not permission to initialize empty pending evidence.
 */
public fun interface LocalClientIntentJournalSource {
    public suspend fun current(owner: LocalClientIdentity): LocalClientIntentJournal?
}

/**
 * Optional genuine native actor-custody acquisition after interactive authentication. The native
 * owner captures its actual original Client and an already explicit enrollment/reopen/recovery
 * selection, rechecks actual Master Current and qualifies the actor journal. Caller fields and a
 * missing file never authorize enrollment. The borrowed credential must not be retained; current
 * still selects only the same already-open journal, without initialization or history fallback.
 */
public interface LocalAuthenticatedClientIntentJournalSource : LocalClientIntentJournalSource {
    public suspend fun acquireAuthenticated(owner: LocalClientIdentity, credentials: LocalGatewayCredentials): LocalClientIntentJournal?
}

/**
 * Client of actual master authentication, not a session/principal simulator. The full constructor
 * installs real business composition; directoryOnly fixes one supported business profile
 * and authenticationOnly explicitly installs none.
 * Sign-in/refresh replies are persisted by a bounded client-owned worker even when Compose stops
 * waiting. Durable intent precedes dispatch; an unknown refresh is NEVER retried. On process
 * restart retained tokens provide revocation only: this adapter has no restore-from-token API.
 * Root owns the supplied journals/connections. close() never stops or opens a master store.
 */
public class LocalEndpointBranchGateway private constructor(
    private val connections: StateFlow<LocalAuthenticationClientConnection?>,
    private val credentials: LocalClientCredentialJournal,
    private val intents: LocalClientIntentJournalSource?,
    private val composition: Composition,
    dispatcher: CoroutineDispatcher,
    private val directoryProfile: LocalMasterRpcWorkflowProfile? = null,
    /** Separately composed remote creation on the same retained original Client, if any. */
    private val remoteCreation: LocalMasterEmployeeCreationClient? = null,
    /** Live remote creation flow updated on in-place transport recovery for the same pinned Master. */
    private val remoteCreationFlow: StateFlow<LocalMasterEmployeeCreationClient?>? = null,
    /** True while the owning paired LAN Client is recovering its socket within the bounded grace window. */
    private val reconnectingFlow: StateFlow<Boolean>? = null,
    /** Stable attachment correlation bound to the owning SharedLocalSetupLanClient lifetime. */
    private val stableRemoteBinding: LocalClientAuthenticationBinding.RemoteOriginalAttachment? = null,
    /** Optional non-blocking hook invoked when a rebindable remote transport drop is first observed. */
    private val onTransportDropDetected: (() -> Unit)? = null,
) : BranchUiGateway {
    /** Existing roots retain their full endpoint/registry and exact actor intent-journal requirement. */
    public constructor(connections: StateFlow<LocalMasterClientConnection?>, credentials: LocalClientCredentialJournal,
        intents: LocalClientIntentJournalSource, dispatcher: CoroutineDispatcher = Dispatchers.Default) :
        this(connections, credentials, intents, Composition.FULL_BUSINESS, dispatcher)

    private enum class Composition { FULL_BUSINESS, DIRECTORY_ONLY, REMOTE_BUSINESS, AUTHENTICATION_ONLY }

    private class BusinessAttachment(val endpoint: LocalMasterClient, val installed: LocalWorkflowInstallation,
        val journal: LocalClientIntentJournal, val fullConnection: LocalMasterClientConnection? = null,
        val remotePhysical: LocalRemoteRetailPhysicalActor? = null,
        val remotePhysicalInstallation: LocalWorkflowInstallation? = null)

    private val closed = MutableStateFlow(false)
    private val signingIn = MutableStateFlow(false)
    private val active = MutableStateFlow<EndpointSession?>(null)
    private val reconnectStartedMark = MutableStateFlow<kotlin.time.TimeMark?>(null)
    private val isRebindableRemote: Boolean = reconnectingFlow != null && stableRemoteBinding != null
    @kotlin.concurrent.Volatile
    private var rebindingInProgress: Boolean = false
    @kotlin.concurrent.Volatile
    private var reconnectGraceAborted: Boolean = false
    internal fun activeBranchSession(): BranchUiSession? = active.value?.takeIf { it.isCurrent() }
    internal fun activeCashConfigureSession(): BranchUiSession? = active.value?.takeIf {
        it.isCurrent() && it.hasCashConfigureHint && AppArea.DRAWER in it.display.allowedAreas
    }
    private fun currentRemoteCreation(): LocalMasterEmployeeCreationClient? = remoteCreationFlow?.value ?: remoteCreation
    private fun effectiveCredentialBinding(connection: LocalAuthenticationClientConnection): LocalClientAuthenticationBinding =
        stableRemoteBinding?.takeIf { connection.credentialBinding is LocalClientAuthenticationBinding.RemoteOriginalAttachment }
            ?: connection.credentialBinding

    internal fun markTransportReconnecting(reconnecting: Boolean) {
        if (reconnecting) {
            reconnectGraceAborted = false
            if (reconnectStartedMark.value == null) {
                reconnectStartedMark.compareAndSet(null, kotlin.time.TimeSource.Monotonic.markNow())
            }
        } else {
            reconnectStartedMark.value = null
        }
    }

    internal fun abortTransportReconnectGrace() {
        reconnectGraceAborted = true
        reconnectStartedMark.value = null
    }

    internal fun isInReconnectGrace(): Boolean {
        if (closed.value || !isRebindableRemote || reconnectGraceAborted) return false
        if (rebindingInProgress) return true
        val started = reconnectStartedMark.value ?: return false
        return started.elapsedNow().inWholeMilliseconds < transportReconnectGraceMillis
    }

    private fun isWithinReconnectGrace(): Boolean {
        if (closed.value || reconnectGraceAborted) return false
        if (rebindingInProgress) return true
        val started = reconnectStartedMark.value
        if (started != null) {
            return started.elapsedNow().inWholeMilliseconds < transportReconnectGraceMillis
        }
        if (reconnectingFlow?.value != true) return false
        val now = kotlin.time.TimeSource.Monotonic.markNow()
        reconnectStartedMark.compareAndSet(null, now)
        val effective = reconnectStartedMark.value ?: now
        return effective.elapsedNow().inWholeMilliseconds < transportReconnectGraceMillis
    }

    /**
     * Synchronously stamps [reconnectStartedMark] on the very first observed transport drop for a
     * rebindable remote LAN session — even before SetupLanAttachmentCoordinator's 1s monitor flips
     * [reconnectingFlow] to true — closing the P0-1 soft-reconnect race while keeping all
     * fail-closed invariants intact (zero offline authority, Denied/StorageUncertain/aborted/15s
     * expiry end the session immediately).
     */
    private fun enterOrCheckReconnectGrace(session: EndpointSession): Boolean {
        if (closed.value || !isRebindableRemote || reconnectGraceAborted) return false
        if (active.value !== session || session.lifecycle.value != LocalSessionLifecycle.ACTIVE) return false
        if (physicalDrains.value != 0 || failedPhysicalDenials.value.isNotEmpty()) return false
        if (rebindingInProgress) return true
        val now = kotlin.time.TimeSource.Monotonic.markNow()
        val started = reconnectStartedMark.value ?: run {
            if (reconnectStartedMark.compareAndSet(null, now)) {
                PosDiag.info("gateway.branch", "sync_transport_reconnect_grace_entered")
                onTransportDropDetected?.let { callback ->
                    work.launch { runCatching { callback() } }
                }
            }
            reconnectStartedMark.value ?: now
        }
        return started.elapsedNow().inWholeMilliseconds < transportReconnectGraceMillis
    }

    /**
     * Atomically rebinds an active remote session onto a freshly connected transport for the exact
     * same pinned Master, device identity, and credential/intent journals, then immediately checks
     * `session.current()` against Master so any revocation or policy update takes effect at once.
     */
    internal suspend fun rebindRemoteConnection(
        newConnection: LocalAuthenticationClientConnection,
        onPublishLive: () -> Unit,
        onComplete: () -> Unit,
    ) {
        if (closed.value) {
            onComplete()
            return
        }
        val sessionToVerify: EndpointSession? = credentials.requests.withLock {
            if (closed.value) {
                onComplete()
                return@withLock null
            }
            rebindingInProgress = true
            try {
                onPublishLive()
                val session = active.value ?: return@withLock null
                if (session.lifecycle.value != LocalSessionLifecycle.ACTIVE) return@withLock null
                if (!session.rebindToLiveConnection(newConnection)) {
                    session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                    return@withLock null
                }
                session
            } finally {
                onComplete()
                reconnectStartedMark.value = null
                reconnectGraceAborted = false
                rebindingInProgress = false
            }
        }
        sessionToVerify?.current()
    }
    // Retain failed original denials after the interactive session pointer is removed.
    // Only a successful negative drain may release a session's attachment.
    private val physicalLifetimes = LocalRetailPhysicalLifetime()
    private val failedPhysicalDenials = MutableStateFlow<Set<EndpointSession>>(emptySet())
    // One successful caller cannot admit a successor while an overlapping exact
    // denial can still fail. This fences this client only, not other Master users.
    private val physicalDrains = MutableStateFlow(0)
    private val workJob = SupervisorJob()
    private val work = CoroutineScope(workJob + dispatcher)
    private val worker = SingleFlightOwnedWorker(work, closed, "gateway.branch", maxConcurrent = 16)
    private val configuredState = MutableStateFlow(true)
    private fun syncConfiguredState() {
        configuredState.value = !closed.value && physicalDrains.value == 0 && failedPhysicalDenials.value.isEmpty()
    }
    override public val configured: Boolean get() = !closed.value && physicalDrains.value == 0 && failedPhysicalDenials.value.isEmpty()
    override public val configuredFlow: StateFlow<Boolean> = configuredState.asStateFlow()
    override public val signInSecretMaxLength: Int get() = when (composition) {
        Composition.FULL_BUSINESS -> 256
        Composition.DIRECTORY_ONLY, Composition.REMOTE_BUSINESS, Composition.AUTHENTICATION_ONLY -> 1024
    }

    init {
        require((composition == Composition.DIRECTORY_ONLY) == (directoryProfile != null))
        reconnectingFlow?.let { flow ->
            work.launch {
                flow.collect { reconnecting ->
                    markTransportReconnecting(reconnecting)
                }
            }
        }
        work.launch {
            connections.collectLatest { connection ->
                active.value?.let { session ->
                    if (!session.bindingCurrent() && !enterOrCheckReconnectGrace(session)) {
                        session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                    }
                }
                val endpoint = when (connection) {
                    is LocalMasterClientConnection -> connection.endpoint
                    is LocalDirectoryClientConnection -> connection.endpoint
                    is LocalRemoteBusinessClientConnection -> connection.endpoint
                    else -> null
                }
                endpoint?.health?.collect { health ->
                    if (health != LocalMasterEndpointHealth.ACTIVE) {
                        active.value?.takeIf { it.connection === connection }?.let { session ->
                            if (!enterOrCheckReconnectGrace(session)) {
                                session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                            }
                        }
                    }
                }
            }
        }
        // No network/credential renewal here. This bounds local privacy exposure when a peer's
        // synchronous lifetime expires without a flow emission. UI current polling is separate.
        work.launch { while (true) {
            delay(1_000)
            active.value?.let { session ->
                if (!session.bindingCurrent() && !enterOrCheckReconnectGrace(session)) {
                    session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                }
            }
        } }
    }

    override public suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> = signIn(account, secret, false)

    override public suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> =
        com.ukkera.pos.diagnostics.PosActionTrace.trace("SIGN_IN", detail = composition.name) {
            if (!signingIn.compareAndSet(false, true)) {
                secret.fill('\u0000')
                return@trace SignInResult.Rejected(SignInFailure.RETRY_LATER)
            }
            var owned: CharArray? = null
            try {
                if (secret.size !in 4..signInSecretMaxLength) return@trace SignInResult.Rejected(SignInFailure.DENIED)
                val password = secret.copyOf().also { owned = it }
                val result = ownedWork(
                    unavailable = { SignInResult.Rejected(SignInFailure.UNAVAILABLE) },
                    dispose = { result: SignInResult<BranchUiSession> -> if (result is SignInResult.Authenticated) result.session.close() },
                    finished = { password.fill('\u0000'); signingIn.value = false },
                ) {
                    val authResult = credentials.requests.withLock { signInOwned(account, password, explicitDeviceMove) }
                    password.fill('\u0000')
                    if (authResult is SignInResult.Authenticated) {
                        (authResult.session as? EndpointSession)?.let { reconcilePendingCashCustodiansBeforeSignInReturn(it) }
                    }
                    authResult
                }
                // The owned worker's result may have waited for this caller's dispatcher after its
                // connection/session retired. Close only the local capability; durable cleanup stays.
                if (result is SignInResult.Authenticated && !result.session.isCurrent()) {
                    reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_SESSION_AUTHORITY_UNAVAILABLE, IllegalStateException())
                    result.session.close()
                    return@trace SignInResult.Rejected(SignInFailure.UNAVAILABLE)
                }
                result
            } finally {
                secret.fill('\u0000')
                // The worker owns its copy until its completion, NOT until this caller stops waiting.
                if (owned == null) signingIn.value = false
            }
        }

    private suspend fun signInOwned(account: String, password: CharArray, explicitMove: Boolean): SignInResult<BranchUiSession> {
        val rejected: (SignInFailure) -> SignInResult<BranchUiSession> = {
            // Opt-in diagnostics expose static failure locations only, never credentials,
            // account identifiers or policy contents. Failure/result semantics are unchanged.
            if (it == SignInFailure.UNAVAILABLE || it == SignInFailure.AUTHENTICATION_UNRESOLVED)
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_SESSION_AUTHORITY_UNAVAILABLE, IllegalStateException())
            PosDiag.warn("gateway.auth", "sign_in_rejected", fields = mapOf("failure" to it.name))
            SignInResult.Rejected(it)
        }
        val login = try { LocalLoginIdentifier(account) } catch (_: IllegalArgumentException) { return rejected(SignInFailure.DENIED) }
        if (!configured) return rejected(SignInFailure.UNAVAILABLE)
        if (active.value != null) return rejected(SignInFailure.RETRY_LATER)
        val connection = currentConnection() ?: return rejected(SignInFailure.UNAVAILABLE)
        return snapshot { before ->
            if (before.attempts.size + before.sessions.size >= MAX_CLIENT_AUTH_RECORDS) return@snapshot rejected(SignInFailure.RETRY_LATER)
            if (!explicitMove && (before.attempts.any { it.login == login } || before.sessions.any {
                    it.login == login && it.phase == StoredSessionPhaseV1.REFRESH_PENDING }))
                return@snapshot rejected(SignInFailure.AUTHENTICATION_UNRESOLVED)
            val attempt = StoredLoginAttemptV1(DomainId.random(), login, effectiveCredentialBinding(connection), explicitMove)
            val pending = before.next(attempts = before.attempts + attempt)
            if (!durable(before, pending)) return@snapshot rejected(SignInFailure.STORAGE_UNCERTAIN)
            if (!connectionCurrent(connection)) return@snapshot rejected(SignInFailure.AUTHENTICATION_UNRESOLVED)
            when (val result = connection.authentication.signIn(connection.connectionId, login, password, explicitMove)) {
                is LocalAuthenticationResult.Denied -> {
                    val completed = pending.next(attempts = pending.attempts.filterNot { it.id == attempt.id })
                    if (!durable(pending, completed)) rejected(SignInFailure.STORAGE_UNCERTAIN)
                    else rejected(when (result.reason) {
                        LocalAuthenticationDenial.AUTHENTICATION_REFUSED -> SignInFailure.DENIED
                        LocalAuthenticationDenial.THROTTLED, LocalAuthenticationDenial.SERVICE_BUSY -> SignInFailure.RETRY_LATER
                        LocalAuthenticationDenial.EXPLICIT_DEVICE_MOVE_REQUIRED -> SignInFailure.DEVICE_MOVE_REQUIRED
                        LocalAuthenticationDenial.SESSION_LIMIT -> SignInFailure.SESSION_LIMIT
                    })
                }
                LocalAuthenticationResult.Unavailable -> rejected(SignInFailure.AUTHENTICATION_UNRESOLVED)
                LocalAuthenticationResult.StorageUncertain -> rejected(SignInFailure.STORAGE_UNCERTAIN)
                is LocalAuthenticationResult.Authenticated -> {
                    val tokens = result.tokens
                    var retained: StoredClientSessionV1? = null
                    var unclaimed: EndpointSession? = null
                    try {
                        if (!matches(tokens.view, connection, login)) return@snapshot rejected(SignInFailure.AUTHENTICATION_UNRESOLVED)
                        val row = StoredClientSessionV1.capture(DomainId.random(), effectiveCredentialBinding(connection), tokens).also { retained = it }
                        row.validate(credentials.owner)
                        // A successful move fences prior refreshes for the SAME actor. It cannot
                        // prove that an older queued PASSWORD login has reached server capture;
                        // such unknown login attempts remain unresolved, even after this success.
                        val completed = pending.next(attempts = pending.attempts.filterNot { it.id == attempt.id },
                            sessions = pending.sessions.filterNot { explicitMove && it.identity == row.identity } + row)
                        val persisted = withContext(NonCancellable) { durable(pending, completed) }
                        if (!persisted) return@snapshot rejected(SignInFailure.STORAGE_UNCERTAIN)
                        currentCoroutineContext().ensureActive()
                        if (!connectionCurrent(connection)) return@snapshot rejected(SignInFailure.UNAVAILABLE)
                        val verifiedView = if (composition == Composition.REMOTE_BUSINESS) {
                            // REMOTE_BUSINESS performs a post-attachment Current confirmation below after
                            // acquiring the actor journal; skip the redundant pre-attachment LAN round-trip.
                            tokens.view
                        } else {
                            val verified = currentView(connection, tokens.access)
                            if (verified !is LocalSessionViewResult.Current || !sameSession(row, verified.view))
                                return@snapshot rejected(SignInFailure.UNAVAILABLE)
                            verified.view
                        }
                        val business = if (composition == Composition.AUTHENTICATION_ONLY) null else
                            businessAttachment(connection, row.identity, tokens.access) ?: return@snapshot rejected(SignInFailure.UNAVAILABLE)
                        val finalView = if (composition == Composition.DIRECTORY_ONLY || composition == Composition.REMOTE_BUSINESS) {
                            // Native acquisition may suspend. Do not publish its preceding Current
                            // or stale policy projection as a newly acquired interactive attachment.
                            val confirmed = currentView(connection, tokens.access)
                            if (confirmed !is LocalSessionViewResult.Current || !sameSession(row, confirmed.view))
                                return@snapshot rejected(SignInFailure.UNAVAILABLE)
                            confirmed.view
                        } else verifiedView
                        if (!connectionCurrent(connection)) return@snapshot rejected(SignInFailure.UNAVAILABLE)
                        val display = display(finalView, connection.labels, business?.fullConnection?.administrationClient != null,
                            workspaceMode = workspaceMode(business), creationAvailable = creationComposed(connection, business))
                        // Master-confirmed authentication does not require an operational grant.
                        // An empty projection uses the session-only UI; every protected operation
                        // still requires the master's current authorization, including recovery.
                        val session = EndpointSession(connection, row.localId, row.identity, row.login, finalView.policy, display, business, finalView)
                        unclaimed = session
                        if (!active.compareAndSet(null, session)) return@snapshot rejected(SignInFailure.RETRY_LATER)
                        reconnectGraceAborted = false
                        reconnectStartedMark.value = null
                        currentCoroutineContext().ensureActive()
                        if (!session.bindingCurrent()) return@snapshot rejected(SignInFailure.UNAVAILABLE)
                        unclaimed = null
                        SignInResult.Authenticated(session)
                    } finally {
                        // A failed original denial must not strand credential buffers.
                        try { unclaimed?.close() }
                        finally { try { retained?.destroy() } finally { tokens.destroy() } }
                    }
                }
            }
        }
    }

    private suspend fun reconcilePendingCashCustodiansBeforeSignInReturn(session: EndpointSession) {
        val signedInBranchId = session.display.branchId ?: return
        if (composition !in setOf(Composition.FULL_BUSINESS, Composition.REMOTE_BUSINESS)) return
        if (AppArea.DRAWER !in session.display.allowedAreas) return
        if (!session.hasCashConfigureHint) return
        if (!session.isCurrent()) return
        if (PendingCashCustodianQueue.hasPending(session.display.companyId, signedInBranchId)) {
            val reconcileJob = work.launch {
                try {
                    reconcilePendingCashCustodians(session, ensureDefaultDrawer = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("gateway.branch", "post_signin_custodian_reconcile_failed", error = failure)
                }
            }
            val finished = withTimeoutOrNull(POST_SIGNIN_CUSTODIAN_RECONCILE_TIMEOUT_MILLIS) {
                reconcileJob.join()
                true
            }
            if (finished == null) {
                PosDiag.warn("gateway.branch", "post_signin_custodian_reconcile_timeout_continuing_in_background")
            }
        }
        // Best-effort, non-blocking, single-flight reconciliation for enabled branch employees whose
        // in-memory queue entry was lost across a Master restart (W19-LT-04).
        if (composition == Composition.FULL_BUSINESS &&
            AppArea.PEOPLE in session.display.allowedAreas &&
            session.administration.configured &&
            session.isCurrent()
        ) {
            work.launch {
                try {
                    reconcileMissingBranchCashCustodians(session)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("gateway.branch", "post_signin_branch_custodian_sweep_failed", error = failure)
                }
            }
        }
    }

    private suspend fun businessAttachment(connection: LocalAuthenticationClientConnection, owner: LocalClientIdentity,
        access: OpaqueCredential): BusinessAttachment? {
        val source = intents ?: return null
        if (!connectionCurrent(connection)) return null
        if (composition == Composition.REMOTE_BUSINESS && source !is LocalAuthenticatedClientIntentJournalSource) return null
        if (directoryProfile in setOf(LocalMasterRpcWorkflowProfile.WAREHOUSES, LocalMasterRpcWorkflowProfile.REPORTS,
                LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS, LocalMasterRpcWorkflowProfile.KITCHEN,
                LocalMasterRpcWorkflowProfile.FOOD_CHECKS, LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL,
                LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
                LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS,
                LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS, LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE,
                LocalMasterRpcWorkflowProfile.INVOICE_MATCHING) &&
            source !is LocalAuthenticatedClientIntentJournalSource)
            return null
        val acquired = if ((composition == Composition.DIRECTORY_ONLY || composition == Composition.REMOTE_BUSINESS) &&
            source is LocalAuthenticatedClientIntentJournalSource) {
            val borrowed = ownedCredential(connection, access)
            val journal = try { source.acquireAuthenticated(owner, borrowed) } finally { borrowed.bearer.destroy() }
            if (!connectionCurrent(connection) || journal == null || journal.owner != owner) return null
            journal
        } else null
        if (!connectionCurrent(connection)) return null
        val journal = source.current(owner) ?: return null
        if (!connectionCurrent(connection) || journal.owner != owner || acquired != null && journal !== acquired) return null
        return when (composition) {
            Composition.FULL_BUSINESS -> (connection as? LocalMasterClientConnection)?.let {
                BusinessAttachment(it.endpoint, it.installed, journal, it)
            }
            Composition.DIRECTORY_ONLY -> (connection as? LocalDirectoryClientConnection)?.takeIf { it.profile == directoryProfile }?.let {
                BusinessAttachment(it.endpoint, it.installed, journal)
            }
            Composition.REMOTE_BUSINESS -> (connection as? LocalRemoteBusinessClientConnection)?.let {
                // Native enrollment/reopen is retained by the credential root and consumes
                // only its SAME successful actor journal. A failed physical child does not
                // invent capability or erase otherwise valid nonphysical business custody.
                val attachMark = kotlin.time.TimeSource.Monotonic.markNow()
                val physical = it.retailPhysicalBinding?.attach(journal)
                if (it.retailPhysicalBinding != null) {
                    com.ukkera.pos.diagnostics.PosDiag.info(
                        component = "gateway.branch",
                        event = "remote_physical_attach_completed",
                        fields = mapOf(
                            "attached" to (physical != null).toString(),
                            "hasNative" to (physical?.native != null).toString(),
                            "durationMs" to attachMark.elapsedNow().inWholeMilliseconds.toString(),
                        ),
                    )
                }
                if (!connectionCurrent(connection)) return null
                BusinessAttachment(it.endpoint, it.installed, journal, remotePhysical = physical,
                    remotePhysicalInstallation = it.retailPhysicalBinding?.installed)
            }
            Composition.AUTHENTICATION_ONLY -> null
        }
    }

    private fun workspaceMode(business: BusinessAttachment?): LocalSessionWorkspaceMode = when {
        business == null -> LocalSessionWorkspaceMode.AUTHENTICATION_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.SUPPLIERS -> LocalSessionWorkspaceMode.SUPPLIER_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.WAREHOUSES -> LocalSessionWorkspaceMode.WAREHOUSE_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.REPORTS -> LocalSessionWorkspaceMode.REPORTS_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS -> LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.KITCHEN -> LocalSessionWorkspaceMode.KITCHEN_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.FOOD_CHECKS -> LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL -> LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS -> LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.RETAIL_ORDERS -> LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS -> LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS -> LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE -> LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY
        directoryProfile == LocalMasterRpcWorkflowProfile.INVOICE_MATCHING -> LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY
        else -> LocalSessionWorkspaceMode.POLICY_FILTERED
    }

    override public suspend fun cleanupStatus(): LocalClientCleanupStatus = ownedWork({ unavailableCleanup() }) {
        credentials.requests.withLock { snapshot { cleanup(it) } }
    }

    override public suspend fun retryCleanup(): LocalClientCleanupStatus = ownedWork({ unavailableCleanup() }) {
        credentials.requests.withLock {
            val ids = snapshot { it.sessions.filterNot { row -> active.value?.localId == row.localId }.map { it.localId } }
            for (id in ids) {
                if (closed.value) break
                revokeOwned(id)
            }
            snapshot { cleanup(it) }
        }
    }

    private fun cleanup(state: StoredClientCredentials): LocalClientCleanupStatus = LocalClientCleanupStatus(
        available = true,
        pendingRevocations = state.sessions.count { it.localId != active.value?.localId && !it.originalRevoked },
        authenticationUnresolved = state.attempts.isNotEmpty() || state.sessions.any { it.phase == StoredSessionPhaseV1.REFRESH_PENDING },
    )

    private suspend fun revokeOwned(localId: DomainId): LocalSessionEndResult = snapshot { before ->
        if (active.value?.localId == localId) return@snapshot LocalSessionEndResult.UNAVAILABLE
        val original = before.sessions.singleOrNull { it.localId == localId } ?: return@snapshot LocalSessionEndResult.REVOKED
        if (original.originalRevoked) return@snapshot LocalSessionEndResult.UNRESOLVED
        val connection = currentConnection() ?: return@snapshot LocalSessionEndResult.UNAVAILABLE
        val rotationUnknown = original.phase == StoredSessionPhaseV1.REFRESH_PENDING
        val row = if (rotationUnknown) original else original.phase(StoredSessionPhaseV1.REVOCATION_PENDING)
        val pending = before.next(sessions = before.sessions.map { if (it.localId == localId) row else it })
        if (!durable(before, pending)) return@snapshot LocalSessionEndResult.UNRESOLVED
        if (!connectionCurrent(connection)) return@snapshot LocalSessionEndResult.UNRESOLVED
        val credential = ownedCredential(connection, row.refresh)
        val reply = try { connection.authentication.logout(credential) } finally { credential.bearer.destroy() }
        if (reply != LocalSignOutResult.Revoked) return@snapshot LocalSessionEndResult.UNRESOLVED
        // Old-token Revoked is original-session-only. Never drop an unknown successor marker.
        val completed = pending.next(sessions = if (rotationUnknown)
            pending.sessions.map { if (it.localId == localId) it.phase(StoredSessionPhaseV1.REFRESH_PENDING, true) else it }
            else pending.sessions.filterNot { it.localId == localId })
        if (!withContext(NonCancellable) { durable(pending, completed) } || rotationUnknown) LocalSessionEndResult.UNRESOLVED
        else LocalSessionEndResult.REVOKED
    }

    /** The display and attachment are captured beside the checked credential, before delivery. */
    private class CheckedCredential(
        val lease: LocalWorkflowCredentialLease,
        val display: SessionDisplayContext,
        val attachment: LocalSessionAttachmentKey,
        val view: LocalSessionView,
    )

    private suspend fun acquire(session: EndpointSession, refreshRequestedFor: LocalSessionAttachmentKey? = null,
        allowRefresh: Boolean = true, expectedAttachment: LocalSessionAttachmentKey? = null,
        preferCachedView: Boolean = false, refreshRequestedForSessionId: DomainId? = null): CheckedCredential? =
        ownedWork(unavailable = {
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_CREDENTIAL_ADMISSION, null)
            null
        }, dispose = { value: CheckedCredential? -> value?.lease?.destroy() }) {
            credentials.requests.withLock {
                session.lastAcquireBusy.value = false
                var stage = LocalMasterRpcReadStage.CLIENT_CREDENTIAL_ATTACHMENT
                try {
                    if ((isWithinReconnectGrace() || (!session.bindingCurrent() && enterOrCheckReconnectGrace(session))) &&
                        active.value === session &&
                        session.lifecycle.value == LocalSessionLifecycle.ACTIVE &&
                        (expectedAttachment == null || session.attachmentKey == expectedAttachment)
                    ) {
                        session.lastAcquireBusy.value = true
                        return@withLock null
                    }
                    if (!session.bindingCurrent() && active.value === session && session.lifecycle.value == LocalSessionLifecycle.ACTIVE) {
                        session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                    }
                    if (!session.interactive() || expectedAttachment != null && !session.attachmentCurrent(expectedAttachment)) {
                        reportLocalMasterRpcReadFailure(stage, null)
                        return@withLock null
                    }
                    stage = LocalMasterRpcReadStage.CLIENT_CREDENTIAL_RECORD
                    val checked = snapshot { state ->
                        val row = state.sessions.singleOrNull { it.localId == session.localId }
                        if (row == null || row.identity != session.identity || row.phase != StoredSessionPhaseV1.RETAINED ||
                            row.binding != effectiveCredentialBinding(session.connection)) {
                            session.end(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED); return@snapshot null
                        }
                        // Concurrent explicit or silent refresh requests for one attachment/session coalesce.
                        // A queued request cannot rotate the successor merely by arriving later (LT-06).
                        val sessionAlreadyRotated = refreshRequestedForSessionId != null && row.sessionId != refreshRequestedForSessionId
                        val forceRefresh = refreshRequestedFor != null && refreshRequestedFor == session.attachmentKey && !sessionAlreadyRotated
                        val alreadyRefreshedSuccessor = sessionAlreadyRotated ||
                            (refreshRequestedFor != null && refreshRequestedFor != session.attachmentKey)
                        // Proactive rotation runs only on session.current() (expectedAttachment == null),
                        // never mid-call on an Attachment(key)-bound adapter where rotating the attachment
                        // would invalidate expectedAttachment and return null -> SESSION_ENDED.
                        val proactiveRefresh = expectedAttachment == null && !forceRefresh && allowRefresh &&
                            session.proactiveRefreshDue(row) && connectionCurrent(session.connection) && !isWithinReconnectGrace()
                        if ((preferCachedView || alreadyRefreshedSuccessor) && !forceRefresh && !proactiveRefresh) {
                            val cached = session.freshCachedView(row)
                            if (cached != null) {
                                return@snapshot lease(session, row, cached)
                            }
                        }
                        stage = LocalMasterRpcReadStage.CLIENT_CREDENTIAL_CURRENT
                        when (val view = if (forceRefresh || proactiveRefresh) LocalSessionViewResult.Denied else currentView(session.connection, row.access)) {
                            is LocalSessionViewResult.Current -> {
                                stage = LocalMasterRpcReadStage.CLIENT_CREDENTIAL_IDENTITY_POLICY
                                if (!sameSession(row, view.view) || !session.acceptPolicy(view.view.policy)) {
                                    reportLocalMasterRpcReadFailure(stage, null)
                                    session.end(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED); null
                                } else {
                                    session.recordConfirmedView(view.view)
                                    lease(session, row, view.view)
                                }
                            }
                            LocalSessionViewResult.Denied -> {
                                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_CREDENTIAL_DENIED, null)
                                stage = LocalMasterRpcReadStage.CLIENT_CREDENTIAL_REFRESH
                                if (allowRefresh) refreshOwned(session, state, row, proactive = proactiveRefresh)
                                else { session.end(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED); null }
                            }
                            LocalSessionViewResult.StorageUncertain -> {
                                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_CREDENTIAL_STORAGE, null)
                                session.end(LocalSessionLifecycle.STORAGE_UNCERTAIN); null
                            }
                            LocalSessionViewResult.Busy -> {
                                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_CREDENTIAL_BUSY, null)
                                // Transient busy contention must not terminate the employee's session or wipe drafts.
                                session.lastAcquireBusy.value = true
                                null
                            }
                            LocalSessionViewResult.Unavailable -> {
                                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_CREDENTIAL_UNAVAILABLE, null)
                                if (enterOrCheckReconnectGrace(session)) {
                                    session.lastAcquireBusy.value = true
                                } else {
                                    session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                                }
                                null
                            }
                        }
                    }
                    // A cached gateway is never upgraded implicitly. If its access check
                    // renewed credentials, only newly published adapters can use the result.
                    if (checked != null && expectedAttachment != null && checked.attachment != expectedAttachment) {
                        reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_CREDENTIAL_SUCCESSOR, null)
                        checked.lease.destroy()
                        null
                    } else checked
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    reportLocalMasterRpcReadFailure(stage, failure)
                    if (enterOrCheckReconnectGrace(session)) {
                        session.lastAcquireBusy.value = true
                    } else {
                        session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                    }
                    null
                }
            }
        }

    private suspend fun refreshOwned(session: EndpointSession, before: StoredClientCredentials, original: StoredClientSessionV1,
        proactive: Boolean = false): CheckedCredential? {
        if (!session.interactive()) return null
        if (proactive && (!connectionCurrent(session.connection) || isWithinReconnectGrace())) {
            session.lastAcquireBusy.value = true
            return null
        }
        // Routine proactive token rotation retires old access-token leases via leaseFence while
        // keeping the UI presentation attachment live if policy is unchanged (LT-12), preventing
        // false POS-OPS-042 / POS-OPS-020 interruptions. Explicit refresh and reactive recovery
        // still retire the old attachment and physical epoch immediately before refresh I/O.
        if (proactive) session.invalidateAccessLeases() else session.invalidateLeases()
        val pending = before.next(sessions = before.sessions.map {
            if (it.localId == original.localId) it.phase(StoredSessionPhaseV1.REFRESH_PENDING) else it
        })
        if (!durable(before, pending)) { session.end(LocalSessionLifecycle.STORAGE_UNCERTAIN); return null }
        if (!session.interactive()) return null // pending remains conservative; never automatically resend it
        val credential = ownedCredential(session.connection, original.refresh)
        val result = try { session.connection.authentication.refresh(credential) } finally { credential.bearer.destroy() }
        if (result !is LocalAuthenticationResult.Authenticated) {
            session.end(if (result == LocalAuthenticationResult.StorageUncertain) LocalSessionLifecycle.STORAGE_UNCERTAIN
                else LocalSessionLifecycle.REAUTHENTICATION_REQUIRED)
            return null // even old-token logout success cannot resolve this marker
        }
        var retained: StoredClientSessionV1? = null
        try {
            val view = result.tokens.view
            if (!matches(view, session.connection, original.login) || view.actorId != original.identity.actorId ||
                view.sessionId == original.sessionId || view.generation.value <= original.generation.value ||
                view.workExpiresAt != original.workExpiresAt) {
                session.end(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED); return null
            }
            val row = StoredClientSessionV1.capture(original.localId, original.binding, result.tokens).also { retained = it }
            row.validate(credentials.owner)
            val completed = pending.next(sessions = pending.sessions.map { if (it.localId == original.localId) row else it })
            if (!withContext(NonCancellable) { durable(pending, completed) }) {
                session.end(LocalSessionLifecycle.STORAGE_UNCERTAIN); return null
            }
            if (!session.interactive()) {
                session.end(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED); return null
            }
            when (val verified = currentView(session.connection, row.access)) {
                is LocalSessionViewResult.Current -> if (sameSession(row, verified.view) &&
                    session.acceptPolicy(verified.view.policy, renewed = !proactive)) {
                    session.recordTokenRotated(verified.view)
                    return lease(session, row, verified.view)
                }
                LocalSessionViewResult.Busy -> {
                    session.lastAcquireBusy.value = true
                    return null
                }
                LocalSessionViewResult.Unavailable -> {
                    if (enterOrCheckReconnectGrace(session)) {
                        session.lastAcquireBusy.value = true
                        return null
                    }
                    session.end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE)
                    return null
                }
                LocalSessionViewResult.StorageUncertain -> {
                    session.end(LocalSessionLifecycle.STORAGE_UNCERTAIN)
                    return null
                }
                LocalSessionViewResult.Denied -> Unit
            }
            session.end(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED)
            return null
        } finally { retained?.destroy(); result.tokens.destroy() }
    }

    private fun lease(session: EndpointSession, row: StoredClientSessionV1, view: LocalSessionView): CheckedCredential? {
        val attachment = session.attachmentKey ?: return null
        if (!session.attachmentCurrent(attachment)) return null
        val fence = session.leaseFence.value
        val observedEndpoint = when (val connection = session.connection) {
            is LocalMasterClientConnection -> connection.endpoint as? LocalMasterEndpoint
            is LocalDirectoryClientConnection -> connection.endpoint.takeIf {
                connection.profile == LocalMasterRpcWorkflowProfile.WAREHOUSES
            }
            is LocalRemoteBusinessClientConnection -> connection.endpoint
            else -> null
        }
        val workRemainsBeyondAccess = row.accessExpiresAt.bootId == row.workExpiresAt.bootId &&
            row.accessExpiresAt.elapsedMillis < row.workExpiresAt.elapsedMillis
        val capturedSessionId = row.sessionId
        val trySilentRefresh: (suspend () -> Boolean)? = if (session.supportsSilentRefreshOnUnauthorized && workRemainsBeyondAccess) {
            {
                val refreshed = acquire(
                    session,
                    refreshRequestedFor = attachment,
                    allowRefresh = true,
                    refreshRequestedForSessionId = capturedSessionId,
                )
                val succeeded = refreshed != null && session.isCurrent()
                refreshed?.lease?.destroy()
                succeeded
            }
        } else null
        val lease = LocalWorkflowCredentialLease(ownedCredential(session.connection, row.access),
            currentLifetime = { session.attachmentCurrent(attachment) && session.leaseFence.value === fence },
            retireOriginalSession = { session.retireOriginalAttachment(attachment) },
            originalSession = LocalWorkflowSessionAssociation(row),
            acquiredCurrent = observedEndpoint?.let { AcquiredLocalWorkflowCurrent(it, view) },
            onInvalidateCachedView = { session.clearCachedView() },
            trySilentRefreshOnDenied = trySilentRefresh)
        return CheckedCredential(lease, session.display, attachment, view)
    }

    private suspend fun currentView(connection: LocalAuthenticationClientConnection, access: OpaqueCredential): LocalSessionViewResult {
        if (!connectionCurrent(connection)) return LocalSessionViewResult.Unavailable
        val credential = ownedCredential(connection, access)
        return try { connection.authentication.current(credential) } finally { credential.bearer.destroy() }
    }

    private fun currentConnection(): LocalAuthenticationClientConnection? = connections.value?.takeIf { connectionCurrent(it) }
    private fun connectionCurrent(value: LocalAuthenticationClientConnection): Boolean = !closed.value && connections.value === value &&
        value.identity == credentials.owner && (when (composition) {
            Composition.FULL_BUSINESS -> value is LocalMasterClientConnection
            Composition.DIRECTORY_ONLY -> value is LocalDirectoryClientConnection && value.profile == directoryProfile
            Composition.REMOTE_BUSINESS -> value is LocalRemoteBusinessClientConnection
            Composition.AUTHENTICATION_ONLY -> value is LocalAuthenticationOnlyConnection
        }) && value.isCurrent()

    private suspend fun <T> snapshot(block: suspend (StoredClientCredentials) -> T): T {
        val state = when (val read = credentials.read()) { is JournalRead.Value -> read.value; JournalRead.Unavailable -> error("client.credentials.unavailable") }
        return try { state.validate(credentials.owner); block(state) } finally { state.destroy() }
    }
    private suspend fun durable(previous: StoredClientCredentials, next: StoredClientCredentials): Boolean =
        credentials.replace(previous.revision, next) == JournalWrite.DURABLE

    /**
     * Bounded, service-independent client work. Cancelling a UI await cancels its result channel,
     * not accepted authentication/revocation work. Undelivered sessions/leases are always closed.
     */
    private suspend fun <T> ownedWork(unavailable: () -> T, dispose: (T) -> Unit = {}, finished: () -> Unit = {}, block: suspend () -> T): T =
        worker.run(unavailable = unavailable, dispose = dispose, finished = finished, block = block)

    /** Retires client work only; encrypted unresolved evidence and the branch service survive. */
    public fun close() {
        // Fence new delivery before draining; no racing authenticated reply may become
        // interactive while the terminal negative graph is still being traversed.
        closed.value = true
        syncConfiguredState()
        var failure: Throwable? = null
        try { physicalLifetimes.deny() }
        catch (error: Throwable) { failure = error }
        finally {
            // An overlapping successful attachment close may have removed a callback
            // before another invocation failed. Keep the failed exact session separately.
            for (original in failedPhysicalDenials.value) try { original.denyOriginals() }
            catch (error: Throwable) {
                val previous = failure
                if (previous == null) failure = error
                else if (previous !== error) previous.addSuppressed(error)
            }
            // A failed negative attachment cannot leave the client worker or session active.
            // Keep denial before local retirement, and do not suppress a failed repeated close.
            try { active.value?.end(LocalSessionLifecycle.LOCKED) }
            catch (error: Throwable) {
                val previous = failure
                if (previous == null) failure = error
                else if (previous !== error) previous.addSuppressed(error)
            }
            finally {
                try { work.cancel() }
                catch (error: Throwable) {
                    val previous = failure
                    if (previous == null) failure = error
                    else if (previous !== error) previous.addSuppressed(error)
                }
            }
        }
        failure?.let { throw it }
    }

    /** Root waits for this client's owned buffers/IO before closing its journals; not master quiescence. */
    public suspend fun closeAndAwait() {
        try { close() }
        finally { withContext(NonCancellable) { workJob.join() } }
    }

    private fun creationComposed(connection: LocalAuthenticationClientConnection, business: BusinessAttachment?): Boolean =
        currentRemoteCreation() != null && business?.fullConnection == null &&
            connection.credentialBinding is LocalClientAuthenticationBinding.RemoteOriginalAttachment

    public companion object {
        private const val POST_SIGNIN_CUSTODIAN_RECONCILE_TIMEOUT_MILLIS: Long = 6_000L

        /**
         * Bounded grace window during automatic paired-Client socket recovery before retiring an
         * active session for authority unavailability (zero offline grants: all RPCs return
         * `RETRY_LATER` while reconnecting). Mutable internally for unit tests.
         */
        internal var transportReconnectGraceMillis: Long = 15_000L

        /**
         * Elapsed local client time before proactively rotating an access token whose work lifetime
         * still extends further (25 min keeps both 30-min short-shift and 60-min standard tokens
         * continuously refreshed across a full 12-hour shift). Mutable internally for unit tests.
         */
        internal var proactiveRefreshThresholdMillis: Long = 25L * 60_000L

        /**
         * Maximum local reuse window for a confirmed remote-business session view between
         * idle background polls (45s avoids guaranteed 15s-cadence cache misses while Master
         * still enforces full RBAC/session validity on every RPC and denials invalidate
         * immediately; LT-05). Mutable internally for unit tests.
         */
        internal var cachedViewTtlMillis: Long = 45_000L

        /** Fixed LAN routes with genuine authenticated actor-journal acquisition on this Client. */
        public fun remoteBusiness(connections: StateFlow<LocalRemoteBusinessClientConnection?>,
            credentials: LocalClientCredentialJournal, intents: LocalAuthenticatedClientIntentJournalSource,
            creation: LocalMasterEmployeeCreationClient? = null,
            dispatcher: CoroutineDispatcher = Dispatchers.Default): LocalEndpointBranchGateway =
            LocalEndpointBranchGateway(connections, credentials, intents, Composition.REMOTE_BUSINESS,
                dispatcher, remoteCreation = creation)

        /** One immutable supported business profile on the same exact original session engine. */
        public fun directoryOnly(connections: StateFlow<LocalDirectoryClientConnection?>,
            credentials: LocalClientCredentialJournal, intents: LocalClientIntentJournalSource,
            profile: LocalMasterRpcWorkflowProfile, dispatcher: CoroutineDispatcher = Dispatchers.Default): LocalEndpointBranchGateway =
            LocalEndpointBranchGateway(connections, credentials, intents, Composition.DIRECTORY_ONLY, dispatcher, profile)

        /** Directory profile plus the separately retained remote employee-creation lane. The
         * native root must supply [creation] from the SAME original Client as the connection. */
        public fun directoryWithEmployeeCreation(connections: StateFlow<LocalDirectoryClientConnection?>,
            credentials: LocalClientCredentialJournal, intents: LocalClientIntentJournalSource,
            profile: LocalMasterRpcWorkflowProfile, creation: LocalMasterEmployeeCreationClient,
            dispatcher: CoroutineDispatcher = Dispatchers.Default): LocalEndpointBranchGateway =
            LocalEndpointBranchGateway(connections, credentials, intents, Composition.DIRECTORY_ONLY, dispatcher, profile, creation)

        /** Same real session/workflow engine, bounded supplier profile and exact actor intents. */
        public fun supplierOnly(connections: StateFlow<LocalSupplierClientConnection?>,
            credentials: LocalClientCredentialJournal, intents: LocalClientIntentJournalSource,
            dispatcher: CoroutineDispatcher = Dispatchers.Default): LocalEndpointBranchGateway =
            directoryOnly(connections, credentials, intents, LocalMasterRpcWorkflowProfile.SUPPLIERS, dispatcher)

        /** Actual authentication and durable credentials, with no installed business/journal fiction. */
        public fun authenticationOnly(connections: StateFlow<LocalAuthenticationOnlyConnection?>,
            credentials: LocalClientCredentialJournal, dispatcher: CoroutineDispatcher = Dispatchers.Default): LocalEndpointBranchGateway =
            LocalEndpointBranchGateway(connections, credentials, null, Composition.AUTHENTICATION_ONLY, dispatcher)

        internal fun remoteBusinessRebindable(
            connections: StateFlow<LocalAuthenticationClientConnection?>,
            credentials: LocalClientCredentialJournal,
            intents: LocalAuthenticatedClientIntentJournalSource,
            creationFlow: StateFlow<LocalMasterEmployeeCreationClient?>,
            reconnecting: StateFlow<Boolean>,
            stableRemoteBinding: LocalClientAuthenticationBinding.RemoteOriginalAttachment,
            dispatcher: CoroutineDispatcher = Dispatchers.Default,
            onTransportDropDetected: (() -> Unit)? = null,
        ): LocalEndpointBranchGateway = LocalEndpointBranchGateway(
            connections = connections,
            credentials = credentials,
            intents = intents,
            composition = Composition.REMOTE_BUSINESS,
            dispatcher = dispatcher,
            remoteCreationFlow = creationFlow,
            reconnectingFlow = reconnecting,
            stableRemoteBinding = stableRemoteBinding,
            onTransportDropDetected = onTransportDropDetected,
        )

        internal fun directoryWithEmployeeCreationRebindable(
            connections: StateFlow<LocalAuthenticationClientConnection?>,
            credentials: LocalClientCredentialJournal,
            intents: LocalClientIntentJournalSource,
            profile: LocalMasterRpcWorkflowProfile,
            creationFlow: StateFlow<LocalMasterEmployeeCreationClient?>,
            reconnecting: StateFlow<Boolean>,
            stableRemoteBinding: LocalClientAuthenticationBinding.RemoteOriginalAttachment,
            dispatcher: CoroutineDispatcher = Dispatchers.Default,
            onTransportDropDetected: (() -> Unit)? = null,
        ): LocalEndpointBranchGateway = LocalEndpointBranchGateway(
            connections = connections,
            credentials = credentials,
            intents = intents,
            composition = Composition.DIRECTORY_ONLY,
            dispatcher = dispatcher,
            directoryProfile = profile,
            remoteCreationFlow = creationFlow,
            reconnectingFlow = reconnecting,
            stableRemoteBinding = stableRemoteBinding,
            onTransportDropDetected = onTransportDropDetected,
        )

        internal fun authenticationOnlyRebindable(
            connections: StateFlow<LocalAuthenticationClientConnection?>,
            credentials: LocalClientCredentialJournal,
            reconnecting: StateFlow<Boolean>,
            stableRemoteBinding: LocalClientAuthenticationBinding.RemoteOriginalAttachment,
            dispatcher: CoroutineDispatcher = Dispatchers.Default,
            onTransportDropDetected: (() -> Unit)? = null,
        ): LocalEndpointBranchGateway = LocalEndpointBranchGateway(
            connections = connections,
            credentials = credentials,
            intents = null,
            composition = Composition.AUTHENTICATION_ONLY,
            dispatcher = dispatcher,
            reconnectingFlow = reconnecting,
            stableRemoteBinding = stableRemoteBinding,
            onTransportDropDetected = onTransportDropDetected,
        )
    }

    private class ConfirmedViewSnapshot(
        val view: LocalSessionView,
        val mark: kotlin.time.TimeMark,
    )

    private inner class EndpointSession(
        @kotlin.concurrent.Volatile var connection: LocalAuthenticationClientConnection,
        val localId: DomainId,
        val identity: LocalClientIdentity,
        val login: LocalLoginIdentifier,
        initialPolicy: ActivatedLocalPolicy,
        initialDisplay: SessionDisplayContext,
        @kotlin.concurrent.Volatile private var business: BusinessAttachment?,
        initialView: LocalSessionView,
    ) : BranchUiSession {
        private val confirmedViewState = MutableStateFlow<ConfirmedViewSnapshot?>(
            ConfirmedViewSnapshot(initialView, kotlin.time.TimeSource.Monotonic.markNow()),
        )
        private val cashConfigureHintState = MutableStateFlow(hasCashConfigureGrant(initialPolicy))
        val hasCashConfigureHint: Boolean get() = cashConfigureHintState.value
        private val tokenAcquiredMark = MutableStateFlow(kotlin.time.TimeSource.Monotonic.markNow())
        private val reuseConfirmedViewForRemoteBusiness: Boolean =
            composition == Composition.REMOTE_BUSINESS &&
                connection.credentialBinding is LocalClientAuthenticationBinding.RemoteOriginalAttachment
        val supportsSilentRefreshOnUnauthorized: Boolean get() = reuseConfirmedViewForRemoteBusiness

        fun recordConfirmedView(view: LocalSessionView) {
            confirmedViewState.value = ConfirmedViewSnapshot(view, kotlin.time.TimeSource.Monotonic.markNow())
        }

        fun recordTokenRotated(view: LocalSessionView) {
            tokenAcquiredMark.value = kotlin.time.TimeSource.Monotonic.markNow()
            recordConfirmedView(view)
        }

        fun proactiveRefreshDue(row: StoredClientSessionV1): Boolean {
            if (row.accessExpiresAt.bootId != row.workExpiresAt.bootId) return false
            if (row.accessExpiresAt.elapsedMillis >= row.workExpiresAt.elapsedMillis) return false
            val threshold = proactiveRefreshThresholdMillis
            if (threshold <= 0L) return true
            return tokenAcquiredMark.value.elapsedNow().inWholeMilliseconds >= threshold
        }

        fun freshCachedView(row: StoredClientSessionV1): LocalSessionView? {
            if (proactiveRefreshDue(row)) return null
            val snapshot = confirmedViewState.value ?: return null
            val ttl = cachedViewTtlMillis
            if (ttl <= 0L || snapshot.mark.elapsedNow().inWholeMilliseconds > ttl) return null
            if (!sameSession(row, snapshot.view)) return null
            if (snapshot.view.policy.revision != publishedAttachment.value.policyRevision) return null
            return snapshot.view
        }

        fun clearCachedView() {
            confirmedViewState.value = null
        }
        // Preserve the full-business journal -> credential lock order. Authentication-only
        // checks serialize locally without inventing an actor financial-intent journal.
        private val checkRequests = business?.journal?.requests ?: Mutex()
        private val state = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        val lastAcquireBusy = MutableStateFlow(false)
        val leaseFence = MutableStateFlow(Any())
        private val physicalSession = LocalRetailPhysicalLifetime()
        private val physicalEpoch = MutableStateFlow(LocalRetailPhysicalLifetime())
        private var physicalAttachment = physicalSession.attach(physicalEpoch.value)
        private val gatewayPhysicalAttachment = checkNotNull(physicalLifetimes.attach(
            LocalRetailPhysicalDenial { denyOriginals() }))
        private val publishedAttachment = MutableStateFlow(Attachment(LocalSessionAttachmentKey(DomainId.random(), 1),
            initialPolicy.revision, LocalSessionPresentationPolicy.capture(initialPolicy),
            initialDisplay.copy(localDraftEpochs = LocalSessionDraftEpochs(1, 1))))
        // Private ownership linearizes a bound revocation against replacement. Public flow
        // notification follows actual negative cleanup; it is never the authorization fence.
        private val attachmentOwner = MutableStateFlow<LocalSessionAttachmentKey?>(publishedAttachment.value.key)
        private val attachmentState = MutableStateFlow<LocalSessionAttachmentKey?>(publishedAttachment.value.key)
        override val lifecycle: StateFlow<LocalSessionLifecycle> = state.asStateFlow()
        override val branchChangeSequence: StateFlow<Long>?
            get() = if (composition == Composition.FULL_BUSINESS) {
                (business?.endpoint as? com.ukkera.pos.database.LocalMasterChangeSignal)?.commitSequence
            } else null
        override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> = attachmentState.asStateFlow()
        override val display: SessionDisplayContext get() = publishedAttachment.value.display
        override val isRemoteMasterClient: Boolean
            get() = connection.credentialBinding is LocalClientAuthenticationBinding.RemoteOriginalAttachment
        override val workflows: LocalWorkflowGateway get() = publishedAttachment.value.workflows
        override val administration: LocalAdministrationUiGateway get() = publishedAttachment.value.administration
        override val companyCatalog: LocalCompanyCatalogGateway get() = publishedAttachment.value.companyCatalog
        override val setupClosure: LocalSetupClosureUiGateway get() = publishedAttachment.value.setupClosure
        override val retailPhysical: LocalRetailPhysicalGateway get() = publishedAttachment.value.retailPhysical

        /** Each adapter captures its own generation; retained references cannot follow refresh. */
        private inner class Attachment(val key: LocalSessionAttachmentKey, val policyRevision: Revision,
            val policy: LocalSessionPresentationPolicy, val display: SessionDisplayContext) {
            val retired = MutableStateFlow(false)
            private val source = LocalWorkflowCredentialSource {
                if ((isWithinReconnectGrace() || (!bindingCurrent() && enterOrCheckReconnectGrace(this@EndpointSession))) &&
                    state.value == LocalSessionLifecycle.ACTIVE
                ) {
                    throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                }
                val checked = acquire(
                    this@EndpointSession,
                    expectedAttachment = key,
                    preferCachedView = reuseConfirmedViewForRemoteBusiness,
                )
                if (checked == null && lastAcquireBusy.value && state.value == LocalSessionLifecycle.ACTIVE) {
                    throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
                }
                checked?.lease
            }
            val workflows: LocalWorkflowGateway = business?.let { actual ->
                LocalEndpointWorkflowGateway(actual.endpoint, actual.journal, source, actual.installed,
                    remotePhysicalInstallation = if (actual.remotePhysical != null) actual.remotePhysicalInstallation else null,
                    branchCurrency = connection.labels.branchCurrency)
            } ?: UnavailableLocalWorkflows
            val administration: LocalAdministrationUiGateway = business?.fullConnection?.let { full ->
                if (full.administrationClient == null) UnavailableLocalAdministration
                else LocalEndpointAdministrationGateway(full, credentials, identity, source,
                    retireOriginalSession = { retireOriginalAttachment(key) })
            } ?: currentRemoteCreation()?.takeIf { business?.fullConnection == null &&
                    connection.credentialBinding is LocalClientAuthenticationBinding.RemoteOriginalAttachment }?.let { creation ->
                LocalCreationOnlyAdministrationGateway(LocalEndpointEmployeeCreationGateway(
                    LocalEmployeeCreationClientConnection(creation, connection) { connection.isCurrent() },
                    credentials, identity, source, retireOriginalSession = { retireOriginalAttachment(key) }))
            } ?: UnavailableLocalAdministration
            val companyCatalog: LocalCompanyCatalogGateway = business?.let { actual ->
                actual.fullConnection?.companyPublications?.let { publications ->
                    LocalEndpointCompanyCatalogGateway(
                        publications,
                        actual.endpoint,
                        actual.journal,
                        source,
                        actual.installed,
                        actual.fullConnection.companyAutoApproveCredentials,
                        branchCurrency = connection.labels.branchCurrency,
                    )
                }
            } ?: UnavailableLocalCompanyCatalog
            // Setup closure is bound only to the actual full branch connection whose native
            // owner supplied an installation identity. Directory-only profiles stay unavailable.
            val setupClosure: LocalSetupClosureUiGateway = business?.let { actual ->
                actual.fullConnection?.installationId?.let { installation ->
                    LocalEndpointSetupClosureGateway(actual.endpoint, actual.journal, source,
                        actual.installed, installation, actual.fullConnection?.setupOriginalBinding)
                }
            } ?: UnavailableLocalSetupClosure
            val retailPhysical: LocalRetailPhysicalGateway = business?.takeUnless {
                it.installed.isCustomerReceiptsOnly || it.installed.isFoodChecksOnly || it.installed.isFoodCashFinancialOnly
            }?.let { actual ->
                actual.fullConnection?.retailPhysicalBinding?.let { binding ->
                    LocalEndpointRetailPhysicalGateway(binding, actual.journal, source,
                        LocalRetailOriginalCredentialSource { captureOriginal(key) }, actual.installed)
                } ?: actual.remotePhysical?.let { physical ->
                    LocalEndpointRetailPhysicalGateway(actual.endpoint, physical, actual.journal, source,
                        LocalRetailOriginalCredentialSource { captureOriginal(key) },
                        checkNotNull(actual.remotePhysicalInstallation))
                }
            } ?: UnavailableLocalRetailPhysical
        }

        fun bindingCurrent(): Boolean = connectionCurrent(connection) && physicalDrains.value == 0 && failedPhysicalDenials.value.isEmpty()
        fun interactive(): Boolean = bindingCurrent() && active.value === this && state.value == LocalSessionLifecycle.ACTIVE &&
            attachmentOwner.value != null && !physicalSession.denied
        fun attachmentCurrent(key: LocalSessionAttachmentKey): Boolean {
            val current = publishedAttachment.value
            return interactive() && !current.retired.value && current.key == key && attachmentOwner.value == key && attachmentState.value == key
        }
        override fun isCurrent(): Boolean = attachmentState.value?.let(::attachmentCurrent) == true
        /** Retires in-flight access-token leases before proactive rotation without retiring presentation. */
        fun invalidateAccessLeases() {
            clearCachedView()
            leaseFence.value = Any()
        }
        /** Original actions never follow an access refresh, even within this same UI session. */
        fun invalidateLeases() {
            clearCachedView()
            publishedAttachment.value.retired.value = true
            leaseFence.value = Any()
            try {
                physicalEpoch.value.deny()
                physicalAttachment?.close()
            } catch (error: Throwable) {
                // Failed old-original denial cannot be skipped by a later policy refresh
                // merely because the old presentation attachment is already retired.
                retainFailedDenial()
                try { end(LocalSessionLifecycle.AUTHORITY_UNAVAILABLE) }
                catch (cleanupError: Throwable) { if (cleanupError !== error) error.addSuppressed(cleanupError) }
                throw error
            }
            val next = LocalRetailPhysicalLifetime()
            physicalAttachment = physicalSession.attach(next)
            physicalEpoch.value = next // May already be denied by end(); never a session grant.
        }

        /** Called under the credential worker lock after in-place socket recovery to the same pinned Master. */
        suspend fun rebindToLiveConnection(newConnection: LocalAuthenticationClientConnection): Boolean {
            if (closed.value || active.value !== this || state.value != LocalSessionLifecycle.ACTIVE ||
                attachmentOwner.value == null || physicalSession.denied
            ) return false
            if (!connectionCurrent(newConnection)) return false
            if (effectiveCredentialBinding(newConnection) != effectiveCredentialBinding(connection)) return false
            if (newConnection.identity != connection.identity) return false
            val currentBusiness = business
            val reboundBusiness = if (currentBusiness == null) {
                if (composition == Composition.AUTHENTICATION_ONLY) null else return false
            } else {
                val journal = currentBusiness.journal
                when (composition) {
                    Composition.DIRECTORY_ONLY -> (newConnection as? LocalDirectoryClientConnection)
                        ?.takeIf { it.profile == directoryProfile }
                        ?.let { BusinessAttachment(it.endpoint, it.installed, journal) }
                        ?: return false
                    Composition.REMOTE_BUSINESS -> (newConnection as? LocalRemoteBusinessClientConnection)
                        ?.let {
                            val physical = it.retailPhysicalBinding?.attach(journal)
                            if (!connectionCurrent(newConnection)) return false
                            BusinessAttachment(
                                it.endpoint,
                                it.installed,
                                journal,
                                remotePhysical = physical,
                                remotePhysicalInstallation = it.retailPhysicalBinding?.installed,
                            )
                        }
                        ?: return false
                    else -> return false
                }
            }
            if (!connectionCurrent(newConnection)) return false
            invalidateLeases()
            connection = newConnection
            business = reboundBusiness
            val previous = publishedAttachment.value
            val nextDisplay = previous.display.copy(
                companyName = newConnection.labels.companyName,
                branchName = newConnection.labels.branchName,
                branchCurrency = newConnection.labels.branchCurrency,
            )
            return replaceAttachment(previous.policyRevision, previous.policy, nextDisplay)
        }

        /** Called under the credential worker lock, after protected Current on this live connection. */
        fun acceptPolicy(policy: ActivatedLocalPolicy, renewed: Boolean = false): Boolean {
            if (!interactive()) return false
            val previous = publishedAttachment.value
            if (policy.revision.value < previous.policyRevision.value) return false
            val inputs = LocalSessionPresentationPolicy.capture(policy)
            // A revision cannot denote two different policies; do not treat an inconsistent
            // projection as a harmless refresh or silently retain its earlier private fields.
            if (policy.revision == previous.policyRevision && inputs != previous.policy) return false
            if (!renewed && policy.revision == previous.policyRevision) return attachmentCurrent(previous.key)
            val epochs = inputs.nextEpochs(previous.policy, requireNotNull(previous.display.localDraftEpochs))
            val nextDisplay = display(policy, login, connection.labels, business?.fullConnection?.administrationClient != null,
                workspaceMode = workspaceMode(business), creationAvailable = creationComposed(connection, business))
                .copy(localDraftEpochs = epochs)
            // Protected Current can keep this employee/session valid while withdrawing every
            // operational area. Retire its old adapters; the UI shows session status only.
            // No recovery or business permission is added to the empty projection.
            if (!previous.retired.value) invalidateLeases()
            cashConfigureHintState.value = hasCashConfigureGrant(policy)
            return replaceAttachment(policy.revision, inputs, nextDisplay)
        }

        /** Rotation, when needed, is already durable. Native connection ownership does not change. */
        private fun replaceAttachment(revision: Revision, policy: LocalSessionPresentationPolicy, display: SessionDisplayContext): Boolean {
            if (!interactive()) return false
            val previous = publishedAttachment.value
            if (!previous.retired.value || previous.key.generation == Long.MAX_VALUE) return false
            val next = Attachment(previous.key.copy(generation = previous.key.generation + 1), revision, policy, display)
            publishedAttachment.value = next
            // close() may run concurrently. Never overwrite its null terminal publication.
            if (!interactive() || !attachmentOwner.compareAndSet(previous.key, next.key) ||
                !interactive() || !attachmentState.compareAndSet(previous.key, next.key)) {
                next.retired.value = true
                return false
            }
            return attachmentCurrent(next.key)
        }
        private fun retainFailedDenial() {
            while (true) {
                val before = failedPhysicalDenials.value
                if (this in before || failedPhysicalDenials.compareAndSet(before, before + this)) {
                    syncConfiguredState()
                    return
                }
            }
        }

        fun denyOriginals() {
            while (true) {
                val before = physicalDrains.value
                kotlin.check(before != Int.MAX_VALUE)
                if (physicalDrains.compareAndSet(before, before + 1)) {
                    syncConfiguredState()
                    break
                }
            }
            try { drainOriginals() }
            finally {
                while (true) {
                    val before = physicalDrains.value
                    kotlin.check(before > 0)
                    if (physicalDrains.compareAndSet(before, before - 1)) {
                        syncConfiguredState()
                        break
                    }
                }
            }
        }

        private fun drainOriginals() {
            var failure: Throwable? = null
            try { physicalSession.deny() }
            catch (error: Throwable) { failure = error }
            try { physicalEpoch.value.deny() }
            catch (error: Throwable) {
                val previous = failure
                if (previous == null) failure = error
                else if (previous !== error) previous.addSuppressed(error)
            }
            failure?.let {
                retainFailedDenial()
                throw it
            }
        }
        /** Late observations belong to their exact original attachment, never a successor. */
        fun retireOriginalAttachment(key: LocalSessionAttachmentKey) {
            if (attachmentOwner.compareAndSet(key, null)) end(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED)
        }
        fun end(reason: LocalSessionLifecycle) {
            when (reason) {
                LocalSessionLifecycle.AUTHORITY_UNAVAILABLE -> reportLocalMasterRpcReadFailure(
                    LocalMasterRpcReadStage.CLIENT_SESSION_AUTHORITY_UNAVAILABLE, null)
                LocalSessionLifecycle.REAUTHENTICATION_REQUIRED -> reportLocalMasterRpcReadFailure(
                    LocalMasterRpcReadStage.CLIENT_SESSION_REAUTHENTICATION, null)
                LocalSessionLifecycle.STORAGE_UNCERTAIN -> reportLocalMasterRpcReadFailure(
                    LocalMasterRpcReadStage.CLIENT_SESSION_STORAGE_UNCERTAIN, null)
                else -> Unit
            }
            attachmentOwner.value = null
            publishedAttachment.value.retired.value = true
            // The gateway retains this exact original if denial fails. Pointer retirement
            // alone is not confirmed native close and cannot lose its retry custody.
            try { gatewayPhysicalAttachment.close() }
            finally {
                // Negative attachment cleanup cannot leave the private session interactive.
                leaseFence.value = Any()
                state.compareAndSet(LocalSessionLifecycle.ACTIVE, reason)
                active.compareAndSet(this, null)
                attachmentState.value = null
            }
        }
        override fun close() { end(LocalSessionLifecycle.LOCKED) }

        override suspend fun current(): LocalSessionCheckResult = check(false)
        override suspend fun refresh(): LocalSessionCheckResult = check(true)
        private fun captureOriginal(key: LocalSessionAttachmentKey): LocalRetailOriginalCredentialRequest? {
            // Capture before the request lock or credential worker can suspend. No
            // refresh-created epoch may be inherited by this original request.
            val epoch = physicalEpoch.value
            if (epoch.denied || physicalSession.denied || !attachmentCurrent(key)) return null
            return LocalRetailOriginalCredentialRequest {
                if (epoch !== physicalEpoch.value || epoch.denied || physicalSession.denied || !attachmentCurrent(key))
                    return@LocalRetailOriginalCredentialRequest null
                val checked = acquire(this, allowRefresh = false, expectedAttachment = key)
                    ?: return@LocalRetailOriginalCredentialRequest null
                if (epoch !== physicalEpoch.value || epoch.denied || physicalSession.denied || !checked.lease.isCurrent()) {
                    checked.lease.destroy()
                    return@LocalRetailOriginalCredentialRequest null
                }
                LocalRetailOriginalCredential(checked.lease, epoch, checked.view)
            }
        }
        private suspend fun check(force: Boolean): LocalSessionCheckResult {
            val requested = attachmentKey
            return checkRequests.withLock {
                val checked = acquire(this, refreshRequestedFor = requested.takeIf { force })
                if (checked == null) LocalSessionCheckResult.Unavailable(when {
                    lastAcquireBusy.value && state.value == LocalSessionLifecycle.ACTIVE -> LocalServiceProblem.RETRY_LATER
                    state.value == LocalSessionLifecycle.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
                    state.value == LocalSessionLifecycle.AUTHORITY_UNAVAILABLE -> LocalServiceProblem.UNAVAILABLE
                    else -> LocalServiceProblem.SESSION_ENDED
                }, requested) else try {
                    if (checked.lease.isCurrent()) LocalSessionCheckResult.Current(checked.display, checked.attachment)
                    else LocalSessionCheckResult.Unavailable(LocalServiceProblem.SESSION_ENDED, checked.attachment)
                } finally { checked.lease.destroy() }
            }
        }

        override suspend fun mayRestore(route: AppRoute): Boolean {
            if (business == null) return false
            val attachment = publishedAttachment.value
            val area = RouteRegistry.area(route)
            fun stillPermitted(): Boolean = attachmentCurrent(attachment.key) && area in attachment.display.allowedAreas
            if (!RouteRegistry.allows(SecurityRoot.BRANCH_WORKSPACE, route) || !RouteRegistry.restorable(route) ||
                !stillPermitted()) return false
            val checked = current() as? LocalSessionCheckResult.Current ?: return false
            // Current may adopt a newer policy without ending this employee's session. A
            // route checked before that suspension cannot inherit the successor attachment.
            if (checked.attachmentKey != attachment.key || !stillPermitted()) return false
            val kitchenOnly = attachment.display.workspaceMode == LocalSessionWorkspaceMode.KITCHEN_ONLY
            val foodChecksOnly = attachment.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY
            val foodCashFinancialOnly = attachment.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY
            val foodTableAssignmentsOnly = attachment.display.workspaceMode == LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY
            if (kitchenOnly && (route is AppRoute.Order || route == AppRoute.Food || route is AppRoute.FoodOrder ||
                    route is AppRoute.FoodHandoff)) return false
            if (foodCashFinancialOnly && route != AppRoute.Orders && route != AppRoute.Food && route !is AppRoute.FoodOrder) return false
            if (foodChecksOnly && route != AppRoute.Orders && route != AppRoute.Food && route !is AppRoute.FoodOrder) return false
            if (foodTableAssignmentsOnly && route != AppRoute.Orders && route != AppRoute.Food && route !is AppRoute.FoodOrder) return false
            if (route is AppRoute.Order) {
                val result = attachment.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, route.orderId)))
                return stillPermitted() && result is LocalReadResult.Available && result.page.records.any {
                    it.reference.kind == LocalRecordKind.ORDER && it.reference.id == route.orderId
                }
            }
            val foodQuery = when (route) {
                AppRoute.Food -> LocalFoodUiQuery.MyChecks()
                is AppRoute.FoodOrder -> LocalFoodUiQuery.Check(route.orderId)
                // Restore the actual authorized station LABEL. Tasks require their own later
                // current read; labels and tasks are never presented as one fabricated cut.
                is AppRoute.FoodStation -> LocalFoodUiQuery.StationLabel(route.stationId)
                is AppRoute.FoodHandoff -> LocalFoodUiQuery.IncomingKnownOrder(route.orderId)
                else -> null
            }
            if (foodQuery != null) {
                val workflow = if (kitchenOnly) LocalWorkflow.KITCHEN else LocalWorkflow.FOOD
                val result = attachment.workflows.read(LocalWorkflowQuery(workflow, food = foodQuery))
                val page = (result as? LocalReadResult.Available)?.page ?: return false
                val food = page.food ?: return false
                return stillPermitted() && page.workflow == workflow && food.query == foodQuery &&
                    food.companyId == attachment.display.companyId && food.branchId == attachment.display.branchId &&
                    food.actorId == attachment.display.actorId
            }
            return stillPermitted()
        }

        override suspend fun logout(): LocalSessionEndResult {
            close()
            return ownedWork({ LocalSessionEndResult.UNRESOLVED }) { credentials.requests.withLock { revokeOwned(localId) } }
        }
    }
}

private fun ownedCredential(connection: LocalAuthenticationClientConnection, bearer: OpaqueCredential): LocalGatewayCredentials =
    LocalGatewayCredentials(connection.connectionId, bearer.useBytes(::OpaqueCredential))
private fun unavailableCleanup(): LocalClientCleanupStatus = LocalClientCleanupStatus(available = false)
private fun matches(view: LocalSessionView, connection: LocalAuthenticationClientConnection, login: LocalLoginIdentifier): Boolean =
    view.scope == connection.identity.scope && view.deviceId == connection.identity.deviceId && view.login == login &&
        view.policy.scope == view.scope && view.policy.actorId == view.actorId && view.generation.value in 1 until Long.MAX_VALUE &&
        view.accessExpiresAt.bootId == view.workExpiresAt.bootId && view.accessExpiresAt.elapsedMillis <= view.workExpiresAt.elapsedMillis
private fun sameSession(row: StoredClientSessionV1, view: LocalSessionView): Boolean = row.identity == LocalClientIdentity(view.scope, view.actorId, view.deviceId) &&
    row.login == view.login && row.sessionId == view.sessionId && row.generation == view.generation &&
    row.accessExpiresAt == view.accessExpiresAt && row.workExpiresAt == view.workExpiresAt &&
    view.policy.actorId == row.identity.actorId && view.policy.scope == row.identity.scope

private fun hasCashConfigureGrant(policy: ActivatedLocalPolicy): Boolean {
    fun allowed(verb: PermissionVerb): Boolean {
        val permission = Permission(SecurityAction.CASH_CONFIGURE, verb)
        val grants = policy.grants.filter {
            it.permission == permission &&
                (it.scope == policy.scope || it.scope == policy.scope.company()) &&
                (it.namedSubjectId == null || it.namedSubjectId == policy.actorId)
        }
        return grants.none { it.effect == GrantEffect.DENY && it.targetIds == null } &&
            grants.any { it.effect == GrantEffect.ALLOW }
    }
    return allowed(PermissionVerb.ADMINISTER) || allowed(PermissionVerb.PERFORM)
}

private fun display(view: LocalSessionView, labels: LocalBranchDisplayLabels, administrationAvailable: Boolean,
    workspaceMode: LocalSessionWorkspaceMode, creationAvailable: Boolean = false): SessionDisplayContext =
    creationHint(display(view.policy, view.login, labels, administrationAvailable, workspaceMode),
        view.policy, administrationAvailable, creationAvailable)

private fun display(policy: ActivatedLocalPolicy, login: LocalLoginIdentifier, labels: LocalBranchDisplayLabels,
    administrationAvailable: Boolean, workspaceMode: LocalSessionWorkspaceMode, creationAvailable: Boolean): SessionDisplayContext =
    creationHint(display(policy, login, labels, administrationAvailable, workspaceMode), policy, administrationAvailable, creationAvailable)

/** A separately composed remote creation lane shows People as a navigation hint only on
 * policy-filtered workspaces; restricted single-profile modes keep only their declared areas.
 * The Master authorizes the creator and target on every creation call. */
internal fun creationHint(display: SessionDisplayContext, policy: ActivatedLocalPolicy, administrationAvailable: Boolean,
    creationAvailable: Boolean): SessionDisplayContext {
    if (!creationAvailable || administrationAvailable ||
        display.workspaceMode != LocalSessionWorkspaceMode.POLICY_FILTERED) return display
    val permission = Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER)
    val grants = policy.grants.filter { it.permission == permission &&
        (it.scope == policy.scope || it.scope == policy.scope.company()) && (it.namedSubjectId == null || it.namedSubjectId == policy.actorId) }
    val allowed = grants.none { it.effect == GrantEffect.DENY && it.targetIds == null } && grants.any { it.effect == GrantEffect.ALLOW }
    return if (allowed) display.copy(allowedAreas = display.allowedAreas + AppArea.PEOPLE) else display
}

internal fun display(policy: ActivatedLocalPolicy, login: LocalLoginIdentifier, labels: LocalBranchDisplayLabels,
    administrationAvailable: Boolean, workspaceMode: LocalSessionWorkspaceMode): SessionDisplayContext {
    fun hint(action: SecurityAction, verb: PermissionVerb = PermissionVerb.PERFORM): Boolean {
        val permission = Permission(action, verb)
        val grants = policy.grants.filter { it.permission == permission &&
            (it.scope == policy.scope || it.scope == policy.scope.company()) && (it.namedSubjectId == null || it.namedSubjectId == policy.actorId) }
        // Navigation is not target authorization. A target-limited denial must not hide an
        // entire area containing other permitted targets; every service still checks its binding.
        return grants.none { it.effect == GrantEffect.DENY && it.targetIds == null } && grants.any { it.effect == GrantEffect.ALLOW }
    }
    val areas: Set<AppArea> = when (workspaceMode) {
        LocalSessionWorkspaceMode.AUTHENTICATION_ONLY -> emptySet()
        LocalSessionWorkspaceMode.SUPPLIER_ONLY -> if (hint(SecurityAction.PURCHASING_READ) ||
            hint(SecurityAction.SUPPLIER_ADMINISTRATION, PermissionVerb.ADMINISTER) || hint(SecurityAction.OPERATION_RESULT_RECOVERY))
            setOf(AppArea.PURCHASING) else emptySet()
        LocalSessionWorkspaceMode.WAREHOUSE_ONLY -> if (hint(SecurityAction.CATALOG_READ) ||
            hint(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER) || hint(SecurityAction.OPERATION_RESULT_RECOVERY))
            setOf(AppArea.SETUP) else emptySet()
        LocalSessionWorkspaceMode.REPORTS_ONLY -> if (hint(SecurityAction.BRANCH_REPORT) ||
            hint(SecurityAction.BRANCH_REPORT, PermissionVerb.EXPORT) || hint(SecurityAction.OPERATION_RESULT_RECOVERY))
            setOf(AppArea.REPORTS) else emptySet()
        LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY -> if (hint(SecurityAction.INVENTORY_QUANTITY_READ) ||
            hint(SecurityAction.INVENTORY_COST_READ) || hint(SecurityAction.INVENTORY_ADJUST) ||
            hint(SecurityAction.OPERATION_RESULT_RECOVERY)) setOf(AppArea.STOCK) else emptySet()
        LocalSessionWorkspaceMode.KITCHEN_ONLY -> if (hint(SecurityAction.CATALOG_READ) ||
            hint(SecurityAction.KITCHEN_TASK) || hint(SecurityAction.OPERATION_RESULT_RECOVERY)) setOf(AppArea.ORDERS) else emptySet()
        LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY -> if (hint(SecurityAction.CATALOG_READ) ||
            hint(SecurityAction.ORDER_READ) || hint(SecurityAction.ORDER_CREATE) || hint(SecurityAction.ORDER_EDIT) ||
            hint(SecurityAction.OPERATION_RESULT_RECOVERY)) setOf(AppArea.ORDERS) else emptySet()
        LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY -> if (hint(SecurityAction.ORDER_READ) ||
            hint(SecurityAction.CASH_READ) || hint(SecurityAction.COLLECTION_BEGIN) ||
            hint(SecurityAction.COLLECTION_ATTEST) || hint(SecurityAction.COLLECTION_FINALIZE) ||
            hint(SecurityAction.COLLECTION_FINALIZE_ZERO) || hint(SecurityAction.RETURN_RECEIPT_LOOKUP) ||
            hint(SecurityAction.OPERATION_RESULT_RECOVERY)) setOf(AppArea.ORDERS) else emptySet()
        LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY -> if (hint(SecurityAction.ORDER_READ) ||
            hint(SecurityAction.FLOOR_READ) || hint(SecurityAction.ORDER_EDIT) ||
            hint(SecurityAction.OPERATION_RESULT_RECOVERY)) setOf(AppArea.ORDERS) else emptySet()
        LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY -> buildSet {
            if (hint(SecurityAction.CATALOG_READ) || hint(SecurityAction.ORDER_CREATE) ||
                hint(SecurityAction.ORDER_EDIT) || hint(SecurityAction.OPERATION_RESULT_RECOVERY)) add(AppArea.CASHIER)
            if (hint(SecurityAction.ORDER_READ) || hint(SecurityAction.ORDER_EDIT) ||
                hint(SecurityAction.OPERATION_RESULT_RECOVERY)) add(AppArea.ORDERS)
        }
        LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY -> if (hint(SecurityAction.CASH_REVIEW) ||
            hint(SecurityAction.PAYMENT_CLASSIFICATION_CORRECT) || hint(SecurityAction.OPERATION_RESULT_RECOVERY))
            setOf(AppArea.CASHIER, AppArea.ORDERS) else emptySet()
        LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY -> buildSet {
            if (hint(SecurityAction.CUSTOMER_RECEIPT_RECORD) || hint(SecurityAction.OPERATION_RESULT_RECOVERY)) add(AppArea.CASHIER)
            if (hint(SecurityAction.CUSTOMER_RECEIPT_RECORD) || hint(SecurityAction.RETURN_RECEIPT_LOOKUP) ||
                hint(SecurityAction.OPERATION_RESULT_RECOVERY)) add(AppArea.ORDERS)
        }
        LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY -> if (hint(SecurityAction.PURCHASING_READ) ||
            hint(SecurityAction.PURCHASING_INVOICE_CAPTURE) || hint(SecurityAction.OPERATION_RESULT_RECOVERY))
            setOf(AppArea.PURCHASING) else emptySet()
        LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY -> if (hint(SecurityAction.PURCHASING_READ) ||
            hint(SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE) || hint(SecurityAction.OPERATION_RESULT_RECOVERY))
            setOf(AppArea.PURCHASING) else emptySet()
        LocalSessionWorkspaceMode.POLICY_FILTERED -> buildSet {
        if (listOf(SecurityAction.ORDER_CREATE, SecurityAction.COLLECTION_BEGIN,
                SecurityAction.COLLECTION_RESOLVE, SecurityAction.REFUND_RESOLVE,
                SecurityAction.OPERATION_RESULT_RECOVERY).any { hint(it) }) add(AppArea.CASHIER)
        if (listOf(SecurityAction.ORDER_READ, SecurityAction.ORDER_HANDOFF, SecurityAction.ORDER_REASSIGN, SecurityAction.KITCHEN_TASK,
                SecurityAction.ORDER_CREATE, SecurityAction.RETURN_CLAIM,
                SecurityAction.RETURN_RECEIPT_LOOKUP, SecurityAction.RETURN_ACCEPT, SecurityAction.FLOOR_READ,
                SecurityAction.CUSTOMER_RECEIPT_RECORD, SecurityAction.COLLECTION_RESOLVE,
                SecurityAction.REFUND_RESOLVE).any { hint(it) } ||
            hint(SecurityAction.FLOOR_CONFIGURE, PermissionVerb.ADMINISTER)) add(AppArea.ORDERS)
        if (listOf(SecurityAction.CASH_READ, SecurityAction.CASH_OPEN, SecurityAction.CASH_REVIEW).any { hint(it) }) add(AppArea.DRAWER)
        if (hint(SecurityAction.INVENTORY_QUANTITY_READ)) add(AppArea.STOCK)
        if (hint(SecurityAction.CATALOG_READ)) add(AppArea.CATALOG)
        if (hint(SecurityAction.PURCHASING_READ) || hint(SecurityAction.PURCHASING_DOCUMENT_READ) ||
            hint(SecurityAction.SUPPLIER_CASH_RESOLVE) ||
            hint(SecurityAction.SUPPLIER_ADMINISTRATION, PermissionVerb.ADMINISTER)) add(AppArea.PURCHASING)
        if (hint(SecurityAction.BRANCH_REPORT)) add(AppArea.REPORTS)
        if (hint(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER) || hint(SecurityAction.TENDER_CONFIGURE, PermissionVerb.ADMINISTER) ||
            hint(SecurityAction.CASH_CONFIGURE, PermissionVerb.ADMINISTER) ||
            listOf(SecurityAction.SETUP_RESULT_READ, SecurityAction.SETUP_RESULT_DELIVERY_ACKNOWLEDGE,
                SecurityAction.SETUP_BUSINESS_GO_LIVE,
                SecurityAction.SETUP_CHECKPOINTS_READ).any { hint(it) } ||
            listOf(SecurityAction.SETUP_CONFIGURATION_SETTLE, SecurityAction.SETUP_CATALOG_IMPORT_SETTLE,
                SecurityAction.SETUP_OPENING_SETTLE).any { hint(it, PermissionVerb.ADMINISTER) }) add(AppArea.SETUP)
        if (administrationAvailable && hint(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER)) add(AppArea.PEOPLE)
        if (administrationAvailable && hint(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER)) add(AppArea.DEVICES)
        }
    }
    val allowedWorkflows = buildSet {
        if (AppArea.CASHIER in areas) add(LocalWorkflow.CHECKOUT)
        if (AppArea.ORDERS in areas) {
            if (listOf(SecurityAction.ORDER_READ, SecurityAction.ORDER_HANDOFF,
                    SecurityAction.ORDER_REASSIGN, SecurityAction.ORDER_CREATE,
                    SecurityAction.ORDER_EDIT, SecurityAction.PAYMENT_CLASSIFICATION_CORRECT,
                    SecurityAction.CASH_REVIEW, SecurityAction.COLLECTION_BEGIN,
                    SecurityAction.COLLECTION_ATTEST, SecurityAction.COLLECTION_FINALIZE,
                    SecurityAction.COLLECTION_FINALIZE_ZERO).any { hint(it) }) {
                add(LocalWorkflow.ORDERS)
            }
            if (listOf(SecurityAction.RETURN_CLAIM, SecurityAction.RETURN_RECEIPT_LOOKUP,
                    SecurityAction.RETURN_ACCEPT, SecurityAction.CUSTOMER_RECEIPT_RECORD).any { hint(it) }) {
                add(LocalWorkflow.RETURNS)
            }
            if (hint(SecurityAction.FLOOR_READ) || hint(SecurityAction.FLOOR_CONFIGURE, PermissionVerb.ADMINISTER) ||
                hint(SecurityAction.KITCHEN_TASK)) {
                add(LocalWorkflow.FOOD)
            }
            if (hint(SecurityAction.KITCHEN_TASK)) add(LocalWorkflow.KITCHEN)
            if (hint(SecurityAction.ORDER_HANDOFF) || hint(SecurityAction.KITCHEN_TASK) || hint(SecurityAction.FLOOR_READ)) {
                add(LocalWorkflow.FULFILLMENT)
            }
            if (listOf(SecurityAction.CASH_REVIEW, SecurityAction.COLLECTION_RESOLVE,
                    SecurityAction.REFUND_RESOLVE, SecurityAction.ORDER_REASSIGN).any { hint(it) }) {
                add(LocalWorkflow.EXCEPTIONS)
            }
        }
        if (AppArea.DRAWER in areas) add(LocalWorkflow.CASH)
        if (AppArea.STOCK in areas) {
            add(LocalWorkflow.INVENTORY)
            if (hint(SecurityAction.PURCHASING_READ) || hint(SecurityAction.INVENTORY_ADJUST) ||
                hint(SecurityAction.PURCHASING_APPROVE)) {
                add(LocalWorkflow.RECEIVING)
            }
        }
        if (AppArea.CATALOG in areas) add(LocalWorkflow.CATALOG)
        if (AppArea.PURCHASING in areas) add(LocalWorkflow.PURCHASING)
        if (AppArea.REPORTS in areas) add(LocalWorkflow.REPORTS)
        if (AppArea.SETUP in areas) add(LocalWorkflow.SETUP)
        if (AppArea.PEOPLE in areas) add(LocalWorkflow.PEOPLE)
        if (AppArea.DEVICES in areas) add(LocalWorkflow.DEVICES)
    }
    val uiHints = LocalSessionUiHints(
        allowedWorkflows = allowedWorkflows,
        canAuthorCatalog = hint(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER) ||
            hint(SecurityAction.CATALOG_ACTIVATE),
        canViewOrderIncomingHandoff = hint(SecurityAction.ORDER_HANDOFF),
        canViewOrderManagerReview = hint(SecurityAction.ORDER_REASSIGN) || hint(SecurityAction.CASH_REVIEW),
        canReassignOrder = hint(SecurityAction.ORDER_REASSIGN),
        canCorrectPayment = hint(SecurityAction.CASH_REVIEW) || hint(SecurityAction.PAYMENT_CLASSIFICATION_CORRECT),
        canRecordCustomerReceipt = hint(SecurityAction.CUSTOMER_RECEIPT_RECORD),
        canViewCashClosedReview = hint(SecurityAction.CASH_REVIEW),
        canViewCashSafeAndTransfers = hint(SecurityAction.CASH_TRANSFER) || hint(SecurityAction.CASH_RECEIVE) ||
            hint(SecurityAction.CASH_REVIEW),
        canViewInventoryCosts = hint(SecurityAction.INVENTORY_COST_READ),
        canManageInventoryOpening = hint(SecurityAction.OPENING_INVENTORY_APPROVE, PermissionVerb.ADMINISTER) ||
            hint(SecurityAction.OPENING_INVENTORY_APPROVE) || hint(SecurityAction.INVENTORY_ADJUST),
        canConfigureWarehouse = hint(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER),
        canViewPurchasingDocuments = hint(SecurityAction.PURCHASING_DOCUMENT_READ),
        canManageSupplierCash = hint(SecurityAction.SUPPLIER_CASH_RESOLVE),
        canViewReturnCases = hint(SecurityAction.RETURN_CLAIM) || hint(SecurityAction.RETURN_ACCEPT),
        canViewReturnReceipts = hint(SecurityAction.RETURN_RECEIPT_LOOKUP) || hint(SecurityAction.CUSTOMER_RECEIPT_RECORD),
        canOpenSetupClosure = listOf(
            SecurityAction.SETUP_RESULT_READ,
            SecurityAction.SETUP_RESULT_DELIVERY_ACKNOWLEDGE,
            SecurityAction.SETUP_BUSINESS_GO_LIVE,
            SecurityAction.SETUP_CHECKPOINTS_READ,
        ).any { hint(it) } || listOf(
            SecurityAction.SETUP_CONFIGURATION_SETTLE,
            SecurityAction.SETUP_CATALOG_IMPORT_SETTLE,
            SecurityAction.SETUP_OPENING_SETTLE,
        ).any { hint(it, PermissionVerb.ADMINISTER) },
        canReceiveDelivery = hint(SecurityAction.INVENTORY_ADJUST) || hint(SecurityAction.PURCHASING_APPROVE),
    )
    return SessionDisplayContext(policy.actorId, policy.scope.companyId, policy.scope.branchId,
        login.value, labels.companyName, labels.branchName, areas,
        workspaceMode = workspaceMode, branchCurrency = labels.branchCurrency, uiHints = uiHints)
}
