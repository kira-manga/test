package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import kotlin.time.Clock

/**
 * Shared iOS native-custody P-256 DER <-> canonical low-S IEEE P1363 (64-byte) signature helpers
 * and hex/Base utilities used by iOS self-owned provisioner, target, and Master receipt custody
 * (#447, #436).
 */
internal object IosP256LowS {
    private val ORDER = hexToBytes("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551")
    private val HALF_ORDER = hexToBytes("7fffffff800000007fffffffffffffffde737d56d38bcf4279dce5617e3192a8")
    private val ZERO_32 = ByteArray(32)

    fun isCanonicalLowSP1363(sig: ByteArray): Boolean {
        if (sig.size != 64) return false
        val r = sig.copyOfRange(0, 32)
        val s = sig.copyOfRange(32, 64)
        return try {
            compareUnsigned(r, ZERO_32) > 0 &&
                compareUnsigned(r, ORDER) < 0 &&
                compareUnsigned(s, ZERO_32) > 0 &&
                compareUnsigned(s, HALF_ORDER) <= 0
        } finally {
            r.fill(0)
            s.fill(0)
        }
    }

    fun derToLowSP1363(der: ByteArray): ByteArray {
        require(der.size >= 8 && der[0] == 0x30.toByte()) { "Invalid ECDSA DER sequence" }
        var pos = 1
        val seqLen = readDerLength(der, pos)
        pos = seqLen.second
        require(pos + seqLen.first == der.size) { "Truncated ECDSA DER sequence" }
        require(der[pos] == 0x02.toByte()) { "Missing DER integer R" }
        pos += 1
        val rLen = readDerLength(der, pos)
        pos = rLen.second
        val rBytes = der.copyOfRange(pos, pos + rLen.first)
        pos += rLen.first
        require(der[pos] == 0x02.toByte()) { "Missing DER integer S" }
        pos += 1
        val sLen = readDerLength(der, pos)
        pos = sLen.second
        val sBytes = der.copyOfRange(pos, pos + sLen.first)
        pos += sLen.first
        require(pos == der.size) { "Trailing bytes in ECDSA DER signature" }

        val r32 = toFixed32(rBytes)
        val rawS32 = toFixed32(sBytes)
        val lowS32 = if (compareUnsigned(rawS32, HALF_ORDER) > 0) subtractUnsigned(ORDER, rawS32) else rawS32
        val out = ByteArray(64)
        r32.copyInto(out, 0)
        lowS32.copyInto(out, 32)
        rBytes.fill(0); sBytes.fill(0); r32.fill(0); rawS32.fill(0)
        if (lowS32 !== rawS32) lowS32.fill(0)
        return out
    }

    fun p1363ToDer(sig: ByteArray): ByteArray {
        require(sig.size == 64) { "Expected 64-byte P-256 P1363 signature" }
        val rDer = encodeDerInteger(sig.copyOfRange(0, 32))
        val sDer = encodeDerInteger(sig.copyOfRange(32, 64))
        val total = rDer.size + sDer.size
        require(total <= 127)
        val out = ByteArray(2 + total)
        out[0] = 0x30.toByte()
        out[1] = total.toByte()
        rDer.copyInto(out, 2)
        sDer.copyInto(out, 2 + rDer.size)
        return out
    }

    private fun readDerLength(bytes: ByteArray, offset: Int): Pair<Int, Int> {
        val first = bytes[offset].toInt() and 0xff
        if (first < 0x80) return first to (offset + 1)
        val count = first and 0x7f
        require(count in 1..2) { "Unsupported DER length encoding" }
        var len = 0
        for (i in 0 until count) {
            len = (len shl 8) or (bytes[offset + 1 + i].toInt() and 0xff)
        }
        return len to (offset + 1 + count)
    }

    private fun toFixed32(integer: ByteArray): ByteArray {
        var start = 0
        while (start < integer.size && integer[start] == 0.toByte()) start += 1
        val len = integer.size - start
        require(len in 1..32) { "P-256 ECDSA component out of range ($len bytes)" }
        val out = ByteArray(32)
        integer.copyInto(out, destinationOffset = 32 - len, startIndex = start, endIndex = integer.size)
        return out
    }

    private fun encodeDerInteger(fixed32: ByteArray): ByteArray {
        var start = 0
        while (start < fixed32.size - 1 && fixed32[start] == 0.toByte()) start += 1
        val needsSignPad = (fixed32[start].toInt() and 0x80) != 0
        val bodyLen = (fixed32.size - start) + if (needsSignPad) 1 else 0
        val out = ByteArray(2 + bodyLen)
        out[0] = 0x02.toByte()
        out[1] = bodyLen.toByte()
        var dst = 2
        if (needsSignPad) out[dst++] = 0
        fixed32.copyInto(out, dst, start, fixed32.size)
        return out
    }

    private fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until 32) {
            val x = a[i].toInt() and 0xff
            val y = b[i].toInt() and 0xff
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun subtractUnsigned(a: ByteArray, b: ByteArray): ByteArray {
        val out = ByteArray(32)
        var borrow = 0
        for (i in 31 downTo 0) {
            val diff = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff) - borrow
            if (diff < 0) {
                out[i] = (diff + 256).toByte()
                borrow = 1
            } else {
                out[i] = diff.toByte()
                borrow = 0
            }
        }
        require(borrow == 0)
        return out
    }

    fun bytesToHex(bytes: ByteArray): String {
        val alphabet = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val v = b.toInt() and 0xff
                append(alphabet[v ushr 4])
                append(alphabet[v and 0x0f])
            }
        }
    }

    fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Odd hex length" }
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
        }
        return out
    }
}

private val iosSetupJson = Json { ignoreUnknownKeys = false; encodeDefaults = true }

@OptIn(ExperimentalForeignApi::class)
private fun iosApplicationSupportBasePath(): String {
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
private fun iosEnsureSubdirectory(parent: String, child: String): String {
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

private fun iosSubdirectoryExists(parent: String, child: String): Boolean {
    val path = "${parent.trimEnd('/')}/$child"
    return NSFileManager.defaultManager.fileExistsAtPath(path)
}

@OptIn(ExperimentalForeignApi::class)
private fun resolveIosCustodyKeyId(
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
private data class IosTargetAckPersistedStateV1(
    val version: Int = 1,
    val receiptWireHex: String,
    val receiptDigestHex: String,
    val signedAckWireHex: String,
    val signedAckDigestHex: String,
    val targetAckSignatureHex: String,
    val acknowledgedAtEpochMillis: Long,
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

private fun encodeCoordinatesList(c: SelfOwnedAllocationCoordinatesV1): List<String> = listOf(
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

private fun decodeCoordinatesList(ids: List<String>): SelfOwnedAllocationCoordinatesV1 {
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

private fun sameAllocationCoordinates(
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

private fun iosCompositionProfile(composition: SelfOwnedIosCompositionNamespaceV1): LocalCompositionSdkProfileV1 =
    when (composition.mode) {
        LocalSetupCompositionMode.LIVE -> LocalMasterSdkProfileV1
        LocalSetupCompositionMode.TRAINING -> LocalTrainingSdkProfileV1(requireNotNull(composition.trainingSlot))
    }

private fun signDocumentP1363(key: IosSelfOwnedSigningKey, domain: String, payload: ByteArray): ByteArray {
    val der = when (domain) {
        SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN -> key.signBindingBody(payload)
        SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN -> key.signJournalRecord(payload)
        SelfOwnedIosNativeProfileV1.SDK_ASSOCIATION_DOMAIN -> key.signSdkAssociation(payload)
        else -> error("Unsupported iOS signing domain")
    }
    val p1363 = IosP256LowS.derToLowSP1363(der)
    check(key.verifyDomainSeparated(domain, payload, IosP256LowS.p1363ToDer(p1363))) {
        "iOS low-S signature self-verification failed"
    }
    return p1363
}

private fun acceptProductionIosTargetBinding(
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

/**
 * Genuine iOS local provisioner acquisition (E3-034 / #447, #436).
 *
 * Production entry points observe [IosInstalledApplicationIdentity.acceptActiveAppTargetBinding]
 * (refusing iOS Simulator / unverified binaries) and place custody strictly inside OS Application
 * Support. Simulator-fixture entry points bind a synthetic container base and always stamp
 * `isSimulatorFixture = true` while exercising genuine Apple Keychain keys, POSIX/APFS namespace
 * locking, and CryptoKit.
 */
@OptIn(ExperimentalForeignApi::class)
public object IosSelfOwnedEnrollmentSource {
    private const val LANE_DIR = "provisioner-v1"
    private const val STATE_FILE = "ios-provisioner-state.enc"
    private const val STATE_KEY_REF_FILE = "ios-prov-state.keyref"
    private const val PEPPER_KEY_REF_FILE = "ios-prov-pepper.keyref"
    private const val AAD_PREFIX = "ukkera.ios.provisioner.state/v1|"
    private val activeLock = NSRecursiveLock()
    private val activeProvisioners = mutableMapOf<String, IosLocalProvisionerV1?>()

    /** Production preparation/open; refuses simulator or unverified app code signature. */
    public suspend fun open(
        composition: SelfOwnedIosCompositionNamespaceV1,
        expectedTarget: SelfOwnedIosActiveAppIdentityV2,
        originalOnly: Boolean = false,
    ): LocalProvisionerOpenResult {
        val accepted = when (val result = acceptProductionIosTargetBinding(expectedTarget, allowEstablishMarker = !originalOnly)) {
            is SelfOwnedInstalledIdentityResultV2.Data -> result.value
            is SelfOwnedInstalledIdentityResultV2.Refused ->
                return LocalProvisionerOpenResult.Unavailable(
                    if (result.code == SelfOwnedInstalledIdentityRefusalV2.REFUSE_UNSUPPORTED_CONTEXT) {
                        SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM
                    } else {
                        SelfOwnedInstallationFailureV1.INVALID_APPLICATION
                    },
                )
        }
        return openInternal(
            composition = composition,
            targetBinding = accepted,
            containerBase = iosApplicationSupportBasePath(),
            appIdGroup = expectedTarget.appIdGroup,
            originalOnly = originalOnly,
            isSimulatorFixture = false,
        )
    }

    /** Simulator-fixture entry point; always marks `isSimulatorFixture = true`, never accepted by production admission (#462). */
    public suspend fun openForSimulatorFixture(
        composition: SelfOwnedIosCompositionNamespaceV1,
        expectedTarget: SelfOwnedIosActiveAppIdentityV2,
        containerBase: String,
        originalOnly: Boolean,
    ): LocalProvisionerOpenResult {
        check(!iosInstalledIdentityPhysicalDeviceTarget) {
            "iOS simulator fixture enrollment source is refused on physical iOS targets"
        }
        val targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget)
        return openInternal(
            composition = composition,
            targetBinding = targetBinding,
            containerBase = containerBase,
            appIdGroup = null,
            originalOnly = originalOnly,
            isSimulatorFixture = true,
        )
    }

    private fun openInternal(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        originalOnly: Boolean,
        isSimulatorFixture: Boolean,
    ): LocalProvisionerOpenResult {
        val slotKey = "$containerBase|${composition.directoryLabel}|$LANE_DIR"
        activeLock.lock()
        val acquiredSlot = try {
            if (slotKey in activeProvisioners) false else { activeProvisioners[slotKey] = null; true }
        } finally { activeLock.unlock() }
        if (!acquiredSlot) return LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.BUSY)

        var lease: IosPrivateNamespaceLease? = null
        var stateKey: IosSelfOwnedStorageKey? = null
        var pepperKey: IosSelfOwnedStorageKey? = null
        try {
            val laneParent = if (originalOnly) {
                if (!iosSubdirectoryExists(containerBase, LANE_DIR)) {
                    releaseSlot(slotKey)
                    return LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                "${containerBase.trimEnd('/')}/$LANE_DIR"
            } else {
                iosEnsureSubdirectory(containerBase, LANE_DIR)
            }
            val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
            lease = try {
                IosPrivateNamespaceLease.openExisting(
                    expectedTarget = targetBinding.target,
                    composition = composition,
                    containerBase = laneParent,
                    requireObservedFileProtection = requireProtection,
                )
            } catch (_: Throwable) {
                if (originalOnly) {
                    releaseSlot(slotKey)
                    return LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                IosPrivateNamespaceLease.createNew(
                    expectedTarget = targetBinding.target,
                    composition = composition,
                    containerBase = laneParent,
                    requireObservedFileProtection = requireProtection,
                )
            }

            val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
            val stateKeyId = resolveIosCustodyKeyId(
                lease = lease,
                keyRefFile = STATE_KEY_REF_FILE,
                existingStateFile = STATE_FILE,
                composition = composition,
                legacyLane = "prov-state-$keySalt",
                allowCreate = !originalOnly,
            )
            val pepperKeyId = resolveIosCustodyKeyId(
                lease = lease,
                keyRefFile = PEPPER_KEY_REF_FILE,
                existingStateFile = STATE_FILE,
                composition = composition,
                legacyLane = "prov-pepper-$keySalt",
                allowCreate = !originalOnly,
            )
            val statePurpose = "ios-prov-s-$keySalt"
            val pepperPurpose = "ios-prov-p-$keySalt"
            stateKey = openOrCreateStorageKey(composition, statePurpose, stateKeyId, appIdGroup, allowCreate = !originalOnly)
            pepperKey = openOrCreateStorageKey(composition, pepperPurpose, pepperKeyId, appIdGroup, allowCreate = !originalOnly)

            val provisioner = IosLocalProvisionerV1(
                composition = composition,
                targetBinding = targetBinding,
                lease = lease,
                stateKey = stateKey,
                pepperKey = pepperKey,
                pepperKeyId = pepperKeyId,
                appIdGroup = appIdGroup,
                isSimulatorFixture = isSimulatorFixture,
                onConfirmedClose = { releaseSlot(slotKey) },
            )
            activeLock.lock()
            try { activeProvisioners[slotKey] = provisioner } finally { activeLock.unlock() }
            return LocalProvisionerOpenResult.Opened(provisioner)
        } catch (entitlement: IosKeychainEntitlementUnavailableException) {
            runCatching { pepperKey?.close() }
            runCatching { stateKey?.close() }
            runCatching { lease?.close() }
            releaseSlot(slotKey)
            throw entitlement
        } catch (_: Throwable) {
            runCatching { pepperKey?.close() }
            runCatching { stateKey?.close() }
            runCatching { lease?.close() }
            releaseSlot(slotKey)
            return LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    private fun releaseSlot(slotKey: String) {
        activeLock.lock()
        try { activeProvisioners.remove(slotKey) } finally { activeLock.unlock() }
    }

    /**
     * Executes [block] against the provisioner custody lane, reusing any open [IosLocalProvisionerV1]
     * in this process under its [NSRecursiveLock] to avoid POSIX `flock(LOCK_EX | LOCK_NB)`
     * self-contention while keeping clean open/close isolation when the provisioner is closed.
     */
    private fun <T> withProvisionerLane(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        needPepper: Boolean,
        onMissingLane: () -> T,
        block: (IosPrivateNamespaceLease, IosSelfOwnedStorageKey, IosSelfOwnedStorageKey?, DomainId) -> T,
    ): T {
        val slotKey = "$containerBase|${composition.directoryLabel}|$LANE_DIR"
        activeLock.lock()
        val live = try { activeProvisioners[slotKey] } finally { activeLock.unlock() }
        if (live != null) {
            val borrowed = live.tryBorrowLane(block)
            if (borrowed != null) return borrowed.value
        }
        val laneParent = "${containerBase.trimEnd('/')}/$LANE_DIR"
        if (!iosSubdirectoryExists(containerBase, LANE_DIR)) return onMissingLane()
        val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
        val lease = IosPrivateNamespaceLease.openExisting(
            expectedTarget = targetBinding.target,
            composition = composition,
            containerBase = laneParent,
            requireObservedFileProtection = requireProtection,
        )
        var stateKey: IosSelfOwnedStorageKey? = null
        var pepperKey: IosSelfOwnedStorageKey? = null
        try {
            val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
            val stateKeyId = resolveIosCustodyKeyId(
                lease = lease,
                keyRefFile = STATE_KEY_REF_FILE,
                existingStateFile = STATE_FILE,
                composition = composition,
                legacyLane = "prov-state-$keySalt",
                allowCreate = false,
            )
            val pepperKeyId = resolveIosCustodyKeyId(
                lease = lease,
                keyRefFile = PEPPER_KEY_REF_FILE,
                existingStateFile = STATE_FILE,
                composition = composition,
                legacyLane = "prov-pepper-$keySalt",
                allowCreate = false,
            )
            stateKey = IosSelfOwnedStorageKey.reopenExistingOnly(composition, "ios-prov-s-$keySalt", stateKeyId, appIdGroup)
            if (needPepper) {
                pepperKey = IosSelfOwnedStorageKey.reopenExistingOnly(composition, "ios-prov-p-$keySalt", pepperKeyId, appIdGroup)
            }
            return block(lease, stateKey, pepperKey, pepperKeyId)
        } finally {
            var closeError: Throwable? = null
            fun closeStep(stepBlock: () -> Unit) {
                runCatching(stepBlock).onFailure { err ->
                    val existing = closeError
                    if (existing == null) closeError = err else if (existing !== err) existing.addSuppressed(err)
                }
            }
            closeStep { pepperKey?.close() }
            closeStep { stateKey?.close() }
            closeStep { lease.close() }
            if (closeError != null) throw closeError
        }
    }

    private fun openOrCreateStorageKey(
        composition: SelfOwnedIosCompositionNamespaceV1,
        purpose: String,
        keyId: DomainId,
        appIdGroup: String?,
        allowCreate: Boolean,
    ): IosSelfOwnedStorageKey {
        return try {
            IosSelfOwnedStorageKey.reopenExistingOnly(composition, purpose, keyId, appIdGroup)
        } catch (entitlement: IosKeychainEntitlementUnavailableException) {
            throw entitlement
        } catch (missing: Throwable) {
            if (!allowCreate) throw missing
            IosSelfOwnedStorageKey.createNew(composition, purpose, keyId, appIdGroup)
        }
    }

    /** Reads the verified iOS preparation packet and company authority credentials for target preparation. */
    internal fun readPersistedPreparationForTarget(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
    ): IosPreparedCompanyAndBranchBundle? = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = false,
        onMissingLane = { null },
    ) { lease, stateKey, _, _ ->
        val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
        val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES) ?: return@withProvisionerLane null
        val plain = stateKey.open(sealed, aad)
        val state = try {
            iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
        val prepHex = state.preparationDocumentHex ?: return@withProvisionerLane null
        val rootHex = state.rootDocumentHex ?: return@withProvisionerLane null
        val delHex = state.delegationDocumentHex ?: return@withProvisionerLane null
        val coordIds = state.coordinatesIds ?: return@withProvisionerLane null
        val branchName = state.branchName ?: return@withProvisionerLane null
        IosPreparedCompanyAndBranchBundle(
            state = state,
            coordinates = decodeCoordinatesList(coordIds),
            branchName = branchName,
            rootDocBytes = IosP256LowS.hexToBytes(rootHex),
            delegationDocBytes = IosP256LowS.hexToBytes(delHex),
            preparationDocBytes = IosP256LowS.hexToBytes(prepHex),
        )
    }

    /** Verifies head credentials and produces the real signed human approval / root ACK via the persisted provisioner. */
    internal fun verifyHeadAndSignApproval(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        headLogin: String,
        headSecret: CharArray,
        approvalFrame: LocalInstallationApprovalFrameV2,
    ): LocalInstallationSignedApprovalV2? = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = true,
        onMissingLane = { null },
    ) { lease, stateKey, pepperKey, pepperKeyId ->
        val actualPepper = checkNotNull(pepperKey)
        var headSigningKey: IosSelfOwnedSigningKey? = null
        try {
            val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
            val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES) ?: return@withProvisionerLane null
            val plain = stateKey.open(sealed, aad)
            val state = try {
                iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
            } finally { plain.fill(0) }
            if (!state.enrollmentRetained || !state.headEnabled || !state.installationIssuanceEnabled) return@withProvisionerLane null
            if (state.headLogin != headLogin) return@withProvisionerLane null
            val storedHash = state.headPassword ?: return@withProvisionerLane null
            if (!verifyStoredPassword(actualPepper, pepperKeyId, storedHash, headSecret)) return@withProvisionerLane null
            val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
            headSigningKey = IosSelfOwnedSigningKey.reopenExistingOnly(
                binding = IosSelfOwnedSigningKeyBinding(
                    composition = composition,
                    rootId = DomainId(state.rootId),
                    signingKeyId = DomainId(state.headInstallationKeyId),
                    appIdGroup = appIdGroup,
                ),
                protection = protection,
                expectedPublicPoint = IosP256LowS.hexToBytes(state.headPublicPointHex),
            )
            val frameBytes = approvalFrame.copyWireBytes()
            val sig = try {
                signDocumentP1363(headSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, frameBytes)
            } finally { frameBytes.fill(0) }
            LocalBranchInstallationWireV2.signedApproval(approvalFrame, sig)
        } finally {
            headSigningKey?.close()
        }
    }

    /** Produces the real root-signed commit acknowledgement and records it in the provisioner state. */
    internal fun signAndPersistRootAcknowledgement(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        ackFrame: LocalInstallationCommitAcknowledgementV2,
    ): LocalInstallationSignedAcknowledgementV2? = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = false,
        onMissingLane = { null },
    ) { lease, stateKey, _, _ ->
        var rootSigningKey: IosSelfOwnedSigningKey? = null
        try {
            val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
            val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES) ?: return@withProvisionerLane null
            val plain = stateKey.open(sealed, aad)
            val state = try {
                iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
            } finally { plain.fill(0) }
            if (!state.enrollmentRetained) return@withProvisionerLane null
            val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
            rootSigningKey = IosSelfOwnedSigningKey.reopenExistingOnly(
                binding = IosSelfOwnedSigningKeyBinding(
                    composition = composition,
                    rootId = DomainId(state.rootId),
                    signingKeyId = DomainId(state.rootKeyId),
                    appIdGroup = appIdGroup,
                ),
                protection = protection,
                expectedPublicPoint = IosP256LowS.hexToBytes(state.rootPublicPointHex),
            )
            val frameBytes = ackFrame.copyWireBytes()
            val sig = try {
                signDocumentP1363(rootSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, frameBytes)
            } finally { frameBytes.fill(0) }
            val signedAck = LocalBranchInstallationWireV2.signedAcknowledgement(ackFrame, sig)
            val signedAckBytes = signedAck.copyWireBytes()
            val updated = try {
                state.copy(
                    acknowledgedReceiptDigestHex = ackFrame.receiptDigest.value,
                    acknowledgedSignedAckHex = IosP256LowS.bytesToHex(signedAckBytes),
                )
            } finally { signedAckBytes.fill(0) }
            val encoded = iosSetupJson.encodeToString(updated).encodeToByteArray()
            try {
                val nextSealed = stateKey.seal(encoded, aad)
                lease.replaceFileAtomic(STATE_FILE, nextSealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            } finally { encoded.fill(0) }
            signedAck
        } finally {
            rootSigningKey?.close()
        }
    }

    /** Reads verified company founding/head snapshot for genuine iOS business publication custody. */
    internal fun readCompanyPublicationSnapshot(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
    ): IosCompanyPublicationSnapshot? = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = false,
        onMissingLane = { null },
    ) { lease, stateKey, _, _ ->
        val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
        val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES) ?: return@withProvisionerLane null
        val plain = stateKey.open(sealed, aad)
        val state = try {
            iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
        if (!state.enrollmentRetained) return@withProvisionerLane null
        val storedHead = state.headPassword ?: return@withProvisionerLane null
        val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
        val rootId = DomainId(state.rootId)
        val rootKeyId = DomainId(state.rootKeyId)
        val issuerKeyId = DomainId(state.issuerKeyId)
        val headInstallKeyId = DomainId(state.headInstallationKeyId)
        val organizationId = DomainId(state.organizationId)
        val companyId = DomainId(state.companyId)
        val issuerId = DomainId(state.issuerId)
        val foundingActionId = DomainId(state.foundingActionId)
        val headAuthorityId = DomainId(state.headAuthorityId)
        val headEnrollmentId = DomainId(state.headEnrollmentId)
        val installerId = DomainId(state.installerId)
        val facts = SelfOwnedCompanyFactsV1(
            companyName = state.companyName,
            responsiblePersonName = state.responsiblePersonName,
            installerLogin = state.installerLogin,
            protection = protection,
        )
        val foundingView = SelfOwnedCompanyFoundingView(
            rootId = rootId,
            actionId = foundingActionId,
            organizationId = organizationId,
            companyId = companyId,
            issuerId = issuerId,
            facts = facts,
            keyIds = mapOf(
                SelfOwnedNativeKeyRoleV1.ROOT to rootKeyId,
                SelfOwnedNativeKeyRoleV1.ISSUER to issuerKeyId,
            ),
        )
        val allIds = listOf(
            rootId, rootKeyId, issuerId, issuerKeyId, foundingActionId,
            organizationId, companyId, installerId, headAuthorityId, headEnrollmentId, headInstallKeyId,
        )
        val bootstrap = SelfOwnedCompanyBootstrapView(
            original = foundingView,
            headAuthorityId = headAuthorityId,
            headEnrollmentId = headEnrollmentId,
            headName = state.headName,
            headLogin = state.headLogin,
            ids = allIds,
        )
        val rawSalt = IosP256LowS.hexToBytes(storedHead.saltHex)
        val rawVerifier = IosP256LowS.hexToBytes(storedHead.verifierHex)
        val salt32 = try {
            if (rawSalt.size == 32) rawSalt.copyOf() else IosP256LowS.hexToBytes(sha256(rawSalt).value)
        } finally { rawSalt.fill(0) }
        val verifier32 = try {
            if (rawVerifier.size == 32) rawVerifier.copyOf() else IosP256LowS.hexToBytes(sha256(rawVerifier).value)
        } finally { rawVerifier.fill(0) }
        val failedAttempts = state.headFailedAttempts.coerceIn(0, SelfOwnedInstallationProfileV1.MAXIMUM_FAILED_ATTEMPTS)
        val cooldown = if (failedAttempts == 0) 0L else state.headCooldownMillis.coerceIn(1L, SelfOwnedInstallationProfileV1.MAXIMUM_COOLDOWN_MILLIS)
        val headAccount = try {
            LocalCompanyHeadAccountV1(
                headAuthorityId = headAuthorityId,
                headEnrollmentId = headEnrollmentId,
                name = state.headName,
                login = state.headLogin,
                accountRevision = 0L,
                credentialRevision = 0L,
                enabled = state.headEnabled,
                policyRevision = 0L,
                policyEnabled = state.headEnabled && state.policyIssuanceEnabled,
                installationRevision = 0L,
                installationEnabled = state.headEnabled && state.installationIssuanceEnabled,
                salt = SelfOwnedOctetsV1(salt32),
                verifier = SelfOwnedOctetsV1(verifier32),
                failedAttempts = failedAttempts,
                reservationId = null,
                throttleBoot = 0,
                nextAllowedElapsedMillis = state.headNextAllowedElapsedMillis.coerceAtLeast(0L),
                cooldownMillis = cooldown,
            )
        } finally {
            salt32.fill(0)
            verifier32.fill(0)
        }
        IosCompanyPublicationSnapshot(
            bootstrap = bootstrap,
            head = headAccount,
            rootKeyId = rootKeyId,
            rootPublicPointHex = state.rootPublicPointHex,
            rootFingerprint = state.rootFingerprint,
            protection = protection,
        )
    }

    /**
     * Independently verifies named company-head login + password against persisted iOS provisioner
     * custody with durable pre-PBKDF2 failure throttling and cross-boot cooldown re-arming.
     * Returns `null` on authenticated match, or the exact [SelfOwnedInstallationFailureV1] refusal.
     */
    internal fun verifyHeadCredentialsForPublication(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        headLogin: String,
        headSecret: CharArray,
        bootSession: IosOriginalBootSession,
    ): SelfOwnedInstallationFailureV1? = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = true,
        onMissingLane = { SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE },
    ) { lease, stateKey, pepperKey, pepperKeyId ->
        val actualPepper = checkNotNull(pepperKey)
        verifyHeadCredentialsInLane(
            composition = composition,
            targetBinding = targetBinding,
            lease = lease,
            stateKey = stateKey,
            pepperKey = actualPepper,
            pepperKeyId = pepperKeyId,
            headLogin = headLogin,
            headSecret = headSecret,
            bootSession = bootSession,
        ).first
    }

    private fun verifyHeadCredentialsInLane(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        lease: IosPrivateNamespaceLease,
        stateKey: IosSelfOwnedStorageKey,
        pepperKey: IosSelfOwnedStorageKey,
        pepperKeyId: DomainId,
        headLogin: String,
        headSecret: CharArray,
        bootSession: IosOriginalBootSession,
    ): Pair<SelfOwnedInstallationFailureV1?, IosProvisionerPersistedStateV1?> {
        val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
        fun persist(updated: IosProvisionerPersistedStateV1) {
            val encoded = iosSetupJson.encodeToString(updated).encodeToByteArray()
            try {
                val nextSealed = stateKey.seal(encoded, aad)
                lease.replaceFileAtomic(STATE_FILE, nextSealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            } finally { encoded.fill(0) }
        }
        val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE to null
        val plain = stateKey.open(sealed, aad)
        var state = try {
            iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
        if (!state.enrollmentRetained) return SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE to null
        if (!state.headEnabled) return SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN to null
        val storedHash = state.headPassword ?: return SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE to null

        val currentBootUuid = bootSession.identity.bootSessionUuid
        val now = bootSession.elapsedMillis()
        if (state.headThrottleBootUuid != null && state.headThrottleBootUuid != currentBootUuid) {
            val rearmed = state.copy(
                headThrottleBootUuid = currentBootUuid,
                headNextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(now, state.headCooldownMillis),
            )
            persist(rearmed)
            state = rearmed
            if (state.headCooldownMillis > 0L) return SelfOwnedInstallationFailureV1.THROTTLED to null
        }
        if (bootSession.elapsedMillis() < state.headNextAllowedElapsedMillis) {
            return SelfOwnedInstallationFailureV1.THROTTLED to null
        }

        val failures = localNativeCredentialNextFailureCount(state.headFailedAttempts)
        val delay = localNativeCredentialFailureDelayMillis(failures)
        val penalized = state.copy(
            headFailedAttempts = failures,
            headCooldownMillis = delay,
            headThrottleBootUuid = currentBootUuid,
            headNextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(bootSession.elapsedMillis(), delay),
        )
        persist(penalized)

        val secretMatched = verifyStoredPassword(pepperKey, pepperKeyId, storedHash, headSecret)
        val matched = secretMatched && state.headLogin == headLogin
        val settled = if (matched) {
            penalized.copy(
                headFailedAttempts = 0,
                headCooldownMillis = 0L,
                headNextAllowedElapsedMillis = bootSession.elapsedMillis(),
            )
        } else {
            penalized.copy(
                headNextAllowedElapsedMillis = localNativeCredentialDeadlineMillis(bootSession.elapsedMillis(), delay),
            )
        }
        persist(settled)
        return if (matched) null to settled else SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED to null
    }

    /**
     * Authenticates the named company head with durable failure throttling without signing,
     * allowing ceremonies to persist write-ahead `SIGNING_INTENT` before invoking [signRootCanonical].
     */
    internal fun verifyHeadCredentialsForCeremony(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        headLogin: String,
        headSecret: CharArray,
        bootSession: IosOriginalBootSession,
    ): LocalCompanyAuthorityResult<Unit> = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = true,
        onMissingLane = {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        },
    ) { lease, stateKey, pepperKey, pepperKeyId ->
        val actualPepper = checkNotNull(pepperKey)
        val (refusal, verifiedState) = verifyHeadCredentialsInLane(
            composition = composition,
            targetBinding = targetBinding,
            lease = lease,
            stateKey = stateKey,
            pepperKey = actualPepper,
            pepperKeyId = pepperKeyId,
            headLogin = headLogin,
            headSecret = headSecret,
            bootSession = bootSession,
        )
        if (refusal != null || verifiedState == null) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                refusal ?: SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED,
            )
        } else {
            LocalCompanyAuthorityResult.Value(Unit)
        }
    }

    /**
     * Authenticates the named company head with durable failure throttling and signs a canonical
     * wire-spec ceremony endorsement message with the actual Keychain Company Root P-256 key.
     */
    internal fun authenticateHeadAndSignRootCanonical(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        headLogin: String,
        headSecret: CharArray,
        canonicalMessage: ByteArray,
        bootSession: IosOriginalBootSession,
    ): LocalCompanyAuthorityResult<ByteArray> = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = true,
        onMissingLane = {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        },
    ) { lease, stateKey, pepperKey, pepperKeyId ->
        val actualPepper = checkNotNull(pepperKey)
        val (refusal, verifiedState) = verifyHeadCredentialsInLane(
            composition = composition,
            targetBinding = targetBinding,
            lease = lease,
            stateKey = stateKey,
            pepperKey = actualPepper,
            pepperKeyId = pepperKeyId,
            headLogin = headLogin,
            headSecret = headSecret,
            bootSession = bootSession,
        )
        if (refusal != null || verifiedState == null) {
            return@withProvisionerLane LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                refusal ?: SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED,
            )
        }
        val protection = SelfOwnedKeyProtectionV1.valueOf(verifiedState.protection)
        val rootSigningKey = IosSelfOwnedSigningKey.reopenExistingOnly(
            binding = IosSelfOwnedSigningKeyBinding(
                composition = composition,
                rootId = DomainId(verifiedState.rootId),
                signingKeyId = DomainId(verifiedState.rootKeyId),
                appIdGroup = appIdGroup,
            ),
            protection = protection,
            expectedPublicPoint = IosP256LowS.hexToBytes(verifiedState.rootPublicPointHex),
        )
        try {
            val sig = rootSigningKey.signCanonicalLowSP1363(canonicalMessage)
            LocalCompanyAuthorityResult.Value(sig)
        } finally {
            rootSigningKey.close()
        }
    }

    /** Signs a canonical wire-spec terminal message (such as known-unsigned device-pairing retirement) with Company Root. */
    internal fun signRootCanonical(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        canonicalMessage: ByteArray,
    ): LocalCompanyAuthorityResult<ByteArray> = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = false,
        onMissingLane = {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        },
    ) { lease, stateKey, _, _ ->
        val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
        val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return@withProvisionerLane LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        val plain = stateKey.open(sealed, aad)
        val state = try {
            iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
        if (!state.enrollmentRetained || !state.headEnabled) {
            return@withProvisionerLane LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
            )
        }
        val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
        val rootSigningKey = IosSelfOwnedSigningKey.reopenExistingOnly(
            binding = IosSelfOwnedSigningKeyBinding(
                composition = composition,
                rootId = DomainId(state.rootId),
                signingKeyId = DomainId(state.rootKeyId),
                appIdGroup = appIdGroup,
            ),
            protection = protection,
            expectedPublicPoint = IosP256LowS.hexToBytes(state.rootPublicPointHex),
        )
        try {
            LocalCompanyAuthorityResult.Value(rootSigningKey.signCanonicalLowSP1363(canonicalMessage))
        } finally {
            rootSigningKey.close()
        }
    }

    /** Produces a real P-256 original company root endorsement signature for a business publication or catalog batch. */
    internal fun signRootEndorsementForPublication(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        endorsementMessage: ByteArray,
    ): ByteArray? = withProvisionerLane(
        composition = composition,
        targetBinding = targetBinding,
        containerBase = containerBase,
        appIdGroup = appIdGroup,
        isSimulatorFixture = isSimulatorFixture,
        needPepper = false,
        onMissingLane = { null },
    ) { lease, stateKey, _, _ ->
        var rootSigningKey: IosSelfOwnedSigningKey? = null
        try {
            val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
            val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES) ?: return@withProvisionerLane null
            val plain = stateKey.open(sealed, aad)
            val state = try {
                iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
            } finally { plain.fill(0) }
            if (!state.enrollmentRetained || !state.headEnabled) return@withProvisionerLane null
            val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
            rootSigningKey = IosSelfOwnedSigningKey.reopenExistingOnly(
                binding = IosSelfOwnedSigningKeyBinding(
                    composition = composition,
                    rootId = DomainId(state.rootId),
                    signingKeyId = DomainId(state.rootKeyId),
                    appIdGroup = appIdGroup,
                ),
                protection = protection,
                expectedPublicPoint = IosP256LowS.hexToBytes(state.rootPublicPointHex),
            )
            signDocumentP1363(rootSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, endorsementMessage)
        } finally {
            rootSigningKey?.close()
        }
    }

    private fun provisionerCredentialBinding(pepperKeyId: DomainId): CredentialBinding =
        CredentialBinding(BranchScope(pepperKeyId, pepperKeyId, pepperKeyId), pepperKeyId, Revision(0L))

    private fun deriveCredentialTagSync(
        pepperKey: IosSelfOwnedStorageKey,
        binding: CredentialBinding,
        iterations: Int,
        salt: ByteArray,
        secret: CharArray,
    ): ByteArray {
        val derived = ByteArray(32)
        return try {
            IosPasswordKeyDerivation.deriveIntoSync(secret, salt, iterations, derived)
            val header = (
                "ukkera-local-credential-v1\u0000" + binding.scope.organizationId.value + "\u0000" +
                    binding.scope.companyId.value + "\u0000" + binding.scope.branchId.value + "\u0000" +
                    binding.actorId.value + "\u0000" + binding.credentialRevision.value + "\u0000" +
                    iterations + "\u0000"
                ).encodeToByteArray()
            try {
                val message = header + salt + derived
                try {
                    pepperKey.hmacSha256Sync(message)
                } finally {
                    message.fill(0)
                }
            } finally {
                header.fill(0)
            }
        } finally {
            derived.fill(0)
        }
    }

    internal fun hashSecret(
        pepperKey: IosSelfOwnedStorageKey,
        pepperKeyId: DomainId,
        secret: CharArray,
    ): IosStoredPasswordHashV1 {
        check(validLocalPasswordInput(secret)) { "Invalid iOS provisioner credential input" }
        val params = PasswordHashParameters()
        val binding = provisionerCredentialBinding(pepperKeyId)
        val salt = ByteArray(16)
        val ownSecret = secret.copyOf()
        var tag: ByteArray? = null
        return try {
            IosLocalAuthenticationEntropy.fill(salt)
            tag = deriveCredentialTagSync(pepperKey, binding, params.iterations, salt, ownSecret)
            IosStoredPasswordHashV1(
                algorithm = "PBKDF2-HMAC-SHA256/POST-HMAC-SHA256/v1",
                iterations = params.iterations,
                saltHex = IosP256LowS.bytesToHex(salt),
                verifierHex = IosP256LowS.bytesToHex(tag),
                pepperKeyId = pepperKeyId.value,
            )
        } finally {
            ownSecret.fill('\u0000')
            salt.fill(0)
            tag?.fill(0)
        }
    }

    internal fun verifyStoredPassword(
        pepperKey: IosSelfOwnedStorageKey,
        pepperKeyId: DomainId,
        stored: IosStoredPasswordHashV1,
        candidate: CharArray,
    ): Boolean {
        if (
            stored.algorithm != "PBKDF2-HMAC-SHA256/POST-HMAC-SHA256/v1" ||
            stored.pepperKeyId != pepperKeyId.value ||
            !validLocalPasswordInput(candidate)
        ) return false
        val salt = IosP256LowS.hexToBytes(stored.saltHex)
        val expected = IosP256LowS.hexToBytes(stored.verifierHex)
        val ownCandidate = candidate.copyOf()
        val binding = provisionerCredentialBinding(pepperKeyId)
        var actual: ByteArray? = null
        return try {
            actual = deriveCredentialTagSync(pepperKey, binding, stored.iterations, salt, ownCandidate)
            equalLocalAccessDigests(expected, actual)
        } catch (_: Throwable) {
            false
        } finally {
            ownCandidate.fill('\u0000')
            salt.fill(0)
            expected.fill(0)
            actual?.fill(0)
        }
    }

    internal class IosPreparedCompanyAndBranchBundle(
        val state: IosProvisionerPersistedStateV1,
        val coordinates: SelfOwnedAllocationCoordinatesV1,
        val branchName: String,
        val rootDocBytes: ByteArray,
        val delegationDocBytes: ByteArray,
        val preparationDocBytes: ByteArray,
    )
}

@OptIn(ExperimentalForeignApi::class)
internal class IosLocalProvisionerV1(
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val targetBinding: SelfOwnedIosInstalledTargetBindingV1,
    private val lease: IosPrivateNamespaceLease,
    private val stateKey: IosSelfOwnedStorageKey,
    private val pepperKey: IosSelfOwnedStorageKey,
    private val pepperKeyId: DomainId,
    private val appIdGroup: String?,
    private val isSimulatorFixture: Boolean,
    private val onConfirmedClose: () -> Unit,
) : LocalProvisioner, LocalCompanyAuthority {
    private val gate = Mutex()
    private val laneSyncLock = NSRecursiveLock()
    private var closed = false
    private var issuanceDenied = false
    private var headDenied = false
    private val aad: ByteArray =
        "ukkera.ios.provisioner.state/v1|${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()

    internal class BorrowedResult<T>(val value: T)

    internal fun <T> tryBorrowLane(
        block: (IosPrivateNamespaceLease, IosSelfOwnedStorageKey, IosSelfOwnedStorageKey, DomainId) -> T,
    ): BorrowedResult<T>? = laneSyncLock.withRecursiveLock {
        if (closed) null else BorrowedResult(block(lease, stateKey, pepperKey, pepperKeyId))
    }

    override val companyAuthority: LocalCompanyAuthority get() = this
    override val issuesNativePreparationIosV1: Boolean get() = true

    private fun readStateLocked(): IosProvisionerPersistedStateV1? = laneSyncLock.withRecursiveLock {
        check(!closed) { "iOS provisioner is closed" }
        lease.assertContinuity()
        val sealed = lease.readFile("ios-provisioner-state.enc", SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return@withRecursiveLock null
        val plain = stateKey.open(sealed, aad)
        try {
            iosSetupJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
    }

    private fun writeStateLocked(state: IosProvisionerPersistedStateV1) = laneSyncLock.withRecursiveLock {
        check(!closed) { "iOS provisioner is closed" }
        lease.assertContinuity()
        val plain = iosSetupJson.encodeToString(state).encodeToByteArray()
        try {
            val sealed = stateKey.seal(plain, aad)
            lease.replaceFileAtomic("ios-provisioner-state.enc", sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        } finally { plain.fill(0) }
    }

    private fun openKey(rootId: DomainId, keyId: DomainId, protection: SelfOwnedKeyProtectionV1, expectedPubHex: String?): IosSelfOwnedSigningKey {
        val binding = IosSelfOwnedSigningKeyBinding(composition, rootId, keyId, appIdGroup)
        return if (expectedPubHex == null) {
            IosSelfOwnedSigningKey.createAfterForcedIntent(binding, protection)
        } else {
            IosSelfOwnedSigningKey.reopenExistingOnly(binding, protection, IosP256LowS.hexToBytes(expectedPubHex))
        }
    }

    private fun toCompanyView(s: IosProvisionerPersistedStateV1): LocalProvisionerCompanyView =
        LocalProvisionerCompanyView(
            rootId = DomainId(s.rootId),
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            companyName = s.companyName,
            responsiblePersonName = s.responsiblePersonName,
            installerLogin = s.installerLogin,
            rootFingerprint = s.rootFingerprint,
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            issuanceEnabled = s.issuanceEnabled && !issuanceDenied,
        )

    private fun toAuthorityView(s: IosProvisionerPersistedStateV1): LocalCompanyAuthorityView =
        LocalCompanyAuthorityView(
            rootId = DomainId(s.rootId),
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            companyName = s.companyName,
            rootFingerprint = s.rootFingerprint,
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            headAuthorityId = DomainId(s.headAuthorityId),
            headEnrollmentId = DomainId(s.headEnrollmentId),
            headName = s.headName,
            headLogin = s.headLogin,
            headAccountRevision = Revision(0L),
            headCredentialRevision = Revision(0L),
            headEnabled = s.headEnabled && !headDenied,
            policyIssuanceEnabled = s.policyIssuanceEnabled && !headDenied,
            installationIssuanceEnabled = s.installationIssuanceEnabled && !headDenied,
            foundingBodyDigest = PayloadDigest(s.foundingBodyDigestHex),
        )

    private fun toFoundingAction(s: IosProvisionerPersistedStateV1): LocalCompanyFoundingAction =
        LocalCompanyFoundingAction(
            owner = this,
            originalId = DomainId(s.foundingActionId),
            companyName = s.companyName,
            installerName = s.responsiblePersonName,
            installerLogin = s.installerLogin,
            headName = s.headName,
            headLogin = s.headLogin,
            headLifetime = LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
            rootFingerprint = s.rootFingerprint,
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            headAuthorityId = DomainId(s.headAuthorityId),
            headEnrollmentId = DomainId(s.headEnrollmentId),
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            enrollmentRetained = s.enrollmentRetained,
            boot = 1,
            expiresElapsedMillis = Long.MAX_VALUE / 2,
        )

    private fun toBranchPendingAction(s: IosProvisionerPersistedStateV1): LocalProvisionerPendingAction? {
        val actionId = s.branchActionId ?: return null
        val branchName = s.branchName ?: return null
        val coords = s.coordinatesIds?.let(::decodeCoordinatesList) ?: return null
        return LocalProvisionerPendingAction(
            owner = this,
            originalId = DomainId(actionId),
            kind = LocalProvisionerActionKind.PREPARE_ORIGINAL_BRANCH,
            companyName = s.companyName,
            responsiblePersonName = s.responsiblePersonName,
            installerLogin = s.installerLogin,
            branchName = branchName,
            rootFingerprint = s.rootFingerprint,
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            allocation = coords,
            installedTarget = targetBinding,
            boot = 1,
            expiresElapsedMillis = Long.MAX_VALUE / 2,
        )
    }

    override suspend fun inspect(): LocalProvisionerInspection = gate.withLock {
        try {
            val state = readStateLocked() ?: return@withLock LocalProvisionerInspection.Unenrolled
            if (!state.enrollmentRetained) {
                return@withLock LocalProvisionerInspection.FoundingPending(
                    LocalProvisionerPendingAction(
                        owner = this,
                        originalId = DomainId(state.foundingActionId),
                        kind = LocalProvisionerActionKind.FOUND_NEW_COMPANY,
                        companyName = state.companyName,
                        responsiblePersonName = state.responsiblePersonName,
                        installerLogin = state.installerLogin,
                        branchName = null,
                        rootFingerprint = state.rootFingerprint,
                        protection = SelfOwnedKeyProtectionV1.valueOf(state.protection),
                        organizationId = DomainId(state.organizationId),
                        companyId = DomainId(state.companyId),
                        allocation = null,
                        installedTarget = targetBinding,
                        boot = 1,
                        expiresElapsedMillis = Long.MAX_VALUE / 2,
                    ),
                )
            }
            LocalProvisionerInspection.Enrolled(
                company = toCompanyView(state),
                originalAction = toBranchPendingAction(state),
                originalGrantRetained = state.preparationDocumentHex != null,
            )
        } catch (_: Throwable) {
            LocalProvisionerInspection.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    override suspend fun prepareNewCompany(facts: SelfOwnedCompanyFactsV1): LocalProvisionerPreparation =
        LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override suspend fun completeNewCompany(action: LocalProvisionerPendingAction, secret: CharArray): LocalProvisionerEnrollment {
        secret.fill('\u0000')
        return LocalProvisionerEnrollment.Unavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    }

    override suspend fun inspectCompanyAuthority(): LocalCompanyAuthorityResult<LocalCompanyAuthorityView> = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            if (!state.enrollmentRetained) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            }
            LocalCompanyAuthorityResult.Value(toAuthorityView(state))
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
    }

    override suspend fun readOriginalCompanyAndHeadAction(): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_KEY_PREPARATION_REQUIRED)
            LocalCompanyAuthorityResult.Value(toFoundingAction(state))
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
    }

    override suspend fun resumeOriginalCompanyAndHead(): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> =
        readOriginalCompanyAndHeadAction()

    override suspend fun readOriginalInstallationHumanReference(): LocalCompanyAuthorityResult<LocalInstallationHumanReferenceV2> = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            val rootDocHex = state.rootDocumentHex
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            val rootDigest = sha256(IosP256LowS.hexToBytes(rootDocHex))
            LocalCompanyAuthorityResult.Value(
                LocalInstallationHumanReferenceV2(
                    rootId = DomainId(state.rootId),
                    rootKeyId = DomainId(state.rootKeyId),
                    rootDocumentDigest = rootDigest,
                    foundingActionId = DomainId(state.foundingActionId),
                    foundingBodyDigest = PayloadDigest(state.foundingBodyDigestHex),
                    headAuthorityId = DomainId(state.headAuthorityId),
                    headEnrollmentId = DomainId(state.headEnrollmentId),
                    headInstallationKeyId = DomainId(state.headInstallationKeyId),
                    headInstallationPublicKey = IosP256LowS.hexToBytes(state.headPublicPointHex),
                ),
            )
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
    }

    override suspend fun prepareNewCompanyAndHead(facts: LocalCompanyFoundingFactsV1): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> = gate.withLock {
        laneSyncLock.withRecursiveLock {
        try {
            if (readStateLocked() != null) {
                return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_KEY_PREPARATION_REQUIRED,
                    SelfOwnedInstallationFailureV1.ALREADY_ENROLLED,
                )
            }
            val protection = facts.company.protection
            val rootId = DomainId.random()
            val rootKeyId = DomainId.random()
            val issuerKeyId = DomainId.random()
            val headKeyId = DomainId.random()
            val rootKey = openKey(rootId, rootKeyId, protection, expectedPubHex = null)
            val issuerKey = try {
                openKey(rootId, issuerKeyId, protection, expectedPubHex = null)
            } catch (t: Throwable) { rootKey.close(); throw t }
            val headKey = try {
                openKey(rootId, headKeyId, protection, expectedPubHex = null)
            } catch (t: Throwable) { issuerKey.close(); rootKey.close(); throw t }
            try {
                val rootPub = rootKey.uncompressedPublicPoint()
                val issuerPub = issuerKey.uncompressedPublicPoint()
                val headPub = headKey.uncompressedPublicPoint()
                val organizationId = DomainId.random()
                val companyId = DomainId.random()
                val installerId = DomainId.random()
                val issuerId = DomainId.random()
                val foundingActionId = DomainId.random()
                val headAuthorityId = DomainId.random()
                val headEnrollmentId = DomainId.random()
                val previewRootBody = SelfOwnedRootBodyV1(
                    rootId = rootId,
                    rootKeyId = rootKeyId,
                    organizationId = organizationId,
                    companyId = companyId,
                    installerId = installerId,
                    companyName = facts.company.companyName,
                    responsiblePersonName = facts.company.responsiblePersonName,
                    installerLogin = facts.company.installerLogin,
                    rootPublicKey = SelfOwnedOctetsV1(rootPub),
                    protection = protection,
                    bootstrapActionId = foundingActionId,
                )
                val previewRootBodyBytes = SelfOwnedInstallationWireV1.encodeRoot(previewRootBody)
                val previewRootMessage = try {
                    SelfOwnedInstallationWireV1.signingMessage(SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT, previewRootBodyBytes)
                } finally {
                    previewRootBodyBytes.fill(0)
                }
                val rootFingerprint = try {
                    sha256(previewRootMessage).value
                } finally {
                    previewRootMessage.fill(0)
                }
                val foundingBodyDigest = sha256(
                    "ukkera.ios.founding/v1|${rootId.value}|${organizationId.value}|${companyId.value}|${headAuthorityId.value}|${headEnrollmentId.value}".encodeToByteArray(),
                ).value
                val state = IosProvisionerPersistedStateV1(
                    rootId = rootId.value,
                    rootKeyId = rootKeyId.value,
                    organizationId = organizationId.value,
                    companyId = companyId.value,
                    installerId = installerId.value,
                    issuerId = issuerId.value,
                    issuerKeyId = issuerKeyId.value,
                    foundingActionId = foundingActionId.value,
                    headAuthorityId = headAuthorityId.value,
                    headEnrollmentId = headEnrollmentId.value,
                    headInstallationKeyId = headKeyId.value,
                    companyName = facts.company.companyName,
                    responsiblePersonName = facts.company.responsiblePersonName,
                    installerLogin = facts.company.installerLogin,
                    headName = facts.headName,
                    headLogin = facts.headLogin,
                    protection = protection.name,
                    rootPublicPointHex = IosP256LowS.bytesToHex(rootPub),
                    issuerPublicPointHex = IosP256LowS.bytesToHex(issuerPub),
                    headPublicPointHex = IosP256LowS.bytesToHex(headPub),
                    rootFingerprint = rootFingerprint,
                    foundingBodyDigestHex = foundingBodyDigest,
                    enrollmentRetained = false,
                    issuanceEnabled = true,
                    headEnabled = true,
                    policyIssuanceEnabled = true,
                    installationIssuanceEnabled = true,
                )
                writeStateLocked(state)
                LocalCompanyAuthorityResult.Value(toFoundingAction(state))
            } finally {
                headKey.close()
                issuerKey.close()
                rootKey.close()
            }
        } catch (entitlement: IosKeychainEntitlementUnavailableException) {
            throw entitlement
        } catch (refusal: IosSelfOwnedSigningKeyRefusalException) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, refusal.reason)
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
        }
    }

    override suspend fun completeNewCompanyAndHead(
        action: LocalCompanyFoundingAction,
        installerSecret: CharArray,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalCompanyAuthorityView> {
        val ownInstaller = installerSecret.copyOf()
        val ownHead = headSecret.copyOf()
        installerSecret.fill('\u0000')
        headSecret.fill('\u0000')
        try {
            return gate.withLock {
                laneSyncLock.withRecursiveLock {
                if (action.owner !== this) {
                    return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED)
                }
                val state = readStateLocked()
                    ?: return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
                if (state.foundingActionId != action.originalId.value || state.enrollmentRetained) {
                    return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
                }
                val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
                val rootKey = openKey(DomainId(state.rootId), DomainId(state.rootKeyId), protection, state.rootPublicPointHex)
                try {
                    val rootBody = SelfOwnedRootBodyV1(
                        rootId = DomainId(state.rootId),
                        rootKeyId = DomainId(state.rootKeyId),
                        organizationId = DomainId(state.organizationId),
                        companyId = DomainId(state.companyId),
                        installerId = DomainId(state.installerId),
                        companyName = state.companyName,
                        responsiblePersonName = state.responsiblePersonName,
                        installerLogin = state.installerLogin,
                        rootPublicKey = SelfOwnedOctetsV1(IosP256LowS.hexToBytes(state.rootPublicPointHex)),
                        protection = protection,
                        bootstrapActionId = DomainId(state.foundingActionId),
                    )
                    val rootBodyBytes = SelfOwnedInstallationWireV1.encodeRoot(rootBody)
                    val rootSigningMessage = SelfOwnedInstallationWireV1.signingMessage(
                        SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT,
                        rootBodyBytes,
                    )
                    val rootSig = try {
                        rootKey.signCanonicalLowSP1363(rootSigningMessage)
                    } finally {
                        rootSigningMessage.fill(0)
                    }
                    val rootDoc = SelfOwnedSignedDocumentV1(SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT, rootBodyBytes, rootSig)
                    val rootDocBytes = rootDoc.copyWireBytes()
                    val rootDocDigest = sha256(rootDocBytes).value

                    val delegationBody = SelfOwnedDelegationBodyV1(
                        rootId = DomainId(state.rootId),
                        rootDocumentDigest = rootDocDigest,
                        organizationId = DomainId(state.organizationId),
                        companyId = DomainId(state.companyId),
                        issuerId = DomainId(state.issuerId),
                        issuerKeyId = DomainId(state.issuerKeyId),
                        issuerPublicKey = SelfOwnedOctetsV1(IosP256LowS.hexToBytes(state.issuerPublicPointHex)),
                        installerId = DomainId(state.installerId),
                        installerRevision = 0L,
                        delegationRevision = 0L,
                        protection = protection,
                    )
                    val delBodyBytes = SelfOwnedInstallationWireV1.encodeDelegation(delegationBody)
                    val delSigningMessage = SelfOwnedInstallationWireV1.signingMessage(
                        SelfOwnedDocumentRoleV1.ISSUER_DELEGATION,
                        delBodyBytes,
                    )
                    val delSig = try {
                        rootKey.signCanonicalLowSP1363(delSigningMessage)
                    } finally {
                        delSigningMessage.fill(0)
                    }
                    val delDoc = SelfOwnedSignedDocumentV1(SelfOwnedDocumentRoleV1.ISSUER_DELEGATION, delBodyBytes, delSig)
                    val delDocBytes = delDoc.copyWireBytes()

                    val installerHash = IosSelfOwnedEnrollmentSource.hashSecret(pepperKey, pepperKeyId, ownInstaller)
                    val headHash = IosSelfOwnedEnrollmentSource.hashSecret(pepperKey, pepperKeyId, ownHead)

                    val updated = state.copy(
                        enrollmentRetained = true,
                        installerPassword = installerHash,
                        headPassword = headHash,
                        rootDocumentHex = IosP256LowS.bytesToHex(rootDocBytes),
                        delegationDocumentHex = IosP256LowS.bytesToHex(delDocBytes),
                    )
                    writeStateLocked(updated)
                    LocalCompanyAuthorityResult.Value(toAuthorityView(updated))
                } finally {
                    rootKey.close()
                }
                }
            }
        } catch (_: Throwable) {
            return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        } finally {
            ownInstaller.fill('\u0000')
            ownHead.fill('\u0000')
        }
    }

    override suspend fun prepareBranchWithEnrolledCompany(facts: SelfOwnedBranchFactsV1): LocalProvisionerPreparation = gate.withLock {
        laneSyncLock.withRecursiveLock {
        try {
            val state = readStateLocked()
                ?: return@withRecursiveLock LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            if (!state.enrollmentRetained || !state.issuanceEnabled || issuanceDenied) {
                return@withRecursiveLock LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
            }
            if (state.rootFingerprint != facts.enrolledRootFingerprint) {
                return@withRecursiveLock LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.INVALID_APPLICATION)
            }
            if (state.branchActionId != null) {
                return@withRecursiveLock LocalProvisionerPreparation.Prepared(requireNotNull(toBranchPendingAction(state)))
            }
            val coords = SelfOwnedAllocationCoordinatesV1(
                allocationId = DomainId.random(),
                scope = BranchScope(DomainId(state.organizationId), DomainId(state.companyId), DomainId.random()),
                installationId = DomainId.random(),
                assignmentId = DomainId.random(),
                deviceId = DomainId.random(),
                storageInstanceId = DomainId.random(),
                storageKeyId = DomainId.random(),
                pepperKeyId = DomainId.random(),
                targetSigningKeyId = DomainId.random(),
                firstActorId = DomainId.random(),
            )
            val updated = state.copy(
                branchActionId = DomainId.random().value,
                branchName = facts.branchName,
                coordinatesIds = encodeCoordinatesList(coords),
            )
            writeStateLocked(updated)
            LocalProvisionerPreparation.Prepared(requireNotNull(toBranchPendingAction(updated)))
        } catch (_: Throwable) {
            LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        }
    }

    override suspend fun issueOriginalPreparation(
        action: LocalProvisionerPendingAction,
        installerLogin: String,
        secret: CharArray,
    ): LocalProvisionerGrant {
        secret.fill('\u0000')
        return LocalProvisionerGrant.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    }

    override suspend fun recoverOriginalPreparation(): LocalProvisionerGrant =
        LocalProvisionerGrant.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override suspend fun issueOriginalNativePreparationIosV1(
        action: LocalProvisionerPendingAction,
        installerLogin: String,
        secret: CharArray,
    ): SelfOwnedIosPreparationResultV1 {
        val own = secret.copyOf()
        secret.fill('\u0000')
        try {
            return gate.withLock {
                laneSyncLock.withRecursiveLock {
                if (action.owner !== this || action.kind != LocalProvisionerActionKind.PREPARE_ORIGINAL_BRANCH) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                val state = readStateLocked()
                    ?: return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                if (!state.enrollmentRetained || !state.issuanceEnabled || issuanceDenied) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
                }
                if (state.branchActionId != action.originalId.value || state.installerLogin != installerLogin) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
                }
                val storedHash = state.installerPassword
                    ?: return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
                if (!IosSelfOwnedEnrollmentSource.verifyStoredPassword(pepperKey, pepperKeyId, storedHash, own)) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
                }
                if (state.preparationDocumentHex != null) {
                    return@withRecursiveLock decodePacketLocked(state)
                }
                val rootDocBytes = IosP256LowS.hexToBytes(requireNotNull(state.rootDocumentHex))
                val delDocBytes = IosP256LowS.hexToBytes(requireNotNull(state.delegationDocumentHex))
                val rootDigest = sha256(rootDocBytes).value
                val delDigest = sha256(delDocBytes).value
                val coords = decodeCoordinatesList(requireNotNull(state.coordinatesIds))
                val nonce = ByteArray(SelfOwnedInstalledIdentityProfileV2.NONCE_BYTES)
                IosLocalAuthenticationEntropy.fill(nonce)
                val prep = SelfOwnedInstalledIdentityPreparationV2(
                    rootId = DomainId(state.rootId),
                    rootDocumentDigest = rootDigest,
                    issuerId = DomainId(state.issuerId),
                    delegationDigest = delDigest,
                    installerId = DomainId(state.installerId),
                    installerRevision = 0L,
                    delegationRevision = 0L,
                    coordinates = coords,
                    serial = 1L,
                    nonce = nonce,
                    target = targetBinding.target,
                    branchName = requireNotNull(state.branchName),
                )
                val signedBody = SelfOwnedInstalledIdentitySignedBodyV2(prep)
                val bodyBytes = signedBody.copyWireBytes()
                val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
                val issuerKey = openKey(DomainId(state.rootId), DomainId(state.issuerKeyId), protection, state.issuerPublicPointHex)
                val signedPrep = try {
                    val sig = signDocumentP1363(issuerKey, SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, bodyBytes)
                    SelfOwnedInstalledIdentitySignedDocumentV2(signedBody, sig)
                } finally {
                    bodyBytes.fill(0)
                    issuerKey.close()
                }
                val updated = state.copy(preparationDocumentHex = IosP256LowS.bytesToHex(signedPrep.copyWireBytes()))
                writeStateLocked(updated)
                decodePacketLocked(updated)
                }
            }
        } catch (_: Throwable) {
            return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            own.fill('\u0000')
        }
    }

    override suspend fun recoverOriginalNativePreparationIosV1(): SelfOwnedIosPreparationResultV1 = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            decodePacketLocked(state)
        } catch (_: Throwable) {
            SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    private fun decodePacketLocked(state: IosProvisionerPersistedStateV1): SelfOwnedIosPreparationResultV1 {
        val rootHex = state.rootDocumentHex
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val delHex = state.delegationDocumentHex
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val prepHex = state.preparationDocumentHex
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val coords = state.coordinatesIds?.let(::decodeCoordinatesList)
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val rootDoc = SelfOwnedInstallationWireV1.decodeSigned(IosP256LowS.hexToBytes(rootHex))
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val delDoc = SelfOwnedInstallationWireV1.decodeSigned(IosP256LowS.hexToBytes(delHex))
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val prepDoc = when (val res = SelfOwnedInstalledIdentityWireV2.decodeSignedDocument(IosP256LowS.hexToBytes(prepHex))) {
            is SelfOwnedInstalledIdentityResultV2.Data -> res.value
            is SelfOwnedInstalledIdentityResultV2.Refused ->
                return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        return SelfOwnedIosPreparationResultV1.Retained(
            SelfOwnedIosPreparationPacketV1(
                coordinates = coords,
                installedTarget = targetBinding,
                root = rootDoc,
                delegation = delDoc,
                preparation = prepDoc,
            ),
        )
    }

    override suspend fun withdrawNewIssuance(): LocalProvisionerWithdrawal = gate.withLock {
        issuanceDenied = true
        laneSyncLock.withRecursiveLock {
            try {
                val state = readStateLocked() ?: return@withRecursiveLock LocalProvisionerWithdrawal.Retained
                writeStateLocked(state.copy(issuanceEnabled = false))
                LocalProvisionerWithdrawal.Retained
            } catch (_: Throwable) {
                LocalProvisionerWithdrawal.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }
    }

    override fun denyNewIssuance() { issuanceDenied = true }

    override suspend fun withdrawHeadIssuance(purpose: LocalCompanyHeadPurposeV1?): LocalCompanyAuthorityResult<Unit> = gate.withLock {
        laneSyncLock.withRecursiveLock {
            try {
                val state = readStateLocked()
                    ?: return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
                val next = when (purpose) {
                    null -> state.copy(headEnabled = false, policyIssuanceEnabled = false, installationIssuanceEnabled = false)
                    LocalCompanyHeadPurposeV1.POLICY_PUBLISH -> state.copy(policyIssuanceEnabled = false)
                    LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE -> state.copy(installationIssuanceEnabled = false)
                }
                writeStateLocked(next)
                LocalCompanyAuthorityResult.Value(Unit)
            } catch (_: Throwable) {
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
        }
    }

    override fun denyHeadIssuance() { headDenied = true }

    override suspend fun preparePolicyPublication(proposal: LocalCompanyPolicyProposal): LocalCompanyAuthorityResult<LocalCompanyPolicyAction> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun approvePolicyPublication(action: LocalCompanyPolicyAction, headLogin: String, secret: CharArray): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> {
        secret.fill('\u0000')
        return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
    }

    override suspend fun recoverPolicyPublication(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun prepareOriginalInstallationDefinition(proposal: OriginalInstallationProposal): LocalCompanyAuthorityResult<LocalCompanyInstallationAction> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun approveOriginalInstallationDefinition(action: LocalCompanyInstallationAction, headLogin: String, secret: CharArray): LocalCompanyAuthorityResult<LocalCompanyInstallationApproval> {
        secret.fill('\u0000')
        return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
    }

    override suspend fun readOriginalInstallationAttempt(): LocalCompanyAuthorityResult<LocalCompanyInstallationApproval> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun acknowledgeOriginalInstallationReceipt(completion: OriginalInstallationCompletion): LocalCompanyAuthorityResult<LocalInstallationSignedAcknowledgementV2> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun retireOriginalInstallationAttempt(retirement: OriginalAttemptRetirement): LocalCompanyAuthorityResult<Unit> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun close() = gate.withLock {
        laneSyncLock.withRecursiveLock {
            if (closed) return@withRecursiveLock
            var firstError: Throwable? = null
            fun step(block: () -> Unit) {
                try { block() } catch (t: Throwable) {
                    val existing = firstError
                    if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
                }
            }
            closed = true
            step { pepperKey.close() }
            step { stateKey.close() }
            step { lease.close() }
            if (firstError == null) {
                onConfirmedClose()
            } else {
                throw firstError!!
            }
        }
    }
}

/**
 * Retained iOS original target custody payload passed from [IosSelfOwnedInstallationOwner] into
 * [com.ukkera.pos.database.IosSelfOwnedMasterService] (E3-034 / #447, #436).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosOriginalTargetCustody internal constructor(
    public val composition: SelfOwnedIosCompositionNamespaceV1,
    public val targetBinding: SelfOwnedIosInstalledTargetBindingV1,
    public val coordinates: SelfOwnedAllocationCoordinatesV1,
    public val branchName: String,
    public val companyName: String,
    public val companyAuthorityView: LocalCompanyAuthorityView,
    public val humanReference: LocalInstallationHumanReferenceV2,
    public val allocationCommitment: OriginalAllocationCommitmentV2,
    public val targetSigningKey: IosSelfOwnedSigningKey,
    public val storageKey: IosSelfOwnedStorageKey,
    public val pepperKey: IosSelfOwnedStorageKey,
    public val sdkIdentity: IosKeychainSdkIdentityStore,
    internal val lease: IosPrivateNamespaceLease,
    public val containerBase: String,
    public val appIdGroup: String?,
    public val isSimulatorFixture: Boolean,
    rootDocumentBytes: ByteArray,
    public val rootPublicPointHex: String,
    public val rootFingerprint: String,
    private val isNewCeremoniesAllowedFn: () -> Boolean,
    private val readMasterSdkOriginalFn: () -> LocalMasterSdkOriginalV3?,
    private val persistMasterSdkOriginalFn: (LocalMasterSdkOriginalV3) -> Unit,
    private val verifyHeadCredentialsForCeremonyFn: (String, CharArray, IosOriginalBootSession) -> LocalCompanyAuthorityResult<Unit>,
    private val authenticateHeadAndSignRootCanonicalFn: (String, CharArray, ByteArray, IosOriginalBootSession) -> LocalCompanyAuthorityResult<ByteArray>,
    private val signRootCanonicalFn: (ByteArray) -> LocalCompanyAuthorityResult<ByteArray>,
    private val verifyHeadApprovalFn: (String, CharArray, LocalInstallationApprovalFrameV2) -> LocalInstallationSignedApprovalV2?,
    private val signRootAckFn: (LocalInstallationCommitAcknowledgementV2) -> LocalInstallationSignedAcknowledgementV2?,
    private val persistTargetAckFn: (LocalBranchInstallationReceiptV2, LocalInstallationSignedAcknowledgementV2) -> Unit,
    private val readTargetAckFn: () -> IosRecordedOriginalAcknowledgementV1?,
    private val denyNewCeremoniesFn: () -> Unit,
    private val closeCustodyFn: () -> Unit,
) {
    private val rootDocWire = rootDocumentBytes.copyOf()

    public fun copyRootDocumentBytes(): ByteArray = rootDocWire.copyOf()
    public fun isNewCeremoniesAllowed(): Boolean = isNewCeremoniesAllowedFn()
    public fun readMasterSdkOriginal(): LocalMasterSdkOriginalV3? = readMasterSdkOriginalFn()
    public fun persistMasterSdkOriginal(original: LocalMasterSdkOriginalV3): Unit = persistMasterSdkOriginalFn(original)

    internal fun verifyHeadCredentialsForCeremony(
        headLogin: String,
        headSecret: CharArray,
        bootSession: IosOriginalBootSession,
    ): LocalCompanyAuthorityResult<Unit> =
        verifyHeadCredentialsForCeremonyFn(headLogin, headSecret, bootSession)

    internal fun authenticateHeadAndSignRootCanonical(
        headLogin: String,
        headSecret: CharArray,
        canonicalMessage: ByteArray,
        bootSession: IosOriginalBootSession,
    ): LocalCompanyAuthorityResult<ByteArray> =
        authenticateHeadAndSignRootCanonicalFn(headLogin, headSecret, canonicalMessage, bootSession)

    internal fun signRootCanonical(canonicalMessage: ByteArray): LocalCompanyAuthorityResult<ByteArray> =
        signRootCanonicalFn(canonicalMessage)

    public fun databaseDirectoryPath(): String = lease.databaseDirectoryPath()
    public fun assertContinuity() { lease.assertContinuity() }
    public fun applyAndVerifyDatabaseFileProtection(path: String): Unit = lease.applyAndVerifyDatabaseFileProtection(path)
    public fun verifyExistingDatabaseFileProtection(path: String): Unit = lease.verifyExistingDatabaseFileProtection(path)
    public fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? =
        lease.readJournalFile(journalScope, name, maximumBytes)
    public fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lease.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
    public fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lease.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
    public fun listJournalFileNames(journalScope: String, prefix: String = ""): List<String> =
        lease.listJournalFileNames(journalScope, prefix)
    public fun deleteJournalFileIfPresent(journalScope: String, name: String): Unit =
        lease.deleteJournalFileIfPresent(journalScope, name)
    public fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? =
        lease.readLegacyRootJournalFile(name, maximumBytes)
    public fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lease.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
    public fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lease.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
    public fun listLegacyRootJournalFileNames(prefix: String = ""): List<String> =
        lease.listLegacyRootJournalFileNames(prefix)
    public fun deleteLegacyRootJournalFileIfPresent(name: String): Unit =
        lease.deleteLegacyRootJournalFileIfPresent(name)

    public fun approveInstallationAsHead(
        headLogin: String,
        headSecret: CharArray,
        approvalFrame: LocalInstallationApprovalFrameV2,
    ): LocalInstallationSignedApprovalV2? = verifyHeadApprovalFn(headLogin, headSecret, approvalFrame)

    public fun signTargetApproval(targetFrame: LocalInstallationApprovalFrameV2): LocalInstallationSignedApprovalV2 {
        val frameBytes = targetFrame.copyWireBytes()
        val sig = try {
            signDocumentP1363(targetSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, frameBytes)
        } finally { frameBytes.fill(0) }
        return LocalBranchInstallationWireV2.signedApproval(targetFrame, sig)
    }

    public fun buildReopenAcknowledgementFrame(
        receipt: LocalBranchInstallationReceiptV2,
        historyDigest: PayloadDigest,
    ): LocalInstallationCommitAcknowledgementV2 {
        val core = receipt.core
        val c = core.allocation.coordinates
        val h = humanReference
        require(sameAllocationCoordinates(c, coordinates)) { "iOS receipt coordinates disagree with target custody" }
        val bytes = (
            "ORIGINAL_COMPANY_ROOT_ACK|ACK_ORIGINAL_COMMITTED_INSTALLATION|" +
                "${h.rootId.value}|${h.rootKeyId.value}|${h.rootDocumentDigest.value}|" +
                "${core.allocation.digest.value}|${core.definitionDigest.value}|${core.originalRequestId.value}|" +
                "${core.issuedAttemptId.value}|${core.attemptSequence}|${c.scope.organizationId.value}|" +
                "${c.scope.companyId.value}|${c.scope.branchId.value}|${c.installationId.value}|" +
                "${c.storageInstanceId.value}|${c.targetSigningKeyId.value}|${h.headAuthorityId.value}|" +
                "${h.headEnrollmentId.value}|${core.humanApprovalDigest.value}|${core.targetProofDigest.value}|" +
                "${receipt.genesis.value}|${receipt.digest.value}|${historyDigest.value}|" +
                "${core.authorityEpoch.value}|${core.installationCustodyEvidenceDigest.value}|" +
                "${allocationCommitment.originalNativeBindingDigest.value}"
            ).encodeToByteArray()
        return try {
            LocalInstallationCommitAcknowledgementV2(
                rootKeyId = h.rootKeyId,
                allocationDigest = core.allocation.digest,
                definitionDigest = core.definitionDigest,
                originalRequestId = core.originalRequestId,
                issuedAttemptId = core.issuedAttemptId,
                receiptDigest = receipt.digest,
                firstChildDigest = historyDigest,
                canonicalBytes = bytes,
            )
        } finally {
            bytes.fill(0)
        }
    }

    public fun signAndRecordExplicitIssuerAcknowledgement(
        ackFrame: LocalInstallationCommitAcknowledgementV2,
        receipt: LocalBranchInstallationReceiptV2,
    ): LocalInstallationSignedAcknowledgementV2? {
        val signedAck = signRootAckFn(ackFrame) ?: return null
        persistTargetAckFn(receipt, signedAck)
        return signedAck
    }

    public fun readRecordedExplicitAcknowledgement(): IosRecordedOriginalAcknowledgementV1? =
        readTargetAckFn()

    public fun denyNewCeremonies(): Unit = denyNewCeremoniesFn()

    public fun close(): Unit = closeCustodyFn()
    override fun toString(): String = "IosOriginalTargetCustody([REDACTED])"
}

/**
 * Genuine iOS original installation target owner (E3-034 / #447, #436).
 *
 * Production entry points observe [IosInstalledApplicationIdentity.observeInstalled] and store
 * custody strictly under OS Application Support. Internal simulator-fixture entry points bind
 * synthetic containers while preserving full Keychain, POSIX flock, and signed binding custody.
 */
@OptIn(ExperimentalForeignApi::class)
public object IosSelfOwnedInstallationOwner {
    private const val TARGET_LANE_DIR = "master-target-v1"
    private const val BINDING_FILE = "ios-target-binding.enc"
    private const val META_KEY_REF_FILE = "ios-target-meta.keyref"
    private const val ACK_FILE = "ios-original-ack.enc"
    private val activeLock = NSRecursiveLock()
    private val activeOwners = mutableSetOf<String>()

    public suspend fun prepareOriginal(
        composition: SelfOwnedIosCompositionNamespaceV1,
        expectedTarget: SelfOwnedIosActiveAppIdentityV2,
    ): SelfOwnedNativeOpenResult = openProduction(composition, expectedTarget, preparation = true)

    public suspend fun openOriginal(
        composition: SelfOwnedIosCompositionNamespaceV1,
        expectedTarget: SelfOwnedIosActiveAppIdentityV2,
    ): SelfOwnedNativeOpenResult = openProduction(composition, expectedTarget, preparation = false)

    private fun openProduction(
        composition: SelfOwnedIosCompositionNamespaceV1,
        expectedTarget: SelfOwnedIosActiveAppIdentityV2,
        preparation: Boolean,
    ): SelfOwnedNativeOpenResult {
        val accepted = when (val result = acceptProductionIosTargetBinding(expectedTarget, allowEstablishMarker = preparation)) {
            is SelfOwnedInstalledIdentityResultV2.Data -> result.value
            is SelfOwnedInstalledIdentityResultV2.Refused ->
                return SelfOwnedNativeOpenResult.Unresolved(
                    if (result.code == SelfOwnedInstalledIdentityRefusalV2.REFUSE_UNSUPPORTED_CONTEXT) {
                        SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM
                    } else {
                        SelfOwnedInstallationFailureV1.INVALID_APPLICATION
                    },
                )
        }
        return openInternal(
            composition = composition,
            targetBinding = accepted,
            containerBase = iosApplicationSupportBasePath(),
            appIdGroup = expectedTarget.appIdGroup,
            preparation = preparation,
            isSimulatorFixture = false,
        )
    }

    public fun prepareForSimulatorFixture(
        composition: SelfOwnedIosCompositionNamespaceV1,
        expectedTarget: SelfOwnedIosActiveAppIdentityV2,
        containerBase: String,
    ): SelfOwnedNativeOpenResult {
        check(!iosInstalledIdentityPhysicalDeviceTarget) {
            "iOS simulator fixture installation owner is refused on physical iOS targets"
        }
        return openInternal(
            composition = composition,
            targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget),
            containerBase = containerBase,
            appIdGroup = null,
            preparation = true,
            isSimulatorFixture = true,
        )
    }

    public fun openForSimulatorFixture(
        composition: SelfOwnedIosCompositionNamespaceV1,
        expectedTarget: SelfOwnedIosActiveAppIdentityV2,
        containerBase: String,
    ): SelfOwnedNativeOpenResult {
        check(!iosInstalledIdentityPhysicalDeviceTarget) {
            "iOS simulator fixture installation owner is refused on physical iOS targets"
        }
        return openInternal(
            composition = composition,
            targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget),
            containerBase = containerBase,
            appIdGroup = null,
            preparation = false,
            isSimulatorFixture = true,
        )
    }

    /** Transfers owned iOS native custody from [context] to the Master service or receipt owner. */
    public fun claimIosTargetCustody(context: SelfOwnedLocalSecurityContext): IosOriginalTargetCustody? {
        val controller = context.controller as? IosSelfOwnedNativeContextController ?: return null
        return controller.claimCustody()
    }

    /** Non-transferring inspection of the live iOS native binding for Master owned readback. */
    public suspend fun readIosOriginalBinding(context: SelfOwnedLocalSecurityContext): SelfOwnedIosNativeReadResultV1 =
        context.readOriginalNativeBindingIosV1()

    private fun openInternal(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        preparation: Boolean,
        isSimulatorFixture: Boolean,
    ): SelfOwnedNativeOpenResult {
        val slotKey = "$containerBase|${composition.directoryLabel}|$TARGET_LANE_DIR"
        activeLock.lock()
        val acquiredSlot = try {
            if (slotKey in activeOwners) false else { activeOwners += slotKey; true }
        } finally { activeLock.unlock() }
        if (!acquiredSlot) return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.BUSY)

        var lease: IosPrivateNamespaceLease? = null
        var metaKey: IosSelfOwnedStorageKey? = null
        var targetSigningKey: IosSelfOwnedSigningKey? = null
        var storageKey: IosSelfOwnedStorageKey? = null
        var pepperKey: IosSelfOwnedStorageKey? = null
        try {
            val laneParent = if (!preparation) {
                if (!iosSubdirectoryExists(containerBase, TARGET_LANE_DIR)) {
                    releaseSlot(slotKey)
                    return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                "${containerBase.trimEnd('/')}/$TARGET_LANE_DIR"
            } else {
                iosEnsureSubdirectory(containerBase, TARGET_LANE_DIR)
            }
            val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
            lease = try {
                IosPrivateNamespaceLease.openExisting(
                    expectedTarget = targetBinding.target,
                    composition = composition,
                    containerBase = laneParent,
                    requireObservedFileProtection = requireProtection,
                )
            } catch (_: Throwable) {
                if (!preparation) {
                    releaseSlot(slotKey)
                    return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                IosPrivateNamespaceLease.createNew(
                    expectedTarget = targetBinding.target,
                    composition = composition,
                    containerBase = laneParent,
                    requireObservedFileProtection = requireProtection,
                )
            }

            val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
            val metaKeyId = resolveIosCustodyKeyId(
                lease = lease,
                keyRefFile = META_KEY_REF_FILE,
                existingStateFile = BINDING_FILE,
                composition = composition,
                legacyLane = "target-meta-$keySalt",
                allowCreate = preparation,
            )
            val metaPurpose = "ios-tgt-m-$keySalt"
            metaKey = try {
                IosSelfOwnedStorageKey.reopenExistingOnly(composition, metaPurpose, metaKeyId, appIdGroup)
            } catch (entitlement: IosKeychainEntitlementUnavailableException) {
                throw entitlement
            } catch (missing: Throwable) {
                if (!preparation) throw missing
                IosSelfOwnedStorageKey.createNew(composition, metaPurpose, metaKeyId, appIdGroup)
            }

            val bindingAad = "ukkera.ios.target.binding/v1|${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
            val existingSealed = lease.readFile(BINDING_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            val persisted: IosTargetBindingPersistedStateV1 = if (existingSealed != null) {
                val plain = metaKey.open(existingSealed, bindingAad)
                try {
                    iosSetupJson.decodeFromString<IosTargetBindingPersistedStateV1>(plain.decodeToString())
                } finally { plain.fill(0) }
            } else {
                if (!preparation) {
                    metaKey.close()
                    lease.close()
                    releaseSlot(slotKey)
                    return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                val prepared = IosSelfOwnedEnrollmentSource.readPersistedPreparationForTarget(
                    composition = composition,
                    targetBinding = targetBinding,
                    containerBase = containerBase,
                    appIdGroup = appIdGroup,
                    isSimulatorFixture = isSimulatorFixture,
                ) ?: run {
                    metaKey.close()
                    lease.close()
                    releaseSlot(slotKey)
                    return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                val coords = prepared.coordinates
                val protection = SelfOwnedKeyProtectionV1.valueOf(prepared.state.protection)
                val tSignKey = IosSelfOwnedSigningKey.createAfterForcedIntent(
                    IosSelfOwnedSigningKeyBinding(composition, DomainId(prepared.state.rootId), coords.targetSigningKeyId, appIdGroup),
                    protection,
                )
                targetSigningKey = tSignKey
                val dStorageKey = IosSelfOwnedStorageKey.createNew(
                    composition,
                    "ios-master-storage-${coords.storageKeyId.value.take(12)}",
                    coords.storageKeyId,
                    appIdGroup,
                )
                storageKey = dStorageKey
                val dPepperKey = IosSelfOwnedStorageKey.createNew(
                    composition,
                    "ios-master-pepper-${coords.pepperKeyId.value.take(12)}",
                    coords.pepperKeyId,
                    appIdGroup,
                )
                pepperKey = dPepperKey

                val targetPub = tSignKey.uncompressedPublicPoint()
                val targetFp = sha256(targetPub).value
                val scopeKey = "${coords.scope.organizationId.value}/${coords.scope.companyId.value}/${coords.scope.branchId.value}"
                val bodyBytes = (
                    "ukkera.ios.target-binding-body/v1|" +
                        "${coords.allocationId.value}|$scopeKey|${coords.installationId.value}|" +
                        "${coords.deviceId.value}|${targetBinding.target.bundleIdentifier}|${targetBinding.target.appIdGroup}|" +
                        "${lease.identity().canonicalPath}|${lease.bootSession().bootSessionUuid}|$targetFp"
                    ).encodeToByteArray()
                val sigBytes = signDocumentP1363(tSignKey, SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, bodyBytes)
                val bindingObj = SelfOwnedIosNativeBindingV1(bodyBytes, sigBytes)
                val bindingDigest = bindingObj.wireDigest().value

                val next = IosTargetBindingPersistedStateV1(
                    coordinatesIds = encodeCoordinatesList(coords),
                    branchName = prepared.branchName,
                    protection = protection.name,
                    rootId = prepared.state.rootId,
                    rootKeyId = prepared.state.rootKeyId,
                    organizationId = prepared.state.organizationId,
                    companyId = prepared.state.companyId,
                    companyName = prepared.state.companyName,
                    rootFingerprint = prepared.state.rootFingerprint,
                    rootPublicPointHex = prepared.state.rootPublicPointHex,
                    rootDocumentHex = IosP256LowS.bytesToHex(prepared.rootDocBytes),
                    delegationDocumentHex = IosP256LowS.bytesToHex(prepared.delegationDocBytes),
                    preparationDocumentHex = IosP256LowS.bytesToHex(prepared.preparationDocBytes),
                    foundingActionId = prepared.state.foundingActionId,
                    foundingBodyDigestHex = prepared.state.foundingBodyDigestHex,
                    headAuthorityId = prepared.state.headAuthorityId,
                    headEnrollmentId = prepared.state.headEnrollmentId,
                    headInstallationKeyId = prepared.state.headInstallationKeyId,
                    headPublicPointHex = prepared.state.headPublicPointHex,
                    headName = prepared.state.headName,
                    headLogin = prepared.state.headLogin,
                    targetPublicPointHex = IosP256LowS.bytesToHex(targetPub),
                    targetSigningFingerprint = targetFp,
                    bindingBodyHex = IosP256LowS.bytesToHex(bodyBytes),
                    bindingSignatureHex = IosP256LowS.bytesToHex(sigBytes),
                    bindingWireDigestHex = bindingDigest,
                    storageKeySecurity = if (tSignKey.security == SelfOwnedIosSigningKeySecurityV1.SECURE_ENCLAVE) {
                        SelfOwnedStorageKeySecurity.HARDWARE_KIND_UNSPECIFIED.name
                    } else {
                        SelfOwnedStorageKeySecurity.SOFTWARE.name
                    },
                    newCeremoniesAllowed = true,
                )
                val encoded = iosSetupJson.encodeToString(next).encodeToByteArray()
                try {
                    val sealed = metaKey.seal(encoded, bindingAad)
                    lease.replaceFileAtomic(BINDING_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                } finally { encoded.fill(0) }
                next
            }

            val coords = decodeCoordinatesList(persisted.coordinatesIds)
            val protection = SelfOwnedKeyProtectionV1.valueOf(persisted.protection)
            if (targetSigningKey == null) {
                targetSigningKey = IosSelfOwnedSigningKey.reopenExistingOnly(
                    IosSelfOwnedSigningKeyBinding(composition, DomainId(persisted.rootId), coords.targetSigningKeyId, appIdGroup),
                    protection,
                    expectedPublicPoint = IosP256LowS.hexToBytes(persisted.targetPublicPointHex),
                )
            }
            if (storageKey == null) {
                storageKey = IosSelfOwnedStorageKey.reopenExistingOnly(
                    composition,
                    "ios-master-storage-${coords.storageKeyId.value.take(12)}",
                    coords.storageKeyId,
                    appIdGroup,
                )
            }
            if (pepperKey == null) {
                pepperKey = IosSelfOwnedStorageKey.reopenExistingOnly(
                    composition,
                    "ios-master-pepper-${coords.pepperKeyId.value.take(12)}",
                    coords.pepperKeyId,
                    appIdGroup,
                )
            }

            // Re-verify persisted target binding signature with the live Keychain signing key.
            val bindingBody = IosP256LowS.hexToBytes(persisted.bindingBodyHex)
            val bindingSig = IosP256LowS.hexToBytes(persisted.bindingSignatureHex)
            check(
                targetSigningKey.verifyDomainSeparated(
                    SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN,
                    bindingBody,
                    IosP256LowS.p1363ToDer(bindingSig),
                ),
            ) { "iOS original native binding signature verification failed" }

            val sdkIdentity = IosKeychainSdkIdentityStore(composition, coords.allocationId, appIdGroup)
            val controller = IosSelfOwnedNativeContextController(
                composition = composition,
                targetBinding = targetBinding,
                persisted = persisted,
                lease = lease,
                metaKey = metaKey,
                bindingAad = bindingAad,
                targetSigningKey = targetSigningKey,
                storageKey = storageKey,
                pepperKey = pepperKey,
                sdkIdentity = sdkIdentity,
                containerBase = containerBase,
                appIdGroup = appIdGroup,
                isSimulatorFixture = isSimulatorFixture,
                onConfirmedClose = { releaseSlot(slotKey) },
            )
            return SelfOwnedNativeOpenResult.Opened(SelfOwnedLocalSecurityContext(controller))
        } catch (entitlement: IosKeychainEntitlementUnavailableException) {
            runCatching { pepperKey?.close() }
            runCatching { storageKey?.close() }
            runCatching { targetSigningKey?.close() }
            runCatching { metaKey?.close() }
            runCatching { lease?.close() }
            releaseSlot(slotKey)
            throw entitlement
        } catch (_: Throwable) {
            runCatching { pepperKey?.close() }
            runCatching { storageKey?.close() }
            runCatching { targetSigningKey?.close() }
            runCatching { metaKey?.close() }
            runCatching { lease?.close() }
            releaseSlot(slotKey)
            return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    private fun releaseSlot(slotKey: String) {
        activeLock.lock()
        try { activeOwners.remove(slotKey) } finally { activeLock.unlock() }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal class IosSelfOwnedNativeContextController(
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val targetBinding: SelfOwnedIosInstalledTargetBindingV1,
    private var persisted: IosTargetBindingPersistedStateV1,
    private val lease: IosPrivateNamespaceLease,
    private val metaKey: IosSelfOwnedStorageKey,
    private val bindingAad: ByteArray,
    private val targetSigningKey: IosSelfOwnedSigningKey,
    private val storageKey: IosSelfOwnedStorageKey,
    private val pepperKey: IosSelfOwnedStorageKey,
    private val sdkIdentity: IosKeychainSdkIdentityStore,
    private val containerBase: String,
    private val appIdGroup: String?,
    private val isSimulatorFixture: Boolean,
    private val onConfirmedClose: () -> Unit,
) : SelfOwnedNativeContextController, SelfOwnedCompanyBusinessPublicationsOwner {
    private val lock = NSRecursiveLock()
    private var closed = false
    private var transferred = false
    private var deniedCeremonies = false
    private var deniedData = false
    private var publicationsController: IosLocalCompanyBusinessPublicationsController? = null

    private val coordinates: SelfOwnedAllocationCoordinatesV1 = decodeCoordinatesList(persisted.coordinatesIds)
    private val ackAad: ByteArray =
        "ukkera.ios.target.ack/v1|${composition.directoryLabel}|${coordinates.installationId.value}".encodeToByteArray()
    private val masterSdkAad: ByteArray =
        "ukkera.ios.target.master-sdk-original/v3|${composition.directoryLabel}|${coordinates.installationId.value}".encodeToByteArray()

    override val compositionProfile: LocalCompositionSdkProfileV1 = iosCompositionProfile(composition)

    override val materialAtOpen: SelfOwnedNativeMaterialView = buildMaterial(persisted)

    private fun buildMaterial(s: IosTargetBindingPersistedStateV1): SelfOwnedNativeMaterialView =
        SelfOwnedNativeMaterialView(
            coordinates = decodeCoordinatesList(s.coordinatesIds),
            installedTarget = targetBinding,
            branchName = s.branchName,
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            targetSigningFingerprint = s.targetSigningFingerprint,
            originalNativeBindingDigest = s.bindingWireDigestHex,
            storageKeySecurity = SelfOwnedStorageKeySecurity.valueOf(s.storageKeySecurity),
            newCeremoniesAllowed = s.newCeremoniesAllowed && !deniedCeremonies,
        )

    override suspend fun readOriginalNativeBinding(): SelfOwnedNativeReadResult =
        SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override suspend fun readOriginalNativeBindingIosV1(): SelfOwnedIosNativeReadResultV1 {
        lock.lock()
        return try {
            if (closed || deniedData) {
                return SelfOwnedIosNativeReadResultV1.Unresolved(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
            }
            lease.assertContinuity()
            val sealed = lease.readFile("ios-target-binding.enc", SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                ?: return SelfOwnedIosNativeReadResultV1.Unresolved(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val plain = metaKey.open(sealed, bindingAad)
            val fresh = try {
                iosSetupJson.decodeFromString<IosTargetBindingPersistedStateV1>(plain.decodeToString())
            } finally { plain.fill(0) }
            val body = IosP256LowS.hexToBytes(fresh.bindingBodyHex)
            val sig = IosP256LowS.hexToBytes(fresh.bindingSignatureHex)
            check(
                targetSigningKey.verifyDomainSeparated(
                    SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN,
                    body,
                    IosP256LowS.p1363ToDer(sig),
                ),
            ) { "iOS binding signature verification failed on readback" }
            val binding = SelfOwnedIosNativeBindingV1(body, sig)
            check(binding.wireDigest().value == fresh.bindingWireDigestHex) { "iOS binding digest mismatch" }
            persisted = fresh
            SelfOwnedIosNativeReadResultV1.Retained(buildMaterial(fresh), binding)
        } catch (_: Throwable) {
            SelfOwnedIosNativeReadResultV1.Unresolved(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            lock.unlock()
        }
    }

    override suspend fun readOriginalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 {
        lock.lock()
        return try {
            check(!closed && !deniedData) { "iOS target context unavailable" }
            lease.assertContinuity()
            val rootDocBytes = IosP256LowS.hexToBytes(persisted.rootDocumentHex)
            OriginalCompanyRootIdentityV1(
                rootId = DomainId(persisted.rootId),
                rootDocumentDigest = sha256(rootDocBytes),
                rootPublicKeyHex = persisted.rootPublicPointHex,
            )
        } finally {
            lock.unlock()
        }
    }

    override suspend fun readOriginalBusinessPublications(): LocalCompanyAuthorityResult<LocalCompanyBusinessPublications> {
        val controller = lock.lock().let {
            try {
                if (closed || deniedData) {
                    return LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
                    )
                }
                publicationsController ?: IosLocalCompanyBusinessPublicationsController(
                    IosBusinessPublicationCustody(
                        composition = composition,
                        targetBinding = targetBinding,
                        lease = lease,
                        metaKey = metaKey,
                        containerBase = containerBase,
                        appIdGroup = appIdGroup,
                        isSimulatorFixture = isSimulatorFixture,
                        isActive = {
                            lock.lock()
                            try { !closed && !deniedData } finally { lock.unlock() }
                        },
                        isNewIssuanceAllowed = {
                            lock.lock()
                            try { !closed && !deniedData && !deniedCeremonies && persisted.newCeremoniesAllowed }
                            finally { lock.unlock() }
                        },
                    ),
                ).also { publicationsController = it }
            } finally {
                lock.unlock()
            }
        }
        return controller.openPublications()
    }

    override suspend fun withdrawNewCeremonies(): SelfOwnedNativeWithdrawal {
        lock.lock()
        return try {
            deniedCeremonies = true
            if (closed) return SelfOwnedNativeWithdrawal.Retained
            lease.assertContinuity()
            val updated = persisted.copy(newCeremoniesAllowed = false)
            val encoded = iosSetupJson.encodeToString(updated).encodeToByteArray()
            try {
                val sealed = metaKey.seal(encoded, bindingAad)
                lease.replaceFileAtomic("ios-target-binding.enc", sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            } finally { encoded.fill(0) }
            persisted = updated
            SelfOwnedNativeWithdrawal.Retained
        } catch (_: Throwable) {
            SelfOwnedNativeWithdrawal.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            lock.unlock()
        }
    }

    override fun denyContextNewCeremonies() {
        lock.lock()
        try { if (!transferred) deniedCeremonies = true } finally { lock.unlock() }
    }

    override fun denyContextDataUse() {
        lock.lock()
        try { if (!transferred) deniedData = true } finally { lock.unlock() }
    }

    override suspend fun closeContext() {
        lock.lock()
        try {
            if (transferred || closed) return
            closeOwnedLocked()
        } finally {
            lock.unlock()
        }
    }

    override suspend fun claimOriginalHistoryCustody(): SelfOwnedNativeHistoryClaimResult =
        SelfOwnedNativeHistoryClaimResult.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    fun claimCustody(): IosOriginalTargetCustody? {
        lock.lock()
        return try {
            if (closed || transferred || deniedData) return null
            lease.assertContinuity()
            transferred = true
            val s = persisted
            val rootDigest = sha256(IosP256LowS.hexToBytes(s.rootDocumentHex))
            val delDigest = sha256(IosP256LowS.hexToBytes(s.delegationDocumentHex))
            val prepDigest = sha256(IosP256LowS.hexToBytes(s.preparationDocumentHex))
            val allocation = OriginalAllocationCommitmentV2(
                coordinates = coordinates,
                originalNativeBindingDigest = PayloadDigest(s.bindingWireDigestHex),
                p1RootDocumentDigest = rootDigest,
                p1DelegationDigest = delDigest,
                p1PreparationDigest = prepDigest,
                targetPublicKey = IosP256LowS.hexToBytes(s.targetPublicPointHex),
            )
            val humanRef = LocalInstallationHumanReferenceV2(
                rootId = DomainId(s.rootId),
                rootKeyId = DomainId(s.rootKeyId),
                rootDocumentDigest = rootDigest,
                foundingActionId = DomainId(s.foundingActionId),
                foundingBodyDigest = PayloadDigest(s.foundingBodyDigestHex),
                headAuthorityId = DomainId(s.headAuthorityId),
                headEnrollmentId = DomainId(s.headEnrollmentId),
                headInstallationKeyId = DomainId(s.headInstallationKeyId),
                headInstallationPublicKey = IosP256LowS.hexToBytes(s.headPublicPointHex),
            )
            val companyView = LocalCompanyAuthorityView(
                rootId = DomainId(s.rootId),
                organizationId = DomainId(s.organizationId),
                companyId = DomainId(s.companyId),
                companyName = s.companyName,
                rootFingerprint = s.rootFingerprint,
                protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
                headAuthorityId = DomainId(s.headAuthorityId),
                headEnrollmentId = DomainId(s.headEnrollmentId),
                headName = s.headName,
                headLogin = s.headLogin,
                headAccountRevision = Revision(0L),
                headCredentialRevision = Revision(0L),
                headEnabled = true,
                policyIssuanceEnabled = true,
                installationIssuanceEnabled = true,
                foundingBodyDigest = PayloadDigest(s.foundingBodyDigestHex),
            )
            IosOriginalTargetCustody(
                composition = composition,
                targetBinding = targetBinding,
                coordinates = coordinates,
                branchName = s.branchName,
                companyName = s.companyName,
                companyAuthorityView = companyView,
                humanReference = humanRef,
                allocationCommitment = allocation,
                targetSigningKey = targetSigningKey,
                storageKey = storageKey,
                pepperKey = pepperKey,
                sdkIdentity = sdkIdentity,
                lease = lease,
                containerBase = containerBase,
                appIdGroup = appIdGroup,
                isSimulatorFixture = isSimulatorFixture,
                rootDocumentBytes = IosP256LowS.hexToBytes(s.rootDocumentHex),
                rootPublicPointHex = s.rootPublicPointHex,
                rootFingerprint = s.rootFingerprint,
                isNewCeremoniesAllowedFn = {
                    lock.lock()
                    try { !closed && !deniedData && !deniedCeremonies && persisted.newCeremoniesAllowed }
                    finally { lock.unlock() }
                },
                readMasterSdkOriginalFn = { readMasterSdkOriginalLocked() },
                persistMasterSdkOriginalFn = { original -> persistMasterSdkOriginalLocked(original) },
                verifyHeadCredentialsForCeremonyFn = { login, secret, boot ->
                    IosSelfOwnedEnrollmentSource.verifyHeadCredentialsForCeremony(
                        composition = composition,
                        targetBinding = targetBinding,
                        containerBase = containerBase,
                        appIdGroup = appIdGroup,
                        isSimulatorFixture = isSimulatorFixture,
                        headLogin = login,
                        headSecret = secret,
                        bootSession = boot,
                    )
                },
                authenticateHeadAndSignRootCanonicalFn = { login, secret, message, boot ->
                    IosSelfOwnedEnrollmentSource.authenticateHeadAndSignRootCanonical(
                        composition = composition,
                        targetBinding = targetBinding,
                        containerBase = containerBase,
                        appIdGroup = appIdGroup,
                        isSimulatorFixture = isSimulatorFixture,
                        headLogin = login,
                        headSecret = secret,
                        canonicalMessage = message,
                        bootSession = boot,
                    )
                },
                signRootCanonicalFn = { message ->
                    IosSelfOwnedEnrollmentSource.signRootCanonical(
                        composition = composition,
                        targetBinding = targetBinding,
                        containerBase = containerBase,
                        appIdGroup = appIdGroup,
                        isSimulatorFixture = isSimulatorFixture,
                        canonicalMessage = message,
                    )
                },
                verifyHeadApprovalFn = { login, secret, frame ->
                    IosSelfOwnedEnrollmentSource.verifyHeadAndSignApproval(
                        composition = composition,
                        targetBinding = targetBinding,
                        containerBase = containerBase,
                        appIdGroup = appIdGroup,
                        isSimulatorFixture = isSimulatorFixture,
                        headLogin = login,
                        headSecret = secret,
                        approvalFrame = frame,
                    )
                },
                signRootAckFn = { ackFrame ->
                    IosSelfOwnedEnrollmentSource.signAndPersistRootAcknowledgement(
                        composition = composition,
                        targetBinding = targetBinding,
                        containerBase = containerBase,
                        appIdGroup = appIdGroup,
                        isSimulatorFixture = isSimulatorFixture,
                        ackFrame = ackFrame,
                    )
                },
                persistTargetAckFn = { receipt, signedAck ->
                    persistTargetAckLocked(receipt, signedAck)
                },
                readTargetAckFn = {
                    readTargetAckLocked()
                },
                denyNewCeremoniesFn = {
                    lock.lock()
                    try { deniedCeremonies = true } finally { lock.unlock() }
                },
                closeCustodyFn = {
                    lock.lock()
                    try { closeOwnedLocked() } finally { lock.unlock() }
                },
            )
        } finally {
            lock.unlock()
        }
    }

    private fun persistMasterSdkOriginalLocked(original: LocalMasterSdkOriginalV3) {
        lock.lock()
        try {
            check(!closed) { "iOS target custody is closed" }
            lease.assertContinuity()
            val wire = original.copyWireBytes()
            try {
                val sealed = storageKey.seal(wire, masterSdkAad)
                lease.replaceFileAtomic("ios-master-sdk-original.enc", sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            } finally {
                wire.fill(0)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun readMasterSdkOriginalLocked(): LocalMasterSdkOriginalV3? {
        lock.lock()
        try {
            check(!closed) { "iOS target custody is closed" }
            lease.assertContinuity()
            val sealed = lease.readFile("ios-master-sdk-original.enc", SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                ?: return null
            val plain = storageKey.open(sealed, masterSdkAad)
            return try {
                LocalMasterSdkOriginalV3.decode(plain)
            } finally {
                plain.fill(0)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun persistTargetAckLocked(
        receipt: LocalBranchInstallationReceiptV2,
        signedAck: LocalInstallationSignedAcknowledgementV2,
    ) {
        lock.lock()
        try {
            check(!closed) { "iOS target custody is closed" }
            lease.assertContinuity()
            val receiptBytes = receipt.copyWireBytes()
            val ackBytes = signedAck.copyWireBytes()
            try {
                val targetAckSig = signDocumentP1363(
                    targetSigningKey,
                    SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN,
                    ackBytes,
                )
                val record = IosTargetAckPersistedStateV1(
                    receiptWireHex = IosP256LowS.bytesToHex(receiptBytes),
                    receiptDigestHex = receipt.digest.value,
                    signedAckWireHex = IosP256LowS.bytesToHex(ackBytes),
                    signedAckDigestHex = sha256(ackBytes).value,
                    targetAckSignatureHex = IosP256LowS.bytesToHex(targetAckSig),
                    acknowledgedAtEpochMillis = Clock.System.now().toEpochMilliseconds(),
                )
                val encoded = iosSetupJson.encodeToString(record).encodeToByteArray()
                try {
                    val sealed = storageKey.seal(encoded, ackAad)
                    lease.replaceFileAtomic("ios-original-ack.enc", sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                } finally { encoded.fill(0) }
            } finally {
                receiptBytes.fill(0)
                ackBytes.fill(0)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun readTargetAckLocked(): IosRecordedOriginalAcknowledgementV1? {
        lock.lock()
        try {
            check(!closed) { "iOS target custody is closed" }
            lease.assertContinuity()
            val sealed = lease.readFile("ios-original-ack.enc", SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                ?: return null
            val plain = storageKey.open(sealed, ackAad)
            val record = try {
                iosSetupJson.decodeFromString<IosTargetAckPersistedStateV1>(plain.decodeToString())
            } finally { plain.fill(0) }
            val receiptBytes = IosP256LowS.hexToBytes(record.receiptWireHex)
            val ackBytes = IosP256LowS.hexToBytes(record.signedAckWireHex)
            val targetAckSig = IosP256LowS.hexToBytes(record.targetAckSignatureHex)
            return try {
                check(
                    targetSigningKey.verifyDomainSeparated(
                        SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN,
                        ackBytes,
                        IosP256LowS.p1363ToDer(targetAckSig),
                    ),
                ) { "iOS target explicit ACK signature verification failed" }
                val receipt = checkNotNull(LocalBranchInstallationWireV2.decodeReceipt(receiptBytes)) {
                    "iOS persisted receipt wire decode failed"
                }
                check(receipt.digest.value == record.receiptDigestHex) { "iOS receipt digest mismatch" }
                val ackDigest = sha256(ackBytes)
                check(ackDigest.value == record.signedAckDigestHex) { "iOS persisted signed ACK digest mismatch" }
                IosRecordedOriginalAcknowledgementV1(
                    receipt = receipt,
                    signedAckWireBytes = ackBytes,
                    signedAcknowledgementDigest = ackDigest,
                    acknowledgedAtEpochMillis = record.acknowledgedAtEpochMillis,
                )
            } finally {
                receiptBytes.fill(0)
                ackBytes.fill(0)
                targetAckSig.fill(0)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun closeOwnedLocked() {
        if (closed) return
        var firstError: Throwable? = null
        fun step(block: () -> Unit) {
            try { block() } catch (t: Throwable) {
                val existing = firstError
                if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
            }
        }
        step { pepperKey.close() }
        step { storageKey.close() }
        step { targetSigningKey.close() }
        step { metaKey.close() }
        step { lease.close() }
        if (firstError == null) {
            closed = true
            onConfirmedClose()
        } else {
            throw firstError!!
        }
    }
}

/**
 * Genuine iOS Client-only device pairing target (E3-033 / #436).
 * Owns ONLY Client-side private namespace, Keychain SDK identity, and approved Master pin;
 * never creates or touches a Master Room database.
 */
@Serializable
private data class IosClientPairingPersistedStateV1(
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

@OptIn(ExperimentalForeignApi::class)
public class IosClientPairingTarget private constructor(
    public val composition: SelfOwnedIosCompositionNamespaceV1,
    public val targetBinding: SelfOwnedIosInstalledTargetBindingV1,
    public val scope: BranchScope,
    public val deviceId: DomainId,
    public val allocationId: DomainId,
    public val originalPairingActionId: DomainId,
    public val appId: AppId,
    public val deviceName: String,
    public val sdkIdentity: IosKeychainSdkIdentityStore,
    public val storageKey: IosSelfOwnedStorageKey,
    internal val lease: IosPrivateNamespaceLease,
    public val isSimulatorFixture: Boolean,
    private var state: IosClientPairingPersistedStateV1,
    private val aad: ByteArray,
    private val onConfirmedClose: () -> Unit,
) {
    private val lock = NSRecursiveLock()
    private var closed = false

    public val approvedMasterFingerprint: PeerFingerprint?
        get() = lock.withRecursiveLock { state.approvedMasterFingerprint?.let(::PeerFingerprint) }

    public val approvedMasterDeviceId: DomainId?
        get() = lock.withRecursiveLock { state.approvedMasterDeviceId?.let(::DomainId) }

    public val approvedMasterPeerId: PeerId?
        get() = lock.withRecursiveLock { state.approvedMasterPeerId?.let(::PeerId) }

    public val approvedMasterDeviceName: String?
        get() = lock.withRecursiveLock { state.approvedMasterDeviceName }

    public fun recordApprovedMasterPin(
        masterDeviceId: DomainId,
        masterPeerId: PeerId,
        masterFingerprint: PeerFingerprint,
        masterDeviceName: String,
    ): Unit = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.assertContinuity()
        val updated = state.copy(
            approvedMasterDeviceId = masterDeviceId.value,
            approvedMasterPeerId = masterPeerId.value,
            approvedMasterFingerprint = masterFingerprint.value,
            approvedMasterDeviceName = masterDeviceName,
        )
        val encoded = iosSetupJson.encodeToString(updated).encodeToByteArray()
        try {
            val sealed = storageKey.seal(encoded, aad)
            lease.replaceFileAtomic(STATE_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        } finally { encoded.fill(0) }
        state = updated
    }

    public fun assertContinuity() {
        lock.withRecursiveLock {
            check(!closed) { "iOS Client pairing target is closed" }
            lease.assertContinuity()
        }
    }

    public fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.readJournalFile(journalScope, name, maximumBytes)
    }

    public fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int): Unit = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
    }

    public fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int): Unit = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
    }

    public fun listJournalFileNames(journalScope: String, prefix: String = ""): List<String> = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.listJournalFileNames(journalScope, prefix)
    }

    public fun deleteJournalFileIfPresent(journalScope: String, name: String): Unit = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.deleteJournalFileIfPresent(journalScope, name)
    }

    public fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.readLegacyRootJournalFile(name, maximumBytes)
    }

    public fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int): Unit = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
    }

    public fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int): Unit = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
    }

    public fun listLegacyRootJournalFileNames(prefix: String = ""): List<String> = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.listLegacyRootJournalFileNames(prefix)
    }

    public fun deleteLegacyRootJournalFileIfPresent(name: String): Unit = lock.withRecursiveLock {
        check(!closed) { "iOS Client pairing target is closed" }
        lease.deleteLegacyRootJournalFileIfPresent(name)
    }

    public fun close(): Unit = lock.withRecursiveLock {
        if (closed) return@withRecursiveLock
        var firstError: Throwable? = null
        fun step(block: () -> Unit) {
            try { block() } catch (t: Throwable) {
                val existing = firstError
                if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
            }
        }
        step { storageKey.close() }
        step { lease.close() }
        if (firstError == null) {
            closed = true
            onConfirmedClose()
        } else {
            throw firstError!!
        }
    }

    override fun toString(): String = "IosClientPairingTarget([REDACTED])"

    public companion object {
        private const val LANE_DIR = "client-target-v1"
        private const val STATE_FILE = "ios-client-pairing.enc"
        private val activeLock = NSRecursiveLock()
        private val activeOwners = mutableSetOf<String>()

        public fun prepareOrOpenProduction(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            scope: BranchScope?,
            deviceName: String?,
            originalOnly: Boolean,
        ): IosClientPairingTarget? {
            val accepted = when (val res = acceptProductionIosTargetBinding(expectedTarget, allowEstablishMarker = !originalOnly)) {
                is SelfOwnedInstalledIdentityResultV2.Data -> res.value
                is SelfOwnedInstalledIdentityResultV2.Refused -> return null
            }
            return openInternal(
                composition = composition,
                targetBinding = accepted,
                containerBase = iosApplicationSupportBasePath(),
                appIdGroup = expectedTarget.appIdGroup,
                scope = scope,
                deviceName = deviceName,
                originalOnly = originalOnly,
                isSimulatorFixture = false,
            )
        }

        public fun prepareForSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
            scope: BranchScope,
            deviceName: String,
            deviceId: DomainId = DomainId.random(),
            appId: AppId = iosCompositionProfile(composition).appId(scope),
        ): IosClientPairingTarget {
            check(!iosInstalledIdentityPhysicalDeviceTarget) {
                "iOS simulator fixture client pairing target is refused on physical iOS targets"
            }
            return requireNotNull(
                openInternal(
                    composition = composition,
                    targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget),
                    containerBase = containerBase,
                    appIdGroup = null,
                    scope = scope,
                    deviceName = deviceName,
                    originalOnly = false,
                    isSimulatorFixture = true,
                    explicitDeviceId = deviceId,
                    explicitAppId = appId,
                ),
            )
        }

        public fun openExistingForSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
        ): IosClientPairingTarget? {
            check(!iosInstalledIdentityPhysicalDeviceTarget) {
                "iOS simulator fixture client pairing target is refused on physical iOS targets"
            }
            return openInternal(
                composition = composition,
                targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget),
                containerBase = containerBase,
                appIdGroup = null,
                scope = null,
                deviceName = null,
                originalOnly = true,
                isSimulatorFixture = true,
            )
        }

        private fun openInternal(
            composition: SelfOwnedIosCompositionNamespaceV1,
            targetBinding: SelfOwnedIosInstalledTargetBindingV1,
            containerBase: String,
            appIdGroup: String?,
            scope: BranchScope?,
            deviceName: String?,
            originalOnly: Boolean,
            isSimulatorFixture: Boolean,
            explicitDeviceId: DomainId? = null,
            explicitAppId: AppId? = null,
        ): IosClientPairingTarget? {
            val slotKey = "$containerBase|${composition.directoryLabel}|$LANE_DIR"
            activeLock.lock()
            val acquiredSlot = try {
                if (slotKey in activeOwners) false else { activeOwners += slotKey; true }
            } finally { activeLock.unlock() }
            if (!acquiredSlot) return null

            var lease: IosPrivateNamespaceLease? = null
            var storageKey: IosSelfOwnedStorageKey? = null
            try {
                val laneParent = if (originalOnly) {
                    if (!iosSubdirectoryExists(containerBase, LANE_DIR)) {
                        releaseSlot(slotKey)
                        return null
                    }
                    "${containerBase.trimEnd('/')}/$LANE_DIR"
                } else {
                    iosEnsureSubdirectory(containerBase, LANE_DIR)
                }
                val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
                lease = try {
                    IosPrivateNamespaceLease.openExisting(
                        expectedTarget = targetBinding.target,
                        composition = composition,
                        containerBase = laneParent,
                        requireObservedFileProtection = requireProtection,
                    )
                } catch (_: Throwable) {
                    if (originalOnly) {
                        releaseSlot(slotKey)
                        return null
                    }
                    IosPrivateNamespaceLease.createNew(
                        expectedTarget = targetBinding.target,
                        composition = composition,
                        containerBase = laneParent,
                        requireObservedFileProtection = requireProtection,
                    )
                }
                val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
                val keyId = iosProfileKeyId(composition, "client-tgt-$keySalt")
                val purpose = "ios-cli-t-$keySalt"
                storageKey = try {
                    IosSelfOwnedStorageKey.reopenExistingOnly(composition, purpose, keyId, appIdGroup)
                } catch (entitlement: IosKeychainEntitlementUnavailableException) {
                    throw entitlement
                } catch (missing: Throwable) {
                    if (originalOnly) throw missing
                    IosSelfOwnedStorageKey.createNew(composition, purpose, keyId, appIdGroup)
                }
                val aad = "ukkera.ios.client-target/v1|${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
                val existing = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                val persisted = if (existing != null) {
                    val plain = storageKey.open(existing, aad)
                    try {
                        iosSetupJson.decodeFromString<IosClientPairingPersistedStateV1>(plain.decodeToString())
                    } finally { plain.fill(0) }
                } else {
                    if (originalOnly || scope == null || deviceName == null) {
                        storageKey.close()
                        lease.close()
                        releaseSlot(slotKey)
                        return null
                    }
                    val deviceId = explicitDeviceId ?: DomainId.random()
                    val allocationId = DomainId.random()
                    val pairingActionId = DomainId.random()
                    val resolvedAppId = explicitAppId ?: iosCompositionProfile(composition).appId(scope)
                    val next = IosClientPairingPersistedStateV1(
                        scopeIds = listOf(scope.organizationId.value, scope.companyId.value, scope.branchId.value),
                        deviceId = deviceId.value,
                        allocationId = allocationId.value,
                        originalPairingActionId = pairingActionId.value,
                        appId = resolvedAppId.value,
                        deviceName = deviceName,
                        clientPeerId = DomainId.random().value,
                        clientFingerprint = sha256("ios-client-peer|${deviceId.value}|${allocationId.value}".encodeToByteArray()).value,
                    )
                    val encoded = iosSetupJson.encodeToString(next).encodeToByteArray()
                    try {
                        val sealed = storageKey.seal(encoded, aad)
                        lease.replaceFileAtomic(STATE_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                    } finally { encoded.fill(0) }
                    next
                }
                val resolvedScope = BranchScope(
                    DomainId(persisted.scopeIds[0]),
                    DomainId(persisted.scopeIds[1]),
                    DomainId(persisted.scopeIds[2]),
                )
                val resolvedAllocId = DomainId(persisted.allocationId)
                val sdkIdentity = IosKeychainSdkIdentityStore(composition, resolvedAllocId, appIdGroup)
                return IosClientPairingTarget(
                    composition = composition,
                    targetBinding = targetBinding,
                    scope = resolvedScope,
                    deviceId = DomainId(persisted.deviceId),
                    allocationId = resolvedAllocId,
                    originalPairingActionId = DomainId(persisted.originalPairingActionId),
                    appId = AppId(persisted.appId),
                    deviceName = persisted.deviceName,
                    sdkIdentity = sdkIdentity,
                    storageKey = storageKey,
                    lease = lease,
                    isSimulatorFixture = isSimulatorFixture,
                    state = persisted,
                    aad = aad,
                    onConfirmedClose = { releaseSlot(slotKey) },
                )
            } catch (entitlement: IosKeychainEntitlementUnavailableException) {
                runCatching { storageKey?.close() }
                runCatching { lease?.close() }
                releaseSlot(slotKey)
                throw entitlement
            } catch (_: Throwable) {
                runCatching { storageKey?.close() }
                runCatching { lease?.close() }
                releaseSlot(slotKey)
                return null
            }
        }

        private fun releaseSlot(slotKey: String) {
            activeLock.lock()
            try { activeOwners.remove(slotKey) } finally { activeLock.unlock() }
        }
    }
}

private inline fun <T> NSRecursiveLock.withRecursiveLock(block: () -> T): T {
    lock()
    return try { block() } finally { unlock() }
}
