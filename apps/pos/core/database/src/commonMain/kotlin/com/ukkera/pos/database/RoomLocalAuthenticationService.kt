package com.ukkera.pos.database

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore

/**
 * Provisioned LOCAL authentication. Every success follows real protected Room COMMIT + outer
 * cleanup. Password work holds no writer. F35 unborrowed/non-reentrant entry is a composition
 * precondition; the grouped endpoint establishes its own request lineage, not this primitive.
 * There is no cloud, default identity, in-memory registry or expired-refresh fallback.
 */
internal class RoomLocalAuthenticationService(
    private val scope: BranchScope,
    private val store: RoomLocalSecurityStore,
    private val authorization: RoomCurrentLocalAuthorizationSource,
    private val peers: RoomLocalAccessPeerSource,
    private val passwords: LocalPasswordHasher,
    private val entropy: LocalAuthenticationEntropy,
    maximumConcurrentAuthentication: Int,
) : LocalAuthenticationService {
    private val slots = Semaphore(maximumConcurrentAuthentication)
    init { check(authorization.belongsTo(store)) }

    private fun logSignInDenied(bucket: String, hasDevice: Boolean, signInMark: kotlin.time.TimeMark) {
        PosDiag.warn(
            component = "rpc.master.auth",
            event = "sign_in_denied",
            fields = mapOf(
                "reason" to bucket,
                "hasDevice" to hasDevice.toString(),
                "elapsedMs" to signInMark.elapsedNow().inWholeMilliseconds.toString(),
            ),
        )
    }

    override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray,
        explicitDeviceMove: Boolean): LocalAuthenticationResult {
        val signInMark = TimeSource.Monotonic.markNow()
        var hasDevice = false
        var logged = false
        fun recordDenied(bucket: String, result: LocalAuthenticationResult): LocalAuthenticationResult {
            logged = true
            logSignInDenied(bucket, hasDevice, signInMark)
            return result
        }
        val outcome = bounded(LocalAuthenticationResult.Unavailable, LocalAuthenticationResult.StorageUncertain, busy()) {
            fun unavailableResult(bucket: String = "internal_unavailable"): LocalAuthenticationResult {
                reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PRINCIPAL, IllegalStateException())
                return recordDenied(bucket, LocalAuthenticationResult.Unavailable)
            }
            if (password.size !in 4..1024) return@bounded recordDenied("password_length", refused())
            val ownedPassword = password.copyOf()
            var material: LocalAuthenticationTokenMaterial? = null
            try {
                val peer = capturePeer(connectionId)
                if (peer == null) return@bounded recordDenied("peer_unavailable", refused())
                hasDevice = true
                val attemptId = freshAuthenticationId(entropy)
                var preCaptureReason = "internal_unavailable"
                val captured = writer {
                    val (configuration, throttle) = store.readOnlyTransaction { transaction ->
                        transaction.withSettledAuthReads {
                            val resolution = transaction.resolveSignInDependenciesWithReason(scope, peer.deviceId, login)
                            val snapshot = when (resolution) {
                                is RoomLocalSecurityTransaction.SignInDependencyResolution.Found -> resolution.snapshot
                                is RoomLocalSecurityTransaction.SignInDependencyResolution.Missing -> {
                                    preCaptureReason = resolution.reason.bucket
                                    return@withSettledAuthReads null
                                }
                            }
                            val device = snapshot.admission
                            if (!device.admitted) {
                                preCaptureReason = "device_not_admitted"
                                return@withSettledAuthReads null
                            }
                            if (!peer.matchesAdmission(device)) {
                                preCaptureReason = "device_mismatch"
                                return@withSettledAuthReads null
                            }
                            if (!peer.isCurrent()) {
                                preCaptureReason = "peer_unavailable"
                                return@withSettledAuthReads null
                            }
                            val config = snapshot.configuration
                            if (config == null) {
                                preCaptureReason = "login_not_found"
                                return@withSettledAuthReads null
                            }
                            val throttleStore = RoomPersistentThrottleStore.captureFromSnapshot(
                                store, transaction, snapshot, scope, config.actorId, peer.deviceId, attemptId, config,
                            )
                            if (throttleStore == null) {
                                preCaptureReason = if (!snapshot.account.state.enabled || snapshot.account.credential == null) {
                                    "account_inactive"
                                } else {
                                    "throttle_unavailable"
                                }
                                return@withSettledAuthReads null
                            }
                            config to throttleStore
                        }
                    } ?: return@writer null
                    val reservation = throttle.reserve(observe().moment)
                    PasswordAttempt(configuration, throttle, reservation)
                } ?: return@bounded recordDenied(preCaptureReason, refused())
                val allowed = captured.reservation as? ThrottleReservation.Allowed
                    ?: return@bounded if ((captured.reservation as ThrottleReservation.Denied).reason in setOf(
                        ThrottleDenial.DELAYED, ThrottleDenial.ATTEMPT_IN_PROGRESS)) {
                        recordDenied("throttle_locked", LocalAuthenticationResult.Denied(LocalAuthenticationDenial.THROTTLED))
                    } else unavailableResult("throttle_unavailable")
                val verified = captured.throttle.verifyPassword(passwords, ownedPassword)
                if (verified !is PasswordVerificationResult.Match) {
                    val outcome = if (verified is PasswordVerificationResult.Mismatch) CredentialAttemptOutcome.MISMATCH
                        else CredentialAttemptOutcome.VERIFIER_UNAVAILABLE
                    val completed = writer { captured.throttle.complete(allowed.permit, outcome, observe().moment) }
                    return@bounded if (completed is ThrottleCompletion.Persisted && outcome == CredentialAttemptOutcome.MISMATCH) {
                        recordDenied("password_mismatch", refused())
                    } else if (completed is ThrottleCompletion.Persisted && verified is PasswordVerificationResult.Unavailable &&
                        verified.reason == PasswordFailure.HASHER_BUSY) {
                        recordDenied("hasher_busy", busy())
                    } else if (completed is ThrottleCompletion.Persisted && verified is PasswordVerificationResult.Unavailable &&
                        verified.reason == PasswordFailure.INVALID_INPUT) {
                        recordDenied("password_invalid_input", refused())
                    } else unavailableResult("verifier_unavailable")
                }
                val generated = LocalAuthenticationTokenMaterial(entropy)
                material = generated
                val eventId = freshAuthenticationId(entropy)
                val committed = writer {
                    val completion = captured.throttle.completeAndApplyWithSnapshot(allowed.permit, observe().moment) { transaction, snapshot ->
                        val admission = snapshot.admission
                        if (!admission.admitted || !peer.matchesAdmission(admission) || !peer.isCurrent()) transaction.refuse()
                        val policy = snapshot.policy
                        val result = issue(transaction, captured.configuration, policy, admission, generated,
                            explicitDeviceMove = explicitDeviceMove, previous = null, eventId = eventId,
                            knownAccount = snapshot.account)
                        if (result is AuthenticationCommit.Issued) {
                            transaction.historyPurpose(RuntimeWritePurposeV2.SESSION_ISSUE,result.value.access.actorId,eventId)
                            transaction.attachAuthenticationFrame(RoomLocalAuthenticationFrame.session(authorization,peer,currentCoroutineContext(),result.value))
                            transaction.ensureAuthorizationHealthy()
                            if (!peer.isCurrent()) transaction.refuse()
                            val final = observe()
                            if (!captured.throttle.attemptValidAt(final.moment) || !result.value.eligible(final)) transaction.refuse()
                        }
                        result
                    }
                    when (completion) {
                        is RoomThrottleApplication.Applied -> {
                            val value = completion.value
                            if (value is AuthenticationCommit.Issued && !finish(peer, value.value)) null else value
                        }
                        RoomThrottleApplication.Denied -> null
                    }
                }
                when (committed) {
                    is AuthenticationCommit.Issued -> publish(generated, committed.value)
                    is AuthenticationCommit.Denied -> {
                        val bucket = when (committed.reason) {
                            LocalAuthenticationDenial.SESSION_LIMIT -> "session_limit"
                            LocalAuthenticationDenial.EXPLICIT_DEVICE_MOVE_REQUIRED -> "device_move_required"
                            LocalAuthenticationDenial.THROTTLED -> "throttle_locked"
                            LocalAuthenticationDenial.SERVICE_BUSY -> "service_busy"
                            LocalAuthenticationDenial.AUTHENTICATION_REFUSED -> "commit_refused"
                        }
                        recordDenied(bucket, LocalAuthenticationResult.Denied(committed.reason))
                    }
                    null -> unavailableResult("internal_unavailable")
                }
            } finally {
                ownedPassword.fill('\u0000')
                material?.close()
            }
        }
        if (!logged && outcome !is LocalAuthenticationResult.Authenticated) {
            val bucket = when (outcome) {
                is LocalAuthenticationResult.Denied -> when (outcome.reason) {
                    LocalAuthenticationDenial.SERVICE_BUSY -> "service_busy"
                    LocalAuthenticationDenial.SESSION_LIMIT -> "session_limit"
                    LocalAuthenticationDenial.EXPLICIT_DEVICE_MOVE_REQUIRED -> "device_move_required"
                    LocalAuthenticationDenial.THROTTLED -> "throttle_locked"
                    LocalAuthenticationDenial.AUTHENTICATION_REFUSED -> "authentication_refused"
                }
                LocalAuthenticationResult.StorageUncertain -> "storage_uncertain"
                LocalAuthenticationResult.Unavailable -> "internal_unavailable"
                is LocalAuthenticationResult.Authenticated -> "ok"
            }
            logSignInDenied(bucket, hasDevice, signInMark)
        }
        return outcome
    }

    override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult = bounded(LocalAuthenticationResult.Unavailable, LocalAuthenticationResult.StorageUncertain, busy()) {
        val bearer = credentials.bearer.useBytes(LocalAuthenticationBearer::parse) ?: return@bounded refused()
        var material: LocalAuthenticationTokenMaterial? = null
        try {
            if (!bearer.refresh) return@bounded refused()
            val peer = capturePeer(credentials.connectionId) ?: return@bounded refused()
            val generated = LocalAuthenticationTokenMaterial(entropy)
            material = generated
            val eventId = freshAuthenticationId(entropy)
            val committed = writer {
                val result = store.transaction { transaction ->
                    val old = readSession(transaction, bearer, peer) ?: return@transaction null
                    val previous = old.refresh ?: return@transaction null
                    if (!LocalRefreshEligibility.matchesCurrentFacts(previous, old.access, old.account, old.admission,
                            old.configuration, observe().publicValue())) return@transaction null
                    val next = transaction.withCurrentFrameAuthReads {
                        issue(transaction, old.configuration, old.policy, old.admission, generated,
                            explicitDeviceMove = false, previous = previous, eventId = eventId,
                            knownAccount = old.account)
                    }
                    if (next is AuthenticationCommit.Issued) {
                        transaction.ensureAuthorizationHealthy()
                        if (!peer.isCurrent() || !next.value.eligible(observe())) transaction.refuse()
                        transaction.historyPurpose(RuntimeWritePurposeV2.SESSION_REFRESH,next.value.access.actorId,eventId)
                        transaction.attachAuthenticationFrame(RoomLocalAuthenticationFrame.session(authorization,peer,currentCoroutineContext(),next.value))
                    }
                    next
                }
                if (result is AuthenticationCommit.Issued && !finish(peer, result.value)) null else result
            }
            when (committed) {
                is AuthenticationCommit.Issued -> publish(generated, committed.value)
                is AuthenticationCommit.Denied -> LocalAuthenticationResult.Denied(committed.reason)
                null -> refused()
            }
        } finally { bearer.close(); material?.close() }
    }

    override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult = bounded(LocalSessionViewResult.Unavailable, LocalSessionViewResult.StorageUncertain, LocalSessionViewResult.Busy) {
        store.database.runtimeHistoryOwner?.originalCustody?.requireUnborrowedRoomEntry()
        val genAtStart = store.currentRamSessionGeneration()
        if (genAtStart >= 0L && store.isProtectionQualifiedForRamFastPath()) {
            val digest = credentials.bearer.useBytes(::sha256)
            val peer = capturePeer(credentials.connectionId)
            if (peer != null && peer.isCurrent()) {
                val cached = store.lookupRamVerifiedSession(
                    connectionId = credentials.connectionId,
                    bearerDigest = digest,
                    expectedScope = scope,
                    peer = peer,
                    observe = ::observe,
                )
                if (cached != null &&
                    peer.isCurrent() &&
                    store.isProtectionQualifiedForRamFastPath() &&
                    store.currentRamSessionGeneration() == cached.historyGeneration
                ) {
                    return@bounded LocalSessionViewResult.Current(cached.view)
                }
            }
        }
        val genBefore = store.currentRamSessionGeneration()
        val current = readCurrentAuthentication(credentials, settledReadOnly = true) ?: return@bounded LocalSessionViewResult.Denied
        val view = current.issued.view()
        if (genBefore >= 0L && store.currentRamSessionGeneration() == genBefore && current.peer.isCurrent()) {
            val access = current.issued.access
            val refresh = current.issued.refresh
            val digest = credentials.bearer.useBytes(::sha256)
            val identity = VerifiedLocalIdentity(
                access.actorId, access.scope, access.deviceId, access.sessionId,
                access.generation, access.admissionRevisionAtIssue, access.authenticationPurpose,
            )
            store.putRamVerifiedSession(
                credentials.connectionId,
                digest,
                RoomLocalSecurityStore.RamVerifiedSessionEntry(
                    historyGeneration = genBefore,
                    view = view,
                    identity = identity,
                    issuedAtElapsedMillis = access.issuedAt.elapsedMillis,
                    accessExpiresAtElapsedMillis = access.expiresAtElapsedMillis,
                    workExpiresAtElapsedMillis = refresh.expiresAtElapsedMillis,
                    bootId = access.issuedAt.bootId,
                    issuerContextId = access.issuerContextId,
                    peerPublicKeyIdentifier = current.peer.publicKeyIdentifier,
                    peerPublicFingerprint = current.peer.publicFingerprint,
                ),
            )
        }
        LocalSessionViewResult.Current(view)
    }

    /** Same actual token/session operation as current(), with a sealed identity and its
     * original access/work ceiling from that ONE protected read. Uses the exact same
     * generation-fenced, peer-bound, monotonic-clock-checked Tier 2A RAM fast path as
     * current() when qualified, populating it on miss. */
    internal suspend fun authenticateRpcBinding(credentials: LocalGatewayCredentials): RoomRpcBindingResult =
        bounded(RoomRpcBindingResult.Unavailable, RoomRpcBindingResult.StorageUncertain, RoomRpcBindingResult.Busy) {
            store.database.runtimeHistoryOwner?.originalCustody?.requireUnborrowedRoomEntry()
            val genAtStart = store.currentRamSessionGeneration()
            if (genAtStart >= 0L && store.isProtectionQualifiedForRamFastPath()) {
                val digest = credentials.bearer.useBytes(::sha256)
                val peer = capturePeer(credentials.connectionId)
                if (peer != null && peer.isCurrent()) {
                    val cached = store.lookupRamVerifiedSession(
                        connectionId = credentials.connectionId,
                        bearerDigest = digest,
                        expectedScope = scope,
                        peer = peer,
                        observe = ::observe,
                    )
                    if (cached != null &&
                        peer.isCurrent() &&
                        store.isProtectionQualifiedForRamFastPath() &&
                        store.currentRamSessionGeneration() == cached.historyGeneration
                    ) {
                        val cachedFactory = TrustedPrincipalFactory(object : PrincipalVerifier by DenyAllPrincipalVerifier {
                            override suspend fun verifyLocal(actual: LocalGatewayCredentials): VerifiedLocalIdentity? {
                                check(actual === credentials)
                                return cached.identity
                            }
                        })
                        val cachedPrincipal = cachedFactory.authenticateLocal(credentials)
                        if (cachedPrincipal != null) {
                            currentCoroutineContext().ensureActive()
                            val began = TimeSource.Monotonic.markNow()
                            val observed = observe()
                            if (peer.isCurrent() &&
                                store.isProtectionQualifiedForRamFastPath() &&
                                store.currentRamSessionGeneration() == cached.historyGeneration &&
                                cached.matchesObservation(observed, cached.historyGeneration, peer)
                            ) {
                                val expiresAt = minOf(cached.accessExpiresAtElapsedMillis, cached.workExpiresAtElapsedMillis)
                                val remaining = expiresAt - observed.moment.elapsedMillis
                                if (remaining > 0L) {
                                    return@bounded RoomRpcBindingResult.Authenticated(
                                        RoomRpcBindingIdentity(
                                            cachedPrincipal,
                                            remaining,
                                            began,
                                            LocalMasterRpcSessionExpiryWindow(
                                                observed.issuerContextId,
                                                observed.moment.bootId,
                                                expiresAt,
                                            ),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val genBefore = store.currentRamSessionGeneration()
            var captured: CurrentAuthentication? = null
            val factory = TrustedPrincipalFactory(object : PrincipalVerifier by DenyAllPrincipalVerifier {
                override suspend fun verifyLocal(actual: LocalGatewayCredentials): VerifiedLocalIdentity? {
                    check(actual === credentials)
                    val current = readCurrentAuthentication(actual, settledReadOnly = true) ?: return null
                    captured = current
                    val access = current.issued.access
                    return VerifiedLocalIdentity(access.actorId, access.scope, access.deviceId, access.sessionId,
                        access.generation, access.admissionRevisionAtIssue, access.authenticationPurpose)
                }
            })
            val principal = factory.authenticateLocal(credentials) ?: return@bounded RoomRpcBindingResult.Denied
            val current = checkNotNull(captured)
            currentCoroutineContext().ensureActive()
            // Native outer cleanup has returned. Check the exact peer and qualified
            // clock again before publishing even this identity-only, one-use DATA.
            val began = TimeSource.Monotonic.markNow()
            val observed = observe()
            if (!current.peer.isCurrent() || !current.issued.eligible(observed)) return@bounded RoomRpcBindingResult.Denied
            val access = current.issued.access
            val refresh = current.issued.refresh
            if (access.issuedAt.bootId != observed.moment.bootId || refresh.workStartedAt.bootId != observed.moment.bootId)
                return@bounded RoomRpcBindingResult.Denied
            if (genBefore >= 0L && store.currentRamSessionGeneration() == genBefore && current.peer.isCurrent()) {
                val digest = credentials.bearer.useBytes(::sha256)
                val identity = VerifiedLocalIdentity(
                    access.actorId, access.scope, access.deviceId, access.sessionId,
                    access.generation, access.admissionRevisionAtIssue, access.authenticationPurpose,
                )
                store.putRamVerifiedSession(
                    credentials.connectionId,
                    digest,
                    RoomLocalSecurityStore.RamVerifiedSessionEntry(
                        historyGeneration = genBefore,
                        view = current.issued.view(),
                        identity = identity,
                        issuedAtElapsedMillis = access.issuedAt.elapsedMillis,
                        accessExpiresAtElapsedMillis = access.expiresAtElapsedMillis,
                        workExpiresAtElapsedMillis = refresh.expiresAtElapsedMillis,
                        bootId = access.issuedAt.bootId,
                        issuerContextId = access.issuerContextId,
                        peerPublicKeyIdentifier = current.peer.publicKeyIdentifier,
                        peerPublicFingerprint = current.peer.publicFingerprint,
                    ),
                )
            }
            val expiresAt = minOf(access.expiresAtElapsedMillis, refresh.expiresAtElapsedMillis)
            val remaining = expiresAt - observed.moment.elapsedMillis
            if (remaining <= 0) RoomRpcBindingResult.Denied
            else RoomRpcBindingResult.Authenticated(
                RoomRpcBindingIdentity(
                    principal,
                    remaining,
                    began,
                    LocalMasterRpcSessionExpiryWindow(observed.issuerContextId, observed.moment.bootId, expiresAt),
                ),
            )
        }

    private suspend fun readCurrentAuthentication(credentials: LocalGatewayCredentials,
        settledReadOnly: Boolean = false): CurrentAuthentication? {
        val bearer = credentials.bearer.useBytes(LocalAuthenticationBearer::parse) ?: return null
        try {
            if (bearer.refresh) return null
            val peer = capturePeer(credentials.connectionId) ?: return null
            return readOnlyWriter {
                val value = store.readOnlyTransaction { transaction ->
                    val currentCut = if (settledReadOnly) transaction.settledCurrentAuthenticationCut() else null
                    val current = readSession(transaction, bearer, peer) ?: return@readOnlyTransaction null
                    val issued = current.projection() ?: return@readOnlyTransaction null
                    transaction.ensureAuthorizationHealthy()
                    if (!peer.isCurrent() || !issued.eligible(observe())) return@readOnlyTransaction null
                    transaction.attachAuthenticationFrame(
                        RoomLocalAuthenticationFrame.session(authorization, peer, currentCoroutineContext(), issued, currentCut),
                    )
                    issued
                } ?: return@readOnlyWriter null
                if (!finish(peer, value)) return@readOnlyWriter null
                CurrentAuthentication(value, peer)
            }
        } finally { bearer.close() }
    }

    override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = bounded(LocalSignOutResult.Unavailable, LocalSignOutResult.StorageUncertain, LocalSignOutResult.Busy) {
        val bearer = credentials.bearer.useBytes(LocalAuthenticationBearer::parse) ?: return@bounded LocalSignOutResult.Denied
        try {
            val peer = capturePeer(credentials.connectionId) ?: return@bounded LocalSignOutResult.Denied
            val eventId = freshAuthenticationId(entropy)
            val result = writer {
                val revoked = store.transaction { transaction ->
                    val (access, account, session) = transaction.withSettledAuthReads {
                        // Expired access/work/service contexts may ONLY revoke that original identity.
                        val access = transaction.readIssuance(scope, bearer.sessionId) ?: return@withSettledAuthReads null
                        val refresh = if (bearer.refresh) transaction.readRefresh(scope, bearer.sessionId) else null
                        if (!bearer.matches(access, refresh) || access.deviceId != peer.deviceId) return@withSettledAuthReads null
                        val device = transaction.readAdmission(scope, peer.deviceId) ?: return@withSettledAuthReads null
                        if (!device.admitted || !peer.matchesAdmission(device) || !peer.isCurrent()) return@withSettledAuthReads null
                        val account = transaction.readProtectedAccount(scope, access.actorId) ?: return@withSettledAuthReads null
                        val session = account.state.sessions.singleOrNull { it.sessionId == access.sessionId }
                            ?: transaction.readSessionArchive(scope, access.sessionId)?.session ?: return@withSettledAuthReads null
                        if (session.actorId != access.actorId || session.deviceId != peer.deviceId || session.generation != access.generation ||
                            session.authenticationPurpose != AuthenticationPurpose.INTERACTIVE) return@withSettledAuthReads null
                        Triple(access, account, session)
                    } ?: return@transaction false
                    if (session.status == SessionStatus.ACTIVE) {
                        transaction.withCurrentFrameAuthReads {
                            val now = observe()
                            val history = transaction.beginHistoryAuthentication(scope, access.actorId, peer.deviceId, eventId,
                                RuntimeAuthenticationActionV1.LOGOUT, now, null, session.sessionId, false)
                            val transition = LocalSessions.revoke(account.state, session.sessionId) as? SessionTransition.Applied ?: transaction.refuse()
                            if (!transaction.replaceAccount(account.state.revision, transition.state)) transaction.refuse()
                            transaction.insertAuthEvent(LocalAuthEvent(scope, eventId, LocalAuthEventKind.LOGGED_OUT, access.actorId,
                                access.actorId, access.sessionId, transition.state.revision, now.moment, null))
                            transaction.completeHistoryAuthentication(history)
                        }
                    }
                    transaction.historyPurpose(RuntimeWritePurposeV2.SESSION_LOGOUT,access.actorId,eventId)
                    transaction.attachAuthenticationFrame(RoomLocalAuthenticationFrame.logout(authorization,peer,currentCoroutineContext(),access))
                    transaction.ensureAuthorizationHealthy()
                    if (!peer.isCurrent()) transaction.refuse()
                    observe()
                    true
                }
                if (revoked) {
                    if (!peer.isCurrent()) return@writer LocalSignOutResult.Unavailable
                    observe()
                }
                if (revoked) LocalSignOutResult.Revoked else LocalSignOutResult.Denied
            }
            result
        } finally { bearer.close() }
    }

    private suspend fun issue(transaction: RoomLocalSecurityTransaction, configuration: LocalAuthConfiguration,
        policy: ActivatedLocalPolicy, admission: LocalDeviceAdmission, material: LocalAuthenticationTokenMaterial,
        explicitDeviceMove: Boolean, previous: LocalRefreshIssuance?, eventId: DomainId,
        knownAccount: ProtectedLocalAccount? = null): AuthenticationCommit {
        val now = observe()
        val history = transaction.beginHistoryAuthentication(scope, configuration.actorId, admission.deviceId, eventId,
            if (previous == null) RuntimeAuthenticationActionV1.SIGN_IN else RuntimeAuthenticationActionV1.REFRESH,
            now, material.sessionId, previous?.sessionId, explicitDeviceMove)
        val afterRetire = if (previous == null) {
            transaction.retireUnusableInteractiveSessions(scope, configuration.actorId, now, knownAccount)
        } else knownAccount
        val account = transaction.archiveRevokedSessionsAccount(scope, configuration.actorId, now.moment, afterRetire)
        val state = account.state
        val transition = if (previous == null) LocalSessions.signIn(state, material.sessionId, admission.deviceId,
            policy.sessionPolicy, explicitDeviceMove) else LocalSessions.rotate(state, previous.sessionId, material.sessionId)
        if (transition is SessionTransition.Denied) {
            transaction.completeHistoryAuthentication(history, denial = transition.reason)
            return AuthenticationCommit.Denied(when (transition.reason) {
                SessionTransitionDenial.EXPLICIT_DEVICE_MOVE_REQUIRED -> LocalAuthenticationDenial.EXPLICIT_DEVICE_MOVE_REQUIRED
                SessionTransitionDenial.SESSION_LIMIT -> LocalAuthenticationDenial.SESSION_LIMIT
                else -> LocalAuthenticationDenial.AUTHENTICATION_REFUSED
            })
        }
        transition as SessionTransition.Applied
        if (account.credential == null) transaction.refuse()
        val session = checkNotNull(transition.newSession)
        val start = previous?.workStartedAt ?: now.moment
        val workMillis = previous?.workLifetimeMillis ?: configuration.tokens.workLifetimeMillis
        if (workMillis > Long.MAX_VALUE - start.elapsedMillis) transaction.refuse()
        val workEnd = start.elapsedMillis + workMillis
        if (start.bootId != now.moment.bootId || now.moment.elapsedMillis >= workEnd) transaction.refuse()
        val accessMillis = minOf(configuration.tokens.accessLifetimeMillis, workEnd - now.moment.elapsedMillis)
        val access = LocalAccessIssuance(scope, session.actorId, session.sessionId, session.deviceId, session.generation,
            account.credentialRevision, admission.revision, now.issuerContextId, now.moment, accessMillis, material.accessHash)
        val refresh = LocalRefreshIssuance(scope, session.actorId, session.sessionId, session.deviceId, session.generation,
            account.credentialRevision, admission.revision, configuration.revision, now.issuerContextId, now.moment,
            previous?.originalSessionId ?: session.sessionId, start, workMillis, material.refreshHash)
        val event = LocalAuthEvent(scope, eventId,
            if (previous == null) LocalAuthEventKind.SIGNED_IN else LocalAuthEventKind.REFRESHED,
            session.actorId, session.actorId, session.sessionId, transition.state.revision, now.moment, null)
        if (!transaction.commitIssuedSession(state.revision, account, transition.state, access, refresh, event)) transaction.refuse()
        transaction.completeHistoryAuthentication(history, access = access, refresh = refresh)
        return AuthenticationCommit.Issued(IssuedAuthentication(access, refresh, transition.state, account.credentialRevision,
            admission, configuration, policy))
    }

    private suspend fun readSession(transaction: RoomLocalSecurityTransaction, bearer: LocalAuthenticationBearer,
        peer: RoomLocalAccessPeerBinding): AuthenticationSession? = transaction.withSettledAuthReads {
        val (access, refresh) = if (bearer.refresh) {
            val access = transaction.readIssuance(scope, bearer.sessionId) ?: return@withSettledAuthReads null
            access to transaction.readRefresh(scope, bearer.sessionId)
        } else transaction.readAuthenticationIssuances(scope, bearer.sessionId) ?: return@withSettledAuthReads null
        if (access.deviceId != peer.deviceId || !bearer.matches(access, refresh)) return@withSettledAuthReads null
        val (admission, accountTriple) = transaction.readAuthenticationAdmissionAndAccount(scope, peer.deviceId, access.actorId)
            ?: return@withSettledAuthReads null
        if (!admission.admitted || !peer.matchesAdmission(admission) || !peer.isCurrent()) return@withSettledAuthReads null
        val (account, configuration, policy) = accountTriple
        AuthenticationSession(access, refresh, account, admission, configuration, policy)
    }
    private suspend fun capturePeer(id: DomainId): RoomLocalAccessPeerBinding? = peers.capture(id)?.takeIf {
        it.scope == scope && it.connectionId == id && it.isCurrent()
    }
    private suspend fun observe(): RoomLocalAuthorizationObservation = authorization.observeCurrent(currentCoroutineContext())
    private suspend fun finish(peer: RoomLocalAccessPeerBinding, issued: IssuedAuthentication): Boolean {
        currentCoroutineContext().ensureActive()
        // Ordinary disconnection/expiry withholds the result, but does not poison healthy Room.
        return peer.isCurrent() && issued.eligible(observe())
    }
    private suspend fun <T> writer(block: suspend () -> T): T = localSecurityLane(store.database) { block() }
    private suspend fun <T> readOnlyWriter(block: suspend () -> T): T = localSecurityReadOnlyLane(store.database) { block() }
    private suspend fun publish(material: LocalAuthenticationTokenMaterial, issued: IssuedAuthentication): LocalAuthenticationResult {
        currentCoroutineContext().ensureActive()
        val tokens = material.publish(issued.view())
        try { currentCoroutineContext().ensureActive() }
        catch (failure: Throwable) { tokens.destroy(); throw failure }
        return LocalAuthenticationResult.Authenticated(tokens)
    }
    private suspend fun <T> bounded(unavailable: T, uncertain: T, busy: T, block: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        if (!slots.tryAcquire()) return busy
        return try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: RoomLocalAccessVerificationBusy) {
            currentCoroutineContext().ensureActive()
            busy
        }
        catch (failure: RoomLocalStorageUncertain) {
            currentCoroutineContext().ensureActive()
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PRINCIPAL, failure)
            uncertain
        }
        catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.PRINCIPAL, failure)
            unavailable
        }
        finally { slots.release() }
    }
}

private fun refused(): LocalAuthenticationResult = LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)
private fun busy(): LocalAuthenticationResult = LocalAuthenticationResult.Denied(LocalAuthenticationDenial.SERVICE_BUSY)
private class PasswordAttempt(val configuration: LocalAuthConfiguration, val throttle: RoomPersistentThrottleStore, val reservation: ThrottleReservation)
private class CurrentAuthentication(val issued: IssuedAuthentication, val peer: RoomLocalAccessPeerBinding)
private sealed interface AuthenticationCommit {
    class Issued(val value: IssuedAuthentication) : AuthenticationCommit
    class Denied(val reason: LocalAuthenticationDenial) : AuthenticationCommit
}
private class AuthenticationSession(val access: LocalAccessIssuance, val refresh: LocalRefreshIssuance?, val account: ProtectedLocalAccount,
    val admission: LocalDeviceAdmission, val configuration: LocalAuthConfiguration, val policy: ActivatedLocalPolicy) {
    fun projection(): IssuedAuthentication? {
        if (account.credential == null) return null
        val refresh = refresh ?: return null
        if (refresh.sessionId != access.sessionId || refresh.actorId != access.actorId || refresh.scope != access.scope ||
            refresh.deviceId != access.deviceId || refresh.generation != access.generation || refresh.issuedAt != access.issuedAt ||
            refresh.issuerContextId != access.issuerContextId || refresh.credentialRevisionAtIssue != access.credentialRevisionAtIssue ||
            refresh.admissionRevisionAtIssue != access.admissionRevisionAtIssue || refresh.configurationRevisionAtIssue != configuration.revision) return null
        return IssuedAuthentication(access, refresh, account.state, account.credentialRevision, admission, configuration, policy)
    }
}
/** No password/verifier escapes the transaction in a successful projection. */
internal class IssuedAuthentication(val access: LocalAccessIssuance, val refresh: LocalRefreshIssuance,
    val account: LocalAccountSessionState, val credentialRevision: com.ukkera.pos.types.Revision,
    val admission: LocalDeviceAdmission, val configuration: LocalAuthConfiguration, val policy: ActivatedLocalPolicy) {
    fun eligible(observed: RoomLocalAuthorizationObservation): Boolean = LocalAccessEligibility.matchesCurrentFacts(
        VerifiedLocalIdentity(access.actorId, access.scope, access.deviceId, access.sessionId, access.generation,
            access.admissionRevisionAtIssue, AuthenticationPurpose.INTERACTIVE), access, account, credentialRevision, true,
        admission, observed.issuerContextId, observed.moment) && observed.moment.elapsedMillis < refresh.expiresAtElapsedMillis
    fun view(): LocalSessionView = LocalSessionView(access.actorId, access.scope, access.deviceId, access.sessionId, access.generation,
        configuration.login, policy, MonotonicMoment(access.issuedAt.bootId, access.expiresAtElapsedMillis),
        MonotonicMoment(refresh.workStartedAt.bootId, refresh.expiresAtElapsedMillis))
}
