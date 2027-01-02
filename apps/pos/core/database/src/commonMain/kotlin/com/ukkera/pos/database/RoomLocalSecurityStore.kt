package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.BatchedDeviceProtectedLocalStorage
import com.ukkera.pos.security.DeviceProtectedLocalStorage
import com.ukkera.pos.security.KeyProtectionStatus
import com.ukkera.pos.security.LocalAccessIssuance
import com.ukkera.pos.security.LocalAccountSessionState
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalEmployeePrincipal
import com.ukkera.pos.security.LocalOpenResult
import com.ukkera.pos.security.LocalBatchOpenResult
import com.ukkera.pos.security.LocalBatchSealResult
import com.ukkera.pos.security.LocalSealResult
import com.ukkera.pos.security.LocalSessionTransaction
import com.ukkera.pos.security.LocalAuthConfiguration
import com.ukkera.pos.security.LocalAuthEvent
import com.ukkera.pos.security.LocalBranchInstallationRecord
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalRefreshIssuance
import com.ukkera.pos.security.LocalSessionArchive
import com.ukkera.pos.security.LocalSessionMaintenance
import com.ukkera.pos.security.ProtectedLocalActionApproval
import com.ukkera.pos.security.LocalSessions
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PasswordHashRecord
import com.ukkera.pos.security.SessionTransition
import com.ukkera.pos.security.SessionTransitionDenial
import com.ukkera.pos.security.localLoginKey
import com.ukkera.pos.security.ProtectedLocalTable
import com.ukkera.pos.security.ThrottleDimension
import com.ukkera.pos.security.PersistentThrottleState
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.ProtectedLocalAccount
import com.ukkera.pos.security.ProtectedLocalBinding
import com.ukkera.pos.security.ProtectedLocalOpenSelection
import com.ukkera.pos.security.ProtectedLocalRecordKey
import com.ukkera.pos.security.ProtectedLocalSealSelection
import com.ukkera.pos.security.ProtectedLocalStorageFormat
import com.ukkera.pos.security.ProtectedStorageKeyReference
import com.ukkera.pos.security.SealedLocalRecord
import com.ukkera.pos.security.SessionStatus
import com.ukkera.pos.security.ThrottleKey
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.VerifiedLocalIdentity

/**
 * Inert protected persistence only. There is no initializer, login/session issuance ceremony,
 * credential reset, policy activation, admission ceremony or accepting gateway in this adapter.
 * The injected provider/key must be separately qualified; a status flag is not that evidence.
 */
internal class RoomLocalSecurityStore(
    internal val database: MasterRoomDatabase,
    private val protection: DeviceProtectedLocalStorage,
    private val keyReference: ProtectedStorageKeyReference,
    private val physicalRegistry: PhysicalInstructionPublicationRegistry? = null,
    private val rpcSessionFence: LocalMasterRpcSessionFence? = null,
) {
    /** Generation-fenced, secret-free RAM cache of Master-verified interactive sessions (Tier 2A).
     * Keyed only by (connectionId, SHA-256(bearerBytes)); never stores raw bearer tokens.
     * Cleared immediately on any security write transaction AND rejected automatically whenever
     * `database.runtimeHistoryOwner.currentHistoryGeneration` advances, `peer.isCurrent()` is false,
     * or the Master monotonic clock passes `min(accessExpiresAt, workExpiresAt)`. */
    internal class RamVerifiedSessionKey(
        val connectionId: DomainId,
        val bearerDigest: PayloadDigest,
    ) {
        override fun equals(other: Any?): Boolean =
            other is RamVerifiedSessionKey && connectionId == other.connectionId && bearerDigest == other.bearerDigest
        override fun hashCode(): Int = 31 * connectionId.hashCode() + bearerDigest.hashCode()
        override fun toString(): String = "RamVerifiedSessionKey([REDACTED])"
    }

    internal class RamVerifiedSessionEntry(
        val historyGeneration: Long,
        val view: LocalSessionView,
        val identity: VerifiedLocalIdentity,
        val issuedAtElapsedMillis: Long,
        val accessExpiresAtElapsedMillis: Long,
        val workExpiresAtElapsedMillis: Long,
        val bootId: DomainId,
        val issuerContextId: DomainId,
        val peerPublicKeyIdentifier: String?,
        val peerPublicFingerprint: String?,
    ) {
        fun matchesObservation(
            observed: RoomLocalAuthorizationObservation,
            currentGeneration: Long,
            peer: RoomLocalAccessPeerBinding,
        ): Boolean =
            currentGeneration >= 0L &&
                historyGeneration == currentGeneration &&
                issuerContextId == observed.issuerContextId &&
                bootId == observed.moment.bootId &&
                observed.moment.elapsedMillis >= issuedAtElapsedMillis &&
                observed.moment.elapsedMillis < minOf(accessExpiresAtElapsedMillis, workExpiresAtElapsedMillis) &&
                peerPublicKeyIdentifier == peer.publicKeyIdentifier &&
                peerPublicFingerprint == peer.publicFingerprint

        override fun toString(): String = "RamVerifiedSessionEntry([REDACTED])"
    }

    private val ramVerifiedSessions = MutableStateFlow<Map<RamVerifiedSessionKey, RamVerifiedSessionEntry>>(emptyMap())

    internal fun currentRamSessionGeneration(): Long {
        val owner = database.runtimeHistoryOwner
        if (owner != null) {
            return owner.currentStableHistoryGeneration()
        }
        return database.currentStableDirectWriterGeneration()
    }

    internal fun isProtectionQualifiedForRamFastPath(): Boolean =
        protection.protectionStatus == KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT

    internal fun invalidateRamVerifiedSessions() {
        if (ramVerifiedSessions.value.isNotEmpty()) {
            ramVerifiedSessions.value = emptyMap()
        }
    }

    internal suspend fun lookupRamVerifiedSession(
        connectionId: DomainId,
        bearerDigest: PayloadDigest,
        expectedScope: BranchScope,
        peer: RoomLocalAccessPeerBinding,
        observe: suspend () -> RoomLocalAuthorizationObservation,
    ): RamVerifiedSessionEntry? {
        if (!isProtectionQualifiedForRamFastPath()) return null
        val gen = currentRamSessionGeneration()
        if (gen < 0L) return null
        val entry = ramVerifiedSessions.value[RamVerifiedSessionKey(connectionId, bearerDigest)] ?: return null
        if (entry.historyGeneration != gen ||
            entry.view.scope != expectedScope ||
            entry.identity.scope != expectedScope ||
            entry.view.deviceId != peer.deviceId ||
            entry.identity.deviceId != peer.deviceId ||
            entry.peerPublicKeyIdentifier != peer.publicKeyIdentifier ||
            entry.peerPublicFingerprint != peer.publicFingerprint
        ) {
            return null
        }
        val observed = observe()
        if (!isProtectionQualifiedForRamFastPath()) return null
        val genAfter = currentRamSessionGeneration()
        if (genAfter != gen) return null
        return entry.takeIf { it.matchesObservation(observed, genAfter, peer) }
    }

    internal fun putRamVerifiedSession(
        connectionId: DomainId,
        bearerDigest: PayloadDigest,
        entry: RamVerifiedSessionEntry,
    ) {
        if (!isProtectionQualifiedForRamFastPath()) return
        if (entry.historyGeneration < 0L || currentRamSessionGeneration() != entry.historyGeneration) return
        val key = RamVerifiedSessionKey(connectionId, bearerDigest)
        while (true) {
            val before = ramVerifiedSessions.value
            val pruned = if (before.size >= 256 && key !in before) {
                before.filterValues { it.historyGeneration == entry.historyGeneration }.let { live ->
                    if (live.size >= 256) LinkedHashMap(live).apply {
                        val it = entries.iterator()
                        if (it.hasNext()) { it.next(); it.remove() }
                    } else live
                }
            } else before
            val next = LinkedHashMap<RamVerifiedSessionKey, RamVerifiedSessionEntry>(pruned.size + 1).apply {
                putAll(pruned)
                put(key, entry)
            }
            if (ramVerifiedSessions.compareAndSet(before, next)) break
        }
        // Re-check generation and protection status after publish to close any concurrent write/revocation race cleanly.
        if (!isProtectionQualifiedForRamFastPath() || currentRamSessionGeneration() != entry.historyGeneration) {
            invalidateRamVerifiedSessions()
        }
    }

    /** Key selector equality only; actual protected operations and qualified custody remain mandatory. */
    internal fun usesInstallationKey(reference: ProtectedStorageKeyReference): Boolean = keyReference == reference

    internal fun ownsPhysicalRegistry(registry: PhysicalInstructionPublicationRegistry): Boolean = physicalRegistry === registry

    /**
     * The caller supplies its actual writer, never a new/nested transaction. Only the narrow
     * reader escapes; neither the mutable transaction, DAOs nor credential record is exposed.
     * The concrete TransactionView owns closure, including caught failures and rollback.
     */
    internal fun borrowAuthorizationReader(
        owner: MasterRoomDatabase,
        connection: Transactor,
        requireGloballyUnmutated: Boolean = false,
    ): RoomLocalAuthorizationReader {
        if (owner !== database) protectedLocalUnavailable()
        val authReadMode = if (requireGloballyUnmutated) SettledAuthReadMode.GLOBALLY_UNMUTATED
            else SettledAuthReadMode.UNMUTATED_AUTH_TABLES
        return RoomLocalAuthorizationReader(RoomLocalSecurityTransaction(
            database, connection, database.localSecurity(), protection, keyReference, physicalRegistry, rpcSessionFence,
            settledAuthReadMode = authReadMode,
        ))
    }

    /** Only the kernel-owned approval binding may borrow this actual writer transaction. */
    internal fun borrowApprovalTransaction(owner: MasterRoomDatabase, connection: Transactor): RoomLocalSecurityTransaction {
        if (owner !== database) protectedLocalUnavailable()
        return RoomLocalSecurityTransaction(database, connection, database.localSecurity(), protection, keyReference,
            physicalRegistry, rpcSessionFence, settledAuthReadMode = SettledAuthReadMode.CURRENT_FRAME_BOUND)
    }

    suspend fun <T> transaction(block: suspend (RoomLocalSecurityTransaction) -> T): T {
        currentCoroutineContext().ensureActive()
        invalidateRamVerifiedSessions()
        val value = try {
            localSecurityWriter(database) { connection ->
                transactionAtWriter(connection, block)
            }
        } finally {
            invalidateRamVerifiedSessions()
        }
        // Includes outer COMMIT/driver/invalidation errors; never return a provisional success.
        currentCoroutineContext().ensureActive()
        return value.valueOrThrow()
    }

    /** Strictly read-only security transaction on a native read-only Room frame (zero writes). */
    internal suspend fun <T> readOnlyTransaction(block: suspend (RoomLocalSecurityTransaction) -> T): T {
        currentCoroutineContext().ensureActive()
        val value = localSecurityReadOnlyWriter(database) { connection ->
            executeAtWriter(connection, readOnly = true) { transaction ->
                val result = block(transaction)
                transaction.requireAdministrationWriteCount(0)
                result
            }
        }
        currentCoroutineContext().ensureActive()
        return value.valueOrThrow()
    }

    /** Uses only the original owner's already acquired writer. Failure outcomes must cross
     * the full outer native settlement before they are unwrapped by the owning service. */
    internal suspend fun <T> transactionAtWriter(
        connection: Transactor,
        block: suspend (RoomLocalSecurityTransaction) -> T,
    ): RoomLocalSecurityOutcome<T> = executeAtWriter(connection, readOnly = false, block)

    private suspend fun <T> executeAtWriter(
        connection: Transactor,
        readOnly: Boolean,
        block: suspend (RoomLocalSecurityTransaction) -> T,
    ): RoomLocalSecurityOutcome<T> {
        // Reject nested callers: the returned value must follow this transaction's COMMIT,
        // not escape while a caller can still roll back an enclosing writer transaction.
        if (readOnly) requireDurableReadConnection(database, connection) else requireDurableWriter(connection)
        currentCoroutineContext().ensureActive()
        if (!readOnly) invalidateRamVerifiedSessions()
        val txType = if (readOnly && database.runtimeHistoryOwner == null) {
            Transactor.SQLiteTransactionType.DEFERRED
        } else {
            Transactor.SQLiteTransactionType.IMMEDIATE
        }
        return try { connection.withTransaction<RoomLocalSecurityOutcome<T>>(txType) {
            val history = database.runtimeHistoryOwner?.frameFor(connection)
            history?.enterTransaction(currentCoroutineContext())
            val transaction = RoomLocalSecurityTransaction(
                database, connection, database.localSecurity(), protection, keyReference, physicalRegistry, rpcSessionFence,
            )
            history?.bindSecurity(transaction)
            try {
                val result = localSecurityBody {
                    try {
                        transaction.ensureCurrent()
                        val captured = block(transaction)
                        transaction.finishNormalReturn()
                        captured
                    } catch (failure: Throwable) {
                        // Observe only an original installation's static failure location,
                        // before the existing detail-free outcome conversion below.
                        try {
                            val owner = database.runtimeHistoryOwner
                            if (owner != null && owner.originalRecord.record.parent == null) {
                                reportOriginalInstallationBodyFailure(failure)
                            }
                        } catch (_: Throwable) { /* Diagnostics cannot change the outcome. */ }
                        throw failure
                    }
                }
                // A normal rollback(result) return proves cleanup; a thrown inner exception
                // alone does not (Room may attach a failed unwind to it).
                if (result !is RoomLocalSecurityOutcome.Value) rollback(result)
                result
            } finally {
                if (!readOnly) invalidateRamVerifiedSessions()
                transaction.close()
            }
        } } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            if (isStorageIntegrityFailure(failure)) {
                try { database.runtimeHistoryOwner?.frameFor(connection)?.recordStorageIntegrityViolation() } catch (_: Throwable) {}
            }
            // Preserve only the static outer failure before detail-free uncertainty conversion.
            if (database.runtimeHistoryOwner != null) {
                try { reportRuntimeHistoryLoanFailure(failure) }
                catch (_: Throwable) { /* Observation cannot change the outcome. */ }
            }
            localStorageUncertain()
        }
    }

}

internal enum class SettledAuthReadMode {
    NONE,
    UNMUTATED_AUTH_TABLES,
    GLOBALLY_UNMUTATED,
    CURRENT_FRAME_BOUND,
}

/** Borrowed only for one live Room writer transaction. Never retain it or treat it as authority. */
internal class RoomLocalSecurityTransaction internal constructor(
    private val database: MasterRoomDatabase,
    private val connection: Transactor,
    private val dao: LocalSecurityDao,
    private val protection: DeviceProtectedLocalStorage,
    private val keyReference: ProtectedStorageKeyReference,
    private val physicalRegistry: PhysicalInstructionPublicationRegistry? = null,
    private val rpcSessionFence: LocalMasterRpcSessionFence? = null,
    private var settledAuthReadMode: SettledAuthReadMode = SettledAuthReadMode.NONE,
) : LocalSessionTransaction {
    private var active = true
    private var failed = false
    private var storageUncertain = false
    private var conflicted = false
    private var writes = 0
    private var actionApprovalFrame: RoomLocalActionApprovalFrame? = null
    private var deviceRevocationFrame: RoomLocalDeviceRevocationFrame? = null
    private var accountAdministrationFrame: RoomLocalAccountAdministrationFrame? = null
    private var employeeCreationFrame: RoomLocalEmployeeCreationFrame? = null
    private var administrationObservationFrame: RoomLocalAdministrationObservationFrame? = null
    private var provisioningFrame: RoomLocalProvisioningFrame? = null
    private var authenticationFrame: RoomLocalAuthenticationFrame? = null
    private var branchInstallationFrame: RoomLocalBranchInstallationFrame? = null
    private var originalInstallationFrame: RoomSelfOwnedBranchInstallationFrame? = null
    private var serialPublicationFrame: RoomSerialPublicationRequestFrame? = null

    internal fun belongsTo(owner: MasterRoomDatabase): Boolean = database === owner

    internal suspend fun ensureCurrent() {
        try {
            currentCoroutineContext().ensureActive()
            if (storageUncertain) localStorageUncertain()
            check(active && !failed)
            val inTransaction = try { connection.inTransaction() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { uncertain() }
            if (!inTransaction) uncertain()
            currentCoroutineContext().ensureActive()
            check(active && !failed)
        } catch (cancelled: CancellationException) {
            failed = true
            throw cancelled
        } catch (_: RoomLocalStorageUncertain) {
            uncertain()
        } catch (_: Exception) {
            refuse()
        }
    }

    internal suspend fun ensureCommittable() {
        ensureCurrent()
        // An ignored/caught later CAS failure must not commit an earlier member of a pair.
        if (conflicted && writes != 0) refuse()
    }

    /** A dedicated approval frame, not a general-purpose caller-supplied commit callback. */
    internal suspend fun openActionApprovalFrame(
        principal: LocalEmployeePrincipal,
        source: RoomCurrentLocalAuthorizationSource,
        peer: RoomLocalAccessPeerBinding,
    ): RoomLocalActionApprovalFrame {
        ensureCurrent()
        if (hasFinalizationFrame()) refuse()
        val context = currentCoroutineContext()
        val frame = RoomLocalActionApprovalFrame(TransactionView.forWriter(principal.scope, database.facts(),
            database, connection, context, principal), principal, source, peer, context)
        actionApprovalFrame = frame
        frame.initialize(this)
        return frame
    }

    /** Current requester authorization on the original writer, not a detached cached grant. */
    internal suspend fun openSerialPublicationFrame(
        principal: LocalEmployeePrincipal,
        source: RoomCurrentLocalAuthorizationSource,
    ): RoomSerialPublicationRequestFrame {
        ensureCurrent()
        if (hasFinalizationFrame()) refuse()
        val history = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
        val context = currentCoroutineContext()
        val frame = RoomSerialPublicationRequestFrame(TransactionView.forWriter(principal.scope, database.facts(),
            database, connection, context, principal), history, principal, source, context)
        serialPublicationFrame = frame
        frame.initialize(this)
        return frame
    }

    /** Specific captured device-revocation proof, never an arbitrary commit callback. */
    internal suspend fun attachDeviceRevocationFrame(frame: RoomLocalDeviceRevocationFrame) {
        ensureCurrent()
        if (hasFinalizationFrame()) refuse()
        deviceRevocationFrame = frame
        frame.initialize(this)
    }

    /** Exact reset/disable/session-revoke proof, attached before the first owned effect. */
    internal suspend fun attachAccountAdministrationFrame(frame: RoomLocalAccountAdministrationFrame) {
        ensureCurrent()
        if (hasFinalizationFrame()) refuse()
        accountAdministrationFrame = frame
        frame.initialize(this)
    }

    internal suspend fun attachEmployeeCreationFrame(frame: RoomLocalEmployeeCreationFrame,
        inputs: RoomLocalEmployeeCreationInputs) {
        ensureCurrent()
        if (hasFinalizationFrame()) refuse()
        employeeCreationFrame = frame
        frame.initialize(this, inputs)
    }

    internal suspend fun requireEmployeeCreationWriteCount(frame: RoomLocalEmployeeCreationFrame, expected: Int) {
        ensureCurrent()
        if (employeeCreationFrame !== frame || expected !in 0..RuntimeHistoryProfileV2.MAX_CHANGES || writes != expected) refuse()
    }

    internal fun beginHistoryEmployeeCreation(frame: RoomLocalEmployeeCreationFrame, capture: RuntimeDelegatedEmployeeCreationCapture) {
        if (employeeCreationFrame !== frame) refuse()
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).beginEmployeeCreation(capture)
    }

    internal fun completeHistoryEmployeeCreation(frame: RoomLocalEmployeeCreationFrame, capture: RuntimeDelegatedEmployeeCreationCapture) {
        if (employeeCreationFrame !== frame) refuse()
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).completeEmployeeCreation(capture)
    }

    internal suspend fun attachAdministrationObservationFrame(frame: RoomLocalAdministrationObservationFrame) {
        requireAdministrationWriteCount(0)
        if (hasFinalizationFrame()) refuse()
        administrationObservationFrame = frame
        frame.initialize(this)
    }

    internal suspend fun requireAdministrationWriteCount(expected: Int) {
        ensureCurrent()
        check(expected in 0..1)
        if (writes != expected) refuse()
    }

    internal suspend fun requireSerialPublicationWriteCount(expected: Int) {
        ensureCurrent()
        check(expected in 0..1)
        if (serialPublicationFrame == null || writes != expected) refuse()
    }

    /** Only this distinct variable-image device effect can consume this write census. */
    internal suspend fun requireDeviceRevocationWriteCount(expected: Int) {
        ensureCurrent()
        check(expected in 0..RuntimeDeviceRevocationEvidenceV1.MAX_IMAGES)
        if (writes != expected) refuse()
    }

    /** Exact current ceremony and a closed provisioning/lookup effect, not a commit callback. */
    internal suspend fun attachProvisioningFrame(frame: RoomLocalProvisioningFrame) {
        ensureCurrent()
        if (hasFinalizationFrame()) refuse()
        provisioningFrame = frame
        frame.initialize(this)
    }

    /** Specific verified first-install/receipt proof, attached before any initial BranchRow effect. */
    internal suspend fun attachBranchInstallationFrame(frame: RoomLocalBranchInstallationFrame) {
        ensureCurrent()
        if (hasFinalizationFrame()) refuse()
        branchInstallationFrame = frame
        frame.initialize(this)
    }

    internal suspend fun attachOriginalInstallationFrame(frame: RoomSelfOwnedBranchInstallationFrame) {
        ensureCurrent(); if(hasFinalizationFrame()) refuse(); originalInstallationFrame=frame; frame.initialize(this)
    }
    internal suspend fun originalInstallationFootprint(initial: Boolean): Boolean = operation {
        val owner=checkNotNull(database.runtimeHistoryOwner)
        check(owner.originalRecord.record.parent==null)
        RoomBranchInstallationStorage.originalFootprint(connection,initial)
    }
    internal fun captureOriginalInstallation(snapshot: com.ukkera.pos.security.LocalBranchInstallationSnapshotV2,
        receipt: com.ukkera.pos.security.LocalBranchInstallationReceiptV2) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).captureInstallation(snapshot,receipt)
    }
    internal suspend fun insertOriginalInstallationBranch(frame: RoomSelfOwnedBranchInstallationFrame,
        receipt: com.ukkera.pos.security.LocalBranchInstallationReceiptV2) {
        ensureCurrent(); if(originalInstallationFrame!==frame || !frame.permits(this,receipt)) refuse()
        physicalRegistry?.denyScope(receipt.core.allocation.coordinates.scope)
        fenceRpcSessionsBeforeWrite(LocalMasterRpcSessionInvalidation.All)
        operation { database.facts().insertBranch(RoomBranchInstallationStorage.originalBranch(receipt)) }; writes++
    }
    internal suspend fun insertOriginalInstallationReceipt(frame: RoomSelfOwnedBranchInstallationFrame,
        receipt: com.ukkera.pos.security.LocalBranchInstallationReceiptV2) {
        ensureCurrent(); if(originalInstallationFrame!==frame || !frame.permits(this,receipt)) refuse()
        val c=receipt.core.allocation.coordinates
        val binding=ProtectedLocalBinding(ProtectedLocalRecordKey.AuthEvent(c.scope,c.installationId),Revision(0))
        val sealed=sealOwned(binding,validated { LocalBranchInstallationCodecV2.encodeEvent(receipt) }, invalidation = LocalMasterRpcSessionInvalidation.None)
        operation { database.localAuthentication().insertEvent(ProtectedLocalAuthEventRow(c.scope.storageKey(),c.installationId.value,
            binding.schemaVersion,sealed.formatVersion,sealed.algorithm,0,keyReference.keyId.value,sealed.copyNonce(),sealed.copyCiphertextAndTag())) }; writes++
    }
    internal suspend fun insertIosOriginalInstallationBranchAndReceipt(
        receipt: com.ukkera.pos.security.LocalBranchInstallationReceiptV2,
    ) {
        ensureCurrent()
        val c = receipt.core.allocation.coordinates
        physicalRegistry?.denyScope(c.scope)
        fenceRpcSessionsBeforeWrite(LocalMasterRpcSessionInvalidation.All)
        operation { database.facts().insertBranch(RoomBranchInstallationStorage.originalBranch(receipt)) }; writes++
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.AuthEvent(c.scope, c.installationId), Revision(0))
        val sealed = sealOwned(binding, validated { LocalBranchInstallationCodecV2.encodeEvent(receipt) }, invalidation = LocalMasterRpcSessionInvalidation.None)
        operation {
            database.localAuthentication().insertEvent(
                ProtectedLocalAuthEventRow(
                    c.scope.storageKey(), c.installationId.value,
                    binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0,
                    keyReference.keyId.value, sealed.copyNonce(), sealed.copyCiphertextAndTag(),
                ),
            )
        }; writes++
    }
    internal suspend fun readOriginalInstallationReceipt(scope: BranchScope,installationId: DomainId): com.ukkera.pos.security.LocalBranchInstallationReceiptV2? =
        read(ProtectedLocalRecordKey.AuthEvent(scope,installationId),LocalBranchInstallationCodecV2::decodeEvent)

    internal suspend fun attachAuthenticationFrame(frame: RoomLocalAuthenticationFrame) {
        ensureCurrent(); if (hasFinalizationFrame()) refuse(); authenticationFrame=frame
    }
    internal fun historyPurpose(value: RuntimeWritePurposeV2,actor: DomainId? = null,request: DomainId? = null,
        contentDigest: PayloadDigest? = null) {
        database.runtimeHistoryOwner?.frameFor(connection)?.captureSecurityPurpose(value,actor,request,contentDigest)
    }
    internal suspend fun historyMasterLifecycle(evidence: RuntimeMasterLifecycleEvidenceV1,
        principal: LocalEmployeePrincipal, authorization: AuthorizedAction,
        facts: RoomLocalAuthorizationFacts, observed: RoomLocalAuthorizationObservation) {
        ensureCurrent()
        database.runtimeHistoryOwner?.frameFor(connection)?.captureMasterLifecycleEvidence(
            this, evidence, principal, authorization, facts, observed)
    }
    internal fun historyThrottle(evidence: RuntimeThrottleEvidenceV1) {
        database.runtimeHistoryOwner?.frameFor(connection)?.captureThrottle(evidence)
    }
    internal fun historyApprovalAttempt() {
        database.runtimeHistoryOwner?.frameFor(connection)?.captureApprovalAttempt()
    }
    internal fun beginHistoryApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.beginApprovalIssuance(capture)
    }
    internal fun completeHistoryApprovalIssuance(capture: RuntimeActionApprovalIssuanceCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.completeApprovalIssuance(capture)
    }
    internal fun beginHistoryApprovalUse(capture: RuntimeActionApprovalUseCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.beginApprovalUse(capture)
    }
    internal fun requireActionApprovalRetirementHistory() {
        val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
        frame.requireApprovalRetirementHistory()
    }
    internal suspend fun actionApprovalIssuanceOrigins(): List<RuntimeApprovalIssuanceOrigin> =
        (database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()).approvalIssuanceOrigins()
    internal suspend fun verifyActionApprovalRetirementHistory(value: ProtectedLocalActionApproval, event: LocalAuthEvent?): Long? {
        val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
        return frame.verifyApprovalRetirementHistory(value, event)
    }
    internal fun beginHistoryApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) {
        val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
        frame.beginApprovalRetirement(capture)
    }
    internal fun completeHistoryApprovalRetirement(capture: RuntimeActionApprovalRetirementCapture) {
        val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
        frame.completeApprovalRetirement(capture)
    }
    internal fun beginHistorySerialPublication(capture: RuntimeSerialPublicationRequestCapture) {
        (database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()).beginSerialPublication(capture)
    }
    internal fun completeHistorySerialPublication(capture: RuntimeSerialPublicationRequestCapture) {
        (database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()).completeSerialPublication(capture)
    }
    internal suspend fun readHistorySerialPublicationRequest(requestId: DomainId): RuntimeSerialPublicationRequestEvidenceV1? =
        (database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()).readSerialPublicationRequest(requestId)
    internal suspend fun readHistorySerialPublicationOrigins(actorId: DomainId): List<RuntimeSerialPublicationRequestEvidenceV1> =
        (database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()).serialPublicationOrigins(actorId)
    internal suspend fun beginHistoryAuthentication(scope: BranchScope, actorId: DomainId, deviceId: DomainId,
        eventId: DomainId, action: RuntimeAuthenticationActionV1, at: RoomLocalAuthorizationObservation,
        newSessionId: DomainId?, previousSessionId: DomainId?, explicitDeviceMove: Boolean): RuntimeAuthenticationCapture? {
        val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: return null
        // Re-read actual authenticated dependencies on this loan before any session maintenance.
        // In sign-in this must also match the captured password attempt's unchanged incarnation.
        val account = readProtectedAccount(scope, actorId) ?: refuse()
        val policy = readPolicy(scope, actorId) ?: refuse()
        val admission = readAdmission(scope, deviceId) ?: refuse()
        val configuration = readAuthConfiguration(scope, actorId) ?: refuse()
        fun digest(bytes: ByteArray): PayloadDigest = try { sha256(bytes) } finally { bytes.fill(0) }
        return RuntimeAuthenticationCapture(scope, actorId, deviceId, eventId, action, at.publicValue(),
            newSessionId, previousSessionId, explicitDeviceMove, RuntimeThrottleDependenciesV1(
                digest(ProtectedLocalSecurityCodec.encodeAccount(account)), digest(LocalEffectivePolicyCodec.encodePolicy(policy)),
                digest(ProtectedLocalSecurityCodec.encodeAdmission(admission)), digest(LocalAuthenticationCodec.encodeConfiguration(configuration))))
            .also(frame::beginAuthentication)
    }
    internal fun completeHistoryAuthentication(capture: RuntimeAuthenticationCapture?, denial: SessionTransitionDenial? = null,
        access: LocalAccessIssuance? = null, refresh: LocalRefreshIssuance? = null) {
        if (capture != null) checkNotNull(database.runtimeHistoryOwner).frameFor(connection)
            .completeAuthentication(capture, denial, access, refresh)
    }
    internal suspend fun bindOriginalEmployeeFrame(permit: com.ukkera.pos.security.NativeLocalEmployeeProvisioningPermit):
        com.ukkera.pos.security.NativeEmployeeProvisioningFrame {
        ensureCurrent(); if (writes != 0) refuse()
        val historyOwner = checkNotNull(database.runtimeHistoryOwner)
        return historyOwner.bindOriginalEmployeeFrame(historyOwner.frameFor(connection), permit)
    }
    internal fun beginHistoryEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).beginEmployeeProvisioning(capture)
    }
    internal fun completeHistoryEmployeeProvisioning(capture: RuntimeEmployeeProvisioningCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).completeEmployeeProvisioning(capture)
    }
    internal suspend fun bindOriginalEmployeePolicyFrame(permit: com.ukkera.pos.security.NativeLocalEmployeePolicyActivationPermit):
        com.ukkera.pos.security.NativeEmployeePolicyActivationFrame {
        ensureCurrent(); if (writes != 0) refuse()
        val historyOwner = checkNotNull(database.runtimeHistoryOwner)
        return historyOwner.bindOriginalEmployeePolicyFrame(historyOwner.frameFor(connection), permit)
    }
    internal fun beginHistoryEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).beginEmployeePolicyActivation(capture)
    }
    internal fun completeHistoryEmployeePolicyActivation(capture: RuntimeEmployeePolicyActivationCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).completeEmployeePolicyActivation(capture)
    }
    internal suspend fun bindOriginalDeviceAdmissionFrame(permit: com.ukkera.pos.security.NativeLocalDeviceAdmissionPermit):
        com.ukkera.pos.security.NativeDeviceAdmissionFrame {
        ensureCurrent(); if (writes != 0) refuse()
        val historyOwner = checkNotNull(database.runtimeHistoryOwner)
        return historyOwner.bindOriginalDeviceAdmissionFrame(historyOwner.frameFor(connection), permit)
    }
    internal fun beginHistoryDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).beginDeviceAdmission(capture)
    }
    internal fun completeHistoryDeviceAdmission(capture: RuntimeDeviceAdmissionCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).completeDeviceAdmission(capture)
    }
    internal fun beginHistorySessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.beginSessionRevocation(capture)
    }
    internal fun completeHistorySessionRevocation(capture: RuntimeSessionRevocationHistoryCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.completeSessionRevocation(capture)
    }
    internal fun beginHistoryEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.beginEmployeePolicyUpdate(capture)
    }
    internal fun completeHistoryEmployeePolicyUpdate(capture: RuntimeEmployeePolicyUpdateCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.completeEmployeePolicyUpdate(capture)
    }
    internal fun beginHistoryEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).beginEmployeeCreationCancellation(capture)
    }
    internal fun completeHistoryEmployeeCreationCancellation(capture: RuntimeEmployeeCreationCancellationCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).completeEmployeeCreationCancellation(capture)
    }
    internal fun beginHistoryAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.beginAdministrationCancellation(capture)
    }
    internal fun completeHistoryAdministrationCancellation(capture: RuntimeAdministrationCancellationCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.completeAdministrationCancellation(capture)
    }
    /** Immutable native origin selects the capture slice only; it grants no authority. */
    internal fun originalCohostDeviceRevocationOrigin(principal: LocalEmployeePrincipal,
        before: LocalDeviceAdmission): LocalDeviceAdmission? = database.runtimeHistoryOwner?.frameFor(connection)
        ?.originalCohostDeviceRevocationOrigin(principal, before)
    internal fun beginHistoryDeviceRevocation(capture: RuntimeDeviceRevocationCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.beginDeviceRevocation(capture)
    }
    internal fun completeHistoryDeviceRevocation(capture: RuntimeDeviceRevocationCapture) {
        database.runtimeHistoryOwner?.frameFor(connection)?.completeDeviceRevocation(capture)
    }
    /** Selects only a declaration grammar; the live target row is never a native origin. */
    internal fun isAdditionalDeviceRevocationCaptureCandidate(principal: LocalEmployeePrincipal,
        operatorBefore: LocalDeviceAdmission, targetBefore: LocalDeviceAdmission): Boolean =
        database.runtimeHistoryOwner?.frameFor(connection)
            ?.isAdditionalDeviceRevocationCaptureCandidate(principal, operatorBefore, targetBefore) == true
    internal fun beginHistoryAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).beginAdditionalDeviceRevocation(capture)
    }
    internal fun completeHistoryAdditionalDeviceRevocation(capture: RuntimeAdditionalDeviceRevocationCapture) {
        checkNotNull(database.runtimeHistoryOwner).frameFor(connection).completeAdditionalDeviceRevocation(capture)
    }
    private fun hasFinalizationFrame(): Boolean = originalInstallationFrame != null || authenticationFrame != null || actionApprovalFrame != null || deviceRevocationFrame != null ||
        accountAdministrationFrame != null || employeeCreationFrame != null || administrationObservationFrame != null || provisioningFrame != null || branchInstallationFrame != null || serialPublicationFrame != null

    internal suspend fun finishNormalReturn() {
        ensureCommittable()
        actionApprovalFrame?.prepareNormalReturn(this)
        deviceRevocationFrame?.prepareNormalReturn(this)
        accountAdministrationFrame?.prepareNormalReturn(this)
        employeeCreationFrame?.prepareNormalReturn(this)
        administrationObservationFrame?.prepareNormalReturn(this)
        provisioningFrame?.prepareNormalReturn(this)
        branchInstallationFrame?.prepareNormalReturn(this)
        originalInstallationFrame?.prepareNormalReturn(this)
        serialPublicationFrame?.prepareNormalReturn(this)
        // All connection/key/dependency work precedes the dedicated frame's last clock sample.
        ensureCommittable()
        authenticationFrame?.prepareNormalReturn(this)
        database.runtimeHistoryOwner?.frameFor(connection)?.prepareFromSecurity(this)
        actionApprovalFrame?.finishNow()
        deviceRevocationFrame?.finishNow()
        accountAdministrationFrame?.finishNow()
        employeeCreationFrame?.finishNow()
        administrationObservationFrame?.finishNow()
        provisioningFrame?.finishNow()
        branchInstallationFrame?.finishNow()
        originalInstallationFrame?.finishNow()
        serialPublicationFrame?.finishNow()
        authenticationFrame?.finishNow()
        database.runtimeHistoryOwner?.frameFor(connection)?.finishFromSecurity(this)
    }

    internal suspend fun close() {
        active = false
        // An approval view may own a stock scratch loan. Its synchronous owner
        // must await that loan's cleanup before releasing the Room transaction.
        try {
            actionApprovalFrame?.close()
        } finally {
            deviceRevocationFrame?.close()
            accountAdministrationFrame?.close()
            employeeCreationFrame?.close()
            administrationObservationFrame?.close()
            provisioningFrame?.close()
            branchInstallationFrame?.close()
            originalInstallationFrame?.close()
            serialPublicationFrame?.close()
            authenticationFrame?.close()
        }
    }

    internal suspend fun installationFootprint(): RoomBranchInstallationFootprint =
        operation { RoomBranchInstallationStorage.footprint(connection) } ?: refuse()

    internal suspend fun matchesInstallationBranch(expected: BranchRow): Boolean =
        operation { RoomBranchInstallationStorage.matchesBranch(connection, expected) }

    /** Not a generic branch seed: only this transaction's attached installation frame may insert. */
    internal suspend fun insertInstallationBranch(frame: RoomLocalBranchInstallationFrame, record: LocalBranchInstallationRecord) {
        ensureCurrent()
        if (branchInstallationFrame !== frame || !frame.permitsBranchInsertion(this, record)) refuse()
        val row = validated { RoomBranchInstallationStorage.branch(record) }
        // The only protected-store business-table write not passing through sealOwned.
        physicalRegistry?.denyScope(record.request.identity.scope)
        fenceRpcSessionsBeforeWrite(LocalMasterRpcSessionInvalidation.All)
        operation { database.facts().insertBranch(row) }
        writes++
    }

    internal fun refuse(): Nothing {
        failed = true
        if (storageUncertain) localStorageUncertain()
        protectedLocalUnavailable()
    }

    private fun uncertain(): Nothing {
        failed = true
        storageUncertain = true
        localStorageUncertain()
    }

    override suspend fun readAccount(scope: BranchScope, actorId: DomainId): LocalAccountSessionState? =
        readProtectedAccount(scope, actorId)?.state

    suspend fun readProtectedAccount(scope: BranchScope, actorId: DomainId): ProtectedLocalAccount? =
        read(ProtectedLocalRecordKey.Account(scope, actorId), ProtectedLocalSecurityCodec::decodeAccount)

    suspend fun readPolicy(scope: BranchScope, actorId: DomainId): ActivatedLocalPolicy? =
        read(ProtectedLocalRecordKey.EffectivePolicy(scope, actorId), LocalEffectivePolicyCodec::decodePolicy)

    suspend fun readAdmission(scope: BranchScope, deviceId: DomainId): LocalDeviceAdmission? =
        read(ProtectedLocalRecordKey.Admission(scope, deviceId), ProtectedLocalSecurityCodec::decodeAdmission)

    suspend fun readThrottle(key: ThrottleKey): PersistentThrottleState? =
        read(ProtectedLocalRecordKey.Throttle(key), ProtectedLocalSecurityCodec::decodeThrottle)

    /** Both throttle buckets on the same settled/current-frame writer in one protected batch. */
    internal suspend fun readThrottlePair(
        accountKey: ThrottleKey,
        deviceKey: ThrottleKey,
    ): Pair<PersistentThrottleState, PersistentThrottleState>? {
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection != null) {
            val records = prepareReads(listOf(
                ProtectedLocalRecordKey.Throttle(accountKey),
                ProtectedLocalRecordKey.Throttle(deviceKey),
            ))
            if (records != null) {
                val opened = openBatch(records, batchProtection)
                return decodeRead(records[0], opened[0], ProtectedLocalSecurityCodec::decodeThrottle) to
                    decodeRead(records[1], opened[1], ProtectedLocalSecurityCodec::decodeThrottle)
            }
        }
        val account = readThrottle(accountKey) ?: return null
        val device = readThrottle(deviceKey) ?: return null
        return account to device
    }

    /** Account, policy, admission, and optional auth configuration in one protected batch. */
    internal suspend fun readThrottleDependencies(
        scope: BranchScope,
        actorId: DomainId,
        deviceId: DomainId,
        includeConfiguration: Boolean,
    ): RoomThrottleDependenciesSnapshot? {
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection != null) {
            val keys = buildList(if (includeConfiguration) 4 else 3) {
                add(ProtectedLocalRecordKey.Account(scope, actorId))
                add(ProtectedLocalRecordKey.EffectivePolicy(scope, actorId))
                add(ProtectedLocalRecordKey.Admission(scope, deviceId))
                if (includeConfiguration) add(ProtectedLocalRecordKey.AuthConfiguration(scope, actorId))
            }
            val records = prepareReads(keys)
            if (records != null) {
                val opened = openBatch(records, batchProtection)
                return RoomThrottleDependenciesSnapshot(
                    account = decodeRead(records[0], opened[0], ProtectedLocalSecurityCodec::decodeAccount),
                    policy = decodeRead(records[1], opened[1], LocalEffectivePolicyCodec::decodePolicy),
                    admission = decodeRead(records[2], opened[2], ProtectedLocalSecurityCodec::decodeAdmission),
                    configuration = if (includeConfiguration) {
                        decodeRead(records[3], opened[3], LocalAuthenticationCodec::decodeConfiguration)
                    } else null,
                )
            }
        }
        val account = readProtectedAccount(scope, actorId) ?: return null
        val policy = readPolicy(scope, actorId) ?: return null
        val admission = readAdmission(scope, deviceId) ?: return null
        val configuration = if (includeConfiguration) readAuthConfiguration(scope, actorId) ?: return null else null
        return RoomThrottleDependenciesSnapshot(account, policy, admission, configuration)
    }

    suspend fun readIssuance(scope: BranchScope, sessionId: DomainId): LocalAccessIssuance? =
        read(ProtectedLocalRecordKey.SessionIssuance(scope, sessionId), ProtectedLocalSecurityCodec::decodeIssuance)

    /** Both issuance records precede current session matching. Use one protected batch
     * on the same settled writer when both exact envelopes are present. */
    internal suspend fun readAuthenticationIssuances(scope: BranchScope, sessionId: DomainId):
        Pair<LocalAccessIssuance, LocalRefreshIssuance?>? {
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection != null) {
            val records = prepareReads(listOf(
                ProtectedLocalRecordKey.SessionIssuance(scope, sessionId),
                ProtectedLocalRecordKey.RefreshIssuance(scope, sessionId),
            ))
            if (records != null) {
                val opened = openBatch(records, batchProtection)
                return decodeRead(records[0], opened[0], ProtectedLocalSecurityCodec::decodeIssuance) to
                    decodeRead(records[1], opened[1], LocalAuthenticationCodec::decodeRefresh)
            }
        }
        val access = readIssuance(scope, sessionId) ?: return null
        return access to readRefresh(scope, sessionId)
    }

    suspend fun readAuthConfiguration(scope: BranchScope, actorId: DomainId): LocalAuthConfiguration? =
        read(ProtectedLocalRecordKey.AuthConfiguration(scope, actorId), LocalAuthenticationCodec::decodeConfiguration)

    /** The caller has authenticated issuance and admission in this same transaction. */
    internal suspend fun readAuthenticationAccount(scope: BranchScope, actorId: DomainId):
        Triple<ProtectedLocalAccount, LocalAuthConfiguration, ActivatedLocalPolicy>? {
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection != null) {
            val records = prepareReads(listOf(
                ProtectedLocalRecordKey.Account(scope, actorId),
                ProtectedLocalRecordKey.AuthConfiguration(scope, actorId),
                ProtectedLocalRecordKey.EffectivePolicy(scope, actorId),
            ))
            if (records != null) {
                val opened = openBatch(records, batchProtection)
                return Triple(
                    decodeRead(records[0], opened[0], ProtectedLocalSecurityCodec::decodeAccount),
                    decodeRead(records[1], opened[1], LocalAuthenticationCodec::decodeConfiguration),
                    decodeRead(records[2], opened[2], LocalEffectivePolicyCodec::decodePolicy),
                )
            }
        }
        // When a row is missing, authenticate the preceding rows in order before
        // treating the session as absent. This keeps the existing refusal ordering.
        val account = readProtectedAccount(scope, actorId) ?: return null
        val configuration = readAuthConfiguration(scope, actorId) ?: return null
        val policy = readPolicy(scope, actorId) ?: return null
        return Triple(account, configuration, policy)
    }

    /** Caller already authenticated issuance for [deviceId]/[actorId]; batches all 4 rows in one openBatch. */
    internal suspend fun readAuthenticationAdmissionAndAccount(
        scope: BranchScope,
        deviceId: DomainId,
        actorId: DomainId,
    ): Pair<LocalDeviceAdmission, Triple<ProtectedLocalAccount, LocalAuthConfiguration, ActivatedLocalPolicy>>? {
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection != null) {
            val records = prepareReads(listOf(
                ProtectedLocalRecordKey.Admission(scope, deviceId),
                ProtectedLocalRecordKey.Account(scope, actorId),
                ProtectedLocalRecordKey.AuthConfiguration(scope, actorId),
                ProtectedLocalRecordKey.EffectivePolicy(scope, actorId),
            ))
            if (records != null) {
                val opened = openBatch(records, batchProtection)
                return decodeRead(records[0], opened[0], ProtectedLocalSecurityCodec::decodeAdmission) to Triple(
                    decodeRead(records[1], opened[1], ProtectedLocalSecurityCodec::decodeAccount),
                    decodeRead(records[2], opened[2], LocalAuthenticationCodec::decodeConfiguration),
                    decodeRead(records[3], opened[3], LocalEffectivePolicyCodec::decodePolicy),
                )
            }
        }
        val admission = readAdmission(scope, deviceId) ?: return null
        val accountTriple = readAuthenticationAccount(scope, actorId) ?: return null
        return admission to accountTriple
    }

    /** Narrow account projection; no session is fabricated for a prospective recipient. */
    internal suspend fun readHandoffRecipient(scope: BranchScope, orderId: DomainId, actorId: DomainId,
        requirePresent: Boolean = false,
        action: com.ukkera.pos.security.SecurityAction = com.ukkera.pos.security.SecurityAction.ORDER_HANDOFF): LocalHandoffRecipient? {
        val account = readProtectedAccount(scope, actorId)
        if (account == null) { if (requirePresent) refuse(); return null }
        if (account.state.actorId != actorId || account.state.scope != scope) refuse()
        return projectHandoffRecipient(scope, orderId, account, action)
    }

    private suspend fun projectHandoffRecipient(scope: BranchScope, orderId: DomainId,
        account: ProtectedLocalAccount,
        action: com.ukkera.pos.security.SecurityAction = com.ukkera.pos.security.SecurityAction.ORDER_HANDOFF): LocalHandoffRecipient? {
        if (!account.state.enabled || account.state.generation.value == Long.MAX_VALUE || account.credential == null) return null
        val actorId = account.state.actorId
        val policy = readPolicy(scope, actorId) ?: refuse()
        val configuration = readAuthConfiguration(scope, actorId) ?: refuse()
        return validated {
            check(account.state.scope == scope && account.state.actorId == actorId && policy.scope == scope && policy.actorId == actorId &&
                configuration.scope == scope && configuration.actorId == actorId)
            if (!com.ukkera.pos.security.AuthorizationEvaluator.permitsLocalRecipient(policy, scope, orderId, action)) null
            else LocalHandoffRecipient(actorId, configuration.login.value, account.state.revision, policy.revision)
        }
    }

    internal suspend fun handoffRecipientPage(scope: BranchScope, requesterId: DomainId, orderId: DomainId,
        after: DomainId?, limit: Int): LocalHandoffRecipientPage {
        require(limit in 1..20)
        val mode = rootedReadMode(settledAuthReadMode)
        if (database.runtimeHistoryOwner != null &&
            (mode == SettledAuthReadMode.GLOBALLY_UNMUTATED || mode == SettledAuthReadMode.CURRENT_FRAME_BOUND)) {
            val selected = mutableListOf<LocalHandoffRecipient>()
            // The protected account set has a fixed bound independent of business history.
            // Complete the exact membership proof even when the returned page fills first.
            forEachAccount(scope) { account ->
                val actor = account.state.actorId
                if (selected.size <= limit && actor != requesterId && (after == null || actor.value > after.value)) {
                    projectHandoffRecipient(scope, orderId, account)?.let(selected::add)
                }
            }
            return if (selected.size > limit) LocalHandoffRecipientPage(selected.take(limit), selected[limit - 1].actorId)
            else LocalHandoffRecipientPage(selected, null)
        }
        var cursor = after?.value
        var scanned = 0
        val selected = mutableListOf<LocalHandoffRecipient>()
        while (true) {
            val page = operation { database.localAuthentication().accountPage(scope.storageKey(), cursor) }
            if (page.isEmpty()) return LocalHandoffRecipientPage(selected, null)
            for (row in page) {
                if (++scanned > 4096) refuse() // Existing protected account-census profile, never a successful prefix.
                val id = validated { check(row.storageValid && (cursor == null || row.actorId > checkNotNull(cursor))); DomainId(row.actorId) }
                cursor = id.value
                if (id == requesterId) continue
                val recipient = readHandoffRecipient(scope, orderId, id, requirePresent = true) ?: continue
                selected += recipient
                if (selected.size > limit) return LocalHandoffRecipientPage(selected.take(limit), selected[limit - 1].actorId)
            }
        }
    }

    internal suspend fun handoffInboxTarget(scope: BranchScope, actorId: DomainId): DomainId? {
        val account = readProtectedAccount(scope, actorId) ?: return null
        if (!account.state.enabled || account.credential == null) return null
        val policy = readPolicy(scope, actorId) ?: refuse()
        return validated { check(policy.scope == scope && policy.actorId == actorId)
            com.ukkera.pos.security.AuthorizationEvaluator.localHandoffInboxAuthorizationTarget(policy, scope) }
    }

    suspend fun readRefresh(scope: BranchScope, sessionId: DomainId): LocalRefreshIssuance? =
        read(ProtectedLocalRecordKey.RefreshIssuance(scope, sessionId), LocalAuthenticationCodec::decodeRefresh)

    suspend fun readAuthEvent(scope: BranchScope, eventId: DomainId): LocalAuthEvent? =
        read(ProtectedLocalRecordKey.AuthEvent(scope, eventId), LocalAuthenticationCodec::decodeEvent)

    /** Batched ordered auth-event read (chunks of 4) for trust-chain verification; missing row returns null. */
    internal suspend fun readAuthEvents(scope: BranchScope, eventIds: List<DomainId>): List<LocalAuthEvent>? {
        if (eventIds.isEmpty()) return emptyList()
        val result = ArrayList<LocalAuthEvent>(eventIds.size)
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection != null) {
            var index = 0
            while (index < eventIds.size) {
                val end = minOf(index + 4, eventIds.size)
                val keys = (index until end).map { ProtectedLocalRecordKey.AuthEvent(scope, eventIds[it]) }
                val records = prepareReads(keys) ?: return null
                val opened = openBatch(records, batchProtection)
                for (offset in records.indices) {
                    result.add(decodeRead(records[offset], opened[offset], LocalAuthenticationCodec::decodeEvent))
                }
                index = end
            }
            return result
        }
        for (eventId in eventIds) {
            result.add(readAuthEvent(scope, eventId) ?: return null)
        }
        return result
    }

    suspend fun readSessionArchive(scope: BranchScope, sessionId: DomainId): LocalSessionArchive? =
        read(ProtectedLocalRecordKey.SessionArchive(scope, sessionId), LocalAuthenticationCodec::decodeArchive)

    suspend fun readActionApproval(scope: BranchScope, approvalId: DomainId): ProtectedLocalActionApproval? =
        read(ProtectedLocalRecordKey.ActionApproval(scope, approvalId), LocalActionApprovalCodec::decode)

    private suspend fun resolveLoginActor(scope: BranchScope, login: LocalLoginIdentifier): Pair<DomainId, String>? {
        val key = validated { localLoginKey(scope, login) }
        val locator = operation { database.localAuthentication().resolveLogin(scope.storageKey(), key) }
        val actor = locator?.let { validated { check(it.storageValid); DomainId(it.actorId) } }
        val mode = rootedReadMode(settledAuthReadMode)
        val owner = database.runtimeHistoryOwner
        if (owner != null &&
            mode in setOf(SettledAuthReadMode.GLOBALLY_UNMUTATED, SettledAuthReadMode.CURRENT_FRAME_BOUND)
        ) {
            operation {
                if (scope != owner.originalScope) refuse()
                val frame = owner.frameFor(connection)
                val loginKey = validated { PayloadDigest(key) }
                if (mode == SettledAuthReadMode.CURRENT_FRAME_BOUND) {
                    frame.verifyCurrentFrameLoginActor(loginKey, actor)
                } else {
                    if (writes != 0) refuse()
                    frame.verifySettledLoginActor(loginKey, actor)
                }
            }
        }
        return actor?.let { it to key }
    }

    suspend fun resolveLogin(scope: BranchScope, login: LocalLoginIdentifier): LocalAuthConfiguration? {
        val (actor, key) = resolveLoginActor(scope, login) ?: return null
        val configuration = readAuthConfiguration(scope, actor) ?: refuse()
        if (configuration.login != login || configuration.loginKey != key) refuse()
        return configuration
    }

    internal enum class SignInDependencyFailureBucket(val bucket: String) {
        DEVICE_NOT_ADMITTED("device_not_admitted"),
        LOGIN_NOT_FOUND("login_not_found"),
        ACCOUNT_NOT_FOUND("account_not_found"),
        POLICY_NOT_FOUND("policy_not_found"),
        DEPENDENCY_MISSING("dependency_missing"),
    }

    internal sealed interface SignInDependencyResolution {
        class Found(val snapshot: RoomThrottleDependenciesSnapshot) : SignInDependencyResolution
        class Missing(val reason: SignInDependencyFailureBucket) : SignInDependencyResolution
    }

    /**
     * Resolve login + admission + account + policy in a single protected batch for sign-in
     * capture. Preserves missing-row / admission refusal ordering by falling back when any
     * dependency row is absent.
     */
    internal suspend fun resolveSignInDependencies(
        scope: BranchScope,
        deviceId: DomainId,
        login: LocalLoginIdentifier,
    ): RoomThrottleDependenciesSnapshot? =
        (resolveSignInDependenciesWithReason(scope, deviceId, login) as? SignInDependencyResolution.Found)?.snapshot

    internal suspend fun resolveSignInDependenciesWithReason(
        scope: BranchScope,
        deviceId: DomainId,
        login: LocalLoginIdentifier,
    ): SignInDependencyResolution {
        if (protection !is BatchedDeviceProtectedLocalStorage) {
            val admission = readAdmission(scope, deviceId)
                ?: return SignInDependencyResolution.Missing(SignInDependencyFailureBucket.DEVICE_NOT_ADMITTED)
            if (!admission.admitted) return SignInDependencyResolution.Missing(SignInDependencyFailureBucket.DEVICE_NOT_ADMITTED)
            val configuration = resolveLogin(scope, login)
                ?: return SignInDependencyResolution.Missing(SignInDependencyFailureBucket.LOGIN_NOT_FOUND)
            val account = readProtectedAccount(scope, configuration.actorId)
                ?: return SignInDependencyResolution.Missing(SignInDependencyFailureBucket.ACCOUNT_NOT_FOUND)
            val policy = readPolicy(scope, configuration.actorId)
                ?: return SignInDependencyResolution.Missing(SignInDependencyFailureBucket.POLICY_NOT_FOUND)
            return SignInDependencyResolution.Found(RoomThrottleDependenciesSnapshot(account, policy, admission, configuration))
        }
        val resolved = resolveLoginActor(scope, login)
        if (resolved == null) {
            readAdmission(scope, deviceId)
            return SignInDependencyResolution.Missing(SignInDependencyFailureBucket.LOGIN_NOT_FOUND)
        }
        val (actor, key) = resolved
        val snapshot = readThrottleDependencies(scope, actor, deviceId, includeConfiguration = true)
            ?: return SignInDependencyResolution.Missing(SignInDependencyFailureBucket.DEPENDENCY_MISSING)
        val configuration = snapshot.configuration ?: refuse()
        if (configuration.login != login || configuration.loginKey != key) refuse()
        return SignInDependencyResolution.Found(snapshot)
    }

    private suspend fun protectedMemberCount(scope: BranchScope, table: RuntimeHistoryTableV2, maximum: Int): Int? {
        val mode = rootedReadMode(settledAuthReadMode)
        if (mode != SettledAuthReadMode.GLOBALLY_UNMUTATED && mode != SettledAuthReadMode.CURRENT_FRAME_BOUND) return null
        val owner = database.runtimeHistoryOwner ?: return null
        return operation {
            if (scope != owner.originalScope) refuse()
            owner.frameFor(connection).requireProtectedMemberCount(table, maximum,
                requireGloballyUnmutated = mode == SettledAuthReadMode.GLOBALLY_UNMUTATED)
        }
    }

    /** Bounded paged enumeration, never an untrusted caller-selected SQL/table name. */
    suspend fun forEachAccount(scope: BranchScope, block: suspend (ProtectedLocalAccount) -> Unit) {
        val expected = protectedMemberCount(scope, RuntimeHistoryTableV2.ACCOUNT, 4096)
        var after: String? = null
        var count = 0
        while (true) {
            val page = operation { database.localAuthentication().accountPage(scope.storageKey(), after) }
            if (page.isEmpty()) {
                if (expected != null && (count != expected ||
                    protectedMemberCount(scope, RuntimeHistoryTableV2.ACCOUNT, 4096) != expected)) refuse()
                return
            }
            for (row in page) {
                if (++count > 4096) refuse()
                val id = validated {
                    check(row.storageValid && (after == null || row.actorId > checkNotNull(after)))
                    DomainId(row.actorId)
                }
                block(readProtectedAccount(scope, id) ?: refuse())
                after = id.value
            }
        }
    }

    /** Authenticates the entire bounded retained set, including revoked admissions. */
    suspend fun readAdmissions(scope: BranchScope): List<LocalDeviceAdmission> {
        val expected = protectedMemberCount(scope, RuntimeHistoryTableV2.ADMISSION, 256)
        val rows = operation { database.localAuthentication().deviceIds(scope.storageKey()) }
        if (rows.size > 256 || (expected != null && rows.size != expected)) refuse()
        val ids = ArrayList<DomainId>(rows.size)
        var after: String? = null
        for (row in rows) {
            val id = validated { check(row.storageValid && (after == null || row.actorId > checkNotNull(after))); DomainId(row.actorId) }
            ids.add(id)
            after = id.value
        }
        val admissions = ArrayList<LocalDeviceAdmission>(ids.size)
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection != null && ids.isNotEmpty()) {
            var index = 0
            while (index < ids.size) {
                val end = minOf(index + 4, ids.size)
                val keys = (index until end).map { ProtectedLocalRecordKey.Admission(scope, ids[it]) }
                val records = prepareReads(keys) ?: refuse()
                val opened = openBatch(records, batchProtection)
                for (offset in records.indices) {
                    admissions.add(decodeRead(records[offset], opened[offset], ProtectedLocalSecurityCodec::decodeAdmission))
                }
                index = end
            }
            return admissions.toList()
        }
        for (id in ids) {
            val value = readAdmission(scope, id) ?: refuse()
            admissions.add(value)
        }
        return admissions.toList()
    }

    suspend fun admittedDeviceIds(scope: BranchScope): Set<DomainId> =
        readAdmissions(scope).filter { it.admitted }.map { it.deviceId }.toSet()

    /**
     * Maintenance-only full authentication, including inactive/history rows. Fixed metadata-first
     * rowid pages include negative IDs, all scopes and malformed keys rather than filtering them
     * into absence. A foreign scope or unsupported shape refuses the whole staged operation.
     */
    suspend fun authenticateCensus(scope: BranchScope, maximumRecords: Long): Map<String, Long> {
        if (maximumRecords <= 0) refuse()
        var total = 0L
        val counts = linkedMapOf<String, Long>()
        for (table in ProtectedLocalTable.entries) {
            val physical = protectedPhysicalTable(table)
            val idColumn = when (table) {
                ProtectedLocalTable.ACCOUNT, ProtectedLocalTable.EFFECTIVE_POLICY, ProtectedLocalTable.THROTTLE,
                ProtectedLocalTable.AUTH_CONFIGURATION -> "actorId"
                ProtectedLocalTable.ADMISSION -> "deviceId"
                ProtectedLocalTable.SESSION_ISSUANCE, ProtectedLocalTable.REFRESH_ISSUANCE, ProtectedLocalTable.SESSION_ARCHIVE -> "sessionId"
                ProtectedLocalTable.AUTH_EVENT -> "eventId"
                ProtectedLocalTable.ACTION_APPROVAL -> "approvalId"
            }
            val dimension = if (table == ProtectedLocalTable.THROTTLE)
                "CASE WHEN typeof(dimensionKey)='text' AND length(CAST(dimensionKey AS BLOB)) IN (7,43) THEN dimensionKey ELSE '' END" else "''"
            var after: Long? = null
            var count = 0L
            while (true) {
                val page = operation { connection.usePrepared(
                    "SELECT rowid, CASE WHEN typeof(scope)='text' AND length(CAST(scope AS BLOB))=110 THEN scope ELSE '' END, " +
                        "CASE WHEN typeof($idColumn)='text' AND length(CAST($idColumn AS BLOB))=36 THEN $idColumn ELSE '' END, $dimension " +
                        "FROM $physical WHERE (? IS NULL OR rowid>?) ORDER BY rowid LIMIT 256",
                ) { statement ->
                    val cursor = after
                    if (cursor == null) { statement.bindNull(1); statement.bindNull(2) }
                    else { statement.bindLong(1, cursor); statement.bindLong(2, cursor) }
                    buildList {
                        while (statement.step()) add(ProtectedCensusLocator(statement.getLong(0), statement.getText(1),
                            statement.getText(2), statement.getText(3)))
                    }
                } }
                if (page.isEmpty()) break
                for (row in page) {
                    if (total == maximumRecords) refuse()
                    val key = validated {
                        check(row.scope == scope.storageKey() && (after == null || row.rowid > checkNotNull(after)))
                        val id = DomainId(row.id)
                        when (table) {
                            ProtectedLocalTable.ACCOUNT -> ProtectedLocalRecordKey.Account(scope, id)
                            ProtectedLocalTable.EFFECTIVE_POLICY -> ProtectedLocalRecordKey.EffectivePolicy(scope, id)
                            ProtectedLocalTable.ADMISSION -> ProtectedLocalRecordKey.Admission(scope, id)
                            ProtectedLocalTable.SESSION_ISSUANCE -> ProtectedLocalRecordKey.SessionIssuance(scope, id)
                            ProtectedLocalTable.AUTH_CONFIGURATION -> ProtectedLocalRecordKey.AuthConfiguration(scope, id)
                            ProtectedLocalTable.REFRESH_ISSUANCE -> ProtectedLocalRecordKey.RefreshIssuance(scope, id)
                            ProtectedLocalTable.AUTH_EVENT -> ProtectedLocalRecordKey.AuthEvent(scope, id)
                            ProtectedLocalTable.SESSION_ARCHIVE -> ProtectedLocalRecordKey.SessionArchive(scope, id)
                            ProtectedLocalTable.ACTION_APPROVAL -> ProtectedLocalRecordKey.ActionApproval(scope, id)
                            ProtectedLocalTable.THROTTLE -> ProtectedLocalRecordKey.Throttle(ThrottleKey(scope, id,
                                if (row.dimension == "account") ThrottleDimension.Account else {
                                    check(row.dimension.startsWith("device:") && row.dimension.length == 43)
                                    ThrottleDimension.Device(DomainId(row.dimension.substring(7)))
                                }))
                        }
                    }
                    val value: Any? = when (key) {
                        is ProtectedLocalRecordKey.Account -> readProtectedAccount(scope, key.actorId)
                        is ProtectedLocalRecordKey.EffectivePolicy -> readPolicy(scope, key.actorId)
                        is ProtectedLocalRecordKey.Admission -> readAdmission(scope, key.deviceId)
                        is ProtectedLocalRecordKey.Throttle -> readThrottle(key.key)
                        is ProtectedLocalRecordKey.SessionIssuance -> readIssuance(scope, key.sessionId)
                        is ProtectedLocalRecordKey.AuthConfiguration -> readAuthConfiguration(scope, key.actorId)
                        is ProtectedLocalRecordKey.RefreshIssuance -> readRefresh(scope, key.sessionId)
                        is ProtectedLocalRecordKey.AuthEvent -> readAuthEvent(scope, key.eventId)
                        is ProtectedLocalRecordKey.SessionArchive -> readSessionArchive(scope, key.sessionId)
                        is ProtectedLocalRecordKey.ActionApproval -> readActionApproval(scope, key.approvalId)
                    }
                    if (value == null) refuse()
                    count++; total++; after = row.rowid
                }
            }
            counts[physical] = count
        }
        return counts.toMap()
    }

    /** Internal provisioning primitives. Only the controlled service may authorize their use. */
    suspend fun insertAccount(value: ProtectedLocalAccount) {
        val state = value.state
        if (state.revision.value != 0L || state.generation.value != 0L || state.sessions.isNotEmpty()) refuse()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.Account(state.scope, state.actorId), state.revision)
        val sealed = sealOwned(binding, validated { ProtectedLocalSecurityCodec.encodeAccount(value) }, invalidation = LocalMasterRpcSessionInvalidation.Account(value, null))
        operation { dao.insertAccount(ProtectedLocalAccountRow(state.scope.storageKey(), state.actorId.value,
            binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    suspend fun insertPolicy(value: ActivatedLocalPolicy) {
        if (value.revision.value != 0L) refuse()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.EffectivePolicy(value.scope, value.actorId), value.revision)
        val sealed = sealOwned(binding, validated { LocalEffectivePolicyCodec.encodePolicy(value) }, invalidation = LocalMasterRpcSessionInvalidation.Policy(value.scope, value.actorId))
        operation { dao.insertPolicy(ProtectedEffectivePolicyRow(value.scope.storageKey(), value.actorId.value,
            binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    /** No merge or default grants; the trusted activation ceremony supplies the complete policy. */
    suspend fun replacePolicy(expectedRevision: Revision, next: ActivatedLocalPolicy): Boolean {
        val previous = readPolicy(next.scope, next.actorId) ?: return conflict()
        if (previous.revision != expectedRevision || expectedRevision.value == Long.MAX_VALUE ||
            next.revision.value != expectedRevision.value + 1) return conflict()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.EffectivePolicy(next.scope, next.actorId), next.revision)
        val sealed = sealOwned(binding, validated { LocalEffectivePolicyCodec.encodePolicy(next) }, invalidation = LocalMasterRpcSessionInvalidation.Policy(next.scope, next.actorId))
        return wrote(operation { dao.replacePolicy(next.scope.storageKey(), next.actorId.value,
            expectedRevision.value, next.revision.value, binding.schemaVersion, sealed.formatVersion,
            sealed.algorithm, keyReference.keyId.value, sealed.copyNonce(), sealed.copyCiphertextAndTag()) })
    }

    suspend fun insertAdmission(value: LocalDeviceAdmission) {
        if (value.revision.value != 0L) refuse()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.Admission(value.scope, value.deviceId), value.revision)
        val sealed = sealOwned(binding, validated { ProtectedLocalSecurityCodec.encodeAdmission(value) }, invalidation = LocalMasterRpcSessionInvalidation.Admission(value))
        operation { dao.insertAdmission(ProtectedDeviceAdmissionRow(value.scope.storageKey(), value.deviceId.value,
            binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    suspend fun insertThrottle(value: PersistentThrottleState) {
        if (value.revision.value != 0L || value.activeAttempt != null || value.failures != 0 || value.remainingDelayMillis != 0L) refuse()
        val key = ProtectedLocalRecordKey.Throttle(value.key)
        val binding = ProtectedLocalBinding(key, value.revision)
        val sealed = sealOwned(binding, validated { ProtectedLocalSecurityCodec.encodeThrottle(value) }, invalidation = LocalMasterRpcSessionInvalidation.None)
        operation { dao.insertThrottle(ProtectedLoginThrottleRow(value.key.scope.storageKey(), value.key.actorId.value,
            key.dimensionKey, binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    suspend fun insertAuthConfiguration(value: LocalAuthConfiguration) {
        if (value.revision.value != 0L) refuse()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.AuthConfiguration(value.scope, value.actorId), value.revision)
        val sealed = sealOwned(binding, validated { LocalAuthenticationCodec.encodeConfiguration(value) }, invalidation = LocalMasterRpcSessionInvalidation.None)
        operation { database.localAuthentication().insertConfiguration(ProtectedLocalAuthConfigurationRow(
            value.scope.storageKey(), value.actorId.value, value.loginKey, binding.schemaVersion, sealed.formatVersion,
            sealed.algorithm, 0, keyReference.keyId.value, sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    suspend fun insertRefresh(value: LocalRefreshIssuance) {
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.RefreshIssuance(value.scope, value.sessionId), value.revision)
        val sealed = sealOwned(binding, validated { LocalAuthenticationCodec.encodeRefresh(value) }, invalidation = LocalMasterRpcSessionInvalidation.None)
        operation { database.localAuthentication().insertRefresh(ProtectedLocalRefreshIssuanceRow(value.scope.storageKey(),
            value.sessionId.value, binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    suspend fun insertAuthEvent(value: LocalAuthEvent) {
        if (value.kind == com.ukkera.pos.security.LocalAuthEventKind.ACTION_APPROVAL_RETIRED) {
            val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
            frame.requireApprovalRetirementEvent(value)
        }
        if (value.kind == com.ukkera.pos.security.LocalAuthEventKind.SERIAL_PUBLICATION_REQUEST) {
            val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
            frame.requireSerialPublicationEvent(value)
        }
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.AuthEvent(value.scope, value.eventId), value.revision)
        val sealed = sealOwned(binding, validated { LocalAuthenticationCodec.encodeEvent(value) }, invalidation = LocalMasterRpcSessionInvalidation.None, event = value)
        operation { database.localAuthentication().insertEvent(ProtectedLocalAuthEventRow(value.scope.storageKey(),
            value.eventId.value, binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    suspend fun insertActionApproval(value: ProtectedLocalActionApproval) {
        val record = value.record
        if (!value.hasApproverIncarnation || record.revision != Revision(0) || record.consumedByOperationId != null) refuse()
        val scope = record.requirement.scope as? BranchScope ?: refuse()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.ActionApproval(scope, record.approvalId), record.revision)
        val sealed = sealOwned(binding, validated { LocalActionApprovalCodec.encode(value) }, invalidation = LocalMasterRpcSessionInvalidation.None, approval = value)
        operation { database.localActionApprovals().insert(ProtectedLocalActionApprovalRow(scope.storageKey(), record.approvalId.value,
            binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    suspend fun consumeActionApproval(expected: ProtectedLocalActionApproval, next: ProtectedLocalActionApproval): Boolean {
        val scope = expected.record.requirement.scope as? BranchScope ?: refuse()
        val current = readActionApproval(scope, expected.record.approvalId) ?: return conflict()
        if (readVerifiedActionApprovalRetirement(this, current) != null) return conflict()
        val boundOperation = expected.record.requirement.binding?.operationId ?: refuse()
        if (!expected.hasApproverIncarnation || !next.hasApproverIncarnation ||
            expected.record.revision != Revision(0) || expected.record.consumedByOperationId != null ||
            next.record != expected.record.copy(revision = Revision(1), consumedByOperationId = boundOperation) ||
            !sameApproval(current, expected) || !sameApproval(expected.consumed(next.record), next)) return conflict()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.ActionApproval(scope, next.record.approvalId), Revision(1))
        val sealed = sealOwned(binding, validated { LocalActionApprovalCodec.encode(next) }, invalidation = LocalMasterRpcSessionInvalidation.None, approval = next)
        return wrote(operation { database.localActionApprovals().consume(scope.storageKey(), next.record.approvalId.value,
            binding.schemaVersion, sealed.formatVersion, sealed.algorithm, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag()) })
    }

    private fun sameApproval(first: ProtectedLocalActionApproval, second: ProtectedLocalActionApproval): Boolean = validated {
        val a = LocalActionApprovalCodec.encode(first)
        try {
            val b = LocalActionApprovalCodec.encode(second)
            try { a.contentEquals(b) } finally { b.fill(0) }
        } finally { a.fill(0) }
    }

    private suspend fun insertSessionArchive(value: LocalSessionArchive) {
        val session = value.session
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.SessionArchive(session.scope, session.sessionId), value.revision)
        val sealed = sealOwned(binding, validated { LocalAuthenticationCodec.encodeArchive(value) }, invalidation = LocalMasterRpcSessionInvalidation.None)
        operation { database.localAuthentication().insertArchive(ProtectedLocalSessionArchiveRow(session.scope.storageKey(),
            session.sessionId.value, binding.schemaVersion, sealed.formatVersion, sealed.algorithm, 0, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag())) }
        writes++
    }

    /**
     * The ONLY history-removal path. Inserts exact immutable revoked records and CASes the
     * account in this transaction; any insert/CAS/COMMIT failure rolls back the whole archive.
     * Live sessions, credentials, original session identity/generation and issuances are unchanged.
     */
    suspend fun archiveRevokedSessions(scope: BranchScope, actorId: DomainId, now: MonotonicMoment): LocalAccountSessionState =
        archiveRevokedSessionsAccount(scope, actorId, now).state

    internal suspend fun archiveRevokedSessionsAccount(
        scope: BranchScope,
        actorId: DomainId,
        now: MonotonicMoment,
        knownAccount: ProtectedLocalAccount? = null,
    ): ProtectedLocalAccount {
        val current = knownAccount ?: readProtectedAccount(scope, actorId) ?: refuse()
        val before = current.state
        val archival = validated { LocalSessionMaintenance.archiveWhenFull(before) } ?: return current
        for (session in archival.archived) insertSessionArchive(LocalSessionArchive(session, now))
        val next = archival.retained
        val updated = ProtectedLocalAccount(next, current.credentialRevision, current.credential)
        if (!writeAccount(before.revision, updated, current.credentialRevision)) refuse()
        return updated
    }

    /**
     * A freshly password-authenticated login need not explicitly move a work session which is
     * already cryptographically unusable after expiry/restart/revocation. Access expiry alone
     * does NOT retire a still-renewable work session. No timestamp/issuance is ever backfilled.
     */
    suspend fun retireUnusableInteractiveSessions(
        scope: BranchScope,
        actorId: DomainId,
        current: RoomLocalAuthorizationObservation,
        knownAccount: ProtectedLocalAccount? = null,
    ): ProtectedLocalAccount {
        val account = knownAccount ?: readProtectedAccount(scope, actorId) ?: refuse()
        val expired = mutableSetOf<DomainId>()
        for (session in account.state.sessions) {
            if (session.status != SessionStatus.ACTIVE || session.authenticationPurpose != AuthenticationPurpose.INTERACTIVE) continue
            val access = readIssuance(scope, session.sessionId) ?: continue
            val refresh = readRefresh(scope, session.sessionId)
            val admission = readAdmission(scope, session.deviceId) ?: refuse()
            if (validated { LocalSessionMaintenance.retirementRequired(account, session, access, refresh, admission,
                    current.publicValue()) }) expired.add(session.sessionId)
        }
        if (expired.isNotEmpty()) {
            val next = LocalSessions.revokeSelected(account.state, expired) as? SessionTransition.Applied ?: refuse()
            val updated = ProtectedLocalAccount(next.state, account.credentialRevision, account.credential)
            if (!writeAccount(account.state.revision, updated, account.credentialRevision)) refuse()
            return updated
        }
        return account
    }

    /** Credential replacement advances its independent binding and revokes ALL active sessions. */
    suspend fun resetCredential(scope: BranchScope, actorId: DomainId, expectedAccountRevision: Revision,
        expectedCredentialRevision: Revision, credential: PasswordHashRecord): LocalAccountSessionState? {
        val current = readProtectedAccount(scope, actorId) ?: return null
        if (current.state.revision != expectedAccountRevision || current.credentialRevision != expectedCredentialRevision ||
            expectedCredentialRevision.value == Long.MAX_VALUE || !current.state.enabled) return null
        val transition = LocalSessions.revokeAll(current.state) as? SessionTransition.Applied ?: refuse()
        if (!transition.state.enabled) return null // Counter exhaustion is not a usable credential reset.
        val next = validated { ProtectedLocalAccount(transition.state, expectedCredentialRevision.next(), credential) }
        if (!writeAccount(expectedAccountRevision, next, current.credentialRevision)) refuse()
        return next.state
    }

    /** Atomic first credential and enablement under the attached target-bound administration
     * frame. Existing verifier, policy, throttle and revoked-token history are never replaced. */
    suspend fun activateCredential(target: com.ukkera.pos.security.LocalAccountReactivation,
        credential: PasswordHashRecord): LocalAccountSessionState? {
        val account = readProtectedAccount(target.scope, target.actorId) ?: return null
        val before = account.state
        val policy = readPolicy(target.scope, target.actorId) ?: return null
        val configuration = readAuthConfiguration(target.scope, target.actorId) ?: return null
        if (before.enabled || account.credential != null || before.revision != target.expectedAccountRevision ||
            account.credentialRevision != target.expectedCredentialRevision || policy.revision != target.expectedPolicyRevision ||
            configuration.revision != target.expectedConfigurationRevision || account.credentialRevision.value == Long.MAX_VALUE ||
            before.revision.value >= Long.MAX_VALUE - 1 || before.generation.value >= Long.MAX_VALUE - 1 ||
            before.sessions.any { it.status == SessionStatus.ACTIVE }) return null
        if (readThrottle(ThrottleKey(target.scope, target.actorId, ThrottleDimension.Account)) == null) refuse()
        for (device in readAdmissions(target.scope)) {
            if (readThrottle(ThrottleKey(target.scope, target.actorId, ThrottleDimension.Device(device.deviceId))) == null) refuse()
        }
        val next = (LocalSessions.reactivate(before) as? SessionTransition.Applied)?.state ?: return null
        val after = validated { ProtectedLocalAccount(next, account.credentialRevision.next(), credential) }
        if (!writeAccount(before.revision, after, account.credentialRevision)) refuse()
        return after.state
    }

    /** The sole enable write; the attached frame must prove current explicit authority. */
    suspend fun reactivateAccount(target: com.ukkera.pos.security.LocalAccountReactivation): LocalAccountSessionState? {
        val account = readProtectedAccount(target.scope, target.actorId) ?: return null
        val before = account.state
        val policy = readPolicy(target.scope, target.actorId) ?: return null
        val configuration = readAuthConfiguration(target.scope, target.actorId) ?: return null
        if (before.enabled || before.revision != target.expectedAccountRevision ||
            account.credentialRevision != target.expectedCredentialRevision || policy.revision != target.expectedPolicyRevision ||
            configuration.revision != target.expectedConfigurationRevision || before.revision.value >= Long.MAX_VALUE - 1 ||
            before.generation.value >= Long.MAX_VALUE - 1 || before.sessions.any { it.status == SessionStatus.ACTIVE }) return null
        if (readThrottle(ThrottleKey(target.scope, target.actorId, ThrottleDimension.Account)) == null) refuse()
        for (device in readAdmissions(target.scope)) {
            if (readThrottle(ThrottleKey(target.scope, target.actorId, ThrottleDimension.Device(device.deviceId))) == null) refuse()
        }
        val next = (LocalSessions.reactivate(before) as? SessionTransition.Applied)?.state ?: return null
        if (!writeAccount(before.revision, ProtectedLocalAccount(next, account.credentialRevision, account.credential), account.credentialRevision)) refuse()
        return next
    }

    /** Maintenance/local revocation only. Never re-admits or replaces the public device key. */
    suspend fun revokeAdmission(scope: BranchScope, deviceId: DomainId): Boolean {
        val old = readAdmission(scope, deviceId) ?: return false
        if (!old.admitted) return true
        if (old.revision.value == Long.MAX_VALUE) refuse()
        val next = LocalDeviceAdmission(scope, deviceId, old.revision.next(), false,
            old.publicKeyIdentifier, old.publicFingerprint, old.capabilities)
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.Admission(scope, deviceId), next.revision)
        val sealed = sealOwned(binding, validated { ProtectedLocalSecurityCodec.encodeAdmission(next) }, invalidation = LocalMasterRpcSessionInvalidation.Admission(next))
        return wrote(operation { dao.replaceAdmission(scope.storageKey(), deviceId.value, old.revision.value, next.revision.value,
            binding.schemaVersion, sealed.formatVersion, sealed.algorithm, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag()) })
    }

    /** Called only after the explicit trusted re-pair ceremony; never a generic admission upsert. */
    suspend fun readmitAdmission(expectedRevision: Revision, next: LocalDeviceAdmission): Boolean {
        val previous = readAdmission(next.scope, next.deviceId) ?: return conflict()
        if (previous.admitted || !next.admitted || previous.revision != expectedRevision ||
            expectedRevision.value == Long.MAX_VALUE || next.revision.value != expectedRevision.value + 1) return conflict()
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.Admission(next.scope, next.deviceId), next.revision)
        val sealed = sealOwned(binding, validated { ProtectedLocalSecurityCodec.encodeAdmission(next) }, invalidation = LocalMasterRpcSessionInvalidation.Admission(next))
        return wrote(operation { dao.replaceAdmission(next.scope.storageKey(), next.deviceId.value, expectedRevision.value, next.revision.value,
            binding.schemaVersion, sealed.formatVersion, sealed.algorithm, keyReference.keyId.value,
            sealed.copyNonce(), sealed.copyCiphertextAndTag()) })
    }

    /**
     * Inert, immutable persistence primitive, not login or a principal factory. No account,
     * policy, admission or bearer is manufactured/validated here. Duplicate/failed inserts
     * poison the owning transaction even if a caller catches the sanitized exception.
     */
    suspend fun insertIssuance(value: LocalAccessIssuance) {
        val binding = validated {
            ProtectedLocalBinding(ProtectedLocalRecordKey.SessionIssuance(value.scope, value.sessionId), value.revision)
        }
        val plaintext = validated { ProtectedLocalSecurityCodec.encodeIssuance(value) }
        val sealed = sealOwned(binding, plaintext, invalidation = LocalMasterRpcSessionInvalidation.None)
        operation {
            database.localAccessIssuance().insert(ProtectedLocalAccessIssuanceRow(
                value.scope.storageKey(), value.sessionId.value, binding.schemaVersion, sealed.formatVersion,
                sealed.algorithm, binding.revision.value, keyReference.keyId.value,
                sealed.copyNonce(), sealed.copyCiphertextAndTag(),
            ))
        }
        writes++
    }

    /** Four authenticated snapshots, with no credential/verifier object in the projection. */
    internal suspend fun readAuthorizationFacts(principal: LocalEmployeePrincipal): RoomLocalAuthorizationFacts? {
        if (protection is BatchedDeviceProtectedLocalStorage) {
            val records = prepareReads(listOf(
                ProtectedLocalRecordKey.Account(principal.scope, principal.actorId),
                ProtectedLocalRecordKey.EffectivePolicy(principal.scope, principal.actorId),
                ProtectedLocalRecordKey.Admission(principal.scope, principal.deviceId),
                ProtectedLocalRecordKey.SessionIssuance(principal.scope, principal.sessionId),
            )) ?: return null
            val opened = openBatch(records, protection)
            val account = decodeObserved(records[0], opened[0], ProtectedLocalSecurityCodec::decodeAccount)
            val policy = decodeObserved(records[1], opened[1], LocalEffectivePolicyCodec::decodePolicy)
            val admission = decodeObserved(records[2], opened[2], ProtectedLocalSecurityCodec::decodeAdmission)
            val issuance = decodeObserved(records[3], opened[3], ProtectedLocalSecurityCodec::decodeIssuance)
            return authorizationFacts(account, policy, admission, issuance)
        }
        val account = observedRead(ProtectedLocalRecordKey.Account(principal.scope, principal.actorId),
            ProtectedLocalSecurityCodec::decodeAccount) ?: return null
        val policy = observedRead(ProtectedLocalRecordKey.EffectivePolicy(principal.scope, principal.actorId),
            LocalEffectivePolicyCodec::decodePolicy) ?: return null
        val admission = observedRead(ProtectedLocalRecordKey.Admission(principal.scope, principal.deviceId),
            ProtectedLocalSecurityCodec::decodeAdmission) ?: return null
        val issuance = observedRead(ProtectedLocalRecordKey.SessionIssuance(principal.scope, principal.sessionId),
            ProtectedLocalSecurityCodec::decodeIssuance) ?: return null
        return authorizationFacts(account, policy, admission, issuance)
    }

    internal suspend fun readApprovalApprover(scope: BranchScope, actorId: DomainId, deviceId: DomainId): RoomApprovalApproverFacts? {
        if (protection is BatchedDeviceProtectedLocalStorage) {
            val records = prepareReads(listOf(
                ProtectedLocalRecordKey.Account(scope, actorId),
                ProtectedLocalRecordKey.EffectivePolicy(scope, actorId),
                ProtectedLocalRecordKey.Admission(scope, deviceId),
            )) ?: return null
            val opened = openBatch(records, protection)
            val account = decodeObserved(records[0], opened[0], ProtectedLocalSecurityCodec::decodeAccount)
            val policy = decodeObserved(records[1], opened[1], LocalEffectivePolicyCodec::decodePolicy)
            val admission = decodeObserved(records[2], opened[2], ProtectedLocalSecurityCodec::decodeAdmission)
            return RoomApprovalApproverFacts(account.value.state, account.value.credentialRevision, account.value.credential != null,
                policy.value, admission.value, listOf(account.fingerprint, policy.fingerprint, admission.fingerprint))
        }
        val account = observedRead(ProtectedLocalRecordKey.Account(scope, actorId), ProtectedLocalSecurityCodec::decodeAccount) ?: return null
        val policy = observedRead(ProtectedLocalRecordKey.EffectivePolicy(scope, actorId), LocalEffectivePolicyCodec::decodePolicy) ?: return null
        val admission = observedRead(ProtectedLocalRecordKey.Admission(scope, deviceId), ProtectedLocalSecurityCodec::decodeAdmission) ?: return null
        return RoomApprovalApproverFacts(account.value.state, account.value.credentialRevision, account.value.credential != null,
            policy.value, admission.value, listOf(account.fingerprint, policy.fingerprint, admission.fingerprint))
    }

    /** Borrow the settled read mode only while evaluating a before-write decision. */
    internal suspend fun <T> withSettledAuthReads(block: suspend () -> T): T {
        ensureCurrent()
        if (writes != 0 || settledAuthReadMode != SettledAuthReadMode.NONE) refuse()
        settledAuthReadMode = SettledAuthReadMode.GLOBALLY_UNMUTATED
        return try {
            block().also { if (writes != 0) refuse() }
        } finally {
            settledAuthReadMode = SettledAuthReadMode.NONE
        }
    }

    /** Current alone can bind the complete protected read to an unmutated native writer. */
    internal class SettledCurrentAuthenticationCut(
        val transaction: RoomLocalSecurityTransaction,
        val frame: RoomRuntimeHistoryFrame,
        val head: NativeHistoryRecordedHeadV2,
    )

    internal suspend fun settledCurrentAuthenticationCut(): SettledCurrentAuthenticationCut? {
        ensureCurrent()
        val owner = database.runtimeHistoryOwner ?: return null
        if (!owner.operational) return null
        if (writes != 0 || settledAuthReadMode != SettledAuthReadMode.NONE) refuse()
        val frame = owner.frameFor(connection)
        return SettledCurrentAuthenticationCut(this, frame, frame.unmutatedAuthenticationReadCut(this))
    }

    internal suspend fun requireSettledCurrentAuthenticationCut(cut: SettledCurrentAuthenticationCut) {
        val observed = settledCurrentAuthenticationCut() ?: refuse()
        if (cut.transaction !== this || cut.frame !== observed.frame || cut.head != observed.head) refuse()
    }

    /** Authenticate protected reads against the settled root plus this frame's own ordered
     * trigger captures. Permits verified after-write protected reads within this frame. */
    internal suspend fun <T> withCurrentFrameAuthReads(block: suspend () -> T): T {
        ensureCurrent()
        if (settledAuthReadMode != SettledAuthReadMode.NONE) refuse()
        settledAuthReadMode = SettledAuthReadMode.CURRENT_FRAME_BOUND
        return try {
            block()
        } finally {
            settledAuthReadMode = SettledAuthReadMode.NONE
        }
    }

    /** Unmutated read-only local principal verification anchored to the actual native frame. */
    internal suspend fun readVerifiedLocalAccessFacts(scope: BranchScope, sessionId: DomainId): RoomLocalAuthorizationFacts? {
        ensureCurrent()
        if (writes != 0) refuse()
        return readLocalAccessFacts(scope, sessionId, SettledAuthReadMode.GLOBALLY_UNMUTATED)
    }

    /**
     * Locator-first authentication read. Actor/device originate only in authenticated issuance,
     * not an unverified principal or bearer claims. The projection never exposes a password
     * record. As with authorization reads, absence denies and decoder/AEAD errors poison the
     * transaction. Fingerprint order stays account/policy/admission/issuance.
     */
    internal suspend fun readLocalAccessFacts(
        scope: BranchScope,
        sessionId: DomainId,
        authReadMode: SettledAuthReadMode = settledAuthReadMode,
    ): RoomLocalAuthorizationFacts? {
        val issuance = observedRead(ProtectedLocalRecordKey.SessionIssuance(scope, sessionId),
            ProtectedLocalSecurityCodec::decodeIssuance, authReadMode) ?: return null
        val actorId = issuance.value.actorId
        if (protection is BatchedDeviceProtectedLocalStorage) {
            // The authenticated issuance still chooses actor/device; untrusted SQL metadata
            // cannot supply those lookups. This batch belongs only to this current transaction.
            val records = prepareReads(listOf(
                ProtectedLocalRecordKey.Account(scope, actorId),
                ProtectedLocalRecordKey.EffectivePolicy(scope, actorId),
                ProtectedLocalRecordKey.Admission(scope, issuance.value.deviceId),
            ), authReadMode) ?: return null
            val opened = openBatch(records, protection)
            return authorizationFacts(
                decodeObserved(records[0], opened[0], ProtectedLocalSecurityCodec::decodeAccount),
                decodeObserved(records[1], opened[1], LocalEffectivePolicyCodec::decodePolicy),
                decodeObserved(records[2], opened[2], ProtectedLocalSecurityCodec::decodeAdmission), issuance)
        }
        val account = observedRead(ProtectedLocalRecordKey.Account(scope, actorId),
            ProtectedLocalSecurityCodec::decodeAccount, authReadMode) ?: return null
        val policy = observedRead(ProtectedLocalRecordKey.EffectivePolicy(scope, actorId),
            LocalEffectivePolicyCodec::decodePolicy, authReadMode) ?: return null
        val admission = observedRead(ProtectedLocalRecordKey.Admission(scope, issuance.value.deviceId),
            ProtectedLocalSecurityCodec::decodeAdmission, authReadMode) ?: return null
        return authorizationFacts(account, policy, admission, issuance)
    }

    private fun authorizationFacts(account: ObservedLocalRecord<ProtectedLocalAccount>,
        policy: ObservedLocalRecord<ActivatedLocalPolicy>, admission: ObservedLocalRecord<LocalDeviceAdmission>,
        issuance: ObservedLocalRecord<LocalAccessIssuance>): RoomLocalAuthorizationFacts = validated {
        RoomLocalAuthorizationFacts(account.value.state, account.value.credentialRevision,
            account.value.credential != null, policy.value, admission.value, issuance.value,
            listOf(account.fingerprint, policy.fingerprint, admission.fingerprint, issuance.fingerprint))
    }

    internal suspend fun ensureAuthorizationHealthy() {
        // Both qualified-status reads and live-connection checks precede the final clock phase.
        // This is not evidence that the injected provider has actually been qualified.
        protectedOperation { Unit }
        ensureCommittable()
    }

    override suspend fun replaceAccount(expectedRevision: Revision, state: LocalAccountSessionState): Boolean {
        // Snapshot before the first suspension. LocalAccountSessionState exposes List, which
        // is not by itself proof against a caller retaining/casting a mutable backing list.
        val next = validated {
            val sessions = state.sessions.toList()
            LocalAccountSessionState(state.scope, state.actorId, state.enabled, state.revision, state.generation, sessions)
        }
        val current = readProtectedAccount(next.scope, next.actorId) ?: return conflict()
        val previous = current.state
        if (previous.revision != expectedRevision || !validSessionReplacement(previous, next)) return conflict()
        if (next.sessions.size > previous.sessions.size &&
            readSessionArchive(next.scope, next.sessions.last().sessionId) != null) return conflict()
        if (previous.revision.value == Long.MAX_VALUE) {
            // Only exact current terminal state is an idempotent no-op. The schema correctly
            // prohibits UPDATE at MAX; stale or active/history-reset states never get here.
            return true
        }
        return writeAccount(expectedRevision, ProtectedLocalAccount(next, current.credentialRevision, current.credential), current.credentialRevision)
    }

    private suspend fun writeAccount(expectedRevision: Revision, value: ProtectedLocalAccount, previousCredentialRevision: Revision): Boolean {
        val next = value.state
        val binding = ProtectedLocalBinding(ProtectedLocalRecordKey.Account(next.scope, next.actorId), next.revision)
        val plaintext = validated { ProtectedLocalSecurityCodec.encodeAccount(value) }
        val sealed = sealOwned(binding, plaintext, invalidation = LocalMasterRpcSessionInvalidation.Account(value, previousCredentialRevision))
        return wrote(operation {
            dao.replaceAccount(
                next.scope.storageKey(), next.actorId.value, expectedRevision.value, next.revision.value,
                binding.schemaVersion, sealed.formatVersion, sealed.algorithm, keyReference.keyId.value,
                sealed.copyNonce(), sealed.copyCiphertextAndTag(),
            )
        })
    }

    /**
     * Atomically validate, batch-seal (1..4 rows in one native custody bracket), and persist
     * the four records of session issuance/refresh (Account, SessionIssuance, RefreshIssuance,
     * AuthEvent). Preserves every check, invalidation fence, and history image of the individual
     * writes.
     */
    internal suspend fun commitIssuedSession(
        expectedAccountRevision: Revision,
        knownCurrentAccount: ProtectedLocalAccount?,
        nextAccountState: LocalAccountSessionState,
        access: LocalAccessIssuance,
        refresh: LocalRefreshIssuance,
        event: LocalAuthEvent,
    ): Boolean {
        val next = validated {
            val sessions = nextAccountState.sessions.toList()
            LocalAccountSessionState(nextAccountState.scope, nextAccountState.actorId, nextAccountState.enabled,
                nextAccountState.revision, nextAccountState.generation, sessions)
        }
        val current = knownCurrentAccount ?: readProtectedAccount(next.scope, next.actorId) ?: return conflict()
        val previous = current.state
        if (previous.revision != expectedAccountRevision || !validSessionReplacement(previous, next)) return conflict()
        if (next.sessions.size > previous.sessions.size &&
            readSessionArchive(next.scope, next.sessions.last().sessionId) != null) return conflict()
        if (event.kind == com.ukkera.pos.security.LocalAuthEventKind.ACTION_APPROVAL_RETIRED) {
            val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
            frame.requireApprovalRetirementEvent(event)
        }
        if (event.kind == com.ukkera.pos.security.LocalAuthEventKind.SERIAL_PUBLICATION_REQUEST) {
            val frame = database.runtimeHistoryOwner?.frameFor(connection) ?: refuse()
            frame.requireSerialPublicationEvent(event)
        }
        val writeAccountRow = previous.revision.value != Long.MAX_VALUE
        val updatedAccount = if (writeAccountRow) {
            ProtectedLocalAccount(next, current.credentialRevision, current.credential)
        } else null
        val accountBinding = if (writeAccountRow) {
            ProtectedLocalBinding(ProtectedLocalRecordKey.Account(next.scope, next.actorId), next.revision)
        } else null
        val accessBinding = validated {
            ProtectedLocalBinding(ProtectedLocalRecordKey.SessionIssuance(access.scope, access.sessionId), access.revision)
        }
        val refreshBinding = ProtectedLocalBinding(ProtectedLocalRecordKey.RefreshIssuance(refresh.scope, refresh.sessionId), refresh.revision)
        val eventBinding = ProtectedLocalBinding(ProtectedLocalRecordKey.AuthEvent(event.scope, event.eventId), event.revision)
        val pending = buildList(if (writeAccountRow) 4 else 3) {
            if (writeAccountRow) {
                add(PendingOwnedSeal(
                    binding = checkNotNull(accountBinding),
                    plaintext = validated { ProtectedLocalSecurityCodec.encodeAccount(checkNotNull(updatedAccount)) },
                    invalidation = LocalMasterRpcSessionInvalidation.Account(checkNotNull(updatedAccount), current.credentialRevision),
                ))
            }
            add(PendingOwnedSeal(
                binding = accessBinding,
                plaintext = validated { ProtectedLocalSecurityCodec.encodeIssuance(access) },
                invalidation = LocalMasterRpcSessionInvalidation.None,
            ))
            add(PendingOwnedSeal(
                binding = refreshBinding,
                plaintext = validated { LocalAuthenticationCodec.encodeRefresh(refresh) },
                invalidation = LocalMasterRpcSessionInvalidation.None,
            ))
            add(PendingOwnedSeal(
                binding = eventBinding,
                plaintext = validated { LocalAuthenticationCodec.encodeEvent(event) },
                invalidation = LocalMasterRpcSessionInvalidation.None,
                event = event,
            ))
        }
        val sealedRecords = sealBatchOwned(pending)
        var idx = 0
        if (writeAccountRow) {
            val sealedAccount = sealedRecords[idx++]
            val binding = checkNotNull(accountBinding)
            if (!wrote(operation {
                dao.replaceAccount(
                    next.scope.storageKey(), next.actorId.value, expectedAccountRevision.value, next.revision.value,
                    binding.schemaVersion, sealedAccount.formatVersion, sealedAccount.algorithm, keyReference.keyId.value,
                    sealedAccount.copyNonce(), sealedAccount.copyCiphertextAndTag(),
                )
            })) return false
        }
        val sealedAccess = sealedRecords[idx++]
        operation {
            database.localAccessIssuance().insert(ProtectedLocalAccessIssuanceRow(
                access.scope.storageKey(), access.sessionId.value, accessBinding.schemaVersion, sealedAccess.formatVersion,
                sealedAccess.algorithm, accessBinding.revision.value, keyReference.keyId.value,
                sealedAccess.copyNonce(), sealedAccess.copyCiphertextAndTag(),
            ))
        }
        writes++
        val sealedRefresh = sealedRecords[idx++]
        operation {
            database.localAuthentication().insertRefresh(ProtectedLocalRefreshIssuanceRow(
                refresh.scope.storageKey(), refresh.sessionId.value, refreshBinding.schemaVersion, sealedRefresh.formatVersion,
                sealedRefresh.algorithm, 0, keyReference.keyId.value,
                sealedRefresh.copyNonce(), sealedRefresh.copyCiphertextAndTag(),
            ))
        }
        writes++
        val sealedEvent = sealedRecords[idx]
        operation {
            database.localAuthentication().insertEvent(ProtectedLocalAuthEventRow(
                event.scope.storageKey(), event.eventId.value, eventBinding.schemaVersion, sealedEvent.formatVersion,
                sealedEvent.algorithm, 0, keyReference.keyId.value,
                sealedEvent.copyNonce(), sealedEvent.copyCiphertextAndTag(),
            ))
        }
        writes++
        return true
    }

    suspend fun replaceThrottle(
        expectedRevision: Revision,
        state: PersistentThrottleState,
        knownCurrent: PersistentThrottleState? = null,
    ): Boolean {
        // The existing throttle payload consists solely of immutable scalar/value objects.
        val current = if (knownCurrent != null && knownCurrent.key == state.key) knownCurrent
            else readThrottle(state.key) ?: return conflict()
        if (current.revision != expectedRevision || expectedRevision.value == Long.MAX_VALUE ||
            state.revision.value != expectedRevision.value + 1
        ) return conflict()
        val key = ProtectedLocalRecordKey.Throttle(state.key)
        val binding = ProtectedLocalBinding(key, state.revision)
        val plaintext = validated { ProtectedLocalSecurityCodec.encodeThrottle(state) }
        val sealed = sealOwned(binding, plaintext, invalidation = LocalMasterRpcSessionInvalidation.None)
        return wrote(operation {
            dao.replaceThrottle(
                state.key.scope.storageKey(), state.key.actorId.value, key.dimensionKey,
                expectedRevision.value, state.revision.value, binding.schemaVersion,
                sealed.formatVersion, sealed.algorithm, keyReference.keyId.value,
                sealed.copyNonce(), sealed.copyCiphertextAndTag(),
            )
        })
    }

    private suspend fun <T> read(
        key: ProtectedLocalRecordKey,
        decode: (ProtectedLocalBinding, ByteArray) -> T,
        authReadMode: SettledAuthReadMode = settledAuthReadMode,
    ): T? {
        val record = prepareRead(key, authReadMode) ?: return null
        val opened = when (val result = protectedOperation {
            protection.open(keyReference, record.expected, record.sealed)
        }) {
            is LocalOpenResult.Opened -> result
            is LocalOpenResult.Unavailable -> refuse()
        }
        return decodeRead(record, opened, decode)
    }

    private class PreparedLocalRead(val expected: ProtectedLocalBinding, val sealed: SealedLocalRecord,
        val ciphertextByteCount: Long, val loginKey: String?)

    private suspend fun prepareRead(
        key: ProtectedLocalRecordKey,
        authReadMode: SettledAuthReadMode = settledAuthReadMode,
    ): PreparedLocalRead? {
        val candidate = prepareReadCandidate(key)
        verifySettledAuthRead(key, candidate?.second, authReadMode)
        return candidate?.first
    }

    private suspend fun prepareReadCandidate(key: ProtectedLocalRecordKey): Pair<PreparedLocalRead, LocalEnvelope>? {
        val metadata = operation { metadata(key) } ?: return null
        val maximumCiphertext = key.table.maximumPlaintextBytes.toLong() + ProtectedLocalStorageFormat.TAG_BYTES
        if (!metadata.storageValid || metadata.revision < 0 ||
            metadata.ciphertextByteCount !in (ProtectedLocalStorageFormat.TAG_BYTES + 1L)..maximumCiphertext
        ) refuse()
        // The expected key comes from the requested lookup, revision from independently checked
        // integer metadata. No ciphertext or unbounded clear string has been fetched yet.
        val expected = validated { ProtectedLocalBinding(key, Revision(metadata.revision)) }
        val envelope = operation { envelope(key) } ?: refuse()
        val sealed = validated { envelope.checked(expected, metadata, keyReference) }
        return PreparedLocalRead(expected, sealed, metadata.ciphertextByteCount, envelope.loginKey) to envelope
    }

    private suspend fun verifySettledAuthRead(
        key: ProtectedLocalRecordKey,
        envelope: LocalEnvelope?,
        authReadMode: SettledAuthReadMode,
    ) {
        val mode = rootedReadMode(authReadMode)
        if (mode == SettledAuthReadMode.NONE) return
        if (mode == SettledAuthReadMode.UNMUTATED_AUTH_TABLES && !isBorrowedAuthorizationKey(key)) return
        val owner = database.runtimeHistoryOwner ?: return
        ensureCurrent()
        if (mode != SettledAuthReadMode.CURRENT_FRAME_BOUND && writes != 0) refuse()
        try {
            val frame = owner.frameFor(connection)
            if (mode == SettledAuthReadMode.CURRENT_FRAME_BOUND) {
                frame.verifyCurrentFrameProtectedAuthRow(key = key, expected = envelope)
            } else {
                frame.verifySettledProtectedAuthRow(
                    key = key,
                    expected = envelope,
                    requireGloballyUnmutated = mode == SettledAuthReadMode.GLOBALLY_UNMUTATED,
                )
            }
        } catch (cancelled: CancellationException) {
            failed = true
            throw cancelled
        } catch (_: Exception) {
            try { owner.frameFor(connection).recordStorageIntegrityViolation() } catch (_: Throwable) {}
            refuse()
        }
        ensureCurrent()
    }

    private fun rootedReadMode(explicitMode: SettledAuthReadMode): SettledAuthReadMode {
        if (explicitMode != SettledAuthReadMode.NONE) return explicitMode
        val native = database.runtimeHistoryOwner?.originalRecord?.record ?: return explicitMode
        // The original first-install transaction still owns its seed-specific image proof.
        return if (native.parent != null && native.issuerAcknowledgement != null)
            SettledAuthReadMode.CURRENT_FRAME_BOUND else explicitMode
    }

    private fun isBorrowedAuthorizationKey(key: ProtectedLocalRecordKey): Boolean =
        key is ProtectedLocalRecordKey.Account || key is ProtectedLocalRecordKey.EffectivePolicy ||
            key is ProtectedLocalRecordKey.Admission || key is ProtectedLocalRecordKey.SessionIssuance

    private suspend fun prepareReads(
        keys: List<ProtectedLocalRecordKey>,
        authReadMode: SettledAuthReadMode = settledAuthReadMode,
    ): List<PreparedLocalRead>? {
        val owner = database.runtimeHistoryOwner
        val mode = rootedReadMode(authReadMode)
        val globallyUnmutated = mode == SettledAuthReadMode.GLOBALLY_UNMUTATED
        val borrowedAuthorization = mode == SettledAuthReadMode.UNMUTATED_AUTH_TABLES &&
            keys.all(::isBorrowedAuthorizationKey)
        if (owner == null || keys.size !in 2..4 || (!globallyUnmutated && !borrowedAuthorization)) {
            val records = mutableListOf<PreparedLocalRead>()
            for (key in keys) records += prepareRead(key, authReadMode) ?: return null
            return records
        }

        ensureCurrent()
        if (writes != 0) refuse()
        val records = ArrayList<PreparedLocalRead>(keys.size)
        val selected = ArrayList<Pair<ProtectedLocalRecordKey, LocalEnvelope?>>(keys.size)
        for (key in keys) {
            val candidate = prepareReadCandidate(key)
            selected += key to candidate?.second
            if (candidate == null) break
            records += candidate.first
        }
        try {
            owner.frameFor(connection).verifySettledProtectedAuthRows(selected, globallyUnmutated)
        } catch (cancelled: CancellationException) {
            failed = true
            throw cancelled
        } catch (_: Exception) {
            try { owner.frameFor(connection).recordStorageIntegrityViolation() } catch (_: Throwable) {}
            refuse()
        }
        ensureCurrent()
        return records.takeIf { it.size == keys.size }
    }

    private suspend fun openBatch(records: List<PreparedLocalRead>,
        provider: BatchedDeviceProtectedLocalStorage): List<LocalOpenResult.Opened> {
        val opened = when (val result = protectedOperation {
            provider.openBatch(keyReference, records.map { ProtectedLocalOpenSelection(it.expected, it.sealed) })
        }) {
            is LocalBatchOpenResult.Opened -> result.records
            is LocalBatchOpenResult.Unavailable -> refuse()
        }
        validated { check(opened.size == records.size) }
        return opened
    }

    private fun <T> decodeRead(record: PreparedLocalRead, opened: LocalOpenResult.Opened,
        decode: (ProtectedLocalBinding, ByteArray) -> T): T {
        val expected = record.expected
        val plaintext = validated {
            expected.requirePlaintextSize(opened.size)
            check(opened.size.toLong() + ProtectedLocalStorageFormat.TAG_BYTES == record.ciphertextByteCount)
            opened.copyPlaintext()
        }
        return try {
            validated {
                decode(expected, plaintext).also { value ->
                    if (value is LocalAuthConfiguration && value.loginKey != record.loginKey) refuse()
                }
            }
        } finally {
            // Best effort for this owned buffer; no assertion of complete runtime erasure.
            plaintext.fill(0)
        }
    }

    private fun <T> decodeObserved(record: PreparedLocalRead, opened: LocalOpenResult.Opened,
        decode: (ProtectedLocalBinding, ByteArray) -> T): ObservedLocalRecord<T> = decodeRead(record, opened) { binding, plaintext ->
        ObservedLocalRecord(decode(binding, plaintext), sha256(plaintext))
    }

    private suspend fun <T> observedRead(
        key: ProtectedLocalRecordKey,
        decode: (ProtectedLocalBinding, ByteArray) -> T,
        authReadMode: SettledAuthReadMode = settledAuthReadMode,
    ): ObservedLocalRecord<T>? = read(key, { binding, plaintext ->
        // read() already authenticates and strictly decodes before its owned bytes are cleared.
        // Hash the complete canonical payload, not a lossy selection of public status fields.
        ObservedLocalRecord(decode(binding, plaintext), sha256(plaintext))
    }, authReadMode)

    private class PendingOwnedSeal(
        val binding: ProtectedLocalBinding,
        val plaintext: ByteArray,
        val invalidation: LocalMasterRpcSessionInvalidation,
        val event: LocalAuthEvent? = null,
        val approval: ProtectedLocalActionApproval? = null,
    )

    private fun validateSealPreflight(item: PendingOwnedSeal) {
        validated { item.binding.requirePlaintextSize(item.plaintext.size) }
        physicalRegistry?.denyProtectedWrite(item.binding.key, item.event, item.approval)
        when (val invalidation = item.invalidation) {
            is LocalMasterRpcSessionInvalidation.Account -> {
                val key = item.binding.key as? ProtectedLocalRecordKey.Account ?: refuse()
                if (key.scope != invalidation.scope || key.actorId != invalidation.actorId) refuse()
            }
            is LocalMasterRpcSessionInvalidation.Admission -> {
                val key = item.binding.key as? ProtectedLocalRecordKey.Admission ?: refuse()
                if (key.scope != invalidation.scope || key.deviceId != invalidation.deviceId) refuse()
            }
            is LocalMasterRpcSessionInvalidation.Policy -> {
                val key = item.binding.key as? ProtectedLocalRecordKey.EffectivePolicy ?: refuse()
                if (key.scope != invalidation.scope || key.actorId != invalidation.actorId) refuse()
            }
            LocalMasterRpcSessionInvalidation.None -> when (item.binding.key) {
                is ProtectedLocalRecordKey.Account, is ProtectedLocalRecordKey.Admission,
                is ProtectedLocalRecordKey.EffectivePolicy -> refuse()
                is ProtectedLocalRecordKey.Throttle,
                is ProtectedLocalRecordKey.SessionIssuance, is ProtectedLocalRecordKey.AuthConfiguration,
                is ProtectedLocalRecordKey.RefreshIssuance, is ProtectedLocalRecordKey.AuthEvent,
                is ProtectedLocalRecordKey.SessionArchive, is ProtectedLocalRecordKey.ActionApproval -> Unit
            }
            LocalMasterRpcSessionInvalidation.All -> refuse()
        }
    }

    private suspend fun sealBatchOwned(items: List<PendingOwnedSeal>): List<SealedLocalRecord> {
        val batchProtection = protection as? BatchedDeviceProtectedLocalStorage
        if (batchProtection == null || items.size !in 2..4) {
            val output = ArrayList<SealedLocalRecord>(items.size)
            try {
                for (item in items) {
                    output += sealOwned(item.binding, item.plaintext, item.invalidation, item.event, item.approval)
                }
                return output
            } finally {
                items.forEach { it.plaintext.fill(0) }
            }
        }
        val selections = ArrayList<ProtectedLocalSealSelection>(items.size)
        return try {
            for (item in items) {
                validateSealPreflight(item)
                fenceRpcSessionsBeforeWrite(item.invalidation)
                selections += ProtectedLocalSealSelection(item.binding, item.plaintext)
            }
            val sealedList = when (val result = protectedOperation { batchProtection.sealBatch(keyReference, selections) }) {
                is LocalBatchSealResult.Sealed -> result.records
                is LocalBatchSealResult.Unavailable -> refuse()
            }
            validated {
                check(sealedList.size == items.size)
                val frame = database.runtimeHistoryOwner?.frameFor(connection)
                for (index in items.indices) {
                    val item = items[index]
                    val sealed = sealedList[index]
                    check(sealed.binding == item.binding && sealed.keyReference == keyReference)
                    check(sealed.formatVersion == ProtectedLocalStorageFormat.FORMAT_VERSION)
                    check(sealed.algorithm == ProtectedLocalStorageFormat.ALGORITHM)
                    check(sealed.copyNonce().size == ProtectedLocalStorageFormat.NONCE_BYTES)
                    check(sealed.ciphertextAndTagSize == item.plaintext.size + ProtectedLocalStorageFormat.TAG_BYTES)
                    frame?.captureProtectedImage(item.binding, item.plaintext)
                }
                sealedList
            }
        } finally {
            selections.forEach { it.clear() }
            items.forEach { it.plaintext.fill(0) }
        }
    }

    private suspend fun sealOwned(binding: ProtectedLocalBinding, plaintext: ByteArray,
        invalidation: LocalMasterRpcSessionInvalidation,
        event: LocalAuthEvent? = null, approval: ProtectedLocalActionApproval? = null): SealedLocalRecord {
        // Keep the canonical snapshot independent of a provider retaining/modifying its input.
        val providerInput = plaintext.copyOf()
        return try {
            validated { binding.requirePlaintextSize(plaintext.size) }
            // Irreversible same-atom denial BEFORE any actual protected provider/SQL mutation.
            // Event/approval keys alone lack their targets: pass the actual typed record from
            // their sole insert/consume sites; missing/mismatched coverage denies the scope.
            physicalRegistry?.denyProtectedWrite(binding.key, event, approval)
            when (invalidation) {
                is LocalMasterRpcSessionInvalidation.Account -> {
                    val key = binding.key as? ProtectedLocalRecordKey.Account ?: refuse()
                    if (key.scope != invalidation.scope || key.actorId != invalidation.actorId) refuse()
                }
                is LocalMasterRpcSessionInvalidation.Admission -> {
                    val key = binding.key as? ProtectedLocalRecordKey.Admission ?: refuse()
                    if (key.scope != invalidation.scope || key.deviceId != invalidation.deviceId) refuse()
                }
                is LocalMasterRpcSessionInvalidation.Policy -> {
                    val key = binding.key as? ProtectedLocalRecordKey.EffectivePolicy ?: refuse()
                    if (key.scope != invalidation.scope || key.actorId != invalidation.actorId) refuse()
                }
                LocalMasterRpcSessionInvalidation.None -> when (binding.key) {
                    is ProtectedLocalRecordKey.Account, is ProtectedLocalRecordKey.Admission,
                    is ProtectedLocalRecordKey.EffectivePolicy -> refuse()
                    is ProtectedLocalRecordKey.Throttle,
                    is ProtectedLocalRecordKey.SessionIssuance, is ProtectedLocalRecordKey.AuthConfiguration,
                    is ProtectedLocalRecordKey.RefreshIssuance, is ProtectedLocalRecordKey.AuthEvent,
                    is ProtectedLocalRecordKey.SessionArchive, is ProtectedLocalRecordKey.ActionApproval -> Unit
                }
                LocalMasterRpcSessionInvalidation.All -> refuse()
            }
            fenceRpcSessionsBeforeWrite(invalidation)
            val sealed = when (val result = protectedOperation { protection.seal(keyReference, binding, providerInput) }) {
                is LocalSealResult.Sealed -> result.record
                is LocalSealResult.Unavailable -> refuse()
            }
            validated {
                check(sealed.binding == binding && sealed.keyReference == keyReference)
                check(sealed.formatVersion == ProtectedLocalStorageFormat.FORMAT_VERSION)
                check(sealed.algorithm == ProtectedLocalStorageFormat.ALGORITHM)
                check(sealed.copyNonce().size == ProtectedLocalStorageFormat.NONCE_BYTES)
                check(sealed.ciphertextAndTagSize == plaintext.size + ProtectedLocalStorageFormat.TAG_BYTES)
                database.runtimeHistoryOwner?.frameFor(connection)?.captureProtectedImage(binding, plaintext)
                sealed
            }
        } finally {
            plaintext.fill(0)
            providerInput.fill(0)
        }
    }

    private suspend fun fenceRpcSessionsBeforeWrite(invalidation: LocalMasterRpcSessionInvalidation) {
        ensureCurrent()
        try {
            val fence = rpcSessionFence
            // The separate original pairing census is read-only. A transaction lacking this
            // owner's concrete fence cannot silently become another protected mutation lane.
            if (fence == null) {
                if (database.runtimeHistoryOwner != null) refuse()
            } else fence.beforeProtectedWrite(invalidation)
            ensureCurrent()
            // Principal-verification reads share this same outer writer/native loan through
            // settlement; no fresh session can publish pre-write facts between paired writes.
        } catch (cancelled: CancellationException) {
            failed = true
            throw cancelled
        } catch (_: Exception) {
            refuse()
        } catch (failure: Throwable) {
            failed = true
            throw failure
        }
    }

    private suspend fun <T> operation(block: suspend () -> T): T {
        ensureCurrent()
        val result = try {
            block()
        } catch (cancelled: CancellationException) {
            failed = true
            throw cancelled
        } catch (failure: Exception) {
            if (isStorageIntegrityFailure(failure)) {
                try { database.runtimeHistoryOwner?.frameFor(connection)?.recordStorageIntegrityViolation() } catch (_: Throwable) {}
            }
            // Retain the original static SQL failure location before uncertainty normalization.
            // No diagnostic failure, message, bound value or SQL text may escape this boundary.
            try {
                val owner = database.runtimeHistoryOwner
                if (owner != null && owner.originalRecord.record.parent == null) {
                    reportOriginalInstallationBodyFailure(failure)
                }
            } catch (_: Throwable) { /* Observational only. */ }
            uncertain()
        }
        ensureCurrent()
        return result
    }

    private suspend fun <T> protectedOperation(block: suspend () -> T): T {
        ensureCurrent()
        val result = try {
            check(protection.protectionStatus == KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT)
            val value = block()
            check(protection.protectionStatus == KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT)
            value
        } catch (cancelled: CancellationException) {
            failed = true
            throw cancelled
        } catch (_: Exception) {
            // A missing/unavailable key provider is NOT a SQL writer/cleanup failure. The
            // enclosing transaction still must return a proven rollback before this is benign.
            refuse()
        }
        ensureCurrent()
        return result
    }

    private fun <T> validated(block: () -> T): T = try {
        check(active && !failed)
        block()
    } catch (cancelled: CancellationException) {
        failed = true
        throw cancelled
    } catch (_: Exception) {
        refuse()
    }

    private fun conflict(): Boolean {
        conflicted = true
        return false
    }

    private fun wrote(count: Int): Boolean {
        if (count == 0) return conflict()
        if (count != 1) refuse()
        writes++
        return true
    }

    private suspend fun metadata(key: ProtectedLocalRecordKey): LocalSecurityMetadata? {
        val scope = key.scope.storageKey()
        val id = key.recordId.value
        return when (key) {
            is ProtectedLocalRecordKey.Account -> dao.accountMetadata(scope, id)
            is ProtectedLocalRecordKey.EffectivePolicy -> dao.policyMetadata(scope, id)
            is ProtectedLocalRecordKey.Admission -> dao.admissionMetadata(scope, id)
            is ProtectedLocalRecordKey.Throttle -> dao.throttleMetadata(scope, id, key.dimensionKey)
            is ProtectedLocalRecordKey.SessionIssuance -> database.localAccessIssuance().metadata(scope, id)
            is ProtectedLocalRecordKey.AuthConfiguration -> database.localAuthentication().configurationMetadata(scope, id)
            is ProtectedLocalRecordKey.RefreshIssuance -> database.localAuthentication().refreshMetadata(scope, id)
            is ProtectedLocalRecordKey.AuthEvent -> database.localAuthentication().eventMetadata(scope, id)
            is ProtectedLocalRecordKey.SessionArchive -> database.localAuthentication().archiveMetadata(scope, id)
            is ProtectedLocalRecordKey.ActionApproval -> database.localActionApprovals().metadata(scope, id)
        }
    }

    private suspend fun envelope(key: ProtectedLocalRecordKey): LocalEnvelope? {
        val scope = key.scope.storageKey()
        val id = key.recordId.value
        return when (key) {
            is ProtectedLocalRecordKey.Account -> dao.account(scope, id)?.let {
                LocalEnvelope(it.scope, it.actorId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.EffectivePolicy -> dao.policy(scope, id)?.let {
                LocalEnvelope(it.scope, it.actorId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.Admission -> dao.admission(scope, id)?.let {
                LocalEnvelope(it.scope, it.deviceId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.Throttle -> dao.throttle(scope, id, key.dimensionKey)?.let {
                LocalEnvelope(it.scope, it.actorId, it.dimensionKey, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.SessionIssuance -> database.localAccessIssuance().read(scope, id)?.let {
                LocalEnvelope(it.scope, it.sessionId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.AuthConfiguration -> database.localAuthentication().configuration(scope, id)?.let {
                LocalEnvelope(it.scope, it.actorId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag, it.loginKey)
            }
            is ProtectedLocalRecordKey.RefreshIssuance -> database.localAuthentication().refresh(scope, id)?.let {
                LocalEnvelope(it.scope, it.sessionId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.AuthEvent -> database.localAuthentication().event(scope, id)?.let {
                LocalEnvelope(it.scope, it.eventId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.SessionArchive -> database.localAuthentication().archive(scope, id)?.let {
                LocalEnvelope(it.scope, it.sessionId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
            is ProtectedLocalRecordKey.ActionApproval -> database.localActionApprovals().approval(scope, id)?.let {
                LocalEnvelope(it.scope, it.approvalId, null, it.schemaVersion, it.formatVersion, it.algorithm,
                    it.revision, it.keyId, it.nonce, it.ciphertextAndTag)
            }
        }
    }
}

private class ObservedLocalRecord<T>(val value: T, val fingerprint: PayloadDigest)

internal data class RoomThrottleDependenciesSnapshot(
    val account: ProtectedLocalAccount,
    val policy: ActivatedLocalPolicy,
    val admission: LocalDeviceAdmission,
    val configuration: LocalAuthConfiguration?,
)

internal class LocalEnvelope(
    val scope: String,
    val recordId: String,
    val dimensionKey: String?,
    val schemaVersion: Int,
    val formatVersion: Int,
    val algorithm: String,
    val revision: Long,
    val keyId: String,
    val nonce: ByteArray,
    val ciphertextAndTag: ByteArray,
    val loginKey: String? = null,
) {
    fun checked(
        expected: ProtectedLocalBinding,
        metadata: LocalSecurityMetadata,
        permittedKey: ProtectedStorageKeyReference,
    ): SealedLocalRecord {
        check(scope == expected.key.scope.storageKey() && recordId == expected.key.recordId.value)
        check(dimensionKey == (expected.key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey)
        check(schemaVersion == expected.schemaVersion && formatVersion == ProtectedLocalStorageFormat.FORMAT_VERSION)
        check(algorithm == ProtectedLocalStorageFormat.ALGORITHM && revision == expected.revision.value)
        check(keyId == permittedKey.keyId.value)
        check(nonce.size == ProtectedLocalStorageFormat.NONCE_BYTES)
        check(ciphertextAndTag.size.toLong() == metadata.ciphertextByteCount)
        return SealedLocalRecord(expected, permittedKey, nonce, ciphertextAndTag)
    }
}

private fun validSessionReplacement(previous: LocalAccountSessionState, next: LocalAccountSessionState): Boolean {
    if (previous.scope != next.scope || previous.actorId != next.actorId) return false
    val terminal = previous.revision.value >= Long.MAX_VALUE - 1 || previous.generation.value >= Long.MAX_VALUE - 1
    if (terminal) {
        return next.revision.value == Long.MAX_VALUE && next.generation.value == Long.MAX_VALUE && !next.enabled &&
            next.sessions.size == previous.sessions.size && previous.sessions.zip(next.sessions).all { (before, after) ->
                after == before.copy(status = SessionStatus.REVOKED)
            }
    }
    if (next.revision.value != previous.revision.value + 1 || next.generation.value != previous.generation.value + 1 ||
        (!previous.enabled && next.enabled) || next.sessions.size !in previous.sessions.size..(previous.sessions.size + 1)
    ) return false
    for (index in previous.sessions.indices) {
        val before = previous.sessions[index]
        val after = next.sessions[index]
        // Preserve full ordered history and all original identity/purpose/generation fields.
        if (after != before.copy(status = after.status) ||
            (before.status == SessionStatus.REVOKED && after.status != SessionStatus.REVOKED)
        ) return false
    }
    if (next.sessions.size != previous.sessions.size) {
        val added = next.sessions.last()
        if (!next.enabled || added.status != SessionStatus.ACTIVE || added.generation != next.generation ||
            added.authenticationPurpose == AuthenticationPurpose.SERVICE
        ) return false
    }
    return true
}

/** No provider/parser/SQL/callback details or private data is attached, even as a cause. */
internal fun protectedLocalUnavailable(): Nothing = throw IllegalStateException("Protected local record unavailable")

private class ProtectedCensusLocator(val rowid: Long, val scope: String, val id: String, val dimension: String)
internal fun protectedPhysicalTable(table: ProtectedLocalTable): String = when (table) {
    ProtectedLocalTable.ACCOUNT -> "protected_local_account"
    ProtectedLocalTable.EFFECTIVE_POLICY -> "protected_effective_policy"
    ProtectedLocalTable.ADMISSION -> "protected_device_admission"
    ProtectedLocalTable.THROTTLE -> "protected_login_throttle"
    ProtectedLocalTable.SESSION_ISSUANCE -> "protected_local_access_issuance"
    ProtectedLocalTable.AUTH_CONFIGURATION -> "protected_local_auth_configuration"
    ProtectedLocalTable.REFRESH_ISSUANCE -> "protected_local_refresh_issuance"
    ProtectedLocalTable.AUTH_EVENT -> "protected_local_auth_event"
    ProtectedLocalTable.SESSION_ARCHIVE -> "protected_local_session_archive"
    ProtectedLocalTable.ACTION_APPROVAL -> "protected_local_action_approval"
}
