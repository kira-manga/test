package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Isolated READ bridge on the ACTUAL original Room owner/DAO/native protection key.
 * No second security store/source/authority, admission effect, password session or endpoint.
 * The existing native writer loan still owns outer return, Room task drain and no-child fate;
 * a caught inner failure is not settlement. Only DATA escapes a zero-write transaction. */
internal class RoomSelfOwnedDevicePairings(
    private val owner: RoomRuntimeHistoryOwner,
    private val custody: SelfOwnedNativeHistoryCustody,
    val native: LocalCompanyDevicePairings,
    private val historyProducer: RuntimeHistoryBusinessProducer?,
    private val stockProjection: StockCanonicalProjectionV2?,
) {
    private class QualifiedReadmissionCache(
        val source: NativeDeviceReadmissionHistoryReadV1,
        val digest: PayloadDigest,
    )

    private val actualSecurity = custody.runtimeSecurity
    @kotlin.concurrent.Volatile
    private var qualifiedReadmissionCache: QualifiedReadmissionCache? = null
    init {
        check(owner.database.runtimeHistoryOwner === owner && native.belongsTo(custody) &&
            actualSecurity.storageKey.keyId == owner.originalRecord.record.allocation.coordinates.storageKeyId)
    }

    /** Original owner identity only. Every native action and protected membership read
     * still performs its own current checks; this retains no census, receipt or grant. */
    internal fun belongsTo(actualOwner: RoomRuntimeHistoryOwner, actualCustody: SelfOwnedNativeHistoryCustody): Boolean =
        owner === actualOwner && custody === actualCustody && owner.operational && native.belongsTo(actualCustody)

    suspend fun prepare(requestId: DomainId, target: LocalDevicePairingTargetDescriptor,
        sdkIdentity: LocalDevicePairingSdkIdentityV2? = null):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        currentCoroutineContext().ensureActive()
        check(owner.operational && target.admission.scope == owner.originalScope)
        val master = if (sdkIdentity == null) null else {
            val record = owner.originalRecord.record
            check(record.recordFormat >= SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT)
            checkNotNull(record.masterSdkOriginal)
        }
        val requested = readProtected { transaction, _ ->
            val serviceAdmission = ProtectedLocalSecurityCodec.encodeAdmission(target.admission)
            try {
                val census = qualifyAbsent(transaction, requestId, target, sdkIdentity)
                captureDefinition(requestId, target, serviceAdmission, census, sdkIdentity, master)
            } finally { serviceAdmission.fill(0) }
        }
        qualifyInitialCensusHistoryIfNeeded(requested)
        // Serialize native device-pairing custody with Room business loans so pairing Device #2+
        // while Device #1 is active on the LAN never fails with BUSY (#887).
        return owner.serialPublicationLoan { loan ->
            check(owner.operational && loan.original.record.pending == null)
            native.prepare(requested, loan.original)
        }
    }

    suspend fun proveTarget(action: LocalDevicePairingAction, possession: LocalDevicePairingPossession):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        qualifyRetained(action.requested)
        return owner.serialPublicationLoan { loan ->
            check(owner.operational && loan.original.record.pending == null)
            native.proveTarget(action, possession, loan.original)
        }
    }

    /** Fresh one-action explicit head consent AFTER the full current protected read.
     * Credential/throttle/root work runs only after the actual Room loan has finished. */
    suspend fun approve(action: LocalDevicePairingAction, headLogin: String, secret: CharArray):
        LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        try {
            qualifyRetained(action.requested)
            return owner.serialPublicationLoan { loan ->
                check(owner.operational && loan.original.record.pending == null)
                native.approve(action, headLogin, secret)
            }
        } finally { secret.fill('\u0000') }
    }

    suspend fun retireKnownUnsigned(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> {
        val reviewed = owner.serialPublicationLoan { native.review(id) }
        if (reviewed !is LocalCompanyAuthorityResult.Value) return when (reviewed) {
            is LocalCompanyAuthorityResult.Unavailable -> reviewed
            else -> error("Unreachable original review result")
        }
        check(reviewed.value.requested.request.scope == owner.originalScope)
        // Terminal DATA records only the old original's no-signature fate. Do not require
        // an unchanged historical census/request-absence cut or cancel a current row.
        // A later fresh preparation independently performs its actual current census.
        readProtected { transaction, _ ->
            transaction.ensureAuthorizationHealthy(); transaction.requireAdministrationWriteCount(0)
        }
        return owner.serialPublicationLoan { loan ->
            check(owner.operational && loan.original.record.pending == null)
            native.retireKnownUnsigned(id)
        }
    }

    private suspend fun qualifyRetained(requested: LocalDevicePairingDefinition) {
        currentCoroutineContext().ensureActive()
        check(owner.operational && requested.request.scope == owner.originalScope)
        if (requested.readmission != null) {
            // Re-establish actual complete current-source qualification before target
            // proof and fresh head consent. Native independently recaptures the exact
            // keeper origin/census and checks this cut before/after actual root signing.
            qualifyReadmissionHistorySource(historyProducer, stockProjection)
            return
        }
        readProtected { transaction, _ ->
            val census = qualifyAbsent(transaction, requested.request.requestId, requested.target, requested.sdkIdentity)
            val service = ProtectedLocalSecurityCodec.encodeAdmission(requested.admission)
            val retainedService = requested.copyCanonicalServiceAdmission()
            try {
                if (!service.contentEquals(retainedService)) transaction.refuse()
                val captured = captureDefinition(requested.request.requestId, requested.target, service, census,
                    requested.sdkIdentity, requested.masterSdkOriginal)
                val fresh = captured.copyWireBytes(); val retained = requested.copyWireBytes()
                try { if (!fresh.contentEquals(retained)) transaction.refuse() }
                finally { fresh.fill(0); retained.fill(0) }
            } finally { service.fill(0); retainedService.fill(0) }
        }
        qualifyInitialCensusHistoryIfNeeded(requested)
    }

    private suspend fun qualifyAbsent(transaction: RoomLocalSecurityTransaction, requestId: DomainId,
        target: LocalDevicePairingTargetDescriptor, sdkIdentity: LocalDevicePairingSdkIdentityV2?): List<LocalDeviceAdmission> {
        val scope = owner.originalScope; val admission = target.admission
        if (admission.scope != scope || admission.deviceId == owner.originalAuthority.deviceId ||
            transaction.readAuthEvent(scope, requestId) != null || transaction.readAdmission(scope, admission.deviceId) != null)
            transaction.refuse()
        val census = transaction.readAdmissions(scope).sortedBy { it.deviceId.value }
        val references = setOf(requestId, admission.deviceId, target.keyId) + sdkIdentity?.let {
            setOf(it.originalAcquisitionId, it.originalPreparationId) }.orEmpty()
        if (census.any { it.deviceId in references ||
                it.publicKeyIdentifier == admission.publicKeyIdentifier || it.publicFingerprint == admission.publicFingerprint })
            transaction.refuse()
        transaction.ensureAuthorizationHealthy()
        transaction.requireAdministrationWriteCount(0)
        return census
    }

    /** Preserve the original profile and complete association on every protected recapture.
     * Descriptor DATA does not replace actual target possession or fresh head approval. */
    private fun captureDefinition(requestId: DomainId, target: LocalDevicePairingTargetDescriptor,
        serviceAdmission: ByteArray, census: List<LocalDeviceAdmission>, sdkIdentity: LocalDevicePairingSdkIdentityV2?,
        masterSdkOriginal: LocalMasterSdkOriginal?): LocalDevicePairingDefinition = if (sdkIdentity == null) {
            check(masterSdkOriginal == null)
            LocalDevicePairingDefinition.capture(requestId, target, serviceAdmission, census)
        } else if (masterSdkOriginal == null)
            LocalDevicePairingDefinition.captureSdkBound(requestId, target, serviceAdmission, census, sdkIdentity)
        else LocalDevicePairingDefinition.captureMasterBound(requestId, target, serviceAdmission, census, sdkIdentity, masterSdkOriginal)

    /** Same production transaction/codec boundary, with no store or accepting source creation.
     * Every entrance/finalization/close is joined to the registered original history frame. */
    /** Actual native selection and actual Room codec census must agree on the same loan.
     * This returns DATA after normal outer settlement, not a readmission permit or proof
     * of historical origin/withdrawal. The separate native approval must establish those. */
    internal suspend fun readAdmissionDataForReadmission(): NativeDeviceAdmissionReadV1 = readProtected { transaction, frame ->
        val expected = transaction.readAdmissions(owner.originalScope).sortedBy { it.deviceId.value }
        val actual = custody.readDeviceAdmissionsForReadmission(frame)
        val rows = actual.admissions
        if (rows.size != expected.size) transaction.refuse()
        rows.zip(expected).forEach { (a, b) ->
            val nativeBytes = LocalDeviceAdmissionPlaintextCodecV1.encode(a)
            val roomBytes = ProtectedLocalSecurityCodec.encodeAdmission(b)
            try { if (!nativeBytes.contentEquals(roomBytes)) transaction.refuse() }
            finally { nativeBytes.fill(0); roomBytes.fill(0) }
        }
        transaction.ensureAuthorizationHealthy(); transaction.requireAdministrationWriteCount(0)
        actual
    }

    /** Builds review DATA only, from the actual keeper and same-owner current census.
     * Fresh target/head authority and typed readmission effects are separate stages. */
    internal suspend fun prepareReadmissionData(requestId: DomainId, retiredDeviceId: DomainId,
        sdk: LocalDevicePairingSdkIdentityV2, mode: LocalDeviceReadmissionModeV1):
        LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> {
        val read = readAdmissionDataForReadmission()
        return owner.serialPublicationLoan {
            val selected = native.readReadmissionOriginData(read, retiredDeviceId)
            if (selected !is LocalCompanyAuthorityResult.Value) {
                check(selected is LocalCompanyAuthorityResult.Unavailable)
                return@serialPublicationLoan selected
            }
            val before = read.admissions.singleOrNull { it.deviceId == retiredDeviceId }
                ?: return@serialPublicationLoan LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.CONFLICT)
            try { LocalCompanyAuthorityResult.Value(LocalDeviceReadmissionDefinitionV1.capture(requestId,
                mode, selected.value, before, sdk, read.admissions)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: IllegalArgumentException) { LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.INVALID_INPUT) }
        }
    }

    /** Exhaustive existing native physical traversal AND shared semantic replay on the
     * same current writer. No fake historical view or caller-selected source is used.
     * Only a normally completed zero-write outer loan may return this source cut. */
    internal suspend fun qualifyReadmissionHistorySource(producer: RuntimeHistoryBusinessProducer?,
        stock: StockCanonicalProjectionV2?): OriginalNativeHistorySnapshot =
        qualifyReadmissionHistorySourceWithRead(producer, stock).second

    private suspend fun qualifyReadmissionHistorySourceWithRead(producer: RuntimeHistoryBusinessProducer?,
        stock: StockCanonicalProjectionV2?): Pair<NativeDeviceReadmissionHistoryReadV1, OriginalNativeHistorySnapshot> {
        val existing = qualifiedReadmissionCache
        if (existing != null &&
            owner.operational && owner.originalRecord.record.pending == null &&
            owner.originalRecord.recordDigest == existing.digest
        ) {
            val reobserved = try {
                owner.serialPublicationLoan { loan ->
                    if (!owner.operational || loan.original.record.pending != null ||
                        loan.original.recordDigest != existing.digest
                    ) return@serialPublicationLoan null
                    val original = custody.reobserveDeviceReadmissionHistoryRead(existing.source)
                    if (original.record.pending == null &&
                        original.recordDigest == loan.original.recordDigest &&
                        original.lifetimeId == loan.original.lifetimeId
                    ) original else null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (reobserved != null) return existing.source to reobserved
        }
        qualifiedReadmissionCache = null
        val source = readProtected { transaction, frame ->
            try {
                val actual = custody.readDeviceAdmissionsForReadmission(frame)
                val ordinary = transaction.readAdmissions(owner.originalScope).sortedBy { it.deviceId.value }
                check(actual.admissions.size == ordinary.size)
                actual.admissions.zip(ordinary).forEach { (native, room) ->
                    val a = LocalDeviceAdmissionPlaintextCodecV1.encode(native)
                    val b = ProtectedLocalSecurityCodec.encodeAdmission(room)
                    try { check(a.contentEquals(b)) } finally { a.fill(0); b.fill(0) }
                }
                val read = custody.openDeviceReadmissionHistoryRead(actual)
                var failure: Throwable? = null
                try {
                    val selected = RuntimeHistoryScanner.scanReadmissionSource(read, producer, stock)
                    check(selected.recordDigest == frame.original.recordDigest && selected.holds.isEmpty())
                    transaction.ensureAuthorizationHealthy(); transaction.requireAdministrationWriteCount(0)
                    read
                } catch (caught: Throwable) {
                    failure = caught
                    throw caught
                } finally {
                    try { withContext(NonCancellable) { read.session.closeOriginalRead() } }
                    catch (cleanup: Throwable) {
                        if (failure == null) throw cleanup
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                }
            } catch (failure: Throwable) {
                try { reportRuntimeHistoryLoanFailure(failure) } catch (_: Throwable) { }
                throw failure
            }
        }
        val original = owner.serialPublicationLoan { loan ->
            val observed = custody.reobserveDeviceReadmissionHistoryRead(source)
            check(owner.operational && observed.record.pending == null &&
                observed.recordDigest == loan.original.recordDigest && observed.lifetimeId == loan.original.lifetimeId)
            qualifiedReadmissionCache = QualifiedReadmissionCache(source, observed.recordDigest)
            observed
        }
        return source to original
    }

    internal suspend fun prepareReadmission(requested: LocalDeviceReadmissionDefinitionV1):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> {
        check(owner.operational && requested.request.scope == owner.originalScope)
        val (source, _) = qualifyReadmissionHistorySourceWithRead(historyProducer, stockProjection)
        return owner.serialPublicationLoan { loan ->
            native.prepareReadmission(LocalDevicePairingDefinition.captureReadmission(requested), source, loan.original)
        }
    }

    /** Re-run the installed whole producer on the actual current owner immediately
     * before consumption; a previous approval or source DATA is not a cached grant. */
    internal suspend fun qualifyReadmissionForConsumption(requested: LocalDevicePairingDefinition) {
        check(owner.operational && requested.readmission != null && requested.request.scope == owner.originalScope)
        qualifyReadmissionHistorySource(historyProducer, stockProjection)
    }

    /** Initial admission after another device changed needs the same whole native
     * history source; current rows or the approval's census alone cannot supply it. */
    internal suspend fun qualifyInitialCensusHistoryIfNeeded(requested: LocalDevicePairingDefinition) {
        check(owner.operational && requested.readmission == null && requested.request.scope == owner.originalScope)
        if (requested.retainedAdmissions.any { it.revision.value != 0L || !it.admitted })
            qualifyReadmissionHistorySource(historyProducer, stockProjection)
    }

    private suspend fun <T> readProtected(block: suspend (RoomLocalSecurityTransaction, SelfOwnedNativeRoomFrame) -> T): T {
        currentCoroutineContext().ensureActive()
        check(owner.operational && owner.database.runtimeHistoryOwner === owner && native.belongsTo(custody))
        val database = owner.database
        val value = localSecurityWriter(database) { connection ->
            requireDurableWriter(connection)
            currentCoroutineContext().ensureActive()
            try { connection.withTransaction<RoomLocalSecurityOutcome<T>>(Transactor.SQLiteTransactionType.IMMEDIATE) {
                val history = owner.frameFor(connection)
                history.enterTransaction(currentCoroutineContext())
                val transaction = RoomLocalSecurityTransaction(database, connection, database.localSecurity(),
                    actualSecurity.protection, actualSecurity.storageKey)
                history.bindSecurity(transaction)
                try {
                    val result = localSecurityBody {
                        transaction.ensureCurrent(); transaction.requireAdministrationWriteCount(0)
                        val captured = block(transaction, history.native)
                        transaction.requireAdministrationWriteCount(0)
                        transaction.finishNormalReturn()
                        captured
                    }
                    if (result !is RoomLocalSecurityOutcome.Value) rollback(result)
                    result
                } finally { transaction.close() }
            } } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { localStorageUncertain() }
        }
        currentCoroutineContext().ensureActive()
        check(owner.operational && owner.originalRecord.record.pending == null)
        return value.valueOrThrow()
    }
}
