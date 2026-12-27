package com.ukkera.pos.rpc

import android.app.Application
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.security.AndroidDevicePairingTarget
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalDevicePairingSdkOriginal
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.rpc.android
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** Source-compatible Android name for the shared original-unavailable failure. */
public typealias AndroidOriginalRpcClientUnavailable = LocalOriginalRpcClientUnavailable

/**
 * Android configuration of the shared [LocalOriginalRpcClientOwner]: the official Android RpcPlatform
 * and the local-network permission check. All handoff/slot/selected-Master logic is shared with desktop.
 */
public class AndroidOriginalRpcClientOwner private constructor(private val shared: LocalOriginalRpcClientOwner) :
    LocalOriginalRpcAuthenticationSource {
    public val phase: StateFlow<LocalRpcFactoryPhase> get() = shared.phase
    override val original: StateFlow<LocalDevicePairingSdkOriginal?> get() = shared.original
    override val approvedMaster: StateFlow<LocalDevicePairingApprovedMaster?> get() = shared.approvedMaster
    public suspend fun acquire(): RpcLocalIdentity = shared.acquire()
    public val discoveredMasters: StateFlow<List<LocalRpcDiscoveredMaster>> get() = shared.discoveredMasters
    public suspend fun startDiscovery(): Unit = shared.startDiscovery()
    public suspend fun connectDiscovered(candidateId: DomainId): Unit = shared.connectDiscovered(candidateId)
    public suspend fun connect(endpoint: RpcEndpoint): Unit = shared.connect(endpoint)
    public fun transportConnectedNow(): Boolean = shared.transportConnectedNow()
    public suspend fun recoverTransport(replacementLan: OrganizationLan? = null): RpcLocalIdentity =
        shared.recoverTransport(replacementLan)
    public suspend fun retireTransportForReselection(): Unit = shared.retireTransportForReselection()
    override suspend fun authenticationService(): LocalRpcRemoteAuthenticationService = shared.authenticationService()
    public suspend fun supplierClient(): LocalRpcRemoteSupplierClient = shared.supplierClient()
    public suspend fun directoryClient(profile: LocalMasterRpcWorkflowProfile): LocalRpcRemoteDirectoryClient =
        shared.directoryClient(profile)
    public suspend fun employeeCreationClient(directory: LocalRpcRemoteDirectoryClient): LocalRpcRemoteEmployeeCreationClient =
        shared.employeeCreationClient(directory)
    public suspend fun fetchSelfRegistrationBranchInfo(): LocalRpcBranchInfoResponse? =
        shared.fetchSelfRegistrationBranchInfo()
    public suspend fun submitSelfRegistration(
        requestId: DomainId,
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: String,
        requestedActions: List<String>,
        sourceDeviceName: String,
    ): LocalRpcSelfRegistrationStatusResponse? = shared.submitSelfRegistration(
        requestId, displayName, login, password, requestedRole, requestedActions, sourceDeviceName,
    )
    public suspend fun querySelfRegistrationStatus(requestId: DomainId): LocalRpcSelfRegistrationStatusResponse? =
        shared.querySelfRegistrationStatus(requestId)
    public suspend fun querySelfRegistrationStatusOutcome(requestId: DomainId): LocalRpcSelfRegistrationStatusOutcome =
        shared.querySelfRegistrationStatusOutcome(requestId)
    public suspend fun close(): Unit = shared.close()
    override fun toString(): String = "AndroidOriginalRpcClientOwner([REDACTED])"

    public companion object {
        /** Identity-only compatibility route. */
        public fun retainExisting(application: Application, applicationScope: CoroutineScope, target: AndroidDevicePairingTarget,
            lan: OrganizationLan, trustStore: RpcTrustStore): AndroidOriginalRpcClientOwner =
            AndroidOriginalRpcClientOwner(LocalOriginalRpcClientOwner.retainExisting(applicationScope, target, lan, trustStore,
                { RpcPlatform.android(application) }, { AndroidLocalNetworkAccess.requireGranted(application) }))

        /** Selected-original route; shared code supplies selected-Master trust. */
        public fun retainExisting(application: Application, applicationScope: CoroutineScope, target: AndroidDevicePairingTarget,
            originalPairingActionId: DomainId, lan: OrganizationLan): AndroidOriginalRpcClientOwner =
            AndroidOriginalRpcClientOwner(LocalOriginalRpcClientOwner.retainExisting(applicationScope, target,
                originalPairingActionId, lan, { RpcPlatform.android(application) },
                { AndroidLocalNetworkAccess.requireGranted(application) }))

        /** Selected-original native root with confirmed whole-role transport replacement. */
        public fun retainRecoverableExisting(application: Application, applicationScope: CoroutineScope, target: AndroidDevicePairingTarget,
            originalPairingActionId: DomainId, lan: OrganizationLan): AndroidOriginalRpcClientOwner =
            AndroidOriginalRpcClientOwner(LocalOriginalRpcClientOwner.retainRecoverableExisting(applicationScope, target,
                originalPairingActionId, lan, { RpcPlatform.android(application) },
                { AndroidLocalNetworkAccess.requireGranted(application) }))
    }
}
