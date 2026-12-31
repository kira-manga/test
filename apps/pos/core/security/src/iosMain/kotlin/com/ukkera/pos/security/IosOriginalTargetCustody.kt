package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.encodeToString
import platform.Foundation.NSRecursiveLock
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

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
            signIosCustodyDocumentP1363(targetSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, frameBytes)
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
        require(sameIosAllocationCoordinates(c, coordinates)) { "iOS receipt coordinates disagree with target custody" }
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
    private sealed interface OwnerSlotState {
        data object Active : OwnerSlotState
        data object UncertainClose : OwnerSlotState
    }
    private val activeLock = NSRecursiveLock()
    private val activeOwners = mutableMapOf<String, OwnerSlotState>()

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
            containerBase = iosSetupApplicationSupportBasePath(),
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
        val blockedState = try {
            val existing = activeOwners[slotKey]
            if (existing != null) existing
            else {
                activeOwners[slotKey] = OwnerSlotState.Active
                null
            }
        } finally { activeLock.unlock() }
        if (blockedState != null) {
            val failure = if (blockedState is OwnerSlotState.UncertainClose) {
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN
            } else {
                SelfOwnedInstallationFailureV1.BUSY
            }
            return SelfOwnedNativeOpenResult.Unresolved(failure)
        }

        var lease: IosPrivateNamespaceLease? = null
        var metaKey: IosSelfOwnedStorageKey? = null
        var targetSigningKey: IosSelfOwnedSigningKey? = null
        var storageKey: IosSelfOwnedStorageKey? = null
        var pepperKey: IosSelfOwnedStorageKey? = null
        try {
            val laneParent = if (!preparation) {
                if (!iosSetupSubdirectoryExists(containerBase, TARGET_LANE_DIR)) {
                    releaseSlot(slotKey)
                    return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                "${containerBase.trimEnd('/')}/$TARGET_LANE_DIR"
            } else {
                iosSetupEnsureSubdirectory(containerBase, TARGET_LANE_DIR)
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
                    iosSetupCustodyJson.decodeFromString<IosTargetBindingPersistedStateV1>(plain.decodeToString())
                } finally { plain.fill(0) }
            } else {
                if (!preparation) {
                    val keyClosed = runCatching { metaKey.close() }.isSuccess
                    val leaseClosed = runCatching { lease.close() }.isSuccess
                    if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                    return SelfOwnedNativeOpenResult.Unresolved(
                        if (keyClosed && leaseClosed) SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED
                        else SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
                    )
                }
                val prepared = IosSelfOwnedEnrollmentSource.readPersistedPreparationForTarget(
                    composition = composition,
                    targetBinding = targetBinding,
                    containerBase = containerBase,
                    appIdGroup = appIdGroup,
                    isSimulatorFixture = isSimulatorFixture,
                ) ?: run {
                    val keyClosed = runCatching { metaKey.close() }.isSuccess
                    val leaseClosed = runCatching { lease.close() }.isSuccess
                    if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                    return SelfOwnedNativeOpenResult.Unresolved(
                        if (keyClosed && leaseClosed) SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED
                        else SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
                    )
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
                val sigBytes = signIosCustodyDocumentP1363(tSignKey, SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, bodyBytes)
                val bindingObj = SelfOwnedIosNativeBindingV1(bodyBytes, sigBytes)
                val bindingDigest = bindingObj.wireDigest().value

                val next = IosTargetBindingPersistedStateV1(
                    coordinatesIds = encodeIosAllocationCoordinates(coords),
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
                val encoded = iosSetupCustodyJson.encodeToString(next).encodeToByteArray()
                try {
                    val sealed = metaKey.seal(encoded, bindingAad)
                    lease.replaceFileAtomic(BINDING_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                } finally { encoded.fill(0) }
                next
            }

            val coords = decodeIosAllocationCoordinates(persisted.coordinatesIds)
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
                onUncertainClose = { markSlotUncertain(slotKey) },
            )
            return SelfOwnedNativeOpenResult.Opened(SelfOwnedLocalSecurityContext(controller))
        } catch (entitlement: IosKeychainEntitlementUnavailableException) {
            runCatching { pepperKey?.close() }
            runCatching { storageKey?.close() }
            runCatching { targetSigningKey?.close() }
            runCatching { metaKey?.close() }
            val openLease = lease
            val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
            if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
            throw entitlement
        } catch (cancelled: CancellationException) {
            runCatching { pepperKey?.close() }
            runCatching { storageKey?.close() }
            runCatching { targetSigningKey?.close() }
            runCatching { metaKey?.close() }
            val openLease = lease
            val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
            if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
            throw cancelled
        } catch (failure: Throwable) {
            runCatching { pepperKey?.close() }
            runCatching { storageKey?.close() }
            runCatching { targetSigningKey?.close() }
            runCatching { metaKey?.close() }
            val openLease = lease
            val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
            if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
            runCatching {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "native.owner",
                    event = "ios_target_open_state_uncertain",
                    message = "iOS target custody open entered STATE_UNCERTAIN: phase=open_internal; type=${failure::class.simpleName ?: "Throwable"}",
                )
            }
            return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    private fun releaseSlot(slotKey: String) {
        activeLock.lock()
        try { activeOwners.remove(slotKey) } finally { activeLock.unlock() }
    }

    private fun markSlotUncertain(slotKey: String) {
        activeLock.lock()
        try { activeOwners[slotKey] = OwnerSlotState.UncertainClose } finally { activeLock.unlock() }
        runCatching {
            com.ukkera.pos.diagnostics.PosDiag.fatal(
                component = "native.owner",
                event = "ios_target_slot_uncertain",
                message = "iOS target custody slot entered STATE_UNCERTAIN: phase=mark_slot_uncertain",
            )
        }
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
    private val onUncertainClose: () -> Unit = {},
) : SelfOwnedNativeContextController, SelfOwnedCompanyBusinessPublicationsOwner {
    private val lock = NSRecursiveLock()
    private var closed = false
    private var closeUncertain = false
    private var transferred = false
    private var deniedCeremonies = false
    private var deniedData = false
    private var publicationsController: IosLocalCompanyBusinessPublicationsController? = null

    private val coordinates: SelfOwnedAllocationCoordinatesV1 = decodeIosAllocationCoordinates(persisted.coordinatesIds)
    private val ackAad: ByteArray =
        "ukkera.ios.target.ack/v1|${composition.directoryLabel}|${coordinates.installationId.value}".encodeToByteArray()
    private val masterSdkAad: ByteArray =
        "ukkera.ios.target.master-sdk-original/v3|${composition.directoryLabel}|${coordinates.installationId.value}".encodeToByteArray()

    override val compositionProfile: LocalCompositionSdkProfileV1 = iosSetupCompositionProfile(composition)

    override val materialAtOpen: SelfOwnedNativeMaterialView = buildMaterial(persisted)

    private fun buildMaterial(s: IosTargetBindingPersistedStateV1): SelfOwnedNativeMaterialView =
        SelfOwnedNativeMaterialView(
            coordinates = decodeIosAllocationCoordinates(s.coordinatesIds),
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
                iosSetupCustodyJson.decodeFromString<IosTargetBindingPersistedStateV1>(plain.decodeToString())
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
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            runCatching {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "native.owner",
                    event = "ios_target_readback_state_uncertain",
                    message = "iOS target binding readback entered STATE_UNCERTAIN: phase=read_original_binding; type=${failure::class.simpleName ?: "Throwable"}",
                )
            }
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
            if (closeUncertain) return SelfOwnedNativeWithdrawal.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            if (closed) return SelfOwnedNativeWithdrawal.Retained
            lease.assertContinuity()
            val updated = persisted.copy(newCeremoniesAllowed = false)
            val encoded = iosSetupCustodyJson.encodeToString(updated).encodeToByteArray()
            try {
                val sealed = metaKey.seal(encoded, bindingAad)
                lease.replaceFileAtomic("ios-target-binding.enc", sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            } finally { encoded.fill(0) }
            persisted = updated
            SelfOwnedNativeWithdrawal.Retained
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            runCatching {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "native.owner",
                    event = "ios_target_withdraw_state_uncertain",
                    message = "iOS target ceremony withdrawal entered STATE_UNCERTAIN: phase=withdraw_ceremonies; type=${failure::class.simpleName ?: "Throwable"}",
                )
            }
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
                val targetAckSig = signIosCustodyDocumentP1363(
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
                val encoded = iosSetupCustodyJson.encodeToString(record).encodeToByteArray()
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
                iosSetupCustodyJson.decodeFromString<IosTargetAckPersistedStateV1>(plain.decodeToString())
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
        closed = true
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
        val error = firstError
        if (error == null) {
            onConfirmedClose()
        } else {
            closeUncertain = true
            runCatching {
                com.ukkera.pos.diagnostics.PosDiag.fatal(
                    component = "native.owner",
                    event = "ios_target_close_uncertain",
                    message = "iOS target custody close entered STATE_UNCERTAIN: phase=close_owned; type=${error::class.simpleName ?: "Throwable"}",
                )
            }
            onUncertainClose()
            throw error
        }
    }
}
