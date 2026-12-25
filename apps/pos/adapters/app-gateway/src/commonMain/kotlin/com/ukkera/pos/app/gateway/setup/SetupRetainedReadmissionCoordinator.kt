package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentOutcome
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.DomainId

/**
 * Owns all retained-client readmission ceremonies (open, document import/export, challenge
 * response, approved Master verification, recovery, and completion) for [LocalSetupCoordinator].
 */
internal class SetupRetainedReadmissionCoordinator(private val host: SetupCoordinatorHost) {

    fun openRetainedClientReadmission() {
        host.start(
            LocalSetupWork.READING_FRESH_DEVICE_PAIRING,
            setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING, LocalSetupPhase.CHOOSE_ROUTE),
            allowRetainedClientReadmission = true,
        ) {
            val original = host.freshTargetOriginal ?: LocalSetupFreshDeviceTargetOriginal().also { host.freshTargetOriginal = it }
            setupOperation {
                host.freshDeviceTarget.requireFreshPairingJournal().target()?.let { original.retainRecord(it) }
                requireOriginal(original.record != null)
                val old = host.native as? FreshDeviceTarget
                val lan = host.lanAttachment
                if (lan != null) {
                    requireOriginal(lan is LanClient && old != null && lan.owner === old)
                    host.lanLaunchRecord?.retainStop()
                    host.lanAttachmentCoordinator.closeLanOwned(lan) // Withdraws authentication and awaits every actual journal/RPC close.
                    old!!.value.close() // Release the outer target slot only after that confirmed close.
                    withSetupLock(host.gate) {
                        requireOriginal(host.lanAttachment === lan && host.native === old && lan.status == LocalSetupLanStatus.CLOSED)
                        host.lanAttachment = null
                        host.native = null
                    }
                }
                host.freshDeviceTarget.presentFreshTarget(original, LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE)
                val owner = (host.native as? FreshDeviceTarget) ?: host.ownership.acquireFreshTarget(original, null) ?: return@setupOperation
                if (!host.freshDeviceTarget.readFreshTarget(owner, original)) return@setupOperation
                val action = requireNotNull(original.responseActionId)
                val approved = when (val read = owner.value.recoverApprovedMaster(action)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> read.value
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                        host.freshDeviceTarget.freshTargetFailure(original, read.reason)
                        return@setupOperation
                    }
                }
                if (!host.freshDeviceTarget.freshTargetCurrent(owner, original)) return@setupOperation
                original.retainVerifiedMaster(approved)
                val retained = LocalSetupRetainedReadmissionOriginal(requireNotNull(original.identity), approved)
                host.retainedReadmissionOriginal = retained
                presentRetainedReadmission(retained)
                readRetainedReadmission(owner, original, retained)
            }
        }
    }

    fun importRetainedReadmissionDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) {
        host.start(LocalSetupWork.IMPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            requireOriginal(kind == LocalSetupPairingDocumentKind.CHALLENGE || kind == LocalSetupPairingDocumentKind.APPROVED_MASTER)
            requireOriginal(
                !retained.recoveryRequired && (kind != LocalSetupPairingDocumentKind.APPROVED_MASTER ||
                    retained.possession != null && !retained.approvalAttempted),
            )
            val documents = requireNotNull(host.pairingDocuments)
            setupOperation {
                val result = documents.importDocument(kind) { retainedReadmissionCurrent(owner, original, retained) }
                if (!retainedReadmissionCurrent(owner, original, retained)) return@setupOperation
                when (result) {
                    is LocalSetupPairingDocumentImportResult.Completed -> {
                        if (!host.freshDevicePairing.retainImportedFreshDocument(result, kind) { bytes ->
                            if (kind == LocalSetupPairingDocumentKind.CHALLENGE) retained.retainChallenge(LocalDevicePairingChallenge.decode(bytes))
                            else retained.retainTransfer(LocalDevicePairingMasterTransfer.decode(bytes))
                        }) return@setupOperation
                        retained.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.IMPORTED, result.byteCount)
                    }
                    LocalSetupPairingDocumentImportResult.Cancelled ->
                        retained.document = LocalSetupPairingDocumentView(kind, LocalSetupPairingDocumentOutcome.CANCELLED)
                    is LocalSetupPairingDocumentImportResult.Unavailable -> {
                        host.freshDeviceTarget.freshDocumentFailure(result.problem)
                        return@setupOperation
                    }
                }
                presentRetainedReadmission(retained)
            }
        }
    }

    fun respondRetainedReadmission(reviewId: DomainId) {
        host.start(LocalSetupWork.RESPONDING_FRESH_DEVICE_CHALLENGE, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            val challenge = requireNotNull(retained.challenge)
            requireOriginal(!retained.responseAttempted && !retained.recoveryRequired)
            setupOperation {
                if (!retainedReadmissionCurrent(owner, original, retained) || !host.freshDeviceTarget.freshPresentationOpen()) {
                    return@setupOperation
                }
                retained.responseAttempted = true
                presentRetainedReadmission(retained)
                // The native signed allocation/response intent is forced before any signature;
                // an interrupted attempt is recovered from that exact original, never replaced.
                when (val result = owner.value.respondReadmission(challenge)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        retained.retainPossession(result.value)
                        presentRetainedReadmission(retained)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        presentRetainedReadmission(retained)
                        host.freshDeviceTarget.freshDocumentFailure(result.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    fun verifyRetainedReadmission(reviewId: DomainId) {
        host.start(LocalSetupWork.VERIFYING_APPROVED_PAIRING_MASTER, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            val transfer = requireNotNull(retained.transfer)
            requireOriginal(retained.possession != null && !retained.approvalAttempted && !retained.recoveryRequired)
            setupOperation {
                if (!retainedReadmissionCurrent(owner, original, retained) || !host.freshDeviceTarget.freshPresentationOpen()) {
                    return@setupOperation
                }
                retained.approvalAttempted = true
                presentRetainedReadmission(retained)
                when (val result = owner.value.importApprovedMaster(transfer)) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        retained.retainVerified(result.value)
                        presentRetainedReadmission(retained)
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> if (retainedReadmissionCurrent(owner, original, retained)) {
                        presentRetainedReadmission(retained)
                        host.freshDeviceTarget.freshDocumentFailure(result.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    fun recoverRetainedReadmission(reviewId: DomainId) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            setupOperation { readRetainedReadmission(owner, original, retained) }
        }
    }

    fun exportRetainedReadmissionPossession(reviewId: DomainId) {
        host.start(LocalSetupWork.EXPORTING_FRESH_DEVICE_DOCUMENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            val possession = requireNotNull(retained.possession)
            val documents = requireNotNull(host.pairingDocuments)
            setupOperation {
                val bytes = possession.copyWireBytes()
                val result = try {
                    documents.exportDocument(LocalSetupPairingDocumentKind.POSSESSION, bytes) {
                        retainedReadmissionCurrent(owner, original, retained)
                    }
                } finally { bytes.fill(0) }
                if (!retainedReadmissionCurrent(owner, original, retained)) return@setupOperation
                retained.document = LocalSetupPairingDocumentView(
                    LocalSetupPairingDocumentKind.POSSESSION,
                    when (result) {
                        LocalSetupPairingDocumentExportResult.Completed -> LocalSetupPairingDocumentOutcome.EXPORTED
                        LocalSetupPairingDocumentExportResult.Cancelled -> LocalSetupPairingDocumentOutcome.CANCELLED
                        is LocalSetupPairingDocumentExportResult.Unavailable -> LocalSetupPairingDocumentOutcome.UNAVAILABLE
                    },
                )
                presentRetainedReadmission(retained)
            }
        }
    }

    fun finishRetainedReadmission(reviewId: DomainId) {
        host.start(LocalSetupWork.READING_FRESH_DEVICE_PAIRING, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            val owner = host.freshDeviceTarget.requireFreshTarget()
            val original = owner.original
            val retained = requireRetainedReadmission(reviewId)
            requireOriginal(retained.verified != null && !retained.recoveryRequired)
            setupOperation {
                if (!readRetainedReadmission(owner, original, retained) || retained.verified == null) return@setupOperation
                // Keep the SAME initial credential/journal action. A new current native/RPC
                // binding and employee sign-in follow; no old authentication is republished.
                if (!host.freshDeviceTarget.readFreshTarget(owner, original)) {
                    presentRetainedReadmission(retained)
                    return@setupOperation
                }
                when (val old = owner.value.recoverApprovedMaster(requireNotNull(original.responseActionId))) {
                    is LocalSetupFreshDeviceTargetResult.Value -> if (host.freshDeviceTarget.freshTargetCurrent(owner, original)) {
                        original.retainVerifiedMaster(old.value)
                        host.retainedReadmissionOriginal = null
                        host.freshDeviceTarget.presentFreshTarget(original, host.freshDeviceTarget.freshTargetStage(original))
                    }
                    is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                        presentRetainedReadmission(retained)
                        host.freshDeviceTarget.freshDocumentFailure(old.reason.toSetupProblem())
                    }
                }
            }
        }
    }

    private fun requireRetainedReadmission(reviewId: DomainId): LocalSetupRetainedReadmissionOriginal {
        requireOriginal(host.view.retainedReadmission?.reviewId == reviewId)
        return requireNotNull(host.retainedReadmissionOriginal)
    }

    private fun retainedReadmissionCurrent(
        owner: FreshDeviceTarget,
        original: LocalSetupFreshDeviceTargetOriginal,
        retained: LocalSetupRetainedReadmissionOriginal,
    ): Boolean = host.freshDeviceTarget.freshTargetCurrent(owner, original) &&
        withSetupLock(host.gate) { host.retainedReadmissionOriginal === retained }

    private fun presentRetainedReadmission(retained: LocalSetupRetainedReadmissionOriginal) = host.change {
        it.copy(
            phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
            freshDevicePairing = null,
            retainedReadmission = retained.projection(),
            problem = null,
        )
    }

    private suspend fun readRetainedReadmission(
        owner: FreshDeviceTarget,
        original: LocalSetupFreshDeviceTargetOriginal,
        retained: LocalSetupRetainedReadmissionOriginal,
    ): Boolean {
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val currentReference = owner.value.original()
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val reference = when (val read = currentReference) {
            is LocalSetupFreshDeviceTargetResult.Value -> read.value
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                retained.recoveryRequired = true
                presentRetainedReadmission(retained)
                host.freshDeviceTarget.freshDocumentFailure(read.reason.toSetupProblem())
                return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val actionId = reference.originalPairingActionId
        if (actionId == retained.journalOriginal.originalPairingActionId) {
            presentRetainedReadmission(retained)
            return !retained.responseAttempted
        }
        val currentAction = requireNotNull(actionId)
        val currentChallenge = owner.value.recoverChallenge(currentAction)
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        when (val read = currentChallenge) {
            is LocalSetupFreshDeviceTargetResult.Value -> retained.retainChallenge(read.value)
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                retained.recoveryRequired = true
                presentRetainedReadmission(retained)
                host.freshDeviceTarget.freshDocumentFailure(read.reason.toSetupProblem())
                return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val currentPossession = owner.value.recoverPossession(currentAction)
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        when (val read = currentPossession) {
            is LocalSetupFreshDeviceTargetResult.Value -> retained.retainPossession(read.value)
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                retained.recoveryRequired = true
                presentRetainedReadmission(retained)
                host.freshDeviceTarget.freshDocumentFailure(read.reason.toSetupProblem())
                return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        val currentApproval = owner.value.recoverApprovedMaster(currentAction)
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        when (val read = currentApproval) {
            is LocalSetupFreshDeviceTargetResult.Value -> retained.retainVerified(read.value)
            is LocalSetupFreshDeviceTargetResult.Unavailable -> {
                // No unavailable read establishes absence or approval. Keep exact possession
                // for the separately imported certificate; unknown prior import stays held.
                presentRetainedReadmission(retained)
                if (retained.approvalAttempted || read.reason != SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED) {
                    host.freshDeviceTarget.freshDocumentFailure(read.reason.toSetupProblem())
                }
                return false
            }
        }
        if (!retainedReadmissionCurrent(owner, original, retained)) return false
        presentRetainedReadmission(retained)
        return true
    }
}
