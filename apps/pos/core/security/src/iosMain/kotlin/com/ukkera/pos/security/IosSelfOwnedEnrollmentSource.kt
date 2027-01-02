package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.encodeToString
import platform.Foundation.NSRecursiveLock
import kotlin.coroutines.cancellation.CancellationException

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
    private sealed interface ProvisionerSlotState {
        data object Opening : ProvisionerSlotState
        data object UncertainClose : ProvisionerSlotState
        class Active(val provisioner: IosLocalProvisionerV1) : ProvisionerSlotState
    }

    private val activeLock = NSRecursiveLock()
    private val activeProvisioners = mutableMapOf<String, ProvisionerSlotState>()
    private val slotLaneLocks = mutableMapOf<String, NSRecursiveLock>()

    private fun slotLaneLock(slotKey: String): NSRecursiveLock {
        activeLock.lock()
        return try {
            slotLaneLocks.getOrPut(slotKey) { NSRecursiveLock() }
        } finally {
            activeLock.unlock()
        }
    }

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
            containerBase = iosSetupApplicationSupportBasePath(),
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
        val laneLock = slotLaneLock(slotKey)
        activeLock.lock()
        val existingState = try { activeProvisioners[slotKey] } finally { activeLock.unlock() }
        if (existingState != null) {
            val failure = if (existingState is ProvisionerSlotState.UncertainClose) {
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN
            } else {
                SelfOwnedInstallationFailureV1.BUSY
            }
            return LocalProvisionerOpenResult.Unavailable(failure)
        }

        return laneLock.withRecursiveLock {
            activeLock.lock()
            val blockedState = try {
                val existing = activeProvisioners[slotKey]
                if (existing != null) existing
                else {
                    activeProvisioners[slotKey] = ProvisionerSlotState.Opening
                    null
                }
            } finally { activeLock.unlock() }
            if (blockedState != null) {
                val failure = if (blockedState is ProvisionerSlotState.UncertainClose) {
                    SelfOwnedInstallationFailureV1.STATE_UNCERTAIN
                } else {
                    SelfOwnedInstallationFailureV1.BUSY
                }
                return@withRecursiveLock LocalProvisionerOpenResult.Unavailable(failure)
            }

            var lease: IosPrivateNamespaceLease? = null
            var stateKey: IosSelfOwnedStorageKey? = null
            var pepperKey: IosSelfOwnedStorageKey? = null
            try {
                val laneParent = if (originalOnly) {
                    if (!iosSetupSubdirectoryExists(containerBase, LANE_DIR)) {
                        releaseSlot(slotKey)
                        return@withRecursiveLock LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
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
                        return@withRecursiveLock LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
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
                    laneSyncLock = laneLock,
                    onConfirmedClose = { closedProvisioner -> releaseProvisionerSlot(slotKey, closedProvisioner) },
                    onUncertainClose = { markSlotUncertain(slotKey) },
                )
                activeLock.lock()
                try { activeProvisioners[slotKey] = ProvisionerSlotState.Active(provisioner) } finally { activeLock.unlock() }
                LocalProvisionerOpenResult.Opened(provisioner)
            } catch (entitlement: IosKeychainEntitlementUnavailableException) {
                runCatching { pepperKey?.close() }
                runCatching { stateKey?.close() }
                val openLease = lease
                val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
                if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                throw entitlement
            } catch (cancelled: CancellationException) {
                runCatching { pepperKey?.close() }
                runCatching { stateKey?.close() }
                val openLease = lease
                val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
                if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                throw cancelled
            } catch (_: Throwable) {
                runCatching { pepperKey?.close() }
                runCatching { stateKey?.close() }
                val openLease = lease
                val leaseClosed = openLease == null || runCatching { openLease.close() }.isSuccess
                if (leaseClosed) releaseSlot(slotKey) else markSlotUncertain(slotKey)
                LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }
    }

    private fun releaseSlot(slotKey: String) {
        activeLock.lock()
        try { activeProvisioners.remove(slotKey) } finally { activeLock.unlock() }
    }

    private fun releaseProvisionerSlot(slotKey: String, expected: IosLocalProvisionerV1) {
        activeLock.lock()
        try {
            val current = activeProvisioners[slotKey]
            if (current is ProvisionerSlotState.Active && current.provisioner === expected) {
                activeProvisioners.remove(slotKey)
            }
        } finally { activeLock.unlock() }
    }

    private fun markSlotUncertain(slotKey: String) {
        activeLock.lock()
        try { activeProvisioners[slotKey] = ProvisionerSlotState.UncertainClose } finally { activeLock.unlock() }
    }

    /**
     * Executes [block] against the provisioner custody lane, reusing any open [IosLocalProvisionerV1]
     * in this process under its shared per-slot [NSRecursiveLock] to avoid POSIX `flock(LOCK_EX | LOCK_NB)`
     * self-contention and prevent concurrent `close()` from tearing down the borrowed lane while
     * [block] is executing.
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
        val laneLock = slotLaneLock(slotKey)
        return laneLock.withRecursiveLock {
            activeLock.lock()
            val slotState = try { activeProvisioners[slotKey] } finally { activeLock.unlock() }
            when (slotState) {
                is ProvisionerSlotState.Active -> {
                    val borrowed = slotState.provisioner.tryBorrowLane(block)
                    if (borrowed != null) return@withRecursiveLock borrowed.value
                    check(slotState.provisioner.isCloseConfirmed()) {
                        "iOS provisioner lane closure is unconfirmed"
                    }
                }
                ProvisionerSlotState.UncertainClose ->
                    error("iOS provisioner lane closure is unconfirmed")
                ProvisionerSlotState.Opening ->
                    error("iOS provisioner lane is opening")
                null -> Unit
            }
            val laneParent = "${containerBase.trimEnd('/')}/$LANE_DIR"
            if (!iosSetupSubdirectoryExists(containerBase, LANE_DIR)) return@withRecursiveLock onMissingLane()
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
                block(lease, stateKey, pepperKey, pepperKeyId)
            } finally {
                var closeError: Throwable? = null
                var leaseClosed = false
                fun closeStep(stepBlock: () -> Unit) {
                    runCatching(stepBlock).onFailure { err ->
                        val existing = closeError
                        if (existing == null) closeError = err else if (existing !== err) existing.addSuppressed(err)
                    }
                }
                closeStep { pepperKey?.close() }
                closeStep { stateKey?.close() }
                closeStep {
                    lease.close()
                    leaseClosed = true
                }
                if (!leaseClosed) {
                    markSlotUncertain(slotKey)
                }
                if (closeError != null) throw closeError
            }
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
        } catch (cancelled: CancellationException) {
            throw cancelled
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
            iosSetupCustodyJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
        val prepHex = state.preparationDocumentHex ?: return@withProvisionerLane null
        val rootHex = state.rootDocumentHex ?: return@withProvisionerLane null
        val delHex = state.delegationDocumentHex ?: return@withProvisionerLane null
        val coordIds = state.coordinatesIds ?: return@withProvisionerLane null
        val branchName = state.branchName ?: return@withProvisionerLane null
        IosPreparedCompanyAndBranchBundle(
            state = state,
            coordinates = decodeIosAllocationCoordinates(coordIds),
            branchName = branchName,
            rootDocBytes = IosP256LowS.hexToBytes(rootHex),
            delegationDocBytes = IosP256LowS.hexToBytes(delHex),
            preparationDocBytes = IosP256LowS.hexToBytes(prepHex),
        )
    }

    /** Verifies head credentials with durable throttling and constant-time comparison, then signs the human approval. */
    internal fun verifyHeadAndSignApproval(
        composition: SelfOwnedIosCompositionNamespaceV1,
        targetBinding: SelfOwnedIosInstalledTargetBindingV1,
        containerBase: String,
        appIdGroup: String?,
        isSimulatorFixture: Boolean,
        headLogin: String,
        headSecret: CharArray,
        approvalFrame: LocalInstallationApprovalFrameV2,
        bootSession: IosOriginalBootSession = IosOriginalBootSession.observe(),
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
            val (refusal, state) = verifyHeadCredentialsInLane(
                composition = composition,
                targetBinding = targetBinding,
                lease = lease,
                stateKey = stateKey,
                pepperKey = actualPepper,
                pepperKeyId = pepperKeyId,
                headLogin = headLogin,
                headSecret = headSecret,
                bootSession = bootSession,
                requirePurpose = LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE,
            )
            if (refusal != null || state == null) return@withProvisionerLane null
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
                signIosCustodyDocumentP1363(headSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, frameBytes)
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
                iosSetupCustodyJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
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
                signIosCustodyDocumentP1363(rootSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, frameBytes)
            } finally { frameBytes.fill(0) }
            val signedAck = LocalBranchInstallationWireV2.signedAcknowledgement(ackFrame, sig)
            val signedAckBytes = signedAck.copyWireBytes()
            val updated = try {
                state.copy(
                    acknowledgedReceiptDigestHex = ackFrame.receiptDigest.value,
                    acknowledgedSignedAckHex = IosP256LowS.bytesToHex(signedAckBytes),
                )
            } finally { signedAckBytes.fill(0) }
            val encoded = iosSetupCustodyJson.encodeToString(updated).encodeToByteArray()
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
            iosSetupCustodyJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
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
                accountRevision = state.headAccountRevision,
                credentialRevision = state.headCredentialRevision,
                enabled = state.headEnabled,
                policyRevision = state.headPolicyRevision,
                policyEnabled = state.headEnabled && state.policyIssuanceEnabled,
                installationRevision = state.headInstallationRevision,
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
        requirePurpose: LocalCompanyHeadPurposeV1? = null,
    ): Pair<SelfOwnedInstallationFailureV1?, IosProvisionerPersistedStateV1?> {
        val aad = "$AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
        fun persist(updated: IosProvisionerPersistedStateV1) {
            val encoded = iosSetupCustodyJson.encodeToString(updated).encodeToByteArray()
            try {
                val nextSealed = stateKey.seal(encoded, aad)
                lease.replaceFileAtomic(STATE_FILE, nextSealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            } finally { encoded.fill(0) }
        }
        val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE to null
        val plain = stateKey.open(sealed, aad)
        var state = try {
            iosSetupCustodyJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
        if (!state.enrollmentRetained) return SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE to null
        if (!state.headEnabled) return SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN to null
        if (requirePurpose == LocalCompanyHeadPurposeV1.POLICY_PUBLISH && !state.policyIssuanceEnabled) {
            return SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN to null
        }
        if (requirePurpose == LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE && !state.installationIssuanceEnabled) {
            return SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN to null
        }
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
            iosSetupCustodyJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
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
                iosSetupCustodyJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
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
            signIosCustodyDocumentP1363(rootSigningKey, SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN, endorsementMessage)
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
        } catch (cancelled: CancellationException) {
            throw cancelled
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
