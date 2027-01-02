package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.TrustedPrincipalFactory
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DenyAllPrincipalVerifier
import com.ukkera.pos.security.LocalAccessEligibility
import com.ukkera.pos.security.LocalAccessTokenHash
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PrincipalVerifier
import com.ukkera.pos.security.ProtectedLocalStorageFormat
import com.ukkera.pos.security.VerifiedLocalIdentity
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlin.coroutines.CoroutineContext

/**
 * Trusted transport/OS-local adapter, NOT a request DTO or device-ID lookup. Capture evidence
 * of the actual authenticated physical lifetime; return null when unavailable/untrusted.
 * No production adapter is installed by this slice. The source must not re-enter Room loans.
 */
internal fun interface RoomLocalAccessPeerSource {
    suspend fun capture(connectionId: DomainId): RoomLocalAccessPeerBinding?
}

/**
 * Immutable evidence from ONE authenticated physical key/lifetime. Descriptors alone do not
 * authenticate a peer. The callback must synchronously test this EXACT captured lifetime,
 * including retirement/rebinding, not whichever peer currently reuses a logical connection ID.
 * A positive observation does not fence subsequent invalidation or network disclosure.
 * This callback and its provenance remain trusted composition/qualification responsibilities.
 */
internal class RoomLocalAccessPeerBinding(
    val connectionId: DomainId,
    val scope: BranchScope,
    val deviceId: DomainId,
    val publicKeyIdentifier: String?,
    val publicFingerprint: String?,
    private val currentLifetime: () -> Boolean,
) {
    init {
        require(publicKeyIdentifier != null || publicFingerprint != null) { "Peer evidence unavailable" }
        for (descriptor in listOf(publicKeyIdentifier, publicFingerprint)) {
            require(descriptor == null ||
                (descriptor.length in 1..ProtectedLocalStorageFormat.MAX_ADMISSION_DESCRIPTOR_BYTES &&
                    descriptor.all { it.code in 0x21..0x7e })) { "Peer evidence unavailable" }
        }
    }

    fun isCurrent(): Boolean = currentLifetime()

    /** BOTH descriptors must agree when both are required; no OR/fallback or capability grant. */
    fun matchesAdmission(admission: LocalDeviceAdmission): Boolean =
        admission.scope == scope && admission.deviceId == deviceId &&
            (admission.publicKeyIdentifier != null || admission.publicFingerprint != null) &&
            (admission.publicKeyIdentifier == null || admission.publicKeyIdentifier == publicKeyIdentifier) &&
            (admission.publicFingerprint == null || admission.publicFingerprint == publicFingerprint)

    override fun toString(): String = "RoomLocalAccessPeerBinding([REDACTED])"
}

/**
 * Existing INTERACTIVE access authentication only. No token/session issuance, password login,
 * refresh, provisioning, central/device/service fallback or accepting application binding.
 *
 * SUPPORTED ENTRY PRECONDITION (not mechanically established here): call from an ordinary
 * structured request coroutine OUTSIDE every Room loan/transaction, without an inherited,
 * shared, retained or re-entered borrowed connection context. Merely changing a dispatcher or
 * Job does not establish this. Room3 can reuse one bare loan in two children and create nested
 * SAVEPOINTs; requireDurableWriter rejects SQL transactions, NOT every inherited bare loan.
 * Call factory authentication first, then the command kernel separately, never inside a
 * caller-held loan. Accepting composition must qualify context lineage and non-re-entry.
 *
 * Independent supported callers serialize through one live store/database writer. The source
 * must be the SAME source instance used by D053 kernel authorization; constructor validation
 * checks exact STORE identity but cannot establish how a separate kernel is wired. Another Room instance/process
 * is not fenced. The sole outer loan spans inner COMMIT and final peer/time observations;
 * identity escapes only after the entire outer call/cleanup returns normally. Observations
 * are not simultaneous freshness/currentness at delivery or reusable disclosure authority.
 * Commands still reauthorize current grants/session state through D053.
 *
 * One explicitly bounded service-lifetime limiter admits before copying/provider/Room work.
 * Saturation is unavailable, not wrong credentials. Null is a generic authentication refusal,
 * including D053 continuity unavailability; it must not be recorded as a password mismatch.
 * Storage/hash-provider/ordinary peer errors produce sanitized unavailable instead.
 * It bounds work/waiters, not duration,
 * fairness, hung providers, financial capacity or platform key/time/transport qualification.
 */
internal class RoomLocalAccessPrincipalVerifier(
    private val scope: BranchScope,
    private val store: RoomLocalSecurityStore,
    private val authorization: RoomCurrentLocalAuthorizationSource,
    private val peers: RoomLocalAccessPeerSource,
    maximumConcurrentVerifications: Int,
) : PrincipalVerifier by DenyAllPrincipalVerifier {
    init {
        require(maximumConcurrentVerifications > 0) { "Local access capacity must be positive" }
        if (!authorization.belongsTo(store)) localAccessVerificationUnavailable()
    }

    private val admission = Semaphore(maximumConcurrentVerifications)

    internal fun belongsTo(database: MasterRoomDatabase, source: TransactionAuthorizationSource): Boolean =
        store.database === database && authorization === source

    internal sealed interface RamVerificationResult {
        data class Hit(val identity: VerifiedLocalIdentity) : RamVerificationResult
        data object Miss : RamVerificationResult
        data object Denied : RamVerificationResult
    }

    /** Generation-fenced RAM fast-path for Master-verified interactive tokens (Tier 2A).
     * Preserves F35 unborrowed-room fencing, exact exception sanitization, live peer key binding,
     * monotonic clock continuity & issuedAt lower bound, and post-check generation stability. */
    internal suspend fun verifyLocalFromRamCache(credentials: LocalGatewayCredentials): RamVerificationResult {
        val caller = currentCoroutineContext()
        caller.ensureActive()
        val owner = store.database.runtimeHistoryOwner
        if (owner != null) {
            if (!owner.operational) return RamVerificationResult.Miss
            owner.originalCustody.requireUnborrowedRoomEntry()
        }
        return try {
            if (!store.isProtectionQualifiedForRamFastPath() || store.currentRamSessionGeneration() < 0L) {
                return RamVerificationResult.Miss
            }
            val digest = credentials.bearer.useBytes(::sha256)
            val peer = peers.capture(credentials.connectionId) ?: return RamVerificationResult.Miss
            caller.ensureActive()
            if (peer.connectionId != credentials.connectionId || peer.scope != scope || !peer.isCurrent()) {
                return RamVerificationResult.Miss
            }
            val cached = store.lookupRamVerifiedSession(
                connectionId = credentials.connectionId,
                bearerDigest = digest,
                expectedScope = scope,
                peer = peer,
            ) { authorization.observeCurrent(caller) }
                ?: return RamVerificationResult.Miss
            caller.ensureActive()
            if (!peer.isCurrent() ||
                !store.isProtectionQualifiedForRamFastPath() ||
                store.currentRamSessionGeneration() != cached.historyGeneration
            ) {
                return RamVerificationResult.Miss
            }
            RamVerificationResult.Hit(cached.identity)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RoomCurrentLocalAuthorizationDenied) {
            RamVerificationResult.Denied
        } catch (_: Exception) {
            localAccessVerificationUnavailable()
        }
    }

    /** Native operational READ composition only: authenticate in the kernel's actual
     * IMMEDIATE transaction, then run the unchanged query on that SAME writer. No
     * transaction is acquired/nested here and no principal leaves the owning operation.
     * The original unborrowed verifyLocal contract below is unchanged. */
    internal suspend fun authenticateAtReadWriter(database: MasterRoomDatabase, connection: Transactor,
        credentials: LocalGatewayCredentials, caller: CoroutineContext,
        captureInitialCommandCut: Boolean = false): ReadVerification? {
        check(database === store.database)
        currentCoroutineContext().ensureActive()
        caller.ensureActive()
        // The endpoint and actual writer already own bounded admission. Taking the
        // unborrowed verifier slot here could exclude/deadlock a verifier waiting for
        // this very writer; no additional native work is created by this borrowed read.
        var parsed: ParsedLocalAccessBearer? = null
        var selectedPeer: RoomLocalAccessPeerBinding? = null
        var selectedFacts: RoomLocalAuthorizationFacts? = null
        val commandCut = if (captureInitialCommandCut) {
            val frame = checkNotNull(database.runtimeHistoryOwner).frameFor(connection)
            InitialCommandAuthorizationCut(connection, frame, frame.unmutatedCommandAuthorizationReadCut())
        } else null
        try {
            // The standard sealed-principal factory calls this real protected adapter.
            // It receives neither a supplied identity nor a precomputed accepting result.
            val factory = TrustedPrincipalFactory(object : PrincipalVerifier by DenyAllPrincipalVerifier {
                override suspend fun verifyLocal(actual: LocalGatewayCredentials): VerifiedLocalIdentity? {
                    check(actual === credentials)
                    val bearer = actual.bearer.useBytes { ParsedLocalAccessBearer.parse(it) } ?: return null
                    parsed = bearer
                    caller.ensureActive()
                    val peer = peers.capture(actual.connectionId) ?: return null
                    caller.ensureActive()
                    if (peer.connectionId != actual.connectionId || peer.scope != scope) return null
                    val reader = store.borrowAuthorizationReader(database, connection, requireGloballyUnmutated = true)
                    val facts = try {
                        val facts = reader.accessFacts(scope, bearer.sessionId) ?: return null
                        if (facts.issuance.deviceId != peer.deviceId || !peer.matchesAdmission(facts.admission) ||
                            !bearer.matches(facts.issuance.tokenHash)) return null
                        reader.ensureHealthy()
                        facts
                    } finally { reader.close() }
                    caller.ensureActive()
                    if (!peer.isCurrent()) return null
                    val observation = authorization.observeCurrent(caller)
                    val issuance = facts.issuance
                    val identity = VerifiedLocalIdentity(issuance.actorId, issuance.scope, issuance.deviceId,
                        issuance.sessionId, issuance.generation, issuance.admissionRevisionAtIssue,
                        issuance.authenticationPurpose)
                    if (!LocalAccessEligibility.matchesCurrentFacts(identity, issuance, facts.account,
                            facts.credentialRevision, facts.credentialPresent, facts.admission,
                            observation.issuerContextId, observation.moment)) return null
                    selectedPeer = peer
                    selectedFacts = facts
                    return identity
                }
            })
            val principal = factory.authenticateLocal(credentials) ?: return null
            caller.ensureActive()
            return ReadVerification(principal, checkNotNull(selectedPeer), checkNotNull(selectedFacts), authorization, caller, commandCut)
        } finally {
            parsed?.close()
        }
    }

    /** Exact active parent before the first protected bearer observation. */
    internal class InitialCommandAuthorizationCut(
        val connection: Transactor,
        val frame: RoomRuntimeHistoryFrame,
        val head: NativeHistoryRecordedHeadV2,
    )

    /** Private operation data with peer and elapsed-time checks after actual outer cleanup. */
    internal class ReadVerification internal constructor(val principal: LocalEmployeePrincipal,
        private val peer: RoomLocalAccessPeerBinding, private val facts: RoomLocalAuthorizationFacts,
        private val source: RoomCurrentLocalAuthorizationSource, private val caller: CoroutineContext,
        private var commandCut: InitialCommandAuthorizationCut? = null) {
        internal suspend fun takeInitialCommandFacts(connection: Transactor, frame: RoomRuntimeHistoryFrame,
            source: RoomCurrentLocalAuthorizationSource, principal: LocalEmployeePrincipal): RoomLocalAuthorizationFacts {
            val exact = checkNotNull(commandCut)
            commandCut = null
            caller.ensureActive()
            check(this.source === source && this.principal === principal && exact.connection === connection &&
                exact.frame === frame && exact.head == frame.unmutatedCommandAuthorizationReadCut())
            if (!peer.isCurrent()) currentLocalAuthorizationDenied()
            return facts
        }

        internal fun currentAfterRelease(): Boolean {
            caller.ensureActive()
            if (!peer.isCurrent()) return false
            val observation = source.observeCurrent(caller)
            caller.ensureActive()
            return LocalAccessEligibility.matchesCurrentFacts(principal, facts.issuance, facts.account,
                facts.credentialRevision, facts.credentialPresent, facts.admission,
                observation.issuerContextId, observation.moment)
        }
    }

    override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? {
        val caller = currentCoroutineContext()
        caller.ensureActive()
        if (!admission.tryAcquire()) {
            reportLocalAccessVerificationFailure(LocalAccessVerificationStage.CAPACITY, null)
            throw RoomLocalAccessVerificationBusy()
        }
        var parsed: ParsedLocalAccessBearer? = null
        var stage = LocalAccessVerificationStage.BEARER
        var verified = false
        var diagnosticFailure: Throwable? = null
        return try {
            val bearer = credentials.bearer.useBytes { ParsedLocalAccessBearer.parse(it) }
            parsed = bearer
            caller.ensureActive()
            if (bearer == null) return null
            stage = LocalAccessVerificationStage.PEER_CAPTURE
            val peer = peers.capture(credentials.connectionId)
            caller.ensureActive()
            if (peer == null || peer.connectionId != credentials.connectionId || peer.scope != scope) return null

            stage = LocalAccessVerificationStage.NATIVE_FACTS
            val result = localSecurityReadOnlyLane(store.database) {
                val facts = store.readOnlyTransaction { transaction ->
                    val current = transaction.readVerifiedLocalAccessFacts(scope, bearer.sessionId) ?: return@readOnlyTransaction null
                    stage = LocalAccessVerificationStage.BINDING
                    if (current.issuance.deviceId != peer.deviceId || !peer.matchesAdmission(current.admission) ||
                        !bearer.matches(current.issuance.tokenHash)) return@readOnlyTransaction null
                    stage = LocalAccessVerificationStage.AUTHORIZATION_HEALTH
                    transaction.ensureAuthorizationHealthy()
                    current // Never return a provisional identity from the inner transaction.
                } ?: return@localSecurityReadOnlyLane null

                caller.ensureActive()
                stage = LocalAccessVerificationStage.PEER_CURRENT
                val peerCurrent = peer.isCurrent()
                caller.ensureActive()
                if (!peerCurrent) return@localSecurityReadOnlyLane null
                // Last security observation, not a promise that Room has no later cleanup.
                stage = LocalAccessVerificationStage.QUALIFIED_ENVIRONMENT
                val observation = authorization.observeCurrent(caller)
                val issuance = facts.issuance
                val candidate = VerifiedLocalIdentity(issuance.actorId, issuance.scope, issuance.deviceId,
                    issuance.sessionId, issuance.generation, issuance.admissionRevisionAtIssue,
                    issuance.authenticationPurpose)
                stage = LocalAccessVerificationStage.ELIGIBILITY
                if (LocalAccessEligibility.matchesCurrentFacts(candidate, issuance, facts.account,
                        facts.credentialRevision, facts.credentialPresent, facts.admission,
                        observation.issuerContextId, observation.moment)) {
                    stage = LocalAccessVerificationStage.OUTER_RELEASE
                    candidate
                } else null
            }
            caller.ensureActive()
            verified = result != null
            if (verified) stage = LocalAccessVerificationStage.RETURN
            result
        } catch (cancelled: CancellationException) {
            diagnosticFailure = cancelled
            throw cancelled
        } catch (busy: RoomLocalAccessVerificationBusy) {
            diagnosticFailure = busy
            throw busy
        } catch (failure: RoomCurrentLocalAuthorizationDenied) {
            diagnosticFailure = failure
            caller.ensureActive()
            null
        } catch (failure: RoomLocalStorageUncertain) {
            diagnosticFailure = failure
            caller.ensureActive()
            throw RoomLocalAccessVerificationStorageUncertain()
        } catch (failure: Exception) {
            diagnosticFailure = failure
            caller.ensureActive()
            localAccessVerificationUnavailable()
        } finally {
            if (!verified) reportLocalAccessVerificationFailure(stage, diagnosticFailure)
            parsed?.close()
            admission.release()
        }
    }
}

/** Exact ULA1 binary syntax only. No request-supplied actor, branch, grants, JSON or text fallback. */
internal class ParsedLocalAccessBearer private constructor(val sessionId: DomainId, private val secret: ByteArray) {
    private var closed = false

    fun matches(hash: LocalAccessTokenHash): Boolean {
        check(!closed) { "Local access bearer unavailable" }
        return hash.matchesSecret(secret)
    }

    fun close() {
        secret.fill(0)
        closed = true
    }

    override fun toString(): String = "ParsedLocalAccessBearer([REDACTED])"

    companion object {
        const val SIZE: Int = 52
        fun parse(bytes: ByteArray): ParsedLocalAccessBearer? {
            if (bytes.size != SIZE || bytes[0] != 0x55.toByte() || bytes[1] != 0x4c.toByte() ||
                bytes[2] != 0x41.toByte() || bytes[3] != 0x31.toByte()) return null
            // Only the public UUID locator becomes text, in canonical/network byte order.
            val locator = buildString(36) {
                for (index in 0 until 16) {
                    if (index == 4 || index == 6 || index == 8 || index == 10) append('-')
                    val value = bytes[4 + index].toInt() and 0xff
                    append("0123456789abcdef"[value ushr 4])
                    append("0123456789abcdef"[value and 15])
                }
            }
            return ParsedLocalAccessBearer(DomainId(locator), bytes.copyOfRange(20, SIZE))
        }
    }
}

/** Never leak provider, SQL, parser, stored-row or token details, including through a cause. */
internal open class RoomLocalAccessVerificationUnavailable : IllegalStateException("Local access verification unavailable")

/** Same sanitized boundary, but trusted runtime can avoid treating bounded saturation as poison. */
internal class RoomLocalAccessVerificationBusy : RoomLocalAccessVerificationUnavailable()

/** True writer/COMMIT/rollback/outer-cleanup uncertainty, unlike an ordinary provider refusal. */
internal class RoomLocalAccessVerificationStorageUncertain : RoomLocalAccessVerificationUnavailable()

internal fun localAccessVerificationUnavailable(): Nothing = throw RoomLocalAccessVerificationUnavailable()
