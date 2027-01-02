package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalDevicePairingSdkOriginal
import com.ukkera.pos.security.LocalOriginalPairingTarget
import com.ukkera.pos.security.LocalOriginalPairingTargetResult
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

public class LocalOriginalRpcClientUnavailable internal constructor(
    public val reason: SelfOwnedInstallationFailureV1,
) : IllegalStateException("Original SDK DATA is unavailable")

/**
 * Previous physical Client role confirmed CLOSED, but constructing or acquiring the next
 * transport generation on the selected local network failed. Native identity and the approved
 * Master pin remain retained so recovery can proceed after explicit local network reselection.
 */
public class LocalRpcClientRecoveryNetworkUnavailable(
    message: String = "Previous Client transport confirmed closed; selected local network is unavailable",
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

/**
 * Shared (Android/desktop) existing-original to official Client handoff. Successful retention
 * transfers the exact target into one process-held composition slot; a second handoff is refused
 * until actual owned close. The platform supplies only its official RpcPlatform and OS network
 * access check. The selected-original route alone can connect; it exposes no raw role, admission,
 * employee permission or serving capability.
 */
public class LocalOriginalRpcClientOwner private constructor(
    private val requireNetwork: () -> Unit,
    private val retained: LocalRpcOriginalClientOwner,
) : LocalOriginalRpcAuthenticationSource {
    public val phase: StateFlow<LocalRpcFactoryPhase> get() = retained.phase
    override val original: StateFlow<LocalDevicePairingSdkOriginal?> get() = retained.original
    override val approvedMaster: StateFlow<LocalDevicePairingApprovedMaster?> get() = retained.approvedMaster

    public suspend fun acquire(): RpcLocalIdentity { requireNetwork(); return retained.acquire() }
    /** Advisory candidates from this original lifetime; a matching claim is not trust. */
    public val discoveredMasters: StateFlow<List<LocalRpcDiscoveredMaster>> get() = retained.discoveredMasters
    public suspend fun startDiscovery() { requireNetwork(); retained.startDiscovery() }
    public suspend fun connectDiscovered(candidateId: DomainId) { requireNetwork(); retained.connectDiscovered(candidateId) }
    /** Read-only actual SDK state. This cannot connect, authenticate or extend a session. */
    public fun transportConnectedNow(): Boolean = retained.transportConnectedNow()
    public suspend fun connect(endpoint: RpcEndpoint) { requireNetwork(); retained.connect(endpoint) }
    /** Retain native custody, confirm old-role close, then recover the same identity disconnected. */
    public suspend fun recoverTransport(replacementLan: OrganizationLan? = null): RpcLocalIdentity {
        requireNetwork(); return retained.recoverTransport(replacementLan)
    }
    /** Confirm old-role close while retaining native custody and approved Master pin for network reselection. */
    public suspend fun retireTransportForReselection() { retained.retireTransportForReselection() }
    override suspend fun authenticationService(): LocalRpcRemoteAuthenticationService { requireNetwork(); return retained.authenticationService() }
    public suspend fun supplierClient(): LocalRpcRemoteSupplierClient { requireNetwork(); return retained.supplierClient() }
    public suspend fun directoryClient(profile: LocalMasterRpcWorkflowProfile): LocalRpcRemoteDirectoryClient {
        requireNetwork(); return retained.directoryClient(profile)
    }
    public suspend fun employeeCreationClient(directory: LocalRpcRemoteDirectoryClient): LocalRpcRemoteEmployeeCreationClient {
        requireNetwork(); return retained.employeeCreationClient(directory)
    }
    public suspend fun fetchSelfRegistrationBranchInfo(): LocalRpcBranchInfoResponse? {
        requireNetwork()
        return retained.fetchSelfRegistrationBranchInfo()
    }
    public suspend fun submitSelfRegistration(
        requestId: DomainId,
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: String,
        requestedActions: List<String>,
        sourceDeviceName: String,
    ): LocalRpcSelfRegistrationStatusResponse? {
        requireNetwork()
        return retained.submitSelfRegistration(
            requestId, displayName, login, password, requestedRole, requestedActions, sourceDeviceName,
        )
    }
    public suspend fun querySelfRegistrationStatus(requestId: DomainId): LocalRpcSelfRegistrationStatusResponse? {
        requireNetwork()
        return retained.querySelfRegistrationStatus(requestId)
    }
    public suspend fun querySelfRegistrationStatusOutcome(requestId: DomainId): LocalRpcSelfRegistrationStatusOutcome {
        requireNetwork()
        return retained.querySelfRegistrationStatusOutcome(requestId)
    }
    /** Awaits the same exact source/factory cleanup; caller cancellation cannot abandon it. */
    public suspend fun close(): Unit = retained.close()
    override fun toString(): String = "LocalOriginalRpcClientOwner([REDACTED])"

    public companion object {
        /** Identity-only compatibility route; cannot connect to a selected Master. */
        public fun retainExisting(applicationScope: CoroutineScope, target: LocalOriginalPairingTarget,
            lan: OrganizationLan, trustStore: RpcTrustStore, platform: () -> RpcPlatform,
            requireNetwork: () -> Unit): LocalOriginalRpcClientOwner {
            requireNetwork()
            val lifetime = LocalRpcOriginalClientOwner.retentionLifetime(applicationScope, trustStore)
            val source = OriginalTargetClientSource(target)
            OriginalTargetClientSlot.retain(source)
            try {
                val retained = LocalRpcOriginalClientOwner(applicationScope, lifetime, source,
                    { requireNetwork(); platform() }, lan, trustStore, { OriginalTargetClientSlot.release(source) })
                source.retainOwner(retained)
                return LocalOriginalRpcClientOwner(requireNetwork, retained)
            } catch (failure: Throwable) {
                // Construction failed before an owner existed to drive confirmed close;
                // release the composition slot so the process is not permanently locked out.
                runCatching { OriginalTargetClientSlot.release(source) }
                source.retainFailure(failure); throw failure
            }
        }

        /** One existing target and explicit original action; shared code supplies selected-Master trust. */
        public fun retainExisting(applicationScope: CoroutineScope, target: LocalOriginalPairingTarget,
            originalPairingActionId: DomainId, lan: OrganizationLan, platform: () -> RpcPlatform,
            requireNetwork: () -> Unit): LocalOriginalRpcClientOwner =
            retainSelected(applicationScope, target, originalPairingActionId, lan, platform, requireNetwork, false)

        /** Explicit native production route supporting only confirmed whole-role generation handoff. */
        public fun retainRecoverableExisting(applicationScope: CoroutineScope, target: LocalOriginalPairingTarget,
            originalPairingActionId: DomainId, lan: OrganizationLan, platform: () -> RpcPlatform,
            requireNetwork: () -> Unit): LocalOriginalRpcClientOwner =
            retainSelected(applicationScope, target, originalPairingActionId, lan, platform, requireNetwork, true)

        private fun retainSelected(applicationScope: CoroutineScope, target: LocalOriginalPairingTarget,
            originalPairingActionId: DomainId, lan: OrganizationLan, platform: () -> RpcPlatform,
            requireNetwork: () -> Unit, recoverableTransport: Boolean): LocalOriginalRpcClientOwner {
            requireNetwork()
            val lifetime = LocalRpcOriginalClientOwner.retentionLifetime(applicationScope)
            val source = OriginalTargetClientSource(target)
            OriginalTargetClientSlot.retain(source)
            try {
                val retained = LocalRpcOriginalClientOwner(applicationScope, lifetime,
                    source.selectedMasterSource(originalPairingActionId),
                    { requireNetwork(); platform() }, lan, recoverableTransport, { OriginalTargetClientSlot.release(source) })
                source.retainOwner(retained)
                return LocalOriginalRpcClientOwner(requireNetwork, retained)
            } catch (failure: Throwable) {
                runCatching { OriginalTargetClientSlot.release(source) }
                source.retainFailure(failure); throw failure
            }
        }
    }
}

/** Holds the exact native source and shared owner even after all temporary callers exit. */
@OptIn(ExperimentalAtomicApi::class)
private object OriginalTargetClientSlot {
    private val retained = AtomicReference<Map<LocalCompositionSdkProfileV1, OriginalTargetClientSource>>(emptyMap())

    fun retain(source: OriginalTargetClientSource) {
        while (true) {
            val current = retained.load()
            check(current[source.compositionProfile] == null) { "An original RPC client composition is already retained" }
            if (retained.compareAndSet(current, current + (source.compositionProfile to source))) return
        }
    }

    fun release(source: OriginalTargetClientSource) {
        while (true) {
            val current = retained.load()
            check(current[source.compositionProfile] === source) { "Original RPC client holder differs" }
            if (retained.compareAndSet(current, current - source.compositionProfile)) return
        }
    }
}

private class OriginalTargetClientSource(private val target: LocalOriginalPairingTarget) : LocalRpcOriginalClientSource {
    val compositionProfile = target.compositionProfile
    private var owner: LocalRpcOriginalClientOwner? = null
    private var constructionFailure: Throwable? = null

    fun retainOwner(retained: LocalRpcOriginalClientOwner) { check(owner == null); owner = retained }
    fun retainFailure(failure: Throwable) { check(constructionFailure == null); constructionFailure = failure }

    override suspend fun recoverOriginal(): LocalDevicePairingSdkOriginal {
        try { return readOriginal() } finally { target.denyNewWork() }
    }

    fun selectedMasterSource(originalPairingActionId: DomainId): LocalRpcSelectedMasterClientSource =
        object : LocalRpcSelectedMasterClientSource {
            override suspend fun recover(): LocalRpcSelectedMasterClientReadback {
                try {
                    val original = readOriginal()
                    val approvedMaster = when (val result = target.recoverApprovedMasterData(originalPairingActionId)) {
                        is LocalOriginalPairingTargetResult.Value -> result.value
                        is LocalOriginalPairingTargetResult.Unavailable -> throw LocalOriginalRpcClientUnavailable(result.reason)
                    }
                    return LocalRpcSelectedMasterClientReadback(original = original,
                        approvedMaster = approvedMaster, originalPairingActionId = originalPairingActionId)
                } finally {
                    // recoverOriginal() here would fence the target before Master readback.
                    target.denyNewWork()
                }
            }
            override suspend fun close(): Unit = this@OriginalTargetClientSource.close()
        }

    private suspend fun readOriginal(): LocalDevicePairingSdkOriginal = when (val result = target.recoverSdkOriginalData()) {
        is LocalOriginalPairingTargetResult.Value -> result.value
        is LocalOriginalPairingTargetResult.Unavailable -> throw LocalOriginalRpcClientUnavailable(result.reason)
    }

    override suspend fun close(): Unit = target.close()
}
