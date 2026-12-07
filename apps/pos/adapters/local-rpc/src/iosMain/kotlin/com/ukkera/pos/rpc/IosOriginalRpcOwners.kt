package com.ukkera.pos.rpc

import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.FeatureState
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcClient
import dev.p2pkit.rpc.RpcConnectionState
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcHost
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcSelectedHost
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.rpc.ios
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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

private class PinnedIosRpcTrustStore(
    private val expectedAppId: AppId,
    private val allowedPurposes: Set<RpcTrustPurpose>,
    private val fingerprintsProvider: () -> Set<PeerFingerprint>,
) : RpcTrustStore {
    override suspend fun load(appId: AppId, purpose: RpcTrustPurpose): Set<PeerFingerprint> {
        require(appId == expectedAppId) { "iOS RPC trust AppId mismatch" }
        require(purpose in allowedPurposes) { "Unsupported iOS RPC trust purpose: $purpose" }
        return fingerprintsProvider()
    }

    override suspend fun replace(appId: AppId, purpose: RpcTrustPurpose, fingerprints: Set<PeerFingerprint>) {
        require(appId == expectedAppId && purpose in allowedPurposes) { "Refusing iOS RPC trust mutation" }
        require(fingerprints == fingerprintsProvider()) { "iOS RPC trust pin set is immutable from transport" }
    }
}

/**
 * Genuine iOS LAN Host owner backed by official P2pKit `RpcPlatform.ios()` and `OrganizationLan`
 * (E3-032 / #436). Hosting on iOS is foreground-first; close drains and confirms teardown before
 * returning.
 */
public class IosOriginalRpcHostOwner(
    private val scope: CoroutineScope,
    public val appId: AppId,
    public val deviceName: String,
    public val lan: OrganizationLan,
    private val trustedClientsProvider: () -> Set<PeerFingerprint>,
    public val advertise: Boolean = true,
) {
    private val gate = Mutex()
    private var host: RpcHost? = null
    private var started = false
    private var closed = false

    public suspend fun acquireIdentity(): RpcLocalIdentity = gate.withLock {
        check(!closed) { "iOS RPC Host owner is closed" }
        ensureHostLocked().localIdentity
    }

    public suspend fun start(): RpcEndpoint = gate.withLock {
        check(!closed) { "iOS RPC Host owner is closed" }
        val active = ensureHostLocked()
        if (!started) {
            active.start()
            started = true
        }
        active.endpoint()
    }

    public suspend fun endpoint(): RpcEndpoint = gate.withLock {
        check(!closed && started) { "iOS RPC Host is not started" }
        checkNotNull(host).endpoint()
    }

    public suspend fun reloadTrust(): Unit = gate.withLock {
        if (closed || !started) return@withLock
        host?.reloadTrustFromStore()
    }

    public suspend fun close(): Unit = withContext(NonCancellable) {
        gate.withLock {
            if (closed) return@withLock
            val existing = host
            host = null
            started = false
            if (existing != null) {
                existing.close()
            }
            closed = true
        }
    }

    private suspend fun ensureHostLocked(): RpcHost {
        host?.let { return it }
        val trust = PinnedIosRpcTrustStore(
            expectedAppId = appId,
            allowedPurposes = setOf(RpcTrustPurpose.HostClients),
            fingerprintsProvider = trustedClientsProvider,
        )
        return RpcHost.create(RpcPlatform.ios(), scope) {
            this.appId = this@IosOriginalRpcHostOwner.appId
            this.deviceName = this@IosOriginalRpcHostOwner.deviceName
            this.lan = this@IosOriginalRpcHostOwner.lan
            this.trustStore = trust
            this.advertise = this@IosOriginalRpcHostOwner.advertise
            this.allowNearbyPairing = false
        }.also { host = it }
    }

    override fun toString(): String = "IosOriginalRpcHostOwner([REDACTED])"
}

/**
 * Genuine iOS LAN Client owner backed by official P2pKit `RpcPlatform.ios()` and pinned strictly
 * to the approved Master's [PeerFingerprint] (E3-033 / #436).
 */
public class IosOriginalRpcClientOwner(
    private val scope: CoroutineScope,
    public val appId: AppId,
    public val deviceName: String,
    public val lan: OrganizationLan,
    public val approvedMasterFingerprint: PeerFingerprint,
) {
    private val gate = Mutex()
    private var client: RpcClient? = null
    private var closed = false

    public fun transportConnectedNow(): Boolean = client?.state?.value == RpcConnectionState.Ready

    public suspend fun acquireIdentity(): RpcLocalIdentity = gate.withLock {
        check(!closed) { "iOS RPC Client owner is closed" }
        ensureClientLocked().localIdentity
    }

    public suspend fun startDiscovery(): Unit = gate.withLock {
        check(!closed) { "iOS RPC Client owner is closed" }
        val active = ensureClientLocked()
        active.startDiscovery()
        check(active.discoveryState.value == FeatureState.Active) {
            "iOS RPC Client discovery is unavailable"
        }
    }

    public suspend fun connect(endpoint: RpcEndpoint): Unit = gate.withLock {
        check(!closed) { "iOS RPC Client owner is closed" }
        require(lan.allows(endpoint.address)) { "Host endpoint is outside approved private LAN" }
        val active = ensureClientLocked()
        active.connect(RpcSelectedHost(approvedMasterFingerprint, endpoint))
        if (active.state.value == RpcConnectionState.Connecting ||
            active.state.value == RpcConnectionState.Negotiating
        ) {
            withTimeoutOrNull(10_000L) {
                active.state.first {
                    it != RpcConnectionState.Connecting && it != RpcConnectionState.Negotiating
                }
            }
        }
    }

    public suspend fun close(): Unit = withContext(NonCancellable) {
        gate.withLock {
            if (closed) return@withLock
            val existing = client
            client = null
            if (existing != null) {
                existing.close()
            }
            closed = true
        }
    }

    private suspend fun ensureClientLocked(): RpcClient {
        client?.let { return it }
        val pins = setOf(approvedMasterFingerprint)
        val trust = PinnedIosRpcTrustStore(
            expectedAppId = appId,
            allowedPurposes = setOf(RpcTrustPurpose.SelectedHosts, RpcTrustPurpose.SelectedHostPreference),
            fingerprintsProvider = { pins },
        )
        return RpcClient.create(RpcPlatform.ios(), scope) {
            this.appId = this@IosOriginalRpcClientOwner.appId
            this.deviceName = this@IosOriginalRpcClientOwner.deviceName
            this.lan = this@IosOriginalRpcClientOwner.lan
            this.trustStore = trust
            this.transportReconnect = false
        }.also { client = it }
    }

    override fun toString(): String = "IosOriginalRpcClientOwner([REDACTED])"
}
