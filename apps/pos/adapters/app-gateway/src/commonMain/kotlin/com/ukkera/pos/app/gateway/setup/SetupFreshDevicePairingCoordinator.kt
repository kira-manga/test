package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupDeviceReadmissionSelection
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentOutcome
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingProfileV1
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.types.DomainId

/**
 * Owns Master-side fresh device pairing ceremonies (open, begin, readmission start, challenge
 * preparation, possession proof, unsigned retirement, admission handoff, document import/export,
 * recovery, and close) for [LocalSetupCoordinator].
 */
internal class SetupFreshDevicePairingCoordinator(private val host: SetupCoordinatorHost) {

    internal class FreshMasterInventory(
        val records: List<LocalFreshDevicePairingIntents.MasterRecord>,
        val originals: List<LocalDevicePairingReference>,
        val blockedRequestId: DomainId?,
    )

    fun openFreshDevicePairing() {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING,
            setOf(LocalSetupPhase.INSTALLATION_RETAINED, LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            setupOperation {
                val inventory = freshMasterInventory(target, client) ?: return@setupOperation
                val selected = target.freshPairingOriginal
                val requestId = selected?.takeIf { it.preparationEntered || it.record != null }?.requestId
                    ?: inventory.blockedRequestId ?: inventory.records.singleOrNull()?.identity?.requestId
                if (requestId != null) inspectFreshMaster(target, client, requestId, inventory)
                else {
                    val original = selected ?: LocalSetupFreshDeviceMasterOriginal(
                        host.deviceAdmission.deviceAdmissionContext(target), DomainId.random()).also { target.freshPairingOriginal = it }
                    presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT, inventory)
                }
            }
        }
    }

    fun beginDeviceReadmission(deviceId: DomainId, mode: LocalDeviceReadmissionModeV1) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING,
            setOf(LocalSetupPhase.DEVICE_ADMISSION, LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            setupOperation {
                val inventory = freshMasterInventory(target, client) ?: return@setupOperation
                requireFreshMasterCanBegin(target, client, inventory)
                val nativeOriginals = client.retainedDevicePairings()
                requireOriginal(nativeOriginals is LocalCompanyAuthorityResult.Value && nativeOriginals.value.any { it.deviceId == deviceId })
                val selection = LocalSetupDeviceReadmissionSelection(deviceId, mode)
                val original = LocalSetupFreshDeviceMasterOriginal(host.deviceAdmission.deviceAdmissionContext(target), DomainId.random(), selection)
                target.freshPairingOriginal = original
                withSetupLock(host.gate) { host.lanPairing.stopLanPairingCourierLocked() }
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT, inventory)
            }
        }
    }

    fun beginFreshDevicePairing() {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            setupOperation {
                val inventory = freshMasterInventory(target, client) ?: return@setupOperation
                requireFreshMasterCanBegin(target, client, inventory)
                target.freshPairingOriginal?.let {
                    requireOriginal(!it.preparationEntered && it.record == null || it.requestId in target.confirmedFreshPairingRequests)
                }
                val original = LocalSetupFreshDeviceMasterOriginal(host.deviceAdmission.deviceAdmissionContext(target), DomainId.random())
                target.freshPairingOriginal = original
                withSetupLock(host.gate) { host.lanPairing.stopLanPairingCourierLocked() }
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT, inventory)
            }
        }
    }

    fun inspectFreshDevicePairing(originalRequestId: DomainId) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            setupOperation {
                withSetupLock(host.gate) { if (target.freshPairingOriginal?.requestId != originalRequestId) host.lanPairing.stopLanPairingCourierLocked() }
                inspectFreshMaster(target, client, originalRequestId)
            }
        }
    }

    fun prepareFreshDeviceChallenge(reviewId: DomainId) {
        host.start(LocalSetupWork.PREPARING_FRESH_DEVICE_CHALLENGE, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            host.freshDeviceTarget.requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(host.view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW &&
                !original.preparationEntered && original.record == null)
            val identity = requireNotNull(original.identity)
            requireOriginal(identity.appId == host.freshDeviceTarget.compositionProfile().appId(original.context.scope))
            setupOperation {
                val inventory = freshMasterInventory(target, client) ?: return@setupOperation
                requireFreshMasterCanBegin(target, client, inventory)
                if (!freshMasterEffectCurrent(target, client, original)) return@setupOperation
                val readmission = original.readmission?.let { selected ->
                    when (val data = client.prepareDeviceReadmissionData(original.requestId, selected.retiredDeviceId, identity, selected.mode)) {
                        is LocalCompanyAuthorityResult.Value -> data.value.also { input ->
                            requireOriginal(input.mode == selected.mode && input.retiredAdmission.deviceId == selected.retiredDeviceId &&
                                input.request.requestId == original.requestId && sameFreshIdentity(input.sdkIdentity, identity))
                        }
                        is LocalCompanyAuthorityResult.Unavailable -> { freshMasterFailure(original, data); return@setupOperation }
                    }
                }
                if (!freshMasterEffectCurrent(target, client, original)) return@setupOperation
                original.preparationEntered = true
                val journal = host.freshDeviceTarget.requireFreshPairingJournal()
                original.retainRecord(journal.beginMaster(original.context, original.requestId, identity, original.readmission))
                original.retainRecord(journal.markMasterPreparation(original.context, original.requestId))
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_PREPARATION_UNRESOLVED, inventory)
                if (!freshMasterEffectCurrent(target, client, original)) return@setupOperation
                when (val result = if (readmission == null) client.prepareSdkBoundDevicePairing(original.requestId, identity)
                    else client.prepareDeviceReadmission(readmission)) {
                    is LocalCompanyAuthorityResult.Value -> if (freshMasterCurrent(target, client, original)) {
                        val prepared = result.value
                        original.retainAction(prepared)
                        val retained = journal.retainMasterAction(original.context, original.requestId, prepared)
                        original.retainRecord(retained)
                        if (readmission == null) {
                            requireOriginal(prepared.phase == LocalDevicePairingPhase.PREPARED && prepared.possession == null &&
                                host.deviceAdmission.isSdkBoundDeviceAdmissionOriginal(target, prepared))
                            if (!freshMasterCurrent(target, client, original)) return@setupOperation
                            // Publish the exact unsigned native result from this call. The
                            // separate Export action still re-reads the retained original.
                            original.nativeConfirmed = true
                            presentFreshMaster(original, freshMasterStage(original),
                                FreshMasterInventory(inventory.records + retained, inventory.originals, blockedRequestId = original.requestId))
                        } else inspectFreshMaster(target, client, original.requestId)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (freshMasterCurrent(target, client, original)) freshMasterFailure(original, result)
                }
            }
        }
    }

    fun importFreshDeviceIdentity(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.SDK_IDENTITY)
    fun importFreshDeviceChallenge(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.CHALLENGE)
    fun importFreshDevicePossession(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.POSSESSION)
    fun importApprovedPairingMaster(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.APPROVED_MASTER)
    fun importUnsignedDevicePairingRetirement(reviewId: DomainId): Unit = importFreshDocument(reviewId, LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT)

    private fun importFreshDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) {
        host.start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId)
            val documents = requireNotNull(host.pairingDocuments)
            if (kind == LocalSetupPairingDocumentKind.CHALLENGE || kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT ||
                kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) {
                val owner = host.freshDeviceTarget.requireFreshTarget(); val original = owner.original
                requireOriginal(selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET && original.identity != null)
                setupOperation {
                    if (kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) {
                        requireOriginal(!original.continuationAttempted)
                        if (!host.freshDeviceTarget.readFreshTarget(owner, original)) return@setupOperation
                        requireOriginal(original.possession != null)
                    }
                    val result = documents.importDocument(kind) { host.freshDeviceTarget.freshTargetCurrent(owner, original) }
                    if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                    when (result) {
                        is LocalSetupPairingDocumentImportResult.Completed -> {
                            if (!retainImportedFreshDocument(result, kind) { bytes ->
                                if (kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT) original.retainRetirement(LocalDevicePairingUnsignedRetirement.decode(bytes))
                                else if (kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) original.retainMasterTransfer(LocalDevicePairingMasterTransfer.decode(bytes))
                                else {
                                    requireOriginal(!original.continuationAttempted && (original.responseCycle == 0 || original.continuationConfirmed))
                                    original.retainChallenge(LocalDevicePairingChallenge.decode(bytes))
                                }
                            }) return@setupOperation
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.IMPORTED, result.byteCount)
                            host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                        }
                        LocalSetupPairingDocumentImportResult.Cancelled -> {
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
                            host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                        }
                        is LocalSetupPairingDocumentImportResult.Unavailable -> host.freshDeviceTarget.freshDocumentFailure(result.problem)
                    }
                }
            } else {
                val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.freshPairingOriginal)
                requireOriginal(selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER &&
                    (kind != LocalSetupPairingDocumentKind.POSSESSION || original.action != null))
                setupOperation {
                    val result = documents.importDocument(kind) { freshMasterCurrent(target, client, original) }
                    if (!freshMasterCurrent(target, client, original)) return@setupOperation
                    when (result) {
                        is LocalSetupPairingDocumentImportResult.Completed -> {
                            if (!retainImportedFreshDocument(result, kind) { bytes ->
                                when (kind) {
                                    LocalSetupPairingDocumentKind.SDK_IDENTITY -> original.retainIdentity(LocalDevicePairingSdkIdentityV2.decode(bytes))
                                    LocalSetupPairingDocumentKind.POSSESSION -> original.retainPossession(LocalDevicePairingPossession.decode(bytes))
                                    LocalSetupPairingDocumentKind.CHALLENGE, LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT,
                                    LocalSetupPairingDocumentKind.APPROVED_MASTER -> throw SetupOriginalRequired()
                                }
                            }) return@setupOperation
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.IMPORTED, result.byteCount)
                            presentFreshMaster(original, freshMasterStage(original))
                        }
                        LocalSetupPairingDocumentImportResult.Cancelled -> {
                            original.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
                            presentFreshMaster(original, freshMasterStage(original))
                        }
                        is LocalSetupPairingDocumentImportResult.Unavailable -> host.freshDeviceTarget.freshDocumentFailure(result.problem)
                    }
                }
            }
        }
    }

    fun retainImportedFreshDocument(
        result: LocalSetupPairingDocumentImportResult.Completed, expected: LocalSetupPairingDocumentKind, retain: (ByteArray) -> Unit,
    ): Boolean {
        val bytes = result.copyBytes()
        return try {
            requireOriginal(result.kind == expected && bytes.size in 1..expected.maximumBytes)
            retain(bytes); true
        } catch (failure: Exception) {
            PosDiag.warn("setup.pairing", "imported_document_rejected",
                fields = mapOf("expected" to expected.name, "actual" to result.kind.name, "bytes" to bytes.size.toString()),
                error = failure)
            host.freshDeviceTarget.freshDocumentFailure(LocalSetupProblem.INVALID_INPUT); false
        } finally { bytes.fill(0) }
    }

    fun proveFreshDeviceTarget(reviewId: DomainId) {
        host.start(LocalSetupWork.PROVING_FRESH_DEVICE_TARGET, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            host.freshDeviceTarget.requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(host.view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.MASTER_POSSESSION_REVIEW &&
                !original.proofEntered && original.record != null)
            val possession = requireNotNull(original.possession)
            host.freshDeviceTarget.requireFreshRpcNamespace(requireNotNull(original.identity))
            setupOperation {
                if (!readFreshMasterAction(target, client, original)) return@setupOperation
                requireOriginal(original.action?.phase == LocalDevicePairingPhase.PREPARED && !original.proofEntered)
                requireFreshPossession(requireNotNull(original.action).challenge, possession)
                if (!freshMasterEffectCurrent(target, client, original)) return@setupOperation
                original.proofEntered = true; original.nativeConfirmed = false
                original.retainRecord(host.freshDeviceTarget.requireFreshPairingJournal().markMasterProof(original.context, original.requestId, possession))
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED)
                if (!freshMasterEffectCurrent(target, client, original)) return@setupOperation
                when (val result = client.proveDevicePairingTarget(requireNotNull(original.action), possession)) {
                    is LocalCompanyAuthorityResult.Value -> if (freshMasterCurrent(target, client, original)) {
                        original.retainAction(result.value)
                        requireOriginal(result.value.phase == LocalDevicePairingPhase.TARGET_PROVED &&
                            result.value.possession?.let { sameFreshPossession(it, possession) } == true)
                        // Only another actual retained-original review publishes handoff eligibility.
                        inspectFreshMaster(target, client, original.requestId)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (freshMasterCurrent(target, client, original)) freshMasterFailure(original, result)
                }
            }
        }
    }

    fun reviewUnsignedDevicePairingRetirement(reviewId: DomainId) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            host.freshDeviceTarget.requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            setupOperation {
                if (!readFreshMasterAction(target, client, original)) return@setupOperation
                requireUnsignedRetirementCandidate(target, client, original)
                original.retirementReview = true
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW)
            }
        }
    }

    private suspend fun requireUnsignedRetirementCandidate(
        target: Target, client: LocalSetupClient, original: LocalSetupFreshDeviceMasterOriginal,
    ) {
        requireOriginal(original.nativeConfirmed && !original.retirementEntered &&
            original.action?.phase in setOf(LocalDevicePairingPhase.PREPARED, LocalDevicePairingPhase.TARGET_PROVED))
        val inventory = host.deviceAdmission.deviceAdmissionInventory(target, client) ?: throw SetupOriginalRequired()
        requireOriginal(freshMasterEffectCurrent(target, client, original))
        // Do not reinterpret head/admission uncertainty as pairing retirement or no effect.
        requireOriginal(inventory.records.none {
            it.identity.actionId == original.action?.originalActionId && (it.headAttempted || it.admissionAttempted)
        } && target.deviceAdmissionOriginal?.let { it.actionId != original.action?.originalActionId || !it.unresolvedAttempt } != false)
        requireOriginal(host.deviceAdmission.blockedDeviceAdmission(target, inventory) == null)
    }

    fun retireUnsignedDevicePairing(reviewId: DomainId) {
        host.start(LocalSetupWork.RETIRING_UNSIGNED_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            host.freshDeviceTarget.requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(host.view.freshDevicePairing?.stage == LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW && original.retirementReview)
            setupOperation {
                if (!readFreshMasterAction(target, client, original)) return@setupOperation
                requireUnsignedRetirementCandidate(target, client, original)
                val journal = host.freshDeviceTarget.requireFreshPairingJournal()
                original.retainRecord(journal.markMasterRetirement(original.context, original.requestId))
                original.retirementReview = false; original.nativeConfirmed = false
                target.confirmedFreshPairingRequests.remove(original.requestId)
                presentFreshMaster(original, LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED)
                if (!freshMasterEffectCurrent(target, client, original)) return@setupOperation
                when (val retired = client.retireKnownUnsignedDevicePairing(requireNotNull(original.action).originalActionId)) {
                    is LocalCompanyAuthorityResult.Value -> if (freshMasterCurrent(target, client, original)) {
                        original.retainRetirement(retired.value)
                        original.retainRecord(journal.retainMasterRetirement(original.context, original.requestId, retired.value))
                        if (readFreshMasterAction(target, client, original)) presentFreshMaster(original, freshMasterStage(original))
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> if (freshMasterCurrent(target, client, original)) freshMasterFailure(original, retired)
                }
            }
        }
    }

    fun recoverFreshDevicePairing(reviewId: DomainId) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId)
            when (selected.role) {
                LocalSetupFreshDevicePairingRole.FRESH_TARGET -> {
                    val original = requireNotNull(host.freshTargetOriginal)
                    setupOperation {
                        host.freshDeviceTarget.requireFreshPairingJournal().target()?.let { original.retainRecord(it) }
                        val owner = (host.native as? FreshDeviceTarget)
                            ?: host.ownership.acquireFreshTarget(original, null) ?: return@setupOperation
                        host.freshDeviceTarget.readFreshTarget(owner, original)
                    }
                }
                LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER -> {
                    val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                    val original = requireNotNull(target.freshPairingOriginal)
                    setupOperation {
                        if (!original.preparationEntered && original.record == null) presentFreshMaster(original, freshMasterStage(original))
                        else inspectFreshMaster(target, client, original.requestId)
                    }
                }
            }
        }
    }

    fun exportFreshDeviceDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) {
        host.start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            requireOriginal(selected.reviewId == reviewId)
            val documents = requireNotNull(host.pairingDocuments)
            if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET) {
                val owner = host.freshDeviceTarget.requireFreshTarget(); val original = owner.original
                requireOriginal(kind == LocalSetupPairingDocumentKind.SDK_IDENTITY || kind == LocalSetupPairingDocumentKind.POSSESSION)
                setupOperation {
                    if (!host.freshDeviceTarget.readFreshTarget(owner, original, readPossession = kind == LocalSetupPairingDocumentKind.POSSESSION)) return@setupOperation
                    val bytes = when (kind) {
                        LocalSetupPairingDocumentKind.SDK_IDENTITY -> requireNotNull(original.identity).copyWireBytes()
                        LocalSetupPairingDocumentKind.POSSESSION -> requireNotNull(original.possession).copyWireBytes()
                        LocalSetupPairingDocumentKind.CHALLENGE, LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT,
                        LocalSetupPairingDocumentKind.APPROVED_MASTER -> throw SetupOriginalRequired()
                    }
                    try {
                        requireOriginal(bytes.size in 1..kind.maximumBytes)
                        if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                        val result = documents.exportDocument(kind, bytes) { host.freshDeviceTarget.freshTargetCurrent(owner, original) }
                        if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                        original.document = freshExportResult(kind, bytes.size, result)
                        host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                        if (result is LocalSetupPairingDocumentExportResult.Unavailable) host.freshDeviceTarget.freshDocumentFailure(result.problem)
                    } finally { bytes.fill(0) }
                }
            } else {
                val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.freshPairingOriginal)
                requireOriginal(kind == LocalSetupPairingDocumentKind.CHALLENGE || kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT ||
                    kind == LocalSetupPairingDocumentKind.APPROVED_MASTER)
                setupOperation {
                    if (!readFreshMasterAction(target, client, original)) return@setupOperation
                    val bytes = if (kind == LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT) {
                        requireOriginal(original.nativeConfirmed && original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED)
                        requireNotNull(original.retirement).copyWireBytes()
                    } else if (kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) {
                        requireOriginal(original.nativeConfirmed && original.action?.phase == LocalDevicePairingPhase.APPROVED)
                        val approval = when (val read = client.recoverDevicePairingApproval(requireNotNull(original.action).originalActionId)) {
                            is LocalCompanyAuthorityResult.Value -> read.value
                            is LocalCompanyAuthorityResult.Unavailable -> {
                                if (freshMasterCurrent(target, client, original)) host.freshDeviceTarget.freshDocumentFailure(authorityProblem(read))
                                return@setupOperation
                            }
                        }
                        if (!freshMasterCurrent(target, client, original)) return@setupOperation
                        requireOriginal(approval.originalActionId == original.action?.originalActionId &&
                            approval.challengeDigest == original.action?.challenge?.challengeDigest)
                        LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes()
                    } else requireNotNull(original.action).challenge.copyWireBytes()
                    try {
                        requireOriginal(bytes.size in 1..kind.maximumBytes)
                        if (!freshMasterCurrent(target, client, original)) return@setupOperation
                        val result = documents.exportDocument(kind, bytes) { freshMasterCurrent(target, client, original) }
                        if (!freshMasterCurrent(target, client, original)) return@setupOperation
                        original.document = freshExportResult(kind, bytes.size, result)
                        presentFreshMaster(original, freshMasterStage(original))
                        if (result is LocalSetupPairingDocumentExportResult.Unavailable) host.freshDeviceTarget.freshDocumentFailure(result.problem)
                    } finally { bytes.fill(0) }
                }
            }
        }
    }

    private fun freshExportResult(
        kind: LocalSetupPairingDocumentKind, count: Int, result: LocalSetupPairingDocumentExportResult,
    ): LocalSetupPairingDocumentView = when (result) {
        LocalSetupPairingDocumentExportResult.Completed -> LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.EXPORTED, count)
        LocalSetupPairingDocumentExportResult.Cancelled -> LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
        is LocalSetupPairingDocumentExportResult.Unavailable -> LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.UNAVAILABLE)
    }

    fun handoffFreshDeviceAdmission(reviewId: DomainId) {
        host.start(LocalSetupWork.READING_DEVICE_ADMISSION, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
            val original = requireNotNull(target.freshPairingOriginal)
            host.freshDeviceTarget.requireFreshReview(reviewId, LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER)
            requireOriginal(host.view.freshDevicePairing?.stage in setOf(
                LocalSetupFreshDevicePairingStage.TARGET_PROVED, LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF))
            setupOperation {
                if (!readFreshMasterAction(target, client, original)) return@setupOperation
                requireOriginal(original.action?.phase in SetupCoordinatorConstants.FRESH_MASTER_HANDOFF_PHASES &&
                    original.action?.possession?.let { sameFreshPossession(it, requireNotNull(original.possession)) } == true)
                if (!freshMasterEffectCurrent(target, client, original)) return@setupOperation
                val actionId = requireNotNull(original.action).originalActionId
                host.change { it.copy(phase = LocalSetupPhase.DEVICE_ADMISSION, freshDevicePairing = null,
                    deviceAdmissions = null, deviceAdmission = null, problem = null) }
                host.deviceAdmission.inspectDeviceAdmissionOriginal(target, client, actionId) // Review only: no head or admission dispatch.
            }
        }
    }

    fun closeFreshDevicePairing() {
        val handledOutOfPhase = withSetupLock(host.gate) {
            if (host.retiring || host.view.phase == LocalSetupPhase.CLOSED || host.view.locked) {
                return@withSetupLock true
            }
            if (host.view.phase != LocalSetupPhase.FRESH_DEVICE_PAIRING) {
                if (host.view.phase == LocalSetupPhase.INSTALLATION_RETAINED) {
                    host.lanPairing.stopLanPairingCourierLocked()
                    if (host.view.problem != null || host.view.freshDevicePairing != null) {
                        host.view = host.view.copy(freshDevicePairing = null, problem = null)
                        host.publishLocked()
                    }
                }
                true
            } else {
                false
            }
        }
        if (handledOutOfPhase) return
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val selected = requireNotNull(host.view.freshDevicePairing)
            withSetupLock(host.gate) { host.lanPairing.stopLanPairingCourierLocked() }
            if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET) {
                setupOperation {
                    val owner = host.native as? FreshDeviceTarget
                    if (owner != null) host.ownership.closeNativeOwner(owner)
                    if (host.continueWork()) host.change { it.copy(phase = LocalSetupPhase.CHOOSE_ROUTE, freshDevicePairing = null, problem = null) }
                }
            } else {
                val target = host.deviceAdmission.requireDeviceAdmissionTarget(); val client = requireNotNull(target.localClient)
                val original = requireNotNull(target.freshPairingOriginal)
                setupOperation {
                    if (original.preparationEntered || original.record != null) {
                        if (!readFreshMasterAction(target, client, original)) return@setupOperation
                        requireOriginal(original.action?.phase in SetupCoordinatorConstants.FRESH_MASTER_HANDOFF_PHASES ||
                            original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED && original.retirement != null)
                    }
                    if (!freshMasterCurrent(target, client, original)) return@setupOperation
                    // Keep the privately retained exact original, including uncertain force outcomes.
                    host.change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, freshDevicePairing = null, problem = null) }
                }
            }
        }
    }

    fun freshMasterCurrent(
        target: Target, client: LocalSetupClient, original: LocalSetupFreshDeviceMasterOriginal,
    ): Boolean = withSetupLock(host.gate) {
        val current = !host.retiring && host.native === target && target.localClient === client &&
            target.freshPairingOriginal === original && client.isCurrent() &&
            host.view.localClientConnected && target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL
        if (!current && !host.retiring && host.native === target) {
            original.nativeConfirmed = false
            target.confirmedFreshPairingRequests.remove(original.requestId)
            host.view = host.view.copy(
                locked = true, localClientConnected = false, localClientConnectionAvailable = false,
                problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                freshDevicePairing = host.view.freshDevicePairing?.copy(
                    reviewId = DomainId.random(), stage = freshMasterUnresolvedStage(original), nativePhase = null))
            host.publishLocked()
        }
        current
    }

    private fun freshMasterEffectCurrent(
        target: Target, client: LocalSetupClient, original: LocalSetupFreshDeviceMasterOriginal,
    ): Boolean = freshMasterCurrent(target, client, original) && host.freshDeviceTarget.freshPresentationOpen()

    private suspend fun freshMasterInventory(target: Target, client: LocalSetupClient): FreshMasterInventory? {
        if (!host.deviceAdmission.deviceAdmissionOwnerCurrent(target, client)) return null
        val records = host.freshDeviceTarget.requireFreshPairingJournal().masters(host.deviceAdmission.deviceAdmissionContext(target))
        val read = client.retainedDevicePairings()
        if (!host.deviceAdmission.deviceAdmissionOwnerCurrent(target, client)) return null
        return when (read) {
            is LocalCompanyAuthorityResult.Value -> {
                val originals = read.value
                requireOriginal(originals.size <= LocalDevicePairingProfileV1.MAXIMUM_ACTIONS &&
                    originals.map { it.originalActionId }.distinct().size == originals.size &&
                    originals.map { it.originalRequestId }.distinct().size == originals.size)
                records.forEach { record ->
                    originals.singleOrNull { it.originalRequestId == record.identity.requestId }?.let { native ->
                        requireOriginal((record.actionId == null || record.actionId == native.originalActionId) &&
                            record.identity.deviceId == native.deviceId && record.identity.keyId == native.keyId)
                    }
                }
                val retained = target.freshPairingOriginal
                val blocked = retained?.takeIf { it.preparationEntered && records.none { record -> record.identity.requestId == it.requestId } }?.requestId
                    ?: records.firstOrNull { record ->
                        val reference = originals.singleOrNull { it.originalRequestId == record.identity.requestId }
                        reference == null || (reference.phase !in SetupCoordinatorConstants.FRESH_MASTER_HANDOFF_PHASES &&
                            reference.phase != LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) ||
                            record.identity.requestId !in target.confirmedFreshPairingRequests
                    }?.identity?.requestId
                FreshMasterInventory(records, originals, blocked)
            }
            is LocalCompanyAuthorityResult.Unavailable -> {
                target.freshPairingOriginal?.let { freshMasterFailure(it, read) }
                    ?: host.change { it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, problem = authorityProblem(read), freshDevicePairing = null) }
                null
            }
        }
    }

    private suspend fun requireFreshMasterCanBegin(target: Target, client: LocalSetupClient, inventory: FreshMasterInventory) {
        requireOriginal(inventory.blockedRequestId == null && inventory.originals.none {
            it.phase == LocalDevicePairingPhase.PREPARED || it.phase in SetupCoordinatorConstants.UNRESOLVED_DEVICE_PAIRING_PHASES
        })
        val admissions = host.deviceAdmission.deviceAdmissionInventory(target, client) ?: throw SetupOriginalRequired()
        requireOriginal(host.deviceAdmission.blockedDeviceAdmission(target, admissions) == null)
    }

    private suspend fun inspectFreshMaster(
        target: Target, client: LocalSetupClient, requestId: DomainId, supplied: FreshMasterInventory? = null,
    ) {
        val inventory = supplied ?: freshMasterInventory(target, client) ?: return
        requireOriginal(inventory.blockedRequestId == null || inventory.blockedRequestId == requestId ||
            requestId in target.confirmedFreshPairingRequests)
        val retained = target.freshPairingOriginal
        requireOriginal(retained == null || !retained.preparationEntered || retained.requestId == requestId ||
            retained.requestId in target.confirmedFreshPairingRequests)
        val record = inventory.records.singleOrNull { it.identity.requestId == requestId }
        val original = retained?.takeIf { it.requestId == requestId }
            ?: record?.let { LocalSetupFreshDeviceMasterOriginal(it.identity.context, requestId, it.identity.readmission) }
            ?: throw SetupOriginalRequired()
        target.freshPairingOriginal = original
        record?.let { original.retainRecord(it) }
        original.nativeConfirmed = false
        presentFreshMaster(original, freshMasterUnresolvedStage(original), inventory)
        if (readFreshMasterAction(target, client, original, inventory)) {
            val refreshed = freshMasterInventory(target, client) ?: return
            presentFreshMaster(original, freshMasterStage(original), refreshed)
        }
    }

    suspend fun readFreshMasterAction(
        target: Target, client: LocalSetupClient, original: LocalSetupFreshDeviceMasterOriginal, supplied: FreshMasterInventory? = null,
    ): Boolean {
        original.nativeConfirmed = false
        target.confirmedFreshPairingRequests.remove(original.requestId)
        val inventory = supplied ?: freshMasterInventory(target, client) ?: return false
        if (!freshMasterCurrent(target, client, original)) return false
        val record = inventory.records.singleOrNull { it.identity.requestId == original.requestId }
        record?.let { original.retainRecord(it) }
        val reference = inventory.originals.singleOrNull { it.originalRequestId == original.requestId }
        if (reference == null || record == null) {
            presentFreshMaster(original, freshMasterUnresolvedStage(original), inventory)
            host.change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
            return false // Missing request/ref is never no-effect or permission for preparation.
        }
        when (val read = client.reviewDevicePairing(reference.originalActionId)) {
            is LocalCompanyAuthorityResult.Value -> {
                if (!freshMasterCurrent(target, client, original)) return false
                requireOriginal(read.value.originalActionId == reference.originalActionId && read.value.phase == reference.phase)
                original.retainAction(read.value)
                requireOriginal(host.deviceAdmission.isSdkBoundDeviceAdmissionOriginal(target, read.value))
                val journal = host.freshDeviceTarget.requireFreshPairingJournal()
                original.retainRecord(journal.retainMasterAction(original.context, original.requestId, read.value))
                if (read.value.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) {
                    val retirement = client.recoverUnsignedDevicePairingRetirement(read.value.originalActionId)
                    if (!freshMasterCurrent(target, client, original)) return false
                    when (retirement) {
                        is LocalCompanyAuthorityResult.Value -> {
                            original.retainRetirement(retirement.value)
                            if (original.retirementEntered) original.retainRecord(journal.retainMasterRetirement(original.context, original.requestId, retirement.value))
                        }
                        is LocalCompanyAuthorityResult.Unavailable -> { freshMasterFailure(original, retirement); return false }
                    }
                }
                original.nativeConfirmed = true
                if (read.value.phase in SetupCoordinatorConstants.FRESH_MASTER_HANDOFF_PHASES) {
                    requireOriginal(read.value.possession != null); target.confirmedFreshPairingRequests.add(original.requestId)
                } else if (read.value.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) {
                    requireOriginal(original.retirement != null); target.confirmedFreshPairingRequests.add(original.requestId)
                }
                return true
            }
            is LocalCompanyAuthorityResult.Unavailable -> {
                if (freshMasterCurrent(target, client, original)) freshMasterFailure(original, read)
                return false
            }
        }
    }

    fun freshMasterUnresolvedStage(original: LocalSetupFreshDeviceMasterOriginal): LocalSetupFreshDevicePairingStage =
        if (original.retirementEntered || original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) {
            LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED
        } else if (original.proofEntered) LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED
        else if (original.preparationEntered || original.record != null) LocalSetupFreshDevicePairingStage.MASTER_PREPARATION_UNRESOLVED
        else LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE

    fun freshMasterStage(original: LocalSetupFreshDeviceMasterOriginal): LocalSetupFreshDevicePairingStage = when {
        original.preparationEntered || original.record != null -> {
            if (!original.nativeConfirmed) freshMasterUnresolvedStage(original)
            else if (original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED && original.retirement != null)
                LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIRED
            else if (original.retirementEntered) LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED
            else if (original.retirementReview) LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW
            else when (original.action?.phase) {
                LocalDevicePairingPhase.TARGET_PROVED -> LocalSetupFreshDevicePairingStage.TARGET_PROVED
                LocalDevicePairingPhase.APPROVED -> LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF
                LocalDevicePairingPhase.PREPARED -> if (original.retirementEntered || original.action?.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED)
                    LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED
                else if (original.proofEntered) LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED
                else if (original.possession != null) LocalSetupFreshDevicePairingStage.MASTER_POSSESSION_REVIEW
                else LocalSetupFreshDevicePairingStage.MASTER_CHALLENGE_READY
                else -> freshMasterUnresolvedStage(original)
            }
        }
        original.identity != null -> LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW
        else -> LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT
    }

    fun presentFreshMaster(
        original: LocalSetupFreshDeviceMasterOriginal, stage: LocalSetupFreshDevicePairingStage, inventory: FreshMasterInventory? = null,
    ) = host.change {
        val previous = it.freshDevicePairing
        val projection = original.projection(stage, inventory?.records.orEmpty(), inventory?.blockedRequestId)
        it.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, freshDevicePairing = if (inventory == null)
            projection.copy(masterOriginals = previous?.masterOriginals.orEmpty(), blockedRequestId = previous?.blockedRequestId)
            else projection, problem = null)
    }

    private fun freshMasterFailure(original: LocalSetupFreshDeviceMasterOriginal, reason: LocalCompanyAuthorityResult.Unavailable) {
        PosDiag.warn(
            "setup.lan_pairing",
            "master_pairing_failure",
            fields = mapOf("reason" to reason.reason.name, "nativeReason" to (reason.nativeReason?.name ?: "none")),
        )
        original.nativeConfirmed = false
        (host.native as? Target)?.confirmedFreshPairingRequests?.remove(original.requestId)
        host.change { current ->
            current.copy(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING, problem = authorityProblem(reason),
                freshDevicePairing = original.projection(freshMasterUnresolvedStage(original)).copy(
                    masterOriginals = current.freshDevicePairing?.masterOriginals.orEmpty(), blockedRequestId = original.requestId))
        }
    }
}
