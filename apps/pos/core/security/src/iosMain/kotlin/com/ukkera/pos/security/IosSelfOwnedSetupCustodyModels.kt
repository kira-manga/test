package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSUserDomainMask

internal val iosSetupCustodyJson: Json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

@OptIn(ExperimentalForeignApi::class)
internal fun iosSetupApplicationSupportBasePath(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    ) ?: error("iOS NSApplicationSupportDirectory unavailable")
    return requireNotNull(url.path) { "iOS NSApplicationSupportDirectory path unavailable" }.trimEnd('/')
}

@OptIn(ExperimentalForeignApi::class)
internal fun iosSetupEnsureSubdirectory(parent: String, child: String): String {
    val path = "${parent.trimEnd('/')}/$child"
    val ok = NSFileManager.defaultManager.createDirectoryAtPath(
        path = path,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    check(ok) { "Failed to create iOS private custody subdirectory" }
    return path
}

internal fun iosSetupSubdirectoryExists(parent: String, child: String): Boolean {
    val path = "${parent.trimEnd('/')}/$child"
    return NSFileManager.defaultManager.fileExistsAtPath(path)
}

@OptIn(ExperimentalForeignApi::class)
internal fun resolveIosCustodyKeyId(
    lease: IosPrivateNamespaceLease,
    keyRefFile: String,
    existingStateFile: String,
    composition: SelfOwnedIosCompositionNamespaceV1,
    legacyLane: String,
    allowCreate: Boolean,
): DomainId {
    val existingRef = lease.readFile(keyRefFile, 128)
    if (existingRef != null) {
        val text = existingRef.decodeToString().trim()
        return DomainId(text)
    }
    val hasLegacyState = lease.readFile(existingStateFile, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES) != null
    if (hasLegacyState || !allowCreate) {
        return iosProfileKeyId(composition, legacyLane)
    }
    val fresh = DomainId.random()
    val bytes = fresh.value.encodeToByteArray()
    try {
        lease.replaceFileAtomic(keyRefFile, bytes, 128)
    } finally {
        bytes.fill(0)
    }
    return fresh
}

public fun iosProfileKeyId(composition: SelfOwnedIosCompositionNamespaceV1, lane: String): DomainId {
    val digest = sha256("ukkera.ios.key-id.v1|${composition.directoryLabel}|$lane".encodeToByteArray()).value
    val uuid = buildString(36) {
        append(digest.substring(0, 8)); append('-')
        append(digest.substring(8, 12)); append("-4")
        append(digest.substring(13, 16)); append("-8")
        append(digest.substring(17, 20)); append('-')
        append(digest.substring(20, 32))
    }
    return DomainId(uuid)
}

@Serializable
internal data class IosStoredPasswordHashV1(
    val algorithm: String,
    val iterations: Int,
    val saltHex: String,
    val verifierHex: String,
    val pepperKeyId: String,
)

@Serializable
internal data class IosProvisionerPersistedStateV1(
    val version: Int = 1,
    val rootId: String,
    val rootKeyId: String,
    val organizationId: String,
    val companyId: String,
    val installerId: String,
    val issuerId: String,
    val issuerKeyId: String,
    val foundingActionId: String,
    val headAuthorityId: String,
    val headEnrollmentId: String,
    val headInstallationKeyId: String,
    val companyName: String,
    val responsiblePersonName: String,
    val installerLogin: String,
    val headName: String,
    val headLogin: String,
    val protection: String,
    val rootPublicPointHex: String,
    val issuerPublicPointHex: String,
    val headPublicPointHex: String,
    val rootFingerprint: String,
    val foundingBodyDigestHex: String,
    val enrollmentRetained: Boolean,
    val issuanceEnabled: Boolean,
    val headEnabled: Boolean,
    val policyIssuanceEnabled: Boolean,
    val installationIssuanceEnabled: Boolean,
    val installerPassword: IosStoredPasswordHashV1? = null,
    val headPassword: IosStoredPasswordHashV1? = null,
    val rootDocumentHex: String? = null,
    val delegationDocumentHex: String? = null,
    val branchActionId: String? = null,
    val branchName: String? = null,
    val coordinatesIds: List<String>? = null,
    val preparationDocumentHex: String? = null,
    val acknowledgedReceiptDigestHex: String? = null,
    val acknowledgedSignedAckHex: String? = null,
    val headFailedAttempts: Int = 0,
    val headCooldownMillis: Long = 0L,
    val headNextAllowedElapsedMillis: Long = 0L,
    val headThrottleBootUuid: String? = null,
    val headAccountRevision: Long = 0L,
    val headCredentialRevision: Long = 0L,
    val headPolicyRevision: Long = 0L,
    val headInstallationRevision: Long = 0L,
)

@Serializable
internal data class IosTargetBindingPersistedStateV1(
    val version: Int = 1,
    val coordinatesIds: List<String>,
    val branchName: String,
    val protection: String,
    val rootId: String,
    val rootKeyId: String,
    val organizationId: String,
    val companyId: String,
    val companyName: String,
    val rootFingerprint: String,
    val rootPublicPointHex: String,
    val rootDocumentHex: String,
    val delegationDocumentHex: String,
    val preparationDocumentHex: String,
    val foundingActionId: String,
    val foundingBodyDigestHex: String,
    val headAuthorityId: String,
    val headEnrollmentId: String,
    val headInstallationKeyId: String,
    val headPublicPointHex: String,
    val headName: String,
    val headLogin: String,
    val targetPublicPointHex: String,
    val targetSigningFingerprint: String,
    val bindingBodyHex: String,
    val bindingSignatureHex: String,
    val bindingWireDigestHex: String,
    val storageKeySecurity: String,
    val newCeremoniesAllowed: Boolean,
)

@Serializable
internal data class IosTargetAckPersistedStateV1(
    val version: Int = 1,
    val receiptWireHex: String,
    val receiptDigestHex: String,
    val signedAckWireHex: String,
    val signedAckDigestHex: String,
    val targetAckSignatureHex: String,
    val acknowledgedAtEpochMillis: Long,
)

/**
 * Genuine iOS Client-only device pairing target persisted state (E3-033 / #436).
 * Owns ONLY Client-side private namespace, Keychain SDK identity, and approved Master pin;
 * never creates or touches a Master Room database.
 */
@Serializable
internal data class IosClientPairingPersistedStateV1(
    val version: Int = 1,
    val scopeIds: List<String>,
    val deviceId: String,
    val allocationId: String,
    val originalPairingActionId: String,
    val appId: String,
    val deviceName: String,
    val clientPeerId: String,
    val clientFingerprint: String,
    val approvedMasterDeviceId: String? = null,
    val approvedMasterPeerId: String? = null,
    val approvedMasterFingerprint: String? = null,
    val approvedMasterDeviceName: String? = null,
)

/** Verified persisted explicit native issuer ACK record read back from iOS target custody (#447). */
public class IosRecordedOriginalAcknowledgementV1 internal constructor(
    public val receipt: LocalBranchInstallationReceiptV2,
    signedAckWireBytes: ByteArray,
    public val signedAcknowledgementDigest: PayloadDigest,
    public val acknowledgedAtEpochMillis: Long,
) {
    private val ackBytes = signedAckWireBytes.copyOf()
    public fun copySignedAcknowledgementWireBytes(): ByteArray = ackBytes.copyOf()
    override fun toString(): String = "IosRecordedOriginalAcknowledgementV1([REDACTED])"
}

internal fun encodeIosAllocationCoordinates(c: SelfOwnedAllocationCoordinatesV1): List<String> = listOf(
    c.allocationId.value,
    c.scope.organizationId.value,
    c.scope.companyId.value,
    c.scope.branchId.value,
    c.installationId.value,
    c.assignmentId.value,
    c.deviceId.value,
    c.storageInstanceId.value,
    c.storageKeyId.value,
    c.pepperKeyId.value,
    c.targetSigningKeyId.value,
    c.firstActorId.value,
)

internal fun decodeIosAllocationCoordinates(ids: List<String>): SelfOwnedAllocationCoordinatesV1 {
    require(ids.size == 12) { "Expected 12 allocation coordinate IDs" }
    return SelfOwnedAllocationCoordinatesV1(
        allocationId = DomainId(ids[0]),
        scope = BranchScope(DomainId(ids[1]), DomainId(ids[2]), DomainId(ids[3])),
        installationId = DomainId(ids[4]),
        assignmentId = DomainId(ids[5]),
        deviceId = DomainId(ids[6]),
        storageInstanceId = DomainId(ids[7]),
        storageKeyId = DomainId(ids[8]),
        pepperKeyId = DomainId(ids[9]),
        targetSigningKeyId = DomainId(ids[10]),
        firstActorId = DomainId(ids[11]),
    )
}

internal fun sameIosAllocationCoordinates(
    a: SelfOwnedAllocationCoordinatesV1,
    b: SelfOwnedAllocationCoordinatesV1,
): Boolean = a.allocationId == b.allocationId &&
    a.scope == b.scope &&
    a.installationId == b.installationId &&
    a.assignmentId == b.assignmentId &&
    a.deviceId == b.deviceId &&
    a.storageInstanceId == b.storageInstanceId &&
    a.storageKeyId == b.storageKeyId &&
    a.pepperKeyId == b.pepperKeyId &&
    a.targetSigningKeyId == b.targetSigningKeyId &&
    a.firstActorId == b.firstActorId

internal fun iosSetupCompositionProfile(composition: SelfOwnedIosCompositionNamespaceV1): LocalCompositionSdkProfileV1 =
    when (composition.mode) {
        LocalSetupCompositionMode.LIVE -> LocalMasterSdkProfileV1
        LocalSetupCompositionMode.TRAINING -> LocalTrainingSdkProfileV1(requireNotNull(composition.trainingSlot))
    }

internal fun acceptProductionIosTargetBinding(
    expectedTarget: SelfOwnedIosActiveAppIdentityV2,
    allowEstablishMarker: Boolean,
): SelfOwnedInstalledIdentityResultV2<SelfOwnedIosInstalledTargetBindingV1> {
    if (allowEstablishMarker) {
        when (IosInstalledApplicationIdentity.captureMarker(expectedTarget)) {
            is SelfOwnedInstalledIdentityResultV2.Data -> Unit
            is SelfOwnedInstalledIdentityResultV2.Refused -> {
                val established = IosInstalledApplicationIdentity.establishMarkerForInstallation(expectedTarget)
                if (established is SelfOwnedInstalledIdentityResultV2.Refused) {
                    return established
                }
            }
        }
    }
    return IosInstalledApplicationIdentity.acceptActiveAppTargetBinding(expectedTarget)
}

internal inline fun <T> NSRecursiveLock.withRecursiveLock(block: () -> T): T {
    lock()
    return try { block() } finally { unlock() }
}
