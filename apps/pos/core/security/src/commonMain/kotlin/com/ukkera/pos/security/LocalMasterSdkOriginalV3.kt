package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId

/**
 * Additive iOS/iPadOS original Master SDK association. V1 (Android) and V2 (Windows/macOS/Linux)
 * formats remain byte-identical. These immutable bytes bind an explicitly approved iOS active app
 * target to the original allocation and retained official P2pKit `RpcPlatform.ios()` identity.
 * Decoding never proves native custody, device admission, employee authority, or writer authority.
 */
public class LocalMasterSdkOriginalV3 private constructor(canonical: ByteArray) : LocalMasterSdkOriginal {
    private val bytes: ByteArray = canonical.copyOf()
    private val value: NativeMasterSdkOriginalFieldsV3 = decodeNativeMasterSdkOriginalV3(bytes)

    override val formatVersion: Int get() = 3
    override val originalAcquisitionId: DomainId get() = value.originalAcquisitionId
    override val allocation: OriginalAllocationCommitmentV2 get() = value.allocation
    override val installedTarget: SelfOwnedIosInstalledTargetBindingV1 get() = value.installedTarget
    override val appId: AppId get() = value.appId
    override val peerId: PeerId get() = value.peerId
    override val fingerprint: PeerFingerprint get() = value.fingerprint
    override val pairingQr: String get() = value.pairingQr
    override val exactDeviceName: String get() = value.exactDeviceName
    override val compositionProfile: LocalCompositionSdkProfileV1 get() = value.compositionProfile
    override val descriptorDigest: PayloadDigest = sha256(bytes)

    override fun copyWireBytes(): ByteArray = bytes.copyOf()
    override fun toString(): String = "LocalMasterSdkOriginalV3([REDACTED])"

    public companion object {
        public const val PURPOSE: String = "ORIGINAL_NATIVE_MASTER_SDK_X25519_IDENTITY_IOS_V3"
        public const val MAXIMUM_ORIGINAL_BYTES: Int = 16 * 1024

        public fun decode(canonical: ByteArray): LocalMasterSdkOriginalV3 {
            require(canonical.size in 1..MAXIMUM_ORIGINAL_BYTES)
            val result = LocalMasterSdkOriginalV3(canonical)
            val encoded = encodeNativeMasterSdkOriginalV3(result.value)
            try { require(encoded.contentEquals(canonical)) } finally { encoded.fill(0) }
            return result
        }

        /** Called by the actual iOS Master producer after capturing its official P2pKit host identity. */
        public fun capture(
            originalAcquisitionId: DomainId,
            allocation: OriginalAllocationCommitmentV2,
            installedTarget: SelfOwnedIosInstalledTargetBindingV1,
            appId: AppId,
            peerId: PeerId,
            fingerprint: PeerFingerprint,
            pairingQr: String,
            exactDeviceName: String,
        ): LocalMasterSdkOriginalV3 {
            val fields = NativeMasterSdkOriginalFieldsV3(
                originalAcquisitionId = originalAcquisitionId,
                allocation = allocation,
                installedTarget = installedTarget,
                appId = appId,
                peerId = peerId,
                fingerprint = fingerprint,
                pairingQr = pairingQr,
                exactDeviceName = exactDeviceName,
            )
            val canonical = encodeNativeMasterSdkOriginalV3(fields)
            return try { decode(canonical) } finally { canonical.fill(0) }
        }
    }
}

private const val NATIVE_MASTER_SDK_ORIGINAL_DOMAIN_V3 = LocalMasterSdkOriginal.DOMAIN_V3

private class NativeMasterSdkOriginalFieldsV3(
    val originalAcquisitionId: DomainId,
    val allocation: OriginalAllocationCommitmentV2,
    val installedTarget: SelfOwnedIosInstalledTargetBindingV1,
    val appId: AppId,
    val peerId: PeerId,
    val fingerprint: PeerFingerprint,
    val pairingQr: String,
    val exactDeviceName: String,
) {
    val compositionProfile: LocalCompositionSdkProfileV1

    init {
        val c = allocation.coordinates
        require(originalAcquisitionId !in listOf(c.allocationId, c.scope.organizationId, c.scope.companyId,
            c.scope.branchId, c.installationId, c.assignmentId, c.deviceId, c.storageInstanceId,
            c.storageKeyId, c.pepperKeyId, c.targetSigningKeyId, c.firstActorId))
        compositionProfile = if (appId == LocalMasterSdkProfileV1.appId(c.scope)) LocalMasterSdkProfileV1
            else LocalTrainingSdkProfileV1.forAppId(appId, c.scope)
                ?: throw IllegalArgumentException("Master SDK AppId is outside its exact composition namespace")
        LocalDevicePairingProfileV2.validateAcquisitionText(appId.value)
        LocalDevicePairingProfileV2.validateAcquisitionText(exactDeviceName)
        requireAuthenticatedSdkTransportText(peerId, fingerprint, pairingQr)
    }
}

private fun encodeNativeMasterSdkOriginalV3(value: NativeMasterSdkOriginalFieldsV3): ByteArray = selfOwnedEncode(
    NATIVE_MASTER_SDK_ORIGINAL_DOMAIN_V3, LocalMasterSdkOriginalV3.MAXIMUM_ORIGINAL_BYTES,
) {
    string(LocalMasterSdkOriginalV3.PURPOSE)
    id(value.originalAcquisitionId)
    val allocation = LocalBranchInstallationWireV2.encodeAllocation(value.allocation)
    try { field(allocation) } finally { allocation.fill(0) }
    val target = SelfOwnedInstalledIdentityWireV2.encodeTarget(value.installedTarget.target)
    try { field(target) } finally { target.fill(0) }
    string(value.appId.value); string(value.peerId.value)
    string(value.fingerprint.value); string(value.pairingQr); string(value.exactDeviceName)
}

private fun decodeNativeMasterSdkOriginalV3(bytes: ByteArray): NativeMasterSdkOriginalFieldsV3 = selfOwnedDecode(
    bytes, NATIVE_MASTER_SDK_ORIGINAL_DOMAIN_V3,
) {
    require(string(128) == LocalMasterSdkOriginalV3.PURPOSE)
    val acquisition = id()
    val allocationBytes = field(LocalBranchInstallationWireV2.MAXIMUM_ALLOCATION_BYTES)
    val allocation = try { requireNotNull(LocalBranchInstallationWireV2.decodeAllocation(allocationBytes)) }
        finally { allocationBytes.fill(0) }
    val targetBytes = field(SelfOwnedInstalledIdentityProfileV2.MAXIMUM_TARGET_BYTES)
    val target = try {
        val decoded = SelfOwnedInstalledIdentityWireV2.decodeTarget(targetBytes)
        require(decoded is SelfOwnedInstalledIdentityResultV2.Data)
        val iosTarget = requireNotNull(decoded.value as? SelfOwnedIosActiveAppIdentityV2)
        SelfOwnedIosInstalledTargetBindingV1(iosTarget)
    } finally { targetBytes.fill(0) }
    NativeMasterSdkOriginalFieldsV3(
        acquisition,
        allocation,
        target,
        AppId(string(LocalDevicePairingProfileV2.MAXIMUM_SDK_APP_ID_BYTES)),
        PeerId(string(58)),
        PeerFingerprint(string(57)),
        string(125),
        string(LocalDevicePairingProfileV2.MAXIMUM_SDK_APP_ID_BYTES),
    )
}
