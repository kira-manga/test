package com.ukkera.pos.security

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant

/**
 * Shared original native target owner over a platform's native custody. Neither entry point opens
 * SQLite/Room, creates an employee, signs a complete definition, reads an installation receipt or
 * grants writer use. There is no supplied packet/root/path/key/provider/clock factory; the platform
 * object supplies only its own OS-observed native custody.
 */
internal object SelfOwnedInstallationOwnerCore {
    suspend fun prepare(platform: SelfOwnedOriginalPlatform, profile: SelfOwnedNativeProfileV1): SelfOwnedNativeOpenResult =
        acquire(platform, preparation = true, profile = profile)
    /** Additive company-rooted preparation for an independently enrolled additional-branch Master (serial > 1). */
    suspend fun prepareAdditionalBranch(platform: SelfOwnedOriginalPlatform, profile: SelfOwnedNativeProfileV1,
        packet: SelfOwnedPreparationPacketV2): SelfOwnedNativeOpenResult =
        acquire(platform, preparation = true, profile = profile, additionalBranchPacket = packet)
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
        profile: SelfOwnedNativeProfileV1, additionalBranchPacket: SelfOwnedPreparationPacketV2? = null): SelfOwnedNativeOpenResult {
        val lease = AndroidProvisionerProcessLease.acquire(profile)
            ?: return SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.BUSY)
        val work = try { AndroidOwnedInstallationWork(lease, platform.process) } catch (_: Throwable) {
            lease.releaseUnusedBeforeNativeOpen() // Construction precedes all registry/namespace/key opens.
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
                is AndroidOwnedResult.Value -> SelfOwnedNativeOpenResult.Opened(SelfOwnedLocalSecurityContext(result.value)).also { delivered = true }
                is AndroidOwnedResult.Unavailable -> SelfOwnedNativeOpenResult.Unresolved(result.reason)
            }
        } finally {
            // Cancellation does not release a lease or forget an in-flight open/discard.
            if (!delivered) work.requestClose { retained.get()?.closeNative() }
        }
    }
}

/**
 * One concrete process/work lifetime, one branch namespace, no second key-work pool. P1 is
 * only a temporary separately locked provenance participant during preparation. Its close
 * never releases this lifetime's process lease. All factory candidates are retained before IO.
 */
internal class AndroidSelfOwnedInstallationLifetime private constructor(
    internal val platform: SelfOwnedOriginalPlatform,
    internal val work: AndroidOwnedInstallationWork,
    private val profile: SelfOwnedNativeProfileV1,
    internal val roomAndRecovery: SelfOwnedRoomAndRecoveryController,
    internal val historyRead: SelfOwnedHistoryReadController,
    internal val companyAuthority: SelfOwnedCompanyAuthorityDelegate,
    internal val businessPublicationsDelegate: SelfOwnedBusinessAndSerialPublicationsDelegate,
    internal val employeeAndDeviceCustody: SelfOwnedEmployeeAndDeviceCustodyDelegate,
) : SelfOwnedNativeContextController, SelfOwnedNativeHistoryController,
    SelfOwnedOriginalRoomCloseOwner by roomAndRecovery,
    SelfOwnedDeviceAdmissionReadOwnerV1 by historyRead,
    SelfOwnedPurchasingPoliciesOwner by companyAuthority,
    SelfOwnedCompanyBusinessPublicationsOwner by businessPublicationsDelegate,
    SelfOwnedOriginalSerialCustodyOwnerV1 by businessPublicationsDelegate,
    SelfOwnedSerialPrivatePublicationController by businessPublicationsDelegate,
    LocalCompanyBusinessPublicationController by businessPublicationsDelegate,
    LocalCompanySerialRegistrationController by businessPublicationsDelegate,
    LocalCompanyCatalogBatchController by businessPublicationsDelegate,
    SelfOwnedEmployeeEnrollmentsOwner by employeeAndDeviceCustody,
    NativeLocalEmployeeEnrollmentController by employeeAndDeviceCustody,
    SelfOwnedEmployeeProvisioningOwner by employeeAndDeviceCustody,
    SelfOwnedEmployeePolicyActivationsOwner by employeeAndDeviceCustody,
    NativeLocalEmployeePolicyActivationController by employeeAndDeviceCustody,
    SelfOwnedEmployeePolicyActivationFrameOwner by employeeAndDeviceCustody,
    NativeLocalDevicePairingController by employeeAndDeviceCustody,
    NativeLocalDeviceAdmissionController by employeeAndDeviceCustody,
    SelfOwnedDeviceAdmissionFrameOwner by employeeAndDeviceCustody,
    SelfOwnedDeviceReadmissionPairingOwnerV1 by employeeAndDeviceCustody {

    internal constructor(platform: SelfOwnedOriginalPlatform, work: AndroidOwnedInstallationWork, profile: SelfOwnedNativeProfileV1) : this(
        platform, work, profile, SelfOwnedRoomAndRecoveryController(), SelfOwnedHistoryReadController(),
        SelfOwnedCompanyAuthorityDelegate(), SelfOwnedBusinessAndSerialPublicationsDelegate(), SelfOwnedEmployeeAndDeviceCustodyDelegate(),
    )

    override val compositionProfile: LocalCompositionSdkProfileV1 get() = profile.sdkProfile
    internal val ownerToken: Any = Any()
    internal val ceremoniesDenied: AtomicBoolean = AtomicBoolean(false)
    internal val dataDenied: AtomicBoolean = AtomicBoolean(false)
    internal val opened: AtomicBoolean = AtomicBoolean(false)
    internal val actuallyClosed: AtomicBoolean = AtomicBoolean(false)
    internal var nativeCloseStarted: Boolean = false
    internal enum class AcquisitionKind { PREPARATION, EXISTING_ORIGINAL }
    internal var acquisitionKind: AcquisitionKind? = null
    internal var environment: SelfOwnedOriginalEnvironment? = null
    internal var provisionerCandidate: SelfOwnedOriginalRegistryStore? = null
    internal var namespace: SelfOwnedOriginalDatabaseNamespace? = null
    internal var journal: AndroidSelfOwnedInstallationJournal? = null
    internal var signing: SelfOwnedOriginalSigning? = null
    internal var material: SelfOwnedOriginalDataKeys? = null
    // Constructed from these exact native participants, not public accepting data ports.
    internal var nativeSecurity: AndroidSelfOwnedLocalSecurity? = null
    private var acquisitionView: SelfOwnedNativeMaterialView? = null
    internal enum class ContextPhase { OPEN, ACTION, CLAIMING, TRANSFERRED, CLOSED }
    internal val contextGate: Any = Any()
    internal var contextPhase: ContextPhase = ContextPhase.OPEN // Guarded by contextGate; never a native proof.
    internal val historyClaimed: AtomicBoolean = AtomicBoolean(false)
    internal var historyAnchor: AndroidSelfOwnedHistoryAnchor? = null
    internal val historyDeliveryGate: Any = Any()
    internal val companyIssuance: AndroidLocalCompanyIssuanceGate = AndroidLocalCompanyIssuanceGate()
    internal var originalPeer: LocalAuthenticatedPeer? = null
    private var runtimeAdapters: SelfOwnedRuntimeSecurity? = null
    internal var initialCompanion: AndroidOriginalCompanionInitialization? = null
    // Fresh companion producer retains partial Kit owner before creation; existing acquisitions read DATA only.
    internal var masterSdkOwner: SelfOwnedMasterSdkOwner? = null
    internal var masterSdkOriginal: LocalMasterSdkOriginal? = null
    internal var masterSdkConstructionEntered: Boolean = false
    private val dataObservationDiagnostics = AtomicInteger()

    init {
        roomAndRecovery.attach(this); historyRead.attach(this); companyAuthority.attach(this)
        businessPublicationsDelegate.attach(this); employeeAndDeviceCustody.attach(this)
    }

    override val materialAtOpen: SelfOwnedNativeMaterialView get() = requireNotNull(acquisitionView)
    fun prepareOriginalNative(additionalBranchPacket: SelfOwnedPreparationPacketV2? = null): Unit =
        acquireNative(preparation = true, additionalBranchPacket = additionalBranchPacket)
    fun openOriginalNative(): Unit = acquireNative(preparation = false, additionalBranchPacket = null)

    private fun acquireNative(preparation: Boolean, additionalBranchPacket: SelfOwnedPreparationPacketV2?) {
        check(acquisitionKind == null && environment == null && namespace == null && !opened.get() && !nativeCloseStarted)
        work.requireActive()
        acquisitionKind = if (preparation) AcquisitionKind.PREPARATION else AcquisitionKind.EXISTING_ORIGINAL
        // Preparation never becomes an existing-original data owner in place; actual close precedes D7/Room.
        val actualEnvironment = platform.captureEnvironment(work, profile, preparation)
        environment = actualEnvironment
        val approval = if (preparation) {
            if (additionalBranchPacket != null) verifySuppliedAdditionalBranchPacket(actualEnvironment, additionalBranchPacket)
            else readOriginalPreparation(actualEnvironment)
        } else null
        val ownedNamespace = platform.databaseNamespace(actualEnvironment, work, ownerToken); namespace = ownedNamespace
        ownedNamespace.openNative(approval)
        val ownedJournal = AndroidSelfOwnedInstallationJournal(ownedNamespace, actualEnvironment, work, ownerToken); journal = ownedJournal
        ownedJournal.openNative()
        val ownedSigning = platform.signing(actualEnvironment, ownedJournal, work); signing = ownedSigning
        val ownedMaterial = platform.dataKeys(actualEnvironment, ownedJournal, work); material = ownedMaterial
        ownedSigning.assertAliasNamespace() // Even a newly created namespace cannot adopt an orphan key alias.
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
            // A possibly previously produced binding is NEVER re-signed/recreated from absence.
            ownedJournal.readState(ownedSigning, ownedMaterial) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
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
        requireNativeLifetime(); opened.set(true); requireDataNative()
        if (!original.bindingStarted && ownedNamespace.createdThisLifetime) {
            // The ONLY missing-companion creation edge; existing namespaces never reach it.
            val initial = AndroidSelfOwnedHistoryAnchor(
                this, actualEnvironment, work, ownedNamespace, ownedSigning, ownedMaterial, ownerToken, AndroidP256Primitives.newId(),
            )
            val initialization = AndroidOriginalCompanionInitialization(this, initial, ownedNamespace, ownedSigning)
            check(initialCompanion == null)
            initialCompanion = initialization
            try { initial.initializeOriginalCompanion(initialization) } finally { initialCompanion = null }
        }
    }

    internal fun requireInitialCompanion(actual: AndroidOriginalCompanionInitialization) {
        check(initialCompanion === actual && actual.owner === this && actual.namespace === namespace && actual.signing === signing &&
            requireNotNull(namespace).createdThisLifetime && !historyClaimed.get() && historyAnchor == null && roomAndRecovery.roomDriver == null)
        requireDataNative()
    }

    /** Exact creator capability and forced binding/history-origin intentions precede this call. */
    internal fun captureInitialMasterSdkOriginalNative(initialization: AndroidOriginalCompanionInitialization,
        allocation: OriginalAllocationCommitmentV2): LocalMasterSdkOriginal {
        requireInitialCompanion(initialization)
        check(masterSdkOwner == null && masterSdkOriginal == null && !masterSdkConstructionEntered)
        val ownedJournal = requireNotNull(journal)
        val original = ownedJournal.originalIntent()
        check(original.complete() && original.bindingStarted)
        val actualEnvironment = requireNotNull(environment)
        if (!original.source.namesTarget(actualEnvironment)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_APPLICATION)
        val actualAllocation = requireNotNull(signing).originalHistoryAllocation(readOriginalStateNative().originalBinding, initialization)
        val actualBytes = LocalBranchInstallationWireV2.encodeAllocation(actualAllocation)
        try {
            val expectedBytes = LocalBranchInstallationWireV2.encodeAllocation(allocation)
            try { if (!actualBytes.contentEquals(expectedBytes)) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) }
            finally { expectedBytes.fill(0) }
        } finally { actualBytes.fill(0) }
        val acquisitionId = AndroidP256Primitives.newId()
        masterSdkConstructionEntered = true // Retain entry before even the partial owner constructor.
        val owned = platform.masterSdkOwner(work)
        masterSdkOwner = owned // Retain BEFORE official SDK storage or Kit construction.
        owned.createNative(compositionProfile.appId(actualAllocation.coordinates.scope), compositionProfile.deviceName(actualAllocation.coordinates.deviceId))
        val captured = owned.captureMasterNative(acquisitionId, actualAllocation, actualEnvironment)
        // Platform version only: Android V1 DATA, Windows/macOS V2 DATA; never a fallback.
        if ((captured is LocalMasterSdkOriginalV1) != (ownedJournal.format == SelfOwnedOriginalFormat.V1))
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        masterSdkOriginal = captured
        requireInitialMasterSdkOriginalNative(initialization, captured)
        return captured
    }

    /** Only the still-live original producer compares against its retained unstarted Kit. */
    internal fun requireInitialMasterSdkOriginalNative(initialization: AndroidOriginalCompanionInitialization,
        original: LocalMasterSdkOriginal) {
        requireInitialCompanion(initialization)
        val retained = masterSdkOriginal ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val actualBytes = retained.copyWireBytes()
        try {
            val observedBytes = original.copyWireBytes()
            try { if (!actualBytes.contentEquals(observedBytes)) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) }
            finally { observedBytes.fill(0) }
        } finally { actualBytes.fill(0) }
        if (original.compositionProfile != compositionProfile ||
            !original.namesInstalledTarget(requireNotNull(environment), materialAtOpen) ||
            original.allocation.originalNativeBindingDigest.value != materialAtOpen.originalNativeBindingDigest
        ) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val owned = masterSdkOwner ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        owned.requireMatchesNative(retained)
        requireInitialCompanion(initialization)
    }

    private fun verifySuppliedAdditionalBranchPacket(actualEnvironment: SelfOwnedOriginalEnvironment,
        packet: SelfOwnedPreparationPacketV2): SelfOwnedOriginalApproval {
        if (actualEnvironment.originalFormat() != SelfOwnedOriginalFormat.V2) selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        if (packet.preparation.preparation.serial <= 1L) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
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
        } finally { rootPoint.fill(0); issuerPoint.fill(0); signedBody.fill(0); grantSig.fill(0) }
        val source = SelfOwnedOriginalSource.V2(SelfOwnedNativeSourceV2(packet))
        if (!source.namesTarget(actualEnvironment)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        actualEnvironment.requireCurrent(); work.requireActive()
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
        // Authenticates exact native root/issuer/registry and original grant body; historical preparation is never rewritten.
        val source = state.originalPreparationSource(original)
        if (!source.namesTarget(actualEnvironment)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        keys.assertAllOriginalKeys(); registry.assertContinuity(); actualEnvironment.requireCurrent()
        val approval = SelfOwnedOriginalApproval(ownerToken, source, actualEnvironment.bootMark, work.currentDeadlineMillis())
        registry.closeNative() // Watched by this invocation; not a second owner shutdown.
        provisionerCandidate = null // Only actual returned close permits forgetting the candidate.
        work.requireActive()
        return approval
    }

    private fun requireOriginalApproval(approval: SelfOwnedOriginalApproval) {
        val actualEnvironment = requireNotNull(environment)
        actualEnvironment.requireCurrent()
        if (!approval.current(ownerToken, actualEnvironment) { work.clock() }) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        work.requireActive()
    }

    private fun beginContextAction(withdraw: Boolean = false): SelfOwnedInstallationFailureV1? = synchronized(contextGate) {
        if (contextPhase in setOf(ContextPhase.TRANSFERRED, ContextPhase.CLOSED) || dataUseDeniedNoIo())
            return@synchronized SelfOwnedInstallationFailureV1.NATIVE_RETIRED
        if (contextPhase != ContextPhase.OPEN) return@synchronized SelfOwnedInstallationFailureV1.BUSY
        contextPhase = ContextPhase.ACTION
        if (withdraw) ceremoniesDenied.set(true)
        null
    }

    internal fun finishContextAction() = synchronized(contextGate) {
        if (contextPhase == ContextPhase.ACTION) contextPhase = ContextPhase.OPEN
    }

    private suspend fun <T> runContextMetadataAction(withdraw: Boolean = false,
        onUnavailable: (SelfOwnedInstallationFailureV1) -> T, body: () -> T): T {
        beginContextAction(withdraw = withdraw)?.let { return onUnavailable(it) }
        return try {
            when (val result = work.run { metadataTask(body) }) {
                is AndroidOwnedResult.Value -> result.value
                is AndroidOwnedResult.Unavailable -> onUnavailable(result.reason)
            }
        } finally { finishContextAction() }
    }

    override suspend fun readOriginalNativeBinding(): SelfOwnedNativeReadResult {
        if (journal?.format == SelfOwnedOriginalFormat.V2) return SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        return runContextMetadataAction(onUnavailable = SelfOwnedNativeReadResult::Unresolved) {
            val state = readOriginalStateNative()
            val binding = state.originalBinding as? SelfOwnedNativeBindingV1 ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
            SelfOwnedNativeReadResult.Retained(view(state), binding)
        }
    }

    /** Windows/macOS retained V2 binding. Android keeps the bounded UNAVAILABLE refusal unchanged. */
    override suspend fun readOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 {
        if (journal?.format != SelfOwnedOriginalFormat.V2) return SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        return runContextMetadataAction(onUnavailable = SelfOwnedNativeReadResultV2::Unresolved) {
            val state = readOriginalStateNative()
            val binding = state.originalBinding as? SelfOwnedNativeBindingV2 ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            SelfOwnedNativeReadResultV2.Retained(view(state), binding)
        }
    }

    override suspend fun readOriginalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 =
        runContextMetadataAction(onUnavailable = { selfOwnedFail(it) }) { companyAuthority.readOriginalCompanyRootIdentityNative() }

    override suspend fun withdrawNewCeremonies(): SelfOwnedNativeWithdrawal =
        runContextMetadataAction(withdraw = true, onUnavailable = SelfOwnedNativeWithdrawal::Unavailable) {
            val previous = readOriginalStateNative()
            val retained = if (!previous.newCeremoniesAllowed) previous else requireNotNull(journal).retainState(
                previous.withdrawNewCeremonies(), requireNotNull(signing), requireNotNull(material),
            )
            if (retained.newCeremoniesAllowed) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            SelfOwnedNativeWithdrawal.Retained
        }

    override fun denyContextNewCeremonies() { synchronized(contextGate) { if (contextPhase != ContextPhase.TRANSFERRED) ceremoniesDenied.set(true) } }
    override fun denyContextDataUse() { synchronized(contextGate) { if (contextPhase != ContextPhase.TRANSFERRED) { contextPhase = ContextPhase.CLOSED; denyDataUse() } } }
    override suspend fun closeContext() {
        synchronized(contextGate) { if (contextPhase == ContextPhase.TRANSFERRED) return; contextPhase = ContextPhase.CLOSED; denyDataUse() }
        work.requestClose { closeNative() }.await()
    }

    override suspend fun claimOriginalHistoryCustody(): SelfOwnedNativeHistoryClaimResult {
        synchronized(contextGate) {
            if (contextPhase in setOf(ContextPhase.TRANSFERRED, ContextPhase.CLOSED) || dataUseDeniedNoIo())
                return SelfOwnedNativeHistoryClaimResult.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            if (contextPhase != ContextPhase.OPEN || !historyClaimed.compareAndSet(false, true))
                return SelfOwnedNativeHistoryClaimResult.Unresolved(SelfOwnedInstallationFailureV1.BUSY)
            contextPhase = ContextPhase.CLAIMING
        }
        var delivered = false
        var notAdmittedBusy = false
        try {
            return when (val result = work.run {
                object : AndroidOwnedTask<SelfOwnedNativeHistoryCustody> {
                    override fun execute(): SelfOwnedNativeHistoryCustody {
                        requireNotNull(environment).requireExistingOriginalObservation()
                        requireDataNative(); check(historyRead.historyStorage == null)
                        sameHistoryAnchorNative()
                        return SelfOwnedNativeHistoryCustody(this@AndroidSelfOwnedInstallationLifetime)
                    }
                    override fun discard(value: SelfOwnedNativeHistoryCustody) { denyDataUse(); requestHistoryLifetimeClose() }
                    override fun clearInputs() = Unit
                }
            }) {
                is AndroidOwnedResult.Value -> synchronized(contextGate) {
                    if (contextPhase != ContextPhase.CLAIMING || dataUseDeniedNoIo())
                        SelfOwnedNativeHistoryClaimResult.Unresolved(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                    else SelfOwnedNativeHistoryClaimResult.Claimed(result.value).also { contextPhase = ContextPhase.TRANSFERRED; delivered = true }
                }
                is AndroidOwnedResult.Unavailable -> {
                    synchronized(contextGate) {
                        notAdmittedBusy = result.reason == SelfOwnedInstallationFailureV1.BUSY &&
                            contextPhase == ContextPhase.CLAIMING && !dataUseDeniedNoIo()
                        if (notAdmittedBusy) { historyClaimed.set(false); contextPhase = ContextPhase.OPEN }
                    }
                    SelfOwnedNativeHistoryClaimResult.Unresolved(result.reason)
                }
            }
        } finally {
            if (!delivered && !notAdmittedBusy) {
                synchronized(contextGate) { contextPhase = ContextPhase.CLOSED; denyDataUse() }
                requestHistoryLifetimeClose()
            }
        }
    }

    internal suspend fun <T> historyOperation(dispose: (T) -> Unit = {}, body: () -> T): T =
        runHistoryTask(dispose = dispose) { requireDataNative(); check(historyClaimed.get()); body() }

    /** Settles an already-admitted read-only Room frame cleanly even if host retirement raced with its outer return. */
    internal suspend fun <T> settleReadOnlyRoomTask(dispose: (T) -> Unit = {}, body: () -> T): T =
        when (val result = work.runReadOnlyRoomSettlement {
            object : AndroidOwnedTask<T> {
                override fun execute(): T {
                    requireNotNull(environment).requireExistingOriginalObservation()
                    return body()
                }
                override fun discard(value: T) = dispose(value)
                override fun clearInputs() = Unit
            }
        }) {
            is AndroidOwnedResult.Value -> result.value
            is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
        }

    /** Executes a native history task; when [readOnly] is true, relies on the body's before/after anchor proofs. */
    internal suspend fun <T> runHistoryTask(readOnly: Boolean = false, dispose: (T) -> Unit = {}, body: () -> T): T =
        when (val result = work.run {
            object : AndroidOwnedTask<T> {
                override fun execute(): T {
                    requireNotNull(environment).requireExistingOriginalObservation()
                    if (readOnly && dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                    val value = body()
                    try {
                        if (readOnly) { work.requireActive(); if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED) }
                        else requireDataNative()
                        return value
                    } catch (failure: Throwable) { dispose(value); throw failure }
                }
                override fun discard(value: T) = dispose(value)
                override fun clearInputs() = Unit
            }
        }) {
            is AndroidOwnedResult.Value -> result.value
            is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
        }

    internal fun sameHistoryAnchorNative(): AndroidSelfOwnedHistoryAnchor = historyAnchor ?: AndroidSelfOwnedHistoryAnchor(
        this, requireNotNull(environment), work, requireNotNull(namespace),
        requireNotNull(signing), requireNotNull(material), ownerToken, AndroidP256Primitives.newId(),
    ).also { historyAnchor = it }

    internal fun readOriginalStateForHistoryNative(): SelfOwnedOriginalJournalState = readOriginalStateNative()
    internal fun historyClockSampleNative(): AndroidSelfOwnedNativeClockSample =
        requireNotNull(nativeSecurity).observeNativeOnly() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
    internal fun newCeremoniesAllowedNoIo(): Boolean = !ceremoniesDenied.get() && !dataUseDeniedNoIo()
    internal fun requestHistoryLifetimeClose() { work.requestClose { closeNative() } }

    override val runtimeSecurity: SelfOwnedRuntimeSecurity
        get() {
            check(historyClaimed.get() && !dataUseDeniedNoIo())
            runtimeAdapters?.let { return it }
            val native = requireNotNull(nativeSecurity)
            val coordinates = materialAtOpen.coordinates
            val protection = object : BatchedDeviceProtectedLocalStorage {
                override val protectionStatus: KeyProtectionStatus get() =
                    if (dataUseDeniedNoIo()) KeyProtectionStatus.UNQUALIFIED_CONTEXT else KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT
                override suspend fun seal(reference: ProtectedStorageKeyReference, binding: ProtectedLocalBinding, plaintext: ByteArray): LocalSealResult = native.seal(reference, binding, plaintext)
                override suspend fun open(reference: ProtectedStorageKeyReference, expected: ProtectedLocalBinding, sealed: SealedLocalRecord): LocalOpenResult = native.open(reference, expected, sealed)
                override suspend fun openBatch(reference: ProtectedStorageKeyReference, selections: List<ProtectedLocalOpenSelection>): LocalBatchOpenResult = native.openBatch(reference, selections)
                override suspend fun sealBatch(reference: ProtectedStorageKeyReference, selections: List<ProtectedLocalSealSelection>): LocalBatchSealResult = native.sealBatch(reference, selections)
            }
            val passwords = object : LocalPasswordHasher {
                override suspend fun create(password: CharArray, binding: CredentialBinding, pepperReference: ProtectedPepperReference): PasswordHashingResult = native.createPassword(password, binding, pepperReference)
                override suspend fun verify(password: CharArray, expectedBinding: CredentialBinding, record: PasswordHashRecord): PasswordVerificationResult = native.verifyPassword(password, expectedBinding, record)
            }
            val clock = LocalAuthenticationEnvironment { native.observeNativeOnly()?.let { LocalAuthenticationObservation(it.issuerContextId, it.moment) } }
            val entropy = LocalAuthenticationEntropy { bytes ->
                check(bytes.size in 1..4096 && !dataUseDeniedNoIo()); work.requireActive()
                val fresh = AndroidP256Primitives.randomBytes(bytes.size)
                try { fresh.copyInto(bytes) } finally { fresh.fill(0) }
            }
            return SelfOwnedRuntimeSecurity(
                protection, passwords, clock, entropy,
                ProtectedStorageKeyReference(coordinates.storageKeyId), ProtectedPepperReference(coordinates.pepperKeyId),
            ).also { runtimeAdapters = it }
        }

    override fun denyDataUse() {
        companyIssuance.deny(null)
        synchronized(historyDeliveryGate) {
            dataDenied.set(true); ceremoniesDenied.set(true)
            historyRead.clearDeliveriesUnderGate(abandonReceipt = false, retireCheckpoint = true)
            roomAndRecovery.clearAdmissionsAndDenyReceiptUnderGate()
        }
        companyAuthority.purchasingPolicyTrust.get()?.retireNoIo()
        nativeSecurity?.retireNoIo()
        work.retire() // Retire BEFORE clearing caches so no active worker can repopulate them (#901).
        companyAuthority.clearVerifiedObservations()
        businessPublicationsDelegate.clearVerifiedObservations()
        historyAnchor?.clearVerifiedReadCache()
        signing?.clearVerifiedObservations()
        material?.clearTransientSessionMaterial()
    }

    /** Internal bounded denial observation. A false value is NOT native or Room custody proof. */
    fun dataUseDeniedNoIo(): Boolean = dataDenied.get() || actuallyClosed.get() || !opened.get()
    /** Only same-owner authored native tasks call this, before AND after actual data operations. */
    fun requireDataNative(trace: Boolean = false) { requireDataNativeState(trace) }
    internal fun <T> withJournalContinuityBracket(block: () -> T): T = requireNotNull(journal).withContinuityBracketAlreadyChecked(block)

    /** Freshly checked state from this native call, never retained as currentness. */
    internal fun requireDataNativeState(trace: Boolean = false): SelfOwnedOriginalJournalState {
        if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        val diagnosticIndex = dataObservationDiagnostics.getAndUpdate { if (it < 257) it + 1 else it }
        val sample = trace || diagnosticIndex < 4 || diagnosticIndex == 16 || diagnosticIndex == 64 || diagnosticIndex == 128 || diagnosticIndex == 256
        val state = readOriginalStateNative(sample)
        if (dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        return state
    }

    internal fun readOriginalStateNative(trace: Boolean = false): SelfOwnedOriginalJournalState {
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
        requireNativeLifetime(); completed("alias-census")
        val ownedSigning = requireNotNull(signing); val ownedJournal = requireNotNull(journal)
        val state = ownedJournal.withContinuityBracketAlreadyChecked {
            if (!ownedJournal.isComplete()) ownedSigning.assertAliasNamespace()
            completed("authenticated-journal")
            ownedJournal.readState(ownedSigning, requireNotNull(material)) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        completed("namespace-after")
        if (!state.newCeremoniesAllowed) ceremoniesDenied.set(true)
        requireNativeLifetime(); completed("returned")
        return state
    }

    private fun requireNativeLifetime() {
        if (dataDenied.get() || actuallyClosed.get() || nativeCloseStarted) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        work.requireActive(); requireNotNull(namespace).assertContinuity(); work.requireActive()
    }

    internal fun view(state: SelfOwnedOriginalJournalState): SelfOwnedNativeMaterialView = historyRead.view(state)

    private fun <T> metadataTask(body: () -> T): AndroidOwnedTask<T> = object : AndroidOwnedTask<T> {
        override fun execute(): T = try { requireDataNative(); body().also { requireDataNative() } }
        catch (failure: Throwable) { denyDataUse(); throw failure }
        override fun discard(value: T) = Unit
        override fun clearInputs() = Unit
    }

    override suspend fun close() { denyDataUse(); work.requestClose { closeNative() }.await() }

    /** Actual close/discard is always under the SAME independent owned-work watchdog. */
    fun closeNative() {
        denyDataUse()
        if (actuallyClosed.get()) return
        if (nativeCloseStarted) { work.nativeClosureUnknown(); selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED) }
        work.requireOriginalRoomClosedBeforeNativeClose(roomAndRecovery.roomDriver)
        nativeCloseStarted = true
        try {
            // Actual SDK stop must return before ANY key/namespace participant or lease is released.
            masterSdkOwner?.let { it.closeNative(); masterSdkOwner = null }
            masterSdkOriginal = null
            // Actual raw/pager cleanup precedes every namespace/lock descriptor close.
            historyRead.closeDeviceReadmissionHistoryNative()
            roomAndRecovery.closeRoomDriverNative()
            roomAndRecovery.closeReceiptMembershipDataBeforeHistoryStorageNative()
            historyRead.closeHistoryStorageNative()
            roomAndRecovery.clearReceiptMembershipStateNative()
            roomAndRecovery.closeHistoryPagerNative()
            provisionerCandidate?.closeNative(); provisionerCandidate = null
            namespace?.closeNative(); nativeSecurity = null; actuallyClosed.set(true)
        } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
    }

    // --- History read delegation ---
    override suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult = historyRead.readOwnedOriginalNativeBinding()
    override suspend fun readOwnedOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 = historyRead.readOwnedOriginalNativeBindingV2()
    override suspend fun snapshotOriginal(): OriginalNativeHistorySnapshot = historyRead.snapshotOriginal()
    suspend fun yieldExistingMasterSdkForHost(expectedCurrentSnapshot: OriginalNativeHistorySnapshot): LocalMasterSdkOriginal = historyRead.yieldExistingMasterSdkForHost(expectedCurrentSnapshot)
    override suspend fun openOriginalReadOnly(): SelfOwnedNativeHistoryReadSession = historyRead.openOriginalReadOnly()
    fun historyReadActuallyClosedNative(storage: AndroidSelfOwnedHistoryReadStorage, close: SelfOwnedNativeHistoryReadClosed) = historyRead.historyReadActuallyClosedNative(storage, close)
    override suspend fun openSettledCheckpointReadOnly(): SelfOwnedNativeHistoryCheckpointReadSession = historyRead.openSettledCheckpointReadOnly()
    fun checkpointHistoryReadActuallyClosedNative(storage: AndroidSelfOwnedHistoryReadStorage, close: SelfOwnedNativeHistoryCheckpointReadClosed) = historyRead.checkpointHistoryReadActuallyClosedNative(storage, close)
    override suspend fun reobserveCheckpointReadAfterActualClose(close: SelfOwnedNativeHistoryCheckpointReadClosed): OriginalNativeHistorySnapshot = historyRead.reobserveCheckpointReadAfterActualClose(close)
    override suspend fun reobserveCheckpointReadForAdmissionAfterActualClose(close: SelfOwnedNativeHistoryCheckpointReadClosed): SelfOwnedNativeCheckpointReadDelivery = historyRead.reobserveCheckpointReadForAdmissionAfterActualClose(close)
    override fun abandonCheckpointReadDelivery(delivery: SelfOwnedNativeCheckpointReadDelivery) = historyRead.abandonCheckpointReadDelivery(delivery)
    override suspend fun reobserveAfterActualClose(close: SelfOwnedNativeHistoryReadClosed): OriginalNativeHistorySnapshot = historyRead.reobserveAfterActualClose(close)
    override fun completeOriginalReadDelivery(afterClose: OriginalNativeHistorySnapshot) = historyRead.completeOriginalReadDelivery(afterClose)
    internal fun requireDeviceAdmissionReadSettledNative(value: NativeDeviceAdmissionReadV1) = historyRead.requireDeviceAdmissionReadSettledNative(value)
    internal fun deviceReadmissionHistoryReadClosedNative(storage: AndroidSelfOwnedHistoryReadStorage, closed: SelfOwnedNativeHistoryReadClosed) = historyRead.deviceReadmissionHistoryReadClosedNative(storage, closed)

    // --- Room, recovery & receipt-membership delegation ---
    override suspend fun openReceiptMembershipData(session: SelfOwnedNativeHistoryReadSession): SelfOwnedNativeReceiptMembershipData = roomAndRecovery.openReceiptMembershipData(session)
    override suspend fun prepareReceiptMembershipDataAfterClosedRead(afterClose: OriginalNativeHistorySnapshot, data: SelfOwnedNativeReceiptMembershipData) = roomAndRecovery.prepareReceiptMembershipDataAfterClosedRead(afterClose, data)
    override suspend fun openEmptyReceiptMembershipDataAfterCommittedInstallation(settlement: SelfOwnedNativeRoomSettlement): SelfOwnedNativeReceiptMembershipData = roomAndRecovery.openEmptyReceiptMembershipDataAfterCommittedInstallation(settlement)
    internal fun requireReceiptMembershipDataNative(candidate: SelfOwnedReceiptMembershipStore) = roomAndRecovery.requireReceiptMembershipDataNative(candidate)
    internal fun requireReceiptMembershipDataCleanupNative(candidate: SelfOwnedReceiptMembershipStore, token: Any) = roomAndRecovery.requireReceiptMembershipDataCleanupNative(candidate, token)
    internal fun requireReceiptMembershipParkedBeforeOriginalClose(storage: AndroidSelfOwnedHistoryReadStorage, identity: Any) = roomAndRecovery.requireReceiptMembershipParkedBeforeOriginalClose(storage, identity)
    internal fun retainHistoryRollbackPagerNative(candidate: AndroidSelfOwnedHistoryReadStorage.RollbackPager) = roomAndRecovery.retainHistoryRollbackPagerNative(candidate)
    internal fun historyRollbackPagerActuallyClosedNative(candidate: AndroidSelfOwnedHistoryReadStorage.RollbackPager, close: AndroidSelfOwnedHistoryReadStorage.ActualPagerClose) = roomAndRecovery.historyRollbackPagerActuallyClosedNative(candidate, close)
    override suspend fun requireUnborrowedRoomEntry(): Unit = roomAndRecovery.requireUnborrowedRoomEntry()
    override suspend fun <T> runRoomWork(block: suspend () -> T, discard: suspend (T) -> Unit): T = roomAndRecovery.runRoomWork(block, discard)
    suspend fun openRoomDriver(): AndroidSelfOwnedRoomDriver = roomAndRecovery.openRoomDriver()
    suspend fun finishRoomOpen(driver: AndroidSelfOwnedRoomDriver) = roomAndRecovery.finishRoomOpen(driver)
    override fun retainOriginalRoomClose(databaseIdentity: Any, closeActualRoom: () -> Unit) = roomAndRecovery.retainOriginalRoomClose(databaseIdentity, closeActualRoom)
    override suspend fun prepareActualRoomClose() = roomAndRecovery.prepareActualRoomClose()
    override suspend fun recoverOriginalRollbackPager(): Unit = roomAndRecovery.recoverOriginalRollbackPager()
    override suspend fun observePendingOrdinaryRoomSqlCut(): NativeHistoryPendingRoomSqlCut = roomAndRecovery.observePendingOrdinaryRoomSqlCut()
    override suspend fun readWitnessedPendingOrdinaryRoomChild(verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit): NativeHistoryWitnessedPendingChild? = roomAndRecovery.readWitnessedPendingOrdinaryRoomChild(verifyState)
    override suspend fun settleWitnessedPendingOrdinaryRoomChild(verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit, verifyClosedBody: (NativeHistoryWitnessedPendingChild) -> Unit): OriginalNativeHistorySnapshot? = roomAndRecovery.settleWitnessedPendingOrdinaryRoomChild(verifyState, verifyClosedBody)
    override suspend fun abandonUnsubmittedOrdinaryRoomChild(): OriginalNativeHistorySnapshot? = roomAndRecovery.abandonUnsubmittedOrdinaryRoomChild()
    internal fun requirePendingOrdinaryCommitWitnessNative(original: OriginalNativeHistorySnapshot, sequence: Long, headerDigest: PayloadDigest, bytes: ByteArray): PayloadDigest = roomAndRecovery.requirePendingOrdinaryCommitWitnessNative(original, sequence, headerDigest, bytes)
    override suspend fun beginRoomFrame(): SelfOwnedNativeRoomFrame = roomAndRecovery.beginRoomFrame()
    override suspend fun beginReadOnlyRoomFrame(): SelfOwnedNativeRoomFrame = roomAndRecovery.beginReadOnlyRoomFrame()
    override suspend fun captureBackupSnapshot(destinationPath: String): SelfOwnedNativeBackupCapture = roomAndRecovery.captureBackupSnapshot(destinationPath)
    override suspend fun beginApprovedCommandRoomFrame(operationId: DomainId): SelfOwnedNativeRoomFrame = roomAndRecovery.beginApprovedCommandRoomFrame(operationId)
    override suspend fun prepareRoomChild(frame: SelfOwnedNativeRoomFrame, child: NativeHistoryRecordedHeadV2, intent: NativeHistoryOriginalIntentV2, installation: SelfOwnedInstallationChild?, finalDeadline: NativeHistoryFinalDeadlineDeclaration?, protectedFinal: NativeHistoryProtectedFinalDeclaration?, businessPublications: NativeCompanyBusinessPublicationObservation?, businessPublicationDependencies: ByteArray?, ordinaryCommitEvidence: NativeOrdinaryCommitEvidenceV2?): Unit = roomAndRecovery.prepareRoomChild(frame, child, intent, installation, finalDeadline, protectedFinal, businessPublications, businessPublicationDependencies, ordinaryCommitEvidence)
    override fun captureRoomFinalDeadlineNow(frame: SelfOwnedNativeRoomFrame, finalWall: UtcInstant) = roomAndRecovery.captureRoomFinalDeadlineNow(frame, finalWall)
    override fun finishRoomFrameNow(frame: SelfOwnedNativeRoomFrame) = roomAndRecovery.finishRoomFrameNow(frame)
    override suspend fun settleRoomFrameAfterOuter(frame: SelfOwnedNativeRoomFrame): SelfOwnedNativeRoomSettlement = roomAndRecovery.settleRoomFrameAfterOuter(frame)
    override fun retainUnknownRoomFrame(frame: SelfOwnedNativeRoomFrame) = roomAndRecovery.retainUnknownRoomFrame(frame)
    override fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot): Unit = roomAndRecovery.admitOriginalRoomAfterClosedRead(afterClose)
    override fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot, data: SelfOwnedNativeReceiptMembershipData?) = roomAndRecovery.admitOriginalRoomAfterClosedRead(afterClose, data)
    override fun admitOriginalRoomAfterSettledCheckpointRead(delivery: SelfOwnedNativeCheckpointReadDelivery): Unit = roomAndRecovery.admitOriginalRoomAfterSettledCheckpointRead(delivery)
    override fun admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(delivery: SelfOwnedNativeCheckpointReadDelivery): Unit = roomAndRecovery.admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(delivery)
    override fun admitOriginalRoomAfterSettledCheckpointReadForOperational(delivery: SelfOwnedNativeCheckpointReadDelivery): Unit = roomAndRecovery.admitOriginalRoomAfterSettledCheckpointReadForOperational(delivery)
    override suspend fun prepareOriginalAcknowledgementRecovery(afterClose: OriginalNativeHistorySnapshot): Unit = roomAndRecovery.prepareOriginalAcknowledgementRecovery(afterClose)
    override suspend fun fenceOriginalPendingInstallation(): OriginalNativeHistorySnapshot = roomAndRecovery.fenceOriginalPendingInstallation()
    override suspend fun settleOriginalPendingInstallation(afterClose: OriginalNativeHistorySnapshot, child: SelfOwnedInstallationChild): OriginalNativeHistorySnapshot = roomAndRecovery.settleOriginalPendingInstallation(afterClose, child)

    // --- Company authority & device custody delegation ---
    override suspend fun readOriginalInstallationHumanReference(): LocalInstallationHumanReferenceV2 = companyAuthority.readOriginalInstallationHumanReference()
    override suspend fun readOriginalCompanyAuthority(): LocalCompanyAuthorityView = companyAuthority.readOriginalCompanyAuthority()
    override suspend fun prepareOriginalInstallation(snapshot: LocalBranchInstallationSnapshotV2): LocalCompanyInstallationAction = companyAuthority.prepareOriginalInstallation(snapshot)
    override suspend fun approveOriginalInstallation(action: LocalCompanyInstallationAction, headLogin: String, headSecret: CharArray): OriginalInstallationAttempt = companyAuthority.approveOriginalInstallation(action, headLogin, headSecret)
    override suspend fun armOriginalInstallation(attempt: OriginalInstallationAttempt): Unit = companyAuthority.armOriginalInstallation(attempt)
    override suspend fun observeOriginalInstallationCommit(attempt: OriginalInstallationAttempt): LocalInstallationCommitFactsV2 = companyAuthority.observeOriginalInstallationCommit(attempt)
    override suspend fun acknowledgeOriginalInstallation(): Unit = companyAuthority.acknowledgeOriginalInstallation()
    override suspend fun approveAdditionalBranchInstallation(snapshot: LocalBranchInstallationSnapshotV2, authorizer: AdditionalBranchInstallationAuthorizerV2, headLogin: String, headSecret: CharArray): OriginalInstallationAttempt = companyAuthority.approveAdditionalBranchInstallation(snapshot, authorizer, headLogin, headSecret)
    override suspend fun acknowledgeAdditionalBranchInstallation(authorizer: AdditionalBranchInstallationAuthorizerV2) = companyAuthority.acknowledgeAdditionalBranchInstallation(authorizer)
    override suspend fun originalTargetPublicKeyHex(): String = companyAuthority.originalTargetPublicKeyHex()
    override suspend fun originalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 = companyAuthority.originalCompanyRootIdentity()
    override suspend fun signInterBranchTransferCommit(message: ByteArray): ByteArray = companyAuthority.signInterBranchTransferCommit(message)
    override suspend fun originalLocalPeer(): LocalAuthenticatedPeer = employeeAndDeviceCustody.originalLocalPeer()
    internal fun requireOriginalDeviceAdmissionCensusNative(requested: LocalDevicePairingDefinition, original: OriginalNativeHistorySnapshot, dispatchAction: DomainId? = null) = employeeAndDeviceCustody.requireOriginalDeviceAdmissionCensusNative(requested, original, dispatchAction)
    internal fun requireDeviceReadmissionDefinitionNative(requested: LocalDevicePairingDefinition, original: OriginalNativeHistorySnapshot, suppliedSource: NativeDeviceReadmissionHistoryReadV1? = null, dispatchAction: DomainId? = null) = employeeAndDeviceCustody.requireDeviceReadmissionDefinitionNative(requested, original, suppliedSource, dispatchAction)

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
    fun requireAnchor(actual: AndroidSelfOwnedHistoryAnchor) { check(anchor === actual); owner.requireInitialCompanion(this) }
    fun requireSigning(actual: SelfOwnedOriginalSigning) { check(signing === actual); owner.requireInitialCompanion(this) }
}
