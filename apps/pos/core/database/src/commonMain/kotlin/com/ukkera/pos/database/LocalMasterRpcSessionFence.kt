package com.ukkera.pos.database

import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.ProtectedLocalAccount
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.SessionStatus
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.rpc.RpcApplicationSession
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Opaque observation belonging to one private original-Host registration. */
public class LocalMasterRpcSessionEpoch internal constructor(
    private val fence: LocalMasterRpcSessionFence,
    private val origin: Any,
    private val epoch: Long,
) {
    internal fun matches(fence: LocalMasterRpcSessionFence, origin: Any, epoch: Long): Boolean =
        this.fence === fence && this.origin === origin && this.epoch == epoch

    override fun toString(): String = "LocalMasterRpcSessionEpoch([REDACTED])"
}

/** Inert original binding metadata; construction never authenticates a principal. */
internal data class LocalMasterRpcSessionIdentity(
    val scope: BranchScope,
    val actorId: DomainId,
    val deviceId: DomainId,
    val sessionId: DomainId,
    val generation: SessionGeneration,
    val admissionRevision: Revision,
    val purpose: AuthenticationPurpose,
)

/** Actual retained resource session; SDK activity and pure retirement are separate boundaries. */
internal class LocalMasterRpcResourceSession(
    internal val identity: LocalMasterRpcSessionIdentity,
    internal val session: RpcApplicationSession,
    private val retained: MutableStateFlow<Boolean>,
    private val denied: MutableStateFlow<Boolean>,
) {
    /** SDK activity samples its own clock. Never call this after the protected final clock. */
    internal fun current(): Boolean {
        if (!stateCurrent()) return false
        if (!session.isActive) retained.value = false
        return stateCurrent()
    }

    /** Pure irreversible POS retirement only; no SDK getter, clock or callback. */
    internal fun stateCurrent(): Boolean = !denied.value && retained.value

    /** Complete immutable identity comparison only, never authentication or permission.
     * The endpoint supplies its freshly verified principal after the actual queue wait. */
    internal fun matchesOriginal(principal: LocalEmployeePrincipal): Boolean =
        principal.authenticationPurpose == AuthenticationPurpose.INTERACTIVE && principal.authenticationPurpose == identity.purpose &&
            principal.scope == identity.scope && principal.actorId == identity.actorId && principal.deviceId == identity.deviceId &&
            principal.sessionId == identity.sessionId && principal.sessionGeneration == identity.generation &&
            principal.admissionRevision == identity.admissionRevision
}

/** Exact admitted device for a private authentication exchange, never an employee grant. */
internal data class LocalMasterRpcExchangeDeviceIdentity(
    val scope: BranchScope,
    val deviceId: DomainId,
    val admissionRevision: Revision,
)

/** Explicit effects of the audited protected mutation paths, not permission/resource grants. */
internal sealed interface LocalMasterRpcSessionInvalidation {
    fun invalidates(identity: LocalMasterRpcSessionIdentity): Boolean
    fun invalidatesExchange(identity: LocalMasterRpcExchangeDeviceIdentity): Boolean
    fun invalidatesResource(identity: LocalMasterRpcSessionIdentity): Boolean = invalidates(identity)

    data object All : LocalMasterRpcSessionInvalidation {
        override fun invalidates(identity: LocalMasterRpcSessionIdentity): Boolean = true
        override fun invalidatesExchange(identity: LocalMasterRpcExchangeDeviceIdentity): Boolean = true
    }
    data object None : LocalMasterRpcSessionInvalidation {
        override fun invalidates(identity: LocalMasterRpcSessionIdentity): Boolean = false
        override fun invalidatesExchange(identity: LocalMasterRpcExchangeDeviceIdentity): Boolean = false
    }

    /** A changed activated policy fences private business output, not identity/status. */
    class Policy(val scope: BranchScope, val actorId: DomainId) : LocalMasterRpcSessionInvalidation {
        override fun invalidates(identity: LocalMasterRpcSessionIdentity): Boolean = false
        override fun invalidatesExchange(identity: LocalMasterRpcExchangeDeviceIdentity): Boolean = false
        override fun invalidatesResource(identity: LocalMasterRpcSessionIdentity): Boolean =
            identity.scope == scope && identity.actorId == actorId
    }

    class Account(
        next: ProtectedLocalAccount,
        previousCredentialRevision: Revision?,
    ) : LocalMasterRpcSessionInvalidation {
        private val state = next.state
        val scope: BranchScope = state.scope
        val actorId: DomainId = state.actorId
        private val credentialInvalid = next.credential == null || previousCredentialRevision == null ||
            previousCredentialRevision != next.credentialRevision
        private val enabled = state.enabled && state.revision.value != Long.MAX_VALUE &&
            state.generation.value != Long.MAX_VALUE
        private val active = state.sessions.filter { it.status == SessionStatus.ACTIVE }

        override fun invalidates(identity: LocalMasterRpcSessionIdentity): Boolean =
            identity.scope == scope && identity.actorId == actorId &&
                (credentialInvalid || !enabled || active.none {
                    it.scope == identity.scope && it.actorId == identity.actorId &&
                        it.sessionId == identity.sessionId && it.deviceId == identity.deviceId &&
                        it.generation == identity.generation && it.authenticationPurpose == identity.purpose
                })

        // A pending/denied device exchange is not an employee session. An attached result's
        // actual employee identity is independently selected by invalidates above.
        override fun invalidatesExchange(identity: LocalMasterRpcExchangeDeviceIdentity): Boolean = false
    }

    class Admission(next: LocalDeviceAdmission) : LocalMasterRpcSessionInvalidation {
        val scope: BranchScope = next.scope
        val deviceId: DomainId = next.deviceId
        private val admitted = next.admitted
        private val revision = next.revision
        internal val isInitialAdditiveAdmission: Boolean = admitted && revision == Revision(0)

        override fun invalidates(identity: LocalMasterRpcSessionIdentity): Boolean =
            identity.scope == scope && identity.deviceId == deviceId &&
                (!admitted || revision != identity.admissionRevision)

        override fun invalidatesExchange(identity: LocalMasterRpcExchangeDeviceIdentity): Boolean =
            identity.scope == scope && identity.deviceId == deviceId &&
                (!admitted || revision != identity.admissionRevision)
    }
}

/**
 * One original Master's exact SDK application-session census, shared by its protected store
 * and private original-Host registration. The origin is referential: production binds only
 * the actual registration object, never a device/session identifier or supplied callback.
 *
 * Capture precedes principal verification; retention follows it. Every protected mutation advances
 * the epoch and selects invalidated original identities under a short gate, then awaits each
 * exact SDK revoke outside that gate before any protected provider/SQL write. The original writer loan
 * also owns principal-verification reads through settlement, so verification begun after that
 * epoch change cannot read the preceding protected state while the write is still outstanding.
 *
 * Account and admission transitions revoke only original identities invalidated by their next
 * facts. Grants-only policy, throttle/audit and immutable issuance writes preserve identity-only
 * sessions, while every activated-policy write cuts the affected actor's retained resource-disclosure
 * sessions. Resource retention never grants a permission. Device-only authentication exchanges are admission-fenced before handler start;
 * after issuance their one-way attached result identity is also account-fenced. Original-scope
 * boundaries and denied cleanup drain the complete retained census.
 * It does not close physical connections, retire identity bindings, undo committed results or
 * restore sessions on rollback. Native checks, application callbacks and SDK operations stay
 * outside the gate.
 */
internal class LocalMasterRpcSessionFence(
    private val onAdmissionInvalidation: (() -> Unit)? = null,
) {
    private val gate = Mutex()
    private val origin = MutableStateFlow<Any?>(null)
    private val denied = MutableStateFlow(false)
    private val admissionFenceGeneration = MutableStateFlow(0L)
    internal val currentAdmissionFenceGeneration: Long get() = admissionFenceGeneration.value
    private val writeEpoch = MutableStateFlow(0L)
    internal val currentWriteEpoch: Long get() = writeEpoch.value
    private var epoch = 0L
    private data class Entry(
        val session: RpcApplicationSession,
        val identity: LocalMasterRpcSessionIdentity?,
        val exchangeDevice: LocalMasterRpcExchangeDeviceIdentity? = null,
        // Denial-only native device census before the fresh association read. No scope
        // can use it until the same pending device completes that actual read.
        val pendingExchangeDevice: LocalMasterRpcExchangeDeviceIdentity? = null,
        // Exact actual SDK physical object, denial metadata while its native device is
        // still unknown. Any admission transition cuts this pending observation.
        val pendingExchangeOrigin: Any? = null,
        val exchangeOrigin: Any? = null,
        val resourceDisclosure: Boolean = false,
        // Inert, immutable expected result binding, staged BEFORE fresh principal work.
        // It selects denial only; it never authenticates or grants a business resource.
        val resultCandidate: LocalMasterRpcSessionIdentity? = null,
        // Denial-only resource identity staged BEFORE a fresh protected principal read.
        // identity stays null until completion, so this cannot serve a resource.
        val resourceCandidate: LocalMasterRpcSessionIdentity? = null,
        // Denial-only identity-only session staged BEFORE a fresh protected principal read.
        // identity stays null until completion, and resourceDisclosure stays false.
        val identityCandidate: LocalMasterRpcSessionIdentity? = null,
        val active: MutableStateFlow<Boolean> = MutableStateFlow(true),
    )
    private class SessionKey(val session: RpcApplicationSession) {
        override fun equals(other: Any?): Boolean = other is SessionKey && other.session === session
        override fun hashCode(): Int = session.hashCode()
    }
    private val sessions = linkedMapOf<SessionKey, Entry>()

    internal fun bind(token: Any) {
        origin.value?.let { check(it === token); return }
        check(origin.compareAndSet(null, token))
    }

    /** Synchronous irreversible denial; the retained revocation census is never discarded. */
    internal fun deny() { denied.value = true }

    internal suspend fun captureSessionEpoch(token: Any): LocalMasterRpcSessionEpoch? {
        currentCoroutineContext().ensureActive()
        return gate.withLock {
            if (denied.value || origin.value !== token) null
            else LocalMasterRpcSessionEpoch(this, token, epoch)
        }
    }

    internal suspend fun retainApplicationSession(
        token: Any,
        observed: LocalMasterRpcSessionEpoch,
        session: RpcApplicationSession,
        identity: LocalMasterRpcSessionIdentity,
    ): Boolean = retainEmployeeSession(token, observed, session, identity, resourceDisclosure = false)

    internal suspend fun retainResourceApplicationSession(
        token: Any,
        observed: LocalMasterRpcSessionEpoch,
        session: RpcApplicationSession,
        identity: LocalMasterRpcSessionIdentity,
    ): Boolean = retainEmployeeSession(token, observed, session, identity, resourceDisclosure = true)

    /** Reuse only an exact continuously retained identity session after fresh verification.
     * This adds no entry, changes no identity and cannot promote a resource/exchange scope.
     * New admission still requires its original epoch; relevant writes retire this entry. */
    internal suspend fun existingIdentitySessionCurrent(token: Any, session: RpcApplicationSession,
        identity: LocalMasterRpcSessionIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || identity.purpose != AuthenticationPurpose.INTERACTIVE ||
            session.principal != identity.actorId.value || session.sessionId != identity.sessionId.value) return false
        val current = gate.withLock {
            if (denied.value || origin.value !== token) false else {
                val it = sessions[SessionKey(session)]
                it != null && it.identity == identity && it.exchangeDevice == null &&
                    !it.resourceDisclosure && it.active.value
            }
        }
        currentCoroutineContext().ensureActive()
        return current && session.isActive && !denied.value
    }

    private fun pruneExpiredSessionsLocked() {
        // Prune naturally expired/disconnected SDK sessions so long-running Masters
        // do not hit RESOURCE_CENSUS_FULL after 128 lifetime sessions.
        val deadKeys = sessions.entries.filter { (_, e) -> !e.session.isActive }.map { it.key }
        for (dead in deadKeys) {
            sessions.remove(dead)?.active?.value = false
        }
    }

    private suspend fun retainEmployeeSession(
        token: Any,
        observed: LocalMasterRpcSessionEpoch,
        session: RpcApplicationSession,
        identity: LocalMasterRpcSessionIdentity,
        resourceDisclosure: Boolean,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        val sdkActive = session.isActive
        if (!sdkActive || identity.purpose != AuthenticationPurpose.INTERACTIVE ||
            session.principal != identity.actorId.value || session.sessionId != identity.sessionId.value) {
            reportLocalMasterRpcReadFailure(if (!sdkActive)
                LocalMasterRpcReadStage.RESOURCE_SDK_INACTIVE else LocalMasterRpcReadStage.RESOURCE_IDENTITY_CONFLICT, null)
            return false
        }
        var refusal: LocalMasterRpcReadStage? = null
        val retained = gate.withLock {
            if (denied.value || origin.value !== token) {
                refusal = LocalMasterRpcReadStage.RESOURCE_REGISTRATION_DENIED
                false
            } else if (!observed.matches(this, token, epoch)) {
                refusal = LocalMasterRpcReadStage.RESOURCE_EPOCH_CHANGED
                false
            }
            else {
                val key = SessionKey(session)
                val existing = sessions[key]
                if (existing == null && sessions.size >= MAXIMUM_SESSIONS) {
                    pruneExpiredSessionsLocked()
                }
                when {
                    existing != null -> existing.exchangeDevice == null && existing.identity == identity &&
                        existing.resourceDisclosure == resourceDisclosure && existing.active.value.also { active ->
                            if (!active) refusal = LocalMasterRpcReadStage.RESOURCE_IDENTITY_CONFLICT
                        }
                    sessions.size >= MAXIMUM_SESSIONS -> {
                        refusal = LocalMasterRpcReadStage.RESOURCE_CENSUS_FULL
                        false
                    }
                    else -> { sessions[key] = Entry(session, identity, resourceDisclosure = resourceDisclosure); true }
                }
            }
        }
        if (!retained) reportLocalMasterRpcReadFailure(
            refusal ?: LocalMasterRpcReadStage.RESOURCE_IDENTITY_CONFLICT, null)
        currentCoroutineContext().ensureActive()
        return retained && session.isActive.also { active ->
            if (!active) reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.RESOURCE_SDK_INACTIVE, null)
        }
    }

    /** Stage an exact SDK object for selective denial, never for disclosure. The registry
     * must freshly verify its principal AFTER this call and before completing it. */
    internal suspend fun prepareResourceApplicationSession(token: Any, session: RpcApplicationSession,
        candidate: LocalMasterRpcSessionIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || candidate.purpose != AuthenticationPurpose.INTERACTIVE ||
            session.principal != candidate.actorId.value || session.sessionId != candidate.sessionId.value) return false
        val prepared = gate.withLock {
            if (denied.value || origin.value !== token) false else {
                val key = SessionKey(session)
                val existing = sessions[key]
                if (existing == null && sessions.size >= MAXIMUM_SESSIONS) {
                    pruneExpiredSessionsLocked()
                }
                when {
                    existing != null -> existing.active.value && existing.resourceDisclosure &&
                        existing.exchangeDevice == null && existing.resourceCandidate == candidate && existing.identity == null
                    sessions.size >= MAXIMUM_SESSIONS -> false
                    else -> { sessions[key] = Entry(session, null, resourceDisclosure = true, resourceCandidate = candidate); true }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return prepared && session.isActive && !denied.value
    }

    /** Complete only the staged identity after the registry's fresh protected read.
     * An intervening relevant mutation irreversibly cuts the candidate; unrelated
     * epoch changes cannot turn that fresh read into a false authentication refusal. */
    internal suspend fun completeResourceApplicationSession(token: Any, session: RpcApplicationSession,
        identity: LocalMasterRpcSessionIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || identity.purpose != AuthenticationPurpose.INTERACTIVE ||
            session.principal != identity.actorId.value || session.sessionId != identity.sessionId.value) return false
        val completed = gate.withLock {
            val key = SessionKey(session)
            val existing = sessions[key]
            if (denied.value || origin.value !== token || existing == null) false else {
                if (!existing.active.value || !existing.resourceDisclosure || existing.exchangeDevice != null ||
                    existing.resourceCandidate != identity || existing.identity != null) false
                else { sessions[key] = existing.copy(identity = identity); true }
            }
        }
        currentCoroutineContext().ensureActive()
        return completed && session.isActive && !denied.value
    }

    /** Stage an exact identity-only SDK object for selective denial, never for resource disclosure.
     * The registry must freshly verify its principal AFTER this call and before completing it. */
    internal suspend fun prepareIdentityApplicationSession(token: Any, session: RpcApplicationSession,
        candidate: LocalMasterRpcSessionIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || candidate.purpose != AuthenticationPurpose.INTERACTIVE ||
            session.principal != candidate.actorId.value || session.sessionId != candidate.sessionId.value) return false
        val prepared = gate.withLock {
            if (denied.value || origin.value !== token) false else {
                val key = SessionKey(session)
                val existing = sessions[key]
                if (existing == null && sessions.size >= MAXIMUM_SESSIONS) {
                    pruneExpiredSessionsLocked()
                }
                when {
                    existing != null -> existing.active.value && !existing.resourceDisclosure &&
                        existing.exchangeDevice == null && existing.identityCandidate == candidate && existing.identity == null
                    sessions.size >= MAXIMUM_SESSIONS -> false
                    else -> { sessions[key] = Entry(session, null, resourceDisclosure = false, identityCandidate = candidate); true }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return prepared && session.isActive && !denied.value
    }

    /** Complete only the staged identity-only session after the registry's fresh protected read.
     * An intervening relevant mutation irreversibly cuts the candidate; unrelated epoch changes
     * cannot turn that fresh read into a false authentication refusal. */
    internal suspend fun completeIdentityApplicationSession(token: Any, session: RpcApplicationSession,
        identity: LocalMasterRpcSessionIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || identity.purpose != AuthenticationPurpose.INTERACTIVE ||
            session.principal != identity.actorId.value || session.sessionId != identity.sessionId.value) return false
        val completed = gate.withLock {
            val key = SessionKey(session)
            val existing = sessions[key]
            if (denied.value || origin.value !== token || existing == null) false else {
                if (!existing.active.value || existing.resourceDisclosure || existing.exchangeDevice != null ||
                    existing.identityCandidate != identity || existing.identity != null) false
                else { sessions[key] = existing.copy(identity = identity); true }
            }
        }
        currentCoroutineContext().ensureActive()
        return completed && session.isActive && !denied.value
    }

    /** Exact existing resource entry only; a candidate or identity-only SDK scope cannot qualify. */
    internal suspend fun captureResourceSession(token: Any,
        session: RpcApplicationSession): LocalMasterRpcResourceSession? {
        currentCoroutineContext().ensureActive()
        val result = gate.withLock {
            if (denied.value || origin.value !== token) null
            else sessions[SessionKey(session)]?.takeIf {
                it.resourceDisclosure && it.exchangeDevice == null && it.active.value
            }?.let { entry ->
                entry.identity?.let { LocalMasterRpcResourceSession(it, session, entry.active, denied) }
            }
        }
        currentCoroutineContext().ensureActive()
        return result?.takeIf { it.current() }
    }

    /**
     * Retain one actual device-authenticated exchange before its SDK handler can start.
     * Its SDK identifiers remain inert exchange metadata, never employee identity claims.
     */
    internal suspend fun retainAuthenticationExchangeSession(
        token: Any,
        observed: LocalMasterRpcSessionEpoch,
        session: RpcApplicationSession,
        device: LocalMasterRpcExchangeDeviceIdentity,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive) return false
        val retained = gate.withLock {
            if (denied.value || origin.value !== token || !observed.matches(this, token, epoch)) false
            else {
                val key = SessionKey(session)
                val existing = sessions[key]
                if (existing == null && sessions.size >= MAXIMUM_SESSIONS) {
                    pruneExpiredSessionsLocked()
                }
                when {
                    existing != null -> existing.exchangeDevice == device
                    sessions.size >= MAXIMUM_SESSIONS -> false
                    else -> { sessions[key] = Entry(session, null, exchangeDevice = device); true }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return retained && session.isActive
    }

    /** Exact completed device-only scope. Pending admission, employee results and
     * resource scopes cannot be reused for immutable native original delivery. */
    internal suspend fun deviceOnlyExchangeCurrent(token: Any, session: RpcApplicationSession,
        device: LocalMasterRpcExchangeDeviceIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        return gate.withLock {
            if (denied.value || origin.value !== token || !session.isActive) false else {
                val it = sessions[SessionKey(session)]
                it != null && it.active.value && !it.resourceDisclosure && it.identity == null && it.resultCandidate == null &&
                    it.exchangeDevice == device && it.pendingExchangeOrigin == null
            }
        }
    }

    internal suspend fun prepareNativeAuthenticationExchange(token: Any, session: RpcApplicationSession,
        origin: Any): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive) return false
        val prepared = gate.withLock {
            if (denied.value || this.origin.value !== token) false
            else {
                val key = SessionKey(session)
                val existing = sessions[key]
                if (existing == null && sessions.size >= MAXIMUM_SESSIONS) {
                    pruneExpiredSessionsLocked()
                }
                when {
                    existing != null -> existing.active.value && !existing.resourceDisclosure &&
                        (existing.exchangeOrigin === origin && existing.exchangeDevice != null ||
                            existing.identity == null && existing.pendingExchangeOrigin === origin)
                    sessions.size >= MAXIMUM_SESSIONS -> false
                    else -> { sessions[key] = Entry(session, null, pendingExchangeOrigin = origin); true }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return prepared && session.isActive && !denied.value
    }

    /** Only the registration calls this after its actual fresh complete native census. */
    internal suspend fun completeNativeAuthenticationExchange(token: Any, session: RpcApplicationSession,
        origin: Any, device: LocalMasterRpcExchangeDeviceIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive) return false
        val completed = gate.withLock {
            val key = SessionKey(session)
            val existing = sessions[key]
            if (denied.value || this.origin.value !== token || existing == null) false
            else {
                when {
                    !existing.active.value || existing.resourceDisclosure -> false
                    existing.exchangeOrigin === origin -> existing.exchangeDevice == device
                    existing.identity != null || existing.pendingExchangeOrigin !== origin || existing.exchangeDevice != null -> false
                    else -> {
                        sessions[key] = existing.copy(exchangeDevice = device, exchangeOrigin = origin, pendingExchangeOrigin = null)
                        true
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return completed && session.isActive && !denied.value
    }

    internal suspend fun prepareAuthenticationExchangeSession(token: Any, session: RpcApplicationSession,
        device: LocalMasterRpcExchangeDeviceIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive) return false
        val prepared = gate.withLock {
            if (denied.value || origin.value !== token) false
            else {
                val key = SessionKey(session)
                val existing = sessions[key]
                if (existing == null && sessions.size >= MAXIMUM_SESSIONS) {
                    pruneExpiredSessionsLocked()
                }
                when {
                    existing != null -> existing.active.value && !existing.resourceDisclosure &&
                        (existing.exchangeDevice == device || existing.identity == null &&
                            existing.pendingExchangeDevice == device)
                    sessions.size >= MAXIMUM_SESSIONS -> false
                    else -> { sessions[key] = Entry(session, null, pendingExchangeDevice = device); true }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return prepared && session.isActive && !denied.value
    }

    /** Only after the registration's fresh protected native association read. */
    internal suspend fun completeAuthenticationExchangeSession(token: Any, session: RpcApplicationSession,
        device: LocalMasterRpcExchangeDeviceIdentity): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive) return false
        val completed = gate.withLock {
            val key = SessionKey(session)
            val existing = sessions[key]
            if (denied.value || origin.value !== token || existing == null) false
            else {
                when {
                    !existing.active.value || existing.resourceDisclosure -> false
                    existing.exchangeDevice == device -> true
                    existing.identity != null || existing.pendingExchangeDevice != device -> false
                    else -> {
                        sessions[key] = existing.copy(exchangeDevice = device, pendingExchangeDevice = null)
                        true
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return completed && session.isActive && !denied.value
    }

    /**
     * One-way attachment of a freshly verified private result to that same exchange's
     * revocation census. Capture AFTER issuance, BEFORE verification. SDK principal/session
     * metadata is unchanged; this attachment never makes the exchange a business scope.
     */
    internal suspend fun attachAuthenticationExchangeResult(
        token: Any,
        observed: LocalMasterRpcSessionEpoch,
        session: RpcApplicationSession,
        device: LocalMasterRpcExchangeDeviceIdentity,
        identity: LocalMasterRpcSessionIdentity,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || identity.purpose != AuthenticationPurpose.INTERACTIVE ||
            identity.scope != device.scope || identity.deviceId != device.deviceId ||
            identity.admissionRevision != device.admissionRevision) return false
        val attached = gate.withLock {
            if (denied.value || origin.value !== token || !observed.matches(this, token, epoch)) false
            else {
                val key = SessionKey(session)
                val original = sessions[key]
                if (original == null) false else {
                    when {
                        original.exchangeDevice != device -> false
                        original.identity != null -> original.identity == identity
                        else -> { sessions[key] = original.copy(identity = identity); true }
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return attached && session.isActive
    }

    /**
     * Publish an immutable expected result to the revocation census BEFORE principal work.
     * The view is DATA, not authenticated identity. A later fresh principal must match every
     * field. Staging can only add cutoffs: it grants neither disclosure nor business authority.
     * Relevant account/session/device/policy/unknown mutations irreversibly retire this exact
     * entry before writing, including a mutation while verification waits for the writer.
     */
    internal suspend fun prepareAuthenticationExchangeResult(
        token: Any, session: RpcApplicationSession, device: LocalMasterRpcExchangeDeviceIdentity,
        candidate: LocalMasterRpcSessionIdentity,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || candidate.purpose != AuthenticationPurpose.INTERACTIVE ||
            candidate.scope != device.scope || candidate.deviceId != device.deviceId ||
            candidate.admissionRevision != device.admissionRevision) return false
        val prepared = gate.withLock {
            if (denied.value || origin.value !== token) false else {
                val key = SessionKey(session)
                val original = sessions[key]
                if (original == null) false else {
                    when {
                        !original.active.value || original.exchangeDevice != device || original.resourceDisclosure -> false
                        original.identity != null && original.identity != candidate -> false
                        original.resultCandidate != null -> original.resultCandidate == candidate
                        else -> { sessions[key] = original.copy(resultCandidate = candidate); true }
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return prepared && session.isActive
    }

    /**
     * Complete only that pre-staged candidate after fresh protected principal verification.
     * Unrelated writes may advance the global epoch; the continuously retained, selectively
     * fenced candidate replaces no epoch-based admission API and cannot revive a retired entry.
     */
    internal suspend fun completeAuthenticationExchangeResult(
        token: Any, session: RpcApplicationSession, device: LocalMasterRpcExchangeDeviceIdentity,
        identity: LocalMasterRpcSessionIdentity,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive) return false
        val attached = gate.withLock {
            if (denied.value || origin.value !== token) false else {
                val key = SessionKey(session)
                val original = sessions[key]
                if (original == null) false else {
                    when {
                        !original.active.value || original.exchangeDevice != device || original.resourceDisclosure ||
                            original.resultCandidate != identity -> false
                        original.identity != null -> original.identity == identity
                        else -> { sessions[key] = original.copy(identity = identity); true }
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        return attached && session.isActive
    }

    /** In-memory fence verification for an already-attached authentication exchange result (#901). */
    internal suspend fun isAuthenticationExchangeResultCurrent(
        token: Any,
        session: RpcApplicationSession,
        device: LocalMasterRpcExchangeDeviceIdentity,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        if (!session.isActive || denied.value) return false
        val current = gate.withLock {
            if (denied.value || origin.value !== token) false else {
                val entry = sessions[SessionKey(session)]
                entry != null && entry.active.value && entry.exchangeDevice == device &&
                    !entry.resourceDisclosure && entry.identity != null
            }
        }
        currentCoroutineContext().ensureActive()
        return current && session.isActive && !denied.value
    }

    /** Only actual successful SDK revocation releases an exact census entry. */
    internal suspend fun revokeApplicationSession(token: Any, session: RpcApplicationSession) {
        check(origin.value === token)
        revokeCaptured(listOf(session))
    }

    /** Every mutation advances publication epochs; later paired writes must not skip invalidation. */
    internal suspend fun beforeProtectedWrite(
        invalidation: LocalMasterRpcSessionInvalidation = LocalMasterRpcSessionInvalidation.All,
    ) {
        currentCoroutineContext().ensureActive()
        val captured = gate.withLock {
            if (epoch == Long.MAX_VALUE) {
                deny()
                error("Original RPC session epoch is exhausted")
            }
            epoch++
            writeEpoch.value = epoch
            if (invalidation is LocalMasterRpcSessionInvalidation.Admission ||
                invalidation === LocalMasterRpcSessionInvalidation.All
            ) {
                // Bump BEFORE releasing gate and BEFORE SQL write so any concurrent
                // registerAuthenticationExchange immediately forces full census (#901).
                val prior = admissionFenceGeneration.value
                admissionFenceGeneration.value = if (prior == Long.MAX_VALUE) 0L else prior + 1L
            }
            // A prior uncertain revoke cannot disappear behind a later empty/unrelated selection.
            sessions.values.filter {
                denied.value || it.identity?.let { identity ->
                    if (it.resourceDisclosure) invalidation.invalidatesResource(identity)
                    else invalidation.invalidates(identity)
                } == true ||
                    it.exchangeDevice?.let(invalidation::invalidatesExchange) == true ||
                    it.pendingExchangeDevice?.let(invalidation::invalidatesExchange) == true ||
                    it.pendingExchangeOrigin != null && invalidation !== LocalMasterRpcSessionInvalidation.None &&
                        invalidation !is LocalMasterRpcSessionInvalidation.Account &&
                        invalidation !is LocalMasterRpcSessionInvalidation.Policy &&
                        !(invalidation is LocalMasterRpcSessionInvalidation.Admission &&
                            invalidation.isInitialAdditiveAdmission) ||
                    it.resultCandidate?.let(invalidation::invalidatesResource) == true ||
                    it.resourceCandidate?.let(invalidation::invalidatesResource) == true ||
                    it.identityCandidate?.let(invalidation::invalidates) == true
            }.map { it.session }
        }
        revokeCaptured(captured)
        if (invalidation is LocalMasterRpcSessionInvalidation.Admission ||
            invalidation === LocalMasterRpcSessionInvalidation.All
        ) {
            onAdmissionInvalidation?.invoke()
        }
    }

    /** Denial precedes the complete snapshot, including a retention already holding the gate. */
    internal suspend fun awaitSessionRevocation() {
        deny()
        val captured = gate.withLock { sessions.values.map { it.session } }
        revokeCaptured(captured)
        gate.withLock {
            check(sessions.isEmpty()) { "Original RPC session revocation is unresolved" }
        }
    }

    private suspend fun revokeCaptured(captured: List<RpcApplicationSession>) {
        // Publish irreversible audience retirement before invoking the SDK. An unresolved
        // revoke retains its census entry, but can never revive an already captured audience.
        gate.withLock {
            for (session in captured) {
                sessions[SessionKey(session)]?.active?.value = false
            }
        }
        val caller = currentCoroutineContext()
        withContext(NonCancellable) {
            var unresolved = false
            var cancelled = false
            for (session in captured) {
                try {
                    session.revoke()
                    gate.withLock { sessions.remove(SessionKey(session)) }
                } catch (_: CancellationException) {
                    deny()
                    cancelled = true
                } catch (_: Throwable) {
                    // Keep the exact uncertain entry, deny new retention and attempt the rest.
                    // No SDK/provider exception details escape this boundary.
                    deny()
                    unresolved = true
                }
            }
            if (cancelled) throw CancellationException("Original RPC session revocation was cancelled")
            check(!unresolved) { "Original RPC session revocation is unresolved" }
        }
        // Cancellation never rolls back the epoch/revocations or permits the caller's write.
        caller.ensureActive()
    }

    private companion object {
        const val MAXIMUM_SESSIONS: Int = 128
    }
}
