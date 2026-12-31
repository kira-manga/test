package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingTargetPhase
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Owns Target-side fresh device pairing ceremonies (target input/preparation, SDK identity
 * acquisition, challenge response, approved Master verification/recovery, unsigned continuation,
 * unlinked target reset, and target read/stage projection) for [LocalSetupCoordinator].
 */
internal class SetupFreshDeviceTargetCoordinator(private val host: SetupCoordinatorHost) {

    fun chooseFreshDeviceTarget() {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.CHOOSE_ROUTE)) {
            requireOriginal(host.native == null)
            setupOperation {
                val detectedRole = runCatching { host.services.inspectExistingLocalRoleState() }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE)
                withSetupLock(host.gate) {
                    host.existingLocalRoleEpoch += 1L
                    host.existingLocalRoleState = detectedRole
                }
                val saved = requireFreshPairingJournal().target()
                val original = LocalSetupFreshDeviceTargetOriginal()
                saved?.let { original.retainRecord(it) }
                host.freshTargetOriginal = original
                val blockedByMaster = detectedRole == com.ukkera.pos.app.setup.LocalSetupExistingRoleState.INCOMPLETE_MASTER ||
                    detectedRole == com.ukkera.pos.app.setup.LocalSetupExistingRoleState.ACTIVE_MASTER
                presentFreshTarget(
                    original,
                    if (saved == null && !blockedByMaster) LocalSetupFreshDevicePairingStage.TARGET_INPUT
                    else LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE,
                )
            }
        }
    }

    fun reviewFreshDeviceTarget(input: LocalSetupFreshDeviceTargetInput) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val original = requireNotNull(host.freshTargetOriginal)
            requireOriginal(
                host.native == null && host.view.freshDevicePairing?.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET &&
                    host.view.freshDevicePairing?.stage in setOf(
                        LocalSetupFreshDevicePairingStage.TARGET_INPUT,
                        LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW,
                    ) && !original.preparationEntered && original.record == null,
            )
            val copied = LocalSetupFreshDeviceTargetInput(input.scope, input.capabilities, input.appId, input.deviceName)
            requireOriginal(matchesReviewedTargetNamespace(copied))
            setupOperation {
                requireOriginal(requireFreshPairingJournal().target() == null)
                original.intentId = DomainId.random()
                original.input = copied
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW)
            }
        }
    }

    fun prepareFreshDeviceTarget(reviewId: DomainId) {
        host.start(LocalSetupWork.PREPARING_FRESH_DEVICE_TARGET, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val original = requireNotNull(host.freshTargetOriginal)
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(
                host.native == null && host.view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW &&
                    !original.preparationEntered && original.record == null,
            )
            val input = requireNotNull(original.input)
            val intentId = requireNotNull(original.intentId)
            requireOriginal(matchesReviewedTargetNamespace(input))
            setupOperation {
                val journal = requireFreshPairingJournal()
                requireOriginal(journal.target() == null)
                original.preparationEntered = true // A thrown force cannot re-arm this lifetime.
                original.retainRecord(journal.beginTarget(intentId, input.scope, input.capabilities, input.appId, input.deviceName))
                original.retainRecord(journal.markTargetPreparation(intentId))
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED)
                if (!freshPresentationOpen()) return@setupOperation
                val owner = host.ownership.acquireFreshTarget(original, input) ?: return@setupOperation
                if (freshTargetCurrent(owner, original)) readFreshTarget(owner, original)
            }
        }
    }

    fun inspectOriginalFreshDeviceTarget() {
        host.start(
            LocalSetupWork.READING_FRESH_DEVICE_PAIRING,
            setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.FRESH_DEVICE_PAIRING),
        ) {
            requireOriginal(host.native == null || host.native is FreshDeviceTarget)
            setupOperation {
                val saved = requireFreshPairingJournal().target()
                val original = host.freshTargetOriginal ?: LocalSetupFreshDeviceTargetOriginal().also { host.freshTargetOriginal = it }
                saved?.let { original.retainRecord(it) }
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE)
                val owner = (host.native as? FreshDeviceTarget) ?: host.ownership.acquireFreshTarget(original, null) ?: return@setupOperation
                if (freshTargetCurrent(owner, original)) readFreshTarget(owner, original)
            }
        }
    }

    fun acquireFreshDeviceSdkIdentity(reviewId: DomainId) {
        host.start(LocalSetupWork.ACQUIRING_FRESH_DEVICE_SDK, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget()
            val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(
                host.view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_KEY_READY &&
                    !original.sdkEntered && original.record != null,
            )
            val input = requireNotNull(original.input)
            val intentId = requireNotNull(original.intentId)
            requireOriginal(matchesReviewedTargetNamespace(input))
            setupOperation {
                if (!readFreshTarget(owner, original)) return@setupOperation
                requireOriginal(original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY && !original.sdkEntered)
                if (!freshTargetEffectCurrent(owner, original)) return@setupOperation
                original.sdkEntered = true
                original.retainRecord(requireFreshPairingJournal().markTargetSdkAttempt(intentId))
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED)
                if (!freshTargetEffectCurrent(owner, original)) return@setupOperation
                when (val result = owner.value.acquireSdkIdentity(AppId(input.appId), input.deviceName)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (freshTargetCurrent(owner, original)) {
                        original.retainIdentity(result.value)
                        original.retainRecord(requireFreshPairingJournal().retainTargetSdkIdentity(intentId, result.value))
                        readFreshTarget(owner, original)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (freshTargetCurrent(owner, original)) {
                        freshTargetFailure(original, result.reason)
                    }
                }
            }
        }
    }

    fun verifyApprovedPairingMaster(reviewId: DomainId) {
        host.start(LocalSetupWork.VERIFYING_APPROVED_PAIRING_MASTER, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget()
            val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            val transfer = requireNotNull(original.masterTransfer)
            requireOriginal(!original.masterImportEntered && original.verifiedMaster == null)
            setupOperation {
                if (!readFreshTarget(owner, original)) return@setupOperation
                requireOriginal(original.possession != null && transfer.originalActionId == original.responseActionId)
                if (!freshTargetEffectCurrent(owner, original)) return@setupOperation
                original.masterImportEntered = true
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED)
                when (val result = owner.value.importApprovedMaster(transfer)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> {
                        if (!freshTargetCurrent(owner, original)) return@setupOperation
                        original.retainVerifiedMaster(result.value)
                        presentFreshTarget(original, freshTargetStage(original))
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                        if (freshTargetCurrent(owner, original)) {
                            presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED)
                            freshDocumentFailure(result.reason.toSetupProblem())
                        }
                    }
                }
            }
        }
    }

    fun recoverApprovedPairingMaster(reviewId: DomainId) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget()
            val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            setupOperation {
                if (!readFreshTarget(owner, original)) return@setupOperation
                val actionId = requireNotNull(original.responseActionId)
                when (val result = owner.value.recoverApprovedMaster(actionId)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> {
                        if (!freshTargetCurrent(owner, original)) return@setupOperation
                        original.retainVerifiedMaster(result.value)
                        presentFreshTarget(original, freshTargetStage(original))
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                        if (freshTargetCurrent(owner, original)) freshDocumentFailure(result.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    fun respondFreshDeviceChallenge(reviewId: DomainId) {
        host.start(LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget()
            val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(
                host.view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_CHALLENGE_REVIEW &&
                    !original.responseEntered && original.record != null,
            )
            val challenge = requireNotNull(original.challenge)
            val intentId = requireNotNull(original.intentId)
            requireFreshRpcNamespace(requireNotNull(original.identity), targetCompositionProfile(owner.value))
            setupOperation {
                if (!readFreshTarget(owner, original)) return@setupOperation
                requireFreshChallengeIdentity(challenge, requireNotNull(original.identity))
                requireOriginal(!original.responseEntered)
                if (!freshTargetEffectCurrent(owner, original)) return@setupOperation
                original.responseEntered = true
                if (original.responseCycle == 0) original.retainRecord(requireFreshPairingJournal().markTargetResponse(intentId, challenge))
                else {
                    requireOriginal(original.continuationConfirmed)
                    requireFreshPairingJournal().markSuccessorTargetResponse(intentId, challenge)
                    original.retainCycles(requireFreshPairingJournal().responseCycles(intentId))
                }
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED)
                if (!freshTargetEffectCurrent(owner, original)) return@setupOperation
                when (val result = owner.value.respond(challenge)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (freshTargetCurrent(owner, original)) {
                        original.retainPossession(result.value)
                        if (original.responseCycle == 0) {
                            original.retainRecord(requireFreshPairingJournal().retainTargetPossession(intentId, result.value))
                        } else {
                            requireFreshPairingJournal().retainSuccessorTargetPossession(intentId, result.value)
                            original.retainCycles(requireFreshPairingJournal().responseCycles(intentId))
                        }
                        readFreshTarget(owner, original)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (freshTargetCurrent(owner, original)) {
                        freshTargetFailure(original, result.reason)
                    }
                }
            }
        }
    }

    fun continueUnsignedDevicePairing(reviewId: DomainId) {
        host.start(LocalSetupWork.CONTINUING_UNSIGNED_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = requireFreshTarget()
            val original = owner.original
            requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.FRESH_TARGET)
            requireOriginal(
                host.view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW &&
                    !original.continuationAttempted,
            )
            val certificate = requireNotNull(original.retirement)
            val intentId = requireNotNull(original.intentId)
            requireFreshRpcNamespace(requireNotNull(original.identity), targetCompositionProfile(owner.value))
            setupOperation {
                if (!readFreshTarget(owner, original)) return@setupOperation
                requireOriginal(original.retirement === certificate && (!original.responseEntered || original.possession != null))
                val responseId = requireNotNull(original.reference?.originalResponseId)
                if (!freshTargetEffectCurrent(owner, original)) return@setupOperation
                val journal = requireFreshPairingJournal()
                journal.markTargetContinuation(intentId, certificate, responseId)
                original.retainCycles(journal.responseCycles(intentId))
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED)
                if (!freshTargetEffectCurrent(owner, original)) return@setupOperation
                when (val continued = owner.value.beginAfterKnownUnsigned(certificate)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (freshTargetCurrent(owner, original)) {
                        journal.retainTargetContinuation(intentId, certificate, continued.value)
                        original.retainCycles(journal.responseCycles(intentId))
                        original.retainReference(continued.value)
                        readFreshTarget(owner, original)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (freshTargetCurrent(owner, original)) {
                        freshTargetFailure(original, continued.reason)
                    }
                }
            }
        }
    }

    fun resetUnlinkedFreshDeviceTarget() {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(
                selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET &&
                    host.view.lan.status == LocalSetupLanStatus.NOT_ATTACHED &&
                    selected.verifiedMaster == null &&
                    host.view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED,
            )
            withSetupLock(host.gate) { host.lanPairing.stopLanPairingCourierLocked() }
            setupOperation {
                val owner = host.native as? FreshDeviceTarget
                if (owner != null) {
                    host.ownership.closeNativeOwner(owner)
                }
                if (!host.continueWork() || host.native != null || host.view.problem == LocalSetupProblem.CLOSE_UNCONFIRMED) {
                    return@setupOperation
                }
                val nativePurged = runCatching { host.services.purgeUnlinkedFreshDeviceTarget() }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(false)
                val intentsPurged = if (nativePurged) {
                    runCatching { host.freshDevicePairingIntents?.clearUnlinkedTarget() == true }.getOrDefault(false)
                } else {
                    false
                }
                PosDiag.info(
                    component = "setup.pairing",
                    event = "reset_unlinked_fresh_target",
                    fields = mapOf(
                        "nativePurged" to nativePurged.toString(),
                        "intentsPurged" to intentsPurged.toString(),
                    ),
                )
                if (!host.continueWork()) return@setupOperation
                if (nativePurged && intentsPurged) {
                    val fresh = LocalSetupFreshDeviceTargetOriginal()
                    host.freshTargetOriginal = fresh
                    presentFreshTarget(fresh, LocalSetupFreshDevicePairingStage.TARGET_INPUT)
                } else {
                    // Linked device or platform refused purge — preserve safety and return cleanly to route choice.
                    host.change { it.copy(phase = LocalSetupPhase.CHOOSE_ROUTE, freshDevicePairing = null, problem = null) }
                }
            }
        }
    }

    fun refreshExistingLocalRoleState() {
        val capturedEpoch = withSetupLock(host.gate) {
            if (host.retiring ||
                host.view.locked ||
                host.view.phase == LocalSetupPhase.CLOSING ||
                host.view.phase == LocalSetupPhase.CLOSED ||
                (host.native as? FreshDeviceTarget)?.lanTransferEntered == true ||
                host.lanAttachment != null
            ) {
                return@withSetupLock null
            }
            host.existingLocalRoleEpoch += 1L
            host.existingLocalRoleEpoch
        } ?: return
        host.scope.launch {
            val detected = runCatching { host.services.inspectExistingLocalRoleState() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE)
            withSetupLock(host.gate) {
                if (host.existingLocalRoleEpoch == capturedEpoch &&
                    !host.retiring &&
                    !host.view.locked &&
                    host.view.phase != LocalSetupPhase.CLOSING &&
                    host.view.phase != LocalSetupPhase.CLOSED &&
                    (host.native as? FreshDeviceTarget)?.lanTransferEntered != true &&
                    host.lanAttachment == null &&
                    host.existingLocalRoleState != detected
                ) {
                    host.existingLocalRoleState = detected
                    host.publishLocked()
                }
            }
        }
    }

    fun resetLocalDeviceRole(allowActiveReset: Boolean, openClientAfter: Boolean) {
        host.start(
            LocalSetupWork.READING_FRESH_DEVICE_PAIRING,
            LocalSetupPhase.entries.toSet(),
        ) {
            withSetupLock(host.gate) {
                host.existingLocalRoleEpoch += 1L
                host.lanPairing.stopLanPairingCourierLocked()
            }
            setupOperation {
                val activeLan = withSetupLock(host.gate) { host.lanAttachment }
                if (activeLan != null) {
                    runCatching { host.lanAttachmentCoordinator.closeLanOwned(activeLan) }
                        .onFailure { if (it is CancellationException) throw it }
                }
                val lanCloseUnconfirmed = withSetupLock(host.gate) {
                    host.view.problem == LocalSetupProblem.CLOSE_UNCONFIRMED
                }
                if (!host.continueWork() || lanCloseUnconfirmed) {
                    PosDiag.warn(
                        component = "setup.role_reset",
                        event = "aborted_lan_close_unconfirmed",
                        fields = mapOf("allowActiveReset" to allowActiveReset.toString()),
                    )
                    return@setupOperation
                }
                val activeNative = withSetupLock(host.gate) { host.native }
                if (activeNative != null) {
                    host.ownership.closeNativeOwner(activeNative)
                }
                val hasUnobservedClose = withSetupLock(host.gate) {
                    host.native != null || host.acquisitionCloseUnobserved || host.view.problem == LocalSetupProblem.CLOSE_UNCONFIRMED
                }
                if (!host.continueWork() || hasUnobservedClose) {
                    PosDiag.warn(
                        component = "setup.role_reset",
                        event = "aborted_handle_open",
                        fields = mapOf(
                            "allowActiveReset" to allowActiveReset.toString(),
                            "hasNative" to (host.native != null).toString(),
                        ),
                    )
                    return@setupOperation
                }
                val resetOk = runCatching { host.services.resetLocalDeviceRole(allowActiveReset) }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(false)
                val postState = runCatching { host.services.inspectExistingLocalRoleState() }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE)
                PosDiag.info(
                    component = "setup.role_reset",
                    event = if (resetOk) "completed" else "refused",
                    fields = mapOf(
                        "allowActiveReset" to allowActiveReset.toString(),
                        "openClientAfter" to openClientAfter.toString(),
                        "postState" to postState.name,
                    ),
                )
                if (!host.continueWork()) return@setupOperation
                if (resetOk) {
                    runCatching { host.freshDevicePairingIntents?.clearUnlinkedTarget() }
                    withSetupLock(host.gate) {
                        host.existingLocalRoleEpoch += 1L
                        host.existingLocalRoleState = postState
                        host.foundingAction = null
                        host.branchAction = null
                        host.retainedPreparation = null
                        host.freshTargetOriginal = null
                        host.retainedReadmissionOriginal = null
                        host.lanAttachment = null
                        host.selfRegistration.clearClientStateLocked()
                        host.quickStore.clearCachedStateLocked()
                    }
                    if (openClientAfter && host.services.compositionProfile != null) {
                        val fresh = LocalSetupFreshDeviceTargetOriginal()
                        host.freshTargetOriginal = fresh
                        presentFreshTarget(fresh, LocalSetupFreshDevicePairingStage.TARGET_INPUT)
                    } else {
                        host.change {
                            LocalSetupView(
                                phase = LocalSetupPhase.CHOOSE_ROUTE,
                                existingLocalRoleState = postState,
                            )
                        }
                    }
                } else {
                    withSetupLock(host.gate) {
                        host.existingLocalRoleEpoch += 1L
                        host.existingLocalRoleState = postState
                        host.problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
                    }
                }
            }
        }
    }

    fun requireFreshPairingJournal(): LocalFreshDevicePairingIntents = checkNotNull(host.freshDevicePairingIntents)

    fun requireFreshTarget(): FreshDeviceTarget = (host.native as? FreshDeviceTarget)?.also {
        requireOriginal(freshTargetCurrent(it, it.original))
    } ?: throw SetupOriginalRequired()

    fun requireFreshReview(reviewId: DomainId, role: LocalSetupFreshDevicePairingRole) {
        requireOriginal(host.view.freshDevicePairing?.let { it.reviewId == reviewId && it.role == role } == true)
    }

    fun freshPresentationOpen(): Boolean = withSetupLock(host.gate) {
        !host.retiring && !host.view.locked && host.view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING
    }

    fun freshTargetCurrent(owner: FreshDeviceTarget, original: LocalSetupFreshDeviceTargetOriginal): Boolean =
        withSetupLock(host.gate) {
            !host.retiring && !owner.lanTransferEntered && host.native === owner &&
                owner.original === original && host.freshTargetOriginal === original
        }

    fun freshTargetEffectCurrent(owner: FreshDeviceTarget, original: LocalSetupFreshDeviceTargetOriginal): Boolean =
        freshTargetCurrent(owner, original) && freshPresentationOpen()

    fun compositionProfile(): LocalCompositionSdkProfileV1 =
        host.services.compositionProfile ?: throw SetupOriginalRequired()

    fun targetCompositionProfile(owner: LocalSetupFreshDeviceTarget): LocalCompositionSdkProfileV1 {
        val profile = owner.compositionProfile ?: throw SetupOriginalRequired()
        requireOriginal(profile == compositionProfile())
        return profile
    }

    fun matchesReviewedTargetNamespace(input: LocalSetupFreshDeviceTargetInput): Boolean =
        input.appId == compositionProfile().appId(input.scope).value

    fun requireFreshRpcNamespace(
        identity: LocalDevicePairingSdkIdentityV2,
        profile: LocalCompositionSdkProfileV1 = compositionProfile(),
    ) {
        requireOriginal(identity.appId == profile.appId(identity.target.admission.scope))
    }

    suspend fun readFreshTarget(
        owner: FreshDeviceTarget,
        original: LocalSetupFreshDeviceTargetOriginal,
        readPossession: Boolean = true,
    ): Boolean {
        if (!freshTargetCurrent(owner, original)) return false
        val journal = requireFreshPairingJournal()
        journal.target()?.let { original.retainRecord(it); original.retainCycles(journal.responseCycles(it.identity.intentId)) }
        if (original.responseCycle > 0 && !original.continuationConfirmed) {
            // Detached original identity DATA may be re-read even when allocation is unresolved.
            when (val descriptor = owner.value.descriptor()) {
                is LocalSetupFreshDeviceTargetResult.Value -> {
                    if (!freshTargetCurrent(owner, original)) return false
                    original.retainDescriptor(descriptor.value)
                }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> { freshTargetFailure(original, descriptor.reason); return false }
            }
            when (val sdk = owner.value.recoverSdkIdentity()) {
                is LocalSetupFreshDeviceTargetResult.Value -> {
                    if (!freshTargetCurrent(owner, original)) return false
                    original.retainIdentity(sdk.value)
                }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> { freshTargetFailure(original, sdk.reason); return false }
            }
            val certificate = original.retainedContinuationCertificate
            if (certificate == null) {
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED)
                return false
            }
            when (val recovery = owner.value.recoverAfterKnownUnsigned(certificate)) {
                is LocalSetupFreshDeviceTargetResult.Value -> {
                    if (!freshTargetCurrent(owner, original)) return false
                    val intentId = requireNotNull(original.intentId)
                    journal.retainTargetContinuation(intentId, certificate, recovery.value)
                    original.retainCycles(journal.responseCycles(intentId))
                    original.retainReference(recovery.value)
                }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                    if (freshTargetCurrent(owner, original)) freshTargetFailure(original, recovery.reason)
                    return false
                }
            }
        }
        when (val read = owner.value.original()) {
            is LocalSetupFreshDeviceTargetResult.Value -> {
                if (!freshTargetCurrent(owner, original)) return false
                // A later explicit readmission appends its own response. The installed
                // Client still owns the credential/journal allocation of this exact
                // previously imported original, not the newest target response.
                val expectedAction = original.responseActionId
                val reference = if (expectedAction != null && read.value.originalPairingActionId != null &&
                    read.value.originalPairingActionId != expectedAction) {
                    when (val retained = owner.value.recoverApprovedReference(expectedAction)) {
                        is LocalSetupFreshDeviceTargetResult.Value -> retained.value
                        is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                            if (freshTargetCurrent(owner, original)) freshTargetFailure(original, retained.reason)
                            return false
                        }
                    }
                } else read.value
                if (!freshTargetCurrent(owner, original)) return false
                requireOriginal(
                    original.responseCycle > 0 || reference.phase !in setOf(
                        LocalDevicePairingTargetPhase.RESPONSE_ALLOCATION_SIGNING_INTENT,
                        LocalDevicePairingTargetPhase.RESPONSE_ALLOCATION_READY,
                    ),
                )
                original.retainReference(reference)
                original.record?.takeIf { it.preparationAttempted }?.let {
                    original.retainRecord(requireFreshPairingJournal().retainTargetReference(it.identity.intentId, reference))
                }
            }
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                return false
            }
        }
        when (val read = owner.value.descriptor()) {
            is LocalSetupFreshDeviceTargetResult.Value -> {
                if (!freshTargetCurrent(owner, original)) return false
                original.retainDescriptor(read.value)
            }
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                return false
            }
        }
        if (!original.sdkEntered) {
            presentFreshTarget(
                original,
                if (original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY) {
                    LocalSetupFreshDevicePairingStage.TARGET_KEY_READY
                } else {
                    LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED
                },
            )
            return original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY
        }
        when (val read = owner.value.recoverSdkIdentity()) {
            is LocalSetupFreshDeviceTargetResult.Value -> {
                if (!freshTargetCurrent(owner, original)) return false
                original.retainIdentity(read.value)
                original.record?.let {
                    requireOriginal(it.sdkAttempted)
                    original.retainRecord(requireFreshPairingJournal().retainTargetSdkIdentity(it.identity.intentId, read.value))
                }
            }
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                return false
            }
        }
        if (original.responseEntered) {
            if (!readPossession) {
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED)
                return true
            }
            val actionId = original.responseActionId
            if (actionId == null) {
                presentFreshTarget(original, LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED)
                return false
            }
            when (val read = owner.value.recoverPossession(actionId)) {
                is LocalSetupFreshDeviceTargetResult.Value -> {
                    if (!freshTargetCurrent(owner, original)) return false
                    original.retainPossession(read.value)
                    original.record?.let {
                        if (original.responseCycle == 0 && it.responseActionId != null) {
                            original.retainRecord(journal.retainTargetPossession(it.identity.intentId, read.value))
                        } else if (original.responseCycle > 0) {
                            journal.retainSuccessorTargetPossession(it.identity.intentId, read.value)
                            original.retainCycles(journal.responseCycles(it.identity.intentId))
                        }
                    }
                    presentFreshTarget(original, freshTargetStage(original))
                }
                is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                    if (freshTargetCurrent(owner, original)) freshTargetFailure(original, read.reason)
                    return false
                }
            }
        } else presentFreshTarget(original, freshTargetStage(original))
        return freshTargetCurrent(owner, original)
    }

    fun freshTargetStage(original: LocalSetupFreshDeviceTargetOriginal): LocalSetupFreshDevicePairingStage = when {
        original.continuationAttempted || original.responseCycle > 0 && !original.continuationConfirmed ->
            LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED
        original.retirement != null -> LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW
        original.verifiedMaster != null -> LocalSetupFreshDevicePairingStage.TARGET_MASTER_VERIFIED
        original.masterImportEntered -> LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED
        original.masterTransfer != null -> LocalSetupFreshDevicePairingStage.TARGET_MASTER_REVIEW
        original.responseEntered -> if (original.possession != null) LocalSetupFreshDevicePairingStage.TARGET_POSSESSION_READY
        else LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED
        original.identity != null -> if (original.challenge != null) LocalSetupFreshDevicePairingStage.TARGET_CHALLENGE_REVIEW
        else if (original.continuationConfirmed) LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_READY
        else LocalSetupFreshDevicePairingStage.SDK_IDENTITY_READY
        original.sdkEntered -> LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED
        original.descriptor != null && original.reference?.phase == LocalDevicePairingTargetPhase.KEY_READY ->
            LocalSetupFreshDevicePairingStage.TARGET_KEY_READY
        original.preparationEntered -> LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED
        original.input != null -> LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW
        else -> LocalSetupFreshDevicePairingStage.TARGET_INPUT
    }

    fun presentFreshTarget(original: LocalSetupFreshDeviceTargetOriginal, stage: LocalSetupFreshDevicePairingStage) =
        host.change {
            it.copy(
                phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                freshDevicePairing = original.projection(stage),
                retainedReadmission = null,
                problem = null,
            )
        }

    fun freshTargetFailure(original: LocalSetupFreshDeviceTargetOriginal, reason: SelfOwnedInstallationFailureV1) =
        host.change {
            val stage = when {
                original.continuationAttempted || original.responseCycle > 0 && !original.continuationConfirmed ->
                    LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED
                original.responseEntered -> LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED
                original.sdkEntered -> LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED
                original.preparationEntered -> LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED
                else -> LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE
            }
            it.copy(
                phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                freshDevicePairing = original.projection(stage),
                problem = reason.toSetupProblem(),
            )
        }

    fun freshDocumentFailure(problem: LocalSetupProblem) = host.change {
        it.copy(problem = problem, freshDevicePairing = it.freshDevicePairing?.copy(reviewId = DomainId.random()))
    }
}
