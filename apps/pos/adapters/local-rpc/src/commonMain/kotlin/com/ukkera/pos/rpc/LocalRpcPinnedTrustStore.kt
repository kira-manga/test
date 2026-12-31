package com.ukkera.pos.rpc

import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore

/**
 * Immutable transport-facing [RpcTrustStore] enforcing an exact [AppId], allowed [RpcTrustPurpose]
 * set, and authoritative [fingerprintsProvider]. Transport calls may only assert equality with the
 * current pinned set and can never mutate trust.
 */
internal class LocalRpcPinnedTrustStore(
    private val expectedAppId: AppId,
    private val allowedPurposes: Set<RpcTrustPurpose>,
    private val fingerprintsProvider: () -> Set<PeerFingerprint>,
    private val label: String = "RPC",
) : RpcTrustStore {
    override suspend fun load(appId: AppId, purpose: RpcTrustPurpose): Set<PeerFingerprint> {
        require(appId == expectedAppId) { "$label trust AppId mismatch" }
        require(purpose in allowedPurposes) { "Unsupported $label trust purpose: $purpose" }
        return fingerprintsProvider()
    }

    override suspend fun replace(
        appId: AppId,
        purpose: RpcTrustPurpose,
        fingerprints: Set<PeerFingerprint>,
    ) {
        require(appId == expectedAppId && purpose in allowedPurposes) { "Refusing $label trust mutation" }
        require(fingerprints == fingerprintsProvider()) { "$label trust pin set is immutable from transport" }
    }

    override fun toString(): String = "LocalRpcPinnedTrustStore([REDACTED])"
}
