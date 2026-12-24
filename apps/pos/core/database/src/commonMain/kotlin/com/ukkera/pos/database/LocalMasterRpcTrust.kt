package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerIdentity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Original native admission and its separately associated SDK identity, published only after
 * the same Master's complete protected census and native receipt have settled. Native key
 * descriptors are preserved unchanged; the SDK fingerprint describes a different key.
 * This is not transport evidence, employee authority or a protected-operation permit.
 */
public class LocalMasterRpcPeerAssociation internal constructor(
    public val admission: LocalDeviceAdmission,
    public val sdkIdentity: LocalDevicePairingSdkIdentityV2,
    private val ownerRef: LocalMasterRpcRuntimeOwner,
    private val currentCheck: () -> Boolean,
    private val belongsCheck: (LocalMasterRpcRuntimeOwner) -> Boolean,
) {
    internal constructor(
        admission: LocalDeviceAdmission,
        sdkIdentity: LocalDevicePairingSdkIdentityV2,
        owner: RoomRuntimeHistoryOwner,
        native: LocalCompanyDevicePairings,
        originalReceipt: LocalDeviceAdmissionReceiptPermit,
    ) : this(
        admission = admission,
        sdkIdentity = sdkIdentity,
        ownerRef = owner,
        currentCheck = { owner.operational && native.belongsTo(owner.originalCustody) && originalReceipt.isCurrent() },
        belongsCheck = { original -> owner === original && native.belongsTo(owner.originalCustody) },
    )

    /** Exact original owner/receipt lifetime only; current grants still require the Master. */
    public fun isCurrent(): Boolean = currentCheck()

    internal fun belongsTo(original: LocalMasterRpcRuntimeOwner): Boolean = belongsCheck(original)

    override fun toString(): String = "LocalMasterRpcPeerAssociation([REDACTED])"
}

/**
 * Host-client transport pins from this exact Master's protected, settled admission state.
 * There is no public constructor, supplied census, approval callback or separate trust database.
 * This is not employee authorization, a SelectedHosts store or proof of a live connection.
 */
public class LocalMasterRpcTrust internal constructor(private val controller: LocalMasterRpcTrustController) {
    /** Wake-up hints from this original database. No membership or authority is conveyed. */
    public val hostClientInvalidations: Flow<Unit> get() = controller.hostClientInvalidations

    public suspend fun loadCurrentHostClients(exactAppId: AppId): Set<PeerFingerprint> =
        controller.readCurrent(exactAppId, expected = null)

    /** Only an idempotent assertion of the already durably authorized complete set.
     * Transport APIs cannot add, withdraw or readmit a POS device by replacing this set. */
    public suspend fun assertCurrentHostClients(exactAppId: AppId, fingerprints: Set<PeerFingerprint>) {
        val expected = fingerprints.toSet()
        val current = controller.readCurrent(exactAppId, expected = null)
        if (current != expected) throw LocalMasterRpcTrustSetChanged()
    }

    /**
     * Read one original association using the exact canonical branch AppId and SDK peer/key.
     * Missing or withdrawn membership returns null only after complete settled verification.
     * The supplied descriptor is a selector, never proof of a callback or physical lifetime.
     */
    public suspend fun readPeerAssociation(exactAppId: AppId, peer: PeerIdentity): LocalMasterRpcPeerAssociation? =
        controller.readPeerAssociation(exactAppId, peer)

    override fun toString(): String = "LocalMasterRpcTrust([REDACTED])"
}

/** Native composition must retain the actual read worker through settlement, independently
 * of an SDK caller abandoning its wait. Membership is decided by the same Room reader. */
internal interface LocalMasterRpcTrustController {
    val hostClientInvalidations: Flow<Unit> get() = emptyFlow()
    suspend fun readCurrent(exactAppId: AppId, expected: Set<PeerFingerprint>?): Set<PeerFingerprint>
    suspend fun readPeerAssociation(exactAppId: AppId, peer: PeerIdentity): LocalMasterRpcPeerAssociation?
}

/** Shared membership rules on the sole protected writer; only its retained native service
 * worker calls this reader. It is never exported directly to an SDK caller. */
internal class RoomLocalMasterRpcTrust(
    private val owner: RoomRuntimeHistoryOwner,
    private val store: RoomLocalSecurityStore,
    private val source: RoomCurrentLocalAuthorizationSource,
    private val native: LocalCompanyDevicePairings,
) {
    init {
        check(store.database === owner.database && source.belongsTo(store) && native.belongsTo(owner.originalCustody))
    }

    internal suspend fun readCurrent(exactAppId: AppId, expected: Set<PeerFingerprint>?): Set<PeerFingerprint> =
        readSettled(exactAppId, expected, peer = null).first

    internal suspend fun readPeerAssociation(exactAppId: AppId, peer: PeerIdentity): LocalMasterRpcPeerAssociation? {
        val receipt = readSettled(exactAppId, expected = null, peer = peer).second ?: return null
        currentCoroutineContext().ensureActive()
        check(owner.operational && native.belongsTo(owner.originalCustody) && receipt.isCurrent())
        val requested = receipt.requested
        return LocalMasterRpcPeerAssociation(requested.admission, checkNotNull(requested.sdkIdentity), owner, native, receipt)
    }

    private class NativeTrustReadBusy : Throwable()

    private suspend fun readSettled(exactAppId: AppId, expected: Set<PeerFingerprint>?, peer: PeerIdentity?):
        Pair<Set<PeerFingerprint>, LocalDeviceAdmissionReceiptPermit?> {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            LocalDevicePairingProfileV2.validateAcquisitionText(exactAppId.value)
            check(owner.operational && native.belongsTo(owner.originalCustody))
            try {
                return owner.serialPublicationLoan { loan ->
                    val before = loan.original
                    check(before.record.pending == null)
                    val masterOriginal = checkNotNull(before.record.masterSdkOriginal)
                    check(masterOriginal.allocation.digest == before.record.allocation.digest &&
                        masterOriginal.appId == owner.compositionProfile.appId(owner.originalScope) &&
                        exactAppId == masterOriginal.appId)
                    val observed = source.observeCurrent(currentCoroutineContext())
                    val retainedReceipts = when (val result = native.readRetainedAdmissionReceipts()) {
                        is LocalCompanyAuthorityResult.Value -> result.value
                        is LocalCompanyAuthorityResult.Unavailable -> {
                            if (result.nativeReason == SelfOwnedInstallationFailureV1.BUSY) throw NativeTrustReadBusy()
                            protectedLocalUnavailable()
                        }
                    }
            val originals = LinkedHashMap<DomainId, LocalDeviceAdmissionReceiptPermit>()
            val actionIds = HashSet<DomainId>()
            for ((reference, receipt) in retainedReceipts) {
                check(actionIds.add(reference.originalActionId))
                // Null is not certified absence. Only a consumed original can contribute a
                // member; the complete protected census below must join every admission.
                if (receipt == null) continue
                check(receipt.isCurrent())
                if (receipt.permitsAbsence) continue
                val requested = receipt.requested
                check(receipt.originalActionId == reference.originalActionId &&
                    requested.request.scope == owner.originalScope && requested.request.action == LocalProvisioningAction.ADMIT_DEVICE &&
                    requested.request.targetId == requested.admission.deviceId && receipt.request == requested.request &&
                    requested.admission.scope == owner.originalScope && requested.admission.admitted &&
                    (requested.readmission != null || requested.admission.revision == Revision(0)) && requested.sdkIdentity != null &&
                    requested.admission.deviceId != owner.originalAuthority.deviceId)
                check(originals.put(reference.originalActionId, receipt) == null)
            }
            val chains = admissionChains(originals)
            val (outcome, actual) = loan.readOnlyWriter { connection ->
                store.transactionAtWriter(connection) { transaction ->
                    transaction.requireAdministrationWriteCount(0)
                    val census = transaction.readAdmissions(owner.originalScope)
                    val byDevice = census.associateBy { it.deviceId }
                    check(byDevice.size == census.size && byDevice.keys == chains.keys + owner.originalAuthority.deviceId)
                    val cohost = checkNotNull(before.record.definition).definition.masterAdmission
                    requireSameAdmission(checkNotNull(byDevice[owner.originalAuthority.deviceId]), cohost)
                    val pins = LinkedHashSet<PeerFingerprint>()
                    var selected: LocalDeviceAdmissionReceiptPermit? = null
                    val allEventIds = chains.values.flatMap { chain -> chain.map { it.requested.request.requestId } }
                    val allEvents = transaction.readAuthEvents(owner.originalScope, allEventIds)
                        ?: protectedLocalUnavailable()
                    var eventOffset = 0
                    for ((device, chain) in chains) {
                        // Keep EVERY original/event in the proof. The latest actual
                        // terminal receipt is selected only after the whole chain agrees.
                        for (originalReceipt in chain) {
                            val requested = originalReceipt.requested
                            val event = allEvents[eventOffset++]
                            val encoded = LocalAuthenticationCodec.encodeEvent(event)
                            try { check(sha256(encoded) == originalReceipt.expectedEventDigest) } finally { encoded.fill(0) }
                            check(event.kind == LocalAuthEventKind.DEVICE_ADMITTED && event.targetId == device &&
                                event.contentDigest == requested.request.contentDigest && event.operatorId == null &&
                                event.sessionId == null && event.accountRevision == null)
                            check(originalReceipt.isCurrent())
                        }
                        val receipt = chain.last()
                        val requested = receipt.requested
                        val current = checkNotNull(byDevice[device])
                        val original = requested.admission
                        // The native producer proved each explicit transition. The
                        // current row must still be exactly its latest admitted value
                        // or that value's one subsequent protected withdrawal.
                        val supported = if (current.admitted) original else LocalDeviceAdmission(original.scope,
                            original.deviceId, original.revision.next(), false, original.publicKeyIdentifier,
                            original.publicFingerprint, original.capabilities)
                        requireSameAdmission(current, supported)
                        val sdk = checkNotNull(requested.sdkIdentity)
                        if (current.admitted && sdk.appId == exactAppId) {
                            check(pins.add(sdk.fingerprint))
                            if (peer != null && sdk.peerId == peer.peerId && sdk.fingerprint == peer.fingerprint) {
                                check(selected == null)
                                selected = receipt
                            }
                        }
                        check(receipt.isCurrent())
                    }
                    if (expected != null) check(expected == pins)
                    transaction.ensureAuthorizationHealthy()
                    transaction.requireAdministrationWriteCount(0)
                    pins.toSet() to selected
                }
            }
            // The value cannot escape before the actual outer driver/native settlement.
            val projection = outcome.valueOrThrow()
            val settled = loan.original
            check(owner.operational && native.belongsTo(owner.originalCustody) && actual.record.pending == null &&
                actual.lifetimeId == settled.lifetimeId && actual.recordDigest == settled.recordDigest &&
                actual.record.masterSdkOriginal?.descriptorDigest == masterOriginal.descriptorDigest &&
                actual.record.parent == before.record.parent && originals.values.all { it.isCurrent() })
            val final = source.observeCurrent(currentCoroutineContext())
            check(final.issuerContextId == observed.issuerContextId && final.moment.bootId == observed.moment.bootId &&
                final.moment.elapsedMillis >= observed.moment.elapsedMillis)
            currentCoroutineContext().ensureActive()
            projection
                }
            } catch (_: NativeTrustReadBusy) {
                if (++attempt >= 200) protectedLocalUnavailable()
                delay(25L)
            }
        }
    }

    /** Receipt eligibility above comes only from this actual native owner: an observed
     * own commit or its complete cold-history join. These DATA comparisons cannot issue
     * a receipt, prove a withdrawal, or replace the protected current census below. */
    private fun admissionChains(originals: Map<DomainId, LocalDeviceAdmissionReceiptPermit>):
        Map<DomainId, List<LocalDeviceAdmissionReceiptPermit>> {
        check(originals.values.map { it.request.requestId }.distinct().size == originals.size)
        for (receipt in originals.values) {
            val requested = receipt.requested
            val input = requested.readmission ?: continue
            check(input.request == requested.request)
            requireSameAdmission(input.admission, requested.admission)
            val previous = checkNotNull(originals[input.previousOriginal.originalActionId])
            val before = previous.requested
            val actual = LocalDeviceReadmissionOriginV1.capture(previous.originalActionId,
                previous.request.requestId, previous.authorityDigest, before.admission,
                checkNotNull(before.sdkIdentity), checkNotNull(before.masterSdkOriginal)).copyWireBytes()
            val expected = input.previousOriginal.copyWireBytes()
            try { check(actual.contentEquals(expected)) } finally { actual.fill(0); expected.fill(0) }
            val visited = HashSet<DomainId>()
            var ancestor: LocalDeviceAdmissionReceiptPermit? = receipt
            while (ancestor != null) {
                check(visited.add(ancestor.originalActionId))
                ancestor = ancestor.requested.readmission?.let {
                    checkNotNull(originals[it.previousOriginal.originalActionId])
                }
            }
        }
        return originals.values.groupBy { it.requested.admission.deviceId }.mapValues { (_, entries) ->
            val chain = entries.sortedBy { it.requested.admission.revision.value }
            check(chain.first().requested.readmission?.mode != LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL &&
                chain.first().requested.admission.revision == Revision(0))
            for ((before, after) in chain.zipWithNext()) {
                val input = checkNotNull(after.requested.readmission)
                check(input.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL &&
                    input.previousOriginal.originalActionId == before.originalActionId &&
                    input.previousOriginal.admission.revision == before.requested.admission.revision &&
                    input.admission.revision == before.requested.admission.revision.next().next())
            }
            chain
        }
    }

    private fun requireSameAdmission(actual: LocalDeviceAdmission, expected: LocalDeviceAdmission) {
        val left = ProtectedLocalSecurityCodec.encodeAdmission(actual)
        val right = ProtectedLocalSecurityCodec.encodeAdmission(expected)
        try { check(left.contentEquals(right)) } finally { left.fill(0); right.fill(0) }
    }

    override fun toString(): String = "RoomLocalMasterRpcTrust([REDACTED])"
}

/** A complete settled native census was readable, but differs from the supplied SDK pins.
 * No absence, storage failure or authority grant is inferred from this distinct refusal. */
public class LocalMasterRpcTrustSetChanged internal constructor() :
    IllegalStateException("Original Master transport trust changed")
