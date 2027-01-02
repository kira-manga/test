package com.ukkera.pos.rpc

import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.LocalMasterRpcTrust
import com.ukkera.pos.database.SelfOwnedMasterHostOwner
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalMasterSdkOriginal
import dev.p2pkit.core.security.JvmSecureIdentityStore
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.jvm
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Desktop (Windows service / macOS launchd) binding of the shared [LocalRpcOriginalHostOwner]:
 * the official JVM RpcPlatform over the SAME OS identity store the Master's Kit used. Shared code
 * owns handoff, trust and factory lifecycle exactly as on Android.
 */
public class DesktopOriginalRpcHostOwner private constructor(private val owner: LocalRpcOriginalHostOwner) {
    public val phase: StateFlow<LocalRpcFactoryPhase> get() = owner.phase
    public val original: StateFlow<LocalMasterSdkOriginal?> get() = owner.original
    public suspend fun acquire(): RpcLocalIdentity = owner.acquire()
    public suspend fun start(): Unit = owner.start()
    public suspend fun endpoint(): RpcEndpoint = owner.endpoint()
    public suspend fun syncTrustNow(): Unit = owner.syncTrustNow()
    public suspend fun close(): Unit = owner.closeOwned()
    override fun toString(): String = "DesktopOriginalRpcHostOwner([REDACTED])"

    public companion object {
        /** Retain under the actual operational desktop Master before any original/SDK work. */
        public fun retainExisting(
            host: SelfOwnedMasterHostOwner,
            applicationScope: CoroutineScope,
            original: AndroidOriginalLocalClient,
            lan: OrganizationLan,
            identityStore: () -> JvmSecureIdentityStore,
        ): DesktopOriginalRpcHostOwner =
            retainExisting(host, applicationScope, original, lan, false, identityStore)

        /** Explicit advertisement configuration, retaining the original trailing-lambda API. */
        public fun retainExisting(
            host: SelfOwnedMasterHostOwner,
            applicationScope: CoroutineScope,
            original: AndroidOriginalLocalClient,
            lan: OrganizationLan,
            advertise: Boolean,
            identityStore: () -> JvmSecureIdentityStore,
        ): DesktopOriginalRpcHostOwner =
            retainExistingOnPlatform(host, applicationScope, original, lan, advertise, null) {
                RpcPlatform.jvm(identityStore())
            }

        /** Explicit advertisement + paired-device self-registration handler configuration. */
        public fun retainExisting(
            host: SelfOwnedMasterHostOwner,
            applicationScope: CoroutineScope,
            original: AndroidOriginalLocalClient,
            lan: OrganizationLan,
            advertise: Boolean,
            selfRegistrationHandler: LocalRpcSelfRegistrationHandler?,
            identityStore: () -> JvmSecureIdentityStore,
        ): DesktopOriginalRpcHostOwner =
            retainExistingOnPlatform(host, applicationScope, original, lan, advertise, selfRegistrationHandler) {
                RpcPlatform.jvm(identityStore())
            }

        /** Explicit advertisement + self-registration + remote sign-in guard (e.g., solo mode). */
        public fun retainExisting(
            host: SelfOwnedMasterHostOwner,
            applicationScope: CoroutineScope,
            original: AndroidOriginalLocalClient,
            lan: OrganizationLan,
            advertise: Boolean,
            selfRegistrationHandler: LocalRpcSelfRegistrationHandler?,
            identityStore: () -> JvmSecureIdentityStore,
            isRemoteSignInAllowed: () -> Boolean,
            preferredListenPort: Int? = null,
        ): DesktopOriginalRpcHostOwner =
            retainExistingOnPlatform(
                host, applicationScope, original, lan, advertise, selfRegistrationHandler, isRemoteSignInAllowed,
                preferredListenPort = preferredListenPort,
            ) {
                RpcPlatform.jvm(identityStore())
            }

        internal fun retainExistingOnPlatform(
            host: SelfOwnedMasterHostOwner,
            applicationScope: CoroutineScope,
            original: AndroidOriginalLocalClient,
            lan: OrganizationLan,
            advertise: Boolean,
            selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
            isRemoteSignInAllowed: () -> Boolean = { true },
            preferredListenPort: Int? = null,
            platform: () -> RpcPlatform,
        ): DesktopOriginalRpcHostOwner {
            require(original.belongsTo(host)) { "The original desktop Master is unavailable" }
            val retained = retainOriginalRpcHostOwner(
                applicationScope = applicationScope,
                lan = lan,
                advertise = advertise,
                selfRegistrationHandler = selfRegistrationHandler,
                platform = platform,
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
            return DesktopOriginalRpcHostOwner(retained)
        }
    }
}
