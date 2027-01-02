package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcTrust
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.ios
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CoroutineScope
import platform.Foundation.NSBundle

/**
 * Inspects the active iOS app bundle Info.plist for the required P2pKit AuthenticatedV2 LAN
 * declarations (`NSLocalNetworkUsageDescription` and `NSBonjourServices` containing `_p2pkit2._tcp`)
 * (#436).
 */
public object IosLanPackagingCheck {
    public const val REQUIRED_BONJOUR_SERVICE: String = "_p2pkit2._tcp"

    public data class Snapshot(
        public val localNetworkUsageDescription: String?,
        public val bonjourServices: List<String>,
    ) {
        public val hasLocalNetworkUsageDescription: Boolean get() = !localNetworkUsageDescription.isNullOrBlank()
        public val hasRequiredBonjourService: Boolean get() = REQUIRED_BONJOUR_SERVICE in bonjourServices
        public val isComplete: Boolean get() = hasLocalNetworkUsageDescription && hasRequiredBonjourService
    }

    public fun observeMainBundle(): Snapshot {
        val bundle = NSBundle.mainBundle
        val usage = bundle.objectForInfoDictionaryKey("NSLocalNetworkUsageDescription") as? String
        val services = (bundle.objectForInfoDictionaryKey("NSBonjourServices") as? List<*>)
            ?.filterIsInstance<String>()
            .orEmpty()
        return Snapshot(usage, services)
    }
}

/**
 * Genuine iOS LAN Host owner backed by official P2pKit `RpcPlatform.ios()` and `OrganizationLan`
 * (E3-032 / #436). Hosting on iOS is foreground-first; close drains and confirms teardown before
 * returning. All pure-Kotlin lifecycle, trust-refresh, and self-registration logic lives in
 * [LocalRpcDirectHostOwner] in `commonMain`.
 */
public class IosOriginalRpcHostOwner(
    scope: CoroutineScope,
    public val appId: AppId,
    public val deviceName: String,
    public val lan: OrganizationLan,
    trustedClientsProvider: () -> Set<PeerFingerprint>,
    public val advertise: Boolean = true,
    selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
    deviceIdForFingerprint: ((PeerFingerprint) -> DomainId?)? = null,
    peerRegistration: LocalMasterRpcPeerRegistration? = null,
    rpcTrust: LocalMasterRpcTrust? = null,
    isRemoteSignInAllowed: () -> Boolean = { true },
    preferredListenPort: Int? = null,
) {
    private val delegate = LocalRpcDirectHostOwner(
        scope = scope,
        appId = appId,
        deviceName = deviceName,
        lan = lan,
        trustedClientsProvider = trustedClientsProvider,
        advertise = advertise,
        selfRegistrationHandler = selfRegistrationHandler,
        deviceIdForFingerprint = deviceIdForFingerprint,
        peerRegistration = peerRegistration,
        rpcTrust = rpcTrust,
        platform = { RpcPlatform.ios() },
        diagComponent = "ios.rpc.host",
        ownerLabel = "iOS RPC Host",
        isRemoteSignInAllowed = isRemoteSignInAllowed,
        preferredListenPort = preferredListenPort,
    )

    public suspend fun acquireIdentity(): RpcLocalIdentity = delegate.acquireIdentity()
    public suspend fun start(): RpcEndpoint = delegate.start()
    public suspend fun endpoint(): RpcEndpoint = delegate.endpoint()
    public suspend fun reloadTrust(): Unit = delegate.reloadTrust()
    public suspend fun close(): Unit = delegate.close()
    override fun toString(): String = "IosOriginalRpcHostOwner([REDACTED])"
}

/**
 * Genuine iOS LAN Client owner backed by official P2pKit `RpcPlatform.ios()` and pinned strictly
 * to the approved Master's [PeerFingerprint] (E3-033 / #436). All pure-Kotlin lifecycle and
 * serialized connect/timeout cleanup logic lives in [LocalRpcDirectClientOwner] in `commonMain`.
 */
public class IosOriginalRpcClientOwner(
    scope: CoroutineScope,
    public val appId: AppId,
    public val deviceName: String,
    public val lan: OrganizationLan,
    public val approvedMasterFingerprint: PeerFingerprint,
) {
    private val delegate = LocalRpcDirectClientOwner(
        scope = scope,
        appId = appId,
        deviceName = deviceName,
        lan = lan,
        approvedMasterFingerprint = approvedMasterFingerprint,
        platform = { RpcPlatform.ios() },
        ownerLabel = "iOS RPC Client",
    )

    public fun transportConnectedNow(): Boolean = delegate.transportConnectedNow()
    public suspend fun acquireIdentity(): RpcLocalIdentity = delegate.acquireIdentity()
    public suspend fun startDiscovery(): Unit = delegate.startDiscovery()
    public suspend fun connect(endpoint: RpcEndpoint): Unit = delegate.connect(endpoint)
    public suspend fun close(): Unit = delegate.close()
    override fun toString(): String = "IosOriginalRpcClientOwner([REDACTED])"
}
