package com.ukkera.pos.rpc

import android.app.Application
import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.LocalMasterRpcTrust
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalMasterSdkOriginal
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.android
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** Native service/resource binding only. Shared code owns handoff and factory lifecycle. */
public class AndroidOriginalRpcHostOwner private constructor(
    private val application: Application,
    private val owner: LocalRpcOriginalHostOwner,
) {
    public val phase: StateFlow<LocalRpcFactoryPhase> get() = owner.phase
    public val original: StateFlow<LocalMasterSdkOriginal?> get() = owner.original

    /** Exact identity readback only; this does not start transport or business ingress. */
    public suspend fun acquire(): RpcLocalIdentity {
        AndroidLocalNetworkAccess.requireGranted(application)
        return owner.acquire()
    }

    /** Explicitly starts the same original Host after service-owned trust/registration checks. */
    public suspend fun start() {
        AndroidLocalNetworkAccess.requireGranted(application)
        owner.start()
    }

    /** Actual numeric address/listener port from that explicitly started Host. */
    public suspend fun endpoint(): RpcEndpoint {
        AndroidLocalNetworkAccess.requireGranted(application)
        return owner.endpoint()
    }

    /** Synchronously reconciles the serving Host trust set before notifying a newly admitted peer. */
    public suspend fun syncTrustNow() {
        AndroidLocalNetworkAccess.requireGranted(application)
        owner.syncTrustNow()
    }

    /** Closes only this Host; the authoritative service retains its own native lifetime. */
    public suspend fun close(): Unit = owner.closeOwned()

    override fun toString(): String = "AndroidOriginalRpcHostOwner([REDACTED])"

    public companion object {
        /** Retain under the actual operational Master before any original/SDK work. */
        public fun retainExisting(
            application: Application,
            applicationScope: CoroutineScope,
            original: AndroidOriginalLocalClient,
            lan: OrganizationLan,
            advertise: Boolean = false,
            selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
            isRemoteSignInAllowed: () -> Boolean = { true },
            preferredListenPort: Int? = null,
        ): AndroidOriginalRpcHostOwner {
            AndroidLocalNetworkAccess.requireGranted(application)
            require(original.belongsTo(application)) { "The original Master application is unavailable" }
            val retained = retainOriginalRpcHostOwner(
                applicationScope = applicationScope,
                lan = lan,
                advertise = advertise,
                selfRegistrationHandler = selfRegistrationHandler,
                platform = {
                    AndroidLocalNetworkAccess.requireGranted(application)
                    RpcPlatform.android(application)
                },
                isPlatformAllowed = { AndroidLocalNetworkAccess.isGranted(application) },
                isRemoteSignInAllowed = isRemoteSignInAllowed,
                preferredListenPort = preferredListenPort,
                retainRegistration = { resource ->
                    val registration = original.retainRpcHostResource(resource)
                    object : LocalMasterRpcHostRegistrationBinding {
                        override fun isCurrent(): Boolean = registration.isCurrent()
                        override suspend fun yieldOriginal(): LocalCompanyAuthorityResult<LocalMasterSdkOriginal> =
                            registration.yieldOriginal()
                        override suspend fun acquireRpcHostTrust(): LocalCompanyAuthorityResult<LocalMasterRpcTrust> =
                            original.acquireRpcHostTrust()
                    }
                },
            )
            return AndroidOriginalRpcHostOwner(application, retained)
        }
    }
}
