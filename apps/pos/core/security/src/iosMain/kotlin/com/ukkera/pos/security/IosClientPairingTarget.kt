package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.encodeToString
import platform.Foundation.NSRecursiveLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * Genuine iOS Client-only device pairing target (E3-033 / #436).
 * Owns ONLY Client-side private namespace, Keychain SDK identity, and approved Master pin;
 * never creates or touches a Master Room database.
 */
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
    private val onUncertainClose: () -> Unit = {},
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
        val encoded = iosSetupCustodyJson.encodeToString(updated).encodeToByteArray()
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
        closed = true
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
            onConfirmedClose()
        } else {
            onUncertainClose()
            throw firstError!!
        }
    }

    override fun toString(): String = "IosClientPairingTarget([REDACTED])"

    public companion object {
        private const val LANE_DIR = "client-target-v1"
        private const val STATE_FILE = "ios-client-pairing.enc"
        private sealed interface OwnerSlotState {
            data object Active : OwnerSlotState
            data object UncertainClose : OwnerSlotState
        }
        private val activeLock = NSRecursiveLock()
        private val activeOwners = mutableMapOf<String, OwnerSlotState>()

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
                containerBase = iosSetupApplicationSupportBasePath(),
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
            appId: AppId = iosSetupCompositionProfile(composition).appId(scope),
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
                if (slotKey in activeOwners) false
                else {
                    activeOwners[slotKey] = OwnerSlotState.Active
                    true
                }
            } finally { activeLock.unlock() }
            if (!acquiredSlot) return null

            var lease: IosPrivateNamespaceLease? = null
            var storageKey: IosSelfOwnedStorageKey? = null
            try {
                val laneParent = if (originalOnly) {
                    if (!iosSetupSubdirectoryExists(containerBase, LANE_DIR)) {
                        releaseSlot(slotKey)
                        return null
                    }
                    "${containerBase.trimEnd('/')}/$LANE_DIR"
                } else {
                    iosSetupEnsureSubdirectory(containerBase, LANE_DIR)
                }
                val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
                lease = try {
                    IosPrivateNamespaceLease.openExisting(
                        expectedTarget = targetBinding.target,
                        composition = composition,
                        containerBase = laneParent,
                        requireObservedFileProtection = requireProtection,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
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
                } catch (cancelled: CancellationException) {
                    throw cancelled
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
                        iosSetupCustodyJson.decodeFromString<IosClientPairingPersistedStateV1>(plain.decodeToString())
                    } finally { plain.fill(0) }
                } else {
                    if (originalOnly || scope == null || deviceName == null) {
                        runCatching { storageKey.close() }
                        val leaseClosed = runCatching { lease.close() }.isSuccess
                        if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                        return null
                    }
                    val deviceId = explicitDeviceId ?: DomainId.random()
                    val allocationId = DomainId.random()
                    val pairingActionId = DomainId.random()
                    val resolvedAppId = explicitAppId ?: iosSetupCompositionProfile(composition).appId(scope)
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
                    val encoded = iosSetupCustodyJson.encodeToString(next).encodeToByteArray()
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
                    onUncertainClose = { markSlotUncertain(slotKey) },
                )
            } catch (entitlement: IosKeychainEntitlementUnavailableException) {
                runCatching { storageKey?.close() }
                val openLease = lease
                val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
                if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                throw entitlement
            } catch (cancelled: CancellationException) {
                runCatching { storageKey?.close() }
                val openLease = lease
                val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
                if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                throw cancelled
            } catch (_: Throwable) {
                runCatching { storageKey?.close() }
                val openLease = lease
                val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
                if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                return null
            }
        }

        private fun releaseSlot(slotKey: String) {
            activeLock.lock()
            try { activeOwners.remove(slotKey) } finally { activeLock.unlock() }
        }

        private fun markSlotUncertain(slotKey: String) {
            activeLock.lock()
            try { activeOwners[slotKey] = OwnerSlotState.UncertainClose } finally { activeLock.unlock() }
        }
    }
}
