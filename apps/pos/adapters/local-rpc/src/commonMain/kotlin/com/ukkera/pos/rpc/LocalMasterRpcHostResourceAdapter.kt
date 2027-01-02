package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcHostResource
import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcTrust
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalMasterSdkOriginal
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope

/**
 * Platform-neutral binding over a native Master RPC host registration (Android/Desktop) so shared
 * code owns resource retention, peer registration handoff, and lost-constructor cleanup.
 */
internal interface LocalMasterRpcHostRegistrationBinding {
    fun isCurrent(): Boolean
    suspend fun yieldOriginal(): LocalCompanyAuthorityResult<LocalMasterSdkOriginal>
    suspend fun acquireRpcHostTrust(): LocalCompanyAuthorityResult<LocalMasterRpcTrust>
}

/**
 * Shared [LocalMasterRpcHostResource] + [LocalRpcOriginalHostSource] adapter retained under the
 * operational Master before [LocalRpcOriginalHostOwner] construction begins.
 */
internal class LocalMasterRpcHostResourceAdapter(
    private val isPlatformAllowed: () -> Boolean = { true },
) : LocalMasterRpcHostResource, LocalRpcOriginalHostSource {
    private lateinit var registration: LocalMasterRpcHostRegistrationBinding
    val captured = CompletableDeferred<LocalRpcOriginalHostOwner>()
    private val peers = CompletableDeferred<LocalMasterRpcPeerRegistration>()

    fun bindRegistration(binding: LocalMasterRpcHostRegistrationBinding) {
        registration = binding
    }

    override fun bindPeerRegistration(registration: LocalMasterRpcPeerRegistration) {
        check(isCurrent() && peers.complete(registration)) { "Original Host peer registration is unavailable" }
    }

    override suspend fun peerRegistration(): LocalMasterRpcPeerRegistration = peers.await()

    override fun isCurrent(): Boolean = isPlatformAllowed() && registration.isCurrent()

    override suspend fun yieldOriginal(): LocalMasterSdkOriginal {
        check(isCurrent()) { "Original Master RPC registration is unavailable" }
        val yielded = when (val result = registration.yieldOriginal()) {
            is LocalCompanyAuthorityResult.Value -> result.value
            is LocalCompanyAuthorityResult.Unavailable -> error("Original Master SDK yield is unavailable")
        }
        check(isCurrent()) { "Original Master RPC registration is unavailable" }
        return yielded
    }

    override suspend fun trustStore(): RpcTrustStore {
        check(isCurrent()) { "Original Master RPC registration is retired" }
        val trust = when (val result = registration.acquireRpcHostTrust()) {
            is LocalCompanyAuthorityResult.Value -> result.value
            is LocalCompanyAuthorityResult.Unavailable -> error("Original Master RPC trust is unavailable")
        }
        check(isCurrent()) { "Original Master RPC registration is retired" }
        return LocalRpcTrustStore(trust)
    }

    override suspend fun closeOwned() {
        captured.await().closeOwned()
    }
}

/**
 * Shared retention factory unifying Android and Desktop Master RPC Host initialization.
 * Preserves lost-constructor failure propagation so service teardown observes the exact outcome.
 */
internal fun retainOriginalRpcHostOwner(
    applicationScope: CoroutineScope,
    lan: OrganizationLan,
    advertise: Boolean,
    selfRegistrationHandler: LocalRpcSelfRegistrationHandler?,
    platform: () -> RpcPlatform,
    isPlatformAllowed: () -> Boolean = { true },
    isRemoteSignInAllowed: () -> Boolean = { true },
    preferredListenPort: Int? = null,
    retainRegistration: (LocalMasterRpcHostResource) -> LocalMasterRpcHostRegistrationBinding,
): LocalRpcOriginalHostOwner {
    val lifetime = LocalRpcOriginalHostOwner.retentionLifetime(applicationScope)
    val resource = LocalMasterRpcHostResourceAdapter(isPlatformAllowed)
    resource.bindRegistration(retainRegistration(resource))
    try {
        val retained = LocalRpcOriginalHostOwner(
            applicationScope = applicationScope,
            parent = lifetime,
            source = resource,
            platform = platform,
            lan = lan,
            advertise = advertise,
            selfRegistrationHandler = selfRegistrationHandler,
            isRemoteSignInAllowed = isRemoteSignInAllowed,
            preferredListenPort = preferredListenPort,
        )
        resource.captured.complete(retained)
        return retained
    } catch (failure: Throwable) {
        // Service teardown observes this actual lost-constructor outcome, rather than
        // treating an empty holder as confirmation that no resource was constructed.
        resource.captured.completeExceptionally(failure)
        throw failure
    }
}
