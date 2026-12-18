package com.ukkera.pos.security

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

/**
 * Shared original native target owner over a platform's native custody. Neither entry point opens
 * SQLite/Room, creates an employee, signs a complete definition, reads an installation receipt or
 * grants writer use. There is no supplied packet/root/path/key/provider/clock factory; the platform
 * object supplies only its own OS-observed native custody.
 */
internal object SelfOwnedInstallationOwnerCore {
    suspend fun prepare(platform: SelfOwnedOriginalPlatform, profile: SelfOwnedNativeProfileV1): SelfOwnedNativeOpenResult =
        acquire(platform, preparation = true, profile = profile)

    /**
     * Additive company-rooted preparation for an independently enrolled additional-branch Master
     * (serial > 1) on a separate installed target. The supplied packet is DATA until its root,
     * delegation, issuer grant signature chain and OS-observed target identity are verified here.
     */
    suspend fun prepareAdditionalBranch(
        platform: SelfOwnedOriginalPlatform,
        profile: SelfOwnedNativeProfileV1,
        packet: SelfOwnedPreparationPacketV2,
    ): SelfOwnedNativeOpenResult = acquire(platform, preparation = true, profile = profile, additionalBranchPacket = packet)

    /** Existing-only: refusal is unresolved, never a safe-absence or create-new-company permission. */
    suspend fun open(platform: SelfOwnedOriginalPlatform, profile: SelfOwnedNativeProfileV1): SelfOwnedNativeOpenResult =
        acquire(platform, preparation = false, profile = profile)

    /** The downstream database factory gets only THIS original native driver's exact object. */
    suspend fun openRoomDriver(custody: SelfOwnedNativeHistoryCustody): AndroidSelfOwnedRoomDriver =
        (custody.controller as? AndroidSelfOwnedInstallationLifetime ?: error("Original native custody required")).openRoomDriver()
    suspend fun finishRoomOpen(custody: SelfOwnedNativeHistoryCustody, driver: AndroidSelfOwnedRoomDriver): Unit =
        (custody.controller as? AndroidSelfOwnedInstallationLifetime ?: error("Original native custody required")).finishRoomOpen(driver)

    /** Current original DATA for an already retained Host resource (existing-only yield). */
    suspend fun yieldExistingMasterSdkForHost(custody: SelfOwnedNativeHistoryCustody,
        expectedCurrentSnapshot: OriginalNativeHistorySnapshot): LocalMasterSdkOriginal =
        (custody.controller as? AndroidSelfOwnedInstallationLifetime ?: error("Original native custody required"))
            .yieldExistingMasterSdkForHost(expectedCurrentSnapshot)

    private suspend fun acquire(platform: SelfOwnedOriginalPlatform, preparation: Boolean,
        profile: SelfOwnedNativeProfileV1,
        additionalBranchPacket: SelfOwnedPreparationPacketV2? = null): SelfOwnedNativeOpenResult {
        val lease = AndroidProvisionerProcessLease.acquire(profile)
            ?: return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.BUSY)
        val work = try { AndroidOwnedInstallationWork(lease, platform.process) } catch (_: Throwable) {
            // Construction precedes all registry/namespace/key opens.
            lease.releaseUnusedBeforeNativeOpen()
            return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        }
        val retained = AtomicReference<AndroidSelfOwnedInstallationLifetime?>(null)
        var delivered = false
        try {
            val lifetime = AndroidSelfOwnedInstallationLifetime(platform, work, profile)
            retained.set(lifetime) // Retain partial ownership BEFORE dispatch/native acquisition.
            return when (val result = work.run {
                object : AndroidOwnedTask<AndroidSelfOwnedInstallationLifetime> {
                    override fun execute(): AndroidSelfOwnedInstallationLifetime {
                        if (preparation) lifetime.prepareOriginalNative(additionalBranchPacket) else lifetime.openOriginalNative()
                        return lifetime
                    }
                    override fun discard(value: AndroidSelfOwnedInstallationLifetime) { value.closeNative() }
                    override fun clearInputs() = Unit
                }
            }) {
                is AndroidOwnedResult.Value -> {
                    val context = SelfOwnedLocalSecurityContext(result.value)
                    val opened = SelfOwnedNativeOpenResult.Opened(context)
                    delivered = true
                    opened
                }
                is AndroidOwnedResult.Unavailable -> SelfOwnedNativeOpenResult.Unresolved(result.reason)
            }
        } finally {
            if (!delivered) {
                // Cancellation does not release a lease or forget an in-flight open/discard.
                // The fresh owner waits for actual completion and WATCHES actual cleanup.
                work.requestClose { retained.get()?.closeNative() }
            }
        }
    }
}

/**
 * One concrete process/work lifetime, one branch namespace, no second key-work pool. P1 is
 * only a temporary separately locked provenance participant during preparation. Its close
 * never releases this lifetime's process lease. All factory candidates are retained before IO.
 */
internal class AndroidSelfOwnedInstallationLifetime(
    internal val platform: SelfOwnedOriginalPlatform,
    private val work: AndroidOwnedInstallationWork,
    private val profile: SelfOwnedNativeProfileV1,
) : SelfOwnedNativeContextController, SelfOwnedNativeHistoryController,
    SelfOwnedCompanyBusinessPublicationsOwner, SelfOwnedOriginalSerialCustodyOwnerV1,
    SelfOwnedSerialPrivatePublicationController,
    LocalCompanyBusinessPublicationController, LocalCompanySerialRegistrationController, LocalCompanyCatalogBatchController,
    SelfOwnedPurchasingPoliciesOwner, SelfOwnedOriginalRoomCloseOwner,
    SelfOwnedEmployeeEnrollmentsOwner, NativeLocalEmployeeEnrollmentController, SelfOwnedEmployeeProvisioningOwner,
    SelfOwnedEmployeePolicyActivationsOwner, NativeLocalEmployeePolicyActivationController, SelfOwnedEmployeePolicyActivationFrameOwner,
    NativeLocalDevicePairingController, NativeLocalDeviceAdmissionController, SelfOwnedDeviceAdmissionFrameOwner,
    SelfOwnedDeviceAdmissionReadOwnerV1, SelfOwnedDeviceReadmissionPairingOwnerV1 {
    override val compositionProfile: LocalCompositionSdkProfileV1 get() = profile.sdkProfile
    private val ownerToken = Any()
    private val ceremoniesDenied = AtomicBoolean(false)
    private val dataDenied = AtomicBoolean(false)
    private val opened = AtomicBoolean(false)
    private val actuallyClosed = AtomicBoolean(false)
    private var nativeCloseStarted = false
    private enum class AcquisitionKind { PREPARATION, EXISTING_ORIGINAL }
    private var acquisitionKind: AcquisitionKind? = null
    private var environment: SelfOwnedOriginalEnvironment? = null
    private var provisionerCandidate: SelfOwnedOriginalRegistryStore? = null
    private var namespace: SelfOwnedOriginalDatabaseNamespace? = null
    private var journal: AndroidSelfOwnedInstallationJournal? = null
    private var signing: SelfOwnedOriginalSigning? = null
    private var material: SelfOwnedOriginalDataKeys? = null
    // Constructed from these exact native participants, not public accepting data ports. A
    // later Room/history composition needs a separately approved closed-purpose SAME-owner loan.
    private var nativeSecurity: AndroidSelfOwnedLocalSecurity? = null
    private var acquisitionView: SelfOwnedNativeMaterialView? = null
    private enum class ContextPhase { OPEN, ACTION, CLAIMING, TRANSFERRED, CLOSED }
    private val contextGate = Any()
    private var contextPhase = ContextPhase.OPEN // Guarded by contextGate; never a native proof.
    private val historyClaimed = AtomicBoolean(false)
    private var historyAnchor: AndroidSelfOwnedHistoryAnchor? = null
    private var historyStorage: AndroidSelfOwnedHistoryReadStorage? = null
    private var receiptMembershipData: SelfOwnedReceiptMembershipStore? = null
    private var receiptMembershipDataHandle: SelfOwnedNativeReceiptMembershipData? = null
    private var receiptMembershipConstructionEntered = false
    private var receiptMembershipInstallationSettlement: SelfOwnedNativeRoomSettlement? = null
    private var historyPager: AndroidSelfOwnedHistoryReadStorage.RollbackPager? = null
    private var historyClose: SelfOwnedNativeHistoryReadClosed? = null
    private var checkpointHistoryClose: SelfOwnedNativeHistoryCheckpointReadClosed? = null
    private var roomDriver: AndroidSelfOwnedRoomDriver? = null
    private class OriginalRoomOpen(val driver: AndroidSelfOwnedRoomDriver, val invocation: Any)
    private var originalRoomOpen: OriginalRoomOpen? = null
    private var roomFrame: SelfOwnedNativeRoomFrame? = null
    private var deviceAdmissionRead: NativeDeviceAdmissionReadV1? = null
    private var deviceReadmissionHistoryStorage: AndroidSelfOwnedHistoryReadStorage? = null
    private var deviceReadmissionHistoryRead: NativeDeviceReadmissionHistoryReadV1? = null
    private var deviceReadmissionHistoryClose: SelfOwnedNativeHistoryReadClosed? = null
    private var runtimeAdapters: SelfOwnedRuntimeSecurity? = null
    private var admittedRoomRead: OriginalNativeHistorySnapshot? = null
    private var admittedCheckpointRoomRead: SelfOwnedNativeCheckpointReadDelivery? = null
    private val checkpointRoomAdmissionHeld = AtomicBoolean(false)
    // Set only from the consumed delivery at one-shot Room driver open. True only for the
    // separately named settled-checkpoint retail cashier preview custody.
    private val checkpointRoomRetailCashierPreview = AtomicBoolean(false)
    private var originalPeer: LocalAuthenticatedPeer? = null
    private var initialCompanion: AndroidOriginalCompanionInitialization? = null
    // The fresh companion producer retains the actual partial Kit owner before creation.
    // Existing-original acquisitions read authenticated DATA only; they never construct it.
    private var masterSdkOwner: SelfOwnedMasterSdkOwner? = null
    private var masterSdkOriginal: LocalMasterSdkOriginal? = null
    // One-way source-fixed construction history, retained even after actual terminal close.
    // A missing nullable owner alone cannot establish that construction was never entered.
    private var masterSdkConstructionEntered = false
    private var companyInstallation: AndroidLocalCompanyAuthority? = null
    private var desktopCompanyInstallation: SelfOwnedDesktopCompanyInstallationV2? = null
    private var desktopCompanyPolicies: SelfOwnedDesktopCompanyPolicyPublicationV2? = null
    private var companyKeys: LocalProvisionerNativeKeys? = null
    private var desktopCompanyKeys: SelfOwnedCompanyNativeKeysV2? = null
    private val companyIssuance = AndroidLocalCompanyIssuanceGate()
    private var businessPublicationsNative: LocalCompanyBusinessPublicationCore? = null
    private var businessPublications: LocalCompanyBusinessPublications? = null
    private var serialCustodyControl: OriginalLocalSerialCustodyControlV1? = null
    private val purchasingPolicyTrust = AtomicReference<NativePurchasingPolicyTrust?>(null)
    private var purchasingPolicies: LocalCompanyPurchasingPolicies? = null
    private var employeeEnrollmentsNative: AndroidLocalCompanyEmployeeEnrollments? = null
    private var employeeEnrollments: LocalCompanyEmployeeEnrollments? = null
    private var employeePolicyActivationsNative: AndroidLocalCompanyEmployeePolicyActivations? = null
    private var employeePolicyActivations: LocalCompanyEmployeePolicyActivations? = null
    private var devicePairingsNative: AndroidLocalCompanyDevicePairings? = null
    private var devicePairings: LocalCompanyDevicePairings? = null
    private var deviceAdmissionsNative: AndroidLocalCompanyDeviceAdmissions? = null
    private var historyPagerClose: AndroidSelfOwnedHistoryReadStorage.ActualPagerClose? = null
    private val historyDeliveryGate = Any()
    private var historyDelivery: OriginalNativeHistorySnapshot? = null // Guarded by historyDeliveryGate.
    private var historyEmployeeDelivery: NativeEmployeeEnrollmentHistorySelection? = null // Same exact closed read; guarded by historyDeliveryGate.
    private var historyPolicyDelivery: NativeEmployeePolicyActivationHistorySelection? = null // Same actual EVENTS/LINEAGE/close token.
    private var historyBusinessPublicationDelivery: NativeBusinessPublicationHistorySelection? = null
    private var historyDeviceAdmissionDelivery: NativeDeviceAdmissionHistorySelection? = null
    private var historyReceiptMembershipDelivery: SelfOwnedNativeReceiptMembershipData? = null
    private var checkpointHistoryDelivery: SelfOwnedNativeCheckpointReadDelivery? = null

    override val materialAtOpen: SelfOwnedNativeMaterialView get() = requireNotNull(acquisitionView)

    fun prepareOriginalNative(additionalBranchPacket: SelfOwnedPreparationPacketV2? = null): Unit =
        acquireNative(preparation = true, additionalBranchPacket = additionalBranchPacket)
    fun openOriginalNative(): Unit = acquireNative(preparation = false, additionalBranchPacket = null)

    private fun acquireNative(preparation: Boolean, additionalBranchPacket: SelfOwnedPreparationPacketV2?) {
        check(acquisitionKind == null && environment == null && namespace == null && !opened.get() && !nativeCloseStarted)
        work.requireActive()
        acquisitionKind = if (preparation) AcquisitionKind.PREPARATION else AcquisitionKind.EXISTING_ORIGINAL
        // Preparation never becomes an existing-original data owner in place. Its actual
        // close and a separate existing-only acquisition precede the full D7/Room ceremony.
        val actualEnvironment = platform.captureEnvironment(work, profile, preparation)
        environment = actualEnvironment
        // This local value never leaves this one synchronous admitted invocation. Parsed UI
        // documents cannot enter this path, and ordinary reopen does not enter P1 at all.
        val approval = if (preparation) {
            if (additionalBranchPacket != null) verifySuppliedAdditionalBranchPacket(actualEnvironment, additionalBranchPacket)
            else readOriginalPreparation(actualEnvironment)
        } else null
        val ownedNamespace = platform.databaseNamespace(actualEnvironment, work, ownerToken)
        namespace = ownedNamespace
        ownedNamespace.openNative(approval)
        val ownedJournal = AndroidSelfOwnedInstallationJournal(ownedNamespace, actualEnvironment, work, ownerToken)
        journal = ownedJournal
        ownedJournal.openNative()
        val ownedSigning = platform.signing(actualEnvironment, ownedJournal, work)
        signing = ownedSigning
        val ownedMaterial = platform.dataKeys(actualEnvironment, ownedJournal, work)
        material = ownedMaterial
        // Even an empty newly created namespace cannot adopt an orphan original-key alias.
        ownedSigning.assertAliasNamespace()
        if (ownedJournal.originalIntentOrNull() == null) {
            val originalApproval = approval ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            requireOriginalApproval(originalApproval)
            ownedJournal.initializeOriginal(originalApproval)
        }
        if (approval != null) {
            requireOriginalApproval(approval)
            if (!ownedJournal.originalIntent().source.same(approval.source)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
        ownedSigning.verifyOriginalSource()
        if (preparation) {
            requireOriginalApproval(requireNotNull(approval))
            ownedSigning.prepareOriginalSigningKey()
            ownedMaterial.prepareOriginalDataKey(SelfOwnedTargetKeyRoleV1.STORAGE)
            ownedMaterial.prepareOriginalDataKey(SelfOwnedTargetKeyRoleV1.PEPPER)
        }
        val original = ownedJournal.originalIntent()
        if (!original.complete()) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        ownedSigning.assertAliasNamespace(); ownedSigning.assertOriginalSigningKey(); ownedMaterial.assertOriginalDataKeys()
        val state = if (original.bindingStarted) {
            // A possibly previously produced binding is NEVER re-signed/recreated from absence,
            // even on a newer boot. P2 has no destructive repair or missing-state recovery proof.
            ownedJournal.readState(ownedSigning, ownedMaterial)
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } else {
            if (!preparation) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            val originalApproval = requireNotNull(approval)
            requireOriginalApproval(originalApproval)
            if (ownedJournal.readState(ownedSigning, ownedMaterial) != null) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            ownedJournal.retainBindingStarted() // Forced prior marker BEFORE the first binding signature.
            val binding = ownedSigning.createOriginalBinding()
            requireOriginalApproval(originalApproval)
            ownedJournal.retainState(SelfOwnedOriginalJournalState.initial(binding), ownedSigning, ownedMaterial)
        }
        if (!state.newCeremoniesAllowed) ceremoniesDenied.set(true)
        acquisitionView = view(state)
        nativeSecurity = AndroidSelfOwnedLocalSecurity(this, actualEnvironment, ownedMaterial, work)
        requireNativeLifetime()
        opened.set(true)
        requireDataNative()
        if (!original.bindingStarted && ownedNamespace.createdThisLifetime) {
            // This is the ONLY missing-companion creation edge. Existing namespaces never
            // reach it, even if a failed original creation left no complete companion.
            val initial = AndroidSelfOwnedHistoryAnchor(this, actualEnvironment, work, ownedNamespace,
                ownedSigning, ownedMaterial, ownerToken, AndroidP256Primitives.newId())
            val initialization=AndroidOriginalCompanionInitialization(this,initial,ownedNamespace,ownedSigning)
            check(initialCompanion==null)
            initialCompanion=initialization
            try { initial.initializeOriginalCompanion(initialization) }
            finally { initialCompanion=null }
        }
    }

    internal fun requireInitialCompanion(actual: AndroidOriginalCompanionInitialization) {
        check(initialCompanion===actual && actual.owner===this && actual.namespace===namespace && actual.signing===signing &&
            requireNotNull(namespace).createdThisLifetime && !historyClaimed.get() && historyAnchor==null && roomDriver==null)
        requireDataNative()
    }

    /** The exact creator capability and already forced binding/history-origin intentions
     * precede this call. No existing read or missing/partial original can enter this edge. */
    internal fun captureInitialMasterSdkOriginalNative(initialization: AndroidOriginalCompanionInitialization,
        allocation: OriginalAllocationCommitmentV2): LocalMasterSdkOriginal {
        requireInitialCompanion(initialization)
        check(masterSdkOwner == null && masterSdkOriginal == null && !masterSdkConstructionEntered)
        val ownedJournal = requireNotNull(journal)
        val original = ownedJournal.originalIntent()
        check(original.complete() && original.bindingStarted)
        val actualEnvironment = requireNotNull(environment)
        if (!original.source.namesTarget(actualEnvironment))
            selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_APPLICATION)
        val actualAllocation = requireNotNull(signing).originalHistoryAllocation(
            readOriginalStateNative().originalBinding, initialization)
        val actualBytes = LocalBranchInstallationWireV2.encodeAllocation(actualAllocation)
        try {
            val expectedBytes = LocalBranchInstallationWireV2.encodeAllocation(allocation)
            try {
                if (!actualBytes.contentEquals(expectedBytes)) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            } finally { expectedBytes.fill(0) }
        } finally { actualBytes.fill(0) }
        val acquisitionId = AndroidP256Primitives.newId()
        masterSdkConstructionEntered = true // Retain entry before even the partial owner constructor.
        val owned = platform.masterSdkOwner(work)
        masterSdkOwner = owned // Retain BEFORE official SDK storage or Kit construction.
        owned.createNative(compositionProfile.appId(actualAllocation.coordinates.scope),
            compositionProfile.deviceName(actualAllocation.coordinates.deviceId))
        val captured = owned.captureMasterNative(acquisitionId, actualAllocation, actualEnvironment)
        // The platform's version only: Android V1 DATA, Windows/macOS V2 DATA. Never a fallback.
        if ((captured is LocalMasterSdkOriginalV1) != (ownedJournal.format == SelfOwnedOriginalFormat.V1))
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        masterSdkOriginal = captured // This exact association must survive first force/readback.
        requireInitialMasterSdkOriginalNative(initialization, captured)
        return captured
    }

    /** Only the still-live original producer compares against its retained unstarted Kit.
     * Ordinary authenticated DATA reads never reconstruct an SDK owner to pass this check. */
    internal fun requireInitialMasterSdkOriginalNative(initialization: AndroidOriginalCompanionInitialization,
        original: LocalMasterSdkOriginal) {
        requireInitialCompanion(initialization)
        val retained = masterSdkOriginal ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val actualBytes = retained.copyWireBytes()
        try {
            val observedBytes = original.copyWireBytes()
            try {
                if (!actualBytes.contentEquals(observedBytes)) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            } finally { observedBytes.fill(0) }
        } finally { actualBytes.fill(0) }
        if (original.compositionProfile != compositionProfile ||
            !original.namesInstalledTarget(requireNotNull(environment), materialAtOpen) ||
            original.allocation.originalNativeBindingDigest.value != materialAtOpen.originalNativeBindingDigest)
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val owned = masterSdkOwner ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        owned.requireMatchesNative(retained)
        requireInitialCompanion(initialization)
    }

    private fun verifySuppliedAdditionalBranchPacket(
        actualEnvironment: SelfOwnedOriginalEnvironment,
        packet: SelfOwnedPreparationPacketV2,
    ): SelfOwnedOriginalApproval {
        if (actualEnvironment.originalFormat() != SelfOwnedOriginalFormat.V2) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
        val prep = packet.preparation.preparation
        if (prep.serial <= 1L) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val rootBytes = packet.root.body()
        val rootBody = try { SelfOwnedInstallationWireV1.decodeRoot(rootBytes) } finally { rootBytes.fill(0) }
        val rootPoint = rootBody.rootPublicKey.copyBytes()
        val delegationBytes = packet.delegation.body()
        val delegation = try { SelfOwnedInstallationWireV1.decodeDelegation(delegationBytes) } finally { delegationBytes.fill(0) }
        val issuerPoint = delegation.issuerPublicKey.copyBytes()
        val signedBody = packet.preparation.signedBody.copyWireBytes()
        val grantSig = packet.preparation.copySignature()
        try {
            if (!JvmP256Primitives.verifyDocument(packet.root, rootPoint) ||
                !JvmP256Primitives.verifyDocument(packet.delegation, rootPoint) ||
                !JvmP256Primitives.verify(issuerPoint, signedBody, grantSig)
            ) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            rootPoint.fill(0); issuerPoint.fill(0); signedBody.fill(0); grantSig.fill(0)
        }
        val source = SelfOwnedOriginalSource.V2(SelfOwnedNativeSourceV2(packet))
        if (!source.namesTarget(actualEnvironment)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        actualEnvironment.requireCurrent()
        work.requireActive()
        return SelfOwnedOriginalApproval(ownerToken, source, actualEnvironment.bootMark, work.currentDeadlineMillis())
    }

    private fun readOriginalPreparation(actualEnvironment: SelfOwnedOriginalEnvironment): SelfOwnedOriginalApproval {
        val format = actualEnvironment.originalFormat()
        val registry = platform.provisionerRegistry(actualEnvironment, work)
        provisionerCandidate = registry
        registry.openNative()
        val original = registry.originalBootstrap() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        if (original.format != format) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (!original.complete() || !original.enrollmentStarted) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val keys = platform.provisionerKeys(actualEnvironment, registry, work)
        if (keys.originalKeysFormat != format) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        keys.assertAllOriginalKeys()
        val state = registry.readOriginalRegistryState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (state.format != format) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        // readState authenticates the exact native root/issuer/registry and original grant body,
        // not just a self-signed/imported chain. Retained original preparation is historical;
        // withdrawing NEW P1 issuance does not rewrite or renew this already retained action.
        val source = state.originalPreparationSource(original)
        if (!source.namesTarget(actualEnvironment)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        keys.assertAllOriginalKeys(); registry.assertContinuity(); actualEnvironment.requireCurrent()
        val approval = SelfOwnedOriginalApproval(ownerToken, source, actualEnvironment.bootMark, work.currentDeadlineMillis())
        registry.closeNative() // Still watched by this invocation; not a second owner shutdown.
        provisionerCandidate = null // Only actual returned close permits forgetting the candidate.
        work.requireActive()
        return approval
    }

    private fun requireOriginalApproval(approval: SelfOwnedOriginalApproval) {
        val actualEnvironment = requireNotNull(environment)
        actualEnvironment.requireCurrent()
        if (!approval.current(ownerToken, actualEnvironment) { work.clock() }) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        }
        work.requireActive()
    }

    private fun beginContextAction(withdraw: Boolean = false): SelfOwnedInstallationFailureV1? = synchronized(contextGate) {
        if (contextPhase in setOf(ContextPhase.TRANSFERRED,ContextPhase.CLOSED) || dataUseDeniedNoIo())
            return@synchronized SelfOwnedInstallationFailureV1.NATIVE_RETIRED
        if (contextPhase != ContextPhase.OPEN) return@synchronized SelfOwnedInstallationFailureV1.BUSY
        contextPhase=ContextPhase.ACTION
        if (withdraw) ceremoniesDenied.set(true)
        null
    }
    private fun finishContextAction() = synchronized(contextGate) {
        if (contextPhase == ContextPhase.ACTION) contextPhase=ContextPhase.OPEN
    }
    override suspend fun readOriginalNativeBinding(): SelfOwnedNativeReadResult {
        // The Android V1 result type cannot carry V2 DATA; desktop uses readOriginalNativeBindingV2.
        if (journal?.format == SelfOwnedOriginalFormat.V2)
            return SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        beginContextAction()?.let { return SelfOwnedNativeReadResult.Unresolved(it) }
        return try {
            when (val result = work.run { metadataTask {
                val state = readOriginalStateNative()
                val binding = state.originalBinding as? SelfOwnedNativeBindingV1
                    ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
                SelfOwnedNativeReadResult.Retained(view(state), binding)
            } }) {
                is AndroidOwnedResult.Value -> result.value
                is AndroidOwnedResult.Unavailable -> SelfOwnedNativeReadResult.Unresolved(result.reason)
            }
        } finally { finishContextAction() }
    }

    /** Windows/macOS retained V2 binding. Android keeps the bounded UNAVAILABLE refusal unchanged. */
    override suspend fun readOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 {
        if (journal?.format != SelfOwnedOriginalFormat.V2)
            return SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        beginContextAction()?.let { return SelfOwnedNativeReadResultV2.Unresolved(it) }
        return try {
            when (val result = work.run { metadataTask {
                val state = readOriginalStateNative()
                val binding = state.originalBinding as? SelfOwnedNativeBindingV2
                    ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                SelfOwnedNativeReadResultV2.Retained(view(state), binding)
            } }) {
                is AndroidOwnedResult.Value -> result.value
                is AndroidOwnedResult.Unavailable -> SelfOwnedNativeReadResultV2.Unresolved(result.reason)
            }
        } finally { finishContextAction() }
    }

    override suspend fun readOriginalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 {
        beginContextAction()?.let { selfOwnedFail(it) }
        return try {
            when (val result = work.run { metadataTask { readOriginalCompanyRootIdentityNative() } }) {
                is AndroidOwnedResult.Value -> result.value
                is AndroidOwnedResult.Unavailable -> selfOwnedFail(result.reason)
            }
        } finally { finishContextAction() }
    }

    override suspend fun withdrawNewCeremonies(): SelfOwnedNativeWithdrawal {
        beginContextAction(withdraw=true)?.let { return SelfOwnedNativeWithdrawal.Unavailable(it) }
        return try {
            when (val result = work.run { metadataTask {
                val previous = readOriginalStateNative()
                val retained = if (!previous.newCeremoniesAllowed) previous else requireNotNull(journal).retainState(
                    previous.withdrawNewCeremonies(), requireNotNull(signing), requireNotNull(material))
                if (retained.newCeremoniesAllowed) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                Unit
            } }) {
                is AndroidOwnedResult.Value -> SelfOwnedNativeWithdrawal.Retained
                is AndroidOwnedResult.Unavailable -> SelfOwnedNativeWithdrawal.Unavailable(result.reason)
            }
        } finally { finishContextAction() }
    }

    override fun denyContextNewCeremonies() {
        synchronized(contextGate) {
            if (contextPhase != ContextPhase.TRANSFERRED) ceremoniesDenied.set(true)
        }
    }
    override fun denyContextDataUse() {
        synchronized(contextGate) {
            if (contextPhase != ContextPhase.TRANSFERRED) {
                contextPhase=ContextPhase.CLOSED
                denyDataUse()
            }
        }
    }
    override suspend fun closeContext() {
        synchronized(contextGate) {
            if (contextPhase == ContextPhase.TRANSFERRED) return
            contextPhase=ContextPhase.CLOSED
            denyDataUse()
        }
        work.requestClose { closeNative() }.await()
    }

    override suspend fun claimOriginalHistoryCustody(): SelfOwnedNativeHistoryClaimResult {
        synchronized(contextGate) {
            if (contextPhase in setOf(ContextPhase.TRANSFERRED,ContextPhase.CLOSED) || dataUseDeniedNoIo())
                return SelfOwnedNativeHistoryClaimResult.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            if (contextPhase != ContextPhase.OPEN || !historyClaimed.compareAndSet(false,true))
                return SelfOwnedNativeHistoryClaimResult.Unresolved(SelfOwnedInstallationFailureV1.BUSY)
            contextPhase=ContextPhase.CLAIMING
        }
        var delivered=false
        var notAdmittedBusy=false
        try {
            return when(val result=work.run {
                object: AndroidOwnedTask<SelfOwnedNativeHistoryCustody> {
                    override fun execute(): SelfOwnedNativeHistoryCustody {
                        // An actual PREPARATION context is rejected before requireDataNative's
                        // environment observation can invoke the creating framework getter.
                        requireNotNull(environment).requireExistingOriginalObservation()
                        requireDataNative()
                        check(historyStorage==null)
                        sameHistoryAnchorNative()
                        return SelfOwnedNativeHistoryCustody(this@AndroidSelfOwnedInstallationLifetime)
                    }
                    override fun discard(value: SelfOwnedNativeHistoryCustody) {
                        denyDataUse(); requestHistoryLifetimeClose()
                    }
                    override fun clearInputs() = Unit
                }
            }) {
                is AndroidOwnedResult.Value -> synchronized(contextGate) {
                    if (contextPhase != ContextPhase.CLAIMING || dataUseDeniedNoIo())
                        SelfOwnedNativeHistoryClaimResult.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                    else {
                        // This is the sole handoff linearization point. A context close/deny
                        // before it prevents delivery; after it the old handle cannot act.
                        val claim=SelfOwnedNativeHistoryClaimResult.Claimed(result.value)
                        contextPhase=ContextPhase.TRANSFERRED
                        delivered=true; claim
                    }
                }
                is AndroidOwnedResult.Unavailable -> {
                    synchronized(contextGate) {
                        notAdmittedBusy=result.reason==SelfOwnedInstallationFailureV1.BUSY &&
                            contextPhase==ContextPhase.CLAIMING && !dataUseDeniedNoIo()
                        if(notAdmittedBusy) { historyClaimed.set(false); contextPhase=ContextPhase.OPEN }
                    }
                    SelfOwnedNativeHistoryClaimResult.Unresolved(result.reason)
                }
            }
        } finally {
            if(!delivered && !notAdmittedBusy) {
                // Before delivery, cancellation still belongs to this producer. The original
                // work drains execute/discard before actual owner close and process-lease release.
                synchronized(contextGate) { contextPhase=ContextPhase.CLOSED; denyDataUse() }
                requestHistoryLifetimeClose()
            }
        }
    }

    override suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult = if (journal?.format == SelfOwnedOriginalFormat.V2)
        SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM) else try {
        historyOperation {
            val state = readOriginalStateNative()
            val binding = state.originalBinding as? SelfOwnedNativeBindingV1
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
            SelfOwnedNativeReadResult.Retained(view(state), binding)
        }
    } catch (failure: NativeHistoryUnavailable) {
        SelfOwnedNativeReadResult.Unresolved(failure.reason)
    }

    /** Desktop V2 transferred-owner read. A V1 (Android) owner refuses without reading. */
    override suspend fun readOwnedOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 = if (journal?.format != SelfOwnedOriginalFormat.V2)
        SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM) else try {
        historyOperation {
            val state = readOriginalStateNative()
            val binding = state.originalBinding as? SelfOwnedNativeBindingV2
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            SelfOwnedNativeReadResultV2.Retained(view(state), binding)
        }
    } catch (failure: NativeHistoryUnavailable) {
        SelfOwnedNativeReadResultV2.Unresolved(failure.reason)
    }

    override suspend fun snapshotOriginal(): OriginalNativeHistorySnapshot = historyOperation {
        requireNotNull(historyAnchor).snapshotOriginal()
    }

    /** Only the actual operational existing-only lifetime can yield its recorded SDK original.
     * Fresh preparation's retained Kit must have actually stopped before its lease permits this
     * distinct acquisition. This is not a nullable-Kit stop, a close receipt or a new SDK grant. */
    suspend fun yieldExistingMasterSdkForHost(expectedCurrentSnapshot: OriginalNativeHistorySnapshot):
        LocalMasterSdkOriginal = historyOperation {
        check(acquisitionKind == AcquisitionKind.EXISTING_ORIGINAL &&
            synchronized(contextGate) { contextPhase == ContextPhase.TRANSFERRED })
        check(!masterSdkConstructionEntered && masterSdkOwner == null && masterSdkOriginal == null &&
            initialCompanion == null)
        val driver = checkNotNull(roomDriver)
        val peer = checkNotNull(originalPeer)
        check(originalRoomOpen?.driver === driver && roomFrame == null && historyStorage == null &&
            historyPager == null && peer.isCurrent())
        val actual = requireNotNull(historyAnchor).requireSameOriginalCut(expectedCurrentSnapshot)
        val record = actual.record
        if (record.recordFormat < SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT ||
            record.masterSdkOriginal == null)
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        check(record.pending == null && record.issuerAcknowledgement != null && record.nativeDatabase != null &&
            record.parent != null && record.receipt != null && record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN &&
            peer.scope == record.allocation.coordinates.scope && peer.deviceId == record.allocation.coordinates.deviceId)
        val original = checkNotNull(record.masterSdkOriginal)
        // The authenticated native read above joins the complete original allocation/application
        // to the actual native participants. Branch compatibility adds no capture or repair edge.
        check(original.compositionProfile == compositionProfile &&
            original.appId == compositionProfile.appId(record.allocation.coordinates.scope))
        original
    }
    override suspend fun openOriginalReadOnly(): SelfOwnedNativeHistoryReadSession {
        val result=work.run {
            object: AndroidOwnedTask<SelfOwnedNativeHistoryReadSession> {
                override fun execute(): SelfOwnedNativeHistoryReadSession {
                    requireNotNull(environment).requireExistingOriginalObservation()
                    requireDataNative(); check(historyClaimed.get())
                    if(historyStorage!=null || historyClose!=null || checkpointHistoryClose!=null || historyPager!=null || receiptMembershipConstructionEntered ||
                        synchronized(historyDeliveryGate) {
                            historyDelivery!=null || checkpointHistoryDelivery!=null || admittedRoomRead!=null || admittedCheckpointRoomRead!=null
                        })
                        selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
                    val ownedAnchor=requireNotNull(historyAnchor)
                    val original=ownedAnchor.snapshotOriginal()
                    // Existing-only original company registry/root/worker; no Room pool, peer,
                    // current employee credential, session, supplied selector or second owner.
                    val employees=selectOriginalEmployeeHistoryNative(original)
                    val policies=selectOriginalPolicyHistoryNative(original)
                    val publications=selectOriginalBusinessPublicationHistoryNative(original)
                    val admissions=selectOriginalDeviceAdmissionHistoryNative(original)
                    val candidate=AndroidSelfOwnedHistoryReadStorage(this@AndroidSelfOwnedInstallationLifetime,work,
                        requireNotNull(environment),requireNotNull(namespace),ownedAnchor,requireNotNull(material),ownerToken,original,employees,policies,publications,admissions)
                    historyStorage=candidate // Retain BEFORE the first raw pin/driver/statement open.
                    candidate.openNative()
                    return SelfOwnedNativeHistoryReadSession(candidate,original,employees,policies,publications,admissions)
                }
                override fun discard(value: SelfOwnedNativeHistoryReadSession) { denyDataUse(); requestHistoryLifetimeClose() }
                override fun clearInputs() = Unit
            }
        }
        return when(result) {
            is AndroidOwnedResult.Value -> result.value
            is AndroidOwnedResult.Unavailable -> {
                if(result.reason!=SelfOwnedInstallationFailureV1.BUSY) { denyDataUse(); requestHistoryLifetimeClose() }
                throw NativeHistoryUnavailable(result.reason)
            }
        }
    }

    fun historyReadActuallyClosedNative(storage: AndroidSelfOwnedHistoryReadStorage,close: SelfOwnedNativeHistoryReadClosed) {
        check(historyStorage===storage && storage.ownsClose(close) && historyClose==null && checkpointHistoryClose==null)
        historyClose=close
    }

    override suspend fun openSettledCheckpointReadOnly(): SelfOwnedNativeHistoryCheckpointReadSession {
        val result = work.run {
            object : AndroidOwnedTask<SelfOwnedNativeHistoryCheckpointReadSession> {
                override fun execute(): SelfOwnedNativeHistoryCheckpointReadSession {
                    requireNotNull(environment).requireExistingOriginalObservation()
                    requireDataNative(); check(historyClaimed.get())
                    if (historyStorage != null || historyClose != null || checkpointHistoryClose != null ||
                        historyPager != null || historyPagerClose != null || receiptMembershipConstructionEntered ||
                        roomDriver != null || roomFrame != null ||
                        synchronized(historyDeliveryGate) {
                            historyDelivery != null || checkpointHistoryDelivery != null ||
                                admittedRoomRead != null || admittedCheckpointRoomRead != null
                        })
                        selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
                    val ownedAnchor = requireNotNull(historyAnchor)
                    val original = ownedAnchor.snapshotOriginal()
                    val record = original.record
                    if (record.nativeDatabase == null || record.parent == null || record.pending != null ||
                        record.firstChild == null || record.receipt == null || record.issuerAcknowledgement == null ||
                        record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
                        record.retiredAttempts.any { it.issuerRetirementDigest == null }) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                    }
                    val additionalBranch = isAdditionalBranchInstallation()
                    if (additionalBranch) {
                        check(original.record.businessPublicationObservations.isEmpty() && original.record.pending?.businessPublications == null)
                        requireAdditionalBranchOriginVerified()
                    }
                    val companyContainer = if (additionalBranch) {
                        false
                    } else {
                        val registry = sameOriginalIssuerRegistryNeutral()
                        val holds = registry.holdsCompanyContainer()
                        // One authenticated original-only issuer state proves there is no
                        // external ledger container. Repeat that proof after the actual close.
                        if (!holds) requireOriginalBusinessPublicationAbsenceNative(registry, original)
                        holds
                    }
                    val employees = if (companyContainer) selectOriginalEmployeeHistoryNative(original) else null
                    val policies = if (companyContainer) selectOriginalPolicyHistoryNative(original) else null
                    val publications = if (companyContainer) selectOriginalBusinessPublicationHistoryNative(original) else null
                    val admissions = if (companyContainer) selectOriginalDeviceAdmissionHistoryNative(original) else null
                    val candidate = AndroidSelfOwnedHistoryReadStorage(
                        owner = this@AndroidSelfOwnedInstallationLifetime,
                        work = work,
                        environment = requireNotNull(environment),
                        namespace = requireNotNull(namespace),
                        anchor = ownedAnchor,
                        material = requireNotNull(material),
                        ownerIdentity = ownerToken,
                        original = original,
                        employeeSelection = employees,
                        policySelection = policies,
                        businessPublicationSelection = publications,
                        deviceAdmissionSelection = admissions,
                        frameRead = null,
                        readMode = AndroidSelfOwnedHistoryReadStorage.ReadMode.SETTLED_CHECKPOINT,
                    )
                    historyStorage = candidate
                    candidate.openNative()
                    return SelfOwnedNativeHistoryCheckpointReadSession(
                        candidate, original, employees, policies, publications, admissions,
                    )
                }
                override fun discard(value: SelfOwnedNativeHistoryCheckpointReadSession) {
                    denyDataUse(); requestHistoryLifetimeClose()
                }
                override fun clearInputs() = Unit
            }
        }
        return when (result) {
            is AndroidOwnedResult.Value -> result.value
            is AndroidOwnedResult.Unavailable -> {
                if (result.reason != SelfOwnedInstallationFailureV1.BUSY) {
                    denyDataUse(); requestHistoryLifetimeClose()
                }
                throw NativeHistoryUnavailable(result.reason)
            }
        }
    }

    fun checkpointHistoryReadActuallyClosedNative(
        storage: AndroidSelfOwnedHistoryReadStorage,
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ) {
        check(historyStorage === storage && storage.ownsCheckpointClose(close) &&
            historyClose == null && checkpointHistoryClose == null)
        checkpointHistoryClose = close
    }

    override suspend fun reobserveCheckpointReadAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): OriginalNativeHistorySnapshot = reobserveCheckpointRead(close, retainDelivery = false).original

    override suspend fun reobserveCheckpointReadForAdmissionAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): SelfOwnedNativeCheckpointReadDelivery = reobserveCheckpointRead(close, retainDelivery = true)

    private suspend fun reobserveCheckpointRead(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
        retainDelivery: Boolean,
    ): SelfOwnedNativeCheckpointReadDelivery = historyOperation {
        work.roomCoroutines.traceStage("history-checkpoint-read-reobserve-started")
        val storage = requireNotNull(historyStorage)
        check(roomDriver == null && roomFrame == null &&
            synchronized(historyDeliveryGate) {
                historyDelivery == null && checkpointHistoryDelivery == null &&
                    admittedRoomRead == null && admittedCheckpointRoomRead == null
            })
        check(checkpointHistoryClose === close && historyClose == null && storage.ownsCheckpointClose(close) &&
            close.ownerIdentity === ownerToken && !close.consumed && close.completeBoundedSelection &&
            receiptMembershipData == null)
        val actual = requireNotNull(historyAnchor).requireSameOriginalCut(close.original)
        storage.reobserveOriginalFileAfterActualCheckpointClose(close)
        val employees = close.employeeSelection
        val policies = close.policySelection
        val publications = close.businessPublicationSelection
        val admissions = close.deviceAdmissionSelection
        check(employees === storage.employeeSelection && policies === storage.policySelection &&
            publications === storage.businessPublicationSelection && admissions === storage.deviceAdmissionSelection)
        if (isAdditionalBranchInstallation()) {
            check(employees == null && policies == null && publications == null && admissions == null)
            check(close.original.record.businessPublicationObservations.isEmpty() && close.original.record.pending?.businessPublications == null)
            requireAdditionalBranchOriginVerified()
        } else if (employees == null && policies == null && publications == null && admissions == null) {
            requireOriginalBusinessPublicationAbsenceNative(requireNotNull(provisionerCandidate), close.original)
        } else {
            if (employees != null) requireNotNull(employeeEnrollmentsNative).reobserveOriginalHistory(employees, close.original)
            else requireOriginalOnlyIssuerNative(requireNotNull(provisionerCandidate))
            if (policies != null) requireNotNull(employeePolicyActivationsNative).reobserveOriginalHistory(policies, close.original)
            else requireOriginalOnlyIssuerNative(requireNotNull(provisionerCandidate))
            if (publications != null) requireNotNull(businessPublicationsNative).reobserveOriginalHistory(publications, close.original)
            else requireOriginalBusinessPublicationAbsenceNative(requireNotNull(provisionerCandidate), close.original)
            if (admissions != null) requireNotNull(deviceAdmissionsNative).reobserveOriginalHistory(admissions, close.original)
            else requireOriginalOnlyIssuerNative(requireNotNull(provisionerCandidate))
        }
        close.consumed = true
        historyStorage = null; checkpointHistoryClose = null
        val delivery = SelfOwnedNativeCheckpointReadDelivery(
            ownerIdentity = ownerToken,
            deliveryIdentity = Any(),
            original = actual,
            employeeSelection = employees,
            policySelection = policies,
            businessPublicationSelection = publications,
            deviceAdmissionSelection = admissions,
        )
        synchronized(historyDeliveryGate) {
            if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            check(historyDelivery == null && checkpointHistoryDelivery == null &&
                admittedRoomRead == null && admittedCheckpointRoomRead == null)
            if (retainDelivery) {
                checkpointHistoryDelivery = delivery
            } else {
                delivery.consumed = true
            }
        }
        work.roomCoroutines.traceStage("history-checkpoint-read-reobserve-returned")
        delivery
    }

    override fun abandonCheckpointReadDelivery(delivery: SelfOwnedNativeCheckpointReadDelivery) {
        synchronized(historyDeliveryGate) {
            work.requireActive()
            if (dataUseDeniedNoIo() || checkpointHistoryDelivery !== delivery || delivery.consumed ||
                delivery.ownerIdentity !== ownerToken) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            }
            delivery.consumed = true
            checkpointHistoryDelivery = null
        }
    }

    override suspend fun openReceiptMembershipData(session: SelfOwnedNativeHistoryReadSession): SelfOwnedNativeReceiptMembershipData {
        return receiptMembershipOperation {
            val storage = checkNotNull(historyStorage)
            val identity = storage.receiptMembershipReadIdentityNative(session)
            check(!receiptMembershipConstructionEntered && receiptMembershipData == null && receiptMembershipDataHandle == null)
            registerReceiptMembershipDataNative(identity)
        }
    }

    override suspend fun prepareReceiptMembershipDataAfterClosedRead(afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData) {
        receiptMembershipOperation {
            val candidate = checkNotNull(receiptMembershipData)
            synchronized(historyDeliveryGate) {
                check(!dataUseDeniedNoIo() && historyDelivery === afterClose && afterClose.ownerIdentity === ownerToken &&
                    checkpointHistoryDelivery == null && admittedCheckpointRoomRead == null &&
                    historyReceiptMembershipDelivery === data && receiptMembershipDataHandle === data && data.controller === candidate &&
                    historyStorage == null && historyClose == null && checkpointHistoryClose == null && roomDriver == null)
            }
            candidate.reopenAfterClosedReadNative()
        }
    }

    override suspend fun openEmptyReceiptMembershipDataAfterCommittedInstallation(
        settlement: SelfOwnedNativeRoomSettlement): SelfOwnedNativeReceiptMembershipData {
        return receiptMembershipOperation {
            check(settlement === receiptMembershipInstallationSettlement &&
                settlement.disposition == SelfOwnedNativeSqlDisposition.COMMITTED && settlement.original.ownerIdentity === ownerToken &&
                settlement.original.record.pending == null && settlement.original.record.parent?.historySequence == 1L &&
                settlement.original.record.receipt != null && settlement.original.record.firstChild != null &&
                roomFrame == null && historyStorage == null && historyClose == null && checkpointHistoryClose == null &&
                !receiptMembershipConstructionEntered && receiptMembershipData == null && receiptMembershipDataHandle == null)
            requireNotNull(historyAnchor).requireSameOriginalCut(settlement.original)
            try { registerReceiptMembershipDataNative(null) }
            finally { receiptMembershipInstallationSettlement = null }
        }
    }

    private fun registerReceiptMembershipDataNative(identity: Any?): SelfOwnedNativeReceiptMembershipData {
        receiptMembershipConstructionEntered = true
        val candidate = platform.receiptMembership(this, work, requireNotNull(environment), identity)
        val handle = SelfOwnedNativeReceiptMembershipData(candidate)
        // The complete partial owner and exact delivered facade are retained before keys/files.
        receiptMembershipData = candidate; receiptMembershipDataHandle = handle
        candidate.openNative()
        return handle
    }

    private suspend fun <T> receiptMembershipOperation(body: () -> T): T {
        val token = work.roomToken(currentCoroutineContext())
            ?: throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        work.requireWatchedRoom(token); work.requireActive()
        return try { historyOperation(body = body) }
        catch (failure: Throwable) {
            // No public facade may have been returned yet. The registered partial owner
            // must park its known handles here, including failures of the final custody
            // guard. Cleanup keeps the SAME watched Room deadline after one-way denial.
            withContext(NonCancellable) {
                try { receiptMembershipData?.park() }
                catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
            }
            denyDataUse(); requestHistoryLifetimeClose()
            throw failure
        }
    }

    internal fun requireReceiptMembershipDataNative(candidate: SelfOwnedReceiptMembershipStore) {
        check(historyClaimed.get() && receiptMembershipData === candidate && receiptMembershipDataHandle?.controller === candidate)
        val state = candidate.stateNative
        val readIdentity = if (state == SelfOwnedReceiptMembershipState.OPENING ||
            state == SelfOwnedReceiptMembershipState.BUILDING) candidate.readIdentityNative else null
        if (readIdentity == null) {
            requireNotNull(environment).requireExistingOriginalObservation()
            requireDataNative()
        } else {
            // This retained reader's guard already authenticates the same
            // installation and journal, and additionally checks its database pin.
            checkNotNull(historyStorage).requireReceiptMembershipReadNative(readIdentity)
        }
        when (state) {
            SelfOwnedReceiptMembershipState.OPENING,
            SelfOwnedReceiptMembershipState.BUILDING -> {
                if (readIdentity == null) check(state == SelfOwnedReceiptMembershipState.OPENING &&
                    receiptMembershipInstallationSettlement != null && roomDriver != null && roomFrame == null)
            }
            SelfOwnedReceiptMembershipState.REOPENING,
            SelfOwnedReceiptMembershipState.PREPARED -> synchronized(historyDeliveryGate) {
                check(!dataUseDeniedNoIo() && historyDelivery != null && historyReceiptMembershipDelivery === receiptMembershipDataHandle &&
                    candidate.readIdentityNative != null && historyStorage == null && historyClose == null &&
                    checkpointHistoryClose == null && roomDriver == null)
            }
            SelfOwnedReceiptMembershipState.ACTIVE ->
                check(roomDriver != null && originalRoomOpen?.driver === roomDriver && candidate.readIdentityNative == null)
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        }
        work.requireActive()
    }

    internal fun requireReceiptMembershipDataCleanupNative(candidate: SelfOwnedReceiptMembershipStore, token: Any) {
        // Cleanup reuses the admitted deadline even after one-way denial; no new data work.
        check(receiptMembershipData === candidate && receiptMembershipDataHandle?.controller === candidate)
        work.requireWatchedRoom(token)
    }

    internal fun requireReceiptMembershipParkedBeforeOriginalClose(storage: AndroidSelfOwnedHistoryReadStorage, identity: Any) {
        check(historyStorage === storage)
        val candidate = receiptMembershipData ?: return
        // CLOSED is possible only after the lifetime's actual terminal disposal. That denied
        // terminal path creates no accepting read-close object and leaves no DATA handles.
        if (candidate.stateNative == SelfOwnedReceiptMembershipState.CLOSED) return
        try {
            check(candidate.belongsToReadNative(identity))
            candidate.requireActuallyParkedNative()
        } catch (failure: Throwable) {
            // This is a precondition refusal, not an uncertain consumed original close.
            // Terminal cleanup disposes the DATA before closing the still-retained reader.
            denyDataUse(); requestHistoryLifetimeClose()
            throw failure
        }
    }
    override suspend fun reobserveAfterActualClose(close: SelfOwnedNativeHistoryReadClosed): OriginalNativeHistorySnapshot = historyOperation {
        work.roomCoroutines.traceStage("history-read-reobserve-started")
        val storage=requireNotNull(historyStorage)
        check(synchronized(historyDeliveryGate) {
            historyDelivery==null && checkpointHistoryDelivery==null && admittedRoomRead==null && admittedCheckpointRoomRead==null
        })
        check(historyClose===close && checkpointHistoryClose==null && storage.ownsClose(close) && close.ownerIdentity===ownerToken && !close.consumed && close.completeTraversal)
        val receiptData = receiptMembershipData
        if (receiptData != null) {
            check(receiptData.belongsToReadNative(close.sessionIdentity))
            receiptData.requireCompletedBuildParkedNative()
        }
        val actual=requireNotNull(historyAnchor).requireSameOriginalCut(close.original)
        storage.reobserveOriginalFileAfterActualClose(close)
        val employees=close.employeeSelection
        check(employees === storage.employeeSelection)
        val policies=close.policySelection
        check(policies === storage.policySelection)
        val publications=close.businessPublicationSelection
        check(publications === storage.businessPublicationSelection)
        val admissions=close.deviceAdmissionSelection
        check(admissions === storage.deviceAdmissionSelection)
        if (isAdditionalBranchInstallation()) {
            check(employees == null && policies == null && publications == null && admissions == null)
            check(close.original.record.businessPublicationObservations.isEmpty() && close.original.record.pending?.businessPublications == null)
            requireAdditionalBranchOriginVerified()
        } else {
            if (employees != null) requireNotNull(employeeEnrollmentsNative).reobserveOriginalHistory(employees,close.original)
            else requireOriginalOnlyIssuerNative(requireNotNull(provisionerCandidate))
            if (policies != null) requireNotNull(employeePolicyActivationsNative).reobserveOriginalHistory(policies,close.original)
            else requireOriginalOnlyIssuerNative(requireNotNull(provisionerCandidate))
            if (publications != null) requireNotNull(businessPublicationsNative).reobserveOriginalHistory(publications,close.original)
            else requireOriginalBusinessPublicationAbsenceNative(requireNotNull(provisionerCandidate), close.original)
            if (admissions != null) requireNotNull(deviceAdmissionsNative).reobserveOriginalHistory(admissions,close.original)
            else requireOriginalOnlyIssuerNative(requireNotNull(provisionerCandidate))
        }
        close.consumed=true
        historyStorage=null; historyClose=null // Forget only a genuinely closed, reobserved session.
        synchronized(historyDeliveryGate) {
            if(dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            check(historyDelivery==null && checkpointHistoryDelivery==null && admittedRoomRead==null && admittedCheckpointRoomRead==null)
            historyDelivery=actual; historyEmployeeDelivery=employees; historyPolicyDelivery=policies
            historyBusinessPublicationDelivery=publications
            historyDeviceAdmissionDelivery=admissions
            historyReceiptMembershipDelivery=if (receiptData != null) receiptMembershipDataHandle else null
        }
        work.roomCoroutines.traceStage("history-read-reobserve-returned")
        actual
    }
    override fun completeOriginalReadDelivery(afterClose: OriginalNativeHistorySnapshot) {
        synchronized(historyDeliveryGate) {
            // Bounded actual elapsed/work-denial observation only; no provider or storage IO.
            // A later denial does not change the already selected historical receipt into RUN.
            work.requireActive()
            if(dataUseDeniedNoIo() || historyDelivery !== afterClose || afterClose.ownerIdentity !== ownerToken)
                selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            historyDelivery=null; historyEmployeeDelivery=null; historyPolicyDelivery=null // Receipt-only delivery grants no employee/policy custody.
            historyBusinessPublicationDelivery=null
            historyDeviceAdmissionDelivery=null
            if (historyReceiptMembershipDelivery != null) receiptMembershipData?.abandonDeliveryNoIo()
            historyReceiptMembershipDelivery=null
        }
    }

    /** Retain the real paired-pager resource BEFORE its first original pin or SQLite open. */
    internal fun retainHistoryRollbackPagerNative(candidate: AndroidSelfOwnedHistoryReadStorage.RollbackPager) {
        requireNotNull(environment).requireExistingOriginalObservation(); requireDataNative()
        check(historyClaimed.get() && historyStorage==null && historyPager==null && historyPagerClose==null &&
            synchronized(historyDeliveryGate) {
                historyDelivery==null && checkpointHistoryDelivery==null && admittedRoomRead==null && admittedCheckpointRoomRead==null
            })
        candidate.requireOriginalCustody(this,work,requireNotNull(environment),requireNotNull(namespace),
            requireNotNull(requireNotNull(historyAnchor).snapshotOriginal().record.nativeDatabase))
        historyPager=candidate
    }
    internal fun historyRollbackPagerActuallyClosedNative(candidate: AndroidSelfOwnedHistoryReadStorage.RollbackPager,
        close: AndroidSelfOwnedHistoryReadStorage.ActualPagerClose) {
        check(historyPager===candidate && historyPagerClose==null)
        close.requireOriginalPager(candidate)
        historyPagerClose=close
        // Keep both exact objects until a future REAL fenced/drained F03 coordinator consumes
        // them into its stable scan. P3 has no path to consume, recover, settle or admit them.
    }
    private suspend fun <T> historyOperation(dispose: (T) -> Unit = {}, body: () -> T): T = runHistoryTask(dispose) {
        requireDataNative()
        check(historyClaimed.get())
        body()
    }

    /** Read-only frame task whose body already performs full before/after native anchor proofs
     * (`snapshotOriginal()`) with no subsequent I/O before returning. */
    private suspend fun <T> runReadOnlyHistoryTask(dispose: (T) -> Unit = {}, body: () -> T): T = when (val result = work.run {
        object : AndroidOwnedTask<T> {
            override fun execute(): T {
                requireNotNull(environment).requireExistingOriginalObservation()
                if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                val result = body()
                try {
                    work.requireActive()
                    if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                    return result
                } catch (failure: Throwable) {
                    dispose(result)
                    throw failure
                }
            }
            override fun discard(value: T) = dispose(value)
            override fun clearInputs() = Unit
        }
    }) {
        is AndroidOwnedResult.Value -> result.value
        is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
    }

    private suspend fun <T> runHistoryTask(dispose: (T) -> Unit = {}, body: () -> T): T = when(val result=work.run {
        object: AndroidOwnedTask<T> {
            override fun execute(): T {
                requireNotNull(environment).requireExistingOriginalObservation()
                val result = body()
                try {
                    requireDataNative()
                    return result
                } catch (failure: Throwable) {
                    dispose(result)
                    throw failure
                }
            }
            override fun discard(value: T) = dispose(value)
            override fun clearInputs() = Unit
        }
    }) {
        is AndroidOwnedResult.Value -> result.value
        is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
    }
    internal fun readOriginalStateForHistoryNative(): SelfOwnedOriginalJournalState = readOriginalStateNative()
    internal fun historyClockSampleNative(): AndroidSelfOwnedNativeClockSample =
        requireNotNull(nativeSecurity).observeNativeOnly() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
    internal fun newCeremoniesAllowedNoIo(): Boolean = !ceremoniesDenied.get() && !dataUseDeniedNoIo()
    internal fun requestHistoryLifetimeClose() { work.requestClose { closeNative() } }

    override suspend fun requireUnborrowedRoomEntry(): Unit = work.requireUnborrowedRoomEntry()

    override suspend fun <T> runRoomWork(block: suspend () -> T, discard: suspend (T) -> Unit): T =
        work.runRoom(block, discard)

    suspend fun openRoomDriver(): AndroidSelfOwnedRoomDriver = historyOperation {
        check(roomDriver == null && historyStorage == null && historyClose == null &&
            checkpointHistoryClose == null && historyPager == null)
        val (admittedFull, admittedCheckpoint) = synchronized(historyDeliveryGate) {
            check(!dataUseDeniedNoIo() && historyDelivery == null && checkpointHistoryDelivery == null)
            val full = admittedRoomRead
            val checkpoint = admittedCheckpointRoomRead
            check(!(full != null && checkpoint != null))
            admittedRoomRead = null
            admittedCheckpointRoomRead = null
            full to checkpoint
        }
        val anchor = requireNotNull(historyAnchor)
        val original = if (admittedCheckpoint != null) {
            check(admittedCheckpoint.ownerIdentity === ownerToken && admittedCheckpoint.consumed &&
                receiptMembershipData == null)
            val current = anchor.requireSameOriginalCut(admittedCheckpoint.original)
            val record = current.record
            check(record.nativeDatabase != null && record.pending == null && record.parent != null &&
                record.firstChild != null && record.receipt != null && record.issuerAcknowledgement != null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                record.retiredAttempts.all { it.issuerRetirementDigest != null })
            current
        } else {
            val current = anchor.snapshotOriginal()
            val record = current.record
            check(record.pending == null)
            if (record.nativeDatabase != null) {
                anchor.requireSameOriginalCut(admittedFull ?: error("Original room admission required"))
            } else {
                check(admittedFull == null && record.parent == null &&
                    record.attempt?.phase == NativeHistoryAttemptPhaseV2.SQL_SUBMISSION_ARMED)
            }
            current
        }
        val path = requireNotNull(namespace).prepareRoomDatabaseFile(original.record)
        AndroidSelfOwnedRoomDriver(this, work, requireNotNull(namespace), anchor, path).also {
            val preview = admittedCheckpoint?.retailCashierPreview == true
            val operational = admittedCheckpoint?.operational == true
            check(!(preview && operational))
            checkpointRoomAdmissionHeld.set(admittedCheckpoint != null && !preview && !operational)
            checkpointRoomRetailCashierPreview.set(preview)
            roomDriver = it
        }
    }
    suspend fun finishRoomOpen(driver: AndroidSelfOwnedRoomDriver) {
        check(roomDriver === driver && roomFrame == null && originalRoomOpen == null)
        work.roomCoroutines.drainBeforeNative()
        historyOperation {
            driver.finishOriginalRoomOpen()
            originalRoomOpen = OriginalRoomOpen(driver, work.roomCoroutines.currentNativeInvocation())
        }
    }

    override fun retainOriginalRoomClose(databaseIdentity: Any, closeActualRoom: () -> Unit) {
        val original = checkNotNull(originalRoomOpen)
        check(historyClaimed.get() && !dataUseDeniedNoIo() && !nativeCloseStarted &&
            roomDriver === original.driver && roomFrame == null && historyStorage == null && historyPager == null &&
            work.roomCoroutines.currentNativeInvocation() === original.invocation)
        // Only the private original constructor at THIS completed real driver-open cut can
        // register its bound database::close; a later loan cannot substitute another owner.
        work.retainOriginalRoomClose(this, original.driver, databaseIdentity, closeActualRoom)
    }

    override fun requireOriginalRoomCloseOwner(driver: Any) {
        // Denial is expected here. Check only the original retained resource identities;
        // never reopen/read data or replace a driver before executing the actual bound close.
        check(roomDriver === driver && originalRoomOpen?.driver === driver &&
            !actuallyClosed.get() && !nativeCloseStarted)
    }

    override suspend fun prepareActualRoomClose() {
        try {
            work.requireNoRetainedOriginalRoomClose()
            work.roomCoroutines.prepareActualRoomClose()
        }
        catch (failure: Throwable) { work.roomCoroutines.fault(); throw failure }
    }
    override suspend fun recoverOriginalRollbackPager(): Unit = historyOperation {
        recoverRollbackPagerNative(requireNotNull(historyAnchor).snapshotOriginal())
    }

    override suspend fun observePendingOrdinaryRoomSqlCut(): NativeHistoryPendingRoomSqlCut = historyOperation {
        checkNotNull(recoverRollbackPagerNative(requireOrdinaryPendingProbe(), observePending = true).observedPendingCut)
    }

    override suspend fun readWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
    ): NativeHistoryWitnessedPendingChild? =
        historyOperation<NativeHistoryWitnessedPendingChild?>(dispose = { value -> value?.clear() }) {
            val original = requireOrdinaryPendingProbe()
            recoverRollbackPagerNative(original)
            recoverRollbackPagerNative(original, observePending = true, verifyPendingState = verifyState,
                stablePendingRead = true).witnessedChild
        }

    override suspend fun settleWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
        verifyClosedBody: (NativeHistoryWitnessedPendingChild) -> Unit,
    ): OriginalNativeHistorySnapshot? = historyOperation {
        val original = requireOrdinaryPendingProbe()
        if (!original.record.isOrdinaryCommitWitnessCut()) return@historyOperation null
        recoverRollbackPagerNative(original)
        val closed = recoverRollbackPagerNative(original, observePending = true, verifyPendingState = verifyState,
            stablePendingRead = true, verifyClosedBody = verifyClosedBody)
        val selected = closed.witnessedChild ?: return@historyOperation null
        try {
            requireDataNative()
            val child = closed.consumeWitnessedPendingChild(original)
            requireNotNull(historyAnchor).settleWitnessedOrdinaryRoomChild(original, child)
        } finally { selected.clear() }
    }

    override suspend fun abandonUnsubmittedOrdinaryRoomChild(): OriginalNativeHistorySnapshot? = historyOperation {
        val original = requireOrdinaryPendingProbe()
        if (!original.record.isOrdinaryCommitWitnessCut() ||
            original.record.pending?.ordinarySubmission != NativeOrdinaryRoomSubmission.RESERVED) return@historyOperation null
        recoverRollbackPagerNative(original)
        val closed = recoverRollbackPagerNative(original, observePending = true, stablePendingRead = true,
            verifyPendingState = { _, _ -> selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE) })
        try {
            requireDataNative()
            closed.consumeUnsubmittedParent(original)
            requireNotNull(historyAnchor).abandonUnsubmittedOrdinaryRoomChild(original)
        } finally { closed.witnessedChild?.clear() }
    }

    private fun requireOrdinaryPendingProbe(): OriginalNativeHistorySnapshot {
        val original = requireNotNull(historyAnchor).snapshotOriginal()
        val record = original.record
        val parent = record.parent ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        val pending = record.pending ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        val intent = pending.originalIntent
        if (record.firstChild == null || record.receipt == null || record.issuerAcknowledgement == null ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null } ||
            intent.purposeTag !in 2..3 || intent.originalOperationId != intent.originalRequestId ||
            intent.originalActorId == null ||
            pending.finalDeadline != null || pending.protectedFinal != null || pending.businessPublications != null ||
            pending.child.historySequence != parent.historySequence + 1 ||
            pending.child.commandEpoch != parent.commandEpoch ||
            pending.child.commandSequence != parent.commandSequence + 1) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        }
        return original
    }

    internal fun requirePendingOrdinaryCommitWitnessNative(original: OriginalNativeHistorySnapshot,
        sequence: Long, headerDigest: PayloadDigest, bytes: ByteArray): PayloadDigest {
        requireDataNative()
        check(roomDriver == null && roomFrame == null && historyPager != null)
        return requireNotNull(historyAnchor).requireOrdinaryCommitWitness(original, sequence, headerDigest, bytes)
    }

    private fun recoverRollbackPagerNative(original: OriginalNativeHistorySnapshot,
        observePending: Boolean = false,
        verifyPendingState: ((NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit)? = null,
        stablePendingRead: Boolean = false,
        verifyClosedBody: ((NativeHistoryWitnessedPendingChild) -> Unit)? = null,
    ): AndroidSelfOwnedHistoryReadStorage.ActualPagerClose {
        check(roomDriver == null && roomFrame == null && historyStorage == null &&
            historyClose == null && checkpointHistoryClose == null && historyPager == null)
        val binding = requireNotNull(original.record.nativeDatabase)
        val pager = AndroidSelfOwnedHistoryReadStorage.RollbackPager.retainedCandidate(this, work,
            requireNotNull(environment), requireNotNull(namespace), binding)
        val close = pager.recoverAndCloseNative(original.takeIf { observePending }, verifyPendingState, stablePendingRead, verifyClosedBody)
        try {
            check(historyPager === pager && historyPagerClose === close)
            close.requireOriginalPager(pager)
            requireNotNull(historyAnchor).requireSameOriginalCut(original)
            historyPager = null; historyPagerClose = null
            return close
        } catch (failure: Throwable) {
            close.witnessedChild?.clear()
            throw failure
        }
    }
    override suspend fun beginRoomFrame(): SelfOwnedNativeRoomFrame = beginRoomFrameForOperation(null)
    override suspend fun beginReadOnlyRoomFrame(): SelfOwnedNativeRoomFrame = beginRoomFrameForOperation(null, readOnly = true)
    /** Between frames only, under this native exclusion; the anchor must be unchanged across the copy. */
    override suspend fun captureBackupSnapshot(destinationPath: String): SelfOwnedNativeBackupCapture {
        requireNotRetailCashierPreview()
        work.roomCoroutines.drainBeforeNative()
        val capture = historyOperation {
            check(roomFrame == null && historyStorage == null && historyPager == null)
            val anchor = requireNotNull(historyAnchor)
            val original = anchor.snapshotOriginal()
            check(original.record.pending == null && original.record.nativeDatabase != null)
            val (version, identity) = requireNotNull(roomDriver).captureBackupInto(destinationPath)
            val after = anchor.snapshotOriginal()
            check(after.recordDigest == original.recordDigest && after.record.generation == original.record.generation &&
                after.record.pending == null)
            SelfOwnedNativeBackupCapture(original.record.generation, original.recordDigest, identity, version)
        }
        work.roomCoroutines.resumeQueriesAfterNative()
        return capture
    }
    override suspend fun beginApprovedCommandRoomFrame(operationId: com.ukkera.pos.types.DomainId): SelfOwnedNativeRoomFrame =
        beginRoomFrameForOperation(operationId)
    /** Cashier-preview custody carries no approved, governance, serial or backup native lane. */
    private fun requireNotRetailCashierPreview() {
        if (checkpointRoomRetailCashierPreview.get()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    }
    private suspend fun beginRoomFrameForOperation(
        approvedOperationId: com.ukkera.pos.types.DomainId?,
        readOnly: Boolean = false,
    ): SelfOwnedNativeRoomFrame {
        if (checkpointRoomAdmissionHeld.get()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        if (approvedOperationId != null) {
            check(!readOnly)
            requireNotRetailCashierPreview()
        }
        work.roomCoroutines.drainBeforeNative()
        val body: () -> SelfOwnedNativeRoomFrame = {
            if (approvedOperationId != null) requireDataNative()
            check(historyClaimed.get())
            check(roomFrame == null && historyStorage == null && historyPager == null)
            // For an ordinary entry the anchored read supplies the fresh native
            // observation before any attachment or publication read.
            val original = requireNotNull(historyAnchor).snapshotOriginal()
            check(original.record.pending == null && original.record.nativeDatabase != null)
            // Actual canonical anchor bytes + a complete pending/final-decision reservation,
            // before driver attach/BEGIN or any application SQL. No submitted child is evicted.
            try {
                if (approvedOperationId == null) NativeHistoryFinalDecisionCapacity.requireBeforeRoomSubmission(original)
                else NativeHistoryFinalDecisionCapacity.requireBeforeApprovedRoomSubmission(original)
            }
            catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED) }
            // Refresh existing company content before attach/BEGIN under this same native
            // exclusion. Catalog validation may then read immutable history without native
            // reentry, including after a lost publication response. No new owner is acquired.
            // A read-only frame forbids preparing or committing any Room child, so it skips
            // write-only business publication capture.
            SelfOwnedNativeRoomFrame(ownerToken, AndroidP256Primitives.newId(), original, approvedOperationId, readOnly = readOnly).also {
                if (!readOnly) it.registeredBusinessPublicationObservation = captureOriginalBusinessPublicationObservationNative(it)
                requireNotNull(roomDriver).attach(it); roomFrame = it
            }
        }
        val frame = if (readOnly) runReadOnlyHistoryTask(body = body) else runHistoryTask(body = body)
        work.roomCoroutines.resumeQueriesAfterNative()
        return frame
    }
    override suspend fun prepareRoomChild(frame: SelfOwnedNativeRoomFrame, child: NativeHistoryRecordedHeadV2,
        intent: NativeHistoryOriginalIntentV2, installation: SelfOwnedInstallationChild?,
        finalDeadline: NativeHistoryFinalDeadlineDeclaration?, protectedFinal: NativeHistoryProtectedFinalDeclaration?,
        businessPublications: NativeCompanyBusinessPublicationObservation?, businessPublicationDependencies: ByteArray?,
        ordinaryCommitEvidence: NativeOrdinaryCommitEvidenceV2?): Unit {
        when (val result=work.run {
            // Copy only bounded application DATA in the original admitted preparation.
            // Its actual native task cleanup owns this buffer even after cancellation.
            if (businessPublicationDependencies != null &&
                businessPublicationDependencies.size > SelfOwnedNativeHistoryWireV2.MAX_CAPSULE_BYTES)
                selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
            val dependencies=businessPublicationDependencies?.copyOf()
            object: AndroidOwnedTask<Unit> {
                override fun execute() {
                    requireNotNull(environment).requireExistingOriginalObservation()
                    if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                    check(historyClaimed.get())
                    if (intent.purposeTag == NativeSerialPrivatePublicationRequestCodecV1.PURPOSE_TAG)
                        selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                    if (checkpointRoomRetailCashierPreview.get()) {
                        // Wire purposes 2..9 cover ordinary commands, result recovery and current session/throttle work.
                        if (intent.purposeTag !in 2..9 || installation != null || protectedFinal != null ||
                            businessPublications != null || dependencies != null)
                            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                    }
                    check(roomFrame === frame)
                    if (frame.readOnly) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                    val driver = requireNotNull(roomDriver)
                    driver.requireAttached(frame)
                    val anchor = requireNotNull(historyAnchor)
                    // The anchor reobserves the complete original journal and keys before it
                    // retains the child. The frame and driver checks above are memory-only.
                    val prepared = anchor.retainRoomChild(frame, child, intent, installation, finalDeadline, protectedFinal,
                        businessPublications, dependencies, ordinaryCommitEvidence)
                    if (ordinaryCommitEvidence != null && prepared.record.isOrdinaryCommitWitnessCut()) {
                        val witness = anchor.prepareOrdinaryCommitWitness(frame, prepared, ordinaryCommitEvidence)
                        try { driver.retainOrdinaryCommitWitness(frame, witness) }
                        catch (failure: Throwable) { witness.clear(); throw failure }
                    }
                    requireDataNative()
                }
                override fun discard(value: Unit) = Unit
                override fun clearInputs() { dependencies?.fill(0) }
            }
        }) {
            is AndroidOwnedResult.Value -> Unit
            is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
        }
    }
    override suspend fun prepareSerialPrivateRoomChild(frame: SelfOwnedNativeRoomFrame, child: NativeHistoryRecordedHeadV2,
        access: NativeSerialPrivateRequestCapsuleV1, origin: NativeSerialPrivateRequestCapsuleV1,
        declaration: NativeHistoryProtectedFinalDeclaration): Unit {
        requireNotRetailCashierPreview()
        when (val result = work.run {
            val accessInputs = access.copyNativeInputs()
            val originInputs = try { origin.copyNativeInputs() }
            catch (failure: Throwable) { accessInputs.clear(); throw failure }
            object : AndroidOwnedTask<Unit> {
                override fun execute() {
                    requireNotNull(environment).requireExistingOriginalObservation(); requireDataNative()
                    serialPrivateRequire(historyClaimed.get() && originalPeer?.isCurrent() == true && roomFrame === frame &&
                        frame.ownerIdentity === ownerToken && frame.approvedOperationId == null && !frame.readOnly)
                    requireNotNull(roomDriver).requireAttached(frame)
                    val actual = requireNotNull(historyAnchor).requireSameOriginalCut(frame.original)
                    val record = actual.record
                    serialPrivateRequire(record.parent != null && record.pending == null && record.nativeDatabase != null &&
                        record.issuerAcknowledgement != null)
                    val requests = decodeSerialPrivateRequests(accessInputs, originInputs)
                    try {
                        requireSerialPrivateRequestPair(record, requests, accessInputs, originInputs)
                        serialPrivateRequire(record.protectedFinalDecisions.none {
                            it.declaration.originalRequestId == requests.access.requestId
                        })
                        val intent = accessInputs.intent(requests.access, declaration.actorId)
                        declaration.requireIntent(intent)
                        if (requests.access.operation == NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE) {
                            // The requester origin must predate its native record; matching old
                            // native bytes without an origin can never be adopted by a new actor.
                            val proposal = requests.origin.originalProposal()
                            try {
                                val native = sameBusinessPublicationsNative()
                                native.withVerifiedIssuerHistory(actual) { native.requireFreshPrivateSerialOrigin(proposal) }
                            }
                            finally { proposal.discardUndeliveredNativeContent() }
                        } else {
                            val originalDecision = requireSerialPrivateDecision(record, requests.origin, originInputs)
                            serialPrivateRequire(originalDecision.declaration.actorId == declaration.actorId)
                        }
                        requireSerialPrivateAccessNow(declaration, null)
                        try { NativeHistoryFinalDecisionCapacity.requireBeforeRoomSubmission(actual) }
                        catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED) }
                        requireNotNull(historyAnchor).retainRoomChild(frame, child, intent, null, null, declaration, null, null)
                        requireDataNative()
                    } catch (_: IllegalArgumentException) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
                    } catch (_: LocalCompanyAuthorityRefusal) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                    } finally { requests.clear() }
                }
                override fun discard(value: Unit) = Unit
                override fun clearInputs() { accessInputs.clear(); originInputs.clear() }
            }
        }) {
            is AndroidOwnedResult.Value -> Unit
            is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
        }
    }

    private class SerialPrivateRequests(
        val access: NativeSerialPrivatePublicationRequestV1,
        val origin: NativeSerialPrivatePublicationRequestV1,
    ) {
        fun clear() { access.clearOriginalContent(); origin.clearOriginalContent() }
    }

    private fun decodeSerialPrivateRequests(access: NativeSerialPrivateRequestInputsV1,
        origin: NativeSerialPrivateRequestInputsV1): SerialPrivateRequests {
        var accessRequest: NativeSerialPrivatePublicationRequestV1? = null
        return try {
            val decodedAccess = NativeSerialPrivatePublicationRequestCodecV1.decode(access.requestBytes); accessRequest = decodedAccess
            SerialPrivateRequests(decodedAccess, NativeSerialPrivatePublicationRequestCodecV1.decode(origin.requestBytes))
        } catch (_: IllegalArgumentException) {
            accessRequest?.clearOriginalContent(); selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        } catch (failure: Throwable) {
            accessRequest?.clearOriginalContent(); throw failure
        }
    }

    private fun serialPrivateRequire(condition: Boolean) {
        if (!condition) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    }

    private fun requireSerialPrivateRequestPair(record: NativeHistoryAnchorRecordV2, requests: SerialPrivateRequests,
        access: NativeSerialPrivateRequestInputsV1, origin: NativeSerialPrivateRequestInputsV1) {
        serialPrivateRequire(requests.origin.operation == NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE &&
            requests.access.sameTarget(requests.origin) && requests.origin.scope == record.allocation.coordinates.scope &&
            requests.origin.originalAllocationDigest == record.allocation.digest)
        if (requests.access.operation == NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE) {
            serialPrivateRequire(access.requestBytes.contentEquals(origin.requestBytes) &&
                access.dependencyBytes.contentEquals(origin.dependencyBytes) && access.factBytes.contentEquals(origin.factBytes))
        } else serialPrivateRequire(requests.access.originRequestId == requests.origin.requestId &&
            requests.access.originRequestDigest == sha256(origin.requestBytes))
    }

    /** Select only from the reauthenticated actual anchor, never a caller decision DTO. */
    private fun requireSerialPrivateDecision(record: NativeHistoryAnchorRecordV2,
        request: NativeSerialPrivatePublicationRequestV1, inputs: NativeSerialPrivateRequestInputsV1): NativeHistoryProtectedFinalDecision {
        val decision = record.protectedFinalDecisions.singleOrNull { it.declaration.originalRequestId == request.requestId }
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        serialPrivateRequire(decision.scope == record.allocation.coordinates.scope &&
            decision.originalAllocationDigest == record.allocation.digest &&
            decision.declaration.originalRequestDigest == sha256(inputs.requestBytes))
        val intent = inputs.intent(request, decision.declaration.actorId)
        decision.declaration.requireIntent(intent)
        val intentBytes = SelfOwnedNativeHistoryWireV2.encodeIntent(intent)
        try { serialPrivateRequire(sha256(intentBytes) == decision.originalIntentDigest) }
        finally { intentBytes.fill(0) }
        return decision
    }

    /** Native issuer/boot/elapsed observation; historical origin expiry is deliberately not renewed. */
    private fun requireSerialPrivateAccessNow(declaration: NativeHistoryProtectedFinalDeclaration,
        finalObservation: LocalAuthenticationObservation?) {
        val sample = historyClockSampleNative()
        try { declaration.requireObservation(LocalAuthenticationObservation(sample.issuerContextId, sample.moment)) }
        catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED) }
        finalObservation?.let {
            serialPrivateRequire(sample.issuerContextId == it.issuerContextId && sample.moment.bootId == it.moment.bootId &&
                sample.moment.elapsedMillis >= it.moment.elapsedMillis)
        }
    }

    override fun captureRoomFinalDeadlineNow(frame: SelfOwnedNativeRoomFrame, finalWall: com.ukkera.pos.types.UtcInstant) {
        // Only registry/immutable field comparisons. The kernel already made its real final
        // wall and denial/elapsed decisions; this is not another clock or authorization read.
        check(roomFrame === frame && frame.ownerIdentity === ownerToken && !frame.consumed && frame.finalized &&
            frame.nativeBegan && frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN && frame.finalDeadlineDecision == null)
        val declaration = checkNotNull(frame.finalDeadline)
        frame.finalDeadlineDecision = NativeHistoryFinalDeadlineDecision(frame.original.record.allocation.coordinates.scope,
            frame.original.record.allocation.digest, checkNotNull(frame.preparedChild), checkNotNull(frame.preparedIntentDigest),
            declaration, finalWall)
    }
    override fun finishRoomFrameNow(frame: SelfOwnedNativeRoomFrame) {
        check(roomFrame === frame && frame.ownerIdentity === ownerToken && !frame.consumed && !frame.finalized &&
            frame.nativeBegan && frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN)
        work.requireActive()
        if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        val sample = requireNotNull(nativeSecurity).observeNativeOnly() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        if (frame.original.record.parent == null) {
            val attempt = requireNotNull(frame.original.record.attempt)
            check(newCeremoniesAllowedNoIo() && sample.issuerContextId == attempt.facts.issuerContextId &&
                sample.moment.bootId == attempt.facts.monotonicBootId && sample.moment.elapsedMillis < attempt.facts.deadlineElapsedMillis)
        }
        frame.protectedFinal?.let { declaration ->
            // The existing last native observation, not a caller's success flag or another
            // environment callback. No IO, suspension or clock follows these comparisons.
            check(frame.protectedFinalDecision == null && frame.original.record.parent != null)
            if (frame.finalDeadline != null) check(frame.approvedOperationId == declaration.originalRequestId)
            val observed = LocalAuthenticationObservation(sample.issuerContextId, sample.moment)
            declaration.requireObservation(observed)
            frame.protectedFinalDecision = NativeHistoryProtectedFinalDecision(frame.original.record.allocation.coordinates.scope,
                frame.original.record.allocation.digest, checkNotNull(frame.preparedChild), checkNotNull(frame.preparedIntentDigest),
                declaration, observed)
        }
        employeeEnrollmentsNative?.finishNativeNow(frame, sample)
        employeePolicyActivationsNative?.finishNativeNow(frame, sample)
        deviceAdmissionsNative?.finishNativeNow(frame, sample)
        frame.finalized = true
    }
    override suspend fun settleRoomFrameAfterOuter(frame: SelfOwnedNativeRoomFrame): SelfOwnedNativeRoomSettlement {
        // useWriterConnection schedules refreshAsync and returns WITHOUT awaiting that Job.
        // Drain its real children/NonCancellable scopes/runnable tails before touching raw SQL
        // or publishing native settlement; never join the idle Room supervisor here.
        work.roomCoroutines.drainBeforeNative()
        val body: () -> SelfOwnedNativeRoomSettlement = {
            check(historyClaimed.get())
            check(roomFrame === frame); requireNotNull(roomDriver).requireAttached(frame)
            requireNotNull(roomDriver).releaseAfterOuter(frame)
            val result = requireNotNull(historyAnchor).settleRoomAfterActualOuter(frame)
            if (frame.readOnly) {
                check(
                    frame.preparedChild == null &&
                        frame.installationChild == null &&
                        result.original.record.pending == null &&
                        result.original.record.parent == frame.original.record.parent,
                )
            }
            employeeEnrollmentsNative?.settleAfterActualOuter(frame, result)
            employeePolicyActivationsNative?.settleAfterActualOuter(frame, result)
            deviceAdmissionsNative?.settleAfterActualOuter(frame, result)
            roomFrame = null
            receiptMembershipInstallationSettlement = if (result.disposition == SelfOwnedNativeSqlDisposition.COMMITTED &&
                frame.installationChild != null && frame.original.record.parent == null && frame.preparedChild?.historySequence == 1L &&
                result.original.record.pending == null && result.original.record.parent == frame.preparedChild) result else null
            result
        }
        return if (frame.readOnly) runReadOnlyHistoryTask(body = body) else historyOperation(body = body)
    }
    override fun retainUnknownRoomFrame(frame: SelfOwnedNativeRoomFrame) {
        check(roomFrame === frame && frame.ownerIdentity === ownerToken)
        // Do not clear the registered pending/frame or release the P2 exclusion.
        denyDataUse(); work.nativeClosureUnknown()
    }
    /** Company/installer workflows are Android V1 registry only; other registries are UNSUPPORTED_PLATFORM. */
    private fun sameOriginalIssuerRegistryNative(): LocalProvisionerRegistryStore {
        val actualEnvironment = requireNotNull(environment)
        actualEnvironment.requireExistingOriginalObservation()
        provisionerCandidate?.let { it.assertContinuity(); return it.legacyCompanyRegistry() }
        val registry = platform.provisionerRegistry(actualEnvironment, work)
        provisionerCandidate = registry // Retain before its original-only descriptor acquisition.
        registry.openExistingNative()
        return registry.legacyCompanyRegistry()
    }
    /**
     * Format-dispatched registry of the same original issuer. The registry's original format must be
     * the journal's (V1 Android, V2 Windows/macOS); nothing is re-tried as another version.
     */
    private fun sameOriginalIssuerRegistryNeutral(): SelfOwnedOriginalRegistryStore {
        val actualEnvironment = requireNotNull(environment)
        actualEnvironment.requireExistingOriginalObservation()
        val registry = provisionerCandidate?.also { it.assertContinuity() } ?: platform.provisionerRegistry(actualEnvironment, work).also {
            provisionerCandidate = it // Retain before its original-only descriptor acquisition.
            it.openExistingNative()
        }
        val expected = actualEnvironment.originalFormat()
        when (registry) {
            is LocalProvisionerRegistryStore -> if (expected != SelfOwnedOriginalFormat.V1) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            is SelfOwnedProvisionerRegistryStoreV2 -> if (expected != SelfOwnedOriginalFormat.V2) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
        return registry
    }
    /**
     * A retained company bootstrap means a company container in either format. A desktop V2 company
     * container is never treated as an original-only issuer: its employee, policy, pairing and
     * admission workflows use the V2 custody ([SelfOwnedDesktopCompanyCustodyV2]); business
     * publication and the remaining V1-only company paths stay refused (UNSUPPORTED_PLATFORM).
     */
    private fun SelfOwnedOriginalRegistryStore.holdsCompanyContainer(): Boolean = when (this) {
        is LocalProvisionerRegistryStore -> companyBootstrapRecord() != null
        is SelfOwnedProvisionerRegistryStoreV2 -> companyBootstrapRecordV2() != null
        else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    }
    /** Re-authenticates the original-only issuer through the registry's own format; V1 is unchanged. */
    private fun requireOriginalOnlyIssuerNative(registry: SelfOwnedOriginalRegistryStore) {
        when (registry) {
            is LocalProvisionerRegistryStore -> requireLegacyOriginalIssuerNative(registry)
            is SelfOwnedProvisionerRegistryStoreV2 -> {
                check(registry.companyBootstrapRecordV2() == null)
                val bootstrap = registry.bootstrapRecordV2() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                if (!bootstrap.installedTarget.matches(requireNotNull(environment).installedTarget))
                    selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                val keys = platform.provisionerKeys(requireNotNull(environment), registry, work)
                keys.assertAllOriginalKeys()
                val state = registry.readOriginalRegistryState(keys) as? SelfOwnedOriginalRegistryState.V2
                    ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                requireOriginalIssuerRootNative(state.value.root); registry.assertContinuity()
            }
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
    }
    private fun SelfOwnedOriginalRegistryStore.legacyCompanyRegistry(): LocalProvisionerRegistryStore =
        this as? LocalProvisionerRegistryStore ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    private fun requireOriginalIssuerRootNative(root: SelfOwnedSignedDocumentV1) {
        val expected = requireNotNull(journal).originalIntent().source.root.copyWireBytes()
        val actual = root.copyWireBytes()
        try { if (!actual.contentEquals(expected)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT) }
        finally { expected.fill(0); actual.fill(0) }
    }
    private fun requireLegacyOriginalIssuerNative(registry: LocalProvisionerRegistryStore) {
        // A genuine old original-only bootstrap is explicitly supported. Missing/corrupt
        // namespaces, files, keys or company state NEVER become benign employee absence.
        check(registry.companyBootstrapRecord() == null)
        val keys = platform.provisionerKeys(requireNotNull(environment), registry, work).legacyProvisionerKeys()
        keys.assertAllOriginalKeys()
        val state = registry.readState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        requireOriginalIssuerRootNative(state.root); registry.assertContinuity()
    }
    private fun isAdditionalBranchInstallation(): Boolean {
        val source = requireNotNull(journal).originalIntent().source
        return source is SelfOwnedOriginalSource.V2 && source.value.packet.preparation.preparation.serial > 1L
    }

    private fun requireAdditionalBranchOriginVerified() {
        check(isAdditionalBranchInstallation())
        requireNotNull(signing).verifyOriginalSource()
    }

    private fun selectOriginalEmployeeHistoryNative(original: OriginalNativeHistorySnapshot): NativeEmployeeEnrollmentHistorySelection? {
        if (isAdditionalBranchInstallation()) {
            requireAdditionalBranchOriginVerified()
            return null
        }
        val registry = sameOriginalIssuerRegistryNeutral()
        if (!registry.holdsCompanyContainer()) {
            requireOriginalOnlyIssuerNative(registry)
            return null // No employee source protocol/custody on a proved legacy bootstrap.
        }
        return sameEmployeeEnrollmentsNative().selectOriginalHistory(original)
    }
    private fun selectOriginalPolicyHistoryNative(original: OriginalNativeHistorySnapshot): NativeEmployeePolicyActivationHistorySelection? {
        if (isAdditionalBranchInstallation()) {
            requireAdditionalBranchOriginVerified()
            return null
        }
        val registry = sameOriginalIssuerRegistryNeutral()
        if (!registry.holdsCompanyContainer()) {
            requireOriginalOnlyIssuerNative(registry)
            return null
        }
        return sameEmployeePolicyActivationsNative().selectOriginalHistory(original)
    }
    private fun selectOriginalBusinessPublicationHistoryNative(original: OriginalNativeHistorySnapshot): NativeBusinessPublicationHistorySelection? {
        if (isAdditionalBranchInstallation()) {
            check(original.record.businessPublicationObservations.isEmpty() && original.record.pending?.businessPublications == null)
            requireNotNull(historyAnchor).requireSameOriginalCut(original)
            requireAdditionalBranchOriginVerified()
            return null
        }
        val registry = sameOriginalIssuerRegistryNeutral()
        if (!registry.holdsCompanyContainer()) {
            requireOriginalBusinessPublicationAbsenceNative(registry, original)
            return null
        }
        requireNotNull(historyAnchor).requireSameOriginalCut(original)
        return sameBusinessPublicationsNative().selectOriginalHistory(original)
    }
    /** Proven issuer-only history cannot contain a company business-publication observation. */
    private fun requireOriginalBusinessPublicationAbsenceNative(registry: SelfOwnedOriginalRegistryStore,
        original: OriginalNativeHistorySnapshot) {
        check(original.record.businessPublicationObservations.isEmpty() && original.record.pending?.businessPublications == null)
        requireNotNull(historyAnchor).requireSameOriginalCut(original)
        requireOriginalOnlyIssuerNative(registry)
    }
    private fun selectOriginalDeviceAdmissionHistoryNative(original: OriginalNativeHistorySnapshot): NativeDeviceAdmissionHistorySelection? {
        if (isAdditionalBranchInstallation()) {
            requireAdditionalBranchOriginVerified()
            return null
        }
        val registry = sameOriginalIssuerRegistryNeutral()
        if (!registry.holdsCompanyContainer()) {
            requireOriginalOnlyIssuerNative(registry)
            return null // Genuine legacy absence never enables the new admission workflow.
        }
        return sameDeviceAdmissionsNative().selectOriginalHistory(original)
    }
    private fun captureOriginalBusinessPublicationObservationNative(frame: SelfOwnedNativeRoomFrame): NativeCompanyBusinessPublicationObservation? {
        if (isAdditionalBranchInstallation()) {
            requireAdditionalBranchOriginVerified()
            return null
        }
        val registry = sameOriginalIssuerRegistryNeutral()
        if (!registry.holdsCompanyContainer()) {
            requireOriginalOnlyIssuerNative(registry)
            return null
        }
        return sameBusinessPublicationsNative().captureRoomObservation(frame)
    }
    private fun sameCompanyKeysNative(): LocalProvisionerNativeKeys {
        companyKeys?.let { return it }
        val registry = sameOriginalIssuerRegistryNative()
        val keys = platform.provisionerKeys(requireNotNull(environment), registry, work).legacyProvisionerKeys()
        val state = registry.readCompanyState(keys) ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
        // Join to the ORIGINAL target's authenticated source, not merely matching company labels/IDs.
        requireOriginalIssuerRootNative(state.original.root)
        return keys.also { companyKeys = it }
    }
    /**
     * A fresh company custody for ONE workflow participant (its own head-ceremony owner, exactly as
     * each Android participant always owned its own installer authentication). Android uses the
     * unchanged V1 registry/keys; Windows/macOS use the V2 container, ledgers and head ceremonies.
     */
    private fun sameWorkflowCustodyNative(): SelfOwnedCompanyCustody {
        val actualEnvironment = requireNotNull(environment)
        return when (val registry = sameOriginalIssuerRegistryNeutral()) {
            is LocalProvisionerRegistryStore -> {
                val keys = sameCompanyKeysNative()
                AndroidCompanyCustodyV1(registry, keys, AndroidLocalInstallerAuthentication(actualEnvironment, registry, keys, work, companyIssuance))
            }
            is SelfOwnedProvisionerRegistryStoreV2 -> {
                val keys = desktopCompanyKeys ?: platform.provisionerKeys(actualEnvironment, registry, work).let {
                    SelfOwnedCompanyAuthorityV2.requireCompanyKeys(it)
                }
                val custody = SelfOwnedDesktopCompanyCustodyV2(actualEnvironment, registry, keys, work, companyIssuance)
                if (desktopCompanyKeys == null) {
                    // Join to the ORIGINAL target's authenticated source, not merely matching company labels/IDs.
                    val state = custody.companyState() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
                    requireOriginalIssuerRootNative(state.original.root)
                    desktopCompanyKeys = keys
                }
                custody
            }
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
    }
    /**
     * Original-installation issuer of the same original company container: Android V1 keeps
     * [AndroidLocalCompanyAuthority]; Windows/macOS V2 uses [SelfOwnedDesktopCompanyInstallationV2]
     * over the same worker, environment, history anchor and issuance gate. Nothing is re-tried as
     * another version.
     */
    private fun sameOriginalInstallationIssuerNative(): LocalCompanyOriginalInstallationIssuer {
        desktopCompanyInstallation?.let { return it }
        companyInstallation?.let { return it }
        val actualEnvironment = requireNotNull(environment)
        return when (val registry = sameOriginalIssuerRegistryNeutral()) {
            is LocalProvisionerRegistryStore -> sameCompanyInstallationNative()
            is SelfOwnedProvisionerRegistryStoreV2 -> {
                val keys = desktopCompanyKeys ?: platform.provisionerKeys(actualEnvironment, registry, work).let {
                    SelfOwnedCompanyAuthorityV2.requireCompanyKeys(it)
                }
                val issuer = SelfOwnedDesktopCompanyInstallationV2(actualEnvironment, registry, keys, work,
                    requireNotNull(historyAnchor), companyIssuance)
                if (desktopCompanyKeys == null) {
                    // Join to the ORIGINAL target's authenticated source, not merely matching company labels/IDs.
                    val state = SelfOwnedDesktopCompanyCustodyV2(actualEnvironment, registry, keys, work, companyIssuance).companyState()
                        ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
                    requireOriginalIssuerRootNative(state.original.root)
                    desktopCompanyKeys = keys
                }
                issuer.also { desktopCompanyInstallation = it }
            }
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
    }
    /**
     * Windows/macOS purchasing-policy issuer of the same original V2 company container, over the same
     * worker, environment and issuance gate; null for the Android V1 registry, whose policy path is
     * the unchanged [AndroidLocalCompanyAuthority]. Nothing is re-tried as another version.
     */
    private fun sameDesktopCompanyPoliciesNative(): SelfOwnedDesktopCompanyPolicyPublicationV2? {
        desktopCompanyPolicies?.let { return it }
        val actualEnvironment = requireNotNull(environment)
        val registry = sameOriginalIssuerRegistryNeutral() as? SelfOwnedProvisionerRegistryStoreV2 ?: return null
        val keys = desktopCompanyKeys ?: platform.provisionerKeys(actualEnvironment, registry, work).let {
            SelfOwnedCompanyAuthorityV2.requireCompanyKeys(it)
        }
        val issuer = SelfOwnedDesktopCompanyPolicyPublicationV2(actualEnvironment, registry, keys, work, companyIssuance)
        if (desktopCompanyKeys == null) {
            // Join to the ORIGINAL target's authenticated source, not merely matching company labels/IDs.
            val state = issuer.readStateOrNull() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            requireOriginalIssuerRootNative(state.original.root)
            desktopCompanyKeys = keys
        }
        return issuer.also { desktopCompanyPolicies = it }
    }
    private fun sameDesktopCompanyInstallationNative(): SelfOwnedDesktopCompanyInstallationV2 =
        sameOriginalInstallationIssuerNative() as? SelfOwnedDesktopCompanyInstallationV2
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    private fun sameCompanyInstallationNative(): AndroidLocalCompanyAuthority {
        companyInstallation?.let { return it }
        val keys = sameCompanyKeysNative()
        return AndroidLocalCompanyAuthority(requireNotNull(environment), requireNotNull(provisionerCandidate).legacyCompanyRegistry(), keys, work,
            requireNotNull(historyAnchor), companyIssuance)
            .also { companyInstallation = it }
    }
    /** Same original worker and keys; constructing this reader grants no history custody
     * and never initializes a missing native companion. Pre-claim trust reads and the
     * later once-only custody claim must use this exact object, not competing anchors. */
    private fun sameHistoryAnchorNative(): AndroidSelfOwnedHistoryAnchor {
        historyAnchor?.let { return it }
        return AndroidSelfOwnedHistoryAnchor(this, requireNotNull(environment), work,
            requireNotNull(namespace), requireNotNull(signing), requireNotNull(material),
            ownerToken, AndroidP256Primitives.newId()).also { historyAnchor = it }
    }

    private fun sameBusinessPublicationsNative(): LocalCompanyBusinessPublicationCore {
        businessPublicationsNative?.let { return it }
        val native = JcaBusinessPublicationCustody(requireNotNull(environment), work, companyIssuance, sameWorkflowCustodyNative())
        val history = sameHistoryAnchorNative()
        return LocalCompanyBusinessPublicationCore(native, history::snapshotOriginal).also { businessPublicationsNative = it }
    }

    private fun sameEmployeeEnrollmentsNative(): AndroidLocalCompanyEmployeeEnrollments {
        employeeEnrollmentsNative?.let { return it }
        return AndroidLocalCompanyEmployeeEnrollments(this, requireNotNull(environment), sameWorkflowCustodyNative(), work, requireNotNull(historyAnchor), companyIssuance).also { employeeEnrollmentsNative = it }
    }
    override suspend fun readOriginalEmployeeEnrollments(): LocalCompanyAuthorityResult<LocalCompanyEmployeeEnrollments> =
        businessOperation(operational = true) {
            sameEmployeeEnrollmentsNative().retained()
            employeeEnrollments ?: LocalCompanyEmployeeEnrollments(this, NativeLocalEmployeeProvisioningAuthority(this))
                .also { employeeEnrollments = it }
        }
    override suspend fun prepareEmployee(requested: LocalEmployeeEnrollmentDefinition, original: OriginalNativeHistorySnapshot):
        LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> = businessOperation(operational = true, newIssuance = true) {
            sameEmployeeEnrollmentsNative().prepare(requested, original)
        }
    override suspend fun approveEmployee(action: LocalEmployeeEnrollmentAction, login: String, secret: CharArray):
        LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> {
        try { return businessOperation(operational = true, newIssuance = true, secret = secret) { owned ->
            sameEmployeeEnrollmentsNative().approve(action, login, requireNotNull(owned))
        } } finally { secret.fill('\u0000') }
    }
    override suspend fun reviewEmployee(id: com.ukkera.pos.types.DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        businessOperation(operational = true, newIssuance = true) { sameEmployeeEnrollmentsNative().review(id) }
    override suspend fun recoverEmployeeApproval(id: com.ukkera.pos.types.DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> =
        businessOperation(operational = true, newIssuance = true) { sameEmployeeEnrollmentsNative().recoverApproval(id) }
    override suspend fun recoverEmployeeConnection(id: com.ukkera.pos.types.DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> =
        businessOperation(operational = true) { sameEmployeeEnrollmentsNative().recoverConnection(id) }
    override suspend fun retainedEmployees(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
        businessOperation(operational = true) { sameEmployeeEnrollmentsNative().retained() }
    override suspend fun originalDefinition(requestId: com.ukkera.pos.types.DomainId,
        login: LocalLoginIdentifier): LocalEmployeeEnrollmentDefinition? = employeeOperation {
        sameEmployeeEnrollmentsNative().originalDefinition(requestId, login)
    }
    override suspend fun beginDispatch(request: LocalProvisioningRequest): NativeLocalEmployeeEnrollmentDispatch = employeeOperation {
        sameEmployeeEnrollmentsNative().beginDispatch(request)
    }
    override suspend fun authorizeEffect(dispatch: NativeLocalEmployeeEnrollmentDispatch,
        request: LocalProvisioningRequest): NativeLocalEmployeeProvisioningPermit? = employeeOperation {
        sameEmployeeEnrollmentsNative().authorizeEffect(dispatch, request)
    }
    override suspend fun lookupReceipt(request: LocalProvisioningRequest): LocalProvisioningReceiptPermit? = employeeOperation {
        sameEmployeeEnrollmentsNative().lookupReceipt(request)
    }
    override fun effectPermitCurrent(permit: NativeLocalEmployeeProvisioningPermit): Boolean =
        employeeEnrollmentsNative?.effectPermitCurrent(permit) == true
    override fun ownCommitCurrent(permit: NativeLocalEmployeeProvisioningPermit): Boolean = employeeEnrollmentsNative?.ownCommitCurrent(permit) == true
    override fun receiptPermitCurrent(permit: LocalProvisioningReceiptPermit): Boolean = employeeEnrollmentsNative?.receiptCurrent(permit) == true
    override suspend fun finishKnownNoEffect(dispatch: NativeLocalEmployeeEnrollmentDispatch): Boolean = employeeOperation {
        check(roomFrame == null); sameEmployeeEnrollmentsNative().finishKnownNoEffect(dispatch)
    }
    override suspend fun acquireConsumedEmployee(requestId: com.ukkera.pos.types.DomainId): NativeEmployeeClientCustody = employeeOperation {
        sameEmployeeEnrollmentsNative().acquireConsumedEmployee(requestId)
    }
    override fun custodyCurrent(custody: NativeEmployeeClientCustody): Boolean = employeeEnrollmentsNative?.custodyCurrent(custody) == true
    override suspend fun acquireJournalAction(custody: NativeEmployeeClientCustody,
        action: NativeEmployeeClientJournalAction): NativeEmployeeJournalAllocation = employeeOperation {
        sameEmployeeEnrollmentsNative().acquireJournalAction(custody, action)
    }
    override fun journalAllocationCurrent(allocation: NativeEmployeeJournalAllocation): Boolean =
        employeeEnrollmentsNative?.allocationCurrent(allocation) == true
    override suspend fun claimJournalOpen(allocation: NativeEmployeeJournalAllocation) {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            try {
                employeeOperation { sameEmployeeEnrollmentsNative().claimJournalOpen(allocation) }
                return
            } catch (unavailable: NativeHistoryUnavailable) {
                // An occupied owner has not run this one-shot claim. Wait only for that
                // contention. Never time out or retry an invocation that was dispatched.
                if (unavailable.reason != SelfOwnedInstallationFailureV1.BUSY ||
                    started.elapsedNow().inWholeMilliseconds >= 1_000L ||
                    journalOpenClaimed(allocation)) throw unavailable
                delay(20L)
            }
        }
    }
    override fun journalOpenClaimed(allocation: NativeEmployeeJournalAllocation): Boolean =
        employeeEnrollmentsNative?.journalOpenClaimed(allocation) == true
    private suspend fun <T> employeeOperation(body: () -> T): T = historyOperation {
        check(originalPeer?.isCurrent() == true && roomDriver != null && roomFrame == null)
        body()
    }
    override suspend fun bindEmployeeProvisioningFrame(native: SelfOwnedNativeRoomFrame,
        permit: NativeLocalEmployeeProvisioningPermit): NativeEmployeeProvisioningFrame = historyOperation {
        requireNotRetailCashierPreview()
        check(roomFrame === native && native.ownerIdentity === ownerToken && originalPeer?.isCurrent() == true)
        requireNotNull(roomDriver).requireAttached(native)
        sameEmployeeEnrollmentsNative().bindFrame(native, permit)
    }
    override suspend fun retainEmployeePreparedEffect(frame: NativeEmployeeProvisioningFrame,
        intent: NativeHistoryOriginalIntentV2, evidence: LocalEmployeeEnrollmentEffectEvidence): Unit = historyOperation {
        check(roomFrame === frame.native && frame.native.ownerIdentity === ownerToken)
        requireNotNull(roomDriver).requireAttached(frame.native)
        sameEmployeeEnrollmentsNative().retainPreparedEffect(frame, intent, evidence)
    }

    private fun sameEmployeePolicyActivationsNative(): AndroidLocalCompanyEmployeePolicyActivations {
        employeePolicyActivationsNative?.let { return it }
        return AndroidLocalCompanyEmployeePolicyActivations(this, requireNotNull(environment), sameWorkflowCustodyNative(), work, requireNotNull(historyAnchor), companyIssuance).also { employeePolicyActivationsNative = it }
    }
    override suspend fun readOriginalEmployeePolicyActivations(): LocalCompanyAuthorityResult<LocalCompanyEmployeePolicyActivations> =
        businessOperation(operational = true) {
            sameEmployeePolicyActivationsNative().retained()
            employeePolicyActivations ?: LocalCompanyEmployeePolicyActivations(this, NativeLocalEmployeePolicyActivationAuthority(this))
                .also { employeePolicyActivations = it }
        }
    override suspend fun preparePolicy(requested: LocalEmployeePolicyActivationDefinition, original: OriginalNativeHistorySnapshot):
        LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> = businessOperation(operational = true, newIssuance = true) {
            sameEmployeePolicyActivationsNative().prepare(requested, original)
        }
    override suspend fun approvePolicy(action: LocalEmployeePolicyActivationAction, login: String, secret: CharArray):
        LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        try { return businessOperation(operational = true, newIssuance = true, secret = secret) { owned ->
            sameEmployeePolicyActivationsNative().approve(action, login, requireNotNull(owned))
        } } finally { secret.fill('\u0000') }
    }
    override suspend fun reviewPolicy(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        businessOperation(operational = true, newIssuance = true) { sameEmployeePolicyActivationsNative().review(id) }
    override suspend fun recoverPolicyApproval(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        businessOperation(operational = true, newIssuance = true) { sameEmployeePolicyActivationsNative().recoverApproval(id) }
    override suspend fun recoverPolicyConnection(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        businessOperation(operational = true) { sameEmployeePolicyActivationsNative().recoverConnection(id) }
    override suspend fun retainedPolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
        businessOperation(operational = true) { sameEmployeePolicyActivationsNative().retained() }
    override suspend fun beginPolicyDispatch(request: LocalProvisioningRequest): NativeLocalEmployeePolicyActivationDispatch = employeeOperation {
        sameEmployeePolicyActivationsNative().beginDispatch(request)
    }
    override suspend fun authorizePolicyEffect(dispatch: NativeLocalEmployeePolicyActivationDispatch,
        request: LocalProvisioningRequest): NativeLocalEmployeePolicyActivationPermit? = employeeOperation {
        sameEmployeePolicyActivationsNative().authorizeEffect(dispatch, request)
    }
    override suspend fun lookupPolicyReceipt(request: LocalProvisioningRequest): LocalEmployeePolicyActivationReceiptPermit? = employeeOperation {
        sameEmployeePolicyActivationsNative().lookupReceipt(request)
    }
    override fun policyEffectPermitCurrent(permit: NativeLocalEmployeePolicyActivationPermit): Boolean =
        employeePolicyActivationsNative?.effectPermitCurrent(permit) == true
    override fun policyOwnCommitCurrent(permit: NativeLocalEmployeePolicyActivationPermit): Boolean =
        employeePolicyActivationsNative?.ownCommitCurrent(permit) == true
    override fun policyReceiptPermitCurrent(permit: LocalEmployeePolicyActivationReceiptPermit): Boolean =
        employeePolicyActivationsNative?.receiptCurrent(permit) == true
    override suspend fun finishPolicyKnownNoEffect(dispatch: NativeLocalEmployeePolicyActivationDispatch): Boolean = employeeOperation {
        check(roomFrame == null); sameEmployeePolicyActivationsNative().finishKnownNoEffect(dispatch)
    }
    override suspend fun bindEmployeePolicyActivationFrame(native: SelfOwnedNativeRoomFrame,
        permit: NativeLocalEmployeePolicyActivationPermit): NativeEmployeePolicyActivationFrame = historyOperation {
        requireNotRetailCashierPreview()
        check(roomFrame === native && native.ownerIdentity === ownerToken && originalPeer?.isCurrent() == true)
        requireNotNull(roomDriver).requireAttached(native)
        sameEmployeePolicyActivationsNative().bindFrame(native, permit)
    }
    override suspend fun retainPolicyPreparedEffect(frame: NativeEmployeePolicyActivationFrame,
        intent: NativeHistoryOriginalIntentV2, evidence: LocalEmployeePolicyActivationEffectEvidence): Unit = historyOperation {
        check(roomFrame === frame.native && frame.native.ownerIdentity === ownerToken)
        requireNotNull(roomDriver).requireAttached(frame.native)
        sameEmployeePolicyActivationsNative().retainPreparedEffect(frame, intent, evidence)
    }

    // BEGIN isolated same-original device-pairing preparation participant V1.
    private fun sameDevicePairingsNative(): AndroidLocalCompanyDevicePairings {
        devicePairingsNative?.let { return it }
        return AndroidLocalCompanyDevicePairings(this, requireNotNull(environment), sameWorkflowCustodyNative(), work, requireNotNull(historyAnchor), companyIssuance).also { devicePairingsNative = it }
    }
    override suspend fun readOriginalDevicePairings(): LocalCompanyAuthorityResult<LocalCompanyDevicePairings> =
        businessOperation(operational = true) {
            sameDevicePairingsNative().retained()
            devicePairings ?: LocalCompanyDevicePairings(this).also { devicePairings = it }
        }
    override suspend fun readDeviceReadmissionOriginData(read: NativeDeviceAdmissionReadV1,
        deviceId: DomainId): LocalCompanyAuthorityResult<LocalDeviceReadmissionOriginV1> =
        businessOperation(operational = true) {
            requireDeviceAdmissionReadSettledNative(read)
            sameDeviceAdmissionsNative().readmissionOriginData(read, deviceId)
        }
    override suspend fun prepareDevicePairing(requested: LocalDevicePairingDefinition, original: OriginalNativeHistorySnapshot):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> = businessOperation(operational = true, newIssuance = true) {
            sameDevicePairingsNative().prepare(requested, original)
        }
    override suspend fun prepareDeviceReadmissionPairing(requested: LocalDevicePairingDefinition,
        source: NativeDeviceReadmissionHistoryReadV1, original: OriginalNativeHistorySnapshot):
        LocalCompanyAuthorityResult<LocalDevicePairingAction> = businessOperation(operational = true, newIssuance = true) {
            sameDevicePairingsNative().prepareReadmission(requested, source, original)
        }
    override suspend fun proveDevicePairingTarget(action: LocalDevicePairingAction, possession: LocalDevicePairingPossession,
        original: OriginalNativeHistorySnapshot): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        businessOperation(operational = true, newIssuance = true) { sameDevicePairingsNative().proveTarget(action, possession, original) }
    override suspend fun approveDevicePairing(action: LocalDevicePairingAction, login: String, secret: CharArray):
        LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        try { return businessOperation(operational = true, newIssuance = true, secret = secret) { owned ->
            sameDevicePairingsNative().approve(action, login, requireNotNull(owned))
        } } finally { secret.fill('\u0000') }
    }
    override suspend fun reviewDevicePairing(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        businessOperation(operational = true) { sameDevicePairingsNative().review(id) }
    override suspend fun recoverDevicePairingApproval(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
        businessOperation(operational = true) { sameDevicePairingsNative().recoverApproval(id) }
    override suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
        businessOperation(operational = true) { sameDevicePairingsNative().retained() }
    override suspend fun retireKnownUnsignedDevicePairing(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        businessOperation(operational = true, newIssuance = true) { sameDevicePairingsNative().retireKnownUnsigned(id) }
    override suspend fun recoverUnsignedDevicePairingRetirement(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        businessOperation(operational = true) { sameDevicePairingsNative().recoverUnsignedRetirement(id) }
    // END isolated same-original device-pairing preparation participant V1.

    private fun sameDeviceAdmissionsNative(): AndroidLocalCompanyDeviceAdmissions {
        deviceAdmissionsNative?.let { return it }
        return AndroidLocalCompanyDeviceAdmissions(this, requireNotNull(environment), sameWorkflowCustodyNative(), work, requireNotNull(historyAnchor), companyIssuance, sameDevicePairingsNative()).also { deviceAdmissionsNative = it }
    }
    internal fun requireOriginalDeviceAdmissionCensusNative(requested: LocalDevicePairingDefinition,
        original: OriginalNativeHistorySnapshot, dispatchAction: DomainId? = null) {
        check(original.ownerIdentity === ownerToken)
        if (requested.readmission != null)
            requireDeviceReadmissionDefinitionNative(requested, original, dispatchAction = dispatchAction)
        else if (requested.retainedAdmissions.any { it.revision.value != 0L || !it.admitted }) {
            // Revised current rows require the actual complete same-owner source, not
            // reconstruction from old initial admissions or a caller-supplied census.
            val source = deviceReadmissionHistoryRead ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            val actual = if (dispatchAction == null) requireDeviceReadmissionHistorySettledNative(source)
                else requireDeviceReadmissionDispatchSourceNative(source, original, dispatchAction, requested)
            checkNotNull(historyAnchor).requireSameOriginalCut(original)
            if (actual.recordDigest != original.recordDigest || actual.lifetimeId != original.lifetimeId ||
                requested.sdkIdentity == null || requested.masterSdkOriginal == null)
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            if (dispatchAction == null) sameDeviceAdmissionsNative().requireInitialAdmissionSourceState(source, null, requested)
            val master = checkNotNull(original.record.definition).definition.masterAdmission
            if (!initialDeviceAdmissionCensusDataMatches(master, requested.admission,
                    requested.retainedAdmissions, source.admissionRead.admissions))
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        } else sameDeviceAdmissionsNative().requireGenuineCensus(requested, original, dispatchAction)
    }

    internal fun requireDeviceReadmissionDefinitionNative(requested: LocalDevicePairingDefinition,
        original: OriginalNativeHistorySnapshot, suppliedSource: NativeDeviceReadmissionHistoryReadV1? = null,
        dispatchAction: DomainId? = null) {
        check(original.ownerIdentity === ownerToken)
        val input = requested.readmission ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val source = deviceReadmissionHistoryRead ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        if (suppliedSource != null && suppliedSource !== source) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val actual = if (dispatchAction == null) requireDeviceReadmissionHistorySettledNative(source)
            else requireDeviceReadmissionDispatchSourceNative(source, original, dispatchAction)
        checkNotNull(historyAnchor).requireSameOriginalCut(original)
        if (actual.recordDigest != original.recordDigest || actual.lifetimeId != original.lifetimeId)
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val old = sameDeviceAdmissionsNative().readmissionOriginData(source.admissionRead, input.retiredAdmission.deviceId, dispatchAction)
        val before = source.admissionRead.admissions.singleOrNull { it.deviceId == input.retiredAdmission.deviceId }
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val expected = try { LocalDevicePairingDefinition.captureReadmission(LocalDeviceReadmissionDefinitionV1.capture(
            requested.request.requestId, input.mode, old, before, input.sdkIdentity, source.admissionRead.admissions)) }
        catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT) }
        val a = expected.copyWireBytes(); val b = requested.copyWireBytes()
        try { if (!a.contentEquals(b)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT) }
        finally { a.fill(0); b.fill(0) }
    }
    override suspend fun beginDeviceAdmission(id: DomainId): NativeLocalDeviceAdmissionDispatch = employeeOperation {
        sameDeviceAdmissionsNative().beginDispatch(id)
    }
    override suspend fun authorizeDeviceAdmission(dispatch: NativeLocalDeviceAdmissionDispatch,
        request: LocalProvisioningRequest): NativeLocalDeviceAdmissionPermit? = employeeOperation {
        sameDeviceAdmissionsNative().authorizeEffect(dispatch, request)
    }
    override suspend fun finishUnusedDeviceAdmission(dispatch: NativeLocalDeviceAdmissionDispatch): Boolean = employeeOperation {
        check(roomFrame == null); sameDeviceAdmissionsNative().finishKnownNoEffect(dispatch)
    }
    override suspend fun lookupOriginalDeviceAdmission(id: DomainId): LocalDeviceAdmissionReceiptPermit? = employeeOperation {
        sameDeviceAdmissionsNative().lookupReceipt(id)
    }
    override suspend fun readRetainedDeviceAdmissionReceipts():
        LocalCompanyAuthorityResult<List<Pair<LocalDevicePairingReference, LocalDeviceAdmissionReceiptPermit?>>> =
        businessOperation(operational = true) {
            sameDeviceAdmissionsNative().readRetainedReceipts()
        }
    override fun deviceAdmissionPermitCurrent(permit: NativeLocalDeviceAdmissionPermit): Boolean =
        deviceAdmissionsNative?.effectPermitCurrent(permit) == true
    override fun deviceAdmissionOwnCommitCurrent(permit: NativeLocalDeviceAdmissionPermit): Boolean =
        deviceAdmissionsNative?.ownCommitCurrent(permit) == true
    override fun deviceAdmissionReceiptCurrent(permit: LocalDeviceAdmissionReceiptPermit): Boolean =
        deviceAdmissionsNative?.receiptCurrent(permit) == true
    override suspend fun bindDeviceAdmissionFrame(native: SelfOwnedNativeRoomFrame,
        permit: NativeLocalDeviceAdmissionPermit): NativeDeviceAdmissionFrame = historyOperation {
        requireNotRetailCashierPreview()
        check(roomFrame === native && native.ownerIdentity === ownerToken && originalPeer?.isCurrent() == true)
        requireNotNull(roomDriver).requireAttached(native)
        sameDeviceAdmissionsNative().bindFrame(native, permit)
    }
    override suspend fun retainDeviceAdmissionEffect(frame: NativeDeviceAdmissionFrame,
        intent: NativeHistoryOriginalIntentV2, evidence: NativeDeviceAdmissionEffectProof): Unit = historyOperation {
        check(roomFrame === frame.native && frame.native.ownerIdentity === ownerToken)
        requireNotNull(roomDriver).requireAttached(frame.native)
        sameDeviceAdmissionsNative().retainPreparedEffect(frame, intent, evidence)
    }

    /** Existing authenticated issuer ledger only; never inside a borrowed Room frame. */
    private fun readPurchasingPolicyLedgerNative(): Pair<NativePurchasingPolicyTrust, List<LocalPurchasingPublicationReference>> = try {
        if (roomFrame != null) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        // Android V1 reads its unchanged company registry; Windows/macOS read the V2 container. Either
        // authenticated read verified exact canonical originals, enrollment/delegation, the predecessor
        // sequence and BOTH actual P-256 signatures of every retained policy before this point.
        val desktop = sameDesktopCompanyPoliciesNative()
        val scope: BranchScope?; val fingerprint: String; val policies: List<LocalCompanyPolicyRecordV1>
        val continuity: () -> Unit
        if (desktop != null) {
            val state = desktop.readStateOrNull() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            requireOriginalIssuerRootNative(state.original.root)
            scope = state.original.allocations.singleOrNull { it.body.serial == 1L }?.body?.coordinates?.scope
            fingerprint = desktop.rootFingerprint(); policies = state.policies
            continuity = { requireNotNull(provisionerCandidate).assertContinuity() }
        } else {
            val keys = sameCompanyKeysNative()
            val registry = requireNotNull(provisionerCandidate).legacyCompanyRegistry()
            val state = registry.readCompanyState(keys) ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            requireOriginalIssuerRootNative(state.original.root)
            scope = state.original.allocations.singleOrNull()?.body?.coordinates?.scope
            fingerprint = AndroidP256Primitives.rootFingerprint(keys.rootBody()); policies = state.policies
            continuity = { registry.assertContinuity() }
        }
        if (scope == null) localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
        val candidate = purchasingPolicyTrust.get() ?: NativePurchasingPolicyTrust(scope, fingerprint).also {
            check(purchasingPolicyTrust.compareAndSet(null, it))
        }
        check(candidate.scope == scope && candidate.rootFingerprint == fingerprint)
        if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        val completed = LocalCompanyPolicyPublicationCore.verifiedIssued(policies)
        val references = policies.map { LocalCompanyPolicyPublicationCore.ledgerReference(it) }
        continuity()
        if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        candidate.retainVerified(completed)
        candidate to references
    } catch (failure: Throwable) {
        // A failed/unknown ledger refresh cannot leave cached positive trust usable.
        purchasingPolicyTrust.get()?.retireNoIo()
        throw failure
    }

    /** Outside-slot failures deny the native owner first; caller cancellation revokes nothing. */
    private suspend fun <T> purchasingPolicyOperation(operational: Boolean, newIssuance: Boolean = false,
        secret: CharArray? = null, body: (CharArray?) -> T): LocalCompanyAuthorityResult<T> = try {
        businessOperation(operational, newIssuance, secret, body = body).also { outcome ->
            if (outcome is LocalCompanyAuthorityResult.Unavailable) when (outcome.nativeReason) {
                SelfOwnedInstallationFailureV1.INVALID_APPLICATION, SelfOwnedInstallationFailureV1.USER_LOCKED,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                SelfOwnedInstallationFailureV1.NATIVE_RETIRED, SelfOwnedInstallationFailureV1.UNAVAILABLE ->
                    denyDataUse()
                else -> Unit
            }
        }
    } catch (failure: CancellationException) {
        throw failure
    } catch (failure: Throwable) {
        denyDataUse()
        throw failure
    }

    override suspend fun readOriginalPurchasingPolicies(): LocalCompanyAuthorityResult<LocalCompanyPurchasingPolicies> =
        purchasingPolicyOperation(operational = false) {
            val trust = readPurchasingPolicyLedgerNative().first
            purchasingPolicies ?: LocalCompanyPurchasingPolicies(this, trust).also { purchasingPolicies = it }
        }

    override suspend fun preparePurchasingPolicy(proposal: LocalCompanyPolicyProposal): LocalCompanyAuthorityResult<LocalCompanyPolicyAction> =
        purchasingPolicyOperation(operational = true, newIssuance = true) {
            sameDesktopCompanyPoliciesNative()?.preparePolicyPublication(proposal)
                ?: sameCompanyInstallationNative().preparePolicyPublication(proposal)
        }

    override suspend fun approvePurchasingPolicy(action: LocalCompanyPolicyAction, login: String, secret: CharArray):
        LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> {
        try {
            return purchasingPolicyOperation(operational = true, newIssuance = true, secret = secret) { owned ->
                val secretOwned = requireNotNull(owned)
                val desktop = sameDesktopCompanyPoliciesNative()
                (desktop?.approvePolicyPublication(action, login, secretOwned)
                    ?: sameCompanyInstallationNative().approvePolicyPublication(action, login, secretOwned)).also {
                    readPurchasingPolicyLedgerNative()
                }
            }
        } finally { secret.fill('\u0000') }
    }

    override suspend fun recoverPurchasingPolicy(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> =
        purchasingPolicyOperation(operational = true) {
            (sameDesktopCompanyPoliciesNative()?.recoverPolicyPublication(originalActionId)
                ?: sameCompanyInstallationNative().recoverPolicyPublication(originalActionId)).also { readPurchasingPolicyLedgerNative() }
        }

    override suspend fun retainedPurchasingPolicies(): LocalCompanyAuthorityResult<List<LocalPurchasingPublicationReference>> =
        purchasingPolicyOperation(operational = true) { readPurchasingPolicyLedgerNative().second }

    override suspend fun readOriginalBusinessPublications(): LocalCompanyAuthorityResult<LocalCompanyBusinessPublications> =
        businessOperation(operational = false) {
            val trust = sameBusinessPublicationsNative().readTrust()
            businessPublications ?: LocalCompanyBusinessPublications(this, trust).also { businessPublications = it }
        }

    override suspend fun prepare(proposal: CompanyBusinessPublicationProposal): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        businessOperation(operational = true, newIssuance = true) {
            if (proposal.kind.isOriginalSerialKindV1()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
            sameBusinessPublicationsNative().prepare(proposal)
        }

    override suspend fun approve(action: CompanyBusinessPublicationAction, headLogin: String, headSecret: CharArray):
        LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> {
        try {
            return businessOperation(operational = true, newIssuance = true, secret = headSecret,
                tracePublicationDelivery = true) { owned ->
                sameBusinessPublicationsNative().approve(action, headLogin, requireNotNull(owned))
            }
        } finally { headSecret.fill('\u0000') }
    }

    override suspend fun recover(originalActionId: DomainId): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> =
        businessOperation(operational = true) {
            val native = sameBusinessPublicationsNative()
            native.requireNonSerialFacadeAction(originalActionId)
            native.recover(originalActionId)
        }

    override suspend fun review(originalActionId: DomainId): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        businessOperation(operational = true) {
            val native = sameBusinessPublicationsNative()
            native.requireNonSerialFacadeAction(originalActionId)
            native.review(originalActionId)
        }

    override suspend fun retained(): LocalCompanyAuthorityResult<List<CompanyBusinessPublicationReference>> =
        businessOperation(operational = true) {
            sameBusinessPublicationsNative().retained().filterNot { it.kind.isOriginalSerialKindV1() }
        }

    override suspend fun publishCatalogBatch(
        proposal: CompanyCatalogBatchProposal,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<CompanyCatalogBatchOutput> {
        try {
            return businessOperation(operational = true, newIssuance = true, secret = headSecret,
                tracePublicationDelivery = true) { owned ->
                sameBusinessPublicationsNative().publishCatalogBatch(proposal, headLogin, requireNotNull(owned))
            }
        } finally {
            headSecret.fill('\u0000')
        }
    }

    override suspend fun originalSerialRegistrationAllocation(): LocalCompanyAuthorityResult<NativeLocalSerialRegistrationAllocation> =
        businessOperation(operational = true) { sameBusinessPublicationsNative().originalSerialRegistrationAllocation() }

    override suspend fun prepareOriginalSerialAuthority(): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
            SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)

    override suspend fun planOriginalSerialAuthority(): LocalCompanyAuthorityResult<CompanyBusinessPublicationProposal> =
        businessOperation(operational = true, newIssuance = true) {
            val record = requireNotNull(historyAnchor).snapshotOriginal().record
            val originId = NativeSerialPrivatePublicationRequestCodecV1.originRequestId(record.allocation.coordinates.scope,
                record.allocation.digest, CompanyBusinessPublicationKind.SERIAL_AUTHORITY_V1, null)
            if (record.protectedFinalDecisions.any { it.declaration.originalRequestId == originId })
                selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            sameBusinessPublicationsNative().planOriginalSerialAuthority()
        }

    override suspend fun prepareOriginalPrivateSerialPublication(settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1, origin: NativeSerialPrivateRequestCapsuleV1):
        LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> = serialPrivateOperation<CompanyBusinessPublicationAction>(settled, access, origin,
            setOf(NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE, NativeSerialPrivatePublicationOperationV1.PREPARE),
            newIssuance = true, validateOutput = { native, proposal, request, result ->
                requireSerialPrivateReturnedAction(native, proposal, request, result.originalActionId)
            }, discardOutput = { it.proposal.discardUndeliveredNativeContent() }) { native, proposal, _ ->
            native.preparePrivateSerialPublication(proposal)
        }

    override suspend fun reviewOriginalPrivateSerialPublication(settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1, origin: NativeSerialPrivateRequestCapsuleV1):
        LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> = serialPrivateOperation<CompanyBusinessPublicationAction>(settled, access, origin,
            setOf(NativeSerialPrivatePublicationOperationV1.REVIEW), newIssuance = true,
            validateOutput = { native, proposal, request, result ->
                requireSerialPrivateReturnedAction(native, proposal, request, result.originalActionId)
            }, discardOutput = { it.proposal.discardUndeliveredNativeContent() }) { native, proposal, request ->
            native.reviewPrivateSerialPublication(requireNotNull(request.originalActionId), proposal)
        }

    override suspend fun recoverOriginalPrivateSerialPublication(settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1, origin: NativeSerialPrivateRequestCapsuleV1):
        LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> = serialPrivateOperation<CompanyBusinessPublicationOutput>(settled, access, origin,
            setOf(NativeSerialPrivatePublicationOperationV1.RECOVER), newIssuance = false,
            validateOutput = { native, proposal, request, result ->
                requireSerialPrivateReturnedAction(native, proposal, request, result.originalActionId)
            }, discardOutput = { it.proposal.discardUndeliveredNativeContent() }) { native, proposal, request ->
            native.recoverPrivateSerialPublication(requireNotNull(request.originalActionId), proposal)
        }

    override suspend fun statusOriginalPrivateSerialPublication(settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1, origin: NativeSerialPrivateRequestCapsuleV1):
        LocalCompanyAuthorityResult<CompanyBusinessPublicationReference?> = serialPrivateOperation<CompanyBusinessPublicationReference?>(settled, access, origin,
            setOf(NativeSerialPrivatePublicationOperationV1.STATUS), newIssuance = false,
            validateOutput = { native, proposal, _, result ->
                serialPrivateRequire(native.statusPrivateSerialPublication(proposal) == result)
            }, discardOutput = {}) { native, proposal, _ -> native.statusPrivateSerialPublication(proposal) }

    private fun requireSerialPrivateReturnedAction(native: LocalCompanyBusinessPublicationCore,
        proposal: CompanyBusinessPublicationProposal, request: NativeSerialPrivatePublicationRequestV1, actionId: DomainId) {
        native.requirePrivateSerialPublication(actionId, proposal)
        request.originalActionId?.let { serialPrivateRequire(actionId == it) }
    }

    /**
     * Closed source-authored native tasks under the same original custody. Capsule bytes
     * are authenticated only by reconstructing the intents of actual retained decisions.
     * Current access must be the exact settled tip; origin is immutable historical evidence.
     */
    private suspend fun <T> serialPrivateOperation(settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1, origin: NativeSerialPrivateRequestCapsuleV1,
        operations: Set<NativeSerialPrivatePublicationOperationV1>, newIssuance: Boolean,
        validateOutput: (LocalCompanyBusinessPublicationCore, CompanyBusinessPublicationProposal, NativeSerialPrivatePublicationRequestV1, T) -> Unit,
        discardOutput: (T) -> Unit,
        body: (LocalCompanyBusinessPublicationCore, CompanyBusinessPublicationProposal, NativeSerialPrivatePublicationRequestV1) -> T):
        LocalCompanyAuthorityResult<T> {
        if (synchronized(contextGate) { contextPhase != ContextPhase.TRANSFERRED || dataUseDeniedNoIo() })
            return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        val outcome = work.run {
            val accessInputs = access.copyNativeInputs()
            val originInputs = try { origin.copyNativeInputs() }
            catch (failure: Throwable) { accessInputs.clear(); throw failure }
            object : AndroidOwnedTask<LocalCompanyAuthorityResult<T>> {
                override fun execute(): LocalCompanyAuthorityResult<T> {
                    requireNotNull(environment).requireExistingOriginalObservation(); requireDataNative()
                    serialPrivateRequire(historyClaimed.get() && originalPeer?.isCurrent() == true && roomDriver != null && roomFrame == null)
                    val actual = requireNotNull(historyAnchor).requireSameOriginalCut(settled)
                    val record = actual.record
                    serialPrivateRequire(record.nativeDatabase != null && record.parent != null && record.pending == null &&
                        record.issuerAcknowledgement != null)
                    val requests = decodeSerialPrivateRequests(accessInputs, originInputs)
                    var proposal: CompanyBusinessPublicationProposal? = null
                    try {
                        serialPrivateRequire(requests.access.operation in operations)
                        requireSerialPrivateRequestPair(record, requests, accessInputs, originInputs)
                        val accessDecision = requireSerialPrivateDecision(record, requests.access, accessInputs)
                        val originalDecision = requireSerialPrivateDecision(record, requests.origin, originInputs)
                        serialPrivateRequire(accessDecision.child == record.parent &&
                            accessDecision.declaration.actorId == originalDecision.declaration.actorId)
                        requireSerialPrivateAccessNow(accessDecision.declaration, accessDecision.observed)
                        if (newIssuance && !newCeremoniesAllowedNoIo())
                            selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
                        val native = sameBusinessPublicationsNative()
                        val originalProposal = requests.origin.originalProposal(); proposal = originalProposal
                        val result = try {
                            native.withVerifiedIssuerHistory(actual) { body(native, originalProposal, requests.access) }
                        }
                        catch (refusal: LocalCompanyAuthorityRefusal) { return LocalCompanyAuthorityResult.Unavailable(refusal.reason) }
                        try {
                            // A revoked/expired delivery never exports the retained review or
                            // result. The native record remains available to a later valid access.
                            requireDataNative()
                            val afterCut = requireNotNull(historyAnchor).requireSameOriginalCut(actual)
                            val after = afterCut.record
                            val finalAccess = requireSerialPrivateDecision(after, requests.access, accessInputs)
                            val finalOriginal = requireSerialPrivateDecision(after, requests.origin, originInputs)
                            serialPrivateRequire(after.pending == null && finalAccess.child == after.parent &&
                                finalAccess == accessDecision && finalOriginal == originalDecision &&
                                finalAccess.declaration.actorId == finalOriginal.declaration.actorId)
                            native.withVerifiedIssuerHistory(afterCut) {
                                validateOutput(native, originalProposal, requests.access, result)
                            }
                            requireDataNative()
                            requireSerialPrivateAccessNow(finalAccess.declaration, finalAccess.observed)
                            return LocalCompanyAuthorityResult.Value(result)
                        } catch (failure: Throwable) { discardOutput(result); throw failure }
                    } catch (_: IllegalArgumentException) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
                    } finally { proposal?.discardUndeliveredNativeContent(); requests.clear() }
                }
                override fun discard(value: LocalCompanyAuthorityResult<T>) {
                    if (value is LocalCompanyAuthorityResult.Value) discardOutput(value.value)
                }
                override fun clearInputs() { accessInputs.clear(); originInputs.clear() }
            }
        }
        return when (outcome) {
            is AndroidOwnedResult.Value -> outcome.value
            is AndroidOwnedResult.Unavailable -> LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, outcome.reason)
        }
    }

    override suspend fun readOriginalSerialAuthority(): LocalCompanyAuthorityResult<NativeOriginalLocalSerialAuthority> =
        businessOperation(operational = true) { sameBusinessPublicationsNative().readOriginalSerialAuthority() }

    override suspend fun readOriginalSerialCustodyControl(): LocalCompanyAuthorityResult<OriginalLocalSerialCustodyControlV1> =
        serialCustodyOperation {
            // Authenticate the mandatory reservation and actual original P2 origin,
            // without requiring or minting business trust from a pending companion.
            sameBusinessPublicationsNative().readOriginalSerialCustody()
            serialCustodyControl ?: OriginalLocalSerialCustodyControlV1(this).also { serialCustodyControl = it }
        }

    override suspend fun readOriginalSerialCustody(): LocalCompanyAuthorityResult<OriginalLocalSerialCustodyReferenceV1> =
        serialCustodyOperation { sameBusinessPublicationsNative().readOriginalSerialCustody() }

    override suspend fun recoverOriginalSerialCustody(originalActionId: DomainId): LocalCompanyAuthorityResult<OriginalLocalSerialCustodyReferenceV1> =
        serialCustodyOperation { sameBusinessPublicationsNative().recoverOriginalSerialCustody(originalActionId) }

    /** Lookup-only source recovery may precede Room qualification, never run in its frame. */
    private suspend fun <T> serialCustodyOperation(body: () -> T): LocalCompanyAuthorityResult<T> =
        businessOperation(operational = false) {
            if (!historyClaimed.get() || historyAnchor == null || roomFrame != null) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
            }
            body()
        }

    /** Shared native exclusion/watchdog, never IO inside a business transaction or a second key owner. */
    private suspend fun <T> businessOperation(operational: Boolean, newIssuance: Boolean = false,
        secret: CharArray? = null, tracePublicationDelivery: Boolean = false,
        body: (CharArray?) -> T): LocalCompanyAuthorityResult<T> {
        val contextAction = synchronized(contextGate) {
            when {
                contextPhase == ContextPhase.CLOSED || dataUseDeniedNoIo() -> return LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                contextPhase == ContextPhase.TRANSFERRED -> false
                !operational && contextPhase == ContextPhase.OPEN -> { contextPhase = ContextPhase.ACTION; true }
                else -> return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.BUSY)
            }
        }
        try {
            return when (val outcome = work.run {
                val owned = secret?.let {
                    if (!selfOwnedPasswordInput(it)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
                    it.copyOf().also { _ -> it.fill('\u0000') }
                }
                object : AndroidOwnedTask<LocalCompanyAuthorityResult<T>> {
                    override val traceCompletion: Boolean = tracePublicationDelivery
                    override fun execute(): LocalCompanyAuthorityResult<T> {
                        requireNotNull(environment).requireExistingOriginalObservation(); requireDataNative()
                        if (operational) {
                            requireNotRetailCashierPreview()
                            val record = requireNotNull(historyAnchor).snapshotOriginal().record
                            if (!historyClaimed.get() || originalPeer?.isCurrent() != true || roomDriver == null || roomFrame != null ||
                                record.nativeDatabase == null || record.parent == null || record.pending != null || record.issuerAcknowledgement == null) {
                                selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                            }
                        }
                        if (newIssuance && !newCeremoniesAllowedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
                        val result = try { LocalCompanyAuthorityResult.Value(body(owned)) }
                        catch (refusal: LocalCompanyAuthorityRefusal) { LocalCompanyAuthorityResult.Unavailable(refusal.reason) }
                        if (tracePublicationDelivery) {
                            try { work.platform.info("Native publication delivery: final-custody-entered") }
                            catch (_: Throwable) { /* Diagnostic only. */ }
                        }
                        return try {
                            requireDataNative(trace = tracePublicationDelivery)
                            if (tracePublicationDelivery) {
                                try { work.platform.info("Native publication delivery: final-custody-returned") }
                                catch (_: Throwable) { /* Diagnostic only. */ }
                            }
                            result
                        } catch (failure: Throwable) { discard(result); throw failure }
                    }
                    override fun discard(value: LocalCompanyAuthorityResult<T>) {
                        if (value is LocalCompanyAuthorityResult.Value) {
                            val output = value.value as? CompanyBusinessPublicationOutput ?: return
                            if (output.proposal.kind.isOriginalSerialKindV1()) output.discardUndeliveredSerialContent()
                        }
                    }
                    override fun clearInputs() { owned?.fill('\u0000') }
                }
            }) {
                is AndroidOwnedResult.Value -> outcome.value
                is AndroidOwnedResult.Unavailable -> LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, outcome.reason)
            }
        } finally { if (contextAction) finishContextAction() }
    }
    override suspend fun readOriginalInstallationHumanReference(): LocalInstallationHumanReferenceV2 = historyOperation {
        sameOriginalInstallationIssuerNative().readOriginalInstallationHumanReference()
    }
    override suspend fun readOriginalCompanyAuthority(): LocalCompanyAuthorityView = historyOperation {
        sameOriginalInstallationIssuerNative().inspectCompanyAuthority()
    }
    override suspend fun prepareOriginalInstallation(snapshot: LocalBranchInstallationSnapshotV2): LocalCompanyInstallationAction = historyOperation {
        check(roomDriver == null && roomFrame == null)
        val proposal = requireNotNull(historyAnchor).retainOriginalProposal(snapshot)
        sameOriginalInstallationIssuerNative().prepareOriginalInstallationDefinition(proposal)
    }
    override suspend fun approveOriginalInstallation(action: LocalCompanyInstallationAction, headLogin: String,
        headSecret: CharArray): OriginalInstallationAttempt {
        try {
            return when (requireNotNull(environment).originalFormat()) {
                SelfOwnedOriginalFormat.V1 -> approveAndroidOriginalInstallation(action, headLogin, headSecret)
                SelfOwnedOriginalFormat.V2 -> approveDesktopOriginalInstallation(action, headLogin, headSecret)
            }
        } finally { headSecret.fill('\u0000') }
    }

    private suspend fun approveDesktopOriginalInstallation(action: LocalCompanyInstallationAction,
        headLogin: String, headSecret: CharArray): OriginalInstallationAttempt {
        if (!selfOwnedPasswordInput(headSecret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        val reserved = historyOperation(dispose = { it?.discard() }) {
            sameDesktopCompanyInstallationNative().reserveOriginalInstallationHead(action, headLogin)
        }
        try {
            val prepared = reserved?.let {
                historyOperation(dispose = { proof -> proof.discard() }) {
                    val owned = headSecret.copyOf()
                    headSecret.fill('\u0000')
                    try { sameDesktopCompanyInstallationNative().deriveOriginalInstallationHead(it, owned) }
                    finally { owned.fill('\u0000') }
                }
            }
            val attempt = try {
                historyOperation {
                    sameDesktopCompanyInstallationNative().retainPreparedOriginalInstallationIssuer(action, prepared)
                }
            } finally { prepared?.discard() }
            // The issuer proof is already durable in the V2 company container. Resume the same
            // exact attempt by authenticating and joining it to target history under its own
            // watchdog, then sign through the live native anchor before delivering the result.
            return historyOperation {
                sameDesktopCompanyInstallationNative().joinCurrentRetainedInstallationApproval(attempt)
                requireNotNull(historyAnchor).signAndRetainOriginalTarget(attempt)
                try { work.platform.info("Original installation approval phase: target-retained") }
                catch (_: Throwable) { /* Preserve the actual result if diagnostics fail. */ }
                attempt
            }
        } finally { reserved?.discard() }
    }

    private suspend fun approveAndroidOriginalInstallation(action: LocalCompanyInstallationAction,
        headLogin: String, headSecret: CharArray): OriginalInstallationAttempt {
        if (!selfOwnedPasswordInput(headSecret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        val reserved = historyOperation(dispose = { it?.discard() }) {
            sameCompanyInstallationNative().reserveOriginalInstallationHead(action, headLogin)
        }
        try {
            val prepared = reserved?.let {
                historyOperation(dispose = { proof -> proof.discard() }) {
                    val owned = headSecret.copyOf()
                    headSecret.fill('\u0000')
                    try { sameCompanyInstallationNative().deriveOriginalInstallationHead(it, owned) }
                    finally { owned.fill('\u0000') }
                }
            }
            val attempt = try {
                historyOperation {
                    sameCompanyInstallationNative().retainPreparedOriginalInstallationIssuer(action, prepared)
                }
            } finally { prepared?.discard() }
            // The issuer proof is already durable. Resume the same exact attempt by
            // authenticating and joining it to target history under its own watchdog,
            // then sign through the live native anchor before delivering the result.
            return historyOperation {
                sameCompanyInstallationNative().joinCurrentRetainedInstallationApproval(attempt)
                requireNotNull(historyAnchor).signAndRetainOriginalTarget(attempt)
                try { work.platform.info("Original installation approval phase: target-retained") }
                catch (_: Throwable) { /* Preserve the actual result if diagnostics fail. */ }
                attempt
            }
        } finally { reserved?.discard() }
    }

    override suspend fun armOriginalInstallation(attempt: OriginalInstallationAttempt): Unit = historyOperation {
        check(roomDriver == null && roomFrame == null)
        requireCurrentOriginalInstallationIssuer(attempt)
        requireNotNull(historyAnchor).armOriginalSql(attempt)
    }
    override suspend fun observeOriginalInstallationCommit(attempt: OriginalInstallationAttempt): LocalInstallationCommitFactsV2 = historyOperation {
        val frame=checkNotNull(roomFrame)
        check(frame.nativeBegan && frame.nativeDisposition==SelfOwnedNativeSqlDisposition.UNKNOWN && !frame.finalized)
        val anchor=requireNotNull(historyAnchor)
        requireCurrentOriginalInstallationIssuer(attempt)
        check(anchor.readOriginalInstallationAttempt(attempt)===attempt)
        val cut=anchor.snapshotOriginal(); val facts=attempt.facts; val sample=historyClockSampleNative()
        // Keep distinct static failure locations for native diagnostics. No observed identity,
        // anchor, clock value or attempt fact is logged; every original condition remains.
        check(cut.record.attempt?.phase==NativeHistoryAttemptPhaseV2.DATABASE_BOUND)
        check(cut.record.parent==null)
        check(cut.record.pending==null)
        check(sample.issuerContextId==facts.issuerContextId)
        check(sample.moment.bootId==facts.monotonicBootId)
        check(sample.moment.elapsedMillis>=facts.observedElapsedMillis)
        check(sample.moment.elapsedMillis<facts.deadlineElapsedMillis)
        val wall=System.currentTimeMillis(); check(wall>=0)
        LocalInstallationCommitFactsV2(sample.issuerContextId,facts.nativeCustodyLifetimeId,sample.moment.bootId,
            sample.moment.elapsedMillis,wall,cut.recordDigest)
    }
    private fun requireCurrentOriginalInstallationIssuer(attempt: OriginalInstallationAttempt) {
        when (requireNotNull(environment).originalFormat()) {
            SelfOwnedOriginalFormat.V1 -> sameCompanyInstallationNative().requireCurrentRetainedInstallationApproval(attempt)
            SelfOwnedOriginalFormat.V2 -> if (isAdditionalBranchInstallation()) {
                requireAdditionalBranchOriginVerified()
            } else {
                sameDesktopCompanyInstallationNative().requireCurrentRetainedInstallationApproval(attempt)
            }
        }
    }

    override fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot): Unit =
        admitOriginalRoomAfterClosedRead(afterClose, null)

    override fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData?) {
        synchronized(historyDeliveryGate) {
            work.requireActive()
            check(!dataUseDeniedNoIo() && historyDelivery===afterClose && afterClose.ownerIdentity===ownerToken &&
                checkpointHistoryDelivery==null && admittedRoomRead==null && admittedCheckpointRoomRead==null &&
                roomDriver==null && historyStorage==null && historyPager==null && afterClose.record.pending==null &&
                afterClose.record.parent!=null && afterClose.record.issuerAcknowledgement!=null)
            check(historyReceiptMembershipDelivery === data)
            val receiptData = if (data != null) checkNotNull(receiptMembershipData).also { candidate ->
                check(receiptMembershipDataHandle === data && data.controller === candidate)
                candidate.requirePreparedForDeliveryNoIo()
            } else null
            val employees=historyEmployeeDelivery
            // The concrete startup called this only after its complete semantic scan has no
            // holds. Native additionally consumes the very same actual seed-read/close token.
            if (employees != null) requireNotNull(employeeEnrollmentsNative).admitOriginalHistory(employees,afterClose)
            else check(employeeEnrollmentsNative == null) // Proved legacy original-only bootstrap.
            val policies=historyPolicyDelivery
            if (policies != null) requireNotNull(employeePolicyActivationsNative).admitOriginalHistory(policies,afterClose)
            else check(employeePolicyActivationsNative == null)
            historyBusinessPublicationDelivery?.requireActualTraversal()
            val admissions=historyDeviceAdmissionDelivery
            if (admissions != null) requireNotNull(deviceAdmissionsNative).admitOriginalHistory(admissions,afterClose)
            else check(deviceAdmissionsNative == null)
            receiptData?.activatePreparedNoIo()
            historyDelivery=null; historyEmployeeDelivery=null; historyPolicyDelivery=null; admittedRoomRead=afterClose
            historyBusinessPublicationDelivery=null
            historyDeviceAdmissionDelivery=null
            historyReceiptMembershipDelivery=null
        }
    }

    override fun admitOriginalRoomAfterSettledCheckpointRead(delivery: SelfOwnedNativeCheckpointReadDelivery): Unit =
        admitSettledCheckpointRoomRead(delivery, retailCashierPreview = false, operational = false)
    // Separately named HELD lane: same exact consumed delivery and all-ledger admission, plus
    // the original's RUN role intent. The resulting one-shot driver is cashier-preview custody.
    override fun admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = admitSettledCheckpointRoomRead(delivery, retailCashierPreview = true, operational = false)
    override fun admitOriginalRoomAfterSettledCheckpointReadForOperational(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = admitSettledCheckpointRoomRead(delivery, retailCashierPreview = false, operational = true)
    private fun admitSettledCheckpointRoomRead(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
        retailCashierPreview: Boolean,
        operational: Boolean,
    ) {
        check(!(retailCashierPreview && operational))
        synchronized(historyDeliveryGate) {
            work.requireActive()
            val afterClose = delivery.original
            val record = afterClose.record
            check(!dataUseDeniedNoIo() && checkpointHistoryDelivery === delivery && !delivery.consumed &&
                delivery.ownerIdentity === ownerToken && afterClose.ownerIdentity === ownerToken &&
                historyDelivery == null && admittedRoomRead == null && admittedCheckpointRoomRead == null &&
                roomDriver == null && roomFrame == null && historyStorage == null && historyClose == null &&
                checkpointHistoryClose == null && historyPager == null && receiptMembershipData == null &&
                record.nativeDatabase != null && record.pending == null && record.parent != null &&
                record.firstChild != null && record.receipt != null && record.issuerAcknowledgement != null &&
                record.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
                record.retiredAttempts.all { it.issuerRetirementDigest != null })
            if (retailCashierPreview || operational) check(record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN)
            val employees = delivery.employeeSelection
            if (employees != null) requireNotNull(employeeEnrollmentsNative).admitOriginalHistory(employees, afterClose)
            else check(employeeEnrollmentsNative == null)
            val policies = delivery.policySelection
            if (policies != null) requireNotNull(employeePolicyActivationsNative).admitOriginalHistory(policies, afterClose)
            else check(employeePolicyActivationsNative == null)
            delivery.businessPublicationSelection?.requireActualTraversal()
            val admissions = delivery.deviceAdmissionSelection
            if (admissions != null) requireNotNull(deviceAdmissionsNative).admitOriginalHistory(admissions, afterClose)
            else check(deviceAdmissionsNative == null)
            delivery.consumed = true
            delivery.retailCashierPreview = retailCashierPreview
            delivery.operational = operational
            checkpointHistoryDelivery = null
            admittedCheckpointRoomRead = delivery
        }
    }
    override suspend fun originalLocalPeer(): LocalAuthenticatedPeer = historyOperation {
        originalPeer?.let { check(it.isCurrent()); return@historyOperation it }
        val record=requireNotNull(historyAnchor).snapshotOriginal().record
        val admission=checkNotNull(record.definition).definition.masterAdmission
        val c=record.allocation.coordinates
        val keyId=c.targetSigningKeyId.value
        val fingerprint=materialAtOpen.targetSigningFingerprint
        check(admission.deviceId==c.deviceId && admission.scope==c.scope && admission.admitted &&
            (admission.publicKeyIdentifier==null || admission.publicKeyIdentifier==keyId) &&
            (admission.publicFingerprint==null || admission.publicFingerprint==fingerprint))
        LocalAuthenticatedPeer(AndroidP256Primitives.newId(),c.scope,c.deviceId,keyId,fingerprint) { !dataUseDeniedNoIo() }
            .also { originalPeer=it }
    }
    override suspend fun acknowledgeOriginalInstallation(): Unit = historyOperation {
        val completion = requireNotNull(historyAnchor).completedOriginalForIssuer()
        sameOriginalInstallationIssuerNative().acknowledgeOriginalInstallationReceipt(completion)
    }
    override suspend fun approveAdditionalBranchInstallation(
        snapshot: LocalBranchInstallationSnapshotV2,
        authorizer: AdditionalBranchInstallationAuthorizerV2,
        headLogin: String,
        headSecret: CharArray,
    ): OriginalInstallationAttempt {
        try {
            val attempt = historyOperation {
                check(roomDriver == null && roomFrame == null && isAdditionalBranchInstallation())
                val anchor = requireNotNull(historyAnchor)
                val proposal = anchor.retainOriginalProposal(snapshot)
                anchor.reserveAdditionalBranchInstallationAttempt(proposal)
            }
            val humanProof = authorizer.approveAttempt(attempt.snapshot, attempt.facts, headLogin, headSecret)
            return historyOperation {
                check(isAdditionalBranchInstallation())
                val anchor = requireNotNull(historyAnchor)
                anchor.retainOriginalIssuerApproval(attempt, humanProof)
                anchor.signAndRetainOriginalTarget(attempt)
                attempt
            }
        } finally {
            headSecret.fill('\u0000')
        }
    }
    override suspend fun acknowledgeAdditionalBranchInstallation(
        authorizer: AdditionalBranchInstallationAuthorizerV2,
    ) {
        val completion = historyOperation {
            check(isAdditionalBranchInstallation())
            requireNotNull(historyAnchor).completedOriginalForIssuer()
        }
        val ack = authorizer.acknowledgeCompletion(
            completion.snapshot, completion.facts, completion.approvals, completion.receipt, completion.childFacts,
        )
        historyOperation {
            check(isAdditionalBranchInstallation())
            requireNotNull(historyAnchor).retainOriginalIssuerAcknowledgement(completion, ack)
        }
    }
    override suspend fun originalTargetPublicKeyHex(): String = historyOperation {
        val point = requireNotNull(signing).originalPoint()
        try { point.toHexString() } finally { point.fill(0) }
    }
    private fun readOriginalCompanyRootIdentityNative(): OriginalCompanyRootIdentityV1 {
        val rootDoc = requireNotNull(journal).originalIntent().source.root
        val bodyBytes = rootDoc.body()
        val body = try { SelfOwnedInstallationWireV1.decodeRoot(bodyBytes) } finally { bodyBytes.fill(0) }
        val point = body.rootPublicKey.copyBytes()
        return try {
            OriginalCompanyRootIdentityV1(
                rootId = body.rootId,
                rootDocumentDigest = PayloadDigest(selfOwnedPreparationDocumentDigest(rootDoc)),
                rootPublicKeyHex = point.toHexString(),
            )
        } finally { point.fill(0) }
    }
    override suspend fun originalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 = historyOperation {
        readOriginalCompanyRootIdentityNative()
    }
    override suspend fun signInterBranchTransferCommit(message: ByteArray): ByteArray = historyOperation {
        requireInterBranchCommitSigningMessage(message)
        requireNotNull(signing).signInterBranchTransferCommit(message)
    }
    override suspend fun prepareOriginalAcknowledgementRecovery(afterClose: OriginalNativeHistorySnapshot): Unit = historyOperation {
        consumeClosedOriginalForRecovery(afterClose)
        requireNotNull(historyAnchor).recoverSettledOriginalForIssuer(afterClose)
        requireDataNative()
    }
    override suspend fun fenceOriginalPendingInstallation(): OriginalNativeHistorySnapshot = historyOperation {
        requireUnusedOriginalRecoveryLifetime()
        val fenced = requireNotNull(historyAnchor).fencePendingOriginalInstallation()
        ceremoniesDenied.set(true) // Denial only; actual retained native read/ACK work continues.
        fenced
    }
    override suspend fun settleOriginalPendingInstallation(afterClose: OriginalNativeHistorySnapshot,
        child: SelfOwnedInstallationChild): OriginalNativeHistorySnapshot = historyOperation {
        consumeClosedOriginalForRecovery(afterClose)
        requireNotNull(historyAnchor).settlePendingOriginalInstallation(afterClose, child)
    }
    private fun requireUnusedOriginalRecoveryLifetime() = synchronized(historyDeliveryGate) {
        work.requireActive()
        check(!dataUseDeniedNoIo() && admittedRoomRead == null && admittedCheckpointRoomRead == null &&
            roomDriver == null && roomFrame == null &&
            historyStorage == null && historyClose == null && checkpointHistoryClose == null &&
            historyPager == null && historyPagerClose == null &&
            historyDelivery == null && checkpointHistoryDelivery == null)
    }
    private fun consumeClosedOriginalForRecovery(afterClose: OriginalNativeHistorySnapshot) {
        // No caller-supplied current predicate or copied receipt can stand in for the actual
        // close token consumed by reobserveAfterActualClose. No Room pool is opened yet.
        synchronized(historyDeliveryGate) {
            work.requireActive()
            check(!dataUseDeniedNoIo() && historyDelivery === afterClose && afterClose.ownerIdentity === ownerToken &&
                checkpointHistoryDelivery == null && admittedRoomRead == null && admittedCheckpointRoomRead == null &&
                roomDriver == null && roomFrame == null &&
                historyStorage == null && historyClose == null && checkpointHistoryClose == null &&
                historyPager == null && historyPagerClose == null)
            historyDelivery = null; historyEmployeeDelivery = null; historyPolicyDelivery = null // C1 recovery grants no employee/policy custody.
            historyBusinessPublicationDelivery = null
            historyDeviceAdmissionDelivery = null
            if (historyReceiptMembershipDelivery != null) receiptMembershipData?.abandonDeliveryNoIo()
            historyReceiptMembershipDelivery = null
        }
    }
    override suspend fun readDeviceAdmissionsForReadmission(frame: SelfOwnedNativeRoomFrame): NativeDeviceAdmissionReadV1 {
        val sealed = historyOperation {
            requireDeviceAdmissionReadFrameNative(frame)
            deviceAdmissionRead = null
            checkNotNull(roomDriver).readDeviceAdmissionCiphertexts(frame)
        }
        val key = ProtectedStorageKeyReference(frame.original.record.allocation.coordinates.storageKeyId)
        val admissions = sealed.map { selected ->
            val opened = checkNotNull(nativeSecurity).open(key, selected.binding, selected)
            if (opened !is LocalOpenResult.Opened) throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val bytes = opened.copyPlaintext()
            try { LocalDeviceAdmissionPlaintextCodecV1.decode(selected.binding, bytes) } finally { bytes.fill(0) }
        }
        return historyOperation {
            requireDeviceAdmissionReadFrameNative(frame)
            NativeDeviceAdmissionReadV1(ownerToken, frame, admissions).also { deviceAdmissionRead = it }
        }
    }

    private fun requireDeviceAdmissionReadFrameNative(frame: SelfOwnedNativeRoomFrame) {
        requireDataNative()
        check(historyClaimed.get() && originalPeer?.isCurrent() == true && roomFrame === frame &&
            frame.ownerIdentity === ownerToken && frame.nativeBegan && !frame.finalized && !frame.consumed &&
            frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN && frame.original.record.parent != null)
        checkNotNull(roomDriver).requireAttached(frame)
        checkNotNull(historyAnchor).requireSameOriginalCut(frame.original)
    }

    /** Read settlement/current cut only, never admission/history/head authority. A real
     * consumer must additionally prove the native origin, withdrawal and new approval. */
    internal fun requireDeviceAdmissionReadSettledNative(value: NativeDeviceAdmissionReadV1) {
        requireDataNative(); work.requireActive()
        val frame = value.frame
        check(value.ownerIdentity === ownerToken && deviceAdmissionRead === value && roomFrame == null &&
            frame.ownerIdentity === ownerToken && frame.consumed && frame.finalized && frame.nativeBegan &&
            frame.nativeDisposition == SelfOwnedNativeSqlDisposition.COMMITTED && frame.preparedChild == null &&
            frame.preparedIntentDigest == null)
        checkNotNull(historyAnchor).requireSameOriginalCut(frame.original)
    }

    override suspend fun openDeviceReadmissionHistoryRead(read: NativeDeviceAdmissionReadV1): NativeDeviceReadmissionHistoryReadV1 =
        historyOperation {
            val frame = read.frame
            requireDeviceAdmissionReadFrameNative(frame)
            check(read.ownerIdentity === ownerToken && deviceAdmissionRead === read &&
                historyStorage == null && historyClose == null && checkpointHistoryClose == null)
            deviceReadmissionHistoryStorage?.let { prior ->
                check(prior.ownsClose(checkNotNull(deviceReadmissionHistoryClose)))
            }
            deviceReadmissionHistoryStorage = null
            deviceReadmissionHistoryRead = null; deviceReadmissionHistoryClose = null
            val original = frame.original
            val employees = selectOriginalEmployeeHistoryNative(original)
            val policies = selectOriginalPolicyHistoryNative(original)
            val publications = selectOriginalBusinessPublicationHistoryNative(original)
            val admissions = selectOriginalDeviceAdmissionHistoryNative(original)
            val loan = checkNotNull(roomDriver).borrowHistoryRead(frame)
            val candidate = AndroidSelfOwnedHistoryReadStorage(this, work, requireNotNull(environment),
                requireNotNull(namespace), requireNotNull(historyAnchor), requireNotNull(material), ownerToken,
                original, employees, policies, publications, admissions, loan)
            deviceReadmissionHistoryStorage = candidate // Retain before any source statement.
            candidate.openNative()
            val session = SelfOwnedNativeHistoryReadSession(candidate, original, employees, policies, publications, admissions)
            NativeDeviceReadmissionHistoryReadV1(ownerToken, read, session).also { deviceReadmissionHistoryRead = it }
        }

    internal fun deviceReadmissionHistoryReadClosedNative(storage: AndroidSelfOwnedHistoryReadStorage,
        closed: SelfOwnedNativeHistoryReadClosed) {
        check(deviceReadmissionHistoryStorage === storage && storage.ownsClose(closed) &&
            deviceReadmissionHistoryClose == null && roomFrame != null)
        deviceReadmissionHistoryClose = closed
    }

    override suspend fun reobserveDeviceReadmissionHistoryRead(source: NativeDeviceReadmissionHistoryReadV1):
        OriginalNativeHistorySnapshot = historyOperation { requireDeviceReadmissionHistorySettledNative(source) }

    private fun requireDeviceReadmissionHistorySettledNative(source: NativeDeviceReadmissionHistoryReadV1):
        OriginalNativeHistorySnapshot {
        requireDeviceAdmissionReadSettledNative(source.admissionRead)
        val closed = checkNotNull(deviceReadmissionHistoryClose)
        val storage = checkNotNull(deviceReadmissionHistoryStorage)
        check(source.ownerIdentity === ownerToken && deviceReadmissionHistoryRead === source &&
            source.session.controller === storage && source.session.original === source.admissionRead.frame.original &&
            storage.ownsClose(closed) && closed.completeTraversal && !closed.consumed &&
            closed.original === source.session.original)
        // This is a source-loan release, NOT an original-file close/startup admission.
        return checkNotNull(historyAnchor).requireSameOriginalCut(closed.original)
    }

    /** Separate active-writer check; the public settled-source entry keeps its
     * roomFrame==null rule. This borrows neither a startup close nor another loan. */
    private fun requireDeviceReadmissionDispatchSourceNative(source: NativeDeviceReadmissionHistoryReadV1,
        original: OriginalNativeHistorySnapshot, actionId: DomainId,
        initial: LocalDevicePairingDefinition? = null): OriginalNativeHistorySnapshot {
        requireDataNative(); work.requireActive()
        val read = source.admissionRead; val before = read.frame
        check(read.ownerIdentity === ownerToken && deviceAdmissionRead === read &&
            before.ownerIdentity === ownerToken && before.consumed && before.finalized && before.nativeBegan &&
            before.nativeDisposition == SelfOwnedNativeSqlDisposition.COMMITTED && before.preparedChild == null &&
            before.preparedIntentDigest == null)
        roomFrame?.let { active ->
            check(active.ownerIdentity === ownerToken && active.original === original && active.nativeBegan &&
                !active.finalized && !active.consumed && active.preparedChild == null && active.preparedIntentDigest == null &&
                active.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN)
            checkNotNull(roomDriver).requireAttached(active)
        }
        val closed = checkNotNull(deviceReadmissionHistoryClose)
        val storage = checkNotNull(deviceReadmissionHistoryStorage)
        check(source.ownerIdentity === ownerToken && deviceReadmissionHistoryRead === source &&
            source.session.controller === storage && source.session.original === before.original && storage.ownsClose(closed) &&
            closed.completeTraversal && !closed.consumed && closed.original === source.session.original)
        val actual = checkNotNull(historyAnchor).requireSameOriginalCut(closed.original)
        check(actual.recordDigest == original.recordDigest && actual.lifetimeId == original.lifetimeId)
        if (initial == null) sameDeviceAdmissionsNative().requireReadmissionSourceState(source, actionId)
        else sameDeviceAdmissionsNative().requireInitialAdmissionSourceState(source, actionId, initial)
        return actual
    }

    override val runtimeSecurity: SelfOwnedRuntimeSecurity
        get() {
            check(historyClaimed.get() && !dataUseDeniedNoIo())
            runtimeAdapters?.let { return it }
            val native = requireNotNull(nativeSecurity)
            val coordinates = materialAtOpen.coordinates
            val protection = object : BatchedDeviceProtectedLocalStorage {
                override val protectionStatus: KeyProtectionStatus get() =
                    if (dataUseDeniedNoIo()) KeyProtectionStatus.UNQUALIFIED_CONTEXT else KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT
                override suspend fun seal(reference: ProtectedStorageKeyReference, binding: ProtectedLocalBinding, plaintext: ByteArray): LocalSealResult =
                    native.seal(reference, binding, plaintext)
                override suspend fun open(reference: ProtectedStorageKeyReference, expected: ProtectedLocalBinding, sealed: SealedLocalRecord): LocalOpenResult =
                    native.open(reference, expected, sealed)
                override suspend fun openBatch(reference: ProtectedStorageKeyReference,
                    selections: List<ProtectedLocalOpenSelection>): LocalBatchOpenResult = native.openBatch(reference, selections)
                override suspend fun sealBatch(reference: ProtectedStorageKeyReference,
                    selections: List<ProtectedLocalSealSelection>): LocalBatchSealResult = native.sealBatch(reference, selections)
            }
            val passwords = object : LocalPasswordHasher {
                override suspend fun create(password: CharArray, binding: CredentialBinding, pepperReference: ProtectedPepperReference): PasswordHashingResult =
                    native.createPassword(password, binding, pepperReference)
                override suspend fun verify(password: CharArray, expectedBinding: CredentialBinding, record: PasswordHashRecord): PasswordVerificationResult =
                    native.verifyPassword(password, expectedBinding, record)
            }
            val clock = LocalAuthenticationEnvironment {
                native.observeNativeOnly()?.let { LocalAuthenticationObservation(it.issuerContextId, it.moment) }
            }
            val entropy = LocalAuthenticationEntropy { bytes ->
                check(bytes.size in 1..4096 && !dataUseDeniedNoIo()); work.requireActive()
                val fresh = AndroidP256Primitives.randomBytes(bytes.size)
                try { fresh.copyInto(bytes) } finally { fresh.fill(0) }
            }
            return SelfOwnedRuntimeSecurity(protection, passwords, clock, entropy,
                ProtectedStorageKeyReference(coordinates.storageKeyId), ProtectedPepperReference(coordinates.pepperKeyId))
                .also { runtimeAdapters = it }
        }

    override fun denyDataUse() {
        companyIssuance.deny(null)
        synchronized(historyDeliveryGate) {
            dataDenied.set(true); ceremoniesDenied.set(true)
            historyDelivery=null; historyEmployeeDelivery=null; historyPolicyDelivery=null
            historyBusinessPublicationDelivery=null
            historyDeviceAdmissionDelivery=null
            historyReceiptMembershipDelivery=null
            checkpointHistoryDelivery?.consumed = true
            checkpointHistoryDelivery = null
            admittedRoomRead = null
            admittedCheckpointRoomRead = null
            receiptMembershipData?.denyUseNoIo()
        }
        // Deny first. A concurrent first publication either precedes this get, or its
        // ledger read observes denial and irreversibly retires its own new handle.
        purchasingPolicyTrust.get()?.retireNoIo()
        nativeSecurity?.retireNoIo()
        work.retire() // Denial only: no descriptor close, lease release or proof of death.
    }

    /** Internal bounded denial observation. A false value is NOT native or Room custody proof. */
    fun dataUseDeniedNoIo(): Boolean = dataDenied.get() || actuallyClosed.get() || !opened.get()

    // Bounded fixed-stage diagnostics only; never custody, a cache, or a time allowance.
    private val dataObservationDiagnostics = java.util.concurrent.atomic.AtomicInteger()

    /** Only same-owner authored native tasks call this, before AND after actual data operations. */
    fun requireDataNative(trace: Boolean = false) { requireDataNativeState(trace) }

    internal fun <T> withJournalContinuityBracket(block: () -> T): T =
        requireNotNull(journal).withContinuityBracketAlreadyChecked(block)

    /** The exact freshly checked state from this native call, never retained as currentness.
     * A caller that immediately needs its binding need not reopen the same journal again. */
    internal fun requireDataNativeState(trace: Boolean = false): SelfOwnedOriginalJournalState {
        if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        val diagnosticIndex = dataObservationDiagnostics.getAndUpdate { if (it < 257) it + 1 else it }
        val sample = trace || diagnosticIndex < 4 || diagnosticIndex == 16 || diagnosticIndex == 64 ||
            diagnosticIndex == 128 || diagnosticIndex == 256
        val state = readOriginalStateNative(sample)
        if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        return state
    }

    private fun readOriginalStateNative(trace: Boolean = false): SelfOwnedOriginalJournalState {
        var stage = "namespace-before"
        var started = if (trace) work.platform.elapsedMillis() else 0L
        fun completed(next: String) {
            if (trace) {
                val finished = work.platform.elapsedMillis()
                try { work.platform.info("Native data observation: stage=$stage; durationMillis=${finished - started}") }
                catch (_: Throwable) { /* Diagnostic only; preserve the actual outcome. */ }
                started = finished
            }
            stage = next
        }
        requireNativeLifetime()
        completed("alias-census")
        val ownedSigning = requireNotNull(signing)
        val ownedJournal = requireNotNull(journal)
        val state = ownedJournal.withContinuityBracketAlreadyChecked {
            if (!ownedJournal.isCompleteV2()) ownedSigning.assertAliasNamespace()
            completed("authenticated-journal")
            ownedJournal.readState(ownedSigning, requireNotNull(material))
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        completed("namespace-after")
        if (!state.newCeremoniesAllowed) ceremoniesDenied.set(true)
        requireNativeLifetime()
        completed("returned")
        return state
    }

    private fun requireNativeLifetime() {
        if (dataDenied.get() || actuallyClosed.get() || nativeCloseStarted) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        work.requireActive()
        // Namespace continuity already brackets its native checks with fresh
        // installed-app/deadline observations from this same retained environment.
        requireNotNull(namespace).assertContinuity()
        work.requireActive()
    }

    private fun view(state: SelfOwnedOriginalJournalState): SelfOwnedNativeMaterialView {
        val ownedJournal = requireNotNull(journal)
        val originalV1 = if (state is SelfOwnedOriginalJournalState.V1) ownedJournal.intent().source.preparationBody else null
        val sourceV2 = if (state is SelfOwnedOriginalJournalState.V2) ownedJournal.intentV2().source else null
        val point = requireNotNull(signing).originalPoint()
        val fingerprint = try { AndroidP256Primitives.hashHex(point) } finally { point.fill(0) }
        val binding = state.originalBinding.copyWireBytes()
        val digest = try { AndroidP256Primitives.hashHex(binding) } finally { binding.fill(0) }
        return when (state) {
            is SelfOwnedOriginalJournalState.V1 -> {
                val original = requireNotNull(originalV1)
                val bindingBody = state.originalBinding.body()
                val storageSecurity = try {
                    storageKeySecurity(SelfOwnedNativeInstallationWireV1.decodeBindingBody(bindingBody).storageSecurity)
                } finally { bindingBody.fill(0) }
                SelfOwnedNativeMaterialView(original.coordinates, original.target, original.branchName,
                    original.protection, fingerprint, digest, storageSecurity, state.newCeremoniesAllowed && !ceremoniesDenied.get())
            }
            is SelfOwnedOriginalJournalState.V2 -> {
                val source = requireNotNull(sourceV2)
                val bindingBody = state.originalBinding.body()
                val storageSecurity = try {
                    when (val decoded = SelfOwnedNativeInstallationWireV2.decodeBindingBody(bindingBody)) {
                        is SelfOwnedInstalledIdentityResultV2.Data -> storageKeySecurity(decoded.value.storageSecurity)
                        is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                    }
                } finally { bindingBody.fill(0) }
                SelfOwnedNativeMaterialView(source.coordinates, source.installedTarget, source.preparationBody.branchName,
                    source.protection, fingerprint, digest, storageSecurity, state.newCeremoniesAllowed && !ceremoniesDenied.get())
            }
        }
    }

    private fun storageKeySecurity(value: SelfOwnedNativeSecurityV1): SelfOwnedStorageKeySecurity = when (value) {
        SelfOwnedNativeSecurityV1.SOFTWARE -> SelfOwnedStorageKeySecurity.SOFTWARE
        SelfOwnedNativeSecurityV1.TRUSTED_ENVIRONMENT -> SelfOwnedStorageKeySecurity.TRUSTED_ENVIRONMENT
        SelfOwnedNativeSecurityV1.STRONGBOX -> SelfOwnedStorageKeySecurity.STRONGBOX
        SelfOwnedNativeSecurityV1.HARDWARE_KIND_UNSPECIFIED -> SelfOwnedStorageKeySecurity.HARDWARE_KIND_UNSPECIFIED
    }

    /** Private immutable-result tasks, not an injected signer/custody/closure callback boundary. */
    private fun <T> metadataTask(body: () -> T): AndroidOwnedTask<T> = object : AndroidOwnedTask<T> {
        override fun execute(): T = try {
            requireDataNative()
            body().also { requireDataNative() }
        } catch (failure: Throwable) { denyDataUse(); throw failure }
        override fun discard(value: T) = Unit // Only pure immutable native descriptions/Unit.
        override fun clearInputs() = Unit
    }

    override suspend fun close() {
        denyDataUse()
        work.requestClose { closeNative() }.await()
    }

    /** Actual close/discard is always under the SAME independent owned-work watchdog. */
    fun closeNative() {
        denyDataUse()
        if (actuallyClosed.get()) return
        if (nativeCloseStarted) { work.nativeClosureUnknown(); selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED) }
        work.requireOriginalRoomClosedBeforeNativeClose(roomDriver)
        nativeCloseStarted = true
        try {
            // Actual SDK stop must return before ANY key/namespace participant or lease
            // is released. Failure/unreturned construction keeps this exact owner retained.
            masterSdkOwner?.let { it.closeNative(); masterSdkOwner = null }
            masterSdkOriginal = null
            // Actual raw/pager cleanup precedes every namespace/lock descriptor close.
            deviceReadmissionHistoryStorage?.closeNative()
            deviceReadmissionHistoryStorage = null; deviceReadmissionHistoryRead = null; deviceReadmissionHistoryClose = null
            roomDriver?.closeNative(); roomDriver=null
            receiptMembershipData?.closeNative()
            historyStorage?.closeNative(); historyStorage=null; historyClose=null; checkpointHistoryClose=null
            receiptMembershipData=null; receiptMembershipDataHandle=null; receiptMembershipInstallationSettlement=null
            historyPager?.closeNative(); historyPager=null; historyPagerClose=null
            provisionerCandidate?.closeNative()
            provisionerCandidate = null
            namespace?.closeNative()
            nativeSecurity = null
            actuallyClosed.set(true)
            // Work, not this participant, releases the process lease AFTER actual close returns.
        } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
    }

    override fun toString(): String = "AndroidSelfOwnedInstallationLifetimeV1([REDACTED])"
}

/** Only the actual first-binding producer registers this capability, and only until its
 * first force/readback returns. It cannot authorize a normal history write or Room open. */
internal class AndroidOriginalCompanionInitialization internal constructor(
    internal val owner: AndroidSelfOwnedInstallationLifetime,
    internal val anchor: AndroidSelfOwnedHistoryAnchor,
    internal val namespace: SelfOwnedOriginalDatabaseNamespace,
    internal val signing: SelfOwnedOriginalSigning,
) {
    fun requireAnchor(actual: AndroidSelfOwnedHistoryAnchor) { check(anchor===actual); owner.requireInitialCompanion(this) }
    fun requireSigning(actual: SelfOwnedOriginalSigning) { check(signing===actual); owner.requireInitialCompanion(this) }
}
